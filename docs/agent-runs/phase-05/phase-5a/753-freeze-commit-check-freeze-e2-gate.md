# Record 753: freeze commit C5, check-freeze, the L3 scans of the freeze tree, E2 and the final gate (human order 728)

Authority: human order 728; resume plan record 743, steps 6 to 8. No label, return file or gold-directory file was opened. Raw outputs are under `modules/entity-resolution/target/wo728-freeze/` (git-ignored). The L3 outputs are under pool/, which is not staged.

## C5, the freeze commit

- **Commit:** `d672e2e45082cd3e7a8982d5b69b2bebf26c6369`. Its parent is `32b660f38778eeee5d4fcd7b6451cae38a1f0eb9` (C4, the manifest's `code.commit`). Its tree is `4a797420fb7fec039789afc3c4a463c214771b65`.
- **Allowlist (10 paths), exactly as staged** (`commit-c5-728/allowlist.txt`, `staged.txt`):
  - `M` record 743;
  - `A` records 745 to 752;
  - `A modules/entity-resolution/evaluation/freeze/er-evaluation-freeze-v1.json`.
- **Checks:**
  - The index was empty before staging.
  - The staged set equals the allowlist.
  - No pool/ path is staged.
  - `HEAD^{tree}` equals the tree scanned before the commit.
- **Not pushed.**

## Freeze manifest

- Path: `modules/entity-resolution/evaluation/freeze/er-evaluation-freeze-v1.json`, blob `f6b5e9d3…`.
- **SHA-256 `2ccedbb59625e4fc593f74a651ead8c76520a0ba8659a0abcff8a827d24c2fad`**. The working-tree file and `git show HEAD:<path>` give the same value.
- A plain substring check of the manifest found 0 of the 716 protected values.

## check-freeze (L4)

- Run at 2026-11-13T00:34:19Z with JDK 17 and evaluator jar **`72ed56384729bcce2e060f8ac001165fdec6cbaf3f75a3cdda3cd77d56c124dd`** (record 748).
- Command: `java -jar <jar> check-freeze --freeze <abs manifest> --repo-root /home/namkhanh/ScholarChain`.
- Output: **`FREEZE_VALID 2ccedbb59625e4fc593f74a651ead8c76520a0ba8659a0abcff8a827d24c2fad`**, exit 0. The same result was observed before the commit (record 752).

## L3 on the freeze tree (rev 2 tool `33d84e5a…`, reviewed in record 751)

| Scan | Tree | Blobs | prompts | policy | fixtures | testResources | other | Dev membership | Decision |
|---|---|---|---|---|---|---|---|---|---|
| Staged, before the commit | `4a797420…` | 10,371 | 0 | 0 | 0 | 43 | 887 | 0 | PASS |
| Commit `d672e2e`, after | `4a797420…` | 10,371 | 0 | 0 | 0 | 43 | 887 | 0 | PASS |

- The counts equal the manifest's `l3CountsByPathClass`.
- The hit paths are identical to the C4 scan in record 747, and are listed there for the human.

## E2 (EV §11 E2; §8 residual), observed output at 2026-11-13T00:34:19Z

| Fact | Observed | Holds |
|---|---|---|
| (1) "the freeze manifest's code commit is the checked-out HEAD" | HEAD `d672e2e…`; `code.commit` `32b660f…` = `HEAD^`; `merge-base --is-ancestor` exit 0. `git diff --name-status 32b660f HEAD` lists record 743, records 745–752 and the manifest. Under modules/core, modules/hadoop and modules/entity-resolution it lists only the manifest file itself. | **Not literally.** The equivalent form holds (see below). |
| (2) the tracked trees named in §8 item 4 are clean | `git status --porcelain -- modules/core modules/hadoop modules/entity-resolution` is empty | yes |
| (3) the freeze manifest is committed | `git ls-files --error-unmatch` exit 0; `git diff --quiet HEAD -- <manifest>` exit 0 (identical to HEAD) | yes |

**Why fact (1) cannot hold literally.**
- EV §8 requires the manifest to be "committed in a commit whose parent chain contains the scorer and tooling commit", and to record "the commit SHA".
- A commit cannot name its own SHA. So when the manifest is committed and checked out, HEAD is always a descendant of `code.commit` and never equal to it.
- Here HEAD is the direct child. Between the two commits, the only change in the three code trees is the manifest file. Every other change is under docs/.

**The human chooses the E2 reading at E1.** The two options:
- **(a) Equivalence.** Accept fact (1) as "`code.commit` is `HEAD^`, and no path under the three trees differs between them except the manifest". This is observed now. HEAD stays at `d672e2e` until the evaluation runs. For that reason, this record and record 754 stay uncommitted for now.
- **(b) Literal.** Check out `32b660f` detached for the evaluation. The `--freeze` argument then names a copy of the committed blob `f6b5e9d3…` (SHA-256 `2ccedbb5…`), extracted with `git show` to a path the human names, outside the repository and the gold directory. That satisfies (1) literally, with (2) and (3) still true through `d672e2e`.

The orchestrator recommends (a) and will reverify E2 immediately before the tool runs, whichever reading is chosen.

## Final gate (step 8), on HEAD `d672e2e`

### sbt check

- Command: `SBT_TIMEOUT=3600 sh docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh -batch check` (JDK 17, offline, empty network namespace).
- Window: 2026-11-13T00:34:29Z to 00:45:56Z.
- Result: **exit 0**, `[success] Total time: 668 s`. markTestRun reports Passed for every project:

  | Project | Tests |
  |---|---|
  | contractTests | 2,218 |
  | core | 2,646 |
  | core212 | 2,646 |
  | entityResolution | 135 |
  | hadoop | 2,343 |
  | sparkAnalytics | 181 |
  | rag, services, storage | 0 each |

- The marker `.claude/.last-test-run` was written at 18:45:55 local.

### Python suites (not part of `check`)

- `tests/matching`: **68 tests OK**.
- `tests/evaluation` (with the jar): **108 tests, 2 failures.**

**F-1. L1 `test_no_label_reference_outside_evaluation_tool` fails on the freeze tree.**
- **What fails:** 18 WO-EVALPKG hits, all in the committed freeze manifest. They are its `code.toolSources[].path` values, `modules/entity-resolution/src/main/scala/scholarchain/evaluation/*.scala`.
- **Why:** L1 scans `modules/**` and excludes only `modules/entity-resolution/src/**/evaluation/` and the policy documents. EV §8 item 4 requires the manifest to name every evaluation tool source path. So any committed freeze manifest collides with this work-order rule.
- **Assessment:** the hits are JSON path strings in a data file. They are not an import or a use of the package, and nothing can read a label through them. The EV §13 L1 rule set (EV-COLUMN, EV-LABEL, EV-READER over core, hadoop, spark and prompts) has no hit.
- **The recorded L1 result still holds for its tree.** The manifest cites record 748's L1 run, made on the C4 tree before the manifest existed.
- **Fix needed:** `test-engineer` must decide how L1 treats `modules/entity-resolution/evaluation/freeze/**`, for example allowed with listing, like the policy documents. That changes a leakage guard after the freeze, so it waits for the human.

**F-2. L2 `Lock.test_two_concurrent_invocations_one_publishes` is intermittent.**
- **Observed:** it failed in the gate run and in rerun 2, and passed in rerun 1 and in record 748's run. Each suite run is 72 tests, and all others pass.
- **What happens:** the two concurrent invocations race on `Files.createDirectory` for the absent private output directory. The loser refuses with `PRIVATE_DIR_NAME_EXISTS_AT_CREATE` and "no attempt reserved". That is the refusal EV R6 specifies ("a failed `createDirectory` … refuses"). The test accepts only `ATTEMPT_LOCK_NOT_GRANTED` or `REPORT_LOCATION_EXISTS`.
- **What still holds:** the test's other assertions held (exit codes [0, 1]; no label read). The defect is the test's narrow code list, not the tool.
- **Fix needed:** `test-engineer` adds the code to the accepted set. This is a test-only change.

### Effect on the freeze

- No file under `tests/**` is pinned by the manifest; `grep` finds 0 `tests/` paths. A fix to F-1 or F-2 therefore changes no frozen byte and leaves `2ccedbb5…` valid.
- A fix commit would move HEAD off `d672e2e`. That matters for E2 reading (a) only through the "nothing under the three trees differs" clause, and `tests/**` is outside those trees.
- Raw output: `wo728-freeze/check.out.txt`, `pyeval.out.txt`, `pymatching.out.txt`, `l2-rerun1.out.txt`, `l2-rerun2.out.txt`, `check-freeze-and-e2.out.txt`.
