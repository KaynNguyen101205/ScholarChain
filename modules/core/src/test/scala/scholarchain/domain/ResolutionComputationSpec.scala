package scholarchain.domain

import org.scalatest.funsuite.AnyFunSuite

import ResolutionFixtures._

/** A SYNTHETIC world for the pure resolution functions (work order 5A-DE-I3). Every expectation
  * here is derived by hand from the policy text for the stated world; none is read from the
  * independent reference. Shared test source for core and core212.
  */
object ResolutionWorld {
  val Policy: String = "sha256:" + ("ab" * 32)
  val A1: String = "A9000000101"
  val A2: String = "A9000000202"
  private val dc = ResolutionDocumentSamples.completion
  private def role(r: DcRole) = dc.upstreams.find(_.role == r).get

  def hex32(seed: String): String = {
    val d = java.security.MessageDigest.getInstance("SHA-256").digest(Utf8.encode(seed))
    d.take(16).map(b => "%02x".format(b & 0xff)).mkString
  }

  private def prov(src: SourceRef, label: String): Provenance =
    ok(
      Provenance.create(
        "synthetic.upstream",
        Vector(src),
        None,
        runId("5a0d01"),
        Some(label),
        None,
        None,
        None
      )
    )

  final case class W(
      source: SourceType,
      key: String,
      year: Option[Int],
      names: Vector[String],
      suffixes: Map[Int, String] = Map.empty
  ) {
    val label: String = if (source == SourceType.Dblp) "dblp-slice-v1" else "openalex-slice-v1"
    val src: SourceRef =
      ok(SourceRef.create(source, if (source == SourceType.Dblp) SnapDblp else SnapOa, key))
    val id: WorkId = ok(StableIds.workId(source, key))
    val mentions: Vector[AuthorMention] = names.zipWithIndex.map { case (n, i) =>
      ok(
        AuthorMention.create(
          ok(StableIds.mentionId(id, i, n)),
          id,
          i,
          n,
          ok(TextNormalization.folded(n)),
          suffixes.get(i),
          Vector.empty,
          Vector.empty,
          prov(src, label)
        )
      )
    }
    val record: WorkRecord = ok(
      WorkRecord.create(
        id,
        source,
        key,
        "A Synthetic Study",
        "a synthetic study",
        year,
        None,
        None,
        None,
        None,
        Vector.empty,
        mentions,
        None,
        prov(src, label)
      )
    )
  }

  val dw1: W =
    W(SourceType.Dblp, "conf/syn/One2024", Some(2024), Vector("Ada Example", "Bo Example"))
  val dw2: W = W(SourceType.Dblp, "conf/syn/Two2023", None, Vector("Cy Example", "Di Example"))
  val ow1: W =
    W(SourceType.OpenAlex, "W9000000001", Some(2024), Vector("Ada Example", "Bo Example"))
  val ow2: W = W(SourceType.OpenAlex, "W9000000002", Some(2023), Vector("Cy Example"))
  val d1 :: d2 :: Nil = dw1.mentions.map(_.mentionId.value).toList
  val d3 :: d4 :: Nil = dw2.mentions.map(_.mentionId.value).toList
  val o1 :: o2 :: Nil = ow1.mentions.map(_.mentionId.value).toList
  val o3: String = ow2.mentions.head.mentionId.value

  def candId(a: String, b: String): MatchCandidateId = ok(
    MatchCandidateId.parse("mc1:" + hex32(a + b))
  )

  def decision(
      a: String,
      b: String,
      outcome: MatchOutcome,
      path: MatchPath = MatchPath.Probabilistic,
      digest: String = "0" * 64,
      cand: Option[MatchCandidateId] = None,
      kind: DecisionSubjectKind = DecisionSubjectKind.MentionMention,
      version: String = DecisionPolicy
  ): MatchDecisionV2 = {
    val (l, r) = ok(PairOrder.canonicalize(a, b))
    ok(
      MatchDecisionV2.pair(
        kind,
        l,
        r,
        outcome,
        path,
        cand.getOrElse(candId(l, r)),
        version,
        SnapDblp,
        SnapOa,
        digest,
        Vector("synthetic-rule"),
        DecisionScoring.empty,
        ExactSamples.exactProv(dblpSource())
      )
    )
  }

  def candidate(d: MatchDecisionV2): PublishedCandidate =
    PublishedCandidate(candId(d.leftId, d.rightId), SourceSubjectKind.Mention, d.leftId, d.rightId)

  def obs(subject: String, ns: IdentifierNamespace, value: String): ObservationRead =
    ObservationRead(
      ok(ExactObservationId.parse("eio1:" + hex32(subject + ns.wire + value))),
      ns,
      value,
      SourceSubjectKind.Mention,
      subject
    )

