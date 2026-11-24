package scholarchain.adversarial.embedding

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.RunId
import scholarchain.storage.embedding._

import Emb._
import P8l2._

// Work order P8-T5 (local order P8-L2). Frozen expectations: record 001 section 3.3 (switch
// pre-check: coverage before embedding) and section 4, table "Switch", steps 1-5. Written from
// that record and the public API before the implementation (order P8-S9, owner storage-engineer).
//
// Fixture (synthetic): index researcher-profile-v1 (X), fingerprints fpA and fpB with the same
// dimension and different model IDs, units R1, R2, R3 with provenance from one producer run.
class SwitchPrecheckSpec extends AnyFunSuite with TempDirs {

  private val X = LogicalIndex.ResearcherProfile
  private val P = LogicalIndex.PaperAbstract
  private val fpA = fp(modelId = "adv-p8l2-sw-model-a")
  private val fpB = fp(modelId = "adv-p8l2-sw-model-b")
  private val Producer = runId(0xe000)

  private def textOf(n: Int): String =
    s"Synthetic P8-L2 switch researcher R$n. Invented text for work order P8-T5."
  private def r(n: Int): EmbeddingWorkUnit = unit(X, s"adv-p8l2-sw-r$n", textOf(n), Producer)
  private val R1 = r(1)
  private val R2 = r(2)
  private val R3 = r(3)

  private val genA = gid(X, fpA)
  private val genB = gid(X, fpB)

  private val run1 = runId(0xe101)
  private val run2 = runId(0xe102)
  private val run3 = runId(0xe103)

  private def selectedOf(dir: Path): Option[GenerationId] =
    new LocalGenerationStore(dir).selected(X).map(_.generationId)

  private def selectedJson(dir: Path): Map[String, String] =
    snapshot(dir, under = "indexes/" + X.name).filter(_._1.endsWith("/selected.json"))

  /** Every file of a generation, plus the index selection pointer. */
  private def genFiles(dir: Path, id: GenerationId): Map[String, String] =
    snapshot(dir, under = rel(dir, generationDir(dir, id))) ++ selectedJson(dir)

  /** live.json and vector files of a generation (generation.json may record a validation). */
  private def liveAndVectors(dir: Path, id: GenerationId): Map[String, String] =
    snapshot(dir, under = rel(dir, generationDir(dir, id)))
      .filterNot(_._1.endsWith("/generation.json"))

  private def problemsText(rep: IngestionReport, i: LogicalIndex): String =
    rep.index(i).outcome.problems.mkString("\n")

  private final case class Step(report: IngestionReport, provider: ScriptedProvider)

  private final case class Sequence(
      dir: Path,
      s1: Step,
      s2: Step,
      s3: Step,
      s4: Step,
      genAAfter1: Map[String, String],
      genAAfter2: Map[String, String],
      genAAfter3: Map[String, String],
      genBDirAfter2: Boolean,
      genBDirAfter3: Boolean,
      selectedAfter2: Option[GenerationId],
      selectedAfter3: Option[GenerationId],
      queueAfter2: Vector[QueueItem],
      r3DocumentAfter2: Boolean,
      queryA: Either[QueryError, Vector[QueryHit]],
      queryB: Either[QueryError, Vector[QueryHit]]
  )

  private def step(
      dir: Path,
      run: RunId,
      f: EmbeddingFingerprint,
      us: Vector[EmbeddingWorkUnit]
  ) = {
    val p = honest(f)
    Step(ok(ingestion(dir).run(run, us, all(p))), p)
  }

  private lazy val sequence: Sequence = {
    val dir = tempDir("switch")
    val s1 = step(dir, run1, fpA, Vector(R1, R2))
    val genAAfter1 = genFiles(dir, genA)
    val s2 = step(dir, run2, fpB, Vector(R1, R3))
    val genAAfter2 = genFiles(dir, genA)
    val genBDirAfter2 = Files.exists(generationDir(dir, genB))
    val selectedAfter2 = selectedOf(dir)
    val queueAfter2 = queueItems(dir, run2, X)
    val r3DocumentAfter2 = Files.exists(documentFile(dir, R3.contentRevision))
    val s3 = step(dir, run2, fpB, Vector(R1, R3))
    val genAAfter3 = genFiles(dir, genA)
    val genBDirAfter3 = Files.exists(generationDir(dir, genB))
    val selectedAfter3 = selectedOf(dir)
    val s4 = step(dir, run3, fpB, Vector(R1, R2, R3))
    val queryA = LocalVectorQuery.query(dir, X, vec(fpA.modelId, fpA.dimension, R1.text), fpA, 5)
    val queryB = LocalVectorQuery.query(dir, X, vec(fpB.modelId, fpB.dimension, R1.text), fpB, 5)
    Sequence(
      dir,
      s1,
      s2,
      s3,
      s4,
      genAAfter1,
      genAAfter2,
      genAAfter3,
      genBDirAfter2,
      genBDirAfter3,
      selectedAfter2,
      selectedAfter3,
      queueAfter2,
      r3DocumentAfter2,
      queryA,
      queryB
    )
  }

