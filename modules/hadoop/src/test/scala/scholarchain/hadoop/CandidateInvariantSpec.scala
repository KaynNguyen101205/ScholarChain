package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import CandidateTestSupport.*

// Every driver invariant of 12 §5.5 as amended (14 A-1, A-4, A-16; 21 finding 4). Each list is a
// pure function of counters and facts. On a real broad run every check holds (the driver would
// have FAILED otherwise); here each list is evaluated again from that run's reports and outputs,
// and changing any one counter or fact makes a check of its list fail. The seam spec shows the
// driver turning a failing check into FAILED INVARIANT_MISMATCH. SYNTHETIC fixture.
class CandidateInvariantSpec extends AnyFunSuite {

  private lazy val r = succeeded(
    runCandidate("inv", main, Blocking(3, 1, 100), testBounds.copy(maxInlineBlockIds = 1))
  )

  private def c(job: String): CandidateInvariants.Counters = report(r, job).counter

  private def count(job: String, out: NamedOutput): Long = lines(r, job, out).size.toLong

  private def upstreamLines(dir: java.nio.file.Path, job: String, out: String): Long =
    PipelineTestSupport
      .regularFiles(dir.resolve(job).resolve("output").resolve(out))
      .filter(_.getFileName.toString.startsWith("part-"))
      .map(p => java.nio.file.Files.readAllLines(p).size.toLong)
      .sum

  private lazy val identifierCompletion =
    IdentifierTestSupport.openIdentifier(main.identifier).toOption.get.completion

  private def stats(level: Int): Vector[Map[String, scholarchain.domain.WireValue]] =
    lines(r, CandidateJobNames.level(level), CandidateBlockOutputs.Stats).map(l =>
      scholarchain.domain.WireJson
        .parse(l)
        .toOption
        .collect { case scholarchain.domain.WireValue.WObject(f) =>
          f.toMap
        }
        .get
    )

  private def num(f: Map[String, scholarchain.domain.WireValue], k: String): Long =
    f(k) match {
      case scholarchain.domain.WireValue.WNumber(v) => v.toLong
      case _                                        => 0L
    }

  private def mixed(f: Map[String, scholarchain.domain.WireValue]): Boolean =
    f("blockInput") == scholarchain.domain.WireValue.WBool(true)

  private lazy val sides: Map[String, Long] = {
    val s = c(CandidateJobNames.Subjects)
    Map(
      "sides" -> (s(CandidateCounters.SidesWork) + s(CandidateCounters.SidesMention)),
      "sides.work" -> s(CandidateCounters.SidesWork),
      "sides.mention" -> s(CandidateCounters.SidesMention)
    )
  }