  /** The baseline: (d1, o1) ACC with o1 carrying A1 (minted); (d2, o2) ACC, no OpenAlex author ID
    * (unanchored); (d3, o3) REJ (covered, all rejected); d4 no candidate (uncovered).
    */
  val baseDecisions: Vector[MatchDecisionV2] = Vector(
    decision(d1, o1, MatchOutcome.Accepted),
    decision(d2, o2, MatchOutcome.Accepted),
    decision(d3, o3, MatchOutcome.Rejected)
  )
  val baseObservations: Vector[ObservationRead] = Vector(
    obs(o1, IdentifierNamespace.OpenAlexAuthor, A1)
  )

  final case class Spec(
      decisions: Vector[MatchDecisionV2] = baseDecisions,
      extraLines: Vector[Array[Byte]] = Vector.empty,
      candidates: Option[Vector[PublishedCandidate]] = None,
      observations: Vector[ObservationRead] = baseObservations,
      works: Vector[W] = Vector(dw1, dw2, ow1, ow2),
      config: ResolutionRunConfig = ResolutionDocumentSamples.config,
      accepted: Set[String] = Set(Policy),
      identifierClass: String = "SYNTHETIC",
      rejected: Long = 0L,
      candidateGate: Boolean = true,
      decisionReads: Option[Vector[DecisionEntryRead]] = None,
      noCrossSourcePartner: Long = 1L,
      groups: Vector[GroupRead] = Vector.empty
  ) {
    def lines: Vector[Array[Byte]] =
      decisions.map(d => ResolutionWire.encodeLine(MatchDecisionV2, d)) ++ extraLines

    def pass: ResolutionGatePass = {
      val read = DecisionEntryRead.Present(
        dc,
        "sha256:" + ("cd" * 32),
        Vector(
          ListedFileRead.Present(dc.files(0).path, dc.files(0).sha256, lines),
          ListedFileRead.Present(dc.files(1).path, dc.files(1).sha256, Vector.empty)
        )
      )
      def rec(r: DcRole, cls: String) = {
        val e = role(r)
        Some(
          RecordedUpstream(
            e.runId.value,
            e.snapshot,
            e.policyVersion.orElse(Some("synthetic-identifier-label-v0")),
            cls,
            e.completionSha256
          )
        )
      }
      def dcWith(r: DcRole, cls: String) = role(r).copy(evidenceClass = cls)
      val dcRead =
        if (identifierClass == "SYNTHETIC") read
        else {
          val changed = ok(
            DecisionRunCompletion.create(
              dc.runId,
              dc.snapshot,
              dc.decisionPolicyVersion,
              dc.evidenceClass,
              dc.files,
              dc.candidate,
              dc.upstreams.map(u =>
                if (u.role == DcRole.Identifier) dcWith(DcRole.Identifier, identifierClass) else u
              ),
              dc.records,
              dc.producer,
              dc.jobs
            )
          )
          read.copy(completion = changed)
        }
      val c = dc.candidate
      def src(w: Vector[W]) = DecodedLines(w.map(_.record), 0L)
      val dblp = works.filter(_.source == SourceType.Dblp)
      val oa = works.filter(_.source == SourceType.OpenAlex)
      val mentionCount = works.map(_.mentions.size.toLong).sum
      ResolutionGatePass(
        config,
        Policy,
        accepted,
        decisionReads.getOrElse(Vector(dcRead)),
        if (!candidateGate) None
        else
          Some(
            CandidateRunRead(
              c.runId.value,
              c.snapshot,
              c.blockingPolicyVersion,
              c.featureSetVersion,
              c.evidenceClass,
              c.completionSha256,
              rec(DcRole.Identifier, identifierClass),
              rec(DcRole.DblpExtract, "SYNTHETIC"),
              rec(DcRole.SourceNormalize, "SYNTHETIC"),
              candidates.getOrElse(decisions.map(candidate).distinct),
              RecordedCounter.Value(mentionCount),
              RecordedCounter.Value(noCrossSourcePartner),
              RecordedCounter.Value(0L),
              RecordedCounter.Value(0L),
              RecordedCounter.NotRecorded
            )
          ),
        Some(
          IdentifierRunRead(
            role(DcRole.Identifier).runId.value,
            role(DcRole.Identifier).snapshot,
            identifierClass,
            role(DcRole.Identifier).completionSha256,
            rejected,
            DecodedLines(observations, 0L),
            DecodedLines(groups, 0L),
            RecordedCounter.Value(0L),
            RecordedCounter.OtherForm
          )
        ),
        Some(
          SourceRunRead(
            role(DcRole.DblpExtract).runId.value,
            SnapDblp,
            "SYNTHETIC",
            role(DcRole.DblpExtract).completionSha256,
            DecodedLines(dblp.flatMap(_.mentions), 0L),
            src(dblp)
          )
        ),
        Some(
          SourceRunRead(
            role(DcRole.SourceNormalize).runId.value,
            SnapOa,
            "SYNTHETIC",
            role(DcRole.SourceNormalize).completionSha256,
            DecodedLines(oa.flatMap(_.mentions), 0L),
            src(oa)
          )
        )
      )
    }

    def context: ResolutionRunContext = ResolutionRunContext(Rid, Policy, config, Some(67108864L))

    def model: ResolutionModel =
      ResolutionModel.compute(ResolutionRules.boundRuns(pass).get, context)
  }
}

