package scholarchain.adversarial.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import scala.concurrent.duration._

import org.apache.hadoop.mapreduce.Job
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._

// Helpers for the independent candidate-run tests of work order 4E-TEST-ADVERSARIAL-1 (step 6 of
// next-slice-4e/15).
//
// Every expectation in the Candidate*AdversarialSpec files is written from the frozen policy
// documents (modules/entity-resolution/policy/), the approved decisions of next-slice-4e/19
// (P1-P4, D4), the design 12 as amended by 14, and the candidate-run section of
// modules/hadoop/JOBS.md, never from hadoop-engineer's specs or code. This file builds SYNTHETIC
// upstream runs with the accepted public drivers (DblpPipeline, SourcePipeline,
// IdentifierPipeline, through the 4D adversarial helpers), runs the public CandidatePipeline.run with
// a configuration file it writes or names, and reads the result through the public
// CandidateGate.openCandidate, or physically for internal outputs and failed runs. Nothing here
// deletes: a tamper works on a copy or appends, and a withdrawal is a rename.
//
// CANDIDATE GENERATION ONLY; NOT IDENTITY, NOT A MATCH.
object CandidateAdversarialSupport {

  val DblpSnap = "adv-cand-dblp"
  val SourceSnap = "adv-cand-openalex"
  val IdentifierLabel: String = DblpSnap + "__" + SourceSnap
  val CandLabel: String = IdentifierLabel + "__candidate"
  val BaseCommit = "1111111111111111111111111111111111111111"
  val TreeStatement = "test-engineer adversarial candidate run on an uncommitted working tree"

  val Attach: String = CandidateJobNames.Attach
  val Subjects: String = CandidateJobNames.Subjects
  val Levels: Vector[String] = CandidateJobNames.Levels
  val JoinJob: String = CandidateJobNames.Join
  val CapJob: String = CandidateJobNames.Cap

  /** The 12 §6 design values, with a shorter deadline for a test JVM. Every value is positive. */
  val testBounds: CandidateBounds =
    CandidateBounds.design.copy(deadline = 120.seconds, killGrace = 10.seconds)

  def utf8(text: String): Array[Byte] = text.getBytes(StandardCharsets.UTF_8)

  // ---- synthetic inputs ---------------------------------------------------------------------

  /** One synthetic work. `authors` are (name, ORCID iD or None); `dois` are bare DOIs. */
  final case class W(
      id: String,
      title: String,
      year: Option[Int],
      authors: Vector[(String, Option[String])],
      dois: Vector[String] = Vector.empty
  )

  def a(name: String): (String, Option[String]) = name -> None
  def a(name: String, orcid: String): (String, Option[String]) = name -> Some(orcid)

  /** A DBLP `inproceedings` with the work's key, authors (with the orcid attribute), title, year
    * and one `ee` DOI link per DOI.
    */
  def dblpRecord(w: W): String = {
    val esc = DblpAdversarialSupport.esc
    val sb = new StringBuilder
    sb.append("<inproceedings key=\"").append(esc(w.id)).append("\">")
    w.authors.foreach {
      case (n, Some(o)) =>
        sb.append("<author orcid=\"")
          .append(esc(o))
          .append("\">")
          .append(esc(n))
          .append("</author>")
      case (n, None) => sb.append("<author>").append(esc(n)).append("</author>")
    }
    sb.append("<title>").append(esc(w.title)).append("</title>")
    w.year.foreach(y => sb.append("<year>").append(y).append("</year>"))
    sb.append("<booktitle>ADV</booktitle>")
    w.dois.foreach(d => sb.append("<ee>").append(esc("https://doi.org/" + d)).append("</ee>"))
    sb.append("</inproceedings>")
    sb.toString
  }

  /** An OpenAlex work line: id, title, publication_year, doi (first DOI only), authorships. */
  def openAlexLine(w: W): String = {
    import SourceAdversarialSupport.{arr, obj, s}
    val authorships = w.authors.map { case (n, o) =>
      obj(
        "author" -> obj(o.map(v => "orcid" -> s("https://orcid.org/" + v)).toSeq*),
        "raw_author_name" -> s(n)
      )
    }
    val fields = Vector("id" -> s("https://openalex.org/" + w.id), "title" -> s(w.title)) ++
      w.year.map(y => "publication_year" -> y.toString).toVector ++
      w.dois.headOption.map(d => "doi" -> s("https://doi.org/" + d)).toVector ++
      Vector("authorships" -> arr(authorships*))
    obj(fields*)
  }

