package scholarchain.adversarial.storage

import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest

import scala.collection.mutable.ArrayBuffer

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain.*
import scholarchain.storage.common.*
import scholarchain.storage.dynamodb.*
import scholarchain.storage.replay.*
import scholarchain.storage.s3.*
import scholarchain.storage.vectors.*

import AdversarialStorageSupport.*
import GuardedRunFixtures.*

// Work order T8 (Phase 7C, WO-7C-5): independent adversarial evidence for the binding render and
// verify tool, record 052 section 1 "Required local acceptance evidence" items 1 and 2. The module's
// IndexBindingToolSpec and record 053 were deliberately not read.
//
// The tool runs in process through its real entry point IndexBindingTool.run(args, out, err),
// writing only into a fresh temporary directory under modules/storage/target (build output). File
// lengths and SHA-256 digests are computed independently from disk with java MessageDigest. The
// rendered bytes are seeded RAW at IndexBinding.ref(zones, bucket, indexName) and the index is
// provisioned RAW, both as fixture setup before observation. Both coordinator cases use the same
// spy classes (GuardedRunFixtures) counting at method entry: A coordination (split ledger puts,
// ledger updates, TARGETS, locks), B stage data, P binding writes and createIndex, C pointer.
// A capture layer directly below the observing object spy records the exact bytes each binding
// read returns. LOCAL FIXTURE RESULTS; AWS RESULTS: NOT RUN. Owner of any production defect these
// expose: storage-engineer.
class IndexBindingToolAdversarialSpec extends AnyFunSuite {

  private val runA = runId("binding-tool-run-a")
  private val names = Map(runA.value -> "<A>")
  private val Rel = AdversarialProvisioning.Release
  private val LedgerCreatePuts = 1 + StoreKind.values.size

  /** A valid embedding model (Text.isToken: no whitespace or control characters) that needs JSON
    * escaping: it contains a double quote and a backslash.
    */
  private val EscapedModel = "adv-model-\"q\"\\v1"
  private val ModelJsonLiteral = """"adv-model-\"q\"\\v1""""

  private val toolSpec = VectorIndexSpec(
    VectorIndexKind.TopicInstitutionSummary,
    IndexDefinition(
      "adv-tool-topic-v1",
      VectorLimits.DataType,
      8,
      DistanceMetric.Cosine,
      MetadataSchema.NonFilterableKeys
    ),
    EmbeddingPin(EscapedModel, "adv-tool-config-v1"),
    IndexMode.Classic
  )
  private val decl = AdversarialProvisioning.declaration(toolSpec)
  private val parts = Vector(VectorPlanPart(toolSpec, topicDocs(runA, 0 until 5)))

  // ---- tool invocation and independent digests ----------------------------------------------

  private final case class ToolRun(code: Int, out: String, err: String)

  private def tool(args: String*): ToolRun = {
    val o = new ByteArrayOutputStream
    val e = new ByteArrayOutputStream
    val po = new PrintStream(o, true, StandardCharsets.UTF_8)
    val pe = new PrintStream(e, true, StandardCharsets.UTF_8)
    val code = IndexBindingTool.run(args.toVector, po, pe)
    po.flush()
    pe.flush()
    ToolRun(code, o.toString(StandardCharsets.UTF_8), e.toString(StandardCharsets.UTF_8))
  }

  private def sha256(bytes: Array[Byte]): String =
    "sha256:" + MessageDigest
      .getInstance("SHA-256")
      .digest(bytes)
      .map(b => f"${b & 0xff}%02x")
      .mkString

  /** modules/storage/target, located from the test classes (never a source tree). */
  private lazy val targetDir: Path = {
    val classes = Paths.get(getClass.getProtectionDomain.getCodeSource.getLocation.toURI)
    val target = classes.getParent.getParent
    assert(target.getFileName.toString == "target", target)
    target
  }

  private def q(s: String): String = {
    assert(!s.exists(c => c == '"' || c == '\\' || c < ' '), s)
    "\"" + s + "\""
  }

