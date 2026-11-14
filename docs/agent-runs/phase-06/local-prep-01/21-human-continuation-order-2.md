# Second human continuation order, and the fixture-policy contract it selects (orchestrator)

Received 2026-11-13 in the worktree session, after record 20.

## State at receipt (observed)

- cwd and Git root: `/home/namkhanh/ScholarChain-phase06`.
- Branch `phase-06-local-prep`, HEAD `234cc8ccafaa29a6a35791bcc91c0465b687d8df`.
- Changes:
  - modified `.scalafmt.conf` and `build.sbt`;
  - untracked `modules/spark/src/{main,test}/.../collab/`, `modules/spark/src/test/resources/{collab/,log4j2.properties}`, `tests/adversarial/spark/` and `docs/agent-runs/phase-06/`.
- Marker `.claude/.last-test-run` was written by markTestRun at 06:42:48 (record 20).
- SHA-256 of records 11–20 at receipt:
  - 11 `8877baa5…7afb`
  - 12 `53edbd4d…494c`
  - 13 `43640ae3…93fc5`
  - 14 `de08428c…5132`
  - 15 `0874b6dd…afcbb`
  - 16 `e770bc1d…37f2`
  - 17 `58ea0abd…6669`
  - 18 `c2929744…238d`
  - 19 `1d385e9b…5111`
  - 20 `b16da20e…da34`

  Records 00–20 are not edited by this continuation.

## The order (verbatim)

```
Continue PHASE-06-LOCAL-PREP-01 in ~/ScholarChain-phase06.

Do not restart completed implementation or change the baseline. Preserve the current uncommitted work and Phase 5 isolation.

FIRST READ
Read records 11–20 under docs/agent-runs/phase-06/local-prep-01/, especially the final review, record 14 dependencies, and correction records 13 and 16. Locate all six non-blocking findings; do not infer the five not reproduced in this message.

Confirm current cwd, Git root, branch, HEAD, and working-tree changes before editing.

FIXTURE POLICY DECISIONS
For this continuation, retain all three fixture-only rules:
1. Exclude an entire work from canonical graph and metrics when a mention fails integrity validation.
2. Exclude a work with no author-mention rows as NO_AUTHOR_MENTIONS.
3. Select the primary exclusion reason in this order:
   integrity, unresolved, conflict, rejected, uncovered, no mentions.

Preserve every applicable exclusion reason, source evidence, and affected work/mention identifiers. A primary-reason priority must not erase other reasons.

Retain valid single-author publications and isolated researchers, including G from w6.

Make the scope, policy version, and decision status consistent across implementation, tests, documentation, and manifests. Identify these as fixture rules selected by the continuation, not accepted real-data policy. Do not fabricate a human gate or retrospectively rewrite earlier reports.

READER HARDENING
Treat the reported _x=1.parquet bypass as an unverified correctness hypothesis.

Have test-engineer create an independent reproduction using the actual writer, reader, and manifest contract. Demonstrate whether unexpected data can be silently omitted while verification reports success. Cover the reported filename and relevant hidden-path variants supported by this reader's layout.

If reproduced, route the implementation repair to spark-engineer. If not reproduced, preserve the evidence and explain the conditions tested. Do not claim a defect solely from general knowledge about Spark.

Verify that:
- Intended data files and Spark-visible data cannot silently disagree.
- Missing, extra, renamed, or modified data are handled according to the explicit contract.
- Checksums, row counts, schemas, provenance, and table inventory are verified where required.
- A missing or unexpectedly empty table cannot masquerade as a valid empty result.
- Legitimate metadata files, partition directories, and empty tables remain supported.
- Run A's 19 tables and Run B's 18 tables are validated against their respective declared contracts; do not force identical inventories.
- Failed verification prevents publishing a successful run result.

Do not implement a superficial filename-only patch without testing the underlying failure condition.

REMAINING REVIEW FINDINGS
Route each of the other five findings to its owner. Repair independent local correctness issues now. For an item requiring an unavailable contract or another phase's decision, record the exact dependency and why it cannot be completed locally.

Maintain reviewer independence. Reviewers must not edit production implementation.

INTEGRATION LEDGER
Correct any implication that D0–D2 alone establish complete real canonical analytics.

Separate:
- Reader/adapter integration.
- Upstream-bound researcher mapping and graph export.
- Accepted canonical work deduplication.
- Accepted real unresolved/incomplete-work policy.
- Shared output-contract acceptance for downstream consumers.
- S3/EMR execution.

For each gate, state producer, exact artifact, required and observed revision, acceptance status, executable rerun command, and permitted evidence claims.

Keep D3 and D4 explicit. A narrower real-data test may run only when its inputs and policy are authorized and its limitations are declared. Do not substitute synthetic mappings or fixture policy and label the result fully integrated.

Do not import the unaccepted Phase 5 tree, rebase onto local main, or implement producer-owned contracts.

VALIDATION AND REVIEW
Run targeted independent regression tests and the affected local CLI/readback cases. Recheck all original fixture expectations, provenance, exclusion behavior, and fail-closed paths affected by repairs.

Once repairs are frozen, run the required final sbt check in this worktree and obtain independent review of the final diff. Do not repeat the full check after unchanged reports unless repository rules require it. Record actual commands, exit codes, and failures.

No manual marker writes, hook bypasses, or builds in ~/ScholarChain.

RETURN
Provide:
- Finding-by-finding disposition with evidence.
- Reader reproduction and regression results.
- Final test and review status.
- Consistent fixture-policy contract.
- Corrected integration dependency ledger.
- Exact output contract/revision that Phase 7 may safely consume.
- A concise HQ handoff distinguishing completed local preparation from pending integration.

Prepare the local slice for human acceptance review. Do not claim human acceptance or full Phase 6 completion. No commit, push, merge, rebase, AWS execution, paid external calls, or new data acquisition.
```

