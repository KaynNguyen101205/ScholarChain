# Record 738: hadoop-engineer 5A-HE-MS-ACC (order 730): COMPLETE

Stored by the orchestrator. The combined pin diff against C1 b72fb18c is in `738-acceptance-pins.diff`. It covers modules/hadoop, prompts and tests. The policy-file diff is in the acceptance records.

## What the orchestrator checked

- **`modules/hadoop/target/wo730/check.out.txt`:**
  - "[success] Total time: 828 s … 9:44:09 AM", 0 `[error]` lines and 0 "FAILED ***" lines.
  - markTestRun, all Passed: contractTests 2218, core 2646, core212 2646, entityResolution 135, hadoop 2343, sparkAnalytics 181; rag, services and storage ran 0.
  - The run used the network-isolated wrapper.
- **Marker:** 2026-11-12 09:44:09 -0600. Nothing under the source, test or prompt roots is newer.
- **Hashes:**

  | File | sha256 |
  |---|---|
  | DecisionPipeline.scala | 52c4dbdd |
  | DecisionPipelineSpec | 57f404a6 |
  | DecisionChainSpec | a47e2147 |
  | DecisionChainFixture | 3665c710 |
  | SyntheticScoringAcceptance | c05ae195 |
  | JOBS.md | 46f0640d |

## Owner results

- **Accepted sets.**
  - `ScoringAcceptance.Production` = {sha256:447f264a…5594}.
  - The test-only set = {DRAFT 2fd7c478}, used only for synthetic chains on the DRAFT test resource.
- **Refusal tests.**
  - The DRAFT bytes and a near miss (the accepted bytes plus one LF) are refused under Production.
  - SD-13 still refuses SYNTHETIC input under Production, for both the DRAFT and the accepted files.
- **A4 control.** REAL input under Production with the accepted MS passes SD-13 and the policy check. The test stops it before staging, so no REAL run is committed into a test tree.
- **Pin tests.**
  - Production holds the accepted hash.
  - The accepted hash equals the live policy file's bytes.
  - No main file holds the DRAFT digest or the name of the test-only set.
- **JOBS.md** states the acceptance.
- **Owner-reported stale comments:**
  - PairReviewQueuePipeline.scala:31-32 still says "DRAFT";
  - the JOBS.md authority line cites the DRAFT hash as history.

  Both are comment-only and deferred.

## Next

- A code-reviewer review of the combined acceptance change (order 739).
- Then commit C2.
