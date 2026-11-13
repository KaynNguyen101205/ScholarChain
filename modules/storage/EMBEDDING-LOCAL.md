# Local embedding ingestion (P8-L1)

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
  def readVector(id: GenerationId, key: String): Option[StoredVector]
  def verify(id: GenerationId): GenerationVerification   // manifest + compatibility + pointer/hash integrity
}
// GenerationManifest(committedByRunId, fingerprintId, liveCount, membershipDigest)
// object GenerationManifest { def membershipDigest(index: LogicalIndex, entries: Vector[LiveEntry]): String }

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
| Run ID | Provenance only: metadata `runId`, queue, events | Any key or identity |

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
runs/<runId>/manifest.json                                input digest, bounds, fingerprints
runs/<runId>/queue/<logical index>/chk1_<hex>.json        one queue item per unique unit
runs/<runId>/report.json                                  report of the latest invocation
events/<runId>.jsonl                                      local event log
```

Writes go to `<name>.tmp` and are moved over the target with `ATOMIC_MOVE`. Nothing is deleted.
No fsync is issued.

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
resume:   stale IN_PROGRESS -> PENDING, attempts kept
```

- An attempt is counted when the item enters `IN_PROGRESS`, before the provider call, so an
  interrupted attempt is still counted.
- `FAILED_RETRYABLE` runs again while `attempts < maxAttempts`. At the limit it is terminal and is
  reported as a transient rejection. `FAILED_PERMANENT` is never retried in the run. A dimension
  mismatch is permanent after 1 attempt.
