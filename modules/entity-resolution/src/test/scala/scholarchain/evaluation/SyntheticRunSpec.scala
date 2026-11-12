package scholarchain.evaluation

import java.nio.charset.StandardCharsets

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import TestSupport.*

class SyntheticRunSpec extends AnyFunSuite {

  private lazy val input = SyntheticFixtures.build()
  private lazy val result =
    Runner.synthetic(input).fold(p => fail(p.map(_.detail).mkString("; ")), identity)
  private lazy val set = result.sets.head

  private def kind(k: Kind) = set.kinds.find(_.kind == k).get

  test("synthetic mode runs the full sequence and the headline tables match the fixture") {
    val w = kind(Kind.Work).headline.table
    assert(Outcome.ordered.map(w(Label.Same, _)) == Vector(3L, 1L, 1L, 1L))
    assert(Outcome.ordered.map(w(Label.Different, _)) == Vector(1L, 3L, 3L, 0L))
    assert(Outcome.ordered.map(w(Label.Uncertain, _)) == Vector(1L, 0L, 0L, 0L))
    val m = kind(Kind.Mention).headline.table
    assert(Outcome.ordered.map(m(Label.Same, _)) == Vector(3L, 0L, 1L, 0L))
    assert(Outcome.ordered.map(m(Label.Different, _)) == Vector(1L, 2L, 1L, 1L))
    assert(
      ratio(kind(Kind.Work).headline.precision, 3, 4) && ratio(
        kind(Kind.Work).headline.recall,
        1,
        2
      )
    )
    assert(set.returnSummary.bomRemoved && set.returnSummary.rows == SyntheticFixtures.Pairs.size)
  }

  test("every pair carries a path, so (unassigned) is empty and still listed; paths reconcile") {
    Kind.ordered.foreach { k =>
      val kr = kind(k)
      assert(kr.paths.last.name == "(unassigned)" && kr.paths.last.metrics.table.total == 0)
      assert(Metrics.reconcile(kr.headline.table, kr.paths.map(_.metrics.table)).isEmpty)
      val llm = kr.paths.find(_.path.contains(MatchPath.LlmAdjudicated)).get
      assert(llm.outcomeCounts.forall { case (o, n) => o == Outcome.Unresolved || n == 0 })
    }
  }

  test("id_conflict cross-tab and the R-G1 count") {
    val w = kind(Kind.Work)
    assert(w.idConflict.rowTotals(IdConflict.Yes) == 4 && w.rg1AcceptedWithIdConflict == 1)
    assert(w.idConflict.byCode((IdConflict.Yes, "DOI_DISJOINT")) == 3)
    val errors = set.errors.find(_.kind == Kind.Work).get
    assert(errors.rg1Total == 1 && errors.entries.count(_.errorClass == "RG1") == 1)
  }

  test("cluster level follows the ordered EV §4.3 mapping on the J11 input") {
    val c = set.cluster.toOption.get.table
    assert(Outcome.ordered.map(c(Label.Same, _)) == Vector(2L, 0L, 1L, 1L))
    assert(Outcome.ordered.map(c(Label.Different, _)) == Vector(1L, 3L, 0L, 1L))
  }

  test("tracked report: no candidate ID, mention ID, card, source record or pair name") {
    val md = Report.markdown(result)
    val js = Report.json(result)
    val forbidden = input.pairs.flatMap { s =>
      val d = SyntheticFixtures.decision(s, SyntheticFixtures.runId("SYN-decision-run"))
      Vector(
        SyntheticFixtures.candidateId(s.name),
        d.leftId,
        d.rightId,
        s.name + ",",
        s.name + " ",
        s.name + "-work"
      ) ++
        d.provenance.sources.map(_.recordId)
    }
    forbidden.foreach { f =>
      assert(!md.contains(f), "markdown names " + f)
      assert(!js.contains(f), "json names " + f)
    }
    Vector("mc1:", "mnt1:", "card ", "SYN note").foreach { f =>
      assert(!md.contains(f) && !js.contains(f), f)
    }
    assert(md.contains(result.freezeSha256) && js.contains(result.freezeSha256))
    assert(md.contains(Report.SyntheticBanner) && md.contains("## Tuning proposals"))
    assert(md.indexOf("## Evaluation findings") < md.indexOf("## Tuning proposals"))
    assert(md.contains(Sensitivity.Heading) && md.contains(PathTables.LlmHeading))
    assert(ujson.read(js)("tuningProposals").arr.isEmpty)
  }

