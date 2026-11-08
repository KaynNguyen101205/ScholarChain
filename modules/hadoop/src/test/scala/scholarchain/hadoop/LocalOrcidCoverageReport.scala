package scholarchain.hadoop

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths, StandardOpenOption}
import java.util.concurrent.TimeUnit

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.{FileSystem, Path => HadoopPath}

import scholarchain.domain.{
  Enc,
  ExactIdentifierConflict,
  ExactIdentifierGroup,
  ExactIdentifierObservation,
  IdHash,
  IdentifierNamespace,
  OrcidAssertionOriginKind,
  OrcidDoiStatus,
  OrcidWorkClaim,
  RunId,
  SourceSubjectKind,
  SourceType,
  UnsignedUtf8,
  WireJson,
  WireValue,
  WorkRecord
}

// Phase 4K (work order 4K-J34-HE-1; human order phase-4k/20 item 2): the coverage producer of
// policy `orcid-doi-listing-join-v1` (modules/entity-resolution/policy/orcid-doi-listing-join-v1.md,
// pinned by SHA-256 below). Test classpath only. It reads the three real identifier runs of policy
// §2.1 through their gates, the ORCID J02 run through its gate, the registered projection and
// sidecar by their pins, the tracked manifest entry, and the anchor set, the cohort order and the
// pair set from the tracked tools, which run in a child process whose output stays in memory.
//
// OUTPUT RULE (policy §11, record 21 R-8 and R-8a). `coverage.json` holds counts, classes, run IDs,
// hashes, `eig1` group IDs, DBLP or OpenAlex work IDs and ordinals only: never a holder iD, a DOI, a
// J04 key value or `normalizedValue`, a Crossref work or subject ID, or a Crossref or ORCID
// `recordId`. Every figure is "k of n", with no percentage. A refusal names its rule only.

/** The tracked tools' answers, in memory only: the cohort order, the anchor set, the pair set and
  * the manifest entry of the batch. Never printed or written.
  */
final case class OrcidCoverageTools(
    members: Vector[String],
    anchors: Vector[String],
    pairs: Vector[(String, String)],
    cohortSha256: String,
    acceptedWorks: Long,
    anchorWorks: Long,
    eligible: Long,
    okRecorded: Vector[Long],
    stoppedRecord: Option[Long],
    stoppedOutcome: Option[String],
    skipped: Option[(Long, Long, String)],
    accounting: Map[String, Long]
)

object OrcidCoverageTools {
  val BatchId = "orcid-works-anchor-2026-11-06-b1"

  // The child's program: the tracked selector, the pair rule and the manifest loader, imported
  // read-only. `-I -B`: isolated, no bytecode written. Its stdout is read into memory only.
  private val Program: String =
    """import json, sys
      |from pathlib import Path
      |root = Path(sys.argv[1])
      |sys.path.insert(0, str(root / 'datasets' / 'scripts'))
      |import count_orcid_anchor_pairs as cp
      |import select_orcid_anchor_cohort as sc
      |import validate_manifest as vm
      |sel = sc.recompute_and_verify(root)
      |texts, _ = cp.base.load_inputs(root)
      |pairs = cp.pair_set(cp.all_assertions(texts), list(sel.members), sel.anchors)
      |doc = vm.load_yaml_strict((root / 'datasets' / 'dataset-manifest.yaml').read_text('utf-8'))
      |batch = [b for b in doc['api_capture_batches'] if b.get('id') == sys.argv[2]]
      |ex = batch[0]['execution']
      |out = {'members': list(sel.members), 'anchors': sorted(sel.anchors),
      |       'pairs': sorted([list(p) for p in pairs]), 'cohortSha256': sel.cohort_sha256,
      |       'acceptedWorks': sel.funnel['accepted_works'], 'anchorWorks': sel.funnel['anchor_works'],
      |       'eligible': sel.funnel['eligible'], 'records': ex['records'],
      |       'accounting': ex['accounting'], 'batches': len(batch)}
      |sys.stdout.write(json.dumps(out, sort_keys=True))
      |""".stripMargin

  private def obj(v: WireValue): Map[String, WireValue] =
    v match {
      case WireValue.WObject(fields) => fields.toMap
      case _                         => Map.empty
    }

  private def strings(v: Option[WireValue]): Option[Vector[String]] =
    v.collect { case WireValue.WArray(items) =>
      items.collect { case WireValue.WString(s) => s }
    }

  private def long(v: Option[WireValue]): Option[Long] =
    v.collect { case WireValue.WNumber(n) if n.forall(_.isDigit) => n.toLong }

  /** Runs the tools offline and returns their answers, or Left with no content of the output. */
  def run(root: Path): Either[String, OrcidCoverageTools] = {
    val process = new ProcessBuilder("python3", "-I", "-B", "-c", Program, root.toString, BatchId)
      .directory(root.toFile)
      .redirectError(ProcessBuilder.Redirect.DISCARD)
      .start()
    process.getOutputStream.close()
    val out = new ByteArrayOutputStream
    val in = process.getInputStream
    val buffer = new Array[Byte](64 * 1024)
    var n = in.read(buffer)
    while (n >= 0 && out.size <= 16 * 1024 * 1024) {
      out.write(buffer, 0, n)
      n = in.read(buffer)
    }
    val finished = process.waitFor(300, TimeUnit.SECONDS)
    if (!finished) { process.destroyForcibly(); Left("the tracked tools did not finish") }
    else if (process.exitValue != 0) Left("the tracked tools refused or failed")
    else
      (for {
        tree <- WireJson.parse(new String(out.toByteArray, StandardCharsets.UTF_8)).toOption
        f = obj(tree)
        members <- strings(f.get("members"))
        anchors <- strings(f.get("anchors"))
        pairs <- f.get("pairs").collect { case WireValue.WArray(items) =>
          items.collect {
            case WireValue.WArray(Vector(WireValue.WString(a), WireValue.WString(b))) =>
              (a, b)
          }
        }
        cohort <- f.get("cohortSha256").collect { case WireValue.WString(s) => s }
        accepted <- long(f.get("acceptedWorks"))
        anchorWorks <- long(f.get("anchorWorks"))
        eligible <- long(f.get("eligible"))
        if long(f.get("batches")).contains(1L)
        records = f.get("records").map(obj).getOrElse(Map.empty)
        ok <- records.get("ok_recorded").collect { case WireValue.WArray(items) =>
          items.collect { case WireValue.WNumber(v) => v.toLong }
        }
        accounting = f.get("accounting").map(obj).getOrElse(Map.empty).collect {
          case (k, WireValue.WNumber(v)) => k -> v.toLong
        }
      } yield {
        val stopped = records.get("stopped").map(obj)
        val skipped = records.get("skipped").map(obj)
        OrcidCoverageTools(
          members,
          anchors,
          pairs,
          cohort,
          accepted,
          anchorWorks,
          eligible,
          ok,
          stopped.flatMap(s => long(s.get("record"))),
          stopped.flatMap(_.get("outcome").collect { case WireValue.WString(s) => s }),
          skipped.flatMap(s =>
            for {
              first <- long(s.get("first"))
              last <- long(s.get("last"))
              reason <- s.get("reason").collect { case WireValue.WString(r) => r }
            } yield (first, last, reason)
          ),
          accounting
        )
      }).toRight("the tracked tools gave an unreadable answer")
  }
}

