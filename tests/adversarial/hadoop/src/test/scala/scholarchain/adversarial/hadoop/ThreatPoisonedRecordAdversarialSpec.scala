package scholarchain.adversarial.hadoop

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.blocking.{BlockingPolicy, CandidateFeatures}
import scholarchain.domain._
import scholarchain.hadoop._
import scholarchain.matching.{DecisionInputs, MatchScoringResult, MatchScoringV1}

import CandidateAdversarialSupport.{W, a}
import IdentifierAdversarialSupport.{badOrcid, orcid}
import SourceAdversarialSupport.{arr, author, authorship, obj, s, workUrl}

// Work order 5A-TE-RX3 (record 812), threat model R-X3, items 1 and 2, end to end on the accepted
// public drivers: J01 (DblpPipeline) and J02 (SourcePipeline, openalex-slice-v1, the candidate pin),
// J03/J04 (IdentifierPipeline), J05-J07 (CandidatePipeline), then the J10 scoring function
// MatchScoringV1.decide on every published candidate (offline stub, the only authorized
// adjudicator).
//
// Build variant: the hadoop project's Test configuration (Scala 3, against `core`), through the
// tests/adversarial/hadoop/src/test/scala root that build.sbt already adds. No core212 code.
//
// It pins CURRENT behaviour and changes none. Expectations are hand-derived from
// modules/entity-resolution/policy/match-scoring-v1.md (MS) section 3.1 and 4.2, blocking-key-v1
// P1 (cross-source pairs only), candidate-features-v1, the exact-identifier conflict kinds in
// ExactIdentifiers.scala, and D07 section 9 (docs/phase-05-entity-resolution-D07.md). Every input
// is SYNTHETIC: DBLP keys carry SYN-, OpenAlex IDs are in the invented range W748120000x, and
// ORCID iDs are invented digits with computed check characters.
//
// Scenario (DBLP snapshot adv-cand-dblp, OpenAlex snapshot adv-cand-openalex):
//   case A  DBLP victim SYN-VictimA, doi 10.5555/syn.a; OpenAlex W7481200001 copies its DOI AND its
//           title, year and authors (the D07 residual: corroboration cannot see this).
//   case B  DBLP victim SYN-VictimB, doi 10.5555/syn.b; OpenAlex W7481200002 copies the DOI only.
//   case C  DBLP victim SYN-VictimC and DBLP poison SYN-PoisonC carry the same DOI 10.5555/syn.c
//           and bibliography in ONE snapshot; OpenAlex W7481200003 is the legitimate counterpart.
//   fab     DBLP SYN-FabOrcid: one author with a bad ORCID check character, no DOI.
//           OpenAlex W7481200004: an author ID at ids.openalex, a non-DOI doi, a work ID at
//           author.id, a bad ORCID check character. OpenAlex W7481200005: one mention with two
//           checksum-valid ORCID iDs (author.orcid and observed_orcids[0]).
//
// Owner of a production failure: hadoop-engineer (J03/J04/J05-J07 jobs), domain-engineer (core
// scoring, features and exact-identifier code), entity-resolution-engineer (policy semantics).
object ThreatPoisonedRecordAdversarialSpec {

  val DoiA = "10.5555/syn.a"
  val DoiB = "10.5555/syn.b"
  val DoiC = "10.5555/syn.c"

  val TitleA = "Poisoned alpha sampling over citation lattices"
  val TitleC = "Temporal coauthorship windows scholarly networks"

  val KeyA = "conf/syn/SYN-VictimA"
  val KeyB = "conf/syn/SYN-VictimB"
  val KeyC = "conf/syn/SYN-VictimC"
  val KeyP = "conf/syn/SYN-PoisonC"
  val KeyF = "conf/syn/SYN-FabOrcid"

  val Oa1 = 7481200001L
  val Oa2 = 7481200002L
  val Oa3 = 7481200003L
  val Oa4 = 7481200004L
  val Oa5 = 7481200005L

