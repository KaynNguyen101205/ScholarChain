# Record 015: human order, P8-L2 continuation (verbatim)

Received from the human on 2026-11-13 after record 014, and archived by the orchestrator. The text
between the fences is the human's message exactly as given. It supplies no acceptance and no commit
authorization.

````text
Continue P8-L2 in the current isolated Phase 8 worktree. Respond entirely in English.

Acceptance and commit remain pending. Do not stage, commit, merge, push, modify another worktree, perform cleanup, invoke real providers/AWS or spend money.

Read the P8-L2 acceptance package and inspect the actual carried-chunk metadata behavior before changing it.

Proposed local acceptance dispositions:
1. Successful vectors may be persisted after a partial batch failure, but an incomplete generation must remain unavailable for serving.
2. Keep bounded per-run maxAttempts for this fake-only slice. Document that cross-run quarantine is not implemented; correct the imprecise “one attempt” wording without rewriting the original frozen expectations.
3. Resolve carried metadata rollback as described below.
4. Defer real-adapter mutation/versioning policy to the D-1–D-6/D13 coordination decisions. Do not implement a cloud policy here.

CARRIED METADATA

Through test-engineer, independently test:
- Select model A.
- Update non-key metadata such as sourcePointer while keeping identity/text compatible.
- Switch to model B, then back to A using carried chunks.
- Assert the exact readable metadata and unchanged vector identity where applicable.

Establish whether an older target generation silently restores obsolete metadata. Distinguish source-document metadata from model-specific configuration and run/audit fields.

Through storage-engineer:
- Define the authoritative source for the locally mutable metadata fields.
- If rollback occurs, implement the smallest repair that preserves current authoritative metadata without re-embedding unchanged compatible text.
- Preserve target-model fingerprints, PB3 membership validation, PB5 key checks, the previous selection on failure and unrelated indexes.
- If safe reconciliation is impossible, reject selection explicitly rather than silently serve obsolete metadata.

Do not copy metadata wholesale across models or invent the pending shared runId/loadRunId contract.

VALIDATION AND EVIDENCE

Preserve the original frozen expectations. Record the additive metadataUpdated report fields as an explicit successor expectation/deviation. Confirm that removing only those intended additions reproduces the earlier report hashes; do not claim original byte identity.

Run focused and independent tests. Replay relevant PB1/PB2/switch cases and Runs A–D. If implementation or test inputs change, run one final sbt check after focused checks pass and obtain read-only code review. Reuse existing full-check evidence only if its covered executable inputs remain unchanged.

PHASE 7 HANDOFF

The existing handoff is pinned to e0fb89f. Read, without switching branches:
- 9dd4f11ae5c3eaf6f1abf4079a59b4717c205114:docs/agent-runs/phase-07/phase-7b/028-decision-proposals-revision-6.md
- 9dd4f11ae5c3eaf6f1abf4079a59b4717c205114:modules/storage/HANDOFFS.md
- Relevant scholarchain.storage.vectors implementation at that same commit.

Append a successor handoff identifying concrete changes or confirming unchanged relevant interfaces. Preserve the old handoff. Do not approve D-1–D-6 or claim real integration.

Return the carried-metadata finding, chosen local rule, observed test/review evidence and a successor acceptance package with an exact file list and full hashes. Distinguish the completed P8-L2 work from the separate read-only D-1–D-6 consultation; do not claim that consultation complete unless its requested trace and six-row table are actually provided.

No human acceptance or commit authorization is supplied by this message.
````
