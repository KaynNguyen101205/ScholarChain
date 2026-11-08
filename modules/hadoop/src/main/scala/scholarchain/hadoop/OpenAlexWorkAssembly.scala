package scholarchain.hadoop

import java.nio.ByteBuffer
import java.nio.charset.{CharacterCodingException, CodingErrorAction, StandardCharsets}

import scala.collection.mutable.ArrayBuffer

import scholarchain.domain.{
  AuthorMention,
  ExternalId,
  IdentifierNamespace,
  Institution,
  InstitutionId,
  Limits,
  Provenance,
  RunId,
  ScoreText,
  SourceAssertionRules,
  SourceAssociation,
  SourceAssociationKind,
  SourceIdentifierAssertion,
  SourceIdentifierNormalization,
  SourceRef,
  SourceSubjectKind,
  SourceType,
  StableIds,
  Text,
  TextNormalization,
  Topic,
  TopicId,
  ValidationError,
  Venue,
  VenueId,
  WireJson,
  WireValue,
  WorkId,
  WorkRecord
}
import scholarchain.domain.WireValue.{WArray, WBool, WNull, WNumber, WObject, WString}

/** The record-level bounds of J02 (frozen design 08 §2). Each ends one line with a counted reject.
  */
final case class OpenAlexLimits(
    maxJsonDepth: Int,
    maxAuthorsPerWork: Int,
    maxArrayMembers: Int,
    maxAssertionsPerWork: Int,
    maxAssociationsPerWork: Int,
    maxBundleBytes: Int,
    maxRejectExcerptBytes: Int
) {
  require(maxJsonDepth > 0, "maxJsonDepth must be positive")
  require(maxAuthorsPerWork >= 0, "maxAuthorsPerWork must not be negative")
  require(maxArrayMembers >= 0, "maxArrayMembers must not be negative")
  require(maxAssertionsPerWork >= 0, "maxAssertionsPerWork must not be negative")
  require(maxAssociationsPerWork >= 0, "maxAssociationsPerWork must not be negative")
  require(maxBundleBytes > 0, "maxBundleBytes must be positive")
  require(maxRejectExcerptBytes >= 0, "maxRejectExcerptBytes must not be negative")
  require(
    maxRejectExcerptBytes <= SourceRejectRecord.MaxExcerptChars,
    "maxRejectExcerptBytes must not exceed " + SourceRejectRecord.MaxExcerptChars
  )
}

/** The run values a line's outcome depends on. None is a path, clock or host value. */
final class SourceAssemblyContext private (
    val job: String,
    val snapshot: String,
    val runId: RunId,
    val offsetBasis: OffsetBasis,
    val limits: OpenAlexLimits
)

object SourceAssemblyContext {
  def create(
      job: String,
      snapshot: String,
      runId: RunId,
      offsetBasis: OffsetBasis,
      limits: OpenAlexLimits
  ): Either[String, SourceAssemblyContext] =
    if (job == null || !Text.isToken(job)) Left("job must be a token")
    else if (snapshot == null || !Text.isToken(snapshot)) Left("snapshot must be a token")
    else if (runId == null || offsetBasis == null || limits == null) Left("a run value is null")
    else Right(new SourceAssemblyContext(job, snapshot, runId, offsetBasis, limits))
}

/** The result of one line. Exactly one exists per line, which makes `INPUT = ACCEPTED + REJECTED`
  * hold.
  */
sealed trait SourceOutcome {
  def counters: CounterTally
}

/** An accepted line: its `W|` key and bundle, its distinct `I|` and `T|` keys and lines, and, under
  * `openalex-slice-v2` only, its `V|` key and venue line when it has a venue.
  */
final case class AcceptedWork(
    workKey: String,
    bundle: String,
    institutions: Vector[(String, String)],
    topics: Vector[(String, String)],
    counters: CounterTally,
    venue: Option[(String, String)] = None
) extends SourceOutcome

final case class RejectedLine(reject: SourceRejectRecord, counters: CounterTally)
    extends SourceOutcome

/** Constants of the OpenAlex field rules. */
object OpenAlexWorkAssembly {

  /** The version label of the Phase 4C rules: no venue (`primary_location` is unmapped). It stays
    * readable downstream, and it is still produced on request (run parameter `openAlexPolicy`),
    * because the candidate run accepts only this label (Phase 4 closure, 4C-HE-1).
    */
  val PolicyVersionV1 = "openalex-slice-v1"

  /** The version label of the current rules, written to every record's provenance: the v1 rules
    * plus the venue from `primary_location.source` (Phase 4 closure, 4C-HE-1). The default.
    */
  val PolicyVersion = "openalex-slice-v2"

  /** Every OpenAlex label J02 can produce and J03 accepts, oldest first. */
  val PolicyVersions: Vector[String] = Vector(PolicyVersionV1, PolicyVersion)

  /** The OpenAlex label a `blocking-key-v1` candidate run accepts: `candidate-features-v1` WORK
    * catalog entry 17 (`venue.equal`) assumes an OpenAlex `venueId` of None, so the v1 pin stays at
    * v1. A `blocking-key-v2` run accepts `openalex-slice-v2` only, the `openalex-slice` entry of
    * `BlockingPolicy.bindingFor` (BK2 section 10, PC-23); see `CandidateLabel.openAlexPinOf`.
    */
  val CandidatePolicyVersion: String = PolicyVersionV1

