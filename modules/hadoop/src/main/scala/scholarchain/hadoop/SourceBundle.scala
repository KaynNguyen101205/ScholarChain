package scholarchain.hadoop

import scholarchain.domain.{
  SourceAssociation,
  SourceIdentifierAssertion,
  WireJson,
  WireValue,
  WorkRecord
}

/** Text that is appended piece by piece, with its UTF-8 length tracked while appending. It refuses
  * a piece that would take it past `maxBytes`, so a value is never rendered in full before its size
  * is known (frozen design 08 §2, addendum 11 H1 a).
  */
final class BoundedUtf8Text(maxBytes: Long) {
  private val text = new java.lang.StringBuilder
  private var bytes = 0L
  private var over = false

  /** False when the piece would pass the bound. Nothing more is then appended. */
  def append(piece: String): Boolean =
    if (over) false
    else {
      val length = BoundedUtf8Text.utf8Length(piece)
      if (bytes + length > maxBytes) {
        over = true
        false
      } else {
        text.append(piece)
        bytes += length
        true
      }
    }

  def exceeded: Boolean = over
  def byteLength: Long = bytes
  override def toString: String = text.toString
}

object BoundedUtf8Text {

  /** The UTF-8 length of well-formed text. An unpaired surrogate counts as its replacement, 3. */
  def utf8Length(s: String): Long = {
    var total = 0L
    var i = 0
    while (i < s.length) {
      val c = s.charAt(i)
      if (c < 0x80) total += 1L
      else if (c < 0x800) total += 2L
      else if (
        Character.isHighSurrogate(c) && i + 1 < s.length &&
        Character.isLowSurrogate(s.charAt(i + 1))
      ) {
        total += 4L
        i += 1
      } else total += 3L
      i += 1
    }
    total
  }
}

/** `source-bundle-v1`: one accepted line's work, with its mentions inside, plus the line's
  * assertions and associations, as one canonical value. Local to `modules/hadoop`. It is J02's `W|`
  * shuffle value and the line format of `conflicts`.
  *
  * The form is exactly `{"schemaVersion":"source-bundle-v1","work":<work-v1>,"assertions":[...],
  * "associations":[...]}`, each member rendered by its core codec, with arrays in the line's field
  * visit order. Equal content gives equal bytes.
  */
object SourceBundle {
  val SchemaVersion = "source-bundle-v1"

  final case class Parsed(
      work: WorkRecord,
      assertions: Vector[SourceIdentifierAssertion],
      associations: Vector[SourceAssociation]
  )

  /** The bundle text, or None when it would pass `maxBytes` UTF-8 bytes. Rendering stops at the
    * first piece that would pass the bound.
    */
  def render(
      work: WorkRecord,
      assertions: Vector[SourceIdentifierAssertion],
      associations: Vector[SourceAssociation],
      maxBytes: Long
  ): Option[String] = {
    val out = new BoundedUtf8Text(maxBytes)
    def all(pieces: Iterator[String]): Boolean = {
      var ok = true
      var first = true
      while (ok && pieces.hasNext) {
        val piece = pieces.next()
        ok = (first || out.append(",")) && out.append(piece)
        first = false
      }
      ok
    }
    val ok =
      out.append("{\"schemaVersion\":\"" + SchemaVersion + "\",\"work\":") &&
        out.append(WorkRecord.write(work)) &&
        out.append(",\"assertions\":[") &&
        all(assertions.iterator.map(SourceIdentifierAssertion.write)) &&
        out.append("],\"associations\":[") &&
        all(associations.iterator.map(SourceAssociation.write)) &&
        out.append("]}")
    if (ok) Some(out.toString) else None
  }

  private def members[A](
      value: WireValue,
      decode: WireValue => Either[Vector[scholarchain.domain.ValidationError], A]
  ): Either[String, Vector[A]] =
    value match {
      case WireValue.WArray(items) =>
        items.foldLeft[Either[String, Vector[A]]](Right(Vector.empty)) { (done, item) =>
          done.flatMap(acc => decode(item).left.map(_.mkString("; ")).map(acc :+ _))
        }
      case _ => Left("a bundle member list is not an array")
    }

  /** The strict reading: exactly the four fields in their order, the schema version, each member
    * through its core codec, and a re-render that gives back the same bytes. Anything else is a
    * Left.
    */
  def read(line: String): Either[String, Parsed] =
    for {
      tree <- WireJson.parse(line).left.map(_.mkString("; "))
      fields <- tree match {
        case WireValue.WObject(fs)
            if fs.map(_._1) == Vector("schemaVersion", "work", "assertions", "associations") =>
          Right(fs.toMap)
        case _ => Left("a bundle must be an object with exactly its four fields, in order")
      }
      _ <- fields("schemaVersion") match {
        case WireValue.WString(SchemaVersion) => Right(())
        case _                                => Left("unsupported bundle schema version")
      }
      work <- WorkRecord.decode(fields("work")).left.map(_.mkString("; "))
      assertions <- members(fields("assertions"), SourceIdentifierAssertion.decode)
      associations <- members(fields("associations"), SourceAssociation.decode)
      _ <- render(work, assertions, associations, Long.MaxValue) match {
        case Some(again) if again == line => Right(())
        case _                            => Left("a bundle that is not in canonical form")
      }
    } yield Parsed(work, assertions, associations)
}
