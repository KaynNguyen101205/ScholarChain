package scholarchain.evaluation

import java.nio.charset.StandardCharsets

import scholarchain.domain.*

/** One synthetic pair: a `SYN-` name, its constructed decision and its constructed label. Labels
  * here are derived from fixture construction, never from a human (EV §10 and §11 step 9).
  */
final case class SynPair(
    name: String,
    kind: Kind,
    rules: Vector[String],
    codes: Vector[String],
    outcome: MatchOutcome,
    path: MatchPath,
    w: Long,
    label: Label,
    labelCell: String,
    idConflictCell: String,
    note: String,
    leftClass: MentionClass,
    rightClass: MentionClass,
    leftResearcher: Option[String],
    rightResearcher: Option[String]
)

/** A complete synthetic evaluation input. */
final case class SyntheticInput(
    set: String,
    pairs: Vector[SynPair],
    dcBytes: Array[Byte],
    files: Map[String, Array[Byte]],
    rrcBytes: Array[Byte],
    entries: PackageEntries,
    entriesBytes: Array[Byte],
    returnBytes: Array[Byte],
    resolutions: Map[String, MentionResolution],
    freeze: FreezeManifest,
    freezeBytes: Array[Byte],
    authorization: Authorization
)

/** Synthetic fixtures. Every human-readable name starts with `SYN-`. The core contracts need hashed
  * IDs (`mc1:`, `mnt1:`, `run-`), so each is derived from its `SYN-` name by SHA-256 in the
  * `scholarchain.er-eval-synthetic` domain; no real ID is used or reachable.
  */
object SyntheticFixtures {

  val Set = "SYN-b2"
  val DblpSnapshot = "SYN-dblp-snapshot"
  val OpenAlexSnapshot = "SYN-openalex-snapshot"
  val DecisionFile = "decisions/part-00000.jsonl"
  val WrittenAt = "2026-11-11T00:00:00Z"

  private val Tag = "scholarchain.er-eval-synthetic"

  def hex32(name: String): String = IdHash.digest128(IdHash.preimage(Tag, "v1", Vector(name)))
  def hex64(name: String): String =
    IdHash.hex(IdHash.sha256(IdHash.preimage(Tag, "v1", Vector(name))))
  def runId(name: String): RunId = RunId.parse("run-" + hex32(name)).toOption.get
  def candidateId(name: String): String = "mc1:" + hex32(name)
  def mentionId(name: String): String = "mnt1:" + hex32(name)
  private def textHash(name: String): String = "sha256:" + hex64(name)

  private def right[A](e: Either[Vector[ValidationError], A]): A =
    e.fold(errors => throw new IllegalStateException(errors.mkString("; ")), identity)

  private val Stub = Vector("L-ROUTED", "L-STUB-ABSTAIN")
  private val StubCodes =
    Vector("LLM_ROUTED", "LLM_OFFLINE_STUB_ABSTAIN", "SYNTHETIC_OFFLINE_ADJUDICATION")

  private def p(
      name: String,
      kind: Kind,
      rules: Vector[String],
      codes: Vector[String],
      outcome: MatchOutcome,
      path: MatchPath,
      w: Long,
      label: Label,
      labelCell: String,
      idConflictCell: String,
      classes: (MentionClass, MentionClass) = (MentionClass.Uncovered, MentionClass.Uncovered),
      researchers: (Option[String], Option[String]) = (None, None),
      note: String = ""
  ): SynPair =
    SynPair(
      name,
      kind,
      rules,
      codes,
      outcome,
      path,
      w,
      label,
      labelCell,
      idConflictCell,
      note,
      classes._1,
      classes._2,
      researchers._1,
      researchers._2
    )

  import MatchOutcome.{Accepted, Conflict, Rejected, Unresolved}
  import MatchPath.{
    DeterministicBibliographic => Det,
    ExactId,
    LlmAdjudicated => Llm,
    Probabilistic => Prob
  }
  import MentionClass.{Conflict => CConflict, CoveredAllRejected, Mapped, Unresolved => CUnresolved}

