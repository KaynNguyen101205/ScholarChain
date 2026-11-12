package scholarchain.domain

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// Pure functions of policy `researcher-resolution-v1` (DRAFT) for the J11 driver (record 281 R-1):
// the section 2.2 read sets as decoded inputs, B-2 binding over the gates' results, the binding
// states S1 to S4, the rules decided before computation (X-1 to X-9 and X-11 to X-14) and the
// refusal listing of section 11. No function here reads a file, a clock or the environment, and no
// result depends on the order of any input collection. Shared source for core and core212.

/** A counter as a bound run records it (policy section 2.2, "Numeric forms", item (2), and section
  * 7.1, "Unrecorded counters (F1)"). The gate that reads the counter decides which case applies:
  * `Value` only for a JSON number token of ASCII digits within a signed 64-bit integer.
  */
sealed abstract class RecordedCounter

object RecordedCounter {

  /** Recorded in the one numeric form. */
  final case class Value(n: Long) extends RecordedCounter

  /** Not recorded at all by the bound run. */
  case object NotRecorded extends RecordedCounter

  /** Recorded in any other form (a string, a fraction, a sign, null, ...). Never converted. */
  case object OtherForm extends RecordedCounter

  /** The header text of section 7.1: the digits of a `Value`, otherwise `NOT_RECORDED`. */
  def headerText(c: RecordedCounter): String =
    c match {
      case Value(n) if n >= 0L => n.toString
      case _                   => CountText.NotRecorded
    }

  /** The number a sum or invariant may use: a `Value` only (`NOT_RECORDED` enters no sum). */
  def number(c: RecordedCounter): Option[Long] =
    c match {
      case Value(n) if n >= 0L => Some(n)
      case _                   => None
    }
}

/** The lines of one artifact of a bound run: those that decode under its record contract, and the
  * number that do not (each raises X-7). The order of `decoded` is never read.
  */
final case class DecodedLines[A](decoded: Vector[A], undecodable: Long)

/** One listed file of a present decision-run completion, as `DecisionRunGate.openDecisionRun`
  * classifies it (policy section 2.1). The lines of a present file are its byte sequences split at
  * LF (section 3, "Decision lines"), LF excluded; they are never mutated here.
  */
sealed abstract class ListedFileRead {
  def path: String
}

object ListedFileRead {
  final case class Absent(path: String) extends ListedFileRead
  final case class Present(path: String, sha256: String, lines: Vector[Array[Byte]])
      extends ListedFileRead
}

/** The gate pass's result for one decision-slot entry (policy section 2.1, classification table):
  * not strict, absent, or present with the decoded completion (its outcome accepted) and the
  * classification of every listed file.
  */
sealed abstract class DecisionEntryRead

object DecisionEntryRead {
  case object NotStrict extends DecisionEntryRead
  case object Absent extends DecisionEntryRead

  /** `completionSha256` is the SHA-256 of the Dc bytes taken from the completion's channel, in the
    * hash form of section 2.1 (the decision run's own completion SHA-256).
    */
  final case class Present(
      completion: DecisionRunCompletion,
      completionSha256: String,
      files: Vector[ListedFileRead]
  ) extends DecisionEntryRead
}

/** PC: one published candidate as section 2.2 reads it (candidate ID, subject kind, pair). */
final case class PublishedCandidate(
    candidateId: MatchCandidateId,
    subjectKind: SourceSubjectKind,
    leftId: String,
    rightId: String
)

object PublishedCandidate {
  def of(c: MatchCandidate): PublishedCandidate =
    PublishedCandidate(c.candidateId, c.subjectKind, c.leftId, c.rightId)
}

/** OBS: one J03 observation as section 2.2 reads it (ID, namespace, normalized value, subject). */
final case class ObservationRead(
    observationId: ExactObservationId,
    namespace: IdentifierNamespace,
    normalizedValue: String,
    subjectKind: SourceSubjectKind,
    subjectId: String
)

object ObservationRead {
  def of(o: ExactIdentifierObservation): ObservationRead =
    ObservationRead(o.observationId, o.namespace, o.normalizedValue, o.subjectKind, o.subjectId)
}

/** GRP: one J04 group (every J04 group is family `G`) as section 2.2 reads it. */
final case class GroupRead(
    groupId: ExactGroupId,
    namespace: IdentifierNamespace,
    normalizedValue: String
)

object GroupRead {
  def of(g: ExactIdentifierGroup): GroupRead = GroupRead(g.groupId, g.namespace, g.normalizedValue)
}

