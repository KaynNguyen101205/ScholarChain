package scholarchain.domain

// Typed stable identifiers. Each ID kind is a distinct type, so a mention ID cannot be passed where
// a researcher ID is required. Every ID is parsed through its own grammar, and there is no way to
// build one except `parse` (the typed constructors in StableIds use it too).
//
// ID shapes (the prefix names the formula scheme version, not an entity-resolution policy):
//   work          <namespace>:<opaque source ID>   or   scw1:<32 hex>
//   mention       mnt1:<32 hex>
//   researcher    orcid:<validated ORCID iD>       or   scr1:<32 hex>
//   coauthor edge ce1:<32 hex>        graph edge   ge1:<32 hex>
//   chunk         chk1:<32 hex>       evidence     ev1:<32 hex>     bundle  evb1:<32 hex>
//   decision      md1:<32 hex>
//   venue         <namespace>:<opaque source ID>   or   scv1:<32 hex>   (institution sci1, topic sct1)
//   run           run-<32 hex>        query        qry-<8 to 64 alphanumerics>

object IdGrammar {

  val HexLength = 32

  /** Every `<prefix>:` this package reserves for hashed IDs. A source namespace may not use one. */
  val ReservedPrefixes: Vector[String] =
    Vector(
      "scw1",
      "mnt1",
      "scr1",
      "ce1",
      "ge1",
      "chk1",
      "ev1",
      "evb1",
      "md1",
      "scv1",
      "sci1",
      "sct1",
      "dss1",
      "sev1"
    )

  def isLowerHex(s: String, from: Int): Boolean = {
    var i = from
    var ok = i < s.length
    while (ok && i < s.length) {
      val c = s.charAt(i)
      ok = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f')
      i += 1
    }
    ok
  }

  /** `<prefix>:` followed by exactly 32 lowercase hex characters. */
  def isHashed(prefix: String, value: String): Boolean =
    value.length == prefix.length + 1 + HexLength && value.startsWith(prefix + ":") &&
      isLowerHex(value, prefix.length + 1)

  /** A namespace: a lowercase ASCII letter, then lowercase letters, digits, `_` or `-`, at most 32.
    */
  def isNamespace(s: String): Boolean = {
    def lead(c: Char) = c >= 'a' && c <= 'z'
    def rest(c: Char) = lead(c) || (c >= '0' && c <= '9') || c == '_' || c == '-'
    s.nonEmpty && s.length <= 32 && lead(s.charAt(0)) && s.forall(rest)
  }

  /** Splits `<namespace>:<local>` at the first colon. Neither side is validated beyond being
    * present.
    */
  def split(value: String): Option[(String, String)] = {
    val i = if (value == null) -1 else value.indexOf(':')
    if (i <= 0 || i == value.length - 1) None
    else Some((value.substring(0, i), value.substring(i + 1)))
  }

  /** None when `value` is `<namespace>:<opaque token>` with a namespace accepted by `allowed`. */
  def namespacedProblem(
      value: String,
      allowed: String => Boolean,
      describe: String
  ): Option[String] =
    split(value) match {
      case None              => Some("must have the form " + describe)
      case Some((ns, local)) =>
        if (!isNamespace(ns))
          Some("namespace '" + ns + "' must be lowercase letters, digits, '_' or '-'")
        else if (ReservedPrefixes.contains(ns))
          Some("namespace '" + ns + "' is reserved for hashed IDs")
        else if (!allowed(ns)) Some("namespace '" + ns + "' is not accepted here; " + describe)
        else if (!Text.isToken(local))
          Some(
            "the part after '" + ns + ":' must be a token with no whitespace or control characters"
          )
        else None
    }

  /** Whether `value` is a valid node ID for the node class. DatasetSnapshot nodes are `dss1:<hex>`.
    */
  def nodeIdProblem(nodeClass: NodeClass, value: String): Option[String] = {
    val parsed: Either[Vector[ValidationError], Any] = nodeClass match {
      case NodeClass.Researcher      => ResearcherId.parse(value)
      case NodeClass.AuthorMention   => MentionId.parse(value)
      case NodeClass.Work            => WorkId.parse(value)
      case NodeClass.Venue           => VenueId.parse(value)
      case NodeClass.Institution     => InstitutionId.parse(value)
      case NodeClass.Topic           => TopicId.parse(value)
      case NodeClass.TextChunk       => ChunkId.parse(value)
      case NodeClass.DatasetSnapshot =>
        if (value != null && isHashed("dss1", value)) Right(value)
        else
          Left(Vector(ValidationError("$", "DatasetSnapshot ID must be dss1:<32 lowercase hex>")))
    }
    parsed match {
      case Right(_)     => None
      case Left(errors) => Some(errors.map(_.message).mkString("; "))
    }
  }

