package scholarchain.adversarial.embedding

import java.io.{ByteArrayOutputStream, PrintStream}
import java.nio.charset.StandardCharsets
import java.nio.file.Path

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.rag.embedding.{
  FakeEmbeddingProvider,
  FixtureV1,
  LocalEmbeddingMain,
  ModelConfigurations
}
import scholarchain.storage.embedding.LogicalIndex

// Work order P8-T1 item 11. Fixture runs A-D through the public rag entry point
// (`LocalEmbeddingMain.run`, the code path `main` uses) in a temporary state directory. Every
// expected value below is transcribed from record 002 section 2 (frozen before implementation),
// not from any observed output and not from the owners' tests.
class FixtureRunsSpec extends AnyFunSuite with TempDirs {

  // ---- record 002 section 2, transcribed ----------------------------------------------------

  private val countKeys = Vector(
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

  private val expected: Map[String, Vector[Int]] = Map(
    //       input unique dup current calls written rejected created selectedChanged
    "A" -> Vector(6, 5, 1, 0, 5, 5, 0, 5, 5),
    "B" -> Vector(6, 5, 1, 5, 0, 0, 0, 0, 0),
    "C" -> Vector(6, 5, 1, 1, 4, 4, 0, 4, 4),
    "D" -> Vector(6, 5, 1, 4, 1, 0, 1, 1, 0)
  )
  private val expectedExit = Map("A" -> 0, "B" -> 0, "C" -> 0, "D" -> 2)

  private val TopicIndex = "topic-institution-summary-v1"
  private val ResearcherIndex = "researcher-profile-v1"

  // ---- running the entry point --------------------------------------------------------------

  private final case class Out(code: Int, text: String) {
    lazy val summary: ujson.Value = {
      val lines = text.split("\n").toVector
      val b = lines.indexOf(LocalEmbeddingMain.BeginMarker)
      val e = lines.indexOf(LocalEmbeddingMain.EndMarker)
      assert(b >= 0 && e > b, "no summary in output:\n" + text)
      ujson.read(lines.slice(b + 1, e).mkString("\n"))
    }
    def lastLine: String = text.split("\n").toVector.filter(_.nonEmpty).last
  }

  private def main(args: String*): Out = {
    val buf = new ByteArrayOutputStream()
    val ps = new PrintStream(buf, true, "UTF-8")
    val code = LocalEmbeddingMain.run(args.toVector, ps)
    ps.flush()
    Out(code, new String(buf.toByteArray, StandardCharsets.UTF_8))
  }

  private val runIds = Map(
    "A" -> "run-0000000000000000000000000000b00a",
    "B" -> "run-0000000000000000000000000000b00b",
    "C" -> "run-0000000000000000000000000000b00c",
    "D" -> "run-0000000000000000000000000000b00d"
  )

  // Record 002: Run B is configuration A again; runs A, C and D use their own configuration.
  private val configOfRun = Map("A" -> "A", "B" -> "A", "C" -> "C", "D" -> "D")

  private def ingest(dir: Path, name: String): Out =
    main(
      "ingest",
      "--state-dir",
      dir.toString,
      "--run-id",
      runIds(name),
      "--config",
      configOfRun(name),
      "--fixture",
      "p8-l1-fixture-v1"
    )

  private def query(dir: Path, config: String, unit: Int): Out =
    main(
      "query",
      "--state-dir",
      dir.toString,
      "--index",
      ResearcherIndex,
      "--config",
      config,
      "--fixture-unit",
      unit.toString,
      "--top-k",
      "5"
    )

  private lazy val sequence: Map[String, Out] = {
    val dir = tempDir("fixture-abcd")
    val a = ingest(dir, "A")
    val b = ingest(dir, "B")
    val c = ingest(dir, "C")
    val qa = query(dir, "A", 1)
    val qc = query(dir, "C", 1)
    val d = ingest(dir, "D")
    val qcAfterD = query(dir, "C", 1)
    Map("A" -> a, "B" -> b, "C" -> c, "D" -> d, "qA" -> qa, "qC" -> qc, "qCD" -> qcAfterD)
  }

  private def report(o: Out): ujson.Value =
    o.summary.obj.getOrElse("report", fail("no report in the summary (refused?):\n" + o.text))

  private def counts(o: Out): Vector[Int] =
    countKeys.map(k => report(o)("overall")(k).num.toInt)

  private def indexState(o: Out, index: String): ujson.Value =
    o.summary("state")("indexes").arr.find(_("logicalIndex").str == index).get

  private def unitKeys(o: Out): Vector[(Int, String, String)] =
    o.summary.obj
      .getOrElse("units", fail("no units in the summary (refused?):\n" + o.text))
      .arr
      .toVector
      .map(u => (u("unit").num.toInt, u("contentRevision").str, u("vectorKey").str))

  // ---- fixture identity ---------------------------------------------------------------------

  test("claim: the fixture resource hashes to the documented SHA-256 (independent hash)") {
    val bytes = FixtureV1.resourceBytes().toOption.get
    assert(
      Emb.sha256Hex(bytes) == "9eb9f3816e7e93781b8a42540f1f0786591f4edd2e93e89c6fc9ab5063d8b4e2"
    )
    assert(FixtureV1.ExpectedSha256 == Emb.sha256Hex(bytes))
    val tampered = bytes.clone()
    tampered(tampered.length - 2) = (tampered(tampered.length - 2) ^ 0x01).toByte
    assert(FixtureV1.loadBytes(tampered).isLeft, "the loader must refuse any other bytes")
  }

  test("claim: six units, unit 6 is an exact duplicate of unit 1, one per index otherwise") {
    val fx = FixtureV1.load().toOption.get
    val wus = FixtureV1.workUnits(fx, Emb.runId(1)).toOption.get
    assert(wus.size == 6)
    val byNumber = wus.map(w => w.unitNumber -> w.workUnit).toMap
    assert(byNumber(6).text == byNumber(1).text)
    assert(byNumber(6).contentRevision == byNumber(1).contentRevision)
    assert(Emb.key(byNumber(6)) == Emb.key(byNumber(1)))
    assert((1 to 5).map(byNumber(_).logicalIndex).toSet == LogicalIndex.all.toSet)
    assert(wus.forall(_.workUnit.chunkOrdinal == 0))
    // Text hashes are independent of the run ID.
    val other = FixtureV1.workUnits(fx, Emb.runId(2)).toOption.get
    assert(other.map(_.workUnit.contentRevision) == wus.map(_.workUnit.contentRevision))
    assert(other.map(w => Emb.key(w.workUnit)) == wus.map(w => Emb.key(w.workUnit)))
    wus.foreach(w => assert(w.workUnit.contentRevision == Emb.revisionOf(w.workUnit.text)))
  }

  test("claim: configurations A, C, D have the record 002 models at dimension 8") {
    import ModelConfigurations._
    val ids = Map(
      "fake-hash-a" -> "efp1-17dabe1524521ee3ccf820793bde324d439ba047d74ae7966d4e3f0cba526384",
      "fake-hash-b" -> "efp1-c646434a7880aa71234f7eb636e83a59163974065730e2eb55cf9a5c697ecaa0",
      "fake-hash-c" -> "efp1-dc798d2d1992c4eacde824d094405446369a7b5f1db078004a9afee0ad190be3"
    )
    def model(c: scholarchain.rag.embedding.ModelConfiguration, i: LogicalIndex) =
      c.fingerprint(i).modelId
    LogicalIndex.all.foreach { i =>
      assert(model(A, i) == "fake-hash-a")
      assert(
        A.fingerprint(i).dimension == 8 && C.fingerprint(i).dimension == 8 && D
          .fingerprint(i)
          .dimension == 8
      )
      assert(A.fingerprint(i).provider == "fake")
      assert(A.fingerprint(i).id == ids(model(A, i)))
      assert(C.fingerprint(i).id == ids(model(C, i)))
      assert(D.fingerprint(i).id == ids(model(D, i)))
    }
    assert(model(C, LogicalIndex.TopicInstitutionSummary) == "fake-hash-a")
    LogicalIndex.all
      .filterNot(_ == LogicalIndex.TopicInstitutionSummary)
      .foreach(i => assert(model(C, i) == "fake-hash-b"))
    assert(model(D, LogicalIndex.ResearcherProfile) == "fake-hash-c")
    LogicalIndex.all
      .filterNot(_ == LogicalIndex.ResearcherProfile)
      .foreach(i => assert(model(D, i) == model(C, i)))
    // Run D's fault: 16 values for a declared 8.
    val pd = D.provider(LogicalIndex.ResearcherProfile)
    assert(pd.embed(Vector("Synthetic probe")).toOption.get.head.size == 16)
    assert(pd.fingerprint.dimension == 8)
  }

  // ---- runs A-D -----------------------------------------------------------------------------

  Vector("A", "B", "C", "D").foreach { name =>
    test(s"claim: Run $name counts equal record 002 exactly") {
      val o = sequence(name)
      assert(counts(o) == expected(name), countKeys.zip(counts(o)).toString + "\n" + o.text)
      assert(o.code == expectedExit(name))
      assert(o.summary("exitCode").num.toInt == expectedExit(name))
      assert(o.lastLine == "exitCode=" + expectedExit(name))
    }
  }

  test("claim: Run B keeps Run A's keys, text hashes, selected generations and per-index counts") {
    val a = sequence("A")
    val b = sequence("B")
    assert(unitKeys(a) == unitKeys(b))
    LogicalIndex.all.map(_.name).foreach { i =>
      assert(indexState(a, i)("selectedGeneration") == indexState(b, i)("selectedGeneration"), i)
      assert(indexState(a, i)("live") == indexState(b, i)("live"), i)
    }
    assert(a.summary("state")("generationsOnDisk").num == 5)
    assert(b.summary("state")("generationsOnDisk").num == 5)
  }

  test("claim: text hashes are identical in every run A-D") {
    val revs = Vector("A", "B", "C", "D").map(n => unitKeys(sequence(n)).map(u => (u._1, u._2)))
    assert(revs.distinct.size == 1, revs.toString)
  }

  test("claim: after Run C there are 9 generations; the topic index keeps Run A's generation") {
    val a = sequence("A")
    val c = sequence("C")
    assert(c.summary("state")("generationsOnDisk").num == 9)
    val topicA = indexState(a, TopicIndex)
    val topicC = indexState(c, TopicIndex)
    assert(topicC("selectedGeneration") == topicA("selectedGeneration"))
    assert(topicC("selectedByRunId").str == runIds("A"))
    assert(topicC("live").arr.size == 1)
    assert(topicC("generations").arr.size == 1)
    LogicalIndex.all.map(_.name).filterNot(_ == TopicIndex).foreach { i =>
      val s = indexState(c, i)
      val gens = s("generations").arr.map(_("modelId").str).toSet
      assert(gens == Set("fake-hash-a", "fake-hash-b"), i)
      assert(
        s("selectedGeneration").str
          .endsWith(ModelConfigurations.C.fingerprint(LogicalIndex.fromName(i).get).id),
        i
      )
      assert(s("selectedByRunId").str == runIds("C"))
      assert(
        s("generations").arr.exists(g => g("createdByRunId").str == runIds("A")),
        "the Run A generation is kept on disk for inspection"
      )
    }
  }

  test(
    "claim: after Run D there are 10 generations; the failed fake-hash-c generation is not selectable"
  ) {
    val c = sequence("C")
    val d = sequence("D")
    assert(d.summary("state")("generationsOnDisk").num == 10)
    val rp = indexState(d, ResearcherIndex)
    assert(rp("selectedGeneration") == indexState(c, ResearcherIndex)("selectedGeneration"))
    assert(rp("selectedByRunId").str == runIds("C"))
    val failed = rp("generations").arr.filter(_("modelId").str == "fake-hash-c")
    assert(failed.size == 1)
    assert(!failed.head("selectable").bool)
    assert(failed.head("createdByRunId").str == runIds("D"))
    LogicalIndex.all.map(_.name).foreach { i =>
      assert(indexState(d, i)("selectedGeneration") == indexState(c, i)("selectedGeneration"), i)
      assert(indexState(d, i)("live") == indexState(c, i)("live"), i)
    }
  }

  test("claim: Run D exits 2 with one permanent dimension-mismatch rejection after 1 attempt") {
    val d = sequence("D")
    assert(d.code == 2)
    val rej = report(d)("rejections").arr
    assert(rej.size == 1, rej.toString)
    assert(rej.head("code").str == "dimension-mismatch")
    assert(rej.head("classification").str == "permanent")
    assert(rej.head("attempts").num == 1)
    assert(rej.head("logicalIndex").str == ResearcherIndex)
    val unit1Key = unitKeys(d).find(_._1 == 1).get._3
    assert(rej.head("vectorKey").str == unit1Key)
  }

  test("claim: after Run C a researcher query with A is refused; with C the top-1 is unit 1") {
    val qa = sequence("qA")
    assert(qa.code == 3)
    assert(qa.summary("refusal")("code").str == "fingerprint-mismatch")
    assert(!qa.summary.obj.contains("hits"))
    val qc = sequence("qC")
    assert(qc.code == 0, qc.text)
    val unit1Key = unitKeys(sequence("A")).find(_._1 == 1).get._3
    assert(qc.summary("hits").arr.head("vectorKey").str == unit1Key)
    assert(qc.summary("hits").arr.head("rank").num == 1)
    assert(qc.text.contains("fake-contract evidence only, not semantic quality"))
    // Run D did not change the selection, so the query result is the same after it.
    val qcd = sequence("qCD")
    assert(qcd.code == 0)
    assert(qcd.summary("hits") == qc.summary("hits"))
  }

  // P8-T2 (N4): the vectors are compared with this suite's own implementation of
  // prompts/embedding/fake-embedder-v1.md (`Emb.fakeSha256V1`), not with the provider itself. The
  // query path is not exercised here; the query claims are in the test above.
  test(
    "claim: fake providers fake-hash-a, -b and -c (fault Off) emit fake-sha256-v1 vectors equal " +
      "to an independent implementation, unit norm, identical across instances"
  ) {
    val texts = Vector(
      "Synthetic norm probe",
      "Synthetic café naïve probe with non-ASCII text",
      "Synthetic emoji probe 😀",
      "Synthetic line one\nline two"
    )
    Vector(
      ModelConfigurations.FakeHashA,
      ModelConfigurations.FakeHashB,
      ModelConfigurations.FakeHashC
    ).foreach { spec =>
      val p = new FakeEmbeddingProvider(spec)
      val got = p.embed(texts).fold(e => fail(spec.toString + ": " + e), identity)
      val want =
        texts.map(t => Emb.fakeSha256V1(spec.modelId, spec.modelVersion, spec.dimension, t))
      assert(got == want, spec.toString)
      assert(texts.map(t => p.vectorOf(t)) == want, spec.toString)
      assert(new FakeEmbeddingProvider(spec).embed(texts).toOption.get == want, spec.toString)
      got.foreach { v =>
        assert(v.size == 8)
        assert(math.abs(math.sqrt(v.map(x => x.toDouble * x).sum) - 1.0) < 1e-5)
      }
    }
    // Different models give different vectors for the same text.
    val a = Emb.fakeSha256V1("fake-hash-a", "1", 8, texts.head)
    val b = Emb.fakeSha256V1("fake-hash-b", "1", 8, texts.head)
    assert(a != b)
  }
}
