package scholarchain.storage.replay

import scala.collection.mutable.ArrayBuffer

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.*
import scholarchain.storage.fixture.GraphAndVectorFixture as G
import scholarchain.storage.fixture.Provisioning
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.fixture.TestSupport
import scholarchain.storage.neptune.*
import scholarchain.storage.s3.*
import scholarchain.storage.vectors.*

/** WO-7C-2: the standalone pre-write collision guard, and a local driver that releases one
  * recording write step only when the guard passes. LOCAL FIXTURE RESULTS over in-memory fakes.
  *
  * Every port the per-store loaders can mutate is wrapped in a spy that records each call at method
  * ENTRY, before delegating, so a call that fails is still recorded. Fixtures are seeded on the
  * underlying fakes BEFORE the spies exist, so the log holds only calls made under observation.
  */
class PreWriteGuardSpec extends AnyFunSuite {

  import PreWriteGuardSpec.*

  // ---- T1: late vector collision ----------------------------------------------------------------

  test(
    "T1 a foreign topicId vector in a later getVectors batch refuses the plan with zero writes"
  ) {
    val rig = new Rig
    rig.seedVectors(profileSpec, Vector(G.profileAlpha))
    rig.seedVectors(topicSpec, Vector(topicDoc(120, run2)))
    val o = rig.observe()
    val d = drive(o, mixedPlan())
    info("T1 trace: " + trace(o.log))
    d.outcome match {
      case PreWriteOutcome.Refused(findings, reads) =>
        assert(findings.map(_.kind) == Vector(FindingKind.ForeignOwnership), findings)
        assert(findings.head.subject == "vector " + topicSpec.indexName + " " + topicKey(120))
        assert(findings.head.detail == "owned by run " + run2.value)
        assert(reads == GuardReads(14, 17, 2, 2, 3, 152))
      case other => fail("expected Refused, got " + other)
    }
    assert(d.write.isEmpty)
    val gets = o.log.reads.filter(_.op == "vectors.getVectors").map(_.detail)
    assert(
      gets == Vector(
        profileSpec.indexName + " keys=2",
        topicSpec.indexName + " keys=100",
        topicSpec.indexName + " keys=50"
      )
    )
    assertZeroWrites(o)
  }

  // ---- T2: late read failures -------------------------------------------------------------------

  test(
    "T2 a later getVectors failure, of every failure class, is a read failure with zero writes"
  ) {
    FailureClass.values.foreach { c =>
      val rig = new Rig
      rig.seedVectors(profileSpec, Vector(G.profileAlpha))
      rig.seedVectors(topicSpec, Vector(topicDoc(7)))
      val o =
        rig.observe(getVectorsScript = Map(3 -> Left(StoreFailure(c, "injected batch failure"))))
      val d = drive(o, mixedPlan())
      if (c == FailureClass.Transient) info("T2 getVectors trace: " + trace(o.log))
      d.outcome match {
        case PreWriteOutcome.ReadFailed(failures, refusals, reads) =>
          assert(failures.map(_.kind) == Vector(FindingKind.ReadFailure), c)
          assert(failures.head.subject == "index " + topicSpec.indexName + " batch 1", c)
          assert(failures.head.detail.contains(c.wire), c)
          assert(refusals.isEmpty, c)
          assert(reads == GuardReads(14, 17, 2, 2, 3, 152), c)
        case other => fail(c.wire + ": expected ReadFailed, got " + other)
      }
      assert(d.write.isEmpty, c)
      assertZeroWrites(o)
    }
  }

  test("T2 a graph read failure after earlier graph lookups succeeded is a read failure") {
    FailureClass.values.foreach { c =>
      val rig = new Rig
      rig.neptune.faults.inject("neptune.read", Fault.FailBefore(c))(_ == F.edge.edgeId.value)
      rig.seedVectors(profileSpec, Vector(G.profileAlpha))
      rig.seedVectors(topicSpec, Vector(topicDoc(7)))
      val o = rig.observe()
      val d = drive(o, mixedPlan())
      if (c == FailureClass.Transient) info("T2 graph trace: " + trace(o.log))
      d.outcome match {
        case PreWriteOutcome.ReadFailed(failures, refusals, reads) =>
          assert(failures.map(_.subject) == Vector("relationship " + F.edge.edgeId.value), c)
          assert(failures.head.detail.contains(c.wire), c)
          assert(refusals.isEmpty, c)
          // Collect-all: every other planned element and every vector batch was still read.
          assert(reads == GuardReads(14, 17, 2, 2, 3, 152), c)
        case other => fail(c.wire + ": expected ReadFailed, got " + other)
      }
      val failedAt = o.log.calls.indexWhere(_.detail == F.edge.edgeId.value)
      assert(failedAt > 0)
      assert(o.log.calls.take(failedAt).forall(_.kind == CallKind.Read))
      assert(o.log.calls.take(failedAt).count(_.op == "neptune.node") == 14)
      assert(d.write.isEmpty, c)
      assertZeroWrites(o)
    }
  }

  // ---- T3: graph rules --------------------------------------------------------------------------

  test("T3 foreign node ownership is refused") {
    val r = researcherRow
    val stored = node(r).copy(properties = r.properties.updated("runId", str(run2.value)))
    val (out, o) = graphOnly(nodes = Vector(stored))
    assert(kindsOf(out) == Vector(FindingKind.ForeignOwnership -> ("node " + r.id)))
    assertZeroWrites(o)
  }

  test("T3 foreign relationship ownership is refused") {
    val r = coauthorRow
    val stored = rel(r).copy(properties = r.properties.updated("runId", str(run2.value)))
    val (out, o) = graphOnly(rels = Vector(stored))
    assert(kindsOf(out) == Vector(FindingKind.ForeignOwnership -> ("relationship " + r.id)))
    assertZeroWrites(o)
  }

