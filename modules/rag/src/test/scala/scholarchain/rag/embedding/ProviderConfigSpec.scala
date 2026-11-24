package scholarchain.rag.embedding

import java.util.regex.Pattern

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.config.SecretHeuristics
import scholarchain.storage.embedding.LogicalIndex

import RagEmbeddingTestSupport._

/** The credential-free provider configuration example: it parses, fake is the default, bedrock and
  * voyage are refused while disabled or holding placeholders, and it holds no secret-like value.
  * Nothing in these tests opens a connection: selection is a pure function of parsed text.
  */
class ProviderConfigSpec extends AnyFunSuite {

  private def text = right(ProviderConfig.exampleText())
  private def example = right(ProviderConfig.loadExample())

  test("the example parses and validates") {
    val set = example
    assert(set.defaultProvider == "fake")
    assert(!set.executionEnabled)
    assert(set.quotaStatus == "UNVERIFIED")
    assert(set.budgetCeilingUsd == 25)
    assert(set.budgetNote.contains("not authorization to spend"))
    assert(set.providers.map(_.name) == Vector("fake", "bedrock", "voyage"))
  }

  test("fake is selected by default, with configuration A's fingerprints") {
    val selection = right(ProviderConfig.select(example, None))
    assert(selection.configurationName == "A")
    assert(selection.fingerprints.map(_._1) == LogicalIndex.all)
    selection.fingerprints.foreach { case (i, fp) =>
      assert(fp == ModelConfigurations.A.fingerprint(i))
    }
    assert(ProviderConfig.select(example, Some("fake")) == Right(selection))
  }

  test("bedrock is preserved as a selectable option but refused while disabled and placeholder") {
    val bedrock = example.provider("bedrock").get
    assert(bedrock.role == "preserved-option")
    assert(!bedrock.executable)
    assert(bedrock.status == "PENDING-APPROVED-CONFIGURATION")
    val refusal = left(ProviderConfig.select(example, Some("bedrock")))
    assert(refusal.code == "provider-refused")
    val reasons = refusal.reasons.mkString("\n")
    assert(reasons.contains("executionEnabled = false"))
    assert(reasons.contains("not executable"))
    assert(reasons.contains("placeholder"))
    assert(reasons.contains("quota status is UNVERIFIED"))
    assert(reasons.contains("separate authorization"))
  }

  test("voyage is an explicit fallback option, never automatic, and refused") {
    val voyage = example.provider("voyage").get
    assert(voyage.role == "explicit-fallback")
    assert(text.contains("fallbackFor = \"bedrock\""))
    assert(text.contains("Never activated automatically"))
    val refusal = left(ProviderConfig.select(example, Some("voyage")))
    assert(refusal.reasons.exists(_.contains("placeholder")))
    assert(
      left(ProviderConfig.select(example, Some("other"))).reasons == Vector("unknown provider")
    )
  }

  test("even with execution enabled and quota verified, placeholders and no adapter refuse") {
    val enabled = right(
      ProviderConfig.parse(
        text
          .replace("executionEnabled = false", "executionEnabled = true")
          .replace("quotaStatus = \"UNVERIFIED\"", "quotaStatus = \"VERIFIED\"")
      )
    )
    val reasons = left(ProviderConfig.select(enabled, Some("bedrock"))).reasons.mkString("\n")
    assert(!reasons.contains("executionEnabled"))
    assert(reasons.contains("placeholder"))
    assert(reasons.contains("no real provider adapter"))
  }

  test("every bedrock and voyage model value is a non-executable placeholder") {
    Vector("bedrock", "voyage").foreach { n =>
      val p = example.provider(n).get
      assert(p.indexes.map(_.logicalIndex) == LogicalIndex.all)
      p.indexes.foreach { ix =>
        assert(ix.fingerprint.isEmpty)
        ix.values.foreach { case (k, v) => assert(ProviderConfig.isPlaceholder(v), n + " " + k) }
      }
    }
    // A real-looking value in a placeholder entry is refused.
    val realLooking = text.replaceFirst(
      "modelId = \"PLACEHOLDER-bedrock-model-id\"",
      "modelId = \"some-vendor.some-model\""
    )
    assert(left(ProviderConfig.parse(realLooking)).exists(_.contains("all placeholders")))
  }

