package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

import scholarchain.domain.{IdHash, WireJson, WireValue}

// The synthetic P3 oracle of work order P4-P3-J01-SYNTH-01, read from the fixture files under
// src/test/resources/j01-synth/ (byte-exact copies of the verified P3 pack; see its SHA256SUMS).
// Every expected value here comes from those literal files. Nothing is read from a production
// output, so a producer cannot make an expectation true by emitting it.
//
// The comparator at the end is the one the specs use for a cutoff. Its negative controls in
// J01PreparationSpec must make it report a mismatch.
object J01SynthSupport {

  private val Dir = "/j01-synth/"

  def resource(name: String): Array[Byte] = {
    val stream = getClass.getResourceAsStream(Dir + name)
    require(stream != null, "missing fixture " + name)
    try stream.readAllBytes()
    finally stream.close()
  }

  def sha256Hex(bytes: Array[Byte]): String =
    IdHash.hex(MessageDigest.getInstance("SHA-256").digest(bytes))

  def text(bytes: Array[Byte]): String = new String(bytes, StandardCharsets.UTF_8)

  // ---- a small reader of the literal JSON -----------------------------------------------------

  private def failure(message: String): Nothing = throw new AssertionError(message)

  def json(name: String): WireValue =
    WireJson.parse(text(resource(name))) match {
      case Right(value) => value
      case Left(errors) => failure("fixture " + name + ": " + errors.mkString("; "))
    }

  def field(value: WireValue, name: String): WireValue =
    value match {
      case WireValue.WObject(fields) =>
        fields.collectFirst { case (`name`, found) => found }.getOrElse(failure("no field " + name))
      case _ => failure("not an object, looking for " + name)
    }

  def str(value: WireValue): String =
    value match {
      case WireValue.WString(s) => s
      case _                    => failure("not a string")
    }

  def long(value: WireValue): Long =
    value match {
      case WireValue.WNumber(t) => t.toLong
      case _                    => failure("not a number")
    }

  def items(value: WireValue): Vector[WireValue] =
    value match {
      case WireValue.WArray(xs) => xs
      case _                    => failure("not an array")
    }

  def optionalString(value: WireValue): Option[String] =
    value match {
      case WireValue.WNull => None
      case other           => Some(str(other))
    }

  // ---- the literal expectations ---------------------------------------------------------------

  /** One framed source record, as `source-frames.expected.json` states it. `sha` is bare hex. */
  final case class ExpectedFrame(
      ordinal: Int,
      key: String,
      workId: String,
      offset: Long,
      length: Long,
      sha: String,
      equivalenceClass: Option[String],
      authorCount: Int,
      title: Option[String],
      rejection: Option[String],
      partition: String
  )

  lazy val frames: Vector[ExpectedFrame] =
    items(json("source-frames.expected.json")).map { f =>
      ExpectedFrame(
        long(field(f, "ordinal")).toInt,
        str(field(f, "key")),
        str(field(f, "work_id")),
        long(field(f, "source_offset")),
        long(field(f, "byte_length")),
        str(field(f, "frame_sha256")),
        optionalString(field(f, "expected_equivalence_class")),
        long(field(f, "expected_author_count")).toInt,
        optionalString(field(f, "expected_decoded_title")),
        optionalString(field(f, "expected_rejection")),
        str(field(f, "logical_partition"))
      )
    }

  def frame(ordinal: Int): ExpectedFrame = frames.find(_.ordinal == ordinal).get

  final case class ExpectedGroup(
      workId: String,
      occurrences: Vector[Int],
      variants: Vector[Vector[Int]],
      duplicates: Int,
      published: Boolean,
      eligible: Boolean,
      representative: Option[Int]
  )

  lazy val expected: WireValue = json("expected.json")

  lazy val groups: Vector[ExpectedGroup] =
    items(field(expected, "groups")).map { g =>
      ExpectedGroup(
        str(field(g, "work_id")),
        items(field(g, "occurrences")).map(long(_).toInt),
        items(field(g, "variants")).map(v => items(v).map(long(_).toInt)),
        long(field(g, "duplicate_occurrences")).toInt,
        field(g, "published") == WireValue.WBool(true),
        field(g, "eligible") == WireValue.WBool(true),
        field(g, "representative") match {
          case WireValue.WNull => None
          case other           => Some(long(other).toInt)
        }
      )
    }

