package scholarchain.evaluation

import java.nio.charset.StandardCharsets
import java.nio.file.{
  FileAlreadyExistsException,
  Files,
  LinkOption,
  Path,
  Paths,
  StandardCopyOption,
  StandardOpenOption
}

import scholarchain.domain.{ResolutionArtifact, ResolutionRunCompletion}

/** What one invocation of `evaluate` or `synthetic-files` ended with.
  *
  *   - `status`: 0 completed and published, 1 refused (before or after reservation, or a
  *     publication refusal), 3 a technical failure;
  *   - `refusals`: every refusal, with its private detail; only the codes reach the console;
  *   - `attempt`: the reserved attempt number, when one was reserved;
  *   - `reportFiles`: the published report files with their SHA-256s.
  */
final case class RunOutcome(
    status: Int,
    refusals: Vector[Refusal],
    errorCode: Option[String],
    attempt: Option[Int],
    step: Option[String],
    labelsRead: Boolean,
    result: Option[EvaluationResult],
    reportFiles: Vector[(String, String)]
) {
  def codes: Vector[(String, Int)] = Refusal.counts(refusals)
  def details: Vector[String] = refusals.map(_.detail)
  def completed: Boolean = status == 0
}

/** The EV R7 §11 sequence for both file modes, and the in-memory synthetic run.
  *
  * Order (EV R7 §5 "The path checks" and §11 E2 to E7): the path checks in three parts (locations;
  * the lock on `attempts.jsonl`, through one channel held for the whole attempt; contents under the
  * lock), then the reservation (`attempt-NNN`, a torn-tail termination, the `reserved` event), then
  * the freeze manifest, the authorization against it with its held-out label, and the freeze
  * manifest against the runs of every set (E2), then every other label-free check of every set and
  * the report-location check (E3), then each return file read once, hashed and logged in an
  * `opened` event before any field is parsed (E4), then the join, the metrics and the private
  * outputs (E5 to E7), the `end` event, the reports from the read-back log into
  * `attempt-NNN/report/`, and the publication through a fresh staging directory and one atomic
  * rename. A refusal before the reservation is printed on the console only (EV §5 item 5).
  *
  * '''Residual (review 605 finding 9).''' This tool runs no Git. It does not verify that the freeze
  * manifest's `code.commit` is HEAD, that the `modules/core`, `modules/hadoop` and
  * `modules/entity-resolution` trees are clean, or that the freeze manifest is committed; it checks
  * the hashes of the pinned files in the working tree only. The orchestrator verifies those three
  * facts at E2, before it runs `evaluate`.
  */
object Runner {

  val ReportMarkdown = "er-evaluation-report.md"
  val ReportJson = "er-evaluation-report.json"
  val ReportSubdir = "report"
  val StagingPrefix = "er-eval-staging-"

  private[evaluation] def entriesFor(
      session: EvaluationSession,
      set: String,
      bytes: Array[Byte],
      auth: Authorization,
      pin: SetPin,
      binding: RunBinding
  ): Either[Vector[String], PackageEntries] = {
    val inputs = auth.sets.find(_.set == set)
    if (!inputs.exists(_.packageEntriesSha256 == Digests.sha256Hex(bytes)))
      Left(Vector("set " + set + ": the package entries are not the ones the authorization cites"))
    else
      PackageEntries.parse(bytes, set).flatMap { pe =>
        val p = Vector.newBuilder[String]
        if (pe.set != set) p += "set " + set + ": package entries name another set"
        if (pe.membershipSha256 != pin.membershipSha256)
          p += "set " + set + ": membership digest differs from the freeze manifest"
        if (
          pe.baseRunId.exists(_ != binding.baseRunId) ||
          pe.baseCompletionSha256.exists(_ != binding.baseCompletionSha256)
        )
          p += "set " + set + ": base run differs from the freeze manifest"
        // EV §1.1 (review 629 N13): the 24 have 24 distinct K values.
        if (
          session.mode == Mode.Evaluate && set == session.realConstants.setFourE &&
          pe.entries.size != 24
        )
          p += "set " + set + ": the 4e package must hold exactly 24 entries"
        val found = p.result()
        if (found.nonEmpty) Left(found) else Right(pe)
      }
  }

  private def expectation(set: String, b: RunBinding): DecisionRunExpectation =
    DecisionRunExpectation(set, b.baseRunId, b.baseCompletionSha256, b.dcSha256)

  private def decisionFilesPinned(set: String, run: DecisionRun, b: RunBinding): Vector[String] = {
    val listed =
      run.dc.files.map(f => FilePin(f.path, Digests.plain(f.sha256).getOrElse(""))).sortBy(_.path)
    if (listed != b.decisionFiles.sortBy(_.path))
      Vector("set " + set + ": decision files differ from the freeze manifest")
    else Vector.empty
  }

  private def unit(p: Vector[String]): Either[Vector[String], Unit] =
    if (p.nonEmpty) Left(p) else Right(())

  private def coded[A](code: String)(e: Either[Vector[String], A]): Either[Vector[Refusal], A] =
    e.left.map(Refusal.tag(code, _))

  /** Synthetic-label test mode (EV §11 step 9), in memory, on the built-in SYN- fixtures. */
  def synthetic(
      input: SyntheticInput = SyntheticFixtures.build()
  ): Either[Vector[Refusal], EvaluationResult] =
    syntheticIn(new EvaluationSession(Mode.Synthetic), input)