  // ---- upstream runs ------------------------------------------------------------------------

  final case class Up(
      dblp: DblpAdversarialSupport.Run,
      source: SourceAdversarialSupport.SRun,
      identifier: IdentifierAdversarialSupport.IRun
  ) {
    def runs: Vector[CandidateUpstreamRun] = Vector(
      CandidateUpstreamRun(CandidateRole.DblpExtract, dblp.runDir, dblp.runId, dblp.snapshot),
      CandidateUpstreamRun(
        CandidateRole.SourceNormalize,
        source.runDir,
        source.runId,
        source.snapshot
      ),
      CandidateUpstreamRun(
        CandidateRole.Identifier,
        identifier.runDir,
        identifier.runId,
        identifier.params.snapshot
      )
    )
    def describe: String =
      s"dblp=${dblp.runDir} source=${source.runDir} identifier=${identifier.runDir}"
  }

  def upstreams(
      label: String,
      dblp: Vector[W],
      openAlex: Vector[W],
      identifierBounds: IdentifierBounds = IdentifierAdversarialSupport.testBounds,
      dblpSnap: String = DblpSnap,
      sourceSnap: String = SourceSnap,
      identifierLabel: String = IdentifierLabel
  ): Up = {
    val ids = IdentifierAdversarialSupport
    val d = ids.requireSucceeded(ids.dblpUpstream(label + "-dblp", dblp.map(dblpRecord), dblpSnap))
    // Pinned to openalex-slice-v1 (4C-TE-2): the candidate run accepts only that label (JOBS.md,
    // candidate run, "OpenAlex pin"), and every frozen candidate expectation was computed on v1.
    val s = ids.requireSucceeded(
      ids.sourceUpstream(
        label + "-openalex",
        openAlex.map(openAlexLine),
        sourceSnap,
        openAlexPolicy = Some(SourceAdversarialSupport.OpenAlexV1)
      )
    )
    val i = ids.runIdentifier(
      label + "-identifier",
      Vector(ids.up(d), ids.up(s)),
      identifierBounds,
      ids.seams(),
      ids.freshRunId(),
      1L << 30,
      2,
      identifierLabel
    )
    if (i.outcome != RunOutcome.Succeeded)
      throw new AssertionError("the identifier upstream did not succeed: " + i.describe)
    measure(s"upstream $label dblp=${d.runDir} source=${s.runDir} identifier=${i.runDir}")
    Up(d, s, i)
  }

  // ---- configuration (D4: three explicit integers, no default anywhere) ----------------------

  def configText(size: String, cap: String, ctx: String): String =
    s"""configVersion = "scholarchain-config-v1"
       |application { environment = "adv-env", region = "zz-adv-1" }
       |storage {
       |  rawBucket = "adv-bucket-placeholder-raw"
       |  curatedBucket = "adv-bucket-placeholder-curated"
       |}
       |matching {
       |  blockingMaxBlockSize = $size
       |  blockingMaxCandidatesPerMention = $cap
       |  blockingMaxContextKeysPerMention = $ctx
       |}
       |""".stripMargin

  def configOf(size: Int, cap: Int, ctx: Int): String =
    configText(size.toString, cap.toString, ctx.toString)

  /** The committed configuration files of the expectation runs. */
  def committedConfig(name: String): Path =
    repositoryRoot.resolve("tests/adversarial/hadoop/expected/configs").resolve(name)

  // ---- candidate runs -----------------------------------------------------------------------

