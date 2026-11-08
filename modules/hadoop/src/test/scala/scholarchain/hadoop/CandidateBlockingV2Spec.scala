package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

import scala.jdk.CollectionConverters.*

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.blocking.{BlockingFamily, BlockingPolicy, CandidateFeatures}
import scholarchain.domain.{
  BlockDisposition,
  CandidateSides,
  IdentifierNamespace,
  NoBlockOutcome,
  Provenance,
  SourceAssociation,
  SourceAssociationKind,
  SourceRef,
  SourceSubjectKind,
  SourceType,
  Venue,
  WorkRecord
}

import CandidateTestSupport.*

// Work order 5A-HE-1 (`blocking-key-v2` ACCEPTED by human order phase-5a/68, BK2 section 16 H1 to
// H4). SYNTHETIC: every input is built here or in CandidateTestSupport. A shared key, a block or a
// candidate is never identity evidence, and no assertion here reads one as a match.
class CandidateBlockingV2Spec extends AnyFunSuite {

  private val open = Blocking(1000, 1000, 100)
  private val V2 = BlockingPolicy.VersionV2

  private lazy val v2Run =
    succeeded(runCandidate("v2-main", v2Main, open, blockingPolicyVersion = V2))

  private lazy val v1Run = succeeded(runCandidate("v2-control-v1", main, open))

  private def upstreamLines(runDir: Path, job: String, output: String): Vector[String] =
    PipelineTestSupport
      .regularFiles(runDir.resolve(job).resolve(PublicationLayout.OutputDirName).resolve(output))
      .filter(_.getFileName.toString.startsWith("part-"))
      .sortBy(_.getFileName.toString)
      .flatMap(Files.readAllLines(_, StandardCharsets.UTF_8).asScala.toVector)

  private def jobCompletion(r: CandidateRunResult, job: String): String =
    text(outputDir(r, job).resolve(PublicationLayout.JobCompletionFile))

  // ---- H1 -------------------------------------------------------------------------------------

  test("H1: a label binds its feature label, OpenAlex pin and families; others are refused") {
    val v1 = CandidateLabel.V1
    assertResult(("blocking-key-v1", "candidate-features-v1", "openalex-slice-v1"))(
      (v1.blocking, v1.features, v1.openAlexPin)
    )
    assertResult(BlockingFamily.values)(v1.families)
    assertResult(Vector(BlockingFamily.R1, BlockingFamily.RX, BlockingFamily.RW))(
      v1.familiesOf(SourceSubjectKind.Mention)
    )
    val v2 = CandidateLabel.V2
    assertResult(("blocking-key-v2", "candidate-features-v2", "openalex-slice-v2"))(
      (v2.blocking, v2.features, v2.openAlexPin)
    )
    assertResult(OpenAlexWorkAssembly.PolicyVersion)(v2.openAlexPin)
    assertResult(
      Vector(BlockingFamily.R1, BlockingFamily.RX, BlockingFamily.RW, BlockingFamily.RA)
    )(v2.familiesOf(SourceSubjectKind.Mention))
    assertResult(
      Vector(
        BlockingFamily.W1,
        BlockingFamily.W2,
        BlockingFamily.W3,
        BlockingFamily.WX,
        BlockingFamily.WV
      )
    )(v2.familiesOf(SourceSubjectKind.Work))
    Vector("blocking-key-v3", "blocking-key-v2 ", " blocking-key-v1", "BLOCKING-KEY-V1", "", null)
      .foreach(bad => assertResult(None, String.valueOf(bad))(CandidateLabel.parse(bad)))
  }

