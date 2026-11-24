# Record 42: local commit proposal for integration-02 (orchestrator)

**Authority:** record 41, the owner's acceptance. It authorizes **preparing** this proposal only. Nothing is staged or committed until the owner approves it. No push.

## Parent and scope

| Item | Value |
|---|---|
| Parent | `b8d56b0521e9d3559d5b7f8623dd1fe67e3408d4` (HEAD of `phase-06-integration-local`); index empty at proposal time |
| Total proposed paths | **225** |
| A. Source | **21** paths: 9 modified and 12 added. This is exactly the accepted snapshot `16-g4-refrozen-files.sha256` (`6218336e…d8b`). |
| B. Evidence | **201** paths, all added, under `docs/agent-runs/phase-06/integration-02/`: records 00–40 and `logs/**`, including the historical inventories 25, 28, 31, 34, 37, 38 and 40, unchanged. |
| C. Later decision and proposal records | **3** added paths: record 41 (owner acceptance, verbatim), record 42 (this proposal) and record 43 (pins) |
| Excluded | `docs/agent-runs/phase-06/integration-01/commit.txt`. It stays untracked and byte-identical (`512d87f5…a1d4`), as preserved by owner order. All `target/` output (graph runs, J09 exports, fixture runs, logs under target) is git-ignored. Any other path is excluded. |

**Totals:**
- Status: 9 `M` + 216 `A` = 225.
- Pins: record 43 pins all 223 files of A + B + record 41, i.e. every proposed file except records 42 and 43. Record 42's hash is reported with the proposal, and record 43's hash is given there too. No file pins itself.

## Proposed commit message (no attribution footer unless the owner asks for one)

```
phase-06 spark-engineer: G4 resolved-pair policy, iteration-stats repair and edge-evidence R4 (local)

Adds the owner-authorized Spark-local G4-RESOLVED-PAIRS-v0 policy (resolved-pair subset per DBLP work;
unresolved endpoints exclude only their pairs; whole-work exclusion on integrity-rejected J08 pair
rows; canonical self-pairs dropped; within-work consolidation), the SP-G4-3 IterationState
plan-statistics repair, the Spark-local edge-evidence-v0 representation and the exhaustive R4
verifier, recorded in the local DRAFT manifest collab-graph-run-manifest-v3-g4. FX-COMPLETE-WORK-1
unchanged. Additive completionSha256 on the Phase 5 ResolutionReader.

Owner acceptance: docs/agent-runs/phase-06/integration-02/41 (LOCAL only).
Source snapshot 16-g4-refrozen-files.sha256 6218336e...0d8b; sbt check EXIT 0 (log 18), 3
historical-artifact cancellations. Record 15 item 4 satisfied only under the fixture exceptions of
records 29 and 35 (CR-BYTE-2 CONFIRM, record 39); whole-file byte identity not met.
Attempt 2 accepted as single-execution local evidence: B2 280 edges / weight 281, R4 280/280;
4e 14 edges / weight 14, R4 14/14. Dependent execution preceded the byte decisions (process finding
preserved). Limits: AQE-off only, no EMR readiness; parsed-JSON manifest comparison; evidence-row
recount gap; R4 edge-evidence-v0 only (GraphEdge/sev1 open); metric tables not independently
verified; no entity-resolution-engineer review; CR-6 F1-F7, G3/G5 and shared contracts open.
```

## Hash verification plan (for an approved staging; nothing done before approval)

1. Confirm HEAD = `b8d56b0521e9d3559d5b7f8623dd1fe67e3408d4` and the index is empty.
2. Re-verify the pin files and records against their pinned values. Stop on any difference.
   - `sha256sum -c 43-commit-proposal-pins.sha256` → 223/223.
   - Record 42 and record 43 against the owner-pinned values.
   - The historical inventories (`16`, `25`, `28`, `31`, `34`, `37`, `38`, `40`) still verify.
   - `integration-01/commit.txt` = `512d87f5…a1d4`.
