package scholarchain.hadoop

import scala.collection.mutable.ArrayBuffer

import scholarchain.domain.{
  AuthorMention,
  CrossrefAuthorName,
  CrossrefDoi,
  IdentifierNamespace,
  Limits,
  Provenance,
  SourceIdentifierAssertion,
  SourceIdentifierNormalization,
  SourceRef,
  SourceSubjectKind,
  SourceType,
  StableIds,
  Text,
  TextNormalization,
  ValidationError,
  Venue,
  VenueId,
  WireJson,
  WireValue,
  WorkId,
  WorkRecord
}
import scholarchain.domain.WireValue.{WArray, WBool, WNull, WNumber, WObject, WString}

// The CROSSREF field rules of J02, policy `crossref-slice-v1` (frozen design phase-4g/16 §2-§4,
// amended by 17, then 18; the human decisions H-G1 to H-G4 of phase-4g/20; the rulings of
// phase-4g/23). The J02 job contract is the Crossref subsection of modules/hadoop/JOBS.md.
//
// Mapper contract for one CROSSREF line: exactly one CrossrefOutcome. An accepted line gives its
// `W|crossref:<recordId>` key and source-bundle-v1 value, plus its `V|<venueId>` key and venue-v1
// line when it has a venue. A rejected line gives only a source-reject-v1 record, whose excerpt is
// always "". Field tallies go to CrossrefFieldTallies as fields are visited.
//
// Nothing here decides an identity. A DOI, an ORCID or a ROR ID is a provider assertion, a name is
// the provider's text, and no winner is chosen among candidates.

/** The result of one CROSSREF line. Exactly one exists per line, which makes `INPUT = ACCEPTED +
  * REJECTED` hold.
  */
sealed trait CrossrefOutcome {
  def counters: CounterTally
}

/** An accepted line: its `W|` key and bundle, and its `V|` key and venue line when it has one. */
final case class CrossrefAccepted(
    workKey: String,
    bundle: String,
    venue: Option[(String, String)],
    counters: CounterTally
) extends CrossrefOutcome

final case class CrossrefRejected(reject: SourceRejectRecord, counters: CounterTally)
    extends CrossrefOutcome

/** Constants of the CROSSREF field rules. */
object CrossrefWorkAssembly {

  /** The version label of these rules, written to every record's provenance. */
  val PolicyVersion = "crossref-slice-v1"

  /** The keys whose value is stored or decides an outcome. */
  val StoredFields: Vector[String] =
    Vector("DOI", "title", "container-title", "type", "issued", "author")

  /** The read-only keys, each with its tally field. Counted `NOT_STORED_FIELD`, never stored. */
  val ReadOnlyFields: Vector[(String, String)] = Vector(
    "published-print" -> "PUBLISHED_PRINT",
    "published-online" -> "PUBLISHED_ONLINE",
    "created" -> "CREATED",
    "deposited" -> "DEPOSITED",
    "indexed" -> "INDEXED",
    "member" -> "MEMBER",
    "prefix" -> "PREFIX",
    "publisher" -> "PUBLISHER",
    "is-referenced-by-count" -> "IS_REFERENCED_BY_COUNT"
  )

  /** The counted-loss arrays (H-G1): each value is counted, none is stored. */
  val LossArrays: Vector[String] = Vector("ISSN", "ISBN")

  /** The keys that are not requested: counted when present, never decoded or stored. */
  val NotRequested: Vector[(String, String)] = Vector(
    "subject" -> CrossrefFieldTally.SubjectNotProcessed,
    "reference" -> CrossrefFieldTally.ReferenceNotProcessed,
    "funder" -> CrossrefFieldTally.FunderNotProcessed,
    "license" -> CrossrefFieldTally.LicenseNotProcessed,
    "abstract" -> CrossrefFieldTally.AbstractNotProcessed,
    "link" -> CrossrefFieldTally.LinkNotProcessed
  )

  /** Every top-level key with a rule. Any other is `UNMAPPED_TOP_LEVEL_FIELD`. */
  val TopLevelFields: Set[String] =
    (StoredFields ++ ReadOnlyFields.map(_._1) ++ LossArrays ++ NotRequested.map(_._1)).toSet

  val AuthorFields: Set[String] = Set(
    "given",
    "family",
    "name",
    "sequence",
    "ORCID",
    "authenticated-orcid",
    "affiliation",
    "role"
  )
  val AffiliationFields: Set[String] = Set("name", "id")
  val AffiliationIdFields: Set[String] = Set("id", "id-type")

  /** The only `id-type` that gives an assertion (F-7, DEFENSIVE). */
  val RorIdType = "ROR"

  /** The one `role` entry that is the author role (U7). */
  val AuthorRole: Vector[(String, WireValue)] =
    Vector("vocabulary" -> WString("crossref"), "role" -> WString("author"))

  /** The shape of a readable `deposited.date-time` (17 §10). */
  val DepositedDateTime: scala.util.matching.Regex =
    "[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z".r

