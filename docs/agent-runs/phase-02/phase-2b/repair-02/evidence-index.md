# Phase 2B Repair 02 evidence

Baseline HEAD `28e1c1976b260637ca7a85d4a3af5c2b19e07e69`, unchanged. Scope: N1 and the
N6 evidence explanation only. Nothing is committed. Earlier evidence is unchanged.

**N1 verification is partial.** The guard refused secret-named paths, so those rules
are unobserved until the human runs `human-verification-matrix.sh`.

## Contents

| Path | What it is |
|---|---|
| `00-human-work-order.txt` | The exact human order |
| `decisions.md` | Recorded human decisions, the EMR prerequisite, and the formatter limitation |
| `human-verification-matrix.sh` | The one matrix: 51 paths (34 expected ignored, 17 expected trackable), for the human's own terminal. Syntax-checked with `bash -n`, not run by any agent |
| `ok-c-provenance/` | N6: generator step, inputs, checksum, and verification |
| `implementation-checksums.sha256` | 46 current implementation files |
| `logs/hash-delta-from-repair-01.txt` | Which files changed since Repair 01 |
| `logs/build/` | `check-ignore.log` and before and after `ls-files` lists |
| `logs/guard-denials.txt` | The 16 denials with exact commands |
| `owner-reports/` | Work orders and unedited reports |

## What changed

`.gitignore` only. SHA-256 `d6cfd69eb001...` before, `858d60ac413f...` after.

45 of 46 implementation files are unchanged from
`../repair-01/implementation-checksums.sha256`. The successful Repair 01 checks are
reused for them, per the human order. `Test/compile`, `check`, `packageJobs`, the
boundary harness, and formatter tests were **not** rerun in Repair 02. The 16-case
harness manifest bound the old `.gitignore`, so its hash no longer matches that one
file.

## Observed checks

- `git ls-files -ci --exclude-standard`: empty before and after.
- `git ls-files -co --exclude-standard`: 1013 lines, identical before and after, so no
  authored file became ignored and none changed status.
- `git check-ignore`: 21 paths observed after the edit. 15 stay trackable and 6 are
  ignored. `tfplan` and `infra/terraform/tfplan` were observed not ignored before.

With `-v`, a path matched by a `!` rule also exits 0, so `-v` exit status alone does not
mean ignored. The 7 such paths were settled by non-verbose runs. The human matrix uses
non-verbose status.

## Denied by the guard

16 commands, none retried or obscured. Exact text is in `logs/guard-denials.txt`. One
was an unrequested exploratory search that mentioned `.pgpass`. The rest were
single-path checks. `build-engineer` never issued a check for `.pgpass`.

The matrix covers every denied path, plus paths not attempted, such as `.env` and
`terraform.tfstate`. Its expected results are predictions from the rules, not
observations, except where a row is in `logs/build/check-ignore.log`.

## Known narrower coverage

Matching is case-sensitive and name-based. These are outside the rules by design:
upper-case variants such as `CREDENTIALS.json`, prefixed names such as
`prod-credentials.json`, `id_rsa2`, and an unlisted file inside a directory named
`secrets`. `*.env` would also ignore a file named `sys.env`. None exists.