  /** The synthetic render input: free key order and whitespace, nested generation reordered. */
  private def renderInput: String =
    "{\n   \"embeddingModel\" : " + ModelJsonLiteral + ",\n" +
      "\t\"nonFilterableMetadataKeys\":[ " + MetadataSchema.NonFilterableKeys
        .map(q)
        .mkString(" , ") +
      " ],\"declaredMode\":" + q(toolSpec.mode.wire) + ",\n" +
      "  \"generation\" : { \"fingerprintId\" : " + q(decl.generation.fingerprintId) +
      ", \"logicalIndex\":" + q(decl.generation.logicalIndex) + " },\n" +
      "\"schemaVersion\":" + q(IndexBinding.SchemaVersion) + ", \"releaseId\" :" + q(Rel) + ",\n" +
      "      \"indexName\": " + q(toolSpec.indexName) + ",\"bucket\":" + q(VectorBucket) + ",\n" +
      "\"dimension\" : 8 , \"distanceMetric\":" + q(DistanceMetric.Cosine.wire) + ",\n" +
      "\"dataType\":" + q(VectorLimits.DataType) + ", \"metadataSchema\":" +
      q(MetadataSchema.Version) + ",\n  \"modelFingerprint\":" + q(decl.modelFingerprint) +
      ", \"embeddingConfigRevision\":" + q(toolSpec.embedding.configRevision) +
      ",\n \"logicalIndex\" : " + q(toolSpec.kind.logicalName) + "\n}\n"

  /** Files of one test: the render input, the valid binding and the one-extra-LF copy. */
  private final case class Files3(dir: Path, input: Path, valid: Path, extraLf: Path)

  private def renderFiles(): (Files3, ToolRun, ToolRun) = {
    val dir = Files.createTempDirectory(targetDir, "adv-index-binding-tool-")
    val input = dir.resolve("render-input.json")
    Files.write(input, renderInput.getBytes(StandardCharsets.UTF_8))
    val valid = dir.resolve("binding.json")
    val render = tool("render", input.toString, valid.toString)
    val verify = tool("verify", valid.toString)
    (Files3(dir, input, valid, dir.resolve("binding-extra-lf.json")), render, verify)
  }

  // ---- observed environment -----------------------------------------------------------------

  /** Records the exact bytes every binding read returns, directly below the observing spy. */
  private final class CaptureBindingReads(inner: ObjectStorePort) extends ObjectStorePort {
    val reads: ArrayBuffer[(String, Option[Array[Byte]])] = ArrayBuffer.empty
    def putIfAbsent(ref: ObjectRef, content: ByteContent): Either[StoreFailure, PutOutcome] =
      inner.putIfAbsent(ref, content)
    def get(ref: ObjectRef): Either[StoreFailure, Option[StoredObject]] = {
      val r = inner.get(ref)
      if (isBindingKey(ref.key))
        reads += (ref.key -> r.toOption.flatten.map(_.content.toArray))
      r
    }
    def list(bucket: String, prefix: String, maxKeys: Int): Either[StoreFailure, Vector[String]] =
      inner.list(bucket, prefix, maxKeys)
  }

  /** A fresh run world with a fresh fake ledger: the index is provisioned RAW, and `binding` bytes
    * are seeded RAW at the binding locator, before observation.
    */
  private final class World(binding: Array[Byte]) {
    val b = new GuardedBackends(Vector.empty)
    val g = new GraphTargetWorld("adv-graph-tool", b)
    val capture = new CaptureBindingReads(b.etags)
    val objects = new SpyObjects(capture, b.log) // the same spy class as every other port
    val a: RunSetup = RunSetup(runA, g, Vector(1, 2), parts)
    val ref: ObjectRef = IndexBinding.ref(zones, VectorBucket, toolSpec.indexName)

    AdversarialProvisioning.provision(
      b.vectorStore,
      b.objects,
      zones,
      VectorBucket,
      toolSpec,
      decl = Some(decl),
      writeBinding = false
    )
    assert(
      b.objects.putIfAbsent(ref, ByteContent(binding)).exists(_.isInstanceOf[PutOutcome.Written])
    )
    assert(b.log.all.isEmpty, "fixture setup must stay outside observation")

    val coordinator = new GuardedRunCoordinator(
      b.coordTables,
      tableNames,
      objects,
      zones,
      g.ports,
      b.spyVectors,
      VectorBucket,
      b.time.retrier,
      b.time.clock
    )

    def stages: Vector[PlannedStageLoader] =
      Vector(
        s3Stage(b, runA),
        new GraphStage(g.ports, objects, zones, b.time.retrier, a.input),
        new VectorStage(
          b.spyVectors,
          objects,
          zones,
          VectorBucket,
          b.time.retrier,
          Rel,
          parts,
          Map(toolSpec.indexName -> decl)
        ),
        dynamoStage(b, runA)
      )

