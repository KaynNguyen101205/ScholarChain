package scholarchain.domain

import scala.util.control.NonFatal

import org.scalatest.funsuite.AnyFunSuite

import ResolutionFixtures._
import scholarchain.domain.WireValue._

/** The shared-model contracts of the resolution run, part 2 (work order 5A-DE-I2; human order 276
  * section 1): `resolution-run-completion-v1` (policy section 7.6, Appendix A.9),
  * `resolution-run-outcome-v1` (modules/hadoop/JOBS.md, J11: 26 members, R1 to R8, key order,
  * repeated names, the `ScholarChain` group prefix, token-form `boundKind` and `innerReason`) and
  * the one outcome rule `ResolutionOutcomeRule`. The vectors were written by the independent
  * generator modules/core/tools/gen_resolution_vectors.py, which checks every expectation against
  * its own validators. Shared test source: core (Scala 3) and core212 (Scala 2.12).
  */
class ResolutionRunSpec extends AnyFunSuite {

  private def someNull[A]: Option[A] = Some(null.asInstanceOf[A])
  private def nullIn[A]: Vector[A] = Vector(null.asInstanceOf[A])

  private def refused[A](label: String)(result: => Either[Vector[ValidationError], A]): Unit = {
    val r =
      try result
      catch { case NonFatal(t) => fail(label + ": the producer threw " + t) }
    assert(r.isLeft, label + ": expected a Left, got " + r)
  }

  private def bytesOf(v: WireValue): Vector[Byte] = unhex(str(v)).toVector

  // ---- document vectors ---------------------------------------------------------------------------

  private def documentVectors[T](file: String, count: Int, codec: WireCodec[T])(
      read: Array[Byte] => Either[Vector[ValidationError], T]
  ): Unit = {
    val vs = items(vectors(file))

    test(file + ": the vectors cover every case the generator wrote") {
      assertResult(count)(vs.size)
      assert(vs.exists(v => bool(member(v, "decodes"))))
      assert(vs.exists(v => !bool(member(v, "decodes"))))
    }

    vs.foreach { v =>
      test(file + " " + str(member(v, "name")) + ": " + str(member(v, "note"))) {
        val bytes = unhex(str(member(v, "hex")))
        val result =
          try read(bytes)
          catch { case NonFatal(t) => fail("the reader threw " + t) }
        assertResult(bool(member(v, "decodes")), "decodes: " + result)(result.isRight)
        result.foreach { value =>
          val canonical = bytesOf(member(v, "canonicalHex"))
          assertResult(canonical)(ResolutionWire.encodeLine(codec, value).toVector)
          assertResult(canonical == bytes.toVector, "a line exactly when canonical")(
            ResolutionWire.decodeLine(codec, bytes).isRight
          )
        }
      }
    }
  }

  documentVectors(
    "resolution-run-completion-vectors",
    59,
    ResolutionRunCompletion
  )(ResolutionRunCompletion.readBytes)

  documentVectors(
    "resolution-run-outcome-vectors",
    104,
    ResolutionRunOutcome
  )(ResolutionRunOutcome.readBytes)

  // ---- resolution-run-completion-v1 -------------------------------------------------------------

  test("RRC: the six artifacts, sorted, each with its codec's schema version") {
    assertResult(ResolutionArtifact.values.map(_.wire))(
      UnsignedUtf8.sorted(ResolutionArtifact.values.map(_.wire))
    )
    assertResult(
      Vector(
        AuthorshipRecord.schemaVersion,
        ResearcherCount.schemaVersion,
        MatchDecisionV2.schemaVersion,
        ResearcherMembership.schemaVersion,
        CanonicalResearcher.schemaVersion,
        ReviewQueueItem.schemaVersion
      )
    )(ResolutionArtifact.values.map(_.schemaVersion))
    assertResult(
      Vector(
        "AUTHORSHIPS",
        "COUNTS",
        "DERIVED_DECISIONS",
        "MEMBERSHIP",
        "RESEARCHERS",
        "REVIEW_ITEMS"
      )
    )(ResolutionArtifact.values.map(_.wire))
    assertResult("resolution-run-completion.json")(ResolutionRunCompletion.FileName)
  }

