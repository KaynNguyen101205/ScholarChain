package scholarchain.hadoop

import java.nio.charset.StandardCharsets

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{
  OrcidAssertionOriginKind,
  OrcidDoiStatus,
  OrcidSourceKind,
  OrcidVisibility,
  OrcidWorkClaim,
  SourceType
}

import DblpTestSupport.utf8
import OrcidTestSupport.*
import SourceRejectReason.*

// The J02 ORCID rules (`orcid-works-slice-v1`), record by record, without Hadoop. EVERY INPUT HERE
// IS SYNTHETIC, built by OrcidTestSupport; none is evidence about a real ORCID record. The one real
// input is checked in OrcidTrackedProjectionSpec.
//
// The DOI status, kinds, visibility and year are the contract's (`orcid-work-claim-v1`); these specs
// show that J02 reads the right provider fields and hands them to the contract, not that the
// contract's own rules hold (its specs are domain-engineer's). Every assertion is boolean with a
// fixed message, so no failure repeats an iD.
class OrcidFieldRulesSpec extends AnyFunSuite {

  private def refusedAs(
      text: String,
      reason: SourceRejectReason,
      fieldPath: Option[String]
  ): SourceRejectRecord = {
    val outcome = assemble(text)
    val reject = rejection(outcome)
    assert(reject.isDefined, "the record must be refused")
    val r = reject.get
    val sameReason = r.reason == reason
    assert(sameReason, "the reject reason differs from the expected one")
    val samePath = r.fieldPath == fieldPath
    assert(samePath, "the reject field path differs from the expected one")
    val counted = outcome.counters(OrcidCounters.Rejected) == 1L &&
      outcome.counters(OrcidCounters.reject(reason)) == 1L &&
      outcome.counters(OrcidCounters.Accepted) == 0L && outcome.counters(OrcidCounters.Claims) == 0L
    assert(counted, "a refused record counts REJECTED and its reason, and no claim")
    r
  }

  private def cause(text: String): Set[CounterName] = {
    val counters = assemble(text).counters
    OrcidCounters.RefusalCauses.filter(c => counters(c) > 0L).toSet
  }

  private def status(c: OrcidWorkClaim, s: OrcidDoiStatus): Boolean = c.doiStatus == s

  // ---- DOI status ------------------------------------------------------------------------------

  test("SYNTHETIC: a summary with no DOI gives one claim with status NONE and no DOI") {
    val c = onlyClaim(assemble(line(oneGroup(summary(7)))))
    val ok = status(c, OrcidDoiStatus.NoDoi) && c.doi.isEmpty && c.selfDoiDistinctCount == 0 &&
      c.selfDoiMalformedCount == 0 && c.nonSelfDoiCount == 0 && c.externalIdTypes.isEmpty
    assert(ok, "a summary with no external ID must give NONE with null doi and zero counts")
  }

  test("SYNTHETIC: one self DOI gives ONE, in its normalized form") {
    val c = onlyClaim(
      assemble(line(oneGroup(summary(7, Vector(selfDoi("https://doi.org/10.5555/AbC"))))))
    )
    val ok = status(c, OrcidDoiStatus.One) && c.doi.contains("10.5555/abc") &&
      c.selfDoiDistinctCount == 1 && c.joinableDoi.contains("10.5555/abc")
    assert(ok, "one self DOI must give ONE with the normalized DOI")
  }

  test("SYNTHETIC: a self DOI that does not normalize, or has no value, gives MALFORMED") {
    val notShaped = onlyClaim(assemble(line(oneGroup(summary(7, Vector(selfDoi("not-a-doi")))))))
    val ok1 = status(notShaped, OrcidDoiStatus.Malformed) && notShaped.doi.isEmpty &&
      notShaped.selfDoiMalformedCount == 1
    assert(ok1, "an unshaped self DOI must give MALFORMED")
    val nullValue =
      onlyClaim(assemble(line(oneGroup(summary(7, Vector(extId("doi", None, Some("self"))))))))
    assert(status(nullValue, OrcidDoiStatus.Malformed), "a null self DOI value must give MALFORMED")
    val beside = onlyClaim(
      assemble(line(oneGroup(summary(7, Vector(selfDoi("10.5555/ok"), selfDoi("bad"))))))
    )
    val ok3 = status(beside, OrcidDoiStatus.Malformed) && beside.doi.isEmpty &&
      beside.selfDoiDistinctCount == 1 && beside.selfDoiMalformedCount == 1
    assert(ok3, "a malformed self DOI beside a valid one must give MALFORMED, choosing none")
  }

