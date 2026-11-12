package scholarchain.domain

// ---- Phase 5A additions (additive only) ------------------------------------------------------------
//
// A hand-written strict RFC 8259 parser for policy `llm-adjudication-v1` (DRAFT) section 3 check 3
// (domain note N4). It is not ujson: ujson accepts some inputs this check must refuse, and its
// duplicate test compares names before decoding. Shared source for core (Scala 3) and core212
// (Scala 2.12): plain loops, no recursion (so no nesting depth can overflow the stack), no library
// parser, no clock, locale or default charset.

/** Strict RFC 8259 JSON text to a `WireValue` tree.
  *
  * Exactly the RFC 8259 grammar, and these rules where the RFC leaves a choice:
  *   - Insignificant whitespace is only U+0020, U+0009, U+000A and U+000D, before or after the
  *     value and between tokens. Any other character there (U+00A0, U+FEFF, another Unicode space,
  *     a second value, prose) is an error.
  *   - Literals are exactly `true`, `false` and `null`. Every other bare word is an error,
  *     including `NaN`, `Infinity` and `-Infinity` in any spelling or case.
  *   - Numbers follow the RFC grammar exactly (`-? (0 | [1-9][0-9]*) (.[0-9]+)?
  *     ([eE][+-]?[0-9]+)?`) and are kept as their exact text (`WNumber`).
  *   - Strings: a raw character below U+0020 is an error. The escapes are the RFC's eight and
  *     `\\uXXXX` (hex digits of either case). A high-surrogate escape must be immediately followed
  *     by a low-surrogate escape; a low-surrogate escape not immediately preceded by a
  *     high-surrogate escape is an error (a lone surrogate). The input string itself must be
  *     well-formed UTF-16.
  *   - Duplicate member names are compared AFTER decoding: two names of one object whose decoded
  *     strings are equal are duplicates, so `"a"` and `"\\u0061"` collide. No other normalization.
  *   - Members keep their order. Nesting has no depth limit (the parser keeps an explicit stack).
  */
object StrictJson {
  import WireValue._

  /** Parses one JSON text. Left with one error that names the offset, never the input. */
  def parse(text: String): Either[Vector[ValidationError], WireValue] =
    if (text == null) Left(Vector(ValidationError("$", "text must not be null")))
    else if (!Text.isWellFormed(text))
      Left(Vector(ValidationError("$", "the text is not well-formed Unicode")))
    else
      try Right(new Parser(text).run())
      catch { case e: StrictJsonFailure => Left(Vector(ValidationError("$", e.getMessage))) }

  /** Strict UTF-8 (`StrictUtf8.decode`), then `parse`. */
  def parseBytes(bytes: Array[Byte]): Either[Vector[ValidationError], WireValue] =
    StrictUtf8.decode(bytes).flatMap(parse)

  private final class StrictJsonFailure(message: String)
      extends RuntimeException(message)
      with scala.util.control.NoStackTrace

  private sealed abstract class Frame
  private final class ObjFrame extends Frame {
    val fields = Vector.newBuilder[(String, WireValue)]
    val seen = scala.collection.mutable.HashSet.empty[String]
    var key: String = null
  }
  private final class ArrFrame extends Frame {
    val items = Vector.newBuilder[WireValue]
  }

  private final class Parser(s: String) {
    private var pos = 0
    private var stack: List[Frame] = Nil
    private var result: WireValue = null

    private def fail(message: String): Nothing =
      throw new StrictJsonFailure("not strict JSON at offset " + pos + ": " + message)

    private def isWs(c: Char): Boolean = c == ' ' || c == '\t' || c == '\n' || c == '\r'

    private def skipWs(): Unit = while (pos < s.length && isWs(s.charAt(pos))) pos += 1

    // U+0000 at the end: a raw U+0000 can only be an error wherever it is read.
    private def peek: Char = if (pos < s.length) s.charAt(pos) else 0.toChar

    private def expect(c: Char): Unit =
      if (pos < s.length && s.charAt(pos) == c) pos += 1
      else fail("expected '" + c + "'")

    // States of the explicit-stack machine.
    private val ExpectValue = 0
    private val ExpectKey = 1
    private val AfterValue = 2