  private val R1 = Some("SYN-researcher-1")
  private val R2 = Some("SYN-researcher-2")
  private val R3 = Some("SYN-researcher-3")
  private val R4 = Some("SYN-researcher-4")
  private val R5 = Some("SYN-researcher-5")

  /** The synthetic pair table. Each row's rule, path, outcome and W follow `match-scoring-v1`
    * (DRAFT) at the frozen thresholds; the label is the constructed truth of the row.
    */
  val Pairs: Vector[SynPair] = Vector(
    p(
      "SYN-W01",
      Kind.Work,
      Vector("X-W-DOI-SHARED"),
      Vector("DOI_SHARED"),
      Accepted,
      ExactId,
      60,
      Label.Same,
      "SAME",
      "N"
    ),
    p(
      "SYN-W02",
      Kind.Work,
      Vector("X-W-DOI-SHARED"),
      Vector("DOI_SHARED"),
      Accepted,
      ExactId,
      20,
      Label.Different,
      " different",
      "y",
      note = "SYN note, with a comma"
    ),
    p(
      "SYN-W03",
      Kind.Work,
      Vector("X-W-DOI-DISJOINT"),
      Vector("DOI_DISJOINT"),
      Rejected,
      ExactId,
      -20,
      Label.Different,
      "DIFFERENT",
      "Y"
    ),
    p(
      "SYN-W04",
      Kind.Work,
      Vector("X-W-DOI-DISJOINT-CONTRADICTED"),
      Vector("DOI_DISJOINT", "ID_DIFFERENT_EVIDENCE_SAME"),
      Conflict,
      ExactId,
      30,
      Label.Same,
      "Same\t",
      "Y"
    ),
    p(
      "SYN-W05",
      Kind.Work,
      Vector("D-W-TITLE-YEAR-AUTHORS"),
      Vector("DOI_ABSENT", "TITLE_YEAR_AUTHORS_EXACT"),
      Accepted,
      Det,
      55,
      Label.Same,
      "SAME",
      "",
      // Human order 609 §4: evidence_note may hold any valid UTF-8, such as Vietnamese text.
      note = "SYN ghi chú: đã kiểm tra tên tác giả Nguyễn Thị Ánh"
    ),
    p(
      "SYN-W06",
      Kind.Work,
      Vector("P-ACCEPT"),
      Vector("DOI_ABSENT"),
      Accepted,
      Prob,
      45,
      Label.Same,
      "SAME",
      "N",
      note = "SYN multi-line\nnote"
    ),
    p(
      "SYN-W07",
      Kind.Work,
      Vector("P-ACCEPT"),
      Vector("DOI_ABSENT"),
      Accepted,
      Prob,
      40,
      Label.Uncertain,
      "uncertain",
      ""
    ),
    p(
      "SYN-W08",
      Kind.Work,
      Vector("P-REJECT"),
      Vector("DOI_ABSENT"),
      Rejected,
      Prob,
      -15,
      Label.Same,
      "SAME",
      "N"
    ),
    p(
      "SYN-W09",
      Kind.Work,
      "P-LLM-BAND" +: Stub,
      "DOI_ABSENT" +: StubCodes,
      Unresolved,
      Llm,
      20,
      Label.Same,
      "SAME",
      "N"
    ),
    p(
      "SYN-W10",
      Kind.Work,
      Vector("P-UNRESOLVED-BAND"),
      Vector("DOI_ABSENT", "EVIDENCE_NEAR_NEUTRAL"),
      Unresolved,
      Prob,
      0,
      Label.Different,
      "DIFFERENT",
      "N"
    ),
    p(
      "SYN-W11",
      Kind.Work,
      "P-SINGLE-GROUP-GUARD" +: Stub,
      Vector("DOI_ABSENT", "SINGLE_GROUP_EVIDENCE") ++ StubCodes,
      Unresolved,
      Llm,
      40,
      Label.Different,
      "DIFFERENT",
      "N"
    ),
    p(
      "SYN-W12",
      Kind.Work,
      Vector("P-REJECT"),
      Vector("DOI_ABSENT"),
      Rejected,
      Prob,
      -10,
      Label.Different,
      "DIFFERENT",
      "N"
    ),
    p(
      "SYN-W13",
      Kind.Work,
      "P-LLM-BAND" +: Stub,
      "DOI_ABSENT" +: StubCodes,
      Unresolved,
      Llm,
      30,
      Label.Different,
      "DIFFERENT",
      "N"
    ),
    p(
      "SYN-W14",
      Kind.Work,
      Vector("X-W-DOI-DISJOINT"),
      Vector("DOI_DISJOINT"),
      Rejected,
      ExactId,
      5,
      Label.Different,
      "DIFFERENT",
      "Y"
    ),
    p(
      "SYN-M01",
      Kind.Mention,
      Vector("X-M-ORCID-SHARED"),
      Vector("ORCID_SHARED"),
      Accepted,
      ExactId,
      30,
      Label.Same,
      "SAME",
      "N",
      (Mapped, Mapped),
      (R1, R1)
    ),
    p(
      "SYN-M02",
      Kind.Mention,
      Vector("D-M-SAME-WORK-SLOT-NAME"),
      Vector("ORCID_ABSENT", "SAME_WORK_SAME_SLOT_NAME"),
      Accepted,
      Det,
      42,
      Label.Same,
      "SAME",
      "N",
      (Mapped, Mapped),
      (R2, R2)
    ),
    p(
      "SYN-M03",
      Kind.Mention,
      Vector("P-ACCEPT"),
      Vector("ORCID_ABSENT"),
      Accepted,
      Prob,
      43,
      Label.Different,
      "DIFFERENT",
      "N",
      (Mapped, Mapped),
      (R3, R4)
    ),
    p(
      "SYN-M04",
      Kind.Mention,
      Vector("P-ACCEPT"),
      Vector("ORCID_ABSENT"),
      Accepted,
      Prob,
      50,
      Label.Same,
      "SAME",
      "N",
      (CConflict, CConflict)
    ),
    p(
      "SYN-M05",
      Kind.Mention,
      Vector("P-REJECT"),
      Vector("ORCID_ABSENT"),
      Rejected,
      Prob,
      -15,
      Label.Different,
      "DIFFERENT",
      "N",
      (CoveredAllRejected, CUnresolved)
    ),
    p(
      "SYN-M06",
      Kind.Mention,
      "P-LLM-BAND" +: Stub,
      "ORCID_ABSENT" +: StubCodes,
      Unresolved,
      Llm,
      20,
      Label.Same,
      "SAME",
      "N",
      (CUnresolved, CUnresolved)
    ),
    p(
      "SYN-M07",
      Kind.Mention,
      Vector("P-UNRESOLVED-BAND"),
      Vector("ORCID_ABSENT", "EVIDENCE_NEAR_NEUTRAL"),
      Unresolved,
      Prob,
      5,
      Label.Uncertain,
      "UNCERTAIN",
      "",
      (Mapped, CUnresolved),
      (R1, None)
    ),
    p(
      "SYN-M08",
      Kind.Mention,
      Vector("X-M-ORCID-SHARED-NAME-INCOMPATIBLE"),
      Vector("ORCID_SHARED", "ID_SAME_EVIDENCE_DIFFERENT"),
      Conflict,
      ExactId,
      0,
      Label.Different,
      "DIFFERENT",
      "N",
      (CConflict, CUnresolved)
    ),
    p(
      "SYN-M09",
      Kind.Mention,
      "P-SAME-WORK-POSITION-GUARD" +: Stub,
      Vector("ORCID_ABSENT", "SAME_WORK_POSITION_GUARD") ++ StubCodes,
      Unresolved,
      Llm,
      40,
      Label.Different,
      "DIFFERENT",
      "N",
      (Mapped, Mapped),
      (R5, R5)
    ),
    p(
      "SYN-M10",
      Kind.Mention,
      Vector("X-M-ORCID-DISJOINT"),
      Vector("ORCID_DISJOINT"),
      Rejected,
      ExactId,
      -20,
      Label.Different,
      "DIFFERENT",
      "N",
      (CoveredAllRejected, CoveredAllRejected)
    )
  )

