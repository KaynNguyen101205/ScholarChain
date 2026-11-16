# SP-G4-1 report (spark-engineer)

STATUS: COMPLETE
OWNER: spark-engineer
WORK ORDER: SP-G4-1 (integration-02 record 02; owner authority record 00; checkpoint record 01). Implementation and fixture tests only. No real cohort was run.

Scala boundary: sbt project `sparkAnalytics`, Scala 2.12, depends on `core212` only. No `core`, Scala 3 artifact, build file, `modules/core/**`, `tests/**`, `docs/**` or `modules/hadoop/**` path was edited. `checkScalaBoundary` result is in the gate below.

## 1. Baseline and changed paths

- Worktree `/home/namkhanh/ScholarChain-phase06-integration`, branch `phase-06-integration-local`, HEAD `b8d56b0521e9d3559d5b7f8623dd1fe67e3408d4`, index empty (0 staged paths) before and after.
- `docs/agent-runs/phase-06/integration-01/commit.txt`: untouched, SHA-256 `512d87f5e8b01599af9e24d956087aa7825b82ca0f7c03fc4fb06a8ddabae1d4` (matches the owner pin).
- No commit, stage, push, network or cohort run.

| Status | Path | SHA-256 |
|---|---|---|
| MODIFIED | modules/spark/src/main/scala/scholarchain/spark/collab/CollabGraph.scala | e2e94e5fd00dbcc7514457d429a9368f11ecb76dde8f25d067eb7678a30dc7d5 |
| MODIFIED | modules/spark/src/main/scala/scholarchain/spark/collab/CollabGraphJob.scala | 873a137a048068ea07ac88b1b98a45e9e41af4034a04f3597e15e49f7b785109 |
| MODIFIED | modules/spark/src/main/scala/scholarchain/spark/collab/CollabModel.scala | c596c69e45a811466498e18ddf93c32bc1a0a2f1511b5e427d40d6a0a120bb2d |
| MODIFIED | modules/spark/src/main/scala/scholarchain/spark/collab/CollabOutputs.scala | acb617dea71857a0c4c68c7a50c5bbbdd95ca720a74cfe09fc6ac319dd4f5c9a |
| MODIFIED | modules/spark/src/main/scala/scholarchain/spark/collab/MappingContent.scala | 1350ca30fd90e0f89ac0e5950db673ed2520fbaa9ba161d28386b3cbb4985cf4 |
| MODIFIED | modules/spark/src/main/scala/scholarchain/spark/collab/MentionMapping.scala (doc comment only) | 365a224990c00902471065e17b0827f5ba16dd033a25906adb3ea1ff4d57eb5a |
| ADDED | modules/spark/src/main/scala/scholarchain/spark/collab/IncompleteWorkPolicy.scala | 29dd86a1da8978ae048747dab90d749725cfaa3463333bd6a091c0f7c03289db |
| ADDED | modules/spark/src/main/scala/scholarchain/spark/collab/G4Manifest.scala | 54f74a59c7b304bec02e8589f2e73d059172b0f9991c3035b60790d1e0ecad36 |
| ADDED | modules/spark/src/main/scala/scholarchain/spark/collab/CollabEdgeEvidenceVerifier.scala | e77c9e3ecc43d59a04d2e0405c90ac26987229b857e8dd165b7a1a6fd54e4837 |
| ADDED | modules/spark/src/test/scala/scholarchain/spark/collab/G4ResolvedPairsSpec.scala | bf74d7144860e0b849e5c4b7f3359ea2ccf50b14700c85d25676970b57101809 |
| ADDED | modules/spark/src/test/scala/scholarchain/spark/collab/EdgeEvidenceVerifierSpec.scala | abde7607fbba108399b39cccb26260742fc6762fe30ac24a3244300a51a9721b |
| ADDED | modules/spark/src/test/scala/scholarchain/spark/collab/CollabEdgeEvidenceVerifierLocalRun.scala | e54bc6b0e7ca13352f257380f789ebee091920797061d77f834abec28d836b80 |

`git diff --stat` on the six modified files: 745 insertions, 109 deletions (CollabGraph 696 changed lines, including scalafmt re-indentation of the window-summary select). No existing test file was edited.

## 2. Policy: name, version, rule text

- Name and version: `G4-RESOLVED-PAIRS-v0` (`IncompleteWorkPolicy.G4ResolvedPairs`).
- Status string: `OWNER_AUTHORIZED_LOCAL_DRAFT (phase-06 integration-02 record 00 section 2, SP-G4-1); Spark-local; NOT a policy published by entity-resolution-engineer; NOT a shared contract; acceptance PENDING (owner)`.
- Selection: only by name, through `CollabConfig.incompleteWorkPolicy` or the CLI flag `--incomplete-work-policy G4-RESOLVED-PAIRS-v0`.
  - G4 together with `--authorize-fixture-rule-on-real-input` is INVALID_CONFIG (CLI exit 2).
  - An unknown policy name is INVALID_CONFIG.
  - G4 with an input that has no J08 pairs table is the new refusal POLICY_PAIRS_REQUIRED.