    def run(): WireValue = {
      var state = ExpectValue
      var done = false
      while (!done) {
        if (state == ExpectValue) {
          skipWs()
          peek match {
            case '{' =>
              pos += 1
              stack = new ObjFrame :: stack
              skipWs()
              if (peek == '}') {
                pos += 1
                state = emit(pop())
              } else state = ExpectKey
            case '[' =>
              pos += 1
              stack = new ArrFrame :: stack
              skipWs()
              if (peek == ']') {
                pos += 1
                state = emit(pop())
              } else state = ExpectValue
            case '"'                                     => state = emit(WString(readString()))
            case c if c == '-' || (c >= '0' && c <= '9') => state = emit(WNumber(readNumber()))
            case 't' => literal("true"); state = emit(WBool(true))
            case 'f' => literal("false"); state = emit(WBool(false))
            case 'n' => literal("null"); state = emit(WNull)
            case _   => fail("expected a JSON value")
          }
        } else if (state == ExpectKey) {
          skipWs()
          if (peek != '"') fail("expected a member name")
          val key = readString()
          val frame = stack.head.asInstanceOf[ObjFrame]
          if (!frame.seen.add(key)) fail("duplicate member name (compared after decoding)")
          skipWs()
          expect(':')
          frame.key = key
          state = ExpectValue
        } else {
          skipWs()
          stack match {
            case Nil =>
              if (pos != s.length) fail("content after the JSON value")
              done = true
            case (o: ObjFrame) :: _ =>
              peek match {
                case ',' => pos += 1; state = ExpectKey
                case '}' => pos += 1; state = emit(pop())
                case _   => fail("expected ',' or '}'")
              }
            case (_: ArrFrame) :: _ =>
              peek match {
                case ',' => pos += 1; state = ExpectValue
                case ']' => pos += 1; state = emit(pop())
                case _   => fail("expected ',' or ']'")
              }
          }
        }
      }
      result
    }

    private def pop(): WireValue = {
      val top = stack.head
      stack = stack.tail
      top match {
        case o: ObjFrame => WObject(o.fields.result())
        case a: ArrFrame => WArray(a.items.result())
      }
    }

    /** Adds a finished value to its container, or makes it the result. */
    private def emit(v: WireValue): Int = {
      stack match {
        case Nil                => result = v
        case (o: ObjFrame) :: _ =>
          o.fields += ((o.key, v))
          o.key = null
        case (a: ArrFrame) :: _ => a.items += v
      }
      AfterValue
    }

    private def literal(word: String): Unit =
      if (s.startsWith(word, pos)) {
        pos += word.length
        // A literal followed directly by a letter or digit is another bare word.
        if (pos < s.length && Character.isLetterOrDigit(s.charAt(pos))) fail("unknown bare word")
      } else fail("unknown bare word")

    private def digit(c: Char): Boolean = c >= '0' && c <= '9'

    private def readNumber(): String = {
      val start = pos
      if (peek == '-') pos += 1
      if (peek == '0') pos += 1
      else if (peek >= '1' && peek <= '9') while (digit(peek)) pos += 1
      else fail("a number needs a digit")
      if (peek == '.') {
        pos += 1
        if (!digit(peek)) fail("a fraction needs a digit")
        while (digit(peek)) pos += 1
      }
      if (peek == 'e' || peek == 'E') {
        pos += 1
        if (peek == '+' || peek == '-') pos += 1
        if (!digit(peek)) fail("an exponent needs a digit")
        while (digit(peek)) pos += 1
      }
      s.substring(start, pos)
    }

    private def hex4(): Int = {
      if (pos + 4 > s.length) fail("a \\u escape needs four hex digits")
      var v = 0
      var i = 0
      while (i < 4) {
        val c = s.charAt(pos + i)
        val d =
          if (c >= '0' && c <= '9') c - '0'
          else if (c >= 'a' && c <= 'f') c - 'a' + 10
          else if (c >= 'A' && c <= 'F') c - 'A' + 10
          else fail("a \\u escape needs four hex digits")
        v = v * 16 + d
        i += 1
      }
      pos += 4
      v
    }

    private def readString(): String = {
      expect('"')
      val sb = new java.lang.StringBuilder
      var closed = false
      while (!closed) {
        if (pos >= s.length) fail("unterminated string")
        val c = s.charAt(pos)
        if (c == '"') {
          pos += 1
          closed = true
        } else if (c < 0x20) fail("a raw control character inside a string")
        else if (c == '\\') {
          pos += 1
          if (pos >= s.length) fail("unterminated escape")
          val e = s.charAt(pos)
          pos += 1
          e match {
            case '"'  => sb.append('"')
            case '\\' => sb.append('\\')
            case '/'  => sb.append('/')
            case 'b'  => sb.append('\b')
            case 'f'  => sb.append('\f')
            case 'n'  => sb.append('\n')
            case 'r'  => sb.append('\r')
            case 't'  => sb.append('\t')
            case 'u'  =>
              val u = hex4()
              if (u >= 0xd800 && u <= 0xdbff) {
                if (pos + 2 <= s.length && s.charAt(pos) == '\\' && s.charAt(pos + 1) == 'u') {
                  pos += 2
                  val low = hex4()
                  if (low >= 0xdc00 && low <= 0xdfff) {
                    sb.append(u.toChar)
                    sb.append(low.toChar)
                  } else fail("a lone high-surrogate escape")
                } else fail("a lone high-surrogate escape")
              } else if (u >= 0xdc00 && u <= 0xdfff) fail("a lone low-surrogate escape")
              else sb.append(u.toChar)
            case _ => fail("an unknown escape")
          }
        } else {
          sb.append(c)
          pos += 1
        }
      }
      sb.toString
    }
  }
}
