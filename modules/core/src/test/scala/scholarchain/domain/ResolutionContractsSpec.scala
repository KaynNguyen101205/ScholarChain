package scholarchain.domain

import scholarchain.domain.EitherSyntax._

import org.scalatest.funsuite.AnyFunSuite

import ResolutionFixtures._
import scholarchain.domain.WireValue._

/** Feature tests of the Phase 5A resolution contracts, part 1: producer rules, per-kind and
  * per-class null rules, in-record formulas, the strict count reader, strict UTF-8, the Dc lexical
  * rules and the run-configuration states. Shared test source: core and core212.
  */
class ResolutionContractsSpec extends AnyFunSuite {

  private def utf8(s: String): Array[Byte] = Utf8.encode(s)

  private def decodeWith[T](codec: WireCodec[T], name: String)(
      change: WObject => WObject
  ): Either[Vector[ValidationError], T] = codec.decode(change(goldenObject(name)))

  private def has(errors: Vector[ValidationError], path: String): Boolean =
    errors.exists(_.path == path)

  // ---- IDs: dedicated types, no reserved prefix --------------------------------------------------

  test("md2 and rqi1 are dedicated ID types and are not reserved prefixes") {
    assert(!IdGrammar.ReservedPrefixes.contains("md2"))
    assert(!IdGrammar.ReservedPrefixes.contains("rqi1"))
    assert(MatchDecisionV2Id.isValid("md2:" + "a" * 32))
    assert(!MatchDecisionV2Id.isValid("md1:" + "a" * 32))
    assert(!MatchDecisionId.isValid("md2:" + "a" * 32))
    assert(ReviewQueueItemId.isValid("rqi1:" + "0" * 32))
    assert(VenueId.isValid("md2:x") && InstitutionId.isValid("rqi1:x") && TopicId.isValid("md2:y"))
    assert(ExternalId.create("md2", "x").isRight && ExternalId.create("rqi1", "x").isRight)
  }

  test("ID functions are deterministic, take no RunId or time, and are total") {
    val a = ResolutionIds.matchDecisionV2Id(
      DecisionSubjectKind.MentionMention,
      "l",
      "r",
      "s1",
      "s2",
      "p-v1",
      "d"
    )
    assertResult(a)(
      ResolutionIds.matchDecisionV2Id(
        DecisionSubjectKind.MentionMention,
        "l",
        "r",
        "s1",
        "s2",
        "p-v1",
        "d"
      )
    )
    assert(
      ResolutionIds.matchDecisionV2Id(
        DecisionSubjectKind.WorkWork,
        "l",
        "r",
        "s1",
        "s2",
        "p-v1",
        "d"
      ) != a
    )
    assert(
      ResolutionIds
        .matchDecisionV2Id(DecisionSubjectKind.MentionMention, null, "r", "s", "s", "p", "d")
        .isLeft
    )
    assert(
      ResolutionIds
        .matchDecisionV2Id(DecisionSubjectKind.MentionMention, "\ud800", "r", "s", "s", "p", "d")
        .isLeft
    )
    assert(ResolutionIds.reviewItemIdComponentBlocked("A" * 64).isLeft)
    assert(ResolutionIds.reviewItemIdOrcidSplit(Vector(Researcher, Researcher)).isLeft)
    assert(
      ResolutionIds
        .mappingInputDigest("x", Vector.empty, Vector.empty, Vector.empty, None, Researcher)
        .isLeft
    )
  }

  // ---- strict UTF-8 and the strict count reader --------------------------------------------------

  test("strict UTF-8 refuses malformed, overlong and surrogate encodings, never replacing them") {
    assertResult(Right("é"))(StrictUtf8.decode(Array(0xc3.toByte, 0xa9.toByte)))
    Vector(
      Array(0xff.toByte),
      Array(0xc3.toByte),
      Array(0xc0.toByte, 0xaf.toByte),
      Array(0xed.toByte, 0xa0.toByte, 0x80.toByte)
    ).foreach(b => assert(StrictUtf8.decode(b).isLeft))
    assert(StrictUtf8.decode(null).isLeft)
  }

