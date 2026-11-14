# Record 004: launch instructions and continuation order for the P10-L1 worktree session

Author: orchestrator, 2026-11-13. This is a proposal that carries out human order 000 within its
limits. It grants no new authority. Everything stays local: no AWS, no provider calls, no spending,
no data acquisition, no MCP enablement, and no commit, push, merge, cherry-pick or rebase. Human
acceptance is not recorded here.

## 1. Why a fresh session

The guard checks every subagent Edit or Write against the project root (`CLAUDE_PROJECT_DIR`,
`guard-dangerous.sh:313-316`). That root is fixed when the session launches. The session that wrote
records 000-016 was launched in `/home/namkhanh/ScholarChain` (the Phase 5 checkout), so its
service-engineer, build-engineer and test-engineer cannot write `/home/namkhanh/ScholarChain-phase10-services`.
P9 record 004 §1 showed that `cd` or `EnterWorktree` does not move the root, and so did Phase 6
records 11-12 and Phase 8 record 006. Doing the work through Bash or inline in the orchestrator
would bypass the guard and the one-writer rule.

## 2. Launch (human, in WSL)

```bash
cd /home/namkhanh/ScholarChain-phase10-services
git rev-parse --show-toplevel      # expect /home/namkhanh/ScholarChain-phase10-services
git branch --show-current          # expect phase-10-services-local
git rev-parse HEAD                 # expect 46f0428f3a94d16a22fbbd1c514ae70c2610c034
git status --porcelain=v1 --untracked-files=all   # expect only docs/agent-runs/phase-10/p10-l1/000..016
claude
```

Then paste the order in §4 as the first message, edited if you choose (for example decision AD-1,
record 002 §7).

## 3. Checkpoint the new session must verify before any edit

- Toplevel, branch, HEAD and status are exactly as in §2.
- The SHA-256 values of records 000-016 equal those in the orchestrator's return message. They are
  not stored in this file, because this file is one of the hashed records.
- Hook root, checked behaviourally. After P10-B1, `git -C /home/namkhanh/ScholarChain-phase10-services status`
  shows the `build.sbt` change, and `git -C /home/namkhanh/ScholarChain status --porcelain` shows no
  path under `modules/services`, `tests/integration` or `docs/agent-runs/phase-10`. The Phase 5
  checkout changes concurrently, so compare paths, not entry counts.
- Phase 9 is untouched: `git -C /home/namkhanh/ScholarChain-phase09-rag status --porcelain=v1`
  shows only `?? docs/agent-runs/phase-09/p9-l1/028-commit-handoff.md`, and its HEAD is `46f0428`.
- Run `.claude/hooks/validate-agent-files.sh` once and record the output.
- Write the result to record 017.

## 4. Continuation order (text for the human to paste)

````text
Continue ScholarChain Phase 10 local preparation (P10-L1) in /home/namkhanh/ScholarChain-phase10-services.
Respond in English. Human order 000 governs. Records 001-016 are its preflight:
- 002: service contract and expected values (revision 1);
- 003: dependency ledger (amended by 006, 009 and 011);
- 004: this order;
- 005: CR-0 (REQUEST_CHANGES);
- 006: revision 2 (R1-R18);
- 007: CR-0b (REQUEST_CHANGES);
- 008: rag-engineer consult RC1;
- 009: revision 3 (S1-S14);
- 010: CR-0c (REQUEST_CHANGES);
- 011: revision 4 (T1-T10);
- 012: CR-0d (REQUEST_CHANGES);
- 013: revision 5 (U1-U6);
- 014: CR-0e (REQUEST_CHANGES);
- 015: revision 6 (V1-V5);
- 016: CR-0f APPROVE of revision 6, with carried INFO items I-m to I-p.
"Record 002" below means the contract in effect: 002 amended by 006, then 009, then 011, then 013,
then 015, with the later record governing on conflict. Read 000-016 first, then append successor
records numbered from 017. Never edit 000-016; a change to the record 002
contract needs a new revision record with a reason and a fresh CR-0 delta review.

Scope and limits: local only. Loopback HTTP processes, the SYNTHETIC_FIXTURE p9-l1-runtime-fixture-v1,
and local build and tests. No AWS, network beyond loopback, provider, LLM, credential or MCP use; no
data acquisition, spending, deployment, image build or registry pull. Do not stage, commit, push,
merge, cherry-pick, rebase, stash, reset or clean. Do not write any other checkout. Phase 9
(/home/namkhanh/ScholarChain-phase09-rag, including untracked record 028) stays untouched and paused;
the Phase 5 checkout stays untouched, and its labels and ballots are never read. Do not copy or
import Phase 8 code, and do not resolve the P8/P9 rag-block build.sbt conflict or eed8da8's history.
Run one sbt process at a time, on JDK 17 (`sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 ...`).
Unit JVMs use /usr/lib/jvm/java-17-openjdk-amd64/bin/java. Have agents write their reports to an owned
`target/` path first; the orchestrator stores them as records.