object LocalOrcidCoverageReport {
  val PolicyPath = "modules/entity-resolution/policy/orcid-doi-listing-join-v1.md"
  val PolicyLabel = "orcid-doi-listing-join-v1"

  /** The approved policy text (code-reviewer APPROVE, coordinator note to 4K-J34-HE-1). */
  val PolicySha256 = "sha256:f782546df2b9c8c5ae9bd0cccfa2c9cd14791dfed40fd4d576e537f1c84b2045"

  val ManifestPath = "datasets/dataset-manifest.yaml"
  val ReportFile = "coverage.json"
  val SchemaVersion = "orcid-coverage-report-v1"
  val ByConstruction = "by construction; not coverage of DBLP by ORCID"

  /** The snapshot labels of policy §2.1. */
  val S1Dblp = "2026-10-03-raw-s1"
  val S2Dblp = "2026-10-03"
  val CrossrefLabel = "crossref-doi-cohort-2026-11-04"
  val OpenAlexLabel = "api-pilot-2026-11-02"
  val OrcidLabel = "orcid-works-anchor-2026-11-07"

  val S1Cr = "IR-S1-CR-O"
  val S2Cr = "IR-S2-CR-O"
  val S2Oa = "IR-S2-OA-O"

  /** F-26, cited as recorded in record `phase-4k/19` §4: PRIVATE-DERIVED, never recomputed. */
  val F26Retained = 1L
  val F26Summaries = 4L

  final case class RunRef(runDir: Path, runId: RunId, snapshot: String)

  final case class Request(s1Cr: RunRef, s2Cr: RunRef, s2Oa: RunRef, outDir: Path, root: Path)

  final case class Result(status: String, refusals: Vector[String], text: String)

  private final class Refused(val rule: String) extends RuntimeException(rule)

  private def refuse(rule: String): Nothing = throw new Refused(rule)

  private def require(rule: String, holds: Boolean): Unit = if (!holds) refuse(rule)

  private def sha(bytes: Array[Byte]): String = "sha256:" + IdHash.hex(IdHash.sha256(bytes))

  private def obj(v: WireValue): Map[String, WireValue] =
    v match {
      case WireValue.WObject(fields) => fields.toMap
      case _                         => Map.empty
    }

  private def num(v: Option[WireValue]): Option[Long] =
    v.collect { case WireValue.WNumber(n) if n.forall(_.isDigit) => n.toLong }

  /** The counters of one job of a run-outcome text: `(group, name) -> value`. */
  private def counters(outcome: String, job: String): Map[(String, String), Long] =
    WireJson.parse(outcome).toOption.map(obj).flatMap(_.get("jobs")) match {
      case Some(WireValue.WArray(jobs)) =>
        jobs
          .map(obj)
          .find(_.get("job").contains(WireValue.WString(job)))
          .flatMap(_.get("counters"))
          .map(obj)
          .getOrElse(Map.empty)
          .toVector
          .flatMap { case (group, names) =>
            obj(names).toVector.collect { case (n, WireValue.WNumber(v)) => (group, n) -> v.toLong }
          }
          .toMap
      case _ => Map.empty
    }

  private def counter(c: Map[(String, String), Long], name: CounterName): Long =
    c.getOrElse((name.group, name.name), 0L)

  // ---- one identifier run, read through its gates ---------------------------------------------

  private final case class Doi(value: String, source: SourceType, subject: String, id: String)

  private final case class RunData(
      name: String,
      ref: RunRef,
      evidence: String,
      completionSha256: String,
      outcomeSha256: String,
      dblpSnapshot: String,
      source: SourceType,
      orcid: UpstreamRecord,
      j03: Map[(String, String), Long],
      j04: Map[(String, String), Long],
      dois: Vector[Doi],
      index: Vector[OrcidDoiIndexRecord],
      listings: Vector[OrcidDoiListingRecord],
      groups: Vector[ExactIdentifierGroup],
      conflicts: Vector[ExactIdentifierConflict],
      dblpWorks: Vector[WorkRecord],
      sourceYears: Map[String, Option[Int]],
      files: Map[String, Vector[String]]
  ) {

    /** The exact evidence of one consumed output: each part file with its SHA-256 and the hash of
      * the job completion that lists it (4K-FINAL-CR-1 F-1).
      */
    def evidence(output: String): Vector[String] = files.getOrElse(output, Vector.empty)

    def bound(s: SourceType): Boolean = s == SourceType.Dblp || s == source

    def subjects(d: String, s: SourceType): Vector[String] =
      dois.filter(o => o.value == d && o.source == s).map(_.subject).distinct

    def yearOf(s: SourceType, subject: String): Option[Int] =
      if (s == SourceType.Dblp)
        dblpWorks.find(_.workId.value == subject).getOrElse(refuse("R-7")).year
      else sourceYears.getOrElse(subject, refuse("R-7"))
  }

  private def lines(fs: FileSystem, output: PublishedOutput, named: NamedOutput): Vector[String] =
    EnrichmentInputs.verifiedLines(fs, output, named).getOrElse(refuse("R-8"))

  private def decoded[A](values: Vector[String])(read: String => Either[?, A]): Vector[A] =
    values.map(l => read(l).getOrElse(refuse("R-8")))

  private def reopen(fs: FileSystem, u: UpstreamRecord): PublishedOutput = {
    val e = PublicationGate
      .openIdentifierUpstream(
        fs,
        u.role,
        u.source,
        new HadoopPath(Paths.get(u.runDir).toUri),
        RunId.parse(u.runId).toOption.get,
        u.snapshot
      )
      .getOrElse(refuse("R-8"))
    require(
      "R-8",
      e.runCompletionSha256 == u.runCompletionSha256 &&
        e.output.completionSha256 == u.jobCompletionSha256 &&
        e.runOutcomeSha256 == u.runOutcomeSha256 && e.evidenceClass == u.evidenceClass
    )
    e.output
  }

