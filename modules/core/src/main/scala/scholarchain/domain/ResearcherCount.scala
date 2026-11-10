package scholarchain.domain

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// `researcher-count-v1` (policy `researcher-resolution-v1`, DRAFT, sections 7.1 to 7.3; Appendix
// A.5; record 239 D-5). One record per run. Every table value, in the header and in every row, is a
// JSON string whose decoded text is one of the forms of section 7.3; the codec checks structure and
// forms only, and every sum and value stays with the invariants. Member names and order are this
// contract's own. Shared source for core and core212.

/** The forms of a table value (policy section 7.3, "Byte forms of the table values"). */
object CountText {

  val NotApplicable: String = "N/A"
  val NotRecorded: String = "NOT_RECORDED"

  /** An ASCII decimal integer with no sign, no leading zero (0 is `0`) and no separator. */
  def isCount(s: String): Boolean =
    s != null && s.nonEmpty && s.forall(c => c >= '0' && c <= '9') &&
      (s.length == 1 || s.charAt(0) != '0')

  /** `<numerator>/<denominator>`, unreduced, with a non-zero denominator. */
  def isRatio(s: String): Boolean =
    s != null && {
      val i = s.indexOf('/')
      i > 0 && isCount(s.substring(0, i)) && isCount(s.substring(i + 1)) && s.substring(
        i + 1
      ) != "0"
    }

  /** `N/A (<numerator>/0)`: a ratio with a zero denominator. */
  def isZeroDenominator(s: String): Boolean =
    s != null && s.startsWith("N/A (") && s.endsWith("/0)") &&
      isCount(s.substring("N/A (".length, s.length - "/0)".length))

  /** Any value form of the table. */
  def isCell(s: String): Boolean =
    isCount(s) || s == NotApplicable || s == NotRecorded || isRatio(s) || isZeroDenominator(s)

  /** A header-only counter: its digits, or NOT_RECORDED (section 7.1). */
  def isCounter(s: String): Boolean = isCount(s) || s == NotRecorded

  /** The written form of a ratio (section 7.3). */
  def ratio(numerator: Long, denominator: Long): String =
    if (denominator == 0L) "N/A (" + numerator.toString + "/0)"
    else numerator.toString + "/" + denominator.toString
}

/** The five upstream roles of a resolution run, sorted under UnsignedUtf8, each with the label
  * members of its role (policy section 7.6, `upstreams`; reused by the count header).
  */
sealed abstract class ResolutionUpstreamRole(val wire: String, val labelMembers: Vector[String])
    extends WireEnum

object ResolutionUpstreamRole
    extends WireEnumCompanion[ResolutionUpstreamRole]("ResolutionUpstreamRole") {
  case object Candidate
      extends ResolutionUpstreamRole(
        "CANDIDATE",
        Vector("blockingPolicyVersion", "featureSetVersion")
      )
  case object DblpExtract extends ResolutionUpstreamRole("DBLP_EXTRACT", Vector("policyVersion"))
  case object Decision extends ResolutionUpstreamRole("DECISION", Vector("decisionPolicyVersion"))
  case object Identifier extends ResolutionUpstreamRole("IDENTIFIER", Vector("policyVersion"))
  case object SourceNormalize
      extends ResolutionUpstreamRole("SOURCE_NORMALIZE", Vector("policyVersion"))

  val values: Vector[ResolutionUpstreamRole] =
    Vector(Candidate, DblpExtract, Decision, Identifier, SourceNormalize)
}

/** One `{token, value}` entry of a breakdown or of the header counters. */
final case class CountEntry(token: String, value: String)

/** One histogram entry: a member count and the number of researchers with it. */
final case class HistogramEntry(memberCount: String, researchers: String)

/** One upstream of the header: its role, RunId, completion SHA-256, evidence class and the labels
  * of its role, in the order of `role.labelMembers`, copied verbatim.
  */
final case class CountUpstream(
    role: ResolutionUpstreamRole,
    runId: String,
    completionSha256: String,
    evidenceClass: String,
    labels: Vector[String]
)

