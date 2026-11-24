package scholarchain.adversarial.embedding

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{Provenance, RunId, SourceRef, SourceType, TimeWindow}
import scholarchain.storage.embedding._

import Emb._
import P8l2._

// Work order P8-T6 (local order P8-L2 continuation, record 015). Frozen expectations: record 016
// section 4, rows CM-1, CM-2 (with its replay and its switch back to B), CM-3, CM-4, CM-5 and D1,
// with the field classes of record 016 section 2 and the proposed rule of section 3. Written from
// those records and the public storage API before the repair (order P8-S11, owner
// storage-engineer).
//
// Every assertion is the AFTER-REPAIR expectation. Before the repair the rows that fail show where
// a switch back to an older target generation restores obsolete source-document metadata. The
// observed served values of CM-2, CM-3 and CM-4 are recorded with `info` before any assertion, so
// the finding is evidence in the test output and not inference.
//
// Fixture (synthetic): index researcher-profile-v1 (X), fingerprints fpA and fpB with the same
// dimension and different model IDs and model versions, units R1 and R2. R2's sourcePointer is
// p0 or p1 (sp), a non-key field, so R2 has one vector key throughout. Every unit carries
// provenance from one fixed producer run. Readable metadata is read through
// `LocalVectorQuery.query` -> `QueryHit.metadata`; effective provenance through
// `LocalGenerationStore.readLive`. Counts come from `report.toJson`.
//
// Work order P8-T7 (record 023, after review P8-CR11 finding F1). Record 023 section 2 supersedes
// the provenance classification of record 016 section 2: `producer`, `sources`, `sourcesPointer`,
// `runId`, `policyVersion`, `modelVersion` and `promptVersion` are one source-document producer
// claim, and `textHash` is identity. Added: rows CM-6, CM-6b and CM-6c of record 023 section 3,
// and the CM-3-extension assertion that the served provenance equals fpB's effective provenance
// exactly. In CM-6* only the provenance version and run fields of R2 vary; the unit's
// `renderPolicyVersion` stays equal to the fingerprint's (core Provenance versions are
// free-form). Observed pre-fix values are recorded with `info` before any assertion.
class CarriedMetadataSpec extends AnyFunSuite with TempDirs {

  private val X = LogicalIndex.ResearcherProfile
  private val U = LogicalIndex.PaperAbstract
  private val fpA = fp(modelId = "adv-p8t6-cm-model-a", modelVersion = "1")
  private val fpB = fp(modelId = "adv-p8t6-cm-model-b", modelVersion = "2")
  private val Producer = runId(0xf000)

  private val Text1 = "Synthetic P8-T6 carried-metadata researcher R1. Invented text."
  private val Text2 = "Synthetic P8-T6 carried-metadata researcher R2. Invented text."
  private val P0 = "local-adv:adv-p8t6-r2-pointer-p0"
  private val P1 = "local-adv:adv-p8t6-r2-pointer-p1"

  private val R1 = unit(X, "adv-p8t6-r1", Text1, Producer)
  private def r2(sp: String): EmbeddingWorkUnit =
    unit(X, "adv-p8t6-r2", Text2, Producer, sourcePointer = Some(sp))

  /** R2 at p1 with every other mutable source-document field changed as well (CM-3 extension). */
  private lazy val R2Rich: EmbeddingWorkUnit = {
    val source = SourceRef
      .create(SourceType.ScholarchainDerived, "p8t6-synthetic-alt", "adv-p8t6-r2-alt")
      .fold(e => throw new IllegalStateException(e.toString), identity)
    val base = r2(P1)
    val provenance = Provenance
      .create(
        "p8t6-adversarial-alt",
        Vector(source),
        Some("p8t6-sources-alt"),
        Producer,
        Some(Render),
        None,
        None,
        Some(base.contentRevision)
      )
      .fold(e => throw new IllegalStateException(e.toString), identity)
    val window =
      TimeWindow.create(2003, 2007).fold(e => throw new IllegalStateException(e.toString), identity)
    base.copy(
      researcherIds = Vector(researcher(0xf00d)),
      communityIds = Vector("adv-p8t6-community-1"),
      timeWindow = Some(window),
      provenance = provenance
    )
  }

  private val chunk1 = R1.logicalChunk
  private val chunk2 = r2(P0).logicalChunk
  private val k1 = key(R1)
  private val k2 = key(r2(P0))

  private val genA = gid(X, fpA)
  private val genB = gid(X, fpB)

  // ---- field classes (record 016 section 2) ----------------------------------------------------

  private val IdentityKeys = Set(
    "logicalIndex",
    "documentType",
    "logicalDocumentId",
    "chunkOrdinal",
    "contentRevision",
    "textPointer"
  )
  private val SourceDocumentKeys = Set(
    "sourcePointer",
    "sourceDatasets",
    "researcherIds",
    "communityIds",
    "workIds",
    "topicIds",
    "institutionIds",
    "startYear",
    "endYear"
  )
  private val ModelKeys =
    Set("modelId", "modelVersion", "fingerprintId", "renderPolicyVersion", "chunkPolicyVersion")
  private val RunKeys = Set("runId")

  private def only(m: VectorMetadata, keys: Set[String]): Map[String, MetadataValue] =
    m.values.filter { case (k, _) => keys.contains(k) }

  private def modelFieldsOf(f: EmbeddingFingerprint): Map[String, MetadataValue] = Map(
    "modelId" -> MetadataValue.Str(f.modelId),
    "modelVersion" -> MetadataValue.Str(f.modelVersion),
    "fingerprintId" -> MetadataValue.Str(f.id),
    "renderPolicyVersion" -> MetadataValue.Str(Render),
    "chunkPolicyVersion" -> MetadataValue.Str(Chunk)
  )

  /** The record 016 s3 composition: identity and model-specific fields from the target's own
    * effective metadata, source-document fields from the authoritative (selected) metadata, and the
    * reconciling run's ID when it is frozen.
    */
  private def composed(
      target: VectorMetadata,
      authority: VectorMetadata,
      run: Option[RunId]
  ): Map[String, MetadataValue] =
    only(target, IdentityKeys ++ ModelKeys) ++ only(authority, SourceDocumentKeys) ++
      run.map(r => "runId" -> MetadataValue.Str(r.value))

  /** Source-document provenance fields (record 016 s2). */
  private def sourceProvenance(p: Provenance): (String, Vector[SourceRef], Option[String]) =
    (p.producer, p.sources, p.sourcesPointer)

  /** Model-specific and identity provenance fields (record 016 s2). */
  private def otherProvenance(
      p: Provenance
  ): (Option[String], Option[String], Option[String], Option[String]) =
    (p.policyVersion, p.modelVersion, p.promptVersion, p.textHash)

  // ---- served state ----------------------------------------------------------------------------

  private def fpOf(g: GenerationId): EmbeddingFingerprint = if (g == genA) fpA else fpB

  private def selectedOf(dir: Path, index: LogicalIndex = X): Option[GenerationId] =
    new LocalGenerationStore(dir).selected(index).map(_.generationId)

  /** Query hits of X through the selected generation's fingerprint (empty when none). */
  private def hits(dir: Path): Vector[QueryHit] =
    selectedOf(dir) match {
      case None    => Vector.empty
      case Some(s) =>
        val f = fpOf(s)
        LocalVectorQuery
          .query(dir, X, vec(f.modelId, f.dimension, Text2), f, 10)
          .fold(e => throw new AssertionError("query refused: " + e), identity)
    }

  private def hitOf(dir: Path, c: LogicalChunk): Option[QueryHit] = hits(dir).find(_.chunk == c)

  /** The live entry and effective (served) vector of chunk `c` in generation `g`. */
  private def liveOf(
      dir: Path,
      g: GenerationId,
      c: LogicalChunk
  ): Option[(LiveEntry, StoredVector)] = {
    val store = new LocalGenerationStore(dir)
    if (!store.exists(g)) None
    else store.live(g).byChunk.get(c).flatMap(e => store.readLive(g, e).map(v => e -> v))
  }

  private def effectiveOf(dir: Path, g: GenerationId, c: LogicalChunk): StoredVector =
    liveOf(dir, g, c)
      .map(_._2)
      .getOrElse(throw new AssertionError("no readable live entry for " + c + " in " + g))

  private def vectorBytes(dir: Path, g: GenerationId, k: String): Option[String] = {
    val p = new LocalGenerationStore(dir).vectorPath(g, k)
    if (Files.isRegularFile(p)) Some(sha256Hex(Files.readAllBytes(p))) else None
  }

  private def allVectors(dir: Path): Map[String, String] =
    allVectorFiles(dir).map(p => rel(dir, p) -> sha256Hex(Files.readAllBytes(p))).toMap

  private def genPrefix(g: GenerationId): String =
    "indexes/" + g.logicalIndex.name + "/generations/" + g.fingerprintId + "/"

  private def selectedPath(index: LogicalIndex): String = "indexes/" + index.name + "/selected.json"

  /** A one-line record of what X serves for R2, for `info`. */
  private def observed(label: String, dir: Path, step: Step): String = {
    val h = hitOf(dir, chunk2)
    val m = h.map(_.metadata)
    def f(k: String): String = m.flatMap(_.str(k)).getOrElse("<none>")
    val prov = selectedOf(dir).flatMap(s => liveOf(dir, s, chunk2)).map(_._2.provenance)
    label + ": outcome=" + step.report.index(X).outcome.wire +
      blockedCode(step.report.index(X).outcome).fold("")(" code=" + _) +
      " exit=" + step.report.exitCode + " calls=" + step.calls +
      " metadataUpdated=" + count(step.report, "metadataUpdated", Some(X)).fold("<absent>")(
        _.toString
      ) +
      " selected=" + selectedOf(dir).fold("none")(_.value) +
      " | R2 served: key=" + h.fold("<not served>")(_.vectorKey) +
      " sourcePointer=" + f("sourcePointer") + " runId=" + f("runId") + " modelId=" +
      f("modelId") + " modelVersion=" + f("modelVersion") + " fingerprintId=" + f("fingerprintId") +
      " researcherIds=" + m.flatMap(_.values.get("researcherIds")).getOrElse("<none>") +
      " provenance.producer=" + prov.fold("<none>")(_.producer) +
      " provenance.sourcesPointer=" + prov.flatMap(_.sourcesPointer).getOrElse("<none>")
  }

  // ---- runs --------------------------------------------------------------------------------------

  private final case class Step(report: IngestionReport, calls: Int, otherCalls: Int)

