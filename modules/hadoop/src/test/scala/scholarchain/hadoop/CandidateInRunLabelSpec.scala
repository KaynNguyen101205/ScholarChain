package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import scala.jdk.CollectionConverters.*

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.blocking.{BlockingFamily, BlockingPolicy}
import scholarchain.domain.{
  BlockDisposition,
  CandidateBlock,
  CandidateBlockLink,
  CandidateCoverage,
  CandidateOverflow,
  CandidateSide,
  CandidateSides,
  IdHash,
  MatchCandidate,
  Provenance,
  ValidationError,
  WireJson,
  WireValue
}

import CandidateTestSupport.*

// Work order 5A-HE-2 (record 58 Finding 1). SYNTHETIC. The in-run check holds every record it
// streams to the completion's labels. Each case copies a committed run, changes the label of one
// record (or the family of one block-input line) so that the record still decodes through core and
// every other merge rule still holds, rechains the job completions and the run completion as a
// writer who knows the protocol could, and expects `openCandidateInRun` to refuse
// COMPLETION_MISMATCH with a detail naming the label. Each case would be accepted without its label
// rule. The controls rechain an unchanged copy and are accepted. Candidate generation only; not
// identity: a label here is a contract version, never a match signal. Work order 5A-HE-3 (record 62
// Finding 1) adds the link cases, on runs whose candidates are pointer-form (maxInlineBlockIds 1).
class CandidateInRunLabelSpec extends AnyFunSuite {

  private val capped = Blocking(1000, 1, 100)

  private lazy val v1Run: CandidateRunResult =
    succeeded(runCandidate("inrun-label-v1", main, capped))

  private lazy val v2Run: CandidateRunResult = succeeded(
    runCandidate("inrun-label-v2", v2Main, capped, blockingPolicyVersion = BlockingPolicy.VersionV2)
  )

  // Pointer-form candidates, so the cap job publishes links (5A-HE-3).
  private val pointer = testBounds.copy(maxInlineBlockIds = 1)
  private val open = Blocking(1000, 1000, 100)

  private lazy val v1PointerRun: CandidateRunResult =
    succeeded(runCandidate("inrun-label-v1-links", main, open, pointer))

  private lazy val v2PointerRun: CandidateRunResult = succeeded(
    runCandidate(
      "inrun-label-v2-links",
      v2Main,
      open,
      pointer,
      blockingPolicyVersion = BlockingPolicy.VersionV2
    )
  )

  // ---- building records of the other label through core ------------------------------------------

  private def ok[A](result: Either[Vector[ValidationError], A]): A =
    result.fold(e => throw new AssertionError(e.mkString("; ")), identity)

  private def relabel(p: Provenance, to: CandidateLabel): Provenance =
    ok(
      Provenance.create(
        p.producer,
        p.sources,
        p.sourcesPointer,
        p.runId,
        Some(to.blocking),
        p.modelVersion,
        p.promptVersion,
        p.textHash
      )
    )

  /** The same side under `to`'s label pair: a v1 side has no venue name and no institutions. */
  private def relabel(s: CandidateSide, to: CandidateLabel): CandidateSide =
    ok(
      CandidateSide.create(
        s.subjectKind,
        s.subjectId,
        s.normalizedName,
        s.position,
        s.normalizedTitle,
        s.year,
        s.authorNames,
        s.identifiers,
        s.conflictIds,
        if (to.isV2) s.venueName else None,
        if (to.isV2) s.institutions else Vector(),
        to.blocking,
        to.features,
        relabel(s.provenance, to)
      )
    )

  private def relabel(c: CandidateCoverage, to: CandidateLabel): CandidateCoverage =
    ok(
      CandidateCoverage.create(
        c.subjectKind,
        c.subjectId,
        c.family,
        c.level,
        c.outcome,
        c.blockId,
        c.keyCount,
        to.blocking,
        relabel(c.provenance, to)
      )
    )

