package scholarchain.adversarial.hadoop

import java.nio.file.{Files, Path}

import org.scalatest.funsuite.AnyFunSuite
import scholarchain.domain._
import scholarchain.hadoop._

import AdversarialHadoopSupport._
import IdentifierAdversarialSupport._

// Fail-closed upstream integrity (08 section 4 and 05 R4, 10 N6, 08 section 2 M1). Each upstream is
// a hash-consistent tamper of a copy of a committed synthetic upstream (completions recomputed, the
// outcome untouched), so the gates accept it and only J03's own rules can catch it. Each must give
// FAILED with the typed reason, before anything is published. INTEGRITY wins over a bound signal of
// the same job. Every input is SYNTHETIC. Owner of any failure: hadoop-engineer.
class IdentifierIntegrityAdversarialSpec extends AnyFunSuite {

  private val Orcid1 = orcid("000000037400001")

  private val dblpRecords = Seq(
    dblpRecord(
      "conf/adv/I1",
      Seq("Ina One" -> Some(Orcid1)),
      Seq("ee" -> "https://doi.org/10.5555/adv.i1")
    ),
    dblpRecord(
      "conf/adv/I2",
      Seq("Ivo Two" -> None),
      Seq("ee" -> "https://doi.org/10.5555/adv.i2a", "ee" -> "https://doi.org/10.5555/adv.i2b")
    )
  )

  private val oaLines = Seq(
    SourceAdversarialSupport.work(
      7400000001L,
      fields = Seq("doi" -> SourceAdversarialSupport.s("https://doi.org/10.5555/adv.i1"))
    )
  )

  private lazy val dblp = requireSucceeded(dblpUpstream("j03-int-dblp", dblpRecords))
  private lazy val source = requireSucceeded(sourceUpstream("j03-int-source", oaLines))

  private def dblpCopy(label: String): Path = copyRun(dblp.runDir, label)
  private def sourceCopy(label: String): Path = copyRun(source.runDir, label)

  private def dblpOf(dir: Path) = dblpRole(dir, dblp.runId)
  private def sourceOf(dir: Path) = sourceRole(dir, source.runId)

  private def editWork(key: String)(f: WorkRecord => WorkRecord): Vector[String] => Vector[String] =
    _.map { l =>
      val w = readWork(l)
      if (w.sourceRecordId == key) WorkRecord.write(f(w)) else l
    }

  private def failedWith(r: IRun, reason: String): Unit = {
    assertResult(RunOutcome.Failed, r.describe)(r.outcome)
    assertResult(Some(reason), r.describe)(r.result.failureReason)
    assertResult("NOT_STAGED", r.describe)(r.result.identifierRunCompletion)
    assert(!r.result.identifierPublished)
    assert(!Files.exists(committed(r)) && !Files.exists(staged(r)))
    assert(
      !Files.exists(r.outputDir(Index).resolve(PublicationLayout.JobCompletionFile)),
      "J03 published"
    )
    assert(!Files.exists(r.outputDir(Join)), "J04 ran")
    assert(openIdentifier(r).isLeft)
  }

  test("control: the untampered copies succeed") {
    val r = runIdentifier(
      "j03-int-control",
      Vector(dblpOf(dblpCopy("ctl-d")), sourceOf(sourceCopy("ctl-s")))
    )
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
  }

  test("a gated work line that does not decode is FAILED UPSTREAM_DECODE_FAILED") {
    val d = dblpCopy("dec-d")
    tamperWorks(d)(ls => ls.updated(0, "{\"schemaVersion\":\"work-v1\"}"))
    failedWith(runIdentifier("j03-int-decode", Vector(dblpOf(d))), "UPSTREAM_DECODE_FAILED")
  }

  test(
    "drift: a stored normalizedValue that is not the normalizer's result is UPSTREAM_DECODE_FAILED"
  ) {
    val s = sourceCopy("drift-s")
    tamperAssertions(s)(_.map { l =>
      if (l.contains("\"namespace\":\"doi\""))
        l.replace(
          "\"normalizedValue\":\"10.5555/adv.i1\"",
          "\"normalizedValue\":\"10.5555/ADV.I1\""
        )
      else l
    })
    assert(
      SourceAdversarialSupport
        .linesOf(
          SourceAdversarialSupport
            .regularFiles(s)
            .filter(_.toString.contains("assertions"))
            .filter(_.getFileName.toString.startsWith("part-"))
            .head
        )
        .exists(_.contains("ADV.I1"))
    )
    failedWith(runIdentifier("j03-int-drift", Vector(sourceOf(s))), "UPSTREAM_DECODE_FAILED")
  }