- A provider failure is a batch-level result and applies to every unit of that batch (decision
  F3). A permanent batch failure is not isolated by re-sending its units one at a time, so a
  permanent failure stays exactly 1 attempt per unit, and one bad text in a batch of N fails all N
  units for the run. The rejection detail of a provider failure is the failure reason with up to
  two prefixes. The reason is the `EmbeddingFailure.reason` the provider returned, or, when
  `embed` throws an ordinary exception, the storage-built transient reason
  `provider exception <exception class>: <message>`. For a batch of N > 1 units, the batch scope
  `batch-level failure applied to all <N> units of the batch: ` precedes the reason; a
  single-unit batch has no scope. For a transient failure at the retry limit (code
  `provider-transient`), `retry limit <n> reached: ` precedes the scope, where `<n>` is
  `IngestionBounds.maxAttempts`. So such a failure in a multi-unit batch starts with
  `retry limit <n> reached: batch-level failure applied to all <N> units of the batch: `, and a
  permanent one (code `provider-permanent`) starts with the batch scope. A detail longer than 512
  characters (`EmbeddingIngestion.MaxDetailChars`) is cut there and ends in `...`. Units that
  failed in a run, permanently or at the retry limit, are attempted again only under a new run
  ID, with a fresh attempt budget; a provider `maxBatchSize` of 1, or a lower
  `IngestionBounds.maxBatchSize`, limits the blast radius. See "Promotion blockers" below.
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
- Known limitation (F2): the "already current" and reuse tests compare the vector key, the logical
  chunk, the content revision, and the fingerprint ID, not the other metadata-bearing fields. A
  unit with identical text but a changed `sourcePointer`, provenance, `researcherIds`,
  `communityIds`, `workIds`, `topicIds`, `institutionIds` or `timeWindow` is `SKIPPED_CURRENT` (or
  reused), exit 0, and the stored metadata and provenance keep their earlier values. The list
  names every unit field that is in neither the vector key nor the content revision, except
  `renderPolicyVersion` and `chunkPolicyVersion`, which must equal the fingerprint's (otherwise
  the unit is rejected `policy-version-mismatch`). `documentType` is not in the list because it
  is part of the vector key: identical text with a changed `documentType` has a new key, so it is
  embedded (or reused if that key's vector is already in the target generation), not
  `SKIPPED_CURRENT`. On commit the chunk's previous key in the target generation leaves the live
  set and is listed under `retired` with a `revision-retired` event, although its content
  revision is unchanged. This is deliberate in this seam: the vector key is core `chk1` over the
  logical document ID, logical index name, `documentType`, ordinal and text revision, and a vector
  file is written once and never replaced, so recording a metadata-only revision would need
  either an overwrite (forbidden by the key policy) or a key that covers a metadata digest (a
  change to the core `chk1` identity, owned by `domain-engineer`). A change to the listed fields
  therefore reaches storage only with a text change, a `documentType` change, or under a new
  fingerprint. Pinned by `ReviewRepairsSpec` "F2 pinned limitation".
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
  `incomplete-relative-to-selected`, or `select-refused` (which covers a `manifest-mismatch:`
  refusal).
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
     that was being served. Its non-key metadata and provenance are the target's stored ones
     (PB1).
  4. The selection has moved to a generation the target does not cover: it holds a chunk absent
     from this run's input that the target's committed live set lacks, holds at a different
     revision, or holds under a different vector key. The commit is blocked with
     `incomplete-relative-to-selected`, and the selection is unchanged.

  Branches 2, 3 and 4 are not pinned by a resume test. Only branch 1 is. The coverage rule that
  branches 3 and 4 apply is pinned outside a resume by `ReviewRepairsSpec` (F1) and
  `CarriedIdentitySpec` (PB5). A later run selects exactly its own candidate membership.
- Crash between `live.json` and `generation.json`. The persisted live set no longer matches the
  recorded manifest, so `select` refuses the generation, and `verify` reports the mismatch. For a
  non-selected target, the next run under its fingerprint rebuilds the candidate and commits it,
  which records a new manifest. For the selected generation, which keeps serving the validated
  `live.json` it last wrote, the "unchanged" short-circuit also requires the manifest to match. A
  later run under that fingerprint therefore validates and recommits the live set
  (`LIVE_SET_UPDATED`), which records the manifest again.
- The query path does not read the manifest. It serves the selected generation's `live.json`.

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

They also include three supplementary counts:

- `reusedVectors`: vectors already stored in the target generation, not re-embedded
- `revisionsRetired`
- `absentFromInput`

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

A crash can leave a torn last line. `read` skips each unparseable line and returns the number
skipped. Before an append, if the file is non-empty and does not end in `\n`, a `\n` is written
first in the same write, so the torn fragment stays its own line and never swallows the next
event. The next sequence number of a file is one past the largest parsed `sequence` and at least
the number of non-empty lines, so a skipped line consumes a number and no number repeats.

## Query check

`LocalVectorQuery.query` refuses a query whose fingerprint ID differs from the selected
generation's (`QueryError.FingerprintMismatch`), even at equal dimension. It also refuses a
missing selection, a wrong dimension, non-finite values, an all-zero vector for cosine, and
`topK` outside 1..100. Otherwise it ranks the live set by brute force. For cosine, `score` is the
cosine similarity, ordered descending. For euclidean, it is the distance, ordered ascending. Ties
break by key. This is fake-contract evidence only and does not measure semantic quality.

## Promotion blockers (must be resolved before real integration)

PB1 and PB2 are deliberate behaviors of the local seam. Both are kept exactly as implemented.
They are acceptable for P8-L1 and must be resolved before this path loads a real index. PB3 and
PB5 are resolved locally, as described after the list.

1. Metadata-only changes are treated as already current. A unit with identical text and a changed
   `sourcePointer`, provenance, ID lists (`researcherIds`, `communityIds`, `workIds`, `topicIds`,
   `institutionIds`) or `timeWindow` is `SKIPPED_CURRENT` or reused, and the stored vector
   metadata and provenance stay stale. Real integration needs a defined metadata update or
   invalidation policy covering filterable metadata and provenance. Owner of the decision:
   `storage-engineer` with `domain-engineer`, because the `chk1` identity is a core contract.
   Limitation text: "Known limitation (F2)" in the section on generations, selection, and
   "already current".
   Pinned by `ReviewRepairsSpec` "F2 pinned limitation".
2. One permanent provider failure rejects every unit in its batch. The failure scope is the batch,
   at 1 attempt per unit, so one bad text in a batch of N rejects all N for the run. Real
   ingestion needs an accepted failure-isolation policy, for example per-unit isolation or batch
   splitting, that stays compatible with the attempt-accounting invariants (an attempt is counted
   on entry to `IN_PROGRESS`, at most `maxAttempts` per unit and run, a permanent failure is never
   retried in the run). Limitation text: decision F3 under "Manifest queue state machine". Pinned
   by `ReviewRepairsSpec` "F3 pinned decision".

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
  target directory, such as a leftover, is not carried. The comparison covers the key-bearing
  fields only: a carried chunk with the selected key but different non-key metadata or
  provenance is accepted with the target's stored values (PB1). Validation reads each candidate
  vector at its entry's key but does not re-derive that key from the stored metadata. It relies
  on the write path, which stores each vector under the key derived from the unit whose metadata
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
- Embedding and validation are sequential, and validation reads every live vector of the
  committed generation.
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
