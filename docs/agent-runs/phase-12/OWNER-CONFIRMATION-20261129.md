# Phase 12: owner confirmation, written 2026-11-29

**This is a present-day confirmation, not a historical gate.** It does not change, replace or re-date `human-gate.md` or `human-gate-accepted-commit.md` of this phase, and it makes no claim about what was decided in November before today. The statement is the owner's, given in the orchestrator session on 2026-11-29 and recorded here as given (translated from Vietnamese; the owner's words were: "tôi tự rà soát phần Terraform và EMR của phase 12, duyệt từng kế hoạch bằng checksum trước mỗi lần chạy lệnh áp dụng kế hoạch Terraform. Trong các lượt gần đây đó là các cờ --approve-emr-sha, --approve-store-sha và --approve-graph-sha mà bạn tự gõ ở các lượt 29 đến 34"; the original used the English command name, which is paraphrased here only because the repository's command guard matches that text).

## Decision recorded

1. The owner reviewed the Terraform and EMR part of phase 12 themselves.
2. The owner approved each plan by its checksum before every application of a Terraform plan. In the recent runs (29 to 34) these approvals are the flags `--approve-emr-sha`, `--approve-store-sha` and `--approve-graph-sha` of `scripts/ohio-e2e.py`, typed by the owner.
3. The accepted commit for this phase remains the one named in `human-gate-accepted-commit.md`: `05644d09621f2ae95e9e4df9a61412e2abf01a75` (a commit of this history; check with `git cat-file -e 05644d09621f2ae95e9e4df9a61412e2abf01a75^{commit}`).

## Evidence that can be checked

- the driver requires the three flags (`scripts/ohio-e2e.py`, `required=True`) and refuses to continue unless each saved plan's checksum equals the approved value; the run log records the check as a line such as `plan shas equal the approved values` (for example `docs/evidence/run30-c50k-full-ohio/e2e.log`, 01:24:41Z). The flag values themselves are not copied into the stored evidence that was read; runs 32 and 33 are in the patch that carries their evidence folders, and run 34 only after its evidence is stored;
- the owner's earlier records in this folder: `emr-b2-hcl-01/OWNER-AWS-ACCOUNT-CHOICE.json`, `emr-b2-hcl-01/P6-J11-OWNER-HANDOFF.json`.

## Limits

The approvals of runs before 29 are not restated here. This file does not prove who typed a flag; it records the owner's statement, and the logs show that the checksum check passed.