/** The header of the table (policy section 7.1). The fixed statements of sections 7.1 and 13 are
  * not members (record 239 D-5 (2)).
  */
final case class CountHeader(
    dblpSnapshot: String,
    openalexSnapshot: String,
    upstreams: Vector[CountUpstream],
    resolutionRunId: String,
    resolutionPolicyVersion: String,
    policySha256: String,
    resolutionEvidenceClass: String,
    options: Vector[String],
    maxClusterMembers: String,
    counters: Vector[CountEntry]
)

/** One row, `DBLP`, `OPENALEX` or `ALL` (policy section 7.2), with every column of section 7.3. A
  * value the row does not state is `N/A`, present and never absent. `cells` holds exactly the
  * scalar columns of `ResearcherCount.ScalarColumns`.
  */
final case class CountRow(
    row: String,
    cells: Map[String, String],
    conflictByReason: Vector[CountEntry],
    conflictByCheck: Vector[CountEntry],
    unresolvedByReason: Vector[CountEntry],
    uncoveredByReason: Vector[CountEntry],
    histogram: Vector[HistogramEntry]
)

/** One `researcher-count-v1` record: the header, the three rows and the provenance. */
sealed abstract case class ResearcherCount(
    header: CountHeader,
    rows: Vector[CountRow],
    provenance: Provenance
) {
  def schemaVersion: String = ResearcherCount.schemaVersion
}

object ResearcherCount extends WireCodec[ResearcherCount] {
  val typeName = "ResearcherCount"
  val schemaVersion = "researcher-count-v1"

  val RowNames: Vector[String] = Vector("DBLP", "OPENALEX", "ALL")

  val Options: Vector[String] = Vector("E5-A", "E6.1-A", "E6.2-A", "E7-B")

  val CounterTokens: Vector[String] =
    Vector("NOT_NORMALIZED_ORCID", "NOT_NORMALIZED_OPENALEX_AUTHOR", "PARTNERS_WITH_WITHHELD")

  val ConflictByReasonTokens: Vector[String] = ResolutionOutputs.ConflictReasons
  val ConflictByCheckTokens: Vector[String] = ContradictionCheck.values.map(_.wire)
  val UnresolvedByReasonTokens: Vector[String] = ResolutionOutputs.UnresolvedReasons
  val UncoveredByReasonTokens: Vector[String] =
    Vector("NO_CROSS_SOURCE_PARTNER", "OVER_CAP", "ALL_PARTNERS_WITHHELD")

  private val Breakdown1 = "mentionsConflictByReason"
  private val Breakdown2 = "mentionsConflictByCheck"
  private val Breakdown3 = "mentionsUnresolvedByReason"
  private val Breakdown4 = "mentionsUncoveredByReason"
  private val Histogram = "clusterSizeHistogram"

  /** Every member of a row after `row`, in wire order. */
  val RowLayout: Vector[String] = Vector(
    "mentions",
    "mentionsSeen",
    "mentionsWithPublishedCandidate",
    "mentionsMapped",
    "mentionsConflict",
    Breakdown1,
    Breakdown2,
    "mentionsUnresolved",
    Breakdown3,
    "mentionsCoveredAllRejected",
    "mentionsUncovered",
    Breakdown4,
    "distinctResolvedResearchers",
    Histogram,
    "maxClusterSize",
    "componentsMinted",
    "componentsBlocked",
    "componentsUnanchored",
    "componentsWithInternalUnresolved",
    "duplicateDecisionsCollapsed",
    "duplicateDecisionsDisagreeing",
    "componentsWithSingleAssertedOrcid",
    "orcidsSplitAcrossResearchers",
    "candidateCoverage",
    "resolutionCoverage",
    "unresolvedRate",
    "notMappedRate"
  )

  /** The single-value columns: every member of `RowLayout` but the breakdowns and the histogram. */
  val ScalarColumns: Vector[String] =
    RowLayout.filterNot(Set(Breakdown1, Breakdown2, Breakdown3, Breakdown4, Histogram))

