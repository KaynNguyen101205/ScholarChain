# HE-J09-1 report (hadoop-engineer), phase-06 integration-01

```text
STATUS: COMPLETE (both cohorts produced and verified). One condition is outside what this order allowed: no existing runnable read-back entry point exists for the J09 reader. See READ-BACK.
OWNER: hadoop-engineer
WORK ORDER: HE-J09-1 (orchestrator record 02; owner authorization record 00 task A)
FILES CREATED (all ignored target output, under /home/namkhanh/ScholarChain-phase06-integration/modules/hadoop/target/phase06-int/j09/):
  he-j09-report.md (this report)
  b2/runs/snapshot=2026-10-03/run=run-6e09000000000000000000000000b201/** (J09 run dir, created by the runner)
  b2/logs/{child.stdout.txt,child.stderr.txt,jvm-tmp/}
  4e/runs/snapshot=2026-10-03/run=run-6e090000000000000000000000004e01/** (J09 run dir, created by the runner)
  4e/logs/{child.stdout.txt,child.stderr.txt,jvm-tmp/}
  logs-orchestrator-visible/01..11-*.log, bind.py, xcheck.py
FILES MODIFIED: none. No source, build, contract, or upstream file changed.
COMMANDS RUN: see COMMANDS below. Both sbt runs exited 0.
TEST RESULTS: No unit-test suite was run, because this order changed no source. sbt check was NOT run. The order changes no code, and record 00 asks to avoid duplicate full builds. The repository gate is unaffected.
VALIDATION RESULTS:
  - Both J09 runs: outcome=SUCCEEDED, exit 0, export.published=true, export.run.completion=COMMITTED. The in-run post-commit gate check passed.
  - Independent byte-level cross-check (xcheck.py): ALL PASS for both cohorts.
  - Upstream DBLP run dirs before and after: byte-identical hash logs (02 and 09 logs have the same SHA-256).
  - Both J11 completions unchanged.
ASSUMPTIONS: see ASSUMPTIONS below.
RISKS: see RISKS below.
MANUAL ACTION REQUIRED: none for this order. Read-back through GraphExportReader.open or PublicationGate.openGraphExport needs a follow-up owner. See READ-BACK.
BLOCKED-ON OWNER: none. For full reader read-back, the next step is spark-engineer, in the G1 order (GraphExportReader on the cohort exports), or test-engineer.
BLOCKED-ON EVIDENCE: no main or test entry point invokes GraphExportReader.open or PublicationGate.openGraphExport on a caller-supplied path. See READ-BACK.
NEXT GATE: orchestrator review. Then spark-engineer G1 exercises GraphExportReader.open on the two export roots below. Then code-reviewer.
```

## J09 handoff (one row per cohort)