  private[evaluation] def syntheticIn(
      session: EvaluationSession,
      input: SyntheticInput
  ): Either[Vector[Refusal], EvaluationResult] =
    if (session.mode != Mode.Synthetic)
      Left(Vector(Refusal(Codes.Usage, "the in-memory run is synthetic only")))
    else
      for {
        freeze <- session.acceptFreeze(input.freezeBytes, _ => Vector.empty)
        auth <- session.acceptAuthorization(input.authorization)
        pin <- freeze
          .set(input.set)
          .toRight(Vector(Refusal(Codes.SetNotInFreeze, "the synthetic set is not in the freeze")))
        binding <- pin.binding.toRight(
          Vector(Refusal(Codes.SetNotInFreeze, "the synthetic set has no run binding"))
        )
        run <- coded(Codes.DecisionRunInvalid)(
          DecisionRuns.load(
            Mode.Synthetic,
            expectation(input.set, binding),
            input.dcBytes,
            path => input.files.get(path).toRight("not in the synthetic run")
          )
        )
        _ <- coded(Codes.DecisionFilesMismatch)(unit(decisionFilesPinned(input.set, run, binding)))
        _ <- coded(Codes.J11Invalid)(
          J11Completion.check(
            Mode.Synthetic,
            input.rrcBytes,
            binding.j11CompletionSha256,
            run.dc.runId.value
          )
        )
        entries <- coded(Codes.PackageEntriesInvalid)(
          entriesFor(session, input.set, input.entriesBytes, auth, pin, binding)
        )
        prepared <- PreLabel.prepare(input.set, entries, run, Some(input.resolutions), None)
        ret <- session.readLabels(input.set, input.returnBytes, entries.membership, entries.cards)
        result <- Evaluation.evaluateSet(prepared, ret)
      } yield EvaluationResult(
        Mode.Synthetic,
        session.freezeSha256.get,
        freeze,
        Vector(result),
        Evaluation.pooled(Vector(result)),
        Vector.empty
      )

  private def readFile(p: Path, what: String): Either[Vector[String], Array[Byte]] =
    if (!p.isAbsolute) Left(Vector(what + " must be an absolute path"))
    else if (!Files.isRegularFile(p)) Left(Vector(what + " is not a regular file"))
    else Right(Files.readAllBytes(p))

  /** The J11 inputs of one set: the completion, then its MEMBERSHIP files, each checked against the
    * completion's size and SHA-256.
    */
  private def j11(
      mode: Mode,
      set: String,
      dir: Path,
      binding: RunBinding,
      decisionRunId: String
  ): Either[Vector[String], Map[String, MentionResolution]] =
    if (!dir.isAbsolute) Left(Vector("set " + set + ": the J11 run directory must be absolute"))
    else {
      val canonical = PathGuard.canonical(dir)
      readFile(
        canonical.resolve(ResolutionRunCompletion.FileName),
        "set " + set + " J11 completion"
      )
        .flatMap(b => J11Completion.check(mode, b, binding.j11CompletionSha256, decisionRunId))
        .flatMap { rrc =>
          val files =
            rrc.artifacts.filter(_.artifact == ResolutionArtifact.Membership).flatMap(_.files)
          val reader = DecisionRuns.listedReader(canonical)
          val lines = files.map { f =>
            reader(f.path).left
              .map(m => Vector("set " + set + " J11 " + f.path + ": " + m))
              .flatMap { bytes =>
                if (
                  bytes.length.toLong != f.bytes ||
                  Some(Digests.sha256Hex(bytes)) != Digests.plain(f.sha256)
                )
                  Left(Vector("set " + set + " J11 " + f.path + ": size or SHA-256 differs"))
                else Lines.split(bytes).left.map(m => Vector(m))
              }
          }
          val bad = lines.collect { case Left(m) => m }.flatten
          if (bad.nonEmpty) Left(bad)
          else
            ClusterLevel
              .membershipLines(lines.collect { case Right(l) => l }.flatten)
              .flatMap(ClusterLevel.fromMemberships)
        }
    }

  private def runTimes(set: String, dir: Path, binding: RunBinding) = {
    val outcome = PathGuard.canonical(dir).resolve("run-outcome.json")
    if (!Files.isRegularFile(outcome, LinkOption.NOFOLLOW_LINKS))
      Left(Vector("set " + set + ": no run-outcome.json"))
    else {
      val bytes = Files.readAllBytes(outcome)
      if (Digests.sha256Hex(bytes) != binding.runOutcomeSha256)
        Left(Vector("set " + set + ": run-outcome.json differs from the freeze manifest"))
      else RunOutcomeTimes.read(bytes).left.map(Vector(_))
    }
  }

  /** The runs of one set, verified against the freeze manifest. */
  private final case class VerifiedRuns(
      inputs: SetInputs,
      pin: SetPin,
      binding: RunBinding,
      run: DecisionRun,
      times: (String, String),
      resolutions: Map[String, MentionResolution]
  )

