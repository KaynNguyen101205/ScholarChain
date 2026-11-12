# Record 598: code-reviewer 5A-CR-B2-RETARGET-2: REQUEST_CHANGES on one LOW item (order 597)

Stored by the orchestrator.

## Status of review 595's findings

1. **CLOSED.**
   - Every gate, capture and finalizer call uses a temporary root.
   - `setUpModule` patches the validator's only three repository readers, resolved at call time and including `capture.gate`'s import.
   - The overlay fallback is guarded, and `tearDown` fails on any recorded attempt, including swallowed ones.
2. **CLOSED.** The named deletion (asserting the absence of the 2026-11-11 order path, which issuance created) is justified. The "no second b2" intent is still covered at 596-603. The before-file is not preserved, so the deleted line's wording rests on the owner's attestation.
3. **PARTIAL.** The vacuity defect is fixed: the stand-ins are always present and the isolation checks can fail. See N1.
4. **CLOSED.** The labels are anchored with a `check: ` prefix, the mutation counts match, and each bite fails at its own label.
5. **INFO, unchanged.**

## New findings (owner test-engineer)

- **N1, LOW** (line 405, used at 1045). The stand-ins do not contain b1's batch id, so the leak check `assertNotIn(B1.encode(), …)` can no longer detect b1 content embedded in b2's Stage R files. The real files carried `batch_id`, so the pre-retarget version did detect it. Fix: put `B1` in each stand-in, e.g. `{"batch_id": B1, …}`.
- **N2, INFO.** `default_path_exists` does not canonicalize, so a non-canonical spelling could reach a real-tree existence stat. No bytes are read. Optional: `normpath` before the prefix test.
- **N3, INFO.** `RootCase.tearDown` runs cleanup before the guard check. Optional: `try`/`finally` or `addCleanup`.

**Next:** the owner fixes N1, optionally N2 and N3; then a re-review limited to those lines.
