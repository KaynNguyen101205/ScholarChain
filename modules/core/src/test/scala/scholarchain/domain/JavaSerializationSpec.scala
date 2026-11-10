package scholarchain.domain

import java.io.{
  ByteArrayInputStream,
  ByteArrayOutputStream,
  InputStream,
  ObjectInputStream,
  ObjectOutputStream,
  ObjectStreamClass
}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.blocking.{
  BlockingFamily,
  BlockingPolicy,
  CandidateFeatures,
  FeatureKind,
  KeyResult,
  SideBuildersV2
}
import scholarchain.domain.Fixtures.ok
import scholarchain.domain.WireValue._

/** Java serialization of every record contract, frozen and new, and of every enum value (record
  * 343: Spark Java-serializes records when it shuffles, spills or broadcasts them). Every record is
  * decoded from a frozen wire vector, written and read back through `ObjectOutputStream` and
  * `ObjectInputStream`, and must be equal, have the same hash code and encode to the same bytes.
  * Every enum value must deserialize to the same singleton instance. Java serialization is not a
  * wire format of any contract: this spec pins only that it works and changes nothing.
  *
  * Shared test source for `core` (Scala 3) and `core212` (Scala 2.12).
  */
class JavaSerializationSpec extends AnyFunSuite {
  import JavaSerializationSpec._

  // ---- records ---------------------------------------------------------------------------------

  private def domainCase(codec: WireCodec[_], file: String): RecordCase =
    RecordCase("domain/" + file, codec, Fixtures.goldenText(file))

  private def resolutionCase(codec: WireCodec[_], file: String): RecordCase =
    RecordCase("resolution/" + file, codec, ResolutionFixtures.golden(file))

  private val goldenCases: Vector[RecordCase] = Vector(
    domainCase(WorkRecord, "work"),
    domainCase(AuthorMention, "author-mention"),
    domainCase(CanonicalResearcher, "canonical-researcher"),
    domainCase(AuthorshipRecord, "authorship"),
    domainCase(PublicationTeam, "publication-team"),
    domainCase(CoauthorPairCandidate, "coauthor-pair-candidate"),
    domainCase(CoauthorEdge, "coauthor-edge"),
    domainCase(ResearcherMetrics, "researcher-metrics"),
    domainCase(Venue, "venue"),
    domainCase(Institution, "institution"),
    domainCase(Topic, "topic"),
    domainCase(Provenance, "provenance"),
    domainCase(MatchDecision, "match-decision"),
    domainCase(GraphNode, "graph-node"),
    domainCase(GraphEdge, "graph-edge"),
    domainCase(EvidenceItem, "evidence-item"),
    domainCase(EvidenceBundle, "evidence-bundle"),
    domainCase(QueryPlan, "query-plan"),
    domainCase(AnswerClaim, "answer-claim"),
    domainCase(AnswerResponse, "answer-response"),
    domainCase(SourceIdentifierAssertion, "source-identifier-assertion"),
    domainCase(SourceIdentifierAssertion, "source-identifier-assertion-unnormalized"),
    domainCase(SourceAssociation, "source-association"),
    domainCase(SourceAssociation, "source-association-mention-institution"),
    domainCase(ExactIdentifierObservation, "exact-identifier-observation-assertion"),
    domainCase(ExactIdentifierObservation, "exact-identifier-observation-work-field"),
    domainCase(ExactIdentifierGroup, "exact-identifier-group"),
    domainCase(ExactIdentifierGroup, "exact-identifier-group-oversize"),
    domainCase(ExactIdentifierConflict, "exact-identifier-conflict-multiple-values"),
    domainCase(ExactIdentifierConflict, "exact-identifier-conflict-records"),
    domainCase(ExactIdentifierConflict, "exact-identifier-conflict-subjects"),
    domainCase(OrcidWorkClaim, "orcid-work-claim"),
    domainCase(OrcidWorkClaim, "orcid-work-claim-conflict"),
    domainCase(CandidateSide, "candidate-side-mention-dblp"),
    domainCase(CandidateSide, "candidate-side-mention-openalex"),
    domainCase(CandidateSide, "candidate-side-work-dblp"),
    domainCase(CandidateSide, "candidate-side-work-openalex"),
    domainCase(CandidateBlock, "candidate-block"),
    domainCase(CandidateBlock, "candidate-block-oversize"),
    domainCase(CandidateBlock, "candidate-block-level"),
    domainCase(CandidateCoverage, "candidate-coverage"),
    domainCase(CandidateCoverage, "candidate-coverage-no-block"),
    domainCase(MatchCandidate, "match-candidate"),
    domainCase(MatchCandidate, "match-candidate-pointer"),
    domainCase(CandidateBlockLink, "candidate-block-link"),
    domainCase(CandidateOverflow, "candidate-overflow"),
    resolutionCase(MatchDecisionV2, "match-decision-v2-mention-mention"),
    resolutionCase(MatchDecisionV2, "match-decision-v2-work-work"),
    resolutionCase(MatchDecisionV2, "match-decision-v2-mention-researcher"),
    resolutionCase(ResearcherMembership, "researcher-membership-mapped"),
    resolutionCase(ResearcherMembership, "researcher-membership-conflict"),
    resolutionCase(ResearcherMembership, "researcher-membership-uncovered"),
    resolutionCase(ReviewQueueItem, "review-queue-item-component-blocked"),
    resolutionCase(ReviewQueueItem, "review-queue-item-anchor-shared"),
    resolutionCase(ReviewQueueItem, "review-queue-item-orcid-split"),
    resolutionCase(ResearcherCount, "researcher-count"),
    resolutionCase(AuthorshipRecord, "authorship-resolution-mapped"),
    resolutionCase(AuthorshipRecord, "authorship-resolution-uncovered"),
    resolutionCase(CanonicalResearcher, "researcher-resolution-row"),
    resolutionCase(DecisionRunCompletion, "decision-run-completion"),
    resolutionCase(ResolutionRunConfig, "researcher-resolution-run-config"),
    resolutionCase(ResolutionRunCompletion, "resolution-run-completion"),
    resolutionCase(ResolutionRunOutcome, "resolution-run-outcome-succeeded"),
    resolutionCase(ResolutionRunOutcome, "resolution-run-outcome-bound-revoked"),
    resolutionCase(ResolutionRunOutcome, "resolution-run-outcome-failed-x10")
  )

