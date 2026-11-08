package scholarchain.adversarial.hadoop

import java.nio.file.{Files, Path, StandardOpenOption}

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import OrcidIdentifierAdversarialSupport._

// SYNTHETIC: the ORCID_CLAIMS gate of the identifier run (test-engineer, work order 4K-J34-TE-2;
// record 21 R-2; policy 3 R-8 and 4.1 E-1, E-2; JOBS.md "Phase 4K: ORCID claims", Role and gate).
// Every refusal is checked as the outcome and code the design states, with no job, completion or
// published output where the design says "before any write". Tampering works on copies only.
// Owner of any failure: hadoop-engineer.
class OrcidIdentifierGateAdversarialSpec extends AnyFunSuite {

  private val H = synOrcid(11)
  private val D1 = synDoi("gate1")
  private val D2 = synDoi("gate2")

  private lazy val orcid = orcidRun(
    "orcid-gate-j02",
    Vector(
      inputLine(
        H,
        worksBody(
          H,
          Seq(Seq(Summary(301, self = Seq(Some(D1)))), Seq(Summary(302, self = Seq(Some(D2)))))
        )
      )
    )
  )
  private lazy val dblp = ids.requireSucceeded(
    ids.dblpUpstream(
      "orcid-gate-dblp",
      Vector(
        ids.dblpRecord(
          "conf/advgate/1",
          Seq("Gil Gate" -> None),
          Seq("ee" -> ("https://doi.org/" + D1))
        )
      )
    )
  )
  private lazy val openAlex = ids.requireSucceeded(
    ids.sourceUpstream(
      "orcid-gate-openalex",
      Vector(
        CandidateAdversarialSupport.openAlexLine(
          CandidateAdversarialSupport.W(
            "W7399000002",
            "Gate OA",
            Some(2021),
            Vector(CandidateAdversarialSupport.a("Oz")),
            Vector(D2)
          )
        )
      )
    )
  )
  private lazy val crossref = {
    val (root, input) =
      SourceAdversarialSupport.stage(
        "orcid-gate-crossref",
        ids.utf8(CrossrefAdversarialSupport.cr(D2) + "\n")
      )
    ids.requireSucceeded(
      SourceAdversarialSupport.runParams(
        root,
        SourceAdversarialSupport.paramsFor(
          root,
          input,
          snapshot = CrossrefAdversarialSupport.CrSnapshot,
          source = SourceType.Crossref
        )
      )
    )
  }

  private def refused(r: ids.IRun, code: String, detail: Option[String] = None): Unit = {
    assertResult(RunOutcome.Refused, r.describe)(r.outcome)
    assertResult(Some(code), r.describe)(r.result.refusal)
    detail.foreach(d => assert(r.result.detail.contains(d), r.describe))
    assert(!Files.exists(r.outputDir(ids.Index)), "a job ran")
    assert(!Files.exists(ids.committed(r)) && !Files.exists(ids.staged(r)), "a completion exists")
    assert(ids.openIdentifier(r, r.params.snapshot).isLeft, "a refused run is readable")
  }

  private def failedWith(r: ids.IRun, reason: String): Unit = {
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult(Some(reason), r.describe)(r.result.failureReason)
    assert(!Files.exists(ids.committed(r)), "a failed run committed")
    assert(ids.openIdentifier(r, r.params.snapshot).isLeft, "a failed run is readable")
  }

  private def orcidCopy(label: String, skip: Set[String] = Set.empty): Path =
    ids.copyRun(orcid.runDir, label, skip)
  private def orcidAt(dir: Path): UpstreamRun = orcidRoleAt(dir, orcid.runId, orcid.snapshot)

  private def tamperClaims(dir: Path)(edit: Vector[String] => Vector[String]): Unit =
    ids.tamper(dir, SourceJobNames.Normalize, SourceOutputs.Claims.directory)(edit)

  private def claimsPart(dir: Path): Path =
    ids
      .partFiles(
        dir
          .resolve(SourceJobNames.Normalize)
          .resolve(PublicationLayout.OutputDirName)
          .resolve(SourceOutputs.Claims.directory)
      )
      .head

