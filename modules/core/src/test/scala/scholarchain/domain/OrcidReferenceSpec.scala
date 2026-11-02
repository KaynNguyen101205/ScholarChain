package scholarchain.domain

import org.scalatest.funsuite.AnyFunSuite

/** Compares `Orcid` with an INDEPENDENT test-side implementation of the documented ISO 7064 MOD
  * 11-2 check, and runs the published example iDs.
  *
  * Provenance. The ORCID page "Structure of the ORCID Identifier"
  * (https://support.orcid.org/hc/en-us/articles/360006897674) was read by the project's external
  * reader (ChatGPT). It was NOT read in this session, by this agent or by a human, and no capture
  * exists locally. The three iDs below are "published ORCID example iDs, validity confirmed here by
  * computation; the ORCID page was not read in this session": each was accepted only because the
  * independent computation below validates it.
  *
  * The reference shares no code with production. It uses explicit weights 2^(16-i) built by a plain
  * loop (the production code uses a running `(total + digit) * 2`), and it finds the check value by
  * SEARCHING the 11 candidates for the one that makes the weighted sum, with the check value at
  * weight 1, equal to 1 modulo 11 (production uses a closed-form `(12 - total % 11) % 11`).
  *
  * Checksum and syntax validity are not registry existence and not identity verification: nothing
  * in these tests shows that any iD was issued or belongs to anyone.
  */
class OrcidReferenceSpec extends AnyFunSuite {

  // ---- the independent reference ----------------------------------------------------------------

  /** weights(i) is 2^(16 - (i + 1)) for the 15 digits, written with a plain loop. */
  private val weights: Array[Long] = {
    val w = new Array[Long](15)
    var i = 0
    while (i < 15) {
      var p = 1L
      var k = 0
      while (k < 15 - i) {
        p = p * 2L
        k += 1
      }
      w(i) = p
      i += 1
    }
    w
  }

  /** The check character of 15 digits: the one candidate c in 0..10 with (sum + c) % 11 == 1. */
  private def reference(digits15: String): Char = {
    require(digits15.length == 15 && digits15.forall(c => c >= '0' && c <= '9'))
    var sum = 0L
    var i = 0
    while (i < 15) {
      sum = sum + (digits15.charAt(i) - '0') * weights(i)
      i += 1
    }
    var found = -1
    var candidate = 0
    while (candidate <= 10) {
      if ((sum + candidate) % 11 == 1) found = candidate
      candidate += 1
    }
    if (found == 10) 'X' else ('0' + found).toChar
  }

  private def group(digits15: String, check: Char): String =
    digits15.substring(0, 4) + "-" + digits15.substring(4, 8) + "-" +
      digits15.substring(8, 12) + "-" + digits15.substring(12, 15) + check

  private def digitsOf(orcid: String): String = orcid.replace("-", "").substring(0, 15)

  // The published example iDs. Labelled in the class documentation; each is validated by the
  // reference before it is relied on.
  private val published: Vector[String] =
    Vector("0000-0002-1825-0097", "0000-0001-5109-3700", "0000-0002-1694-233X")

  // ---- the published examples ---------------------------------------------------------------------

  test("the reference computes the published example check characters (check character X too)") {
    published.foreach { id =>
      assertResult(id.last, id)(reference(digitsOf(id)))
    }
    assertResult('X')(reference(digitsOf("0000-0002-1694-233X")))
    assertResult('0')(reference(digitsOf("0000-0001-5109-3700")))
    assertResult('7')(reference(digitsOf("0000-0002-1825-0097")))
  }

  test("production accepts the published example iDs and computes the same check character") {
    published.foreach { id =>
      assert(Orcid.isValid(id), id)
      assertResult(None, id)(Orcid.problem(id))
      assertResult(reference(digitsOf(id)), id)(Orcid.checkCharacter(digitsOf(id)))
      assertResult(Right(id), id)(Orcid.fromUri("https://orcid.org/" + id))
      assertResult(Right("orcid:" + id), id)(StableIds.researcherIdFromOrcid(id).map(_.value))
    }
  }

  // ---- invalid iDs ----------------------------------------------------------------------------------

  test("changing any one digit of a published example breaks the checksum, at every position") {
    published.foreach { id =>
      (0 until 19).filter(i => id.charAt(i) != '-' && i != 18).foreach { i =>
        ('0' to '9').filter(_ != id.charAt(i)).foreach { d =>
          val bad = id.updated(i, d)
          assert(!Orcid.isValid(bad), bad)
          // The reference rejects it too: its check character differs from the written one.
          assert(reference(digitsOf(bad)) != bad.last, bad)
        }
      }
    }
  }

  test("every wrong check character is rejected, and the message names the expected one") {
    published.foreach { id =>
      val digits = digitsOf(id)
      ("0123456789X".toVector.filter(_ != id.last)).foreach { c =>
        val bad = group(digits, c)
        assert(!Orcid.isValid(bad), bad)
        assert(Orcid.problem(bad).exists(_.contains("gives " + id.last)), bad)
      }
    }
  }

