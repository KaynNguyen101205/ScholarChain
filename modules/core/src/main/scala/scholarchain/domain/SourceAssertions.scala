package scholarchain.domain

import upickle.default.ReadWriter

// Phase 4C contracts C2, C3 and C4: provider identifier assertions and provider associations.
//
// These records are ADDITIVE. They do not change work-v1, author-mention-v1, institution-v1,
// topic-v1 or any other existing record, and they are not part of DomainContracts (the 20 required
// records). Their own registry is SourceAssertionContracts.
//
// Gap map:
//   C2 (a work's several identifiers): SourceIdentifierAssertion with subjectKind WORK.
//   C3 (mention to institution, work to topic with score): SourceAssociation, plus
//      StableIds.openAlexInstitutionId and openAlexTopicId for provider-identified entities.
//   C4 (which source field asserted each author ID): SourceIdentifierAssertion with subjectKind
//      MENTION and its `sourcePath`.
//
// PROVIDER ASSERTION ONLY. Every value here is what one source record asserted at one path. No
// field means verified, validated, confirmed, matched, canonical or identical. A checksum-valid
// ORCID iD or a DOI-shaped DOI fills only `normalizedValue`, which is lexical: it is not an identity,
// not an anchor and not a match, and nothing here chooses among conflicting candidates.
//
// Build compatibility: this file is shared source for the `core` (Scala 3) and `core212`
// (Scala 2.12) variants. Sealed abstract classes and case objects, no Scala 3 `enum`, no
// `Option.when`, `distinctBy` or `toIntOption`. The namespace and kind tables are methods with a
// pattern match, never constructor arguments that reference another companion, so object
// initialization order cannot matter in either variant.

/** What a source identifier assertion is about. There is deliberately no RESEARCHER member: a
  * provider assertion can never attach to an identity. Adding a member needs a new schema version.
  */
sealed abstract class SourceSubjectKind(val wire: String) extends WireEnum

object SourceSubjectKind extends WireEnumCompanion[SourceSubjectKind]("SourceSubjectKind") {
  case object Work extends SourceSubjectKind("WORK")
  case object Mention extends SourceSubjectKind("MENTION")
  case object Institution extends SourceSubjectKind("INSTITUTION")
  case object Topic extends SourceSubjectKind("TOPIC")

  val values: Vector[SourceSubjectKind] = Vector(Work, Mention, Institution, Topic)

  implicit val rw: ReadWriter[SourceSubjectKind] = readWriter
}

/** The namespace of an asserted identifier. A closed set: J03 builds one keyed index per namespace,
  * so every key class is enumerable and a typo is a decode failure. Adding a member needs a new
  * schema version of source-identifier-assertion.
  *
  * `openalex-ids-other` holds any OpenAlex `ids.<key>` that is not one of the named keys, so no
  * provider ID is lost; its `normalizedValue` is always null.
  */
sealed abstract class IdentifierNamespace(val wire: String) extends WireEnum

object IdentifierNamespace extends WireEnumCompanion[IdentifierNamespace]("IdentifierNamespace") {
  case object Doi extends IdentifierNamespace("doi")
  case object OpenAlexWork extends IdentifierNamespace("openalex-work")
  case object Mag extends IdentifierNamespace("mag")
  case object Pmid extends IdentifierNamespace("pmid")
  case object Pmcid extends IdentifierNamespace("pmcid")
  case object OpenAlexIdsOther extends IdentifierNamespace("openalex-ids-other")
  case object OpenAlexAuthor extends IdentifierNamespace("openalex-author")
  case object Orcid extends IdentifierNamespace("orcid")
  case object OpenAlexInstitution extends IdentifierNamespace("openalex-institution")
  case object Ror extends IdentifierNamespace("ror")
  case object OpenAlexTopic extends IdentifierNamespace("openalex-topic")

  val values: Vector[IdentifierNamespace] = Vector(
    Doi,
    OpenAlexWork,
    Mag,
    Pmid,
    Pmcid,
    OpenAlexIdsOther,
    OpenAlexAuthor,
    Orcid,
    OpenAlexInstitution,
    Ror,
    OpenAlexTopic
  )