  test("SYNTHETIC control: DBLP and ORCID_CLAIMS upstreams give a SUCCEEDED, published run") {
    val r = runWith("orcid-gate-control", Vector(ids.up(dblp), orcidRole(orcid)))
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assert(ids.openIdentifier(r, r.params.snapshot).isRight)
    assertResult(Some(IdentifierEvidenceClass.Synthetic))(r.result.evidenceClass)
  }

  test("SYNTHETIC: an ORCID run bound as SOURCE_NORMALIZE (OPENALEX) is REFUSED WRONG_SOURCE") {
    refused(
      runWith(
        "orcid-gate-as-source",
        Vector(ids.up(dblp), ids.sourceRole(orcid.runDir, orcid.runId, orcid.snapshot))
      ),
      "UPSTREAM_REFUSED",
      Some("WRONG_SOURCE")
    )
  }

  test("SYNTHETIC: SOURCE_NORMALIZE with source type ORCID is REFUSED UPSTREAM_SET_INVALID") {
    refused(
      runWith(
        "orcid-gate-source-type",
        Vector(ids.up(dblp), ids.sourceRole(orcid.runDir, orcid.runId, orcid.snapshot)),
        SourceType.Orcid
      ),
      "UPSTREAM_SET_INVALID"
    )
  }

  test("SYNTHETIC: an OpenAlex or a Crossref run bound as ORCID_CLAIMS is REFUSED WRONG_SOURCE") {
    refused(
      runWith("orcid-gate-oa-as-orcid", Vector(ids.up(dblp), orcidRole(openAlex))),
      "UPSTREAM_REFUSED",
      Some("WRONG_SOURCE")
    )
    refused(
      runWith("orcid-gate-cr-as-orcid", Vector(ids.up(dblp), orcidRole(crossref))),
      "UPSTREAM_REFUSED",
      Some("WRONG_SOURCE")
    )
  }

  test("SYNTHETIC: the ORCID run under another RunId or snapshot is REFUSED") {
    refused(
      runWith(
        "orcid-gate-runid",
        Vector(ids.up(dblp), orcidRoleAt(orcid.runDir, dblp.runId, orcid.snapshot))
      ),
      "UPSTREAM_REFUSED"
    )
    refused(
      runWith(
        "orcid-gate-snap",
        Vector(ids.up(dblp), orcidRoleAt(orcid.runDir, orcid.runId, "adv-other"))
      ),
      "UPSTREAM_REFUSED"
    )
  }

  test("SYNTHETIC: two ORCID_CLAIMS upstreams are REFUSED UPSTREAM_SET_INVALID (R5)") {
    refused(
      runWith(
        "orcid-gate-twice",
        Vector(orcidRole(orcid), orcidAt(orcidCopy("orcid-gate-twice-copy")))
      ),
      "UPSTREAM_SET_INVALID"
    )
  }

  test("SYNTHETIC: an ORCID run whose outcome is FAILED, or missing, is REFUSED") {
    val failedOut = orcidCopy("orcid-gate-out-failed")
    val f = failedOut.resolve("run-outcome.json")
    Files.write(
      f,
      ids.utf8(fileText(f).replace("\"outcome\":\"SUCCEEDED\"", "\"outcome\":\"FAILED\""))
    )
    refused(
      runWith("orcid-gate-out-failed-id", Vector(ids.up(dblp), orcidAt(failedOut))),
      "UPSTREAM_REFUSED"
    )
    val noOut = orcidCopy("orcid-gate-out-missing", skip = Set("run-outcome.json"))
    refused(
      runWith("orcid-gate-out-missing-id", Vector(ids.up(dblp), orcidAt(noOut))),
      "UPSTREAM_REFUSED"
    )
  }

  test("SYNTHETIC: an ORCID run changed after J03 is FAILED UPSTREAM_CHANGED, with no commit") {
    val d = orcidCopy("orcid-gate-changed")
    val r = runWith(
      "orcid-gate-changed-id",
      Vector(ids.up(dblp), orcidAt(d)),
      seams = ids.seams(afterIndex = _ => {
        Files.write(claimsPart(d), ids.utf8("x"), StandardOpenOption.APPEND); ()
      })
    )
    failedWith(r, "UPSTREAM_CHANGED")
  }

