package scholarchain.spark.collab

/** The incomplete-work policies a graph run can apply, and how one is selected (phase-06
  * integration-02, SP-G4-1). Scala 2.12, `core212` only.
  *
  * TWO POLICIES, never mixed in one run:
  *   - `FX-COMPLETE-WORK-1` (`CollabModel.IncompleteWorkRule`), the HISTORICAL fixture rule of
  *     local-prep-01 record 21, unchanged: a work with any integrity-rejected mention row, any
  *     non-ACCEPTED mention or no author mention is excluded entirely. It is the run's policy when
  *     none is selected, and a RESOLUTION mapping or real input under it is still refused with
  *     FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED unless the narrow-test authorization
  *     `--authorize-fixture-rule-on-real-input` is given (record 22). Nothing about it changed.
  *   - `G4-RESOLVED-PAIRS-v0` (`G4ResolvedPairs`), the owner's real-input rule (integration-02
  *     record 00 section 2), implemented here as an explicitly selected, versioned, Spark-local
  *     DRAFT policy. It is applied only when selected by name (`CollabConfig.incompleteWorkPolicy`,
  *     CLI `--incomplete-work-policy G4-RESOLVED-PAIRS-v0`). It is never selected by the fixture
  *     authorization flag, and the flag together with it is INVALID_CONFIG.
  *
  * NO SILENT DEFAULT FOR REAL INPUT: with no policy selected, a RESOLUTION mapping or real input
  * gets the historical fixture rule and therefore its unchanged refusal. G4 never becomes a
  * default.
  *
  * STATUS: owner-authorized for this local integration (record 00); not a policy published by
  * entity-resolution-engineer under modules/entity-resolution/policy, not a shared contract, and
  * its acceptance is the owner's decision after review.
  */
object IncompleteWorkPolicy {

  val FixtureCompleteWork1: String = CollabModel.IncompleteWorkRule

  val G4ResolvedPairs: String = "G4-RESOLVED-PAIRS-v0"

  /** Every policy name a run accepts. */
  val Known: Vector[String] = Vector(FixtureCompleteWork1, G4ResolvedPairs)

  val G4Status: String =
    "OWNER_AUTHORIZED_LOCAL_DRAFT (phase-06 integration-02 record 00 section 2, SP-G4-1); " +
      "Spark-local; NOT a policy published by entity-resolution-engineer; NOT a shared contract; " +
      "acceptance PENDING (owner)"

  val G4Authority: String =
    "docs/agent-runs/phase-06/integration-02/00-order.txt section 2 (owner order, 2026-11-14)"

  // ---- per-work exclusion reasons under G4 (identity status never excludes a work) ---------------

  /** G4 keeps FX R1 unchanged: a work with >= 1 integrity-rejected mention row is excluded. */
  val ExclusionIntegrityMention: String = CollabModel.ExclusionIntegrity

  /** G4 only: a work with >= 1 integrity-rejected J08 pair row (SELF_PAIR, DANGLING_MENTION,
    * YEAR_MISMATCH) is excluded entirely: malformed source data is never repaired.
    */
  val ExclusionIntegrityPair: String = "INCOMPLETE_INTEGRITY_REJECTED_PAIR"

  /** G4 keeps FX R3 unchanged. */
  val ExclusionNoMentions: String = CollabModel.ExclusionNoMentions

  val G4ExclusionReasons: Vector[String] =
    Vector(ExclusionIntegrityMention, ExclusionIntegrityPair, ExclusionNoMentions)

  // ---- per-work resolution coverage -------------------------------------------------------------

  val CoverageComplete: String = "COMPLETE"
  val CoverageResolvedSubset: String = "RESOLVED_SUBSET"
  val CoverageNoMentions: String = "NO_MENTIONS"

  // ---- per mention-pair candidate status (exactly one per candidate, in this precedence) ---------

  /** The candidate's work is EXCLUDED (integrity or no mentions). */
  val PairOnExcludedWork: String = "PAIR_ON_EXCLUDED_WORK"

  /** At least one endpoint's mapping is not ACCEPTED (UNRESOLVED, CONFLICT, REJECTED, UNCOVERED).
    */
  val PairUnresolvedEndpoint: String = "PAIR_EXCLUDED_UNRESOLVED_ENDPOINT"

