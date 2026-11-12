# Record 689: code-reviewer 5A-CR-EVAL-R3 (order 688): APPROVE

Stored by the orchestrator.

## Scope

- The review was read-only: named files only, a non-recursive glob `68[0-7]-*`, and Grep limited to `modules/entity-resolution/{src,policy}`.
- The reviewer cannot hash files. The orchestrator confirmed after the review that the bytes on disk are the 687 set: `sha256sum -c 687-runner-r3-files.sha256` gives 27 OK, and the jar is 6b6b5df7….

## Closure (all verified by file:line)

- **F1 closed.**
  - The labels match EV §9 items 1 and 3 word for word.
  - The label is fixed at E2 by a pure function, and is in md and JSON.
  - The same-freeze refusal comes at E2, before any run verification or label read. A test asserts that no file is hashed.
  - Synthetic mode keeps its banner.
- **F2 closed.** The new codes are fixed tokens and fit EV §5.
- **F3 closed.**
  - The lock-probe logic is sound. A second open/close of the log would drop the fcntl lock, and the probe would print GRANTED.
  - Every listed branch has a test.
  - The main catch and the uncaught handler are tested.
- **I2, I3 done. R7-F1 closed.**
  - All run checks are at E2.
  - E3 keeps package, join, coverage and report-location.
  - A missing J11 at E2 is consistent with EV §1.3 and §11 E2.
- **No regression** against the verified-met list of 680.

## Info items (none blocks)

- **I-a (ER, optional).** Pre-recording a staging name means a foreign file created at that name by a non-tool writer would be deleted. Optional fix: drop the name from the list on FileAlreadyExistsException.
- **I-b (orchestrator).** Record 687's "refuses at E2 if either is missing" was imprecise. Corrected in 687.
- **I-c.** On success, `synthetic-fixture` prints its SYN path JSON. The black-box suite depends on this interface.
- **I-d.** No test shows that `main` installs the handler first. By reading, it is the first statement.
- **I-e.** The banner wording repeats itself. Cosmetic.
- **I1.** The issued-manifest schema constant still awaits the human.

## Orchestrator duty at E1

Fill both authorization members. Set `labelsSeenDuringTuning` true whenever a policy changed after labels were seen.

## Status

The evaluation runner R3 (jar 6b6b5df7…) is accepted for the evaluation command, pending I1.
