package scholarchain.adversarial.hadoop

import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import SourceAdversarialSupport._

// The demonstration input, the real OpenAlex API sample, run through LocalSourceRunner in a fresh
// directory and compared with expected/openalex-demo.expected.json. That file is written by
// tests/adversarial/hadoop/tools/expected_openalex_demo.py (python3 -I -B, standard library only),
// a second implementation of 08 and 11 that runs no Hadoop. Owner of any failure: hadoop-engineer,
// unless the expected file's listed interpretation is shown wrong.
class SourceDemoAdversarialSpec extends AnyFunSuite {

  private lazy val expected: ujson.Value = {
    val path = repositoryRoot.resolve(
      "tests/adversarial/hadoop/src/test/resources/expected/openalex-demo.expected.json"
    )
    ujson.read(Files.readAllBytes(path))
  }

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
    )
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
    val got = SourceOutputs.All.map(o => o.directory -> out(o).size.toLong).toMap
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
      assertResult(None)(w.venueId)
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
