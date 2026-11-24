package scholarchain.adversarial.embedding

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.RunId
import scholarchain.storage.embedding._

import Emb._

// Work order P8-T4 (PB5 independent reproduction), records 047 and 048. Claims attacked:
// modules/storage/EMBEDDING-LOCAL.md "Promotion blockers" item 5 (PB5) and the F1 switch rule in
// "Generations, selection, and already current": a switch to another generation must never serve
// a superseded identity for a chunk carried from the target's committed live set.
//
// Reproduction (all synthetic; no AWS, network or model):
//   1. Run 1 under fingerprint fa: researcher-profile-v1 gets {R1, R2}, R2 with documentType t0.
//      fa is selected.
//   2. Run 2 under fingerprint fb: same R1, and R2 with the SAME text (same content revision) but
//      documentType t1, hence a different vector key. fb is selected and serves R2 under the t1
//      key.
//   3. Run 3 under fa with input {R1} only: R2 is absent from the input, so it is carried from
//      fa's committed live set.
//
// The PB5 test asserts the CORRECT behaviour: the switch back must not restore the obsolete t0
// identity. Either the switch is blocked (fb stays selected, serving R2 under the t1 key, with
// fb's generation and the selection pointer byte-identical), or fa is selected serving R2 under
// the t1 identity. It is expected to FAIL on the code at the time of writing, which compares
// carried chunks by content revision only (EmbeddingIngestion.coverageProblems). It stays in place
// as evidence; owner of the repair: storage-engineer (work order P8-S8).
//
// The PB1 control is separate and must not be conflated with PB5: R2 differs between runs 1 and 2
// only in sourcePointer (a non-key field), so documentType and the vector key are equal. Until
// work order P8-T6 it pinned the PB1 limitation (the carried chunk accepted with the target's
// stored, stale metadata). P8-T6 updates it to the local rule of P8-L2 record 016 section 3: the
// switch back is accepted under the same key and fa's vector file is never rewritten, but the
// carried chunk's served (effective) source-document metadata is reconciled to the selected
// generation's (fb's sourcePointer), with fa's model-specific fields.

/** Shared synthetic fixture of the PB5 reproduction and its PB1 control. */
object Pb5 {
  val X: LogicalIndex = LogicalIndex.ResearcherProfile

  /** The unrelated index: given the same input under fa in every run. */
  val U: LogicalIndex = LogicalIndex.PaperAbstract

  val fa: EmbeddingFingerprint = Emb.fp(modelId = "adv-pb5-model-a")
  val fb: EmbeddingFingerprint = Emb.fp(modelId = "adv-pb5-model-b")

  /** documentType of R2 in run 1 (the default researcher-profile type) and in run 2 (PB5). */
  val T0: String = Emb.documentTypeOf(X)
  val T1: String = "researcher-profile-pb5-alt"

  /** sourcePointer of R2 in run 1 and, for the PB1 control only, in run 2. */
  val PointerRun1: String = "local-adv:adv-pb5-r2"
  val PointerAlt: String = "local-adv:adv-pb5-r2-pb1-alt"

  def textOf(n: Int): String = s"Synthetic PB5 researcher R$n. Invented text for work order P8-T4."

  def r1(run: RunId): EmbeddingWorkUnit = Emb.unit(X, "adv-pb5-r1", textOf(1), run)

  def r2(
      run: RunId,
      documentType: String = T0,
      sourcePointer: String = PointerRun1
  ): EmbeddingWorkUnit =
    Emb.unit(
      X,
      "adv-pb5-r2",
      textOf(2),
      run,
      documentType = Some(documentType),
      sourcePointer = Some(sourcePointer)
    )

  def p1(run: RunId): EmbeddingWorkUnit =
    Emb.unit(U, "adv-pb5-p1", "Synthetic PB5 unrelated paper P1. Invented text.", run)

  def providers(x: EmbeddingProvider): Map[LogicalIndex, EmbeddingProvider] =
    Map(X -> x, U -> Emb.honest(fa))
}

class Pb5CarriedIdentitySpec extends AnyFunSuite with TempDirs {

  import Pb5._

  private val run1 = runId(0xb501)
  private val run2 = runId(0xb502)
  private val run3 = runId(0xb503)

  private val genA = gid(X, fa)
  private val genB = gid(X, fb)

