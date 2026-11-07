package scholarchain.hadoop

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{ExportTable, UnsignedUtf8, WireJson, WireValue}

import GraphExportTestSupport.*

// The public J09 gate `openGraphExport` in its total order G1 to G10 (19 S-1): one code per case,
// the first failing step. Each case tampers a copy of one honest export of the SYNTHETIC seed
// fixture; edits that must keep the manifest valid do (19 S-6), and an outcome is rebound to an
// edited manifest only where the case says so. Also F4 (the `files` order as written), the
// `GRAPH_EXPORT_GATE_REQUIRED` branch of `open`, and the I-G9 analog (no other protocol's gate takes
// a J09 run, and the J09 gate takes no DBLP run).
class GraphExportGateSpec extends AnyFunSuite {

  private lazy val upstream = dblpRun("gate-up")
  private lazy val honest = {
    val r = runExportOf("gate-export", upstream)
    assert(r.outcome == RunOutcome.Succeeded, r.detail)
    r
  }

  private def gate(dir: Path, snapshot: String = label) = open(dir, honest.runId, snapshot)

  private def refusedAs(name: String, expected: PublicationRefusal)(edit: Path => Unit): Unit = {
    val copy = copyExport(honest, name)
    edit(copy)
    assertResult(Some(expected), name)(reasonOf(gate(copy)))
  }

  private def j(path: Any*): List[Any] = path.toList

  test("an honest export passes, its allow-list holding _SUCCESS, job-completion.json and .crc") {
    val p = published(honest)
    assertResult(honest.exportManifestSha256.get)(p.manifestSha256)
    val names = Files.list(exportRoot(honest)).toArray.map(_.toString.split('/').last).toSet
    assert(names.contains("_SUCCESS") && names.contains("job-completion.json"), names)
    assert(names.contains("graph-export-manifest.json"))
    // The same copy passes too: a copy keeps every name.
    assert(gate(copyExport(honest, "honest-copy")).isRight)
  }

  test("F4: the manifest lists files in ascending unsigned UTF-8 path order, as written") {
    val tree = WireJson.parse(text(manifestPath(honest.runDir))).toOption.get
    val paths = (tree match {
      case WireValue.WObject(top) =>
        top
          .collectFirst { case ("run", WireValue.WObject(run)) => run }
          .get
          .collectFirst { case ("files", WireValue.WArray(fs)) =>
            fs
          }
          .get
      case _ => Vector.empty
    }).map {
      case WireValue.WObject(f) => f.collectFirst { case ("path", WireValue.WString(p)) => p }.get
      case _                    => ""
    }
    assert(paths.size >= 4, paths)
    assertResult(UnsignedUtf8.sorted(paths))(paths)
    assert(UnsignedUtf8.isStrictlyAscending(paths), paths)
  }

  test("G1 NOT_PUBLISHED: no final manifest, whatever siblings exist; no export root; no runDir") {
    refusedAs("g1-tmp", PublicationRefusal.NotPublished)(d =>
      Files.move(manifestPath(d), stagedPath(d))
    )
    refusedAs("g1-revoked", PublicationRefusal.NotPublished)(d =>
      Files.move(manifestPath(d), revokedPath(d))
    )
    assertResult(Some(PublicationRefusal.NotPublished))(
      reasonOf(gate(PipelineTestSupport.freshRoot("g1-none").resolve("absent")))
    )
    assertResult(Some(PublicationRefusal.NotPublished))(
      reasonOf(open(upstream.runDir, upstream.runId))
    )
  }

  test("G2 AMBIGUOUS_COMPLETION: the final manifest with a staged or revoked sibling") {
    refusedAs("g2-tmp", PublicationRefusal.AmbiguousCompletion)(d =>
      copyFile(manifestPath(d), stagedPath(d))
    )
    refusedAs("g2-revoked", PublicationRefusal.AmbiguousCompletion)(d =>
      copyFile(manifestPath(d), revokedPath(d))
    )
  }