  private def sources(s: SynPair): (SourceRef, SourceRef) = {
    val work = s.name + "-work"
    (
      right(SourceRef.create(SourceType.Dblp, DblpSnapshot, work + "-dblp")),
      right(SourceRef.create(SourceType.OpenAlex, OpenAlexSnapshot, work + "-openalex"))
    )
  }

  /** The two endpoint IDs in canonical order, with the DBLP-side ID first in the tuple. */
  private def endpoints(s: SynPair): (String, String) = s.kind match {
    case Kind.Work    => ("dblp:" + s.name + "-work-dblp", "openalex:" + s.name + "-work-openalex")
    case Kind.Mention => (mentionId(s.name + "-dblp-slot"), mentionId(s.name + "-openalex-slot"))
  }

  private def ordered(a: String, b: String): (String, String) =
    if (UnsignedUtf8.compare(a, b) < 0) (a, b) else (b, a)

  def decision(s: SynPair, run: RunId): MatchDecisionV2 = {
    val (l, r) = sources(s)
    val llm = s.path == MatchPath.LlmAdjudicated
    val prov = right(
      Provenance.create(
        "MatchDecisionJob",
        Vector(l, r),
        None,
        run,
        Some("match-scoring-v1"),
        if (llm) Some(FreezeManifest.StubModelVersion) else None,
        if (llm) Some(FreezeManifest.StubPromptVersion) else None,
        None
      )
    )
    val decided = s.outcome == MatchOutcome.Accepted || s.outcome == MatchOutcome.Rejected
    val score =
      if (decided)
        Some(math.floor(1.0 / (1.0 + StrictMath.pow(2.0, -s.w / 10.0)) * 10000.0 + 0.5) / 10000.0)
      else None
    val feature = right(CandidateFeature.create("SYN-feature", FeatureStatus.Present, Some(1L)))
    val scoring = DecisionScoring(
      s.codes :+ (Points.Prefix + s.w),
      Vector(feature),
      score,
      Some("match-thresholds-v1"),
      if (llm) Some("adj1:" + hex32(s.name + "-adjudication")) else None,
      Vector.empty,
      Vector.empty
    )
    val (a, b) = endpoints(s)
    val (left, rightId) = ordered(a, b)
    right(
      MatchDecisionV2.pair(
        s.kind.wire,
        left,
        rightId,
        s.outcome,
        s.path,
        MatchCandidateId.parse(candidateId(s.name)).toOption.get,
        "match-scoring-v1",
        DblpSnapshot,
        OpenAlexSnapshot,
        hex64(s.name + "-input"),
        s.rules,
        scoring,
        prov
      )
    )
  }

