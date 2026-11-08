package scholarchain.adversarial.hadoop

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import OrcidIdentifierAdversarialSupport._

// The downstream boundary of ORCID (test-engineer, work order 4K-J34-TE-2; policy O-S3, O-S4;
// record 21 R-7): the candidate run (J05/J06) refuses an ORCID J02 run and an identifier run with an
// ORCID upstream before any write; J09 refuses ORCID-bearing runs; LocalEnrichmentReport refuses an
// identifier run with an ORCID upstream; and the C5 output of each real run is byte-identical with
// and without the ORCID upstream under the same RunId. The candidate cases are SYNTHETIC; the C5 and
// 4H report cases are OBSERVED on the real runs. Owner of any failure: hadoop-engineer.
class OrcidDownstreamBoundaryAdversarialSpec extends AnyFunSuite {

  private val cands = CandidateAdversarialSupport
  private val H = synOrcid(21)

  private lazy val dblpRecords = CandidateAdversarialFixtures.edgeDblp.map(cands.dblpRecord)
  private lazy val openAlexLines = CandidateAdversarialFixtures.edgeOpenAlex.map(cands.openAlexLine)

  private lazy val dblp = {
    val (root, input) = DblpAdversarialSupport.stage(
      "orcid-bound-dblp",
      "input.xml",
      DblpAdversarialSupport.document(dblpRecords*)
    )
    ids.requireSucceeded(
      DblpAdversarialSupport.runParams(
        root,
        DblpAdversarialSupport.paramsFor(
          root,
          input,
          snapshot = cands.DblpSnap,
          evidence = EvidenceClass.Synthetic
        )
      )
    )
  }
  // Pinned to openalex-slice-v1 (4C-TE-2): the SYNTHETIC candidate control needs a chain the
  // candidate run accepts, and it accepts only v1.
  private lazy val openAlex = ids.requireSucceeded(
    ids.sourceUpstream(
      "orcid-bound-openalex",
      openAlexLines,
      cands.SourceSnap,
      openAlexPolicy = Some(SourceAdversarialSupport.OpenAlexV1)
    )
  )
  private lazy val orcid = orcidRun(
    "orcid-bound-j02",
    Vector(inputLine(H, worksBody(H, Seq(Seq(Summary(401, self = Seq(Some(synDoi("bound1")))))))))
  )

  private def identifier(label: String, withOrcid: Boolean): ids.IRun =
    requireOk(
      runWith(
        label,
        Vector(ids.up(dblp), ids.up(openAlex)) ++ (if (withOrcid) Vector(orcidRole(orcid))
                                                   else Vector()),
        SourceType.OpenAlex,
        snapshot = cands.IdentifierLabel
      )
    )

  private def chain(
      i: ids.IRun,
      source: SourceAdversarialSupport.SRun
  ): Vector[CandidateUpstreamRun] =
    Vector(
      CandidateUpstreamRun(CandidateRole.DblpExtract, dblp.runDir, dblp.runId, dblp.snapshot),
      CandidateUpstreamRun(
        CandidateRole.SourceNormalize,
        source.runDir,
        source.runId,
        source.snapshot
      ),
      CandidateUpstreamRun(CandidateRole.Identifier, i.runDir, i.runId, i.params.snapshot)
    )

  private def candidate(label: String, ups: Vector[CandidateUpstreamRun]): cands.CRun =
    cands.runCommitted(label, ups, cands.committedConfig("p2-cap2.conf"))

  private def refusedBeforeAnyWrite(
      label: String,
      ups: Vector[CandidateUpstreamRun],
      code: String,
      detail: Option[String]
  ): cands.CRun = {
    ups.foreach(u => VanishTolerance.awaitScratchSettled(u.runDir))
    val before = ups.map(u => ids.treeDigest(u.runDir))
    val r = candidate(label, ups)
    assertResult(RunOutcome.Refused, r.describe)(r.outcome)
    assertResult(Some(code), r.describe)(r.result.refusal)
    detail.foreach(d => assert(r.result.detail.contains(d), r.describe))
    assert(!Files.exists(r.runDir), "a candidate run directory exists")
    assert(!Files.exists(r.params.runRoot), "a candidate run root exists")
    assert(r.result.jobs.isEmpty, r.describe)
    assertResult(before)(ups.map(u => ids.treeDigest(u.runDir)))
    r
  }

  test(
    "SYNTHETIC control: DBLP, OpenAlex and an identifier run without ORCID give a SUCCEEDED candidate run"
  ) {
    val r = candidate(
      "orcid-bound-ctl",
      chain(identifier("orcid-bound-ctl-id", withOrcid = false), openAlex)
    )
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
  }

