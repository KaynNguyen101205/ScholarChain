package scholarchain.adversarial.hadoop

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import OrcidIdentifierAdversarialSupport._

// OBSERVED: the three real identifier runs of policy 2.1 (IR-S1-CR-O, IR-S2-CR-O, IR-S2-OA-O) through
// the real entry points, J02 -> J03 -> J04, compared with the frozen Layer A through name-mapping
// tables (test-engineer, work order 4K-J34-TE-2). IR-S1-CR-O runs through LocalIdentifierRunner in a
// child JVM with the --orcid-* flags; the other two through IdentifierPipeline.run in process. The
// one real claim is tracked through its J02 line, its J03 index record and its J04 listing record.
//
// Every assertion that could print a holder iD, a DOI or a Crossref ID binds a Boolean first and
// carries a fixed message, or reports names only. Owner of any failure: hadoop-engineer, unless
// Layer A is shown wrong against the policy text (then test-engineer).
class OrcidIdentifierRealAdversarialSpec extends AnyFunSuite {

  private val Runs = Vector("IR-S1-CR-O", "IR-S2-CR-O", "IR-S2-OA-O")

  final case class Real(
      name: String,
      runDir: Path,
      runId: RunId,
      snapshot: String,
      dblp: DblpAdversarialSupport.Run,
      source: SourceAdversarialSupport.SRun
  )

  private lazy val up = OrcidRealUpstreams

  private def placeholders(r: Real): Vector[(String, String)] =
    Vector(
      r.runId.value -> "<ID_RUN>",
      r.dblp.runId.value -> "<DBLP_RUN>",
      r.source.runId.value -> "<SOURCE_RUN>",
      up.orcid.runId.value -> "<ORCID_RUN>"
    )

  private def mask(r: Real)(s: String): String =
    placeholders(r).foldLeft(s) { case (t, (a, b)) => t.replace(a, b) }

  private lazy val real: Map[String, Real] = Map(
    "IR-S1-CR-O" -> up.irS1CrO,
    "IR-S2-CR-O" -> up.irS2CrO,
    "IR-S2-OA-O" -> up.irS2OaO
  ).map { case (n, (dir, id, snap, d, s)) => n -> Real(n, dir, id, snap, d, s) }

  private def out(r: Real, job: String, o: NamedOutput): Vector[String] =
    outputLines(r.runDir, r.runId, r.snapshot, job, o)

  // ---- pins --------------------------------------------------------------------------------------

  test("OBSERVED: the gate pin lists Layer A and the policy, and every pinned file still matches") {
    val listed = freezePinLists
    val covers = Set(ExpectedRel, ExpectedPinRel, PolicyRel).subsetOf(listed) &&
      listed.exists(_.endsWith("expected_orcid_identifier.py"))
    assert(covers, "the gate pin must list the tool, Layer A, its pin and the policy")
    assertResult(Vector.empty)(freezePinMismatches)
    assertResult(PolicySha256)(sha256Hex(bytesAt(PolicyRel)))
    assertResult(PolicySha256)(layerA("policy")("sha256").str)
  }

  // ---- J02 ---------------------------------------------------------------------------------------

  test("OBSERVED: J02 publishes exactly 1 claim line, the frozen J02 claim, from the projection") {
    val claims = orcidLines(up.orcid, SourceOutputs.Claims)
    assertResult(1)(claims.size)
    val prefixOk = claims.head.startsWith(frozenClaim("wirePrefix").str)
    val patternOk =
      java.util.regex.Pattern.compile(frozenClaim("linePattern").str).matcher(claims.head).matches()
    assert(prefixOk && patternOk, "the J02 claim line is not the frozen J02 expectation")
    measure("J02 claims=1 wirePrefix=MATCH linePattern=MATCH")
  }

  // ---- per run -----------------------------------------------------------------------------------