class ResolutionComputationSpec extends AnyFunSuite {
  import ResolutionWorld._

  private def listing(s: Spec): Vector[String] = ResolutionRules.evaluate(s.pass).listing

  private def written(m: ResolutionModel): ResolutionWritten =
    ResolutionInvariants.writtenFromModel(m, Some(ResolutionProducers.expectedCompletion(m)))

  test(
    "baseline: S4, no rule before computation, the classes of section 6.1 and no invariant fails"
  ) {
    val s = Spec()
    val r = ResolutionRules.evaluate(s.pass)
    assert(r.state == BindingState.S4 && r.listing.isEmpty)
    val m = s.model
    val cls = m.mentions.map(x => x.mentionId -> x.mentionClass).toMap
    assert(cls(d1) == MentionClass.Mapped && cls(o1) == MentionClass.Mapped)
    assert(
      cls(d2) == MentionClass.Unresolved && m.byMention(d2).reasons == Vector(
        "UNANCHORED_COMPONENT"
      )
    )
    assert(cls(d3) == MentionClass.CoveredAllRejected && cls(o3) == MentionClass.CoveredAllRejected)
    assert(
      cls(d4) == MentionClass.Uncovered && m.byMention(d4).reasons == Vector(
        "UNCOVERED_REASON_RUN_LEVEL_ONLY"
      )
    )
    val rid = ok(AnchorKey.create(SourceType.OpenAlex, A1))
    assert(m.researchers.flatMap(_.researcherId) == Vector(StableIds.researcherIdFromAnchor(rid)))
    val out = ResolutionProducers.outputs(m)
    assert(
      Vector(
        out.authorships,
        out.membership,
        out.derivedDecisions,
        out.researchers,
        out.reviewItems
      )
        .forall(_.forall(_.isRight)) && out.counts.isRight
    )
    assert(out.authorships.size == 7 && out.derivedDecisions.size == 2 && out.reviewItems.isEmpty)
    val years = out.authorships.collect { case Right(a) => a.mentionId.value -> a.year }.toMap
    assert(years(d1) == Some(2024) && years(d3).isEmpty && years(o3) == Some(2023))
    assert(out.authorships.collect { case Right(a) => a.confidence }.forall(_.isEmpty))
    assert(ResolutionInvariants.evaluate(m, written(m)).listing.isEmpty)
    val all = out.counts.toOption.get.rows.find(_.row == "ALL").get
    assert(all.cells("mentions") == "7" && all.cells("mentionsMapped") == "2")
    assert(all.cells("mentionsSeen") == "7" && all.cells("componentsUnanchored") == "1")
  }

  test("X-9: while DRAFT (ACC empty) the baseline listing is exactly [X-9]") {
    assert(listing(Spec(accepted = Set.empty)) == Vector("X-9"))
    val cfg = ResolutionDocumentSamples.config
    val noOption = ok(
      ResolutionRunConfig.create(
        cfg.decision,
        cfg.candidate,
        cfg.identifier,
        cfg.dblpExtract,
        cfg.sourceNormalize,
        cfg.identityOptions.dropRight(1),
        cfg.maxClusterMembers,
        cfg.otherInputs
      )
    )
    assert(listing(Spec(config = noOption)) == Vector("X-9"))
    for (t <- Vector("1024.0", "1.024e3", "-1024"))
      assert(
        listing(
          Spec(config =
            ok(
              ResolutionRunConfig.create(
                cfg.decision,
                cfg.candidate,
                cfg.identifier,
                cfg.dblpExtract,
                cfg.sourceNormalize,
                cfg.identityOptions,
                Some(WireValue.WNumber(t)),
                cfg.otherInputs
              )
            )
          )
        )
          == Vector("X-9")
      )
  }

