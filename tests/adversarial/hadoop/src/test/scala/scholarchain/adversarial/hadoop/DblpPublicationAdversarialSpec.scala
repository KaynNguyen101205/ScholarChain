package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.{RunId, WireJson, WireValue}
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import DblpAdversarialSupport._

// Coverage item 6, publication, through PublicationGate as a downstream reader must use it.
//
// Specification: design section 7 and amendment 4. Published means `_SUCCESS`, a
// `job-completion.json` written after the job with each file's path, size and SHA-256, every
// listed file matching and no unlisted part file, and for pairs a finalized `run-completion.json`.
// A failed run may keep physical files; the gate must still refuse them.
//
// Tampered states are built in copies of a real run's directory. The original run is never
// changed, and nothing is deleted: a "missing" file is one the copy leaves out.
class DblpPublicationAdversarialSpec extends AnyFunSuite {

  private val doc = document(
    inproceedings("pub/1", Seq("Pub One", "Pub Two", "Pub Three"), "Publication One"),
    inproceedings("pub/2", Seq("Pub Four", "Pub Five"), "Publication Two"),
    // Under dblp-slice-v2 `article` is accepted, so `www` is the rejected record type here.
    "<www key=\"pub/www\"><author>A</author><title>Rejected</title></www>"
  )

  private lazy val base: Run = {
    val r = runBytes("pub-base", doc)
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    r
  }
  private lazy val other: Run = {
    val r = runBytes("pub-other", doc)
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    r
  }

  /** A copy of `from`'s run directory under a fresh root, with the same run ID and snapshot. */
  private def copyRun(
      label: String,
      from: Run = base,
      skip: String => Boolean = _ => false,
      edit: PartialFunction[String, Array[Byte] => Array[Byte]] = PartialFunction.empty
  ): Path = {
    val target = freshWorkDir(label)
      .resolve("runs")
      .resolve("snapshot=" + from.snapshot)
      .resolve("run=" + from.runId.value)
    // A file the local runner deletes under the source run's hadoop-tmp during the copy is counted
    // and left out (4J-0 G-3); every other read failure is rethrown.
    val vanishable = VanishTolerance.vanishableRootOf(from.runDir)
    regularFiles(from.runDir).foreach { file =>
      val rel = from.runDir.relativize(file).toString
      if (!skip(rel)) VanishTolerance.readTolerant(file, vanishable).foreach { bytes =>
        val out = target.resolve(rel)
        Files.createDirectories(out.getParent)
        Files.write(out, edit.lift(rel).map(_(bytes)).getOrElse(bytes))
      }
    }
    target
  }

  private def add(runDir: Path, rel: String, text: String): Unit = {
    val out = runDir.resolve(rel)
    Files.createDirectories(out.getParent)
    Files.write(out, text.getBytes(StandardCharsets.UTF_8))
  }

  private def open(
      runDir: Path,
      job: String,
      runId: RunId = base.runId,
      snapshot: String = base.snapshot
  ) =
    PublicationGate.open(
      localFs,
      PublicationLayout.outputOf(hadoopPath(runDir), job),
      job,
      runId,
      snapshot
    )

  private def openPairs(runDir: Path, runId: RunId = base.runId) =
    PublicationGate.openPairs(localFs, hadoopPath(runDir), runId, base.snapshot)

  private def refusal[A](gate: Either[PublicationRefused, A]): PublicationRefusal =
    gate.fold(_.reason, _ => fail("the gate accepted a state it must refuse"))

  private val j01 = JobNames.Extract
  private val j08 = JobNames.Pairs
  private def out(job: String, rel: String) = s"$job/${PublicationLayout.OutputDirName}/$rel"

  private def firstPart(run: Run, job: String, output: String): String = {
    val part = physicalPartFiles(run, job, output).headOption.getOrElse(fail(s"no $output part"))
    run.runDir.relativize(part).toString
  }

  test("an intact copy is published, so each refusal below is caused by its one change") {
    val copy = copyRun("pub-intact")
    assert(open(copy, j01).isRight)
    assert(open(copy, JobNames.Team).isRight)
    assert(open(copy, j08).isRight)
    assert(openPairs(copy).isRight)
  }

