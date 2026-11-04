package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{AuthorMention, Provenance, SourceType, WorkRecord}

/** Hash-consistent relabelling of a DBLP upstream copy, for the label pre-scan specs. Each edit
  * rewrites J01 `works` or `mentions` and then the job and run completions, as a writer who knows
  * the protocol could (`IdentifierTestSupport.tamperConsistently`). SYNTHETIC inputs only.
  */
object LabelPrescanSupport {
  import IdentifierTestSupport.tamperConsistently

  private def fail(errors: Vector[scholarchain.domain.ValidationError]): Nothing =
    throw new AssertionError(errors.mkString("; "))

  def relabel(p: Provenance, policy: String): Provenance =
    Provenance
      .create(
        p.producer,
        p.sources,
        p.sourcesPointer,
        p.runId,
        Some(policy),
        p.modelVersion,
        p.promptVersion,
        p.textHash
      )
      .fold(fail, identity)

  def relabel(m: AuthorMention, policy: String): AuthorMention =
    AuthorMention
      .create(
        m.mentionId,
        m.workId,
        m.position,
        m.rawName,
        m.normalizedName,
        m.homonymSuffix,
        m.sourceAuthorIds,
        m.affiliationsRaw,
        relabel(m.provenance, policy)
      )
      .fold(fail, identity)

  def relabel(w: WorkRecord, workPolicy: String, authorPolicy: String): WorkRecord =
    WorkRecord
      .create(
        w.workId,
        w.source,
        w.sourceRecordId,
        w.title,
        w.normalizedTitle,
        w.year,
        w.venueId,
        w.doi,
        w.arxivId,
        w.recordType,
        w.sourceUrls,
        w.authors.map(relabel(_, authorPolicy)),
        w.abstractTextRef,
        relabel(w.provenance, workPolicy)
      )
      .fold(fail, identity)

  /** Relabels every J01 works line (the work and its embedded mentions). */
  def relabelWorks(runDir: Path, workPolicy: String, authorPolicy: String): Unit =
    tamperConsistently(runDir, JobNames.Extract, ExtractOutputs.Works.directory)(
      _.map(l =>
        WorkRecord.write(relabel(WorkRecord.read(l).fold(fail, identity), workPolicy, authorPolicy))
      )
    )

  /** Relabels every J01 mentions line. */
  def relabelMentions(runDir: Path, policy: String): Unit =
    tamperConsistently(runDir, JobNames.Extract, ExtractOutputs.Mentions.directory)(
      _.map(l => AuthorMention.write(relabel(AuthorMention.read(l).fold(fail, identity), policy)))
    )

  /** Relabels works, embedded mentions and mention lines alike. */
  def relabelAll(runDir: Path, policy: String): Unit = {
    relabelWorks(runDir, policy, policy)
    relabelMentions(runDir, policy)
  }

  /** Replaces the first J01 mentions line with text that is not author-mention-v1. */
  def breakFirstMention(runDir: Path): Unit =
    tamperConsistently(runDir, JobNames.Extract, ExtractOutputs.Mentions.directory)(lines =>
      "{\"not\":\"a mention\"}" +: lines.drop(1)
    )

  /** Empties J01 works and mentions, keeping their listed (now empty) part files. */
  def emptyWorks(runDir: Path): Unit = {
    tamperConsistently(runDir, JobNames.Extract, ExtractOutputs.Works.directory)(_ => Vector.empty)
    tamperConsistently(runDir, JobNames.Extract, ExtractOutputs.Mentions.directory)(_ =>
      Vector.empty
    )
  }

  def readText(path: Path): String = new String(Files.readAllBytes(path), StandardCharsets.UTF_8)
}

// The identifier driver's DBLP label pre-scan (4F 22 §4, 24 A-6, A-7, 26 B-2, B-4): the observed
// label is recorded, never a constant; a label or decode problem is a driver-level FAILED
// INTEGRITY with run-outcome.json and no manifest; zero works lines are REFUSED
// UPSTREAM_SET_INVALID; an OpenAlex-only run stays legal. SYNTHETIC upstreams.
class IdentifierLabelPrescanSpec extends AnyFunSuite {
  import IdentifierTestSupport.*
  import LabelPrescanSupport.*

