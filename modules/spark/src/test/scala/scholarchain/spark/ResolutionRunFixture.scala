package scholarchain.spark

import java.nio.file.{Files, LinkOption, Path, Paths}

import scala.collection.JavaConverters._

import scholarchain.domain._
import scholarchain.domain.ResolutionRunSamples.OutcomeArgs

/** SYNTHETIC resolution run directories for the Scala 2.12 reader's tests, written with the
  * `core212` codecs only.
  *
  * Every artifact line is the `core212` encoder's output (`ResolutionWire.encodeLine`) of a record
  * decoded from a frozen golden vector of `modules/core/src/test/resources/resolution`, followed by
  * one LF; the completion and the outcome are the `core212` encoders' output of values built with
  * `ResolutionRunCompletion.create` and `ResolutionRunOutcome.create`. The records are not mutually
  * consistent (the reader recomputes no invariant), and no file is real data. The layout is JOBS.md
  * "Run layout" (record 237 H-3).
  */
object ResolutionRunFixture {

  val Rid: RunId = ResolutionFixtures.Rid
  val Snapshot: String = ResolutionRunSamples.Snapshot
  val OtherRid: RunId = ResolutionFixtures.runId("5a0e99")

  /** `sha256:` of a DRAFT policy revision, for every DRAFT refusal regression: since work order
    * 5A-SE-ACC (human order phase-5a/556 section 2) the hash of the pinned DRAFT fixture's bytes
    * (`DraftPolicyFixture`, the final DRAFT `cf75487f…e627`), read from the fixture, never the live
    * policy file, which is accepted. Before it was the implementation specification's
    * `aaf3c621…265e` (order 276), still refused (`DraftPolicyFixture.AllDraftSha256s`).
    */
  lazy val DraftSha256: String = DraftPolicyFixture.Sha256

  val Job: String = "ResearcherResolutionJob"
  val Output: String = Job + "/output"

  def dirOf(a: ResolutionArtifact): String =
    a match {
      case ResolutionArtifact.Authorships      => "authorships"
      case ResolutionArtifact.Counts           => "counts"
      case ResolutionArtifact.DerivedDecisions => "derived-decisions"
      case ResolutionArtifact.Membership       => "membership"
      case ResolutionArtifact.Researchers      => "researchers"
      case ResolutionArtifact.ReviewItems      => "review-items"
    }

  def part(a: ResolutionArtifact, n: Int = 0): String =
    Output + "/" + dirOf(a) + "/part-r-" + "%05d".format(n)

  def sha(bytes: Array[Byte]): String = "sha256:" + IdHash.hex(IdHash.sha256(bytes))

  val LF: Array[Byte] = Array[Byte](0x0a)

  /** One canonical line, with its LF, of the golden vector `golden` re-encoded by `codec`. */
  def line[T](codec: WireCodec[T], golden: String): Array[Byte] = {
    val value =
      ResolutionFixtures.ok(
        ResolutionWire.decodeLine(codec, ResolutionFixtures.goldenBytes(golden))
      )
    ResolutionWire.encodeLine(codec, value) ++ LF
  }

  def authorshipMapped: Array[Byte] = line(AuthorshipRecord, "authorship-resolution-mapped")
  def authorshipUncovered: Array[Byte] = line(AuthorshipRecord, "authorship-resolution-uncovered")
  def countLine: Array[Byte] = line(ResearcherCount, "researcher-count")
  def derivedLine: Array[Byte] = line(MatchDecisionV2, "match-decision-v2-mention-researcher")
  def membershipMapped: Array[Byte] = line(ResearcherMembership, "researcher-membership-mapped")

  def membershipLines: Array[Byte] =
    membershipMapped ++
      line(ResearcherMembership, "researcher-membership-uncovered") ++
      line(ResearcherMembership, "researcher-membership-conflict")

  def researcherLine: Array[Byte] = line(CanonicalResearcher, "researcher-resolution-row")

  def reviewLines: Array[Byte] =
    line(ReviewQueueItem, "review-queue-item-component-blocked") ++
      line(ReviewQueueItem, "review-queue-item-orcid-split") ++
      line(ReviewQueueItem, "review-queue-item-anchor-shared")

