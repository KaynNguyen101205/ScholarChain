# Record 019 — WO-P14-PRESERVE-01: evidence preservation and recovery of the CR3 snapshot bytes (orchestrator)

This record supplements record 018 and leaves it unchanged; record 018's SHA-256 is still `fb8d00df7427c768f82d35d7aca57abf5378b441bb4977add2bbc6b3f43e429a`.

What this record does not do:
- It does not record a new human decision or a reviewer verdict.
- It does not change any live deliverable.
- Nothing was staged, committed or pushed, no other checkout was changed, and no network call was made.

Status that stays unchanged:
- Commit authorization: NOT GRANTED.
- Smoke and rehearsal: TABLETOP.
- Actual deployment: PENDING.
- Phase 14: OPEN.

## 1. Acknowledgement of the preservation failure

The orchestrator sent WO-P14-D2 and D2R1 to deploy-engineer with instructions to rewrite the reviewed deliverables in place. It did not first keep a copy of the CR3-approved bytes. The human then accepted exactly that CR3 snapshot (record 018), whose bytes were no longer on disk.

The process failed in one specific way: before the CR3 snapshot was superseded, its bytes were not preserved in the repository. A reviewed snapshot should be copied before any further write order touches it.

Section 3 records how the bytes were recovered afterwards.

## 2. Preservation of the current evidence

Before any investigation, the current evidence was copied to `docs/agent-runs/phase-14/p14-local-01/preserved/cr5-current-snapshot/`:
- Each file was copied with `cp -p`, and `cmp` reports every copy IDENTICAL to its original.
- The live files are unchanged.
- `PRESERVATION-INVENTORY.tsv` (SHA-256 `ec48601b46771024dac66933f25ec0b44c1d960670512979bca2dcba640bf73c`) lists the original path, byte length, SHA-256, copy path and `cmp` result for each file.
- `MANIFEST.sha256` (SHA-256 `52588f6fcf83e7083d1389dbee75764cc756cfe1bedf1a6173cc4d015110ba98`) verifies 11 of 11 OK.

**Correction.** My first attempt produced a faulty inventory and manifest: each one included a metadata file that was still being written, which gave one empty row and one self-referencing mismatch. I regenerated both, excluding the metadata files. The copied files were not affected.

| Original path | Bytes | SHA-256 |
|---|---|---|
| `reports/deployments/phase-14/deployment-record-template.md` | 34972 | `0cfd99b86944d04759a24991b817a2fe374b9bcf4008bd894ba96d32e42d4e6a` |
| `reports/deployments/phase-14/local-rehearsal.md` | 30038 | `66c0b360186c013f76ff94667a55020aaaa031ca26449562d954299607f266b2` |
| `reports/deployments/phase-14/vector-binding-publication-design.md` | 53535 | `9256ce787c1652ef4deab74abe5deaf509c032968a8426bbbc62696d7a220162` |
| `reports/deployments/phase-14/phase-14-local-report.md` | 56292 | `bb4a2787e3c92a426999313ef3a40ff4a51c681ed66d0468db65c74d31f4d95a` |
| `reports/deployments/phase-14/p7-binding-tool-delta.md` | 18135 | `cbf57ebe2ad745b369cf48859aadee2d02b5122754daf17dd61dcd8345b00627` |
| `…/014-wo-p14-d2-deploy-engineer-report.md` | 4041 | `393339d5d01f47edadff55deb43ef52a17f464671b177d90f09c4ac6e38708d5` |
| `…/015-t2-cr4-reports-and-p8-relay-correction.md` | 5694 | `422f770fda3af65876e1b6207b75ac04e1855e99d7d5d7876ecabfe4de597c53` |
| `…/016-wo-p14-d2r1-repair-report.md` | 3100 | `5889dcfcf4e3b7c15537cb97d6e3711a8991d58e9a6561fec37abe7a9e7a6265` |
| `…/017-cr5-approve-t2r1-pass-and-acceptance-package.md` | 5618 | `dc411d8e941ae45855f3d1d7bb27300469355a3924d2d86e0aa3b199c7eef398` |
| `…/018-human-acceptance-p14-local-preparation.md` | 7489 | `fb8d00df7427c768f82d35d7aca57abf5378b441bb4977add2bbc6b3f43e429a` |
| `…/ACCEPTANCE-ALLOWLIST.sha256` | 10199 | `dc4665674538bc80a4a90c776ac850663943ef5fa99c599e86c1d718fe54cb02` |

