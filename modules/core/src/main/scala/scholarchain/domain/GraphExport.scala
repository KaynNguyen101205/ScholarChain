package scholarchain.domain

import java.security.MessageDigest

import upickle.default.ReadWriter

import scholarchain.domain.WireValue._

// Phase 4J contract: `graph-export-manifest-v1` and the canonical masked digest of the J09
// mention-level graph export (GraphCandidateExportJob).
//
// MENTION LEVEL ONLY; NOT IDENTITY. The export carries work nodes, mention nodes, mention-to-work
// edges and mention-pair edges. No field here names a researcher, a match decision or a resolved
// identity: `matchDecisions` is the explicit absence NONE.
//
// These records are ADDITIVE. They change no existing record, codec, enum or registry, and they are
// not part of DomainContracts (which stays at 20 records), SourceAssertionContracts,
// ExactIdentifierContracts or CandidateContracts. Their own registry is GraphExportContracts.
//
// Authority: docs/agent-runs/phase-04/phase-4j/12 section 4, as amended by 14 B-4 and B-15, 16, 17
// section 2 M2 (decoding includes the validator), and 19 S-2 as corrected by 20 (the count rule
// and exact sums). The wire encoding follows the frozen vectors of 22 (assumptions A-1 to A-18).
//
// Pinned constants (`matchDecisions`, `partitionColumn`, `nullPartitionValue`, `maskToken`,
// `nonIdentityFields`, and each table's `recordSchemaVersion`, `rowUnit` and `maskedPaths`) are not
// fields of the Scala values: the encoder writes them and the decoder requires them exactly, so no
// value in code can carry a different one.
//
// The validator checks only identities internal to the manifest (14 B-15). Upstream counter and
// line-count identities belong to J09.
//
// Build compatibility: shared source for `core` (Scala 3) and `core212` (Scala 2.12). Sealed
// abstract classes and case objects (the WireEnum pattern), no Scala 3 `enum`, no given/using, no
// extension methods, no top-level definitions, no `scala.util.Using` and no 2.13-only collection
// API. Sums use `java.lang.Math.addExact`, which behaves the same in both variants.

/** The graph level of an export. MENTION is the only member: researcher-level identity is deferred.
  */
sealed abstract class ExportLevel(val wire: String) extends WireEnum

object ExportLevel extends WireEnumCompanion[ExportLevel]("ExportLevel") {
  case object Mention extends ExportLevel("MENTION")

  val values: Vector[ExportLevel] = Vector(Mention)

  implicit val rw: ReadWriter[ExportLevel] = readWriter
}

/** The evidence classes an export may carry: an explicit, pinned list of three. It is never derived
  * from any other enum.
  */
sealed abstract class ExportEvidenceClass(val wire: String) extends WireEnum

object ExportEvidenceClass extends WireEnumCompanion[ExportEvidenceClass]("ExportEvidenceClass") {
  case object RealReserialized extends ExportEvidenceClass("REAL_RESERIALIZED")
  case object Synthetic extends ExportEvidenceClass("SYNTHETIC")
  case object RealRawExtract extends ExportEvidenceClass("REAL_RAW_EXTRACT")

  val values: Vector[ExportEvidenceClass] = Vector(RealReserialized, Synthetic, RealRawExtract)

  implicit val rw: ReadWriter[ExportEvidenceClass] = readWriter
}

/** The unit of one row of an exported table. */
sealed abstract class ExportRowUnit(val wire: String) extends WireEnum

object ExportRowUnit extends WireEnumCompanion[ExportRowUnit]("ExportRowUnit") {
  case object Mention extends ExportRowUnit("MENTION")
  case object MentionPair extends ExportRowUnit("MENTION_PAIR")
  case object Work extends ExportRowUnit("WORK")

  val values: Vector[ExportRowUnit] = Vector(Mention, MentionPair, Work)

  implicit val rw: ReadWriter[ExportRowUnit] = readWriter
}

/** One exported table, with everything the contract pins for it: the row codec, the row unit and
  * the mask set M restricted to that table (12 section 4.2: five paths in all).
  *
  * Mask path syntax: keys joined by `.`; a key ending in `[*]` names an array, and the rest of the
  * path applies to every element (14 B-4: an empty array matches vacuously).
  */
sealed abstract class ExportTable(
    val wire: String,
    val rowCodec: WireCodec[_],
    val rowUnit: ExportRowUnit,
    val maskedPaths: Vector[String]
) extends WireEnum {
  def recordSchemaVersion: String = rowCodec.schemaVersion
}

object ExportTable extends WireEnumCompanion[ExportTable]("ExportTable") {
  case object Authorships
      extends ExportTable(
        "authorships",
        AuthorshipRecord,
        ExportRowUnit.Mention,
        Vector("provenance.runId")
      )
  case object Pairs
      extends ExportTable(
        "pairs",
        CoauthorPairCandidate,
        ExportRowUnit.MentionPair,
        Vector("provenance.runId")
      )
  case object Teams
      extends ExportTable("teams", PublicationTeam, ExportRowUnit.Work, Vector("provenance.runId"))
  case object Works
      extends ExportTable(
        "works",
        WorkRecord,
        ExportRowUnit.Work,
        Vector("provenance.runId", "authors[*].provenance.runId")
      )

  /** The exact table set, in manifest order. */
  val values: Vector[ExportTable] = Vector(Authorships, Pairs, Teams, Works)

  implicit val rw: ReadWriter[ExportTable] = readWriter
}

/** The partition column and its labels. A label is the bare value, never the directory form: four
  * ASCII digits within `Limits.MinYear`..`Limits.MaxYear`, or the null token for a work with no
  * year. Labels sort by unsigned UTF-8, so the null token sorts after every year.
  */
object GraphExportPartitions {

  val Column: String = "year"

  /** The Hive null-partition token. */
  val NullValue: String = "__HIVE_DEFAULT_PARTITION__"

  /** The label of a row's year. Left for a year outside the contract's four-digit range. */
  def label(year: Option[Int]): Either[Vector[ValidationError], String] =
    year match {
      case None                                                  => Right(NullValue)
      case Some(y) if y >= Limits.MinYear && y <= Limits.MaxYear => Right(y.toString)
      case Some(y)                                               =>
        Left(
          Vector(
            ValidationError(
              "$",
              "year must be between " + Limits.MinYear + " and " + Limits.MaxYear + ", got " + y
            )
          )
        )
    }