  test("T3 missing and malformed ownership on nodes and relationships are refused") {
    val n = researcherRow
    val e = coauthorRow
    val cases: Vector[(StoredNode, StoredRelationship, FindingKind)] = Vector(
      (
        node(n).copy(properties = n.properties - "runId"),
        rel(e).copy(properties = e.properties - "runId"),
        FindingKind.MissingOwnership
      ),
      (
        node(n).copy(properties = n.properties.updated("runId", str("not-a-run"))),
        rel(e).copy(properties = e.properties.updated("runId", str("run-XYZ"))),
        FindingKind.MalformedOwnership
      ),
      (
        node(n).copy(properties = n.properties.updated("runId", PropertyValue.int(7))),
        rel(e).copy(properties = e.properties.updated("runId", PropertyValue.long(7L))),
        FindingKind.MalformedOwnership
      )
    )
    cases.foreach { (sn, sr, kind) =>
      val (out, o) = graphOnly(nodes = Vector(sn), rels = Vector(sr))
      assert(kindsOf(out) == Vector(kind -> ("node " + n.id), kind -> ("relationship " + e.id)))
      assertZeroWrites(o)
    }
  }

  test("T3 same-run replay of the whole graph passes, through the real loader and a seeded graph") {
    val rig = new Rig
    rig.seedGraph(G.neptuneInput())
    val o = rig.observe()
    assert(o.guard.check(graphPlan()) == PreWriteOutcome.Passed(GuardReads(14, 17, 0, 0, 0, 0)))
    assertZeroWrites(o)

    val (out, o2) = graphOnly(nodes = plannedNodes.map(node), rels = plannedRels.map(rel))
    assert(out == PreWriteOutcome.Passed(GuardReads(14, 17, 0, 0, 0, 0)))
    assertZeroWrites(o2)
  }

  test("T3 same-run content that differs from the planned row is refused") {
    val n = researcherRow
    val e = coauthorRow
    val (out, o) = graphOnly(
      nodes = Vector(node(n).copy(properties = n.properties.updated("displayName", str("Other")))),
      rels = Vector(rel(e).copy(end = e.start))
    )
    assert(
      kindsOf(out) == Vector(
        FindingKind.SameRunContentDiffers -> ("node " + n.id),
        FindingKind.SameRunContentDiffers -> ("relationship " + e.id)
      )
    )
    assertZeroWrites(o)
  }

  test("T3 an identical DatasetSnapshot shared with another run passes; the real loader agrees") {
    val (out, o) = graphOnly(nodes = Vector(node(snapshotRow)))
    assert(out.passed, out)
    assertZeroWrites(o)

    // Another run loaded the same snapshot through the real loader: every run-owned element is
    // foreign, and the shared DatasetSnapshot alone raises nothing.
    val rig = new Rig
    rig.seedGraph(G.neptuneInput(run2))
    val o2 = rig.observe()
    o2.guard.check(graphPlan()) match {
      case PreWriteOutcome.Refused(findings, reads) =>
        assert(findings.size == 13 + 17)
        assert(findings.forall(_.kind == FindingKind.ForeignOwnership))
        assert(!findings.exists(_.subject == "node " + snapshotRow.id))
        assert(reads == GuardReads(14, 17, 0, 0, 0, 0))
      case other => fail("expected Refused, got " + other)
    }
    assertZeroWrites(o2)
  }

  test("T3 a DatasetSnapshot with changed, extra or relabelled content is refused") {
    val s = snapshotRow
    val variants = Vector(
      node(s).copy(properties = s.properties.updated("snapshot", str("another-snapshot-v1"))),
      node(s).copy(properties = s.properties.updated("runId", str(F.runId.value))),
      node(s).copy(properties = s.properties - "source"),
      node(s).copy(label = NodeClass.Work.wire)
    )
    variants.foreach { v =>
      val (out, o) = graphOnly(nodes = Vector(v))
      assert(kindsOf(out) == Vector(FindingKind.RunLessContentDiffers -> ("node " + s.id)), v)
      assertZeroWrites(o)
    }
  }

  test("T3 an unknown stored label or type is refused") {
    val n = researcherRow
    val e = coauthorRow
    val (out, o) = graphOnly(
      nodes = Vector(node(n).copy(label = NodeClass.Venue.wire)),
      rels = Vector(rel(e).copy(relType = EdgeClass.HasTopic.wire))
    )
    assert(
      kindsOf(out) == Vector(
        FindingKind.UnknownClassification -> ("node " + n.id),
        FindingKind.UnknownClassification -> ("relationship " + e.id)
      )
    )
    assertZeroWrites(o)
  }

  test("T3 unknown or misclassified PLANNED rows are refused by the plan rules") {
    val run = F.runId
    val owned = Map("runId" -> str(run.value))
    val problems = PreWriteGuard.plannedRowProblems(
      run,
      Vector(
        NodeRow("venue-1", NodeClass.Venue.wire, owned),
        NodeRow(snapshotRow.id, snapshotRow.label, snapshotRow.properties ++ owned),
        NodeRow(researcherRow.id, researcherRow.label, researcherRow.properties - "runId")
      ),
      Vector(RelationshipRow("e-1", "a", "b", EdgeClass.HasTopic.wire, owned))
    )
    assert(problems.size == 4, problems)
    assert(problems(0).contains("unclassified label or type Venue"))
    assert(problems(1).contains("is run-less (DatasetSnapshot) but carries runId"))
    assert(problems(2).contains("is run-owned (Researcher)"))
    assert(problems(3).contains("unclassified label or type HAS_TOPIC"))
    assert(PreWriteGuard.plannedRowProblems(run, plannedNodes, plannedRels).isEmpty)
  }

  test("T3 a collision after earlier absent IDs is still found; every planned ID is read") {
    val last = plannedRels.last
    val stored = rel(last).copy(properties = last.properties.updated("runId", str(run2.value)))
    val (out, o) = graphOnly(rels = Vector(stored))
    assert(kindsOf(out) == Vector(FindingKind.ForeignOwnership -> ("relationship " + last.id)))
    assert(o.log.reads.map(_.detail) == plannedNodes.map(_.id) ++ plannedRels.map(_.id))
    assertZeroWrites(o)
  }

