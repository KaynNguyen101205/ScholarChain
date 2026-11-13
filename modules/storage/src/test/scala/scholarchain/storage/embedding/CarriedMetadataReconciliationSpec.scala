package scholarchain.storage.embedding

// Work order P8-S11 (P8-L2 continuation, record 015 "CARRIED METADATA"): module tests of the
// carried-metadata authority rule and its reconciliation, one test per frozen row of record 016
// section 4 (CM-1 .. CM-5, D1) plus the rejection kinds, the field classes, PB3 coverage of the
// reconciled record and an interrupted reconciling switch. Synthetic units and the storage-local
// fake provider only.
//
// Work order P8-S12 (record 023 s2 and s3, after review P8-CR11 finding F1): the provenance
// `policyVersion`, `modelVersion` and `promptVersion` join `producer`, `sources`, `sourcesPointer`
// and `runId` as one source-document producer claim; `textHash` stays identity. Rows CM-6, CM-6b
// and CM-6c, the modelVersion-only and promptVersion-only differences, a selected textHash that is
// not the content revision, and the commit-time defence in depth.

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import java.time.Instant

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{Provenance, RunId, SourceRef, SourceType, TimeWindow}

import EmbeddingTestSupport._
import LogicalIndex._
import MetadataFieldClasses._

class CarriedMetadataReconciliationSpec extends AnyFunSuite {

  private val X = ResearcherProfile
  private val U = PaperAbstract
  private val fpA = fingerprint("fake-p8s11-a")
  private val fpB = fingerprint("fake-p8s11-b", modelVersion = "2")
  private val genA = GenerationId(X, fpA.id)
  private val genB = GenerationId(X, fpB.id)

  private val R1 = unit(X, "researcher:S11-R1", "Synthetic P8-S11 researcher R1.")
  private val R2 = unit(X, "researcher:S11-R2", "Synthetic P8-S11 researcher R2.")
  private val R3 = unit(X, "researcher:S11-R3", "Synthetic P8-S11 researcher R3, new text.")
  private val P0 = "synthetic-fixture:s11-r2-p0"
  private val P1 = "synthetic-fixture:s11-r2-p1"
  private def r2(sp: String): EmbeddingWorkUnit = R2.copy(sourcePointer = sp)
  private val c2 = R2.logicalChunk
  private val k2 = right(R2.vectorKey)

  private val U1 = unit(U, "work:S11-U1", "Synthetic P8-S11 unrelated work U1.")
  private val U2 = unit(U, "work:S11-U2", "Synthetic P8-S11 unrelated work U2.")

  private val Unreconcilable = CommitOutcome.BlockCode.CarriedMetadataUnreconcilable

  // ---- helpers -------------------------------------------------------------------------------

  private final case class Step(report: IngestionReport, xCalls: Int, uCalls: Int)

  private def run(
      dir: Path,
      n: Int,
      fp: EmbeddingFingerprint,
      units: Vector[EmbeddingWorkUnit],
      clock: EventClock = EventClock.system
  ): Step = {
    val px = new FakeProvider(fp)
    val pu = new FakeProvider(fpA)
    val rep =
      right(new EmbeddingIngestion(dir, clock = clock).run(runId(n), units, Map(X -> px, U -> pu)))
    Step(rep, px.calls, pu.calls)
  }

  private def only(m: VectorMetadata, keys: Set[String]): Map[String, MetadataValue] =
    m.values.filter { case (k, _) => keys(k) }

  private def modelFields(fp: EmbeddingFingerprint): Map[String, MetadataValue] = Map(
    "modelId" -> MetadataValue.Str(fp.modelId),
    "modelVersion" -> MetadataValue.Str(fp.modelVersion),
    "fingerprintId" -> MetadataValue.Str(fp.id),
    "renderPolicyVersion" -> MetadataValue.Str(RenderPolicy),
    "chunkPolicyVersion" -> MetadataValue.Str(ChunkPolicy)
  )

  private def selectedOf(dir: Path, i: LogicalIndex = X): Option[GenerationId] =
    new LocalGenerationStore(dir).selected(i).map(_.generationId)

  /** R2 as the query of X's selected generation serves it. */
  private def servedR2(dir: Path): Option[QueryHit] = selectedOf(dir).flatMap { g =>
    val fp = if (g == genA) fpA else fpB
    right(LocalVectorQuery.query(dir, X, FakeProvider.vector(fp, R2.text, 8), fp, 10))
      .find(_.chunk == c2)
  }

  /** The live entry and effective vector of R2 in `g`. */
  private def effR2(dir: Path, g: GenerationId): (LiveEntry, StoredVector) = {
    val store = new LocalGenerationStore(dir)
    val e = store.live(g).byChunk(c2)
    e -> store.readLive(g, e).getOrElse(throw new AssertionError("R2 unreadable in " + g))
  }

  private def genPrefix(g: GenerationId): String =
    "indexes/" + g.logicalIndex.name + "/generations/" + g.fingerprintId + "/"

  private def outsidePerRun(dir: Path): Map[String, Vector[Byte]] =
    snapshot(dir, Vector("")).filterNot { case (k, _) =>
      k.startsWith("events/") || k.startsWith("runs/")
    }

  private def changed(
      before: Map[String, Vector[Byte]],
      after: Map[String, Vector[Byte]]
  ): (Set[String], Set[String], Set[String]) = (
    after.keySet -- before.keySet,
    before.keySet -- after.keySet,
    before.keySet.intersect(after.keySet).filter(k => before(k) != after(k))
  )

  private def eventTypes(dir: Path, n: Int): Vector[String] =
    LocalEventLog.read(dir, runId(n).value)._1.map(_("eventType").str)

