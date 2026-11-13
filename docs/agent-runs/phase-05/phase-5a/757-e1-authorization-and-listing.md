# Record 757: E1 authorization record, E1 listing, publication history, inputs and E2(b) (human order 755)

Authority: human order record 755 ("E1 authorization for this freeze only"; E2 reading (b)). Written by the orchestrator before the evaluation tool runs. Raw console output is under `modules/entity-resolution/target/wo728-freeze/` (`e1-listing.out.txt`, `e2b.out.txt`).

## Authorization (er-evaluation-authorization-v1)

File: `/home/namkhanh/scholarchain-er-inputs-e1-2ccedbb5/authorization-e1-2ccedbb5.json`, read-only, SHA-256 `68dfbc59da872f1ddc6c561d7dd4a5b72be80423c07ae68235c8b894f09e0a78`.

| Member | Value |
|---|---|
| freezeManifestSha256 | `2ccedbb59625e4fc593f74a651ead8c76520a0ba8659a0abcff8a827d24c2fad` |
| goldRoot | `/home/namkhanh/scholarchain-er-gold` |
| privateOutputDir | `/home/namkhanh/scholarchain-er-private-e1-2ccedbb5` (new) |
| reportLocation | `/home/namkhanh/ScholarChain/docs/phase-05-evaluation-2ccedbb5` (new) |
| b2 return | `…/heldout/e1-2ccedbb5/return-template.csv`, `905f9bbf39caeb6c375043f448fcf405955e3daade29a5608da6c3323e56bf91` |
| 4e return | `…/heldout/e1-2ccedbb5/ScholarChain-24-human-reviewed.csv`, `50a642632a8d82d8a50a7aadf0ae4166a99355295f5403cd3ebabb0d6920797d` |
| b2 package entries | issued `manifest.json`, `712016ba…c67a` (below) |
| 4e package entries | own form, `53294f19…5746` (below) |
| Decision and J11 run directories | the frozen `real-728` runs, at their recorded absolute paths (below) |
| heldOutResultFreezeSha256 | `null` |
| labelsSeenDuringTuning | `false` |

The orchestrator has not opened either return file. Only the frozen evaluator opens them, at E4.

## E1 listing (2026-11-13T01:02:51Z)

- Private output directory `/home/namkhanh/scholarchain-er-private-e1-2ccedbb5`: **absent**.
- Report location `/home/namkhanh/ScholarChain/docs/phase-05-evaluation-2ccedbb5`: **absent**. Its parent `docs/` is a directory, with no `er-eval-staging-*` entry in it.

## Publication and run history (the basis for the two held-out members)

- **No evaluation report has been published on these 200 pairs under any freeze manifest.**
  - A search of `/home/namkhanh`, outside the gold root, `target/` and `.git`, finds no `phase-05-evaluation*`, `er-eval-staging-*` or `attempts.jsonl`.
  - No `attempts.jsonl` anywhere in the repository names freeze `2ccedbb5…`.
  - The only `evaluate --authorization` mentions in docs/agent-runs are record 608, which says "Implemented, never run", and usage text in record 726.
  - `2ccedbb5…` is the first and only freeze manifest. So `heldOutResultFreezeSha256: null`.
- **No label was seen during tuning.**
  - Record 552 made all 200 pairs an evaluation reserve, excluded from calibration, tuning, prompts and fixtures.
  - The engineering lane never read either return file: records 169, 552, 728 and 755. Every tool and order in records 609–754 excludes the return CSVs and the gold directory.
  - The policies, thresholds, prompts and decision runs were accepted and frozen before this authorization: C2 `9f63bc9`, C5 `d672e2e`.
  - The development set is unlabeled.
  - So `labelsSeenDuringTuning: false`.

## Inputs (orchestrator tool under SD-14; outside the repository, read-only)

- **Builder:** `pool/build_e1_entries.py`, SHA-256 `09395dd5116120461a95aaf7808a1c5d861671a4cb73a164e409216a171af9c9`, run once with exit 0. Output: `pool/build-e1-entries-run1.out.json`. Directory: `/home/namkhanh/scholarchain-er-inputs-e1-2ccedbb5/`.
- **b2:** `b2-manifest.json` is the member `blind-package-b2-01/manifest.json` of the issued ZIP, byte for byte.
  - The ZIP was opened only after its SHA-256 equalled EV §1.1 `9c632e4d…`, and only that member was read. Nothing else in the gold root was listed or opened.
  - Contents: 176 cards (44 WORK, 132 MENTION).
  - The recomputed membership `6f5902db…` and key-line `0a29a47b…` digests equal EV §1.1.
  - Every card's K equals base run B's K for that ID.
- **4e:** `4e-entries.json` is in the own form, built by record 535 §2 from the 4e candidate run and its bound J01/J02 runs.
  - Contents: 24 entries (5 WORK, 19 MENTION), 24 distinct K, 5 distinct P.
  - Membership `3f1e11fa…`. The base run and completion equal the freeze manifest's 4e binding.
  - Cards are numbered 1–24 in sorted ID order.
- **Freeze manifest copy:** `er-evaluation-freeze-v1.json`, from `git show d672e2e:<path>`. Blob `f6b5e9d3…`, identical to the committed C5 blob, SHA-256 `2ccedbb5…`.
- **Evaluator jar copy:** `evaluator.jar`, SHA-256 `72ed56384729bcce2e060f8ac001165fdec6cbaf3f75a3cdda3cd77d56c124dd`.

## E2, reading (b) (2026-11-13T01:02:39Z)

- **Execution worktree:** `/home/namkhanh/scholarchain-e2-c4-32b660f`, a `git worktree add --detach` of `32b660f`. HEAD is `32b660f38778eeee5d4fcd7b6451cae38a1f0eb9` (DETACHED), which equals the manifest's `code.commit`.
- **Clean trees:** `git status --porcelain -- modules/core modules/hadoop modules/entity-resolution prompts` is empty.
- **The manifest is committed:** blob `f6b5e9d3…` in `d672e2e`, whose parent is `32b660f`. `--freeze` names the byte-identical copy above.
- **Frozen run artifacts:** each was re-hashed in place under `modules/hadoop/target/5a/real-728/`. None was regenerated. Every value equals the manifest:
  - b2 Dc `40dffd58`, run-outcome `44e52753`, parts `9ca0c00e` and `4a5b4e6c`, J11 `b59349f3`;
  - 4e Dc `3083354e`, run-outcome `0159c215`, parts `48375f18` and `0b4623c1`, J11 `3a1c6fee`.
- **check-freeze** with `--repo-root` set to the C4 worktree printed **`FREEZE_VALID 2ccedbb59625e4fc593f74a651ead8c76520a0ba8659a0abcff8a827d24c2fad`**, exit 0.

## L3 limitation accepted by the human (record 755)

- The human accepted historical source-record IDs and documentation-only matches outside the prohibited classes, as disclosed in record 747: testResources 43 files and other 887 files, with prompts, policy and fixtures all 0.
- The acceptance is conditional on review confirming no label-bearing, tuning or prohibited-fixture use. That review is in order 759, with its report as record 760.
- The report must keep the path-class counts and this limitation.
