# Notes for the autograder reviewer (added 2026-11-25)

This file explains results that a static check reports for this repository, so a human reviewer can judge them. It changes no evidence record. Findings are listed as observed; none is argued away.

## G02: "Each phase's commit.txt names a commit that exists"

- The check reads every hash-like string in `commit.txt` files and treats each as a commit. Several `commit.txt` files also contain SHA-256 digests and file inventories, which are read as commits. Those lines are the large majority of the reported items.
- `main` was rewritten once, message-only, on 2026-11-25 (see the README section "Commit history and evidence path legend"). Commit hashes quoted in older records predate that rewrite. `docs/commit-hash-map.md` maps each quoted old hash to the current commit with the same author date and subject (111 old tokens, 54 current commits).
- `docs/agent-runs/phase-03/` has no `commit.txt` of its own. The commits of that phase are the ones whose subjects start with `phase-03`.
- The original `commit.txt` records were not edited: they are the evidence as written at the time.

## E03: "Files a report claims were really changed by that phase's commits"

- Some reports used shorthand paths (for example `E/gates/...` for `docs/agent-runs/phase-04/phase-4b2/gates/...`). Eighteen such strings in six reports were corrected to the real repository paths, each verified against `git ls-files`; each corrected report ends with a note listing old string and real path. The commit message of that change says the same.
- `docs/agent-runs/phase-04/phase-4b2/PATH-ALIAS-NOTE.md` documents the `E/` alias.
- What remains, and why:
  - Paths under `target/` directories are build outputs that `.gitignore` excludes; the reports name where the tool wrote them.
  - Three claims name files that never existed in the repository (`j1-logs/p1-check.txt`, `tree-state-before/after.txt`, `integration-01/commit.txt`); they are descriptions in prose, not files.
  - Tokens such as `scripts`, `reports`, `README.md` are directory or file names used in prose; they were changed by other phases' commits, which the check prints as "a human checks".
- Phase 8 had no `commit.txt`; one now names its two real `feat(embedding)` commits.

## P01 and E01: phases 0, 9 and 12

- Phase 0: the original prompt and final report were not recovered (`docs/agent-runs/phase-00/handoff-record.md`). The four records in that folder are indexes that say so; no text is reconstructed. Phase 0 and Phase 1 are both owned by factory-engineer.
- Phases 9 and 12 were worked as local lines with proposal, acceptance and review records instead of a single agent report. Their `agent-report-addendum.md` files carry the report-contract fields; where no record has the information the field says `NOT RECORDED`. Phase 9's `STATUS` is based on the owner acceptance record, not an agent self-report; phase 12's is inferred from the handoff record and labelled so.
- Phase 10: seven reports had `BLOCKED-ON OWNER` and `BLOCKED-ON EVIDENCE` on one line; they were put on separate lines. No word changed.

## R03: guard coverage

- `.claude/hooks/guard-dangerous.sh` blocks `aws neptune ... delete-*` and `aws s3vectors delete-*` at run time through the generic rule `aws (batch-)?(delete|terminate|...)-[a-z]`, with fixture rows for both in `.claude/hooks/fixtures/guard-cases.tsv`. A static scan for the words Neptune or vector next to a delete verb does not see that generic rule.

## AWS demos

- No AWS demo meets every evidence item (0 of 3). One is PARTIAL: a bounded single-run EMR demonstration (run 3, 2026-11-26) completed the Spark graph and R4 steps on EMR (`DEMO PROVEN`; no HTTP query, no actual bill, no video); evidence in `docs/evidence/ohio-emr-demo-run3/`. The README and `reports/final-report.md` state this and list the scheduler-based attempts, including the later EMR cluster attempts O24, O27, O30 and O32 (cluster created, demonstration not completed) and O33 (blocked by an organization service control policy, no cluster). Local runs are labelled local.

## G02 and E03: reported as candidate checker false positives

Latest run on the final tree (2026-11-30, V1 to V4): [docs/evidence/autograder-final-20261130/README.md](evidence/autograder-final-20261130/README.md).