  /** EV R7 §11 E2, "It then verifies the freeze manifest against the files and runs, and refuses on
    * any difference" (order 681 item 5; record 682 R7-F1): the set's pin, the decision run with its
    * Dc SHA-256 and evidence class, the decision-file SHA-256s, the J10 run-outcome SHA-256 and the
    * J11 completion SHA-256 with its MEMBERSHIP files. Reads no package entry and no return file.
    */
  private def verifyRuns(
      session: EvaluationSession,
      s: SetInputs,
      freeze: FreezeManifest
  ): Either[Vector[Refusal], VerifiedRuns] = {
    val mode = session.mode
    for {
      pin <- freeze
        .set(s.set)
        .toRight(
          Vector(Refusal(Codes.SetNotInFreeze, "set " + s.set + " is not in the freeze manifest"))
        )
      binding <- pin.binding.toRight(
        Vector(
          Refusal(Codes.SetNotInFreeze, "set " + s.set + " is not evaluable in the freeze manifest")
        )
      )
      run <- coded(Codes.DecisionRunInvalid)(
        DecisionRuns.openDirectory(mode, expectation(s.set, binding), Paths.get(s.decisionRunDir))
      )
      _ <- coded(Codes.DecisionFilesMismatch)(unit(decisionFilesPinned(s.set, run, binding)))
      times <- coded(Codes.RunOutcomeInvalid)(runTimes(s.set, Paths.get(s.decisionRunDir), binding))
      resolutions <- coded(Codes.J11Invalid)(s.j11RunDir match {
        case None => Left(Vector("set " + s.set + ": the authorization names no J11 run (EV §1.3)"))
        case Some(d) => j11(mode, s.set, Paths.get(d), binding, run.dc.runId.value)
      })
    } yield VerifiedRuns(s, pin, binding, run, times, resolutions)
  }

  /** Every label-free step of one set (EV §11 E3) on its verified runs: the package entries, the
    * join to the decisions, the sensitivity self-check and the J11 class coverage.
    */
  private def prepareSet(
      session: EvaluationSession,
      v: VerifiedRuns,
      auth: Authorization
  ): Either[Vector[Refusal], PreparedSet] = {
    val s = v.inputs
    for {
      entries <- coded(Codes.PackageEntriesInvalid)(
        readFile(Paths.get(s.packageEntries), "set " + s.set + " package entries")
          .flatMap(entriesFor(session, s.set, _, auth, v.pin, v.binding))
      )
      prepared <- PreLabel.prepare(s.set, entries, v.run, Some(v.resolutions), Some(v.times))
    } yield prepared
  }

  /** Evaluation mode (EV §11 E1 to E7), on the fixed constants of EV §1.1. Refuses unless an
    * explicit authorization record and a freeze manifest that it cites are given, and the
    * manifest's hashes hold on disk. See the residual statement above.
    */
  def evaluate(
      authorizationPath: Path,
      freezePath: Path,
      repoRoot: Path,
      reportDir: Path
  ): RunOutcome =
    fromFiles(
      new EvaluationSession(Mode.Evaluate),
      authorizationPath,
      freezePath,
      repoRoot,
      reportDir
    )

  /** Synthetic-label test mode from files on disk (the `synthetic-files` command): the same
    * sequence as `evaluate`, under the synthetic evidence-class rules (SYNTHETIC runs, SYN- sets
    * and return files inside a synthetic tree only, EV §1.3), so it can never read a real run.
    */
  def syntheticFromFiles(
      authorizationPath: Path,
      freezePath: Path,
      repoRoot: Path,
      reportDir: Path
  ): RunOutcome =
    fromFiles(
      new EvaluationSession(Mode.Synthetic),
      authorizationPath,
      freezePath,
      repoRoot,
      reportDir
    )

  /** A refusal before an attempt number is reserved: console only (EV §5 item 5). */
  private def before(refusals: Vector[Refusal]): RunOutcome =
    RunOutcome(1, refusals, None, None, None, false, None, Vector.empty)

  private def before(code: String, detail: String): RunOutcome =
    before(Vector(Refusal(code, detail)))

  private[evaluation] def fromFiles(
      session: EvaluationSession,
      authorizationPath: Path,
      freezePath: Path,
      repoRoot: Path,
      reportDir: Path,
      faults: AttemptFaults = AttemptFaults.None
  ): RunOutcome = {
    val mode = session.mode
    val notAbsolute = Vector(
      authorizationPath -> "--authorization",
      freezePath -> "--freeze",
      repoRoot -> "--repo-root",
      reportDir -> "--report-dir"
    ).collect { case (p, flag) if !p.isAbsolute => flag + " must be an absolute path" }
    if (notAbsolute.nonEmpty) before(Refusal.tag(Codes.ArgumentPathNotAbsolute, notAbsolute))
    else
      readFile(authorizationPath, "the authorization record") match {
        case Left(m)          => before(Refusal.tag(Codes.AuthorizationUnreadable, m))
        case Right(authBytes) =>
          Authorization.parse(authBytes) match {
            case Left(m)     => before(Refusal.tag(Codes.AuthorizationInvalid, m))
            case Right(auth) =>
              PathGuard.locations(mode, auth, repoRoot, reportDir) match {
                case Left(r)     => before(r)
                case Right(locs) =>
                  val authSha = Digests.sha256Hex(authBytes)
                  AttemptLog.acquire(locs.privateDir, faults) match {
                    case Left(code) => before(code, "the path checks, part 2 (the lock)")
                    case Right(log) =>
                      try
                        AttemptLog.checkContents(
                          locs.privateDir,
                          log,
                          authSha,
                          auth.freezeManifestSha256
                        ) match {
                          case Left(codes) =>
                            before(codes.map(Refusal(_, "the path checks, part 3 (contents)")))
                          case Right(contents) =>
                            AttemptLog.reserveNumber(locs.privateDir, contents, faults) match {
                              case Left(code)    => before(code, "the reservation")
                              case Right(number) =>
                                new Attempt(
                                  session,
                                  auth,
                                  authSha,
                                  locs,
                                  log,
                                  contents,
                                  number,
                                  freezePath,
                                  repoRoot,
                                  faults
                                ).run()
                            }
                        }
                      finally log.close()
                  }
              }
          }
      }
  }

