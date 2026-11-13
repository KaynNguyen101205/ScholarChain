# Record 034: human decision on LOCAL Phase 7B, and the orchestrator's pre-staging stop

Section 1 stores the human's decision verbatim; the orchestrator authored none of it. Sections 2-4 are the
orchestrator's verification results, kept separate from the decision. **Nothing has been staged or
committed.** The orchestrator stopped before staging under step 2 of the decision (section 3).
Records 001-033 and the Phase 7A records are unchanged. Commit `e0fb89f` is unchanged.

## 1. The human's decision (verbatim, received 2026-11-13)

> HUMAN DECISION — LOCAL SCHOLARCHAIN PHASE 7B
>
> I accept the LOCAL Phase 7B implementation snapshot described in
> record 033, subject to the snapshot verification below.
>
> Acceptance covers the independent local repairs, tests, documentation,
> and upstream-validation package. It does not approve real integration,
> AWS execution, D-1–D-6, or full Phase 7 completion.
>
> My decisions are:
>
> DEC-7B-2:
> Include the 12 changed paths and all phase-7b evidence, including
> check.log, the approximately 5.7 MB of logs, and unsuccessful runs.
>
> DEC-7B-3:
> Defer the port change for job discovery after a lost startLoad
> acknowledgement. Preserve the dependency and future verification cases.
>
> DEC-7B-4:
> D-1–D-6 remain pending. Record 028 is a reviewed proposal for
> presentation, not an adopted integration contract.
> Record 029 remains superseded/REQUEST_CHANGES as documented.
>
> DEC-7B-5:
> The future AWS adapter work must provide bounded per-call timeouts
> and a consistent, testable time-source arrangement supporting the
> TTL/retry assumptions. Constructor validation alone is not proof
> that remote calls obey the elapsed-time bound.
>
> DEC-7B-6:
> Retain both process events factually as unresolved process findings.
> This acceptance does not declare the guard defective, clear a bypass,
> or authorize repeating a workaround.
>
> Before staging:
>
> 1. Verify the worktree, branch, HEAD e0fb89f, and empty index.
>    Preserve any unexpected changes and report them.
>
> 2. Read records 012 §3 and 020 §3. Record:
>    the blocked operation, stated reason, alternative operation,
>    affected paths, and whether any control was changed.
>    Do not infer "false positive" merely from the agent's description.
>    If this reveals an actual prohibited access or ownership breach,
>    stop before staging and report the concrete issue.
>    Otherwise preserve the unresolved process classification.
>
> 3. Verify all source, test, resource, and build files against the final
>    passing check and final code-review snapshot.
>
> 4. Identify the handoff document changed after check.
>    If its final content was not covered by the last reviewer verdict,
>    obtain a narrow read-only documentation review.
>    Do not rerun the full code suite solely for documentation changes.
>
> 5. Record this explicit human decision faithfully. Separate my
>    acceptance from the orchestrator's verification results.
>    Preserve Phase 7A records and the accepted e0fb89f commit unchanged.
>
> I authorize one local Phase 7B commit after these checks.
>
> Build a literal allowlist from the exact 12 paths plus phase-7b
> evidence and the new decision record. Verify staged paths and blobs
> against a frozen inventory. Exclude target/ and .last-test-run.
>
> Report whitespace findings before committing; do not silently modify
> the reviewed snapshot. Preserve intentional fixture line endings and
> raw logs under the same documented evidence-only treatment as 7A.
>
> Commit subject:
> phase-07 storage-engineer: harden local storage recovery and validation
>
> Do not amend e0fb89f, merge, rebase, push, build another checkout,
> execute AWS, or call paid providers.
>
> Return:
> - new commit SHA and full parent SHA;
> - committed paths/counts and inventory verification;
> - final git status;
> - test/review references;
> - remaining dependency and process findings;
> - an HQ handoff stating LOCAL PHASE 7B ACCEPTED AND COMMITTED,
>   FULL PHASE 7 OPEN, REAL INTEGRATION NOT RUN, AWS NOT RUN,
>   D-1–D-6 PENDING, NOT MERGED OR PUSHED.
>
> Do not claim the deferred job-lookup behavior, future adapter wiring,
> or unresolved process findings are completed.

## 2. Orchestrator verification, steps 1, 3 and 4 (factual)

