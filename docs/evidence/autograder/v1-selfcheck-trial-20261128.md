# Autograder V1 self-check, trial tree (2026-11-28)

Command: `selfcheck.sh --student nnguy102 --out <dir> <tree>` (grader version 1.0.3, no `--ai-ownership`), exit 1.
Tree: GitHub `main` 82cb150e plus file 1 (86 commits), file 2, file 3 and the controlled-files diff as one commit = 91 commits, scratch commit `4863c34b7eef068c8bbb42bd2e48551c465f8491`, git tree `1f2c7725a9f160d895b439f7b4320383c12e8d71`. The result is advisory and is not a grade.
Raw CSV: [v1-selfcheck-trial-20261128.csv](v1-selfcheck-trial-20261128.csv). **32 pass, 7 fail, 4 warn, 7 info, 2 not yet due.**

| Check | Result | Reading (nothing was changed to make a check pass) |
|---|---|---|
| P01 phase folders | FAIL | phase-02 has no file the checker recognises as prompt or human gate (it has `00-human-work-order.txt` etc.), phase-03 has no prompt or `commit.txt`; the folders are original evidence and are not renamed |
| K01 secrets in files, K02 in history | FAIL | all hits are the AWS documentation example key and obviously synthetic strings used as test fixtures and quoted in reports (`AKIAIOSFODNN7EXAMPLE`, an `AKIAABC...` and an `ASIAIOS...` test value, a bare PEM header line). A search of the tree and of history found two distinct AKIA-shaped tokens and one ASIA-shaped token, all of these synthetic values; no other key-shaped token. The scanner cannot tell a fixture from a secret |
| E01, E02 report format | FAIL | historical reports of phases 01 to 03 predate the final report contract (status words, missing fields, empty OWNER); they are retained as written |
| M01, M02 manifest | FAIL | `datasets/dataset-manifest.yaml` is 256,330 bytes and the checker parses files up to 200 KB only (`manifest.py`), so it reports "manifest not readable". The manifest does list four datasets (dblp, openalex, crossref, orcid). Splitting it would touch about fifteen dataset scripts and many tests; not done, owner decision |
| E04, O01, V01, A01 | warn | undisclosed-edit heuristic; ownership parsed by fallback (docs/agents.md table); example account ids and endpoints inside archived review snapshots; `.collect` inside archived probe scripts under `docs/agent-runs` |
| E03 | pass | files claimed by reports were changed by those phases' commits |
