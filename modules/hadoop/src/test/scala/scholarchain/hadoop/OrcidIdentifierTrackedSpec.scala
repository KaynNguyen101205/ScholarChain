package scholarchain.hadoop

import java.nio.charset.StandardCharsets
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

import scholarchain.domain.{IdHash, OrcidWorkClaim, SourceType, WireJson, WireValue}

// Phase 4K (work order 4K-J34-HE-1; human order phase-4k/20 item 2). OBSERVED: the real entry
// points on the tracked inputs. J02 (SourcePipeline.run) on the registered projection, read only
// after its pins are checked; J01 on S1 and S2 and J02 on the Crossref cohort part and the OpenAlex
// pilot, built by the 4H support; the three identifier runs IR-S1-CR-O, IR-S2-CR-O and IR-S2-OA-O
// of policy orcid-doi-listing-join-v1 §2.1 (IdentifierPipeline.run); one of them again in a child
// JVM through LocalIdentifierRunner; and the coverage producer.
//
// It tracks the one J02 claim through its J02 line, its J03 index line and its J04 listing with
// booleans and counts only. It encodes no expected field value: test-engineer's frozen expectation
// is independent (tests/**). Every failure message is fixed text, and every `info` line holds counts,
// run names and booleans only: never a holder iD, a DOI or a Crossref ID.
class OrcidIdentifierTrackedSpec extends AnyFunSuite {
  import LocalOrcidCoverageReport.{CrossrefLabel, OpenAlexLabel, OrcidLabel, S1Dblp, S2Dblp}

  private lazy val tracked = EnrichmentTestSupport.tracked

  private lazy val orcid: SourceRunResult = {
    val line =
      OrcidWorksInput.line(OrcidTestSupport.sidecarHolder, OrcidTestSupport.projectionBytes)
    val built = line.isRight
    assert(built, "the projection builds one input line")
    val r = OrcidTestSupport.runLines(
      "orcid-identifier-tracked-j02",
      Vector(line.toOption.get),
      evidence = SourceEvidenceClass.RealApiSample
    )
    val ok = r.outcome == RunOutcome.Succeeded
    assert(ok, "the ORCID J02 run succeeds")
    r
  }

  private lazy val openAlex: SourceRunResult = {
    val root = PipelineTestSupport.freshRoot("orcid-identifier-tracked-openalex")
    val r = SourcePipeline.run(
      SourceTestSupport.params(
        root,
        DblpTestSupport.repositoryRoot.resolve(
          "datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl"
        ),
        evidence = SourceEvidenceClass.RealApiSample,
        label = OpenAlexLabel
      )
    )
    val ok = r.outcome == RunOutcome.Succeeded
    assert(ok, "the OpenAlex J02 run succeeds")
    r
  }

  private def orcidUp = OrcidIdentifierTestSupport.orcidUpstream(orcid, OrcidLabel)

  private def label(dblp: String, source: String) = dblp + "__" + source + "__" + OrcidLabel

  private final case class Real(name: String, run: IdentifierRunResult, label: String)

  private def real(
      name: String,
      dblp: PipelineResult,
      dblpLabel: String,
      source: UpstreamRun,
      sourceType: SourceType,
      sourceLabel: String
  ): Real = {
    val l = label(dblpLabel, sourceLabel)
    val r = IdentifierPipeline.run(
      IdentifierTestSupport
        .params(
          PipelineTestSupport.freshRoot("orcid-identifier-tracked-" + name),
          Vector(EnrichmentTestSupport.dblpUpstream(dblp, dblpLabel), source, orcidUp),
          runLabel = l
        )
        .copy(sourceType = sourceType)
    )
    val ok = r.outcome == RunOutcome.Succeeded
    assert(ok, name + " succeeds")
    Real(name, r, l)
  }

