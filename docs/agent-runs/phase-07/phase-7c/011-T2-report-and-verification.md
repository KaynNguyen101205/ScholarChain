# Record 011: T2 report (test-engineer) and orchestrator verification

## 1. T2 report (condensed by the orchestrator, not verbatim)

**Status and scope:**
- STATUS: COMPLETE, received 2026-11-13, under record 009.
- One Edit tool call appended 13 tests to `LoadLockAdversarialSpec.scala`. Bash never wrote to the
  file.
- The agent reports that the project's PostToolUse hook reformatted the file after the Edit. The
  later `scalafmtOnly` run reformatted nothing more.
- No existing test was changed: the 39 T1 tests are byte-identical.
- Independence: the agent read records 006 and 009, `LoadLocks.scala` and the STORAGE.md section. It
  did not open `LoadLocksSpec.scala` or records 003, 008 or 010.

**The new cases:**
- **R1-1, 4 tests** (stop by refusal at Y, or by read failures to the bound; 1 attempt or 4):
  - A same-token invocation I2 is injected before I1's FREE compare-and-set lands on X.
  - I1 never classifies X as NewlyAcquired or Uncertain, and never rolls it back.
  - X stays held by (`t-1`, A), and a third run is refused on it.
  - With 4 attempts X is HeldOnEntry. With 1 attempt it is Failed, because the condition failure
    ends the loop, and nothing is claimed.
- **R1-2, 8 tests** (4 shapes × 2 ways of freeing `t-old`'s lock: an out-of-band FREE, or a release
  after ABANDONED):
  - The adoption meets `ConditionFailed`, and X is retaken from FREE.
  - X is NewlyAcquired, or Uncertain at the 2-attempt bound. It is never Adopted or
    AdoptionUncertain.
  - X is rolled back, and the store shows it FREE.
  - With 1 attempt, nothing is claimed and X stays FREE.
- **R1-3, 1 test, run with 1 and with 4 attempts:**
  - A concurrent release frees X first.
  - The other call reports AlreadyFree with 4 attempts and Failed with 1. It never reports Released.

**Results:**
- `LoadLockAdversarialSpec`: 52/52.
- `storage/test`: 457/457 in 40 suites. The pre-T2 total was 444 tests in 40 suites.
- No production defect was found. No guard block occurred. The agent wrote no logs and nothing
  outside the project.

**Interpretations the agent stated:**
- In R1-1, I2 requests only [X]. Record 006 has it request [X, Y]. The difference affects only I2's
  own result.
- 1-attempt variants cannot reach the re-read path, so they assert only that nothing is claimed and
  nothing is rolled back.

## 2. Orchestrator verification

**Working tree:** the scope is unchanged, with the same four delta paths plus the evidence directory.

**Hashes**, in `gates/T2/t2-files.sha256`:
- The S2 files are unchanged from record 010.
- `LoadLockAdversarialSpec.scala` is now `677a99b1…c242`. It was `0e6c45f7…130a`.

**Orchestrator rerun:**
- Command: both format checks, then `storage/testOnly` on both lock suites.
- Exit 0. 78 run, 78 succeeded (26 + 52). See `gates/T2/testOnly.log`.

**PostToolUse hook:** `.claude/settings.json` has a PostToolUse section (line 148). The reformatting
the agent reports is consistent with it. The hook configuration was not modified.

**Snapshot:** this snapshot is submitted to R2 as the stabilized delta.
