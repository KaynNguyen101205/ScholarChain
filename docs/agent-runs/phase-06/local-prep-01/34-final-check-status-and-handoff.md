# Final check, status and handoff for the second continuation (orchestrator)

Prepared for human acceptance review. **No human acceptance has been given.** Phase 5 and Phase 6 are still OPEN.

## Final `sbt check` (run 4), observed

- **Command:** `cd /home/namkhanh/ScholarChain-phase06 && timeout 9000 sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`
- **Timing:** started 2026-11-13T13:37:50-06:00 at load 3.34; ended 13:58:47.
- **Result: exit 0.** `[success] Total time: 1241 s`. 0 `*** FAILED` lines and 0 `[error]` or format errors. `checkScalaBoundary: 9 projects, 27 classpaths, clean`.
- **Log:** `full-check-4.out.txt`, SHA-256 `bf733388209808ceff6bb8883cf843ef1223571d507a8df4d9395916a45a1f75`.
- **Tests per project (markTestRun):**

  | Project | Tests | Result |
  |---|---|---|
  | contractTests | 912 | Passed |
  | core | 1737 | Passed |
  | core212 | 1737 | Passed |
  | hadoop | 1980 | Passed |
  | sparkAnalytics | 290 | Passed |
  | entityResolution, rag, services, storage | 0 | Passed |

  sparkAnalytics' 290 tests are spark-engineer's 224 module tests and test-engineer's 66 adversarial tests.
- **Marker:** `markTestRun` wrote `.claude/.last-test-run` at 13:58:46. It was never written by hand.
- **Tree check:** after the run, the tree was byte-identical to `32-frozen-tree.sha256` (`diff` empty). No source file is newer than the marker.
- **Earlier runs:**
  - Run 2 was cancelled; it had one intermittent baseline hadoop failure (record 26).
  - Run 3 was cancelled with no failures (record 28).
  - In run 4 the `OrcidCandidateBoundarySpec` intermittent did not recur. It stays undiagnosed and is owned by hadoop-engineer.

## Review status

**CR-5: APPROVE** (record 33), on the frozen tree. The review chain was:

| Review | Verdict | Where repaired |
|---|---|---|
| CR-1 | REQUEST_CHANGES | SP-2 |
| CR-2 | APPROVE, F1–F6 | SP-3, after TE-2 reproduced F1 |
| CR-3 | REQUEST_CHANGES | SP-4 and TE-3 |
| CR-4 | REQUEST_CHANGES | SP-5, TE-4 and SP-6 |
| CR-5 | APPROVE | — |

Findings still open, all non-blocking:
- N-h: the non-ASCII test depends on the host locale.
- N-i: no refusal test under an odd path.
- N-j: the work-inclusion schema changed under the unchanged `collab-metrics-v0` label.
- N-l: a nit.
- Earlier scale and cleanup risks: CR-1 N3 (partial), N5, N7, N8 and N9.

## Fixture-policy contract (consistent in code, manifest, tests and records 21/33)

| Field | Value |
|---|---|
| Rule | `FX-COMPLETE-WORK-1`, superseding `FX-COMPLETE-WORK-0` (record 08). The w1–w7 results are identical under both. |
| Status | `FIXTURE_RULE_SELECTED_BY_CONTINUATION_2026-11-13 (record 21); NOT_ACCEPTED_REAL_DATA_POLICY; real rule PENDING (D4, entity-resolution-engineer)` |
| R1 | A work with at least one integrity-rejected mention **row** (null IDs included) is excluded entirely. |
| R2 | A work with at least one mention whose mapping is UNRESOLVED, CONFLICT, REJECTED or UNCOVERED is excluded entirely. |
| R3 | A work with zero mention rows of any validity is excluded as `NO_AUTHOR_MENTIONS`. This is the orchestrator's literal reading of the order (record 26), listed for human review. |
| R4 | The primary reason follows this precedence: integrity, then unresolved, conflict, mapping-rejected, uncovered, no mentions. |
| R5 | `exclusionReasons` holds every applicable reason, in order. It also carries the per-reason distinct mention IDs, per-class distinct counts, a row count and a null-ID row count. Every evidence and rejected row is kept. |
| R6 | A valid single-author work is INCLUDED, and an isolated researcher is a node (G on w6). |

## Integration ledger

