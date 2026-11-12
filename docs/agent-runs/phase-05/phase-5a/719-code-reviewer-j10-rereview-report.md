# Record 719: code-reviewer 5A-CR-J10-2 (order 718): APPROVE (review 711 closed)

Stored by the orchestrator. The review was read-only. The reviewer read the j10-wo712 logs: mutation logs 03 and 04, hash files 00 and 05, and check log 07.

## Closure

- **F1 closed.**
  - Every listed outcome and every in-run code has a test that bites.
  - Both required mutations are caught.
  - The `reads` seam cannot change production behavior: the only main-code call passes the default, Production.
  - The duplicate test asserts innerReason and the key.
- **F2 closed.** RUN_DIRECTORY_CREATE_FAILED is mapped and tested. QUEUE_WRITE_FAILED's partial states are documented and tested at three points.
- **F3 closed.** The `openQueue` checks match JOBS.md step by step. The counts-consistency check is correct.
- **F4 and F5 closed.**
- **The record 713 race fix is correct.** With a Process, the supervisor calls `waitFor(nanos)`. The handle-only path is unchanged, waits remain bounded, and the deterministic test bites.
- **No regression** against review 711.

## Findings (LOW, owner hadoop-engineer, none blocking)

1. **Item decisionRunId.**
   - The queue writer does not compare each decision line's `provenance.runId` with the bound decision run's ID.
   - Failure input: a run whose Dc names R2 and whose lines name R1. The gate binds it as R2, and the queue run SUCCEEDS. Its own `openQueue` then refuses the output.
   - Fix: refuse before the run directory exists.
2. **JOBS.md:1805 wording.** It says only INTEGRITY reasons set failureReason, but RUN_DIRECTORY_CREATE_FAILED also sets it. QUEUE_WRITE_FAILED leaves failureReason None, so its result line reads "code=none".
3. **JOBS.md:1818 overstates coverage.** These `openQueue` checks have no refusal test:
   - the `files` shape;
   - the listed path;
   - the items file's size, SHA-256, final LF and decoding;
   - an item naming another queue run.

## Orchestrator disposition

Order 720 to hadoop-engineer covers all three.

- **Finding 1.** The new refusal is a hadoop-local operational stop in the queue-run contract (records 701 and 709: such stops reject only inputs a valid J10 run cannot produce). No ER consult is needed. Code-reviewer re-checks.
- **Finding 2.** Set failureReason to QUEUE_WRITE_FAILED as well, and correct the text.