  val OrcidFabDblp: String = badOrcid(orcid("000000058121001"))
  val OrcidFabOa: String = badOrcid(orcid("000000058121002"))
  val OrcidTwo1: String = orcid("000000058121003")
  val OrcidTwo2: String = orcid("000000058121004")
  val WrongKindWork = "https://openalex.org/A7481200094"
  val WrongKindAuthor = "https://openalex.org/W7481200095"
  val NotADoi = "https://doi.org/11.5555/syn.fake"

  val dblp: Vector[W] = Vector(
    W(KeyA, TitleA, Some(2021), Vector(a("Ann Alpha"), a("Bob Beta")), Vector(DoiA)),
    W(
      KeyB,
      "Sparse matrix partition heuristics",
      Some(2019),
      Vector(a("Cy Gamma"), a("Di Delta")),
      Vector(DoiB)
    ),
    W(KeyC, TitleC, Some(2020), Vector(a("Eve Epsilon"), a("Fay Zeta")), Vector(DoiC)),
    W(KeyP, TitleC, Some(2020), Vector(a("Eve Epsilon"), a("Fay Zeta")), Vector(DoiC)),
    W(
      KeyF,
      "Checksum handling author registry entries",
      Some(2022),
      Vector(a("Gus Eta", OrcidFabDblp))
    )
  )

  private def plainAuthorship(name: String): String =
    authorship(name = name, author = author(None, name))

  private def plainWork(
      n: Long,
      title: String,
      year: Int,
      doi: String,
      names: Vector[String]
  ): String =
    obj(
      "id" -> s(workUrl(n)),
      "title" -> s(title),
      "publication_year" -> year.toString,
      "doi" -> s("https://doi.org/" + doi),
      "authorships" -> arr(names.map(plainAuthorship)*)
    )

  val openAlex: Vector[String] = Vector(
    // case A: a full copy of the DBLP victim's DOI and bibliography.
    plainWork(Oa1, TitleA, 2021, DoiA, Vector("Ann Alpha", "Bob Beta")),
    // case B: the DOI only, with an unrelated bibliography.
    plainWork(
      Oa2,
      "Benchmarking quantum chemistry codes exascale hardware",
      2009,
      DoiB,
      Vector("Hal Theta")
    ),
    // case C: the legitimate counterpart of the DBLP victim.
    plainWork(Oa3, TitleC, 2020, DoiC, Vector("Eve Epsilon", "Fay Zeta")),
    // fab: wrong-kind OpenAlex IDs, a DOI that does not normalize, a bad ORCID check character.
    obj(
      "id" -> s(workUrl(Oa4)),
      "title" -> s("Kind confusion catalogue entity references"),
      "publication_year" -> "2022",
      "ids" -> obj("openalex" -> s(WrongKindWork)),
      "doi" -> s(NotADoi),
      "authorships" -> arr(
        authorship(
          name = "Ida Iota",
          author = author(
            Some(WrongKindAuthor),
            "Ida Iota",
            Seq("orcid" -> s("https://orcid.org/" + OrcidFabOa))
          )
        )
      )
    ),
    // fab: two checksum-valid ORCID iDs on one mention.
    obj(
      "id" -> s(workUrl(Oa5)),
      "title" -> s("Dual numbers attached single byline"),
      "publication_year" -> "2022",
      "authorships" -> arr(
        authorship(
          name = "Jo Kappa",
          author = author(
            Some("https://openalex.org/A7481200051"),
            "Jo Kappa",
            Seq(
              "orcid" -> s("https://orcid.org/" + OrcidTwo1),
              "observed_orcids" -> arr(s(OrcidTwo2))
            )
          )
        )
      )
    )
  )
}

class ThreatPoisonedRecordAdversarialSpec extends AnyFunSuite {
  import ThreatPoisonedRecordAdversarialSpec._

  private val Dblp = CandidateAdversarialSupport.DblpSnap
  private val Oa = CandidateAdversarialSupport.SourceSnap

  // ---- the run chain (built once for the suite) ----------------------------------------------

