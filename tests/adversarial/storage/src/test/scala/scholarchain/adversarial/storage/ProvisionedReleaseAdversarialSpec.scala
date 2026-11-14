package scholarchain.adversarial.storage

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.*
import scholarchain.storage.neptune.*
import scholarchain.storage.replay.*
import scholarchain.storage.s3.*
import scholarchain.storage.vectors.*

import AdversarialStorageSupport.*
import GuardedRunFixtures.*

// Work order T6 (Phase 7C, WO-7C-4): independent adversarial tests of provisioned release targets,
// derived from record 041 section 1 (E1-E7 and the test requirements). The module's S9 tests and
// record 042 were deliberately not read.
//
// Every whole-run call goes through GuardedRunCoordinator.execute(entry, stages, token, releaseId)
// with the production GraphStage and VectorStage over fakes. Spies log at method ENTRY:
//   A  coordination (split into ledger puts, ledger updates, TARGETS writes, lock writes),
//   B  stage data writes, P  provisioning (binding object writes and createIndex),
//   C  per-run publication pointer writes, r  reads.
// Provisioning, target loss, recreation and restoration are done test-side on the RAW fakes (or
// the IncarnationVectors layer below the spies), each behind a labelled marker, never observed as
// a production call. LOCAL FIXTURE RESULTS; AWS RESULTS: NOT RUN.
// Owner of any production defect these expose: storage-engineer.
class ProvisionedReleaseAdversarialSpec extends AnyFunSuite {

  private val runA = runId("provisioned-run-a")
  private val names = Map(runA.value -> "<A>")
  private val Rel = AdversarialProvisioning.Release
  private val LedgerCreatePuts = 1 + StoreKind.values.size

  // ---- helpers -------------------------------------------------------------------------------

  private final case class CoordSplit(ledgerPuts: Int, ledgerUpdates: Int, targets: Int, locks: Int)

  private def isLockWrite(c: Call): Boolean =
    c.group == Group.Coordination && c.target.startsWith("LOCK#")

  private def coordSplit(slice: Vector[Call]): CoordSplit = {
    val a = slice.filter(_.group == Group.Coordination)
    val targets = a.filter(_.target.endsWith("| TARGETS"))
    val locks = a.filter(isLockWrite)
    val ledger = a.filter(c => c.target.startsWith("RUN#") && !c.target.endsWith("| TARGETS"))
    assert(targets.size + locks.size + ledger.size == a.size, a)
    CoordSplit(
      ledger.count(_.op == "ddb.putItem"),
      ledger.count(_.op == "ddb.updateItem"),
      targets.size,
      locks.size
    )
  }

  /** The spies' counts, checked against the coordinator's own tally. */
  private def accounting(r: GuardedRunReport, slice: Vector[Call]): Tally = {
    val t = tally(slice)
    assert(t.coordination == r.writes.coordination, ("coordination: spy vs report", t, r.writes))
    assert(t.pointer == r.writes.pointerWrites, ("pointer: spy vs report", t, r.writes))
    t
  }

  /** B = 0, P = 0, C = 0 and no dispatch. */
  private def assertNoDataProvisioningPointer(r: GuardedRunReport, slice: Vector[Call]): Tally = {
    val t = accounting(r, slice)
    assert(t.stageData == 0, slice.filter(_.group == Group.StageData))
    assert(t.provisioning == 0, slice.filter(_.group == Group.Provisioning))
    assert(t.pointer == 0, slice.filter(_.group == Group.Pointer))
    assert(r.writes.stageDispatches == 0, r.writes)
    t
  }

  private def segment(label: String, slice: Vector[Call]): String =
    render(Call(Group.Marker, "mark", label) +: slice, names)

  private def held(b: GuardedBackends, rs: Vector[LoadResource], token: String): Unit =
    rs.foreach(r =>
      assert(b.lockHolder(r) == Some((token, Some(runA.value))), (r, b.lockHolder(r)))
    )

  private def free(b: GuardedBackends, rs: Vector[LoadResource]): Unit =
    rs.foreach(r => assert(b.lockHolder(r) == Some((LoadLocks.Free, None)), (r, b.lockHolder(r))))

