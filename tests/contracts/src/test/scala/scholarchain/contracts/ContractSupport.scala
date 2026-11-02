package scholarchain.contracts

import java.nio.charset.StandardCharsets

import org.scalatest.Assertions
import scholarchain.domain.ValidationError

// Helpers for the independent contract tests. This file uses only the public API of the core
// module and shares nothing with the module-local test code of core (no Fixtures, no EitherSyntax).
object ContractSupport extends Assertions {

  def resourceText(name: String): String = {
    val stream = getClass.getClassLoader.getResourceAsStream(name)
    if (stream == null) throw new IllegalStateException(s"missing resource $name")
    try new String(stream.readAllBytes(), StandardCharsets.UTF_8)
    finally stream.close()
  }

  def resourceLocations(name: String): Seq[String] = {
    val urls = getClass.getClassLoader.getResources(name)
    Iterator.continually(urls).takeWhile(_.hasMoreElements).map(_.nextElement.toString).toSeq
  }

  def right[A](result: Either[Vector[ValidationError], A], clue: String = ""): A =
    result match {
      case Right(a)     => a
      case Left(errors) => fail(s"expected Right but got Left(${errors.mkString("; ")}) $clue")
    }

  def left[A](
      result: Either[Vector[ValidationError], A],
      clue: String = ""
  ): Vector[ValidationError] =
    result match {
      case Left(errors) => errors
      case Right(a)     => fail(s"expected Left but got Right($a) $clue")
    }

  def rightE[A](result: Either[String, A]): A =
    result match {
      case Right(a)     => a
      case Left(reason) => fail(s"expected Right but got Left($reason)")
    }

  def messages(errors: Vector[ValidationError]): String = errors.mkString("; ")

  /** Replaces the one occurrence of `from`; fails when there is not exactly one. */
  def replaceOnce(text: String, from: String, to: String): String = {
    val first = text.indexOf(from)
    if (first < 0) fail(s"fragment not found: $from")
    if (text.indexOf(from, first + 1) >= 0) fail(s"fragment occurs more than once: $from")
    text.substring(0, first) + to + text.substring(first + from.length)
  }

  def removeKey(text: String, key: String): String = {
    val json = ujson.read(text)
    json.obj.remove(key)
    ujson.write(json)
  }

  def addKey(text: String, key: String, value: ujson.Value): String = {
    val json = ujson.read(text)
    json.obj(key) = value
    ujson.write(json)
  }

  def topLevelKeys(text: String): Vector[String] = ujson.read(text).obj.keys.toVector

  /** Unsigned lexicographic comparison of UTF-8 bytes, written here with the JDK only. */
  def utf8Compare(a: String, b: String): Int =
    java.lang.Integer.signum(
      java.util.Arrays.compareUnsigned(
        a.getBytes(StandardCharsets.UTF_8),
        b.getBytes(StandardCharsets.UTF_8)
      )
    )
}
