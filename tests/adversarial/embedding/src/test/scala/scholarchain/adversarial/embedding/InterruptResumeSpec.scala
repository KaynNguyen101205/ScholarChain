package scholarchain.adversarial.embedding

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.storage.embedding._

import Emb._

// Work order P8-T1 item 7. Claims attacked (EMBEDDING-LOCAL.md, "Manifest queue state machine"):
// a fatal throwable from the provider ends the invocation and leaves IN_PROGRESS items; resume with
// the same run ID and input (any order) requeues stale items with their attempts kept; succeeded
// items are never re-embedded; a different input, bounds or fingerprint under the same run ID is
// refused (run-input-mismatch) before any write; the OS lock is released when the process dies.
class InterruptResumeSpec extends AnyFunSuite with TempDirs {

  private val f = fp()
  private val X = LogicalIndex.ResearcherProfile

  private def interruptOn(call: Int) = scripted(f, maxBatchSize = 1) { (self, c, texts) =>
    if (c == call) throw new InterruptedException("p8t1 injected fatal interruption")
    Right(self.honest(texts))
  }

  private def interrupted(tag: String, run: scholarchain.domain.RunId) = {
    val dir = tempDir(tag)
    val units = manyUnits(X, 5, run)
    val p = interruptOn(3)
    intercept[InterruptedException](ingestion(dir).run(run, units, all(p)))
    (dir, units, p)
  }

  test("claim: a fatal interruption mid-batch leaves SUCCEEDED, IN_PROGRESS and PENDING items") {
    val run = runId(0x7001)
    val (dir, units, p) = interrupted("interrupt", run)
    assert(p.calls == 3)
    val byKey = queueItems(dir, run, X).map(i => i.vectorKey -> i).toMap
    val succeeded = p.sent.take(2).map(t => key(units.find(_.text == t).get))
    val inFlight = key(units.find(_.text == p.sent(2)).get)
    succeeded.foreach { k =>
      assert(byKey(k).state == QueueState.Succeeded)
      assert(byKey(k).attempts == 1)
    }
    assert(byKey(inFlight).state == QueueState.InProgress)
    assert(byKey(inFlight).attempts == 1, "an interrupted attempt is still counted")
    val rest =
      byKey.values.filterNot(i => succeeded.contains(i.vectorKey) || i.vectorKey == inFlight)
    assert(rest.size == 2)
    assert(rest.forall(i => i.state == QueueState.Pending && i.attempts == 0))
    assert(new LocalGenerationStore(dir).selected(X).isEmpty, "nothing selected before completion")
  }

  test("claim: resume with the same run ID (reordered input) never re-embeds a succeeded unit") {
    val run = runId(0x7002)
    val (dir, units, first) = interrupted("resume", run)
    val done = first.sent.take(2)
    val inFlightText = first.sent(2)
    val p = honest(f, maxBatchSize = 1)
    val report = ok(ingestion(dir).run(run, units.reverse, all(p)))
    assert(report.success, report.render)
    assert(p.sent.toSet == units.map(_.text).toSet -- done)
    assert(p.sent.size == 3)
    assert(done.forall(t => !p.sent.contains(t)))
    assert(report.overall.embeddingCalls == 3)
    val byKey = queueItems(dir, run, X).map(i => i.vectorKey -> i).toMap
    assert(byKey.values.forall(_.state == QueueState.Succeeded))
    val inFlight = key(units.find(_.text == inFlightText).get)
    assert(byKey(inFlight).attempts == 2, "attempts are kept across the resume")
    done.foreach(t => assert(byKey(key(units.find(_.text == t).get)).attempts == 1))
    val g = new LocalGenerationStore(dir)
    assert(g.live(g.selected(X).get.generationId).entries.size == 5)

    // Invoking the completed run again embeds nothing.
    val again = honest(f)
    val rerun = ok(ingestion(dir).run(run, units, all(again)))
    assert(again.calls == 0)
    assert(rerun.success)
  }