  test(
    "the classification list covers exactly the loaded classes; DatasetSnapshot alone is run-less"
  ) {
    assert(
      GuardClassification.nodeLabels.keySet == EdgeClassBindings.loadedNodeClasses.map(_.wire).toSet
    )
    assert(
      GuardClassification.relationshipTypes.keySet ==
        EdgeClassBindings.endpoints.keySet.map(_.wire)
    )
    assert(
      GuardClassification.nodeLabels.collect { case (l, ElementOwnership.RunLess) => l }.toSet ==
        Set(NodeClass.DatasetSnapshot.wire)
    )
    assert(GuardClassification.relationshipTypes.values.forall(_ == ElementOwnership.RunOwned))
    Vector(NodeClass.Venue, NodeClass.Institution, NodeClass.Topic).foreach(c =>
      assert(GuardClassification.node(c.wire).isEmpty, c)
    )
  }

  // ---- T4: R8-1 vector rules --------------------------------------------------------------------

  test("T4 an absent index skips its getVectors; a compatible index is read after getIndex") {
    val rig = new Rig
    rig.seedVectors(topicSpec, Vector(topicDoc(7)))
    val o = rig.observe()
    val out =
      o.guard.check(vectorPlan(VectorPlanPart(profileSpec, Vector(G.profileAlpha)), topicPart))
    assert(out == PreWriteOutcome.Passed(GuardReads(0, 0, 2, 2, 2, 150)))
    assert(o.log.reads.count(_.detail.startsWith(profileSpec.indexName + " keys=")) == 0)
    assertGetIndexFirst(o.log)
    assertZeroWrites(o)
  }

  test("T4 an incompatible existing definition is refused without createIndex or getVectors") {
    val rig = new Rig
    val other = profileSpec.definition.copy(distanceMetric = DistanceMetric.Euclidean)
    assert(rig.vectors.createIndex(G.VectorBucket, other) == Right(CreateIndexOutcome.Created))
    val o = rig.observe()
    val out = o.guard.check(vectorPlan(VectorPlanPart(profileSpec, Vector(G.profileAlpha))))
    assert(
      kindsOf(out) == Vector(
        FindingKind.IndexDefinitionIncompatible -> ("index " + profileSpec.indexName)
      )
    )
    assert(!o.log.calls.exists(_.op == "vectors.getVectors"))
    assertZeroWrites(o)
  }

  test("T4 a binding of another model is refused, with the record-level model mismatch") {
    val rig = new Rig
    val v2 = G.spec(
      VectorIndexKind.ResearcherProfile,
      embedding = EmbeddingPin("synthetic-embedding-model-v2", G.EmbeddingConfig)
    )
    assert(v2.definition == profileSpec.definition)
    rig.seedVectors(v2, Vector(G.profileAlpha))
    // The standalone default mode compares the LEGACY v1 binding location (WO-7C-2 rule, kept);
    // since WO-7C-4 the loader never writes it, so the fixture writes v2's v1 binding directly.
    assert(rig.objects.putIfAbsent(rig.loader.bindingRef(v2), rig.loader.bindingBytes(v2)).isRight)
    val o = rig.observe()
    val out = o.guard.check(vectorPlan(VectorPlanPart(profileSpec, Vector(G.profileAlpha))))
    assert(
      kindsOf(out) == Vector(
        FindingKind.BindingConflict -> ("binding " + profileSpec.indexName),
        FindingKind.ModelRevisionMismatch -> ("vector " + profileSpec.indexName + " " + profileKey)
      )
    )
    assertZeroWrites(o)
  }

  test("T4 a stored record of another configuration revision is the model-change rejection") {
    val rig = new Rig
    rig.seedVectors(profileSpec, Vector(G.profileBeta))
    val rec = rig.record(profileSpec, G.profileAlpha)
    rig.putRaw(
      profileSpec,
      rec.copy(metadata =
        rec.metadata.updated("embeddingConfigRevision", MetaValue.Str("synthetic-config-v9"))
      )
    )
    val o = rig.observe()
    val out = o.guard.check(vectorPlan(VectorPlanPart(profileSpec, Vector(G.profileAlpha))))
    assert(
      kindsOf(out) == Vector(
        FindingKind.ModelRevisionMismatch -> ("vector " + profileSpec.indexName + " " + profileKey)
      )
    )
    assertZeroWrites(o)
  }

  test("T4 missing, malformed and foreign vector ownership and a same-run conflict are refused") {
    val variants: Vector[(VectorRecord => VectorRecord, FindingKind)] = Vector(
      (r => r.copy(metadata = r.metadata - "runId"), FindingKind.MissingOwnership),
      (
        r => r.copy(metadata = r.metadata.updated("runId", MetaValue.Str("garbage"))),
        FindingKind.MalformedOwnership
      ),
      (
        r => r.copy(metadata = r.metadata.updated("runId", MetaValue.num(1L))),
        FindingKind.MalformedOwnership
      ),
      (
        r => r.copy(metadata = r.metadata.updated("runId", MetaValue.Str(run2.value))),
        FindingKind.ForeignOwnership
      ),
      (r => r.copy(data = r.data.reverse), FindingKind.VectorConflict)
    )
    variants.foreach { (change, kind) =>
      val rig = new Rig
      rig.seedVectors(profileSpec, Vector(G.profileBeta))
      rig.putRaw(profileSpec, change(rig.record(profileSpec, G.profileAlpha)))
      val o = rig.observe()
      val out = o.guard.check(vectorPlan(VectorPlanPart(profileSpec, Vector(G.profileAlpha))))
      assert(
        kindsOf(out) == Vector(kind -> ("vector " + profileSpec.indexName + " " + profileKey)),
        kind
      )
      assertZeroWrites(o)
    }
  }