  /** One scenario: run A over a graph target and the given vector parts, all provisioned for
    * [[Rel]] by the test-side helper unless `provisioned` says otherwise.
    */
  private final class World(
      parts: Vector[VectorPlanPart] = Vector(
        VectorPlanPart(topicSpec, topicDocs(runA, 0 until 5)),
        VectorPlanPart(profileSpec, profileDocs(runA, 0 until 3))
      ),
      provisioned: Vector[VectorIndexSpec] = Vector(topicSpec, profileSpec)
  ) {
    val b = new GuardedBackends(provisioned)
    val g = new GraphTargetWorld("adv-graph-p", b)
    val a: RunSetup = RunSetup(runA, g, Vector(1, 2), parts)
    private var n = 0
    var lastToken = ""

    def exec(
        label: String,
        stages: Vector[PlannedStageLoader] = a.stages(b),
        release: String = Rel,
        graph: GraphTargetWorld = g
    ): (GuardedRunReport, Vector[Call]) = {
      n += 1
      lastToken = "p-" + n
      val from = b.log.mark(label + " [token " + lastToken + ", release " + release + "]")
      val r = graph.coordinator.execute(a.entry, stages, lastToken, release)
      (r, b.log.since(from))
    }

    def bindingRef(spec: VectorIndexSpec): ObjectRef =
      IndexBinding.ref(zones, VectorBucket, spec.indexName)

    /** A setup marker for a raw, unobserved test-side action. */
    def setup(label: String)(body: => Unit): Unit = {
      b.log.mark("setup (raw, unobserved): " + label)
      body
    }

    /** A fresh run that fails at the DynamoDB stage (a permanent registry put failure injected
      * through the table fake), leaving S3, NEPTUNE and S3_VECTORS VERIFIED, the run FAILED, the
      * recorded run-targets-v2 matching, and the locks held.
      */
    def failAtDynamo(): (GuardedRunReport, Vector[Call]) = {
      b.tableFaults.inject(
        "ddb.put",
        Fault.FailBefore(FailureClass.PermanentValidation),
        times = 100
      )(_.startsWith("ARTIFACT"))
      val res = exec("fresh run, DynamoDB stage fails permanently")
      b.tableFaults.clear()
      val (r, slice) = res
      assert(r.outcome.isInstanceOf[GuardedRunOutcome.NotPublished], r.outcome)
      assert(b.state(runA) == Some(RunState.Failed))
      val st = b.stageStates(runA)
      assert(
        Vector(StoreKind.S3, StoreKind.Neptune, StoreKind.S3Vectors).forall(
          st(_) == StageState.Verified
        ),
        st
      )
      assert(st(StoreKind.DynamoDb) == StageState.Failed, st)
      held(b, a.resources, lastToken)
      assert(tally(slice).provisioning == 0)
      res
    }
  }

  // ---- Case 1: the FINAL target or its binding is invalid ----------------------------------

  /** A break of the final (profile) target, applied raw. `readFailure` marks a Left. `guardFinding`
    * (R8-4) marks a break that only the strict guard can see (the bindings are valid, so TARGETS is
    * pinned and the locks are taken first), with the finding kind expected on the final index.
    */
  private final case class Break(
      label: String,
      readFailure: Boolean,
      indexLoss: Boolean,
      guardFinding: Option[FindingKind] = None
  )(val apply: World => Unit)

  /** R8-4: the guard outcome of a `guardFinding` break, on the final index only, and no getVectors
    * on that index.
    */
  private def checkGuardBreak(br: Break, r: GuardedRunReport, slice: Vector[Call]): Unit = {
    val label = br.label + ": " + r.outcome
    val kind = br.guardFinding.get
    val onFinal = (f: GuardFinding) => f.subject == "index " + profileSpec.indexName
    assert(r.outcome == GuardedRunOutcome.GuardStopped, label)
    r.guard match {
      case Some(PreWriteOutcome.ReadFailed(fs, refusals, _)) =>
        assert(kind == FindingKind.ReadFailure, label)
        assert(fs.nonEmpty && fs.forall(f => f.kind == kind && onFinal(f)), label + " " + fs)
        assert(refusals.isEmpty, label + " " + refusals)
      case Some(PreWriteOutcome.Refused(fs, _)) =>
        assert(kind != FindingKind.ReadFailure, label)
        assert(fs.nonEmpty && fs.forall(f => f.kind == kind && onFinal(f)), label + " " + fs)
      case other => fail(label + ": unexpected guard outcome " + other)
    }
    assert(
      !slice.exists(c => c.op == "vectors.getVectors" && c.target == profileSpec.indexName),
      label + ": getVectors on the final index"
    )
  }

  private def replaceBinding(w: World, bytes: ByteContent): Unit =
    w.b.objects.replaceOutOfBand(w.bindingRef(profileSpec), bytes)

  private def expectedProfile: IndexBindingV2 =
    AdversarialProvisioning.binding(profileSpec, VectorBucket)

  private val breaks: Vector[Break] = Vector(
    Break("final index absent", readFailure = false, indexLoss = true)(w =>
      w.b.incarnations.lose(profileSpec.indexName)
    ),
    Break("final binding absent", readFailure = false, indexLoss = false)(w =>
      w.b.objects.deleteOutOfBand(w.bindingRef(profileSpec))
    ),
    Break("final binding unreadable (Left)", readFailure = true, indexLoss = false)(w =>
      w.b.objectFaults.inject("s3.get", Fault.FailBefore(FailureClass.Transient), times = 1000)(
        _.endsWith(w.bindingRef(profileSpec).key)
      )
    ),
    Break("final binding malformed", readFailure = false, indexLoss = false)(w =>
      replaceBinding(w, ByteContent.utf8("{\"schemaVersion\": \"storage-vector-index-binding-v2\""))
    ),
    Break("final binding wrong digest (same content, non-canonical bytes)", false, false)(w =>
      replaceBinding(w, ByteContent.utf8(CanonicalJson.pretty(expectedProfile.wire) + "\n"))
    ),
    Break("final binding wrong definition", readFailure = false, indexLoss = false)(w =>
      replaceBinding(w, expectedProfile.copy(dimension = 16).bytes)
    ),
    Break("final binding wrong model fingerprint", readFailure = false, indexLoss = false)(w =>
      replaceBinding(
        w,
        expectedProfile.copy(modelFingerprint = AdversarialProvisioning.fingerprint("other")).bytes
      )
    ),
    Break("final binding wrong generation", readFailure = false, indexLoss = false)(w =>
      replaceBinding(
        w,
        expectedProfile
          .copy(generation =
            GenerationRef(profileSpec.kind.logicalName, AdversarialProvisioning.fingerprint("g9"))
          )
          .bytes
      )
    ),
    Break("final binding wrong physical bucket", readFailure = false, indexLoss = false)(w =>
      replaceBinding(w, expectedProfile.copy(bucket = "adv-other-vector-bucket").bytes)
    ),
    Break("final binding wrong physical index", readFailure = false, indexLoss = false)(w =>
      replaceBinding(w, expectedProfile.copy(indexName = "adv-guarded-profile-v9").bytes)
    ),
    Break("final binding wrong release", readFailure = false, indexLoss = false)(w =>
      replaceBinding(w, expectedProfile.copy(releaseId = "adv-release-other").bytes)
    ),
    Break("final binding is a legacy v1 binding", readFailure = false, indexLoss = false)(w =>
      replaceBinding(
        w,
        new VectorLoader(w.b.vectorStore, w.b.objects, zones, VectorBucket, timing().retrier)
          .bindingBytes(profileSpec)
      )
    )
  ) ++
    // R8-4: the final index's getIndex returns a Left, for every supported failure class.
    FailureClass.values.toVector.map(c =>
      Break(
        "final getIndex Left (" + c.wire + ")",
        readFailure = true,
        indexLoss = false,
        guardFinding = Some(FindingKind.ReadFailure)
      )(w =>
        w.b.vectorFaults.inject("vectors.getIndex", Fault.FailBefore(c), times = 1000)(
          _ == profileSpec.indexName
        )
      )
    ) :+
    // R8-4: the final index exists with another definition while its binding is correct.
    Break(
      "final index of another definition",
      readFailure = false,
      indexLoss = false,
      guardFinding = Some(FindingKind.IndexDefinitionIncompatible)
    )(w =>
      w.b.incarnations.recreateEmpty(
        profileSpec.indexName,
        profileSpec.definition.copy(dimension = 16)
      )
    )