  /** The default artifact files: every artifact non-empty, AUTHORSHIPS in two files. */
  def defaultFiles: Vector[(String, Array[Byte])] =
    Vector(
      part(ResolutionArtifact.Authorships, 0) -> authorshipMapped,
      part(ResolutionArtifact.Authorships, 1) -> authorshipUncovered,
      part(ResolutionArtifact.Counts) -> countLine,
      part(ResolutionArtifact.DerivedDecisions) -> derivedLine,
      part(ResolutionArtifact.Membership) -> membershipLines,
      part(ResolutionArtifact.Researchers) -> researcherLine,
      part(ResolutionArtifact.ReviewItems) -> reviewLines
    )

  /** Records per artifact of `defaultFiles`. */
  val DefaultRecords: Map[ResolutionArtifact, Long] = Map(
    ResolutionArtifact.Authorships -> 2L,
    ResolutionArtifact.Counts -> 1L,
    ResolutionArtifact.DerivedDecisions -> 1L,
    ResolutionArtifact.Membership -> 3L,
    ResolutionArtifact.Researchers -> 1L,
    ResolutionArtifact.ReviewItems -> 3L
  )

  def lfCount(bytes: Array[Byte]): Long = bytes.count(_ == 0x0a).toLong

  /** The `artifacts` member for `files`: each artifact's files below its directory, sorted under
    * `UnsignedUtf8`, with their LF counts as `records`.
    */
  def artifactsOf(files: Vector[(String, Array[Byte])]): Vector[RrcArtifact] =
    ResolutionArtifact.values.map { a =>
      val prefix = Output + "/" + dirOf(a) + "/"
      val mine = files
        .filter(_._1.startsWith(prefix))
        .sortWith((x, y) => UnsignedUtf8.compare(x._1, y._1) < 0)
      RrcArtifact(
        a,
        a.schemaVersion,
        mine.map(f => lfCount(f._2)).sum,
        mine.map(f => RrcListedFile(f._1, f._2.length.toLong, sha(f._2)))
      )
    }

  /** What `write` left. */
  final case class Written(
      runDir: Path,
      files: Vector[(String, Array[Byte])],
      completion: ResolutionRunCompletion,
      completionBytes: Array[Byte],
      outcomeBytes: Array[Byte]
  ) {
    def path(relative: String): Path = runDir.resolve(relative)
    def completionPath: Path = runDir.resolve(ResolutionRunCompletion.FileName)
    def outcomePath: Path = runDir.resolve(ResolutionRunOutcome.FileName)
  }

  def completionOf(
      files: Vector[(String, Array[Byte])],
      policySha256: String,
      runId: RunId,
      snapshot: String,
      editArtifacts: Vector[RrcArtifact] => Vector[RrcArtifact],
      upstreams: Vector[RrcUpstream] = ResolutionRunSamples.upstreams,
      evidenceClass: String = "SYNTHETIC"
  ): ResolutionRunCompletion =
    ResolutionFixtures.ok(
      ResolutionRunCompletion.create(
        runId,
        snapshot,
        ResolutionOutputs.PolicyLabel,
        policySha256,
        evidenceClass,
        ResolutionOutputs.Producer,
        Some(ResolutionRunSamples.Gb),
        Vector(DcJob(Job, IdHash.textHash("synthetic job completion of " + Job))),
        upstreams,
        editArtifacts(artifactsOf(files))
      )
    )

  def outcomeBytesOf(args: OutcomeArgs): Array[Byte] =
    Utf8.encode(ResolutionRunOutcome.write(ResolutionFixtures.ok(args.create)))