  /** One invocation: X through an honest provider under `f`, every other index under fpA. */
  private def run(
      dir: Path,
      r: RunId,
      f: EmbeddingFingerprint,
      units: Vector[EmbeddingWorkUnit]
  ): Step = {
    val px = honest(f)
    val po = honest(fpA)
    val rep = ok(ingestion(dir).run(r, units, P8l2.providers(po, X -> px)))
    Step(rep, px.calls, po.calls)
  }

  private def metadataUpdatedIs(c: Checks, s: Step, n: Long): Unit =
    countIs(c, s.report, "metadataUpdated", n, X)

  private def reconciledEvent(dir: Path, r: RunId): Boolean =
    eventTypes(dir, r).contains("carried-metadata-reconciled")

  // ---- fixture -----------------------------------------------------------------------------------

  test("fixture: the field classes of record 016 s2 partition the metadata schema") {
    val schema = VectorMetadataSchema.fields.map(_.key).toSet
    val classes = Vector(IdentityKeys, SourceDocumentKeys, ModelKeys, RunKeys)
    assert(classes.reduce(_ ++ _) == schema)
    assert(classes.map(_.size).sum == schema.size, "the classes overlap")
  }

  test("fixture: R2 at p0, p1 and the rich variant share one vector key and content revision") {
    assert(key(r2(P1)) == k2 && key(R2Rich) == k2)
    assert(r2(P1).contentRevision == r2(P0).contentRevision)
    assert(R2Rich.contentRevision == r2(P0).contentRevision)
    assert(fpA.id != fpB.id && fpA.dimension == fpB.dimension)
  }

  // ---- CM-1: the human's sequence -----------------------------------------------------------------

  private val c1run1 = runId(0xf101)
  private val c1run2 = runId(0xf102)
  private val c1run3 = runId(0xf103)
  private val c1run4 = runId(0xf104)

  test(
    "CM-1 (record 016 s4, human's sequence): update in A, switch to B, back to A with R2 " +
      "carried: SELECTED A, calls 0, R2 served sp=p1 exactly as A's own update, metadataUpdated 0"
  ) {
    val dir = tempDir("cm1")
    val s1 = run(dir, c1run1, fpA, Vector(R1, r2(P0)))
    val s2 = run(dir, c1run2, fpA, Vector(R1, r2(P1)))
    val servedAfter2 = hitOf(dir, chunk2).map(_.metadata)
    val aBytes = vectorBytes(dir, genA, k2)
    val s3 = run(dir, c1run3, fpB, Vector(R1, r2(P1)))
    val bServedAfter3 = hitOf(dir, chunk2).map(_.metadata)
    val vectorsBefore4 = allVectors(dir)
    val s4 = run(dir, c1run4, fpA, Vector(R1))
    info(observed("CM-1 step 4", dir, s4))
    val h = hitOf(dir, chunk2)
    val c = new Checks
    c.same(s1.report.index(X).outcome, CommitOutcome.Selected, "step 1 outcome")
    c.same(s2.calls, 0, "step 2 provider calls")
    c.same(s2.report.index(X).outcome, CommitOutcome.LiveSetUpdated, "step 2 outcome")
    metadataUpdatedIs(c, s2, 1)
    c.same(servedAfter2.flatMap(_.str("sourcePointer")), Some(P1), "A serves p1 after step 2")
    c.same(s3.report.index(X).outcome, CommitOutcome.Selected, "step 3 outcome")
    c.same(bServedAfter3.flatMap(_.str("sourcePointer")), Some(P1), "B serves p1 after step 3")
    // Step 4.
    c.same(s4.report.index(X).outcome, CommitOutcome.Selected, "step 4 outcome")
    c.same(selectedOf(dir), Some(genA), "step 4 selection")
    c.same(s4.calls, 0, "step 4 provider calls")
    countIs(c, s4.report, "embeddingCalls", 0, X)
    countIs(c, s4.report, "vectorsWritten", 0, X)
    metadataUpdatedIs(c, s4, 0)
    c.same(s4.report.exitCode, 0, "step 4 exit code")
    c(!reconciledEvent(dir, c1run4), "step 4 logged carried-metadata-reconciled with nothing to do")
    c.same(h.map(_.vectorKey), Some(k2), "R2 served vector key")
    c.same(h.flatMap(_.metadata.str("sourcePointer")), Some(P1), "R2 served sourcePointer")
    c.same(h.map(_.metadata), servedAfter2, "R2 served metadata = A's own step-2 metadata")
    h.foreach(x => c.same(only(x.metadata, ModelKeys), modelFieldsOf(fpA), "R2 model fields"))
    for (b <- bServedAfter3; x <- h)
      c.same(
        only(x.metadata, SourceDocumentKeys),
        only(b, SourceDocumentKeys),
        "R2 source-document fields = B's"
      )
    c.same(vectorBytes(dir, genA, k2), aBytes, "A's R2 vector file bytes")
    c.same(allVectors(dir), vectorsBefore4, "vector files")
    c.done(s4.report.render)
  }

  // ---- CM-2: update while B selected ----------------------------------------------------------------

  private val c2run1 = runId(0xf201)
  private val c2run2 = runId(0xf202)
  private val c2run3 = runId(0xf203)
  private val c2run4 = runId(0xf204)
  private val c2run5 = runId(0xf205)

  /** State before the switch back to A in CM-2 (and CM-4, CM-5). */
  private final case class Before4(
      s1: Step,
      s2: Step,
      s3: Step,
      aEffR2: StoredVector,
      aEntryR2: LiveEntry,
      bEffR2: StoredVector,
      bServedR2: Option[VectorMetadata],
      aR2Bytes: Option[String],
      vectors: Map[String, String],
      outside: Map[String, String]
  )

  /** CM-2 steps 1-3 in `dir`. `others` is added to every run's input (CM-5). */
  private def cm2Steps1to3(
      dir: Path,
      others: Int => Vector[EmbeddingWorkUnit] = _ => Vector.empty
  ): Before4 = {
    val s1 = run(dir, c2run1, fpA, Vector(R1, r2(P0)) ++ others(1))
    val s2 = run(dir, c2run2, fpB, Vector(R1, r2(P0)) ++ others(2))
    val s3 = run(dir, c2run3, fpB, Vector(R1, r2(P1)) ++ others(3))
    val (aEntry, aEff) =
      liveOf(dir, genA, chunk2).getOrElse(throw new AssertionError("A has no readable R2"))
    Before4(
      s1,
      s2,
      s3,
      aEff,
      aEntry,
      effectiveOf(dir, genB, chunk2),
      hitOf(dir, chunk2).map(_.metadata),
      vectorBytes(dir, genA, k2),
      allVectors(dir),
      outsidePerRun(dir)
    )
  }

  private final case class Cm2(
      dir: Path,
      before: Before4,
      s4: Step,
      servedAfter4: Option[QueryHit],
      selectedAfter4: Option[GenerationId],
      aR2BytesAfter4: Option[String],
      aAfter4: Option[(LiveEntry, StoredVector)],
      vectorsAfter4: Map[String, String],
      outsideAfter4: Map[String, String],
      bGenAfter3: Map[String, String],
      bGenAfter4: Map[String, String],
      replay: Step,
      outsideAfterReplay: Map[String, String],
      servedAfterReplay: Option[QueryHit],
      s5: Step,
      servedAfter5: Option[QueryHit],
      aR2BytesAfter5: Option[String],
      observed4: String,
      observed5: String
  )

  private lazy val cm2: Cm2 = {
    val dir = tempDir("cm2")
    val before = cm2Steps1to3(dir)
    val bGenAfter3 = snapshot(dir, under = rel(dir, generationDir(dir, genB)))
    val s4 = run(dir, c2run4, fpA, Vector(R1))
    val observed4 = observed("CM-2 step 4 (pre-repair evidence when it fails)", dir, s4)
    val servedAfter4 = hitOf(dir, chunk2)
    val selectedAfter4 = selectedOf(dir)
    val aR2BytesAfter4 = vectorBytes(dir, genA, k2)
    val aAfter4 = liveOf(dir, genA, chunk2)
    val vectorsAfter4 = allVectors(dir)
    val outsideAfter4 = outsidePerRun(dir)
    val bGenAfter4 = snapshot(dir, under = rel(dir, generationDir(dir, genB)))
    val replay = run(dir, c2run4, fpA, Vector(R1))
    val outsideAfterReplay = outsidePerRun(dir)
    val servedAfterReplay = hitOf(dir, chunk2)
    val s5 = run(dir, c2run5, fpB, Vector(R1))
    val observed5 = observed("CM-2 step 5 (back to B)", dir, s5)
    Cm2(
      dir,
      before,
      s4,
      servedAfter4,
      selectedAfter4,
      aR2BytesAfter4,
      aAfter4,
      vectorsAfter4,
      outsideAfter4,
      bGenAfter3,
      bGenAfter4,
      replay,
      outsideAfterReplay,
      servedAfterReplay,
      s5,
      hitOf(dir, chunk2),
      vectorBytes(dir, genA, k2),
      observed4,
      observed5
    )
  }

  test("CM-2 steps 1-3 (record 016 s4): A at p0, B selected and updated to p1 with 0 calls") {
    val s = cm2
    val b = s.before
    val c = new Checks
    c.same(b.s1.report.index(X).outcome, CommitOutcome.Selected, "step 1 outcome")
    c.same(b.s2.report.index(X).outcome, CommitOutcome.Selected, "step 2 outcome")
    c.same(b.s3.calls, 0, "step 3 provider calls")
    c.same(b.s3.report.index(X).outcome, CommitOutcome.LiveSetUpdated, "step 3 outcome")
    metadataUpdatedIs(c, b.s3, 1)
    c.same(b.bServedR2.flatMap(_.str("sourcePointer")), Some(P1), "B serves p1 after step 3")
    c.same(b.aEffR2.metadata.str("sourcePointer"), Some(P0), "A's own R2 holds p0 before step 4")
    c.same(b.aEffR2.vectorKey, k2, "A's R2 key")
    c.same(only(b.aEffR2.metadata, ModelKeys), modelFieldsOf(fpA), "A's R2 model fields")
    c.same(only(b.bEffR2.metadata, ModelKeys), modelFieldsOf(fpB), "B's R2 model fields")
    c.done(b.s3.report.render)
  }

