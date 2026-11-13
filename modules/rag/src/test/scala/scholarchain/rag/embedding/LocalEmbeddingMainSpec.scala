package scholarchain.rag.embedding

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import RagEmbeddingTestSupport._

/** The entry point, driven in-process through `run` over one temporary state directory. The
  * expected counts are record 002 section 2's, fixed before implementation. The authoritative Runs
  * A-D are executed by the orchestrator through `sbt runMain`; this suite checks the same contract.
  */
class LocalEmbeddingMainSpec extends AnyFunSuite {

  private val runA = "run-0000000000000000000000000000000a"
  private val runB = "run-0000000000000000000000000000000b"
  private val runC = "run-0000000000000000000000000000000c"
  private val runD = "run-0000000000000000000000000000000d"

  private def ingest(dir: Path, run: String, config: String) =
    runMain(
      "ingest",
      "--state-dir",
      dir.toString,
      "--run-id",
      run,
      "--config",
      config,
      "--fixture",
      "p8-l1-fixture-v1"
    )

  private def query(dir: Path, index: String, config: String, unit: Int, k: Int) =
    runMain(
      "query",
      "--state-dir",
      dir.toString,
      "--index",
      index,
      "--config",
      config,
      "--fixture-unit",
      unit.toString,
      "--top-k",
      k.toString
    )

  private val countNames = Vector(
    "inputUnits",
    "uniqueUnits",
    "duplicateInputs",
    "alreadyCurrent",
    "embeddingCalls",
    "vectorsWritten",
    "rejected",
    "generationsCreated",
    "selectedGenerationChanged"
  )

  private def counts(s: ujson.Value): Vector[Int] =
    countNames.map(n => s("report")("overall")(n).num.toInt)

  private def selected(s: ujson.Value): Map[String, String] =
    s("state")("indexes").arr.map(i => i("logicalIndex").str -> i("selectedGeneration").str).toMap

  private def live(s: ujson.Value): Vector[(String, String)] =
    s("state")("indexes").arr.toVector.flatMap(
      _("live").arr.map(e => e("vectorKey").str -> e("contentRevision").str)
    )

  private def revisions(s: ujson.Value): Vector[String] =
    s("units").arr.toVector.map(_("contentRevision").str)

  test("Runs A, B, C and D reproduce record 002's expected counts, exits and invariants") {
    withState { dir =>
      val (exitA, outA) = ingest(dir, runA, "A")
      val a = summary(outA)
      assert(exitA == 0 && outA.trim.endsWith("exitCode=0"))
      assert(counts(a) == Vector(6, 5, 1, 0, 5, 5, 0, 5, 5))
      assert(a("fixture")("sha256").str == FixtureV1.ExpectedSha256)
      assert(a("state")("generationsOnDisk").num == 5)
      assert(a("units").arr.size == 6)
      assert(a("evidenceLabel").str == "fake-contract evidence only, not semantic quality")
      assert(a("providerCalls").arr.map(_("embedCalls").num).sum == 5)

      val (exitB, outB) = ingest(dir, runB, "A")
      val b = summary(outB)
      assert(exitB == 0)
      assert(counts(b) == Vector(6, 5, 1, 5, 0, 0, 0, 0, 0))
      assert(live(b) == live(a))
      assert(selected(b) == selected(a))
      assert(revisions(b) == revisions(a))
      assert(b("providerCalls").arr.map(_("embedCalls").num).sum == 0)

      val (exitC, outC) = ingest(dir, runC, "C")
      val c = summary(outC)
      assert(exitC == 0)
      assert(counts(c) == Vector(6, 5, 1, 1, 4, 4, 0, 4, 4))
      assert(c("state")("generationsOnDisk").num == 9)
      assert(revisions(c) == revisions(a))
      val topic = "topic-institution-summary-v1"
      assert(selected(c)(topic) == selected(a)(topic))
      selected(c).foreach { case (i, g) => if (i != topic) assert(g != selected(a)(i), i) }

      // Query check after Run C: A is refused (fingerprint mismatch), C returns unit 1 top-1.
      val (qa, qaOut) = query(dir, "researcher-profile-v1", "A", 1, 3)
      assert(qa == 3)
      assert(summary(qaOut)("refusal")("code").str == "fingerprint-mismatch")
      val (qc, qcOut) = query(dir, "researcher-profile-v1", "C", 1, 3)
      assert(qc == 0)
      val qcs = summary(qcOut)
      val unit1Key = a("units").arr.head("vectorKey").str
      assert(qcs("hits").arr.head("vectorKey").str == unit1Key)
      assert(qcs("semanticContext")("items").arr.head("vectorKey").str == unit1Key)
      assert(qcs("evidenceLabel").str == "fake-contract evidence only, not semantic quality")

      val (exitD, outD) = ingest(dir, runD, "D")
      val d = summary(outD)
      assert(exitD == 2 && outD.trim.endsWith("exitCode=2"))
      assert(counts(d) == Vector(6, 5, 1, 4, 1, 0, 1, 1, 0))
      val rejection = d("report")("rejections").arr.head
      assert(rejection("code").str == "dimension-mismatch")
      assert(rejection("classification").str == "permanent")
      assert(rejection("attempts").num == 1)
      assert(d("state")("generationsOnDisk").num == 10)
      assert(selected(d) == selected(c))
      assert(revisions(d) == revisions(a))
      val researcherGens =
        d("state")("indexes").arr.find(_("logicalIndex").str == "researcher-profile-v1").get
      val hashC = researcherGens("generations").arr.find(_("modelId").str == "fake-hash-c").get
      assert(!hashC("selectable").bool)

      val (qd, qdOut) = query(dir, "researcher-profile-v1", "D", 1, 3)
      assert(qd == 3)
      assert(summary(qdOut)("refusal")("code").str == "fingerprint-mismatch")
    }
  }

