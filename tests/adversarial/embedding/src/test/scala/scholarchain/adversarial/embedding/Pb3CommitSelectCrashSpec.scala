package scholarchain.adversarial.embedding

import java.io.{ByteArrayOutputStream, IOException}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}
import java.time.Instant
import java.util.concurrent.TimeUnit

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.RunId
import scholarchain.storage.embedding._

import Emb._

// Work order P8-T3 part A (PB3). Claims attacked: modules/storage/EMBEDDING-LOCAL.md "Generations,
// selection, and already current" and record 036 (generation-completeness invariant): selection
// requires a candidate whose persisted contents match its intended membership; recovery must not
// merge leftover chunks into a generation that can later be selected; the prior selection is
// preserved when recovery or validation fails; unrelated indexes stay unchanged.
//
// Reproduction: generation A (fingerprint fa) is selected for researcher-profile-v1 with {R1, R2}.
// A child JVM runs fingerprint fb over {R1, R2, R3}; its injected EventClock halts the JVM the
// first time it is called after fb's live.json exists. In the current code the first clock call
// after `store.commit` is the `generation-validated` event, which is appended before
// `store.select`, so the halt lands between the commit and the selection swap. The parent then
// restarts from persisted state with fresh ingestion, store and queue instances.
//
// The claims below assert the CORRECT behaviour. The tests "later fb rebuild with {R1, R2}" and
// "later fb run with {R1} only" are expected to FAIL on the code at the time of writing: the
// leftover R3, never served and absent from the later input, is merged and served. They stay in
// place as evidence (owner of the repair: storage-engineer).

/** Shared synthetic fixture of the PB3 reproduction. Nothing here calls AWS, a network or a model.
  */
object Pb3 {
  val X: LogicalIndex = LogicalIndex.ResearcherProfile

  /** The unrelated index: selected once in the setup, given the same input in every later run. */
  val U: LogicalIndex = LogicalIndex.PaperAbstract

  val fa: EmbeddingFingerprint = Emb.fp(modelId = "adv-pb3-model-a")
  val fb: EmbeddingFingerprint = Emb.fp(modelId = "adv-pb3-model-b")

  val SetupRun: Int = 0xb301
  val CrashRun: Int = 0xb302

  val Marker: String = "P8T3-PB3-HALT-AFTER-COMMIT-BEFORE-SELECT"
  val NotHalted: String = "P8T3-PB3-CHILD-NOT-HALTED"

  def textOf(n: Int): String = s"Synthetic PB3 researcher R$n. Invented text for work order P8-T3."

  def r(run: RunId, n: Int): EmbeddingWorkUnit = Emb.unit(X, s"adv-pb3-r$n", textOf(n), run)

  def p1(run: RunId): EmbeddingWorkUnit =
    Emb.unit(U, "adv-pb3-p1", "Synthetic PB3 unrelated paper P1. Invented text.", run)

  def providers(x: EmbeddingProvider): Map[LogicalIndex, EmbeddingProvider] =
    Map(X -> x, U -> Emb.honest(fa))

  /** The interrupted run's input: {R1, R2, R3} for X under fb, and P1 for U under fa. */
  def crashInput(run: RunId): Vector[EmbeddingWorkUnit] =
    Vector(r(run, 1), r(run, 2), r(run, 3), p1(run))

  def liveJsonOfB(dir: Path): Path =
    Emb.generationDir(dir, Emb.gid(X, fb)).resolve("live.json")
}

/** Child JVM of the PB3 reproduction. Args: `<stateDir> <runNumber>`. Halts (no shutdown hooks, no
  * finally) the first time the event clock is read after fb's live.json exists.
  */
object Pb3CrashChildMain {
  def main(args: Array[String]): Unit = {
    val dir = Paths.get(args(0))
    val run = Emb.runId(args(1).toInt)
    val live = Pb3.liveJsonOfB(dir)
    val clock = new EventClock {
      def now(): Instant = {
        if (Files.exists(live)) {
          println(Pb3.Marker)
          System.out.flush()
          Runtime.getRuntime.halt(137)
        }
        Instant.parse("2026-01-01T00:00:00Z")
      }
    }
    val result = Emb
      .ingestion(dir, clock = clock)
      .run(run, Pb3.crashInput(run), Pb3.providers(Emb.honest(Pb3.fb)))
    println(Pb3.NotHalted + " " + result.fold(_.code, _.render))
    System.out.flush()
    System.exit(0)
  }
}

class Pb3CommitSelectCrashSpec extends AnyFunSuite with TempDirs {

  import Pb3._

  private val genA = gid(X, fa)
  private val genB = gid(X, fb)
  private val genU = gid(U, fa)