  test(
    "CM-2 step 4 (record 016 s4): back to A with R2 carried is SELECTED, calls 0, " +
      "metadataUpdated 1, carried-metadata-reconciled, exit 0"
  ) {
    val s = cm2
    val rep = s.s4.report
    info(s.observed4)
    val c = new Checks
    c.same(rep.index(X).outcome, CommitOutcome.Selected, "outcome")
    c.same(s.selectedAfter4, Some(genA), "selection after step 4")
    c.same(s.s4.calls, 0, "provider calls")
    countIs(c, rep, "embeddingCalls", 0, X)
    countIs(c, rep, "vectorsWritten", 0, X)
    countIs(c, rep, "selectedGenerationChanged", 1, X)
    metadataUpdatedIs(c, s.s4, 1)
    c(reconciledEvent(s.dir, c2run4), "run 4 logged no carried-metadata-reconciled event")
    c.same(rep.exitCode, 0, "exit code")
    c.done(rep.render)
  }

  test(
    "CM-2 step 4 (record 016 s2, s3): R2's served metadata is exactly B's source-document " +
      "fields, A's identity and fpA's model fields, metadata runId = run 4"
  ) {
    val s = cm2
    val b = s.before
    info(
      "CM-2 step 4 observed served R2 metadata: " +
        s.servedAfter4.fold("<not served>")(h => ujson.write(h.metadata.toJson))
    )
    val c = new Checks
    c.same(s.servedAfter4.map(_.vectorKey), Some(k2), "R2 served vector key")
    s.servedAfter4.map(_.metadata) match {
      case None    => c(false, "R2 is not served after step 4")
      case Some(m) =>
        c.same(m.str("sourcePointer"), Some(P1), "R2 served sourcePointer (p0 = rollback)")
        c.same(
          only(m, SourceDocumentKeys),
          only(b.bEffR2.metadata, SourceDocumentKeys),
          "source-document fields = B's effective"
        )
        c.same(only(m, IdentityKeys), only(b.aEffR2.metadata, IdentityKeys), "identity fields")
        c.same(only(m, ModelKeys), modelFieldsOf(fpA), "model-specific fields = fpA's")
        c.same(m.str("runId"), Some(c2run4.value), "metadata runId")
        c.same(m.values, composed(b.aEffR2.metadata, b.bEffR2.metadata, Some(c2run4)), "exact map")
    }
    c.done("")
  }

  test(
    "CM-2 step 4 (record 016 s2, s3): R2's effective provenance takes B's source fields and " +
      "keeps A's version and text-hash fields"
  ) {
    val s = cm2
    val b = s.before
    val c = new Checks
    s.aAfter4 match {
      case None         => c(false, "A has no readable live R2 after step 4")
      case Some((_, v)) =>
        info(
          "CM-2 step 4 observed effective provenance: producer=" + v.provenance.producer +
            " sources=" + v.provenance.sources + " sourcesPointer=" + v.provenance.sourcesPointer +
            " runId=" + v.provenance.runId.value + " (run/audit, reported only)"
        )
        c.same(
          sourceProvenance(v.provenance),
          sourceProvenance(b.bEffR2.provenance),
          "provenance source fields = B's effective"
        )
        c.same(
          otherProvenance(v.provenance),
          otherProvenance(b.aEffR2.provenance),
          "provenance version and textHash fields = A's"
        )
    }
    c.done("")
  }

  test(
    "CM-2 step 4 (record 016 s3): vector key and A's vector file bytes unchanged; B untouched; " +
      "only A's live set, generation record, a new A metadata record and the pointer change"
  ) {
    val s = cm2
    val b = s.before
    val c = new Checks
    c(b.aR2Bytes.isDefined, "A's R2 vector file is missing before step 4")
    c.same(s.aR2BytesAfter4, b.aR2Bytes, "A's R2 vector file bytes")
    c.same(s.vectorsAfter4, b.vectors, "vector files (none created, none changed)")
    c.same(diff(s.bGenAfter3, s.bGenAfter4), Vector.empty[String], "B's generation files")
    s.aAfter4 match {
      case None             => c(false, "A has no readable live R2 after step 4")
      case Some((entry, v)) =>
        c.same(entry.vectorKey, k2, "A's live R2 key")
        c.same(entry.contentRevision, r2(P0).contentRevision, "A's live R2 revision")
        c.same(v.fingerprintId, fpA.id, "A's live R2 vector fingerprint")
        val store = new LocalGenerationStore(s.dir)
        entry.metadataRecord match {
          case None      => c(false, "A's live R2 references no metadata record")
          case Some(ref) =>
            c(
              entry.metadataRecord != b.aEntryR2.metadataRecord,
              "A's R2 record reference unchanged"
            )
            store.readMetadataRecord(genA, ref) match {
              case Left(e)  => c(false, "A's R2 metadata record does not verify: " + e)
              case Right(r) =>
                c.same(r.vectorKey, k2, "record vectorKey")
                c.same(r.fingerprintId, fpA.id, "record fingerprintId")
                c.same(r.contentRevision, r2(P0).contentRevision, "record contentRevision")
                c.same(Some(r.metadata), s.servedAfter4.map(_.metadata), "record = served")
            }
            val created = s.outsideAfter4.keySet -- b.outside.keySet
            val expectedCreated =
              store.metadataRecordPath(genA, ref).toOption.map(p => rel(s.dir, p)).toSet
            c.same(created, expectedCreated, "files created outside the per-run files")
        }
    }
    c.same(
      (b.outside.keySet -- s.outsideAfter4.keySet).toVector.sorted,
      Vector.empty[String],
      "files deleted"
    )
    val modified = b.outside.keySet
      .intersect(s.outsideAfter4.keySet)
      .filter(k => b.outside(k) != s.outsideAfter4(k))
    val allowed = Set(
      genPrefix(genA) + "live.json",
      genPrefix(genA) + "generation.json",
      selectedPath(X)
    )
    c.same(modified -- allowed, Set.empty[String], "modified files beyond A's live set and pointer")
    c.done("")
  }

  test("CM-2 replay (record 016 s4): run 4 again makes 0 calls, state outside per-run unchanged") {
    val s = cm2
    val rep = s.replay.report
    info("CM-2 replay observed outcome=" + rep.index(X).outcome.wire + " exit=" + rep.exitCode)
    val c = new Checks
    c.same(s.replay.calls, 0, "provider calls")
    countIs(c, rep, "embeddingCalls", 0, X)
    c.same(rep.exitCode, 0, "exit code")
    c.same(diff(s.outsideAfter4, s.outsideAfterReplay), Vector.empty[String], "diff 4 vs replay")
    c.same(
      s.servedAfterReplay.map(_.metadata),
      s.servedAfter4.map(_.metadata),
      "served R2 metadata"
    )
    c.done(rep.render)
  }

  test(
    "CM-2 back to B (record 016 s4): run 5 under fpB is SELECTED, calls 0, R2 served sp=p1 with " +
      "fpB's model fields, metadataUpdated 0"
  ) {
    val s = cm2
    val rep = s.s5.report
    info(s.observed5)
    val c = new Checks
    c.same(rep.index(X).outcome, CommitOutcome.Selected, "outcome")
    c.same(selectedOf(s.dir), Some(genB), "selection")
    c.same(s.s5.calls, 0, "provider calls")
    countIs(c, rep, "embeddingCalls", 0, X)
    metadataUpdatedIs(c, s.s5, 0)
    c(!reconciledEvent(s.dir, c2run5), "run 5 logged carried-metadata-reconciled with B current")
    c.same(rep.exitCode, 0, "exit code")
    c.same(s.servedAfter5.map(_.vectorKey), Some(k2), "R2 served key")
    c.same(s.servedAfter5.flatMap(_.metadata.str("sourcePointer")), Some(P1), "R2 sourcePointer")
    s.servedAfter5.foreach(h =>
      c.same(only(h.metadata, ModelKeys), modelFieldsOf(fpB), "R2 model fields")
    )
    c.same(s.servedAfter5.map(_.metadata), s.before.bServedR2, "R2 metadata = B's step-3 record")
    c.same(s.aR2BytesAfter5, s.before.aR2Bytes, "A's R2 vector file bytes")
    c.done(rep.render)
  }

  // ---- CM-3: fresh B with different metadata -----------------------------------------------------

  private def cm3(
      tag: String,
      bR2: EmbeddingWorkUnit,
      base: Int,
      wholeProvenance: Boolean = false
  ): Unit = {
    val dir = tempDir(tag)
    val ra = runId(base + 1)
    val rb = runId(base + 2)
    val rc = runId(base + 3)
    val s1 = run(dir, ra, fpA, Vector(R1, r2(P0)))
    val s2 = run(dir, rb, fpB, Vector(R1, bR2))
    val aEff = effectiveOf(dir, genA, chunk2)
    val bEff = effectiveOf(dir, genB, chunk2)
    val aBytes = vectorBytes(dir, genA, k2)
    val vectorsBefore = allVectors(dir)
    val s3 = run(dir, rc, fpA, Vector(R1))
    info(observed(tag + " step 3 (pre-repair evidence when it fails)", dir, s3))
    val h = hitOf(dir, chunk2)
    info(
      tag + " step 3 observed served R2 metadata: " +
        h.fold("<not served>")(x => ujson.write(x.metadata.toJson))
    )
    val c = new Checks
    c.same(s1.report.index(X).outcome, CommitOutcome.Selected, "step 1 outcome")
    c.same(s2.report.index(X).outcome, CommitOutcome.Selected, "step 2 outcome")
    c.same(s3.report.index(X).outcome, CommitOutcome.Selected, "step 3 outcome")
    c.same(selectedOf(dir), Some(genA), "selection")
    c.same(s3.calls, 0, "step 3 provider calls")
    countIs(c, s3.report, "embeddingCalls", 0, X)
    countIs(c, s3.report, "vectorsWritten", 0, X)
    c.same(s3.report.exitCode, 0, "exit code")
    c.same(h.map(_.vectorKey), Some(k2), "R2 served key")
    h.map(_.metadata) match {
      case None    => c(false, "R2 is not served after step 3")
      case Some(m) =>
        c.same(m.str("sourcePointer"), Some(P1), "R2 served sourcePointer (p0 = rollback)")
        c.same(
          only(m, SourceDocumentKeys),
          only(bEff.metadata, SourceDocumentKeys),
          "source-document fields = B's"
        )
        c.same(only(m, ModelKeys), modelFieldsOf(fpA), "model-specific fields = fpA's")
        c.same(only(m, IdentityKeys), only(aEff.metadata, IdentityKeys), "identity fields")
        c.same(m.values - "runId", composed(aEff.metadata, bEff.metadata, None), "map minus runId")
    }
    liveOf(dir, genA, chunk2).foreach { case (_, v) =>
      c.same(
        sourceProvenance(v.provenance),
        sourceProvenance(bEff.provenance),
        "provenance source fields = B's"
      )
      c.same(otherProvenance(v.provenance), otherProvenance(aEff.provenance), "provenance others")
      // Record 023 section 3, CM-3 extension: a reconciled record takes the selected
      // generation's provenance whole (the versions are equal here).
      if (wholeProvenance) {
        info(tag + " step 3 observed served provenance: " + Provenance.write(v.provenance))
        c.same(v.provenance, bEff.provenance, "served provenance = fpB's effective (all fields)")
      }
    }
    if (wholeProvenance && liveOf(dir, genA, chunk2).isEmpty)
      c(false, "A has no readable live R2 after step 3 (whole-provenance check)")
    c.same(vectorBytes(dir, genA, k2), aBytes, "A's R2 vector file bytes")
    c.same(allVectors(dir), vectorsBefore, "vector files")
    c.done(s3.report.render)
  }

