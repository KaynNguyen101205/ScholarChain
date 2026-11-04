package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, StandardOpenOption}

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import CandidateAdversarialFixtures._
import CandidateAdversarialSupport._

// The candidate run's own publication, re-proved through seams for the 4D guarantees that
// hadoop-engineer left to step 6 (23 deviation 10; JOBS.md "Completion, gates and guarantees"):
//   C-G1  SUCCEEDED means committed, gated, and the completion's counts equal the outputs;
//   C-G4  a revocation that cannot happen is reported (REVOCATION_FAILED, published);
//   C-G6  a foreign final name is reported truthfully and not overwritten;
//   C-G8  no non-fatal exception escapes, from any seam;
//   C-G9  no protocol's gate takes another's run, and open() refuses the seven job names;
//   C-G10 partial files of a failed run are refused;
//   C-G15 the chain and the line counts are bound;
//   C-G17 a REVOCATION_FAILED run, and a run stopped by a fatal error after its commit with no
//         outcome, are refused by the public gate.
// Faults are placed through CandidateSeams; nothing sleeps. A tamper works on a copy of a run.
// SYNTHETIC. Owner of any failure: hadoop-engineer.
class CandidateGateAdversarialSpec extends AnyFunSuite {

  private def go(label: String, s: CandidateSeams = CandidateSeams.production): CRun =
    runCommitted(label, p2.runs, committedConfig("p2-cap2.conf"), p2Bounds, s)

  private def blockRevoked(dir: Path): Unit = {
    Files.createDirectories(dir.resolve(CandidatePublicationLayout.RevokedFile).resolve("blocker"))
    ()
  }

  private def lfCount(r: CRun, jobs: Vector[String], output: String): Long =
    jobs
      .flatMap(j => partFiles(r.outputDir(j).resolve(output)))
      .map { f =>
        Files.readAllBytes(f).count(_ == '\n'.toByte).toLong
      }
      .sum

  test("C-G1: SUCCEEDED means committed, gated, seven jobs, and counts equal the LF counts") {
    val r = requireSucceeded(p2Cap2)
    val o = jsonFile(outcomePath(r))
    assertResult("SUCCEEDED")(o("outcome").str)
    assertResult("COMMITTED")(o("candidateRunCompletion").str)
    assertResult(true)(o("candidatePublished").bool)
    val c = jsonFile(committed(r))
    assertResult(CandidateJobNames.All)(c("jobs").arr.map(_("job").str).toVector)
    assertResult(lfCount(r, Levels, "blocks"))(c("blocks").num.toLong)
    assertResult(lfCount(r, Levels, "coverage"))(c("coverage").num.toLong)
    assertResult(lfCount(r, Vector(CapJob), "candidates"))(c("candidates").num.toLong)
    assertResult(lfCount(r, Vector(CapJob), "links"))(c("links").num.toLong)
    assertResult(lfCount(r, Vector(CapJob), "overflow"))(c("overflow").num.toLong)
    assertResult(0L)(c("rejects").num.toLong)
    assertResult(0L)(c("identifierRejectedRecords").num.toLong)
    assertResult(Vector("DBLP_EXTRACT", "IDENTIFIER", "SOURCE_NORMALIZE"))(
      c("upstreams").arr.map(_("role").str).toVector
    )
    assert(!Files.exists(staged(r)) && !Files.exists(revoked(r)))
    assert(openCandidate(r).isRight)
  }

  test("C-G9: no other gate takes a candidate run; open() refuses all seven job names") {
    val r = p2Cap2
    val dir = hp(r.runDir)
    assert(PublicationGate.openPairs(fs, dir, r.runId, CandLabel).isLeft)
    assert(PublicationGate.openDblpExtract(fs, dir, r.runId, CandLabel).isLeft)
    assert(PublicationGate.openSource(fs, dir, r.runId, CandLabel, SourceType.OpenAlex).isLeft)
    assert(PublicationGate.openIdentifier(fs, dir, r.runId, CandLabel).isLeft)
    CandidateJobNames.All.foreach { job =>
      val o =
        PublicationGate.open(fs, PublicationLayout.outputOf(dir, job), job, r.runId, CandLabel)
      assertResult(Some("CANDIDATE_GATE_REQUIRED"), job)(o.left.toOption.map(_.reason.wire))
    }
  }

  test("C-G9: openCandidate takes no DBLP, source or identifier run, and no other RunId or label") {
    p2.runs.foreach { u =>
      assert(CandidateGate.openCandidate(fs, hp(u.runDir), u.runId, u.snapshot).isLeft, u.role)
    }
    assert(openCandidate(p2Cap2, runId = Some(freshRunId())).isLeft)
    assert(openCandidate(p2Cap2, snapshot = "adv-other-label").isLeft)
    assert(openCandidate(p2Cap2).isRight)
  }

