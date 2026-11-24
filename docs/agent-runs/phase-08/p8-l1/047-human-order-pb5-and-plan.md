# Record 047: human order for PB5 (verbatim), code analysis and plan

Received 2026-11-13. Records 044-046 are held (not executed) and will be superseded by successor
records; their contents are not rewritten.

````text
Continue P8-L1 in ~/ScholarChain-phase08-embedding. Respond entirely in English.

Hold acceptance and record 046. Do not stage, commit, push, delete temporary directories or record human approval.

Read records 043–046 and the implementation relevant to PB5. Preserve all prior evidence and append successor records.

1. Reproduce PB5 independently

Delegate to test-engineer:
- Build and select a generation under model A.
- Switch to model B.
- Exercise the switch back to A with carried chunks whose text matches but whose vector key/document identity differs.
- Demonstrate the reported restoration of an obsolete documentType or metadata on the old implementation.
- Assert exact served keys and associated documentType/metadata, not merely vector counts or text equality.

Keep this test distinct from PB1's documented same-identity metadata-only update limitation.

2. Repair through storage-engineer

Require the correct vector identity as well as text compatibility when accepting carried chunks during generation reuse or selection.

Inspect the actual key construction and selection logic. Do not assume that adding one comparison is sufficient without showing that the key distinguishes the reproduced conflicting records.

Preserve:
- PB3 manifest-membership and fingerprint validation.
- The previous valid selection on failure.
- Unrelated indexes.
- No deletion of historical generations.

Do not expand this task into solving PB1, PB2 or real provider integration.

3. Finish the bounded validation pass

Through test-engineer, correct the comment that overstates golden-text provenance. Preserve the golden bytes and identify the actual sources accurately.

Run focused tests and the independent PB5 reproduction after repair. Replay Runs A–D and verify unchanged expected behavior.

After focused checks pass, run one full sbt check covering the final implementation/test/build bytes. Obtain a read-only code-reviewer verdict covering PB5, the preserved PB3/PB4 guarantees and remaining limitations.

Route any regression caused by this repair to its owner. Classify unrelated observations against the explicit local acceptance criteria; do not silently widen scope.

4. Produce the successor package

Regenerate:
- Acceptance proposal.
- Exact path inventory and full hashes.
- Literal-path staging commands.
- Test/review coverage of the final snapshot.
- Open integration dependencies and PB1/PB2 limitations.

Mark records 044–046 as superseded through successor records without rewriting their historical contents. Keep logs uncompressed.

Do not rerun a successful full check solely because later evidence documents are added, provided executable inputs remain unchanged and review coverage is current.

Return the reproduced PB5 failure, repair, observed validation results, final scope and any remaining local acceptance blocker. Human acceptance and commit authorization remain pending.

No AWS execution, external calls, new data acquisition or spending is authorized.
````

## Ownership note (routing deviation, recorded)

The golden-provenance comment is `modules/rag/src/test/scala/scholarchain/rag/embedding/
SemanticContextV1GoldenSpec.scala:26-27`. Under `docs/agents.md` ("`modules/<module>/src/test/**`
belongs to that module's owning agent. `tests/**` belongs to `test-engineer`"), that file belongs to
**rag-engineer**; test-engineer must decline it. The comment correction is therefore routed to
rag-engineer (order P8-R6), with test-engineer independently checking the corrected provenance
statement against the golden bytes as part of P8-T4. No ownership rule is bypassed.

## Code analysis (orchestrator, read-only, before any change)

- Logical chunk identity: `LogicalChunk(logicalIndex, logicalDocumentId, ordinal)`
  (`EmbeddingModel.scala:233`) — no documentType, no revision.
- Vector key: core `StableIds.chunkId(logicalDocumentId, logicalIndex.name, documentType,
  Some(ordinal), contentRevision)` (`EmbeddingModel.scala:252-262`, `:309-310`). The key therefore
  distinguishes two records with the same logical chunk and the same text revision but different
  documentType. The key does not include the fingerprint, so equal units share a key across
  generations, which makes a selected-versus-candidate key comparison meaningful.
- Reuse within a target generation looks up the vector by the unit's key
  (`EmbeddingIngestion.scala` ~:620-628, `store.readVector(gid, p.key)`), and "already current"
  requires `e.vectorKey == p.key` (~:611-614): both already identity-aware.
- Carried chunks on a switch: `carried = absent.flatMap(prevByChunk.get)` (~:869-870) takes the
  target's own entries; `coverageProblems` (~:1078-1102) compares only presence and
  `contentRevision` (~:1093), never `vectorKey`. This is the PB5 gap.
- Metadata that is not key-bearing (sourcePointer, provenance, ID lists, time window) is the PB1
  same-identity limitation and is out of scope here.

## Plan (sequenced; one sbt process at a time)

| Step | Owner | Record |
|---|---|---|
| T4: independent PB5 reproduction (expected to FAIL on current code) | test-engineer | 048 |
| S8: PB5 repair (identity-aware carried chunks), module tests, docs | storage-engineer | 049 |
| R6: golden-spec provenance comment (no golden byte change) | rag-engineer | 050 |
| Focused checks, independent re-run, Runs A-D replay (`runs/abcd-pb5/`), one `sbt check` | orchestrator | 051 |
| Read-only review: PB5, preserved PB3/PB4, remaining limitations | code-reviewer | 052 |
| Successor package (supersedes 044-046) | orchestrator | 053-055 |