  test("switch step 1 (record 001 s4): run 1 under fpA selects fpA") {
    val s = sequence
    val c = new Checks
    c.same(s.s1.report.index(X).outcome, CommitOutcome.Selected, "outcome")
    c.same(s.s1.report.exitCode, 0, "exit code")
    c.done(s.s1.report.render)
  }

  test(
    "switch step 2 (record 001 s4): a switch to fpB without R2 is BLOCKED before embedding: " +
      "0 calls, no fpB generation, selection fpA byte-identical, exit 2"
  ) {
    val s = sequence
    val rep = s.s2.report
    val c = new Checks
    c.same(s.s2.provider.calls, 0, "provider calls")
    countIs(c, rep, "embeddingCalls", 0, X)
    countIs(c, rep, "vectorsWritten", 0, X)
    countIs(c, rep, "generationsCreated", 0, X)
    c(!s.genBDirAfter2, "an fpB generation directory exists: " + generationDir(s.dir, genB))
    c.same(rep.index(X).outcome.wire, "BLOCKED", "outcome")
    c.same(
      blockedCode(rep.index(X).outcome),
      Some("incomplete-relative-to-selected"),
      "outcome code"
    )
    c(problemsText(rep, X).contains(R2.logicalDocumentId), "the problems do not name R2")
    c.same(s.selectedAfter2, Some(genA), "selection")
    c.same(diff(s.genAAfter1, s.genAAfter2), Vector.empty[String], "fpA files")
    c.same(rep.exitCode, 2, "exit code")
    c.done(rep.render)
  }

  test(
    "switch step 2 (record 001 s3.3): the blocked switch writes no queue item and no document " +
      "for X"
  ) {
    val s = sequence
    val c = new Checks
    c.same(s.queueAfter2.map(_.logicalDocumentId), Vector.empty[String], "queue items of run 2")
    c(!s.r3DocumentAfter2, "R3's document was written before the pre-check")
    c.done("")
  }

  test("switch step 2 (work order P8-T5 item 2): run 2 logs switch-blocked-before-embedding") {
    val s = sequence
    val types = eventTypes(s.dir, run2)
    assert(types.contains("switch-blocked-before-embedding"), types.mkString(", "))
  }

  test("switch step 3 (record 001 s4): run 2 again makes 0 calls with the same outcome") {
    val s = sequence
    val rep = s.s3.report
    val c = new Checks
    c.same(s.s3.provider.calls, 0, "provider calls")
    countIs(c, rep, "embeddingCalls", 0, X)
    c.same(rep.index(X).outcome.wire, "BLOCKED", "outcome")
    c.same(
      blockedCode(rep.index(X).outcome),
      Some("incomplete-relative-to-selected"),
      "outcome code"
    )
    c.same(s.selectedAfter3, Some(genA), "selection")
    c(!s.genBDirAfter3, "an fpB generation directory exists after step 3")
    c.same(diff(s.genAAfter1, s.genAAfter3), Vector.empty[String], "fpA files")
    c.same(rep.exitCode, 2, "exit code")
    c.done(rep.render)
  }

  test(
    "switch step 4 (record 001 s4): run 3 with R1, R2, R3 under fpB is permitted: 1 call of 3, " +
      "3 written, 1 generation created, SELECTED fpB, exit 0"
  ) {
    val s = sequence
    val rep = s.s4.report
    val c = new Checks
    c.same(s.s4.provider.calls, 1, "provider calls")
    c.same(s.s4.provider.batchSizes, Vector(3), "batch sizes")
    countIs(c, rep, "embeddingCalls", 3, X)
    countIs(c, rep, "vectorsWritten", 3, X)
    countIs(c, rep, "generationsCreated", 1, X)
    c.same(rep.index(X).outcome, CommitOutcome.Selected, "outcome")
    c.same(selectedOf(s.dir), Some(genB), "selection")
    c.same(rep.exitCode, 0, "exit code")
    c.done(rep.render)
  }

