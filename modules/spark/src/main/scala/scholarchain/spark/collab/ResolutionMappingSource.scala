package scholarchain.spark.collab

import java.nio.file.Path

import org.apache.spark.rdd.RDD
import org.apache.spark.sql.{Dataset, SparkSession}

import scholarchain.domain.{
  AuthorshipRecord,
  ResolutionCompletion,
  ResolutionUpstreamRole,
  RrcUpstream,
  RunId
}
import scholarchain.spark.ResolutionReader
import scholarchain.spark.ResolutionReader.ValidatedResolution

/** The production `MentionMapping` (gate G1): the `authorship-v1` records of one published
  * version-paired researcher-resolution run (J11), as validated by `ResolutionReader`.
  *
  * SOURCE. Built only from a `ResolutionReader.ValidatedResolution` obtained through
  * `ResolutionReader.open` (schema-paired production acceptance) or, in v1 tests only, the reader's
  * test seam, whose result the test passes to `fromReader`. There is no other parser: the rows are
  * a narrow `map` over the reader's `authorships` RDD, so every record passed the reader's checks
  * (a) to (g) and no record returns to the driver.
  *
  * TWO IDENTITIES, never compared with each other:
  *   - opening identity: the J11 run's OWN `runId` and its snapshot (a composite such as
  *     `2026-10-03__openalex-venue-year-2026-11-11`). Only the reader uses them (WRONG_RUN_ID,
  *     WRONG_SNAPSHOT).
  *   - binding identity: the completion's single `upstreams` entry of role DBLP_EXTRACT, whose
  *     `runId` and `snapshot` (for example `2026-10-03`) become `boundUpstreamRunId` and
  *     `boundSnapshot`. Not exactly one such entry: MAPPING_UPSTREAM_INVALID. When the caller
  *     passes the export's expected binding (the J09 manifest's `run.upstream`), it is compared
  *     with this one here (MAPPING_NOT_BOUND); `CollabGraph.build` repeats its own unchanged
  *     binding check.
  *
  * PROVENANCE. kind RESOLUTION; label and policyVersion the completion's `policyVersion` (the codec
  * explicitly pairs the v1/v2 schema and label); `policySha256` the completion's value, which the
  * reader's check (b) accepted against the set it was given; `evidenceClass` the completion's;
  * `mappingRunId` the J11 runId; `contentOrigin` RESOLUTION_RUN, declared explicitly; no
  * `contentSha256` (no digest of any kind is computed over the run). `CollabGraph.build` still
  * applies `MentionMapping.labelProblem`, so a run accepted only by a test set is refused there.
  *
  * ROWS. One `MappingRow` per `authorship-v1` record: its mentionId, workId, the `resolution` wire
  * value and the researcherId. A null `resolution` (policy section 6.3: UNCOVERED, "not evaluated")
  * becomes `UNCOVERED`; ACCEPTED, REJECTED, UNRESOLVED and CONFLICT keep their wire value. The pair
  * (resolution, researcherId) is copied as it is and never repaired: a record that broke the
  * authorship-v1 rule (ACCEPTED without a researcher, or a researcher on another status) cannot be
  * decoded by the codec, so the reader refuses the run with RECORD_DECODE_FAILED; and were such a
  * pair ever to reach `rowOf`, it would stay ACCEPTED-without-researcher (or keep its researcher),
  * never UNCOVERED, so `CollabGraph.build` refuses it as MAPPING_ROW_INVALID.
  *
  * SCOPE. `open` applies NO ROW FILTER: every authorship record of the run is a row, whatever its
  * source. A J11 run also holds the authorships of non-DBLP (for example OpenAlex) mentions; those
  * name works that are not in a J09 export, so `CollabGraph.build` refuses such an unprojected
  * mapping with MAPPING_ROW_MISMATCH (fail closed). `project` (SP-PROJ-1, owner order record 17) is
  * the explicit scope step: over this already validated source and one J09 export it applies
  * `ResolutionMappingProjection` (schema-backed source discriminator, declared non-DBLP exclusion,
  * DBLP binding and exact export coverage) and returns either a projected source, whose rows are
  * the matched DBLP rows and whose provenance carries the rule's diagnostics (recorded in manifest
  * revision v2), or the typed refusal MAPPING_PROJECTION_REFUSED listing every error category with
  * its count. `openProjected` is `open` then `project`; `CollabGraphJob.ProductionResolver` uses
  * it.
  *
  * PINNING AND ITS LIMITS. The resolution input is pinned by the reader: the completion's listed
  * files, each read once with its byte count and SHA-256 checked against the completion, and the
  * persisted result re-checked on any re-read. The completion's own bytes are hashed by the reader
  * (`ValidatedResolution.completionSha256`, SP-G4-1R R3); only a G4 run records that SHA-256 (in
  * the v3-g4 `evidence.lineage`, compared by the R4 verifier), v1 and v2 manifests do not. Outside
  * the reader's guarantee: the outcome's `resolutionRunCompletionSha256` is not compared; upstream
  * runs (the DBLP_EXTRACT run included) are not reopened, so `completionSha256` of the upstream is
  * not verified here; the policy bytes are not read (only their SHA-256 string is checked against
  * the accepted set); local POSIX only.
  */