  test("H1: blocking-key-v1 is the default of the run parameters and of the local runner") {
    val root = PipelineTestSupport.freshRoot("v2-default")
    val p = params(root, main.runs, root.resolve("c.conf"), testBounds, main.dblp.runId, 1L, 1)
    assertResult(BlockingPolicy.Version)(p.blockingPolicyVersion)
    val base = Array(
      "--dblp-run-dir",
      "/x/d",
      "--dblp-run-id",
      main.dblp.runId.value,
      "--dblp-snapshot",
      "s",
      "--source-run-dir",
      "/x/s",
      "--source-run-id",
      main.source.runId.value,
      "--source-snapshot",
      "s",
      "--identifier-run-dir",
      "/x/i",
      "--identifier-run-id",
      main.identifier.runId.value,
      "--identifier-snapshot",
      "s",
      "--snapshot",
      "s",
      "--config",
      "/x/c.conf",
      "--base-commit",
      "b",
      "--tree-statement",
      "t",
      "--run-root",
      RunnerArguments.targetRoot.resolve("x").toString
    )
    assertResult(Right(BlockingPolicy.Version))(
      CandidateRunnerArguments.parse(base).map(_.blockingPolicyVersion)
    )
    assertResult(Right(V2))(
      CandidateRunnerArguments
        .parse(base ++ Array("--blocking-policy", V2))
        .map(
          _.blockingPolicyVersion
        )
    )
    assert(
      CandidateRunnerArguments.parse(base ++ Array("--blocking-policy", "blocking-key-v3")).isLeft
    )
    val child = CandidateRunnerArguments.parse(base ++ Array("--blocking-policy", V2)).toOption.get
    assertResult(Right(V2))(
      CandidateRunnerArguments.parse(child.childArguments.toArray).map(_.blockingPolicyVersion)
    )
  }

  test("H1: an unsupported blocking label is REFUSED INVALID_PARAMETER and writes nothing") {
    Vector("blocking-key-v3", "blocking-key-v2 ", "").foreach { bad =>
      val r = runCandidate("v2-bad-label", main, open, blockingPolicyVersion = bad)
      assertResult(RunOutcome.Refused, r.detail)(r.outcome)
      assertResult(Some(CandidatePipeline.Refusal.InvalidParameter), r.detail)(r.refusal)
      assert(r.jobs.isEmpty)
      assert(!Files.exists(r.runDir), "a refused run writes nothing")
    }
  }

  test("5A-HE-2: the OpenAlex pin maps v1 explicitly and refuses a label with no openalex-slice") {
    val v1Binding = BlockingPolicy.bindingFor(BlockingPolicy.Version).get
    assert(!v1Binding.exists(_._1 == "openalex-slice"), "v1's binding has no openalex-slice entry")
    assertResult(Some(OpenAlexWorkAssembly.PolicyVersionV1))(
      CandidateLabel.openAlexPinOf(BlockingPolicy.Version, v1Binding)
    )
    assertResult(Some(OpenAlexWorkAssembly.PolicyVersion))(
      CandidateLabel.openAlexPinOf(V2, BlockingPolicy.bindingFor(V2).get)
    )
    // A future label whose binding lacks openalex-slice never falls back to openalex-slice-v1.
    assertResult(None)(CandidateLabel.openAlexPinOf("blocking-key-v9", v1Binding))
    assertResult(None)(
      CandidateLabel.openAlexPinOf("blocking-key-v9", BlockingPolicy.bindingFor(V2).get.init)
    )
    assertResult(Some("openalex-slice-v9"))(
      CandidateLabel.openAlexPinOf(
        "blocking-key-v9",
        Vector("openalex-slice" -> "openalex-slice-v9")
      )
    )
  }

  test("5A-HE-2: an outcome records no feature label for a run that bound none") {
    assertResult(None)(CandidatePipeline.recordedFeatureLabel(null))
    assertResult(Some(CandidateFeatures.Version))(
      CandidatePipeline.recordedFeatureLabel(CandidateLabel.V1)
    )
    assertResult(Some(CandidateFeatures.VersionV2))(
      CandidatePipeline.recordedFeatureLabel(CandidateLabel.V2)
    )
  }

