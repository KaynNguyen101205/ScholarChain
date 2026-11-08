package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import scholarchain.domain.{
  IdHash,
  Orcid,
  OrcidRedaction,
  OrcidWorkClaim,
  RunId,
  RunIdAllocator,
  SourceType,
  WireJson,
  WireValue
}

// Shared helpers for the J02 ORCID specs (work order 4K-J02-HE-1). Every body and line built here
// is SYNTHETIC. Synthetic holder iDs lie in the 0000-0000-0000-0xxx block, which ORCID does not
// issue, and carry a correct check character, so the contract's checksum rule accepts them. The one
// real input is the registered `orcid-anchor-projection-v1` projection, read only after its SHA-256
// and its sidecar's SHA-256 are checked. Runs go under modules/hadoop/target only.
//
// Failure messages here and in the ORCID specs never repeat a holder iD: assertions on values that
// can hold one are boolean, with a fixed message.
object OrcidTestSupport {
  import DblpTestSupport.{runId as fixedRunId, utf8}

  /** The run label of the ORCID specs. A label, not the batch ID. */
  val snapshot: String = "orcid-works-anchor-2026-11-07"

  /** A SYNTHETIC, checksum-valid iD with the 15-digit body `n`, zero-padded. */
  def syntheticId(n: Int): String = {
    val body = f"$n%015d"
    body.substring(0, 4) + "-" + body.substring(4, 8) + "-" + body.substring(8, 12) + "-" +
      body.substring(12, 15) + Orcid.checkCharacter(body)
  }

  /** The SYNTHETIC holder of most specs, and a second SYNTHETIC holder. */
  val holder: String = syntheticId(10)
  val otherHolder: String = syntheticId(11)

  /** The projection's fixed other-iD sentinel. */
  val sentinel: String = OrcidRedaction.OtherIdSentinel

  // ---- SYNTHETIC JSON builders, in the raw ORCID v3.0 works-summary shape -----------------------

  private def str(s: String): String = WireJson.render(WireValue.WString(s))
  private def opt(s: Option[String]): String = s.fold("null")(str)

  /** One external ID. `value` and `relationship` None are written as null. */
  def extId(idType: String, value: Option[String], relationship: Option[String]): String =
    s"""{"external-id-type":${str(idType)},"external-id-value":${opt(value)},""" +
      s""""external-id-normalized":${value.fold("null")(v =>
          s"""{"value":${str(v)},"transient":true}"""
        )},""" +
      s""""external-id-normalized-error":null,"external-id-url":{"value":"https://example.org/synthetic"},""" +
      s""""external-id-relationship":${opt(relationship)}}"""

  def selfDoi(value: String): String = extId("doi", Some(value), Some("self"))
  def partOf(idType: String, value: String): String = extId(idType, Some(value), Some("part-of"))
  def selfId(idType: String, value: String): String = extId(idType, Some(value), Some("self"))

  /** A stated ORCID branch (`source-orcid` or `assertion-origin-orcid`). */
  def orcidBranch(id: String): String =
    s"""{"uri":"https://orcid.org/$id","path":"$id","host":"orcid.org"}"""

  /** A stated client branch. Its value is never read. */
  val clientBranch: String =
    """{"uri":"https://orcid.org/client/APP-SYNTHETIC00001","path":"APP-SYNTHETIC00001","host":"orcid.org"}"""

  /** A `source` object. Each branch is the given JSON text, or null. */
  def source(
      sourceOrcid: String = "null",
      sourceClient: String = "null",
      originOrcid: String = "null",
      originClient: String = "null",
      originName: String = "null"
  ): String =
    s"""{"source-orcid":$sourceOrcid,"source-client-id":$sourceClient,""" +
      s""""source-name":{"value":"SYNTHETIC source name"},""" +
      s""""assertion-origin-orcid":$originOrcid,"assertion-origin-client-id":$originClient,""" +
      s""""assertion-origin-name":$originName}"""

  /** The holder's own source, with no assertion origin stated. */
  def ownSource(id: String = holder): String = source(sourceOrcid = orcidBranch(id))

