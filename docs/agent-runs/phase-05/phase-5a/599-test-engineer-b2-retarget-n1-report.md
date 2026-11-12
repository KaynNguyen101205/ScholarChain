# Record 599: test-engineer: review 598 N1–N3 fixed (order 587, resumed)

Stored by the orchestrator.

**Orchestrator verification (observed):**
- `tests/datasets/test_venue_year_b2_package_independent.py` b62fcd6b… → **18b847bd…**.
- `python3 -B -m unittest discover -s tests/datasets`: Ran 134, FAILED (failures=34), 0 skipped, 0 errors.
- The FAIL list hash 9d7ebe47… is unchanged. No `__pycache__`.

**Owner's fixes:**
- **N1:** the stand-ins are `{"batch_id": B1, "te587_stand_in": <name>}`. A labelled `check_no_b1_content` runs over the real b2 Stage R files. It bites: appending each stand-in's bytes to b2's report in memory fails at "check: no b1 content".
- **N2:** `_private` normalizes the path (`posixpath.normpath`, and absolute in-repository paths become relative) before the prefix test. Tests cover `./`, `//`, `../` and absolute spellings for both readers.
- **N3:** the private-read check runs in a `finally`.

**Process:** the output was printed only; no redirect outside the project. The earlier scratchpad log (record 596) is assessed as harmless test output and left in the session scratchpad.

**Inventory:** record 563's inventory is updated to 18b847bd….

**Next:** narrow re-review (order 600).
