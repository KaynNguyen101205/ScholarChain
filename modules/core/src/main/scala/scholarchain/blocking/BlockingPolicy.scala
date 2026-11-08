package scholarchain.blocking

import upickle.default.ReadWriter

import scholarchain.domain.{
  CandidateSide,
  CandidateSideV2,
  IdentifierNamespace,
  NoBlockOutcome,
  SourceSubjectKind,
  UnsignedUtf8,
  Utf8,
  ValidationError,
  WireEnum,
  WireEnumCompanion
}

// Policy blocking-key-v1, sections 6 to 12: families, ladders, key texts, `rootKeyText` and the
// no-block outcomes. The only specification is
// modules/entity-resolution/policy/blocking-key-v1.md (owner entity-resolution-engineer). This
// file implements it; a change of any rule needs a new label and an entity-resolution-engineer
// consult review.
//
// Policy blocking-key-v2 (modules/entity-resolution/policy/blocking-key-v2.md, ACCEPTED by human
// order phase-5a/68 at SHA-256 a742dfcb...428a, work order 5A-DOM-1) adds the families WV (venue
// name, WORK) and RA (provider institution ID, MENTION). Families are LABEL-SCOPED (v2 sections 3,
// 7 and 8): `values` and the one-argument `forKind` stay exactly the seven v1 families, every v2
// iteration takes the label's list (`forLabel`, `forKind(label, kind)`), and only wire-name
// resolution uses the union of all labels' families (`BlockingFamily.AllLabels`). Every v1 key text
// and function is unchanged.
//
// PC-35 exception to the header rule of WireEnums.scala ("adding a member is a contract change
// and needs a new schema version for every record that carries the enum"): `BlockingFamily` gains
// WV and RA under the new policy label `blocking-key-v2`, not under new schema versions. The
// published candidate schemas keep their `-v1` names and bytes, and every record validates its
// decoded family against its own label, so a `blocking-key-v1` record naming WV or RA is still
// rejected. Only the never-published side codec has a new version, `candidate-side-v2`.
//
// CANDIDATE GENERATION ONLY; NOT IDENTITY, NOT A MATCH. A shared key says only that two records
// are worth comparing. Nothing here is a score, a threshold, a decision, a ranking or a cluster.
//
// Build compatibility: shared source for `core` (Scala 3) and `core212` (Scala 2.12). Sealed
// abstract classes, case objects and pattern-match tables only.

/** A blocking family (`blocking-key-v1` section 8, `blocking-key-v2` section 7). `lastLevel` is the
  * top of its strict ladder. Which families a label has is label-scoped: see
  * [[BlockingFamily.forLabel]]. Adding a member needs a new policy label.
  */
sealed abstract class BlockingFamily(
    val wire: String,
    val subjectKind: SourceSubjectKind,
    val lastLevel: Int
) extends WireEnum

object BlockingFamily extends WireEnumCompanion[BlockingFamily]("BlockingFamily") {
  case object R1 extends BlockingFamily("R1", SourceSubjectKind.Mention, 2)
  case object RX extends BlockingFamily("RX", SourceSubjectKind.Mention, 0)
  case object RW extends BlockingFamily("RW", SourceSubjectKind.Mention, 0)
  case object W1 extends BlockingFamily("W1", SourceSubjectKind.Work, 2)
  case object W2 extends BlockingFamily("W2", SourceSubjectKind.Work, 2)
  case object W3 extends BlockingFamily("W3", SourceSubjectKind.Work, 1)
  case object WX extends BlockingFamily("WX", SourceSubjectKind.Work, 0)

  /** `blocking-key-v2` only: the venue-name family (section 5). */
  case object WV extends BlockingFamily("WV", SourceSubjectKind.Work, 2)

  /** `blocking-key-v2` only: the provider-institution family (section 6). */
  case object RA extends BlockingFamily("RA", SourceSubjectKind.Mention, 0)