/** A role entry that the bound candidate run's completion (Cc) records for an upstream (policy
  * section 2.1): `IDENTIFIER`, `DBLP_EXTRACT` or `SOURCE_NORMALIZE`.
  */
final case class RecordedUpstream(
    runId: String,
    snapshot: String,
    policyVersion: Option[String],
    evidenceClass: String,
    completionSha256: String
)

/** What `openCandidate` exposes of a candidate run that it opened (Cc, CO and PC of section 2.2).
  * `completionSha256` is the SHA-256 of the completion bytes the gate accepted, in the hash form.
  */
final case class CandidateRunRead(
    runId: String,
    snapshot: String,
    blockingPolicyVersion: String,
    featureSetVersion: String,
    evidenceClass: String,
    completionSha256: String,
    identifier: Option[RecordedUpstream],
    dblpExtract: Option[RecordedUpstream],
    sourceNormalize: Option[RecordedUpstream],
    candidates: Vector[PublishedCandidate],
    sidesMention: RecordedCounter,
    withoutCandidateNoCrossSourcePartner: RecordedCounter,
    withoutCandidateOverCap: RecordedCounter,
    withoutCandidateAllPartnersWithheld: RecordedCounter,
    partnersWithWithheld: RecordedCounter
)

/** What `openIdentifier` exposes of an identifier run that it opened (IC, IO, OBS and GRP). */
final case class IdentifierRunRead(
    runId: String,
    snapshot: String,
    evidenceClass: String,
    completionSha256: String,
    rejectedRecords: Long,
    observations: DecodedLines[ObservationRead],
    groups: DecodedLines[GroupRead],
    notNormalizedOrcid: RecordedCounter,
    notNormalizedOpenAlexAuthor: RecordedCounter
)

/** What `openDblpExtract` (J01) or `openSource` with the outcome rule (J02) exposes (J1, J2, ML and
  * WL of section 2.2). The run of origin of every line is the slot the run is read from.
  */
final case class SourceRunRead(
    runId: String,
    snapshot: String,
    evidenceClass: String,
    completionSha256: String,
    mentions: DecodedLines[AuthorMention],
    works: DecodedLines[WorkRecord]
)

/** Everything the rules decided before computation read (policy section 2.2), as the J11 gate pass
  * gives it. A gate result is `None` when the gate refused the run or was not called because the
  * run its item depends on is unbound (B-2). `decisionReads` holds one read per decision-slot entry
  * of `config`, in the same order. `acceptedPolicySha256` is ACC, which `modules/hadoop` pins; it
  * is an input here and never a constant of core.
  */
final case class ResolutionGatePass(
    config: ResolutionRunConfig,
    policySha256: String,
    acceptedPolicySha256: Set[String],
    decisionReads: Vector[DecisionEntryRead],
    candidate: Option[CandidateRunRead],
    identifier: Option[IdentifierRunRead],
    dblpExtract: Option[SourceRunRead],
    sourceNormalize: Option[SourceRunRead]
)

/** The binding states of policy section 11, "Evaluation scope". */
sealed abstract class BindingState(val wire: String) extends WireEnum

object BindingState extends WireEnumCompanion[BindingState]("BindingState") {
  case object S1 extends BindingState("S1")
  case object S2 extends BindingState("S2")
  case object S3 extends BindingState("S3")
  case object S4 extends BindingState("S4")

  val values: Vector[BindingState] = Vector(S1, S2, S3, S4)
}

/** B-2 binding of the five runs. Each run is bound or unbound; there is no third status. */
final case class Binding(
    decision: Boolean,
    candidate: Boolean,
    identifier: Boolean,
    dblpExtract: Boolean,
    sourceNormalize: Boolean
) {
  def all: Boolean = decision && candidate && identifier && dblpExtract && sourceNormalize

  def unboundCount: Long =
    Vector(decision, candidate, identifier, dblpExtract, sourceNormalize).count(!_).toLong
}

/** One rule whose condition holds, with the number of entries, lines, records, runs or parts that
  * meet it (the J11 typed result's `refusalCounts`; the unit of each rule is stated on
  * `ResolutionRules.evaluate`).
  */
final case class RuleFinding(rule: String, count: Long)

/** The result of the rules decided before computation: the binding state and the refusal listing
  * (distinct rule IDs in ascending numeric order), each with its count. An empty listing means no
  * rule decided before computation holds; X-15 and X-10 are decided later (`ResolutionInvariants`).
  */
