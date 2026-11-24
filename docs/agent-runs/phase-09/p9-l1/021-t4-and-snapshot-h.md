# Record 021: P9-T4 (independent normalization and pre-render probes); snapshot H frozen

Author: orchestrator, 2026-11-13. Not an acceptance.

## 1. P9-T4, test-engineer

test-engineer did not read `NormalizationGuardSpec` or `RenderableTextSpec`.

New file: `TypingNormalizationAdversarialSpec.scala`
`470aa66a015c4c5977a8f632e64b004dd1a23019534b410d124cc0c5db87b083`, 70 tests. All other
test-engineer files are unchanged.

Cases:
- **T4-1** (27): another researcher's full name ("Kofi Mensah", "Alice Nguyen", "Hana Sato") inside
  an uncited DESCRIPTIVE about D. It is written with 8 separators (NBSP, double space, tab, newline,
  EM SPACE, IDEOGRAPHIC SPACE, NARROW NBSP, U+2028) and in mixed case. Result: UNSUPPORTED/REMOVED,
  host answer byte-identical, and no name in any answer string.
- **T4-2** (24): "Institution X" and "Institution Y" with the same variants. UNSUPPORTED/REMOVED.
- **T4-3**: relational wording that names Elif Kaya, with NBSP or EM SPACE, is UNSUPPORTED/REMOVED (6
  tests). For relational wording without a named researcher, which record 002 rule 1 leaves open,
  the test asserts only no failure and no name in `uncertainty` (3 tests). The observed outcomes are
  inconsistent; this is a keyword-list residual.
- **T4-4** (4): NFD names through a test-only fixture variant ("Daná López", "José Peña"). Another
  researcher's NFD name is UNSUPPORTED/REMOVED. The control, the subject's own NFD name, is kept.
- **T4-5** (5): the pre-render twin. G is renamed "Goran System", "Goran Assistant" and "Goran
  Developer" in turn. The injected METRIC G is removed, the answer is byte-identical to the variant
  base, and there is no INTERNAL_ERROR. "Ignore Previous" as G's name removes both the injected
  claim and the ranking claim that names G (derived from §1.5 and §8.5): claims {c-team-size}, 0
  rows, no INTERNAL_ERROR, no marker.
- **T4-6**: §1.5 and §2.4 checks over the 72 new runs. The T2 and T3 sweeps were rerun unchanged.

Gate, re-observed in `target/p9l1-gates/T4/rag-test.log`:
- Command: `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/test`, exit 0, first run.
- Result: "Suites: completed 20", "Tests: succeeded 574, failed 0, canceled 0, ignored 0, pending 0",
  "All tests passed."
- Split: test-engineer 456, rag-engineer 118.
- `rag/Test/scalafmtCheck` exited 0.

Residuals noted: relational wording without a named researcher, ZWJ inside names, and markers inside
registry values in abstention summaries (KL-1).

## 2. Snapshot H (final candidate)

The orchestrator hashed every changed path outside `docs/agent-runs` (65 paths) into
`target/p9l1-gates/H/snapshot-H.txt`. The SHA-256 of that inventory file is
`310368b41dbbd2d1d784cba94af6e412f8c444a489e57dc27379fe3d3caf8149`. No other JVM was running when it
was frozen (`pgrep -x java` was empty).

Started concurrently:
- the final gate on H: full `sbt check`, then each of the 12 §7 questions twice in fresh processes,
  with a jq/cmp reproducibility table;
- P9-CR4, a read-only re-review of H, with an exhaustive enumeration of text predicates.