  private def blockedCode(o: CommitOutcome): Option[String] = o match {
    case b: CommitOutcome.Blocked => Some(b.code)
    case _                        => None
  }

  private def vectorBytes(dir: Path, g: GenerationId, k: String): Vector[Byte] =
    Files.readAllBytes(new LocalGenerationStore(dir).vectorPath(g, k)).toVector

  /** Rewrites the metadata record of R2 in `g` so that it no longer hashes to its reference. */
  private def forgeRecordOfR2(dir: Path, g: GenerationId, from: String, to: String): Unit = {
    val store = new LocalGenerationStore(dir)
    val ref = store.live(g).byChunk(c2).metadataRecord.getOrElse(fail("R2 has no record in " + g))
    val path = right(store.metadataRecordPath(g, ref))
    val text = new String(Files.readAllBytes(path), StandardCharsets.UTF_8)
    assert(text.contains(from))
    Files.write(path, text.replace(from, to).getBytes(StandardCharsets.UTF_8))
    assert(store.readMetadataRecord(g, ref).isLeft)
  }

  // ---- field classes and comparison --------------------------------------------------------

  test("field classes partition the metadata schema and the core Provenance fields") {
    val schema = VectorMetadataSchema.fields.map(_.key).toSet
    val classes = Vector(IdentityKeys, SourceDocumentKeys, ModelSpecificKeys, RunAuditKeys)
    assert(classes.reduce(_ ++ _) == schema)
    assert(classes.map(_.size).sum == schema.size)
    // The keys forUnit writes are exactly the schema keys (optional lists present here).
    val m = VectorMetadataSchema.forUnit(
      R2.copy(researcherIds = Vector(researcher("x")), communityIds = Vector("c")),
      fpA,
      fpA.id,
      LocalTextPointer.forRevision(R2.contentRevision),
      runId(1).value
    )
    assert(m.values.keySet.subsetOf(schema))
    val provenanceFields = ujson.read(Provenance.write(R2.provenance)).obj.keySet.toSet -
      "schemaVersion"
    // Record 023 s2: textHash is identity; the other seven fields are one producer claim.
    val pClasses = Vector(IdentityProvenance, SourceDocumentProvenance)
    assert(pClasses.reduce(_ ++ _) == provenanceFields)
    assert(pClasses.map(_.size).sum == provenanceFields.size)
    assert(IdentityProvenance == Set("textHash"))
    assert(ProvenanceVersionFields == Set("policyVersion", "modelVersion", "promptVersion"))
    assert(ProvenanceVersionFields.subsetOf(SourceDocumentProvenance))
    assert(
      UncomparedProvenance == Set("runId") && UncomparedProvenance.subsetOf(
        SourceDocumentProvenance
      )
    )
    assert(ProvenanceVersionFields.intersect(UncomparedProvenance).isEmpty)
  }

  test(
    "sourceDocumentDigest ignores identity, model and run fields and the provenance runId, and " +
      "sees each source field and each provenance version"
  ) {
    def meta(u: EmbeddingWorkUnit, fp: EmbeddingFingerprint, run: Int): VectorMetadata =
      VectorMetadataSchema.forUnit(
        u,
        fp,
        fp.id,
        LocalTextPointer.forRevision(u.contentRevision),
        runId(run).value
      )
    def d(u: EmbeddingWorkUnit, fp: EmbeddingFingerprint = fpA, run: Int = 1): String =
      MetadataComparison.sourceDocumentDigest(meta(u, fp, run), u.provenance)
    val base = d(R2)
    assert(d(R2, fpB, 2) == base, "model and run fields must not count")
    val otherRunProvenance = right(
      Provenance.create(
        R2.provenance.producer,
        R2.provenance.sources,
        R2.provenance.sourcesPointer,
        runId(77),
        R2.provenance.policyVersion,
        R2.provenance.modelVersion,
        R2.provenance.promptVersion,
        Some(R2.contentRevision)
      )
    )
    assert(d(R2.copy(provenance = otherRunProvenance)) == base, "textHash, runId")
    def versions(policy: Option[String], model: Option[String], prompt: Option[String]) =
      R2.copy(provenance =
        right(
          Provenance.create(
            R2.provenance.producer,
            R2.provenance.sources,
            R2.provenance.sourcesPointer,
            R2.provenance.runId,
            policy,
            model,
            prompt,
            None
          )
        )
      )
    val src = right(SourceRef.create(SourceType.ScholarchainDerived, "s11-alt", "alt"))
    def prov(producer: String, sources: Vector[SourceRef], pointer: Option[String]) =
      right(
        Provenance.create(
          producer,
          sources,
          pointer,
          R2.provenance.runId,
          Some(RenderPolicy),
          None,
          None,
          None
        )
      )
    val variants = Vector(
      r2(P1),
      R2.copy(researcherIds = Vector(researcher("s11"))),
      R2.copy(communityIds = Vector("s11-community")),
      R2.copy(workIds = Vector(work("s11"))),
      R2.copy(topicIds = Vector(topic("s11"))),
      R2.copy(institutionIds = Vector(institution("s11"))),
      R2.copy(timeWindow = Some(right(TimeWindow.create(2001, 2002)))),
      R2.copy(timeWindow = None),
      R2.copy(provenance = prov("other-producer", R2.provenance.sources, None)),
      R2.copy(provenance = prov(R2.provenance.producer, Vector(src), None)),
      R2.copy(provenance = prov(R2.provenance.producer, R2.provenance.sources, Some("ptr"))),
      versions(Some("other-policy"), None, None),
      versions(Some(RenderPolicy), Some("m-9"), None),
      versions(Some(RenderPolicy), None, Some("prompt-9"))
    )
    variants.foreach(v => assert(d(v) != base, v.toString))
    assert(variants.map(d(_)).distinct.size == variants.size)
  }

