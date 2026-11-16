# Record 008 — WO-P13-I1R1 repair (infra-engineer) and orchestrator runs, round 2

- Date: 2026-11-14. Authors: `infra-engineer` (§1, condensed by the orchestrator) and the orchestrator (§2, §3).

## 1. WO-P13-I1R1 report (infra-engineer)

```text
STATUS: BLOCKED-ON test-engineer (V-AP-42, V-OG-36 expectations), via the orchestrator
OWNER: infra-engineer
FILES CREATED: none. FILES MODIFIED: 13 under scripts/** (§1.2)
COMMANDS RUN: bash -n (all shell); py_compile with PYTHONPYCACHEPREFIX in scratch; tests/scripts/run.sh --group safe;
  direct validator probes; scratch disposable git repos calling common.sh sc_approval_args (git merge-base,
  git diff-tree) and the validators. Operator scripts NOT executed.
TEST RESULTS: TOTAL pass=322 fail=2 (V-AP-42, V-OG-36), 149 s, exit 1
NEXT GATE: test-engineer case decision → suite → code-reviewer → human ratification of HD-3 contract
```

### 1.1 Resolutions as reported

- **F-1.** `bindings.sourceCommit` is now the reviewed commit S. `approval.head_relation()` accepts HEAD == S, or a descendant of S whose `git diff-tree -r -z --no-renames --no-abbrev S HEAD` only adds or modifies the record's own evidence path, as a regular 100644 file on both sides. It refuses another path, a deletion, a rename, a mode or type change, a symlink, a submodule, or a malformed diff.
  - Facts are passed in as `--ancestry-source S --ancestry-is-ancestor true|false --ancestry-diff FILE`.
  - HEAD ≠ S without facts gives `COMMIT_MISMATCH`.
  - Plan-meta and package-manifest commits must equal S and be clean.
  - `common.sh sc_approval_args <record> <HEAD SHA>` gathers the facts read-only and records them, with the diff hash, in EVIDENCE.txt.
  - deploy.sh writes `REVIEWED_COMMIT` and refuses if HEAD moved before apply.
  - Scratch probes with real repos: an evidence-only child gives `APPROVAL_VALID HEAD_RELATION=EVIDENCE_ONLY_DESCENDANT` and deploy gives `DEPLOY_ALLOWED REVIEWED_COMMIT=S`. An extra README change, an evidence file at 100755, a phase-05 file, or a rename gives `HEAD_HAS_UNREVIEWED_CHANGES`. An orphan HEAD gives `NOT_A_DESCENDANT`. A plan at E with the approval at S gives `PLAN_COMMIT_MISMATCH`. Withheld facts give `COMMIT_MISMATCH`; foreign facts give `ANCESTRY_FACTS_MISMATCH`.
  - Claim, to be judged by test-engineer: V-AP-42 and V-OG-36 supply no ancestry facts. Without facts they cannot be told apart from V-AP-25, which must be refused.
- **F-2.** An S3 target must be strictly below a declared prefix; the prefix itself, with or without a trailing slash, is `OUT_OF_SCOPE`.
- **O-1.** run-bounded-pipeline.sh passes `--run-config-sha256` (the computed hash); a mismatch gives `CONFIG_HASH_MISMATCH`. The argument is optional in the validator; when absent the output is `CONFIG_SHA256_COMPUTED=NOT_SUPPLIED`.
- **O-2.** smoke-test.sh copies the checked auth file once with `cp -P` into a mode-700 mktemp dir, re-validates the copy, uses only the copy, and removes it on EXIT/INT/TERM/HUP.
- **O-3.** LOCAL_FIXTURE allows http to loopback only, metrics included. REAL_INTEGRATED allows https to a DNS name only; loopback, localhost, `*.localhost`, and IP literals in any form give `URL_NOT_ALLOWED`. A new `METRICS_SCOPE` fact is printed.
- **Decision requested from the human:** strict evidence-path rule. Only the record's own evidence file may differ between S and HEAD, so the approval JSON must live outside the repository.
- **Reported incident:** one line of the agent's own scratch script ran `rm -f /dev/null`. It failed harmlessly as uid 1000, and the agent removed the line. The orchestrator checked `/dev/null`: it is still `crw-rw-rw- root root 1, 3`.
- **Left by the harness:** `/tmp/sc-p13-tests.LUUDeHZf`, `/tmp/sc-p13-tests.pl9DsHOA`.

### 1.2 Changed files (before → after; after values verified on disk by the orchestrator, 13/13)