  /** One reserved attempt, under the lock, through the log's one channel. */
  private final class Attempt(
      session: EvaluationSession,
      auth: Authorization,
      authSha: String,
      locs: Locations,
      log: LogChannel,
      contents: AttemptLog.Contents,
      number: Int,
      freezePath: Path,
      repoRoot: Path,
      faults: AttemptFaults
  ) {
    private val mode = session.mode
    private val dirName = AttemptLog.dirName(number)
    private val attemptDir = locs.privateDir.resolve(dirName)
    private var step = "E2"
    private var labelsRead = false
    // True once the `end` event is appended: a later failure (publication steps 3 to 5) appends
    // nothing more, and the attempt stays "completed, not published" (EV R7 §5 "Publication").
    private var ended = false
    private val written = scala.collection.mutable.ArrayBuffer.empty[(String, String)]

    private def common() =
      AttemptLog.Common(number, UtcNow(), authSha, auth.freezeManifestSha256)

    private def track(nameSha: (String, String)): Unit =
      written += ((dirName + "/" + nameSha._1, nameSha._2))

    private def outcome(
        status: Int,
        refusals: Vector[Refusal],
        error: Option[String],
        result: Option[EvaluationResult] = None,
        files: Vector[(String, String)] = Vector.empty
    ) = RunOutcome(status, refusals, error, Some(number), Some(step), labelsRead, result, files)

    def run(): RunOutcome =
      try {
        AttemptLog.appendReserved(log, contents, common(), mode)
        sequence()
      } catch {
        case _: AppendFailed =>
          // EV R7 §5: a failed append ends the attempt at once, with no further append.
          outcome(3, Vector.empty, Some(Codes.ErrorLogAppend))
        case t: Throwable if ended =>
          outcome(3, Vector.empty, Some(Codes.ofThrowable(t)))
        case t: Throwable =>
          val code = Codes.ofThrowable(t)
          try {
            log.append(
              AttemptLog.Kinds.End,
              AttemptLog.encode(
                AttemptLog.End(
                  common(),
                  AttemptLog.Outcomes.Failed,
                  step,
                  labelsRead,
                  Vector.empty,
                  Some(code),
                  written.toVector
                )
              )
            )
            outcome(3, Vector.empty, Some(code))
          } catch {
            case _: AppendFailed => outcome(3, Vector.empty, Some(Codes.ErrorLogAppend))
          }
      }

    /** A refusal after the reservation: the private refusal list, then the `end` event. */
    private def refuse(refusals: Vector[Refusal]): RunOutcome = {
      PrivateOutputs.write(
        attemptDir,
        Vector(
          PrivateOutputs.RefusalFile -> PrivateOutputs.refusalLines(
            refusals.map(r => r.code + ": " + r.detail)
          )
        ),
        faults,
        track
      )
      log.append(
        AttemptLog.Kinds.End,
        AttemptLog.encode(
          AttemptLog.End(
            common(),
            AttemptLog.Outcomes.Refused,
            step,
            labelsRead,
            Refusal.counts(refusals),
            None,
            written.toVector
          )
        )
      )
      outcome(1, refusals, None)
    }

    private def sequence(): RunOutcome = {
      // E2: the freeze manifest against the files, the authorization against it (with the
      // held-out label of order 681 item 1), then the freeze manifest against the runs of every
      // set (order 681 item 5), every difference of every set collected.
      val verified = for {
        bytes <- coded(Codes.FreezeUnreadable)(readFile(freezePath, "the freeze manifest"))
        freeze <- session.acceptFreeze(bytes, m => FreezeManifest.bindingProblems(m, repoRoot))
        _ <- session.acceptAuthorization(auth)
        runs <- {
          val each = auth.sets.map(verifyRuns(session, _, freeze))
          val problems = each.collect { case Left(r) => r }.flatten
          if (problems.nonEmpty) Left(problems) else Right(each.collect { case Right(v) => v })
        }
      } yield (freeze, runs)
      verified match {
        case Left(r)               => refuse(r)
        case Right((freeze, runs)) =>
          step = "E3"
          val prepared = runs.map(prepareSet(session, _, auth))
          val exists =
            if (Files.exists(locs.reportLocation, LinkOption.NOFOLLOW_LINKS))
              Vector(
                Refusal(
                  Codes.ReportLocationExists,
                  "something exists at the report location (EV §9: the first report stands)"
                )
              )
            else Vector.empty
          val pre = prepared.collect { case Left(r) => r }.flatten ++ exists
          if (pre.nonEmpty) refuse(pre)
          else labels(freeze, prepared.collect { case Right(p) => p })
      }
    }

    /** E4: each return file read once, hashed and logged before any field is parsed. Every file is
      * hashed before any is parsed, so a hash refusal reads no label at all.
      */
    private def labels(freeze: FreezeManifest, prepared: Vector[PreparedSet]): RunOutcome = {
      step = "E4"
      val read = prepared.map { p =>
        val inputs = auth.sets.find(_.set == p.set).get
        val path = locs.returnFiles.find(_._1 == p.set).get._2
        val bytes =
          try Some(Files.readAllBytes(path))
          catch { case _: java.io.IOException => None }
        val observed = bytes.map(Digests.sha256Hex)
        log.append(
          AttemptLog.Kinds.Opened,
          AttemptLog.encode(
            AttemptLog.Opened(
              common(),
              p.set,
              observed,
              inputs.returnFileSha256,
              observed.contains(inputs.returnFileSha256)
            )
          )
        )
        (p, bytes)
      }
      val unread = read.collect { case (p, None) =>
        Refusal(Codes.ReturnReadFailed, "set " + p.set + ": the return file could not be read")
      }
      val hashes = read.collect { case (p, Some(b)) => session.checkReturnHash(p.set, b) }
      val mismatches = hashes.collect { case Left(r) => r }.flatten
      if (unread.nonEmpty || mismatches.nonEmpty) refuse(unread ++ mismatches)
      else {
        val parsed = read.collect { case (p, Some(b)) =>
          labelsRead = true
          session.parseLabels(p.set, b, p.entries.membership, p.entries.cards).map(p -> _)
        }
        val problems = parsed.collect { case Left(r) => r }.flatten
        if (problems.nonEmpty) refuse(problems)
        else {
          step = "E5"
          val each = parsed.collect { case Right((p, v)) => Evaluation.evaluateSet(p, v) }
          val after = each.collect { case Left(r) => r }.flatten
          if (after.nonEmpty) refuse(after)
          else complete(freeze, each.collect { case Right(r) => r })
        }
      }
    }

    /** E7: private outputs, the `end` event, the reports from the read-back log, publication. */
    private def complete(freeze: FreezeManifest, results: Vector[SetResult]): RunOutcome = {
      step = "E7"
      PrivateOutputs.write(
        attemptDir,
        Vector(
          PrivateOutputs.ErrorFile -> PrivateOutputs.errorLines(results),
          PrivateOutputs.JoinedFile -> PrivateOutputs.joinedLines(results),
          PrivateOutputs.RefusalFile -> PrivateOutputs.refusalLines(results.flatMap(_.refusals))
        ),
        faults,
        track
      )
      log.append(
        AttemptLog.Kinds.End,
        AttemptLog.encode(
          AttemptLog.End(
            common(),
            AttemptLog.Outcomes.Completed,
            step,
            labelsRead,
            Vector.empty,
            None,
            written.toVector
          )
        )
      )
      ended = true
      // Publication step 3: the attempt list comes from the log, read back through its channel.
      val state = AttemptLog.parseLog(log.readAll())
      val dirs = AttemptLog.listDir(locs.privateDir).getOrElse(Vector.empty)
      val (attempts, torn) = AttemptLog.summarize(state, dirs, number)
      val result = EvaluationResult(
        mode,
        session.freezeSha256.get,
        freeze,
        results,
        Evaluation.pooled(results),
        written.toVector,
        Some(number),
        attempts,
        torn,
        // Order 681 item 1: the label fixed at E2, before any return file was opened.
        session.heldOutStatus
      )
      val reportDir = attemptDir.resolve(ReportSubdir)
      Files.createDirectory(reportDir)
      val files = Vector(
        ReportMarkdown -> Report.markdown(result),
        ReportJson -> Report.json(result)
      ).map { case (name, text) =>
        name -> AtomicFiles.write(reportDir, name, text.getBytes(StandardCharsets.UTF_8), faults)
      }
      files.foreach { case (n, h) => written += ((dirName + "/" + ReportSubdir + "/" + n, h)) }
      publish(result, reportDir, files)
    }

    /** Publication steps 4 and 5, and the staging removal of EV R7 §5. */
    private def publish(
        result: EvaluationResult,
        reportDir: Path,
        files: Vector[(String, String)]
    ): RunOutcome = {
      val target = locs.reportLocation
      val staging =
        target.getParent.resolve(StagingPrefix + authSha.take(16) + "-" + dirName)
      val created =
        try {
          Files.createDirectory(staging)
          true
        } catch { case _: FileAlreadyExistsException => false }
      if (!created)
        outcome(
          1,
          Vector(Refusal(Codes.PublicationStagingExists, "the staging name already exists")),
          None,
          Some(result)
        )
      else {
        val copied = scala.collection.mutable.ArrayBuffer.empty[String]
        var moved = false
        val published: Either[Refusal, Unit] =
          try {
            files.foreach { case (name, sha) =>
              // Review 680 I3: the name is recorded before the copy is written, so a partial
              // copy is removed with the staging directory.
              copied += name
              faults.beforeWrite("staging/" + name)
              val bytes = Files.readAllBytes(reportDir.resolve(name))
              Files.write(
                staging.resolve(name),
                bytes,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE
              )
              if (Digests.sha256Hex(Files.readAllBytes(staging.resolve(name))) != sha)
                throw new java.io.IOException("copy differs")
            }
            val listed = {
              val s = Files.list(staging)
              try s.toArray.toVector.map(_.asInstanceOf[Path])
              finally s.close()
            }
            val expected = files.toMap
            val sameSet = listed.size == expected.size && listed.forall { p =>
              val n = p.getFileName.toString
              expected.contains(n) && Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS) &&
              Digests.sha256Hex(Files.readAllBytes(p)) == expected(n)
            }
            if (!sameSet)
              Left(Refusal(Codes.PublicationFileSet, "the staging directory's file set differs"))
            else if (Files.exists(target, LinkOption.NOFOLLOW_LINKS))
              Left(Refusal(Codes.PublicationReportExists, "the report location now exists"))
            else {
              Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE)
              moved = true
              Right(())
            }
          } catch {
            case t: Throwable =>
              Left(Refusal(Codes.ErrorPublication, "publication failed: " + t.getClass.getName))
          }
        val removal = if (moved) None else removeStaging(staging, copied.toVector)
        published match {
          case Right(()) =>
            log.append(
              AttemptLog.Kinds.Published,
              AttemptLog.encode(AttemptLog.Published(common(), files))
            )
            outcome(0, Vector.empty, None, Some(result), files)
          case Left(r) =>
            // A publication error, or a refusal, plus any staging-removal error: every code is
            // printed, and the attempt stays "completed, not published".
            val isError = r.code == Codes.ErrorPublication
            val primary = if (isError) Some(r.code) else removal
            val listed =
              if (!isError) Vector(r)
              else removal.toVector.map(Refusal(_, "the staging directory was not fully removed"))
            outcome(if (primary.isDefined) 3 else 1, listed, primary, Some(result))
        }
      }
    }

    /** Removes only this attempt's staging directory: each copied file by name, then the directory,
      * never recursively. Stops at the first failure or any entry it did not copy, and returns an
      * error code then. A name recorded before its copy was written may be absent (review 680 I3).
      */
    private def removeStaging(staging: Path, copied: Vector[String]): Option[String] =
      try {
        val listed = {
          val s = Files.list(staging)
          try s.toArray.toVector.map(_.asInstanceOf[Path].getFileName.toString)
          finally s.close()
        }
        if (listed.exists(n => !copied.contains(n))) Some(Codes.ErrorStagingRemoval)
        else {
          copied.foreach(n => Files.deleteIfExists(staging.resolve(n)))
          Files.delete(staging)
          None
        }
      } catch { case _: Throwable => Some(Codes.ErrorStagingRemoval) }
  }

  /** The in-memory `synthetic` command's report: new files, each written atomically. */
  def writeReport(dir: Path, result: EvaluationResult): Vector[(String, String)] = {
    Files.createDirectories(dir)
    Vector(ReportMarkdown -> Report.markdown(result), ReportJson -> Report.json(result)).map {
      case (name, text) =>
        name -> AtomicFiles.write(
          dir,
          name,
          text.getBytes(StandardCharsets.UTF_8),
          AttemptFaults.None
        )
    }
  }
}