  test("SYNTHETIC: two distinct self DOIs give CONFLICT, and no DOI is chosen") {
    val c = onlyClaim(
      assemble(line(oneGroup(summary(7, Vector(selfDoi("10.5555/a"), selfDoi("10.5555/b"))))))
    )
    val ok = status(c, OrcidDoiStatus.Conflict) && c.doi.isEmpty && c.selfDoiDistinctCount == 2
    assert(ok, "two distinct self DOIs must give CONFLICT with null doi")
  }

  test("SYNTHETIC: normalized variants of one DOI are one value and never a CONFLICT") {
    val ids = Vector(
      selfDoi("10.5555/Same"),
      selfDoi("https://doi.org/10.5555/same"),
      selfDoi("DOI:10.5555/SAME"),
      selfDoi("http://dx.doi.org/10.5555/same")
    )
    val c = onlyClaim(assemble(line(oneGroup(summary(7, ids)))))
    val ok = status(c, OrcidDoiStatus.One) && c.doi.contains("10.5555/same") &&
      c.selfDoiDistinctCount == 1 && c.selfDoiMalformedCount == 0
    assert(ok, "variants of one DOI must give ONE, not CONFLICT")
  }

  test("SYNTHETIC: a part-of-only DOI is not listed: NONE, counted as non-self") {
    val c = onlyClaim(assemble(line(oneGroup(summary(7, Vector(partOf("doi", "10.5555/book")))))))
    val ok = status(c, OrcidDoiStatus.NoDoi) && c.doi.isEmpty && c.nonSelfDoiCount == 1
    assert(ok, "a part-of DOI must give NONE with nonSelfDoiCount 1")
    val noRelationship =
      onlyClaim(assemble(line(oneGroup(summary(7, Vector(extId("doi", Some("10.5555/x"), None)))))))
    val ok2 = status(noRelationship, OrcidDoiStatus.NoDoi) && noRelationship.nonSelfDoiCount == 1
    assert(ok2, "a DOI with no relationship must not count as listed")
    val otherCase =
      onlyClaim(
        assemble(line(oneGroup(summary(7, Vector(extId("doi", Some("10.5555/x"), Some("SELF")))))))
      )
    assert(status(otherCase, OrcidDoiStatus.NoDoi), "only the exact relationship self counts")
    val upperType =
      onlyClaim(
        assemble(
          line(oneGroup(summary(7, Vector(extId("DOI", Some("10.5555/x"), Some("part-of"))))))
        )
      )
    val ok4 = status(upperType, OrcidDoiStatus.NoDoi) && upperType.nonSelfDoiCount == 0
    assert(ok4, "only the exact type doi is a DOI")
  }

  test("SYNTHETIC: group-level external IDs are never read") {
    val g = group(Vector(summary(7)), groupIds = Vector(selfDoi("10.5555/group-level")))
    val c = onlyClaim(assemble(line(body(Vector(g)))))
    assert(status(c, OrcidDoiStatus.NoDoi), "a group-level self DOI must not reach the claim")
  }

  test("SYNTHETIC: other self types are kept as types only, sorted; part-of types are not") {
    val ids =
      Vector(selfId("isbn", "x"), selfId("arxiv", "y"), partOf("issn", "z"), selfDoi("10.5555/t"))
    val c = onlyClaim(assemble(line(oneGroup(summary(7, ids)))))
    val ok = c.externalIdTypes == Vector("arxiv", "isbn") && status(c, OrcidDoiStatus.One)
    assert(ok, "externalIdTypes must be the sorted self types other than doi")
    refusedAs(
      line(oneGroup(summary(7, Vector(selfId("Bad Type", "x"))))),
      SchemaFailure,
      Some("works.group[0].work-summary[0]")
    )
  }

  // ---- the empty works list ----------------------------------------------------------------------