  test("RRC: the five upstream roles and their labels are those of the count table header") {
    val c = ResolutionRunSamples.completion
    assertResult(ResolutionUpstreamRole.values)(c.upstreams.map(_.role))
    assertResult(
      Vector(
        Vector("blockingPolicyVersion", "featureSetVersion"),
        Vector("policyVersion"),
        Vector("decisionPolicyVersion"),
        Vector("policyVersion"),
        Vector("policyVersion")
      )
    )(ResolutionUpstreamRole.values.map(_.labelMembers))
  }

  test("RRC: counts are read in the signed 64-bit form, and written back unchanged") {
    val max = Long.MaxValue
    val c = ResolutionRunSamples.completion
    val big = ok(
      ResolutionRunCompletion.create(
        c.runId,
        c.snapshot,
        c.policyVersion,
        c.policySha256,
        c.evidenceClass,
        c.producer,
        Some(max),
        c.jobs,
        c.upstreams,
        c.artifacts.map(a =>
          if (a.records == 0L) a
          else a.copy(records = max, files = a.files.map(_.copy(bytes = max)))
        )
      )
    )
    val text = ResolutionRunCompletion.write(big)
    assert(text.contains("\"decisionGateByteBound\":9223372036854775807"))
    assert(text.contains("\"records\":9223372036854775807"))
    assert(text.contains("\"bytes\":9223372036854775807"))
    assertResult(big)(ok(ResolutionRunCompletion.readBytes(Utf8.encode(text))))
  }

  test("RRC producer: a Left, never a throw, for every null, Some(null) and broken rule") {
    val c = ResolutionRunSamples.completion
    def build(
        bound: Option[Long] = c.decisionGateByteBound,
        jobs: Vector[DcJob] = c.jobs,
        upstreams: Vector[RrcUpstream] = c.upstreams,
        artifacts: Vector[RrcArtifact] = c.artifacts,
        runId: RunId = c.runId,
        snapshot: String = c.snapshot,
        policyVersion: String = c.policyVersion,
        policySha: String = c.policySha256,
        evidence: String = c.evidenceClass,
        producer: String = c.producer
    ) =
      ResolutionRunCompletion.create(
        runId,
        snapshot,
        policyVersion,
        policySha,
        evidence,
        producer,
        bound,
        jobs,
        upstreams,
        artifacts
      )
    assertResult(c)(ok(build()))
    assertResult(None)(ok(build(bound = None)).decisionGateByteBound)
    val u = c.upstreams
    val a = c.artifacts
    val f = a.head.files.head
    refused("bound null")(build(bound = null))
    refused("bound Some(null)")(build(bound = someNull[Long]))
    refused("bound negative")(build(bound = Some(-1L)))
    refused("runId null")(build(runId = null))
    refused("snapshot null")(build(snapshot = null))
    refused("policyVersion null")(build(policyVersion = null))
    refused("policySha null")(build(policySha = null))
    refused("evidence null")(build(evidence = null))
    refused("producer null")(build(producer = null))
    refused("jobs null")(build(jobs = null))
    refused("jobs null element")(build(jobs = nullIn[DcJob]))
    refused("jobs null name")(build(jobs = Vector(DcJob(null, c.jobs.head.completionSha256))))
    refused("upstreams null")(build(upstreams = null))
    refused("upstreams null element")(build(upstreams = nullIn[RrcUpstream] ++ u.tail))
    refused("upstream null role")(build(upstreams = u.updated(0, u(0).copy(role = null))))
    refused("upstream null runId")(build(upstreams = u.updated(0, u(0).copy(runId = null))))
    refused("upstream null runDir")(build(upstreams = u.updated(0, u(0).copy(runDir = null))))
    refused("upstream null labels")(build(upstreams = u.updated(0, u(0).copy(labels = null))))
    refused("upstream null label")(
      build(upstreams = u.updated(0, u(0).copy(labels = nullIn[String] ++ u(0).labels.tail)))
    )
    refused("upstream one label short")(
      build(upstreams = u.updated(0, u(0).copy(labels = u(0).labels.take(1))))
    )
    refused("upstream extra label")(
      build(upstreams = u.updated(2, u(2).copy(labels = u(2).labels :+ "x-v1")))
    )
    refused("artifacts null")(build(artifacts = null))
    refused("artifacts null element")(build(artifacts = nullIn[RrcArtifact] ++ a.tail))
    refused("artifact null token")(build(artifacts = a.updated(0, a(0).copy(artifact = null))))
    refused("artifact null schema")(
      build(artifacts = a.updated(0, a(0).copy(schemaVersion = null)))
    )
    refused("artifact null files")(build(artifacts = a.updated(0, a(0).copy(files = null))))
    refused("artifact null file")(build(artifacts = a.updated(0, a(0).copy(files = nullIn))))
    refused("file null path")(
      build(artifacts = a.updated(0, a(0).copy(files = Vector(f.copy(path = null)))))
    )
    refused("file null sha")(
      build(artifacts = a.updated(0, a(0).copy(files = Vector(f.copy(sha256 = null)))))
    )
    refused("file negative bytes")(
      build(artifacts = a.updated(0, a(0).copy(files = Vector(f.copy(bytes = -1L)))))
    )
    refused("records negative")(build(artifacts = a.updated(5, a(5).copy(records = -1L))))
    refused("the decision completion's producer")(build(producer = "MatchDecisionJob"))
  }