  /** `candidate-side-v2` has no golden file: two v2 sides built from v1 goldens, one mention with
    * institutions and one work with a venue, written by `CandidateSideV2`.
    */
  private lazy val candidateSideV2Cases: Vector[RecordCase] = {
    def toV2(
        file: String,
        venue: Option[String],
        insts: Vector[CandidateSideInstitution]
    ): RecordCase = {
      val s = ok(CandidateSide.read(Fixtures.goldenText(file)))
      val v2 = ok(
        CandidateSide.create(
          s.subjectKind,
          s.subjectId,
          s.normalizedName,
          s.position,
          s.normalizedTitle,
          s.year,
          s.authorNames,
          s.identifiers,
          s.conflictIds,
          venue,
          ok(CandidateSide.sortedInstitutions(insts)),
          BlockingPolicy.VersionV2,
          CandidateFeatures.VersionV2,
          SideBuildersV2.prov2(s.source)
        )
      )
      val text = CandidateSideV2.write(v2)
      assertResult(Right(v2))(CandidateSideV2.read(text))
      RecordCase("candidate-side-v2 from " + file, CandidateSideV2, text)
    }
    Vector(
      toV2(
        "candidate-side-mention-openalex",
        None,
        Vector(SideBuildersV2.inst("I9000002"), SideBuildersV2.inst("I9000001"))
      ),
      toV2("candidate-side-work-dblp", Some("bioinformatics"), Vector())
    )
  }

  /** `graph-export-manifest-v1`: every valid frozen vector of test-engineer's independent file. */
  private lazy val manifestCases: Vector[RecordCase] =
    GraphExportSpec.loadVectors(getClass) match {
      case Left(problem)  => fail(problem)
      case Right(vectors) =>
        vectors
          .filter(v => GraphExportSpec.str(v, "kind") == "manifestValid")
          .map(v =>
            RecordCase(
              "graph-export " + GraphExportSpec.str(v, "name"),
              GraphExportManifest,
              GraphExportSpec.str(v, "text")
            )
          )
    }

  private def allRecordCases: Vector[RecordCase] =
    goldenCases ++ candidateSideV2Cases ++ manifestCases

