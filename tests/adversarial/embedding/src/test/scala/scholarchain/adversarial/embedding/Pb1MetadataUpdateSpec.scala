package scholarchain.adversarial.embedding

import java.nio.file.{Files, Path}
import java.nio.file.attribute.BasicFileAttributes

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{Provenance, ResearcherId, RunId, SourceRef, SourceType, TimeWindow}
import scholarchain.storage.embedding._

import Emb._
import P8l2._

// Work order P8-T5 (local order P8-L2). Frozen expectations: record 001 section 3.1 (PB1
// metadata-only update) and section 4, table "PB1", steps 1-4. Written from that record and the
// public API before the implementation (order P8-S9, owner storage-engineer).
//
// Fixture (synthetic): index researcher-profile-v1 (X), fingerprint fpA, units R1 and R2. Every
// unit carries provenance from one fixed producer run, so between runs only the field a test
// changes differs; the writing run's ID is excluded from the comparison by record 001 3.1.
//
// The new count `metadataUpdated` is read from `report.toJson` by key (helper `P8l2.count`); an
// absent key is a failed expectation. Effective metadata is read through `LocalVectorQuery.query`
// -> `QueryHit.metadata`.
class Pb1MetadataUpdateSpec extends AnyFunSuite with TempDirs {

  private val X = LogicalIndex.ResearcherProfile
  private val fpA = fp(modelId = "adv-p8l2-pb1-model-a")

  /** Provenance run of every unit: a producer run, never one of the ingestion run IDs below. */
  private val Producer = runId(0xc000)
  private val run1 = runId(0xc101)
  private val run2 = runId(0xc102)
  private val run3 = runId(0xc103)

  private val Text1 = "Synthetic P8-L2 PB1 researcher R1. Invented text for work order P8-T5."
  private val Text2 = "Synthetic P8-L2 PB1 researcher R2. Invented text for work order P8-T5."
  private val PointerOld = "local-adv:adv-p8l2-r1-pointer-old"
  private val PointerNew = "local-adv:adv-p8l2-r1-pointer-new"
  private val PointerR2 = "local-adv:adv-p8l2-r2-pointer"

  private def r1(pointer: String = PointerOld): EmbeddingWorkUnit =
    unit(X, "adv-p8l2-r1", Text1, Producer, sourcePointer = Some(pointer))
  private def r2: EmbeddingWorkUnit =
    unit(X, "adv-p8l2-r2", Text2, Producer, sourcePointer = Some(PointerR2))

  private val genA = gid(X, fpA)

  private def hits(dir: Path, text: String): Vector[QueryHit] =
    LocalVectorQuery
      .query(dir, X, vec(fpA.modelId, fpA.dimension, text), fpA, 10)
      .fold(e => throw new AssertionError("query refused: " + e), identity)

  private def metaOf(dir: Path, u: EmbeddingWorkUnit): Option[VectorMetadata] =
    hits(dir, u.text).find(_.vectorKey == key(u)).map(_.metadata)

  private def pointerOf(dir: Path, u: EmbeddingWorkUnit): Option[String] =
    metaOf(dir, u).flatMap(_.str("sourcePointer"))

  /** Bytes digest and file identity (inode where the platform has one) of every vector file. */
  private def vectorFiles(dir: Path): Map[String, (String, Option[AnyRef])] =
    allVectorFiles(dir).map { p =>
      val a = Files.readAttributes(p, classOf[BasicFileAttributes])
      rel(dir, p) -> (sha256Hex(Files.readAllBytes(p)), Option(a.fileKey()))
    }.toMap

  private final case class Step(report: IngestionReport, provider: ScriptedProvider)

  private final case class Sequence(
      dir: Path,
      s1: Step,
      s2: Step,
      s3: Step,
      s4: Step,
      vectorsAfter1: Map[String, (String, Option[AnyRef])],
      vectorsAfter2: Map[String, (String, Option[AnyRef])],
      valuesAfter1: Option[Vector[Float]],
      valuesAfter2: Option[Vector[Float]],
      pointerR1After2: Option[String],
      pointerR2After2: Option[String],
      outside2: Map[String, String],
      outside3: Map[String, String],
      outside4: Map[String, String],
      pointerR1After4: Option[String]
  )