  def create(
      header: CountHeader,
      rows: Vector[CountRow],
      provenance: Provenance
  ): Either[Vector[ValidationError], ResearcherCount] =
    Validated.build[ResearcherCount](new ResearcherCount(header, rows, provenance) {})(validate)

  private def wellFormed(e: Errors, path: String, s: String): Unit =
    if (s == null) e.add(path, "must not be null")
    else if (!Text.isWellFormed(s)) e.add(path, "contains an unpaired surrogate")

  private def entries(
      e: Errors,
      path: String,
      values: Vector[CountEntry],
      tokens: Vector[String],
      form: String => Boolean
  ): Unit =
    if (values == null || values.contains(null)) e.add(path, "must not hold null")
    else {
      e.when(
        values.map(_.token) != tokens,
        path,
        "must list exactly the entries " + tokens.mkString("[", ", ", "]") + " in that order"
      )
      values.zipWithIndex.foreach { case (x, i) =>
        e.when(!form(x.value), path + "[" + i + "].value", "is not a value form of section 7.3")
      }
    }

  private def checkHeader(e: Errors, h: CountHeader): Unit =
    if (h == null) e.add("header", "must not be null")
    else {
      e.token("header.dblpSnapshot", h.dblpSnapshot)
      e.token("header.openalexSnapshot", h.openalexSnapshot)
      if (h.upstreams == null || h.upstreams.contains(null))
        e.add("header.upstreams", "must not hold null")
      else {
        e.when(
          h.upstreams.map(_.role) != ResolutionUpstreamRole.values,
          "header.upstreams",
          "must list exactly the five roles, sorted: " +
            ResolutionUpstreamRole.values.map(_.wire).mkString(", ")
        )
        h.upstreams.zipWithIndex.foreach { case (u, i) =>
          val at = "header.upstreams[" + i + "]"
          e.when(!RunId.isValid(u.runId), at + ".runId", "must be a RunId")
          e.textHash(at + ".completionSha256", u.completionSha256)
          e.token(at + ".evidenceClass", u.evidenceClass)
          if (u.role != null && u.labels != null) {
            e.when(
              u.labels.size != u.role.labelMembers.size,
              at,
              "must carry exactly the labels " + u.role.labelMembers.mkString(", ")
            )
            u.labels.zip(u.role.labelMembers).foreach { case (l, m) => e.token(at + "." + m, l) }
          } else e.add(at, "must name a role and its labels")
        }
      }
      e.when(!RunId.isValid(h.resolutionRunId), "header.resolution.runId", "must be a RunId")
      e.versionLabel("header.resolution.policyVersion", h.resolutionPolicyVersion)
      e.textHash("header.resolution.policySha256", h.policySha256)
      e.token("header.resolution.evidenceClass", h.resolutionEvidenceClass)
      if (h.options == null) e.add("header.options", "must not be null")
      else {
        e.when(h.options.size != 4, "header.options", "must hold the four option IDs")
        e.tokens("header.options", h.options)
      }
      e.when(!CountText.isCount(h.maxClusterMembers), "header.maxClusterMembers", "must be a count")
      entries(e, "header.counters", h.counters, CounterTokens, CountText.isCounter)
    }

