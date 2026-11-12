# Record 662: code-reviewer 5A-CR-EV-R7: APPROVE (order 661)

Stored by the orchestrator. EV R7: **eb29e689b9a6eac9a6b2c0ae9cbaf7f6b49fc7176a0771e67f51b641c9fd8ab4**. Every hunk of `660-ev-r6-r7.diff` matches the file.

**Review 658 findings 1–4 and the wording note: all CLOSED.**
- **One channel:** opened once with NOFOLLOW; the lock is taken on it; every read and append goes through it; the type check uses `readAttributes`, which opens no channel.
- **Log type and directory:** the no-follow type check comes before the open; an existing name at `createDirectory` refuses on the console.
- **Failed append:** ends the attempt at once, and the log stays tolerable (at most one trailing torn line, recorded by the next reservation).
- **§9:** held-out = the first report published under any freeze manifest, with the "not held-out" label for later reports.

**No new contradiction:** retries stay possible, failed appends are recoverable, and the §9 rule is unambiguous.

**INFO (optional, owner entity-resolution-engineer):**
- I1: a dangling link at the private-directory name refuses until a human removes it.
- I2: concurrent authorizations under different freeze manifests; suggest an E8 closing check.
- I3: a FIFO swapped in between the type check and the open; re-check the type after opening.
- I4: other `createDirectory` failures map to error codes through the handler.

**Status:** EV is final DRAFT bytes eb29e689… for the acceptance package (accepted third, after LA and MS). The runner code revision (order 643) is now specified against this text.
