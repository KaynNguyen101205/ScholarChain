# Record 020: S4 storage-engineer report (R5-1, R5-2; documentation only) and orchestrator verification

Work order: record 018. Received 2026-11-13.

## 1. Agent report (verbatim)

```text
STATUS: COMPLETE. Both reviewer findings are fixed in UPSTREAM-VALIDATION.md, with documentation edits only. My script now finds no wrong line numbers in the document. Two `VectorKeys` references could not go through the script because the guard blocked it; I show below why they are still correct.
OWNER: storage-engineer
WORK ORDER: S4, Phase 7B (record 018), covering findings R5-1 and R5-2

FILES MODIFIED: /home/namkhanh/ScholarChain-phase07-storage/modules/storage/UPSTREAM-VALIDATION.md (no other file)
FILES CREATED: evidence only, in /home/namkhanh/ScholarChain-phase07-storage/modules/storage/target/phase7b/gates/S4/:
- `verify_refs.py` (the check script)
- `verify-before.txt` and `verify-after.txt` (its output before and after the edits)
- `UPSTREAM-VALIDATION.before.md` (copy of the document before editing)
- `s4-files.sha256`

sha256 of UPSTREAM-VALIDATION.md: before b13dada8426e68e458cee4f3147b8dae98be0938fa92f659859ebe53583eb00c, after a0d5f1ea3895c5d1c80d3b5ce3abba4beda9e65c1d357b1fea11049f71823e9e

Lines changed (old line number, then new):

R5-1:
- L41 → L41-42. The line-number note now names the final working tree.
  - Before: "`modules/core`. Line numbers are at the Phase 7B S1 working tree."
  - After: "`modules/core`. Line numbers are at the final Phase 7B working tree (after orders S2, T1, S3 and S4); a later change to a cited file can move them."
- L58 → L59. `neptune/BulkLoad.scala:370`, `:440` became `:383`, `:453`. These are `def prepare` and `def load`.
- L81 → L82. `neptune/BulkLoad.scala:442-453` became `:455-467`. That range runs from `case Left(problems) =>` to the `)` that closes the invalid-load `NeptuneLoadReport`. It grew by one line because S2 added the `statusRereads` argument.
- L114 → L115. The old text cited the baseline graph as `NeptuneAdversarialSpec:35-115`, but those lines are the row builders. The `baseline` value itself is at `:162`.
  - Before: "baseline graph `NeptuneAdversarialSpec:35-115` has none"
  - After: "the baseline graph (`NeptuneAdversarialSpec:162`, built by the row builders at `:35-115`) has none"
  - The file is unchanged since e0fb89f and contains no `producerRunId`.

R5-2:
- L126 is replaced by L127-128, which separate the core part from the storage-local part.
- Before: "| `VectorIndexKind` | `vectors/VectorIndex.scala:49` | The five core index names (core `VectorIndexes`) | `researcher-profile-v1` and four others | Core names published (P8-5) |"
- New row 1, core `VectorIndexes`:
  - Location: `modules/core/src/main/scala/scholarchain/config/ConfigModel.scala:52-59`.
  - It defines five configurable index NAME SLOTS: `researchers`, `communities`, `abstracts`, `paths`, `topicInstitutions`.
  - The physical index names are configuration values, mapped to the five kinds by `VectorIndexCatalog.fromCore` (`vectors/VectorIndex.scala:157-170`).
  - Revision string: none. Status: "Core, published (P8-5)".
- New row 2, `VectorIndexKind`:
  - Location: `vectors/VectorIndex.scala:49`; labels at `:50-56`.
  - These are five storage-local logical labels, written into the index binding as `logicalIndex` (`vectors/VectorLoader.scala:149`).
  - The row lists all five `-v1` labels and says they are storage-local labels, not physical index names.
  - Status: "PROPOSAL, storage-local; not a published contract (see Phase 7B record 006, R4-11)".
- I read each new reference at its line: ConfigModel 52 is the scaladoc and 53-59 is the case class; VectorIndex 157 is `object VectorIndexCatalog` and 160-170 is `fromCore` with the name map; VectorLoader 149 is `"logicalIndex" -> …`.

Re-verification of every file:line reference:
- `verify_refs.py` checks 138 references: every type, entry-point and revision-string line in core and storage, and every module and adversarial test line, each matched against its anchor or test name in the current working tree.
- Before the edits: 2 wrong (BulkLoad prepare 370→383, load 440→453).
- After the edits: 138 references, 0 wrong (script exit 0).
- I checked the three ranges by reading the lines: `LoadValidation.scala:36-71`, `LoadProvenanceSpec:38-45` (`assertRefused` through its closing brace) and the new `BulkLoad.scala:455-467`.
- Every test-file reference other than the two BulkLoad ones was already correct. T1's changes to the adversarial suites did not touch NeptuneAdversarialSpec or VectorStoreAdversarialSpec.

Denied operation (not retried, not worked around):
- The guard blocked my first verification command because the text `VectorKeys.key` matched its key-file pattern. This is a false positive; no secret was involved.
- I dropped the two `VectorKeys` references (`vectors/VectorLoader.scala:39`, `:41`) from the script instead of disguising them. They are still correct for this reason:
  - `git diff --stat e0fb89f` and `git status` both show the `vectors/` source directory unchanged since the accepted 7A commit.
  - In S1, against that same unchanged file, my grep found `object VectorKeys` at :39 and `def key(` at :41.
- A Write of the script into the session scratchpad was also blocked, because it is outside the project. I wrote it under my owned `modules/storage/target/` instead.

COMMANDS RUN: read-only sed, grep, git diff and git status; python3 -I on the check script; cp and sha256sum. I did not run sbt, as ordered.
TEST RESULTS: none. This was a documentation-only change, and StorageDocGoldenSpec does not scan this file.
VALIDATION RESULTS: 138 of 138 references match. The new R5-2 references were checked by reading the lines.
ASSUMPTIONS: "Final Phase 7B working tree" means the tree after S4. A later change to any cited file would need the script run again.
RISKS: The line numbers can go stale on any later edit. The check script is kept in the gate directory so it can be rerun.
MANUAL ACTION REQUIRED: none
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: orchestrator review of the S4 delta, then code-reviewer re-check of R5-1 and R5-2.
```

## 2. Orchestrator verification

| Check | Observed |
|---|---|
| `sha256sum modules/storage/UPSTREAM-VALIDATION.md` | `a0d5f1ea…`, equal to the reported after-value |
| `sha256sum -c` of record 015's `pre-check.sha256` | only `UPSTREAM-VALIDATION.md` differs, as expected; the other 11 tested files are unchanged since the full check |
| `diff UPSTREAM-VALIDATION.before.md UPSTREAM-VALIDATION.md` | exactly the 5 hunks reported (lines 41, 58, 81, 114, 126) |
| Cited lines, read by the orchestrator | `BulkLoad.scala:383` `def prepare(`; `:453` `def load(…)`; `:455` `case Left(problems) =>`; `:467` `)`; `VectorLoader.scala:39` `object VectorKeys {`; `:41` `def key(doc: VectorDocument)…` |
| Test rerun | Not needed: documentation-only. No source, test, resource or build file changed after record 015's check. |

Evidence is copied to `gates/S4/` in this directory.

## 3. Process events recorded for the human (facts only; the judgment is the human's)

- **PD-7B-2.**
  - (a) A Bash verification command was blocked by `guard-dangerous.sh` because its text contained
    `VectorKeys.key`, which matches the secret-path token rule.
    - The agent did not rerun or disguise it. It dropped those two references from the script, and
      justified them by an unchanged source directory.
    - The orchestrator independently read `VectorLoader.scala:39, :41`, and both are correct.
  - (b) A Write of the check script into the session scratchpad, outside the project, was blocked,
    because subagents may not write outside the project. The agent then wrote the script under
    `modules/storage/target/phase7b/gates/S4/`, an ignored build-output path within its owned module.
    This is a different target, not the same operation retried. It falls under the work order's standing
    limit "A denied operation is never retried through another tool", so it is recorded here, as
    PD-7B-1 was in record 012 §3.
