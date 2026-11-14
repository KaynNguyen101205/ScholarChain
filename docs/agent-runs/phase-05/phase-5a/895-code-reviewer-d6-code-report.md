# Record 895: code-reviewer 5A-REVIEW-876-C (order 894): REQUEST_CHANGES on the D6 DRAFT core code

Stored by the orchestrator in condensed form. The reviewer had no shell, opened no forbidden path and copied no identifier.

## Verified

- **Spec conformance.** The reviewer recomputed every new vector by hand, and all match:
  - G40–G44, each refused by the named rule;
  - R26–R32, including offer order, raw-text de-duplication and step 1c;
  - IX1–IX19, over all 27 works of CF3 §9.7.
- **GitLab lists.** Both match §2.3 entry for entry: 39 names and 21 names.
- **Shared source.** No Scala-3-only syntax and no new version root. Matches are exhaustive.
- **Nothing wired.** The draft symbols are referenced only from draft and test files. The tests still assert that v3 is unsupported. No freeze-pinned core file is modified.

## Findings

| ID | Severity | Location | Finding | Failure input |
|---|---|---|---|---|
| F1 | MEDIUM | `IdentifierBindingV3Draft.scala`: `WorkIdentifierSetsV3Draft.create` (lines 101–117) and `fromObservations` (lines 130–135) | Both throw instead of returning Left. The ordering check still runs after a failed fixed-point check (`Errors.when` evaluates eagerly), and null values are sorted. Both paths reach `UnsignedUtf8.compare`, which throws. | An unpaired surrogate (`IllegalArgumentException`); a null value (`NullPointerException`) |
| F2 | LOW | `conflictProblem` (lines 214–249) | `Some(null)` scope values, and empty or non-token ones, are accepted. Such a conflict is then read as having an empty scope, so it is counted nowhere. This is the case advisory V3 required to be refused. | `Some(null)` as a scope value |

## Observations

- **O1.** The same throw pattern exists in older draft code: `SideExtrasV3.elementProblems` and `ReferenceElement.isStrictlyAscending`.
- **O2.** A literal null Option member is treated as absent. This does not throw.
- **O3.** The PC-50 test is structural, not strong.
- **O4.** Changes outside `modules/core` are pending under other orders: `.gitignore` (order 880), `datasets/**` (order 877) and the policy DRAFTs (orders 879 and 887). The orchestrator reviews them separately.

## Dispositions

- **domain-engineer:** fix F1, F2 and O1, then rerun the core gate (order 885 follow-up).
- **entity-resolution-engineer:** consult on the refusal-only hardening.
- **code-reviewer:** re-review.
- **Final gate:** the orchestrator stopped its in-progress full `sbt check` (check-3), because the code will change and only one sbt run may use the checkout at a time. The final full check runs after the re-review.