  test("SYNTHETIC: an empty works list is accepted with 0 claims and counted, not an error") {
    Vector(body(Vector.empty), s"""{"path":"/$holder/works"}""").foreach { b =>
      val outcome = assemble(line(b))
      assert(accepted(outcome), "an empty list must be accepted")
      val ok = claims(outcome).isEmpty && outcome.counters(OrcidCounters.EmptyWorksList) == 1L &&
        outcome.counters(OrcidCounters.Claims) == 0L &&
        outcome.counters(OrcidCounters.Rejected) == 0L
      assert(ok, "an empty list must give 0 claims and EMPTY_WORKS_LIST 1")
    }
    val noSummaries = assemble(line(body(Vector(group(Vector.empty)))))
    val ok = accepted(noSummaries) && claims(noSummaries).isEmpty &&
      noSummaries.counters(OrcidCounters.EmptyWorksList) == 0L
    assert(ok, "a group with no summary gives 0 claims but is not an empty list")
  }

  // ---- source and assertion-origin kinds ---------------------------------------------------------

  test("SYNTHETIC: every source kind: CLIENT, HOLDER_OWN_ID, OTHER_ORCID_ID and ABSENT") {
    def kind(src: String): OrcidSourceKind =
      onlyClaim(assemble(line(oneGroup(summary(7, src = src))))).sourceKind
    assert(kind(source(sourceClient = clientBranch)) == OrcidSourceKind.Client, "CLIENT")
    assert(kind(ownSource()) == OrcidSourceKind.HolderOwnId, "HOLDER_OWN_ID")
    assert(
      kind(source(sourceOrcid = orcidBranch(sentinel))) == OrcidSourceKind.OtherOrcidId,
      "OTHER"
    )
    assert(kind(source()) == OrcidSourceKind.Absent, "ABSENT: both branches null, name only")
    assert(kind("null") == OrcidSourceKind.Absent, "ABSENT: a null source")
    val noSource = summary(7).replace(s""""source":${ownSource()},""", "")
    assert(!noSource.contains("\"source\""), "the source was removed")
    val absent = onlyClaim(assemble(line(oneGroup(noSource))))
    assert(absent.sourceKind == OrcidSourceKind.Absent, "ABSENT: an absent source")
  }

  test("SYNTHETIC: an assertion origin with both branches absent or null is IMPLIED") {
    def origin(src: String): OrcidAssertionOriginKind =
      onlyClaim(assemble(line(oneGroup(summary(7, src = src))))).assertionOriginKind
    assert(origin(ownSource()) == OrcidAssertionOriginKind.Implied, "IMPLIED with nulls")
    val named = source(sourceOrcid = orcidBranch(holder), originName = "{\"value\":\"SYNTHETIC\"}")
    assert(origin(named) == OrcidAssertionOriginKind.Implied, "IMPLIED whatever the name")
    val c =
      onlyClaim(assemble(line(oneGroup(summary(7, src = source(sourceClient = clientBranch))))))
    assert(
      c.effectiveAssertionOriginKind == OrcidSourceKind.Client,
      "IMPLIED takes the source kind"
    )
    val stated = source(sourceClient = clientBranch, originOrcid = orcidBranch(holder))
    assert(origin(stated) == OrcidAssertionOriginKind.HolderOwnId, "a stated holder origin")
    val client = source(sourceOrcid = orcidBranch(holder), originClient = clientBranch)
    assert(origin(client) == OrcidAssertionOriginKind.Client, "a stated client origin")
    val other = source(sourceClient = clientBranch, originOrcid = orcidBranch(sentinel))
    assert(origin(other) == OrcidAssertionOriginKind.OtherOrcidId, "a stated other origin")
  }

  test("SYNTHETIC: a source stating both branches, or a malformed iD path, refuses the record") {
    val both = source(sourceOrcid = orcidBranch(holder), sourceClient = clientBranch)
    refusedAs(
      line(oneGroup(summary(7, src = both))),
      SchemaFailure,
      Some("works.group[0].work-summary[0].source")
    )
    val badPath = source(sourceOrcid = orcidBranch("0000-0000-0000-0000"))
    refusedAs(
      line(oneGroup(summary(7, src = badPath))),
      SchemaFailure,
      Some("works.group[0].work-summary[0].source")
    )
    val noPath = source(sourceOrcid = "{\"host\":\"orcid.org\"}")
    refusedAs(
      line(oneGroup(summary(7, src = noPath))),
      MalformedField,
      Some("works.group[0].work-summary[0].source.source-orcid.path")
    )
    refusedAs(
      line(oneGroup(summary(7, src = "[]"))),
      MalformedField,
      Some("works.group[0].work-summary[0].source")
    )
  }