  test("T4 every failure class on getIndex is a read failure, never absence") {
    FailureClass.values.foreach { c =>
      val rig = new Rig
      // The index really is absent, so converting the error to absence would pass.
      rig.vectors.faults.inject("vectors.getIndex", Fault.FailBefore(c))(_ == profileSpec.indexName)
      rig.seedVectors(topicSpec, Vector(topicDoc(7)))
      val o = rig.observe()
      val out =
        o.guard.check(vectorPlan(VectorPlanPart(profileSpec, Vector(G.profileAlpha)), topicPart))
      out match {
        case PreWriteOutcome.ReadFailed(failures, refusals, reads) =>
          assert(failures.map(_.subject) == Vector("index " + profileSpec.indexName), c)
          assert(failures.head.detail.contains(c.wire), c)
          assert(refusals.isEmpty)
          assert(reads == GuardReads(0, 0, 2, 2, 2, 150), c)
        case other => fail(c.wire + ": expected ReadFailed, got " + other)
      }
      assert(!o.log.reads.exists(_.detail.startsWith(profileSpec.indexName + " keys=")))
      assertZeroWrites(o)
    }
  }

  test("T4 a failed binding read is a read failure") {
    val rig = new Rig
    val ref = rig.loader.bindingRef(profileSpec).toString
    rig.objects.faults.inject("s3.get", Fault.FailBefore(FailureClass.Throttled))(_ == ref)
    val o = rig.observe()
    val out = o.guard.check(vectorPlan(VectorPlanPart(profileSpec, Vector(G.profileAlpha))))
    assert(kindsOf(out) == Vector(FindingKind.ReadFailure -> ("binding " + profileSpec.indexName)))
    assertZeroWrites(o)
  }

  test("T4 a record returned without being asked for is refused") {
    val rig = new Rig
    rig.seedVectors(profileSpec, Vector(G.profileBeta))
    val stray = rig.record(profileSpec, G.profileBeta)
    val o = rig.observe(getVectorsScript = Map(1 -> Right(Vector(stray))))
    val out = o.guard.check(vectorPlan(VectorPlanPart(profileSpec, Vector(G.profileAlpha))))
    assert(
      kindsOf(out) == Vector(
        FindingKind.UnexpectedRecord -> ("vector " + profileSpec.indexName + " " + stray.key)
      )
    )
    assertZeroWrites(o)
  }

  test("T4 an absent first index does not hide a collision in a later index") {
    val rig = new Rig
    rig.seedVectors(topicSpec, Vector(topicDoc(0, run2)))
    val o = rig.observe()
    val out =
      o.guard.check(vectorPlan(VectorPlanPart(profileSpec, Vector(G.profileAlpha)), topicPart))
    assert(
      kindsOf(out) == Vector(
        FindingKind.ForeignOwnership -> ("vector " + topicSpec.indexName + " " + topicKey(0))
      )
    )
    assert(
      o.log.reads.map(c => c.op + " " + c.detail) == Vector(
        "vectors.getIndex " + profileSpec.indexName,
        "s3.get " + bindingTail(profileSpec),
        "vectors.getIndex " + topicSpec.indexName,
        "s3.get " + bindingTail(topicSpec),
        "vectors.getVectors " + topicSpec.indexName + " keys=100",
        "vectors.getVectors " + topicSpec.indexName + " keys=50"
      )
    )
    assertZeroWrites(o)
  }

  // ---- plan validation --------------------------------------------------------------------------

  test("an invalid or inconsistent plan is refused before any read") {
    val badDoc = G.profileAlpha.copy(runId = run2)
    val plans = Vector(
      PreWritePlan(run2, Some(G.neptuneInput()), Vector.empty),
      graphPlan(G.neptuneInput().copy(policyRevision = "another-policy-v1")),
      vectorPlan(VectorPlanPart(profileSpec, Vector(badDoc))),
      vectorPlan(VectorPlanPart(profileSpec, Vector(G.profileAlpha, G.profileAlpha))),
      vectorPlan(
        VectorPlanPart(profileSpec, Vector(G.profileAlpha)),
        VectorPlanPart(profileSpec, Vector(G.profileBeta))
      ),
      vectorPlan(VectorPlanPart(profileSpec, Vector(G.abstract1))),
      vectorPlan(VectorPlanPart(profileSpec.copy(embedding = EmbeddingPin("", "x")), Vector.empty))
    )
    plans.foreach { p =>
      val o = (new Rig).observe()
      o.guard.check(p) match {
        case PreWriteOutcome.InvalidPlan(problems) => assert(problems.nonEmpty)
        case other                                 => fail("expected InvalidPlan, got " + other)
      }
      assert(o.log.calls.isEmpty, p)
    }
  }

  // ---- R3-2: equivalence with the loaders the guard mirrors ---------------------------------------

  test("R3-2 the guard returns InvalidPlan exactly when NeptuneGraphLoader.prepare is Left") {
    val base = G.neptuneInput()
    val absentResearcher = "scr1:" + ("0" * 32)
    val cases: Vector[(String, NeptuneLoadInput, Boolean)] = Vector(
      ("valid fixture input", base, true),
      ("valid input of another load run", G.neptuneInput(run2), true),
      ("policy revision differs", base.copy(policyRevision = "another-policy-v1"), false),
      (
        "supplied researcher count is wrong",
        base.copy(counts = base.counts.copy(researcherNodes = base.counts.researcherNodes + 1)),
        false
      ),
      (
        "supplied isolated count is wrong",
        base.copy(counts =
          base.counts.copy(isolatedResearchers = base.counts.isolatedResearchers + 1)
        ),
        false
      ),
      (
        "window excludes supporting works",
        base.copy(window =
          TimeWindow.create(2021, 2022).fold(e => sys.error(e.toString), identity)
        ),
        false
      ),
      (
        "chunk names a supporting work outside the load",
        base.copy(chunks =
          Vector(
            G.profileChunk.copy(supportingWorkIds =
              Vector(
                WorkId
                  .parse("dblp:synthetic/phase7c/not-loaded")
                  .fold(e => sys.error(e.toString), identity)
              )
            )
          )
        ),
        false
      ),
      (
        "chunk derives from a node that is not loaded",
        base.copy(chunks = Vector(G.profileChunk.copy(entityId = absentResearcher))),
        false
      )
    )
    assert(cases.count(!_._3) >= 5)
    cases.foreach { (label, input, expectRight) =>
      val log = new CallLog
      val objects = new SpyObjects(new InMemoryObjectStore, log)
      val stub = new SpyNeptune(RefusingLoader, new SeededGraph(Vector.empty, Vector.empty), log)
      val prepared =
        new NeptuneGraphLoader(objects, zones, stub, stub, retrier).prepare(input)
      assert(prepared.isRight == expectRight, label + ": " + prepared.left.toOption)
      assert(log.calls.isEmpty, label)

      val o = (new Rig).observe()
      val out = o.guard.check(PreWritePlan(input.runId, Some(input), Vector.empty))
      prepared match {
        case Left(problems) =>
          assert(out == PreWriteOutcome.InvalidPlan(problems.map("graph: " + _)), label)
          assert(o.log.calls.isEmpty, label)
        case Right(_) =>
          assert(!out.isInstanceOf[PreWriteOutcome.InvalidPlan], label + ": " + out)
      }
      assertZeroWrites(o)
    }
  }