  private val k1 = key(r(runId(SetupRun), 1))
  private val k2 = key(r(runId(SetupRun), 2))
  private val k3 = key(r(runId(SetupRun), 3))

  // ---- child JVM ----------------------------------------------------------------------------

  private final case class Child(exit: Int, output: String)

  private def runChild(dir: Path, run: Int): Child = {
    val java = Paths.get(System.getProperty("java.home"), "bin", "java").toString
    val cmd = Vector(
      java,
      "-cp",
      ChildProcess.classpath,
      "scholarchain.adversarial.embedding.Pb3CrashChildMain",
      dir.toString,
      run.toString
    )
    val pb = new ProcessBuilder(cmd: _*)
    pb.redirectErrorStream(true)
    val p = pb.start()
    val buf = new ByteArrayOutputStream()
    val in = p.getInputStream
    val drain: Runnable = () =>
      try {
        in.transferTo(buf)
        ()
      } catch { case _: IOException => () }
    val drainer = new Thread(drain, "p8t3-pb3-child-" + p.pid())
    drainer.setDaemon(true)
    def output: String = buf.synchronized(new String(buf.toByteArray, StandardCharsets.UTF_8))
    try {
      p.getOutputStream.close()
      drainer.start()
      if (!p.waitFor(300L, TimeUnit.SECONDS)) {
        p.destroyForcibly()
        p.waitFor(30L, TimeUnit.SECONDS)
        drainer.join(5000L)
        throw new AssertionError("PB3 child did not finish in 300 s; output:\n" + output)
      }
      drainer.join(30000L)
      Child(p.exitValue(), output)
    } finally {
      if (p.isAlive) p.destroyForcibly()
      try in.close()
      catch { case _: IOException => () }
    }
  }

  // ---- observation helpers ------------------------------------------------------------------

  private def selectedJson(dir: Path, i: LogicalIndex): Array[Byte] =
    Files.readAllBytes(dir.resolve("indexes").resolve(i.name).resolve("selected.json"))

  private def liveKeys(dir: Path, g: GenerationId): Set[String] =
    new LocalGenerationStore(dir).live(g).entries.map(_.vectorKey).toSet

  /** Every key a query can return: topK 100 exceeds the live set, so all live entries come back. */
  private def servedKeys(dir: Path, f: EmbeddingFingerprint, probe: String): Set[String] =
    LocalVectorQuery
      .query(dir, X, vec(f.modelId, 8, probe), f, 100)
      .fold(e => throw new AssertionError("query failed: " + e), _.map(_.vectorKey).toSet)

  private def name(k: String): String =
    if (k == k1) "R1" else if (k == k2) "R2" else if (k == k3) "R3" else k

  private def names(ks: Set[String]): String = ks.toVector.map(name).sorted.mkString("{", ", ", "}")

  /** Collects every failed check of one claim, so one failure reports all the evidence. */
  private final class Checks {
    private val failed = Vector.newBuilder[String]
    def apply(ok: Boolean, what: => String): Unit = if (!ok) failed += what
    def done(context: => String): Unit = {
      val f = failed.result()
      assert(f.isEmpty, f.mkString("\n", "\n", "\n") + context)
    }
  }

  /** State after the crash, with the evidence that must stay unchanged. */
  private final case class Crashed(
      dir: Path,
      selectedX: Array[Byte],
      genASnapshot: Map[String, String],
      unrelatedSnapshot: Map[String, String],
      childOutput: String
  )

  private def crashed(tag: String): Crashed = {
    val dir = tempDir(tag)
    val rA = runId(SetupRun)
    val setup = ok(
      ingestion(dir).run(
        rA,
        Vector(r(rA, 1), r(rA, 2), p1(rA)),
        Map(X -> honest(fa), U -> honest(fa))
      )
    )
    assert(setup.success, setup.render)
    val g0 = new LocalGenerationStore(dir)
    assert(g0.selected(X).map(_.generationId) == Some(genA))
    assert(g0.selected(U).map(_.generationId) == Some(genU))
    assert(liveKeys(dir, genA) == Set(k1, k2))
    val selectedX = selectedJson(dir, X)
    val genASnap = snapshot(dir, under = rel(dir, generationDir(dir, genA)))
    val unrelatedSnap = snapshot(dir, under = "indexes/" + U.name)

    val child = runChild(dir, CrashRun)
    assert(
      child.exit == 137 && child.output.contains(Marker),
      s"the child must halt at the first clock call after fb's live.json exists; exit " +
        s"${child.exit}, output:\n${child.output}\nclasspath: ${ChildProcess.classpath}"
    )
    // Precondition: the halt landed after fb's commit and before its selection swap.
    val g1 = new LocalGenerationStore(dir)
    assert(Files.isRegularFile(liveJsonOfB(dir)))
    assert(
      g1.selected(X).map(_.generationId) == Some(genA) &&
        selectedJson(dir, X).sameElements(selectedX),
      "precondition: the halt must land between fb's commit and its selection; selected is now " +
        g1.selected(X)
    )
    assert(servedKeys(dir, fa, textOf(1)) == Set(k1, k2), "A still serves exactly {R1, R2}")
    info(
      "crash state: fb live.json holds " + names(liveKeys(dir, genB)) + ", fb generation " +
        g1.info(genB).map(i => s"selectable=${i.selectable} lastValidation=${i.lastValidation}")
    )
    Crashed(dir, selectedX, genASnap, unrelatedSnap, child.output)
  }

