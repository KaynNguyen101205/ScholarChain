package scholarchain.adversarial.hadoop

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import SourceAdversarialSupport._

// The demonstration input, the real OpenAlex API sample, run through LocalSourceRunner in a fresh
// directory and compared with an expected file written by
// tests/adversarial/hadoop/tools/expected_openalex_demo.py (python3 -I -B, standard library only),
// a second implementation of 08 and 11 that runs no Hadoop. Owner of any failure: hadoop-engineer,
// unless the expected file's listed interpretation is shown wrong.
//
// 4C-TE-2: both OpenAlex labels are demonstrated on the same sample.
//   - SourceDemoAdversarialSpec: the default run, no --openalex-policy, which must be
//     openalex-slice-v2, against openalex-demo-v2.expected.json (v1 plus the venue, derived by the
//     oracle from JOBS.md and the core contract only).
//   - SourceDemoV1AdversarialSpec: --openalex-policy openalex-slice-v1 against
//     openalex-demo.expected.json, byte-identical to the 4C file: no venue anywhere.
abstract class SourceDemoChecks(
    expectedName: String,
    label: String,
    policyArgument: Option[String]
) extends AnyFunSuite {

  private lazy val expected: ujson.Value = {
    val path = repositoryRoot.resolve(
      "tests/adversarial/hadoop/src/test/resources/expected/" + expectedName
    )
    ujson.read(Files.readAllBytes(path))
  }

  private val v2 = label == OpenAlexV2

  private lazy val sample = repositoryRoot.resolve(expected("input")("path").str)

  private final case class Demo(
      run: SupervisedRun,
      stdout: String,
      runId: RunId,
      runDir: java.nio.file.Path
  )

  private lazy val demo: Demo = {
    val root = freshWorkDir("j02-demo")
    val runId = freshRunId()
    val args = Array(
      "--input",
      sample.toString,
      "--source",
      "OPENALEX",
      "--evidence-class",
      "REAL_API_SAMPLE",
      "--snapshot",
      expected("snapshot").str,
      "--base-commit",
      BaseCommit,
      "--tree-statement",
      TreeStatement,
      "--run-root",
      root.resolve("runs").toString,
      "--log-dir",
      root.resolve("logs").toString,
      "--run-id",
      runId.value
    ) ++ policyArgument.toVector.flatMap(p => Vector("--openalex-policy", p))
    val arguments = SourceRunnerArguments.parse(args) match {
      case Right(a) => a
      case Left(m)  => throw new AssertionError(m)
    }
    val run = LocalSourceRunner.supervise(arguments)
    val stdout = fileText(root.resolve("logs").resolve("child.stdout.txt"))
    val runDir =
      LocalRunSupervisor.runDirOf(root.resolve("runs"), expected("snapshot").str, runId.value)
    Demo(run, stdout, runId, runDir)
  }

  private def gate: Either[PublicationRefused, PublishedOutput] =
    PublicationGate.openSource(
      localFs,
      hadoopPath(demo.runDir),
      demo.runId,
      expected("snapshot").str,
      SourceType.OpenAlex
    )

  private def out(output: NamedOutput): Vector[String] =
    gate match {
      case Left(r)  => fail(s"the demo run is not published: $r\n${demo.stdout}")
      case Right(o) => o.paths(output).flatMap(p => linesOf(localOf(p)))
    }

  private lazy val counters: Map[(String, String), Long] =
    demo.stdout.linesIterator
      .filter(_.startsWith("counter " + Job + " "))
      .map { l =>
        val Array(_, _, group, rest) = l.split(" ", 4)
        val Array(name, value) = rest.split("=", 2)
        (group, name) -> value.toLong
      }
      .toMap

  test("the sample is the tracked input the expected file was computed from") {
    val bytes = Files.readAllBytes(sample)
    assertResult(expected("input")("bytes").num.toLong)(bytes.length.toLong)
    assertResult(expected("input")("sha256").str)(
      "sha256:" + DblpAdversarialSupport.sha256Hex(bytes)
    )
  }

  test("LocalSourceRunner ends with a clean exit 0 and a published source run") {
    assertResult(Termination.CleanExit, demo.stdout)(demo.run.termination)
    assertResult(Some(0), demo.stdout)(demo.run.exitCode)
    assert(demo.stdout.contains("outcome=SUCCEEDED"), demo.stdout)
    assert(demo.stdout.contains("source.published=true"), demo.stdout)
    assert(demo.stdout.contains("source.run.completion=COMMITTED"), demo.stdout)
    assert(gate.isRight, gate)
  }

  test("every expected counter has its exact value; any other counter of the two groups is 0") {
    val groups = expected("counters").obj
    val mismatches = for {
      (group, names) <- groups.toVector
      (name, value) <- names.obj.toVector
      got = counters.getOrElse((group, name), 0L)
      if got != value.num.toLong
    } yield s"$group.$name expected ${value.num.toLong} got $got"
    assertResult(Vector.empty, demo.stdout)(mismatches)
    val listed = groups.toVector.flatMap { case (g, ns) => ns.obj.keys.map(g -> _) }.toSet
    val extra = counters.filter { case (k, v) => groups.contains(k._1) && !listed(k) && v != 0L }
    assertResult(Map.empty)(extra)
    measure("j02-demo counters " + counters.toVector.sortBy(_._1).mkString(" "))
  }

  test("every output has the expected line count") {
    val counts = expected("lineCounts").obj
    val outputs = SourceOutputs.All ++ (if (v2) Vector(SourceOutputs.Venues) else Vector.empty)
    val got = outputs.map(o => o.directory -> out(o).size.toLong).toMap
    counts.foreach { case (name, n) => assertResult(n.num.toLong, name)(got(name)) }
    assertResult(counts.keySet.toSet)(got.keySet)
  }

  test("the field-tally totals are exactly the expected nonzero set") {
    val want = expected("fieldTallies").obj.map { case (k, v) => k -> v.num.toLong }.toMap
    assertResult(want)(tallies(out(SourceOutputs.FieldTallies)))
  }

  test("every identifier is preserved: the published assertions are exactly the expected ones") {
    def key(a: SourceIdentifierAssertion) =
      (
        a.assertionId.value,
        a.subjectKind.wire,
        a.subjectId,
        a.namespace.wire,
        a.sourcePath,
        a.rawValue,
        a.normalizedValue
      )
    val got = out(SourceOutputs.Assertions).map(l => SourceIdentifierAssertion.read(l)).map {
      case Right(a) => key(a)
      case Left(e)  => fail("an assertion does not read: " + e)
    }
    val want = expected("assertions").arr.map { a =>
      (
        a("assertionId").str,
        a("subjectKind").str,
        a("subjectId").str,
        a("namespace").str,
        a("sourcePath").str,
        a("rawValue").str,
        a("normalizedValue").strOpt
      )
    }.toVector
    assertResult(want.size)(got.size)
    assertResult(Set.empty, "missing")(want.toSet -- got.toSet)
    assertResult(Set.empty, "unexpected")(got.toSet -- want.toSet)
  }

  test("the published associations are exactly the expected ones, score text exact") {
    val got = out(SourceOutputs.Associations)
      .map(l => SourceAssociation.read(l))
      .map {
        case Right(s) =>
          (
            s.associationId.value,
            s.kind.wire,
            s.fromId,
            s.toId,
            s.sourcePath,
            s.sourceIndex,
            s.score
          )
        case Left(e) => fail("an association does not read: " + e)
      }
      .toSet
    val want = expected("associations").arr.map { s =>
      (
        s("associationId").str,
        s("kind").str,
        s("fromId").str,
        s("toId").str,
        s("sourcePath").str,
        if (s("sourceIndex").isNull) None else Some(s("sourceIndex").num.toInt),
        s("score").strOpt
      )
    }.toSet
    assertResult(Set.empty, "missing")(want -- got)
    assertResult(Set.empty, "unexpected")(got -- want)
  }

  test("works and mentions carry the expected IDs, DOIs, names and empty source author IDs") {
    val works = out(SourceOutputs.Works).map(l => WorkRecord.read(l).toOption.get)
    val want = expected("works").arr.map(w => w("workId").str -> w).toMap
    assertResult(want.keySet)(works.map(_.workId.value).toSet)
    works.foreach { w =>
      val e = want(w.workId.value)
      assertResult(e("sourceRecordId").str)(w.sourceRecordId)
      assertResult(e("title").str)(w.title)
      assertResult(e("doi").strOpt)(w.doi)
      assertResult(e("recordType").strOpt)(w.recordType)
      assertResult(Some(e("year").num.toInt))(w.year)
      // 4C-TE-2: v1 expectations have no venueId (None); v2 name the venue's ID.
      assertResult(e.obj.get("venueId").flatMap(_.strOpt))(w.venueId.map(_.value))
      assertResult(None)(w.arxivId)
      assertResult(Vector.empty)(w.sourceUrls)
      assertResult(e("authors").num.toInt)(w.authors.size)
      assertResult(
        Vector(
          SourceRef
            .create(SourceType.OpenAlex, expected("snapshot").str, w.sourceRecordId)
            .toOption
            .get
        )
      )(
        w.provenance.sources
      )
    }
    val mentions = out(SourceOutputs.Mentions).map(l => AuthorMention.read(l).toOption.get)
    val wantM = expected("mentions").arr.map(m => m("mentionId").str -> m).toMap
    assertResult(wantM.keySet)(mentions.map(_.mentionId.value).toSet)
    mentions.foreach { m =>
      val e = wantM(m.mentionId.value)
      assertResult(e("position").num.toInt)(m.position)
      assertResult(e("rawName").str)(m.rawName)
      assertResult(e("affiliationsRaw").arr.map(_.str).toVector)(m.affiliationsRaw)
      assertResult(Vector.empty)(m.sourceAuthorIds)
      assertResult(None)(m.homonymSuffix)
    }
  }

  test("institution and topic records are the expected distinct provider IDs, with pointers") {
    val inst = out(SourceOutputs.Institutions).map(l => Institution.read(l).toOption.get)
    assertResult(expected("institutions").arr.map(_.str).toSet)(
      inst.map(_.institutionId.value).toSet
    )
    inst.foreach { i =>
      assertResult(Vector.empty)(i.provenance.sources)
      assertResult(Some("associations-by-toId:" + i.institutionId.value))(
        i.provenance.sourcesPointer
      )
      assertResult(Vector.empty)(i.externalIds)
    }
    val tops = out(SourceOutputs.Topics).map(l => Topic.read(l).toOption.get)
    assertResult(expected("topics").arr.map(_.str).toSet)(tops.map(_.topicId.value).toSet)
    tops.foreach(t =>
      assertResult(Some("associations-by-toId:" + t.topicId.value))(t.provenance.sourcesPointer)
    )
  }

  test("the committed source-run-completion names the run and counts the sample") {
    val c = jsonObject(fileText(demo.runDir.resolve("source-run-completion.json")))
    assertResult(Some(demo.runId.value))(str(c, "runId"))
    assertResult(Some("OPENALEX"))(str(c, "source"))
    assertResult(Some(Job))(str(c, "job"))
    assertResult(Some(5L))(num(c, "inputRecords"))
    assertResult(Some(5L))(num(c, "acceptedRecords"))
    assertResult(Some(0L))(num(c, "rejectedRecords"))
  }

  test("the run, its manifest and every published record carry the run's one label") {
    val manifest = ujson.read(fileText(demo.runDir.resolve(DblpPipeline.RunManifestFile)))
    assertResult(label)(manifest("policyVersion").str)
    val provenances =
      out(SourceOutputs.Works).map(l => WorkRecord.read(l).toOption.get.provenance) ++
        out(SourceOutputs.Mentions).map(l => AuthorMention.read(l).toOption.get.provenance) ++
        out(SourceOutputs.Assertions).map(l =>
          SourceIdentifierAssertion.read(l).toOption.get.provenance
        ) ++
        out(SourceOutputs.Associations).map(l =>
          SourceAssociation.read(l).toOption.get.provenance
        ) ++
        out(SourceOutputs.Venues).map(l => Venue.read(l).toOption.get.provenance)
    assert(provenances.nonEmpty)
    assertResult(Set(Some(label)))(provenances.map(_.policyVersion).toSet)
  }

  test("venues: exactly the expected records under v2, and none under v1") {
    val got = out(SourceOutputs.Venues).map(l =>
      Venue.read(l) match {
        case Right(v) => v
        case Left(e)  => fail("a venue does not read: " + e)
      }
    )
    if (!v2) {
      assertResult(Vector.empty)(got)
      assert(expected.obj.get("venues").isEmpty)
    } else {
      val want = expected("venues").arr.map { v =>
        (
          v("venueId").str,
          v("name").str,
          v("normalizedName").str,
          v("venueType").strOpt,
          v("externalIds").arr.map(x => x("namespace").str -> x("value").str).toVector
        )
      }.toSet
      val have = got.map(v =>
        (
          v.venueId.value,
          v.name,
          v.normalizedName,
          v.venueType,
          v.externalIds.map(x => x.namespace -> x.value)
        )
      )
      assertResult(have.size, "no repeated venue line")(have.toSet.size)
      assertResult(Set.empty, "missing")(want -- have.toSet)
      assertResult(Set.empty, "unexpected")(have.toSet -- want)
      got.foreach { v =>
        assertResult(Vector.empty)(v.provenance.sources)
        assertResult(Some("works-by-venueId:" + v.venueId.value))(v.provenance.sourcesPointer)
        assertResult("SourceNormalizeJob")(v.provenance.producer)
      }
      // Every work's venueId resolves to a published venue.
      val ids = got.map(_.venueId.value).toSet
      val works = out(SourceOutputs.Works).map(l => WorkRecord.read(l).toOption.get)
      assertResult(Vector.empty)(works.flatMap(_.venueId).map(_.value).filterNot(ids))
    }
  }

  test("the v2 driver invariant holds on the reported counters, and v1 reports no venue counter") {
    def c(group: String, name: String) = counters.getOrElse((group, name), 0L)
    val venueCounters =
      Vector("VENUE_POPULATED", "VENUE_ABSENT", "PUBLISHED_VENUES", "VENUE_VARIANT")
    if (v2) {
      assertResult(c("ScholarChainIngest", "ACCEPTED"))(
        c("ScholarChainOpenAlex", "VENUE_POPULATED") + c("ScholarChainOpenAlex", "VENUE_ABSENT")
      )
      assert(c("ScholarChainOpenAlex", "VENUE_POPULATED") > 0)
    } else
      assertResult(Vector.empty)(
        venueCounters.filter(n => counters.contains(("ScholarChainOpenAlex", n)))
      )
  }
}

