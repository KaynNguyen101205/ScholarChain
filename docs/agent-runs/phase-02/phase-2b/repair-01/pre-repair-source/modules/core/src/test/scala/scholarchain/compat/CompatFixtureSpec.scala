package scholarchain.compat

import java.io.{
  ByteArrayInputStream,
  ByteArrayOutputStream,
  ObjectInputStream,
  ObjectOutputStream,
  ObjectStreamClass
}

import org.scalatest.funsuite.AnyFunSuite
import upickle.default.{read, write}

// The collection proxies read their elements from code in the Scala library. Without this override
// the stream resolves those elements through the library's class loader, which under sbt's layered
// test loaders cannot see the test classes.
private final class FixtureObjectInputStream(bytes: ByteArrayInputStream)
    extends ObjectInputStream(bytes) {
  override protected def resolveClass(desc: ObjectStreamClass): Class[_] =
    Class.forName(desc.getName, false, classOf[CompatFixture].getClassLoader)
}

class CompatFixtureSpec extends AnyFunSuite {

  private def goldenJson: String = CompatFixture.goldenText().stripSuffix("\n")

  private def javaRoundTrip(value: CompatFixture): AnyRef = {
    val bytes = new ByteArrayOutputStream
    val out = new ObjectOutputStream(bytes)
    try out.writeObject(value)
    finally out.close()
    val in = new FixtureObjectInputStream(new ByteArrayInputStream(bytes.toByteArray))
    try in.readObject()
    finally in.close()
  }

  test("write of the sample equals the golden text exactly") {
    assertResult(goldenJson)(write(CompatFixture.sample))
  }

  test("read of the golden text equals the sample") {
    assertResult(CompatFixture.sample)(read[CompatFixture](goldenJson))
  }

  test("the sample and a decoded golden survive Java serialization") {
    val decoded = read[CompatFixture](goldenJson)
    assertResult(CompatFixture.sample)(javaRoundTrip(CompatFixture.sample))
    assertResult(CompatFixture.sample)(javaRoundTrip(decoded))
  }
}