  /** True for four ASCII digits within the year range, or the null token. Total: false for null. */
  def isValidLabel(label: String): Boolean =
    label != null && (label == NullValue || (label.length == 4 && label
      .forall(c => c >= '0' && c <= '9') && {
      val y = label.toInt
      y >= Limits.MinYear && y <= Limits.MaxYear
    }))

  /** The directory name of a label, `year=<label>`. Left for an invalid label. */
  def directory(label: String): Either[Vector[ValidationError], String] =
    if (isValidLabel(label)) Right(Column + "=" + label)
    else Left(Vector(ValidationError("$", "not a partition label: " + String.valueOf(label))))

  /** Labels in ascending unsigned UTF-8 order. Callers pass valid labels. */
  def sorted(labels: Vector[String]): Vector[String] = UnsignedUtf8.sorted(labels)
}

/** One non-empty partition of one table: its label and its row count (at least 1). */
sealed abstract case class GraphExportPartition(value: String, rowCount: Long)

object GraphExportPartition extends ValueCodec[GraphExportPartition] {
  val typeName = "GraphExportPartition"

  def create(value: String, rowCount: Long): Either[Vector[ValidationError], GraphExportPartition] =
    Validated.build[GraphExportPartition](new GraphExportPartition(value, rowCount) {})(validate)

  def validate(v: GraphExportPartition): Vector[ValidationError] = {
    val e = new Errors
    e.when(
      !GraphExportPartitions.isValidLabel(v.value),
      "value",
      "must be four ASCII digits between " + Limits.MinYear + " and " + Limits.MaxYear + ", or " +
        GraphExportPartitions.NullValue
    )
    e.count("rowCount", v.rowCount)
    e.when(v.rowCount == 0L, "rowCount", "an empty partition is never listed")
    e.result
  }

  protected def encodeFields(v: GraphExportPartition): Vector[(String, WireValue)] =
    Vector("value" -> Enc.str(v.value), "rowCount" -> Enc.long(v.rowCount))

  protected def decodeFields(r: ObjReader): GraphExportPartition = {
    val value = r.string("value")
    val rowCount = r.long("rowCount")
    r.finish()
    built(r)(create(value, rowCount))
  }
}

/** Exact arithmetic for the validator (19 S-2): a sum that leaves the 64-bit range is an error,
  * never a wrapped value.
  */
object GraphExportArithmetic {

  /** The exact sum, or None when it overflows a Long. */
  def exactSum(values: Vector[Long]): Option[Long] = {
    var total = 0L
    var ok = true
    val it = values.iterator
    while (ok && it.hasNext) {
      val next = it.next()
      try total = java.lang.Math.addExact(total, next)
      catch { case _: ArithmeticException => ok = false }
    }
    if (ok) Some(total) else None
  }
}

/** One table of the export. Its `recordSchemaVersion`, `rowUnit` and `maskedPaths` are pinned by
  * its name and written by the encoder. `maskedDigest` is `GraphExportCanonical.digest` of the
  * table's rows. Partitions are non-empty, strictly ascending by unsigned UTF-8, and sum exactly to
  * `rowCount`. An empty table has `rowCount` 0, no partitions and the empty-content digest.
  */
sealed abstract case class GraphExportTable(
    name: ExportTable,
    rowCount: Long,
    maskedDigest: String,
    partitions: Vector[GraphExportPartition]
)

object GraphExportTable extends ValueCodec[GraphExportTable] {
  val typeName = "GraphExportTable"

  def create(
      name: ExportTable,
      rowCount: Long,
      maskedDigest: String,
      partitions: Vector[GraphExportPartition]
  ): Either[Vector[ValidationError], GraphExportTable] =
    Validated.build[GraphExportTable](
      new GraphExportTable(name, rowCount, maskedDigest, partitions) {}
    )(validate)

  def validate(v: GraphExportTable): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.name == null, "name", "must not be null")
    e.count("rowCount", v.rowCount)
    e.textHash("maskedDigest", v.maskedDigest)
    e.when(v.partitions == null, "partitions", "must not be null")
    if (e.result.isEmpty) {
      e.when(v.partitions.contains(null), "partitions", "must not contain null elements")
      if (e.result.isEmpty) {
        val labels = v.partitions.map(_.value)
        // Every label is valid (GraphExportPartition), hence ASCII, so the comparison cannot throw.
        e.when(
          !UnsignedUtf8.isStrictlyAscending(labels),
          "partitions",
          "values must be strictly ascending by unsigned UTF-8, got " + labels.mkString(
            "[",
            ", ",
            "]"
          )
        )
        GraphExportArithmetic.exactSum(v.partitions.map(_.rowCount)) match {
          case None =>
            e.add("partitions", "the partition rowCounts overflow a 64-bit sum")
          case Some(total) =>
            e.when(
              total != v.rowCount,
              "rowCount",
              "must equal the sum of the partition rowCounts " + total + ", got " + v.rowCount
            )
        }
        if (v.rowCount == 0L) {
          e.when(v.partitions.nonEmpty, "partitions", "an empty table lists no partition")
          e.when(
            v.maskedDigest != GraphExportCanonical.EmptyContentDigest,
            "maskedDigest",
            "an empty table has the empty-content digest " + GraphExportCanonical.EmptyContentDigest
          )
        }
      }
    }
    e.result
  }

  protected def encodeFields(v: GraphExportTable): Vector[(String, WireValue)] =
    Vector(
      "name" -> Enc.str(v.name.wire),
      "recordSchemaVersion" -> Enc.str(v.name.recordSchemaVersion),
      "rowUnit" -> Enc.str(v.name.rowUnit.wire),
      "rowCount" -> Enc.long(v.rowCount),
      "maskedPaths" -> Enc.strings(v.name.maskedPaths),
      "maskedDigest" -> Enc.str(v.maskedDigest),
      "partitions" -> Enc.array(v.partitions)(p => GraphExportPartition.toWire(p))
    )

  private def pinned(r: ObjReader, key: String, ok: Boolean, expected: String): Unit =
    if (!ok)
      throw new DecodeFailure(Vector(ValidationError(r.at(key), "must be " + expected)))

  protected def decodeFields(r: ObjReader): GraphExportTable = {
    val name = r.enumValue("name", ExportTable)
    val recordSchemaVersion = r.string("recordSchemaVersion")
    val rowUnit = r.enumValue("rowUnit", ExportRowUnit)
    val rowCount = r.long("rowCount")
    val maskedPaths = r.stringVector("maskedPaths")
    val maskedDigest = r.string("maskedDigest")
    val partitions = r.recordVector("partitions", GraphExportPartition)
    r.finish()
    pinned(
      r,
      "recordSchemaVersion",
      recordSchemaVersion == name.recordSchemaVersion,
      name.recordSchemaVersion + " for table " + name.wire
    )
    pinned(r, "rowUnit", rowUnit == name.rowUnit, name.rowUnit.wire + " for table " + name.wire)
    pinned(
      r,
      "maskedPaths",
      maskedPaths == name.maskedPaths,
      name.maskedPaths.mkString("[", ", ", "]") + " for table " + name.wire
    )
    built(r)(create(name, rowCount, maskedDigest, partitions))
  }
}