  private lazy val s1Cr = real(
    "IR-S1-CR-O",
    tracked.s1,
    S1Dblp,
    EnrichmentTestSupport.crossrefUpstream(tracked.crossref),
    SourceType.Crossref,
    CrossrefLabel
  )
  private lazy val s2Cr = real(
    "IR-S2-CR-O",
    tracked.s2,
    S2Dblp,
    EnrichmentTestSupport.crossrefUpstream(tracked.crossref),
    SourceType.Crossref,
    CrossrefLabel
  )
  private lazy val s2Oa = real(
    "IR-S2-OA-O",
    tracked.s2,
    S2Dblp,
    UpstreamRun(UpstreamRole.SourceNormalize, openAlex.runDir, openAlex.runId, OpenAlexLabel),
    SourceType.OpenAlex,
    OpenAlexLabel
  )

  private def runs = Vector(s1Cr, s2Cr, s2Oa)

  private def claimLines = OrcidTestSupport.claimLines(orcid)

  test("OBSERVED: the three real identifier runs succeed, REAL_SAMPLE_DERIVED, and pass the gate") {
    runs.foreach { r =>
      val real = r.run.evidenceClass.contains(IdentifierEvidenceClass.RealSampleDerived)
      assert(real, r.name + " is REAL_SAMPLE_DERIVED")
      val open = PublicationGate
        .openIdentifier(
          PipelineTestSupport.localFileSystem,
          PipelineTestSupport.hadoopPath(r.run.runDir),
          r.run.runId,
          r.label
        )
        .isRight
      assert(open, r.name + " passes openIdentifier")
    }
  }

  test(
    "OBSERVED: the claim is tracked through its J02 line, its J03 index line and its J04 group"
  ) {
    val j02 = claimLines
    val oneClaim = j02.size == 1
    assert(oneClaim, "J02 published exactly one claim from the projection")
    val claim = OrcidWorkClaim.read(j02.head).toOption
    val decodes = claim.isDefined
    assert(decodes, "the J02 claim decodes")
    val j02Sha = IdHash.textHash(j02.head)
    var listedIn = Vector.empty[String]
    runs.foreach { r =>
      val index = OrcidIdentifierTestSupport.indexLines(r.run)
      val oneIndex = index.size == 1
      assert(oneIndex, r.name + ": J03 wrote exactly one index line")
      val record = OrcidDoiIndexRecord.read(index.head).toOption
      val sameClaim = record.exists(x => claim.contains(x.claim) && x.claimLineSha256 == j02Sha)
      assert(sameClaim, r.name + ": the index line carries the J02 claim and its line hash")
      val indexSha = IdHash.textHash(index.head)
      val listings = OrcidIdentifierTestSupport.listings(r.run)
      val oneListing = listings.size == 1 && listings.head.listingCount == 1L
      assert(oneListing, r.name + ": J04 wrote one listing record with one listing")
      val l = listings.head
      val sameIndex = l.listings.map(_.indexLineSha256) == Vector(indexSha)
      assert(sameIndex, r.name + ": the J04 listing names the J03 index line by its hash")
      val dblp = l.sources.exists(_.sourceType == SourceType.Dblp)
      if (dblp) listedIn = listedIn :+ r.name
      val bySource = l.sources.map(s => s.sourceType.wire + "=" + s.subjects).mkString(",")
      info(
        s"MEASURE ${r.name}: j02Claims=1 indexLines=${index.size} listingRecords=${listings.size} " +
          s"subjectsBySource=[$bySource] group=${l.exactGroupId.isDefined} " +
          s"singleSubject=${l.attachmentObservationId.isDefined} oversize=${l.oversize}"
      )
    }
    // The anchor work lies in S1 or S2 only, so exactly one Crossref-bound run holds its DBLP work.
    val oneCountingRun =
      listedIn.count(n => n == "IR-S1-CR-O" || n == "IR-S2-CR-O") == 1
    assert(oneCountingRun, "exactly one of IR-S1-CR-O and IR-S2-CR-O holds the claim's DBLP work")
    info(s"MEASURE runs with a DBLP subject for the listing: ${listedIn.size}")
  }