  private def loadRun(
      fs: FileSystem,
      name: String,
      ref: RunRef,
      dblpLabel: String,
      source: SourceType,
      sourceLabel: String
  ): RunData = {
    val dir = new HadoopPath(ref.runDir.toAbsolutePath.normalize.toUri)
    val published =
      PublicationGate.openIdentifier(fs, dir, ref.runId, ref.snapshot).getOrElse(refuse("R-8"))
    val outcome = PublicationIo.readText(fs, new HadoopPath(dir, IdentifierPipeline.RunOutcomeFile))
    val evidence =
      RunOutcomeReader.identifier(outcome, ref.runId, ref.snapshot).getOrElse(refuse("R-8"))
    val ups = published.completion.upstreams
    def one(role: UpstreamRole) = ups.find(_.role == role).getOrElse(refuse("R-8"))
    val dblpUp = one(UpstreamRole.DblpExtract)
    val sourceUp = one(UpstreamRole.SourceNormalize)
    val orcidUp = one(UpstreamRole.OrcidClaims)
    require(
      "R-8",
      ups.size == 3 && dblpUp.snapshot == dblpLabel && sourceUp.source == source &&
        sourceUp.snapshot == sourceLabel && orcidUp.snapshot == OrcidLabel
    )
    val dblpOut = reopen(fs, dblpUp)
    val sourceOut = reopen(fs, sourceUp)
    reopen(fs, orcidUp)
    val observations =
      decoded(lines(fs, published.index, IdentifierOutputs.Observations))(
        ExactIdentifierObservation.read
      )
    def fileEvidence(label: String, out: PublishedOutput, named: NamedOutput): Vector[String] =
      out.completion.files
        .filter(_.path.startsWith(named.directory + "/"))
        .sortBy(_.path)
        .map(f =>
          s"file $name $label/${f.path} ${f.sha256} (job completion ${out.completionSha256})"
        )
    val files = Map(
      "observations" -> fileEvidence(
        IdentifierJobNames.Index,
        published.index,
        IdentifierOutputs.Observations
      ),
      "index" -> fileEvidence(
        IdentifierJobNames.Index,
        published.index,
        IdentifierOutputs.OrcidDoiIndex
      ),
      "listings" -> fileEvidence(
        IdentifierJobNames.Join,
        published.join,
        IdentifierOutputs.OrcidDoiListings
      ),
      "groups" -> fileEvidence(IdentifierJobNames.Join, published.join, IdentifierOutputs.Groups),
      "conflicts" -> fileEvidence(
        IdentifierJobNames.Join,
        published.join,
        IdentifierOutputs.Conflicts
      ),
      "dblpWorks" -> fileEvidence(
        "DBLP_EXTRACT/" + JobNames.Extract,
        dblpOut,
        ExtractOutputs.Works
      ),
      "sourceWorks" -> fileEvidence(
        "SOURCE_NORMALIZE/" + SourceJobNames.Normalize,
        sourceOut,
        SourceOutputs.Works
      )
    )
    RunData(
      name,
      ref,
      evidence,
      published.completionSha256,
      IdHash.textHash(outcome),
      dblpUp.snapshot,
      source,
      orcidUp,
      counters(outcome, IdentifierJobNames.Index),
      counters(outcome, IdentifierJobNames.Join),
      observations
        .filter(o =>
          o.namespace == IdentifierNamespace.Doi && o.subjectKind == SourceSubjectKind.Work
        )
        .map(o => Doi(o.normalizedValue, o.source.sourceType, o.subjectId, o.observationId.value)),
      decoded(lines(fs, published.index, IdentifierOutputs.OrcidDoiIndex))(
        OrcidDoiIndexRecord.read
      ),
      decoded(lines(fs, published.join, IdentifierOutputs.OrcidDoiListings))(
        OrcidDoiListingRecord.read
      ),
      decoded(lines(fs, published.join, IdentifierOutputs.Groups))(ExactIdentifierGroup.read),
      decoded(lines(fs, published.join, IdentifierOutputs.Conflicts))(ExactIdentifierConflict.read),
      decoded(lines(fs, dblpOut, ExtractOutputs.Works))(WorkRecord.read),
      decoded(lines(fs, sourceOut, SourceOutputs.Works))(WorkRecord.read)
        .map(w => w.workId.value -> w.year)
        .toMap,
      files
    )
  }

  // ---- the report -------------------------------------------------------------------------------

  private def row(
      id: String,
      metric: String,
      unit: String,
      numerator: WireValue,
      denominator: WireValue,
      evidence: Vector[String]
  ): WireValue =
    Enc.obj(
      "id" -> Enc.str(id),
      "metric" -> Enc.str(metric),
      "unit" -> Enc.str(unit),
      "numerator" -> numerator,
      "denominator" -> denominator,
      "evidence" -> Enc.strings(evidence),
      "label" -> Enc.str(ByConstruction)
    )

  private def counts(m: Map[String, Long]): WireValue = Enc.sortedMap(m)(Enc.long)

  private val none: WireValue = WireValue.WNull

  /** Decides the report. A refusal is a Result with the rule only and no figure. */
  def decide(fs: FileSystem, request: Request): Result =
    try measured(fs, request)
    catch {
      case r: Refused =>
        Result(
          "REFUSED",
          Vector(r.rule),
          WireJson.render(
            Enc.obj(
              "schemaVersion" -> Enc.str(SchemaVersion),
              "policy" -> Enc.obj(
                "label" -> Enc.str(PolicyLabel),
                "sha256" -> Enc.str(PolicySha256)
              ),
              "status" -> Enc.str("REFUSED"),
              "refusals" -> Enc.strings(Vector(r.rule))
            )
          ) + "\n"
        )
    }

