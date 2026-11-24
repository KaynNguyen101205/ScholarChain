package scholarchain.adversarial.storage

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.s3.*

import AdversarialStorageSupport.*

// Adversarial ordinary-S3 publication tests. Expectations come from modules/storage/STORAGE.md,
// section "Ordinary S3" (publication protocol, the case table, the reader rule) and from the
// record 003 row for S3 conditional writes. Owner of any production defect these expose:
// storage-engineer.
class S3PublicationAdversarialSpec extends AnyFunSuite {

  private final class Env {
    val time: Timing = timing()
    val faults = new FaultInjector
    val backend = new InMemoryObjectStore(faults)
    val port = new RecordingObjects(backend)
    def publisher(): S3RunPublisher = new S3RunPublisher(port, zones, time.retrier)
    def reader(): S3RunReader = new S3RunReader(port, zones)
    def keys: Vector[String] = backend.snapshot.map(_._1.key)
  }

  private val run = runId("s3")

  private def artifactKey(p: RunPlan, i: Int): ObjectRef =
    ref(p.artifacts(i).id.zone, p.relativeKeyOf(p.artifacts(i)))

  test(
    "the same immutable key with different content is Rejected and the published run keeps its bytes"
  ) {
    val env = new Env()
    val original = twoArtifactPlan(run)
    assert(env.publisher().publish(original).published)
    val before = env.backend.snapshot

    val changed = twoArtifactPlan(run, works = "{\"w\":1}\n{\"w\":99}\n")
    val report = env.publisher().publish(changed)
    assert(!report.published)
    assert(isRejected(report.artifacts.head.outcome), report.artifacts)
    assert(report.manifest.isEmpty && report.completion.isEmpty)
    assert(env.backend.snapshot == before)

    val opened = ok(env.reader().open(run))
    assert(
      env.reader().read(opened, original.artifacts.head.id) == Right(
        original.artifacts.head.content
      )
    )
  }

  test(
    "a widened replay under a published run ID conflicts on the manifest and changes nothing visible"
  ) {
    val env = new Env()
    val original = twoArtifactPlan(run)
    assert(env.publisher().publish(original).published)
    val manifestBefore = env.backend.snapshot.find(_._1 == manifestRef(run)).get._2

    val extra = artifact(LogicalZone.Curated, "extra", "{\"x\":1}\n")
    val widened = plan(run, original.artifacts :+ extra)
    val report = env.publisher().publish(widened)
    assert(!report.published)
    assert(report.manifest.exists(m => isRejected(m.outcome)), report.manifest)
    assert(report.completion.isEmpty)
    assert(env.backend.snapshot.find(_._1 == manifestRef(run)).get._2 == manifestBefore)
    val opened = ok(env.reader().open(run))
    assert(opened.manifest.artifacts.size == 2)
    assert(env.reader().read(opened, extra.id).isLeft)
  }

  test("an invalid plan writes nothing and every artifact is Rejected") {
    val env = new Env()
    val good = artifact(LogicalZone.Curated, "works", "{\"w\":1}\n")
    val twice = plan(run, Vector(good, good.copy(content = ByteContent.utf8("{\"w\":2}\n"))))
    val selfRef = {
      val draft = plan(run, Vector(good))
      plan(run, Vector(good.copy(evidenceRefs = Vector(draft.evidenceRefTo(good.id).get))))
    }
    val badChecksum = plan(
      run,
      Vector(
        good.copy(evidenceRefs = Vector(EvidenceRef(LogicalZone.Graph, "x/y", "sha256:nothex")))
      )
    )
    Vector(twice, selfRef, badChecksum, plan(run, Vector.empty)).foreach { p =>
      val report = env.publisher().publish(p)
      assert(!report.published)
      assert(report.artifacts.forall(r => isRejected(r.outcome) && r.attempts == 0))
      assert(report.manifest.isEmpty && report.completion.isEmpty)
    }
    assert(env.backend.putCallCount == 0)
    assert(env.keys.isEmpty)
  }