  test("the example holds no secret-like value, and credentials are name placeholders only") {
    assert(
      ProviderConfig.secretProblems(com.typesafe.config.ConfigFactory.parseString(text)).isEmpty
    )
    text.linesIterator.foreach { line =>
      assert(SecretHeuristics.valueShape(line).isEmpty)
    }
    val suspicious = Vector(
      "(?i)aws_secret_access_key",
      "(?i)aws_access_key_id",
      "(?i)password",
      "(?i)bearer ",
      "\\bsk-[A-Za-z0-9]",
      "\\bpa-[A-Za-z0-9]{8}",
      "-----BEGIN"
    ).map(Pattern.compile(_))
    suspicious.foreach(p => assert(!p.matcher(text).find(), p.pattern))
    assert(text.contains("apiKeySecretName = \"PLACEHOLDER-secrets-manager-secret-name\""))
  }

  test("a secret value, a non-placeholder secret name, includes and substitutions are refused") {
    val inVoyage = (s: String) =>
      text.replace("endpoint = \"PLACEHOLDER", s + "\n      endpoint = \"PLACEHOLDER")
    val withKey = inVoyage("apiKey = \"not-a-real-key\"")
    assert(left(ProviderConfig.parse(withKey)).exists(_.contains("secret value holder")))
    val withAccessKey = inVoyage("note2 = \"AKIA" + "ABCDEFGHIJKLMNOP\"")
    assert(left(ProviderConfig.parse(withAccessKey)).exists(_.contains("AWS access key id")))
    val realName = text.replace(
      "apiKeySecretName = \"PLACEHOLDER-secrets-manager-secret-name\"",
      "apiKeySecretName = \"prod/voyage\""
    )
    assert(left(ProviderConfig.parse(realName)).exists(_.contains("PLACEHOLDER secret name")))
    assert(
      left(ProviderConfig.parse(text + "\ninclude \"other.conf\"\n")) ==
        Vector("include directives are not allowed")
    )
    assert(
      left(ProviderConfig.parse(text + "\ninclude url(\"http://127.0.0.1:9/x.conf\")\n")) ==
        Vector("include directives are not allowed")
    )
    assert(
      left(
        ProviderConfig.parse(text.replace("quotaStatus = \"UNVERIFIED\"", "quotaStatus = ${?HOME}"))
      ) ==
        Vector("substitutions are not allowed")
    )
  }

  test("the fake entry must match configuration A and the computed fingerprint") {
    val wrongId = text.replaceFirst(
      "efp1-17dabe1524521ee3ccf820793bde324d439ba047d74ae7966d4e3f0cba526384",
      "efp1-" + "0" * 64
    )
    assert(left(ProviderConfig.parse(wrongId)).exists(_.contains("differs from the computed")))
    val wrongModel = text.replaceFirst("modelId = \"fake-hash-a\"", "modelId = \"fake-hash-b\"")
    val problems = left(ProviderConfig.parse(wrongModel))
    assert(problems.exists(_.contains("configuration A")))
    val notFakeDefault = text.replace("defaultProvider = \"fake\"", "defaultProvider = \"voyage\"")
    assert(left(ProviderConfig.parse(notFakeDefault)).exists(_.contains("must be fake")))
    val budget = text.replace("combinedCeilingUsd = 25", "combinedCeilingUsd = 250")
    assert(left(ProviderConfig.parse(budget)).exists(_.contains("combinedCeilingUsd must be 25")))
    val executableVoyage = text.replaceFirst(
      "role = \"explicit-fallback\"\n      status = \"PENDING-APPROVED-CONFIGURATION\"\n      executable = false",
      "role = \"explicit-fallback\"\n      status = \"PENDING-APPROVED-CONFIGURATION\"\n      executable = true"
    )
    assert(executableVoyage != text)
    assert(
      left(ProviderConfig.parse(executableVoyage))
        .exists(_.contains("voyage.executable must be false"))
    )
  }
}
