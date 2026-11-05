package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import scholarchain.domain.{RunId, SourceType, WireJson, WireValue}
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import SourceAdversarialSupport._

// Helpers for the independent J02 CROSSREF tests of work order 4G-C4 (test-engineer).
//
// Every expectation in the Crossref specs is written from the frozen design phase-4g/16 as amended
// by 17 then 18, and from the rulings in phase-4g/23, never from hadoop-engineer's tests. This file
// builds synthetic Crossref lines, runs the public driver `SourcePipeline.run` or the public
// `CrossrefWorkAssembler`, and reads what they wrote. The one tracked input is the 28-record
// Crossref DOI-cohort part-01 file, read only after its SHA-256 is checked. Nothing here deletes.
//
// Labels: a test named "OBSERVED: ..." asserts a fact of the real-sample run; a test named
// "DEFENSIVE: ..." uses synthetic spec-built lines only and is never a claim about the sample.
object CrossrefAdversarialSupport {

  /** The snapshot label of the tracked cohort (16 §1 D-C9). */
  val CrSnapshot = "crossref-doi-cohort-2026-11-04"

  /** The batch ID, which is never a snapshot label and appears in no J02 output (D-C9). */
  val BatchId = "crossref-doi-cohort-2026-11-04-b1"

  val Policy = "crossref-slice-v1"

  val SamplePath =
    "datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl"

  /** 17 §13. */
  val SampleSha256 = "0835aa5058077e2ebfcfbf87b3a10bb7f21973e2f5c84935a4f98d8cfd4b28ea"

  val OpenAlexSamplePath = "datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl"

  def sha(bytes: Array[Byte]): String = DblpAdversarialSupport.sha256Hex(bytes)

  /** The tracked part-01 file, after its SHA-256 is checked. A missing or changed file fails. */
  lazy val sample: Path = {
    val path = repositoryRoot.resolve(SamplePath)
    if (!Files.isRegularFile(path)) throw new AssertionError("the tracked sample is missing")
    val got = sha(Files.readAllBytes(path))
    if (got != SampleSha256) throw new AssertionError("the tracked sample changed: " + got)
    path
  }

  /** The sample's lines, without LFs, L1 first. */
  lazy val sampleLines: Vector[String] =
    linesOf(sample)

  /** The sample's records, parsed by ujson (independent of the production parser). */
  lazy val sampleRecords: Vector[ujson.Value] = sampleLines.map(l => ujson.read(l))

  /** Record `n` of the sample, 1-based as in the design's `Ln`. */
  def record(n: Int): ujson.Value = sampleRecords(n - 1)

  // ---- synthetic Crossref lines -----------------------------------------------------------------

  /** A minimal valid Crossref works line, SYNTHETIC. `fields` replace or extend the defaults by
    * name; `drop` removes defaults; `raw` appends fields verbatim (duplicates allowed).
    */
  def cr(
      doi: String,
      fields: Seq[(String, String)] = Nil,
      drop: Set[String] = Set.empty,
      raw: Seq[(String, String)] = Nil
  ): String = {
    val defaults = Vector("DOI" -> s(doi), "title" -> arr(s("Synthetic Crossref work " + doi)))
    val kept = defaults.filterNot { case (k, _) => drop(k) || fields.exists(_._1 == k) }
    obj((kept ++ fields ++ raw)*)
  }

  /** One Crossref author object, SYNTHETIC, with the observed key set by default. */
  def crAuthor(
      givenName: Option[String] = Some("Ada"),
      family: Option[String] = Some("Synthetic"),
      sequence: Option[String] = Some("first"),
      extra: Seq[(String, String)] = Nil,
      drop: Set[String] = Set.empty
  ): String = {
    val base = Vector(
      givenName.map(g => "given" -> s(g)),
      family.map(f => "family" -> s(f)),
      sequence.map(q => "sequence" -> s(q)),
      Some("affiliation" -> arr()),
      Some("role" -> arr(obj("vocabulary" -> s("crossref"), "role" -> s("author"))))
    ).flatten
    val kept = base.filterNot { case (k, _) => drop(k) || extra.exists(_._1 == k) }
    obj((kept ++ extra)*)
  }