/** One entry of the pinned `nonIdentityFields` list: table-qualified field paths and the label that
  * says why they are not an identity (12 section 3.3).
  */
sealed abstract case class GraphExportNonIdentityField(paths: Vector[String], label: String)

object GraphExportNonIdentityField extends ValueCodec[GraphExportNonIdentityField] {
  val typeName = "GraphExportNonIdentityField"

  def create(
      paths: Vector[String],
      label: String
  ): Either[Vector[ValidationError], GraphExportNonIdentityField] =
    Validated.build[GraphExportNonIdentityField](new GraphExportNonIdentityField(paths, label) {})(
      validate
    )

  def validate(v: GraphExportNonIdentityField): Vector[ValidationError] = {
    val e = new Errors
    e.nonEmpty("paths", v.paths)
    e.tokens("paths", v.paths)
    e.distinct("paths", v.paths)
    e.text("label", v.label)
    e.result
  }

  /** The pinned list, in wire order. Labels are 12 section 3.3 verbatim without backticks. */
  val Pinned: Vector[GraphExportNonIdentityField] = Vector(
    new GraphExportNonIdentityField(
      Vector("works:authors[*].rawName", "works:authors[*].normalizedName"),
      "DBLP source text (homonym digits included) / its folding; provider assertion; " +
        "not an identity; no match decision"
    ) {},
    new GraphExportNonIdentityField(
      Vector("works:authors[*].sourceAuthorIds"),
      "DBLP-asserted ORCID from the orcid attribute; token check only; never a researcherId"
    ) {},
    new GraphExportNonIdentityField(
      Vector("works:authors[*].homonymSuffix"),
      "always null under dblp-slice-v1/v2; not parsed"
    ) {},
    new GraphExportNonIdentityField(
      Vector("authorships:researcherId", "authorships:resolution", "authorships:confidence"),
      "null, meaning \"not evaluated\""
    ) {},
    new GraphExportNonIdentityField(
      Vector(
        "works:authors[*].mentionId",
        "authorships:mentionId",
        "teams:mentionIds[*]",
        "pairs:mentionIdA",
        "pairs:mentionIdB"
      ),
      "one occurrence (workId, position, rawName); never a person ID"
    ) {}
  )

  protected def encodeFields(v: GraphExportNonIdentityField): Vector[(String, WireValue)] =
    Vector("paths" -> Enc.strings(v.paths), "label" -> Enc.str(v.label))

  protected def decodeFields(r: ObjReader): GraphExportNonIdentityField = {
    val paths = r.stringVector("paths")
    val label = r.string("label")
    r.finish()
    built(r)(create(paths, label))
  }
}

/** The run-invariant section, compared byte for byte across runs of the same input (12 section
  * 6.3). It holds no RunId, completion digest, path or clock value.
  *
  * Count identities checked here (14 B-15; 22 A-7): `workNodeCount` = works.rowCount =
  * teams.rowCount; `mentionNodeCount` = `authoredEdgeCount` = authorships.rowCount;
  * `mentionPairEdgeCount` = pairs.rowCount. `isolatedMentionCount` and `zeroAuthorWorkCount` obey
  * the count rule only: their identities are against upstream counters, which J09 checks.
  */
sealed abstract case class GraphExportContent(
    level: ExportLevel,
    source: SourceType,
    snapshot: String,
    evidenceClass: ExportEvidenceClass,
    upstreamPolicyVersion: String,
    exportPolicyVersion: String,
    tables: Vector[GraphExportTable],
    workNodeCount: Long,
    mentionNodeCount: Long,
    authoredEdgeCount: Long,
    mentionPairEdgeCount: Long,
    isolatedMentionCount: Long,
    zeroAuthorWorkCount: Long
) {

  /** The table of that name. Every valid content holds each table exactly once. */
  def table(name: ExportTable): GraphExportTable = tables.find(_.name == name).get
}

object GraphExportContent extends ValueCodec[GraphExportContent] {
  val typeName = "GraphExportContent"

  /** The explicit absence of match decisions in a mention-level export. */
  val MatchDecisionsNone: String = "NONE"

  def create(
      level: ExportLevel,
      source: SourceType,
      snapshot: String,
      evidenceClass: ExportEvidenceClass,
      upstreamPolicyVersion: String,
      exportPolicyVersion: String,
      tables: Vector[GraphExportTable],
      workNodeCount: Long,
      mentionNodeCount: Long,
      authoredEdgeCount: Long,
      mentionPairEdgeCount: Long,
      isolatedMentionCount: Long,
      zeroAuthorWorkCount: Long
  ): Either[Vector[ValidationError], GraphExportContent] =
    Validated.build[GraphExportContent](
      new GraphExportContent(
        level,
        source,
        snapshot,
        evidenceClass,
        upstreamPolicyVersion,
        exportPolicyVersion,
        tables,
        workNodeCount,
        mentionNodeCount,
        authoredEdgeCount,
        mentionPairEdgeCount,
        isolatedMentionCount,
        zeroAuthorWorkCount
      ) {}
    )(validate)

