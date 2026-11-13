# Record 020: P9-R5 repair of P9-CR3 findings, result

Author: orchestrator, 2026-11-13. Not an acceptance. The oracle is unchanged.

## Changes (rag-engineer)

- **CR3-1.** `ClaimVerifier.fold` is now `InjectionMarkers.normalize`: NFC, Unicode White_Space runs
  collapsed, Locale.ROOT lower case. It is applied to both sides of every typing comparison: rule 3
  names (including the shared-name subject set), identity content, relational words, and
  IDENTITY_ATTRIBUTE kind detection.
  - Tests in `NormalizationGuardSpec.scala` `2f8def49…8986`, 6 tests: NBSP, double space, newline
    and EM SPACE inside "Kofi Mensah"; an NFD "Ménsah" through a test-only registry variant; "studies
    at Institution X". Each is UNSUPPORTED/REMOVED with a byte-identical host answer.
  - ZWJ inside a name is added to KL-1.
- **CR3-2.** New `AnswerRenderer.renderedProblem`. Every KEPT verdict is pre-rendered exactly as
  assembly would render it, and checked against core `AnswerClaim` validation, A1 §1.1 markers, the
  quarantined `units`, quarantined citations and row display names. A failure removes that claim
  (UNSUPPORTED) instead of failing the answer. Rendered bytes are unchanged.
  - Tests: through `fixture.copy`, D is renamed to "Dana System". V1 is removed with a "system:"
    reason, the template claims stay, there is no INTERNAL_ERROR, and the answer is byte-identical to
    the variant's uninjected answer. A second test shows the guard touches no default claim on any of
    the 12 questions.
- **CR3-3 (docs).**
  - Plan errors echo only typed integers, allowlisted values and field paths, never free user text.
  - Explain serves `error.code`, `stage`, `httpStatusHint` and `planError.code`/`field`; `detail` and
    `message` are logged, not served.
  - KL-1 adds the abstention-summary path: registry data with a marker would fail assembly closed,
    and the fixture cannot reach this.
- **Comparison-site audit (rag-engineer).** Every typing, verification, quarantine and
  non-propagation comparison now uses the spec normalization or code points. These are kept as they
  are, with reasons:
  - researcher-ID regex: ASCII grammar;
  - `identityCheck` exact equality: rule 5;
  - `descriptiveCheck`: §8.2 case-sensitive;
  - resolver `fold`: record 002 §1 trim and case-fold, which fails safe;
  - planner allowlist patterns and structural ID matching.
- **Files:**
  - `ClaimVerifier.scala` `8ae72167…31b9`
  - `AnswerRenderer.scala` `c9d2e7b6…8b59`
  - `RuntimePipeline.scala` `787ca1d4…efb2f`
  - `RUNTIME-RAG-LOCAL.md` `bcdbc569…f370`
  - `claim-verification-v2.md` `f9289e07…693b` (implementation notes only; no label bump)

## Gate (re-observed in `target/p9l1-gates/R5/`)

- `fmt`: exit 0. test-engineer's 11 files are unchanged (prefix hashes re-checked against records 011,
  014 and 017).
- `rag/test`: exit 0. "Suites: completed 19", "Tests: succeeded 504, failed 0, canceled 0, ignored 0,
  pending 0". rag-engineer 118; test-engineer 386 (unedited).
- RQ1-F and `--inject INJ-1` replays: both exit 0, and the answer.json files are byte-identical,
  SHA-256 `2d3da8028d452dbfc0cb4987ee493f3dec6945b56b66c271f9e3fe3d63bcbf6b` (unchanged since R2).

Next: P9-T4 (independent normalization and pre-render probes), then snapshot H, the final gate and
the P9-CR4 re-review.
