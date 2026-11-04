package scholarchain.contracts

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._

import ContractSupport._

// Work order 4E-TEST-ADVERSARIAL-1, step 4 review 21 finding 6. Build variant: contractTests,
// Scala 3, against `core` only (core212 is not tested here).
//
// Independent memberDigest and blockDigest vectors: contracts/candidate-digest-vectors.independent.json,
// written by tests/contracts/tools/candidate_expected.py (mode `digests`, python3 -I -B, standard
// library) from the framing stated in modules/core/src/test/resources/domain/README.md (4E section):
// "sha256:" over IdHash.preimage(tag, "v1", IDs sorted ascending under unsigned UTF-8 and
// distinct), tag scholarchain.candidate-block-members over a block's member subject IDs and
// scholarchain.match-candidate-blocks over a candidate's block IDs. The file is never regenerated
// to match core. A failure is a disagreement: core (domain-engineer) or the script (test-engineer).
class CandidateDigestContractSpec extends AnyFunSuite {

  private val doc = ujson.read(resourceText("contracts/candidate-digest-vectors.independent.json"))
  private val vectors = doc("vectors").arr.toVector

  private def ids(v: ujson.Value, key: String): Vector[String] = v(key).arr.toVector.map(_.str)

  test("the vector file holds both kinds, with unsorted and repeated inputs") {
    assertResult(6)(vectors.count(_("kind").str == "memberDigest"))
    assertResult(3)(vectors.count(_("kind").str == "blockDigest"))
    assert(vectors.exists(v => ids(v, "input") != ids(v, "sortedDistinct")))
  }

  test("each recorded preimage hashes to the recorded digest (JDK SHA-256, written here)") {
    vectors.foreach { v =>
      val pre = v("preimageHex").str.grouped(2).map(Integer.parseInt(_, 16).toByte).toArray
      val hex =
        MessageDigest.getInstance("SHA-256").digest(pre).map(b => f"${b & 0xff}%02x").mkString
      assertResult(v("digest").str, v("name").str)("sha256:" + hex)
      // The preimage is the README framing over the sorted, distinct IDs.
      val framed = (Vector(v("tag").str, "v1") ++ ids(v, "sortedDistinct")).map { s =>
        val b = s.getBytes(StandardCharsets.UTF_8); s"${b.length}:$s,"
      }.mkString
      assertResult(framed.getBytes(StandardCharsets.UTF_8).toVector, v("name").str)(pre.toVector)
    }
  }

  test("core CandidateDigest.blockMembers equals every independent memberDigest") {
    vectors.filter(_("kind").str == "memberDigest").foreach { v =>
      assertResult(Right(v("digest").str), v("name").str)(
        CandidateDigest.blockMembers(ids(v, "input"))
      )
    }
  }

  test("core CandidateDigest.candidateBlocks equals every independent blockDigest") {
    vectors.filter(_("kind").str == "blockDigest").foreach { v =>
      val blockIds = ids(v, "input").map(s => CandidateBlockId.parse(s).toOption.get)
      assertResult(Right(v("digest").str), v("name").str)(CandidateDigest.candidateBlocks(blockIds))
    }
  }

  test("core's streaming Builder gives the same digest over the sorted, distinct IDs") {
    vectors.foreach { v =>
      val b =
        if (v("kind").str == "memberDigest") CandidateDigest.blockMembersBuilder()
        else CandidateDigest.candidateBlocksBuilder()
      ids(v, "sortedDistinct").foreach(id => assert(b.add(id).isRight, v("name").str))
      assertResult(v("digest").str, v("name").str)(b.result)
      assertResult(ids(v, "sortedDistinct").size.toLong)(b.count)
    }
  }

  test("the Builder refuses an ID out of order, and a repeated one") {
    val v = vectors.find(_("name").str == "members-case-order").get
    val sorted = ids(v, "sortedDistinct")
    val b = CandidateDigest.blockMembersBuilder()
    assert(b.add(sorted(1)).isRight)
    assert(b.add(sorted(0)).isLeft, "out of order")
    assert(b.add(sorted(1)).isLeft, "repeated")
  }

  test(
    "a block's memberDigest and a candidate's blockDigest use these framings, not each other's"
  ) {
    val members = vectors.find(_("name").str == "members-two-works").get
    val asBlocks = CandidateDigest.candidateBlocksBuilder()
    ids(members, "sortedDistinct").foreach(asBlocks.add)
    assert(asBlocks.result != members("digest").str, "the tags separate the two digests")
  }
}
