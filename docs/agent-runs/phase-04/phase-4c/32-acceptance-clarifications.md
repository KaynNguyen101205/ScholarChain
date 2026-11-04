# Phase 4C clarifications requested at acceptance (orchestrator)

This record answers the two points in `30`. No earlier record is rewritten.

## 1. F7 and F8

Both are **DBLP** observations, carried as LOW. Neither is a 4C defect, and neither is repaired in 4C. The DBLP sections of JOBS.md and the DBLP code were frozen for this slice.

| ID | Concerns | Statement | Where | Recorded owner |
|---|---|---|---|---|
| **F7** | DBLP **foreign-completion publication reporting** | A `run-completion.json` that the run did not write can appear before the DBLP commit. `commitRunCompletion` then refuses, and the run ends FAILED with `pairsPublished=false` and state `STAGED_NOT_COMMITTED`. Meanwhile `openPairs` may still accept the foreign file. So the reported publication state can disagree with what the gate accepts. The 4C source protocol checks this case and reports it truthfully (G6). The DBLP protocol does not | `05` (from `04` finding 11); carried in `08` §8 and `28` §5 | hadoop-engineer |
| **F8** | **Inaccurate DBLP peak wording** | JOBS.md:261, a DBLP section accepted in 4B2, says a successful run's reported peak is "its run directory's real final total". The code reports `max(watchdog.peakBytes, total + length)` (`PipelineDriver.scala:891-907`), so the peak is at least the final total and can be much larger. The baseline real-r1 run reported 714,166 bytes. The same wording was corrected for J02 in `21` | `24` (L table); confirmed by `27` | hadoop-engineer (documentation follow-up) |

F7 concerns what a failed DBLP run *reports* about publication. F8 concerns *documentation* of the size accounting. They are independent.

## 2. `raw/t1`: 20 historical 4B2 files beside the 4C t1-contracts gate

**What happened.** The orchestrator archived the 4C t1-contracts gate with `cp -p modules/hadoop/target/t1-logs/* docs/agent-runs/phase-04/phase-4c/raw/t1/`. That build directory had already been used by the **4B2 t1 gate**, run at about 01:38 to 02:04 on 2026-11-03. The copy therefore also took 20 historical 4B2 files.

**What they are.** Each of the 20 is byte-identical to a file already committed at HEAD under `docs/agent-runs/phase-04/phase-4b2/`. Their modification times all precede the 4C decision order `00`. No other `raw/` or `gates/` directory of 4C holds a file older than `00`.

**What they are not.** None of them is 4C evidence.

**`t1-check.exit.txt` belongs to the historical 4B2 t1 gate.** It reads `check-exit=1`: that gate failed, as recorded in 4B2. **It is not the 4C result.** The same holds for its per-suite summary, `t1-check.per-suite.txt`.

**The 4C t1-contracts gate is exactly these four files:**

| File | Content |
|---|---|
| `raw/t1/t1-contracts.exit.txt` | `exit=0` |
| `raw/t1/t1-contracts.out.txt` | contractTests: `Tests: succeeded 583, failed 0` |
| `raw/t1/dev-01-testonly.txt` | Development run of SourceAssertionContractSpec, 42 passed |
| `raw/t1/dev-02-fmtcheck.txt` | Development format check, exit 0 |

The gate's hash bracket is `gates/t1/t1-contracts.{pre,post}.sha256`. Its report is `14`.

**Disposition.** The 20 files stay byte-for-byte in place, because the order says to preserve evidence and rewrite nothing. They are kept in the commit scope, so that the committed tree equals the reviewed archive. This record is the label that tells them apart.

The 20 historical files:

| File in `raw/t1/` | Bytes | SHA-256 | Byte-identical committed 4B2 file (HEAD) |
|---|---|---|---|
| `adversarial-all-01.txt` | 28,235 | `a97e0ea0b8858aca…` | `phase-4b2/raw/t1/logs/adversarial-all-01.txt` |
| `compile-01.txt` | 549 | `49e680de93110d7c…` | `phase-4b2/raw/t1/logs/compile-01.txt` |
| `entity-gzip-01.txt` | 6,361 | `6204798b05f31336…` | `phase-4b2/raw/t1/logs/entity-gzip-01.txt` |
| `fmtcheck-01.txt` | 502 | `2ca65907dd7e995a…` | `phase-4b2/raw/t1/logs/fmtcheck-01.txt` |
| `framing-01.txt` | 2,684 | `2f8b0855a48d90e5…` | `phase-4b2/raw/t1/logs/framing-01.txt` |
| `gzip-03.txt` | 6,993 | `7a4e545cab953540…` | `phase-4b2/raw/t1/logs/gzip-03.txt` |
| `gzip-fields-02.txt` | 7,891 | `4b0f7bd8dc57d6ee…` | `phase-4b2/raw/t1/logs/gzip-fields-02.txt` |
| `hadoop-test-01.txt` | 54,683 | `fd4b4c780da6114e…` | `phase-4b2/raw/t1/logs/hadoop-test-01.txt` |
| `outcome-path-02.txt` | 2,140 | `ab44838fcbfd3135…` | `phase-4b2/raw/t1/logs/outcome-path-02.txt` |
| `outcome-process-01.txt` | 5,393 | `b20cd834d2b6760a…` | `phase-4b2/raw/t1/logs/outcome-process-01.txt` |
| `repo-root-entries-after.txt` | 474 | `63c6b2f860c393c5…` | `phase-4b2/raw/t1/logs/repo-root-entries-after.txt` (and 33 other identical copies) |
| `repo-root-entries-before.txt` | 474 | `63c6b2f860c393c5…` | `phase-4b2/raw/t1/logs/repo-root-entries-after.txt` (and 33 other identical copies) |
| `repo-root-stray-after.txt` | 16,463 | `0a2519b86a308e73…` | `phase-4b2/raw/t1/logs/repo-root-stray-after.txt` (and 1 other identical copies) |
| `repo-root-stray-before.txt` | 16,463 | `0a2519b86a308e73…` | `phase-4b2/raw/t1/logs/repo-root-stray-after.txt` (and 1 other identical copies) |
| `shared-temp-names-after.txt` | 7 | `2f601243c468badb…` | `phase-4b2/raw/t1/logs/shared-temp-names-after.txt` (and 3 other identical copies) |
| `shared-temp-names-before.txt` | 7 | `2f601243c468badb…` | `phase-4b2/raw/t1/logs/shared-temp-names-after.txt` (and 3 other identical copies) |
| `t1-check.exit.txt` | 13 | `c2f80fbee40a192c…` | `phase-4b2/raw/t1/logs/t1-check.exit.txt` |
| `t1-check.per-suite.txt` | 2,599 | `29fae6e753293004…` | `phase-4b2/raw/t1/logs/t1-check.per-suite.txt` |
| `tmp-hadoop-after.txt` | 7,130 | `70df9a19f6ab84d4…` | `phase-4b2/raw/t1/logs/tmp-hadoop-after.txt` (and 35 other identical copies) |
| `tmp-hadoop-before.txt` | 7,130 | `70df9a19f6ab84d4…` | `phase-4b2/raw/t1/logs/tmp-hadoop-after.txt` (and 35 other identical copies) |


rows=20, unmatched=0: computed by the orchestrator against `git ls-files docs/agent-runs/phase-04/phase-4b2` at HEAD.