## 3. Recovery of the CR3 bytes

### 3.1 Lead and scope

**The lead.** deploy-engineer's D1R2 run produced the CR3 snapshot. Its report (record 011) says it rewrote all four files in full with the Write tool. A Write tool call carries the whole file content as its input.

**The source examined.** Only this Phase 14 session's retained subagent transcripts, under `/home/namkhanh/.claude/projects/-home-namkhanh-ScholarChain-phase14/e088040a-afc3-4661-af95-8907474123e4/subagents/` (15 `agent-*.jsonl` files). These are the same files as `…/tasks/*.output`, which are symlinks to them.

**Not examined:**
- other sessions, other phases, credentials or secrets;
- the network;
- the broad `*.md` search, which was not repeated.

### 3.2 Method

**The script.** `preserved/cr3-recovered-snapshot/tooling/recover_writes.py` ran with `python3 -I`. It:
- parses each JSONL line;
- selects `tool_use` blocks named `Write` whose `file_path` is one of the four deliverables;
- encodes the `content` input as UTF-8 and computes its SHA-256;
- prints only metadata;
- saves a candidate only when the hash is an **exact** match to the CR3 hash in record 018.

**Self-consistency check.** The same extraction reproduces every other recorded state of these files. These matches show that the extraction is byte-faithful:
- D1 (agent `acc1376…`): `7b4cc1fa…`, `1b3a096c…`, `4492966d…`, `d2a22deb…`, equal to record 006.
- D1R1 (agent `a3956a9…`): final `4e8a5ed7…`, `6245a874…`, `0c77bea2…`, `c593f832…`, equal to record 009.
- D2 (agent `a52a733…`): final `0cfd99b8…`, `66c0b360…`, `30a28f6a…`, `82964fd3…`, equal to record 014.
- D2R1 (agent `ad12805…`): final `9256ce78…`, `bb4a2787…`, equal to record 016 and to the live files.

### 3.3 Results

Every CR3 file is the **last** Write of that file in the D1R2 transcript. For `local-rehearsal.md`, an earlier D1R2 write (`efb7cefe…`, 24979 bytes) was superseded at L152.

**Transcript provenance:**
- File: `agent-af08074e90733c197.jsonl`, SHA-256 `89cdee14e22973855b09b0e31a34f4d72606cd9bfbbd3d7e43f29ea55dba51bf`, 1956786 bytes.
- Its `.meta.json` reads `agentType: deploy-engineer`, `description: "WO-P14-D1R2 second repair"`, `finished: true`.
- Note: this transcript is outside the repository and may later be cleaned up. The recovered bytes are now kept inside the worktree.

| Accepted artifact | Accepted SHA-256 (record 018) | Recovery source (D1R2 transcript line, tool_use id, timestamp) | Candidate SHA-256 | Bytes | Result |
|---|---|---|---|---|---|
| `deployment-record-template.md` | `f0d002fd267a27eb965680cf014ddac6d00ca06b6ee51ca6e99e367a84f07fae` | L116, `toolu_01FBD4KfPdxYDsjxNUqia9uY`, 2026-11-14T18:04:31.996Z | `f0d002fd267a27eb965680cf014ddac6d00ca06b6ee51ca6e99e367a84f07fae` | 33390 | **RECOVERED** |
| `local-rehearsal.md` | `edf88abccafca4ce22be137e6c64cd21addc3cafceae433197647a4a6aa9e691` | L152, `toolu_01KUznngCKpupQN3tDkRjoZD`, 2026-11-14T18:10:41.615Z | `edf88abccafca4ce22be137e6c64cd21addc3cafceae433197647a4a6aa9e691` | 25428 | **RECOVERED** |
| `vector-binding-publication-design.md` | `813ea5d1dc4d6c4b74a4047869d7bf64f645449dc3aa586e4acef54e32b2f893` | L123, `toolu_013U9t8koAYiL4z582Z7GHC4`, 2026-11-14T18:06:34.384Z | `813ea5d1dc4d6c4b74a4047869d7bf64f645449dc3aa586e4acef54e32b2f893` | 43648 | **RECOVERED** |
| `phase-14-local-report.md` | `f9a4742a46c653949c269f473b25b4cde37cdc0044e8c945ca1eb76702784842` | L130, `toolu_016gYsNoRUY7UDpwBJ5ZvYLd`, 2026-11-14T18:08:01.692Z | `f9a4742a46c653949c269f473b25b4cde37cdc0044e8c945ca1eb76702784842` | 27920 | **RECOVERED** |

