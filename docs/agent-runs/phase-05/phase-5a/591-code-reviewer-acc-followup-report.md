# Record 591: code-reviewer 5A-CR-ACC-2: APPROVE, hadoop acceptance follow-up (order 589 / record 588)

Stored by the orchestrator. Read-only review; the reviewer has no Bash, so the orchestrator's hashes in record 588 stand.

## Verified

- **Finding 1 of review 583: CLOSED.** It is not vacuous, because the DRAFT controls run through the same entry and reach the rules step and step (b).
  - (a) `ResolutionPipelineSpec.scala:208-225` drives the public `run` (Production) with the live accepted policy and asserts no X-9. The DRAFT control is at :221-224.
  - (b) `ResolutionGateSpec.scala:192-227` drives the public `openResolution`: not POLICY_NOT_ACCEPTED for d537eacd…, and the DRAFT hash is still refused. The seam control is at :214.
- **SD-13 stays OPEN.** Neither test asserts commit, publication, outcome or evidence class.
- **Finding 3: CLOSED** (`ResolutionAcceptanceSpec.scala:256-264`).
- **JOBS.md:** the 1647 and 1981 hunks are accurate and limited to the named statements.
- **No main-source change.**
- **Owner's risk note:** the class-scan control is independently biting for its intended failure mode (the literal moving out of `object Production`). Optionally, move it above the source control to observe the bite directly.

## NITs (owner hadoop-engineer; not blocking; next JOBS.md or spec touch)

1. `JOBS.md:1647` still says "J11 has run only on the SYNTHETIC test chain, through the F-17 seam". This is now false: the new public-run test runs J11 under Production on the SYNTHETIC chain. Also, the parenthetical at `:1989` still lists two items that are now re-pinned.
2. `ResolutionPipelineSpec.scala:219`: add `assertResult(Some("S4"))(r.bindingState)` so the test cannot go silently vacuous. This does not pin SD-13.

**Still open for the human:** SD-13. The new test commits a SYNTHETIC run under Production into git-ignored `target/` on every run.