  test("X and 0 are not interchangeable, and a lower-case x is not a check character") {
    assert(Orcid.isValid("0000-0002-1694-233X"))
    assert(!Orcid.isValid("0000-0002-1694-2330"))
    assert(!Orcid.isValid("0000-0002-1694-233x"))
    assert(Orcid.isValid("0000-0001-5109-3700"))
    assert(!Orcid.isValid("0000-0001-5109-370X"))
    assert(!Orcid.isValid("0000-0001-5109-370x"))
  }

  test("missing or misplaced hyphens, padding, whitespace and other characters are rejected") {
    val id = "0000-0002-1825-0097"
    Vector(
      id.replace("-", ""),
      "0000-00021825-0097",
      "00000-002-1825-0097",
      "0000 0002 1825 0097",
      "0000_0002_1825_0097",
      "0000‐0002‐1825‐0097",
      " " + id,
      id + " ",
      id + "\n",
      id + "\t",
      " " + id,
      id.dropRight(1),
      id + "7",
      id.toLowerCase.replace("0097", "009７"),
      "orcid:" + id,
      "ORCID " + id
    ).foreach(bad => assert(!Orcid.isValid(bad), bad))
    assert(!Orcid.isValid(""))
    assert(!Orcid.isValid(null))
  }

  test("the URL form is handled only by fromUri, which is exact") {
    val id = "0000-0002-1825-0097"
    assert(!Orcid.isValid("https://orcid.org/" + id))
    assert(ResearcherId.parse("orcid:https://orcid.org/" + id).isLeft)
    assertResult(Right(id))(Orcid.fromUri("https://orcid.org/" + id))
    Vector(
      "http://orcid.org/" + id,
      "https://orcid.org/" + id + " ",
      "https://orcid.org/" + id + "\n",
      "https://orcid.org/" + id + "/",
      "https://orcid.org/" + id + "?x=1",
      " https://orcid.org/" + id,
      "https://www.orcid.org/" + id,
      "https://sandbox.orcid.org/" + id,
      "https://ORCID.org/" + id,
      "https://orcid.org/0000-0002-1825-0098",
      "https://orcid.org/0000-0002-1694-233x",
      "https://orcid.org/",
      id
    ).foreach(bad => assert(Orcid.fromUri(bad).isLeft, bad))
    assert(Orcid.fromUri(null).isLeft)
    assert(Orcid.fromUri("https://orcid.org/0000-0002-1694-233X").isRight)
  }

  // ---- production equals the reference ---------------------------------------------------------------

  private def checkRange(numbers: Iterator[Long]): (Int, Set[Char]) = {
    var count = 0
    val seen = scala.collection.mutable.Set.empty[Char]
    numbers.foreach { n =>
      val digits = "%015d".format(n)
      val expected = reference(digits)
      val actual = Orcid.checkCharacter(digits)
      if (actual != expected)
        throw new AssertionError(
          "mismatch for " + digits + ": production " + actual + " reference " + expected
        )
      seen += expected
      val id = group(digits, expected)
      if (!Orcid.isValid(id)) throw new AssertionError("valid iD rejected: " + id)
      val wrong = if (expected == '0') '1' else '0'
      if (Orcid.isValid(group(digits, wrong)))
        throw new AssertionError("wrong check accepted: " + id)
      count += 1
    }
    (count, seen.toSet)
  }

  test("production equals the reference over the first 200,000 numbers, every residue seen") {
    val (count, seen) = checkRange((0L until 200000L).iterator)
    assertResult(200000)(count)
    assertResult("0123456789X".toSet)(seen)
  }

  test("production equals the reference over a strided sample across the whole 15-digit range") {
    val modulus = 1000000000000000L
    val stride = 9999999967L
    val (count, seen) = checkRange((0L until 200000L).iterator.map(k => (k * stride) % modulus))
    assertResult(200000)(count)
    assertResult("0123456789X".toSet)(seen)
  }

  test("production equals the reference at the boundaries of the range") {
    val edges = Vector(
      0L, 1L, 9L, 10L, 99L, 999999999999999L, 999999999999998L, 100000000000000L, 123456789012345L,
      21825009L
    )
    val (count, _) = checkRange(edges.iterator)
    assertResult(edges.size)(count)
  }

  test("a checksum-valid iD is only a possible iD: validity is not registry existence") {
    assert(StableIds.researcherIdFromOrcid("0000-0002-1825-0098").isLeft)
    // The all-zero number has a correct check character, yet nobody holds that iD: nothing here
    // consults a registry, and a valid checksum says nothing about who the iD belongs to.
    val unissued = group("000000000000000", reference("000000000000000"))
    assert(Orcid.isValid(unissued))
    assert(StableIds.researcherIdFromOrcid(unissued).isRight)
  }
}