  final case class CRun(root: Path, params: CandidateRunParams, result: CandidateRunResult) {
    def runDir: Path = result.runDir
    def outcome: RunOutcome = result.outcome
    def runId: RunId = result.runId
    def report(job: String): Option[JobReport] = result.jobs.find(_.job == job)
    def counter(job: String, group: String, name: String): Long =
      report(job).flatMap(_.counters.get(group)).flatMap(_.get(name)).getOrElse(0L)
    def cand(job: String, name: String): Long =
      counter(job, CandidateCounters.CandidateGroup, name)
    def ingest(job: String, name: String): Long =
      counter(job, CandidateCounters.Input.group, name)
    def outputDir(job: String): Path = runDir.resolve(job).resolve(PublicationLayout.OutputDirName)
    def describe: String =
      s"outcome=${outcome.wire} detail=${result.detail} refusal=${result.refusal} " +
        s"reason=${result.failureReason} bound=${result.boundKind} " +
        s"completion=${result.candidateRunCompletion} published=${result.candidatePublished}"
  }

  def freshRunId(): RunId = new RunIdAllocator().allocate()

  def params(
      root: Path,
      ups: Vector[CandidateUpstreamRun],
      config: Path,
      bounds: CandidateBounds = testBounds,
      runId: RunId = freshRunId(),
      reducers: Int = 2,
      splitBytes: Long = 1L << 30,
      environment: Map[String, String] = Map.empty,
      snapshot: String = CandLabel,
      baseCommit: String = BaseCommit
  ): CandidateRunParams =
    CandidateRunParams(
      ups,
      snapshot,
      runId,
      root.resolve("candidate-runs"),
      config,
      environment,
      baseCommit,
      TreeStatement,
      splitBytes,
      reducers,
      bounds
    )

  def writeConfig(root: Path, text: String): Path = {
    Files.createDirectories(root)
    Files.write(root.resolve("hadoop.conf"), utf8(text))
  }

  /** One candidate run over `ups` with a configuration file holding exactly `configText`. */
  def runWith(
      label: String,
      ups: Vector[CandidateUpstreamRun],
      configText: String,
      bounds: CandidateBounds = testBounds,
      seams: CandidateSeams = CandidateSeams.production,
      runId: RunId = freshRunId(),
      reducers: Int = 2,
      splitBytes: Long = 1L << 30,
      environment: Map[String, String] = Map.empty
  ): CRun = {
    val root = freshWorkDir(label)
    val config = writeConfig(root, configText)
    val p = params(root, ups, config, bounds, runId, reducers, splitBytes, environment)
    CRun(root, p, CandidatePipeline.run(p, seams))
  }

  def run(
      label: String,
      up: Up,
      size: Int,
      cap: Int,
      ctx: Int,
      bounds: CandidateBounds = testBounds,
      seams: CandidateSeams = CandidateSeams.production,
      reducers: Int = 2
  ): CRun =
    runWith(label, up.runs, configOf(size, cap, ctx), bounds, seams, reducers = reducers)

  /** A run with a committed configuration file, used as it is. */
  def runCommitted(
      label: String,
      ups: Vector[CandidateUpstreamRun],
      config: Path,
      bounds: CandidateBounds = testBounds,
      seams: CandidateSeams = CandidateSeams.production
  ): CRun = {
    val root = freshWorkDir(label)
    val p = params(root, ups, config, bounds)
    CRun(root, p, CandidatePipeline.run(p, seams))
  }

  def seams(
      customize: (String, Job) => Unit = (_, _) => (),
      afterJob: (String, Path) => Unit = (_, _) => (),
      beforeStage: Path => Unit = _ => (),
      beforeFinalSample: Path => Unit = _ => (),
      afterCommit: Path => Unit = _ => (),
      jvm: () => JvmFacts = () => JvmFacts.current
  ): CandidateSeams =
    CandidateSeams(
      new HadoopJobControl(_),
      customize,
      afterJob,
      beforeStage,
      beforeFinalSample,
      afterCommit,
      jvm
    )

  /** Replaces one mapper class of a job, whether it is set through MultipleInputs or directly. */
  def replaceMapper(job: Job, from: Class[?], to: Class[?]): Unit = {
    val key = "mapreduce.input.multipleinputs.dir.mappers"
    val conf = job.getConfiguration
    val listed = Option(conf.get(key))
    if (listed.exists(_.contains(from.getName)))
      conf.set(key, listed.get.replace(from.getName, to.getName))
    else job.setMapperClass(to.asInstanceOf[Class[org.apache.hadoop.mapreduce.Mapper[?, ?, ?, ?]]])
  }

  // ---- reading ------------------------------------------------------------------------------

