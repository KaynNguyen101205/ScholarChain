# Record 017: SR1 repair report (storage-engineer) and orchestrator verification

## 1. storage-engineer report (contract fields, condensed; numbers verbatim)

STATUS COMPLETE. OWNER storage-engineer. WORK ORDER SR1 (record 015). Contested no finding.

| Finding | Disposition (agent) |
|---|---|
| F1 (req.) | Fixed. `LoadFileBuilder.policyProblems` rejects any researcher/authorship/edge policy ≠ load `policyRevision` (and missing policy); refused load stages nothing. Runs: `runId` = load run on every element; new `producerRunId` = record `provenance.runId` (rejecting mismatch would refuse legitimate per-stage runs). `LoadValidation` takes `LoadIdentity` and rejects serialized `runId`/`policyVersion` mismatch and malformed run IDs. New `LoadProvenanceSpec`. |
| F2 (req.) | Fixed. One definition `common.UnresolvedMentions` = UNRESOLVED + REJECTED + CONFLICT, used by `GraphCountCheck` and `LoadValidation`; invalid resolution rejected; STORAGE.md and HANDOFFS P6-2/P6-5 updated; CONFLICT/REJECTED fixtures pass both checks. |
| F3 (req.) | Fixed (preferred option). Templates return `runId`/`edgeRunIds`; new `PublishedRuns.isPublished` (ledger PUBLISHED + exact `_PUBLISHED.json` bytes) via `CrossStorePublisher`; new `VectorLoader.publishedQuery` filters after top K (may return fewer than K, documented); STORAGE.md claim narrowed with a per-reader table; HANDOFFS P8-7 filterable-`runId` item. New `PublishedRunGateSpec`. |
| T1 #1 = F6 | Fixed: manifest `rowCount` from parsed rows. |
| T1 #2 = F11 | Fixed: re-create over an expired, undeleted QuerySession is `Rejected` (keeps the item; no query-ID reuse under the same partition). After TTL deletion a create is `Created`; preventing reuse then is the query-ID minter's job (documented). |
| F4 | Fixed: `resolveSupportingWorks` requires `edge.provenance.runId == run.manifest.runId`; HANDOFFS P6-4 contract point. |
| F5 | Fixed: 20 tautological outcome rows removed; interrupted-load outcome rows observed; key-set/hash rows labelled idempotency (code-computed); lazy single run, no order dependence; determinism reruns from fresh backends and compares JSON bytes. |
| F7 | Fixed by port contract: `jobStatus` terminal-only; real adapter must poll within a bound via injected clock/sleeper. |
| F8 | Fixed: HANDOFFS P8-12 vector re-run policy (human decision); VectorLoaderSpec run-2 replay = 0/0/2/0/0. |
| F10 | Fixed: zone-relative text location. |
| Pointer gap (T1) | `LoadValidation` rejects non-artifact pointers; resolution is checked by `S3RunReader` at evidence time (stated). |
| F9 | Not storage's (build-engineer). F12 no change. |

FILES CREATED: `common/PublishedRuns.scala`, `neptune/LoadProvenanceSpec.scala`,
`replay/PublishedRunGateSpec.scala`. FILES MODIFIED: storage main and test sources, Neptune goldens
(new `producerRunId` column, template `runId`), `STORAGE.md` (1,606 lines), `HANDOFFS.md` (85 lines).
`tests/adversarial/storage/**`, `build.sbt`, `modules/core` unchanged.

RISKS (agent): researcher-policy check requires Phase 5/6 provenance to conform; `producerRunId` format
checked but not required; Neptune row gating is the runtime's job; ungated `VectorLoader.query` remains
public; P6-4 run rule is a proposal. Human decisions: P6-4, P8-7, P8-12, P6-10, D13. F9 to build-engineer.

## 2. Orchestrator verification (observed; copies in `gates/SR1/`, `replay/SR1/`)

| Command (worktree root, JDK 17) | Exit | Observed |
|---|---|---|
| `sbt … fmt` | 0 | |
| `sbt … storage/test` | 0 | `Total number of tests run: 339`, `succeeded 339, failed 0` |
| `sbt … "storage/testOnly scholarchain.storage.replay.FourStoreReplaySpec"` | 0 | 6/6 |
| `sbt … check` | 0 | SHA-256 `7da817a70e60…`; 6,802 result lines, 0 FAILED, 0 `[error]`; `Total time: 905 s`, 06:55:20; storage 339 |

Adversarial suites inside that `storage/test` run (orchestrator count of result lines): CrossStore 10,
DynamoDb 20, Neptune 36, Retry 14, S3Publication 11, VectorStore 23 = 114, all passing.
`sha256sum -c gates/T1/t1-files.sha256`: all 7 OK, so these are T1's tests unchanged; this run is the
T1 rerun after repair (a separate test-engineer rerun of identical files and command would add nothing).

Marker 2026-11-13 06:55:20; no changed non-docs path is newer (the Stop hook condition is cleared by
a passing `check`). `build.sbt` `31b158f0…`; `modules/core` diff empty; no AWS SDK reference in main.
Replay report: `four-store-replay.json` `db1d2372f0e0…`, `.md` `f0360c9a2699…`; JSON `rowCount` 188,
`mismatchCount` 0; orchestrator recount 188 rows, 0 with expected ≠ actual (S3 35, Neptune 45, DynamoDB 35,
S3 Vectors 40, Cross-store 33). H-1 did not appear; not evidence it is fixed.