  /** `sourcesPointer` of a Crossref venue: the join on `WorkRecord.venueId` in this run's `works`,
    * the J01 form.
    */
  def venuePointer(id: VenueId): String = "works-by-venueId:" + id.value

  /** True for a well-formed value with no control character. */
  def controlFree(s: String): Boolean =
    Text.isWellFormed(s) && !s.exists(c => Character.isISOControl(c))

  /** An integer JSON number text: an optional minus sign and ASCII digits only. */
  def isIntegerText(text: String): Boolean = {
    val digits = if (text.startsWith("-")) text.substring(1) else text
    digits.nonEmpty && digits.forall(c => c >= '0' && c <= '9')
  }

  /** A year: exactly 4 ASCII digits, within 1000-9999 (16 §3). */
  def yearOf(text: String): Option[Int] =
    if (text.length == 4 && text.forall(c => c >= '0' && c <= '9')) {
      val n = text.toInt
      if (n >= Limits.MinYear && n <= Limits.MaxYear) Some(n) else None
    } else None

  /** The year of a `published-*` value, when its `date-parts[0][0]` is a readable year. */
  def publishedYear(value: WireValue): Option[Int] =
    value match {
      case WObject(fields) =>
        fields.toMap.get("date-parts") match {
          case Some(WArray(WArray(WNumber(text) +: _) +: _)) => yearOf(text)
          case _                                             => None
        }
      case _ => None
    }
}

// One rejection, raised inside the field visit and caught by `assemble`. It carries no stack.
private final class CrossrefRejection(
    val reason: SourceRejectReason,
    val fieldPath: Option[String]
) extends RuntimeException(null, null, false, false)

/** Turns one framed CROSSREF line into an accepted work bundle or a counted reject. Create one per
  * task. The checks run in exactly one order, and the first failure wins (16 §4):
  *   1. line level; 2. pre-count bounds; 3. the field visit, in the fixed order of 16 §4; 4. the
  *      contract, then the bundle.
  *
  * Within a field: wrong type, then invalid text, then the field's own reason. Tallies go to
  * `tallies` as fields are visited, also on lines that are later rejected. A line emits `W|` and
  * `V|` values only once the whole bundle has passed every check.
  */
final class CrossrefWorkAssembler(context: SourceAssemblyContext) {
  import CrossrefWorkAssembly.*
  import CrossrefFieldTally.{blank, missing, nul}

  private val limits = context.limits
  private val T = CrossrefFieldTally

  private def fail(reason: SourceRejectReason, path: String = null): Nothing =
    throw new CrossrefRejection(reason, Option(path))

  private enum Subject {
    case OfWork
    case OfMention(index: Int)
  }

  private final case class PendingAssertion(
      subject: Subject,
      namespace: IdentifierNamespace,
      path: String,
      raw: String
  )

  private final case class PendingAuthor(
      rawName: String,
      normalizedName: String,
      affiliations: Vector[String]
  )

  // The facts a field visit collects. Mutable, one per line.
  private final class Draft(val workId: WorkId, val recordId: String) {
    var title: String = null
    var normalizedTitle: String = null
    var venue: Option[(String, String)] = None
    var year: Option[Int] = None
    var recordType: Option[String] = None
    val assertions = ArrayBuffer.empty[PendingAssertion]
    val authors = ArrayBuffer.empty[PendingAuthor]
  }

  /** The outcome of one line. It throws only on a defect in this code. */
  def assemble(line: FramedLine, tallies: CrossrefFieldTallies): CrossrefOutcome = {
    val base = {
      val counted = CounterTally.empty.add(CrossrefCounters.Input)
      if (line.finalNewline) counted else counted.add(CrossrefCounters.NoFinalNewline)
    }
    var keyHint: Option[String] = None
    try {
      if (line.oversize) fail(SourceRejectReason.RecordTooLarge)
      val bytes = line.retained
      if (OpenAlexWorkAssembly.isBlankLine(bytes)) fail(SourceRejectReason.BlankLine)
      if (OpenAlexWorkAssembly.startsWithBom(bytes)) fail(SourceRejectReason.InvalidEncoding)
      val text = OpenAlexWorkAssembly
        .strictUtf8(bytes)
        .getOrElse(fail(SourceRejectReason.InvalidEncoding))
      if (OpenAlexWorkAssembly.depthExceeds(bytes, limits.maxJsonDepth))
        fail(SourceRejectReason.JsonTooDeep)
      val tree = WireJson.parse(text).getOrElse(fail(SourceRejectReason.MalformedJson))
      val root = tree match {
        case WObject(fields) => fields
        case _               => fail(SourceRejectReason.NotAJsonObject)
      }
      keyHint = root.collectFirst {
        case ("DOI", WString(s)) if s.length <= Limits.MaxTokenLength && Text.isWellFormed(s) => s
      }
      val top = root.toMap
      precount(top)
      val draft = visit(root, top, tallies)
      build(draft, base)
    } catch { case r: CrossrefRejection => rejected(r, line, keyHint, base, tallies) }
  }