3. Confirm the worktree change set equals the 225 literal paths plus the excluded `integration-01/commit.txt`.
4. Stage only the 225 literal paths, one `git add -- <path>` each.
5. Verify the staged set before the commit:
   - `git diff --cached --name-status` shows exactly 9 `M` and 216 `A`;
   - every staged blob's SHA-256 (`git cat-file blob :<path> | sha256sum`) equals its pin (record 43; records 42 and 43 by their approved hashes);
   - nothing else is staged.
6. Run the staged whitespace check (`git diff --cached --check`) and confirm it shows exactly the findings below, which need the owner's authorization.
7. Commit with the approved message. Confirm a single parent `b8d56b0`, then verify the committed blobs against the pins.

## Exceptions requiring owner awareness

- **Whitespace.**
  - The 21 source files have 0 findings.
  - The evidence has **1,083 trailing-whitespace findings in 15 verbatim captured logs, diffs and reports**, with no end-of-file findings:

    | Count | File |
    |---|---|
    | 373 | `logs/18-sbt-check.log` |
    | 126 | `logs/g4-iter/40-gate-3-teoNZT.log` |
    | 126 | `logs/g4-iter/37-gate-1.log` |
    | 125 | `logs/g4/20-gate-1.log` |
    | 125 | `logs/g4/10-gate.log` |
    | 93 | `logs/g4-iter/39-gate-2.log` |
    | 43 | `logs/te-g4/03-gate-1.log` |
    | 26 | `16-g4-refrozen.diff` |
    | 22 | `11-g4-frozen.diff` |
    | 17 | `04-g4-impl.diff` |
    | 2 | `logs/te-g4-2/dump-b2.log` |
    | 2 | `logs/te-g4-2/dump-4e.log` |
    | 1 | `logs/g4-iter/36-content-compare-1.log` |
    | 1 | `logs/g4-iter/31-regression-after-fix-1.log` |
    | 1 | `17-sp-g4-iteration-repair-report.md` |

  - These are captured bytes and must not be altered. They need explicit owner authorization, as in the earlier Phase 6 commits.
- **Size and content.**
  - About 4.6 MB of evidence. The largest file is `logs/18-sbt-check.log` (1.13 MB). There are no binary archives, jars or Parquet files.
  - The evidence includes read-only diagnostic scripts (`.py`, `.java`, `.sh`, `.scala` under `logs/**`), which no build runs.
  - The logs contain absolute local paths, as earlier committed evidence does.
  - No path is git-ignored. A pattern scan found no credential patterns and no personal email.

## A. Source paths (21)