  test("checksum-mismatched evidence stops publication before the manifest") {
    val env = new Env()
    val earlierRun = runId("s3-earlier")
    val earlier = plan(earlierRun, Vector(artifact(LogicalZone.Curated, "works", "{\"w\":1}\n")))
    assert(env.publisher().publish(earlier).published)
    val pinned = earlier.evidenceRefTo(earlier.artifacts.head.id).get
    val wrongPin = pinned.copy(contentChecksum = ContentHash.ofText("not the bytes"))
    val citing =
      plan(run, Vector(artifact(LogicalZone.Graph, "edges", "{\"e\":1}\n", Vector(wrongPin))))
    val report = env.publisher().publish(citing)
    assert(!report.published)
    assert(report.manifest.isEmpty && report.completion.isEmpty)
    assert(!env.keys.contains(manifestRef(run).key))
    assert(!env.keys.contains(completionRef(run).key))
    assert(env.reader().open(run).isLeft)

    // The correct pin publishes.
    val good = plan(
      runId("s3-good"),
      Vector(artifact(LogicalZone.Graph, "edges", "{\"e\":1}\n", Vector(pinned)))
    )
    assert(env.publisher().publish(good).published)
  }

  test("missing evidence stops publication before the manifest") {
    val env = new Env()
    val absent =
      EvidenceRef(LogicalZone.Curated, "works/schema=x/run=y/part-0.jsonl", ContentHash.ofText("w"))
    val citing =
      plan(run, Vector(artifact(LogicalZone.Graph, "edges", "{\"e\":1}\n", Vector(absent))))
    val report = env.publisher().publish(citing)
    assert(!report.published)
    assert(report.manifest.isEmpty && report.completion.isEmpty)
    assert(env.keys.forall(k => !k.contains("/runs/run=")))
  }

  test("an artifact whose stored bytes differ at read-back stops publication before the manifest") {
    val env = new Env()
    val p = twoArtifactPlan(run)
    val target = artifactKey(p, 1)
    var corrupted = false
    env.port.beforeGet = r =>
      if (r == target && !corrupted) {
        corrupted = true
        env.backend.replaceOutOfBand(r, ByteContent.utf8("corrupted"))
      }
    val report = env.publisher().publish(p)
    assert(corrupted)
    assert(!report.published)
    assert(report.manifest.isEmpty && report.completion.isEmpty)
    assert(env.reader().open(run).isLeft)
  }

  test(
    "the completion pointer is written last, after every artifact and evidence object was read back"
  ) {
    val env = new Env()
    val p = twoArtifactPlan(run)
    assert(env.publisher().publish(p).published)
    val calls = env.port.calls.toVector
    def index(op: String, key: String) = calls.indexWhere(_ == (op -> key))
    def lastIndex(op: String, key: String) = calls.lastIndexWhere(_ == (op -> key))
    val pointerPut = index("put", completionRef(run).key)
    val manifestPut = index("put", manifestRef(run).key)
    assert(pointerPut >= 0 && manifestPut >= 0 && manifestPut < pointerPut)
    assert(calls.drop(pointerPut + 1).forall(_._1 != "put"), calls.drop(pointerPut))
    p.artifacts.indices.foreach { i =>
      val key = artifactKey(p, i).key
      val put = index("put", key)
      val readBack = lastIndex("get", key)
      assert(put >= 0 && readBack > put && readBack < manifestPut, (key, calls))
    }
    // Every artifact is written before any read-back starts.
    val lastArtifactPut = p.artifacts.indices.map(i => index("put", artifactKey(p, i).key)).max
    val firstGet = calls.indexWhere(_._1 == "get")
    assert(lastArtifactPut < firstGet)
    assert(env.backend.persistOrder.last == completionRef(run))
  }

  test(
    "a crash after any number of persists leaves no consumable run, and a fresh publisher completes it"
  ) {
    val clean = new Env()
    assert(clean.publisher().publish(twoArtifactPlan(run)).published)
    val total = clean.faults.persisted
    assert(total == 4)
    (0 until total).foreach { n =>
      val env = new Env()
      env.faults.crashAfterPersists(n)
      assertThrows[SimulatedCrash](env.publisher().publish(twoArtifactPlan(run)))
      assert(env.faults.persisted == n)
      assert(env.reader().open(run).isLeft, n)
      assert(!env.keys.contains(completionRef(run).key), n)
      env.faults.clear()
      val recovery = env.publisher().publish(twoArtifactPlan(run))
      assert(recovery.published, (n, recovery.state))
      assert(
        recovery.counts.created == total - n && recovery.counts.unchanged == n,
        (n, recovery.counts)
      )
      assert(env.backend.snapshot == clean.backend.snapshot)
    }
  }

