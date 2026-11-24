# PHASE-06-LOCAL-PREP-01 — integration dependency record (orchestrator, PROPOSAL)

Principal case:

> accepted Phase 5 researcher/work decisions + Phase 4 authorship/pair evidence → canonical authorship → distinct canonical researcher teams → deduplicated weighted temporal graph → analytics and evidence readback

**Status: NOT RUN.** No consumer entry point exists yet: implementation is blocked in the main-checkout session (record 01, "Write-path blocker"). The rerun command below names the CLI that spark-engineer's SP-0 design proposes. It is **not implemented**, and it must be replaced with the implemented command after the worktree session.

| # | Dependency | Producer owner | Contract / artifact | Required revision | Observed | Consumer |
|---|---|---|---|---|---|---|
| D1 | Accepted researcher resolution run (authorship-v1 with researcherId, researcher-v1, researcher-membership-v1, researcher-count-v1, resolution-run-completion-v1) | hadoop-engineer (J11 run), semantics entity-resolution-engineer | `researcher-resolution-v1`, read by `ResolutionReader.open(spark, runDir, runId, snapshot)` | Policy sha256 `d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53`; code at commits `f4771b2` + `6b9f5c9` | Policy ACCEPTED and code present on local `main` (`6b192f9`, unpushed). **NOT IN BASELINE `234cc8c`.** The real J11 run directories (record 735: b2, 4e) were not opened by this order. | `ResolutionMappingSource` (proposed) |
| D2 | Phase 4 mention-level graph export over the **same** DBLP J01 run that D1 binds | hadoop-engineer | `graph-export-manifest-v1`, read by `GraphExportReader.open` | Upstream runId and snapshot equal to D1's DBLP_EXTRACT upstream | Reader at baseline. **A J09 export bound to a real J11 run's upstream: NOT VERIFIED TO EXIST.** The committed fixtures S1 and S2 are not bound to any J11 run. | `ExportInput` (proposed) |
| D3 | Canonical work identity / merge | entity-resolution-engineer (semantics), domain-engineer (code) | `work-link-v1` (only named in researcher-resolution-v1 L594) | Any accepted version | **NOT YET PUBLISHED.** v0 uses identity on the J09 workId, so the graph is DBLP-only (spark-engineer SP-0 R7). | `WorkCanonicalizer` |
| D4 | Rule for works with unresolved mentions in collaboration metrics | entity-resolution-engineer | Policy text (none exists) | Any accepted version | **NOT YET PUBLISHED.** The fixture uses `FX-UNRESOLVED-0` (record 02). | `CollabMetrics` |
| D5 | Downstream output contracts (edges, metrics, communities, bridges, paths, manifest) for Phase 7/8 | domain-engineer | `coauthor-edge-v1` exists; the others are none or insufficient (`researcher-metrics-v1` holds one community and one bridge score) | New versions | **PROPOSAL ONLY.** Spark-local Parquet schemas are labelled `collab-metrics-v1` DRAFT. | Storage loaders (Phase 7) |
| D6 | S3/EMR read of resolution runs | spark-engineer (new reader task), infra-engineer (EMR) | `ResolutionReader` is POSIX only (L42–46, L93–95) | — | **NOT IMPLEMENTED.** Local only. The bounded EMR run is outstanding and not authorized. | — |

Required supporting work IDs and provenance on every output row: graphRunId, metricVersion, exportRunId, exportUpstreamRunId, mappingRunId, mappingPolicyVersion (+ sha256), mappingKind (FIXTURE | RESOLUTION), and supporting work IDs per edge, max-team work, and path hop.

Proposed replay command (once D1 and D2 exist on a baseline containing Phase 5; **the CLI is not yet implemented**):

```
cd ~/ScholarChain-phase06 && sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 \
  "sparkAnalytics/Test/runMain scholarchain.spark.collab.CollabGraphLocalRun \
   --export <J09 export root bound to D1's upstream> \
   --resolution-run <J11 run dir> --resolution-run-id <run-…> --snapshot <snapshot> \
   --windows 2020-2020,2021-2021,2020-2021 --checkpoint-dir <dir> --out <dir>"
```

Expected assertions:
- `MAPPING_NOT_BOUND` is refused unless the upstream runId and snapshot match.
- Conservation: authorships = mapped + unresolved.
- Researcher pairs equal J08 pairs mapped through ACCEPTED mentions, with self-pairs dropped and duplicates removed.
- Σ C = 2|E| and Σ W = 2·Σweight for every window.
- C ≤ W ≤ T and M ≤ T for every node.
- No full-graph collect (JobRecorder).
- The manifest records the evidence class REAL_SAMPLE_DERIVED and the policy sha256 `d537eacd…`.

Acceptance evidence: the run manifest, invariant results, code-reviewer APPROVE, and a human acceptance record.