  test("H1: the completion reads only the two label pairs, with the OpenAlex pin of its label") {
    val t = text(committed(v1Run))
    assert(CandidateRunCompletionCodec.parse(t).isDefined)
    val pairV2 = t
      .replace(
        "\"blockingPolicyVersion\":\"blocking-key-v1\"",
        "\"blockingPolicyVersion\":\"" + V2 + "\""
      )
      .replace(
        "\"featureSetVersion\":\"candidate-features-v1\"",
        "\"featureSetVersion\":\"candidate-features-v2\""
      )
    Vector(
      // Mixed pairs (CandidateFeatures.isLabelPair).
      t.replace(
        "\"blockingPolicyVersion\":\"blocking-key-v1\"",
        "\"blockingPolicyVersion\":\"" + V2 + "\""
      ),
      t.replace(
        "\"featureSetVersion\":\"candidate-features-v1\"",
        "\"featureSetVersion\":\"candidate-features-v2\""
      ),
      // The v2 pair over an openalex-slice-v1 upstream (BK2 section 10).
      pairV2,
      // The v1 pair over an openalex-slice-v2 upstream.
      t.replace(
        "\"policyVersion\":\"openalex-slice-v1\"",
        "\"policyVersion\":\"openalex-slice-v2\""
      ),
      t.replace(
        "\"blockingPolicyVersion\":\"blocking-key-v1\"",
        "\"blockingPolicyVersion\":\"blocking-key-v3\""
      )
    ).foreach { bad =>
      assert(bad != t, "the mutation applies")
      assertResult(None, bad)(CandidateRunCompletionCodec.parse(bad))
    }
    val v2Pinned =
      pairV2.replace(
        "\"policyVersion\":\"openalex-slice-v1\"",
        "\"policyVersion\":\"openalex-slice-v2\""
      )
    assertResult(Some((V2, CandidateFeatures.VersionV2)))(
      CandidateRunCompletionCodec
        .parse(v2Pinned)
        .map(c => (c.blockingPolicyVersion, c.featureSetVersion))
    )
  }

  // ---- H2 -------------------------------------------------------------------------------------

  test("H2: the pin is per label: v2 accepts openalex-slice-v2 only, v1 stays on v1") {
    assertResult(Set(OpenAlexWorkAssembly.PolicyVersionV1))(
      CandidateUpstreams.acceptedPolicies(CandidateRole.SourceNormalize, CandidateLabel.V1)
    )
    assertResult(Set(OpenAlexWorkAssembly.PolicyVersion))(
      CandidateUpstreams.acceptedPolicies(CandidateRole.SourceNormalize, CandidateLabel.V2)
    )
  }

  // ---- H3 -------------------------------------------------------------------------------------

  test("H3: a v2 chain SUCCEEDS, is recorded under the v2 pair, and passes both gates") {
    assert(openCandidate(v2Run).isRight, openCandidate(v2Run).toString)
    assert(openInRun(v2Run).isRight)
    val c = CandidateRunCompletionCodec.parse(text(committed(v2Run))).get
    assertResult((V2, CandidateFeatures.VersionV2))((c.blockingPolicyVersion, c.featureSetVersion))
    assertResult(Some("openalex-slice-v2"))(
      c.upstreams.find(_.role == CandidateRole.SourceNormalize).map(_.policyVersion)
    )
    val manifest = manifestText(v2Run)
    assert(manifest.contains("\"openalex-slice\":\"openalex-slice-v2\""), manifest)
    assert(manifest.contains("\"candidate-side-v2\""))
    assert(!manifest.contains("\"candidate-side-v1\""))
    val outcome = outcomeText(v2Run)
    assert(outcome.contains("\"blockingPolicyVersion\":\"" + V2 + "\""))
    assert(outcome.contains("\"featureSetVersion\":\"candidate-features-v2\""))
  }

