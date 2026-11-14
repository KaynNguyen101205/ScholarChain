# Record 898: entity-resolution-engineer consult (order 897), CONSULT-APPROVE on the review-895 fixes

Stored by the orchestrator, condensed. The consult was read-only: it wrote nothing, ran no sbt, opened no forbidden path and copied no identifier. All 12 hashes match: the 2 specs and the 10 files of record 891 addendum 2.

## Findings

The F1, F2 and O1 fixes are **refusal-only**. No valid input changes its value, status or result. The fixes are consistent with EI D6 `3c90056e…` and CF3 D7 `a0479ed8…`.

**F1. Sets are ordered only when every element is a fixed point.**
- A fixed point is always ASCII and passes `Text.isToken`, and `isFixedPoint` cannot throw.
- `fromObservations` refuses null and non-token values before sorting. A null value in an unread namespace was already invalid under the v1 observation contract.

**F2. A scope value must be `Some` of a non-null token, and the snapshot must be a token.**
- This equals v1's conflict-record token rules, so every conflict a J04 run can produce still passes.
- The per-kind scalar table matches v1 and CF3 §2.9.

**O1. `isStrictlyAscending` and `elementProblems` are total. Valid sides are unchanged.**

**Tests.** There are two tests for F1, two for F2 and one for O1. Each also asserts that valid inputs still succeed.

## Advisories and their routing

| Advisory | Finding | Routing |
|---|---|---|
| A1 | Used alone, `contains` treats an unreadable conflict as "not in scope". | Carried as an adoption condition: C(x) must be computed through `conflictSet`, or after `conflictProblem`. |
| A2 | Fields that must be null for a kind are not refused at this layer. | Goes to domain-engineer for the future `exact-identifier-conflict-v2` codec. |
| A3 | The error lists change, but only for inputs that were already refused. | None needed. |