  test("RRC: jobs keeps run order and the shape is DcJob's") {
    val c = ResolutionRunSamples.completion
    val jobs = Vector(
      DcJob("ZetaJob", IdHash.textHash("z")),
      DcJob("ResearcherResolutionJob", IdHash.textHash("r"))
    )
    val two = ok(
      ResolutionRunCompletion.create(
        c.runId,
        c.snapshot,
        c.policyVersion,
        c.policySha256,
        c.evidenceClass,
        c.producer,
        c.decisionGateByteBound,
        jobs,
        c.upstreams,
        c.artifacts
      )
    )
    assertResult(jobs)(ok(ResolutionRunCompletion.read(ResolutionRunCompletion.write(two))).jobs)
  }

  // ---- resolution-run-outcome-v1 ----------------------------------------------------------------

  test("outcome: 26 members, in the order of the JOBS.md table") {
    assertResult(26)(ResolutionRunOutcome.Members.size)
    assertResult(ResolutionRunOutcome.Members)(
      Fixtures.parse(ResolutionRunOutcome.write(ResolutionRunSamples.succeeded)) match {
        case WObject(fields) => fields.map(_._1)
        case other           => fail("not an object: " + other)
      }
    )
    assertResult("run-outcome.json")(ResolutionRunOutcome.FileName)
    assertResult(Vector(0L, 3L, 4L, 5L, 6L))(ResolutionOutcomeKind.values.map(_.exitCode))
  }

  test("outcome encoder: counters built in any order write the same bytes, in UTF-8 order") {
    import ResolutionRunSamples._
    val forward = ok(succeededArgs.create)
    val reversed = ok(
      succeededArgs
        .copy(jobs =
          Vector(
            job(
              scala.collection.immutable.ListMap(
                "ScholarChainResolution" -> scala.collection.immutable.ListMap(
                  "MINTED_RESEARCHERS" -> 1L
                ),
                "ScholarChainIngest" -> scala.collection.immutable.ListMap(
                  "REJECTED" -> 0L,
                  "INPUT" -> 6L,
                  "ACCEPTED" -> 6L
                )
              )
            )
          )
        )
        .create
    )
    assertResult(golden("resolution-run-outcome-succeeded"))(ResolutionRunOutcome.write(forward))
    assertResult(ResolutionRunOutcome.write(forward))(ResolutionRunOutcome.write(reversed))
    val g1 = "ScholarChainＡ"
    val g2 = "ScholarChain😀"
    assert(g2.compareTo(g1) < 0, "UTF-16 order puts U+1F600 first")
    val nonAscii = ok(
      succeededArgs
        .copy(jobs =
          Vector(
            ResolutionOutcomeJob(
              "ResearcherResolutionJob",
              "j1",
              "SUCCEEDED",
              scala.collection.immutable.ListMap(
                g2 -> scala.collection.immutable.ListMap("X😀" -> 1L, "XＡ" -> 2L),
                g1 -> scala.collection.immutable.ListMap("B" -> 3L, "A" -> 4L)
              )
            )
          )
        )
        .create
    )
    val v = items(vectors("resolution-run-outcome-vectors"))
      .find(x => str(member(x, "name")) == "outcome-counters-non-ascii")
      .get
    assertResult(bytesOf(member(v, "canonicalHex")))(
      ResolutionWire.encodeLine(ResolutionRunOutcome, nonAscii).toVector
    )
    val text = ResolutionRunOutcome.write(nonAscii)
    assert(text.indexOf(g1) < text.indexOf(g2))
    assert(text.indexOf("XＡ") < text.indexOf("X😀"))
  }

