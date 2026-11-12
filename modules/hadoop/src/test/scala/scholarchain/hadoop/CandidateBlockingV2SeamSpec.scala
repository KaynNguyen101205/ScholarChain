package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.apache.hadoop.conf.Configuration
import org.apache.hadoop.io.{LongWritable, Text}
import org.apache.hadoop.mapreduce.Job
import org.apache.hadoop.mapreduce.lib.input.MultipleInputs
import org.scalatest.funsuite.AnyFunSuite

import scholarchain.blocking.BlockingPolicy
import scholarchain.domain.{IdHash, SourceAssociation, SourceAssociationKind, SourceType, Venue}

import CandidateTestSupport.*

/** SYNTHETIC fault: every J02 association names another OpenAlex run in its provenance. */
class ForeignRunAssociationMapper extends AssociationSubjectMapper {
  override protected def map(offset: LongWritable, line: Text, context: Ctx): Unit = {
    val own = "\"runId\":\"" + v2Main.source.runId.value + "\""
    val other = "\"runId\":\"" + v2Main.dblp.runId.value + "\""
    super.map(offset, new Text(line.toString.replace(own, other)), context)
  }
}

/** SYNTHETIC fault: W11's associations name the mention of W13, another record. */
class MisplacedAssociationMapper extends AssociationSubjectMapper {
  override protected def map(offset: LongWritable, line: Text, context: Ctx): Unit = {
    val text = line.toString
    val a = SourceAssociation.read(text).toOption.get
    val w13 = CandidateBlockingV2SeamSpec.mentionOf("W13")
    val moved =
      if (a.provenance.sources.head.recordId == "W11")
        text.replace("\"fromId\":\"" + a.fromId + "\"", "\"fromId\":\"" + w13 + "\"")
      else text
    super.map(offset, new Text(moved), context)
  }
}

/** SYNTHETIC fault: every institution association is keyed under the DBLP record conf/v/1. */
class DblpKeyedAssociationMapper extends AssociationSubjectMapper {
  override protected def map(offset: LongWritable, line: Text, context: Ctx): Unit = {
    val text = line.toString
    val a = SourceAssociation.read(text).toOption.get
    count(context, CandidateCounters.Input)
    count(context, CandidateCounters.InputAssociations)
    count(context, CandidateCounters.InputMentionInstitutions)
    emit(
      context,
      CandidateKeys.Record,
      text,
      SourceType.Dblp.wire,
      DblpTestSupport.snapshot,
      "conf/v/1",
      "3",
      a.associationId.value
    )
  }
}

/** SYNTHETIC fault (5A-HE-2): every institution association is keyed under the OpenAlex record W99,
  * which has no published work.
  */
class OrphanRecordAssociationMapper extends AssociationSubjectMapper {
  override protected def map(offset: LongWritable, line: Text, context: Ctx): Unit = {
    val text = line.toString
    val a = SourceAssociation.read(text).toOption.get
    if (a.kind != SourceAssociationKind.MentionInstitution) super.map(offset, line, context)
    else {
      count(context, CandidateCounters.Input)
      count(context, CandidateCounters.InputAssociations)
      count(context, CandidateCounters.InputMentionInstitutions)
      emit(
        context,
        CandidateKeys.Record,
        text,
        SourceType.OpenAlex.wire,
        DblpTestSupport.snapshot,
        "W99",
        "3",
        a.associationId.value
      )
    }
  }
}

object CandidateBlockingV2SeamSpec {

  /** The mention ID of the first author of an OpenAlex work of the v2 fixture. */
  def mentionOf(record: String): String = {
    val dir = v2Main.source.runDir
      .resolve(SourceJobNames.Normalize)
      .resolve(PublicationLayout.OutputDirName)
      .resolve("works")
    PipelineTestSupport
      .regularFiles(dir)
      .filter(_.getFileName.toString.startsWith("part-"))
      .flatMap(p =>
        java.nio.file.Files
          .readAllLines(p, java.nio.charset.StandardCharsets.UTF_8)
          .toArray
          .toVector
          .map(_.toString)
      )
      .map(l => scholarchain.domain.WorkRecord.read(l).toOption.get)
      .find(_.sourceRecordId == record)
      .get
      .authors
      .head
      .mentionId
      .value
  }
}