| Field | B2 | 4e |
|---|---|---|
| Upstream DBLP_EXTRACT run / snapshot | `run-5ab20000000000000000000000000d01` / `2026-10-03` (dblp-slice-v2, REAL_RESERIALIZED) | `run-4e000000000000000000000000000d01` / `2026-10-03` (dblp-slice-v1, REAL_RESERIALIZED) |
| Upstream run dir | `/home/namkhanh/ScholarChain/modules/hadoop/target/5a/b2-pipe/run-01/dblp/runs/snapshot=2026-10-03/run=run-5ab20000000000000000000000000d01` | `/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4e/raw/demo/dblp/runs/snapshot=2026-10-03/run=run-4e000000000000000000000000000d01` |
| Upstream run-completion.json SHA-256 (live) = J11 entry completionSha256 | `249c7a6f44eaa9ec8bd53a25fb3676653d94b0b21ebe80b2de82cb397d748289` (equal, full value) | `25e6d04a1a4fd399db7724f413fb72ba9e27e5b0951229e23e71781ad6d9e7bd` (equal, full value) |
| Bound J11 run (composite snapshot) | `run-5a72800000000000000000000000b2c0` (`2026-10-03__openalex-venue-year-2026-11-11`), completion sha256 `b59349f3d2ef5ad8f280cecc4aba7ce32743e7cd3cc4b9fb3834bffcb6de9640` | `run-5a728000000000000000000000004ec0` (`2026-10-03__api-pilot-2026-11-02`), completion sha256 `3a1c6feee2aba6cc300e1ec92257d60c9206e91157d4d0a84dd8be094de0a601` |
| Reused or newly produced | Newly produced. No reusable export was found. | Newly produced. No reusable export was found. |
| Export run ID | `run-6e09000000000000000000000000b201`, as ordered; the RunId grammar accepted it | `run-6e090000000000000000000000004e01`, as ordered; the RunId grammar accepted it |
| J09 run dir | `/home/namkhanh/ScholarChain-phase06-integration/modules/hadoop/target/phase06-int/j09/b2/runs/snapshot=2026-10-03/run=run-6e09000000000000000000000000b201` | `/home/namkhanh/ScholarChain-phase06-integration/modules/hadoop/target/phase06-int/j09/4e/runs/snapshot=2026-10-03/run=run-6e090000000000000000000000004e01` |
| Export root (holds `graph-export-manifest.json`) | `<B2 run dir>/GraphCandidateExportJob/output` | `<4e run dir>/GraphCandidateExportJob/output` |
| Manifest upstream (`run.upstream.runId` / `.snapshot`) | `run-5ab20000000000000000000000000d01` / `2026-10-03` | `run-4e000000000000000000000000000d01` / `2026-10-03` |
| Manifest upstream digests vs live upstream files | runCompletion, runOutcome, runManifest, and all 3 jobCompletion digests equal the live files | Same, all equal |
| graph-export-manifest.json SHA-256 | `7878b4e7c6506bf8f2729ecdd9aad1f11196f2a4483f5cb73562df6bc7332534` (40384 B) | `1153418fbaf95b0b1de8d94b7b2abd23054c21c91951a6a597fda3e1f3bc9256` (9919 B) |
| run-outcome.json SHA-256 (graph-export-run-outcome-v1) | `403c726a6ef0580f676112535aeb2c504c7f5925df941a832d2ee9082d7e3781` | `3697c2815608dc5b27eda73d71c72b12d0bcb5b4d5d04c75654d51c649d47b76` |
| job-completion.json SHA-256 (= manifest `exportJobCompletionSha256`) | `a8db7b12ff9149c96ed42f0093557b6612c9c11d4f83c6e73aeb50a57f7245c8` | `421e1fe7e89a34beb5aeec752b29e5212b6ca95b0baf7d3ed003629a40503e50` |
| run-manifest.json SHA-256 (graph-export-run-manifest-v1) | `00c5f75576668fd5f2b265f177be549bd2e8311b2aa0d9315e8378693dd7e821` | `71cc04e7be222df2bdfc8cf7c920ffa11e0b6e251a943e7f7c83f2d9be8712ad` |
| run-completion.json | None. J09 publishes through the manifest rename plus run-outcome.json, and writes no run-completion.json. | None, same reason |
| Outcome | SUCCEEDED, exit 0, exportPublished=true, exportRunCompletion=COMMITTED, exportManifestSha256 equals the manifest file | Same |
| Table counts (manifest rowCount = LF count = partition sum) | works 100 (36 partitions); authorships 314 (36); teams 100 (36); pairs 666 (32) | works 10 (10); authorships 25 (10); teams 10 (10); pairs 38 (5) |
| Graph-candidate content counts | workNode 100, mentionNode 314, authoredEdge 314, mentionPairEdge 666, isolatedMention 26, zeroAuthorWork 0 | workNode 10, mentionNode 25, authoredEdge 25, mentionPairEdge 38, isolatedMention 5, zeroAuthorWork 0 |
| Listed files / bytes | 211 part files, 887255 B. Every file's bytes and sha256 match, and every file ends in LF. The sum equals outcome.exportBytes. | 35 part files, 63993 B, same checks pass |
| Content labels | level MENTION, source DBLP, matchDecisions NONE, exportPolicyVersion graph-export-v1, producingCommit 4519e21 | Same, with upstreamPolicyVersion dblp-slice-v1 |
| Production command and exit code | sbt runMain (command B2 below), exit 0, supervisor CLEAN_EXIT, 0 survivors | sbt runMain (command 4e below), exit 0, supervisor CLEAN_EXIT, 0 survivors |
| Read-back | (a) In-run `PublicationGate.openGraphExportInRun` passed. A failure would have produced FAILED/EXPORT_CHECK_REFUSED. (b) `xcheck.py` independent check: exit 0, ALL PASS. (c) `GraphExportReader.open` and `PublicationGate.openGraphExport` were NOT run; no runnable entry exists. | Same |
| Missing evidence or blockers | A standalone run of the public gate `openGraphExport` (adds G4 strict outcome decode) and of the Spark `GraphExportReader.open` on this root is still missing. | Same |

### J09 counters (job GraphCandidateExportJob)