  private val o1 = orcid("000000021825009")

  private lazy val dblp = dblpRun(
    "lp-dblp",
    dblpWork(
      "conf/lp/1",
      Vector("A A" -> Some(o1), "B B" -> None),
      Vector("https://doi.org/10.5555/lp1")
    ),
    dblpWork("conf/lp/2", Vector("C C" -> None), Vector())
  )

  private lazy val source = sourceRun(
    "lp-openalex",
    openAlexWork("W1", Some("10.5555/lp1"), Vector(("A A", Some("A1"), Some(o1))))
  )

  private def copyOf(name: String): Path = copyRun(dblp.runDir, name)

  private def dblpUpstream(dir: Path): UpstreamRun =
    UpstreamRun(UpstreamRole.DblpExtract, dir, dblp.runId, DblpTestSupport.snapshot)

  private def run(name: String, dir: Path, bounds: IdentifierBounds = testBounds) =
    runIdentifier(name, Vector(dblpUpstream(dir), upstream(source)), bounds)

  private def manifest(r: IdentifierRunResult): Path =
    r.runDir.resolve(IdentifierPipeline.RunManifestFile)

  private def failedBeforeManifest(r: IdentifierRunResult, reason: IntegrityReason): Unit = {
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(Some(reason.wire), r.detail)(r.failureReason)
    assert(r.detail.startsWith("INTEGRITY " + reason.wire + ": DBLP_EXTRACT pre-scan"), r.detail)
    assert(r.jobs.isEmpty, "no job runs")
    assert(!Files.exists(manifest(r)), "the label is decided before the manifest")
    val outcome = outcomeText(r)
    assert(outcome.contains("\"failureReason\":\"" + reason.wire + "\""), outcome)
    assert(outcome.contains("\"manifestWritten\":false"), outcome)
    assert(openIdentifier(r).isLeft)
  }

  test("a consistent dblp-slice-v1 upstream is accepted and recorded as observed v1") {
    val dir = copyOf("lp-v1")
    relabelAll(dir, "dblp-slice-v1")
    val r = run("lp-v1-run", dir)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    val c = openIdentifier(r).fold(e => throw new AssertionError(e.toString), _.completion)
    assertResult(Vector("dblp-slice-v1", "openalex-slice-v1"))(c.upstreams.map(_.policyVersion))
    assert(
      readText(manifest(r)).contains("\"policyVersion\":\"dblp-slice-v1\""),
      readText(manifest(r))
    )
    val dblpObservations = observations(r).filter(_.source.sourceType == SourceType.Dblp)
    assert(dblpObservations.nonEmpty)
    assert(dblpObservations.forall(_.originPolicyVersion == "dblp-slice-v1"))
  }

  test("a consistent dblp-slice-v2 upstream is accepted and recorded as observed v2") {
    val r = run("lp-v2-run", dblp.runDir)
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    val c = openIdentifier(r).fold(e => throw new AssertionError(e.toString), _.completion)
    assertResult(Vector("dblp-slice-v2", "openalex-slice-v1"))(c.upstreams.map(_.policyVersion))
    assert(
      observations(r)
        .filter(_.source.sourceType == SourceType.Dblp)
        .forall(_.originPolicyVersion == "dblp-slice-v2")
    )
  }

  test("a v2 work with v1 mention lines is FAILED INTEGRITY UNSUPPORTED_UPSTREAM_POLICY") {
    val dir = copyOf("lp-mixed-lines")
    relabelMentions(dir, "dblp-slice-v1")
    val r = run("lp-mixed-lines-run", dir)
    failedBeforeManifest(r, IntegrityReason.UnsupportedUpstreamPolicy)
    assert(r.detail.contains("more than one DBLP label"), r.detail)
  }