  private val chunk1 = LogicalChunk(X, "adv-pb5-r1", 0)
  private val chunk2 = LogicalChunk(X, "adv-pb5-r2", 0)

  private val k1 = key(r1(run1))
  private val k2t0 = key(r2(run1, documentType = T0))
  private val k2t1 = key(r2(run1, documentType = T1))
  private val k2alt = key(r2(run1, sourcePointer = PointerAlt))

  private def underX: String = "indexes/" + X.name
  private def underU: String = "indexes/" + U.name

  /** State observed after each step of one scenario. */
  private final case class Scenario(
      dir: Path,
      afterStep2: Map[String, String],
      unrelatedAfterStep1: Map[String, String],
      genBAfterStep2: Map[String, String],
      selectedAfterStep2: Map[String, String],
      report3: IngestionReport
  )

  /** Runs steps 1 to 3. `step2R2` is R2 as given to the fb run. */
  private def scenario(tag: String, step2R2: EmbeddingWorkUnit): Scenario = {
    val dir = tempDir(tag)
    val rep1 = ok(
      ingestion(dir).run(run1, Vector(r1(run1), r2(run1), p1(run1)), providers(honest(fa)))
    )
    assert(rep1.success, rep1.render)
    val unrelatedAfterStep1 = snapshot(dir, under = underU)

    val rep2 = ok(
      ingestion(dir).run(run2, Vector(r1(run2), step2R2, p1(run2)), providers(honest(fb)))
    )
    assert(rep2.success, rep2.render)
    assert(rep2.index(X).outcome == CommitOutcome.Selected, rep2.render)
    val afterStep2 = snapshot(dir)
    val genBAfterStep2 = snapshot(dir, under = rel(dir, generationDir(dir, genB)))
    val selectedAfterStep2 = snapshot(dir, under = underX + "/selected.json")

    // Step 3: back to fa with R2 absent from the input, so R2 is a carried chunk.
    val pa = honest(fa)
    val rep3 = ok(ingestion(dir).run(run3, Vector(r1(run3), p1(run3)), providers(pa)))
    assert(pa.calls == 0, "R1 and P1 are stored under fa; nothing needs embedding")
    Scenario(dir, afterStep2, unrelatedAfterStep1, genBAfterStep2, selectedAfterStep2, rep3)
  }

  /** The served state of X: selected generation, live entries and each live vector's metadata. */
  private final case class Served(
      selected: Option[GenerationId],
      keys: Set[String],
      keyOf: Map[LogicalChunk, String],
      documentTypeOf: Map[String, Option[String]],
      sourcePointerOf: Map[String, Option[String]],
      vectors: Map[String, StoredVector]
  ) {
    def render: String =
      "selected=" + selected.map(_.value).getOrElse("none") + "\n" +
        keyOf.toVector
          .sortBy(_._1)
          .map { case (c, k) =>
            "  " + c + " -> " + k + " documentType=" + documentTypeOf
              .get(k)
              .flatten
              .getOrElse("<none>") + " sourcePointer=" + sourcePointerOf
              .get(k)
              .flatten
              .getOrElse("<none>")
          }
          .mkString("\n")
  }

  private def served(dir: Path): Served = {
    val g = new LocalGenerationStore(dir)
    val sel = g.selected(X).map(_.generationId)
    val entries = sel.map(s => g.live(s).entries).getOrElse(Vector.empty)
    val vectors =
      entries
        .flatMap(e => sel.flatMap(s => g.readVector(s, e.vectorKey)).map(e.vectorKey -> _))
        .toMap
    Served(
      sel,
      entries.map(_.vectorKey).toSet,
      entries.map(e => e.chunk -> e.vectorKey).toMap,
      vectors.map { case (k, v) => k -> v.metadata.str("documentType") },
      vectors.map { case (k, v) => k -> v.metadata.str("sourcePointer") },
      vectors
    )
  }

  /** Keys returned by the brute-force query path for the selected generation's fingerprint. */
  private def queriedKeys(dir: Path, sel: GenerationId): Map[String, Option[String]] = {
    val f = if (sel == genA) fa else fb
    val hits = LocalVectorQuery
      .query(dir, X, vec(f.modelId, f.dimension, textOf(2)), f, 10)
      .fold(e => throw new AssertionError("query refused: " + e), identity)
    hits.map(h => h.vectorKey -> h.metadata.str("documentType")).toMap
  }