  test("S1, S2, S3 and X-6: binding states and their evaluation scope") {
    val cfg = ResolutionDocumentSamples.config
    val two = ok(
      ResolutionRunConfig.create(
        cfg.decision ++ cfg.decision,
        cfg.candidate,
        cfg.identifier,
        cfg.dblpExtract,
        cfg.sourceNormalize,
        cfg.identityOptions,
        cfg.maxClusterMembers,
        Vector(WireValue.WString("orcid-doi-listings"))
      )
    )
    val s1 = Spec(config = two, accepted = Set.empty)
    val reads = Spec().pass.decisionReads
    val r1 = ResolutionRules.evaluate(s1.copy(decisionReads = Some(reads ++ reads)).pass)
    assert(r1.state == BindingState.S1 && r1.listing == Vector("X-1", "X-6", "X-9"))
    val r2 = ResolutionRules.evaluate(Spec(candidateGate = false).pass)
    assert(
      r2.state == BindingState.S2 && r2.listing == Vector("X-2") && r2.findings.head.count == 4L
    )
    val absent =
      ResolutionRules.evaluate(Spec(decisionReads = Some(Vector(DecisionEntryRead.Absent))).pass)
    assert(absent.state == BindingState.S2 && absent.findings.head.count == 5L)
    val r3 = ResolutionRules.evaluate(Spec(rejected = 1L).pass)
    assert(r3.state == BindingState.S3 && r3.listing == Vector("X-2"))
  }

  test("S4 rules X-3, X-4, X-5, X-7, X-8, X-12, X-13 and X-14, each alone") {
    val wrongCand = baseDecisions.updated(
      0,
      decision(d1, o1, MatchOutcome.Accepted, cand = Some(candId("x", "y")))
    )
    assert(
      listing(
        Spec(decisions = wrongCand, candidates = Some(baseDecisions.map(candidate)))
      ) == Vector("X-3")
    )
    assert(
      listing(
        Spec(decisions = baseDecisions.drop(1), candidates = Some(baseDecisions.map(candidate)))
      ) ==
        Vector("X-4")
    )
    assert(
      listing(
        Spec(observations =
          baseObservations :+ obs(
            "mnt1:" + hex32("none"),
            IdentifierNamespace.Orcid,
            "0000-0002-1825-0097"
          )
        )
      ) == Vector("X-5")
    )
    assert(listing(Spec(extraLines = Vector(Utf8.encode("not a decision")))) == Vector("X-7"))
    assert(listing(Spec(identifierClass = "REAL_SAMPLE_DERIVED")) == Vector("X-8"))
    val collide = baseDecisions :+ decision(d1, o1, MatchOutcome.Rejected)
    assert(listing(Spec(decisions = collide)) == Vector("X-12"))
    assert(
      listing(Spec(decisions = baseDecisions :+ decision(d1, d2, MatchOutcome.Rejected))) == Vector(
        "X-13"
      )
    )
    val llm =
      baseDecisions.updated(0, decision(d1, o1, MatchOutcome.Accepted, MatchPath.LlmAdjudicated))
    assert(listing(Spec(decisions = llm)) == Vector("X-14"))
    val llmRejected =
      baseDecisions.updated(2, decision(d3, o3, MatchOutcome.Rejected, MatchPath.LlmAdjudicated))
    assert(listing(Spec(decisions = llmRejected)).isEmpty)
  }

  test("X-11: a reversed pair record is listed, and cites its candidate in canonical order") {
    val runs = ResolutionRules.boundRuns(Spec().pass).get
    val d = baseDecisions.head
    val fields = MatchDecisionV2.toWire(d) match {
      case WireValue.WObject(f) => f; case _ => fail()
    }
    val id = ok(
      ResolutionIds.matchDecisionV2Id(
        d.subjectKind,
        d.rightId,
        d.leftId,
        d.dblpSnapshot,
        d.openalexSnapshot,
        d.decisionPolicyVersion,
        d.inputDigest
      )
    )
    val swapped = fields.map {
      case ("leftId", _)     => "leftId" -> WireValue.WString(d.rightId)
      case ("rightId", _)    => "rightId" -> WireValue.WString(d.leftId)
      case ("decisionId", _) => "decisionId" -> WireValue.WString(id.value)
      case other             => other
    }
    // The decoder keeps a reversed pair (section 3), so the line is a decision record and X-11
    // lists it; it cites its candidate in canonical order, so neither X-3 nor X-4 holds.
    val line = Utf8.encode(WireJson.render(WireValue.WObject(swapped)))
    val rev = ok(MatchDecisionV2.readLine(line))
    val s = Spec(
      decisions = baseDecisions.drop(1),
      extraLines = Vector(line),
      candidates = Some(baseDecisions.map(candidate))
    )
    assert(rev.leftId == d.rightId)
    assert(listing(s) == Vector("X-11"))
    val runs2 = ResolutionRules.boundRuns(s.pass).get
    assert(ResolutionRules.x11(runs2).map(_.count).contains(1L) && runs.records.size == 3)
  }