    def execute(label: String): (GuardedRunReport, Vector[Call]) = {
      val from = b.log.mark(label)
      val r = coordinator.execute(a.entry, stages, "tool-1", Rel)
      (r, b.log.since(from))
    }
  }

  private final case class CoordSplit(ledgerPuts: Int, ledgerUpdates: Int, targets: Int, locks: Int)

  private def coordSplit(slice: Vector[Call]): CoordSplit = {
    val a = slice.filter(_.group == Group.Coordination)
    val targets = a.filter(_.target.endsWith("| TARGETS"))
    val locks = a.filter(_.target.startsWith("LOCK#"))
    val ledger = a.filter(c => c.target.startsWith("RUN#") && !c.target.endsWith("| TARGETS"))
    assert(targets.size + locks.size + ledger.size == a.size, a)
    CoordSplit(
      ledger.count(_.op == "ddb.putItem"),
      ledger.count(_.op == "ddb.updateItem"),
      targets.size,
      locks.size
    )
  }

  private def accounting(r: GuardedRunReport, slice: Vector[Call]): Tally = {
    val t = tally(slice)
    assert(t.coordination == r.writes.coordination, ("coordination: spy vs report", t, r.writes))
    assert(t.pointer == r.writes.pointerWrites, ("pointer: spy vs report", t, r.writes))
    t
  }

  /** The raw run-targets-v2 bindings[].bindingSha256 values, read below the spies. */
  private def storedBindingSha256(w: World): Vector[String] =
    w.b.tbl
      .getItem(tableNames(LogicalTable.RunLedger), w.coordinator.targetsKey(runA))
      .toOption
      .flatten
      .toVector
      .flatMap(_.get("bindings") match {
        case Some(AttrValue.L(vs)) =>
          vs.collect { case AttrValue.M(m) =>
            m.get("bindingSha256").collect { case AttrValue.S(s) => s }.getOrElse("?")
          }
        case _ => Vector.empty
      })

  // ---- evidence item 1 and item 2 -----------------------------------------------------------

  test("item 1: a rendered binding with JSON escaping verifies, and execute publishes with it") {
    val (f, render, verify) = renderFiles()
    assert(render.code == IndexBindingTool.ExitOk, render)
    assert(verify.code == IndexBindingTool.ExitOk, verify)

    val bytes = Files.readAllBytes(f.valid)
    val length = bytes.length
    val digest = sha256(bytes)
    // The tool's reports carry the same length and digest, computed from the actual bytes.
    assert(render.out.contains("bytes=" + length + " " + digest), render)
    assert(verify.out.contains("bytes=" + length + " " + digest), verify)
    assert(render.err.isEmpty && verify.err.isEmpty, (render.err, verify.err))
    // The escaping value is present, escaped by the shared codec, and round-trips.
    val text = new String(bytes, StandardCharsets.UTF_8)
    assert(text.contains("\"embeddingModel\": " + ModelJsonLiteral), text)
    val parsed = ok(IndexBinding.parse(ByteContent(bytes)).left.map(_.mkString("; ")))
    assert(parsed.embeddingModel == EscapedModel)
    // The file is exactly the binding the release expects for this plan (pretty canonical, LF end).
    assert(
      java.util.Arrays.equals(
        bytes,
        IndexBinding.expected(toolSpec, VectorBucket, Rel, decl).bytes.toArray
      )
    )
    assert(bytes.last == 0x0a.toByte && bytes(bytes.length - 2) != 0x0a.toByte)
    // The input file was not touched by render.
    assert(new String(Files.readAllBytes(f.input), StandardCharsets.UTF_8) == renderInput)

    val w = new World(bytes)
    val (r, slice) = w.execute("item 1: execute with the rendered binding")
    assert(r.outcome == GuardedRunOutcome.Published, r.outcome)
    val t = accounting(r, slice)
    assert(t.provisioning == 0, slice.filter(_.group == Group.Provisioning))
    assert(t.stageData > 0 && t.pointer == 1, t)
    assert(r.writes.stageDispatches == 4)
    // Every binding read returned exactly the file bytes.
    assert(w.capture.reads.nonEmpty)
    w.capture.reads.foreach { case (key, got) =>
      assert(key == w.ref.key, key)
      assert(got.exists(java.util.Arrays.equals(_, bytes)), key)
    }
    // run-targets-v2 pins the independent digest.
    val stored = storedBindingSha256(w)
    assert(stored == Vector(digest), stored)
    val record = ok(w.coordinator.readTargetRecord(runA)).get
    assert(record.recordType == GuardedRunCoordinator.TargetsRecordTypeV2)
    assert(record.pins.map(_.sha256) == Vector(digest))
    assert(ok(w.coordinator.isPublished(runA)))

    info(
      "input:  " + f.input + "\n" +
        "valid:  " + f.valid + "\n" +
        "render: exit " + render.code + " | " + render.out.trim + "\n" +
        "verify: exit " + verify.code + " | " + verify.out.trim + "\n" +
        "independent: bytes=" + length + " " + digest + "\n" +
        "locator: bucket=" + w.ref.bucket + " key=" + w.ref.key + "\n" +
        "binding reads captured: " + w.capture.reads.size + " (all equal to the file bytes)\n" +
        "stored run-targets-v2 bindings[].bindingSha256: " + stored.mkString(", ") + "\n" +
        "A split " + coordSplit(
          slice
        ) + "; " + t + "; stageDispatches=" + r.writes.stageDispatches +
        "\n" + traceOf(slice)
    )
  }

