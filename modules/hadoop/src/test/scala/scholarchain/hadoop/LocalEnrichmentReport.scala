package scholarchain.hadoop

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.{CharacterCodingException, CodingErrorAction, StandardCharsets}
import java.nio.file.{Files, Path, Paths, StandardOpenOption}

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.fs.{FileSystem, Path => HadoopPath}

import scholarchain.domain.{
  Enc,
  ExactIdentifierConflict,
  ExactIdentifierGroup,
  ExactIdentifierObservation,
  IdHash,
  IdentifierNamespace,
  RunId,
  SourceIdentifierNormalization,
  SourceType,
  TextNormalization,
  WireJson,
  WireValue,
  WorkRecord
}

// Phase 4H H4 (option C, H-5): the measurement of what Crossref adds to DBLP on the existing
// cohort, under policy `dblp-crossref-field-comparison-v1`
// (modules/entity-resolution/policy/dblp-crossref-field-comparison-v1.md, pinned by SHA-256 below).
// Test classpath only. Measurement only: no class is a score, a match, a merge or identity (S1, S2).
// The pure rules are in EnrichmentPolicy, over plain facts; EnrichmentInputs reads two committed
// identifier runs through their gates and re-hashes every file it parses; LocalEnrichmentReport
// renders the report (IDs, classes, non-text scalars and hashes only, policy §9 and H-7).

/** One `work-v1` line, as the policy reads it (§2.2). `normalizedTitle` is an Option only so the
  * DEFENSIVE refusal R-7 can be exercised: a gated `work-v1` line always has one.
  */
final case class EnrichmentWork(
    workId: String,
    normalizedTitle: Option[String],
    year: Option[Int],
    venueId: Option[String],
    recordType: Option[String],
    authorCount: Int,
    mentionIds: Vector[String]
)

/** One J03 observation, as the policy reads it. Wire strings, so any value can be represented. */
final case class EnrichmentObservation(
    namespace: String,
    normalizedValue: String,
    subjectKind: String,
    subjectId: String,
    sourceType: String
)

/** One member of a J04 group: its source type and subject. */
final case class EnrichmentMember(sourceType: String, subjectId: String)

/** One J04 group, as the policy reads it. */
final case class EnrichmentGroup(
    groupId: String,
    namespace: String,
    normalizedValue: String,
    subjectKind: String,
    oversize: Boolean,
    members: Vector[EnrichmentMember]
)

/** One J04 conflict, as the policy reads it. */
final case class EnrichmentConflict(
    conflictId: String,
    kind: String,
    namespace: String,
    sourceType: String,
    oversize: Boolean,
    subjectIds: Vector[String],
    normalizedValue: Option[String],
    normalizedValues: Vector[String]
)

/** One upstream of an identifier run, as its completion records it. */
final case class EnrichmentUpstream(
    role: String,
    source: String,
    runId: String,
    snapshot: String,
    runDir: String,
    runCompletionSha256: String,
    jobCompletionSha256: String,
    runOutcomeSha256: String,
    policyVersion: String,
    evidenceClass: String
)

/** One identifier run's facts: its upstream records and the gated lines the policy reads. */
final case class EnrichmentRun(
    name: String,
    identifierRunId: String,
    identifierSnapshot: String,
    identifierEvidenceClass: String,
    completionSha256: String,
    dblpUpstream: EnrichmentUpstream,
    sourceUpstream: EnrichmentUpstream,
    dblpWorks: Vector[EnrichmentWork],
    crossrefWorks: Vector[EnrichmentWork],
    observations: Vector[EnrichmentObservation],
    groups: Vector[EnrichmentGroup],
    conflicts: Vector[EnrichmentConflict]
)

/** A refusal rule of policy §3 that holds, with the identifiers that show it. Details hold IDs,
  * line numbers and rule text only, never input text (§9).
  */
final case class EnrichmentRefusal(rule: String, details: Vector[String])

/** One J1 work's classification, with its evidence (§4.5) and the compared values that §9 allows:
  * years, record types, author counts, venue presence, and titles and ORCIDs as SHA-256 hex.
  */
final case class EnrichmentWorkResult(
    workId: String,
    run: String,
    identifierRunId: String,
    groupId: String,
    crossrefWorkId: String,
    classes: Map[String, Vector[String]],
    dblp: EnrichmentWork,
    crossref: EnrichmentWork,
    dblpOrcids: Vector[String],
    crossrefOrcids: Vector[String]
)

/** The figures of policy §7, before rendering. Every list is sorted. */
final case class EnrichmentMeasurement(
    b: Vector[String],
    runOfWork: Map[String, String],
    q: Vector[String],
    partition: Vector[(String, Vector[String])],
    j5Dois: Vector[(String, Vector[String])],
    j5Conflicts: Vector[(String, String, String)],
    works: Vector[EnrichmentWorkResult],
    orcidGroups: Vector[(String, String, String, Vector[String], Vector[String])],
    orcidConflicts: Vector[(String, String, String)]
)

/** The rules of policy `dblp-crossref-field-comparison-v1`, over facts. Pure: no file, no clock.
  */
object EnrichmentPolicy {

  val Label = "dblp-crossref-field-comparison-v1"
  val PolicyPath = "modules/entity-resolution/policy/dblp-crossref-field-comparison-v1.md"
  val PolicySha256 = "0ae20590c60e9ede23252ff84f83315d276b1a0aa7f86e8ba900c09ee0fa0421"

  val Dblp = "DBLP"
  val Crossref = "CROSSREF"
  val Doi = "doi"
  val Orcid = "orcid"
  val Work = "WORK"
  val Mention = "MENTION"

  val New = "NEW"
  val Repeated = "REPEATED"
  val Conflicting = "CONFLICTING"
  val DblpOnly = "DBLP_ONLY"
  val BothAbsent = "BOTH_ABSENT"
  val NotComparable = "NOT_COMPARABLE"
  val RepeatedExact = "REPEATED_EXACT"
  val RepeatedAfterFold = "REPEATED_AFTER_FOLD"

  /** The six classes of §5.2, in its order. */
  val Classes: Vector[String] =
    Vector(New, Repeated, Conflicting, DblpOnly, BothAbsent, NotComparable)

  /** The fields of §5.1, in its order. */
  val Fields: Vector[String] =
    Vector("year", "title", "venue", "recordType", "authorCount", "orcidSet")
  val ScalarFields: Vector[String] = Fields.filter(_ != "orcidSet")

  /** F_total (§7.2): venue is excluded. */
  val FTotal: Vector[String] = Vector("year", "title", "recordType", "authorCount", "orcidSet")
  val FWithVenue: Vector[String] = FTotal :+ "venue"

  /** The parts of §4.4, in first-match order. */
  val J5Excluded = "J5_EXCLUDED"
  val NotQueried = "NOT_QUERIED"
  val QueriedNoCrossrefGroup = "QUERIED_NO_CROSSREF_GROUP"
  val J1 = "J1"
  val Parts: Vector[String] = Vector(J5Excluded, NotQueried, QueriedNoCrossrefGroup, J1)

