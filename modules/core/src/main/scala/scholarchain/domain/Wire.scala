package scholarchain.domain

import scala.util.control.NoStackTrace
import scala.util.control.NonFatal

import upickle.core.{ArrVisitor, ObjVisitor, SimpleVisitor, StringVisitor, Visitor}

// The wire layer: a strict JSON tree, a strict parser built on ujson's visitor interface, a renderer
// that uses ujson only for string escaping and double formatting, and the codec base class.
//
// Why a tree of our own rather than `ujson.Value`: ujson.Value turns every number into a Double, so
// a count such as 9007199254740993 silently becomes 9007199254740992 and passes a bound check. It
// also keeps only the last of two equal keys. This tree keeps the exact number text and every key,
// so the decoders can reject both. The same code runs in both build variants.

sealed abstract class WireValue

object WireValue {
  final case class WObject(fields: Vector[(String, WireValue)]) extends WireValue
  final case class WArray(items: Vector[WireValue]) extends WireValue
  final case class WString(value: String) extends WireValue

  /** A JSON number kept as the exact text that was read or will be written. */
  final case class WNumber(text: String) extends WireValue
  final case class WBool(value: Boolean) extends WireValue
  case object WNull extends WireValue
}

/** Raised inside the decoders and always caught at the public boundary. It is never part of a
  * public signature: every public decode returns an Either.
  */
final class DecodeFailure(val errors: Vector[ValidationError])
    extends RuntimeException(errors.mkString("; "))
    with NoStackTrace

object WireJson {
  import WireValue._

  // Builds the tree, rejecting a repeated key at the object where it occurs.
  private object TreeVisitor extends SimpleVisitor[WireValue, WireValue] {
    def expectedMsg: String = "a JSON value"

    override def visitNull(index: Int): WireValue = WNull
    override def visitTrue(index: Int): WireValue = WBool(true)
    override def visitFalse(index: Int): WireValue = WBool(false)
    override def visitString(s: CharSequence, index: Int): WireValue = WString(s.toString)
    override def visitFloat64StringParts(
        s: CharSequence,
        decIndex: Int,
        expIndex: Int,
        index: Int
    ): WireValue =
      WNumber(s.toString)
    override def visitFloat64(d: Double, index: Int): WireValue = WNumber(ujson.write(ujson.Num(d)))
    override def visitInt64(i: Long, index: Int): WireValue = WNumber(i.toString)
    override def visitUInt64(i: Long, index: Int): WireValue = WNumber(
      java.lang.Long.toUnsignedString(i)
    )

    override def visitArray(length: Int, index: Int): ArrVisitor[WireValue, WireValue] =
      new ArrVisitor[WireValue, WireValue] {
        private val items = Vector.newBuilder[WireValue]
        def subVisitor: Visitor[_, _] = TreeVisitor
        def visitValue(v: WireValue, index: Int): Unit = items += v
        def visitEnd(index: Int): WireValue = WArray(items.result())
      }

    override def visitObject(
        length: Int,
        jsonableKeys: Boolean,
        index: Int
    ): ObjVisitor[WireValue, WireValue] =
      new ObjVisitor[WireValue, WireValue] {
        private val items = Vector.newBuilder[(String, WireValue)]
        private val seen = scala.collection.mutable.Set.empty[String]
        private var key: String = null
        def visitKey(index: Int): Visitor[_, _] = StringVisitor
        def visitKeyValue(v: Any): Unit = {
          key = v.asInstanceOf[String]
          if (!seen.add(key)) throw upickle.core.Abort("duplicate key \"" + key + "\"")
        }
        def subVisitor: Visitor[_, _] = TreeVisitor
        def visitValue(v: WireValue, index: Int): Unit = items += ((key, v))
        def visitEnd(index: Int): WireValue = WObject(items.result())
      }
  }

  /** Parses JSON text into a tree. Rejects malformed text, trailing content, and duplicate keys. */
  def parse(text: String): Either[Vector[ValidationError], WireValue] =
    try Right(ujson.transform(text, TreeVisitor))
    catch {
      case e: DecodeFailure      => Left(e.errors)
      case e: upickle.core.Abort => Left(Vector(ValidationError("$", "invalid JSON: " + e.msg)))
      case _: StackOverflowError =>
        Left(Vector(ValidationError("$", "invalid JSON: nesting is too deep")))
      // ujson raises several parse exception classes (ParseException, IncompleteParseException,
      // AbortException) that do not share a documented supertype, so every ordinary exception from
      // the parser is a parse failure.
      case NonFatal(e) => Left(Vector(ValidationError("$", "invalid JSON: " + e.getMessage)))
    }