```text
scripts/lib/approval.py                 db7581c3…28da3 → 30deed004b32f596cff5ab68b411f08326832fba330b7b1908d2dd76253b65da
scripts/lib/approval-record-v1.schema.json 2838189f…f4c55 → 9dab2433a5f0a41fa03afdb33c00cfcc0650b5fe147cd0fba40eb02651707f59
scripts/lib/operator_gate.py            b46a2258…8d684 → 6596ab119e5beb70ef1a7f07dbea0b6811f91ef68f745eec59950a2d8ff32830
scripts/lib/package_manifest.py         94c31d91…0f216 → 82d24e6a6ad3cdb349c045b6f46ab3f92670e1cbc9e4b90d9357deaf5dbb6ad0
scripts/lib/cleanup_inventory.py        c706bc00…0b1c → 92a5428ae175b8c2988ac7123cbab3ec3a96775e684cc9925e03a4dfdcd4736e
scripts/lib/smoke_checks.py             64094f9d…8d98 → 6bca87e039a16c7c10d2874e38f03de1ec89904f28c197c6fe0ab24eb8b4977d
scripts/lib/common.sh                   e45471eb…be9fa → 4e826c069faa67489713ab0d643578fad35e8b219dc364654b66c65b0dd5c66b
scripts/smoke-test.sh                   6bcfa40c…6e1c06 → ae3cc01507c3dcde2ed4738e72ce80c4462bad1f262400845e2f19b7c6dcaab3
scripts/deploy.sh                       f020a556…61e609 → 1e5d5621ecb9de7fe72c2dc2d68583b42cb5873e0ad0890d205e092cad1df10f
scripts/rollback.sh                     b4c619d7…1c06 → 28cd3c3ceac421aa2ca27c41dba1782bcc5e73f38eafcb61c3dec44af3d2547a
scripts/cleanup.sh                      57a81ddf…d3d73 → 125c77a4077d09b0f8598d1f3a9fcf5eb55298da4560f9cbe7b01fe6bfb2f857
scripts/run-bounded-pipeline.sh         6ed64a1b…f84 → f14f9f63b5352d90a62cbc7e81de8aa8b8c7c50c0622aa2d2cf1838fa5930f28
scripts/run-experiment.sh               3152fabae…0c44 → 5c8f6dc2fe3dc7dcc7f4168d50af5be1910fb32a9b04ab9fcabc012767c9a838
```
Full "before" values are in record 006 §7. The orchestrator confirmed that the file set is unchanged (23 files), that `tests/scripts/**` is unchanged, that no tracked file was modified, and that there is no `__pycache__`.

## 2. Orchestrator runs, round 2 (post-I1R1 hashes)

Evidence root as in record 007 §2. Fixture inputs written by the orchestrator, labelled LOCAL_FIXTURE, in the scratch dir `fixtures/`: `experiment-manifest-LOCAL_FIXTURE.json` (SHA-256 `577727645e1ffd60efdcb8b326302dd57fa047655eb2735b7b6a6adf2ced7bad`, `maxUsd 0`, placeholder account `000000000000`) and `archive-spec-LOCAL_FIXTURE.json`.

| Command | Exit | Observed | Transcript SHA-256 |
|---|---|---|---|
| P10 fixture smoke, run 3 (`smoke-test.sh ae3cc015…aab3`, `smoke_checks.py 6bca87e0…977d`, same runner and same P10 clone `632801a…`) | **0** | Every step OK. 202; SUCCEEDED after 3 polls; evidence `ev1:db945b605d872cdb661e66347b42fb64` from the actual claim; evidence and explain agree; replay byte-identical; P9 count 1→1; graph 2 pages, 3 items, misuse 400 `INVALID_CURSOR`; 401 error model. PIDs exited 143; 0 listeners; header removed; no token in the run dir. Run-dir manifest `p10-smoke-run3.sha256` = `0e91d10ad8994caa94b90f7da3d87056ba1a9f3b9d567dbfb2ef95189ae1bfec`. | `128255e266249f449a423906f99f794be56b994703c492e65b542be2a18b41d1` |
| `run-experiment.sh --manifest <fixture> --mode validate` | **0** | `MANIFEST_VALID`, SHA-256 recorded, `run SKIP-NOT-ALLOWED validate-mode`, nothing started | `db384509c59ec9d5eaa84e94f96c8aa1015d2623b6a4f36ba66a319e672f855b` |
| `run-experiment.sh --manifest <fixture> --mode live …` (no approval) | **4** | `approval FAIL approval-missing`. The refusal came from the missing approval first; the LOCAL_FIXTURE-specific live refusal is covered by the T1 EXP cases, not by this run. | `898c758953622a4b9e4cc4eb89b2eb65862f443c50a0bd3e65de09980976448f` |
| `archive-evidence.sh --spec <fixture> --dest-root <E>/archives --evidence-root <E>` | **3** (by design) | 138 files copied; provenance; `VERIFIED`; `MISSING item=plan-summary … required=true` (no plan exists, D-14) → exit 3. `SHA256SUMS` `b395aedd203f6b8ed07793db6cbcb7bd67014241d027c675ba49b3c1f0850d18` | `1a29425460e6046eea8df307e1c2345bcc0877d92cddf0a771ed509565dc89f8` |
| `archive-evidence.sh --verify <archive>` | **0** | `VERIFIED` | `04ca765466b19409fa43c336a1b19b9a0580383c0984f33d13415c7046bdbb59` |
| `--verify` on a copy with one byte appended to one file | **1** | `VERDICT=FAIL` | `ef69ed339f0920c572b208ed4da58fe359c08716beb44b912f4571ca16e723e6` |
| the same archive command again | **3** | a new directory `archive-…092055Z-…`; the first was not reused. A same-second collision was not exercised here. | `c207e6baf2dd8691694126f82515cc499e562133dd23f251b54ffaae0613a284` |

## 3. Pending at this point

- WO-P13-T1R1 (test-engineer): the V-AP-42/V-OG-36 decision and repair coverage.
- Then full `scripts/check.sh` (real `sbt check` plus the script suite), the replay copy, and code review.