  test(
    "R3-2 the guard refuses a stored record exactly when VectorLoader.load would not accept it"
  ) {
    val cases: Vector[(String, Option[VectorRecord => VectorRecord])] = Vector(
      ("absent", None),
      ("identical", Some(identity)),
      (
        "other embedding model",
        Some(r =>
          r.copy(metadata =
            r.metadata.updated("embeddingModel", MetaValue.Str("synthetic-embedding-model-v2"))
          )
        )
      ),
      (
        "other configuration revision",
        Some(r =>
          r.copy(metadata =
            r.metadata.updated("embeddingConfigRevision", MetaValue.Str("synthetic-config-v9"))
          )
        )
      ),
      ("same model, different content", Some(r => r.copy(data = r.data.reverse))),
      (
        "foreign run",
        Some(r => r.copy(metadata = r.metadata.updated("runId", MetaValue.Str(run2.value))))
      ),
      ("missing runId", Some(r => r.copy(metadata = r.metadata - "runId")))
    )
    val seen = cases.map { (label, change) =>
      val rig = new Rig
      rig.seedVectors(profileSpec, Vector(G.profileBeta))
      change.foreach(c => rig.putRaw(profileSpec, c(rig.record(profileSpec, G.profileAlpha))))
      val o = rig.observe()
      val out = o.guard.check(vectorPlan(VectorPlanPart(profileSpec, Vector(G.profileAlpha))))
      assertZeroWrites(o)
      val report = rig.loader.load(profileSpec, Vector(G.profileAlpha))
      assert(report.binding.outcome.succeeded && report.index.outcome.succeeded, label)
      val accepted = report.vectors.map(_.outcome) match {
        case Vector(ItemOutcome.Created | ItemOutcome.Unchanged) => true
        case Vector(ItemOutcome.Rejected(_))                     => false
        case other => fail(label + ": unexpected loader outcome " + other)
      }
      assert(out.passed == accepted, label + ": guard " + out + ", loader " + report.vectors)
      label -> accepted
    }
    assert(
      seen == Vector(
        "absent" -> true,
        "identical" -> true,
        "other embedding model" -> false,
        "other configuration revision" -> false,
        "same model, different content" -> false,
        "foreign run" -> false,
        "missing runId" -> false
      )
    )
  }

  // ---- T5: positive control ---------------------------------------------------------------------

  test("T5 a clean mixed plan reaches the write step exactly once, after the last read") {
    val rig = new Rig
    rig.seedVectors(profileSpec, Vector(G.profileAlpha))
    rig.seedVectors(topicSpec, Vector(topicDoc(7)))
    val o = rig.observe()
    val plan = mixedPlan(VectorPlanPart(abstractSpec, Vector(G.abstract1, G.abstract2)))
    val d = drive(o, plan)
    info("T5 trace: " + trace(o.log))
    // paper-abstract is absent, so it has getIndex and a binding read but no getVectors.
    val reads = GuardReads(14, 17, 3, 3, 3, 152)
    assert(d.outcome == PreWriteOutcome.Passed(reads))

    val calls = o.log.calls
    val markers = calls.zipWithIndex.collect { case (c, i) if c.kind == CallKind.Marker => i }
    assert(markers.size == 1)
    val marker = markers.head
    assert(marker == reads.calls)
    assert(calls.take(marker).forall(_.kind == CallKind.Read))
    assert(
      calls(marker - 1) == Call(
        CallKind.Read,
        "vectors.getVectors",
        topicSpec.indexName + " keys=50"
      )
    )
    assertGetIndexFirst(Log(calls.take(marker)))
    val firstMutation = calls.indexWhere(_.kind == CallKind.Mutation)
    assert(firstMutation > marker)
    Vector("s3.putIfAbsent", "neptune.startLoad", "vectors.createIndex", "vectors.putVectors")
      .foreach(op => assert(calls.drop(marker).exists(_.op == op), op))
    assert(!calls.exists(_.op.startsWith("ddb.")))

    val w = d.write.get
    assert(w.graph.exists(_.loaded))
    assert(w.vectors.forall(r => r.binding.outcome.succeeded && r.index.outcome.succeeded))
    assert(w.vectors.flatMap(_.vectors).forall(_.outcome.succeeded))
    assert(w.vectors.map(_.counts.created) == Vector(1, 2, 149))
    assert(w.vectors.map(_.counts.unchanged) == Vector(1, 0, 1))
  }
}

object PreWriteGuardSpec {

  // ---- call log and spies ---------------------------------------------------------------------

  enum CallKind {
    case Read, Mutation, Marker
  }

  final case class Call(kind: CallKind, op: String, detail: String)

  final case class Log(calls: Vector[Call]) {
    def reads: Vector[Call] = calls.filter(_.kind == CallKind.Read)
  }

  final class CallLog {
    private val buffer = ArrayBuffer.empty[Call]
    def add(kind: CallKind, op: String, detail: String): Unit = synchronized {
      buffer += Call(kind, op, detail)
    }
    def calls: Vector[Call] = synchronized(buffer.toVector)
    def reads: Vector[Call] = calls.filter(_.kind == CallKind.Read)
  }