  /** True when `policy` maps the venue. */
  def mapsVenue(policy: String): Boolean = policy == PolicyVersion

  /** The top-level keys a policy reads; every other key is `UNMAPPED_TOP_LEVEL_FIELD`. */
  def topLevelFields(policy: String): Set[String] =
    if (mapsVenue(policy)) TopLevelFields + "primary_location" else TopLevelFields

  /** The v1 top-level keys. */
  val TopLevelFields: Set[String] = Set(
    "id",
    "ids",
    "doi",
    "title",
    "display_name",
    "type",
    "publication_year",
    "authorships",
    "primary_topic",
    "topics",
    "abstract_inverted_index",
    "is_xpac"
  )

  val AuthorshipFields: Set[String] =
    Set("author", "raw_author_name", "raw_affiliation_strings", "raw_orcid", "institutions")
  val AuthorFields: Set[String] = Set("id", "display_name", "orcid", "observed_orcids")
  val InstitutionFields: Set[String] = Set("id", "ror", "display_name")
  val TopicFields: Set[String] = Set("id", "display_name", "score")

  /** v2 only: the keys read in `primary_location` and in `primary_location.source`. */
  val PrimaryLocationFields: Set[String] = Set("source")
  val VenueSourceFields: Set[String] = Set("id", "display_name")

  /** The URL prefix of an OpenAlex source ID, as observed in the tracked API sample. */
  val SourceIdUrlPrefix: String = "https://openalex.org/"

  /** The bare `S<digits>` token of an OpenAlex source ID, given in the bare form or after exactly
    * [[SourceIdUrlPrefix]]. Anything else is None: `http`, another host, a trailing slash, a lower
    * case `s` or any other letter. A hadoop-level rule for the venue's `externalIds` only; it is
    * not an identifier assertion and not core normalization.
    */
  def sourceToken(raw: String): Option[String] = {
    val bare =
      if (raw.startsWith(SourceIdUrlPrefix)) raw.substring(SourceIdUrlPrefix.length) else raw
    val shaped =
      bare.length >= 2 && bare.length <= Limits.MaxTokenLength && bare.charAt(0) == 'S' &&
        (1 until bare.length).forall { i =>
          val c = bare.charAt(i)
          c >= '0' && c <= '9'
        }
    if (shaped) Some(bare) else None
  }

  /** `sourcesPointer` of an OpenAlex venue: the join on `WorkRecord.venueId` in this run's `works`,
    * or, for a venue seen only in conflicted works, in `conflicts`.
    */
  def venuePointer(id: VenueId): String = "works-by-venueId:" + id.value

  /** The key grammar of `SourcePath`. An `ids` key outside it cannot be kept in a path. */
  val IdsKey: scala.util.matching.Regex = "[A-Za-z_][A-Za-z0-9_-]{0,63}".r

  /** The named `ids` keys, with their namespace and tally field. Any other key is
    * `openalex-ids-other`.
    */
  val NamedIds: Vector[(String, IdentifierNamespace, String)] = Vector(
    ("openalex", IdentifierNamespace.OpenAlexWork, "IDS_OPENALEX"),
    ("doi", IdentifierNamespace.Doi, "IDS_DOI"),
    ("mag", IdentifierNamespace.Mag, "IDS_MAG"),
    ("pmid", IdentifierNamespace.Pmid, "IDS_PMID"),
    ("pmcid", IdentifierNamespace.Pmcid, "IDS_PMCID")
  )

  /** `sourcesPointer` of an institution or topic record: the join on `toId` in this run's
    * `associations`, or, for an entity seen only in conflicted works, in `conflicts` (RR6).
    */
  def entityPointer(id: String): String = "associations-by-toId:" + id

  /** True when every byte is JSON whitespace other than LF: space, tab or CR. */
  def isBlankLine(bytes: Array[Byte]): Boolean =
    bytes.forall(b => b == ' '.toByte || b == '\t'.toByte || b == '\r'.toByte)

  /** True when the line starts with the UTF-8 byte order mark. */
  def startsWithBom(bytes: Array[Byte]): Boolean =
    bytes.length >= 3 && (bytes(0) & 0xff) == 0xef && (bytes(1) & 0xff) == 0xbb &&
      (bytes(2) & 0xff) == 0xbf

  /** True when JSON nesting passes `max`, counted outside strings. One pass, no allocation. */
  def depthExceeds(bytes: Array[Byte], max: Int): Boolean = {
    var depth = 0
    var inString = false
    var escaped = false
    var i = 0
    var over = false
    while (!over && i < bytes.length) {
      val b = bytes(i)
      if (inString) {
        if (escaped) escaped = false
        else if (b == '\\'.toByte) escaped = true
        else if (b == '"'.toByte) inString = false
      } else if (b == '"'.toByte) inString = true
      else if (b == '{'.toByte || b == '['.toByte) {
        depth += 1
        if (depth > max) over = true
      } else if (b == '}'.toByte || b == ']'.toByte) depth -= 1
      i += 1
    }
    over
  }

  /** Strict UTF-8: a malformed or unmappable sequence is a Left, and nothing is replaced. */
  def strictUtf8(bytes: Array[Byte]): Option[String] =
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

  /** A text-class value: only U+0000 and an unpaired surrogate are refused (08 §3). */
  def textAcceptable(s: String): Boolean = Text.isWellFormed(s) && s.indexOf('\u0000') < 0
}