Step 1: verify the record 004 §3 checkpoint and write record 017.

Step 2: P10-B1 to build-engineer. Only `build.sbt`, the `services` project block. Add Test roots
`tests/integration/services/src/test/scala` and `tests/integration/services/src/test/resources`
using the same pattern as the `rag` block (build.sbt:203-208). Leave the `rag` block and every
other project byte-identical. Add no dependency or plugin, and change no packaging. Gate:
`sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 services/Test/compile` and
`sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 scalafmtSbtCheck`. Report the diff. The
orchestrator verifies with `git diff build.sbt` that only the services block changed.

Step 3: P10-S1 to service-engineer, Scala 3 `services` only. Write only
`modules/services/src/{main,test}/**` and `modules/services/SERVICES-LOCAL.md`, plus an optional
`modules/services/api/**`. Implement record 002 (the revision in effect after CR-0) exactly: the
three units, their routes, health, readiness and metrics, the error model and the exact P9 mapping,
validation and bounds, idempotency, jobs, auth AD-1, evidence and explain, graph exploration, the
breakers, the non-exposure rules, and the §12 lifecycle runner. Reuse the published P9 entry point
`RuntimePipeline.fixture(...).run(PlanRequest, Vector.empty, None)` and the core codecs; rebuild no
planner, resolver, evidence model, renderer or verifier. Use only JDK HTTP (`com.sun.net.httpserver`,
`java.net.http`) and the libraries already on the `services` classpath. If something cannot be done
inside `modules/services` (a rag, core, storage or build change, or a new library), return
BLOCKED-ON with evidence and the owner, and continue the independent parts. Write the record 002
§13 tests with literal expectations. Build a fresh pipeline per run (R5/S14), citing record 008 Q3.
Resolve record 016's carried INFO items I-m to I-p as its table recommends, or report a
reasoned alternative. Document each in SERVICES-LOCAL.md. P10-CR1 checks them. Gate:
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt`;
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 services/test`;
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "export services/Runtime/fullClasspath"`;
- one execution of the lifecycle runner, writing `target/p10l1-gates/S1/`.

Report with the docs/agents.md contract, plus:
- the route table and the status-code mapping;
- the main classes and the exact start commands;
- the timeout, retry, breaker and idempotency policy;
- the thread-safety finding;
- the test-to-requirement map with counts;
- each blocked item.

Step 4: the orchestrator executes the first deliverable itself and records it (record 002 §12):
- it starts the three units with the exact commands;
- it runs the curl sequence, steps 2-11, with `X-Trace-Id`;
- it runs the runner once more;
- it records commands, statuses, the selected response fields, the dynamic IDs labelled as dynamic,
  and the PIDs started and stopped.
Tokens live only in shell variables and are never recorded. Only PIDs started by this step are
stopped.

Step 5: P10-T1 to test-engineer, writing only `tests/integration/services/**`. Write independent
adversarial and API tests from records 000 and 002 only, not from the implementation's own tests:
the assignment-required cases, the bounds, pagination, idempotency conflict and concurrency, trace
propagation, the exact P9 mapping (including the 429 policy), non-exposure of the replay switches,
ambiguity preservation, and log redaction. Leave any production defect exposed and report it.
Gate: `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 services/test`. Report exact pass, fail and
canceled counts split by owner.

Step 6: P10-CR1 to code-reviewer, read-only. The orchestrator first freezes a candidate inventory
(path, owner, SHA-256) of every changed or added path. Review it against records 000 and 002 and the
assignment Phase 10 gate. Route each finding to its owner, re-run that owner's gate and the T1
tests, freeze a new inventory, and obtain a fresh verdict until APPROVE.

Step 7: once the snapshot is stable, run one full `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`,
alone. Record:
- the exit code;
- the per-project counts from markTestRun, where services must be nonzero and is reported split
  into service-engineer and test-engineer tests;
- the duration.
Report the inherited P9 counts (rag 580 historical) separately from the new Phase 10 counts. Hadoop
deadline failures under host load are reported as such, never "fixed".

Step 8: write the handoff record. It contains:
- the checkout, branch, baseline, HEAD and status, and the changed paths with owners and SHA-256;
- the completed functionality;
- the executed request sequence with expected and observed responses;
- the test and review evidence;
- the Phases 12-13 handoff: units and entry points, endpoint and schema artifact paths with
  hashes, ports and configuration variable names, auth, the health and readiness contract, the
  timeout, retry, breaker and idempotency policies, the smoke sequence, and the remaining
  packaging and real-adapter requirements;
- the record 003 ledger updated;
- fixture versus real-integration status;
- a local acceptance proposal for the owner, not recorded as given, and a commit proposal, not
  executed.
End with a concise English HQ handoff for the owner to relay. Do not record acceptance, a signature
or a commit.
````

## 5. Resume point if the session is interrupted

Resume from the highest-numbered record in `docs/agent-runs/phase-10/p10-l1/`. Re-verify §2 and the
latest record's checkpoint. Never redo a step whose record exists without writing a successor record
that says why.
