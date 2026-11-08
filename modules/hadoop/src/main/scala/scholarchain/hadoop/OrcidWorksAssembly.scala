package scholarchain.hadoop

import java.util.Locale

import scala.collection.mutable

import scholarchain.domain.{
  Enc,
  Orcid,
  OrcidAssertionOriginKind,
  OrcidDoiStatus,
  OrcidExternalIdEntry,
  OrcidPublicationYear,
  OrcidRedaction,
  OrcidSourceKind,
  OrcidVisibility,
  OrcidWorkClaim,
  Provenance,
  SourceRef,
  SourceType,
  Text,
  ValidationError,
  WireJson,
  WireValue
}
import scholarchain.domain.WireValue.{WArray, WNull, WNumber, WObject, WString}

// The ORCID rules of J02, policy `orcid-works-slice-v1` (Phase 4K, work order 4K-J02-HE-1; the
// human order `phase-4k/17` Order A). The J02 job contract is the ORCID subsection of
// modules/hadoop/JOBS.md.
//
// The claim is the shared `modules/core` contract `orcid-work-claim-v1` (OrcidWorkClaims.scala,
// owned by domain-engineer). This file reads the provider JSON and passes what it reads to the
// contract's classifiers and to `OrcidWorkClaim.derive`; it does not restate a contract rule. The
// DOI status, the counts, the external-ID types, the source and assertion-origin kinds, the
// visibility and the year all come from the contract's own functions.
//
// Mapper contract for one ORCID line: exactly one OrcidOutcome. One line is one ORCID works record
// (one holder). An accepted line gives its `O|<holder iD>` key and one `orcid-claim-bundle-v1`
// value that holds every claim of the record, in put-code ordinal order; an empty works list gives
// a bundle with no claim. A refused line gives only a source-reject-v1 record whose excerpt is "".
//
// Nothing here decides an identity. A listed DOI is a provider-stated listing only (D-9 rule 6): no
// authorship, identity, match or corroboration claim is made.

/** The J02 ORCID input form, `orcid-works-input-v1`: one JSON line per ORCID works record.
  *
  * {{{
  * {"schemaVersion":"orcid-works-input-v1","orcid":"<holder iD>","works":<works body>}
  * }}}
  *
  *   - `orcid` is the holder: the iD the works list was requested for. It is the input that the
  *     body's iD echo is checked against, so it comes from the request, never from the body.
  *   - `works` is the `/works` body as the provider returned it (ORCID v3.0 works summary), or its
  *     `orcid-anchor-projection-v1` replay form, which has the same shape. It is embedded as a JSON
  *     value, not as a string, so J02 reads one tree.
  *
  * [[line]] builds this form from a holder iD and a body file's bytes. It parses the body strictly
  * and renders it compactly: member order, number text and string values are kept, and only
  * insignificant whitespace is removed. It is the one supported way to turn a pretty-printed body
  * into a line.
  */
object OrcidWorksInput {
  val SchemaVersion = "orcid-works-input-v1"

  /** One input line, without its LF, or the reason it cannot be built. A body that is not strict
    * UTF-8 JSON is a Left, because it cannot be embedded as a tree. A holder or a body holding text
    * that is not well formed (an unpaired surrogate, also as a JSON escape) is a Left: rendering it
    * would replace the surrogate, so the line would not carry the body's text. The holder is
    * otherwise not validated here: J02 checks it. No message repeats an input.
    */
  def line(holder: String, body: Array[Byte]): Either[String, String] =
    if (holder == null || body == null) Left("the holder and the body are required")
    else if (OpenAlexWorkAssembly.startsWithBom(body))
      Left("the body starts with a byte order mark")
    else
      OpenAlexWorkAssembly.strictUtf8(body) match {
        case None       => Left("the body is not strict UTF-8")
        case Some(text) =>
          WireJson.parse(text) match {
            case Left(_) => Left("the body is not strict JSON")
            case Right(tree) if !OrcidWorksAssembly.wellFormed(tree) =>
              Left("the body holds text that is not well formed")
            case Right(_) if !Text.isWellFormed(holder) =>
              Left("the holder is not well formed text")
            case Right(tree) =>
              Right(
                WireJson.render(
                  Enc.obj(
                    "schemaVersion" -> Enc.str(SchemaVersion),
                    "orcid" -> Enc.str(holder),
                    "works" -> tree
                  )
                )
              )
          }
      }
}