  test("private outputs carry candidate IDs and features, and go only to a guarded directory") {
    val errors = PrivateOutputs.errorLines(result.sets)
    assert(errors.contains("mc1:") && errors.contains("\"features\"") && errors.contains("\"W\""))
    val priv = freshDir("private-").resolve("out")
    assert(AttemptLog.listDir(java.nio.file.Files.createDirectory(priv)) == Right(Vector.empty))
    val written = PrivateOutputs.write(priv, Vector(PrivateOutputs.ErrorFile -> errors))
    assert(written.head._2 == Digests.sha256Hex(errors.getBytes(StandardCharsets.UTF_8)))
    // Outside an attempt-NNN directory, a private output is a foreign entry of the private
    // output directory (EV R7 §5), so the path checks would refuse it.
    assert(AttemptLog.listDir(priv) == Left(Vector(Codes.PrivateForeignEntry)))
    // Written atomically: no temporary file is left beside it.
    assert(java.nio.file.Files.list(priv).count() == 1L)
  }

  test("error selection: at most 10 per class, by salted hash rank, never by feature or score") {
    val many = (1 to 13).toVector.map { i =>
      SyntheticFixtures.Pairs
        .find(_.name == "SYN-M03")
        .get
        .copy(name = f"SYN-FP-$i%02d", kind = Kind.Work)
    } ++ SyntheticFixtures.Pairs.filter(_.kind == Kind.Mention)
    val r = Runner
      .synthetic(SyntheticFixtures.build(pairs = many))
      .fold(p => fail(p.map(_.detail).mkString("; ")), identity)
    val sel = r.sets.head.errors.find(_.kind == Kind.Work).get
    assert(sel.fpTotal == 13)
    val chosen = sel.entries.filter(_.errorClass == "FP").map(_.pair.candidateId)
    val expected = many
      .filter(_.kind == Kind.Work)
      .map(s => SyntheticFixtures.candidateId(s.name))
      .sortBy(ErrorAnalysis.rank)
      .take(10)
    assert(chosen == expected)
    assert(sel.entries.filter(_.errorClass == "FP").map(_.ordinal).head == "FP-W-01")
    assert(ErrorAnalysis.rank("SYN-x") == Digests.sha256Hex("er-eval-errors-v1\u001fSYN-x"))
  }

  test("sensitivity: the frozen cell reproduces the headline, and cells are POST-HOC data only") {
    Kind.ordered.foreach { k =>
      val cells = set.grid.find(_._1 == k).get._2.toOption.get
      assert(cells.size == 25)
      val frozen = cells.find(_.thresholds == Sensitivity.Frozen).get
      assert(frozen.metrics.table == kind(k).headline.table && frozen.indeterminate == 0)
      assert(
        set.sweep.find(_._1 == k).get._2.toOption.get.map(_.thresholds.tl) == Sensitivity.TlSweep
      )
    }
    // SYN-W13 (P-LLM-BAND, W = 30) needs the guard status at A = 26: indeterminate, not guessed.
    val work = set.grid.find(_._1 == Kind.Work).get._2.toOption.get
    assert(work.filter(_.thresholds.a == 26).forall(_.indeterminate == 1))
    // SYN-W14 (X-W-DOI-DISJOINT, W = 5) becomes a conflict when T_L <= 5.
    val sweep = set.sweep.find(_._1 == Kind.Work).get._2.toOption.get
    assert(sweep.map(_.tier1Conflicts) == Vector(2L, 2L, 1L, 1L, 1L))
  }

  test("sensitivity recomputation rules on W") {
    val run = SyntheticFixtures.runId("SYN-decision-run")
    def scored(name: String): ScoredDecision = {
      val s = SyntheticFixtures.Pairs.find(_.name == name).get
      val d = SyntheticFixtures.decision(s, run)
      ScoredDecision(
        d,
        s.kind,
        d.candidateId.get.value,
        Outcome.of(d.outcome),
        d.matchPath.get,
        d.rulesFired,
        d.scoring.reasonCodes,
        s.w,
        d.scoring.score,
        d.scoring.features,
        d.decisionId.value,
        run.value,
        d.provenance.sources
      )
    }
    // X-W-DOI-SHARED at W = 20: a conflict once R reaches 20, otherwise accepted.
    assert(
      Sensitivity.recompute(scored("SYN-W02"), Thresholds(38, 20, 9)) == Right(
        Some(Outcome.Conflict)
      )
    )
    assert(
      Sensitivity.recompute(scored("SYN-W02"), Thresholds(38, -1, 9)) == Right(
        Some(Outcome.Accepted)
      )
    )
    // P-ACCEPT at W = 45 is held (unresolved) when A rises above it.
    assert(
      Sensitivity.recompute(scored("SYN-W06"), Thresholds(51, -9, 9)) == Right(
        Some(Outcome.Unresolved)
      )
    )
    // A guard holds at any A: never accepted.
    assert(
      Sensitivity.recompute(scored("SYN-W11"), Thresholds(26, -9, 9)) == Right(
        Some(Outcome.Unresolved)
      )
    )
    // NAME-INCOMPATIBLE fired on the group condition (W = 0 > -9): conflict in every cell.
    assert(
      Sensitivity.recompute(scored("SYN-M08"), Thresholds(38, -21, 9)) == Right(
        Some(Outcome.Conflict)
      )
    )
    // Unknown rule IDs and non-stub adjudication are refused.
    val odd = scored("SYN-W06")
    assert(
      Sensitivity.recompute(odd.copy(rulesFired = Vector("P-OTHER")), Sensitivity.Frozen).isLeft
    )
    assert(
      Sensitivity
        .recompute(
          odd.copy(rulesFired = Vector("P-LLM-BAND", "L-ROUTED", "L-REJECT")),
          Sensitivity.Frozen
        )
        .isLeft
    )
  }