  // ---- 2. pre-count bounds, on the parsed tree, before any field is visited --------------------

  private def arrayOf(value: Option[WireValue]): Vector[WireValue] =
    value match {
      case Some(WArray(items)) => items
      case _                   => Vector.empty
    }

  private def objectOf(value: Option[WireValue]): Map[String, WireValue] =
    value match {
      case Some(WObject(fields)) => fields.toMap
      case _                     => Map.empty
    }

  private def objects(items: Vector[WireValue]): Vector[Map[String, WireValue]] =
    items.map {
      case WObject(fields) => fields.toMap
      case _               => Map.empty[String, WireValue]
    }

  private def isString(value: Option[WireValue]): Long =
    value match {
      case Some(WString(_)) => 1L
      case _                => 0L
    }

  private def precount(top: Map[String, WireValue]): Unit = {
    val authors = arrayOf(top.get("author"))
    if (authors.size > limits.maxAuthorsPerWork)
      fail(SourceRejectReason.TooManyAuthors, "author")
    val authorObjects = objects(authors)
    val arrays: Iterator[(Int, String)] =
      Iterator(
        (arrayOf(top.get("title")).size, "title"),
        (arrayOf(top.get("container-title")).size, "container-title"),
        (arrayOf(top.get("ISSN")).size, "ISSN"),
        (arrayOf(top.get("ISBN")).size, "ISBN"),
        (arrayOf(objectOf(top.get("issued")).get("date-parts")).size, "issued.date-parts")
      ) ++ authorObjects.iterator.zipWithIndex.flatMap { case (a, i) =>
        val affiliations = arrayOf(a.get("affiliation"))
        Iterator(
          (affiliations.size, s"author[$i].affiliation"),
          (arrayOf(a.get("role")).size, s"author[$i].role")
        ) ++ objects(affiliations).iterator.zipWithIndex.map { case (f, k) =>
          (arrayOf(f.get("id")).size, s"author[$i].affiliation[$k].id")
        }
      }
    arrays
      .find(_._1 > limits.maxArrayMembers)
      .foreach(found => fail(SourceRejectReason.TooManyArrayMembers, found._2))
    var assertions = isString(top.get("DOI"))
    authorObjects.foreach { a =>
      assertions += isString(a.get("ORCID"))
      objects(arrayOf(a.get("affiliation"))).foreach { f =>
        objects(arrayOf(f.get("id"))).foreach { entry =>
          if (entry.get("id-type").contains(WString(RorIdType)))
            assertions += isString(entry.get("id"))
        }
      }
    }
    if (assertions > limits.maxAssertionsPerWork.toLong)
      fail(SourceRejectReason.TooManyAssertions)
  }

  // ---- 3. the field visit ----------------------------------------------------------------------

  private def unmapped(
      tallies: CrossrefFieldTallies,
      fields: Vector[(String, WireValue)],
      known: Set[String]
  ): Unit =
    tallies.add(T.UnmappedNestedField, fields.count(f => !known(f._1)).toLong)

  // A stored text value: missing, null and blank are tallies; wrong type is MALFORMED_FIELD; only
  // U+0000 or an unpaired surrogate is INVALID_TEXT. The blank rule is J02's: `Text.isBlank`, or
  // `folded` gives a Left.
  private def textValue(
      tallies: CrossrefFieldTallies,
      value: Option[WireValue],
      path: String,
      field: String,
      missingTally: Boolean = true
  ): Option[String] =
    value match {
      case None =>
        if (missingTally) tallies.add(missing(field))
        None
      case Some(WNull) =>
        tallies.add(nul(field))
        None
      case Some(WString(s)) =>
        if (!OpenAlexWorkAssembly.textAcceptable(s)) fail(SourceRejectReason.InvalidText, path)
        else if (isBlankText(s)) {
          tallies.add(blank(field))
          None
        } else Some(s)
      case Some(_) => fail(SourceRejectReason.MalformedField, path)
    }

  private def isBlankText(s: String): Boolean =
    Text.isBlank(s) || TextNormalization.folded(s).isLeft

  // An array of stored text members, checked in three passes: every member's type, then every
  // member's text, then the selection. A null member and a blank member are tallies.
  private def textMembers(
      items: Vector[WireValue],
      path: String,
      tallies: CrossrefFieldTallies,
      nullMember: String,
      blankMember: String
  ): Vector[String] = {
    items.zipWithIndex.foreach {
      case (WNull | WString(_), _) => ()
      case (_, k)                  => fail(SourceRejectReason.MalformedField, s"$path[$k]")
    }
    items.zipWithIndex.foreach {
      case (WString(s), k) if !OpenAlexWorkAssembly.textAcceptable(s) =>
        fail(SourceRejectReason.InvalidText, s"$path[$k]")
      case _ => ()
    }
    items.flatMap {
      case WNull =>
        tallies.add(nullMember)
        None
      case WString(s) =>
        if (isBlankText(s)) {
          tallies.add(blankMember)
          None
        } else Some(s)
      case _ => None
    }
  }

