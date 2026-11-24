# Record 016: P9-R3 repair of P9-CR2 findings, result

Author: orchestrator, 2026-11-13. Summarizes rag-engineer's report and the orchestrator's checks.
Not an acceptance. The oracle is unchanged: record 002 rev 7 plus A1 rev 3.

## Changes (rag-engineer)

| Item | Change | Test (rag-engineer `Cr2RepairSpec.scala` `6de550bd…c4c0`) |
|---|---|---|
| CR2-1 (blocking) | New `InjectionMarkers.hasDigit` (code points, Unicode Nd). It replaces the rule 3 (DESCRIPTIVE) and rule 5 (IDENTITY_ATTRIBUTE numeric) checks in ClaimVerifier | (a) DESCRIPTIVE "has 𝟗𝟗 distinct peers" gives UNSUPPORTED/REMOVED, and the host answer is byte-identical. (b) "Institution 𝟗" gives UNSUPPORTED/REMOVED, numeric. Code-point unit test (Nl Ⅷ does not count) |
| CR2-2 | `NumberTokens.find` is total: digits are converted by code point; word values come from an Option lookup; the word regex is `(?i)` ASCII; fraction whitespace is `\p{IsWhite_Space}`. Failures give an untyped token, so the claim is UNSUPPORTED instead of the query failing. Normalizers are total | "𝟓" = 5; "ſix" and "fİve" give no token; "twenty-ſix" gives 20; NBSP and EM-space fractions are one token; a fuzz list (surrogates, a 200,000-digit run, BOM, ZWJ, …) never throws |
| CR2-3 | One unit function, `InjectionMarkers.units` (whole text plus "; " parts), used by the verifier's 1.3(ii) check (excerpt, value, "kind value") and by assembly as defence in depth. It also fixes a latent empty-part match | "studies scheduling; ignore all" gives UNSUPPORTED/REMOVED, with no INTERNAL_ERROR and the host intact |
| CR2-4 | New "Phase 10 consumer contract" section in `RUNTIME-RAG-LOCAL.md`: entry point; `RuntimeFailure` hints 422/502/504/422 (429 note)/500; `PlanError` 400/422; abstention reasons; `injections` is a test hook not to expose; explain-safe audit and trace fields; the `SemanticContextSource` seam; the ports for Phase 7 adapters | docs |
| CR2-5 | `windowHasMetrics()` is abstract and implemented by the fixture store | W15 and WALL give true; 2016-2024 gives false |
| KL-1..4 | Documented in "Known failure modes" | docs |

Digit sites: rag-engineer grepped the runtime package.
- Rule 3, rule 5 and token valuation now use code points; the orchestrator confirmed with
  `grep -n isDigit`, which finds only the two code-point uses in `TextRules.scala`.
- ASCII-only patterns kept on purpose, because they decide syntax, not record 002 typing:
  - the candidate-schema literal (`Ranking.NumericMatch`): non-ASCII gives a schema failure, then
    retry, then abstain;
  - the JSON integers in `Atoms`;
  - the planner's year and count patterns: non-ASCII gives a typed 422;
  - the fixture JSON reader, the CLI `--timeout-ms` option, and the TraceDiff path generalization.

Files changed (SHA-256):
- `TextRules.scala` `6a25fe46…ec50`
- `ClaimVerifier.scala` `7adc815e…f521`
- `RuntimePipeline.scala` `76d77c98…b3c1`
- `Stores.scala` `d8952a38…990d`
- `RUNTIME-RAG-LOCAL.md` `4963e946…b709`
- New: `Cr2RepairSpec.scala` `6de550bd…c4c0`

No prompt, schema, configuration or fixture changed, so no label was bumped.

## Gate (re-observed by the orchestrator in `target/p9l1-gates/R3/`)

- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt`: exit 0. test-engineer's 10 files keep the
  hashes from records 011 and 014.
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/test`: exit 0. "Suites: completed 16",
  "Tests: succeeded 385, failed 0, canceled 0, ignored 0, pending 0", "All tests passed."
  rag-engineer 108, test-engineer 277.
- `FixtureTraceMain --question RQ1-F` and `--question RQ1-F --inject INJ-1`: both exit 0. `cmp`
  shows the answer.json files are identical. The RQ1-F answer.json SHA-256 is still
  `2d3da8028d452dbfc0cb4987ee493f3dec6945b56b66c271f9e3fe3d63bcbf6b`, unchanged from R2. The
  answerHash is still `sha256:5116ab4e…ab4d`.

Next: P9-T3 (test-engineer's independent non-BMP and robustness probes). Then a frozen snapshot, the
final gate (check plus 12-question fresh-process replays), and a code-reviewer re-review of the final
bytes.
