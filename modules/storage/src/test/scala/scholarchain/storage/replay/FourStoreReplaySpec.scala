package scholarchain.storage.replay

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.fixture.GraphAndVectorFixture as G
import scholarchain.storage.fixture.SyntheticFixture as F
import scholarchain.storage.fixture.TestSupport
import scholarchain.storage.neptune.*
import scholarchain.storage.s3.*
import scholarchain.storage.replay.StageHarness as H

/** The Phase 7A replay and partial-failure experiment, LOCAL FIXTURE RESULTS only.
  *
  * For each of the four stores: (1) clean load; (2) identical repeat; (3) a load interrupted after
  * a known subset of writes; (4) recovery with a fresh loader over the retained backend; (5) a
  * further replay; (6) a persisted write whose acknowledgement is lost. Then the cross-store
  * publication rule under partial success. Every load builds a NEW loader; only the fake backends
  * are retained, so idempotency comes from backend state and conditions.
  *
  * Where expectations come from: write counts, completion states, evidence and ledger states are
  * stated here. Key sets and content hashes (rows labelled "idempotency") are computed by the code
  * under test (builders, serializers, record constructors) over a clean input, so they prove that
  * repeats and recoveries converge to the clean state, not that the clean state is correct; content
  * correctness comes from the golden files and the independent adversarial suites.
  *
  * The whole experiment runs once, lazily, whichever test runs first; every test reads the same
  * rows, so no test depends on another test's order. The report test runs the experiment a second
  * time from fresh backends and requires the same report bytes.
  *
  * The suite writes `target/phase7a/replay/four-store-replay.json` and `.md` under
  * `modules/storage`.
  */
class FourStoreReplaySpec extends AnyFunSuite {

  private type Rows = scala.collection.mutable.Builder[ReplayRow, Vector[ReplayRow]]

  private final case class StepResult(counts: WriteCounts, extras: Vector[(String, String)])

  private trait Store {
    def name: String
    def prepare(b: Backends): Unit
    def load(b: Backends): StepResult
    def interrupt(b: Backends): Unit
    def clearFaults(b: Backends): Unit
    def loseAck(b: Backends): Unit
    def lines(b: Backends): Vector[(String, String)]
    def completion(b: Backends): String
    def evidence(b: Backends): String
    def expectedLines: Vector[(String, String)]
    def expectedCompletion: String
    def partialCompletion: String
    def expectedEvidence: String
    def counts: Map[String, WriteCounts]
    def extras: Map[String, Vector[(String, String)]]
    def partialCount: Int
  }

  private def digest(lines: Vector[(String, String)]): String =
    ContentHash.ofText(
      lines.sortBy(_._1)(UnsignedUtf8.ordering).map { case (k, v) => k + " " + v }.mkString("\n")
    )

  private val Clean = "1 clean load"
  private val Repeat = "2 identical repeat"
  private val Interrupted = "3 interrupted load"
  private val Recovery = "4 recovery, fresh loader"
  private val Replay = "5 further replay"
  private val LostAck = "6 lost acknowledgement"

  private val KeySetMetric = "stable key set (idempotency; expected from the code under test)"
  private val ContentMetric =
    "canonical content hash (idempotency; expected from the code under test)"

  private def observe(
      rows: Rows,
      s: Store,
      b: Backends,
      step: String,
      result: Either[String, StepResult]
  ): Unit = {
    def row(metric: String, expected: String, actual: String) =
      rows += ReplayRow(s.name, step, metric, expected, actual)
    val actualLines = s.lines(b)
    val expected = s.expectedLines
    result match {
      case Right(r) =>
        row(
          "created/unchanged/rejected/retried/failed",
          ReplayReport.counts(s.counts(step)),
          ReplayReport.counts(r.counts)
        )
        val wantExtras = s.extras.getOrElse(step, Vector.empty).toMap
        r.extras.foreach { case (m, v) => row(m, wantExtras.getOrElse(m, "<no expectation>"), v) }
        row("logical count", expected.size.toString, actualLines.size.toString)
        row(
          KeySetMetric,
          ReplayReport.keySetDigest(expected.map(_._1)),
          ReplayReport.keySetDigest(actualLines.map(_._1))
        )
        row(ContentMetric, digest(expected), digest(actualLines))
        row("completion", s.expectedCompletion, s.completion(b))
        row("evidence pointer -> supporting works", s.expectedEvidence, s.evidence(b))
      case Left(observedOutcome) =>
        row("outcome", "interrupted (SimulatedCrash)", observedOutcome)
        row("logical count", s.partialCount.toString, actualLines.size.toString)
        val subset = actualLines.forall(expected.contains)
        row(
          "stored items are a subset of the clean state, each with clean content",
          "yes",
          if (subset) "yes" else "NO"
        )
        row("completion", s.partialCompletion, s.completion(b))
        row("evidence pointer -> supporting works", "unresolved", s.evidence(b))
    }
  }