  test("Case 1 fresh load: a broken FINAL target or binding gives B=0, P=0, C=0; A by kind") {
    val lines = Vector.newBuilder[String]
    breaks.foreach { br =>
      val w = new World
      w.setup(br.label)(br.apply(w))
      val (r, slice) = w.exec("Case 1 fresh: " + br.label)
      val label = br.label + ": " + r.outcome
      val t = assertNoDataProvisioningPointer(r, slice)
      val split = coordSplit(slice)
      // The earlier (topic) target's binding was read and was valid before the final one.
      val bindingReads = slice.filter(c => c.op == "s3.get" && isBindingKey(c.target))
      assert(bindingReads.headOption.exists(_.target.contains(topicSpec.indexName)), label)
      if (br.indexLoss) {
        // The bindings are valid, so TARGETS is pinned and the locks are taken; the strict guard
        // refuses the absent index as TARGET_UNAVAILABLE.
        assert(r.outcome == GuardedRunOutcome.GuardStopped, label)
        r.guard match {
          case Some(PreWriteOutcome.Refused(fs, _)) =>
            assert(fs.map(_.kind) == Vector(FindingKind.TargetUnavailable), label + fs)
          case other => fail(label + ": expected a refusal, got " + other)
        }
        assert(split == CoordSplit(LedgerCreatePuts, 0, 1, 2 * w.a.resources.size), split)
        held(w.b, w.a.resources, w.lastToken)
      } else if (br.guardFinding.isDefined) {
        // R8-4: the bindings are valid, so TARGETS is pinned and the locks are taken; only the
        // strict guard sees the final index's read failure or incompatible definition.
        checkGuardBreak(br, r, slice)
        assert(split == CoordSplit(LedgerCreatePuts, 0, 1, 2 * w.a.resources.size), split)
        held(w.b, w.a.resources, w.lastToken)
        assert(w.b.state(runA) == Some(RunState.Planned), label)
      } else {
        // Refused (or a read failure) while pinning, before TARGETS and before any lock.
        r.outcome match {
          case GuardedRunOutcome.TargetReadFailed(_) => assert(br.readFailure, label)
          case GuardedRunOutcome.TargetsRefused(_)   => assert(!br.readFailure, label)
          case other                                 => fail(label + ": unexpected " + other)
        }
        assert(split == CoordSplit(LedgerCreatePuts, 0, 0, 0), label + " " + split)
        assert(r.acquire.isEmpty && r.guard.isEmpty, label)
        assert(w.b.state(runA) == Some(RunState.Planned), label)
      }
      lines += "  " + br.label + " -> " + r.outcome + "\n    " + t + "; A split " + split
      if (br.label == "final index absent") lines += segment("TRACE " + br.label, slice)
    }
    info(lines.result().mkString("\n"))
  }

