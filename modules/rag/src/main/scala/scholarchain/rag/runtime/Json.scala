package scholarchain.rag.runtime

import scholarchain.domain.{Enc, WireJson, WireValue}
import scholarchain.domain.WireValue.*

/** Builders for the core strict JSON tree. Field order is the order given, so output is stable. */
object Js {
  def obj(fields: (String, WireValue)*): WireValue = WObject(fields.toVector)
  def objV(fields: Vector[(String, WireValue)]): WireValue = WObject(fields)
  def str(s: String): WireValue = WString(s)
  def int(i: Int): WireValue = WNumber(i.toString)
  def long(l: Long): WireValue = WNumber(l.toString)
  def dbl(d: Double): WireValue = Enc.dbl(d)
  def bool(b: Boolean): WireValue = WBool(b)
  val nul: WireValue = WNull
  def opt[A](o: Option[A])(f: A => WireValue): WireValue = o.fold(WNull: WireValue)(f)
  def arr(items: Vector[WireValue]): WireValue = WArray(items)
  def strs(values: Vector[String]): WireValue = WArray(values.map(WString(_)))
  def ints(values: Vector[Int]): WireValue = WArray(values.map(i => WNumber(i.toString)))

  private def escaped(s: String): String = ujson.write(ujson.Str(s))

  /** Deterministic indented JSON: two spaces per level, fields in tree order, LF line ends. */
  def pretty(value: WireValue): String = {
    val sb = new java.lang.StringBuilder
    def pad(n: Int): Unit = { var i = 0; while (i < n) { sb.append("  "); i += 1 } }
    def go(v: WireValue, depth: Int): Unit = v match {
      case WArray(items) if items.isEmpty    => sb.append("[]")
      case WObject(fields) if fields.isEmpty => sb.append("{}")
      case WArray(items)                     =>
        sb.append("[\n")
        items.zipWithIndex.foreach { case (item, i) =>
          pad(depth + 1)
          go(item, depth + 1)
          if (i < items.size - 1) sb.append(',')
          sb.append('\n')
        }
        pad(depth)
        sb.append(']')
      case WObject(fields) =>
        sb.append("{\n")
        fields.zipWithIndex.foreach { case ((k, item), i) =>
          pad(depth + 1)
          sb.append(escaped(k)).append(": ")
          go(item, depth + 1)
          if (i < fields.size - 1) sb.append(',')
          sb.append('\n')
        }
        pad(depth)
        sb.append('}')
      case other => sb.append(WireJson.render(other))
    }
    go(value, 0)
    sb.append('\n')
    sb.toString
  }
}

/** A malformed fixture or configuration resource. Fixture loading fails fast on it. */
final class FixtureFormatError(message: String) extends RuntimeException(message)

/** Strict readers over the core JSON tree, used for fixture resources only. */
object Jr {
  private def fail(path: String, msg: String): Nothing =
    throw new FixtureFormatError(path + ": " + msg)

  def fields(v: WireValue, path: String): Vector[(String, WireValue)] = v match {
    case WObject(fs) => fs
    case _           => fail(path, "expected an object")
  }

  def get(v: WireValue, key: String, path: String): WireValue =
    fields(v, path).find(_._1 == key).map(_._2).getOrElse(fail(path, "missing key " + key))

  def opt(v: WireValue, key: String, path: String): Option[WireValue] =
    fields(v, path).find(_._1 == key).map(_._2).filter(_ != WNull)

  def str(v: WireValue, path: String): String = v match {
    case WString(s) => s
    case _          => fail(path, "expected a string")
  }

  def int(v: WireValue, path: String): Int = v match {
    case WNumber(t) if t.matches("-?[0-9]+") => t.toInt
    case _                                   => fail(path, "expected an integer")
  }

  def dbl(v: WireValue, path: String): Double = v match {
    case WNumber(t) => t.toDouble
    case _          => fail(path, "expected a number")
  }

  def bool(v: WireValue, path: String): Boolean = v match {
    case WBool(b) => b
    case _        => fail(path, "expected a boolean")
  }

  def arr(v: WireValue, path: String): Vector[WireValue] = v match {
    case WArray(items) => items
    case _             => fail(path, "expected an array")
  }

  def strField(v: WireValue, key: String, path: String): String =
    str(get(v, key, path), path + "." + key)

  def intField(v: WireValue, key: String, path: String): Int =
    int(get(v, key, path), path + "." + key)

  def arrField(v: WireValue, key: String, path: String): Vector[WireValue] =
    arr(get(v, key, path), path + "." + key)

  def strVector(v: WireValue, key: String, path: String): Vector[String] =
    arrField(v, key, path).zipWithIndex.map { case (x, i) =>
      str(x, path + "." + key + "[" + i + "]")
    }

  def parse(text: String, path: String): WireValue =
    WireJson.parse(text) match {
      case Right(v)     => v
      case Left(errors) => fail(path, errors.mkString("; "))
    }

  /** A transcribed value written either as a decimal string ("2.0", "0.375") or as an exact
    * fraction {"num": n, "den": d}. The double is the IEEE quotient of the two integers.
    */
  def ratio(v: WireValue, path: String): Double = v match {
    case WString(s) => new java.math.BigDecimal(s).doubleValue
    case WObject(_) =>
      val num = intField(v, "num", path)
      val den = intField(v, "den", path)
      if (den == 0) fail(path, "zero denominator")
      num.toDouble / den.toDouble
    case _ => fail(path, "expected a decimal string or a fraction")
  }
}