**Where the recovered bytes are kept.** `docs/agent-runs/phase-14/p14-local-01/preserved/cr3-recovered-snapshot/reports/deployments/phase-14/`, kept separate from the live files. `MANIFEST.sha256` (SHA-256 `adce047b556882260c18aca3b13db96ffd3124a6be70784d35174b7574dd33ac`) verifies 9 of 9 OK. It covers:
- the 4 recovered files;
- the 4 diffs;
- the extraction script.

## 4. Snapshot identities (kept distinct)

| Snapshot | What it is | Status |
|---|---|---|
| **CR3** | The four files at the record 012 §1 hashes, accepted by the human in record 018 | **Human-accepted (local preparation). Bytes RECOVERED** (§3) and preserved under `preserved/cr3-recovered-snapshot/` |
| **CR5** | The current live files: the four deliverables at the §2 hashes | Reviewed: CR5 APPROVE and T2R1 PASS (record 017). **NOT human-accepted** |
| **P7 CLI delta** | `p7-binding-tool-delta.md` (`cbf57ebe…`) plus the DP-08 and DP-12 rows for P7 `5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131` | **POST-CR3 supplement. NOT covered** by the CR3 acceptance |

Unchanged in every snapshot:
- the historical P7 comparison, pinned to `1581466181be4eac23bd164497bdb3dd8c1800d6`;
- the restoration-retry stop, labeled PROPOSED P14 operating policy.

## 5. Retained comparison CR3 to CR5 (evidence for any separate CR5 decision)

The diffs were generated with `diff -u` from the recovered CR3 bytes to the live CR5 files. They are stored in `preserved/cr3-recovered-snapshot/diffs-cr3-to-cr5/`. Line counts, approximate (lines beginning with a single `+` or `-`):

| File | Added | Removed | Hunks |
|---|---|---|---|
| `deployment-record-template.md` | 25 | 17 | 8 |
| `local-rehearsal.md` | 38 | 13 | 6 |
| `vector-binding-publication-design.md` | 46 | 14 | 6 |
| `phase-14-local-report.md` | 127 | 32 | 8 |

`p7-binding-tool-delta.md` exists only in CR5 and has no CR3 counterpart.

The substance of the changes is described in records 013-016:
- the lock clarification (F28a-F28e);
- the route question reframing (DP-19, DP-20, Q-F-1);
- the DP-13 decision brief;
- the POST-CR3 P7 `5a410da` dependency refresh;
- the label and wording fixes for CR3 P1-P6 and T1R2 L-1..L-5.

These diffs were not independently reviewed as diffs. CR4, CR5, T2 and T2R1 reviewed the CR5 files as whole files.

## 6. Repository state

| Item | Value |
|---|---|
| Branch | `phase14/deployment-local` |
| HEAD | `234cc8ccafaa29a6a35791bcc91c0465b687d8df` |
| Index | empty |
| Status | `?? docs/agent-runs/phase-14/`, `?? reports/deployments/` |
| Live deliverables | unchanged; the hashes in §2 still hold |

## 7. Next decision (for the human; not requested by this record)

The human accepted the CR3 snapshot, and its bytes now exist in the repository. The live files are the CR5 snapshot, which is not accepted. Before any commit decision, the human decides which snapshot should be the basis:
- **(a)** the accepted CR3 bytes, recovered at the `preserved/cr3-recovered-snapshot/` path;
- **(b)** CR5, which would first need its own separate acceptance, with the §5 diffs and records 013-017 as evidence;
- **(c)** CR3 now, with CR5 and the P7 delta kept as a separately decided POST-CR3 supplement.

Copying recovered bytes back into the live paths would be a write to deploy-engineer-owned files. It needs an explicit instruction and is not done here.