  // ---- visibility and the iD echo -----------------------------------------------------------------

  test("SYNTHETIC: a non-public visibility refuses the whole record") {
    Vector("\"private\"", "\"limited\"", "\"registered-only\"", "\"PUBLIC\"", "null", "1").foreach {
      v =>
        val text = line(oneGroup(summary(7), summary(8, visibility = v)))
        refusedAs(text, SchemaFailure, Some("works"))
        assert(cause(text) == Set(OrcidCounters.RefusedNonPublicVisibility), "the visibility cause")
    }
    val missing = summary(7).replace(",\"visibility\":\"public\"", "")
    assert(!missing.contains("visibility"), "fixture")
    refusedAs(
      line(oneGroup(missing)),
      MalformedField,
      Some("works.group[0].work-summary[0].visibility")
    )
    val c = onlyClaim(assemble(line(oneGroup(summary(7)))))
    assert(c.visibility == OrcidVisibility.Public, "a public summary is public")
  }

  test("SYNTHETIC: an iD echo that is not the holder refuses the record") {
    val worksEcho = line(body(Vector(group(Vector(summary(7)))), id = otherHolder))
    refusedAs(worksEcho, InvalidAnchor, Some("works.path"))
    assert(cause(worksEcho) == Set(OrcidCounters.RefusedIdMismatch), "the works echo cause")
    val summaryEcho = line(oneGroup(summary(7, id = otherHolder)))
    refusedAs(summaryEcho, InvalidAnchor, Some("works.group[0].work-summary[0].path"))
    assert(cause(summaryEcho) == Set(OrcidCounters.RefusedIdMismatch), "the summary echo cause")
    val emptyEcho = line(body(Vector.empty, id = otherHolder))
    refusedAs(emptyEcho, InvalidAnchor, Some("works.path"))
    val noEcho = line(s"""{"group":[]}""")
    refusedAs(noEcho, MalformedField, Some("works.path"))
    val otherForm = line(s"""{"group":[],"path":"/$holder/works/"}""")
    refusedAs(otherForm, InvalidAnchor, Some("works.path"))
  }

  // ---- ordinals ----------------------------------------------------------------------------------

  test("SYNTHETIC: several summaries get ordinals 1 to n in document order, across groups") {
    val g1 = group(Vector(summary(900, Vector(selfDoi("10.5555/one"))), summary(5)))
    val g2 = group(Vector(summary(77, Vector(selfDoi("10.5555/three")))))
    val outcome = assemble(line(body(Vector(g1, g2))))
    val cs = claims(outcome)
    val ok = cs.map(_.putCodeOrdinal) == Vector(1, 2, 3) &&
      cs.map(_.doi) == Vector(Some("10.5555/one"), None, Some("10.5555/three")) &&
      cs.forall(_.orcid == holder)
    assert(ok, "the ordinals must follow document order and never the put-code value")
    val counted = outcome.counters(OrcidCounters.Claims) == 3L &&
      outcome.counters(OrcidCounters.DoiStatusOne) == 2L &&
      outcome.counters(OrcidCounters.DoiStatusNone) == 1L
    assert(counted, "CLAIMS and the DOI status counters")
  }

  test("SYNTHETIC: a repeated put-code, a missing one or a non-integer one refuses the record") {
    refusedAs(
      line(body(Vector(group(Vector(summary(5))), group(Vector(summary(5)))))),
      InvalidAnchor,
      Some("works.group[1].work-summary[0].put-code")
    )
    val missing = summary(5).replace("\"put-code\":5,", "")
    refusedAs(line(oneGroup(missing)), MissingId, Some("works.group[0].work-summary[0].put-code"))
    val text = summary(5).replace("\"put-code\":5", "\"put-code\":\"5\"")
    refusedAs(line(oneGroup(text)), MalformedField, Some("works.group[0].work-summary[0].put-code"))
    val negative = summary(5).replace("\"put-code\":5", "\"put-code\":-5")
    refusedAs(
      line(oneGroup(negative)),
      MalformedField,
      Some("works.group[0].work-summary[0].put-code")
    )
  }

