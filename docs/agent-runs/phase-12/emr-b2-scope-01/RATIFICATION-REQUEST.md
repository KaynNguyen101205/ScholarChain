# P12 EMR B2 scope amendment — ratification packet

Status: AWAITING HUMAN RATIFICATION; NOT APPLIED.
Baseline branch: phase-12-terraform-local
Baseline HEAD: e5dfa8458ea9fe54e6eecd14130eadbb9590390b

## Exact proposal
Only five controlled files change:
- CLAUDE.md: acknowledge the independent infra/emr-b2 Terraform root.
- docs/agents.md: add infra/emr-b2/** to infra-engineer ownership.
- .claude/agents/infra-engineer.md: align its routing description.
- .claude/hooks/guard-dangerous.sh: add only anchored infra/emr-b2/*.
- .claude/hooks/fixtures/guard-cases.tsv: append nine inert boundary/regression rows.

proposal.patch SHA-256:
879045a9fffa906d535f3997c945c7bbfc07b923a66c481330f20bb66fec32bd
candidate-manifest.sha256 SHA-256:
c98bf82bf0862afdf221ea579bc6ce2ffc0d5a8290e93a4182f4236e3cdaf5f2
OFFLINE-RESULTS.json SHA-256:
1992d278322590b8c043bcaf816b06ae84043a5e5d5686c66375fb5c30b935ec

## Checks actually run by the parent orchestrator
Full guard harness baseline: 653 rows, 2406/2406 pass.
Full guard harness proposal: 662 rows, 2433/2433 pass.
Additional focused checks: 234/234 pass (Write/Edit, all 18 roles,
three process directories, near-name and traversal boundaries).
Both existing constitutional validators: 18 agents, zero findings.
Shell syntax 10/10, JSON parsing 4/4, copied executable modes retained.
All 33 active controlled hashes unchanged. Vector manifest 16/16 matches.
No new symlink fixture or live Claude hook delivery is claimed.

## Independent review
The independent code-reviewer inspected exact proposal bytes, hashes,
runner and retained output. VERDICT APPROVE for this frozen proposal only.
Report: INDEPENDENT-REVIEW.md. No finding or additional repair requested.

## Required ratification clauses
.claude/agents/factory-engineer.md:23:
All controlled files are constitutional. Every change to one, however small,
is a constitutional change and follows the rules below.
:29 requires a human-ratified authority matrix before widening tools,
ownership or autonomy, including adding an owned path.
:106:
No constitutional change is effective before human ratification and session restart.
docs/agents.md:118 also requires the factory diff, human ratification and restart.

## One requested decision
Ratify this exact five-file patch, authorize its unstaged application after
rechecking the recorded before hashes, and start a fresh P12 Claude session
before invoking the authorized infra-engineer HCL work order.
This does not authorize changes to other controlled files, tools/permissions,
staging/commit, state bootstrap, Terraform init/plan/apply, AWS or spending.

## Pending implementation
WORK-ORDER-HCL-AFTER-RATIFICATION.md is an English draft, recommended
Claude Code Opus / High, NOT DISPATCHED. No HCL candidate has been authored.
WATCHDOG-INTERFACE-DRAFT.md records proposed P12/P13 split and ordering;
a response/schema from P13 is pending. The separate-root decision is settled.