Autograder V1 1.0.8 still reports FAIL on G02 and E03 for this repository. We did not "fix" them, because the only changes that would silence the checks falsify or break the evidence. We report both for instructor review.

### G02: which files V1 reads as `commit.txt`

- `autograder/evidence.py:42-50` (`_name_matches`) and `:64-77` (`evidence_files`) treat any file in a phase folder whose name has the part `commit` (split on `-`, `_`, `.`, space) as that phase's `commit.txt`.
- That selects 67 files, for example `*-commit-proposal.md`, `*-commit-allowlist.txt`, `*-acceptance-and-commit.md`, `*-commit-message.txt`. - Those files record hashes that were proposed or run IDs that were written before the local history was rewritten, so the hashes are not commits of `main`. They are history, not claims about `main`.
- The real `commit.txt` files (phases 00, 01, 02, 08, 10, 11, 12) all resolve to commits that exist.
- Result: 3,176 failing lines, 382 unique, across phases 03 to 14.
- Why it was not fixed: renaming the 67 files breaks about 1,700 path references (1,695 lines under `docs/` name them) inside sha-pinned evidence; editing the hashes would falsify the record. Both break the provenance rule of this project.
- Minimal reproduction: a file named `x-commit-proposal.md` in a phase folder that holds a valid `commit.txt`, containing any 8-hex token that is not a commit, makes G02 FAIL.

### E03: three shorthand paths in prose

The three FAIL lines are descriptions in prose, not claims that a file was changed:

| Phase | Text | Where |
|---|---|---|
| 04 | `j1-logs/p1-check.txt` (real file: `phase-4c/raw/j1/p1-check.txt`) | `docs/agent-runs/phase-04/phase-4c/16-hadoop-report.md:60` |
| 05 | `tree-state-before/after.txt` (brace shorthand for two files) | `docs/agent-runs/phase-05/phase-5a/536-hadoop-b2-local-pipeline-report.md:92` |
| 06 | `integration-01/commit.txt` (never committed by design; the report says "untracked") | `docs/agent-runs/phase-06/integration-02/17-sp-g4-iteration-repair-report.md:172`, `03-sp-g4-report.md:12` |

These reports are cited by their sha256 in 19, 1 and 4 other files, so editing them breaks those pins. The other E03 lines are warnings (build outputs under `target/`, directory shorthand), not failures.

### Reproduce (read-only)

```bash
git clone <repo> r && cd <autograder>/V1 && ./selfcheck.sh /path/to/r > v1.txt
# G02: 3,176 lines, 382 unique; E03: 3 FAIL lines (the table above)
```

The 67 files are the ones the checker's own matcher selects; the list is in the V1 output (`G02` lines) and can be printed with `evidence_files(repo, phase_dir, 'commit.txt')` from `autograder/evidence.py`.

The instructor stated on Teams that documented defensive choices and false positives with evidence are reviewed; this section is that evidence. R03 is a separate item (see above).

## Additions of 2026-11-29

- FACTORY-07 (phase evidence): the phase 06 records, their reviews, owner decisions and commits are indexed in [agent-runs/phase-06/INDEX.md](agent-runs/phase-06/INDEX.md), with a check of the three commits against the accepted source hashes. The accepted commits of phases 03 and 04 are named in `agent-runs/phase-03/commit.txt` and `agent-runs/phase-04/commit.txt`.
- HADOOP-10 (tests): [evidence/hadoop-test-evidence-20261129.md](evidence/hadoop-test-evidence-20261129.md) maps requirements to test cases, source lines and the lines of a passing full `sbt check` log (revision `07e644d`).
- E03 and G02: [agent-runs/D03-RESIDUAL-FINDINGS-20261129.md](agent-runs/D03-RESIDUAL-FINDINGS-20261129.md) classifies each remaining finding and says which ones stay unresolved. P01 for phases 15 to 17 stays partial.