/** The result of one ORCID line. Exactly one exists per line, so `INPUT = ACCEPTED + REJECTED`. */
sealed trait OrcidOutcome {
  def counters: CounterTally
}

/** An accepted record: its `O|` key, its claim bundle, and how many claims the bundle holds. */
final case class OrcidAccepted(
    recordKey: String,
    bundle: String,
    claims: Int,
    counters: CounterTally
) extends OrcidOutcome

final case class OrcidRejected(reject: SourceRejectRecord, counters: CounterTally)
    extends OrcidOutcome

/** Constants of the ORCID rules. */
object OrcidWorksAssembly {

  /** The version label of these rules: the normalizer version in every claim's provenance. */
  val PolicyVersion = "orcid-works-slice-v1"

  /** The members of an input line. Any other member refuses the line. */
  val EnvelopeFields: Set[String] = Set("schemaVersion", "orcid", "works")

  /** DOCUMENTED-SHAPE (`phase-4i/06` Q5 (d)): the `/record`-only top-level keys. Forbidden at the
    * top level of `works`. The same set as `datasets/scripts/orcid_works_body.py`.
    */
  val RecordOnlyTopLevelKeys: Set[String] =
    Set("orcid-identifier", "preferences", "history", "person", "activities-summary")

  /** DEFENSIVE: person-section keys, forbidden anywhere in `works`, compared exactly. The same set
    * as `orcid_works_body.PERSON_SECTION_KEYS`.
    */
  val PersonSectionKeys: Set[String] = Set(
    "person",
    "name",
    "other-names",
    "biography",
    "researcher-urls",
    "emails",
    "email",
    "addresses",
    "address",
    "keywords",
    "external-identifiers",
    "given-names",
    "family-name",
    "credit-name"
  )

  /** DEFENSIVE: credential or token keys, forbidden anywhere in `works`, compared in lower case.
    * The same set as `orcid_works_body.CREDENTIAL_KEYS`.
    */
  val CredentialKeys: Set[String] = Set(
    "access_token",
    "refresh_token",
    "id_token",
    "token",
    "client_secret",
    "password",
    "authorization",
    "cookie",
    "set-cookie",
    "api_key",
    "apikey",
    "bearer",
    "secret"
  )

  /** The documented XML error fields; their presence at the top level of `works` marks an error
    * envelope (DEFENSIVE for JSON, as in `orcid_works_body.ERROR_FIELDS`).
    */
  val ErrorFields: Vector[String] = Vector("response-code", "developer-message")

  /** The `/works` iD echo for a holder: `/{iD}/works`. */
  def worksPath(holder: String): String = "/" + holder + "/works"

  /** The prefix of a work summary's iD echo: `/{iD}/work/`. */
  def workPathPrefix(holder: String): String = "/" + holder + "/work/"

  /** A work summary's full echo: `/{iD}/work/{put-code}`. */
  def workPath(holder: String, putCode: String): String = workPathPrefix(holder) + putCode

  /** The `uri` and `host` a stated ORCID branch must carry when its `path` is the holder. */
  def orcidUri(holder: String): String = "https://orcid.org/" + holder
  val OrcidHost: String = "orcid.org"

  /** True when every key and string of `value` is well formed text (no unpaired surrogate), as
    * `orcid_works_body._check_text`.
    */
  def wellFormed(value: WireValue): Boolean =
    value match {
      case WString(s)      => Text.isWellFormed(s)
      case WArray(items)   => items.forall(wellFormed)
      case WObject(fields) => fields.forall { case (k, v) => Text.isWellFormed(k) && wellFormed(v) }
      case _               => true
    }

  /** The shuffle key of one record. */
  def recordKey(holder: String): String = "O|" + holder

  /** An integer put-code text: ASCII digits only. */
  def isPutCodeText(text: String): Boolean = text.nonEmpty && text.forall(c => c >= '0' && c <= '9')
}