  test("PB5 precondition: the t1 key differs from the t0 key and fb serves R2 under t1") {
    assert(k2t0 != k2t1, "documentType must be part of the vector key")
    assert(k2alt == k2t0, "sourcePointer must not be part of the vector key")
    assert(Set(k1, k2t0, k2t1).size == 3)
    val dir = tempDir("pb5-pre")
    ok(ingestion(dir).run(run1, Vector(r1(run1), r2(run1), p1(run1)), providers(honest(fa))))
    val s1 = served(dir)
    assert(s1.selected == Some(genA))
    assert(s1.keyOf == Map(chunk1 -> k1, chunk2 -> k2t0))
    assert(s1.documentTypeOf == Map(k1 -> Some(T0), k2t0 -> Some(T0)))
    ok(
      ingestion(dir)
        .run(run2, Vector(r1(run2), r2(run2, documentType = T1), p1(run2)), providers(honest(fb)))
    )
    val s2 = served(dir)
    assert(s2.selected == Some(genB))
    assert(s2.keyOf == Map(chunk1 -> k1, chunk2 -> k2t1))
    assert(s2.documentTypeOf == Map(k1 -> Some(T0), k2t1 -> Some(T1)))
    // Same text, same content revision, under both identities.
    assert(s2.vectors(k2t1).contentRevision == s1.vectors(k2t0).contentRevision)
    assert(s2.vectors(k2t1).contentRevision == revisionOf(textOf(2)))
  }

  test(
    "PB5: switching back to fa with R2 carried must not restore R2's obsolete t0 key or documentType"
  ) {
    val sc = scenario("pb5", r2(run2, documentType = T1))
    val s = served(sc.dir)
    val outcome = sc.report3.index(X).outcome
    withClue(
      "observed after step 3: outcome=" + outcome.wire + "\n" + s.render + "\n" +
        "expected R2 -> " + k2t1 + " documentType=" + T1 + "; obsolete t0 key " + k2t0 + "\n"
    ) {
      assert(s.selected == Some(genA) || s.selected == Some(genB))
      // The served identity of every chunk (exact keys, not counts).
      assert(s.keyOf == Map(chunk1 -> k1, chunk2 -> k2t1))
      assert(s.keys == Set(k1, k2t1))
      assert(!s.keys.contains(k2t0), "the obsolete t0 key of R2 must not be served")
      // Metadata of the served R2 vector: every field derived from the key.
      val v2 = s.vectors(k2t1)
      assert(v2.vectorKey == k2t1)
      assert(v2.chunk == chunk2)
      assert(s.documentTypeOf(k2t1) == Some(T1))
      assert(v2.metadata.str("logicalIndex") == Some(X.name))
      assert(v2.metadata.str("logicalDocumentId") == Some(chunk2.logicalDocumentId))
      assert(v2.metadata.values.get("chunkOrdinal") == Some(MetadataValue.Num(0L)))
      assert(v2.metadata.str("contentRevision") == Some(revisionOf(textOf(2))))
      assert(v2.contentRevision == revisionOf(textOf(2)))
      assert(s.documentTypeOf(k1) == Some(T0))
      // The query path serves the same identities.
      assert(queriedKeys(sc.dir, s.selected.get) == Map(k1 -> Some(T0), k2t1 -> Some(T1)))
      if (s.selected == Some(genB)) {
        // Blocked branch: nothing about the served generation or the pointer changed.
        assert(outcome.isInstanceOf[CommitOutcome.Blocked])
        assert(
          diff(sc.selectedAfterStep2, snapshot(sc.dir, under = underX + "/selected.json")).isEmpty
        )
      } else {
        assert(outcome == CommitOutcome.Selected)
        assert(v2.fingerprintId == fa.id)
      }
    }
  }