| Status vs parent | Path | Owner | SHA-256 |
|---|---|---|---|
| M | `modules/spark/src/main/scala/scholarchain/spark/ResolutionReader.scala` | spark-engineer | `5c7b707ca694e241b7fe3af8b3216a8bb699e4688f99cc4e6dabe9ca47e3a15b` |
| A | `modules/spark/src/main/scala/scholarchain/spark/collab/CollabEdgeEvidenceVerifier.scala` | spark-engineer | `0c0729aceda37f070283e0c7fb2e69e28149a3a76e457eba27d40fba1a680a32` |
| M | `modules/spark/src/main/scala/scholarchain/spark/collab/CollabGraph.scala` | spark-engineer | `b6d54b46723eb627db29ab78df3747a72763d90ca3f696f3f61a7c6c61602339` |
| M | `modules/spark/src/main/scala/scholarchain/spark/collab/CollabGraphJob.scala` | spark-engineer | `873a137a048068ea07ac88b1b98a45e9e41af4034a04f3597e15e49f7b785109` |
| M | `modules/spark/src/main/scala/scholarchain/spark/collab/CollabModel.scala` | spark-engineer | `c596c69e45a811466498e18ddf93c32bc1a0a2f1511b5e427d40d6a0a120bb2d` |
| M | `modules/spark/src/main/scala/scholarchain/spark/collab/CollabOutputs.scala` | spark-engineer | `2822e7b8775ace5d01f7bc3b4943f9fdb096b6375a3ad8bd8c36592562168873` |
| A | `modules/spark/src/main/scala/scholarchain/spark/collab/G4Manifest.scala` | spark-engineer | `8e9f746d64c1f12efd11735daff71087bc65193ef377c3b35cf6c54183d8fe9f` |
| M | `modules/spark/src/main/scala/scholarchain/spark/collab/GraphAlgorithms.scala` | spark-engineer | `0739d8b50541eab9acccb7bb226811d2abe34729264949f4aea41c120c423fc5` |
| A | `modules/spark/src/main/scala/scholarchain/spark/collab/IncompleteWorkPolicy.scala` | spark-engineer | `db070e047802a52911c62919ab07afa314c00fb7955ef3eb46414cf69c28f7fa` |
| M | `modules/spark/src/main/scala/scholarchain/spark/collab/MappingContent.scala` | spark-engineer | `1350ca30fd90e0f89ac0e5950db673ed2520fbaa9ba161d28386b3cbb4985cf4` |
| M | `modules/spark/src/main/scala/scholarchain/spark/collab/MentionMapping.scala` | spark-engineer | `365a224990c00902471065e17b0827f5ba16dd033a25906adb3ea1ff4d57eb5a` |
| M | `modules/spark/src/main/scala/scholarchain/spark/collab/ResolutionMappingSource.scala` | spark-engineer | `6f22c613e107c862ac7bda047321e048d3f64335cc14aa6ff1232fd7c39c5f9c` |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/CollabEdgeEvidenceVerifierLocalRun.scala` | spark-engineer | `e54bc6b0e7ca13352f257380f789ebee091920797061d77f834abec28d836b80` |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/DeepIterationSpec.scala` | spark-engineer | `eafc645ed6ce151158c0808c2697465057fc6cf9650d7d522fe0680b7cab50b4` |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/EdgeEvidenceVerifierSpec.scala` | spark-engineer | `abde7607fbba108399b39cccb26260742fc6762fe30ac24a3244300a51a9721b` |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/G4RepairSpec.scala` | spark-engineer | `6998cd41899111667fe2bda174463d068d4912a576c0ea1dbec143649cd5d56a` |
| A | `modules/spark/src/test/scala/scholarchain/spark/collab/G4ResolvedPairsSpec.scala` | spark-engineer | `bf74d7144860e0b849e5c4b7f3359ea2ccf50b14700c85d25676970b57101809` |
| A | `tests/adversarial/spark/src/test/scala/scholarchain/spark/adversarial/g4/TeG4ManifestSpec.scala` | test-engineer | `49559cc39de6b6253472f40a759c1df09352600fb42c0f476f00186386c67431` |
| A | `tests/adversarial/spark/src/test/scala/scholarchain/spark/adversarial/g4/TeG4PolicySpec.scala` | test-engineer | `2efa2e9c8e016911b03e63a4a7709d3e938d9ca2030acc07f1729bded5500a3e` |
| A | `tests/adversarial/spark/src/test/scala/scholarchain/spark/adversarial/g4/TeG4R4VerifierSpec.scala` | test-engineer | `c02b8a988d8c956ae2758fbcc41daed60138258514c1fb1f5d110db3eff5cde3` |
| A | `tests/adversarial/spark/src/test/scala/scholarchain/spark/adversarial/g4/TeG4Support.scala` | test-engineer | `4c3b013c3ee97ead97317273ee0ffa00074bdbf02f55c0e23687eefd63cad7a1` |

## B. Evidence paths (201) and C. later decision and proposal records (3)

All are added. Pins for every path except records 42 and 43 are in `43-commit-proposal-pins.sha256`.