  // dblp-slice-v2 (phase-4f 22 s4): J01 now writes dblp-slice-v2, and both v1 and v2 are accepted,
  // so the label outside the set is dblp-slice-v9.
  test("a work under another policy is FAILED UNSUPPORTED_UPSTREAM_POLICY") {
    val d = dblpCopy("pol-d")
    tamperWorks(d)(
      editWork("conf/adv/I1")(w =>
        rebuildWork(w, provenance = withPolicy(w.provenance, "dblp-slice-v9"))
      )
    )
    failedWith(
      runIdentifier("j03-int-policy-work", Vector(dblpOf(d))),
      "UNSUPPORTED_UPSTREAM_POLICY"
    )
  }

  // 22 s4 and 24 A-6: the run's observed label is the single distinct label of the DBLP upstream.
  // Here every label is in the accepted set {v1, v2}, but one work says v1 and the rest say v2, so
  // there are two distinct labels: FAILED INTEGRITY before anything is published.
  test(
    "mixed labels, each accepted: one work under v1 among v2 is FAILED UNSUPPORTED_UPSTREAM_POLICY"
  ) {
    val d = dblpCopy("pol-mixed")
    val worksDir = d
      .resolve(JobNames.Extract)
      .resolve(PublicationLayout.OutputDirName)
      .resolve(ExtractOutputs.Works.directory)
    val before = partFiles(worksDir).flatMap(linesOf).map(readWork)
    assertResult(2)(before.size)
    assertResult(Set(Some("dblp-slice-v2")), "the untampered copy is all v2")(
      before.map(_.provenance.policyVersion).toSet
    )
    tamperWorks(d)(
      editWork("conf/adv/I1")(w =>
        rebuildWork(w, provenance = withPolicy(w.provenance, "dblp-slice-v1"))
      )
    )
    failedWith(
      runIdentifier("j03-int-policy-mixed", Vector(dblpOf(d))),
      "UNSUPPORTED_UPSTREAM_POLICY"
    )
  }

  test("a mention inside a work under another policy is FAILED UNSUPPORTED_UPSTREAM_POLICY") {
    val d = dblpCopy("pol-m")
    tamperWorks(d)(
      editWork("conf/adv/I1")(w =>
        rebuildWork(
          w,
          authors = w.authors.map(m => mentionWith(m, withPolicy(m.provenance, "dblp-slice-v9")))
        )
      )
    )
    failedWith(
      runIdentifier("j03-int-policy-mention", Vector(dblpOf(d))),
      "UNSUPPORTED_UPSTREAM_POLICY"
    )
  }

  // Re-targeted at 4C-TE-2: the source upstream now runs under the production default label,
  // openalex-slice-v2, so a forgery that rewrote only v1 text would change nothing. Each forgery
  // below requires every assertion line to carry the run's own label and rewrites it there.
  private def relabelEvery(from: String, to: String)(lines: Vector[String]): Vector[String] = {
    val needle = "\"policyVersion\":\"" + from + "\""
    assert(lines.nonEmpty)
    lines.map { l =>
      assertResult(1, l)(l.split(java.util.regex.Pattern.quote(needle), -1).length - 1)
      l.replace(needle, "\"policyVersion\":\"" + to + "\"")
    }
  }

  private def sourceLabel: String =
    ujson.read(fileText(source.runDir.resolve("run-manifest.json")))("policyVersion").str

  test("an assertion under another policy is FAILED UNSUPPORTED_UPSTREAM_POLICY") {
    assertResult(SourceAdversarialSupport.OpenAlexV2)(sourceLabel)
    val s = sourceCopy("pol-s")
    tamperAssertions(s)(relabelEvery(SourceAdversarialSupport.OpenAlexV2, "openalex-slice-v9"))
    failedWith(
      runIdentifier("j03-int-policy-assertion", Vector(sourceOf(s))),
      "UNSUPPORTED_UPSTREAM_POLICY"
    )
  }

