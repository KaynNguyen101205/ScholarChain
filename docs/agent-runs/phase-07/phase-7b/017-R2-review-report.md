# Record 017: R2 code-reviewer verdict on the final Phase 7B delta and record 007 (read-only)

Reviewer: code-reviewer (fresh instance; authored none of the reviewed work). Work order: record 016.
Received 2026-11-13. Section 1 is verbatim. Section 2 is the orchestrator's check.
**A verdict on proposal text is not human approval, owner adoption, or authorization to implement.**

## 1. Reviewer report (verbatim)

```text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: R2, Phase 7B (record 016). I reviewed the final uncommitted Phase 7B delta against base HEAD e0fb89f, plus phase-7b record 007. I authored none of the reviewed work. Build variant: `storage` only (Scala 3, depends on `core`). No `core`/`core212` file and no Scala 2.12 file is in the delta.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none
TEST RESULTS: none run by me. Record 015 matches the archived log:
- `gates/check/check.exit` is 0.
- `check.log` has no `*** FAILED ***` line and no `[error]` line.
- `check.log:41828-41836` gives 912 + 1737 + 1737 + 0 + 1980 + 0 + 0 + 97 + 379 = 6,842 tests, all Passed.
- `check.log:41837` reads `[success] Total time: 1001 s`.
- Test counts match the files: NeptuneLoaderSpec now has 19 tests (12 at HEAD); QuerySessionRetryWindowSpec has 9.
- I did not re-verify `pre-check.sha256`.
All results are LOCAL FIXTURE RESULTS. AWS RESULTS: NOT RUN.
VALIDATION RESULTS: every finding below was checked against the working files at the cited lines.

VERDICT (code/test/doc delta): REQUEST_CHANGES
The code and tests are correct and need no change. The only required change is two documentation fixes in UPSTREAM-VALIDATION.md (R5-1, R5-2). They are doc-only, so a full `check` rerun is not needed afterwards.

VERDICT (record 007): REQUEST_CHANGES
Reason: R5-3 (Medium) and R5-4 (Low). This verdict judges the proposal text only. It is not human approval, not owner adoption, and not authorization to implement.

=== 1. N4: QuerySession TTL versus the retry window ===
`minimumTtlSeconds` is correct for every RetryPolicy the factory admits (`RuntimeTables.scala:354-360`; `Retry.scala:74-94`).
- maxAttempts 1, including `noRetry`: minimum 1. Correct, because the Retrier makes no second attempt (`Retry.scala:130`).
- maxAttempts 2 or more:
  - Formula: `m/1000 + 1 + (m%1000 != 0 ? 1 : 0)` equals `ceil((m+1000)/1000)` for every m >= 0, with no overflow.
  - maxElapsedMillis 0 gives 1. Long.MaxValue gives 9223372036854777, as the test asserts.
  - Non-multiples of 1000 are correct: 12345 gives 14, 60001 gives 62, 59999 gives 61.
- Derivation:
  - Expired means `expiresAt <= floorDiv(now, 1000)` (`:280-281`), which starts at t0 − r + 1000·ttl.
  - The latest attempt start is retrier start + m, and the retrier starts at or after t0 (`Retry.scala:120, 133-139`).
  - So the condition `1000·ttl >= m + 1000` is exact for r = 999. Both test suites pin both sides of the boundary.
- When maxElapsed is shorter than the first backoff, the bound is conservative (it demands more than needed). That is safe.

Accepted policy is preserved:
- `item` still sets `expiresAt` once (`:261`).
- A create over an expired item is still Rejected (`:270-274`; `Writers.scala:49-50`).
- `get` still treats an expired item as absent (`:308`).
- `markAnswered` checks `isDone` before `refuse` (`Writers.scala:85-87`), as STORAGE.md says.
- The EvidenceBundle, RunLedger, ArtifactRegistry and EntityLinkCache stores are untouched. The test at `DynamoDbAdversarialSpec:385` still asserts that only QuerySession items carry a TTL.

The residual is stated honestly: STORAGE.md calls it an "ADAPTER-WIRING REQUIREMENT, not solved here". It names:
- setup time before the first attempt,
- Sleeper oversleep,
- the duration of the final put and get,
- the per-call timeout,
- the shared clock.
A test demonstrates it: a 1 ms final put past a 0 ms margin ends Rejected.

=== 2. N3: the held job-ID loop (`BulkLoad.scala:507-541`) ===
Every branch is correct:
- Lost `startLoad` acknowledgement: no ID comes back, `held` stays None, and the next attempt resubmits.
- Retryable status failure: the ID is held and the next attempt re-reads it.
- Permanent status failure: the ID is released and the Retrier stops (Permanent).
- `None`: the ID is released, an UnknownOutcome is returned, and the next attempt resubmits.
- Completed: success.
- Terminal Failed: the ID is released. A retryable failure resubmits; a permanent one stops.
- Budget exhausted while holding an ID: the result is Left(retryable "status of job X unknown"), and the files are Failed (`:562`).

Superseded IDs:
- `held` is only ever set to the ID returned in the same attempt or the one being re-read.
- A new submission happens only when `held` is None.
- So the loader never resubmits while holding an ID, and never re-reads a superseded ID.

Report fields:
- Each attempt increments exactly one of `submissions` and `rereads`, so `jobAttempts + statusRereads` equals the Retrier's attempt count.
- `retried = submissions − 1` keeps the documented meaning, "job resubmissions".
- At HEAD every attempt called `startLoad`, so the old and new numbers coincide on pre-existing paths. The only changed existing assertion (`NeptuneLoaderSpec:89`) is a strengthening.

Scope:
- No new port operation, JobState or job-identity scheme was added.
- STORAGE.md, HANDOFFS.md and both spec headers say the fake results are not evidence of Neptune's behavior.
- The AWS verification requirement is stated.

=== 3. N2 ===
- STORAGE.md (N2 paragraph and the amended validation sentence) matches `LoadValidation.scala:36-71, 197-201`: `producerRunId` is in no required list and is parsed only when present.
- Builder emission is pinned at `LoadProvenanceSpec:190`.
- The text defers the requirement to D-2 and does not pre-empt it.

=== 4. R3-6 type oracle and assertion integrity ===
Independence:
- The new section uses only hand-written literals, core `RunId.parse` and core `UnsignedUtf8` (`scholarchain.domain`).
- It calls no storage serializer or parser and reads no golden file.
- `loadedOracle()` produces the output under test.

Core types are cited correctly:
- `Values.scala:45`
- `GraphRecords.scala:24-26, 148-150`
- `SourceRecords.scala:135, 177, 251, 601`

Non-vacuity is real:
- On the real load: 20 rows, 14 Int values, 1 Long value.
- About 30 hand-written mutations. Each must be reported with a specific needle, and `mutate` asserts its target text exists.

CRLF: checked, not changed (no production serializer edit).

Nothing was weakened:
- ContentOracleAdversarialSpec gains only additions, after line 786.
- DynamoDbAdversarialSpec changes only three `new Env()` calls to `new Env(maxElapsed = 59000L)`. The `maxElapsed` parameter already existed (`:17`).
  - None of the three tests retries.
  - TTL 60, the clock advances (59000 + 1000; 61000) and every assertion are unchanged.
  - test-engineer made the edit (record 012), so ownership is correct.

=== 5. UPSTREAM-VALIDATION.md ===
Spot-checked and accurate:
- Every core and storage type, entry point and schema-version line, except the BulkLoad lines in R5-1.
- Every module and adversarial test line I sampled: LoadValidationSpec (all 19), NeptuneLoaderSpec, LoadProvenanceSpec, LoadFilesSpec, GraphCountCheckSpec, SyntheticFixtureSpec, NeptuneAdversarialSpec, Vector*Spec, VectorStoreAdversarialSpec.
- The reason texts against production and tests.
- The classpath claim (`build.sbt:201`).

Other points:
- It reuses the existing validators and adds no schema code or CLI.
- Storage-local shapes are labeled PROPOSAL, apart from R5-2.
- Not verified: the §5 statement about uncommitted Phase 6 and Phase 8 work in other checkouts. I read no other checkout.

=== 6. Record 007 ===
Answered correctly:
- R4-1: 029's node rule is withdrawn.
- R4-2 and R4-3: under Option A, an ID-disjoint graph keeps the node run.
- R4-4: Option A's stated limit and Option B (ii).
- R4-6: the EvidenceRef-shaped entry and producer completeness.
- R4-7: D-1 item 3.
- R4-8: D-1 item 4.
- R4-9 (a), (b) and (c): D-5.
- R4-10: D-4.
- R4-11, R4-12 and R4-13: supersession is explicit.

Citations checked and accurate:
- `VectorLoader.scala:135-161, 201-225, 234-244, 340-359`
- `VectorIndex.scala:36-44, 50-56`
- `HANDOFFS.md:50, 53, 68-69`
- `CrossStore.scala:74-87, 108`
- `RunPublication.scala:180-192`
- `ContentOracleAdversarialSpec.scala:451-452, 572, 733`. These are unchanged by T1, and the new type-oracle test also goes through `loadedOracle()` at 733.

Gaps: R4-5 is only partly carried forward (R5-3), and D-1 item 1 overstates what its key choice avoids (R5-4).

=== 7. PD-7B-1: facts found in the files (the judgment is the human's) ===
- `guard-dangerous.sh:209-215` splits normalized Bash text on `' =<>:;|&(),'` and blocks any token that `is_secret_path` matches. `:128` matches any basename ending in `.key`. So Scala text such as `x.key` in a heredoc is blocked as secret material. This agrees with the agent's account.
- `check_write` (`:326-336`) checks only the target path, never the content. An Edit to an owned path is not inspected for `.key` tokens.
- The final ContentOracleAdversarialSpec has `.key` only at lines 39, 92, 497, 513, 613 and 747. All are below the T1 addition, which starts after line 786. The new section has no `.key` token.
- "A denied operation is never retried through another tool" appears in work orders 004:121 and 010:71-72. It is not in CLAUDE.md, docs/agents.md or `.claude/agents/*.md`.

FINDINGS

R5-1 | Low | /home/namkhanh/ScholarChain-phase07-storage/modules/storage/UPSTREAM-VALIDATION.md:58, :81
- Defect: the doc cites `neptune/BulkLoad.scala:370`, `:440` and `:442-453`. In the working tree after S2 those lines are 383 (`def prepare`), 453 (`def load`) and 455-467 (the invalid-load NotLoaded report). S2's +13 lines of scaladoc and the `statusRereads` field shifted them. Line 41's caveat ("at the Phase 7B S1 working tree") does not hold for the final delta.
- Failure input: a Phase 6 producer follows `BulkLoad.scala:440` and lands in the `verify` read-back block, not `load`.
- Impact: misdirected consumers. No behavior impact.
- Owner: storage-engineer.

R5-2 | Low | /home/namkhanh/ScholarChain-phase07-storage/modules/storage/UPSTREAM-VALIDATION.md:126
- Defect: the `VectorIndexKind` row lists "`researcher-profile-v1` and four others" as revision strings with status "Core names published (P8-5)".
  - Core `VectorIndexes` (`modules/core/.../config/ConfigModel.scala:52-59`) publishes five configurable fields only. No `*-v1` string exists anywhere under `modules/core`.
  - The `-v1` strings are storage-local `logicalName`s (`vectors/VectorIndex.scala:50-56`), written into the binding as `logicalIndex` (`VectorLoader.scala:149`).
  - Physical names come from configuration (`VectorIndex.scala:160-170`).
- Failure input: a Phase 8 producer treats `researcher-profile-v1` as a core-published contract value and hard-codes it as the index name.
- Impact: a storage-local label is presented as a published core contract, which work item 5 forbids.
- Fix: say that core publishes the five name slots and the `-v1` logical labels are storage-local. Reference R4-11.
- Owner: storage-engineer.

R5-3 | Medium | /home/namkhanh/ScholarChain-phase07-storage/docs/agent-runs/phase-07/phase-7b/007-decision-proposals-revision-4.md:16-17, :24-29
- Defect: Option A (recommended) says "Every Neptune element … belongs to exactly one load run, as today". It adds a pre-staging guard that refuses a load "whose element IDs overlap the IDs of any other run already in the graph", read through `GraphReadPort` or manifests. Neither holds for DatasetSnapshot:
  - The node ID comes from (source, snapshot) only (`LoadFiles.scala:461`).
  - The row is `nodeId`, `snapshot` and `source`, with no `runId` (`:521-531`).
  - Every run over the same snapshot emits that same node, so today it is shared by every such run, not owned by one.
  - Through `GraphReadPort` (`BulkLoad.scala:73-76`) the guard cannot find the node's owner.
  - Through manifests it would match every earlier run over the snapshot.
- Failure input: run R1 (researchers {A,B}, DBLP snapshot S) is published. Run R2 (researchers {C,D}, disjoint, same snapshot S) is planned. Its only overlapping ID is the DatasetSnapshot node. The guard as worded either refuses R2, which is broader than Option A's stated limit ("over the same researchers"), or has no rule for this node at all.
- Also: D-3's fact "Only DatasetSnapshot carries none of them" is loose, since the node does carry `snapshot`, though it is fixed by its ID.
- This is R4-5's DatasetSnapshot point, not carried into Option A.
- Impact: the recommended option is not implementable as worded, or it silently blocks partitioned or disjoint loads of one snapshot.
- Fix: state an explicit rule for run-less identity nodes, for example exempt ID-determined nodes whose row is a function of the ID.
- Owner: orchestrator (proposal text). If adopted: storage-engineer.

R5-4 | Low | /home/namkhanh/ScholarChain-phase07-storage/docs/agent-runs/phase-07/phase-7b/007-decision-proposals-revision-4.md:69, :73-77
- Defect: D-1 item 1 says that with a full `relativeKey` "storage's key layout does not have to become a core contract" and "no storage code dependency is needed". Two things remain storage-local and must still be agreed with a `core212`-only producer:
  - an `EvidenceRef` is resolved as `ArtifactKeys.ref(zones, e.zone, e.relativeKey)` (`RunPublication.scala:180-181`), relative to a caller-chosen per-zone prefix (`LogicalNames.scala:58-63, 118-120`);
  - `zone` uses the storage-local `LogicalZone` wire names (`LogicalNames.scala:6-13`).
- Also: the citation `RunPublication.scala:33-35` is `evidenceRefTo`. The type is defined at `RunManifest.scala:9`.
- Failure input: spark-engineer emits a key relative to its bucket root, while storage's graph zone has a non-empty prefix. Resolution then reports "evidence object missing".
- Impact: the D-1 implementation cost and the cross-module contract are understated.
- Fix: name the zone vocabulary and prefix convention as a needed shared contract, or use a bucket-qualified key.
- Owner: orchestrator (proposal text). If adopted: domain-engineer, spark-engineer and storage-engineer.

ASSUMPTIONS:
- `modules/storage/target/**` is git-ignored: it is absent from git status.
- I compared lines at HEAD using the diff hunk offsets, not `git show`.

RISKS:
- N3 and N4 are proven only on fakes and a manual clock. The AWS behavior of a concurrent RESUME and the N4 wiring margin remain unverified, as the docs say.
- `docs/agent-runs/phase-07/phase-7b/gates/` holds about 5.4 MB of logs (record 015). Whether they enter the commit is a cost and cleanup decision for the human.

MANUAL ACTION REQUIRED:
- Orchestrator: route R5-1 and R5-2 to storage-engineer. They are doc-only, so no full `check` is needed after them.
- Orchestrator: revise record 007 for R5-3 and R5-4.
- Human: judge PD-7B-1.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE:
- Delta: storage-engineer repairs R5-1 and R5-2, then a code-reviewer re-check of UPSTREAM-VALIDATION.md, then the human acceptance gate.
- Record 007: the orchestrator writes a successor addressing R5-3 and R5-4, then code-reviewer, then human review. No implementation is authorized.
```

## 2. Orchestrator check

| Finding | Check | Result |
|---|---|---|
| R5-1 | `grep -n 'BulkLoad.scala:'` in UPSTREAM-VALIDATION.md shows `:370`, `:440` at line 58 and `:442-453` at line 81. `def prepare(` is at :383 and `def load(` at :453 in the working tree. | Confirmed. Routed to S4 (record 018). |
| R5-2 | Core `VectorIndexes` (`ConfigModel.scala:52-59`) has five `String` fields and no `-v1` literal. | Confirmed. Routed to S4. |
| R5-3 | `LoadFiles.scala:461` derives the snapshot node ID from `(input.source, input.snapshot)`. | Confirmed. Addressed in record 019. |
| R5-4 | `EvidenceRef` is defined at `RunManifest.scala:9`, and `RunPublication.scala:33-35` is `evidenceRefTo`. | Confirmed. Addressed in record 019. |

The code/test verdict carries no code finding. N4, N3-B2, N2 and R3-6 are judged correct, and no assertion
was weakened. The REQUEST_CHANGES on the delta rests only on the two doc findings, R5-1 and R5-2.
