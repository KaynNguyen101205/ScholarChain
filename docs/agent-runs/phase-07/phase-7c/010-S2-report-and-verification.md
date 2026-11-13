# Record 010: S2 continuation report (storage-engineer) and orchestrator verification

## 1. S2 report (condensed by the orchestrator, not verbatim)

**Status:** STATUS: COMPLETE, received 2026-11-13, under record 009.
- Every authored edit in the continuation used the Edit tool, on the three S2 paths only.
- Bash was used only for sbt, git status and diff, sha256sum and grep. No source text went into Bash.
- No guard block occurred.
- The agent restates PD-7C-2: the earlier S2 code and doc edits used python heredocs and were not
  checked by the file-tool ownership guard.

**Fixes** (LoadLocks.scala line numbers are after formatting):
- **R1-1:**
  - A single `pending: PendingWrite` replaces the old flags (`:495`). The enum
    `NoWrite | FromFree | Adoption(previous)` is declared at `:690`.
  - Replies are handled at `:496-509`. `ConditionFailed` sets NoWrite (`:502`).
  - A read of `holder == token` is classified from `pending` (`:544-548`): NoWrite → HeldOnEntry.
  - At the bound (`:568-575`): NoWrite → Failed, FromFree → Uncertain, Adoption → AdoptionUncertain.
- **R1-2:** a FREE read resets `pending` (`:520`). So does a read of Held(other token, same run)
  before an adoption (`:550`).
- **R1-3:** in `releaseOne`, `ConditionFailed` sets `wrote = false` (`:662`). `wrote` is set only on
  `UNKNOWN_OUTCOME` (`:665`).
- **STORAGE.md**, in the "Load locks" section only:
  - the pending-write rule;
  - the NewlyAcquired, HeldOnEntry and Failed rows;
  - the rollback-safety sentence, which now holds only while no other invocation runs concurrently
    with the same token;
  - release reporting;
  - the L1 residual.

**New tests** in `LoadLocksSpec.scala` (`:651-756`):
- (a) R1-1 interleaving (`:657`);
- (b) R1-2 with 4 attempts (`:712`) and with 2 attempts (`:723`). The 2-attempt case carries a
  comment on why a 1-attempt policy cannot reach the FREE compare-and-set;
- (c) R1-3 concurrent release (`:734`).

No existing test was changed. The agent did not run the new tests against the old code.

**Gates (agent):**
- `scalafmtOnly`: exit 0.
- Format checks: exit 0.
- `LoadLocksSpec`: 26/26.
- `LoadLockAdversarialSpec`: 39/39, run only, not edited.
- `storage/test`: 444/444 in 40 suites.

## 2. Orchestrator verification

**Working tree:**
- The scope is unchanged: only the four delta paths, plus the evidence directory.
- `STORAGE.md` diff: 96 insertions, 0 deletions.

**Hashes**, in `gates/S2/s2-files.sha256`:
- `LoadLocks.scala` `7e1610d2…9a7b`;
- `LoadLocksSpec.scala` `c6e00561…e4f3`;
- `STORAGE.md` `640f3c20…740c`;
- `LoadLockAdversarialSpec.scala` `0e6c45f7…130a` (unchanged since T1).

**Orchestrator rerun:**
- Command: both format checks, then `storage/testOnly` on both suites.
- Exit 0. 65 run, 65 succeeded. See `gates/S2/testOnly.log`.

**Supersession:** the R1 review (record 006) and the T1 verification (record 005) apply to the
pre-S2 `LoadLocks.scala`. They are refreshed by T2 and R2.
