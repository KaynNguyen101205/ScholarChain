# Record 649: entity-resolution-engineer 5A-ER-EV-R5: EV text fixes for review 644 (order 645)

Stored by the orchestrator.

**Orchestrator verification (observed):** EV d3a2ac84… → **aa07535787ef205d13b884bccb0b61090c5daae08abb8494ffa59f9bfb1630f0**, bom 0. A byte diff R4 → R5 is kept in the scratchpad snapshot (`policy-snap/ev-r4-r5.diff`, 74 changed lines). The Status and Acceptance procedure rows are unchanged; the Revision row names R5.

## Owner's changes

1. **Event fields.** Every event (`reserved`, `opened`, `end`, plus a new `published`) carries the attempt number, UTC time, authorization sha256 and freeze sha256. Retries under the same authorization pass.
2. **Torn tail.** Under an exclusive `FileChannel.lock`, the reservation appends a line ending first. Its `reserved` event records the line numbers of unparseable lines. Recorded torn lines, and trailing unparseable lines, are tolerated, so retries are never blocked.
3. **Orphans.** Only empty orphan `attempt-NNN` directories are tolerated, checked by listing. Residual: an empty orphan cannot be tied to an authorization, so at E1 the orchestrator records a listing showing a new private directory absent or empty.
4. **Return-file hash.** A new §1.2/E4 refusal: the observed return-file sha256 must equal the authorized one. It is checked after hashing and before any field is parsed, and labels-read stays false.
5. **Console output.** "Console" means stdout and stderr; on every path it shows codes and counts only, with exceptions mapped to error codes. Residual: output printed by the JVM runtime itself.
6. **Publication.** Reports are written to `attempt-NNN/report/`, staged with hash checks, then published by one atomic rename to a report location named in the authorization, only when the attempt COMPLETES. §9.1's immutable report is the first published one. E3 refuses only if a published report exists. The report location must be outside the private directory, the return-file directories and the gold root.
7. **Order.** The `end` event is appended, then the reports are written from the log as read back (so they include the current attempt), then publication.
8. **INFO items.** N9 wording fixed; an interrupted attempt counts as labels-read if any `opened` event exists for it.

## New duties for the human or orchestrator

- The authorization names a report location.
- At E1, the orchestrator records a listing showing the private directory absent or empty.

## Owner risks

- New runner obligations for order 643: the `published` event, the lock, torn-tail termination, the line-number list, the empty-orphan listing, publication, and top-level exception mapping.
- Stated residuals:
  - leftover staging directories and unpublished reports are not deleted by the tool;
  - a rename followed by an interruption before the `published` event leaves a published report with no event;
  - JVM-printed output.

**Next:** a narrow code-reviewer re-check of EV R5 (order 650), with the R4 → R5 diff available.