  test("PB5 invariants: unrelated index byte-identical, fb untouched, nothing deleted") {
    val sc = scenario("pb5-inv", r2(run2, documentType = T1))
    val u = diff(sc.unrelatedAfterStep1, snapshot(sc.dir, under = underU))
    assert(u.isEmpty, "unrelated index changed:\n" + u.mkString("\n"))
    val b =
      diff(sc.genBAfterStep2, snapshot(sc.dir, under = rel(sc.dir, generationDir(sc.dir, genB))))
    assert(b.isEmpty, "fb's generation changed:\n" + b.mkString("\n"))
    val after = snapshot(sc.dir)
    val gone = sc.afterStep2.keySet.diff(after.keySet).toVector.sorted
    assert(gone.isEmpty, "files deleted by step 3:\n" + gone.mkString("\n"))
    assert(Files.isDirectory(generationDir(sc.dir, genA)))
    assert(Files.isDirectory(generationDir(sc.dir, genB)))
    val g = new LocalGenerationStore(sc.dir)
    assert(g.generations(X).map(_.id).toSet == Set(genA, genB))
    // Both R2 vectors stay on disk in their own generations.
    assert(Files.isRegularFile(g.vectorPath(genA, k2t0)))
    assert(Files.isRegularFile(g.vectorPath(genB, k2t1)))
  }

  test(
    "PB1 control (not PB5): a non-key sourcePointer change keeps the key; the carried chunk is " +
      "reconciled to fb's selected sourcePointer with fa's key, vector file and model fields " +
      "(P8-L2 record 016 s3)"
  ) {
    val sc = scenario("pb1-control", r2(run2, sourcePointer = PointerAlt))
    // Between steps 1 and 2 only sourcePointer changed: same documentType, same key.
    val g = new LocalGenerationStore(sc.dir)
    assert(g.readVector(genB, k2t0).flatMap(_.metadata.str("sourcePointer")) == Some(PointerAlt))
    assert(g.readVector(genB, k2t0).flatMap(_.metadata.str("documentType")) == Some(T0))
    val s = served(sc.dir)
    val outcome = sc.report3.index(X).outcome
    withClue("observed after step 3: outcome=" + outcome.wire + "\n" + s.render + "\n") {
      // Documented PB1 behaviour: same identity, so the switch back is accepted and fa is selected.
      assert(outcome == CommitOutcome.Selected)
      assert(s.selected == Some(genA))
      assert(s.keyOf == Map(chunk1 -> k1, chunk2 -> k2t0))
      assert(s.keys == Set(k1, k2t0))
      assert(s.documentTypeOf == Map(k1 -> Some(T0), k2t0 -> Some(T0)))
      // fa's vector file for R2 is never rewritten: its own (file) metadata keeps the run-1
      // pointer. `served` reads the vector files, not the effective metadata.
      assert(s.sourcePointerOf(k2t0) == Some(PointerRun1))
      assert(s.vectors(k2t0).fingerprintId == fa.id)
      assert(queriedKeys(sc.dir, genA) == Map(k1 -> Some(T0), k2t0 -> Some(T0)))
      // Record 016 s3: the served (effective) metadata of the carried chunk is reconciled to the
      // selected generation's source-document metadata (fb's step-2 pointer), with fa's
      // model-specific fields.
      val hit = LocalVectorQuery
        .query(sc.dir, X, vec(fa.modelId, fa.dimension, textOf(2)), fa, 10)
        .fold(e => throw new AssertionError("query refused: " + e), identity)
        .find(_.vectorKey == k2t0)
      assert(hit.map(_.chunk) == Some(chunk2))
      assert(hit.flatMap(_.metadata.str("sourcePointer")) == Some(PointerAlt))
      assert(hit.flatMap(_.metadata.str("documentType")) == Some(T0))
      assert(hit.flatMap(_.metadata.str("modelId")) == Some(fa.modelId))
      assert(hit.flatMap(_.metadata.str("fingerprintId")) == Some(fa.id))
    }
    val u = diff(sc.unrelatedAfterStep1, snapshot(sc.dir, under = underU))
    assert(u.isEmpty, "unrelated index changed:\n" + u.mkString("\n"))
    val b =
      diff(sc.genBAfterStep2, snapshot(sc.dir, under = rel(sc.dir, generationDir(sc.dir, genB))))
    assert(b.isEmpty, "fb's generation changed:\n" + b.mkString("\n"))
    val gone = sc.afterStep2.keySet.diff(snapshot(sc.dir).keySet).toVector.sorted
    assert(gone.isEmpty, "files deleted by step 3:\n" + gone.mkString("\n"))
  }
}