  private def experiment(rows: Rows, s: Store): Unit = {
    val a = new Backends
    s.prepare(a)
    observe(rows, s, a, Clean, Right(s.load(a)))
    observe(rows, s, a, Repeat, Right(s.load(a)))

    val b = new Backends
    s.prepare(b)
    s.interrupt(b)
    val interrupted =
      try {
        s.load(b)
        "completed without a crash"
      } catch { case _: SimulatedCrash => "interrupted (SimulatedCrash)" }
    observe(rows, s, b, Interrupted, Left(interrupted))
    s.clearFaults(b)
    observe(rows, s, b, Recovery, Right(s.load(b)))
    observe(rows, s, b, Replay, Right(s.load(b)))

    val c = new Backends
    s.prepare(c)
    s.loseAck(c)
    observe(rows, s, c, LostAck, Right(s.load(c)))
  }

  private def assertStore(name: String): Unit = {
    val mine = firstRun.filter(_.store == name)
    assert(mine.nonEmpty, name + ": no rows")
    val bad = mine.filterNot(_.matches)
    assert(bad.isEmpty, bad.mkString("\n"))
  }

  private val fullWorks = H.expectedWorks

  // ---- S3 ----------------------------------------------------------------------------------------

  private object S3Store extends Store {
    val name = "S3"
    private val plan = F.plan()
    def prepare(b: Backends): Unit = ()
    def load(b: Backends): StepResult = StepResult(H.loadS3(b).counts, Vector.empty)
    def interrupt(b: Backends): Unit = b.objects.faults.crashAfterPersists(3)
    def clearFaults(b: Backends): Unit = b.objects.faults.clear()
    def loseAck(b: Backends): Unit =
      b.objects.faults.inject("s3.put", Fault.LoseAcknowledgement)(_.contains("/works/"))
    def lines(b: Backends): Vector[(String, String)] = b.objects.snapshot.map { case (r, c) =>
      r.toString -> c.checksum
    }
    lazy val expectedLines: Vector[(String, String)] = {
      val manifest = plan.manifest.toOption.get
      val mKey = ArtifactKeys.manifestRelativeKey(F.runId)
      val pointer =
        CompletionPointer(F.runId, mKey, manifest.bytes.checksum, manifest.artifacts.size.toLong)
      plan.artifacts.map(a =>
        ArtifactKeys.ref(H.zones, a.id.zone, plan.relativeKeyOf(a)).toString -> a.content.checksum
      ) ++
        Vector(
          ArtifactKeys.ref(H.zones, LogicalZone.Reports, mKey).toString -> manifest.bytes.checksum,
          ArtifactKeys
            .ref(H.zones, LogicalZone.Reports, ArtifactKeys.completionRelativeKey(F.runId))
            .toString ->
            pointer.bytes.checksum
        )
    }
    def completion(b: Backends): String =
      if (H.reader(b).open(F.runId).isRight) "consumable through its completion pointer"
      else "not consumable"
    val expectedCompletion = "consumable through its completion pointer"
    val partialCompletion = "not consumable"
    def evidence(b: Backends): String = H.s3Evidence(b)
    val expectedEvidence: String = fullWorks
    val counts = Map(
      Clean -> WriteCounts(8, 0, 0, 0, 0),
      Repeat -> WriteCounts(0, 8, 0, 0, 0),
      Recovery -> WriteCounts(5, 3, 0, 0, 0),
      Replay -> WriteCounts(0, 8, 0, 0, 0),
      LostAck -> WriteCounts(7, 1, 0, 1, 0)
    )
    val extras = Map.empty[String, Vector[(String, String)]]
    val partialCount = 3
  }