  /** The seven families of `blocking-key-v1`, in policy order. This is the v1 list: it never holds
    * WV or RA, so every v1 iteration over it (counter catalogs, key evaluation, sums) is unchanged.
    * `fromWire` and `parse` resolve against it alone; use [[AllLabels]] to resolve any label's
    * name.
    */
  val values: Vector[BlockingFamily] = Vector(R1, RX, RW, W1, W2, W3, WX)

  /** The seven families of `blocking-key-v1`, in policy order (the same list as `values`). */
  def v1: Vector[BlockingFamily] = values

  /** The nine families of `blocking-key-v2`, in the order of its section 7. */
  def v2: Vector[BlockingFamily] = Vector(R1, RX, RW, RA, W1, W2, W3, WX, WV)

  implicit val rw: ReadWriter[BlockingFamily] = readWriter

  /** The family list of a blocking label, or None for an unsupported label. */
  def forLabel(blockingPolicyVersion: String): Option[Vector[BlockingFamily]] =
    if (blockingPolicyVersion == BlockingPolicy.Version) Some(v1)
    else if (blockingPolicyVersion == BlockingPolicy.VersionV2) Some(v2)
    else None

  /** True when `family` is a family of the (supported) label. */
  def belongsTo(blockingPolicyVersion: String, family: BlockingFamily): Boolean =
    forLabel(blockingPolicyVersion).exists(_.contains(family))

  /** The `blocking-key-v1` families of one subject kind, in policy order: R1, RX, RW for MENTION
    * and W1, W2, W3, WX for WORK. Empty for any other kind. Unchanged by `blocking-key-v2`.
    */
  def forKind(kind: SourceSubjectKind): Vector[BlockingFamily] =
    values.filter(_.subjectKind == kind)

  /** The families of one subject kind under a label, in that label's order, or None for an
    * unsupported label (as [[forLabel]]), so an unvalidated label cannot pass as zero families.
    * Under a supported label the vector is empty only for a kind with no family. Under
    * `blocking-key-v1` it equals the one-argument `forKind`; under `blocking-key-v2` it is R1, RX,
    * RW, RA for MENTION and W1, W2, W3, WX, WV for WORK.
    */
  def forKind(
      blockingPolicyVersion: String,
      kind: SourceSubjectKind
  ): Option[Vector[BlockingFamily]] =
    forLabel(blockingPolicyVersion).map(_.filter(_.subjectKind == kind))

  /** Wire-name resolution against the union of every label's families (`blocking-key-v2` section 8,
    * "Decoding is not iteration"). Resolving a name is not acceptance: every record validation then
    * checks the decoded family against that record's own label. Never iterate this list.
    */
  object AllLabels extends WireEnumCompanion[BlockingFamily]("BlockingFamily") {
    def values: Vector[BlockingFamily] = BlockingFamily.values ++ Vector(WV, RA)
  }

  /** The level tag, the first component of every key text of (family, level). */
  def tag(family: BlockingFamily, level: Int): Option[String] =
    (family, level) match {
      case (R1, 0) => Some("R1")
      case (R1, 1) => Some("R1F")
      case (R1, 2) => Some("R1C")
      case (RX, 0) => Some("RX")
      case (RW, 0) => Some("RW")
      case (W1, 0) => Some("W1")
      case (W1, 1) => Some("W1Y")
      case (W1, 2) => Some("W1YA")
      case (W2, 0) => Some("W2")
      case (W2, 1) => Some("W2A")
      case (W2, 2) => Some("W2AY")
      case (W3, 0) => Some("W3")
      case (W3, 1) => Some("W3T")
      case (WX, 0) => Some("WX")
      case (WV, 0) => Some("WV")
      case (WV, 1) => Some("WVA")
      case (WV, 2) => Some("WVAT")
      case (RA, 0) => Some("RA")
      case _       => None
    }

  /** True for RX, RW and WX, the families whose blocks may cite a J04 group (policy section 13). WV
    * and RA cite none (`blocking-key-v2` section 6.2: J04 indexes no `openalex-institution`).
    */
  def citesExactGroup(family: BlockingFamily): Boolean =
    family == RX || family == RW || family == WX
}