- No silent default:
  - With no policy, the run uses `FX-COMPLETE-WORK-1`.
  - With no policy or an explicit `FX-COMPLETE-WORK-1`, a RESOLUTION mapping or real input keeps the unchanged FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED refusal. Its detail text is byte-identical.
- FX-COMPLETE-WORK-1 is unchanged and separate:
  - FX runs take the same code path.
  - FX runs produce the same 19 tables (G4 tables are added only under G4).
  - FX runs are published as manifest v1 or v2 exactly as before.

Rule text (`IncompleteWorkPolicy.G4RuleText`, also in the v3-g4 manifest):

> G4-RESOLVED-PAIRS-v0, per DBLP work (J09 workId, identity-v0): mention-pair candidates are the unordered pairs of the work's valid mentions (mentionIdA < mentionIdB), each matched to its J08 pair of the J09 export. A candidate is KEPT only when both mentions are ACCEPTED mappings to two different researcher IDs, exactly as J11 wrote them (no identity component is recomputed). A candidate with a non-ACCEPTED endpoint (UNRESOLVED, CONFLICT, REJECTED or UNCOVERED) is excluded as PAIR_EXCLUDED_UNRESOLVED_ENDPOINT; only the pairs involving that mention are excluded, the work's other kept pairs stay, and the work is counted incomplete (resolutionCoverage RESOLVED_SUBSET). A candidate whose two ACCEPTED mentions name one researcher is a canonical self-pair, dropped and counted. Kept candidates of one work that name the same canonical pair are consolidated into ONE contribution of that work (counted) before aggregation across works; edge weight = number of distinct supporting works. Malformed data is not an identity status: a work with an integrity-rejected mention row (INCOMPLETE_INTEGRITY_REJECTED_MENTION) or an integrity-rejected J08 pair row (INCOMPLETE_INTEGRITY_REJECTED_PAIR) is excluded entirely, a work with no author mention is excluded (NO_AUTHOR_MENTIONS), and malformed or conflicting mapping rows still refuse the run (MAPPING_ROW_INVALID, MAPPING_CONFLICT, MAPPING_ROW_MISMATCH, MAPPING_COVERAGE_MISMATCH); nothing is repaired.

Per-candidate status precedence: PAIR_ON_EXCLUDED_WORK, then PAIR_EXCLUDED_UNRESOLVED_ENDPOINT, then PAIR_EXCLUDED_CANONICAL_SELF_PAIR, then PAIR_KEPT. Each candidate has exactly one status.

## 3. Status handling (`IncompleteWorkPolicy.G4StatusHandling`)

| Status or class | Handling under G4 |
|---|---|
| ACCEPTED | Endpoint usable. The mention is a canonical authorship of its researcher on an INCLUDED work. |
| UNRESOLVED | Pairs involving the mention are excluded (PAIR_EXCLUDED_UNRESOLVED_ENDPOINT). The mention is kept in mention-evidence and unresolved-mentions. The work stays INCLUDED as RESOLVED_SUBSET. |
| CONFLICT | As UNRESOLVED. Counted under endpoint status CONFLICT. |
| REJECTED (mapping decision) | As UNRESOLVED. It is not an integrity rejection. Counted under endpoint status REJECTED. |
| UNCOVERED (null J11 resolution, policy §6.3) | As UNRESOLVED. Counted under endpoint status UNCOVERED. |
| Integrity-rejected mention row | Malformed input: rejected-records, and the whole work is EXCLUDED (INCOMPLETE_INTEGRITY_REJECTED_MENTION). FX R1 is kept. |
| Integrity-rejected J08 pair row (SELF_PAIR, DANGLING_MENTION, YEAR_MISMATCH) | Malformed input: rejected-records, and the whole work is EXCLUDED (INCOMPLETE_INTEGRITY_REJECTED_PAIR). This rule is new and G4-only. |
| No author mentions | Work EXCLUDED (NO_AUTHOR_MENTIONS). FX R3 is kept. |
| Malformed or conflicting mapping row (incl. malformed ACCEPTED) | Run refused, unchanged: MAPPING_ROW_INVALID, MAPPING_CONFLICT, MAPPING_ROW_MISMATCH, MAPPING_COVERAGE_MISMATCH. Never repaired. |

## 4. Pair-candidate source

- The existing code derives researcher pairs from mentions per work, through a canonical-authorship self-join. The J08 `pairs` table was only an optional cross-check.
- Under G4, mention-pair candidates are still DERIVED from the valid mention rows of each work: a self-join on workId with mentionIdA < mentionIdB, which is the J08 PairOrder. Each candidate is then left-joined to the J09 export's `pairs` table (the J08 pairs, normalized least/greatest) and carries `j08PairPresent`.
- Run invariants:
  - On every INCLUDED work, the candidates equal the valid J08 pairs, in both directions.
  - Every kept candidate has its J08 pair.
- So every kept contribution identifies its J08 pair.
- J08 pair identity = (J09 exportRunId, workId, mentionIdA, mentionIdB). J08 rows carry no ID of their own, and none is invented.
- The verifier independently re-checks every evidence row against the re-opened J08 pairs table.

## 5. Spark-local evidence representation (`edge-evidence-v0`, DRAFT)

