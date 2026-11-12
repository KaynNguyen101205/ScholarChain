# Record 205: orchestrator probe 4 — completion-file FIFO, bounded failure in isolated subprocesses (human order 198 §1)

Orchestrator record. Evidence in `205-jdk-probe-4/` (`CompletionCheck.java` sha256 `bae8f32d70c5517840f355cd3e172f9a57cec7727c0cb79bc8d732ff69ba1298`; `output4.txt` sha256 `aaed25598794ad51002cac2e1e61f78cc149fec4ac25b25bb78a16235ee4f3d2`). Scratch run directories only; no repository data touched.

**Platform:** OpenJDK 17.0.20.1 (2026-08-18), kernel 6.18.33.2-microsoft-standard-WSL2, ext2/ext3-family file system (scratchpad).

**Setup:** `runA/decision-run-completion.json` a regular file (22 bytes); `runB/decision-run-completion.json` a FIFO (`mkfifo`, no writer). Each case in its own JVM under `timeout 15`.

| Case | Mechanism | Result (observed) |
|---|---|---|
| runA, checked | attribute read relative to the run-directory `SecureDirectoryStream` with `NOFOLLOW_LINKS` before any open; regular file with non-null fileKey → open no-follow → second read → read | exit 0, `ACCEPT read 22 bytes fileKey=(dev=830,ino=7150677)` |
| runB, checked | same rule | exit 0 in ~1.1 s wall, `REJECT before open (regular=false other=true)` — never opened |
| runB, naive | `Files.readAllBytes(run/…completion.json)` (an implementation without the rule) | blocked; killed by the timeout: exit 124 after 17.0 s wall (15 s timeout plus JVM start) |

**What this shows:** on this platform, the read-before-open rule turns a FIFO at the completion path into a prompt rejection (no blocking read), and an implementation that reads by path without the rule blocks indefinitely (bounded here only by the external timeout).

**Remaining limitation (precise):** the check is a separate attribute read before the open; a concurrent replacement of the regular completion file by a FIFO between that read and the open can still make the open block (time-of-check/time-of-use; outside the policy's supported-input rule). Not demonstrated on other JDKs, kernels or file systems (fail closed elsewhere only where the attribute read reports a non-regular file). A blocked open cannot be interrupted from Java; only an external bound (process timeout) limits it.

Feeds work order 204 item 3 (entity-resolution-engineer cites this record as "orchestrator probe 4").