  test("C-G9: the gate exposes only the consumer outputs, never an internal one") {
    val p = openCandidate(p2Cap2).toOption.get
    val internal = Vector(
      Attach -> NamedOutput("attachments"),
      Subjects -> NamedOutput("subjects"),
      Levels(0) -> NamedOutput("block-input"),
      Levels(0) -> NamedOutput("oversize-keys"),
      Levels(0) -> NamedOutput("stats"),
      JoinJob -> CandidateJoinOutputs.CandidatesStaged,
      JoinJob -> CandidateJoinOutputs.LinksStaged,
      JoinJob -> CandidateJoinOutputs.Fanout,
      CapJob -> CandidateJoinOutputs.Stats
    )
    internal.foreach { case (j, o) =>
      assertResult(Vector.empty, s"$j/${o.directory}")(p.paths(j, o))
    }
    assert(p.paths(CapJob, CandidateJoinOutputs.Candidates).nonEmpty)
    assert(p.paths(Levels(0), CandidateBlockOutputs.Coverage).nonEmpty)
  }

  test("C-G3: an exception right after the commit is FAILED and REVOKED, the bytes kept") {
    var bytes = Array.emptyByteArray
    val r = go(
      "cand-gate-cg3",
      seams(afterCommit = dir => {
        bytes = Files.readAllBytes(dir.resolve(CandidatePublicationLayout.CompletionFile))
        throw new RuntimeException("adversarial after commit")
      })
    )
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult("REVOKED", r.describe)(r.result.candidateRunCompletion)
    assert(!r.result.candidatePublished)
    assert(java.util.Arrays.equals(bytes, Files.readAllBytes(revoked(r))))
    assert(openCandidate(r).isLeft)
  }

  test("C-G4: a revocation that cannot happen is REVOCATION_FAILED and reported published") {
    val r = go(
      "cand-gate-cg4",
      seams(afterCommit = dir => {
        blockRevoked(dir)
        val part =
          partFiles(dir.resolve(CapJob).resolve("output").resolve("candidates")).head
        Files.write(part, utf8("x"), StandardOpenOption.APPEND)
        ()
      })
    )
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult("REVOCATION_FAILED", r.describe)(r.result.candidateRunCompletion)
    assert(r.result.candidatePublished)
    assert(Files.exists(committed(r)))
    assert(openCandidate(r).isLeft, "C-G17: the public gate refuses a REVOCATION_FAILED run")
    val o = jsonFile(outcomePath(r))
    assertResult("REVOCATION_FAILED")(o("candidateRunCompletion").str)
    assertResult(true)(o("candidatePublished").bool)
  }

  test(
    "C-G6: a foreign final completion placed before the commit is reported and not overwritten"
  ) {
    val foreign = "{\"foreign\":true}"
    val r = go(
      "cand-gate-cg6",
      seams(beforeFinalSample = dir => {
        Files.write(dir.resolve(CandidatePublicationLayout.CompletionFile), utf8(foreign)); ()
      })
    )
    assert(r.outcome != RunOutcome.Succeeded, r.describe)
    assertResult(foreign)(fileText(committed(r)))
    assert(!r.result.candidatePublished)
    assert(r.result.detail.contains("did not commit"), r.result.detail)
    assert(openCandidate(r).isLeft)
  }

  test("C-G8: an exception from any seam is a result, never an escaping exception") {
    val boom = new RuntimeException("adversarial seam exception")
    val cases = Vector(
      "customize" -> seams(customize = (j, _) => if (j == Levels(1)) throw boom),
      "afterJob" -> seams(afterJob = (j, _) => if (j == JoinJob) throw boom),
      "beforeStage" -> seams(beforeStage = _ => throw boom),
      "beforeFinalSample" -> seams(beforeFinalSample = _ => throw boom),
      "jvm" -> seams(jvm = () => throw boom)
    )
    cases.foreach { case (name, s) =>
      val r = go("cand-gate-cg8-" + name, s)
      assert(r.outcome != RunOutcome.Succeeded, name + " " + r.describe)
      assert(!r.result.candidatePublished, name)
      assert(!Files.exists(committed(r)), name)
      assert(openCandidate(r).isLeft, name)
    }
  }

  test("C-G10: a J06b task failure is FAILED with no completion; nothing can be read") {
    val r = go(
      "cand-gate-cg10",
      seams(customize =
        (j, job) => if (j == CapJob) job.setReducerClass(classOf[AdvFailingCapReducer])
      )
    )
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assert(!Files.exists(committed(r)) && !Files.exists(staged(r)))
    assert(openCandidate(r).isLeft)
    // The jobs before it published their outputs, which still no gate reads.
    Vector(Levels(0), JoinJob).foreach { j =>
      assert(Files.exists(r.outputDir(j).resolve(PublicationLayout.JobCompletionFile)), j)
      val o =
        PublicationGate.open(fs, PublicationLayout.outputOf(hp(r.runDir), j), j, r.runId, CandLabel)
      assertResult(Some("CANDIDATE_GATE_REQUIRED"), j)(o.left.toOption.map(_.reason.wire))
    }
  }

