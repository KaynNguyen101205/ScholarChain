package scholarchain.hadoop

import java.nio.file.{Files, Path}

import org.apache.hadoop.io.{NullWritable, Text}
import org.apache.hadoop.mapreduce.lib.output.TextOutputFormat
import org.apache.hadoop.mapreduce.{Job, OutputFormat, RecordWriter, TaskAttemptContext}
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{
  AuthorshipRecord,
  ExportTable,
  MatchOutcome,
  ResearcherId,
  UnsignedUtf8,
  WireJson,
  WireValue
}

import GraphExportTestSupport.*

/** A named-output format whose every write throws an I/O exception, as a failing disk would. Set by
  * the customize seam for the `works` named output only, so a reducer fails on the first row of a
  * work: the work's scope is open, its row accepted, and nothing after it written (LOW-1).
  */
class ThrowingWriteExportOutputFormat extends TextOutputFormat[NullWritable, Text] {
  override def getRecordWriter(context: TaskAttemptContext): RecordWriter[NullWritable, Text] =
    new RecordWriter[NullWritable, Text] {
      override def write(key: NullWritable, value: Text): Unit =
        throw new java.io.IOException("export write failure on purpose")
      override def close(context: TaskAttemptContext): Unit = ()
    }
}

// The J09 job contract (12 section 5): the map key and its order, the WorkScopePartitioner, the
// per-work checks of the reducer, the byte-for-byte pass-through of rows, and the typed INTEGRITY
// failures DUPLICATE_ROW, CONFLICTING_ROW and EXPORT_ROW_MISMATCH. The integrity cases are upstream
// copies tampered so consistently that every gate and pre-scan rule holds and only the reducer can
// see the fault. SYNTHETIC seed-fixture upstreams.
class GraphExportJobSpec extends AnyFunSuite {

  private lazy val upstream = dblpRun("job-up")
  private lazy val honest = {
    val r = runExportOf("job-export", upstream)
    assert(r.outcome == RunOutcome.Succeeded, r.detail)
    r
  }

  private def rows(table: ExportTable, job: String, output: NamedOutput): Vector[GraphExportRow] =
    upstreamLines(upstream.runDir, job, output).map(l =>
      GraphExportRow.decode(table, l).fold(e => throw new AssertionError(e), identity)
    )

  private lazy val works = rows(ExportTable.Works, JobNames.Extract, ExtractOutputs.Works)
  private lazy val teams = rows(ExportTable.Teams, JobNames.Team, TeamOutputs.Teams)
  private lazy val authorships =
    rows(ExportTable.Authorships, JobNames.Team, TeamOutputs.Authorships)
  private lazy val pairs = rows(ExportTable.Pairs, JobNames.Pairs, PairOutputs.Pairs)

  test("exported rows are the upstream lines byte for byte, per table, as multisets") {
    val p = published(honest)
    Vector(
      (ExportTable.Works, JobNames.Extract, ExtractOutputs.Works),
      (ExportTable.Teams, JobNames.Team, TeamOutputs.Teams),
      (ExportTable.Authorships, JobNames.Team, TeamOutputs.Authorships),
      (ExportTable.Pairs, JobNames.Pairs, PairOutputs.Pairs)
    ).foreach { case (table, job, output) =>
      assertResult(UnsignedUtf8.sorted(upstreamLines(upstream.runDir, job, output)), table.wire)(
        UnsignedUtf8.sorted(allLines(p, table))
      )
    }
  }

  test("every row lies in the partition of its own year; null years in the Hive null partition") {
    val p = published(honest)
    ExportTable.values.foreach { table =>
      tableLines(p, table).foreach { case (label, lines) =>
        lines.foreach { l =>
          val row = GraphExportRow.decode(table, l).toOption.get
          assertResult(Right(label))(GraphExportRow.partition(row))
        }
      }
    }
    assert(tableLines(p, ExportTable.Works).contains("__HIVE_DEFAULT_PARTITION__"))
  }