  /** The profile buckets of §7.3 (FC-9), in first-match order. */
  val Buckets: Vector[String] = Vector(Conflicting, New, Repeated, "NONE")

  private val FullStop = 0x002e

  /** `titleKey` (§5.3): one final U+002E removed if present, then every trailing code point of the
    * whitespace set W (`TextNormalization.isWhitespace`). Nothing else changes.
    */
  def titleKey(x: String): String = {
    var end = x.length
    if (end > 0 && x.codePointBefore(end) == FullStop) end -= Character.charCount(FullStop)
    var trimming = true
    while (trimming && end > 0) {
      val cp = x.codePointBefore(end)
      if (TextNormalization.isWhitespace(cp)) end -= Character.charCount(cp)
      else trimming = false
    }
    x.substring(0, end)
  }

  /** The title rule (§5.3), on two present values, first match wins. */
  def titleClass(dblp: String, crossref: String): String =
    if (dblp == crossref) RepeatedExact
    else if (titleKey(dblp) == titleKey(crossref)) RepeatedAfterFold
    else Conflicting

  private val TypeColumns =
    Vector("journal-article", "proceedings-article", "book-chapter", "book", "reference-book")

  private val TypeRows: Map[String, Vector[String]] = Map(
    "article" -> Vector(Repeated, NotComparable, NotComparable, Conflicting, Conflicting),
    "inproceedings" -> Vector(NotComparable, Repeated, NotComparable, Conflicting, Conflicting),
    "incollection" -> Vector(NotComparable, NotComparable, Repeated, Conflicting, Conflicting),
    "book" -> Vector(Conflicting, Conflicting, NotComparable, Repeated, Repeated),
    "proceedings" -> Vector(Conflicting, Conflicting, NotComparable, NotComparable, NotComparable),
    "phdthesis" -> Vector(Conflicting, Conflicting, NotComparable, NotComparable, NotComparable)
  )

  /** The `recordType` table (§5.5), exact code point equality (FC-8). Unlisted values are NC. */
  def recordTypeClass(dblp: String, crossref: String): String =
    (TypeRows.get(dblp), TypeColumns.indexOf(crossref)) match {
      case (Some(row), column) if column >= 0 => row(column)
      case _                                  => NotComparable
    }

  /** The class from presence alone, or the rule when both sides are present (§5.2, §5.3). */
  private def presence[A](d: Option[A], c: Option[A])(rule: (A, A) => String): String =
    (d, c) match {
      case (None, None)       => BothAbsent
      case (None, Some(_))    => New
      case (Some(_), None)    => DblpOnly
      case (Some(x), Some(y)) => rule(x, y)
    }

  private def equality[A](x: A, y: A): String = if (x == y) Repeated else Conflicting

  /** The class of each scalar field, and the class set of `orcidSet` (§5.3, §5.6). */
  def classify(
      dblp: EnrichmentWork,
      crossref: EnrichmentWork,
      d: Set[String],
      c: Set[String]
  ): Map[String, Vector[String]] = {
    def positive(n: Int): Option[Int] = if (n > 0) Some(n) else None
    val orcid =
      if (d.isEmpty && c.isEmpty) Vector(BothAbsent)
      else
        Vector(
          Option.when((d intersect c).nonEmpty)(Repeated),
          Option.when((c diff d).nonEmpty)(New),
          Option.when((d diff c).nonEmpty)(DblpOnly)
        ).flatten
    Map(
      "year" -> Vector(presence(dblp.year, crossref.year)(equality)),
      "title" -> Vector(presence(dblp.normalizedTitle, crossref.normalizedTitle)(titleClass)),
      "venue" -> Vector(presence(dblp.venueId, crossref.venueId)((_, _) => NotComparable)),
      "recordType" -> Vector(presence(dblp.recordType, crossref.recordType)(recordTypeClass)),
      "authorCount" ->
        Vector(presence(positive(dblp.authorCount), positive(crossref.authorCount))(equality)),
      "orcidSet" -> orcid
    )
  }

  /** A title class counts as REPEATED wherever the policy says REPEATED (§5.2). */
  def plain(cls: String): String =
    if (cls == RepeatedExact || cls == RepeatedAfterFold) Repeated else cls

  /** The profile bucket of one work over `fields` (§7.3, FC-9). */
  def bucket(classes: Map[String, Vector[String]], fields: Vector[String]): String = {
    val all = fields.flatMap(f => classes(f)).map(plain).toSet
    Buckets.find(all.contains).getOrElse("NONE")
  }

  def sha256Hex(text: String): String =
    IdHash.hex(IdHash.sha256(text.getBytes(StandardCharsets.UTF_8)))

  /** The value of the `doi` member of one cohort provenance line, or the R-4 reason. */
  def provenanceDoi(line: String): Either[String, String] =
    WireJson.parse(line).toOption match {
      case Some(WireValue.WObject(fields)) =>
        fields.toMap.get("doi") match {
          case None => Left("no doi member")
          case Some(WireValue.WString(v))
              if SourceIdentifierNormalization
                .normalize(IdentifierNamespace.Doi, v)
                .contains(v) =>
            Right(v)
          case Some(WireValue.WString(_)) => Left("the doi is not already normalized")
          case Some(_)                    => Left("the doi is not a string")
        }
      case _ => Left("not a JSON object")
    }

  private def ds(g: EnrichmentGroup): Set[String] =
    g.members.filter(_.sourceType == Dblp).map(_.subjectId).toSet

  private def cs(g: EnrichmentGroup): Set[String] =
    g.members.filter(_.sourceType == Crossref).map(_.subjectId).toSet

  private def doiGroups(run: EnrichmentRun): Vector[EnrichmentGroup] =
    run.groups.filter(_.namespace == Doi)

  /** The DBLP DOI observations of a run, as `workId -> DK` (§4.1). */
  private def doiKeys(run: EnrichmentRun): Map[String, Set[String]] =
    run.observations
      .filter(o => o.namespace == Doi && o.subjectKind == Work && o.sourceType == Dblp)
      .groupBy(_.subjectId)
      .map { case (w, os) => w -> os.map(_.normalizedValue).toSet }

  /** The work of each mention ID of a set of works, as the lines that contain it. */
  private def mentionIndex(works: Vector[EnrichmentWork]): Map[String, Vector[String]] =
    works
      .flatMap(w => w.mentionIds.distinct.map(_ -> w.workId))
      .groupBy(_._1)
      .map { case (m, ws) => m -> ws.map(_._2) }

  private val Accepted = Set(Dblp, Crossref)

