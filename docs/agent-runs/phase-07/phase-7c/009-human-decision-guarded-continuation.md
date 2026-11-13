# Record 009: human decision, WO-7C-1 guarded continuation

## 1. The human's decision (verbatim, received 2026-11-13)

> HUMAN DECISION — WO-7C-1 GUARDED CONTINUATION
>
> I select option 1.
>
> I authorize storage-engineer to finish the already-required R1-1,
> R1-2 and R1-3 module tests using Edit or Write on its authorized files.
>
> This is limited to the existing WO-7C-1 scope. It does not authorize
> new functionality, changes to controls, or secret access.
>
> For the remainder of WO-7C-1:
> - All authored source, test and documentation edits by every agent
>   must use Edit or Write, within that agent's existing owned paths.
> - Do not use Bash/Python/heredocs or another indirect writer for edits.
> - Existing formatter/build/test commands may run within their authorized
>   scope; do not use them as a substitute for blocked edits.
> - Do not rename the method to avoid a guard match.
> - Do not change hooks, permissions, constitutional files or test markers.
> - If Edit or Write is blocked, stop and report the exact operation and
>   reason. Do not try another route around that block.
>
> Keep PD-7C-1 recorded without declaring it a cleared false positive.
> Keep PD-7C-2 recorded: the earlier Bash edits were within the reported
> owned paths, but were not checked by the file-tool ownership guard.
> This decision does not retroactively claim that those edits passed
> that guard.
>
> Before continuing, verify the current changes remain confined to the
> expected five paths and reconcile them against the existing work order.
> Preserve unrelated work and all prior evidence.
>
> Then continue, without restarting completed work:
> 1. storage-engineer completes S2 and the three required module tests.
> 2. Run the authorized formatting and focused gates.
> 3. test-engineer adds the already-required adversarial cases for
>    R1-1 and R1-2 using its owned test files.
> 4. code-reviewer performs the R2 re-review on the stabilized delta.
> 5. Run the final Java 17 sbt check.
>
> If a repair changes reviewed files, refresh the affected verification
> and review according to the existing procedure.
>
> Leave the stale marker untouched until the legitimate final gate
> refreshes it. Do not report the current partial snapshot as passing.
>
> Return final file scope, focused/full test results, R2 verdict,
> remaining limitations and process findings.
>
> No acceptance, staging, commit, merge, rebase, push, AWS/provider calls
> or spending is authorized by this continuation.

## 2. Pre-continuation scope check (orchestrator)

**Baseline:** HEAD is still `9dd4f11ae5c3eaf6f1abf4079a59b4717c205114`.

**Working tree:** `git status --porcelain --untracked-files=all` lists exactly these paths:
- `M modules/storage/STORAGE.md`;
- `?? …/dynamodb/LoadLocks.scala`;
- `?? …/dynamodb/LoadLocksSpec.scala`;
- `?? tests/adversarial/…/LoadLockAdversarialSpec.scala`;
- 14 untracked evidence files under `docs/agent-runs/phase-07/phase-7c/`.

**The expected five paths:** these are the four authorized delta paths of record 001 §5.1 plus the
Phase 7C evidence directory. They reconcile with records 002, 004 and 007.

**Hashes, unchanged since record 008:**
- `LoadLocks.scala` `fa322619…`
- `LoadLocksSpec.scala` `4f340034…`
- `STORAGE.md` `d414d38a…`
- `LoadLockAdversarialSpec.scala` `0e6c45f7…`

**Process items:** PD-7C-1 and PD-7C-2 remain recorded as in record 008 §3, with the human's wording
above.

**Snapshot status:** the current snapshot is partial and is not reported as passing.