  implicit val rw: ReadWriter[IdentifierNamespace] = readWriter

  /** The subject an identifier of this namespace is asserted on. */
  def primarySubject(namespace: IdentifierNamespace): SourceSubjectKind =
    namespace match {
      case Doi | OpenAlexWork | Mag | Pmid | Pmcid | OpenAlexIdsOther => SourceSubjectKind.Work
      case OpenAlexAuthor | Orcid                                     => SourceSubjectKind.Mention
      case OpenAlexInstitution | Ror => SourceSubjectKind.Institution
      case OpenAlexTopic             => SourceSubjectKind.Topic
    }

  /** The nearest enclosing subject used when the primary subject has no usable ID in the record: an
    * institution whose own ID does not normalize falls back to its MENTION, and a topic whose ID
    * does not normalize falls back to its WORK.
    */
  def fallbackSubject(namespace: IdentifierNamespace): Option[SourceSubjectKind] =
    namespace match {
      case OpenAlexInstitution | Ror => Some(SourceSubjectKind.Mention)
      case OpenAlexTopic             => Some(SourceSubjectKind.Work)
      case _                         => None
    }

  /** True when `subject` is the primary or the fallback subject of `namespace`. */
  def allows(namespace: IdentifierNamespace, subject: SourceSubjectKind): Boolean =
    primarySubject(namespace) == subject || fallbackSubject(namespace).contains(subject)
}

/** The kind of a source association. The direction is fixed by the kind and never inferred. */
sealed abstract class SourceAssociationKind(val wire: String) extends WireEnum

object SourceAssociationKind
    extends WireEnumCompanion[SourceAssociationKind]("SourceAssociationKind") {
  case object MentionInstitution extends SourceAssociationKind("MENTION_INSTITUTION")
  case object WorkTopic extends SourceAssociationKind("WORK_TOPIC")
  case object WorkPrimaryTopic extends SourceAssociationKind("WORK_PRIMARY_TOPIC")

  val values: Vector[SourceAssociationKind] =
    Vector(MentionInstitution, WorkTopic, WorkPrimaryTopic)

  implicit val rw: ReadWriter[SourceAssociationKind] = readWriter

  def fromKind(kind: SourceAssociationKind): SourceSubjectKind =
    kind match {
      case MentionInstitution           => SourceSubjectKind.Mention
      case WorkTopic | WorkPrimaryTopic => SourceSubjectKind.Work
    }

  def toKind(kind: SourceAssociationKind): SourceSubjectKind =
    kind match {
      case MentionInstitution           => SourceSubjectKind.Institution
      case WorkTopic | WorkPrimaryTopic => SourceSubjectKind.Topic
    }

  /** Whether a provider score may accompany this kind. */
  def scoreAllowed(kind: SourceAssociationKind): Boolean =
    kind match {
      case MentionInstitution           => false
      case WorkTopic | WorkPrimaryTopic => true
    }
}

/** The path of a value inside one source record, relative to the record root. ASCII only, 1 to 512
  * characters:
  *
  * {{{
  * path    = segment *("." segment)
  * segment = key *("[" index "]")
  * key     = [A-Za-z_][A-Za-z0-9_-]{0,63}
  * index   = 0 | [1-9][0-9]{0,8}
  * }}}
  *
  * Indexes are the raw JSON array indexes, never positions after filtering. Example:
  * `authorships[1].author.observed_orcids[2]`. Messages never repeat the input.
  */
object SourcePath {

  val MaxLength: Int = Limits.MaxTokenLength
  val MaxKeyLength: Int = 64
  val MaxIndexDigits: Int = 9

