# Record 016: test-engineer report for P8-T1, with orchestrator verification

## Orchestrator verification (observed independently)

- 15 files under `tests/adversarial/embedding/src/test/scala/scholarchain/adversarial/embedding/`;
  no other path changed by T1.
- `rag/test` (`gates/T1/rag-test-per-suite.txt`, `rag-test.log.gz`; original SHA-256
  `b07d1da9...603b6`): 20 suites, 203 tests, 202 passed, 1 failed. Adversarial suites 144 tests
  (143 passed); owner rag suites 59 passed.
- `check` (`gates/T1/check.exit` = `exit=1`; `check.log.gz`, original SHA-256
  `4292b0a775dfba6775bdebe7c4febc3e22c9f0631137644b2da1ce068eee1295`): contractTests 912, core 1737,
  core212 1737, entityResolution 0, **hadoop 1980 Passed**, services 0, sparkAnalytics 97, storage 54
  Passed; **rag 203 Failed** (one test). Marker not written. Load 26.27/25.94/30.64 before (02:30:41)
  and 29.37/31.59/32.15 after (04:14:09).
- Hadoop passed this time under comparable load, consistent with records 008/010: the earlier
  hadoop failures are intermittent deadline/timing failures, not P8-L1 regressions.

## Failing test and routing

`SemanticContextAdversarialSpec` "claim: the rendered document never exceeds maxTotalBytes at the
documented minimum 1,024" (`SemanticContextAdversarialSpec.scala:196`): `rendered 1222 bytes for
maxTotalBytes 1024 with 0 items kept, 5 omitted, 0 dropped`. Defect in `SemanticContextV1.build`
(the trimming loop stops at 0 items and returns an over-budget document). Owner rag-engineer; routed
in P8-R2 (record 015). The test stays in place, unweakened.

## Housekeeping note

About 400 synthetic temp directories `/tmp/p8t1-*` remain from T1's tests (synthetic data only).
Not removed by the orchestrator: deletion outside the worktree was not requested; listed for the
human.

## Report (verbatim fields, model output; coverage notes condensed)

```text
STATUS: COMPLETE (one test fails on purpose; exposes a rag-engineer defect; check exit 1, marker not refreshed)
OWNER: test-engineer
WORK ORDER: P8-T1 (record 009) as written. rag Scala 3 Test classpath via tests/adversarial/embedding wiring. No Scala 2.12 involvement.
FILES CREATED: 15 files, 2,905 lines, package scholarchain.adversarial.embedding: EmbeddingTestSupport.scala, ChildProcess.scala, DeterminismSpec.scala, KeysAndHashingSpec.scala, RevisionCollisionSpec.scala, ModelChangeSpec.scala, VectorValidationSpec.scala, QueryCompatibilitySpec.scala, InterruptResumeSpec.scala, RetryBoundsSpec.scala, FailedRebuildSpec.scala, PointerIntegritySpec.scala, FixtureRunsSpec.scala, ProviderConfigAdversarialSpec.scala, SemanticContextAdversarialSpec.scala
FILES MODIFIED: none outside these (fmt reformatted only FailedRebuildSpec.scala). Marker not touched.
COMMANDS RUN: rag/Test/compile exit 0; rag/testOnly scholarchain.adversarial.embedding.* three times (own test defects); fmt exit 0; rag/test exit 1; check once, background, exit 1.
TEST RESULTS: rag/test 20 suites, 203 tests, 202 passed, 1 failed. Adversarial: DeterminismSpec 6/6, KeysAndHashingSpec 9/9, RevisionCollisionSpec 9/9, ModelChangeSpec 7/7, VectorValidationSpec 26/26, QueryCompatibilitySpec 13/13, InterruptResumeSpec 6/6, RetryBoundsSpec 10/10, FailedRebuildSpec 3/3, PointerIntegritySpec 6/6, FixtureRunsSpec 14/14, ProviderConfigAdversarialSpec 23/23, SemanticContextAdversarialSpec 11/12. Owner: ChunkV1Spec 9, FakeEmbedderSpec 15, FixtureAndConfigurationsSpec 8, LocalEmbeddingMainSpec 5, ProviderConfigSpec 9, RenderV1Spec 8, SemanticContextV1Spec 5 (all pass).
  Failing: SemanticContextAdversarialSpec.scala:196 assert(bytes <= total): "rendered 1222 bytes for maxTotalBytes 1024 with 0 items kept, 5 omitted, 0 dropped". Claim attacked: semantic-context-v1.md Bounds (maxTotalBytes allowed from 1,024; kept prefix is the longest whose rendered document fits) and work order item 13. Defect: SemanticContextV1.build loop `while (n > 0 && bytes(make(n)) > maxTotalBytes) n -= 1` returns an over-budget document; header plus omittedForBudget list exceed the minimum. Owner rag-engineer. Passes at 2,048.
