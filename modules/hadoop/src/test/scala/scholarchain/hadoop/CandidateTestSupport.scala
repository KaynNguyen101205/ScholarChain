package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import scala.concurrent.duration.*
import scala.jdk.CollectionConverters.*

import scholarchain.domain.{
  CandidateBlock,
  CandidateBlockLink,
  CandidateCoverage,
  CandidateOverflow,
  MatchCandidate,
  RunId,
  RunIdAllocator
}

// Shared helpers for the candidate-run specs. Every input is SYNTHETIC, built here or in a spec.
// Upstream runs are real DBLP, J02 and identifier runs of the accepted drivers, made under
// modules/hadoop/target only. No helper defaults a blocking value: every configuration file is
// written from three explicit integers (D4).
object CandidateTestSupport {
  import DblpTestSupport.snapshot
  import IdentifierTestSupport.{dblpRun, orcid, sourceRun, upstream}

  val label: String = snapshot + "__candidate"

  val testBounds: CandidateBounds =
    CandidateBounds.design.copy(deadline = 60.seconds, killGrace = 5.seconds)

  val o1: String = orcid("000000021825009")

  // ---- inputs ---------------------------------------------------------------------------------

  /** A DBLP `inproceedings` with a title, a year, authors `(name, orcid attribute)` and DOI links.
    */
  def dblpWork(
      key: String,
      title: String,
      year: Int,
      authors: Vector[(String, Option[String])],
      dois: Vector[String]
  ): String =
    DblpTestSupport.inproceedings(
      key,
      authors.map {
        case (name, Some(id)) => s"""<author orcid="$id">$name</author>"""
        case (name, None)     => s"<author>$name</author>"
      }.mkString + s"<title>$title</title><year>$year</year>" +
        dois.map(d => s"<ee>https://doi.org/$d</ee>").mkString
    )