/** `orcid-claim-bundle-v1`: every claim of one accepted ORCID record, as one canonical value. Local
  * to `modules/hadoop`. It is J02's `O|` shuffle value and the line format of `conflicts` for ORCID
  * runs.
  *
  * The form is exactly `{"schemaVersion":"orcid-claim-bundle-v1","orcid":<iD>,"claims":[...]}`,
  * each claim rendered by its core codec, in put-code ordinal order. Equal content gives equal
  * bytes. An empty works list gives `"claims":[]`.
  */
object OrcidClaimBundle {
  val SchemaVersion = "orcid-claim-bundle-v1"

  final case class Parsed(orcid: String, claims: Vector[OrcidWorkClaim])

  /** The bundle text, or None when it would pass `maxBytes` UTF-8 bytes. Rendering stops at the
    * first piece that would pass the bound.
    */
  def render(orcid: String, claims: Vector[OrcidWorkClaim], maxBytes: Long): Option[String] = {
    val out = new BoundedUtf8Text(maxBytes)
    var ok =
      out.append("{\"schemaVersion\":\"" + SchemaVersion + "\",\"orcid\":") &&
        out.append(WireJson.render(WString(orcid))) &&
        out.append(",\"claims\":[")
    val pieces = claims.iterator
    var first = true
    while (ok && pieces.hasNext) {
      ok = (first || out.append(",")) && out.append(OrcidWorkClaim.write(pieces.next()))
      first = false
    }
    ok = ok && out.append("]}")
    if (ok) Some(out.toString) else None
  }

  /** The strict reading: exactly the three fields in their order, the schema version, each claim
    * through its core codec with the bundle's iD and the ordinals 1 to n in order, and a re-render
    * that gives back the same bytes. Anything else is a Left. Messages are fixed: they never repeat
    * a value.
    */
  def read(line: String): Either[String, Parsed] =
    for {
      tree <- WireJson.parse(line).left.map(_ => "a bundle is not JSON")
      fields <- tree match {
        case WObject(fs) if fs.map(_._1) == Vector("schemaVersion", "orcid", "claims") =>
          Right(fs.toMap)
        case _ => Left("a bundle must be an object with exactly its three fields, in order")
      }
      _ <- fields("schemaVersion") match {
        case WString(SchemaVersion) => Right(())
        case _                      => Left("unsupported bundle schema version")
      }
      orcid <- fields("orcid") match {
        case WString(s) => Right(s)
        case _          => Left("a bundle iD is not a string")
      }
      items <- fields("claims") match {
        case WArray(values) => Right(values)
        case _              => Left("a bundle claim list is not an array")
      }
      claims <- items.foldLeft[Either[String, Vector[OrcidWorkClaim]]](Right(Vector.empty)) {
        (done, item) =>
          done.flatMap(acc =>
            OrcidWorkClaim
              .decode(item)
              .left
              .map(_ => "a bundle claim does not decode")
              .map(acc :+ _)
          )
      }
      _ <-
        if (claims.forall(_.orcid == orcid)) Right(())
        else Left("a bundle claim names another holder")
      _ <-
        if (claims.map(_.putCodeOrdinal) == (1 to claims.size).toVector) Right(())
        else Left("bundle claim ordinals are not 1 to n in order")
      _ <- render(orcid, claims, Long.MaxValue) match {
        case Some(again) if again == line => Right(())
        case _                            => Left("a bundle that is not in canonical form")
      }
    } yield Parsed(orcid, claims)
}

/** J02's Hadoop counters for ORCID runs (`orcid-works-slice-v1`). The OpenAlex and Crossref
  * catalogs are unchanged. The catalog is closed: 7 shared `ScholarChainIngest` counters and 34
  * `ScholarChainOrcid` counters, 41 in all, at most 64. A counter is incremented only by a non-zero
  * amount, so a counter whose total is 0 is absent from the job report.
  *
  * These count what J02 read and wrote. They are NOT acquisition accounting: how many records a
  * capture attempted, stopped or skipped belongs to the capture batch record and the manifest, and
  * no J02 counter states it.
  */
object OrcidCounters {
  val Group = "ScholarChainOrcid"

  private def orcid(name: String, unit: String) = CounterName(Group, name, unit)

