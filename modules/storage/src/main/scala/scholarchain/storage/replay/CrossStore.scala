package scholarchain.storage.replay

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.*
import scholarchain.storage.s3.*

/** The result of loading and verifying one store's part of a run. `verified` is true only after the
  * loader read its writes back from the store.
  */
final case class StageResult(verified: Boolean, counts: WriteCounts, reasons: Vector[String])

/** One store's loader as the coordinator drives it. It must be idempotent over retained backend
  * state: running it again after a crash, a failure, or a success is safe.
  */
trait StageLoader {
  def store: StoreKind
  def loadAndVerify(): StageResult
}

/** What the coordinator did for one stage. */
final case class StageAction(store: StoreKind, action: String, result: Option[StageResult])

enum CrossStoreState {
  case Published
  case NotPublished(reasons: Vector[String])
}

final case class CrossStoreReport(
    runId: RunId,
    ledger: Vector[ItemResult],
    stages: Vector[StageAction],
    pointer: Option[ItemResult],
    state: CrossStoreState,
    presence: Vector[(StoreKind, PresenceResult)] = Vector.empty
) {
  def published: Boolean = state == CrossStoreState.Published
}

/** The cross-store publication rule.
  *
  * There is NO cross-store atomic transaction. Each store commits on its own; the RunLedger records
  * per-store stage states; consumers trust a run only through the run publication pointer, which is
  * written LAST.
  *
  *   1. Create the ledger run (PLANNED) and one PENDING stage per required store, create-only.
  *   2. Move the run to LOADING (from PLANNED, or from FAILED for recovery).
  *   3. For each store in [[CrossStorePublisher.PublicationOrder]] (S3, NEPTUNE, S3_VECTORS,
  *      DYNAMODB): skip a VERIFIED stage; otherwise move it to LOADING, run its loader, which loads
  *      idempotently and reads its writes back, then LOADED and VERIFIED. A failed stage moves to
  *      FAILED, the run moves to FAILED, and publication stops.
  *   4. Move the run to VALIDATING, then PUBLISHED; the ledger refuses PUBLISHED unless every
  *      required stage is VERIFIED.
  *   5. Write the run publication pointer create-only: reports `runs/run=<runId>/_PUBLISHED.json`.
  *
  * Recovery is the same call with a fresh coordinator over retained state: the ledger, not memory,
  * says which stages are done, and every loader is idempotent, so a crash at any point is resumed
  * by rerunning. A crash after PUBLISHED and before the pointer is completed by writing the
  * pointer.
  *
  * Since WO-7C-3 the whole-run dispatch is internal: the production entry point is
  * [[GuardedRunCoordinator.execute]], which records the target set, takes the load locks and runs
  * the whole-plan pre-write guard before it calls `publish`. The run gate (`isPublished`) stays
  * public.
  */