  test("job output: each partial or tampered state is refused with its own reason") {
    val works = firstPart(base, j01, ExtractOutputs.Works.directory)
    val flipLast: Array[Byte] => Array[Byte] =
      b => b.updated(b.length - 2, (b(b.length - 2) ^ 1).toByte)
    val cases
        : Vector[(String, () => Either[PublicationRefused, PublishedOutput], PublicationRefusal)] =
      Vector(
        (
          "missing _SUCCESS",
          () => open(copyRun("pub-nosuccess", skip = _ == out(j01, "_SUCCESS")), j01),
          PublicationRefusal.MissingSuccess
        ),
        (
          "missing manifest",
          () => open(copyRun("pub-nomanifest", skip = _ == out(j01, "job-completion.json")), j01),
          PublicationRefusal.MissingManifest
        ),
        (
          "malformed manifest",
          () =>
            open(
              copyRun(
                "pub-badmanifest",
                edit = {
                  case r if r == out(j01, "job-completion.json") => b => b.take(b.length / 2)
                }
              ),
              j01
            ),
          PublicationRefusal.MalformedManifest
        ),
        (
          "truncated part",
          () => open(copyRun("pub-truncated", edit = { case `works` => b => b.dropRight(1) }), j01),
          PublicationRefusal.WrongSize
        ),
        (
          "same-size change",
          () => open(copyRun("pub-flipped", edit = { case `works` => flipLast }), j01),
          PublicationRefusal.WrongHash
        ),
        (
          "listed part missing",
          () => open(copyRun("pub-missingpart", skip = _ == works), j01),
          PublicationRefusal.MissingFile
        ),
        (
          "extra part",
          () => {
            val c = copyRun("pub-extrapart"); add(c, out(j01, "works/part-r-00009"), "{}\n");
            open(c, j01)
          },
          PublicationRefusal.UnlistedFile
        ),
        (
          "leftover attempt part",
          () => {
            val c = copyRun("pub-temporary")
            add(
              c,
              out(j01, "_temporary/0/_temporary/attempt_local0_0001_r_000000_0/works/part-r-00000"),
              "{}\n"
            )
            open(c, j01)
          },
          PublicationRefusal.UnlistedFile
        ),
        (
          "wrong run ID",
          () => open(copyRun("pub-runid"), j01, runId = other.runId),
          PublicationRefusal.WrongRunId
        ),
        (
          "wrong snapshot",
          () => open(copyRun("pub-snapshot"), j01, snapshot = "adv-other"),
          PublicationRefusal.WrongSnapshot
        ),
        (
          "another job's output",
          () => {
            val c = copyRun("pub-wrongjob")
            PublicationGate.open(
              localFs,
              PublicationLayout.outputOf(hadoopPath(c), j01),
              JobNames.Team,
              base.runId,
              base.snapshot
            )
          },
          PublicationRefusal.WrongJob
        ),
        (
          "another run's manifest",
          () => {
            val c = copyRun(
              "pub-othermanifest",
              edit = {
                case r if r == out(j01, "job-completion.json") =>
                  _ => Files.readAllBytes(other.runDir.resolve(out(j01, "job-completion.json")))
              }
            )
            open(c, j01)
          },
          PublicationRefusal.WrongRunId
        )
      )
    val observed = cases.map { case (name, gate, expected) => (name, gate(), expected) }
    observed.foreach { case (name, gate, expected) =>
      measure(s"publication case=$name gate=${gate.left.map(_.reason.wire)}")
    }
    observed.foreach { case (name, gate, expected) => assertResult(expected, name)(refusal(gate)) }
  }

  test("measured only: an extra hidden file that is not a checksum sidecar") {
    val c = copyRun("pub-hidden")
    add(c, out(j01, "works/.adversarial-hidden"), "{}\n")
    measure(s"publication case=hidden non-crc file gate=${open(c, j01).left.map(_.reason.wire)}")
  }

