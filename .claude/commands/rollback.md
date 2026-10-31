---
description: Route a human-approved ScholarChain rollback
argument-hint: <environment> <target-revision> <reason>
disable-model-invocation: true
---

# Rollback

Request: $ARGUMENTS

Responsible agent: `deploy-engineer` during a deployment, otherwise `incident-responder`. Use one, through the orchestrator.

## Gates

1. The human has named the environment and target revision in this conversation.
2. The target is a previously deployed revision.
3. A rollback that touches a schema or data, or destroys anything, stops for human escalation.

Autonomous action is limited to gathering evidence, running `scripts/rollback.sh`, and running `scripts/smoke-test.sh`. Do not repair data. Do not edit Terraform, scripts, or source.

Record the result in the owning agent's report path.
