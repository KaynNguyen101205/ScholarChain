# Record 030: work order P8-S4 to storage-engineer (promotion blockers, documentation only)

Issued by the orchestrator while preparing the P8-L1 acceptance package. Stored verbatim.

```text
WORK ORDER P8-S4 — Phase 8 local preparation P8-L1, storage-engineer, documentation only

Worktree / project root: /home/namkhanh/ScholarChain-phase08-embedding. Write only
modules/storage/EMBEDDING-LOCAL.md. No Scala, test, build or docs/** change. Do not run sbt or any
build. Do not change behaviour: these limitations stay as implemented; do not expand scope.

1. Add a section "Promotion blockers (must be resolved before real integration)" that retains,
   verbatim in substance:
   a. Metadata-only changes are treated as already current: identical text with changed
      sourcePointer, provenance, ID lists or timeWindow is SKIPPED_CURRENT or reused and the stored
      vector metadata stays stale. Real integration needs a defined metadata update/invalidation
      policy covering filterable metadata and provenance (owner of the decision: storage-engineer
      with domain-engineer, since chk1 identity is a core contract).
   b. One permanent provider failure rejects every unit in its batch (batch-level scope, 1 attempt
      each). Real ingestion needs an accepted failure-isolation policy (for example per-unit
      isolation or batch splitting) compatible with the attempt-accounting invariants.
   Cross-reference the existing limitation text and pinning tests (ReviewRepairsSpec "F2 pinned
   limitation" and "F3 pinned decision"). Also list the commit-without-swap limitation there as a
   promotion consideration.
2. Wording fixes from review P8-CR3 finding F-B (record 025): line ~195 "the provider's reason"
   (provider exceptions use a storage-built reason "provider exception <class>: <msg>"), and line
   ~203 "A new run ID retries them" (make the referent the failed units). Verify against
   EmbeddingIngestion.scala (read-only).

No AWS, network, credentials, data acquisition or spending. Do not touch other checkouts. Do not
commit or push. Never hand-edit the generated test marker. A denied operation is never retried
through another tool.

REPORT: the repository report contract, each changed line range with the justifying code line,
and the full SHA-256 of the final EMBEDDING-LOCAL.md.
```

## Outcome (orchestrator summary; report text is model output)

STATUS COMPLETE, documentation only. `modules/storage/EMBEDDING-LOCAL.md` (410 lines), SHA-256
`5bb3ca96933af8b7e19f3dbd6da08d7bfab327ae412f5094f7b7bf7c63acf1da` (re-computed by the orchestrator).
Lines 195-198: "the failure reason" (provider-returned reason, or storage-built
`provider exception <class>: <message>`; EmbeddingIngestion.scala:714-718). Lines 205-208: failed
units are attempted again only under a new run ID with a fresh attempt budget (ManifestQueue.scala:60-61).
Lines 358-386: new section "Promotion blockers (must be resolved before real integration)":
(a) metadata-only changes treated as already current -> needs a metadata update/invalidation policy
covering filterable metadata and provenance (storage-engineer with domain-engineer); (b) one
permanent provider failure rejects every unit in its batch -> needs an accepted failure-isolation
policy preserving attempt accounting; (c) commit-without-swap consideration (not test-pinned).
No sbt run; no behaviour change.