final class ResolutionMappingSource private (
    val validated: ValidatedResolution,
    val binding: ResolutionMappingSource.ExtractionBinding,
    val provenance: MappingProvenance,
    val scope: Option[ResolutionMappingProjection.Scope]
) extends MentionMapping {

  /** Unprojected: one row per record. Projected: the in-scope DBLP rows only, which a projection
    * with no error proved to be exactly the matched rows (one per export mention).
    */
  def rows(spark: SparkSession): Dataset[MappingRow] = {
    import spark.implicits._
    scope match {
      case None => spark.createDataset(ResolutionMappingSource.mappingRows(validated.authorships))
      case Some(s) =>
        spark.createDataset(ResolutionMappingProjection.projectedRows(validated.authorships, s))
    }
  }

  /** The projection's diagnostics when this source is projected (also in `provenance`). */
  def projection: Option[ResolutionMappingProjection.Diagnostics] = provenance.projection

  /** Releases the reader's cached records (the RDDs stay usable and re-check on recompute). */
  def release(): Unit = validated.unpersist()
}

object ResolutionMappingSource {

  /** The representation of a null `resolution` (policy `researcher-resolution-v1` section 6.3). */
  val Uncovered: String = "UNCOVERED"

  /** A DBLP extraction run and its own snapshot: what a J09 export's `run.upstream` names, and what
    * a J11 completion's DBLP_EXTRACT upstream names.
    */
  final case class ExtractionBinding(runId: String, snapshot: String) {
    def render: String = runId + " / " + snapshot
  }

  /** A typed refusal. `code` is a `CollabRefusal` code; `readerCode` is the reader's own code when
    * the reader refused; `projection` the typed diagnostics when the projection refused
    * (MAPPING_PROJECTION_REFUSED), whose `detail` lists every error category with its count.
    */
  final case class Refusal(
      code: String,
      readerCode: Option[ResolutionReader.RefusalCode],
      detail: String,
      projection: Option[ResolutionMappingProjection.Diagnostics] = None
  ) {
    def toCollab: CollabRefusal =
      CollabRefusal(code, readerCode.fold("")(c => c.wire + ": ") + detail)
  }

  /** Opens the J11 run with the production reader and accepted set. */
  def open(
      spark: SparkSession,
      runDir: Path,
      runId: RunId,
      snapshot: String,
      expected: Option[ExtractionBinding]
  ): Either[Refusal, ResolutionMappingSource] =
    fromReader(ResolutionReader.open(spark, runDir, runId, snapshot), expected)

  /** The export binding a J09 input names: its manifest's `run.upstream` run and snapshot. */
  def exportBindingOf(input: CollabInput): ExtractionBinding =
    ExtractionBinding(input.provenance.upstreamRunId, input.provenance.snapshot)

  /** `open` bound to the export of `input`, then `project` onto it (the production path). A
    * projection refusal releases the reader's cache, as a binding refusal does; so does a
    * projection that throws (SP-PROJ-2, CR-PROJ-1 finding 3), after which the original throwable is
    * rethrown unchanged (a failure of the release itself is attached to it as suppressed).
    */
  def openProjected(
      spark: SparkSession,
      runDir: Path,
      runId: RunId,
      snapshot: String,
      input: CollabInput
  ): Either[Refusal, ResolutionMappingSource] =
    open(spark, runDir, runId, snapshot, Some(exportBindingOf(input))).flatMap { s =>
      val projected = releasingOnThrow(() => s.release())(project(spark, s, input))
      if (projected.isLeft) s.release()
      projected
    }

  /** Runs `body`; if it throws, calls `release` and rethrows the same throwable. A throwable from
    * `release` never replaces it: it is added to it as suppressed.
    */
  private[collab] def releasingOnThrow[T](release: () => Unit)(body: => T): T =
    try body
    catch {
      case t: Throwable =>
        try release()
        catch { case r: Throwable => if (r ne t) t.addSuppressed(r) }
        throw t
    }