  private def relabel(o: CandidateOverflow, to: CandidateLabel): CandidateOverflow =
    ok(
      CandidateOverflow.create(
        o.subjectKind,
        o.subjectId,
        o.source,
        o.distinctCandidates,
        o.cap,
        o.withheldPairs,
        to.blocking,
        to.features,
        relabel(o.provenance, to)
      )
    )

  /** The run's own label, read from its completion. */
  private def own(r: CandidateRunResult): CandidateLabel =
    CandidateRunCompletionCodec
      .parse(text(committed(r)))
      .flatMap(c => CandidateLabel.parse(c.blockingPolicyVersion))
      .getOrElse(throw new AssertionError("a committed completion"))

  /** The other supported label. */
  private def other(r: CandidateRunResult): CandidateLabel =
    if (own(r).isV2) CandidateLabel.V1 else CandidateLabel.V2

  // ---- a committed copy, edited in place and rechained -------------------------------------------

  private def outputOf(run: Path, job: String): Path =
    run.resolve(job).resolve(PublicationLayout.OutputDirName)

  private def partsOf(run: Path, job: String, output: NamedOutput): Vector[Path] =
    PipelineTestSupport
      .regularFiles(outputOf(run, job).resolve(output.directory))
      .filter(_.getFileName.toString.startsWith("part-"))
      .sortBy(_.getFileName.toString)

  private def linesOf(p: Path): Vector[String] =
    Files.readAllLines(p, StandardCharsets.UTF_8).asScala.toVector

  private def allLines(run: Path, job: String, output: NamedOutput): Vector[String] =
    partsOf(run, job, output).flatMap(linesOf)

  private def copyOf(r: CandidateRunResult, name: String): Path = {
    val to = PipelineTestSupport.freshRoot(name).resolve("run")
    PipelineTestSupport.copyTree(r.runDir, to)
    to
  }

  /** Rewrites a part file through Hadoop's checksummed local file system, so its `.crc` sidecar
    * stays consistent.
    */
  private def rewritePart(path: Path, content: String): Unit = {
    val stream =
      PipelineTestSupport.localFileSystem.create(PipelineTestSupport.hadoopPath(path), true)
    try stream.write(content.getBytes(StandardCharsets.UTF_8))
    finally stream.close()
  }

  /** Maps every line of one output in place, keeping each line's part and position. Returns the
    * number of lines changed.
    */
  private def edit(run: Path, job: String, output: NamedOutput)(f: String => String): Int =
    partsOf(run, job, output).map { p =>
      val before = linesOf(p)
      val after = before.map(f)
      if (after != before) rewritePart(p, after.map(_ + "\n").mkString)
      before.zip(after).count { case (a, b) => a != b }
    }.sum

  /** Maps the first line `pick` selects, and no other. */
  private def editFirst(run: Path, job: String, output: NamedOutput)(pick: String => Boolean)(
      f: String => String
  ): Int = {
    var done = false
    edit(run, job, output) { line =>
      if (!done && pick(line)) { done = true; f(line) }
      else line
    }
  }

  private def sha(p: Path): String = "sha256:" + IdHash.hex(IdHash.sha256(Files.readAllBytes(p)))

  private def write(p: Path, text: String): Unit = {
    Files.write(p, text.getBytes(StandardCharsets.UTF_8))
    ()
  }