final class CrossStorePublisher(
    ledger: RunLedgerStore,
    objects: ObjectStorePort,
    zones: ZoneMap,
    retrier: Retrier
) extends PublishedRuns {

  private val writer = new ImmutableObjectWriter(objects, retrier)

  def pointerRelativeKey(runId: RunId): String = "runs/run=" + runId.value + "/_PUBLISHED.json"

  def pointerRef(runId: RunId): ObjectRef =
    ArtifactKeys.ref(zones, LogicalZone.Reports, pointerRelativeKey(runId))

  def pointerBytes(entry: RunLedgerEntry): ByteContent =
    ByteContent.utf8(
      CanonicalJson.pretty(
        Enc.obj(
          "schemaVersion" -> Enc.str(CrossStorePublisher.PointerSchema),
          "runId" -> Enc.str(entry.runId.value),
          "planHash" -> Enc.str(entry.planHash),
          "ledgerContentHash" -> Enc.str(entry.contentHash),
          "publicationOrder" -> Enc.strings(
            CrossStorePublisher.PublicationOrder.filter(entry.requiredStores.contains).map(_.wire)
          )
        )
      )
    )

  /** Whether a run is consumable: its publication pointer exists with the expected bytes. */
  def isPublished(entry: RunLedgerEntry): Either[String, Boolean] =
    objects.get(pointerRef(entry.runId)).left.map(_.toString).map {
      case None    => false
      case Some(o) => o.content == pointerBytes(entry)
    }

  /** The runtime gate by run ID alone: the ledger holds the run in state PUBLISHED, and its
    * publication pointer exists with exactly the bytes the ledger's run identity gives. A run that
    * is loaded in some stores but not published, or published in the ledger without its pointer (a
    * crash before the pointer), is not published.
    */
  def isPublished(runId: RunId): Either[String, Boolean] =
    ledger.read(runId).flatMap {
      case None                                     => Right(false)
      case Some(v) if v.state != RunState.Published => Right(false)
      case Some(v)                                  => isPublished(v.entry)
    }

  /** Writes, or confirms, the run publication pointer create-only: Created, Unchanged for identical
    * bytes, Rejected for a conflicting pointer, Failed when the outcome stays unresolved. The one
    * pointer write of [[publish]], and of the PUBLISHED terminal replay of
    * [[GuardedRunCoordinator.execute]].
    */
  private[storage] def completePointer(entry: RunLedgerEntry): ItemResult =
    writer.write(pointerRef(entry.runId), pointerBytes(entry))

  /** The internal, unguarded whole-run dispatch (WO-7C-3). Only [[GuardedRunCoordinator.execute]]
    * calls it, after the target locks are held and the whole-plan pre-write guard has passed; it is
    * not a production entry point. Since WO-7C-4 it calls `verifyPresent` on every stage, VERIFIED
    * ones included, before LOADING -> VALIDATING and before VALIDATING -> PUBLISHED; missing data
    * moves the run to FAILED with no PUBLISHED transition and no pointer.
    */
  private[storage] def publish(
      entry: RunLedgerEntry,
      loaders: Vector[PlannedStageLoader]
  ): CrossStoreReport = {
    val ledgerLog = Vector.newBuilder[ItemResult]
    val actions = Vector.newBuilder[StageAction]
    val presence = Vector.newBuilder[(StoreKind, PresenceResult)]
    def stop(reason: String): CrossStoreReport =
      CrossStoreReport(
        entry.runId,
        ledgerLog.result(),
        actions.result(),
        None,
        CrossStoreState.NotPublished(Vector(reason)),
        presence.result()
      )
    def step(r: ItemResult): Boolean = {
      ledgerLog += r
      r.outcome.succeeded
    }
    val byStore = loaders.map(l => l.store -> l).toMap
    if (byStore.keySet != entry.requiredStores.toSet || byStore.size != loaders.size)
      return stop("loaders must cover the required stores exactly once")

    val created = ledger.create(entry)
    ledgerLog ++= created
    if (!created.forall(_.outcome.succeeded)) return stop("ledger create failed: " + created)

    ledger.read(entry.runId) match {
      case Left(m)        => stop("ledger read failed: " + m)
      case Right(None)    => stop("ledger run missing after create")
      case Right(Some(v)) =>
        val start: Either[String, Boolean] = v.state match {
          case RunState.Published  => Right(false)
          case RunState.Abandoned  => Left("run is ABANDONED")
          case RunState.Validating => Right(false)
          case RunState.Loading    => Right(true)
          case RunState.Planned    =>
            Either.cond(
              step(ledger.transition(entry.runId, RunState.Planned, RunState.Loading)),
              true,
              "PLANNED -> LOADING refused"
            )
          case RunState.Failed =>
            Either.cond(
              step(ledger.transition(entry.runId, RunState.Failed, RunState.Loading)),
              true,
              "FAILED -> LOADING refused"
            )
        }
        start match {
          case Left(reason)      => stop(reason)
          case Right(loadStages) =>
            val stagesOk: Either[String, Unit] =
              if (!loadStages) Right(())
              else
                ledger.stages(entry.runId) match {
                  case Left(m)      => Left("ledger stages unreadable: " + m)
                  case Right(found) =>
                    val stateOf = found.toMap
                    CrossStorePublisher.PublicationOrder
                      .filter(byStore.contains)
                      .foldLeft[Either[String, Unit]](Right(())) { (acc, store) =>
                        acc.flatMap { _ =>
                          stateOf.get(store) match {
                            case None => Left("no ledger stage for " + store.wire)
                            case Some(StageState.Verified) =>
                              actions += StageAction(store, "skipped: VERIFIED", None)
                              Right(())
                            case Some(state) =>
                              val entered = state match {
                                case StageState.Pending =>
                                  step(
                                    ledger.transitionStage(
                                      entry.runId,
                                      store,
                                      StageState.Pending,
                                      StageState.Loading
                                    )
                                  )
                                case StageState.Failed =>
                                  step(
                                    ledger.transitionStage(
                                      entry.runId,
                                      store,
                                      StageState.Failed,
                                      StageState.Loading
                                    )
                                  )
                                case _ => true
                              }
                              if (!entered) Left("stage " + store.wire + " could not enter LOADING")
                              else {
                                val result = byStore(store).loadAndVerify()
                                actions += StageAction(
                                  store,
                                  "loaded from " + state.wire,
                                  Some(result)
                                )
                                val from =
                                  if (state == StageState.Loaded) StageState.Loaded
                                  else StageState.Loading
                                if (!result.verified) {
                                  step(
                                    ledger
                                      .transitionStage(entry.runId, store, from, StageState.Failed)
                                  )
                                  step(
                                    ledger
                                      .transition(entry.runId, RunState.Loading, RunState.Failed)
                                  )
                                  Left(
                                    "stage " + store.wire + " failed: " + result.reasons
                                      .mkString("; ")
                                  )
                                } else {
                                  val loaded =
                                    from == StageState.Loaded ||
                                      step(
                                        ledger.transitionStage(
                                          entry.runId,
                                          store,
                                          StageState.Loading,
                                          StageState.Loaded
                                        )
                                      )
                                  val verified = loaded &&
                                    step(
                                      ledger.transitionStage(
                                        entry.runId,
                                        store,
                                        StageState.Loaded,
                                        StageState.Verified
                                      )
                                    )
                                  Either.cond(
                                    verified,
                                    (),
                                    "stage " + store.wire + " could not be marked VERIFIED"
                                  )
                                }
                              }
                          }
                        }
                      }
                }
            stagesOk match {
              case Left(reason) => stop(reason)
              case Right(_)     =>
                // WO-7C-4: every stage's required data, VERIFIED stages included, is read back
                // through the stage's own inputs and ports before LOADING -> VALIDATING and again
                // before VALIDATING -> PUBLISHED. Missing data moves the run to FAILED (both
                // transitions are supported); nothing is published and no pointer is written.
                def present(from: RunState, when: String): Either[String, Unit] = {
                  val checked = CrossStorePublisher.PublicationOrder.flatMap(s =>
                    byStore.get(s).map(l => s -> l.verifyPresent())
                  )
                  presence ++= checked
                  val missing = checked.collect {
                    case (s, p) if !p.present => s.wire + ": " + p.reasons.mkString("; ")
                  }
                  if (missing.isEmpty) Right(())
                  else {
                    step(ledger.transition(entry.runId, from, RunState.Failed))
                    Left("required data not present " + when + ": " + missing.mkString(" | "))
                  }
                }
                def publishTransition(): Either[String, Unit] =
                  Either.cond(
                    step(ledger.transition(entry.runId, RunState.Validating, RunState.Published)),
                    (),
                    "run could not be PUBLISHED"
                  )
                val result: Either[String, Unit] = v.state match {
                  case RunState.Published  => Right(())
                  case RunState.Validating =>
                    present(RunState.Validating, "before VALIDATING -> PUBLISHED")
                      .flatMap(_ => publishTransition())
                  case _ =>
                    for {
                      _ <- present(RunState.Loading, "before LOADING -> VALIDATING")
                      _ <- Either.cond(
                        step(ledger.transition(entry.runId, RunState.Loading, RunState.Validating)),
                        (),
                        "run could not be PUBLISHED"
                      )
                      _ <- present(RunState.Validating, "before VALIDATING -> PUBLISHED")
                      _ <- publishTransition()
                    } yield ()
                }
                result match {
                  case Left(reason) => stop(reason)
                  case Right(_)     =>
                    val p = completePointer(entry)
                    CrossStoreReport(
                      entry.runId,
                      ledgerLog.result(),
                      actions.result(),
                      Some(p),
                      if (p.outcome.succeeded) CrossStoreState.Published
                      else
                        CrossStoreState.NotPublished(
                          Vector("publication pointer not written: " + p)
                        ),
                      presence.result()
                    )
                }
            }
        }
    }
  }
}

object CrossStorePublisher {

  val PointerSchema = "storage-run-publication-v1"

  /** Authoritative objects and evidence first (S3), then the graph whose edges point into S3, then
    * vectors whose text is in S3, then the runtime tables that register the published artifacts.
    */
  val PublicationOrder: Vector[StoreKind] =
    Vector(StoreKind.S3, StoreKind.Neptune, StoreKind.S3Vectors, StoreKind.DynamoDb)
}