  def authors(items: String*): (String, String) = "author" -> arr(items*)

  def dateParts(parts: String): String = obj("date-parts" -> parts)

  // ---- the assembler, without Hadoop ------------------------------------------------------------

  val FixedRunId: RunId = RunId.parse("run-4c4" + ("0" * 27) + "aa").toOption.get

  def context(limits: OpenAlexLimits): SourceAssemblyContext =
    SourceAssemblyContext
      .create(Job, CrSnapshot, FixedRunId, OffsetBasis.FileByte, limits)
      .fold(m => throw new AssertionError(m), identity)

  /** One framed line, as the framing layer gives it for a line that fits the bound. */
  def framedLine(bytes: Array[Byte], offset: Long = 0L, finalNewline: Boolean = true): FramedLine =
    new FramedLine(offset, bytes.length.toLong, bytes, "sha256:" + sha(bytes), false, finalNewline)

  final case class Assembled(outcome: CrossrefOutcome, tallies: Map[String, Long]) {
    def accepted: CrossrefAccepted =
      outcome match {
        case a: CrossrefAccepted    => a
        case CrossrefRejected(r, _) =>
          throw new AssertionError(s"rejected ${r.reason.wire} at ${r.fieldPath}")
      }
    def reject: SourceRejectRecord =
      outcome match {
        case CrossrefRejected(r, _) => r
        case _: CrossrefAccepted    => throw new AssertionError("accepted, expected a reject")
      }
    def isAccepted: Boolean = outcome.isInstanceOf[CrossrefAccepted]
    def bundle: SourceBundle.Parsed =
      SourceBundle.read(accepted.bundle).fold(m => throw new AssertionError(m), identity)
    def tally(name: String): Long = tallies.getOrElse(name, 0L)
    def counter(name: CounterName): Long = outcome.counters.apply(name)
  }

  def assemble(text: String, limits: OpenAlexLimits = SourceBounds.design.records): Assembled = {
    val t = new CrossrefFieldTallies
    val outcome = new CrossrefWorkAssembler(context(limits)).assemble(framedLine(utf8(text)), t)
    Assembled(outcome, t.nonZero.toMap)
  }

  def assembleBytes(
      bytes: Array[Byte],
      limits: OpenAlexLimits = SourceBounds.design.records
  ): Assembled = {
    val t = new CrossrefFieldTallies
    val outcome = new CrossrefWorkAssembler(context(limits)).assemble(framedLine(bytes), t)
    Assembled(outcome, t.nonZero.toMap)
  }

  // ---- runs -------------------------------------------------------------------------------------

  def runCrossref(
      label: String,
      bytes: Array[Byte],
      evidence: SourceEvidenceClass = SourceEvidenceClass.Synthetic,
      bounds: SourceBounds = SourceBounds.design,
      splitBytes: Long = 1L << 30,
      reducers: Int = 2,
      snapshot: String = CrSnapshot,
      fileName: String = "input.jsonl"
  ): SRun = {
    val (root, input) = stage(label, bytes, fileName)
    runParams(
      root,
      paramsFor(
        root,
        input,
        bounds,
        splitBytes,
        reducers,
        snapshot = snapshot,
        source = SourceType.Crossref,
        evidence = evidence
      )
    )
  }

  def runCrossrefLines(label: String, lines: Seq[String]): SRun =
    runCrossref(label, utf8(lines.map(_ + "\n").mkString))

  def openAs(
      run: SRun,
      source: SourceType
  ): Either[PublicationRefused, PublishedOutput] =
    PublicationGate.openSource(localFs, hadoopPath(run.runDir), run.runId, run.snapshot, source)