  private def visit(
      root: Vector[(String, WireValue)],
      top: Map[String, WireValue],
      tallies: CrossrefFieldTallies
  ): Draft = {
    // DOI: the record's own key. Absent is MISSING_ID; null or another type is MALFORMED_FIELD.
    val rawDoi = top.get("DOI") match {
      case None             => fail(SourceRejectReason.MissingId, "DOI")
      case Some(WString(s)) =>
        if (!controlFree(s)) fail(SourceRejectReason.InvalidText, "DOI") else s
      case Some(_) => fail(SourceRejectReason.MalformedField, "DOI")
    }
    val recordId =
      CrossrefDoi.recordId(rawDoi).getOrElse(fail(SourceRejectReason.InvalidAnchor, "DOI"))
    val workId =
      StableIds.crossrefWorkId(rawDoi).getOrElse(fail(SourceRejectReason.InvalidAnchor, "DOI"))
    if (rawDoi != recordId) tallies.add(T.DoiRawDiffersFromNormalized)
    val draft = new Draft(workId, recordId)
    draft.assertions += PendingAssertion(Subject.OfWork, IdentifierNamespace.Doi, "DOI", rawDoi)

    // title: the first non-blank member, raw, with no decoding and no fallback.
    top.get("title") match {
      case None                => fail(SourceRejectReason.MissingTitle, "title")
      case Some(WArray(items)) =>
        val kept = textMembers(items, "title", tallies, T.NullMemberTitle, T.BlankMemberTitle)
        kept.headOption match {
          case None        => fail(SourceRejectReason.MissingTitle, "title")
          case Some(first) =>
            draft.title = first
            draft.normalizedTitle = TextNormalization
              .folded(first)
              .getOrElse(fail(SourceRejectReason.MissingTitle, "title"))
            tallies.add(T.TitleExtraMember, (kept.size - 1).toLong)
        }
      case Some(_) => fail(SourceRejectReason.MalformedField, "title")
    }

    // container-title: the first non-blank member is the venue name (F-3, H-G3).
    top.get("container-title") match {
      case None =>
        tallies.add(missing("CONTAINER_TITLE"))
      case Some(WNull) =>
        tallies.add(nul("CONTAINER_TITLE"))
      case Some(WArray(items)) =>
        val kept = textMembers(
          items,
          "container-title",
          tallies,
          T.NullMemberContainerTitle,
          T.BlankMemberContainerTitle
        )
        kept.headOption match {
          case None        => tallies.add(blank("CONTAINER_TITLE"))
          case Some(first) =>
            val folded = TextNormalization
              .folded(first)
              .getOrElse(fail(SourceRejectReason.MalformedField, "container-title"))
            draft.venue = Some((first, folded))
            tallies.add(T.ContainerTitleExtraMember, (kept.size - 1).toLong)
        }
      case Some(_) => fail(SourceRejectReason.MalformedField, "container-title")
    }

    draft.recordType = textValue(tallies, top.get("type"), "type", "TYPE")

    draft.year = issuedYear(top.get("issued"), tallies)

    // The read-only fields, in the fixed order. Never a year source. A wrong type is a tally, never
    // a reject; U+0000 or an unpaired surrogate in a visited string is INVALID_TEXT (R-C4-2).
    val print =
      publishedField(top.get("published-print"), "published-print", "PUBLISHED_PRINT", tallies)
    val online =
      publishedField(top.get("published-online"), "published-online", "PUBLISHED_ONLINE", tallies)
    draft.year.foreach { year =>
      if (print.exists(_ != year)) tallies.add(T.YearConflictPublishedPrint)
      if (online.exists(_ != year)) tallies.add(T.YearConflictPublishedOnline)
    }
    if (draft.year.isEmpty && (print.isDefined || online.isDefined))
      tallies.add(T.YearOnlyInPublishedDates)
    readOnly(top.get("created"), "created", "CREATED", tallies) {
      case WObject(_) => true
      case _          => false
    }
    readOnly(top.get("deposited"), "deposited", "DEPOSITED", tallies) {
      case WObject(fields) =>
        fields.toMap.get("date-time") match {
          case Some(WString(s)) => DepositedDateTime.matches(s)
          case _                => false
        }
      case _ => false
    }
    readOnly(top.get("indexed"), "indexed", "INDEXED", tallies) {
      case WObject(_) => true
      case _          => false
    }
    Vector("member" -> "MEMBER", "prefix" -> "PREFIX", "publisher" -> "PUBLISHER").foreach {
      case (key, field) =>
        readOnly(top.get(key), key, field, tallies) {
          case WString(_) => true
          case _          => false
        }
    }
    readOnly(
      top.get("is-referenced-by-count"),
      "is-referenced-by-count",
      "IS_REFERENCED_BY_COUNT",
      tallies
    ) {
      case WNumber(text) => isIntegerText(text)
      case _             => false
    }
    lossArray(
      top.get("ISSN"),
      "ISSN",
      tallies,
      T.NullMemberIssn,
      T.BlankMemberIssn,
      T.IssnNotStored
    )
    lossArray(
      top.get("ISBN"),
      "ISBN",
      tallies,
      T.NullMemberIsbn,
      T.BlankMemberIsbn,
      T.IsbnNotStored
    )

    // author: mentions in array order; position = array index; `sequence` is never an input.
    top.get("author") match {
      case None =>
        tallies.add(missing("AUTHOR"))
        tallies.add(T.ZeroAuthorWork)
      case Some(WNull) =>
        tallies.add(nul("AUTHOR"))
        tallies.add(T.ZeroAuthorWork)
      case Some(WArray(items)) =>
        if (items.isEmpty) tallies.add(T.ZeroAuthorWork)
        val firsts = items.zipWithIndex.map { case (item, i) =>
          item match {
            case WObject(fields) => visitAuthor(draft, tallies, fields, i)
            // A null member is malformed too, because a position must equal its array index.
            case _ => fail(SourceRejectReason.MalformedField, s"author[$i]")
          }
        }
        val firstCount = firsts.count(identity)
        if (items.nonEmpty && firstCount == 0) tallies.add(T.NoFirstSequenceAuthor)
        if (firstCount > 1) tallies.add(T.MultipleFirstSequence)
      case Some(_) => fail(SourceRejectReason.MalformedField, "author")
    }

    // The not-requested keys: counted, never decoded or stored.
    NotRequested.foreach { case (key, tally) => if (top.contains(key)) tallies.add(tally) }

    tallies.add(T.UnmappedTopLevelField, root.count(f => !TopLevelFields(f._1)).toLong)
    draft
  }