  /** The projection (owner order record 17 section 2, steps B to D) of an already validated source
    * (step A) onto one J09 export. In order: the source's DBLP_EXTRACT binding must be the export's
    * (MAPPING_NOT_BOUND); the completion must name one upstream of each role the rule reads
    * (MAPPING_UPSTREAM_INVALID); then every row is classified and counted
    * (`ResolutionMappingProjection.diagnose`, counts only), and any error category with a non-zero
    * count, or a failed reconciliation, is MAPPING_PROJECTION_REFUSED with the typed diagnostics
    * and every category's count in the detail. No partial mapping is returned. On success the new
    * source shares the validated run and cache, its rows are the matched DBLP rows unchanged
    * (mentionId, workId, researcherId as J11 wrote them; null resolution UNCOVERED), and its
    * provenance carries the diagnostics. The caller keeps ownership of `source` and its cache.
    */
  def project(
      spark: SparkSession,
      source: ResolutionMappingSource,
      input: CollabInput
  ): Either[Refusal, ResolutionMappingSource] =
    for {
      _ <- expectedBindingCheck(source.binding, Some(exportBindingOf(input)))
      scope <- ResolutionMappingProjection
        .scopeOf(source.validated.completion.upstreams)
        .left
        .map(p => Refusal(CollabRefusal.MappingUpstreamInvalid, None, p))
      _ <-
        if (ExtractionBinding(scope.dblp.runId, scope.dblp.snapshot) == source.binding) Right(())
        else
          Left(
            Refusal(
              CollabRefusal.MappingUpstreamInvalid,
              None,
              "the projection's DBLP source " + scope.dblp.render + " is not the binding " +
                source.binding.render
            )
          )
      d = ResolutionMappingProjection.diagnose(spark, source.validated.authorships, scope, input)
      projected <-
        if (d.hasErrors || !d.reconciles)
          Left(Refusal(CollabRefusal.MappingProjectionRefused, None, d.refusalDetail, Some(d)))
        else
          Right(
            new ResolutionMappingSource(
              source.validated,
              source.binding,
              source.provenance.copy(projection = Some(d)),
              Some(scope)
            )
          )
    } yield projected

  /** The adapter over a reader result. `open` passes the production reader's result; tests pass the
    * result of the reader's test seam themselves, so no main class calls that seam (F-17). A
    * `ValidatedResolution` exists only as the reader's own result (its constructor is private to
    * `ResolutionReader`).
    */
  private[spark] def fromReader(
      opened: Either[ResolutionReader.Refusal, ValidatedResolution],
      expected: Option[ExtractionBinding]
  ): Either[Refusal, ResolutionMappingSource] =
    opened match {
      case Left(r) =>
        Left(
          Refusal(
            CollabRefusal.MappingSourceRefused,
            Some(r.code),
            r.detail + r.outcomeRule.fold("")(o => " (outcome rule " + o.wire + ")")
          )
        )
      case Right(v) =>
        val built = for {
          b <- dblpExtractBinding(v.completion.upstreams)
          _ <- expectedBindingCheck(b, expected)
        } yield new ResolutionMappingSource(v, b, provenanceOf(v.completion, b), None)
        if (built.isLeft) v.unpersist()
        built
    }

  /** The single DBLP_EXTRACT upstream of a completion. The codec admits only completions with each
    * of the five roles exactly once, so the Left is a defence for values built in memory.
    */
  def dblpExtractBinding(upstreams: Vector[RrcUpstream]): Either[Refusal, ExtractionBinding] =
    upstreams.filter(_.role == ResolutionUpstreamRole.DblpExtract) match {
      case Vector(u) => Right(ExtractionBinding(u.runId.value, u.snapshot))
      case other     =>
        Left(
          Refusal(
            CollabRefusal.MappingUpstreamInvalid,
            None,
            "the resolution run completion must name exactly one " +
              ResolutionUpstreamRole.DblpExtract.wire + " upstream, found " + other.size
          )
        )
    }

  /** The adapter's binding check: the J11 run's DBLP_EXTRACT run and snapshot against the export's
    * expected upstream run and snapshot, when given. Never against the J11 run's own snapshot.
    */
  def expectedBindingCheck(
      bound: ExtractionBinding,
      expected: Option[ExtractionBinding]
  ): Either[Refusal, Unit] =
    expected match {
      case Some(e) if e != bound =>
        Left(
          Refusal(
            CollabRefusal.MappingNotBound,
            None,
            "the resolution run's " + ResolutionUpstreamRole.DblpExtract.wire + " upstream is " +
              bound.render + ", the export's upstream is " + e.render
          )
        )
      case _ => Right(())
    }

  /** The mapping provenance of a validated completion and its DBLP_EXTRACT binding. */
  def provenanceOf(c: ResolutionCompletion, b: ExtractionBinding): MappingProvenance =
    MappingProvenance(
      kind = MentionMapping.KindResolution,
      label = c.policyVersion,
      policyVersion = c.policyVersion,
      policySha256 = Some(c.policySha256),
      evidenceClass = c.evidenceClass,
      mappingRunId = c.runId.value,
      boundUpstreamRunId = b.runId,
      boundSnapshot = b.snapshot,
      contentOrigin = MappingContent.OriginResolutionRun,
      contentSha256 = None
    )

  /** The row of the fields of one authorship: a null resolution is UNCOVERED; everything else, the
    * researcherId included, is copied unchanged.
    */
  def rowOfFields(
      mentionId: String,
      workId: String,
      resolution: Option[String],
      researcherId: Option[String]
  ): MappingRow =
    MappingRow(mentionId, workId, resolution.getOrElse(Uncovered), researcherId)

  def rowOf(a: AuthorshipRecord): MappingRow =
    rowOfFields(
      a.mentionId.value,
      a.workId.value,
      a.resolution.map(_.wire),
      a.researcherId.map(_.value)
    )

  /** One row per record, in a narrow map on the executors. */
  def mappingRows(authorships: RDD[AuthorshipRecord]): RDD[MappingRow] =
    authorships.map(rowOf)
}