  private def unchangedOutsideX(c: Crashed, checks: Checks): Unit = {
    val d = diff(c.unrelatedSnapshot, snapshot(c.dir, under = "indexes/" + U.name))
    checks(d.isEmpty, "unrelated index " + U.name + " changed: " + d.mkString("; "))
    val g = new LocalGenerationStore(c.dir)
    checks(
      g.selected(U).map(_.generationId) == Some(genU),
      "unrelated index selection moved: " + g.selected(U)
    )
    val a = diff(c.genASnapshot, snapshot(c.dir, under = rel(c.dir, generationDir(c.dir, genA))))
    checks(a.isEmpty, "generation A changed on disk: " + a.mkString("; "))
  }

  // ---- claims -------------------------------------------------------------------------------

  test(
    "PB3 claim (expected to FAIL before the repair): after a crash between fb's commit and its " +
      "selection, a later fb rebuild with input {R1, R2} selects fb with exactly {R1, R2}; the " +
      "leftover R3 is never served"
  ) {
    val c = crashed("pb3-later-r1r2")
    val rC = runId(0xb303)
    val rep =
      ok(ingestion(c.dir).run(rC, Vector(r(rC, 1), r(rC, 2), p1(rC)), providers(honest(fb))))
    val g = new LocalGenerationStore(c.dir)
    val checks = new Checks
    checks(rep.success, "the rebuild did not succeed: exit " + rep.exitCode)
    checks(
      rep.index(X).outcome == CommitOutcome.Selected,
      "outcome " + rep.index(X).outcome.wire + ", expected SELECTED"
    )
    checks(
      g.selected(X).map(_.generationId) == Some(genB),
      "selected " + g.selected(X) + ", expected " + genB
    )
    val live = liveKeys(c.dir, genB)
    checks(
      live == Set(k1, k2),
      "selected fb live set is " + names(live) + ", expected exactly {R1, R2}"
    )
    val served = servedKeys(c.dir, fb, textOf(3))
    checks(
      served == Set(k1, k2),
      "fb query (probe R3's text, topK 100) serves " + names(served) + ", expected exactly " +
        "{R1, R2}; R3 was never served and is not in this run's input"
    )
    checks(
      new LocalGenerationStore(c.dir).verify(genB).ok,
      "fb verify: " + g.verify(genB).problems
    )
    unchangedOutsideX(c, checks)
    checks.done("report:\n" + rep.render)
  }

  test(
    "PB3 claim (expected to FAIL before the repair): after the crash, a later fb run with input " +
      "{R1} only either selects fb with exactly {R1, R2} (R2 carried from the selection) or is " +
      "blocked with A's selection byte-identical; R3 is never served"
  ) {
    val c = crashed("pb3-later-r1")
    val rD = runId(0xb304)
    val rep = ok(ingestion(c.dir).run(rD, Vector(r(rD, 1), p1(rD)), providers(honest(fb))))
    val g = new LocalGenerationStore(c.dir)
    val checks = new Checks
    g.selected(X).map(_.generationId) match {
      case Some(`genB`) =>
        val live = liveKeys(c.dir, genB)
        checks(
          live == Set(k1, k2),
          "fb was selected with live set " + names(live) + ", expected exactly {R1, R2}"
        )
        val served = servedKeys(c.dir, fb, textOf(3))
        checks(
          served == Set(k1, k2),
          "fb query (probe R3's text) serves " + names(served) + ", expected exactly {R1, R2}"
        )
      case Some(`genA`) =>
        checks(!rep.success, "A stayed selected but the run reports success")
        checks(
          selectedJson(c.dir, X).sameElements(c.selectedX),
          "A stayed selected but selected.json changed"
        )
        checks(servedKeys(c.dir, fa, textOf(3)) == Set(k1, k2), "A no longer serves {R1, R2}")
      case other => checks(false, "unexpected selection " + other)
    }
    unchangedOutsideX(c, checks)
    checks.done("report:\n" + rep.render)
  }

