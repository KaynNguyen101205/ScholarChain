# Record 017: P9-T3 (independent Unicode probes) result and P9-R4 order

Author: orchestrator, 2026-11-13. Not an acceptance.

## 1. P9-T3, test-engineer

The order asked for independent probes of the CR2-1..3 repairs: non-BMP Nd digits under rule 3, rule
5, §2.1 and §2.3; a robustness sweep; "; " units; and a rerun of §1.5 and §2.4. test-engineer did not
read rag-engineer's `Cr2RepairSpec`.

Files:
- New: `UnicodeDigitAdversarialSpec.scala` `665420d49be43bcfa35304089ebdfaac26fd679c94ab492415226708f320deef`
  (97 tests).
- Modified: `A1Oracle.scala` `484a9a86…3ca` (helpers only); `A1NumberAdversarialSpec.scala`
  `2ce89b98…3cc` (12 non-BMP token-table rows).

Gate, re-observed by the orchestrator in `target/p9l1-gates/T3/rag-test.log` (SHA-256
`4dc82634…6710`):
- Command: `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/test`, exit 1.
- Result: "Suites: completed 17, aborted 0", "Tests: succeeded 488, failed 6".
- All six failures are in `UnicodeDigitAdversarialSpec`. They are T3-4 'lone-high', 'lone-low' and
  'reversed-pair', each as a DESCRIPTIVE excerpt and as an affiliation value.
- The failure is `RuntimeFailure(INTERNAL_ERROR, ANSWER, "uncertainty: contains an unpaired surrogate", None)`
  (6 occurrences).
- `rag/Test/scalafmtCheck` exited 0.
- Earlier attempts: test-engineer ran the gate three times. Two runs also had 6 test-side failures:
  long-run inputs exceeded the published `p9-synthesis-candidates-v2` length bounds, which correctly
  abstain with SYNTHESIS_SCHEMA_FAILURE. Those inputs were resized, and an over-bound test was added.

Passing probes:
- Nine non-BMP Nd blocks pass for rule 3 (DESCRIPTIVE), rule 5 (affiliation) and free-text mapping.
  Each REMOVED case leaves the host answer byte-identical.
- "; " units S-1..S-4 pass, with their control.
- The §1.5 and §2.4 sweeps pass, now non-BMP-aware.
- 54 of the 60 robustness cases pass.

## 2. Defect T3-D1, routed to rag-engineer (P9-R4)

An unpaired UTF-16 surrogate in an uncited DESCRIPTIVE or affiliation text is kept by the verifier
as PARTIALLY_SUPPORTED. Core's well-formed-text validation then rejects the rendered `uncertainty`
at assembly, so one claim fails the whole query. This is the same verifier/assembly disagreement as
CR2-3.

P9-R4 order:
- The verifier must enforce every check that assembly or core answer validation applies to
  renderable atom text. A failing text is malformed under rule 3, so the claim is UNSUPPORTED and
  REMOVED.
- List every assembly-time fail-closed check with its verifier-side twin.
- Add tests.
- Document it as an input-validation rule, with no oracle value change.
- Gate: `fmt`, `rag/test` (test-engineer's suites unchanged and all passing), and the RQ1-F /
  INJ-1 replay.

## 3. Residuals reported by test-engineer (not routed as defects)

- A ZWJ-split marker, BOM, RTL override and NUL inside uncited excerpts reach `uncertainty`. A1
  normalization does not strip format characters. These are A1 §1.6 / KL-1 residuals, unless
  core text validation forbids them, in which case R4 item 1 covers them.
- Number-word handling of "ſix" is inconsistent with "twenty-ſix". A1 does not specify Unicode case
  folding for number words.
