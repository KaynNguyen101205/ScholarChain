# Record 596: test-engineer: b2 retarget revised for review 595 (order 587, resumed)

Stored by the orchestrator.

**Orchestrator verification (observed):**
- `tests/datasets/test_venue_year_b2_package_independent.py` 44b07cef… → **b62fcd6b…**.
- `python3 -B -m unittest discover -s tests/datasets`: Ran 134, FAILED (failures=34), 0 skipped, 0 errors.
- The sorted FAIL list hash 9d7ebe47… is unchanged, so these are the 34 documented record 330 probes. No `__pycache__`.

**Owner's fixes:**
1. **Finding 1.**
   - The gate-on-REPO_ROOT test is deleted; the refusal stays covered on temporary roots for both stages and five rollbacks.
   - New module-wide private-read guard: the validator's three file readers refuse any real-tree path under `datasets/cache/` or the private DBLP export before reading a byte, including through the overlay fallback.
   - Every class fails in `tearDown` on any attempted private read, and a new test shows the guard biting.
2. **Finding 2: the deleted assertion, named by the owner.**
   - Deleted: the last line of the old `TrackedPackage.test_tracked_b2_is_the_reviewed_draft_and_not_executable`, `assertFalse(any((REPO_ROOT / CAPTURE.batch_identity(d, 2)["order_path"]).exists() for d in ISSUANCE_DATES[1:]))`. It asserted that no b2 order existed at a later issuance-date path (`openalex-venue-year-2026-11-11.yaml`).
   - Reason: the issuance of record 516 created that file by design, and the tracked-order tests replace the check.
   - A second line of that test, which checks that the never-issued 2026-11-10 DRAFT id has no cache directory (a stat, nothing opened), had also been dropped and is now restored.
   - Every other assertion was retargeted to the committed DRAFT at a57de70e. The module docstring carries a change log.
3. **Finding 3.** Synthetic stand-ins for b1's three Stage R file names in temporary roots. The `HAVE_B1_FILES` conditional is gone, so the b1-isolation checks always run and can fail. Importing the batches helper still stats b1's files, and that helper's own tests still copy them.
4. **Finding 4.** Every check message ends `check: <label>`, and the bite tests use `assertRaisesRegex` on the expected label:
   - the order check: 5 mutations;
   - the entry check: 21 + 2 mutations;
   - the validator check: split into structural and readiness;
   - the seam control: 3 doctored outcomes;
   - recovery: `DiffMismatch`.

**Process slip (owner-disclosed):** a Bash redirect wrote a test-output log to the session scratchpad (`587b-run.txt`), outside `tests/**`. It holds test output only, and the guard does not check Bash redirects. The orchestrator assesses it as no harm; the file stays in the session scratchpad.

**Inventory:** record 563's `commit-dataset-b2/inventory.sha256` is updated to b62fcd6b….

**Next:** code-reviewer re-review (order 597).