  /** Makes an edited copy consistent again: every job completion lists its files, and every input
    * read from another job of this run, with their current sizes and hashes; the run completion
    * names the new job-completion hashes. Upstream inputs, the overflow set, the manifest and the
    * outcome are not touched.
    */
  private def rechain(run: Path): Unit = {
    val hashes = CandidateJobNames.All.map { job =>
      val file = outputOf(run, job).resolve(PublicationLayout.JobCompletionFile)
      val before = text(file)
      val c = JobCompletionCodec
        .parse(before)
        .getOrElse(throw new AssertionError("a job completion of " + job))
      val files = c.files.map { f =>
        val p = outputOf(run, job).resolve(f.path)
        PublishedFile(f.path, Files.size(p), sha(p))
      }
      val inputs = c.inputs.map { i =>
        val slash = i.path.indexOf('/')
        val local =
          if (slash < 0 || !CandidateJobNames.All.contains(i.path.substring(0, slash))) None
          else
            Some(outputOf(run, i.path.substring(0, slash)).resolve(i.path.substring(slash + 1)))
              .filter(Files.isRegularFile(_))
        local.fold(i)(p => InputDigest(i.path, Files.size(p), sha(p)))
      }
      val after = JobCompletionCodec.render(c.copy(inputs = inputs, files = files)) +
        (if (before.endsWith("\n")) "\n" else "")
      write(file, after)
      job -> IdHash.textHash(after)
    }.toMap
    val path = run.resolve(CandidatePublicationLayout.CompletionFile)
    val before = text(path)
    val c = CandidateRunCompletionCodec
      .parse(before)
      .getOrElse(throw new AssertionError("a candidate completion"))
    write(
      path,
      CandidateRunCompletionCodec.render(
        c.copy(jobs = c.jobs.map { case (j, _) => j -> hashes(j) })
      ) +
        (if (before.endsWith("\n")) "\n" else "")
    )
  }

  private def inRun(r: CandidateRunResult, copy: Path) = openInRun(r.copy(runDir = copy))

  private def refused(r: CandidateRunResult, copy: Path, expected: String*): Unit = {
    rechain(copy)
    inRun(r, copy) match {
      case Right(_)      => fail("the in-run check accepted a record of another label")
      case Left(refusal) =>
        assertResult(PublicationRefusal.CompletionMismatch, refusal.detail)(refusal.reason)
        expected.foreach(e => assert(refusal.detail.contains(e), refusal.detail))
    }
  }

  private def labelsOf(to: CandidateLabel, features: Boolean): String =
    "carries the labels (" + to.blocking + (if (features) ", " + to.features else "") + ")"

  // ---- the cases, for a run of either label ------------------------------------------------------

  private def level0 = CandidateJobNames.level(0)

  private def blockInputSide(r: CandidateRunResult): Unit = {
    val to = other(r)
    val copy = copyOf(r, "inrun-label-side")
    var blockId = ""
    val n = editFirst(copy, level0, CandidateBlockOutputs.BlockInput)(_ => true) { line =>
      val tree = ok(WireJson.parse(line))
      val in = BlockInputCodec.parse(line).get
      blockId = in.blockId
      val swapped = ok(CandidateSides.decode(in.dblp.head))
      val v = ok(WireJson.parse(CandidateSides.write(relabel(swapped, to))))
      WireJson.render(tree match {
        case WireValue.WObject(fields) =>
          WireValue.WObject(fields.map {
            case ("dblp", WireValue.WArray(items)) => "dblp" -> WireValue.WArray(v +: items.tail)
            case kv                                => kv
          })
        case other => other
      })
    }
    assertResult(1)(n)
    refused(
      r,
      copy,
      "a block-input side of " + blockId,
      "carries the labels (" + to.blocking + ", " + to.features + ")"
    )
  }

  private def block(r: CandidateRunResult): Unit = {
    val to = other(r)
    val copy = copyOf(r, "inrun-label-block")
    val b = blocks(r, 0)
      .find(b => b.disposition == BlockDisposition.Singleton && !b.oversize && to.has(b.family))
      .getOrElse(fail("a level-0 SINGLETON block"))
    val moved = ok(
      CandidateBlock.fromMembers(
        to.blocking,
        b.family,
        b.level,
        b.keyText,
        b.members,
        b.maxBlockSize,
        b.exactGroupId,
        b.provenance.producer,
        b.provenance.runId
      )
    )
    assertResult(1)(edit(copy, level0, CandidateBlockOutputs.Blocks) { line =>
      if (line == CandidateBlock.write(b)) CandidateBlock.write(moved) else line
    })
    // Its membership lines keep the run's label and name the block's new ID, so only the block's
    // own label differs.
    assertResult(b.memberCount.toInt)(edit(copy, level0, CandidateBlockOutputs.Coverage) { line =>
      val c = ok(CandidateCoverage.read(line))
      if (!c.blockId.contains(b.blockId)) line
      else
        CandidateCoverage.write(
          ok(
            CandidateCoverage.create(
              c.subjectKind,
              c.subjectId,
              c.family,
              c.level,
              c.outcome,
              Some(moved.blockId),
              c.keyCount,
              c.blockingPolicyVersion,
              c.provenance
            )
          )
        )
    })
    refused(r, copy, "block " + moved.blockId.value, labelsOf(to, features = false))
  }

