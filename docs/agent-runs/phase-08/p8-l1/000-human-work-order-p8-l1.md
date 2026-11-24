# Record 000: human work order P8-L1 (verbatim)

Received by the orchestrator on 2026-11-12 in the main session rooted at `/home/namkhanh/ScholarChain`.
The text between the fences is the human's order exactly as pasted.

````text
WORK ORDER P8-L1 — LOCAL EMBEDDING QUEUE, DEDUPLICATION AND MODEL REBUILD

You are the ScholarChain Phase 8 orchestrator. Execute the authorized local preparation through the repository's owning agents. Explain progress and the final handoff to the human in Vietnamese. Keep code, work orders and repository evidence in English.

Do not stop at a plan. Implement, run, test, repair and obtain independent review for every unblocked local item.

AUTHORIZATION AND CHECKPOINT

- User environment: WSL; main checkout ~/ScholarChain.
- Phase 4 local acceptance: 6a4182d921fed1d625607a66621ff443b14a51db.
- Phase 4 report addendum: 234cc8ccafaa29a6a35791bcc91c0465b687d8df.
- Phase 5 remains OPEN. Its 200-pair evaluation is reconciled in its own chat.
- The instructor permitted preparation of later phases in parallel.
- This order authorizes local preparation only.
- No AWS execution, cloud quota probes, external inference/embedding calls, new data acquisition, deployment or paid runtime activity.
- The USD 25 ceiling covers AWS and external runtime providers COMBINED. It is not authorization to spend.
- Preserve Bedrock configuration. The instructor approved the external fallback for the stated Bedrock quota restriction: Voyage for embeddings and Anthropic for answer synthesis. Our account's Bedrock quota remains UNVERIFIED. Do not claim otherwise or automatically activate the fallback.

1. READ SOURCES AND CHECK THE ACTUAL LOCAL STATE

Before edits, read:
- ~/cs441-reference/course-project/README.md completely, concentrating on Phases 7 and 8, vector requirements and phase gates.
- Applicable AGENTS.md files, CLAUDE.md and docs/agents.md.
- storage-engineer, rag-engineer, test-engineer and code-reviewer role files.
- Existing Phase 7/8 work orders, published contracts and owner handoffs, where present.

Record the reference repository revision and README hash. If a source is unavailable, report the exact missing source; do not pretend to have read it.

Run read-only checkpoint commands in ~/ScholarChain:

    cd ~/ScholarChain
    git rev-parse --show-toplevel
    git branch --show-current
    git rev-parse HEAD
    git status --porcelain=v1 --untracked-files=all
    git worktree list --porcelain

Check the two Phase 4 commits locally and record upstream status without fetching. Record existing dirty paths without opening or copying Phase 5 held-out labels, candidate IDs or individual review forms.

Preserve the active Phase 5 checkout, index and uncommitted work. Do not stash, reset, clean, switch branches there, or commit its work.

2. ESTABLISH AN ISOLATED IMPLEMENTATION CHECKOUT

Prefer an existing isolated Phase 8 checkout with a documented agreed baseline.

Otherwise use a documented committed baseline agreed for parallel preparation. If none exists, use the accepted addendum commit 234cc8ccafaa29a6a35791bcc91c0465b687d8df as the baseline for this local fixture slice, provided the object exists and the required ownership/build controls are present.

Create a new uniquely named Phase 8 branch and worktree outside ~/ScholarChain. Never overwrite an existing directory or reuse an unrelated branch.

Do not use uncommitted Phase 5 work as the baseline. Do not copy its working tree into the new checkout. Reuse later contracts only from explicitly published, pinned artifacts.

Before specialist edits, ensure the Claude session and CLAUDE_PROJECT_DIR resolve to the isolated checkout and its applicable controls are loaded. If a fresh session is required, give the exact command to reopen there and continue this work order. Do not bypass hooks or edit the active checkout to solve worktree setup.

Archive the selected baseline SHA, checkout path and initial status.