  // ---- redacted DOIs -----------------------------------------------------------------------------

  test("SYNTHETIC: a redacted DOI is kept in the claim but is never joinable") {
    val redacted = "10.0000/scholarchain-redacted-v1.r1.1"
    val outcome = assemble(line(oneGroup(summary(7, Vector(selfDoi(redacted))))))
    val c = onlyClaim(outcome)
    val ok = status(c, OrcidDoiStatus.One) && c.doi.contains(redacted) && c.joinableDoi.isEmpty &&
      outcome.counters(OrcidCounters.RedactedDoi) == 1L
    assert(ok, "a redacted DOI is ONE, carried, not joinable and counted")
    val badDoi = "scholarchain-redacted-v1-malformed-r1-1"
    val malformed = onlyClaim(assemble(line(oneGroup(summary(7, Vector(selfDoi(badDoi)))))))
    assert(status(malformed, OrcidDoiStatus.Malformed), "a malformed token stays MALFORMED")
  }

  // ---- the year ----------------------------------------------------------------------------------

  test("SYNTHETIC: the year comes from publication-date.year.value only") {
    assert(onlyClaim(assemble(line(oneGroup(summary(7))))).year.contains(2018), "year 2018")
    assert(onlyClaim(assemble(line(oneGroup(summary(7, year = "null"))))).year.isEmpty, "null year")
    val noDate = summary(7).replace(
      "\"publication-date\":{\"year\":{\"value\":\"2018\"},\"month\":null,\"day\":null},",
      ""
    )
    assert(!noDate.contains("publication-date"), "fixture")
    assert(onlyClaim(assemble(line(oneGroup(noDate)))).year.isEmpty, "absent date")
    refusedAs(
      line(oneGroup(summary(7, year = "{\"value\":\"18\"}"))),
      InvalidYear,
      Some("works.group[0].work-summary[0].publication-date.year.value")
    )
    refusedAs(
      line(oneGroup(summary(7, year = "{\"value\":2018}"))),
      MalformedField,
      Some("works.group[0].work-summary[0].publication-date.year.value")
    )
  }

  // ---- forbidden keys and the error envelope -----------------------------------------------------

  test("SYNTHETIC: a forbidden key anywhere refuses the record") {
    val top = line(body(Vector(group(Vector(summary(7)))), extra = "\"person\":{}"))
    refusedAs(top, SchemaFailure, Some("works"))
    assert(cause(top) == Set(OrcidCounters.RefusedForbiddenKey), "the forbidden cause")
    val nested = line(oneGroup(summary(7, extra = "\"email\":\"x\"")))
    refusedAs(nested, SchemaFailure, Some("works"))
    val credential = line(oneGroup(summary(7, extra = "\"Access_Token\":\"x\"")))
    refusedAs(credential, SchemaFailure, Some("works"))
    val both = line(oneGroup(summary(7, visibility = "\"private\"", extra = "\"name\":\"x\"")))
    assert(cause(both) == Set(OrcidCounters.RefusedForbiddenKey), "a forbidden key wins")
    val recordOnly = line(body(Vector.empty, extra = "\"activities-summary\":null"))
    refusedAs(recordOnly, SchemaFailure, Some("works"))
  }

  test("SYNTHETIC: an error envelope refuses the record") {
    val text = line(s"""{"response-code":404,"developer-message":"x","path":"/$holder/works"}""")
    refusedAs(text, MalformedField, Some("works"))
    assert(cause(text) == Set(OrcidCounters.RefusedErrorEnvelope), "the error-envelope cause")
  }

  // ---- malformed lines and envelopes -------------------------------------------------------------