  test("outcome producer: R1 to R8 are checked on encode as on decode") {
    import ResolutionRunSamples._
    import ResolutionCompletionState._
    val sha = Some(IdHash.textHash("s"))
    val x10 = failedX10Args
    val cases: Vector[(String, OutcomeArgs)] = Vector(
      "R1" -> succeededArgs.copy(exitCode = 3L),
      "R1 failed" -> x10.copy(exitCode = 4L),
      "R2 reason" -> succeededArgs.copy(failureReason = Some("JOB_FAILED")),
      "R2 no reason" -> x10
        .copy(failureReason = None, policyRefusals = Vector.empty, failedInvariants = Vector.empty),
      "R2 inner" -> succeededArgs.copy(innerReason = Some("WRONG_HASH")),
      "R2 unpublished" -> succeededArgs.copy(resolutionPublished = false),
      "R2 staged" -> succeededArgs.copy(resolutionRunCompletion = StagedNotCommitted),
      "R3" -> x10.copy(
        failureReason = Some("JOB_FAILED"),
        policyRefusals = Vector.empty,
        failedInvariants = Vector.empty,
        resolutionRunCompletion = Committed,
        resolutionRunCompletionSha256 = sha,
        resolutionPublished = true
      ),
      "R4 missing" -> boundRevokedArgs.copy(boundKind = None),
      "R4 extra" -> x10.copy(boundKind = Some("MAX_WORK_DIR_BYTES")),
      "R5 empty" -> x10.copy(policyRefusals = Vector.empty, failedInvariants = Vector.empty),
      "R5 other reason" -> x10.copy(failureReason = Some("JOB_FAILED")),
      "R5 staged" -> x10
        .copy(resolutionRunCompletion = StagedNotCommitted, resolutionRunCompletionSha256 = sha),
      "R6 X-10 empty" -> x10.copy(failedInvariants = Vector.empty),
      "R6 X-15 no count" -> x10
        .copy(policyRefusals = Vector("X-15"), failedInvariants = Vector.empty),
      "R6 count on X-10" -> x10.copy(unrepresentableResearchers = Some(1L)),
      "R6 zero" -> x10.copy(
        policyRefusals = Vector("X-15"),
        failedInvariants = Vector.empty,
        unrepresentableResearchers = Some(0L)
      ),
      "R7 revoked" -> boundRevokedArgs.copy(resolutionPublished = true),
      "R7 revocation failed" -> x10.copy(
        failureReason = Some("RESOLUTION_CHECK_REFUSED"),
        policyRefusals = Vector.empty,
        failedInvariants = Vector.empty,
        resolutionRunCompletion = RevocationFailed,
        resolutionRunCompletionSha256 = sha
      ),
      "R8 not staged" -> x10.copy(resolutionRunCompletionSha256 = sha),
      "R8 staged" -> x10.copy(
        failureReason = Some("UPSTREAM_CHANGED"),
        policyRefusals = Vector.empty,
        failedInvariants = Vector.empty,
        resolutionRunCompletion = StagedNotCommitted
      ),
      "refusals" -> x10.copy(policyRefusals = Vector("X-9")),
      "invariants order" -> x10.copy(failedInvariants = Vector("T-14", "T-3")),
      "invariants range" -> x10.copy(failedInvariants = Vector("T-15")),
      "kill repeated" -> succeededArgs.copy(killStates =
        Vector(ResolutionKillState.KillRequested, ResolutionKillState.KillRequested)
      ),
      "detail long" -> succeededArgs.copy(detail = "d" * 1025),
      "detail control" -> succeededArgs.copy(detail = "a\tb"),
      "instant" -> succeededArgs.copy(endedAt = "2026-11-09T10:00:01.5Z"),
      "evidence" -> succeededArgs.copy(evidenceClass = "REAL_SAMPLE"),
      "negative count" -> succeededArgs.copy(overshootBytes = -1L),
      "group prefix" -> succeededArgs.copy(jobs = Vector(job(Map("Other" -> Map("A" -> 1L))))),
      "counter negative" -> succeededArgs.copy(jobs =
        Vector(job(Map("ScholarChainX" -> Map("A" -> -1L))))
      ),
      "job name" -> succeededArgs.copy(jobs = Vector(job().copy(job = "lower"))),
      "inner not token" -> x10.copy(innerReason = Some("A B")),
      "bound not token" -> boundRevokedArgs.copy(boundKind = Some("A B"))
    )
    cases.foreach { case (label, args) => refused(label)(args.create) }
    Vector(succeededArgs, failedX10Args, boundRevokedArgs).foreach(a => ok(a.create))
  }