// One rejection, raised inside the field visit and caught by `assemble`. It carries no stack.
private final class Rejection(val reason: SourceRejectReason, val fieldPath: Option[String])
    extends RuntimeException(null, null, false, false)

/** Turns one framed line into an accepted work bundle or a counted reject (frozen design 08 §3).
  * Create one per task. The checks run in exactly one order, and the first failure wins:
  *   1. line level; 2. pre-count bounds; 3. the field visit; 4. the contract, then the bundle.
  *
  * Tallies go to `tallies` as fields are visited, also on lines that are later rejected. A line
  * emits `W|`, `I|` and `T|` values only once the whole bundle has passed every check.
  *
  * Nothing here decides an identity. An ORCID, a DOI or an OpenAlex author ID is a provider
  * assertion, and no winner is chosen among candidates.
  */
final class OpenAlexWorkAssembler(
    context: SourceAssemblyContext,
    policy: String = OpenAlexWorkAssembly.PolicyVersion
) {
  import OpenAlexWorkAssembly.*

  require(PolicyVersions.contains(policy), "not an OpenAlex J02 policy label")

  private val limits = context.limits
  private val venueMapped = mapsVenue(policy)
  private val topFields = topLevelFields(policy)

  private def fail(reason: SourceRejectReason, path: String = null): Nothing =
    throw new Rejection(reason, Option(path))

  private enum Subject {
    case OfWork
    case OfMention(index: Int)
    case OfInstitution(id: InstitutionId)
    case OfTopic(id: TopicId)
  }

  private final case class PendingAssertion(
      subject: Subject,
      namespace: IdentifierNamespace,
      path: String,
      raw: String
  )

  private final case class PendingAssociation(
      kind: SourceAssociationKind,
      from: Subject,
      to: String,
      path: String,
      score: Option[String]
  )

  private final case class PendingAuthor(
      rawName: String,
      folded: String,
      affiliations: Vector[String]
  )

  // The facts a field visit collects. Mutable, one per line.
  private final class Draft(val workId: WorkId, val bareW: String) {
    var title: String = null
    var normalizedTitle: String = null
    var year: Option[Int] = None
    var recordType: Option[String] = None
    val doiRaws = ArrayBuffer.empty[String]
    val assertions = ArrayBuffer.empty[PendingAssertion]
    val associations = ArrayBuffer.empty[PendingAssociation]
    val authors = ArrayBuffer.empty[PendingAuthor]
    val institutions = ArrayBuffer.empty[(InstitutionId, String, String)]
    val topics = ArrayBuffer.empty[(TopicId, String, String)]
    // v2: (display name, folded name, bare source token) of `primary_location.source`.
    var venue: Option[(String, String, Option[String])] = None
  }

  /** The outcome of one line. It throws only on a defect in this code. */
  def assemble(line: FramedLine, tallies: FieldTallies): SourceOutcome = {
    val base = {
      val counted = CounterTally.empty.add(SourceCounters.Input)
      if (line.finalNewline) counted else counted.add(SourceCounters.NoFinalNewline)
    }
    var keyHint: Option[String] = None
    try {
      if (line.oversize) fail(SourceRejectReason.RecordTooLarge)
      val bytes = line.retained
      if (isBlankLine(bytes)) fail(SourceRejectReason.BlankLine)
      if (startsWithBom(bytes)) fail(SourceRejectReason.InvalidEncoding)
      val text = strictUtf8(bytes).getOrElse(fail(SourceRejectReason.InvalidEncoding))
      if (depthExceeds(bytes, limits.maxJsonDepth)) fail(SourceRejectReason.JsonTooDeep)
      val tree = WireJson.parse(text).getOrElse(fail(SourceRejectReason.MalformedJson))
      val root = tree match {
        case WObject(fields) => fields
        case _               => fail(SourceRejectReason.NotAJsonObject)
      }
      keyHint = root.collectFirst {
        case ("id", WString(s)) if s.length <= Limits.MaxTokenLength && Text.isWellFormed(s) => s
      }
      val top = root.toMap
      precount(top)
      val draft = visit(root, top, tallies)
      build(draft, base)
    } catch { case r: Rejection => rejected(r, line, keyHint, base) }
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

  private def isString(value: Option[WireValue]): Long =
    value match {
      case Some(WString(_)) => 1L
      case _                => 0L
    }

  private def precount(top: Map[String, WireValue]): Unit = {
    val authorships = arrayOf(top.get("authorships"))
    if (authorships.size > limits.maxAuthorsPerWork)
      fail(SourceRejectReason.TooManyAuthors, "authorships")
    val authorshipObjects = authorships.map {
      case WObject(fields) => fields.toMap
      case _               => Map.empty[String, WireValue]
    }
    val ids = top.get("ids") match {
      case Some(WObject(fields)) => fields
      case _                     => Vector.empty
    }
    val topics = arrayOf(top.get("topics"))
    val arrays: Iterator[(Int, String)] =
      Iterator((ids.size, "ids"), (topics.size, "topics")) ++
        authorshipObjects.iterator.zipWithIndex.flatMap { case (a, i) =>
          Iterator(
            (
              arrayOf(objectOf(a.get("author")).get("observed_orcids")).size,
              s"authorships[$i].author.observed_orcids"
            ),
            (
              arrayOf(a.get("raw_affiliation_strings")).size,
              s"authorships[$i].raw_affiliation_strings"
            ),
            (arrayOf(a.get("institutions")).size, s"authorships[$i].institutions")
          )
        }
    arrays
      .find(_._1 > limits.maxArrayMembers)
      .foreach(found => fail(SourceRejectReason.TooManyArrayMembers, found._2))
    var assertions = isString(top.get("id")) + isString(top.get("doi")) +
      ids.count(_._2.isInstanceOf[WString]).toLong
    authorshipObjects.foreach { a =>
      val author = objectOf(a.get("author"))
      assertions += isString(author.get("id")) + isString(author.get("orcid")) +
        arrayOf(author.get("observed_orcids")).count(_.isInstanceOf[WString]).toLong +
        isString(a.get("raw_orcid"))
      arrayOf(a.get("institutions")).foreach {
        case WObject(fields) =>
          val m = fields.toMap
          assertions += isString(m.get("id")) + isString(m.get("ror"))
        case _ => ()
      }
    }
    assertions += isString(objectOf(top.get("primary_topic")).get("id"))
    topics.foreach {
      case WObject(fields) => assertions += isString(fields.toMap.get("id"))
      case _               => ()
    }
    if (assertions > limits.maxAssertionsPerWork.toLong)
      fail(SourceRejectReason.TooManyAssertions)
    val associations =
      authorshipObjects.map(a => arrayOf(a.get("institutions")).size.toLong).sum +
        topics.size.toLong +
        (top.get("primary_topic") match {
          case Some(WObject(_)) => 1L
          case _                => 0L
        })
    if (associations > limits.maxAssociationsPerWork.toLong)
      fail(SourceRejectReason.TooManyAssociations)
  }

  // ---- 3. the field visit ----------------------------------------------------------------------

  private def unmapped(
      tallies: FieldTallies,
      fields: Vector[(String, WireValue)],
      known: Set[String]
  ): Unit =
    tallies.add(FieldTally.UnmappedNestedField, fields.count(f => !known(f._1)).toLong)

  // ID class: missing, null and blank are tallies; then the contract's raw-value rules.
  private def idValue(
      tallies: FieldTallies,
      value: Option[WireValue],
      path: String,
      field: String
  ): Option[String] =
    value match {
      case None =>
        tallies.add(FieldTally.missing(field))
        None
      case Some(WNull) =>
        tallies.add(FieldTally.nul(field))
        None
      case Some(WString(s)) =>
        if (Text.isBlank(s)) {
          tallies.add(FieldTally.blank(field))
          None
        } else if (SourceAssertionRules.rawValueProblem(s).isDefined)
          fail(SourceRejectReason.InvalidText, path)
        else Some(s)
      case Some(_) => fail(SourceRejectReason.MalformedField, path)
    }

  // Text class: missing, null and blank are tallies; only U+0000 or an unpaired surrogate rejects.
  private def textValue(
      tallies: FieldTallies,
      value: Option[WireValue],
      path: String,
      field: String
  ): Option[String] =
    value match {
      case None =>
        tallies.add(FieldTally.missing(field))
        None
      case Some(WNull) =>
        tallies.add(FieldTally.nul(field))
        None
      case Some(WString(s)) =>
        if (!textAcceptable(s)) fail(SourceRejectReason.InvalidText, path)
        else if (Text.isBlank(s) || TextNormalization.folded(s).isLeft) {
          tallies.add(FieldTally.blank(field))
          None
        } else Some(s)
      case Some(_) => fail(SourceRejectReason.MalformedField, path)
    }

  private def objectValue(
      tallies: FieldTallies,
      value: Option[WireValue],
      path: String,
      field: String
  ): Option[Vector[(String, WireValue)]] =
    value match {
      case None =>
        tallies.add(FieldTally.missing(field))
        None
      case Some(WNull) =>
        tallies.add(FieldTally.nul(field))
        None
      case Some(WObject(fields)) => Some(fields)
      case Some(_)               => fail(SourceRejectReason.MalformedField, path)
    }

  private def arrayValue(
      tallies: FieldTallies,
      value: Option[WireValue],
      path: String,
      field: String
  ): Option[Vector[WireValue]] =
    value match {
      case None =>
        tallies.add(FieldTally.missing(field))
        None
      case Some(WNull) =>
        tallies.add(FieldTally.nul(field))
        None
      case Some(WArray(items)) => Some(items)
      case Some(_)             => fail(SourceRejectReason.MalformedField, path)
    }

  private def normalized(namespace: IdentifierNamespace, raw: String): Option[String] =
    SourceIdentifierNormalization.normalize(namespace, raw)

  private def visit(
      root: Vector[(String, WireValue)],
      top: Map[String, WireValue],
      tallies: FieldTallies
  ): Draft = {
    tallies.add(
      FieldTally.UnmappedTopLevelField,
      root.count(f => !topFields(f._1)).toLong
    )
    // id: the work anchor. Only this field rejects on the provider grammar.
    val rawId = top.get("id") match {
      case None | Some(WNull) => fail(SourceRejectReason.MissingId, "id")
      case Some(WString(s))   =>
        if (Text.isBlank(s)) fail(SourceRejectReason.MissingId, "id")
        else if (SourceAssertionRules.rawValueProblem(s).isDefined)
          fail(SourceRejectReason.InvalidText, "id")
        else s
      case Some(_) => fail(SourceRejectReason.MalformedField, "id")
    }
    val workId =
      StableIds.openAlexWorkId(rawId).getOrElse(fail(SourceRejectReason.InvalidAnchor, "id"))
    val bareW = workId.value.substring(workId.value.indexOf(':') + 1)
    val draft = new Draft(workId, bareW)
    draft.assertions += PendingAssertion(
      Subject.OfWork,
      IdentifierNamespace.OpenAlexWork,
      "id",
      rawId
    )

    // ids, members in document order.
    objectValue(tallies, top.get("ids"), "ids", "IDS").foreach { members =>
      NamedIds.foreach { case (key, _, field) =>
        if (!members.exists(_._1 == key)) tallies.add(FieldTally.missing(field))
      }
      members.foreach { case (key, value) =>
        if (!IdsKey.matches(key)) fail(SourceRejectReason.MalformedField, "ids")
        val (namespace, field) = NamedIds
          .collectFirst { case (`key`, ns, f) => (ns, f) }
          .getOrElse((IdentifierNamespace.OpenAlexIdsOther, "IDS_OTHER"))
        val path = "ids." + key
        idValue(tallies, Some(value), path, field).foreach { raw =>
          draft.assertions += PendingAssertion(Subject.OfWork, namespace, path, raw)
          if (namespace == IdentifierNamespace.OpenAlexWork) {
            val n = normalized(namespace, raw)
            if (n.isEmpty) tallies.add(FieldTally.IdsOpenAlexNotNormalized)
            if (!n.contains(bareW)) tallies.add(FieldTally.IdsOpenAlexDiffers)
          } else if (namespace == IdentifierNamespace.Doi) {
            draft.doiRaws += raw
            if (normalized(namespace, raw).isEmpty) tallies.add(FieldTally.DoiNotNormalized)
          }
        }
      }
    }

    // title: no fallback to display_name.
    top.get("title") match {
      case None | Some(WNull) => fail(SourceRejectReason.MissingTitle, "title")
      case Some(WString(s))   =>
        if (!textAcceptable(s)) fail(SourceRejectReason.InvalidText, "title")
        else
          TextNormalization.folded(s) match {
            case Right(folded) if !Text.isBlank(s) =>
              draft.title = s
              draft.normalizedTitle = folded
            case _ => fail(SourceRejectReason.MissingTitle, "title")
          }
      case Some(_) => fail(SourceRejectReason.MalformedField, "title")
    }

    textValue(tallies, top.get("display_name"), "display_name", "DISPLAY_NAME").foreach { name =>
      if (name != draft.title) tallies.add(FieldTally.TitleDisplayNameDiffers)
    }
    draft.recordType = textValue(tallies, top.get("type"), "type", "TYPE")

    draft.year = top.get("publication_year") match {
      case None =>
        tallies.add(FieldTally.missing("PUBLICATION_YEAR"))
        None
      case Some(WNull) =>
        tallies.add(FieldTally.nul("PUBLICATION_YEAR"))
        None
      case Some(WNumber(text)) =>
        val fourDigits = text.length == 4 && text.forall(c => c >= '0' && c <= '9')
        if (!fourDigits) fail(SourceRejectReason.InvalidYear, "publication_year")
        val number = text.toInt
        if (number < Limits.MinYear || number > Limits.MaxYear)
          fail(SourceRejectReason.InvalidYear, "publication_year")
        Some(number)
      case Some(_) => fail(SourceRejectReason.MalformedField, "publication_year")
    }

    idValue(tallies, top.get("doi"), "doi", "DOI").foreach { raw =>
      draft.assertions += PendingAssertion(Subject.OfWork, IdentifierNamespace.Doi, "doi", raw)
      draft.doiRaws += raw
      if (normalized(IdentifierNamespace.Doi, raw).isEmpty) tallies.add(FieldTally.DoiNotNormalized)
    }

    arrayValue(tallies, top.get("authorships"), "authorships", "AUTHORSHIPS") match {
      case None        => tallies.add(FieldTally.ZeroAuthorWork)
      case Some(items) =>
        if (items.isEmpty) tallies.add(FieldTally.ZeroAuthorWork)
        items.zipWithIndex.foreach { case (item, i) =>
          val path = s"authorships[$i]"
          item match {
            case WObject(fields) => visitAuthorship(draft, tallies, fields, i, path)
            // A null member is malformed too, because a position must equal its array index.
            case _ => fail(SourceRejectReason.MalformedField, path)
          }
        }
    }

    objectValue(tallies, top.get("primary_topic"), "primary_topic", "PRIMARY_TOPIC").foreach {
      fields =>
        visitTopic(
          draft,
          tallies,
          fields,
          "primary_topic",
          SourceAssociationKind.WorkPrimaryTopic,
          None
        )
    }
    val seenTopics = scala.collection.mutable.Set.empty[String]
    arrayValue(tallies, top.get("topics"), "topics", "TOPICS").foreach { items =>
      items.zipWithIndex.foreach { case (item, k) =>
        val path = s"topics[$k]"
        item match {
          case WNull           => tallies.add(FieldTally.NullMemberTopics)
          case WObject(fields) =>
            visitTopic(
              draft,
              tallies,
              fields,
              path,
              SourceAssociationKind.WorkTopic,
              Some(seenTopics)
            )
          case _ => fail(SourceRejectReason.MalformedField, path)
        }
      }
    }

    if (venueMapped) visitPrimaryLocation(draft, tallies, top)

    top.get("abstract_inverted_index").foreach {
      case WNull => ()
      case _     => tallies.add(FieldTally.AbstractNotProcessed)
    }
    top.get("is_xpac").foreach {
      case WBool(true)  => tallies.add(FieldTally.XpacWork)
      case WBool(false) => ()
      case _            => tallies.add(FieldTally.XpacFlagUnreadable)
    }
    draft
  }

  private def visitAuthorship(
      draft: Draft,
      tallies: FieldTallies,
      fields: Vector[(String, WireValue)],
      i: Int,
      path: String
  ): Unit = {
    val m = fields.toMap
    unmapped(tallies, fields, AuthorshipFields)
    val author = objectValue(tallies, m.get("author"), path + ".author", "AUTHOR")
    val am = author.map(_.toMap).getOrElse(Map.empty[String, WireValue])
    author.foreach(a => unmapped(tallies, a, AuthorFields))
    val orcids = ArrayBuffer.empty[String]
    def orcid(raw: String, at: String): Unit = {
      draft.assertions += PendingAssertion(Subject.OfMention(i), IdentifierNamespace.Orcid, at, raw)
      normalized(IdentifierNamespace.Orcid, raw) match {
        case Some(bare) => orcids += bare
        case None       => tallies.add(FieldTally.OrcidNotNormalized)
      }
    }
    if (author.isDefined) {
      val idPath = path + ".author.id"
      idValue(tallies, am.get("id"), idPath, "AUTHOR_ID").foreach { raw =>
        draft.assertions +=
          PendingAssertion(Subject.OfMention(i), IdentifierNamespace.OpenAlexAuthor, idPath, raw)
        if (normalized(IdentifierNamespace.OpenAlexAuthor, raw).isEmpty)
          tallies.add(FieldTally.AuthorIdNotNormalized)
      }
      val orcidPath = path + ".author.orcid"
      idValue(tallies, am.get("orcid"), orcidPath, "AUTHOR_ORCID").foreach(orcid(_, orcidPath))
      val observedPath = path + ".author.observed_orcids"
      arrayValue(tallies, am.get("observed_orcids"), observedPath, "OBSERVED_ORCIDS").foreach {
        items =>
          items.zipWithIndex.foreach { case (item, k) =>
            val at = s"$observedPath[$k]"
            item match {
              case WNull => tallies.add(FieldTally.NullMemberObservedOrcids)
              case other =>
                idValue(tallies, Some(other), at, "OBSERVED_ORCID").foreach(orcid(_, at))
            }
          }
      }
    }
    val rawOrcidPath = path + ".raw_orcid"
    idValue(tallies, m.get("raw_orcid"), rawOrcidPath, "RAW_ORCID").foreach(orcid(_, rawOrcidPath))
    if (orcids.distinct.size > 1) tallies.add(FieldTally.MultiOrcidCandidate)

    val rawName =
      textValue(tallies, m.get("raw_author_name"), path + ".raw_author_name", "RAW_AUTHOR_NAME")
    val displayName =
      if (author.isEmpty) None
      else
        textValue(
          tallies,
          am.get("display_name"),
          path + ".author.display_name",
          "AUTHOR_DISPLAY_NAME"
        )
    val name = rawName match {
      case Some(value) => value
      case None        =>
        displayName match {
          case Some(value) =>
            tallies.add(FieldTally.RawNameFallback)
            value
          case None => fail(SourceRejectReason.BlankAuthor, path + ".raw_author_name")
        }
    }
    val folded = TextNormalization
      .folded(name)
      .getOrElse(fail(SourceRejectReason.BlankAuthor, path + ".raw_author_name"))

    val affiliationsPath = path + ".raw_affiliation_strings"
    val affiliations = arrayValue(
      tallies,
      m.get("raw_affiliation_strings"),
      affiliationsPath,
      "RAW_AFFILIATION_STRINGS"
    ).getOrElse(Vector.empty).zipWithIndex.flatMap { case (item, k) =>
      val at = s"$affiliationsPath[$k]"
      item match {
        case WNull =>
          tallies.add(FieldTally.NullMemberRawAffiliationStrings)
          None
        case WString(s) =>
          if (!textAcceptable(s)) fail(SourceRejectReason.InvalidText, at)
          else if (Text.isBlank(s)) {
            tallies.add(FieldTally.BlankMemberRawAffiliationStrings)
            None
          } else Some(s)
        case _ => fail(SourceRejectReason.MalformedField, at)
      }
    }
    draft.authors += PendingAuthor(name, folded, affiliations)

    val seen = scala.collection.mutable.Set.empty[String]
    val institutionsPath = path + ".institutions"
    arrayValue(tallies, m.get("institutions"), institutionsPath, "INSTITUTIONS").foreach { items =>
      items.zipWithIndex.foreach { case (item, j) =>
        val at = s"$institutionsPath[$j]"
        item match {
          case WNull           => tallies.add(FieldTally.NullMemberInstitutions)
          case WObject(fields) => visitInstitution(draft, tallies, fields, i, at, seen)
          case _               => fail(SourceRejectReason.MalformedField, at)
        }
      }
    }
  }

  private def visitInstitution(
      draft: Draft,
      tallies: FieldTallies,
      fields: Vector[(String, WireValue)],
      i: Int,
      path: String,
      seen: scala.collection.mutable.Set[String]
  ): Unit = {
    val m = fields.toMap
    unmapped(tallies, fields, InstitutionFields)
    val idPath = path + ".id"
    val rawId = idValue(tallies, m.get("id"), idPath, "INSTITUTION_ID")
    val institutionId = rawId.flatMap(raw => StableIds.openAlexInstitutionId(raw).toOption)
    rawId.foreach { raw =>
      institutionId match {
        case Some(id) =>
          draft.assertions += PendingAssertion(
            Subject.OfInstitution(id),
            IdentifierNamespace.OpenAlexInstitution,
            idPath,
            raw
          )
        case None =>
          tallies.add(FieldTally.InstitutionIdNotNormalized)
          draft.assertions += PendingAssertion(
            Subject.OfMention(i),
            IdentifierNamespace.OpenAlexInstitution,
            idPath,
            raw
          )
      }
    }
    val rorPath = path + ".ror"
    idValue(tallies, m.get("ror"), rorPath, "INSTITUTION_ROR").foreach { raw =>
      val subject = institutionId.fold[Subject](Subject.OfMention(i))(Subject.OfInstitution(_))
      draft.assertions += PendingAssertion(subject, IdentifierNamespace.Ror, rorPath, raw)
    }
    val name =
      textValue(tallies, m.get("display_name"), path + ".display_name", "INSTITUTION_DISPLAY_NAME")
    institutionId.foreach { id =>
      if (!seen.add(id.value)) tallies.add(FieldTally.RepeatedAssociationTarget)
      draft.associations += PendingAssociation(
        SourceAssociationKind.MentionInstitution,
        Subject.OfMention(i),
        id.value,
        path,
        None
      )
      name.foreach { n =>
        TextNormalization.folded(n).foreach(folded => draft.institutions += ((id, n, folded)))
      }
    }
  }

  // v2 only. `primary_location` and its `source` are objects or null; the source `id` is ID class
  // (its wrong type, blank and raw-value rules as for every ID field) and `display_name` text
  // class. A usable display name gives the venue; the source ID gives its one `openalex`
  // external ID, or, when it is absent, null, blank or not `S<digits>`, none, with the tally
  // SOURCE_ID_MISSING_OR_MALFORMED. Nothing here rejects except a wrong type or bad text.
  private def visitPrimaryLocation(
      draft: Draft,
      tallies: FieldTallies,
      top: Map[String, WireValue]
  ): Unit =
    objectValue(tallies, top.get("primary_location"), "primary_location", "PRIMARY_LOCATION")
      .foreach { location =>
        unmapped(tallies, location, PrimaryLocationFields)
        val path = "primary_location.source"
        objectValue(tallies, location.toMap.get("source"), path, "PRIMARY_LOCATION_SOURCE")
          .foreach { source =>
            unmapped(tallies, source, VenueSourceFields)
            val m = source.toMap
            val token =
              idValue(tallies, m.get("id"), path + ".id", "SOURCE_ID").flatMap(sourceToken)
            textValue(tallies, m.get("display_name"), path + ".display_name", "SOURCE_DISPLAY_NAME")
              .foreach { name =>
                TextNormalization.folded(name).foreach { folded =>
                  if (token.isEmpty) tallies.add(FieldTally.SourceIdMissingOrMalformed)
                  draft.venue = Some((name, folded, token))
                }
              }
          }
      }

  private def visitTopic(
      draft: Draft,
      tallies: FieldTallies,
      fields: Vector[(String, WireValue)],
      path: String,
      kind: SourceAssociationKind,
      seen: Option[scala.collection.mutable.Set[String]]
  ): Unit = {
    val m = fields.toMap
    unmapped(tallies, fields, TopicFields)
    val idPath = path + ".id"
    val rawId = idValue(tallies, m.get("id"), idPath, "TOPIC_ID")
    val topicId = rawId.flatMap(raw => StableIds.openAlexTopicId(raw).toOption)
    rawId.foreach { raw =>
      topicId match {
        case Some(id) =>
          draft.assertions +=
            PendingAssertion(Subject.OfTopic(id), IdentifierNamespace.OpenAlexTopic, idPath, raw)
        case None =>
          tallies.add(FieldTally.TopicIdNotNormalized)
          draft.assertions +=
            PendingAssertion(Subject.OfWork, IdentifierNamespace.OpenAlexTopic, idPath, raw)
      }
    }
    val name =
      textValue(tallies, m.get("display_name"), path + ".display_name", "TOPIC_DISPLAY_NAME")
    val score = m.get("score") match {
      case None =>
        tallies.add(FieldTally.missing("TOPIC_SCORE"))
        None
      case Some(WNull) =>
        tallies.add(FieldTally.nul("TOPIC_SCORE"))
        None
      case Some(WNumber(text)) =>
        if (text.length > ScoreText.MaxLength || !ScoreText.isValid(text))
          fail(SourceRejectReason.MalformedField, path + ".score")
        Some(text)
      case Some(_) => fail(SourceRejectReason.MalformedField, path + ".score")
    }
    topicId match {
      case Some(id) =>
        seen.foreach(s => if (!s.add(id.value)) tallies.add(FieldTally.RepeatedAssociationTarget))
        draft.associations += PendingAssociation(kind, Subject.OfWork, id.value, path, score)
        name.foreach { n =>
          TextNormalization.folded(n).foreach(folded => draft.topics += ((id, n, folded)))
        }
      case None => if (score.isDefined) tallies.add(FieldTally.TopicScoreDropped)
    }
  }

  // ---- 4. the contract, then the bundle ---------------------------------------------------------

  private def schema[A](result: Either[Vector[ValidationError], A]): A =
    result.getOrElse(fail(SourceRejectReason.SchemaFailure))

  private def build(draft: Draft, base: CounterTally): AcceptedWork = {
    val source = schema(SourceRef.create(SourceType.OpenAlex, context.snapshot, draft.bareW))
    val provenance = schema(
      Provenance.create(
        context.job,
        Vector(source),
        None,
        context.runId,
        Some(policy),
        None,
        None,
        None
      )
    )
    val venue = draft.venue.map { case (name, folded, token) =>
      val id = schema(StableIds.venueIdFromName(SourceType.OpenAlex, folded))
      val pointer = schema(
        Provenance.create(
          context.job,
          Vector.empty,
          Some(venuePointer(id)),
          context.runId,
          Some(policy),
          None,
          None,
          None
        )
      )
      val externalIds =
        token.map(t => schema(ExternalId.create(ExternalId.OpenAlexNamespace, t))).toVector
      schema(Venue.create(id, name, folded, None, externalIds, pointer))
    }
    val mentions = draft.authors.toVector.zipWithIndex.map { case (a, i) =>
      val id = schema(StableIds.mentionId(draft.workId, i, a.rawName))
      schema(
        AuthorMention.create(
          id,
          draft.workId,
          i,
          a.rawName,
          a.folded,
          None,
          Vector.empty,
          a.affiliations,
          provenance
        )
      )
    }
    val doi = DoiOutcome.decide(LinkInspection.of(draft.doiRaws.toVector).distinctShaped)
    val work = schema(
      WorkRecord.create(
        draft.workId,
        SourceType.OpenAlex,
        draft.bareW,
        draft.title,
        draft.normalizedTitle,
        draft.year,
        venue.map(_.venueId),
        doi match {
          case DoiOutcome.Populated(value) => Some(value)
          case _                           => None
        },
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
        case Subject.OfWork            => (SourceSubjectKind.Work, draft.workId.value)
        case Subject.OfMention(i)      => (SourceSubjectKind.Mention, mentions(i).mentionId.value)
        case Subject.OfInstitution(id) => (SourceSubjectKind.Institution, id.value)
        case Subject.OfTopic(id)       => (SourceSubjectKind.Topic, id.value)
      }
    val assertions = draft.assertions.toVector.map { a =>
      val (kind, id) = subject(a.subject)
      schema(SourceIdentifierAssertion.derive(kind, id, a.namespace, a.path, a.raw, provenance))
    }
    val associations = draft.associations.toVector.map { a =>
      schema(
        SourceAssociation.derive(a.kind, subject(a.from)._2, a.to, a.path, a.score, provenance)
      )
    }
    def pointerProvenance(id: String): Provenance =
      schema(
        Provenance.create(
          context.job,
          Vector.empty,
          Some(entityPointer(id)),
          context.runId,
          Some(policy),
          None,
          None,
          None
        )
      )
    val institutions = draft.institutions.toVector.map { case (id, name, folded) =>
      ("I|" + id.value) -> Institution.write(
        schema(
          Institution.create(id, name, folded, None, Vector.empty, pointerProvenance(id.value))
        )
      )
    }.distinct
    val topics = draft.topics.toVector.map { case (id, name, folded) =>
      ("T|" + id.value) -> Topic.write(
        schema(Topic.create(id, name, folded, Vector.empty, pointerProvenance(id.value)))
      )
    }.distinct
    val bundle = SourceBundle
      .render(work, assertions, associations, limits.maxBundleBytes.toLong)
      .getOrElse(fail(SourceRejectReason.BundleTooLarge))
    val counted = assertions
      .groupBy(_.namespace)
      .foldLeft(
        base
          .add(SourceCounters.Accepted)
          .add(SourceCounters.Mentions, mentions.size.toLong)
          .add(SourceCounters.doiOutcome(doi))
      ) { case (tally, (namespace, members)) =>
        tally.add(SourceCounters.assertions(namespace), members.size.toLong)
      }
    val withAssociations =
      associations.groupBy(_.kind).foldLeft(counted) { case (tally, (kind, members)) =>
        tally.add(SourceCounters.associations(kind), members.size.toLong)
      }
    val withVenue =
      if (!venueMapped) withAssociations
      else
        withAssociations.add(
          if (venue.isDefined) SourceCounters.VenuePopulated else SourceCounters.VenueAbsent
        )
    AcceptedWork(
      "W|" + draft.workId.value,
      bundle,
      institutions,
      topics,
      withVenue,
      venue.map(v => ("V|" + v.venueId.value) -> Venue.write(v))
    )
  }

  // ---- rejects ----------------------------------------------------------------------------------

  private def rejected(
      r: Rejection,
      line: FramedLine,
      key: Option[String],
      base: CounterTally
  ): RejectedLine = {
    val length = Math.min(line.retained.length, limits.maxRejectExcerptBytes)
    val excerpt = new String(line.retained, 0, length, StandardCharsets.UTF_8)
    SourceRejectRecord.create(
      r.reason,
      context.job,
      SourceType.OpenAlex,
      context.snapshot,
      context.runId,
      context.offsetBasis,
      line.offset,
      line.byteLength,
      line.sha256,
      excerpt,
      r.fieldPath,
      key
    ) match {
      case Right(reject) =>
        val counted = base.add(SourceCounters.Rejected).add(SourceCounters.reject(r.reason))
        RejectedLine(
          reject,
          r.reason match {
            case SourceRejectReason.MissingId     => counted.add(SourceCounters.MissingKey)
            case SourceRejectReason.SchemaFailure => counted.add(SourceCounters.SchemaFailure)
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