  /** Every mutating operation of the ports the per-store loaders reach. */
  val MutatingOps: Vector[String] = Vector(
    "s3.putIfAbsent",
    "neptune.startLoad",
    "vectors.createIndex",
    "vectors.putVectors",
    "ddb.putItem",
    "ddb.updateItem",
    "ddb.batchPut"
  )

  def bindingTail(spec: VectorIndexSpec): String =
    "vector-index-bindings/index=" + spec.indexName + "/binding.json"

  final class SpyObjects(u: ObjectStorePort, log: CallLog) extends ObjectStorePort {
    def putIfAbsent(ref: ObjectRef, content: ByteContent): Either[StoreFailure, PutOutcome] = {
      log.add(CallKind.Mutation, "s3.putIfAbsent", ref.key)
      u.putIfAbsent(ref, content)
    }
    def get(ref: ObjectRef): Either[StoreFailure, Option[StoredObject]] = {
      val key = ref.key
      val shown = if (key.contains("vector-index-bindings/")) {
        key.substring(key.indexOf("vector-index-bindings/"))
      } else key
      log.add(CallKind.Read, "s3.get", shown)
      u.get(ref)
    }
    def list(bucket: String, prefix: String, maxKeys: Int): Either[StoreFailure, Vector[String]] = {
      log.add(CallKind.Read, "s3.list", prefix)
      u.list(bucket, prefix, maxKeys)
    }
  }

  final class SpyNeptune(loader: NeptuneLoaderPort, reads: GraphReadPort, log: CallLog)
      extends NeptuneLoaderPort
      with GraphReadPort {
    def startLoad(source: ObjectRef, parameters: LoaderParameters): Either[StoreFailure, String] = {
      log.add(CallKind.Mutation, "neptune.startLoad", source.key)
      loader.startLoad(source, parameters)
    }
    def jobStatus(jobId: String): Either[StoreFailure, Option[LoadJobStatus]] = {
      log.add(CallKind.Read, "neptune.jobStatus", jobId)
      loader.jobStatus(jobId)
    }
    def node(id: String): Either[StoreFailure, Option[StoredNode]] = {
      log.add(CallKind.Read, "neptune.node", id)
      reads.node(id)
    }
    def relationship(id: String): Either[StoreFailure, Option[StoredRelationship]] = {
      log.add(CallKind.Read, "neptune.relationship", id)
      reads.relationship(id)
    }
  }

  /** `script` answers the n-th `getVectors` call (1-based) instead of the fake, after recording it.
    */
  final class SpyVectors(
      u: VectorStorePort,
      log: CallLog,
      script: Map[Int, Either[StoreFailure, Vector[VectorRecord]]]
  ) extends VectorStorePort {
    private var gets = 0
    def createIndex(
        bucket: String,
        definition: IndexDefinition
    ): Either[StoreFailure, CreateIndexOutcome] = {
      log.add(CallKind.Mutation, "vectors.createIndex", definition.indexName)
      u.createIndex(bucket, definition)
    }
    def getIndex(
        bucket: String,
        indexName: String
    ): Either[StoreFailure, Option[IndexDefinition]] = {
      log.add(CallKind.Read, "vectors.getIndex", indexName)
      u.getIndex(bucket, indexName)
    }
    def putVectors(
        bucket: String,
        indexName: String,
        vectors: Vector[VectorRecord]
    ): Either[StoreFailure, Unit] = {
      log.add(CallKind.Mutation, "vectors.putVectors", indexName + " keys=" + vectors.size)
      u.putVectors(bucket, indexName, vectors)
    }
    def getVectors(
        bucket: String,
        indexName: String,
        keys: Vector[String]
    ): Either[StoreFailure, Vector[VectorRecord]] = {
      log.add(CallKind.Read, "vectors.getVectors", indexName + " keys=" + keys.size)
      gets += 1
      script.getOrElse(gets, u.getVectors(bucket, indexName, keys))
    }
    def queryVectors(
        bucket: String,
        indexName: String,
        query: Vector[Float],
        topK: Int,
        filter: Option[VectorFilter]
    ): Either[StoreFailure, Vector[QueryMatch]] = {
      log.add(CallKind.Read, "vectors.queryVectors", indexName)
      u.queryVectors(bucket, indexName, query, topK, filter)
    }
  }

  final class SpyTables(u: InMemoryTables, log: CallLog)
      extends ConditionalTablePort
      with BatchWritePort {
    def getItem(table: String, key: ItemKey): Either[StoreFailure, Option[Item]] = {
      log.add(CallKind.Read, "ddb.getItem", table)
      u.getItem(table, key)
    }
    def putItem(table: String, item: Item, condition: Condition): Either[StoreFailure, WriteAck] = {
      log.add(CallKind.Mutation, "ddb.putItem", table)
      u.putItem(table, item, condition)
    }
    def updateItem(
        table: String,
        key: ItemKey,
        set: Map[String, AttrValue],
        condition: Condition
    ): Either[StoreFailure, WriteAck] = {
      log.add(CallKind.Mutation, "ddb.updateItem", table)
      u.updateItem(table, key, set, condition)
    }
    def query(
        table: String,
        partitionKey: String,
        sortKeyPrefix: Option[String],
        limit: Int
    ): Either[StoreFailure, Vector[Item]] = {
      log.add(CallKind.Read, "ddb.query", table)
      u.query(table, partitionKey, sortKeyPrefix, limit)
    }
    def batchPut(table: String, items: Vector[Item]): Either[StoreFailure, BatchAck] = {
      log.add(CallKind.Mutation, "ddb.batchPut", table)
      u.batchPut(table, items)
    }
  }

  /** A bulk-loader stub for `prepare`, which must not call it: any call fails the test. */
  object RefusingLoader extends NeptuneLoaderPort {
    def startLoad(source: ObjectRef, parameters: LoaderParameters): Either[StoreFailure, String] =
      sys.error("prepare must not start a load")
    def jobStatus(jobId: String): Either[StoreFailure, Option[LoadJobStatus]] =
      sys.error("prepare must not read a job")
  }