  // The year rule (16 §3, 17 §10): only `issued.date-parts[0][0]`, with no fallback.
  private def issuedYear(value: Option[WireValue], tallies: CrossrefFieldTallies): Option[Int] =
    value match {
      case None =>
        tallies.add(missing("ISSUED"))
        None
      case Some(WNull) =>
        tallies.add(nul("ISSUED"))
        None
      case Some(WObject(fields)) =>
        fields.toMap.get("date-parts") match {
          case Some(WArray(parts)) if parts.nonEmpty =>
            val inner = parts.head match {
              case WArray(values) if values.nonEmpty => values
              case _ => fail(SourceRejectReason.MalformedField, "issued.date-parts[0]")
            }
            if (parts.size > 1) tallies.add(T.IssuedExtraDateParts)
            inner.head match {
              case WNull =>
                tallies.add(T.IssuedYearNull)
                None
              case WNumber(text) if isIntegerText(text) =>
                val year =
                  yearOf(text).getOrElse(
                    fail(SourceRejectReason.InvalidYear, "issued.date-parts[0][0]")
                  )
                if (inner.size > 1) tallies.add(T.IssuedDatePrecisionDropped)
                Some(year)
              case _ => fail(SourceRejectReason.MalformedField, "issued.date-parts[0][0]")
            }
          case _ => fail(SourceRejectReason.MalformedField, "issued.date-parts")
        }
      case Some(_) => fail(SourceRejectReason.MalformedField, "issued")
    }

  // phase-4g/16 §2 and ruling R-C4-2 (phase-4g/29): on any string value the visit reads, U+0000 or
  // an unpaired surrogate is reject INVALID_TEXT at that value's path, read-only fields included.
  private def checkText(value: WireValue, path: String): Unit =
    value match {
      case WString(s) if !OpenAlexWorkAssembly.textAcceptable(s) =>
        fail(SourceRejectReason.InvalidText, path)
      case _ => ()
    }

  // The strings a read-only value exposes to the visit: the value itself when it is a string, and
  // a date object's `date-time` and `date-parts[0][0]`.
  private def checkReadOnlyText(value: WireValue, key: String): Unit =
    value match {
      case WString(_)      => checkText(value, key)
      case WObject(fields) =>
        val m = fields.toMap
        m.get("date-time").foreach(checkText(_, key + ".date-time"))
        m.get("date-parts") match {
          case Some(WArray(WArray(first +: _) +: _)) => checkText(first, key + ".date-parts[0][0]")
          case _                                     => ()
        }
      case _ => ()
    }

  // A read-only field: +1 NOT_STORED_FIELD when the key is present; null and unreadable are tallies.
  private def readOnly(
      value: Option[WireValue],
      key: String,
      field: String,
      tallies: CrossrefFieldTallies
  )(
      readable: WireValue => Boolean
  ): Unit =
    value match {
      case None        => tallies.add(missing(field))
      case Some(WNull) =>
        tallies.add(T.NotStoredField)
        tallies.add(nul(field))
      case Some(v) =>
        checkReadOnlyText(v, key)
        tallies.add(T.NotStoredField)
        if (!readable(v)) tallies.add(T.NotStoredFieldUnreadable)
    }

