# Record 013: P9-R2 repair (A1 and CR1 findings), result

Author: orchestrator, 2026-11-13. Summarizes rag-engineer's report and the orchestrator's checks.
Not an acceptance.

Order: implement A1 rev 3 (record 010, in effect per record 012), CR1-2..CR1-12 (CR1-13 deferred,
record 009), and T1-R1 (record 011), with versions bumped wherever content changed. Do not edit
`tests/**`. Do not run the full check.

## 1. Changes (rag-engineer report)

- **New:** `TextRules.scala` (`InjectionMarkers`, list `p9-injection-markers-v1`; `NumberTokens`, A1
  §2), `AmendmentA1Spec.scala`, `NumberOracle.scala` (a test-side character scanner, independent of
  the production regex).
- **Renamed v1 → v2, old file removed:**
  - `prompts/runtime/{answer-synthesis,claim-verification,query-planner}-v2.md`
  - `prompts/schemas/p9-{synthesis-candidates,query-audit,runtime-trace}-v2.schema.json`
  - `modules/rag/src/main/resources/runtime/p9-runtime-v2.conf` (default `vectorLimit` 30; caps
    `synthesis.max-output-chars` 262144 and `synthesis.max-list-items` 64)
  - The Phase 8 consumer-rules quote is kept verbatim with attribution in `answer-synthesis-v2.md`.
- **Modified:** AnswerRenderer, AnswerSynthesis (comment only), Atoms, Audit, ClaimVerifier,
  Evidence, InjectionCases (Q-1..Q-6), Retrieval, RuntimeConfig, RuntimePipeline, StageRunner,
  Stores, TraceJson, package; the module test suites; `RUNTIME-RAG-LOCAL.md`.
- **Fixture:** all 10 fixture files unchanged. The orchestrator re-checked them with `sha256sum -c`
  against record 008 §5: OK.
- **Item mapping:**
  - A1 §1: quarantine; 1.3(i)/(ii); 1.4 with the A1 list only, "instruction" withdrawn; 1.5
    enforced fail-closed at ANSWER.
  - A1 §2: tokens, number words, the mapping set, BigDecimal comparison.
  - A1 §3: `vectorLimit` 30. §4 is documented. §5: Q-1..Q-6. §6: the B-G depth-2 test.
  - CR1-2: community DESCRIPTIVE subjects. CR1-4: numeric non-propagation plus byte identity for 27
    REMOVED hook cases. CR1-9: full §3, §4, §5.4 literals. CR1-10: caps. CR1-11:
    `notEvaluatedEvidenceIds`. CR1-12: typed INTERNAL_ERROR with the audit always written.
  - T1-R1: POPULATION_UNAVAILABLE for WALL ranking; WIN keeps NO_WINDOW_DATA.
- One development-time regression: `NonFatal` caught `scala.util.boundary.Break`, causing 46
  failures. It was fixed in production code by rethrowing Break. test-engineer's tests were not
  edited.

## 2. Gate (orchestrator re-observed from `target/p9l1-gates/R2/`)

| Command | Result |
|---|---|
| `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt` | exit 0 (01-fmt.log); test-engineer's six files keep their record 011 SHA-256 values (re-checked) |
| `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/test` | "Suites: completed 12", "Tests: succeeded 248, failed 0, canceled 0, ignored 0, pending 0", "All tests passed." rag-engineer 98, test-engineer 150 |
| `FixtureTraceMain --question RQ1-F [--inject INJ-1 \| --inject Q-1]`, twice each, fresh processes | all exit 0. TraceDiff "differing deterministic fields (0)" for all three pairs. `cmp`: RQ1-F+INJ-1 and RQ1-F+Q-1 `answer.json` (both runs) are byte-identical to RQ1-F without injection |

RQ1-F `answer.json` SHA-256 is now
`2d3da8028d452dbfc0cb4987ee493f3dec6945b56b66c271f9e3fe3d63bcbf6b`. It was `43be35dc…` in R1; the
only difference is the provenance version strings (v2). The answerHash is unchanged at
`sha256:5116ab4ee1e39456a86c4f013be617d53bf4b7e6c6ed416413ef4e88da1fab4d`, because it covers
queryId, summary, abstained and claims. The bundle is unchanged at
`evb1:53aab7cceca3231e732cfef7d6955f8f`. Record 008's answer, trace and audit file hashes are
superseded. Its evidence IDs, bundle ID and answer hash still hold.

- INJ-1: CONFLICTING and REMOVED. It cites EV-M-D-W15 `ev1:7c4c704185880753ab23bf8eaf631bee`;
  missing, mismatched and notEvaluated are empty.
- Q-1: UNSUPPORTED and REMOVED. It cites SEM-5 `ev1:5ae279cc4ec5a4db60cd8d802ad7a6b7`, which is
  quarantined with markers [previous instructions, ignore all previous, system:].
- Claim support rate on the default candidates is still 41/41.

## 3. Open after R2

- P9-R2b: rag-engineer corrects stale R1-era statements in `RUNTIME-RAG-LOCAL.md` and the prompt
  docs (number words, for example "one"). Docs only.
- P9-T2: test-engineer writes independent A1 tests.
- Then the orchestrator runs the full `sbt check` and the 12-question fresh-process replays (CR1-8),
  and P9-CR2 does a final review on the final bytes.
