# Record 033: code-reviewer verdict for P8-CR4 (documentation-only changes after CR3)

Verdict: **APPROVE**. Stored by the orchestrator. Not a human acceptance.

Scope: `modules/storage/EMBEDDING-LOCAL.md` (P8-S4, record 030) and
`prompts/embedding/semantic-context-v1.md` (P8-R3, record 029). The work order (issued inline by the
orchestrator) asked for verification of each statement against the code and tests, and whether the
CR3 APPROVE (record 025) still stands.

## Orchestrator verification of the reviewer's condition

The reviewer conditioned the continued CR3 APPROVE on no Scala, test, resource or build change
since CR3. Observed:

| Check | Value at handoff (record 028) | Now |
|---|---|---|
| SHA-256 of sorted concatenation of P8-L1 `*.scala` (storage, rag, adversarial) | `4111fee16991358efd50639b749793e07f7235469ce3e094828477daa886acde` | identical |
| SHA-256 of `git diff build.sbt` | `021ccd050c50dfbe99c78e14540823868606101fd6359dbd51111b0e3ffc3bec` | identical |
| `provider-config.example.conf` | `4a6420df...ae672eac` | identical |
| `p8-l1-fixture-v1.json` | `9eb9f381...63d8b4e2` | identical |
| Non-`.md` files under build.sbt, project, modules, prompts, tests newer than the marker (07:35:20) | — | 0 |
| `.md` files newer than the marker | — | exactly the two reviewed documents |

Condition satisfied: the CR3 APPROVE and the final integrated check (record 027) cover the current
implementation and test bytes.

## Findings and disposition

| Finding | Disposition |
|---|---|
| LOW: v1 bytes also depend on ujson rendering and storage constants (`EmbeddingFingerprint.id`, `DistanceMetric.wire`); no golden-bytes test | The v1 binding set (source hashes plus the ujson/upickle ledger version) is listed in record 032. The golden-bytes test is a recorded follow-up (non-blocking for local preparation; required before any consumer relies on byte-exact v1) |
| INFO: default-column 796 pinned only for model fake-hash-a | Recorded; optional wording follow-up for rag-engineer |
| INFO: adversarial spec uses `FakeEmbeddingProvider(FakeHashA)` directly | Recorded; optional wording follow-up |

## Verdict (verbatim, model output; condensed)

```text
VERDICT: APPROVE (one LOW, two INFO; none blocking)
OWNER: code-reviewer. WORK ORDER: P8-CR4. Read/Grep/Glob only; no hashing; no sbt.
EMBEDDING-LOCAL.md 192-208 verified: failure reason is EmbeddingFailure.reason or Transient("provider exception " + class + ": " + message) (EmbeddingIngestion.scala:711-719); batch scope only for >1 unit (792-795); retry-limit prefix before scope only when retryable and attempts >= maxAttempts, codes provider-transient / provider-permanent (796-802); item.maxAttempts from bounds (607), bounds in the run digest (550); truncation 512 + "..." (1022-1027, applied at 999); failed item not runnable under the same run ID (ManifestQueue.scala:60-61), new run ID gives 0 attempts (EmbeddingIngestion.scala:596-610), exercised at ReviewRepairsSpec.scala:211-215; batch size min(bounds, provider) (693).
EMBEDDING-LOCAL.md 358-386 verified: Blocker 1 current check compares key, chunk, revision, vector file (611-615), reuse compares chunk, revision, fingerprint (620-624); fields match F2 text 262-280; owner storage-engineer with domain-engineer; pinning test ReviewRepairsSpec.scala:164. Blocker 2 one bad text rejects every unit at 1 attempt (788-803); ReviewRepairsSpec.scala:188; attempt counted on entry to IN_PROGRESS (698). Commit-without-swap points to Limitations 397-407; not test-pinned. Neither limitation presented as fixed.
semantic-context-v1.md 8-24: states SHA-256 0be5ef97...ea18e for SemanticContextV1.scala; "frozen for P8-L1 local preparation only ... NOT an accepted integration contract"; v2 required for any change; pre-freeze output excluded (record 011:81-86); consumer rules obligation kept; imported constants match (rag package.scala:22,25; LocalDocumentStore.scala:22; FakeEmbedder.scala:161).
112-166: 32/4,096 column 793/797/797/802/804 pinned at SemanticContextV1Spec.scala:241-255 for all indexes and A, C, D; default-column 796 pinned at SemanticContextAdversarialSpec.scala:328-362, others marked derived; 39/40-byte increments, 5 fit / 6 refused, 68-byte evidenceLabel, 1,003 / 1,029 arithmetic correct.
168-186: archived output matches description; indented re-serialisation (LocalEmbeddingMain.scala:151), so no hash is correct.
LOW semantic-context-v1.md:10-15: bytes also depend on ujson.write (double formatting, escaping) and storage EmbeddingFingerprint.id / DistanceMetric.wire; a ujson upgrade could change bytes under the v1 label undetected; fix: name ujson version and storage constants or list them in record 032, schedule the golden-bytes test. Owner rag-engineer; orchestrator for record 032.
INFO :113/:119 default-column 796 pinned only for fake-hash-a (lines 129-131 accurate). INFO :130 adversarial spec uses FakeEmbeddingProvider(FakeHashA) directly.
CR3 APPROVE still stands provided no Scala, test, resource or build file changed since CR3.
```