/** The three explicit bounds of key evaluation. `maxKeysPerSubject` and `maxKeyBytes` are run
  * parameters and `maxContextKeysPerMention` is `matching.blockingMaxContextKeysPerMention`. None
  * has a default anywhere: each is passed in, and each must be at least 1.
  */
sealed abstract case class BlockingKeyBounds(
    maxKeysPerSubject: Int,
    maxKeyBytes: Int,
    maxContextKeysPerMention: Int
)

object BlockingKeyBounds {
  def create(
      maxKeysPerSubject: Int,
      maxKeyBytes: Int,
      maxContextKeysPerMention: Int
  ): Either[Vector[ValidationError], BlockingKeyBounds] = {
    val errors = Vector(
      ("maxKeysPerSubject", maxKeysPerSubject),
      ("maxKeyBytes", maxKeyBytes),
      ("maxContextKeysPerMention", maxContextKeysPerMention)
    ).collect { case (path, v) if v < 1 => ValidationError(path, "must be at least 1, got " + v) }
    if (errors.nonEmpty) Left(errors)
    else Right(new BlockingKeyBounds(maxKeysPerSubject, maxKeyBytes, maxContextKeysPerMention) {})
  }
}

/** What one (subject, family, level) gets under policy section 11: membership in one block per key
  * text, or exactly one no-block outcome with its `keyCount`.
  */
sealed abstract class KeyResult

object KeyResult {

  /** Membership: one block per key text, sorted ascending under UnsignedUtf8 and distinct. */
  final case class Keys(keyTexts: Vector[String]) extends KeyResult

  /** A no-block outcome. `keyCount` is 0 for NO_KEY and NO_FALLBACK_KEY, and `|K|` otherwise. */
  final case class NoBlock(outcome: NoBlockOutcome, keyCount: Long) extends KeyResult
}

/** The pure functions of `blocking-key-v1` and `blocking-key-v2`. They read the candidate side
  * values only, and no clock, randomness, locale, environment or corpus statistic. A side's own
  * `blockingPolicyVersion` decides which families it has.
  */
object BlockingPolicy {

  /** The label `blocking-key-v1`. Records carry it as `blockingPolicyVersion`. */
  val Version: String = "blocking-key-v1"

  /** The label `blocking-key-v2` (ACCEPTED by human order phase-5a/68). */
  val VersionV2: String = "blocking-key-v2"

  /** The exact allowlist of blocking labels a record may carry. */
  val supported: Vector[String] = Vector(Version, VersionV2)

  /** The OpenAlex upstream label that `blocking-key-v2` is bound to (section 10, PC-23). */
  val OpenAlexSliceV2: String = "openalex-slice-v2"

  /** What `blocking-key-v1` is bound to. Unchanged by v2. Changing any bound value needs a new
    * label.
    */
  def binding: Vector[(String, String)] =
    Vector(
      "unicode" -> BlockingText.UnicodeVersion,
      "candidate-side" -> CandidateSide.schemaVersion
    )

  /** What a supported label is bound to, or None. `blocking-key-v1` is [[binding]], unchanged.
    * `blocking-key-v2` records Unicode 13.0, the side codec `candidate-side-v2` and its OpenAlex
    * pin `openalex-slice-v2` (sections 10 and 16 D3).
    */
  def bindingFor(blockingPolicyVersion: String): Option[Vector[(String, String)]] =
    if (blockingPolicyVersion == Version) Some(binding)
    else if (blockingPolicyVersion == VersionV2)
      Some(
        Vector(
          "unicode" -> BlockingText.UnicodeVersion,
          "candidate-side" -> CandidateSideV2.schemaVersion,
          "openalex-slice" -> OpenAlexSliceV2
        )
      )
    else None

  /** The family list of a label: [[BlockingFamily.forLabel]]. */
  def families(blockingPolicyVersion: String): Option[Vector[BlockingFamily]] =
    BlockingFamily.forLabel(blockingPolicyVersion)