  private lazy val checks: Vector[CandidateInvariants.Check] = {
    val ident = Map(
      "identifier.observations" -> identifierCompletion.observations,
      "identifier.groups" -> identifierCompletion.groups,
      "identifier.conflicts" -> identifierCompletion.conflicts
    )
    val attach = CandidateInvariants.attach(
      c(CandidateJobNames.Attach),
      ident + ("attachments.lines" -> count(
        CandidateJobNames.Attach,
        CandidateSubjectOutputs.Attachments
      ))
    )
    val subjects = CandidateInvariants.subjects(
      c(CandidateJobNames.Subjects),
      ident ++ Map(
        "attach.accepted" -> c(CandidateJobNames.Attach)(CandidateCounters.Accepted),
        "attach.skippedS" -> c(CandidateJobNames.Attach)(CandidateCounters.SkippedConflictsS),
        "dblp.works" -> upstreamLines(main.dblp.runDir, JobNames.Extract, "works"),
        "source.works" -> upstreamLines(main.source.runDir, SourceJobNames.Normalize, "works"),
        "dblp.mentions" -> upstreamLines(main.dblp.runDir, JobNames.Extract, "mentions"),
        "source.mentions" -> upstreamLines(
          main.source.runDir,
          SourceJobNames.Normalize,
          "mentions"
        ),
        "subjects.lines" -> count(CandidateJobNames.Subjects, CandidateSubjectOutputs.Subjects)
      )
    )
    val levels = (0 to 2).flatMap { level =>
      val job = CandidateJobNames.level(level)
      val below =
        if (level == 0) 0L
        else
          stats(level - 1)
            .filter(_("disposition") == scholarchain.domain.WireValue.WString("OVERSIZE_REKEYED"))
            .map(num(_, "memberCount"))
            .sum
      CandidateInvariants.level(
        level,
        c(job),
        sides ++ Map(
          "level.members" -> stats(level).map(num(_, "memberCount")).sum,
          "level.coverage" -> count(job, CandidateBlockOutputs.Coverage),
          "level.blocks" -> count(job, CandidateBlockOutputs.Blocks),
          "level.stats" -> stats(level).size.toLong,
          "level.oversizeKeys" -> count(job, CandidateBlockOutputs.OversizeKeys),
          "below.rekeyedMembers" -> below
        )
      )
    }
    val all = (0 to 2).flatMap(stats)
    val join = CandidateInvariants.join(
      c(CandidateJobNames.Join),
      Map(
        "blockInput.lines" -> all.count(mixed).toLong,
        "pairs.total" -> all.map(num(_, "pairs")).sum,
        "staged.lines" -> count(CandidateJobNames.Join, CandidateJoinOutputs.CandidatesStaged),
        "fanout.sum" -> lines(r, CandidateJobNames.Join, CandidateJoinOutputs.Fanout)
          .flatMap(FanoutCodec.parse)
          .map(_.partners)
          .sum,
        "fanout.lines" -> count(CandidateJobNames.Join, CandidateJoinOutputs.Fanout),
        "linksStaged.lines" -> count(CandidateJobNames.Join, CandidateJoinOutputs.LinksStaged),
        "withinSource.mixed" -> all.filter(mixed).map(num(_, "withinSourcePairs")).sum
      )
    )
    val cap = CandidateInvariants.cap(
      c(CandidateJobNames.Cap),
      sides ++ Map(
        "join.emitted" -> c(CandidateJobNames.Join)(CandidateCounters.EmittedPair),
        "join.stagedLinks" -> c(CandidateJobNames.Join)(CandidateCounters.StagedLinks),
        "candidates.lines" -> count(CandidateJobNames.Cap, CandidateJoinOutputs.Candidates),
        "links.lines" -> count(CandidateJobNames.Cap, CandidateJoinOutputs.Links),
        "overflow.lines" -> count(CandidateJobNames.Cap, CandidateJoinOutputs.Overflow),
        "overflowSet.size" -> count(CandidateJobNames.Cap, CandidateJoinOutputs.Overflow)
      )
    )
    attach ++ subjects ++ levels ++ join ++ cap
  }

  test("every driver invariant holds on a broad run, recomputed from its reports and outputs") {
    assert(checks.size >= 60, checks.size)
    val failing = checks.filterNot(_.holds)
    assertResult(Vector.empty)(failing)
    checks.foreach(k => info(k.name + " = " + k.actual))
  }

  test("changing one value makes its check fail, and firstFailure names it") {
    val k = CandidateInvariants.Check("x", 3L, 3L)
    assert(k.holds)
    val broken = checks.updated(5, checks(5).copy(actual = checks(5).actual + 1L))
    assertResult(Some(broken(5)))(CandidateInvariants.firstFailure(broken))
    val withExtra = CandidateInvariants.cap(
      c(CandidateJobNames.Cap),
      sides ++ Map(
        "join.emitted" -> (c(CandidateJobNames.Join)(CandidateCounters.EmittedPair) + 1L),
        "join.stagedLinks" -> c(CandidateJobNames.Join)(CandidateCounters.StagedLinks),
        "candidates.lines" -> count(CandidateJobNames.Cap, CandidateJoinOutputs.Candidates),
        "links.lines" -> count(CandidateJobNames.Cap, CandidateJoinOutputs.Links),
        "overflow.lines" -> count(CandidateJobNames.Cap, CandidateJoinOutputs.Overflow),
        "overflowSet.size" -> count(CandidateJobNames.Cap, CandidateJoinOutputs.Overflow)
      )
    )
    assert(
      CandidateInvariants
        .firstFailure(withExtra)
        .exists(_.name.startsWith("J06b KEPT + WITHHELD_PAIR"))
    )
  }
}
