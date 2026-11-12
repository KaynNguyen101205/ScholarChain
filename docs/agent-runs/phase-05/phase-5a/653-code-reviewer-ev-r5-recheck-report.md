# Record 653: code-reviewer 5A-CR-EV-R5: REQUEST_CHANGES on LOW items (order 650)

Stored by the orchestrator. EV R5: aa075357… The reviewer matched the file to the R5 side of `649-ev-r4-r5.diff` hunk for hunk; every hunk is in the R5 change log; the Status and acceptance rows are untouched.

## Status of review 644 findings

All nine are CLOSED:
- 1 (all events carry both hashes);
- 2 (single writer);
- 3, 4, 5;
- 6 (as a design);
- 7, 8, 9.

## New findings (owner entity-resolution-engineer, policy text)

- **A, LOW.** With concurrent processes, a torn line merged with another process's append yields an unparseable complete line that is neither recorded nor trailing. Every later retry is then refused, which contradicts record 609 §4.
- **B, LOW.** E3 refuses only if a *published* report exists, while publication step 5 refuses if the location exists at all. A pre-created or ancestor report location therefore passes E3, labels are read, and publication fails on every retry. The path checks also do not refuse a report location that *contains* the private, return or gold directories.
- **C, LOW.** The staging directory is not created fresh (attempt numbers restart per authorization), so another attempt's files could be published. Leftover staging directories in the working tree hold label-derived numbers, against EV:14, and could be picked up by `git add`.
- **D, LOW.** "Refused after publication" holds only within one report location. A second authorization under the same freeze, with a different location, can publish a second report.

## INFO

- **I1.** The publishing attempt's own "published" value at step 3 is undefined.
- **I2.** Reading the log before listing directories can produce a spurious orphan refusal.
- **I3.** "Every exception" should be every Throwable on every thread (an uncaught-exception handler).

## Orchestrator direction for R6 (order 654)

Remove concurrency rather than patch races:
- one attempt at a time per private directory, with an exclusive lock held for the whole attempt;
- a second process refuses before reserving, with a code on the console;
- this removes A and I2.

Then fix B, C, D, I1 and I3 directly.