// Work order 5A-HE-1, H3: the `blocking-key-v2` integrity rules of J05s, end to end, with faults
// placed by the customize seam and no sleep. SYNTHETIC. Each failure is FAILED with its typed
// INTEGRITY reason, and nothing is published.
class CandidateBlockingV2SeamSpec extends AnyFunSuite {

  private val open = Blocking(1000, 1000, 100)

  private def failedWith(r: CandidateRunResult, reason: CandidateIntegrityReason): Unit = {
    assertResult(RunOutcome.Failed, r.detail)(r.outcome)
    assertResult(Some(reason.wire), r.detail)(r.failureReason)
    assert(!r.candidatePublished)
  }

  private def onSubjects(f: Job => Unit): CandidateSeams =
    CandidateSeams.production.copy(customize =
      (job: String, j: Job) => if (job == CandidateJobNames.Subjects) f(j)
    )

  private def run(name: String, seams: CandidateSeams): CandidateRunResult =
    runCandidate(
      name,
      v2Main,
      open,
      seams = seams,
      blockingPolicyVersion = BlockingPolicy.VersionV2
    )

  private def swapMapper(to: Class[?]): CandidateSeams = {
    val key = "mapreduce.input.multipleinputs.dir.mappers"
    onSubjects { j =>
      val conf = j.getConfiguration
      conf.set(key, conf.get(key).replace(classOf[AssociationSubjectMapper].getName, to.getName))
    }
  }

  test("a venues file that differs from its listed hash is FAILED SIDE_INPUT_CHANGED") {
    val r = run(
      "v2-seam-venue-hash",
      onSubjects(_.getConfiguration.set(CandidateJobKeys.venueInputSha256(0), "sha256:" + "0" * 64))
    )
    failedWith(r, CandidateIntegrityReason.SideInputChanged)
  }

  test("a work whose venueId names no venue record of its own run is FAILED VENUE_JOIN_FAILED") {
    val r = run(
      "v2-seam-venue-missing",
      onSubjects { j =>
        val conf = j.getConfiguration
        CandidateJobKeys.setVenueInputs(
          conf,
          CandidateJobKeys.venueInputs(conf).filter(_._1 == CandidateRole.DblpExtract)
        )
      }
    )
    failedWith(r, CandidateIntegrityReason.VenueJoinFailed)
  }

  test("an association of another OpenAlex run is FAILED UPSTREAM_SOURCE_MISMATCH") {
    failedWith(
      run("v2-seam-assoc-run", swapMapper(classOf[ForeignRunAssociationMapper])),
      CandidateIntegrityReason.UpstreamSourceMismatch
    )
  }

  test("an association naming a mention of another record is FAILED ASSOCIATION_NOT_IN_RECORD") {
    failedWith(
      run("v2-seam-assoc-record", swapMapper(classOf[MisplacedAssociationMapper])),
      CandidateIntegrityReason.AssociationNotInRecord
    )
  }

  test("an institution on a DBLP record is FAILED DBLP_INSTITUTION_PRESENT (BK2 section 6.1)") {
    failedWith(
      run("v2-seam-assoc-dblp", swapMapper(classOf[DblpKeyedAssociationMapper])),
      CandidateIntegrityReason.DblpInstitutionPresent
    )
  }

  // ---- 5A-HE-2 (record 58 Finding 2): one seam case per rule, each failing without its rule ----

  private def linesAt(conf: Configuration, path: String): Vector[String] = {
    val p = new org.apache.hadoop.fs.Path(path)
    val in = PublicationIo.raw(p.getFileSystem(conf)).open(p)
    try
      new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n").filter(_.nonEmpty).toVector
    finally in.close()
  }