  // ScholarChainIngest: the same names and units as SourceCounters and DblpCounters.
  val Input: CounterName = SourceCounters.Input
  val Accepted: CounterName = SourceCounters.Accepted
  val Rejected: CounterName = SourceCounters.Rejected
  val Duplicate: CounterName = SourceCounters.Duplicate
  val Conflict: CounterName = SourceCounters.Conflict
  val MissingKey: CounterName = SourceCounters.MissingKey
  val SchemaFailure: CounterName = SourceCounters.SchemaFailure

  val Ingest: Vector[CounterName] = SourceCounters.Ingest

  /** `REJECT_<reason>` for each of the 19 `source-reject-v1` reasons, in lines (one line is one
    * record).
    */
  def reject(reason: SourceRejectReason): CounterName = orcid("REJECT_" + reason.wire, "lines")

  /** Lines that end at EOF without an LF, accepted or rejected. */
  val NoFinalNewline: CounterName = orcid("NO_FINAL_NEWLINE", "lines")

  /** Claims of accepted records: one per work summary. */
  val Claims: CounterName = orcid("CLAIMS", "claims")

  /** Accepted records whose works list is empty: `group` absent or `[]`. Each gives 0 claims. It is
    * "empty works list, unresolved" (`phase-4k/12`): a genuinely empty public list and a
    * deactivated record cannot be told apart. It is not an error.
    */
  val EmptyWorksList: CounterName = orcid("EMPTY_WORKS_LIST", "records")

  /** Claims by DOI status. Their sum is CLAIMS. */
  val DoiStatusNone: CounterName = orcid("DOI_STATUS_NONE", "claims")
  val DoiStatusOne: CounterName = orcid("DOI_STATUS_ONE", "claims")
  val DoiStatusConflict: CounterName = orcid("DOI_STATUS_CONFLICT", "claims")
  val DoiStatusMalformed: CounterName = orcid("DOI_STATUS_MALFORMED", "claims")

  val DoiStatuses: Vector[CounterName] =
    Vector(DoiStatusNone, DoiStatusOne, DoiStatusConflict, DoiStatusMalformed)

  def doiStatus(status: OrcidDoiStatus): CounterName =
    status match {
      case OrcidDoiStatus.NoDoi     => DoiStatusNone
      case OrcidDoiStatus.One       => DoiStatusOne
      case OrcidDoiStatus.Conflict  => DoiStatusConflict
      case OrcidDoiStatus.Malformed => DoiStatusMalformed
    }

  /** Claims of status ONE whose DOI carries the reserved redaction prefix: never joinable. */
  val RedactedDoi: CounterName = orcid("REDACTED_DOI", "claims")

  /** The ORCID refusal causes that have no reason of their own in `source-reject-v1`. Each refused
    * record counts at most one of them, beside its `REJECT_<reason>`.
    */
  val RefusedIdMismatch: CounterName = orcid("REFUSED_ID_MISMATCH", "records")
  val RefusedForbiddenKey: CounterName = orcid("REFUSED_FORBIDDEN_KEY", "records")
  val RefusedNonPublicVisibility: CounterName = orcid("REFUSED_NON_PUBLIC_VISIBILITY", "records")
  val RefusedErrorEnvelope: CounterName = orcid("REFUSED_ERROR_ENVELOPE", "records")

  val RefusalCauses: Vector[CounterName] =
    Vector(RefusedIdMismatch, RefusedForbiddenKey, RefusedNonPublicVisibility, RefusedErrorEnvelope)

  // Reducer counters.
  val PublishedRecords: CounterName = orcid("PUBLISHED_RECORDS", "records")
  val PublishedClaims: CounterName = orcid("PUBLISHED_CLAIMS", "claims")

  /** Distinct bundles written to `conflicts`. */
  val ConflictBundles: CounterName = orcid("CONFLICT_BUNDLES", "bundles")

  /** Every counter an ORCID J02 run may increment. */
  val Catalog: Vector[CounterName] =
    Ingest ++
      SourceRejectReason.values.map(reject) ++
      Vector(NoFinalNewline, Claims, EmptyWorksList) ++
      DoiStatuses ++
      Vector(RedactedDoi) ++
      RefusalCauses ++
      Vector(PublishedRecords, PublishedClaims, ConflictBundles)

  val MaxUserCounters: Int = SourceCounters.MaxUserCounters