  // ---- Neptune -------------------------------------------------------------------------------------

  private object NeptuneStore extends Store {
    val name = "Neptune"
    def prepare(b: Backends): Unit = assert(H.loadS3(b).published)
    def load(b: Backends): StepResult = {
      val r = H.loadNeptune(b)
      val coauthor = b.graph.allRelationships.filter(_.relType == "COAUTHORED_WITH")
      StepResult(
        r.counts,
        Vector(
          "staged load objects (10 CSV + manifest)" -> ReplayReport.counts(
            WriteCounts.of(r.staged)
          ),
          "COAUTHORED_WITH duplicates and weight" ->
            (s"${coauthor.size} relationship, jointPublicationCount=" +
              coauthor.map(_.properties("jointPublicationCount").text).mkString(","))
        )
      )
    }
    def interrupt(b: Backends): Unit = b.graph.faults.crashAfterPersists(16)
    def clearFaults(b: Backends): Unit = b.graph.faults.clear()
    def loseAck(b: Backends): Unit =
      b.graph.faults.inject("neptune.start", Fault.LoseAcknowledgement)()
    private def nodeLine(id: String, label: String, p: Map[String, PropertyValue]) =
      id -> ("node " + label + " " + UnsignedUtf8
        .sorted(p.toVector.map { case (k, v) => k + "=" + v })
        .mkString(";"))
    private def relLine(r: RelationshipRow) =
      r.id -> ("rel " + r.relType + " " + r.start + "->" + r.end + " " +
        UnsignedUtf8.sorted(r.properties.toVector.map { case (k, v) => k + "=" + v }).mkString(";"))
    def lines(b: Backends): Vector[(String, String)] =
      b.graph.allNodes.map(n => nodeLine(n.id, n.label, n.properties)) ++
        b.graph.allRelationships.map(r =>
          relLine(RelationshipRow(r.id, r.start, r.end, r.relType, r.properties))
        )
    lazy val expectedLines: Vector[(String, String)] =
      G.loadFiles.map(f => LoadFileParser.parse(f.fileName, f.content).toOption.get).flatMap {
        case ParsedFile.NodeFile(_, _, rs) => rs.map(n => nodeLine(n.id, n.label, n.properties))
        case ParsedFile.RelationshipFile(_, _, rs) => rs.map(relLine)
      }
    def completion(b: Backends): String = s"${b.graph.loadedFileRefs.size}/10 load files loaded"
    val expectedCompletion = "10/10 load files loaded"
    val partialCompletion = "5/10 load files loaded"
    def evidence(b: Backends): String = H.neptuneEvidence(b)
    val expectedEvidence: String = fullWorks + "; Work nodes AUTHORED by both endpoints"
    val counts = Map(
      Clean -> WriteCounts(10, 0, 0, 0, 0),
      Repeat -> WriteCounts(0, 10, 0, 0, 0),
      Recovery -> WriteCounts(5, 5, 0, 0, 0),
      Replay -> WriteCounts(0, 10, 0, 0, 0),
      LostAck -> WriteCounts(0, 10, 0, 1, 0)
    )
    private val one =
      "COAUTHORED_WITH duplicates and weight" -> "1 relationship, jointPublicationCount=2"
    val extras = Map(
      Clean -> Vector(
        "staged load objects (10 CSV + manifest)" -> ReplayReport.counts(
          WriteCounts(11, 0, 0, 0, 0)
        ),
        one
      ),
      Repeat -> Vector(
        "staged load objects (10 CSV + manifest)" -> ReplayReport.counts(
          WriteCounts(0, 11, 0, 0, 0)
        ),
        one
      ),
      Recovery -> Vector(
        "staged load objects (10 CSV + manifest)" -> ReplayReport.counts(
          WriteCounts(0, 11, 0, 0, 0)
        ),
        one
      ),
      Replay -> Vector(
        "staged load objects (10 CSV + manifest)" -> ReplayReport.counts(
          WriteCounts(0, 11, 0, 0, 0)
        ),
        one
      ),
      LostAck -> Vector(
        "staged load objects (10 CSV + manifest)" -> ReplayReport.counts(
          WriteCounts(11, 0, 0, 0, 0)
        ),
        one
      )
    )
    val partialCount = 16
  }