final case class PreComputationResult(
    state: BindingState,
    binding: Binding,
    findings: Vector[RuleFinding]
) {
  def listing: Vector[String] = findings.map(_.rule)
  def refused: Boolean = findings.nonEmpty
}

/** A decision line classified by policy section 3, "Decision lines". */
final case class ClassifiedDecisionLines(records: Vector[MatchDecisionV2], nonRecords: Long)

object ResolutionRules {

  /** The four identity options in force (section 5.2), each named exactly once by CFG (X-9). */
  val IdentityOptions: Vector[String] = ResearcherCount.Options

  /** The JSON integer token X-9 requires for `maxClusterMembers` (section 2.2, item (1)). */
  val MaxClusterMembersToken: String = "1024"

  /** The constant of C-6 (section 4.3, OC-1): a constant of this label, never read from CFG. */
  val MaxClusterMembers: Long = 1024L

  /** The accepted observed labels of J01 and J02 (section 2.1, "Observed label"). */
  val DblpLabels: Set[String] = Set("dblp-slice-v1", "dblp-slice-v2")
  val OpenAlexLabels: Set[String] = Set("openalex-slice-v1", "openalex-slice-v2")

  /** The one SYNTHETIC evidence class (X-8, section 7.1). */
  val Synthetic: String = "SYNTHETIC"

  /** Rule IDs in their numeric order. */
  val RuleIds: Vector[String] = (1 to 15).map(i => "X-" + i).toVector

  /** Rule IDs sorted in ascending numeric order (section 11, "Refusal listing"). */
  def sortRules(ids: Vector[String]): Vector[String] =
    ids.distinct.sortBy(id => RuleIds.indexOf(id))

  // ---- Decision lines ---------------------------------------------------------------------------

  /** Classifies decision lines: a line is a decision record exactly when `MatchDecisionV2.readLine`
    * gives Right (strict UTF-8, every structural rule of section 3.1, canonical bytes).
    */
  def classifyLines(lines: Vector[Array[Byte]]): ClassifiedDecisionLines = {
    val records = Vector.newBuilder[MatchDecisionV2]
    var non = 0L
    lines.foreach { line =>
      MatchDecisionV2.readLine(line) match {
        case Right(r) => records += r
        case Left(_)  => non += 1L
      }
    }
    ClassifiedDecisionLines(records.result(), non)
  }

  /** The lines of every present listed file of a present completion (DL(e)), whether or not a file
    * has its listed SHA-256. Absent files contribute no line.
    */
  def decisionLines(read: DecisionEntryRead): Vector[Array[Byte]] =
    read match {
      case DecisionEntryRead.Present(_, _, files) =>
        files.flatMap {
          case ListedFileRead.Present(_, _, lines) => lines
          case _                                   => Vector.empty
        }
      case _ => Vector.empty
    }

  // ---- X-1 --------------------------------------------------------------------------------------

  /** The distinct decision-policy versions X-1 reads: for each present (strict) entry, Dc's
    * `decisionPolicyVersion` and that of every decision record among DL(e).
    */
  def presentedVersions(reads: Vector[DecisionEntryRead]): Vector[String] =
    versionsOf(reads, classifyEach(reads))

  /** DL(e) of each entry classified, in entry order; None for an entry that is not present. */
  private def classifyEach(
      reads: Vector[DecisionEntryRead]
  ): Vector[Option[ClassifiedDecisionLines]] =
    reads.map {
      case p: DecisionEntryRead.Present => Some(classifyLines(decisionLines(p)))
      case _                            => None
    }

  private def versionsOf(
      reads: Vector[DecisionEntryRead],
      classified: Vector[Option[ClassifiedDecisionLines]]
  ): Vector[String] = {
    val versions = reads.zip(classified).flatMap {
      case (DecisionEntryRead.Present(dc, _, _), Some(c)) =>
        dc.decisionPolicyVersion +: c.records.map(_.decisionPolicyVersion)
      case _ => Vector.empty
    }
    UnsignedUtf8.sorted(versions.distinct)
  }

  /** X-1's condition: two or more decision-slot entries, or two or more distinct versions. */
  def x1(config: ResolutionRunConfig, reads: Vector[DecisionEntryRead]): Option[RuleFinding] =
    x1Of(config, reads, classifyEach(reads))

  /** X-1 over entries already classified; `classified` is read only with fewer than two entries. */
  private def x1Of(
      config: ResolutionRunConfig,
      reads: Vector[DecisionEntryRead],
      classified: => Vector[Option[ClassifiedDecisionLines]]
  ): Option[RuleFinding] = {
    val entries = config.decision.size.toLong
    if (entries >= 2L) Some(RuleFinding("X-1", entries))
    else {
      val versions = versionsOf(reads, classified).size.toLong
      if (versions >= 2L) Some(RuleFinding("X-1", versions)) else None
    }
  }

