package scholarchain.storage.dynamodb

import scala.collection.mutable

import scholarchain.domain.UnsignedUtf8
import scholarchain.storage.common.*

/** The result of a conditional write. ConditionFailed models "The conditional request failed": the
  * condition was false and nothing was written.
  */
enum WriteAck {
  case Applied
  case ConditionFailed
}

/** The port for correctness-sensitive records: single-item reads and conditional writes. */
trait ConditionalTablePort {

  def getItem(table: String, key: ItemKey): Either[StoreFailure, Option[Item]]

  /** Puts the whole item if `condition` holds for the item currently stored under its key. */
  def putItem(table: String, item: Item, condition: Condition): Either[StoreFailure, WriteAck]

  /** Sets attributes of an existing item if `condition` holds. Key attributes cannot be set. */
  def updateItem(
      table: String,
      key: ItemKey,
      set: Map[String, AttrValue],
      condition: Condition
  ): Either[StoreFailure, WriteAck]

  /** Items of one partition, optionally under a sort-key prefix, in sort-key order, at most `limit`
    * of them. `limit` is bounded by [[ConditionalTablePort.MaxQueryLimit]], a storage-local bound,
    * so no access pattern is unbounded.
    */
  def query(
      table: String,
      partitionKey: String,
      sortKeyPrefix: Option[String],
      limit: Int
  ): Either[StoreFailure, Vector[Item]]
}

object ConditionalTablePort {
  val MaxQueryLimit = 100
}

/** Items the batch call did not process; the caller must resend them. */
final case class BatchAck(unprocessed: Vector[Item])

/** The unconditional batch port. It carries NO per-item condition, because the documented batch
  * write cannot specify one; a put in a batch overwrites. It is used only where an overwrite with
  * the same content is harmless.
  */
trait BatchWritePort {
  def batchPut(table: String, items: Vector[Item]): Either[StoreFailure, BatchAck]
}

/** A deterministic in-memory fake of both table ports, with retained state and fault injection.
  *
  * Modelled, from record 003: conditional puts and updates evaluated against the one item named by
  * the key; puts overwrite by default; a batch is rejected whole when it has more than 25 requests,
  * two requests for one item, or an item over the size limit; individual batch puts are atomic and
  * may come back unprocessed. Items are readable until deleted, and TTL never deletes here, which
  * models expired items that the service has not yet removed.
  *
  * Not modelled: capacity, throttling (except when injected), consistency models, secondary
  * indexes, transactions, and the service's exact item-size formula.
  */
