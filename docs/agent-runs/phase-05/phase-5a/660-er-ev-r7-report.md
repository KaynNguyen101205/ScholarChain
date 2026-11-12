# Record 660: entity-resolution-engineer 5A-ER-EV-R7: review 658 findings 1–4 (order 659)

Stored by the orchestrator.

**Orchestrator verification (observed):**
- EV 4f2f9966… → **eb29e689b9a6eac9a6b2c0ae9cbaf7f6b49fc7176a0771e67f51b641c9fd8ab4** (462 lines), bom 0.
- The Status and acceptance-procedure rows are byte-identical to R6 (compared against the R6 snapshot).
- Diff: `660-ev-r6-r7.diff` (38 changed lines).

## Owner's changes

1. **One channel.** `attempts.jsonl` is opened once as a read-write `FileChannel` with NOFOLLOW_LINKS, and the lock is taken on it. Every read and append goes through that channel, and no other channel or stream on the log is opened. APPEND is avoided (Java does not allow it with READ); appends write at the channel's end of file.
2. **Log type and directory.** Before opening, a no-follow check that the log is absent or a regular file; a failed open refuses on the console. An existing name at `createDirectory` of the private directory **refuses** (the location rules were applied to an absent directory); a retry then sees it present.
3. **Failed append.** It ends the attempt at once: no further append (not even `end`), an error code, exit. The partial line stays trailing for the next reservation to record, and the attempt is listed as interrupted, or as an empty orphan.
4. **§9 item 1.** The held-out result on the 200 pairs is the first report published under **any** freeze manifest. Later reports under a new freeze manifest are labeled "not held-out (report under freeze manifest `<SHA-256>`, published after the held-out result under freeze manifest `<SHA-256>`)", never replace or average with it, and carry item 3's label when a policy changed. The publication residual and E1 are aligned.
5. **Wording fix** at item 5, plus an R7 change log.

## Owner risks

- A FIFO or link appearing between the type check and the open is only partly handled: NOFOLLOW refuses a link, and the rest falls under "writes by other programs are outside this design".
- The runner code must follow R7 (order 643 updated).

**Next:** narrow re-check (order 661).
