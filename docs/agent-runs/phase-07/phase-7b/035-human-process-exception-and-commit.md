# Record 035: human decision on the Phase 7B process exception and commit, and commit verification

- Section 1 is the human's decision, verbatim. The orchestrator authored none of it.
- Sections 2-4 are the orchestrator's factual records.
- Records 001-034 are unchanged. Record 034's SHA-256 before this record was written:
  `0faa3cdf7dd7319bdf7b5aecf55d7409753fcdc7df01085deb0759f9f45db513`.

## 1. The human's decision (verbatim, received 2026-11-13)

> HUMAN DECISION — PHASE 7B PROCESS EXCEPTION AND COMMIT
>
> I authorize proceeding with the previously scoped local Phase 7B
> commit, with the following explicit disposition.
>
> PD-7B-4:
> Record this as a CONFIRMED work-order write-scope violation:
> subagent Bash writes placed logs and copies of owned test files
> outside the project root.
>
> I grant a one-time retrospective exception for accepting and committing
> the reviewed Phase 7B snapshot despite this recorded process violation.
>
> The reported transcript audit found no evidence of secret access or
> writes to another owner's project artifacts. Snapshot hash verification
> found no change to the tested and reviewed files.
>
> This exception does not close the process finding, declare the guard
> correct or defective, change ownership rules, or authorize future
> out-of-scope writes.
>
> PD-7B-3:
> Preserve the blocked audit attempt and identify the omitted check.
> Do not report that omitted check as performed or passed.
>
> PD-7B-1 and PD-7B-2:
> Preserve their factual records and existing unresolved dispositions.
> Do not relabel them as cleared false positives.
>
> Keep the scratchpad files unchanged. No deletion is authorized, and
> do not import the scratchpad contents into the commit merely to
> archive this finding. Retain their recorded hashes.
>
> Continue the commit procedure:
>
> 1. Append this decision in the next available evidence record.
>    Preserve record 034 and all earlier records unchanged.
>
> 2. Extend the literal allowlist with record 034 and the new decision
>    record, alongside the previously authorized 12 paths and Phase 7B
>    evidence, including the full logs.
>
> 3. Freeze the updated exact inventory and verify staged paths and blob
>    hashes. Exclude target/, scratchpad files, and .last-test-run.
>
> 4. Reuse the passing check and final review after confirming the tested
>    files still match. No additional code test or review run is needed
>    solely for these evidence records.
>
> 5. Apply the previously documented evidence-only whitespace disposition.
>    Stop for any new unexpected source or document finding rather than
>    silently changing the reviewed snapshot.
>
> 6. Commit locally with subject:
>    phase-07 storage-engineer: harden local storage recovery and validation
>
> Return the commit SHA, parent, committed scope, inventory verification,
> final git status, and HQ handoff.
>
> State explicitly that the local snapshot was accepted with the recorded
> one-time process exception; the process findings remain tracked.
>
> Full Phase 7 remains OPEN. D-1–D-6 remain PENDING.
> Do not merge, rebase, push, execute AWS, modify controls, or touch/build
> another checkout.

## 2. Process findings as tracked after this decision (orchestrator record)

| ID | Status | Facts |
|---|---|---|
| PD-7B-1 | **Unresolved**; not relabeled as cleared | record 012 §3; record 034 §3.1 |
| PD-7B-2 | **Unresolved**; not relabeled as cleared | record 020 §3; record 034 §3.2 |
| PD-7B-3 | **Unresolved** | below |
| PD-7B-4 | **CONFIRMED work-order write-scope violation**, open; covered for this commit only by the human's one-time retrospective exception | record 034 §3.4 |

### PD-7B-3: the blocked audit attempt and the omitted checks

- **Blocked attempt:** a Bash command that would have written `scratchpad/audit.py` through a heredoc and
  run it. Guard output: "a shell command that references .key". The heredoc never ran, and
  `scratchpad/audit.py` does not exist.
