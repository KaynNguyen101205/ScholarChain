# Record 030: final local Phase 7A snapshot, gate ledger and proposed commit allowlist

Orchestrator evidence assembly. Not a human acceptance record. Nothing committed or pushed.
Status: **READY FOR HUMAN ACCEPTANCE OF LOCAL PHASE 7A** (local fixture results only; AWS NOT RUN;
no real integrated results; full Phase 7 open).

## 1. Snapshot (immutable reference for acceptance)

- Worktree `/home/namkhanh/ScholarChain-phase07-storage`, branch `phase-07-storage-local`.
- HEAD = baseline `234cc8ccafaa29a6a35791bcc91c0465b687d8df`; no commits on top.
- Code and tests: `snapshot/code-and-tests.sha256` (108 files, 857,680 bytes; manifest SHA-256 prefix `2379e60cdb36dafd`):
  - `build.sbt` `83624495…`;
  - 99 files under `modules/storage/{STORAGE.md,HANDOFFS.md,src/**}` (excluding baseline `.gitkeep`);
  - 8 files under `tests/adversarial/storage/**`.
  - The file set equals every uncommitted non-evidence path in `git status`.
- Evidence: `snapshot/evidence.sha256` (112 files under `docs/agent-runs/phase-07/phase-7a/`, excluding
  `snapshot/` and this record; 48,023,552 bytes; manifest prefix `f325dde27cd0926d`).
- Verify with: `sha256sum -c docs/agent-runs/phase-07/phase-7a/snapshot/code-and-tests.sha256` and
  `… evidence.sha256` from the worktree root.
- Generated, not in scope: `.claude/.last-test-run` (git-ignored; 2026-11-13 09:34:41 from the B2 `check`); every `target/**`.

## 2. Gate ledger (all retained with original status)

| Run | Record | Gate output | Exit | Result |
|---|---|---|---|---|
| Baseline `check` (before any edit) | 002 | `gates/baseline-check/` | 0 | 6,463 tests |
| B1 `storage/Test/compile`, `check` | 008 | `gates/B1/` | 0, 0 | 6,463; storage 0 |
| S1 `storage/test` | 009 | `gates/S1/` | 0 | 120/120 |
| S1 `check` attempt 1 | 009 | `gates/S1/check.out.txt` | **1 (FAILED)** | hadoop H-1 C2; storage 120 passed |
| S1 hadoop diagnostic | 009 | `gates/S1/diag-*` | 0 | 7/7 |
| S1 `check` attempt 2 | 009 | `gates/S1/check-rerun.out.txt` | 0 | 6,583 |
| S2 `storage/test`, replay, `check` | 011 | `gates/S2/`, `replay/` | 0, 0, 0 | 207/207; 6/6; 6,670 — replay report SUPERSEDED by SR1 |
| T1 adversarial, `storage/test`, `check` | 016 | `gates/T1/` | **1, 1, 1 (FAILED by design)** | 112/114; 319/321; 2 defects exposed |
| SR1 `storage/test`, replay, `check` | 017 | `gates/SR1/`, `replay/SR1/` | 0, 0, 0 | 339/339; 6/6; 6,802; replay 188 rows, 0 mismatches |
| T2 adversarial, `storage/test` | 024 | `gates/T2/` | 0, 0 | 122/122; 347/347 |
| T2 mutation diagnostic | 024 | `gates/T2/diag-*` | **1 (intended)** | 4/8 failed by design |
| B2 `scalafmtSbtCheck`, `check` | 027 | `gates/B2/` | 0, 0 | 6,810; storage 347 (now required) |

All runs: worktree root, `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64`. Final current-state gate: B2 `check`.

## 3. Reviews (all retained)

| Review | Record | Verdict |
|---|---|---|
| R1 | 014 | REQUEST_CHANGES (F1-F3 blocking) — superseded by R2 |
| R2 | 019 | APPROVE |
| R3 part 1 | 025 | APPROVE (record 022 corrections R3-1..R3-5) |
| R3 final | 028 | APPROVE (F9 closed; proposal gaps R3-7, R3-8) |

Proposal records: 022 (original, superseded in Part 2), 026 (revision 2), 029 (amendment 3; addresses R3-7
and R3-8; **not itself reviewed**).

## 4. Proposed commit allowlist (for the human; commit only after acceptance)

```text
build.sbt
modules/storage/STORAGE.md
modules/storage/HANDOFFS.md
modules/storage/src/**
tests/adversarial/storage/**
docs/agent-runs/phase-07/phase-7a/**
```

- `docs/agent-runs/**` is human-owned evidence. Including all of it keeps every failed and superseded run,
  but adds about 48 MB, of which about 45 MB are the nine full `check` logs.
- Human choice: commit them, or keep them outside git and rely on `snapshot/evidence.sha256` to pin them.
- Exclude: `.claude/.last-test-run`, `target/**`, `modules/storage/target/**`, and anything outside the
  worktree (including temporary agent copies in the orchestrator scratchpad, records 011, 024, 027).

## 5. Acceptance scope

- Scope: **LOCAL PHASE 7A** only — the storage contracts, fakes, loaders, replay experiment, documentation and
  independent tests at this snapshot, against synthetic fixtures.
- Not in scope:
  - full Phase 7;
  - real Phase 6/8 integration;
  - AWS (NOT RUN);
  - any decision D-1..D-6;
  - the merge with `main`, which has moved (`ba0e1e4` changes `modules/core`; storage must be re-validated at merge).
