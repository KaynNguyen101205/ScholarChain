package scholarchain.services.common

import java.nio.ByteBuffer
import java.nio.charset.{CharacterCodingException, CodingErrorAction, StandardCharsets}

import scholarchain.domain.{WireJson, WireValue}
import scholarchain.domain.WireValue.*

/** Builders and readers over the core strict JSON tree. Every service body is built with these and
  * rendered compactly by the core renderer, so an embedded core record (for example the P9
  * `AnswerResponse`) is byte-identical to the core codec's own output.
  */
object J {
  def obj(fields: (String, WireValue)*): WireValue = WObject(fields.toVector)
  def objV(fields: Vector[(String, WireValue)]): WireValue = WObject(fields)
  def str(s: String): WireValue = WString(s)
  def optStr(o: Option[String]): WireValue = o.fold(WNull: WireValue)(WString(_))
  def int(i: Int): WireValue = WNumber(i.toString)
  def long(l: Long): WireValue = WNumber(l.toString)
  def bool(b: Boolean): WireValue = WBool(b)
  val nul: WireValue = WNull
  def arr(items: Vector[WireValue]): WireValue = WArray(items)
  def strs(values: Seq[String]): WireValue = WArray(values.toVector.map(WString(_)))

  def render(v: WireValue): String = WireJson.render(v)
  def bytes(v: WireValue): Array[Byte] = render(v).getBytes(StandardCharsets.UTF_8)

  def fields(v: WireValue): Vector[(String, WireValue)] = v match {
    case WObject(fs) => fs
    case _           => Vector.empty
  }

  def get(v: WireValue, key: String): Option[WireValue] = v match {
    case WObject(fs) => fs.find(_._1 == key).map(_._2)
    case _           => None
  }

  def at(v: WireValue, keys: String*): Option[WireValue] =
    keys.foldLeft(Option(v))((acc, k) => acc.flatMap(get(_, k)))

  def string(v: WireValue): Option[String] = v match {
    case WString(s) => Some(s)
    case _          => None
  }

  def strAt(v: WireValue, keys: String*): Option[String] = at(v, keys*).flatMap(string)

  def boolAt(v: WireValue, keys: String*): Option[Boolean] = at(v, keys*).collect { case WBool(b) =>
    b
  }

  def intAt(v: WireValue, keys: String*): Option[Int] = at(v, keys*).collect {
    case WNumber(t) if t.matches("-?[0-9]{1,9}") => t.toInt
  }

  def longAt(v: WireValue, keys: String*): Option[Long] = at(v, keys*).collect {
    case WNumber(t) if t.matches("-?[0-9]{1,18}") => t.toLong
  }

  def items(v: WireValue): Vector[WireValue] = v match {
    case WArray(xs) => xs
    case _          => Vector.empty
  }

  def arrAt(v: WireValue, keys: String*): Vector[WireValue] = at(v, keys*)
    .map(items)
    .getOrElse(
      Vector.empty
    )

  def strVector(v: WireValue): Vector[String] = items(v).flatMap(string)

  /** The same tree with object keys sorted at every level (canonical form for fingerprints). */
  def canonical(v: WireValue): WireValue = v match {
    case WObject(fs) => WObject(fs.map { case (k, x) => k -> canonical(x) }.sortBy(_._1))
    case WArray(xs)  => WArray(xs.map(canonical))
    case other       => other
  }

  def parse(text: String): Option[WireValue] = WireJson.parse(text).toOption

  /** Strict UTF-8 decoding: malformed input is rejected, never replaced. */
  def decodeUtf8(bytes: Array[Byte]): Option[String] =
    try
      Some(
        StandardCharsets.UTF_8
          .newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(bytes))
          .toString
      )
    catch { case _: CharacterCodingException => None }

  /** Maximum container nesting of JSON text, found by a scan that skips string contents. Used
    * before parsing so a deeply nested body is rejected without recursion.
    */
  def nestingDepth(text: String): Int = {
    var depth = 0
    var max = 0
    var inString = false
    var escaped = false
    var i = 0
    while (i < text.length) {
      val c = text.charAt(i)
      if (inString) {
        if (escaped) escaped = false
        else if (c == '\\') escaped = true
        else if (c == '"') inString = false
      } else if (c == '"') inString = true
      else if (c == '{' || c == '[') {
        depth += 1
        if (depth > max) max = depth
      } else if (c == '}' || c == ']') depth -= 1
      i += 1
    }
    max
  }
}