  /** Refusals R-1, R-2, R-3, R-4, R-5 and R-8: the rules decided over the whole input. */
  private def inputRefusals(
      s2: EnrichmentRun,
      s1: EnrichmentRun,
      provenance: Vector[String]
  ): Vector[EnrichmentRefusal] = {
    val runs = Vector(s2, s1)
    def named(run: EnrichmentRun, id: String) = run.name + " " + id

    // R-1 (FC-1): a workId of a J01 works line in both DBLP upstreams. A work in B observed in
    // both runs is the narrower reading, a subset of it under the gates; it is listed too.
    val both = (s2.dblpWorks.map(_.workId).toSet intersect s1.dblpWorks.map(_.workId).toSet)
    val bothB = doiKeys(s2).keySet intersect doiKeys(s1).keySet
    val r1 = (both ++ bothB).toVector.sorted

    // R-2: the same Crossref J02 run, every recorded field equal.
    val r2 =
      if (s2.sourceUpstream == s1.sourceUpstream) Vector.empty
      else
        Vector(
          named(s2, "binds source run " + s2.sourceUpstream.runId),
          named(s1, "binds source run " + s1.sourceUpstream.runId)
        )

    // R-3 (FC-2): any oversize group or conflict, any namespace.
    val r3 = runs.flatMap(r =>
      r.groups.filter(_.oversize).map(g => named(r, "group " + g.groupId)) ++
        r.conflicts.filter(_.oversize).map(c => named(r, "conflict " + c.conflictId))
    )

    // R-4: every provenance line has a string doi already in normalized form.
    val r4 = provenance.zipWithIndex.collect {
      case (line, i) if provenanceDoi(line).isLeft =>
        "provenance line " + (i + 1) + ": " + provenanceDoi(line).left.toOption.get
    }

    // R-8: doi and orcid records come from DBLP or CROSSREF; doi subjects are WORKs.
    val r8 = runs.flatMap { r =>
      val keyed = (ns: String) => ns == Doi || ns == Orcid
      r.observations.collect {
        case o if keyed(o.namespace) && !Accepted(o.sourceType) =>
          named(r, s"${o.namespace} observation on ${o.subjectId} has source type ${o.sourceType}")
        case o if o.namespace == Doi && o.subjectKind != Work =>
          named(r, s"doi observation on ${o.subjectId} has subject kind ${o.subjectKind}")
      } ++ r.groups.collect {
        case g if keyed(g.namespace) && g.members.exists(m => !Accepted(m.sourceType)) =>
          named(r, "group " + g.groupId + " has a member of another source type")
        case g if g.namespace == Doi && g.subjectKind != Work =>
          named(r, "doi group " + g.groupId + " has subject kind " + g.subjectKind)
      } ++ r.conflicts.collect {
        case c if keyed(c.namespace) && !Accepted(c.sourceType) =>
          named(r, "conflict " + c.conflictId + " has source type " + c.sourceType)
      }
    }

    // R-5 (FC-6): every orcid observation is on a MENTION found in exactly one work of the
    // upstream its source type names. Observations of another source type are R-8.
    val r5 = runs.flatMap { r =>
      val dblpIndex = mentionIndex(r.dblpWorks)
      val crossrefIndex = mentionIndex(r.crossrefWorks)
      r.observations.filter(o => o.namespace == Orcid && Accepted(o.sourceType)).collect {
        case o if o.subjectKind != Mention =>
          named(r, s"orcid observation on ${o.subjectId} has subject kind ${o.subjectKind}")
        case o
            if (if (o.sourceType == Dblp) dblpIndex else crossrefIndex)
              .getOrElse(o.subjectId, Vector.empty)
              .size != 1 =>
          val n = (if (o.sourceType == Dblp) dblpIndex else crossrefIndex)
            .getOrElse(o.subjectId, Vector.empty)
            .size
          named(r, s"${o.sourceType} orcid mention ${o.subjectId} is in $n works")
      }
    }

    Vector("R-1" -> r1, "R-2" -> r2, "R-3" -> r3, "R-4" -> r4, "R-5" -> r5, "R-8" -> r8).collect {
      case (rule, details) if details.nonEmpty => EnrichmentRefusal(rule, details.distinct)
    }
  }

  /** The measurement, or every refusal that holds. R-1 to R-5 and R-8 are decided first, over the
    * whole input; R-6 and R-7, which concern J1 works, are decided before any figure exists.
    */
  def measure(
      s2: EnrichmentRun,
      s1: EnrichmentRun,
      provenance: Vector[String]
  ): Either[Vector[EnrichmentRefusal], EnrichmentMeasurement] = {
    val refused = inputRefusals(s2, s1, provenance)
    if (refused.nonEmpty) Left(refused)
    else decide(s2, s1, provenance)
  }