  test("G3 EXPORT_MANIFEST_MALFORMED: not JSON, unsupported schema, invalid, not UTF-8") {
    refusedAs("g3-empty", PublicationRefusal.ExportManifestMalformed)(d =>
      Files.write(manifestPath(d), "{}".getBytes("UTF-8"))
    )
    refusedAs("g3-schema", PublicationRefusal.ExportManifestMalformed)(d =>
      editManifest(d, outcomeToo = true)(setField("schemaVersion", str("graph-export-manifest-v2")))
    )
    // A rowCount edit alone breaks the partition sum: the validator is part of the decode (M2).
    refusedAs("g3-invalid", PublicationRefusal.ExportManifestMalformed)(d =>
      editManifest(d, outcomeToo = true)(at(j("content", "tables", 1, "rowCount"), _ => num(999L)))
    )
    refusedAs("g3-utf8", PublicationRefusal.ExportManifestMalformed) { d =>
      val bytes = Files.readAllBytes(manifestPath(d))
      Files.write(manifestPath(d), bytes :+ 0xff.toByte)
    }
  }

  test("G4 EXPORT_NOT_COMMITTED: the outcome absent, not strict, or not a committed success") {
    refusedAs("g4-absent", PublicationRefusal.ExportNotCommitted)(d => moveAside(outcomePath(d)))
    refusedAs("g4-strict", PublicationRefusal.ExportNotCommitted)(d =>
      editJson(outcomePath(d))(setField("schemaVersion", str("run-outcome-v1")))
    )
    refusedAs("g4-outcome", PublicationRefusal.ExportNotCommitted)(d =>
      editJson(outcomePath(d))(setField("outcome", str("FAILED")))
    )
    refusedAs("g4-exit", PublicationRefusal.ExportNotCommitted)(d =>
      editJson(outcomePath(d))(setField("exitCode", num(3L)))
    )
    refusedAs("g4-revoked", PublicationRefusal.ExportNotCommitted)(d =>
      editJson(outcomePath(d))(setField("exportRunCompletion", str("REVOKED")))
    )
    val copy = copyExport(honest, "g4-args")
    assertResult(Some(PublicationRefusal.ExportNotCommitted))(reasonOf(gate(copy, "other-label")))
    assertResult(Some(PublicationRefusal.ExportNotCommitted))(
      reasonOf(open(copy, allocate(), label))
    )
  }

  // 19 S-6 row 2's construction, which keeps the manifest valid.
  private def raisePairs(tree: WireValue): WireValue = {
    def plus(v: WireValue): WireValue = v match {
      case WireValue.WNumber(n) => num(n.toLong + 1L)
      case other                => other
    }
    val a = at(j("content", "tables", 1, "rowCount"), plus)(tree)
    val b = at(j("content", "tables", 1, "partitions", 0, "rowCount"), plus)(a)
    at(j("content", "mentionPairEdgeCount"), plus)(b)
  }

  test("G5 EXPORT_MANIFEST_MISMATCH: a valid edit the outcome does not name (S-6 row 1)") {
    refusedAs("g5-counts", PublicationRefusal.ExportManifestMismatch)(d =>
      editManifest(d, outcomeToo = false)(raisePairs)
    )
    // The outcome rebound to a manifest naming another run.
    refusedAs("g5-run", PublicationRefusal.ExportManifestMismatch) { d =>
      val other = str(allocate().value)
      editManifest(d, outcomeToo = true)(t =>
        at(j("run", "provenance", "runId"), _ => other)(at(j("run", "exportRunId"), _ => other)(t))
      )
    }
  }

  test("G7 UNLISTED_FILE: any name outside the allow-list, at every level") {
    refusedAs("g7-root", PublicationRefusal.UnlistedFile)(d =>
      Files.write(exportRoot(d).resolve("extra.txt"), "x".getBytes("UTF-8"))
    )
    refusedAs("g7-underscore", PublicationRefusal.UnlistedFile)(d =>
      Files.write(exportRoot(d).resolve("_other.tmp"), "x".getBytes("UTF-8"))
    )
    refusedAs("g7-partition", PublicationRefusal.UnlistedFile)(d =>
      Files.createDirectories(exportRoot(d).resolve("works").resolve("year=1999"))
    )
    refusedAs("g7-file", PublicationRefusal.UnlistedFile) { d =>
      val f = manifestOf(d).run.files.head
      Files.write(
        exportRoot(d).resolve(f.path).resolveSibling("part-r-00099"),
        "x".getBytes("UTF-8")
      )
    }
  }