  test("POINTS=<W> must be the one, last, canonical reason code") {
    assert(Points.parse(Vector("A", "POINTS=-12")) == Right(-12L))
    assert(Points.parse(Vector("POINTS=0")) == Right(0L))
    Vector(
      Vector("A"),
      Vector("POINTS=3", "A"),
      Vector("POINTS=03"),
      Vector("POINTS=-0"),
      Vector("POINTS=+3"),
      Vector("POINTS=1", "POINTS=1")
    ).foreach(v => assert(Points.parse(v).isLeft, v))
  }

  test(
    "a decision run whose bytes differ from the Dc listing, or whose Dc differs from the freeze, is refused"
  ) {
    val b = input.freeze.sets.head.binding.get
    val exp = DecisionRunExpectation(input.set, b.baseRunId, b.baseCompletionSha256, b.dcSha256)
    val tampered = input.files(SyntheticFixtures.DecisionFile).clone()
    tampered(10) = (tampered(10) ^ 1).toByte
    assert(
      DecisionRuns
        .load(Mode.Synthetic, exp, input.dcBytes, _ => Right(tampered))
        .left
        .toOption
        .get
        .exists(_.contains("SHA-256"))
    )
    assert(
      DecisionRuns
        .load(
          Mode.Synthetic,
          exp.copy(dcSha256 = Digests.sha256Hex("x")),
          input.dcBytes,
          p => input.files.get(p).toRight("")
        )
        .isLeft
    )
    assert(
      DecisionRuns
        .load(
          Mode.Synthetic,
          exp.copy(baseRunId = SyntheticFixtures.runId("SYN-other").value),
          input.dcBytes,
          p => input.files.get(p).toRight("")
        )
        .isLeft
    )
  }

  test("the pre-label check refuses a decision whose sources differ from the manifest entry") {
    val e = input.entries
    val first = e.entries.head
    val swapped =
      e.copy(entries = first.copy(left = first.right, right = first.left) +: e.entries.tail)
    val b = input.freeze.sets.head.binding.get
    val run = DecisionRuns
      .load(
        Mode.Synthetic,
        DecisionRunExpectation(input.set, b.baseRunId, b.baseCompletionSha256, b.dcSha256),
        input.dcBytes,
        p => input.files.get(p).toRight("")
      )
      .toOption
      .get
    // Label-free: checked before any label is read (review 605 finding 1).
    val problems = PreLabel.checkEntries(input.set, swapped, run).left.toOption.get
    assert(
      problems == Vector(
        "set SYN-b2, card 001: decision provenance.sources differ from the manifest SourceRefs"
      )
    )
  }

  test("package entries round-trip and K and P follow record 535 §2") {
    assert(PackageEntries.parse(input.entriesBytes, input.set) == Right(input.entries))
    val dblp = SourceRef.create(SourceType.Dblp, "SYN-s", "SYN-d").toOption.get
    val oa = SourceRef.create(SourceType.OpenAlex, "SYN-s", "SYN-o").toOption.get
    assert(
      PackageEntries.keys(Kind.Work, oa, dblp, None, None) == Right(
        (Vector("WORK", "SYN-d", "SYN-o"), Vector("SYN-d", "SYN-o"))
      )
    )
    assert(
      PackageEntries.keys(Kind.Mention, oa, dblp, Some(4), Some(0)) ==
        Right((Vector("MENTION", "SYN-d", "0", "SYN-o", "4"), Vector("SYN-d", "SYN-o")))
    )
    assert(PackageEntries.keys(Kind.Mention, oa, dblp, None, Some(0)).isLeft)
    assert(PackageEntries.keys(Kind.Work, dblp, dblp, None, None).isLeft)
  }
}