  /** A read-only graph seeded with exact stored elements, for elements no loader would write. */
  final class SeededGraph(nodes: Vector[StoredNode], rels: Vector[StoredRelationship])
      extends GraphReadPort {
    private val ns = nodes.map(n => n.id -> n).toMap
    private val rs = rels.map(r => r.id -> r).toMap
    def node(id: String): Either[StoreFailure, Option[StoredNode]] = Right(ns.get(id))
    def relationship(id: String): Either[StoreFailure, Option[StoredRelationship]] =
      Right(rs.get(id))
  }

  // ---- retained fakes, seeding and observation --------------------------------------------------

  val zones: ZoneMap = TestSupport.zones

  def retrier: Retrier = TestSupport.timing().retrier

  final class Rig {
    val objects = new InMemoryObjectStore
    val neptune = new InMemoryNeptune(objects)
    val vectors = new InMemoryVectorStore(IndexMode.Classic)
    val tables: InMemoryTables = TestSupport.freshTables()

    def loader: VectorLoader = new VectorLoader(vectors, objects, zones, G.VectorBucket, retrier)

    def record(spec: VectorIndexSpec, doc: VectorDocument): VectorRecord =
      loader.record(spec, doc).fold(e => sys.error(e.mkString("; ")), identity)

    def seedGraph(input: NeptuneLoadInput): Unit = {
      val r = new NeptuneGraphLoader(objects, zones, neptune, neptune, retrier).load(input)
      if (!r.loaded) sys.error("graph seed failed: " + r.state)
    }

    /** Test-only seeding (WO-7C-4): provision the index and its binding v2, then load through the
      * consume-only loader. All through the raw fakes, before observation.
      */
    def seedVectors(spec: VectorIndexSpec, docs: Vector[VectorDocument]): Unit = {
      Provisioning.provision(vectors, objects, zones, spec)
      val r = loader.load(spec, docs)
      val all = Vector(r.binding, r.index) ++ r.vectors
      if (!all.forall(_.outcome.succeeded)) sys.error("vector seed failed: " + all)
    }

    def putRaw(spec: VectorIndexSpec, rec: VectorRecord): Unit =
      vectors.putVectors(G.VectorBucket, spec.indexName, Vector(rec)) match {
        case Right(_) => ()
        case Left(f)  => sys.error("raw put failed: " + f)
      }

    /** Starts observation: every later call through the returned ports is logged. */
    def observe(
        graphReads: Option[GraphReadPort] = None,
        getVectorsScript: Map[Int, Either[StoreFailure, Vector[VectorRecord]]] = Map.empty
    ): Observed = new Observed(this, graphReads, getVectorsScript)
  }

  final class Observed(
      val rig: Rig,
      graphReads: Option[GraphReadPort],
      script: Map[Int, Either[StoreFailure, Vector[VectorRecord]]]
  ) {
    val log = new CallLog
    val objects = new SpyObjects(rig.objects, log)
    val neptune = new SpyNeptune(rig.neptune, graphReads.getOrElse(rig.neptune), log)
    val vectors = new SpyVectors(rig.vectors, log, script)
    val tables = new SpyTables(rig.tables, log)
    val guard = new PreWriteGuard(neptune, vectors, objects, zones, G.VectorBucket)

    // Backend counters at the start of observation, as secondary evidence beside the log.
    val objectPutsBefore: Int = rig.objects.putCallCount
    val vectorPutsBefore: Int = rig.vectors.putCallCount
    val jobsBefore: Int = rig.neptune.jobHistory.size
    val indexesBefore: Vector[String] = rig.vectors.indexNames(G.VectorBucket)
    val objectsBefore: Vector[(ObjectRef, ByteContent)] = rig.objects.snapshot
  }

  // ---- the local driver --------------------------------------------------------------------------

  final case class WriteStepResult(
      graph: Option[NeptuneLoadReport],
      vectors: Vector[VectorLoadReport]
  )

  final case class Driven(outcome: PreWriteOutcome, write: Option[WriteStepResult])

  /** Guard first; only on Passed, ONE recording write step: a marker, then the real per-store
    * loaders through the same spied ports. This is a local demonstration, not production wiring.
    */
  def drive(o: Observed, plan: PreWritePlan): Driven = {
    val outcome = o.guard.check(plan)
    if (!outcome.passed) Driven(outcome, None)
    else {
      o.log.add(CallKind.Marker, "write-step", plan.loadRun.value)
      val graph =
        plan.graph.map(
          new NeptuneGraphLoader(o.objects, zones, o.neptune, o.neptune, retrier).load(_)
        )
      // WO-7C-4: the loader is consume-only, so this local write step first provisions each index
      // (test-only P12/P14 stand-in, idempotent) through the same spied ports, then loads.
      val vectors = plan.vectors.map { p =>
        Provisioning.provision(o.vectors, o.objects, zones, p.spec)
        new VectorLoader(o.vectors, o.objects, zones, G.VectorBucket, retrier)
          .load(p.spec, p.documents)
      }
      Driven(outcome, Some(WriteStepResult(graph, vectors)))
    }
  }

  def assertZeroWrites(o: Observed): Unit = {
    val calls = o.log.calls
    val bad = calls.filter(_.kind != CallKind.Read)
    assert(bad.isEmpty, "non-read calls: " + bad)
    MutatingOps.foreach(op => assert(!calls.exists(_.op == op), op))
    assert(o.rig.objects.putCallCount == o.objectPutsBefore)
    assert(o.rig.vectors.putCallCount == o.vectorPutsBefore)
    assert(o.rig.neptune.jobHistory.size == o.jobsBefore)
    assert(o.rig.vectors.indexNames(G.VectorBucket) == o.indexesBefore)
    assert(o.rig.objects.snapshot == o.objectsBefore)
  }