  test(
    "G8 EXPORT_FILE_MISMATCH: absent, another size, another hash, or a rebound sha256 (S-6 row 3)"
  ) {
    refusedAs("g8-absent", PublicationRefusal.ExportFileMismatch)(d =>
      // Moved out of the export root, so no other name appears in it.
      Files.move(exportRoot(d).resolve(manifestOf(d).run.files.head.path), d.resolve("moved-aside"))
    )
    refusedAs("g8-size", PublicationRefusal.ExportFileMismatch) { d =>
      val p = exportRoot(d).resolve(manifestOf(d).run.files.head.path)
      Files.write(p, Files.readAllBytes(p) ++ "\n".getBytes("UTF-8"))
    }
    refusedAs("g8-hash", PublicationRefusal.ExportFileMismatch) { d =>
      val p = exportRoot(d).resolve(manifestOf(d).run.files.head.path)
      val bytes = Files.readAllBytes(p)
      bytes(bytes.length - 3) = (bytes(bytes.length - 3) ^ 0x01).toByte
      Files.write(p, bytes)
    }
    refusedAs("g8-listed", PublicationRefusal.ExportFileMismatch)(d =>
      editManifest(d, outcomeToo = true)(
        at(j("run", "files", 0, "sha256"), _ => str("sha256:" + "a" * 64))
      )
    )
  }

  test("G9 EXPORT_COUNT_MISMATCH: counts raised and rebound (S-6 row 2); bytes after the last LF") {
    refusedAs("g9-counts", PublicationRefusal.ExportCountMismatch)(d =>
      editManifest(d, outcomeToo = true)(raisePairs)
    )
    refusedAs("g9-trailing", PublicationRefusal.ExportCountMismatch) { d =>
      val m = manifestOf(d)
      val index = m.run.files.indexWhere(_.table == ExportTable.Teams)
      val p = exportRoot(d).resolve(m.run.files(index).path)
      Files.write(p, Files.readAllBytes(p) ++ "x".getBytes("UTF-8"))
      editManifest(d, outcomeToo = true)(t =>
        at(j("run", "files", index, "sha256"), _ => str(sha(p)))(
          at(j("run", "files", index, "bytes"), _ => num(Files.size(p)))(t)
        )
      )
    }
  }

  test("G10 EXPORT_DIGEST_MISMATCH: a non-empty table's maskedDigest rebound (S-6 row 4)") {
    refusedAs("g10", PublicationRefusal.ExportDigestMismatch)(d =>
      editManifest(d, outcomeToo = true)(
        at(j("content", "tables", 3, "maskedDigest"), _ => str("sha256:" + "b" * 64))
      )
    )
  }

  test("open refuses J09 output: GRAPH_EXPORT_GATE_REQUIRED") {
    val r = PublicationGate.open(
      PipelineTestSupport.localFileSystem,
      PipelineTestSupport.hadoopPath(exportRoot(honest)),
      GraphExportJobNames.Export,
      honest.runId,
      label
    )
    assertResult(Some(PublicationRefusal.GraphExportGateRequired))(reasonOf(r))
  }

  test("I-G9 analog: no other protocol's gate takes a J09 run") {
    val fs = PipelineTestSupport.localFileSystem
    val dir = PipelineTestSupport.hadoopPath(honest.runDir)
    assert(PublicationGate.openPairs(fs, dir, honest.runId, label).isLeft)
    assert(PublicationGate.openIdentifier(fs, dir, honest.runId, label).isLeft)
    assert(PublicationGate.openDblpExtract(fs, dir, honest.runId, label).isLeft)
    assert(PublicationGate.openDblpRunForExport(fs, dir, honest.runId, label).isLeft)
  }
}