  test("H3: J05s lists and reads the venues and associations only under v2") {
    val v2Inputs = jobCompletion(v2Run, CandidateJobNames.Subjects)
    assert(v2Inputs.contains("DBLP_EXTRACT/DblpExtractJob/venues/part-"), v2Inputs)
    assert(v2Inputs.contains("SOURCE_NORMALIZE/SourceNormalizeJob/venues/part-"), v2Inputs)
    assert(v2Inputs.contains("SOURCE_NORMALIZE/SourceNormalizeJob/associations/part-"), v2Inputs)
    val v1Inputs = jobCompletion(v1Run, CandidateJobNames.Subjects)
    assert(!v1Inputs.contains("/venues/"), v1Inputs)
    assert(!v1Inputs.contains("/associations/"), v1Inputs)
    val v1Manifest = manifestText(v1Run)
    assert(!v1Manifest.contains("\"output\":\"venues\""))
    assert(!v1Manifest.contains("\"output\":\"associations\""))
  }

  test("H3: v1 sides stay candidate-side-v1; v2 sides are candidate-side-v2 with VN and IA") {
    val v1Sides = lines(v1Run, CandidateJobNames.Subjects, CandidateSubjectOutputs.Subjects)
    assert(v1Sides.nonEmpty)
    assert(v1Sides.forall(_.startsWith("{\"schemaVersion\":\"candidate-side-v1\"")))
    assert(v1Sides.forall(l => !l.contains("venueName") && !l.contains("institutions")))
    val sides = lines(v2Run, CandidateJobNames.Subjects, CandidateSubjectOutputs.Subjects)
      .map(l => CandidateSides.read(l).fold(e => fail(e.mkString), identity))
    assert(
      lines(v2Run, CandidateJobNames.Subjects, CandidateSubjectOutputs.Subjects)
        .forall(_.startsWith("{\"schemaVersion\":\"candidate-side-v2\""))
    )
    assert(
      sides.forall(s =>
        s.blockingPolicyVersion == V2 && s.featureSetVersion == "candidate-features-v2"
      )
    )
    // VN is the upstream venue's normalizedName, copied unchanged, joined inside its own run.
    val dblpVenues = upstreamLines(v2Main.dblp.runDir, JobNames.Extract, "venues")
      .map(l => Venue.read(l).fold(e => fail(e.mkString), identity))
    val sourceVenues = upstreamLines(v2Main.source.runDir, SourceJobNames.Normalize, "venues")
      .map(l => Venue.read(l).fold(e => fail(e.mkString), identity))
    val works = (upstreamLines(v2Main.dblp.runDir, JobNames.Extract, "works") ++
      upstreamLines(v2Main.source.runDir, SourceJobNames.Normalize, "works"))
      .map(l => WorkRecord.read(l).fold(e => fail(e.mkString), identity))
    works.foreach { w =>
      val venues = if (w.source == SourceType.Dblp) dblpVenues else sourceVenues
      val expected = w.venueId.map(id => venues.find(_.venueId == id).get.normalizedName)
      val side = sides.find(_.subjectId == w.workId.value).get
      assertResult(expected, w.workId.value)(side.venueName)
    }
    assertResult(Some("gdc"))(sides.find(_.subjectId == "dblp:conf/v/2").flatMap(_.venueName))
    assertResult(Some("gdc 2020"))(sides.find(_.subjectId == "openalex:W12").flatMap(_.venueName))
    assertResult(Some("proceedings"))(
      sides.find(_.subjectId == "dblp:conf/v/3").flatMap(_.venueName)
    )
    assertResult(None)(sides.find(_.subjectId == "openalex:W13").flatMap(_.venueName))
    val mentions = sides.filter(_.subjectKind == SourceSubjectKind.Mention)
    assert(mentions.forall(_.venueName.isEmpty))
    assert(
      mentions.filter(_.source.sourceType == SourceType.Dblp).forall(_.institutions.isEmpty),
      "BK2 section 6.1: every DBLP mention has an empty IA"
    )
    val jones = mentions.filter(m =>
      m.source.sourceType == SourceType.OpenAlex && m.normalizedName.contains("bob jones")
    )
    assertResult(2)(jones.size)
    assertResult(Set(Vector("I1", "I2"), Vector("I2")))(
      jones.map(_.institutions.map(_.value)).toSet
    )
    assert(
      jones.flatMap(_.institutions).forall(_.namespace == IdentifierNamespace.OpenAlexInstitution)
    )
    val c = counter(v2Run, CandidateJobNames.Subjects, _)
    assertResult(5L)(c(CandidateCounters.WorkSidesWithVenueName))
    assertResult(4L)(c(CandidateCounters.MentionSidesWithInstitutions))
    assertResult(5L)(c(CandidateCounters.InputMentionInstitutions))
    assertResult(0L)(c(CandidateCounters.UnkeyedInstitutions))
    assertResult(c(CandidateCounters.InputAssociations))(
      c(CandidateCounters.SkippedAssociations) + c(CandidateCounters.InputMentionInstitutions)
    )
  }