  def expectedCount(name: String): Long = long(field(expected, name))

  def expectedIds(name: String): Vector[String] =
    items(field(expected, name)).map(str)

  final case class ExpectedCut(
      name: String,
      count: Int,
      ids: Vector[String],
      ordinals: Vector[Int],
      membershipSha: String,
      xmlSha: String,
      xmlBytes: Int
  )

  def cut(name: String): ExpectedCut = {
    val c = field(field(expected, "cuts"), name)
    ExpectedCut(
      name,
      long(field(c, "count")).toInt,
      items(field(c, "ids")).map(str),
      items(field(c, "source_ordinals_in_projection_order")).map(long(_).toInt),
      str(field(c, "membership_sha256")),
      str(field(c, "xml_sha256")),
      long(field(c, "xml_bytes")).toInt
    )
  }

  /** The decompressed byte offset of the logical split boundary, before ordinal 7. */
  lazy val splitBoundary: Long =
    long(field(field(expected, "split_control"), "decompressed_byte_offset"))

  lazy val source: Array[Byte] = resource("source.synthetic.xml")
  lazy val incomplete: Array[Byte] = resource("incomplete.synthetic.xml")

  // The same IDs, written out here by hand from the pack README, so that a change to
  // expected.json alone cannot move both sides.
  val SmallIds: Vector[String] = Vector("dblp:p3-synth/w1", "dblp:p3-synth/w10")
  val LargeIds: Vector[String] = SmallIds ++ Vector("dblp:p3-synth/w2", "dblp:p3-synth/w3")

  // ---- requests -------------------------------------------------------------------------------

  val DefaultCutoffs: Vector[PrepCutoff] = Vector(PrepCutoff("small", 2), PrepCutoff("large", 4))

  def request(
      bytes: Array[Byte] = source,
      cutoffs: Vector[PrepCutoff] = DefaultCutoffs,
      splitBytes: Long = splitBoundary,
      evidence: EvidenceClass = EvidenceClass.Synthetic,
      name: String = "input.xml"
  ): PrepRequest =
    PrepRequest(
      bytes,
      name,
      DblpTestSupport.snapshot,
      DblpTestSupport.runId,
      evidence,
      cutoffs,
      splitBytes
    )

  def completed(outcome: PrepOutcome): PrepCompleted =
    outcome match {
      case done: PrepCompleted => done
      case other               => failure("expected completion, got " + other)
    }

  def withheld(outcome: PrepOutcome): PrepWithheld =
    outcome match {
      case held: PrepWithheld => held
      case _: PrepCompleted   => failure("expected a withheld completion, got a receipt")
    }

  // ---- the comparator -------------------------------------------------------------------------

  /** What a cutoff looks like to the comparator, in plain values. */
  final case class ObservedCut(
      count: Int,
      ids: Vector[String],
      ordinals: Vector[Int],
      sourceOffsets: Vector[Long],
      membership: Vector[Byte],
      xml: Vector[Byte]
  )

  def observe(projection: CutoffProjection): ObservedCut =
    ObservedCut(
      projection.ids.size,
      projection.ids,
      projection.frames.map(_.sourceOrdinal),
      projection.frames.map(_.sourceOffset),
      projection.membership.toVector,
      projection.xml.toVector
    )

  /** The aspects in which `observed` differs from the fixture's literal cutoff, empty if none. */
  def mismatches(name: String, observed: ObservedCut): Vector[String] = {
    val want = cut(name)
    Vector(
      "count" -> (observed.count == want.count && observed.ids.size == want.count),
      "ids" -> (observed.ids == want.ids),
      "ordinals" -> (observed.ordinals == want.ordinals),
      "source-offsets" -> (observed.sourceOffsets == want.ordinals.map(o => frame(o).offset)),
      "membership-bytes" ->
        (observed.membership == resource("expected/" + name + ".membership.txt").toVector),
      "xml-bytes" -> (observed.xml == resource("expected/" + name + ".xml").toVector)
    ).collect { case (aspect, false) => aspect }
  }
}