  def fs = DblpAdversarialSupport.localFs
  def hp(p: Path) = DblpAdversarialSupport.hadoopPath(p)

  def openCandidate(
      r: CRun,
      runId: Option[RunId] = None,
      snapshot: String = CandLabel
  ): Either[PublicationRefused, CandidatePublished] =
    CandidateGate.openCandidate(fs, hp(r.runDir), runId.getOrElse(r.runId), snapshot)

  def refusal(r: CRun): Option[String] = openCandidate(r).left.toOption.map(_.reason.wire)

  def linesOf(file: Path): Vector[String] = DblpAdversarialSupport.linesOf(file)

  /** Lines of one consumer output, read only through openCandidate. A refusal fails the test. */
  def published(r: CRun, job: String, output: NamedOutput): Vector[String] =
    openCandidate(r) match {
      case Left(refused) => throw new AssertionError(s"not published: $refused; ${r.describe}")
      case Right(p)      =>
        p.paths(job, output).flatMap(path => linesOf(java.nio.file.Paths.get(path.toUri)))
    }

  def partFiles(dir: Path): Vector[Path] = IdentifierAdversarialSupport.partFiles(dir)

  def physical(r: CRun, job: String, output: String): Vector[String] =
    partFiles(r.outputDir(job).resolve(output)).flatMap(linesOf)

  def json(lines: Vector[String]): Vector[ujson.Value] = lines.map(ujson.read(_))

  def stagedCandidates(r: CRun): Vector[ujson.Value] =
    json(physical(r, JoinJob, CandidateJoinOutputs.CandidatesStaged.directory))

  def publishedCandidates(r: CRun): Vector[ujson.Value] =
    json(published(r, CapJob, CandidateJoinOutputs.Candidates))

  def publishedLinks(r: CRun): Vector[ujson.Value] =
    json(published(r, CapJob, CandidateJoinOutputs.Links))

  def publishedOverflow(r: CRun): Vector[ujson.Value] =
    json(published(r, CapJob, CandidateJoinOutputs.Overflow))

  def publishedBlocks(r: CRun): Vector[ujson.Value] =
    Levels.flatMap(l => json(published(r, l, CandidateBlockOutputs.Blocks)))

  def publishedCoverage(r: CRun): Vector[ujson.Value] =
    Levels.flatMap(l => json(published(r, l, CandidateBlockOutputs.Coverage)))

  def committed(r: CRun): Path = r.runDir.resolve(CandidatePublicationLayout.CompletionFile)
  def staged(r: CRun): Path = r.runDir.resolve(CandidatePublicationLayout.StagedFile)
  def revoked(r: CRun): Path = r.runDir.resolve(CandidatePublicationLayout.RevokedFile)
  def outcomePath(r: CRun): Path = r.runDir.resolve(CandidatePipeline.RunOutcomeFile)
  def manifestPath(r: CRun): Path = r.runDir.resolve(CandidatePipeline.RunManifestFile)

  def jsonFile(p: Path): ujson.Value = ujson.read(fileText(p))

  def sha(bytes: Array[Byte]): String = "sha256:" + IdHash.hex(IdHash.sha256(bytes))

  def requireSucceeded(r: CRun): CRun = {
    if (r.outcome != RunOutcome.Succeeded)
      throw new AssertionError("expected SUCCEEDED: " + r.describe)
    r
  }

  def measure(text: String): Unit = println("ADVERSARIAL-MEASURE " + text)

  // ---- the independent expectation, compared field by field -----------------------------------