  private def isKeyStart(c: Char): Boolean =
    (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_'

  private def isKeyRest(c: Char): Boolean = isKeyStart(c) || isDigit(c) || c == '-'

  private def isDigit(c: Char): Boolean = c >= '0' && c <= '9'

  /** None when `path` follows the grammar, otherwise the reason. */
  def problem(path: String): Option[String] =
    if (path == null) Some("must not be null")
    else if (path.isEmpty) Some("must not be empty")
    else if (path.length > MaxLength) Some("must be at most " + MaxLength + " characters")
    else {
      val n = path.length
      var i = 0
      var found: String = null
      while (found == null && i < n) {
        val start = i
        if (!isKeyStart(path.charAt(i)))
          found = "each segment must start with a key: an ASCII letter or '_'"
        else {
          i += 1
          while (i < n && isKeyRest(path.charAt(i))) i += 1
          if (i - start > MaxKeyLength)
            found = "a key must be at most " + MaxKeyLength + " characters"
          while (found == null && i < n && path.charAt(i) == '[') {
            i += 1
            val digitsStart = i
            while (i < n && isDigit(path.charAt(i))) i += 1
            val digits = i - digitsStart
            if (digits == 0) found = "an index must be decimal digits"
            else if (digits > MaxIndexDigits)
              found = "an index must have at most " + MaxIndexDigits + " digits"
            else if (digits > 1 && path.charAt(digitsStart) == '0')
              found = "an index must not have a leading zero"
            else if (i >= n || path.charAt(i) != ']') found = "an index must be closed by ']'"
            else i += 1
          }
          if (found == null && i < n) {
            if (path.charAt(i) == '.') {
              i += 1
              if (i == n) found = "must not end with '.'"
            } else found = "segments are key[index]... joined by '.'; an unexpected character"
          }
        }
      }
      Option(found)
    }

  def isValid(path: String): Boolean = problem(path).isEmpty

  /** The array index that ends a valid path, for example 2 for `topics[2]`, or None when the path
    * does not end in an index or is not valid.
    */
  def lastIndex(path: String): Option[Int] =
    if (!isValid(path) || path.charAt(path.length - 1) != ']') None
    else {
      val open = path.lastIndexOf('[')
      Some(Integer.parseInt(path.substring(open + 1, path.length - 1)))
    }
}

/** The exact text of a provider score: an RFC 8259 JSON number, written exactly as the source wrote
  * it, at most 64 ASCII characters: `-?(0|[1-9][0-9]*)(\.[0-9]+)?([eE][+-]?[0-9]+)?`.
  *
  * There is no range check, because the provider's meaning of the score is undocumented. It is
  * never a confidence, and it never passes through a Double, so `0.0`, `1.0` and `1e-05` keep their
  * spelling.
  */
object ScoreText {

  val MaxLength: Int = 64

  private def isDigit(c: Char): Boolean = c >= '0' && c <= '9'

  private def isJsonNumber(s: String): Boolean = {
    val n = s.length
    var i = 0
    if (i < n && s.charAt(i) == '-') i += 1
    var ok = i < n
    if (ok) {
      if (s.charAt(i) == '0') i += 1
      else if (s.charAt(i) >= '1' && s.charAt(i) <= '9') {
        while (i < n && isDigit(s.charAt(i))) i += 1
      } else ok = false
    }
    if (ok && i < n && s.charAt(i) == '.') {
      i += 1
      val start = i
      while (i < n && isDigit(s.charAt(i))) i += 1
      ok = i > start
    }
    if (ok && i < n && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
      i += 1
      if (i < n && (s.charAt(i) == '+' || s.charAt(i) == '-')) i += 1
      val start = i
      while (i < n && isDigit(s.charAt(i))) i += 1
      ok = i > start
    }
    ok && i == n
  }

  /** None when `text` is an acceptable score text, otherwise the reason. */
  def problem(text: String): Option[String] =
    if (text == null) Some("must not be null")
    else if (text.isEmpty) Some("must not be empty")
    else if (text.length > MaxLength) Some("must be at most " + MaxLength + " characters")
    else if (!isJsonNumber(text))
      Some(
        "must be a JSON number written exactly as the source wrote it: " +
          "-?(0|[1-9][0-9]*)(.[0-9]+)?([eE][+-]?[0-9]+)?"
      )
    else None