  /** `lastLevel(family)`: R1 2, W1 2, W2 2, W3 1, RX 0, RW 0, WX 0; under v2 also WV 2, RA 0. */
  def lastLevel(family: BlockingFamily): Int = family.lastLevel

  /** The levels of a family, 0 to `lastLevel`. */
  def levels(family: BlockingFamily): Vector[Int] = (0 to family.lastLevel).toVector

  private def fail[A](path: String, message: String): Either[Vector[ValidationError], A] =
    Left(Vector(ValidationError(path, message)))

  /** None when `family` is a family of the supported label, otherwise the reason. */
  private def labelProblem(label: String, family: BlockingFamily): Option[ValidationError] =
    if (label == null || !supported.contains(label))
      Some(
        ValidationError(
          "blockingPolicyVersion",
          "unsupported blocking label; supported: " + supported.mkString("[", ", ", "]")
        )
      )
    else if (family != null && !BlockingFamily.belongsTo(label, family))
      Some(ValidationError("family", family.wire + " is not a family of " + label))
    else None

  private def checkLevel(family: BlockingFamily, level: Int): Option[ValidationError] =
    if (family == null) Some(ValidationError("family", "must not be null"))
    else if (level < 0 || level > family.lastLevel)
      Some(
        ValidationError(
          "level",
          "must be between 0 and " + family.lastLevel + " for family " + family.wire + ", got " +
            level
        )
      )
    else None

  // ---- key sets (policy sections 3 to 8) ---------------------------------------------------------

  private def orUnderscore(v: Option[String]): String = v.getOrElse("_")

  private def sortedDistinct(keys: Vector[String]): Vector[String] =
    UnsignedUtf8.sorted(keys.distinct)

  private def values(side: CandidateSide, ns: IdentifierNamespace): Vector[String] =
    side.identifiers.filter(_.namespace == ns).map(_.normalizedValue).distinct

  /** `WV`: the distinct (namespace, value) pairs in the work namespaces `doi` and `openalex-work`.
    */
  private def workValues(side: CandidateSide): Vector[(String, String)] =
    side.identifiers
      .filter(i =>
        i.namespace == IdentifierNamespace.Doi || i.namespace == IdentifierNamespace.OpenAlexWork
      )
      .map(i => (i.namespace.wire, i.normalizedValue))
      .distinct

  /** `coFamilies`: the distinct families of the other authors of the mention's own work. */
  private def coFamilies(side: CandidateSide, position: Int): Vector[String] =
    side.authorNames.zipWithIndex
      .collect { case (n, p) if p != position => BlockingText.name(n).family }
      .flatten
      .distinct

  /** `FF`: the family of the author at position 0, absent with no authors or no family there. */
  def firstAuthorFamily(side: CandidateSide): Option[String] =
    side.authorNames.headOption.flatMap(n => BlockingText.name(n).family)

  private def mentionKeys(side: CandidateSide, family: BlockingFamily, level: Int): Vector[String] =
    (side.normalizedName, side.position) match {
      case (Some(n), Some(position)) =>
        val np = BlockingText.name(n)
        (family, level) match {
          case (BlockingFamily.R1, 0) =>
            np.family.toVector.map(f => "R1|" + f + "|" + orUnderscore(np.i1))
          case (BlockingFamily.R1, 1) =>
            np.family.toVector.map(f => "R1F|" + f + "|" + orUnderscore(np.g1))
          case (BlockingFamily.R1, 2) =>
            np.family.toVector.flatMap(f =>
              coFamilies(side, position).map(c => "R1C|" + f + "|" + orUnderscore(np.g1) + "|" + c)
            )
          case (BlockingFamily.RX, 0) =>
            values(side, IdentifierNamespace.Orcid).map(v => "RX|orcid|" + v)
          case (BlockingFamily.RW, 0) =>
            np.family.toVector.flatMap(f =>
              workValues(side).map { case (ns, v) =>
                "RW|" + ns + "|" + f + "|" + orUnderscore(np.i1) + "|" + v
              }
            )
          case (BlockingFamily.RA, 0) =>
            // blocking-key-v2 section 6.2: one key per (ns, value) of IA(m).
            np.family.toVector.flatMap(f =>
              side.institutions.map(i =>
                "RA|" + i.namespace.wire + "|" + f + "|" + orUnderscore(np.i1) + "|" + i.value
              )
            )
          case _ => Vector.empty
        }
      case _ => Vector.empty
    }