  /** One gate pass with its decision lines classified at most once (record 374: one decoding per
    * `evaluate`). Every rule below reads the same classification; results equal those of the public
    * functions, which each build their own view.
    */
  private final class PassView(val pass: ResolutionGatePass) {
    lazy val classified: Vector[Option[ClassifiedDecisionLines]] =
      classifyEach(pass.decisionReads)
    lazy val x1: Option[RuleFinding] = x1Of(pass.config, pass.decisionReads, classified)

    /** The bound decision entry with its classified lines (the entry is the only one). */
    lazy val boundDecision: Option[(DecisionEntryRead.Present, ClassifiedDecisionLines)] =
      boundDecisionOf(pass, x1.isDefined).flatMap(p => classified.headOption.flatten.map(p -> _))

    lazy val binding: Binding = bindingOf(pass, boundDecision.map(_._1))

    lazy val state: (BindingState, Binding) =
      if (x1.isDefined) (BindingState.S1, binding)
      else if (!binding.all) (BindingState.S2, binding)
      else if (pass.identifier.exists(_.rejectedRecords > 0L)) (BindingState.S3, binding)
      else (BindingState.S4, binding)

    lazy val boundRuns: Option[BoundRuns] =
      if (state._1 != BindingState.S4) None
      else
        for {
          d <- boundDecision
          c <- pass.candidate
          i <- pass.identifier
          j1 <- pass.dblpExtract
          j2 <- pass.sourceNormalize
        } yield BoundRuns(d._1.completion, d._1.completionSha256, d._2, c, i, j1, j2)
  }

  // ---- B-2 --------------------------------------------------------------------------------------

  /** The observed label of a J01 or J02 run (section 2.1): the set of `provenance.policyVersion`
    * values of every decoding `works` line (the work's and each embedded mention's) and every
    * decoding `mentions` line. The own value is its one member when the run has at least one
    * decoding `works` line and the set is exactly one label of `accepted`; otherwise None. A line
    * carrying no `policyVersion` makes the set hold "no label", so the run has no own value.
    */
  def observedLabel(run: SourceRunRead, accepted: Set[String]): Option[String] =
    if (run.works.decoded.isEmpty) None
    else {
      val labels: Vector[Option[String]] =
        run.works.decoded.flatMap(w =>
          w.provenance.policyVersion +: w.authors.map(_.provenance.policyVersion)
        ) ++ run.mentions.decoded.map(_.provenance.policyVersion)
      labels.distinct match {
        case Vector(Some(label)) if accepted.contains(label) => Some(label)
        case _                                               => None
      }
    }

  private def roleEntry(dc: DecisionRunCompletion, role: DcRole): Option[DcRoleEntry] =
    dc.upstreams.filter(_.role == role) match {
      case Vector(one) => Some(one)
      case _           => None
    }

  /** The one decision-slot entry's present completion when the decision run is bound (B-2 item 1):
    * exactly one entry, X-1 does not hold, the completion present (its outcome accepted), it names
    * the entry's RunId and snapshot, and every listed file is present with its SHA-256.
    */
  def boundDecision(pass: ResolutionGatePass): Option[DecisionEntryRead.Present] =
    new PassView(pass).boundDecision.map(_._1)

  /** `boundDecision` with X-1's result given (read only when there is exactly one entry). */
  private def boundDecisionOf(
      pass: ResolutionGatePass,
      x1Holds: => Boolean
  ): Option[DecisionEntryRead.Present] =
    if (pass.config.decision.size != 1 || x1Holds) None
    else {
      val entry = pass.config.decision.head
      pass.decisionReads match {
        case Vector(p @ DecisionEntryRead.Present(dc, _, files)) =>
          val listed = dc.files.map(f => f.path -> f.sha256).toMap
          val namesEntry = dc.runId.value == entry.runId && dc.snapshot == entry.snapshot
          val everyPresent =
            dc.files.map(_.path).distinct.size == dc.files.size &&
              files.map(_.path).toSet == listed.keySet &&
              files.size == listed.size &&
              files.forall {
                case ListedFileRead.Present(path, sha, _) => listed.get(path).contains(sha)
                case _                                    => false
              }
          if (namesEntry && everyPresent) Some(p) else None
        case _ => None
      }
    }