  def isValid(text: String): Boolean = problem(text).isEmpty
}

/** The lexical normalization of an asserted identifier, version
  * `source-identifier-normalization-v1`. The version is bound to source-identifier-assertion-v1:
  * changing any rule needs a new schema version of that record.
  *
  *   - `doi`: `TextNormalization.lexicalDoi` is a Right with `hasDoiShape` true, and the result is
  *     a token: its `normalized` value (the J01 R3 comparison key). Otherwise None.
  *   - `orcid`: exactly `https://orcid.org/` followed by a checksum-valid bare iD, or exactly a
  *     checksum-valid bare iD: that bare iD. Otherwise None. No trimming, no `http`, no lower-case
  *     `x`.
  *   - `openalex-author`: `OpenAlexAuthorId.normalize` is a Right: the bare `A<digits>`. Sentinels
  *     and unresolved markers give None.
  *   - `openalex-work`, `openalex-institution`, `openalex-topic`: `OpenAlexEntityId.normalize` is a
  *     Right: the bare `W`, `I` or `T` token. Otherwise None.
  *   - `mag`, `pmid`, `pmcid`, `ror`, `openalex-ids-other`: always None. No grammar is documented.
  *
  * Total: null input gives None. A None is not an error: the assertion keeps the exact raw text. A
  * checksum or a shape is never identity or registry evidence.
  */
object SourceIdentifierNormalization {

  val Version: String = "source-identifier-normalization-v1"

  private val OrcidUriPrefix = "https://orcid.org/"

  def normalize(namespace: IdentifierNamespace, raw: String): Option[String] =
    if (namespace == null || raw == null) None
    else {
      val result: Option[String] = namespace match {
        case IdentifierNamespace.Doi =>
          TextNormalization.lexicalDoi(raw) match {
            case Right(lexical) if lexical.hasDoiShape => Some(lexical.normalized)
            case _                                     => None
          }
        case IdentifierNamespace.Orcid =>
          if (raw.startsWith(OrcidUriPrefix)) Orcid.fromUri(raw).toOption
          else if (Orcid.isValid(raw)) Some(raw)
          else None
        case IdentifierNamespace.OpenAlexAuthor => OpenAlexAuthorId.normalize(raw).toOption
        case IdentifierNamespace.OpenAlexWork   =>
          OpenAlexEntityId.normalize(OpenAlexEntityId.Kind.Work, raw).toOption
        case IdentifierNamespace.OpenAlexInstitution =>
          OpenAlexEntityId.normalize(OpenAlexEntityId.Kind.Institution, raw).toOption
        case IdentifierNamespace.OpenAlexTopic =>
          OpenAlexEntityId.normalize(OpenAlexEntityId.Kind.Topic, raw).toOption
        case IdentifierNamespace.Mag | IdentifierNamespace.Pmid | IdentifierNamespace.Pmcid |
            IdentifierNamespace.Ror | IdentifierNamespace.OpenAlexIdsOther =>
          None
      }
      result.filter(Text.isToken)
    }
}

/** Rules shared by the two records: the single source reference, and subject ID grammar by kind. */
object SourceAssertionRules {

  /** Adds the provenance rules and returns the single source reference when they hold: exactly one
    * SourceRef, no `sourcesPointer`, and a dataset source that has a work namespace.
    */
  def singleSource(e: Errors, provenance: Provenance): Option[SourceRef] =
    if (provenance == null) None
    else {
      val before = e.result.size
      e.when(
        provenance.sources.size != 1,
        "provenance.sources",
        "must hold exactly one source reference: the source record that asserted the value"
      )
      e.when(
        provenance.sourcesPointer.isDefined,
        "provenance.sourcesPointer",
        "must be null: an assertion comes from one listed source record"
      )
      provenance.sources.headOption.foreach { src =>
        e.when(
          src.sourceType.namespace.isEmpty,
          "provenance.sources[0].sourceType",
          "must be a dataset source with a work namespace, not " + src.sourceType.wire
        )
      }
      if (e.result.size == before) provenance.sources.headOption else None
    }

