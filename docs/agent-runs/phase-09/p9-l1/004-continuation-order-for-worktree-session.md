# Record 004: launch instructions and proposed continuation order for the P9-L1 worktree session

Author: orchestrator, 2026-11-13. This is a proposal. The human issues it, edits it, or declines
it. It grants no new authority: everything stays inside human order 000 (local only; no AWS, no
provider calls, no spend; no stage, commit or push; no human acceptance recorded).

## 1. Why a fresh session

The guard roots its write checks on `CLAUDE_PROJECT_DIR`, which is fixed when a session launches.
The session that wrote records 000-005 was launched in `/home/namkhanh/ScholarChain` (Phase 5),
so its subagents cannot write the Phase 9 worktree. Phase 6 records 11-12 and Phase 8 record 006
showed that a session launched inside the worktree routes correctly, and that `cd` or
`EnterWorktree` does not.

## 2. Launch (human, in WSL)

```bash
cd /home/namkhanh/ScholarChain-phase09-rag
git rev-parse --show-toplevel        # expect /home/namkhanh/ScholarChain-phase09-rag
git branch --show-current            # expect phase-09-rag-local
git rev-parse HEAD                   # expect 234cc8ccafaa29a6a35791bcc91c0465b687d8df
git status --porcelain=v1 --untracked-files=all   # expect only docs/agent-runs/phase-09/p9-l1/000..005
claude
```

Then paste the order in §4 as the first message.

## 3. Checkpoint the new session must verify before any edit

- Toplevel, branch, HEAD and status are exactly as in §2.
- SHA-256 of records 000-005 equal the values in the orchestrator's return message for this
  record. The orchestrator computes them after writing; they are not stored in this file because
  this file is among the hashed records.
- Hook root, checked behaviourally. Have rag-engineer create and then report
  `modules/rag/src/main/scala/scholarchain/rag/runtime/package.scala`, a one-line package object,
  inside the worktree. Confirm with `git -C /home/namkhanh/ScholarChain-phase09-rag status` that it
  landed there and that no path under `modules/rag` or `docs/agent-runs/phase-09` appears in
  `git -C /home/namkhanh/ScholarChain status`. Do not compare entry counts: a concurrent Phase 5
  session keeps changing that checkout (record 001 §9). Its HEAD is expected to be `f8dc8b4`
  unless the Phase 5 session has committed; report any other value. Write the result to
  `006-session-verification.md`.
- Run `.claude/hooks/validate-agent-files.sh` once. Record its output.

## 4. Continuation order (text for the human to paste)

````text
Continue ScholarChain Phase 9 local preparation (P9-L1) in /home/namkhanh/ScholarChain-phase09-rag.
Respond in English. Human order 000 governs; records 001-005 are its preflight (005 = CR-0 APPROVE of
record 002 revision 7). Read 000-005 first and append successor records numbered from 006; never
edit 000-005.

Scope and limits: local only. No AWS, network, provider, LLM or credential access, no data
acquisition, no spending, no live adapter (not even as a fallback). Do not stage, commit, push,
stash, reset or clean. Do not write any other checkout. Do not read Phase 5 labels, return files or
evaluation examples. One sbt process at a time; JDK 17
(`sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 ...`).

Step 1 — verify the checkpoint in record 004 §3 and write record 006.

Step 2 — P9-R1 to rag-engineer (Scala 3 `rag`, which depends on `core` and `storage`; no change to
`modules/core`, `core212`, `modules/storage`, `build.sbt`, `project/*` or `docs/**`).
Write only these paths:
- `modules/rag/src/{main,test}/scala/scholarchain/rag/runtime/**`
- `modules/rag/src/{main,test}/resources/runtime/**`
- `modules/rag/RUNTIME-RAG-LOCAL.md`
- `prompts/runtime/**`
- `prompts/schemas/**`
Never write `scholarchain.rag.embedding` or `prompts/embedding`.

Implement the local runtime slice of assignment lines 1484-1574, reusing the published core records
`QueryPlan`, `EvidenceItem`, `EvidenceBundle`, `AnswerClaim`, `ResearcherAnswer`, `AnswerResponse`,
`ResearcherMetrics` and `CoauthorEdge`, and the `StableIds` formulas. Required stages, each a
narrow typed component:
- QueryPlanner: deterministic, rule-based for the fixture; allowlisted operations and templates;
  bounds from record 002 §9.