  /** Writes a SYNTHETIC committed run at `runDir`: the artifact files, the non-artifact files of
    * the layout (`_SUCCESS`, `job-completion.json`, `run-manifest.json`, a checksum sidecar beside
    * the first listed AUTHORSHIPS file when it exists), the completion and its succeeded outcome.
    * `upstreams` and `evidenceClass` (defaults: the core samples and SYNTHETIC) let a test bind the
    * run to a chosen DBLP_EXTRACT upstream (phase-06 G1); the files stay SYNTHETIC whatever class
    * the completion states.
    */
  def write(
      runDir: Path,
      files: Vector[(String, Array[Byte])] = defaultFiles,
      policySha256: String = SyntheticResolutionAcceptance.StandInSha256,
      completionRunId: RunId = Rid,
      completionSnapshot: String = Snapshot,
      editArtifacts: Vector[RrcArtifact] => Vector[RrcArtifact] = identity,
      outcome: OutcomeArgs => OutcomeArgs = identity,
      upstreams: Vector[RrcUpstream] = ResolutionRunSamples.upstreams,
      evidenceClass: String = "SYNTHETIC"
  ): Written = {
    Files.createDirectories(runDir)
    files.foreach { case (relative, bytes) =>
      val p = runDir.resolve(relative)
      Files.createDirectories(p.getParent)
      Files.write(p, bytes)
    }
    Files.createDirectories(runDir.resolve(Output))
    Files.write(runDir.resolve(Output + "/_SUCCESS"), Array.empty[Byte])
    Files.write(
      runDir.resolve(Output + "/job-completion.json"),
      Utf8.encode("{\"synthetic\":\"not read by the Scala 2.12 reader\"}")
    )
    Files.write(
      runDir.resolve("run-manifest.json"),
      Utf8.encode("{\"synthetic\":\"not read by the Scala 2.12 reader\"}")
    )
    val first = part(ResolutionArtifact.Authorships, 0)
    if (files.exists(_._1 == first))
      Files.write(
        runDir.resolve(Output + "/authorships/.part-r-00000.crc"),
        Array[Byte](1, 2, 3)
      )
    val completion =
      completionOf(
        files,
        policySha256,
        completionRunId,
        completionSnapshot,
        editArtifacts,
        upstreams,
        evidenceClass
      )
    val completionBytes = Utf8.encode(ResolutionRunCompletion.write(completion))
    Files.write(runDir.resolve(ResolutionRunCompletion.FileName), completionBytes)
    val args = outcome(
      ResolutionRunSamples.succeededArgs.copy(
        runId = Rid,
        snapshot = Snapshot,
        policySha256 = policySha256,
        resolutionRunCompletionSha256 = Some(sha(completionBytes))
      )
    )
    val outcomeBytes = outcomeBytesOf(args)
    Files.write(runDir.resolve(ResolutionRunOutcome.FileName), outcomeBytes)
    Written(runDir, files, completion, completionBytes, outcomeBytes)
  }

  /** `bytes` with every occurrence of `from` replaced by `to` (ASCII text of the same JSON). */
  def replaced(bytes: Array[Byte], from: String, to: String): Array[Byte] = {
    val text = new String(bytes, "UTF-8")
    require(text.contains(from), "not found: " + from)
    Utf8.encode(text.replace(from, to))
  }

  /** `bytes` with `inserted` placed right after the first occurrence of the ASCII text `after`. */
  def insertedAfter(bytes: Array[Byte], after: String, inserted: Array[Byte]): Array[Byte] = {
    val needle = Utf8.encode(after)
    val at = bytes.indexOfSlice(needle.toSeq)
    require(at >= 0, "not found: " + after)
    val cut = at + needle.length
    bytes.take(cut) ++ inserted ++ bytes.drop(cut)
  }

  /** Deletes `root` and everything below it without following a link and without opening any entry
    * other than a directory.
    */
  def deleteTree(root: Path): Unit =
    if (Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
      if (Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
        val stream = Files.list(root)
        val children =
          try stream.iterator.asScala.toVector
          finally stream.close()
        children.foreach(deleteTree)
      }
      Files.delete(root)
    }

  /** modules/spark/target, found by walking up from this module's stand-in test resource. */
  def sparkTarget: Path = {
    val url = getClass.getResource("/" + SyntheticResolutionAcceptance.StandInResource)
    require(url != null, "the stand-in is not on the test classpath")
    GraphExportReaderSpec.sparkTarget(Paths.get(url.toURI))
  }

  /** modules/spark, the parent of its target directory. */
  def moduleRoot: Path = sparkTarget.getParent

  /** The repository root: the second ancestor of modules/spark. */
  def repositoryRoot: Path = moduleRoot.getParent.getParent
}
