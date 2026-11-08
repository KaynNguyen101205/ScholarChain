package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{
  IdHash,
  OrcidWorkClaim,
  Provenance,
  RunIdAllocator,
  SourceRef,
  SourceType,
  WireJson,
  WireValue
}

// Phase 4K (work order 4K-J34-HE-1). SYNTHETIC, without Hadoop: J03's rule for one ORCID claim
// (policy orcid-doi-listing-join-v1 §4), the role tables (record 21 R-2), the two hadoop-local
// codecs (R-1) and the widened identifier completion (R-1a). Every claim is built by the real J02
// assembler from SYNTHETIC bodies. Assertions on values that can hold a holder iD are boolean with a
// fixed message, so no failure repeats an iD.
class OrcidIdentifierFieldRulesSpec extends AnyFunSuite {
  import OrcidIdentifierTestSupport.{d1, doi, redacted}
  import OrcidTestSupport.{holder, oneGroup, partOf, selfDoi, summary}

  private val identifierRun = new RunIdAllocator().allocate()
  private val origin = DblpTestSupport.runId

  private def context(
      snapshot: String = OrcidTestSupport.snapshot,
      run: scholarchain.domain.RunId = origin,
      policy: String = IdentifierObservations.OrcidPolicy
  ): UpstreamContext =
    UpstreamContext(
      UpstreamRole.OrcidClaims,
      SourceType.Orcid,
      snapshot,
      run,
      identifierRun,
      IdentifierBounds.design.maxObservationsPerRecord,
      policy
    )

  /** The one claim J02's assembler derives from one SYNTHETIC summary, as a `claims` line. */
  private def claimLine(ids: String*): String =
    OrcidWorkClaim.write(
      OrcidTestSupport.onlyClaim(
        OrcidTestSupport.assemble(OrcidTestSupport.line(oneGroup(summary(1, ids.toVector))))
      )
    )

  private def tally(o: ObservationOutcome): Map[String, Long] =
    o.tally.values.map { case (c, v) => c.name -> v }

  private def integrity(o: ObservationOutcome): Option[IntegrityFailure] =
    o match {
      case IntegrityFailed(f) => Some(f)
      case _                  => None
    }

  private val counted = Map("INPUT" -> 1L, "ACCEPTED" -> 1L, "INPUT_ORCID_CLAIMS" -> 1L)

  test("role tables: ORCID only under ORCID_CLAIMS, paired with orcid-works-slice-v1") {
    assertResult(Set(SourceType.Orcid))(
      IdentifierObservations.acceptedSources(UpstreamRole.OrcidClaims)
    )
    assert(!IdentifierObservations.acceptedSources(UpstreamRole.SourceNormalize)(SourceType.Orcid))
    assertResult(Set("orcid-works-slice-v1"))(
      IdentifierObservations.policiesFor(UpstreamRole.OrcidClaims, SourceType.Orcid)
    )
    for (source <- SourceType.values if source != SourceType.Orcid)
      assertResult(Set.empty, source.wire)(
        IdentifierObservations.policiesFor(UpstreamRole.OrcidClaims, source)
      )
    assertResult(Set.empty)(IdentifierObservations.acceptedPolicies(UpstreamRole.OrcidClaims))
    assertResult(Vector(SourceOutputs.Claims))(UpstreamRoles.consumed(UpstreamRole.OrcidClaims))
    assertResult(SourceOutputs.Claims)(UpstreamRoles.read(UpstreamRole.OrcidClaims))
    assertResult(3)(UpstreamRole.values.length)
  }

  test("E-4 to E-6: a ONE claim is indexed by its DOI alone, with the policy's provenance") {
    val line = claimLine(selfDoi(d1))
    OrcidClaimObservations.claim(line, context()) match {
      case ClaimOutcome(Some((mapKey, value)), t) =>
        assertResult(counted ++ Map("ORCID_CLAIMS_INDEXED" -> 1L))(tally(ClaimOutcome(None, t)))
        val fields = IdentifierKeys.fields(mapKey)
        assertResult(IdentifierKeys.Listing)(IdentifierKeys.family(mapKey))
        assertResult(Vector("doi", d1))(fields.take(2))
        assertResult("0000000001")(fields(3))
        val holderIsOrderingField = fields(2) == holder
        assert(holderIsOrderingField, "the holder orders the key within its DOI scope")
        assertResult(2)(IdentifierKeys.scopeFields(IdentifierKeys.Listing))
        val r = OrcidDoiIndexRecord.read(value).fold(m => fail(m), identity)
        assertResult(d1)(r.normalizedValue)
        assertResult(IdHash.textHash(line))(r.claimLineSha256)
        assertResult(IdentifierJobNames.Index)(r.provenance.producer)
        assertResult(Some("orcid-doi-listing-join-v1"))(r.provenance.policyVersion)
        assertResult(identifierRun)(r.provenance.runId)
        val sameSources = r.provenance.sources == r.claim.provenance.sources
        assert(sameSources, "the index record keeps the claim's own ORCID SourceRef")
        val roundTrip = OrcidDoiIndexRecord.write(r) == value
        assert(roundTrip, "the index record round-trips byte for byte")
      case other => fail("not indexed: " + other.getClass.getSimpleName)
    }
  }

