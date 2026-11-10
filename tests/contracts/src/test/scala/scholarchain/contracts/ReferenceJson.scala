package scholarchain.contracts

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

import upickle.core.{ArrVisitor, ObjVisitor, SimpleVisitor, StringVisitor, Visitor}

// Work order 5A-TE-18 (docs/agent-runs/phase-05/phase-5a/408). A JSON tree for reading the
// independent reference vectors, written here with ujson's visitor interface only. It keeps the
// exact text of every number (ujson.Value turns 1 and 1.0 into one Double, and the reference uses
// that difference: a count written 0.0 is another form than 0) and refuses a repeated member name.
// It shares nothing with core's wire layer, so a fault there cannot hide behind the harness.
object ReferenceJson {

  sealed abstract class J

  final case class JObj(fields: Vector[(String, J)]) extends J {
    def get(key: String): Option[J] = fields.collectFirst { case (k, v) if k == key => v }
    def apply(key: String): J =
      get(key).getOrElse(throw new NoSuchElementException("member " + key))
    def has(key: String): Boolean = fields.exists(_._1 == key)
    def keys: Vector[String] = fields.map(_._1)
  }
  final case class JArr(items: Vector[J]) extends J
  final case class JStr(value: String) extends J
  final case class JNum(text: String) extends J
  final case class JBool(value: Boolean) extends J
  case object JNull extends J

  private object Tree extends SimpleVisitor[J, J] {
    def expectedMsg: String = "a JSON value"
    override def visitNull(index: Int): J = JNull
    override def visitTrue(index: Int): J = JBool(true)
    override def visitFalse(index: Int): J = JBool(false)
    override def visitString(s: CharSequence, index: Int): J = JStr(s.toString)
    override def visitFloat64StringParts(
        s: CharSequence,
        decIndex: Int,
        expIndex: Int,
        index: Int
    ): J = JNum(s.toString)
    override def visitFloat64(d: Double, index: Int): J = JNum(ujson.write(ujson.Num(d)))
    override def visitInt64(i: Long, index: Int): J = JNum(i.toString)
    override def visitUInt64(i: Long, index: Int): J = JNum(java.lang.Long.toUnsignedString(i))
    override def visitArray(length: Int, index: Int): ArrVisitor[J, J] =
      new ArrVisitor[J, J] {
        private val items = Vector.newBuilder[J]
        def subVisitor: Visitor[_, _] = Tree
        def visitValue(v: J, index: Int): Unit = items += v
        def visitEnd(index: Int): J = JArr(items.result())
      }
    override def visitObject(length: Int, jsonableKeys: Boolean, index: Int): ObjVisitor[J, J] =
      new ObjVisitor[J, J] {
        private val items = Vector.newBuilder[(String, J)]
        private val seen = scala.collection.mutable.Set.empty[String]
        private var key: String = null
        def visitKey(index: Int): Visitor[_, _] = StringVisitor
        def visitKeyValue(v: Any): Unit = {
          key = v.asInstanceOf[String]
          if (!seen.add(key)) throw upickle.core.Abort("repeated member " + key)
        }
        def subVisitor: Visitor[_, _] = Tree
        def visitValue(v: J, index: Int): Unit = items += ((key, v))
        def visitEnd(index: Int): J = JObj(items.result())
      }
  }

  def parse(text: String): J = ujson.transform(text, Tree)

  /** A string as Python's json.dumps writes it: `ascii` escapes every non-ASCII UTF-16 unit as a
    * lowercase \\uXXXX (ensure_ascii=True), otherwise non-ASCII text is kept (ensure_ascii=False).
    */
  def quote(s: String, ascii: Boolean): String = {
    val sb = new java.lang.StringBuilder("\"")
    s.foreach { c =>
      c match {
        case '"'                    => sb.append("\\\"")
        case '\\'                   => sb.append("\\\\")
        case '\n'                   => sb.append("\\n")
        case '\r'                   => sb.append("\\r")
        case '\t'                   => sb.append("\\t")
        case '\b'                   => sb.append("\\b")
        case '\f'                   => sb.append("\\f")
        case x if x < 0x20          => sb.append("\\u%04x".format(x.toInt))
        case x if ascii && x > 0x7f =>
          sb.append("\\u%04x".format(x.toInt))
        case x => sb.append(x)
      }
    }
    sb.append('"').toString
  }

  /** Compact JSON (separators `,` and `:`); `sorted` sorts member names as Python's sort_keys. */
  def write(j: J, sorted: Boolean, ascii: Boolean): String = {
    val sb = new java.lang.StringBuilder
    def go(v: J): Unit =
      v match {
        case JNull    => sb.append("null")
        case JBool(b) => sb.append(if (b) "true" else "false")
        case JNum(t)  => sb.append(t)
        case JStr(s)  => sb.append(quote(s, ascii))
        case JArr(xs) =>
          sb.append('[')
          xs.zipWithIndex.foreach { case (x, i) => if (i > 0) sb.append(','); go(x) }
          sb.append(']')
        case JObj(fs) =>
          sb.append('{')
          val ordered = if (sorted) fs.sortBy(_._1) else fs
          ordered.zipWithIndex.foreach { case ((k, x), i) =>
            if (i > 0) sb.append(',')
            sb.append(quote(k, ascii)).append(':')
            go(x)
          }
          sb.append('}')
      }
    go(j)
    sb.toString
  }

  /** The reference's canon(): sorted-key compact JSON, non-ASCII kept, as UTF-8. */
  def canonBytes(j: J): Array[Byte] = write(j, sorted = true, ascii = false)
    .getBytes(StandardCharsets.UTF_8)

  def sha256Hex(bytes: Array[Byte]): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).map(b => f"${b & 0xff}%02x").mkString

  /** Structural equality with numbers compared by value and member order ignored. */
  def same(a: J, b: J): Boolean =
    (a, b) match {
      case (JNum(x), JNum(y)) => BigDecimal(x) == BigDecimal(y)
      case (JObj(x), JObj(y)) =>
        x.size == y.size && x.map(_._1).toSet == y.map(_._1).toSet &&
        x.forall { case (k, v) => same(v, y.collectFirst { case (`k`, w) => w }.get) }
      case (JArr(x), JArr(y)) => x.size == y.size && x.zip(y).forall { case (p, q) => same(p, q) }
      case _                  => a == b
    }

  /** A text key of `j` under `same` (numbers by value), for multiset comparison. */
  def key(j: J): String =
    j match {
      case JNum(t)  => "n:" + BigDecimal(t).bigDecimal.stripTrailingZeros.toPlainString
      case JStr(s)  => "s:" + quote(s, ascii = true)
      case JArr(xs) => xs.map(key).mkString("[", ",", "]")
      case JObj(fs) =>
        fs.sortBy(_._1)
          .map { case (k, v) => quote(k, true) + ":" + key(v) }
          .mkString("{", ",", "}")
      case other => other.toString
    }

  def str(j: J): String =
    j match {
      case JStr(s) => s
      case other   => throw new IllegalArgumentException("not a string: " + other)
    }
  def strOpt(j: Option[J]): Option[String] =
    j match {
      case Some(JStr(s)) => Some(s)
      case _             => None
    }
  def arr(j: J): Vector[J] =
    j match {
      case JArr(xs) => xs
      case other    => throw new IllegalArgumentException("not an array: " + other)
    }
  def obj(j: J): JObj =
    j match {
      case o: JObj => o
      case other   => throw new IllegalArgumentException("not an object: " + other)
    }
}