  test("SYNTHETIC: an ORCID run withdrawn after a success makes the public gate refuse") {
    val d = orcidCopy("orcid-gate-withdrawn")
    val r = requireOk(runWith("orcid-gate-withdrawn-id", Vector(ids.up(dblp), orcidAt(d))))
    assert(ids.openIdentifier(r, r.params.snapshot).isRight)
    VanishTolerance.awaitScratchSettled(r.runDir)
    Files.move(
      d.resolve(SourcePublicationLayout.CompletionFile),
      d.resolve(SourcePublicationLayout.RevokedFile)
    )
    assertResult(Some("UPSTREAM_REFUSED"))(
      ids.openIdentifier(r, r.params.snapshot).left.toOption.map(_.reason.wire)
    )
  }

  test("SYNTHETIC: an ORCID run withdrawn right after the commit revokes the identifier run") {
    val d = orcidCopy("orcid-gate-withdrawn-commit")
    val r = runWith(
      "orcid-gate-withdrawn-commit-id",
      Vector(ids.up(dblp), orcidAt(d)),
      seams = ids.seams(afterCommit = _ => {
        Files.move(
          d.resolve(SourcePublicationLayout.CompletionFile),
          d.resolve(SourcePublicationLayout.RevokedFile)
        );
        ()
      })
    )
    assert(r.outcome != RunOutcome.Succeeded, r.describe)
    assertResult("REVOKED", r.describe)(r.result.identifierRunCompletion)
    assert(ids.openIdentifier(r, r.params.snapshot).isLeft)
  }

  test("SYNTHETIC: forged claims (policy, run, snapshot, duplicate key) FAIL for integrity (E-2)") {
    val pol = orcidCopy("orcid-gate-forge-policy")
    tamperClaims(pol)(_.map(_.replace("\"" + OrcidPolicy + "\"", "\"orcid-works-slice-v9\"")))
    failedWith(
      runWith("orcid-gate-forge-policy-id", Vector(ids.up(dblp), orcidAt(pol))),
      "UNSUPPORTED_UPSTREAM_POLICY"
    )

    val run = orcidCopy("orcid-gate-forge-run")
    val other = ids.freshRunId().value
    tamperClaims(run)(_.map(_.replace(orcid.runId.value, other)))
    failedWith(
      runWith("orcid-gate-forge-run-id", Vector(ids.up(dblp), orcidAt(run))),
      "UPSTREAM_SOURCE_MISMATCH"
    )

    val snap = orcidCopy("orcid-gate-forge-snap")
    tamperClaims(snap)(_.map(_.replace("\"" + orcid.snapshot + "\"", "\"adv-other-snapshot\"")))
    failedWith(
      runWith("orcid-gate-forge-snap-id", Vector(ids.up(dblp), orcidAt(snap))),
      "UPSTREAM_SOURCE_MISMATCH"
    )

    val dup = orcidCopy("orcid-gate-forge-dup")
    tamperClaims(dup)(ls => ls :+ ls.head)
    val r = runWith("orcid-gate-forge-dup-id", Vector(ids.up(dblp), orcidAt(dup)))
    measure(
      "SYNTHETIC gate duplicate-claim outcome=" + r.outcome.wire + " reason=" +
        r.result.failureReason.getOrElse("-") + " refusal=" + r.result.refusal.getOrElse("-")
    )
    failedWith(r, "ORCID_CLAIM_KEY_COLLISION")
  }

  test("SYNTHETIC: a forged identifier completion (ORCID upstream policy) is refused by the gate") {
    val r =
      requireOk(runWith("orcid-gate-forge-completion", Vector(ids.up(dblp), orcidRole(orcid))))
    VanishTolerance.awaitScratchSettled(r.runDir)
    val copy = ids.copyRun(r.runDir, "orcid-gate-forge-completion-copy")
    val gateOf =
      (dir: Path) => gate(dir, r.runId, r.params.snapshot).left.toOption.map(_.reason.wire)
    assertResult(None)(gateOf(copy))
    val f = copy.resolve(IdentifierPublicationLayout.CompletionFile)
    val text = fileText(f)
    assert(text.contains("\"" + OrcidPolicy + "\""))
    Files.write(f, ids.utf8(text.replace("\"" + OrcidPolicy + "\"", "\"orcid-works-slice-v9\"")))
    val got = gateOf(copy)
    measure("SYNTHETIC gate forged-completion refusal=" + got.getOrElse("-"))
    assert(got.isDefined, "a forged ORCID upstream policy in the completion was accepted")
  }
}
