# Record 009: owner decision — D13 outcome mapping and finality (successor package D6), local only

Author: orchestrator, 2026-11-18. Starting package: accepted D5b + TD3r1 (record 008 `61d4420d…47ff`). Baseline verified
before work: worktree, `candidate-D5/` (9/9) and R2 (`logs/R2-D5b-TD3r1-state.sha256` `ab91649f…df14`) all equal the accepted
pins. No commit, merge, push, successful D13 release, registry implementation, production enablement, cloud or spending.
**Official B01/B2: NOT RUN.** P16 gold isolated.

## 1. Owner decision (verbatim)

-----BEGIN OWNER DECISION-----
OWNER DECISION — D13 outcome mapping and finality, local only

Use accepted D5b + TD3r1 as the starting package. Preserve its pins,
records and evidence. Implement one bounded successor package.

1. Adopt these mappings in p10-error-v1:

ACQUIRE_FAILED:
  503 DEPENDENCY_UNAVAILABLE, retryable=true
PIPELINE_FAILED:
  502 PIPELINE_FAILED, retryable=false
BINDING_NOT_FROM_HANDLE:
  502 BINDING_NOT_FROM_HANDLE, retryable=false
WINDOW_NOT_IN_HANDLE:
  502 WINDOW_NOT_IN_HANDLE, retryable=false
ORDERING_INDETERMINATE:
  503 DEPENDENCY_UNAVAILABLE, retryable=true
INVALIDATED_AFTER_RETRY:
  503 DEPENDENCY_UNAVAILABLE, retryable=true
DEADLINE_EXHAUSTED:
  504 WORKFLOW_TIMEOUT, retryable=true
SUPPORT_UNRESOLVED:
  502 SUPPORT_UNRESOLVED, retryable=false
RECEIPT_MISMATCH:
  502 RECEIPT_MISMATCH, retryable=false
CONFLICTING_FINALIZE:
  502 CONFLICTING_FINALIZE, retryable=false
RECEIPT_UNBUILDABLE:
  502 RECEIPT_UNBUILDABLE, retryable=false

Preserve the exact producer outcome in details.runtimeCode whenever
a P9 outcome exists. Preserve traceId, requestId and existing details
rules. Use fixed, reviewed messages without raw downstream text.
REFERENCE_MISMATCH retains its already approved mapping and message.

Use generic PIPELINE_FAILED now; do not inspect lastRun or infer an
inner code. Keep ORDERING_INDETERMINATE at 503 regardless of a suspected
deadline cause. A future typed distinction requires its own contract.

2. Finality and retries

All these D13 outcomes are stored final. Same-key replay returns the
stored response without P9 execution or a new D13 deadline check.
retryable=true permits a new request with a NEW key; it does not permit
rerunning the same idempotent request.

No P10 internal retry. Preserve P9's approved single retry after
confirmed handle invalidation within the original deadline.

Fix M1 and M2 together. A service timeout racing P9 must produce one
stable final client outcome. Late P9 completion must not overwrite it
or release an answer. Do not fabricate a P9 outcome or audit when only
a P10 timeout has been observed.

Document and review the state transitions before implementing the
race correction: pending, persistence, final response, timeout and
late completion. Identify the exact finalization point.

3. Explain records

Extend the minimal outcome record to these withheld outcomes using
only P10 metadata and P9's public audit. Keep runtime:null, principal
isolation, the P10-owned schema label and strict value validation.
Keep handleId/releaseId omitted and evidence behaviour unchanged.

Separate a service-origin timeout from an observed P9 outcome.
Do not invent audit fields to complete a record.

Specify record-write failure behaviour explicitly. Do not claim
atomicity between the query store and idempotency store. If the
existing store prevents the required finality guarantee, report the
precise blocker and smallest proposed correction; do not silently
retain key-release behaviour as compliant.

4. Verification and review

Use the isolated N2r1 composition and preserve ownership boundaries.
Test all 11 mappings through the service path, same-key replay with
unchanged P9 counts, explain isolation, and both deadline race orders.
Check late completion, persistence failures, and withheld answer bytes.

Strengthen the touched tests to assert exact failure codes, omitted
handleId/releaseId, and request-local counters. Retain residual notes
that are outside this change.

Run the complete services suite and obtain independent review.
Publish exact composition pins, package inventory, commands, full
log hashes and remaining limitations. This is not a repository gate.

Keep P11's authorized overlay unchanged; provide the new package for
planning only. Keep async D13 at 422 and its budget OPEN.

No successful D13 release implementation, registry implementation,
production enablement, commit, merge, push, cloud or spending.
Official B01/B2 remains NOT RUN; P16 gold stays isolated.
-----END OWNER DECISION-----

## 2. Execution plan (orchestrator)

1. **D6-design** (service-engineer, no code): state-transition specification for the D13 seam path — pending, persistence,
   final response, timeout, late completion — with the exact finalization point, the 11 mappings and messages, the record
   variants (observed P9 outcome vs service-origin timeout), record-write failure behaviour, and any store blocker to finality.
   Stored as record 010; reviewed read-only (CR-D6-design) before implementation.
2. **D6** (service-engineer): implementation of the reviewed design over D5b, pinned separately.
3. **TD4** (test-engineer): independent service-entry tests — all 11 mappings, replay with unchanged P9 counts, explain
   isolation, both race orders, late completion, persistence failures, withheld answer bytes; strengthened TD2/TD3 assertions
   (exact codes, omitted `handleId`/`releaseId`, request-local counters).
4. Clean `services` suite on R2 (+ D6 + TD4); CR-D6 review; result record; P11 planning notice (24-path overlay unchanged).