  // ---- CM-1 ----------------------------------------------------------------------------------

  test("CM-1: update in A, switch to B, back to A with R2 carried serves p1, metadataUpdated 0") {
    withState { dir =>
      run(dir, 1, fpA, Vector(R1, r2(P0)))
      val s2 = run(dir, 2, fpA, Vector(R1, r2(P1)))
      assert(s2.xCalls == 0 && s2.report.index(X).counts.metadataUpdated == 1)
      val aServed2 = servedR2(dir).map(_.metadata)
      val aBytes = vectorBytes(dir, genA, k2)
      val s3 = run(dir, 3, fpB, Vector(R1, r2(P1)))
      assert(s3.report.index(X).outcome == CommitOutcome.Selected)
      val s4 = run(dir, 4, fpA, Vector(R1))
      val x = s4.report.index(X)
      assert(x.outcome == CommitOutcome.Selected, s4.report.render)
      assert(s4.xCalls == 0 && x.counts.embeddingCalls == 0 && x.counts.vectorsWritten == 0)
      assert(x.counts.metadataUpdated == 0)
      assert(s4.report.exitCode == 0)
      assert(!eventTypes(dir, 4).contains("carried-metadata-reconciled"))
      val h = servedR2(dir)
      assert(h.map(_.vectorKey) == Some(k2))
      assert(h.flatMap(_.metadata.str("sourcePointer")) == Some(P1))
      assert(h.map(_.metadata) == aServed2, "A's own step-2 record")
      assert(vectorBytes(dir, genA, k2) == aBytes)
    }
  }

  // ---- CM-2 ----------------------------------------------------------------------------------

  /** CM-2 steps 1-3: A {R1, R2 p0}; B {R1, R2 p0}; B {R1, R2 p1} (PB1 update in B, 0 calls). */
  private def cm2Steps1to3(dir: Path, withU: Boolean = false): Unit = {
    val u = if (withU) Vector(U1) else Vector.empty
    assert(run(dir, 1, fpA, Vector(R1, r2(P0)) ++ u).report.success)
    assert(run(dir, 2, fpB, Vector(R1, r2(P0)) ++ u).report.success)
    val s3 = run(dir, 3, fpB, Vector(R1, r2(P1)) ++ u)
    assert(s3.xCalls == 0 && s3.report.index(X).outcome == CommitOutcome.LiveSetUpdated)
    assert(s3.report.index(X).counts.metadataUpdated == 1)
    assert(servedR2(dir).flatMap(_.metadata.str("sourcePointer")) == Some(P1))
  }

  test(
    "CM-2: update while B selected, then back to A with R2 carried: SELECTED, calls 0, R2 serves " +
      "B's source fields with A's identity and model fields, runId = run 4, metadataUpdated 1"
  ) {
    withState { dir =>
      cm2Steps1to3(dir)
      val (aEntry, aEff) = effR2(dir, genA)
      val (_, bEff) = effR2(dir, genB)
      assert(aEff.metadata.str("sourcePointer") == Some(P0) && aEntry.metadataRecord.isEmpty)
      val aBytes = vectorBytes(dir, genA, k2)
      val before = outsidePerRun(dir)
      val bGen = snapshot(dir, Vector(genPrefix(genB)))

      val s4 = run(dir, 4, fpA, Vector(R1))
      val x = s4.report.index(X)
      assert(x.outcome == CommitOutcome.Selected, s4.report.render)
      assert(selectedOf(dir) == Some(genA))
      assert(s4.xCalls == 0 && x.counts.embeddingCalls == 0 && x.counts.vectorsWritten == 0)
      assert(x.counts.metadataUpdated == 1 && x.counts.selectedGenerationChanged == 1)
      assert(x.counts.alreadyCurrent == 0 && x.counts.reusedVectors == 1, "R1 reused in A")
      assert(s4.report.overall.metadataUpdated == 1)
      assert(s4.report.exitCode == 0)
      val types = eventTypes(dir, 4)
      assert(types.count(_ == "carried-metadata-reconciled") == 1)
      assert(!types.contains("metadata-updated"), "R1 is not a metadata-only update")
      assert(types.indexOf("generation-validated") < types.indexOf("carried-metadata-reconciled"))

      // Served: exactly the composition of record 016 s3.
      val h = servedR2(dir).getOrElse(fail("R2 not served"))
      assert(h.vectorKey == k2)
      val expected = only(aEff.metadata, IdentityKeys ++ ModelSpecificKeys) ++
        only(bEff.metadata, SourceDocumentKeys) + ("runId" -> MetadataValue.Str(runId(4).value))
      assert(h.metadata.values == expected)
      assert(h.metadata.str("sourcePointer") == Some(P1))
      assert(only(h.metadata, ModelSpecificKeys) == modelFields(fpA))
      // Effective provenance: B's whole producer claim (record 023 s2). The versions and textHash
      // are equal on both sides here, as reconciliation requires of the versions.
      val (aEntry4, aEff4) = effR2(dir, genA)
      val p = aEff4.provenance
      assert(p == bEff.provenance)
      assert((p.policyVersion, p.modelVersion, p.promptVersion, p.textHash) == {
        val a = aEff.provenance; (a.policyVersion, a.modelVersion, a.promptVersion, a.textHash)
      })
      assert(p.runId == bEff.provenance.runId)
      // Files: A's vector unchanged, B untouched, one new A record, A's live/generation + pointer.
      assert(vectorBytes(dir, genA, k2) == aBytes)
      assert(snapshot(dir, Vector(genPrefix(genB))) == bGen)
      val store = new LocalGenerationStore(dir)
      val ref = aEntry4.metadataRecord.getOrElse(fail("no record"))
      val (created, deleted, modified) = changed(before, outsidePerRun(dir))
      assert(created == Set(rel(dir, right(store.metadataRecordPath(genA, ref)))))
      assert(deleted.isEmpty)
      assert(
        modified == Set(
          genPrefix(genA) + "live.json",
          genPrefix(genA) + "generation.json",
          "indexes/" + X.name + "/selected.json"
        )
      )
      val record = right(store.readMetadataRecord(genA, ref))
      assert(record.fingerprintId == fpA.id && record.vectorKey == k2)
      assert(record.metadata == h.metadata)
      assert(store.verify(genA).ok, store.verify(genA).problems)
    }
  }