  test(
    "the map key keeps a work's rows contiguous and in the order work, team, authorships, pairs"
  ) {
    val all = (works ++ teams ++ authorships ++ pairs).map(GraphExportRow.mapKey)
    val sorted = all.sortWith((a, b) => new Text(a).compareTo(new Text(b)) < 0)
    val order = sorted.map(_.takeWhile(_ != '\u0000'))
    // Contiguous: a work ID never reappears after another one began.
    assertResult(order.distinct)(
      order.foldLeft(Vector.empty[String])((acc, w) =>
        if (acc.lastOption.contains(w)) acc else acc :+ w
      )
    )
    val tags = sorted.map(k => k.split('\u0000')(1))
    order.distinct.foreach { w =>
      val ofWork = sorted.indices.filter(i => order(i) == w).map(tags)
      assertResult(ofWork.sorted, w)(ofWork)
      assertResult("1", w)(ofWork.head)
    }
    assert(GraphExportRow.mapKey(authorships.head).split('\u0000')(2).length == 10)
  }

  test("WorkScopePartitioner partitions on the work ID only") {
    val partitioner = new WorkScopePartitioner
    works.foreach { w =>
      val keys = (Vector(w) ++ teams.filter(_.workId == w.workId) ++
        authorships.filter(_.workId == w.workId) ++ pairs.filter(_.workId == w.workId))
        .map(GraphExportRow.mapKey)
      Vector(1, 2, 7).foreach { n =>
        assertResult(1, w.workId)(
          keys.map(k => partitioner.getPartition(new Text(k), new Text, n)).distinct.size
        )
      }
    }
  }

  test("the per-work checks accept an honest work and refuse each inconsistency") {
    val w = works.collectFirst { case r @ GraphExportRow.Work(v) if v.authors.size == 3 => r }.get
    val id = w.workId
    val t = teams.filter(_.workId == id)
    val a = authorships.filter(_.workId == id).sortBy {
      case GraphExportRow.Authorship(v) => v.position; case _ => 0
    }
    val pr = pairs.filter(_.workId == id)
    def run(sequence: Vector[GraphExportRow]): Either[(GraphExportFailure, String), Unit] = {
      val scope = new GraphExportWorkScope(id)
      sequence
        .foldLeft[Either[(GraphExportFailure, String), Unit]](Right(()))((acc, r) =>
          acc.flatMap(_ => scope.accept(r))
        )
        .flatMap(_ => scope.finish())
    }
    assertResult(Right(()))(run(Vector(w) ++ t ++ a ++ pr))
    def refused(sequence: Vector[GraphExportRow]): Unit =
      assertResult(Some(GraphExportFailure.ExportRowMismatch))(
        run(sequence).left.toOption.map(_._1)
      )
    refused(t ++ a ++ pr)
    refused(Vector(w) ++ a ++ pr)
    refused(Vector(w) ++ t ++ a.drop(1) ++ pr)
    refused(Vector(w) ++ t ++ a ++ pr.drop(1))
    refused(Vector(w) ++ t ++ a.reverse ++ pr)
    refused(Vector(w, w) ++ t ++ a ++ pr)
  }

  // ---- reducer integrity through consistent tampering ----------------------------------------

  private def failedWith(name: String, expected: GraphExportFailure)(edit: Path => Unit): Unit = {
    val copy = copyUpstream(upstream, name)
    edit(copy)
    rechain(copy)
    val r = runExport(name, copy, upstream.runId)
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(Some(expected), r.detail)(r.failureReason)
    assertResult(GraphExportPipeline.NotStagedState)(r.exportRunCompletion)
    assert(!r.exportPublished)
    assert(
      Files.exists(outcomePath(r.runDir)),
      "after the run directory exists, a failure writes an outcome"
    )
    assertResult(Some(PublicationRefusal.NotPublished))(reasonOf(open(r)))
  }

  private def authorshipOf(work: String, position: Int)(lines: Vector[String]): Int =
    lines.indexWhere(l =>
      l.contains("\"workId\":\"" + work + "\"") && l.contains("\"position\":" + position + ",")
    )

  test("DUPLICATE_ROW: an authorship line repeated in place of its neighbour, counts unchanged") {
    failedWith("dup-row", GraphExportFailure.DuplicateRow)(d =>
      editLines(d, JobNames.Team, TeamOutputs.Authorships) { ls =>
        val w = "dblp:fixture/synthetic/work-0001"
        ls.updated(authorshipOf(w, 1)(ls), ls(authorshipOf(w, 0)(ls)))
      }
    )
  }