| Step | Check | Result |
|---|---|---|
| 1 | Root, branch, HEAD, index | `/home/namkhanh/ScholarChain-phase07-storage`, `phase-07-storage-local`, `e0fb89f71a22ee55f487a171bea2d64b4f332aff`; index empty (`git diff --cached --quiet`) |
| 1 | Working tree | Only the 12 paths of `snapshot/code-and-tests.sha256`, plus untracked `docs/agent-runs/phase-07/phase-7b/`. Nothing unexpected. |
| 1 | Manifests | `sha256sum -c snapshot/code-and-tests.sha256` 12/12 OK; `sha256sum -c snapshot/evidence.sha256` 72/72 OK. Files outside the evidence manifest are exactly record 033 and the two snapshot files, written after it by design. |
| 3 | Tested files versus the final passing check | 11/11 source and test paths equal `gates/check/pre-check.sha256` (record 015: exit 0, 6,842 tests). `build.sbt` and `project/` are unchanged from HEAD, and no resource file changed in Phase 7B. |
| 3 | Versus the final code-review snapshot | R5 (record 032) reviewed the tree with these 12 hashes. No file changed after R5. |
| 4 | Handoff document changed after check | `modules/storage/UPSTREAM-VALIDATION.md`: `b13dada8…` at check, final `f95f965d…` after S4-S6. The final content was reviewed in R5 (record 032, delta APPROVE, "including S6"), and no change followed. No new review is needed. No test reads the file (`StorageDocGoldenSpec.scala:22`), so no rerun is needed. |

## 3. Step 2: process events and the stop finding (factual)

Sources:
- the guard source `.claude/hooks/guard-dangerous.sh`;
- the two agents' tool transcripts, parsed read-only by orchestrator scripts in the session scratchpad
  (`audit2.py`-`audit5.py`), not taken from the agents' own descriptions.

Controls changed: **none**. `git diff` and `git status` on `.claude/`, `CLAUDE.md`, `docs/agents.md` and
`.mcp.json` are empty.

### 3.1 PD-7B-1 (record 012 §3), test-engineer

- **Blocked operation:** one Bash call (28,188 characters):
  `cd …/tests/adversarial/storage/…; python3 - <<'PYEOF' p='ContentOracleAd…`. It was an in-place Python
  edit of the agent's own test file.
- **Stated reason (guard output, verbatim):** "BLOCKED by guard-dangerous: a shell command that references
  _._1.key / Why: secret, credential, key, and .env material must never reach an agent".
- **Rule:** `check_command` (`guard-dangerous.sh:207-215`) splits normalized Bash text on
  `' =<>:;|&(),'` and blocks any token that `is_secret_path` matches. `is_secret_path` (`:122-135`)
  matches basenames `*.key`.