  private def coverageLine(r: CandidateRunResult, membership: Boolean): Unit = {
    val to = other(r)
    val copy = copyOf(r, "inrun-label-coverage")
    var subject = ""
    val n = editFirst(copy, level0, CandidateBlockOutputs.Coverage) { line =>
      val c = ok(CandidateCoverage.read(line))
      c.blockId.isDefined == membership && to.has(c.family)
    } { line =>
      val c = ok(CandidateCoverage.read(line))
      subject = c.subjectId
      CandidateCoverage.write(relabel(c, to))
    }
    assertResult(1)(n)
    refused(r, copy, "a coverage line of " + subject, labelsOf(to, features = false))
  }

  private def candidate(r: CandidateRunResult): Unit = {
    val to = other(r)
    val copy = copyOf(r, "inrun-label-candidate")
    val sides = allLines(r.runDir, CandidateJobNames.Subjects, CandidateSubjectOutputs.Subjects)
      .map(l => ok(CandidateSides.read(l)))
      .map(s => s.subjectId -> s)
      .toMap
    val c = candidates(r).find(!_.isPointerForm).getOrElse(fail("an inline candidate"))
    val moved = ok(
      MatchCandidate.fromSides(
        relabel(sides(c.leftId), to),
        relabel(sides(c.rightId), to),
        c.blockIds,
        r.recorded.get.maxInlineBlockIds,
        c.provenance.producer,
        c.provenance.runId
      )
    )
    assert(!moved.isPointerForm)
    assertResult(1)(edit(copy, CandidateJobNames.Cap, CandidateJoinOutputs.Candidates) { line =>
      if (line == MatchCandidate.write(c)) MatchCandidate.write(moved) else line
    })
    refused(r, copy, "candidate " + moved.candidateId.value, labelsOf(to, features = true))
  }

  private def overflowRecord(r: CandidateRunResult): Unit = {
    val to = other(r)
    val copy = copyOf(r, "inrun-label-overflow")
    val o = overflow(r).headOption.getOrElse(fail("an overflow record"))
    assertResult(1)(edit(copy, CandidateJobNames.Cap, CandidateJoinOutputs.Overflow) { line =>
      if (line == CandidateOverflow.write(o)) CandidateOverflow.write(relabel(o, to)) else line
    })
    refused(r, copy, "the overflow record of " + o.subjectId, labelsOf(to, features = true))
  }

  /** Replaces one published link by the same link (candidate, block, level) under the other label:
    * with `family` when given, else its own family, which must be one of the other label's. The new
    * link decodes through core, and the candidate's link count and block digest are unchanged.
    */
  private def link(r: CandidateRunResult, family: Option[BlockingFamily]): Unit = {
    val to = other(r)
    val copy = copyOf(r, "inrun-label-link")
    assert(candidates(r).exists(_.isPointerForm), "the run publishes a pointer-form candidate")
    val l = links(r)
      .find(l => family.forall(f => l.level <= f.lastLevel) && to.has(family.getOrElse(l.family)))
      .getOrElse(fail("a link to move"))
    val moved = ok(
      CandidateBlockLink.create(
        l.candidateId,
        l.blockId,
        family.getOrElse(l.family),
        l.level,
        relabel(l.provenance, to)
      )
    )
    assertResult(Some(to.blocking))(moved.provenance.policyVersion)
    assertResult(1)(edit(copy, CandidateJobNames.Cap, CandidateJoinOutputs.Links) { line =>
      if (line == CandidateBlockLink.write(l)) CandidateBlockLink.write(moved) else line
    })
    refused(
      r,
      copy,
      "a link of " + l.candidateId.value + " to " + l.blockId.value,
      labelsOf(to, features = false)
    )
  }