  test("outcome producer: STAGED_NOT_COMMITTED with resolutionPublished true is built (Q-1 (a))") {
    import ResolutionRunSamples._
    import ResolutionCompletionState._
    val staged = failedX10Args.copy(
      failureReason = Some("UPSTREAM_CHANGED"),
      innerReason = Some("DECISION_RUN_CHANGED"),
      policyRefusals = Vector.empty,
      failedInvariants = Vector.empty,
      resolutionRunCompletion = StagedNotCommitted,
      resolutionRunCompletionSha256 = Some(IdHash.textHash("s"))
    )
    Vector(true, false).foreach { published =>
      val o = ok(staged.copy(resolutionPublished = published).create)
      assert(o.resolutionPublished == published)
      assertResult(Right(o))(
        ResolutionRunOutcome.readBytes(ResolutionWire.encodeLine(ResolutionRunOutcome, o))
      )
    }
  }

  test("outcome producer: a Left, never a throw, for every null and Some(null)") {
    import ResolutionRunSamples._
    val s = succeededArgs
    val x10 = failedX10Args
    val cases: Vector[(String, OutcomeArgs)] = Vector(
      "runId" -> s.copy(runId = null),
      "snapshot" -> s.copy(snapshot = null),
      "evidence" -> s.copy(evidenceClass = null),
      "outcome" -> s.copy(outcome = null),
      "detail" -> s.copy(detail = null),
      "failureReason null" -> s.copy(failureReason = null),
      "failureReason Some(null)" -> x10.copy(failureReason = someNull[String]),
      "innerReason Some(null)" -> s.copy(innerReason = someNull[String]),
      "boundKind Some(null)" -> s.copy(boundKind = someNull[String]),
      "unrepresentable Some(null)" -> s.copy(unrepresentableResearchers = someNull[Long]),
      "completion sha Some(null)" -> s.copy(resolutionRunCompletionSha256 = someNull[String]),
      "policyRefusals null" -> s.copy(policyRefusals = null),
      "policyRefusals null element" -> x10.copy(policyRefusals = nullIn[String]),
      "failedInvariants null element" -> x10.copy(failedInvariants = nullIn[String]),
      "killStates null element" -> s.copy(killStates = nullIn[ResolutionKillState]),
      "jobs null" -> s.copy(jobs = null),
      "jobs null element" -> s.copy(jobs = nullIn[ResolutionOutcomeJob]),
      "job null id" -> s.copy(jobs = Vector(job().copy(jobId = null))),
      "job null counters" -> s.copy(jobs = Vector(job(null))),
      "job null group" -> s.copy(jobs = Vector(job(Map("ScholarChainX" -> null)))),
      "job null group name" -> s.copy(jobs = Vector(job(Map((null: String) -> Map("A" -> 1L))))),
      "job null counter name" -> s.copy(jobs =
        Vector(job(Map("ScholarChainX" -> Map((null: String) -> 1L))))
      ),
      "job null count" -> s.copy(jobs =
        Vector(
          job(
            Map(
              "ScholarChainX" -> Map("A" -> null.asInstanceOf[Any]).asInstanceOf[Map[String, Long]]
            )
          )
        )
      ),
      "job lone surrogate group" -> s.copy(jobs =
        Vector(
          job(
            Map("ScholarChain\uD800" -> Map("A" -> 1L), "ScholarChainB" -> Map.empty[String, Long])
          )
        )
      ),
      "job lone surrogate counter" -> s.copy(jobs =
        Vector(job(Map("ScholarChainX" -> Map("\uDC00" -> 1L, "B" -> 2L))))
      ),
      "policySha" -> s.copy(policySha256 = null),
      "state" -> s.copy(resolutionRunCompletion = null),
      "startedAt" -> s.copy(startedAt = null)
    )
    cases.foreach { case (label, args) => refused(label)(args.create) }
  }