  test(
    "SYNTHETIC: the candidate run refuses an identifier run with an ORCID upstream before any write"
  ) {
    val r = refusedBeforeAnyWrite(
      "orcid-bound-cand-id",
      chain(identifier("orcid-bound-cand-id-ir", withOrcid = true), openAlex),
      "UPSTREAM_SET_INCONSISTENT",
      None
    )
    measure("boundary candidate+ORCID identifier refusal=" + r.result.refusal.getOrElse("-"))
  }

  test("SYNTHETIC: the candidate run refuses an ORCID J02 run as its source before any write") {
    val r = refusedBeforeAnyWrite(
      "orcid-bound-cand-src",
      chain(identifier("orcid-bound-cand-src-ir", withOrcid = false), orcid),
      "UPSTREAM_REFUSED",
      Some("WRONG_SOURCE")
    )
    measure("boundary candidate ORCID-source refusal=" + r.result.refusal.getOrElse("-"))
  }

  test("SYNTHETIC: J09 refuses an ORCID J02 run and an identifier run with an ORCID upstream") {
    val i = identifier("orcid-bound-j09-ir", withOrcid = true)
    val asJ02 = GraphExportAdversarialSupport.runExport(
      "orcid-bound-j09-j02",
      orcid.runDir,
      orcid.runId,
      orcid.snapshot
    )
    val asIr = GraphExportAdversarialSupport.runExport(
      "orcid-bound-j09-ir-x",
      i.runDir,
      i.runId,
      i.params.snapshot
    )
    Vector(asJ02, asIr).foreach { e =>
      assertResult(RunOutcome.Refused, e.describe)(e.outcome)
      assert(e.open().isLeft, "a refused J09 run is readable")
    }
  }

  // ---- OBSERVED, on the real runs -------------------------------------------------------------------

  private lazy val up = OrcidRealUpstreams

  test(
    "OBSERVED: each real run's C5 part files are byte-identical with and without the ORCID upstream"
  ) {
    val pairs = Vector(
      "IR-S1-CR-O" -> (up.irS1CrO, up.irS1Cr),
      "IR-S2-CR-O" -> (up.irS2CrO, up.irS2Cr),
      "IR-S2-OA-O" -> (up.irS2OaO, up.irS2Oa)
    )
    val diffs = pairs.flatMap { case (name, (w, b)) =>
      assert(w._2 == b._2, "the pair must share one RunId")
      val pw = c5Parts(w._1, w._2)
      val pb = c5Parts(b._1, b._2)
      val keyDiff = if (pw.keySet != pb.keySet) Vector(s"$name part set differs") else Vector()
      keyDiff ++ pw.keys.toVector.sorted
        .filter(k => pb.get(k).exists(_ != pw(k)))
        .map(k => s"$name $k")
    }
    measure(s"boundary C5 byte identity runs=3 differingParts=${diffs.size}")
    assertResult(Vector.empty)(diffs)
  }

  test(
    "OBSERVED: LocalEnrichmentReport refuses the runs with an ORCID upstream; the same runs without it are MEASURED"
  ) {
    val provenance =
      "datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.provenance.jsonl"
    val provenanceSha = "0d931f369655eeb403471f899442bd378cef6761e1928ad48691cf4ae0b4ef2f"
    val policy = "modules/entity-resolution/policy/dblp-crossref-field-comparison-v1.md"
    val policySha = "0ae20590c60e9ede23252ff84f83315d276b1a0aa7f86e8ba900c09ee0fa0421"
    def report(label: String, s2: up.R, s1: up.R) = {
      val out = freshWorkDir(label)
      LocalEnrichmentReport
        .write(
          DblpAdversarialSupport.localFs,
          LocalEnrichmentReport.Request(
            s2._1,
            s2._2,
            s1._1,
            s1._2,
            out,
            repositoryRoot.resolve(provenance),
            provenanceSha,
            repositoryRoot.resolve(policy),
            policySha
          )
        )
        .fold(m => fail("the report was not written: " + m.take(80)), identity)
    }
    // The ORCID runs under the exact 4H labels: only their ORCID upstream can refuse them.
    val withOrcid = report("orcid-bound-4h-with", up.irS2CrO4H, up.irS1CrO4H)
    val without = report("orcid-bound-4h-without", up.irS2Cr, up.irS1Cr)
    measure(s"boundary 4H report with-ORCID=${withOrcid.status} without=${without.status}")
    assertResult("INPUT_REFUSED")(withOrcid.status)
    val problem = ujson.read(withOrcid.text).obj.get("inputProblem").map(_.str).getOrElse("")
    assert(problem.contains("ORCID_CLAIMS"), "the refusal is not for the ORCID upstream")
    assert(
      !problem.contains("WRONG_SNAPSHOT"),
      "the refusal is for the label, not the ORCID upstream"
    )
    assertResult("MEASURED")(without.status)
  }
}