  test("the count reader is digits only within a signed 64-bit integer, so -0 is refused") {
    assertResult(Some(Long.MaxValue))(ResolutionLex.countText("9223372036854775807"))
    Vector("-0", "-1", "00", "1.0", "1e0", "", "9223372036854775808", " 1").foreach(t =>
      assertResult(None, t)(ResolutionLex.countText(t))
    )
    val errors = decodeWith(ResearcherMembership, "researcher-membership-uncovered")(o =>
      Fixtures.replacing(o, "position", WNumber("-0"))
    ).errs
    assert(has(errors, "position"), errors)
    assert(
      decodeWith(DecisionRunCompletion, "decision-run-completion")(o =>
        Fixtures.replacing(o, "records", WNumber("9007199254740993"))
      ).isRight,
      "a count above 2^53 is in range"
    )
  }

  // ---- match-decision-v2: producers ---------------------------------------------------------------

  private val mmName = "match-decision-v2-mention-mention"
  private lazy val mm: MatchDecisionV2 = ok(MatchDecisionV2.readLine(goldenBytes(mmName)))

  private def pairOf(left: String, right: String, kind: DecisionSubjectKind = mm.subjectKind) =
    MatchDecisionV2.pair(
      kind,
      left,
      right,
      mm.outcome,
      mm.matchPath.get,
      mm.candidateId.get,
      mm.decisionPolicyVersion,
      mm.dblpSnapshot,
      mm.openalexSnapshot,
      mm.inputDigest,
      mm.rulesFired,
      mm.scoring,
      mm.provenance
    )

  test("the pair producer refuses a reversed pair and a self-pair; it accepts the canonical pair") {
    assertResult(Right(mm))(pairOf(mm.leftId, mm.rightId))
    assert(has(pairOf(mm.rightId, mm.leftId).errs, "rightId"))
    assert(has(pairOf(mm.leftId, mm.leftId).errs, "rightId"))
    assert(
      has(pairOf(mm.leftId, mm.rightId, DecisionSubjectKind.MentionResearcher).errs, "subjectKind")
    )
  }

  test("the decoder keeps a reversed pair and computes nothing from its order") {
    val reversed = Fixtures.replacing(
      Fixtures.replacing(goldenObject(mmName), "leftId", WString(mm.rightId)),
      "rightId",
      WString(mm.leftId)
    )
    val errors = MatchDecisionV2.decode(reversed).errs
    assert(has(errors, "decisionId"), "the md2 ID changes with the stored order: " + errors)
  }

  test("the derived producer sorts and de-duplicates its sets and fixes every other member") {
    val name = "match-decision-v2-mention-researcher"
    val golden = ok(MatchDecisionV2.readLine(goldenBytes(name)))
    val again = ok(
      MatchDecisionV2.derived(
        mention("d1"),
        Researcher,
        ResolutionIds.componentDigest(Vector(mention("d1"), mention("o1"))),
        golden.citedDecisionIds.get ++ golden.citedDecisionIds.get,
        golden.anchorObservationIds.get.reverse,
        golden.anchorGroupId,
        SnapDblp,
        SnapOa,
        golden.provenance
      )
    )
    assertResult(golden)(again)
    assertResult(MatchOutcome.Accepted)(again.outcome)
    assertResult(None)(again.matchPath)
    assertResult(None)(again.candidateId)
    assertResult(ResolutionOutputs.PolicyLabel)(again.decisionPolicyVersion)
    assertResult(ResolutionOutputs.Rung2RulesFired)(again.rulesFired)
    assertResult(DecisionScoring.empty)(again.scoring)
    assert(
      MatchDecisionV2
        .derived(
          mention("d1"),
          Researcher,
          "not-a-digest",
          golden.citedDecisionIds.get,
          golden.anchorObservationIds.get,
          None,
          SnapDblp,
          SnapOa,
          golden.provenance
        )
        .isLeft
    )
    assert(
      MatchDecisionV2
        .derived(
          mention("d1"),
          Researcher,
          golden.inputDigest,
          Vector.empty,
          golden.anchorObservationIds.get,
          None,
          SnapDblp,
          SnapOa,
          golden.provenance
        )
        .isLeft,
      "an empty cited list is refused"
    )
  }

