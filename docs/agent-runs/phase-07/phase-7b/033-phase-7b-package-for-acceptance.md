# Record 033: Phase 7B local package for the next acceptance gate (orchestrator)

This package is prepared for human review. Nothing is staged, committed or accepted. This record is not
a human acceptance.

**LOCAL PHASE 7B READY FOR REVIEW · FULL PHASE 7 OPEN · REAL INTEGRATION NOT RUN · AWS NOT RUN ·
D-1..D-6 PENDING · NOT COMMITTED, MERGED OR PUSHED.**

## 1. Baseline (record 002)

- Root: `/home/namkhanh/ScholarChain-phase07-storage`.
- Branch: `phase-07-storage-local`.
- HEAD: `e0fb89f71a22ee55f487a171bea2d64b4f332aff`, the accepted Phase 7A commit. It is unchanged.
- At start: clean tree and empty index. At packaging: empty index (`git diff --cached --quiet`), and
  `build.sbt` and `project/` unchanged.
- Phase 7A evidence under `phase-7a/` is untouched.
- No other checkout was edited or built.

## 2. Changed-file inventory (`snapshot/code-and-tests.sha256`, 12 paths)

| Path | Change | Owner | Order |
|---|---|---|---|
| `modules/storage/src/main/.../dynamodb/RuntimeTables.scala` | +50: N4 construction check `QuerySessionStore.minimumTtlSeconds` / `ttlProblem` | storage-engineer | S1, S2 (doc placement) |
| `modules/storage/src/main/.../neptune/BulkLoad.scala` | +57/−14: N3 held job-ID re-read; `statusRereads` field | storage-engineer | S2 |
| `modules/storage/src/test/.../dynamodb/QuerySessionRetryWindowSpec.scala` | new, 9 tests | storage-engineer | S1 |
| `modules/storage/src/test/.../neptune/NeptuneLoaderSpec.scala` | 12 → 19 tests | storage-engineer | S1, S2 |
| `modules/storage/src/test/.../neptune/LoadValidationSpec.scala` | +1 test (N2 current behavior) | storage-engineer | S1 |
| `modules/storage/STORAGE.md` | N4 constraint and residual; N3 behavior and AWS requirement; N2 | storage-engineer | S1, S2 |
| `modules/storage/HANDOFFS.md` | "Phase 7B notes" | storage-engineer | S1, S2 |
| `modules/storage/UPSTREAM-VALIDATION.md` | new consumer handoff (work item 5) | storage-engineer | S1, S3-S6 |
| `tests/adversarial/storage/.../ContentOracleAdversarialSpec.scala` | +663/−0: R3-6 type oracle, 3 tests | test-engineer | T1 |
| `tests/adversarial/storage/.../DynamoDbAdversarialSpec.scala` | 3 × `new Env()` → `new Env(maxElapsed = 59000L)` plus comments | test-engineer | T1 |
| `tests/adversarial/storage/.../NeptuneJobRecoveryAdversarialSpec.scala` | new, 8 tests | test-engineer | T1 |
| `tests/adversarial/storage/.../QuerySessionTtlBoundAdversarialSpec.scala` | new, 4 tests | test-engineer | T1 |

No change to: `modules/core`, the build, constitutional files, or any other module.

Records and evidence: `docs/agent-runs/phase-07/phase-7b/` holds records 001-033, `gates/`
(S1, S2, T1, check, review, S4, S5, S6) and `snapshot/`. That is about 5.7 MB, most of it `gates/check/check.log`.
`snapshot/evidence.sha256` lists 72 files. It was written before records 033 and the two snapshot files
themselves, by design.

## 3. Findings: final status

| Finding | Class | Status | Evidence |
|---|---|---|---|
| **N4** QuerySession TTL vs retry window | A | **Fixed (local)**: construction refuses `ttlSeconds < ceil((maxElapsedMillis+1000)/1000)` when `maxAttempts ≥ 2`; minimum 1 for `maxAttempts = 1`. TTL policy and audit retention unchanged. | records 008, 012 (independent derivation), 017 §1 |
| N4 residual | C | **AWS/adapter-wiring requirement**: per-call timeouts and one shared clock must cover setup, Sleeper oversleep and the final put/get. Not solved by the policy. | STORAGE.md; record 008 |
| **R3-6** type oracle | A | **Fixed**: independent header/type/value/identity/CRLF oracle. No production defect found; all declared types match core-derived types. | record 012 |
| **N3** duplicate resubmission while a job ID is known | A | **Fixed (local)**: a retryable `jobStatus` failure re-reads the held ID within one retry budget. | records 011, 012 |
| N3 recovery coverage (succeeded / transient-failed / permanent-failed / unfinished-at-poll-bound) | A | **Exercised locally** with the fake and test-local ports. "Running" is not representable by the current port, by design. | records 008, 011, 012 |
| N3 lookup after a lost `startLoad` ack (B1) | B | **Pending**: port-contract decision (DEC-7B-3) | record 008 |
| N3 concurrent RESUME on Neptune | C | **AWS-only, NOT RUN** | STORAGE.md |
| **N2** `producerRunId` | A (doc) + B | Doc **fixed**: optional today, pinned by a test. Making it required is **pending D-2**. | record 008 |
| **R3-7** (record 028 wording) "Record 026 D-3 escape route … every node carries `runId` … loads never update — a second run under a new policy is Rejected on every shared node" | B | **Pending**: settled by the human's D-3 choice. Record 029's fix was withdrawn after review (R4-1). | records 006, 028 |
| **R3-8** (record 028 wording) "`StageLoader` exposes only `store` and `loadAndVerify()`; the check needs `StageLoader` to expose its run" | B | **Pending**: proposed in record 028 D-1 item 6. Not implemented. | record 028 |
| N1, N5, H-1 | — | Unchanged and out of Phase 7B scope (N1 is part of D-1; N5 of D-4/D-5; H-1 belongs to hadoop-engineer) | phase-7a records 022, 031 |