  private def step(dir: Path, run: RunId, units: Vector[EmbeddingWorkUnit]): Step = {
    val p = honest(fpA)
    Step(ok(ingestion(dir).run(run, units, all(p))), p)
  }

  private lazy val sequence: Sequence = {
    val dir = tempDir("pb1")
    val s1 = step(dir, run1, Vector(r1(), r2))
    val g = new LocalGenerationStore(dir)
    val vectorsAfter1 = vectorFiles(dir)
    val valuesAfter1 = g.readVector(genA, key(r1())).map(_.values)
    val step2Input = Vector(r1(PointerNew), r2)
    val s2 = step(dir, run2, step2Input)
    val vectorsAfter2 = vectorFiles(dir)
    val valuesAfter2 = g.readVector(genA, key(r1())).map(_.values)
    val pR1 = pointerOf(dir, r1(PointerNew))
    val pR2 = pointerOf(dir, r2)
    val outside2 = outsidePerRun(dir)
    val s3 = step(dir, run2, step2Input)
    val outside3 = outsidePerRun(dir)
    val s4 = step(dir, run3, step2Input)
    val outside4 = outsidePerRun(dir)
    Sequence(
      dir,
      s1,
      s2,
      s3,
      s4,
      vectorsAfter1,
      vectorsAfter2,
      valuesAfter1,
      valuesAfter2,
      pR1,
      pR2,
      outside2,
      outside3,
      outside4,
      pointerOf(dir, r1(PointerNew))
    )
  }

  test("fixture: R1 old and new differ only in sourcePointer, so the vector key is equal") {
    assert(key(r1(PointerOld)) == key(r1(PointerNew)))
    assert(r1(PointerOld).contentRevision == r1(PointerNew).contentRevision)
    assert(r1(PointerOld).copy(sourcePointer = PointerNew) == r1(PointerNew))
  }

  test("PB1 step 1 (record 001 s4): run 1 embeds R1, R2 in one call and selects fpA, exit 0") {
    val s = sequence
    val c = new Checks
    c.same(s.s1.provider.calls, 1, "provider calls")
    c.same(s.s1.provider.batchSizes, Vector(2), "batch sizes")
    countIs(c, s.s1.report, "embeddingCalls", 2, X)
    countIs(c, s.s1.report, "vectorsWritten", 2, X)
    c.same(s.s1.report.index(X).outcome, CommitOutcome.Selected, "outcome")
    c.same(s.s1.report.exitCode, 0, "exit code")
    c.same(s.valuesAfter1.isDefined, true, "R1 vector stored after step 1")
    c.done(s.s1.report.render)
  }

  test(
    "PB1 step 2 (record 001 s4): a sourcePointer-only change makes 0 calls, metadataUpdated 1, " +
      "LIVE_SET_UPDATED, exit 0"
  ) {
    val s = sequence
    val rep = s.s2.report
    val c = new Checks
    c.same(s.s2.provider.calls, 0, "provider calls")
    c.same(s.s2.provider.sent, Vector.empty[String], "texts sent")
    countIs(c, rep, "embeddingCalls", 0, X)
    countIs(c, rep, "vectorsWritten", 0, X)
    countIs(c, rep, "alreadyCurrent", 1, X)
    countIs(c, rep, "metadataUpdated", 1, X)
    countIs(c, rep, "reusedVectors", 0, X)
    countIs(c, rep, "revisionsRetired", 0, X)
    countIs(c, rep, "generationsCreated", 0, X)
    countIs(c, rep, "selectedGenerationChanged", 0, X)
    c.same(rep.index(X).outcome, CommitOutcome.LiveSetUpdated, "outcome")
    c.same(rep.exitCode, 0, "exit code")
    c.same(rep.rejections, Vector.empty[Rejection], "rejections")
    c.done(rep.render)
  }

