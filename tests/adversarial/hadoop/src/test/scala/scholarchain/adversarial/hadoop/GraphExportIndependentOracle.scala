package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

// The test-engineer's own masked-digest path (P2 of work order 4J-E-TE-1, F5 of phase-4j 23).
//
// Written from phase-4j 12 section 4.2 and 14 B-4 only. It calls no core code: no WireJson, no
// codec, no GraphExportCanonical, no UnsignedUtf8. It parses a row with its own strict JSON reader,
// which keeps the exact source text of every scalar and key, walks the mask set M as a tree, puts the
// JSON string "MASKED-RUN-ID" at each terminal, and renders the tree by concatenating the kept text.
// So it never re-escapes a string: for a canonical row its output differs from the input only at the
// masked terminals. That makes it a check of the core renderer on non-ASCII rows (NFD, CJK, Greek,
// supplementary characters), not a copy of it.
//
// Canonical content is the masked lines sorted by unsigned UTF-8 bytes (a hand-written comparison),
// each followed by LF, duplicates kept; the digest is plain SHA-256, written sha256: + 64 hex.
object GraphExportIndependentOracle {

  /** The closed mask set M, per table, written out here and not read from core (12 section 4.2). */
  val MaskSet: Map[String, Vector[String]] = Map(
    "authorships" -> Vector("provenance.runId"),
    "pairs" -> Vector("provenance.runId"),
    "teams" -> Vector("provenance.runId"),
    "works" -> Vector("provenance.runId", "authors[*].provenance.runId")
  )

  /** The five mask sites, written `<table>:<path>`. */
  val Sites: Vector[String] =
    Vector("authorships", "pairs", "teams", "works").flatMap(t => MaskSet(t).map(t + ":" + _))

  val Token = "MASKED-RUN-ID"

  private val RunIdShape = "run-[0-9a-f]{32}".r

  def isRunId(s: String): Boolean = RunIdShape.matches(s)

  // ---- a strict JSON reader that keeps source text ---------------------------------------------

  sealed trait J
  final case class JObj(fields: Vector[(String, String, J)]) extends J // (key, raw key, value)
  final case class JArr(items: Vector[J]) extends J
  final case class JStr(value: String, raw: String) extends J
  final case class JLit(raw: String) extends J // a number, true, false or null, as written

  final class OracleFailure(message: String) extends RuntimeException(message)

  private def failAt(i: Int, what: String): Nothing =
    throw new OracleFailure("at char " + i + ": " + what)

  /** Parses compact JSON. Whitespace between tokens is refused, because canonical rows have none,
    * and a duplicate key is refused. Throws OracleFailure on anything else.
    */
  def parse(text: String): J = {
    val (value, end) = value0(text, 0)
    if (end != text.length) failAt(end, "trailing text")
    value
  }

  private def value0(s: String, i: Int): (J, Int) = {
    if (i >= s.length) failAt(i, "end of text")
    s.charAt(i) match {
      case '{' => obj(s, i)
      case '[' => arr(s, i)
      case '"' =>
        val (v, end) = str(s, i)
        (JStr(v, s.substring(i, end)), end)
      case 't'                                     => lit(s, i, "true")
      case 'f'                                     => lit(s, i, "false")
      case 'n'                                     => lit(s, i, "null")
      case c if c == '-' || (c >= '0' && c <= '9') => num(s, i)
      case c                                       => failAt(i, "unexpected '" + c + "'")
    }
  }

  private def lit(s: String, i: Int, word: String): (J, Int) =
    if (s.startsWith(word, i)) (JLit(word), i + word.length) else failAt(i, "bad literal")

  private def num(s: String, i: Int): (J, Int) = {
    var j = i
    if (s.charAt(j) == '-') j += 1
    def digits(): Unit = {
      val start = j
      while (j < s.length && s.charAt(j) >= '0' && s.charAt(j) <= '9') j += 1
      if (j == start) failAt(j, "a digit is required")
    }
    if (j < s.length && s.charAt(j) == '0') j += 1 else digits()
    if (j < s.length && s.charAt(j) == '.') { j += 1; digits() }
    if (j < s.length && (s.charAt(j) == 'e' || s.charAt(j) == 'E')) {
      j += 1
      if (j < s.length && (s.charAt(j) == '+' || s.charAt(j) == '-')) j += 1
      digits()
    }
    (JLit(s.substring(i, j)), j)
  }