  test(
    "CM-3 (record 016 s4): fresh B with R2 at p1, back to A with R2 carried serves p1 with " +
      "fpA's model fields, calls 0"
  ) {
    cm3("cm3", r2(P1), 0xf300)
  }

  test(
    "CM-3 extension (record 016 s3 item 2): every source-document field changed in B " +
      "(sourcePointer, researcherIds, communityIds, years, provenance sources) is served from B; " +
      "the served provenance equals fpB's effective provenance exactly (record 023 s3)"
  ) {
    cm3("cm3-rich", R2Rich, 0xf310, wholeProvenance = true)
  }

  // ---- CM-6, CM-6b, CM-6c: provenance versions (record 023 sections 2 and 3) -------------------

  private val Ra = runId(0xf6a0)
  private val Rb = runId(0xf6b0)
  private val CtxV1 = "ctx-v1"
  private val CtxV2 = "ctx-v2"

  /** R2 at `sp` whose provenance names producer run `producerRun` and `policyVersion` `policy`.
    * Every other provenance field, and the unit's `renderPolicyVersion` (= the fingerprints'), are
    * those of `r2(sp)`.
    */
  private def r2p(sp: String, producerRun: RunId, policy: String): EmbeddingWorkUnit = {
    val base = r2(sp)
    val p = base.provenance
    val provenance = Provenance
      .create(
        p.producer,
        p.sources,
        p.sourcesPointer,
        producerRun,
        Some(policy),
        p.modelVersion,
        p.promptVersion,
        p.textHash
      )
      .fold(e => throw new IllegalStateException(e.toString), identity)
    base.copy(provenance = provenance)
  }

  private val ARa1 = r2p(P0, Ra, CtxV1)

  private final case class Cm6(
      dir: Path,
      s1: Step,
      s2: Step,
      s3: Step,
      aEff: StoredVector,
      aEntry: LiveEntry,
      bEff: StoredVector,
      aGen: Map[String, String],
      aInfo: Option[GenerationInfo],
      outside: Map[String, String],
      pointer: Map[String, String],
      aR2Bytes: Option[String],
      served: Option[QueryHit],
      servedProvenance: Option[Provenance],
      aEntryAfter: Option[LiveEntry],
      aGenAfter: Map[String, String],
      aInfoAfter: Option[GenerationInfo],
      outsideAfter: Map[String, String],
      pointerAfter: Map[String, String],
      aR2BytesAfter: Option[String],
      selectedAfter: Option[GenerationId]
  )

  /** Steps 1-3 of a CM-6 row: run1 fpA {R1, ARa1}; run2 fpB {R1, bR2}; run3 fpA {R1} (R2 carried).
    */
  private def cm6(tag: String, bR2: EmbeddingWorkUnit, base: Int): Cm6 = {
    val dir = tempDir(tag)
    val s1 = run(dir, runId(base + 1), fpA, Vector(R1, ARa1))
    val s2 = run(dir, runId(base + 2), fpB, Vector(R1, bR2))
    val store = new LocalGenerationStore(dir)
    val (aEntry, aEff) =
      liveOf(dir, genA, chunk2).getOrElse(throw new AssertionError("A has no readable R2"))
    val bEff = effectiveOf(dir, genB, chunk2)
    val aGen = snapshot(dir, under = rel(dir, generationDir(dir, genA)))
    val aInfo = store.info(genA)
    val outside = outsidePerRun(dir)
    val pointer = snapshot(dir, under = selectedPath(X))
    val aR2Bytes = vectorBytes(dir, genA, k2)
    val s3 = run(dir, runId(base + 3), fpA, Vector(R1))
    val selectedAfter = selectedOf(dir)
    val servedProvenance = selectedAfter.flatMap(g => liveOf(dir, g, chunk2)).map(_._2.provenance)
    Cm6(
      dir,
      s1,
      s2,
      s3,
      aEff,
      aEntry,
      bEff,
      aGen,
      aInfo,
      outside,
      pointer,
      aR2Bytes,
      hitOf(dir, chunk2),
      servedProvenance,
      store.live(genA).byChunk.get(chunk2),
      snapshot(dir, under = rel(dir, generationDir(dir, genA))),
      store.info(genA),
      outsidePerRun(dir),
      snapshot(dir, under = selectedPath(X)),
      vectorBytes(dir, genA, k2),
      selectedAfter
    )
  }

  private def provString(p: Option[Provenance]): String =
    p.fold("<none>")(x =>
      "(runId=" + x.runId.value + ", policyVersion=" + x.policyVersion.getOrElse("<none>") +
        ", producer=" + x.producer + ", sourcesPointer=" + x.sourcesPointer.getOrElse("<none>") +
        ")"
    )

  private def cm6Observed(label: String, s: Cm6): String =
    observed(label, s.dir, s.s3) + " | served provenance " + provString(s.servedProvenance) +
      " | A before " + provString(Some(s.aEff.provenance)) + " | B before " +
      provString(Some(s.bEff.provenance))

  /** Steps 1-2 of every CM-6 row, and the fixture each row depends on. */
  private def cm6Preconditions(c: Checks, s: Cm6, bR2: EmbeddingWorkUnit): Unit = {
    c.same(s.s1.report.index(X).outcome, CommitOutcome.Selected, "step 1 outcome")
    c.same(s.s2.report.index(X).outcome, CommitOutcome.Selected, "step 2 outcome")
    c.same(s.aEff.vectorKey, k2, "A's R2 key")
    c.same(s.bEff.vectorKey, k2, "B's R2 key")
    c.same(s.aEff.provenance, ARa1.provenance, "A's R2 effective provenance before step 3")
    c.same(s.bEff.provenance, bR2.provenance, "B's R2 effective provenance before step 3")
    c.same(ARa1.renderPolicyVersion, fpA.renderPolicyVersion, "A's unit renderPolicyVersion")
    c.same(bR2.renderPolicyVersion, fpB.renderPolicyVersion, "B's unit renderPolicyVersion")
  }

  /** Record 023 s2 rule 1 and s3: the switch is BLOCKED carried-metadata-unreconcilable before any
    * provider call; the selection and every A file except `generation.json` are unchanged.
    */
  private def cm6Blocked(c: Checks, s: Cm6): Unit = {
    val rep = s.s3.report
    c.same(rep.index(X).outcome.wire, "BLOCKED", "step 3 outcome")
    c.same(
      blockedCode(rep.index(X).outcome),
      Some("carried-metadata-unreconcilable"),
      "step 3 outcome code"
    )
    c.same(s.s3.calls, 0, "step 3 provider calls")
    countIs(c, rep, "embeddingCalls", 0, X)
    countIs(c, rep, "vectorsWritten", 0, X)
    countIs(c, rep, "selectedGenerationChanged", 0, X)
    metadataUpdatedIs(c, s.s3, 0)
    c.same(rep.exitCode, 2, "step 3 exit code")
    c.same(s.selectedAfter, Some(genB), "selection after step 3")
    c.same(diff(s.pointer, s.pointerAfter), Vector.empty[String], "selection pointer bytes")
    c.same(
      diff(s.aGen, s.aGenAfter).filterNot(_.startsWith(genPrefix(genA) + "generation.json:")),
      Vector.empty[String],
      "A's files other than generation.json"
    )
    c.same(
      s.aInfoAfter.map(_.copy(lastValidation = None)),
      s.aInfo.map(_.copy(lastValidation = None)),
      "A's generation record apart from lastValidation"
    )
    c.same(s.aEntryAfter, Some(s.aEntry), "A's live R2 entry")
    c.same(s.aR2BytesAfter, s.aR2Bytes, "A's R2 vector file bytes")
    c.same(
      (s.outsideAfter.keySet -- s.outside.keySet).toVector.sorted,
      Vector.empty[String],
      "files created outside the per-run files"
    )
    c.same(
      (s.outside.keySet -- s.outsideAfter.keySet).toVector.sorted,
      Vector.empty[String],
      "files deleted"
    )
    c.same(
      s.outside.keySet
        .intersect(s.outsideAfter.keySet)
        .filter(k => s.outside(k) != s.outsideAfter(k))
        -- Set(genPrefix(genA) + "generation.json"),
      Set.empty[String],
      "files modified beyond A's generation record"
    )
    // B keeps serving its own R2 record (nothing obsolete or mixed is served).
    c.same(s.served.map(_.vectorKey), Some(k2), "R2 served key")
    c.same(s.served.map(_.metadata), Some(s.bEff.metadata), "R2 served metadata = B's own")
    c.same(s.servedProvenance, Some(s.bEff.provenance), "R2 served provenance = B's own")
  }

  private lazy val cm6Row: (Cm6, EmbeddingWorkUnit) = {
    val b = r2p(P1, Rb, CtxV2)
    (cm6("cm6", b, 0xf600), b)
  }

  test(
    "CM-6 (record 023 s3): A {R2 p0, Ra, ctx-v1}, B {R2 p1, Rb, ctx-v2}, back to A with R2 " +
      "carried is BLOCKED carried-metadata-unreconcilable, calls 0, B stays selected, A files " +
      "unchanged except generation.json, exit 2"
  ) {
    val (s, b) = cm6Row
    info(cm6Observed("CM-6 step 3 (pre-fix evidence when it fails)", s))
    val c = new Checks
    cm6Preconditions(c, s, b)
    c.same(s.aEff.metadata.str("sourcePointer"), Some(P0), "A's R2 sourcePointer before step 3")
    c.same(s.bEff.metadata.str("sourcePointer"), Some(P1), "B's R2 sourcePointer before step 3")
    cm6Blocked(c, s)
    c.done(s.s3.report.render)
  }

