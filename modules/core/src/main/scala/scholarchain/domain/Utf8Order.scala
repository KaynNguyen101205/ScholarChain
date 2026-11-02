package scholarchain.domain

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/** Strict UTF-8 encoding. An unpaired surrogate raises IllegalArgumentException rather than being
  * replaced with `?`, because a replacement would make distinct strings hash and sort alike. Every
  * validated type in this package is well formed, so the exception marks a programming error.
  */
object Utf8 {

  def encode(value: String): Array[Byte] = {
    val encoder = StandardCharsets.UTF_8
      .newEncoder()
      .onMalformedInput(CodingErrorAction.REPORT)
      .onUnmappableCharacter(CodingErrorAction.REPORT)
    try {
      val buffer: ByteBuffer = encoder.encode(CharBuffer.wrap(value))
      val bytes = new Array[Byte](buffer.remaining())
      buffer.get(bytes)
      bytes
    } catch {
      case _: java.nio.charset.CharacterCodingException =>
        throw new IllegalArgumentException("string is not well-formed Unicode (unpaired surrogate)")
    }
  }
}

/** The one ordering rule for every canonical pair and every sorted wire map: unsigned lexicographic
  * comparison of UTF-8 bytes, which equals code point order.
  *
  * It is deliberately not `String.compareTo`, which orders UTF-16 code units. The two disagree for
  * supplementary characters: U+FF5E sorts after U+1F600 in UTF-16 order and before it in UTF-8 and
  * code point order. Spark SQL compares UTF-8 bytes, so only this rule agrees with it.
  */
object UnsignedUtf8 {

  /** Primitive. Throws NullPointerException for a null argument and IllegalArgumentException for an
    * unpaired surrogate. Callers validate first: no public function that returns an Either or an
    * Option reaches it with unvalidated text (`PairOrder` checks both endpoints before it calls).
    */
  def compare(a: String, b: String): Int = {
    val x = Utf8.encode(a)
    val y = Utf8.encode(b)
    val n = math.min(x.length, y.length)
    var i = 0
    var result = 0
    while (result == 0 && i < n) {
      result = (x(i) & 0xff) - (y(i) & 0xff)
      i += 1
    }
    if (result != 0) result else x.length - y.length
  }

  val ordering: Ordering[String] = new Ordering[String] {
    def compare(a: String, b: String): Int = UnsignedUtf8.compare(a, b)
  }

  def sorted(values: Vector[String]): Vector[String] = values.sorted(ordering)

  def isStrictlyAscending(values: Vector[String]): Boolean = {
    var ok = true
    var i = 1
    while (ok && i < values.size) {
      ok = compare(values(i - 1), values(i)) < 0
      i += 1
    }
    ok
  }
}

/** Anything with a single canonical string form. All typed IDs are one. */
trait StableIdValue {
  def value: String
}

/** Evidence that `A` is one concrete typed-ID class, so a pair is always two IDs of the same kind.
  * `PairOrder.canonicalizeIds` requires one. Type inference would otherwise widen two different ID
  * classes (a ResearcherId and a MentionId) to their common supertype and accept them as one pair.
  *
  * The trait is sealed and every instance is in its companion, so no code outside this file can add
  * a kind. It uses only invariant type parameters and plain implicit values, so it resolves the
  * same way in Scala 2.12 and Scala 3.
  */
sealed trait PairableId[A <: StableIdValue]

object PairableId {
  private def instance[A <: StableIdValue]: PairableId[A] = new PairableId[A] {}

