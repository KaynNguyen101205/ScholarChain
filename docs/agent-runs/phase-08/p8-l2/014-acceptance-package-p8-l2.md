# Record 014: P8-L2 package for owner acceptance (PROPOSAL)

Author: orchestrator, 2026-11-13. This is a proposal. It does not record acceptance and does not
authorize staging, committing, pushing or merging. Nothing is staged. Full Phase 8 remains OPEN.

## 1. Snapshot

Worktree `/home/namkhanh/ScholarChain-phase08-embedding`, branch `phase-08-embedding-local`, HEAD
`eed8da8ec816e5393cdbf1f3a089a803eecc8c29` (unchanged; all P8-L2 work uncommitted). `git diff --stat
eed8da8`: 8 files, +844/-139; 6 new source/test files; no deletion.

- Manifest of the 14 changed implementation, test and document paths:
  `014a-final-snapshot.SHA256SUMS` (SHA-256 `d32180d1e25ccf12a6df57733cb99df0510fa782919a34bb4a9bc39922bc4c9a`);
  concatenation of the 14 files in path order `2e5e8a3dd78a883ec14053270d69226b89e7d3cbb0e901f853d472ea5abcca09`.
- Owners: `modules/storage/**` storage-engineer (P8-S9, P8-S10); `tests/adversarial/embedding/**`
  test-engineer (P8-T5); `docs/agent-runs/phase-08/p8-l2/**` orchestrator-assembled evidence.
- Not touched: `modules/core`/`core212`, `build.sbt`, `project/*`, `modules/rag/**`, `prompts/**`, the
  constitution, the 21 semantic-context v1 binding files (re-verified after the check), other worktrees.

## 2. Expected (record 001, frozen before implementation) versus observed

Observed by the independent suites (P8-T5, 201/201 after) and the module suite `P8l2PoliciesSpec`; both
assert the exact values. "calls" = fake provider `embed` invocations.

### PB1 metadata-only update

| Step | Expected | Observed |
|---|---|---|
| 1 run 1 fpA R1,R2 | calls 1, embeddingCalls 2, written 2, SELECTED, exit 0 | same |
| 2 run 2, R1 `sourcePointer` changed | **calls 0**, written 0, alreadyCurrent 1, metadataUpdated 1, reused 0, LIVE_SET_UPDATED, exit 0; vector bytes unchanged; query returns new value | same; R1 vector file bytes and inode unchanged; query hit `sourcePointer` = new value; event `metadata-updated` |
| 3 run 2 replay | calls 0, written 0, exit 0, non-per-run state byte-identical | same |
| 4 run 3 same input | calls 0, alreadyCurrent 2, metadataUpdated 0, UNCHANGED | same |

### PB2 permanent failure in a batch

| Step | Expected | Observed |
|---|---|---|
| 1 W1,W2,W3, W2 bad | calls 4 `[3,1,1,1]`, texts 6, embeddingCalls 6, written 2, 1 rejection W2 (`vectorKey`, `work:W2`, `provider-permanent`, permanent, attempts 2, provider reason), BLOCKED `incomplete`, exit 2 | same (chunkOrdinal 0; W1/W3 `SUCCEEDED`, W2 `FAILED_PERMANENT`, all `sendAlone`) |
| 2 replay same run | **calls 0**, rejection unchanged, exit 2 | same |
| 3 new run W1,W3 | **calls 0**, reused 2, SELECTED, exit 0 | same |
| 3' new run W1,W2,W3 | calls 1 `[1]`, W2 attempts 1, exit 2 | same |
| 4 maxAttempts 1 | calls 1 `[3]`, 3 rejections, F3 batch-level detail | same |

### Generation switch

| Step | Expected | Observed |
|---|---|---|
| 2 fpB R1,R3 (R2 absent) | **calls 0**, written 0, no generation created, BLOCKED `incomplete-relative-to-selected`, fpA selected and byte-identical, exit 2 | same; no queue item, no document; event `switch-blocked-before-embedding` |
| 3 replay | calls 0, same outcome | same |
| 4 fpB R1,R2,R3 (permitted) | calls 1, embeddingCalls 3, written 3, 1 generation, SELECTED fpB, exit 0 | same |
| 5 queries | fpA refused `fingerprint-mismatch`, fpB answered | same |
| Existing fpB lacking R2 | (record 001 s3.3) calls 0, live set unchanged | same (independent test) |

### Regression

