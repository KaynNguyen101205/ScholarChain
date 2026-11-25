# Record 008: owner decision — D5b + TD3r1 local acceptance; the 11-outcome table (proposal only)

Author: orchestrator, 2026-11-18. No commit, merge, push, registry implementation, production enablement, cloud execution,
provider call or spending. **Official B01/B2: NOT RUN.** P16 gold isolated. No tests were rerun to record this acceptance.

## 1. Owner decision (verbatim)

-----BEGIN OWNER DECISION-----
OWNER DECISION — bounded local acceptance

I accept D5b + TD3r1 as LOCAL PREPARATION ONLY, against:
- D5b manifest:
  19738df8bfaec62d752f3227dfbe846550dddb2b77114f15e4a1686c53b39598
- TD3r1 manifest:
  16571fe4d03279124d2c975e3051194cd841cc980e44ebfc3b4b47c90fd85d59
- Result record 007:
  60afa8eaaf7c9759b177ed823ac00f5166b645548039f580bf221955061d5e15

Acceptance covers the reviewed ReferenceMismatch outcome record,
approved message, explain isolation, stored-final replay, and async
D13 rejection. It acknowledges the documented late-record visibility
after a store timeout/key release. It does not establish atomicity
between query-record persistence and idempotency storage.

Keep handleId and releaseId omitted. Keep async D13 rejected with the
tested 422 contract; its budget remains OPEN.

Record this decision and return its locator and full SHA-256.
Do not rerun tests solely to record acceptance.

Next, reproduce the complete 11-outcome table from record 006 §6
in your response. [...]

Give P11 the acceptance record and package pins for planning.
Keep its authorized 24-path overlay unchanged. This decision does
not authorize adding D4/D5 to a P11 successor. Preserve all existing
snapshot verdicts and report the exact tested composition and commands;
do not describe the 280-test run as a full-repository gate.

Keep all residual review notes and the store limitation visible.
Do not alter test markers or hooks.

No commit, merge, push, registry implementation, production enablement,
cloud execution, provider calls or spending. Official B01/B2 remains
NOT RUN; P16 gold stays isolated.
-----END OWNER DECISION-----

## 2. Accepted scope and pins

| Item | Pin / status |
|---|---|
| D5b | `logs/D5b-delta.sha256` `19738df8bfaec62d752f3227dfbe846550dddb2b77114f15e4a1686c53b39598` (7 paths; bytes `candidate-D5/`) |
| TD3r1 | `logs/TD3r1.sha256` `16571fe4d03279124d2c975e3051194cd841cc980e44ebfc3b4b47c90fd85d59` (2 paths; bytes `candidate-D5/`) |
| Result record | `007-d5-outcome-record-async-result-and-review.md` `60afa8eaaf7c9759b177ed823ac00f5166b645548039f580bf221955061d5e15` |
| Status | **LOCAL PREPARATION ONLY.** Covers the RM outcome record, approved message, explain isolation, stored-final replay, async D13 rejection (422) |
| Not established | **Atomicity** between query-record persistence and idempotency storage |
| Acknowledged limitation | Late-record visibility: a store timeout after the commit point, or a `createLink` I/O error after the target exists, can leave a record visible while the key is released (SERVICES-LOCAL.md:400-406) |
| Kept | `handleId`, `releaseId` omitted (P7 confirmation absent); async D13 rejected with 422; async budget **OPEN** |
| P11 | Pins for planning only. The 24-path successor overlay (`8dc74af3…7236`) is unchanged. **Not authorized:** adding D4 or D5 to a P11 successor |