  private def workKeys(side: CandidateSide, family: BlockingFamily, level: Int): Vector[String] = {
    val tp = BlockingText.title(side.normalizedTitle)
    val y = BlockingText.yearText(side.year)
    val ff = firstAuthorFamily(side)
    (family, level) match {
      case (BlockingFamily.W1, 0) => tp.t.toVector.map(t => "W1|" + t)
      case (BlockingFamily.W1, 1) => tp.t.toVector.map(t => "W1Y|" + t + "|" + orUnderscore(y))
      case (BlockingFamily.W1, 2) =>
        tp.t.toVector.map(t => "W1YA|" + t + "|" + orUnderscore(y) + "|" + orUnderscore(ff))
      case (BlockingFamily.W2, 0) => tp.s.toVector.map(s => "W2|" + s)
      case (BlockingFamily.W2, 1) => tp.s.toVector.map(s => "W2A|" + s + "|" + orUnderscore(ff))
      case (BlockingFamily.W2, 2) =>
        tp.s.toVector.map(s => "W2AY|" + s + "|" + orUnderscore(ff) + "|" + orUnderscore(y))
      case (BlockingFamily.W3, 0) =>
        (for { f <- ff; yy <- y } yield "W3|" + f + "|" + yy).toVector
      case (BlockingFamily.W3, 1) =>
        // The policy row: empty when s1 is absent. FF or Y absent is not reachable here, because
        // routing to level 1 needs a defined level-0 key; the set is then empty too (total).
        (for { f <- ff; yy <- y; s1 <- tp.s1 } yield "W3T|" + f + "|" + yy + "|" + s1).toVector
      case (BlockingFamily.WX, 0) =>
        values(side, IdentifierNamespace.Doi).map(v => "WX|doi|" + v)
      case (BlockingFamily.WV, l) =>
        // blocking-key-v2 section 5.4: VN, VS and Y are all required at every level.
        (for {
          vn <- side.venueName
          vs <- BlockingText.venue(vn).vs
          yy <- y
        } yield l match {
          case 0 => "WV|" + vs + "|" + yy
          case 1 => "WVA|" + vs + "|" + yy + "|" + orUnderscore(ff)
          case _ => "WVAT|" + vs + "|" + yy + "|" + orUnderscore(ff) + "|" + orUnderscore(tp.s1)
        }).toVector
      case _ => Vector.empty
    }
  }

  /** The key set `K(subject, family, level)` of policy section 8: the distinct key texts, sorted
    * ascending under UnsignedUtf8. Empty exactly when the level's key is undefined. A Left when the
    * family does not belong to the side's kind or to the side's own blocking label, or the level is
    * outside its ladder.
    */
  def keys(
      side: CandidateSide,
      family: BlockingFamily,
      level: Int
  ): Either[Vector[ValidationError], Vector[String]] =
    if (side == null) fail("side", "must not be null")
    else
      checkLevel(family, level) match {
        case Some(error) => Left(Vector(error))
        case None        =>
          if (family.subjectKind != side.subjectKind)
            fail(
              "family",
              family.wire + " is a " + family.subjectKind.wire + " family, not " +
                side.subjectKind.wire
            )
          else if (labelProblem(side.blockingPolicyVersion, family).isDefined)
            Left(labelProblem(side.blockingPolicyVersion, family).toVector)
          else if (side.subjectKind == SourceSubjectKind.Mention)
            Right(sortedDistinct(mentionKeys(side, family, level)))
          else Right(sortedDistinct(workKeys(side, family, level)))
      }