  test("OBSERVED: J03 counts the claim by status, and only J03 INPUT and ACCEPTED move") {
    runs.foreach { r =>
      def c(n: CounterName) = IdentifierTestSupport.index(r.run, n)
      val read = c(IdentifierCounters.InputOrcidClaims)
      val sum =
        c(IdentifierCounters.OrcidClaimsIndexed) + c(IdentifierCounters.OrcidClaimsDoiNone) +
          c(IdentifierCounters.OrcidClaimsDoiMalformed) + c(
            IdentifierCounters.OrcidClaimsDoiConflict
          ) +
          c(IdentifierCounters.OrcidClaimsRedactedDoi)
      val ok = read == 1L && sum == 1L &&
        c(IdentifierCounters.Input) == c(IdentifierCounters.InputDblpWorks) +
        c(IdentifierCounters.InputSourceAssertions) + read
      assert(ok, r.name + ": one claim read and counted once")
      info(
        s"MEASURE ${r.name}: INPUT_ORCID_CLAIMS=$read ORCID_CLAIMS_INDEXED=" +
          c(IdentifierCounters.OrcidClaimsIndexed) + " DOI_NONE=" +
          c(IdentifierCounters.OrcidClaimsDoiNone) + " DOI_MALFORMED=" +
          c(IdentifierCounters.OrcidClaimsDoiMalformed) + " DOI_CONFLICT=" +
          c(IdentifierCounters.OrcidClaimsDoiConflict) + " REDACTED=" +
          c(IdentifierCounters.OrcidClaimsRedactedDoi) + " ORCID_DOI_KEYS=" +
          IdentifierTestSupport.join(
            r.run,
            IdentifierCounters.OrcidDoiKeys
          ) + " ORCID_ONLY_DOI_KEYS=" +
          IdentifierTestSupport.join(r.run, IdentifierCounters.OrcidOnlyDoiKeys)
      )
    }
  }

  test("OBSERVED: the 4H measurement refuses an ORCID-bearing run (record 21 R-7)") {
    // Under the 4H run labels, so the 4H gates accept the runs and the R-7 rule itself decides.
    def under4h(name: String, dblp: PipelineResult, dblpLabel: String, runLabel: String) =
      EnrichmentTestSupport.requireSucceeded(
        EnrichmentTestSupport.identifier(
          name,
          Vector(
            EnrichmentTestSupport.dblpUpstream(dblp, dblpLabel),
            EnrichmentTestSupport.crossrefUpstream(tracked.crossref),
            orcidUp
          ),
          runLabel
        )
      )
    val irS2 = under4h("orcid-4h-s2", tracked.s2, S2Dblp, EnrichmentInputs.S2Label)
    val irS1 = under4h("orcid-4h-s1", tracked.s1, S1Dblp, EnrichmentInputs.S1Label)
    val out = PipelineTestSupport.freshRoot("orcid-identifier-tracked-4h")
    val result = LocalEnrichmentReport
      .write(PipelineTestSupport.localFileSystem, EnrichmentTestSupport.request(irS2, irS1, out))
      .fold(_ => fail("the 4H report could not be written"), identity)
    val refused = result.status != LocalEnrichmentReport.Measured &&
      result.text.contains("ORCID_CLAIMS upstream")
    assert(refused, "the 4H report refuses ORCID-bearing runs by R-7")
  }