  test("SYNTHETIC: malformed lines and envelopes refuse the record with no claim") {
    val good = line(oneGroup(summary(7)))
    refusedAs("{not json", MalformedJson, None)
    refusedAs("[]", NotAJsonObject, None)
    refusedAs("   ", BlankLine, None)
    refusedAs(
      good.replace("orcid-works-input-v1", "orcid-works-input-v2"),
      MalformedField,
      Some("schemaVersion")
    )
    refusedAs(good.replace(s""""orcid":"$holder",""", ""), MissingId, Some("orcid"))
    refusedAs(good.replace(s""""orcid":"$holder"""", "\"orcid\":7"), MalformedField, Some("orcid"))
    val badCheck = holder.dropRight(1) + (if (holder.last == '0') "1" else "0")
    refusedAs(
      line(oneGroup(summary(7, id = badCheck)), id = badCheck),
      InvalidAnchor,
      Some("orcid")
    )
    refusedAs(line(body(Vector.empty, id = sentinel), id = sentinel), InvalidAnchor, Some("orcid"))
    refusedAs(good.replace(",\"works\":", ",\"extra\":1,\"works\":"), MalformedField, None)
    refusedAs(
      envelope(s""""schemaVersion":"orcid-works-input-v1","orcid":"$holder","works":[]"""),
      MalformedField,
      Some("works")
    )
    refusedAs(
      envelope(s""""schemaVersion":"orcid-works-input-v1","orcid":"$holder""""),
      MalformedField,
      Some("works")
    )
    refusedAs(
      line(s"""{"group":null,"path":"/$holder/works"}"""),
      MalformedField,
      Some("works.group")
    )
    refusedAs(line(body(Vector("1"))), MalformedField, Some("works.group[0]"))
    refusedAs(
      line(body(Vector("{\"work-summary\":{}}"))),
      MalformedField,
      Some("works.group[0].work-summary")
    )
    refusedAs(line(oneGroup("[]")), MalformedField, Some("works.group[0].work-summary[0]"))
    val lone = good.replace("SYNTHETIC title", "\\ud800")
    assert(lone.contains("\\ud800"), "fixture")
    refusedAs(lone, InvalidText, None)
    val badEntry = summary(7, Vector("{\"external-id-value\":\"x\"}"))
    refusedAs(
      line(oneGroup(badEntry)),
      MalformedField,
      Some("works.group[0].work-summary[0].external-ids.external-id[0].external-id-type")
    )
  }

  test("SYNTHETIC: a reject keeps no excerpt, and its key is the holder only when valid") {
    val mismatch = refusedAs(
      line(oneGroup(summary(7, id = otherHolder))),
      InvalidAnchor,
      Some("works.group[0].work-summary[0].path")
    )
    val ok = mismatch.excerpt == "" && mismatch.key.contains(holder) &&
      mismatch.source == SourceType.Orcid && mismatch.sha256.startsWith("sha256:")
    assert(ok, "an ORCID reject has an empty excerpt and the holder as its key")
    val unkeyed = refusedAs("{not json", MalformedJson, None)
    assert(unkeyed.excerpt == "" && unkeyed.key.isEmpty, "an unparsed line has no key")
    val sentinelKey = refusedAs(
      line(body(Vector.empty, id = sentinel), id = sentinel),
      InvalidAnchor,
      Some("orcid")
    )
    assert(sentinelKey.key.isEmpty, "the sentinel is never a reject key")
  }

  test("SYNTHETIC: the pre-count bound refuses a record with too many members") {
    val limits = SourceTestSupport.records.copy(maxArrayMembers = 2)
    val text = line(oneGroup(summary(1), summary(2), summary(3)))
    val outcome = assemble(text, limits)
    val reject = rejection(outcome)
    val ok = reject.exists(r =>
      r.reason == TooManyArrayMembers && r.fieldPath.contains("works.group[0].work-summary")
    )
    assert(ok, "three summaries above a bound of 2 must be TOO_MANY_ARRAY_MEMBERS")
    val bundle = assemble(text, SourceTestSupport.records.copy(maxBundleBytes = 64))
    assert(rejection(bundle).exists(_.reason == BundleTooLarge), "BUNDLE_TOO_LARGE")
  }

  // ---- provenance, the bundle and the input builder ----------------------------------------------

  test("SYNTHETIC: every claim carries ORCID provenance: the holder, the run and the version") {
    val c = onlyClaim(assemble(line(oneGroup(summary(7)))))
    val p = c.provenance
    val ok = p.sources.size == 1 && p.sources.head.sourceType == SourceType.Orcid &&
      p.sources.head.recordId == holder && p.sources.head.snapshot == snapshot &&
      p.runId == DblpTestSupport.runId && p.policyVersion.contains("orcid-works-slice-v1") &&
      p.producer == SourceJobNames.Normalize && p.sourcesPointer.isEmpty &&
      c.schemaVersion == "orcid-work-claim-v1"
    assert(ok, "the provenance must be ORCID, the holder, the run and the normalizer version")
  }

  test("SYNTHETIC: the bundle reads back strictly, and a changed bundle does not") {
    val outcome = assemble(line(oneGroup(summary(7), summary(8))))
    val bundle = outcome.asInstanceOf[OrcidAccepted].bundle
    assert(OrcidClaimBundle.read(bundle).isRight, "the bundle reads back")
    assert(OrcidClaimBundle.read(bundle + " ").isLeft, "a non-canonical bundle is refused")
    val swapped = bundle.replace("\"putCodeOrdinal\":2", "\"putCodeOrdinal\":3")
    assert(OrcidClaimBundle.read(swapped).isLeft, "ordinals must be 1 to n")
    val empty = assemble(line(body(Vector.empty))).asInstanceOf[OrcidAccepted]
    val ok = OrcidClaimBundle.read(empty.bundle).exists(_.claims.isEmpty) && empty.claims == 0
    assert(ok, "an empty list gives a bundle with no claim")
  }

  test("SYNTHETIC: the input builder compacts a pretty-printed raw body without changing it") {
    val pretty =
      "{\n  \"group\" : [ ],\n  \"last-modified-date\" : {\"value\" : 1786665600000},\n" +
        s"""  "path" : "/$holder/works"\n}\n"""
    val built = OrcidWorksInput.line(holder, utf8(pretty))
    val expected = s"""{"schemaVersion":"orcid-works-input-v1","orcid":"$holder",""" +
      s""""works":{"group":[],"last-modified-date":{"value":1786665600000},"path":"/$holder/works"}}"""
    assert(built == Right(expected), "the builder must keep order and number text")
    assert(OrcidWorksInput.line(holder, utf8("{\"a\":")).isLeft, "a non-JSON body is refused")
    val bom =
      Array[Byte](0xef.toByte, 0xbb.toByte, 0xbf.toByte) ++ "{}".getBytes(StandardCharsets.UTF_8)
    assert(OrcidWorksInput.line(holder, bom).isLeft, "a byte order mark is refused")
    assert(accepted(assemble(expected)), "the built line is accepted")
  }

  test("SYNTHETIC: unread keys of a raw summary change nothing") {
    val plain = onlyClaim(assemble(line(oneGroup(summary(7, Vector(selfDoi("10.5555/u")))))))
    val extra = onlyClaim(
      assemble(
        line(
          oneGroup(summary(7, Vector(selfDoi("10.5555/u")), extra = "\"short-description\":\"x\""))
        )
      )
    )
    assert(OrcidWorkClaim.write(plain) == OrcidWorkClaim.write(extra), "an unread key is not read")
  }

  // ---- follow-up F1: exact echoes; F2: the builder's text check ------------------------------------

  test("SYNTHETIC: F1: a work-summary path must equal /{holder}/work/{put-code} exactly") {
    val exact = summary(7)
    assert(accepted(assemble(line(oneGroup(exact)))), "the exact echo is accepted")
    val noPath = exact.replace(s""","path":"/$holder/work/7"""", "")
    assert(!noPath.contains("/work/"), "fixture")
    assert(accepted(assemble(line(oneGroup(noPath)))), "an absent path is accepted")
    val at = Some("works.group[0].work-summary[0].path")
    Vector(s"/$holder/work/999", s"/$holder/work/", s"/$holder/work/7/", s"/$holder/work/07")
      .foreach { other =>
        val text =
          line(oneGroup(exact.replace(s""""path":"/$holder/work/7"""", s""""path":"$other"""")))
        refusedAs(text, InvalidAnchor, at)
        assert(cause(text).isEmpty, "a put-code part that differs is not an iD mismatch")
      }
    val otherId = line(oneGroup(summary(7, id = otherHolder)))
    refusedAs(otherId, InvalidAnchor, at)
    assert(cause(otherId) == Set(OrcidCounters.RefusedIdMismatch), "another iD part is a mismatch")
  }

  test("SYNTHETIC: F1: a stated holder iD branch must carry the holder's uri and host") {
    def branch(uri: String, host: String): String =
      s"""{"uri":"$uri","path":"$holder","host":"$host"}"""
    val good = branch(s"https://orcid.org/$holder", "orcid.org")
    val c = onlyClaim(assemble(line(oneGroup(summary(7, src = source(sourceOrcid = good))))))
    assert(c.sourceKind == OrcidSourceKind.HolderOwnId, "a consistent holder branch is accepted")
    val bad = Vector(
      branch(s"https://orcid.org/$otherHolder", "orcid.org"),
      branch(s"https://sandbox.orcid.org/$holder", "orcid.org"),
      branch(s"http://orcid.org/$holder", "orcid.org"),
      branch(s"https://orcid.org/$holder", "sandbox.orcid.org"),
      s"""{"path":"$holder","host":"orcid.org"}""",
      s"""{"uri":"https://orcid.org/$holder","path":"$holder"}""",
      s"""{"uri":null,"path":"$holder","host":"orcid.org"}"""
    )
    bad.foreach { b =>
      val asSource = line(oneGroup(summary(7, src = source(sourceOrcid = b))))
      refusedAs(asSource, InvalidAnchor, Some("works.group[0].work-summary[0].source.source-orcid"))
      assert(cause(asSource) == Set(OrcidCounters.RefusedIdMismatch), "a source echo mismatch")
      val asOrigin =
        line(oneGroup(summary(7, src = source(sourceClient = clientBranch, originOrcid = b))))
      refusedAs(
        asOrigin,
        InvalidAnchor,
        Some("works.group[0].work-summary[0].source.assertion-origin-orcid")
      )
      assert(cause(asOrigin) == Set(OrcidCounters.RefusedIdMismatch), "an origin echo mismatch")
    }
  }

  test("SYNTHETIC: F1: the sentinel and other-iD branches keep their rule; uri and host unread") {
    val loose = s"""{"uri":"https://example.org/x","path":"$sentinel","host":"example.org"}"""
    val c = onlyClaim(assemble(line(oneGroup(summary(7, src = source(sourceOrcid = loose))))))
    assert(c.sourceKind == OrcidSourceKind.OtherOrcidId, "the sentinel stays OTHER_ORCID_ID")
    val other = s"""{"path":"$otherHolder"}"""
    val o = onlyClaim(
      assemble(
        line(oneGroup(summary(7, src = source(sourceClient = clientBranch, originOrcid = other))))
      )
    )
    assert(o.assertionOriginKind == OrcidAssertionOriginKind.OtherOrcidId, "another iD is OTHER")
  }

  test("SYNTHETIC: F2: the input builder refuses text that is not well formed") {
    val doiEscape = line(oneGroup(summary(7, Vector(selfDoi("10.5555/a")))))
    val raw = oneGroup(summary(7, Vector(selfDoi("10.5555/a"))))
    val withSurrogate = raw.replace("10.5555/a", "10.5555/a\\ud800")
    assert(withSurrogate.contains("10.5555/a\\ud800"), "fixture: an escaped lone surrogate")
    assert(OrcidWorksInput.line(holder, utf8(withSurrogate)).isLeft, "a lone surrogate value")
    val keyEscape = raw.replace("\"display-index\"", "\"display-index\\udc00\"")
    assert(keyEscape.contains("\\udc00"), "fixture: an escaped lone surrogate key")
    assert(OrcidWorksInput.line(holder, utf8(keyEscape)).isLeft, "a lone surrogate key")
    val badHolder = holder + 0xd800.toChar.toString
    assert(OrcidWorksInput.line(badHolder, utf8(raw)).isLeft, "a lone surrogate holder")
    val paired = raw.replace("SYNTHETIC title", "\\ud83d\\ude00")
    assert(OrcidWorksInput.line(holder, utf8(paired)).isRight, "a paired surrogate is kept")
    assert(accepted(assemble(doiEscape)), "control: the clean line is accepted")
  }
}
