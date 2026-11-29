# Residual autograder findings E03, G02 and P01: classification (2026-11-29)

Written 2026-11-29 by the orchestrator (Claude Code), at the owner's request, from the V1 output on the pushed commit `4f0393c` and read-only checks of this repository. It extends [D03-G02-E03-RECONCILIATION.md](D03-G02-E03-RECONCILIATION.md), [D03-COMMIT-RECONCILIATION.md](D03-COMMIT-RECONCILIATION.md), [../commit-hash-map.md](../commit-hash-map.md) and [../AUTOGRADER-NOTES.md](../AUTOGRADER-NOTES.md). No original record, hash or checker was changed, no file was renamed, and no finding is called harmless without the reason below. Where a finding is not resolved, it says so.

## E03: 28 findings still reported

| Class | Count | Findings | What was checked | Status |
|---|---|---|---|---|
| Shorthand path, real file exists | 1 | phase-04 `j1-logs/p1-check.txt` | `docs/agent-runs/phase-04/phase-4c/raw/j1/p1-check.txt` exists. The alias note [PATH-ALIAS-NOTE.md](phase-04/phase-4b2/PATH-ALIAS-NOTE.md) covers the `E/` prefix of phase-4b2 only, not this one | Explained by file name; content not compared with the report's description |
| Build output, never committed (ignored), a copy of the same name is archived | 8 | phase-04 `modules/hadoop/target/final-check.exit.txt`, `final-check.out.txt`, `t1-check.out.txt`; phase-06 `probe-4e-sp-proj-2.txt`, `probe-b2-sp-proj-2.txt`, `mutate-r.py`, `tests/target/.../te-g1/logs/01-test-compile.log`; phase-07 `modules/storage/target/phase7b/gates/S2/s2-files.sha256` | Same file name found under `phase-04/phase-4c/raw/final-check/`, `phase-04/phase-4b2/raw/t1/`, `phase-06/integration-01/logs/g1-proj/`, `phase-06/integration-02/logs/g4/`, `phase-06/integration-01/logs/te-g1/`, `phase-07/phase-7b/gates/S2/` | The original is not in the repository, so equality of the copy with the original is not established |
| Build output, never committed, the numbered report in the folder is its archived form | 5 | phase-06 `sp-proj-repair-report.md`, `sp-g1-repair-report.md`, `sp7-report.md`, `te-g1-report.md`, `te-proj-report.md` under `target/` | Numbered reports exist: `integration-01/26-sp-proj-repair-report.md`, `12-sp-g1-repair-report.md`, `10-te-g1-report.md`, `24-te-proj-report.md`, `local-prep-01/37-sp7-spark-engineer-report.md` | Matched by name and role; byte equality not checked |
| Build output, never committed, no copy found | 2 | phase-04 `target/bg-jobs/.../hadoop_3-0.1.0-SNAPSHOT-tests.jar`; `tests/contracts/tools/__pycache__/gen_text_normalization_vectors.cpython-312.pyc` | `.gitignore` excludes both; no copy in the evidence folders | **Not resolvable**: generated artifacts that the report listed and that were never archived |
| Shared path or directory named as a changed file, but other phases also changed it | 9 | phase-03 `README.md`, `scripts`; phase-04 `.scalafmt.conf`, `modules/hadoop/src/main/scala/.gitkeep`, `reports`, `scripts`; phase-06 `scripts`; phase-07 `modules/core`; phase-13 `scripts/.gitkeep` | V1 found changes to these paths by other phases' commits and none by the named phase's commits | **Not resolved**: attribution to the named phase cannot be shown or ruled out from commit subjects. Reports of that period were written per slice, and a directory named in a report may have been touched in a slice committed under another phase name |
| Pointer to another phase's evidence directory | 1 | phase-05 cites `docs/agent-runs/phase-04/phase-4d/raw/after/openalex-r1` | The directory exists | A reference, not a change claim; V1 reads it as a claim |
| Path that was never in the repository | 2 | phase-05 `tree-state-before/after.txt`; phase-06 `integration-01/commit.txt` | No file of that name anywhere. For phase 06, the nearest records are the commit proposal [integration-01/33-commit-proposal.md](phase-06/integration-01/33-commit-proposal.md) and commit `1f43a67` (checked in [phase-06/INDEX.md](phase-06/INDEX.md)) | **Not resolved**: shorthand or planned names; the intended files could not be identified |