  /** The first node class whose grammar accepts `value`, when the class is not known in advance. */
  def anyNodeIdProblem(value: String): Option[String] =
    if (NodeClass.values.exists(c => nodeIdProblem(c, value).isEmpty)) None
    else Some("is not a valid ID of any graph node class")
}

/** Shared parse-only construction for an ID kind. */
abstract class IdCompanion[A](val kind: String) {

  protected def wrap(value: String): A

  /** None when `value` is valid for this kind, otherwise the reason. */
  protected def problem(value: String): Option[String]

  final def parse(value: String): Either[Vector[ValidationError], A] =
    if (value == null) Left(Vector(ValidationError("$", kind + " must not be null")))
    else
      problem(value) match {
        case None          => Right(wrap(value))
        case Some(message) => Left(Vector(ValidationError("$", kind + " " + message)))
      }

  final def isValid(value: String): Boolean = value != null && problem(value).isEmpty
}

sealed abstract case class WorkId(value: String) extends StableIdValue
object WorkId extends IdCompanion[WorkId]("workId") {
  protected def wrap(value: String): WorkId = new WorkId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("scw1", value)) None
    else
      IdGrammar.namespacedProblem(
        value,
        ns => SourceType.withNamespace.exists(_.namespace.contains(ns)),
        "<source namespace>:<source record ID> or scw1:<32 hex>, with a dataset source namespace"
      )
}

sealed abstract case class MentionId(value: String) extends StableIdValue
object MentionId extends IdCompanion[MentionId]("mentionId") {
  protected def wrap(value: String): MentionId = new MentionId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("mnt1", value)) None else Some("must be mnt1:<32 lowercase hex>")
}

sealed abstract case class ResearcherId(value: String) extends StableIdValue
object ResearcherId extends IdCompanion[ResearcherId]("researcherId") {
  protected def wrap(value: String): ResearcherId = new ResearcherId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("scr1", value)) None
    else if (value.startsWith("orcid:"))
      Orcid.problem(value.substring("orcid:".length)).map(m => "ORCID iD " + m)
    else if (value.startsWith("openalex:"))
      Some(
        "direct openalex: canonical researcher IDs are not supported by the current identity policy; an OpenAlex SOURCE author anchor, AnchorKey(OPENALEX, A<digits>), is supported and yields a scr1 ID"
      )
    else Some("must be orcid:<validated ORCID iD> or scr1:<32 lowercase hex>")
}

sealed abstract case class CoauthorEdgeId(value: String) extends StableIdValue
object CoauthorEdgeId extends IdCompanion[CoauthorEdgeId]("coauthorEdgeId") {
  protected def wrap(value: String): CoauthorEdgeId = new CoauthorEdgeId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("ce1", value)) None else Some("must be ce1:<32 lowercase hex>")
}

sealed abstract case class GraphEdgeId(value: String) extends StableIdValue
object GraphEdgeId extends IdCompanion[GraphEdgeId]("graphEdgeId") {
  protected def wrap(value: String): GraphEdgeId = new GraphEdgeId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("ge1", value)) None else Some("must be ge1:<32 lowercase hex>")
}

sealed abstract case class ChunkId(value: String) extends StableIdValue
object ChunkId extends IdCompanion[ChunkId]("chunkId") {
  protected def wrap(value: String): ChunkId = new ChunkId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("chk1", value)) None else Some("must be chk1:<32 lowercase hex>")
}

sealed abstract case class EvidenceId(value: String) extends StableIdValue
object EvidenceId extends IdCompanion[EvidenceId]("evidenceId") {
  protected def wrap(value: String): EvidenceId = new EvidenceId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("ev1", value)) None else Some("must be ev1:<32 lowercase hex>")
}

sealed abstract case class EvidenceBundleId(value: String) extends StableIdValue
object EvidenceBundleId extends IdCompanion[EvidenceBundleId]("evidenceBundleId") {
  protected def wrap(value: String): EvidenceBundleId = new EvidenceBundleId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("evb1", value)) None else Some("must be evb1:<32 lowercase hex>")
}

sealed abstract case class MatchDecisionId(value: String) extends StableIdValue
object MatchDecisionId extends IdCompanion[MatchDecisionId]("matchDecisionId") {
  protected def wrap(value: String): MatchDecisionId = new MatchDecisionId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("md1", value)) None else Some("must be md1:<32 lowercase hex>")
}