  /** Decode, Java round trip, then compare value, hash code, class and encoded bytes. */
  private def recordRoundTrip[T](codec: WireCodec[T], text: String): Unit = {
    val decoded: T = ok(codec.read(text))
    assertResult(text, "the vector is canonical")(codec.write(decoded))
    val back = roundTrip(decoded)
    assert(back.asInstanceOf[AnyRef] ne decoded.asInstanceOf[AnyRef], "a new object was read")
    assertResult(decoded.getClass)(back.getClass)
    assertResult(decoded)(back)
    assertResult(decoded.hashCode)(back.hashCode)
    assertResult(text, "the deserialized record encodes to the same bytes")(
      codec.write(back.asInstanceOf[T])
    )
    assertResult(Right(back))(codec.read(text))
  }

  goldenCases.foreach { c =>
    test("record " + c.name + " (" + c.codec.schemaVersion + ") survives Java serialization") {
      recordRoundTrip(c.codec, c.text)
    }
  }

  test("candidate-side-v2 records survive Java serialization") {
    assertResult(2)(candidateSideV2Cases.size)
    candidateSideV2Cases.foreach(c => recordRoundTrip(c.codec, c.text))
  }

  test("every valid frozen graph-export-manifest-v1 vector survives Java serialization") {
    assertResult(8)(manifestCases.size)
    manifestCases.foreach(c => recordRoundTrip(c.codec, c.text))
    val built = GraphExportSpec.smallManifest()
    assertResult(built)(roundTrip(built))
  }

  test("every registered record contract, frozen and new, has a Java round-trip case") {
    val registered: Vector[WireCodec[_]] =
      DomainContracts.records ++ SourceAssertionContracts.records ++
        ExactIdentifierContracts.records ++ OrcidWorkClaimContracts.records ++
        CandidateContracts.records ++ CandidateContracts.internal ++
        CandidateContracts.internalV2 ++ ResolutionContracts.lineRecords ++
        ResolutionContracts.documents ++ GraphExportContracts.records
    val covered = allRecordCases.map(_.codec).distinct
    val missing = registered.filterNot(r => covered.exists(_ eq r)).map(_.schemaVersion)
    assertResult(Vector.empty[String], "registered contracts with no case")(missing)
    assertResult(registered.size)(registered.map(_.schemaVersion).distinct.size)
  }

  // ---- nested values -----------------------------------------------------------------------------

  test("every review fact vector survives Java serialization and writes the same text") {
    val facts = ResolutionFixtures.items(ResolutionFixtures.vectors("review-fact-vectors"))
    assertResult(ContradictionCheck.values.size)(facts.size)
    facts.foreach { f =>
      val text = ResolutionFixtures.str(ResolutionFixtures.member(f, "text"))
      val fact = ok(ReviewFact.Codec.read(text))
      val back = roundTrip(fact)
      assertResult(fact)(back)
      assertResult(fact.hashCode)(back.hashCode)
      assertResult(text)(ReviewFact.Codec.write(back))
    }
  }

  test("validated value types survive Java serialization") {
    val values: Vector[AnyRef] = Vector(
      ok(SourceRef.create(SourceType.Dblp, "synthetic-snapshot-1", "conf/synthetic/A1")),
      ok(TimeWindow.create(2000, 2010)),
      ok(ExternalId.orcid("0000-0002-1825-0097")),
      ok(ExternalId.create("dblp", "a/Ada")),
      ok(AnchorKey.create(SourceType.Dblp, "a/Ada")),
      ok(AnchorKey.create(SourceType.OpenAlex, "A5023888391")),
      ok(TextNormalization.lexicalDoi("https://doi.org/10.1000/Synthetic.1")),
      ok(TextNormalization.lexicalDoi("10.1000/no-wrapper")),
      ok(CrossrefAuthorName.derive(Some("Ada"), Some("Lovelace"), None)),
      ok(CrossrefAuthorName.derive(None, None, Some("Synthetic Consortium"))),
      KeyResult.Keys(Vector("R1|synthetic")),
      KeyResult.NoBlock(NoBlockOutcome.TooManyKeys, 3L),
      WObject(
        Vector(
          "a" -> WArray(Vector(WString("s"), WNumber("9007199254740993"), WBool(true), WNull)),
          "b" -> WNull
        )
      )
    ) ++ CandidateFeatures.mentionCatalog ++ CandidateFeatures.workCatalog ++
      CandidateFeatures.mentionCatalogV2 ++ CandidateFeatures.workCatalogV2
    values.foreach { v =>
      val back = roundTrip(v)
      assertResult(v)(back)
      assertResult(v.hashCode)(back.hashCode)
    }
    assert(roundTrip(WNull) eq WNull)
  }

  // ---- enums -------------------------------------------------------------------------------------

