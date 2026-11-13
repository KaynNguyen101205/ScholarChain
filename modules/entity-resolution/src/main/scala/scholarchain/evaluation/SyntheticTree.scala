package scholarchain.evaluation

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, LinkOption, Path}

import scholarchain.domain.*

/** The paths of one synthetic evaluation tree on disk. Every file in it is SYN- data. */
final case class SyntheticTreePaths(
    root: Path,
    repoRoot: Path,
    freeze: Path,
    authorization: Path,
    reportDir: Path,
    privateDir: Path,
    goldRoot: Path,
    returnFile: Path,
    packageEntries: Path,
    decisionRunDir: Path,
    j11RunDir: Path
) {
  def cliArgs(command: String): Vector[String] = Vector(
    command,
    "--authorization",
    authorization.toString,
    "--freeze",
    freeze.toString,
    "--repo-root",
    repoRoot.toString,
    "--report-dir",
    reportDir.toString
  )

  def json: String = ujson.write(
    ujson.Obj(
      "root" -> root.toString,
      "repoRoot" -> repoRoot.toString,
      "freeze" -> freeze.toString,
      "authorization" -> authorization.toString,
      "reportDir" -> reportDir.toString,
      "privateDir" -> privateDir.toString,
      "goldRoot" -> goldRoot.toString,
      "returnFile" -> returnFile.toString,
      "packageEntries" -> packageEntries.toString,
      "decisionRunDir" -> decisionRunDir.toString,
      "j11RunDir" -> j11RunDir.toString
    ),
    indent = 2
  )
}

/** Writes a complete synthetic evaluation tree under one new directory: a fake repository root with
  * the pinned policy, prompt and source files and the freeze manifest; a committed-shaped decision
  * run (J10) and resolution run (J11, with membership rows); a gold root holding the return file;
  * the package entries; the synthetic-tree marker file (`PathGuard.SyntheticTreeMarker`); and an
  * authorization naming them all, an absent private output directory and an absent report location
  * (`reportDir`, whose parent exists). It is the input of the `synthetic-files` CLI command (the
  * black-box route (c) of record 607 L2, human order 609 §4) and of this package's evaluate-path
  * tests.
  *
  * Only SYNTHETIC trees are reachable from outside this package. A REAL_SAMPLE_DERIVED tree, with
  * the `RealConstants` that match it, is a package-private test seam (review 605 finding 2).
  */
object SyntheticTree {

  val SetFourE = "SYN-4e"

  /** Variation points for the tests. */
  final case class Options(
      pairs: Vector[SynPair] = SyntheticFixtures.Pairs,
      issuedForm: Boolean = false,
      entriesTransform: PackageEntries => PackageEntries = identity,
      keepMembership: String => Boolean = _ => true
  )

  private def put(p: Path, bytes: Array[Byte]): Path = {
    Files.createDirectories(p.getParent)
    Files.write(p, bytes)
  }

  private def utf8(s: String): Array[Byte] = s.getBytes(StandardCharsets.UTF_8)

  /** The SYN form of the issued blind-package manifest (`IssuedPackageManifest`), with the 17
    * top-level members of the b2 builder (work order 771 A).
    */
  def issuedManifest(
      entries: PackageEntries,
      decisions: Map[String, (String, String)]
  ): Array[Byte] = {
    def src(s: SourceRef) = ujson.read(SourceRef.write(s))
    val cards = entries.entries.map { e =>
      val k = ujson.Arr.from(e.k.zipWithIndex.map { case (f, i) =>
        if (e.kind == Kind.Mention && (i == 2 || i == 4)) ujson.Num(f.toDouble)
        else ujson.Str(f)
      })
      val (l, r) = decisions(e.candidateId)
      ujson.Obj(
        "cardNo" -> e.card,
        "candidateId" -> e.candidateId,
        "kind" -> e.kind.token,
        "K" -> k,
        "leftId" -> l,
        "rightId" -> r,
        "left" -> src(e.left),
        "right" -> src(e.right),
        "cardSha256" -> SyntheticFixtures.hex64("SYN-card-" + e.card)
      )
    }
    utf8(
      ujson.write(
        ujson.Obj(
          "schema" -> IssuedPackageManifest.Schema,
          "package" -> "SYN-blind-package",
          "salt" -> "SYN-salt",
          "rule" -> "SYN rule text",
          "displayProfile" -> "doi-per-side-orcid-withheld",
          "keyLineFormat" -> "SYN key-line format",
          "baseRun" -> ujson.Obj("runId" -> entries.baseRunId.getOrElse("")),
          "upstreams" -> ujson.Arr(),
          "inputs" -> ujson.Obj(),
          "heldOut" -> ujson.Obj(),
          "exclusionsByReasonAndKind" -> ujson.Obj(),
          "eligible" -> ujson.Obj(),
          "issued" -> ujson.Obj(),
          "cards" -> ujson.Arr.from(cards),
          // Work order 771 A: the three digest members of the b2 builder (17 members in all).
          "toolSha256" -> SyntheticFixtures.hex64("SYN-builder"),
          "membershipSha256" -> Digests.sha256Hex(
            IssuedPackageManifest.membershipLines(entries.entries.map(_.candidateId))
          ),
          "keyMembershipSha256" -> Digests.sha256Hex(
            IssuedPackageManifest.keyLines(entries.entries.map(_.k))
          )
        ),
        indent = 2
      )
    )
  }