  /** The single source reference of a provenance, or the errors. */
  def singleSource(provenance: Provenance): Either[Vector[ValidationError], SourceRef] = {
    val e = new Errors
    e.when(provenance == null, "provenance", "is required")
    singleSource(e, provenance) match {
      case Some(src) if e.result.isEmpty => Right(src)
      case _                             => Left(e.result)
    }
  }

  private def openAlexShapeProblem(kind: OpenAlexEntityId.Kind, id: String): Option[String] =
    IdGrammar.split(id) match {
      case Some((ns, local)) if SourceType.OpenAlex.namespace.contains(ns) =>
        OpenAlexEntityId.problem(kind, local).map(m => "the part after 'openalex:' " + m)
      case _ => None
    }

  private def parsed(result: Either[Vector[ValidationError], Any]): Option[String] =
    result match {
      case Right(_)     => None
      case Left(errors) => Some(errors.map(_.message).mkString("; "))
    }

  /** None when `id` is a valid ID of `kind`. A WORK ID must also be the work of `source`, the
    * record that asserted it, when that source is known.
    */
  def subjectProblem(
      kind: SourceSubjectKind,
      id: String,
      source: Option[SourceRef]
  ): Option[String] =
    if (kind == null) None
    else if (id == null) Some("must not be null")
    else
      kind match {
        case SourceSubjectKind.Work =>
          parsed(WorkId.parse(id))
            .orElse(openAlexShapeProblem(OpenAlexEntityId.Kind.Work, id))
            .orElse(source.flatMap { src =>
              StableIds.workId(src.sourceType, src.recordId) match {
                case Right(expected) =>
                  if (expected.value == id) None
                  else
                    Some(
                      "must be the work of the asserting source record; expected " + expected.value
                    )
                case Left(_) => Some("the asserting source record has no authoritative work ID")
              }
            })
        case SourceSubjectKind.Mention     => parsed(MentionId.parse(id))
        case SourceSubjectKind.Institution =>
          parsed(InstitutionId.parse(id))
            .orElse(openAlexShapeProblem(OpenAlexEntityId.Kind.Institution, id))
        case SourceSubjectKind.Topic =>
          parsed(TopicId.parse(id)).orElse(openAlexShapeProblem(OpenAlexEntityId.Kind.Topic, id))
      }

  private def hasIsoControl(s: String): Boolean = {
    var i = 0
    var found = false
    while (!found && i < s.length) {
      val cp = s.codePointAt(i)
      if (Character.isISOControl(cp)) found = true
      i += Character.charCount(cp)
    }
    found
  }

  /** None when `raw` can be the exact text of an asserted identifier: well formed, not blank, at
    * most 512 UTF-16 code units, and free of control characters. Spaces are kept exactly. Checked
    * in this order, so a tab alone is reported as blank.
    */
  def rawValueProblem(raw: String): Option[String] =
    if (raw == null) Some("must not be null")
    else if (!Text.isWellFormed(raw)) Some("contains an unpaired surrogate")
    else if (Text.isBlank(raw)) Some("must not be blank")
    else if (raw.length > Limits.MaxTokenLength)
      Some("must be at most " + Limits.MaxTokenLength + " UTF-16 code units")
    else if (hasIsoControl(raw)) Some("must not contain control characters")
    else None
}

/** One identifier that one source record asserted at one path, about one subject.
  *
  *   - `assertionId` must equal `StableIds.sourceIdentifierAssertionId(source, sourcePath,
  *     namespace)`, where `source` is the single SourceRef of `provenance`.
  *   - `subjectKind` and `subjectId`: the subject, typed by kind. A WORK subject is the asserting
  *     record's own work. The pair (subjectKind, namespace) must be the namespace's primary subject
  *     or its fallback (see IdentifierNamespace), and an `openalex-institution` or `openalex-topic`
  *     value that normalizes may not use the fallback.
  *   - `rawValue`: the exact source text, not trimmed or normalized.
  *   - `normalizedValue`: must equal
  *     `SourceIdentifierNormalization.normalize(namespace, rawValue)`, null included. It is lexical
  *     only.
  *
  * Asserted by the provider; not verified. An ORCID iD or a DOI here is never an identity or a
  * match.
  */
sealed abstract case class SourceIdentifierAssertion(
    assertionId: SourceAssertionId,
    subjectKind: SourceSubjectKind,
    subjectId: String,
    namespace: IdentifierNamespace,
    sourcePath: String,
    rawValue: String,
    normalizedValue: Option[String],
    provenance: Provenance
) {
  def schemaVersion: String = SourceIdentifierAssertion.schemaVersion
}

object SourceIdentifierAssertion extends WireCodec[SourceIdentifierAssertion] {
  val typeName = "SourceIdentifierAssertion"
  val schemaVersion = "source-identifier-assertion-v1"