| Counter (ScholarChainExport) | B2 | 4e |
|---|---|---|
| INPUT_WORKS / EXPORTED_WORKS | 100 / 100 | 10 / 10 |
| INPUT_AUTHORSHIPS / EXPORTED_AUTHORSHIPS | 314 / 314 | 25 / 25 |
| INPUT_TEAMS / EXPORTED_TEAMS | 100 / 100 | 10 / 10 |
| INPUT_PAIRS / EXPORTED_PAIRS | 666 / 666 | 38 / 38 |
| MENTIONS_IN_TEAMS | 314 | 25 |
| TEAMS_SOLO | 26 | 5 |
| ScholarChainIngest INPUT | 1180 | 83 |
| MAP_INPUT_RECORDS = REDUCE_INPUT_GROUPS | 1180 | 83 |
| Shuffle errors (all six) | 0 | 0 |
| work.dir.peak.bytes / overshoot | 1644430 / 0 | 693925 / 0 |

**Reject totals:** J09 has no reject output. Every INPUT_* count equals its EXPORTED_* count, and the inputs (1180 = 100+314+100+666; 83 = 10+25+10+38) are fully accounted for, so no record was dropped.

## Step 1: binding confirmation and locate

- **J11 completions:** read again with `json.load` (log 01).
  - Their SHA-256 values equal the order: B2 `b59349f3…9640`, 4e `3a1c6fee…0601`.
  - The DBLP_EXTRACT upstream entries are exactly as the order states, including the full completionSha256 values above.
- **Live DBLP run-completion.json SHA-256:** equals each J11 entry's full completionSha256 for both cohorts (log 02).
- **Bounded search (log 03):** each find used `timeout 30`, and every exit was 0.
  - `~/ScholarChain/modules/hadoop/target/5a/` (maxdepth 8): no `graph-export*` file.
  - `~/ScholarChain/docs/agent-runs/phase-04/phase-4e/raw/demo/` (maxdepth 8): none.
  - `~/ScholarChain/modules/hadoop/target/` (maxdepth 3): no `graph-export-manifest.json`. The hits were test-reports, test-classes, saved `4j-f2/he1/GraphExportJob.scala.*` source copies, and about 7160 UUID-suffixed adversarial test-harness directories (`adversarial-hadoop/j09e-*`, `orcid-bound-j09-ir-*`). Those are test temporaries and were not opened below depth 3. None is named or claimed as bound to these cohorts.
  - This worktree's `modules/hadoop/target/` (maxdepth 8): only test-classes resources.
  - Conclusion: no reusable export, so both exports were produced fresh.

## COMMANDS (all from /home/namkhanh/ScholarChain-phase06-integration)

**Pre-run tree check (log 04):**
- `git rev-parse HEAD` returned `4519e2103c04c09c2bab0478020fadfc0e095679`.
- `git status --porcelain` returned only `?? docs/agent-runs/phase-06/integration-01/`, exit 0.
- `git diff --stat HEAD` was empty, exit 0.
- No other java or sbt process was running in this worktree.

**B2 (log 05; EXIT=0):**
```
timeout 900 sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "hadoop/Test/runMain scholarchain.hadoop.LocalGraphExportRunner --upstream-run-dir /home/namkhanh/ScholarChain/modules/hadoop/target/5a/b2-pipe/run-01/dblp/runs/snapshot=2026-10-03/run=run-5ab20000000000000000000000000d01 --upstream-run-id run-5ab20000000000000000000000000d01 --snapshot 2026-10-03 --base-commit 4519e2103c04c09c2bab0478020fadfc0e095679 --tree-statement \"phase-06 integration-01 HE-J09-1 cohort B2 local J09 run from the clean tree of commit 4519e2103c04c09c2bab0478020fadfc0e095679, git status porcelain showed only untracked evidence files under docs/agent-runs/phase-06/integration-01/ and no tracked or source change, upstream DBLP_EXTRACT run-5ab20000000000000000000000000d01 snapshot 2026-10-03 dblp-slice-v2 as bound by J11 run-5a72800000000000000000000000b2c0\" --run-root /home/namkhanh/ScholarChain-phase06-integration/modules/hadoop/target/phase06-int/j09/b2/runs --run-id run-6e09000000000000000000000000b201 --log-dir /home/namkhanh/ScholarChain-phase06-integration/modules/hadoop/target/phase06-int/j09/b2/logs"
```

**4e (log 06; EXIT=0):** the same command with these changes:
- `--upstream-run-dir /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4e/raw/demo/dblp/runs/snapshot=2026-10-03/run=run-4e000000000000000000000000000d01`
- `--upstream-run-id run-4e000000000000000000000000000d01`
- The tree statement names cohort 4e, dblp-slice-v1 and J11 `run-5a728000000000000000000000004ec0`.
- `--run-root .../j09/4e/runs`, `--run-id run-6e090000000000000000000000004e01`, `--log-dir .../j09/4e/logs`.
- Each run used the default bounds: no split, reducer, limit, or export-byte override.