  test(
    "PB1 step 2 (record 001 s3.1): R1's vector file is never rewritten and its values are equal"
  ) {
    val s = sequence
    val c = new Checks
    c(s.vectorsAfter1.nonEmpty, "no vector file after step 1")
    s.vectorsAfter1.foreach { case (path, (digest, fileKey)) =>
      s.vectorsAfter2.get(path) match {
        case None            => c(false, path + " disappeared in step 2")
        case Some((d2, fk2)) =>
          c.same(d2, digest, path + " bytes")
          if (fileKey.isDefined) c.same(fk2, fileKey, path + " file identity (rewritten)")
      }
    }
    c.same(
      s.vectorsAfter2.keySet -- s.vectorsAfter1.keySet,
      Set.empty[String],
      "vector files created by a metadata-only update"
    )
    c(s.valuesAfter1.isDefined, "R1 values missing after step 1")
    c.same(s.valuesAfter2, s.valuesAfter1, "R1 stored vector values")
    c.done("")
  }

  test("PB1 step 2 (record 001 s3.1): a query hit for R1 carries the new sourcePointer, R2 kept") {
    val s = sequence
    val c = new Checks
    c.same(s.pointerR1After2, Some(PointerNew), "R1 effective sourcePointer after step 2")
    c.same(s.pointerR2After2, Some(PointerR2), "R2 effective sourcePointer after step 2")
    c.same(s.pointerR1After4, Some(PointerNew), "R1 effective sourcePointer after step 4")
    c.done("")
  }

  test("PB1 step 2 (work order P8-T5 item 2): run 2 logs a metadata-updated event") {
    val s = sequence
    val types = eventTypes(s.dir, run2)
    assert(types.contains("metadata-updated"), types.mkString(", "))
  }

  test(
    "PB1 step 3 (record 001 s4): run 2 again makes 0 calls, exit 0, state outside the per-run " +
      "files byte-identical to after step 2"
  ) {
    val s = sequence
    val rep = s.s3.report
    val c = new Checks
    c.same(s.s3.provider.calls, 0, "provider calls")
    countIs(c, rep, "vectorsWritten", 0, X)
    c.same(rep.exitCode, 0, "exit code")
    c.same(diff(s.outside2, s.outside3), Vector.empty[String], "diff after step 2 vs step 3")
    c.done(rep.render)
  }

  test(
    "PB1 step 4 (record 001 s4): run 3 with the same input is UNCHANGED, alreadyCurrent 2, " +
      "metadataUpdated 0, byte-identical"
  ) {
    val s = sequence
    val rep = s.s4.report
    val c = new Checks
    c.same(s.s4.provider.calls, 0, "provider calls")
    countIs(c, rep, "alreadyCurrent", 2, X)
    countIs(c, rep, "metadataUpdated", 0, X)
    countIs(c, rep, "vectorsWritten", 0, X)
    c.same(rep.index(X).outcome, CommitOutcome.Unchanged, "outcome")
    c.same(rep.exitCode, 0, "exit code")
    c.same(diff(s.outside2, s.outside4), Vector.empty[String], "diff after step 2 vs step 4")
    c.done(rep.render)
  }

  // ---- record 001 s3.1: each listed non-key field, and a revert ----------------------------

  private def provenanceAlt(u: EmbeddingWorkUnit): Provenance = {
    val source = SourceRef
      .create(SourceType.ScholarchainDerived, "p8t5-synthetic-alt", u.logicalDocumentId)
      .fold(e => throw new IllegalStateException(e.toString), identity)
    Provenance
      .create(
        "p8t5-adversarial-alt",
        Vector(source),
        None,
        Producer,
        Some(Render),
        None,
        None,
        Some(u.contentRevision)
      )
      .fold(e => throw new IllegalStateException(e.toString), identity)
  }

  private val window: TimeWindow =
    TimeWindow.create(2001, 2004).fold(e => throw new IllegalStateException(e.toString), identity)

  private val otherResearcher: ResearcherId = researcher(0xc0ffee)

  /** One field change, and how the effective metadata must show it (None: not in metadata). */
  private final case class FieldChange(
      field: String,
      change: EmbeddingWorkUnit => EmbeddingWorkUnit,
      shown: Option[VectorMetadata => Boolean]
  )

  private def strList(m: VectorMetadata, k: String, v: String): Boolean =
    m.values.get(k) == Some(MetadataValue.StrList(Vector(v)))