/** The command-line entry point. Main class: `scholarchain.evaluation.EvaluationCli` (stable; the
  * only main class of project `entityResolution`).
  *
  * {{{
  * help
  * synthetic [--report-dir <absolute dir> --gold-root <absolute dir>]
  * synthetic-fixture --dir <absolute dir, absent or empty>
  * synthetic-files --authorization <file> --freeze <file> --repo-root <dir> --report-dir <dir>
  * evaluate --authorization <file> --freeze <file> --repo-root <dir> --report-dir <dir>
  * check-freeze --freeze <file> --repo-root <dir>
  * }}}
  * Exit status: 0 done, 1 refused, 2 usage, 3 technical failure. The console carries refusal codes,
  * error codes and counts only (EV R7 §5 "Console output"). See `Runner` for the residual.
  */
object EvaluationCli {

  /** The tool revision marker (work order 5A-ER-EVAL-R8, record 771 C). The evaluator frozen by
    * `er-evaluation-freeze-v1` (2ccedbb5…, jar 72ed5638…) prints no marker; every revision after it
    * prints this one in its help text and in both reports, so a report from a successor revision
    * cannot be mistaken for the frozen one. Bump it with every successor revision.
    */
  val ToolRevision: String = "er-evaluation-tool-r8"

  val RevisionStatement: String =
    "Tool revision " + ToolRevision + " (work orders 5A-ER-EVAL-R8 and R8B, records 771 and " +
      "783): a successor " +
      "development revision. It is not the evaluator frozen by er-evaluation-freeze-v1 " +
      "(2ccedbb5), which prints no revision marker. A report under this revision needs its own " +
      "freeze manifest and authorization, and on the 200 evaluation pairs it is not held-out " +
      "(EV section 9)."

