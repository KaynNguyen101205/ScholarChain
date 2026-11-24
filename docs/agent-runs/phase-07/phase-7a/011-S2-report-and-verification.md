# Record 011: S2 report (storage-engineer) and orchestrator verification

## 1. storage-engineer report (contract fields, condensed; numbers verbatim)

STATUS COMPLETE. OWNER storage-engineer. WORK ORDER S2 (record 010). Build variant `storage`
(Scala 3) on `core` only; `checkScalaBoundary` clean; `modules/core` unchanged; `build.sbt` unchanged
since B1.

FILES CREATED (`modules/storage/`): `scholarchain.storage.neptune` (OpenCypherCsv, LoadFiles,
LoadValidation, LoadManifest, BulkLoad, QueryTemplates); `scholarchain.storage.vectors` (VectorIndex,
VectorMetadata, VectorFilter, VectorStore, VectorLoader); `scholarchain.storage.replay` (CrossStore,
ReplayReport); tests `fixture/GraphAndVectorFixture`, `neptune/{Csv,LoadFiles,LoadValidation,NeptuneLoader,QueryTemplates}Spec`,
`vectors/{VectorValidation,VectorFilter,VectorLoader}Spec`, `replay/{StageHarness,FourStoreReplaySpec,CrossStorePublisherSpec}`;
goldens `golden/neptune/` (10 CSV files, `load-manifest.json`, `query-examples.json`) and
`golden/vectors/` (`index-binding.researcher-profile-v1.json`, `vector-record.researcher-profile-v1.json`);
`HANDOFFS.md` (84 lines, 21 P6/P8 rows). FILES MODIFIED: own S1 `STORAGE.md` (now 1,521 lines;
Neptune, S3 Vectors, cross-store rule, replay sections) and `StorageDocGoldenSpec`. Per-file SHA-256:
`gates/S2/storage-files.sha256`.

TEST RESULTS: `storage/test` 26 suites, 207 tests, 0 failed (S2 added 10 suites, 87 tests). Replay
suite `scholarchain.storage.replay.FourStoreReplaySpec` 6/6.

EDGE CLASSES (fixture load): COAUTHORED_WITH published contract (core `ce1` coauthorEdgeId), 1 row;
AUTHORED fixture-only 5; RESOLVES_TO fixture-only 5 (none for the unresolved mention); DERIVED_FROM
fixture-only 4; SUPPORTED_BY fixture-only 2; PUBLISHED_IN, AFFILIATED_WITH, HAS_TOPIC pending upstream, 0.
Nodes: Researcher 3, Work 3, AuthorMention 6, DatasetSnapshot 1, TextChunk 1; no Venue, Institution or
Topic node fabricated.

ASSUMPTIONS (storage-engineer): openCypher CSV with user-provided relationship IDs (D4, proposal);
loader parameters RESUME, failOnError TRUE, updateSingleCardinalityProperties FALSE,
userProvidedEdgeIds true; Neptune fake behaviors not in record 003 (identical row is a no-op;
label/endpoint difference on an existing ID is an error; missing endpoint is an error; key-order file
loading; RESUME without prior job loads every file); limit and depth are range-checked literals, not
parameters; vector byte accounting (KB=1024, UTF-8 strings, number 8 bytes, boolean 1); vector fake
rejects invalid requests whole, absent key matches `$ne`/`$nin`, read-after-write; index mode
caller-declared, tests use CLASSIC.

RISKS / HUMAN DECISIONS: D13 S3 Vectors canonical-contract ownership (OPEN); P6-10 Neptune re-run
policy (runId on elements + no-update loads make a second run over the same IDs a detected conflict);
P8-8 vector bucket index mode; two text locations until P8-1; openCypher engine support untested;
fakes are not services.

OWNER REQUESTS (prepared, not executed): domain-engineer (core + core212) D1, D2, per-index vector
config, shared supporting-work contract with spark-engineer (P6-4); spark-engineer P6-1..P6-10;
rag-engineer P8-1..P8-7, P8-10; infra-engineer loader vs runtime Neptune identities and the vector
bucket/mode in reviewed Terraform; build-engineer none.

Process deviation reported by the agent: before learning the guard blocks subagent writes outside
the project, it wrote early compile/test logs to the orchestrator session scratchpad by Bash
redirection. A later Write there was blocked and not retried; all gate output is under
`modules/storage/target/`. No repository path outside `modules/storage/**` was written.

## 2. Orchestrator verification (observed)

| Command (worktree root, JDK 17) | Exit | Observed |
|---|---|---|
| `sbt … fmt` | 0 | |
| `sbt … storage/test` | 0 | `Total number of tests run: 207`, `succeeded 207, failed 0` |
| `sbt … "storage/testOnly scholarchain.storage.replay.FourStoreReplaySpec"` | 0 | `succeeded 6, failed 0` |
| `sbt … check` | 0 | SHA-256 `4f42e8bfd040…`; 6,670 result lines, 0 FAILED, 0 `[error]`; `Total time: 2120 s`, 02:18:09; storage 207 |

Marker 2026-11-13 02:18:08; no changed non-docs path is newer. `build.sbt` `31b158f0…`;
`git diff 234cc8cc -- modules/core` empty; no AWS SDK reference in `modules/storage/src/main`; the only
`scholarchain.storage.embedding` mention is the negative check in `CloudDisabledSpec`.

Replay report copied to `replay/`: `four-store-replay.json` SHA-256 `c664ab58a65d…`,
`four-store-replay.md` `885ee0c7ce9f…`. The JSON itself states `rowCount` 208 and `mismatchCount` 0;
the orchestrator recounted 208 rows and 0 non-matching rows (Neptune 50, S3 Vectors 45, S3 40,
DynamoDB 40, Cross-store 33). These are LOCAL FIXTURE RESULTS; expected values are computed by the same
suite, so independence comes from T1 and R1, not from this report.

H-1 (hadoop, record 009) did not recur in this `check`; that is not evidence it is fixed.