  private def measured(fs: FileSystem, request: Request): Result = {
    val root = request.root
    // R-1: the policy.
    val policyBytes = Files.readAllBytes(root.resolve(PolicyPath))
    require("R-1", sha(policyBytes) == PolicySha256)
    require(
      "R-1",
      new String(policyBytes, StandardCharsets.UTF_8).startsWith("# Policy `" + PolicyLabel + "`")
    )

    // R-3: the projection and sidecar pins.
    def pinned(relative: String, expected: String): Array[Byte] = {
      val bytes = Files.readAllBytes(root.resolve(relative))
      require("R-3", sha(bytes) == expected)
      bytes
    }
    val projection = pinned(OrcidTestSupport.projectionPath, OrcidTestSupport.projectionSha256)
    val sidecarBytes = pinned(OrcidTestSupport.sidecarPath, OrcidTestSupport.sidecarSha256)
    val manifestBytes = Files.readAllBytes(root.resolve(ManifestPath))
    val sidecar = WireJson
      .parse(new String(sidecarBytes, StandardCharsets.UTF_8))
      .toOption
      .map(obj)
      .getOrElse(refuse("R-3"))
    final case class SidecarRecord(
        ordinal: Long,
        holder: String,
        kept: Long,
        summaries: Long,
        nonAnchor: Long,
        capExcluded: Boolean
    )
    val sidecarRecords = sidecar.get("records") match {
      case Some(WireValue.WArray(items)) =>
        items.map(obj).map { r =>
          (for {
            ordinal <- num(r.get("recordOrdinal"))
            holder <- r.get("holder").collect { case WireValue.WString(h) => h }
            kept <- num(r.get("keptGroupCount"))
            summaries <- num(r.get("keptWorkSummaryCount"))
            nonAnchor <- num(r.get("nonAnchorGroupCount"))
            cap <- r.get("trackedCapExcluded").collect { case WireValue.WBool(b) => b }
          } yield SidecarRecord(ordinal, holder, kept, summaries, nonAnchor, cap))
            .getOrElse(refuse("R-3"))
        }
      case _ => refuse("R-3")
    }

    // R-2: the tracked tools, in memory.
    val tools = OrcidCoverageTools.run(root).getOrElse(refuse("R-2"))
    val anchors = tools.anchors.toSet
    val anchorDigest = "sha256:" + IdHash.hex(
      IdHash.sha256(tools.anchors.map(_ + "\n").mkString.getBytes(StandardCharsets.UTF_8))
    )
    require(
      "R-2",
      tools.anchors.size == 29 && anchors.size == 29 &&
        num(sidecar.get("anchorDoiCount")).contains(29L) &&
        sidecar
          .get("anchorDoiListSha256")
          .contains(WireValue.WString(anchorDigest.stripPrefix("sha256:"))) &&
        sidecar.get("cohortSha256").contains(WireValue.WString(tools.cohortSha256)) &&
        tools.members.size == 12 && tools.pairs.size == 12 && tools.pairs.distinct.size == 12 &&
        tools.pairs.map(_._2).distinct.size == 7 && tools.pairs.forall(p => anchors(p._2)) &&
        tools.anchorWorks == 29L
    )
    val ordinalOf: Map[String, Long] =
      tools.members.zipWithIndex.map { case (m, i) => m -> (i + 1).toLong }.toMap
    require(
      "R-3",
      sidecarRecords.forall(r => tools.members.lift((r.ordinal - 1).toInt).contains(r.holder))
    )

    // R-4: the manifest accounting.
    val a = tools.accounting
    def acc(k: String) = a.getOrElse(k, refuse("R-4"))
    require(
      "R-4",
      acc("n") == acc("ok_recorded") + acc("tracked_cap_excluded") + acc("stopped") + acc(
        "skipped"
      ) &&
        acc("attempted") == acc("ok_recorded") + acc("tracked_cap_excluded") + acc("stopped") &&
        sidecarRecords.map(_.ordinal).sorted == tools.okRecorded.sorted &&
        sidecarRecords.count(!_.capExcluded).toLong == acc("ok_recorded") &&
        sidecarRecords.count(_.capExcluded).toLong == acc("tracked_cap_excluded")
    )

    // The three runs and the one ORCID run (R-8).
    val s1 = loadRun(fs, S1Cr, request.s1Cr, S1Dblp, SourceType.Crossref, CrossrefLabel)
    val s2 = loadRun(fs, S2Cr, request.s2Cr, S2Dblp, SourceType.Crossref, CrossrefLabel)
    val oa = loadRun(fs, S2Oa, request.s2Oa, S2Dblp, SourceType.OpenAlex, OpenAlexLabel)
    val runs = Vector(s1, s2, oa)
    require("R-8", runs.forall(_.evidence == IdentifierEvidenceClass.RealSampleDerived.wire))
    val orcidUp = s1.orcid
    require(
      "R-8",
      runs.forall(r =>
        r.orcid.runId == orcidUp.runId && r.orcid.jobCompletionSha256 == orcidUp.jobCompletionSha256 &&
          r.orcid.runOutcomeSha256 == orcidUp.runOutcomeSha256
      ) && orcidUp.evidenceClass == SourceEvidenceClass.RealApiSample.wire
    )
    val j02Out = reopen(fs, orcidUp)
    val j02OutcomeText = PublicationIo.readText(
      fs,
      new HadoopPath(new HadoopPath(Paths.get(orcidUp.runDir).toUri), DblpPipeline.RunOutcomeFile)
    )
    require("R-8", IdHash.textHash(j02OutcomeText) == orcidUp.runOutcomeSha256)
    val j02 = counters(j02OutcomeText, SourceJobNames.Normalize)
    def j02c(name: CounterName) = counter(j02, name)
    // R-3: the J02 input is the line built from the projection with the sidecar's holder.
    val expectedInput = OrcidWorksInput
      .line(sidecarRecords.headOption.map(_.holder).getOrElse(refuse("R-3")), projection)
      .getOrElse(refuse("R-3"))
    require(
      "R-3",
      sidecarRecords.size == 1 && j02Out.completion.inputs.size == 1 &&
        j02Out.completion.inputs.head.sha256 ==
        sha((expectedInput + "\n").getBytes(StandardCharsets.UTF_8))
    )
    val claims = decoded(lines(fs, j02Out, SourceOutputs.Claims))(OrcidWorkClaim.read)
    val stats = lines(fs, j02Out, SourceOutputs.Stats).map(l =>
      WireJson.parse(l).toOption.map(obj).getOrElse(refuse("R-8"))
    )

    // Anchor works in S1 or S2, and the counting runs of §2.1.
    def anchorWorks(r: RunData) = r.dblpWorks.filter(_.doi.exists(anchors))
    val inS1 = anchorWorks(s1).flatMap(_.doi).toSet
    val inS2 = anchorWorks(s2).flatMap(_.doi).toSet
    require("R-2", inS1.intersect(inS2).isEmpty && (inS1 ++ inS2) == anchors)
    def k(d: String): RunData = if (inS1(d)) s1 else s2
    def c(d: String, s: SourceType): RunData =
      if (inS1(d)) s1 else if (s == SourceType.OpenAlex) oa else s2

    // R-5 and R-6.
    require("R-5", runs.forall(_.index.forall(i => anchors(i.normalizedValue))))
    val keyListings: Vector[(String, OrcidDoiListingRecord)] =
      tools.anchors.flatMap(d => k(d).listings.find(_.normalizedValue == d).map(d -> _))
    require("R-6", keyListings.forall { case (d, _) => k(d).subjects(d, SourceType.Dblp).nonEmpty })
    // The attachment (policy §5.1 N3) must name the J04 group, or the least observation ID.
    require(
      "R-7",
      keyListings.forall { case (d, l) =>
        val run = k(d)
        val ids = UnsignedUtf8.sorted(run.dois.filter(_.value == d).map(_.id))
        val subjects = run.dois.filter(_.value == d).map(o => (o.source, o.subject)).distinct
        (subjects.size >= 2) == l.exactGroupId.isDefined &&
        l.exactGroupId.forall(g =>
          run.groups.exists(x => x.groupId.value == g && x.normalizedValue == d)
        ) &&
        (subjects.size == 1) == l.attachmentObservationId.isDefined &&
        l.attachmentObservationId.forall(ids.headOption.contains)
      }
    )

    // Listings: each indexed claim once, in k(d).
    val listed: Vector[OrcidDoiIndexRecord] =
      tools.anchors.flatMap(d => k(d).index.filter(_.normalizedValue == d))

    // F-13 and F-14, per run.
    import OrcidCoverageClassifiers as K
    def statusOf(r: RunData): K.StatusCounts = {
      def v(n: CounterName) = counter(r.j03, n)
      K.StatusCounts(
        v(IdentifierCounters.OrcidClaimsIndexed),
        v(IdentifierCounters.OrcidClaimsDoiNone),
        v(IdentifierCounters.OrcidClaimsDoiNoneNonSelf),
        v(IdentifierCounters.OrcidClaimsDoiMalformed),
        v(IdentifierCounters.OrcidClaimsDoiConflict),
        v(IdentifierCounters.OrcidClaimsRedactedDoi),
        v(IdentifierCounters.InputOrcidClaims)
      )
    }
    def statusFigures(r: RunData): Map[String, Long] =
      statusOf(r).asMap + ("read" -> statusOf(r).read)
    val f13 = statusFigures(s1)
    val f14 = f13("ONE")
    val published = j02c(OrcidCounters.PublishedClaims)

    // §9.1 pair states, through the pure classifiers.
    val record = sidecarRecords.map(r => r.holder -> r).toMap
    // §9.1 state 3. The multi-line rule: h has no J02 `stats` record line (its line was refused),
    // or that line has `conflict` true. J02 keys the line by `OrcidWorksAssembly.recordKey(h)`.
    // With one J02 input line, the single-line rule must agree with it: the state holds exactly
    // when REJECTED + CONFLICT_BUNDLES = 1, and then PUBLISHED_RECORDS = 0. Decided in memory.
    def multiLine(h: String): Boolean = {
      val line = stats.find(s =>
        s.get("kind").contains(WireValue.WString("record")) &&
          s.get("key").contains(WireValue.WString(OrcidWorksAssembly.recordKey(h)))
      )
      line.isEmpty || line.exists(_.get("conflict").contains(WireValue.WBool(true)))
    }
    def observedNotPublished(h: String): Boolean = {
      val multi = multiLine(h)
      if (j02c(OrcidCounters.Input) == 1L) {
        val single =
          j02c(OrcidCounters.Rejected) + j02c(OrcidCounters.ConflictBundles) == 1L
        require("R-7", single == multi && (!single || j02c(OrcidCounters.PublishedRecords) == 0L))
      }
      multi
    }
    val acquisition =
      K.Acquisition(tools.okRecorded, tools.stoppedRecord, tools.stoppedOutcome, tools.skipped)
    def facts(h: String, d: String): K.PairFacts = {
      val r = record.get(h).map(x => K.SidecarRecord(x.kept, x.nonAnchor, x.capExcluded))
      val tracked = r.exists(!_.capExcluded)
      K.PairFacts(
        ordinalOf.getOrElse(h, refuse("R-7")),
        r,
        tracked && observedNotPublished(h),
        listed.exists(i => i.claim.orcid == h && i.normalizedValue == d),
        claims.exists(c =>
          c.orcid == h &&
            (c.doiStatus == OrcidDoiStatus.Malformed || c.doiStatus == OrcidDoiStatus.Conflict)
        )
      )
    }
    val pairStates: Vector[K.PairState] = tools.pairs.map { case (h, d) =>
      K.pairState(acquisition, facts(h, d)).fold(rule => refuse(rule), identity)
    }
    val stateCounts: Map[String, Long] = K.stateCounts(pairStates)
    val f18 = K.f18(pairStates)
    val notRetrievedBy: Map[String, Long] = K.notRetrievedBy(pairStates)
    val trackedHolders = sidecarRecords.filter(!_.capExcluded).map(_.holder).toSet
    val trackedPairs = tools.pairs.count(p => trackedHolders(p._1)).toLong
    val pairSet = tools.pairs.toSet

    // §8.3 year classes, per source, each in c(d, s).
    val sources = Vector(SourceType.Dblp, SourceType.Crossref, SourceType.OpenAlex)
    def subjectYears(d: String, s: SourceType): Vector[Option[Int]] = {
      val run = c(d, s)
      run.subjects(d, s).map(subject => run.yearOf(s, subject))
    }
    def yearClass(l: OrcidDoiIndexRecord, s: SourceType): String = {
      val d = l.normalizedValue
      val bound = c(d, s).bound(s)
      K.yearClass(l.claim.year, bound, if (bound) subjectYears(d, s) else Vector.empty)
    }
    val yearClasses: Map[String, Map[String, Long]] = sources.map { s =>
      s.wire -> listed.groupBy(l => yearClass(l, s)).map { case (k2, v) => k2 -> v.size.toLong }
    }.toMap
    val newlySupplied = listed.count { l =>
      val d = l.normalizedValue
      K.newlySupplied(
        l.claim.year,
        sources.filter(s => c(d, s).bound(s)).map(s => subjectYears(d, s))
      )
    }.toLong
    val internalDiffers = keyListings.map { case (d, _) =>
      K.internalDiffers(
        listed.filter(_.normalizedValue == d).map(l => (l.claim.orcid, l.claim.year))
      )
    }.sum

    // F-15 to F-17, F-20, F-21, F-24, and J-5.
    val f15 = keyListings.size.toLong
    val f16 = keyListings.count { case (d, _) => anchors(d) }.toLong
    val f17 =
      keyListings.flatMap { case (d, _) => k(d).subjects(d, SourceType.Dblp) }.distinct.size.toLong
    val f20 = K.outsidePairs(listed.map(l => (l.claim.orcid, l.normalizedValue)), pairSet)
    val keyClassesOf = keyListings.map { case (d, l) =>
      K.keyClasses(listed.filter(_.normalizedValue == d).map(_.claim.orcid), l.subjectCount)
    }
    val multiHolder = keyClassesOf.count(_.multiHolder).toLong
    val repeats = keyClassesOf.map(_.repeatListings).sum
    val kindsStated = listed
      .groupBy(l => l.claim.sourceKind.wire + " x " + l.claim.assertionOriginKind.wire)
      .map { case (key, v) => key -> v.size.toLong }
    val kindsEffective = listed
      .groupBy(l =>
        l.claim.sourceKind.wire + " x " +
          OrcidAssertionOriginKind.effective(l.claim.assertionOriginKind, l.claim.sourceKind).wire
      )
      .map { case (key, v) => key -> v.size.toLong }
    val conflictsBeside = keyListings
      .map { case (d, _) =>
        k(d).conflicts.count(x => x.normalizedValue.contains(d) || x.normalizedValues.contains(d))
      }
      .sum
      .toLong

    // §9.3 identities (R-7), through the pure classifiers.
    val f3 = tools.members.size.toLong
    val f4 = tools.pairs.size.toLong
    val f6 = acc("ok_recorded")
    val f7 = acc("stopped")
    val f8 = acc("skipped")
    val f9 = acc("tracked_cap_excluded")
    val f11 = sidecarRecords.count(!_.capExcluded).toLong
    def pairsOf(ordinals: Long => Boolean) =
      tools.pairs.count(p => ordinals(ordinalOf(p._1))).toLong
    val identities = K.identities(
      K.IdentityFacts(
        f3,
        acc("n"),
        f6,
        f9,
        f7,
        f8,
        acc("attempted"),
        tools.okRecorded.size.toLong,
        f11,
        f4,
        pairStates,
        pairsOf(o => acquisition.isStopped(o) || acquisition.isSkipped(o)),
        tools.pairs.count(p => record.get(p._1).exists(_.capExcluded)).toLong,
        trackedPairs,
        published,
        runs.map(statusOf),
        keyListings.map(_._2.listingCount),
        listed.size.toLong,
        f15,
        f16,
        f17,
        sources.map(s => yearClasses.getOrElse(s.wire, Map.empty).values.sum)
      )
    )
    K.refusal(identities).foreach(refuse)

    // The J02 cross-check (§7): an equality only when DUPLICATE = CONFLICT = 0.
    val crossCheckable = j02c(OrcidCounters.Duplicate) == 0L && j02c(OrcidCounters.Conflict) == 0L

    // ---- rendering --------------------------------------------------------------------------
    def rel(p: HadoopPath): String = {
      val path = Paths.get(p.toUri).toAbsolutePath.normalize
      if (path.startsWith(root)) root.relativize(path).toString else path.toString
    }
    def outcomeEvidence(r: RunData, job: String, name: CounterName) =
      s"counter ${r.name} $job ${name.group} ${name.name} (run-outcome.json ${r.outcomeSha256})"
    def j02Evidence(name: CounterName) =
      s"counter ORCID-J02 ${SourceJobNames.Normalize} ${name.group} ${name.name} " +
        s"(run-outcome.json ${IdHash.textHash(j02OutcomeText)})"
    val manifestSha = sha(manifestBytes)
    def manifestEvidence(key: String) =
      s"manifest $ManifestPath api_capture_batches[id=${OrcidCoverageTools.BatchId}].execution.$key " +
        s"($manifestSha)"
    val sidecarEvidence = s"file ${OrcidTestSupport.sidecarPath} ${OrcidTestSupport.sidecarSha256}"
    val selector = "tool datasets/scripts/select_orcid_anchor_cohort.py " +
      sha(Files.readAllBytes(root.resolve("datasets/scripts/select_orcid_anchor_cohort.py")))
    val pairTool = "tool datasets/scripts/count_orcid_anchor_pairs.py " +
      sha(Files.readAllBytes(root.resolve("datasets/scripts/count_orcid_anchor_pairs.py")))
    // Exact evidence (4K-FINAL-CR-1 F-1): part files with their SHA-256 and job-completion hash.
    def listingFiles(r: RunData): Vector[String] = r.evidence("listings")
    val keyRuns = keyListings.map(p => k(p._1)).distinct
    // §8.3 reads, for each listing and source, the listings of k(d), and in c(d, s) the J03 `doi`
    // observations and the `works` lines of the bound DBLP or source upstream.
    val yearEvidence: Vector[String] = (keyRuns.flatMap(listingFiles) ++
      keyListings.flatMap { case (d, _) =>
        sources.filter(s => c(d, s).bound(s)).flatMap { s =>
          val run = c(d, s)
          run.evidence("observations") ++
            run.evidence(if (s == SourceType.Dblp) "dblpWorks" else "sourceWorks")
        }
      }).distinct
    val recordPath = "docs/agent-runs/phase-04/phase-4k/19-j02-and-d1-handoff.md"
    val recordEvidence =
      s"file $recordPath ${sha(Files.readAllBytes(root.resolve(recordPath)))} §4"

    val figures = Vector(
      row(
        "F-1",
        "DOI-bearing DBLP anchor works",
        "DBLP workId",
        Enc.long(tools.anchorWorks),
        Enc.long(tools.acceptedWorks),
        Vector(selector, sidecarEvidence)
      ),
      row(
        "F-2",
        "Anchor DOIs",
        "normalized DOI (count only)",
        Enc.long(tools.anchors.size.toLong),
        none,
        Vector(selector, sidecarEvidence)
      ),
      row(
        "F-3",
        "Cohort iDs",
        "iD",
        Enc.long(f3),
        Enc.long(tools.eligible),
        Vector(selector, manifestEvidence("accounting.n"))
      ),
      row(
        "F-4",
        "Eligible pairs, over " + tools.pairs.map(_._2).distinct.size + " of 29 anchor DOIs",
        "(iD, anchor DOI)",
        Enc.long(f4),
        none,
        Vector(pairTool)
      ),
      row(
        "F-5",
        "Attempted requests",
        "request (1 GET per iD)",
        Enc.long(acc("attempted")),
        Enc.long(f3),
        Vector(manifestEvidence("accounting.attempted"))
      ),
      row(
        "F-6",
        "Recorded iDs",
        "iD",
        Enc.long(f6),
        Enc.long(f3),
        Vector(manifestEvidence("accounting.ok_recorded"))
      ),
      row(
        "F-7",
        "Stopped iDs, " + tools.stoppedOutcome.getOrElse("none"),
        "iD",
        Enc.long(f7),
        Enc.long(f3),
        Vector(manifestEvidence("records.stopped"), manifestEvidence("accounting.stopped"))
      ),
      row(
        "F-8",
        "Skipped iDs, " + tools.skipped.map(_._3).getOrElse("none"),
        "iD",
        Enc.long(f8),
        Enc.long(f3),
        Vector(manifestEvidence("records.skipped"), manifestEvidence("accounting.skipped"))
      ),
      row(
        "F-9",
        "Cap-excluded iDs",
        "iD",
        Enc.long(f9),
        Enc.long(f3),
        Vector(manifestEvidence("accounting.tracked_cap_excluded"), sidecarEvidence)
      ),
      row(
        "F-10",
        "Unresolved-acquisition pairs, by outcome",
        "pair",
        counts(notRetrievedBy),
        Enc.long(f4),
        Vector(manifestEvidence("records"), pairTool)
      ),
      row(
        "F-11",
        "Projection records; J02 INPUT",
        "record",
        Enc.obj(
          "sidecarRecords" -> Enc.long(f11),
          "j02Input" -> Enc.long(j02c(OrcidCounters.Input))
        ),
        Enc.long(f6),
        Vector(sidecarEvidence, j02Evidence(OrcidCounters.Input))
      ),
      row(
        "F-12",
        "J02 claims",
        "claim",
        Enc.obj(
          "CLAIMS" -> Enc.long(j02c(OrcidCounters.Claims)),
          "PUBLISHED_CLAIMS" -> Enc.long(published)
        ),
        none,
        Vector(j02Evidence(OrcidCounters.Claims), j02Evidence(OrcidCounters.PublishedClaims))
      ),
      row(
        "F-13",
        "Claims by DOI status (equal in the three runs; J02 cross-check " +
          (if (crossCheckable) "applies, DUPLICATE = CONFLICT = 0)" else "does not apply)"),
        "claim",
        counts(f13 - "read"),
        Enc.long(published),
        Vector(
          outcomeEvidence(s1, IdentifierJobNames.Index, IdentifierCounters.OrcidClaimsIndexed),
          outcomeEvidence(s1, IdentifierJobNames.Index, IdentifierCounters.OrcidClaimsDoiNone),
          outcomeEvidence(
            s1,
            IdentifierJobNames.Index,
            IdentifierCounters.OrcidClaimsDoiNoneNonSelf
          ),
          outcomeEvidence(s1, IdentifierJobNames.Index, IdentifierCounters.OrcidClaimsDoiMalformed),
          outcomeEvidence(s1, IdentifierJobNames.Index, IdentifierCounters.OrcidClaimsDoiConflict),
          outcomeEvidence(s1, IdentifierJobNames.Index, IdentifierCounters.OrcidClaimsRedactedDoi),
          j02Evidence(OrcidCounters.Duplicate),
          j02Evidence(OrcidCounters.Conflict)
        )
      ),
      row(
        "F-14",
        "Index-eligible claims (equal in the three runs)",
        "claim",
        Enc.long(f14),
        Enc.long(published),
        runs.map(r =>
          outcomeEvidence(r, IdentifierJobNames.Index, IdentifierCounters.OrcidClaimsIndexed)
        )
      ),
      row(
        "F-15",
        "ORCID listing keys, each in k(d)",
        "DOI key (count only)",
        Enc.long(f15),
        none,
        keyRuns.flatMap(listingFiles)
      ),
      row(
        "F-16",
        "Anchor DOIs with at least one listing",
        "anchor DOI (count only)",
        Enc.long(f16),
        Enc.long(tools.anchors.size.toLong),
        keyRuns.flatMap(listingFiles)
      ),
      row(
        "F-17",
        "DBLP anchor works with a DOI-joined listing",
        "DBLP workId",
        Enc.long(f17),
        Enc.long(tools.anchorWorks),
        keyRuns.flatMap(r => r.evidence("observations") ++ listingFiles(r))
      ),
      row(
        "F-18",
        "Pair states (state 1 by outcome)",
        "pair",
        counts(f18),
        Enc.long(f4),
        Vector(pairTool, manifestEvidence("records"), sidecarEvidence)
      ),
      row(
        "F-19",
        "Listed pairs among observed pairs",
        "pair",
        Enc.long(stateCounts("PAIR_LISTED_AS_OWN_DOI")),
        Enc.long(trackedPairs),
        Vector(pairTool, sidecarEvidence)
      ),
      row(
        "F-20",
        "Listings outside the counted pairs (C-X)",
        "(holder, anchor DOI)",
        Enc.long(f20),
        none,
        Vector(pairTool) ++ keyRuns.flatMap(listingFiles)
      ),
      row(
        "F-21",
        "Multi-holder keys; repeat listings",
        "key; claim",
        Enc.obj("multiHolderKeys" -> Enc.long(multiHolder), "repeatListings" -> Enc.long(repeats)),
        none,
        keyRuns.flatMap(listingFiles)
      ),
      row(
        "F-22",
        "Year classes, per source, each in c(d, s)",
        "(listing, source)",
        Enc.sortedMap(yearClasses)(counts),
        Enc.long(f14),
        yearEvidence
      ),
      row(
        "F-23",
        "Newly supplied years",
        "listing",
        Enc.long(newlySupplied),
        Enc.long(f14),
        yearEvidence
      ),
      row(
        "F-24",
        "Provenance kinds",
        "listing",
        Enc.obj("stated" -> counts(kindsStated), "effective" -> counts(kindsEffective)),
        Enc.long(f14),
        keyRuns.flatMap(listingFiles)
      ),
      row(
        "F-25",
        "Retained groups of recorded iDs",
        "work group",
        Enc.long(sidecarRecords.map(_.kept).sum),
        Enc.long(sidecarRecords.map(r => r.kept + r.nonAnchor).sum),
        Vector(sidecarEvidence)
      ),
      row(
        "F-26",
        "Retained work summaries (PRIVATE-DERIVED, cited as recorded, not replayable)",
        "work summary",
        Enc.long(F26Retained),
        Enc.long(F26Summaries),
        Vector(recordEvidence)
      )
    )

    val cat = K.categories(
      statusOf(s1),
      pairStates,
      trackedHolders.count(observedNotPublished).toLong,
      f7 + f8,
      f9,
      f20
    )
    val categories = Enc.obj(
      "C-M" -> Enc.long(cat.malformed),
      "C-C" -> Enc.long(cat.conflicting),
      "C-N" -> Enc.obj(
        "total" -> Enc.long(cat.missing),
        "N-0" -> Enc.long(cat.missingN0),
        "N-R" -> Enc.long(cat.missingNR)
      ),
      "C-R" -> Enc.long(cat.nonAnchor),
      "C-J" -> Enc.long(cat.observedNotPublishedIds),
      "C-U" -> Enc
        .obj("ids" -> Enc.long(cat.unresolvedIds), "pairs" -> Enc.long(cat.unresolvedPairs)),
      "C-T" -> Enc
        .obj("ids" -> Enc.long(cat.notTrackedIds), "pairs" -> Enc.long(cat.notTrackedPairs)),
      "C-D" -> Enc.long(cat.undeterminedPairs),
      "C-O" -> Enc.obj(
        "pairs" -> Enc.long(cat.notListedPairs),
        "qualifiers" -> counts(cat.notListedQualifiers)
      ),
      "C-X" -> Enc.long(cat.outsidePairs)
    )

    // Policy J-5 (4K-FINAL-CR-1 F-3): the 4H J5 conditions (a) to (e) of
    // dblp-crossref-field-comparison-v1 §4.2, over the two Crossref runs, as their 4H report reads
    // them (conflict subjects from `subjectIds`). Flags and counts only.
    def j5Facts(r: RunData) = (
      r.groups
        .filter(_.namespace == IdentifierNamespace.Doi)
        .map(g =>
          K.J5Group(
            r.name,
            g.normalizedValue,
            g.members.filter(_.source.sourceType == SourceType.Dblp).map(_.subjectId).distinct,
            g.members.filter(_.source.sourceType == SourceType.Crossref).map(_.subjectId).distinct,
            g.oversize
          )
        ),
      r.dois
        .filter(_.source == SourceType.Dblp)
        .groupBy(_.subject)
        .toVector
        .map { case (work, obs) => (r.name, work, obs.map(_.value).distinct) },
      r.conflicts
        .filter(_.namespace == IdentifierNamespace.Doi)
        .map(x =>
          K.J5Conflict(
            r.name,
            x.sourceType,
            x.subjectIds,
            x.normalizedValue.toVector ++ x.normalizedValues,
            x.oversize
          )
        )
    )
    val j5World = {
      val (g1, k1, c1) = j5Facts(s1)
      val (g2, k2, c2) = j5Facts(s2)
      K.J5World(s1.name, s2.name, g1 ++ g2, k1 ++ k2, c1 ++ c2)
    }

    // Per key, in k(d): a frozen ordinal in the sorted anchor list and an allowed reference.
    val keys = Enc.array(keyListings) { case (d, l) =>
      val run = k(d)
      // The ID once (FIND-3, FIND-4): an `eig1:` group ID, or the one DBLP or OpenAlex work ID.
      val reference = K.keyReference(
        l.exactGroupId,
        run.dois.filter(_.value == d).map(o => (o.source, o.subject)).distinct
      )
      Enc.obj(
        "anchorOrdinal" -> Enc.long(tools.anchors.indexOf(d).toLong + 1L),
        "countingRun" -> Enc.str(run.name),
        "attachment" -> Enc.str(
          if (l.exactGroupId.isDefined) "GROUP"
          else if (l.attachmentObservationId.isDefined) "SINGLE_SUBJECT"
          else "NONE"
        ),
        "reference" -> Enc.optional(reference)(Enc.str),
        "listingCount" -> Enc.long(l.listingCount),
        "holderCount" -> Enc.long(l.holderCount),
        "subjectsBySource" -> counts(l.sources.map(s => s.sourceType.wire -> s.subjects).toMap),
        "j5" -> {
          val j = K.j5(d, j5World)
          Enc.obj(
            "status" -> Enc.str(j.status),
            "reason" -> Enc.optional(j.reason)(Enc.str),
            "runs" -> Enc.strings(Vector(s1.name, s2.name)),
            "a" -> Enc.long(j.a),
            "b" -> Enc.long(j.b),
            "c" -> Enc.long(j.c),
            "d" -> Enc.long(j.d),
            "e" -> Enc.long(j.e),
            "j5Doi" -> Enc.bool(j.j5Doi)
          )
        },
        "conflictsBeside" -> Enc.long(
          run.conflicts
            .count(x => x.normalizedValue.contains(d) || x.normalizedValues.contains(d))
            .toLong
        ),
        "yearClasses" -> Enc.sortedMap(
          sources
            .map(s => s.wire -> listed.filter(_.normalizedValue == d).map(x => yearClass(x, s)))
            .toMap
        )(v => Enc.strings(v))
      )
    }

    val perRun = Enc.array(runs) { r =>
      Enc.obj(
        "run" -> Enc.str(r.name),
        "runId" -> Enc.str(r.ref.runId.value),
        "evidenceClass" -> Enc.str(r.evidence),
        "completionSha256" -> Enc.str(r.completionSha256),
        "outcomeSha256" -> Enc.str(r.outcomeSha256),
        "claimsByStatus" -> counts(statusFigures(r)),
        "listingKeys" -> Enc.long(counter(r.j04, IdentifierCounters.OrcidDoiKeys)),
        "unjoinedKeysJ4" -> Enc.long(counter(r.j04, IdentifierCounters.OrcidOnlyDoiKeys)),
        "keysWithDblp" -> Enc.long(counter(r.j04, IdentifierCounters.OrcidDoiKeysWithDblp)),
        "keysWithCrossref" -> Enc.long(counter(r.j04, IdentifierCounters.OrcidDoiKeysWithCrossref)),
        "keysWithOpenAlex" -> Enc.long(counter(r.j04, IdentifierCounters.OrcidDoiKeysWithOpenAlex)),
        "label" -> Enc.str("per run; never summed into F-15 to F-24")
      )
    }

    val text = WireJson.render(
      Enc.obj(
        "schemaVersion" -> Enc.str(SchemaVersion),
        "policy" -> Enc.obj("label" -> Enc.str(PolicyLabel), "sha256" -> Enc.str(PolicySha256)),
        "status" -> Enc.str("MEASURED"),
        "refusals" -> Enc.strings(Vector.empty),
        "label" -> Enc.str(ByConstruction),
        "orcidRun" -> Enc.obj(
          "runId" -> Enc.str(orcidUp.runId),
          "evidenceClass" -> Enc.str(orcidUp.evidenceClass),
          "outcomeSha256" -> Enc.str(IdHash.textHash(j02OutcomeText))
        ),
        "runs" -> perRun,
        "figures" -> Enc.array(figures)(identity),
        "categories" -> categories,
        "keys" -> keys,
        "yearSummary" -> Enc.obj(
          "NEWLY_SUPPLIED" -> Enc.long(newlySupplied),
          "ORCID_INTERNAL_DIFFERS" -> Enc.long(internalDiffers)
        ),
        "conflictsBesideListings" -> Enc.long(conflictsBeside),
        "identities" -> Enc.array(identities) { case (name, holds) =>
          Enc.obj("identity" -> Enc.str(name), "holds" -> Enc.bool(holds))
        }
      )
    ) + "\n"
    // The output rule (§11): no holder iD, no DOI, no ORCID or Crossref record value.
    val forbidden = tools.members ++ tools.anchors ++ claims.flatMap(_.doi) ++
      runs.flatMap(_.dois.filter(_.source == SourceType.Crossref).map(_.subject))
    require("R-7", forbidden.forall(f => !text.contains(f)))
    Result("MEASURED", Vector.empty, text)
  }