Nothing in Phase 7B implements D-1..D-6.

## 4. Tests: commands, exit codes, counts (LOCAL FIXTURE RESULTS)

| Gate | Command (worktree root, JDK 17) | Exit | Counts |
|---|---|---|---|
| S1 focused | `storage/testOnly` 5 suites | 0 | 65/65 |
| S1 module | `storage/test` | 1 (expected) | 362 run, 359 passed, 3 failed: the predicted `DynamoDbAdversarialSpec` configs, routed to T1 |
| S2 focused | `storage/testOnly` 6 suites | 0 | 90/90 |
| S2 module | `storage/test` | 1 (same 3) | 364 run, 361 passed |
| T1 adversarial | `storage/testOnly scholarchain.adversarial.storage.*` | 0 | 137/137, 9 suites |
| T1 module | `storage/test` | 0 | 379/379, 38 suites, 0 aborted |
| T1 mutation probe | 3 seeded wrong expectations | 1 (intended) | 5 of 23 failed, so each mutation was caught; files restored with hashes OK |
| **Full** | `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` | **0** | **6,842** = contractTests 912, core 1737, core212 1737, hadoop 1980, sparkAnalytics 97, storage 379 (others 0); 1001 s; 0 `*** FAILED ***` (record 015) |

- All code, test and resource files are byte-identical to what `check` ran: 11/11 tested paths match
  `gates/check/pre-check.sha256`.
- After `check`, `UPSTREAM-VALIDATION.md` changed (doc only, S4-S6). No test reads it, and its 138
  file:line references were re-verified by script (`refs 138 diffs 0`) and by code-reviewer.
- No further full check was run, because nothing tested changed.

## 5. Reviewer verdicts (code-reviewer, read-only; not human approval)