  private def decide(
      s2: EnrichmentRun,
      s1: EnrichmentRun,
      provenance: Vector[String]
  ): Either[Vector[EnrichmentRefusal], EnrichmentMeasurement] = {
    val runs = Vector(s2, s1)
    val keys: Map[String, Map[String, Set[String]]] = runs.map(r => r.name -> doiKeys(r)).toMap
    val runOf: Map[String, EnrichmentRun] =
      runs.flatMap(r => keys(r.name).keySet.toVector.map(_ -> r)).toMap
    val b: Vector[String] = runOf.keys.toVector.sorted
    val bSet = b.toSet
    def dk(w: String): Set[String] = keys(runOf(w).name)(w)

    // ---- J5 (§4.2) -------------------------------------------------------------------------------
    var j5 = Map.empty[String, Set[String]]
    def name(value: String, condition: String): Unit =
      j5 = j5.updated(value, j5.getOrElse(value, Set.empty) + condition)
    runs.foreach { r =>
      doiGroups(r).foreach { g =>
        if (ds(g).size >= 2) name(g.normalizedValue, "a")
        if (cs(g).size >= 2) name(g.normalizedValue, "b")
      }
    }
    b.foreach { w =>
      val bearing = doiGroups(runOf(w)).filter(g => cs(g).nonEmpty).map(_.normalizedValue).toSet
      if (dk(w).size >= 2 && dk(w).exists(bearing)) dk(w).foreach(name(_, "c"))
    }
    def crossrefJoined(r: EnrichmentRun): Vector[(String, EnrichmentGroup)] =
      doiGroups(r).filter(g => ds(g).nonEmpty).flatMap(g => cs(g).toVector.map(_ -> g))
    val inS2 = crossrefJoined(s2).groupBy(_._1)
    val inS1 = crossrefJoined(s1).groupBy(_._1)
    (inS2.keySet intersect inS1.keySet).foreach { c =>
      (inS2(c) ++ inS1(c)).foreach { case (_, g) => name(g.normalizedValue, "d") }
    }
    val j5Conflicts = runs.flatMap { r =>
      r.conflicts
        .filter(c =>
          c.namespace == Doi &&
            (c.subjectIds.exists(bSet) || (c.sourceType == Crossref && c.subjectIds.nonEmpty))
        )
        .map(c => (r, c))
    }
    j5Conflicts.foreach { case (_, c) =>
      (c.normalizedValue.toVector ++ c.normalizedValues).foreach(name(_, "e"))
    }
    val excluded: Set[String] =
      b.filter(w => dk(w).exists(j5.contains)).toSet ++
        j5Conflicts.flatMap(_._2.subjectIds).filter(bSet).toSet

    // ---- Q (§4.3) and J1 (§4.5) ------------------------------------------------------------------
    val p: Set[String] = provenance.flatMap(l => provenanceDoi(l).toOption).toSet
    val q: Set[String] = b.filter(w => dk(w).exists(p)).toSet
    def j1Group(w: String): Option[EnrichmentGroup] =
      doiGroups(runOf(w)).filter(g => ds(g).contains(w)) match {
        case Vector(g) if ds(g).size == 1 && cs(g).size == 1 => Some(g)
        case _                                               => None
      }
    def part(w: String): String =
      if (excluded(w)) J5Excluded
      else if (!q(w)) NotQueried
      else if (j1Group(w).isEmpty) QueriedNoCrossrefGroup
      else J1
    val partition = Parts.map(pt => pt -> b.filter(w => part(w) == pt))
    val j1 = partition.find(_._1 == J1).get._2

    // ---- R-6 and R-7, then the classes (§5) ---------------------------------------------------------
    final case class Pair(w: String, run: EnrichmentRun, g: EnrichmentGroup, c: String)
    val pairs = j1.map(w => Pair(w, runOf(w), j1Group(w).get, cs(j1Group(w).get).head))
    val r6 = pairs.flatMap { pr =>
      val d = pr.run.dblpWorks.count(_.workId == pr.w)
      val c = pr.run.crossrefWorks.count(_.workId == pr.c)
      (if (d != 1) Vector(s"${pr.run.name} DBLP work ${pr.w} is $d J01 works lines")
       else Vector()) ++
        (if (c != 1) Vector(s"${pr.run.name} Crossref work ${pr.c} is $c J02 works lines")
         else Vector())
    }
    val r7 = pairs.flatMap { pr =>
      val d = pr.run.dblpWorks.filter(_.workId == pr.w)
      val c = pr.run.crossrefWorks.filter(_.workId == pr.c)
      (if (d.exists(_.normalizedTitle.isEmpty)) Vector(pr.run.name + " DBLP work " + pr.w)
       else Vector()) ++
        (if (c.exists(_.normalizedTitle.isEmpty)) Vector(pr.run.name + " Crossref work " + pr.c)
         else Vector())
    }
    val late = Vector("R-6" -> r6, "R-7" -> r7).collect {
      case (rule, details) if details.nonEmpty => EnrichmentRefusal(rule, details)
    }
    if (late.nonEmpty) Left(late)
    else {
      val works = pairs.map { pr =>
        val dWork = pr.run.dblpWorks.find(_.workId == pr.w).get
        val cWork = pr.run.crossrefWorks.find(_.workId == pr.c).get
        val dblpIndex = mentionIndex(pr.run.dblpWorks)
        val crossrefIndex = mentionIndex(pr.run.crossrefWorks)
        val orcids = pr.run.observations.filter(_.namespace == Orcid)
        val d = orcids
          .filter(o => o.sourceType == Dblp && dblpIndex(o.subjectId) == Vector(pr.w))
          .map(_.normalizedValue)
          .toSet
        val c = orcids
          .filter(o => o.sourceType == Crossref && crossrefIndex(o.subjectId) == Vector(pr.c))
          .map(_.normalizedValue)
          .toSet
        EnrichmentWorkResult(
          pr.w,
          pr.run.name,
          pr.run.identifierRunId,
          pr.g.groupId,
          pr.c,
          classify(dWork, cWork, d, c),
          dWork,
          cWork,
          d.toVector.map(sha256Hex).sorted,
          c.toVector.map(sha256Hex).sorted
        )
      }
      val orcidGroups = runs.flatMap { r =>
        r.groups
          .filter(g => g.namespace == Orcid && ds(g).nonEmpty && cs(g).nonEmpty)
          .map(g =>
            (
              r.name,
              g.groupId,
              sha256Hex(g.normalizedValue),
              ds(g).toVector.sorted,
              cs(g).toVector.sorted
            )
          )
          .sortBy(_._2)
      }
      val orcidConflicts = runs.flatMap { r =>
        r.conflicts
          .filter(_.namespace == Orcid)
          .map(c => (r.name, c.conflictId, c.kind))
          .sortBy(_._2)
      }
      Right(
        EnrichmentMeasurement(
          b,
          runOf.map { case (w, r) => w -> r.name },
          q.toVector.sorted,
          partition,
          j5.toVector.sortBy(_._1).map { case (v, cs) => v -> cs.toVector.sorted },
          j5Conflicts
            .map { case (r, c) => (r.name, c.conflictId, c.kind) }
            .sortBy(x => (x._1, x._2)),
          works.sortBy(_.workId),
          orcidGroups,
          orcidConflicts
        )
      )
    }
  }

  // ---- figures (§7) ---------------------------------------------------------------------------

  /** The J1 works whose class for `field` is, or for `orcidSet` includes, `cls` (title REPEATED
    * includes both splits).
    */
  def withClass(m: EnrichmentMeasurement, field: String, cls: String): Vector[String] =
    m.works.filter(w => w.classes(field).exists(c => c == cls || plain(c) == cls)).map(_.workId)

  /** `|⋃_{f ∈ fields} J(f)|` as the set of works, never a sum (§7.2). */
  def union(m: EnrichmentMeasurement, fields: Vector[String], cls: String): Vector[String] =
    fields.flatMap(f => withClass(m, f, cls)).distinct.sorted

  /** The profile over `fields` (§7.3): each bucket's works. */
  def profile(m: EnrichmentMeasurement, fields: Vector[String]): Vector[(String, Vector[String])] =
    Buckets.map(bk => bk -> m.works.filter(w => bucket(w.classes, fields) == bk).map(_.workId))