New G4-only tables:

- `mention-pair-candidates` (non-windowed): one row per candidate. Columns:
  - workId, workYear, workStatus;
  - mentionIdA, mentionIdB;
  - resolutionA/B, researcherIdA/B (as J11 wrote them);
  - pairStatus;
  - canonicalResearcherA/B (set only when kept);
  - j08PairPresent, incompleteWorkPolicy, graphRunId;
  - plus the standard provenance columns and metricVersion.
- `edge-evidence` (partitioned by window). Grain: one row per (window, edge, supporting work, contributing kept J08 mention pair).
  - A work whose several kept pairs map to one canonical pair has one row per pair, with `workMentionPairCount` > 1. It counts once in the weight.

`edge-evidence` columns:

| Group | Columns |
|---|---|
| Edge | window, windowStart, windowEnd, edgeId, researcherA, researcherB (edge endpoints, canonical order) |
| Work and pair | workId, workYear, mentionIdA, mentionIdB (J08 pair, least/greatest) |
| J11 mapping | resolutionA, resolutionB, researcherIdA, researcherIdB (the J11 mapping of each mention, as written) |
| Pair support | j08PairPresent, workMentionPairCount |
| Policy and version | incompleteWorkPolicy, edgeEvidenceVersion |
| Lineage | exportRunId, exportManifestSha256 (J09); dblpExtractRunId, dblpExtractSnapshot (DBLP_EXTRACT); resolutionRunId, resolutionSnapshot (J11 run and its own composite snapshot from the reader-validated completion; null for a fixture mapping); resolutionPolicySha256; projectionRule (`dblp-source-projection-v0` when projected); graphRunId (graph producer run) |
| Provenance | mappingKind, mappingLabel, mappingPolicyVersion, mappingRunId, evidenceClass, metricVersion |

- Each role keeps its own run identity. No run ID is forced equal across roles.
- No pointer into a non-existent record is created.

Build-time invariants:
- Every evidence row names an exported edge.
- Every edge has evidence.
- weight = distinct evidence works.
- supportingWorkIds = evidence work set.
- first/last year = min/max evidence work year.

## 6. Manifest revision and compatibility

- New Spark-local DRAFT revision: `collab-graph-run-manifest-v3-g4`.
  - The bare `-v3` literal is already pinned as an UNKNOWN revision by the existing test `ResolutionMappingProjectionSpec` (SP-PROJ-2 R2, CR-6 F3).
  - The suffix keeps that test unchanged.
- Published exactly when the effective policy is G4.
- Content: v2's fields (with `inputs.mapping.projection` when, and only when, the mapping is projected), plus:
  - the `scope.incompleteWorkRule`, `scope.incompleteWorkRuleStatus` and `scope.incompleteWorkRuleDetail` fields, set to G4;
  - the integration block: level `LOCAL_REAL_INPUT_G4_DRAFT` for real input, SYNTHETIC→FIXTURE, SYNTHETIC_DERIVED unchanged; the limitations list (G3, G4 draft, resolved-subset metrics, DRAFT schemas/G5, local/G6, never canonical); `fixtureRuleOnRealInputAuthorized` false;
  - a top-level `incompleteWorkPolicy` block placed after `scope`.
- The `incompleteWorkPolicy` block holds:
  - policy, policyStatus, authority, selection, ruleText;
  - statusHandling;
  - pairCandidateSource;
  - workScope (workIdentity identity-v0, `workLinkV1Applied: false`, `crossSourceWorkDeduplication: false`, G3 limitation text);
  - metricInclusion;
  - historicalPolicy;
  - counts and reconciliation;
  - evidence (table, candidateTable, version, status, grain, j08PairIdentity, columns, lineage, verifier).
- Writer: `G4Manifest.publishingProblem` refuses POLICY_RECORD_INVALID before writing when lineage is missing or mismatched, a G4 table is missing, or the counts do not reconcile.
- Compatibility:
  - v0, v1 and v2 are read by `readVerified` under their unchanged rules. All existing v0, v1 and v2 tests still pass; see the gate.
  - An `incompleteWorkPolicy` key under any revision other than v3-g4 is VERIFY_MANIFEST_MALFORMED.
  - `inputs.mapping.projection` is accepted under v2 and v3-g4 only. Under any other revision, the earlier rule still applies.
  - v3-g4 needs the v1 mapping-content rule, the v2 projection rule when the block is present, and `G4Manifest.manifestProblem`. That rule checks:
    - policy name and scope rule;
    - workScope flags;
    - count keys and reconciliation;
    - the evidence table and version, and that outputs declare `edge-evidence` (by window) and `mention-pair-candidates`;
    - lineage against `inputs`, `inputs.mapping` (run, policy SHA, projection rule) and graphRunId.
  - `MappingContent.bindingOf`, and so `inspectMappingContent`, reads v3-g4 as v1.
  - Unchanged open item CR-6 F3: unknown or absent revisions without either block are still accepted.
- No shared-contract acceptance is claimed.

## 7. R4 verifier (`scholarchain.spark.collab.CollabEdgeEvidenceVerifier`)

