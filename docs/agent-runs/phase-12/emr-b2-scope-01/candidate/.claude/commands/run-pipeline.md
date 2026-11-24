---
description: Run the bounded ScholarChain data pipeline through deploy-engineer
argument-hint: <environment> <dataset-snapshot> <run-config>
disable-model-invocation: true
---

# Run pipeline

Request: $ARGUMENTS

Responsible agent: `deploy-engineer`. Use it through the orchestrator.

## Gates

1. The human has approved the environment, dataset snapshot, and EMR capacity bound in this conversation.
2. The infrastructure for that environment is deployed from an approved plan.
3. The run uses `scripts/run-bounded-pipeline.sh` only, and never scales beyond the approved bound.

Record dataset snapshot, run IDs, configuration, and output locations under `reports/deployments/`. A full-corpus or larger run needs a separate human approval.