  private def escaped(s: String): String = ujson.write(ujson.Str(s))

  /** Compact JSON text. Object fields keep the order of the tree. */
  def render(value: WireValue): String = {
    val sb = new java.lang.StringBuilder
    renderInto(value, sb)
    sb.toString
  }

  private def renderInto(value: WireValue, sb: java.lang.StringBuilder): Unit =
    value match {
      case WNull         => sb.append("null")
      case WBool(b)      => sb.append(if (b) "true" else "false")
      case WNumber(text) => sb.append(text)
      case WString(s)    => sb.append(escaped(s))
      case WArray(items) =>
        sb.append('[')
        items.zipWithIndex.foreach { case (item, i) =>
          if (i > 0) sb.append(',')
          renderInto(item, sb)
        }
        sb.append(']')
      case WObject(fields) =>
        sb.append('{')
        fields.zipWithIndex.foreach { case (kv, i) =>
          if (i > 0) sb.append(',')
          sb.append(escaped(kv._1)).append(':')
          renderInto(kv._2, sb)
        }
        sb.append('}')
    }

  def describe(value: WireValue): String =
    value match {
      case WNull      => "null"
      case WBool(_)   => "a boolean"
      case WNumber(_) => "a number"
      case WString(_) => "a string"
      case WArray(_)  => "an array"
      case WObject(_) => "an object"
    }
}

/** Builders for the encode side. All of them produce exact text, and none can fail. */
object Enc {
  import WireValue._

  def str(s: String): WireValue = WString(s)
  def bool(b: Boolean): WireValue = WBool(b)
  def int(i: Int): WireValue = WNumber(i.toString)
  def long(l: Long): WireValue = WNumber(l.toString)

  /** A double as ujson writes it. Callers pass only validated finite values. */
  def dbl(d: Double): WireValue = WNumber(ujson.write(ujson.Num(d)))

  def optional[A](value: Option[A])(f: A => WireValue): WireValue =
    value match {
      case Some(a) => f(a)
      case None    => WNull
    }

  def strings(values: Vector[String]): WireValue = WArray(values.map(str))
  def ids(values: Vector[StableIdValue]): WireValue = WArray(values.map(v => str(v.value)))
  def array[A](values: Vector[A])(f: A => WireValue): WireValue = WArray(values.map(f))

  /** A map written with keys in unsigned UTF-8 byte order, so output never depends on the iteration
    * order of the Scala Map in either build variant.
    */
  def sortedMap[V](values: Map[String, V])(f: V => WireValue): WireValue =
    WObject(UnsignedUtf8.sorted(values.keys.toVector).map(k => (k, f(values(k)))))

  def obj(fields: (String, WireValue)*): WireValue = WObject(fields.toVector)
}

/** Reads one JSON object, field by field, with precise paths. Every method throws DecodeFailure on
  * a structural problem. The public codec entry points catch it and return Left.
  */
final class ObjReader private[domain] (val path: String, fields: Vector[(String, WireValue)]) {
  import WireValue._

  private val byName: Map[String, WireValue] = fields.toMap
  private val used = scala.collection.mutable.Set.empty[String]

  def at(key: String): String = if (path.isEmpty) key else path + "." + key

  /** Re-roots a validator path under this object's path. */
  def qualify(p: String): String =
    if (path.isEmpty) p else if (p == "$") path else path + "." + p

  private def fail(key: String, message: String): Nothing =
    throw new DecodeFailure(Vector(ValidationError(at(key), message)))

  def value(key: String): WireValue =
    byName.get(key) match {
      case Some(v) =>
        used += key
        v
      case None => fail(key, "required key is missing")
    }

  private def expected(key: String, what: String, got: WireValue): Nothing =
    fail(key, "expected " + what + ", got " + WireJson.describe(got))

  def string(key: String): String =
    value(key) match {
      case WString(s) => s
      case other      => expected(key, "a string", other)
    }

  def optString(key: String): Option[String] =
    value(key) match {
      case WNull      => None
      case WString(s) => Some(s)
      case other      => expected(key, "a string or null", other)
    }

  def boolean(key: String): Boolean =
    value(key) match {
      case WBool(b) => b
      case other    => expected(key, "a boolean", other)
    }

