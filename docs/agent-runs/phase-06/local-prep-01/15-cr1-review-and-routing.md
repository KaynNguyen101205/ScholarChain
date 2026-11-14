# CR-1 code-reviewer verdict and repair routing (orchestrator)

## CR-1 report (as returned, condensed by the orchestrator)

- **Verdict: REQUEST_CHANGES.**
- **Scope:** BE-1's build.sbt diff, plus all SP-1 files under `modules/spark/**/collab`.
- **Method:** read-only (Read, Grep, Glob). The reviewer ran no commands and observed no test output.

### Verified correct (no finding)

- The expected values in the module specs match records 02, 08 and 13.
- Graph semantics:
  - Per-(work, researcher) dedup.
  - Self-pairs dropped, canonical pair order.
  - Distinct-work weight and first/last year.
  - Closed windows; null year in no window.
  - Node inclusion rule.
  - Tied max works; M+1 kept separate from C.
- Algorithms:
  - Fail-closed components.
  - Coreness traced by hand.
  - Deterministic label propagation with nothing hardcoded.
  - Three distinct path statuses with per-hop evidence.
  - Participation and isolate convention.
  - Supplied and detected partitions labelled separately.
- FX-COMPLETE-WORK-0: applied and labelled fixture-only, U is never a node, and evidence is preserved.
- Driver: the only production collect is the digest list.
- Boundaries:
  - No Phase 5 import.
  - GraphExportReader unchanged.
  - No `modules/core` change; core212 only.
  - The build.sbt roots are Test only.

### Blocking findings

| ID | Severity | Finding | Owner |
|---|---|---|---|
| B1 | MEDIUM | An integrity-rejected mention row is dropped before the incomplete-work check, so its work stays INCLUDED with a truncated team. A work with all mentions rejected is INCLUDED with mentionCount 0. InputIntegritySpec locks this in: x3 is A, C, E; E is rejected YEAR_MISMATCH; x3 is asserted as team {A, C}, M = 1. This contradicts order §4 ("do not present the resolved subset as the true complete author team"). It is unreachable through GraphExportReader's stage-6 checks, but reachable through the public `CollabGraph.build`. | spark-engineer |
| B2 | MEDIUM | Row provenance is missing: 11 of 19 output tables carry only `graphRunId`, without the mapping kind, label, policy version or evidence class (CLAUDE.md provenance rule). The worst case is `semantic-summaries` (Phase 8 PROPOSAL text): no evidence class and no fixture-only qualifier, and WINDOW rows have empty evidenceWorkIds. | spark-engineer |
| B3 | MEDIUM | Fail-closed and report paths have no feature tests: component, coreness and path ITERATION_LIMIT; BEYOND_MAX_DEPTH; label propagation converged=false; INVARIANT_FAILED / READBACK_FAILED with CLI exit 1. | spark-engineer (module specs) |

### Non-blocking risks

| ID | Severity | Risk |
|---|---|---|
| N1 | LOW | `evidenceNote` says "real mention-level J09 rows" even for a SYNTHETIC J09 export with a fixture mapping. |
| N2 | LOW, latent | The FIXTURE label check is exact-match on the label only. A FIXTURE mapping can still carry the policyVersion `researcher-resolution-v1` or the production sha256. RESOLUTION mappings get no label or sha checks. |
| N3 | MEDIUM, scale | An idle coreness round raises k by 1 only. maxCorenessRounds 1000 and maxComponentIterations are not settable from the CLI. |
| N4 | LOW | `spark.sql.adaptive.autoBroadcastJoinThreshold` is unset. The broadcast invariant reads the plan before AQE, and the specs run with AQE off. |
| N5 | LOW (disclosed) | No team-size cap on the O(k²) team self-join or the J08 cross-check. |
| N6 | LOW | Duplicate path queries multiply paths and path-hops rows. |
| N7 | LOW | `held` and `release()` do nothing, reliable checkpoints are never cleaned up, ValidatedExport is never unpersisted, and manifests hold absolute paths. |
| N8 | LOW (disclosed) | `prepareSession` mutates the caller's session configuration. |
| N9 | LOW | The input manifest SHA-256 is taken from a second read, after validation. |
| N10 | LOW | The spec "manifest written last" does not test the write order. |

## Orchestrator routing decision

### B1 remedy (fixture scope, pending human confirmation)

- Under `FX-COMPLETE-WORK-0`, a work is also incomplete when any of its mention rows is rejected for integrity. Such a work is excluded entirely, with its own reason code, distinct from `INCOMPLETE_UNRESOLVED_MENTION`.
- Its rows stay in the evidence and rejected-records tables, and the excluded-work counts report it.
- A work whose mentions are all rejected is excluded, not INCLUDED with 0 mentions.
- **Basis:** order §4 explicitly says not to present a resolved subset as the complete team. Record 07 decision 4's rule excludes a whole work when its team cannot be fully resolved. This remedy is the conservative application of both.
- **Effect on accepted values:** none. The values in records 02, 08 and 13 are unchanged, because w1–w7 have no rejected mention.
- **Status:** an orchestrator implementation choice within the fixture-only rule, not a new human policy. It is listed for human confirmation, and the real policy remains D4 (record 14).

### Repair order

| Item | Action |
|---|---|
| B1, B2, B3 | Repaired by spark-engineer (SP-2) |
| N1, N2, N6 | Also routed to SP-2: small changes that harden provenance and correctness |
| N3, N4, N9, N10 | Routed to SP-2 as optional when cheap. Otherwise they are recorded as open risks. |
| N5, N7, N8 | Recorded as open risks for the real-scale run. Not repaired in local preparation. |

After SP-2: rerun `sparkAnalytics/test` and the local runs A and B, then the full `sbt check`, then code-reviewer CR-2.
