---
description: Route an approved ScholarChain deployment to deploy-engineer
argument-hint: <commit> <plan-checksum> <environment>
disable-model-invocation: true
---

# Deploy

Request: $ARGUMENTS

Responsible agent: `deploy-engineer`. Use it through the orchestrator. Do not deploy from the main session.

## Gates

Stop unless the human has stated all of these in this conversation:

1. Approved commit SHA, Terraform plan checksum, target account, Region, and environment.
2. Cost bounds, and no unexplained destroy or stateful replacement.
3. `code-reviewer` APPROVE for the commit.

The agent must find a clean tree, run only `scripts/deploy.sh` and `scripts/smoke-test.sh`, verify image digests, and follow the rollback gate on failure.

Store the deployment report under `reports/deployments/`.