  private def rel(dir: Path, p: Path): String = dir.relativize(p).toString.replace('\\', '/')

  test(
    "CM-2 replay and back to B: replay makes 0 calls and changes nothing; B serves p1, 0 updates"
  ) {
    withState { dir =>
      cm2Steps1to3(dir)
      val bServed = servedR2(dir).map(_.metadata)
      val aBytes = vectorBytes(dir, genA, k2)
      run(dir, 4, fpA, Vector(R1))
      val after4 = outsidePerRun(dir)
      val served4 = servedR2(dir).map(_.metadata)
      val replay = run(dir, 4, fpA, Vector(R1))
      assert(replay.xCalls == 0 && replay.report.exitCode == 0)
      assert(outsidePerRun(dir) == after4)
      assert(servedR2(dir).map(_.metadata) == served4)

      val s5 = run(dir, 5, fpB, Vector(R1))
      val x = s5.report.index(X)
      assert(x.outcome == CommitOutcome.Selected && selectedOf(dir) == Some(genB))
      assert(s5.xCalls == 0 && x.counts.metadataUpdated == 0 && s5.report.exitCode == 0)
      assert(!eventTypes(dir, 5).contains("carried-metadata-reconciled"))
      val h = servedR2(dir)
      assert(h.flatMap(_.metadata.str("sourcePointer")) == Some(P1))
      assert(h.map(_.metadata) == bServed, "B's own step-3 record")
      assert(h.map(m => only(m.metadata, ModelSpecificKeys)) == Some(modelFields(fpB)))
      assert(vectorBytes(dir, genA, k2) == aBytes)
    }
  }

  // ---- CM-3 ----------------------------------------------------------------------------------

  test("CM-3: fresh B with R2 at p1 and other source fields; back to A serves B's, calls 0") {
    withState { dir =>
      val rich = r2(P1).copy(
        researcherIds = Vector(researcher("s11-rich")),
        communityIds = Vector("s11-community"),
        timeWindow = Some(right(TimeWindow.create(2003, 2007))),
        provenance = right(
          Provenance.create(
            "p8s11-alt-producer",
            Vector(right(SourceRef.create(SourceType.ScholarchainDerived, "s11-alt", "r2-alt"))),
            Some("s11-sources"),
            runId(0x5110),
            Some(RenderPolicy),
            None,
            None,
            Some(R2.contentRevision)
          )
        )
      )
      assert(right(rich.vectorKey) == k2)
      run(dir, 1, fpA, Vector(R1, r2(P0)))
      run(dir, 2, fpB, Vector(R1, rich))
      val (_, aEff) = effR2(dir, genA)
      val (_, bEff) = effR2(dir, genB)
      val aBytes = vectorBytes(dir, genA, k2)
      val s3 = run(dir, 3, fpA, Vector(R1))
      assert(s3.report.index(X).outcome == CommitOutcome.Selected, s3.report.render)
      assert(s3.xCalls == 0 && s3.report.index(X).counts.metadataUpdated == 1)
      val h = servedR2(dir).getOrElse(fail("R2 not served"))
      assert(only(h.metadata, SourceDocumentKeys) == only(bEff.metadata, SourceDocumentKeys))
      assert(only(h.metadata, ModelSpecificKeys) == modelFields(fpA))
      assert(only(h.metadata, IdentityKeys) == only(aEff.metadata, IdentityKeys))
      val p = effR2(dir, genA)._2.provenance
      assert(p.producer == "p8s11-alt-producer" && p.sourcesPointer == Some("s11-sources"))
      assert(p.sources == bEff.provenance.sources && p.runId == runId(0x5110))
      // Record 023 s2: the selected provenance is taken whole. A's textHash is absent and B's is
      // the content revision (identity), so the served claim is B's, textHash included.
      assert(aEff.provenance.textHash.isEmpty)
      assert(bEff.provenance.textHash == Some(R2.contentRevision))
      assert(p == bEff.provenance, "B's producer claim whole")
      assert(vectorBytes(dir, genA, k2) == aBytes)
    }
  }

  // ---- CM-4 and the other rejection kinds -----------------------------------------------------

