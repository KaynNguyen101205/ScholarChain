# 4G-A2: code-reviewer re-review 02, APPROVE (recorded by the orchestrator)

**Order:** 4G-A2-2, sent inline after `06`. **Verdict: APPROVE.** This is gate H-CR-7 for the single network execution.

**The APPROVE is bound to** the script `capture_crossref_cohort.py` at SHA-256 `28b848f1d02c1d4dc9aca4c833ae4611cc685f6a229bdda741256ce83f19752d` and the transport `crossref_cohort_transport.py` at `6feee7b0addc03b945b62851c7172a96031448d29ba2d8b40c39704f767b16ea`. **Any change to either file voids it.**

## Confirmed

- **F1-F5 are resolved in substance.**
  - Every body-less outcome has null body fields.
  - The finalizer handles each failure window: an interrupt in close, a missing outcome line, and an absent, empty or truncated batch record.
  - The tests exercise each window, with the identity at 33.
- **No regression:** caps, the cumulative pre-check, host and URL refusals, headers, identity encoding, the marker and the refusal of a second run, the 33-attempt bound, accounting, and the tracked-output rule.
- **The hash chain is consistent:** the order names policy `f5d0b012…`, and the manifest names order `3b35881c…`.
- **Tests:** the suite ran 1188 tests, OK, with no skips, so the `/proc`-dependent tests ran.

## INFO notes, carried and not acted on

The script and transport must stay byte-identical to the approved hashes.

1. **A theoretical F1 residual:** the body fields are nulled on `bodyFile is None`, not on outcome class. The window is unreachable in CPython, and the finalizer would fail closed if it were hit. Optional hardening for a later order.
2. **Deadline wording:** for chunked bodies, `read1` can make several receives, and the header phase is outside the 120 s deadline. This affects wall time only; the caps and the 15/30 s timeouts hold.
3. **The response is not closed explicitly.** It is released when it is garbage-collected. No effect on bytes or hosts.
4. **F6 and F8 are the orchestrator's conditions for A3:**
   - a background run with no tool timeout shorter than the run;
   - output captured to a new gate directory;
   - no interruption;
   - no cache cleanup before A4.

   The application-level byte-accounting limit (first review, F7) is stated in the A5 report.