  test("X-15: a member rawName that squashes to the anchor; X-10 is not evaluated then") {
    val ow = W(SourceType.OpenAlex, "W9000000001", Some(2024), Vector(A1, "Bo Example"))
    val o1b = ow.mentions.head.mentionId.value
    val ds = Vector(
      decision(d1, o1b, MatchOutcome.Accepted),
      decision(d2, ow.mentions(1).mentionId.value, MatchOutcome.Accepted),
      decision(d3, o3, MatchOutcome.Rejected)
    )
    val s = Spec(
      decisions = ds,
      works = Vector(dw1, dw2, ow, ow2),
      observations = Vector(obs(o1b, IdentifierNamespace.OpenAlexAuthor, A1))
    )
    assert(listing(s).isEmpty)
    val post =
      ResolutionInvariants.evaluate(s.model, ResolutionInvariants.writtenFromModel(s.model, None))
    assert(post.listing == Vector("X-15") && post.failedInvariants.isEmpty)
  }

  test(
    "X-10: a wrong year, a dropped membership row, an extra review item and a wrong completion"
  ) {
    val m = Spec().model
    val w = written(m)
    val a0 = w.authorships.find(_.mentionId.value == d1).get
    val wrongYear = ok(
      AuthorshipRecord.create(
        a0.workId,
        a0.mentionId,
        a0.position,
        Some(1999),
        a0.researcherId,
        a0.resolution,
        None,
        a0.provenance
      )
    )
    val r1 = ResolutionInvariants.evaluate(
      m,
      w.copy(authorships = w.authorships.filterNot(_ eq a0) :+ wrongYear)
    )
    assert(r1.listing == Vector("X-10") && r1.failedInvariants == Vector("T-12"))
    val r2 = ResolutionInvariants.evaluate(
      m,
      w.copy(membership = w.membership.filterNot(_.mentionId.value == d4))
    )
    assert(r2.failedInvariants.contains("T-7") && r2.failedInvariants.contains("T-14"))
    val r3 = ResolutionInvariants.evaluate(
      m,
      w.copy(completion = w.completion.map(_.copy(producer = "Other")))
    )
    assert(r3.failedInvariants == Vector("T-14"))
    val r4 = ResolutionInvariants.evaluate(
      m,
      w.copy(encodeRefusals = Vector(EncodeRefusal(ResolutionArtifact.DerivedDecisions, d1)))
    )
    assert(r4.failedInvariants == Vector("T-10"))
  }

  test("D10: a null confidence is refused at the boundary and never becomes 0") {
    val m = Spec().model
    val w = written(m)
    val a0 = w.authorships.find(_.mentionId.value == d1).get
    val nullConfidence = ok(
      AuthorshipRecord.create(
        a0.workId,
        a0.mentionId,
        a0.position,
        a0.year,
        a0.researcherId,
        a0.resolution,
        Some(null).asInstanceOf[Option[Double]],
        a0.provenance
      )
    )
    assert(
      ResolutionBoundary.authorshipNullProblems(nullConfidence).map(_.path) == Vector("confidence")
    )
    assert(ResolutionBoundary.encodeAuthorship(nullConfidence).isLeft)
    assert(
      ResolutionBoundary.encodeAuthorship(a0).map(b => new String(b, "UTF-8")) ==
        Right(AuthorshipRecord.write(a0))
    )
    val r = ResolutionInvariants.evaluate(
      m,
      w.copy(authorships =
        w.authorships.filterNot(_ eq a0) :+
          nullConfidence
      )
    )
    assert(r.listing == Vector("X-10") && r.failedInvariants.contains("T-12"))
  }

  test("contradiction checks C-1, C-3, C-5 and C-7, with their facts and review items") {
    val c1 = Vector(
      decision(d1, o1, MatchOutcome.Accepted),
      decision(d2, o2, MatchOutcome.Accepted),
      decision(d2, o1, MatchOutcome.Accepted),
      decision(d1, o2, MatchOutcome.Rejected),
      decision(d3, o3, MatchOutcome.Rejected)
    )
    val m1 = Spec(decisions = c1).model
    val k = m1.components.find(_.members.contains(d1)).get
    assert(k.status == ComponentStatus.Blocked)
    assert(k.fired == Vector(ContradictionCheck.C1, ContradictionCheck.C3))
    assert(
      m1.byMention(o2).reasons == Vector(
        "COMPONENT_CONTRADICTION(C-1)",
        "COMPONENT_CONTRADICTION(C-3)"
      )
    )
    assert(ResolutionProducers.reviewItems(m1).map(_.isRight) == Vector(true))
    assert(ResolutionInvariants.evaluate(m1, written(m1)).listing.isEmpty)
    val c5 = Spec(observations =
      Vector(
        obs(o1, IdentifierNamespace.OpenAlexAuthor, A1),
        obs(d1, IdentifierNamespace.OpenAlexAuthor, A2)
      )
    ).model
    assert(c5.components.find(_.members.contains(d1)).get.fired == Vector(ContradictionCheck.C5))
    val c7 = Spec(observations =
      Vector(
        obs(o1, IdentifierNamespace.OpenAlexAuthor, A1),
        obs(o2, IdentifierNamespace.OpenAlexAuthor, A1)
      )
    ).model
    assert(c7.components.forall(_.fired == Vector(ContradictionCheck.C7)))
    assert(c7.researchers.isEmpty && ResolutionInvariants.evaluate(c7, written(c7)).listing.isEmpty)
  }