  /** One work summary in the raw shape. `ids` are external-id JSON texts. */
  def summary(
      putCode: Long,
      ids: Seq[String] = Nil,
      src: String = ownSource(),
      visibility: String = "\"public\"",
      year: String = "{\"value\":\"2018\"}",
      id: String = holder,
      extra: String = ""
  ): String = {
    val tail = if (extra.isEmpty) "" else "," + extra
    s"""{"put-code":$putCode,"created-date":{"value":1786665600000},""" +
      s""""last-modified-date":{"value":1786665600000},"source":$src,""" +
      s""""title":{"title":{"value":"SYNTHETIC title"},"subtitle":null,"translated-title":null},""" +
      s""""external-ids":{"external-id":[${ids.mkString(",")}]},""" +
      s""""url":{"value":"https://example.org/synthetic"},"type":"journal-article",""" +
      s""""publication-date":{"year":$year,"month":null,"day":null},""" +
      s""""journal-title":{"value":"SYNTHETIC journal"},"visibility":$visibility,""" +
      s""""path":"/$id/work/$putCode","display-index":"1"$tail}"""
  }

  /** One work group. `groupIds` are the group-level external-id JSON texts (never read by J02). */
  def group(summaries: Seq[String], groupIds: Seq[String] = Nil): String =
    s"""{"last-modified-date":{"value":1786665600000},""" +
      s""""external-ids":{"external-id":[${groupIds.mkString(",")}]},""" +
      s""""work-summary":[${summaries.mkString(",")}]}"""

  /** A works body for `id`, raw-shaped, with the given groups. */
  def body(groups: Seq[String], id: String = holder, extra: String = ""): String = {
    val tail = if (extra.isEmpty) "" else "," + extra
    s"""{"last-modified-date":{"value":1786665600000},"group":[${groups.mkString(",")}],""" +
      s""""path":"/$id/works"$tail}"""
  }

  /** A body with one group holding the given summaries. */
  def oneGroup(summaries: String*): String = body(Vector(group(summaries)))

  /** One `orcid-works-input-v1` line, through the production builder. */
  def line(worksBody: String, id: String = holder): String =
    OrcidWorksInput.line(id, utf8(worksBody)).fold(m => throw new AssertionError(m), identity)

  /** An input line written by hand: the envelope with the given members, in order. */
  def envelope(members: String): String = "{" + members + "}"

  // ---- assembly without Hadoop ----------------------------------------------------------------

  def assembler(limits: OpenAlexLimits = SourceTestSupport.records): OrcidWorksAssembler =
    new OrcidWorksAssembler(
      SourceAssemblyContext
        .create(SourceJobNames.Normalize, snapshot, fixedRunId, OffsetBasis.FileByte, limits)
        .fold(m => throw new AssertionError(m), identity)
    )

  /** The outcome of one line of text. */
  def assemble(text: String, limits: OpenAlexLimits = SourceTestSupport.records): OrcidOutcome =
    SourceTestSupport.framed(SourceTestSupport.jsonl(text)) match {
      case Vector(framedLine) => assembler(limits).assemble(framedLine)
      case other              => throw new AssertionError("expected one line, got " + other.size)
    }

  /** The claims of an accepted outcome, read back from its bundle. */
  def claims(outcome: OrcidOutcome): Vector[OrcidWorkClaim] =
    outcome match {
      case OrcidAccepted(_, bundle, _, _) =>
        OrcidClaimBundle.read(bundle).fold(m => throw new AssertionError(m), _.claims)
      case _: OrcidRejected => throw new AssertionError("the record was refused")
    }

  /** The one claim of an accepted outcome that holds exactly one. */
  def onlyClaim(outcome: OrcidOutcome): OrcidWorkClaim =
    claims(outcome) match {
      case Vector(c) => c
      case other     => throw new AssertionError("expected one claim, got " + other.size)
    }

  def accepted(outcome: OrcidOutcome): Boolean = outcome.isInstanceOf[OrcidAccepted]

  def rejection(outcome: OrcidOutcome): Option[SourceRejectRecord] =
    outcome match {
      case OrcidRejected(reject, _) => Some(reject)
      case _                        => None
    }

  // ---- runs through the real job --------------------------------------------------------------