  private def control(r: CandidateRunResult): Unit = {
    val copy = copyOf(r, "inrun-label-control")
    rechain(copy)
    assert(inRun(r, copy).isRight, inRun(r, copy))
    assertResult(own(r).blocking)(inRun(r, copy).toOption.get.completion.blockingPolicyVersion)
  }

  // ---- blocking-key-v1 run --------------------------------------------------------------------

  test("v1 control: a rechained unchanged copy passes the in-run check") { control(v1Run) }

  test("v1: a candidate-side-v2 side in block-input is refused COMPLETION_MISMATCH") {
    blockInputSide(v1Run)
  }

  test("v1: a block-input line of family WV is refused COMPLETION_MISMATCH") {
    val copy = copyOf(v1Run, "inrun-label-wv")
    var blockId = ""
    assertResult(1)(editFirst(copy, level0, CandidateBlockOutputs.BlockInput)(_ => true) { line =>
      blockId = BlockInputCodec.parse(line).get.blockId
      val tree = ok(WireJson.parse(line))
      WireJson.render(tree match {
        case WireValue.WObject(fields) =>
          WireValue.WObject(fields.map {
            case ("family", _) => "family" -> WireValue.WString("WV")
            case kv            => kv
          })
        case other => other
      })
    })
    // The changed line still decodes: WV resolves through BlockingFamily.AllLabels.
    val changed = allLines(copy, level0, CandidateBlockOutputs.BlockInput)
      .find(l => BlockInputCodec.parse(l).exists(_.blockId == blockId))
    assert(changed.flatMap(BlockInputCodec.parse).exists(_.family.wire == "WV"))
    refused(
      v1Run,
      copy,
      "the block-input line of " + blockId + " names WV",
      "not a family of " + BlockingPolicy.Version
    )
  }

  test("v1: a blocking-key-v2 block is refused COMPLETION_MISMATCH") { block(v1Run) }

  test("v1: a blocking-key-v2 membership coverage line is refused COMPLETION_MISMATCH") {
    coverageLine(v1Run, membership = true)
  }

  test("v1: a blocking-key-v2 no-block coverage line is refused COMPLETION_MISMATCH") {
    coverageLine(v1Run, membership = false)
  }

  test("v1: a candidate of the v2 pair is refused COMPLETION_MISMATCH") { candidate(v1Run) }

  test("v1: an overflow record of the v2 pair is refused COMPLETION_MISMATCH") {
    overflowRecord(v1Run)
  }

  test("v1 links control: a rechained unchanged copy of a run with links passes") {
    assert(links(v1PointerRun).nonEmpty)
    control(v1PointerRun)
  }

  test("v1: a blocking-key-v2 link of family WV is refused COMPLETION_MISMATCH") {
    link(v1PointerRun, Some(BlockingFamily.WV))
  }

  // ---- blocking-key-v2 run --------------------------------------------------------------------

  test("v2 control: a rechained unchanged copy passes the in-run check") { control(v2Run) }

  test("v2: a candidate-side-v1 side in block-input is refused COMPLETION_MISMATCH") {
    blockInputSide(v2Run)
  }

  test("v2: a blocking-key-v1 block is refused COMPLETION_MISMATCH") { block(v2Run) }

  test("v2: a blocking-key-v1 membership coverage line is refused COMPLETION_MISMATCH") {
    coverageLine(v2Run, membership = true)
  }

  test("v2: a blocking-key-v1 no-block coverage line is refused COMPLETION_MISMATCH") {
    coverageLine(v2Run, membership = false)
  }

  test("v2: a candidate of the v1 pair is refused COMPLETION_MISMATCH") { candidate(v2Run) }

  test("v2: an overflow record of the v1 pair is refused COMPLETION_MISMATCH") {
    overflowRecord(v2Run)
  }

  test("v2 links control: a rechained unchanged copy of a run with links passes") {
    assert(links(v2PointerRun).nonEmpty)
    control(v2PointerRun)
  }

  test("v2: a blocking-key-v1 link is refused COMPLETION_MISMATCH") { link(v2PointerRun, None) }
}