  test("D-3 and D-4: same-outcome duplicates collapse, disagreeing ones are CONFLICT") {
    val dup = decision(d3, o3, MatchOutcome.Rejected, digest = "1" * 64)
    val collapsed = Spec(decisions = baseDecisions :+ dup).model
    assert(collapsed.duplicatesCollapsed == 1L && collapsed.duplicatesDisagreeing == 0L)
    val disagree = decision(d3, o3, MatchOutcome.Unresolved, digest = "1" * 64)
    val m = Spec(decisions = baseDecisions :+ disagree).model
    assert(
      m.duplicatesDisagreeing == 1L && m.byMention(d3).reasons == Vector("DUPLICATE_DISAGREES")
    )
    assert(ResolutionInvariants.evaluate(m, written(m)).listing.isEmpty)
  }

  test(
    "no input-order dependence: reversed inputs give the same listing and byte-identical outputs"
  ) {
    val s = Spec(observations =
      baseObservations :+ obs(d1, IdentifierNamespace.Orcid, "0000-0002-1825-0097")
    )
    val r = s.copy(
      decisions = s.decisions.reverse,
      observations = s.observations.reverse,
      works = s.works.reverse
    )
    def bytes(m: ResolutionModel): Vector[String] = {
      val o = ResolutionProducers.outputs(m)
      def sorted[A](v: Vector[Either[Vector[ValidationError], A]], w: A => String) =
        v.collect { case Right(a) => w(a) }.sorted
      sorted(o.authorships, AuthorshipRecord.write) ++ sorted(
        o.membership,
        ResearcherMembership.write
      ) ++
        sorted(o.derivedDecisions, MatchDecisionV2.write) ++ sorted(
          o.researchers,
          CanonicalResearcher.write
        ) ++
        o.counts.toOption.map(ResearcherCount.write).toVector
    }
    assert(listing(s) == listing(r))
    assert(bytes(s.model) == bytes(r.model) && bytes(s.model) == bytes(s.model))
  }

  test("singleton reasons, C-4, ORCID split items with T-11, and a J02 run with no works line") {
    val orcid = "0000-0002-1825-0097"
    val singles = Vector(
      decision(d1, o1, MatchOutcome.Conflict),
      decision(d2, o2, MatchOutcome.Unresolved),
      decision(d3, o3, MatchOutcome.Rejected)
    )
    val m0 = Spec(decisions = singles).model
    assert(m0.byMention(d1).reasons == Vector("PAIR_CONFLICT"))
    assert(m0.byMention(o2).reasons == Vector("DECISION_UNRESOLVED") && m0.components.isEmpty)
    val c4 = Spec(observations =
      baseObservations ++ Vector(
        obs(d1, IdentifierNamespace.Orcid, orcid),
        obs(o1, IdentifierNamespace.Orcid, "0000-0001-5109-3700")
      )
    ).model
    assert(c4.components.find(_.members.contains(d1)).get.fired == Vector(ContradictionCheck.C4))
    val split = Spec(observations =
      Vector(
        obs(o1, IdentifierNamespace.OpenAlexAuthor, A1),
        obs(o2, IdentifierNamespace.OpenAlexAuthor, A2),
        obs(d1, IdentifierNamespace.Orcid, orcid),
        obs(d2, IdentifierNamespace.Orcid, orcid)
      )
    )
    val m = split.model
    assert(
      m.researchers.size == 2 && m.orcidSplits.size == 1 && m.componentsWithSingleAssertedOrcid == 2L
    )
    val items = ResolutionProducers.reviewItems(m).collect { case Right(x) => x }
    assert(items.map(_.kind) == Vector(ReviewItemKind.OrcidSplitAcrossResearchers))
    assert(items.head.orcidObservationIds.map(_.size).contains(2))
    val w = written(m)
    assert(ResolutionInvariants.evaluate(m, w).listing.isEmpty)
    val noItems = ResolutionInvariants.evaluate(m, w.copy(reviewItems = Vector.empty))
    assert(noItems.failedInvariants == Vector("T-13"))
    val noOaWorks =
      Spec(works = Vector(dw1, dw2, ow1.copy(names = Vector.empty), ow2.copy(names = Vector.empty)))
    val emptyOa = noOaWorks.pass.copy(sourceNormalize =
      noOaWorks.pass.sourceNormalize.map(r => r.copy(works = DecodedLines(Vector.empty, 3L)))
    )
    val r = ResolutionRules.evaluate(emptyOa)
    assert(r.state == BindingState.S2 && r.listing == Vector("X-2") && !r.binding.sourceNormalize)
  }

