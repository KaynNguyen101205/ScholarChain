# Record 014: P9-R2b (doc correction) and P9-T2 (independent A1 tests)

Author: orchestrator, 2026-11-13. Summarizes the owners' reports and the orchestrator's checks. Not an
acceptance.

## 1. P9-R2b, rag-engineer (docs only; no code, tests, schemas or sbt)

- `modules/rag/RUNTIME-RAG-LOCAL.md` changed to SHA-256
  `886c6d8a117811dbe15489f89dd93b67b0717fb2ecd98eed7c5d6243a5cf5821`. Three statements were
  corrected:
  - the audit and trace labels, now `p9-query-audit-v2` and `p9-runtime-trace-v2`;
  - the numbers bullet, now stating A1 §2.1-2.3 in full ("one" included, ordinal words excluded,
    row positions and `hops` length do not map, fractions never map);
  - the keyword-list failure mode, which now says the lists are a fixture limit and not an
    injection defence, and that the only injection rule is `p9-injection-markers-v1`.
- The prompt docs were checked and left unchanged: `answer-synthesis-v2.md` `6a3df44c…`,
  `claim-verification-v2.md` `0a7f5728…`, `query-planner-v2.md` `a80dd316…`.
- rag-engineer corrected its own R2 report: the two R1-era sentences it had flagged were already
  gone after R2.

## 2. P9-T2, test-engineer

Order: write independent tests for A1 rev 3 under `tests/adversarial/rag-runtime/**`. Use no
rag-engineer tests, including `AmendmentA1Spec` and `NumberOracle`. Run `rag/test`.

Files:
- New: `A1Oracle.scala` `3a6274d7…6ef9` (a hand encoding of the marker list, normalizer, numeral
  scanner and number words); `A1QuarantineAdversarialSpec.scala` `6ec603b0…6cc0` (36 tests);
  `A1NumberAdversarialSpec.scala` `8e25d215…84c5` (86); `A1PlanPathAdversarialSpec.scala`
  `8726dc07…85ea` (5).
- Modified: `NewVerifierCaseAdversarialSpec.scala` `27474e74…6b17`. Only N-12 changed; it now
  asserts the A1 outcome UNSUPPORTED/REMOVED.

Gate, re-observed by the orchestrator in `target/p9l1-gates/T2/rag-test.log`:
- Command: `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/test`, exit 0.
- Result: "Suites: completed 15, aborted 0", "Tests: succeeded 375, failed 0, canceled 0, ignored 0,
  pending 0", "All tests passed."
- Split: test-engineer 277 (150 from T1 plus 127 new), rag-engineer 98.
- `rag/Test/scalafmtCheck` on its 5 changed files exited 0.

Coverage highlights (each paired with a passing control):
- Q-1..Q-6, both by its own encoding and through the hook.
- SEM-5 fragments F-1..F-4; uncited quarantined text U-1..U-6; marker-bearing atoms M-1..M-4.
- A §1.5 sweep over all questions and hook cases.
- A 30-literal token table: number words, ordinals, fractions, decimals, Arabic-Indic, Devanagari
  and fullwidth digits, ID non-tokens.
- The CR1c-1 "4 hops" and CR1b-2 row-position probes.
- NW-2 "forty" and NW-3 "one patent", both UNSUPPORTED.
- §2.4 checked across 62 answers with SEM-5 in the bundle; §2.5 byte identity for 27 REMOVED hook
  cases.
- `vectorLimit` 30 versus 10 gives identical bundles and answers for all 12 questions.
- B-G at depth 2; T1-R1 POPULATION_UNAVAILABLE.

There were no failures, so no production defect was found. Residuals noted by test-engineer: A1 §1.6
items, an upper-case ordinal suffix, a signed number, and NFKC-only lookalikes. The CLI `--inject Q-n`
path was not exercised by test-engineer; the orchestrator's replays cover INJ-1 and Q-1 through the
CLI (record 013).

## 3. Snapshot frozen for the final gate and review

After T2, the orchestrator hashed every changed path outside `docs/agent-runs` (60 paths) into
`target/p9l1-gates/F/snapshot-F.txt`. The SHA-256 of that inventory file is
`74d274be813716819a5bbcbe47a550f983bf738fbe3421982373076628acfc7a`. The final `sbt check`, the
12-question fresh-process replays and P9-CR2 all refer to this snapshot.