  implicit val workId: PairableId[WorkId] = instance[WorkId]
  implicit val mentionId: PairableId[MentionId] = instance[MentionId]
  implicit val researcherId: PairableId[ResearcherId] = instance[ResearcherId]
  implicit val coauthorEdgeId: PairableId[CoauthorEdgeId] = instance[CoauthorEdgeId]
  implicit val graphEdgeId: PairableId[GraphEdgeId] = instance[GraphEdgeId]
  implicit val chunkId: PairableId[ChunkId] = instance[ChunkId]
  implicit val evidenceId: PairableId[EvidenceId] = instance[EvidenceId]
  implicit val evidenceBundleId: PairableId[EvidenceBundleId] = instance[EvidenceBundleId]
  implicit val matchDecisionId: PairableId[MatchDecisionId] = instance[MatchDecisionId]
  implicit val venueId: PairableId[VenueId] = instance[VenueId]
  implicit val institutionId: PairableId[InstitutionId] = instance[InstitutionId]
  implicit val topicId: PairableId[TopicId] = instance[TopicId]
  implicit val queryId: PairableId[QueryId] = instance[QueryId]
  implicit val runId: PairableId[RunId] = instance[RunId]
}

/** Canonical undirected pair rules, shared by CoauthorEdge, CoauthorPairCandidate, and undirected
  * GraphEdge. A canonical pair `(a, b)` satisfies `a < b` strictly under UnsignedUtf8. Equal
  * endpoints are a self-pair and are never valid. A reversed pair is valid input nowhere that
  * canonical input is required, and `canonicalize` is the one way to repair it.
  *
  * Every function here is total over String input: a null endpoint or an endpoint that is not
  * well-formed Unicode (an unpaired surrogate) is reported as a problem or a Left, never thrown.
  * Only well-formed, non-null endpoints reach `UnsignedUtf8.compare`, whose exception contract is
  * therefore unreachable from this object.
  */
object PairOrder {

  /** The reason an endpoint pair cannot be ordered at all (null or not well-formed), if any. */
  private def endpointProblem(a: String, b: String): Option[String] =
    if (a == null || b == null) Some("pair endpoints must not be null")
    else if (!Text.isWellFormed(a) || !Text.isWellFormed(b))
      Some("pair endpoints must be well-formed Unicode")
    else None

  /** None when `(a, b)` is canonical, otherwise the reason it is not. A null endpoint, an endpoint
    * that is not well-formed Unicode, a self-pair, and a reversed pair are each a problem; this
    * never throws. `canonicalize` reports the same reason for everything except a reversed pair,
    * which it repairs.
    */
  def problem(a: String, b: String): Option[String] =
    endpointProblem(a, b).orElse {
      val c = UnsignedUtf8.compare(a, b)
      if (c == 0) Some("self-pair: both endpoints are " + a)
      else if (c > 0)
        Some("endpoints are reversed: " + a + " must sort after " + b + ", not before")
      else None
    }

  /** True exactly when `problem(a, b)` is empty. Total: false for null or malformed text. */
  def isCanonical(a: String, b: String): Boolean = problem(a, b).isEmpty

  /** Sorts a pair into canonical order. Left for a null endpoint, an endpoint that is not
    * well-formed Unicode, or a self-pair. Never throws.
    */
  def canonicalize(a: String, b: String): Either[Vector[ValidationError], (String, String)] =
    endpointProblem(a, b) match {
      case Some(message) => Left(Vector(ValidationError("$", message)))
      case None          =>
        val c = UnsignedUtf8.compare(a, b)
        if (c == 0) Left(Vector(ValidationError("$", "self-pair: both endpoints are " + a)))
        else if (c < 0) Right((a, b))
        else Right((b, a))
    }

  /** Canonical order for two IDs of the same typed-ID class. Two different classes do not compile,
    * because `A` must have a `PairableId` instance and the common supertype of two classes has
    * none. Left for a null ID or a self-pair.
    */
  def canonicalizeIds[A <: StableIdValue](x: A, y: A)(implicit
      pairable: PairableId[A]
  ): Either[Vector[ValidationError], (A, A)] =
    if (x == null || y == null)
      Left(Vector(ValidationError("$", "pair endpoints must not be null")))
    else
      canonicalize(x.value, y.value).map { case (first, _) =>
        if (first == x.value) (x, y) else (y, x)
      }
}