## Fixture-policy contract selected by this order (orchestrator)

The order decides the three rules that records 15, 18 and 19 listed as pending. Their status is now **fixture rules selected by the human continuation order of 2026-11-13 (this record)**. They are **not** an accepted real-data policy. The real rule stays D4 (entity-resolution-engineer). No human acceptance of Phase 6 is implied.

The rule's content has grown beyond record 08's `FX-COMPLETE-WORK-0`, which excluded only non-ACCEPTED mapping classes. It is therefore versioned:

| Field | Value |
|---|---|
| Rule ID | `FX-COMPLETE-WORK-1`, superseding `FX-COMPLETE-WORK-0` (record 08). The w1–w7 results under -0 and -1 are identical. |
| Scope | Fixture and local preparation only: SYNTHETIC and SYNTHETIC_DERIVED runs. It must never be labelled accepted policy, and never applied to an output claimed as real integration. |
| Decision status | `FIXTURE_RULE_SELECTED_BY_CONTINUATION_2026-11-13 (record 21); NOT_ACCEPTED_REAL_DATA_POLICY; real rule PENDING (D4, entity-resolution-engineer)` |
| R1 | A work with ≥ 1 integrity-rejected mention row is excluded entirely. |
| R2 | A work with ≥ 1 mention whose mapping is not ACCEPTED (UNRESOLVED, CONFLICT, REJECTED or UNCOVERED) is excluded entirely. This carries over from -0. |
| R3 | A work with no author-mention rows is excluded as `NO_AUTHOR_MENTIONS`. |
| R4 | Primary reason precedence: integrity, then unresolved, conflict, mapping-rejected, uncovered, then no mentions. |
| R5 | **Every applicable reason is preserved**, not only the primary one. Each work carries all reasons that apply, in precedence order, with the affected mention IDs per reason and the per-class counts. Source evidence (mention rows and rejected records) stays with its work and mention IDs. |
| R6 | A valid single-author work by an accepted researcher is INCLUDED. That researcher is a node, even when isolated, for example G on w6. |
| Reason codes | `INCOMPLETE_INTEGRITY_REJECTED_MENTION`, `INCOMPLETE_UNRESOLVED_MENTION`, `INCOMPLETE_CONFLICT_MENTION`, `INCOMPLETE_MAPPING_REJECTED_MENTION`, `INCOMPLETE_UNCOVERED_MENTION`, `NO_AUTHOR_MENTIONS` |

This contract must read the same way in four places:
- the code constants;
- the manifest fields `incompleteWorkRule`, `incompleteWorkRuleStatus` and `incompleteWorkRuleDetail`;
- the summary text, which must name all exclusion causes;
- the test assertions.

Records 08, 15 and 18 stay as historical evidence and are not rewritten.

## Plan

1. **TE-2 (test-engineer).** An independent reproduction of the F1 hypothesis and the reader-contract checks, run against the current frozen code. No production change happens during TE-2.
2. **SP-3 (spark-engineer).** Implements the `FX-COMPLETE-WORK-1` contract (F2 and R5) and the repairs for F3–F6. Also F1, but only if TE-2 reproduces it, together with any other reader-contract defect TE-2 finds.
3. **TE-2b.** test-engineer updates its assertions to the -1 contract and re-runs.
4. **Corrected integration ledger.** Orchestrator, record 22.
5. **Final steps.** A full `sbt check` once repairs are frozen, then a CR-3 code-reviewer review of the final diff.
