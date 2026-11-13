# Local embedding ingestion (P8-L1, extended by P8-L2)

**LOCAL PREPARATION P8-L1: temporary seam, not an accepted integration contract; Phase 7
vector/object/RunLedger ports are NOT YET PUBLISHED.**

Package `scholarchain.storage.embedding` in the `storage` project (Scala 3, depends on `core`
only). It is a local, file-backed fake of the Phase 8 embedding load path. It makes no AWS, network,
or model call, and it holds no credentials. Nothing here is the Phase 7 S3, S3 Vectors, or
RunLedger contract. When those ports are published, this seam is replaced, not extended.

## Public surface for rag

rag implements the provider port, builds work units, and calls the orchestrator and query check.
All names below are in package `scholarchain.storage.embedding`.

```scala
// Logical indexes (names are logical; the physical S3 Vectors name comes from core VectorIndexes)
sealed abstract class LogicalIndex(val name: String) { def configuredName(indexes: VectorIndexes): String }
object LogicalIndex {
  ResearcherProfile        // "researcher-profile-v1"        -> VectorIndexes.researchers
  CollaborationCommunity   // "collaboration-community-v1"   -> VectorIndexes.communities
  PaperAbstract            // "paper-abstract-v1"            -> VectorIndexes.abstracts
  CollaborationPath        // "collaboration-path-v1"        -> VectorIndexes.paths
  TopicInstitutionSummary  // "topic-institution-summary-v1" -> VectorIndexes.topicInstitutions
  val all: Vector[LogicalIndex]
  def fromName(name: String): Option[LogicalIndex]
}

final case class EmbeddingFingerprint(
  provider: String, modelId: String, modelVersion: String, dimension: Int,
  distanceMetric: DistanceMetric,          // DistanceMetric.Cosine | DistanceMetric.Euclidean
  normalization: String, inputType: String,
  dataType: VectorDataType,                // VectorDataType.Float32
  renderPolicyVersion: String, chunkPolicyVersion: String) {
  def problems: Vector[String]
  def id: String                           // "efp1-<64 hex>"
}

object ContentRevision { def of(text: String): String }   // "sha256:<64 hex>" of the exact UTF-8 bytes

final case class EmbeddingWorkUnit(
  logicalIndex: LogicalIndex, logicalDocumentId: String, chunkOrdinal: Int, documentType: String,
  researcherIds: Vector[ResearcherId], communityIds: Vector[String], workIds: Vector[WorkId],
  timeWindow: Option[TimeWindow], topicIds: Vector[TopicId], institutionIds: Vector[InstitutionId],
  provenance: Provenance, sourcePointer: String,
  renderPolicyVersion: String, chunkPolicyVersion: String,
  text: String, contentRevision: String) {
  def problems: Vector[String]
  def vectorKey: Either[Vector[String], String]
  def logicalChunk: LogicalChunk
}

trait EmbeddingProvider {
  def fingerprint: EmbeddingFingerprint
  def maxBatchSize: Int
  def embed(texts: Vector[String]): Either[EmbeddingFailure, Vector[Vector[Float]]]
}
sealed abstract class EmbeddingFailure { def reason: String; def retryable: Boolean }
object EmbeddingFailure {
  final case class Transient(reason: String)   // retried up to IngestionBounds.maxAttempts
  final case class Permanent(reason: String)   // never retried in the run
}

final case class IngestionBounds(maxUnitsPerRun: Int, maxBatchSize: Int, maxTextBytes: Int, maxAttempts: Int)
object IngestionBounds { val Default: IngestionBounds }   // 10000, 32, 16384, 3

final class EmbeddingIngestion(stateDir: java.nio.file.Path,
                               bounds: IngestionBounds = IngestionBounds.Default,
                               clock: EventClock = EventClock.system) {
  def run(runId: RunId, units: Vector[EmbeddingWorkUnit],
          providers: Map[LogicalIndex, EmbeddingProvider]): Either[IngestionRefusal, IngestionReport]
}
// IngestionReport: runId, success, overall: IngestionCounts, indexes: Vector[IndexReport],
//   rejections: Vector[Rejection]; def exitCode: Int; def index(i): IndexReport; def render: String
// IngestionRefusal: code, detail, exitCode (always 3)

object LocalVectorQuery {
  def query(stateDir: java.nio.file.Path, index: LogicalIndex, queryVector: Vector[Float],
            queryFingerprint: EmbeddingFingerprint, topK: Int): Either[QueryError, Vector[QueryHit]]
}

final class LocalDocumentStore(stateDir: java.nio.file.Path) {
  def put(text: String): Either[DocumentStoreError, LocalTextPointer]
  def resolve(pointer: String, expectedRevision: String): Either[DocumentStoreError, String]
}

final class LocalGenerationStore(stateDir: java.nio.file.Path) {   // inspection
  def selected(index: LogicalIndex): Option[SelectionPointer]
  def generations(index: LogicalIndex): Vector[GenerationInfo]  // GenerationInfo.manifest: Option[GenerationManifest]
  def live(id: GenerationId): LiveSet
  def readVector(id: GenerationId, key: String): Option[StoredVector]   // the write-once vector file as written
  def readLive(id: GenerationId, e: LiveEntry): Option[StoredVector]    // as served: effective metadata (PB1)
  def readMetadataRecord(id: GenerationId, ref: String): Either[String, MetadataRecord]
  def metadataRecordPath(id: GenerationId, ref: String): Either[String, java.nio.file.Path]
  def verify(id: GenerationId): GenerationVerification   // manifest + compatibility + pointer/hash integrity
}
// LiveEntry(chunk, vectorKey, contentRevision, metadataRecord: Option[String] = None)   // P8-L2
// GenerationManifest(committedByRunId, fingerprintId, liveCount, membershipDigest)
// object GenerationManifest { def membershipDigest(index: LogicalIndex, entries: Vector[LiveEntry]): String }
// MetadataRecord(vectorKey, chunk, contentRevision, fingerprintId, metadata, provenance)   // P8-L2, PB1
// object MetadataComparison { def digest(metadata: VectorMetadata, provenance: Provenance): String
//                             def sourceDocumentDigest(metadata: VectorMetadata, provenance: Provenance): String }  // P8-S11
// object MetadataFieldClasses { IdentityKeys, SourceDocumentKeys, ModelSpecificKeys, RunAuditKeys,
//                               and the matching *Provenance field-name sets }                       // P8-S11
// CommitOutcome.BlockCode.CarriedMetadataUnreconcilable = "carried-metadata-unreconcilable"            // P8-S11
// IngestionCounts: ... absentFromInput, metadataUpdated (last; P8-L2)
// QueueItem: ... failures, sendAlone: Boolean = false (P8-L2, PB2)

object LocalEventLog { def read(stateDir: java.nio.file.Path, runId: String): (Vector[ujson.Obj], Int) }
```

Core types reused, not redefined: `RunId`, `Provenance`, `SourceRef`, `ResearcherId`, `WorkId`,
`TopicId`, `InstitutionId`, `TimeWindow`, `IdHash`, `StableIds.chunkId` (`chk1`), and
`VectorIndexes`.

## Identity layers

| Layer | Definition | Never contains |
|---|---|---|
| Logical index | One of the five `LogicalIndex` names | Model, run |
| Logical chunk | (logical index, logical document ID, chunk ordinal) | Text hash, run ID, model |
| Content revision | `sha256:<hex>` of the exact UTF-8 bytes (core `IdHash.textHash`), no normalization | Anything else |
| Vector key | core `chk1` (`StableIds.chunkId`) with entityId = logical document ID, sourceVersion = logical index name, documentType, ordinal, textHash = content revision. 37 characters, inside 1..1024 | Run ID, model |
| Fingerprint | `EmbeddingFingerprint.id` | Run ID |
| Physical generation | logical index + fingerprint ID | Run ID |
| Run ID | Provenance only: metadata `runId`, provenance `runId`, queue, events | Any key or identity, and the PB1 metadata comparison |

Storage recomputes the content revision from `text` and rejects a mismatch. A logical document ID
that contains the run ID or the content revision is rejected.

## Fingerprint encoding

