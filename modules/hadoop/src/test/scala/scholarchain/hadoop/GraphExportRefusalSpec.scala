package scholarchain.hadoop

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{IdHash, RunId, WireJson, WireValue}

import GraphExportTestSupport.*

// J09's refusals, each in its place in the order of 14 B-8 (amended by 16 C-3, C-4, C-8, C-9 and
// 19 S-4, S-5, S-7), and the criterion-6 assertion of 19 S-8: after every refusal, the recursive
// listing under the runRoot parameter is identical before and after (paths, types, sizes, SHA-256),
// and, except for Occupied, the J09 run directory is absent. Every refusal runs no job. Upstreams are
// SYNTHETIC runs of the tracked seed fixture; tampering happens on copies. The count identities of
// steps 7 and 10 are in GraphExportCountIdentitySpec.
class GraphExportRefusalSpec extends AnyFunSuite {

  private lazy val upstream = dblpRun("refuse-up")

  /** Runs one case in a fresh root whose runRoot already holds an unrelated file, and asserts the
    * refusal and 19 S-8. Returns the result.
    */
  private def refused(
      name: String,
      code: String,
      upstreamDir: => Path = upstream.runDir,
      upstreamId: => RunId = upstream.runId,
      snapshot: String = label,
      bounds: GraphExportBounds = testBounds,
      runRootOf: Path => Path = _.resolve("export-runs"),
      occupied: Boolean = false,
      prepare: Path => Unit = _ => (),
      seams: GraphExportSeams = GraphExportSeams.production
  ): GraphExportRunResult = {
    val root = PipelineTestSupport.freshRoot(name)
    val runRoot = runRootOf(root)
    val run = allocate()
    Files.createDirectories(runRoot)
    Files.write(runRoot.resolve("unrelated.txt"), "kept".getBytes("UTF-8"))
    val runDir = runRoot
      .resolve("snapshot=" + snapshot)
      .resolve("run=" + run.value)
      .toAbsolutePath
      .normalize
    prepare(runDir)
    val p = params(root, upstreamDir, upstreamId, snapshot, run = run, bounds = bounds)
      .copy(runRoot = runRoot)
    val before = listing(p.runRoot)
    val r = GraphExportPipeline.run(p, seams)
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(code), r.detail)(r.refusal)
    assert(r.jobs.isEmpty, "a refusal runs no job")
    assertResult(GraphExportPipeline.NotStagedState)(r.exportRunCompletion)
    assert(!r.exportPublished)
    assertResult(before, "S-8: the runRoot listing is unchanged")(listing(p.runRoot))
    if (!occupied) assert(!Files.exists(runDir), "S-8: the J09 run directory is absent")
    r
  }

  private def inner(r: GraphExportRunResult, reason: PublicationRefusal): Unit =
    assertResult(Some(reason.wire), r.detail)(r.innerReason)

  // ---- step 1 -------------------------------------------------------------------------------

  test("step 1 INVALID_PARAMETER, before an unsafe path, an occupied directory and the gate") {
    refused(
      "p-snapshot",
      "INVALID_PARAMETER",
      snapshot = "bad label",
      runRootOf = _.resolve("with space")
    )
    val p0 = params(PipelineTestSupport.freshRoot("p-base"), upstream.runDir, upstream.runId)
    val bad = Vector(
      p0.copy(baseCommit = "abc"),
      p0.copy(baseCommit = "0" * 39 + "G"),
      p0.copy(reducers = 0),
      p0.copy(splitBytes = 0L),
      p0.copy(treeStatement = " "),
      p0.copy(upstream = null),
      p0.copy(bounds = testBounds.copy(maxPartitions = 0)),
      p0.copy(bounds =
        testBounds.copy(maxExportBytes = GraphExportLimits.MaxListedExportBytes + 1L)
      )
    )
    bad.foreach { p =>
      val r = GraphExportPipeline.run(p)
      assertResult(Some("INVALID_PARAMETER"), r.detail)(r.refusal)
      assert(!Files.exists(p.runRoot), "nothing is written")
    }
  }

  test("INFO-5: an unexpected exception before creation is PRECONDITION_FAILED, nothing written") {
    var reached = false
    val r = refused(
      "precondition",
      "PRECONDITION_FAILED",
      seams = GraphExportSeams.production.copy(beforeCreate = (_: Path) => {
        reached = true
        throw new IllegalStateException("pre-creation failure on purpose")
      })
    )
    assert(reached, "the seam ran after every refusal check, before creation")
    assert(r.refusal != Some("INVALID_PARAMETER"))
    assert(r.detail.contains(classOf[IllegalStateException].getName), r.detail)
  }

  test("19 S-5: maxExportBytes equal to the gate's bound passes step 1") {
    refused(
      "p-equal",
      "RUN_DIRECTORY_OCCUPIED",
      bounds = testBounds.copy(maxExportBytes = GraphExportLimits.MaxListedExportBytes),
      occupied = true,
      prepare = dir => Files.createDirectories(dir)
    )
  }

  // ---- steps 2 to 4 -------------------------------------------------------------------------

  test("step 2 UNSAFE_RUN_PATH: the J09 root or the upstream with a space, comma or u-umlaut") {
    refused("u-space", "UNSAFE_RUN_PATH", runRootOf = _.resolve("with space"))
    refused("u-umlaut", "UNSAFE_RUN_PATH", runRootOf = _.resolve("münchen"))
    val comma = PipelineTestSupport.freshRoot("u-comma").resolve("a,b")
    PipelineTestSupport.settledRun(upstream.runDir)
    PipelineTestSupport.copyTree(upstream.runDir, comma)
    refused("u-upstream", "UNSAFE_RUN_PATH", upstreamDir = comma)
  }

  test("step 3 UPSTREAM_SET_INVALID: the J09 run inside the upstream, and the reverse") {
    val copy = copyUpstream(upstream, "nest-a")
    refused(
      "nest-in",
      "UPSTREAM_SET_INVALID",
      upstreamDir = copy,
      runRootOf = _ => copy.resolve("inner")
    )
    // The upstream inside the J09 run directory: decided before the occupancy check.
    var holder: Path = null
    refused(
      "nest-out",
      "UPSTREAM_SET_INVALID",
      upstreamDir = holder,
      occupied = true,
      prepare = dir => {
        holder = dir.resolve("upstream")
        PipelineTestSupport.settledRun(upstream.runDir)
        PipelineTestSupport.copyTree(upstream.runDir, holder)
      }
    )
  }

  test("step 4 RUN_DIRECTORY_OCCUPIED: any existing entry, empty or not, nothing changed") {
    refused(
      "occ-empty",
      "RUN_DIRECTORY_OCCUPIED",
      occupied = true,
      prepare = dir => Files.createDirectories(dir)
    )
    refused(
      "occ-file",
      "RUN_DIRECTORY_OCCUPIED",
      occupied = true,
      prepare = dir => {
        Files.createDirectories(dir.resolve("jvm-tmp"))
        Files.write(dir.resolve("note.txt"), "x".getBytes("UTF-8"))
      }
    )
  }

  test("19 S-4: an existing leaf at creation is RUN_DIRECTORY_OCCUPIED; nothing is written in it") {
    val root = PipelineTestSupport.freshRoot("occ-race")
    val p = params(root, upstream.runDir, upstream.runId)
    val seams = GraphExportSeams.production.copy(beforeCreate = (dir: Path) => {
      Files.createDirectories(dir)
      ()
    })
    val r = GraphExportPipeline.run(p, seams)
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some("RUN_DIRECTORY_OCCUPIED"))(r.refusal)
    assert(r.jobs.isEmpty)
    assertResult(Some(Vector.empty))(listing(r.runDir).map(_.filterNot(_.path.isEmpty)))
  }

  test("19 S-4: any other creation failure is FAILED RUN_DIRECTORY_CREATE_FAILED, no outcome") {
    val root = PipelineTestSupport.freshRoot("create-fail")
    val p = params(root, upstream.runDir, upstream.runId)
    Files.createDirectories(p.runRoot)
    Files.write(p.runRoot.resolve("snapshot=" + label), "a file, not a directory".getBytes("UTF-8"))
    val before = listing(p.runRoot)
    val r = GraphExportPipeline.run(p)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(Some(GraphExportFailure.RunDirectoryCreateFailed))(r.failureReason)
    assert(r.jobs.isEmpty)
    assertResult(before)(listing(p.runRoot))
  }

  // ---- step 5: UPSTREAM_REFUSED, in the gate's order (16 C-3, 19 S-7) ----------------------

  private def tampered(name: String)(edit: Path => Unit): Path = {
    val copy = copyUpstream(upstream, name)
    edit(copy)
    copy
  }

  private def gateRefused(name: String, reason: PublicationRefusal)(edit: Path => Unit): Unit = {
    val copy = tampered(name)(edit)
    inner(refused(name, "UPSTREAM_REFUSED", upstreamDir = copy), reason)
  }

  private def firstPart(dir: Path, job: String, output: String): Path = {
    val out = dir.resolve(job).resolve("output")
    val c = JobCompletionCodec.parse(text(out.resolve("job-completion.json"))).get
    out.resolve(c.files.find(_.path.startsWith(output + "/")).get.path)
  }

  test("step 5 (a) MISSING_RUN_COMPLETION: staged-only or revoked, and a non-DBLP directory") {
    gateRefused("g-missing", PublicationRefusal.MissingRunCompletion)(d =>
      moveAside(d.resolve("run-completion.json"))
    )
    val bare = PipelineTestSupport.freshRoot("g-bare").resolve("not-dblp")
    Files.createDirectories(bare)
    copyFile(upstream.runDir.resolve("run-manifest.json"), bare.resolve("run-manifest.json"))
    inner(
      refused("g-bare", "UPSTREAM_REFUSED", upstreamDir = bare),
      PublicationRefusal.MissingRunCompletion
    )
  }

  test("step 5 (a) MALFORMED_RUN_COMPLETION, WRONG_RUN_ID, WRONG_SNAPSHOT") {
    gateRefused("g-malformed", PublicationRefusal.MalformedRunCompletion)(d =>
      Files.write(d.resolve("run-completion.json"), "{}".getBytes("UTF-8"))
    )
    inner(
      refused("g-runid", "UPSTREAM_REFUSED", upstreamId = allocate()),
      PublicationRefusal.WrongRunId
    )
    gateRefused("g-foreign", PublicationRefusal.WrongRunId)(d =>
      editRunCompletion(d)(_.copy(runId = allocate().value))
    )
    // Mixed snapshots (a): J09's snapshot is not the upstream's label.
    inner(
      refused("g-snapshot", "UPSTREAM_REFUSED", snapshot = "other-label"),
      PublicationRefusal.WrongSnapshot
    )
  }

  test("step 5 (a) COMPLETION_MISMATCH, then the J01 openJob reasons, then the outcome rule") {
    gateRefused("g-j07text", PublicationRefusal.CompletionMismatch)(d =>
      Files.write(
        d.resolve(JobNames.Team).resolve("output").resolve("job-completion.json"),
        (text(d.resolve(JobNames.Team).resolve("output").resolve("job-completion.json")) + " ")
          .getBytes("UTF-8")
      )
    )
    gateRefused("g-j01missing", PublicationRefusal.MissingFile)(d =>
      moveAside(firstPart(d, JobNames.Extract, "works"))
    )
    gateRefused("g-outcome", PublicationRefusal.OutcomeNotSucceeded)(d =>
      editOutcome(d)(setField("outcome", str("FAILED")))
    )
    gateRefused("g-class", PublicationRefusal.OutcomeNotSucceeded)(d =>
      editOutcome(d)(setField("evidenceClass", str("REAL_API_SAMPLE")))
    )
    // 16 C-3: a missing J08 part file and an outside class: the outcome rule comes first.
    gateRefused("g-combined", PublicationRefusal.OutcomeNotSucceeded) { d =>
      moveAside(firstPart(d, JobNames.Pairs, "pairs"))
      editOutcome(d)(setField("evidenceClass", str("REAL_API_SAMPLE")))
    }
    // 19 E2 / 17 L3: an absent top-level teams is the outcome rule's, never C5.
    gateRefused("g-absent-teams", PublicationRefusal.OutcomeNotSucceeded)(d =>
      editOutcome(d) {
        case scholarchain.domain.WireValue.WObject(fs) =>
          scholarchain.domain.WireValue.WObject(fs.filterNot(_._1 == "teams"))
        case other => other
      }
    )
  }

  test("step 5 (b) the J07 and J08 openJob reasons: files step (a) does not re-verify") {
    gateRefused("g-j07hash", PublicationRefusal.WrongHash) { d =>
      val part = firstPart(d, JobNames.Team, "authorships")
      val bytes = Files.readAllBytes(part)
      bytes(bytes.length - 3) = (bytes(bytes.length - 3) ^ 0x01).toByte
      Files.write(part, bytes)
    }
    // Duplicate layer 1: a line appended to the pairs file only.
    gateRefused("g-layer1", PublicationRefusal.WrongSize) { d =>
      val part = firstPart(d, JobNames.Pairs, "pairs")
      Files.write(part, (text(part) + lfLines(part).head + "\n").getBytes("UTF-8"))
    }
    // Duplicate layer 2: pairs and the J08 job completion rewritten; the run completion is not.
    gateRefused("g-layer2", PublicationRefusal.CompletionMismatch) { d =>
      val part = firstPart(d, JobNames.Pairs, "pairs")
      rewritePart(part, text(part) + lfLines(part).head + "\n")
      val out = d.resolve(JobNames.Pairs).resolve("output")
      val c = JobCompletionCodec.parse(text(out.resolve("job-completion.json"))).get
      Files.write(
        out.resolve("job-completion.json"),
        JobCompletionCodec
          .render(
            c.copy(files =
              c.files.map(f =>
                PublishedFile(f.path, Files.size(out.resolve(f.path)), sha(out.resolve(f.path)))
              )
            )
          )
          .getBytes("UTF-8")
      )
    }
  }

  test("step 5 (b) CHAIN_MISMATCH: J07's inputs are not J01's published works") {
    gateRefused("g-chain", PublicationRefusal.ChainMismatch) { d =>
      val path = d.resolve(JobNames.Team).resolve("output").resolve("job-completion.json")
      val c = JobCompletionCodec.parse(text(path)).get
      val changed = JobCompletionCodec.render(
        c.copy(inputs = c.inputs.map(i => i.copy(sha256 = "sha256:" + "0" * 64)))
      )
      Files.write(path, changed.getBytes("UTF-8"))
      editRunCompletion(d)(rc =>
        rc.copy(jobs = rc.jobs.map {
          case (JobNames.Team, _) => JobNames.Team -> IdHash.textHash(changed)
          case other              => other
        })
      )
    }
  }

  test("step 5 (b) the jobs[] check, then the run manifest rules, in order") {
    gateRefused("g-jobs", PublicationRefusal.OutcomeNotSucceeded)(d =>
      editOutcome(d)(setJobField(JobNames.Pairs, "finalState", str("FAILED")))
    )
    gateRefused("g-manifest-missing", PublicationRefusal.MissingRunManifest)(d =>
      moveAside(d.resolve("run-manifest.json"))
    )
    gateRefused("g-manifest-runid", PublicationRefusal.RunManifestMismatch)(d =>
      editRunManifest(d)(setField("runId", str(allocate().value)))
    )
    gateRefused("g-manifest-schema", PublicationRefusal.RunManifestMismatch)(d =>
      editRunManifest(d)(setField("schemaVersion", str("run-manifest-v0")))
    )
    // The exact field set: one field more, or one fewer, is refused (LOW-4: no widening).
    gateRefused("g-manifest-extra", PublicationRefusal.RunManifestMismatch)(d =>
      editRunManifest(d) {
        case WireValue.WObject(fs) => WireValue.WObject(fs :+ ("extraField" -> str("x")))
        case other                 => other
      }
    )
    gateRefused("g-manifest-fewer", PublicationRefusal.RunManifestMismatch)(d =>
      editRunManifest(d) {
        case WireValue.WObject(fs) => WireValue.WObject(fs.filterNot(_._1 == "startedAt"))
        case other                 => other
      }
    )
    gateRefused("g-manifest-class", PublicationRefusal.EvidenceClassMismatch)(d =>
      editRunManifest(d)(setField("evidenceClass", str("REAL_RESERIALIZED")))
    )
    gateRefused("g-manifest-policy", PublicationRefusal.UnsupportedUpstreamPolicy)(d =>
      editRunManifest(d)(setField("policyVersion", str("dblp-slice-v0")))
    )
    // A manifest that is wrong in two ways reports the earlier rule.
    gateRefused("g-manifest-both", PublicationRefusal.EvidenceClassMismatch) { d =>
      editRunManifest(d)(setField("evidenceClass", str("REAL_RESERIALIZED")))
      editRunManifest(d)(setField("policyVersion", str("dblp-slice-v0")))
    }
  }

  // LOW-4: tracked dblp-slice-v1 run manifests, read by explicit path, pinned by SHA-256.
  private val v1Manifests = Vector(
    (
      "docs/agent-runs/phase-04/phase-4b2/raw/final-runs/fixture/runs/snapshot=fixture-synthetic/" +
        "run=run-d8870ad44cc98f2571b75bced50cd093/run-manifest.json",
      "7668bc9f4f3b272898daacbbdd41ad6d00debf281c79972fc969847a424511d3",
      "run-d8870ad44cc98f2571b75bced50cd093",
      "fixture-synthetic",
      "SYNTHETIC"
    ),
    (
      "docs/agent-runs/phase-04/phase-4f/raw/baseline/real-r1/runs/snapshot=2026-10-03/" +
        "run=run-4f000000000000000000000000000a01/run-manifest.json",
      "f2e5b4df3aa00ed60260419f91079aeb29231c9d66869bc6cf4be2ae05b6b424",
      "run-4f000000000000000000000000000a01",
      "2026-10-03",
      "REAL_RESERIALIZED"
    )
  )

  test("LOW-4: tracked dblp-slice-v1 run manifests read under the strict 28-field set") {
    assertResult(28)(DblpRunManifestReader.Fields.size)
    v1Manifests.foreach { case (relative, sha256, run, snapshot, evidence) =>
      val bytes = Files.readAllBytes(DblpTestSupport.repositoryRoot.resolve(relative))
      assertResult(sha256, relative)(IdHash.hex(IdHash.sha256(bytes)))
      val manifest = new String(bytes, "UTF-8")
      val id = runIdOf(run)
      assertResult(Some((evidence, "dblp-slice-v1")), relative)(
        DblpRunManifestReader.read(manifest, id, snapshot)
      )
      assert(DblpFieldAssembly.AcceptedPolicyVersions.contains("dblp-slice-v1"))
      // The same v1-era text with another field set is refused: one field more, or one fewer.
      val fields = WireJson.parse(manifest).toOption.get match {
        case WireValue.WObject(fs) => fs
        case other                 => throw new AssertionError("not an object: " + other)
      }
      val more = WireJson.render(WireValue.WObject(fields :+ ("extraField" -> str("x"))))
      val fewer = WireJson.render(WireValue.WObject(fields.filterNot(_._1 == "declarationsPath")))
      assertResult(None, relative)(DblpRunManifestReader.read(more, id, snapshot))
      assertResult(None, relative)(DblpRunManifestReader.read(fewer, id, snapshot))
      assertResult(None, relative)(DblpRunManifestReader.read(manifest, allocate(), snapshot))
    }
  }

  // ---- steps 6, 8 and 9 ---------------------------------------------------------------------

  test("step 6 UPSTREAM_DUPLICATE_PAIRS: J08 DUPLICATE is not 0 (duplicate layer 5)") {
    val copy =
      tampered("dup")(d => editOutcome(d)(setCounter(JobNames.Pairs, DblpCounters.Duplicate, 1L)))
    refused("dup", "UPSTREAM_DUPLICATE_PAIRS", upstreamDir = copy)
    // J01's own DUPLICATE is a legitimate upstream count and is not refused.
    val j01 = tampered("dup-j01")(d =>
      editOutcome(d)(setCounter(JobNames.Extract, DblpCounters.Duplicate, 3L))
    )
    val r = runExport("dup-j01", j01, upstream.runId)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
  }

  test("step 8 INPUT_LIMIT_EXCEEDED, judged from the listed sizes, before the pre-scan") {
    refused("limit", "INPUT_LIMIT_EXCEEDED", bounds = testBounds.copy(maxInputBytes = 1L))
    // A combined oversize-and-tampered upstream gets the earliest code only (14 B-8).
    val copy = tampered("limit-tampered") { d =>
      editLines(d, JobNames.Team, TeamOutputs.Authorships)(ls =>
        ls.updated(0, ls(0).replace("\"position\":", "\"position\": "))
      )
      rechain(d)
    }
    refused(
      "limit-tampered",
      "INPUT_LIMIT_EXCEEDED",
      upstreamDir = copy,
      bounds = testBounds.copy(maxInputBytes = 1L)
    )
  }

  test("step 9 the pre-scan codes, in order") {
    refused("records", "RECORD_LIMIT_EXCEEDED", bounds = testBounds.copy(maxInputRecords = 1L))
    refused("line", "UPSTREAM_LINE_TOO_LARGE", bounds = testBounds.copy(maxRecordBytes = 64L))
    val noncanonical = tampered("decode") { d =>
      editLines(d, JobNames.Team, TeamOutputs.Authorships)(ls =>
        ls.updated(0, ls(0).replace("\"position\":", "\"position\": "))
      )
      rechain(d)
    }
    refused("decode", "UPSTREAM_DECODE_FAILED", upstreamDir = noncanonical)
    // Mixed snapshots (c), 16 C-10 (d): a pairs row's source snapshot, with the chain restored.
    val mixed = tampered("source") { d =>
      editLines(d, JobNames.Pairs, PairOutputs.Pairs)(ls =>
        ls.updated(
          0,
          ls(0).replace("\"snapshot\":\"" + label + "\"", "\"snapshot\":\"other-label\"")
        )
      )
      rechain(d)
    }
    refused("source", "UPSTREAM_SOURCE_MISMATCH", upstreamDir = mixed)
    val foreignRun = tampered("source-runid") { d =>
      editLines(d, JobNames.Pairs, PairOutputs.Pairs)(ls =>
        ls.updated(0, ls(0).replace(upstream.runId.value, allocate().value))
      )
      rechain(d)
    }
    refused("source-runid", "UPSTREAM_SOURCE_MISMATCH", upstreamDir = foreignRun)
    refused("partitions", "PARTITION_LIMIT_EXCEEDED", bounds = testBounds.copy(maxPartitions = 1))
    // INFO-7: too many records and a line too large in one upstream: the record limit comes first.
    refused(
      "records-first",
      "RECORD_LIMIT_EXCEEDED",
      bounds = testBounds.copy(maxInputRecords = 1L, maxRecordBytes = 64L)
    )
    // A line too large and a decode failure in one upstream: the line size comes first.
    refused(
      "line-first",
      "UPSTREAM_LINE_TOO_LARGE",
      upstreamDir = noncanonical,
      bounds = testBounds.copy(maxRecordBytes = 64L)
    )
  }

  // LOW-2: a consumed file that changes after U1 read it, placed by the seam between U1 and the
  // pre-scan: the pre-scan's one read differs from the listed hash, or from the listed size.
  private def changedBeforePrescan(name: String)(change: Path => Unit): Unit = {
    val copy = copyUpstream(upstream, name)
    var seen: Option[Path] = None
    val r = refused(
      name,
      "UPSTREAM_CHANGED",
      upstreamDir = copy,
      seams = GraphExportSeams.production.copy(beforePrescan = (dir: Path) => {
        seen = Some(dir)
        change(firstPart(dir, JobNames.Extract, "works"))
      })
    )
    assertResult(Some(copy.toAbsolutePath.normalize), "the seam ran after U1, on the upstream")(
      seen
    )
    assertResult(None, r.detail)(r.innerReason)
  }

  test("step 9 pre-scan UPSTREAM_CHANGED: a file changed after U1, same size or another size") {
    changedBeforePrescan("prescan-hash") { part =>
      val bytes = Files.readAllBytes(part)
      bytes(bytes.length - 3) = (bytes(bytes.length - 3) ^ 0x01).toByte
      Files.write(part, bytes)
    }
    changedBeforePrescan("prescan-size")(part =>
      Files.write(part, Files.readAllBytes(part) ++ "\n".getBytes("UTF-8"))
    )
  }

  test("a refusal writes no outcome, so the J09 gate says NOT_PUBLISHED") {
    val r =
      refused("not-published", "INPUT_LIMIT_EXCEEDED", bounds = testBounds.copy(maxInputBytes = 1L))
    assertResult(Some(PublicationRefusal.NotPublished))(reasonOf(open(r)))
  }
}