  test("ingest twice with one run ID resumes without new calls; a different input is refused") {
    withState { dir =>
      assert(ingest(dir, runA, "A")._1 == 0)
      val (again, out) = ingest(dir, runA, "A")
      assert(again == 0)
      assert(summary(out)("report")("overall")("embeddingCalls").num == 0)
      val (mismatch, mOut) = ingest(dir, runA, "C")
      assert(mismatch == 3)
      assert(summary(mOut)("refusal")("code").str == "run-input-mismatch")
    }
  }

  test("usage errors and a non-fake provider are refused with exit 3 and write nothing") {
    withState { dir =>
      val state = dir.resolve("state")
      assert(runMain()._1 == 3)
      assert(runMain("bogus")._1 == 3)
      val (missing, missingOut) = runMain("ingest", "--state-dir", state.toString)
      assert(missing == 3 && summary(missingOut)("refusal")("code").str == "usage")
      assert(ingest(state, "run-bad", "A")._1 == 3)
      assert(ingest(state, runA, "B")._1 == 3)
      val (bedrock, bedrockOut) = runMain(
        "ingest",
        "--state-dir",
        state.toString,
        "--run-id",
        runA,
        "--config",
        "A",
        "--fixture",
        "p8-l1-fixture-v1",
        "--provider",
        "bedrock"
      )
      assert(bedrock == 3)
      assert(summary(bedrockOut)("refusal")("code").str == "provider-refused")
      assert(bedrockOut.contains("quota status is UNVERIFIED"))
      assert(
        runMain(
          "ingest",
          "--state-dir",
          state.toString,
          "--run-id",
          runA,
          "--config",
          "A",
          "--fixture",
          "other"
        )._1 == 3
      )
      assert(runMain("ingest", "--state-dir", state.toString, "--state-dir", "x")._1 == 3)
      assert(!Files.exists(state), "a refusal before ingestion writes no state")
    }
  }

  test("a query against an empty state is a typed refusal") {
    withState { dir =>
      val (code, out) = query(dir, "paper-abstract-v1", "A", 3, 1)
      assert(code == 3)
      assert(summary(out)("refusal")("code").str == "no-selected-generation")
      assert(query(dir, "no-such-index", "A", 3, 1)._1 == 3)
      assert(query(dir, "paper-abstract-v1", "A", 7, 1)._1 == 3)
    }
  }

  test("the summary is identical for two fresh state directories, apart from the path") {
    val first = withState(dir => summary(ingest(dir, runA, "A")._2))
    val second = withState(dir => summary(ingest(dir, runA, "A")._2))
    def strip(v: ujson.Value) = { val o = v.obj.clone(); o.remove("stateDir"); ujson.write(o) }
    assert(strip(first) == strip(second))
  }
  // ---- P8-R2 -------------------------------------------------------------------------------------

  test("F5: the ingest summary's provider is derived from the configuration that drove the run") {
    assert(
      ModelConfigurations.all.map(LocalEmbeddingMain.providersOf) == Vector("fake", "fake", "fake")
    )
    withState { dir =>
      val a = summary(ingest(dir, runA, "A")._2)
      val (exitC, outC) = ingest(dir, runC, "C")
      assert(exitC == 0)
      val c = summary(outC)
      Vector(a -> "A", c -> "C").foreach { case (s, name) =>
        assert(!s.obj.contains("providerSelection"), name)
        assert(s("config").str == name)
        assert(s("provider").str == "fake")
      }
      val researcherModel = (s: ujson.Value) =>
        s("fingerprints").arr
          .find(_("logicalIndex").str == "researcher-profile-v1")
          .get("modelId")
          .str
      assert(researcherModel(a) == "fake-hash-a")
      assert(researcherModel(c) == "fake-hash-b")
    }
  }

  test("F6: a query exits 2 when integrity verification drops a hit, 0 when none is dropped") {
    withState { dir =>
      assert(ingest(dir, runA, "A")._1 == 0)
      val (ok, okOut) = query(dir, "researcher-profile-v1", "A", 1, 3)
      assert(ok == 0 && okOut.trim.endsWith("exitCode=0"))
      val okSummary = summary(okOut)
      assert(okSummary("semanticContext")("dropped").arr.isEmpty)
      val pointer = okSummary("hits").arr.head("textPointer").str
      val hex = pointer.substring(pointer.lastIndexOf('/') + 1)
      val file = dir.resolve("documents").resolve("sha256").resolve(hex + ".txt")
      assert(Files.exists(file))
      Files.write(file, "tampered synthetic text".getBytes(StandardCharsets.UTF_8))
      val (dropped, droppedOut) = query(dir, "researcher-profile-v1", "A", 1, 3)
      assert(dropped == 2 && droppedOut.trim.endsWith("exitCode=2"))
      val s = summary(droppedOut)
      assert(s("exitCode").num == 2)
      assert(s("hits").arr.size == okSummary("hits").arr.size, "the hits are still printed")
      val d = s("semanticContext")("dropped").arr
      assert(d.map(_("code").str).toVector == Vector("text-unverified"))
      assert(d.head("vectorKey").str == okSummary("hits").arr.head("vectorKey").str)
      assert(!droppedOut.contains("tampered synthetic text"))
    }
  }
}