  def validate(v: GraphExportContent): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.level == null, "level", "must not be null")
    e.when(v.source != SourceType.Dblp, "source", "must be " + SourceType.Dblp.wire)
    e.token("snapshot", v.snapshot)
    e.when(v.evidenceClass == null, "evidenceClass", "must not be null")
    e.versionLabel("upstreamPolicyVersion", v.upstreamPolicyVersion)
    e.versionLabel("exportPolicyVersion", v.exportPolicyVersion)
    e.count("workNodeCount", v.workNodeCount)
    e.count("mentionNodeCount", v.mentionNodeCount)
    e.count("authoredEdgeCount", v.authoredEdgeCount)
    e.count("mentionPairEdgeCount", v.mentionPairEdgeCount)
    e.count("isolatedMentionCount", v.isolatedMentionCount)
    e.count("zeroAuthorWorkCount", v.zeroAuthorWorkCount)
    e.when(v.tables == null, "tables", "must not be null")
    if (v.tables != null) {
      if (v.tables.contains(null)) e.add("tables", "must not contain null elements")
      else if (v.tables.map(_.name) != ExportTable.values)
        e.add(
          "tables",
          "must be exactly " + ExportTable.values.map(_.wire).mkString("[", ", ", "]") +
            " in that order, got " + v.tables.map(_.name.wire).mkString("[", ", ", "]")
        )
      else {
        val works = v.table(ExportTable.Works)
        val teams = v.table(ExportTable.Teams)
        val authorships = v.table(ExportTable.Authorships)
        val pairs = v.table(ExportTable.Pairs)
        e.when(
          works.partitions != teams.partitions,
          "tables",
          "works and teams must list identical partitions"
        )
        val workLabels = works.partitions.map(_.value).toSet
        Vector(authorships, pairs).foreach { t =>
          val extra = t.partitions.map(_.value).filterNot(workLabels.contains)
          e.when(
            extra.nonEmpty,
            "tables",
            t.name.wire + " partitions must be a subset of works', but list " +
              extra.mkString("[", ", ", "]")
          )
        }
        e.when(
          v.workNodeCount != works.rowCount || v.workNodeCount != teams.rowCount,
          "workNodeCount",
          "must equal the works and teams rowCounts " + works.rowCount + " and " + teams.rowCount +
            ", got " + v.workNodeCount
        )
        e.when(
          v.mentionNodeCount != authorships.rowCount,
          "mentionNodeCount",
          "must equal the authorships rowCount " + authorships.rowCount + ", got " +
            v.mentionNodeCount
        )
        e.when(
          v.authoredEdgeCount != v.mentionNodeCount,
          "authoredEdgeCount",
          "must equal mentionNodeCount " + v.mentionNodeCount + ", got " + v.authoredEdgeCount
        )
        e.when(
          v.mentionPairEdgeCount != pairs.rowCount,
          "mentionPairEdgeCount",
          "must equal the pairs rowCount " + pairs.rowCount + ", got " + v.mentionPairEdgeCount
        )
      }
    }
    e.result
  }

  protected def encodeFields(v: GraphExportContent): Vector[(String, WireValue)] =
    Vector(
      "level" -> Enc.str(v.level.wire),
      "source" -> Enc.str(v.source.wire),
      "snapshot" -> Enc.str(v.snapshot),
      "evidenceClass" -> Enc.str(v.evidenceClass.wire),
      "matchDecisions" -> Enc.str(MatchDecisionsNone),
      "upstreamPolicyVersion" -> Enc.str(v.upstreamPolicyVersion),
      "exportPolicyVersion" -> Enc.str(v.exportPolicyVersion),
      "partitionColumn" -> Enc.str(GraphExportPartitions.Column),
      "nullPartitionValue" -> Enc.str(GraphExportPartitions.NullValue),
      "maskToken" -> Enc.str(GraphExportCanonical.MaskToken),
      "tables" -> Enc.array(v.tables)(t => GraphExportTable.toWire(t)),
      "workNodeCount" -> Enc.long(v.workNodeCount),
      "mentionNodeCount" -> Enc.long(v.mentionNodeCount),
      "authoredEdgeCount" -> Enc.long(v.authoredEdgeCount),
      "mentionPairEdgeCount" -> Enc.long(v.mentionPairEdgeCount),
      "isolatedMentionCount" -> Enc.long(v.isolatedMentionCount),
      "zeroAuthorWorkCount" -> Enc.long(v.zeroAuthorWorkCount),
      "nonIdentityFields" -> Enc.array(GraphExportNonIdentityField.Pinned)(f =>
        GraphExportNonIdentityField.toWire(f)
      )
    )

  private def pinnedString(r: ObjReader, key: String, expected: String): Unit =
    if (r.string(key) != expected)
      throw new DecodeFailure(Vector(ValidationError(r.at(key), "must be " + expected)))

  protected def decodeFields(r: ObjReader): GraphExportContent = {
    val level = r.enumValue("level", ExportLevel)
    val source = r.enumValue("source", SourceType)
    val snapshot = r.string("snapshot")
    val evidenceClass = r.enumValue("evidenceClass", ExportEvidenceClass)
    pinnedString(r, "matchDecisions", MatchDecisionsNone)
    val upstreamPolicyVersion = r.string("upstreamPolicyVersion")
    val exportPolicyVersion = r.string("exportPolicyVersion")
    pinnedString(r, "partitionColumn", GraphExportPartitions.Column)
    pinnedString(r, "nullPartitionValue", GraphExportPartitions.NullValue)
    pinnedString(r, "maskToken", GraphExportCanonical.MaskToken)
    val tables = r.recordVector("tables", GraphExportTable)
    val workNodeCount = r.long("workNodeCount")
    val mentionNodeCount = r.long("mentionNodeCount")
    val authoredEdgeCount = r.long("authoredEdgeCount")
    val mentionPairEdgeCount = r.long("mentionPairEdgeCount")
    val isolatedMentionCount = r.long("isolatedMentionCount")
    val zeroAuthorWorkCount = r.long("zeroAuthorWorkCount")
    val nonIdentityFields = r.recordVector("nonIdentityFields", GraphExportNonIdentityField)
    r.finish()
    if (nonIdentityFields != GraphExportNonIdentityField.Pinned)
      throw new DecodeFailure(
        Vector(ValidationError(r.at("nonIdentityFields"), "must equal the pinned list"))
      )
    built(r)(
      create(
        level,
        source,
        snapshot,
        evidenceClass,
        upstreamPolicyVersion,
        exportPolicyVersion,
        tables,
        workNodeCount,
        mentionNodeCount,
        authoredEdgeCount,
        mentionPairEdgeCount,
        isolatedMentionCount,
        zeroAuthorWorkCount
      )
    )
  }
}