  private def equalsBoth(
      own: String,
      recorded: Option[RecordedUpstream],
      dcEntry: Option[DcRoleEntry],
      fromCc: RecordedUpstream => String,
      fromDc: DcRoleEntry => String
  ): Boolean =
    own != null && recorded.exists(r => fromCc(r) == own) && dcEntry.exists(d => fromDc(d) == own)

  /** B-2 over the gate pass: each item only when its predecessor is bound, field by field as
    * section 2.1 names the own and recorded values (path-independent; `runDir` never compared).
    */
  def binding(pass: ResolutionGatePass): Binding = new PassView(pass).binding

  /** `binding` with the bound decision entry given. */
  private def bindingOf(
      pass: ResolutionGatePass,
      decision: Option[DecisionEntryRead.Present]
  ): Binding = {
    val dc = decision.map(_.completion)
    val candidate: Option[CandidateRunRead] =
      for {
        d <- dc
        c <- pass.candidate
        if pass.config.candidate.size == 1
        e = d.candidate
        if c.runId == e.runId.value && c.snapshot == e.snapshot &&
          c.blockingPolicyVersion == e.blockingPolicyVersion &&
          c.featureSetVersion == e.featureSetVersion && c.evidenceClass == e.evidenceClass &&
          c.completionSha256 == e.completionSha256
      } yield c

    def upstream(
        slot: Vector[RunConfigEntry],
        role: DcRole,
        recorded: CandidateRunRead => Option[RecordedUpstream],
        own: Option[(String, String, Option[String], String, String)]
    ): Boolean =
      (for {
        d <- dc
        c <- candidate
        o <- own
        if slot.size == 1
      } yield {
        val (runId, snapshot, label, evidenceClass, sha) = o
        val rec = recorded(c)
        val dcEntry = roleEntry(d, role)
        val labelOk = label match {
          case None    => role == DcRole.Identifier
          case Some(l) =>
            rec.exists(_.policyVersion.contains(l)) && dcEntry.exists(_.policyVersion.contains(l))
        }
        equalsBoth(runId, rec, dcEntry, _.runId, _.runId.value) &&
        equalsBoth(snapshot, rec, dcEntry, _.snapshot, _.snapshot) &&
        equalsBoth(evidenceClass, rec, dcEntry, _.evidenceClass, _.evidenceClass) &&
        equalsBoth(sha, rec, dcEntry, _.completionSha256, _.completionSha256) &&
        labelOk
      }).getOrElse(false)

    def sourceOwn(
        run: Option[SourceRunRead],
        accepted: Set[String]
    ): Option[(String, String, Option[String], String, String)] =
      run.flatMap(r =>
        observedLabel(r, accepted).map(l =>
          (r.runId, r.snapshot, Some(l), r.evidenceClass, r.completionSha256)
        )
      )

    val identifierOwn =
      pass.identifier.map(i => (i.runId, i.snapshot, None, i.evidenceClass, i.completionSha256))
    Binding(
      decision = decision.isDefined,
      candidate = candidate.isDefined,
      identifier = upstream(pass.config.identifier, DcRole.Identifier, _.identifier, identifierOwn),
      dblpExtract = upstream(
        pass.config.dblpExtract,
        DcRole.DblpExtract,
        _.dblpExtract,
        sourceOwn(pass.dblpExtract, DblpLabels)
      ),
      sourceNormalize = upstream(
        pass.config.sourceNormalize,
        DcRole.SourceNormalize,
        _.sourceNormalize,
        sourceOwn(pass.sourceNormalize, OpenAlexLabels)
      )
    )
  }

  /** The binding state (section 11, "Evaluation scope"), from B-2 and the two parts of X-2. */
  def state(pass: ResolutionGatePass): (BindingState, Binding) = new PassView(pass).state

  // ---- X-6 and X-9 ------------------------------------------------------------------------------

  /** X-6: inputs presented outside the five slots; the count is their number. */
  def x6(config: ResolutionRunConfig): Option[RuleFinding] =
    if (config.otherInputs.isEmpty) None
    else Some(RuleFinding("X-6", config.otherInputs.size.toLong))