  /** The invariants of §7.5. A failure is a defect, never adjusted: the names of the failed ones.
    */
  def invariants(m: EnrichmentMeasurement): Vector[String] = {
    val j1 = m.works.map(_.workId).toSet
    val partSum = m.partition.map(_._2.size).sum
    val q = m.q.toSet
    val bSet = m.b.toSet
    def count(f: String, cls: String) = m.works.count(_.classes(f).contains(cls))
    Vector(
      Option.when(partSum != m.b.size)("the partition does not sum to |B|"),
      Option.when(!(j1.subsetOf(q) && q.subsetOf(bSet)))("J1 ⊆ Q ⊆ B does not hold"),
      Option.when(m.partition.find(_._1 == J1).map(_._2.toSet) != Some(j1))(
        "the J1 part is not the classified works"
      )
    ).flatten ++
      ScalarFields.flatMap { f =>
        val total = (Classes.filter(_ != Repeated).map(count(f, _)).sum +
          m.works.count(_.classes(f).exists(c => plain(c) == Repeated)))
        Option.when(total != m.works.size)(s"the $f classes do not sum to |J1|") ++
          Option.when(m.works.exists(_.classes(f).size != 1))(s"$f has a work with not one class")
      } ++
      Vector(
        Option.when(count("title", Repeated) != 0)("title holds an unsplit REPEATED"),
        Option.when(count("venue", Repeated) + count("venue", Conflicting) != 0)(
          "venue holds REPEATED or CONFLICTING"
        ),
        Option.when(count("orcidSet", Conflicting) + count("orcidSet", NotComparable) != 0)(
          "orcidSet holds CONFLICTING or NOT_COMPARABLE"
        ),
        Option.when(profile(m, FTotal).map(_._2.size).sum != m.works.size)(
          "the profile does not sum to |J1|"
        ),
        Option.when(profile(m, FWithVenue).map(_._2.size).sum != m.works.size)(
          "the profile with venue presence does not sum to |J1|"
        )
      ).flatten
  }
}

/** Reads two committed identifier runs for the policy, only through their gates, and re-hashes
  * every file it parses against the job completion that lists it.
  */
object EnrichmentInputs {

  /** The snapshot labels of policy §2.1 (`07` F1, H-4). */
  val S2Label = "2026-10-03__crossref-doi-cohort-2026-11-04"
  val S1Label = "2026-10-03-raw-s1__crossref-doi-cohort-2026-11-04"
  val S2DblpLabel = "2026-10-03"
  val S1DblpLabel = "2026-10-03-raw-s1"
  val CrossrefLabel = "crossref-doi-cohort-2026-11-04"

  val ProvenancePath =
    "datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.provenance.jsonl"
  val ProvenanceSha256 = "0d931f369655eeb403471f899442bd378cef6761e1928ad48691cf4ae0b4ef2f"

  private def sha(bytes: Array[Byte]): String = "sha256:" + IdHash.hex(IdHash.sha256(bytes))

  private def strict(bytes: Array[Byte]): Option[String] =
    try
      Some(
        StandardCharsets.UTF_8
          .newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(bytes))
          .toString
      )
    catch { case _: CharacterCodingException => None }

  /** The lines of UTF-8 text: LF-separated, a final LF ends the last line. */
  def lines(text: String): Vector[String] =
    if (text.isEmpty) Vector.empty
    else
      text.split("\n", -1).toVector match {
        case init :+ "" => init
        case all        => all
      }

  private def readAll(fs: FileSystem, path: HadoopPath): Array[Byte] = {
    val stream = fs.open(path)
    try {
      val out = new ByteArrayOutputStream
      val buffer = new Array[Byte](64 * 1024)
      var n = stream.read(buffer)
      while (n >= 0) { out.write(buffer, 0, n); n = stream.read(buffer) }
      out.toByteArray
    } finally stream.close()
  }

  /** Every line of one named output, from bytes whose size and SHA-256 equal the listed ones, read
    * once and parsed from those same bytes. Files are taken in path order.
    */
  def verifiedLines(
      fs: FileSystem,
      output: PublishedOutput,
      named: NamedOutput
  ): Either[String, Vector[String]] = {
    val raw = PublicationIo.raw(fs)
    output.completion.files
      .filter(_.path.startsWith(named.directory + "/"))
      .sortBy(_.path)
      .foldLeft[Either[String, Vector[String]]](Right(Vector.empty)) { (earlier, file) =>
        earlier.flatMap { done =>
          val bytes = readAll(raw, new HadoopPath(output.root, file.path))
          if (bytes.length.toLong != file.bytes || sha(bytes) != file.sha256)
            Left(file.path + " differs from its listing")
          else strict(bytes).toRight(file.path + " is not UTF-8").map(t => done ++ lines(t))
        }
      }
  }

  private def decoded[A](what: String, lines: Vector[String])(
      read: String => Either[Vector[scholarchain.domain.ValidationError], A]
  ): Either[String, Vector[A]] =
    lines.foldLeft[Either[String, Vector[A]]](Right(Vector.empty)) { (earlier, line) =>
      earlier.flatMap(done =>
        read(line).left
          .map(e => what + " line did not decode: " + e.headOption.map(_.path).getOrElse(""))
          .map(done :+ _)
      )
    }

  def work(w: WorkRecord): EnrichmentWork =
    EnrichmentWork(
      w.workId.value,
      Option(w.normalizedTitle),
      w.year,
      w.venueId.map(_.value),
      w.recordType,
      w.authors.size,
      w.authors.map(_.mentionId.value)
    )

  def observation(o: ExactIdentifierObservation): EnrichmentObservation =
    EnrichmentObservation(
      o.namespace.wire,
      o.normalizedValue,
      o.subjectKind.wire,
      o.subjectId,
      o.provenance.sources.headOption.map(_.sourceType.wire).getOrElse("")
    )

  def group(g: ExactIdentifierGroup): EnrichmentGroup =
    EnrichmentGroup(
      g.groupId.value,
      g.namespace.wire,
      g.normalizedValue,
      g.subjectKind.wire,
      g.oversize,
      g.members.map(m => EnrichmentMember(m.source.sourceType.wire, m.subjectId))
    )

  def conflict(c: ExactIdentifierConflict): EnrichmentConflict =
    EnrichmentConflict(
      c.conflictId.value,
      c.kind.wire,
      c.namespace.wire,
      c.sourceType.wire,
      c.oversize,
      c.subjectIds,
      c.normalizedValue,
      c.normalizedValues
    )

  private def upstream(u: UpstreamRecord): EnrichmentUpstream =
    EnrichmentUpstream(
      u.role.wire,
      u.source.wire,
      u.runId,
      u.snapshot,
      u.runDir,
      u.runCompletionSha256,
      u.jobCompletionSha256,
      u.runOutcomeSha256,
      u.policyVersion,
      u.evidenceClass
    )

  /** One identifier run, read only through `openIdentifier`, its upstreams reopened through
    * `openIdentifierUpstream` with the recorded hashes, and every parsed file re-hashed. Its DBLP
    * upstream must carry `dblpLabel`, and its source upstream must be the Crossref run with the
    * cohort label.
    */
  def load(
      fileSystem: FileSystem,
      name: String,
      runDir: Path,
      runId: RunId,
      snapshot: String,
      dblpLabel: String
  ): Either[String, EnrichmentRun] = {
    val fs = PublicationIo.raw(fileSystem)
    val dir = new HadoopPath(runDir.toAbsolutePath.normalize.toUri)
    def reopened(u: UpstreamRecord): Either[String, PublishedOutput] =
      RunId.parse(u.runId).left.map(_ => name + ": a recorded RunId is invalid").flatMap { id =>
        PublicationGate
          .openIdentifierUpstream(
            fs,
            u.role,
            u.source,
            new HadoopPath(Paths.get(u.runDir).toUri),
            id,
            u.snapshot
          )
          .left
          .map(r => s"$name: ${u.role.wire} gate refused: ${r.reason.wire} ${r.detail}")
          .flatMap(e =>
            if (
              e.runCompletionSha256 == u.runCompletionSha256 &&
              e.output.completionSha256 == u.jobCompletionSha256 &&
              e.runOutcomeSha256 == u.runOutcomeSha256 && e.evidenceClass == u.evidenceClass
            ) Right(e.output)
            else Left(s"$name: ${u.role.wire} differs from the recorded hashes")
          )
      }
    for {
      published <- PublicationGate
        .openIdentifier(fs, dir, runId, snapshot)
        .left
        .map(r => s"$name: the identifier gate refused the run: ${r.reason.wire} ${r.detail}")
      outcome = PublicationIo.readText(fs, new HadoopPath(dir, IdentifierPipeline.RunOutcomeFile))
      evidence <- RunOutcomeReader.identifier(outcome, runId, snapshot).left.map(name + ": " + _)
      ups = published.completion.upstreams
      // Phase 4K, record 21 R-7: the accepted 4H measurement never reads an identifier run that
      // has an ORCID upstream, so it cannot change silently.
      _ <- Either.cond(
        !ups.exists(_.role == UpstreamRole.OrcidClaims),
        (),
        name + ": the run has an ORCID_CLAIMS upstream, which the 4H measurement does not read"
      )
      dblpUp <- ups
        .find(u => u.role == UpstreamRole.DblpExtract && u.source == SourceType.Dblp)
        .toRight(name + ": no DBLP_EXTRACT upstream")
      sourceUp <- ups
        .find(u => u.role == UpstreamRole.SourceNormalize && u.source == SourceType.Crossref)
        .toRight(name + ": the SOURCE_NORMALIZE upstream is not a CROSSREF run")
      _ <- Either.cond(ups.size == 2, (), name + ": the run does not have exactly two upstreams")
      _ <- Either.cond(
        dblpUp.snapshot == dblpLabel && sourceUp.snapshot == CrossrefLabel,
        (),
        s"$name: the upstream snapshot labels are not $dblpLabel and $CrossrefLabel"
      )
      dblpOut <- reopened(dblpUp)
      sourceOut <- reopened(sourceUp)
      dblpLines <- verifiedLines(fs, dblpOut, ExtractOutputs.Works).left.map(name + " J01: " + _)
      crossrefLines <- verifiedLines(fs, sourceOut, SourceOutputs.Works).left
        .map(name + " J02: " + _)
      // Hash-verified, and never parsed: J02 assertions reach the policy only through J03 (§2.2).
      _ <- verifiedLines(fs, sourceOut, SourceOutputs.Assertions).left.map(name + " J02: " + _)
      obsLines <- verifiedLines(fs, published.index, IdentifierOutputs.Observations).left
        .map(name + " J03: " + _)
      groupLines <- verifiedLines(fs, published.join, IdentifierOutputs.Groups).left
        .map(name + " J04: " + _)
      conflictLines <- verifiedLines(fs, published.join, IdentifierOutputs.Conflicts).left
        .map(name + " J04: " + _)
      dblpWorks <- decoded(name + " J01 works", dblpLines)(WorkRecord.read)
      crossrefWorks <- decoded(name + " J02 works", crossrefLines)(WorkRecord.read)
      observations <- decoded(name + " J03 observations", obsLines)(ExactIdentifierObservation.read)
      groups <- decoded(name + " J04 groups", groupLines)(ExactIdentifierGroup.read)
      conflicts <- decoded(name + " J04 conflicts", conflictLines)(ExactIdentifierConflict.read)
    } yield EnrichmentRun(
      name,
      runId.value,
      snapshot,
      evidence,
      published.completionSha256,
      upstream(dblpUp),
      upstream(sourceUp),
      dblpWorks.map(work),
      crossrefWorks.map(work),
      observations.map(observation),
      groups.map(group),
      conflicts.map(conflict)
    )
  }

  /** The lines of a tracked file whose SHA-256 must equal `expected` (hex). */
  def pinnedLines(path: Path, expected: String): Either[String, Vector[String]] =
    if (!Files.isRegularFile(path)) Left("missing: " + path.getFileName)
    else {
      val bytes = Files.readAllBytes(path)
      if (IdHash.hex(IdHash.sha256(bytes)) != expected) Left("changed: " + path.getFileName)
      else strict(bytes).toRight("not UTF-8: " + path.getFileName).map(lines)
    }
}