  test("Case 1 FAILED resume with recorded matching v2 targets: a broken FINAL target is refused") {
    val lines = Vector.newBuilder[String]
    breaks.foreach { br =>
      val w = new World
      w.failAtDynamo()
      val recordedToken = w.lastToken
      w.setup(br.label)(br.apply(w))
      val (r, slice) = w.exec("Case 1 FAILED resume: " + br.label)
      val label = br.label + ": " + r.outcome
      val t = assertNoDataProvisioningPointer(r, slice)
      val split = coordSplit(slice)
      // The recorded set matches, so the locks are adopted; then the strict guard stops it.
      assert(r.outcome == GuardedRunOutcome.GuardStopped, label)
      assert(split == CoordSplit(LedgerCreatePuts, 0, 0, w.a.resources.size), label + " " + split)
      assert(
        r.acquire.exists(
          _.locks.forall(_.classification == LockClassification.Adopted(recordedToken))
        ),
        label
      )
      r.guard match {
        case Some(PreWriteOutcome.ReadFailed(fs, _, _)) =>
          assert(br.readFailure, label)
          assert(fs.forall(_.kind == FindingKind.ReadFailure), fs)
        case Some(PreWriteOutcome.Refused(fs, _)) =>
          assert(!br.readFailure, label)
          assert(fs.forall(_.subject.contains(profileSpec.indexName)), label + " " + fs)
          if (br.indexLoss) assert(fs.exists(_.kind == FindingKind.TargetUnavailable), fs)
        case other => fail(label + ": unexpected guard outcome " + other)
      }
      if (br.guardFinding.isDefined) checkGuardBreak(br, r, slice) // R8-4
      assert(r.presence.isEmpty, "verifyPresent ran after a guard stop")
      assert(w.b.state(runA) == Some(RunState.Failed), label)
      held(w.b, w.a.resources, w.lastToken)
      assert(w.b.pointer(runA).isEmpty)
      val kinds = r.guard.toVector.flatMap {
        case PreWriteOutcome.ReadFailed(fs, rs, _) =>
          (fs ++ rs).map(f => f.kind.wire + " " + f.subject)
        case PreWriteOutcome.Refused(fs, _) => fs.map(f => f.kind.wire + " " + f.subject)
        case _                              => Vector.empty
      }
      lines += "  " + br.label + " -> " + r.outcome + ", guard " + r.guard.map(
        _.getClass.getSimpleName
      ) + " " + kinds.mkString("[", "; ", "]") + "\n    " + t +
        "; A split " + split
      if (br.label == "final binding wrong digest (same content, non-canonical bytes)")
        lines += segment("TRACE " + br.label, slice)
    }
    info(lines.result().mkString("\n"))
  }

  test("Case 1 positive control: valid provisioned targets publish fresh and on resume with P=0") {
    val w = new World
    val (r, slice) = w.exec("positive control: fresh")
    assert(r.outcome == GuardedRunOutcome.Published, r.outcome)
    val t = accounting(r, slice)
    assert(t.provisioning == 0 && t.pointer == 1 && t.stageData > 0, t)
    assert(coordSplit(slice).targets == 1)
    assert(r.pins.map(_.indexName).sorted == Vector(profileSpec, topicSpec).map(_.indexName).sorted)
    r.pins.foreach { p =>
      val o = w.b.objects.get(IndexBinding.ref(zones, p.bucket, p.indexName)).toOption.flatten.get
      assert(p.sha256 == o.content.checksum, p)
    }
    free(w.b, w.a.resources)

    val w2 = new World
    w2.failAtDynamo()
    val (r2, slice2) = w2.exec("positive control: FAILED resume")
    assert(r2.outcome == GuardedRunOutcome.Published, r2.outcome)
    assert(tally(slice2).provisioning == 0)
    assert(coordSplit(slice2).targets == 0)
    assert(r2.guard.exists(_.passed))
    // The resume checked the VERIFIED stages' data before the DynamoDB stage was reloaded.
    assert(
      r2.presence.take(3).map(_._1).toSet ==
        Set(StoreKind.S3, StoreKind.Neptune, StoreKind.S3Vectors),
      r2.presence
    )
    assert(w.b.log.all.forall(_.group != Group.Provisioning))
    assert(w2.b.log.all.forall(_.group != Group.Provisioning))
    info(
      segment("positive control: fresh", slice) + "\n" +
        segment("positive control: FAILED resume", slice2)
    )
  }

  // ---- Case 2: target loss at I1, I2, I3 with distinct V0 and V1 ---------------------------

  /** A Case 2 world: the run loads V1 (`topicSpec`); V0 (`topicV0Spec`), a distinct physical index
    * with the same generation and model fingerprint, is provisioned and holds the same documents.
    */
  private def case2World(): World = {
    val docs = topicDocs(runA, 0 until 5)
    val w = new World(
      parts = Vector(VectorPlanPart(topicSpec, docs)),
      provisioned = Vector(topicSpec, topicV0Spec)
    )
    val r = w.b.rawVectorLoader.load(topicV0Spec, docs)
    assert(r.vectors.forall(_.outcome.succeeded), r.vectors)
    assert(
      AdversarialProvisioning.declaration(topicSpec) ==
        AdversarialProvisioning.declaration(topicV0Spec)
    )
    assert(w.bindingRef(topicSpec) != w.bindingRef(topicV0Spec))
    assert(w.b.log.all.isEmpty)
    w
  }

  private val V1 = topicSpec.indexName

  /** After the loss: no PUBLISHED, no pointer attempt, locks held, P = 0 throughout. */
  private def assertLossStopped(w: World, slices: Vector[Vector[Call]]): Unit = {
    assert(w.b.state(runA) == Some(RunState.Failed))
    assert(w.b.pointer(runA).isEmpty)
    assert(slices.forall(s => tally(s).pointer == 0))
    held(w.b, w.a.resources, w.lastToken)
    assert(w.b.log.all.forall(_.group != Group.Provisioning), "a binding write or createIndex")
  }

  /** Resume while the target is still missing: refused before any data write. */
  private def resumeWhileMissing(w: World): (GuardedRunReport, Vector[Call]) = {
    val (r, slice) = w.exec("resume while V1 is missing")
    assert(r.outcome == GuardedRunOutcome.GuardStopped, r.outcome)
    r.guard match {
      case Some(PreWriteOutcome.Refused(fs, _)) =>
        assert(fs.exists(_.kind == FindingKind.TargetUnavailable), fs)
      case other => fail("expected TARGET_UNAVAILABLE, got " + other)
    }
    assertNoDataProvisioningPointer(r, slice)
    assert(w.b.state(runA) == Some(RunState.Failed))
    (r, slice)
  }