  test("§4.2: NONE, NONE with a non-self DOI, MALFORMED, CONFLICT and redacted are counted only") {
    val cases = Vector(
      claimLine() -> Map("ORCID_CLAIMS_DOI_NONE" -> 1L),
      claimLine(partOf("doi", doi("parent"))) -> Map(
        "ORCID_CLAIMS_DOI_NONE" -> 1L,
        "ORCID_CLAIMS_DOI_NONE_NON_SELF" -> 1L,
        "ORCID_CLAIMS_WITH_NON_SELF_DOI" -> 1L
      ),
      claimLine(selfDoi("not-a-doi")) -> Map("ORCID_CLAIMS_DOI_MALFORMED" -> 1L),
      claimLine(selfDoi(doi("c1")), selfDoi(doi("c2"))) -> Map("ORCID_CLAIMS_DOI_CONFLICT" -> 1L),
      claimLine(selfDoi(redacted)) -> Map("ORCID_CLAIMS_REDACTED_DOI" -> 1L),
      claimLine(selfDoi(d1), partOf("doi", doi("parent"))) -> Map(
        "ORCID_CLAIMS_INDEXED" -> 1L,
        "ORCID_CLAIMS_WITH_NON_SELF_DOI" -> 1L
      )
    )
    cases.zipWithIndex.foreach { case ((line, expected), i) =>
      val o = OrcidClaimObservations.claim(line, context())
      assertResult(counted ++ expected, "case " + i)(tally(o))
      o match {
        case ClaimOutcome(index, _) =>
          assertResult(expected.contains("ORCID_CLAIMS_INDEXED"), "case " + i)(index.isDefined)
        case other => fail("case " + i + ": " + other.getClass.getSimpleName)
      }
    }
  }

  test("E-1 and E-2: a foreign or undecodable claim FAILS the run, and names no iD") {
    val line = claimLine(selfDoi(d1))
    val claim = OrcidWorkClaim.read(line).toOption.get
    val produced = OrcidWorkClaim.write(
      OrcidWorkClaim
        .create(
          claim.orcid,
          claim.putCodeOrdinal,
          claim.doiStatus,
          claim.doi,
          claim.selfDoiDistinctCount,
          claim.selfDoiMalformedCount,
          claim.nonSelfDoiCount,
          claim.externalIdTypes,
          claim.sourceKind,
          claim.assertionOriginKind,
          claim.visibility,
          claim.year,
          Provenance
            .create(
              "SomeOtherJob",
              claim.provenance.sources,
              None,
              claim.provenance.runId,
              claim.provenance.policyVersion,
              None,
              None,
              None
            )
            .toOption
            .get
        )
        .toOption
        .get
    )
    val cases = Vector(
      (line, context(snapshot = "another-snapshot"), IntegrityReason.UpstreamSourceMismatch),
      (line, context(run = identifierRun), IntegrityReason.UpstreamSourceMismatch),
      (line, context(policy = "openalex-slice-v1"), IntegrityReason.UnsupportedUpstreamPolicy),
      (produced, context(), IntegrityReason.UpstreamSourceMismatch),
      ("{\"not\":\"a claim\"}", context(), IntegrityReason.UpstreamDecodeFailed),
      (line.replace("\"public\"", "\"limited\""), context(), IntegrityReason.UpstreamDecodeFailed)
    )
    cases.zipWithIndex.foreach { case ((text, ctx, reason), i) =>
      val failure = integrity(OrcidClaimObservations.claim(text, ctx))
      assertResult(Some(reason), "case " + i)(failure.map(_.reason))
      val clean = failure.forall(f => !f.detail.contains(holder) && !f.detail.contains(d1))
      assert(clean, "case " + i + ": the failure detail names no iD and no DOI")
    }
  }

  test("orcid-doi-index-v1 is read strictly") {
    val value = OrcidClaimObservations.claim(claimLine(selfDoi(d1)), context()) match {
      case ClaimOutcome(Some((_, v)), _) => v
      case _                             => fail("not indexed")
    }
    def edited(name: String, to: WireValue): String =
      WireJson.parse(value).toOption.get match {
        case WireValue.WObject(fields) =>
          WireJson.render(WireValue.WObject(fields.map {
            case (`name`, _) => name -> to
            case other       => other
          }))
        case _ => fail("not an object")
      }
    assert(OrcidDoiIndexRecord.read(value).isRight)
    val refused = Vector(
      edited("normalizedValue", WireValue.WString(doi("d9"))),
      edited("normalizedValue", WireValue.WString("10.5555/SC4K-SYNTHETIC.D1")),
      edited("namespace", WireValue.WString("orcid")),
      edited("schemaVersion", WireValue.WString("orcid-doi-index-v2")),
      edited("claimLineSha256", WireValue.WString("sha256:00")),
      edited("originPolicyVersion", WireValue.WString("openalex-slice-v1")),
      value.dropRight(1) + ",\"extra\":1}"
    )
    refused.zipWithIndex.foreach { case (t, i) =>
      assert(OrcidDoiIndexRecord.read(t).isLeft, "case " + i + " must be refused")
    }
  }