  private lazy val up: CandidateAdversarialSupport.Up = {
    val ids = IdentifierAdversarialSupport
    val d = ids.requireSucceeded(
      ids.dblpUpstream("threat-rx3-dblp", dblp.map(CandidateAdversarialSupport.dblpRecord), Dblp)
    )
    val src = ids.requireSucceeded(
      ids.sourceUpstream(
        "threat-rx3-openalex",
        openAlex,
        Oa,
        openAlexPolicy = Some(SourceAdversarialSupport.OpenAlexV1)
      )
    )
    val i = ids.runIdentifier(
      "threat-rx3-identifier",
      Vector(ids.up(d), ids.up(src)),
      snapshot = CandidateAdversarialSupport.IdentifierLabel
    )
    CandidateAdversarialSupport.Up(d, src, i)
  }

  private lazy val idRun: IdentifierAdversarialSupport.IRun = up.identifier

  private def openIdentifier = IdentifierAdversarialSupport.openIdentifier(
    idRun,
    snapshot = CandidateAdversarialSupport.IdentifierLabel
  )

  /** Lines of one J03/J04 output, read only through PublicationGate.openIdentifier. */
  private def published(job: String, output: NamedOutput): Vector[String] =
    openIdentifier match {
      case Left(refused) => throw new AssertionError(s"not published: $refused; ${idRun.describe}")
      case Right(p)      =>
        val out = if (job == IdentifierJobNames.Index) p.index else p.join
        out
          .paths(output)
          .flatMap(path =>
            IdentifierAdversarialSupport.linesOf(java.nio.file.Paths.get(path.toUri))
          )
    }

  private def parsed[A](lines: Vector[String], codec: WireCodec[A]): Vector[A] =
    lines.map(l => codec.read(l).fold(e => throw new AssertionError(e.mkString), identity))

  private lazy val obs: Vector[ExactIdentifierObservation] = parsed(
    published(IdentifierJobNames.Index, IdentifierOutputs.Observations),
    ExactIdentifierObservation
  )
  private lazy val groups: Vector[ExactIdentifierGroup] =
    parsed(published(IdentifierJobNames.Join, IdentifierOutputs.Groups), ExactIdentifierGroup)
  private lazy val conflicts: Vector[ExactIdentifierConflict] = parsed(
    published(IdentifierJobNames.Join, IdentifierOutputs.Conflicts),
    ExactIdentifierConflict
  )

  private lazy val cand: CandidateAdversarialSupport.CRun =
    CandidateAdversarialSupport.run("threat-rx3-candidate", up, 1000, 1000, 100)

  private lazy val candidates: Vector[MatchCandidate] =
    CandidateAdversarialSupport
      .published(cand, CandidateAdversarialSupport.CapJob, CandidateJoinOutputs.Candidates)
      .map(l => MatchCandidate.read(l).fold(e => throw new AssertionError(e.mkString), identity))

  private lazy val inputs: DecisionInputs =
    DecisionInputs
      .create(
        Dblp,
        Oa,
        BlockingPolicy.Version,
        CandidateFeatures.Version,
        "sha256:" + ("5a" * 32),
        "sha256:" + ("81" * 32)
      )
      .fold(e => throw new AssertionError(e.mkString), identity)

  private lazy val decisionRun: RunId = new RunIdAllocator().allocate()

  private def decide(c: MatchCandidate): MatchScoringResult =
    MatchScoringV1.decide(c, inputs, decisionRun) match {
      case Right(r) => r
      case Left(l)  => throw new AssertionError("expected a decision, got " + l)
    }

  private def dWork(key: String): String = "dblp:" + key
  private def oWork(n: Long): String = "openalex:W" + n
  private def mention(work: String, i: Int, name: String): String =
    StableIds.mentionId(WorkId.parse(work).toOption.get, i, name).toOption.get.value

  private def workPair(d: String, o: Long): MatchCandidate = {
    val found = candidates.filter(c =>
      c.subjectKind == SourceSubjectKind.Work && c.leftId == dWork(d) && c.rightId == oWork(o)
    )
    assertResult(1, s"one WORK candidate ${dWork(d)} x ${oWork(o)}")(found.size)
    found.head
  }