  /** Replaces the first non-empty SOURCE_NORMALIZE venues side input with an edited copy, listed
    * with the copy's own SHA-256, so the reducer's re-hash passes and the next rule is reached.
    */
  private def venueFault(name: String)(edit: Vector[String] => Vector[String]): CandidateSeams =
    onSubjects { j =>
      val conf = j.getConfiguration
      val dir = PipelineTestSupport.freshRoot(name)
      Files.createDirectories(dir)
      var done = false
      CandidateJobKeys.setVenueInputs(
        conf,
        CandidateJobKeys.venueInputs(conf).map { case (role, path, sha) =>
          val lines = linesAt(conf, path)
          if (done || role != CandidateRole.SourceNormalize || lines.isEmpty) (role, path, sha)
          else {
            done = true
            val edited = edit(lines)
            assert(edited != lines, "the fault changes the venues")
            val bytes = edited.map(_ + "\n").mkString.getBytes(StandardCharsets.UTF_8)
            val file = dir.resolve("venues-part")
            Files.write(file, bytes)
            (role, file.toUri.toString, "sha256:" + IdHash.hex(IdHash.sha256(bytes)))
          }
        }
      )
      assert(done, "a non-empty SOURCE_NORMALIZE venues file")
    }

  test("AssociationSubjectMapper refuses to run under blocking-key-v1") {
    val associations = PipelineTestSupport
      .regularFiles(
        v2Main.source.runDir
          .resolve(SourceJobNames.Normalize)
          .resolve(PublicationLayout.OutputDirName)
          .resolve(SourceOutputs.Associations.directory)
      )
      .filter(p => p.getFileName.toString.startsWith("part-") && Files.size(p) > 0L)
      .head
    // Without the setup rule the mapper would read these lines of another OpenAlex run and fail
    // UPSTREAM_SOURCE_MISMATCH.
    val r = runCandidate(
      "v1-seam-assoc-mapper",
      main,
      open,
      seams = onSubjects(j =>
        MultipleInputs.addInputPath(
          j,
          PipelineTestSupport.hadoopPath(associations),
          classOf[PublishedLinesInputFormat],
          classOf[AssociationSubjectMapper]
        )
      )
    )
    failedWith(r, CandidateIntegrityReason.UnsupportedUpstreamPolicy)
  }

  test("a venue of another run is FAILED UPSTREAM_SOURCE_MISMATCH at reducer setup") {
    val own = "\"runId\":\"" + v2Main.source.runId.value + "\""
    val other = "\"runId\":\"" + v2Main.dblp.runId.value + "\""
    failedWith(
      run("v2-seam-venue-run", venueFault("v2-seam-venue-run-file")(_.map(_.replace(own, other)))),
      CandidateIntegrityReason.UpstreamSourceMismatch
    )
  }

  test("a venue under another OpenAlex label is FAILED UNSUPPORTED_UPSTREAM_POLICY") {
    val v2 = "\"policyVersion\":\"" + OpenAlexWorkAssembly.PolicyVersion + "\""
    val v1 = "\"policyVersion\":\"" + OpenAlexWorkAssembly.PolicyVersionV1 + "\""
    failedWith(
      run(
        "v2-seam-venue-policy",
        venueFault("v2-seam-venue-policy-file")(_.map(_.replace(v2, v1)))
      ),
      CandidateIntegrityReason.UnsupportedUpstreamPolicy
    )
  }

  test("a venueId with two distinct names is FAILED VENUE_JOIN_FAILED through the reducer") {
    val r = run(
      "v2-seam-venue-names",
      venueFault("v2-seam-venue-names-file") { lines =>
        val v = Venue.read(lines.head).toOption.get
        lines :+ Venue
          .write(v)
          .replace("\"normalizedName\":\"" + v.normalizedName + "\"", "\"normalizedName\":\"zz\"")
      }
    )
    failedWith(r, CandidateIntegrityReason.VenueJoinFailed)
    assert(r.detail.contains("two distinct normalizedName values"), r.detail)
  }