/** The measurement report: one JSON file per call, rendered from [[EnrichmentPolicy]] over two runs
  * read by [[EnrichmentInputs]]. Usage, on the Test class path:
  *
  * `java -cp <path> scholarchain.hadoop.LocalEnrichmentReport --s2-run-dir <IR-S2 run dir>
  * --s2-run-id <id> --s1-run-dir <IR-S1 run dir> --s1-run-id <id> --out-dir <dir under
  * modules/hadoop/target>`
  *
  * Exit 0: figures written. Exit 2: a refusal (policy §3) or a refused input, with a report that
  * holds no figure. Exit 1: a failed invariant (§7.5), a defect, with no figure. An existing report
  * is never replaced.
  */
object LocalEnrichmentReport {

  val SchemaVersion = "crossref-enrichment-report-v1"
  val ReportFile = "crossref-enrichment-report.json"

  val Measured = "MEASURED"
  val Refused = "REFUSED"
  val InputRefused = "INPUT_REFUSED"
  val Failed = "FAILED"

  def exitCode(status: String): Int =
    status match {
      case Measured => 0
      case Failed   => 1
      case _        => 2
    }

  /** The inputs of one report. Every path is absolute. */
  final case class Request(
      s2RunDir: Path,
      s2RunId: RunId,
      s1RunDir: Path,
      s1RunId: RunId,
      outDir: Path,
      provenance: Path,
      provenanceSha256: String,
      policy: Path,
      policySha256: String
  )

  /** The report's status and its JSON text. */
  final case class Result(status: String, text: String)

  private def ids(values: Vector[String]): WireValue = Enc.strings(values.sorted)

  private def counted(values: Vector[String]): WireValue =
    Enc.obj("count" -> Enc.int(values.size), "workIds" -> ids(values))

  private def upstreamTree(u: EnrichmentUpstream): WireValue =
    Enc.obj(
      "role" -> Enc.str(u.role),
      "source" -> Enc.str(u.source),
      "runId" -> Enc.str(u.runId),
      "snapshot" -> Enc.str(u.snapshot),
      "policyVersion" -> Enc.str(u.policyVersion),
      "evidenceClass" -> Enc.str(u.evidenceClass),
      "runCompletionSha256" -> Enc.str(u.runCompletionSha256),
      "jobCompletionSha256" -> Enc.str(u.jobCompletionSha256),
      "runOutcomeSha256" -> Enc.str(u.runOutcomeSha256)
    )