  test("claim: a different input under the same run ID is refused before any write") {
    val run = runId(0x7003)
    val (dir, units, _) = interrupted("mismatch-input", run)
    val before = snapshot(dir).filterNot(_._1.startsWith("events/"))
    val changedText =
      units.updated(0, unit(X, units(0).logicalDocumentId, "Synthetic changed", run))
    Vector(units.drop(1), units :+ unit(X, "adv-extra", "Synthetic extra", run), changedText)
      .foreach { other =>
        val p = honest(f)
        ingestion(dir).run(run, other, all(p)) match {
          case Left(r) =>
            assert(r.code == "run-input-mismatch", r.toString)
            assert(r.exitCode == 3)
          case Right(rep) => fail("expected run-input-mismatch, got " + rep.render)
        }
        assert(p.calls == 0)
      }
    val after = snapshot(dir).filterNot(_._1.startsWith("events/"))
    assert(diff(before, after).isEmpty, diff(before, after).mkString("\n"))
  }

  test("claim: different bounds or a different fingerprint under the same run ID are refused") {
    val run = runId(0x7004)
    val (dir, units, _) = interrupted("mismatch-other", run)
    val b2 = IngestionBounds.Default.copy(maxAttempts = 4)
    assert(
      ingestion(dir, b2).run(run, units, all(honest(f))).left.toOption.map(_.code) == Some(
        "run-input-mismatch"
      )
    )
    val other = fp(modelId = "adv-model-b")
    assert(
      ingestion(dir).run(run, units, all(honest(other))).left.toOption.map(_.code) == Some(
        "run-input-mismatch"
      )
    )
  }

  test("claim: a re-entrant run on a locked state directory is refused as state-locked") {
    val run = runId(0x7005)
    val inner = runId(0x7006)
    val dir = tempDir("lock")
    var innerResult: Option[Either[IngestionRefusal, IngestionReport]] = None
    val p = scripted(f) { (self, c, texts) =>
      if (c == 1)
        innerResult =
          Some(ingestion(dir).run(inner, manyUnits(X, 1, inner, "inner"), all(honest(f))))
      Right(self.honest(texts))
    }
    val outer = ok(ingestion(dir).run(run, manyUnits(X, 2, run), all(p)))
    assert(outer.success)
    assert(
      innerResult.flatMap(_.left.toOption).map(_.code) == Some("state-locked"),
      innerResult.toString
    )
    assert(innerResult.flatMap(_.left.toOption).map(_.exitCode) == Some(3))
  }

  test("claim: after a hard process kill the lock is released and resume keeps attempts") {
    val dir = tempDir("hard-kill")
    val runNumber = 0x7007
    val run = runId(runNumber)
    val child = ChildProcess.runIn(dir, runNumber, f.modelId, "halt-on-2")
    assert(
      child.exit == 137,
      "child output:\n" + child.output + "\nclasspath: " + ChildProcess.classpath
    )
    assert(child.json.isEmpty, "the child must die inside the provider call")
    val units = manyUnits(X, 4, run)
    val before = queueItems(dir, run, X).map(i => i.vectorKey -> i).toMap
    val inFlight = before.values.filter(_.state == QueueState.InProgress).toVector
    val succeeded = before.values.filter(_.state == QueueState.Succeeded).map(_.vectorKey).toSet
    assert(inFlight.size == 1, before.values.map(i => i.state -> i.attempts).toString)
    assert(succeeded.size == 1)

    val p = honest(f, maxBatchSize = 1)
    val report = ok(ingestion(dir).run(run, units, all(p)))
    assert(report.success, report.render)
    val sentKeys = p.sent.map(t => key(units.find(_.text == t).get)).toSet
    assert(sentKeys.intersect(succeeded).isEmpty, "a succeeded unit was re-embedded")
    assert(sentKeys.size == 3)
    val after = queueItems(dir, run, X).map(i => i.vectorKey -> i).toMap
    assert(after(inFlight.head.vectorKey).attempts == 2)
    assert(after.values.forall(_.state == QueueState.Succeeded))
  }
}