  test("CONFLICTING_ROW: two different authorship lines for one (work, position)") {
    failedWith("conflict-row", GraphExportFailure.ConflictingRow)(d =>
      editLines(d, JobNames.Team, TeamOutputs.Authorships) { ls =>
        val w = "dblp:fixture/synthetic/work-0001"
        val zero = ls(authorshipOf(w, 0)(ls))
        val one = ls(authorshipOf(w, 1)(ls))
        val mention = "\"mentionId\":\"([^\"]+)\"".r
        val otherId = mention.findFirstMatchIn(one).get.group(1)
        val changed = mention.replaceFirstIn(zero, "\"mentionId\":\"" + otherId + "\"")
        ls.updated(authorshipOf(w, 1)(ls), changed)
      }
    )
  }

  test("EXPORT_ROW_MISMATCH: an authorship whose year is not its work's") {
    failedWith("year-row", GraphExportFailure.ExportRowMismatch)(d =>
      editLines(d, JobNames.Team, TeamOutputs.Authorships) { ls =>
        val i = authorshipOf("dblp:fixture/synthetic/work-0001", 0)(ls)
        ls.updated(i, ls(i).replace("\"year\":2001,", "\"year\":2002,"))
      }
    )
  }

  // ---- 4J-F2 LOW-1: the reducer's mention-level guard (GraphExportWorkScope, GraphExportJob) ----
  //
  // 12 section 5 (the reducer row) prohibits a non-null researcherId, resolution or confidence on
  // an exported authorship. Every honest upstream row is null in all three, so only a rewritten
  // row reaches the guard. One authorship of the seed upstream (work-0001, position 1) is rebuilt
  // through AuthorshipRecord.create, so it is a valid authorship-v1 line in canonical encoding
  // with the team's position, mention ID and year, and rechain makes the copy's completions
  // consistent. The gate, the identities, the pre-scan, the mapper and the reducer's earlier
  // per-work checks all hold, so only the guard can fail the work; each case asserts that.
  //
  // The core codec allows three shapes with a non-null field: a resolution other than ACCEPTED
  // alone, a resolution with a confidence, and ACCEPTED with a researcherId (with or without a
  // confidence). A researcherId or a confidence without a resolution is not authorship-v1, so the
  // pre-scan refuses it before any job (test-engineer's GraphCandidateExportAdversarialSpec shows
  // that). Every prohibited row that can reach the reducer therefore carries a resolution.

  private val GuardWork = "dblp:fixture/synthetic/work-0001"
  private val GuardPosition = 1
  private val GuardDetail = "an authorship carries a researcherId, resolution or confidence"

  private def researcher(value: String): ResearcherId =
    ResearcherId.parse(value).fold(e => throw new AssertionError(e.mkString), identity)

  /** A re-chained copy of the upstream whose guard authorship is rebuilt with the given fields.
    * Returns the copy, the honest line and the line written in its place.
    */
  private def guardCopy(
      name: String,
      researcherId: Option[ResearcherId],
      resolution: Option[MatchOutcome],
      confidence: Option[Double]
  ): (Path, String, String) = {
    val copy = copyUpstream(upstream, name)
    var honestLine: String = null
    var rewritten: String = null
    editLines(copy, JobNames.Team, TeamOutputs.Authorships) { ls =>
      val i = authorshipOf(GuardWork, GuardPosition)(ls)
      assert(i >= 0, "the guard authorship exists")
      val a = AuthorshipRecord.read(ls(i)).fold(e => throw new AssertionError(e.mkString), identity)
      assert(
        a.researcherId.isEmpty && a.resolution.isEmpty && a.confidence.isEmpty,
        "the honest row is null in all three fields"
      )
      val rebuilt = AuthorshipRecord
        .create(
          a.workId,
          a.mentionId,
          a.position,
          a.year,
          researcherId,
          resolution,
          confidence,
          a.provenance
        )
        .fold(e => throw new AssertionError("not authorship-v1: " + e.mkString), identity)
      honestLine = ls(i)
      rewritten = AuthorshipRecord.write(rebuilt)
      ls.updated(i, rewritten)
    }
    rechain(copy)
    // The line passes the pre-scan's and the mapper's own line check: strict decode with the
    // table's codec and the canonical re-encoding. It carries exactly the requested fields.
    GraphExportRow.decode(ExportTable.Authorships, rewritten) match {
      case Right(GraphExportRow.Authorship(a)) =>
        assertResult((researcherId, resolution, confidence))(
          (a.researcherId, a.resolution, a.confidence)
        )
      case other => throw new AssertionError("the rewritten line does not decode: " + other)
    }
    (copy, honestLine, rewritten)
  }