  /** Both endpoints ACCEPTED to the same researcher: a canonical self-pair, dropped. */
  val PairCanonicalSelfPair: String = "PAIR_EXCLUDED_CANONICAL_SELF_PAIR"

  /** Both endpoints ACCEPTED to two different researchers: kept. */
  val PairKept: String = "PAIR_KEPT"

  val PairStatuses: Vector[String] =
    Vector(PairOnExcludedWork, PairUnresolvedEndpoint, PairCanonicalSelfPair, PairKept)

  /** The non-ACCEPTED mapping statuses an endpoint can have. */
  val NonAcceptedStatuses: Vector[String] = CollabModel.Resolutions.filterNot(_ == "ACCEPTED")

  val G4RuleText: String =
    "G4-RESOLVED-PAIRS-v0, per DBLP work (J09 workId, identity-v0): mention-pair candidates are " +
      "the unordered pairs of the work's valid mentions (mentionIdA < mentionIdB), each matched to " +
      "its J08 pair of the J09 export. A candidate is KEPT only when both mentions are ACCEPTED " +
      "mappings to two different researcher IDs, exactly as J11 wrote them (no identity component " +
      "is recomputed). A candidate with a non-ACCEPTED endpoint (UNRESOLVED, CONFLICT, REJECTED or " +
      "UNCOVERED) is excluded as PAIR_EXCLUDED_UNRESOLVED_ENDPOINT; only the pairs involving that " +
      "mention are excluded, the work's other kept pairs stay, and the work is counted incomplete " +
      "(resolutionCoverage RESOLVED_SUBSET). A candidate whose two ACCEPTED mentions name one " +
      "researcher is a canonical self-pair, dropped and counted. Kept candidates of one work that " +
      "name the same canonical pair are consolidated into ONE contribution of that work (counted) " +
      "before aggregation across works; edge weight = number of distinct supporting works. " +
      "Malformed data is not an identity status: a work with an integrity-rejected mention row " +
      "(INCOMPLETE_INTEGRITY_REJECTED_MENTION) or an integrity-rejected J08 pair row " +
      "(INCOMPLETE_INTEGRITY_REJECTED_PAIR) is excluded entirely, a work with no author mention is " +
      "excluded (NO_AUTHOR_MENTIONS), and malformed or conflicting mapping rows still refuse the " +
      "run (MAPPING_ROW_INVALID, MAPPING_CONFLICT, MAPPING_ROW_MISMATCH, " +
      "MAPPING_COVERAGE_MISMATCH); nothing is repaired."

  /** How every resolution status and every malformed-input class is handled under G4. */
  val G4StatusHandling: Vector[(String, String)] = Vector(
    (
      "ACCEPTED",
      "endpoint usable; the mention is a canonical authorship of its researcher on an INCLUDED work"
    ),
    (
      "UNRESOLVED",
      "pairs involving the mention are excluded (PAIR_EXCLUDED_UNRESOLVED_ENDPOINT); the mention " +
        "is kept in mention-evidence and unresolved-mentions; the work stays INCLUDED as " +
        "RESOLVED_SUBSET"
    ),
    ("CONFLICT", "as UNRESOLVED (non-ACCEPTED endpoint); counted under endpoint status CONFLICT"),
    (
      "REJECTED",
      "as UNRESOLVED (non-ACCEPTED mapping decision; not an integrity rejection); counted under " +
        "endpoint status REJECTED"
    ),
    (
      "UNCOVERED",
      "null J11 resolution (policy researcher-resolution-v1 section 6.3, not evaluated): as " +
        "UNRESOLVED; counted under endpoint status UNCOVERED"
    ),
    (
      "INTEGRITY_REJECTED_MENTION_ROW",
      "malformed input, not an identity status: rejected-records, and the whole work EXCLUDED " +
        "(INCOMPLETE_INTEGRITY_REJECTED_MENTION), as under FX R1"
    ),
    (
      "INTEGRITY_REJECTED_J08_PAIR_ROW",
      "malformed input: rejected-records, and the whole work EXCLUDED " +
        "(INCOMPLETE_INTEGRITY_REJECTED_PAIR)"
    ),
    ("NO_AUTHOR_MENTIONS", "work EXCLUDED (NO_AUTHOR_MENTIONS), as under FX R3"),
    (
      "MALFORMED_OR_CONFLICTING_MAPPING_ROW",
      "run refused (MAPPING_ROW_INVALID, MAPPING_CONFLICT, MAPPING_ROW_MISMATCH, " +
        "MAPPING_COVERAGE_MISMATCH); a malformed ACCEPTED row is never repaired"
    )
  )