  // ---- Work order 5A-DE-I3b: C-6, C-8, the X-1 version-only path, a T-11 tamper, S4 closed ----

  /** A path of `n` mentions, each alone on its own work, alternating DBLP and OpenAlex, joined by n -
    * 1 ACCEPTED MENTION_MENTION records: one component of `n` members, no anchor.
    */
  private def chain(n: Int): (Vector[W], Vector[MatchDecisionV2]) = {
    val ws = (0 until n).toVector.map { i =>
      if (i % 2 == 0) W(SourceType.Dblp, "conf/syn/Big" + i, Some(2024), Vector("Pat Example"))
      else W(SourceType.OpenAlex, "W8" + "%09d".format(i), Some(2024), Vector("Pat Example"))
    }
    val ids = ws.map(_.mentions.head.mentionId.value)
    (ws, ids.zip(ids.tail).map { case (a, b) => decision(a, b, MatchOutcome.Accepted) })
  }

  test("C-6: 1,025 members is BLOCKED by C-6 alone with its fact; 1,024 members does not fire") {
    val (w5, e5) = chain(1025)
    // Every mention has a published candidate: the candidate run records no uncovered mention.
    val s5 =
      Spec(decisions = e5, observations = Vector.empty, works = w5, noCrossSourcePartner = 0L)
    assert(listing(s5).isEmpty)
    val m5 = s5.model
    assert(m5.components.size == 1)
    val k = m5.components.head
    assert(k.members.size == 1025 && k.status == ComponentStatus.Blocked)
    assert(k.fired == Vector(ContradictionCheck.C6))
    assert(k.facts == Vector(ReviewFact.Oversize(1025L, ResolutionRules.MaxClusterMembers)))
    assert(ResolutionRules.MaxClusterMembers == 1024L)
    assert(
      k.members.forall(x => m5.byMention(x).reasons == Vector("COMPONENT_CONTRADICTION(C-6)"))
    )
    val items = ResolutionProducers.reviewItems(m5).collect { case Right(x) => x }
    assert(items.size == 1 && items.head.kind == ReviewItemKind.ComponentBlocked)
    assert(items.head.facts.contains(Vector(ReviewFact.Oversize(1025L, 1024L))))
    assert(m5.researchers.isEmpty)
    assert(ResolutionInvariants.evaluate(m5, written(m5)).listing.isEmpty)

    val (w4, e4) = chain(1024)
    val m4 =
      Spec(decisions = e4, observations = Vector.empty, works = w4, noCrossSourcePartner = 0L).model
    assert(m4.components.size == 1 && m4.components.head.members.size == 1024)
    assert(m4.components.head.fired.isEmpty)
    assert(m4.components.head.status == ComponentStatus.Unanchored)
    assert(ResolutionInvariants.evaluate(m4, written(m4)).listing.isEmpty)
  }

  test("C-8: two distinct non-empty DBLP homonym suffixes fire; equal or OpenAlex ones do not") {
    def world(s1: Map[Int, String], s3: Map[Int, String], so: Map[Int, String]): Spec =
      Spec(
        decisions = baseDecisions :+ decision(d3, o1, MatchOutcome.Accepted),
        works = Vector(
          dw1.copy(suffixes = s1),
          dw2.copy(suffixes = s3),
          ow1.copy(suffixes = so),
          ow2
        )
      )
    val s = world(Map(0 -> "0001"), Map(0 -> "0002"), Map.empty)
    assert(listing(s).isEmpty)
    val m = s.model
    val k = m.components.find(_.members.contains(d1)).get
    assert(k.members.toSet == Set(d1, o1, d3))
    assert(k.status == ComponentStatus.Blocked && k.fired == Vector(ContradictionCheck.C8))
    assert(k.facts == Vector(ReviewFact.Suffixes("homonymSuffix", 2L)))
    assert(m.byMention(d3).reasons == Vector("COMPONENT_CONTRADICTION(C-8)"))
    val items = ResolutionProducers.reviewItems(m)
    assert(items.map(_.isRight) == Vector(true))
    assert(ResolutionInvariants.evaluate(m, written(m)).listing.isEmpty)

    val controls = Vector(
      world(Map(0 -> "0001"), Map(0 -> "0001"), Map.empty),
      world(Map(0 -> "0001"), Map.empty, Map(0 -> "0002"))
    )
    controls.foreach { c =>
      val mc = c.model
      val kc = mc.components.find(_.members.contains(d1)).get
      assert(kc.fired.isEmpty && kc.status == ComponentStatus.Minted)
      assert(ResolutionInvariants.evaluate(mc, written(mc)).listing.isEmpty)
    }
  }