  /** The line count of each table's upstream output in `dir`, as its job completion lists them. */
  private def upstreamCounts(dir: Path): Map[ExportTable, Long] =
    Map(
      ExportTable.Works -> upstreamLines(dir, JobNames.Extract, ExtractOutputs.Works),
      ExportTable.Teams -> upstreamLines(dir, JobNames.Team, TeamOutputs.Teams),
      ExportTable.Authorships -> upstreamLines(dir, JobNames.Team, TeamOutputs.Authorships),
      ExportTable.Pairs -> upstreamLines(dir, JobNames.Pairs, PairOutputs.Pairs)
    ).map { case (t, lines) => t -> lines.size.toLong }

  /** The J09 job ran over every upstream line: one job report, and every mapper input counter at
    * its table's upstream line count. A mapper decode or source signal is raised before these
    * counters are incremented, so a full count means no mapper check fired.
    */
  private def everyLineMapped(r: GraphExportRunResult, copy: Path): JobReport = {
    assertResult(Vector(GraphExportJobNames.Export), r.detail)(r.jobs.map(_.job))
    val job = r.jobs.head
    val counts = upstreamCounts(copy)
    ExportTable.values.foreach(t =>
      assertResult(counts(t), t.wire + " " + job.counters)(
        job.counter(GraphExportCounters.input(t))
      )
    )
    assertResult(counts.values.sum, job.counters.toString)(job.counter(GraphExportCounters.Input))
    job
  }

  private def outcomeFields(r: GraphExportRunResult): Map[String, WireValue] =
    WireJson.parse(text(outcomePath(r.runDir))) match {
      case Right(WireValue.WObject(fields)) => fields.toMap
      case other => throw new AssertionError("run-outcome.json is not an object: " + other)
    }

  /** Runs J09 over a copy whose guard authorship carries the given fields, and asserts that the
    * reducer guard, and nothing before it, failed the run, and that nothing was published.
    */
  private def guardFailed(
      name: String,
      researcherId: Option[ResearcherId],
      resolution: Option[MatchOutcome],
      confidence: Option[Double]
  ): Unit = {
    val (copy, _, _) = guardCopy(name, researcherId, resolution, confidence)
    val r = runExport(name, copy, upstream.runId)
    // No pre-job validator: not REFUSED (parameters, paths, the upstream gate, the identities, the
    // input bound, the pre-scan's decode and source rules), no inner gate reason, no identity, no
    // bound.
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(None, r.detail)(r.refusal)
    assertResult(None, r.detail)(r.innerReason)
    assertResult(None, r.detail)(r.identity)
    assertResult(None, r.detail)(r.boundKind)
    assert(Files.isRegularFile(r.runDir.resolve(GraphExportPipeline.RunManifestFile)), r.detail)
    // The J09 job ran, every line passed the mapper, and the job did not succeed.
    val job = everyLineMapped(r, copy)
    assert(job.finalState != "SUCCEEDED", job.finalState)
    // The reducer guard: EXPORT_ROW_MISMATCH is the code of every per-work check, so the exact
    // detail is what names this one.
    assertResult(Some(GraphExportFailure.ExportRowMismatch), r.detail)(r.failureReason)
    assertResult(
      IntegrityFailure.Kind + " " + GraphExportFailure.ExportRowMismatch.wire + ": work " +
        GuardWork + ": " + GuardDetail
    )(r.detail)
    assert(!r.detail.contains(GraphExportFailure.UpstreamDecodeFailed.wire), r.detail)
    assert(!r.detail.contains(GraphExportFailure.UpstreamSourceMismatch.wire), r.detail)
    val outcome = outcomeFields(r)
    assertResult(Some(WireValue.WString("FAILED")))(outcome.get("outcome"))
    assertResult(Some(WireValue.WString("EXPORT_ROW_MISMATCH")))(outcome.get("failureReason"))
    outcome.get("detail") match {
      case Some(WireValue.WString(d)) =>
        assert(d.contains("work " + GuardWork + ": " + GuardDetail))
      case other => throw new AssertionError("no outcome detail: " + other)
    }
    // Nothing staged, committed or published.
    assertResult(GraphExportPipeline.NotStagedState)(r.exportRunCompletion)
    assert(!r.exportPublished)
    assertResult(None)(r.exportManifestSha256)
    assert(!Files.exists(manifestPath(r.runDir)), "no graph-export-manifest.json")
    assert(!Files.exists(stagedPath(r.runDir)), "no staged manifest")
    assertResult(Some(PublicationRefusal.NotPublished))(reasonOf(open(r)))
  }