  private def csvField(s: String): String =
    if (s.exists(c => c == ',' || c == '"' || c == '\n' || c == '\r'))
      "\"" + s.replace("\"", "\"\"") + "\""
    else s

  /** Return-file bytes in card order, with a BOM and CRLF line endings, exercising trimming, ASCII
    * case folding, quoted notes and blank id_conflict cells.
    */
  def returnBytes(pairs: Vector[SynPair]): Array[Byte] = {
    val lines = ReturnFile.Header.mkString(",") +: pairs.map { s =>
      Vector(candidateId(s.name), s.labelCell, s.idConflictCell, s.note).map(csvField).mkString(",")
    }
    ("﻿" + lines.mkString("", "\r\n", "\r\n")).getBytes(StandardCharsets.UTF_8)
  }

  def entries(pairs: Vector[SynPair], baseRun: RunId, baseCompletion: String): PackageEntries = {
    val es = pairs.zipWithIndex.map { case (s, i) =>
      val (l, r) = sources(s)
      val (lp, rp) =
        if (s.kind == Kind.Mention) (Some(i.toLong % 3), Some(i.toLong % 4)) else (None, None)
      val (k, pp) = PackageEntries.keys(s.kind, l, r, lp, rp).toOption.get
      PackageEntry(candidateId(s.name), i + 1, s.kind, l, r, lp, rp, k, pp)
    }
    PackageEntries(
      Set,
      Some(baseRun.value),
      Some(baseCompletion),
      PackageMembership.digestOf(es.map(_.candidateId)),
      es
    )
  }

