# 4F step 2: code-reviewer design review 03 of `22` + `24` + `26` (APPROVE) (recorded by the orchestrator)

The order 4F-REVIEW-DESIGN-3 was sent inline. **Verdict: APPROVE.**

The frozen 4F design is `22`, as amended by `24` and then `26`. Where they differ, the later document wins. Approval of the design authorizes no implementation: each of steps 2c to 6 needs the human's authorization (`22`:3).

## Confirmed

- **F1 to F3 of `25`, and the mention observation, are resolved.**
- The fixture run IDs and the snapshot are fixed constants in `tools/regression-runs.sh`:57-58 (run-4f…0b01 and …0b02, snapshot `fixture-synthetic`). So test-engineer can compute both expected entries in advance.

## Finding (LOW, not blocking; it binds the step-4 and step-5 orders)

1. **"Parts" in `26` B-1 means a named output, not a part file.** fixture-r2 runs with 2 reducers, so the placement of the new lines across part-r-00000 and part-r-00001 depends on the partitioner.
   - **Binding clarification:** extra lines are matched as a **multiset for each named output** (works, mentions, stats, teams, authorships, pairs), across that output's part files. The expected file does not predict part placement. `24` A-5 rule 1 (baseline lines keep their relative order) still applies within each part file.
   - The step-4 (comparator and expected file) and step-5 orders will carry this text.

## Review chain

`23` (REQUEST_CHANGES, 12) → `24` → `25` (REQUEST_CHANGES, 3) → `26` → `27` (APPROVE).