  test(
    "match-decision-v2 decoding never throws on hostile members; exactly the pinned ones decode"
  ) {
    // Record 302 finding 6: every (member, value) pair has a stated outcome, WNull included. On a
    // MENTION_MENTION record exactly these members are nullable (section 3.1): the three nullable
    // scoring members and the three members that are null on a pair kind.
    val nullable =
      Set(
        "score",
        "thresholdSetVersion",
        "adjudicationRef",
        "citedDecisionIds",
        "anchorObservationIds",
        "anchorGroupId"
      )
    val o = goldenObject(mmName)
    val hostile =
      Vector(
        WNull,
        WBool(true),
        WNumber("1"),
        WString(""),
        WArray(Vector(WNull)),
        WObject(Vector.empty)
      )
    var decoded = 0
    MatchDecisionV2.Members.filterNot(_ == "schemaVersion").foreach { key =>
      hostile.foreach { v =>
        val result = MatchDecisionV2.decode(Fixtures.replacing(o, key, v))
        val expected = (v == WNull && nullable(key)) || (key == "score" && v == WNumber("1"))
        assertResult(expected, key + " " + v + " gave " + result)(result.isRight)
        result.foreach { r =>
          decoded += 1
          val back = Fixtures.parse(MatchDecisionV2.write(r)).asInstanceOf[WObject]
          assertResult(v, key)(Fixtures.field(back, key))
        }
      }
    }
    assertResult(nullable.size + 1)(decoded)
  }

  // ---- membership --------------------------------------------------------------------------------

  test("membership: the researcher and anchor members are present exactly for MAPPED") {
    val mapped = "researcher-membership-mapped"
    assert(
      has(
        decodeWith(ResearcherMembership, mapped)(o =>
          Fixtures.replacing(o, "researcherId", WNull)
        ).errs,
        "researcherId"
      )
    )
    assert(
      has(
        decodeWith(ResearcherMembership, mapped)(o =>
          Fixtures.replacing(o, "rulesFired", WNull)
        ).errs,
        "rulesFired"
      )
    )
    assert(
      has(
        decodeWith(ResearcherMembership, mapped)(o =>
          Fixtures.replacing(o, "anchorObservationIds", WArray(Vector.empty))
        ).errs,
        "anchorObservationIds"
      )
    )
    assert(
      has(
        decodeWith(ResearcherMembership, mapped)(o =>
          Fixtures.replacing(o, "class", WString("UNRESOLVED"))
        ).errs,
        "researcherId"
      )
    )
    assert(
      has(
        decodeWith(ResearcherMembership, mapped)(o =>
          Fixtures.replacing(o, "source", WString("CROSSREF"))
        ).errs,
        "source"
      )
    )
    assert(
      has(
        decodeWith(ResearcherMembership, mapped)(o =>
          Fixtures.replacing(o, "componentDigest", WString("A" * 64))
        ).errs,
        "componentDigest"
      )
    )
  }

  test("membership: blocking checks only on CONFLICT rows; reasons from the closed set, sorted") {
    val conflict = "researcher-membership-conflict"
    val reversed = WArray(
      Vector(WString("COMPONENT_CONTRADICTION(C-3)"), WString("COMPONENT_CONTRADICTION(C-1)"))
    )
    assert(
      has(
        decodeWith(ResearcherMembership, conflict)(o =>
          Fixtures.replacing(o, "reasons", reversed)
        ).errs,
        "reasons"
      )
    )
    assert(
      has(
        decodeWith(ResearcherMembership, conflict)(o =>
          Fixtures.replacing(o, "reasons", WArray(Vector(WString("COMPONENT_CONTRADICTION(C-9)"))))
        ).errs,
        "reasons[0]"
      )
    )
    assert(
      has(
        decodeWith(ResearcherMembership, conflict)(o =>
          Fixtures.replacing(o, "blockingChecks", WArray(Vector(WString("C-3"), WString("C-1"))))
        ).errs,
        "blockingChecks"
      )
    )
    assert(
      has(
        decodeWith(ResearcherMembership, conflict)(o =>
          Fixtures.replacing(o, "class", WString("UNRESOLVED"))
        ).errs,
        "blockingChecks"
      )
    )
    assert(
      decodeWith(ResearcherMembership, conflict)(o =>
        Fixtures.replacing(o, "blockingChecks", WNull)
      ).isRight
    )
    assertResult(13)(ResolutionOutputs.MembershipReasons.size)
    assert(UnsignedUtf8.isStrictlyAscending(ResolutionOutputs.ConflictReasons))
  }

