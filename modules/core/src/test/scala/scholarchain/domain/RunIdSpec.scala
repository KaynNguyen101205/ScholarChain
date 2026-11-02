package scholarchain.domain

import org.scalatest.funsuite.AnyFunSuite

import Fixtures.ok

class RunIdSpec extends AnyFunSuite {

  private final class CountingEntropy(next: () => Array[Byte]) extends EntropySource {
    var calls = 0
    def fill(bytes: Array[Byte]): Unit = {
      calls += 1
      val src = next()
      System.arraycopy(src, 0, bytes, 0, bytes.length)
    }
  }

  private def counter(start: Int): () => Array[Byte] = {
    var n = start
    () => {
      n += 1
      val b = new Array[Byte](16)
      b(15) = n.toByte
      b(14) = (n >> 8).toByte
      b
    }
  }

  test("formatting is pure: the same 16 bytes always give the same RunId") {
    val bytes = Fixtures.bytes("00112233445566778899aabbccddeeff")
    assertResult("run-00112233445566778899aabbccddeeff")(ok(RunId.format(bytes)).value)
    assertResult(ok(RunId.format(bytes)))(ok(RunId.format(bytes.clone())))
  }

  test("formatting needs exactly 16 bytes") {
    assert(RunId.format(new Array[Byte](15)).isLeft)
    assert(RunId.format(new Array[Byte](17)).isLeft)
    assert(RunId.format(new Array[Byte](0)).isLeft)
    assert(RunId.format(null).isLeft)
    assert(RunId.format(new Array[Byte](16)).isRight)
  }

  test("the grammar is run- and 32 lowercase hex characters") {
    assert(RunId.isValid("run-00112233445566778899aabbccddeeff"))
    Vector(
      "",
      "run-",
      "run-0011",
      "run-00112233445566778899AABBCCDDEEFF",
      "run-00112233445566778899aabbccddeefg",
      "run_00112233445566778899aabbccddeeff",
      "Run-00112233445566778899aabbccddeeff",
      "run-00112233445566778899aabbccddeeff0",
      " run-00112233445566778899aabbccddeeff",
      "dblp-run-00112233445566778899aabbccddeeff",
      "run-2026-11-01T00:00:00Z"
    ).foreach(s => assert(!RunId.isValid(s), s))
    assert(!RunId.isValid(null))
  }

  test("the allocator draws entropy exactly once per allocation and formats it") {
    val entropy = new CountingEntropy(() => Fixtures.bytes("00112233445566778899aabbccddeeff"))
    val allocator = new RunIdAllocator(entropy)
    assertResult(0)(entropy.calls)
    val id = allocator.allocate()
    assertResult(1)(entropy.calls)
    assertResult("run-00112233445566778899aabbccddeeff")(id.value)
  }

  test("two allocations with different entropy give different IDs") {
    val allocator = new RunIdAllocator(new CountingEntropy(counter(0)))
    val a = allocator.allocate()
    val b = allocator.allocate()
    assert(a != b)
  }

  test(
    "serialization never allocates: encoding and decoding any number of times leaves the entropy untouched"
  ) {
    val entropy = new CountingEntropy(counter(100))
    val allocator = new RunIdAllocator(entropy)
    val runId = allocator.allocate()
    assertResult(1)(entropy.calls)
    val provenance = ok(
      Provenance.create(
        "synthetic.fixture-producer",
        Samples.prov.sources,
        None,
        runId,
        Some("example-policy-v0"),
        None,
        None,
        None
      )
    )
    val text = Provenance.write(provenance)
    (1 to 200).foreach { _ =>
      assertResult(text)(Provenance.write(ok(Provenance.read(text))))
    }
    assertResult(1)(entropy.calls)
    assert(text.contains("\"runId\":\"" + runId.value + "\""))
    assertResult(runId)(ok(Provenance.read(text)).runId)
  }

  test("a decoded run ID is the one that was written, never a fresh one") {
    val text = Provenance.write(Samples.prov)
    val first = ok(Provenance.read(text)).runId
    val second = ok(Provenance.read(text)).runId
    assertResult(Samples.runId)(first)
    assertResult(first)(second)
  }

  test("the default allocator uses SecureRandom and produces well-formed, distinct IDs") {
    val allocator = new RunIdAllocator()
    val ids = (1 to 1000).map(_ => allocator.allocate().value).toSet
    assertResult(1000)(ids.size)
    assert(ids.forall(RunId.isValid))
  }

  test("a run ID has no timestamp input: the same entropy gives the same ID at any time") {
    val bytes = Fixtures.bytes("ffeeddccbbaa99887766554433221100")
    val before = ok(RunId.format(bytes))
    Thread.sleep(5)
    assertResult(before)(ok(RunId.format(bytes)))
  }

  test("an entropy source that fills the wrong number of bytes cannot produce an invalid ID") {
    val allocator = new RunIdAllocator(new EntropySource {
      def fill(bytes: Array[Byte]): Unit = ()
    })
    assertResult("run-00000000000000000000000000000000")(allocator.allocate().value)
  }
}
