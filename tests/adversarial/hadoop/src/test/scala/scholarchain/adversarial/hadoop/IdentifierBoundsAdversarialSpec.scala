package scholarchain.adversarial.hadoop

import java.nio.file.{Files, Path}

import scala.concurrent.duration._

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import IdentifierAdversarialSupport._

// Skew, oversize and every J03/J04 bound at its limit and one past it (04 section 4 as amended by
// 08 section 3, 10 N5; JOBS.md J03/J04 "Bounds"). Every input is SYNTHETIC: one DBLP upstream of
//   - 12 works sharing the DOI 10.5555/adv.skew (a group and a KEY_ON_MULTIPLE_RECORDS conflict of
//     12 observations),
//   - 4 works sharing 10.5555/adv.four (exactly at a memberLimit of 4),
//   - 1 work with three DOIs (MULTIPLE_VALUES_ON_SUBJECT, 3 observations: the most of any record).
// 17 works, 17 mentions, 19 observations. Owner of any failure: hadoop-engineer.
class IdentifierBoundsAdversarialSpec extends AnyFunSuite {

  private val records: Seq[String] =
    (1 to 12).map(i =>
      dblpRecord(
        f"conf/adv/S$i%02d",
        Seq(s"Skew Author $i" -> None),
        Seq("ee" -> "https://doi.org/10.5555/adv.skew")
      )
    ) ++ (1 to 4).map(i =>
      dblpRecord(
        s"conf/adv/F$i",
        Seq(s"Four Author $i" -> None),
        Seq("ee" -> "https://doi.org/10.5555/adv.four")
      )
    ) :+ dblpRecord(
      "conf/adv/M3",
      Seq("Three Dois" -> None),
      Seq(
        "ee" -> "https://doi.org/10.5555/adv.m1",
        "ee" -> "https://doi.org/10.5555/adv.m2",
        "ee" -> "https://doi.org/10.5555/adv.m3"
      )
    )

  private lazy val dblp = requireSucceeded(dblpUpstream("j03-bounds-dblp", records))
  private def ups = Vector(up(dblp))
  private val limit4 = testBounds.copy(maxGroupObservations = 4)
  private lazy val base = runIdentifier("j03-bounds-base", ups, limit4)

  private def gateOutput: PublishedOutput =
    PublicationGate
      .openDblpExtract(
        DblpAdversarialSupport.localFs,
        DblpAdversarialSupport.hadoopPath(dblp.runDir),
        dblp.runId,
        dblp.snapshot
      )
      .fold(r => fail(r.toString), identity)

  private def consumedFiles: Vector[Path] =
    (gateOutput.paths(ExtractOutputs.Works) ++ gateOutput.paths(ExtractOutputs.Mentions))
      .map(p => java.nio.file.Paths.get(p.toUri))

  private def worksFiles: Vector[Path] =
    gateOutput.paths(ExtractOutputs.Works).map(p => java.nio.file.Paths.get(p.toUri))

  private def lineBytes(f: Path): Vector[Int] = linesOf(f).map(utf8(_).length)

  /** Sum of the consumed files' sizes (08 section 5 L2: J01 works and mentions). */
  private lazy val inputBytes: Long = consumedFiles.map(Files.size).sum

  /** Lines of the read files (J01 works), which INPUT counts. */
  private lazy val inputRecords: Long = worksFiles.map(f => linesOf(f).size.toLong).sum

  /** The longest line of any consumed file, LF excluded. */
  private lazy val longestLine: Long = consumedFiles.flatMap(lineBytes).max.toLong

  /** The largest observation line, which is the largest group of one observation ID. */
  private lazy val largestObservation: Long =
    physical(base, Index, "observations").map(l => utf8(l).length).max.toLong

  test("baseline: the run succeeds with 19 observations of 17 works") {
    assertResult(RunOutcome.Succeeded, base.describe)(base.outcome)
    assertResult(17L)(base.index("INPUT"))
    assertResult(19L)(base.index("PUBLISHED_OBSERVATIONS"))
    assertResult(17L)(inputRecords)
  }

  test(
    "J03 inputs are exactly the consumed J01 works and mentions, so maxInputBytes is their sum"
  ) {
    val c = JobCompletionCodec
      .parse(fileText(base.outputDir(Index).resolve(PublicationLayout.JobCompletionFile)))
      .get
    val expected = gateOutput.completion.files
      .filter(f => f.path.startsWith("works/") || f.path.startsWith("mentions/"))
      .map(f => InputDigest("DBLP_EXTRACT/" + JobNames.Extract + "/" + f.path, f.bytes, f.sha256))
      .sortBy(_.path)
    assertResult(expected)(c.inputs.sortBy(_.path))
    assertResult(inputBytes)(c.inputs.map(_.bytes).sum)
  }