  test("pairs: without a finalized run completion naming these completions, no pair is accepted") {
    val pairsManifest = out(j08, "job-completion.json")
    val pairsPart = firstPart(base, j08, PairOutputs.Pairs.directory)
    val runCompletion = PublicationLayout.RunCompletionFile
    val tamperedPart: Array[Byte] => Array[Byte] = b => b ++ b.takeRight(1)
    // A J08 part changed, and its job completion rewritten to match: J08 alone passes, but the run
    // completion names the original completion's SHA-256.
    val consistent = copyRun("pub-consistent", edit = { case `pairsPart` => tamperedPart })
    val completion = JobCompletionCodec
      .parse(
        new String(Files.readAllBytes(consistent.resolve(pairsManifest)), StandardCharsets.UTF_8)
      )
      .getOrElse(fail("unreadable J08 completion"))
    val changed = consistent.resolve(pairsPart)
    val rel = consistent.resolve(out(j08, "")).relativize(changed).toString
    val newBytes = Files.readAllBytes(changed)
    val rewritten = completion.copy(files = completion.files.map { f =>
      if (f.path == rel)
        PublishedFile(f.path, newBytes.length.toLong, "sha256:" + sha256Hex(newBytes))
      else f
    })
    Files.write(
      consistent.resolve(pairsManifest),
      JobCompletionCodec.render(rewritten).getBytes(StandardCharsets.UTF_8)
    )
    // Control, computed here and not by the gate: J08's own files all match the rewritten
    // completion, so only the run completion disagrees with this state.
    assertResult(Vector.empty)(j08JobLevelProblems(j08Output(consistent)))
    // Amendment 4: a consumer rejects pair output unless the matching run completion is
    // finalized. The public job-level entry point is no exception.
    assertResult(PublicationRefusal.CompletionMismatch)(refusal(open(consistent, j08)))

    val cases
        : Vector[(String, Either[PublicationRefused, PublishedOutput], Set[PublicationRefusal])] =
      Vector(
        (
          "pair files and _SUCCESS, no run completion",
          openPairs(copyRun("pub-norun", skip = _ == runCompletion)),
          Set(PublicationRefusal.MissingRunCompletion)
        ),
        (
          "run completion only under a temporary name", {
            val c = copyRun("pub-tmprun", skip = _ == runCompletion)
            Files.copy(base.runDir.resolve(runCompletion), c.resolve(runCompletion + ".tmp"))
            Files.copy(
              base.runDir.resolve(runCompletion),
              c.resolve("." + runCompletion + ".partial")
            )
            openPairs(c)
          },
          Set(PublicationRefusal.MissingRunCompletion)
        ),
        (
          "malformed run completion",
          openPairs(
            copyRun("pub-badrun", edit = { case `runCompletion` => b => b.take(b.length / 2) })
          ),
          Set(PublicationRefusal.MalformedRunCompletion)
        ),
        (
          "another run's completion",
          openPairs(
            copyRun(
              "pub-otherrun",
              edit = { case `runCompletion` =>
                _ => Files.readAllBytes(other.runDir.resolve(runCompletion))
              }
            )
          ),
          Set(PublicationRefusal.CompletionMismatch, PublicationRefusal.WrongRunId)
        ),
        (
          "J08 changed with a matching job completion",
          openPairs(consistent),
          Set(PublicationRefusal.CompletionMismatch)
        ),
        (
          "J08 part changed",
          openPairs(copyRun("pub-pairpart", edit = { case `pairsPart` => tamperedPart })),
          Set(PublicationRefusal.WrongSize)
        ),
        (
          "J08 _SUCCESS missing",
          openPairs(copyRun("pub-pairsuccess", skip = _ == out(j08, "_SUCCESS"))),
          Set(PublicationRefusal.MissingSuccess)
        ),
        (
          "asked for another run ID",
          openPairs(copyRun("pub-pairrunid"), runId = other.runId),
          Set(PublicationRefusal.WrongRunId, PublicationRefusal.CompletionMismatch)
        )
      )
    cases.foreach { case (name, gate, _) =>
      measure(s"publication pairs case=$name gate=${gate.left.map(_.reason.wire)}")
    }
    cases.foreach { case (name, gate, expected) =>
      val reason = refusal(gate)
      assert(expected(reason), s"$name: $reason not in $expected")
    }
  }

  // ---- F1: J08 published, run not finalized ------------------------------------------------------

  private def objectFields(v: WireValue): Map[String, WireValue] = v match {
    case WireValue.WObject(fields) => fields.toMap
    case other                     => fail(s"not an object: $other")
  }

  /** Design section 7 rules 1 to 3 for J08's output, checked by hand from the files: `_SUCCESS`, a
    * `job-completion.json` naming this job, run and snapshot, every listed file with its size and
    * SHA-256, and no unlisted file other than hidden checksum sidecars. Empty means J08 alone is
    * published.
    */
  private def j08JobLevelProblems(output: Path, runId: RunId = base.runId): Vector[String] = {
    val problems = Vector.newBuilder[String]
    if (!Files.isRegularFile(output.resolve(PublicationLayout.SuccessMarker)))
      problems += "no _SUCCESS"
    val manifestFile = output.resolve(PublicationLayout.JobCompletionFile)
    if (!Files.isRegularFile(manifestFile)) problems += "no job-completion.json"
    else {
      val m = jsonFile(manifestFile)
      if (!str(m, "job").contains(j08)) problems += s"job ${str(m, "job")}"
      if (!str(m, "runId").contains(runId.value)) problems += s"runId ${str(m, "runId")}"
      if (!str(m, "snapshot").contains(base.snapshot)) problems += s"snapshot ${str(m, "snapshot")}"
      val listed = m.get("files") match {
        case Some(WireValue.WArray(items)) => items.map(objectFields)
        case other                         => problems += s"files $other"; Vector.empty
      }
      if (
        !listed.exists(f => str(f, "path").exists(_.startsWith(PairOutputs.Pairs.directory + "/")))
      )
        problems += "no pair file listed"
      listed.foreach { f =>
        val path = str(f, "path").getOrElse("")
        val file = output.resolve(path)
        if (!Files.isRegularFile(file)) problems += s"missing $path"
        else {
          val bytes = Files.readAllBytes(file)
          if (!num(f, "bytes").contains(bytes.length.toLong)) problems += s"size $path"
          if (!str(f, "sha256").contains("sha256:" + sha256Hex(bytes))) problems += s"hash $path"
        }
      }
      val names = listed.flatMap(str(_, "path")).toSet +
        PublicationLayout.SuccessMarker + PublicationLayout.JobCompletionFile
      regularFiles(output)
        .map(output.relativize(_).toString)
        .filterNot(rel => rel.split('/').last.startsWith("."))
        .filterNot(names)
        .foreach(rel => problems += s"unlisted $rel")
    }
    problems.result()
  }