  // A string starting at the quote at i: its decoded value and the index after its closing quote.
  private def str(s: String, i: Int): (String, Int) = {
    val sb = new java.lang.StringBuilder
    var j = i + 1
    var done = false
    while (!done) {
      if (j >= s.length) failAt(j, "unterminated string")
      val c = s.charAt(j)
      if (c == '"') { done = true; j += 1 }
      else if (c < 0x20) failAt(j, "a raw control character in a string")
      else if (c == '\\') {
        if (j + 1 >= s.length) failAt(j, "a dangling escape")
        s.charAt(j + 1) match {
          case '"'  => sb.append('"'); j += 2
          case '\\' => sb.append('\\'); j += 2
          case '/'  => sb.append('/'); j += 2
          case 'b'  => sb.append('\b'); j += 2
          case 'f'  => sb.append('\f'); j += 2
          case 'n'  => sb.append('\n'); j += 2
          case 'r'  => sb.append('\r'); j += 2
          case 't'  => sb.append('\t'); j += 2
          case 'u'  =>
            if (j + 6 > s.length) failAt(j, "a short \\u escape")
            val hex = s.substring(j + 2, j + 6)
            if (!hex.forall(h => Character.digit(h, 16) >= 0)) failAt(j, "a bad \\u escape")
            sb.append(Integer.parseInt(hex, 16).toChar); j += 6
          case other => failAt(j, "a bad escape \\" + other)
        }
      } else { sb.append(c); j += 1 }
    }
    (sb.toString, j)
  }

  private def obj(s: String, i: Int): (J, Int) = {
    var j = i + 1
    val fields = Vector.newBuilder[(String, String, J)]
    val seen = scala.collection.mutable.Set.empty[String]
    if (j < s.length && s.charAt(j) == '}') return (JObj(Vector.empty), j + 1)
    var more = true
    while (more) {
      if (j >= s.length || s.charAt(j) != '"') failAt(j, "a key is required")
      val (key, afterKey) = str(s, j)
      val rawKey = s.substring(j, afterKey)
      if (!seen.add(key)) failAt(j, "duplicate key " + key)
      if (afterKey >= s.length || s.charAt(afterKey) != ':') failAt(afterKey, "':' is required")
      val (v, afterValue) = value0(s, afterKey + 1)
      fields += ((key, rawKey, v))
      if (afterValue >= s.length) failAt(afterValue, "unterminated object")
      s.charAt(afterValue) match {
        case ',' => j = afterValue + 1
        case '}' => j = afterValue + 1; more = false
        case _   => failAt(afterValue, "',' or '}' is required")
      }
    }
    (JObj(fields.result()), j)
  }

  private def arr(s: String, i: Int): (J, Int) = {
    var j = i + 1
    val items = Vector.newBuilder[J]
    if (j < s.length && s.charAt(j) == ']') return (JArr(Vector.empty), j + 1)
    var more = true
    while (more) {
      val (v, after) = value0(s, j)
      items += v
      if (after >= s.length) failAt(after, "unterminated array")
      s.charAt(after) match {
        case ',' => j = after + 1
        case ']' => j = after + 1; more = false
        case _   => failAt(after, "',' or ']' is required")
      }
    }
    (JArr(items.result()), j)
  }

  /** Renders by concatenating the kept source text: the identity on any parsed text. */
  def render(j: J): String = {
    val sb = new java.lang.StringBuilder
    def go(x: J): Unit = x match {
      case JLit(raw)    => sb.append(raw)
      case JStr(_, raw) => sb.append(raw)
      case JArr(items)  =>
        sb.append('[')
        items.zipWithIndex.foreach { case (v, k) => if (k > 0) sb.append(','); go(v) }
        sb.append(']')
      case JObj(fields) =>
        sb.append('{')
        fields.zipWithIndex.foreach { case ((_, rawKey, v), k) =>
          if (k > 0) sb.append(',')
          sb.append(rawKey).append(':')
          go(v)
        }
        sb.append('}')
    }
    go(j)
    sb.toString
  }

  /** The kept source text of the member `key` of a top-level object, byte for byte. */
  def memberText(text: String, key: String): String = parse(text) match {
    case JObj(fields) =>
      fields
        .collectFirst { case (`key`, _, v) => render(v) }
        .getOrElse(
          throw new OracleFailure("no member " + key)
        )
    case _ => throw new OracleFailure("not an object")
  }

  // ---- the mask ----------------------------------------------------------------------------------

  private val Masked = JStr(Token, "\"" + Token + "\"")

