# Record 803: final gate for human order 768 (orchestrator)

## Full `sbt check` (definition of done)

**Run 1** (2026-11-13T03:15:51Z to 04:20:52Z, HEAD `6b192f9`, working tree with all order-768 changes): **exit 1**.
- All other projects Passed.
- `hadoop` failed two tests, both the C2 "tiny split size" determination cases of J03:
  - `IdentifierDeterminismAdversarialSpec` C2: `TIMED_OUT`, with `ExactIdentifierJoinJob` past its 120-second deadline;
  - `IdentifierDeterminismSpec` C2: empty output (`but got Vector()`).
- Neither job was changed under order 768.
- The host was overloaded at the time:
  - load average 30 to 52;
  - five concurrent sbt `check`s were running: three in other checkouts (`ScholarChain-phase06`, `-phase07-storage`, `-phase08-embedding`), plus a second `check` in this repository, started by the domain-engineer agent's leftover background job.
- The orchestrator stopped that agent's task, after its order-778 work was complete and reported, to free the build.

**Focused reruns** at load 4 to 5:
- `hadoop/testOnly scholarchain.hadoop.IdentifierDeterminismSpec`: 7 of 7 passed.
- `hadoop/testOnly scholarchain.adversarial.hadoop.IdentifierDeterminismAdversarialSpec`: 6 of 6 passed.

**Run 2** (2026-11-13T04:30:09Z to 04:53:13Z, the same HEAD and tree, no other sbt in this repository):
- Command: `SBT_TIMEOUT=3600 sh docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh -batch check` (JDK 17, offline, empty network namespace).
- Result: **exit 0**, `[success] Total time: 1368 s`. markTestRun per project:

  | Project | Tests | Result |
  |---|---|---|
  | contractTests | 2,218 | Passed |
  | core | 2,681 | Passed |
  | core212 | 2,681 | Passed |
  | entityResolution | 160 | Passed |
  | hadoop | 2,375 | Passed |
  | sparkAnalytics | 181 | Passed |
  | rag, services, storage | 0 each | Passed |

- `.claude/.last-test-run` was refreshed at 22:53:12 local.

**Raw output:** `modules/entity-resolution/target/wo728-freeze/check768.out.txt` (run 1), `check768b.out.txt` (run 2), `determinism-rerun.out.txt` and `determinism-adv-rerun.out.txt`.

## Python suites

- `tests/evaluation` against the final r8 jar `ad388139…`: **132 tests OK** (record 791).
- `tests/matching`: rerun by the orchestrator after the gate, on the final tree: **68 tests OK**.

## Preservation (order 768: "Preserve the report, freeze, C4 worktree and private run artifacts")

The baseline was taken at the start of the order (`preservation-768-before.txt`) and re-hashed after the gate (`preservation-768-after.txt`). **All 34 items are identical:**
- the published report (2 files);
- the freeze manifest;
- the E1 inputs directory: the jar copy `72ed5638…`, the freeze copy, both authorizations and the 3 entries files;
- every private-run file;
- the C4 worktree HEAD `32b660f`, with a clean status;
- every real-728 completion and run-outcome file.

## Reviews (all APPROVE or ACCEPT)

| Record | Scope |
|---|---|
| 780 | evaluator r8 parts A and C, and A-1 |
| 785 and 795 | R-B11, and its re-check |
| 787 | the ER consult on the core API and the v3 codec |
| 790 | the core API, the v3 codec, spec D2, and r8 part B |
| 800 | D07 and the final report |

The INFO wording fixes from review 800 were applied (record 802).
