# SP-0 — spark-engineer read-only design and contract inventory (report as returned)

Dispatched by the orchestrator from the main-checkout session on 2026-11-12. It was a read-only order: no files written, no sbt. The agent disclosed that it wrote one temporary `git show` copy of the policy to the session scratchpad, outside every checkout, and deleted it straight away. The report below is condensed by the orchestrator only where marked "[condensed]". Its findings, citations and decisions are unchanged.

```text
STATUS: COMPLETE
OWNER: spark-engineer
WORK ORDER: PHASE-06-LOCAL-PREP-01 / SP-0 (read-only design and contract inventory). Target sparkAnalytics (Scala 2.12, core212 only).
FILES CREATED: none
FILES MODIFIED: none
```

## 1. J09 reader contract at baseline 234cc8c

- `GraphExportReader` (modules/spark/src/main/scala/scholarchain/spark/GraphExportReader.scala, introduced 27ec567):
  - `def open(spark: SparkSession, exportRoot: org.apache.hadoop.fs.Path): Either[Refusal, ValidatedExport]` (L251). It throws IllegalArgumentException when the root contains `, { } [ ] * ? \` (L256–259).
  - `ValidatedExport` (L159–174): `exportRoot`, `manifest: GraphExportManifest`, `works: RDD[WorkRecord]`, `authorships: RDD[AuthorshipRecord]`, `teams: RDD[PublicationTeam]`, `pairs: RDD[CoauthorPairCandidate]` and `unpersist()`. Persisted at MEMORY_AND_DISK; a re-read re-verifies bytes and SHA-256.
  - `Refusal(code, detail)` (L145).
  - Refusal codes, stages 1 to 6:
    - 1: NOT_PUBLISHED, AMBIGUOUS_COMPLETION, UNSUPPORTED_MANIFEST_SCHEMA, MANIFEST_MALFORMED.
    - 2: MISSING_PARTITION, EXTRA_PARTITION, MISSING_FILE, UNLISTED_FILE.
    - 3: FILE_DIGEST_MISMATCH.
    - 4: ROW_DECODE_FAILED, ROW_PARTITION_MISMATCH, NOT_MENTION_LEVEL.
    - 5: COUNT_MISMATCH.
    - 6: CROSS_TABLE_MISMATCH.
  - `JobGroupId "scholarchain.graph-export-reader"`. Its only driver action is `count()`.
- Tables and codecs (modules/core/.../domain):
  - works: `WorkRecord` `work-v1` (SourceRecords.scala:245/:266). A null year is valid and excluded from windowed metrics (:240–244).
  - authorships: `AuthorshipRecord` `authorship-v1` (:598/:613). researcherId is present iff resolution is ACCEPTED.
  - teams: `PublicationTeam` `publication-team-v1` (:695/:707). teamSize = mention count, unresolved mentions included.
  - pairs: `CoauthorPairCandidate` `coauthor-pair-candidate-v1` (:761/:776). Mention IDs in UnsignedUtf8 order, no self-pair.
- IDs (Ids.scala):
  - Work: `<ns>:<opaque>` or `scw1:<32hex>`.
  - Mention: `mnt1:<32hex>`.
  - Researcher: `orcid:` or `scr1:<32hex>`.
  - Edge: `ce1:<32hex>`, from `StableIds.coauthorEdgeId(a, b, TimeWindow, policyVersion)` (StableIds.scala:145).
  - Run: `run-<32hex>`.
- Partitioning: `year=<label>`, with null → `__HIVE_DEFAULT_PARTITION__` (GraphExport.scala:127–161). Years 1000..9999.
- Manifest: `graph-export-manifest-v1`, level MENTION only. evidenceClass is REAL_RESERIALIZED, SYNTHETIC or REAL_RAW_EXTRACT. `matchDecisions: "NONE"`.
- Guarantees:
  - Published and unambiguous manifest.
  - Exact layout.
  - Per-file bytes and SHA-256 in a single read.
  - Canonical row encoding, mention level only.
  - Counts match the manifest; six cross-table identities hold.
  - No collect.
- Does NOT:
  - verify maskedDigest;
  - detect a consistent file-plus-manifest rewrite (the manifest is unsigned);
  - see run-outcome.json (a REVOCATION_FAILED run looks published);
  - carry any researcher identity.
- Fixtures:
  - `graph-export/` (S2): REAL_RESERIALIZED, 10 works, 25 mentions, 38 pairs.
  - `graph-export-s1/` (S1): REAL_RAW_EXTRACT, 32 works, 43 mentions, 239 pairs, one 22-author team.
  - Specs: GraphExportReaderSpec (JobRecorder no-collect listener L462–475, freshCopy/rebuild helpers), GraphExportReaderBoundSpec, SparkCompatibilitySpec.
- Reuse boundary:
  - `open` is used unchanged.
  - An adapter projects ValidatedExport RDDs into flat Spark-local rows.
  - Researcher mappings arrive as a separate validated input joined on mentionId, because the reader refuses researcher fields.

## 2. Phase 5 consumer contracts (local main 6b192f9 only; NOT in baseline)

All were introduced in f4771b2; the accepted set was filled in 6b9f5c9.

- `ResolutionReader` (modules/spark/.../ResolutionReader.scala):
  - `open(spark, runDir: java.nio.file.Path, runId: RunId, snapshot: String)` (L279).
  - `ValidatedResolution` (L213) has authorships, counts, derivedDecisions, membership, researchers and reviewItems.
  - Local POSIX only (L42–46). Reading S3/EMR is "deferred to an explicit Phase 6 task" (L93–95).
- `ResolutionAcceptance.Production.Accepted` = `sha256:d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53` (L43–46).
- Contracts:
  - `ResolutionRecords`: PolicyLabel `researcher-resolution-v1`, `researcher-membership-v1`, MentionClass MAPPED/CONFLICT/UNRESOLVED/COVERED_ALL_REJECTED/UNCOVERED, `review-queue-item-v1`.
  - `researcher-count-v1`.
  - `resolution-run-completion-v1` (file `resolution-run-completion.json`).
  - `researcher-v1` (CanonicalResearcher, already frozen at baseline, SourceRecords.scala:429/:445).
- Policy file at 6b192f9: bytes hash to d537eacd…fe53, equal to the accepted value (verified with sha256sum). Status row L7 reads ACCEPTED.
- (a) Canonical work identity or dedup: **NONE.** L248 (D-2) reads "WORK–WORK decisions are not read for clustering". L594 names `work-link-v1`, but no work-link contract exists in modules/ at 6b192f9.
- (b) Unresolved mentions: §6.1 L374–382 and §6.3 L401–413. Non-MAPPED mentions become authorship-v1 with researcherId null and resolution CONFLICT, UNRESOLVED or REJECTED; UNCOVERED has resolution null. There is one line per mention, and year stays the work's year.
- (c) Rule for works with unresolved mentions in graph metrics: **NONE.** Related lines:
  - L394: an unminted mention is never counted as a researcher.
  - L397: any upper bound is a separately labelled column.
  - L558: "Phase 6 maps [J08 pairs] onto researcher pairs and drops self-pairs".

## 3. Design (modules/spark/** only) [condensed]

- Package `scholarchain.spark.collab`.
- Flat Spark-local rows; no core record is ever shuffled (R3).
- `ExportInput` reads through `GraphExportReader.open`.
- `MentionMapping` trait:
  - `ResolutionMappingSource` (main) wraps ResolutionReader and needs the Phase 5 commits.
  - `FixtureMappingSource` is test only: label `spark-fixture-mapping-v0`, evidenceClass SYNTHETIC, never `researcher-resolution-v1`.
- `WorkCanonicalizer` = identity (v0, label recorded), because no work-merge contract exists.
- `CanonicalAuthorships`:
  - Refusals MAPPING_COVERAGE_MISMATCH, MAPPING_ROW_MISMATCH and (real case) MAPPING_NOT_BOUND.
  - ACCEPTED rows become distinct (work, researcher); others go unchanged to `unresolved-mentions`.
  - Conservation invariant.
- `PairBuilder`:
  - Distinct researchers per work, a < b, self-pairs dropped.
  - Per window: weight = distinct works, first/last year, supporting work IDs in full, and a `ce1` edge ID.
  - Cross-check against J08 pairs mapped through ACCEPTED mentions.
- Windows are closed intervals. A null-year work is in no window and counted in the manifest.
- NODE INCLUSION RULE: r ∈ V_w iff r has ≥ 1 canonical authorship on a work in w. Unresolved mentions are never nodes.
- Metrics, with teamSize(k) = |R(k)| + U(k):
  - P = works.
  - C = distinct neighbors.
  - W = Σ (|R(k)| − 1).
  - T = Σ (teamSize − 1).
  - A = T/P.
  - M = max (teamSize − 1), with all tied work IDs.
  - unresolvedCoauthorSlots = T − W.
- Components: iterative min-label propagation; `maxIterations` fails closed.
- Shortest paths: multi-source BFS over a selected pair list, with min-ID parent tie-break. Status FOUND, ENDPOINT_NOT_IN_WINDOW, DIFFERENT_COMPONENT or BEYOND_MAX_DEPTH, plus per-hop supporting works.
- Coreness: batch peeling, bounded by maxRounds.
- Communities: weighted synchronous label propagation in spark-sql (no GraphX).
  - A node keeps its current label on a tie with the maximum.
  - Otherwise the tie-break is min sha2(seed:label), then the label.
  - Seed default 0, maxIterations default 20, with convergence recorded.
- Bridge metrics, against a supplied partition and against detected communities:
  - crossCommunityDegree and Weight, communitiesConnected, and participation 1 − Σ (k_s/k)².
  - Isolate gives null with ISOLATE; unassigned gives null with UNASSIGNED.
  - Stated limits.
- Outputs: Parquet under `<out>/run=<runId>/` (canonical-authorships, unresolved-mentions, coauthor-edges, researcher-metrics, components, communities, paths), then `collab-graph-run-manifest.json` written last with inputs, parameters, counts, file digests, invariants and evidence class.
- `CollabGraphJob.main` is the spark-submit CLI. The local runner `CollabGraphLocalRun` goes under src/test via `sparkAnalytics/Test/runMain`, because Provided Spark is not on the Compile/run classpath.
- Shuffle and checkpoint plan:
  - Shuffles: (1) mention ⋈ mapping, (2) distinct work×researcher, (3) pair aggregation by (window, a, b) with broadcast windows, (4) node metrics.
  - The adjacency is repartitioned by (window, src), persisted and checkpointed.
  - Reliable checkpoints after authorships and edges, and every 5 iterations.
  - Driver: `count()` plus the per-file digest list.
- Tests:
  - A LocalSparkSuite trait.
  - Known graphs: P4, triangle plus pendant, barbell, star, K4, two components, solo work, unresolved coauthors, null year, repeated researcher on one work, window edges.
  - Invariant specs, a JobRecorder no-collect spec, end-to-end S2 with the fixture mapping, and a determinism spec.
- Needs from other owners:
  - Orchestrator or human: rebase decision (R1).
  - hadoop-engineer: a J09 export over the J01 run bound by a real J11 run (unverified that one exists).
  - entity-resolution-engineer: `work-link-v1` and the unresolved-in-metrics rule.
  - domain-engineer: core contracts for outputs if Phase 7 must consume them through modules/core (`researcher-metrics-v1` cannot hold both partitions' bridge columns).
  - build-engineer: nothing required. GraphX is not recommended because its LPA tie order is nondeterministic.
  - test-engineer: independent expected values and adversarial fixtures under tests/**.
  - documentation-engineer: docs.

## 4. Risks

- R1: the baseline lacks Phase 5 entirely. Only the fixture path is buildable in the worktree, and later integration means merge conflicts in modules/spark.
- R2: ResolutionReader is POSIX only.
- R3: at baseline `WireEnum` is not Serializable (fixed in f4771b2). Shuffling a core record with an enum can fail, and the GraphExportReader MEMORY_AND_DISK persist is latently exposed.
- R4: build constraints. Fork, no -Xmx, Provided spark-sql, no mainClass, `checkScalaBoundary` pins deps, and sparkAnalytics is in `requiredTestProjects`.
- R5: no shared local-session helper.
- R6: Scala 2.12 limits.
- R7: no work-link contract, so the graph is DBLP-only and DBLP duplicates remain.
- R8: a REVOCATION_FAILED export is accepted by `open`.
- R9: S1 has no null-year authored work.

```text
COMMANDS RUN: git log/status/find/grep in the worktree; git -C ~/ScholarChain show 6b192f9:<path>, diff --stat, merge-base, log, grep; sha256sum of policy bytes. No sbt.
TEST RESULTS: none (read-only)
VALIDATION RESULTS: policy@6b192f9 sha256 = d537eacd…fe53 = Production.Accepted; 234cc8c ancestor of 6b192f9; build.sbt and project/* unchanged between them; no work-link contract at 6b192f9.
MANUAL ACTION REQUIRED: rebase decision; Spark-join vs researcher-level J09; DBLP-only scope confirmation.
BLOCKED-ON OWNER: none for SP-0
NEXT GATE: implementation in a session started inside /home/namkhanh/ScholarChain-phase06; known-graph tests, S2 sample run, sbt check, code-reviewer.
```
