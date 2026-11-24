package scholarchain.storage.dynamodb

import scholarchain.domain.*
import scholarchain.storage.common.*

/** A resource that a load writes and must hold exclusively while it writes (R8-2).
  *
  *   - `GraphTarget(id)`: one graph load target, named by a caller-supplied logical id.
  *   - `VectorIndex(bucket, indexName)`: one vector index inside one vector bucket.
  *
  * Every component must satisfy [[LoadLockKeys.componentProblem]]. The names are caller
  * configuration; this module holds none.
  */
enum LoadResource {
  case GraphTarget(id: String)
  case VectorIndex(bucket: String, indexName: String)
}

/** The lock-item key scheme and its component grammar.
  *
  * Component grammar (storage-local, `load-lock-component-v1`): 1 to 63 characters; the first is a
  * lowercase ASCII letter or digit; the rest are lowercase ASCII letters, digits, `.`, `_` or `-`.
  * The key separator `#` is therefore never part of a component. The grammar is a safety rule of
  * this module, not a restatement of any service's naming rules.
  *
  * Key: `pk = "LOCK#" + kind + "#" + components joined by "#"`, `sk = "HOLDER"`, where `kind` is
  * `GRAPH_TARGET` (one component, the id) or `VECTOR_INDEX` (two components, bucket then index
  * name).
  *
  * Injectivity: no component contains `#`, the kind tokens are distinct and contain no `#`, and
  * each kind has a fixed number of components. Splitting the partition key on `#` therefore gives
  * back exactly `LOCK`, the kind and the components, so [[resourceOf]] is a left inverse of [[key]]
  * and no two distinct resources share a key. In particular `VectorIndex("a.b", "c")` and
  * `VectorIndex("a", "b.c")` differ (`...#a.b#c` against `...#a#b.c`), and a graph target and an
  * index never share a key because their kind tokens differ. The `LOCK#` prefix is distinct from
  * the ledger's `RUN#`.
  */
object LoadLockKeys {

  val PartitionPrefix = "LOCK#"
  val SortKey = "HOLDER"
  val Separator = '#'
  val MaxComponentLength = 63
  val GrammarVersion = "load-lock-component-v1"

  val GraphTargetKind = "GRAPH_TARGET"
  val VectorIndexKind = "VECTOR_INDEX"

  private def lead(c: Char): Boolean = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
  private def rest(c: Char): Boolean = lead(c) || c == '.' || c == '_' || c == '-'

  /** Why `value` is not a valid component named `field`, or None. */
  def componentProblem(field: String, value: String): Option[String] =
    if (value == null) Some(field + " must not be null")
    else if (value.isEmpty || value.length > MaxComponentLength)
      Some(field + " must be 1 to " + MaxComponentLength + " characters")
    else if (!lead(value.charAt(0)) || !value.forall(rest))
      Some(
        field + " '" + value + "' must start with a lowercase ASCII letter or digit and use only " +
          "lowercase letters, digits, '.', '_' or '-' (" + GrammarVersion + ")"
      )
    else None

  def kindOf(resource: LoadResource): String =
    resource match {
      case LoadResource.GraphTarget(_)    => GraphTargetKind
      case LoadResource.VectorIndex(_, _) => VectorIndexKind
    }

  /** The named identity components of a resource, in key order. */
  def components(resource: LoadResource): Vector[(String, String)] =
    resource match {
      case LoadResource.GraphTarget(id)                => Vector("graphTargetId" -> id)
      case LoadResource.VectorIndex(bucket, indexName) =>
        Vector("bucket" -> bucket, "indexName" -> indexName)
    }

  def problems(resource: LoadResource): Vector[String] =
    if (resource == null) Vector("a resource must not be null")
    else components(resource).flatMap { case (field, value) => componentProblem(field, value) }

  /** The lock item key. Call only for a resource with no [[problems]]. */
  def key(resource: LoadResource): ItemKey =
    ItemKey(
      PartitionPrefix + kindOf(resource) + Separator +
        components(resource).map(_._2).mkString(Separator.toString),
      SortKey
    )