/** The SHA-256 values of the three upstream `job-completion.json` files, keyed on the wire by job
  * name in pipeline order (J01, J07, J08). A fixed-field object, not a map.
  */
sealed abstract case class GraphExportJobCompletions(
    dblpExtractJob: String,
    publicationTeamJob: String,
    coauthorPairExpansionJob: String
)

object GraphExportJobCompletions extends ValueCodec[GraphExportJobCompletions] {
  val typeName = "GraphExportJobCompletions"

  val DblpExtractJobKey = "DblpExtractJob"
  val PublicationTeamJobKey = "PublicationTeamJob"
  val CoauthorPairExpansionJobKey = "CoauthorPairExpansionJob"

  def create(
      dblpExtractJob: String,
      publicationTeamJob: String,
      coauthorPairExpansionJob: String
  ): Either[Vector[ValidationError], GraphExportJobCompletions] =
    Validated.build[GraphExportJobCompletions](
      new GraphExportJobCompletions(dblpExtractJob, publicationTeamJob, coauthorPairExpansionJob) {}
    )(validate)

  def validate(v: GraphExportJobCompletions): Vector[ValidationError] = {
    val e = new Errors
    e.textHash(DblpExtractJobKey, v.dblpExtractJob)
    e.textHash(PublicationTeamJobKey, v.publicationTeamJob)
    e.textHash(CoauthorPairExpansionJobKey, v.coauthorPairExpansionJob)
    e.result
  }

  protected def encodeFields(v: GraphExportJobCompletions): Vector[(String, WireValue)] =
    Vector(
      DblpExtractJobKey -> Enc.str(v.dblpExtractJob),
      PublicationTeamJobKey -> Enc.str(v.publicationTeamJob),
      CoauthorPairExpansionJobKey -> Enc.str(v.coauthorPairExpansionJob)
    )

  protected def decodeFields(r: ObjReader): GraphExportJobCompletions = {
    val j01 = r.string(DblpExtractJobKey)
    val j07 = r.string(PublicationTeamJobKey)
    val j08 = r.string(CoauthorPairExpansionJobKey)
    r.finish()
    built(r)(create(j01, j07, j08))
  }
}

/** The one upstream DBLP pipeline run an export reads, bound by the SHA-256 of its control files.
  */
sealed abstract case class GraphExportUpstreamRun(
    runId: RunId,
    snapshot: String,
    runCompletionSha256: String,
    jobCompletionSha256s: GraphExportJobCompletions,
    runOutcomeSha256: String,
    runManifestSha256: String
)

object GraphExportUpstreamRun extends ValueCodec[GraphExportUpstreamRun] {
  val typeName = "GraphExportUpstreamRun"

  def create(
      runId: RunId,
      snapshot: String,
      runCompletionSha256: String,
      jobCompletionSha256s: GraphExportJobCompletions,
      runOutcomeSha256: String,
      runManifestSha256: String
  ): Either[Vector[ValidationError], GraphExportUpstreamRun] =
    Validated.build[GraphExportUpstreamRun](
      new GraphExportUpstreamRun(
        runId,
        snapshot,
        runCompletionSha256,
        jobCompletionSha256s,
        runOutcomeSha256,
        runManifestSha256
      ) {}
    )(validate)

  def validate(v: GraphExportUpstreamRun): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.runId == null, "runId", "must not be null")
    e.token("snapshot", v.snapshot)
    e.textHash("runCompletionSha256", v.runCompletionSha256)
    e.when(v.jobCompletionSha256s == null, "jobCompletionSha256s", "must not be null")
    e.textHash("runOutcomeSha256", v.runOutcomeSha256)
    e.textHash("runManifestSha256", v.runManifestSha256)
    e.result
  }

  protected def encodeFields(v: GraphExportUpstreamRun): Vector[(String, WireValue)] =
    Vector(
      "runId" -> Enc.str(v.runId.value),
      "snapshot" -> Enc.str(v.snapshot),
      "runCompletionSha256" -> Enc.str(v.runCompletionSha256),
      "jobCompletionSha256s" -> GraphExportJobCompletions.toWire(v.jobCompletionSha256s),
      "runOutcomeSha256" -> Enc.str(v.runOutcomeSha256),
      "runManifestSha256" -> Enc.str(v.runManifestSha256)
    )

  protected def decodeFields(r: ObjReader): GraphExportUpstreamRun = {
    val runId = r.id("runId", RunId)
    val snapshot = r.string("snapshot")
    val runCompletion = r.string("runCompletionSha256")
    val jobs = r.record("jobCompletionSha256s", GraphExportJobCompletions)
    val runOutcome = r.string("runOutcomeSha256")
    val runManifest = r.string("runManifestSha256")
    r.finish()
    built(r)(create(runId, snapshot, runCompletion, jobs, runOutcome, runManifest))
  }
}

/** One exported data file. `path` is relative to the export root and has exactly the form
  * `<table>/year=<label>/part-r-<5 digits>`, with `<table>` equal to `table`: never absolute, never
  * with a `..` segment or a backslash. `bytes` obeys the count rule.
  */
sealed abstract case class GraphExportFile(
    table: ExportTable,
    path: String,
    bytes: Long,
    sha256: String
) {

  /** The partition label in `path`. Meaningful for a validated file. */
  def partitionValue: String =
    path.split("/", -1)(1).substring(GraphExportPartitions.Column.length + 1)
}

object GraphExportFile extends ValueCodec[GraphExportFile] {
  val typeName = "GraphExportFile"

  private val PartPrefix = "part-r-"

  /** `part-r-` followed by exactly five ASCII digits. */
  def isPartFileName(name: String): Boolean =
    name != null && name.length == PartPrefix.length + 5 && name.startsWith(PartPrefix) &&
      name.substring(PartPrefix.length).forall(c => c >= '0' && c <= '9')