  /** The integer a number text denotes. The rule is VALUE-based: an optional `-` and then digits
    * only, so a fraction, an exponent and `+` are rejected, and the text `-0` is the number 0 (an
    * integer has no negative zero). The decoded value is what is validated and re-encoded, so `-0`
    * read in a count field is written back canonically as `0`. This is lexical normalization of one
    * spelling of the same number, not a loss of information. A DOUBLE is different: `-0.0` has a
    * distinct sign and the confidence rule rejects it. Text parsed from JSON never reaches here
    * with leading zeros, because the JSON parser rejects them; a hand-built tree could carry them,
    * and they read as the same value.
    */
  private def integral(key: String, v: WireValue): BigInt =
    v match {
      case WNumber(text) =>
        val body = if (text.startsWith("-")) text.substring(1) else text
        if (body.nonEmpty && body.forall(c => c >= '0' && c <= '9')) BigInt(text)
        else fail(key, "expected an integer written without a fraction or exponent, got " + text)
      case other => expected(key, "an integer", other)
    }

  def long(key: String): Long = {
    val n = integral(key, value(key))
    if (n.isValidLong) n.toLong else fail(key, "integer is outside the 64-bit range")
  }

  def int(key: String): Int = {
    val n = integral(key, value(key))
    if (n.isValidInt) n.toInt else fail(key, "integer is outside the 32-bit range")
  }

  private def number(key: String, v: WireValue): Double =
    v match {
      case WNumber(text) => text.toDouble
      case other         => expected(key, "a number", other)
    }

  /** A double. A literal too large for a double reads as infinity, and validation rejects it. */
  def double(key: String): Double = number(key, value(key))

  def optInt(key: String): Option[Int] =
    value(key) match {
      case WNull => None
      case v     =>
        val n = integral(key, v)
        if (n.isValidInt) Some(n.toInt) else fail(key, "integer is outside the 32-bit range")
    }

  def optDouble(key: String): Option[Double] =
    value(key) match {
      case WNull => None
      case v     => Some(number(key, v))
    }

  def array(key: String): Vector[WireValue] =
    value(key) match {
      case WArray(items) => items
      case other         => expected(key, "an array", other)
    }

  def stringVector(key: String): Vector[String] =
    array(key).zipWithIndex.map {
      case (WString(s), _) => s
      case (other, i)      => expected(key + "[" + i + "]", "a string", other)
    }

  def optStringVector(key: String): Option[Vector[String]] =
    value(key) match {
      case WNull         => None
      case WArray(items) =>
        Some(items.zipWithIndex.map {
          case (WString(s), _) => s
          case (other, i)      => expected(key + "[" + i + "]", "a string", other)
        })
      case other => expected(key, "an array or null", other)
    }

  private def objectOf(key: String, v: WireValue): Vector[(String, WireValue)] =
    v match {
      case WObject(fs) => fs
      case other       => expected(key, "an object", other)
    }

  def stringMap(key: String): Map[String, String] =
    objectOf(key, value(key)).map {
      case (k, WString(s)) => (k, s)
      case (k, other)      => expected(key + "." + k, "a string", other)
    }.toMap

  def doubleMap(key: String): Map[String, Double] =
    objectOf(key, value(key)).map { case (k, v) => (k, number(key + "." + k, v)) }.toMap

  private def idFrom[A](key: String, c: IdCompanion[A], raw: String): A =
    c.parse(raw) match {
      case Right(a)     => a
      case Left(errors) =>
        throw new DecodeFailure(errors.map(e => ValidationError(at(key), e.message)))
    }

  def id[A](key: String, c: IdCompanion[A]): A = idFrom(key, c, string(key))

  def optId[A](key: String, c: IdCompanion[A]): Option[A] =
    optString(key).map(s => idFrom(key, c, s))

  def idVector[A](key: String, c: IdCompanion[A]): Vector[A] =
    stringVector(key).zipWithIndex.map { case (s, i) => idFrom(key + "[" + i + "]", c, s) }

  def enumValue[T <: WireEnum](key: String, c: WireEnumCompanion[T]): T =
    c.parse(string(key)) match {
      case Right(t)      => t
      case Left(message) => fail(key, message)
    }

  def optEnumValue[T <: WireEnum](key: String, c: WireEnumCompanion[T]): Option[T] =
    optString(key).map(s =>
      c.parse(s) match {
        case Right(t)      => t
        case Left(message) => fail(key, message)
      }
    )