  /** A recreated EMPTY V1 passes the strict guard but cannot satisfy the VERIFIED vector stage. */
  private def recreatedEmptyRefused(w: World): (GuardedRunReport, Vector[Call]) = {
    w.setup("recreate an EMPTY V1 with the same definition (new incarnation)")(
      w.b.incarnations.recreateEmpty(V1, topicSpec.definition)
    )
    val (r, slice) = w.exec("resume over the recreated empty V1")
    assert(r.guard.exists(_.passed), r.guard)
    r.outcome match {
      case GuardedRunOutcome.NotPresent(reasons) =>
        assert(reasons.exists(_.startsWith(StoreKind.S3Vectors.wire)), reasons)
      case other => fail("a recreated empty index satisfied a VERIFIED stage: " + other)
    }
    assertNoDataProvisioningPointer(r, slice)
    assert(w.b.state(runA) == Some(RunState.Failed))
    (r, slice)
  }

  /** The documented E3 limit: identical contents restored into a new incarnation pass. */
  private def identicalRestorationPasses(w: World): (GuardedRunReport, Vector[Call]) = {
    w.setup("restore IDENTICAL records into a new V1 incarnation (E3 limit)")(
      w.b.incarnations.restoreIdentical(
        V1,
        topicSpec.definition,
        w.b.vectorStore.vectorsOf(VectorBucket, V1)
      )
    )
    val (r, slice) = w.exec("resume over the identical restoration")
    assert(r.outcome == GuardedRunOutcome.Published, r.outcome)
    assert(tally(slice).provisioning == 0)
    (r, slice)
  }

  /** Switching the resume to V0 (same fingerprint, other physical index) is refused. */
  private def switchToV0Refused(w: World): (GuardedRunReport, Vector[Call]) = {
    val v0Stages = w.a.stages(w.b).map {
      case _: VectorStage =>
        w.a.vectorStage(w.b, Vector(VectorPlanPart(topicV0Spec, topicDocs(runA, 0 until 5))))
      case s => s
    }
    val (r, slice) = w.exec("resume declaring V0 instead of V1", stages = v0Stages)
    r.outcome match {
      case GuardedRunOutcome.TargetsRefused(_) => ()
      case other                               => fail("a resume switched to V0: " + other)
    }
    assertNoDataProvisioningPointer(r, slice)
    assert(coordSplit(slice) == CoordSplit(LedgerCreatePuts, 0, 0, 0))
    (r, slice)
  }

  test("Case 2 I1: V1 lost after earlier stages wrote data, before the vector stage") {
    val w = case2World()
    var fired = false
    w.b.log.onEntry = c =>
      if (
        !fired && c.group == Group.Coordination && c.op == "ddb.updateItem" &&
        c.target.endsWith("| STAGE#" + StoreKind.S3Vectors.wire)
      ) {
        fired = true
        w.b.log += Call(
          Group.Marker,
          "mark",
          "I1: V1 lost (before the vector stage enters LOADING)"
        )
        w.b.incarnations.lose(V1)
      }
    val (r1, s1) = w.exec("I1 run")
    w.b.log.onEntry = _ => ()
    assert(fired)
    val lossAt = s1.indexWhere(c => c.group == Group.Marker)
    assert(s1.take(lossAt).count(_.group == Group.StageData) > 0, "no earlier data writes")
    assert(
      s1.drop(lossAt).forall(c => !c.op.startsWith("vectors.") || c.op != "vectors.putVectors")
    )
    assert(r1.outcome.isInstanceOf[GuardedRunOutcome.NotPublished], r1.outcome)
    assert(w.b.stageStates(runA)(StoreKind.S3Vectors) == StageState.Failed)
    assertLossStopped(w, Vector(s1))
    val (_, s2) = resumeWhileMissing(w)
    assertLossStopped(w, Vector(s2))
    // The vector stage was never VERIFIED, so a recreated (empty) V1 lets the resume reload it.
    w.setup("recreate an EMPTY V1 with the same definition (new incarnation)")(
      w.b.incarnations.recreateEmpty(V1, topicSpec.definition)
    )
    val (r3, s3) = w.exec("resume over the recreated V1 (vector stage was FAILED, reloads)")
    assert(r3.outcome == GuardedRunOutcome.Published, r3.outcome)
    assert(tally(s3).provisioning == 0)
    assert(s3.exists(_.op == "vectors.putVectors"))
    info(render(w.b.log.all, names))
  }