  /** Every difference between a finished run and an expectation file written by
    * tests/contracts/tools/candidate_expected.py (run mode). Owner of a difference:
    * hadoop-engineer, unless the expectation's reading (its `interpretedCounters`, or a rule it
    * cites) is shown wrong against the policy, the planning records or JOBS.md (test-engineer).
    */
  def differences(r: CRun, expected: ujson.Value): Vector[String] = {
    val out = Vector.newBuilder[String]
    def same(what: String, want: ujson.Value, got: ujson.Value): Unit =
      if (want != got)
        out += s"$what\n  expected ${ujson.write(want)}\n  actual   ${ujson.write(got)}"
    def strs(v: Iterable[String]): ujson.Value = ujson.Arr.from(v.map(ujson.Str(_)))

    // blocks
    val gotBlocks = publishedBlocks(r).map { b =>
      b("blockId").str -> ujson.Obj(
        "subjectKind" -> b("subjectKind"),
        "family" -> b("family"),
        "level" -> b("level"),
        "keyText" -> b("keyText"),
        "rootBlockId" -> b("rootBlockId"),
        "memberCount" -> b("memberCount"),
        "sourceCounts" -> ujson.Obj.from(
          b("sourceCounts").arr.map(x => x("sourceType").str -> x("count"))
        ),
        "maxBlockSize" -> b("maxBlockSize"),
        "oversize" -> b("oversize"),
        "disposition" -> b("disposition"),
        "exactGroupId" -> b("exactGroupId"),
        "memberDigest" -> b("memberDigest"),
        "members" -> strs(b("members").arr.map(_("subjectId").str))
      )
    }.toMap
    val wantBlocks = expected("blocks").arr.map { b =>
      val o = ujson.Obj.from(b.obj.filter(_._1 != "blockId"))
      b("blockId").str -> o
    }.toMap
    same("block IDs", strs(wantBlocks.keys.toVector.sorted), strs(gotBlocks.keys.toVector.sorted))
    (wantBlocks.keySet & gotBlocks.keySet).toVector.sorted.foreach { id =>
      same("block " + id, wantBlocks(id), gotBlocks(id))
    }

    // coverage, as multisets of normalized lines
    val gotCov = publishedCoverage(r).map { x =>
      ujson.write(
        ujson.Obj(
          "subjectKind" -> x("subjectKind"),
          "subjectId" -> x("subjectId"),
          "family" -> x("family"),
          "level" -> x("level"),
          "outcome" -> x("outcome"),
          "blockId" -> x("blockId"),
          "keyCount" -> x("keyCount"),
          "source" -> x("provenance")("sources")(0)
        ),
        sortKeys = true
      )
    }
    val wantCov = expected("coverage").arr.toVector.map(x => ujson.write(x, sortKeys = true))
    same("coverage line count", ujson.Num(wantCov.size.toDouble), ujson.Num(gotCov.size.toDouble))
    same("coverage lines expected but absent", strs(wantCov.diff(gotCov).sorted), ujson.Arr())
    same("coverage lines present but not expected", ujson.Arr(), strs(gotCov.diff(wantCov).sorted))

    // candidates: staged (internal) and published (through the gate)
    val keys = Vector(
      "subjectKind",
      "leftId",
      "rightId",
      "left",
      "right",
      "blockCount",
      "blockDigest",
      "blockIds",
      "exactGroupIds",
      "exactConflictIds",
      "features"
    )
    def view(c: ujson.Value): ujson.Value = ujson.Obj.from(keys.map(k => k -> c(k)))
    val wantAll = expected("stagedCandidates").arr.toVector
    def compareCands(title: String, got: Vector[ujson.Value], want: Vector[ujson.Value]): Unit = {
      val g = got.map(c => c("candidateId").str -> c).toMap
      val w = want.map(c => c("candidateId").str -> c).toMap
      same(title + " candidate IDs", strs(w.keys.toVector.sorted), strs(g.keys.toVector.sorted))
      (w.keySet & g.keySet).toVector.sorted.foreach { id =>
        same(title + " candidate " + id, view(w(id)), view(g(id)))
        val pointer = w(id)("form").str == "POINTER"
        val sp = g(id)("provenance")("sourcesPointer")
        same(
          title + " candidate form " + id,
          if (pointer) ujson.Str("blocks-by-candidate:" + id) else ujson.Null,
          sp
        )
      }
      same(title + " candidate count", ujson.Num(want.size.toDouble), ujson.Num(got.size.toDouble))
    }
    compareCands("staged", stagedCandidates(r), wantAll)
    compareCands("published", publishedCandidates(r), wantAll.filter(_("published").bool))

    // links, overflow
    val gotLinks = publishedLinks(r).map(l =>
      ujson.write(
        ujson.Obj(
          "candidateId" -> l("candidateId"),
          "blockId" -> l("blockId"),
          "family" -> l("family"),
          "level" -> l("level")
        ),
        sortKeys = true
      )
    )
    val wantLinks = expected("links").arr.toVector.map(x => ujson.write(x, sortKeys = true))
    same("links", strs(wantLinks.sorted), strs(gotLinks.sorted))
    val gotOver = publishedOverflow(r).map(o =>
      ujson.write(
        ujson.Obj(
          "subjectKind" -> o("subjectKind"),
          "subjectId" -> o("subjectId"),
          "source" -> o("source"),
          "distinctCandidates" -> o("distinctCandidates"),
          "cap" -> o("cap"),
          "withheldPairs" -> o("withheldPairs")
        ),
        sortKeys = true
      )
    )
    val wantOver = expected("overflow").arr.toVector.map(x => ujson.write(x, sortKeys = true))
    same("overflow", strs(wantOver.sorted), strs(gotOver.sorted))

    // the outcome's P2 coverage report and the per-level facts
    val outcome = jsonFile(outcomePath(r))
    def reportView(v: ujson.Value): ujson.Value = {
      val o = ujson.Obj.from(v.obj.filter(_._1 != "recordsWithoutCandidate"))
      val rows = v("recordsWithoutCandidate").arr
        .map(x => s"${x("reason").str}/${x("subjectKind").str}" -> x("subjects").num)
        .filter(_._2 != 0)
        .sortBy(_._1)
      o("recordsWithoutCandidate") = ujson.Obj.from(rows.map { case (k, n) => k -> ujson.Num(n) })
      o
    }
    same(
      "coverageReport",
      reportView(expected("coverageReport")),
      reportView(outcome("coverageReport"))
    )
    same("largestBlockPerLevel", expected("largestBlockPerLevel"), outcome("largestBlockPerLevel"))
    same(
      "withinSourcePairsNotEmitted",
      expected("withinSourcePairsNotEmitted"),
      outcome("withinSourcePairsNotEmitted")
    )
    out.result()
  }