  /** Walks one M path. Every step must resolve; a `[*]` step needs an array and applies to each
    * element (an empty array matches vacuously, 14 B-4); the terminal must be a RunId string.
    */
  private def walk(node: J, steps: List[String], at: String): J = steps match {
    case Nil =>
      node match {
        case JStr(v, _) if isRunId(v) => Masked
        case other => throw new OracleFailure(at + ": the terminal is not a RunId string: " + other)
      }
    case step :: rest =>
      val each = step.endsWith("[*]")
      val key = if (each) step.dropRight(3) else step
      node match {
        case JObj(fields) =>
          val k = fields.indexWhere(_._1 == key)
          if (k < 0) throw new OracleFailure(at + "." + key + " does not resolve")
          val (name, raw, value) = fields(k)
          val replaced =
            if (!each) walk(value, rest, at + "." + key)
            else
              value match {
                case JArr(items) =>
                  JArr(items.zipWithIndex.map { case (v, n) =>
                    walk(v, rest, at + "." + key + "[" + n + "]")
                  })
                case other => throw new OracleFailure(at + "." + key + " is not an array: " + other)
              }
          JObj(fields.updated(k, (name, raw, replaced)))
        case other => throw new OracleFailure(at + " is not an object: " + other)
      }
  }

  /** The masked line of one row of `table`. Throws OracleFailure when M does not resolve. */
  def maskLine(table: String, line: String): String = {
    val tree = parse(line)
    if (render(tree) != line) throw new OracleFailure("the reader does not reproduce the line")
    render(MaskSet(table).foldLeft(tree)((t, path) => walk(t, path.split('.').toList, "$")))
  }

  /** Unsigned lexicographic byte comparison, written here. */
  def compareUnsigned(a: Array[Byte], b: Array[Byte]): Int = {
    var i = 0
    while (i < a.length && i < b.length) {
      val d = (a(i) & 0xff) - (b(i) & 0xff)
      if (d != 0) return d
      i += 1
    }
    a.length - b.length
  }

  /** Signed lexicographic byte comparison: the F1 regression, kept only to measure whether an input
    * discriminates the two orders.
    */
  def compareSigned(a: Array[Byte], b: Array[Byte]): Int = {
    var i = 0
    while (i < a.length && i < b.length) {
      val d = a(i).toInt - b(i).toInt
      if (d != 0) return d
      i += 1
    }
    a.length - b.length
  }

  def utf8(s: String): Array[Byte] = s.getBytes(StandardCharsets.UTF_8)

  /** The canonical masked content: masked lines sorted by unsigned UTF-8 bytes, each with LF. */
  def canonicalContent(
      table: String,
      lines: Iterable[String],
      order: (Array[Byte], Array[Byte]) => Int = compareUnsigned
  ): Array[Byte] = {
    val sorted =
      lines.toVector.map(l => utf8(maskLine(table, l))).sortWith((a, b) => order(a, b) < 0)
    val out = new java.io.ByteArrayOutputStream
    sorted.foreach { b => out.write(b); out.write('\n') }
    out.toByteArray
  }

  def sha256(bytes: Array[Byte]): String =
    "sha256:" + MessageDigest
      .getInstance("SHA-256")
      .digest(bytes)
      .map(b => f"${b & 0xff}%02x")
      .mkString

  /** P2: the table's masked digest by this independent path. */
  def digest(table: String, lines: Iterable[String]): String =
    sha256(canonicalContent(table, lines))

  /** The same digest with a signed byte sort (F1 measurement only). */
  def signedDigest(table: String, lines: Iterable[String]): String =
    sha256(canonicalContent(table, lines, compareSigned))

  // ---- differences between two rows --------------------------------------------------------------

  /** The leaf paths where two rows differ, array elements written `[*]`. A difference in shape
    * (keys, key order, array length or kind) is reported at the path where it occurs, with a
    * `!shape` suffix, so it can never be mistaken for a mask site.
    */
  def differences(a: J, b: J, at: String = ""): Vector[(String, String, String)] = (a, b) match {
    case (JObj(fa), JObj(fb)) =>
      if (fa.map(_._1) != fb.map(_._1)) Vector((at + "!shape", "", ""))
      else
        fa.zip(fb).flatMap { case ((k, _, va), (_, _, vb)) =>
          differences(va, vb, if (at.isEmpty) k else at + "." + k)
        }
    case (JArr(ia), JArr(ib)) =>
      if (ia.size != ib.size) Vector((at + "!shape", "", ""))
      else ia.zip(ib).flatMap { case (x, y) => differences(x, y, at + "[*]") }
    case (JStr(va, _), JStr(vb, _)) => if (va == vb) Vector.empty else Vector((at, va, vb))
    case (JLit(ra), JLit(rb))       => if (ra == rb) Vector.empty else Vector((at, ra, rb))
    case _                          => Vector((at + "!shape", "", ""))
  }
}