  // ---- review items -------------------------------------------------------------------------------

  private val blocked = "review-queue-item-component-blocked"
  private val split = "review-queue-item-orcid-split"

  test("review item: the ID and the component digest are recomputed from the key") {
    val o = goldenObject(blocked)
    assert(
      has(
        ReviewQueueItem
          .decode(Fixtures.replacing(o, "reviewItemId", WString("rqi1:" + "0" * 32)))
          .errs,
        "reviewItemId"
      )
    )
    assert(
      has(
        ReviewQueueItem.decode(Fixtures.replacing(o, "componentDigest", WString("0" * 64))).errs,
        "componentDigest"
      )
    )
    val s = goldenObject(split)
    assert(
      has(
        ReviewQueueItem
          .decode(Fixtures.replacing(s, "reviewItemId", WString("rqi1:" + "0" * 32)))
          .errs,
        "reviewItemId"
      )
    )
  }

  test("review item: the other kind's members are null; lists are distinct and sorted") {
    val o = goldenObject(blocked)
    assert(
      has(
        ReviewQueueItem
          .decode(
            Fixtures
              .replacing(o, "researcherIds", Fixtures.field(goldenObject(split), "researcherIds"))
          )
          .errs,
        "researcherIds"
      )
    )
    assert(has(ReviewQueueItem.decode(Fixtures.replacing(o, "facts", WNull)).errs, "facts"))
    val members = items(Fixtures.field(o, "memberMentionIds"))
    assert(
      ReviewQueueItem
        .decode(Fixtures.replacing(o, "memberMentionIds", WArray(members.reverse)))
        .isLeft
    )
    val checks = items(Fixtures.field(o, "firedChecks"))
    assert(
      has(
        ReviewQueueItem.decode(Fixtures.replacing(o, "firedChecks", WArray(checks.reverse))).errs,
        "firedChecks"
      )
    )
    val facts = items(Fixtures.field(o, "facts"))
    assert(
      has(
        ReviewQueueItem.decode(Fixtures.replacing(o, "facts", WArray(facts.reverse))).errs,
        "facts"
      )
    )
    val s = goldenObject(split)
    assert(
      has(
        ReviewQueueItem
          .decode(Fixtures.replacing(s, "memberMentionIds", Fixtures.field(o, "memberMentionIds")))
          .errs,
        "memberMentionIds"
      )
    )
    val one = WArray(items(Fixtures.field(s, "researcherIds")).take(1))
    assert(ReviewQueueItem.decode(Fixtures.replacing(s, "researcherIds", one)).isLeft)
  }

  test("review fact: counts are JSON numbers, never strings, and C-3 positions ascend") {
    assert(
      ReviewFact.Codec
        .read("{\"check\":\"C-4\",\"namespace\":\"orcid\",\"distinctValues\":\"2\"}")
        .isLeft
    )
    assert(
      ReviewFact.Codec
        .read("{\"check\":\"C-6\",\"memberCount\":-0,\"maxClusterMembers\":1024}")
        .isLeft
    )
    assert(
      ReviewFact.Codec
        .read("{\"check\":\"C-3\",\"works\":[{\"workId\":\"dblp:a\",\"positions\":[2,0]}]}")
        .isLeft
    )
    assert(
      ReviewFact.Codec
        .read("{\"check\":\"C-1\",\"namespace\":\"orcid\",\"distinctValues\":2}")
        .isLeft
    )
    assert(ReviewFact.Codec.read("{\"check\":\"C-9\"}").isLeft)
  }

