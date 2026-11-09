# Record 191: dataset-engineer 5A-DSE-8 — issuance change prepared and proved; BLOCKED-ON test scope

Stored by the orchestrator. Order `188`. No network; no tracked file changed net (manifest :1530 edited and reverted). Order still DRAFT.

**Orchestrator verification (observed):** tracked order `dda08b49…`, manifest `62e6e57b…`, LICENSES.md `5e4e86f6…` unchanged since record 185. Prepared files (git-ignored `datasets/target/5a-dse8/issuance/`): ISSUED order template `ed30283209dc42b4d69b9afc259d9a7427b236a53f81e80cba6d52003c079486`, ISSUED manifest template `08aa45c4b16313171e51e0cda0e8165e435cd6f50f7365d7dadb28cf295d5b44`, prepared LICENSES.md `a4c9dbac15d1b8fc0517a8ba76320f5be9eb6eda8e9f9b21a6e974ec66b829e2`, diffs `order.issuance.diff` `50104e5f…`, `manifest.issuance.diff` `407dc906…`, `licenses.issuance.diff` `47455017…`. `gate-proof.txt` (`3b2d80f1…`) read by the orchestrator:

```
[A stage R, real policy, export absent] exit=4 transport_builder_reached=False — REFUSED before any network use: [Errno 2] … dblp-prefix-sample-v2.reserialized-100.xml
[B stage R, synthetic export stand-in] exit=1 transport_builder_reached=True — STOPPED by an internal error: TransportBuildReached
[C stage F] exit=4 transport_builder_reached=False — REFUSED before any network use: validator executability blockers for stage F: ['PIN_NOT_CONFIRMED']
batch cache directory exists after the runs: False; summary: A=4 B=1 C=4 transport_builder_calls=1
```

Owner-reported proof validator on the filled ISSUED copy (stand-in record H `58447945…`; O `23b97ba8…`, M `8a000ff1…`): exit 3, structural PASS, `NOT_EXECUTABLE (1 blockers; batch_state=ISSUED; stage_r=NO_VALIDATOR_BLOCKER; stage_f=NOT_EXECUTABLE)`, only PIN_NOT_CONFIRMED. Run A shows every validator/state/pin/policy check passing before the private DBLP export check (not copied: cache not readable under the order); run B used a synthetic export stand-in (the export check itself exercised only against it). The proof copy (`datasets/target/5a-dse8/proof/`, 299 MB, git-ignored) needs manual removal: the guard blocked `rm -rf`, and it was not routed otherwise.

**Tracked gate (owner):** module `Ran 87 tests … OK`; full suite `Ran 1589 tests in 519.083s`, `OK`, inventory matches; validator exit 3, `NOT_EXECUTABLE (4 blockers; batch_state=DRAFT; …)`; cache absent.

## Blockers (need a test change, which order 188 excluded)

1. **Manifest :1530 fix** breaks two byte-equality baseline tests (`test_crossref_cohort_validator…test_the_report_is_byte_equal_to_the_4g_start_baseline` :186; `test_orcid_anchor_validator…test_without_the_new_entry_the_report_equals_the_reviewed_r2_baseline` :622; observed `FAILED (failures=2)`), because the question text prints as validator report line 12. Reverted; would-be diff kept (`tracked-manifest-1530.diff`, `c0325bfd…`).
2. **The issuance change itself** fails 8 tracked test methods that assert the tracked tree is DRAFT (7 in `test_openalex_venue_year`: `GateTests.test_main_refuses_the_draft_order_before_building_a_transport`, `TrackedEntryTests.test_draft_entry_is_not_executable_for_both_stages`, `…test_report_prints_the_section_only_when_the_entry_exists`, `OrderExecutorTests.test_the_tracked_draft_order_binds`, `…test_an_issued_order_must_name_an_allowed_executor`, `MutationTests.test_documentation_item_rules`, `…test_file_pins_and_bindings`; 1 in `test_crossref_cohort_validator` asserting `batch_state=DRAFT` :170) — observed by per-module DRAFT-vs-ISSUED comparison on the proof copy.

**Owner assumptions:** a third, derived token `ISSUED_ORDER_SHA256` is unavoidable (the manifest pins the filled order's sha256); placeholders `HUMAN_ISSUANCE_RECORD_PATH`, `HUMAN_ISSUANCE_RECORD_SHA256`; manifest :921 and LICENSES :67 unchanged; item states unchanged (OA-D2 PARTIALLY_DOCUMENTED, OA-D7 OPEN under items_state HUMAN_RULING, validator-accepted); "besides the item (7) report" also applied to item (3)(a). **Risks:** LICENSES.md :71 stale; yaml :83, :107 still in tension with item (7); Stage-R-only limit procedural (record 187).

**Text:** the owner's revised Stage-R-only text (item (1) restructured into (a) pre-issuance checks, (b) the exact template-fill change with P, H, O, M, (c) execution pins) is held for the next revision, since the test pin in (1)(c) will change.

**Orchestrator disposition:** preparing coordinated test changes is within the A2 preparation authorized by order 168 §4 (dataset-engineer territory; no issuance, no network). Order `192`: make the affected tests hold in both the DRAFT and the prepared ISSUED states (so the issuance change touches no test file and the test pin stays valid across issuance), fix :1530 with its baselines, and re-prove.