  val PairCandidateSource: String =
    "derived per work from the work's valid mention rows (self-join on workId, mentionIdA < " +
      "mentionIdB, the J08 PairOrder); each candidate is joined to the J09 export's pairs table " +
      "(the J08 CoauthorPairExpansionJob pairs, normalized to least/greatest mentionId) and carries " +
      "j08PairPresent; the run's invariants require, on every INCLUDED work, every candidate to have " +
      "its J08 pair and every valid J08 pair to be a candidate. J08 pair identity = (J09 exportRunId, " +
      "workId, mentionIdA, mentionIdB); J08 pairs carry no ID of their own."

  val G3Limitation: String =
    "DBLP scope only. Work identity = the J09 export's DBLP workIds (identity-v0). work-link-v1 is " +
      "NOT applied (no accepted version exists) and there is NO cross-source work deduplication; " +
      "duplicate source works are separate works. Gate G3 stays open."

  /** The metric inclusion rules under G4; every team-size measure is a resolved-subset measure. */
  val G4MetricInclusion: Vector[String] = Vector(
    "works P: distinct INCLUDED works (COMPLETE or RESOLVED_SUBSET) on which the researcher has an " +
      "ACCEPTED mention, per window",
    "edges and weight W: kept contributions only; weight = distinct supporting works of the pair",
    "distinct coauthors C: distinct researchers sharing a kept contribution",
    "coauthorSlots T, maxCoauthors M, maxTeamSize and avgCoauthorsPerWork A are RESOLVED-SUBSET " +
      "measures: computed over the distinct ACCEPTED researchers of each work only; they are NEVER " +
      "complete canonical author-team sizes (researcher-metrics.teamSizeBasis = RESOLVED_SUBSET)",
    "researcher-metrics.resolvedSubsetWorks counts the researcher's works in the window with >= 1 " +
      "non-ACCEPTED mention, so a reader can see where team sizes are lower bounds",
    "unresolved mentions are never nodes; they stay in mention-evidence, unresolved-mentions and " +
      "work-inclusion (per-class counts and mention IDs); window-summary.includedResolvedSubsetWorks " +
      "and the run counts g4.* give coverage per window and per run",
    "EXCLUDED works (integrity, no mentions) contribute no node, edge or metric"
  )

  val EvidenceTable: String = "edge-evidence"
  val CandidateTable: String = "mention-pair-candidates"
  val EvidenceVersion: String = "edge-evidence-v0"

  val EvidenceGrain: String =
    "one row per (window, edge, supporting work, contributing kept J08 mention pair); a work whose " +
      "several kept mention pairs map to one canonical pair has one row per such pair and " +
      "workMentionPairCount > 1, and counts once in the edge weight"

  /** The edge-evidence columns and their meaning (also recorded in the v3 manifest). */
  val EvidenceColumns: Vector[(String, String)] = Vector(
    "window" -> "the edge's window id (partition column)",
    "windowStart" -> "closed window start year",
    "windowEnd" -> "closed window end year",
    "edgeId" -> "the coauthor-edges ce1 edge ID this row supports",
    "researcherA" -> "edge endpoint, canonical order (researcherA < researcherB)",
    "researcherB" -> "edge endpoint",
    "workId" -> "the supporting DBLP work (J09 workId, identity-v0)",
    "workYear" -> "the J09 work year",
    "mentionIdA" -> "J08 pair mention A (least mentionId)",
    "mentionIdB" -> "J08 pair mention B (greatest mentionId)",
    "resolutionA" -> "J11 mapping status of mentionIdA (ACCEPTED on every row)",
    "resolutionB" -> "J11 mapping status of mentionIdB (ACCEPTED on every row)",
    "researcherIdA" -> "J11 researcherId of mentionIdA, as J11 wrote it",
    "researcherIdB" -> "J11 researcherId of mentionIdB, as J11 wrote it",
    "j08PairPresent" -> "whether the J09 export's pairs table holds (workId, mentionIdA, mentionIdB)",
    "workMentionPairCount" -> "kept mention pairs of this work consolidated into this contribution",
    "incompleteWorkPolicy" -> "the effective policy (G4-RESOLVED-PAIRS-v0)",
    "edgeEvidenceVersion" -> "edge-evidence-v0",
    "exportRunId" -> "J09 export run (null for FLAT_SYNTHETIC input)",
    "exportManifestSha256" -> "SHA-256 of the J09 graph-export-manifest.json bytes (or null)",
    "dblpExtractRunId" -> "DBLP_EXTRACT run the J09 export and the J11 run are bound to",
    "dblpExtractSnapshot" -> "DBLP_EXTRACT snapshot",
    "resolutionRunId" -> "the mapping's run: the J11 runId for a RESOLUTION mapping",
    "resolutionSnapshot" -> "the J11 run's own (composite) snapshot, null for a fixture mapping",
    "resolutionPolicySha256" -> "the mapping policy SHA-256 (null for a fixture mapping)",
    "projectionRule" -> "dblp-source-projection-v0 when the mapping was projected, else null",
    "graphRunId" -> "the graph producer run"
  )
}

