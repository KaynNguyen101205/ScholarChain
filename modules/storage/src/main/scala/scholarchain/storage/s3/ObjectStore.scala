package scholarchain.storage.s3

import scala.collection.mutable

import scholarchain.domain.UnsignedUtf8
import scholarchain.storage.common.*

/** One object location. The bucket comes from a caller-injected [[ZoneMap]], never from source. */
final case class ObjectRef(bucket: String, key: String) {
  override def toString: String = bucket + "/" + key
}

/** A stored object: exact bytes and the store's entity tag. */
final case class StoredObject(content: ByteContent, etag: String)

/** The result of a create-only put. PreconditionFailed models the documented `If-None-Match: *`
  * behavior: the key already exists, so the store returned 412 and wrote nothing.
  */
enum PutOutcome {
  case Written(etag: String)
  case PreconditionFailed
}

/** The ordinary object-storage port. Every write is create-only: there is deliberately no
  * unconditional overwrite, so a published object is immutable under its key.
  */
trait ObjectStorePort {

  /** Writes `content` under `ref` only when no object exists there. */
  def putIfAbsent(ref: ObjectRef, content: ByteContent): Either[StoreFailure, PutOutcome]

  def get(ref: ObjectRef): Either[StoreFailure, Option[StoredObject]]

  /** At most `maxKeys` keys under `prefix`, in unsigned UTF-8 order. `maxKeys` is bounded by
    * [[ObjectStorePort.MaxListKeys]], a storage-local bound.
    */
  def list(bucket: String, prefix: String, maxKeys: Int): Either[StoreFailure, Vector[String]]
}

object ObjectStorePort {
  val MaxListKeys = 1000
}

/** A deterministic in-memory fake of [[ObjectStorePort]] with retained state and fault injection.
  *
  * Modelled, from record 003: create-only puts return PreconditionFailed when the key exists, and
  * the first of two competing creates wins. Each object write is all-or-nothing: an interrupted
  * single put leaves no object, as an in-progress multipart upload is not an object.
  *
  * Not modelled: real entity-tag semantics (the fake's tag is derived from the SHA-256 of the
  * bytes), multipart uploads, `If-Match`, versioning, consistency, and every service limit.
  */
final class InMemoryObjectStore(val faults: FaultInjector = new FaultInjector)
    extends ObjectStorePort {

  private val objects =
    mutable.TreeMap.empty[(String, String), StoredObject](
      Ordering.Tuple2(UnsignedUtf8.ordering, UnsignedUtf8.ordering)
    )
  private val persistLog = mutable.ArrayBuffer.empty[ObjectRef]
  private var putCalls = 0

  private def etagOf(content: ByteContent): String =
    "\"" + ContentHash.hexOf(content.checksum).take(32) + "\""

  private def faultFor(op: String, ref: ObjectRef, isWrite: Boolean): Option[Fault] =
    faults.before(op, ref.toString, isWrite)

  def putIfAbsent(ref: ObjectRef, content: ByteContent): Either[StoreFailure, PutOutcome] =
    synchronized {
      putCalls += 1
      def persist(): Either[StoreFailure, PutOutcome] =
        if (objects.contains((ref.bucket, ref.key))) Right(PutOutcome.PreconditionFailed)
        else {
          val stored = StoredObject(content, etagOf(content))
          objects((ref.bucket, ref.key)) = stored
          persistLog += ref
          faults.recordPersist()
          Right(PutOutcome.Written(stored.etag))
        }
      faultFor("s3.put", ref, isWrite = true) match {
        case Some(Fault.Crash) => throw new SimulatedCrash("simulated crash before put " + ref)
        case Some(Fault.FailBefore(c)) =>
          Left(StoreFailure(c, "injected failure before put " + ref))
        case Some(Fault.LoseAcknowledgement) =>
          persist().flatMap(_ =>
            Left(StoreFailure.unknownOutcome("acknowledgement lost for put " + ref))
          )
        case None => persist()
      }
    }

  def get(ref: ObjectRef): Either[StoreFailure, Option[StoredObject]] = synchronized {
    faultFor("s3.get", ref, isWrite = false) match {
      case Some(Fault.Crash) => throw new SimulatedCrash("simulated crash before get " + ref)
      case Some(Fault.FailBefore(c)) => Left(StoreFailure(c, "injected failure before get " + ref))
      case Some(Fault.LoseAcknowledgement) =>
        Left(StoreFailure.unknownOutcome("response lost for get " + ref))
      case None => Right(objects.get((ref.bucket, ref.key)))
    }
  }

  def list(bucket: String, prefix: String, maxKeys: Int): Either[StoreFailure, Vector[String]] =
    synchronized {
      if (maxKeys < 1 || maxKeys > ObjectStorePort.MaxListKeys)
        Left(StoreFailure.permanent("maxKeys must be 1 to " + ObjectStorePort.MaxListKeys))
      else
        Right(
          objects.keysIterator
            .filter { case (b, k) => b == bucket && k.startsWith(prefix) }
            .map(_._2)
            .take(maxKeys)
            .toVector
        )
    }

  // ---- inspection and out-of-band hooks for tests -------------------------------------------

  /** Every persisted write, in order. */
  def persistOrder: Vector[ObjectRef] = synchronized(persistLog.toVector)

  /** Number of put calls received, including failed and rejected ones. */
  def putCallCount: Int = synchronized(putCalls)

  /** Every stored object, in key order. */
  def snapshot: Vector[(ObjectRef, ByteContent)] = synchronized {
    objects.toVector.map { case ((b, k), o) => (ObjectRef(b, k), o.content) }
  }

  /** Replaces an object outside the port, modelling corruption or an out-of-band change. */
  def replaceOutOfBand(ref: ObjectRef, content: ByteContent): Unit = synchronized {
    objects((ref.bucket, ref.key)) = StoredObject(content, etagOf(content))
  }

  /** Removes an object outside the port, modelling an out-of-band deletion. */
  def deleteOutOfBand(ref: ObjectRef): Unit = synchronized {
    objects.remove((ref.bucket, ref.key))
  }
}
