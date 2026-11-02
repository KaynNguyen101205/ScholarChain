package scholarchain.config

import org.scalatest.funsuite.AnyFunSuite

import ConfigTestSupport._

/** Configuration holds secret NAMES only. A secret-looking key or value is rejected, and no message
  * repeats it.
  */
class ConfigSecretsSpec extends AnyFunSuite {

  // The well-known FAKE examples from the AWS documentation, and fixed fake texts.
  private val fakeAccessKeyId = "AKIAIOSFODNN7EXAMPLE"
  private val fakeSecretKey = "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY"
  private val pem = "-----BEGIN PRIVATE KEY-----"
  private val urlWithUser = "https://user:hunter2@api.example.invalid/v0"
  private val jwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJleGFtcGxlIn0.c2lnbmF0dXJl"

  private val offending = Vector(
    fakeAccessKeyId,
    "wJalrXUtnFEMI",
    "EXAMPLEKEY",
    "BEGIN PRIVATE",
    "hunter2",
    "example-token-value-placeholder"
  )

  test("the secret-looking fixture is rejected, one problem per offending item") {
    val ps = problems(load(resourceText("config/secret-looking-v1.example.conf")))
    val secretPaths = ps.filter(_.kind == ProblemKind.Secret).map(_.path).toSet
    assertResult(
      Set(
        "storage.rawBucket",
        "models.embeddingModelId",
        "service.publicBaseUrl",
        "bridge.measure",
        "service.apiToken"
      )
    )(secretPaths)
    // The unknown key is reported as a secret key, once, not also as unknown.
    assertResult(1)(forPath(ps, "service.apiToken").size)
    // A value that is rejected as a secret is not also reported as a bad grammar.
    assertResult(1)(forPath(ps, "storage.rawBucket").size)
    assertResult(Set(ProblemKind.Secret))(ps.map(_.kind).toSet)
  }

  test("no message of the secret-looking fixture repeats any offending text") {
    val ps = problems(load(resourceText("config/secret-looking-v1.example.conf")))
    val text = shown(ps)
    offending.foreach(o => assert(!text.contains(o), "message repeats " + o))
    assert(ps.forall(_.message.contains("secret names only")))
  }

  test("each value shape is detected on its own, from the file") {
    val shapes = Vector(
      ("an AWS access key id", fakeAccessKeyId),
      ("an AWS access key id", "prefix-" + fakeAccessKeyId + "-suffix"),
      ("an AWS access key id", "ASIAIOSFODNN7EXAMPLE"),
      ("an AWS secret access key", fakeSecretKey),
      ("a PEM block header", pem),
      ("a PEM block header", "text " + pem + " text"),
      ("a URL with embedded credentials", urlWithUser),
      ("a URL with embedded credentials", "https://user@api.example.invalid"),
      ("a JSON web token", jwt)
    )
    shapes.foreach { case (category, value) =>
      val ps = problems(load(withLines(complete, "bridge.measure = \"" + value + "\"")))
      val secret = ps.filter(_.kind == ProblemKind.Secret)
      assertResult(Vector("bridge.measure"), value)(secret.map(_.path))
      assert(secret.head.message.contains(category), category)
      assert(!shown(ps).contains(value), "message repeats a value of shape " + category)
    }
  }

  test("each value shape is detected from the environment, naming the variable and not the value") {
    val shapes = Vector(fakeAccessKeyId, fakeSecretKey, pem, urlWithUser, jwt)
    shapes.foreach { value =>
      val ps = problems(load(complete, Map("SCHOLARCHAIN_BRIDGE_MEASURE" -> value)))
      assertResult(Vector((ProblemKind.Secret, "bridge.measure")))(ps.map(p => (p.kind, p.path)))
      assertResult(Vector("SCHOLARCHAIN_BRIDGE_MEASURE"))(ps.head.envVars)
      assert(!shown(ps).contains(value))
    }
  }

  test("a secret-shaped value in an unknown SCHOLARCHAIN_ variable is reported without the value") {
    val ps = problems(load(complete, Map("SCHOLARCHAIN_MY_THING" -> fakeSecretKey)))
    assertResult(Set(ProblemKind.Unknown, ProblemKind.Secret))(ps.map(_.kind).toSet)
    assert(!shown(ps).contains(fakeSecretKey))
  }

  test("a secret-shaped value in the secret NAME field is rejected: names are not values") {
    val ps = problems(
      load(withLines(complete, "secrets.serviceAuthSecretName = \"" + fakeAccessKeyId + "\""))
    )
    assertResult(Vector((ProblemKind.Secret, "secrets.serviceAuthSecretName")))(
      ps.map(p => (p.kind, p.path))
    )
  }