  def resolutions(pairs: Vector[SynPair]): Map[String, MentionResolution] =
    pairs
      .filter(_.kind == Kind.Mention)
      .flatMap { s =>
        val (a, b) = endpoints(s)
        Vector(
          a -> MentionResolution(s.leftClass, s.leftResearcher),
          b -> MentionResolution(s.rightClass, s.rightResearcher)
        )
      }
      .toMap

  /** The `researcher-membership-v1` rows of the MENTION pairs' mentions, one per mention, in
    * mention-ID order, with a `scr1:` researcher ID derived from the SYN- researcher name.
    */
  def membershipRows(
      pairs: Vector[SynPair],
      keep: String => Boolean = _ => true
  ): Vector[ResearcherMembership] = {
    val run = runId("SYN-j11-run")
    pairs
      .filter(_.kind == Kind.Mention)
      .flatMap { s =>
        val (l, r) = sources(s)
        Vector(
          (
            mentionId(s.name + "-dblp-slot"),
            "dblp:" + s.name + "-work-dblp",
            l,
            s.leftClass,
            s.leftResearcher
          ),
          (
            mentionId(s.name + "-openalex-slot"),
            "openalex:" + s.name + "-work-openalex",
            r,
            s.rightClass,
            s.rightResearcher
          )
        )
      }
      .filter(x => keep(x._1))
      .sortWith((a, b) => UnsignedUtf8.compare(a._1, b._1) < 0)
      .map { case (mention, work, src, cls, researcher) =>
        val mapped = cls == MentionClass.Mapped
        val reasons = cls match {
          case MentionClass.Conflict   => Vector("PAIR_CONFLICT")
          case MentionClass.Unresolved => Vector("DECISION_UNRESOLVED")
          case MentionClass.Uncovered  => Vector(ResolutionOutputs.UncoveredMarker)
          case _                       => Vector.empty
        }
        right(
          ResearcherMembership.create(
            MentionId.parse(mention).toOption.get,
            WorkId.parse(work).toOption.get,
            src.sourceType,
            0L,
            cls,
            reasons,
            researcher.map(n => ResearcherId.parse("scr1:" + hex32(n)).toOption.get),
            None,
            Vector.empty,
            None,
            if (mapped) Some(ResolutionOutputs.Rung2RulesFired) else None,
            if (mapped)
              Some(Vector(ExactObservationId.parse("eio1:" + hex32(mention)).toOption.get))
            else None,
            None,
            right(
              Provenance.create(
                ResolutionOutputs.Producer,
                Vector(src),
                None,
                run,
                Some(ResolutionOutputs.PolicyLabel),
                None,
                None,
                None
              )
            )
          )
        )
      }
  }

  def dc(
      run: RunId,
      evidenceClass: String,
      fileBytes: Array[Byte],
      records: Long,
      baseRun: RunId,
      baseCompletion: String
  ): DecisionRunCompletion = {
    def role(r: DcRole, label: Option[String]) =
      DcRoleEntry(
        r,
        runId("SYN-" + r.wire),
        "SYN-" + r.wire.toLowerCase,
        "/SYN/" + r.wire,
        label,
        evidenceClass,
        textHash("SYN-" + r.wire)
      )
    right(
      DecisionRunCompletion.create(
        run,
        "SYN-decision-snapshot",
        "match-scoring-v1",
        evidenceClass,
        Vector(
          DcListedFile(
            DecisionFile,
            fileBytes.length.toLong,
            "sha256:" + Digests.sha256Hex(fileBytes)
          )
        ),
        DcCandidateEntry(
          baseRun,
          "SYN-candidate-snapshot",
          "/SYN/candidate-run",
          "blocking-key-v1",
          "candidate-features-v1",
          evidenceClass,
          "sha256:" + baseCompletion
        ),
        Vector(
          role(DcRole.DblpExtract, Some("syn-extract-v1")),
          role(DcRole.Identifier, None),
          role(DcRole.SourceNormalize, Some("syn-normalize-v1"))
        ),
        records,
        DecisionRunCompletion.Producer,
        Vector(DcJob("MatchDecision", textHash("SYN-job")))
      )
    )
  }

