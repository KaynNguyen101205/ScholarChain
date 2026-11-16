package scholarchain.spark.collab

import scala.util.Try

import scholarchain.domain.WireValue
import scholarchain.domain.WireValue._

/** The `incompleteWorkPolicy` block of manifest revision `collab-graph-run-manifest-v3-g4`
  * (SP-G4-1), a Spark-local DRAFT. No shared-contract acceptance is claimed (G5 open).
  *
  * REVISION NAME. The literal `collab-graph-run-manifest-v3` was already pinned as an UNKNOWN
  * revision by an existing test (`ResolutionMappingProjectionSpec`, SP-PROJ-2 R2, CR-6 F3), so the
  * new revision is named `collab-graph-run-manifest-v3-g4` and that test stays unchanged.
  *
  * WHEN. The writer publishes v3-g4 exactly when the run's effective policy is
  * G4-RESOLVED-PAIRS-v0. Every FX-COMPLETE-WORK-1 run is published as before: v2 with a projected
  * mapping, v1 otherwise, byte-for-byte unchanged.
  *
  * CONTENT. v3-g4 = v2's fields (the `inputs.mapping.projection` block when, and only when, the
  * mapping is projected) plus the top-level `incompleteWorkPolicy` block: the policy name, status,
  * authority, rule text, handling of every resolution status, the pair-candidate source, the G3
  * limitation, the metric inclusion rules, the counts with their reconciliation, the historical
  * policy statement and the Spark-local evidence representation (table, version, grain, columns,
  * lineage of the bound inputs, verifier).
  *
  * CONTENT PINS (SP-G4-1R, R3): `evidence.lineage` also records `resolutionCompletionSha256` (the
  * SHA-256 of the J11 completion bytes the reader validated) and `dblpExtractCompletionSha256` (the
  * DBLP_EXTRACT upstream `completionSha256` as that completion states it); both are null exactly
  * when `resolutionSnapshot` is (a fixture mapping). The R4 verifier compares them with the
  * re-opened J11 run.
  *
  * COMPATIBILITY (`CollabOutputs.readVerified`): v0, v1 and v2 are read under their rules, which
  * SP-G4-1R (R4) tightened only against G4 relabels (`scope.incompleteWorkRule`, where present, a
  * fixture-rule value; no `edge-evidence` or `mention-pair-candidates` output); an
  * `incompleteWorkPolicy` key under any revision other than v3-g4 is malformed; v3-g4 needs the
  * block and passes `manifestProblem`, the v1 mapping-content rule, and, when present, the v2
  * projection rule, and (R5) its table-confirmable counts must equal the verified tables.
  * `inspectMappingContent` reads v3-g4 as v1. No v3-g4 manifest has been accepted or used by a
  * cohort; the content-pin keys were added to this DRAFT revision before any such use.
  */
object G4Manifest {

  val BlockKey: String = "incompleteWorkPolicy"

  val CountKeys: Vector[String] = Vector(
    "mentionPairCandidates",
    "pairsOnExcludedWorks",
    "pairsExcludedUnresolvedEndpoint",
    "pairsExcludedCanonicalSelfPair",
    "pairsKept",
    "workContributions",
    "consolidatedDuplicateMentionPairs",
    "worksComplete",
    "worksIncomplete",
    "edgeEvidenceRows"
  )

  private def countsOf(r: CollabResult): Vector[(String, Long)] = {
    import IncompleteWorkPolicy._
    def c(name: String): Long = r.count(name)
    Vector(
      "mentionPairCandidates" -> c("g4.mentionPairs.candidates"),
      "pairsOnExcludedWorks" -> c("g4.mentionPairs." + PairOnExcludedWork),
      "pairsExcludedUnresolvedEndpoint" -> c("g4.mentionPairs." + PairUnresolvedEndpoint),
      "pairsExcludedCanonicalSelfPair" -> c("g4.mentionPairs." + PairCanonicalSelfPair),
      "pairsKept" -> c("g4.mentionPairs." + PairKept),
      "workContributions" -> c("g4.workContributions"),
      "consolidatedDuplicateMentionPairs" ->
        c("g4.workContributions.consolidatedDuplicateMentionPairs"),
      "worksComplete" -> c("g4.works.complete"),
      "worksIncomplete" -> c("g4.works.incomplete"),
      "edgeEvidenceRows" -> c("g4.edgeEvidence.rows")
    ) ++ NonAcceptedStatuses.map(st =>
      ("pairsExcludedUnresolvedEndpointWithEndpointStatus" + st) ->
        c("g4.mentionPairs." + PairUnresolvedEndpoint + ".endpointStatus." + st)
    )
  }