  private def publishedField(
      value: Option[WireValue],
      key: String,
      field: String,
      tallies: CrossrefFieldTallies
  ): Option[Int] = {
    var year: Option[Int] = None
    readOnly(value, key, field, tallies) { v =>
      year = publishedYear(v)
      year.isDefined
    }
    year
  }

  // ISSN and ISBN (H-G1): +1 `<KEY>_NOT_STORED` per non-blank value. A member that is not a string
  // or null is MALFORMED_FIELD; a container of another type is NOT_STORED_FIELD_UNREADABLE.
  private def lossArray(
      value: Option[WireValue],
      key: String,
      tallies: CrossrefFieldTallies,
      nullMember: String,
      blankMember: String,
      notStored: String
  ): Unit =
    value match {
      case None                => tallies.add(missing(key))
      case Some(WNull)         => tallies.add(nul(key))
      case Some(WArray(items)) =>
        items.zipWithIndex.foreach {
          case (WNull | WString(_), _) => ()
          case (_, k)                  => fail(SourceRejectReason.MalformedField, s"$key[$k]")
        }
        items.zipWithIndex.foreach { case (item, k) => checkText(item, s"$key[$k]") }
        items.foreach {
          case WNull      => tallies.add(nullMember)
          case WString(s) => tallies.add(if (Text.isBlank(s)) blankMember else notStored)
          case _          => ()
        }
      case Some(v) =>
        checkText(v, key)
        tallies.add(T.NotStoredFieldUnreadable)
    }

  /** Visits one author; true when its `sequence` is `first`. */
  private def visitAuthor(
      draft: Draft,
      tallies: CrossrefFieldTallies,
      fields: Vector[(String, WireValue)],
      i: Int
  ): Boolean = {
    val m = fields.toMap
    val path = s"author[$i]"

    // given, family, name, then the name rule D-C2.
    val givenPart = textValue(tallies, m.get("given"), path + ".given", "GIVEN")
    val familyPart = textValue(tallies, m.get("family"), path + ".family", "FAMILY")
    val namePart =
      textValue(tallies, m.get("name"), path + ".name", "NAME", missingTally = false)
    val derived = CrossrefAuthorName
      .derive(givenPart, familyPart, namePart)
      .getOrElse(fail(SourceRejectReason.BlankAuthor, path))
    derived.basis match {
      case CrossrefAuthorName.Basis.GivenFamily      => tallies.add(T.NamePartsNotStored)
      case CrossrefAuthorName.Basis.FamilyOnly       => tallies.add(T.FamilyOnlyName)
      case CrossrefAuthorName.Basis.GivenOnly        => tallies.add(T.GivenOnlyName)
      case CrossrefAuthorName.Basis.OrganizationName => tallies.add(T.OrganizationNameAuthor)
    }
    if (derived.nameIgnored) tallies.add(T.NameWithGivenOrFamily)

    // sequence: read-only, never an input.
    var first = false
    m.get("sequence") match {
      case None        => tallies.add(missing("SEQUENCE"))
      case Some(WNull) =>
        tallies.add(T.SequenceNotStored)
        tallies.add(nul("SEQUENCE"))
      case Some(WString(s)) =>
        checkText(WString(s), path + ".sequence")
        tallies.add(T.SequenceNotStored)
        if (Text.isBlank(s)) tallies.add(blank("SEQUENCE"))
        else if (s == "first") {
          first = true
          if (i != 0) tallies.add(T.FirstSequenceNotAtPosition0)
        } else if (s != "additional") tallies.add(T.SequenceUnknownValue)
      case Some(_) =>
        tallies.add(T.SequenceNotStored)
        tallies.add(T.NotStoredFieldUnreadable)
    }

    // ORCID: an assertion on the MENTION, the raw value kept.
    val orcidPath = path + ".ORCID"
    val orcid = m.get("ORCID") match {
      case None =>
        tallies.add(missing("ORCID"))
        None
      case Some(WNull) =>
        tallies.add(nul("ORCID"))
        None
      case Some(WString(s)) =>
        // 17 §10: any control character or a lone surrogate is INVALID_TEXT, tested before the
        // blank state (R-C6-2), so "\t" is INVALID_TEXT, not FIELD_BLANK_ORCID. Any other value the
        // assertion contract refuses, such as more than 512 units, is SCHEMA_FAILURE at its derive
        // (R-C4-1).
        if (!controlFree(s)) fail(SourceRejectReason.InvalidText, orcidPath)
        else if (Text.isBlank(s)) {
          tallies.add(blank("ORCID"))
          None
        } else Some(s)
      case Some(_) => fail(SourceRejectReason.MalformedField, orcidPath)
    }
    orcid.foreach { raw =>
      draft.assertions +=
        PendingAssertion(Subject.OfMention(i), IdentifierNamespace.Orcid, orcidPath, raw)
      if (SourceIdentifierNormalization.normalize(IdentifierNamespace.Orcid, raw).isEmpty)
        tallies.add(T.OrcidNotNormalized)
    }

    // authenticated-orcid: tallies only. Never mapped, never a reject (16 §2, R-C6-1): a string
    // value, even one holding U+0000 or an unpaired surrogate, is AUTHENTICATED_ORCID_UNREADABLE.
    m.get("authenticated-orcid") match {
      case None        => tallies.add(missing("AUTHENTICATED_ORCID"))
      case Some(WNull) => tallies.add(nul("AUTHENTICATED_ORCID"))
      case Some(v)     =>
        v match {
          case WBool(true)  => tallies.add(T.AuthenticatedOrcidTrue)
          case WBool(false) => tallies.add(T.AuthenticatedOrcidFalse)
          case _            => tallies.add(T.AuthenticatedOrcidUnreadable)
        }
        if (orcid.isEmpty) tallies.add(T.AuthenticatedOrcidWithoutOrcid)
    }

    // affiliation: the names in order, raw (F-6); a ROR `id` entry gives an assertion (F-7).
    val affiliationPath = path + ".affiliation"
    val affiliations = m.get("affiliation") match {
      case None =>
        tallies.add(missing("AFFILIATION"))
        Vector.empty
      case Some(WNull) =>
        tallies.add(nul("AFFILIATION"))
        Vector.empty
      case Some(WArray(items)) =>
        items.zipWithIndex.flatMap { case (item, k) =>
          val at = s"$affiliationPath[$k]"
          item match {
            case WNull =>
              tallies.add(T.NullMemberAffiliation)
              None
            case WObject(entry) => visitAffiliation(draft, tallies, entry, i, at)
            case _              => fail(SourceRejectReason.MalformedField, at)
          }
        }
      case Some(_) => fail(SourceRejectReason.MalformedField, affiliationPath)
    }

    // role: read-only. Only the crossref author role is expected; any other entry is counted.
    m.get("role") match {
      case None        => tallies.add(missing("ROLE"))
      case Some(WNull) =>
        tallies.add(T.RoleNotStored)
        tallies.add(nul("ROLE"))
      case Some(WArray(items)) =>
        items.zipWithIndex.foreach { case (item, k) =>
          val at = s"$path.role[$k]"
          item match {
            case WObject(entry) =>
              val e = entry.toMap
              Vector("vocabulary", "role").foreach(key =>
                e.get(key).foreach(checkText(_, at + "." + key))
              )
            case other => checkText(other, at)
          }
        }
        tallies.add(T.RoleNotStored)
        tallies.add(
          T.RoleNotAuthor,
          items.count {
            case WObject(entry) => entry.toMap != AuthorRole.toMap
            case _              => true
          }.toLong
        )
      case Some(v) =>
        checkText(v, path + ".role")
        tallies.add(T.RoleNotStored)
        tallies.add(T.NotStoredFieldUnreadable)
    }

    unmapped(tallies, fields, AuthorFields)
    draft.authors += PendingAuthor(derived.rawName, derived.normalizedName, affiliations)
    first
  }