  Runs.foreach { name =>
    test(
      s"OBSERVED: $name is SUCCEEDED, published, REAL_SAMPLE_DERIVED, with Layer A's upstreams"
    ) {
      val r = real(name)
      val p = gate(r.runDir, r.runId, r.snapshot).fold(x => fail(x.reason.wire), identity)
      val outcome =
        ujson.read(Files.readAllBytes(r.runDir.resolve(IdentifierPipeline.RunOutcomeFile)))
      assertResult("SUCCEEDED")(outcome("outcome").str)
      assertResult("REAL_SAMPLE_DERIVED")(outcome("evidenceClass").str)
      val got = p.completion.upstreams
        .map(u =>
          (
            u.role.wire,
            u.source.wire,
            u.snapshot,
            u.policyVersion,
            u.evidenceClass,
            mask(r)(u.runId)
          )
        )
        .sorted
      val want = layerARun(name)("upstreams").arr.toVector
        .map(u =>
          (
            u("role").str,
            u("source").str,
            u("snapshot").str,
            u("policyVersion").str,
            u("evidenceClass").str,
            u("runId").str
          )
        )
        .sorted
      assertResult(want)(got)
    }

    test(s"OBSERVED: $name J03 indexes the one claim exactly as Layer A states (mapping table)") {
      val r = real(name)
      val la = layerARun(name)("j03Orcid")
      val c = outcomeCounters(r.runDir, ids.Index)
      // Layer A semantic name -> hadoop-engineer counter name.
      val mapping = Vector(
        "INPUT_ORCID_CLAIMS" -> "INPUT_ORCID_CLAIMS",
        "ORCID_CLAIMS_INDEXED" -> "ORCID_CLAIMS_INDEXED",
        "ORCID_CLAIMS_REDACTED_DOI" -> "ORCID_CLAIMS_REDACTED_DOI",
        "ORCID_CLAIMS_DOI_NONE" -> "ORCID_CLAIMS_DOI_NONE",
        "ORCID_CLAIMS_DOI_MALFORMED" -> "ORCID_CLAIMS_DOI_MALFORMED",
        "ORCID_CLAIMS_DOI_CONFLICT" -> "ORCID_CLAIMS_DOI_CONFLICT",
        "ORCID_CLAIMS_WITH_NON_SELF_DOI" -> "ORCID_CLAIMS_WITH_NON_SELF_DOI"
      )
      val diffs = mapping.collect {
        case (frozen, impl) if la("counters")(frozen).num.toLong != c.getOrElse(impl, 0L) =>
          s"$impl expected ${la("counters")(frozen).num.toLong} got ${c.getOrElse(impl, 0L)}"
      } ++ Vector(
        "ORCID_CLAIMS_DOI_NONE_NON_SELF" -> la("byDoiStatus")("NONE_NR").num.toLong,
        "PUBLISHED_ORCID_INDEX" -> la("indexRecords").num.toLong
      ).collect {
        case (n, w) if c.getOrElse(n, 0L) != w => s"$n expected $w got ${c.getOrElse(n, 0L)}"
      }
      assertResult(Vector.empty)(diffs)

      val lines = out(r, ids.Index, IdentifierOutputs.OrcidDoiIndex)
      assertResult(la("indexRecords").num.toLong)(lines.size.toLong)
      val rec = indexRecords(lines).head
      val j02Line = orcidLines(up.orcid, SourceOutputs.Claims).head
      val j02Claim = OrcidWorkClaim.read(j02Line).fold(_ => fail("claim"), identity)
      val checks = Vector(
        "normalizedValue = claim doi" -> (rec.normalizedValue == frozenClaim("fields")("doi").str),
        "claim = the J02 claim" -> (rec.claim == j02Claim),
        "claimLineSha256 = sha256(J02 line)" -> (rec.claimLineSha256.stripPrefix("sha256:") ==
          sha256Text(j02Line)),
        "source = (ORCID, label, holder)" -> (rec.source.sourceType == SourceType.Orcid &&
          rec.source.snapshot == LabelOrcid && rec.source.recordId == holder),
        "provenance.sources = the claim's" -> (rec.provenance.sources == j02Claim.provenance.sources),
        "provenance.producer" -> (rec.provenance.producer == ids.Index),
        "provenance.runId = this run" -> (rec.provenance.runId == r.runId),
        "provenance.policy" -> (rec.provenance.policyVersion.contains(ListingPolicy)),
        "claim origin run = the ORCID J02 run" -> (rec.claim.provenance.runId == up.orcid.runId),
        "claim origin policy" -> (rec.claim.provenance.policyVersion.contains(OrcidPolicy))
      )
      measure(
        s"$name J03 " + checks
          .map { case (n, ok) =>
            n.replace(' ', '.') + "=" +
              (if (ok) "MATCH" else "MISMATCH")
          }
          .mkString(" ")
      )
      assertResult(Vector.empty)(checks.filterNot(_._2).map(_._1))
    }

    test(s"OBSERVED: $name J04 writes the one listing record exactly as Layer A states") {
      val r = real(name)
      val la = layerARun(name)("j04Orcid")
      val c = outcomeCounters(r.runDir, ids.Join)
      val mapping = Vector(
        "ORCID_DOI_KEYS",
        "ORCID_DOI_KEYS_WITH_DBLP",
        "ORCID_DOI_KEYS_WITH_CROSSREF",
        "ORCID_DOI_KEYS_WITH_OPENALEX",
        "ORCID_CLAIMS_WITH_DBLP_WORK",
        "ORCID_ONLY_DOI_KEYS",
        "ORCID_CLAIMS_ORCID_ONLY",
        "ORCID_DOI_KEYS_MULTI_HOLDER",
        "OVERSIZE_ORCID_LISTING"
      ).map(n => n -> n)
      val diffs = mapping.collect {
        case (frozen, impl) if la("counters")(frozen).num.toLong != c.getOrElse(impl, 0L) =>
          s"$impl expected ${la("counters")(frozen).num.toLong} got ${c.getOrElse(impl, 0L)}"
      } ++ Vector(
        "ORCID_INDEX_READ" -> 1L,
        "ORCID_LISTINGS_JOINED" -> 1L,
        "ORCID_REPEAT_LISTINGS" -> la("repeatListings").num.toLong
      ).collect {
        case (n, w) if c.getOrElse(n, 0L) != w => s"$n expected $w got ${c.getOrElse(n, 0L)}"
      }
      assertResult(Vector.empty)(diffs)

      val recs = listingRecords(out(r, ids.Join, IdentifierOutputs.OrcidDoiListings))
      assertResult(la("listingRecords").num.toLong)(recs.size.toLong)
      val l = recs.head
      val want = la("listing")
      val att = want("attachment")
      val present = l.sources.filter(_.subjects > 0).map(_.sourceType.wire).sorted
      val obsView = l.observations
        .map(o =>
          (
            o.observationId,
            o.sourceType.wire,
            o.snapshot,
            sha256Text(o.recordId),
            sha256Text(o.subjectId),
            mask(r)(o.originRunId.value),
            o.originPolicyVersion
          )
        )
        .sortBy(_._1)
      val obsWant = want("observations").arr.toVector
        .map(o =>
          (
            o("observationId").str,
            o("sourceType").str,
            o("snapshot").str,
            o("recordIdSha256").str,
            o("subjectIdSha256").str,
            o("originRunId").str,
            o("originPolicyVersion").str
          )
        )
        .sortBy(_._1)
      val m = l.listings.headOption
      val wc = want("claims")(0)
      val checks = Vector(
        "key" -> (l.normalizedValue == frozenClaim("fields")("doi").str),
        "listingCount" -> (l.listingCount == want("claimCount").num.toLong),
        "holderCount" -> (l.holderCount == want("distinctHolderCount").num.toLong),
        "observationCount" -> (l.observationCount == want("observationCount").num.toLong),
        "sourcesPresent" -> (present == want("sourcesPresent").arr.map(_.str).toVector),
        "observations" -> (obsView == obsWant),
        "attachment" -> (att("kind").str match {
          case "GROUP" =>
            l.exactGroupId.contains(att("groupId").str) && l.attachmentObservationId.isEmpty
          case "SINGLE_SUBJECT" =>
            l.attachmentObservationId.contains(att("observationId").str) && l.exactGroupId.isEmpty
          case _ => l.exactGroupId.isEmpty && l.attachmentObservationId.isEmpty
        }),
        "oversize" -> (l.oversize == want("oversize").bool),
        "member holder" -> m.exists(_.orcid == holder),
        "member putCodeOrdinal" -> m.exists(_.putCodeOrdinal == wc("putCodeOrdinal").num.toInt),
        "member snapshot" -> m.exists(_.snapshot == wc("snapshot").str),
        "member origin run" -> m.exists(x => mask(r)(x.originRunId.value) == wc("originRunId").str),
        "member policy" -> m.exists(_.originPolicyVersion == wc("originPolicyVersion").str),
        "member kinds" -> m.exists(x =>
          x.sourceKind == wc("sourceKind").str && x.assertionOriginKind == wc(
            "assertionOriginKind"
          ).str
        ),
        "member year" -> m.exists(_.year.contains(wc("year").num.toInt)),
        "member indexLineSha256" -> m.exists(x =>
          x.indexLineSha256.stripPrefix("sha256:") ==
            sha256Text(out(r, ids.Index, IdentifierOutputs.OrcidDoiIndex).head)
        ),
        "provenance" -> (l.provenance.producer == ids.Join && l.provenance.runId == r.runId &&
          l.provenance.policyVersion.contains(ListingPolicy))
      )
      measure(
        s"$name J04 " + checks
          .map { case (n, ok) =>
            n.replace(' ', '.') + "=" +
              (if (ok) "MATCH" else "MISMATCH")
          }
          .mkString(" ")
      )
      assertResult(Vector.empty)(checks.filterNot(_._2).map(_._1))
    }

    test(s"OBSERVED: $name C5 counters, line counts and ID sets equal Layer A (C5 invariance)") {
      val r = real(name)
      val la = layerARun(name)("c5")
      val diffs = Vector(ids.Index, ids.Join).flatMap { job =>
        val want = la("counters")(job).obj.map { case (k, v) => k -> v.num.toLong }.toMap
        val got = outcomeCounters(r.runDir, job).filterNot(kv => OrcidCounterNames(kv._1))
        want.toVector.sorted.collect {
          case (k, v) if got.getOrElse(k, 0L) != v =>
            s"$job $k expected $v got ${got.getOrElse(k, 0L)}"
        } ++ got.toVector.sorted.collect {
          case (k, v) if v != 0 && !want.contains(k) => s"$job $k=$v is not a Layer A C5 counter"
        }
      }
      assertResult(Vector.empty)(diffs)
      val obs = observations(out(r, ids.Index, IdentifierOutputs.Observations))
      val grp = groups(out(r, ids.Join, IdentifierOutputs.Groups))
      val cfl = out(r, ids.Join, IdentifierOutputs.Conflicts)
        .map(l => ExactIdentifierConflict.read(l).fold(_ => fail("conflict"), identity))
      def digest(v: Iterable[String]) = sha256Text(v.toVector.sorted.map(_ + "\n").mkString)
      val checks = Vector(
        "observations" -> (obs.size.toLong == la("observations").num.toLong),
        "groups" -> (grp.size.toLong == la("groups").num.toLong),
        "conflicts" -> (cfl.size.toLong == la("conflicts").num.toLong),
        "observationIds" -> (digest(obs.map(_.observationId.value)) == la(
          "observationIdsSha256"
        ).str),
        "groupIds" -> (digest(grp.map(_.groupId.value)) == la("groupIdsSha256").str),
        "conflictIds" -> (digest(cfl.map(_.conflictId.value)) == la("conflictIdsSha256").str),
        "no observation from an ORCID claim" -> obs.forall(_.source.sourceType != SourceType.Orcid),
        "holder is never a normalizedValue of an ORCID-sourced record" ->
          obs.filter(_.source.sourceType == SourceType.Orcid).forall(_.normalizedValue != holder)
      )
      val lineDiffs = la("lineCounts").obj.toVector.sortBy(_._1).collect {
        case (k, v) if {
              val Array(job, o) = k.split("/", 2)
              out(r, job, NamedOutput(o)).size.toLong != v.num.toLong
            } =>
          k
      }
      measure(
        s"$name C5 " + checks
          .map { case (n, ok) =>
            n.replace(' ', '.') + "=" +
              (if (ok) "MATCH" else "MISMATCH")
          }
          .mkString(" ") + s" lineCountDiffs=${lineDiffs.size}"
      )
      assertResult(Vector.empty)(checks.filterNot(_._2).map(_._1) ++ lineDiffs)
    }
  }