| Item | Expected | Observed |
|---|---|---|
| Runs A-D counts (record 008) | A 5 calls, B 0, C 4, D 1 (1 rejected, exit 2) | identical; `metadataUpdated` 0 in every run |
| Runs A-D state bytes vs record 051 | byte-identical, events excluded | **all files identical except 4 `report.json`**, which differ only by 6 x `"metadataUpdated":0` each; stripping them gives record 051's hashes exactly (stated deviation) |
| PB3 crash recovery, PB5 carried key, PB1 controls, goldens | pass unchanged | `GenerationCompletenessSpec`, `Pb3CommitSelectCrashSpec`, `CarriedIdentitySpec`, `Pb5CarriedIdentitySpec`, golden suites pass; files unchanged |

## 3. Embedder call counts (fake provider only)

PB1 steps 1-4: 1, **0**, **0**, **0**. PB2: 4, **0**, **0**, 1 (3'), 1 (fallback). Switch: 1 (setup), **0**,
**0**, 1 (permitted). Runs A-D units sent: 5, 0, 4, 1. Real provider calls: **0**. AWS operations: **0**.

## 4. Gates and review

| Gate | Result | Record |
|---|---|---|
| Independent tests before implementation | 201 run: 178 pass, 23 fail (all new/updated, as designed) | 006 |
| `storage/test` after | 99/99 | 007 |
| `rag/testOnly scholarchain.adversarial.embedding.*` after | 201/201 | 007 |
| Format | `scalafmtCheckAll`, `scalafmtSbtCheck` pass | 007 |
| Runs A-D replay | counts identical; bytes as in section 2 | 008 |
| Full `sbt check` (JDK 17) | exit 0, all 9 projects Passed (rag 274, storage 99), boundary clean, marker 13:19:36 | 012 |
| `code-reviewer` P8-CR9 | **APPROVE** (3 LOW doc findings, fixed) | 010 |
| `code-reviewer` P8-CR10 delta | **APPROVE** | 013 |

## 5. Handoffs

- P7 -> P8: record 004. Binds to `e0fb89f` (tree `8cd39040...`), 12 pinned files; interface symbols of
  `vectors`, `s3`, `dynamodb.RunLedger`; incompatible key policy and metadata vocabulary versus the P8
  seam; D-1..D-6 and P8-1..P8-12 open. Phase 7B (`9dd4f11`) observed, not used.
- P8 -> P9: record 005 + `005a-semantic-context-v1.SHA256SUMS` (21 files at `33ca7b0`, manifest SHA-256
  `17889d4a...d878`). Offline command verified from the Phase 9 worktree (21/21, exit 0; negative
  control fails), re-run after the check: 21/21.

## 6. Proposed acceptance statement (for the human to adopt, edit or reject)

> P8-L2 is accepted as **local preparation only** at the snapshot in record 014 section 1. PB1 and PB2
> are resolved locally under the policies of record 001 section 3, and the switch pre-check rejects an
> uncovered switch with zero embedder calls while the active generation is preserved. Independently
> checked by the orchestrator: the before/after test counts, Runs A-D counts and byte comparison, the
> full `sbt check`, the handoff hashes. Reported by agents and not re-derived: design rationale,
> per-test semantics, review verdicts. NOT RUN: any real provider, AWS, real data, spending.

## 7. Open owner decisions and remaining dependencies

1. PB2 partial commit (today the index stays blocked while any unit failed; valid vectors are stored and
   reused by the next run).
2. PB2 cross-run quarantine (today up to `maxAttempts` attempts per new run ID; one when the other units
   are reused). Record 001 section 6 item 2's "one attempt per new run ID" is imprecise (record 013).
3. PB1 for chunks carried into a switch (they keep the target's stored metadata; PB1 controls pinned).
4. Real-adapter PB1 versus Phase 7 P8-12/D-3 "vectors are never overwritten" (record 004).
5. Promotion items unchanged: PB3-real, PB5-real; D-6/D13 canonical adapter before any merge;
   dependencies D1-D9 (P8-L1 record 019), Bedrock quota UNVERIFIED.
6. Non-blocking INFO: records 010 (8 notes) and 013 (3 notes), notably the lenient `metadataRecord`
   parse and the untested `incomplete` -> `incomplete-relative-to-selected` code change.
7. Housekeeping still pending approval: `/tmp/p8t1-*` cleanup (P8-L1 record 031). New local state:
   `target/p8l2-runs/`, `target/p8l2-gates/` (ignored build output).

## 8. Human decisions requested

(1) adopt, edit or reject section 6; (2) decide items 1-4 of section 7 or defer them; (3) authorize or
decline a commit of the 14 paths in `014a-final-snapshot.SHA256SUMS` plus `docs/agent-runs/phase-08/p8-l2/**`.
No push or merge is requested.