  private lazy val cm6bRow: (Cm6, EmbeddingWorkUnit) = {
    val b = r2p(P0, Ra, CtxV2)
    (cm6("cm6b", b, 0xf610), b)
  }

  test(
    "CM-6b (record 023 s3): R2 identical in B except provenance policyVersion ctx-v2: back to A " +
      "with R2 carried is BLOCKED carried-metadata-unreconcilable, calls 0, B stays selected, exit 2"
  ) {
    val (s, b) = cm6bRow
    info(cm6Observed("CM-6b step 3 (pre-fix evidence when it fails)", s))
    val c = new Checks
    cm6Preconditions(c, s, b)
    c.same(
      s.aEff.metadata.values - "runId" -- ModelKeys,
      s.bEff.metadata.values - "runId" -- ModelKeys,
      "A's and B's R2 metadata apart from run and model fields"
    )
    c.same(
      sourceProvenance(s.aEff.provenance),
      sourceProvenance(s.bEff.provenance),
      "A's and B's R2 producer, sources and sourcesPointer"
    )
    c.same(s.aEff.provenance.runId, s.bEff.provenance.runId, "A's and B's R2 provenance runId")
    c(
      s.aEff.provenance.policyVersion != s.bEff.provenance.policyVersion,
      "fixture: A's and B's R2 policyVersion are equal"
    )
    cm6Blocked(c, s)
    c.done(s.s3.report.render)
  }

  private lazy val cm6cRow: (Cm6, EmbeddingWorkUnit) = {
    val b = r2p(P0, Rb, CtxV1)
    (cm6("cm6c", b, 0xf620), b)
  }

  test(
    "CM-6c (record 023 s3): R2 identical in B except provenance runId: back to A with R2 carried " +
      "is SELECTED A, calls 0, metadataUpdated 0, A's own record served (run field not compared)"
  ) {
    val (s, b) = cm6cRow
    info(cm6Observed("CM-6c step 3", s))
    val rep = s.s3.report
    val c = new Checks
    cm6Preconditions(c, s, b)
    c.same(
      otherProvenance(s.aEff.provenance),
      otherProvenance(s.bEff.provenance),
      "A's and B's R2 version and textHash fields"
    )
    c.same(
      sourceProvenance(s.aEff.provenance),
      sourceProvenance(s.bEff.provenance),
      "A's and B's R2 producer, sources and sourcesPointer"
    )
    c(
      s.aEff.provenance.runId != s.bEff.provenance.runId,
      "fixture: the provenance runIds are equal"
    )
    c.same(rep.index(X).outcome, CommitOutcome.Selected, "step 3 outcome")
    c.same(s.selectedAfter, Some(genA), "selection after step 3")
    c.same(s.s3.calls, 0, "step 3 provider calls")
    countIs(c, rep, "embeddingCalls", 0, X)
    countIs(c, rep, "vectorsWritten", 0, X)
    countIs(c, rep, "selectedGenerationChanged", 1, X)
    metadataUpdatedIs(c, s.s3, 0)
    c.same(rep.exitCode, 0, "step 3 exit code")
    c(!reconciledEvent(s.dir, runId(0xf620 + 3)), "step 3 logged carried-metadata-reconciled")
    // A's own record is served: entry, metadata and provenance (Ra, ctx-v1) unchanged.
    c.same(s.aEntryAfter, Some(s.aEntry), "A's live R2 entry")
    c.same(s.served.map(_.vectorKey), Some(k2), "R2 served key")
    c.same(s.served.map(_.metadata), Some(s.aEff.metadata), "R2 served metadata = A's own")
    c.same(s.servedProvenance, Some(s.aEff.provenance), "R2 served provenance = A's own")
    c.same(s.servedProvenance.map(_.runId), Some(Ra), "R2 served provenance runId")
    c.same(
      s.servedProvenance.flatMap(_.policyVersion),
      Some(CtxV1),
      "R2 served provenance policyVersion"
    )
    c.same(
      diff(s.aGen, s.aGenAfter).filterNot(_.startsWith(genPrefix(genA) + "generation.json:")),
      Vector.empty[String],
      "A's files other than generation.json"
    )
    c.same(s.aR2BytesAfter, s.aR2Bytes, "A's R2 vector file bytes")
    c.same(
      (s.outsideAfter.keySet -- s.outside.keySet).toVector.sorted,
      Vector.empty[String],
      "files created outside the per-run files"
    )
    c.same(
      s.outside.keySet
        .intersect(s.outsideAfter.keySet)
        .filter(k => s.outside(k) != s.outsideAfter(k))
        -- Set(genPrefix(genA) + "generation.json", selectedPath(X)),
      Set.empty[String],
      "files modified beyond A's generation record and the pointer"
    )
    c.done(rep.render)
  }

  // ---- CM-4: unreconcilable ------------------------------------------------------------------------

  test(
    "CM-4 (record 016 s4): with B's R2 metadata record altered, run 4 is BLOCKED " +
      "carried-metadata-unreconcilable, calls 0, B stays selected, A unchanged except " +
      "lastValidation, exit 2"
  ) {
    val dir = tempDir("cm4")
    val before = cm2Steps1to3(dir)
    val store = new LocalGenerationStore(dir)
    val ref = store
      .live(genB)
      .byChunk
      .get(chunk2)
      .flatMap(_.metadataRecord)
      .getOrElse(throw new AssertionError("B's R2 has no metadata record after step 3"))
    val path = store
      .metadataRecordPath(genB, ref)
      .fold(e => throw new AssertionError(e), identity)
    // Forge the record: plausible JSON naming another pointer, so its bytes no longer hash to ref.
    val original = new String(Files.readAllBytes(path), StandardCharsets.UTF_8)
    assert(original.contains(P1), "B's record does not hold p1")
    Files.write(path, original.replace(P1, P1 + "-forged").getBytes(StandardCharsets.UTF_8))
    assert(store.readMetadataRecord(genB, ref).isLeft, "the forged record still verifies")
    val aGen = snapshot(dir, under = rel(dir, generationDir(dir, genA)))
    val aInfo = store.info(genA)
    val outside = outsidePerRun(dir)
    val pointer = snapshot(dir, under = selectedPath(X))
    val s4 = run(dir, c2run4, fpA, Vector(R1))
    info(observed("CM-4 step 4 (pre-repair evidence when it fails)", dir, s4))
    val c = new Checks
    c.same(s4.report.index(X).outcome.wire, "BLOCKED", "outcome")
    c.same(
      blockedCode(s4.report.index(X).outcome),
      Some("carried-metadata-unreconcilable"),
      "outcome code"
    )
    c.same(s4.calls, 0, "provider calls")
    countIs(c, s4.report, "embeddingCalls", 0, X)
    countIs(c, s4.report, "vectorsWritten", 0, X)
    countIs(c, s4.report, "selectedGenerationChanged", 0, X)
    metadataUpdatedIs(c, s4, 0)
    c.same(s4.report.exitCode, 2, "exit code")
    c.same(selectedOf(dir), Some(genB), "selection")
    c.same(diff(pointer, snapshot(dir, under = selectedPath(X))), Vector.empty[String], "pointer")
    val aDiff = diff(aGen, snapshot(dir, under = rel(dir, generationDir(dir, genA))))
    c.same(
      aDiff.filterNot(_.startsWith(genPrefix(genA) + "generation.json:")),
      Vector.empty[String],
      "A's files other than generation.json"
    )
    c.same(
      store.info(genA).map(_.copy(lastValidation = None)),
      aInfo.map(_.copy(lastValidation = None)),
      "A's generation record apart from lastValidation"
    )
    c.same(vectorBytes(dir, genA, k2), before.aR2Bytes, "A's R2 vector file bytes")
    val after = outsidePerRun(dir)
    c.same((after.keySet -- outside.keySet).toVector.sorted, Vector.empty[String], "files created")
    c.same((outside.keySet -- after.keySet).toVector.sorted, Vector.empty[String], "files deleted")
    c.same(
      after.keySet.intersect(outside.keySet).filter(k => after(k) != outside(k)) --
        Set(genPrefix(genA) + "generation.json"),
      Set.empty[String],
      "files modified beyond A's generation record"
    )
    c.same(
      sha256Hex(Files.readAllBytes(path)),
      sha256Hex(
        original.replace(P1, P1 + "-forged").getBytes(StandardCharsets.UTF_8)
      ),
      "the forged record is kept as it is"
    )
    c.done(s4.report.render)
  }

  // ---- CM-5: isolation ----------------------------------------------------------------------------

  private val Pu1 =
    unit(U, "work:adv-p8t6-u1", "Synthetic P8-T6 unrelated paper U1. Invented text.", Producer)
  private val Pu2 =
    unit(U, "work:adv-p8t6-u2", "Synthetic P8-T6 unrelated paper U2. Invented text.", Producer)
  private def uInput(step: Int): Vector[EmbeddingWorkUnit] =
    if (step == 4) Vector(Pu1, Pu2) else Vector(Pu1)

  private def uIndexJson(rep: IngestionReport): ujson.Value =
    rep.toJson("indexes").arr.find(_("logicalIndex").str == U.name).getOrElse(ujson.Null)

  private def uFiles(dir: Path): Map[String, String] = snapshot(dir, under = "indexes/" + U.name)

  /** The control: the same U input in the same runs, with no input for X at all. */
  private lazy val cm5Control: (Step, Map[String, String]) = {
    val dir = tempDir("cm5-control")
    (1 to 3).foreach(i => run(dir, runId(0xf200 + i), fpA, uInput(i)))
    val s4 = run(dir, c2run4, fpA, uInput(4))
    (s4, uFiles(dir))
  }