  test("OBSERVED: the supervised runner runs IR-S2-OA-O in a child JVM with the same listing") {
    val root = PipelineTestSupport.freshRoot("orcid-identifier-tracked-supervised")
    val run = s2Oa.run.runId
    val arguments = IdentifierRunnerArguments
      .parse(
        Array(
          "--dblp-run-dir",
          tracked.s2.runDir.toString,
          "--dblp-run-id",
          tracked.s2.runId.value,
          "--dblp-snapshot",
          S2Dblp,
          "--source-run-dir",
          openAlex.runDir.toString,
          "--source-run-id",
          openAlex.runId.value,
          "--source-snapshot",
          OpenAlexLabel,
          "--orcid-run-dir",
          orcid.runDir.toString,
          "--orcid-run-id",
          orcid.runId.value,
          "--orcid-snapshot",
          OrcidLabel,
          "--snapshot",
          s2Oa.label,
          "--base-commit",
          PipelineTestSupport.baseCommit,
          "--tree-statement",
          PipelineTestSupport.treeStatement,
          "--run-root",
          root.resolve("runs").toString,
          "--run-id",
          run.value,
          "--log-dir",
          root.resolve("logs").toString
        )
      )
      .fold(_ => fail("the runner arguments do not parse"), identity)
    val supervised = LocalIdentifierRunner.supervise(arguments)
    val clean = supervised.termination == Termination.CleanExit && supervised.exitCode.contains(0)
    assert(clean, "the child JVM exits cleanly with 0")
    val stdout = new String(
      Files.readAllBytes(root.resolve("logs").resolve("child.stdout.txt")),
      StandardCharsets.UTF_8
    )
    val succeeded =
      stdout.contains("outcome=SUCCEEDED") && stdout.contains("identifier.published=true")
    assert(succeeded, "the child run SUCCEEDED and published")
    val childDir = root
      .resolve("runs")
      .resolve("snapshot=" + s2Oa.label)
      .resolve("run=" + run.value)
    // Both runs are finished: their part files are listed after the fact, never while live (G-3).
    def parts(runDir: java.nio.file.Path) = {
      val output = runDir.resolve(IdentifierJobNames.Join).resolve("output")
      PipelineTestSupport
        .regularFiles(output)
        .filter(_.getFileName.toString.startsWith("part-"))
        .map(f => output.relativize(f).toString -> Files.readAllBytes(f).toVector)
        .sortBy(_._1)
    }
    val childParts = parts(childDir)
    val same = childParts.nonEmpty && childParts == parts(s2Oa.run.runDir)
    assert(same, "the child's J04 part files equal the in-JVM run's under one RunId")
    info("MEASURE supervised IR-S2-OA-O: exit=0, J04 part files equal")
  }