**Other commands:**
- **Cross-check:** `python3 -I logs-orchestrator-visible/xcheck.py <cohort> <J09 run dir> <upstream run dir> <upstream run id> 2026-10-03 <export run id>`. Exit 0 for both (logs 07 and 08).
- **Post-run upstream re-hash (log 09):** byte-identical to log 02, both with SHA-256 `329ce3e6…ef97b`.
- **J11 completion re-hash (log 10):** unchanged.
- **Post-run tree (log 11):** `git status --porcelain` shows only the untracked evidence directory, and `git diff --stat HEAD` is empty.
- **Run tree-statement check:** the B2 and 4e `run-manifest.json` files record the full statement and `baseCommit` 4519e21, so the sbt quoting kept it intact.

## READ-BACK

- **Existing readers:** `PublicationGate.openGraphExport` (Scala 3, public) and `scholarchain.spark.GraphExportReader.open(spark, exportRoot)` (Scala 2.12).
- **No caller-supplied-path entry point:**
  - No main or test entry point calls either one on a path given by the caller.
  - The hadoop mains `DecisionGateProbeMain` and `ResolutionGateProbeMain` cover other gates.
  - The Spark mains are `ResolutionReaderProbeMain` (J11 only), `CollabGraphLocalRun` and `CollabGraphJob`.
- **Why I did not use `CollabGraphLocalRun` or `CollabGraphJob`:**
  - They open the export only on the way to building a collaboration graph, which the order forbids.
  - `--verify-run` verifies collab output, not an export.
  - Forcing a mapping refusal after the reader opens the export would be a misuse of a Spark job, which spark-engineer owns. So I did not run it.
  - A REPL snippet would be new code. The order says to report this case instead.
- **Strongest existing check that ran:** the J09 driver's own post-commit gate, `PublicationGate.openGraphExportInRun`, ran inside each run.
  - It is `openGraphExport` with G4 replaced by the staged manifest SHA-256. It covers manifest decode and validation and the G5–G10 body checks: listed files, bytes, LF counts, and masked digests.
  - SUCCEEDED/COMMITTED means it passed. A refusal would have produced FAILED with EXPORT_CHECK_REFUSED (`GraphExportPipeline.scala:1297-1312`).
- **Supplementary check, not a reader:** `xcheck.py` independently confirmed the G4 substance (outcome.exportManifestSha256 equals the manifest file) and the upstream digests against the live upstream files. It also re-checked every listed file's bytes, sha256 and LF counts against the manifest.
- **Still missing:** a standalone `openGraphExport` run, which adds the strict decode of the outcome file, and `GraphExportReader.open` on these two roots. Record 00 §4 already assigns cohort-artifact exercise of the reader to the G1 work.

## ASSUMPTIONS
- The cohort directory names are `b2` and `4e`, the cohort labels in lowercase as the order's `<cohort>` slot allows.
- "Default bounds" means no bound flags: process limit, kill grace, maxExportBytes, splitBytes 1 GiB and 2 reducers all at their defaults.
- The `.part-r-*.crc` sidecars in the table directories are Hadoop LocalFileSystem checksums. They are unlisted by design (211 and 35, one per listed part file), and no other unlisted file exists.
- The `hadoop-tmp/` directory inside each J09 run dir is the pipeline's own local-runner scratch. The in-run gate accepted the layout with it present.

## RISKS
- **Read-back gap:** the strict public gate and the Spark consumer reader have not yet opened these roots. See READ-BACK.
- **Mention-count difference:**
  - The J09 exports hold only the DBLP-extract mentions: B2 314 authorships, 4e 25.
  - The J11 completions report AUTHORSHIPS/MEMBERSHIP of B2 20475 and 4e 44, which include rows beyond this DBLP slice. Record 01 suggests OpenAlex source rows, but I did not verify that.
  - G1 should expect J11 membership to cover a superset or a different set of mentions than the J09 export, and must bind on the DBLP_EXTRACT run and snapshot rather than on counts.
  - This is an observation, not a graph-output assertion.
- **Determinism:** no second same-input run was compared, because only two fresh run IDs were authorized and an extra run would add unrequested output. Determinism rests on the existing GraphExportDeterminismSpec suite, which was not re-run here.
- **sbt check:** not run. No source changed.

## Guardrail compliance (observed)
- **No edits:** no source, build, contract, or upstream edits were made.
- **No reruns:** no J01 or other upstream rerun took place.
- **No overwrite:** both target dirs were absent before their runs.
- **No forbidden actions:** no graph build, R4, network, AWS, commit, stage, push, cleanup or deletion took place.
- **Restricted files:** no gold labels, evaluation sheets or phase-05 pool files were opened.
- **One sbt at a time:** the two sbt processes ran one after the other.
