package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}
import java.security.MessageDigest

import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._

// Helpers for the independent ORCID J03/J04 specs (test-engineer, work order 4K-J34-TE-2; human order
// phase-4k/20 item 2; rulings phase-4k/21; policy orcid-doi-listing-join-v1 at f782546d).
//
// Expectations come from the frozen Layer A (tests/adversarial/hadoop/tools/expected_orcid_identifier.py,
// frozen before any J03/J04 ORCID code existed and pinned in
// docs/agent-runs/phase-04/phase-4k/gates/layer-a-freeze.sha256) and from the policy text. Names of
// counters, fields and outputs come from hadoop-engineer's JOBS.md section "Phase 4K: ORCID claims"
// and are bound through the mapping tables below; Layer A froze semantics, not names.
//
// PRIVACY (record 21 R-8, R-8a; policy section 11). No raw iD, DOI or Crossref work ID appears in a
// test name, an assertion message or a measure line, and this tracked file holds no DOI-shaped or
// iD-shaped literal: SYNTHETIC DOIs are assembled at run time under the test prefix (policy S-3: not
// an anchor and not under an anchor's prefix; checked against the tracked samples), and SYNTHETIC
// iDs are built from 15 digits by their checksum. Real values are read in memory from pinned
// tracked files only. Run trees stay under modules/hadoop/target.
object OrcidIdentifierAdversarialSupport {

  val ids: IdentifierAdversarialSupport.type = IdentifierAdversarialSupport

  // ---- Layer A, pinned ----------------------------------------------------------------------------

  val FreezePinRel = "docs/agent-runs/phase-04/phase-4k/gates/layer-a-freeze.sha256"
  val ExpectedRel =
    "tests/adversarial/hadoop/src/test/resources/expected/orcid-identifier.expected.json"
  val ExpectedPinRel =
    "tests/adversarial/hadoop/src/test/resources/expected/orcid-identifier.expected.sha256"
  val ExpectedSha256 = "0df4af0d4412ceddef390fb491833a02d2aa761403de96d4bb69a4697c1c015c"
  val ExpectedPinSha256 = "11513ee354d87c2a666648300e446de0224809a74316c98b6e348c5dc9720ccf"
  val PolicyRel = "modules/entity-resolution/policy/orcid-doi-listing-join-v1.md"
  val PolicySha256 = "f782546df2b9c8c5ae9bd0cccfa2c9cd14791dfed40fd4d576e537f1c84b2045"

  val ClaimsRel = "tests/contracts/src/test/resources/contracts/orcid-work-claims.expected.json"
  val ClaimsSha256 = "17b02253b737b015fcb07137edb996d8b0410db22317f47338afc5c187b26847"
  val ProjectionRel =
    "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json"
  val ProjectionSha256 = "5613beff2dc6c2b265f86b87ac9cf1795f73f7bdfd20e084de674ce77074219a"
  val SidecarRel =
    "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.projection.sidecar.json"
  val SidecarSha256 = "eea61650ef65df8d3c5d3e57a5dae8ea86578784735051ae9eaad561816fc1d6"

