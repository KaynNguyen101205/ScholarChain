# Record 680: code-reviewer 5A-CR-EVAL-R2 (order 678): REQUEST_CHANGES

Stored by the orchestrator. The review was read-only and ran no commands.

## Scope

The reviewer stayed in scope:
- no gold directory, pool/, ZIPs or return CSVs;
- one non-recursive glob, `{605,629}-*`, in phase-5a;
- Grep limited to `modules/entity-resolution/src` and `modules/core/src`.

## Findings (owner for all: entity-resolution-engineer)

- **F1 (MEDIUM). EV R7 §9 item 1 is not implemented.**
  - Report.scala:13-15 `HeldOutBanner` is applied unconditionally to markdown and JSON at :219 and :505. Its wording is stale: "first report under a freeze manifest".
  - `Session.Authorization` has no member for an earlier published report. So a report under a new freeze manifest would claim HELD-OUT with no "not held-out" label.
  - EvaluatePathSpec:89 locks this behavior in.
- **F2 (LOW). Some commands print sentences, not codes (EV §5 "Console output").**
  - Runner.scala:853-855, `synthetic --report-dir` refusals.
  - :869, `synthetic-fixture`.
  - :888-892, `check-freeze`.
  - :847, `synthetic` prints the whole SYN report.
  - The text is fixed, so no content leaks.
- **F3 (LOW). Test gaps.**
  - The lock is not shown to be held to the end through one channel. Swapping `log.readAll()` at Runner.scala:575 for `Files.readAllBytes` would release the POSIX lock and no test would fail. A cross-process probe is needed.
  - No test reaches these branches:
    - PRIVATE_DIR_NAME_EXISTS_AT_CREATE;
    - ATTEMPT_LOG_OPEN_FAILED;
    - ATTEMPT_DIR_CREATE_FAILED;
    - PUBLICATION_FILE_SET_DIFFERS;
    - PUBLICATION_REPORT_LOCATION_EXISTS;
    - staging-removal error.
  - The `main` Throwable catch and the uncaught-exception handler are never run.
  - The failed `end` append and the failed `published` append are untested.

## Info items

- **I1.** `IssuedPackageManifest.Schema` (Join.scala:225) is unconfirmed (record 677). It fails safe: a mismatch refuses PACKAGE_ENTRIES_INVALID at E3, before any return file is opened.
- **I2.** The N12 synthetic-tree anchor depends on the caller's `--repo-root` and the marker file. Backstops are the authorization's hash and `idsFirst`. The reviewer suggests stating this residual in the help text.
- **I3.** Two publication edges:
  - Rename(2) silently replaces an empty directory created at the target between the check and the move. This needs a non-tool writer.
  - A partial copy leaves the staging directory behind. That is safe, and E8 catches it.
- **I4.** The file counts were 18 main and 8 test, not 17 and 9. The orchestrator recounted and corrected record 677. Order 678 carries the old count, but its hash list in 677 is unchanged.

## Verified as met

- §5 three-part path checks; one NOFOLLOW read-write FileChannel; tryLock held until `finally log.close()`.
- Torn-tail and orphan rules; reservation.
- Events and failed-append handling.
- Hash before any parse, with the `opened` event before the comparison.
- Console and exit codes for evaluate and synthetic-files.
- Publication, except F1.
- Items 15 and 16.
- Owner assumptions (a)–(e): compatible with EV.
- Closure: findings 605/3 and 605/8 are now closed. 629 N1–N14 are closed in code or text. N13's schema value stays unconfirmed (I1).

## Next

entity-resolution-engineer runner R3 (order 681), then code-reviewer re-review. test-engineer's black-box rerun (679) continues.