  private def mentionPair(d: String, o: Long, i: Int, name: String): MatchCandidate = {
    val l = mention(dWork(d), i, name)
    val r = mention(oWork(o), i, name)
    // Mention IDs are hashes, so the canonical order of the pair is not the source order.
    val found = candidates.filter(c =>
      c.subjectKind == SourceSubjectKind.Mention && Set(c.leftId, c.rightId) == Set(l, r)
    )
    assertResult(1, s"one MENTION candidate $l x $r")(found.size)
    found.head
  }

  // ---- preconditions ---------------------------------------------------------------------------

  test("the synthetic chain J01, J02, J03/J04 and J05-J07 succeeds and is published") {
    assertResult(RunOutcome.Succeeded, idRun.describe)(idRun.outcome)
    assert(openIdentifier.isRight, openIdentifier)
    assertResult(RunOutcome.Succeeded, cand.describe)(cand.outcome)
    assert(CandidateAdversarialSupport.openCandidate(cand).isRight, cand.describe)
  }

  // ---- item 2 at J03: fabricated identifiers are counted, never observed ------------------------

  test("R-X3 item 2 (J03): fabricated identifiers are excluded and counted per namespace") {
    val expected = Map(
      "NOT_NORMALIZED_ORCID" -> 2L, // SYN-FabOrcid (DBLP) and W7481200004 (OpenAlex)
      "NOT_NORMALIZED_DOI" -> 1L, // W7481200004 doi 11.5555/...
      "NOT_NORMALIZED_OPENALEX_WORK" -> 1L, // W7481200004 ids.openalex is an author ID
      "NOT_NORMALIZED_OPENALEX_AUTHOR" -> 1L, // W7481200004 author.id is a work ID
      "OBSERVATIONS_DOI" -> 7L, // A, B, C, P (DBLP); W..01, W..02, W..03 (OpenAlex)
      "OBSERVATIONS_ORCID" -> 2L, // the two iDs of the W7481200005 mention
      "OBSERVATIONS_OPENALEX_WORK" -> 5L, // the five `id` fields
      "OBSERVATIONS_OPENALEX_AUTHOR" -> 1L, // A7481200051
      "PUBLISHED_OBSERVATIONS" -> 15L
    )
    val wrong = expected.collect {
      case (k, v) if idRun.index(k) != v => s"$k expected $v got ${idRun.index(k)}"
    }
    assert(wrong.isEmpty, wrong.mkString("; "))
    assertResult(15)(obs.size)
    val fabricated = Vector(
      OrcidFabDblp,
      OrcidFabOa,
      "A7481200094",
      "W7481200095",
      "11.5555/syn.fake"
    )
    obs.foreach { o =>
      fabricated.foreach { f =>
        assert(!o.normalizedValue.contains(f) && !o.rawValue.contains(f), s"$f in $o")
      }
    }
    // The fabricated records are not keys anywhere downstream.
    (groups.map(ExactIdentifierGroup.write) ++ conflicts.map(ExactIdentifierConflict.write))
      .foreach(t => fabricated.foreach(f => assert(!t.contains(f), s"$f in $t")))
  }

  // ---- item 1 at J04 -------------------------------------------------------------------------------

  test(
    "R-X3 item 1 (J04) RESIDUAL: a cross-source poisoned record, full copy or DOI-only, makes a " +
      "group and no conflict"
  ) {
    def group(doi: String): ExactIdentifierGroup = {
      val g = groups.filter(g => g.namespace == IdentifierNamespace.Doi && g.normalizedValue == doi)
      assertResult(1, doi)(g.size)
      g.head
    }
    Vector((DoiA, KeyA, Oa1), (DoiB, KeyB, Oa2)).foreach { case (doi, key, oa) =>
      val g = group(doi)
      assertResult(2L, doi)(g.subjectCount)
      assertResult(Set(dWork(key), oWork(oa)), doi)(g.members.map(_.subjectId).toSet)
      assertResult(Set(SourceType.Dblp, SourceType.OpenAlex), doi)(
        g.members.map(_.source.sourceType).toSet
      )
      // J04 is identifier agreement only: no conflict kind spans two sources.
      assert(!conflicts.exists(_.normalizedValue.contains(doi)), doi)
    }
  }

