# Record 568: hadoop-engineer 5A-HE-ACC: ACC = {d537eacd…}, DRAFT regressions on a pinned fixture (order 561)

Stored by the orchestrator.

## Orchestrator verification (observed)

- **ACC:** `ResolutionAcceptance.Production.acceptedSha256s` (`ResolutionAcceptance.scala:45`) is the accepted hash. File hashes:

| File | sha256 |
|---|---|
| `ResolutionAcceptance.scala` | 6b60e4a1… |
| `ResolutionPipeline.scala` (comments) | 382d2e85… |
| `ResolutionPublication.scala` (comments) | 101424a9… |
| `DecisionRunGate.scala` (comment) | 408f3561… |
| `ResolutionChainFixture.scala` | 73ea1711… |
| `ResolutionAcceptanceSpec.scala` | c1ca0455… |
| `ResolutionGateSpec.scala` | f208dd54… |
| `ResolutionPipelineSpec.scala` | bebf874a… |
| `ResolutionRunnerSpec.scala` | 666cbcdb… |
| `JOBS.md` | 10c25c49… |
| New: DRAFT fixture `src/test/resources/resolution/researcher-resolution-v1.draft-cf75487f.md` | cf75487f… |
| New: `DraftPolicyFixture.scala` | fa4f9a52… |

- **Order diff:** `568-hadoop-acc.diff` = scratchpad `561-order-final.diff`, b2f9e690…, covering the 12 files.
- **Probe:** the temporary `AccProbeTemporarySpec.scala` is gone.
- **Gate log** (scratchpad `561-hadoop-test.log`): `hadoop/scalafmtCheckAll` passed; `hadoop/test` gives "Tests: succeeded 2247, failed 0, canceled 2", "All tests passed", `[success] Total time: 552 s`. Both cancellations are the existing permission self-cancels.

## Owner's report (summary)

- **Tests that bite:**
  - Production = {d537eacd…}. It refuses the final DRAFT, all 5 earlier DRAFT revisions (incl. A16 at HEAD, 7c7b8abd…), the stand-in, and near-miss and arbitrary values.
  - The live file hashes to d537eacd… and is accepted.
  - The DRAFT fixture is still refused X-9 before publication, with no run directory, both in process and through the runner.
  - The test-only F-17 set stays test-only.
  - The accepted digest appears only in `ResolutionAcceptance.scala`.
- **JOBS.md hunks:** at 1651, 1758, 1958, 1975, plus one inserted paragraph after 1987. They are kept off the A17 lines. The insertion is separated from the A17 hunk at 1987 only by a blank line.

## Process

- The owner's combined cleanup command was denied by `guard-dangerous` (recursive deletion of probe output under `target/`); it was not retried.
- On the orchestrator's instruction, only the agent's own probe source file was then removed, with a single non-recursive `rm`.
- `modules/hadoop/target/resolution-pipeline/acc-probe-live` (git-ignored probe output) is left in place for the human. Do not `sbt clean`, which would also remove `target/5a`.

## Finding for the human and ER (no change made)

With the accepted policy, the public `ResolutionPipeline.run` over the SYNTHETIC test chain committed (SUCCEEDED, S4, evidenceClass SYNTHETIC), and the public `ResolutionGate.openResolution` ACCEPTED that run. Under Production, nothing refuses SYNTHETIC-derived input; step 8a guards only non-Production sets. This is existing design. Downstream consumers must check `evidenceClass`. Whether Production should refuse SYNTHETIC input is an open decision.