  test("orcid-doi-listing-v1 is read strictly: counts, oversize and the attachment agree") {
    val holderRef =
      SourceRef.create(SourceType.Orcid, OrcidTestSupport.snapshot, holder).toOption.get
    val provenance = Provenance
      .create(
        IdentifierJobNames.Join,
        Vector(holderRef),
        None,
        identifierRun,
        Some(IdentifierJobNames.ListingPolicyVersion),
        None,
        None,
        None
      )
      .toOption
      .get
    val member = ListingMember(
      holder,
      1,
      OrcidTestSupport.snapshot,
      origin,
      IdentifierObservations.OrcidPolicy,
      "HOLDER_OWN_ID",
      "IMPLIED",
      Some(2018),
      IdHash.textHash("index line")
    )
    val digest = new OrcidListingKeys.Digest
    digest.listing(holder, 1, member.indexLineSha256)
    val record = OrcidDoiListingRecord(
      d1,
      1L,
      1L,
      0L,
      0L,
      Vector.empty,
      None,
      None,
      1024,
      false,
      digest.result,
      Vector.empty,
      Vector(member),
      provenance
    )
    val text = OrcidDoiListingRecord.write(record)
    val read = OrcidDoiListingRecord.read(text)
    assert(read == Right(record), "an ORCID-only (J-4) record round-trips")
    val refused = Vector(
      text.replace("\"listingCount\":1", "\"listingCount\":2"),
      text.replace("\"oversize\":false", "\"oversize\":true"),
      text.replace("\"exactGroupId\":null", "\"exactGroupId\":\"eig1:x\""),
      text.replace("\"attachmentObservationId\":null", "\"attachmentObservationId\":\"eio1:x\""),
      text.replace("\"memberLimit\":1024", "\"memberLimit\":1"),
      text.replace("\"subjectCount\":0", "\"subjectCount\":1"),
      text.replace("orcid-doi-listing-join-v1", "exact-identifier-v1")
    )
    refused.zipWithIndex.foreach { case (t, i) =>
      assert(t != text, "case " + i + " edits the record")
      assert(OrcidDoiListingRecord.read(t).isLeft, "case " + i + " must be refused")
    }
  }

  test("identifier-run-completion-v1 admits up to three upstreams, one per role (R-1a)") {
    val sha = "sha256:" + "0" * 64
    def upstream(role: UpstreamRole, source: SourceType, policy: String, evidence: String) =
      UpstreamRecord(role, source, origin.value, "s", "/r", sha, sha, sha, policy, evidence)
    val dblp = upstream(UpstreamRole.DblpExtract, SourceType.Dblp, "dblp-slice-v2", "SYNTHETIC")
    val orcid =
      upstream(UpstreamRole.OrcidClaims, SourceType.Orcid, "orcid-works-slice-v1", "SYNTHETIC")
    val crossref =
      upstream(UpstreamRole.SourceNormalize, SourceType.Crossref, "crossref-slice-v1", "SYNTHETIC")
    def completion(ups: Vector[UpstreamRecord]) =
      IdentifierRunCompletionCodec.render(
        IdentifierRunCompletion(
          identifierRun.value,
          "s",
          IdentifierJobNames.All.map(_ -> sha),
          ups,
          1L,
          1L,
          0L,
          1L,
          0L,
          0L,
          0L
        )
      )
    assert(IdentifierRunCompletionCodec.parse(completion(Vector(dblp, orcid, crossref))).isDefined)
    assert(IdentifierRunCompletionCodec.parse(completion(Vector(orcid))).isDefined)
    val refused = Vector(
      Vector(dblp, crossref, orcid), // not sorted by role
      Vector(dblp, orcid, orcid), // a repeated role
      Vector(dblp, orcid.copy(source = SourceType.OpenAlex, policyVersion = "openalex-slice-v1")),
      Vector(
        dblp,
        crossref.copy(source = SourceType.Orcid, policyVersion = "orcid-works-slice-v1")
      ),
      Vector(dblp, orcid.copy(policyVersion = "crossref-slice-v1"))
    )
    refused.zipWithIndex.foreach { case (ups, i) =>
      assert(IdentifierRunCompletionCodec.parse(completion(ups)).isEmpty, "case " + i)
    }
  }
}