  /** None when `path` is a valid export file path of `table`, otherwise the reason. Total. */
  def pathProblem(table: ExportTable, path: String): Option[String] =
    if (path == null) Some("must not be null")
    else if (path.startsWith("/")) Some("must be relative to the export root, got " + path)
    else if (path.indexOf('\\') >= 0) Some("must not contain a backslash, got " + path)
    else {
      val segments = path.split("/", -1).toVector
      val yearPrefix = GraphExportPartitions.Column + "="
      if (segments.contains("..")) Some("must not contain a .. segment, got " + path)
      else if (
        segments.size != 3 || table == null || segments(0) != table.wire ||
        !segments(1).startsWith(yearPrefix) ||
        !GraphExportPartitions.isValidLabel(segments(1).substring(yearPrefix.length)) ||
        !isPartFileName(segments(2))
      )
        Some(
          "must be <table>/" + yearPrefix + "<label>/" + PartPrefix +
            "NNNNN with <table> equal to the entry's table, got " + path
        )
      else None
    }

  def create(
      table: ExportTable,
      path: String,
      bytes: Long,
      sha256: String
  ): Either[Vector[ValidationError], GraphExportFile] =
    Validated.build[GraphExportFile](new GraphExportFile(table, path, bytes, sha256) {})(validate)

  def validate(v: GraphExportFile): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.table == null, "table", "must not be null")
    pathProblem(v.table, v.path).foreach(m => e.add("path", m))
    e.count("bytes", v.bytes)
    e.textHash("sha256", v.sha256)
    e.result
  }

  protected def encodeFields(v: GraphExportFile): Vector[(String, WireValue)] =
    Vector(
      "table" -> Enc.str(v.table.wire),
      "path" -> Enc.str(v.path),
      "bytes" -> Enc.long(v.bytes),
      "sha256" -> Enc.str(v.sha256)
    )

  protected def decodeFields(r: ObjReader): GraphExportFile = {
    val table = r.enumValue("table", ExportTable)
    val path = r.string("path")
    val bytes = r.long("bytes")
    val sha256 = r.string("sha256")
    r.finish()
    built(r)(create(table, path, bytes, sha256))
  }
}

/** The run-variant section (the closed set of `08` B-3): who produced the export, from which
  * upstream run, and the listed files. `provenance` is provenance-v1 and must agree with the run
  * (checked by GraphExportManifest, which also sees `content.exportPolicyVersion`).
  */
sealed abstract case class GraphExportRun(
    exportRunId: RunId,
    producingCommit: String,
    upstream: GraphExportUpstreamRun,
    exportJobCompletionSha256: String,
    files: Vector[GraphExportFile],
    provenance: Provenance
)

object GraphExportRun extends ValueCodec[GraphExportRun] {
  val typeName = "GraphExportRun"

  /** 40 lowercase hex characters: a full Git commit ID. */
  def isCommit(s: String): Boolean = s != null && s.length == 40 && IdGrammar.isLowerHex(s, 0)

  def create(
      exportRunId: RunId,
      producingCommit: String,
      upstream: GraphExportUpstreamRun,
      exportJobCompletionSha256: String,
      files: Vector[GraphExportFile],
      provenance: Provenance
  ): Either[Vector[ValidationError], GraphExportRun] =
    Validated.build[GraphExportRun](
      new GraphExportRun(
        exportRunId,
        producingCommit,
        upstream,
        exportJobCompletionSha256,
        files,
        provenance
      ) {}
    )(validate)

  def validate(v: GraphExportRun): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.exportRunId == null, "exportRunId", "must not be null")
    e.when(
      !isCommit(v.producingCommit),
      "producingCommit",
      "must be 40 lowercase hex characters"
    )
    e.when(v.upstream == null, "upstream", "must not be null")
    e.textHash("exportJobCompletionSha256", v.exportJobCompletionSha256)
    e.when(v.files == null, "files", "must not be null")
    e.when(v.provenance == null, "provenance", "is required")
    if (v.files != null) {
      if (v.files.contains(null)) e.add("files", "must not contain null elements")
      else {
        val paths = v.files.map(_.path)
        val repeated = paths.diff(paths.distinct).distinct
        e.when(
          repeated.nonEmpty,
          "files",
          "every path is listed once; repeated: " + repeated.mkString("[", ", ", "]")
        )
      }
    }
    e.result
  }

  protected def encodeFields(v: GraphExportRun): Vector[(String, WireValue)] =
    Vector(
      "exportRunId" -> Enc.str(v.exportRunId.value),
      "producingCommit" -> Enc.str(v.producingCommit),
      "upstream" -> GraphExportUpstreamRun.toWire(v.upstream),
      "exportJobCompletionSha256" -> Enc.str(v.exportJobCompletionSha256),
      "files" -> Enc.array(v.files)(f => GraphExportFile.toWire(f)),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): GraphExportRun = {
    val exportRunId = r.id("exportRunId", RunId)
    val producingCommit = r.string("producingCommit")
    val upstream = r.record("upstream", GraphExportUpstreamRun)
    val exportJobCompletion = r.string("exportJobCompletionSha256")
    val files = r.recordVector("files", GraphExportFile)
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(exportRunId, producingCommit, upstream, exportJobCompletion, files, provenance)
    )
  }
}

/** `graph-export-manifest-v1`: the manifest of one J09 export, written to the export root as
  * `graph-export-manifest.json`. Decoding includes the full validator (17 section 2 M2): `read`
  * parses, decodes and validates, so a decoded manifest is always valid.
  *
  * Cross-section rules checked here: `run.upstream.snapshot` = `content.snapshot`; `run.provenance`
  * is exactly {producer GraphCandidateExportJob, sources [], sourcesPointer upstream-dblp-run,
  * runId = exportRunId, policyVersion = exportPolicyVersion, no model, prompt or text hash}; every
  * file lies under a partition its table lists, and every listed partition has at least one file.
  */
sealed abstract case class GraphExportManifest(content: GraphExportContent, run: GraphExportRun) {
  def schemaVersion: String = GraphExportManifest.schemaVersion
}

object GraphExportManifest extends WireCodec[GraphExportManifest] {
  val typeName = "GraphExportManifest"
  val schemaVersion = "graph-export-manifest-v1"

  /** The file name of the manifest at the export root. */
  val FileName = "graph-export-manifest.json"