  def sha256Hex(bytes: Array[Byte]): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).map(b => f"${b & 0xff}%02x").mkString
  def sha256Text(s: String): String = sha256Hex(s.getBytes(StandardCharsets.UTF_8))
  def bytesAt(rel: String): Array[Byte] = Files.readAllBytes(repositoryRoot.resolve(rel))

  /** Every line `<sha>  <path>` of the gate pin holds for the current bytes. */
  def freezePinMismatches: Vector[String] = {
    val text = new String(bytesAt(FreezePinRel), StandardCharsets.US_ASCII)
    text.split("\n").toVector.filter(_.nonEmpty).flatMap { l =>
      val at = l.indexOf("  ")
      val (h, p) = (l.substring(0, at), l.substring(at + 2))
      if (sha256Hex(bytesAt(p)) == h) None else Some(p)
    }
  }

  def freezePinLists: Set[String] = {
    val text = new String(bytesAt(FreezePinRel), StandardCharsets.US_ASCII)
    text.split("\n").toVector.filter(_.nonEmpty).map(l => l.substring(l.indexOf("  ") + 2)).toSet
  }

  /** The frozen Layer A, read only after the gate pin and its own SHA-256 hold. */
  lazy val layerA: ujson.Value = {
    val ok = freezePinMismatches.isEmpty && sha256Hex(bytesAt(ExpectedRel)) == ExpectedSha256 &&
      sha256Hex(bytesAt(ExpectedPinRel)) == ExpectedPinSha256
    if (!ok) throw new AssertionError("Layer A or its pins changed; it is not read")
    ujson.read(bytesAt(ExpectedRel))
  }

  def layerARun(name: String): ujson.Value = layerA("runs")(name)

  // ---- the real claim, in memory only --------------------------------------------------------------

  lazy val frozenClaim: ujson.Value = {
    val ok = sha256Hex(bytesAt(ClaimsRel)) == ClaimsSha256
    if (!ok) throw new AssertionError("the frozen J02 expectation changed")
    ujson.read(bytesAt(ClaimsRel))("claims")(0)
  }

  lazy val holder: String = {
    val ok = sha256Hex(bytesAt(SidecarRel)) == SidecarSha256
    if (!ok) throw new AssertionError("the sidecar changed")
    val recs = ujson.read(bytesAt(SidecarRel))("records").arr.filter(_("recordOrdinal").num == 1.0)
    if (recs.size != 1) throw new AssertionError("the sidecar does not list record 01 once")
    recs.head("holder").str
  }

  lazy val projectionBytes: Array[Byte] = {
    val bytes = bytesAt(ProjectionRel)
    if (sha256Hex(bytes) != ProjectionSha256) throw new AssertionError("the projection changed")
    bytes
  }

  // ---- labels (policy 2.1) ----------------------------------------------------------------------

  val LabelS1 = "2026-10-03-raw-s1"
  val LabelS2 = "2026-10-03"
  val LabelCrossref = "crossref-doi-cohort-2026-11-04"
  val LabelOpenAlex = "api-pilot-2026-11-02"
  val LabelOrcid = "orcid-works-anchor-2026-11-07"
  val OrcidPolicy = "orcid-works-slice-v1"
  val ListingPolicy = "orcid-doi-listing-join-v1"

  val S1Rel = "datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml"
  val S1Declarations = "datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd"
  val S2Rel = "datasets/samples/dblp-real/dblp-real-sample.xml"
  val OpenAlexRel = "datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl"

  // ---- SYNTHETIC values (policy S-3) --------------------------------------------------------------

  /** The test DOI prefix, assembled so no DOI-shaped literal is in this file. */
  val SynPrefix: String = "10." + "5555" + "/adv.orcid."
  def synDoi(tag: String): String = SynPrefix + tag

  /** SYNTHETIC iDs: checksum-valid, built from 15 digits; never a cohort or tracked-sample iD
    * (checked against the tracked samples by the specs) and never the sentinel.
    */
  def synOrcid(n: Int): String = ids.orcid(f"00000003999$n%04d")

  /** The tracked texts the SYNTHETIC values must not occur in. */
  lazy val trackedSampleTexts: Vector[String] =
    Vector(
      S1Rel,
      S2Rel,
      CrossrefAdversarialSupport.SamplePath,
      OpenAlexRel,
      ProjectionRel,
      SidecarRel
    )
      .map(r => new String(bytesAt(r), StandardCharsets.UTF_8).toLowerCase)

  // ---- SYNTHETIC ORCID works bodies -------------------------------------------------------------

  /** One SYNTHETIC work summary. `self` are self-DOI values (None: an entry with no value);
    * `nonSelf` are DOI-typed values in the `part-of` relationship.
    */
  final case class Summary(
      putCode: Int,
      self: Seq[Option[String]] = Nil,
      nonSelf: Seq[String] = Nil,
      year: Option[Int] = Some(2021)
  )

  private def js(s: String): String = ujson.write(ujson.Str(s))

  def summaryJson(holderId: String, s: Summary): String = {
    val ext = s.self.map { v =>
      "{\"external-id-type\":\"doi\",\"external-id-value\":" + v.map(js).getOrElse("null") +
        ",\"external-id-relationship\":\"self\"}"
    } ++ s.nonSelf.map { v =>
      "{\"external-id-type\":\"doi\",\"external-id-value\":" + js(v) +
        ",\"external-id-relationship\":\"part-of\"}"
    }
    val year = s.year
      .map(y => ",\"publication-date\":{\"year\":{\"value\":\"" + y + "\"}}")
      .getOrElse("")
    "{\"put-code\":" + s.putCode + ",\"path\":" + js("/" + holderId + "/work/" + s.putCode) +
      ",\"visibility\":\"public\",\"external-ids\":{\"external-id\":[" + ext.mkString(",") + "]}" +
      year + "}"
  }

  /** A projection-shaped works body: one group per inner Seq. */
  def worksBody(holderId: String, groups: Seq[Seq[Summary]]): Array[Byte] = {
    val g = groups.map(ss =>
      "{\"work-summary\":[" + ss.map(summaryJson(holderId, _)).mkString(",") + "]}"
    )
    ("{\"path\":" + js("/" + holderId + "/works") + ",\"group\":[" + g.mkString(",") + "]}")
      .getBytes(StandardCharsets.UTF_8)
  }

  def inputLine(holderId: String, body: Array[Byte]): String =
    OrcidWorksInput.line(holderId, body).fold(m => throw new AssertionError(m), identity)

  // ---- ORCID J02 runs -----------------------------------------------------------------------------

  def orcidRun(
      label: String,
      lines: Seq[String],
      snapshot: String = LabelOrcid,
      evidence: SourceEvidenceClass = SourceEvidenceClass.Synthetic
  ): SourceAdversarialSupport.SRun = {
    val (root, input) =
      SourceAdversarialSupport.stage(label, ids.utf8(lines.map(_ + "\n").mkString))
    val params = SourceAdversarialSupport.paramsFor(
      root,
      input,
      snapshot = snapshot,
      source = SourceType.Orcid,
      evidence = evidence
    )
    ids.requireSucceeded(SourceAdversarialSupport.runParams(root, params))
  }

  /** The registered projection through the normal J02 entry point (R-3: the line built by
    * OrcidWorksInput.line from the projection bytes, with the sidecar's holder).
    */
  def realOrcidRun(label: String): SourceAdversarialSupport.SRun =
    orcidRun(
      label,
      Vector(inputLine(holder, projectionBytes)),
      evidence = SourceEvidenceClass.RealApiSample
    )

  def orcidLines(r: SourceAdversarialSupport.SRun, output: NamedOutput): Vector[String] =
    PublicationGate.openSource(
      DblpAdversarialSupport.localFs,
      DblpAdversarialSupport.hadoopPath(r.runDir),
      r.runId,
      r.snapshot,
      SourceType.Orcid
    ) match {
      case Left(_)    => throw new AssertionError("the ORCID run was not published")
      case Right(out) => out.paths(output).flatMap(p => ids.linesOf(Paths.get(p.toUri)))
    }

  // ---- upstream bindings and identifier runs ----------------------------------------------------

  def orcidRole(r: SourceAdversarialSupport.SRun): UpstreamRun =
    UpstreamRun(UpstreamRole.OrcidClaims, r.runDir, r.runId, r.snapshot)
  def orcidRoleAt(dir: Path, runId: RunId, snapshot: String): UpstreamRun =
    UpstreamRun(UpstreamRole.OrcidClaims, dir, runId, snapshot)

  def runWith(
      label: String,
      upstreams: Vector[UpstreamRun],
      sourceType: SourceType = SourceType.OpenAlex,
      runId: RunId = ids.freshRunId(),
      snapshot: String = ids.Label,
      seams: IdentifierSeams = IdentifierSeams.production,
      reducers: Int = 2
  ): ids.IRun = {
    val root = freshWorkDir(label)
    val params = ids
      .identifierParams(root, upstreams, runId = runId, reducers = reducers, snapshot = snapshot)
      .copy(sourceType = sourceType)
    ids.IRun(root, params, IdentifierPipeline.run(params, seams))
  }

  def requireOk(r: ids.IRun): ids.IRun = {
    if (r.outcome != RunOutcome.Succeeded) throw new AssertionError("identifier run: " + r.describe)
    r
  }

  // ---- reading, through openIdentifier ------------------------------------------------------------

  def gate(runDir: Path, runId: RunId, snapshot: String) =
    PublicationGate.openIdentifier(
      DblpAdversarialSupport.localFs,
      DblpAdversarialSupport.hadoopPath(runDir),
      runId,
      snapshot
    )

  def outputLines(
      runDir: Path,
      runId: RunId,
      snapshot: String,
      job: String,
      output: NamedOutput
  ): Vector[String] =
    gate(runDir, runId, snapshot) match {
      case Left(r)  => throw new AssertionError("not published: " + r.reason.wire)
      case Right(p) =>
        val out = if (job == ids.Index) p.index else p.join
        out.paths(output).flatMap(x => ids.linesOf(Paths.get(x.toUri)))
    }

  def lines(r: ids.IRun, job: String, output: NamedOutput): Vector[String] =
    outputLines(r.runDir, r.runId, r.params.snapshot, job, output)

  def indexRecords(lines: Vector[String]): Vector[OrcidDoiIndexRecord] =
    lines.map(l =>
      OrcidDoiIndexRecord.read(l).fold(_ => throw new AssertionError("index"), identity)
    )

  def listingRecords(lines: Vector[String]): Vector[OrcidDoiListingRecord] =
    lines.map(l =>
      OrcidDoiListingRecord.read(l).fold(_ => throw new AssertionError("listing"), identity)
    )

  def observations(lines: Vector[String]): Vector[ExactIdentifierObservation] =
    lines.map(l =>
      ExactIdentifierObservation.read(l).fold(_ => throw new AssertionError("obs"), identity)
    )

  def groups(lines: Vector[String]): Vector[ExactIdentifierGroup] =
    lines.map(l =>
      ExactIdentifierGroup.read(l).fold(_ => throw new AssertionError("group"), identity)
    )

  /** Counters of one job's ScholarChain groups from `run-outcome.json` (the file the coverage
    * evidence names), summed by name.
    */
  def outcomeCounters(runDir: Path, job: String): Map[String, Long] = {
    val outcome = ujson.read(Files.readAllBytes(runDir.resolve(IdentifierPipeline.RunOutcomeFile)))
    outcome("jobs").arr
      .find(_("job").str == job)
      .map(
        _("counters").obj.toVector
          .filter(_._1.startsWith("ScholarChain"))
          .flatMap { case (_, names) =>
            names.obj.toVector.map { case (n, v) => n -> v.num.toLong }
          }
          .groupMapReduce(_._1)(_._2)(_ + _)
      )
      .getOrElse(Map.empty)
  }

  /** The C5 part files of both jobs, relative path to text, with `runId` masked. */
  def c5Parts(runDir: Path, runId: RunId): Map[String, String] = {
    val outs =
      IdentifierOutputs.Index.map(ids.Index -> _) ++ IdentifierOutputs.Join.map(ids.Join -> _)
    outs.flatMap { case (job, o) =>
      val dir = runDir.resolve(job).resolve(PublicationLayout.OutputDirName).resolve(o.directory)
      ids
        .partFiles(dir)
        .map(f =>
          (job + "/" + o.directory + "/" + f.getFileName) ->
            new String(Files.readAllBytes(f), StandardCharsets.UTF_8).replace(runId.value, "<RUN>")
        )
    }.toMap
  }

  /** Names of every ORCID counter (hadoop-engineer), for separating C5 counters from them. */
  val OrcidCounterNames: Set[String] = Set(
    "INPUT_ORCID_CLAIMS",
    "ORCID_CLAIMS_INDEXED",
    "ORCID_CLAIMS_REDACTED_DOI",
    "ORCID_CLAIMS_DOI_NONE",
    "ORCID_CLAIMS_DOI_NONE_NON_SELF",
    "ORCID_CLAIMS_DOI_MALFORMED",
    "ORCID_CLAIMS_DOI_CONFLICT",
    "ORCID_CLAIMS_WITH_NON_SELF_DOI",
    "PUBLISHED_ORCID_INDEX",
    "ORCID_INDEX_READ",
    "ORCID_LISTINGS_JOINED",
    "ORCID_DOI_KEYS",
    "ORCID_DOI_KEYS_WITH_DBLP",
    "ORCID_DOI_KEYS_WITH_CROSSREF",
    "ORCID_DOI_KEYS_WITH_OPENALEX",
    "ORCID_ONLY_DOI_KEYS",
    "ORCID_DOI_KEYS_MULTI_HOLDER",
    "ORCID_REPEAT_LISTINGS",
    "ORCID_CLAIMS_WITH_DBLP_WORK",
    "ORCID_CLAIMS_ORCID_ONLY",
    "OVERSIZE_ORCID_LISTING"
  )

  def measure(text: String): Unit = ids.measure("4K-J34-TE-2 " + text)
}
