# Record 18: checkpoint and preservation for the projection order (orchestrator)

LIVE reads, 2026-11-14, before any edit under the record 17 order.

| Item | Observed |
|---|---|
| Launch root / Git root | `/home/namkhanh/ScholarChain-phase06-integration` |
| Branch / HEAD | `phase-06-integration-local` / `4519e2103c04c09c2bab0478020fadfc0e095679` (the expected baseline) |
| Uncommitted changes | 9 modified and 4 untracked source files: exactly the 13 paths of record 13. The evidence directory `docs/agent-runs/phase-06/integration-01/` is also untracked. Nothing is staged. |
| In-progress Git operations | none |
| Active tasks | No sbt or java process is running on the host. No projection work has started: no projection source, order, or target output exists. |
| Test marker | `.claude/.last-test-run` was written at 2026-11-14T08:54:43Z by the record-16 `sbt check` |

## Record 13 preserved

- **Inventory check:** `sha256sum -c 13-g1-final-files.sha256` gives 13 of 13 OK. The working files equal the reviewed and checked bytes.
- **Record 13 is unchanged and is not edited:**
  - `13-g1-final-files.sha256`: SHA-256 `2b54a19335e6cc9cb452481d96b06e72482c356754ca2dc770e8faeac34663d3`
  - `13-g1-final.diff`: SHA-256 `fc6e00e57e9225f7648ab3557f223a3140be02ca349a53d57ca190fe3d2a6f37`
- **Recovery copy:** `17-predecessor-r13-sources.tar` is a deterministic tar of exactly those 13 files. It has 13 entries and SHA-256 `df51f26e2612076855a4d649a2e4b0dad356d492f64af74f42ad04057f4f7e58`. It was extracted into a scratch directory, and all 13 files verified OK against record 13. Applying `13-g1-final.diff` to `4519e21` is a second, independent recovery path.

## Source discriminator (orchestrator pre-read, to be confirmed by the implementer)

- **Discriminator:** `authorship-v1` `AuthorshipRecord.provenance.sources: Vector[SourceRef]`, where `SourceRef(sourceType: SourceType, snapshot, recordId)` and `SourceType` is a closed wire enum: DBLP, OPENALEX, and others.
- **Policy basis:** `researcher-resolution-v1` §6.3 states that each authorship line's provenance cites "the mention line's one source entry as its source record".
- **Predecessor probe (record 05, before this order; predecessor evidence only):**
  - DBLP rows carried snapshot `2026-10-03`, the DBLP_EXTRACT snapshot.
  - OPENALEX rows carried the SOURCE_NORMALIZE snapshot: `openalex-venue-year-2026-11-11` for B2, `api-pilot-2026-11-02` for 4e.

## Reused inputs (paths from records 01, 04 and 16, not reconstructed)

| Cohort | J11 run dir | J09 export |
|---|---|---|
| B2 | `~/ScholarChain/modules/hadoop/target/5a/real-728/b2/j11/runs/snapshot=2026-10-03__openalex-venue-year-2026-11-11/run=run-5a72800000000000000000000000b2c0` | `modules/hadoop/target/phase06-int/j09/b2/runs/snapshot=2026-10-03/run=run-6e09000000000000000000000000b201/GraphCandidateExportJob/output`, manifest `7878b4e7…2534` |
| 4e | `~/ScholarChain/modules/hadoop/target/5a/real-728/4e/j11/runs/snapshot=2026-10-03__api-pilot-2026-11-02/run=run-5a728000000000000000000000004ec0` | `modules/hadoop/target/phase06-int/j09/4e/runs/snapshot=2026-10-03/run=run-6e090000000000000000000000004e01/GraphCandidateExportJob/output`, manifest `1153418f…9256` |