  private def checkRow(e: Errors, at: String, r: CountRow): Unit =
    if (r == null) e.add(at, "must not be null")
    else {
      wellFormed(e, at + ".row", r.row)
      if (r.cells == null) e.add(at, "cells must not be null")
      else {
        e.when(
          r.cells.keySet != ScalarColumns.toSet,
          at,
          "must carry exactly the columns of section 7.3"
        )
        ScalarColumns.foreach { c =>
          r.cells.get(c).foreach { s =>
            e.when(!CountText.isCell(s), at + "." + c, "is not a value form of section 7.3")
          }
        }
      }
      entries(
        e,
        at + "." + Breakdown1,
        r.conflictByReason,
        ConflictByReasonTokens,
        CountText.isCell
      )
      entries(e, at + "." + Breakdown2, r.conflictByCheck, ConflictByCheckTokens, CountText.isCell)
      entries(
        e,
        at + "." + Breakdown3,
        r.unresolvedByReason,
        UnresolvedByReasonTokens,
        CountText.isCell
      )
      entries(
        e,
        at + "." + Breakdown4,
        r.uncoveredByReason,
        UncoveredByReasonTokens,
        CountText.isCell
      )
      if (r.histogram == null || r.histogram.contains(null))
        e.add(at + "." + Histogram, "must not hold null")
      else {
        r.histogram.zipWithIndex.foreach { case (h, i) =>
          val p = at + "." + Histogram + "[" + i + "]"
          e.when(!CountText.isCount(h.memberCount), p + ".memberCount", "must be a count")
          e.when(!CountText.isCount(h.researchers), p + ".researchers", "must be a count")
        }
        if (r.histogram.forall(h => CountText.isCount(h.memberCount))) {
          val counts = r.histogram.map(h => BigInt(h.memberCount))
          e.when(
            counts.zip(counts.drop(1)).exists { case (a, b) => a >= b },
            at + "." + Histogram,
            "must list member counts in strictly ascending order"
          )
        }
      }
    }

  def validate(v: ResearcherCount): Vector[ValidationError] = {
    val e = new Errors
    checkHeader(e, v.header)
    if (v.rows == null || v.rows.contains(null)) e.add("rows", "must not hold null")
    else {
      e.when(v.rows.map(_.row) != RowNames, "rows", "must be exactly DBLP, OPENALEX and ALL")
      v.rows.zipWithIndex.foreach { case (r, i) => checkRow(e, "rows[" + i + "]", r) }
    }
    e.when(v.provenance == null, "provenance", "is required")
    e.result
  }

  private def entriesWire(values: Vector[CountEntry]): WireValue =
    Enc.array(values)(x => Enc.obj("token" -> Enc.str(x.token), "value" -> Enc.str(x.value)))

  private def upstreamWire(u: CountUpstream): WireValue =
    WireValue.WObject(
      Vector(
        "role" -> Enc.str(u.role.wire),
        "runId" -> Enc.str(u.runId),
        "completionSha256" -> Enc.str(u.completionSha256),
        "evidenceClass" -> Enc.str(u.evidenceClass)
      ) ++ u.role.labelMembers.zip(u.labels).map { case (m, l) => m -> Enc.str(l) }
    )

  private def headerWire(h: CountHeader): WireValue =
    Enc.obj(
      "dblpSnapshot" -> Enc.str(h.dblpSnapshot),
      "openalexSnapshot" -> Enc.str(h.openalexSnapshot),
      "upstreams" -> Enc.array(h.upstreams)(upstreamWire),
      "resolution" -> Enc.obj(
        "runId" -> Enc.str(h.resolutionRunId),
        "policyVersion" -> Enc.str(h.resolutionPolicyVersion),
        "policySha256" -> Enc.str(h.policySha256),
        "evidenceClass" -> Enc.str(h.resolutionEvidenceClass)
      ),
      "options" -> Enc.strings(h.options),
      "maxClusterMembers" -> Enc.str(h.maxClusterMembers),
      "counters" -> entriesWire(h.counters)
    )

  private def rowWire(r: CountRow): WireValue =
    WireValue.WObject(("row" -> Enc.str(r.row)) +: RowLayout.map { c =>
      c -> (c match {
        case Breakdown1 => entriesWire(r.conflictByReason)
        case Breakdown2 => entriesWire(r.conflictByCheck)
        case Breakdown3 => entriesWire(r.unresolvedByReason)
        case Breakdown4 => entriesWire(r.uncoveredByReason)
        case Histogram  =>
          Enc.array(r.histogram)(h =>
            Enc.obj(
              "memberCount" -> Enc.str(h.memberCount),
              "researchers" -> Enc.str(h.researchers)
            )
          )
        case scalar => Enc.str(r.cells(scalar))
      })
    })