  test("4J-F2 LOW-1 module: resolution REJECTED alone: the reducer guard fails the run") {
    guardFailed("guard-resolution", None, Some(MatchOutcome.Rejected), None)
  }

  test("4J-F2 LOW-1 module: resolution UNRESOLVED with confidence 0.5: the reducer guard fails") {
    guardFailed("guard-confidence", None, Some(MatchOutcome.Unresolved), Some(0.5))
  }

  test("4J-F2 LOW-1 module: ACCEPTED with a scr1 researcherId: the reducer guard fails the run") {
    guardFailed(
      "guard-researcher",
      Some(researcher("scr1:" + "4a0b" * 8)),
      Some(MatchOutcome.Accepted),
      None
    )
  }

  test("4J-F2 LOW-1 module: ACCEPTED, an ORCID researcherId and confidence 0.93: the guard fails") {
    guardFailed(
      "guard-all-three",
      Some(researcher("orcid:0000-0002-1825-0097")),
      Some(MatchOutcome.Accepted),
      Some(0.93)
    )
  }

  test("4J-F2 LOW-1 module control: the same rewrite with all three fields null: SUCCEEDED") {
    val (copy, honestLine, line) = guardCopy("guard-control", None, None, None)
    // With all three null, create and write reproduce the honest line byte for byte; the copy
    // still went through the same rewrite of the part files and the same re-chain.
    assertResult(honestLine)(line)
    val r = runExport("guard-control", copy, upstream.runId)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assertResult(None, r.detail)(r.failureReason)
    val job = everyLineMapped(r, copy)
    assertResult("SUCCEEDED")(job.finalState)
    val p = published(r)
    val authorships = allLines(p, ExportTable.Authorships)
    assert(authorships.contains(line), "the rewritten row is exported as written")
    assertResult(UnsignedUtf8.sorted(upstreamLines(copy, JobNames.Team, TeamOutputs.Authorships)))(
      UnsignedUtf8.sorted(authorships)
    )
  }

  // ---- a task failure that is not an integrity finding (LOW-1) -------------------------------

  test("a MultipleOutputs write that throws mid-work fails the run, never as EXPORT_ROW_MISMATCH") {
    // MultipleOutputs reads a named output's format from this key (its MO_PREFIX and FORMAT).
    val key = "mapreduce.multipleoutputs.namedOutput." +
      GraphExportLayout.tableOutput(ExportTable.Works).hadoopName + ".format"
    var before: String = null
    val seams = GraphExportSeams.production.copy(customize = (job: Job) => {
      before = job.getConfiguration.get(key)
      job.getConfiguration.setClass(
        key,
        classOf[ThrowingWriteExportOutputFormat],
        classOf[OutputFormat[?, ?]]
      )
    })
    val r = runExportOf("write-throws", upstream, seams)
    assert(before != null, "the works named output's format key is the one MultipleOutputs reads")
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    // No INTEGRITY signal at all: the reducer marks itself failed on any Throwable, so cleanup does
    // not finish the open work and claim a row mismatch.
    assert(!r.failureReason.contains(GraphExportFailure.ExportRowMismatch), r.detail)
    assertResult(None, r.detail)(r.failureReason)
    assert(!r.detail.contains(GraphExportFailure.ExportRowMismatch.wire), r.detail)
    assertResult(GraphExportPipeline.NotStagedState)(r.exportRunCompletion)
    assert(!r.exportPublished)
    assert(Files.exists(outcomePath(r.runDir)))
    assertResult(Some(PublicationRefusal.NotPublished))(reasonOf(open(r)))
  }
}