  private def runTree(r: EnrichmentRun): WireValue =
    Enc.obj(
      "name" -> Enc.str(r.name),
      "identifierRunId" -> Enc.str(r.identifierRunId),
      "snapshot" -> Enc.str(r.identifierSnapshot),
      "evidenceClass" -> Enc.str(r.identifierEvidenceClass),
      "completionSha256" -> Enc.str(r.completionSha256),
      "dblpUpstream" -> upstreamTree(r.dblpUpstream),
      "sourceUpstream" -> upstreamTree(r.sourceUpstream)
    )

  private def head(
      status: String,
      request: Request,
      runs: Vector[EnrichmentRun]
  ): Vector[(String, WireValue)] =
    Vector(
      "schemaVersion" -> Enc.str(SchemaVersion),
      "status" -> Enc.str(status),
      "policy" -> Enc.obj(
        "label" -> Enc.str(EnrichmentPolicy.Label),
        "sha256" -> Enc.str(request.policySha256)
      ),
      "statement" -> Enc.str(
        "Measurement only: DOI-joined pairs under exact DOI agreement. Not a match, a match rate, " +
          "a linkage yield, coverage or identity. J1 holds by construction; the cohort is not " +
          "representative."
      ),
      "cohortProvenance" -> Enc.obj(
        "path" -> Enc.str(EnrichmentInputs.ProvenancePath),
        "sha256" -> Enc.str(request.provenanceSha256)
      ),
      "runs" -> Enc.array(runs)(runTree)
    )

  private def fieldTree(m: EnrichmentMeasurement, field: String): WireValue = {
    import EnrichmentPolicy.*
    val counts = Classes.map(cls => cls -> Enc.int(withClass(m, field, cls).size)) ++
      (if (field == "title")
         Vector(
           RepeatedExact -> Enc.int(withClass(m, field, RepeatedExact).size),
           RepeatedAfterFold -> Enc.int(withClass(m, field, RepeatedAfterFold).size)
         )
       else Vector())
    val figures: Vector[(String, WireValue)] = Vector(
      "classCounts" -> Enc.obj(counts*),
      "J2" -> counted(withClass(m, field, New)),
      "J3" -> counted(withClass(m, field, Repeated)),
      "J4" -> counted(withClass(m, field, Conflicting))
    ) ++ (if (field == "title")
            Vector(
              "J3_REPEATED_EXACT" -> counted(withClass(m, field, RepeatedExact)),
              "J3_REPEATED_AFTER_FOLD" -> counted(withClass(m, field, RepeatedAfterFold))
            )
          else Vector())
    Enc.obj(figures*)
  }

  private def totals(m: EnrichmentMeasurement, fields: Vector[String]): WireValue = {
    import EnrichmentPolicy.*
    Enc.obj(
      "fields" -> Enc.strings(fields),
      "J2" -> counted(union(m, fields, New)),
      "J3" -> counted(union(m, fields, Repeated)),
      "J4" -> counted(union(m, fields, Conflicting))
    )
  }

  private def profileTree(m: EnrichmentMeasurement, fields: Vector[String]): WireValue = {
    val buckets: Vector[(String, WireValue)] =
      EnrichmentPolicy.profile(m, fields).map { case (bk, ws) => bk -> counted(ws) }
    val all: Vector[(String, WireValue)] = ("fields" -> Enc.strings(fields)) +: buckets
    Enc.obj(all*)
  }

  private def workTree(w: EnrichmentWorkResult): WireValue = {
    def opt(v: Option[Int]) = Enc.optional(v)(Enc.int)
    def side(x: EnrichmentWork, orcids: Vector[String]) =
      Enc.obj(
        "year" -> opt(x.year),
        "recordType" -> Enc.optional(x.recordType)(Enc.str),
        "authorCount" -> Enc.int(x.authorCount),
        "venuePresent" -> Enc.bool(x.venueId.isDefined),
        "titleKeySha256" ->
          Enc.optional(
            x.normalizedTitle.map(t => EnrichmentPolicy.sha256Hex(EnrichmentPolicy.titleKey(t)))
          )(
            Enc.str
          ),
        "orcidSha256" -> Enc.strings(orcids)
      )
    Enc.obj(
      "workId" -> Enc.str(w.workId),
      "evidence" -> Enc.obj(
        "policy" -> Enc.str(EnrichmentPolicy.Label),
        "run" -> Enc.str(w.run),
        "identifierRunId" -> Enc.str(w.identifierRunId),
        "groupId" -> Enc.str(w.groupId),
        "dblpWorkId" -> Enc.str(w.workId),
        "crossrefWorkId" -> Enc.str(w.crossrefWorkId)
      ),
      "classes" -> Enc.obj(EnrichmentPolicy.Fields.map { f =>
        f -> (if (f == "orcidSet") Enc.strings(w.classes(f)) else Enc.str(w.classes(f).head))
      }*),
      "dblp" -> side(w.dblp, w.dblpOrcids),
      "crossref" -> side(w.crossref, w.crossrefOrcids)
    )
  }

  /** The measurement section (§7). */
  def measurementTree(m: EnrichmentMeasurement): WireValue = {
    import EnrichmentPolicy.*
    val j1 = m.works.map(_.workId)
    val runs = m.runOfWork.values.toVector.distinct.sorted
    def partsOf(run: Option[String]) =
      Enc.obj(m.partition.map { case (pt, ws) =>
        pt -> counted(ws.filter(w => run.forall(m.runOfWork(w) == _)))
      }*)
    Enc.obj(
      "B" -> Enc.int(m.b.size),
      "Q" -> Enc.int(m.q.size),
      "partition" -> partsOf(None),
      "partitionByRun" -> Enc.obj(runs.map(r => r -> partsOf(Some(r)))*),
      "J1" -> Enc.obj(
        "count" -> Enc.int(j1.size),
        "of" -> Enc.str("Q"),
        "denominator" -> Enc.int(m.q.size),
        "label" -> Enc.str("by construction; not a match rate or linkage yield"),
        "workIds" -> ids(j1)
      ),
      "J5" -> Enc.obj(
        "dois" -> Enc.array(m.j5Dois) { case (doi, conditions) =>
          Enc.obj("doi" -> Enc.str(doi), "conditions" -> Enc.strings(conditions))
        },
        "conflicts" -> Enc.array(m.j5Conflicts) { case (run, id, kind) =>
          Enc.obj("run" -> Enc.str(run), "conflictId" -> Enc.str(id), "kind" -> Enc.str(kind))
        },
        "excluded" -> counted(m.partition.find(_._1 == J5Excluded).get._2)
      ),
      "fields" -> Enc.obj(Fields.map(f => f -> fieldTree(m, f))*),
      "totals" -> totals(m, FTotal),
      "totalsWithVenuePresence" -> totals(m, FWithVenue),
      "profile" -> profileTree(m, FTotal),
      "profileWithVenuePresence" -> profileTree(m, FWithVenue),
      "works" -> Enc.array(m.works)(workTree),
      "orcidGroups" -> Enc.obj(
        "statement" -> Enc.str("provider-asserted agreement only; no class reads these groups"),
        "groups" -> Enc.array(m.orcidGroups) { case (run, id, valueSha, d, c) =>
          Enc.obj(
            "run" -> Enc.str(run),
            "groupId" -> Enc.str(id),
            "normalizedValueSha256" -> Enc.str(valueSha),
            "dblpSubjects" -> Enc.strings(d),
            "crossrefSubjects" -> Enc.strings(c)
          )
        }
      ),
      "orcidConflicts" -> Enc.array(m.orcidConflicts) { case (run, id, kind) =>
        Enc.obj("run" -> Enc.str(run), "conflictId" -> Enc.str(id), "kind" -> Enc.str(kind))
      }
    )
  }