  /** `run.provenance.producer`. */
  val Producer = "GraphCandidateExportJob"

  /** `run.provenance.sourcesPointer`: the sources are the upstream run named in `run.upstream`. */
  val SourcesPointer = "upstream-dblp-run"

  /** The only provenance a manifest accepts for this run and export policy. */
  def provenanceFor(
      exportRunId: RunId,
      exportPolicyVersion: String
  ): Either[Vector[ValidationError], Provenance] =
    Provenance.create(
      Producer,
      Vector.empty,
      Some(SourcesPointer),
      exportRunId,
      Some(exportPolicyVersion),
      None,
      None,
      None
    )

  def create(
      content: GraphExportContent,
      run: GraphExportRun
  ): Either[Vector[ValidationError], GraphExportManifest] =
    Validated.build[GraphExportManifest](new GraphExportManifest(content, run) {})(validate)

  def validate(v: GraphExportManifest): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.content == null, "content", "must not be null")
    e.when(v.run == null, "run", "must not be null")
    if (e.result.isEmpty) {
      val c = v.content
      val r = v.run
      e.when(
        r.upstream.snapshot != c.snapshot,
        "run.upstream.snapshot",
        "must equal content.snapshot " + c.snapshot + ", got " + r.upstream.snapshot
      )
      val p = r.provenance
      e.when(p.producer != Producer, "run.provenance.producer", "must be " + Producer)
      e.when(p.sources.nonEmpty, "run.provenance.sources", "must be empty")
      e.when(
        p.sourcesPointer != Some(SourcesPointer),
        "run.provenance.sourcesPointer",
        "must be " + SourcesPointer
      )
      e.when(
        p.runId != r.exportRunId,
        "run.provenance.runId",
        "must equal run.exportRunId " + r.exportRunId.value
      )
      e.when(
        p.policyVersion != Some(c.exportPolicyVersion),
        "run.provenance.policyVersion",
        "must equal content.exportPolicyVersion " + c.exportPolicyVersion
      )
      e.when(p.modelVersion.isDefined, "run.provenance.modelVersion", "must be null")
      e.when(p.promptVersion.isDefined, "run.provenance.promptVersion", "must be null")
      e.when(p.textHash.isDefined, "run.provenance.textHash", "must be null")

      val listed: Set[(ExportTable, String)] =
        c.tables.flatMap(t => t.partitions.map(part => (t.name, part.value))).toSet
      val covered = r.files.map(f => (f.table, f.partitionValue))
      r.files.zipWithIndex.foreach { case (f, i) =>
        e.when(
          !listed.contains((f.table, f.partitionValue)),
          "run.files[" + i + "].path",
          "lies under a partition that table " + f.table.wire + " does not list: " + f.path
        )
      }
      val uncovered = c.tables.flatMap(t =>
        t.partitions.map(_.value).filterNot(label => covered.contains((t.name, label))).map {
          label => t.name.wire + "/" + GraphExportPartitions.Column + "=" + label
        }
      )
      e.when(
        uncovered.nonEmpty,
        "run.files",
        "every listed partition needs a file; none for " + uncovered.mkString("[", ", ", "]")
      )
    }
    e.result
  }

  protected def encodeFields(v: GraphExportManifest): Vector[(String, WireValue)] =
    Vector(
      "content" -> GraphExportContent.toWire(v.content),
      "run" -> GraphExportRun.toWire(v.run)
    )

  protected def decodeFields(r: ObjReader): GraphExportManifest = {
    val content = r.record("content", GraphExportContent)
    val run = r.record("run", GraphExportRun)
    r.finish()
    built(r)(create(content, run))
  }
}

/** The registry of the Phase 4J graph-export records. It is separate from DomainContracts,
  * SourceAssertionContracts, ExactIdentifierContracts and CandidateContracts, which are unchanged.
  */
object GraphExportContracts {
  val records: Vector[WireCodec[_]] = Vector(GraphExportManifest)

  val schemaVersions: Vector[String] = records.map(_.schemaVersion)
}

/** The masked canonical content of one exported table and its digest (12 section 4.2, 14 B-4 and
  * B-10).
  *
  * Masking is strict tree replacement, never text substitution:
  *   1. decode the line with the table's row codec and require that it re-encodes to the same text
  *      (the line is canonical);
  *   2. parse it with `WireJson.parse`;
  *   3. resolve every path of the table's mask set; each terminal must be a string that parses as a
  *      RunId, otherwise Left. `a[*].rest` needs `a` to be an array; an empty array matches
  *      vacuously; every element must resolve `rest`;
  *   4. replace each terminal with the JSON string MASKED-RUN-ID, which is deliberately not a
  *      RunId;
  *   5. render with `WireJson.render`.
  *
  * Canonical table content: the masked lines sorted by unsigned UTF-8 bytes, each followed by LF,
  * duplicates kept. An empty table is the empty byte string. The digest is plain SHA-256 of those
  * bytes, written `sha256:` + 64 lowercase hex.
  */
object GraphExportCanonical {

  val MaskToken: String = "MASKED-RUN-ID"

  /** SHA-256 of the empty byte string: the digest of an empty table. */
  val EmptyContentDigest: String =
    "sha256:e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

  private def error(path: String, message: String): Vector[ValidationError] =
    Vector(ValidationError(path, message))

  private def canonicalRow[T](
      codec: WireCodec[T],
      tree: WireValue,
      line: String
  ): Either[Vector[ValidationError], Unit] =
    codec.decode(tree).flatMap { value =>
      if (codec.write(value) == line) Right(())
      else Left(error("$", "the line is not the canonical encoding of its " + codec.typeName))
    }

  private def child(at: String, key: String): String = if (at.isEmpty) key else at + "." + key

