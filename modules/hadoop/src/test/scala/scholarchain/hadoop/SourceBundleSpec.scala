package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import SourceTestSupport.*

// source-bundle-v1: canonical, strict, and rendered under a bound that is checked while appending.
class SourceBundleSpec extends AnyFunSuite {

  private val text = authored(
    "W1",
    """{"raw_author_name":"Ann","author":{"id":"A1"},"institutions":[{"id":"I1","display_name":"U"}]}""",
    ""","topics":[{"id":"T1","display_name":"X","score":0.25}]"""
  )

  test("a bundle reads back, and its members re-render to the same bytes") {
    val a = accepted(text)
    val parsed = bundleOf(a)
    assertResult(Some(a.bundle))(
      SourceBundle.render(parsed.work, parsed.assertions, parsed.associations, Long.MaxValue)
    )
    assert(
      a.bundle.startsWith(
        """{"schemaVersion":"source-bundle-v1","work":{"schemaVersion":"work-v1""""
      )
    )
  }

  test("the same line gives the same bundle bytes") {
    assertResult(accepted(text).bundle)(accepted(text).bundle)
  }

  test("a field out of order, an extra field, another version or non-canonical text is refused") {
    val bundle = accepted(text).bundle
    val variants = Vector(
      bundle.replace("source-bundle-v1", "source-bundle-v2"),
      bundle.replace("\"assertions\":", "\"assertionz\":"),
      bundle.stripSuffix("}") + ",\"x\":1}",
      " " + bundle,
      bundle.replace(
        "{\"schemaVersion\":\"source-bundle-v1\",",
        "{\"schemaVersion\":\"source-bundle-v1\", "
      )
    )
    variants.foreach(v => assert(SourceBundle.read(v).isLeft, v.take(120)))
  }

  test("rendering stops at the bound: maxBundleBytes is the exact UTF-8 length limit") {
    val parsed = bundleOf(accepted(text))
    val exact = accepted(text).bundle.getBytes("UTF-8").length.toLong
    assert(
      SourceBundle.render(parsed.work, parsed.assertions, parsed.associations, exact).isDefined
    )
    assert(
      SourceBundle.render(parsed.work, parsed.assertions, parsed.associations, exact - 1).isEmpty
    )
  }

  test("the bounded text counts UTF-8 bytes, including supplementary characters") {
    assertResult(1L)(BoundedUtf8Text.utf8Length("a"))
    assertResult(2L)(BoundedUtf8Text.utf8Length("é"))
    assertResult(3L)(BoundedUtf8Text.utf8Length("€"))
    assertResult(4L)(BoundedUtf8Text.utf8Length("😀"))
    val bounded = new BoundedUtf8Text(3L)
    assert(bounded.append("ab"))
    assert(!bounded.append("é"))
    assert(bounded.exceeded)
    assertResult("ab")(bounded.toString)
  }
}