  /** For every index read with getVectors, its getIndex came first. */
  def assertGetIndexFirst(log: Log): Unit = assertGetIndexFirst(log.calls)
  def assertGetIndexFirst(log: CallLog): Unit = assertGetIndexFirst(log.calls)
  private def assertGetIndexFirst(calls: Vector[Call]): Unit = {
    val names =
      calls.filter(_.op == "vectors.getVectors").map(_.detail.takeWhile(_ != ' ')).distinct
    assert(names.nonEmpty)
    names.foreach { n =>
      val index = calls.indexWhere(c => c.op == "vectors.getIndex" && c.detail == n)
      val firstGet =
        calls.indexWhere(c => c.op == "vectors.getVectors" && c.detail.startsWith(n + " "))
      assert(index >= 0 && index < firstGet, n)
    }
  }

  /** The call log, with consecutive calls of one operation and target collapsed into `xN`. */
  def trace(log: CallLog): String = {
    val labels = log.calls.map { c =>
      val target = c.op match {
        case "neptune.node" | "neptune.relationship" | "s3.putIfAbsent" => ""
        case _                                                          => " " + c.detail
      }
      c.kind.toString.toUpperCase + " " + c.op + target
    }
    labels
      .foldLeft(Vector.empty[(String, Int)]) { (acc, l) =>
        acc.lastOption match {
          case Some((last, n)) if last == l => acc.init :+ (l -> (n + 1))
          case _                            => acc :+ (l -> 1)
        }
      }
      .map((l, n) => if (n == 1) l else l + " x" + n)
      .mkString(" -> ")
  }

  // ---- fixture plans ------------------------------------------------------------------------------

  val run2: RunId =
    RunId
      .format(IdHash.sha256(Utf8.encode("synthetic/phase7c/run-2")).take(RunId.ByteLength))
      .fold(e => sys.error(e.mkString("; ")), identity)

  val profileSpec: VectorIndexSpec = G.spec(VectorIndexKind.ResearcherProfile)
  val abstractSpec: VectorIndexSpec = G.spec(VectorIndexKind.PaperAbstract)
  val topicSpec: VectorIndexSpec = G.spec(VectorIndexKind.TopicInstitutionSummary)

  val TopicPlanSize = 150

  /** A synthetic topic-summary document: its subject is a topicId, which is not a Neptune node. */
  def topicDoc(ordinal: Int, run: RunId = F.runId): VectorDocument = {
    val text = "Synthetic topic summary part " + ordinal + " for storage tests only."
    val chunk = StableIds
      .chunkId(
        G.syntheticTopicId,
        F.Snapshot,
        VectorIndexKind.TopicInstitutionSummary.documentType,
        None,
        IdHash.textHash(text)
      )
      .fold(e => sys.error(e.mkString("; ")), identity)
    VectorDocument(
      VectorIndexKind.TopicInstitutionSummary,
      Vector(G.syntheticTopicId),
      F.window,
      ordinal,
      chunk,
      text,
      SourceType.Dblp,
      Map("topicId" -> MetaValue.Str(G.syntheticTopicId)),
      run,
      F.syntheticVector(chunk.value)
    )
  }

  lazy val topicDocs: Vector[VectorDocument] = (0 until TopicPlanSize).toVector.map(topicDoc(_))
  lazy val topicPart: VectorPlanPart = VectorPlanPart(topicSpec, topicDocs)

  def topicKey(ordinal: Int): String =
    VectorKeys.key(topicDoc(ordinal)).fold(e => sys.error(e), identity)

  lazy val profileKey: String = VectorKeys.key(G.profileAlpha).fold(e => sys.error(e), identity)

  /** The fixture graph, the two researcher profiles, optional middle parts, then 150 topic docs. */
  def mixedPlan(middle: VectorPlanPart*): PreWritePlan =
    PreWritePlan(
      F.runId,
      Some(G.neptuneInput()),
      Vector(VectorPlanPart(profileSpec, Vector(G.profileAlpha, G.profileBeta))) ++ middle :+
        topicPart
    )

  def graphPlan(input: NeptuneLoadInput = G.neptuneInput()): PreWritePlan =
    PreWritePlan(F.runId, Some(input), Vector.empty)

  def vectorPlan(parts: VectorPlanPart*): PreWritePlan = PreWritePlan(F.runId, None, parts.toVector)

  lazy val parsed: Vector[ParsedFile] =
    G.loadFiles.map(f =>
      LoadFileParser.parse(f.fileName, f.content).fold(e => sys.error(e.mkString("; ")), identity)
    )
  lazy val plannedNodes: Vector[NodeRow] =
    parsed.collect { case ParsedFile.NodeFile(_, _, rows) => rows }.flatten
  lazy val plannedRels: Vector[RelationshipRow] =
    parsed.collect { case ParsedFile.RelationshipFile(_, _, rows) => rows }.flatten

  lazy val researcherRow: NodeRow = plannedNodes.find(_.label == NodeClass.Researcher.wire).get
  lazy val snapshotRow: NodeRow = plannedNodes.find(_.label == NodeClass.DatasetSnapshot.wire).get
  lazy val coauthorRow: RelationshipRow =
    plannedRels.find(_.relType == EdgeClass.CoauthoredWith.wire).get

  def node(r: NodeRow): StoredNode = StoredNode(r.id, r.label, r.properties)
  def rel(r: RelationshipRow): StoredRelationship =
    StoredRelationship(r.id, r.relType, r.start, r.end, r.properties)
  def str(s: String): PropertyValue = PropertyValue.string(s)

  /** Checks the fixture graph plan against a seeded graph, through the spies. */
  def graphOnly(
      nodes: Vector[StoredNode] = Vector.empty,
      rels: Vector[StoredRelationship] = Vector.empty
  ): (PreWriteOutcome, Observed) = {
    val o = (new Rig).observe(graphReads = Some(new SeededGraph(nodes, rels)))
    (o.guard.check(graphPlan()), o)
  }

  /** (kind, subject) of every finding: refusals, or read failures then refusals. */
  def kindsOf(out: PreWriteOutcome): Vector[(FindingKind, String)] = out match {
    case PreWriteOutcome.Refused(fs, _)        => fs.map(f => f.kind -> f.subject)
    case PreWriteOutcome.ReadFailed(fs, rs, _) => (fs ++ rs).map(f => f.kind -> f.subject)
    case other                                 => sys.error("expected findings, got " + other)
  }
}