  require(Catalog.size == 41, "the ORCID counter catalog has 41 names")
  require(Catalog.size <= MaxUserCounters, "the ORCID counter catalog passes its budget")
  require(Catalog.forall(_.name.length <= 64), "an ORCID counter name is longer than 64")
  require(Catalog.distinct.size == Catalog.size, "an ORCID counter is listed twice")
}

// One rejection, raised inside the visit and caught by `assemble`. It carries no stack.
private final class OrcidRejection(
    val reason: SourceRejectReason,
    val fieldPath: Option[String],
    val cause: Option[CounterName]
) extends RuntimeException(null, null, false, false)

/** Turns one framed ORCID line into an accepted claim bundle or a counted reject. Create one per
  * task. The checks run in exactly one order, and the first failure wins:
  *   1. line level, then the text check of every key and string;
  *   1. pre-count bounds;
  *   1. the visit: the envelope, the works body (error envelope, iD echo, `group`, forbidden keys),
  *      then every work summary in document order;
  *   1. the contract (`OrcidWorkClaim.derive`, summary by summary), then the bundle.
  *
  * A refused record emits no claim: a record is accepted whole or refused whole.
  */
final class OrcidWorksAssembler(context: SourceAssemblyContext) {
  import OrcidWorksAssembly.*
  import SourceRejectReason.*

  private val limits = context.limits

  private def fail(
      reason: SourceRejectReason,
      path: String = null,
      cause: CounterName = null
  ): Nothing =
    throw new OrcidRejection(reason, Option(path), Option(cause))

  // What the visit reads from one work summary, before the contract is applied.
  private final case class Draft(
      path: String,
      ordinal: Int,
      externalIds: Vector[OrcidExternalIdEntry],
      sourceKind: OrcidSourceKind,
      assertionOriginKind: OrcidAssertionOriginKind,
      visibility: OrcidVisibility,
      year: Option[Int]
  )

  private final case class Record(holder: String, emptyWorksList: Boolean, drafts: Vector[Draft])

  /** The outcome of one line. It throws only on a defect in this code. */
  def assemble(line: FramedLine): OrcidOutcome = {
    val base = {
      val counted = CounterTally.empty.add(OrcidCounters.Input)
      if (line.finalNewline) counted else counted.add(OrcidCounters.NoFinalNewline)
    }
    var keyHint: Option[String] = None
    try {
      if (line.oversize) fail(RecordTooLarge)
      val bytes = line.retained
      if (OpenAlexWorkAssembly.isBlankLine(bytes)) fail(BlankLine)
      if (OpenAlexWorkAssembly.startsWithBom(bytes)) fail(InvalidEncoding)
      val text = OpenAlexWorkAssembly.strictUtf8(bytes).getOrElse(fail(InvalidEncoding))
      if (OpenAlexWorkAssembly.depthExceeds(bytes, limits.maxJsonDepth)) fail(JsonTooDeep)
      val tree = WireJson.parse(text).getOrElse(fail(MalformedJson))
      val root = tree match {
        case WObject(fields) => fields
        case _               => fail(NotAJsonObject)
      }
      if (!wellFormed(tree)) fail(InvalidText)
      keyHint = root.collectFirst {
        case ("orcid", WString(s)) if Orcid.isValid(s) && s != OrcidRedaction.OtherIdSentinel => s
      }
      val top = root.toMap
      precount(top)
      build(visit(root, top), base)
    } catch { case r: OrcidRejection => rejected(r, line, keyHint, base) }
  }

  // ---- 1. the text check: every key and string well formed (as orcid_works_body._check_text) ----

  private def wellFormed(value: WireValue): Boolean = OrcidWorksAssembly.wellFormed(value)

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

  // A container of the wrong type counts as zero members; the visit then refuses it.
  private def precount(top: Map[String, WireValue]): Unit = {
    val groups = arrayOf(objectOf(top.get("works")).get("group"))
    val sizes: Iterator[(Int, String)] =
      Iterator((groups.size, "works.group")) ++
        objects(groups).iterator.zipWithIndex.flatMap { case (group, i) =>
          val summaries = arrayOf(group.get("work-summary"))
          Iterator((summaries.size, s"works.group[$i].work-summary")) ++
            objects(summaries).iterator.zipWithIndex.map { case (summary, j) =>
              (
                arrayOf(objectOf(summary.get("external-ids")).get("external-id")).size,
                s"works.group[$i].work-summary[$j].external-ids.external-id"
              )
            }
        }
    sizes
      .find(_._1 > limits.maxArrayMembers)
      .foreach(found => fail(TooManyArrayMembers, found._2))
  }