  test("an association of a record with no work line is FAILED ASSOCIATION_NOT_IN_RECORD") {
    // Without the rule in `finish` this group would fail ORPHAN_OBSERVATION.
    failedWith(
      run("v2-seam-assoc-orphan", swapMapper(classOf[OrphanRecordAssociationMapper])),
      CandidateIntegrityReason.AssociationNotInRecord
    )
  }

  // ---- order 458 (record 372 NIT-3, human order 453 section 3): the venues side input is read
  // strictly. These are another run's published bytes; its gate and J05's pre-scan only hash them,
  // so before the fix a malformed byte became U+FFFD and `Venue.read` accepted the line.

  /** The first non-empty SOURCE_NORMALIZE venues side input with the first byte of its first line's
    * `name` value replaced by `replacement`, listed with the result's own SHA-256 (so the reducer's
    * re-hash passes, as it does for a consistent upstream run whose gate accepted them). `seen`
    * receives the bytes listed.
    */
  private def venueNameBytes(name: String, replacement: Array[Byte])(
      seen: Array[Byte] => Unit
  ): CandidateSeams =
    onSubjects { j =>
      val conf = j.getConfiguration
      val dir = PipelineTestSupport.freshRoot(name)
      Files.createDirectories(dir)
      var done = false
      CandidateJobKeys.setVenueInputs(
        conf,
        CandidateJobKeys.venueInputs(conf).map { case (role, path, sha) =>
          val lines = linesAt(conf, path)
          if (done || role != CandidateRole.SourceNormalize || lines.isEmpty) (role, path, sha)
          else {
            done = true
            val original = lines.map(_ + "\n").mkString.getBytes(StandardCharsets.UTF_8)
            val marker = "\"name\":\"".getBytes(StandardCharsets.UTF_8)
            val at = original.indexOfSlice(marker) + marker.length
            assert(at >= marker.length && original(at) != '"'.toByte, "a non-empty name")
            assert((original(at) & 0x80) == 0, "the name starts with an ASCII character")
            val bytes = original.take(at) ++ replacement ++ original.drop(at + 1)
            seen(bytes)
            val file = dir.resolve("venues-part")
            Files.write(file, bytes)
            (role, file.toUri.toString, "sha256:" + IdHash.hex(IdHash.sha256(bytes)))
          }
        }
      )
      assert(done, "a non-empty SOURCE_NORMALIZE venues file")
    }

  test("a venues side input with a malformed UTF-8 byte is FAILED UPSTREAM_DECODE_FAILED") {
    var listed = Array.emptyByteArray
    val r = run(
      "v2-seam-venue-utf8",
      venueNameBytes("v2-seam-venue-utf8-file", Array(0xff.toByte))(listed = _)
    )
    failedWith(r, CandidateIntegrityReason.UpstreamDecodeFailed)
    assert(r.detail.contains("venues file is not well-formed UTF-8"), r.detail)
    // The input the fix refuses: decoded leniently, every line is an accepted venue-v1 record.
    val lenient = new String(listed, StandardCharsets.UTF_8).split("\n").filter(_.nonEmpty)
    assert(lenient.head.contains("�"), lenient.head)
    assert(lenient.forall(l => Venue.read(l).isRight), "the lenient text decodes as venue-v1")
  }

  test("control: the same venues side input with a valid U+FFFD (EF BF BD) there commits") {
    val r = run(
      "v2-seam-venue-utf8-control",
      venueNameBytes("v2-seam-venue-utf8-control-file", Array(0xef, 0xbf, 0xbd).map(_.toByte))(_ =>
        ()
      )
    )
    assertResult(RunOutcome.Succeeded, r.detail)(r.outcome)
    assert(r.candidatePublished)
  }

  test("venue inputs listed in a blocking-key-v1 run are FAILED") {
    val r = runCandidate(
      "v1-seam-venue-inputs",
      main,
      open,
      seams = onSubjects(j =>
        CandidateJobKeys.setVenueInputs(
          j.getConfiguration,
          Vector((CandidateRole.DblpExtract, "/nonexistent", "sha256:" + "0" * 64))
        )
      )
    )
    failedWith(r, CandidateIntegrityReason.UnsupportedUpstreamPolicy)
  }
}