  /** Counter differences, split into those JOBS.md states and those the expectation interprets. */
  def counterDifferences(r: CRun, expected: ujson.Value): (Vector[String], Vector[String]) = {
    val stated = Vector.newBuilder[String]
    val interpreted = Vector.newBuilder[String]
    CandidateJobNames.All.foreach { job =>
      val interp = expected("interpretedCounters")(job).obj.keySet
      val want = expected("counters")(job).obj
      val got: Map[String, Long] = r
        .report(job)
        .map(
          _.counters.toVector
            .flatMap { case (g, m) =>
              m.toVector.collect {
                case (n, v)
                    if g == CandidateCounters.CandidateGroup || g == CandidateCounters.Input.group =>
                  (g + "/" + n) -> v
              }
            }
            .toMap
        )
        .getOrElse(Map.empty)
      want.foreach { case (name, v) =>
        val actual = got.get(name)
        if (!actual.contains(v.num.toLong)) {
          val line = s"$job $name expected ${v.num.toLong} actual ${actual.getOrElse("absent")}"
          if (interp(name)) interpreted += line else stated += line
        }
      }
      (got.keySet -- want.keySet).toVector.sorted.foreach { name =>
        stated += s"$job $name present but not in the catalog the expectation lists"
      }
    }
    (stated.result(), interpreted.result())
  }

  def expectedFile(name: String): ujson.Value =
    ujson.read(fileText(repositoryRoot.resolve("tests/adversarial/hadoop/expected").resolve(name)))
}

/** A J06b link mapper that drops the first staged link it sees in each task (A-14: a link count
  * that is not blockCount). SYNTHETIC fault, placed through the customize seam.
  */
class AdvDroppingLinkMapper extends CapLinkMapper {
  private var dropped = false
  override protected def map(
      offset: org.apache.hadoop.io.LongWritable,
      line: org.apache.hadoop.io.Text,
      context: Ctx
  ): Unit =
    if (!dropped) dropped = true else super.map(offset, line, context)
}

/** A J06b link mapper that sends every staged link twice (A-14: a link count above blockCount). */
class AdvDuplicatingLinkMapper extends CapLinkMapper {
  override protected def map(
      offset: org.apache.hadoop.io.LongWritable,
      line: org.apache.hadoop.io.Text,
      context: Ctx
  ): Unit = {
    super.map(offset, line, context)
    super.map(offset, line, context)
  }
}

