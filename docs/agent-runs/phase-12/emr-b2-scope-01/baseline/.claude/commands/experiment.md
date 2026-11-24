---
description: Route a controlled ScholarChain experiment to experiment-engineer
argument-hint: <manifest-path>
disable-model-invocation: true
---

# Experiment

Manifest: $ARGUMENTS

Responsible agent: `experiment-engineer`. Use it through the orchestrator.

## Gates

1. The manifest is committed and the human approved its resource limits.
2. The tree is clean, and the commit SHA and dataset snapshot are recorded.
3. No production code changes during a run.
4. Raw results stay immutable, and failed runs are kept.

Store results under `reports/experiments/` or `experiments/`. Route conclusions to `documentation-engineer`.