VALIDATION RESULTS: check exit 1, "marker not written: rag: tests finished with result Failed"; hadoop 1980 Passed; all other projects Passed.
  Coverage: (1) two fresh state dirs, reordered input, fixed clock and a child JVM give byte-identical state except recordedAt; restart re-embeds nothing. (2) NFC/NFD, CRLF/LF, trailing whitespace, NBSP, BOM, CJK, emoji give distinct revisions equal to an independent SHA-256. (3) changed revision retires the old one; revert reuses; in-run conflicts rejected; planted collision rejected and file unchanged; IDs embedding run ID or revision rejected. (4) any of modelId, modelVersion, normalization, inputType, provider, metric changed at equal dimension is never current; old generation byte-identical; index without input untouched. (5) dims 7/9/16, NaN, +/-Inf, zero, -0 permanent 1 attempt, nothing written or selected; metadata problems rejected. (6) fingerprint mismatch at equal dimension refused, plus wrong dim, non-finite, zero, topK range; ties by key. (7) fatal interruption, resume with reordered input never re-embeds, attempts kept; changed input/bounds/fingerprint refused run-input-mismatch; re-entrant run refused state-locked; Runtime.halt child (exit 137) releases lock, attempts 2. (8) retries 3 then transient rejection; permanent 1 attempt; exception transient; bounds hold with no writes. (9) failed rebuild keeps selection, selected.json, generation dir and query results; failed generation selectable false / passed false; later run reuses its 2 vectors. (10) pointers resolve and verify; tampering detected by resolve, verify and put, never repaired; every JSON has label and schemaVersion; no s3:// or arn:aws. (11) Runs A-D match record 002 exactly incl. exits 0/0/0/2, 9 then 10 generations; queries as expected before and after D; fixture SHA-256 checked independently. (12) fake default; bedrock/voyage refused even with execution enabled and quota VERIFIED; five secret-shaped values refused without echo; includes/substitutions refused; UNVERIFIED; USD 25; entry point refuses --provider bedrock/voyage/unknown with exit 3 and no state. (13) all but the budget test pass.
ASSUMPTIONS: owner main sources read only for signatures; owner tests never read. Three earlier own-test defects fixed before gates (Run B config, child classpath missing upack, over-assertion on generation.json after a failed in-place update).
RISKS: child-JVM classpath built from anchor classes; ~400 /tmp/p8t1-* temp dirs remain; load 26-32; a selected generation can show lastValidation.passed=false after a failed in-place update (could be misread); the 512-char metadata test accepts metadata-oversize or metadata-invalid since the doc does not name the code.
MANUAL ACTION REQUIRED: route the semantic-context budget defect to rag-engineer; rerun check; optionally remove /tmp/p8t1-*.
BLOCKED-ON OWNER: rag-engineer (defect fix); not blocking T1.
BLOCKED-ON EVIDENCE: target/p8l1-gates/T1/rag-test.log, check.log, SemanticContextAdversarialSpec.scala:196.
NEXT GATE: rag-engineer repair, rag/test and sbt check rerun, code-reviewer.
```
