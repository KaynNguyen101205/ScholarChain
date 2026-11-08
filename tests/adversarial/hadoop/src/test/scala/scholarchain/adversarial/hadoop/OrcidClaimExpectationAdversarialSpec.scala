package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.security.MessageDigest
import java.util.regex.Pattern

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.{OrcidWorkClaim, SourceType, Text}
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import SourceAdversarialSupport._

// J02 ORCID output against the INDEPENDENT, FROZEN expectation (test-engineer, work orders
// 4K-J02-TE-1 and 4K-J02-TE-2; human order phase-4k/17, Order A item 2).
//
// The expectation was derived from the orcid-work-claim-v1 contract and the registered projection
// only, by tests/contracts/tools/expected_orcid_claims.py, and frozen BEFORE any J02 ORCID code
// existed. This spec never rewrites it, and on a disagreement neither side is changed: the failure
// names the disagreeing fields and a SHA-256 of the claim line, never a value.
//
// Steps, as reported in 4K-J02-TE-1:
//   (g) precondition: the pin file has its frozen SHA-256, and every file it lists still matches;
//   run J02 through SourcePipeline.run on one orcid-works-input-v1 line built by
//   OrcidWorksInput.line from the sidecar's holder and the registered projection bytes;
//   (a) exact cardinality; (b) OrcidWorkClaim.read; (c) wirePrefix byte equality; (d) linePattern
//   over the whole line; (e) the 13 non-provenance fields by value; (f) provenance by structure.
//
// RUN-SPECIFIC PROVENANCE. producer, sources[0].snapshot, runId, policyVersion, modelVersion,
// promptVersion and textHash are chosen by the run or the implementation, so the frozen file holds
// grammar rules for them, not values. (f) checks those rules; it then also checks that runId and
// snapshot are the ones THIS run was given, and that producer and policyVersion are the values
// modules/hadoop/JOBS.md states for ORCID. Those last checks rest on this run and on JOBS.md, not on
// the frozen expectation, and they are labelled so.
//
// PRIVACY. The claim line holds the holder iD. Every assertion that could print it binds a Boolean
// first and carries a fixed message. ADVERSARIAL-MEASURE lines hold field names, counts, MATCH or
// MISMATCH, and SHA-256 digests only. Owner of any J02 failure: hadoop-engineer.
class OrcidClaimExpectationAdversarialSpec extends AnyFunSuite {

  private val ExpectedRel =
    "tests/contracts/src/test/resources/contracts/orcid-work-claims.expected.json"
  private val PinRel =
    "tests/contracts/src/test/resources/contracts/orcid-work-claims.expected.sha256"
  private val ProjectionRel =
    "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json"
  private val SidecarRel =
    "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.projection.sidecar.json"
  private val ToolRel = "tests/contracts/tools/expected_orcid_claims.py"

  // Frozen in 4K-J02-TE-1, before J02 ORCID existed.
  private val PinSha256 = "0676fb29aa70c23173b7bb5b804488d927be355c3a6e404a7aa1085a9517daf5"
  private val ExpectedSha256 = "17b02253b737b015fcb07137edb996d8b0410db22317f47338afc5c187b26847"
  private val ProjectionSha256 = "5613beff2dc6c2b265f86b87ac9cf1795f73f7bdfd20e084de674ce77074219a"
  private val SidecarSha256 = "eea61650ef65df8d3c5d3e57a5dae8ea86578784735051ae9eaad561816fc1d6"

  /** The run label. A label, not the batch ID. */
  private val RunSnapshot = "orcid-works-anchor-2026-11-07"