  test(
    "R-X3 items 1 and 2 (J04): a DOI duplicated on two records of one snapshot is " +
      "KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT"
  ) {
    val c = conflicts.filter(_.kind == ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot)
    assertResult(1, conflicts.map(_.kind.wire))(c.size)
    val x = c.head
    assertResult(IdentifierNamespace.Doi)(x.namespace)
    assertResult(SourceType.Dblp)(x.sourceType)
    assertResult(Dblp)(x.snapshot)
    assertResult(Some(DoiC))(x.normalizedValue)
    assertResult(2L)(x.recordCount)
    assertResult(2L)(x.subjectCount)
    assertResult(UnsignedUtf8.sorted(Vector(dWork(KeyC), dWork(KeyP))))(x.subjectIds)
    // The key is still a group, now of three subjects across both sources.
    val g = groups.filter(_.normalizedValue == DoiC)
    assertResult(1)(g.size)
    assertResult(3L)(g.head.subjectCount)
  }

  test("R-X3 item 2 (J04): two ORCID iDs on one mention are MULTIPLE_VALUES_ON_SUBJECT") {
    val c = conflicts.filter(_.kind == ExactConflictKind.MultipleValuesOnSubject)
    assertResult(1, conflicts.map(_.kind.wire))(c.size)
    val x = c.head
    assertResult(IdentifierNamespace.Orcid)(x.namespace)
    assertResult(SourceType.OpenAlex)(x.sourceType)
    assertResult(Some("W" + Oa5))(x.recordId)
    assertResult(Some(mention(oWork(Oa5), 0, "Jo Kappa")))(x.subjectId)
    assertResult(2L)(x.valueCount)
    assertResult(UnsignedUtf8.sorted(Vector(OrcidTwo1, OrcidTwo2)))(x.normalizedValues)
    // Exactly the two planted conflicts, and no other.
    assertResult(2)(conflicts.size)
  }

  // ---- item 1 at J05-J07 and match-scoring-v1 ---------------------------------------------------

  test("the WORK candidates are exactly the four cross-source DOI pairs (blocking P1)") {
    val works = candidates.filter(_.subjectKind == SourceSubjectKind.Work)
    assertResult(
      Set(
        dWork(KeyA) -> oWork(Oa1),
        dWork(KeyB) -> oWork(Oa2),
        dWork(KeyC) -> oWork(Oa3),
        dWork(KeyP) -> oWork(Oa3)
      )
    )(works.map(c => c.leftId -> c.rightId).toSet)
    assertResult(4)(works.size)
  }

  test(
    "R-X3 item 1 RESIDUAL (D07 section 9): a poisoned record copying the DOI and the " +
      "bibliography passes corroboration and is ACCEPTED"
  ) {
    val c = workPair(KeyA, Oa1)
    assert(c.exactConflictIds.isEmpty, c.exactConflictIds)
    val r = decide(c)
    assertResult(MatchOutcome.Accepted)(r.decision.outcome)
    assertResult(Some(MatchPath.ExactId))(r.decision.matchPath)
    assertResult(Vector(MatchScoringV1.Rules.WDoiShared))(r.decision.rulesFired)
    val codes = r.decision.scoring.reasonCodes
    assert(codes.contains(MatchScoringV1.Codes.DoiShared), codes)
    assert(!codes.contains(MatchScoringV1.Codes.IdSameEvidenceDifferent), codes)
    assert(!codes.contains(MatchScoringV1.Codes.SideIdConflict), codes)
    assert(!r.trace.routedToBand)
    assertResult(None)(r.adjudication)
  }