3. ROUTE OWNERSHIP AND CONTRACTS

Delegate separate work orders:
- storage-engineer: modules/storage/** only.
- rag-engineer: modules/rag/** and prompts/** only.
- test-engineer: independent tests under existing owned/wired tests/**.
- code-reviewer: read-only review; orchestrator archives the verdict.

The orchestrator may assemble human-owned evidence under docs/agent-runs/phase-08/**.

Storage owns the manifest queue, persistence/retry behavior, local vector-store fake and ingestion orchestration.
RAG owns deterministic document rendering/chunking, fake embedding behavior and semantic-context preparation.

Respect the dependency direction: rag may depend on storage; storage must not depend on rag. Reuse published Phase 7 ports and shared contracts. Do not create a competing vector adapter or edit files currently owned by another phase without coordinating with that owner.

Shared domain/configuration contracts belong to domain-engineer. Build structure belongs to build-engineer. Route necessary changes through those owners. If core changes are necessary, explicitly require both Scala 3 core and Scala 2.12 core212 compatibility and tests.

If a shared contract is pending, continue private fixture and module-local work that does not depend on it. Mark temporary seams as local preparation, not accepted integration contracts.

4. IMPLEMENT THE LOCAL PIPELINE

Use synthetic fixture text only. Do not invent real researcher summaries, fetch abstracts or invoke an LLM.

Implement:
- Deterministic rendering for researcher profiles, collaboration communities, representative papers, collaboration paths and topic/institution summaries.
- A documented, versioned chunking/text-rendering policy.
- A bounded durable local manifest queue with resumable states, retry limits and failure records.
- A deterministic fake embedder with a documented algorithm and version. Do not use process-randomized hashes.
- Local source-document storage and a fake vector sink.
- A runnable local entry point using the existing build.

Support these logical indexes:
- researcher-profile-v1
- collaboration-community-v1
- paper-abstract-v1
- collaboration-path-v1
- topic-institution-summary-v1

Keep logical index names separate from physical model/configuration generations.

For each item retain:
- Stable source/entity/document/chunk identity.
- Document type, provenance and source pointer.
- Relevant researcher/community/work IDs and optional temporal/topic/institution fields.
- Render/chunk policy version.
- Hash of the exact UTF-8 text submitted for embedding.
- Provider, model ID/version, dimension and applicable embedding configuration.
- Compatibility fingerprint, vector key, index generation and run ID.
- Queue outcome, attempt count and failure reason where applicable.

Keys must be deterministic across retries and runs. A run ID must not change document identity. Distinguish logical document identity, content revision and embedding/index generation.

The same vector key must never silently identify different text. Define an explicit revision/collision policy and test it.

Deduplication must consider the content and complete embedding compatibility fingerprint. Equal dimensions alone do not establish model compatibility.

Store full text separately from compact vector metadata. Resolve every fixture vector's source pointer and verify its text hash. Label local pointers as local; do not claim real S3 retrieval.

Record RunLedger-compatible events through a published port if available. Otherwise retain a clearly labeled local event record and track the missing integration contract.

5. EXECUTE THE REQUIRED FIXTURE RUNS

Use a small frozen fixture covering all five logical indexes. A suggested fixture is five unique valid document units plus one exact duplicate input.

Run A — fake model A:
- Persist the queue and output state.
- Verify one successful embedding/write per unique eligible unit.
- Report input, unique, duplicate, embedded, written, skipped and rejected counts.

Run B — identical fixture and configuration:
- Use a separate process invocation against Run A's persisted state.
- Require zero new embedding calls and zero new vector writes.
- Require unchanged keys, text hashes and index counts.
- Report duplicate inputs separately from already-current items.

Run C — changed model:
- Keep the dimension the same while changing model identity/version, so the test catches dimension-only compatibility checks.
- Re-embed all eligible units in the affected indexes and build a separate local generation.
- Validate completeness and compatibility before selecting that generation.
- Do not mix old/new model vectors or serve mismatched query embeddings.
- Preserve the old fixture generation for inspection; no destructive cloud operation is authorized.
- Verify an unrelated index/configuration remains unchanged.

Also test dimension mismatch separately.

If using the suggested fixture, independently establish the expected counts before execution. Do not manufacture observed results to match them.

6. ADD MEANINGFUL FAILURE AND CONTRACT TESTS

Cover:
- Deterministic output across process restarts and input reordering.
- Stable keys and exact text hashing.
- Changed text and duplicate-key/different-text behavior.
- Changed model with unchanged dimension.
- Incorrect vector dimension, non-finite values and malformed metadata.
- Query/index fingerprint mismatch.
- Interrupted/resumed queue processing.
- Bounded retries and a permanent failure that is not falsely marked successful.
- Failed rebuild leaving the previous generation selected.
- Source-pointer/hash integrity.

If local retrieval is implemented, use explicit fixture neighbor expectations and label results as fake-contract evidence. Fake-vector retrieval does not measure production semantic quality.

7. PROVIDER CONFIGURATION EXAMPLE

Provide a credential-free example, through the proper owner, with:
- fake as the local default.
- Bedrock preserved as a selectable option.
- Voyage as an explicit fallback option.
- Provider/model identifiers, dimension, normalization/input settings where applicable, chunk-policy version and index fingerprint.
- Credential references/placeholders only; never secret values.
- Real execution disabled by default.
- Quota status explicitly UNVERIFIED.
- A note that the combined runtime budget is USD 25 and calls require separate authorization.

Use published configuration contracts. Do not invent current real model IDs, capabilities or dimensions. If no verified provider/model configuration exists, use clearly marked non-executable placeholders and record the approval dependency. Validate the local example without contacting any provider.

8. VERIFY AND REVIEW

Run focused storage/rag tests, the bounded local ingestion/replay/rebuild demonstration and sbt check in the isolated checkout. Preserve command lines, exit codes, counts and raw outputs.

Use independent test-engineer validation and read-only code-reviewer review. Route findings to the owning implementation agent and rerun affected checks after repairs.

Never report a canceled, interrupted or unexecuted check as PASS. Record exact failures and limitations.

Do not change constitution, hooks, permissions, dependency versions or unrelated files merely to make checks pass.

9. DELIVER EVIDENCE AND HQ HANDOFF

Archive the exact work order, checkpoint/baseline, owner reports, fixture hashes, expected-versus-actual results, runnable commands, provider example, test output and final review under owned Phase 8 evidence paths.

For EVERY pending integration dependency, record:
- Producer/owner.
- Exact required artifact or contract.
- Required revision/hash, or explicitly NOT YET PUBLISHED.
- Consumer and blocked capability.
- Exact local rerun command, or a runnable command template with unresolved arguments explicitly named.
- Condition that releases the dependency.

Track at least:
- Approved real provider/model configuration and verified quota/access.
- Authorized source documents and provenance.
- Phase 7 vector/object/ledger contracts and their revisions.
- Phase 6 graph-derived context and accepted Phase 5 identities where required.
- Separate authorization for AWS execution, external calls and spending.

Keep synthetic fixture evidence, real-data local results and real AWS integrated results in separate categories. Unexecuted categories remain NOT RUN.

Return in Vietnamese:
1. Actual branch, baseline, isolated checkout and changed-path scope.
2. Completed local work.
3. Expected versus observed Run A/B/C counts.
4. Test commands, outcomes and reviewer verdict.
5. Artifacts ready for Phase 7/9 consumers, with revisions.
6. Dependency table and rerun instructions.
7. Next acceptance gate.

Use the repository's required owner report fields.

Do not claim Phase 8 completion. At most report this local preparation slice as ready for human acceptance after owner gates and independent review. Full Phase 8 remains open pending authorized real ingestion and the remaining assignment gates.

Do not merge, push, commit an acceptance, or record human approval on the user's behalf. Continue every independent authorized local item while individual dependencies are pending.
````