  /** The resource a lock partition key names, or None. The left inverse of [[key]]. */
  def resourceOf(partitionKey: String): Option[LoadResource] =
    if (partitionKey == null || !partitionKey.startsWith(PartitionPrefix)) None
    else {
      val parts = partitionKey.substring(PartitionPrefix.length).split("#", -1).toVector
      val parsed: Option[LoadResource] = parts match {
        case Vector(GraphTargetKind, id)                => Some(LoadResource.GraphTarget(id))
        case Vector(VectorIndexKind, bucket, indexName) =>
          Some(LoadResource.VectorIndex(bucket, indexName))
        case _ => None
      }
      parsed.filter(problems(_).isEmpty)
    }

  /** The canonical acquisition order: by partition key, in unsigned UTF-8 byte order. */
  val ordering: Ordering[LoadResource] =
    Ordering.by[LoadResource, String](r => key(r).pk)(UnsignedUtf8.ordering)
}

/** Attempt tokens: the holder written into a lock.
  *
  * Grammar (`load-lock-attempt-token-v1`): 1 to 128 characters; the first is an ASCII letter or
  * digit; the rest are ASCII letters, digits, `.`, `_`, `:` or `-`; and the token is not `FREE`.
  * Each new attempt must use a token no other attempt ever used. That is a caller obligation the
  * lock cannot check (record 001, L1).
  */
object AttemptToken {

  val MaxLength = 128
  val GrammarVersion = "load-lock-attempt-token-v1"

  private def lead(c: Char): Boolean =
    (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
  private def rest(c: Char): Boolean = lead(c) || c == '.' || c == '_' || c == ':' || c == '-'

  def problem(token: String): Option[String] =
    if (token == null) Some("attempt token must not be null")
    else if (token.isEmpty || token.length > MaxLength)
      Some("attempt token must be 1 to " + MaxLength + " characters")
    else if (!lead(token.charAt(0)) || !token.forall(rest))
      Some("attempt token '" + token + "' does not match " + GrammarVersion)
    else if (token == LoadLocks.Free) Some("attempt token must not be " + LoadLocks.Free)
    else None
}

/** What the first successful read of an `acquire` invocation, and the reads after it, found and did
  * for one resource. Only [[NewlyAcquired]], [[HeldOnEntry]] and [[Adopted]] count as held.
  */
enum LockClassification {

  /** The lock was FREE and this invocation set it to its token. Confirmed either by an applied
    * compare-and-set, or by a read showing `holder == token` while this invocation's last
    * FREE-to-token compare-and-set had an UNKNOWN_OUTCOME reply. Never by an unknown
    * acknowledgement alone, and never after a ConditionFailed reply, which proves the write did not
    * apply. Rolled back by this invocation if acquisition stops.
    */
  case NewlyAcquired

  /** `holder == token` and `holderRun == run`, and no write of this invocation may be in effect
    * (none sent, or the last one answered ConditionFailed or a non-unknown failure): the same
    * attempt, possibly a concurrent invocation with this token, holds it. Never rolled back by this
    * invocation.
    */
  case HeldOnEntry

  /** Another attempt of the same run held it (`previousToken`), and this invocation moved it to its
    * own token. Never rolled back by this invocation, so a retry never releases another attempt's
    * protection.
    */
  case Adopted(previousToken: String)

  /** This invocation sent a FREE-to-token compare-and-set whose outcome stayed unknown at the retry
    * bound. Not held. Rolled back by a token-conditioned compare-and-set.
    */
  case Uncertain(failure: StoreFailure)

  /** This invocation sent an adoption whose outcome stayed unknown at the retry bound. Not held,
    * and never rolled back: the lock was this run's protection before the adoption.
    */
  case AdoptionUncertain(previousToken: String, failure: StoreFailure)

  /** Held by another run (`holderRun`), or the lock item is unreadable, has an unexpected identity,
    * or is otherwise not safe to treat as free. No write.
    */
  case Refused(reason: String, holderRun: Option[RunId])

  /** Store failures until the bound, with no write of this invocation that may be in effect:
    * nothing was acquired.
    */
  case Failed(reason: String)

  /** Acquisition stopped at an earlier resource. Nothing was read or written. */
  case NotAttempted

