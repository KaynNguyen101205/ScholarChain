package scholarchain.compat

import org.apache.hadoop.conf.Configuration
import org.scalatest.funsuite.AnyFunSuite

// Regression guard for the Hadoop client classpath. hadoop-client-api relocates its third-party
// classes into hadoop-client-runtime, so the API jar alone fails with a NoClassDefFoundError on
// org/apache/hadoop/shaded/com/ctc/wstx/io/InputBootstrapper. Nothing here may catch that error:
// it has to surface as a failed run.
class HadoopClientCompatSpec extends AnyFunSuite {

  private val stringKey = "scholarchain.compat.test-only.string"
  private val intKey = "scholarchain.compat.test-only.int"
  private val unsetKey = "scholarchain.compat.test-only.unset"

  test("default resources parse and yield fs.defaultFS from core-default.xml") {
    // new Configuration(false) would return null here, because it loads no default resource.
    assertResult("file:///")(new Configuration().get("fs.defaultFS"))
  }

  test("typed getters return exactly what was set") {
    val conf = new Configuration()
    conf.set(stringKey, "scholarchain-compat-value")
    conf.setInt(intKey, 441)
    assertResult("scholarchain-compat-value")(conf.getTrimmed(stringKey))
    assertResult(441)(conf.getInt(intKey, -1))
  }

  test("an unset key returns the supplied default") {
    val conf = new Configuration()
    assertResult("supplied-default")(conf.get(unsetKey, "supplied-default"))
    assertResult(-441)(conf.getInt(unsetKey, -441))
  }
}
