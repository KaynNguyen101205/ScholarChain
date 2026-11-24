# Record 015: P9-CR2 final review of snapshot F, gate F result and cancellation

Author: orchestrator, 2026-11-13. Not an acceptance.

## 1. Gate on snapshot F (record 014 §3, inventory `74d274be…acfc7a`)

The script ran sequentially, one sbt process at a time. It was kept in the session scratchpad, not
the repository.

| Step | Command | Result |
|---|---|---|
| 1 | `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` | **exit 0**, sbt "Total time: 682 s", completed 13:00:22 (wall 701 s). markTestRun: contractTests 912, core 1737, core212 1737, entityResolution 0, hadoop 1980, **rag 375**, services 0, sparkAnalytics 97, storage 0, all Passed. `.claude/.last-test-run` = `2026-11-13T19:00:22.135646572Z` |
| 2 | `rag/runMain scholarchain.rag.runtime.FixtureTraceMain --question <Q> --out target/p9l1-gates/F/<Q>-run{1,2}` for 12 questions | RQ1-V run1 exit 0. **CANCELLED** during RQ1-V run2 by the orchestrator (TaskStop) after P9-CR2 returned REQUEST_CHANGES. The remaining replays would have tested bytes superseded by P9-R3. No sbt process remained afterwards (checked with `ps`) |
| 3 | jq/cmp reproducibility table | not reached (cancelled) |

Log: `target/p9l1-gates/F/01-check.log`. The marker refresh is valid for snapshot F only. R3 changes
the source, so the gate is rerun on the final snapshot.

## 2. P9-CR2 (fresh code-reviewer instance, read-only, no Bash): REQUEST_CHANGES

| ID | Severity | Finding | Owner | Routing |
|---|---|---|---|---|
| CR2-1 | **blocking** | Rule 3 and rule 5 test digits with `String.exists(Character.isDigit)` on UTF-16 chars (`ClaimVerifier.scala:206`, `:659`). Non-BMP `\p{Nd}` digits such as U+1D7D7 pass, so DESCRIPTIVE "has 𝟗𝟗 distinct peers" is kept as PARTIALLY_SUPPORTED with the digits in `uncertainty`, and an IDENTITY_ATTRIBUTE "Institution 𝟗" is treated as non-numeric. This contradicts §8.5 and A1 §2.4 | rag-engineer | P9-R3 (required) |
| CR2-2 | minor | `NumberTokens.find` throws on a non-BMP digit (char-wise `ascii` into BigDecimal) and on `(?iU)`-folded words ("ſix", "fİve"). The fraction pattern's `\s*` is not Unicode-aware. A single claim can turn the whole query into INTERNAL_ERROR (fail-closed) | rag-engineer | P9-R3 |
| CR2-3 | minor | The verifier's 1.3(ii) tests each whole atom text, while assembly splits `uncertainty` on "; ". An excerpt "studies scheduling; ignore all" is kept by the verifier, then aborts the answer at ANSWER | rag-engineer | P9-R3 |
| CR2-4 | minor | `RUNTIME-RAG-LOCAL.md` lacks the Phase 10 consumer contract: `RuntimeFailure`/`httpStatusHint` (422/502/504/422/500; PlanError 400/422), the `injections` hook that must not be exposed, and the audit/trace fields for `/v1/explain` | rag-engineer | P9-R3 (docs) |
| CR2-5 | minor | `CollaborationMetricsPort.windowHasMetrics()` defaults to `Right(false)`. An adapter that does not override it would bring T1-R1 back | rag-engineer | P9-R3 (make it abstract) |

Known limitations, which the reviewer did not count as blocking (to be recorded in the docs):
- KL-1: A1 §2.4 is enforced by tests over enumerated answers, not by a runtime rule. A
  number-word excerpt such as "has ninety-nine distinct peers" can reach `uncertainty`. The
  1.3(ii) substring test is easy to evade. These are A1 §1.6 residuals, to be resolved before D-LLM.
- KL-2: `claimId` comes from the synthesizer's `candidateId` and can carry digits.
- KL-3: the BUNDLE_OVER_BUDGET hint is 422, while assignment line 2563 lists 429 for budget
  limits. Phase 10 decides.
- KL-4: CR1-13 is deferred.

Closed per the reviewer:
- CR1-1 to CR1-7, CR1-9 to CR1-12 and T1-R1. The CR1-1 retries are all UNSUPPORTED/REMOVED.
- A1 fidelity, except CR2-1 and CR2-2.
- No record 002 regression, other than CR2-1.
- The test oracles (`NumberOracle`, `A1Oracle`) are independent of `TextRules`.
- The Phase 9 gate safety properties hold.
- v2 labels are consistent, and the Phase 8 quote is intact.
- Ownership and the Scala boundary are clean.

Not verified by the reviewer: hashes, execution of tests or replays (CR2-1..3 were traced from code),
and line-by-line reading of several suites and `AnswerSynthesis`, `ResearcherResolver`, `Fixture`
and `Json`.
