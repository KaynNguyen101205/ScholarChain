package scholarchain.adversarial.embedding

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.embedding._

import Emb._

// Work order P8-T1 item 1. Claims attacked (EMBEDDING-LOCAL.md, "Event log" and "Manifest queue"):
//   - "recordedAt is the only time field ... equal input and run ID give byte-identical state";
//   - "units of an index in vector-key order, so input order never changes the result";
//   - restart: a separate process against persisted state embeds nothing already current.
class DeterminismSpec extends AnyFunSuite with TempDirs {

  private val r1 = runId(0x1001)
  private val r2 = runId(0x1002)
  private val f = fp()

  private def ingest(
      dir: java.nio.file.Path,
      units: Vector[EmbeddingWorkUnit],
      run: scholarchain.domain.RunId = r1,
      clock: EventClock = FixedClock
  ): IngestionReport =
    ok(ingestion(dir, clock = clock).run(run, units, all(honest(f))))

  test("claim: equal input and run ID give byte-identical state (fixed clock, two fresh dirs)") {
    val a = tempDir("det-a")
    val b = tempDir("det-b")
    val ra = ingest(a, corpus(r1))
    val rb = ingest(b, corpus(r1))
    assert(ra.success && rb.success)
    assert(ra.render == rb.render)
    val d = diff(snapshot(a), snapshot(b))
    assert(d.isEmpty, d.mkString("\n"))
  }

  test("claim: recordedAt is the only time field (system clock, compare without recordedAt)") {
    val a = tempDir("det-sys-a")
    val b = tempDir("det-sys-b")
    ingest(a, corpus(r1), clock = EventClock.system)
    Thread.sleep(5)
    ingest(b, corpus(r1), clock = EventClock.system)
    val d = diff(snapshot(a, dropTime = true), snapshot(b, dropTime = true))
    assert(d.isEmpty, d.mkString("\n"))
    // Every non-event file is byte-identical even with a live clock.
    val nonEvents = (m: Map[String, String]) => m.filterNot(_._1.startsWith("events/"))
    assert(nonEvents(snapshot(a)) == nonEvents(snapshot(b)))
  }

  test("claim: input order never changes the result (reverse and permuted, byte-identical)") {
    val base = tempDir("order-base")
    val rev = tempDir("order-rev")
    val perm = tempDir("order-perm")
    val units = corpus(r1)
    val permuted = Vector(3, 5, 0, 2, 4, 1).map(units)
    val rBase = ingest(base, units)
    val rRev = ingest(rev, units.reverse)
    val rPerm = ingest(perm, permuted)
    assert(rBase.render == rRev.render)
    assert(rBase.render == rPerm.render)
    val s = snapshot(base)
    assert(diff(s, snapshot(rev)).isEmpty, diff(s, snapshot(rev)).mkString("\n"))
    assert(diff(s, snapshot(perm)).isEmpty, diff(s, snapshot(perm)).mkString("\n"))
  }

  test("claim: no .tmp file survives a completed run (atomic write then move)") {
    val d = tempDir("tmp-left")
    ingest(d, corpus(r1))
    val leftovers = files(d).map(rel(d, _)).filter(_.endsWith(".tmp"))
    assert(leftovers.isEmpty, leftovers.mkString(", "))
  }

  test("claim: a restarted invocation (new instance, new run ID) re-embeds nothing current") {
    val d = tempDir("restart")
    val first = ingest(d, corpus(r1))
    assert(first.overall.embeddingCalls == 5 && first.overall.vectorsWritten == 5)
    val before = snapshot(d, under = "indexes") ++ snapshot(d, under = "documents")
    val p = honest(f)
    val second = ok(ingestion(d).run(r2, corpus(r2), all(p)))
    assert(p.calls == 0)
    assert(second.overall.embeddingCalls == 0)
    assert(second.overall.vectorsWritten == 0)
    assert(second.overall.alreadyCurrent == 5)
    assert(second.overall.duplicateInputs == 1)
    assert(second.success)
    val after = snapshot(d, under = "indexes") ++ snapshot(d, under = "documents")
    assert(diff(before, after).isEmpty, diff(before, after).mkString("\n"))
  }

  test("claim: a separate JVM produces the same persisted state and then re-embeds nothing") {
    val child = tempDir("jvm-child")
    val local = tempDir("jvm-local")
    val c1 = ChildProcess.runIn(child, 0x1001, "adv-model-a", "corpus")
    assert(c1.exit == 0, "child output:\n" + c1.output + "\nclasspath: " + ChildProcess.classpath)
    val j1 = c1.json.getOrElse(fail("no child report:\n" + c1.output))
    assert(j1("exitCode").num == 0)
    ingest(local, corpus(r1), clock = EventClock.system)
    val d = diff(snapshot(child, dropTime = true), snapshot(local, dropTime = true))
    assert(d.isEmpty, d.mkString("\n"))

    val before = snapshot(child, under = "indexes") ++ snapshot(child, under = "documents")
    val c2 = ChildProcess.runIn(child, 0x1002, "adv-model-a", "corpus")
    assert(c2.exit == 0, c2.output)
    val j2 = c2.json.getOrElse(fail("no child report:\n" + c2.output))
    assert(j2("overall")("embeddingCalls").num == 0)
    assert(j2("overall")("vectorsWritten").num == 0)
    assert(j2("overall")("alreadyCurrent").num == 5)
    val after = snapshot(child, under = "indexes") ++ snapshot(child, under = "documents")
    assert(diff(before, after).isEmpty, diff(before, after).mkString("\n"))
  }
}