  /** Asserts a pre-check rejection of run `n` under `fp`: blocked unreconcilable, 0 calls, previous
    * selection kept, nothing created, the target unchanged except its `generation.json`.
    */
  private def assertUnreconcilable(
      dir: Path,
      n: Int,
      fp: EmbeddingFingerprint,
      units: Vector[EmbeddingWorkUnit],
      selectedBefore: GenerationId,
      why: String
  ): Step = {
    val target = GenerationId(X, fp.id)
    val store = new LocalGenerationStore(dir)
    val before = outsidePerRun(dir)
    val targetInfo = store.info(target)
    val s = run(dir, n, fp, units)
    val x = s.report.index(X)
    assert(blockedCode(x.outcome) == Some(Unreconcilable), s.report.render)
    assert(x.outcome.problems.nonEmpty && x.outcome.problems.forall(_.startsWith(Unreconcilable)))
    assert(x.outcome.problems.exists(_.contains(why)), x.outcome.problems)
    assert(s.xCalls == 0 && x.counts.embeddingCalls == 0 && x.counts.vectorsWritten == 0)
    assert(x.counts.metadataUpdated == 0 && x.counts.selectedGenerationChanged == 0)
    assert(x.counts.generationsCreated == 0)
    assert(s.report.exitCode == ExitCodes.CompletedWithRejections)
    assert(selectedOf(dir) == Some(selectedBefore))
    val (created, deleted, modified) = changed(before, outsidePerRun(dir))
    assert(created.isEmpty && deleted.isEmpty, (created, deleted))
    assert(modified.subsetOf(Set(genPrefix(target) + "generation.json")), modified)
    assert(
      store.info(target).map(_.copy(lastValidation = None)) == targetInfo.map(
        _.copy(lastValidation = None)
      )
    )
    assert(store.info(target).flatMap(_.lastValidation).exists(!_.passed))
    assert(new ManifestQueue(dir, runId(n).value).items(X).isEmpty, "no queue item")
    val types = eventTypes(dir, n)
    assert(types.contains("switch-blocked-before-embedding"))
    assert(!types.contains("batch-sent") && !types.contains("carried-metadata-reconciled"))
    s
  }

  test(
    "CM-4: B's R2 record altered; back to A (with a new unit that needs embedding) is BLOCKED " +
      "carried-metadata-unreconcilable before any provider call; B stays selected"
  ) {
    withState { dir =>
      cm2Steps1to3(dir)
      forgeRecordOfR2(dir, genB, P1, P1 + "-forged")
      val aR2 = vectorBytes(dir, genA, k2)
      assertUnreconcilable(dir, 4, fpA, Vector(R1, R3), genB, "the selected generation")
      assert(vectorBytes(dir, genA, k2) == aR2)
      assert(!Files.exists(new LocalGenerationStore(dir).vectorPath(genA, right(R3.vectorKey))))
      assert(countFiles(dir.resolve("documents"), ".txt") == 2, "R3's text was not stored")
      // Recovery: pass R2 in the input, so it is not carried; the switch then proceeds (PB1).
      val ok = run(dir, 5, fpA, Vector(R1, r2(P1), R3))
      assert(ok.report.index(X).outcome == CommitOutcome.Selected, ok.report.render)
      assert(servedR2(dir).flatMap(_.metadata.str("sourcePointer")) == Some(P1))
    }
  }

  test("unreconcilable: the selected generation's R2 vector file is missing (no record)") {
    withState { dir =>
      run(dir, 1, fpA, Vector(R1, r2(P0)))
      run(dir, 2, fpB, Vector(R1, r2(P1)))
      Files.delete(new LocalGenerationStore(dir).vectorPath(genB, k2))
      assertUnreconcilable(dir, 3, fpA, Vector(R1), genB, "is missing")
    }
  }

  test("unreconcilable: the target's own effective record of R2 is altered") {
    withState { dir =>
      run(dir, 1, fpA, Vector(R1, r2(P0)))
      run(dir, 2, fpA, Vector(R1, r2(P1)))
      run(dir, 3, fpB, Vector(R1, r2(P1)))
      forgeRecordOfR2(dir, genA, P1, P1 + "-forged")
      assertUnreconcilable(dir, 4, fpA, Vector(R1), genB, "the target generation")
    }
  }

  test("unreconcilable: the composed record exceeds the filterable metadata limit") {
    withState { dir =>
      // The target's model ID is long; the selected generation's is short and its R2 carries
      // researcher IDs up to the 2 KB filterable limit, so each record fits but their composition
      // (the target's model fields with the selected source fields) does not.
      val fpLong = fingerprint("fake-p8s11-long-" + "m" * 150)
      val fpShort = fingerprint("fake-p8s11-s")
      val gLong = GenerationId(X, fpLong.id)
      def withIds(n: Int): EmbeddingWorkUnit =
        r2(P1).copy(researcherIds = Vector.tabulate(n)(i => researcher("s11-big-" + i)))
      def filterable(u: EmbeddingWorkUnit, fp: EmbeddingFingerprint): Int =
        VectorMetadataSchema
          .sizes(
            VectorMetadataSchema.forUnit(
              u,
              fp,
              fp.id,
              LocalTextPointer.forRevision(u.contentRevision),
              runId(9).value
            )
          )
          ._2
      val limit = S3VectorsReferenceLimits.MaxFilterableMetadataBytes
      val n =
        Iterator.from(1).takeWhile(i => filterable(withIds(i), fpShort) <= limit).toVector.last
      val big = withIds(n)
      assert(filterable(big, fpShort) <= limit && filterable(big, fpLong) > limit)
      assert(filterable(r2(P0), fpLong) <= limit)
      run(dir, 1, fpLong, Vector(R1, r2(P0)))
      val s2 = run(dir, 2, fpShort, Vector(R1, big))
      assert(s2.report.index(X).outcome == CommitOutcome.Selected, s2.report.render)
      val gShort = GenerationId(X, fpShort.id)
      assertUnreconcilable(dir, 3, fpLong, Vector(R1), gShort, "metadata-oversize")
      assert(new LocalGenerationStore(dir).live(gLong).byChunk(c2).metadataRecord.isEmpty)
    }
  }