  /** One affiliation entry: its name when it has a usable one, and its ROR assertions. */
  private def visitAffiliation(
      draft: Draft,
      tallies: CrossrefFieldTallies,
      entry: Vector[(String, WireValue)],
      i: Int,
      at: String
  ): Option[String] = {
    val m = entry.toMap
    val name = textValue(tallies, m.get("name"), at + ".name", "AFFILIATION_NAME")
    m.get("id") match {
      case None | Some(WNull)  => ()
      case Some(WArray(items)) =>
        items.zipWithIndex.foreach { case (item, n) =>
          val idPath = s"$at.id[$n]"
          item match {
            case WObject(fields) =>
              val f = fields.toMap
              f.get("id-type").foreach(checkText(_, idPath + ".id-type"))
              f.get("id-type") match {
                case Some(WString(RorIdType)) =>
                  f.get("id") match {
                    case Some(WString(raw)) =>
                      if (Text.isBlank(raw)) tallies.add(blank("AFFILIATION_ID"))
                      else if (!OpenAlexWorkAssembly.textAcceptable(raw))
                        // 16 §2: U+0000 or an unpaired surrogate. Any other value the assertion
                        // contract refuses is SCHEMA_FAILURE at its derive (R-C4-1).
                        fail(SourceRejectReason.InvalidText, idPath + ".id")
                      else
                        draft.assertions += PendingAssertion(
                          Subject.OfMention(i),
                          IdentifierNamespace.Ror,
                          idPath + ".id",
                          raw
                        )
                    case _ => fail(SourceRejectReason.MalformedField, idPath + ".id")
                  }
                case _ =>
                  f.get("id").foreach(checkText(_, idPath + ".id"))
                  tallies.add(T.AffiliationIdOtherType)
              }
              unmapped(tallies, fields, AffiliationIdFields)
            case _ => fail(SourceRejectReason.MalformedField, idPath)
          }
        }
      case Some(_) => fail(SourceRejectReason.MalformedField, at + ".id")
    }
    unmapped(tallies, entry, AffiliationFields)
    name
  }