  private def cm5(tag: String, corruptB: Boolean): Unit = {
    val dir = tempDir(tag)
    cm2Steps1to3(dir, uInput)
    if (corruptB) {
      val store = new LocalGenerationStore(dir)
      store.live(genB).byChunk.get(chunk2).flatMap(_.metadataRecord).foreach { ref =>
        store.metadataRecordPath(genB, ref).foreach { p =>
          val s = new String(Files.readAllBytes(p), StandardCharsets.UTF_8)
          Files.write(p, s.replace(P1, P1 + "-forged").getBytes(StandardCharsets.UTF_8))
        }
      }
    }
    val s4 = run(dir, c2run4, fpA, Vector(R1) ++ uInput(4))
    info(observed(tag + " step 4, X", dir, s4))
    val (control, controlFiles) = cm5Control
    val c = new Checks
    c.same(uIndexJson(s4.report), uIndexJson(control.report), "U's report entry")
    c.same(s4.report.index(U).outcome, CommitOutcome.LiveSetUpdated, "U's outcome")
    c.same(s4.otherCalls, control.otherCalls, "U's provider calls")
    c.same(s4.otherCalls, 1, "U's provider calls (Pu2 only)")
    c.same(diff(controlFiles, uFiles(dir)), Vector.empty[String], "U's files vs the control")
    c.same(selectedOf(dir, U), Some(gid(U, fpA)), "U's selection")
    // X's own outcome under the rule (record 016 s3 items 2 and 4).
    if (corruptB) {
      c.same(
        blockedCode(s4.report.index(X).outcome),
        Some("carried-metadata-unreconcilable"),
        "X's outcome code"
      )
      c.same(s4.report.exitCode, 2, "exit code")
    } else {
      c.same(s4.report.index(X).outcome, CommitOutcome.Selected, "X's outcome")
      c.same(
        hitOf(dir, chunk2).flatMap(_.metadata.str("sourcePointer")),
        Some(P1),
        "X's R2 sourcePointer"
      )
      c.same(s4.report.exitCode, 0, "exit code")
    }
    c.done(s4.report.render)
  }

  test(
    "CM-5 (record 016 s4): CM-2 with a second index that has input in run 4: its outcome and " +
      "files equal a control run without X"
  ) {
    cm5("cm5", corruptB = false)
  }

  test(
    "CM-5 with CM-4 (record 016 s3 items 3, 4): when X is blocked unreconcilable the other " +
      "index still commits, equal to the control"
  ) {
    cm5("cm5-blocked", corruptB = true)
  }

  // ---- D1: disposition 1 ---------------------------------------------------------------------------

  test(
    "D1 (record 016 s4): a partial batch failure persists R1 v2 but BLOCKS incomplete and keeps " +
      "serving v1; a later run reuses v2 with 0 calls, LIVE_SET_UPDATED"
  ) {
    val dir = tempDir("d1")
    val d1 = "adv-p8t6-d1-r1"
    val v1 = unit(X, d1, "Synthetic P8-T6 D1 researcher R1, version one.", Producer)
    val v2 = unit(X, d1, "Synthetic P8-T6 D1 researcher R1, version two.", Producer)
    val r3 = unit(X, "adv-p8t6-d1-r3", "Synthetic P8-T6 D1 researcher R3, unembeddable.", Producer)
    val reason = "p8t6 injected permanent failure: synthetic text R3 is unembeddable"
    def bad(): ScriptedProvider = scripted(fpA) { (self, _, texts) =>
      if (texts.contains(r3.text)) Left(EmbeddingFailure.Permanent(reason))
      else Right(self.honest(texts))
    }
    def query(): Vector[QueryHit] =
      LocalVectorQuery
        .query(dir, X, vec(fpA.modelId, fpA.dimension, v1.text), fpA, 10)
        .fold(e => throw new AssertionError("query refused: " + e), identity)
    val ra = runId(0xf401)
    val rb = runId(0xf402)
    val rc = runId(0xf403)
    val c = new Checks
    val rep1 = ok(ingestion(dir).run(ra, Vector(v1), all(honest(fpA))))
    c.same(rep1.index(X).outcome, CommitOutcome.Selected, "step 1 outcome")
    val p2 = bad()
    val rep2 = ok(ingestion(dir).run(rb, Vector(v2, r3), all(p2)))
    info("D1 step 2 observed: calls=" + p2.calls + " batches=" + p2.batchSizes)
    val store = new LocalGenerationStore(dir)
    c(Files.isRegularFile(store.vectorPath(genA, key(v2))), "R1 v2 vector was not persisted")
    c.same(
      store.readVector(genA, key(v2)).map(v => (v.chunk, v.contentRevision)),
      Some((v2.logicalChunk, v2.contentRevision)),
      "R1 v2 stored vector"
    )
    c.same(rep2.index(X).outcome.wire, "BLOCKED", "step 2 outcome")
    c.same(blockedCode(rep2.index(X).outcome), Some("incomplete"), "step 2 outcome code")
    c.same(rep2.exitCode, 2, "step 2 exit code")
    c.same(selectedOf(dir), Some(genA), "step 2 selection")
    c.same(
      query().map(h => (h.chunk, h.vectorKey, h.contentRevision)),
      Vector((v1.logicalChunk, key(v1), v1.contentRevision)),
      "served after step 2 (R1 v1 only)"
    )
    val p3 = bad()
    val rep3 = ok(ingestion(dir).run(rc, Vector(v2), all(p3)))
    c.same(p3.calls, 0, "step 3 provider calls")
    countIs(c, rep3, "embeddingCalls", 0, X)
    countIs(c, rep3, "vectorsWritten", 0, X)
    countIs(c, rep3, "reusedVectors", 1, X)
    c.same(rep3.index(X).outcome, CommitOutcome.LiveSetUpdated, "step 3 outcome")
    c.same(rep3.exitCode, 0, "step 3 exit code")
    c.same(
      query().map(h => (h.chunk, h.vectorKey, h.contentRevision)),
      Vector((v2.logicalChunk, key(v2), v2.contentRevision)),
      "served after step 3 (R1 v2 only)"
    )
    c.done(rep2.render + "\n" + rep3.render)
  }

  // ---- CM-7 and CM-8 (record 031; work order P8-T8) -----------------------------------------------
  //
  // Frozen expectations: docs/agent-runs/phase-08/p8-l2/031-frozen-expectations-cm7-and-different-
  // run-recovery.md, written before these tests from the documented local contract. Every
  // assertion is record 031's row. An observation that differs is a finding for storage-engineer,
  // not a reason to change the row. Observed values are recorded with `info` before any assertion.
  //
  // Fixture: CM-2's sequence with differing producer runs. A's R2 carries provenance runId Ra, B's
  // carries Rb (Ra != Rb), and the provenance versions are equal on both sides (`render-v1`), so
  // record 023 s2 rule 1 does not block and rule 2 (the selected provenance taken whole) applies.
  //
  // CM-8 interrupts run c8-4 through the event-clock seam of Pb3CommitSelectCrashSpec: the first
  // event-clock read after A's live.json changes is the `generation-validated` event, which comes
  // after `store.commit` (live.json, then generation.json) and before `store.select`. Here the
  // clock throws an Error in-process instead of halting a child JVM: between the commit and
  // `run` returning, the only `finally` is the state lock's `close`, and a process death also
  // releases that OS file lock, so the persisted state is the same. Recovery runs under a
  // DIFFERENT run ID, c8-5. CM-8 asserts no requirement that a served record claims the promoting
  // run (record 029 item 2); the attribution kinds are labelled [record-writer], [selection] and
  // [commit]. The CM-6c exception (record 023 s2 rule 3) and its test above are unchanged.

  private val c7run1 = runId(0xf701)
  private val c7run2 = runId(0xf702)
  private val c7run3 = runId(0xf703)
  private val c7run4 = runId(0xf704)
  private val Ra7 = runId(0xf7a0)
  private val Rb7 = runId(0xf7b0)

  private val c8run1 = runId(0xf801)
  private val c8run2 = runId(0xf802)
  private val c8run3 = runId(0xf803)
  private val c8run4 = runId(0xf804)
  private val c8run5 = runId(0xf805)
  private val Ra8 = runId(0xf8a0)
  private val Rb8 = runId(0xf8b0)

  /** The provenance version fields compared by record 023 s2 rule 1. */
  private def versions(p: Provenance): (Option[String], Option[String], Option[String]) =
    (p.policyVersion, p.modelVersion, p.promptVersion)

  private def pointerString(p: Option[SelectionPointer]): String =
    p.fold("<none>")(x =>
      "(generationId=" + x.generationId.value + ", selectedByRunId=" +
        x.selectedByRunId + ")"
    )

  private def manifestOf(dir: Path, g: GenerationId): Option[GenerationManifest] =
    new LocalGenerationStore(dir).info(g).flatMap(_.manifest)

  private def metadataDir(g: GenerationId): String = genPrefix(g) + "metadata/"

  /** State after steps 1-3 of CM-7 / CM-8 (record 031): run1 fpA {R1, R2 p0 producer ra}; run2 fpB
    * {R1, R2 p0 producer rb}; run3 fpB {R1, R2 p1 producer rb} (PB1 update in B).
    */
  private final case class Cm7Before(
      s1: Step,
      s2: Step,
      s3: Step,
      aUnit: EmbeddingWorkUnit,
      bUnit: EmbeddingWorkUnit,
      aEntry: LiveEntry,
      aEff: StoredVector,
      bEff: StoredVector,
      bServed: Option[VectorMetadata],
      aR2Bytes: Option[String],
      aLiveBytes: Vector[Byte],
      vectors: Map[String, String],
      outside: Map[String, String],
      bGen: Map[String, String],
      pointer: Option[SelectionPointer],
      pointerFile: Map[String, String],
      aManifest: Option[GenerationManifest]
  )

  private def cm7Steps1to3(
      dir: Path,
      run1: RunId,
      run2: RunId,
      run3: RunId,
      ra: RunId,
      rb: RunId
  ): Cm7Before = {
    val aUnit = r2p(P0, ra, Render)
    val bUnit = r2p(P1, rb, Render)
    val s1 = run(dir, run1, fpA, Vector(R1, aUnit))
    val s2 = run(dir, run2, fpB, Vector(R1, r2p(P0, rb, Render)))
    val s3 = run(dir, run3, fpB, Vector(R1, bUnit))
    val (aEntry, aEff) =
      liveOf(dir, genA, chunk2).getOrElse(throw new AssertionError("A has no readable R2"))
    Cm7Before(
      s1,
      s2,
      s3,
      aUnit,
      bUnit,
      aEntry,
      aEff,
      effectiveOf(dir, genB, chunk2),
      hitOf(dir, chunk2).map(_.metadata),
      vectorBytes(dir, genA, k2),
      Files.readAllBytes(generationDir(dir, genA).resolve("live.json")).toVector,
      allVectors(dir),
      outsidePerRun(dir),
      snapshot(dir, under = rel(dir, generationDir(dir, genB))),
      new LocalGenerationStore(dir).selected(X),
      snapshot(dir, under = selectedPath(X)),
      manifestOf(dir, genA)
    )
  }