  def isHeld: Boolean = this match {
    case NewlyAcquired | HeldOnEntry | Adopted(_) => true
    case _                                        => false
  }
}

/** The result of the in-acquire rollback of one NewlyAcquired or Uncertain resource. */
enum RollbackResult {

  /** The token-conditioned compare-and-set applied, or a read confirmed the lock FREE. */
  case RolledBack

  /** The lock shows another holder. It was left untouched. */
  case NotHeld(observedHolder: String, observedRun: Option[RunId])

  /** The rollback could not be confirmed. The lock may still hold this attempt's token. */
  case RetainedUncertain(reason: String)
}

/** One resource of an `acquire` result: its key, classification, and rollback (None when the
  * resource was not rolled back: held at success, HeldOnEntry, Adopted, AdoptionUncertain, Refused,
  * Failed or NotAttempted).
  */
final case class ResourceLock(
    resource: LoadResource,
    key: ItemKey,
    classification: LockClassification,
    rollback: Option[RollbackResult]
)

/** The result of `acquire`.
  *
  *   - `rejected`: the request was invalid and no store call was made.
  *   - `locks`: every requested resource, in canonical order.
  *   - `acquired`: every resource is held by this attempt. The caller may write under the locks
  *     only when this is true.
  */
final case class AcquireResult(
    runId: RunId,
    attemptToken: String,
    locks: Vector[ResourceLock],
    rejected: Option[String]
) {

  def acquired: Boolean =
    rejected.isEmpty && locks.nonEmpty && locks.forall(_.classification.isHeld)

  /** The resource at which acquisition stopped, if it stopped. */
  def stoppedAt: Option[ResourceLock] =
    if (acquired) None
    else
      locks.find(l =>
        !l.classification.isHeld && l.classification != LockClassification.NotAttempted
      )

  /** Resources this run holds as far as this invocation observed. */
  def heldByRun: Vector[LoadResource] =
    locks.collect {
      case l if acquired                                             => l.resource
      case l @ ResourceLock(_, _, LockClassification.HeldOnEntry, _) => l.resource
      case l @ ResourceLock(_, _, LockClassification.Adopted(_), _)  => l.resource
      case l @ ResourceLock(_, _, _, Some(RollbackResult.NotHeld(_, Some(runId))))
          if runId == this.runId =>
        l.resource
    }

  /** Resources this run may hold, unconfirmed: an adoption with an unknown outcome, or a rollback
    * that could not be confirmed. Recovery: record 001 §4.6 (re-acquire, or abandon then release).
    */
  def possiblyHeldByRun: Vector[LoadResource] =
    if (acquired) Vector.empty
    else
      locks.collect {
        case l @ ResourceLock(_, _, LockClassification.AdoptionUncertain(_, _), _) => l.resource
        case l @ ResourceLock(_, _, _, Some(RollbackResult.RetainedUncertain(_)))  => l.resource
      }
}

/** The result of releasing one resource. */
enum ReleaseOutcome {

  /** This call set the lock FREE (applied, or confirmed by a read after an unknown outcome). */
  case Released

  /** The lock was already FREE. No write. */
  case AlreadyFree

  /** No lock item exists for the resource. No write. */
  case NoLockItem

  /** Another run holds it, or the item is unreadable or has an unexpected identity. No write. */
  case Refused(reason: String, holderRun: Option[RunId])