  test("OBSERVED: the registered projection and sidecar are unchanged by the runs") {
    real.size
    assertResult(ProjectionSha256)(sha256Hex(bytesAt(ProjectionRel)))
    assertResult(SidecarSha256)(sha256Hex(bytesAt(SidecarRel)))
  }
}

/** The real upstream runs and the three real identifier runs, built once per JVM (lazy). Labels are
  * policy 2.1's. IR-S1-CR-O runs through LocalIdentifierRunner in a child JVM.
  */
object OrcidRealUpstreams {
  import OrcidIdentifierAdversarialSupport._

  private def dblpRun(
      tag: String,
      rel: String,
      snapshot: String,
      evidence: EvidenceClass,
      declarations: Option[String]
  ): DblpAdversarialSupport.Run = {
    val root = freshWorkDir("orcid-real-" + tag)
    val params = DblpAdversarialSupport.paramsFor(
      root,
      repositoryRoot.resolve(rel),
      declarations = declarations.map(repositoryRoot.resolve),
      snapshot = snapshot,
      evidence = evidence
    )
    ids.requireSucceeded(DblpAdversarialSupport.runParams(root, params))
  }

  private def sourceRun(
      tag: String,
      input: Path,
      snapshot: String,
      source: SourceType
  ): SourceAdversarialSupport.SRun = {
    val root = freshWorkDir("orcid-real-" + tag)
    val params = SourceAdversarialSupport.paramsFor(
      root,
      input,
      snapshot = snapshot,
      source = source,
      evidence = SourceEvidenceClass.RealApiSample,
      // Pinned to openalex-slice-v1 (4C-TE-2): IR-S2-OA-O and the frozen Layer A
      // orcid-identifier.expected.json were derived from a v1 OpenAlex run, and are not re-frozen.
      // The pin is inert for the Crossref run.
      openAlexPolicy =
        if (source == SourceType.OpenAlex) Some(SourceAdversarialSupport.OpenAlexV1) else None
    )
    ids.requireSucceeded(SourceAdversarialSupport.runParams(root, params))
  }