  def create(
      assertionId: SourceAssertionId,
      subjectKind: SourceSubjectKind,
      subjectId: String,
      namespace: IdentifierNamespace,
      sourcePath: String,
      rawValue: String,
      normalizedValue: Option[String],
      provenance: Provenance
  ): Either[Vector[ValidationError], SourceIdentifierAssertion] =
    Validated.build[SourceIdentifierAssertion](
      new SourceIdentifierAssertion(
        assertionId,
        subjectKind,
        subjectId,
        namespace,
        sourcePath,
        rawValue,
        normalizedValue,
        provenance
      ) {}
    )(validate)

  /** The producer factory: computes `assertionId` and `normalizedValue`, then calls `create`. */
  def derive(
      subjectKind: SourceSubjectKind,
      subjectId: String,
      namespace: IdentifierNamespace,
      sourcePath: String,
      rawValue: String,
      provenance: Provenance
  ): Either[Vector[ValidationError], SourceIdentifierAssertion] =
    SourceAssertionRules
      .singleSource(provenance)
      .flatMap(src => StableIds.sourceIdentifierAssertionId(src, sourcePath, namespace))
      .flatMap { id =>
        create(
          id,
          subjectKind,
          subjectId,
          namespace,
          sourcePath,
          rawValue,
          SourceIdentifierNormalization.normalize(namespace, rawValue),
          provenance
        )
      }

