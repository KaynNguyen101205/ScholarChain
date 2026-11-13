# Record 024: P8-T7 report (test-engineer) and work order P8-S12 (storage-engineer)

## P8-T7 report (STATUS: COMPLETE), verified items marked

- Modified `tests/adversarial/embedding/.../CarriedMetadataSpec.scala`: `8f7979b1...afdd8c` ->
  `ba2b6cf3ebc80ba347ebf844484282189058d164b0bafea8bbeffed912f43985` (verified); 19 tests (+3).
- Before run on post-S11 code (`gates/T7-before/adversarial.log`, `d6afb435...05f9`, verified): 220 run,
  218 succeeded, **2 failed: CM-6 and CM-6b** (verified); CM-6c and the strengthened CM-3 extension pass.
- Observed pre-fix (info lines): CM-6 step 3 SELECTED A, exit 0, calls 0, served provenance (runId Rb,
  `policyVersion` ctx-v1) while A was (Ra, ctx-v1) and B (Rb, ctx-v2): **the mixed claim of CR11 F1 is
  confirmed independently**. CM-6b step 3 SELECTED A serving A's obsolete (Ra, ctx-v1) while B served
  (Ra, ctx-v2). CM-6c serves A's own (Ra, ctx-v1) as frozen.
- Changed existing assertion: CM-3 extension gains whole-provenance equality with fpB's effective
  provenance (flag on the helper; plain CM-3 unchanged).
- Test-owner risks: only `policyVersion` is varied independently (not `modelVersion`/`promptVersion`);
  the CM-2 provenance test title still reflects record 016's superseded wording (assertions correct);
  the CM-3 extension fixture shares the provenance runId on both sides.

## Work order P8-S12 (storage-engineer)

Scope `modules/storage/**` (Scala 3, project `storage`; no core/core212, no Scala 2.12 boundary).
Implement record 023 section 2:

1. Provenance class change: `policyVersion`, `modelVersion`, `promptVersion` join `producer`, `sources`,
   `sourcesPointer`, `runId` as one source-document producer claim; `textHash` stays identity. Metadata
   key classes unchanged.
2. A carried chunk whose provenance versions differ between the selected and the target effective records
   blocks `carried-metadata-unreconcilable` before any provider call (pre-check) and at commit (defence in
   depth), selection unchanged, nothing written except the target's `lastValidation`.
3. Otherwise the reconciled record takes the selected generation's provenance whole; the digest that
   decides reconciliation still ignores provenance `runId`.
4. Module tests: CM-6, CM-6b, CM-6c, plus version differences in `modelVersion` and in `promptVersion`
   alone (each blocks). Keep all existing tests green; list any changed assertion.
5. `EMBEDDING-LOCAL.md`: class table, rule, residuals (remove "version-only difference not reconciled"),
   correct CR11 I3 wording (pre-check never stricter; with input rejections the code differs), optionally
   I1 (crash before the event: resumed run reports 0) and I5 (long line).
6. Gates under `target/p8l2-gates/S12/`, one sbt at a time, JDK 17: `storage/test`,
   `"rag/testOnly scholarchain.adversarial.embedding.*"` (expected 220/220), format check.

Limits: write only `modules/storage/**` and `target/p8l2-gates/S12/**`; do not modify
`LocalDocumentStore.scala` or `EmbeddingModel.scala`; no tests/**, docs/**, build, core, rag, prompts; fakes
only; no sbt check; no concurrent sbt; no git stash/commit/reset/push; do not invoke other agents. Report with
the `docs/agents.md` contract plus changed assertions and SHA-256 of every created/modified file.