class SourceDemoAdversarialSpec
    extends SourceDemoChecks("openalex-demo-v2.expected.json", OpenAlexV2, None) {

  test("the v2 expectation names its label, and the default run is that label") {
    // A run with no --openalex-policy is the production default; the expectation file says v2.
    // The manifest check in the shared tests ties the run to OpenAlexV2.
    val path = repositoryRoot.resolve(
      "tests/adversarial/hadoop/src/test/resources/expected/openalex-demo-v2.expected.json"
    )
    assertResult(OpenAlexV2)(ujson.read(Files.readAllBytes(path))("policyVersion").str)
  }

  test("the synthetic OpenAlex fixture is rejected line by line as INVALID_ANCHOR at id") {
    val bytes = Files.readAllBytes(
      repositoryRoot.resolve("datasets/samples/fixtures/openalex-works.synthetic.jsonl")
    )
    val run = runBytes("j02-fixture", bytes)
    assertResult(RunOutcome.Succeeded, run.describe)(run.outcome)
    val rejects =
      published(run, SourceOutputs.Rejects).map(l => SourceRejectRecord.read(l).toOption.get)
    assertResult(4)(rejects.size)
    rejects.foreach { r =>
      assertResult("INVALID_ANCHOR")(r.reason.wire)
      assertResult(Some("id"))(r.fieldPath)
      assert(r.key.exists(_.startsWith("fixture-openalex:W")), r.key)
    }
    assertResult(Vector.empty)(published(run, SourceOutputs.Works))
    assertResult(Vector.empty)(published(run, SourceOutputs.Assertions))
    assertResult(4L)(run.counter(SourceCounters.reject(SourceRejectReason.InvalidAnchor)))
  }
}

class SourceDemoV1AdversarialSpec
    extends SourceDemoChecks("openalex-demo.expected.json", OpenAlexV1, Some(OpenAlexV1))