  test("H3: WV forms cross-source blocks; RA blocks hold OpenAlex mentions only and form no pair") {
    val all = (0 to 2).flatMap(blocks(v2Run, _)).toVector
    assert(all.forall(_.provenance.policyVersion.contains(V2)))
    assert(all.forall(_.blockingPolicyVersion == V2))
    val wv = all.filter(_.family == BlockingFamily.WV)
    val mixed = wv.filter { b =>
      val counts = b.sourceCounts.map(sc => sc.sourceType -> sc.count).toMap
      b.disposition == BlockDisposition.Expanded &&
      counts.getOrElse(SourceType.Dblp, 0L) > 0L && counts.getOrElse(SourceType.OpenAlex, 0L) > 0L
    }
    assertResult(Set("WV|gdc|2019", "WV|gdc|2020"))(mixed.map(_.keyText).toSet)
    val ra = all.filter(_.family == BlockingFamily.RA)
    assert(ra.nonEmpty)
    assert(ra.forall(_.sourceCounts.forall(_.sourceType == SourceType.OpenAlex)))
    assert(
      ra.exists(b =>
        b.keyText == "RA|openalex-institution|jones|b|I2" && b.disposition == BlockDisposition.Expanded
      )
    )
    // conf/v/3: a present venue name with no VS is NO_KEY for WV only.
    val noKey = coverage(v2Run, 0).filter(c =>
      c.family == BlockingFamily.WV && c.outcome == NoBlockOutcome.NoKey
    )
    assert(noKey.exists(_.subjectId == "dblp:conf/v/3"))
    assert(noKey.exists(_.subjectId == "openalex:W13"))
    // The added WORK pair: every block it cites is a WV block.
    val wvIds = wv.map(_.blockId).toSet
    val cands = candidates(v2Run)
    val added = cands.filter(c => c.blockIds.nonEmpty && c.blockIds.forall(wvIds))
    assertResult(Vector(("dblp:conf/v/2", "openalex:W12")))(added.map(c => (c.leftId, c.rightId)))
    val raIds = ra.map(_.blockId).toSet
    assert(cands.forall(c => !c.blockIds.exists(raIds)), "no candidate cites an RA block (P1)")
    assert(
      cands.forall(c =>
        c.blockingPolicyVersion == V2 && c.featureSetVersion == "candidate-features-v2"
      )
    )
    val work = cands.find(_.leftId == "dblp:conf/v/2").get
    assert(work.features.exists(_.name == "venue.nameEqual"))
    // Mentions: DBLP mentions carry no IA, so the institution feature is MISSING on every one.
    cands.filter(_.subjectKind == SourceSubjectKind.Mention).foreach { m =>
      val f = m.features.find(_.name == "affiliation.institutionInter").get
      assert(f.status.wire.startsWith("MISSING"), f.toString)
    }
  }

  // ---- H4 -------------------------------------------------------------------------------------