sealed abstract case class VenueId(value: String) extends StableIdValue
object VenueId extends IdCompanion[VenueId]("venueId") {
  protected def wrap(value: String): VenueId = new VenueId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("scv1", value)) None
    else
      IdGrammar.namespacedProblem(
        value,
        ns => ns != "orcid",
        "<namespace>:<source ID> (not orcid:, which names researchers) or scv1:<32 hex>"
      )
}

sealed abstract case class InstitutionId(value: String) extends StableIdValue
object InstitutionId extends IdCompanion[InstitutionId]("institutionId") {
  protected def wrap(value: String): InstitutionId = new InstitutionId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("sci1", value)) None
    else
      IdGrammar.namespacedProblem(
        value,
        ns => ns != "orcid",
        "<namespace>:<source ID> (not orcid:, which names researchers) or sci1:<32 hex>"
      )
}

sealed abstract case class TopicId(value: String) extends StableIdValue
object TopicId extends IdCompanion[TopicId]("topicId") {
  protected def wrap(value: String): TopicId = new TopicId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("sct1", value)) None
    else
      IdGrammar.namespacedProblem(
        value,
        ns => ns != "orcid",
        "<namespace>:<source ID> (not orcid:, which names researchers) or sct1:<32 hex>"
      )
}

/** A runtime query ID. Services allocate these, so the grammar is loose: `qry-` and 8 to 64 ASCII
  * letters or digits. It is not part of any hash formula in this package except as an opaque field.
  */
sealed abstract case class QueryId(value: String) extends StableIdValue
object QueryId extends IdCompanion[QueryId]("queryId") {
  protected def wrap(value: String): QueryId = new QueryId(value) {}
  protected def problem(value: String): Option[String] = {
    val tail = if (value.startsWith("qry-")) value.substring(4) else ""
    val ok = tail.length >= 8 && tail.length <= 64 &&
      tail.forall(c => (c >= '0' && c <= '9') || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z'))
    if (ok) None else Some("must be qry- followed by 8 to 64 ASCII letters or digits")
  }
}

/** A run identity: `run-` and 32 lowercase hex characters, from 16 bytes of fresh entropy.
  *
  * Two separate things, deliberately apart:
  *   - Formatting is the pure function `RunId.format`, from 16 bytes to a RunId, and `RunId.parse`.
  *   - Allocation is `RunIdAllocator`, which draws fresh entropy once per call.
  *
  * A RunId is allocated once, held as a value, and written and read by the codecs as a plain
  * string. No codec allocates. No timestamp is an input. The downloader's `dblp-run-<32hex>`
  * identity is a different scheme and is not touched here.
  */
sealed abstract case class RunId(value: String) extends StableIdValue
object RunId extends IdCompanion[RunId]("runId") {
  val ByteLength = 16

  protected def wrap(value: String): RunId = new RunId(value) {}
  protected def problem(value: String): Option[String] =
    if (
      value.length == 4 + IdGrammar.HexLength && value
        .startsWith("run-") && IdGrammar.isLowerHex(value, 4)
    ) None
    else Some("must be run- followed by 32 lowercase hex characters")

  /** Deterministic formatting of exactly 16 bytes. The same bytes always give the same RunId. */
  def format(entropy: Array[Byte]): Either[Vector[ValidationError], RunId] =
    if (entropy == null || entropy.length != ByteLength)
      Left(Vector(ValidationError("$", "runId needs exactly " + ByteLength + " bytes of entropy")))
    else parse("run-" + IdHash.hex(entropy))
}

/** A source of random bytes. Inject a fixed one in tests. */
trait EntropySource {

  /** Fills `bytes` completely. */
  def fill(bytes: Array[Byte]): Unit
}

object EntropySource {

  /** The default: `java.security.SecureRandom`. */
  val secure: EntropySource = new EntropySource {
    private val random = new java.security.SecureRandom()
    def fill(bytes: Array[Byte]): Unit = random.nextBytes(bytes)
  }
}

/** Allocates fresh run identities. One call, one 16-byte draw, one RunId. Hold the result: ask for
  * a new one only when starting a new execution.
  */
final class RunIdAllocator(entropy: EntropySource) {

  def this() = this(EntropySource.secure)