  def validate(v: SourceIdentifierAssertion): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.assertionId == null, "assertionId", "must not be null")
    e.when(v.subjectKind == null, "subjectKind", "must not be null")
    e.when(v.namespace == null, "namespace", "must not be null")
    SourcePath.problem(v.sourcePath).foreach(m => e.add("sourcePath", m))
    SourceAssertionRules.rawValueProblem(v.rawValue).foreach(m => e.add("rawValue", m))
    e.optToken("normalizedValue", v.normalizedValue)
    e.when(v.provenance == null, "provenance", "is required")
    val source = SourceAssertionRules.singleSource(e, v.provenance)
    SourceAssertionRules
      .subjectProblem(v.subjectKind, v.subjectId, source)
      .foreach(m => e.add("subjectId", m))
    if (v.subjectKind != null && v.namespace != null)
      e.when(
        !IdentifierNamespace.allows(v.namespace, v.subjectKind),
        "subjectKind",
        "a " + v.namespace.wire + " identifier is not asserted on a " + v.subjectKind.wire
      )
    if (e.result.isEmpty) {
      val expected = SourceIdentifierNormalization.normalize(v.namespace, v.rawValue)
      e.when(
        expected != v.normalizedValue,
        "normalizedValue",
        "must equal the " + SourceIdentifierNormalization.Version + " result of rawValue, which is " +
          (if (expected.isEmpty) "null" else "a value")
      )
      val fallback = IdentifierNamespace.fallbackSubject(v.namespace).contains(v.subjectKind)
      val entityId = v.namespace == IdentifierNamespace.OpenAlexInstitution ||
        v.namespace == IdentifierNamespace.OpenAlexTopic
      e.when(
        fallback && entityId && expected.isDefined,
        "subjectKind",
        "a " + v.namespace.wire + " value that normalizes is asserted on its " +
          IdentifierNamespace.primarySubject(v.namespace).wire + ", not on the fallback " +
          v.subjectKind.wire
      )
      source.foreach { src =>
        StableIds.sourceIdentifierAssertionId(src, v.sourcePath, v.namespace) match {
          case Right(id) =>
            e.when(
              id != v.assertionId,
              "assertionId",
              "does not match sia1:H(sourceType, snapshot, recordId, sourcePath, namespace); expected " +
                id.value
            )
          case Left(errors) => e.addAll("assertionId", errors)
        }
      }
    }
    e.result
  }

  protected def encodeFields(v: SourceIdentifierAssertion): Vector[(String, WireValue)] =
    Vector(
      "assertionId" -> Enc.str(v.assertionId.value),
      "subjectKind" -> Enc.str(v.subjectKind.wire),
      "subjectId" -> Enc.str(v.subjectId),
      "namespace" -> Enc.str(v.namespace.wire),
      "sourcePath" -> Enc.str(v.sourcePath),
      "rawValue" -> Enc.str(v.rawValue),
      "normalizedValue" -> Enc.optional(v.normalizedValue)(Enc.str),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): SourceIdentifierAssertion = {
    val assertionId = r.id("assertionId", SourceAssertionId)
    val subjectKind = r.enumValue("subjectKind", SourceSubjectKind)
    val subjectId = r.string("subjectId")
    val namespace = r.enumValue("namespace", IdentifierNamespace)
    val sourcePath = r.string("sourcePath")
    val rawValue = r.string("rawValue")
    val normalizedValue = r.optString("normalizedValue")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(
        assertionId,
        subjectKind,
        subjectId,
        namespace,
        sourcePath,
        rawValue,
        normalizedValue,
        provenance
      )
    )
  }
}

/** One association that one source record asserted at one path: a mention's institution, or a
  * work's topic or primary topic.
  *
  *   - `associationId` must equal `StableIds.sourceAssociationId(source, sourcePath, kind)`.
  *   - `fromId` and `toId` are typed by `kind` (SourceAssociationKind.fromKind and toKind). A WORK
  *     `fromId` is the asserting record's own work. A `toId` need not have a published entity
  *     record: this is a source assertion, not a graph edge.
  *   - `sourceIndex` is the provider's array index that ends `sourcePath`, or null when the path
  *     ends without one. It is not a rank.
  *   - `score` is the exact provider score text (ScoreText), only for the topic kinds. It is not a
  *     confidence.
  *
  * Asserted by the provider; not verified. A MENTION_INSTITUTION is a mention-level assertion,
  * never a researcher affiliation.
  */
sealed abstract case class SourceAssociation(
    associationId: SourceAssociationId,
    kind: SourceAssociationKind,
    fromId: String,
    toId: String,
    sourcePath: String,
    sourceIndex: Option[Int],
    score: Option[String],
    provenance: Provenance
) {
  def schemaVersion: String = SourceAssociation.schemaVersion
}

object SourceAssociation extends WireCodec[SourceAssociation] {
  val typeName = "SourceAssociation"
  val schemaVersion = "source-association-v1"

  def create(
      associationId: SourceAssociationId,
      kind: SourceAssociationKind,
      fromId: String,
      toId: String,
      sourcePath: String,
      sourceIndex: Option[Int],
      score: Option[String],
      provenance: Provenance
  ): Either[Vector[ValidationError], SourceAssociation] =
    Validated.build[SourceAssociation](
      new SourceAssociation(
        associationId,
        kind,
        fromId,
        toId,
        sourcePath,
        sourceIndex,
        score,
        provenance
      ) {}
    )(validate)

