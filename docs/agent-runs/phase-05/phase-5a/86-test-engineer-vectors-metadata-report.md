# Record 86: test-engineer report 5A-TE-6 (vectors metadata, record 83 F3 and F5)

Stored by the orchestrator. Order `84`.

| File | Old | New (orchestrator-verified prefix) |
|---|---|---|
| `tests/contracts/tools/candidate_v2_expected.py` | `90121793…0b71` | `3c5dff438a4ff407…545f` |
| `…/candidate-v2-vectors.synthetic.independent.json` | `e6aeb31b…16a4` (930,935 B, 19,734 lines) | `934766b72281c10c…579a` (932,187 B, 19,735 lines) |
| `…/CandidateV2VectorContractSpec.scala` | `6896d9f8…ef56` | `23a6ec4c32eebf31…9793` |

- **F5:** `workOrder` = "5A-TE-1 (phase-5a/18); repaired 5A-TE-3 (phase-5a/45); re-pinned 5A-TE-5 (phase-5a/75); metadata 5A-TE-6 (phase-5a/84)"; `policyStatus` = "ACCEPTED by human order phase-5a/68 (… including PC-23 to PC-35); frozen texts of record phase-5a/72, sha256 in policySha256"; OQ-V2-1..3 `"status": "ANSWERED"` with answers citing records 43 and 72 (question text in past tense); OQ-V2-4 unchanged. Orchestrator grep: `DRAFT` in the vectors file → 0.
- **F3:** entry `wv-max-keys-zero`: 12 rows keep `family`, `level`; `keys`, `keyBytes`, `routable`, `membership`, `outcome`, `keyCount` → null; new `boundsRefused` {parameters [maxKeysPerSubject], domain "each run parameter >= 1", rule "BK2 s0; record phase-5a/43 OQ-V2-2; v1 ruling OQ-2"}; `codePoints` unchanged (inputs still read for the harness).
- **Tool:** `refused_parameters()`; null-tolerant rootKeyText loop; `WORK_ORDER_LINEAGE`, `POLICY_STATUS`; 2 new selftest checks (`anchor-bk2-0 run-parameter-domain`; `vectors-file out-of-domain-entries-claim-no-verdict`). **Spec:** re-pinned; asserts ACCEPTED status, OQ-V2-1..3 ANSWERED citing 43 and 72; keySets branch for maxKeysPerSubject 0 asserts no verdict and `boundsRefused`, exactly 1 refused entry.
- **Results (owner, JDK 17.0.20.1, sbt 1.13.1):** selftest 644/644 before, **646/646 after**; v2 and frozen v1 `--check` identical; `contractTests/scalafmtCheckAll` success; `contractTests/test` **932/932** ("entries refused under OQ-V2-2: 1; rows compared: 1318"). Negative controls (outcome planted on WV/0): selftest 643/646 with the three expected failures; spec 2 expected failures; file restored and re-hashed.
- **Structural comparison** (`e6aeb31b…` vs `934766b7…`): 56 changed, 22 removed, 31 added leaves; **paths outside the allowed set: 0**; counts (levelRows 1330), rootKeyText (453 derived), unicode (120), codePoints, v1Regression, policySha256, environment byte-unchanged; comparator negative control → 2 outside, exit 1. v1 artifacts and `tests/adversarial` unchanged; policy hashes unchanged.
- **Carried NIT (not in scope of order 84):** the four frozen v1Regression entries with maxKeysPerSubject 0 still list v2 `addedRowsUnderV2` verdicts, undefined under accepted BK2 §0; no test compares them (the spec asserts refusal). OQ-V2-4 has no status field.