  // ---- DynamoDB ------------------------------------------------------------------------------------

  private object DynamoStore extends Store {
    val name = "DynamoDB"
    private val tables = Vector(
      LogicalTable.EntityLinkCache,
      LogicalTable.ArtifactRegistry,
      LogicalTable.EvidenceBundle
    )
      .map(TestSupport.tableNames(_))
    def prepare(b: Backends): Unit = assert(H.loadS3(b).published)
    def load(b: Backends): StepResult =
      StepResult(WriteCounts.of(H.loadDynamo(b).fold(m => fail(m), identity)), Vector.empty)
    def interrupt(b: Backends): Unit = b.tables.faults.crashAfterPersists(5)
    def clearFaults(b: Backends): Unit = b.tables.faults.clear()
    def loseAck(b: Backends): Unit =
      b.tables.faults.inject("ddb.put", Fault.LoseAcknowledgement)(
        _.contains("ARTIFACT#graph#coauthor-supporting-works")
      )
    def lines(b: Backends): Vector[(String, String)] =
      tables.flatMap(t =>
        b.tables
          .items(t)
          .map(i => (t + " " + i.keyText) -> i.string("contentHash").getOrElse("<none>"))
      )
    lazy val expectedLines: Vector[(String, String)] = {
      val s = H.dynamoStores(new Backends)
      def name(t: LogicalTable) = TestSupport.tableNames(t)
      H.linkEntries.map(e =>
        (name(LogicalTable.EntityLinkCache) + " " + s.links
          .key(e.mentionId, e.policyVersion)) -> e.contentHash
      ) ++
        H.registryEntries.map(e =>
          (name(LogicalTable.ArtifactRegistry) + " " + s.registry
            .key(e.artifactId, e.runId)) -> e.contentHash
        ) ++
        Vector(
          (name(LogicalTable.EvidenceBundle) + " " + s.bundles.key(F.queryId, F.bundle.bundleId)) ->
            ContentHash.ofText(EvidenceBundle.write(F.bundle))
        )
    }
    def completion(b: Backends): String = s"${H.dynamoReadable(b)}/13 items readable and valid"
    val expectedCompletion = "13/13 items readable and valid"
    val partialCompletion = "5/13 items readable and valid"
    def evidence(b: Backends): String = H.dynamoEvidence(b)
    val expectedEvidence: String = fullWorks
    val counts = Map(
      Clean -> WriteCounts(13, 0, 0, 0, 0),
      Repeat -> WriteCounts(0, 13, 0, 0, 0),
      Recovery -> WriteCounts(8, 5, 0, 0, 0),
      Replay -> WriteCounts(0, 13, 0, 0, 0),
      LostAck -> WriteCounts(12, 1, 0, 1, 0)
    )
    val extras = Map.empty[String, Vector[(String, String)]]
    val partialCount = 5
  }

  // ---- S3 Vectors ----------------------------------------------------------------------------------