Entry points:
- `verify(spark, runDir, Bound)`.
- `run(spark, argv, opener, log)`.
- `main`, for spark-submit.
- `CollabEdgeEvidenceVerifierLocalRun` (src/test, local[2]) for `sparkAnalytics/Test/runMain`.

Design:
- The run is read only through `CollabOutputs.readVerified`. The manifest bytes must be identical before and after, otherwise R4_MANIFEST_CHANGED_DURING_VERIFY.
- Only v3-g4 runs are verified. Any other revision is R4_NOT_APPLICABLE; no evidence is invented.
- Bound inputs are re-opened independently by the production opener:
  - J09 through `ExportInput.open`, which is `GraphExportReader.open`;
  - J11 through `ResolutionMappingSource.openProjected`, which is ResolutionReader plus the accepted DBLP projection onto that export;
  - J11 snapshot = the reader-validated completion's own.
- Lineage checks, one per role (recorded against bound): j09.exportRunId, j09.manifestSha256, dblpExtract.runId and snapshot, mapping.kind, j11.runId, j11.snapshot, j11.policySha256, j11.boundUpstreamRunId and boundSnapshot, j11.projectionRule, evidence.lineage.exportRunId, evidence.lineage.resolutionRunId.
- Checks are distributed joins and aggregations over EVERY edge and EVERY evidence row. There is no sampling.
- Driver work is limited to counts and `limit(maxListed)` diagnostic lists (default 50 per category).

Reason codes, evidence-row level:
- EVIDENCE_WITHOUT_EDGE
- EVIDENCE_ENDPOINT_MISMATCH
- EVIDENCE_WINDOW_MISMATCH
- EVIDENCE_WORK_NOT_IN_EXPORT
- EVIDENCE_WORK_YEAR_AMBIGUOUS
- EVIDENCE_WORK_YEAR_MISMATCH
- EVIDENCE_WORK_OUTSIDE_WINDOW
- EVIDENCE_PAIR_ORDER_INVALID
- EVIDENCE_J08_PAIR_MISSING
- EVIDENCE_MENTION_NOT_ON_WORK
- EVIDENCE_MAPPING_MISSING
- EVIDENCE_MAPPING_AMBIGUOUS
- EVIDENCE_MAPPING_NOT_ACCEPTED
- EVIDENCE_RECORDED_MAPPING_MISMATCH
- EVIDENCE_SELF_PAIR
- EVIDENCE_ENDPOINT_NOT_SUPPORTED
- EVIDENCE_ENDPOINT_AUTHORSHIP_MISSING (canonical authorship = J09 authorship joined to an ACCEPTED J11 mapping on that work)
- EVIDENCE_LINEAGE_MISMATCH
- EVIDENCE_DUPLICATE_ROW

Reason codes, edge level:
- EDGE_WITHOUT_EVIDENCE
- EDGE_DUPLICATE_ROW
- EDGE_ID_MISMATCH (ce1 recomputed)
- EDGE_SELF_PAIR_OR_ORDER
- EDGE_WINDOW_INVALID
- EDGE_WEIGHT_MISMATCH
- EDGE_DUPLICATE_CONTRIBUTION
- EDGE_SUPPORTING_WORKS_MISMATCH
- EDGE_FIRST_YEAR_MISMATCH and EDGE_LAST_YEAR_MISMATCH (against min/max J09 year of the evidence works)

Output:
- Per-edge table `edge-verification`, with columns:
  - window, edgeId, researcherA/B;
  - edgePresent, edgeRows;
  - evidenceRows, evidenceWorks, failingEvidenceRows;
  - status VERIFIED or FAILED;
  - sorted reasons;
  - up to 10 `failingEvidenceRefs` of the form `workId mentionIdA mentionIdB: REASONS`;
  - graphRunId, verifierVersion.
- Orphan evidence keys (evidence naming no exported edge) are rows with edgePresent=false.
- `r4-verification-summary.json` holds:
  - status;
  - verified/total edges, failed, orphan keys, evidence rows, failing rows;
  - lineage checks;
  - violations per category with affected edge counts and bounded edge keys;
  - notes.
- Status:
  - PASS only when total > 0, nothing failed, there is no orphan, and all lineage checks passed;
  - NO_EDGES_NOT_VERIFIED when there are zero edges (never PASS; a note states that no positive per-edge verification was exercised);
  - FAIL otherwise.
- CLI exit codes: 0 PASS, 1 FAIL or NO_EDGES, 2 usage, 3 refusal (incl. R4_OUTPUT_EXISTS).

Limits:
- The inputs are trusted as their readers validated them.
- The manifest and graph files are unsigned.
- Completeness (that every derivable contribution was exported) is a build-time invariant, not an R4 check.
- The J11 completion bytes are not hashed, which is the earlier G1 limit; the orchestrator can compare record 01's completion SHA-256 separately.

## 8. Metric inclusion rules (G4; `IncompleteWorkPolicy.G4MetricInclusion`)