  /** X-9: P's SHA-256 not in ACC; or the options not exactly the four in force, each once; or
    * `maxClusterMembers` not the JSON integer token `1024`. The count is the number of those three
    * parts that hold.
    */
  def x9(pass: ResolutionGatePass): Option[RuleFinding] = {
    val notAccepted = !pass.acceptedPolicySha256.contains(pass.policySha256)
    val named = pass.config.identityOptions.map {
      case WireValue.WString(s) => Some(s)
      case _                    => None
    }
    val optionsOk =
      named.size == IdentityOptions.size && named.flatten.sorted == IdentityOptions.sorted
    val maxOk = pass.config.maxClusterMembers match {
      case Some(WireValue.WNumber(text)) => text == MaxClusterMembersToken
      case _                             => false
    }
    val parts = Vector(notAccepted, !optionsOk, !maxOk).count(identity).toLong
    if (parts == 0L) None else Some(RuleFinding("X-9", parts))
  }

  // ---- The S4 rules -----------------------------------------------------------------------------

  /** The bound runs' contents that the S4 rules and the computation read. */
  final case class BoundRuns(
      decisionCompletion: DecisionRunCompletion,
      decisionCompletionSha256: String,
      decisionLines: ClassifiedDecisionLines,
      candidate: CandidateRunRead,
      identifier: IdentifierRunRead,
      dblp: SourceRunRead,
      openalex: SourceRunRead
  ) {
    def records: Vector[MatchDecisionV2] = decisionLines.records
  }

  /** The bound runs, when the state is S4 (all five bound, `rejectedRecords = 0`). */
  def boundRuns(pass: ResolutionGatePass): Option[BoundRuns] = new PassView(pass).boundRuns

  private def candidateKind(kind: DecisionSubjectKind): Option[SourceSubjectKind] =
    kind match {
      case DecisionSubjectKind.MentionMention => Some(SourceSubjectKind.Mention)
      case DecisionSubjectKind.WorkWork       => Some(SourceSubjectKind.Work)
      case _                                  => None
    }

  /** The key of the published candidate a record cites (X-3): its kind and its endpoints taken in
    * `PairOrder` canonical order. None for a record that can cite no candidate.
    */
  private def citedKey(r: MatchDecisionV2): Option[(SourceSubjectKind, String, String)] =
    candidateKind(r.subjectKind).flatMap { k =>
      PairOrder.canonicalize(r.leftId, r.rightId) match {
        case Right((a, b)) => Some((k, a, b))
        case Left(_)       => None
      }
    }

  private def candidateIndex(
      candidates: Vector[PublishedCandidate]
  ): Map[(SourceSubjectKind, String, String), Vector[PublishedCandidate]] =
    candidates.groupBy(c => (c.subjectKind, c.leftId, c.rightId))

  /** The published candidate a record cites (X-3), under the literal reading (human order `453`
    * section 1; record 380 choice 4): the candidate of the record's subject kind and canonical
    * pair, only when it is the unique published candidate of that kind and pair. When the bound
    * candidate run publishes two or more of one kind and pair, a record on that pair cites none of
    * them, whatever its `candidateId`. None for a record that cites no candidate.
    */
  private def citedCandidate(
      index: Map[(SourceSubjectKind, String, String), Vector[PublishedCandidate]],
      r: MatchDecisionV2
  ): Option[PublishedCandidate] =
    citedKey(r).flatMap(index.get).flatMap {
      case Vector(one) => Some(one)
      case _           => None
    }

  /** X-3: records that cite no published candidate (including every record on a pair whose kind and
    * pair the bound candidate run publishes two or more candidates for), or whose `candidateId` is
    * not the ID of the candidate they cite. The count is the number of such records.
    */
  def x3(runs: BoundRuns): Option[RuleFinding] = {
    val index = candidateIndex(runs.candidate.candidates)
    val n = runs.records.count { r =>
      citedCandidate(index, r) match {
        case Some(c) => !r.candidateId.contains(c.candidateId)
        case None    => true
      }
    }
    if (n == 0) None else Some(RuleFinding("X-3", n.toLong))
  }

  /** X-4: published candidates cited (X-3) by no record; the count is their number. A candidate
    * that is not the unique one of its kind and pair is cited by no record (record 380 choice 4).
    */
  def x4(runs: BoundRuns): Option[RuleFinding] = {
    val index = candidateIndex(runs.candidate.candidates)
    val cited = runs.records
      .flatMap(r => citedCandidate(index, r))
      .map(c => (c.subjectKind, c.leftId, c.rightId))
      .toSet
    val n =
      runs.candidate.candidates.count(c => !cited.contains((c.subjectKind, c.leftId, c.rightId)))
    if (n == 0) None else Some(RuleFinding("X-4", n.toLong))
  }

  /** The mention IDs of B-3 (decoding `mentions` lines of the bound J01 and J02 runs). */
  def mentionIds(runs: BoundRuns): Set[String] =
    (runs.dblp.mentions.decoded ++ runs.openalex.mentions.decoded).map(_.mentionId.value).toSet