  /** The reconciliation of the counts; every check must hold. */
  def reconciliation(c: Map[String, Long]): Vector[(String, Boolean)] = Vector(
    "mentionPairCandidates = pairsOnExcludedWorks + pairsExcludedUnresolvedEndpoint + " +
      "pairsExcludedCanonicalSelfPair + pairsKept" ->
      (c("mentionPairCandidates") == c("pairsOnExcludedWorks") +
        c("pairsExcludedUnresolvedEndpoint") + c("pairsExcludedCanonicalSelfPair") +
        c("pairsKept")),
    "pairsKept = workContributions + consolidatedDuplicateMentionPairs" ->
      (c("pairsKept") == c("workContributions") + c("consolidatedDuplicateMentionPairs"))
  )

  private def opt(s: Option[String]): WireValue = s.map(WString).getOrElse(WNull)
  private def num(n: Long): WireValue = WNumber(n.toString)

  /** `sha256:` and 64 lowercase hex. */
  def isSha256(s: String): Boolean =
    s.length == 71 && s.startsWith("sha256:") &&
      s.drop(7).forall(c => (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))

  def lineageBlock(l: EvidenceLineage): WireValue =
    WObject(
      Vector(
        "graphRunId" -> WString(l.graphRunId),
        "exportRunId" -> opt(l.exportRunId),
        "exportManifestSha256" -> opt(l.exportManifestSha256),
        "dblpExtractRunId" -> WString(l.dblpExtractRunId),
        "dblpExtractSnapshot" -> WString(l.dblpExtractSnapshot),
        "resolutionRunId" -> WString(l.resolutionRunId),
        "resolutionSnapshot" -> opt(l.resolutionSnapshot),
        "resolutionPolicySha256" -> opt(l.resolutionPolicySha256),
        "projectionRule" -> opt(l.projectionRule),
        "resolutionCompletionSha256" -> opt(l.resolutionCompletionSha256),
        "dblpExtractCompletionSha256" -> opt(l.dblpExtractCompletionSha256)
      )
    )

  /** The block for a G4 result. */
  def block(r: CollabResult): WireValue = {
    import IncompleteWorkPolicy._
    val counts = countsOf(r)
    val recon = reconciliation(counts.toMap)
    WObject(
      Vector(
        "policy" -> WString(r.policy),
        "policyStatus" -> WString(G4Status),
        "authority" -> WString(G4Authority),
        "selection" -> WString(
          "EXPLICIT: CollabConfig.incompleteWorkPolicy / --incomplete-work-policy; never the " +
            "fixture-rule authorization flag"
        ),
        "ruleText" -> WString(G4RuleText),
        "statusHandling" -> WArray(G4StatusHandling.map { case (st, h) =>
          WObject(Vector("status" -> WString(st), "handling" -> WString(h)))
        }),
        "pairCandidateSource" -> WString(PairCandidateSource),
        "workScope" -> WObject(
          Vector(
            "workIdentity" -> WString(CollabModel.WorkCanonicalizer),
            "workLinkV1Applied" -> WBool(false),
            "crossSourceWorkDeduplication" -> WBool(false),
            "limitation" -> WString(G3Limitation)
          )
        ),
        "metricInclusion" -> WArray(G4MetricInclusion.map(WString)),
        "historicalPolicy" -> WString(
          FixtureCompleteWork1 + " is unchanged and separate: the default for SYNTHETIC or " +
            "fixture-authorized runs only, with its refusal of real input"
        ),
        "counts" -> WObject(counts.map { case (k, v) => k -> num(v) }),
        "reconciliation" -> WArray(recon.map { case (n, ok) =>
          WObject(Vector("check" -> WString(n), "passed" -> WBool(ok)))
        }),
        "evidence" -> WObject(
          Vector(
            "table" -> WString(EvidenceTable),
            "candidateTable" -> WString(CandidateTable),
            "version" -> WString(EvidenceVersion),
            "status" -> WString(
              "Spark-local DRAFT representation (SP-G4-1); not a shared contract"
            ),
            "grain" -> WString(EvidenceGrain),
            "j08PairIdentity" -> WString(
              "(lineage.exportRunId, workId, mentionIdA, mentionIdB) in the J09 export's pairs " +
                "table; J08 pairs carry no ID of their own and none is invented"
            ),
            "columns" -> WArray(EvidenceColumns.map { case (n, d) =>
              WObject(Vector("name" -> WString(n), "meaning" -> WString(d)))
            }),
            "lineage" -> r.lineage.map(lineageBlock).getOrElse(WNull),
            "verifier" -> WString(
              "scholarchain.spark.collab.CollabEdgeEvidenceVerifier (R4): re-opens the bound J09 " +
                "export and J11 run and verifies every exported edge"
            )
          )
        )
      )
    )
  }