  private val fieldChanges: Vector[FieldChange] = Vector(
    FieldChange(
      "researcherIds",
      (u: EmbeddingWorkUnit) => u.copy(researcherIds = Vector(otherResearcher)),
      Some((m: VectorMetadata) => strList(m, "researcherIds", otherResearcher.value))
    ),
    FieldChange(
      "communityIds",
      (u: EmbeddingWorkUnit) => u.copy(communityIds = Vector("adv-p8l2-community-1")),
      Some((m: VectorMetadata) => strList(m, "communityIds", "adv-p8l2-community-1"))
    ),
    FieldChange(
      "timeWindow",
      (u: EmbeddingWorkUnit) => u.copy(timeWindow = Some(window)),
      Some((m: VectorMetadata) =>
        m.values.get("startYear") == Some(MetadataValue.Num(2001L)) &&
          m.values.get("endYear") == Some(MetadataValue.Num(2004L))
      )
    ),
    FieldChange(
      "provenance",
      (u: EmbeddingWorkUnit) => u.copy(provenance = provenanceAlt(u)),
      None
    )
  )

  fieldChanges.zipWithIndex.foreach { case (FieldChange(field, change, shown), i) =>
    test(
      s"PB1 (record 001 s3.1): a change to non-key field $field alone is a metadata-only update"
    ) {
      val dir = tempDir("pb1-field-" + field)
      val ra = runId(0xc200 + 2 * i)
      val rb = runId(0xc201 + 2 * i)
      val base = r1()
      val changed = change(base)
      assert(key(changed) == key(base), "the fixture must keep the vector key")
      ok(ingestion(dir).run(ra, Vector(base, r2), all(honest(fpA))))
      val p = honest(fpA)
      val rep = ok(ingestion(dir).run(rb, Vector(changed, r2), all(p)))
      val c = new Checks
      c.same(p.calls, 0, "provider calls")
      countIs(c, rep, "metadataUpdated", 1, X)
      countIs(c, rep, "alreadyCurrent", 1, X)
      countIs(c, rep, "vectorsWritten", 0, X)
      c.same(rep.index(X).outcome, CommitOutcome.LiveSetUpdated, "outcome")
      c.same(rep.exitCode, 0, "exit code")
      shown.foreach { check =>
        val m = metaOf(dir, changed)
        c(m.exists(check), field + " not in the effective metadata: " + m.map(_.toJson))
      }
      c.done(rep.render)
    }
  }

  test("PB1 (record 001 s3.1): reverting the sourcePointer is another update and is served") {
    val dir = tempDir("pb1-revert")
    val ra = runId(0xc301)
    val rb = runId(0xc302)
    val rc = runId(0xc303)
    ok(ingestion(dir).run(ra, Vector(r1(PointerOld), r2), all(honest(fpA))))
    ok(ingestion(dir).run(rb, Vector(r1(PointerNew), r2), all(honest(fpA))))
    val p = honest(fpA)
    val rep = ok(ingestion(dir).run(rc, Vector(r1(PointerOld), r2), all(p)))
    val c = new Checks
    c.same(p.calls, 0, "provider calls")
    countIs(c, rep, "metadataUpdated", 1, X)
    c.same(rep.exitCode, 0, "exit code")
    c.same(pointerOf(dir, r1(PointerOld)), Some(PointerOld), "R1 effective sourcePointer")
    c.done(rep.render)
  }

  test("PB1 (record 001 s3.1): a text change is still embedded, not a metadata-only update") {
    val dir = tempDir("pb1-text-change")
    val ra = runId(0xc401)
    val rb = runId(0xc402)
    ok(ingestion(dir).run(ra, Vector(r1(), r2), all(honest(fpA))))
    val changed =
      unit(X, "adv-p8l2-r1", Text1 + " Revised.", Producer, sourcePointer = Some(PointerNew))
    val p = honest(fpA)
    val rep = ok(ingestion(dir).run(rb, Vector(changed, r2), all(p)))
    val c = new Checks
    c.same(p.sent, Vector(changed.text), "texts sent")
    countIs(c, rep, "metadataUpdated", 0, X)
    countIs(c, rep, "vectorsWritten", 1, X)
    countIs(c, rep, "revisionsRetired", 1, X)
    c.same(rep.exitCode, 0, "exit code")
    c.done(rep.render)
  }
}