  // ---- PB5 precedence and PB3 coverage --------------------------------------------------------

  test(
    "PB5 precedence: another vector key is still incomplete-relative-to-selected, not reconciled"
  ) {
    withState { dir =>
      run(dir, 1, fpA, Vector(R1, r2(P0)))
      val t1 = r2(P1).copy(documentType = "researcher-profile-s11-alt")
      run(dir, 2, fpB, Vector(R1, t1))
      val s3 = run(dir, 3, fpA, Vector(R1))
      assert(
        blockedCode(s3.report.index(X).outcome) ==
          Some(CommitOutcome.BlockCode.IncompleteRelativeToSelected)
      )
      assert(s3.xCalls == 0 && selectedOf(dir) == Some(genB))
    }
  }

  test("PB3: the reconciled record reference is in A's manifest; altering it makes select refuse") {
    withState { dir =>
      cm2Steps1to3(dir)
      run(dir, 4, fpA, Vector(R1))
      run(dir, 5, fpB, Vector(R1))
      val store = new LocalGenerationStore(dir)
      val live = store.live(genA)
      val ref = live.byChunk(c2).metadataRecord.getOrElse(fail("no record"))
      val manifest = store.info(genA).flatMap(_.manifest).getOrElse(fail("no manifest"))
      assert(manifest.committedByRunId == runId(4).value)
      assert(manifest.membershipDigest == GenerationManifest.membershipDigest(X, live.entries))
      val withoutRef =
        live.entries.map(e => if (e.chunk == c2) e.copy(metadataRecord = None) else e)
      assert(manifest.membershipDigest != GenerationManifest.membershipDigest(X, withoutRef))
      forgeRecordOfR2(dir, genA, P1, P1 + "-forged")
      val refused = store.select(genA, runId(6).value)
      assert(refused.isLeft && refused.swap.toOption.exists(_.startsWith("manifest-mismatch")))
      assert(!store.verify(genA).ok)
      assert(selectedOf(dir) == Some(genB))
      assert(right(store.metadataRecordPath(genA, ref)).toFile.isFile)
    }
  }

  test("interrupted reconciling switch: a resume of run 4 selects A serving p1, 0 calls") {
    withState { dir =>
      cm2Steps1to3(dir)
      val store = new LocalGenerationStore(dir)
      val aLive = Files.readAllBytes(dir.resolve(genPrefix(genA) + "live.json")).toVector
      final class Crash extends Error("simulated process death between commit and select")
      final class AfterLiveWrite extends EventClock {
        var fired = false
        def now(): Instant = {
          val live = dir.resolve(genPrefix(genA) + "live.json")
          if (!fired && Files.readAllBytes(live).toVector != aLive) {
            fired = true
            throw new Crash
          }
          Instant.parse("2026-01-01T00:00:00Z")
        }
      }
      val clock = new AfterLiveWrite
      intercept[Crash](run(dir, 4, fpA, Vector(R1), clock))
      assert(clock.fired && selectedOf(dir) == Some(genB))
      assert(store.live(genA).byChunk(c2).metadataRecord.isDefined, "A committed the record")
      val resumed = run(dir, 4, fpA, Vector(R1))
      val x = resumed.report.index(X)
      assert(x.outcome == CommitOutcome.Selected, resumed.report.render)
      assert(resumed.xCalls == 0 && x.counts.metadataUpdated == 0, "already reconciled")
      assert(selectedOf(dir) == Some(genA))
      assert(servedR2(dir).flatMap(_.metadata.str("sourcePointer")) == Some(P1))
      assert(store.verify(genA).ok)
    }
  }

  // ---- CM-6, CM-6b, CM-6c and the version-only rows (order P8-S12, record 023) ---------------

  private val Ra = runId(0x56a0)
  private val Rb = runId(0x56b0)
  private val VersionsDiffer = "provenance versions differ"

  /** R2 at `sp` whose provenance names producer run `run` and the given versions. Every other
    * provenance field is R2's, and the unit's `renderPolicyVersion` stays the fingerprints'.
    */
  private def r2v(
      sp: String,
      run: RunId,
      policy: Option[String] = Some(RenderPolicy),
      model: Option[String] = None,
      prompt: Option[String] = None
  ): EmbeddingWorkUnit = {
    val p = R2.provenance
    r2(sp).copy(provenance =
      right(
        Provenance.create(p.producer, p.sources, p.sourcesPointer, run, policy, model, prompt, None)
      )
    )
  }

  /** Steps 1-2 of a version row: run1 fpA {R1, a}; run2 fpB {R1, b}. Returns A's live R2 entry and
    * the effective R2 of A and B.
    */
  private def versionSteps(
      dir: Path,
      a: EmbeddingWorkUnit,
      b: EmbeddingWorkUnit
  ): (LiveEntry, StoredVector, StoredVector) = {
    assert(run(dir, 1, fpA, Vector(R1, a)).report.success)
    assert(run(dir, 2, fpB, Vector(R1, b)).report.success)
    assert(selectedOf(dir) == Some(genB))
    val (aEntry, aEff) = effR2(dir, genA)
    val (_, bEff) = effR2(dir, genB)
    assert(aEff.provenance == a.provenance && bEff.provenance == b.provenance)
    (aEntry, aEff, bEff)
  }

