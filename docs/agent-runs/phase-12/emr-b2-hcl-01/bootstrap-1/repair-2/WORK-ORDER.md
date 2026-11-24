WO-P12-EMR-B2-BOOTSTRAP-REPAIR-02 — F-B2 contract wording only
Recommended model: Opus. Effort: Medium.

Existing owner-authorized bounded local bootstrap authoring; unstaged. Prior writer PID2838041 EXITED. Main HEAD e5dfa8458ea9fe54e6eecd14130eadbb9590390b. Current18-file candidate matches review-1 manifest932849d731464745834a1135f68515e1cf65b61e265758931b90d5c7ed4240b7. Independent reviewer verified18/18,17unchanged, F-B1 CLOSED;16checks+143mutations PASS exit0.

Fresh orchestrator delegate ONCE through Agent to actual infra-engineer, no recursive delegation. Read CLAUDE.md, docs/agents.md and role file. WRITE ONLY these4 owned files under infra/emr-b2/: outputs.tf.json, contract/b2-infra-contract.example.json, README.md, bootstrap/launch_j11.py. Only text/comment edits required below. No shell/Bash, Terraform of ANY kind, AWS/MCP/account/provider/network, installs, Git mutation/stage/commit, P13 artifact/build/tests/import, collector/D6 or spending. Parent runs P12-only verification. No auto memory writes.

Independent verified F-B2 [P2]: output config.j11Localization.bootstrapAction.launcherExitCodes (outputs.tf.json around234), matching example around549, README around101 and launcher comment line5 claim every failure runs nothing. This is FALSE for artifact timeout68 and propagated nonzero exit: the artifact already started and can leave installed files, receipts or residue (accepted P13 late-failure limits). Consumer might infer zero prior execution or safe retry. Actual code behavior is correct; do not change it or reopen P13 hardening.

Required exact bounded repair:
- Limit the no-start claim to validation, fetch or verification refusals before artifact start.
- Explicitly state that a timeout or nonzero exit after artifact start can leave partial effects, including files/receipts/residue, and does not prove no execution or authorize automatic retry.
- Keep correct distinctions:64usage/65fetch/66verification/67fetchtimeout occur before start;69RUN_NOT_STARTED means process did not start;68artifacttimeout is after start; artifact exit is propagated.
- Align output, correct example, README and launcher COMMENT only. Do not change any launcher executable statement, argument, function, constant, IAM/HCL expression/schema/checker, receipt format or other source. Keep narrative short and exact. No extra hardening or unrelated style cleanup. Leave all18 files unstaged.

Use bounded Read for the stated lines. Parent snapshot read-only source is docs/agent-runs/phase-12/emr-b2-hcl-01/bootstrap-1/review-1/snapshot/infra/emr-b2/. Parent will compare launcher AST for equality, check only these4 files changed, run relevant P12 checks/fixture after confirmed exit, refreeze and obtain final independent review. Do not run any check or claim it passed. Report edits and stop. No permission question.