  /** Writes a SYNTHETIC tree under `root`, which must be absolute and absent or empty. Left is a
    * console code (order 681 item 2).
    */
  def write(root: Path, options: Options = Options()): Either[String, SyntheticTreePaths] =
    writeWith(root, EvidenceClasses.Synthetic, options).map(_._1)

  private[evaluation] def writeWith(
      root: Path,
      evidenceClass: String,
      options: Options
  ): Either[String, (SyntheticTreePaths, RealConstants)] =
    if (!root.isAbsolute) Left(Codes.FixtureDirNotAbsolute)
    else if (
      Files.exists(root, LinkOption.NOFOLLOW_LINKS) && {
        val s = Files.list(root)
        try s.findAny().isPresent
        finally s.close()
      }
    ) Left(Codes.FixtureDirNotEmpty)
    else Right(build(root, evidenceClass, options))

  private def build(
      root: Path,
      evidenceClass: String,
      o: Options
  ): (SyntheticTreePaths, RealConstants) = {
    import SyntheticFixtures.*
    val real = evidenceClass == EvidenceClasses.Real
    val repo = root.resolve("repo")
    val gold = root.resolve("gold")
    val decisionDir = root.resolve("runs/decision")
    val j11Dir = root.resolve("runs/j11")
    val pairs = o.pairs

    // Decision run (J10).
    val run = runId("SYN-decision-run")
    val baseRun = runId("SYN-candidate-run")
    val baseCompletion = hex64("SYN-candidate-completion")
    val decisions = pairs.map(s => decision(s, run))
    val fileBytes = decisions
      .map(d => new String(ResolutionWire.encodeLine(MatchDecisionV2, d), StandardCharsets.UTF_8))
      .map(_ + "\n")
      .mkString
      .getBytes(StandardCharsets.UTF_8)
    put(decisionDir.resolve(DecisionFile), fileBytes)
    val dcBytes = utf8(
      DecisionRunCompletion.write(
        dc(run, evidenceClass, fileBytes, pairs.size.toLong, baseRun, baseCompletion)
      )
    )
    put(decisionDir.resolve(DecisionRunCompletion.FileName), dcBytes)
    val outcomeBytes =
      utf8("{\"startedAt\": \"2026-11-11T00:00:00Z\", \"endedAt\": \"2026-11-11T00:00:01Z\"}\n")
    put(decisionDir.resolve("run-outcome.json"), outcomeBytes)

    // Resolution run (J11).
    val rows = membershipRows(pairs, o.keepMembership)
    val memberBytes = rows
      .map(m => new String(ResolutionWire.encodeLine(ResearcherMembership, m), "UTF-8") + "\n")
      .mkString
      .getBytes(StandardCharsets.UTF_8)
    val memberPath = "membership/part-00000.jsonl"
    put(j11Dir.resolve(memberPath), memberBytes)
    val listing =
      if (rows.isEmpty) (0L, Vector.empty[RrcListedFile])
      else
        (
          rows.size.toLong,
          Vector(
            RrcListedFile(
              memberPath,
              memberBytes.length.toLong,
              "sha256:" + Digests.sha256Hex(memberBytes)
            )
          )
        )
    val rrcBytes = utf8(ResolutionRunCompletion.write(rrc(evidenceClass, run, listing)))
    put(j11Dir.resolve(ResolutionRunCompletion.FileName), rrcBytes)

    // Package entries and the return file.
    val entries0 = o.entriesTransform(SyntheticFixtures.entries(pairs, baseRun, baseCompletion))
    val entriesBytes =
      if (o.issuedForm)
        issuedManifest(
          entries0,
          pairs
            .zip(decisions)
            .map { case (s, d) => candidateId(s.name) -> (d.leftId, d.rightId) }
            .toMap
        )
      else PackageEntries.bytes(entries0)
    val entriesPath = put(
      root.resolve(if (o.issuedForm) "package/manifest.json" else "package/entries.json"),
      entriesBytes
    )
    val retBytes = returnBytes(pairs)
    val retPath = put(gold.resolve("returns/return.csv"), retBytes)

    // The pinned repository files.
    val la = utf8("SYN llm-adjudication-v1 bytes\n")
    val laSha = Digests.sha256Hex(la)
    val prompt = utf8("SYN prompt bytes\n")
    val promptSha = Digests.sha256Hex(prompt)
    val pin = utf8(
      "{\"promptVersion\": \"" + FreezeManifest.PinnedPromptVersion + "\", \"sha256\": \"" +
        promptSha + "\"}\n"
    )
    val policies = FreezeManifest.RequiredPolicies.map { label =>
      val bytes =
        if (label == "llm-adjudication-v1") la
        else if (label == "match-scoring-v1")
          utf8(
            "| Inputs, pinned | `llm-adjudication-v1.md` (LA): accepted SHA-256 `" + laSha + "`. |\n"
          )
        else utf8("SYN " + label + " bytes\n")
      val rel = "SYN/policy/" + label + ".md"
      put(repo.resolve(rel), bytes)
      PolicyPin(
        label,
        rel,
        Digests.sha256Hex(bytes),
        if (real) "ACCEPTED" else "DRAFT",
        if (real) "SYN acceptance record" else "SYN: not an acceptance"
      )
    }
    put(repo.resolve(FreezeManifest.PromptPinPath), pin)
    put(repo.resolve("SYN/prompt.md"), prompt)
    val scorer = utf8("// SYN scorer source\n")
    val tool = utf8("// SYN tool source\n")
    put(repo.resolve("SYN/src/Scorer.scala"), scorer)
    put(repo.resolve("SYN/src/Tool.scala"), tool)
    val rrSha = policies.find(_.label == "researcher-resolution-v1").get.sha256

    val membership = entries0.membershipSha256
    val fourE = hex64("SYN-4e-membership")
    val constants = RealConstants(
      Set,
      SetFourE,
      baseRun.value,
      membership,
      hex64("SYN-key-line"),
      hex64("SYN-zip"),
      runId("SYN-4e-base-run").value,
      fourE.take(8),
      fourE.takeRight(4),
      rrSha,
      promptSha
    )
    val base = freezeManifest(
      evidenceClass,
      Set,
      Digests.sha256Hex(dcBytes),
      run,
      Digests.sha256Hex(fileBytes),
      baseRun,
      baseCompletion,
      Digests.sha256Hex(rrcBytes),
      membership
    )
    val b2 = base.sets.head.copy(
      binding =
        base.sets.head.binding.map(_.copy(runOutcomeSha256 = Digests.sha256Hex(outcomeBytes))),
      zipSha256 = Some(constants.b2Zip),
      keyLineSha256 = Some(constants.b2KeyLine)
    )
    val freeze = base.copy(
      policies = policies,
      laPinnedSha256 = laSha,
      adjudicator = base.adjudicator.copy(promptPin =
        PromptPin(
          FreezeManifest.PromptPinPath,
          Digests.sha256Hex(pin),
          FreezeManifest.PinnedPromptVersion,
          "SYN/prompt.md",
          promptSha
        )
      ),
      code = base.code.copy(
        scorerSources = Vector(FilePin("SYN/src/Scorer.scala", Digests.sha256Hex(scorer))),
        toolSources = Vector(FilePin("SYN/src/Tool.scala", Digests.sha256Hex(tool)))
      ),
      sets = Vector(
        b2,
        SetPin(SetFourE, None, Some("SYN: not evaluable under A-1"), None, fourE, None)
      )
    )
    val freezeBytes = FreezeManifest.write(freeze)
    val freezePath = put(repo.resolve("SYN/freeze/er-evaluation-freeze.json"), freezeBytes)

    val privateDir = root.resolve("private")
    val reportLocation = repo.resolve("SYN/reports")
    put(root.resolve(PathGuard.SyntheticTreeMarker), utf8("SYN synthetic evaluation tree\n"))
    val auth = Authorization(
      Digests.sha256Hex(freezeBytes),
      privateDir.toString,
      gold.toString,
      "SYN-authorization",
      Vector(
        SetInputs(
          Set,
          retPath.toString,
          Digests.sha256Hex(retBytes),
          entriesPath.toString,
          Digests.sha256Hex(entriesBytes),
          decisionDir.toString,
          Some(j11Dir.toString)
        )
      ),
      reportLocation.toString,
      // Order 681 item 1: no report published on these SYN pairs, no label seen during tuning.
      // Synthetic-label test mode ignores both; evaluate mode requires them.
      heldOutResultFreezeSha256 = Some(None),
      labelsSeenDuringTuning = Some(false)
    )
    val authPath = put(root.resolve("authorization.json"), utf8(Authorization.write(auth)))
    (
      SyntheticTreePaths(
        root,
        repo,
        freezePath,
        authPath,
        reportLocation,
        privateDir,
        gold,
        retPath,
        entriesPath,
        decisionDir,
        j11Dir
      ),
      constants
    )
  }

  /** Rewrites the authorization of a tree (tests: tampering). */
  private[evaluation] def rewriteAuthorization(
      t: SyntheticTreePaths,
      f: Authorization => Authorization
  ): Unit = {
    val a = Authorization.parse(Files.readAllBytes(t.authorization)).toOption.get
    Files.write(t.authorization, utf8(Authorization.write(f(a))))
  }
}