  test("skew: a group past maxGroupObservations is oversize and complete through its pointer") {
    val gs = groups(base)
    val skew = gs.find(_.normalizedValue == "10.5555/adv.skew").get
    assert(skew.oversize)
    assertResult((12L, 12L, 4))((skew.memberCount, skew.subjectCount, skew.memberLimit))
    assert(skew.members.isEmpty && skew.provenance.sources.isEmpty)
    assertResult(Some("observations-by-group:" + skew.groupId.value))(
      skew.provenance.sourcesPointer
    )
    // The pointer resolves to every J03 observation of the key: 12 of them, digest and ID agree.
    val key = observations(base).filter(o =>
      o.namespace == IdentifierNamespace.Doi && o.normalizedValue == "10.5555/adv.skew"
    )
    assertResult(12)(key.size)
    assertResult(ExactMemberDigest.group(key.map(_.observationId)).toOption.get)(skew.memberDigest)
    assertResult(
      StableIds
        .exactIdentifierGroupId(skew.namespace, skew.normalizedValue, 12L, skew.memberDigest)
        .toOption
        .get
    )(skew.groupId)
    // At the limit: 4 observations under a limit of 4 are listed inline.
    val four = gs.find(_.normalizedValue == "10.5555/adv.four").get
    assert(!four.oversize)
    assertResult(4)(four.members.size)
    assertResult(1L)(base.join("OVERSIZE_EXACT_GROUP"))
  }

  test("skew: a conflict past maxGroupObservations is oversize, keeps its counts, and resolves") {
    val cs = conflicts(base)
    val kr = cs.filter(_.kind == ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot)
    assertResult(2)(kr.size)
    val skew = kr.find(_.normalizedValue.contains("10.5555/adv.skew")).get
    assert(skew.oversize)
    assertResult((12L, 12L, 12L, 1L))(
      (skew.observationCount, skew.subjectCount, skew.recordCount, skew.valueCount)
    )
    assert(skew.observationIds.isEmpty && skew.subjectIds.isEmpty && skew.normalizedValues.isEmpty)
    assertResult(Some("observations-by-conflict:" + skew.conflictId.value))(
      skew.provenance.sourcesPointer
    )
    val scope = observations(base).filter(o =>
      o.namespace == IdentifierNamespace.Doi && o.normalizedValue == "10.5555/adv.skew" &&
        o.source.sourceType == SourceType.Dblp && o.source.snapshot == DblpSnap
    )
    assertResult(ExactMemberDigest.conflict(scope.map(_.observationId)).toOption.get)(
      skew.memberDigest
    )
    val four = kr.find(_.normalizedValue.contains("10.5555/adv.four")).get
    assert(!four.oversize)
    assertResult(4)(four.observationIds.size)
    val mv = cs.find(_.kind == ExactConflictKind.MultipleValuesOnSubject).get
    assertResult(Vector("10.5555/adv.m1", "10.5555/adv.m2", "10.5555/adv.m3"))(mv.normalizedValues)
    assertResult(1L)(base.join("OVERSIZE_EXACT_CONFLICT"))
    assertResult(3L)(base.join("CONFLICT"))
  }

  test(
    "maxGroupObservations: the same 12 observations are inline at a limit of 12, oversize at 11"
  ) {
    val at = runIdentifier("j03-bounds-mgo-12", ups, testBounds.copy(maxGroupObservations = 12))
    assertResult(RunOutcome.Succeeded, at.describe)(at.outcome)
    val g = groups(at).find(_.normalizedValue == "10.5555/adv.skew").get
    assert(!g.oversize)
    assertResult(12)(g.members.size)
    assertResult(groups(base).find(_.normalizedValue == "10.5555/adv.skew").get.groupId)(g.groupId)
    assertResult(0L)(at.join("OVERSIZE_EXACT_GROUP"))
  }

  test("every bound exactly at its limit: the run succeeds with nothing rejected") {
    val bounds = limit4.copy(
      maxInputBytes = inputBytes,
      maxInputRecords = inputRecords,
      maxRecordBytes = longestLine,
      maxObservationsPerRecord = 3,
      maxGroupValues = 1,
      maxGroupBytes = largestObservation
    )
    val r = runIdentifier("j03-bounds-at", ups, bounds)
    assertResult(RunOutcome.Succeeded, r.describe + s" bounds=$bounds")(r.outcome)
    assertResult(0L)(r.index("REJECTED"))
    assertResult(base.index("PUBLISHED_OBSERVATIONS"))(r.index("PUBLISHED_OBSERVATIONS"))
    measure(
      s"j03 bounds at limit inputBytes=$inputBytes records=$inputRecords longestLine=$longestLine " +
        s"largestObservation=$largestObservation"
    )
  }

  private def refusedWith(label: String, bounds: IdentifierBounds, code: String): Unit = {
    val r = runIdentifier(label, ups, bounds)
    assertResult(RunOutcome.Refused, r.describe)(r.outcome)
    assertResult(Some(code), r.describe)(r.result.refusal)
    assert(!Files.exists(r.outputDir(Index)), "a job ran")
    assert(!Files.exists(committed(r)) && !Files.exists(staged(r)))
  }

  test("maxInputBytes one past its limit is REFUSED INPUT_LIMIT_EXCEEDED before any job") {
    refusedWith(
      "j03-bounds-bytes",
      limit4.copy(maxInputBytes = inputBytes - 1),
      "INPUT_LIMIT_EXCEEDED"
    )
  }