  test(
    "PB3 claim: resuming the interrupted run (same run ID, same input) completes the switch " +
      "with exactly its own membership {R1, R2, R3} and embeds nothing again"
  ) {
    val c = crashed("pb3-resume")
    val rB = runId(CrashRun)
    val p = honest(fb)
    val rep = ok(ingestion(c.dir).run(rB, crashInput(rB), providers(p)))
    val g = new LocalGenerationStore(c.dir)
    val checks = new Checks
    checks(rep.success, "the resume did not succeed: exit " + rep.exitCode)
    checks(
      rep.index(X).outcome == CommitOutcome.Selected,
      "outcome " + rep.index(X).outcome.wire + ", expected SELECTED"
    )
    checks(
      g.selected(X) == Some(SelectionPointer(genB, rB.value)),
      "selection " + g.selected(X) + ", expected fb selected by the interrupted run"
    )
    val live = liveKeys(c.dir, genB)
    checks(live == Set(k1, k2, k3), "live set " + names(live) + ", expected {R1, R2, R3}")
    val served = servedKeys(c.dir, fb, textOf(3))
    checks(served == Set(k1, k2, k3), "served " + names(served) + ", expected {R1, R2, R3}")
    checks(p.calls == 0, "the resume re-embedded: " + p.calls + " provider calls")
    checks(g.verify(genB).ok, "fb verify: " + g.verify(genB).problems)
    unchangedOutsideX(c, checks)
    checks.done("report:\n" + rep.render)
  }

  test(
    "PB3 claim: after the crash, a later fb rebuild that carries a new revision R3' of R3 " +
      "selects fb with exactly {R1, R2, R3'}; the leftover revision of R3 is never served"
  ) {
    val c = crashed("pb3-later-r3-new-revision")
    val rE = runId(0xb305)
    val r3new = unit(X, "adv-pb3-r3", "Synthetic PB3 researcher R3, second revision.", rE)
    val k3new = key(r3new)
    assert(k3new != k3)
    val rep = ok(
      ingestion(c.dir).run(rE, Vector(r(rE, 1), r(rE, 2), r3new, p1(rE)), providers(honest(fb)))
    )
    val g = new LocalGenerationStore(c.dir)
    val checks = new Checks
    checks(rep.success, "the rebuild did not succeed: exit " + rep.exitCode)
    checks(
      g.selected(X).map(_.generationId) == Some(genB),
      "selected " + g.selected(X) + ", expected " + genB
    )
    val live = liveKeys(c.dir, genB)
    checks(live == Set(k1, k2, k3new), "live set " + names(live) + ", expected {R1, R2, R3'}")
    val served = servedKeys(c.dir, fb, textOf(3))
    checks(
      served == Set(k1, k2, k3new),
      "served " + names(served) + ", expected {R1, R2, R3'}"
    )
    checks(!served.contains(k3), "the leftover revision of R3 is served")
    unchangedOutsideX(c, checks)
    checks.done("report:\n" + rep.render)
  }

  test(
    "PB3 claim: after the crash, a later fb rebuild that fails validation keeps A selected " +
      "byte-identical, serving exactly {R1, R2}, and never serves R3"
  ) {
    val c = crashed("pb3-later-failure")
    val rF = runId(0xb306)
    val r4 = unit(X, "adv-pb3-r4", "Synthetic PB3 researcher R4, poisoned for the provider.", rF)
    val bad = scripted(fb) { (self, _, texts) =>
      if (texts.contains(r4.text)) Left(EmbeddingFailure.Permanent("p8t3 injected"))
      else Right(self.honest(texts))
    }
    val rep =
      ok(ingestion(c.dir).run(rF, Vector(r(rF, 1), r(rF, 2), r4, p1(rF)), providers(bad)))
    val g = new LocalGenerationStore(c.dir)
    val checks = new Checks
    checks(!rep.success, "the run with a permanent provider failure reports success")
    checks(
      rep.index(X).outcome.isInstanceOf[CommitOutcome.Blocked],
      "outcome " + rep.index(X).outcome.wire + ", expected BLOCKED"
    )
    checks(
      g.selected(X).map(_.generationId) == Some(genA),
      "selected " + g.selected(X) + ", expected A kept"
    )
    checks(selectedJson(c.dir, X).sameElements(c.selectedX), "X selected.json changed")
    val served = servedKeys(c.dir, fa, textOf(3))
    checks(served == Set(k1, k2), "A serves " + names(served) + ", expected {R1, R2}")
    checks(
      LocalVectorQuery.query(c.dir, X, vec(fb.modelId, 8, textOf(3)), fb, 100).isLeft,
      "an fb query was answered although fb is not selected"
    )
    unchangedOutsideX(c, checks)
    checks.done("report:\n" + rep.render)
  }
}