  test("a v2 work with v1 embedded mentions is FAILED INTEGRITY UNSUPPORTED_UPSTREAM_POLICY") {
    val dir = copyOf("lp-mixed-embedded")
    relabelWorks(dir, "dblp-slice-v2", "dblp-slice-v1")
    failedBeforeManifest(
      run("lp-mixed-embedded-run", dir),
      IntegrityReason.UnsupportedUpstreamPolicy
    )
  }

  test("a consistent label outside the accepted set is FAILED UNSUPPORTED_UPSTREAM_POLICY") {
    val dir = copyOf("lp-v9")
    relabelAll(dir, "dblp-slice-v9")
    val r = run("lp-v9-run", dir)
    failedBeforeManifest(r, IntegrityReason.UnsupportedUpstreamPolicy)
    assert(r.detail.contains("dblp-slice-v9 is not one of dblp-slice-v1, dblp-slice-v2"), r.detail)
  }

  test("B-4: an undecodable mentions line is FAILED INTEGRITY UPSTREAM_DECODE_FAILED") {
    val dir = copyOf("lp-bad-mention")
    breakFirstMention(dir)
    val r = run("lp-bad-mention-run", dir)
    failedBeforeManifest(r, IntegrityReason.UpstreamDecodeFailed)
    assert(r.detail.contains("mentions/part-"), r.detail)
  }

  test("A-6 order: the line-size refusal wins over an undecodable line, which is never decoded") {
    val dir = copyOf("lp-bad-mention-large")
    breakFirstMention(dir)
    val r = run("lp-bad-mention-large-run", dir, testBounds.copy(maxRecordBytes = 16L))
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(IdentifierPipeline.Refusal.UpstreamLineTooLarge))(r.refusal)
  }

  test("A-7: zero DBLP works lines are REFUSED UPSTREAM_SET_INVALID, with run-outcome.json") {
    val empty = dblpRun("lp-empty-dblp", """<www key="w/1"><title>T</title></www>""")
    val r = runIdentifier("lp-empty-run", Vector(upstream(empty), upstream(source)))
    assertResult(RunOutcome.Refused, r.detail)(r.outcome)
    assertResult(Some(IdentifierPipeline.Refusal.UpstreamSetInvalid))(r.refusal)
    assert(r.detail.contains("no works line"), r.detail)
    assert(r.jobs.isEmpty)
    assert(!Files.exists(manifest(r)))
    assert(outcomeText(r).contains("\"refusalCode\":\"UPSTREAM_SET_INVALID\""), outcomeText(r))
  }

  test("A-6 order: zero works lines win over an undecodable mentions line") {
    val dir = copyOf("lp-empty-bad")
    emptyWorks(dir)
    IdentifierTestSupport.tamperConsistently(
      dir,
      JobNames.Extract,
      ExtractOutputs.Mentions.directory
    )(_ => Vector("not json"))
    val r = run("lp-empty-bad-run", dir)
    assertResult(Some(IdentifierPipeline.Refusal.UpstreamSetInvalid), r.detail)(r.refusal)
  }

  test("an OpenAlex-only identifier run stays legal, with the constant openalex-slice-v1") {
    val r = runIdentifier("lp-openalex-only", Vector(upstream(source)))
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    val c = openIdentifier(r).fold(e => throw new AssertionError(e.toString), _.completion)
    assertResult(Vector("openalex-slice-v1"))(c.upstreams.map(_.policyVersion))
  }

  test("the identifier completion accepts either DBLP label, and no other") {
    val r = run("lp-codec", dblp.runDir)
    val path = committed(r)
    val original = readText(path)
    Vector("dblp-slice-v1" -> true, "dblp-slice-v2" -> true, "dblp-slice-v9" -> false).foreach {
      case (label, ok) =>
        val edited =
          original.replace("\"policyVersion\":\"dblp-slice-v2\"", s"\"policyVersion\":\"$label\"")
        assertResult(ok, label)(IdentifierRunCompletionCodec.parse(edited).isDefined)
    }
  }
}