  test("v2 assertion lines relabelled to the other accepted label, v1, are FAILED (4C-TE-2)") {
    // openalex-slice-v1 is accepted by J03, but not on a run whose manifest records v2: every line
    // must carry the run's own label (JOBS.md, J03 source and policy pairing).
    assertResult(SourceAdversarialSupport.OpenAlexV2)(sourceLabel)
    val s = sourceCopy("pol-cross-s")
    tamperAssertions(s)(
      relabelEvery(SourceAdversarialSupport.OpenAlexV2, SourceAdversarialSupport.OpenAlexV1)
    )
    failedWith(
      runIdentifier("j03-int-policy-cross-label", Vector(sourceOf(s))),
      "UNSUPPORTED_UPSTREAM_POLICY"
    )
  }

  test("a work naming another snapshot than the gated one is FAILED UPSTREAM_SOURCE_MISMATCH") {
    val d = dblpCopy("src-d")
    tamperWorks(d)(
      editWork("conf/adv/I1")(w =>
        rebuildWork(w, provenance = withSnapshot(w.provenance, "adv-other-snapshot"))
      )
    )
    failedWith(runIdentifier("j03-int-source", Vector(dblpOf(d))), "UPSTREAM_SOURCE_MISMATCH")
  }

  test("M1: doi Some(d) with another DOI key is FAILED DBLP_DOI_INCONSISTENT") {
    val d = dblpCopy("doi-d")
    tamperWorks(d)(editWork("conf/adv/I1")(w => rebuildWork(w, doi = Some("10.5555/adv.other"))))
    failedWith(runIdentifier("j03-int-doi-other", Vector(dblpOf(d))), "DBLP_DOI_INCONSISTENT")
  }

  test("M1: two DOI keys with doi Some(one of them) is FAILED DBLP_DOI_INCONSISTENT") {
    val d = dblpCopy("doi-m")
    tamperWorks(d)(editWork("conf/adv/I2")(w => rebuildWork(w, doi = Some("10.5555/adv.i2a"))))
    failedWith(runIdentifier("j03-int-doi-multi", Vector(dblpOf(d))), "DBLP_DOI_INCONSISTENT")
  }

  test(
    "M1 is one way: doi None with exactly one DOI key is not a failure, and the key is observed"
  ) {
    val d = dblpCopy("doi-none")
    tamperWorks(d)(editWork("conf/adv/I1")(w => rebuildWork(w, doi = None)))
    val r = runIdentifier("j03-int-doi-none", Vector(dblpOf(d)))
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assert(
      observations(r).exists(o =>
        o.source.recordId == "conf/adv/I1" && o.normalizedValue == "10.5555/adv.i1"
      )
    )
  }

  /** Appends a second assertion at the same location as the DOI assertion, so both give one
    * observation ID. `sameValue`: a different raw form of the same DOI (same J03 key); otherwise a
    * different DOI (another normalized value).
    */
  private def collidingAssertions(sameValue: Boolean)(ls: Vector[String]): Vector[String] = {
    val doiLine = ls.find(_.contains("\"namespace\":\"doi\"")).get
    val a = readAssertion(doiLine)
    val (raw, norm) =
      if (sameValue) ("doi:10.5555/ADV.I1", "10.5555/adv.i1")
      else ("https://doi.org/10.5555/adv.collide", "10.5555/adv.collide")
    assert(raw != a.rawValue)
    val other = SourceIdentifierAssertion
      .create(
        a.assertionId,
        a.subjectKind,
        a.subjectId,
        a.namespace,
        a.sourcePath,
        raw,
        Some(norm),
        a.provenance
      )
      .fold(e => throw new AssertionError(e.mkString), identity)
    ls :+ SourceIdentifierAssertion.write(other)
  }

  test("one observation ID with two raw forms of one value is FAILED OBSERVATION_ID_COLLISION") {
    val s = sourceCopy("col-same")
    tamperAssertions(s)(collidingAssertions(sameValue = true))
    failedWith(
      runIdentifier("j03-int-collision-same", Vector(sourceOf(s))),
      "OBSERVATION_ID_COLLISION"
    )
  }