  test("item 2: one extra LF is rejected by verify and refused by execute before dispatch") {
    val (f, render, _) = renderFiles()
    assert(render.code == IndexBindingTool.ExitOk, render)
    val valid = Files.readAllBytes(f.valid)
    Files.write(f.extraLf, valid :+ 0x0a.toByte)
    val bytes = Files.readAllBytes(f.extraLf)
    assert(bytes.length == valid.length + 1)
    assert(java.util.Arrays.equals(bytes.take(valid.length), valid))
    assert(bytes.last == 0x0a.toByte)
    val digest = sha256(bytes)

    val verify = tool("verify", f.extraLf.toString)
    assert(verify.code == IndexBindingTool.ExitInvalid, verify)
    assert(verify.code != 0)
    assert(verify.err.contains("bytes=" + bytes.length + " " + digest), verify)
    assert(verify.out.isEmpty, verify)

    // A fresh run and a fresh fake ledger, otherwise matching inputs, the exact bytes at the
    // same locator, and the index provisioned.
    val w = new World(bytes)
    val (r, slice) = w.execute("item 2: execute with the one-extra-LF binding")
    r.outcome match {
      case GuardedRunOutcome.TargetsRefused(m) => assert(m.contains("canonical"), m)
      case other => fail("the extra-LF binding was not refused before dispatch: " + other)
    }
    val t = accounting(r, slice)
    assert(t.stageData == 0 && t.provisioning == 0 && t.pointer == 0, t)
    assert(r.writes.stageDispatches == 0 && r.dispatch.isEmpty)
    assert(r.acquire.isEmpty && r.guard.isEmpty && r.targets.isEmpty)
    val split = coordSplit(slice)
    assert(split == CoordSplit(LedgerCreatePuts, 0, 0, 0), split)
    assert(w.capture.reads.nonEmpty)
    w.capture.reads.foreach { case (_, got) =>
      assert(got.exists(java.util.Arrays.equals(_, bytes)))
    }
    assert(storedBindingSha256(w).isEmpty)
    assert(w.b.state(runA) == Some(RunState.Planned))
    assert(!ok(w.coordinator.isPublished(runA)))

    info(
      "valid:    " + f.valid + " bytes=" + valid.length + " " + sha256(valid) + "\n" +
        "extra LF: " + f.extraLf + " bytes=" + bytes.length + " " + digest + "\n" +
        "verify: exit " + verify.code + " | " + verify.err.trim.replace("\n", " / ") + "\n" +
        "locator: bucket=" + w.ref.bucket + " key=" + w.ref.key + "\n" +
        "outcome: " + r.outcome + "\n" +
        "A split " + split + "; " + t + "; stageDispatches=" + r.writes.stageDispatches + "\n" +
        traceOf(slice)
    )
  }

  private def traceOf(slice: Vector[Call]): String =
    GuardedRunFixtures.render(Call(Group.Marker, "mark", "trace") +: slice, names)
}