  test(
    "R-X3 item 1: a poisoned record copying the DOI but not the bibliography is " +
      "X-W-DOI-SHARED-UNCORROBORATED, CONFLICT, never routed"
  ) {
    val c = workPair(KeyB, Oa2)
    assert(c.exactConflictIds.isEmpty, c.exactConflictIds)
    val r = decide(c)
    assertResult(MatchOutcome.Conflict)(r.decision.outcome)
    assertResult(Some(MatchPath.ExactId))(r.decision.matchPath)
    assertResult(Vector(MatchScoringV1.Rules.WDoiSharedUncorroborated))(r.decision.rulesFired)
    val codes = r.decision.scoring.reasonCodes
    assert(
      codes.containsSlice(
        Vector(MatchScoringV1.Codes.DoiShared, MatchScoringV1.Codes.IdSameEvidenceDifferent)
      ),
      codes
    )
    assertResult(1)(r.trace.tier)
    assert(!r.trace.routedToBand)
    assertResult(None)(r.adjudication)
    assertResult(None)(r.decision.scoring.score)
    assertResult(None)(r.decision.scoring.adjudicationRef)
  }

  test(
    "R-X3 items 1 and 2: a same-snapshot DOI duplicate puts the J04 conflict on both DBLP sides " +
      "and every pair is X-W-DOI-SHARED-SIDE-CONFLICT, CONFLICT"
  ) {
    val conflictId =
      conflicts.find(_.kind == ExactConflictKind.KeyOnMultipleRecordsOfOneSnapshot).get.conflictId
    Vector(KeyC, KeyP).foreach { key =>
      val c = workPair(key, Oa3)
      assertResult(Vector(conflictId), key)(c.exactConflictIds)
      val r = decide(c)
      assertResult(MatchOutcome.Conflict, key)(r.decision.outcome)
      assertResult(Vector(MatchScoringV1.Rules.WDoiSharedSideConflict), key)(
        r.decision.rulesFired
      )
      val codes = r.decision.scoring.reasonCodes
      assert(
        codes.containsSlice(
          Vector(MatchScoringV1.Codes.DoiShared, MatchScoringV1.Codes.SideIdConflict)
        ),
        key + " " + codes
      )
      assertResult(1, key)(codes.count(_ == MatchScoringV1.Codes.SideIdConflict))
      assertResult(Vector(conflictId), key)(r.decision.scoring.exactConflictIds)
      assert(r.trace.sideConflict, key)
      assert(!r.trace.routedToBand, key)
      assertResult(None, key)(r.adjudication)
    }
  }

  test(
    "R-X3 item 1 RESIDUAL (MS section 10 item 6): mention pairs of a poisoned or conflicted work " +
      "are ACCEPTED by D-M-SAME-WORK-SLOT-NAME"
  ) {
    // Case A: the full-copy poison's bylines are accepted as the victim's.
    // Case C: the work pairs are CONFLICT, but mention features cannot see work-level
    // identifier conflicts, so the poison's and the victim's mentions are both accepted.
    val pairs = Vector(
      (KeyA, Oa1, 0, "Ann Alpha"),
      (KeyA, Oa1, 1, "Bob Beta"),
      (KeyC, Oa3, 0, "Eve Epsilon"),
      (KeyC, Oa3, 1, "Fay Zeta"),
      (KeyP, Oa3, 0, "Eve Epsilon"),
      (KeyP, Oa3, 1, "Fay Zeta")
    )
    pairs.foreach { case (key, oa, i, name) =>
      val what = s"$key x W$oa #$i $name"
      val c = mentionPair(key, oa, i, name)
      assert(c.exactConflictIds.isEmpty, what + " " + c.exactConflictIds)
      val r = decide(c)
      assertResult(MatchOutcome.Accepted, what)(r.decision.outcome)
      assertResult(Some(MatchPath.DeterministicBibliographic), what)(r.decision.matchPath)
      assertResult(Vector(MatchScoringV1.Rules.DMentionSameWorkSlotName), what)(
        r.decision.rulesFired
      )
      assert(!r.decision.scoring.reasonCodes.contains(MatchScoringV1.Codes.SideIdConflict), what)
    }
  }
}