  def refusalOf(gate: Either[PublicationRefused, PublishedOutput]): Option[String] =
    gate.left.toOption.map(_.reason.wire)

  /** Lines of one named output of a CROSSREF run, read through openSource(CROSSREF). */
  def crPublished(run: SRun, output: NamedOutput): Vector[String] =
    openAs(run, SourceType.Crossref) match {
      case Left(refused) => throw new AssertionError(s"not published: $refused; ${run.describe}")
      case Right(out)    => out.paths(output).flatMap(p => linesOf(localOf(p)))
    }

  /** Every part file of every named output directory, physically. */
  def outputParts(run: SRun): Vector[Path] =
    regularFiles(run.outputDir).filter(_.getFileName.toString.startsWith("part-"))

  def outputText(run: SRun): String =
    outputParts(run)
      .map(p => new String(Files.readAllBytes(p), StandardCharsets.UTF_8))
      .mkString("\n")

  /** Every `ScholarChain*` counter of the J02 job report, as `(group, name) -> value`. */
  def userCounters(run: SRun): Map[(String, String), Long] =
    run.report.toVector
      .flatMap(_.counters.toVector)
      .filter(_._1.startsWith("ScholarChain"))
      .flatMap { case (g, cs) => cs.map { case (n, v) => (g, n) -> v } }
      .toMap

  def field(line: String, name: String): Option[WireValue] =
    WireJson.parse(line).toOption.flatMap {
      case WireValue.WObject(fields) => fields.toMap.get(name)
      case _                         => None
    }

  /** The 19 `source-reject-v1` reason wire values in declaration order (23 OQ-C2-1). */
  val RejectReasons: Vector[String] = Vector(
    "RECORD_TOO_LARGE",
    "BLANK_LINE",
    "INVALID_ENCODING",
    "JSON_TOO_DEEP",
    "MALFORMED_JSON",
    "NOT_A_JSON_OBJECT",
    "TOO_MANY_AUTHORS",
    "TOO_MANY_ARRAY_MEMBERS",
    "TOO_MANY_ASSERTIONS",
    "TOO_MANY_ASSOCIATIONS",
    "MALFORMED_FIELD",
    "INVALID_TEXT",
    "MISSING_ID",
    "INVALID_ANCHOR",
    "MISSING_TITLE",
    "INVALID_YEAR",
    "BLANK_AUTHOR",
    "SCHEMA_FAILURE",
    "BUNDLE_TOO_LARGE"
  )

  /** The 42 counter names of 16 §5, written here from the design text. */
  val IngestCounters: Vector[String] =
    Vector(
      "INPUT",
      "ACCEPTED",
      "REJECTED",
      "DUPLICATE",
      "CONFLICT",
      "MISSING_KEY",
      "SCHEMA_FAILURE"
    )

  val CrossrefGroupCounters: Vector[String] =
    RejectReasons.map("REJECT_" + _) ++ Vector(
      "NO_FINAL_NEWLINE",
      "MENTIONS",
      "ASSERTIONS_DOI",
      "ASSERTIONS_ORCID",
      "ASSERTIONS_ROR",
      "YEAR_POPULATED",
      "YEAR_ABSENT",
      "VENUE_POPULATED",
      "VENUE_ABSENT",
      "AUTHORLESS_WORKS",
      "PUBLISHED_WORKS",
      "PUBLISHED_MENTIONS",
      "PUBLISHED_ASSERTIONS",
      "PUBLISHED_VENUES",
      "CONFLICT_BUNDLES",
      "VENUE_VARIANT"
    )