  // ---- the outcome rule ---------------------------------------------------------------------------

  private val ruleVectors = items(vectors("resolution-run-outcome-rule-vectors"))

  test("rule vectors: every case the generator wrote") {
    assertResult(9)(ruleVectors.size)
  }

  ruleVectors.foreach { v =>
    test("outcome rule " + str(member(v, "name")) + ": " + str(member(v, "note"))) {
      val o = ok(ResolutionRunOutcome.readBytes(unhex(str(member(v, "hex")))))
      val run = str(member(v, "runId"))
      val snap = str(member(v, "snapshot"))
      val expected = str(member(v, "result"))
      val got = ResolutionOutcomeRule.check(o, ok(RunId.parse(run)), snap)
      assertResult(expected)(got.map(_.wire).getOrElse("ACCEPTED"))
      assertResult(got)(ResolutionOutcomeRule.check(o, run, snap))
      assertResult(got.isEmpty)(ResolutionOutcomeRule.accepts(o, ok(RunId.parse(run)), snap))
    }
  }

  test("outcome rule: the five refusals in the JOBS.md order, and totality") {
    import ResolutionOutcomeRefusal._
    assertResult(
      Vector(
        "OUTCOME_WRONG_RUN",
        "OUTCOME_WRONG_SNAPSHOT",
        "OUTCOME_NOT_SUCCEEDED",
        "OUTCOME_NOT_COMMITTED",
        "OUTCOME_NOT_PUBLISHED"
      )
    )(values.map(_.wire))
    val o = ResolutionRunSamples.succeeded
    val snap = ResolutionRunSamples.Snapshot
    assertResult(None)(ResolutionOutcomeRule.check(o, Rid, snap))
    assertResult(Some(WrongRun))(ResolutionOutcomeRule.check(null, Rid, snap))
    assertResult(Some(WrongRun))(ResolutionOutcomeRule.check(o, null: RunId, snap))
    assertResult(Some(WrongRun))(ResolutionOutcomeRule.check(o, null: String, snap))
    assertResult(Some(WrongSnapshot))(ResolutionOutcomeRule.check(o, Rid, null))
    assertResult(Some(WrongRun))(ResolutionOutcomeRule.check(o, DecisionRun, "x"))
  }

  test("outcome rule: on every decoded outcome vector, steps 4 and 5 follow from step 3 (R2)") {
    items(vectors("resolution-run-outcome-vectors")).foreach { v =>
      ResolutionRunOutcome.readBytes(unhex(str(member(v, "hex")))).foreach { o =>
        val r = ResolutionOutcomeRule.check(o, o.runId, o.snapshot)
        assert(
          r.isEmpty || r.contains(ResolutionOutcomeRefusal.NotSucceeded),
          str(member(v, "name")) + ": " + r
        )
        assertResult(o.outcome == ResolutionOutcomeKind.Succeeded)(r.isEmpty)
      }
    }
  }
}