  // ---- outputs of the frozen contracts -----------------------------------------------------------

  test("authorship output: confidence is null on every line; the frozen rules still apply") {
    val w = ok(WorkId.parse("dblp:conf/synthetic/Resolve2024"))
    MatchOutcome.values.foreach { outcome =>
      val r = ResolutionOutputs.authorship(
        w,
        mention("d2"),
        1,
        None,
        if (outcome == MatchOutcome.Accepted) Some(Researcher) else None,
        Some(outcome),
        dblpSource(),
        Rid
      )
      assertResult(None)(ok(r).confidence)
      assertResult(Some(ResolutionOutputs.PolicyLabel))(ok(r).provenance.policyVersion)
    }
    assert(
      ResolutionOutputs
        .authorship(w, mention("d2"), 1, None, None, Some(MatchOutcome.Accepted), dblpSource(), Rid)
        .isLeft
    )
  }

  test("researcher row: a name that squashes to the anchor is a Left (the X-15 condition)") {
    val left = ResolutionOutputs.researcherRow("a-9000000101", Vector.empty, Author, Rid)
    assert(left.errs.exists(_.path == "anchorKey"), left)
    assert(ResolutionOutputs.researcherRow("Ada", Vector.empty, "not-an-author", Rid).isLeft)
    val row = ok(ResolutionOutputs.researcherRow("Ada", Vector("A."), Author, Rid))
    assertResult(Some(Researcher.value))(row.provenance.sourcesPointer)
    assertResult(Vector.empty)(row.externalIds)
  }

  // ---- the count table ---------------------------------------------------------------------------

  test("count table: every value is a string of one of the section 7.3 forms") {
    assert(CountText.isCell("0") && CountText.isCell("12") && CountText.isCell("N/A"))
    assert(
      CountText.isCell("NOT_RECORDED") && CountText.isCell("3/5") && CountText.isCell("N/A (0/0)")
    )
    Vector("01", "-1", "3/0", "0.5", "1/2/3", "n/a", "N/A(0/0)", "", " 1").foreach(s =>
      assert(!CountText.isCell(s), s)
    )
    assertResult("N/A (4/0)")(CountText.ratio(4, 0))
    val name = "researcher-count"
    val rows = items(Fixtures.field(goldenObject(name), "rows"))
    def withAllRow(change: WObject => WObject): WObject =
      Fixtures.replacing(
        goldenObject(name),
        "rows",
        WArray(rows.init :+ change(rows.last.asInstanceOf[WObject]))
      )
    assert(
      ResearcherCount
        .decode(withAllRow(r => Fixtures.replacing(r, "mentions", WNumber("6"))))
        .isLeft
    )
    assert(
      ResearcherCount
        .decode(withAllRow(r => Fixtures.replacing(r, "mentions", WString("06"))))
        .isLeft
    )
    assert(ResearcherCount.decode(withAllRow(r => Fixtures.without(r, "notMappedRate"))).isLeft)
    assert(
      ResearcherCount.decode(withAllRow(r => Fixtures.replacing(r, "row", WString("TOTAL")))).isLeft
    )
    val hist = WArray(
      Vector(
        WObject(Vector("memberCount" -> WString("3"), "researchers" -> WString("1"))),
        WObject(Vector("memberCount" -> WString("2"), "researchers" -> WString("1")))
      )
    )
    assert(
      ResearcherCount
        .decode(withAllRow(r => Fixtures.replacing(r, "clusterSizeHistogram", hist)))
        .isLeft
    )
    val breakdown =
      items(Fixtures.field(rows.last.asInstanceOf[WObject], "mentionsConflictByCheck"))
    assert(
      ResearcherCount
        .decode(
          withAllRow(r =>
            Fixtures.replacing(r, "mentionsConflictByCheck", WArray(breakdown.reverse))
          )
        )
        .isLeft
    )
    assert(
      ResearcherCount
        .decode(Fixtures.replacing(goldenObject(name), "rows", WArray(rows.reverse)))
        .isLeft
    )
  }