final class InMemoryTables(tables: Set[String], val faults: FaultInjector = new FaultInjector)
    extends ConditionalTablePort
    with BatchWritePort {

  private val keyOrdering = Ordering.Tuple2(UnsignedUtf8.ordering, UnsignedUtf8.ordering)
  private val data: Map[String, mutable.TreeMap[(String, String), Item]] =
    tables.map(t => t -> mutable.TreeMap.empty[(String, String), Item](keyOrdering)).toMap
  private val unprocessedPlan = mutable.Queue.empty[Int]
  private var writeCalls = 0
  private var batchCalls = 0

  private def table(name: String): Either[StoreFailure, mutable.TreeMap[(String, String), Item]] =
    data.get(name).toRight(StoreFailure.permanent("table " + name + " does not exist"))

  private def guard[A](op: String, key: String, isWrite: Boolean)(
      body: => Either[StoreFailure, A]
  )(persisted: A => Boolean): Either[StoreFailure, A] =
    faults.before(op, key, isWrite) match {
      case Some(Fault.Crash) => throw new SimulatedCrash("simulated crash before " + op + " " + key)
      case Some(Fault.FailBefore(c)) =>
        Left(StoreFailure(c, "injected failure before " + op + " " + key))
      case Some(Fault.LoseAcknowledgement) =>
        body.flatMap { a =>
          if (persisted(a)) faults.recordPersist()
          Left(StoreFailure.unknownOutcome("acknowledgement lost for " + op + " " + key))
        }
      case None =>
        body.map { a =>
          if (persisted(a)) faults.recordPersist()
          a
        }
    }

  def getItem(tableName: String, key: ItemKey): Either[StoreFailure, Option[Item]] = synchronized {
    guard("ddb.get", key.toString, isWrite = false) {
      table(tableName).map(_.get((key.pk, key.sk)))
    }(_ => false)
  }

  def putItem(tableName: String, item: Item, condition: Condition): Either[StoreFailure, WriteAck] =
    synchronized {
      writeCalls += 1
      guard("ddb.put", item.keyText, isWrite = true) {
        table(tableName).flatMap { t =>
          val problems = ItemLimits.problems(item)
          if (problems.nonEmpty) Left(StoreFailure.permanent(problems.mkString("; ")))
          else {
            val k = item.key.get
            if (condition.holds(t.get((k.pk, k.sk)))) {
              t((k.pk, k.sk)) = item
              Right(WriteAck.Applied)
            } else Right(WriteAck.ConditionFailed)
          }
        }
      }(_ == WriteAck.Applied)
    }

  def updateItem(
      tableName: String,
      key: ItemKey,
      set: Map[String, AttrValue],
      condition: Condition
  ): Either[StoreFailure, WriteAck] = synchronized {
    writeCalls += 1
    guard("ddb.update", key.toString, isWrite = true) {
      table(tableName).flatMap { t =>
        if (set.contains(KeySchema.PartitionKey) || set.contains(KeySchema.SortKey))
          Left(StoreFailure.permanent("an update cannot set a key attribute"))
        else {
          val existing = t.get((key.pk, key.sk))
          if (!condition.holds(existing)) Right(WriteAck.ConditionFailed)
          else {
            val base = existing.getOrElse(
              Item.of(
                KeySchema.PartitionKey -> AttrValue.S(key.pk),
                KeySchema.SortKey -> AttrValue.S(key.sk)
              )
            )
            val next = Item(base.attributes ++ set)
            val problems = ItemLimits.problems(next)
            if (problems.nonEmpty) Left(StoreFailure.permanent(problems.mkString("; ")))
            else {
              t((key.pk, key.sk)) = next
              Right(WriteAck.Applied)
            }
          }
        }
      }
    }(_ == WriteAck.Applied)
  }

  def query(
      tableName: String,
      partitionKey: String,
      sortKeyPrefix: Option[String],
      limit: Int
  ): Either[StoreFailure, Vector[Item]] = synchronized {
    guard("ddb.query", partitionKey, isWrite = false) {
      if (limit < 1 || limit > ConditionalTablePort.MaxQueryLimit)
        Left(StoreFailure.permanent("limit must be 1 to " + ConditionalTablePort.MaxQueryLimit))
      else
        table(tableName).map(
          _.iterator
            .collect {
              case ((pk, sk), item) if pk == partitionKey && sortKeyPrefix.forall(sk.startsWith) =>
                item
            }
            .take(limit)
            .toVector
        )
    }(_ => false)
  }

  def batchPut(tableName: String, items: Vector[Item]): Either[StoreFailure, BatchAck] =
    synchronized {
      batchCalls += 1
      guard("ddb.batch", tableName, isWrite = true) {
        table(tableName).flatMap { t =>
          val keys = items.flatMap(_.key)
          val problems =
            Vector(
              Option.when(items.isEmpty)("a batch needs at least one request"),
              Option.when(items.size > ItemLimits.MaxBatchRequests)(
                "a batch holds at most " + ItemLimits.MaxBatchRequests + " requests, got " + items.size
              ),
              Option.when(keys.size != items.size)("every item needs pk and sk"),
              Option.when(keys.distinct.size != keys.size)(
                "two requests in one batch name the same item"
              )
            ).flatten ++ items.flatMap(ItemLimits.problems)
          if (problems.nonEmpty)
            Left(StoreFailure.permanent("batch rejected: " + problems.mkString("; ")))
          else {
            val leave =
              if (unprocessedPlan.nonEmpty) math.min(unprocessedPlan.dequeue(), items.size) else 0
            val (processed, unprocessed) = items.splitAt(items.size - leave)
            processed.foreach { item =>
              val k = item.key.get
              t((k.pk, k.sk)) = item
            }
            Right(BatchAck(unprocessed))
          }
        }
      }(_.unprocessed.size >= 0)
    }

  // ---- control and inspection for tests ----------------------------------------------------

  /** The next batch call leaves its last `count` items unprocessed; repeat for `times` calls. */
  def leaveUnprocessed(count: Int, times: Int = 1): Unit = synchronized {
    require(count >= 0 && times >= 1)
    (1 to times).foreach(_ => unprocessedPlan.enqueue(count))
  }

  def items(tableName: String): Vector[Item] = synchronized(data(tableName).values.toVector)

  def writeCallCount: Int = synchronized(writeCalls)

  def batchCallCount: Int = synchronized(batchCalls)

  /** Replaces an item outside the port, modelling an out-of-band change. */
  def replaceOutOfBand(tableName: String, item: Item): Unit = synchronized {
    val k = item.key.get
    data(tableName)((k.pk, k.sk)) = item
  }
}