  /** The writer's rule for a G4 result (checked before anything is written). */
  def publishingProblem(r: CollabResult): Option[String] =
    if (!r.isG4) None
    else if (r.lineage.isEmpty) Some("a G4 result records no evidence lineage")
    else if (r.lineage.get.graphRunId != r.config.graphRunId)
      Some("the evidence lineage names another graph run " + r.lineage.get.graphRunId)
    else {
      val names = r.tables.map(_.name).toSet
      val missing = Vector(IncompleteWorkPolicy.EvidenceTable, IncompleteWorkPolicy.CandidateTable)
        .filterNot(names.contains)
      if (missing.nonEmpty) Some("a G4 result lacks the tables " + missing.mkString(", "))
      else {
        val failed = Try(reconciliation(countsOf(r).toMap)).toOption
        failed match {
          case None                         => Some("a G4 result lacks its g4.* counts")
          case Some(rc) if !rc.forall(_._2) =>
            Some("the G4 counts do not reconcile: " + rc.filterNot(_._2).map(_._1).mkString("; "))
          case _ => None
        }
      }
    }

  /** The v3-g4 rule `readVerified` applies to a manifest. Left is the problem. LIMITS: internal
    * consistency only (the manifest is unsigned); nothing here reopens an input: that is the R4
    * verifier's job.
    */
  def manifestProblem(manifest: Map[String, WireValue]): Option[String] = {
    def obj(v: Option[WireValue], what: String): Either[String, Map[String, WireValue]] =
      v match {
        case Some(WObject(f)) => Right(f.toMap)
        case _                => Left("v3-g4 manifest: " + what + " is not an object")
      }
    def str(m: Map[String, WireValue], k: String, what: String): Either[String, String] =
      m.get(k) match {
        case Some(WString(s)) => Right(s)
        case _                => Left("v3-g4 manifest: " + what + "." + k + " is not a string")
      }
    def optStr(m: Map[String, WireValue], k: String, what: String): Either[String, Option[String]] =
      m.get(k) match {
        case Some(WString(s)) => Right(Some(s))
        case Some(WNull)      => Right(None)
        case _ => Left("v3-g4 manifest: " + what + "." + k + " is not a string or null")
      }
    def long(v: Option[WireValue], what: String): Either[String, Long] =
      v match {
        case Some(WNumber(t)) if t.nonEmpty && t.forall(_.isDigit) =>
          Try(t.toLong).toOption.toRight("v3-g4 manifest: " + what + " is out of range")
        case _ => Left("v3-g4 manifest: " + what + " is not a non-negative integer")
      }
    def check(ok: Boolean, problem: => String): Either[String, Unit] =
      if (ok) Right(()) else Left("v3-g4 manifest: " + problem)
    val result = for {
      b <- obj(manifest.get(BlockKey), BlockKey)
      policy <- str(b, "policy", BlockKey)
      _ <- check(
        policy == IncompleteWorkPolicy.G4ResolvedPairs,
        "unknown incomplete-work policy " + policy
      )
      scope <- obj(manifest.get("scope"), "scope")
      rule <- str(scope, "incompleteWorkRule", "scope")
      _ <- check(rule == policy, "scope.incompleteWorkRule " + rule + " is not " + policy)
      ws <- obj(b.get("workScope"), BlockKey + ".workScope")
      _ <- check(
        ws.get("workLinkV1Applied").contains(WBool(false)) &&
          ws.get("crossSourceWorkDeduplication").contains(WBool(false)),
        "workScope must record that work-link-v1 and cross-source deduplication are not applied"
      )
      cBlock <- obj(b.get("counts"), BlockKey + ".counts")
      c <- cBlock.toVector.foldLeft[Either[String, Map[String, Long]]](Right(Map.empty)) {
        case (acc, (k, v)) => acc.flatMap(r => long(Some(v), "counts." + k).map(n => r + (k -> n)))
      }
      _ <- check(CountKeys.forall(c.contains), "counts needs " + CountKeys.mkString(", "))
      _ <- check(
        reconciliation(c).forall(_._2),
        "counts do not reconcile: " + reconciliation(c).filterNot(_._2).map(_._1).mkString("; ")
      )
      recon <- b.get("reconciliation") match {
        case Some(WArray(items)) => Right(items)
        case _                   => Left("v3-g4 manifest: reconciliation is not an array")
      }
      _ <- check(
        recon.nonEmpty && recon.forall {
          case WObject(f) => f.toMap.get("passed").contains(WBool(true))
          case _          => false
        },
        "a reconciliation check did not pass"
      )
      ev <- obj(b.get("evidence"), BlockKey + ".evidence")
      table <- str(ev, "table", "evidence")
      version <- str(ev, "version", "evidence")
      _ <- check(
        table == IncompleteWorkPolicy.EvidenceTable &&
          version == IncompleteWorkPolicy.EvidenceVersion,
        "evidence must be " + IncompleteWorkPolicy.EvidenceTable + " " +
          IncompleteWorkPolicy.EvidenceVersion
      )
      outputs <- manifest.get("outputs") match {
        case Some(WArray(items)) =>
          Right(items.collect { case WObject(f) => f.toMap })
        case _ => Left("v3-g4 manifest: outputs is not an array")
      }
      _ <- check(
        outputs.exists(o =>
          o.get("table").contains(WString(IncompleteWorkPolicy.EvidenceTable)) &&
            o.get("partitionColumn").contains(WString("window"))
        ) && outputs.exists(o =>
          o.get("table").contains(WString(IncompleteWorkPolicy.CandidateTable))
        ),
        "outputs must declare " + IncompleteWorkPolicy.EvidenceTable + " (by window) and " +
          IncompleteWorkPolicy.CandidateTable
      )
      lin <- obj(ev.get("lineage"), "evidence.lineage")
      inputs <- obj(manifest.get("inputs"), "inputs")
      mapping <- obj(inputs.get("mapping"), "inputs.mapping")
      graphRunId <- str(manifest, "graphRunId", "manifest")
      lGraph <- str(lin, "graphRunId", "lineage")
      lExport <- optStr(lin, "exportRunId", "lineage")
      lSha <- optStr(lin, "exportManifestSha256", "lineage")
      lDblp <- str(lin, "dblpExtractRunId", "lineage")
      lDblpSnap <- str(lin, "dblpExtractSnapshot", "lineage")
      lRes <- str(lin, "resolutionRunId", "lineage")
      lResSnap <- optStr(lin, "resolutionSnapshot", "lineage")
      lPolicy <- optStr(lin, "resolutionPolicySha256", "lineage")
      lRule <- optStr(lin, "projectionRule", "lineage")
      lCompletion <- optStr(lin, "resolutionCompletionSha256", "lineage")
      lDblpCompletion <- optStr(lin, "dblpExtractCompletionSha256", "lineage")
      _ <- check(
        (lCompletion ++ lDblpCompletion).forall(isSha256),
        "lineage completion SHA-256 values must be sha256: and 64 lowercase hex"
      )
      _ <- check(
        lCompletion.isDefined == lResSnap.isDefined &&
          lDblpCompletion.isDefined == lResSnap.isDefined,
        "lineage completion pins are recorded exactly when the J11 resolutionSnapshot is"
      )
      inExport <- optStr(inputs, "exportRunId", "inputs")
      inSha <- optStr(inputs, "manifestSha256", "inputs")
      inUp <- str(inputs, "upstreamRunId", "inputs")
      inSnap <- str(inputs, "snapshot", "inputs")
      mRun <- str(mapping, "mappingRunId", "inputs.mapping")
      mPolicy <- optStr(mapping, "policySha256", "inputs.mapping")
      mRule = mapping.get("projection") match {
        case Some(WObject(p)) =>
          p.toMap.get("rule") match {
            case Some(WString(r)) => Some(r)
            case _                => None
          }
        case _ => None
      }
      _ <- check(lGraph == graphRunId, "lineage.graphRunId is not the manifest's graphRunId")
      _ <- check(
        lExport == inExport && lSha == inSha,
        "lineage export identity is not inputs.exportRunId / inputs.manifestSha256"
      )
      _ <- check(
        lDblp == inUp && lDblpSnap == inSnap,
        "lineage DBLP_EXTRACT run is not inputs.upstreamRunId / inputs.snapshot"
      )
      _ <- check(
        lRes == mRun && lPolicy == mPolicy,
        "lineage resolution run or policy is not inputs.mapping's"
      )
      _ <- check(lRule == mRule, "lineage projectionRule is not inputs.mapping.projection.rule")
    } yield ()
    result.left.toOption
  }
}
