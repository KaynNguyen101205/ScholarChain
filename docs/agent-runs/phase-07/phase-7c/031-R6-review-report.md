# Record 031: R6 code-reviewer documentation-only refresh (read-only)

Received 2026-11-14.
- The reviewer used only Read and did not recompute hashes.
- It relied on record 030 §2: every code and test file is byte-identical to the snapshot reviewed in
  R5.

**VERDICT: APPROVE.** No findings.

## Findings resolved

**R5-2: RESOLVED** (`STORAGE.md:1789-1796`).
- The section lists the public, unguarded single-stage writes. This matches `GuardedRun.scala:45-57,
  73-86` and `CrossStore.scala:16-19`.
- It states the `private[storage]` package-qualifier exposure. This matches `CrossStore.scala:118,
  125`.
- It states that `execute` is a usage rule.
- The cross-store sentence at `:1884-1886` is accurate.

**R5-3: RESOLVED** (`STORAGE.md:1798-1810`).
- "Stable, configuration-derived" is removed.
- The graph-target ID is described as caller-supplied and not derived. This matches
  `GuardedRun.scala:36-40`.
- The section states the configuration obligation and the disjoint-lock consequence.
- It describes the reference-identity binding. This matches `GuardedRun.scala:327-352`.

**R5-4: RESOLVED** (`STORAGE.md:1850-1859`). The section states an operator procedure, run only with
no live invocation:
1. LOADING→FAILED (`RunLedger.scala:33`).
2. FAILED→ABANDONED (`:35`), or a retry through `execute`. The retry runs the FAILED branch
   (`GuardedRun.scala:558-581`), then `publish` moves FAILED to LOADING (`CrossStore.scala:166-171`).
3. ABANDONED cleanup (`GuardedRun.scala:532-534, 451-458`).

## No other substantive change

- Lines `1580-1887` were compared line by line with the reviewer's R5 reading. The only changes are
  the listed paragraphs, the deleted phrase, one reflow and the cross-store sentence.
- Lines `1-1579` were accepted from the scope statement and numstat in record 030, and were not
  reread. The numstat is consistent: 114 added and 10 deleted cumulatively, against 85 and 10 at R5.

## Carried forward

R5-1 (Low): the stale "NOT wired" scaladoc at `PreWriteGuard.scala:157-158`. It needs a follow-up
authorization.

## Orchestrator note

- The snapshot is settled.
- The pre-check freeze `gates/check-7c3/pre-check.sha256` equals `gates/S6/s6-files.sha256`.
- `build.sbt` and `project/` are unchanged.
- The final JDK 17 `check` was started on this snapshot.