  /** Store failures until the retry bound. The lock may still be held; release can be repeated. */
  case Failed(reason: String)
}

/** The result of `release`: `refused` when the run is not terminal (no lock write), otherwise one
  * outcome per resource in canonical order.
  */
final case class ReleaseResult(
    runId: RunId,
    refused: Option[String],
    resources: Vector[(LoadResource, ReleaseOutcome)]
)

/** Per-resource load locks (R8-2), stored as items in the RunLedger table.
  *
  * Item (`recordType = load-lock-v1`), key from [[LoadLockKeys]]: `resourceKind`, the identity
  * components (`graphTargetId`, or `bucket` and `indexName`), `contentHash` over the identity only,
  * `holder` (`FREE` or an attempt token) and `holderRun` (the holding run's ID; NULL when FREE).
  * Every read decodes the item and checks its key, record type, identity and hash against the
  * requested resource; an item that fails any check, or a held item without a valid `holderRun`, is
  * never treated as free.
  *
  * `acquire(run, token, resources)` processes resources in canonical order. For each it creates the
  * FREE item if none exists, then classifies the lock on its first successful read: FREE gives a
  * compare-and-set to the token; `holder == token` with no possibly-applied write of this
  * invocation is HeldOnEntry; another token of the same run is adopted; another run is Refused. It
  * stops at the first resource not held, then rolls back, in reverse order, only the resources this
  * invocation classified NewlyAcquired or Uncertain, each by a compare-and-set on `holder == token`
  * and `holderRun == run`.
  *
  * Whether this invocation wrote a lock is tracked here, per resource, in its own bounded loop over
  * the shared [[Retrier]], rather than inferred from `ConditionalItemWriter.compareAndSet`, whose
  * `Unchanged` cannot tell "this invocation's own write after a lost acknowledgement" from "held on
  * entry" (record 001, F3). The state is one [[PendingWrite]]: set only by an UNKNOWN_OUTCOME
  * reply, cleared by ConditionFailed, by any other failure, and by every read that shows FREE or
  * another holder.
  *
  * Residual same-token ambiguity (record 001, L1): if two invocations share one token, an
  * UNKNOWN_OUTCOME FREE-to-token compare-and-set that did not apply, followed by reads failing
  * until the bound, is Uncertain, and its rollback (conditioned on that same token) can free a lock
  * the other invocation acquired. The current primitives cannot tell the two apart. To exclude it,
  * no two invocations may run concurrently with one token: a token is unique per running
  * invocation, not merely per attempt. Reusing a token after the earlier invocation has returned
  * (recovery path 1) is unaffected.
  *
  * `release(run, resources)` refuses, with no lock write, unless the ledger shows the run PUBLISHED
  * or ABANDONED. Both are terminal, so the ledger read cannot be invalidated before the lock write.
  *
  * There is no lease or expiry (record 001, L4).
  */
final class LoadLocks(
    port: ConditionalTablePort,
    tables: TableNames,
    retrier: Retrier,
    clock: Clock
) {

  import LoadLocks.*

  private val ledger = new RunLedgerStore(port, tables, retrier, clock)
  val table: String = ledger.table
  private val writer = new ConditionalItemWriter(port, table, retrier)

  def identityPayload(resource: LoadResource): WireValue =
    Enc.obj(
      (("resourceKind" -> Enc.str(LoadLockKeys.kindOf(resource))) +:
        LoadLockKeys.components(resource).map { case (f, v) => f -> Enc.str(v) })*
    )

  def identityHash(resource: LoadResource): String = ContentHash.ofWire(identityPayload(resource))

  /** The FREE lock item `acquire` creates when none exists. */
  def freeItem(resource: LoadResource): Item = {
    val key = LoadLockKeys.key(resource)
    Item(
      Map(
        KeySchema.PartitionKey -> AttrValue.S(key.pk),
        KeySchema.SortKey -> AttrValue.S(key.sk),
        CommonAttributes.RecordType -> AttrValue.S(RecordType),
        "resourceKind" -> AttrValue.S(LoadLockKeys.kindOf(resource)),
        CommonAttributes.ContentHash -> AttrValue.S(identityHash(resource)),
        Holder -> AttrValue.S(Free),
        HolderRun -> AttrValue.Null
      ) ++ LoadLockKeys.components(resource).map { case (f, v) => f -> AttrValue.S(v) }
    )
  }

  /** The holder state of a lock item, after every identity check. */
  def decode(item: Item, resource: LoadResource): Either[String, LockHolder] = {
    val f = new ItemFields(item)
    val expectedKey = LoadLockKeys.key(resource)
    for {
      _ <- f.recordType(RecordType)
      _ <- f.key(expectedKey)
      kind <- f.s("resourceKind")
      _ <- Either.cond(
        kind == LoadLockKeys.kindOf(resource),
        (),
        "resourceKind " + kind + " is not " + LoadLockKeys.kindOf(resource)
      )
      _ <- LoadLockKeys.components(resource).foldLeft[Either[String, Unit]](Right(())) {
        case (acc, (field, value)) =>
          acc.flatMap(_ =>
            f.s(field)
              .flatMap(stored =>
                Either.cond(
                  stored == value,
                  (),
                  "stored " + field + " " + stored + " is not the requested " + value
                )
              )
          )
      }
      _ <- f.contentHash(identityHash(resource))
      holder <- f.s(Holder)
      state <-
        if (holder == Free)
          item.get(HolderRun) match {
            case None | Some(AttrValue.Null) => Right(LockHolder.Free)
            case Some(other)                 => Left("a FREE lock carries holderRun " + other)
          }
        else
          for {
            _ <- AttemptToken.problem(holder).map("holder: " + _).toLeft(())
            raw <- item.get(HolderRun) match {
              case Some(AttrValue.S(s)) => Right(s)
              case other                => Left("a held lock has no holderRun (got " + other + ")")
            }
            run <- ItemFields.id(RunId, raw)
          } yield LockHolder.Held(holder, run)
    } yield state
  }

  private def requestProblems(resources: Vector[LoadResource]): Vector[String] =
    if (resources == null) Vector("resources must not be null")
    else {
      val each = resources.flatMap(LoadLockKeys.problems)
      Vector(
        Option.when(resources.isEmpty)("at least one resource is required"),
        Option.when(each.isEmpty && resources.distinct.size != resources.size)(
          "resources must be distinct"
        )
      ).flatten ++ each
    }

  /** Acquires every resource for `runId` under `attemptToken`, or none that this invocation newly
    * acquired. See the class documentation and STORAGE.md, "Load locks".
    */
  def acquire(
      runId: RunId,
      attemptToken: String,
      resources: Vector[LoadResource]
  ): AcquireResult = {
    val problems =
      Option.when(runId == null)("runId must not be null").toVector ++
        AttemptToken.problem(attemptToken).toVector ++ requestProblems(resources)
    if (problems.nonEmpty)
      AcquireResult(runId, attemptToken, Vector.empty, Some(problems.mkString("; ")))
    else {
      val ordered = resources.sorted(using LoadLockKeys.ordering)
      var stopped = false
      val classified = ordered.map { resource =>
        val c =
          if (stopped) LockClassification.NotAttempted
          else {
            val c = acquireOne(resource, runId, attemptToken)
            if (!c.isHeld) stopped = true
            c
          }
        (resource, c)
      }
      val rollbacks: Map[LoadResource, RollbackResult] =
        if (!stopped) Map.empty
        else
          classified.reverse.collect {
            case (r, LockClassification.NewlyAcquired | LockClassification.Uncertain(_)) =>
              r -> rollbackOne(r, runId, attemptToken)
          }.toMap
      AcquireResult(
        runId,
        attemptToken,
        classified.map { case (r, c) =>
          ResourceLock(r, LoadLockKeys.key(r), c, rollbacks.get(r))
        },
        None
      )
    }
  }

  /** Creates the FREE item when no item exists. None when an item exists or was created. */
  private def ensure(resource: LoadResource): Option[LockClassification] = {
    val key = LoadLockKeys.key(resource)
    retrier.run(_ => port.getItem(table, key)).result match {
      case Left(f)        => Some(LockClassification.Failed("reading " + key + ": " + f))
      case Right(Some(_)) => None
      case Right(None)    =>
        writer.createOnly(freeItem(resource)).outcome match {
          case ItemOutcome.Created | ItemOutcome.Unchanged => None
          case ItemOutcome.Rejected(reason)                =>
            Some(LockClassification.Refused("lock item " + key + ": " + reason, None))
          case ItemOutcome.Failed(f) =>
            Some(LockClassification.Failed("creating " + key + ": " + f))
        }
    }
  }

  private def acquireOne(
      resource: LoadResource,
      runId: RunId,
      token: String
  ): LockClassification =
    ensure(resource).getOrElse {
      val key = LoadLockKeys.key(resource)
      val hash = identityHash(resource)
      // The one write of this invocation that may be in effect: set only on an Applied (which
      // returns at once) or UNKNOWN_OUTCOME reply, cleared by ConditionFailed, by any other
      // failure, and by every read that shows a holder other than this token. A read failure
      // keeps it, because nothing was learned.
      var pending: PendingWrite = PendingWrite.NoWrite
      def sent(result: Either[StoreFailure, WriteAck], ifUnknown: PendingWrite)(
          applied: => LockClassification
      ): Either[StoreFailure, LockClassification] =
        result match {
          case Right(WriteAck.Applied)         => Right(applied)
          case Right(WriteAck.ConditionFailed) =>
            pending = PendingWrite.NoWrite
            Left(StoreFailure.transient("concurrent change at " + key + "; reading again"))
          case Left(f) =>
            pending =
              if (f.failureClass == FailureClass.UnknownOutcome) ifUnknown
              else PendingWrite.NoWrite
            Left(f)
        }
      val run = retrier.run { _ =>
        port.getItem(table, key).flatMap {
          case None =>
            Right(LockClassification.Refused("lock item " + key + " is missing", None))
          case Some(item) =>
            decode(item, resource) match {
              case Left(reason) =>
                Right(LockClassification.Refused("lock item " + key + " refused: " + reason, None))
              case Right(LockHolder.Free) =>
                // FREE: no earlier write of this invocation is in effect (R1-2).
                pending = PendingWrite.NoWrite
                sent(
                  port.updateItem(
                    table,
                    key,
                    Map(Holder -> AttrValue.S(token), HolderRun -> AttrValue.S(runId.value)),
                    Condition.All(
                      Vector(
                        Condition.AttributeEquals(Holder, AttrValue.S(Free)),
                        Condition.AttributeEquals(CommonAttributes.ContentHash, AttrValue.S(hash))
                      )
                    )
                  ),
                  PendingWrite.FromFree
                )(LockClassification.NewlyAcquired)
              case Right(LockHolder.Held(t, r)) if t == token =>
                if (r != runId)
                  Right(
                    LockClassification.Refused(
                      "lock " + key + " holds this attempt token for run " + r.value,
                      Some(r)
                    )
                  )
                else
                  Right(pending match {
                    case PendingWrite.NoWrite            => LockClassification.HeldOnEntry
                    case PendingWrite.FromFree           => LockClassification.NewlyAcquired
                    case PendingWrite.Adoption(previous) => LockClassification.Adopted(previous)
                  })
              case Right(LockHolder.Held(t, r)) if r == runId =>
                pending = PendingWrite.NoWrite
                sent(
                  port.updateItem(
                    table,
                    key,
                    Map(Holder -> AttrValue.S(token)),
                    held(t, runId, hash)
                  ),
                  PendingWrite.Adoption(t)
                )(LockClassification.Adopted(t))
              case Right(LockHolder.Held(_, r)) =>
                Right(
                  LockClassification.Refused("lock " + key + " is held by run " + r.value, Some(r))
                )
            }
        }
      }
      run.result match {
        case Right(c) => c
        case Left(f)  =>
          pending match {
            case PendingWrite.NoWrite  => LockClassification.Failed(key.toString + ": " + f)
            case PendingWrite.FromFree => LockClassification.Uncertain(f)
            case PendingWrite.Adoption(previous) =>
              LockClassification.AdoptionUncertain(previous, f)
          }
      }
    }

  private def held(token: String, runId: RunId, hash: String): Condition =
    Condition.All(
      Vector(
        Condition.AttributeEquals(Holder, AttrValue.S(token)),
        Condition.AttributeEquals(HolderRun, AttrValue.S(runId.value)),
        Condition.AttributeEquals(CommonAttributes.ContentHash, AttrValue.S(hash))
      )
    )

  private val freeSet: Map[String, AttrValue] =
    Map(Holder -> AttrValue.S(Free), HolderRun -> AttrValue.Null)

  private def rollbackOne(resource: LoadResource, runId: RunId, token: String): RollbackResult = {
    val key = LoadLockKeys.key(resource)
    val hash = identityHash(resource)
    val run = retrier.run { _ =>
      port.getItem(table, key).flatMap {
        case None       => Right(RollbackResult.NotHeld("<no item>", None))
        case Some(item) =>
          decode(item, resource) match {
            case Left(reason)           => Right(RollbackResult.RetainedUncertain(reason))
            case Right(LockHolder.Free) => Right(RollbackResult.RolledBack)
            case Right(LockHolder.Held(t, r)) if t == token && r == runId =>
              port.updateItem(table, key, freeSet, held(token, runId, hash)).flatMap {
                case WriteAck.Applied         => Right(RollbackResult.RolledBack)
                case WriteAck.ConditionFailed =>
                  Left(StoreFailure.transient("concurrent change at " + key + "; reading again"))
              }
            case Right(LockHolder.Held(t, r)) => Right(RollbackResult.NotHeld(t, Some(r)))
          }
      }
    }
    run.result.fold(f => RollbackResult.RetainedUncertain(key.toString + ": " + f), identity)
  }

  /** Releases this run's locks on `resources`, only when the run is PUBLISHED or ABANDONED. */
  def release(runId: RunId, resources: Vector[LoadResource]): ReleaseResult = {
    val problems =
      Option.when(runId == null)("runId must not be null").toVector ++ requestProblems(resources)
    if (problems.nonEmpty) ReleaseResult(runId, Some(problems.mkString("; ")), Vector.empty)
    else
      ledger.read(runId) match {
        case Left(reason) =>
          ReleaseResult(runId, Some("run ledger unreadable: " + reason), Vector.empty)
        case Right(None) =>
          ReleaseResult(runId, Some("no ledger entry for run " + runId.value), Vector.empty)
        case Right(Some(view)) if !ReleasableStates.contains(view.state) =>
          ReleaseResult(
            runId,
            Some(
              "run " + runId.value + " is " + view.state.wire +
                "; locks are released only in PUBLISHED or ABANDONED"
            ),
            Vector.empty
          )
        case Right(Some(_)) =>
          ReleaseResult(
            runId,
            None,
            resources.sorted(using LoadLockKeys.ordering).map(r => r -> releaseOne(r, runId))
          )
      }
  }

  private def releaseOne(resource: LoadResource, runId: RunId): ReleaseOutcome = {
    val key = LoadLockKeys.key(resource)
    val hash = identityHash(resource)
    var wrote = false
    val run = retrier.run { _ =>
      port.getItem(table, key).flatMap {
        case None       => Right(ReleaseOutcome.NoLockItem)
        case Some(item) =>
          decode(item, resource) match {
            case Left(reason) =>
              Right(ReleaseOutcome.Refused("lock item " + key + " refused: " + reason, None))
            case Right(LockHolder.Free) =>
              Right(if (wrote) ReleaseOutcome.Released else ReleaseOutcome.AlreadyFree)
            case Right(LockHolder.Held(t, r)) if r == runId =>
              // `wrote` means "this call's last write may have applied": only an UNKNOWN_OUTCOME
              // reply sets it; Applied returns at once (R1-3).
              port.updateItem(table, key, freeSet, held(t, runId, hash)) match {
                case Right(WriteAck.Applied)         => Right(ReleaseOutcome.Released)
                case Right(WriteAck.ConditionFailed) =>
                  wrote = false
                  Left(StoreFailure.transient("concurrent change at " + key + "; reading again"))
                case Left(f) =>
                  wrote = f.failureClass == FailureClass.UnknownOutcome
                  Left(f)
              }
            case Right(LockHolder.Held(_, r)) =>
              Right(ReleaseOutcome.Refused("lock " + key + " is held by run " + r.value, Some(r)))
          }
      }
    }
    run.result.fold(f => ReleaseOutcome.Failed(key.toString + ": " + f), identity)
  }
}

object LoadLocks {

  val RecordType = "load-lock-v1"
  val Free = "FREE"
  val Holder = "holder"
  val HolderRun = "holderRun"

  val ReleasableStates: Set[RunState] = Set(RunState.Published, RunState.Abandoned)
}

/** The write of one `acquire` step that may be in effect: none, a FREE-to-token compare-and-set, or
  * an adoption from `previous`. It decides how a later read of `holder == token` is classified.
  */
private[dynamodb] enum PendingWrite {
  case NoWrite
  case FromFree
  case Adoption(previous: String)
}

/** The decoded holder state of a lock item. */
enum LockHolder {
  case Free
  case Held(token: String, run: RunId)
}
