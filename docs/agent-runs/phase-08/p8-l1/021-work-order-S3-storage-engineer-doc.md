# Record 021: work order P8-S3 to storage-engineer (documentation correction N1)

Issued by the orchestrator after P8-CR2 (record 020). Stored verbatim.

```text
WORK ORDER P8-S3 — Phase 8 local preparation P8-L1, storage-engineer, documentation only

Worktree / project root: /home/namkhanh/ScholarChain-phase08-embedding. Write only
modules/storage/EMBEDDING-LOCAL.md. No source, test, build or docs/** change. Do NOT run sbt: an
integrated `sbt check` owned by another agent is running in this worktree right now.

Read docs/agent-runs/phase-08/p8-l1/020-review-CR2-code-reviewer.md, finding N1 and the second
RISKS item, and verify each against the code before editing.
1. N1(a) EMBEDDING-LOCAL.md:251-256: documentType is part of the vector key; a changed
   documentType with identical text is a new key (re-embedded, previous key retired), not
   SKIPPED_CURRENT. Make the F2 limitation list exact: name only fields that are NOT in the key or
   the content revision.
2. N1(b) EMBEDDING-LOCAL.md:195-196: state the exact detail prefixes, including the
   "retry limit <n> reached: " prefix that precedes the batch-scope prefix for a transient failure
   at the retry limit.
3. Add to Limitations: a target generation can keep chunks that were never live in the selected
   generation if a commit happened without the selection swap (for example a crash between them);
   those chunks are served after a later switch. State it exactly as the code behaves.

No AWS, network, credentials, data acquisition or spending. Do not commit or push. Never hand-edit
the generated test marker. A denied operation is never retried through another tool.

REPORT: the repository report contract, with each changed line range and the code line that
justifies it.
```

## Outcome (orchestrator summary of the storage-engineer report; report text is model output)

STATUS COMPLETE. Only `modules/storage/EMBEDDING-LOCAL.md` modified: lines 195-203 (exact rejection
detail prefixes, incl. `retry limit <n> reached: ` before the batch scope; justified by
EmbeddingIngestion.scala:792-801, :999, :1022), lines 258-276 (F2 limitation list made exact;
`documentType` is in the key, so a change re-embeds or reuses and retires the old key; justified by
EmbeddingModel.scala:255-262, EmbeddingIngestion.scala:611-624, :847-855), lines 363-373 (new
limitation: commit-without-swap can leave never-selected chunks in a target generation that a later
passing switch serves; justified by LocalGenerationStore.scala:277-310, EmbeddingIngestion.scala:843,
:857-858, :1040-1057). No sbt run (integrated check running). Risk noted: no test pins the
commit-without-swap limitation. Next: code-reviewer re-check of N1.