  /** A version row whose step 3 (run3 fpA {R1}, R2 carried) must be blocked by the pre-check, with
    * B's own record still served.
    */
  private def versionBlocked(a: EmbeddingWorkUnit, b: EmbeddingWorkUnit): Unit =
    withState { dir =>
      val (aEntry, _, bEff) = versionSteps(dir, a, b)
      val aBytes = vectorBytes(dir, genA, k2)
      assertUnreconcilable(dir, 3, fpA, Vector(R1), genB, VersionsDiffer)
      assert(new LocalGenerationStore(dir).live(genA).byChunk(c2) == aEntry, "A's entry kept")
      assert(vectorBytes(dir, genA, k2) == aBytes)
      assert(!Files.exists(dir.resolve(genPrefix(genA) + "metadata")), "no A metadata record")
      assert(servedR2(dir).map(_.metadata) == Some(bEff.metadata), "B's own metadata served")
      assert(effR2(dir, genB)._2.provenance == bEff.provenance, "B's own provenance served")
    }

  test(
    "CM-6: A {R2 p0, Ra, ctx-v1}, B {R2 p1, Rb, ctx-v2}; back to A with R2 carried is BLOCKED " +
      "carried-metadata-unreconcilable, calls 0, B stays selected, exit 2"
  ) {
    versionBlocked(r2v(P0, Ra, Some("ctx-v1")), r2v(P1, Rb, Some("ctx-v2")))
  }

  test("CM-6b: R2 identical in B except provenance policyVersion: BLOCKED, calls 0, exit 2") {
    val a = r2v(P0, Ra, Some("ctx-v1"))
    val b = r2v(P0, Ra, Some("ctx-v2"))
    assert(a.copy(provenance = b.provenance) == b, "only the provenance differs")
    versionBlocked(a, b)
  }

  test("modelVersion-only provenance difference: BLOCKED unreconcilable, calls 0") {
    val a = r2v(P0, Ra, model = Some("m-1"))
    val b = r2v(P0, Ra, model = Some("m-2"))
    assert(a.copy(provenance = b.provenance) == b)
    versionBlocked(a, b)
  }

  test("promptVersion-only provenance difference: BLOCKED unreconcilable, calls 0") {
    val a = r2v(P0, Ra, prompt = Some("prompt-v1"))
    val b = r2v(P0, Ra, prompt = Some("prompt-v2"))
    assert(a.copy(provenance = b.provenance) == b)
    versionBlocked(a, b)
  }

  test("a provenance version present on one side only: BLOCKED unreconcilable, calls 0") {
    versionBlocked(r2v(P0, Ra), r2v(P0, Ra, prompt = Some("prompt-v1")))
  }

  test(
    "CM-6c: R2 identical in B except provenance runId: back to A is SELECTED, calls 0, " +
      "metadataUpdated 0, A's own record served (run field not compared)"
  ) {
    withState { dir =>
      val (aEntry, aEff, bEff) = versionSteps(dir, r2v(P0, Ra), r2v(P0, Rb))
      assert(aEff.provenance.runId != bEff.provenance.runId)
      val aBytes = vectorBytes(dir, genA, k2)
      val s3 = run(dir, 3, fpA, Vector(R1))
      val x = s3.report.index(X)
      assert(x.outcome == CommitOutcome.Selected, s3.report.render)
      assert(selectedOf(dir) == Some(genA))
      assert(s3.xCalls == 0 && x.counts.embeddingCalls == 0 && x.counts.vectorsWritten == 0)
      assert(x.counts.metadataUpdated == 0 && s3.report.exitCode == 0)
      assert(!eventTypes(dir, 3).contains("carried-metadata-reconciled"))
      val (entry3, eff3) = effR2(dir, genA)
      assert(entry3 == aEntry && entry3.metadataRecord.isEmpty)
      assert(eff3.provenance == aEff.provenance && eff3.provenance.runId == Ra)
      assert(servedR2(dir).map(_.metadata) == Some(aEff.metadata))
      assert(vectorBytes(dir, genA, k2) == aBytes)
    }
  }

  /** Rewrites one provenance field of R2's vector file in `g` (out-of-band state change). */
  private def setVectorProvenanceOfR2(dir: Path, g: GenerationId, field: String, value: String) = {
    val path = new LocalGenerationStore(dir).vectorPath(g, k2)
    val v = ujson.read(Files.readAllBytes(path))
    v("provenance").obj(field) = ujson.Str(value)
    Files.write(path, ujson.write(v).getBytes(StandardCharsets.UTF_8))
  }

  test("unreconcilable: the selected provenance textHash is not the content revision (identity)") {
    withState { dir =>
      run(dir, 1, fpA, Vector(R1, r2(P0)))
      run(dir, 2, fpB, Vector(R1, r2(P1)))
      setVectorProvenanceOfR2(dir, genB, "textHash", "sha256:" + "0" * 64)
      assert(effR2(dir, genB)._2.provenance.textHash == Some("sha256:" + "0" * 64))
      assertUnreconcilable(dir, 3, fpA, Vector(R1), genB, "textHash is not the content revision")
    }
  }

  /** Delegates to `inner` and runs `hook` once, before the first provider call. */
  private final class HookProvider(inner: FakeProvider, hook: () => Unit)
      extends EmbeddingProvider {
    private var fired = false
    def fingerprint: EmbeddingFingerprint = inner.fingerprint
    def maxBatchSize: Int = inner.maxBatchSize
    def embed(texts: Vector[String]): Either[EmbeddingFailure, Vector[Vector[Float]]] = {
      if (!fired) { fired = true; hook() }
      inner.embed(texts)
    }
  }