  def params(
      root: Path,
      input: Path,
      run: RunId = new RunIdAllocator().allocate(),
      splitBytes: Long = 1L << 30,
      reducers: Int = 2,
      evidence: SourceEvidenceClass = SourceEvidenceClass.Synthetic,
      label: String = snapshot
  ): SourceRunParams =
    SourceTestSupport.params(
      root,
      input,
      run = run,
      splitBytes = splitBytes,
      reducers = reducers,
      evidence = evidence,
      label = label,
      source = SourceType.Orcid
    )

  /** Runs ORCID lines through SourcePipeline under a fresh root. */
  def runLines(
      label: String,
      lines: Seq[String],
      run: RunId = new RunIdAllocator().allocate(),
      splitBytes: Long = 1L << 30,
      reducers: Int = 2,
      evidence: SourceEvidenceClass = SourceEvidenceClass.Synthetic
  ): SourceRunResult = {
    val root = PipelineTestSupport.freshRoot(label)
    val input = PipelineTestSupport.writeInput(root, "orcid.jsonl", SourceTestSupport.jsonl(lines*))
    SourcePipeline.run(params(root, input, run, splitBytes, reducers, evidence))
  }

  def claimLines(result: SourceRunResult): Vector[String] =
    SourceTestSupport.lines(result, SourceOutputs.Claims.directory)

  def openOrcid(result: SourceRunResult, source: SourceType = SourceType.Orcid) =
    PublicationGate.openSource(
      PipelineTestSupport.localFileSystem,
      PipelineTestSupport.hadoopPath(result.runDir),
      result.runId,
      snapshot,
      source
    )

  // ---- the registered projection (the only real input) ------------------------------------------

  val projectionPath: String =
    "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json"
  val sidecarPath: String =
    "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.projection.sidecar.json"

  /** The registered pins (work order 4K-J02-HE-1; handoff `phase-4k/16` §3). */
  val projectionSha256: String =
    "sha256:5613beff2dc6c2b265f86b87ac9cf1795f73f7bdfd20e084de674ce77074219a"
  val sidecarSha256: String =
    "sha256:eea61650ef65df8d3c5d3e57a5dae8ea86578784735051ae9eaad561816fc1d6"

  /** A tracked file's bytes, after its SHA-256 is checked. A missing file or another hash fails.
    * The message names the path, never the content.
    */
  def pinned(relative: String, sha256: String): Array[Byte] = {
    val path = DblpTestSupport.repositoryRoot.resolve(relative)
    if (!Files.isRegularFile(path)) throw new AssertionError("a registered file is missing")
    val bytes = Files.readAllBytes(path)
    val sha = "sha256:" + IdHash.hex(IdHash.sha256(bytes))
    if (sha != sha256) throw new AssertionError("a registered file changed: " + relative)
    bytes
  }

  lazy val projectionBytes: Array[Byte] = pinned(projectionPath, projectionSha256)
  lazy val sidecarBytes: Array[Byte] = pinned(sidecarPath, sidecarSha256)

  /** The sidecar's one record entry, as a field map. */
  lazy val sidecarRecord: Map[String, WireValue] =
    WireJson.parse(new String(sidecarBytes, StandardCharsets.UTF_8)) match {
      case Right(WireValue.WObject(fields)) =>
        fields.toMap.get("records") match {
          case Some(WireValue.WArray(Vector(WireValue.WObject(record)))) => record.toMap
          case _ => throw new AssertionError("the sidecar does not hold exactly one record")
        }
      case _ => throw new AssertionError("the sidecar is not a JSON object")
    }

  /** The sidecar's holder: the request iD of record 01. Never printed. */
  lazy val sidecarHolder: String =
    sidecarRecord.get("holder") match {
      case Some(WireValue.WString(s)) => s
      case _                          => throw new AssertionError("the sidecar has no holder")
    }

  /** The sidecar's `keptWorkSummaryCount`, the work summaries the projection keeps. */
  lazy val sidecarKeptSummaries: Long =
    sidecarRecord.get("keptWorkSummaryCount") match {
      case Some(WireValue.WNumber(n)) => n.toLong
      case _ => throw new AssertionError("the sidecar has no keptWorkSummaryCount")
    }
}
