# 3(i) capture repair: code-reviewer APPROVE (orchestrator record; order `11` items 3-4)

**Repair:** dataset-engineer work order 4K-CAP-DSE-6. Logs are in `gates/dse6/`.

**What changed:** the capture's `validator_verdict` gate (`capture_orcid_anchor_batch.py:271`) is called from `evaluate_gates` (:358). That call runs before the cache gate, any directory, the marker and the transport factory, on both the `main` and the CLI paths.
- It calls the validator's own `validate_text`, so the validator's rules are reused, not copied.
- It refuses unless all of these hold:
  - global structural PASS;
  - exactly one verdict for `orcid-works-anchor-2026-11-06-b1`;
  - that verdict is `NO_VALIDATOR_BLOCKER` with zero blockers and ISSUED.
- A missing, invalid or indeterminate verdict refuses.
- Source-readiness BLOCKED states for other sources do not block the batch.
- The order-pin and one-time-consumption checks are unchanged.

**Tests:**
- New file `test_orcid_anchor_capture_verdict.py`: 23 tests through the real entry point (`main` and the `runpy` CLI). They cover:
  - DRAFT refusal on the real tree;
  - an ISSUED fixture with a batch-specific blocker;
  - a structural failure elsewhere in the manifest;
  - a valid ISSUED fixture that proceeds to the stub transport while all four sources stay BLOCKED;
  - 12 indeterminate cases.
- Every refusal asserts 0 network attempts and 0 batch-state writes.
- Mutation check: removing the gate turns 30 tests red.

**Gate r4** (`gates/check-package-r4/check.summary.txt`):
- dataset suite: 1424 OK;
- validator: exit 3, STRUCTURAL PASS, byte-identical to r3;
- cohort: MATCH;
- `--plan`: names the verdict refusal;
- tree, delta and fixture pins: all OK.

The r1 `sbt check` still stands, because no path outside `datasets/` changed.

**Pins:**
- `gates/delta-4k-package-r4.sha256`
- `gates/delta-4k-cumulative-r4.sha256`
- `gates/tree.4k-package-r4.sha256`

**Verdict: APPROVE.** No finding blocks issuance. The LOW and INFO items and their dispositions:

| # | Finding | Disposition |
|---|---|---|
| 1 | No test covered one-time consumption or the order pin | The tests were added test-only in 4K-ISSUE-DSE-7, Part A, before the issuance edit |
| 2 | INFO: a batch blocker and a structural failure overlap in ISSUED fixtures | No action |
| 3 | The docstring exit-code claim is not fully true: rare post-marker `OSError` exits 1, and a post-marker `FileExistsError` maps to 4 | The issuance handoff tells the human that any exit other than 0, 2 or a pre-marker 4 means the batch is consumed: do not rerun, report |
| 4 | INFO: the validator stats paths the manifest names | The issuance-delta reviewer confirms that no new path family appears |
| 5 | A trace file was written to the session scratchpad, outside the repository | Inspected by the orchestrator: `trace_paths.py` (sha256 `e81bc451…`) and `paths.txt` (`c62735732d89…`). They hold **repository file paths only**: 0 iD-shaped strings and 0 `datasets/cache` paths. They are not in the repository, and deleting them would be cleanup, which order `11` forbids, so they are left in place |
| 6 | INFO: the guards cover `os.open` and `os.mkdir` | Adequate. No action |
