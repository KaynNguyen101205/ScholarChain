# Record 658: code-reviewer 5A-CR-EV-R6: REQUEST_CHANGES on LOW items (order 657)

Stored by the orchestrator. EV R6: 4f2f9966…, matched hunk by hunk against `656-ev-r5-r6.diff`.

## Review 653 findings

- A: CLOSED for its stated cause.
- B and C: CLOSED.
- D: CLOSED as a procedural control.
- I1, I2 (subject to finding 1 below) and I3: CLOSED.

**Lock-ordering deviation:** ACCEPTED (locations, then lock, then contents, the only order that closes I2). Pre-reservation refusals stay console-only.

**E1–E8:** consistent, retries possible, no label, ID or content in tracked or console text, except where findings 1–3 apply.

## Findings (owner entity-resolution-engineer; the reviewer supplied exact wording)

1. **LOW.** The single lock can be silently released mid-attempt if the log is read through another channel or stream that is then closed (JDK `FileLock` documentation; POSIX record locks). Wording: open `attempts.jsonl` once, on one `FileChannel`; take the lock on it; make every read and append of the log through that channel; never open or close another channel or stream on the log during the attempt.
2. **LOW.** Part 2 opens or creates `attempts.jsonl` before part 3 checks that it is a regular file, so a symlink or FIFO could make the tool create or lock a file outside the private directory (introduced in R6). Wording: before opening, check without following links that `attempts.jsonl` is absent or a regular file, else refuse on the console; open with `NOFOLLOW_LINKS`. Also state what happens when `createDirectory` of the private directory finds the name already exists.
3. **LOW.** A failed partial append that does not end the attempt, followed by two or more appends, recreates finding A (an unrecorded unparseable line outside the trailing run), so every retry is refused. Wording: a failed append is a technical failure that ends the attempt at once: no further append, print an error code, exit. The partial line stays trailing for the next reservation to record, and the attempt is listed as interrupted.
4. **LOW.** No "not held-out" label for a report under a new freeze manifest after a published result. Wording for §9 item 1:
   - "The held-out result on these 200 pairs is the first report published under any freeze manifest."
   - A later report under a new freeze manifest is labeled "not held-out (report under freeze manifest `<SHA-256>`, published after the held-out result under freeze manifest `<SHA-256>`)". It never replaces or averages with the held-out result, and carries item 3's label when a policy changed.
   - A new freeze manifest made before any report was published does not change which report is held-out.
   - Matching edits: line 191 ("on these 200 pairs, under any freeze manifest"), and E1 records any earlier published report on the 200.

**Wording note:** line 179's reason "has not yet established that it may write there" is slightly inaccurate now.

**Next:** ER R7 with the supplied wording (order 659), then a narrow re-check.
