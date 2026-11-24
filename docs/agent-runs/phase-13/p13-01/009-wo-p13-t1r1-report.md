# Record 009 — WO-P13-T1R1 report (test-engineer), condensed by the orchestrator

- Date: 2026-11-14. Report author: `test-engineer`. Stored by the orchestrator.
- The code under test is `scripts/**` at the post-I1R1 hashes (record 008 §1.2). The orchestrator confirmed that all 23 script hashes were unchanged after this order.

```text
STATUS: COMPLETE (3 new failing tests left in place; LOW defects, owner infra-engineer)
OWNER: test-engineer
FILES CREATED: none
FILES MODIFIED (before → after; after verified on disk by the orchestrator):
  tests/scripts/validators_test.py      ab2ab947c69ff693bb1f1297d8f0bc3e85d174cadaec747e0ec1050d7de094c6 → 96ed591c8d4113f70091f7739938fc0aff4985976fa7e58692faa8b2fbfec3d0
  tests/scripts/cases/experiment_cases.sh c4f859d8bd05dc4bd7f43b0434f8c3caac9075647579b3903f74bda083d57903 → 13174c3aaffe50f0960978e8bb26cd0cd457452ff42e509f75832fd50b8a7a32
  tests/scripts/cases/smoke_cases.sh    7bc0681530dbf08395398d419dec1d5de60f9ac72259a5e684f36d1696b1f99a → 114f8863e28a8484fe02f6da2f3c31bb708ce41d00535d73e8524844a6f7171d
COMMANDS RUN: bash tests/scripts/run.sh --group safe (final exit 1, 142 s); subset run; validators_test.py direct;
  10-mutation run on scratch copies; sha256sum -c on scripts/**; bash -n / ast.parse; META-01 grep. No sbt, no operator entry point.
TEST RESULTS: TOTAL pass=457 fail=3 (460 cases; 136 new)
NEXT GATE: infra-engineer F-3, F-4, O-1 (WO-P13-I1R2) → suite rerun → code-reviewer; human decides evidence-path strictness
```

## 1. Decision on V-AP-42 / V-OG-36

The T1 expectation was underspecified, and both cases were revised. The rationale is written into each case.

- **V-AP-42.** With sourceCommit E, no record can ever validate: the evidence cannot quote its own commit. With sourceCommit S and no facts, the input is identical to V-AP-25, which must be refused. The revised case uses the real `git merge-base --is-ancestor` and `git diff-tree -r -z --no-renames --no-abbrev S E` output from a disposable repo. It requires `APPROVAL_VALID HEAD_RELATION=EVIDENCE_ONLY_DESCENDANT REVIEWED_COMMIT=S`, and it requires `COMMIT_MISMATCH` without facts.
- **V-OG-36.** The revised case passes real facts and expects `DEPLOY_ALLOWED`. The new V-OG-37 keeps the no-facts input and requires `COMMIT_MISMATCH`.
- **End-to-end check of fact gathering** through the safe `run-experiment.sh` live path (EXP-13): `EVIDENCE_ONLY_DESCENDANT`, then `PENDING(D-20)` exit 3, with nothing started. The recorded ancestry-diff hash matched an independent `diff-tree`.

## 2. Results by group

| Group | Pass | Fail |
|---|---|---|
| META | 5 | 0 |
| CHK | 11 | 0 |
| PKG | 11 | 0 |
| PLN | 17 | 0 |
| EXP | 17 | 0 |
| ARC | 34 | 0 |
| SMK | 52 | 1 (SMK-40) |
| V-AP | 42 | 0 |
| V-AN (new) | 38 | 2 (V-AN-23, V-AN-24) |
| V-OG | 50 | 0 |
| V-CI | 39 | 0 |
| V-RC | 15 | 0 |
| V-PS | 17 | 0 |
| V-RG | 18 | 0 |
| V-PM | 13 | 0 |
| V-SM | 75 | 0 |
| V-EM | 3 | 0 |

## 3. New findings (owner `infra-engineer`, LOW), routed as WO-P13-I1R2

- **F-3** (V-AN-23, V-AN-24). `head_relation` accepts contradictory facts: an empty diff with is-ancestor true while HEAD ≠ S, and an evidence entry whose new blob differs from `--evidence-head-blob`. This is hardening against faulty facts; there is no impact when the facts are truthful.
- **F-4** (SMK-40). The private auth copy follows `TMPDIR`. When `TMPDIR` is inside the repository, the copy sits in the working tree during the run; it is removed on TERM but would survive SIGKILL. The script promises the copy lives outside the repository and the evidence dir, but does not enforce it.
- **O-1 recommendation.** Make `--run-config-sha256` mandatory in live mode before D-07..D-11 lift. Today, live without it is PENDING and never allowed (V-OG-48).

## 4. New coverage (passing)

- **Ancestry V-AN-01..40.** Accepted: an added evidence file, a modified evidence file, and multiple evidence commits. Refused: an extra path; 100755 mode; a rename; a deletion; a symlink; a gitlink; phase-05; a reversed diff; a non-descendant; forged facts; mismatched facts; malformed, oversized, symlinked or missing diff files.
- **Gate V-OG-37..50.** Plan or package at E; facts without an approval; pipeline evidence-only PENDING; O-1 cases; F-2 gate cases.
- **EXP-14..17, end to end.** A reviewed file changed, scripts/lib changed, a non-descendant, or the evidence at 100755: all refused.
- **O-2 SMK-30..39.** TMPDIR is empty after a run, and the token is found in no other file. SIGTERM gives 143 and SIGHUP gives 129, with the copy removed. Modes 660/620/602, symlinks, a directory and a FIFO are refused with no curl call.
- **O-3.** 23 REAL_INTEGRATED loopback or IP-literal forms are refused, including hex, decimal, octal, `127.1`, `[::ffff:127.0.0.1]` and userinfo tricks, plus 8 metrics URLs. For LOCAL_FIXTURE, non-loopback URLs are refused. In the entry-point cases SMK-41..53, preflight refuses with no request sent.
- **F-2.** V-CI-35..39 and V-OG-49/50.
- **Mutation check:** 10 of 10 mutations of the repaired logic were caught.

## 5. Residual risks and not covered (from the report)

- The O-3 URL rule is lexical: `https://localhost.localdomain` and `https://127.0.0.1.nip.io` are accepted under REAL_INTEGRATED (a probe, not a test).
- The net-tree ancestry rule accepts intermediate commits that add and then revert unreviewed changes; history is not checked.
- The O-2 check-then-copy race cannot be tested deterministically.
- Repositories with SHA-256 object IDs are not exercised.
- NOT COVERED: the 49 operator behaviors, plus the new `sc_approval_args` call sites in the deploy, rollback, cleanup and pipeline scripts (HD-1); the SIGINT trap; REAL_INTEGRATED smoke beyond preflight; secret-name literals (guard); shellcheck and gitleaks pass branches; terraform root, docker-absent and timeout-124 paths.
- **Human cleanup requested** (the guard blocks recursive deletion): `/tmp/sc-p13-tests.yNOZPjay`, `/tmp/sc-p13-tests.bxGg6SUh`, and the scratch dirs `vt0.*`, `vt1.*`, `mut-r1/`, `mut-r1b/`.