  /** The producer factory: computes `associationId` and `sourceIndex`, then calls `create`. */
  def derive(
      kind: SourceAssociationKind,
      fromId: String,
      toId: String,
      sourcePath: String,
      score: Option[String],
      provenance: Provenance
  ): Either[Vector[ValidationError], SourceAssociation] =
    SourceAssertionRules
      .singleSource(provenance)
      .flatMap(src => StableIds.sourceAssociationId(src, sourcePath, kind))
      .flatMap { id =>
        create(
          id,
          kind,
          fromId,
          toId,
          sourcePath,
          SourcePath.lastIndex(sourcePath),
          score,
          provenance
        )
      }

  def validate(v: SourceAssociation): Vector[ValidationError] = {
    val e = new Errors
    e.when(v.associationId == null, "associationId", "must not be null")
    e.when(v.kind == null, "kind", "must not be null")
    SourcePath.problem(v.sourcePath).foreach(m => e.add("sourcePath", m))
    if (v.sourceIndex == null) e.add("sourceIndex", "must not be null")
    if (v.score == null) e.add("score", "must not be null")
    else v.score.foreach(s => ScoreText.problem(s).foreach(m => e.add("score", m)))
    e.when(v.provenance == null, "provenance", "is required")
    val source = SourceAssertionRules.singleSource(e, v.provenance)
    if (v.kind != null) {
      SourceAssertionRules
        .subjectProblem(SourceAssociationKind.fromKind(v.kind), v.fromId, source)
        .foreach(m => e.add("fromId", m))
      SourceAssertionRules
        .subjectProblem(SourceAssociationKind.toKind(v.kind), v.toId, None)
        .foreach(m => e.add("toId", m))
      if (v.score != null)
        e.when(
          v.score.isDefined && !SourceAssociationKind.scoreAllowed(v.kind),
          "score",
          "must be null for " + v.kind.wire
        )
    }
    if (e.result.isEmpty) {
      val expectedIndex = SourcePath.lastIndex(v.sourcePath)
      e.when(
        expectedIndex != v.sourceIndex,
        "sourceIndex",
        "must equal the array index that ends sourcePath, or null when it ends without one; expected " +
          expectedIndex.fold("null")(_.toString)
      )
      source.foreach { src =>
        StableIds.sourceAssociationId(src, v.sourcePath, v.kind) match {
          case Right(id) =>
            e.when(
              id != v.associationId,
              "associationId",
              "does not match sas1:H(sourceType, snapshot, recordId, sourcePath, kind); expected " +
                id.value
            )
          case Left(errors) => e.addAll("associationId", errors)
        }
      }
    }
    e.result
  }

  protected def encodeFields(v: SourceAssociation): Vector[(String, WireValue)] =
    Vector(
      "associationId" -> Enc.str(v.associationId.value),
      "kind" -> Enc.str(v.kind.wire),
      "fromId" -> Enc.str(v.fromId),
      "toId" -> Enc.str(v.toId),
      "sourcePath" -> Enc.str(v.sourcePath),
      "sourceIndex" -> Enc.optional(v.sourceIndex)(Enc.int),
      "score" -> Enc.optional(v.score)(Enc.str),
      "provenance" -> Provenance.toWire(v.provenance)
    )

  protected def decodeFields(r: ObjReader): SourceAssociation = {
    val associationId = r.id("associationId", SourceAssociationId)
    val kind = r.enumValue("kind", SourceAssociationKind)
    val fromId = r.string("fromId")
    val toId = r.string("toId")
    val sourcePath = r.string("sourcePath")
    val sourceIndex = r.optInt("sourceIndex")
    val score = r.optString("score")
    val provenance = r.record("provenance", Provenance)
    r.finish()
    built(r)(
      create(associationId, kind, fromId, toId, sourcePath, sourceIndex, score, provenance)
    )
  }
}

/** The registry of the Phase 4C source-assertion records. It is separate from DomainContracts,
  * whose 20 required records are unchanged.
  */
object SourceAssertionContracts {
  val records: Vector[WireCodec[_]] = Vector(SourceIdentifierAssertion, SourceAssociation)

  val schemaVersions: Vector[String] = records.map(_.schemaVersion)
}