  private def j08Output(runDir: Path): Path =
    runDir.resolve(j08).resolve(PublicationLayout.OutputDirName)

  /** The run completion's JSON, with its `jobs` entries passed through `edit`. */
  private def editJobs(
      edit: Vector[Map[String, WireValue]] => Vector[Map[String, WireValue]]
  ): Array[Byte] => Array[Byte] = { bytes =>
    val fields = jsonObject(new String(bytes, StandardCharsets.UTF_8))
    val jobs = fields.get("jobs") match {
      case Some(WireValue.WArray(items)) => items.map(objectFields)
      case other                         => fail(s"no jobs array: $other")
    }
    val original = WireJson.parse(new String(bytes, StandardCharsets.UTF_8)) match {
      case Right(WireValue.WObject(ordered)) => ordered
      case other                             => fail(s"not an object: $other")
    }
    val newJobs = WireValue.WArray(edit(jobs).map(j => WireValue.WObject(j.toVector.sortBy(_._1))))
    val rebuilt = WireValue.WObject(original.map { case (k, v) =>
      if (k == "jobs") k -> newJobs else k -> v
    })
    WireJson.render(rebuilt).getBytes(StandardCharsets.UTF_8)
  }

  test("J08 published, run not finalized: every public gate entry point refuses the pairs") {
    val runCompletion = PublicationLayout.RunCompletionFile
    val isJ08: Map[String, WireValue] => Boolean = j => str(j, "job").contains(j08)
    val otherHash = WireValue.WString("sha256:" + ("0" * 64))
    val states: Vector[(String, Path)] = Vector(
      "run completion absent" -> copyRun("pub-f1-absent", skip = _ == runCompletion),
      "run completion names another J08 completion" -> copyRun(
        "pub-f1-otherhash",
        edit = { case `runCompletion` =>
          editJobs(_.map(j => if (isJ08(j)) j.updated("completionSha256", otherHash) else j))
        }
      ),
      "run completion does not list J08" -> copyRun(
        "pub-f1-nolisting",
        edit = { case `runCompletion` => editJobs(_.filterNot(isJ08)) }
      )
    )
    // The control: in the base run, the same rules and the same checks accept the pairs.
    assertResult(Vector.empty)(j08JobLevelProblems(j08Output(base.runDir)))
    assert(open(base.runDir, j08).isRight && openPairs(base.runDir).isRight)

    // J08's output alone, copied out of any run directory: complete on its own, with no run.
    val exported = freshWorkDir("pub-f1-exported").resolve("exported-pairs")
    regularFiles(j08Output(base.runDir)).foreach { file =>
      val target = exported.resolve(j08Output(base.runDir).relativize(file).toString)
      Files.createDirectories(target.getParent)
      Files.write(target, Files.readAllBytes(file))
    }
    val exportedGate =
      PublicationGate.open(localFs, hadoopPath(exported), j08, base.runId, base.snapshot)

    val observed = states.map { case (name, runDir) =>
      (name, j08JobLevelProblems(j08Output(runDir)), open(runDir, j08), openPairs(runDir))
    }
    observed.foreach { case (name, problems, o, p) =>
      measure(
        s"publication f1 case=$name j08Problems=$problems open=${o.left.map(_.reason.wire)} openPairs=${p.left.map(_.reason.wire)}"
      )
    }
    measure(
      s"publication f1 case=J08 output outside a run open=${exportedGate.left.map(_.reason.wire)}"
    )
    observed.foreach { case (name, problems, o, p) =>
      withClue(name + ": ") {
        assertResult(Vector.empty, "the state is not J08-published")(problems)
        assert(o.isLeft, "PublicationGate.open accepted pairs of a run that was not finalized")
        assert(p.isLeft, "PublicationGate.openPairs accepted pairs of a run that was not finalized")
      }
    }
    assertResult(Vector.empty)(j08JobLevelProblems(exported))
    assert(exportedGate.isLeft, "PublicationGate.open accepted J08 output with no run around it")
  }

