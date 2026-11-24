package scholarchain.adversarial.embedding

import java.io.{ByteArrayOutputStream, PrintStream}
import java.nio.charset.StandardCharsets

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.rag.embedding.{LocalEmbeddingMain, ModelConfigurations, ProviderConfig}
import scholarchain.storage.embedding.LogicalIndex

// Work order P8-T1 item 12. Claims attacked (prompts/embedding/provider-config-v1.md): fake is the
// default and the only executable provider; bedrock and voyage are refused while execution is
// disabled or placeholders remain, and even when execution is enabled and quota verified; no
// secret-like value is accepted and no message echoes one; includes and substitutions are refused;
// quota is UNVERIFIED and the USD 25 ceiling is not an authorization; the entry point refuses any
// other provider with exit 3 before writing state.
class ProviderConfigAdversarialSpec extends AnyFunSuite with TempDirs {

  private lazy val text: String = ProviderConfig.exampleText().fold(e => fail(e), identity)
  private lazy val set = ProviderConfig.loadExample().fold(e => fail(e.mkString("; ")), identity)

  private def refusedParse(mutated: String, mustNotEcho: Option[String] = None): Vector[String] = {
    assert(mutated != text, "the mutation did not apply")
    ProviderConfig.parse(mutated) match {
      case Right(_)       => fail("parse accepted a mutated example")
      case Left(problems) =>
        assert(problems.nonEmpty)
        mustNotEcho.foreach(v =>
          problems.foreach(p => assert(!p.contains(v), "message echoes a secret value: " + p))
        )
        problems
    }
  }

  private def replaceOnce(s: String, from: String, to: String): String = {
    val i = s.indexOf(from)
    assert(i >= 0, "missing text: " + from)
    s.substring(0, i) + to + s.substring(i + from.length)
  }

  test(
    "claim: the example defaults to fake, execution disabled, quota UNVERIFIED, USD 25 ceiling"
  ) {
    assert(set.defaultProvider == "fake")
    assert(!set.executionEnabled)
    assert(set.quotaStatus == "UNVERIFIED")
    assert(set.budgetCeilingUsd == 25)
    assert(set.budgetNote.toLowerCase.contains("authorization"))
    assert(set.providers.map(_.name).toSet == Set("fake", "bedrock", "voyage"))
    assert(set.provider("fake").exists(p => p.executable && p.placeholderPaths.isEmpty))
    assert(set.provider("bedrock").exists(p => !p.executable && p.role == "preserved-option"))
    assert(set.provider("voyage").exists(p => !p.executable && p.role == "explicit-fallback"))
  }

  test("claim: every bedrock and voyage index value is a non-executable placeholder") {
    Vector("bedrock", "voyage").foreach { n =>
      val p = set.provider(n).get
      assert(p.indexes.map(_.logicalIndex).toSet == LogicalIndex.all.toSet, n)
      p.indexes.foreach { ix =>
        assert(ix.fingerprint.isEmpty, n)
        ix.values.foreach { case (k, v) =>
          assert(ProviderConfig.isPlaceholder(v), s"$n.${ix.logicalIndex}.$k = $v")
        }
      }
      assert(p.placeholderPaths.nonEmpty)
    }
  }

  test("claim: selecting the default gives configuration A's fingerprints for all five indexes") {
    val sel = ProviderConfig.select(set, None).fold(r => fail(r.toString), identity)
    assert(sel.configurationName == "A")
    assert(sel.fingerprints.map(_._1).toSet == LogicalIndex.all.toSet)
    sel.fingerprints.foreach { case (i, fp) =>
      assert(fp.id == ModelConfigurations.A.fingerprint(i).id)
    }
    assert(ProviderConfig.select(set, Some("fake")).isRight)
  }

  test(
    "claim: bedrock and voyage are refused with disabled, UNVERIFIED and authorization reasons"
  ) {
    Vector("bedrock", "voyage").foreach { n =>
      ProviderConfig.select(set, Some(n)) match {
        case Right(s) => fail(n + " was selected: " + s)
        case Left(r)  =>
          val all = r.reasons.mkString(" | ")
          assert(all.contains("disabled"), all)
          assert(all.contains("UNVERIFIED"), all)
          assert(all.toLowerCase.contains("authorization"), all)
          assert(all.contains("placeholder"), all)
      }
    }
    Vector("unknown", "Bedrock", "VOYAGE", "", "anthropic").foreach { n =>
      assert(ProviderConfig.select(set, Some(n)).isLeft, n)
    }
  }

  test("claim: bedrock and voyage stay refused even with execution enabled and quota VERIFIED") {
    val enabled = replaceOnce(
      replaceOnce(text, "executionEnabled = false", "executionEnabled = true"),
      "quotaStatus = \"UNVERIFIED\"",
      "quotaStatus = \"VERIFIED\""
    )
    ProviderConfig.parse(enabled) match {
      case Left(_)   => succeed // refusing the whole file is also a refusal
      case Right(s2) =>
        assert(ProviderConfig.select(s2, Some("bedrock")).isLeft)
        assert(ProviderConfig.select(s2, Some("voyage")).isLeft)
    }
  }