  // ---- 4. the contract, then the bundle ---------------------------------------------------------

  private def schema[A](result: Either[Vector[ValidationError], A]): A =
    result.getOrElse(fail(SourceRejectReason.SchemaFailure))

  private def build(draft: Draft, base: CounterTally): CrossrefAccepted = {
    val source = schema(SourceRef.create(SourceType.Crossref, context.snapshot, draft.recordId))
    val provenance = schema(
      Provenance.create(
        context.job,
        Vector(source),
        None,
        context.runId,
        Some(PolicyVersion),
        None,
        None,
        None
      )
    )
    val venue = draft.venue.map { case (name, folded) =>
      val id = schema(StableIds.venueIdFromName(SourceType.Crossref, folded))
      val aggregate = schema(
        Provenance.create(
          context.job,
          Vector.empty,
          Some(venuePointer(id)),
          context.runId,
          Some(PolicyVersion),
          None,
          None,
          None
        )
      )
      schema(Venue.create(id, name, folded, None, Vector.empty, aggregate))
    }
    val mentions = draft.authors.toVector.zipWithIndex.map { case (a, i) =>
      val id = schema(StableIds.mentionId(draft.workId, i, a.rawName))
      schema(
        AuthorMention.create(
          id,
          draft.workId,
          i,
          a.rawName,
          a.normalizedName,
          None,
          Vector.empty,
          a.affiliations,
          provenance
        )
      )
    }
    val work = schema(
      WorkRecord.create(
        draft.workId,
        SourceType.Crossref,
        draft.recordId,
        draft.title,
        draft.normalizedTitle,
        draft.year,
        venue.map(_.venueId),
        Some(draft.recordId),
        None,
        draft.recordType,
        Vector.empty,
        mentions,
        None,
        provenance
      )
    )
    def subject(s: Subject): (SourceSubjectKind, String) =
      s match {
        case Subject.OfWork       => (SourceSubjectKind.Work, draft.workId.value)
        case Subject.OfMention(i) => (SourceSubjectKind.Mention, mentions(i).mentionId.value)
      }
    val assertions = draft.assertions.toVector.map { a =>
      val (kind, id) = subject(a.subject)
      schema(SourceIdentifierAssertion.derive(kind, id, a.namespace, a.path, a.raw, provenance))
    }
    val bundle = SourceBundle
      .render(work, assertions, Vector.empty, limits.maxBundleBytes.toLong)
      .getOrElse(fail(SourceRejectReason.BundleTooLarge))
    val counted = CrossrefCounters.Namespaces.foldLeft(
      base
        .add(CrossrefCounters.Accepted)
        .add(CrossrefCounters.Mentions, mentions.size.toLong)
        .add(
          if (work.year.isDefined) CrossrefCounters.YearPopulated else CrossrefCounters.YearAbsent
        )
        .add(
          if (work.venueId.isDefined) CrossrefCounters.VenuePopulated
          else CrossrefCounters.VenueAbsent
        )
        .add(CrossrefCounters.AuthorlessWorks, if (mentions.isEmpty) 1L else 0L)
    ) { case (tally, (namespace, name)) =>
      tally.add(name, assertions.count(_.namespace == namespace).toLong)
    }
    CrossrefAccepted(
      "W|" + draft.workId.value,
      bundle,
      venue.map(v => ("V|" + v.venueId.value) -> Venue.write(v)),
      counted
    )
  }

  // ---- rejects ----------------------------------------------------------------------------------

  // The excerpt of every CROSSREF reject is "" (17 §7), whatever the line holds, and each reject
  // counts REJECT_EXCERPT_SUPPRESSED. byteLength, sha256, offset, reason, fieldPath and key still
  // identify the line.
  private def rejected(
      r: CrossrefRejection,
      line: FramedLine,
      key: Option[String],
      base: CounterTally,
      tallies: CrossrefFieldTallies
  ): CrossrefRejected = {
    tallies.add(T.RejectExcerptSuppressed)
    SourceRejectRecord.create(
      r.reason,
      context.job,
      SourceType.Crossref,
      context.snapshot,
      context.runId,
      context.offsetBasis,
      line.offset,
      line.byteLength,
      line.sha256,
      "",
      r.fieldPath,
      key
    ) match {
      case Right(reject) =>
        val counted = base.add(CrossrefCounters.Rejected).add(CrossrefCounters.reject(r.reason))
        CrossrefRejected(
          reject,
          r.reason match {
            case SourceRejectReason.MissingId     => counted.add(CrossrefCounters.MissingKey)
            case SourceRejectReason.SchemaFailure => counted.add(CrossrefCounters.SchemaFailure)
            case _                                => counted
          }
        )
      // Every field above is validated or derived by this class, so this is a defect.
      case Left(errors) =>
        throw new IllegalStateException(
          "source-reject-v1 failed validation: " + errors.mkString("; ")
        )
    }
  }
}