  test("secret names are accepted: a name, a path-like name and an ARN") {
    Vector(
      "service-auth",
      "scholarchain/example/service-auth-name-placeholder",
      "arn:aws:secretsmanager:zz-example-1:000000000000:secret:example-name-AbCdEf"
    ).foreach { name =>
      val cfg = ok(load(withLines(complete, "secrets.serviceAuthSecretName = \"" + name + "\"")))
      assertResult(Some(name), name)(cfg.secrets.serviceAuthSecretName)
    }
  }

  test("keys that name a secret value are rejected at any depth, with a non-blank value") {
    val keys = Vector(
      "password",
      "dbPassword",
      "api-key",
      "apiKey",
      "api_key",
      "clientCredentials",
      "authToken",
      "secret_value",
      "secret-value",
      "privateKey",
      "secretAccessKey"
    )
    keys.foreach { key =>
      val deep = problems(load(withLines(complete, "storage." + key + " = \"x\"")))
      assertResult(Vector((ProblemKind.Secret, "storage." + key)), key)(
        deep.map(p => (p.kind, p.path))
      )
      val top = problems(load(withLines(complete, key + " = \"x\"")))
      assertResult(Vector((ProblemKind.Secret, key)), key)(top.map(p => (p.kind, p.path)))
    }
  }

  test("a secret-looking key inside a map or a list element is rejected") {
    val params = problems(load(withLines(complete, "bridge.parameters.token = 1")))
    assertResult(Vector((ProblemKind.Secret, "bridge.parameters.token")))(
      params.map(p => (p.kind, p.path))
    )
    val listed = problems(
      load(
        withLines(
          complete,
          "graph.windows = [ { label = \"example-window-a\", startYear = 2001, endYear = 2005, password = \"x\" } ]"
        )
      )
    )
    assert(
      listed.exists(p => p.kind == ProblemKind.Secret && p.path == "graph.windows[0].password"),
      shown(listed)
    )
  }

  test("a secret-looking key with a blank value is not a leak, and the schema's own keys pass") {
    // A blank value holds nothing: the key is unknown, but it is not reported as a leak.
    val blank = problems(load(withLines(complete, "password = \"\"")))
    assertResult(Vector((ProblemKind.Unknown, "password")))(blank.map(p => (p.kind, p.path)))
    // No schema path is flagged: the loader accepts every field, including contextTokenBudget.
    ConfigFields.all.foreach { f =>
      val key = f.path.split("\\.").last
      if (SecretHeuristics.keyLooksSecret(f.path, key))
        fail("schema path " + f.path + " looks like a secret key and is not exempt")
    }
    assert(load(complete).isRight)
  }

  test("the key rule: words, name holders, exemptions") {
    assert(SecretHeuristics.keyLooksSecret("a.password", "password"))
    assert(SecretHeuristics.keyLooksSecret("a.x", "Api-Key"))
    assert(SecretHeuristics.keyLooksSecret("a.x", "SECRET_VALUE"))
    assert(
      !SecretHeuristics.keyLooksSecret("secrets.serviceAuthSecretName", "serviceAuthSecretName")
    )
    assert(!SecretHeuristics.keyLooksSecret("a.x", "tokenSecretName"))
    assert(!SecretHeuristics.keyLooksSecret("a.x", "tokenSecretArn"))
    assert(!SecretHeuristics.keyLooksSecret("retrieval.contextTokenBudget", "contextTokenBudget"))
    assert(SecretHeuristics.keyLooksSecret("other.contextTokenBudget", "contextTokenBudget"))
    assert(!SecretHeuristics.keyLooksSecret("application.environment", "environment"))
  }

  test("the value rule: shapes, near misses and ordinary names") {
    assertResult(None)(SecretHeuristics.valueShape(null))
    assertResult(None)(SecretHeuristics.valueShape("example-bucket-placeholder-raw"))
    assertResult(None)(
      SecretHeuristics.valueShape("scholarchain/example/service-auth-name-placeholder")
    )
    assertResult(None)(SecretHeuristics.valueShape("https://api.example.invalid/v0"))
    assertResult(None)(SecretHeuristics.valueShape("anthropic.claude-example-v1:0"))
    // A 40-character run without all of upper, lower and digit is not a secret key shape.
    assertResult(None)(SecretHeuristics.valueShape("a" * 40))
    assertResult(None)(SecretHeuristics.valueShape("0123456789abcdef0123456789abcdef01234567"))
    // One character off the access key id shape.
    assertResult(None)(SecretHeuristics.valueShape("AKIAIOSFODNN7EXAMPL"))
    assert(SecretHeuristics.valueShape("AKIAIOSFODNN7EXAMPLE").isDefined)
    assert(SecretHeuristics.valueShape("wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY").isDefined)
  }

  test("the environment table has no secret-holding variable name") {
    EnvironmentTable.rows.foreach { r =>
      val path = r.path
      assert(
        !SecretHeuristics.keyLooksSecret(path, path.split("\\.").last),
        r.envVar + " maps to a secret-looking path"
      )
    }
  }
}