**Exact tested composition (not a full-repository gate).** Tree `/home/namkhanh/ScholarChain-p10-n2r1` = pinned Snapshot E
(minus 35 constitution/settings files) + P9 N2r1 + N3-final + TN2 + D2 + TD1 + D4 + D5b + TD3r1, without F3; state
`logs/R2-D5b-TD3r1-state.sha256` `ab91649fafc3fb68fb1f98b10b77d4debf1bc720fe27306601b0f3f1fc23df14` (12361 files, verified
before and after). Command (from that tree): `SBT_OPTS="-Xmx3g -Xss4m" sbt -batch -java-home
/usr/lib/jvm/java-17-openjdk-amd64 services/clean services/compile services/Test/compile services/scalafmtCheck
services/Test/scalafmtCheck services/test`. Result: exit 0, `services` project only, 34 suites, 280 succeeded, 0 failed
(`logs/010-R2-D5b-TD3r1.log` `221db1b79bdd58d412c5702e4a3a5f408fbaf9192b8e38562bb4f2c79844d564`). This is **not** `sbt check`
and **not** a full-repository gate: other projects, `contractTests` and `markTestRun` were not run.

**Residual review notes (visible, unresolved):** CR-D3b N1 (one vacuous TD2 metric assertion), N2 (the `ServingResult(` guard
is textual); CR-D5b N1 (Low: store-failure tests accept any step-10 code, not the exact status per mode), N2 (Info: the test
`notServed` list omits `handleId`/`releaseId`), N3 (Info: the fake's per-acquire counter is shared across requests). The
D4/D5 fail-closed validation wiring for an unknown `finalizeOutcome` is shown by code reading plus a pure-function test, not
end to end (unreachable through P9's final runner).

**Stale marker:** the source checkout's `.claude/.last-test-run` stays stale (record 006 §8); markers and hooks are not altered.

## 3. The 11 non-RELEASED serving outcomes

Sources: P9 N2r1 `enum ServingOutcome` (`modules/rag/src/main/scala/scholarchain/rag/runtime/ServingBinding.scala:132`,
file `29a45e382e2d57f5cc23029ae266a70f47450f81a072a4bc5100eb4af9cdd77f` in R2); r4.1 as adopted in `../p10-l1/030`
(`2b59e6cb…8fd8`) §2 rows "Retry" (A1), "Final-outcome idempotency" (A1 + C2 + C3), "Outcome vocabulary" (C1), "Outcome HTTP
status" (A1, decision #2) and §3 items 1-2.

**Current behaviour, common to every row (D4/D5b seam):** `ServingDecision.of` → `Unmapped(outcome)`; event
`unmapped_d13_outcome`; `serviceFailure` → HTTP 500 `INTERNAL_ERROR`, `retryable: false` (`common/Errors.scala:180`),
`details.queryId`, no answer, breaker neutral, **no query record**, **Idempotency-Key released**. One dispatch, no P10 retry.

**Required by approved r4.1, common to every row:** answer withheld (C1: only RELEASED carries an answer); no internal retry and
no P9 re-run under the same `requestId`, except one P9-internal whole-request attempt 2 after `ConfirmedHandleInvalidation` (A1);
the **final outcome of the whole request stored final** under the Idempotency-Key, reservation not released (A1 + C2 + C3);
HTTP status and client `retryable` left to a P10 contract revision (A1, decision #2: **none adopted**).

| # | P9 symbol (producer line in R2) | Current HTTP / error / retry / idempotency | Already required by r4.1 | Proposed HTTP mapping (proposal) | Remaining owner decision |
|---|---|---|---|---|---|
| 1 | `ServingOutcome.ACQUIRE_FAILED` (`:360`) | 500 `INTERNAL_ERROR`, false; 1 dispatch; key released | withheld; no re-run; stored final | 503 `DEPENDENCY_UNAVAILABLE`, `retryable: true` | status/retryable; whether a stored-final 503 is acceptable (a client retries with a new key) |
| 2 | `ServingOutcome.PIPELINE_FAILED` (`:390`) | same | same | the existing T2 runtime-failure row, if P9 exposes the inner failure as a typed public field (not via `lastRun`); else 502 `PIPELINE_FAILED`, false | status; P9 typed inner code (030 §3 item 2) |
| 3 | `ServingOutcome.BINDING_NOT_FROM_HANDLE` (`:400`) | same | same | 502 `BINDING_NOT_FROM_HANDLE`, false | status |
| 4 | `ServingOutcome.WINDOW_NOT_IN_HANDLE` (`:408`) | same | same | 502 `WINDOW_NOT_IN_HANDLE`, false | status |
| 5 | `ServingOutcome.ORDERING_INDETERMINATE` (`:629`, `:643`, `:657`) | same | same; C1: includes `NOT_A_CONFIRMED_INVALIDATION_OF_THIS_HANDLE` and an Unknown re-read reaching the deadline | 503 `DEPENDENCY_UNAVAILABLE`, true | status; whether the deadline-caused variant maps to 504 (030 §3 item 1(c)) |
| 6 | `ServingOutcome.INVALIDATED_AFTER_RETRY` (`:680`) | same (P9 audit: 2 attempts, 1 retry) | same; the one attempt 2 is inside P9 | 503 `DEPENDENCY_UNAVAILABLE`, true | status |
| 7 | `ServingOutcome.DEADLINE_EXHAUSTED` (`:347`, `:540`, `:555`, `:691`) | race: if P10's sweeper fires first, 504 `WORKFLOW_TIMEOUT`, true, key released, runner result discarded; else 500 as above | same; C1: includes `COMPLETED_AFTER_DEADLINE` | 504 `WORKFLOW_TIMEOUT`, true (A1's example) | status confirmation (030 §3 item 1(b): applying A1's example here is P10's inference); race resolution |
| 8 | `ServingOutcome.SUPPORT_UNRESOLVED` (`:418`, `:456`) | 500, false; key released | same | 502 `SUPPORT_UNRESOLVED`, false | status |
| 9 | `ServingOutcome.RECEIPT_MISMATCH` (`:586`) | same | same | 502 `RECEIPT_MISMATCH`, false | status |
| 10 | `ServingOutcome.CONFLICTING_FINALIZE` (`:600`) | same | same ("No retry", enum doc) | 502 `CONFLICTING_FINALIZE`, false | status |
| 11 | `ServingOutcome.RECEIPT_UNBUILDABLE` (`:480`, `:495`) | same | same | 502 `RECEIPT_UNBUILDABLE`, false | status |

(`ServingOutcome.RELEASED` (`:569`) is the twelfth value and `REFERENCE_MISMATCH` (`:445`) the thirteenth; RELEASED stays
fail-closed because successful D13 release is not authorized.)

## 4. Mandatory final-outcome persistence corrections (settled by r4.1; not implemented)

- **M1 — store final.** For all 11 outcomes the D4/D5b fallback releases the Idempotency-Key; A1 + C2 + C3 require the final
  outcome to be stored final with the reservation kept. Correction: store the response for every non-RELEASED outcome with
  `store = true`.
- **M2 — DEADLINE_EXHAUSTED race.** When P10's sweeper answers first, the 504 releases the key and the later P9 outcome is
  discarded; under A1/C2 the D13 request's final outcome must still be stored final. Correction: on the seam path, the
  sweeper's 504 is itself stored final (or the runner's outcome is awaited within the bound), so the key is never released.
- **M3 — placeholder until mappings are decided.** M1-M2 can ship with one explicit fail-closed status (the current 500) as a
  placeholder that is **not contract**, so persistence is corrected without deciding HTTP mappings.
- Already met, no correction: answer withheld; one dispatch, no P10 retry, no P9 re-run (A1).

## 5. Proposed HTTP mappings (owner decisions; not implemented)

- **H1** — adopt the per-row statuses in §3 (or an amended set) as one P10 contract revision (A1 decision #2).
- **H2** — DEADLINE_EXHAUSTED → 504 `WORKFLOW_TIMEOUT` `retryable: true` with **stored-final** semantics (differs from the
  non-D13 504, which releases the key; 030 §3 item 1(d)).
- **H3** — PIPELINE_FAILED inner code: request a typed public field from P9 (owner: rag-engineer) or accept the generic 502.
- **H4** — whether the non-RM outcomes also get a `p10-serving-outcome-record-v1` (explain 200) like REFERENCE_MISMATCH
  (030 §3 item 3; today none, explain 404).
- **H5** — a retryable status (503/504) stored final means a client must use a new key to retry; confirm that is intended.
