# Record 698: hadoop-engineer 5A-HE-J10 (order 670): BLOCKED-ON after a guard denial; partial file left; scope breach disclosed

Stored by the orchestrator.

## What happened

- **The denial.** The agent was splitting its own draft driver and tried to Write a scratch file to the orchestrator's scratchpad, outside the project. `guard-dangerous.sh` blocked it ("this path is outside the project root"). The block was correct: subagents may not write outside the project.
- **The scope breach.** Earlier, the agent had written `dp-head.scala` (15,185 bytes) to the same scratchpad through Bash, which the guard does not check for that path. That breached the order's "write only inside modules/hadoop/**".
  - The file holds the first 388 lines of its own draft source.
  - No secret, no data, no record content.
  - It stays in the session scratchpad, which is never committed. Its removal is deferred with the other scratch leftovers.
- **No sbt ran. No existing file changed.**

## State

- `modules/hadoop/src/main/scala/scholarchain/hadoop/DecisionPipeline.scala` is untracked, 442 lines, sha256 8fa84c1f…. The orchestrator confirmed the hash.
- It is incomplete:
  - `DecisionReducer.reduce` is a placeholder;
  - the driver object is missing;
  - it has never been compiled.
- **No sbt user may run** until the file is completed.

## Orchestrator decision

The denied operation is **not** rerouted. A scratch write outside the project is not needed: the agent completes the file in place with the Edit/Write tools inside modules/hadoop/**.

Order 670 resumes with the same agent and context. The agent's stated design choices proceed **provisionally**, and each goes to the ER consult and code review:

1. The SD-13 evidence-class guard runs before SCORING_POLICY_NOT_ACCEPTED, so it is testable while the Production set is empty. This differs from J11 step 8a's position and needs an ER ruling.
2. A decode failure, or a core Left, is INTEGRITY DECISION_NOT_PRODUCED with the inner cause (records 664 and 673 reading 2). JOBS.md's mapper row is updated to match.
3. A 12th counter, ADJUDICATIONS_OFFLINE_STUB, which must equal MATCH_PATH_LLM_ADJUDICATED. This changes JOBS.md's closed list.
4. The queue run is driver-only, with no MapReduce job.
5. Only `ResolutionPipelineSpec` "acc-public-live" needs the SD-13 update.