  private val secretName = "apiKeySecretName = \"PLACEHOLDER-secrets-manager-secret-name\""

  Vector(
    "an AWS access key ID" -> "AKIAABCDEFGHIJKLMNOP",
    "a 40-character secret run" -> "wJalrXUtnFEMI0K7MDENG0bPxRfiCYEXAMPLEKEY",
    "a PEM header" -> "-----BEGIN PRIVATE KEY-----",
    "a URL with user information" -> "https://synthuser:synthpass@example.invalid/v1",
    "a JWT" -> "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJzeW50aGV0aWMifQ.c3ludGhldGljc2lnbmF0dXJl"
  ).foreach { case (what, value) =>
    test(s"claim: $what as a secret-name value is refused without echoing it") {
      refusedParse(
        replaceOnce(text, secretName, "apiKeySecretName = \"" + value + "\""),
        Some(value)
      )
    }
    test(s"claim: $what in an ordinary field is refused without echoing it") {
      val line = "endpoint = \"PLACEHOLDER-endpoint-pending-approved-configuration\""
      refusedParse(replaceOnce(text, line, "endpoint = \"" + value + "\""), Some(value))
    }
  }

  test("claim: a non-placeholder secret name is refused") {
    refusedParse(replaceOnce(text, secretName, "apiKeySecretName = \"prod/voyage/api-key\""))
  }

  test("claim: a secret-holder key with a value is refused") {
    refusedParse(
      replaceOnce(text, secretName, secretName + "\n      apiKey = \"synthetic-not-a-key\""),
      Some("synthetic-not-a-key")
    )
  }

  test("claim: include directives and substitutions are refused") {
    Vector(
      "include \"other.conf\"\n",
      "include file(\"/etc/hostname\")\n",
      "include url(\"http://example.invalid/x.conf\")\n",
      "include classpath(\"embedding/provider-config.example.conf\")\n"
    ).foreach(inc => refusedParse(inc + text))
    refusedParse(replaceOnce(text, "quotaStatus = \"UNVERIFIED\"", "quotaStatus = ${?HOME}"))
    refusedParse(
      replaceOnce(
        text,
        "quotaStatus = \"UNVERIFIED\"",
        "quotaStatus = ${embedding.defaultProvider}"
      )
    )
  }

  test(
    "claim: a default other than fake, a different ceiling, or a tampered fake fingerprint is refused"
  ) {
    refusedParse(replaceOnce(text, "defaultProvider = \"fake\"", "defaultProvider = \"voyage\""))
    refusedParse(replaceOnce(text, "defaultProvider = \"fake\"", "defaultProvider = \"bedrock\""))
    refusedParse(replaceOnce(text, "combinedCeilingUsd = 25", "combinedCeilingUsd = 30"))
    refusedParse(
      replaceOnce(
        text,
        "efp1-17dabe1524521ee3ccf820793bde324d439ba047d74ae7966d4e3f0cba526384",
        "efp1-" + "0" * 64
      )
    )
    refusedParse(replaceOnce(text, "modelId = \"fake-hash-a\"", "modelId = \"fake-hash-b\""))
    refusedParse(
      replaceOnce(
        text,
        "modelId = \"PLACEHOLDER-voyage-model-id\"",
        "modelId = \"synthetic-real-looking-model\""
      )
    )
    refusedParse(replaceOnce(text, "executable = false", "executable = true"))
    refusedParse(replaceOnce(text, "embedding {", "unexpectedRoot = 1\nembedding {"))
  }

  test("claim: the bundled example text contains no secret-shaped value") {
    assert("AKIA[0-9A-Z]{16}".r.findFirstIn(text).isEmpty)
    assert(!text.contains("-----BEGIN"))
    assert("eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.".r.findFirstIn(text).isEmpty)
    assert("://[^/\\s\"]+:[^/\\s\"]+@".r.findFirstIn(text).isEmpty)
  }

  private def runMain(args: String*): (Int, String) = {
    val buf = new ByteArrayOutputStream()
    val ps = new PrintStream(buf, true, "UTF-8")
    val code = LocalEmbeddingMain.run(args.toVector, ps)
    (code, new String(buf.toByteArray, StandardCharsets.UTF_8))
  }

  Vector("bedrock", "voyage", "unknown").foreach { n =>
    test(s"claim: the entry point refuses --provider $n with exit 3 and writes no state") {
      val dir = tempDir("provider-" + n)
      val (code, out) = runMain(
        "ingest",
        "--state-dir",
        dir.toString,
        "--run-id",
        "run-0000000000000000000000000000c001",
        "--config",
        "A",
        "--fixture",
        "p8-l1-fixture-v1",
        "--provider",
        n
      )
      assert(code == 3, out)
      assert(out.trim.split("\n").last == "exitCode=3")
      assert(Emb.files(dir).isEmpty, Emb.files(dir).toString)
      val (qcode, qout) = runMain(
        "query",
        "--state-dir",
        dir.toString,
        "--index",
        "researcher-profile-v1",
        "--config",
        "A",
        "--fixture-unit",
        "1",
        "--top-k",
        "1",
        "--provider",
        n
      )
      assert(qcode == 3, qout)
      assert(Emb.files(dir).isEmpty)
    }
  }
}