```
B docs/agent-runs/phase-06/integration-02/00-order.txt
B docs/agent-runs/phase-06/integration-02/01-checkpoint.md
B docs/agent-runs/phase-06/integration-02/02-sp-g4-order.txt
B docs/agent-runs/phase-06/integration-02/03-sp-g4-report.md
B docs/agent-runs/phase-06/integration-02/04-g4-impl-files.sha256
B docs/agent-runs/phase-06/integration-02/04-g4-impl.diff
B docs/agent-runs/phase-06/integration-02/05-te-g4-order.txt
B docs/agent-runs/phase-06/integration-02/06-cr-g4-order.md
B docs/agent-runs/phase-06/integration-02/07-cr-g4-report.md
B docs/agent-runs/phase-06/integration-02/08-te-g4-report.md
B docs/agent-runs/phase-06/integration-02/09-sp-g4-repair-order.txt
B docs/agent-runs/phase-06/integration-02/10-sp-g4-repair-report.md
B docs/agent-runs/phase-06/integration-02/11-g4-frozen-files.sha256
B docs/agent-runs/phase-06/integration-02/11-g4-frozen.diff
B docs/agent-runs/phase-06/integration-02/12-freeze-and-cohort-order.txt
B docs/agent-runs/phase-06/integration-02/13-cr-g4-rereview-report.md
B docs/agent-runs/phase-06/integration-02/14-sp-g4-cohort-attempt1-report.md
B docs/agent-runs/phase-06/integration-02/15-sp-g4-iteration-repair-order.txt
B docs/agent-runs/phase-06/integration-02/16-g4-refrozen-files.sha256
B docs/agent-runs/phase-06/integration-02/16-g4-refrozen.diff
B docs/agent-runs/phase-06/integration-02/16-resume-and-refreeze.md
B docs/agent-runs/phase-06/integration-02/17-sp-g4-iteration-repair-report.md
B docs/agent-runs/phase-06/integration-02/19-cr-g4-iter-report.md
B docs/agent-runs/phase-06/integration-02/20-sp-g4-cohort-attempt2-order.txt
B docs/agent-runs/phase-06/integration-02/21-sp-g4-cohort-attempt2-report.md
B docs/agent-runs/phase-06/integration-02/22-te-g4-result-check-order.txt
B docs/agent-runs/phase-06/integration-02/23-te-g4-2-report.md
B docs/agent-runs/phase-06/integration-02/24-acceptance-package.md
B docs/agent-runs/phase-06/integration-02/25-evidence-inventory.sha256
B docs/agent-runs/phase-06/integration-02/26-owner-decisions-byte-diagnostic-order.txt
B docs/agent-runs/phase-06/integration-02/27-byte-diagnostic.md
B docs/agent-runs/phase-06/integration-02/28-byte-diag-evidence.sha256
B docs/agent-runs/phase-06/integration-02/29-owner-decision-byte-exception.txt
B docs/agent-runs/phase-06/integration-02/30-byte-exception-exact-check.md
B docs/agent-runs/phase-06/integration-02/31-byte-exception-evidence.sha256
B docs/agent-runs/phase-06/integration-02/32-cr-byte-review.md
B docs/agent-runs/phase-06/integration-02/33-acceptance-package-update.md
B docs/agent-runs/phase-06/integration-02/34-evidence-inventory.sha256
B docs/agent-runs/phase-06/integration-02/35-owner-decision-dependent-metadata.txt
B docs/agent-runs/phase-06/integration-02/36-dependent-metadata-check-and-compliance.md
B docs/agent-runs/phase-06/integration-02/37-dependent-metadata-evidence.sha256
B docs/agent-runs/phase-06/integration-02/38-evidence-inventory.sha256
B docs/agent-runs/phase-06/integration-02/39-cr-byte-2-review.md
B docs/agent-runs/phase-06/integration-02/40-cr-byte-2-evidence.sha256
C docs/agent-runs/phase-06/integration-02/41-owner-acceptance-integration-02.txt
B docs/agent-runs/phase-06/integration-02/logs/18-sbt-check.log
B docs/agent-runs/phase-06/integration-02/logs/18-sbt-check.pins-after.txt
B docs/agent-runs/phase-06/integration-02/logs/18-sbt-check.pins-before.txt
B docs/agent-runs/phase-06/integration-02/logs/attempt2/30-b2-graph-1.log
B docs/agent-runs/phase-06/integration-02/logs/attempt2/31-b2-r4-1.log
B docs/agent-runs/phase-06/integration-02/logs/attempt2/32-4e-graph-1.log
B docs/agent-runs/phase-06/integration-02/logs/attempt2/33-4e-r4-1.log
B docs/agent-runs/phase-06/integration-02/logs/attempt2/4e-r4-verification-summary.json
B docs/agent-runs/phase-06/integration-02/logs/attempt2/b2-r4-verification-summary.json
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/checksum-lists/post-core.norm
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/checksum-lists/post-core.sha256
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/checksum-lists/post-s2.norm
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/checksum-lists/post-s2.sha256
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/checksum-lists/post-w7.norm
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/checksum-lists/post-w7.sha256
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/checksum-lists/post2-core.norm
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/checksum-lists/post2-core.sha256
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/checksum-lists/post2-s2.norm
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/checksum-lists/post2-s2.sha256
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/checksum-lists/post2-w7.norm
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/checksum-lists/post2-w7.sha256
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/checksum-lists/pre-core.norm
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/checksum-lists/pre-core.sha256
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/checksum-lists/pre-s2.norm
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/checksum-lists/pre-s2.sha256
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/checksum-lists/pre-w7.norm
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/checksum-lists/pre-w7.sha256
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/classify.txt
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/core-post-vs-post2.json
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/core-pre-vs-post.json
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/parquet-1.13.1-encodings-javap.txt
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/s2-post-vs-post2.json
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/s2-pre-vs-post.json
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/tools/classify.py
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/tools/pairdiff.py
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/w7-post-vs-post2.json
B docs/agent-runs/phase-06/integration-02/logs/byte-diag/w7-pre-vs-post.json
B docs/agent-runs/phase-06/integration-02/logs/byte-exception-check/core-post-vs-post2.exact.json
B docs/agent-runs/phase-06/integration-02/logs/byte-exception-check/core-pre-vs-post.exact.json
B docs/agent-runs/phase-06/integration-02/logs/byte-exception-check/core-pre-vs-post2.exact.json
B docs/agent-runs/phase-06/integration-02/logs/byte-exception-check/exactcheck.py
B docs/agent-runs/phase-06/integration-02/logs/byte-exception-check/negative-controls.txt
B docs/agent-runs/phase-06/integration-02/logs/byte-exception-check/s2-post-vs-post2.exact.json
B docs/agent-runs/phase-06/integration-02/logs/byte-exception-check/s2-pre-vs-post.exact.json
B docs/agent-runs/phase-06/integration-02/logs/byte-exception-check/s2-pre-vs-post2.exact.json
B docs/agent-runs/phase-06/integration-02/logs/byte-exception-check/summary.txt
B docs/agent-runs/phase-06/integration-02/logs/byte-exception-check/w7-post-vs-post2.exact.json
B docs/agent-runs/phase-06/integration-02/logs/byte-exception-check/w7-pre-vs-post.exact.json
B docs/agent-runs/phase-06/integration-02/logs/byte-exception-check/w7-pre-vs-post2.exact.json
B docs/agent-runs/phase-06/integration-02/logs/cr-byte-2/checksum-lists-reverify.txt
B docs/agent-runs/phase-06/integration-02/logs/dependent-metadata-check/core-post-vs-post2.dep.json
B docs/agent-runs/phase-06/integration-02/logs/dependent-metadata-check/core-pre-vs-post.dep.json
B docs/agent-runs/phase-06/integration-02/logs/dependent-metadata-check/core-pre-vs-post2.dep.json
B docs/agent-runs/phase-06/integration-02/logs/dependent-metadata-check/depcheck.py
B docs/agent-runs/phase-06/integration-02/logs/dependent-metadata-check/negative-controls.txt
B docs/agent-runs/phase-06/integration-02/logs/dependent-metadata-check/s2-post-vs-post2.dep.json
B docs/agent-runs/phase-06/integration-02/logs/dependent-metadata-check/s2-pre-vs-post.dep.json
B docs/agent-runs/phase-06/integration-02/logs/dependent-metadata-check/s2-pre-vs-post2.dep.json
B docs/agent-runs/phase-06/integration-02/logs/dependent-metadata-check/summary.txt
B docs/agent-runs/phase-06/integration-02/logs/dependent-metadata-check/w7-post-vs-post2.dep.json
B docs/agent-runs/phase-06/integration-02/logs/dependent-metadata-check/w7-pre-vs-post.dep.json
B docs/agent-runs/phase-06/integration-02/logs/dependent-metadata-check/w7-pre-vs-post2.dep.json
B docs/agent-runs/phase-06/integration-02/logs/g4-iter/30-regression-before-fix-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4-iter/31-regression-after-fix-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4-iter/32-mutation-fix-reverted-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4-iter/33-fixture-runs-pre-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4-iter/34-fixture-runs-post-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4-iter/35-fixture-runs-post2-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4-iter/36-content-compare-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4-iter/36-content-compare-2.log
B docs/agent-runs/phase-06/integration-02/logs/g4-iter/36-content-compare-3.log
B docs/agent-runs/phase-06/integration-02/logs/g4-iter/37-gate-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4-iter/38-fmt-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4-iter/39-gate-2.log
B docs/agent-runs/phase-06/integration-02/logs/g4-iter/40-gate-3-teoNZT.log
B docs/agent-runs/phase-06/integration-02/logs/g4-iter/GraphAlgorithms.fixed.scala
B docs/agent-runs/phase-06/integration-02/logs/g4-iter/compare-content.scala
B docs/agent-runs/phase-06/integration-02/logs/g4-iter/content-compare.txt
B docs/agent-runs/phase-06/integration-02/logs/g4-iter/fixture-runs.sh
B docs/agent-runs/phase-06/integration-02/logs/g4-iter/manifest-compare.txt
B docs/agent-runs/phase-06/integration-02/logs/g4/00-compile-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4/00-compile-2.log
B docs/agent-runs/phase-06/integration-02/logs/g4/00-compile-3.log
B docs/agent-runs/phase-06/integration-02/logs/g4/00-compile-4.log
B docs/agent-runs/phase-06/integration-02/logs/g4/01-test-compile-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4/02-new-specs-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4/03-fmt.log
B docs/agent-runs/phase-06/integration-02/logs/g4/10-gate.log
B docs/agent-runs/phase-06/integration-02/logs/g4/11-inventory.sha256
B docs/agent-runs/phase-06/integration-02/logs/g4/12-compile-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4/13-test-compile-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4/13-test-compile-2.log
B docs/agent-runs/phase-06/integration-02/logs/g4/14-repair-spec-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4/15-fmt-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4/20-gate-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4/21-mutation-r-pre.sha256
B docs/agent-runs/phase-06/integration-02/logs/g4/21-mutation-r-run.log
B docs/agent-runs/phase-06/integration-02/logs/g4/22-final-confirm-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4/mutate-r.py
B docs/agent-runs/phase-06/integration-02/logs/g4/mutate.py
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-M1-policy-keep-unresolved-endpoint.log
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-M10-r1-policy-ignored-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-M10-r1-policy-ignored-2.log
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-M11-r1-no-mention-class-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-M12-r1-no-excluded-code-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-M13-r2-failing-table-truncated-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-M14-r3-pin-not-compared-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-M15-r3-pin-not-recorded-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-M16-r3-reader-sha-of-other-bytes-1.log
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-M2-policy-keep-canonical-self-pair.log
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-M3-policy-no-within-work-consolidation.log
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-M4-verifier-no-weight-check.log
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-M5-verifier-no-row-lineage-check.log
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-M6-verifier-no-j08-pair-check.log
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-M7-verifier-zero-edges-pass.log
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-M8-verifier-no-missing-evidence-check.log
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-M9-verifier-no-window-year-check.log
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-pre.sha256
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-r-summary.txt
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-run.log
B docs/agent-runs/phase-06/integration-02/logs/g4/mutation-summary.txt
B docs/agent-runs/phase-06/integration-02/logs/manifest-crc-check/core-post-vs-post2.manifest.json
B docs/agent-runs/phase-06/integration-02/logs/manifest-crc-check/core-pre-vs-post.manifest.json
B docs/agent-runs/phase-06/integration-02/logs/manifest-crc-check/core-pre-vs-post2.manifest.json
B docs/agent-runs/phase-06/integration-02/logs/manifest-crc-check/manifestcmp.py
B docs/agent-runs/phase-06/integration-02/logs/manifest-crc-check/s2-post-vs-post2.manifest.json
B docs/agent-runs/phase-06/integration-02/logs/manifest-crc-check/s2-pre-vs-post.manifest.json
B docs/agent-runs/phase-06/integration-02/logs/manifest-crc-check/s2-pre-vs-post2.manifest.json
B docs/agent-runs/phase-06/integration-02/logs/manifest-crc-check/summary.txt
B docs/agent-runs/phase-06/integration-02/logs/manifest-crc-check/w7-post-vs-post2.manifest.json
B docs/agent-runs/phase-06/integration-02/logs/manifest-crc-check/w7-pre-vs-post.manifest.json
B docs/agent-runs/phase-06/integration-02/logs/manifest-crc-check/w7-pre-vs-post2.manifest.json
B docs/agent-runs/phase-06/integration-02/logs/sp-g4-2-attempt1/30-b2-graph-1.log
B docs/agent-runs/phase-06/integration-02/logs/sp-g4-2-attempt1/fingerprint.sh
B docs/agent-runs/phase-06/integration-02/logs/sp-g4-2-attempt1/oracle-4e.txt
B docs/agent-runs/phase-06/integration-02/logs/sp-g4-2-attempt1/oracle-b2.txt
B docs/agent-runs/phase-06/integration-02/logs/sp-g4-2-attempt1/oracle.py
B docs/agent-runs/phase-06/integration-02/logs/sp-g4-2-attempt1/peel-sim-4e.txt
B docs/agent-runs/phase-06/integration-02/logs/sp-g4-2-attempt1/peel-sim-b2.txt
B docs/agent-runs/phase-06/integration-02/logs/sp-g4-2-attempt1/peel-sim.py
B docs/agent-runs/phase-06/integration-02/logs/te-g4-2/01-export-cp.log
B docs/agent-runs/phase-06/integration-02/logs/te-g4-2/Dump.java
B docs/agent-runs/phase-06/integration-02/logs/te-g4-2/authcheck.log
B docs/agent-runs/phase-06/integration-02/logs/te-g4-2/authcheck.py
B docs/agent-runs/phase-06/integration-02/logs/te-g4-2/dump-4e.log
B docs/agent-runs/phase-06/integration-02/logs/te-g4-2/dump-b2.log
B docs/agent-runs/phase-06/integration-02/logs/te-g4-2/mutate.log
B docs/agent-runs/phase-06/integration-02/logs/te-g4-2/mutate.py
B docs/agent-runs/phase-06/integration-02/logs/te-g4-2/recompute-4e.json
B docs/agent-runs/phase-06/integration-02/logs/te-g4-2/recompute-4e.log
B docs/agent-runs/phase-06/integration-02/logs/te-g4-2/recompute-b2.json
B docs/agent-runs/phase-06/integration-02/logs/te-g4-2/recompute-b2.log
B docs/agent-runs/phase-06/integration-02/logs/te-g4-2/recompute.py
B docs/agent-runs/phase-06/integration-02/logs/te-g4/01-test-compile-1.log
B docs/agent-runs/phase-06/integration-02/logs/te-g4/02-new-specs-1.log
B docs/agent-runs/phase-06/integration-02/logs/te-g4/03-gate-1.log
B docs/agent-runs/phase-06/integration-02/logs/te-g4/04-scalafmt-1.log
C docs/agent-runs/phase-06/integration-02/42-commit-proposal.md
C docs/agent-runs/phase-06/integration-02/43-commit-proposal-pins.sha256
```