  test("maxInputRecords one past its limit is REFUSED RECORD_LIMIT_EXCEEDED before any job") {
    refusedWith(
      "j03-bounds-records",
      limit4.copy(maxInputRecords = inputRecords - 1),
      "RECORD_LIMIT_EXCEEDED"
    )
  }

  test("maxRecordBytes one past its limit is REFUSED UPSTREAM_LINE_TOO_LARGE before any job") {
    refusedWith(
      "j03-bounds-line",
      limit4.copy(maxRecordBytes = longestLine - 1),
      "UPSTREAM_LINE_TOO_LARGE"
    )
  }

  test("maxObservationsPerRecord one past: the record is one TOO_MANY_OBSERVATIONS reject") {
    val r = runIdentifier("j03-bounds-per-record", ups, limit4.copy(maxObservationsPerRecord = 2))
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assertResult((17L, 16L, 1L))((r.index("INPUT"), r.index("ACCEPTED"), r.index("REJECTED")))
    assertResult(1L)(r.index("REJECT_TOO_MANY_OBSERVATIONS"))
    val rejects = published(r, Index, IdentifierOutputs.Rejects)
    assertResult(1)(rejects.size)
    val f = DblpAdversarialSupport.jsonObject(rejects.head)
    assertResult(Some("TOO_MANY_OBSERVATIONS"))(DblpAdversarialSupport.str(f, "reason"))
    assertResult(Some("conf/adv/M3"))(DblpAdversarialSupport.str(f, "recordId"))
    assertResult(Some(3L))(DblpAdversarialSupport.num(f, "observations"))
    assertResult(Some(2L))(DblpAdversarialSupport.num(f, "maxObservationsPerRecord"))
    assertResult(Some("DBLP_EXTRACT"))(DblpAdversarialSupport.str(f, "role"))
    // A rejected record emits no observation at all: the M3 conflict is gone.
    assert(!observations(r).exists(_.source.recordId == "conf/adv/M3"))
    assertResult(16L)(r.index("PUBLISHED_OBSERVATIONS"))
    assert(!conflicts(r).exists(_.kind == ExactConflictKind.MultipleValuesOnSubject))
  }

  test("maxGroupBytes one past its limit is BOUND_EXCEEDED with nothing published") {
    val r = runIdentifier(
      "j03-bounds-group-bytes",
      ups,
      limit4.copy(maxGroupBytes = largestObservation - 1)
    )
    assertResult(RunOutcome.BoundExceeded, r.describe)(r.outcome)
    assert(!Files.exists(committed(r)))
    assert(openIdentifier(r).isLeft)
  }

  test("maxWorkDirBytes: a breach before the commit is BOUND_EXCEEDED, staged and not committed") {
    val limit = 24L * 1024 * 1024
    val r = runIdentifier(
      "j03-bounds-workdir",
      ups,
      limit4.copy(maxWorkDirBytes = limit),
      seams(beforeFinalSample = dir => {
        Files.write(dir.resolve("adv-filler.bin"), new Array[Byte]((limit + 1).toInt)); ()
      })
    )
    assertResult(RunOutcome.BoundExceeded, r.describe)(r.outcome)
    assertResult("STAGED_NOT_COMMITTED")(r.result.identifierRunCompletion)
    assert(!Files.exists(committed(r)) && Files.exists(staged(r)))
    assert(!r.result.identifierPublished)
    assert(openIdentifier(r).isLeft)
  }

  test("deadline: a job past its deadline is TIMED_OUT, with nothing committed") {
    val r = runIdentifier("j03-bounds-deadline", ups, limit4.copy(deadline = 1.millisecond))
    assert(
      r.outcome == RunOutcome.TimedOut || r.outcome == RunOutcome.TimedOutKillUnconfirmed,
      r.describe
    )
    assert(!Files.exists(committed(r)))
    assert(openIdentifier(r).isLeft)
  }

  test("invalid parameters are REFUSED before any write") {
    Vector(
      "mgo-1" -> (limit4.copy(maxGroupObservations = 1), 1L << 30, 2),
      "per-record-0" -> (limit4.copy(maxObservationsPerRecord = 0), 1L << 30, 2),
      "split-0" -> (limit4, 0L, 2),
      "reducers-0" -> (limit4, 1L << 30, 0)
    ).foreach { case (label, (bounds, split, reducers)) =>
      val r = runIdentifier(
        "j03-bounds-param-" + label,
        ups,
        bounds,
        splitBytes = split,
        reducers = reducers
      )
      assertResult(RunOutcome.Refused, label + " " + r.describe)(r.outcome)
      assert(!Files.exists(r.outputDir(Index)), label)
      assert(!Files.exists(committed(r)) && !Files.exists(staged(r)), label)
    }
  }

  test("EMITTED_PAIR is 0: no candidate pair is expanded, even in a 12-subject group") {
    assertResult(0L)(base.join("EMITTED_PAIR"))
    assertResult(Set("groups", "conflicts", "stats"))(
      visibleEntryNames(base.outputDir(Join)).filterNot(n =>
        n.startsWith("_") || n.endsWith(".json")
      )
    )
  }
}