  lazy val s1: DblpAdversarialSupport.Run =
    dblpRun("s1", S1Rel, LabelS1, EvidenceClass.RealRawExtract, Some(S1Declarations))
  lazy val s2: DblpAdversarialSupport.Run =
    dblpRun("s2", S2Rel, LabelS2, EvidenceClass.RealReserialized, None)
  lazy val crossref: SourceAdversarialSupport.SRun =
    sourceRun("crossref", CrossrefAdversarialSupport.sample, LabelCrossref, SourceType.Crossref)
  lazy val openAlex: SourceAdversarialSupport.SRun =
    sourceRun("openalex", repositoryRoot.resolve(OpenAlexRel), LabelOpenAlex, SourceType.OpenAlex)
  lazy val orcid: SourceAdversarialSupport.SRun = realOrcidRun("orcid-real-j02")

  type R = (Path, RunId, String, DblpAdversarialSupport.Run, SourceAdversarialSupport.SRun)

  /** IR-S1-CR-O through the child-JVM runner, with the --orcid-* flags. */
  lazy val irS1CrO: R = {
    val root = freshWorkDir("orcid-real-ir-s1-cr-o")
    val runId = ids.freshRunId()
    val snapshot = LabelS1 + "__" + LabelCrossref + "__" + LabelOrcid
    val args = Array(
      "--dblp-run-dir",
      s1.runDir.toString,
      "--dblp-run-id",
      s1.runId.value,
      "--dblp-snapshot",
      s1.snapshot,
      "--source-run-dir",
      crossref.runDir.toString,
      "--source-run-id",
      crossref.runId.value,
      "--source-snapshot",
      crossref.snapshot,
      "--source-type",
      "CROSSREF",
      "--orcid-run-dir",
      orcid.runDir.toString,
      "--orcid-run-id",
      orcid.runId.value,
      "--orcid-snapshot",
      orcid.snapshot,
      "--snapshot",
      snapshot,
      "--base-commit",
      ids.BaseCommit,
      "--tree-statement",
      ids.TreeStatement,
      "--run-root",
      root.resolve("runs").toString,
      "--log-dir",
      root.resolve("logs").toString,
      "--run-id",
      runId.value
    )
    val arguments =
      IdentifierRunnerArguments.parse(args).fold(m => throw new AssertionError(m), identity)
    val run = LocalIdentifierRunner.supervise(arguments)
    if (!run.exitCode.contains(0)) throw new AssertionError("IR-S1-CR-O child exit " + run.exitCode)
    (
      LocalRunSupervisor.runDirOf(root.resolve("runs"), snapshot, runId.value),
      runId,
      snapshot,
      s1,
      crossref
    )
  }