  private object VectorStore extends Store {
    val name = "S3 Vectors"
    private val indexes = G.replayLoads.map(_._1.indexName)
    def prepare(b: Backends): Unit = assert(H.loadS3(b).published)
    def load(b: Backends): StepResult = {
      val reports = H.loadVectors(b)
      StepResult(
        reports.map(_.counts).foldLeft(WriteCounts.zero)(_ + _),
        Vector(
          "text objects in ordinary S3" -> ReplayReport.counts(
            reports.map(_.textCounts).foldLeft(WriteCounts.zero)(_ + _)
          )
        )
      )
    }
    def interrupt(b: Backends): Unit = b.vectors.faults.crashAfterPersists(3)
    def clearFaults(b: Backends): Unit = b.vectors.faults.clear()
    def loseAck(b: Backends): Unit =
      b.vectors.faults.inject("vectors.put", Fault.LoseAcknowledgement)(_ == "paper-abstract-v1")
    def lines(b: Backends): Vector[(String, String)] =
      indexes.flatMap(i =>
        b.vectors.vectorsOf(G.VectorBucket, i).map(r => (i + " " + r.key) -> r.contentHash)
      )
    lazy val expectedLines: Vector[(String, String)] = H.expectedVectors.map { case (i, r) =>
      (i + " " + r.key) -> r.contentHash
    }
    def completion(b: Backends): String =
      s"${H.vectorsResolvable(b)}/5 vectors stored identically, text resolved by hash"
    val expectedCompletion = "5/5 vectors stored identically, text resolved by hash"
    val partialCompletion = "3/5 vectors stored identically, text resolved by hash"
    def evidence(b: Backends): String = H.vectorEvidence(b)
    val expectedEvidence: String = fullWorks
    val counts = Map(
      Clean -> WriteCounts(5, 0, 0, 0, 0),
      Repeat -> WriteCounts(0, 5, 0, 0, 0),
      Recovery -> WriteCounts(2, 3, 0, 0, 0),
      Replay -> WriteCounts(0, 5, 0, 0, 0),
      LostAck -> WriteCounts(3, 2, 0, 2, 0)
    )
    private def text(c: WriteCounts) = Vector(
      "text objects in ordinary S3" -> ReplayReport.counts(c)
    )
    val extras = Map(
      Clean -> text(WriteCounts(5, 0, 0, 0, 0)),
      Repeat -> text(WriteCounts(0, 5, 0, 0, 0)),
      Recovery -> text(WriteCounts(1, 4, 0, 0, 0)),
      Replay -> text(WriteCounts(0, 5, 0, 0, 0)),
      LostAck -> text(WriteCounts(5, 0, 0, 0, 0))
    )
    val partialCount = 3
  }

  test("S3: clean, repeat, interrupted, recovery, replay, lost acknowledgement") {
    assertStore(S3Store.name)
  }

  test("Neptune: clean, repeat, interrupted, recovery, replay, lost acknowledgement") {
    assertStore(NeptuneStore.name)
  }

  test("DynamoDB: clean, repeat, interrupted, recovery, replay, lost acknowledgement") {
    assertStore(DynamoStore.name)
  }

  test("S3 Vectors: clean, repeat, interrupted, recovery, replay, lost acknowledgement") {
    assertStore(VectorStore.name)
  }

  // ---- cross-store -------------------------------------------------------------------------------

  private val Cross = "Cross-store"

  private def crossRow(
      rows: Rows,
      step: String,
      metric: String,
      expected: String,
      actual: String
  ): Unit =
    rows += ReplayRow(Cross, step, metric, expected, actual)

  private def actions(r: GuardedRunReport): String = {
    val stages = r.dispatch.map(_.stages).getOrElse(Vector.empty)
    if (stages.isEmpty) "no stage loaded"
    else stages.map(a => a.store.wire + " " + a.action).mkString("; ")
  }

  private def published(b: Backends): String =
    H.coordinator(b).isPublished(H.ledgerEntry) match {
      case Right(true)  => "consumable"
      case Right(false) => "not consumable"
      case Left(m)      => "unreadable: " + m
    }

  private val allVerified =
    "run PUBLISHED; S3 VERIFIED, NEPTUNE VERIFIED, S3_VECTORS VERIFIED, DYNAMODB VERIFIED"

  /** One run through the production entry point `GuardedRunCoordinator.execute` (WO-7C-3). */
  private def publish(b: Backends): Either[String, GuardedRunReport] =
    try Right(H.execute(b))
    catch { case _: SimulatedCrash => Left("interrupted (SimulatedCrash)") }

  private def outcome(r: Either[String, GuardedRunReport]): String =
    r.fold(identity, x => if (x.published) "published" else "not published: " + x.outcome)

  private def pointerOutcome(r: Either[String, GuardedRunReport]): String =
    r.toOption.flatMap(_.pointer).map(_.outcome.toString).getOrElse("not written")

