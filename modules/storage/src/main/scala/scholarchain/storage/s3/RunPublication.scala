package scholarchain.storage.s3

import scholarchain.domain.*
import scholarchain.storage.common.*

/** One artifact a run publishes: its stable identity, the file name and schema revision of this
  * version, the exact bytes, the number of records they hold, source references, and evidence
  * objects it depends on.
  */
final case class ArtifactSpec(
    id: ArtifactId,
    fileName: String,
    schemaRevision: String,
    content: ByteContent,
    recordCount: Long,
    sourceRefs: Vector[String],
    evidenceRefs: Vector[EvidenceRef]
)

/** Everything one run publishes to ordinary object storage. */
final case class RunPlan(
    runId: RunId,
    snapshot: String,
    schemaRevision: String,
    policyRevision: String,
    window: TimeWindow,
    artifacts: Vector[ArtifactSpec]
) {

  def relativeKeyOf(spec: ArtifactSpec): String =
    ArtifactKeys.artifactRelativeKey(spec.id, spec.schemaRevision, runId, spec.fileName)

  /** A pinned reference to another artifact of this plan, for use as an evidence reference. */
  def evidenceRefTo(id: ArtifactId): Option[EvidenceRef] =
    artifacts.find(_.id == id).map(s => EvidenceRef(id.zone, relativeKeyOf(s), s.content.checksum))

  /** The manifest this plan publishes, or every reason the plan is invalid. */
  def manifest: Either[Vector[ValidationError], RunManifest] = {
    val entries = artifacts.zipWithIndex.map { case (s, i) =>
      ManifestArtifact
        .create(
          s.id.zone,
          s.id.name,
          s.schemaRevision,
          s.fileName,
          relativeKeyOf(s),
          s.content.checksum,
          s.content.size.toLong,
          s.recordCount,
          s.sourceRefs,
          s.evidenceRefs
        )
        .left
        .map(_.map(e => ValidationError("artifacts[" + i + "]." + e.path, e.message)))
    }
    val entryErrors = entries.flatMap(_.left.toOption.getOrElse(Vector.empty))
    val selfRefs = artifacts.zipWithIndex.collect {
      case (s, i)
          if s.evidenceRefs.exists(r => r.zone == s.id.zone && r.relativeKey == relativeKeyOf(s)) =>
        ValidationError(
          "artifacts[" + i + "].evidenceRefs",
          "an artifact cannot be its own evidence"
        )
    }
    val refErrors = artifacts.zipWithIndex.flatMap { case (s, i) =>
      s.evidenceRefs
        .flatMap { r =>
          EvidenceRef
            .create(r.zone, r.relativeKey, r.contentChecksum)
            .left
            .toOption
            .getOrElse(Vector.empty)
        }
        .map(e => ValidationError("artifacts[" + i + "].evidenceRefs." + e.path, e.message))
    }
    val errors = entryErrors ++ selfRefs ++ refErrors
    if (errors.nonEmpty) Left(errors)
    else
      RunManifest.create(
        runId,
        snapshot,
        schemaRevision,
        policyRevision,
        window,
        entries.collect { case Right(a) =>
          a
        }
      )
  }
}

/** Whether a run became consumable. */
enum PublicationState {
  case Published
  case NotPublished(reasons: Vector[String])
}

/** What one publish call did, item by item, and the final state. */
final case class PublicationReport(
    runId: RunId,
    artifacts: Vector[ItemResult],
    manifest: Option[ItemResult],
    completion: Option[ItemResult],
    state: PublicationState
) {
  def results: Vector[ItemResult] = artifacts ++ manifest.toVector ++ completion.toVector
  def counts: WriteCounts = WriteCounts.of(results)
  def published: Boolean = state == PublicationState.Published
}

/** Writes immutable objects: create-only, retried under the policy, decided by reading back.
  *
  *   - Written: Created.
  *   - 412 and identical bytes stored: Unchanged (identical replay, or this load's own write after
  *     a lost acknowledgement).
  *   - 412 and different bytes stored: Rejected; the existing object is never replaced.
  *   - A permanent store failure: Rejected. Retryable failures past the bound: Failed.
  */
final class ImmutableObjectWriter(store: ObjectStorePort, retrier: Retrier) {

  def write(ref: ObjectRef, content: ByteContent): ItemResult = {
    val run = retrier.run { _ =>
      store.putIfAbsent(ref, content).flatMap {
        case PutOutcome.Written(_)         => Right(ItemOutcome.Created)
        case PutOutcome.PreconditionFailed =>
          store.get(ref).flatMap {
            case None =>
              Left(
                StoreFailure.transient("412 for " + ref + " but no object is readable; retrying")
              )
            case Some(existing) if existing.content.checksum == content.checksum =>
              Right(ItemOutcome.Unchanged)
            case Some(existing) =>
              Right(
                ItemOutcome.Rejected(
                  "conflict: " + ref + " already holds " + existing.content.checksum + ", not " +
                    content.checksum
                )
              )
          }
      }
    }
    val outcome = run.result match {
      case Right(o)                                                      => o
      case Left(f) if f.failureClass == FailureClass.PermanentValidation =>
        ItemOutcome.Rejected(f.toString)
      case Left(f) => ItemOutcome.Failed(f)
    }
    ItemResult(ref.toString, outcome, run.attempts)
  }
}