  private def render(fields: Vector[(String, WireValue)]): String =
    WireJson.render(WireValue.WObject(fields)) + "\n"

  /** Decides the report without writing it. */
  def decide(fileSystem: FileSystem, request: Request): Result = {
    def refusedInput(problem: String, runs: Vector[EnrichmentRun]) =
      Result(
        InputRefused,
        render(head(InputRefused, request, runs) :+ ("inputProblem" -> Enc.str(problem)))
      )
    val policyCheck = EnrichmentInputs.pinnedLines(request.policy, request.policySha256)
    val provenance = EnrichmentInputs.pinnedLines(request.provenance, request.provenanceSha256)
    val loaded = for {
      _ <- policyCheck.left.map("policy " + _)
      lines <- provenance.left.map("cohort provenance " + _)
      s2 <- EnrichmentInputs.load(
        fileSystem,
        "IR-S2",
        request.s2RunDir,
        request.s2RunId,
        EnrichmentInputs.S2Label,
        EnrichmentInputs.S2DblpLabel
      )
      s1 <- EnrichmentInputs.load(
        fileSystem,
        "IR-S1",
        request.s1RunDir,
        request.s1RunId,
        EnrichmentInputs.S1Label,
        EnrichmentInputs.S1DblpLabel
      )
    } yield (s2, s1, lines)
    loaded match {
      case Left(problem)          => refusedInput(problem, Vector.empty)
      case Right((s2, s1, lines)) => fromFacts(request, s2, s1, lines)
    }
  }

  /** [[decide]], with a read failure (an IOException while a gate or this reader reads) turned into
    * a refused input that names only the exception class.
    */
  def decideSafely(fileSystem: FileSystem, request: Request): Result =
    try decide(fileSystem, request)
    catch {
      case scala.util.control.NonFatal(e) =>
        Result(
          InputRefused,
          render(
            head(InputRefused, request, Vector.empty) :+
              ("inputProblem" -> Enc.str("a read failed: " + e.getClass.getSimpleName))
          )
        )
    }

  /** The report over facts already read: a refusal, a failed invariant or the figures. */
  def fromFacts(
      request: Request,
      s2: EnrichmentRun,
      s1: EnrichmentRun,
      provenance: Vector[String]
  ): Result = {
    val runs = Vector(s2, s1)
    EnrichmentPolicy.measure(s2, s1, provenance) match {
      case Left(refusals) =>
        Result(
          Refused,
          render(
            head(Refused, request, runs) :+ ("refusals" -> Enc.array(refusals)(r =>
              Enc.obj("rule" -> Enc.str(r.rule), "details" -> Enc.strings(r.details))
            ))
          )
        )
      case Right(m) =>
        EnrichmentPolicy.invariants(m) match {
          case Vector() =>
            Result(
              Measured,
              render(head(Measured, request, runs) :+ ("measurement" -> measurementTree(m)))
            )
          case failed =>
            Result(
              Failed,
              render(head(Failed, request, runs) :+ ("failedInvariants" -> Enc.strings(failed)))
            )
        }
    }
  }

  /** Decides and writes the report to `<outDir>/crossref-enrichment-report.json`, which must not
    * exist. Returns the result, or Left when it cannot be written.
    */
  def write(fileSystem: FileSystem, request: Request): Either[String, Result] = {
    val target = request.outDir.resolve(ReportFile)
    if (Files.exists(target)) Left("refusing to replace " + target)
    else {
      val result = decideSafely(fileSystem, request)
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

  /** The request of a command line, with the tracked provenance and policy files and their pinned
    * hashes.
    */
  def parse(arguments: Array[String]): Either[String, Request] = {
    val targetRoot = RunnerArguments.targetRoot
    val root = DblpTestSupport.repositoryRoot
    val pairs = arguments.grouped(2).collect { case Array(n, v) => n -> v }.toMap
    def required(name: String) = pairs.get(name).toRight(name + " is required and has no default")
    def absolute(text: String) = Paths.get(text).toAbsolutePath.normalize
    def runId(name: String) = required(name).flatMap(RunId.parse(_).left.map(_.mkString("; ")))
    val known = Set("--s2-run-dir", "--s2-run-id", "--s1-run-dir", "--s1-run-id", "--out-dir")
    for {
      _ <- Either.cond(arguments.length % 2 == 0, (), "arguments come in name and value pairs")
      _ <- pairs.keys.find(!known(_)).map("unknown argument " + _).toLeft(())
      s2Dir <- required("--s2-run-dir").map(absolute)
      s2Id <- runId("--s2-run-id")
      s1Dir <- required("--s1-run-dir").map(absolute)
      s1Id <- runId("--s1-run-id")
      out <- required("--out-dir").map(absolute)
      _ <- Either.cond(out.startsWith(targetRoot), (), "--out-dir must lie under " + targetRoot)
    } yield Request(
      s2Dir,
      s2Id,
      s1Dir,
      s1Id,
      out,
      root.resolve(EnrichmentInputs.ProvenancePath),
      EnrichmentInputs.ProvenanceSha256,
      root.resolve(EnrichmentPolicy.PolicyPath),
      EnrichmentPolicy.PolicySha256
    )
  }

  /** Runs one command line and returns its exit code. */
  def run(arguments: Array[String], out: java.io.PrintStream): Int =
    parse(arguments) match {
      case Left(message) =>
        out.println("refused: " + message)
        RunOutcome.Refused.exitCode
      case Right(request) =>
        write(FileSystem.getLocal(new Configuration()), request) match {
          case Left(message) =>
            out.println("refused: " + message)
            RunOutcome.Refused.exitCode
          case Right(result) =>
            out.println("report=" + request.outDir.resolve(ReportFile))
            out.println("status=" + result.status)
            exitCode(result.status)
        }
    }

  def main(args: Array[String]): Unit = {
    val code = run(args, System.out)
    System.out.flush()
    System.exit(code)
  }
}