  test("Case 2 I2: V1 lost after vector verification, before publication") {
    val w = case2World()
    var fired = false
    w.b.log.onEntry = c =>
      if (
        !fired && c.group == Group.Coordination && c.op == "ddb.updateItem" &&
        c.target.endsWith("| STAGE#" + StoreKind.DynamoDb.wire)
      ) {
        fired = true
        w.b.log += Call(Group.Marker, "mark", "I2: V1 lost (vector stage VERIFIED, DYNAMODB next)")
        w.b.incarnations.lose(V1)
      }
    val (r1, s1) = w.exec("I2 run")
    w.b.log.onEntry = _ => ()
    assert(fired)
    val lossAt = s1.indexWhere(_.group == Group.Marker)
    assert(s1.take(lossAt).exists(_.op == "vectors.putVectors"), "no earlier vector writes")
    r1.outcome match {
      case GuardedRunOutcome.NotPublished(rs) =>
        assert(rs.exists(_.contains("before LOADING -> VALIDATING")), rs)
      case other => fail("expected NotPublished, got " + other)
    }
    assert(w.b.stageStates(runA)(StoreKind.S3Vectors) == StageState.Verified)
    assert(r1.presence.exists { case (s, p) => s == StoreKind.S3Vectors && !p.present })
    assertLossStopped(w, Vector(s1))
    val (_, s2) = resumeWhileMissing(w)
    val (_, s3) = switchToV0Refused(w)
    val (_, s4) = recreatedEmptyRefused(w)
    assertLossStopped(w, Vector(s2, s3, s4))
    identicalRestorationPasses(w)
    info(
      render(w.b.log.all, names) + "\n  E3 limit: the identical restoration published; content " +
        "verification cannot prove which physical incarnation holds the data."
    )
  }

  test("Case 2 I3: V1 lost during VALIDATING recovery") {
    val w = case2World()
    var ledgerUpdates = 0
    w.b.log.onEntry = c =>
      if (
        c.group == Group.Coordination && c.op == "ddb.updateItem" && c.target.endsWith("| LEDGER")
      ) {
        ledgerUpdates += 1
        if (ledgerUpdates == 3) // VALIDATING -> PUBLISHED: the process stops here
          w.b.tableFaults.inject("ddb.update", Fault.Crash)(_.endsWith("| LEDGER"))
      }
    val from = w.b.log.mark("I3 setup run (crash at VALIDATING -> PUBLISHED)")
    assertThrows[SimulatedCrash](w.g.coordinator.execute(w.a.entry, w.a.stages(w.b), "p-0", Rel))
    w.b.log.onEntry = _ => ()
    w.b.tableFaults.clear()
    val s0 = w.b.log.since(from)
    assert(w.b.state(runA) == Some(RunState.Validating))
    assert(s0.count(_.group == Group.StageData) > 0)
    held(w.b, w.a.resources, "p-0")

    var fired = false
    w.b.log.onEntry = c =>
      if (!fired && isLockWrite(c)) {
        fired = true
        w.b.log += Call(
          Group.Marker,
          "mark",
          "I3: V1 lost (during VALIDATING recovery, at its lock)"
        )
        w.b.incarnations.lose(V1)
      }
    val (r1, s1) = w.exec("I3 VALIDATING recovery")
    w.b.log.onEntry = _ => ()
    assert(fired)
    r1.outcome match {
      case GuardedRunOutcome.NotPublished(rs) =>
        assert(rs.exists(_.contains("before VALIDATING -> PUBLISHED")), rs)
      case other => fail("expected NotPublished, got " + other)
    }
    assert(tally(s1).stageData == 0 && tally(s1).provisioning == 0, tally(s1))
    assertLossStopped(w, Vector(s0, s1))
    val (_, s2) = resumeWhileMissing(w)
    val (_, s3) = recreatedEmptyRefused(w)
    assertLossStopped(w, Vector(s2, s3))
    identicalRestorationPasses(w)
    info(render(w.b.log.all, names))
  }

  // ---- E7: direct VectorLoader.load never provisions ---------------------------------------

  test("E7 direct VectorLoader.load never writes a binding and never calls createIndex") {
    val docs = topicDocs(runA, 0 until 4)
    val cases = Vector(
      ("nothing provisioned", false, false),
      ("binding only, index missing", false, true),
      ("index only, binding missing", true, false),
      ("index and binding provisioned", true, true)
    )
    val lines = Vector.newBuilder[String]
    cases.foreach { case (label, index, binding) =>
      val b = new GuardedBackends(Vector.empty)
      if (index || binding)
        AdversarialProvisioning.provision(
          b.vectorStore,
          b.objects,
          zones,
          VectorBucket,
          topicSpec,
          createIndex = index,
          writeBinding = binding
        )
      val from = b.log.mark("direct load: " + label)
      val report = new VectorLoader(b.spyVectors, b.spyObjects, zones, VectorBucket, b.time.retrier)
        .load(topicSpec, docs)
      val slice = b.log.since(from)
      assert(slice.count(_.op == "vectors.createIndex") == 0, label)
      assert(slice.count(c => c.op == "s3.putIfAbsent" && isBindingKey(c.target)) == 0, label)
      assert(tally(slice).provisioning == 0, label)
      assert(
        b.vectorStore.indexNames(VectorBucket) == (if (index) Vector(topicSpec.indexName)
                                                   else Vector())
      )
      assert(
        b.objects
          .get(IndexBinding.ref(zones, VectorBucket, topicSpec.indexName))
          .toOption
          .flatten
          .isDefined == binding,
        label
      )
      if (index && binding) {
        assert(report.vectors.forall(_.outcome == ItemOutcome.Created), report.vectors)
      } else {
        assert(report.vectors.forall(v => isRejected(v.outcome)), label + report.vectors)
        assert(slice.count(_.op == "vectors.putVectors") == 0, label)
      }
      lines += segment("direct load: " + label, slice)
    }
    info(lines.result().mkString("\n"))
  }

  // ---- verifyPresent reads every stage's data ----------------------------------------------