| Review | Subject | Verdict |
|---|---|---|
| R1 (record 006) | records 026 + 029 | REQUEST_CHANGES (R4-1..R4-13; 029's shared-node premise false for 4 of 5 node classes) |
| R2 (record 017) | final delta; record 007 | delta REQUEST_CHANGES (doc only: R5-1, R5-2); code and tests correct. Record 007 REQUEST_CHANGES (R5-3, R5-4) |
| R3 (record 022) | S4; record 019 | **delta APPROVE**; 019 REQUEST_CHANGES (R6-2..R6-5) |
| R4 (record 027) | S5; record 023 | **delta APPROVE**; 023 REQUEST_CHANGES (R7-1..R7-5) |
| R5 (record 032) | S6; record 028 | **delta APPROVE**; **record 028 APPROVE** for presentation, with Low R8-1..R8-3 listed |

- Open Low points on record 028, to carry into any implementation order:
  - **R8-1**: the vector pre-check must call `getIndex` first and treat an absent index as no collision.
  - **R8-2**: the lock must be a holder field with compare-and-set acquire and release, released at
    PUBLISHED or ABANDONED (FAILED is not terminal), with a defined graph/index-set key. The
    create-only wording cannot be released.
  - **R8-3**: the record 028 header understates its edits from 023 and 026. The complete list is in
    record 032.

## 6. Phase 6/8 validation handoff

- File: `modules/storage/UPSTREAM-VALIDATION.md` (SHA-256 `f95f965d…`). It covers:
  - input types and entry points with file:line;
  - valid synthetic fixtures and goldens;
  - 21 graph and 11 vector malformed-input cases, each with existing module and adversarial tests,
    reason text, expected outcome, and a READY NOW / NEEDS ACCEPTED PHASE 6/8 CONTRACT label;
  - the exact `sbt … storage/testOnly <suite>` commands;
  - missing upstream fields, as P6-x/P8-x rows plus D-1..D-6, all PENDING;
  - required producer owner and revision.
- It adds no second schema implementation and no CLI. There is no intake path for a real producer file
  yet: that needs an accepted producer export contract plus a storage module test.
- Producer revision facts:
  - Phase 6: local work only, base `234cc8c`, nothing committed on `phase-06-local-prep`.
  - Phase 8: `phase-08-embedding-local` has commit `33ca7b0` (observed from shared refs; not merged; not
    read or built). Whether it is an accepted producer contract for storage input is not established.

## 7. Decisions still needed (exact proposed wording; the human may change any of it)

- **DEC-7B-1: acceptance.**
  > "I accept LOCAL PHASE 7B at the snapshot identified by
  > docs/agent-runs/phase-07/phase-7b/snapshot/code-and-tests.sha256 and snapshot/evidence.sha256, based
  > on the full check (exit 0, 6,842 tests, storage 379; record 015) and code-reviewer APPROVE of the delta
  > (records 022, 027, 032). It covers N4, N3 known-job re-read, N2 documentation, the R3-6 type oracle,
  > the independent N3/N4 tests and UPSTREAM-VALIDATION.md. It does not approve D-1..D-6, the N3 B1 port
  > change, AWS execution, real Phase 6/8 integration, merge, rebase or push."
- **DEC-7B-2: commit.**
  > "I authorize one local commit on phase-07-storage-local over e0fb89f containing exactly the 12 paths
  > of snapshot/code-and-tests.sha256 and every file under docs/agent-runs/phase-07/phase-7b/, including
  > the gate logs (about 5.7 MB), with the message 'phase-07 storage-engineer: add Phase 7B local
  > follow-ups (N4, N3, N2, R3-6, upstream handoff)'."

  Alternative: exclude `gates/check/check.log` and keep only its SHA-256 (`1a9083cd…`).
- **DEC-7B-3: N3 B1.** Adopt or decline storage-engineer's wording (record 008):
  > "NeptuneLoaderPort gains `latestJob(source: ObjectRef): Either[StoreFailure, Option[LoadJobStatus]]`
  > … After a lost `startLoad` acknowledgement, NeptuneGraphLoader calls it before resubmitting and
  > resubmits RESUME only when it returns None or a terminal Failed with a retryable failure. Job identity
  > remains the service's job ID; storage adds no job-identity scheme. Adoption requires documentation and
  > the AWS suite to show that the service can list load jobs and attribute each to its source."

  Recommended: defer until the AWS suite can show the listing ability.
- **DEC-7B-4: D-1..D-6.** Decide from record 028, revision 6. Recommended choices as written there:
  - D-1 with location contract (i);
  - D-2 as amended;
  - D-3 Option A, with R8-1 and R8-2 carried;
  - D-4 `$eq` on a recorded serving run;
  - D-5 declare ENHANCED only after an approved AWS check;
  - D-6 after D-2/D-4 and rag-engineer acceptance.

  Suggested form: "I decide D-<n> as proposed in Phase 7B record 028 [with changes: …]."
- **DEC-7B-5: N4 residual.**
  > "The N4 adapter-wiring requirement (per-call timeouts; shared clock) is a mandatory acceptance item for
  > the future DynamoDB adapter work order."
- **DEC-7B-6: process events.** Judge them, with no orchestrator ruling:
  - PD-7B-1 (record 012 §3): a guard-blocked Bash heredoc was followed by Edit on an owned test file.
  - PD-7B-2 (record 020 §3): a guard-blocked `VectorKeys.key` command was dropped rather than retried,
    and a blocked scratchpad Write was followed by a write under the agent's owned `target/`.
  - Both guard blocks were text-match false positives on `.key` tokens (`guard-dangerous.sh:128, 209-215`).
    factory-engineer could consider that a constitutional item.

## 8. Future AWS verification (separate from the synthetic results above; none run)

1. Neptune: RESUME submitted while an earlier job for the same source runs. Is it refused, queued or run
   concurrently? Is any file loaded twice?
2. Neptune: an identical-row re-insert is a no-op. RESUME behavior on a partly loaded failed file.
3. Neptune: whether load jobs can be listed and attributed to a source (prerequisite for B1).
4. Neptune: loader behavior on out-of-range or non-numeric typed values (not stated in phase-7b record 003).
5. DynamoDB: N4 wiring margin under real latency and TTL deletion lag.
6. S3 Vectors: real bucket index mode; ENHANCED pre-filter returning K results; `$in` counting; the
   missing-index response (R8-1).
7. Engine support for any added template parameters (D-3 Option B, D-4).

## 9. Proposed Phase 7B commit scope (if DEC-7B-2 is given)

- The 12 paths of `snapshot/code-and-tests.sha256`.
- Every file under `docs/agent-runs/phase-07/phase-7b/`: records 001-033, `gates/**`, `snapshot/**`.
- Exclude every `target/` path and `.claude/.last-test-run`.
- Stage with a literal pathspec list, never `git add .` or `-A`. Verify staged blob hashes against both
  manifests before committing.
- Whitespace: `git diff --check` on `modules` and `tests` exits 0. The raw logs under `gates/` will report
  trailing whitespace, as the Phase 7A logs did; they are kept verbatim.
