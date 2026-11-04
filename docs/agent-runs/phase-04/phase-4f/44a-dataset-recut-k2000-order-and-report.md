# 4F step 5: the k=2000 re-cut, its order and report (recorded by the orchestrator; answers `50` finding 1)

This record was written late. The order went to dataset-engineer by message (SendMessage) on the same agent that ran `43`, right after the k decision in `45`. The decision, the order, the execution and the report all came before the k=2000 runs in `46`. They were not filed as a record at the time. This record closes that gap. Nothing here is reconstructed: the order text is the message as sent, and the report is the agent's hand-back.

## The order, as sent (order 4F-DATASET-RECUT-2)

> Orchestrator order 4F-DATASET-RECUT-2 (same authority and constraints as /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4f/43-dataset-recut-order.txt; the k decision is in 45-calibration-and-k-decision.md). The frozen calibration rule selected the fallback k = 2000. Run exactly one invocation, from the repository root:
>   python3 -B datasets/scripts/recut_dblp_extract.py --execute-recut --k 2000
> Expected SHA-256 (24 A-9): 2b96c739678f4376a6304426716584701322d7f43a9ff94fa4bc1bf13c634ece. A mismatch, refusal or non-zero exit STOPS; do not retry. Report the exit code, output path, bytes, SHA-256 and match, meta path and SHA-256, and records per type. Read only the derived extract and measurement; never the dump or DTD. No other writes; no staging, commit, push or cleanup. End with the report contract.

**Authority:** human order `28`, which authorizes the derived-extract re-cuts, the k=2000 fallback and the stopping rules; H1 item 3; and the k decision in `45`. Owner: **dataset-engineer**.

## The report (dataset-engineer hand-back, summary)

**STATUS: COMPLETE.** The agent read the k decision at `45` line 55.

| Item | Value |
|---|---|
| Command | `python3 -B datasets/scripts/recut_dblp_extract.py --execute-recut --k 2000`, run from the repository root |
| Exit | **0**. It ran once, with no retry |
| Output | `datasets/cache/derived/dblp/2026-10-03-raw-shape-pass-v1/recut/dblp-raw-recut-v1.k2000.h2-seven.xml`, untracked and ignored, create-exclusive (CREATED) |
| Bytes | 5,938,931 |
| SHA-256 | `2b96c739678f4376a6304426716584701322d7f43a9ff94fa4bc1bf13c634ece`, which **matches A-9** |
| Meta | `dblp-raw-recut-v1.k2000.h2-seven.meta.json`, SHA-256 `96d0fd16d4bc2e96bbf462133ba22e28fe8237cb59b418e7442b4130d54e3d0c` |
| Records | 12,027: article, inproceedings, proceedings, book, incollection and phdthesis 2,000 each, mastersthesis 27. `data` excluded |

**Further checks the agent reported:**
- **Prolog:** the same as at the other k values. `]>` is on line 75, `<dblp>` on line 76, and the file ends `</mastersthesis>\n</dblp>\n`.
- **Path:** it passes J01 path safety.
- **Inputs, equal to the meta record:**
  - the extract, `fd2db14c…4c58` (34,751,165 bytes);
  - the measurement record, `be5610a9…23ce`;
  - the policy, `aa93d968…e2e2`.
- **Reads:** neither the dump nor the DTD was read, and there was no network or AWS use.
- **No tracked change:** `git status --porcelain=v1 --untracked-files=all` was identical before and after the run.
- **The re-cuts from `43`** were re-checked and are unchanged: k=500, 1000 and 3000 still match A-9.

**Cross-check by the orchestrator:** `gates/krun-2000/input.sha256` = `2b96c739…3c634ece`. The k=2000 runs consumed exactly this file.

**Correction to `44`:** its "k=2000 was not cut" was true for order `43`. The k=2000 cut came later, under this order.