- works P: distinct INCLUDED works (COMPLETE or RESOLVED_SUBSET) on which the researcher has an ACCEPTED mention, per window.
- Edges and weight W: kept contributions only. Weight = distinct supporting works.
- C: distinct researchers sharing a kept contribution.
- T, M, maxTeamSize and A are RESOLVED-SUBSET measures, computed over the distinct ACCEPTED researchers of each work. They are NEVER complete canonical author-team sizes.
  - researcher-metrics gains the G4-only columns `teamSizeBasis = RESOLVED_SUBSET` and `resolvedSubsetWorks`.
  - The summary text says "resolved-subset team of N ACCEPTED researchers (not a complete author-team size)".
- Unresolved mentions are never nodes. They stay in mention-evidence, unresolved-mentions and work-inclusion (per-class counts and IDs; new G4 columns `resolutionCoverage` and `integrityRejectedPairRowCount`).
- window-summary gains the G4-only columns `includedResolvedSubsetWorks` and `excludedIntegrityRejectedPair`.
- Per-run `g4.*` counts are in the manifest.
- EXCLUDED works contribute nothing.
- The invariant W = T holds under G4 because both measures count resolved-subset slots.

Count families, which are never mixed:

| Family | Unit | Counts |
|---|---|---|
| `g4.mentionPairs.*` | Mention-pair candidates | candidates, the 4 statuses, endpointStatus.<S> for each non-ACCEPTED status (a pair can count under two), j08Matched |
| `g4.j08Pairs.valid` | J08 pairs | valid J08 pairs |
| `g4.workContributions*` | Canonical (work, a, b) contributions | contributions, consolidatedDuplicateMentionPairs, withConsolidation |
| `window.<w>.edges` | Canonical edges per window | edges |
| `g4.works.*` | Works | complete, incomplete, excludedWithNonAcceptedMention |
| `g4.mentions.*` | Mentions | onIncludedWorks.<S>, acceptedOnIncludedWorks |
| `g4.edgeEvidence.rows` | Evidence rows | rows |

## 9. Fixture results (SYNTHETIC; no cohort artifact read)

`G4ResolvedPairsSpec`, 12 tests:

- A/B/U required fixture, w8 = A, B, U:
  - A-B is kept and supported by w8: supportingWorkIds = [w8], with evidence row (w8, A-B J08 pair).
  - A-U and B-U are excluded.
  - Counts: candidates 3, kept 1, unresolved-endpoint exclusions 2 (UNRESOLVED 2), incomplete works 1, complete 0.
  - U is not a node. teamSizeBasis is RESOLVED_SUBSET and maxTeamSize is 2.
- Same work under FX (default and explicit): EXCLUDED; 0 edges; 19 tables; no g4 counts.
- w5 (D, E_alias_1, E_alias_2):
  - 1 canonical self-pair dropped.
  - 2 kept pairs consolidated into 1 contribution (1 consolidated duplicate).
  - D-E weight 1, with 2 evidence rows of workMentionPairCount 2.
- Core + W7 + W8, hand-calculated:
  - 15 candidates, 11 kept, 3 unresolved, 1 self-pair.
  - 10 contributions, 2 incomplete works, 6 complete works.
  - Edges per window: 6, 3 and 7 (all three windows listed).
  - 22 evidence rows.
  - Provenance columns are complete.
- Every resolution status (A, B, U, X CONFLICT, Y REJECTED, Z UNCOVERED):
  - 15 candidates, 1 kept, 14 excluded.
  - 5 per endpoint status.
  - 1 mention per class recorded.
- Integrity:
  - YEAR_MISMATCH mention leads to work EXCLUDED with both reasons.
  - Dangling J08 pair leads to work EXCLUDED (INCOMPLETE_INTEGRITY_REJECTED_PAIR).
  - Their valid pairs are PAIR_ON_EXCLUDED_WORK.
- Malformed ACCEPTED (no researcherId) is MAPPING_ROW_INVALID. A conflicting mapping is MAPPING_CONFLICT.
- No silent default:
  - A RESOLUTION stub with no policy or explicit FX is refused FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED.
  - Explicit G4 builds, at level LOCAL_REAL_INPUT_G4_DRAFT with the G4 limitations.
- Authorization plus G4 is INVALID_CONFIG. An unknown name is INVALID_CONFIG. No pairs is POLICY_PAIRS_REQUIRED. The authorization alone still selects FX.
- CLI: the flag reaches the configuration, and G4 plus the authorization is Usage, exit 2.
- Manifest v3-g4:
  - It is written, `readVerified` accepts it, and inspectMappingContent gives NOT_APPLICABLE(IN_MEMORY).
  - The FX run of the same input is v1 without the block.
  - These tampers are each VERIFY_MANIFEST_MALFORMED: relabel to v1, relabel to v2, block removed, counts not reconciling, policy name, lineage resolutionRunId, workLinkV1Applied=true. The untampered rewrite is VERIFIED.
- Production adapter: a synthetic J11 run (ResolutionRunFixture) goes through ResolutionReader and `ResolutionMappingSource.project` onto the known graph, with all 5 statuses. Results:
  - 12 candidates.
  - 5 unresolved-endpoint pairs: REJECTED 2, CONFLICT 2, UNCOVERED 1, UNRESOLVED 1.
  - 1 self-pair, 6 kept, 5 contributions, 1 consolidated, 3 incomplete works, 9 edges.
  - Lineage resolutionSnapshot = the J11 composite fixture snapshot; projectionRule recorded.
  - Written, then R4 PASS 9/9.