  test(
    "a real run whose finalization cannot complete after J08: no entry point accepts its pairs"
  ) {
    // A non-empty directory where run-completion.json must go, made before J08 is submitted. An
    // atomic rename cannot replace it, so the run cannot finalize.
    val (root, input) = stage("pub-f1-real", "input.xml", doc)
    val params = paramsFor(root, input)
    val runDir =
      root
        .resolve("runs")
        .resolve("snapshot=" + params.snapshot)
        .resolve("run=" + params.runId.value)
    val blocker = runDir.resolve(PublicationLayout.RunCompletionFile)
    val seams = AdversarialSeams.forJob(
      j08,
      customize = _ => Files.createDirectories(blocker.resolve("adversarial-blocker"))
    )
    val r = runParams(root, params, seams)
    val problems = j08JobLevelProblems(j08Output(r.runDir), r.runId)
    val o = PublicationGate.open(
      localFs,
      PublicationLayout.outputOf(hadoopPath(r.runDir), j08),
      j08,
      r.runId,
      r.snapshot
    )
    val p = publishedPairs(r)
    measure(
      s"publication f1 real outcome=${r.outcome.wire} detail=${r.result.detail} j08Problems=$problems " +
        s"open=${o.left.map(_.reason.wire)} openPairs=${p.left.map(_.reason.wire)}"
    )
    assert(Files.isDirectory(blocker), "the blocker was replaced")
    assert(r.outcome != RunOutcome.Succeeded, r.describe)
    assert(r.outcome.exitCode != 0)
    assert(!r.result.pairsPublished)
    assert(o.isLeft, "PublicationGate.open accepted pairs of a run that was not finalized")
    assert(p.isLeft, "PublicationGate.openPairs accepted pairs of a run that was not finalized")
    // Whether the driver published J08 before it tried to finalize is its own choice. When it did,
    // this is exactly the F1 state; when not, the refusals above still hold.
    assume(problems.isEmpty, s"J08 was not published in this run: $problems")
  }

  // ---- real failed runs that keep physical pair files ------------------------------------------

  private def assertFailedWithPhysicalPairs(r: Run): Unit = {
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    val physical = physicalLines(r, j08, PairOutputs.Pairs.directory)
    measure(
      s"publication failed-run detail=${r.result.detail} physicalPairLines=${physical.size} " +
        s"success=${Files.exists(r.outputDir(j08).resolve("_SUCCESS"))} " +
        s"j08Gate=${publishedOutput(r, j08).left.map(_.reason.wire)} pairsGate=${publishedPairs(r).left.map(_.reason.wire)}"
    )
    // Hand count: 3 + 1 pairs. The files are really there, so the refusal below is not vacuous.
    assertResult(4)(physical.size)
    assert(!r.result.pairsPublished)
    assert(!Files.exists(r.runDir.resolve(PublicationLayout.RunCompletionFile)))
    assert(publishedPairs(r).isLeft, "a downstream reader accepted pairs of a failed run")
  }

  test("a run that fails its pair invariant after J08 wrote its files: pairs refused") {
    val seams = AdversarialSeams.forJob(
      j08,
      control = inner => new CounterSkewControl(inner, DblpCounters.EmittedPair, -1L)
    )
    assertFailedWithPhysicalPairs(runBytes("pub-skew", doc, seams = seams))
  }

  test("a J08 that wrote its files and then reported failure: pairs refused") {
    val seams = AdversarialSeams.forJob(j08, control = inner => new ReportsFailureControl(inner))
    assertFailedWithPhysicalPairs(runBytes("pub-j08fail", doc, seams = seams))
  }

  test(
    "a J07 that wrote its files and then reported failure: J07 and pairs refused, J08 never runs"
  ) {
    val seams =
      AdversarialSeams.forJob(JobNames.Team, control = inner => new ReportsFailureControl(inner))
    val r = runBytes("pub-j07fail", doc, seams = seams)
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assert(!r.result.jobs.exists(_.job == j08))
    assert(publishedOutput(r, JobNames.Team).isLeft)
    assert(publishedPairs(r).isLeft)
  }
}
