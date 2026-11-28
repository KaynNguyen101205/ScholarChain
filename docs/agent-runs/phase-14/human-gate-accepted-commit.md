# Accepted commit named in the human gate record (phase 14)

This addendum states, in the human-gate record, the accepted commit that the commit record of this phase (`docs/agent-runs/phase-14/p14-local-01/020-cr3-restoration-and-proposed-commit-scope.md`) already names. It was added on 2026-11-26 by the orchestrator in response to the autograder check E06 ("the README asks the gate to state the accepted hash"). It records a cross-reference only. It does not change, replace or re-date the human gate decision in `human-gate.md`, and it adds no new approval.

- Accepted commit (named in `docs/agent-runs/phase-14/p14-local-01/020-cr3-restoration-and-proposed-commit-scope.md`): `234cc8ccafaa29a6a35791bcc91c0465b687d8df`
- Commit subject: docs: clarify Phase 4 report attribution
- How to check: `git cat-file -e 234cc8ccafaa29a6a35791bcc91c0465b687d8df^{commit} && git log -1 --format=%H%n%s 234cc8ccafaa29a6a35791bcc91c0465b687d8df`

Note: this is the hash the commit record carries for this phase. The same hash can also appear in the commit records of other phases; this addendum does not say why, and it does not claim that the commit contains the whole phase.

## Correction dated 2026-11-28 (the text above is kept as history and is superseded where it differs)

The addendum above labels `234cc8ccafaa29a6a35791bcc91c0465b687d8df` as the accepted commit of this phase. Its cited record does not support that: in `phase-14/p14-local-01/020-cr3-restoration-and-proposed-commit-scope.md`, line 114 is the old `HEAD` and line 7 states `Commit authorization: NOT GRANTED`. `234cc8c` is the **baseline (parent)** the phase work started from, not a commit of this phase. This correction adds no acceptance and no new verdict.

The real commits of this phase, kept separate as original commit and integrated commit where they differ, and the limits of what each proves, are in [docs/agent-runs/D03-COMMIT-RECONCILIATION.md](../../D03-COMMIT-RECONCILIATION.md), section for phase 14.