/** A J06b link mapper that replaces every staged link's blockId with a valid cbk1 ID of another
  * key, keeping the count (A-14: a link digest that is not blockDigest).
  */
class AdvRekeyedLinkMapper extends CapLinkMapper {
  override protected def map(
      offset: org.apache.hadoop.io.LongWritable,
      line: org.apache.hadoop.io.Text,
      context: Ctx
  ): Unit = {
    val v = ujson.read(line.toString)
    val other = "cbk1:" + IdHash.hex(IdHash.sha256(v("link")("blockId").str.getBytes)).take(32)
    v("link")("blockId") = other
    super.map(offset, new org.apache.hadoop.io.Text(ujson.write(v)), context)
  }
}

/** A J06b link mapper that renames every staged link's candidateId to a valid mc1 ID that names no
  * staged candidate (A-14: an orphan link, absent candidate).
  */
class AdvOrphanLinkMapper extends CapLinkMapper {
  override protected def map(
      offset: org.apache.hadoop.io.LongWritable,
      line: org.apache.hadoop.io.Text,
      context: Ctx
  ): Unit = {
    val v = ujson.read(line.toString)
    val other = "mc1:" + IdHash.hex(IdHash.sha256(v("link")("candidateId").str.getBytes)).take(32)
    v("link")("candidateId") = other
    super.map(offset, new org.apache.hadoop.io.Text(ujson.write(v)), context)
  }
}

/** A J06b link mapper that renames every staged link's candidateId to the ID of an INLINE-form
  * candidate with the same left subject, read from the job key `adv.inline.target.<leftId>` (A-14:
  * an orphan link that names an inline-form candidate).
  */
class AdvInlineTargetLinkMapper extends CapLinkMapper {
  override protected def map(
      offset: org.apache.hadoop.io.LongWritable,
      line: org.apache.hadoop.io.Text,
      context: Ctx
  ): Unit = {
    val v = ujson.read(line.toString)
    val target = context.getConfiguration.get("adv.inline.target." + v("leftId").str)
    if (target != null) v("link")("candidateId") = target
    super.map(offset, new org.apache.hadoop.io.Text(ujson.write(v)), context)
  }
}

/** A J06a pair mapper that changes the year of every side in the block-input lines of one family,
  * named by the job key `adv.family`, so two fragments of one pair carry sides that differ in
  * content (deviation 5: structural fragment comparison must see MEMBER_SUMMARY_MISMATCH).
  */
class AdvSideAlteringPairMapper extends PairMapper {
  override protected def map(
      offset: org.apache.hadoop.io.LongWritable,
      line: org.apache.hadoop.io.Text,
      context: Ctx
  ): Unit = {
    val v = ujson.read(line.toString)
    val family = context.getConfiguration.get("adv.family")
    if (v("family").str == family)
      Vector("dblp", "openAlex").foreach { k =>
        v(k).arr.foreach { side =>
          side.obj.get("year").foreach {
            case ujson.Num(y) => side("year") = y - 1
            case _            => ()
          }
        }
      }
    super.map(offset, new org.apache.hadoop.io.Text(ujson.write(v)), context)
  }
}

/** A J06a pair mapper that rewrites every side of the block-input lines of one family with its
  * object keys in reverse order: the same parsed value, other bytes (deviation 5, the converse).
  */
class AdvSideReorderingPairMapper extends PairMapper {
  override protected def map(
      offset: org.apache.hadoop.io.LongWritable,
      line: org.apache.hadoop.io.Text,
      context: Ctx
  ): Unit = {
    val v = ujson.read(line.toString)
    val family = context.getConfiguration.get("adv.family")
    if (v("family").str == family)
      Vector("dblp", "openAlex").foreach { k =>
        v(k) = ujson.Arr.from(v(k).arr.map(s => ujson.Obj.from(s.obj.toVector.reverse)))
      }
    super.map(offset, new org.apache.hadoop.io.Text(ujson.write(v)), context)
  }
}

/** A J06b reducer that fails every attempt with no signal (C-G10). Synthetic. */
class AdvFailingCapReducer extends CapReducer {
  override protected def setup(context: Ctx): Unit =
    throw new IllegalStateException("adversarial J06b reducer failure (synthetic)")
}