  /** A J11 completion. `membership` lists the MEMBERSHIP files (records, files); every other
    * artifact is empty.
    */
  def rrc(
      evidenceClass: String,
      decisionRun: RunId,
      membership: (Long, Vector[RrcListedFile]) = (0L, Vector.empty)
  ): ResolutionRunCompletion = {
    def up(r: ResolutionUpstreamRole, id: RunId, labels: Vector[String]) =
      RrcUpstream(
        r,
        id,
        "SYN-" + r.wire.toLowerCase,
        "/SYN/" + r.wire,
        textHash("SYN-up-" + r.wire),
        evidenceClass,
        labels
      )
    right(
      ResolutionRunCompletion.create(
        runId("SYN-j11-run"),
        "SYN-j11-snapshot",
        ResolutionOutputs.PolicyLabel,
        "sha256:" + FreezeManifest.RrAcceptedSha256,
        evidenceClass,
        ResolutionOutputs.Producer,
        None,
        Vector(DcJob("ResearcherResolution", textHash("SYN-j11-job"))),
        Vector(
          up(
            ResolutionUpstreamRole.Candidate,
            runId("SYN-candidate-run"),
            Vector("blocking-key-v1", "candidate-features-v1")
          ),
          up(
            ResolutionUpstreamRole.DblpExtract,
            runId("SYN-DBLP_EXTRACT"),
            Vector("syn-extract-v1")
          ),
          up(ResolutionUpstreamRole.Decision, decisionRun, Vector("match-scoring-v1")),
          up(
            ResolutionUpstreamRole.Identifier,
            runId("SYN-IDENTIFIER"),
            Vector("syn-identifier-v1")
          ),
          up(
            ResolutionUpstreamRole.SourceNormalize,
            runId("SYN-SOURCE_NORMALIZE"),
            Vector("syn-normalize-v1")
          )
        ),
        ResolutionArtifact.values.map(a =>
          if (a == ResolutionArtifact.Membership)
            RrcArtifact(a, a.schemaVersion, membership._1, membership._2)
          else RrcArtifact(a, a.schemaVersion, 0L, Vector.empty)
        )
      )
    )
  }

  private def pin(name: String): FilePin = FilePin("SYN/" + name, hex64(name))

