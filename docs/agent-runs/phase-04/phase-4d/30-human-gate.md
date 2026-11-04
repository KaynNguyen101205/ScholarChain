# Phase 4D human gate

**Decision.** The human accepted the Phase 4D local, offline slice: the C5 contracts and J03/J04, for the DBLP and OpenAlex upstreams supported today. The orchestrator wrote this record on 2026-11-03 from the human's order `29`.

**What this acceptance does not do.**
- It does not complete J03/J04 in full, assignment step 2, Phase 4, G1 or G2.
- It does not resolve D1 or D4.
- It is a project decision, not instructor approval.
- It authorizes recording the acceptance and preparing a commit proposal, and nothing more: no staging, commit, push or cleanup.

**Earlier status lines.** The line "No human acceptance of 4D exists" in `27` and in the archive's `STATE.txt` was true when written. This record supersedes it.

## 1. Who decided what (kept separate)

| Source | Verdict | Basis | Record |
|---|---|---|---|
| **The human** | Accepts the slice | — | `29`, this file |
| **External review (ChatGPT)** | **APPROVE**, on archive SHA-256 `0d7bb30a47bc953d96e64fb1bb563f521756ccc644e62833a97fb3899162792a` | Inspected the source and tests. Verified 856 of 856 archive hashes, the 294-path snapshot and the 56-path delta. Compared the 244-path baseline with 4C. Replayed the retained P3 comparison (123 files, zero differences) and the demonstration comparison, and regrouped the observations independently. **Did not rerun sbt or Hadoop;** test totals were checked from the retained logs | Reported by the human. The review text is not in this repository |
| **Agent review (code-reviewer)** | APPROVE, with LOW items L1 to L4 | Read-only | `26` |

The orchestrator confirmed the gate results against the exit files and hash brackets. Neither the human nor this record claims that the human personally ran every test.

## 2. Conflict kinds confirmed

The human confirms these three kinds, under their frozen scope and namespace rules (`08` §1, `10` N2):
- `MULTIPLE_VALUES_ON_SUBJECT`;
- `KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT`;
- `KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD`.

They are **structural review signals**. They are not identity decisions, duplicate-record verdicts, or winner selection. Their source labels still read "PROPOSAL". That wording was true when written. It is left unchanged, because no source edit is authorized, and this record is the confirmation.

## 3. Clarifications the human asked for

- **P3 file counts.** The original P3 comparison (`raw/after/p3-compare.txt`) covered **214 files**, because it compared the full target trees, Hadoop `.crc` sidecars included. The replay from the retained copies (`raw/replay/p3-replay.txt`) covers **123 files**, because the `.crc` sidecars were never copied into `raw/`. Both report zero problems.
- **`PublicationGate.scala`.** It **adds 311 lines and replaces one existing guard line**: `if (job == SourceJobNames.Normalize)` becomes `else if (job == SourceJobNames.Normalize)`, placed after the new identifier-job branch. The routing for every job name that already existed is unchanged.

## 4. Carried forward

All of the following stay open:
- L3, from `26`;
- RR10 to RR18;
- every earlier open limitation in `27` §6, including RR1 to RR9, F7, F8 and G11, and the LOW items carried from 4C;
- the arXiv and S2 gap;
- step 2, which is only partly done;
- G1 and G2;
- D1 and D4.

## 5. Baseline check (orchestrator, read-only)

| Check | Result |
|---|---|
| Branch, HEAD, index | `main`, `848122c29ac2df6b99086f9798df5d9c1f72f7c4`, 0 staged |
| Final snapshot `gates/j2-check/hashes/j2-check.post.sha256` (`b0ea0387…`) | 294 of 294 OK |
| 4D delta `raw-4d-delta.sha256` | 56 of 56 OK |
| Reviewed archive, durable and session copies | Both `0d7bb30a…792a`. All 851 repository members equal the live files |
| Changes outside the 4D evidence directory | Exactly the 56 delta paths |

No drift was found, so no test was rerun.

## 6. Files outside the repository

`s6.scala`, `gate-add.scala` and `status-before-fmt.txt` stay untouched in the session scratchpad, as the human directed. They are outside the commit scope, and no cleanup was done.