  private def inProcess(
      tag: String,
      d: DblpAdversarialSupport.Run,
      s: SourceAdversarialSupport.SRun,
      st: SourceType,
      runId: RunId = ids.freshRunId(),
      withOrcid: Boolean = true,
      label: Option[String] = None
  ): R = {
    val snapshot =
      label.getOrElse(d.snapshot + "__" + s.snapshot + (if (withOrcid) "__" + LabelOrcid else ""))
    val ups =
      Vector(ids.up(d), ids.up(s)) ++ (if (withOrcid) Vector(orcidRole(orcid)) else Vector())
    val r = requireOk(runWith("orcid-real-" + tag, ups, st, runId, snapshot))
    (r.runDir, r.runId, snapshot, d, s)
  }

  lazy val irS2CrO: R = inProcess("ir-s2-cr-o", s2, crossref, SourceType.Crossref)
  lazy val irS2OaO: R = inProcess("ir-s2-oa-o", s2, openAlex, SourceType.OpenAlex)

  /** The same three runs without the ORCID upstream, under the same RunIds (for byte identity). */
  lazy val irS1Cr: R = inProcess("ir-s1-cr", s1, crossref, SourceType.Crossref, irS1CrO._2, false)
  lazy val irS2Cr: R = inProcess("ir-s2-cr", s2, crossref, SourceType.Crossref, irS2CrO._2, false)
  lazy val irS2Oa: R = inProcess("ir-s2-oa", s2, openAlex, SourceType.OpenAlex, irS2OaO._2, false)

  /** IR-S2-CR-O and IR-S1-CR-O again, under the exact 4H identifier-run labels, so that the 4H
    * report can refuse them only for their ORCID upstream (record 21 R-7), not for their label.
    */
  lazy val irS2CrO4H: R = inProcess(
    "ir-s2-cr-o-4h",
    s2,
    crossref,
    SourceType.Crossref,
    label = Some(LabelS2 + "__" + LabelCrossref)
  )
  lazy val irS1CrO4H: R = inProcess(
    "ir-s1-cr-o-4h",
    s1,
    crossref,
    SourceType.Crossref,
    label = Some(LabelS1 + "__" + LabelCrossref)
  )
}
