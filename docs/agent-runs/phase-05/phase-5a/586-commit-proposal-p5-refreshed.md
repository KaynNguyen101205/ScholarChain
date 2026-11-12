# Record 586: refreshed and screened P5 proposal: the reviewed A17 implementation (human order 556 §2). FOR HUMAN REVIEW: nothing is staged or committed

**Baseline.** `main` at `4aec975631231849e7604aba8d8812aa385e9c1e`, 7 ahead of origin, not pushed.

**Scope.** Exactly the record 499 A17 list (22 files) with their reviewed bytes:
- reviews 486 → 493 APPROVE;
- ER consults 467, 473, 480, 495;
- re-pins 497/498.

Every source change and its review provenance are preserved. The acceptance of researcher-resolution-v1 and the ACC re-pins (records 559–583) are a separate behavioral delta. They are not in P5, and get their own proposal after hadoop's follow-up (order 584).

## 1. Allowlist: 29 paths (22 code, policy and test paths, plus this record and 6 sidecars)

`commit-p5/allowlist.txt`; blob sha256 in `commit-p5/inventory.sha256`, which does not pin itself. The sidecars are:
- `allowlist.txt`;
- `inventory.sha256`;
- `commit-message.txt`;
- `jobs-md-a17-only.patch`;
- `a17-blobs.txt`;
- `p5-tree-sbt-check.summary.txt`, the grep summary of the gate log. The full log stays untracked, with its sha256 in the summary.
- 21 paths carry exactly the record 499 sha256.
- The one reconciled pin is `modules/hadoop/JOBS.md`. Record 499 pinned 69569a52…, which was HEAD^ plus the A17 hunks. After the b2-lane commit 4aec975, the same A17 hunks applied to the committed lane `JOBS.md` give **1076f067…**. Record 557 verified that this file minus HEAD equals exactly the A17 hunks, line for line. `commit-p5/jobs-md-a17-only.patch`, applied to `HEAD:JOBS.md`, reproduces 1076f067….

**Where the bytes come from (orchestrator-verified against record 499, all MATCH):**
- 10 files are unchanged in the working tree.
- The rest come from pre-order snapshots taken before the acceptance work edited them:
  - the policy from the DRAFT fixture cf75487f…;
  - hadoop sources from `561-before`;
  - spark from `569-before`;
  - tests/contracts from `base574`.
- The working tree now holds later acceptance edits in 11 of these files. So staging must not use `git add`; it uses `git hash-object -w <A17 bytes>` plus `git update-index --cacheinfo`, or `git apply --cached` for `JOBS.md`. The A17 bytes are saved in `commit-p5/` only by reference. The orchestrator stages from the verified scratchpad copies and checks every staged blob against `inventory.sha256` before committing.

## 2. Gate of record (orchestrator-observed, on the exact proposed tree)

- **Tree:** `git archive HEAD` plus the 22 A17 blobs, 9,568 files (HEAD's 9,567 plus `ResolutionA17Spec.scala`).
- **Command:** `offline-sbt.sh -batch check` (JDK 17, offline), **exit 0**, `[success] Total time: 1171 s`. Full log df87684f… (untracked); tracked summary `commit-p5/p5-tree-sbt-check.summary.txt`. 0 `[error]`, 0 `*** FAIL`. `checkScalaBoundary: 9 projects, 27 classpaths, clean`.
- **markTestRun, all Passed:** contractTests 2,206, core 2,526, core212 2,526, hadoop 2,245, sparkAnalytics 178, others 0. These equal the pre-acceptance counts of record 546.

## 3. Content screens (orchestrator, over the 22 files as proposed)

| Check | Result |
|---|---|
| Pool and package membership IDs (200) | 0 |
| ORCID, OpenAlex W/A, DOI values not already in HEAD | 0. The synthetic test IDs (W9…, 9999-… ORCIDs, SYN data) are already in HEAD's versions of these files. |
| Secrets | 0 |
| CR / empty / trailing whitespace | 0 / 0 / 0 |
| > 1 MiB | 1: the SYNTHETIC vectors JSON, which is already tracked at its A16 version |

## 4. Additional behavioral delta, returned separately (human order 556 §2)

Not in P5:
- the accepted policy bytes d537eacd…;
- the hadoop and spark Production ACC = {d537eacd…};
- the DRAFT fixtures and their tests;
- the reference re-pin;
- the hadoop `JOBS.md` acceptance hunks.

Reviewed: record 583 APPROVE, with finding 1 being fixed by order 584. With acceptance, a SYNTHETIC-evidence resolution run now commits and is READ under Production. That is decision SD-13 for the human.

## 5. Procedure, once approved (not run)

1. `git apply --cached commit-p5/jobs-md-a17-only.patch`.
2. For each of the other 21 paths, `git update-index --add --cacheinfo 100644,<blob>,<path>`, using the Git blob ID from `commit-p5/a17-blobs.txt`.
   - The orchestrator already wrote all 22 A17 blobs into the object store with `git hash-object -w`. They are unreferenced and nothing is staged.
   - Each blob was checked: its content sha256 equals `inventory.sha256`.
   - `git gc` can prune unreferenced objects after its expiry (two weeks by default). If the commit is later than that, re-create the blobs from the snapshots.
3. Verify `git diff --cached --name-only` equals the allowlist and every staged blob equals `inventory.sha256`.
4. Commit with `commit-p5/commit-message.txt`; verify the parent, blobs, message and an empty index.
5. Re-check that the working tree still holds the acceptance edits unchanged.

No push.
