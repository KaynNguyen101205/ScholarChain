package scholarchain.hadoop

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{WireJson, WireValue}

import CandidateTestSupport.*

// The manifest/completion recording spec (order 22, 19 D4): blockingMaxBlockSize,
// blockingMaxCandidatesPerMention, blockingMaxContextKeysPerMention, maxKeysPerSubject,
// maxKeyBytes, configVersion, the config file SHA-256 and the base commit are recorded in BOTH
// the candidate run manifest AND the candidate run completion, with the running JVM's
// java.version and java.specification.version and the Unicode version it implies (17 -> 13.0).
// Distinct values are used, so no value can be mistaken for another. SYNTHETIC upstreams.
class CandidateRecordingSpec extends AnyFunSuite {

  private val blocking = Blocking(997, 991, 83)
  private val bounds = testBounds.copy(maxKeysPerSubject = 61, maxKeyBytes = 4093)

  private lazy val result = succeeded(runCandidate("rec", main, blocking, bounds))

  private def objectOf(text: String): Map[String, WireValue] =
    WireJson.parse(text).toOption.collect { case WireValue.WObject(f) => f.toMap }.get

  private def recordedOf(text: String): Map[String, WireValue] =
    objectOf(text)("recorded") match {
      case WireValue.WObject(f) => f.toMap
      case other                => throw new AssertionError("recorded is " + other)
    }

  private def configSha: String =
    "sha256:" + scholarchain.domain.IdHash.hex(
      scholarchain.domain.IdHash.sha256(blocking.text.getBytes("UTF-8"))
    )

  private def expected: Map[String, WireValue] = Map(
    "blockingMaxBlockSize" -> WireValue.WNumber("997"),
    "blockingMaxCandidatesPerMention" -> WireValue.WNumber("991"),
    "blockingMaxContextKeysPerMention" -> WireValue.WNumber("83"),
    "maxKeysPerSubject" -> WireValue.WNumber("61"),
    "maxKeyBytes" -> WireValue.WNumber("4093"),
    "configVersion" -> WireValue.WString("scholarchain-config-v1"),
    "configSha256" -> WireValue.WString(configSha),
    "baseCommit" -> WireValue.WString(PipelineTestSupport.baseCommit),
    "javaVersion" -> WireValue.WString(System.getProperty("java.version")),
    "javaSpecificationVersion" -> WireValue.WString("17"),
    "unicodeVersion" -> WireValue.WString("13.0")
  )

  test("all eight values and the JVM facts are in the manifest") {
    val m = recordedOf(manifestText(result))
    expected.foreach { case (k, v) => assertResult(Some(v), k)(m.get(k)) }
  }

  test("all eight values and the JVM facts are in the completion") {
    val c = recordedOf(text(committed(result)))
    expected.foreach { case (k, v) => assertResult(Some(v), k)(c.get(k)) }
    val parsed = openCandidate(result).fold(e => throw new AssertionError(e.toString), _.completion)
    assertResult(
      (997, 991, 83, 61, 4093, "scholarchain-config-v1", configSha, PipelineTestSupport.baseCommit)
    )(
      (
        parsed.recorded.blockingMaxBlockSize,
        parsed.recorded.blockingMaxCandidatesPerMention,
        parsed.recorded.blockingMaxContextKeysPerMention,
        parsed.recorded.maxKeysPerSubject,
        parsed.recorded.maxKeyBytes,
        parsed.recorded.configVersion,
        parsed.recorded.configSha256,
        parsed.recorded.baseCommit
      )
    )
  }

  test("the manifest and the completion record the same values, and the outcome repeats them") {
    assertResult(recordedOf(manifestText(result)))(recordedOf(text(committed(result))))
    assertResult(recordedOf(manifestText(result)))(recordedOf(outcomeText(result)))
  }

  test("the three values reach tasks only as run-scoped scholarchain.candidate.* job keys") {
    var seen = Map.empty[String, String]
    val seams = CandidateSeams.production.copy(customize =
      (job: String, j: org.apache.hadoop.mapreduce.Job) =>
        if (job == CandidateJobNames.Cap) {
          val conf = j.getConfiguration
          seen = Vector(
            CandidateJobKeys.MaxBlockSize,
            CandidateJobKeys.MaxCandidatesPerMention,
            CandidateJobKeys.MaxContextKeysPerMention
          ).map(k => k -> conf.get(k)).toMap
        }
    )
    succeeded(runCandidate("rec-keys", main, blocking, bounds, seams))
    assertResult(
      Map(
        "scholarchain.candidate.blocking.max.block.size" -> "997",
        "scholarchain.candidate.blocking.max.candidates.per.mention" -> "991",
        "scholarchain.candidate.blocking.max.context.keys.per.mention" -> "83"
      )
    )(seen)
  }
}