Record 22 is unchanged by this record. Gates G1–G6 remain **all OPEN**:
- G1, reader/adapter: NOT IN BASELINE.
- G2, upstream-bound mapping plus export: NOT AVAILABLE.
- G3, `work-link-v1`: NOT PUBLISHED.
- G4, the real incomplete-work policy: NOT PUBLISHED.
- G5, shared output contracts: PROPOSAL ONLY.
- G6, S3/EMR: NOT AUTHORIZED.

Every manifest stamps `integration.openGates` G1–G6 and an `integrationLevel` that is never "integrated". With REAL input, the fixture rule is refused unless the run is explicitly authorized; with authorization the run is stamped NARROW_REAL_INPUT, together with its limitations.

## What Phase 7 may consume

Phase 7 may consume only a **proposal-level, fixture-only** output, pinned exactly. **It is not an accepted shared contract (G5).**

| Item | Value |
|---|---|
| Producer source | The uncommitted worktree tree pinned by `32-frozen-tree.sha256` (`6f676bc324dae0e997d7a1b7c4d2832667805dff527828e02771b4a9e706e7d3`) on base `234cc8ccafaa29a6a35791bcc91c0465b687d8df`. There is no commit until a human orders one. |
| Schema label | `collab-metrics-v0`, DRAFT, Spark-local. Because of N-j, pin a run, not the label. |
| Run A, SYNTHETIC, 19 tables | `modules/spark/target/phase06-local-run/synthetic/run=run-00000000000000000000000000060690/collab-graph-run-manifest.json`, SHA-256 `4766224faaaf3c15859626aa1fdea731864a2814b3fb9a79a44f0e0c5d460537` |
| Run B, SYNTHETIC_DERIVED, 18 tables (no `partition-comparison`) | `modules/spark/target/phase06-local-run/s2/run=run-00000000000000000000000000060691/collab-graph-run-manifest.json`, SHA-256 `61b90ae875be24ecf384754465fbae33d9f404bddf4d6cf5f0abfda8b2066722` |
| Read path | Only `scholarchain.spark.collab.CollabOutputs.readVerified`. It refuses non-COMPLETE status, unlisted or missing files and directories, changed bytes, schema, row-count and provenance mismatch, symlinks and glob paths. The unverified `read` is not a consumer path. |
| Stated limits | The manifest is unsigned. A file changed then restored between the two digest passes is not detected. Materialization cost. Symlink checks run on the local FS only. Odd-path coverage is local FS only. |
| Not permitted | Treating any value as a real researcher or collaboration result; treating the schema as accepted; loading into Neptune or DynamoDB as production data. |

The run outputs live under `target/`, which is build output and not committed. A Phase 7 consumer should regenerate them with the recorded commands (records 31 and 29) and compare the manifest hashes, or a human should decide how to preserve them.

## HQ handoff

- **Completed local preparation (fixture evidence only).**
  - The Phase 6 Spark collaboration-graph pipeline is implemented in `modules/spark` (Scala 2.12, core212). It covers:
    - canonical authorship and pairs;
    - closed time windows;
    - P/C/T/A/M/W metrics with tied works;
    - components, paths, coreness, label-propagation communities and bridge metrics;
    - temporal comparison;
    - provenance on all tables;
    - a fail-closed verified publish and read.
  - Records 02, 08 and 13 hold in every window.
  - There are 290 module and adversarial tests.
  - The full `sbt check` passed (exit 0), and CR-5 approved.
- **Reader hardening.**
  - The F1 `_x=1` bypass was **reproduced by execution**, then repaired structurally.
  - Also reproduced and repaired: F1b, P1, P2, B2 and N-g.
  - Each repair has a regression test, and mutation runs show each test fails without its fix.
- **Pending integration.** G1–G6 are all open. Real canonical analytics needs, at minimum, accepted Phase 5 (G1/G2), `work-link-v1` (G3), the real incomplete-work policy (G4) and accepted output contracts (G5). EMR (G6) needs separate authorization.
- **For human review:**
  - the R3 literal reading;
  - the fixture rules R1–R6, selected by the continuation, not accepted policy;
  - open findings N-h, N-i, N-j and N-l;
  - how to preserve the run artifacts.
- **Not done:** no commit, push, merge or rebase; no AWS; no paid calls; no data acquisition. `~/ScholarChain` was not touched.