/** Publishes one run to ordinary object storage.
  *
  * Order: (1) validate the plan, writing nothing if it is invalid; (2) write every artifact
  * create-only; (3) read every artifact and every evidence object back and check its checksum; (4)
  * write the run manifest; (5) write the completion pointer LAST. A run with no completion pointer
  * is not consumable, whatever else exists. Recovery is a fresh call with the same plan: objects
  * already present with identical bytes are Unchanged, missing ones are Created. No in-memory
  * record of earlier calls is used; only the backend state decides.
  */
final class S3RunPublisher(store: ObjectStorePort, zones: ZoneMap, retrier: Retrier) {

  private val writer = new ImmutableObjectWriter(store, retrier)

  private def read(ref: ObjectRef): Either[String, Option[StoredObject]] =
    retrier.run(_ => store.get(ref)).result.left.map(f => "read " + ref + " failed: " + f)

  private def verify(plan: RunPlan): Vector[String] = {
    val artifactProblems = plan.artifacts.flatMap { s =>
      val ref = ArtifactKeys.ref(zones, s.id.zone, plan.relativeKeyOf(s))
      read(ref) match {
        case Left(message) => Vector(message)
        case Right(None)   => Vector("artifact missing after write: " + ref)
        case Right(Some(o)) if o.content.checksum != s.content.checksum =>
          Vector("artifact checksum mismatch at " + ref + ": " + o.content.checksum)
        case Right(Some(_)) => Vector.empty
      }
    }
    val evidenceProblems = plan.artifacts.flatMap(_.evidenceRefs).distinct.flatMap { e =>
      val ref = ArtifactKeys.ref(zones, e.zone, e.relativeKey)
      read(ref) match {
        case Left(message) => Vector(message)
        case Right(None)   => Vector("evidence object missing: " + ref)
        case Right(Some(o)) if o.content.checksum != e.contentChecksum =>
          Vector(
            "evidence checksum mismatch at " + ref + ": expected " + e.contentChecksum + ", found " +
              o.content.checksum
          )
        case Right(Some(_)) => Vector.empty
      }
    }
    artifactProblems ++ evidenceProblems
  }

  private def failures(results: Vector[ItemResult]): Vector[String] =
    results.collect {
      case ItemResult(k, ItemOutcome.Rejected(reason), _) => "rejected " + k + ": " + reason
      case ItemResult(k, ItemOutcome.Failed(f), _)        => "failed " + k + ": " + f
    }

  def publish(plan: RunPlan): PublicationReport =
    plan.manifest match {
      case Left(errors) =>
        val rejected = plan.artifacts.map(s =>
          ItemResult(s.id.toString, ItemOutcome.Rejected("invalid plan"), 0)
        )
        PublicationReport(
          plan.runId,
          rejected,
          None,
          None,
          PublicationState.NotPublished(errors.map(_.toString))
        )
      case Right(manifest) =>
        val written = plan.artifacts.map { s =>
          writer.write(ArtifactKeys.ref(zones, s.id.zone, plan.relativeKeyOf(s)), s.content)
        }
        val writeProblems = failures(written)
        if (writeProblems.nonEmpty)
          PublicationReport(
            plan.runId,
            written,
            None,
            None,
            PublicationState.NotPublished(writeProblems)
          )
        else {
          val verifyProblems = verify(plan)
          if (verifyProblems.nonEmpty)
            PublicationReport(
              plan.runId,
              written,
              None,
              None,
              PublicationState.NotPublished(verifyProblems)
            )
          else {
            val manifestBytes = manifest.bytes
            val manifestKey = ArtifactKeys.manifestRelativeKey(plan.runId)
            val m =
              writer.write(ArtifactKeys.ref(zones, LogicalZone.Reports, manifestKey), manifestBytes)
            if (!m.outcome.succeeded)
              PublicationReport(
                plan.runId,
                written,
                Some(m),
                None,
                PublicationState.NotPublished(failures(Vector(m)))
              )
            else {
              val pointer =
                CompletionPointer(
                  plan.runId,
                  manifestKey,
                  manifestBytes.checksum,
                  plan.artifacts.size.toLong
                )
              val p = writer.write(
                ArtifactKeys
                  .ref(zones, LogicalZone.Reports, ArtifactKeys.completionRelativeKey(plan.runId)),
                pointer.bytes
              )
              val state =
                if (p.outcome.succeeded) PublicationState.Published
                else PublicationState.NotPublished(failures(Vector(p)))
              PublicationReport(plan.runId, written, Some(m), Some(p), state)
            }
          }
        }
    }
}

/** A run that a reader opened through its completion pointer. */
final case class PublishedRun(pointer: CompletionPointer, manifest: RunManifest)

/** Reads published runs. It reads ONLY through a completion pointer: a run without one is not
  * consumable, and every object read is checked against the checksum the manifest pins.
  */