  private def crossStore(rows: Rows): Unit = {
    def crossRow(step: String, metric: String, expected: String, actual: String): Unit =
      this.crossRow(rows, step, metric, expected, actual)
    val pointerKey = H.coordinator(new Backends).pointerRef(F.runId).toString

    // A: clean, then identical replay.
    val a = new Backends
    val clean = publish(a)
    crossRow("A1 clean publication", "outcome", "published", outcome(clean))
    crossRow(
      "A1 clean publication",
      "stage actions",
      "S3 loaded from PENDING; NEPTUNE loaded from PENDING; S3_VECTORS loaded from PENDING; DYNAMODB loaded from PENDING",
      clean.fold(identity, actions)
    )
    crossRow("A1 clean publication", "ledger", allVerified, H.ledgerStates(a))
    crossRow(
      "A1 clean publication",
      "last object written",
      pointerKey,
      a.objects.persistOrder.last.toString
    )
    crossRow("A1 clean publication", "publication pointer", "Created", pointerOutcome(clean))
    crossRow("A1 clean publication", "run", "consumable", published(a))
    val graphLines = NeptuneStore.lines(a)
    crossRow(
      "A1 clean publication",
      "Neptune content hash (idempotency; expected from the code under test)",
      digest(NeptuneStore.expectedLines),
      digest(graphLines)
    )
    crossRow(
      "A1 clean publication",
      "DynamoDB content hash (idempotency; expected from the code under test)",
      digest(DynamoStore.expectedLines),
      digest(DynamoStore.lines(a))
    )
    crossRow(
      "A1 clean publication",
      "S3 Vectors content hash (idempotency; expected from the code under test)",
      digest(VectorStore.expectedLines),
      digest(VectorStore.lines(a))
    )
    val again = publish(a)
    crossRow("A2 identical replay", "outcome", "published", outcome(again))
    crossRow(
      "A2 identical replay",
      "stage actions",
      "no stage loaded",
      again.fold(identity, actions)
    )
    crossRow("A2 identical replay", "publication pointer", "Unchanged", pointerOutcome(again))

    // B: a crash inside the S3_VECTORS stage, then recovery with a fresh coordinator.
    val b = new Backends
    b.vectors.faults.crashAfterPersists(1)
    val crashed = publish(b)
    crossRow(
      "B1 crash in S3_VECTORS stage",
      "outcome",
      "interrupted (SimulatedCrash)",
      outcome(crashed)
    )
    crossRow(
      "B1 crash in S3_VECTORS stage",
      "ledger",
      "run LOADING; S3 VERIFIED, NEPTUNE VERIFIED, S3_VECTORS LOADING, DYNAMODB PENDING",
      H.ledgerStates(b)
    )
    crossRow("B1 crash in S3_VECTORS stage", "run", "not consumable", published(b))
    b.vectors.faults.clear()
    val recovered = publish(b)
    crossRow("B2 recovery", "outcome", "published", outcome(recovered))
    crossRow(
      "B2 recovery",
      "stage actions",
      "S3 skipped: VERIFIED; NEPTUNE skipped: VERIFIED; S3_VECTORS loaded from LOADING; DYNAMODB loaded from PENDING",
      recovered.fold(identity, actions)
    )
    crossRow("B2 recovery", "ledger", allVerified, H.ledgerStates(b))
    crossRow("B2 recovery", "run", "consumable", published(b))
    crossRow(
      "B2 recovery",
      "S3 Vectors content hash (idempotency; expected from the code under test)",
      digest(VectorStore.expectedLines),
      digest(VectorStore.lines(b))
    )

    // C: a permanent failure in the NEPTUNE stage, then recovery.
    val c = new Backends
    c.graph.faults.inject("neptune.start", Fault.FailBefore(FailureClass.PermanentValidation))()
    val failed = publish(c)
    crossRow(
      "C1 NEPTUNE stage fails",
      "outcome",
      "not published",
      outcome(failed).takeWhile(_ != ':')
    )
    crossRow(
      "C1 NEPTUNE stage fails",
      "ledger",
      "run FAILED; S3 VERIFIED, NEPTUNE FAILED, S3_VECTORS PENDING, DYNAMODB PENDING",
      H.ledgerStates(c)
    )
    crossRow("C1 NEPTUNE stage fails", "run", "not consumable", published(c))
    val retried = publish(c)
    crossRow("C2 recovery", "outcome", "published", outcome(retried))
    crossRow(
      "C2 recovery",
      "stage actions",
      "S3 skipped: VERIFIED; NEPTUNE loaded from FAILED; S3_VECTORS loaded from PENDING; DYNAMODB loaded from PENDING",
      retried.fold(identity, actions)
    )
    crossRow("C2 recovery", "ledger", allVerified, H.ledgerStates(c))

    // D: a crash after PUBLISHED and before the pointer.
    val d = new Backends
    d.objects.faults.inject("s3.put", Fault.Crash)(_.endsWith("/_PUBLISHED.json"))
    val noPointer = publish(d)
    crossRow(
      "D1 crash before the pointer",
      "outcome",
      "interrupted (SimulatedCrash)",
      outcome(noPointer)
    )
    crossRow("D1 crash before the pointer", "ledger", allVerified, H.ledgerStates(d))
    crossRow("D1 crash before the pointer", "run", "not consumable", published(d))
    val finished = publish(d)
    crossRow("D2 recovery", "outcome", "published", outcome(finished))
    crossRow("D2 recovery", "stage actions", "no stage loaded", finished.fold(identity, actions))
    crossRow("D2 recovery", "publication pointer", "Created", pointerOutcome(finished))
    crossRow("D2 recovery", "run", "consumable", published(d))
  }