  protected def encodeFields(v: ResearcherCount): Vector[(String, WireValue)] =
    Vector(
      "header" -> headerWire(v.header),
      "rows" -> Enc.array(v.rows)(rowWire),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  // Decoding: plain structural readers. Validation is the record's.

  private object EntryCodec extends ValueCodec[CountEntry] {
    val typeName = "CountEntry"
    protected def encodeFields(v: CountEntry): Vector[(String, WireValue)] = Vector.empty
    protected def decodeFields(r: ObjReader): CountEntry = {
      val token = r.string("token")
      val value = r.string("value")
      r.finish()
      CountEntry(token, value)
    }
  }

  private object HistogramCodec extends ValueCodec[HistogramEntry] {
    val typeName = "HistogramEntry"
    protected def encodeFields(v: HistogramEntry): Vector[(String, WireValue)] = Vector.empty
    protected def decodeFields(r: ObjReader): HistogramEntry = {
      val m = r.string("memberCount")
      val n = r.string("researchers")
      r.finish()
      HistogramEntry(m, n)
    }
  }

  private object UpstreamCodec extends ValueCodec[CountUpstream] {
    val typeName = "CountUpstream"
    protected def encodeFields(v: CountUpstream): Vector[(String, WireValue)] = Vector.empty
    protected def decodeFields(r: ObjReader): CountUpstream = {
      val role = r.enumValue("role", ResolutionUpstreamRole)
      val runId = r.string("runId")
      val sha = r.string("completionSha256")
      val evidence = r.string("evidenceClass")
      val labels = role.labelMembers.map(m => r.string(m))
      r.finish()
      CountUpstream(role, runId, sha, evidence, labels)
    }
  }

  private object ResolutionHeaderCodec extends ValueCodec[(String, String, String, String)] {
    val typeName = "CountResolution"
    protected def encodeFields(v: (String, String, String, String)): Vector[(String, WireValue)] =
      Vector.empty
    protected def decodeFields(r: ObjReader): (String, String, String, String) = {
      val runId = r.string("runId")
      val policy = r.string("policyVersion")
      val sha = r.string("policySha256")
      val evidence = r.string("evidenceClass")
      r.finish()
      (runId, policy, sha, evidence)
    }
  }

  private object HeaderCodec extends ValueCodec[CountHeader] {
    val typeName = "CountHeader"
    protected def encodeFields(v: CountHeader): Vector[(String, WireValue)] = Vector.empty
    protected def decodeFields(r: ObjReader): CountHeader = {
      val dblp = r.string("dblpSnapshot")
      val openalex = r.string("openalexSnapshot")
      val upstreams = r.recordVector("upstreams", UpstreamCodec)
      val resolution = r.record("resolution", ResolutionHeaderCodec)
      val options = r.stringVector("options")
      val max = r.string("maxClusterMembers")
      val counters = r.recordVector("counters", EntryCodec)
      r.finish()
      CountHeader(
        dblp,
        openalex,
        upstreams,
        resolution._1,
        resolution._2,
        resolution._3,
        resolution._4,
        options,
        max,
        counters
      )
    }
  }

  private object RowCodec extends ValueCodec[CountRow] {
    val typeName = "CountRow"
    protected def encodeFields(v: CountRow): Vector[(String, WireValue)] = Vector.empty
    protected def decodeFields(r: ObjReader): CountRow = {
      val row = r.string("row")
      val cells = ScalarColumns.map(c => c -> r.string(c)).toMap
      val b1 = r.recordVector(Breakdown1, EntryCodec)
      val b2 = r.recordVector(Breakdown2, EntryCodec)
      val b3 = r.recordVector(Breakdown3, EntryCodec)
      val b4 = r.recordVector(Breakdown4, EntryCodec)
      val histogram = r.recordVector(Histogram, HistogramCodec)
      r.finish()
      CountRow(row, cells, b1, b2, b3, b4, histogram)
    }
  }

  protected def decodeFields(r: ObjReader): ResearcherCount = {
    val header = r.record("header", HeaderCodec)
    val rows = r.recordVector("rows", RowCodec)
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(create(header, rows, provenance))
  }

  /** One artifact line: strict UTF-8 and the canonical encoding (see `ResolutionWire`). */
  def readLine(line: Array[Byte]): Either[Vector[ValidationError], ResearcherCount] =
    ResolutionWire.decodeLine(this, line)
}