  /** Steps 1-3 of record 031 (the same for CM-7 and CM-8), and the fixture they depend on. */
  private def cm7Preconditions(c: Checks, b: Cm7Before, ra: RunId, rb: RunId): Unit = {
    c.same(b.s1.report.index(X).outcome, CommitOutcome.Selected, "step 1 outcome (SELECTED A)")
    c.same(b.s2.report.index(X).outcome, CommitOutcome.Selected, "step 2 outcome (SELECTED B)")
    c.same(b.s3.report.index(X).outcome, CommitOutcome.LiveSetUpdated, "step 3 outcome (PB1 in B)")
    c.same(b.s3.calls, 0, "step 3 provider calls")
    metadataUpdatedIs(c, b.s3, 1)
    c.same(b.pointer.map(_.generationId), Some(genB), "selection after step 3")
    c.same(b.bServed.flatMap(_.str("sourcePointer")), Some(P1), "B serves p1 after step 3")
    c.same(b.aEff.metadata.str("sourcePointer"), Some(P0), "A's own R2 holds p0 before step 4")
    c.same(b.aEff.vectorKey, k2, "A's R2 key")
    c.same(b.bEff.vectorKey, k2, "B's R2 key")
    c.same(b.aEff.provenance, b.aUnit.provenance, "A's R2 effective provenance before step 4")
    c.same(b.bEff.provenance, b.bUnit.provenance, "B's R2 effective provenance before step 4")
    c.same(b.aEff.provenance.runId, ra, "fixture: A's R2 producer run")
    c.same(b.bEff.provenance.runId, rb, "fixture: B's R2 producer run")
    c(ra != rb, "fixture: the producer runs are equal")
    c.same(versions(b.aEff.provenance), versions(b.bEff.provenance), "fixture: versions equal")
    c.same(b.aEff.provenance.policyVersion, Some(Render), "fixture: provenance policyVersion")
    c.same(only(b.aEff.metadata, ModelKeys), modelFieldsOf(fpA), "A's R2 model fields")
    c.same(only(b.bEff.metadata, ModelKeys), modelFieldsOf(fpB), "B's R2 model fields")
  }

  // ---- CM-7 ------------------------------------------------------------------------------------

  private final case class Cm7(
      dir: Path,
      before: Cm7Before,
      s4: Step,
      served: Option[QueryHit],
      selectedAfter: Option[GenerationId],
      aAfter: Option[(LiveEntry, StoredVector)],
      aR2BytesAfter: Option[String],
      vectorsAfter: Map[String, String],
      outsideAfter: Map[String, String],
      bGenAfter: Map[String, String],
      events: Vector[String]
  )

  private lazy val cm7: Cm7 = {
    val dir = tempDir("cm7")
    val before = cm7Steps1to3(dir, c7run1, c7run2, c7run3, Ra7, Rb7)
    val s4 = run(dir, c7run4, fpA, Vector(R1))
    Cm7(
      dir,
      before,
      s4,
      hitOf(dir, chunk2),
      selectedOf(dir),
      liveOf(dir, genA, chunk2),
      vectorBytes(dir, genA, k2),
      allVectors(dir),
      outsidePerRun(dir),
      snapshot(dir, under = rel(dir, generationDir(dir, genB))),
      eventTypes(dir, c7run4)
    )
  }

  private def cm7Info(s: Cm7): Unit = {
    info(observed("CM-7 step 4", s.dir, s.s4))
    info(
      "CM-7 step 4 observed served R2 metadata: " +
        s.served.fold("<not served>")(h => ujson.write(h.metadata.toJson))
    )
    info(
      "CM-7 step 4 observed served provenance: " +
        s.aAfter.fold("<none>")(x => Provenance.write(x._2.provenance)) + " | A before " +
        provString(Some(s.before.aEff.provenance)) + " | B before " +
        provString(Some(s.before.bEff.provenance))
    )
    info(
      "CM-7 step 4 observed files created outside the per-run files: " +
        (s.outsideAfter.keySet -- s.before.outside.keySet).toVector.sorted.mkString(", ") +
        " | carried-metadata-reconciled events: " +
        s.events.count(_ == "carried-metadata-reconciled")
    )
  }

  test(
    "CM-7 (record 031) steps 1-4: producers Ra/Rb with equal versions; back to A with R2 carried " +
      "is SELECTED, 0 provider calls, metadataUpdated 1, one carried-metadata-reconciled, exit 0"
  ) {
    val s = cm7
    cm7Info(s)
    val rep = s.s4.report
    val c = new Checks
    cm7Preconditions(c, s.before, Ra7, Rb7)
    c.same(rep.index(X).outcome, CommitOutcome.Selected, "step 4 outcome")
    c.same(s.selectedAfter, Some(genA), "selection after step 4")
    c.same(s.s4.calls, 0, "step 4 provider calls")
    countIs(c, rep, "embeddingCalls", 0, X)
    countIs(c, rep, "vectorsWritten", 0, X)
    metadataUpdatedIs(c, s.s4, 1)
    c.same(
      s.events.count(_ == "carried-metadata-reconciled"),
      1,
      "step 4 carried-metadata-reconciled events"
    )
    c.same(rep.exitCode, 0, "step 4 exit code")
    c.done(rep.render)
  }

  test(
    "CM-7 (record 031) step 4: served R2 metadata is sourcePointer p1, B's source-document keys, " +
      "A's identity keys, fpA's model keys, metadata runId = the reconciling run c7-4"
  ) {
    val s = cm7
    val b = s.before
    info(
      "CM-7 step 4 observed served R2 metadata: " +
        s.served.fold("<not served>")(h => ujson.write(h.metadata.toJson))
    )
    val c = new Checks
    c.same(s.served.map(_.vectorKey), Some(k2), "R2 served vector key")
    s.served.map(_.metadata) match {
      case None    => c(false, "R2 is not served after step 4")
      case Some(m) =>
        c.same(m.str("sourcePointer"), Some(P1), "R2 served sourcePointer (p0 = rollback)")
        c.same(
          only(m, SourceDocumentKeys),
          only(b.bEff.metadata, SourceDocumentKeys),
          "source-document keys = B's effective"
        )
        c.same(only(m, IdentityKeys), only(b.aEff.metadata, IdentityKeys), "identity keys = A's")
        c.same(only(m, ModelKeys), modelFieldsOf(fpA), "model keys = fpA's")
        c.same(m.str("runId"), Some(c7run4.value), "metadata runId = reconciling run c7-4")
        c.same(m.values, composed(b.aEff.metadata, b.bEff.metadata, Some(c7run4)), "exact map")
    }
    c.done("")
  }

  test(
    "CM-7 (record 031) step 4: served provenance equals B's effective provenance in every field, " +
      "so runId = Rb (not Ra), with the versions equal on both sides"
  ) {
    val s = cm7
    val b = s.before
    val c = new Checks
    s.aAfter match {
      case None         => c(false, "A has no readable live R2 after step 4")
      case Some((_, v)) =>
        info(
          "CM-7 step 4 observed served provenance: " + provString(Some(v.provenance)) +
            " (Ra=" + Ra7.value + ", Rb=" + Rb7.value + ")"
        )
        c.same(v.provenance, b.bEff.provenance, "served provenance = B's effective (all fields)")
        c.same(v.provenance.runId, Rb7, "served provenance runId")
        c.same(versions(v.provenance), versions(b.bEff.provenance), "served versions = B's")
        c.same(versions(v.provenance), versions(b.aEff.provenance), "served versions = A's")
    }
    c.done("")
  }

  test(
    "CM-7 (record 031) step 4: vector key and A's R2 vector bytes unchanged, B's files unchanged, " +
      "exactly one new file outside the per-run files (A's metadata record)"
  ) {
    val s = cm7
    val b = s.before
    val c = new Checks
    c(b.aR2Bytes.isDefined, "A's R2 vector file is missing before step 4")
    c.same(s.aR2BytesAfter, b.aR2Bytes, "A's R2 vector file bytes")
    c.same(s.vectorsAfter, b.vectors, "vector files (none created, none changed)")
    c.same(diff(b.bGen, s.bGenAfter), Vector.empty[String], "B's generation files")
    val created = s.outsideAfter.keySet -- b.outside.keySet
    info("CM-7 step 4 observed files created: " + created.toVector.sorted.mkString(", "))
    c.same(created.size, 1, "number of files created outside the per-run files")
    s.aAfter match {
      case None             => c(false, "A has no readable live R2 after step 4")
      case Some((entry, v)) =>
        c.same(entry.vectorKey, k2, "A's live R2 vector key")
        c.same(v.vectorKey, k2, "A's effective R2 vector key")
        c.same(entry.contentRevision, b.aEntry.contentRevision, "A's live R2 revision")
        c.same(v.fingerprintId, fpA.id, "A's live R2 fingerprint")
        val store = new LocalGenerationStore(s.dir)
        entry.metadataRecord match {
          case None      => c(false, "A's live R2 references no metadata record")
          case Some(ref) =>
            c(entry.metadataRecord != b.aEntry.metadataRecord, "A's R2 record reference unchanged")
            val expected =
              store.metadataRecordPath(genA, ref).toOption.map(p => rel(s.dir, p)).toSet
            c.same(created, expected, "the one created file is A's new R2 metadata record")
            store.readMetadataRecord(genA, ref) match {
              case Left(e)  => c(false, "A's R2 metadata record does not verify: " + e)
              case Right(r) =>
                c.same(r.vectorKey, k2, "record vectorKey")
                c.same(r.fingerprintId, fpA.id, "record fingerprintId")
                c.same(Some(r.metadata), s.served.map(_.metadata), "record metadata = served")
                c.same(r.provenance, b.bEff.provenance, "record provenance = B's effective")
            }
        }
    }
    c.done("")
  }

  // ---- CM-8 ------------------------------------------------------------------------------------

  /** Simulated process death at the event-clock seam (see the section comment). */
  private final class Cm8Interrupted
      extends Error("P8-T8 simulated process death after store.commit, before select")

  /** Throws `Cm8Interrupted` at the first event-clock read after A's live.json bytes change. */
  private final class AfterCommitBeforeSelect(live: Path, before: Vector[Byte]) extends EventClock {
    @volatile var fired: Boolean = false
    def now(): java.time.Instant = {
      if (!fired && Files.isRegularFile(live) && Files.readAllBytes(live).toVector != before) {
        fired = true
        throw new Cm8Interrupted
      }
      java.time.Instant.parse("2026-01-01T00:00:00Z")
    }
  }

