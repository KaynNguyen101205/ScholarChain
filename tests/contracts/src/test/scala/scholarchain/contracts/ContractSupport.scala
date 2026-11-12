package scholarchain.contracts

import java.nio.charset.StandardCharsets

import org.scalatest.Assertions
import scholarchain.domain.ValidationError

// Helpers for the independent contract tests. Build variant: contractTests, Scala 3, against
// `core` only (never core212). This file uses only the public API of the core module and shares
// nothing with the module-local test code of core (no Fixtures, no EitherSyntax). The build's
// `test->test` dependency on core makes that test code reachable; no contract source uses it
// since work order 5A-TE-PROMOTE-2 (record 716) F3 replaced MatchingFixtures with the
// contracts-local ScoringCandidates.
object ContractSupport extends Assertions {

  def resourceBytes(name: String): Array[Byte] = {
    val stream = getClass.getClassLoader.getResourceAsStream(name)
    if (stream == null) throw new IllegalStateException(s"missing resource $name")
    try stream.readAllBytes()
    finally stream.close()
  }

  def resourceText(name: String): String = new String(resourceBytes(name), StandardCharsets.UTF_8)

  /** The resource's text, after checking that it resolves to one tests/contracts file whose bytes
    * have the given full lowercase SHA-256; any mismatch throws, so every test that reads it fails.
    */
  def pinnedResourceText(name: String, sha256: String): String = {
    val locations = resourceLocations(name)
    if (locations.size != 1 || !locations.head.contains("/tests/contracts/"))
      throw new AssertionError(s"$name must resolve to one tests/contracts file: $locations")
    val bytes = resourceBytes(name)
    val actual = java.security.MessageDigest
      .getInstance("SHA-256")
      .digest(bytes)
      .map(b => f"${b & 0xff}%02x")
      .mkString
    if (actual != sha256)
      throw new AssertionError(s"$name sha256 is $actual, pinned $sha256")
    new String(bytes, StandardCharsets.UTF_8)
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
