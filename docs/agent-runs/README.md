# Agent run evidence

This directory is human-owned. The orchestrator may assemble agent
reports here. Implementation agents must not rewrite human decisions.

Each phase records:
- prompt.md: the exact work order.
- agent-report.md: the owning agent's final report.
- review-report.md: independent review, when required.
- test-report.md and logs: observed validation output.
- human-gate.md: acceptance or rejection, scope, manual interventions,
  remaining risks, and a reference to the accepted commit.
- repair-NN.md: findings, repair work orders, results, and re-review.
- commit.txt: the accepted commit hash, recorded after commit.

Preserve failed runs and rejected attempts. Label checks as SIMULATED,
LIVE, or NOT RUN. Record manual interventions honestly.
Never store secret values or hidden model reasoning.