  test(
    "the reader refuses a run without a completion pointer, or with a pointer that does not match"
  ) {
    val env = new Env()
    val p = twoArtifactPlan(run)
    assert(env.reader().open(run).isLeft)
    env.faults.inject("s3.put", Fault.Crash)(_.endsWith("_COMPLETE.json"))
    assertThrows[SimulatedCrash](env.publisher().publish(p))
    assert(env.keys.contains(manifestRef(run).key))
    assert(env.reader().open(run).isLeft)
    env.faults.clear()
    assert(env.publisher().publish(p).published)
    val opened = ok(env.reader().open(run))

    // A pointer copied under another run ID is refused.
    val otherRun = runId("s3-other")
    val pointerBytes = env.backend.snapshot.find(_._1 == completionRef(run)).get._2
    env.backend.replaceOutOfBand(completionRef(otherRun), pointerBytes)
    assert(env.reader().open(otherRun).isLeft)

    // A manifest changed after publication no longer matches the pointer's checksum.
    val manifestBytes = env.backend.snapshot.find(_._1 == manifestRef(run)).get._2
    val text = manifestBytes.decodeUtf8.toOption.get
    env.backend.replaceOutOfBand(
      manifestRef(run),
      ByteContent.utf8(text.replace("adv-snapshot-v1", "adv-snapshot-v2"))
    )
    assert(env.reader().open(run).isLeft)
    env.backend.replaceOutOfBand(manifestRef(run), manifestBytes)
    assert(env.reader().open(run).isRight)

    // An artifact changed or deleted after publication is refused on read.
    val first = p.artifacts.head
    env.backend.replaceOutOfBand(artifactKey(p, 0), ByteContent.utf8("tampered"))
    assert(env.reader().read(opened, first.id).isLeft)
    env.backend.deleteOutOfBand(artifactKey(p, 0))
    assert(env.reader().read(opened, first.id).isLeft)

    // A pointer that is not JSON is refused.
    env.backend.replaceOutOfBand(completionRef(run), ByteContent.utf8("not json"))
    assert(env.reader().open(run).isLeft)
  }

  test("a lost acknowledgement on the completion pointer resolves as Unchanged with one retry") {
    val env = new Env()
    env.faults.inject("s3.put", Fault.LoseAcknowledgement)(_.endsWith("_COMPLETE.json"))
    val report = env.publisher().publish(twoArtifactPlan(run))
    assert(report.published)
    val pointer = report.completion.get
    assert(pointer.outcome == ItemOutcome.Unchanged && pointer.attempts == 2, pointer)
    assert(report.counts == WriteCounts(3, 1, 0, 1, 0), report.counts)
    assert(env.backend.persistOrder.count(_ == completionRef(run)) == 1)
    assert(env.reader().open(run).isRight)
  }

  test("supporting works resolve only through the published run") {
    val env = new Env()
    val a = researcher("s3-a")
    val b = researcher("s3-b")
    val (x, y) = ordered(a, b)
    val w = window(2020, 2022)
    val edgeId = ok(StableIds.coauthorEdgeId(x, y, w, PolicyRevision))
    val set = ok(SupportingWorks.create(edgeId, Vector(work(1), work(2))))
    val text = SupportingWorks.write(set) + "\n"
    val p = plan(
      run,
      Vector(artifact(LogicalZone.Graph, "coauthor-supporting-works/window=2020-2022", text))
    )
    assert(env.publisher().publish(p).published)
    val opened = ok(env.reader().open(run))
    val id = p.artifacts.head.id
    assert(env.reader().read(opened, id).map(_.decodeUtf8) == Right(Right(text)))
    // A pointer into an artifact the run does not hold is refused.
    val other = artifactId(LogicalZone.Graph, "coauthor-supporting-works/window=2019-2021")
    assert(env.reader().read(opened, other).isLeft)
    assert(ArtifactId.fromPointer("scholarchain-artifact://nowhere/x").isLeft)
    assert(ArtifactId.fromPointer("s3://bucket/key").isLeft)
  }
}