/** The lineage of the bound inputs one graph run consumed; stamped on every edge-evidence row and
  * recorded in the v3 manifest. Each role keeps its own run identity: graph producer run, J09
  * export run, DBLP_EXTRACT run and snapshot, J11 resolution run and composite snapshot.
  *
  * CONTENT PINS (SP-G4-1R, R3), recorded in the v3-g4 manifest's `evidence.lineage` only (not on
  * the evidence rows, whose schema is unchanged): `resolutionCompletionSha256` is the SHA-256 of
  * the J11 `resolution-run-completion.json` bytes `ResolutionReader` read and validated
  * (`ValidatedResolution.completionSha256`); `dblpExtractCompletionSha256` is the DBLP_EXTRACT
  * upstream's `completionSha256` exactly as that J11 completion states it (no upstream run is
  * reopened, so it is a recorded statement, not a verified digest of the DBLP_EXTRACT completion).
  * Both are None for a mapping that is not a `ResolutionMappingSource` (fixture mappings).
  */
final case class EvidenceLineage(
    graphRunId: String,
    exportRunId: Option[String],
    exportManifestSha256: Option[String],
    dblpExtractRunId: String,
    dblpExtractSnapshot: String,
    resolutionRunId: String,
    resolutionSnapshot: Option[String],
    resolutionPolicySha256: Option[String],
    projectionRule: Option[String],
    resolutionCompletionSha256: Option[String] = None,
    dblpExtractCompletionSha256: Option[String] = None
)

object EvidenceLineage {

  /** The lineage of a build: input provenance, mapping provenance and, for a
    * `ResolutionMappingSource`, the J11 run's own snapshot from its validated completion.
    */
  def of(graphRunId: String, input: InputProvenance, mapping: MentionMapping): EvidenceLineage = {
    val mp = mapping.provenance
    val (completionSha, dblpCompletionSha) = completionPinsOf(mapping)
    EvidenceLineage(
      graphRunId = graphRunId,
      exportRunId = input.exportRunId,
      exportManifestSha256 = input.manifestSha256,
      dblpExtractRunId = input.upstreamRunId,
      dblpExtractSnapshot = input.snapshot,
      resolutionRunId = mp.mappingRunId,
      resolutionSnapshot = mapping match {
        case r: ResolutionMappingSource => Some(r.validated.completion.snapshot)
        case _                          => None
      },
      resolutionPolicySha256 = mp.policySha256,
      projectionRule = mp.projection.map(_.ruleVersion),
      resolutionCompletionSha256 = completionSha,
      dblpExtractCompletionSha256 = dblpCompletionSha
    )
  }

  /** The content pins of a mapping (R3): for a `ResolutionMappingSource`, the SHA-256 of the J11
    * completion bytes its reader validated and the DBLP_EXTRACT upstream's `completionSha256` as
    * that completion states it (the source's own binding upstream, no new parsing); (None, None)
    * for any other mapping.
    */
  def completionPinsOf(mapping: MentionMapping): (Option[String], Option[String]) =
    mapping match {
      case r: ResolutionMappingSource =>
        val dblp = r.validated.completion.upstreams.collect {
          case u if u.role == scholarchain.domain.ResolutionUpstreamRole.DblpExtract =>
            u.completionSha256
        }
        (
          Some(r.validated.completionSha256),
          if (dblp.size == 1) Some(dblp.head) else None
        )
      case _ => (None, None)
    }
}