  // ---- 3. the visit ------------------------------------------------------------------------------

  private def visit(root: Vector[(String, WireValue)], top: Map[String, WireValue]): Record = {
    // The envelope: schemaVersion, orcid (the holder), works, and nothing else.
    top.get("schemaVersion") match {
      case Some(WString(OrcidWorksInput.SchemaVersion)) => ()
      case _                                            => fail(MalformedField, "schemaVersion")
    }
    val holder = top.get("orcid") match {
      case None             => fail(MissingId, "orcid")
      case Some(WString(s)) =>
        if (Orcid.problem(s).isDefined || s == OrcidRedaction.OtherIdSentinel)
          fail(InvalidAnchor, "orcid")
        else s
      case Some(_) => fail(MalformedField, "orcid")
    }
    val works = top.get("works") match {
      case Some(WObject(fields)) => fields
      case _                     => fail(MalformedField, "works")
    }
    // An unknown envelope member: its name is not schema vocabulary, so no path names it.
    if (root.exists(field => !EnvelopeFields(field._1))) fail(MalformedField)

    // The works body, in the order of orcid_works_body.classify_body.
    val w = works.toMap
    if (ErrorFields.exists(w.contains))
      fail(MalformedField, "works", OrcidCounters.RefusedErrorEnvelope)
    val echo = w.get("path") match {
      case Some(WString(p)) => p
      case _                => fail(MalformedField, "works.path")
    }
    val groups = w.get("group") match {
      case None                => Vector.empty
      case Some(WArray(items)) => items
      case Some(_)             => fail(MalformedField, "works.group")
    }
    if (echo != worksPath(holder))
      fail(InvalidAnchor, "works.path", OrcidCounters.RefusedIdMismatch)
    forbidden(works)

    val putCodes = mutable.HashSet.empty[String]
    val drafts = Vector.newBuilder[Draft]
    groups.zipWithIndex.foreach { case (group, i) =>
      val groupPath = s"works.group[$i]"
      val g = group match {
        case WObject(fields) => fields.toMap
        case _               => fail(MalformedField, groupPath)
      }
      // Group-level external IDs are never read (D-9 rule 2).
      val summaries = g.get("work-summary") match {
        case None                => Vector.empty
        case Some(WArray(items)) => items
        case Some(_)             => fail(MalformedField, groupPath + ".work-summary")
      }
      summaries.zipWithIndex.foreach { case (summary, j) =>
        drafts += visitSummary(summary, s"$groupPath.work-summary[$j]", holder, putCodes)
      }
    }
    Record(holder, groups.isEmpty, drafts.result())
  }

  // The 4I forbidden-key rule, as orcid_works_body.forbidden_keys: a /record-only key at the top
  // of works; a person-section key or a credential key anywhere; a `visibility` anywhere whose
  // value is not exactly the string "public". A forbidden key wins over a visibility.
  private def forbidden(works: Vector[(String, WireValue)]): Unit = {
    var key = works.exists(field => RecordOnlyTopLevelKeys(field._1))
    var visibility = false
    def walk(value: WireValue): Unit =
      value match {
        case WObject(fields) =>
          fields.foreach { case (k, child) =>
            if (PersonSectionKeys(k) || CredentialKeys(k.toLowerCase(Locale.ROOT))) key = true
            if (k == "visibility" && child != WString(OrcidVisibility.Public.wire))
              visibility = true
            walk(child)
          }
        case WArray(items) => items.foreach(walk)
        case _             => ()
      }
    walk(WObject(works))
    if (key) fail(SchemaFailure, "works", OrcidCounters.RefusedForbiddenKey)
    if (visibility) fail(SchemaFailure, "works", OrcidCounters.RefusedNonPublicVisibility)
  }

  private def stated(value: Option[WireValue]): Boolean =
    value match {
      case None | Some(WNull) => false
      case Some(_)            => true
    }