Core `IdHash.preimage(tag, "v1", fields)` with tag `scholarchain.p8l1.embedding-fingerprint` and
fields in this order: provider, modelId, modelVersion, dimension (decimal), distanceMetric
(`cosine`/`euclidean`), normalization, inputType, dataType (`float32`), renderPolicyVersion,
chunkPolicyVersion. Each field is `<utf8ByteLength>:<utf8 bytes>,`. The ID is `efp1-` plus the 64
lowercase hex characters of SHA-256 over the preimage. Every field changes the ID; equal dimension
alone never makes two fingerprints equal. `inputType` is the document-side input type: a provider
with a distinct query input type presents the same fingerprint for its queries.

## Key and collision policy

- A vector file is written once. An existing key is never overwritten.
- Writing a key that already holds the same chunk and revision is `AlreadyPresent` (no write).
- Writing a key that holds a different chunk or revision in the generation is a `key-collision`:
  a permanent rejection with an event. The stored file is unchanged.
- Changed text for an existing logical chunk under the same fingerprint has a new revision and a
  new key. On commit the old revision leaves the live set and is listed under `retired` in
  `live.json` with a `revision-retired` event. Its vector file stays on disk. The live set holds
  one entry per logical chunk, so a query never returns two revisions of one chunk.
- Units absent from the current input are not deleted. Chunks live in the selected generation
  stay live under its fingerprint and are reported (`absentFromInput`, event
  `absent-from-input-retained`). In a target that is not selected, a chunk that is in neither
  the input nor the selected generation is a leftover. It is excluded from the candidate, and its
  vector file is kept (event `leftover-excluded`).