  private def walk(
      node: WireValue,
      steps: List[String],
      at: String
  ): Either[Vector[ValidationError], WireValue] =
    steps match {
      case Nil =>
        node match {
          case WString(s) if RunId.isValid(s) => Right(WString(MaskToken))
          case other                          =>
            Left(
              error(
                if (at.isEmpty) "$" else at,
                "a masked path must end at a RunId string, got " + (other match {
                  case WString(s) => "the string " + s
                  case _          => WireJson.describe(other)
                })
              )
            )
        }
      case step :: rest =>
        val isArray = step.endsWith("[*]")
        val key = if (isArray) step.substring(0, step.length - 3) else step
        node match {
          case WObject(fields) =>
            val i = fields.indexWhere(_._1 == key)
            if (i < 0) Left(error(child(at, key), "a masked path does not resolve"))
            else {
              val value = fields(i)._2
              val replaced: Either[Vector[ValidationError], WireValue] =
                if (!isArray) walk(value, rest, child(at, key))
                else
                  value match {
                    case WArray(items) =>
                      items.zipWithIndex
                        .foldLeft[Either[Vector[ValidationError], Vector[WireValue]]](
                          Right(Vector.empty)
                        ) { case (acc, (item, j)) =>
                          acc.flatMap(done =>
                            walk(item, rest, child(at, key) + "[" + j + "]").map(done :+ _)
                          )
                        }
                        .map(WArray(_))
                    case other =>
                      Left(
                        error(
                          child(at, key),
                          "a [*] path needs an array, got " + WireJson.describe(other)
                        )
                      )
                  }
              replaced.map(v => WObject(fields.updated(i, (key, v))))
            }
          case other =>
            Left(
              error(
                if (at.isEmpty) "$" else at,
                "a masked path needs an object, got " + WireJson.describe(other)
              )
            )
        }
    }

  /** Masks one exported row of `table`. Left when the line is not a canonical row of that table, or
    * when any path of the mask set does not resolve to a RunId string. Never throws.
    */
  def maskLine(table: ExportTable, line: String): Either[Vector[ValidationError], String] =
    if (table == null) Left(error("$", "table must not be null"))
    else if (line == null) Left(error("$", "line must not be null"))
    else
      for {
        tree <- WireJson.parse(line)
        _ <- canonicalRow(table.rowCodec, tree, line)
        masked <- table.maskedPaths.foldLeft[Either[Vector[ValidationError], WireValue]](
          Right(tree)
        ) { (acc, path) =>
          acc.flatMap(t => walk(t, path.split('.').toList, ""))
        }
      } yield WireJson.render(masked)

  /** The canonical content as lines: every row masked, then sorted by unsigned UTF-8 bytes, with
    * duplicates kept. Left names the index of the first row that cannot be masked.
    */
  def canonicalLines(
      table: ExportTable,
      lines: Iterable[String]
  ): Either[Vector[ValidationError], Vector[String]] = {
    val masked = Vector.newBuilder[(Array[Byte], String)]
    var failure: Option[Vector[ValidationError]] = None
    val it = if (lines == null) Iterator.empty else lines.iterator
    if (lines == null) failure = Some(error("$", "lines must not be null"))
    var index = 0
    while (failure.isEmpty && it.hasNext) {
      maskLine(table, it.next()) match {
        case Right(m) => masked += ((Utf8.encode(m), m))
        case Left(es) =>
          failure = Some(es.map(x => ValidationError("[" + index + "]." + x.path, x.message)))
      }
      index += 1
    }
    failure match {
      case Some(es) => Left(es)
      case None     =>
        Right(masked.result().sortWith((a, b) => compareBytes(a._1, b._1) < 0).map(_._2))
    }
  }

  /** The table's masked digest: `canonicalLines` streamed through a Builder. */
  def digest(table: ExportTable, lines: Iterable[String]): Either[Vector[ValidationError], String] =
    canonicalLines(table, lines).flatMap { sorted =>
      val b = newBuilder()
      sorted
        .foldLeft[Either[Vector[ValidationError], Unit]](Right(()))((acc, l) =>
          acc.flatMap(_ => b.add(l))
        )
        .flatMap(_ => b.result())
    }

  /** Unsigned lexicographic comparison of two byte arrays. */
  def compareBytes(x: Array[Byte], y: Array[Byte]): Int = {
    val n = math.min(x.length, y.length)
    var i = 0
    var result = 0
    while (result == 0 && i < n) {
      result = (x(i) & 0xff) - (y(i) & 0xff)
      i += 1
    }
    if (result != 0) result else x.length - y.length
  }

  def newBuilder(): Builder = new Builder

  /** A streaming digest of already-masked canonical lines (22 A-16). Lines must arrive in
    * non-decreasing unsigned UTF-8 order; an equal line is kept. A line out of order, a null line,
    * a line that is not well-formed Unicode and a line containing LF are refused, and a refused
    * builder stays refused: every later `add` and `result` is Left. Not thread-safe.
    */
  final class Builder private[GraphExportCanonical] () {
    private val sha = MessageDigest.getInstance("SHA-256")
    private var previous: Array[Byte] = null
    private var failure: Option[Vector[ValidationError]] = None
    private var lines = 0L
    private var bytes = 0L
    private var finished = false

    /** Lines accepted so far. */
    def lineCount: Long = lines

    /** Content bytes accepted so far, each line's LF included. */
    def byteCount: Long = bytes

    private def refuse(message: String): Either[Vector[ValidationError], Unit] = {
      val es = error("[" + lines + "]", message)
      failure = Some(es)
      Left(es)
    }

    def add(line: String): Either[Vector[ValidationError], Unit] =
      failure match {
        case Some(es) => Left(es)
        case None     =>
          if (finished) refuse("the builder has already produced its digest")
          else if (line == null) refuse("a line must not be null")
          else if (!Text.isWellFormed(line)) refuse("a line must be well-formed Unicode")
          else if (line.indexOf('\n') >= 0) refuse("a line must not contain LF")
          else {
            val encoded = Utf8.encode(line)
            if (previous != null && compareBytes(previous, encoded) > 0)
              refuse("lines must be in non-decreasing unsigned UTF-8 order")
            else {
              sha.update(encoded)
              sha.update('\n'.toByte)
              previous = encoded
              lines += 1
              bytes += encoded.length.toLong + 1L
              Right(())
            }
          }
      }

    /** The digest of every accepted line, `sha256:` + 64 lowercase hex. Ends the builder. */
    def result(): Either[Vector[ValidationError], String] =
      failure match {
        case Some(es) => Left(es)
        case None     =>
          if (finished) Left(error("$", "the builder has already produced its digest"))
          else {
            finished = true
            Right("sha256:" + IdHash.hex(sha.digest()))
          }
      }
  }
}