  test("H4: catalogs are label-scoped: v1 J05-Li 46 unchanged, v2 54; J05s v1 16, v2 22") {
    val legacy =
      CandidateCounters.Ingest ++ BlockingFamily.values.map(CandidateCounters.keys) ++
        (for {
          o <- NoBlockOutcome.values
          f <- BlockingFamily.values
          if CandidateCounters.allowed(o, f)
        } yield CandidateCounters.noBlock(o, f)) ++
        BlockDisposition.values.map(CandidateCounters.blocks) ++
        Vector(
          CandidateCounters.ParentMembershipsIn,
          CandidateCounters.ParentsWithKeys,
          CandidateCounters.SubjectsIn
        )
    assertResult(legacy)(CandidateCounters.LevelCatalog)
    assertResult(legacy)(CandidateCounters.levelCatalog(CandidateLabel.V1))
    assertResult(46)(legacy.size)
    val v2 = CandidateCounters.levelCatalog(CandidateLabel.V2)
    assertResult(54)(v2.size)
    assertResult(29)(CandidateCounters.noBlockNames(CandidateLabel.V2).size)
    val names = v2.map(_.name).toSet
    Vector(
      "KEYS_WV",
      "KEYS_RA",
      "NOBLOCK_NO_KEY_WV",
      "NOBLOCK_NO_KEY_RA",
      "NOBLOCK_KEY_TOO_LONG_WV",
      "NOBLOCK_KEY_TOO_LONG_RA",
      "NOBLOCK_TOO_MANY_KEYS_WV",
      "NOBLOCK_TOO_MANY_KEYS_RA"
    ).foreach(n => assert(names(n), n))
    assert(!names("NOBLOCK_NO_FALLBACK_KEY_WV") && !names("NOBLOCK_CONTEXT_KEY_OVERFLOW_RA"))
    assert(legacy.forall(c => !c.name.endsWith("_WV") && !c.name.endsWith("_RA")))
    assertResult(16)(CandidateCounters.subjectsCatalog(CandidateLabel.V1).size)
    assertResult(CandidateCounters.SubjectsCatalog)(
      CandidateCounters.subjectsCatalog(CandidateLabel.V1)
    )
    assertResult(22)(CandidateCounters.subjectsCatalog(CandidateLabel.V2).size)
    CandidateJobNames.All.foreach(j =>
      assertResult(CandidateCounters.catalog(j), j)(CandidateCounters.catalog(j, CandidateLabel.V1))
    )
    CandidateCounters.Catalogs.foreach(c => assert(c.size <= CandidateCounters.MaxUserCounters))
  }

  test("H4: the J06a fragment bound adds RA and WV under v2 only") {
    assertResult(FragmentBound.of(64, 100))(FragmentBound.of(CandidateLabel.V1, 64, 100))
    assertResult(FragmentBound.of(64, 100) + 64L + 1L)(FragmentBound.of(CandidateLabel.V2, 64, 100))
  }

  test("v2 determinism: the same upstreams and RunId give byte-identical part files") {
    val run = new scholarchain.domain.RunIdAllocator().allocate()
    val a = succeeded(runCandidate("v2-det-a", v2Main, open, run = run, blockingPolicyVersion = V2))
    val b = succeeded(
      runCandidate("v2-det-b", v2Main, open, run = run, reducers = 1, blockingPolicyVersion = V2)
    )
    val c = succeeded(runCandidate("v2-det-c", v2Main, open, run = run, blockingPolicyVersion = V2))
    assertResult(partFiles(a))(partFiles(c))
    assertResult(multisets(a))(multisets(b))
  }

  // ---- H3 integrity rules, as pure functions ----------------------------------------------------

  private def workOf(id: String): WorkRecord =
    (upstreamLines(v2Main.dblp.runDir, JobNames.Extract, "works") ++
      upstreamLines(v2Main.source.runDir, SourceJobNames.Normalize, "works"))
      .map(l => WorkRecord.read(l).fold(e => fail(e.mkString), identity))
      .find(_.workId.value == id)
      .get