  private val AnchorNamespaces: Set[IdentifierNamespace] =
    Set(IdentifierNamespace.Orcid, IdentifierNamespace.OpenAlexAuthor)

  /** X-5: records with an endpoint outside the bound runs for their kind, MENTION_RESEARCHER
    * records, and `orcid` or `openalex-author` observations whose subject is not a mention of B-3.
    * The count is the number of such records plus such observations.
    */
  def x5(runs: BoundRuns): Option[RuleFinding] = {
    val mentions = mentionIds(runs)
    val works = (runs.dblp.works.decoded ++ runs.openalex.works.decoded).map(_.workId.value).toSet
    val records = runs.records.count { r =>
      r.subjectKind match {
        case DecisionSubjectKind.MentionMention =>
          !mentions.contains(r.leftId) || !mentions.contains(r.rightId)
        case DecisionSubjectKind.WorkWork =>
          !works.contains(r.leftId) || !works.contains(r.rightId)
        case _ => true
      }
    }
    val observations = runs.identifier.observations.decoded.count(o =>
      AnchorNamespaces.contains(o.namespace) &&
        !(o.subjectKind == SourceSubjectKind.Mention && mentions.contains(o.subjectId))
    )
    val n = (records + observations).toLong
    if (n == 0L) None else Some(RuleFinding("X-5", n))
  }

  /** X-7: input integrity. The count is the number of lines that meet it: decision lines that are
    * not records; undecodable `mentions`, `works`, `observations` and `groups` lines; and decoded
    * mention lines that share one (workId, position) with another, whose `provenance.sources` is
    * not exactly one entry of their run of origin, or whose `workId` is carried by no decoding
    * `works` line of their run of origin or by more than one (each such line counted once).
    */
  def x7(runs: BoundRuns): Option[RuleFinding] = {
    val undecodable = runs.decisionLines.nonRecords + runs.dblp.mentions.undecodable +
      runs.openalex.mentions.undecodable + runs.dblp.works.undecodable +
      runs.openalex.works.undecodable + runs.identifier.observations.undecodable +
      runs.identifier.groups.undecodable
    val all = origins(runs)
    val slots = all.groupBy { case (m, _) => (m.workId.value, m.position) }
    val sharedSlots = slots.filter(_._2.size > 1).keySet
    def worksOf(run: SourceRunRead): Map[String, Int] =
      run.works.decoded.groupBy(_.workId.value).map { case (k, v) => k -> v.size }
    val dblpWorks = worksOf(runs.dblp)
    val openalexWorks = worksOf(runs.openalex)
    val badMentions = all.count { case (m, origin) =>
      val works = if (origin == SourceType.Dblp) dblpWorks else openalexWorks
      sharedSlots.contains((m.workId.value, m.position)) ||
      m.provenance.sources.size != 1 || m.provenance.sources.head.sourceType != origin ||
      works.getOrElse(m.workId.value, 0) != 1
    }
    val n = undecodable + badMentions.toLong
    if (n == 0L) None else Some(RuleFinding("X-7", n))
  }

  /** Every decoded mention line of B-3 with its run of origin. */
  def origins(runs: BoundRuns): Vector[(AuthorMention, SourceType)] =
    runs.dblp.mentions.decoded.map(m => (m, SourceType.Dblp: SourceType)) ++
      runs.openalex.mentions.decoded.map(m => (m, SourceType.OpenAlex: SourceType))

  /** The five bound runs' own evidence classes (section 2.1), in role order. */
  def ownClasses(runs: BoundRuns): Vector[String] =
    Vector(
      runs.candidate.evidenceClass,
      runs.dblp.evidenceClass,
      runs.decisionCompletion.evidenceClass,
      runs.identifier.evidenceClass,
      runs.openalex.evidenceClass
    )

  /** X-8: SYNTHETIC mixed with any other class; the count is the number of non-SYNTHETIC runs. */
  def x8(runs: BoundRuns): Option[RuleFinding] = {
    val classes = ownClasses(runs)
    val real = classes.count(_ != Synthetic)
    if (classes.contains(Synthetic) && real > 0) Some(RuleFinding("X-8", real.toLong)) else None
  }

  /** X-11: pair records whose endpoints are not in `PairOrder` canonical order. */
  def x11(runs: BoundRuns): Option[RuleFinding] = {
    val n = runs.records.count(r =>
      DecisionSubjectKind.isPairKind(r.subjectKind) && !PairOrder.isCanonical(r.leftId, r.rightId)
    )
    if (n == 0) None else Some(RuleFinding("X-11", n.toLong))
  }

