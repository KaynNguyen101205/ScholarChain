# Record 035 — Errata from code review P13-CR6 (records 025, 029–034); allowlist v2

- Date: 2026-11-16. Author: orchestrator.
- **Review.** P13-CR6 (read-only, `code-reviewer`) returned **REQUEST_CHANGES**. It found one Medium and four Low misstatements, all in documents only. The reviewer verified every number, exit code and verdict in record 033 §2 against the raw logs.
- **Method.** Earlier records are left byte-unchanged, because they are pinned in `commit-allowlist-proposed.sha256`. This record corrects them.
- **Scope.** The v5 bytes (`93db41d65d310914f4f4f0dbcc50cc3ded57abee73344c80ff3a19afc63e2ae8`) are not affected and not changed. L1–L3 and the CR5 wording items stay open. Nothing here accepts, authorizes, stages or commits.

## Corrections

### F1 (Medium): record 033 §1, "Reviewed runners, reconstructed"

- **Wrong.** No code review ever covered the replay or smoke runner bytes. CR1–CR5 reviewed `scripts/**` and `tests/scripts/**` only.
- **Correct statement.** These are **recorded orchestrator runners whose bytes were never code-reviewed.** The procedure they implement is recorded in records 015 §1, 022 §3, 024 §2 and 026 header, and was used for the v2, v3 and v4 replays.
  - `runners-b/p13-replay-v2.sh` (`e57918af…`), `p13-replay.sh` (`293a4108…`) and `p10-fixture-smoke.sh` (`cfba635d…`) are byte-identical to the runners used in those replays: their hashes match the recorded values.
  - "Existing reviewed procedure" in the human order is read as this recorded and previously used procedure. Whether it counts as "reviewed" is the owner's judgement, not a review fact.
- **Reconstruction helpers** (CR6 S5), all in `runners-b/` beside the runners:
  - `smoke-edit.py`: the run-1 to run-2 smoke fix;
  - `v2-edit.py`: the record 022 §3 change;
  - `exp-cmd.sh`: the record 008 §2 fixture commands;
  - `p13-replay.sh`: the v1 runner, from which v2 is derived.
  All four were extracted verbatim from this session's transcript.
- **The abandoned first attempt** (CR6 S6):
  - `runners/` holds `p10-fixture-smoke.sh` = the defective run-1 version `82dea865…`, and `p13-replay.sh` and `p13-replay-v2.sh`, both equal to v1 `293a4108…`.
  - `fixtures/` exists and is **empty**, which is why `EVIDENCE-SHA256SUMS` has no entry for it.
  - Neither directory was used.

### F2 (Low): D-30 scope (records 033 §4 and 034 §3)

- `scripts/deploy.sh:140` (`ROOT_DIR=$SC_ROOT/infra/terraform/environments/$ENVN`) and `:146` (the escape check against `environments/`) hard-code the same layout as `plan.sh` and `check.sh`.
- **D-30 covers `plan.sh`, `check.sh` and `deploy.sh`.** Changing the P13 interface would touch an operator script that has never run (HD-1), and that change would need its own review.

### F3 (Low): unqualified "no Terraform configuration" claims

- Record 032 §5 ("there is no Terraform configuration (D-05)") and record 025 D-05 ("UNPUBLISHED (Phase 12 has a design only …)") are **superseded by record 033 §4**.
- **Correct statement.** The isolated P13 baseline `234cc8c` has no `infra/terraform/environments/<env>` root. P12 has Terraform at `e5dfa8458ea9fe54e6eecd14130eadbb9590390b` (local branch `phase-12-terraform-local`; root `infra/terraform/*.tf`; LOCAL_PREVIEW examples; not applied). The layout mismatch with P13 is D-30.
- Nothing claims Terraform is absent project-wide.

### F4 (Low): the L2 row omits one CR5 branch (record 032 §4, row L2)

- Add `scripts/lib/binding_package.py:213-214`, `CLASSPATH_NOT_UTF8` (non-UTF-8 classpath line). CR5 L2 named it ("CR/control/non-UTF-8 classpath").
- `tests/scripts/cases/binding_cases.sh` contains `CLASSPATH_NOT_UTF8` 0 times, so it is untested. L2 stays open and Low.
- CR6 verified all other L1–L3 line numbers as correct.

### F5 (Low): allowlist vs the 60-file `v4-snapshot/` statements

- Records 029 §2, 030 §2, 031 §1 and 034 §1 describe a 60-file `v4-snapshot/` that verifies with `sha256sum -c ../candidate-manifest-v4.sha256`. The required allowlist commits only 4 of those files.
- **If the owner does not add the 56 optional files:**
  - those 56 files **stay untracked in the worktree.** No cleanup is authorized; deleting them would need a separate human instruction.
  - record 034 §6 "everything else in the worktree (none present)" is then **false**. Correct reading: the untracked remainder would be exactly those 56 `v4-snapshot/` files, plus any later uncommitted evidence.
  - from the commit alone, the "60/60" checks in 029, 030 and 031 must be reproduced with this procedure instead of a single directory check:
    1. take the 56 unchanged v4 paths from the committed v5 files;
    2. take the 4 changed paths from `v4-snapshot/`;
    3. assemble them in a scratch directory and run `sha256sum -c candidate-manifest-v4.sha256`.
- **If the owner adds them:** every statement holds as written.

## Suggestions applied as clarifications

- **S1:** record 033 §2, archive step. The archive script's own verdict line was `VERDICT=INCOMPLETE` (one required item `plan-summary` missing, exit 3). `--verify` returned exit 0.
- **S2:** record 034 §4. `bindings.sourceCommit` is a single 40-hex value (the reviewed P13 commit). A future publication binding would carry the P7 and P12 revisions as **separate** binding keys, not inside `sourceCommit`.
- **S3:** the `zone_prefix` rule in P13 is slightly **stricter** than P7's: `binding_package.py:323` refuses `..` inside a segment, which P7 `PathRules` allows. The empty-prefix behaviour is identical. This does not affect A or B.
- **S4:** in records 031 §3 and 034 §3, "`--help` L103–105 / L107" are **help-output line numbers**. In the file they are `scripts/package-binding.sh:112-114` and `:116`.

## Allowlist v2

- `commit-allowlist-proposed.sha256` (v1, `eac7df5c…fe4b5`) is kept unchanged.
- **`commit-allowlist-proposed-v2.sha256`** = v1's 120 entries plus record 034, this record 035, `commit-allowlist-proposed.sha256` and `commit-allowlist-optional-v4-snapshot-redundant.sha256`. That makes 124 entries.
- Only the v2 file cannot list itself; its hash is reported in the review request and the handoff.
- The optional set (56 files) is unchanged and remains the owner's choice, with the consequences in F5.