`EdgeEvidenceVerifierSpec`, 13 tests. Negatives forge one table of an honest result and publish it through the unchanged writer, so readVerified accepts the bytes. Each negative asserts the exact failing edge set.

- Positive (honest Core+W7+W8): PASS. 16/16 edges, 22/22 evidence rows, no violations, all lineage checks passed.
- Positive on the tracked S2 J09 export, re-opened through GraphExportReader, with the SYNTHETIC mapping:
  - 38 candidates, 2 unresolved, 36 kept, 1 incomplete work.
  - Edges per window: 1, 35 and 36. PASS 72/72.
  - The same run against the S1 export fails every edge (lineage j09.exportRunId; EVIDENCE_LINEAGE_MISMATCH on 72).
- Missing evidence: EDGE_WITHOUT_EVIDENCE on exactly that edge; 15/16 verified.
- Wrong run binding:
  - J11 run: failing lineage roles j11.runId and evidence.lineage.resolutionRunId; every edge EVIDENCE_LINEAGE_MISMATCH.
  - J11 snapshot: j11.snapshot.
  - J09 export run: j09.exportRunId and evidence.lineage.exportRunId.
  - A single evidence row naming another J11 run: only that edge fails.
- Wrong endpoint:
  - Edge table: EDGE_ID_MISMATCH, EVIDENCE_ENDPOINT_MISMATCH, EVIDENCE_ENDPOINT_NOT_SUPPORTED and EVIDENCE_ENDPOINT_AUTHORSHIP_MISSING.
  - Recorded mapping: EVIDENCE_RECORDED_MAPPING_MISMATCH.
  - Bound J11 mapping naming another researcher: both C-D edges fail with EVIDENCE_ENDPOINT_NOT_SUPPORTED.
- Wrong window or year:
  - Row year: EVIDENCE_WORK_YEAR_MISMATCH.
  - Row moved into window 2020: EVIDENCE_WORK_OUTSIDE_WINDOW, weight, supporting-works and last-year mismatches on the 2020 edge; weight and supporting-works mismatches on the 2021 edge.
  - Edge windowEnd: EDGE_WINDOW_INVALID, EDGE_ID_MISMATCH, EVIDENCE_WINDOW_MISMATCH.
- Tampered weight, firstYear and lastYear: each caught as exactly its one code.
- Duplicate contribution (repeated supporting work, weight 3): EDGE_DUPLICATE_CONTRIBUTION and EDGE_WEIGHT_MISMATCH. Duplicate evidence row: EVIDENCE_DUPLICATE_ROW.
- Canonical self-pair as evidence: EVIDENCE_SELF_PAIR and EVIDENCE_ENDPOINT_NOT_SUPPORTED.
- Fabricated mention: EVIDENCE_J08_PAIR_MISSING, EVIDENCE_MENTION_NOT_ON_WORK, EVIDENCE_MAPPING_MISSING. A bound export without the w3 J08 pair: both C-D edges fail with EVIDENCE_J08_PAIR_MISSING only.
- Orphan evidence key: FAIL; orphanEvidenceKeys 1; 16/16 edges verified.
- Zero edges (W7 alone): NO_EDGES_NOT_VERIFIED, with the no-positive-verification note. An FX run is R4_NOT_APPLICABLE.
- CLI: exit 0 PASS (summary and 16-row per-edge table written), 3 when the output exists, 1 on FAIL, 2 on usage.

First run of both new specs: `logs/02-new-specs-1.log`, 25 succeeded, 0 failed, success in 651 s. Doc comments (CollabGraph, MentionMapping) and scalafmt were applied after that run; the gate below ran on the final bytes.

## 10. Mutation check (policy and verifier)

Script `modules/spark/target/phase06-int/g4/mutate.py`.
- Each mutation edits one main source.
- Each runs the named test only (`testOnly <suite> -- -z <test>`).
- Each restores the original bytes and verifies them by SHA-256.
- Logs: `logs/mutation-<name>.log`, summary `logs/mutation-summary.txt` and `logs/mutation-run.log`.

| Mutation | Target test | Result |
|---|---|---|
| M1 keep pairs with an unresolved endpoint | A/B/U | killed (exit 1, 1 failed) |
| M2 keep canonical self-pairs | w5 | killed |
| M3 no within-work consolidation | w5 | killed |
| M4 verifier: no weight check | tampered weight | killed |
| M5 verifier: no per-row lineage check | wrong run binding | killed |
| M6 verifier: no J08 pair check | fabricated evidence | killed |
| M7 verifier: zero edges allowed to PASS | zero edges | killed |
| M8 verifier: no missing-evidence check | missing evidence | killed |
| M9 verifier: no row-year check | wrong window or year | killed |

Result: 9/9 killed, and every file was restored. `sha256sum -c logs/mutation-pre.sha256` gave OK for CollabGraph.scala and CollabEdgeEvidenceVerifier.scala.

## 11. Gate (focused; one sbt at a time)

