package scholarchain.contracts

import java.nio.charset.StandardCharsets

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.compat.CompatFixture
import upickle.default.{read, write}

// Holds the wire form of CompatFixture independently of modules/core. The contract copy is a
// separate file on purpose: a change to core's golden or to the encoder has to be matched here by a
// deliberate edit. CompatFixture is a test fixture and models nothing in the project domain, so
// everything below describes this fixture's wire text and sets no rule for future domain records.
class WireContractSpec extends AnyFunSuite {

  private val contractResource = "contracts/compat-wire-contract.json"

  private lazy val contractFile: String = {
    val stream = getClass.getClassLoader.getResourceAsStream(contractResource)
    if (stream == null) throw new IllegalStateException(s"missing resource $contractResource")
    try new String(stream.readAllBytes(), StandardCharsets.UTF_8)
    finally stream.close()
  }

  private def contractWith(edit: ujson.Value => Unit): String = {
    val json = ujson.read(contractFile)
    edit(json)
    ujson.write(json)
  }

  private def resourceLocations(name: String): Seq[String] = {
    val urls = getClass.getClassLoader.getResources(name)
    Iterator.continually(urls).takeWhile(_.hasMoreElements).map(_.nextElement.toString).toSeq
  }

  // Part 1: the shared golden, the contract copy, and the live encoder agree.

  // Without this, the two comparisons below could end up reading one file against itself.
  test("the contract copy and the golden are one resource each, in different files") {
    val contract = resourceLocations(contractResource)
    val golden = resourceLocations(CompatFixture.goldenResource)
    assertResult(1, contract)(contract.size)
    assertResult(1, golden)(golden.size)
    assert(contract.head.contains("/tests/contracts/"), contract.head)
    assert(golden.head.contains("/modules/core/"), golden.head)
  }

  // Equal text implies equal JSON, so the data comparison cannot fail alone. It stays first as a
  // diagnostic: a failure at the second comparison means only the layout moved.
  test("the golden from core equals the contract copy as data, then as exact text") {
    withClue("the data differs: ") {
      assertResult(ujson.read(contractFile))(ujson.read(CompatFixture.goldenText()))
    }
    withClue("the data agrees and the exact text differs: ") {
      assertResult(contractFile)(CompatFixture.goldenText())
    }
  }

  test("the current encoder writes the contract copy exactly, plus one final newline") {
    assertResult(contractFile)(write(CompatFixture.sample) + "\n")
  }

  test("reading the contract copy gives the sample") {
    assertResult(CompatFixture.sample)(read[CompatFixture](contractFile))
  }

  // Part 2: pins of this fixture's wire text, as fragments held in this file. The tests above compare
  // the golden, the contract copy, and the encoder with one another, so an edit that moves all three
  // together passes there and fails here alone. A failure says which fragment moved, and checks both
  // forms so that it also says which side moved.

  private val fixtureWireText: Seq[(String, Seq[String])] = Seq(
    "this fixture writes its Long above 2^53 as a JSON string" ->
      Seq(""""big":"9007199254740993""""),
    "this fixture writes its Int at Int.MaxValue as a bare JSON number" ->
      Seq(""""count":2147483647,"""),
    "this fixture writes its whole Double as 2 and its small Double in the JVM form" ->
      Seq(""""ratios":[0.1,2,1.0E-7]"""),
    "this fixture writes its None as null with the key present" -> Seq(""""absent":null,"""),
    "this fixture writes its Some values as the bare value" ->
      Seq(""""present":"présent",""", """"limit":"9007199254740995""""),
    "this fixture writes its case object as a bare short name" ->
      Seq(""""kinds":["CompatPlain","""),
    "this fixture writes its case-class subtype with a $type tag and a short name" ->
      Seq("""{"$type":"CompatLabelled","label":"étiquette"}"""),
    "this fixture writes its String-keyed Map as a JSON object" ->
      Seq(""""table":{"alpha":1,"βήτα":2}"""),
    "this fixture escapes control characters and keeps other Unicode literal in its text" ->
      Seq(""""text":"Nguyễn 学者 𝛼 \"quoted\" back\\slash\ttab\nline\u0001end"""")
  )

  fixtureWireText.foreach { case (name, fragments) =>
    test(name) {
      val forms =
        Seq("contract copy" -> contractFile, "live encoder" -> write(CompatFixture.sample))
      val unmatched = for {
        (form, text) <- forms
        fragment <- fragments
        if !text.contains(fragment)
      } yield s"$form lacks $fragment"
      assertResult(Nil)(unmatched)
    }
  }

  // Part 3: this fixture's decoder rejects a document that lost a required non-Option field. The
  // assertions prove rejection only. The uPickle exception class and message are not part of the
  // contract, and how a future record treats missing Option fields or unknown fields is not set.

  test("control: the rewrite used by the rejection tests changes nothing the decoder reads") {
    assertResult(CompatFixture.sample)(read[CompatFixture](contractWith(_ => ())))
  }

  private val missingFieldCases: Seq[(String, ujson.Value => Unit)] = Seq(
    "a top-level field" -> (_.obj.remove("text")),
    "a nested case-class field" -> (_("inner").obj.remove("kinds")),
    "a field of a tagged subtype" -> (_("inner")("kinds")(1).obj.remove("label"))
  )

  missingFieldCases.foreach { case (place, removal) =>
    test(s"this fixture rejects a document missing $place") {
      val edited = contractWith(removal)
      intercept[Exception](read[CompatFixture](edited))
    }
  }
}