  // ---- decision-run-completion-v1 (lexical) ------------------------------------------------------

  private val dc = "decision-run-completion"

  private def dcWith(change: WObject => WObject) =
    DecisionRunCompletion.decode(change(goldenObject(dc)))

  private def files(paths: String*): WArray =
    WArray(
      paths.toVector.map(p =>
        WObject(
          Vector(
            "path" -> WString(p),
            "bytes" -> WNumber("1"),
            "sha256" -> WString(IdHash.textHash("listed file"))
          )
        )
      )
    )

  test("Dc: the lexical listed-path rule, applied to each path as decoded") {
    assert(dcWith(o => Fixtures.replacing(o, "files", files("a/b", "a\u0001"))).isRight)
    assert(dcWith(o => Fixtures.replacing(o, "files", files())).isRight)
    Vector(
      "",
      "/a",
      "a/",
      "a//b",
      "./a",
      "a/../b",
      "a\u0000",
      "a\ud800",
      DecisionRunCompletion.FileName
    )
      .foreach(p => assert(dcWith(o => Fixtures.replacing(o, "files", files(p))).isLeft, p))
    assert(dcWith(o => Fixtures.replacing(o, "files", files("a", "a"))).isLeft, "listed twice")
  }

  test("Dc: exact member sets at every level, role-specific policyVersion, hash forms and runDir") {
    val upstreams =
      items(Fixtures.field(goldenObject(dc), "upstreams")).map(_.asInstanceOf[WObject])
    def withUp(i: Int, change: WObject => WObject) =
      dcWith(o =>
        Fixtures.replacing(o, "upstreams", WArray(upstreams.updated(i, change(upstreams(i)))))
      )
    assert(
      withUp(1, u => Fixtures.adding(u, "policyVersion", WString("x-v1"))).isLeft,
      "IDENTIFIER"
    )
    assert(withUp(0, u => Fixtures.without(u, "policyVersion")).isLeft, "DBLP_EXTRACT")
    assert(withUp(0, u => Fixtures.replacing(u, "runDir", WString("relative/dir"))).isLeft)
    assert(withUp(2, u => Fixtures.replacing(u, "completionSha256", WString("A" * 64))).isLeft)
    assert(withUp(2, u => Fixtures.adding(u, "extra", WNull)).isLeft)
    assert(dcWith(o => Fixtures.replacing(o, "upstreams", WArray(upstreams.reverse))).isLeft)
    val candidate = Fixtures.field(goldenObject(dc), "candidate").asInstanceOf[WObject]
    assert(
      dcWith(o => Fixtures.replacing(o, "candidate", Fixtures.adding(candidate, "x", WNull))).isLeft
    )
    assert(
      dcWith(o =>
        Fixtures.replacing(
          o,
          "candidate",
          Fixtures.replacing(candidate, "runDir", WString("/a\u0000"))
        )
      ).isLeft
    )
    assert(dcWith(o => Fixtures.replacing(o, "producer", WString("OtherJob"))).isLeft)
    assert(dcWith(o => Fixtures.replacing(o, "snapshot", WString("a b"))).isLeft)
    val reordered = WObject(goldenObject(dc).fields.reverse)
    assert(
      DecisionRunCompletion.decode(reordered).isRight,
      "member order is free (not byte-canonical)"
    )
    val pretty = golden(dc).replace(",\"", ",\n  \"")
    assert(DecisionRunCompletion.readBytes(utf8(pretty)).isRight, "whitespace is free")
  }