- ResearcherResolver: returns candidates; abstains on ambiguity or a missing name.
- CollaborationMetrics, PathFinder and CommunityAnalyst: read through owned ports. Implementations
  are SYNTHETIC_FIXTURE in-memory stores pinned to one graph run and one window.
- SemanticContext: through a consumer port shaped per record 003 IR-P8-1. Fake only.
- EvidenceBuilder: deterministic and semantic evidence kept apart, core IDs used.
- AnswerSynthesis: an offline fake. Deterministic templates over the bundle, plus an injection hook
  that lets a test add candidate claims. Labeled SYNTHETIC_FIXTURE. A fake response is not a
  provider execution.
- ClaimVerification: a separate stage, using the record 002 §8 rules and disposition.
- Audit: a local `p9-query-audit-v1` record containing the plan, resolved IDs, evidence IDs, metric
  versions, graph run ID, prompt, schema and model versions (fake), token counts (none for the
  fake), latency, per-claim outcome and disposition, retries, and the answer hash. It names its
  non-deterministic fields.
Version every prompt and JSON schema under `prompts/runtime` and `prompts/schemas`. The synthesis
prompt must include the "Rules for the consumer" section required by Phase 8's semantic-context-v1.
Quote it by reference to the Phase 8 document path and its uncommitted status; do not copy Phase 8
code. Configure stage timeouts and the retry bound.

Encode the fixture of record 002 §0-§3 exactly, label it SYNTHETIC_FIXTURE, and report its file
SHA-256 values. Provide a replay entry point,
`rag/runMain scholarchain.rag.runtime.FixtureTraceMain --question <ID from record 002 §7> [--inject <case from §8>] --out <dir under target/>`.
It prints and writes the full stage-by-stage trace as JSON: question → plan → resolution →
retrieval → bundle → candidate → verification → final answer → audit.

Tests: encode the expected values of record 002 §4-§9 as literals. Never compute an expectation by
calling the code under test. Cover every §7 question, every §8 case, every §9 failure and bound,
prompt-injection non-propagation, and two-run reproducibility.

Gate:
  `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt`
  `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/test`
  plus the replay of RQ1-F and RQ1-F `--inject INJ-1`, each run twice.
Write outputs under `target/p9l1-gates/R1/`. Report with the docs/agents.md contract plus prompt
versions, schemas, allowed operations, templates, verification rules, abstention behaviour, the
claim support rate on the fixture, and known failure modes.

Step 3 — the orchestrator replays RQ1-F and INJ-1 itself and writes the first-deliverable record:
the complete evidence-ID trace, fixture checksums, replay commands, and the INJ-1 candidate,
verifier outcome, cited and missing evidence, and disposition.

Step 4 — optional, human choice in record 003 IR-B-1. Either P9-B1 (build-engineer wires
`tests/adversarial/rag-runtime`) followed by P9-T1 (test-engineer writes independent adversarial
tests from record 002 only), or skip and defer independent tests to Phase 11. Default if the human
says nothing: skip.

Step 5 — P9-CR1, a read-only code-reviewer pass over the full P9 diff and the fixture-versus-record
002 agreement. Route findings to their owner, repair, and re-review until APPROVE on the final
bytes.

Step 6 — once the snapshot is stable, run one full
`sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`, alone. Record the exit code, the per-project
test counts (rag must show a nonzero count), and the duration. Hadoop deadline failures under host
load are reported as such, never "fixed".

Step 7 — handoff record: checkout, branch, baseline, HEAD and status; the requirements map; the
changed-file inventory with owners and SHA-256; replay commands; the trace; the INJ-1
demonstration; test and review results; contracts ready for Phase 10; and the record 003 ledger
updated. End with a concise English HQ handoff that separates completed local work from pending
real integration. Do not record human acceptance or claim Phase 9 complete.
````

## 5. Resume point if the session is interrupted

Resume from the highest-numbered record in `docs/agent-runs/phase-09/p9-l1/`. Re-verify §2 and the
latest record's checkpoint. Never redo a step whose record exists without writing a successor
record that says why.