Sum: 1 + 8 + 5 + 2 + 9 + 1 + 2 = 28. Findings left unexplained or unresolved: 2 + 9 + 2 = 13. The other 15 are explained by an archived copy, a shorthand name or a reference, and the copies' equality with the originals is unverified.

## G02: 3175 findings on 378 distinct hash-like strings

V1 treats every file whose name contains `commit` (for example `57-commit-allowlist.txt`, `31-commit-inventory.sha256`) as a commit record and every hex string in it as a commit hash. Classification of the findings (counted each time a string appears):

| Class | Findings | Basis |
|---|---|---|
| 32-hex identifiers inside paths (`run=run-4f000…`, fixture ids), not commit hashes | 2764 | Length 32; commit ids here are 40 hex |
| Prefix of a SHA-256 file digest present in the repository records | 148 | Prefix match against all 64-hex strings under `docs/agent-runs/` |
| Named in [../commit-hash-map.md](../commit-hash-map.md), a historical commit whose hash changed in the 2026-11-25 message-only rewrite | 95 (phase-05 50, phase-07 13, phase-14 11, phase-13 8, phase-06 5, phase-09 5, phase-08 2, phase-10 1) | Candidate mapping by author date and subject, as that file states. Equality of the two commits' trees or diffs was **not** checked for this note |
| Not matched to anything | 168 findings, 16 distinct strings (examples `1b76a4f4`, `76a3f2b7`, `e639f499e942`, `44b07cef`, `63d8b4e2`) | They occur in reports and proposals of phases 04, 05, 07 and 08. Whether they are abbreviated commit hashes of the earlier repositories, digests or something else was not established; **unresolved** |

Phase 03 and phase 04:
- `phase-03/commit.txt` had no hash. A record now names the accepted commit `fcdd3cf` and the follow-up `791cace` (added in commit `91738bd`; both checked to exist).
- phase 04 had no `commit.txt`; the human gate record [phase-04/human-gate-accepted-commit.md](phase-04/human-gate-accepted-commit.md) names `b0b05c77b9fe483aa518c2c7000783260a370f1f`, which exists in this repository (2026-11-07, "phase-04: add 4K ORCID anchor batch, J02 ORCID and offline J03/J04 ORCID integration"). A new [phase-04/commit.txt](phase-04/commit.txt) lists that commit and the 12 commits whose subject starts with `phase-04`, all checked to exist. It is an index made on 2026-11-29 from current history, and the older records still quote hashes of the earlier repositories.

These additions do not remove the V1 G02 failure: the other findings above remain.

## P01: current records only

No prompt, agent report or human gate was written for phases 15 to 17, because those phases did not run as separate agent phases; their folders hold index and consolidated-summary files assembled on 2026-11-28 and 2026-11-29 by the orchestrator from existing evidence ([phase-15](phase-15/INDEX.md), [phase-16](phase-16/INDEX.md), [phase-17](phase-17/INDEX.md), each with a `commit.txt` of 2026-11-29). The current synthesis work is recorded in this note, in [phase-06/INDEX.md](phase-06/INDEX.md), in the two `commit.txt` additions above, in [../evidence/hadoop-test-evidence-20261129.md](../evidence/hadoop-test-evidence-20261129.md) and in the run 37 and run 39 evidence folders. Still missing: any contemporaneous work order, agent report or human decision for phases 15 to 17. That requirement stays partial.