  /** X-12: records that share one `md2` ID with a record of different bytes; the count is the
    * number of records in such groups.
    */
  def x12(runs: BoundRuns): Option[RuleFinding] = {
    val n = runs.records
      .groupBy(_.decisionId.value)
      .values
      .filter(group => group.map(r => MatchDecisionV2.write(r)).distinct.size > 1)
      .map(_.size)
      .sum
    if (n == 0) None else Some(RuleFinding("X-12", n.toLong))
  }

  /** The single run of origin of each mention ID; an ID carried by lines of both runs has none. */
  def originOf(runs: BoundRuns): Map[String, SourceType] =
    origins(runs)
      .groupBy(_._1.mentionId.value)
      .flatMap { case (id, lines) =>
        lines.map(_._2).distinct match {
          case Vector(one) => Some(id -> one)
          case _           => None
        }
      }

  /** X-13: MENTION_MENTION records whose two endpoints have one single run of origin. */
  def x13(runs: BoundRuns): Option[RuleFinding] = {
    val origin = originOf(runs)
    val n = runs.records.count { r =>
      val sameSource = (origin.get(r.leftId), origin.get(r.rightId)) match {
        case (Some(a), Some(b)) => a == b
        case _                  => false
      }
      r.subjectKind == DecisionSubjectKind.MentionMention && sameSource
    }
    if (n == 0) None else Some(RuleFinding("X-13", n.toLong))
  }

  /** X-14: ACCEPTED records with `matchPath` `LLM_ADJUDICATED`. */
  def x14(runs: BoundRuns): Option[RuleFinding] = {
    val n = runs.records.count(r =>
      r.outcome == MatchOutcome.Accepted && r.matchPath.contains(MatchPath.LlmAdjudicated)
    )
    if (n == 0) None else Some(RuleFinding("X-14", n.toLong))
  }

  // ---- Listing ----------------------------------------------------------------------------------

  /** The rules decided before computation, evaluated by binding state (section 11): S1 X-1, X-6,
    * X-9; S2 and S3 also X-2; S4 X-3 to X-9 and X-11 to X-14 (X-1 and X-2 do not hold there).
    *
    * Count units: X-1 the decision-slot entries when two or more, else the distinct versions; X-2
    * the unbound runs, plus one for the rejected-records part; X-6 the presented inputs; X-9 the
    * parts that hold (1 to 3); X-3, X-11 to X-14 the records; X-4 the candidates; X-5 records plus
    * observations; X-7 the lines (see `x7`); X-8 the runs recording a class other than SYNTHETIC.
    *
    * Throws `IllegalStateException` instead of returning when S4 holds but the bound runs cannot be
    * assembled (unreachable: see `s4Findings`), so the S4 rules are never silently skipped.
    */
  def evaluate(pass: ResolutionGatePass): PreComputationResult = {
    // One view: the decision lines are classified at most once per evaluation.
    val view = new PassView(pass)
    val (s, b) = view.state
    val common = Vector(x6(pass.config), x9(pass)).flatten
    val findings: Vector[RuleFinding] = s match {
      case BindingState.S1                   => view.x1.toVector ++ common
      case BindingState.S2 | BindingState.S3 =>
        val rejected =
          if (b.identifier && pass.identifier.exists(_.rejectedRecords > 0L)) 1L else 0L
        RuleFinding("X-2", b.unboundCount + rejected) +: common
      case BindingState.S4 => s4Findings(view.boundRuns) ++ common
    }
    val sorted = findings.sortBy(f => RuleIds.indexOf(f.rule))
    PreComputationResult(s, b, sorted)
  }

  /** The S4 rules X-3 to X-5, X-7, X-8 and X-11 to X-14 over the bound runs. State S4 means all
    * five runs are bound, so `runs` is always defined there; if it were not, the S4 rules could not
    * be evaluated, and this fails closed with an `IllegalStateException` (an operational stop of
    * the driver, never an empty listing that would let the run go on to computation).
    */
  private[domain] def s4Findings(runs: Option[BoundRuns]): Vector[RuleFinding] =
    runs match {
      case Some(r) =>
        Vector(
          x3(r),
          x4(r),
          x5(r),
          x7(r),
          x8(r),
          x11(r),
          x12(r),
          x13(r),
          x14(r)
        ).flatten
      case None =>
        throw new IllegalStateException(
          "binding state S4 without bound runs: the S4 rules cannot be evaluated"
        )
    }

}