  // The `path` of a source-orcid or assertion-origin-orcid branch, when that branch is stated.
  // When the path is the holder, the branch is a holder iD echo: its `uri` must be exactly
  // `https://orcid.org/{holder}` and its `host` exactly `orcid.org` (`next-slice-4k/01` §3.5,
  // `07` D-3), or the record is refused as an iD mismatch. Any other path, the sentinel included,
  // is not an echo of the holder, and its `uri` and `host` are not read.
  private def orcidPath(value: Option[WireValue], at: String, holder: String): Option[String] =
    value match {
      case None | Some(WNull)    => None
      case Some(WObject(fields)) =>
        val m = fields.toMap
        m.get("path") match {
          case Some(WString(p)) =>
            if (p == holder) {
              val consistent = m.get("uri").contains(WString(orcidUri(holder))) &&
                m.get("host").contains(WString(OrcidHost))
              if (!consistent) fail(InvalidAnchor, at, OrcidCounters.RefusedIdMismatch)
            }
            Some(p)
          case _ => fail(MalformedField, at + ".path")
        }
      case Some(_) => fail(MalformedField, at)
    }

  private def optString(value: Option[WireValue], at: String): Option[String] =
    value match {
      case None | Some(WNull) => None
      case Some(WString(s))   => Some(s)
      case Some(_)            => fail(MalformedField, at)
    }

  private def visitSummary(
      summary: WireValue,
      path: String,
      holder: String,
      putCodes: mutable.HashSet[String]
  ): Draft = {
    val f = summary match {
      case WObject(fields) => fields.toMap
      case _               => fail(MalformedField, path)
    }

    // put-code: its value only numbers the summary. It is never stored.
    val putCode = f.get("put-code") match {
      case None                                       => fail(MissingId, path + ".put-code")
      case Some(WNumber(text)) if isPutCodeText(text) => text
      case Some(_)                                    => fail(MalformedField, path + ".put-code")
    }
    if (!putCodes.add(putCode)) fail(InvalidAnchor, path + ".put-code")
    val ordinal = putCodes.size

    // The work summary's echo, when present, must be exactly `/{holder}/work/{put-code}`. A
    // different iD part is an iD mismatch; the holder's prefix with another put-code part (or
    // none) is INVALID_ANCHOR with no REFUSED_* cause.
    f.get("path") match {
      case None             => ()
      case Some(WString(p)) =>
        if (!p.startsWith(workPathPrefix(holder)))
          fail(InvalidAnchor, path + ".path", OrcidCounters.RefusedIdMismatch)
        else if (p != workPath(holder, putCode)) fail(InvalidAnchor, path + ".path")
      case Some(_) => fail(MalformedField, path + ".path")
    }

    val visibility = f.get("visibility") match {
      case Some(WString(v)) =>
        OrcidVisibility
          .fromProvider(v)
          .getOrElse(
            fail(SchemaFailure, path + ".visibility", OrcidCounters.RefusedNonPublicVisibility)
          )
      case _ => fail(MalformedField, path + ".visibility")
    }

    // source: kinds only, from the identifier branches. No name and no client ID is read.
    val sourcePath = path + ".source"
    val source = f.get("source") match {
      case None | Some(WNull)    => Map.empty[String, WireValue]
      case Some(WObject(fields)) => fields.toMap
      case Some(_)               => fail(MalformedField, sourcePath)
    }
    val sourceKind = OrcidSourceKind
      .classify(
        stated(source.get("source-client-id")),
        orcidPath(source.get("source-orcid"), sourcePath + ".source-orcid", holder),
        holder
      )
      .getOrElse(fail(SchemaFailure, sourcePath))
    val assertionOriginKind = OrcidAssertionOriginKind
      .classify(
        stated(source.get("assertion-origin-client-id")),
        orcidPath(
          source.get("assertion-origin-orcid"),
          sourcePath + ".assertion-origin-orcid",
          holder
        ),
        holder
      )
      .getOrElse(fail(SchemaFailure, sourcePath))

    // external-ids: work-summary level only, in document order. The contract summarizes them.
    val idsPath = path + ".external-ids"
    val externalIds = f.get("external-ids") match {
      case None | Some(WNull)    => Vector.empty
      case Some(WObject(fields)) =>
        fields.toMap.get("external-id") match {
          case None | Some(WNull)  => Vector.empty
          case Some(WArray(items)) =>
            items.zipWithIndex.map { case (item, k) =>
              val at = s"$idsPath.external-id[$k]"
              item match {
                case WObject(entry) =>
                  val e = entry.toMap
                  val idType = e.get("external-id-type") match {
                    case Some(WString(t)) => t
                    case _                => fail(MalformedField, at + ".external-id-type")
                  }
                  OrcidExternalIdEntry(
                    idType,
                    optString(e.get("external-id-value"), at + ".external-id-value"),
                    optString(e.get("external-id-relationship"), at + ".external-id-relationship")
                  )
                case _ => fail(MalformedField, at)
              }
            }
          case Some(_) => fail(MalformedField, idsPath + ".external-id")
        }
      case Some(_) => fail(MalformedField, idsPath)
    }

    // publication-date: the year only.
    val datePath = path + ".publication-date"
    val rawYear = f.get("publication-date") match {
      case None | Some(WNull)    => None
      case Some(WObject(fields)) =>
        fields.toMap.get("year") match {
          case None | Some(WNull)  => None
          case Some(WObject(year)) => optString(year.toMap.get("value"), datePath + ".year.value")
          case Some(_)             => fail(MalformedField, datePath + ".year")
        }
      case Some(_) => fail(MalformedField, datePath)
    }
    val year =
      OrcidPublicationYear
        .fromProvider(rawYear)
        .getOrElse(fail(InvalidYear, datePath + ".year.value"))

    Draft(path, ordinal, externalIds, sourceKind, assertionOriginKind, visibility, year)
  }