  val Usage: String =
    "usage: help\n" +
      "       synthetic [--report-dir <abs dir> --gold-root <abs dir>]\n" +
      "       synthetic-fixture --dir <abs dir, absent or empty>\n" +
      "       synthetic-files --authorization <abs file> --freeze <abs file> --repo-root <abs dir> --report-dir <abs report location>\n" +
      "       evaluate --authorization <abs file> --freeze <abs file> --repo-root <abs dir> --report-dir <abs report location>\n" +
      "       check-freeze --freeze <abs file> --repo-root <abs dir>"

  val Residual: String =
    "Residual (review 605 finding 9): this tool runs no Git. It does not verify that the freeze " +
      "manifest's code.commit is HEAD, that the modules/core, modules/hadoop and " +
      "modules/entity-resolution trees are clean, or that the freeze manifest is committed; it " +
      "checks the hashes of the pinned files in the working tree only. The orchestrator verifies " +
      "those three facts at E2, before running evaluate."

  val Attempts: String =
    "Attempts (human order 609 section 4; EV R7 section 5): evaluate and synthetic-files may be " +
      "retried under the same authorization and frozen inputs after a refusal or a technical " +
      "failure. One attempt runs at a time per private output directory: a second invocation " +
      "that cannot take the lock on attempts.jsonl refuses. Each attempt that passes the path " +
      "checks reserves attempt-NNN and logs reserved, opened, end and published events in " +
      "attempts.jsonl; a refusal before the reservation is printed on the console only. " +
      "--report-dir must name the authorization's report location, which must not exist: a " +
      "completed attempt publishes its two reports there by one atomic rename of a staging " +
      "directory named er-eval-staging-<16 hex>-attempt-NNN in the location's parent."