  def allocate(): RunId = {
    val bytes = new Array[Byte](RunId.ByteLength)
    entropy.fill(bytes)
    RunId.format(bytes) match {
      case Right(id)    => id
      case Left(errors) => throw new IllegalStateException(errors.mkString("; "))
    }
  }
}

// ---- Phase 4C additions (additive only) ------------------------------------------------------------
//
// The IDs of the two source-assertion records (SourceAssertions.scala). They are not graph node IDs.
// Their prefixes `sia1` and `sas1` are deliberately NOT added to IdGrammar.ReservedPrefixes: doing so
// would narrow the accepted input of existing codecs (venue, institution, topic, external IDs), and
// the Phase 4C design keeps those byte- and input-compatible. Typed fields keep them apart.

/** The ID of one source identifier assertion: `sia1:<32 lowercase hex>`. */
sealed abstract case class SourceAssertionId(value: String) extends StableIdValue
object SourceAssertionId extends IdCompanion[SourceAssertionId]("sourceAssertionId") {
  protected def wrap(value: String): SourceAssertionId = new SourceAssertionId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("sia1", value)) None else Some("must be sia1:<32 lowercase hex>")
}

/** The ID of one source association: `sas1:<32 lowercase hex>`. */
sealed abstract case class SourceAssociationId(value: String) extends StableIdValue
object SourceAssociationId extends IdCompanion[SourceAssociationId]("sourceAssociationId") {
  protected def wrap(value: String): SourceAssociationId = new SourceAssociationId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("sas1", value)) None else Some("must be sas1:<32 lowercase hex>")
}

// ---- Phase 4D additions (additive only) ------------------------------------------------------------
//
// The IDs of the three exact-identifier records (ExactIdentifiers.scala). They are not graph node
// IDs. As for `sia1` and `sas1`, their prefixes `eio1`, `eig1` and `exc1` are deliberately NOT added
// to IdGrammar.ReservedPrefixes, so the accepted input of every existing codec stays unchanged.

/** The ID of one exact-identifier observation: `eio1:<32 lowercase hex>`. */
sealed abstract case class ExactObservationId(value: String) extends StableIdValue
object ExactObservationId extends IdCompanion[ExactObservationId]("exactObservationId") {
  protected def wrap(value: String): ExactObservationId = new ExactObservationId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("eio1", value)) None else Some("must be eio1:<32 lowercase hex>")
}

/** The ID of one exact-identifier group: `eig1:<32 lowercase hex>`. */
sealed abstract case class ExactGroupId(value: String) extends StableIdValue
object ExactGroupId extends IdCompanion[ExactGroupId]("exactGroupId") {
  protected def wrap(value: String): ExactGroupId = new ExactGroupId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("eig1", value)) None else Some("must be eig1:<32 lowercase hex>")
}

/** The ID of one exact-identifier conflict: `exc1:<32 lowercase hex>`. */
sealed abstract case class ExactConflictId(value: String) extends StableIdValue
object ExactConflictId extends IdCompanion[ExactConflictId]("exactConflictId") {
  protected def wrap(value: String): ExactConflictId = new ExactConflictId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("exc1", value)) None else Some("must be exc1:<32 lowercase hex>")
}

// ---- Phase 4E additions (additive only) ------------------------------------------------------------
//
// The IDs of the candidate-generation records (MatchCandidates.scala). They are not graph node IDs,
// and neither is an identity, a match or a decision ID. As for `eio1`, `eig1` and `exc1`, their
// prefixes `cbk1` and `mc1` are deliberately NOT added to IdGrammar.ReservedPrefixes, so the accepted
// input of every existing codec stays unchanged (risk R-8).

/** The ID of one candidate block: `cbk1:<32 lowercase hex>`. It names a blocking key, not a set. */
sealed abstract case class CandidateBlockId(value: String) extends StableIdValue
object CandidateBlockId extends IdCompanion[CandidateBlockId]("candidateBlockId") {
  protected def wrap(value: String): CandidateBlockId = new CandidateBlockId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("cbk1", value)) None else Some("must be cbk1:<32 lowercase hex>")
}

/** The ID of one match candidate: `mc1:<32 lowercase hex>`. Candidate generation only: the ID names
  * a pair worth comparing, never a match.
  */
sealed abstract case class MatchCandidateId(value: String) extends StableIdValue
object MatchCandidateId extends IdCompanion[MatchCandidateId]("matchCandidateId") {
  protected def wrap(value: String): MatchCandidateId = new MatchCandidateId(value) {}
  protected def problem(value: String): Option[String] =
    if (IdGrammar.isHashed("mc1", value)) None else Some("must be mc1:<32 lowercase hex>")
}
