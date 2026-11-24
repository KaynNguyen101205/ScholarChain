WO-P12-EMR-B2-BOOTSTRAP-REPAIR-01 — F-B1 only, local unstaged
Recommended model: Opus. Effort: Medium.

AUTHORITY: continue the already owner-authorized P12 local HCL/offline work. No new approval needed. The previous writer PID2728654 has EXITED. HEAD e5dfa8458ea9fe54e6eecd14130eadbb9590390b / branch phase-12-terraform-local; index empty; vector16, controls5 and P13accepted25 hashes unchanged. Current18-file candidate matches bootstrap-1/review-0 manifest031c52d6912bd7a434b14a63d06d2a4e22aa283f6a399d5632082bf643bcbb11.

Fresh Claude orchestrator: delegate ONCE to actual infra-engineer via Agent. One writer. No recursive delegation. Read CLAUDE.md, docs/agents.md and .claude/agents/infra-engineer.md. Explicit owner restrictions override role procedure: NO Bash or shell commands, Terraform of ANY kind, AWS/MCP/account/provider/network calls, installs, Git mutations, staging/commit, P13 artifact/tests/build/import, collector/D6 or spending. Parent runs P12 checks and stores evidence. No automatic memory writes.

WRITE ONLY infra/emr-b2/checks/static_checks.py. Read its bounded lines around420 and render_j11/check_j11 around2490-2806, and read the supplied review-0/EXAMPLE-MISMATCH.json / static-offline.log / PROPOSED-REGEX-FIX-IN-MEMORY.log if needed. No broad reread or unrelated changes. All paths are under /home/namkhanh/ScholarChain; evidence base docs/agent-runs/phase-12/emr-b2-hcl-01/bootstrap-1/.

Independent full source review REQUEST_CHANGES, one verified P2 F-B1 only:
J11_TRY_RE uses [a-z_.]+ for nested names. sha256 contains digits. render_j11 therefore leaves exactly launcherArgs[7] and artifactArgs[13] as literal try-expressions instead of null with the bundled null input. Correct preview example must stay unchanged. This is the CHECKER's token substitution bug, not a Terraform evaluation finding.

Required minimal repair:
1. Change that identifier character class to [a-z0-9_.]+, keeping the exact surrounding pattern/whole-token matching.
2. Add a SMALL direct regression in existing check_j11 for the two exact tokens ${try(var.j11_localization.artifact.sha256, null)} and ${try(var.j11_localization.inventory.sha256, null)} with a null J11 preview. Assert render_j11 returns None for both, append a clear finding otherwise. Do not add a new framework, generic HCL evaluator, source locator, external dependency or unrelated mutation suite. Preserve all existing143 mutations and existing16 checks.

Parent analysis already changed the matcher ONLY IN MEMORY against the preserved snapshot and observed16/16 checks,143/143 controls PASS, exit0. That analysis made no file edit and is NOT the final repaired candidate verification. Parent will run actual repaired checker after your exit. The independent reviewer requests this direct regression and refreeze/re-review. Existing P12 launcher suite10/10+3/3 passed; do not modify it. Never run accepted P13 suite/artifact.

Keep all17 other candidate files byte-identical, especially the correct example/output/HCL/IAM/launcher and accepted P13 pins/limits. Keep five ratified control files and infra/terraform unchanged. Leave UNSTAGED. Do not write reports outside your owned path. Report exact edit and stop; do not claim any command/test ran. No permission question.