  test("X-1, version-only path: one decision entry and two versions, regardless of file hashes") {
    val other = "synthetic-decision-policy-v1"
    val mixed = baseDecisions.updated(2, decision(d3, o3, MatchOutcome.Rejected, version = other))
    def x1Only(r: PreComputationResult): Boolean =
      r.state == BindingState.S1 && r.listing == Vector("X-1") && r.findings.head.count == 2L
    assert(ResolutionDocumentSamples.config.decision.size == 1)
    assert(x1Only(ResolutionRules.evaluate(Spec(decisions = mixed).pass)))
    // Every record in the other version: Dc's own version and the records' are still two.
    val allOther =
      baseDecisions.map(d => decision(d.leftId, d.rightId, d.outcome, version = other))
    assert(x1Only(ResolutionRules.evaluate(Spec(decisions = allOther).pass)))
    // X-1 reads the records of a present file whatever its SHA-256; without X-1 the same wrong
    // hash leaves the decision run unbound (S2).
    def wrongHash(s: Spec): Spec =
      s.copy(decisionReads = Some(s.pass.decisionReads.map {
        case p: DecisionEntryRead.Present =>
          p.copy(files = p.files.map {
            case f: ListedFileRead.Present => f.copy(sha256 = "sha256:" + ("00" * 32))
            case f                         => f
          })
        case r => r
      }))
    assert(x1Only(ResolutionRules.evaluate(wrongHash(Spec(decisions = mixed)).pass)))
    val unbound = ResolutionRules.evaluate(wrongHash(Spec()).pass)
    assert(unbound.state == BindingState.S2 && unbound.listing == Vector("X-2"))
    assert(!unbound.binding.decision)
    // A line that is not a decision record contributes no version: X-7, not X-1.
    val notCanonical =
      Utf8.encode(
        MatchDecisionV2.write(decision(d4, o3, MatchOutcome.Rejected, version = other)) + " "
      )
    val r7 = ResolutionRules.evaluate(Spec(extraLines = Vector(notCanonical)).pass)
    assert(r7.state == BindingState.S4 && r7.listing == Vector("X-7"))
  }

  test("T-11: a count table whose ORCID cells disagree with the model fails T-11 (and T-14)") {
    val orcid = "0000-0002-1825-0097"
    val m = Spec(observations =
      Vector(
        obs(o1, IdentifierNamespace.OpenAlexAuthor, A1),
        obs(o2, IdentifierNamespace.OpenAlexAuthor, A2),
        obs(d1, IdentifierNamespace.Orcid, orcid),
        obs(d2, IdentifierNamespace.Orcid, orcid)
      )
    ).model
    val w = written(m)
    assert(ResolutionInvariants.evaluate(m, w).listing.isEmpty)
    val c = w.counts.head
    val all = c.rows.find(_.row == "ALL").get
    assert(all.cells("componentsWithSingleAssertedOrcid") == "2")
    assert(all.cells("orcidsSplitAcrossResearchers") == "1")
    def tamper(col: String, v: String): ResearcherCount =
      ok(
        ResearcherCount.create(
          c.header,
          c.rows.map(r => if (r.row == "ALL") r.copy(cells = r.cells.updated(col, v)) else r),
          c.provenance
        )
      )
    for (
      (col, v) <- Vector(
        "componentsWithSingleAssertedOrcid" -> "1",
        "componentsWithSingleAssertedOrcid" -> "3",
        "orcidsSplitAcrossResearchers" -> "0",
        "orcidsSplitAcrossResearchers" -> "2"
      )
    ) {
      val r = ResolutionInvariants.evaluate(m, w.copy(counts = Vector(tamper(col, v))))
      assert(r.listing == Vector("X-10"), col + " " + v)
      assert(r.failedInvariants == Vector("T-11", "T-14"), col + " " + v)
    }
    val none = ResolutionInvariants.evaluate(m, w.copy(counts = Vector.empty))
    assert(none.failedInvariants.contains("T-11") && none.failedInvariants.contains("T-14"))
  }

  test("S4 fails closed: evaluating the S4 rules without bound runs throws, never skips them") {
    intercept[IllegalStateException](ResolutionRules.s4Findings(None))
    assert(ResolutionRules.s4Findings(ResolutionRules.boundRuns(Spec().pass)).isEmpty)
    val x8 = ResolutionRules.boundRuns(Spec(identifierClass = "REAL_SAMPLE_DERIVED").pass)
    assert(ResolutionRules.s4Findings(x8).map(_.rule) == Vector("X-8"))
  }
}