  /** Runs the whole experiment from fresh backends and returns its rows in a fixed order. */
  private def runAll(): Vector[ReplayRow] = {
    val rows: Rows = Vector.newBuilder[ReplayRow]
    Vector(S3Store, NeptuneStore, DynamoStore, VectorStore).foreach(s => experiment(rows, s))
    crossStore(rows)
    rows.result()
  }

  private lazy val firstRun: Vector[ReplayRow] = runAll()

  test("cross-store publication: pointer last, recovery after partial success, replay") {
    assertStore(Cross)
  }

  private def report(rows: Vector[ReplayRow]): ReplayReport =
    ReplayReport(
      "Phase 7A four-store replay and partial-failure experiment (LOCAL FIXTURE RESULTS)",
      Vector(
        "Synthetic fixture only; fakes model only the record-003 behaviors each store documents. AWS RESULTS: NOT RUN.",
        "Every load uses a fresh loader over retained fake backends; nothing remembers earlier calls.",
        "Counts: S3 objects (6 artifacts + manifest + completion pointer); Neptune load files; DynamoDB items (6 EntityLinkCache + 6 ArtifactRegistry + 1 EvidenceBundle); S3 Vectors vectors (5 in 3 indexes). retried counts extra attempts.",
        "After a lost acknowledgement the retry finds this load's own write, so created is a lower bound.",
        "Interrupted loads: S3 crash after 3 object writes; Neptune after 16 element inserts; DynamoDB after 5 item writes; S3 Vectors after 3 vector writes (one batch partially applied).",
        "Rows labelled idempotency compare key sets and content hashes whose expected values the code under test computes from a clean input: they show that repeats and recoveries converge to the clean state, not that the clean state is correct."
      ),
      rows
    )

  test("the report is written, deterministic, and every expected value matches") {
    val report = this.report(firstRun)
    assert(
      report.rows.map(_.store).distinct == Vector("S3", "Neptune", "DynamoDB", "S3 Vectors", Cross)
    )
    assert(report.allMatch, report.rows.filterNot(_.matches).mkString("\n"))
    val dir = TestSupport.moduleDir.resolve("target/phase7a/replay")
    Files.createDirectories(dir)
    Files.write(
      dir.resolve("four-store-replay.json"),
      report.toJson.getBytes(StandardCharsets.UTF_8)
    )
    Files.write(
      dir.resolve("four-store-replay.md"),
      report.toMarkdown.getBytes(StandardCharsets.UTF_8)
    )
    val second = this.report(runAll())
    assert(second.toJson == report.toJson, "a second run from fresh backends gives other bytes")
  }
}