  /** An OpenAlex work line with a title, a year, a DOI and authorships `(name, orcid)`. */
  def openAlexWork(
      id: String,
      title: String,
      year: Int,
      doi: Option[String],
      authors: Vector[(String, Option[String])]
  ): String = {
    val authorships = authors.map { case (name, o) =>
      val fields = o.map(v => s""""orcid":"https://orcid.org/$v"""").toVector
      s"""{"author":{${fields.mkString(",")}},"raw_author_name":"$name"}"""
    }
    val doiField = doi.map(d => s""","doi":"https://doi.org/$d"""").getOrElse("")
    s"""{"id":"https://openalex.org/$id","title":"$title","publication_year":$year$doiField,""" +
      s""""authorships":[${authorships.mkString(",")}]}"""
  }

  /** The main SYNTHETIC fixture. Mention pairs: the four Smith mentions share `R1|smith|a`, so each
    * has two cross-source partners; (dA1, oA1) also share RX and RW, (dA2, oA2) RW. Jones and White
    * have one partner each. Work pairs: (d1, W1) and (d2, W2). conf/x/3 and its author have no
    * cross-source partner.
    */
  val dblpWorks: Vector[String] = Vector(
    dblpWork(
      "conf/x/1",
      "Graph Databases in Practice.",
      2019,
      Vector("Alice Smith" -> Some(o1), "Bob Jones" -> None),
      Vector("10.5555/x1")
    ),
    dblpWork(
      "conf/x/2",
      "Stream Processing at Scale.",
      2020,
      Vector("Carol White" -> None, "Alice Smith" -> None),
      Vector("10.5555/x2")
    ),
    dblpWork("conf/x/3", "Quantum Widgets Revisited.", 2018, Vector("Zed Zulu" -> None), Vector())
  )

  val openAlexWorks: Vector[String] = Vector(
    openAlexWork(
      "W1",
      "Graph Databases in Practice",
      2019,
      Some("10.5555/x1"),
      Vector("A. Smith" -> Some(o1), "Bob Jones" -> None)
    ),
    openAlexWork(
      "W2",
      "Stream processing at scale",
      2021,
      Some("10.5555/x2"),
      Vector("Carol White" -> None, "Alice Smith" -> None)
    )
  )

  /** The three committed upstream runs of one fixture. */
  final case class Upstreams(
      dblp: PipelineResult,
      source: SourceRunResult,
      identifier: IdentifierRunResult
  ) {
    def runs: Vector[CandidateUpstreamRun] = Vector(
      CandidateUpstreamRun(CandidateRole.DblpExtract, dblp.runDir, dblp.runId, snapshot),
      CandidateUpstreamRun(CandidateRole.SourceNormalize, source.runDir, source.runId, snapshot),
      CandidateUpstreamRun(
        CandidateRole.Identifier,
        identifier.runDir,
        identifier.runId,
        IdentifierTestSupport.label
      )
    )
  }

  def upstreams(
      name: String,
      dblp: Vector[String] = dblpWorks,
      openAlex: Vector[String] = openAlexWorks,
      identifierBounds: IdentifierBounds = IdentifierTestSupport.testBounds
  ): Upstreams = {
    val d = dblpRun(name + "-dblp", dblp*)
    // The candidate run accepts only openalex-slice-v1 (4C-HE-1).
    val s = IdentifierTestSupport.sourceRunUnder(
      OpenAlexWorkAssembly.CandidatePolicyVersion,
      name + "-openalex",
      openAlex*
    )
    val i = IdentifierTestSupport.runIdentifier(
      name + "-identifier",
      Vector(upstream(d), upstream(s)),
      identifierBounds
    )
    if (i.outcome != RunOutcome.Succeeded)
      throw new AssertionError("the identifier upstream did not succeed: " + i.detail)
    Upstreams(d, s, i)
  }

  /** The shared main fixture, built once per test JVM. */
  lazy val main: Upstreams = upstreams("cand-main")

  // ---- blocking-key-v2 (work order 5A-HE-1), SYNTHETIC -----------------------------------------

  /** A DBLP `inproceedings` with a `booktitle`, so J01 writes its venue. */
  def venueDblpWork(
      key: String,
      booktitle: String,
      title: String,
      year: Int,
      authors: Vector[String],
      dois: Vector[String]
  ): String =
    DblpTestSupport.inproceedings(
      key,
      authors.map(name => s"<author>$name</author>").mkString +
        s"<title>$title</title><year>$year</year><booktitle>$booktitle</booktitle>" +
        dois.map(d => s"<ee>https://doi.org/$d</ee>").mkString
    )

  /** An OpenAlex work line with `primary_location.source` (the `openalex-slice-v2` venue) and
    * authorships `(name, institution IDs)`. Every ID is an invented token.
    */
  def venueOpenAlexWork(
      id: String,
      title: String,
      year: Int,
      doi: Option[String],
      venue: Option[(String, String)],
      authors: Vector[(String, Vector[String])]
  ): String = {
    val authorships = authors.map { case (name, institutions) =>
      val inst = institutions
        .map(i => s"""{"id":"https://openalex.org/$i","display_name":"Inst $i"}""")
        .mkString(",")
      s"""{"author":{},"raw_author_name":"$name","institutions":[$inst]}"""
    }
    val doiField = doi.map(d => s""","doi":"https://doi.org/$d"""").getOrElse("")
    val location = venue
      .map { case (sid, name) =>
        s""","primary_location":{"source":{"id":"https://openalex.org/$sid","display_name":"$name"}}"""
      }
      .getOrElse("")
    s"""{"id":"https://openalex.org/$id","title":"$title","publication_year":$year$doiField""" +
      s"""$location,"authorships":[${authorships.mkString(",")}]}"""
  }

  /** The v2 fixture. Work pairs: (conf/v/1, W11) share DOI, title and the venue key `WV|gdc|2019`;
    * (conf/v/2, W12) share only `WV|gdc|2020` (W12's name `GDC 2020` loses its year token), so WV
    * alone forms it. conf/v/3's booktitle `Proceedings` is all stoplist: present venue name, no
    * `VS`, NO_KEY for WV. W13 has no venue. Mentions: the two OpenAlex `Bob Jones` mentions share
    * institution I2, so the RA block `RA|openalex-institution|jones|b|I2` holds two OpenAlex
    * members and no DBLP member: no RA pair can form (P1).
    */
  val v2DblpWorks: Vector[String] = Vector(
    venueDblpWork(
      "conf/v/1",
      "GDC",
      "Graph Databases in Practice.",
      2019,
      Vector("Alice Smith", "Bob Jones"),
      Vector("10.5555/v1")
    ),
    venueDblpWork(
      "conf/v/2",
      "GDC",
      "Learning Index Structures.",
      2020,
      Vector("Carol White"),
      Vector()
    ),
    venueDblpWork("conf/v/3", "Proceedings", "Quantum Widgets.", 2018, Vector("Zed Zulu"), Vector())
  )

  val v2OpenAlexWorks: Vector[String] = Vector(
    venueOpenAlexWork(
      "W11",
      "Graph Databases in Practice",
      2019,
      Some("10.5555/v1"),
      Some("S901" -> "GDC"),
      Vector("A. Smith" -> Vector("I1"), "Bob Jones" -> Vector("I1", "I2"))
    ),
    venueOpenAlexWork(
      "W12",
      "Adaptive Sketches for Streams",
      2020,
      None,
      Some("S902" -> "GDC 2020"),
      Vector("Dan Brown" -> Vector("I3"))
    ),
    venueOpenAlexWork(
      "W13",
      "Another Unrelated Paper",
      2017,
      None,
      None,
      Vector("Bob Jones" -> Vector("I2"))
    )
  )

  /** Upstreams with the OpenAlex run under `openalex-slice-v2` (the `blocking-key-v2` pin). */
  def v2Upstreams(
      name: String,
      dblp: Vector[String] = v2DblpWorks,
      openAlex: Vector[String] = v2OpenAlexWorks
  ): Upstreams = {
    val d = dblpRun(name + "-dblp", dblp*)
    val s = IdentifierTestSupport.sourceRunUnder(
      OpenAlexWorkAssembly.PolicyVersion,
      name + "-openalex",
      openAlex*
    )
    val i = IdentifierTestSupport.runIdentifier(
      name + "-identifier",
      Vector(upstream(d), upstream(s)),
      IdentifierTestSupport.testBounds
    )
    if (i.outcome != RunOutcome.Succeeded)
      throw new AssertionError("the identifier upstream did not succeed: " + i.detail)
    Upstreams(d, s, i)
  }

  /** The shared v2 fixture, built once per test JVM. */
  lazy val v2Main: Upstreams = v2Upstreams("cand-v2-main")

  // ---- configuration --------------------------------------------------------------------------

  /** A Hadoop configuration text with the three blocking values given explicitly, and nothing else
    * but placeholders. There is no default for any of the three.
    */
  def configText(maxBlockSize: Int, maxCandidatesPerMention: Int, maxContextKeys: Int): String =
    s"""configVersion = "scholarchain-config-v1"
       |application { environment = "test-env", region = "zz-test-1" }
       |storage {
       |  rawBucket = "test-bucket-placeholder-raw"
       |  curatedBucket = "test-bucket-placeholder-curated"
       |}
       |matching {
       |  blockingMaxBlockSize = $maxBlockSize
       |  blockingMaxCandidatesPerMention = $maxCandidatesPerMention
       |  blockingMaxContextKeysPerMention = $maxContextKeys
       |}
       |""".stripMargin

  def writeConfig(root: Path, text: String): Path = {
    Files.createDirectories(root)
    Files.write(root.resolve("hadoop.conf"), text.getBytes(StandardCharsets.UTF_8))
  }

  /** The three blocking values of one run. Required, never defaulted. */
  final case class Blocking(maxBlockSize: Int, maxCandidatesPerMention: Int, maxContextKeys: Int) {
    def text: String = configText(maxBlockSize, maxCandidatesPerMention, maxContextKeys)
  }

  def params(
      root: Path,
      up: Vector[CandidateUpstreamRun],
      configPath: Path,
      bounds: CandidateBounds,
      run: RunId,
      splitBytes: Long,
      reducers: Int,
      environment: Map[String, String] = Map.empty,
      blockingPolicyVersion: String = scholarchain.blocking.BlockingPolicy.Version
  ): CandidateRunParams =
    CandidateRunParams(
      up,
      label,
      run,
      root.resolve("candidate-runs"),
      configPath,
      environment,
      PipelineTestSupport.baseCommit,
      PipelineTestSupport.treeStatement,
      splitBytes,
      reducers,
      bounds,
      blockingPolicyVersion
    )

  def runCandidate(
      name: String,
      up: Upstreams,
      blocking: Blocking,
      bounds: CandidateBounds = testBounds,
      seams: CandidateSeams = CandidateSeams.production,
      run: RunId = new RunIdAllocator().allocate(),
      splitBytes: Long = 1L << 30,
      reducers: Int = 2,
      order: Vector[CandidateUpstreamRun] => Vector[CandidateUpstreamRun] = identity,
      blockingPolicyVersion: String = scholarchain.blocking.BlockingPolicy.Version
  ): CandidateRunResult = {
    val root = PipelineTestSupport.freshRoot(name)
    val config = writeConfig(root, blocking.text)
    CandidatePipeline.run(
      params(
        root,
        order(up.runs),
        config,
        bounds,
        run,
        splitBytes,
        reducers,
        Map.empty,
        blockingPolicyVersion
      ),
      seams
    )
  }

  // ---- reading a run --------------------------------------------------------------------------

  def outputDir(r: CandidateRunResult, job: String): Path =
    r.runDir.resolve(job).resolve(PublicationLayout.OutputDirName)

  /** Every line of one named output, files sorted by name. */
  def lines(r: CandidateRunResult, job: String, output: NamedOutput): Vector[String] =
    PipelineTestSupport
      .regularFiles(outputDir(r, job).resolve(output.directory))
      .filter(_.getFileName.toString.startsWith("part-"))
      .sortBy(_.getFileName.toString)
      .flatMap(Files.readAllLines(_, StandardCharsets.UTF_8).asScala.toVector)

  private def decode[A](read: String => Either[Vector[scholarchain.domain.ValidationError], A])(
      line: String
  ): A = read(line).fold(e => throw new AssertionError(e.mkString), identity)

  def candidates(r: CandidateRunResult): Vector[MatchCandidate] =
    lines(r, CandidateJobNames.Cap, CandidateJoinOutputs.Candidates).map(
      decode(MatchCandidate.read)
    )

  def staged(r: CandidateRunResult): Vector[MatchCandidate] =
    lines(r, CandidateJobNames.Join, CandidateJoinOutputs.CandidatesStaged).map(
      decode(MatchCandidate.read)
    )

  def links(r: CandidateRunResult): Vector[CandidateBlockLink] =
    lines(r, CandidateJobNames.Cap, CandidateJoinOutputs.Links).map(decode(CandidateBlockLink.read))

  def overflow(r: CandidateRunResult): Vector[CandidateOverflow] =
    lines(r, CandidateJobNames.Cap, CandidateJoinOutputs.Overflow).map(
      decode(CandidateOverflow.read)
    )

  def blocks(r: CandidateRunResult, level: Int): Vector[CandidateBlock] =
    lines(r, CandidateJobNames.level(level), CandidateBlockOutputs.Blocks).map(
      decode(CandidateBlock.read)
    )

  def coverage(r: CandidateRunResult, level: Int): Vector[CandidateCoverage] =
    lines(r, CandidateJobNames.level(level), CandidateBlockOutputs.Coverage).map(
      decode(CandidateCoverage.read)
    )

  def report(r: CandidateRunResult, job: String): JobReport =
    r.jobs.find(_.job == job).getOrElse(throw new AssertionError("no report for " + job))

  def counter(r: CandidateRunResult, job: String, name: CounterName): Long =
    report(r, job).counter(name)

  /** Every output of every job, each as a sorted vector of lines. */
  def multisets(r: CandidateRunResult): Map[String, Vector[String]] =
    CandidateJobNames.All.flatMap { job =>
      val root = outputDir(r, job)
      PipelineTestSupport
        .regularFiles(root)
        .filter(_.getFileName.toString.startsWith("part-"))
        .map(f => root.relativize(f).getParent.toString)
        .distinct
        .map(dir => (job + "/" + dir) -> lines(r, job, NamedOutput(dir)).sorted)
    }.toMap

  /** Part files of every job as `(job/path, bytes)`, sorted. */
  def partFiles(r: CandidateRunResult): Vector[(String, Vector[Byte])] =
    CandidateJobNames.All
      .flatMap { job =>
        val root = outputDir(r, job)
        PipelineTestSupport
          .regularFiles(root)
          .filter(_.getFileName.toString.startsWith("part-"))
          .map(f => (job + "/" + root.relativize(f).toString) -> Files.readAllBytes(f).toVector)
      }
      .sortBy(_._1)

  def openCandidate(r: CandidateRunResult) =
    CandidateGate.openCandidate(
      PipelineTestSupport.localFileSystem,
      PipelineTestSupport.hadoopPath(r.runDir),
      r.runId,
      label
    )

  def openInRun(r: CandidateRunResult) =
    CandidateGate.openCandidateInRun(
      PipelineTestSupport.localFileSystem,
      PipelineTestSupport.hadoopPath(r.runDir),
      r.runId,
      label
    )

  def text(path: Path): String = new String(Files.readAllBytes(path), StandardCharsets.UTF_8)

  def outcomeText(r: CandidateRunResult): String =
    text(r.runDir.resolve(CandidatePipeline.RunOutcomeFile))

  def manifestText(r: CandidateRunResult): String =
    text(r.runDir.resolve(CandidatePipeline.RunManifestFile))

  def committed(r: CandidateRunResult): Path =
    r.runDir.resolve(CandidatePublicationLayout.CompletionFile)

  def stagedCompletion(r: CandidateRunResult): Path =
    r.runDir.resolve(CandidatePublicationLayout.StagedFile)

  def revoked(r: CandidateRunResult): Path =
    r.runDir.resolve(CandidatePublicationLayout.RevokedFile)

  /** Asserts SUCCEEDED, with the detail as the clue. */
  def succeeded(r: CandidateRunResult): CandidateRunResult = {
    if (r.outcome != RunOutcome.Succeeded)
      throw new AssertionError(s"expected SUCCEEDED, got ${r.outcome.wire}: ${r.detail}")
    r
  }
}