  val ConsoleResidual: String =
    "Console (EV R7 section 5): every path prints refusal codes, error codes and counts only. " +
      "Residual: output written by the Java runtime itself outside this tool's code, such as a " +
      "fatal virtual-machine error report, is outside that rule."

  val HeldOut: String =
    "Held-out label (EV R7 section 9; order 681): an evaluate authorization must carry " +
      "heldOutResultFreezeSha256 (null when no report has been published on these 200 pairs, " +
      "otherwise the freeze-manifest SHA-256 of the first published report) and " +
      "labelsSeenDuringTuning (a JSON boolean). The report is labeled held-out only when the " +
      "first is null and the second false; it is refused at E2 when the first equals this " +
      "freeze manifest. This revision also refuses at E2 (" + Codes.HeldOutAlreadyPublished +
      ") an authorization whose first member is null when the freeze manifest pins the EV " +
      "section 1.1 set b2 or 4e: their held-out report was published under freeze 2ccedbb5 " +
      "(record 766), so a report from this revision on them is never held-out."

  val SyntheticTreeResidual: String =
    "Synthetic-tree residual (review 680 I2): synthetic-files opens a return file only inside a " +
      "synthetic tree, which is the parent directory of --repo-root holding the marker file " +
      PathGuard.SyntheticTreeMarker + ". That anchor depends on the caller's --repo-root and on " +
      "the marker file, which this tool cannot tell from a marker that someone else wrote. The " +
      "backstops are the return-file SHA-256 the authorization names and the check of every " +
      "candidate ID against the membership before any label field is read."

  val ExitStatus: String = "Exit status: 0 done, 1 refused, 2 usage, 3 technical failure."

  val Help: String =
    Vector(
      RevisionStatement,
      Usage,
      Residual,
      Attempts,
      HeldOut,
      SyntheticTreeResidual,
      ConsoleResidual,
      ExitStatus
    )
      .mkString("\n\n")

  def options(args: Vector[String]): Either[String, Map[String, String]] =
    if (args.size % 2 != 0) Left(Help)
    else {
      val pairs = args.grouped(2).map(v => v(0) -> v(1)).toVector
      if (pairs.exists(!_._1.startsWith("--")) || pairs.map(_._1).distinct.size != pairs.size)
        Left(Help)
      else Right(pairs.toMap)
    }

  private val RunKeys = Set("--authorization", "--freeze", "--repo-root", "--report-dir")

  /** The console form of an outcome: codes and counts only. */
  def console(o: RunOutcome): (Int, String, String) =
    if (o.status == 0)
      (
        0,
        (o.reportFiles.map { case (n, s) => n + " " + s } ++
          o.attempt.map(n => "attempt " + n + " COMPLETED")).mkString("\n"),
        ""
      )
    else {
      val head = if (o.status == 3) "FAILED" else "REFUSED"
      val lines = o.codes.map { case (c, n) => c + " " + n } ++ o.errorCode.toVector
      val tail = o.attempt match {
        case None    => "no attempt reserved"
        case Some(n) =>
          "attempt " + n + " " + head + " at " + o.step.getOrElse("?") + "; labels read: " +
            o.labelsRead
      }
      (o.status, "", (head +: lines :+ tail).mkString("\n"))
    }

  private def fromFiles(
      o: Map[String, String],
      run: (Path, Path, Path, Path) => RunOutcome
  ): (Int, String, String) =
    if (o.keySet != RunKeys) (2, "", Help)
    else
      console(
        run(
          Paths.get(o("--authorization")),
          Paths.get(o("--freeze")),
          Paths.get(o("--repo-root")),
          Paths.get(o("--report-dir"))
        )
      )

  private def refusedLines(rs: Vector[Refusal]): String =
    ("REFUSED" +: Refusal.counts(rs).map { case (c, n) => c + " " + n }).mkString("\n")

  private def refusedCodes(codes: Vector[String]): String = refusedLines(codes.map(Refusal(_, "")))

  /** The `check-freeze` refusals: the structure for evaluate mode, then the on-disk bindings. */
  def checkFreeze(bytes: Array[Byte], repo: Path): Vector[Refusal] =
    FreezeManifest.parse(bytes, Mode.Evaluate) match {
      case Left(p)  => Refusal.tag(Codes.FreezeInvalid, p)
      case Right(m) =>
        Refusal.tag(Codes.FreezeBindingMismatch, FreezeManifest.bindingProblems(m, repo))
    }