  // 08 section 3: "A same-ID, different-bytes repeat is FAILED OBSERVATION_ID_COLLISION." The ID
  // is a function of the location only, so two values at one location are one ID with different
  // bytes, whatever their normalized values.
  test(
    "one observation ID with two different normalized values is FAILED OBSERVATION_ID_COLLISION"
  ) {
    val s = sourceCopy("col-s")
    tamperAssertions(s)(collidingAssertions(sameValue = false))
    failedWith(runIdentifier("j03-int-collision", Vector(sourceOf(s))), "OBSERVATION_ID_COLLISION")
  }

  test("a collision is reported before maxGroupValues: with a limit of 1 it is still a collision") {
    val s = sourceCopy("col-v")
    tamperAssertions(s)(collidingAssertions(sameValue = true))
    failedWith(
      runIdentifier(
        "j03-int-collision-values",
        Vector(sourceOf(s)),
        testBounds.copy(maxGroupValues = 1)
      ),
      "OBSERVATION_ID_COLLISION"
    )
  }

  test("an identical repeat of one observation is counted IDENTICAL_REPEAT and published once") {
    val s = sourceCopy("rep-s")
    tamperAssertions(s)(ls => ls :+ ls.find(_.contains("\"namespace\":\"doi\"")).get)
    val r = runIdentifier("j03-int-repeat", Vector(sourceOf(s)))
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assertResult(1L)(r.index("IDENTICAL_REPEAT"))
    val obs = observations(r)
    assertResult(obs.size)(obs.map(_.observationId).distinct.size)
    assertResult(
      r.index("OBSERVATIONS_DOI") + r.index("OBSERVATIONS_OPENALEX_WORK") +
        r.index("OBSERVATIONS_ORCID") + r.index("OBSERVATIONS_OPENALEX_AUTHOR")
    )(
      r.index("PUBLISHED_OBSERVATIONS") + r.index("IDENTICAL_REPEAT")
    )
  }

  private def reducer(cls: Class[? <: org.apache.hadoop.mapreduce.Reducer[?, ?, ?, ?]]) =
    seams(customize = (job, j) => if (job == Index) j.setReducerClass(cls))

  test("10 N6: INTEGRITY takes precedence over a bound signal of the same job") {
    val s = sourceCopy("prec-s")
    tamperAssertions(s)(collidingAssertions(sameValue = true))
    val r = runIdentifier(
      "j03-int-precedence",
      Vector(sourceOf(s)),
      seams = reducer(classOf[AdvBoundSignalIndexReducer]),
      reducers = 1
    )
    failedWith(r, "OBSERVATION_ID_COLLISION")
  }

  test("10 N6 control: the planted bound signal alone is BOUND_EXCEEDED") {
    val r = runIdentifier(
      "j03-int-precedence-control",
      Vector(sourceOf(sourceCopy("prec-c"))),
      seams = reducer(classOf[AdvBoundOnlyIndexReducer]),
      reducers = 1
    )
    assertResult(RunOutcome.BoundExceeded, r.describe)(r.outcome)
    assert(!Files.exists(committed(r)))
  }

  test("10 N6: the classifier puts INTEGRITY first in either signal order") {
    val bound = TaskSignal(IdentifierBoundKind.GroupBytes.wire, "x")
    val integrity =
      IntegrityFailure.signal(IntegrityFailure(IntegrityReason.DblpDoiInconsistent, "y"))
    Vector(Vector(bound, integrity), Vector(integrity, bound)).foreach { signals =>
      IdentifierFailureClassifier.classify(signals) match {
        case IdentifierFailureClassifier.Integrity(reason, _) =>
          assertResult(IntegrityReason.DblpDoiInconsistent)(reason)
        case other => fail(s"not INTEGRITY first: $other")
      }
    }
  }

  test("the upstream copies are untouched by every identifier run (I-G7)") {
    val d = dblpCopy("ig7-d")
    val before = treeDigest(d)
    val r = runIdentifier("j03-int-ig7", Vector(dblpOf(d)))
    assertResult(RunOutcome.Succeeded, r.describe)(r.outcome)
    assertResult(before)(treeDigest(d))
  }
}