  test(
    "switch step 5 (record 001 s4): after step 4 an fpA query is refused, an fpB query answered"
  ) {
    val s = sequence
    val c = new Checks
    c.same(s.queryA.left.toOption.map(_.code), Some("fingerprint-mismatch"), "fpA query")
    c(s.queryB.exists(_.nonEmpty), "fpB query not answered: " + s.queryB)
    c.done("")
  }

  // ---- record 001 s3.3: per index, existing target, no over-blocking ----------------------

  test(
    "switch (record 001 s3.3): the pre-check blocks only that index; another index in the run " +
      "is embedded and selected"
  ) {
    val dir = tempDir("switch-other-index")
    ok(ingestion(dir).run(run1, Vector(R1, R2), all(honest(fpA))))
    val p1 = unit(P, "adv-p8l2-sw-p1", "Synthetic P8-L2 switch paper P1 for P8-T5.", Producer)
    val pb = honest(fpB)
    val pa = honest(fpA)
    val rep = ok(ingestion(dir).run(run2, Vector(R1, R3, p1), providers(pa, X -> pb)))
    val c = new Checks
    c.same(pb.calls, 0, "X provider calls")
    c.same(pa.sent, Vector(p1.text), "P provider texts")
    c.same(blockedCode(rep.index(X).outcome), Some("incomplete-relative-to-selected"), "X code")
    c.same(rep.index(P).outcome, CommitOutcome.Selected, "P outcome")
    c.same(
      new LocalGenerationStore(dir).selected(P).map(_.generationId),
      Some(gid(P, fpA)),
      "P selection"
    )
    c.same(selectedOf(dir), Some(genA), "X selection")
    c.same(rep.exitCode, 2, "exit code")
    c.done(rep.render)
  }

  test(
    "switch (record 001 s3.3): an existing fpB generation that lacks a selected chunk is blocked " +
      "before embedding and its live set and vectors are unchanged"
  ) {
    val dir = tempDir("switch-existing-target")
    val ra = runId(0xe201)
    val rb = runId(0xe202)
    val rc = runId(0xe203)
    ok(ingestion(dir).run(ra, Vector(R1), all(honest(fpB))))
    val sb = ok(ingestion(dir).run(rb, Vector(R1, R2), all(honest(fpA))))
    assert(sb.index(X).outcome == CommitOutcome.Selected, sb.render)
    val genBBefore = liveAndVectors(dir, genB)
    val genABefore = genFiles(dir, genA)
    val pb = honest(fpB)
    val rep = ok(ingestion(dir).run(rc, Vector(R1, R3), all(pb)))
    val c = new Checks
    c.same(pb.calls, 0, "provider calls")
    countIs(c, rep, "embeddingCalls", 0, X)
    countIs(c, rep, "vectorsWritten", 0, X)
    c.same(blockedCode(rep.index(X).outcome), Some("incomplete-relative-to-selected"), "code")
    c(problemsText(rep, X).contains(R2.logicalDocumentId), "the problems do not name R2")
    c.same(diff(genBBefore, liveAndVectors(dir, genB)), Vector.empty[String], "fpB live/vectors")
    c.same(diff(genABefore, genFiles(dir, genA)), Vector.empty[String], "fpA files")
    c.same(selectedOf(dir), Some(genA), "selection")
    c(!Files.exists(documentFile(dir, R3.contentRevision)), "R3's document was written")
    c.same(rep.exitCode, 2, "exit code")
    c.done(rep.render)
  }

  test(
    "switch (record 001 s3.3): a switch whose target holds the absent chunk under the selected " +
      "key is not blocked: R3 embedded alone, SELECTED fpB, R2 served"
  ) {
    val dir = tempDir("switch-covered")
    val ra = runId(0xe301)
    val rb = runId(0xe302)
    val rc = runId(0xe303)
    ok(ingestion(dir).run(ra, Vector(R1, R2), all(honest(fpB))))
    ok(ingestion(dir).run(rb, Vector(R1, R2), all(honest(fpA))))
    assert(selectedOf(dir) == Some(genA))
    val pb = honest(fpB)
    val rep = ok(ingestion(dir).run(rc, Vector(R1, R3), all(pb)))
    val c = new Checks
    c.same(pb.sent, Vector(R3.text), "texts sent")
    c.same(rep.index(X).outcome, CommitOutcome.Selected, "outcome")
    c.same(selectedOf(dir), Some(genB), "selection")
    val served = LocalVectorQuery
      .query(dir, X, vec(fpB.modelId, fpB.dimension, R2.text), fpB, 10)
      .map(_.map(_.vectorKey).toSet)
    c.same(served, Right(Set(key(R1), key(R2), key(R3))), "fpB serves")
    c.same(rep.exitCode, 0, "exit code")
    c.done(rep.render)
  }
}