  /** The outcome of one (subject, family, level) that the subject reaches, in the order of policy
    * section 11: an empty key set, then the count bound (CONTEXT_KEY_OVERFLOW for R1 level 2,
    * TOO_MANY_KEYS for every other family), then KEY_TOO_LONG, then membership. A count or length
    * outcome withholds every key of that (subject, family, level), never a part of them.
    */
  def evaluate(
      side: CandidateSide,
      family: BlockingFamily,
      level: Int,
      bounds: BlockingKeyBounds
  ): Either[Vector[ValidationError], KeyResult] =
    if (bounds == null) fail("bounds", "must not be null")
    else
      keys(side, family, level).map { k =>
        val n = k.size.toLong
        if (k.isEmpty)
          KeyResult.NoBlock(
            if (level == 0) NoBlockOutcome.NoKey else NoBlockOutcome.NoFallbackKey,
            0L
          )
        else if (family == BlockingFamily.R1 && level == 2 && n > bounds.maxContextKeysPerMention)
          KeyResult.NoBlock(NoBlockOutcome.ContextKeyOverflow, n)
        else if (family != BlockingFamily.R1 && n > bounds.maxKeysPerSubject)
          KeyResult.NoBlock(NoBlockOutcome.TooManyKeys, n)
        else if (k.exists(t => Utf8.encode(t).length > bounds.maxKeyBytes))
          KeyResult.NoBlock(NoBlockOutcome.KeyTooLong, n)
        else KeyResult.Keys(k)
      }

  // ---- rootKeyText (policy section 10) ------------------------------------------------------------

  /** One component class of a key layout (policy section 10, step 5). */
  private sealed abstract class Part
  private final case class Literal(text: String) extends Part
  private case object TokenPart extends Part
  private case object TokenListPart extends Part
  private case object ShortListPart extends Part
  private case object CodePointPart extends Part
  private case object YearPart extends Part
  private case object NamespacePart extends Part
  private case object ValuePart extends Part
  private final case class OrUnderscore(part: Part) extends Part

  private def layout(family: BlockingFamily, level: Int): Vector[Part] = {
    val tag = Literal(BlockingFamily.tag(family, level).getOrElse(""))
    (family, level) match {
      case (BlockingFamily.R1, 0) => Vector(tag, TokenPart, OrUnderscore(CodePointPart))
      case (BlockingFamily.R1, 1) => Vector(tag, TokenPart, OrUnderscore(TokenPart))
      case (BlockingFamily.R1, 2) => Vector(tag, TokenPart, OrUnderscore(TokenPart), TokenPart)
      case (BlockingFamily.RX, 0) => Vector(tag, Literal("orcid"), ValuePart)
      case (BlockingFamily.RW, 0) =>
        Vector(tag, NamespacePart, TokenPart, OrUnderscore(CodePointPart), ValuePart)
      case (BlockingFamily.W1, 0) => Vector(tag, TokenListPart)
      case (BlockingFamily.W1, 1) => Vector(tag, TokenListPart, OrUnderscore(YearPart))
      case (BlockingFamily.W1, 2) =>
        Vector(tag, TokenListPart, OrUnderscore(YearPart), OrUnderscore(TokenPart))
      case (BlockingFamily.W2, 0) => Vector(tag, ShortListPart)
      case (BlockingFamily.W2, 1) => Vector(tag, ShortListPart, OrUnderscore(TokenPart))
      case (BlockingFamily.W2, 2) =>
        Vector(tag, ShortListPart, OrUnderscore(TokenPart), OrUnderscore(YearPart))
      case (BlockingFamily.W3, 0) => Vector(tag, TokenPart, YearPart)
      case (BlockingFamily.W3, 1) => Vector(tag, TokenPart, YearPart, TokenPart)
      case (BlockingFamily.WX, 0) => Vector(tag, Literal("doi"), ValuePart)
      case (BlockingFamily.WV, 0) => Vector(tag, ShortListPart, YearPart)
      case (BlockingFamily.WV, 1) => Vector(tag, ShortListPart, YearPart, OrUnderscore(TokenPart))
      case (BlockingFamily.WV, 2) =>
        Vector(tag, ShortListPart, YearPart, OrUnderscore(TokenPart), OrUnderscore(TokenPart))
      case (BlockingFamily.RA, 0) =>
        Vector(
          tag,
          Literal(IdentifierNamespace.OpenAlexInstitution.wire),
          TokenPart,
          OrUnderscore(CodePointPart),
          ValuePart
        )
      case _ => Vector.empty
    }
  }

