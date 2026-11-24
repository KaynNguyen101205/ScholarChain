# Record 012 — WO-P13-T1R2 report (test-engineer), condensed by the orchestrator

- Date: 2026-11-14. Report author: `test-engineer`. Stored by the orchestrator.
- Code under test: `scripts/**` at the post-I1R3 hashes (record 011 §2). The orchestrator confirmed that `scripts/**` is unchanged after this order (diff against the post-I1R3 snapshot: identical). Test-file hashes were verified on disk (§3).
- The HQ design consultation on binding v2 alignment, read-only and answered in chat, ran while this order was in progress. It wrote no file.

```text
STATUS: COMPLETE (5 failures left in place: production defects, owner infra-engineer)
OWNER: test-engineer
FILES CREATED: tests/scripts/lib/rdigest.py (independent recordDigest), tests/scripts/expected-cases.txt (S-4 pins)
FILES MODIFIED: validators_test.py, run.sh, cases/plan_cases.sh, cases/archive_cases.sh, cases/experiment_cases.sh,
  lib/stubs/terraform, BLOCKED-OPERATOR-CASES.md (data rows)
COMMANDS RUN: run.sh --group safe (baseline, first full, final); --only plan; validators_test.py; mutation check in a
  scratch clone; sha256sum -c; bash -n; META-01 grep. No sbt; no operator script.
TEST RESULTS: TOTAL pass=570 fail=5; COUNTS expected=575 observed=575; 156 s
NEXT GATE: infra-engineer WO-P13-I1R4 → suite → smoke → replay/check → P13-CR2
```

## 1. Findings

- **Baseline verification.** The pre-update suite gave `TOTAL pass=384 fail=76`. The split was 69 `MISSING_BINDING` and 7 `EVIDENCE_DOES_NOT_QUOTE_RECORD_DIGEST`, not the 66 + 7 + remainder that infra-engineer reported. V-AN-23 and V-AN-24 had been passing for the wrong reason, which confirms reviewer S-5.
- **Confirmed by code and tests:** F-1, with recordDigest computed independently by `rdigest.py` (V-F1-14 covers key reordering, whitespace, CRLF and `\u` escapes); F-2, F-3, F-4, F-5, S-1, S-6 and S-7. **Partial:** S-2 and S-8 (see below).
- **New defects, owner `infra-engineer`, routed as WO-P13-I1R4:**
  - **PLN-24, PLN-25, PLN-28 (MEDIUM).** `sc_init` does not clear `GIT_CONFIG_GLOBAL` or `GIT_CONFIG_SYSTEM`, and `sc_git_dirty` honours the user excludes file and `core.excludesFile`. An untracked file can therefore be hidden, and plan-meta and EVIDENCE then record `dirty=false`. The orchestrator confirmed that `common.sh:44` scrubs `GIT_CONFIG` but not the two `GIT_CONFIG_*` file variables.
  - **ARC-60 (LOW).** A whole-plan refusal (for example `BAD_EVIDENCE_ROOT`) is reported as `REASON=MALFORMED_JSON`. It still fails closed with exit 4.
  - **CPY-09 (LOW).** `sc_copy_new` writes through a link to a non-regular file planted between its checks and the open, because noclobber does not apply O_EXCL to non-regular targets. It fails closed further downstream.
- **Re-pins:** V-OG-38 now expects `PLAN_META_NOT_APPROVED`, because the F-2 check runs first. The new V-OG-51 keeps `PLAN_COMMIT_MISMATCH` reachable.
- **New cases (115):** V-F1-01..23, V-F2-01..16, V-F3-01..10, V-S6-01..18, V-OG-51, EXP-18, PLN-18..28, ARC-35..60, CPY-01..09.
- **S-4.** `run.sh` fails the run on any of these: a group count that differs from `expected-cases.txt`, a duplicate ID, an ID outside every group, or `validators_test.py` ending before its summary line.
- **Mutation check:** 29 mutations. All were killed. F1-f (comparing only a digest prefix) survived at first and was killed after V-F1-23 was added.
- **Not covered:** operator entry points (HD-1, listed as OP-D/R/P/C in `BLOCKED-OPERATOR-CASES.md`); secret-name literals that the guard blocks; a costBounds-vs-plan comparison (none exists by design); a FIFO as the planted race target; non-ASCII digests.
- **Timing anomaly:** the first full run took 8,812 s. The agent reports a Hyper-V TimeSync event (VM paused) during SMK-02. The final run took 156 s.
- **Work directories kept, with failures, for human cleanup:** `/tmp/sc-p13-tests.mLYj8yVo`, `.AVwHSeuS`, `.MHrnNeSW`, `.GX3nPEMj`, and the scratch `mut.3YMZ`.

## 2. Results by group (final run)

| Group | Pass | Fail | Pinned |
|---|---|---|---|
| meta | 5 | 0 | 5 |
| check | 11 | 0 | 11 |
| package | 11 | 0 | 11 |
| plan | 25 | 3 | 28 |
| experiment | 18 | 0 | 18 |
| archive (ARC + CPY) | 67 | 2 | 69 |
| smoke | 53 | 0 | 53 |
| validators | 380 | 0 | 380 |

## 3. Files (before → after; after values verified on disk by the orchestrator)

```text
tests/scripts/validators_test.py        96ed591c8d4113f70091f7739938fc0aff4985976fa7e58692faa8b2fbfec3d0 → 0e09cd0345d8838be1d79c132f344366518f161affe96523a2f4cdb17ebb7f9b
tests/scripts/run.sh                    7773832fc8775cdb636ac88ffc680a74c80c4a491ad82ccd00f8fc8c8a60d6c7 → 7ea9d968b45f6ec419a67803ab410798cf1d0040552f1dbdb80045d53404c282
tests/scripts/cases/plan_cases.sh       9d9715ba438e98c5c9a3eac3b5dc4fec62723f0fdd05e9f0a92e645e9383ccb5 → 25021fcc39cba012972c91912966ad8c415babfc306ef36367bcaa450a26b20e
tests/scripts/cases/archive_cases.sh    4552ab5e8f1738c603d682e36c89db17312e0ad0da74fb1c2b2f3660fa254418 → 82560facaca586cac64010ffe5b8568c99be39f01d8071f6e33c6cdb13188301
tests/scripts/cases/experiment_cases.sh 13174c3aaffe50f0960978e8bb26cd0cd457452ff42e509f75832fd50b8a7a32 → 1f2d9d8e4d08fa5805aa36e9579b2c07f2a2b37b32dc6c5b13d650fe26525f80
tests/scripts/lib/stubs/terraform       110c8a7e82215810c476544712fba57e0c2926e9178e5c8ea31815aad6dcb244 → 1c58ceb49fa50d0d0659e0dc2ec112856772f7c0ba6cadbcd73a61ae2031b77c
tests/scripts/BLOCKED-OPERATOR-CASES.md 7cd1c5da45d3062bf4a647975818e574fd8643665b560cb8478b01c80b797b12 → 069608af0bdce409df7f1c02a82dd284e133d3a2fa0ddc1a47f0ef0eb7696413
tests/scripts/expected-cases.txt        (new) → 030d77d4ebb8d682b0885b2f1720b7c0ba0965146f625be11394a05c61e56b60
tests/scripts/lib/rdigest.py            (new) → 2f4e06e460d134305f6c01dc9f208d99437fc0fda4761ff2ad7a2acd80b7833d
```