  test("OBSERVED: the coverage producer is MEASURED, and its figures are counts only") {
    val out = PipelineTestSupport.freshRoot("orcid-identifier-tracked-coverage").resolve("report")
    def ref(r: Real) = LocalOrcidCoverageReport.RunRef(r.run.runDir, r.run.runId, r.label)
    val request = LocalOrcidCoverageReport.Request(
      ref(s1Cr),
      ref(s2Cr),
      ref(s2Oa),
      out,
      DblpTestSupport.repositoryRoot
    )
    val result = LocalOrcidCoverageReport
      .write(PipelineTestSupport.localFileSystem, request)
      .fold(_ => fail("the coverage report could not be written"), identity)
    val measured = result.status == "MEASURED"
    assert(measured, "the coverage report is MEASURED; refusals " + result.refusals.mkString(","))
    val text = result.text
    val clean = !text.contains(OrcidTestSupport.sidecarHolder) &&
      claimLines
        .flatMap(l => OrcidWorkClaim.read(l).toOption.flatMap(_.doi))
        .forall(d => !text.contains(d)) && !text.contains("crossref:")
    assert(clean, "coverage.json holds no holder iD, no DOI and no Crossref ID")
    val tree = WireJson.parse(text).toOption.get
    def obj(v: WireValue) = v match {
      case WireValue.WObject(f) => f.toMap
      case _                    => Map.empty[String, WireValue]
    }
    val figures = obj(tree)("figures") match {
      case WireValue.WArray(items) =>
        items.map(obj).map(f => WireJson.render(f("id")) -> f).toMap
      case _ => Map.empty[String, Map[String, WireValue]]
    }
    def show(id: String) = {
      val f = figures("\"" + id + "\"")
      s"$id ${WireJson.render(f("numerator"))} of ${WireJson.render(f("denominator"))}"
    }
    val ids = (1 to 26).map("F-" + _)
    ids.foreach(id => info("MEASURE coverage " + show(id)))
    info("MEASURE coverage categories " + WireJson.render(obj(tree)("categories")))
    info("MEASURE coverage yearSummary " + WireJson.render(obj(tree)("yearSummary")))
    val identities = obj(tree)("identities") match {
      case WireValue.WArray(items) => items.map(obj).forall(_("holds") == WireValue.WBool(true))
      case _                       => false
    }
    assert(identities, "every §9.3 identity holds")
    // The order's reconciliation figures, from the tracked manifest and the selector.
    def numerator(id: String) = figures("\"" + id + "\"")("numerator")
    val reconciled =
      numerator("F-1") == WireValue.WNumber("29") && numerator("F-4") == WireValue.WNumber("12") &&
        numerator("F-5") == WireValue.WNumber("2") && numerator("F-6") == WireValue.WNumber("1") &&
        numerator("F-7") == WireValue.WNumber("1") && numerator("F-8") == WireValue.WNumber("10")
    assert(reconciled, "29 works, 12 pairs, 2 attempted, 1 recorded, 1 stopped, 10 skipped")
    // Consistency with the J02 run itself: J02 refused nothing and published the one record, so
    // no pair is OBSERVED_NOT_PUBLISHED; the not-retrieved pairs are those of the 11 iDs the
    // manifest records as stopped (BODY_OVER_CAP, 1) or skipped (AFTER_STOP, 10); F-18 splits
    // state 1 by outcome (finding FIND-2), and each cohort iD has one pair.
    val j02Refused = SourceTestSupport.counter(orcid, OrcidCounters.Rejected) +
      SourceTestSupport.counter(orcid, OrcidCounters.ConflictBundles)
    val states = obj(numerator("F-18"))
    val consistent = j02Refused == 0L &&
      states.get("PAIR_OBSERVED_NOT_PUBLISHED").contains(WireValue.WNumber("0")) &&
      states.get("PAIR_NOT_RETRIEVED(BODY_OVER_CAP)").contains(WireValue.WNumber("1")) &&
      states.get("PAIR_NOT_RETRIEVED(AFTER_STOP)").contains(WireValue.WNumber("10")) &&
      !states.contains("PAIR_NOT_RETRIEVED")
    assert(consistent, "the pair states agree with the J02 run and the manifest")
    // FIND-3: a key reference is one ID, `eig1:` or `dblp:`, never a doubled prefix.
    val references = obj(tree)("keys") match {
      case WireValue.WArray(items) => items.map(obj).map(_("reference"))
      case _                       => Vector.empty
    }
    val single = references.nonEmpty && references.forall {
      case WireValue.WString(r) =>
        r.startsWith("eig1:") || r.startsWith("dblp:") || r.startsWith("openalex:")
      case WireValue.WNull => true
      case _               => false
    }
    assert(single, "each key reference names its ID once")
    // Policy J-5 (4K-FINAL-CR-1 F-3): the 4H J5 conditions beside each key, flags and counts only.
    val j5 = obj(tree)("keys") match {
      case WireValue.WArray(items) => items.map(obj).map(_("j5"))
      case _                       => Vector.empty
    }
    j5.foreach(v => info("MEASURE coverage key j5 " + WireJson.render(v)))
    val evaluated = j5.nonEmpty && j5.forall(v =>
      obj(v).get("status").exists {
        case WireValue.WString(s) => s == "EVALUATED" || s == "NOT_EVALUATED"
        case _                    => false
      }
    )
    assert(evaluated, "each key carries its J5 status")
  }

  test("OBSERVED: the coverage producer refuses a run given in the wrong place (R-8)") {
    val out =
      PipelineTestSupport.freshRoot("orcid-identifier-tracked-coverage-r8").resolve("report")
    def ref(r: Real) = LocalOrcidCoverageReport.RunRef(r.run.runDir, r.run.runId, r.label)
    val request = LocalOrcidCoverageReport.Request(
      ref(s2Cr),
      ref(s1Cr),
      ref(s2Oa),
      out,
      DblpTestSupport.repositoryRoot
    )
    val result = LocalOrcidCoverageReport.decide(PipelineTestSupport.localFileSystem, request)
    assertResult(("REFUSED", Vector("R-8")))((result.status, result.refusals))
    val unlisted = !result.text.contains("figures")
    assert(unlisted, "a refusal holds no figure")
    info("MEASURE coverage swapped runs: REFUSED R-8")
  }

  test("OBSERVED: the tracked inputs are unchanged by the runs") {
    val untouched = java.util.Arrays.equals(
      Files.readAllBytes(DblpTestSupport.repositoryRoot.resolve(OrcidTestSupport.projectionPath)),
      OrcidTestSupport.projectionBytes
    )
    assert(untouched, "the projection is unchanged")
  }
}