  private def sha256(bytes: Array[Byte]): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).map(b => f"${b & 0xff}%02x").mkString

  private def bytesAt(rel: String): Array[Byte] = Files.readAllBytes(repositoryRoot.resolve(rel))

  // ---- (g) the pin file, checked before anything is read from the expectation ------------------

  private lazy val pinLines: Vector[(String, String)] = {
    val text = new String(bytesAt(PinRel), StandardCharsets.US_ASCII)
    text.split("\n", -1).toVector.dropRight(1).map { l =>
      val at = l.indexOf("  ")
      (l.substring(0, at), l.substring(at + 2))
    }
  }

  test("(g) the pin file has its frozen SHA-256 and every file it lists still matches") {
    val pinOk = sha256(bytesAt(PinRel)) == PinSha256
    assert(pinOk, "the pin file is not the one frozen in 4K-J02-TE-1")
    val shapeOk = pinLines.size == 6 && pinLines.forall { case (h, p) =>
      h.matches("[0-9a-f]{64}") && !p.startsWith("/") && !p.contains("..")
    }
    assert(shapeOk, "the pin file must hold 6 lines of <sha256>  <relative path>")
    val listed = pinLines.map(_._2).toSet
    val covers = Set(ToolRel, ProjectionRel, SidecarRel, ExpectedRel).subsetOf(listed)
    assert(covers, "the pin file must list the tool, both inputs and the expectation")
    val mismatched = pinLines.filterNot { case (h, p) => sha256(bytesAt(p)) == h }.map(_._2)
    assertResult(Vector.empty)(mismatched)
    val byPath = pinLines.map(_.swap).toMap
    val fixed = byPath.get(ExpectedRel).contains(ExpectedSha256) &&
      byPath.get(ProjectionRel).contains(ProjectionSha256) &&
      byPath.get(SidecarRel).contains(SidecarSha256)
    assert(fixed, "the pinned expectation and inputs are not the registered ones")
  }

  private def pinVerified: Boolean =
    sha256(bytesAt(PinRel)) == PinSha256 &&
      pinLines.forall { case (h, p) => sha256(bytesAt(p)) == h }

  // ---- the frozen expectation ------------------------------------------------------------------

  private lazy val expected: ujson.Value = {
    val ok = pinVerified
    assert(ok, "(g) precondition failed: the expectation is not read")
    ujson.read(new String(bytesAt(ExpectedRel), StandardCharsets.UTF_8))
  }

  private lazy val expectedClaim: ujson.Value = expected("claims")(0)
  private lazy val claimKeyOrder: Vector[String] = expected("claimKeyOrder").arr.map(_.str).toVector
  private lazy val provenanceExpectation: ujson.Value = expected("provenanceExpectation")

  // ---- the J02 run -----------------------------------------------------------------------------

  private lazy val holder: String = {
    val sidecar = ujson.read(new String(bytesAt(SidecarRel), StandardCharsets.UTF_8))
    val recs = sidecar("records").arr.filter(_("recordOrdinal").num == 1.0)
    val one = recs.size == 1
    assert(one, "the sidecar must list record 01 exactly once")
    recs.head("holder").str
  }

  private lazy val projectionBytes: Array[Byte] = {
    val ok = pinVerified
    assert(ok, "(g) precondition failed: the projection is not read")
    val bytes = bytesAt(ProjectionRel)
    val pinned = sha256(bytes) == ProjectionSha256
    assert(pinned, "the projection is not the registered one")
    bytes
  }

  private lazy val orcidRun: SRun = {
    val built = OrcidWorksInput.line(holder, projectionBytes)
    val ok = built.isRight
    assert(ok, "OrcidWorksInput.line must build one line from the projection")
    val (root, input) = stage("j02-orcid-expectation", utf8(built.toOption.get + "\n"))
    runParams(
      root,
      paramsFor(
        root,
        input,
        snapshot = RunSnapshot,
        source = SourceType.Orcid,
        evidence = SourceEvidenceClass.RealApiSample
      )
    )
  }

  private def orcidOutput(output: NamedOutput): Vector[String] =
    PublicationGate.openSource(
      localFs,
      hadoopPath(orcidRun.runDir),
      orcidRun.runId,
      orcidRun.snapshot,
      SourceType.Orcid
    ) match {
      case Left(_)    => throw new AssertionError("the ORCID run was not published")
      case Right(out) => out.paths(output).flatMap(p => linesOf(localOf(p)))
    }

  private lazy val claimLines: Vector[String] = orcidOutput(SourceOutputs.Claims)

  private lazy val claimLine: String = {
    val one = claimLines.size == 1
    assert(one, "exactly one claim line is required before any field is compared")
    claimLines.head
  }

  private lazy val actual: ujson.Value = ujson.read(claimLine)

  // ---- (a) cardinality -------------------------------------------------------------------------

  test("(a) J02 reads exactly 1 record and writes exactly 1 claim line, as frozen") {
    val card = expected("cardinality")
    val frozen = card("recordsRead").num == 1.0 && card("claims").num == 1.0 &&
      card("recordsRefused").num == 0.0
    assert(frozen, "the frozen cardinality is records 1, claims 1, refused 0")
    assertResult(RunOutcome.Succeeded)(orcidRun.outcome)
    val counts = Vector(
      "INPUT" -> (orcidRun.counter(OrcidCounters.Input), 1L),
      "ACCEPTED" -> (orcidRun.counter(OrcidCounters.Accepted), 1L),
      "REJECTED" -> (orcidRun.counter(OrcidCounters.Rejected), 0L),
      "CLAIMS" -> (orcidRun.counter(OrcidCounters.Claims), 1L),
      "PUBLISHED_CLAIMS" -> (orcidRun.counter(OrcidCounters.PublishedClaims), 1L),
      "PUBLISHED_RECORDS" -> (orcidRun.counter(OrcidCounters.PublishedRecords), 1L),
      "EMPTY_WORKS_LIST" -> (orcidRun.counter(OrcidCounters.EmptyWorksList), 0L),
      "claims lines" -> (claimLines.size.toLong, 1L),
      "conflicts lines" -> (orcidOutput(SourceOutputs.Conflicts).size.toLong, 0L),
      "rejects lines" -> (orcidOutput(SourceOutputs.Rejects).size.toLong, 0L)
    )
    measure(
      "4K-J02-TE-2 cardinality " + counts.map { case (n, (got, _)) => n + "=" + got }.mkString(" ")
    )
    // Counts hold no iD, so they are safe to print.
    assertResult(Vector.empty)(counts.filterNot { case (_, (got, want)) => got == want }.map(_._1))
  }

  // ---- (b) to (e) ------------------------------------------------------------------------------

  test("(b) the claim line decodes as orcid-work-claim-v1 through OrcidWorkClaim.read") {
    val decoded = OrcidWorkClaim.read(claimLine)
    val ok = decoded.isRight
    assert(ok, "the claim line does not decode through the contract")
  }

  test("(c) the line starts with the frozen wirePrefix, byte for byte") {
    val prefix = expectedClaim("wirePrefix").str.getBytes(StandardCharsets.UTF_8)
    val line = claimLine.getBytes(StandardCharsets.UTF_8)
    val equal =
      line.length >= prefix.length && java.util.Arrays.equals(line.take(prefix.length), prefix)
    measure("4K-J02-TE-2 wirePrefix " + (if (equal) "MATCH" else "MISMATCH"))
    assert(equal, "the claim line's non-provenance bytes differ from the frozen wirePrefix")
  }

  test("(d) the frozen linePattern matches the whole line") {
    val matches = Pattern.compile(expectedClaim("linePattern").str).matcher(claimLine).matches()
    measure("4K-J02-TE-2 linePattern " + (if (matches) "MATCH" else "MISMATCH"))
    assert(matches, "the claim line does not match the frozen linePattern")
  }

  test("(e) the key order and all 13 non-provenance fields equal the frozen values") {
    val keys = actual.obj.keys.toVector
    val orderOk = keys == claimKeyOrder && claimKeyOrder.size == 14 &&
      claimKeyOrder.last == "provenance"
    assert(orderOk, "the claim's keys are not the frozen 14 keys in contract order")
    val fields = expectedClaim("fields").obj
    val names = claimKeyOrder.dropRight(1)
    val sizeOk = names.size == 13 && fields.keys.toVector == names
    assert(sizeOk, "the frozen expectation must hold exactly the 13 non-provenance fields")
    val mismatched = fieldMismatches(actual)
    val table = names.map(n => n + "=" + (if (mismatched.contains(n)) "MISMATCH" else "MATCH"))
    measure("4K-J02-TE-2 fields " + table.mkString(" "))
    if (mismatched.nonEmpty)
      measure("4K-J02-TE-2 MISMATCH evidence lineSha256=" + sha256(utf8(claimLine)))
    // Field names only: never a value.
    assertResult(Vector.empty)(mismatched)
  }

  /** The names of the 13 non-provenance fields whose value differs from the frozen value. */
  private def fieldMismatches(line: ujson.Value): Vector[String] = {
    val fields = expectedClaim("fields").obj
    claimKeyOrder.dropRight(1).filterNot(n => line.obj.get(n) == fields.get(n))
  }

  test("the comparators are not vacuous: each mutated copy of the J02 line is a MISMATCH") {
    // In-memory copies only. Each changes one field, and (c), (d) and (e) must all reject it.
    val mutations: Vector[(String, ujson.Value => Unit)] = Vector(
      "putCodeOrdinal" -> (v => v("putCodeOrdinal") = ujson.Num(2)),
      "doiStatus" -> (v => v("doiStatus") = ujson.Str("MALFORMED")),
      "doi" -> (v => v("doi") = ujson.Null),
      "selfDoiDistinctCount" -> (v => v("selfDoiDistinctCount") = ujson.Num(2)),
      "selfDoiMalformedCount" -> (v => v("selfDoiMalformedCount") = ujson.Num(1)),
      "nonSelfDoiCount" -> (v => v("nonSelfDoiCount") = ujson.Num(1)),
      "externalIdTypes" -> (v => v("externalIdTypes") = ujson.Arr(ujson.Str("issn"))),
      "sourceKind" -> (v => v("sourceKind") = ujson.Str("CLIENT")),
      "assertionOriginKind" -> (v => v("assertionOriginKind") = ujson.Str("HOLDER_OWN_ID")),
      "visibility" -> (v => v("visibility") = ujson.Str("limited")),
      "year" -> (v => v("year") = ujson.Num(2019))
    )
    val prefix = expectedClaim("wirePrefix").str
    val pattern = Pattern.compile(expectedClaim("linePattern").str)
    val undetected = mutations.filterNot { case (name, mutate) =>
      val copy = ujson.read(claimLine)
      mutate(copy)
      val text = ujson.write(copy)
      fieldMismatches(copy) == Vector(name) && !text.startsWith(prefix) &&
      !pattern.matcher(text).matches()
    }
    // Field names only.
    assertResult(Vector.empty)(undetected.map(_._1))
    // The unmutated line, re-rendered the same way, is still accepted by all three.
    val same = ujson.write(ujson.read(claimLine))
    val stable = same == claimLine && fieldMismatches(ujson.read(same)).isEmpty
    assert(stable, "re-rendering the unmutated line changed it")
  }

  // ---- (f) provenance --------------------------------------------------------------------------

  private val LabelPattern = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")
  private def optLabel(v: ujson.Value): Boolean =
    v.isNull || (v.strOpt.exists(s => LabelPattern.matcher(s).matches()))

  test("(f) provenance holds the frozen fixed values and the frozen run-specific grammar") {
    val prov = actual("provenance")
    val keyOrder = provenanceExpectation("keyOrder").arr.map(_.str).toVector
    val refOrder = provenanceExpectation("sourceRefKeyOrder").arr.map(_.str).toVector
    val fixed = provenanceExpectation("fixed")
    val sources = prov("sources").arr
    val src = sources.headOption
    val checks = Vector(
      "keyOrder" -> (prov.obj.keys.toVector == keyOrder),
      "schemaVersion" -> (prov("schemaVersion") == fixed("schemaVersion")),
      "sourcesCount" -> (sources.size.toDouble == fixed("sourcesCount").num),
      "sourceRefKeyOrder" -> src.exists(_.obj.keys.toVector == refOrder),
      "sources[0].sourceType" ->
        src.exists(_("sourceType") == fixed("sources[0].sourceType")),
      // The frozen rule: recordId equals the claim's orcid (the holder iD).
      "sources[0].recordId" ->
        src.exists(s => s("recordId") == actual("orcid") && s("recordId").str == holder),
      "sourcesPointer" -> prov("sourcesPointer").isNull,
      // Run-specific: grammar only, as frozen.
      "producer" -> prov("producer").strOpt.exists(Text.isToken),
      "sources[0].snapshot" ->
        src.exists(_("snapshot").strOpt.exists(Text.isToken)),
      "runId" -> prov("runId").strOpt.exists(_.matches("run-[0-9a-f]{32}")),
      "policyVersion" -> optLabel(prov("policyVersion")),
      "modelVersion" -> optLabel(prov("modelVersion")),
      "promptVersion" -> optLabel(prov("promptVersion")),
      "atLeastOneVersion" ->
        !(prov("policyVersion").isNull && prov("modelVersion").isNull &&
          prov("promptVersion").isNull),
      "textHash" -> (prov("textHash").isNull ||
        prov("textHash").strOpt.exists(_.matches("sha256:[0-9a-f]{64}")))
    )
    measure(
      "4K-J02-TE-2 provenance " +
        checks.map { case (n, ok) => n + "=" + (if (ok) "MATCH" else "MISMATCH") }.mkString(" ")
    )
    assertResult(Vector.empty)(checks.filterNot(_._2).map(_._1))
  }

  test("(f) NOT FROZEN: runId and snapshot are this run's, producer and policy are JOBS.md's") {
    val prov = actual("provenance")
    // These values come from this run's parameters and from modules/hadoop/JOBS.md "ORCID (Phase
    // 4K)", not from the frozen expectation, which deliberately holds no value for them.
    val checks = Vector(
      "runId is this run's" -> (prov("runId").str == orcidRun.runId.value),
      "snapshot is this run's" -> (prov("sources")(0)("snapshot").str == RunSnapshot),
      "producer is SourceNormalizeJob" -> (prov("producer").str == "SourceNormalizeJob"),
      "policyVersion is orcid-works-slice-v1" ->
        (prov("policyVersion").strOpt == Some("orcid-works-slice-v1"))
    )
    assertResult(Vector.empty)(checks.filterNot(_._2).map(_._1))
  }

  test("the registered inputs are unchanged by the run") {
    orcidRun.outcome
    val same = sha256(bytesAt(ProjectionRel)) == ProjectionSha256 &&
      sha256(bytesAt(SidecarRel)) == SidecarSha256
    assert(same, "the run changed a registered input")
  }
}