  private val wireEnums: Vector[WireEnumCompanion[_ <: WireEnum]] = Vector(
    SourceType,
    MatchOutcome,
    EvidenceType,
    CollaborationMetric,
    QueryOperation,
    VerificationStatus,
    NodeClass,
    EdgeClass,
    IdentityBasis,
    DecisionSubjectKind,
    MatchPath,
    BlockingFamily,
    BlockingFamily.AllLabels,
    DcRole,
    ResolutionArtifact,
    ExactObservationOrigin,
    ExactConflictKind,
    ResolutionUpstreamRole,
    OrcidDoiStatus,
    OrcidSourceKind,
    OrcidAssertionOriginKind,
    OrcidVisibility,
    SourceSubjectKind,
    IdentifierNamespace,
    SourceAssociationKind,
    ExportLevel,
    ExportEvidenceClass,
    ExportRowUnit,
    ExportTable,
    ResolutionOutcomeKind,
    ResolutionCompletionState,
    ResolutionKillState,
    ResolutionOutcomeRefusal,
    MentionClass,
    ContradictionCheck,
    ReviewItemKind,
    BlockDisposition,
    NoBlockOutcome,
    CoverageOutcome,
    FeatureStatus
  )

  private def enumRoundTrip[T <: WireEnum](companion: WireEnumCompanion[T]): Unit =
    companion.values.foreach { v =>
      val back = roundTrip(v)
      assert(back.asInstanceOf[AnyRef] eq v.asInstanceOf[AnyRef], companion.typeName + " " + v.wire)
      assertResult(v.hashCode)(back.hashCode)
      assertResult(v.wire)(back.wire)
      assertResult("\"" + v.wire + "\"")(upickle.default.write(back)(companion.readWriter))
      assertResult(Some(back))(companion.fromWire(v.wire))
    }

  test("WireEnum is java.io.Serializable, so every wire enum base and member is") {
    assert(classOf[java.io.Serializable].isAssignableFrom(classOf[WireEnum]))
    wireEnums.foreach(c => c.values.foreach(v => assert(v.isInstanceOf[java.io.Serializable])))
  }

  wireEnums.foreach { c =>
    test("every value of " + c.getClass.getName + " deserializes to the same singleton") {
      enumRoundTrip(c)
    }
  }

  test("the record 343 value: SourceType.Dblp inside a SourceRef") {
    val ref = ok(SourceRef.create(SourceType.Dblp, "synthetic-snapshot-1", "conf/synthetic/A1"))
    val back = roundTrip(ref)
    assertResult(ref)(back)
    assert(back.sourceType eq SourceType.Dblp)
  }

  test("ExportTable members keep their row codec after Java serialization") {
    ExportTable.values.foreach { t =>
      val back = roundTrip(t)
      assert(back eq t)
      assert(back.rowCodec eq t.rowCodec)
      assertResult(t.recordSchemaVersion)(back.recordSchemaVersion)
    }
  }

  test("non-wire enum members deserialize to the same singleton") {
    val members: Vector[AnyRef] = DoiWrapper.values ++ CrossrefAuthorName.Basis.values ++
      FeatureKind.values ++ OpenAlexEntityId.Kind.values
    assertResult(5 + 4 + 3 + 3)(members.size)
    members.foreach { m =>
      assert(m.isInstanceOf[java.io.Serializable], m.toString)
      assert(roundTrip(m) eq m, m.toString)
    }
  }
}

object JavaSerializationSpec {

  /** One record vector: a name, the codec of its contract and its canonical text. */
  final case class RecordCase(name: String, codec: WireCodec[_], text: String)

  /** Resolves classes through this module's loader, as an executor's loader would. */
  private final class LoaderInputStream(in: InputStream, loader: ClassLoader)
      extends ObjectInputStream(in) {
    override def resolveClass(desc: ObjectStreamClass): Class[_] =
      try Class.forName(desc.getName, false, loader)
      catch { case _: ClassNotFoundException => super.resolveClass(desc) }
  }

  /** Writes `value` with `ObjectOutputStream` and reads it back with `ObjectInputStream`. */
  def roundTrip[A](value: A): A = {
    val bytes = new ByteArrayOutputStream()
    val out = new ObjectOutputStream(bytes)
    try out.writeObject(value)
    finally out.close()
    val in = new LoaderInputStream(
      new ByteArrayInputStream(bytes.toByteArray),
      classOf[JavaSerializationSpec].getClassLoader
    )
    try in.readObject().asInstanceOf[A]
    finally in.close()
  }
}