- **The blocked script would have performed two checks. Neither was performed. They are not reported
  as performed or passed:**
  - **(a)** For each guard-blocked Bash command of both agents, extraction of **every** token ending in
    the blocked key-file suffix, and a flag for whether the command wrote through a heredoc or redirect.
    - Performed instead (audit3): an existence check only for the **single** token each guard message
      named (`_._1.key`, `vectorkeys.key`). Both returned false.
    - Other such tokens in those commands, if any, were not enumerated.
  - **(b)** For every Read, Grep and Glob call of both agents, a pattern filter for secret-like paths:
    env files, the blocked key-file suffix, pem files, `credentials`, `secrets`.
    - Performed instead (audit2): a census of path extensions for the same calls (`.md` and `.scala`
      only), plus a list of paths outside the project root (none).
    - The census is not the same check. It is reported only as what it is.
- **Scope limit of all four audits (audit2-audit5), affecting record 034 §3.4:**
  - They covered the agents' **file-tool** calls (Read, Grep, Glob, Write, Edit) and pattern-matched
    write targets in Bash commands.
  - They did **not** enumerate files **read inside Bash commands** (for example `sed`, `grep` or `cat`
    on a path).
  - Record 034's statement that "every path the agents read, searched or globbed is `.md` or `.scala`"
    therefore applies to file-tool calls only.
  - For Bash, the only control evidence is that the guard blocks any Bash text containing a secret-path
    token. That is a guard property, not something the audit verified.

### Scratchpad files: kept unchanged, not imported

- The scratchpad files are not in the allowlist and not in the commit.
- Their hashes stay as recorded in record 034 §3.4: `dev1.log`, `fmt-dev.log`, `s2-dev1.log`,
  `mutation.log`, `orig/*` and `orig.sha256`.
- The orchestrator's own audit scripts `audit2.py`-`audit5.py` are also left in the scratchpad and not
  committed.

## 3. Commit verification (factual, recorded before committing)

**Pre-staging re-checks:**
- HEAD `e0fb89f71a22ee55f487a171bea2d64b4f332aff`; index empty.
- Record 034 is unchanged (`0faa3cdf…`).
- `sha256sum -c snapshot/code-and-tests.sha256`: 12/12 OK.
- The 11 tested source and test paths equal `gates/check/pre-check.sha256` (record 015: `check` exit 0,
  6,842 tests).
- `build.sbt` and `project/` are unchanged.
- The final review is reused: R5, record 032, delta APPROVE, and no reviewed file has changed since. No
  code test or review was rerun, as the decision directs.

**Literal allowlist and frozen inventory (89 paths):**
- The 12 paths of `snapshot/code-and-tests.sha256`.
- All 77 files under `docs/agent-runs/phase-07/phase-7b/`: records 001-035, `gates/**` (full logs,
  including the runs that exited 1) and `snapshot/**`.
- Excluded: no path under `target/`, no scratchpad file, and not `.last-test-run`.
- The inventory was frozen with `sha256sum` before staging and kept in the orchestrator's session
  scratchpad. It is not committed.

**Staging and verification:**
- Staged with `GIT_LITERAL_PATHSPECS=1 git add --pathspec-from-file=<allowlist>`, never `git add .`
  or `-A`.
- The set of staged paths equals the allowlist exactly: 89 paths, 81 added and 8 modified.
- The SHA-256 of every staged blob (`git cat-file blob :<path>`) equals the frozen inventory: 0 mismatches.
- This record was then restaged once, after this section was added. Its final blob is the one in the
  commit, and every other path is unchanged from the frozen inventory.

**Whitespace (`git diff --cached --check`, exit 2), under the evidence-only disposition used in Phase 7A
(record 031 §3):**
- `gates/check/check.log`: 3,605 trailing-whitespace lines. This is raw sbt output, kept verbatim, and
  has the same count as each Phase 7A full-check log.
- `gates/review/phase7b-tracked.diff`: 16 lines. Each is a blank context line in diff format (a single
  space), which is diff-format evidence.
- The 12 source, test and doc paths have no finding (`git diff --cached --check -- modules tests` exit 0).
- The numbered records have no finding.
- No golden CSV changed in Phase 7B, so the intentional CRLF fixture line endings are untouched.
- Nothing was edited to remove a finding.

**Commit:**
- Subject: "phase-07 storage-engineer: harden local storage recovery and validation".
- Parent: `e0fb89f71a22ee55f487a171bea2d64b4f332aff`. The parent is not amended.
- No merge, rebase or push.
