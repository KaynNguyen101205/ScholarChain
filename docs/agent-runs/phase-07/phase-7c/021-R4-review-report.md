# Record 021: R4 code-reviewer refresh verdict on the WO-7C-2 delta (read-only)

Received 2026-11-13.
- The reviewer used only Read and Grep and ran no commands.
- Its findings are reproduced in full below. Its answers are condensed by the orchestrator.

## Verdict

- **Verdict: APPROVE.**
- **R3-1: RESOLVED.** The new STORAGE.md paragraph (lines 1694-1700) matches the code:
  - `graph = None` yields `Right(None)`, and then no graph row is read (`PreWriteGuard.scala:288`,
    `:307`).
  - An empty plan returns `Passed(GuardReads(0,0,0,0,0,0))` (`:394-399`).
  - The caller obligations are stated as obligations, not as guard behavior.
  - The rest of the section is unchanged in substance.
- **R3-2: RESOLVED.**
  - **The graph equivalence test** (`PreWriteGuardSpec.scala:484-552`):
    - It calls the real `prepare` with spied fresh ports and a throwing `RefusingLoader`, and checks
      that `prepare` makes zero port calls.
    - It requires an exact `InvalidPlan(problems.map("graph: " + _))` and zero guard calls.
    - The guard runs on a separate `Rig`, so no state is shared with the `prepare` side.
    - The Right cases include another run.
    - A `>= 5` refusal check stops the case list from shrinking without notice.
  - **The vector equivalence test** (`:554-611`):
    - Each case uses a fresh `Rig`. The guard runs with `assertZeroWrites`, then the real
      `VectorLoader.load` runs on the same state.
    - Binding and index success are asserted, so a binding rejection cannot make a case pass for the
      wrong reason.
    - The expected outcomes are pinned, so the test cannot pass vacuously.
- **R3-3 (Info):** carried forward.
- **No regression** in the existing `PreWriteGuardSpec` tests, judged by spot checks. Only
  `RefusingLoader` was added to the companion object.
- **Unchanged files:** the R3 approval of `PreWriteGuard.scala` and
  `PreWriteGuardAdversarialSpec.scala` stands.

## Finding

**R4-1 | Info | `PreWriteGuardSpec.scala:487-531`**

- **Defect:** record 020 says the six invalid graph inputs each have "a different cause", but the
  test asserts only that `prepare` is Left, not which problem it reports.
  - Two cases could fail for the same validation reason without notice. For example, the window
    change could also trip a count check.
  - The equivalence assertion at `:545` still holds either way. This weakens only the coverage claim,
    not correctness.
- **Failure input:** a future change to the fixture makes the window case fail only on a count
  mismatch. The test still passes while covering one cause fewer.
- **Fix (optional):** for each Left case, assert that one expected problem substring is present.
- **Owner:** storage-engineer.

## Orchestrator disposition

- **R4-1 is not repaired in this order.**
  - It is Info and optional.
  - Repairing it would change a reviewed file, which would need another verification and review
    cycle.
  - It is carried forward with R3-3 into the acceptance package.
- **Record 020's wording:** "each with a different cause" is the agent's description of its intended
  inputs. The test does not verify that the causes are distinct.
- **The snapshot is settled.** The final JDK 17 `check` runs on the record 020 hashes.