  test("Dc: the jobs shape of JOBS.md (non-empty, run order kept, job names, distinct)") {
    def job(name: String) =
      WObject(Vector("job" -> WString(name), "completionSha256" -> WString(IdHash.textHash(name))))
    def withJobs(names: String*) =
      dcWith(o => Fixtures.replacing(o, "jobs", WArray(names.toVector.map(job))))
    assert(withJobs("MatchDecisionJob").isRight)
    assertResult(Vector("Zeta", "Alpha"))(ok(withJobs("Zeta", "Alpha")).jobs.map(_.job))
    assert(withJobs().isLeft, "empty")
    assert(withJobs("Job", "Job").isLeft, "repeated")
    Vector("matchDecisionJob", "Match-Job", "M J", "", "M" * 129, "Jé").foreach(n =>
      assert(withJobs(n).isLeft, n)
    )
    assert(withJobs("M" * 128).isRight)
    val extra = WObject(
      Vector(
        "job" -> WString("J"),
        "completionSha256" -> WString(IdHash.textHash("J")),
        "x" -> WNull
      )
    )
    assert(dcWith(o => Fixtures.replacing(o, "jobs", WArray(Vector(extra)))).isLeft)
  }

  // ---- researcher-resolution-run-config-v1 --------------------------------------------------------

  private val cfg = "researcher-resolution-run-config"

  private def cfgWith(change: WObject => WObject) =
    ResolutionRunConfig.decode(change(goldenObject(cfg)))

  test("run config represents every state a rule decides, without rejecting it") {
    val entries = Fixtures.field(goldenObject(cfg), "decision")
    val two = WArray(items(entries) ++ items(entries))
    assertResult(2)(ok(cfgWith(o => Fixtures.replacing(o, "decision", two))).decision.size)
    assertResult(0)(
      ok(cfgWith(o => Fixtures.replacing(o, "candidate", WArray(Vector.empty)))).candidate.size
    )
    val odd = WArray(Vector(WString("E5-A"), WString("E5-A"), WString("E5-C"), WNumber("1"), WNull))
    assertResult(5)(
      ok(cfgWith(o => Fixtures.replacing(o, "identityOptions", odd))).identityOptions.size
    )
    assertResult(None)(ok(cfgWith(o => Fixtures.without(o, "maxClusterMembers"))).maxClusterMembers)
    Vector("1024.0", "1.024e3", "-1024", "1024e0").foreach { t =>
      val doc =
        "{\"schemaVersion\":\"researcher-resolution-run-config-v1\",\"decision\":[],\"candidate\":[]," +
          "\"identifier\":[],\"dblpExtract\":[],\"sourceNormalize\":[],\"identityOptions\":[]," +
          "\"maxClusterMembers\":" + t + ",\"otherInputs\":[{\"kind\":\"orcid-doi-index\"}]}"
      val c = ok(ResolutionRunConfig.readBytes(utf8(doc)))
      assertResult(Some(t), "the number token is kept as written")(c.maxClusterMembersToken)
      assertResult(1)(c.otherInputs.size)
    }
    assertResult(None)(
      ok(
        cfgWith(o => Fixtures.replacing(o, "maxClusterMembers", WString("1024")))
      ).maxClusterMembersToken
    )
    val badRun = WArray(
      Vector(
        WObject(
          Vector(
            "runDir" -> WString("rel"),
            "runId" -> WString("not-a-run"),
            "snapshot" -> WString("a b")
          )
        )
      )
    )
    assert(
      cfgWith(o => Fixtures.replacing(o, "decision", badRun)).isRight,
      "B-2 judges the values, not the codec"
    )
  }

  test("run config: not strict JSON, a missing entry member or an unknown member cannot be read") {
    val noRunId =
      WArray(Vector(WObject(Vector("runDir" -> WString("/d"), "snapshot" -> WString("s")))))
    assert(cfgWith(o => Fixtures.replacing(o, "decision", noRunId)).isLeft)
    assert(cfgWith(o => Fixtures.adding(o, "orcidListing", WString("x"))).isLeft)
    assert(cfgWith(o => Fixtures.without(o, "identityOptions")).isLeft)
    assert(ResolutionRunConfig.readBytes(utf8(golden(cfg) + ",")).isLeft)
    assert(
      ResolutionRunConfig
        .readBytes(utf8(golden(cfg).replace("\"E5-A\"", "\"E5-A\",\"E5-A\":1")))
        .isLeft
    )
    assert(ResolutionRunConfig.readBytes(utf8(golden(cfg).replace("E7-B", "E7-B\\ud800"))).isLeft)
  }
}
