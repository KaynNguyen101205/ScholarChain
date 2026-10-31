---
description: Route ScholarChain incident diagnosis to incident-responder
argument-hint: <symptom-or-alarm>
disable-model-invocation: true
---

# Incident

Symptom: $ARGUMENTS

Responsible agent: `incident-responder`. Use it through the orchestrator.

## Gates

1. Diagnosis is read only.
2. Rollback requires `/rollback` and its gates.
3. Data, security, and destructive actions escalate to the human.

The report goes under `docs/incidents/` with the fields the role file requires. Route each fix to the owning agent. Do not fix inline.