  /** Runs one command; returns (exit status, stdout text, stderr text). */
  def run(args: Vector[String]): (Int, String, String) =
    args.headOption match {
      case Some("help") if args.size == 1 => (0, Help, "")
      case Some("synthetic")              =>
        options(args.tail) match {
          case Left(u) => (2, "", u)
          case Right(o)
              if o.keySet.diff(Set("--report-dir", "--gold-root")).nonEmpty ||
                o.contains("--report-dir") != o.contains("--gold-root") =>
            (2, "", Help)
          case Right(o) =>
            // Order 681 item 2 (review 680 F2): codes and counts only. The report itself goes
            // only to --report-dir.
            Runner.synthetic() match {
              case Left(p)       => (1, "", refusedLines(p))
              case Right(result) =>
                o.get("--report-dir") match {
                  case None      => (0, Codes.SyntheticCompleted, "")
                  case Some(dir) =>
                    // Review 605 finding 10: each refusal has its own code.
                    val d = Paths.get(dir)
                    val gold = Paths.get(o("--gold-root"))
                    val p =
                      if (!gold.isAbsolute) Vector(Codes.GoldRootNotAbsolute)
                      else PathGuard.outputProblems(d, Vector.empty, gold)
                    if (p.nonEmpty) (1, "", refusedCodes(p))
                    else {
                      val written = Runner.writeReport(d, result)
                      (
                        0,
                        (written.map { case (n, s) => n + " " + s } :+ Codes.SyntheticCompleted)
                          .mkString("\n"),
                        ""
                      )
                    }
                }
            }
        }
      case Some("synthetic-fixture") =>
        options(args.tail) match {
          case Left(u)                              => (2, "", u)
          case Right(o) if o.keySet != Set("--dir") => (2, "", Help)
          case Right(o)                             =>
            SyntheticTree.write(Paths.get(o("--dir"))) match {
              case Left(code) => (1, "", refusedCodes(Vector(code)))
              case Right(t)   => (0, t.json, "")
            }
        }
      case Some("synthetic-files") =>
        options(args.tail) match {
          case Left(u)  => (2, "", u)
          case Right(o) => fromFiles(o, Runner.syntheticFromFiles)
        }
      case Some("check-freeze") =>
        // Validates a freeze manifest for evaluate mode (structure and on-disk bindings) and prints
        // its SHA-256. It reads no return file and no label.
        options(args.tail) match {
          case Left(u)                                                => (2, "", u)
          case Right(o) if o.keySet != Set("--freeze", "--repo-root") => (2, "", Help)
          case Right(o)                                               =>
            val path = Paths.get(o("--freeze"))
            val repo = Paths.get(o("--repo-root"))
            if (!path.isAbsolute || !repo.isAbsolute)
              (1, "", refusedCodes(Vector(Codes.ArgumentPathNotAbsolute)))
            else if (!Files.isRegularFile(path))
              (1, "", refusedCodes(Vector(Codes.FreezeUnreadable)))
            else {
              val bytes = Files.readAllBytes(path)
              checkFreeze(bytes, repo) match {
                case Vector() => (0, Codes.FreezeValid + " " + Digests.sha256Hex(bytes), "")
                case p        => (1, "", refusedLines(p))
              }
            }
        }
      case Some("evaluate") =>
        options(args.tail) match {
          case Left(u)  => (2, "", u)
          case Right(o) => fromFiles(o, Runner.evaluate)
        }
      case _ => (2, "", Help)
    }

  /** The default uncaught-exception handler that `main` installs first: for any `Throwable` that
    * ends any thread it prints only an error code, then halts with status 3. `halt` is
    * `Runtime.halt` in `main`; tests pass a recorder (order 681 item 3).
    */
  private[evaluation] def uncaughtHandler(
      err: java.io.PrintStream,
      halt: Int => Unit
  ): Thread.UncaughtExceptionHandler = (_: Thread, _: Throwable) => {
    err.println("FAILED\n" + Codes.ErrorUncaught)
    err.flush()
    halt(3)
  }

  /** The body of `main` after the handler is installed: runs `command`, catching every `Throwable`
    * as an error code, prints the console text and returns the exit status.
    */
  private[evaluation] def mainStatus(
      args: Vector[String],
      command: Vector[String] => (Int, String, String),
      out: java.io.PrintStream,
      err: java.io.PrintStream
  ): Int = {
    val (status, o, e) =
      try command(args)
      catch { case t: Throwable => (3, "", "FAILED\n" + Codes.ofThrowable(t)) }
    if (o.nonEmpty) out.print(if (o.endsWith("\n")) o else o + "\n")
    if (e.nonEmpty) err.println(e)
    out.flush()
    err.flush()
    status
  }

  /** Every `Throwable` ends as an error code (EV R7 §5 "Console output"): a default
    * uncaught-exception handler is installed first, for every thread, and the main thread catches
    * at its top level. No exception message, stack trace, path or input value is printed.
    */
  def main(args: Array[String]): Unit = {
    Thread.setDefaultUncaughtExceptionHandler(
      uncaughtHandler(System.err, s => Runtime.getRuntime.halt(s))
    )
    val status = mainStatus(args.toVector, run, System.out, System.err)
    if (status != 0) sys.exit(status)
  }
}