  /** Splits at every `|`, keeping every empty component, leading and trailing ones included. */
  private def splitAll(s: String): Vector[String] = {
    val out = Vector.newBuilder[String]
    var start = 0
    var i = 0
    while (i < s.length) {
      if (s.charAt(i) == '|') {
        out += s.substring(start, i)
        start = i + 1
      }
      i += 1
    }
    out += s.substring(start)
    out.result()
  }

  /** Step 3 of policy section 10. None when the text cannot be split into the layout's count. */
  private def split(family: BlockingFamily, keyText: String, count: Int): Option[Vector[String]] =
    family match {
      case BlockingFamily.RX =>
        val prefix = "RX|orcid|"
        if (keyText.startsWith(prefix))
          Some(Vector("RX", "orcid", keyText.substring(prefix.length)))
        else None
      case BlockingFamily.WX =>
        val prefix = "WX|doi|"
        if (keyText.startsWith(prefix)) Some(Vector("WX", "doi", keyText.substring(prefix.length)))
        else None
      case BlockingFamily.RW | BlockingFamily.RA =>
        var bars = 0
        var fourth = -1
        var i = 0
        while (fourth < 0 && i < keyText.length) {
          if (keyText.charAt(i) == '|') {
            bars += 1
            if (bars == 4) fourth = i
          }
          i += 1
        }
        if (fourth < 0) None
        else Some(splitAll(keyText.substring(0, fourth)) :+ keyText.substring(fourth + 1))
      case _ =>
        val parts = splitAll(keyText)
        if (parts.size == count) Some(parts) else None
    }

  private def isTokenText(c: String): Boolean =
    c.nonEmpty && BlockingText.codePoints(c).forall(BlockingText.isLetterOrDigit)

  private def isTokenList(c: String): Boolean =
    c.nonEmpty && !c.startsWith(" ") && !c.endsWith(" ") && !c.contains("  ") &&
      BlockingText.codePoints(c).forall(cp => cp == 0x0020 || BlockingText.isLetterOrDigit(cp))

  private def matches(part: Part, c: String): Boolean =
    part match {
      case Literal(text) => c == text
      case TokenPart     => isTokenText(c)
      case TokenListPart => isTokenList(c)
      case ShortListPart => isTokenList(c) && c.count(_ == ' ') <= 2
      case CodePointPart =>
        val cps = BlockingText.codePoints(c)
        cps.size == 1 && BlockingText.isLetterOrDigit(cps.head)
      case YearPart =>
        val cps = BlockingText.codePoints(c)
        cps.size == 4 && cps.forall(cp => cp >= 0x0030 && cp <= 0x0039)
      case NamespacePart       => c == "doi" || c == "openalex-work"
      case ValuePart           => c.nonEmpty
      case OrUnderscore(inner) => c == "_" || matches(inner, c)
    }

  private def describe(part: Part): String =
    part match {
      case Literal(text)       => "exactly '" + text + "'"
      case TokenPart           => "a TOKEN of letters and digits"
      case TokenListPart       => "a TLIST of tokens joined by single spaces"
      case ShortListPart       => "an S list of 1 to 3 tokens joined by single spaces"
      case CodePointPart       => "one letter or digit code point"
      case YearPart            => "four ASCII digits"
      case NamespacePart       => "doi or openalex-work"
      case ValuePart           => "a non-empty value"
      case OrUnderscore(inner) => "'_' or " + describe(inner)
    }