  def enumVector[T <: WireEnum](key: String, c: WireEnumCompanion[T]): Vector[T] =
    stringVector(key).zipWithIndex.map { case (s, i) =>
      c.parse(s) match {
        case Right(t)      => t
        case Left(message) => fail(key + "[" + i + "]", message)
      }
    }

  def record[T](key: String, codec: ValueCodec[T]): T = codec.fromWire(value(key), at(key))

  def optRecord[T](key: String, codec: ValueCodec[T]): Option[T] =
    value(key) match {
      case WNull => None
      case v     => Some(codec.fromWire(v, at(key)))
    }

  def recordVector[T](key: String, codec: ValueCodec[T]): Vector[T] =
    array(key).zipWithIndex.map { case (v, i) => codec.fromWire(v, at(key) + "[" + i + "]") }

  /** Fails on any key that no reader method asked for. Call it after the last field is read. */
  def finish(): Unit = {
    val unknown = fields.map(_._1).filterNot(used.contains)
    if (unknown.nonEmpty)
      throw new DecodeFailure(unknown.map(k => ValidationError(at(k), "unknown key")))
  }
}

/** The codec of one JSON object type. Subclasses write and read fields. A nested value type that
  * has no version of its own extends this class directly. Every record extends WireCodec, which
  * adds the schema version.
  */
abstract class ValueCodec[T] {

  /** The wire name of the type, for messages. */
  def typeName: String

  protected def encodeFields(value: T): Vector[(String, WireValue)]

  /** Reads the fields, then calls `r.finish()`, then builds the value through the validated
    * factory.
    */
  protected def decodeFields(r: ObjReader): T

  /** Fields written before the others. */
  protected def header: Vector[(String, WireValue)] = Vector.empty

  /** Runs before any field is decoded. */
  protected def checkHeader(r: ObjReader): Unit = ()

  /** Unwraps a factory result, raising DecodeFailure with paths qualified under `r`. */
  protected final def built(r: ObjReader)(result: Either[Vector[ValidationError], T]): T =
    result match {
      case Right(value) => value
      case Left(errors) =>
        throw new DecodeFailure(errors.map(e => ValidationError(r.qualify(e.path), e.message)))
    }

  final def toWire(value: T): WireValue = WireValue.WObject(header ++ encodeFields(value))

  /** Throws DecodeFailure. Used by nested decoders. Public entry points are `decode` and `read`. */
  final def fromWire(value: WireValue, path: String): T =
    value match {
      case WireValue.WObject(fields) =>
        val r = new ObjReader(path, fields)
        checkHeader(r)
        decodeFields(r)
      case other =>
        throw new DecodeFailure(
          Vector(
            ValidationError(
              if (path.isEmpty) "$" else path,
              "expected an object for " + typeName + ", got " + WireJson.describe(other)
            )
          )
        )
    }

  final def decode(value: WireValue): Either[Vector[ValidationError], T] =
    try Right(fromWire(value, ""))
    catch { case e: DecodeFailure => Left(e.errors) }

  /** Compact JSON with fields in declaration order and maps in unsigned UTF-8 key order. */
  final def write(value: T): String = WireJson.render(toWire(value))

  /** Parses, decodes, and validates through the same factory that constructs values in code. */
  final def read(text: String): Either[Vector[ValidationError], T] =
    WireJson.parse(text).flatMap(decode)
}

/** The codec of a versioned record. It owns the rule that the schema version is checked first, so
  * an unsupported record fails on its version alone and no other field is decoded.
  */
abstract class WireCodec[T] extends ValueCodec[T] {

  /** The version written by this build. */
  def schemaVersion: String

  /** Every version this build reads. An exact allowlist: nothing else is accepted. */
  def supportedSchemaVersions: Vector[String] = Vector(schemaVersion)

  override protected def header: Vector[(String, WireValue)] =
    Vector(("schemaVersion", WireValue.WString(schemaVersion)))

  override protected def checkHeader(r: ObjReader): Unit =
    r.value("schemaVersion") match {
      case WireValue.WString(version) =>
        if (!supportedSchemaVersions.contains(version))
          throw new DecodeFailure(
            Vector(
              ValidationError(
                r.at("schemaVersion"),
                "unsupported schema version \"" + version + "\" for " + typeName + "; supported: " +
                  supportedSchemaVersions.mkString("[", ", ", "]")
              )
            )
          )
      case other =>
        throw new DecodeFailure(
          Vector(
            ValidationError(
              r.at("schemaVersion"),
              "expected a string, got " + WireJson.describe(other)
            )
          )
        )
    }
}