Command: `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 checkScalaBoundary "sparkAnalytics/Test/compile" "sparkAnalytics/testOnly scholarchain.spark.collab.* scholarchain.spark.Resolution* scholarchain.spark.adversarial.g1.* scholarchain.adversarial.spark.collab.*" "sparkAnalytics/scalafmtCheckAll"`

- Log: `modules/spark/target/phase06-int/g4/logs/10-gate.log`, SHA-256 `06106fb69cd5d975630ca0d76e1917b0c7fdf7734306ebff5242afd30d8781b0`.
- Result: **EXIT 0**.
- `checkScalaBoundary`: 9 projects, 27 classpaths, clean.
- `Test/compile`: success.
- testOnly: **412 succeeded, 0 failed, 3 canceled**, in 2374 s.
  - The 3 cancellations are the same pre-existing `assume()` guards for absent historical local runs: Te1MappingContentSpec (7a) and (7b), and the Run A/B contract case.
  - The 412 tests include the 25 new ones and every existing collab, Resolution*, g1 and Te1 suite unchanged. The previous accepted gate had 387; 387 + 25 = 412.
  - No test-engineer test failed, so there is no BLOCKED-ON test-engineer.
- `scalafmtCheckAll`: success.
- Bytes gated = bytes inventoried: `logs/11-inventory.sha256` holds the 12 entries of section 1, and all 12 are OK after the gate.

Not run, as ordered: `sbt check`, the full `sparkAnalytics/test`, and any real cohort.

## 12. Commands for SP-G4-2 (not run here)

Run from `/home/namkhanh/ScholarChain-phase06-integration`, one sbt at a time.
- Fresh graph run IDs: B2 `run-6a400000000000000000000000000b21`, 4e `run-6a4000000000000000000000000004e1`.
- All output and checkpoint directories are git-ignored, under `modules/spark/target/phase06-int/g4/`.
- The J11 directories are absolute (main checkout). The J09 export roots are this worktree's.

B2 graph (window 1973-2025, from record 01):

```
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun --export /home/namkhanh/ScholarChain-phase06-integration/modules/hadoop/target/phase06-int/j09/b2/runs/snapshot=2026-10-03/run=run-6e09000000000000000000000000b201/GraphCandidateExportJob/output --mapping-kind resolution --resolution-run /home/namkhanh/ScholarChain/modules/hadoop/target/5a/real-728/b2/j11/runs/snapshot=2026-10-03__openalex-venue-year-2026-11-11/run=run-5a72800000000000000000000000b2c0 --resolution-run-id run-5a72800000000000000000000000b2c0 --resolution-snapshot 2026-10-03__openalex-venue-year-2026-11-11 --windows 1973-2025 --incomplete-work-policy G4-RESOLVED-PAIRS-v0 --graph-run-id run-6a400000000000000000000000000b21 --checkpoint-dir /home/namkhanh/ScholarChain-phase06-integration/modules/spark/target/phase06-int/g4/b2/checkpoint --out /home/namkhanh/ScholarChain-phase06-integration/modules/spark/target/phase06-int/g4/b2/graph"
```

B2 R4:

```
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabEdgeEvidenceVerifierLocalRun --graph-run /home/namkhanh/ScholarChain-phase06-integration/modules/spark/target/phase06-int/g4/b2/graph/run=run-6a400000000000000000000000000b21 --export /home/namkhanh/ScholarChain-phase06-integration/modules/hadoop/target/phase06-int/j09/b2/runs/snapshot=2026-10-03/run=run-6e09000000000000000000000000b201/GraphCandidateExportJob/output --resolution-run /home/namkhanh/ScholarChain/modules/hadoop/target/5a/real-728/b2/j11/runs/snapshot=2026-10-03__openalex-venue-year-2026-11-11/run=run-5a72800000000000000000000000b2c0 --resolution-run-id run-5a72800000000000000000000000b2c0 --resolution-snapshot 2026-10-03__openalex-venue-year-2026-11-11 --out /home/namkhanh/ScholarChain-phase06-integration/modules/spark/target/phase06-int/g4/b2/r4"
```

4e graph (window 1983-2022, from record 01):

```
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun --export /home/namkhanh/ScholarChain-phase06-integration/modules/hadoop/target/phase06-int/j09/4e/runs/snapshot=2026-10-03/run=run-6e090000000000000000000000004e01/GraphCandidateExportJob/output --mapping-kind resolution --resolution-run /home/namkhanh/ScholarChain/modules/hadoop/target/5a/real-728/4e/j11/runs/snapshot=2026-10-03__api-pilot-2026-11-02/run=run-5a728000000000000000000000004ec0 --resolution-run-id run-5a728000000000000000000000004ec0 --resolution-snapshot 2026-10-03__api-pilot-2026-11-02 --windows 1983-2022 --incomplete-work-policy G4-RESOLVED-PAIRS-v0 --graph-run-id run-6a4000000000000000000000000004e1 --checkpoint-dir /home/namkhanh/ScholarChain-phase06-integration/modules/spark/target/phase06-int/g4/4e/checkpoint --out /home/namkhanh/ScholarChain-phase06-integration/modules/spark/target/phase06-int/g4/4e/graph"
```