  private def association(on: SourceRef, fromId: String, toId: String, path: String) =
    (for {
      p <- Provenance.create(
        SourceJobNames.Normalize,
        Vector(on),
        None,
        v2Main.source.runId,
        Some(OpenAlexWorkAssembly.PolicyVersion),
        None,
        None,
        None
      )
      a <- SourceAssociation.derive(
        SourceAssociationKind.MentionInstitution,
        fromId,
        toId,
        path,
        None,
        p
      )
    } yield a).fold(e => fail(e.mkString), identity)

  test("H3: the venue join fails on a missing venue or two names, and copies the name") {
    val venues = upstreamLines(v2Main.source.runDir, SourceJobNames.Normalize, "venues")
      .map(l => Venue.read(l).fold(e => fail(e.mkString), identity))
    val role = CandidateRole.SourceNormalize
    val names = venues.foldLeft(CandidateVenueJoin.empty)((n, v) =>
      CandidateVenueJoin.add(n, role, v).fold(m => fail(m), identity)
    )
    val w12 = workOf("openalex:W12")
    assertResult(Right(Some("gdc 2020")))(CandidateVenueJoin.nameOf(names, w12))
    assertResult(Right(None))(CandidateVenueJoin.nameOf(names, workOf("openalex:W13")))
    assert(CandidateVenueJoin.nameOf(CandidateVenueJoin.empty, w12).isLeft, "no venue record")
    // The same venueId under the other role does not join: venue IDs are never compared across runs.
    val other = venues.foldLeft(CandidateVenueJoin.empty)((n, v) =>
      CandidateVenueJoin.add(n, CandidateRole.DblpExtract, v).toOption.get
    )
    assert(CandidateVenueJoin.nameOf(other, w12).isLeft)
    val v = venues.head
    val renamed = Venue
      .read(
        Venue
          .write(v)
          .replace("\"normalizedName\":\"" + v.normalizedName + "\"", "\"normalizedName\":\"zz\"")
      )
      .fold(e => fail(e.mkString), identity)
    assert(CandidateVenueJoin.add(names, role, v).isRight, "a repeat with one name is legal")
    assert(CandidateVenueJoin.add(names, role, renamed).isLeft, "two names for one venueId")
  }

  test("H3: institution sets follow BK2 section 6.1 and the integrity rules") {
    val w11 = workOf("openalex:W11")
    val src = CandidateBinding.sourceOf(w11).get
    val jones = w11.authors(1).mentionId.value
    val i9 = association(src, jones, "openalex:I9", "authorships[1].institutions[0]")
    val joined = CandidateInstitutionJoin.join(w11, src, Vector(i9)).toOption.get
    assertResult(Map(jones -> Vector("I9")))(joined.byMention.view.mapValues(_.map(_.value)).toMap)
    val ror = association(src, jones, "ror:05xyz", "authorships[1].institutions[1]")
    assertResult(Right(1L))(CandidateInstitutionJoin.join(w11, src, Vector(ror)).map(_.unkeyed))
    val w13 = workOf("openalex:W13")
    val foreign = association(
      src,
      w13.authors(0).mentionId.value,
      "openalex:I9",
      "authorships[0].institutions[0]"
    )
    assertResult(Left(CandidateIntegrityReason.AssociationNotInRecord))(
      CandidateInstitutionJoin.join(w11, src, Vector(foreign)).left.map(_._1)
    )
    val d = workOf("dblp:conf/v/1")
    val dsrc = CandidateBinding.sourceOf(d).get
    assertResult(Left(CandidateIntegrityReason.DblpInstitutionPresent))(
      CandidateInstitutionJoin.join(d, dsrc, Vector(i9)).left.map(_._1)
    )
    assertResult(Right(CandidateInstitutionJoin.Joined(Map.empty, 0L)))(
      CandidateInstitutionJoin.join(d, dsrc, Vector.empty)
    )
  }
}