  def freezeManifest(
      evidenceClass: String,
      set: String,
      dcSha: String,
      decisionRun: RunId,
      fileSha: String,
      baseRun: RunId,
      baseCompletion: String,
      rrcSha: String,
      membership: String
  ): FreezeManifest = {
    val policies = FreezeManifest.RequiredPolicies.map(l =>
      PolicyPin(
        l,
        "SYN/policy/" + l + ".md",
        hex64("SYN-policy-" + l),
        "DRAFT",
        "SYN: not an acceptance"
      )
    )
    FreezeManifest(
      evidenceClass,
      WrittenAt,
      policies,
      hex64("SYN-policy-llm-adjudication-v1"),
      ThresholdPin(
        "match-thresholds-v1",
        38,
        9,
        -9,
        10,
        "round4(1 / (1 + 2^(-W/10)))",
        FreezeManifest.Guards
      ),
      AdjudicatorPin(
        FreezeManifest.AdjudicationPolicyVersion,
        FreezeManifest.StubPromptVersion,
        FreezeManifest.StubModelVersion,
        "none: stub",
        "stub: not applicable",
        PromptPin(
          FreezeManifest.PromptPinPath,
          hex64("SYN-prompt-pin"),
          FreezeManifest.PinnedPromptVersion,
          "SYN/prompt.md",
          FreezeManifest.PinnedPromptSha256
        )
      ),
      CodePin(
        hex64("SYN-commit").take(40),
        FreezeManifest.CleanTrees,
        "SYN: synthetic fixture, no tree checked",
        Vector(pin("SYN-scorer")),
        Vector(pin("SYN-tool")),
        "core"
      ),
      "candidate-features-v1",
      "blocking-key-v1",
      FreezeManifest.RequiredContracts.map(c =>
        ContractPin(c, "sha256:" + hex64("SYN-contract-" + c))
      ),
      Vector(
        SetPin(
          set,
          Some(
            RunBinding(
              baseRun.value,
              baseCompletion,
              decisionRun.value,
              dcSha,
              evidenceClass,
              Vector(FilePin(DecisionFile, fileSha)),
              hex64("SYN-run-outcome"),
              runId("SYN-j11-run").value,
              rrcSha,
              evidenceClass
            )
          ),
          None,
          None,
          membership,
          None
        )
      ),
      DevelopmentPin(
        false,
        "SYN: no development set in synthetic-label test mode",
        None,
        None,
        None,
        None,
        Map.empty,
        Map.empty,
        Map.empty
      ),
      LeakagePin(
        "SYN-L1-record",
        "SYN-L2-record",
        hex64("SYN-l3-tool"),
        FreezeManifest.L3Classes.map(_ -> 0L).toMap,
        "L4: the tool's hash checks"
      ),
      GridPin(
        Sensitivity.AcceptGrid,
        Sensitivity.RejectGrid,
        Sensitivity.TlSweep,
        Sensitivity.GsAblation,
        ErrorAnalysis.Salt
      )
    )
  }

  /** Builds the full synthetic input. `evidenceClass` is SYNTHETIC for the runnable mode; tests
    * also build REAL-classed copies to show the refusals.
    */
  def build(
      evidenceClass: String = EvidenceClasses.Synthetic,
      pairs: Vector[SynPair] = Pairs
  ): SyntheticInput = {
    val run = runId("SYN-decision-run")
    val baseRun = runId("SYN-candidate-run")
    val baseCompletion = hex64("SYN-candidate-completion")
    val lines = pairs.map(s =>
      new String(
        ResolutionWire.encodeLine(MatchDecisionV2, decision(s, run)),
        StandardCharsets.UTF_8
      ) + "\n"
    )
    val fileBytes = lines.mkString.getBytes(StandardCharsets.UTF_8)
    val dcBytes = DecisionRunCompletion
      .write(dc(run, evidenceClass, fileBytes, pairs.size.toLong, baseRun, baseCompletion))
      .getBytes(StandardCharsets.UTF_8)
    val rrcBytes =
      ResolutionRunCompletion.write(rrc(evidenceClass, run)).getBytes(StandardCharsets.UTF_8)
    val es = entries(pairs, baseRun, baseCompletion)
    val esBytes = PackageEntries.bytes(es)
    val ret = returnBytes(pairs)
    val fm = freezeManifest(
      evidenceClass,
      Set,
      Digests.sha256Hex(dcBytes),
      run,
      Digests.sha256Hex(fileBytes),
      baseRun,
      baseCompletion,
      Digests.sha256Hex(rrcBytes),
      es.membershipSha256
    )
    val fmBytes = FreezeManifest.write(fm)
    val auth = Authorization(
      Digests.sha256Hex(fmBytes),
      "",
      "",
      "SYN-authorization",
      Vector(SetInputs(Set, "", Digests.sha256Hex(ret), "", Digests.sha256Hex(esBytes), "", None)),
      "SYN-in-memory: no report location"
    )
    SyntheticInput(
      Set,
      pairs,
      dcBytes,
      Map(DecisionFile -> fileBytes),
      rrcBytes,
      es,
      esBytes,
      ret,
      resolutions(pairs),
      fm,
      fmBytes,
      auth
    )
  }
}
