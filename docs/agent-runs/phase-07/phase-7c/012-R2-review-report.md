# Record 012: R2 code-reviewer verdict on the stabilized WO-7C-1 delta (read-only)

Received 2026-11-13.
- The reviewer used only Read and Grep, ran no commands, and did not verify the quoted hashes.
- The finding is reproduced in full. The answers are condensed by the orchestrator.

**VERDICT: APPROVE**

## Finding

**R2-1 | NIT, non-blocking | `STORAGE.md:1672-1675` and `LoadLocks.scala:314-317`**

*Defect:*
- The L1 residual is described as an unknown-outcome FREE compare-and-set "followed by reads failing
  until the bound".
- It also happens when the bound ends on the unknown reply itself, with no read after it.
- The code maps both cases to `Uncertain` (`LoadLocks.scala:567-572`).

*Failure input:*
1. `maxAttempts = 1`, or the elapsed bound is reached.
2. I1, with token T, sends the FREE compare-and-set and gets `UNKNOWN_OUTCOME`. The write did not
   apply.
3. A concurrent I2 with the same token T then takes the lock.
4. I1 is `Uncertain`. Its rollback, which is conditioned on T, frees I2's lock.

*Fix:* reword it as "…and the retry bound ends before a read resolves it". The mitigation sentence
("unique per running invocation") already covers both cases.

*Owner:* storage-engineer.

## Answers (condensed)

**Q1. Are R1-1, R1-2 and R1-3 fixed?** Yes.
- **R1-1:** `ConditionFailed` resets `pending` (`:501-503`), so a later read of Held(token, run) is
  HeldOnEntry (`:544-545`) and is never rolled back (`:451-453`).
- **R1-2:** a FREE read resets `pending` (`:520`), and so does a read of another token of the same
  run (`:550`). The bound mapping follows the last write that may be in effect (`:567-575`).
- **R1-3:** `wrote` is set only on `UNKNOWN_OUTCOME` (`:664-665`).
- **No regression:**
  - The write paths and conditions are unchanged.
  - Nothing is reported held, rolled back or released without an `Applied` reply or a confirming
    read.
  - Decode is unchanged, and an undecodable item is never treated as free.
  - The release refusal is unchanged.
  - Every loop is bounded by `Retrier.run`.

**Q2. Does the PendingWrite state machine misclassify anything?** No. Every reply, read and bound
transition was checked. That includes adoption followed by FREE, an unknown FREE compare-and-set
followed by a read of another run's holder, and an unknown result followed by adoption by a newer
same-run attempt.

**Q3. Would the new tests fail on the R1 code?**
- The R1-1 tests (module `:657-683`, adversarial `:1028-1071`) would fail on the R1 code.
- The lost-acknowledgement R1-2 variants (module `:712-732`, adversarial `:1121-1158`) would fail on
  it. The R1-2 variants without a lost acknowledgement are regression cover only.
- The R1-3 tests (module `:734-754`, adversarial `:1175-1197`) would fail on it.
- Every new test asserts the stored holder.

**Q4. Is STORAGE.md accurate?**
- The "Load locks" section (`1587-1681`) is accurate, apart from R2-1.
- L1-L4 are open, and the serial-loading rule is kept.
- Cosmetic note: line 1647 is not wrapped like the rest of the section. No formatter checks markdown.

**Q5. Is anything else blocking acceptance?** No. Record 001 §1, §4 and §5.2 are met.

**Risks named by the reviewer:**
- The L1 same-token residual remains.
- `acquire` does not check the ledger. That belongs to the loader wiring.
- The serial-loading rule stays.

## Orchestrator disposition

- **R2-1 is not fixed in this snapshot.** Editing `STORAGE.md` or `LoadLocks.scala` now would need
  the verification and the review refreshed under record 009.
- The reviewer rates R2-1 non-blocking. It is presented to the human as an open documentation nit,
  for fixing in a follow-up or before acceptance, at the human's choice. The same applies to the
  line-1647 wrap.
- **The snapshot is settled.** The final Java 17 `sbt check` runs on it next.