  test(
    "defence in depth: a version difference that appears after the pre-check is BLOCKED " +
      "carried-metadata-unreconcilable at the commit; B stays selected, A's R2 is not reconciled"
  ) {
    withState { dir =>
      val (aEntry, _, bEff) = versionSteps(dir, r2v(P0, Ra), r2v(P0, Ra))
      assert(bEff.provenance.policyVersion == Some(RenderPolicy))
      // R3 needs a provider call, so the hook runs after the pre-check (which passes: nothing
      // differs) and before the commit. It changes B's R2 provenance policyVersion.
      val inner = new FakeProvider(fpA)
      val px = new HookProvider(
        inner,
        () => setVectorProvenanceOfR2(dir, genB, "policyVersion", "ctx-late")
      )
      val rep = right(new EmbeddingIngestion(dir).run(runId(3), Vector(R1, R3), Map(X -> px)))
      val x = rep.index(X)
      assert(blockedCode(x.outcome) == Some(Unreconcilable), rep.render)
      assert(x.outcome.problems.exists(_.contains(VersionsDiffer)), x.outcome.problems)
      assert(x.outcome.problems.exists(_.contains("ctx-late")), x.outcome.problems)
      assert(inner.calls == 1, "R3 was embedded: the pre-check passed")
      assert(rep.exitCode == ExitCodes.CompletedWithRejections)
      assert(x.counts.metadataUpdated == 0 && x.counts.selectedGenerationChanged == 0)
      assert(selectedOf(dir) == Some(genB))
      val types = eventTypes(dir, 3)
      assert(!types.contains("switch-blocked-before-embedding"), "blocked at the commit")
      assert(
        !types.contains("carried-metadata-reconciled") && !types.contains("generation-validated")
      )
      assert(new LocalGenerationStore(dir).live(genA).byChunk(c2) == aEntry)
      assert(!Files.exists(dir.resolve(genPrefix(genA) + "metadata")), "no A metadata record")
    }
  }

  // ---- CM-5 ----------------------------------------------------------------------------------

  private def unrelated(dir: Path): Map[String, Vector[Byte]] =
    snapshot(dir, Vector("indexes/" + U.name + "/"))

  private def uJson(rep: IngestionReport): ujson.Value =
    rep.toJson("indexes").arr.find(_("logicalIndex").str == U.name).get

  /** The same U input in the same runs without X. */
  private def control(): (Step, Map[String, Vector[Byte]]) = {
    val dir = newStateDir()
    try {
      (1 to 3).foreach(n => run(dir, n, fpA, Vector(U1)))
      val s4 = run(dir, 4, fpA, Vector(U1, U2))
      (s4, unrelated(dir))
    } finally deleteRecursively(dir)
  }

  test(
    "CM-5: another index with input in run 4 is unaffected by the reconciliation and the block"
  ) {
    val (ctl, ctlFiles) = control()
    for (corrupt <- Vector(false, true))
      withState { dir =>
        cm2Steps1to3(dir, withU = true)
        if (corrupt) forgeRecordOfR2(dir, genB, P1, P1 + "-forged")
        val s4 = run(dir, 4, fpA, Vector(R1, U1, U2))
        assert(uJson(s4.report) == uJson(ctl.report), corrupt)
        assert(s4.report.index(U).outcome == CommitOutcome.LiveSetUpdated)
        assert(s4.uCalls == ctl.uCalls && s4.uCalls == 1)
        assert(unrelated(dir) == ctlFiles)
        val x = s4.report.index(X)
        if (corrupt) assert(blockedCode(x.outcome) == Some(Unreconcilable))
        else {
          assert(x.outcome == CommitOutcome.Selected)
          assert(servedR2(dir).flatMap(_.metadata.str("sourcePointer")) == Some(P1))
        }
      }
  }

  // ---- D1 ------------------------------------------------------------------------------------

  test(
    "D1: a partial failure persists R1 v2, blocks incomplete and serves v1; next run reuses v2"
  ) {
    withState { dir =>
      val v1 = unit(X, "researcher:S11-D1", "Synthetic P8-S11 D1 researcher, version one.")
      val v2 = unit(X, "researcher:S11-D1", "Synthetic P8-S11 D1 researcher, version two.")
      val bad = unit(X, "researcher:S11-D1-bad", "Synthetic P8-S11 D1 unembeddable text.")
      def provider() = new FakeProvider(fpA, permanentTexts = Set(bad.text))
      def query(): Vector[(String, String)] =
        right(LocalVectorQuery.query(dir, X, FakeProvider.vector(fpA, v1.text, 8), fpA, 10))
          .map(h => h.vectorKey -> h.contentRevision)
      assert(
        right(new EmbeddingIngestion(dir).run(runId(1), Vector(v1), Map(X -> provider()))).success
      )
      val rep2 =
        right(new EmbeddingIngestion(dir).run(runId(2), Vector(v2, bad), Map(X -> provider())))
      val store = new LocalGenerationStore(dir)
      assert(
        store.readVector(genA, right(v2.vectorKey)).map(_.contentRevision) == Some(
          v2.contentRevision
        )
      )
      assert(blockedCode(rep2.index(X).outcome) == Some(CommitOutcome.BlockCode.Incomplete))
      assert(rep2.exitCode == ExitCodes.CompletedWithRejections)
      assert(query() == Vector(right(v1.vectorKey) -> v1.contentRevision), "v1 still served")
      val p3 = provider()
      val rep3 = right(new EmbeddingIngestion(dir).run(runId(3), Vector(v2), Map(X -> p3)))
      assert(p3.calls == 0 && rep3.index(X).counts.reusedVectors == 1)
      assert(rep3.index(X).outcome == CommitOutcome.LiveSetUpdated && rep3.exitCode == 0)
      assert(query() == Vector(right(v2.vectorKey) -> v2.contentRevision))
    }
  }
}