- Selecting a different generation starts from what is being served. When the run's fingerprint
  names a generation that is not the selected one and a selection exists, the candidate live set
  is exactly this run's eligible units plus the selected generation's chunks absent from this
  run's input, each taken from the target's committed live set (see "Generation-completeness
  invariant (PB3)" below). It must hold every logical chunk live in the selected generation, and
  every such chunk absent from this run's input (a carried chunk) must be held by the target under
  the selected generation's vector key, which implies the selected content revision and the same
  key-bearing fields, including `documentType` (PB5, see "Promotion blockers"). Otherwise the
  commit is blocked with code
  `incomplete-relative-to-selected` (exit 2): the previous selection and its live set stay, the
  target's live set is not replaced, its `lastValidation` records the failure, and the target is
  not selected. A chunk in this run's input may carry a new revision, and the target's older
  revision of it is retired as above. To switch models, pass every eligible unit of the index.
  Since P8-L2 this coverage rule is first evaluated before any embedding (see "Switch pre-check
  (P8-L2)"), so an uncovered switch makes no provider call and creates nothing.
- Within one run, inputs for the same logical chunk with different text or fields are all
  rejected as `input-conflict`. Exact copies count as `duplicateInputs`.

## On-disk layout

Under the caller's state directory. Every JSON file carries a `label` and `schemaVersion`.

```text
.lock                                                     OS file lock, one invocation at a time
documents/sha256/<64 hex>.txt                             full text, exact UTF-8 bytes
indexes/<logical index>/selected.json                     selection pointer (atomic swap)
indexes/<logical index>/generations/<efp1-...>/generation.json   fingerprint, selectable, lastValidation, manifest
indexes/<logical index>/generations/<efp1-...>/live.json         committed live set and retired list
indexes/<logical index>/generations/<efp1-...>/vectors/chk1_<hex>.json   vector, metadata, provenance
indexes/<logical index>/generations/<efp1-...>/metadata/<64 hex>.json    PB1 metadata record (P8-L2)
runs/<runId>/manifest.json                                input digest, bounds, fingerprints
runs/<runId>/queue/<logical index>/chk1_<hex>.json        one queue item per unique unit
runs/<runId>/report.json                                  report of the latest invocation
events/<runId>.jsonl                                      local event log
```

Writes go to `<name>.tmp` and are moved over the target with `ATOMIC_MOVE`. Nothing is deleted.
No fsync is issued. A vector file and a metadata record are written once and never replaced.

Text pointers have the form `local://documents/sha256/<64 hex>`. They are LOCAL ONLY and never name
an S3 object. `resolve` recomputes SHA-256 of the stored bytes and requires it to equal the
pointer address and the expected revision, so a tampered file is detected. `put` never repairs
a tampered file.

## Manifest queue state machine

```text
PENDING --attempt--> IN_PROGRESS --vector written or already present--> SUCCEEDED
                         |--transient failure--> FAILED_RETRYABLE --attempt--> IN_PROGRESS ...
                         |--permanent failure--> FAILED_PERMANENT
planning: already current in the selected generation       -> SKIPPED_CURRENT
planning: identical vector already in the target generation -> SUCCEEDED (reused = true)
resume:   stale IN_PROGRESS -> PENDING, attempts kept (sendAlone kept)
PB2:      IN_PROGRESS --permanent failure of a call with > 1 unit, attempts < maxAttempts-->
          PENDING with sendAlone = true
```

The queue field `sendAlone` is written to the item file only when true, so an item that was never
isolated keeps its P8-L1 bytes (schema label `p8l1-local-queue-item-v1` unchanged).

- An attempt is counted when the item enters `IN_PROGRESS`, before the provider call, so an
  interrupted attempt is still counted.
- `FAILED_RETRYABLE` runs again while `attempts < maxAttempts`. At the limit it is terminal and is
  reported as a transient rejection. `FAILED_PERMANENT` is never retried in the run. A dimension
  mismatch is permanent after 1 attempt.
- Provider failures (P8-L2, PB2; resolved locally, see "Resolved locally (PB2)" below):
  - A transient failure keeps its P8-L1 behaviour: it applies to every unit of the call, and each
    unit is retried, in the same grouping, while `attempts < maxAttempts`.
  - A permanent failure of a call with more than one unit is not attributed to any unit. Each unit
    of that call with `attempts < maxAttempts` returns to `PENDING` with the durable queue field
    `sendAlone: true` and a non-permanent failure record of code `provider-permanent-batch`; from
    then on in the run it is sent in a call of its own. Events: one `batch-failure-isolated` per
    call and one `unit-requeued-alone` per returned unit.
  - A permanent failure of a single-unit call is that unit's own failure: `FAILED_PERMANENT`,
    never sent again in the run, including on resume or replay of the same run ID. The rejection
    has code `provider-permanent`, classification `permanent`, the unit's `vectorKey`,
    `logicalDocumentId` and `chunkOrdinal`, its attempts, and the provider's reason as the detail
    with no prefix.
  - Fallback (decision F3): a unit of a failed multi-unit call that is already at `maxAttempts`
    cannot be isolated. It fails `FAILED_PERMANENT` with the batch-level detail
    `batch-level failure applied to all <N> units of the batch: <reason>` (for example with
    `maxAttempts = 1`, or after transient failures used the budget).
  - Attempt accounting is unchanged: an attempt is counted on entry to `IN_PROGRESS`, at most
    `maxAttempts` per unit and run, and `embeddingCalls` counts units sent, once per attempt. So
    one bad text in a call of N (N > 1) costs 2N units sent (the shared call, then each unit
    alone), and the bad unit ends with 2 attempts.
  - A wrong vector count (`provider-contract-violation`) is not a classified provider failure and
    still applies to every unit of the call (not isolated).
- The rejection detail of a provider failure is the failure reason with up to two prefixes. The
  reason is the `EmbeddingFailure.reason` the provider returned, or, when `embed` throws an
  ordinary exception, the storage-built transient reason
  `provider exception <exception class>: <message>`. For a call of N > 1 units whose failure
  stays batch-level (a transient failure, or the F3 fallback), the batch scope
  `batch-level failure applied to all <N> units of the batch: ` precedes the reason; a
  single-unit call has no scope. For a transient failure at the retry limit (code
  `provider-transient`), `retry limit <n> reached: ` precedes the scope, where `<n>` is
  `IngestionBounds.maxAttempts`. A detail longer than 512 characters
  (`EmbeddingIngestion.MaxDetailChars`) is cut there and ends in `...`. Units that failed in a
  run, permanently or at the retry limit, are attempted again only under a new run ID, with a
  fresh attempt budget. A permanently failing text costs at most `maxAttempts` attempts per new
  run (3 with the default), because a unit is runnable only while `attempts < maxAttempts`. For
  example, with the default: a transient failure of its shared call, then a permanent failure of
  the shared call, then the permanent failure of the unit sent alone. Without transient failures
  it costs at most two (the shared call, then alone), and one when it is the only unit of its
  call, as when the other units are reused. There is no cross-run quarantine.
- Local retries are immediate, with no sleep. A real adapter adds backoff.
- Resume means invoking `run` again with the same run ID and the same input. The digest covers
  every unit, the bounds, and the fingerprints, and it does not depend on input order. A
  different input under an existing run ID is refused (`run-input-mismatch`). The state lock is
  an OS file lock that the OS releases when its process dies, so after the lock is acquired any
  `IN_PROGRESS` item is stale. Succeeded items are never re-embedded. A runnable item whose
  identical vector is already stored is marked succeeded without a call.
- Each fatal throwable from the provider, including `InterruptedException`, ends the invocation
  and leaves `IN_PROGRESS` items for the resume path. An ordinary exception is a transient failure.

## Bounds (documented defaults)

| Bound | Default | Ceiling | Effect |
|---|---|---|---|
| `maxUnitsPerRun` | 10,000 | 100,000 | More input units: run refused before any write |
| `maxBatchSize` | 32 | 500 | Texts per provider call, `min` with the provider's own `maxBatchSize` |
| `maxTextBytes` | 16,384 | 1,048,576 | Longer text: unit rejected `text-too-large`, 0 attempts |
| `maxAttempts` | 3 | 10 | Attempts per unit and run, including the first |

These are local policy values, not provider or AWS limits.

## Vector validation before write

The checks run in this order, and the first failure is the permanent rejection code: key length
1..1024 (`key-invalid`), fingerprint ID (`fingerprint-mismatch`), dimension equal to the
fingerprint's (`dimension-mismatch`), all values finite (`non-finite-value`), not all zero for
cosine (`zero-vector-cosine`), metadata size and count (`metadata-oversize`), metadata schema and
consistency with the record (`metadata-invalid`), and existing key (`key-collision`).

Metadata schema `p8l1-vector-metadata-v1`:

- Filterable: `logicalIndex`, `documentType`, `modelId`, `modelVersion`, plus `sourceDatasets`,
  `researcherIds`, `communityIds`, `workIds`, `topicIds`, `institutionIds`, `startYear`, and
  `endYear` when present. Empty lists are omitted, and the two years appear together.
- Non-filterable (9 keys): `logicalDocumentId`, `chunkOrdinal`, `contentRevision`, `textPointer`,
  `sourcePointer`, `fingerprintId`, `runId`, `renderPolicyVersion`, `chunkPolicyVersion`.

No metadata string may exceed 512 characters (local policy), so long text never enters metadata.
The text is reached through `textPointer` and verified against `contentRevision`. Full provenance
is stored in the vector record, outside metadata.

Reference data, used as local fake limits only, not a contract. Source: uncommitted Phase 7
record 003, as quoted in work order P8-S1. These limits were not re-verified against AWS
documentation here. Total metadata is at most 40 KB, filterable metadata at most 2 KB, keys at
most 50 per vector, non-filterable keys at most 10 per index, data float32, distance cosine or
euclidean, key length 1..1024, and dimension 1..4096. Sizes are measured as UTF-8 bytes of compact
JSON, a local approximation of the service's accounting.

## Generations, selection, and "already current"

- Already current means the index's selected generation has the same complete fingerprint ID and
  its live set holds the same logical chunk at the same content revision, with the vector file
  present. Equal dimension never qualifies. Duplicate inputs are counted apart.
- Already current also requires the chunk's effective metadata to equal the unit's (P8-L2; see
  "Resolved locally (PB1): metadata-only update" below). Identical text with a changed non-key
  field is a
  metadata-only update, not already current. `documentType` is part of the vector key: identical
  text with a changed `documentType` has a new key, so it is embedded (or reused if that key's
  vector is already in the target generation), and on commit the chunk's previous key in the
  target generation leaves the live set and is listed under `retired` with a `revision-retired`
  event, although its content revision is unchanged.
- Build: the generation directory is created when a unit first needs embedding under a fingerprint
  that has none.
- Validation runs before any commit:
  - Completeness: every input unit of the index in this run is already current or written. Any
    rejection attributed to the index blocks the commit. Every expected entry is live exactly
    once, and no chunk or key repeats.
  - Compatibility: every live vector exists, matches its entry, and passes the write checks under
    the generation's fingerprint, including fingerprint ID and dimension.
  - Integrity: every live text pointer resolves and its hash equals the revision.
- Commit writes `live.json` atomically, then `generation.json` with `selectable: true`, a passing
  `lastValidation` and the intended `manifest` of that live set (below). If the generation is not
  the selected one, `selected.json` is then swapped atomically, through the checked `select`.
- A blocked commit leaves the previous selection and every committed live set unchanged, and
  records `lastValidation.passed: false` on the target generation. `selectable` is not changed by a
  failure: a generation that never committed keeps `selectable: false`, and a generation that
  committed earlier keeps `selectable: true` with its committed live set intact. A selection
  pointer already on the generation is not moved, so it keeps serving its last committed live set.
- `LocalGenerationStore.select` refuses (Left, nothing written) a generation that does not exist,
  has `selectable: false`, or whose `lastValidation.passed` is false. Only a later passing commit
  makes such a generation selectable again. It also refuses, with a reason starting
  `manifest-mismatch:`, a generation that breaks the generation-completeness invariant below.
- The typed reason of a blocked commit is `CommitOutcome.Blocked.code`, also `outcomeCode` in the
  report JSON: `incomplete` (input rejections or units not embedded), `validation-failed`,
  `incomplete-relative-to-selected`, `carried-metadata-unreconcilable` (P8-S11, see "Resolved
  locally (P8-L2 continuation): carried-chunk metadata"), or `select-refused` (which covers a
  `manifest-mismatch:` refusal).
- Old generations are kept for inspection. A later run under the same fingerprint can complete a
  failed generation and reuses its written vectors.
- An index with no input in the run is not touched, even when its provider configuration changed.

### Generation-completeness invariant (PB3)

A generation may be selected only if its persisted contents match its intended manifest.

- Intended manifest. Each commit records `manifest` in `generation.json`
  (`p8l1-local-generation-v2`): `committedByRunId`, `fingerprintId`, `liveCount`, and
  `membershipDigest`. The digest is `sha256:<64 hex>` over core
  `IdHash.preimage("scholarchain.p8l1.generation-membership", "v1", fields)`, where the fields are
  the logical index name, the entry count, then per live entry in logical-chunk order its logical
  document ID, chunk ordinal, vector key and content revision
  (`GenerationManifest.membershipDigest`). It is recorded after `live.json` is written. A
  generation that has never committed has `manifest: null`.
- Check at selection. `select(id, runId, expected)` requires, in this order, that a manifest is
  recorded, that it names the generation's fingerprint ID, that `live.json` holds exactly the
  recorded count and membership digest, that the recorded manifest equals `expected` when given,
  and that every live vector passes `validateLiveSet` (vector present and matching its entry,
  write checks under the generation's fingerprint, text pointer and hash). The orchestrator
  passes as `expected` the manifest of the commit it has just made, including its run ID, so the
  switch selects exactly the membership that run intended. Any failure leaves `selected.json`
  untouched. The index outcome is `BLOCKED` with code `select-refused`, `lastValidation.passed`
  becomes false on the target, and the run exits 2.
- Candidate membership. When the target is the selected generation, the in-place update keeps
  the documented retention: the candidate is the committed live set plus this run's units, and
  absent chunks stay live. For any other target, the candidate is exactly this run's eligible
  units plus the selected generation's chunks absent from this run's input, taken from the
  target's committed live set. F1 then requires those chunks under the selected generation's
  vector key (PB5). With no selection, the candidate is exactly this run's eligible units. A
  chunk in the target's persisted
  `live.json` that is in neither set is a leftover, for example a chunk committed by a run that was
  interrupted between its commit and its selection swap. A leftover is excluded from the
  candidate, so it is never served. Its vector file is kept and nothing is deleted. Each leftover
  is recorded as a `leftover-excluded` event (stage `plan`) with its vector key. A leftover is not
  a retired revision and is not listed under `retired`. A new revision of a chunk in the input
  still retires the target's older revision as before.
- Interrupted switch. If the process dies after the target's commit and before the swap, the
  selection and the selected generation are unchanged. A resume (same run ID, same input) does
  not reuse the selection it saw before the crash. It re-reads the current selection, builds the
  candidate against it, and completes the switch whenever the candidate passes the coverage
  check against the current selection and validation, then `select`. There are four branches.
  1. Selection unchanged since the crash. The resume repeats the checks, validation and commit
     with the same membership, then selects the target. Pinned by `GenerationCompletenessSpec`
     and test-engineer's `Pb3CommitSelectCrashSpec`.
  2. Another run has since selected the target. The resume is an in-place update of the selected
     generation with its retention: the candidate is the target's committed live set with this
     run's units replacing the target's entries for their chunks (a replaced entry with another
     key is retired), chunks absent from the input stay live, and no coverage check applies. The
     candidate is still validated: a validation failure blocks the commit with
     `validation-failed`, and the selection pointer stays on the target, serving its last
     committed live set. Otherwise the outcome is `LIVE_SET_UPDATED`, or `UNCHANGED` when that
     live set is unchanged, the target is selectable and its manifest holds.
  3. The selection has moved to another generation that the target covers (the age of the
     generations is not considered). Every chunk live in that selection is in the candidate, and
     each one absent from this run's input is in the target's committed live set under the same
     vector key. Coverage passes, so after validation the resume commits and selects the target,
     which moves the selection off that generation. Its files are kept but are no longer served.
     Because coverage compares vector keys (PB5), each carried chunk keeps the vector identity
     that was being served. Its compared source-document fields are reconciled to those the
     current selection serves; the uncompared provenance `runId` and the identity-bound
     `textHash` can still be the target's (P8-S11 and P8-S12, "Resolved locally (P8-L2
     continuation): carried-chunk metadata").
     A resume that finds the reconciliation already committed by its interrupted invocation
     writes nothing new for it (pinned by `CarriedMetadataReconciliationSpec`, "interrupted
     reconciling switch").
     Recovery by a different run (CM-8, record 031). The reconciling switch is interrupted after
     its commit and before `select`. The selection does not move. A later run with a different
     run ID, the same fingerprint and the chunk still carried then completes the switch. The
     target's effective record already matches the selected generation on the compared fields,
     so that run writes no record (`metadataUpdated` 0, no `carried-metadata-reconciled` event).
     It re-commits the target, because a non-selected target is never `UNCHANGED`, and then
     selects it. Run attribution then differs by artifact:
     - the served record keeps its writer's metadata `runId`, here the interrupted run; its
       provenance is still the selected generation's, whole;
     - the re-commit records the committing run in the manifest's `committedByRunId`
       (`GenerationManifest.of(gid, rid, entries)`);
     - `select` records the selecting run in `selectedByRunId` of `selected.json`.

     So the run that wrote a served record can differ from the run that committed and selected
     its generation. This is the documented local contract, not a defect. Which run a served
     record should claim is deferred (see "Run attribution (deferred)" under "Resolved locally
     (P8-L2 continuation): carried-chunk metadata"). Pinned by test-engineer's
     `CarriedMetadataSpec` CM-8, and the reconciliation itself by its CM-7.
  4. The selection has moved to a generation the target does not cover: it holds a chunk absent
     from this run's input that the target's committed live set lacks, holds at a different
     revision, or holds under a different vector key. The commit is blocked with
     `incomplete-relative-to-selected`, and the selection is unchanged.

  Branches 2, 3 and 4 are not pinned by a resume test. Only branch 1 is. The coverage rule that
  branches 3 and 4 apply is pinned outside a resume by `ReviewRepairsSpec` (F1) and
  `CarriedIdentitySpec` (PB5). CM-8 is a recovery by a different run ID, not a resume. A later
  run selects exactly its own candidate membership.
- Crash between `live.json` and `generation.json`. The persisted live set no longer matches the
  recorded manifest, so `select` refuses the generation, and `verify` reports the mismatch. For a
  non-selected target, the next run under its fingerprint rebuilds the candidate and commits it,
  which records a new manifest. For the selected generation, which keeps serving the validated
  `live.json` it last wrote, the "unchanged" short-circuit also requires the manifest to match. A
  later run under that fingerprint therefore validates and recommits the live set
  (`LIVE_SET_UPDATED`), which records the manifest again.
- The query path does not read the manifest. It serves the selected generation's `live.json`.
  See "Query check" for the integrity checks the query applies and those it does not, including
  the unresolved malformed `metadataRecord` fallback.
- Metadata records (P8-L2). An entry's `metadataRecord` reference is part of its membership: the
  digest field of such an entry is its content revision followed by ` metadataRecord=` and the
  reference. An entry without a reference keeps exactly the P8-L1 field, so the digest of a live
  set without metadata updates is unchanged. Validation (and so `select` and `verify`) requires
  each referenced record to exist, to hash to its reference, to name the entry's key, chunk and
  revision and the generation's fingerprint, and to pass the write checks (metadata schema,
  limits, consistency, text pointer) in place of the vector's own metadata. A record composed by
  the carried-metadata reconciliation (P8-S11) is referenced the same way, so the manifest, the
  validation and `select` cover it like any PB1 record.

Pinned by `GenerationCompletenessSpec`. The independent reproduction is test-engineer's
`tests/adversarial/embedding/.../Pb3CommitSelectCrashSpec`. Its interruption point is the
`generation-validated` event, which is the first event-clock read after the target's
`live.json` is written. That event is appended after `store.commit` and before `store.select`.
`GenerationCompletenessSpec` uses the same seam, the injectable `EventClock`, and adds no
production test hook.

## Report counts and process exit

`IngestionReport.overall` and each `IndexReport.counts` include the required counts:

- `inputUnits`, `uniqueUnits`, `duplicateInputs`, and `alreadyCurrent`
- `embeddingCalls`: units sent to the provider, counted once per attempt
- `vectorsWritten`, `rejected`, `generationsCreated`, and `selectedGenerationChanged`

They also include four supplementary counts:

- `reusedVectors`: vectors already stored in the target generation, not re-embedded
- `revisionsRetired`
- `absentFromInput`
- `metadataUpdated` (P8-L2, last among the counts in `IngestionCounts.asPairs` and in every
  report and event `counts` object built from them; the `run-finished` event appends `exitCode`
  after them): units whose stored vector was reused without a provider call while the
  committed live entry now references a new metadata record. It is counted only when the live set
  was committed, like `revisionsRetired`. Such a unit is not counted in `alreadyCurrent`; in a
  target that is not the selected generation it is also counted in `reusedVectors`. Since
  P8-S11 it also counts each chunk carried into a switch whose target metadata was reconciled to
  the selected generation's source-document fields (no new report field). Such a chunk is not an
  input unit, so it is in no other count except `absentFromInput`.

The report JSON keeps its schema label `p8l1-local-ingestion-report-v1`; the only change is the
appended `metadataUpdated` count, so `runs/<runId>/report.json` and the entry point's `overall:`
line differ from P8-L1 output by that count alone.

Each rejection records its code, detail, `permanent` or `transient` classification, and attempts.
The identity is `inputUnits = uniqueUnits + duplicateInputs + inputs rejected as invalid or
conflicting`. The counts describe one invocation.

| Exit | Meaning |
|---|---|
| 0 | `success`: nothing was rejected and no index commit was blocked |
| 2 | Completed with at least one rejection or a blocked commit |
| 3 | `IngestionRefusal` before any queue or vector write: bounds, too many units, missing or invalid provider, state locked, run input mismatch |
| 1 | Reserved for an uncaught exception in the entry point; storage does not produce it on purpose |

## Event log

`events/<runId>.jsonl` holds one JSON object per line. Every line carries this label:
`LOCAL-ONLY, RunLedger-compatible, not the Phase 7 RunLedger contract`. Each line also has
`schemaVersion` (`p8l1-local-event-v1`), `runId`, a per-file `sequence`, `stage`, `eventType`,
optional `logicalIndex`, `generationId`, and `vectorKey`, `counts`, `detail`, and `recordedAt`
from the injected `EventClock`. `recordedAt` is the only time field. Determinism comparisons
exclude it (`LocalEventLog.TimeFields`, `LocalEventLog.withoutTime`). No other persisted file
contains a time field, so equal input and run ID give byte-identical state.

Event types added by P8-L2: `metadata-updated` (stage `validate`, one per chunk whose committed
entry references a new metadata record, after `generation-validated`),
`switch-blocked-before-embedding` (stage `plan`), `batch-failure-isolated` and
`unit-requeued-alone` (stage `embed`). Added by P8-S11: `carried-metadata-reconciled` (stage
`validate`, one per carried chunk whose committed entry references a reconciled record, after
`generation-validated`); a pre-check block with `carried-metadata-unreconcilable` is logged as
`switch-blocked-before-embedding`.

A crash can leave a torn last line. `read` skips each unparseable line and returns the number
skipped. Before an append, if the file is non-empty and does not end in `\n`, a `\n` is written
first in the same write, so the torn fragment stays its own line and never swallows the next
event. The next sequence number of a file is one past the largest parsed `sequence` and at least
the number of non-empty lines, so a skipped line consumes a number and no number repeats.

## Query check

`LocalVectorQuery.query` refuses a query whose fingerprint ID differs from the selected
generation's (`QueryError.FingerprintMismatch`), even at equal dimension. It also refuses a
missing selection, a wrong dimension, non-finite values, an all-zero vector for cosine, and
`topK` outside 1..100. Otherwise it ranks the live set by brute force, reading each live entry as
served (`readLive`): `QueryHit.metadata` is the effective metadata, the referenced metadata
record's after a metadata-only update (PB1). The query skips a live entry whose vector file is
missing (as in P8-L1), and an entry whose metadata record reference is invalid, or whose record
is missing, altered, unreadable, or disagrees with the entry on vector key, chunk, content
revision or fingerprint ID (`readMetadataRecord`, `effective`). A vector file that exists but
cannot be parsed or decoded is not skipped: `readVector` throws (for unparseable JSON,
`LocalStateCorrupt` from `LocalFiles.readJson`), and the query does not catch it, as in P8-L1.
For cosine, `score` is the cosine similarity, ordered descending. For euclidean, it is the
distance, ordered ascending. Ties break by key. This is fake-contract evidence only and does not
measure semantic quality.

Query-time integrity is partial. Not all integrity checks are applied at query time, and complete
query-time integrity is not claimed.

- Implemented in the query path (`LocalVectorQuery.query`, `LocalGenerationStore.readLive`,
  `effective`, `readMetadataRecord`), skipping the entry on failure:
  - missing vector: the live entry's vector file does not exist;
  - record hash: the referenced metadata record has an invalid reference, or is missing,
    unreadable, or does not hash to its reference;
  - identity agreement: the record disagrees with the entry on vector key, logical chunk, content
    revision or fingerprint ID.
- Not applied at query time. `select` and `verify` apply them (`manifestProblems`,
  `validateLiveSet`), and the query does not:
  - the manifest: the live count and membership digest against the recorded manifest;
  - the vector file's agreement with its entry on key, chunk, revision and fingerprint ID;
  - the write checks on the vector and on the effective metadata (schema, limits, consistency,
    dimension, finite values);
  - resolution of the text pointer and its hash against the content revision.

  The vector file itself carries no hash.

Unresolved integrity limitation: a malformed `metadataRecord` falls back silently. It is untested
and unresolved.

- Behaviour. In `live.json`, a `metadataRecord` value that is present but is not a JSON string,
  for example a number, an object or `null`, is read as absent. `LocalFiles.optStr` returns `None`
  for it (`LocalGenerationStore.live`, `LocalGenerationStore.scala:376`). The entry then has no
  reference, so `readLive` returns the vector file's own metadata and provenance. Those are
  possibly older than the record the entry referenced, for example from before a PB1 update or a
  carried-metadata reconciliation. The query serves them with no error and without skipping the
  entry.
- Detection, temporary. `select` and `verify` detect it through the membership digest, but only
  until the next ingestion commit of that generation. The entry's digest field loses its
  ` metadataRecord=` reference, so `live.json` no longer matches the recorded manifest
  (`manifest-mismatch:` at `select`). The query path does not read the manifest, so a selected
  generation in this state is served with the fallback metadata.
- Loss of detection. The next ingestion run under the same fingerprint that reaches a commit for
  that index (eligible input, no block) re-records the manifest over the reference-less live set.
  For the selected generation the `UNCHANGED` short-circuit is skipped because the manifest does
  not hold, a live chunk absent from the input is carried with its entry as it is, validation
  checks an entry without a reference against the vector file's own metadata, and the commit
  rewrites `live.json` without the field and records a manifest that matches it. For a target
  that is not selected, ingestion commits before it selects, so `manifest-mismatch:` at `select`
  is not reached in the ingestion flow. The run is reported as an ordinary outcome
  (`LIVE_SET_UPDATED` for the selected generation, `SELECTED` for a switch), with no event about
  the lost reference. After it, `verify` is ok, `select` no longer refuses, the PB1 or reconciled
  record the entry referenced stays on disk unreferenced, and the possibly older fallback
  metadata is the committed served state. Two cases differ: a chunk in the run's input at the same
  vector key is decided against the vector file's own metadata, so it gets a new record when that
  metadata differs from the input's and otherwise stays reference-less with metadata equal to the
  input's; and a carried chunk of a switch whose source-document fields differ from the selected
  generation's is reconciled to a new record. This is inferred from the code
  (`EmbeddingIngestion` commit path, `LocalGenerationStore.commit` and `validateLiveSet`) and is
  not tested.
- Status. No test pins this behaviour. No query-time check for it is implemented, and no
  recovery is documented here. A string value that is not a valid reference is different: it is
  caught at query time (record hash, above).

## Promotion blockers (must be resolved before real integration)

PB1 and PB2 were deliberate behaviours of the P8-L1 seam. Work order P8-S9 (local order P8-L2)
resolved both locally, and added the switch pre-check; see the three sections below. PB3 and PB5
were resolved locally earlier, as described after them. PB1 and PB2 are resolved locally,
pending human acceptance. The owner decisions of record 001 section 6 have these proposed local
dispositions (P8-L2 continuation, record 015; pending human acceptance):

1. PB2 partial commit. Disposition 1: valid vectors of a partially failed run persist (and are
   reused by a later run with no provider call), but an incomplete candidate is never committed,
   selected or served. The index is `BLOCKED` with `incomplete` and the previous selection keeps
   serving. This is the implemented behaviour, pinned by `CarriedMetadataReconciliationSpec` "D1"
   and test-engineer's `CarriedMetadataSpec` "D1".
2. PB2 cross-run quarantine. Disposition 2: kept as bounded per-run `maxAttempts` for this
   fake-only slice. Cross-run quarantine is not implemented. A permanently failing text costs up
   to `maxAttempts` attempts under each new run ID: one when it is alone in its call (for
   example, when the other units are reused), two when it shares a call without transient
   failures, and up to `maxAttempts` with transient failures or interruptions (see "Manifest queue
   state machine"). This corrects the imprecise "one attempt per new run ID" wording of record
   001 section 6 item 2; the frozen expectations of record 001 are not rewritten.
3. PB1 carried-chunk metadata. Disposition 3: resolved locally by work order P8-S11; see
   "Resolved locally (P8-L2 continuation): carried-chunk metadata".
4. PB1 real-adapter form. Disposition 4: deferred to the D-1..D-6/D13 coordination decisions; no
   cloud policy is implemented here. A metadata-only update or a carried-metadata reconciliation
   on a real S3 Vectors index conflicts with Phase 7 P8-12/D-3, "vectors are never overwritten"
   (record 004). Phase 7 revision 6, D-3 Option A (single-run ownership of every vector, a new
   physical index version for a new model) conflicts further, because both local mechanisms write
   new metadata attributed to a new run; see P8-L2 record 018.

Each resolution below also names the promotion considerations that remain for a real index.

### Resolved locally (PB1): metadata-only update

Previously (P8-L1, "Known limitation (F2)"), a unit with identical text and a changed non-key
field was `SKIPPED_CURRENT` or reused, and the stored metadata and provenance stayed stale.

- Field set. The comparison covers every metadata key of `VectorMetadataSchema.forUnit` except
  `runId`, and every core `Provenance` field except `runId`
  (`MetadataComparison.digest`: `sha256:` over core `IdHash.preimage(
  "scholarchain.p8l2.metadata-comparison", "v1", [canonical metadata JSON without runId,
  provenance JSON without runId])`). With the vector key, content revision and fingerprint ID
  equal, the differences it can see come only from the non-key unit fields `sourcePointer`,
  `provenance` (also through the metadata key `sourceDatasets`), `researcherIds`, `communityIds`,
  `workIds`, `topicIds`, `institutionIds` and `timeWindow` (`startYear`, `endYear`). The other
  keys are fixed by the key (`logicalIndex`, `documentType`, `logicalDocumentId`,
  `chunkOrdinal`), the revision (`contentRevision`, `textPointer`), the fingerprint (`modelId`,
  `modelVersion`, `fingerprintId`) or the policy versions, which must equal the fingerprint's.
  Both run IDs are excluded: the metadata `runId` names the writing run, and the fixture's
  `Provenance.runId` is the ingestion run, so a change of run IDs alone is never an update (Runs
  B and D stay already current).
- Effective metadata of a chunk in a generation: the metadata and provenance of the referenced
  metadata record when its committed live entry has `metadataRecord`, otherwise the vector file's
  own.
- Rule. Already current additionally requires the effective metadata digest to equal the unit's.
  Same key, revision and fingerprint with a different digest is a metadata-only update: no
  provider call, the stored vector values are reused, and the vector file is never rewritten. The
  unit's metadata (with this run's `runId`) and provenance are written as a `MetadataRecord`,
  create-only, under `metadata/<64 hex>.json` of the generation, where the hex is SHA-256 of the
  record's exact bytes and the reference is `sha256:<hex>`. The live entry references it through
  `metadataRecord`, and the commit goes through the existing validation and the PB3 manifest,
  whose digest covers the reference. The same applies when the reuse path of a non-selected
  target finds a stored vector whose effective metadata differs. Event `metadata-updated`, count
  `metadataUpdated`. The queue item keeps its P8-L1 state (`SKIPPED_CURRENT` in the selected
  generation, reused `SUCCEEDED` in another target); the decision is recomputed on every
  invocation, so a replay of the same run after the update finds the record current.
- Record file layout (compact JSON): `schemaVersion` `p8l2-local-metadata-record-v1`, `label`,
  `vectorKey`, `logicalIndex`, `logicalDocumentId`, `chunkOrdinal`, `contentRevision`,
  `fingerprintId`, `metadata` (canonical, including the writing `runId`), `provenance` (core JSON).
- Reads. `LocalVectorQuery.query` and `LocalGenerationStore.readLive` return the effective
  metadata and provenance. `readVector` still returns the vector file exactly as written.
- Integrity. A record is never overwritten. An effective record that is missing, altered (its
  bytes no longer hash to its reference) or unreadable is never served (`readLive` returns None,
  the query skips the entry, `verify` and `select` report it). The next commit that reaches the
  chunk writes a new record for the unit; if that record would have the same reference as the
  altered file, the create-only write refuses, and the commit is blocked `validation-failed`.
- Byte compatibility. State written without any metadata update is byte-identical to P8-L1: no
  `metadataRecord` field in `live.json`, no `metadata/` directory, and the membership digest
  unchanged. `runs/<runId>/report.json` differs by the appended `metadataUpdated` count only.
- Residuals and owner decisions (record 001 section 6):
  1. A chunk carried into a switch (absent from the input) has no unit to compare with. Until
     P8-S11 it kept the target's effective metadata. Since P8-S11 its compared source-document
     fields are reconciled to the selected generation's, or the switch is rejected (see "Resolved
     locally (P8-L2 continuation): carried-chunk metadata"). The uncompared provenance `runId`
     and the identity-bound `textHash` are outside that comparison and can stay the target's.
     This residual is resolved locally.
  2. The real-adapter form of PB1 conflicts with Phase 7 P8-12/D-3, "vectors are never
     overwritten" (record 004): a real S3 Vectors index stores metadata with the vector, so a
     metadata-only update there needs either an overwrite of the vector's metadata or a separate
     metadata store with a served-entry reference like this one. Not decided here (disposition
     4).
- Pinned by `P8l2PoliciesSpec` (PB1 rows 1-4 of record 001, each listed field, run-ID-only
  control, non-selected target, revert, altered record, byte compatibility), `ReviewRepairsSpec`
  "PB1 (replaces F2 pinned limitation)", and test-engineer's `Pb1MetadataUpdateSpec`.

### Resolved locally (PB2): permanent failure isolation within a batch

Previously (P8-L1, decision F3), one permanent provider failure rejected every unit of its call
at 1 attempt each.

- Rule. See "Manifest queue state machine": a permanent failure of a call with more than one unit
  returns each unit below `maxAttempts` to `PENDING` with the durable queue field
  `sendAlone: true` (omitted when false); each is then sent alone. A permanent failure of a
  single-unit call is that unit's `FAILED_PERMANENT`, never sent again in the run, including on
  resume and on replay of the same run ID. A unit already at `maxAttempts` fails with the
  batch-level detail (F3, now the fallback). Transient failures keep their P8-L1 behaviour.
- Valid units of the call are embedded, written and `SUCCEEDED`. The index commit stays blocked
  (`incomplete`) while any unit of the index failed: the completeness invariant is not relaxed
  and the previous selection stays. A later run without the failing unit (or with corrected
  text) reuses the stored vectors with no provider call.
- Residuals and owner decisions (record 001 section 6): a partial commit (serving the valid units
  while one failed) is not allowed; a permanently failed text is not quarantined across runs, so
  each new run ID spends up to `maxAttempts` attempts on it (3 with the default; see "Manifest
  queue state machine").
- Pinned by `P8l2PoliciesSpec` (PB2 rows 1, 2, 3, 3', 4, durable mark across an interruption,
  transient control), `ReviewRepairsSpec` "PB2 (replaces F3 pinned decision)" and "F3 fallback",
  and test-engineer's `Pb2FailureIsolationSpec` and `RetryBoundsSpec`.

### Switch pre-check (P8-L2)

- Rule. When an index has a selected generation and the run's target is a different generation,
  `EmbeddingIngestion.coverageProblems` is evaluated before any queue item, document write,
  generation creation or provider call for that index, over the candidate the commit would build:
  this run's eligible entries plus the selected generation's chunks absent from the input, taken
  from the target's committed live set (empty when the target does not exist). On failure the
  index is `BLOCKED` with `incomplete-relative-to-selected` and event
  `switch-blocked-before-embedding`; the problems name each uncovered chunk. Zero provider calls,
  no queue item, no document, no generation; the selection and every committed live set stay
  unchanged, and an existing target's `lastValidation` records the failure (as before). Other
  indexes of the run are processed normally.
- The post-embedding check stays as defence in depth. The pre-check can never block a switch the
  post-check would accept: between the two, nothing changes the selection or the target's
  committed live set (single writer, and the only write to `live.json` is the commit itself), and
  coverage compares only chunks, keys and revisions, which are the same in both candidates. A
  switch that fails coverage before embedding therefore fails it after embedding too, or is
  blocked earlier there as `incomplete` (for example when an input of a selected chunk was
  rejected, which now reports `incomplete-relative-to-selected` instead).
- Carried metadata (P8-S11, P8-S12). When coverage passes, the pre-check also computes the
  carried-metadata reconciliation over the same carried entries, without any write, including the
  provenance version check. If any carried chunk cannot be reconciled safely, the index is
  `BLOCKED` with `carried-metadata-unreconcilable` and the same zero-call, nothing-created
  guarantees and event. The commit computes the same reconciliation over the same entries (the
  selected generation's and the target's committed state do not change in between), so this
  check is never stricter than the commit: a switch it blocks would also be blocked at the
  commit. When the run has input rejections, the commit can block first with another code (for
  example `incomplete`), so the code reported there can differ.
- Pinned by `P8l2PoliciesSpec` (Switch rows 1-5, other index unaffected, existing target, covered
  target), `ReviewRepairsSpec` F1(a)/F1(b), `CarriedIdentitySpec`,
  `CarriedMetadataReconciliationSpec`, and test-engineer's `SwitchPrecheckSpec` and
  `CarriedMetadataSpec`.

### Resolved locally (P8-L2 continuation): carried-chunk metadata

Work order P8-S11, from record 015 ("CARRIED METADATA") and record 016 (sections 2-4).

- Finding (P8-T6, record 020). A switch to an older target generation with a carried chunk
  silently served the target's obsolete source-document metadata. For example, with `sourcePointer`
  updated to p1 while generation B was selected, a switch back to A with that chunk absent from
  the input served A's p0. When the update happened while the target itself was selected (the
  human's literal sequence, CM-1), there was no rollback, because the target already held the new
  record. Model-specific fields were always the target's own.
- Field classes. They partition the 21 keys of `VectorMetadataSchema.forUnit` and the 8 fields of
  core `Provenance` (`MetadataFieldClasses`). The metadata classes are those of record 016
  section 2. The provenance classes are those of record 023 section 2 (order P8-S12), which
  supersedes record 016's provenance row.

  | Class | Metadata keys | Authoritative source |
  |---|---|---|
  | Identity | `logicalIndex`, `documentType`, `logicalDocumentId`, `chunkOrdinal`, `contentRevision`, `textPointer` | The `chk1` vector key and the content revision |
  | Source-document | `sourcePointer`, `sourceDatasets`, `researcherIds`, `communityIds`, `workIds`, `topicIds`, `institutionIds`, `startYear`, `endYear` | The index's served values (rule below) |
  | Model-specific configuration | `modelId`, `modelVersion`, `fingerprintId`, `renderPolicyVersion`, `chunkPolicyVersion` | The generation's own record, never another generation's |
  | Run/audit | `runId` | None: never compared, no contract here |

  | Class | Provenance fields | Authoritative source |
  |---|---|---|
  | Identity | `textHash` | The content revision: when present, it equals it |
  | Source-document producer claim | `producer`, `sources`, `sourcesPointer`, `runId`, `policyVersion`, `modelVersion`, `promptVersion` | The index's served record, taken whole |

  Identity keys are equal in every generation that holds the vector key, and PB5 compares the
  key. The metadata model keys are fixed by the fingerprint (the policy versions must equal the
  fingerprint's). Core `Provenance` is one claim: a producer, its run, and its transformation
  versions. Storage does not bind those versions to the fingerprint, so they belong to the
  producer claim and are never combined with another record's producer, sources or run. Within
  the claim, the versions are compared (`ProvenanceVersionFields`) and the provenance `runId` is
  never compared (`UncomparedProvenance`). `sourceDatasets` is derived from provenance `sources`,
  so both move together.
- Authority rule. The authoritative source-document values of a chunk are the ones the index
  serves: the effective values of its selected generation. A run changes them only through its
  input. A chunk in the input takes the unit's values (PB1), which become authoritative when the
  run's commit is selected or updates the selected generation in place. A chunk carried into a
  switch (live in the selected generation, absent from the input) keeps the compared
  source-document values the selected generation serves at the start of the run: the
  source-document metadata keys and the provenance `producer`, `sources`, `sourcesPointer`,
  `policyVersion`, `modelVersion` and `promptVersion`. A switch never changes those values for a
  carried chunk. Besides the model-specific fields and the vector, it can change only fields
  outside that comparison: the metadata `runId` (run/audit), the uncompared provenance `runId`
  (record 023 section 2 rule 3) and the identity-bound provenance `textHash`. When the digests
  below are equal, the target's own record is served, so its provenance `runId` is served (in
  CM-6c the served run changes from Rb to Ra) and its `textHash` can differ from the selected
  one's. When they differ, the composed record takes the selected provenance whole, so neither
  provenance field changes.
- Reconciliation. For each carried entry of the target (already under the selected vector key,
  PB5), the selected generation's and the target's effective metadata and provenance are read
  and verified (`LocalGenerationStore.readLiveChecked`: the vector file exists, parses and matches
  the entry, and a referenced record verifies). The selected metadata must also pass the schema
  and agree with the target's on the identity keys, and the selected provenance `textHash` must
  be absent or the content revision.
  - Provenance versions (P8-S12, record 023 section 2 rule 1). If the provenance
    `policyVersion`, `modelVersion` or `promptVersion` differ between the selected and the target
    effective records (a value present on one side only counts as a difference), the chunk is
    unreconcilable. This holds even when every other field is equal.
  - Otherwise the two are compared by `MetadataComparison.sourceDocumentDigest`: `sha256:` over
    core `IdHash.preimage("scholarchain.p8l2.source-document-comparison", "v2", [canonical
    metadata JSON restricted to the source-document keys, producer, sources JSON, then "none" or
    "some:" + value for sourcesPointer, policyVersion, modelVersion and promptVersion])`. It
    covers the source-document class except the provenance `runId`, which is never compared. No
    identity, model-specific or run/audit field enters it. Label `v1` (P8-S11) left out the three
    versions. The digest is never stored.
  - Equal: nothing changes for the chunk (for example, CM-1, a switch back to a generation already
    reconciled, or a replay). When only the provenance `runId` differs (CM-6c), the target's own
    record is served with its own run ID.
  - Different: the commit writes a new create-only `MetadataRecord` in the target, and the
    carried entry references it. The record holds:
    - metadata: the target's own identity and model-specific keys, the selected generation's
      source-document keys, and `runId` = the reconciling run (as for a PB1 record);
    - provenance: the selected generation's, whole (P8-S12). Its versions equal the target's by
      the check above, its `runId` is copied (never compared), and its `textHash` is absent or the
      content revision. Before P8-S12 the versions and `textHash` were the target's, which could
      serve a producer claim that no run produced (review P8-CR11 F1).

    The record must pass the checks of the create-only write (`metadataRecordProblem`: vector
    present and matching, schema, limits, consistency). No vector file is written, nothing is
    embedded, nothing is copied wholesale across models, and the target's fingerprint is
    unchanged.
  - Counting and events. Each reconciled chunk is counted in `metadataUpdated` and emits
    `carried-metadata-reconciled` after `generation-validated`. A process death after the commit
    and before that event leaves the reconciled entry committed. The resumed run finds nothing
    left to reconcile, so it reports `metadataUpdated` 0 and logs no
    `carried-metadata-reconciled` event (the same holds for a PB1 update).
  - Coverage. The reconciled entry is part of the candidate, so validation, the PB3 manifest (whose
    digest covers the record reference) and `select` cover it. The PB5 key comparison runs first:
    a carried chunk under another key is still `incomplete-relative-to-selected` and is never
    reconciled. The in-place update of the selected generation is not affected: there the target
    is the authority.
- Rejection. If any carried chunk cannot be reconciled safely, the index is `BLOCKED` with
  `carried-metadata-unreconcilable` (exit 2), by the pre-check, before any queue item, document,
  generation or provider call. Unsafe cases:
  - the selected generation's effective record or vector is missing, altered, unreadable or does
    not match its entry;
  - the selected metadata fails the schema;
  - the target's own effective record or vector cannot be read;
  - the two disagree on identity keys, or the selected provenance `textHash` is not the content
    revision;
  - their provenance versions differ (P8-S12);
  - the composed record fails the schema or limits (for example, the target's longer model fields
    with the selected source lists exceed the 2 KB filterable limit);
  - another file already exists at the composed reference.

  The selection is unchanged, nothing is created, and the target's files are unchanged except the
  `lastValidation` in its `generation.json`. Other indexes of the run are processed normally.
  Obsolete metadata is never served silently. The commit path repeats the computation as defence
  in depth with the same code. Recovery: pass the chunk in the input. It is then not carried, and
  PB1 applies.
- Changed behaviour. Before P8-S11 a switch whose carried chunk's target record could not be
  read passed the pre-check and was blocked `validation-failed` at the commit (with no provider
  call when every input unit was reused). It is now blocked `carried-metadata-unreconcilable` by
  the pre-check. Before P8-S12 a carried chunk whose provenance versions differed was selected:
  with other source fields different it served a mixed claim (the selected run, the target's
  versions), and with only the versions different it served the target's versions. It is now
  blocked `carried-metadata-unreconcilable` by the pre-check (CM-6, CM-6b). Recovery as above:
  pass the chunk in the input.
- Residuals.
  - A provenance `runId`-only difference is not reconciled: the target's own record is served
    with its own run ID (record 023 section 2 rule 3). The run is a run/audit fact, out of scope
    (record 015). This CM-6c exception is unchanged by the CM-7 and CM-8 work (record 031).
    CM-7 is a different case. Its producer runs differ and a source-document field
    (`sourcePointer`) differs too, so the digests differ, and the composed record takes the
    selected provenance whole, including its `runId`. Its metadata `runId` is the reconciling
    run.
  - Run attribution (deferred). A served record keeps its writer's metadata `runId`. A
    generation's manifest records the run that last committed it, and `selected.json` records
    the run that selected it. As implemented, the live set of a selected generation can
    therefore hold records written by different runs. In CM-8 the served R2 record was written
    by the interrupted run, and its generation was committed and selected by a later run. The
    following are deferred to D-2/D-4, and nothing is redesigned here:
    - which run a served record should claim (writer, committer or selector);
    - whether serving membership may span writer runs;
    - the run vocabulary (for example a `loadRunId` or `producerRunId`);
    - run gating before top K.

    The local query applies no run filter.
  - A version difference is blocked, never repaired. Storage has no unit for a carried chunk, so
    it cannot decide which producer claim is current.
  - The reconciliation reads the selected generation's live entries, so a corrupted selected
    generation can block a switch away from it. The recovery is to pass the affected chunks in the
    input.
  - Real-adapter form: deferred (disposition 4).
- Pinned by `CarriedMetadataReconciliationSpec` (CM-1, CM-2 with replay and back to B, CM-3,
  CM-4, CM-5, CM-6, CM-6b, CM-6c, D1, field classes, digest, the unreconcilable kinds including
  `modelVersion`-only, `promptVersion`-only and one-sided version differences and a selected
  `textHash` that is not the content revision, a version difference that appears after the
  pre-check and is blocked at the commit, PB5 precedence, PB3, an interrupted reconciling
  switch), `CarriedIdentitySpec` "PB1 control", and test-engineer's `CarriedMetadataSpec` and
  `Pb5CarriedIdentitySpec` "PB1 control". In `CarriedMetadataSpec`, CM-7 pins a reconciliation
  with different producer runs and equal provenance versions. CM-8 pins the run attribution
  after an interrupted reconciling switch is completed by a different run (record 031).

### Resolved locally earlier (PB3, PB5)

Resolved locally (PB3, work order P8-S5): commit and selection swap remain separate writes, but
leftover chunks in a non-selected target are no longer merged into a selectable candidate, and
selection requires the generation-completeness invariant. See "Generation-completeness invariant
(PB3)". Pinned by `GenerationCompletenessSpec`. Promotion consideration that remains: the real
S3 Vectors adapter needs an equivalent of the recorded manifest and the checked selection,
because a real index has no local `live.json`. The design of that equivalent is not decided
here.

Resolved locally (PB5, work order P8-S8): a switch compares carried chunks by vector key, not
only by content revision. Previously a model switch with a chunk absent from the input could carry
the target's entry for that chunk at the same content revision but under a different vector key,
for example a different `documentType`, and selecting the target then restored that obsolete
identity together with its metadata and provenance.

- Rule. When the target is not the selected generation, `EmbeddingIngestion.coverageProblems`
  requires each chunk live in the selected generation and absent from this run's input to be in
  the candidate, taken from the target's committed live set, under the selected generation's
  vector key. The key is core `chk1` over the logical document ID, logical index name,
  `documentType`, ordinal and content revision, and it does not depend on the fingerprint, so an
  equal key means the same revision and the same key-bearing fields in both generations.
  Otherwise the commit is blocked with `incomplete-relative-to-selected` (exit 2). The problem
  names both keys. The previous selection, every committed live set, unrelated indexes and all
  generations stay, and the target's `lastValidation` records the failure. A chunk in this run's
  input may still carry a new revision or key.
- Recovery. Pass the chunk in the input: its unit is then embedded under its current key in the
  target (or its stored vector is reused) and the target's older key is retired.
- Limits. The switch is blocked, never repaired: storage does not re-key a carried chunk, because
  a chunk absent from the input has no unit to build the selected identity's metadata from. Only
  the target's committed live set is consulted, so a vector at the selected key elsewhere in the
  target directory, such as a retired entry or a vector from an uncommitted run, is not carried.
  The comparison covers the key-bearing fields only. A carried chunk with the selected key but
  different source-document metadata is accepted, and since P8-S11 it is reconciled to the
  selected generation's values or rejected `carried-metadata-unreconcilable` (see "Resolved
  locally (P8-L2 continuation): carried-chunk metadata"). Validation reads each candidate vector
  at its entry's key but does not re-derive that key from the stored metadata. It relies on the
  write path, which stores each vector under the key derived from the unit whose metadata
  it holds. The in-place update of the selected generation carries its own served entries, so it
  needs no key comparison. Promotion consideration that remains: the real S3 Vectors adapter
  needs the same key comparison against what the selected index serves.
- Pinned by `CarriedIdentitySpec` and test-engineer's
  `tests/adversarial/embedding/.../Pb5CarriedIdentitySpec`.

## Limitations

- Local fake only. There is no S3, S3 Vectors, DynamoDB, or SQS client, no IAM, and no network.
  The reference limits are not re-verified.
- Single writer per state directory, enforced by an OS file lock. There is no fsync, so the store
  is durable against process death only, not against power loss.
- Retries have no backoff.
- PB2 isolation re-sends each unit of a permanently failed multi-unit call alone. A failed text
  is not quarantined across runs (disposition 2). A partial commit is not allowed: valid vectors
  persist, but an incomplete candidate is never served (disposition 1).
- Embedding and validation are sequential, and validation reads every live vector of the
  committed generation.
- Query-time integrity is partial (see "Query check"). The malformed `metadataRecord` fallback is
  an unresolved and untested integrity limitation. It serves the vector file's own, possibly
  older, metadata. Only `select` and `verify` detect it, and only until the next ingestion commit
  of that generation, which re-records the manifest over the reference-less live set and is
  reported as an ordinary outcome. This is inferred from the code and not tested.
- Commit and selection swap are separate writes: `live.json`, then `generation.json`, then
  `selected.json`. An interruption between them leaves a target that is committed but not
  selected, or a `live.json` that does not match its recorded manifest. A committed target that
  is not selected is not served. A `live.json` that does not match its recorded manifest is not
  selectable and is not served, with one exception: when the crash between `live.json` and
  `generation.json` hits the selected generation's own in-place update, the selection pointer
  stays on it and the query path, which does not read the manifest, serves that `live.json`. That
  live set passed validation before it was written. It is served in that mismatched state until
  one of two things happens. Either a later run under that fingerprint with eligible input for
  the index finds that the manifest does not hold, so the "unchanged" short-circuit, which
  requires `manifestHolds`, does not apply, and the run validates and recommits the live set
  (`LIVE_SET_UPDATED`), which records the manifest again. `select` is not involved in that
  case, because the generation is already selected. Or a run under another fingerprint switches
  the selection away to its own generation. For a target that is not selected, the invariant
  check at `select` and the candidate membership rule handle both the committed-but-unselected
  target and the mismatched `live.json`, as described under "Generation-completeness invariant
  (PB3)". Leftover vector files are kept on disk and are not garbage-collected. `select` reads
  every live vector of the target again after validation.
- The fingerprint, provider port, and bounds are modeled locally. A shared configuration contract
  for embedding providers belongs to `domain-engineer` and is NOT YET PUBLISHED.
- The event log is not the Phase 7 RunLedger, and the text pointers are not S3 pointers.
