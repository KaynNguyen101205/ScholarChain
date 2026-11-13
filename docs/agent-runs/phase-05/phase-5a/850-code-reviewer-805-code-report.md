# Record 850: code-reviewer 5A-REVIEW-805-G (order 849): APPROVE (A, B, C)

Stored by the orchestrator in condensed form. The reviewer had no shell, opened no forbidden path, and copied no identifier.

**Condition on A.** Part A is approved only if the final full offline `sbt check` exits 0 with the order-838 files present. Record 843 does not cover those files.

## Part A: unwired DRAFT core code (both variants). APPROVE

- **Conformance with EI-v2 D5.** The code matches §1, §2.1–2.3, §4 and §11:
  - step order;
  - delegation to v1;
  - ASCII host folding, case-sensitive path literals, and case-insensitive reserved lists;
  - GitHub folding before `.git` removal, and lower-case `.git` on GitLab and Bitbucket;
  - K1 with FP6/FP7;
  - the router steps and partitions;
  - `LOCATION_URL_DOI_NOT_OBSERVED`;
  - no fall-through after a host-selected refusal.
- **Vectors recomputed by hand, all match.** A7, A8, A12, A23, A24, A33–A35, G8, G13, G16, G21, G26–G28, G30, G34, S7, S12, S13, R1, R3, R5, R14, R16, R18, R19–R22, R25, and CF3 T15, T16 and M7.
- **PC-46 is correct.** `coCited = comparable && oneSnapshot` is checked before presence, on WORK pairs only.
- **The code is unwired.** The new types are referenced only by the eight files. Existing tracked tests still assert that v3 is unsupported. `fromWire` rejects the new wire names.
- **Other checks:**
  - No pinned file is modified.
  - There is no Scala-3-only syntax.
  - Refusals never throw: every entry point checks for null and every substring operation is guarded.
  - The tests are not vacuous.
- **INFO A-I1.** The file headers cite the D4 hashes. This is consult N4, for adoption.
- **INFO A-I2.** The R8 test drops `viaDoiRoute`. This is consult N2, optional.

## Part B: R-X3 threat tests. APPROVE

- **Every control is real and has a positive control,** so removing the control would fail the test. This holds for:
  - the J03 counters plus the absence scan;
  - the two J04 conflicts;
  - the scorer's UNCORROBORATED and SIDE-CONFLICT cases;
  - the normalizer refusals;
  - LLM `MEMBER_SET`, `ID_ECHO_MISMATCH` and `REASONS`;
  - GraphEdge.
- **The residuals R1–R4 are accurate to the code.** The fixtures are synthetic. The wiring spec registers both suites, with 10 and 15 tests.
- **LOW B-L1** (owner: test-engineer). The forged-ORCID `KeyOnMultipleRecordsOfOneSnapshot` test asserts only `.isLeft`. The refusal does come from `applies`, so the test passes for the right reason today. Asserting the error path would pin it.
- **INFO B-I1.** The wording "merge at mention level" for R2 claims more than the test shows. The test pins the pairwise ACCEPT, not a resolution-run merge. The owners are test-engineer for the report wording and documentation-engineer for the D07 wording.

## Part C: dataset field-presence work. APPROVE

- **Offline.** The script has no network or process imports, and the inventory test registers it.
- **Read-only.** The script writes only when given `--out`, and then only once.
- **Value-free.** The output holds only fixed keys, paths, digests and integers.
- **Planted-value test.** A planted marker is placed across all five input kinds and the test checks it never reaches the output. The U+2028 line-split test is real.
- **Checksums.** A mismatch or missing input is not counted. All ten pinned hashes match the manifest.
- **Inputs.** No input path names a forbidden location.
- **LOW C-L1** (owner: dataset-engineer). In `write_once`, a leftover `<out>.tmp` file causes exit 1 with a traceback instead of REFUSED with exit 2. A small race also exists between the existence check and the rename.
- **LOW C-L2** (owner: dataset-engineer). No test ties the pinned hashes to the manifest.

## Disposition

The orchestrator runs the final full `sbt check` alone, and Part A takes effect only when it exits 0. The LOW and INFO items are non-blocking, and none is fixed under order 805. B-I1 wording goes to the final documentation refresh: R2 is described as a pairwise mention ACCEPT.
