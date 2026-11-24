# Record 018: work order S4 to storage-engineer (R5-1, R5-2; documentation only)

Issued by the orchestrator after R2 (record 017). Stored verbatim.

```text
WORK ORDER S4 — Phase 7B, storage-engineer (documentation only)

Edit only modules/storage/UPSTREAM-VALIDATION.md. No code, test or resource change. Do NOT run sbt
(doc-only; StorageDocGoldenSpec does not scan this file).

R5-1 (code-reviewer, Low): the doc cites `neptune/BulkLoad.scala:370`, `:440` (line ~58) and `:442-453`
(line ~81). After S2 these are `def prepare` :383, `def load` :453, and the invalid-load NotLoaded
report block (verify the exact range). Line ~41 says line numbers are "at the Phase 7B S1 working
tree", which no longer holds. Re-verify EVERY file:line in the document against the current working
tree (all files, not only BulkLoad), correct each wrong one, and change the line-41 caveat to name the
final Phase 7B working tree (after S2/T1/S3/S4).

R5-2 (code-reviewer, Low): the `VectorIndexKind` row (~:126) says "`researcher-profile-v1` and four
others" with status "Core names published (P8-5)". Core `VectorIndexes`
(modules/core/src/main/scala/scholarchain/config/ConfigModel.scala:52-59) publishes five configurable
NAME SLOTS (researchers, communities, abstracts, paths, topicInstitutions) and no `-v1` string. The `-v1`
values are storage-local logical labels (`vectors/VectorIndex.scala:50-56`, written as `logicalIndex` by
`VectorLoader.scala` ~149); physical index names come from configuration (`VectorIndex.scala` ~160-170).
Correct the row so the core part (five name slots, published) and the storage-local part (`-v1`
logical labels; PROPOSAL; see Phase 7B record 006 R4-11) are separate. Do not call the labels a
published contract.

REPORT: lines changed (before/after), every other line reference you corrected, and the new sha256.
```
