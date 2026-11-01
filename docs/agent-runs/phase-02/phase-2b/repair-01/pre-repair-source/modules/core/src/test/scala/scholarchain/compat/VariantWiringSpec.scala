package scholarchain.compat

import java.net.URL
import java.util.Collections

import org.scalatest.funsuite.AnyFunSuite

class VariantWiringSpec extends AnyFunSuite {

  private val loader = getClass.getClassLoader

  // Named as text and never imported, so this compiles the same way in both variants.
  private val scala3LibraryPresent: Boolean =
    try {
      Class.forName("scala.runtime.Scala3RunTime$", false, loader)
      true
    } catch {
      case _: ClassNotFoundException => false
    }

  private val scala3Output = "/modules/core/target/"
  private val scala212Output = "/.variants/core212/target/"

  private def resourceUrls(name: String): Seq[URL] =
    Collections.list(loader.getResources(name)).toArray(new Array[URL](0)).toList

  private def assertInOwnOutput(url: URL): Unit = {
    val path = url.getPath
    val (expected, other) =
      if (scala3LibraryPresent) (scala3Output, scala212Output)
      else (scala212Output, scala3Output)
    assert(path.contains(expected), s"$path is outside $expected")
    assert(!path.contains(other), s"$path is inside $other")
  }

  test("the marker root agrees with the Scala library on the runtime classpath") {
    if (scala3LibraryPresent) assertResult("scala-3")(VariantMarker.root)
    else assertResult("scala-2.12")(VariantMarker.root)
  }

  test("the golden file is on the classpath exactly once") {
    assertResult(1)(resourceUrls(CompatFixture.goldenResource).size)
  }

  test("test classes and the golden copy come from this variant's own output") {
    assertInOwnOutput(loader.getResource("scholarchain/compat/VariantMarker$.class"))
    assertInOwnOutput(loader.getResource("scholarchain/compat/VariantWiringSpec.class"))
    assertInOwnOutput(loader.getResource(CompatFixture.goldenResource))
  }
}
