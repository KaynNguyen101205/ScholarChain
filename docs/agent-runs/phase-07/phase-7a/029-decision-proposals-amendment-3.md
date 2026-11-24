# Record 029: decision proposals, amendment 3 (amends record 026 D-1 and D-3)

Orchestrator proposals for human review; not decisions, not implemented. Records 022 and 026 are kept as
written. The current proposal set is: record 026 D-2, D-4, D-5, D-6 unchanged; D-1 and D-3 as amended
below (code-reviewer R3-7 and R3-8, record 028, verified by the orchestrator).

## D-1 amendment (R3-8)

Add to D-1 "Edits/tests": the publisher plan-run check requires extending the `StageLoader` port
(`replay/CrossStore.scala:16-19`, today only `store` and `loadAndVerify()`) to expose the run its plan
names, so `CrossStorePublisher` can refuse a stage whose plan run differs from the ledger run; tests for
that refusal. Storage-only change.

## D-3 amendment (R3-7): nodes and relationships need different rules

- **Gap**: record 026 D-3 relied on "new policy or window → new identities". That holds for relationships
  (`ce1`, `ge1` include the policy) and for vectors (new index version), but not for nodes: Researcher,
  Work, AuthorMention, DatasetSnapshot and TextChunk IDs do not depend on policy or window
  (`StableIds.scala:50, 79, 110, 222, 235`), every node carries `runId` (`LoadFiles.scala:376-381, 487, 540`),
  and loads never update. Under D-3 as written, a second run under a new policy is Rejected on every
  shared node.
- **Proposed (recommended)**: split the rule by element kind.
  - **Relationships and vectors: run-owned** (D-3 as in record 026): one owning load run, resume-not-replace,
    new identities for a new policy/window (relationships) or a new index version (vectors); exact run
    gating (D-4) applies to them.
  - **Nodes: run-independent shared reference data.** Node rows carry `producerRunId` (lineage) but no load
    run; their content comparison excludes any run field. An identical node in a later run is a no-op;
    different content under the same node ID stays a conflict that needs a human-approved update policy.
    Gating is applied through relationships: runtime templates reach data via run-gated relationships, so an
    unpublished run exposes at most bare node identities, not collaboration facts. STORAGE.md's per-reader
    visibility table must say so explicitly.
- **Alternatives**: a separate graph (database or cluster) per run (cost and approval, not recommended under
  the USD 25 ceiling); human-approved cleanup of nodes before each new-policy run (destructive each time).
- **Unverified dependency (unchanged)**: the identical-row no-op is a fake assumption, not a record-003 fact;
  node sharing depends on it more heavily, so a separately approved AWS suite must confirm it before
  real integration.
- **Impact**: storage only (Neptune load files, validation, goldens, STORAGE.md visibility table, HANDOFFS
  P6-10); test-engineer ContentOracle and T1 baseline expectations for node `runId`.
- **Local acceptance**: not affected; needed before a second real run under a new policy.