  private final case class Cm8(
      dir: Path,
      before: Cm7Before,
      interrupted: Boolean,
      step4Completed: Option[IngestionReport],
      events4: Vector[String],
      // after the interruption of c8-4
      pointer4: Option[SelectionPointer],
      pointerFile4: Map[String, String],
      manifest4: Option[GenerationManifest],
      entry4: Option[LiveEntry],
      record4: Option[Either[String, MetadataRecord]],
      verify4: Boolean,
      outside4: Map[String, String],
      // after c8-5
      s5: Step,
      events5: Vector[String],
      served5: Option[QueryHit],
      a5: Option[(LiveEntry, StoredVector)],
      pointer5: Option[SelectionPointer],
      manifest5: Option[GenerationManifest],
      outside5: Map[String, String]
  )

  private lazy val cm8: Cm8 = {
    val dir = tempDir("cm8")
    val before = cm7Steps1to3(dir, c8run1, c8run2, c8run3, Ra8, Rb8)
    val clock =
      new AfterCommitBeforeSelect(generationDir(dir, genA).resolve("live.json"), before.aLiveBytes)
    val px = honest(fpA)
    val completed =
      try
        Some(ok(ingestion(dir, clock = clock).run(c8run4, Vector(R1), P8l2.providers(px, X -> px))))
      catch { case _: Cm8Interrupted => None }
    val store = new LocalGenerationStore(dir)
    val entry4 = store.live(genA).byChunk.get(chunk2)
    val record4 = entry4.flatMap(_.metadataRecord).map(ref => store.readMetadataRecord(genA, ref))
    val pointer4 = store.selected(X)
    val pointerFile4 = snapshot(dir, under = selectedPath(X))
    val manifest4 = manifestOf(dir, genA)
    val verify4 = store.verify(genA).ok
    val outside4 = outsidePerRun(dir)
    val events4 = eventTypes(dir, c8run4)
    val s5 = run(dir, c8run5, fpA, Vector(R1))
    Cm8(
      dir,
      before,
      clock.fired,
      completed,
      events4,
      pointer4,
      pointerFile4,
      manifest4,
      entry4,
      record4,
      verify4,
      outside4,
      s5,
      eventTypes(dir, c8run5),
      hitOf(dir, chunk2),
      liveOf(dir, genA, chunk2),
      new LocalGenerationStore(dir).selected(X),
      manifestOf(dir, genA),
      outsidePerRun(dir)
    )
  }

  private def recordString(r: Option[Either[String, MetadataRecord]]): String =
    r match {
      case None           => "<no record reference>"
      case Some(Left(e))  => "<record does not verify: " + e + ">"
      case Some(Right(x)) =>
        "(metadata.runId=" + x.metadata.str("runId").getOrElse("<none>") + ", sourcePointer=" +
          x.metadata.str("sourcePointer").getOrElse("<none>") + ", modelId=" +
          x.metadata.str("modelId").getOrElse("<none>") + ", provenance " +
          provString(Some(x.provenance)) + ")"
    }

  private def cm8Info(s: Cm8): Unit = {
    info(
      "CM-8 run ids: c8-2=" + c8run2.value + " c8-3=" + c8run3.value + " c8-4=" + c8run4.value +
        " c8-5=" + c8run5.value + " Ra=" + Ra8.value + " Rb=" + Rb8.value
    )
    info(
      "CM-8 step 4 (interrupted) observed: interrupted=" + s.interrupted + " completed=" +
        s.step4Completed.fold("no")(r => "yes " + r.index(X).outcome.wire) + " events=" +
        s.events4.mkString(",") + " | selected.json " + pointerString(s.pointer4) +
        " (after step 3 " + pointerString(s.before.pointer) + ") | A manifest committedByRunId=" +
        s.manifest4.fold("<none>")(_.committedByRunId) + " | A verify ok=" + s.verify4 +
        " | A live R2 metadataRecord=" + s.entry4.flatMap(_.metadataRecord).getOrElse("<none>") +
        " record " + recordString(s.record4)
    )
    info(
      "CM-8 step 4 observed files created outside the per-run files: " +
        (s.outside4.keySet -- s.before.outside.keySet).toVector.sorted.mkString(", ")
    )
    info(observed("CM-8 step 5 (different run c8-5)", s.dir, s.s5))
    info(
      "CM-8 step 5 observed: [record-writer] served metadata runId=" +
        s.served5.flatMap(_.metadata.str("runId")).getOrElse("<none>") +
        " served provenance " + provString(s.a5.map(_._2.provenance)) +
        " | [selection] selected.json " + pointerString(s.pointer5) +
        " | [commit] A manifest committedByRunId=" + s.manifest5.fold("<none>")(
          _.committedByRunId
        ) +
        " | A live R2 metadataRecord=" +
        s.a5.flatMap(_._1.metadataRecord).getOrElse("<none>") + " | events=" +
        s.events5.mkString(",") + " | files created outside the per-run files: " +
        (s.outside5.keySet -- s.outside4.keySet).toVector.sorted.mkString(", ")
    )
    info(
      "CM-8 step 5 observed served R2 metadata: " +
        s.served5.fold("<not served>")(h => ujson.write(h.metadata.toJson))
    )
  }

  test(
    "CM-8 (record 031) step 4: run c8-4 interrupted after the reconciled commit and before " +
      "select: selected.json unchanged (B), A's manifest committedByRunId = c8-4, A's live R2 " +
      "references a record R with metadata runId c8-4, sourcePointer p1 and B's provenance (Rb)"
  ) {
    val s = cm8
    cm8Info(s)
    val b = s.before
    val c = new Checks
    cm7Preconditions(c, b, Ra8, Rb8)
    c(s.interrupted, "the event-clock seam never fired after A's live.json changed")
    c(s.step4Completed.isEmpty, "run c8-4 completed instead of being interrupted")
    // Selection: unchanged by the interrupted run.
    c.same(
      diff(b.pointerFile, s.pointerFile4),
      Vector.empty[String],
      "[selection] selected.json bytes"
    )
    c.same(s.pointer4, b.pointer, "[selection] selection pointer after the interruption")
    c.same(s.pointer4.map(_.generationId), Some(genB), "[selection] selected generation (B)")
    // Commit: done by c8-4.
    c.same(
      s.manifest4.map(_.committedByRunId),
      Some(c8run4.value),
      "[commit] A's manifest committedByRunId"
    )
    // Record writer: c8-4 wrote the reconciled record R.
    c(
      s.entry4.flatMap(_.metadataRecord).isDefined &&
        s.entry4.flatMap(_.metadataRecord) != b.aEntry.metadataRecord,
      "A's live R2 does not reference a new metadata record"
    )
    c.same(s.entry4.map(_.vectorKey), Some(k2), "A's live R2 vector key")
    s.record4 match {
      case Some(Right(r)) =>
        c.same(r.metadata.str("runId"), Some(c8run4.value), "[record-writer] R metadata runId")
        c.same(r.metadata.str("sourcePointer"), Some(P1), "R sourcePointer")
        c.same(only(r.metadata, ModelKeys), modelFieldsOf(fpA), "R model keys = fpA's")
        c.same(r.provenance, b.bEff.provenance, "R provenance = B's effective")
        c.same(r.provenance.runId, Rb8, "R provenance runId")
      case other => c(false, "A's live R2 record R is not readable: " + recordString(other))
    }
    val created = s.outside4.keySet -- b.outside.keySet
    val expected = (for {
      ref <- s.entry4.flatMap(_.metadataRecord)
      p <- new LocalGenerationStore(s.dir).metadataRecordPath(genA, ref).toOption
    } yield rel(s.dir, p)).toSet
    c.same(created, expected, "files created by c8-4 outside the per-run files (record R only)")
    c.done("")
  }

  test(
    "CM-8 (record 031) step 5: a DIFFERENT run c8-5 selects A with 0 calls and metadataUpdated 0, " +
      "serves record R unchanged ([record-writer] c8-4, provenance Rb), selected.json names c8-5 " +
      "([selection]) and A's manifest committedByRunId is c8-5 ([commit])"
  ) {
    val s = cm8
    cm8Info(s)
    val b = s.before
    val rep = s.s5.report
    val c = new Checks
    // Outcome.
    c.same(rep.index(X).outcome, CommitOutcome.Selected, "step 5 outcome")
    c.same(rep.exitCode, 0, "step 5 exit code")
    c.same(s.s5.calls, 0, "step 5 provider calls")
    countIs(c, rep, "embeddingCalls", 0, X)
    metadataUpdatedIs(c, s.s5, 0)
    c(
      !s.events5.contains("carried-metadata-reconciled"),
      "step 5 logged carried-metadata-reconciled"
    )
    // Record writer: the served record is R, written by the interrupted run c8-4.
    val r = s.record4.flatMap(_.toOption)
    c(r.isDefined, "record R of step 4 is not readable: " + recordString(s.record4))
    c.same(s.served5.map(_.vectorKey), Some(k2), "R2 served vector key")
    c.same(s.served5.map(_.metadata), r.map(_.metadata), "[record-writer] served metadata = R")
    c.same(
      s.served5.flatMap(_.metadata.str("runId")),
      Some(c8run4.value),
      "[record-writer] served metadata runId"
    )
    c.same(s.served5.flatMap(_.metadata.str("sourcePointer")), Some(P1), "served sourcePointer")
    s.served5.foreach(h =>
      c.same(only(h.metadata, ModelKeys), modelFieldsOf(fpA), "served model keys = fpA's")
    )
    c.same(s.a5.map(_._2.provenance), r.map(_.provenance), "[record-writer] served provenance = R")
    c.same(s.a5.map(_._2.provenance), Some(b.bEff.provenance), "served provenance = B's (whole)")
    c.same(s.a5.map(_._2.provenance.runId), Some(Rb8), "served provenance runId")
    // A's live R2 entry: unchanged reference to R, no new metadata record file.
    c.same(s.a5.map(_._1), s.entry4, "A's live R2 entry (unchanged reference to R)")
    val created = s.outside5.keySet -- s.outside4.keySet
    c.same(
      created.filter(_.startsWith(metadataDir(genA))),
      Set.empty[String],
      "new metadata record files in A"
    )
    c.same(created, Set.empty[String], "files created by c8-5 outside the per-run files")
    // Selection: c8-5.
    c.same(s.pointer5.map(_.generationId), Some(genA), "[selection] selected generation (A)")
    c.same(s.pointer5.map(_.selectedByRunId), Some(c8run5.value), "[selection] selectedByRunId")
    // Commit: c8-5 (the re-commit).
    c.same(
      s.manifest5.map(_.committedByRunId),
      Some(c8run5.value),
      "[commit] A's manifest committedByRunId"
    )
    c.done(rep.render)
  }
}