4e R4:

```
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabEdgeEvidenceVerifierLocalRun --graph-run /home/namkhanh/ScholarChain-phase06-integration/modules/spark/target/phase06-int/g4/4e/graph/run=run-6a4000000000000000000000000004e1 --export /home/namkhanh/ScholarChain-phase06-integration/modules/hadoop/target/phase06-int/j09/4e/runs/snapshot=2026-10-03/run=run-6e090000000000000000000000004e01/GraphCandidateExportJob/output --resolution-run /home/namkhanh/ScholarChain/modules/hadoop/target/5a/real-728/4e/j11/runs/snapshot=2026-10-03__api-pilot-2026-11-02/run=run-5a728000000000000000000000004ec0 --resolution-run-id run-5a728000000000000000000000004ec0 --resolution-snapshot 2026-10-03__api-pilot-2026-11-02 --out /home/namkhanh/ScholarChain-phase06-integration/modules/spark/target/phase06-int/g4/4e/r4"
```

Exit codes:
- Graph runner: 0 COMPLETE, 1 written but not COMPLETE, 2 usage, 3 refusal.
- Verifier: 0 PASS, 1 FAIL or NO_EDGES_NOT_VERIFIED, 2 usage, 3 refusal.

Notes for SP-G4-2:
- The 4e export has a 1973 work outside 1983-2022 (record 01). It is in no window. SP-G4-2 must list it, and the work-inclusion and window counts show it.
- A pre-run check should confirm the J11 completion SHA-256s of record 01 (`b59349f3…9640`, `3a1c6fee…0601`), because the graph manifest does not hash the completion (G1 limit).
- The record 01 paths were not re-verified in this order. They were copied from record 01, and no cohort input was read.

## 13. Report-contract fields

FILES CREATED: the 6 ADDED paths in section 1, plus this report and the logs and `mutate.py` under modules/spark/target/phase06-int/g4/ (git-ignored).
FILES MODIFIED: the 6 MODIFIED paths in section 1.
COMMANDS RUN, all with `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64`. Logs are under modules/spark/target/phase06-int/g4/logs/.
- `sparkAnalytics/compile`:
  - 00-compile-1: EXIT 1, nested-comment error.
  - 00-compile-2: EXIT 1, tuple-precedence errors.
  - 00-compile-3 and 00-compile-4: EXIT 0.
- `sparkAnalytics/Test/compile` (01-test-compile-1): EXIT 0, with 3 pre-existing warnings in untouched specs.
- `sparkAnalytics/testOnly G4ResolvedPairsSpec EdgeEvidenceVerifierSpec` (02-new-specs-1): EXIT 0, 25/25.
- `scalafmtOnly` on the 12 files (03-fmt):
  - first attempt EXIT 1, wrong relative paths, no file changed;
  - second attempt EXIT 0, 3 files reformatted.
- Mutation script: 9 runs, all killed, all files restored.
- Focused gate (10-gate): see section 11.

TEST RESULTS: Focused gate EXIT 0: 412 passed, 0 failed, 3 canceled (pre-existing historical-artifact guards). The new specs are G4ResolvedPairsSpec (12) and EdgeEvidenceVerifierSpec (13), 25/25.
VALIDATION RESULTS: checkScalaBoundary and scalafmtCheckAll are in the gate. Mutation 9/9. FX behaviour is unchanged, per the existing suites in the gate.
ASSUMPTIONS:
1. A work with an integrity-rejected J08 pair row is excluded entirely under G4. This is my reading of "do not relax integrity checks", and it is a new G4-only reason code.
2. "Incomplete work" counts INCLUDED works with a non-ACCEPTED mention. EXCLUDED works that also have non-ACCEPTED mentions are counted separately (`g4.works.excludedWithNonAcceptedMention`).
3. The window-summary per-class `excluded*` columns stay (always 0 for identity classes under G4) so the FX schema is unchanged. The G4 columns are added.
4. The revision is named `-v3-g4` to keep an existing test unchanged.
5. The G4 integration level for real input is LOCAL_REAL_INPUT_G4_DRAFT; the fixture authorization is not used.

RISKS:
- G4 is not a policy published by entity-resolution-engineer. Owner acceptance and an ER consult are recommended.
- `mention-pair-candidates` grows as the sum of n² per work. At B2 scale it equals the J08 pair count (666). Revisit before EMR scale.
- The verifier holds checked rows in a localCheckpoint (executor memory).
- The manifest is unsigned.
- The verifier checks exported edges, not completeness.
- CR-6 F3 and P-L1 remain open.
- The stop hook `verify-tests-ran.sh` reports a stale marker, because this order forbids `sbt check`. The marker was not touched.

MANUAL ACTION REQUIRED: none for this order. The orchestrator routes TE-G4-1 and CR-G4-1. SP-G4-2 runs the cohort commands in section 12 on the frozen bytes. The final `sbt check` belongs to the orchestrator.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: TE-G4-1 (independent tests, test-engineer), then CR-G4-1 (code-reviewer), then SP-G4-2 (real cohorts and exhaustive R4 on frozen bytes).