  /** The 106 tally names of 16 §5, written here from the design text. */
  val TallyNames: Vector[String] = {
    val missingNull = Vector(
      "CONTAINER_TITLE",
      "AUTHOR",
      "ISSUED",
      "TYPE",
      "PUBLISHED_PRINT",
      "PUBLISHED_ONLINE",
      "CREATED",
      "DEPOSITED",
      "INDEXED",
      "MEMBER",
      "PREFIX",
      "PUBLISHER",
      "ISSN",
      "ISBN",
      "IS_REFERENCED_BY_COUNT",
      "GIVEN",
      "FAMILY",
      "SEQUENCE",
      "AFFILIATION",
      "ROLE",
      "ORCID",
      "AUTHENTICATED_ORCID",
      "AFFILIATION_NAME"
    )
    val blank = Vector(
      "CONTAINER_TITLE",
      "TYPE",
      "GIVEN",
      "FAMILY",
      "NAME",
      "SEQUENCE",
      "ORCID",
      "AFFILIATION_NAME",
      "AFFILIATION_ID"
    )
    val members = Vector(
      "NULL_MEMBER_TITLE",
      "BLANK_MEMBER_TITLE",
      "NULL_MEMBER_CONTAINER_TITLE",
      "BLANK_MEMBER_CONTAINER_TITLE",
      "NULL_MEMBER_ISSN",
      "BLANK_MEMBER_ISSN",
      "NULL_MEMBER_ISBN",
      "BLANK_MEMBER_ISBN",
      "NULL_MEMBER_AFFILIATION"
    )
    val named = Vector(
      "DOI_RAW_DIFFERS_FROM_NORMALIZED",
      "TITLE_EXTRA_MEMBER",
      "CONTAINER_TITLE_EXTRA_MEMBER",
      "ISSUED_YEAR_NULL",
      "ISSUED_DATE_PRECISION_DROPPED",
      "ISSUED_EXTRA_DATE_PARTS",
      "YEAR_CONFLICT_PUBLISHED_PRINT",
      "YEAR_CONFLICT_PUBLISHED_ONLINE",
      "YEAR_ONLY_IN_PUBLISHED_DATES",
      "NOT_STORED_FIELD",
      "NOT_STORED_FIELD_UNREADABLE",
      "ISBN_NOT_STORED",
      "ISSN_NOT_STORED",
      "ZERO_AUTHOR_WORK",
      "FAMILY_ONLY_NAME",
      "GIVEN_ONLY_NAME",
      "ORGANIZATION_NAME_AUTHOR",
      "NAME_WITH_GIVEN_OR_FAMILY",
      "NAME_PARTS_NOT_STORED",
      "SEQUENCE_NOT_STORED",
      "SEQUENCE_UNKNOWN_VALUE",
      "NO_FIRST_SEQUENCE_AUTHOR",
      "MULTIPLE_FIRST_SEQUENCE",
      "FIRST_SEQUENCE_NOT_AT_POSITION_0",
      "ORCID_NOT_NORMALIZED",
      "AUTHENTICATED_ORCID_TRUE",
      "AUTHENTICATED_ORCID_FALSE",
      "AUTHENTICATED_ORCID_UNREADABLE",
      "AUTHENTICATED_ORCID_WITHOUT_ORCID",
      "ROLE_NOT_STORED",
      "ROLE_NOT_AUTHOR",
      "AFFILIATION_ID_OTHER_TYPE",
      "UNMAPPED_TOP_LEVEL_FIELD",
      "UNMAPPED_NESTED_FIELD",
      "SUBJECT_NOT_PROCESSED",
      "REFERENCE_NOT_PROCESSED",
      "FUNDER_NOT_PROCESSED",
      "LICENSE_NOT_PROCESSED",
      "ABSTRACT_NOT_PROCESSED",
      "LINK_NOT_PROCESSED",
      "REJECT_EXCERPT_SUPPRESSED"
    )
    missingNull.flatMap(x => Vector("FIELD_MISSING_" + x, "FIELD_NULL_" + x)) ++
      Vector("FIELD_NULL_NAME") ++ blank.map("FIELD_BLANK_" + _) ++ members ++ named
  }
}