  test(
    "verifyPresent reads S3, graph, vector and DynamoDB stage data, read-only, and detects loss"
  ) {
    val w = new World
    val (r, _) = w.exec("publish")
    assert(r.published)
    // Inside execute: every stage checked before LOADING -> VALIDATING and before PUBLISHED.
    assert(
      r.presence.map(_._1) ==
        CrossStorePublisher.PublicationOrder ++ CrossStorePublisher.PublicationOrder,
      r.presence
    )
    assert(r.presence.forall(_._2.present))

    val stages = w.a.stages(w.b)
    val lines = Vector.newBuilder[String]
    def check(store: StoreKind): (PresenceResult, Vector[Call]) = {
      val from = w.b.log.mark("verifyPresent " + store.wire)
      val p = stages.find(_.store == store).get.verifyPresent()
      (p, w.b.log.since(from))
    }
    val nodeIds = ok(LoadFileBuilder.rows(w.a.input))._1.map(_.id)
    val relIds = ok(LoadFileBuilder.rows(w.a.input))._2.map(_.id)
    StoreKind.values.foreach { store =>
      val (p, slice) = check(store)
      assert(p.present, (store, p))
      assert(slice.forall(!_.isWrite), (store, slice.filter(_.isWrite)))
      store match {
        case StoreKind.S3 =>
          // Completion pointer, manifest and each artifact, through the object port.
          assert(slice.exists(c => c.op == "s3.get" && c.target.endsWith("_COMPLETE.json")), slice)
          assert(slice.exists(c => c.op == "s3.get" && c.target.startsWith("adv-curated/")), slice)
        case StoreKind.Neptune =>
          assert(slice.filter(_.op == "graph.node").map(_.target).sorted == nodeIds.sorted)
          assert(slice.filter(_.op == "graph.relationship").map(_.target).sorted == relIds.sorted)
        case StoreKind.S3Vectors =>
          w.a.parts.foreach { part =>
            val n = part.spec.indexName
            assert(slice.exists(c => c.op == "vectors.getIndex" && c.target == n), n)
            assert(slice.exists(c => c.op == "s3.get" && c.target.contains("index=" + n + "/")), n)
            val keys =
              slice.filter(c => c.op == "vectors.getVectors" && c.target == n).flatMap(_.keys)
            assert(keys.size == part.documents.size, (n, keys))
          }
          assert(slice.exists(c => c.op == "s3.get" && c.target.contains("/semantic-text/")))
        case StoreKind.DynamoDb =>
          assert(
            slice.count(c => c.op == "ddb.getItem" && c.target.startsWith("ARTIFACT")) == 2,
            slice
          )
      }
      lines += segment("verifyPresent " + store.wire + " (present=" + p.present + ")", slice)
    }

    // Each stage's check detects loss of its own data, one at a time, each for its own reason
    // (DynamoDB first, while the S3 run it derives its expected IDs from is still intact).
    w.b.tableFaults.inject("ddb.get", Fault.FailBefore(FailureClass.PermanentValidation), 100)(
      _.startsWith("ARTIFACT")
    )
    val ddb = check(StoreKind.DynamoDb)._1
    assert(!ddb.present && ddb.reasons.forall(_.startsWith("registry item")), ddb)
    w.b.tableFaults.clear()
    assert(check(StoreKind.DynamoDb)._1.present)
    w.g.seeded.failing(nodeIds.head) = FailureClass.Transient
    assert(!check(StoreKind.Neptune)._1.present)
    w.b.incarnations.lose(profileSpec.indexName)
    val vec = check(StoreKind.S3Vectors)._1
    assert(!vec.present && vec.reasons.exists(_.contains(profileSpec.indexName)), vec)
    w.b.objects.deleteOutOfBand(manifestRef(runA))
    assert(!check(StoreKind.S3)._1.present)
    info(lines.result().mkString("\n"))
  }

  // ---- E1, E4, E6 ---------------------------------------------------------------------------

  test("E1: an etag-only change with an equal binding digest passes the resume") {
    val w = new World
    val (r0, _) = w.failAtDynamo()
    val pinned = r0.pins
    assert(pinned.nonEmpty)
    w.setup("binding etags change; bytes unchanged")(w.b.etags.bindingEtagSuffix = "-rewritten")
    pinned.foreach { p =>
      val now = w.b.etags.get(IndexBinding.ref(zones, p.bucket, p.indexName)).toOption.flatten.get
      assert(now.etag != p.etag && now.content.checksum == p.sha256, (p, now.etag))
    }
    val (r, slice) = w.exec("resume after the etag-only change")
    assert(r.outcome == GuardedRunOutcome.Published, r.outcome)
    assert(tally(slice).provisioning == 0)
    info(segment("resume after the etag-only change", slice))
  }

  test("E4: a resume cannot substitute the release or the binding digests") {
    val w = new World
    w.failAtDynamo()
    val other = "adv-release-2"
    val release2Stages = w.a.stages(w.b).map {
      case v: VectorStage =>
        new VectorStage(
          w.b.spyVectors,
          w.b.spyObjects,
          zones,
          VectorBucket,
          w.b.time.retrier,
          other,
          v.parts,
          v.declarations
        )
      case s => s
    }
    val (r1, s1) = w.exec("resume with another release", stages = release2Stages, release = other)
    val digestStages = w.a.stages(w.b).map {
      case v: VectorStage =>
        new VectorStage(
          w.b.spyVectors,
          w.b.spyObjects,
          zones,
          VectorBucket,
          w.b.time.retrier,
          Rel,
          v.parts,
          AdversarialProvisioning.declarations(v.parts, seed = "gen-1")
        )
      case s => s
    }
    val (r2, s2) = w.exec("resume with other binding declarations (digests)", stages = digestStages)
    Vector(r1 -> s1, r2 -> s2).foreach { case (r, slice) =>
      r.outcome match {
        case GuardedRunOutcome.TargetsRefused(m) => assert(m.nonEmpty)
        case other                               => fail("a substitution was accepted: " + other)
      }
      assertNoDataProvisioningPointer(r, slice)
      assert(coordSplit(slice) == CoordSplit(LedgerCreatePuts, 0, 0, 0), slice)
    }
    assert(w.b.state(runA) == Some(RunState.Failed))
    info(segment("release substitution", s1) + "\n" + segment("digest substitution", s2))
  }