  /** Decides and writes the report to `<outDir>/coverage.json`, which must not exist. */
  def write(fs: FileSystem, request: Request): Either[String, Result] = {
    val target = request.outDir.resolve(ReportFile)
    if (Files.exists(target)) Left("refusing to replace " + target)
    else {
      val result = decide(fs, request)
      Files.createDirectories(request.outDir)
      Files.write(
        target,
        result.text.getBytes(StandardCharsets.UTF_8),
        StandardOpenOption.CREATE_NEW,
        StandardOpenOption.WRITE
      )
      Right(result)
    }
  }

  /** A command line: `--s1-cr-run-dir --s1-cr-run-id --s2-cr-run-dir --s2-cr-run-id --s2-oa-run-dir
    * --s2-oa-run-id --out-dir`, each run under its policy §2.1 label. Exit 0 MEASURED, 2 REFUSED.
    */
  def main(args: Array[String]): Unit = {
    val pairs = args.grouped(2).collect { case Array(n, v) => n -> v }.toMap
    def ref(prefix: String, label: String) =
      for {
        dir <- pairs.get(s"--$prefix-run-dir")
        id <- pairs.get(s"--$prefix-run-id").flatMap(RunId.parse(_).toOption)
      } yield RunRef(Paths.get(dir).toAbsolutePath.normalize, id, label)
    val request = for {
      s1 <- ref("s1-cr", S1Dblp + "__" + CrossrefLabel + "__" + OrcidLabel)
      s2 <- ref("s2-cr", S2Dblp + "__" + CrossrefLabel + "__" + OrcidLabel)
      s2oa <- ref("s2-oa", S2Dblp + "__" + OpenAlexLabel + "__" + OrcidLabel)
      out <- pairs.get("--out-dir").map(Paths.get(_).toAbsolutePath.normalize)
      if out.startsWith(RunnerArguments.targetRoot)
    } yield Request(s1, s2, s2oa, out, DblpTestSupport.repositoryRoot)
    val code = request match {
      case None    => println("refused: the arguments are incomplete"); 2
      case Some(r) =>
        write(FileSystem.getLocal(new Configuration()), r) match {
          case Left(message) => println("refused: " + message); 2
          case Right(result) =>
            println("report=" + r.outDir.resolve(ReportFile))
            println("status=" + result.status)
            if (result.status == "MEASURED") 0 else 2
        }
    }
    System.out.flush()
    System.exit(code)
  }
}