final class S3RunReader(store: ObjectStorePort, zones: ZoneMap) {

  private def fetch(ref: ObjectRef): Either[String, ByteContent] =
    store.get(ref) match {
      case Left(f)        => Left("read " + ref + " failed: " + f)
      case Right(None)    => Left("missing object " + ref)
      case Right(Some(o)) => Right(o.content)
    }

  private def text(content: ByteContent, what: String): Either[String, String] =
    content.decodeUtf8.left.map(what + ": " + _)

  def open(runId: RunId): Either[String, PublishedRun] = {
    val pointerRef =
      ArtifactKeys.ref(zones, LogicalZone.Reports, ArtifactKeys.completionRelativeKey(runId))
    for {
      pointerBytes <- store.get(pointerRef) match {
        case Left(f)     => Left("read " + pointerRef + " failed: " + f)
        case Right(None) => Left("run " + runId.value + " is not consumable: no completion pointer")
        case Right(Some(o)) => Right(o.content)
      }
      pointerText <- text(pointerBytes, "completion pointer")
      pointer <- CompletionPointer
        .read(pointerText)
        .left
        .map(e => "completion pointer: " + e.mkString("; "))
      _ <- Either.cond(
        pointer.runId == runId,
        (),
        "completion pointer names run " + pointer.runId.value
      )
      manifestBytes <- fetch(
        ArtifactKeys.ref(zones, LogicalZone.Reports, pointer.manifestRelativeKey)
      )
      _ <- Either.cond(
        manifestBytes.checksum == pointer.manifestChecksum,
        (),
        "manifest checksum " + manifestBytes.checksum + " differs from the pointer's " + pointer.manifestChecksum
      )
      manifestText <- text(manifestBytes, "manifest")
      manifest <- RunManifest.read(manifestText).left.map(e => "manifest: " + e.mkString("; "))
      _ <- Either.cond(manifest.runId == runId, (), "manifest names run " + manifest.runId.value)
      _ <- Either.cond(
        manifest.artifacts.size.toLong == pointer.artifactCount,
        (),
        "manifest lists " + manifest.artifacts.size + " artifacts, pointer says " + pointer.artifactCount
      )
    } yield PublishedRun(pointer, manifest)
  }

  /** The bytes of one artifact of a published run, checked against the manifest checksum. */
  def read(run: PublishedRun, id: ArtifactId): Either[String, ByteContent] =
    for {
      entry <- run.manifest
        .find(id)
        .toRight("artifact " + id + " is not in run " + run.manifest.runId.value)
      bytes <- fetch(ArtifactKeys.ref(zones, entry.zone, entry.relativeKey))
      _ <- Either.cond(
        bytes.checksum == entry.contentChecksum,
        (),
        "checksum mismatch for " + id + ": " + bytes.checksum + ", manifest pins " + entry.contentChecksum
      )
    } yield bytes

  /** The complete supporting-work set of an edge, resolved through its `supportingWorksPointer` in
    * this run. The edge must belong to this run: its `provenance.runId` must equal the run the
    * manifest names, because the pointer itself names no run and another run may hold a different
    * set of the same size for the same edge ID (contract point P6-4: graph artifacts are published
    * under the run that produced them). The set must hold exactly `jointPublicationCount` works and
    * contain every representative work.
    */
  def resolveSupportingWorks(
      run: PublishedRun,
      edge: CoauthorEdge
  ): Either[String, Vector[WorkId]] =
    for {
      _ <- Either.cond(
        edge.provenance.runId == run.manifest.runId,
        (),
        "edge " + edge.edgeId.value + " was produced by run " + edge.provenance.runId.value +
          "; its supporting works are not resolved in run " + run.manifest.runId.value
      )
      pointer <- edge.supportingWorksPointer.toRight(
        "edge " + edge.edgeId.value + " has no supportingWorksPointer"
      )
      id <- ArtifactId.fromPointer(pointer).left.map(_.mkString("; "))
      bytes <- read(run, id)
      body <- text(bytes, "supporting works")
      sets <- body.linesIterator
        .filter(_.nonEmpty)
        .toVector
        .foldLeft[Either[String, Vector[SupportingWorks]]](
          Right(Vector.empty)
        ) { (acc, line) =>
          acc.flatMap(v =>
            SupportingWorks
              .read(line)
              .left
              .map(e => "supporting works: " + e.mkString("; "))
              .map(v :+ _)
          )
        }
      set <- sets.filter(_.edgeId == edge.edgeId) match {
        case Vector(one) => Right(one)
        case Vector()    => Left("no supporting-work set for edge " + edge.edgeId.value)
        case _           => Left("more than one supporting-work set for edge " + edge.edgeId.value)
      }
      _ <- Either.cond(
        set.workIds.size.toLong == edge.jointPublicationCount,
        (),
        "edge " + edge.edgeId.value + " has " + set.workIds.size + " supporting works, count " + edge.jointPublicationCount
      )
      _ <- Either.cond(
        edge.representativeWorkIds.forall(set.workIds.contains),
        (),
        "a representative work of edge " + edge.edgeId.value + " is not in its supporting set"
      )
    } yield set.workIds
}