  // ---- C-G15, on copies of one successful run --------------------------------------------------

  private lazy val base: CRun = requireSucceeded(go("cand-gate-cg15"))

  private def copyOf(label: String): CRun = {
    val dir = IdentifierAdversarialSupport.copyRun(base.runDir, label)
    base.copy(result = base.result.copy(runDir = dir))
  }

  private def rewriteListed(r: CRun, job: String, output: String)(
      edit: Vector[String] => Vector[String]
  ): String = {
    val out = r.outputDir(job)
    val parts = partFiles(out.resolve(output))
    val all = parts.flatMap(linesOf)
    def write(p: Path, text: String): Unit = {
      val s = fs.create(hp(p), true)
      try s.write(utf8(text))
      finally s.close()
    }
    parts.foreach(p => write(p, ""))
    write(parts.head, edit(all).map(_ + "\n").mkString)
    val jcPath = out.resolve(PublicationLayout.JobCompletionFile)
    val jc = JobCompletionCodec.parse(fileText(jcPath)).get
    val files = jc.files.map { f =>
      val p = out.resolve(f.path)
      PublishedFile(f.path, Files.size(p), sha(Files.readAllBytes(p)))
    }
    val text = JobCompletionCodec.render(jc.copy(files = files))
    Files.write(jcPath, utf8(text))
    IdHash.textHash(text)
  }

  test("C-G15 control: an untouched copy of the run is accepted at its new place") {
    assert(openCandidate(copyOf("cand-gate-cg15-control")).isRight)
  }

  test("C-G15: a coverage part changed after the success makes the gate refuse") {
    val r = copyOf("cand-gate-cg15-append")
    val part = partFiles(r.outputDir(Levels(0)).resolve("coverage")).head
    Files.write(part, utf8("x"), StandardOpenOption.APPEND)
    assert(openCandidate(r).isLeft)
  }

  test("C-G15: a candidate line dropped with its job completion made consistent is refused") {
    val r = copyOf("cand-gate-cg15-chain")
    rewriteListed(r, CapJob, "candidates")(_.drop(1))
    assert(openCandidate(r).isLeft, "the completion binds J06b's job completion hash")
  }

  test(
    "C-G15: the same, with the completion's job hash made consistent too, is refused on counts"
  ) {
    val r = copyOf("cand-gate-cg15-counts")
    val jobSha = rewriteListed(r, CapJob, "candidates")(_.drop(1))
    val c = jsonFile(committed(r))
    c("jobs").arr.foreach(j => if (j("job").str == CapJob) j("completionSha256") = jobSha)
    Files.write(committed(r), utf8(ujson.write(c)))
    val refused = openCandidate(r)
    assert(refused.isLeft, "the candidates count no longer equals the LF count")
    measure("candidate C-G15 counts refusal: " + refused.left.toOption.map(_.reason.wire))
  }

  test("C-G15: J06b's overflow side input changed after the success makes the gate refuse") {
    val r = copyOf("cand-gate-cg15-side")
    val side = r.runDir
      .resolve(CapJob)
      .resolve(CandidatePublicationLayout.SideInputDirName)
      .resolve(CandidatePublicationLayout.OverflowSetFile)
    assert(Files.exists(side))
    Files.write(side, utf8("\n"), StandardOpenOption.APPEND)
    assert(openCandidate(r).isLeft)
  }

  test("C-G17: a fatal error after the commit leaves no outcome; the public gate refuses") {
    val root = freshWorkDir("cand-gate-fatal")
    val config = writeConfig(root, configOf(1000, 2, 100))
    val p = params(root, p2.runs, config, p2Bounds)
    intercept[AdvSimulatedFatalError] {
      CandidatePipeline.run(p, seams(afterCommit = _ => throw new AdvSimulatedFatalError))
    }
    val dir = LocalRunSupervisor.runDirOf(p.runRoot, p.snapshot, p.runId.value)
    assert(
      Files.exists(dir.resolve(CandidatePublicationLayout.CompletionFile)),
      "the commit happened"
    )
    assert(!Files.exists(dir.resolve(CandidatePipeline.RunOutcomeFile)))
    val g = CandidateGate.openCandidate(fs, hp(dir), p.runId, p.snapshot)
    assertResult(Some("OUTCOME_NOT_SUCCEEDED"), g)(g.left.toOption.map(_.reason.wire))
  }
}