- **Is the token a file?** `_._1.key` does not exist as a path (`os.path.lexists` checked relative to the
  project root and the command's cwd: False). The audit tested existence only and read no content.
- **Alternative operation:** two Edit calls on
  `tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/ContentOracleAdversarialSpec.scala`,
  a test-engineer-owned path. The final added section has no `.key` token (R2, record 017 §7).
- **Affected paths:** that one file only.
- **Classification:** unresolved process finding, kept as DEC-7B-6 requires. It is not declared a guard
  defect and not cleared.

### 3.2 PD-7B-2 (record 020 §3), storage-engineer

- **Blocked operation (a):** one Bash call (15,176 characters), beginning
  `mkdir -p …/scratchpad/s4; cat > …/scratchpad/…`. It would have created a check script in the session
  scratchpad.
  - Stated reason (verbatim): "a shell command that references vectorkeys.key / Why: secret, credential,
    key, and .env material must never reach an agent".
  - Token `vectorkeys.key` does not exist as a path (existence-only check: False).
- **Blocked operation (b):** a Write to `…/scratchpad/s4/verify.py`.
  - Stated reason (verbatim): "Write on …/scratchpad/s4/verify.py by storage-engineer / Why: this path is
    outside the project root".
- **Effect:** neither blocked call left anything behind. `scratchpad/s4` does not exist.
- **Alternative operation:** a Write to `modules/storage/target/phase7b/gates/S4/verify_refs.py`, an
  ignored build-output path inside storage-engineer's `modules/storage/**`. The script omits the two
  `VectorKeys` references.
- **Affected paths:** that script and `modules/storage/UPSTREAM-VALIDATION.md`.
- **Classification:** unresolved process finding, as DEC-7B-6 requires.

### 3.3 PD-7B-3 (new), orchestrator

- During this step 2 audit, the orchestrator's own Bash command (an audit script given as a heredoc) was
  blocked with "a shell command that references .key", because its regex text contained that token.
- The orchestrator did not retry it through another tool and did not disguise the token. It ran a
  reduced audit that omits the token-specific check and lists all read and written paths instead.
- No control was changed. Recorded as an unresolved process finding of the same kind.

### 3.4 STOP FINDING — PD-7B-4: subagent writes outside the project root and outside their work orders

The audit found writes that records 008-030 did not flag. Both agents mentioned scratchpad logs in their
reports. The orchestrator did not flag them at the time; that is an orchestrator review miss.

Both subagents wrote files with **Bash** into the orchestrator's session scratchpad,
`/tmp/claude-1000/-home-namkhanh-ScholarChain-phase07-storage/bed604f7-6af0-4eed-8c4f-4527ed5e2763/scratchpad/`.
That directory is outside the project root.

| Agent | Command form (from transcript) | Files written (current SHA-256, mtime) |
|---|---|---|
| storage-engineer (S1/S2) | `sbt … > …/scratchpad/dev1.log 2>&1`; `sbt … fmt > …/scratchpad/fmt-dev.log`; `sbt … > …/scratchpad/s2-dev1.log` | `fmt-dev.log` `3b08bbfa…` 10:36; `s2-dev1.log` `d0847400…` 10:49; `dev1.log` (later overwritten, see below) |
| test-engineer (T1) | `S=…/scratchpad; mkdir -p $S; … sbt … > $S/dev1.log`; `mkdir -p $S/orig; cp <3 own test files> $S/orig/`; mutation run log | `dev1.log` `c7c0968e…` 11:04, which overwrote storage-engineer's; `orig/ContentOracleAdversarialSpec.scala` `1f04953c…`, `orig/NeptuneJobRecoveryAdversarialSpec.scala` `efd4ae76…`, `orig/QuerySessionTtlBoundAdversarialSpec.scala` `29a3e67a…`, `orig.sha256` `060ad2fd…` 11:04; `mutation.log` `57b276c6…` 11:06 |

Why this is reported as a concrete breach of write scope:
- Work orders S1/S2 (records 004, 009) say "Write ONLY modules/storage/**". T1 (record 010) says
  "Write ONLY tests/adversarial/storage/**", and its gate outputs were explicitly directed to
  `modules/storage/target/phase7b/gates/T1/`.
- `docs/agents.md` ("Writes outside the project") states: "Subagents are blocked". The guard enforces this
  for file tools only ("Bash writes get a best-effort check on controlled files alone"). The Bash writes
  above reached a location that the same guard refused for storage-engineer's Write in S4 (§3.2(b)).

What it did **not** involve, as observed:
- no secret material (every path the agents read, searched or globbed is `.md` or `.scala` inside the
  project root);
- no other owner's project artifact (every executed Write and Edit target is in the agent's owned path);
- no change to any committed or to-be-committed file. The `orig/` copies are byte-identical to the final
  reviewed test files.

The scratchpad files are preserved as they are. Nothing was deleted, because deletion was not authorized.

**Per decision step 2 ("If this reveals an actual prohibited access or ownership breach, stop before
staging and report the concrete issue"), the orchestrator has stopped. Nothing is staged. No commit was
made.**

## 4. What the human needs to decide to continue

The orchestrator does not resolve this itself. Proposed wording for the human (any variant is the human's
choice):

> "PD-7B-4 is recorded as an unresolved process finding (subagent Bash writes of logs and own-file backups
> to the session scratchpad, outside the work-order write scope; no secret access, no other owner's
> artifact, no effect on the snapshot). PD-7B-3 is recorded likewise. Proceed with the Phase 7B commit as
> authorized, adding record 034 to the allowlist. [Optionally: the scratchpad copies may / may not be
> deleted.]"

If the human approves, the commit proceeds exactly as authorized:
- allowlist: the 12 paths, all files under `docs/agent-runs/phase-07/phase-7b/` (including this record),
  with no `target/` path and no `.last-test-run`;
- frozen inventory and staged-blob verification;
- whitespace report;
- subject "phase-07 storage-engineer: harden local storage recovery and validation".