  // ---- 4. the contract, then the bundle ---------------------------------------------------------

  private def schema[A](result: Either[Vector[ValidationError], A], path: String = null): A =
    result.getOrElse(fail(SchemaFailure, path))

  private def build(record: Record, base: CounterTally): OrcidAccepted = {
    val source = schema(SourceRef.create(SourceType.Orcid, context.snapshot, record.holder))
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
    val claims = record.drafts.map { d =>
      schema(
        OrcidWorkClaim.derive(
          record.holder,
          d.ordinal,
          d.externalIds,
          d.sourceKind,
          d.assertionOriginKind,
          d.visibility,
          d.year,
          provenance
        ),
        d.path
      )
    }
    val bundle = OrcidClaimBundle
      .render(record.holder, claims, limits.maxBundleBytes.toLong)
      .getOrElse(fail(BundleTooLarge))
    val counted = claims.foldLeft(
      base
        .add(OrcidCounters.Accepted)
        .add(OrcidCounters.Claims, claims.size.toLong)
        .add(OrcidCounters.EmptyWorksList, if (record.emptyWorksList) 1L else 0L)
    ) { (tally, claim) =>
      tally
        .add(OrcidCounters.doiStatus(claim.doiStatus))
        .add(
          OrcidCounters.RedactedDoi,
          if (claim.doi.exists(OrcidRedaction.isRedactedDoi)) 1L else 0L
        )
    }
    OrcidAccepted(recordKey(record.holder), bundle, claims.size, counted)
  }

  // ---- rejects ----------------------------------------------------------------------------------

  // The excerpt of every ORCID reject is "": a works body is a person's record. byteLength, sha256,
  // offset, reason, fieldPath and key still identify the line. `key` is the line's holder iD, only
  // when it is a bare, checksum-valid iD other than the sentinel.
  private def rejected(
      r: OrcidRejection,
      line: FramedLine,
      key: Option[String],
      base: CounterTally
  ): OrcidRejected =
    SourceRejectRecord.create(
      r.reason,
      context.job,
      SourceType.Orcid,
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
        val counted = base.add(OrcidCounters.Rejected).add(OrcidCounters.reject(r.reason))
        val withCause = r.cause.fold(counted)(cause => counted.add(cause))
        OrcidRejected(
          reject,
          r.reason match {
            case SourceRejectReason.MissingId     => withCause.add(OrcidCounters.MissingKey)
            case SourceRejectReason.SchemaFailure => withCause.add(OrcidCounters.SchemaFailure)
            case _                                => withCause
          }
        )
      // Every field above is validated or derived by this class, so this is a defect.
      case Left(_) =>
        throw new IllegalStateException("an ORCID source-reject-v1 record failed validation")
    }
}