  /** The component texts of a key text that has the layout of (family, level) under
    * `blocking-key-v1`, or the reasons it has not (policy section 10, steps 1 to 6). Unchanged by
    * v2: WV and RA are not v1 families, so they have no v1 layout.
    */
  def components(
      family: BlockingFamily,
      level: Int,
      keyText: String
  ): Either[Vector[ValidationError], Vector[String]] =
    components(Version, family, level, keyText)

  /** The component texts of a key text that has the layout of (family, level) under the label, or
    * the reasons it has not (`blocking-key-v1` section 10, `blocking-key-v2` section 9). Shape
    * only: stopwords, the venue stoplist, numeric-token removal, letter presence, `bt` invariance,
    * the year range, identifier grammar and consistency between components are not checked. A
    * family that is not one of the label's has no layout.
    */
  def components(
      blockingPolicyVersion: String,
      family: BlockingFamily,
      level: Int,
      keyText: String
  ): Either[Vector[ValidationError], Vector[String]] =
    labelProblem(blockingPolicyVersion, family).orElse(checkLevel(family, level)) match {
      case Some(error) => Left(Vector(error))
      case None        =>
        if (keyText == null) fail("keyText", "must not be null")
        else {
          val parts = layout(family, level)
          split(family, keyText, parts.size) match {
            case None =>
              fail(
                "keyText",
                "does not split into the " + parts.size + " components of the " +
                  BlockingFamily.tag(family, level).getOrElse("") + " layout"
              )
            case Some(cs) =>
              val problems = parts.zip(cs).zipWithIndex.collect {
                case ((part, c), i) if !matches(part, c) =>
                  ValidationError(
                    "keyText",
                    "component " + i + " of the " + BlockingFamily
                      .tag(family, level)
                      .getOrElse("") +
                      " layout must be " + describe(part)
                  )
              }
              if (problems.nonEmpty) Left(problems) else Right(cs)
          }
        }
    }

  /** `rootKeyText(family, level, keyText)` under `blocking-key-v1`: the key text of the level-0
    * root. It has a value exactly when the key text has the layout of (family, level); otherwise a
    * Left, never a guess. Unchanged by v2.
    */
  def rootKeyText(
      family: BlockingFamily,
      level: Int,
      keyText: String
  ): Either[Vector[ValidationError], String] =
    rootKeyText(Version, family, level, keyText)

  /** `rootKeyText(family, level, keyText)` under the label (`blocking-key-v2` section 9): a value
    * exactly when the key text has the layout of (family, level) under that label.
    */
  def rootKeyText(
      blockingPolicyVersion: String,
      family: BlockingFamily,
      level: Int,
      keyText: String
  ): Either[Vector[ValidationError], String] =
    components(blockingPolicyVersion, family, level, keyText).map { cs =>
      if (level == 0) keyText
      else
        family match {
          case BlockingFamily.R1 =>
            "R1|" + cs(1) + "|" + (if (cs(2) == "_") "_" else BlockingText.firstCodePoint(cs(2)))
          case BlockingFamily.W1 => "W1|" + cs(1)
          case BlockingFamily.W2 => "W2|" + cs(1)
          case BlockingFamily.WV => "WV|" + cs(1) + "|" + cs(2)
          case _                 => "W3|" + cs(1) + "|" + cs(2)
        }
    }

  /** The (namespace, value) of the J04 group a block of RX, RW or WX may cite (policy section 13):
    * (`orcid`, value) for RX, (`ns`, value) for RW and (`doi`, value) for WX. None for every other
    * family, and for a key text without the layout.
    */
  def citedKey(
      family: BlockingFamily,
      level: Int,
      keyText: String
  ): Option[(IdentifierNamespace, String)] =
    if (family == null || !BlockingFamily.citesExactGroup(family)) None
    else
      components(family, level, keyText).toOption.flatMap { cs =>
        IdentifierNamespace.fromWire(cs(1)).map(ns => (ns, cs.last))
      }
}