  /** Seeds run A directly in `state` through allowed transitions (raw, unobserved). */
  private def seedState(b: GuardedBackends, entry: RunLedgerEntry, state: RunState): Unit = {
    val l = b.rawLedger
    def step(f: RunState, t: RunState) = assert(l.transition(runA, f, t).outcome.succeeded, (f, t))
    def verifyAll(): Unit = StoreKind.values.foreach { s =>
      Vector(
        StageState.Pending -> StageState.Loading,
        StageState.Loading -> StageState.Loaded,
        StageState.Loaded -> StageState.Verified
      ).foreach { case (f, t) => assert(l.transitionStage(runA, s, f, t).outcome.succeeded) }
    }
    assert(l.create(entry).forall(_.outcome.succeeded))
    state match {
      case RunState.Failed =>
        step(RunState.Planned, RunState.Loading); step(RunState.Loading, RunState.Failed)
      case RunState.Published =>
        step(RunState.Planned, RunState.Loading); verifyAll()
        step(RunState.Loading, RunState.Validating); step(RunState.Validating, RunState.Published)
      case RunState.Abandoned => step(RunState.Planned, RunState.Abandoned)
      case other              => fail("unsupported seed state " + other)
    }
  }

  private def seedV1Targets(w: World, resources: Vector[LoadResource]): Unit =
    assert(
      w.b.tbl.putItem(
        tableNames(LogicalTable.RunLedger),
        w.g.coordinator.targetsItem(runA, resources),
        Condition.AttributeNotExists(KeySchema.PartitionKey)
      ) == Right(WriteAck.Applied)
    )

  test("E6: a nonterminal run with run-targets-v1 is refused on guarded resume, no lock touched") {
    val w = new World
    w.setup("seed FAILED run with a matching run-targets-v1 item") {
      seedState(w.b, w.a.entry, RunState.Failed)
      seedV1Targets(w, w.a.resources)
    }
    val (r, slice) = w.exec("resume a FAILED v1 run")
    r.outcome match {
      case GuardedRunOutcome.TargetsRefused(m) => assert(m.contains("run-targets-v1"), m)
      case other                               => fail("a v1 run was resumed: " + other)
    }
    assertNoDataProvisioningPointer(r, slice)
    assert(coordSplit(slice) == CoordSplit(LedgerCreatePuts, 0, 0, 0))
    assert(slice.forall(c => !c.target.startsWith("LOCK#")))
    assert(w.b.state(runA) == Some(RunState.Failed))
    info(segment("resume a FAILED v1 run", slice) + "\n  outcome: " + r.outcome)
  }

  test("E6: terminal v1 cleanup releases only the recorded resources, never the caller's") {
    Vector(RunState.Published, RunState.Abandoned).foreach { state =>
      val w = new World(provisioned = Vector(topicSpec, profileSpec, topicV0Spec))
      // The caller declares another set: graph target adv-graph-q and the V0 index.
      val gq = new GraphTargetWorld("adv-graph-q", w.b)
      val caller = RunSetup(
        runA,
        gq,
        Vector(1, 2),
        Vector(VectorPlanPart(topicV0Spec, topicDocs(runA, 0 until 2)))
      )
      val recorded = w.a.resources
      w.setup("seed " + state.wire + " run, run-targets-v1, legacy locks on both sets") {
        seedState(w.b, w.a.entry, state)
        seedV1Targets(w, recorded)
        val acq = new LoadLocks(w.b.tbl, tableNames, w.b.time.retrier, w.b.time.clock)
          .acquire(runA, "legacy-1", (recorded ++ caller.resources).distinct)
        assert(acq.acquired, acq)
      }
      val (r, slice) = w.exec(
        state.wire + " replay with the caller's other set",
        stages = caller.stages(w.b),
        graph = gq
      )
      val t = accounting(r, slice)
      assert(t.stageData == 0 && t.provisioning == 0 && r.writes.stageDispatches == 0, t)
      assert(r.recordedTargets.toSet == recorded.toSet, r.recordedTargets)
      val rel = r.release.getOrElse(fail("no release"))
      assert(rel.resources.map(_._1).toSet == recorded.toSet, rel)
      assert(rel.resources.forall(_._2 == ReleaseOutcome.Released), rel)
      free(w.b, recorded)
      caller.resources.foreach(res =>
        assert(w.b.lockHolder(res) == Some(("legacy-1", Some(runA.value))), res)
      )
      val split = coordSplit(slice)
      assert(split == CoordSplit(LedgerCreatePuts, 0, 0, recorded.size), split)
      state match {
        case RunState.Published =>
          assert(r.outcome == GuardedRunOutcome.Published, r.outcome)
          assert(t.pointer == 1, t)
        case _ =>
          assert(r.outcome == GuardedRunOutcome.Abandoned, r.outcome)
          assert(t.pointer == 0, t)
      }
      info(segment(state.wire + " v1 cleanup", slice) + "\n  release: " + rel.resources)
    }
  }
}
