package scholarchain.compat

import java.nio.charset.StandardCharsets

import upickle.default.{macroRW, ReadWriter}

// Test-only payload for the Scala 2.12 and Scala 3 compatibility checks. It models nothing in the
// project domain. Both build variants must encode CompatFixture.sample to the same golden text.

sealed trait CompatKind extends Serializable

case object CompatPlain extends CompatKind

final case class CompatLabelled(label: String) extends CompatKind with Serializable

object CompatLabelled {
  implicit val rw: ReadWriter[CompatLabelled] = macroRW
}

// Stays below the subclasses: Scala 2.12 can miss sealed subclasses declared after this macro call.
// CompatPlain's codec lives here because a codec built inside the object runs during its own init.
object CompatKind {
  implicit val plainRw: ReadWriter[CompatPlain.type] = macroRW
  implicit val rw: ReadWriter[CompatKind] = macroRW
}

final case class CompatInner(kinds: Seq[CompatKind], limit: Option[Long]) extends Serializable

object CompatInner {
  implicit val rw: ReadWriter[CompatInner] = macroRW
}

final case class CompatFixture(
    text: String,
    count: Int,
    big: Long,
    ratios: Seq[Double],
    flag: Boolean,
    present: Option[String],
    absent: Option[String],
    table: Map[String, Int],
    inner: CompatInner
) extends Serializable

object CompatFixture {
  implicit val rw: ReadWriter[CompatFixture] = macroRW

  val goldenResource: String = "compat/compat-fixture.golden.json"

  // big and limit are odd values above 2^53, so a Double cannot hold them. The table stays small
  // because Map iteration order is only stable across Scala versions at this size.
  val sample: CompatFixture = CompatFixture(
    text = "Nguyễn 学者 𝛼 \"quoted\" back\\slash\ttab\nline\u0001end",
    count = 2147483647,
    big = 9007199254740993L,
    ratios = Seq(0.1, 2.0, 1.0e-7),
    flag = true,
    present = Some("présent"),
    absent = None,
    table = Map("alpha" -> 1, "βήτα" -> 2),
    inner = CompatInner(
      kinds = Seq(CompatPlain, CompatLabelled("étiquette")),
      limit = Some(9007199254740995L)
    )
  )

  // The golden file as UTF-8 text, exactly as stored, final newline included.
  def goldenText(): String = {
    val stream = getClass.getClassLoader.getResourceAsStream(goldenResource)
    if (stream == null) throw new IllegalStateException(s"missing resource $goldenResource")
    try new String(stream.readAllBytes(), StandardCharsets.UTF_8)
    finally stream.close()
  }
}
