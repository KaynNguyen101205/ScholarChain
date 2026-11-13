# Record 030: read-only Phase 8 consultation (archive of the chat response) and one correction

Author: orchestrator, 2026-11-13. The consultation was returned in chat. Record 029 characterizes it as "a
read-only assessment, not approval of D-1–D-6". This record archives its conclusions. It edited nothing and
ran no build.

## Evidence base

- Branch `phase-08-embedding-local`, HEAD `eed8da8`, nothing staged.
- Manifests: `028a` `fccaff41...f698` verified 18/18; `028b` `0606713c...01ec` verified 170/170.
- Sources read at `9dd4f11` as Git objects: R028 `0fec74f5`, R032 `b6dc01bd`, `HANDOFFS.md` `cd081160`,
  `VectorLoader.scala` `4c6a7f74`, `VectorMetadata.scala` `07d79a26`, `VectorIndex.scala` `2608cb5f`,
  `CrossStore.scala` `18966599`, `PublishedRuns.scala` `bbace56a`, core `ConfigModel.scala` `efb5ae42`.
- Phase 8 files unchanged at HEAD: `embedding/VectorMetadata.scala` `598dec47`, `EmbeddingModel.scala`
  `4a754db7`, `FixtureV1.scala` `49f04a81`, `QueryCompatibilitySpec.scala` `fb55d3f7`, core
  `SourceRecords.scala` `ad2367c8`.

## Part A conclusions

### Tracing the run, index and serving bindings

- There is no `producerRunId` for vectors in either phase. Phase 8 has `Provenance.runId`, which the
  fixture builder sets to the ingestion run.
- `loadRunId` exists only as a bare metadata `runId`:
  - P8: `VectorMetadata.scala:243`;
  - P7: `VectorLoader.scala:177`.
- No V1 physical index version name exists (`logicalName` is fixed at `-v1`).
- Neither phase has a serving release for the vector index:
  - P8 has only the local `selected.json`;
  - P7 has only `_PUBLISHED.json` and a `publishedQuery` filter applied after top K.
- No graph/index pair exists anywhere.

### A request that starts on V0

A request that starts on V0 cannot finish against V0 after promotion:

- **P8:** each query re-reads `selected.json` (`LocalVectorQuery.scala:61`), and a V0 fingerprint is then
  refused as `fingerprint-mismatch`. The request fails closed; it does not mix V0 and V1.
- **P7:** nothing binds a request to an index version, and the graph is not versioned.

### Six rows

| Decision | Finding |
|---|---|
| D-1 | No stage-run check exists. |
| D-2 | Run fields are bare `runId`. |
| D-3 | Phase 8's key reuse and the run attribution of its PB1 and reconciled records conflict with single-run ownership (R032 R8-1 applies to a first V1 load). |
| D-4 | Phase 8 serving membership spans writer runs, so one `$eq` serving-run filter would drop carried chunks. |
| D-5 | The index mode is declared by the caller; indexes are created by the loader; no owner retires an old index. |
| D-6 | The P7 vectors code is unchanged between `e0fb89f` and `9dd4f11`; Phase 8 keeps its own validator, `chk1` keys and vocabulary. |

The confirmations RAG and infra still owe are listed in the chat response.

## Part B conclusions

- **Case 1 (CM-6c).** Nothing is written. A's own record is served, so the response claims writer run 1 and
  producer Ra after B had served run 2 and Rb.
- **Case 2 (CM-2).** A new record is created. It keeps A's identity and model keys, and takes B's
  source-document keys and B's provenance whole. Its metadata `runId` is the reconciling run.
- **Gaps:**
  - No test reconciles with differing producer runs. That is CM-7, now ordered.
  - A different-run recovery after an interrupted reconciling switch is untested.
  - The malformed-`metadataRecord` query fallback is untested.

## Correction (orchestrator, before any new test)

The consultation said the different-run recovery would leave "manifest `committedByRunId` = run 4". That
statement was not verified, and it conflicts with the documented commit behaviour. A non-selected target
is always validated and re-committed before `select`: "Unchanged" requires `targetIsSelected`, and "commit
writes ... the intended `manifest`" (`EMBEDDING-LOCAL.md` ~357, ~423-426). The later run is therefore
expected to record `committedByRunId` = itself. Record 031 freezes the documented expectation, and P8-T8
observes it.
