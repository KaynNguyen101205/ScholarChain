# Record 032: R5 code-reviewer verdict (record 028; S6) — read-only

Reviewer: code-reviewer (same instance as R2-R4). Work order: record 031. Received 2026-11-13.
**A verdict on proposal text is not human approval, adoption, or authorization to implement.**

## 1. Reviewer report (verbatim)

```text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: R5, Phase 7B (record 031). Read-only review of two things:
- phase-7b record 028, decision proposals revision 6, self-contained, replacing records 007, 019 and 023;
- the S6 edit to UPSTREAM-VALIDATION.md (record 030).
I authored none of the reviewed work. Build variant: no Scala source changed; S6 is documentation only.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none
TEST RESULTS: none run. No test reads UPSTREAM-VALIDATION.md (`StorageDocGoldenSpec.scala:22` reads only STORAGE.md). Record 015's `check` still covers every tested file.

VALIDATION RESULTS:
- I checked every changed passage of record 028 against the code, and compared the rest line by line with record 023.
- For UPSTREAM-VALIDATION.md:
  - I re-read lines 1-16 and 184-193.
  - I re-read the S4-repaired lines, which are now shifted by one: 42, 60, 83, 116, 128 and 129. They are unchanged.
  - `gates/S6/verify-after.txt` ends with `refs 138 diffs 0`.
- I read two git refs directly, read-only, from the shared git directory. I opened no other checkout's working tree:
  - `refs/heads/phase-08-embedding-local` = `33ca7b01736c2ced48a98b265d21efca7d48d4d9`
  - `refs/heads/phase-07-storage-local` = `e0fb89f…`
  - I did not verify the commit subject or date; they come from record 027 §2.
- I could not recompute hashes. Record 030's before-hash `791ccf48…` equals record 025's after-hash, and its after-hash `f95f965d…` equals `gates/S6/s6-files.sha256`. The orchestrator's two-hunk `diff` (`10,12c10,13`, `190c191`) is consistent with the file now having 192 lines and with every later line moving by exactly one.

VERDICT (delta, now including S6): APPROVE
- Status paragraph (lines 10-13): it points to record 028, says it is under review, lists records 007, 019 and 023 as history, and still says D-1 to D-6 are pending and not implemented.
- §5, Phase 8 row (line 191):
  - The commit statement matches the ref.
  - "Not merged into this branch" is consistent: this branch's ref is still `e0fb89f`.
  - It does not call the commit an accepted contract.
- §5, Phase 6 row (line 190): unchanged. It is consistent with `refs/heads/phase-06-local-prep` still being at base `234cc8cc…`. No new commit exists there.
- I found nothing else changed.

VERDICT (record 028): APPROVE
- The proposal text is accurate and implementable enough to present to the human.
- Every remaining finding is Low (R8-1 to R8-3). None of them blocks presenting the proposal set with those findings listed. They should be settled in the implementation work order if Option A or D-1 is chosen.
- This is a verdict on proposal text only. It is not human approval, adoption or authorization to implement. The human decides D-1 to D-6.

=== R7 findings carried by record 028 ===
- R7-1 is fixed:
  - The vector pre-check uses `VectorStorePort.getVectors` (`VectorStore.scala:47-52`, at most 100 keys per call).
  - It reads `runId` from the stored metadata, written at `VectorLoader.scala:177`.
  - Its reasoning matches the code: keys at `:41-54`, non-Neptune subjects at `:63-69`.
  - It runs before any staged file, job or put (`028:152-166`). One gap remains: R8-1.
- R7-2 is fixed:
  - Serial loading is stated as a precondition (`:176-182`).
  - The remaining failure mode and its recovery are stated (`:183-188`).
  - The Consequences no longer depend on file order (`:191-193`).
  - The lock wording is not implementable exactly as written: R8-2.
- R7-3 is fixed. It cites `LoadProvenanceSpec.scala:190-217`, which loads `G.neptuneInput(run2)` and asserts `r.loaded` at `:194`. Item 7 names storage-engineer.
- R7-4 is fixed:
  - The D-2 heading now says "amended", and the amendment is stated (`:98-100`).
  - The timing note is restored (`:121-122`) and matches Phase 7A `026:52`, plus the D-4 dependency.
- R7-5 is fixed. Lineage zones are restricted to raw, curated, graph and semantic-context (`:52-54`), and the citation `LogicalNames.scala:118-120, 143-144` is accurate.
- The rest is unchanged from record 023, which I reviewed in R4, apart from the small undisclosed edits listed in R8-3. That covers:
  - D-1 items 1, 2 and 4-6 and the owners;
  - D-3 facts, items 1-3 and 5, Option B, Vectors and the Unverified list;
  - D-4, D-5, D-6 and the status list.
- No statement treats unverified AWS behavior as known.

FINDINGS

R8-1 | Low | /home/namkhanh/ScholarChain-phase07-storage/docs/agent-runs/phase-07/phase-7b/028-decision-proposals-revision-6.md:159-162
- Defect: the vector pre-check reads keys "in the index version the plan binds", but for a run's first load that index does not exist yet. The guard runs before `ensureIndex` (`VectorLoader.scala:201-225`, `:360`), and on a missing index `getVectors` returns a permanent "index … not found" (`VectorStore.scala:142, 219`).
- Failure input: the first run against a fresh index version. Read as written, the guard gets a permanent failure, which an implementation could reasonably treat as a refusal. Every first run would then be blocked.
- What the text should add:
  - call `getIndex` first (`VectorStore.scala:38`), and treat an absent index as no collision;
  - an existing index with another definition is already refused by the binding and `ensureIndex` path;
  - the real service's missing-index response is unverified.
- Owner: orchestrator (proposal text). If adopted: storage-engineer.

R8-2 | Low | /home/namkhanh/ScholarChain-phase07-storage/docs/agent-runs/phase-07/phase-7b/028-decision-proposals-revision-6.md:178-180
- Defect: "a create-only lock item … released when the run reaches a terminal or PUBLISHED state" cannot be built literally on the existing path.
  - `ConditionalTablePort` has no delete (`TablePorts.scala:17-42`), so a create-only item can never be released and taken again.
  - Conditions offer only `Always`, `AttributeNotExists` and `AttributeEquals`, with no OR (`Items.scala:190-205`).
  - The existing operations can still hold a lock:
    - an item with a `holder` field, created once with `createOnly`;
    - acquired by a compare-and-set on `holder` = free (`Writers.scala:30-99`; `updateItem` at `TablePorts.scala:25-30`);
    - released by a compare-and-set on `holder` = this run;
    - re-acquired idempotently by the same run after a lost acknowledgement or a crash.
  - "Terminal or PUBLISHED" should read "PUBLISHED or ABANDONED": FAILED is not terminal, because it can move back to LOADING (`RunLedger.scala:31-38`). Under resume-never-replace, a FAILED run therefore keeps the lock until it is published or abandoned. The text should say so.
  - The lock key needs a defined identifier for "target graph and index set". No such identifier exists in storage today.
- Failure input: an implementer follows the text literally, and the second run against a graph can never take the lock.
- Fix: describe the lock as a holder field with compare-and-set acquire and release, as above.
- Owner: orchestrator (proposal text). If adopted: storage-engineer.

R8-3 | Low | /home/namkhanh/ScholarChain-phase07-storage/docs/agent-runs/phase-07/phase-7b/028-decision-proposals-revision-6.md:9-12, :24-28, :100, :173-175
- Defect: the header's list of changes from record 023 is incomplete. The edits themselves are accurate and consistent. What is missing:
  - The D-1 Facts changed ("default fixture input", and the two-test list at `:24-28`).
  - D-3 item 6 now adds "or index version" (`:174`).
  - D-2 says the run-less amendment is "the only change from 026 D-2" (`:100`). In fact it also abridges 026 D-2's Rationale ("prerequisite for D-1 and D-3") and its Edits/tests list ("storage sources, all goldens, STORAGE.md, HANDOFFS") (`phase-7a/026:48, 50-51`). This was already true of record 023.
- Failure input: a reader relies on the header to find what changed, misses these edits, and believes D-2 is otherwise verbatim from 026.
- Fix: complete the header list, or soften "the only change".
- Owner: orchestrator (proposal text).

ASSUMPTIONS:
- The orchestrator's `diff` and `sha256sum` observations in record 030 §2 are accurate. I could not re-run them.
- Reading refs under /home/namkhanh/ScholarChain/.git/refs/heads is shared repository metadata, not another checkout's working tree.
RISKS:
- "Under code-reviewer review" in UPSTREAM-VALIDATION.md:11-12 goes stale once this report is stored. That is acceptable until record 028 changes again.
- R8-1 and R8-2 must be carried into any Option A implementation order. Otherwise the guard could block first runs or the lock could not be released.
MANUAL ACTION REQUIRED:
- The orchestrator may present the proposal set (record 028), with R8-1 to R8-3 listed, for the human's D-1 to D-6 decisions.
- No delta action is required.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: the human acceptance gate for the Phase 7B delta, and human review of record 028. No implementation is authorized.
```

## 2. Orchestrator disposition

- Delta: APPROVE. No further change.
- Record 028: APPROVE for presentation. R8-1 to R8-3 (all Low) are listed in the package (record 033) as
  known open points.
  - R8-1 and R8-2 must be carried into any Option A implementation order.
  - R8-3 is a disclosure gap in the record 028 header; the reviewer's text above discloses it in full.
- Record 028 is not revised again in Phase 7B. The proposal loop stops here by orchestrator decision, so
  that decision-ready text with listed Low findings reaches the human. The human may order a revision 7.
- The reviewer read refs under `/home/namkhanh/ScholarChain/.git/refs/heads`. That is shared repository
  metadata (all worktrees share one git directory), not another checkout's working tree. It is recorded
  here for transparency.
