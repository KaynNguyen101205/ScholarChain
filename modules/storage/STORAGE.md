# ScholarChain storage module (Phase 7A, slices S1 and S2)

Owner: `storage-engineer`. Build variant: sbt project `storage`, Scala 3, depending on `core` only.

Status: local preparation. Every result behind this document is a **LOCAL FIXTURE RESULT** over
deterministic in-memory fakes. **AWS RESULTS: NOT RUN.** The module has no AWS SDK, makes no network
call, reads no credential, and holds no real bucket, table, account, Region or endpoint name. The
fixture is synthetic and proves storage behavior only; it is not an accepted upstream interface.

Slice S1 covers the common layer, the synthetic fixture, ordinary S3 and DynamoDB. Slice S2 adds
Neptune Database load files and query templates, S3 Vectors, the cross-store publication rule and
the four-store replay experiment. Upstream dependencies and the Phase 8 proposal are in
`HANDOFFS.md`. Repair SR1 (after review R1 and adversarial run T1) adds one policy per Neptune load,
the load run and producer run as two properties, one definition of an unresolved mention, the run
gate for Neptune and vector results, run-tied supporting-work resolution, parsed manifest row
counts, and the expired-session rule. Phase 7B (order S1) adds the QuerySession TTL-versus-retry
construction check (N4), job-recovery tests and the current resubmission behavior of the Neptune
loader (N3), the current optional status of `producerRunId` (N2), and the consumer-facing
`UPSTREAM-VALIDATION.md`. Decisions D-1 to D-6 remain pending and are not implemented.

## Packages

| Package | Contents |
|---|---|
| `scholarchain.storage.common` | Canonical JSON and content hashes, write outcomes and counts, failure classes, bounded retry with an injectable clock and sleeper, fault injection for fakes, logical zone and table names, supplied graph-count validation, the supporting-works record |
| `scholarchain.storage.s3` | Object-store port and in-memory fake, artifact identity and key layout, run manifest, completion pointer, publisher, reader |
| `scholarchain.storage.dynamodb` | Attribute-value items, conditional and batch ports, in-memory fake, create-only and compare-and-set writer, batch driver, the five table stores |
| `scholarchain.storage.neptune` | RFC 4180 openCypher CSV codec, load-file builder and parser, serialized-file validation, edge-class status table, load manifest, bulk-loader and graph-read ports with an in-memory fake, the loader, and bounded read-only query templates |
| `scholarchain.storage.vectors` | Record-003 limits, index definitions and the five-index catalog, the compact metadata contract, filter validation, the vector-store port and in-memory fake, and the loader |
| `scholarchain.storage.replay` | The cross-store publication coordinator and the deterministic replay report |

Phase 7A code never uses `scholarchain.storage.embedding`, which the parallel Phase 8 branch plans
to use (record 002, D13).

## Documentation basis

The only AWS documentation source is record 003
(`docs/agent-runs/phase-07/phase-7a/003-aws-documentation-reference.md`), captured on 2026-11-12.
No other numeric limit is used. The facts this slice relies on:

| Fact used | Source page (record 003) | Where |
|---|---|---|
| `If-None-Match: *` makes a put fail with 412 when the key exists; the first of concurrent conditional writes wins; an in-progress multipart upload is not an object | https://docs.aws.amazon.com/AmazonS3/latest/userguide/conditional-writes.html | `ObjectStorePort.putIfAbsent`, `ImmutableObjectWriter` |
| `PutItem` overwrites by default; `attribute_not_exists(<key>)` makes it create-only, evaluated against the one item named by both key values; a false condition fails with "The conditional request failed"; conditional `UpdateItem` supports compare-and-set | https://docs.aws.amazon.com/amazondynamodb/latest/developerguide/Expressions.ConditionExpressions.html | `ConditionalItemWriter`, `RunLedgerStore` |
| BatchWriteItem: up to 25 put or delete requests; items up to 400 KB; partition key up to 2048 bytes, sort key up to 1024 bytes; no per-item condition; a put overwrites; each put is atomic, the batch is not; failures return in `UnprocessedItems` to be resent with exponential backoff; the whole batch is rejected for two operations on one item, more than 25 requests or an item over 400 KB | https://docs.aws.amazon.com/amazondynamodb/latest/APIReference/API_BatchWriteItem.html | `BatchWritePort`, `BatchPutDriver`, `ItemLimits` |
| TTL attribute is a Number in Unix epoch seconds; expired items are deleted "typically within a few days" and stay readable until then | https://docs.aws.amazon.com/amazondynamodb/latest/developerguide/TTL.html | `QuerySessionStore` |
| openCypher CSV: separate node and relationship files, UTF-8, RFC 4180; `:ID`, `:LABEL`, `:START_ID`, `:END_ID`, `:TYPE`; `name:Type` property columns; IDs unique across loads | https://docs.aws.amazon.com/neptune/latest/userguide/bulk-load-tutorial-format-opencypher.html | `Csv`, `LoadFileBuilder`, `LoadFileParser` |
| Loader `format`, `mode` (RESUME skips loaded files), `failOnError` (loaded data persists), `updateSingleCardinalityProperties` default FALSE, explicit relationship IDs | https://docs.aws.amazon.com/neptune/latest/userguide/load-api-reference-load.html | `LoaderParameters`, `InMemoryNeptune`, `NeptuneGraphLoader` |
| Parameters in a separate `parameters` field; no list of parameterizable elements | https://docs.aws.amazon.com/neptune/latest/userguide/opencypher-parameterized-queries.html | `QueryTemplates` |
| Data-plane actions; `MERGE` needs Read and Write, `SET` needs Read, Write and Delete | https://docs.aws.amazon.com/neptune/latest/userguide/iam-dp-actions.html, https://docs.aws.amazon.com/neptune/latest/userguide/iam-data-access-policies.html | Loader and runtime identity split |
| S3 Vectors limits, CreateIndex parameters, metadata filtering and index modes, PutVectors and PutInputVector rules, key rules, complete overwrite | the seven S3 Vectors pages listed in record 003 | `VectorLimits`, `IndexDefinition`, `VectorFilters`, `VectorChecks`, `InMemoryVectorStore`, `VectorLoader` |

## Common layer

### Canonical serialization and content hashes

`storage-canonical-json-v1`: a core `WireValue` tree, so numbers keep their exact text; object keys
sorted by unsigned UTF-8 byte order (core `UnsignedUtf8`), recursively; array order kept; strings
escaped as ujson escapes them, without Unicode escaping; UTF-8 bytes. The compact form has no
whitespace. The pretty form, used for stored manifests and golden files, has two-space indentation,
`": "` after a key and one trailing newline.

A content hash is `sha256:` plus 64 lowercase hex characters. A record identity hash
(`contentHash`) is taken over the compact canonical form of the record's identity payload. A stored
object's checksum is taken over its exact bytes. Core records keep core's own serialization: an
evidence bundle is hashed over the exact text `EvidenceBundle.write` produces.

### Write outcomes and counts

Every logical write ends in exactly one outcome.

| Outcome | Meaning |
|---|---|
| `Created` | This load wrote the object or item. For a compare-and-set transition, it wrote the next version. |
| `Unchanged` | The backend already held identical content or the requested state, so nothing was written. |
| `Rejected` | A permanent refusal, never retried: invalid input, a conflicting payload under an immutable key, an invalid or stale state transition, or a `PERMANENT_VALIDATION` failure. |
| `Failed` | Retryable failures continued until the attempt or elapsed-time bound stopped them. |

`WriteCounts` reports `created`, `unchanged`, `rejected` and `failed` per item, and `retried` as the
sum of extra attempts (attempts minus one). After a lost acknowledgement the retry finds this
load's own write and reports `Unchanged`, so `created` is a lower bound of the objects this load
first wrote.

### Failure classes and bounded retry

| Class | Retried | Meaning |
|---|---|---|
| `TRANSIENT` | yes | Nothing is known to be persisted; a retry may succeed. |
| `THROTTLED` | yes | The store asked the caller to slow down. Unprocessed batch items are reported this way. |
| `UNKNOWN_OUTCOME` | yes | The request may have been applied, for example a persisted write whose acknowledgement was lost. Safe to retry only because every storage write is conditional or content-addressed and is decided by reading back. |
| `PERMANENT_VALIDATION` | no | The request itself is wrong. |

`RetryPolicy(maxAttempts, maxElapsedMillis, initialBackoffMillis, maxBackoffMillis)`: the delay
before attempt `n >= 2` is `min(maxBackoffMillis, initialBackoffMillis * 2^(n-2))`, with no jitter.
A retry stops when an attempt fails permanently, when `maxAttempts` attempts were made, or before a
backoff that would end later than `maxElapsedMillis` after the first attempt began; time spent
inside an attempt counts. `Clock` and `Sleeper` are injected; tests use `ManualClock` and
`RecordingSleeper`, so no test sleeps. These are storage-local policy values chosen by the caller,
not service limits.

### Logical names

Code names logical zones and tables; the caller injects where they live.

| Logical zone | Wire name | Core `StorageConfig` field |
|---|---|---|
| Raw | `raw` | `rawBucket` |
| Curated | `curated` | `curatedBucket` |
| Graph | `graph` | `graphBucket` |
| Semantic context | `semantic-context` | `ragBucket` |
| Reports | `reports` | none: caller-supplied (record 002, D2) |
| Logs | `logs` | none: caller-supplied (record 002, D2) |

`ZoneMap` needs all six zones as (bucket, prefix) pairs, and no two zones may share or nest a
location in one bucket. `ZoneMap.fromCoreStorageConfig` maps the published core contract and takes
reports and logs from the caller. Bucket names, prefixes and table names pass a storage-local safety
check only (no scheme, slash, traversal or whitespace); the services' own naming rules belong to the
infrastructure owner.

`TableNames` needs a distinct physical name for each of `run-ledger`, `entity-link-cache`,
`query-session`, `evidence-bundle` and `artifact-registry`. The published core `DynamoDbConfig`
names three other tables (record 002, D1), so these names stay storage-local until domain-engineer
extends the shared contract.

### Supplied graph counts

Storage never computes analytics. `SuppliedGraphCounts` (`storage-supplied-graph-counts-v1`) is
input from the graph producer, and `GraphCountCheck` only checks that it agrees with the records to
be loaded: node, mention, unresolved-mention, edge and isolated-researcher counts; each edge's
supplied weight equals its `jointPublicationCount` and the size of its supporting-work set; every
supporting work is in the load, lists both endpoints as accepted authors and lies in the window; the
first and last collaboration years equal the earliest and latest supporting years.

`unresolvedMentions` has ONE definition (`UnresolvedMentions`), used by `GraphCountCheck` over the
records and by the Neptune `LoadValidation` over the serialized rows: the mentions whose authorship
resolution is `UNRESOLVED`, `REJECTED` or `CONFLICT`, that is, every evaluated outcome other than
`ACCEPTED`. Core keeps `researcherId` absent for exactly these outcomes. There is no per-outcome
split in `storage-supplied-graph-counts-v1`; the three outcomes are counted together. An authorship
with no resolution ("not evaluated") is not counted, and a Neptune load refuses it.

### Fault model of the fakes

`InMemoryObjectStore` and `InMemoryTables` keep their state across loader instances and take a
`FaultInjector`: fail before persisting with a given class, persist then lose the acknowledgement,
or crash (throw `SimulatedCrash`, persisting nothing), per operation and key, a bounded number of
times, or crash after a number of persists. The fakes model only the documented behaviors listed
for each store below and do not claim to reproduce any service.

## Ordinary S3

### Keys and identity

The stable logical identity of an artifact is `ArtifactId(zone, name)`, for example
`graph / coauthor-supporting-works/window=2020-2022`. Its pointer form,
`scholarchain-artifact://<zone>/<name>`, is what records carry (for example
`CoauthorEdge.supportingWorksPointer`). It never changes between runs. A run-specific version lives
under an immutable key, relative to the zone prefix:

| Object | Zone | Relative key |
|---|---|---|
| Artifact version | the artifact's zone | `<name>/schema=<schemaRevision>/run=<runId>/<fileName>` |
| Run manifest | reports | `runs/run=<runId>/manifest.json` |
| Completion pointer | reports | `runs/run=<runId>/_COMPLETE.json` |

The run ID is the core `RunId`. Storage composes core IDs into keys and mints no canonical identity.

### Publication protocol

1. Validate the plan. An invalid plan writes nothing; every artifact is `Rejected`.
2. Write every artifact create-only (`If-None-Match: *`, modeled as `putIfAbsent`).
3. Read every artifact and every evidence object back and compare its checksum.
4. Write the run manifest create-only.
5. Write the completion pointer create-only, **last**.

| Case | Behavior |
|---|---|
| Identical replay | 412, stored bytes equal: `Unchanged`. Nothing is written. |
| Same immutable key, different content | 412, stored bytes differ: `Rejected` as a conflict. The stored object is kept, and no manifest or pointer is written for the new attempt. An earlier published run stays readable with its original bytes. |
| Interrupted upload or publication | An object write is all-or-nothing. A run without a completion pointer is not consumable. Recovery is a fresh publisher with the same plan: present objects are `Unchanged`, missing ones `Created`. |
| Lost acknowledgement | The write is retried; the 412 and equal bytes resolve it as `Unchanged`, with one retry counted. |
| Missing evidence object | Publication stops before the manifest: `evidence object missing`. |
| Checksum-mismatched evidence or artifact | Publication stops before the manifest: `evidence checksum mismatch` or `artifact checksum mismatch`. |

Consumers read only through `S3RunReader.open(runId)`, which requires the completion pointer, checks
the manifest bytes against the checksum the pointer pins, and checks every artifact read against
the checksum the manifest pins. No in-memory record of earlier calls is used; only backend state
decides a replay.

### Access patterns

| Operation | Lookup key | Returned fields | Boundedness | Provenance path | Write and replay rule | Owning producer |
|---|---|---|---|---|---|---|
| Open a run | reports `runs/run=<runId>/_COMPLETE.json` | run ID, manifest key, manifest checksum, artifact count | One object | Pointer pins the manifest checksum | Create-only, written last; replay `Unchanged` | storage loader (`storage-engineer`) |
| Read the run manifest | reports `runs/run=<runId>/manifest.json` | run ID, snapshot, schema and policy revisions, window, artifacts with key, checksum, byte length, record count, source and evidence references | One object; one entry per artifact of the run | Manifest `runId`, revisions, per-artifact `sourceRefs` and `evidenceRefs` | Create-only after every artifact validated; replay `Unchanged`, conflict `Rejected` | storage loader (`storage-engineer`) |
| Read an artifact version | `<zone>/<name>/schema=<rev>/run=<runId>/<file>` through the manifest | exact bytes, checked against the manifest checksum | One object | Manifest entry for the artifact | Create-only; replay `Unchanged`, conflict `Rejected` | producer of the artifact: curated records from Phases 4 and 5 (`hadoop-engineer`, `entity-resolution-engineer`), graph artifacts from Phase 6 (`spark-engineer`), semantic context from Phase 8 (`rag-engineer` renders, `storage-engineer` stores) |
| Resolve an edge's supporting works | `CoauthorEdge.supportingWorksPointer` to `ArtifactId`, then the manifest of the run that produced the edge | the complete supporting-work ID set of the edge | One object; the set must hold exactly `jointPublicationCount` works | Edge `provenance.runId` must equal the manifest run (the pointer names no run), then manifest entry, then `SupportingWorks` line | Read only | graph producer (`spark-engineer`), fixture-only now |
| List versions of an artifact | `<zone prefix>/<name>/` | keys | `maxKeys` from 1 to 1000, a storage-local bound | Keys embed schema revision and run ID | Read only | storage loader |

### Golden examples

The fixture run as published to the fake. Each line is a key under the test bucket
`local-fixture-bucket`, where each zone has the test prefix `zone-<zone>`, followed by the object's
checksum:

<!-- golden: phase7a/golden/s3/object-keys.txt -->
```text
zone-curated/authorships/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/part-00000.jsonl sha256:3f40a61ac3e4a960ee54f3197c14a23727ad039ce677eaf8b97a3d0169ea3d7a
zone-curated/researchers/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/part-00000.jsonl sha256:1f9d0a362620db3bc92cfd2751646c9817729e4bff18f49e1f48e2524e90d434
zone-curated/works/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/part-00000.jsonl sha256:32bc9bb93e3b7a71f8d807e7b3420b325c89451e3027380cd958e93cb4ce1ee8
zone-graph/coauthor-edges/window=2020-2022/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/part-00000.jsonl sha256:31cef161fc41d08113d9818b6d7e6eda8d7684c42503b0d6f95c999ebbbf0745
zone-graph/coauthor-supporting-works/window=2020-2022/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/part-00000.jsonl sha256:6d944c431f59faaa23a3bffdf0262cf7f7de9d42455395b157eba3fdbc598d03
zone-reports/runs/run=run-31d1b67903273e03efc7ccaecf17c2f7/_COMPLETE.json sha256:9e2a321e7d637f9270ad1c98ad1d1cb39aba52cf83db9822be4cc8dc01a078bb
zone-reports/runs/run=run-31d1b67903273e03efc7ccaecf17c2f7/manifest.json sha256:03fa47b6b68bab564375162034e0ab633a74d0010a047e5b6fd80dea3d03395d
zone-semantic-context/semantic-documents/researcher-profile/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/part-00000.jsonl sha256:5377aa6251f9b0eb40fb67c9a5f32acbf3d297a719bcd888229da39a18019f74
```

The run manifest (`storage-run-manifest-v1`):

<!-- golden: phase7a/golden/s3/run-manifest.json -->
```json
{
  "artifacts": [
    {
      "artifactName": "works",
      "byteLength": 6217,
      "contentChecksum": "sha256:32bc9bb93e3b7a71f8d807e7b3420b325c89451e3027380cd958e93cb4ce1ee8",
      "evidenceRefs": [],
      "fileName": "part-00000.jsonl",
      "recordCount": 3,
      "relativeKey": "works/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/part-00000.jsonl",
      "schemaRevision": "storage-fixture-v1",
      "sourceRefs": [
        "dblp:synthetic/phase7a/work-1",
        "dblp:synthetic/phase7a/work-2",
        "dblp:synthetic/phase7a/work-3"
      ],
      "zone": "curated"
    },
    {
      "artifactName": "researchers",
      "byteLength": 2097,
      "contentChecksum": "sha256:1f9d0a362620db3bc92cfd2751646c9817729e4bff18f49e1f48e2524e90d434",
      "evidenceRefs": [],
      "fileName": "part-00000.jsonl",
      "recordCount": 3,
      "relativeKey": "researchers/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/part-00000.jsonl",
      "schemaRevision": "storage-fixture-v1",
      "sourceRefs": [
        "dblp:synthetic/phase7a/work-1",
        "dblp:synthetic/phase7a/work-2",
        "dblp:synthetic/phase7a/work-3"
      ],
      "zone": "curated"
    },
    {
      "artifactName": "authorships",
      "byteLength": 3717,
      "contentChecksum": "sha256:3f40a61ac3e4a960ee54f3197c14a23727ad039ce677eaf8b97a3d0169ea3d7a",
      "evidenceRefs": [],
      "fileName": "part-00000.jsonl",
      "recordCount": 6,
      "relativeKey": "authorships/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/part-00000.jsonl",
      "schemaRevision": "storage-fixture-v1",
      "sourceRefs": [
        "dblp:synthetic/phase7a/work-1",
        "dblp:synthetic/phase7a/work-2",
        "dblp:synthetic/phase7a/work-3"
      ],
      "zone": "curated"
    },
    {
      "artifactName": "coauthor-supporting-works/window=2020-2022",
      "byteLength": 172,
      "contentChecksum": "sha256:6d944c431f59faaa23a3bffdf0262cf7f7de9d42455395b157eba3fdbc598d03",
      "evidenceRefs": [],
      "fileName": "part-00000.jsonl",
      "recordCount": 1,
      "relativeKey": "coauthor-supporting-works/window=2020-2022/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/part-00000.jsonl",
      "schemaRevision": "storage-fixture-v1",
      "sourceRefs": [
        "dblp:synthetic/phase7a/work-1",
        "dblp:synthetic/phase7a/work-2"
      ],
      "zone": "graph"
    },
    {
      "artifactName": "semantic-documents/researcher-profile",
      "byteLength": 570,
      "contentChecksum": "sha256:5377aa6251f9b0eb40fb67c9a5f32acbf3d297a719bcd888229da39a18019f74",
      "evidenceRefs": [],
      "fileName": "part-00000.jsonl",
      "recordCount": 1,
      "relativeKey": "semantic-documents/researcher-profile/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/part-00000.jsonl",
      "schemaRevision": "storage-fixture-v1",
      "sourceRefs": [
        "dblp:synthetic/phase7a/work-1",
        "dblp:synthetic/phase7a/work-2"
      ],
      "zone": "semantic-context"
    },
    {
      "artifactName": "coauthor-edges/window=2020-2022",
      "byteLength": 1069,
      "contentChecksum": "sha256:31cef161fc41d08113d9818b6d7e6eda8d7684c42503b0d6f95c999ebbbf0745",
      "evidenceRefs": [
        {
          "contentChecksum": "sha256:6d944c431f59faaa23a3bffdf0262cf7f7de9d42455395b157eba3fdbc598d03",
          "relativeKey": "coauthor-supporting-works/window=2020-2022/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/part-00000.jsonl",
          "zone": "graph"
        }
      ],
      "fileName": "part-00000.jsonl",
      "recordCount": 1,
      "relativeKey": "coauthor-edges/window=2020-2022/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/part-00000.jsonl",
      "schemaRevision": "storage-fixture-v1",
      "sourceRefs": [
        "dblp:synthetic/phase7a/work-1",
        "dblp:synthetic/phase7a/work-2"
      ],
      "zone": "graph"
    }
  ],
  "policyRevision": "synthetic-resolution-policy-v1",
  "runId": "run-31d1b67903273e03efc7ccaecf17c2f7",
  "schemaRevision": "storage-fixture-v1",
  "schemaVersion": "storage-run-manifest-v1",
  "snapshot": "synthetic-phase7a-snapshot-v1",
  "window": {
    "endYear": 2022,
    "startYear": 2020
  }
}
```

The completion pointer (`storage-completion-pointer-v1`):

<!-- golden: phase7a/golden/s3/completion-pointer.json -->
```json
{
  "artifactCount": 6,
  "manifestChecksum": "sha256:03fa47b6b68bab564375162034e0ab633a74d0010a047e5b6fd80dea3d03395d",
  "manifestRelativeKey": "runs/run=run-31d1b67903273e03efc7ccaecf17c2f7/manifest.json",
  "runId": "run-31d1b67903273e03efc7ccaecf17c2f7",
  "schemaVersion": "storage-completion-pointer-v1"
}
```

## DynamoDB

### Common rules

- Key schema for every table: partition key `pk` and sort key `sk`, both strings. Key text composes
  core IDs (`RunId`, `MentionId`, `QueryId`, `EvidenceBundleId`) and logical artifact names.
- `recordType` names the item schema; readers reject any other value. `contentHash` is the
  canonical hash of the item's identity payload, which excludes timestamps, versions and TTL, so a
  replay compares equal. Readers recompute it and reject a mismatch.
- Correctness-sensitive items are written by `ConditionalItemWriter`: create-only through
  `attribute_not_exists(pk)`; on a false condition the writer reads the item back, and equal
  `contentHash` is `Unchanged` while a different one is `Rejected`. The stored item is never
  overwritten.
- State changes are compare-and-set updates (`state` and `version` in the condition). Each attempt
  reads first; an item already in the target state is `Unchanged`; a false condition means a
  concurrent change and the next attempt reads again.
- Queries are bounded: `limit` from 1 to 100, a storage-local bound.
- `BatchWritePort` carries no per-item condition. `BatchPutDriver` rejects a batch with more than 25
  requests, two requests for one item, or an item over 400 KB before any call; resends
  `UnprocessedItems` under the retry policy; and reports items still unprocessed at the bound as
  `Failed`. Because a batch put overwrites, an accepted item counts as `Created` even when it
  replaced identical content. No S1 table writes through the batch port.
- Item size is checked with a local estimate (assumption, not verified): UTF-8 bytes of every
  attribute name and of every string or number text, plus one byte per boolean or null,
  recursively, with KB taken as 1024 bytes.

### TTL policy

| Table | TTL | Reason |
|---|---|---|
| RunLedger | none | Retained run and audit record |
| EntityLinkCache | none | Audit-relevant resolution decisions; validity is governed by the policy revision in the key, not by time |
| QuerySession | `expiresAt`, Number, Unix epoch seconds, creation time plus the caller's `ttlSeconds` | Disposable runtime session. Readers treat `expiresAt <= now` as absent, because expired items stay readable until deletion. A create over an expired, undeleted item is `Rejected`, so a create never reports success for a session readers cannot see. |
| EvidenceBundle | none | Audit record of what an answer cited |
| ArtifactRegistry | none | Retained publication record |

ResearcherMetricCache is **not** added: metrics are graph outputs read from the published graph
artifacts (and, after S2, Neptune), and no Phase 7A access pattern needs a DynamoDB copy. The core
`DynamoDbConfig.researcherMetricsTable` name stays unused by this slice.

### RunLedger

Run item `pk = RUN#<runId>`, `sk = LEDGER`; one stage item per required store,
`pk = RUN#<runId>`, `sk = STAGE#<S3|NEPTUNE|DYNAMODB|S3_VECTORS>`. Identity payload: run ID,
snapshot, schema, policy, model and prompt revisions, window, plan hash (the checksum of the run
manifest the run publishes) and required stores.

```text
Run:   PLANNED -> LOADING -> VALIDATING -> PUBLISHED (terminal)
       PLANNED -> ABANDONED (terminal)
       LOADING -> FAILED, VALIDATING -> FAILED
       FAILED -> LOADING (recovery), FAILED -> ABANDONED
       VALIDATING -> PUBLISHED also requires every required stage VERIFIED.
Stage: PENDING -> LOADING -> LOADED -> VERIFIED (terminal)
       LOADING -> FAILED, LOADED -> FAILED, FAILED -> LOADING (recovery)
```

An invalid transition is `Rejected` with no store call. A stale one (the run is in neither the
source nor the target state) is `Rejected`. Requesting a state the run is already in is `Unchanged`.

| Operation | Lookup key | Returned fields | Boundedness | Provenance path | Write and replay rule | Owning producer |
|---|---|---|---|---|---|---|
| Create a run | `RUN#<runId>` / `LEDGER`, then `STAGE#<store>` | none | One item plus at most four stage items | Item `runId`, revisions, `planHash` | Create-only; replay `Unchanged`; different identity under one run ID `Rejected`, and no stage item is written | storage loader (`storage-engineer`) |
| Read a run | `RUN#<runId>` / `LEDGER` | identity payload, `state`, `version`, `createdAtMillis`, `updatedAtMillis` | One item | `runId`, revisions, `planHash`, `contentHash` checked | Read only | storage loader |
| Transition a run | `RUN#<runId>` / `LEDGER` | none | One item | `version` increments; `updatedAtMillis` | Compare-and-set on `state` and `version`; replay `Unchanged` | storage loader |
| List stages of a run | `pk = RUN#<runId>`, `sk` prefix `STAGE#` | store, state | At most four items | Stage `runId` and store | Read only | storage loader |
| Transition a stage | `RUN#<runId>` / `STAGE#<store>` | none | One item | `version` increments | Compare-and-set; replay `Unchanged` | the loader of that store (`storage-engineer`) |

<!-- golden: phase7a/golden/dynamodb/run-ledger.item.json -->
```json
{
  "contentHash": {
    "S": "sha256:c13f032be0093df65ee7c6a7b9de280d17b0d277130fd88f7c56eb790af149c6"
  },
  "createdAtMillis": {
    "N": "1767225600000"
  },
  "modelRevision": {
    "NULL": true
  },
  "pk": {
    "S": "RUN#run-31d1b67903273e03efc7ccaecf17c2f7"
  },
  "planHash": {
    "S": "sha256:03fa47b6b68bab564375162034e0ab633a74d0010a047e5b6fd80dea3d03395d"
  },
  "policyRevision": {
    "S": "synthetic-resolution-policy-v1"
  },
  "promptRevision": {
    "NULL": true
  },
  "recordType": {
    "S": "run-ledger-v1"
  },
  "requiredStores": {
    "L": [
      {
        "S": "S3"
      },
      {
        "S": "NEPTUNE"
      },
      {
        "S": "DYNAMODB"
      },
      {
        "S": "S3_VECTORS"
      }
    ]
  },
  "runId": {
    "S": "run-31d1b67903273e03efc7ccaecf17c2f7"
  },
  "schemaRevision": {
    "S": "storage-fixture-v1"
  },
  "sk": {
    "S": "LEDGER"
  },
  "snapshot": {
    "S": "synthetic-phase7a-snapshot-v1"
  },
  "state": {
    "S": "PLANNED"
  },
  "updatedAtMillis": {
    "N": "1767225600000"
  },
  "version": {
    "N": "1"
  },
  "windowEndYear": {
    "N": "2022"
  },
  "windowStartYear": {
    "N": "2020"
  }
}
```

<!-- golden: phase7a/golden/dynamodb/run-ledger-stage.item.json -->
```json
{
  "contentHash": {
    "S": "sha256:776cdde425141ca1502d272229c02f6d2a599bde066a6cebc0c5a283db90edcb"
  },
  "createdAtMillis": {
    "N": "1767225600000"
  },
  "pk": {
    "S": "RUN#run-31d1b67903273e03efc7ccaecf17c2f7"
  },
  "recordType": {
    "S": "run-ledger-stage-v1"
  },
  "runId": {
    "S": "run-31d1b67903273e03efc7ccaecf17c2f7"
  },
  "sk": {
    "S": "STAGE#S3"
  },
  "state": {
    "S": "PENDING"
  },
  "store": {
    "S": "S3"
  },
  "updatedAtMillis": {
    "N": "1767225600000"
  },
  "version": {
    "N": "1"
  }
}
```

### EntityLinkCache

`pk = MENTION#<mentionId>`, `sk = POLICY#<policyVersion>`. The resolution-policy revision is in the
key, so a policy change never reuses a cached decision. The payload follows core `AuthorshipRecord`:
`researcherId` is present exactly when the outcome is `ACCEPTED`, so an unresolved mention is cached
as unresolved and never as an identity. The producing `runId` is stored as provenance but is not part
of the identity payload: a later run under the same policy that reaches the same decision is an
identical replay.

| Operation | Lookup key | Returned fields | Boundedness | Provenance path | Write and replay rule | Owning producer |
|---|---|---|---|---|---|---|
| Put a decision | `MENTION#<mentionId>` / `POLICY#<policyVersion>` | none | One item | `runId`, `policyVersion`, `workId` | Create-only; same decision `Unchanged`; different decision under one policy `Rejected` | entity-resolution decisions (`entity-resolution-engineer`), loaded by `storage-engineer` |
| Get a decision | `MENTION#<mentionId>` / `POLICY#<policyVersion>` | mention, work, policy, outcome, researcher (or null), confidence (or null), run | One item | `runId`, `policyVersion`; `contentHash` checked | Read only | as above |

<!-- golden: phase7a/golden/dynamodb/entity-link-cache.item.json -->
```json
{
  "confidence": {
    "N": "0.97"
  },
  "contentHash": {
    "S": "sha256:ac84fee9f89ad179a5bdd396faadd1b4f52409ddf3f5d15ab4843cf1ecee962e"
  },
  "createdAtMillis": {
    "N": "1767225600000"
  },
  "mentionId": {
    "S": "mnt1:74924b6426e786a3d6a545b9769cdfb4"
  },
  "outcome": {
    "S": "ACCEPTED"
  },
  "pk": {
    "S": "MENTION#mnt1:74924b6426e786a3d6a545b9769cdfb4"
  },
  "policyVersion": {
    "S": "synthetic-resolution-policy-v1"
  },
  "recordType": {
    "S": "entity-link-cache-v1"
  },
  "researcherId": {
    "S": "scr1:67901ca5c3c60e6e2dfe3273c40ed90b"
  },
  "runId": {
    "S": "run-31d1b67903273e03efc7ccaecf17c2f7"
  },
  "sk": {
    "S": "POLICY#synthetic-resolution-policy-v1"
  },
  "workId": {
    "S": "dblp:synthetic/phase7a/work-1"
  }
}
```

An unresolved mention:

<!-- golden: phase7a/golden/dynamodb/entity-link-cache-unresolved.item.json -->
```json
{
  "confidence": {
    "NULL": true
  },
  "contentHash": {
    "S": "sha256:22c44f45ae4a6a39ee5cd2eee21f3c34d33122b19c205db0687fb78edbc246c8"
  },
  "createdAtMillis": {
    "N": "1767225600000"
  },
  "mentionId": {
    "S": "mnt1:128999402cbddd59175f5c32c3ba92f6"
  },
  "outcome": {
    "S": "UNRESOLVED"
  },
  "pk": {
    "S": "MENTION#mnt1:128999402cbddd59175f5c32c3ba92f6"
  },
  "policyVersion": {
    "S": "synthetic-resolution-policy-v1"
  },
  "recordType": {
    "S": "entity-link-cache-v1"
  },
  "researcherId": {
    "NULL": true
  },
  "runId": {
    "S": "run-31d1b67903273e03efc7ccaecf17c2f7"
  },
  "sk": {
    "S": "POLICY#synthetic-resolution-policy-v1"
  },
  "workId": {
    "S": "dblp:synthetic/phase7a/work-2"
  }
}
```

### QuerySession

`pk = QUERY#<queryId>`, `sk = SESSION`. The question text is not stored, only its hash. The
configuration, prompt, model and fusion-policy versions are in the identity payload, so a replay with
other versions is a conflict. `OPEN -> ANSWERED` records the answering bundle by compare-and-set.

Expiry and re-creation: before expiry a create with the same identity is `Unchanged`. After expiry
and before TTL deletion, `get` reports the session absent, so a create must not report success: it
is `Rejected` ("has expired"), and the expired item is kept rather than overwritten, because a query
ID is not reused and its evidence bundles stay under the same `QUERY#<queryId>` partition. After
TTL deletion the key is free and a create is `Created`; preventing query-ID reuse across that
deletion belongs to whoever mints query IDs.

Construction constraint: TTL versus retry window (finding N4, Phase 7B). `create` checks expiry
before it compares hashes, so a lost-acknowledgement retry that reads back its own session after
the expiry instant would report `Rejected`. `QuerySessionStore` therefore refuses, at construction
and with `IllegalArgumentException` like the `ttlSeconds > 0` check, any `ttlSeconds` below
`QuerySessionStore.minimumTtlSeconds(retrier.policy)`. The TTL policy itself is unchanged: the
caller sets `ttlSeconds`, readers treat `expiresAt <= now` as absent, and a create over an expired
item is `Rejected`. The other four tables still have no TTL.

| Quantity | Unit | Source |
|---|---|---|
| `t0` (`createdAtMillis`) | ms, store clock | read once by `create`, before the retry loop |
| `expiresAt` | s | `floorDiv(t0, 1000) + ttlSeconds`, computed once |
| expiry instant | ms | `1000 * expiresAt`, as early as `t0 - 999 + 1000 * ttlSeconds` (floor rounding loses up to 999 ms) |
| latest attempt start | ms | `t0 + maxElapsedMillis`: the Retrier refuses a backoff when `elapsed + delay > maxElapsedMillis` |

Implemented inequality, applied when `maxAttempts >= 2`:

```text
1000 * ttlSeconds >= maxElapsedMillis + 1000
minimumTtlSeconds = ceil((maxElapsedMillis + 1000) / 1000)    (1 when maxAttempts == 1)
```

It is the condition `t0 + maxElapsedMillis < t0 - 999 + 1000 * ttlSeconds` in whole milliseconds.
With `maxAttempts == 1` there is no retry, so no self-write re-read can occur and any positive TTL
is accepted. The backoff sum `backoffBefore(2) + ... + backoffBefore(maxAttempts)` is not used as a
tighter bound: it is a lower bound on the last attempt's start, not an upper bound, because
operation durations add to elapsed time and the policy has no per-attempt timeout. Only the
deadline bounds attempt starts.

Worked example (`maxAttempts` 4, `maxElapsedMillis` 60000): the minimum is 61 s, and 60 s is
refused. At 60 s and `t0 = …999 ms`, the expiry instant is `t0 + 59001 ms`, before the latest
attempt start `t0 + 60000 ms`. At 61 s it is `t0 + 60001 ms`, so a lost acknowledgement retried at
the latest start reads the session as live and resolves `Unchanged`
(`QuerySessionRetryWindowSpec`). For `maxElapsedMillis` 60001 the minimum is 62 s.

Residual the check cannot bound, an ADAPTER-WIRING REQUIREMENT, not solved here: the read-back
happens after the final attempt's `putItem` (and the `getItem` itself), and nothing in
`RetryPolicy` bounds how long those calls take. The margin `1000 * ttlSeconds - 1000 -
maxElapsedMillis` ms (0 ms at the minimum TTL) must cover (a) the time between `create` reading
`t0` and the Retrier's first attempt, (b) any oversleep of the production `Sleeper` past the
requested delay, and (c) the duration of the final attempt's `putItem` and `getItem`. A production
wiring must therefore give each DynamoDB call a per-call timeout and choose `ttlSeconds` so that the
margin exceeds (a) + (b) + the sum of those timeouts, and must pass the store and its Retrier the
same clock (the constructor cannot check this, because the Retrier does not expose its clock).
`QuerySessionRetryWindowSpec` shows a final put of 1 ms past a 0 ms margin ending `Rejected`.
`markAnswered` is not affected: its compare-and-set checks "already done" before expiry.

| Operation | Lookup key | Returned fields | Boundedness | Provenance path | Write and replay rule | Owning producer |
|---|---|---|---|---|---|---|
| Create a session | `QUERY#<queryId>` / `SESSION` | none | One item | `questionHash`, configuration, prompt, model and fusion versions | Create-only; replay `Unchanged`; other versions `Rejected`; over an expired item `Rejected` | runtime (`service-engineer` routes, `rag-engineer` plans), through this adapter |
| Get a session | `QUERY#<queryId>` / `SESSION` | identity payload, `state`, `answerBundleId`, `createdAtMillis`, `expiresAt` | One item; expired items are treated as absent | as above; `contentHash` checked | Read only | as above |
| Mark answered | `QUERY#<queryId>` / `SESSION` | none | One item | `answerBundleId` links to the EvidenceBundle table | Compare-and-set `OPEN -> ANSWERED`; same bundle `Unchanged`; another bundle or expiry `Rejected` | as above |

<!-- golden: phase7a/golden/dynamodb/query-session.item.json -->
```json
{
  "answerBundleId": {
    "NULL": true
  },
  "configVersion": {
    "S": "synthetic-config-v1"
  },
  "contentHash": {
    "S": "sha256:74ec813854ad50fc1c236aa0c7ae092a88009fd755a2ce44e0149ab5a8b9b66f"
  },
  "createdAtMillis": {
    "N": "1767225600000"
  },
  "expiresAt": {
    "N": "1767229200"
  },
  "fusionPolicyVersion": {
    "S": "synthetic-fusion-v1"
  },
  "modelVersion": {
    "S": "synthetic-model-v1"
  },
  "pk": {
    "S": "QUERY#qry-synthetic7a0001"
  },
  "promptVersion": {
    "S": "synthetic-prompt-v1"
  },
  "queryId": {
    "S": "qry-synthetic7a0001"
  },
  "questionHash": {
    "S": "sha256:dcdaac491fdd4a4998c8699f746b5cee9cfbee67ca86d4c798efbce5685eda8c"
  },
  "recordType": {
    "S": "query-session-v1"
  },
  "sk": {
    "S": "SESSION"
  },
  "state": {
    "S": "OPEN"
  }
}
```

### EvidenceBundle

`pk = QUERY#<queryId>`, `sk = BUNDLE#<bundleId>`. The item holds the core `EvidenceBundle` exactly as
`EvidenceBundle.write` produces it (`evidence-bundle-v1`), and `contentHash` is the SHA-256 of that
text. The bundle ID is the core `evb1` ID. The provenance run, policy, model and prompt versions are
copied into attributes for inspection; the record remains authoritative.

| Operation | Lookup key | Returned fields | Boundedness | Provenance path | Write and replay rule | Owning producer |
|---|---|---|---|---|---|---|
| Put a bundle | `QUERY#<queryId>` / `BUNDLE#<bundleId>` | none | One item | Core bundle provenance: run, policy, model, prompt versions | Create-only; identical record `Unchanged`; different record under one bundle ID `Rejected` | evidence assembly (`rag-engineer`), through this adapter |
| Get a bundle | `QUERY#<queryId>` / `BUNDLE#<bundleId>` | the core `EvidenceBundle`, decoded and validated by core | One item | as above; `contentHash` checked | Read only | as above |
| List bundles of a query | `pk = QUERY#<queryId>`, `sk` prefix `BUNDLE#` | bundle IDs | `limit` 1 to 100 | as above | Read only | as above |

<!-- golden: phase7a/golden/dynamodb/evidence-bundle.item.json -->
```json
{
  "bundleId": {
    "S": "evb1:6a0606684f3f80ee3de44fe6e81a0bed"
  },
  "contentHash": {
    "S": "sha256:43b58a0538989c8b05ad3a9207a0cc646aafb8837b5f75ea8fcade3158619935"
  },
  "coreSchemaVersion": {
    "S": "evidence-bundle-v1"
  },
  "createdAtMillis": {
    "N": "1767225600000"
  },
  "modelVersion": {
    "S": "synthetic-model-v1"
  },
  "pk": {
    "S": "QUERY#qry-synthetic7a0001"
  },
  "policyVersion": {
    "S": "synthetic-resolution-policy-v1"
  },
  "promptVersion": {
    "S": "synthetic-prompt-v1"
  },
  "queryId": {
    "S": "qry-synthetic7a0001"
  },
  "record": {
    "S": "{\"schemaVersion\":\"evidence-bundle-v1\",\"bundleId\":\"evb1:6a0606684f3f80ee3de44fe6e81a0bed\",\"queryId\":\"qry-synthetic7a0001\",\"researcherIds\":[\"scr1:366c182663cd8a45d0b0acbba666fbc2\",\"scr1:67901ca5c3c60e6e2dfe3273c40ed90b\"],\"deterministicEvidenceIds\":[\"ev1:6b610c43a5b5f49d5e0197526db44201\"],\"semanticEvidenceIds\":[\"ev1:b228cb38f7fa603177544651a472eb0e\"],\"window\":{\"startYear\":2020,\"endYear\":2022},\"minIdentityConfidence\":null,\"provenance\":{\"schemaVersion\":\"provenance-v1\",\"producer\":\"synthetic-phase7a-fixture\",\"sources\":[{\"sourceType\":\"DBLP\",\"snapshot\":\"synthetic-phase7a-snapshot-v1\",\"recordId\":\"synthetic/phase7a/work-1\"},{\"sourceType\":\"DBLP\",\"snapshot\":\"synthetic-phase7a-snapshot-v1\",\"recordId\":\"synthetic/phase7a/work-2\"}],\"sourcesPointer\":null,\"runId\":\"run-31d1b67903273e03efc7ccaecf17c2f7\",\"policyVersion\":\"synthetic-resolution-policy-v1\",\"modelVersion\":\"synthetic-model-v1\",\"promptVersion\":\"synthetic-prompt-v1\",\"textHash\":null}}"
  },
  "recordType": {
    "S": "evidence-bundle-item-v1"
  },
  "runId": {
    "S": "run-31d1b67903273e03efc7ccaecf17c2f7"
  },
  "sk": {
    "S": "BUNDLE#evb1:6a0606684f3f80ee3de44fe6e81a0bed"
  }
}
```

### ArtifactRegistry

`pk = ARTIFACT#<zone>#<artifactName>` (stable identity), `sk = RUN#<runId>` (one version per run).
Entries are built only from a run opened through its completion pointer, so only published runs are
registered. Each entry pins the object key, its checksum, record count and the manifest key and
checksum.

| Operation | Lookup key | Returned fields | Boundedness | Provenance path | Write and replay rule | Owning producer |
|---|---|---|---|---|---|---|
| Register a published run | `ARTIFACT#<zone>#<name>` / `RUN#<runId>` per artifact | none | One item per manifest artifact | Manifest key and checksum, snapshot, schema and policy revisions | Create-only; replay `Unchanged`; different entry `Rejected` | storage loader (`storage-engineer`) |
| Get one version | `ARTIFACT#<zone>#<name>` / `RUN#<runId>` | key, checksum, byte length, record count, revisions, manifest key and checksum | One item | as above; `contentHash` checked | Read only | as above |
| List versions of an artifact | `pk = ARTIFACT#<zone>#<name>`, `sk` prefix `RUN#` | run IDs | `limit` 1 to 100 | as above | Read only | as above |

<!-- golden: phase7a/golden/dynamodb/artifact-registry.item.json -->
```json
{
  "artifactName": {
    "S": "coauthor-edges/window=2020-2022"
  },
  "byteLength": {
    "N": "1069"
  },
  "contentChecksum": {
    "S": "sha256:31cef161fc41d08113d9818b6d7e6eda8d7684c42503b0d6f95c999ebbbf0745"
  },
  "contentHash": {
    "S": "sha256:ccb467514639ab4038fbc2923d29a6efc960a5bfd5e2c015139419b5c1357b56"
  },
  "createdAtMillis": {
    "N": "1767225600000"
  },
  "manifestChecksum": {
    "S": "sha256:03fa47b6b68bab564375162034e0ab633a74d0010a047e5b6fd80dea3d03395d"
  },
  "manifestRelativeKey": {
    "S": "runs/run=run-31d1b67903273e03efc7ccaecf17c2f7/manifest.json"
  },
  "pk": {
    "S": "ARTIFACT#graph#coauthor-edges/window=2020-2022"
  },
  "policyRevision": {
    "S": "synthetic-resolution-policy-v1"
  },
  "recordCount": {
    "N": "1"
  },
  "recordType": {
    "S": "artifact-registry-v1"
  },
  "relativeKey": {
    "S": "coauthor-edges/window=2020-2022/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/part-00000.jsonl"
  },
  "runId": {
    "S": "run-31d1b67903273e03efc7ccaecf17c2f7"
  },
  "schemaRevision": {
    "S": "storage-fixture-v1"
  },
  "sk": {
    "S": "RUN#run-31d1b67903273e03efc7ccaecf17c2f7"
  },
  "snapshot": {
    "S": "synthetic-phase7a-snapshot-v1"
  },
  "zone": {
    "S": "graph"
  }
}
```

## Neptune Database

Neptune Database, not Neptune Analytics. Format: openCypher CSV (`format: opencypher`) with
user-provided relationship IDs, so loads and the parameterized openCypher templates share one data
model (record 002, D4: a proposal recorded here, not an accepted decision). The local fake models
only the documented loader behaviors listed below; it is not Neptune.

### Load files

One file per node label or relationship type, named `nodes-<Label>.csv` or
`relationships-<TYPE>.csv`, UTF-8, RFC 4180 records ended by CRLF. A field is quoted when it holds
a comma, a quote, CR or LF, and a quote is doubled. A node file's header is `:ID,:LABEL` and then
property columns `name:Type` in unsigned UTF-8 order; a relationship file's header is
`:ID,:START_ID,:END_ID,:TYPE` and then property columns in the same order. Types used: `String`,
`Int`, `Long` (record 003 lists more; any other type is rejected). No field is empty, because how
the loader reads an empty field is not in record 003. Every node carries `nodeId` equal to `:ID`
and every relationship `edgeId` equal to `:ID`, so templates match by property and never rely on
`id(n)`.

Files are staged create-only in the graph zone, and the load source is their prefix:

| Object | Relative key in the graph zone |
|---|---|
| Load file | `neptune-load/csv/schema=<schemaRevision>/run=<runId>/<fileName>` |
| Load manifest | `neptune-load/manifest/schema=<schemaRevision>/run=<runId>/load-manifest.json` |

### Represented model

| Element | `:ID` | Built from | Provenance carried |
|---|---|---|---|
| `Researcher` | core researcher ID | core `CanonicalResearcher` | `runId`, `producerRunId`, `policyVersion`, `snapshot`, `sourceEvidence` (`sev1` of source record IDs) |
| `Work` | core work ID | core `WorkRecord` with a year | `runId`, `producerRunId`, `snapshot`, `source`, `sourceRecordId` |
| `AuthorMention` | core `mnt1` mention ID | core `AuthorshipRecord` and its `AuthorMention` | `runId`, `producerRunId`, `policyVersion`, `sourceEvidence`, `workId`, `position`, `resolution` |
| `DatasetSnapshot` | core `dss1` snapshot ID | load source and snapshot | `source`, `snapshot` |
| `TextChunk` | core `chk1` chunk ID | the semantic document; its text stays in ordinary S3 | `runId`, `textHash`, `textPointer`, window |
| `Venue`, `Institution`, `Topic` | none | pending upstream: nothing is published, nothing is fabricated | none |

`COAUTHORED_WITH` is stored `start -> end` with `start < end` under unsigned UTF-8 and is queried
without direction. Its `:ID` is the core `coauthorEdgeId` (`ce1`: canonical endpoints, window and
policy), and it carries `jointPublicationCount`, `firstCollaborationYear`, `lastCollaborationYear`,
`windowStartYear`, `windowEndYear`, `supportingWorksPointer`, `policyVersion`, `runId`,
`producerRunId` and `sourceEvidence` (the `ce1` ID, as core defines for this class).
`minIdentityConfidence` is optional in core and is not loaded, because a column may not be empty.
Every other relationship ID is the core
`graphEdgeId(edgeClass, from, to, policyVersion, sev1(source record IDs))`. An unresolved mention
(resolution `UNRESOLVED`, `REJECTED` or `CONFLICT`, as defined under "Supplied graph counts") is an
`AuthorMention` node with that `resolution`, its raw name and its work, and has no `RESOLVES_TO`.

Two runs, two properties. `runId` on every element is the LOAD run: the storage run that stages,
loads and publishes the graph, and the run the cross-store publication pointer names; the runtime
gates by it. `producerRunId` is the run that produced the element's core record
(`provenance.runId`, for example a Phase 5 or Phase 6 run), carried on `Researcher`, `Work`,
`AuthorMention`, `AUTHORED`, `RESOLVES_TO` and `COAUTHORED_WITH`. The other elements are not built
from one core record with provenance and carry only `runId` (`DatasetSnapshot` carries neither).

`producerRunId` is OPTIONAL for the validator today (finding N2). The builder always emits it on
the six classes above (`LoadProvenanceSpec`, "every element carries the load run as runId and its
record's run as producerRunId"), but it is in none of `LoadValidation.RequiredNodeProperties`,
`CoauthorProperties` or `RequiredRelationshipProperties`. A file without it passes; when present it
must parse as a core run ID. `LoadValidationSpec`, "N2 current behavior", pins this. Whether it
becomes required wherever a core record is the source is part of pending decision D-2 and is not
decided.

One policy per load. Every element's `policyVersion` is the load's `policyRevision`, and the
relationship IDs are minted with it, so the builder REFUSES a load in which a researcher's or an
authorship's `provenance.policyVersion`, a coauthor edge's `policyVersion`, or a coauthor edge's
`provenance.policyVersion` differs from `policyRevision`, or in which a researcher or authorship
states no policy. A refused load stages nothing. Works and text chunks carry no policy property and
are not checked.

### Edge-class status

| Edge class | Status | Endpoints | Built from | Producer owner |
|---|---|---|---|---|
| `AUTHORED` | fixture-only | Researcher -> Work | core AuthorshipRecord with resolution ACCEPTED | spark-engineer (Phase 6 graph export), entity-resolution-engineer (decisions) |
| `RESOLVES_TO` | fixture-only | AuthorMention -> Researcher | core AuthorshipRecord with resolution ACCEPTED; an unresolved mention has no row | entity-resolution-engineer |
| `COAUTHORED_WITH` | published contract | Researcher -> Researcher, start < end (undirected logical relationship) | core CoauthorEdge and coauthorEdgeId; supporting-work set through supportingWorksPointer (storage-supporting-works-v1, a storage-local proposal) | spark-engineer |
| `PUBLISHED_IN` | pending upstream | Work -> Venue | nothing: no venue records are published and fixture works carry no venueId | spark-engineer |
| `AFFILIATED_WITH` | pending upstream | Researcher -> Institution | nothing: no affiliation records are published | spark-engineer |
| `HAS_TOPIC` | pending upstream | Work -> Topic | nothing: no topic assignments are published | spark-engineer |
| `DERIVED_FROM` | fixture-only | Work -> DatasetSnapshot; TextChunk -> the entity it renders | core WorkRecord source and snapshot; the semantic document's entity | spark-engineer (works), rag-engineer (chunks) |
| `SUPPORTED_BY` | fixture-only | TextChunk -> Work | the semantic document's supporting works | rag-engineer |

Status meanings: **published contract**: rows follow a published core contract and ID formula;
**fixture-only**: rows are built from fixture records through core records and IDs, but the endpoint
semantics or the producer export are storage-local proposals that no upstream owner has accepted;
**pending upstream**: no accepted upstream data exists, so no row is written.

### Validation of the serialized files

`LoadValidation` parses the bytes back and rejects: malformed CSV (encoding, quoting, CRLF, width,
empty field), unknown or misplaced system columns, unused property types, a label or type in more
than one file, a pending class, missing required properties, a node ID outside its label's core
grammar, `nodeId` or `edgeId` different from `:ID`, duplicate node or relationship IDs, missing
endpoints, endpoint labels the class does not allow, self-pairs, a relationship ID that is not the
core formula, a non-canonical `COAUTHORED_WITH` order or an ID that is not the core `coauthorEdgeId`,
a window other than the load window, years outside the window or `first > last`, a weight that
differs from the complete supporting-work set, unknown supporting works or works not `AUTHORED` by
both endpoints, first or last years that differ from the supporting works, a
`supportingWorksPointer` that is not an artifact pointer, a mention `resolution` that is not a core
match outcome, a `RESOLVES_TO` from a mention that is not `ACCEPTED`, a `runId` or `producerRunId`
that is not a core run ID (a missing `producerRunId` is accepted; see N2 above), a `runId` other than the load run or a `policyVersion` other than the
load's policy revision (the loader always passes the load identity), and supplied counts
(`storage-supplied-graph-counts-v1`) that differ from the rows. An invalid load stages nothing.

Limit: validation checks that `supportingWorksPointer` is present and well formed, NOT that it
resolves. The supporting-work sets it checks come from the load input (`GraphLoadInput`), keyed by
edge ID. Resolution of the pointer through a published S3 run, tied to the edge's producer run, is
checked by `S3RunReader.resolveSupportingWorks` at evidence time and by the replay experiment.

### Load manifest

`storage-neptune-load-manifest-v1`, pretty canonical JSON, create-only. It pins every file by
checksum, byte length and row count, the run, snapshot, schema and policy revisions, the window, the
loader parameters and the status of every edge class. The fixture's manifest:

<!-- golden: phase7a/golden/neptune/load-manifest.json -->
```json
{
  "edgeClassStatus": [
    {
      "edgeClass": "AUTHORED",
      "rows": 5,
      "status": "fixture-only"
    },
    {
      "edgeClass": "RESOLVES_TO",
      "rows": 5,
      "status": "fixture-only"
    },
    {
      "edgeClass": "COAUTHORED_WITH",
      "rows": 1,
      "status": "published contract"
    },
    {
      "edgeClass": "PUBLISHED_IN",
      "rows": 0,
      "status": "pending upstream"
    },
    {
      "edgeClass": "AFFILIATED_WITH",
      "rows": 0,
      "status": "pending upstream"
    },
    {
      "edgeClass": "HAS_TOPIC",
      "rows": 0,
      "status": "pending upstream"
    },
    {
      "edgeClass": "DERIVED_FROM",
      "rows": 4,
      "status": "fixture-only"
    },
    {
      "edgeClass": "SUPPORTED_BY",
      "rows": 2,
      "status": "fixture-only"
    }
  ],
  "files": [
    {
      "byteLength": 1955,
      "class": "AuthorMention",
      "contentChecksum": "sha256:1f8f33da02af3d298abba0a33d532ea94712a91f3455a6ea669f0e4d2f0f854f",
      "fileName": "nodes-AuthorMention.csv",
      "kind": "nodes",
      "relativeKey": "neptune-load/csv/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/nodes-AuthorMention.csv",
      "rowCount": 6
    },
    {
      "byteLength": 184,
      "class": "DatasetSnapshot",
      "contentChecksum": "sha256:e199172550653d75a2c78d37a9b97b0fbb6d972418cb6bcac149f2aa673ac9c2",
      "fileName": "nodes-DatasetSnapshot.csv",
      "kind": "nodes",
      "relativeKey": "neptune-load/csv/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/nodes-DatasetSnapshot.csv",
      "rowCount": 1
    },
    {
      "byteLength": 1064,
      "class": "Researcher",
      "contentChecksum": "sha256:c59897e7e84c5964d980b96e4b7212356b4abc2204b620b9c7b61d97332da816",
      "fileName": "nodes-Researcher.csv",
      "kind": "nodes",
      "relativeKey": "neptune-load/csv/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/nodes-Researcher.csv",
      "rowCount": 3
    },
    {
      "byteLength": 490,
      "class": "TextChunk",
      "contentChecksum": "sha256:59227df9e517d1bbac51edbe105a17979a14d3a60195f21fade73941f08cc0ad",
      "fileName": "nodes-TextChunk.csv",
      "kind": "nodes",
      "relativeKey": "neptune-load/csv/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/nodes-TextChunk.csv",
      "rowCount": 1
    },
    {
      "byteLength": 808,
      "class": "Work",
      "contentChecksum": "sha256:17fc161d6687ba5bac04346f78f54ec7beb0cc401d20b972a192968f7e420dec",
      "fileName": "nodes-Work.csv",
      "kind": "nodes",
      "relativeKey": "neptune-load/csv/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/nodes-Work.csv",
      "rowCount": 3
    },
    {
      "byteLength": 1825,
      "class": "AUTHORED",
      "contentChecksum": "sha256:f207f2566bb786de658dd6680ae94763e4b6cab98c6081c744092205eec9238d",
      "fileName": "relationships-AUTHORED.csv",
      "kind": "relationships",
      "relativeKey": "neptune-load/csv/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/relationships-AUTHORED.csv",
      "rowCount": 5
    },
    {
      "byteLength": 672,
      "class": "COAUTHORED_WITH",
      "contentChecksum": "sha256:a4a7f1f75e69db414e57578e5b6cedd53207c0b5bb6e57f3e307fd3f2bc4893c",
      "fileName": "relationships-COAUTHORED_WITH.csv",
      "kind": "relationships",
      "relativeKey": "neptune-load/csv/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/relationships-COAUTHORED_WITH.csv",
      "rowCount": 1
    },
    {
      "byteLength": 1155,
      "class": "DERIVED_FROM",
      "contentChecksum": "sha256:e5d1ad1fb62e45dd93ab551656a8f129e8b31455643f962cf0204e55a3f44dff",
      "fileName": "relationships-DERIVED_FROM.csv",
      "kind": "relationships",
      "relativeKey": "neptune-load/csv/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/relationships-DERIVED_FROM.csv",
      "rowCount": 4
    },
    {
      "byteLength": 1814,
      "class": "RESOLVES_TO",
      "contentChecksum": "sha256:90ceabcd80907d0f7385c863f091f79c99bbc36b2c4da40489dd586383402e50",
      "fileName": "relationships-RESOLVES_TO.csv",
      "kind": "relationships",
      "relativeKey": "neptune-load/csv/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/relationships-RESOLVES_TO.csv",
      "rowCount": 5
    },
    {
      "byteLength": 623,
      "class": "SUPPORTED_BY",
      "contentChecksum": "sha256:1d7cb3c35f8300c5d8289872b2e3425648abbeef79dafd495d19a4440f3acf05",
      "fileName": "relationships-SUPPORTED_BY.csv",
      "kind": "relationships",
      "relativeKey": "neptune-load/csv/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7/relationships-SUPPORTED_BY.csv",
      "rowCount": 2
    }
  ],
  "loaderParameters": {
    "failOnError": true,
    "format": "opencypher",
    "mode": "RESUME",
    "updateSingleCardinalityProperties": false,
    "userProvidedEdgeIds": true
  },
  "nodeCount": 14,
  "policyRevision": "synthetic-resolution-policy-v1",
  "relationshipCount": 17,
  "runId": "run-31d1b67903273e03efc7ccaecf17c2f7",
  "schemaRevision": "storage-fixture-v1",
  "schemaVersion": "storage-neptune-load-manifest-v1",
  "snapshot": "synthetic-phase7a-snapshot-v1",
  "sourcePrefix": "neptune-load/csv/schema=storage-fixture-v1/run=run-31d1b67903273e03efc7ccaecf17c2f7",
  "window": {
    "endYear": 2022,
    "startYear": 2020
  }
}
```

### Loader parameters, replay and recovery

| Parameter | Value | Record 003 basis |
|---|---|---|
| `format` | `opencypher` | openCypher CSV load format |
| `mode` | `RESUME` | RESUME "avoids reloading files that were successfully loaded in a previous job" |
| `failOnError` | `TRUE` | default TRUE; "Data loaded up to that point persists" |
| `updateSingleCardinalityProperties` | `FALSE` | default FALSE: an existing element is not updated and a new value is an error |
| `userProvidedEdgeIds` | `true` | without explicit relationship IDs the loader cannot detect duplicates or resume a corrected file |

| Case | Behavior |
|---|---|
| Identical replay | Staged files and manifest are `Unchanged` (412 with equal bytes); the RESUME job skips every file a previous job loaded; files count `Unchanged`. |
| Interrupted load | Elements inserted before the interruption persist. A fresh loader restages nothing new, and its RESUME job skips the files already loaded and reloads the rest; rows already present with identical content are no-ops (assumption below). |
| Lost acknowledgement of a started job | The job ran; the retry submits RESUME, which skips every loaded file. `created` is a lower bound, as in S1. |
| Transient job failure | Retried under the policy; the resubmitted RESUME job loads only what is left. |
| Retryable failure reading a returned job's status | The same job ID is re-read under the same retry budget; no second job is submitted. If the budget ends first, the files are `Failed` with a retryable failure naming the job ID (Phase 7B). |
| Conflicting content under an existing ID | An error, never an update: the job fails, files count `Rejected`, and the stored element keeps its values. Every element carries `runId`, so a later run over the same IDs is a conflict, not a silent update; reloading a changed graph needs a rebuild or an explicit update policy, which is a human decision (see `HANDOFFS.md`). |
| Different bytes under the same run's staging key | Staging is `Rejected` and no job starts. |

`counts` for Neptune counts load files: created = files a job of this call loaded, unchanged = files
skipped as already loaded, rejected = files blocked by a permanent error, failed = files left
unloaded at the retry bound, retried = job resubmissions (`jobAttempts - 1`). The report also
gives `jobAttempts` = `startLoad` calls and, since Phase 7B, `statusRereads` = attempts that
re-read the status of a job ID already held instead of submitting a job. Both draw on one retry
budget, so `jobAttempts + statusRereads` is the attempt count, at most `maxAttempts`. The meaning
of `retried` and `jobAttempts` is unchanged: before Phase 7B every attempt called `startLoad`, so
the two definitions coincided. After a successful job the loader reads
every node and relationship back by ID and compares it with its parsed row. The manifest's
`rowCount` per file is the number of PARSED data rows, so a quoted field holding CR or LF does not
inflate it; `nodeCount` and `relationshipCount` are their sums.

Port contract on job status (`NeptuneLoaderPort.jobStatus`): it returns a job only in a terminal
state (`Completed` or `Failed`), and `None` only when no such job exists; there is no in-progress
state. The loader resubmits a RESUME job after a missing job (`None`) or a terminal retryable
`Failed`. After a retryable failure of `jobStatus` itself it re-reads the same job ID within its one
retry budget; when the budget ends it reports the load `Failed` (retryable), and a later load call
would submit a new RESUME job. An adapter for the real, asynchronous loader must therefore itself
poll the job, under a bounded number of polls with the injected `Clock` and `Sleeper`, and report a
job still running at its bound as a non-retryable failure naming the job ID, never as `None` or a
retryable failure: a resubmission while the first job runs is not modelled. The in-memory fake runs
each job to completion inside `startLoad`.

Job recovery under this port (finding N3, Phase 7B). Covered by `NeptuneLoaderSpec` with the fake
or a test-local port: a completed job ends the load (clean load, identical repeat); a lost
acknowledgement of a completed job is followed by a RESUME that skips every file; a transient job
failure is followed by a RESUME that loads only the rest, and no file is loaded by both jobs; a
permanent job failure stops the load with one job; and a job reported unfinished at the adapter's
poll bound (`PERMANENT_VALIDATION` naming the job ID) stops the load after exactly one `startLoad`.
CURRENT BEHAVIOR (changed in Phase 7B, order S2): (1) after a lost `startLoad` acknowledgement the
loader has no job ID and submits a new RESUME job (unchanged); (2) after a `None` status, or a
terminal `Failed` with a retryable failure, it submits a new RESUME job (unchanged); (3) after a
retryable failure of `jobStatus(jobId)` for a job ID that `startLoad` returned, it keeps that ID and
re-reads its status in the next attempt instead of submitting another job, within the same single
retry budget (no nested retry); a terminal retryable `Failed` or `None` then releases the ID. Before
S2, case (3) submitted a new RESUME job. Tests: "N3: one transient status failure, then Completed",
"N3: status failures until the budget ends", "N3: a job reported absent (None) is resubmitted; a
retryable status failure is re-read", and "N3: a status failure, then a terminal retryable Failed
job, releases the ID and resubmits". The port has no operation to find an existing job, and there
is no in-progress `JobState`, by design. These fake results are not evidence of Neptune's behavior.

AWS VERIFICATION REQUIREMENT (NOT RUN): a separately approved, bounded AWS suite must show what
Neptune does when a RESUME job is submitted for the same source while an earlier job for that
source is still running: whether it is refused, queued or run concurrently; whether any file is
loaded twice or concurrently; and whether the final graph and the loader's record of loaded files
equal those of a single job. It applies to cases (1) and (2) above and to a later load call after
case (3) ends `Failed`. Until then, that resubmission is safe only under the unverified
assumption that a concurrent or queued RESUME job cannot load a file twice. Looking up an existing
job before resubmitting would change the port contract; it is a proposal awaiting an owner
decision, not implemented.

The fake (`InMemoryNeptune`) models only: `opencypher`, RESUME skipping, `failOnError` TRUE,
no-update-by-default and explicit relationship IDs. ASSUMPTIONS it adds, to be checked by a future
AWS suite: a row identical to the stored element is a no-op; a label or endpoint difference on an
existing ID is an error; a relationship with a missing endpoint node is an error; files load in key
order (node files first); RESUME with no earlier job loads every file. It refuses AUTO,
`failOnError` FALSE, `updateSingleCardinalityProperties` TRUE and `userProvidedEdgeIds` false, and
does not model queueing, `dependencies`, `parallelism` or `LOAD_DATA_DEADLOCK`, Region checks or
any service limit.

### Load files of the fixture

<!-- golden-crlf: phase7a/golden/neptune/nodes-AuthorMention.csv -->
```text
:ID,:LABEL,nodeId:String,policyVersion:String,position:Int,producerRunId:String,rawName:String,resolution:String,runId:String,sourceEvidence:String,workId:String
mnt1:128999402cbddd59175f5c32c3ba92f6,AuthorMention,mnt1:128999402cbddd59175f5c32c3ba92f6,synthetic-resolution-policy-v1,2,run-31d1b67903273e03efc7ccaecf17c2f7,Synthetic Unresolved Gamma,UNRESOLVED,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:9ef1ecc8e5d6139d9e1a44feec2dbf2a,dblp:synthetic/phase7a/work-2
mnt1:24d203b3ea9112e64b630a8159595562,AuthorMention,mnt1:24d203b3ea9112e64b630a8159595562,synthetic-resolution-policy-v1,1,run-31d1b67903273e03efc7ccaecf17c2f7,Synthetic Author Beta,ACCEPTED,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:a237c3adc9bb15d8fd8ed22a54d78a7f,dblp:synthetic/phase7a/work-1
mnt1:57cab4315587faaf2a743dc01487dab3,AuthorMention,mnt1:57cab4315587faaf2a743dc01487dab3,synthetic-resolution-policy-v1,0,run-31d1b67903273e03efc7ccaecf17c2f7,Synthetic Author Beta,ACCEPTED,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:9ef1ecc8e5d6139d9e1a44feec2dbf2a,dblp:synthetic/phase7a/work-2
mnt1:6741a32bc2eccb0375f774a2c2027655,AuthorMention,mnt1:6741a32bc2eccb0375f774a2c2027655,synthetic-resolution-policy-v1,0,run-31d1b67903273e03efc7ccaecf17c2f7,Synthetic Author Delta,ACCEPTED,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:6f258fc0523a004ffb1379c6982c767a,dblp:synthetic/phase7a/work-3
mnt1:6e0ea8f62f71b01f36aa04b25b6b7e9f,AuthorMention,mnt1:6e0ea8f62f71b01f36aa04b25b6b7e9f,synthetic-resolution-policy-v1,1,run-31d1b67903273e03efc7ccaecf17c2f7,Synthetic Author Alpha,ACCEPTED,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:9ef1ecc8e5d6139d9e1a44feec2dbf2a,dblp:synthetic/phase7a/work-2
mnt1:74924b6426e786a3d6a545b9769cdfb4,AuthorMention,mnt1:74924b6426e786a3d6a545b9769cdfb4,synthetic-resolution-policy-v1,0,run-31d1b67903273e03efc7ccaecf17c2f7,Synthetic Author Alpha,ACCEPTED,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:a237c3adc9bb15d8fd8ed22a54d78a7f,dblp:synthetic/phase7a/work-1
```

<!-- golden-crlf: phase7a/golden/neptune/nodes-DatasetSnapshot.csv -->
```text
:ID,:LABEL,nodeId:String,snapshot:String,source:String
dss1:572db3eb009421b1b02cbc2763a6ec1e,DatasetSnapshot,dss1:572db3eb009421b1b02cbc2763a6ec1e,synthetic-phase7a-snapshot-v1,DBLP
```

<!-- golden-crlf: phase7a/golden/neptune/nodes-Researcher.csv -->
```text
:ID,:LABEL,displayName:String,identityBasis:String,nodeId:String,policyVersion:String,producerRunId:String,runId:String,snapshot:String,sourceEvidence:String
scr1:33a617e9cd6948d53c7735674ec49f6b,Researcher,Synthetic Author Delta,SOURCE_AUTHOR_KEY,scr1:33a617e9cd6948d53c7735674ec49f6b,synthetic-resolution-policy-v1,run-31d1b67903273e03efc7ccaecf17c2f7,run-31d1b67903273e03efc7ccaecf17c2f7,synthetic-phase7a-snapshot-v1,sev1:00e3e98baa15223b46505beb874f99dd
scr1:366c182663cd8a45d0b0acbba666fbc2,Researcher,Synthetic Author Beta,SOURCE_AUTHOR_KEY,scr1:366c182663cd8a45d0b0acbba666fbc2,synthetic-resolution-policy-v1,run-31d1b67903273e03efc7ccaecf17c2f7,run-31d1b67903273e03efc7ccaecf17c2f7,synthetic-phase7a-snapshot-v1,sev1:add8d935a96d68c9c1b30daa9be70aa8
scr1:67901ca5c3c60e6e2dfe3273c40ed90b,Researcher,Synthetic Author Alpha,SOURCE_AUTHOR_KEY,scr1:67901ca5c3c60e6e2dfe3273c40ed90b,synthetic-resolution-policy-v1,run-31d1b67903273e03efc7ccaecf17c2f7,run-31d1b67903273e03efc7ccaecf17c2f7,synthetic-phase7a-snapshot-v1,sev1:f542ddec3b455cff10fdff5ab8e6cedb
```

<!-- golden-crlf: phase7a/golden/neptune/nodes-TextChunk.csv -->
```text
:ID,:LABEL,documentType:String,entityId:String,nodeId:String,runId:String,textHash:String,textPointer:String,windowEndYear:Int,windowStartYear:Int
chk1:3770b60135fcf7e11dfa9ab8b84b40c5,TextChunk,researcher-profile,scr1:67901ca5c3c60e6e2dfe3273c40ed90b,chk1:3770b60135fcf7e11dfa9ab8b84b40c5,run-31d1b67903273e03efc7ccaecf17c2f7,sha256:7a203f744fed737746a9f3ccf95912a7dbacc8843196ba21e034f66f4fda56f4,scholarchain-artifact://semantic-context/semantic-documents/researcher-profile,2022,2020
```

<!-- golden-crlf: phase7a/golden/neptune/nodes-Work.csv -->
```text
:ID,:LABEL,nodeId:String,producerRunId:String,runId:String,snapshot:String,source:String,sourceRecordId:String,title:String,year:Int
dblp:synthetic/phase7a/work-1,Work,dblp:synthetic/phase7a/work-1,run-31d1b67903273e03efc7ccaecf17c2f7,run-31d1b67903273e03efc7ccaecf17c2f7,synthetic-phase7a-snapshot-v1,DBLP,synthetic/phase7a/work-1,Synthetic Work One,2020
dblp:synthetic/phase7a/work-2,Work,dblp:synthetic/phase7a/work-2,run-31d1b67903273e03efc7ccaecf17c2f7,run-31d1b67903273e03efc7ccaecf17c2f7,synthetic-phase7a-snapshot-v1,DBLP,synthetic/phase7a/work-2,Synthetic Work Two,2021
dblp:synthetic/phase7a/work-3,Work,dblp:synthetic/phase7a/work-3,run-31d1b67903273e03efc7ccaecf17c2f7,run-31d1b67903273e03efc7ccaecf17c2f7,synthetic-phase7a-snapshot-v1,DBLP,synthetic/phase7a/work-3,Synthetic Work Three,2022
```

<!-- golden-crlf: phase7a/golden/neptune/relationships-AUTHORED.csv -->
```text
:ID,:START_ID,:END_ID,:TYPE,edgeId:String,mentionId:String,policyVersion:String,position:Int,producerRunId:String,runId:String,sourceEvidence:String
ge1:06636ebed4531bf6cd78be79a5021e25,scr1:67901ca5c3c60e6e2dfe3273c40ed90b,dblp:synthetic/phase7a/work-1,AUTHORED,ge1:06636ebed4531bf6cd78be79a5021e25,mnt1:74924b6426e786a3d6a545b9769cdfb4,synthetic-resolution-policy-v1,0,run-31d1b67903273e03efc7ccaecf17c2f7,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:a237c3adc9bb15d8fd8ed22a54d78a7f
ge1:17f3df26ad3f75b63180eb43e7bec82c,scr1:366c182663cd8a45d0b0acbba666fbc2,dblp:synthetic/phase7a/work-2,AUTHORED,ge1:17f3df26ad3f75b63180eb43e7bec82c,mnt1:57cab4315587faaf2a743dc01487dab3,synthetic-resolution-policy-v1,0,run-31d1b67903273e03efc7ccaecf17c2f7,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:9ef1ecc8e5d6139d9e1a44feec2dbf2a
ge1:3b474940a7ace6d8370905d01937451f,scr1:366c182663cd8a45d0b0acbba666fbc2,dblp:synthetic/phase7a/work-1,AUTHORED,ge1:3b474940a7ace6d8370905d01937451f,mnt1:24d203b3ea9112e64b630a8159595562,synthetic-resolution-policy-v1,1,run-31d1b67903273e03efc7ccaecf17c2f7,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:a237c3adc9bb15d8fd8ed22a54d78a7f
ge1:6610ff9b33925fdb0ee2f783f3866c9c,scr1:67901ca5c3c60e6e2dfe3273c40ed90b,dblp:synthetic/phase7a/work-2,AUTHORED,ge1:6610ff9b33925fdb0ee2f783f3866c9c,mnt1:6e0ea8f62f71b01f36aa04b25b6b7e9f,synthetic-resolution-policy-v1,1,run-31d1b67903273e03efc7ccaecf17c2f7,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:9ef1ecc8e5d6139d9e1a44feec2dbf2a
ge1:7725ebaac2507be30f156cbc9488acde,scr1:33a617e9cd6948d53c7735674ec49f6b,dblp:synthetic/phase7a/work-3,AUTHORED,ge1:7725ebaac2507be30f156cbc9488acde,mnt1:6741a32bc2eccb0375f774a2c2027655,synthetic-resolution-policy-v1,0,run-31d1b67903273e03efc7ccaecf17c2f7,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:6f258fc0523a004ffb1379c6982c767a
```

<!-- golden-crlf: phase7a/golden/neptune/relationships-COAUTHORED_WITH.csv -->
```text
:ID,:START_ID,:END_ID,:TYPE,edgeId:String,firstCollaborationYear:Int,jointPublicationCount:Long,lastCollaborationYear:Int,policyVersion:String,producerRunId:String,runId:String,sourceEvidence:String,supportingWorksPointer:String,windowEndYear:Int,windowStartYear:Int
ce1:cdc84036044b18077117c4c948c8bec1,scr1:366c182663cd8a45d0b0acbba666fbc2,scr1:67901ca5c3c60e6e2dfe3273c40ed90b,COAUTHORED_WITH,ce1:cdc84036044b18077117c4c948c8bec1,2020,2,2021,synthetic-resolution-policy-v1,run-31d1b67903273e03efc7ccaecf17c2f7,run-31d1b67903273e03efc7ccaecf17c2f7,ce1:cdc84036044b18077117c4c948c8bec1,scholarchain-artifact://graph/coauthor-supporting-works/window=2020-2022,2022,2020
```

<!-- golden-crlf: phase7a/golden/neptune/relationships-DERIVED_FROM.csv -->
```text
:ID,:START_ID,:END_ID,:TYPE,edgeId:String,policyVersion:String,runId:String,sourceEvidence:String
ge1:2bf4545aa6c2a7d9bb88f3e89a44a9fa,dblp:synthetic/phase7a/work-3,dss1:572db3eb009421b1b02cbc2763a6ec1e,DERIVED_FROM,ge1:2bf4545aa6c2a7d9bb88f3e89a44a9fa,synthetic-resolution-policy-v1,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:6f258fc0523a004ffb1379c6982c767a
ge1:7be496bc87d060c41971986d359ea07f,dblp:synthetic/phase7a/work-1,dss1:572db3eb009421b1b02cbc2763a6ec1e,DERIVED_FROM,ge1:7be496bc87d060c41971986d359ea07f,synthetic-resolution-policy-v1,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:a237c3adc9bb15d8fd8ed22a54d78a7f
ge1:b63aa09d050db6ebd4040c6eba528ffc,chk1:3770b60135fcf7e11dfa9ab8b84b40c5,scr1:67901ca5c3c60e6e2dfe3273c40ed90b,DERIVED_FROM,ge1:b63aa09d050db6ebd4040c6eba528ffc,synthetic-resolution-policy-v1,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:755c1a69d0e6e42b66232b9cce892e6e
ge1:fa921eb6e82aa9e3b54b5d124efa5595,dblp:synthetic/phase7a/work-2,dss1:572db3eb009421b1b02cbc2763a6ec1e,DERIVED_FROM,ge1:fa921eb6e82aa9e3b54b5d124efa5595,synthetic-resolution-policy-v1,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:9ef1ecc8e5d6139d9e1a44feec2dbf2a
```

<!-- golden-crlf: phase7a/golden/neptune/relationships-RESOLVES_TO.csv -->
```text
:ID,:START_ID,:END_ID,:TYPE,edgeId:String,policyVersion:String,producerRunId:String,runId:String,sourceEvidence:String,workId:String
ge1:44379eb95a861607a18d7b7cac0b84c2,mnt1:6741a32bc2eccb0375f774a2c2027655,scr1:33a617e9cd6948d53c7735674ec49f6b,RESOLVES_TO,ge1:44379eb95a861607a18d7b7cac0b84c2,synthetic-resolution-policy-v1,run-31d1b67903273e03efc7ccaecf17c2f7,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:6f258fc0523a004ffb1379c6982c767a,dblp:synthetic/phase7a/work-3
ge1:47160d04307723c4b2a6bafff505fd53,mnt1:6e0ea8f62f71b01f36aa04b25b6b7e9f,scr1:67901ca5c3c60e6e2dfe3273c40ed90b,RESOLVES_TO,ge1:47160d04307723c4b2a6bafff505fd53,synthetic-resolution-policy-v1,run-31d1b67903273e03efc7ccaecf17c2f7,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:9ef1ecc8e5d6139d9e1a44feec2dbf2a,dblp:synthetic/phase7a/work-2
ge1:a002e074ddc38b1a4c96d3fed7acccd2,mnt1:57cab4315587faaf2a743dc01487dab3,scr1:366c182663cd8a45d0b0acbba666fbc2,RESOLVES_TO,ge1:a002e074ddc38b1a4c96d3fed7acccd2,synthetic-resolution-policy-v1,run-31d1b67903273e03efc7ccaecf17c2f7,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:9ef1ecc8e5d6139d9e1a44feec2dbf2a,dblp:synthetic/phase7a/work-2
ge1:b5fbac0a426c1676c8bb09184d1990f1,mnt1:74924b6426e786a3d6a545b9769cdfb4,scr1:67901ca5c3c60e6e2dfe3273c40ed90b,RESOLVES_TO,ge1:b5fbac0a426c1676c8bb09184d1990f1,synthetic-resolution-policy-v1,run-31d1b67903273e03efc7ccaecf17c2f7,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:a237c3adc9bb15d8fd8ed22a54d78a7f,dblp:synthetic/phase7a/work-1
ge1:c8084e955d3f745b5a98ddf0506dcda5,mnt1:24d203b3ea9112e64b630a8159595562,scr1:366c182663cd8a45d0b0acbba666fbc2,RESOLVES_TO,ge1:c8084e955d3f745b5a98ddf0506dcda5,synthetic-resolution-policy-v1,run-31d1b67903273e03efc7ccaecf17c2f7,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:a237c3adc9bb15d8fd8ed22a54d78a7f,dblp:synthetic/phase7a/work-1
```

<!-- golden-crlf: phase7a/golden/neptune/relationships-SUPPORTED_BY.csv -->
```text
:ID,:START_ID,:END_ID,:TYPE,edgeId:String,policyVersion:String,runId:String,sourceEvidence:String
ge1:236223364468bf883ebb98eb148856ae,chk1:3770b60135fcf7e11dfa9ab8b84b40c5,dblp:synthetic/phase7a/work-2,SUPPORTED_BY,ge1:236223364468bf883ebb98eb148856ae,synthetic-resolution-policy-v1,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:9ef1ecc8e5d6139d9e1a44feec2dbf2a
ge1:bf38a657d80ae92c6412094e4f0eb9a5,chk1:3770b60135fcf7e11dfa9ab8b84b40c5,dblp:synthetic/phase7a/work-1,SUPPORTED_BY,ge1:bf38a657d80ae92c6412094e4f0eb9a5,synthetic-resolution-policy-v1,run-31d1b67903273e03efc7ccaecf17c2f7,sev1:a237c3adc9bb15d8fd8ed22a54d78a7f
```

### Query templates

Every template reads only: no `MERGE`, `SET`, `CREATE`, `DELETE`, `DETACH`, `REMOVE`, `LOAD`,
`CALL` or `FOREACH` (checked by `QueryTemplatesSpec`). Values go in the separate `parameters` JSON
field (record 003). Labels, relationship types and property keys are fixed text. A row limit and a
path depth are not assumed to be parameterizable, so they are range-checked integers rendered into
the text, never caller text. Binding rejects unknown, missing and ill-typed parameters, IDs outside
the core grammar, years outside 1000 to 9999, inverted year ranges, a path from a researcher to
itself, and bounds outside their range. The bounds (`limit` 1 to 100, `maxDepth` 1 to 3) are
storage-local values, not service limits. openCypher feature support on the target engine version
(variable-length patterns, `all()`, list comprehensions, OPTIONAL MATCH) is not in record 003; a
future AWS profile suite must run every template.

Run visibility: the graph holds every LOADED run, published or not, and no template filters by run.
Every template therefore returns the `runId` (the load run) of what each row derives from:
`collaborators-in-window` and `coauthor-edge-evidence` the edge's, `collaboration-path` each edge's
as `edgeRunIds`, `work-mentions` the mention's, `researcher-works` the `AUTHORED` relationship's. A
runtime caller must drop every row whose run is not published (`PublishedRuns`, implemented by
`CrossStorePublisher.isPublished(runId)`); see "Cross-store publication rule".

| Template | Parameters | Bounds | Result bound |
|---|---|---|---|
| `collaborators-in-window` | `researcherId`, `windowStartYear`, `windowEndYear` | `limit` 1 to 100 | at most limit rows |
| `coauthor-edge-evidence` | `edgeId` | none | at most 1 row |
| `collaboration-path` | `fromResearcherId`, `toResearcherId`, `windowStartYear`, `windowEndYear` | `maxDepth` 1 to 3, `limit` 1 to 100 | at most limit paths of at most maxDepth hops |
| `work-mentions` | `workId` | `limit` 1 to 100 | at most limit rows |
| `researcher-works` | `researcherId`, `fromYear`, `toYear` | `limit` 1 to 100 | at most limit rows |

Example bindings:

<!-- golden: phase7a/golden/neptune/query-examples.json -->
```json
[
  {
    "parameters": {
      "researcherId": "scr1:366c182663cd8a45d0b0acbba666fbc2",
      "windowEndYear": 2022,
      "windowStartYear": 2020
    },
    "query": "MATCH (a:Researcher {nodeId: $researcherId})-[c:COAUTHORED_WITH]-(b:Researcher)\nWHERE c.windowStartYear = $windowStartYear AND c.windowEndYear = $windowEndYear\nRETURN b.nodeId AS collaboratorId, c.edgeId AS edgeId,\n  c.jointPublicationCount AS jointPublicationCount,\n  c.firstCollaborationYear AS firstCollaborationYear,\n  c.lastCollaborationYear AS lastCollaborationYear,\n  c.supportingWorksPointer AS supportingWorksPointer, c.runId AS runId\nORDER BY jointPublicationCount DESC, collaboratorId ASC\nLIMIT 25",
    "template": "collaborators-in-window"
  },
  {
    "parameters": {
      "edgeId": "ce1:cdc84036044b18077117c4c948c8bec1"
    },
    "query": "MATCH (a:Researcher)-[c:COAUTHORED_WITH {edgeId: $edgeId}]->(b:Researcher)\nRETURN c.edgeId AS edgeId, a.nodeId AS researcherA, b.nodeId AS researcherB,\n  c.windowStartYear AS windowStartYear, c.windowEndYear AS windowEndYear,\n  c.jointPublicationCount AS jointPublicationCount,\n  c.firstCollaborationYear AS firstCollaborationYear,\n  c.lastCollaborationYear AS lastCollaborationYear,\n  c.supportingWorksPointer AS supportingWorksPointer,\n  c.policyVersion AS policyVersion, c.runId AS runId\nLIMIT 1",
    "template": "coauthor-edge-evidence"
  },
  {
    "parameters": {
      "fromResearcherId": "scr1:366c182663cd8a45d0b0acbba666fbc2",
      "toResearcherId": "scr1:67901ca5c3c60e6e2dfe3273c40ed90b",
      "windowEndYear": 2022,
      "windowStartYear": 2020
    },
    "query": "MATCH p = (a:Researcher {nodeId: $fromResearcherId})-[:COAUTHORED_WITH*1..3]-(b:Researcher {nodeId: $toResearcherId})\nWHERE all(r IN relationships(p) WHERE r.windowStartYear = $windowStartYear AND r.windowEndYear = $windowEndYear)\nRETURN [n IN nodes(p) | n.nodeId] AS researcherIds,\n  [r IN relationships(p) | r.edgeId] AS edgeIds,\n  [r IN relationships(p) | r.runId] AS edgeRunIds, length(p) AS hops\nORDER BY hops ASC\nLIMIT 10",
    "template": "collaboration-path"
  },
  {
    "parameters": {
      "workId": "dblp:synthetic/phase7a/work-2"
    },
    "query": "MATCH (m:AuthorMention {workId: $workId})\nOPTIONAL MATCH (m)-[:RESOLVES_TO]->(r:Researcher)\nRETURN m.nodeId AS mentionId, m.position AS position, m.resolution AS resolution,\n  r.nodeId AS researcherId, m.runId AS runId\nORDER BY position ASC\nLIMIT 10",
    "template": "work-mentions"
  },
  {
    "parameters": {
      "fromYear": 2020,
      "researcherId": "scr1:366c182663cd8a45d0b0acbba666fbc2",
      "toYear": 2022
    },
    "query": "MATCH (r:Researcher {nodeId: $researcherId})-[a:AUTHORED]->(w:Work)\nWHERE w.year >= $fromYear AND w.year <= $toYear\nRETURN w.nodeId AS workId, w.year AS year, w.title AS title, a.runId AS runId\nORDER BY year ASC, workId ASC\nLIMIT 50",
    "template": "researcher-works"
  }
]
```

### Loader write access and runtime read access

Not implemented here: `infra-engineer` owns IAM in Terraform. The future split, from record 003:

| Identity | Data-plane actions | Why |
|---|---|---|
| Loader | `neptune-db:StartLoaderJob`, `neptune-db:GetLoaderJobStatus`, and `neptune-db:ReadDataViaQuery` for the read-back verification | Bulk load and verify; no query-time writes |
| Runtime services | `neptune-db:ReadDataViaQuery` only | A query needs every action it might perform; `MERGE` needs Read and Write and `SET` needs Read, Write and Delete, so a read-only runtime cannot run either |

IAM-authenticated clusters need SigV4-signed requests (record 003); IAM policy changes take up to
10 minutes to apply. No credential, endpoint or role is named in this module.

### Access patterns

| Operation | Lookup key | Returned fields | Boundedness | Provenance path | Write and replay rule | Owning producer |
|---|---|---|---|---|---|---|
| Load a run's graph | graph zone `neptune-load/csv/schema=<rev>/run=<runId>/` | job state, per-file result | One job over the files of one run; at most 1000 keys listed (storage-local) | Load manifest pins files, run and revisions | Files and manifest create-only; RESUME; no update of existing IDs; read-back verification | storage loader (`storage-engineer`) over Phase 6 exports (`spark-engineer`) |
| Collaborators in a window | `collaborators-in-window`: `researcherId`, window | collaborator, `edgeId`, weight, first and last year, `supportingWorksPointer`, `runId` | `limit` 1 to 100 | Edge `runId`, `policyVersion`, `supportingWorksPointer` | Read only, `ReadDataViaQuery`; rows gated by published `runId` | `spark-engineer` (graph), loaded by `storage-engineer` |
| Edge evidence | `coauthor-edge-evidence`: `edgeId` (`ce1`) | endpoints, window, weight, years, pointer, policy, run | One row | `supportingWorksPointer` resolves through the published S3 run of the edge's producer run to the complete supporting-work set | Read only; row gated by published `runId` | as above |
| Bounded collaboration path | `collaboration-path`: two researchers, window | researcher IDs, edge IDs, edge run IDs, hops | `maxDepth` 1 to 3, `limit` 1 to 100 | Each edge ID leads to its evidence | Read only; a path is kept only when every edge run is published | as above |
| Mentions of a work | `work-mentions`: `workId` | mention, position, resolution, researcher only through `RESOLVES_TO`, `runId` | `limit` 1 to 100 | Mention `runId`, `producerRunId`, `policyVersion`, `sourceEvidence` | Read only; rows gated by published `runId` | `entity-resolution-engineer` (decisions), loaded by `storage-engineer` |
| Works of a researcher | `researcher-works`: `researcherId`, year range | work, year, title, `runId` | `limit` 1 to 100 | Work `source`, `sourceRecordId`, `runId`, `producerRunId` | Read only; rows gated by published `runId` | `hadoop-engineer` (works), `spark-engineer` (graph) |
| Element by ID | `nodeId` or `edgeId` property | the element | One element | Element properties | Read only (loader verification) | storage loader |

## S3 Vectors

Ports, a fake and a loader for the five required indexes. No index is provisioned and no embedding
is generated; tests use synthetic vectors that prove storage behavior only.

### Indexes

| Logical index | Document type | Subject IDs in the key | Required references | Optional references |
|---|---|---|---|---|
| `researcher-profile-v1` | `researcher-profile` | researcher | `researcherId` | `topicId`, `institutionId` |
| `collaboration-community-v1` | `collaboration-community` | community | `communityId` | `topicId` |
| `paper-abstract-v1` | `paper-abstract` | work | `workId` | `year`, `venueId`, `topicId` |
| `collaboration-path-v1` | `collaboration-path` | start and end researcher | `startResearcherId`, `endResearcherId`, `pathLength`, `edgeIds` | none |
| `topic-institution-summary-v1` | `topic-institution-summary` | topic or institution | `topicId` or `institutionId` | the other one |

Per index the caller supplies (`IndexParameters`): dimension (1 to 4096), distance (`cosine` or
`euclidean`), `float32`, the embedding model and configuration revision pinned to the index, and the
declared index mode. Index names come from the published core `VectorIndexes`; core has no
dimension, distance or model fields, so those stay storage-local until domain-engineer extends the
shared contract. The non-filterable keys, declared at creation and identical for all five indexes,
are `chunkId`, `embeddingConfigRevision`, `embeddingModel`, `metadataSchema`, `runId`, `textHash`,
`textS3Uri` (7 of the documented 10). Tests use dimension 8, `cosine` (one test index `euclidean`)
and the synthetic pin `synthetic-embedding-model-v1` / `synthetic-embedding-config-v1`.

### Record-003 limits enforced

| Limit | Value | Enforced in |
|---|---|---|
| Dimension | 1 to 4,096, equal to the index dimension | index definition, every vector and query |
| Data type | `float32`; higher precision converted | values converted to float32 before checks |
| Values | no NaN or Infinity; for `cosine` no all-zero vector (checked after conversion, so values that underflow to zero are refused) | every vector and query |
| Key | 1 to 1,024 characters, unique per index | every vector; two in one load are rejected |
| Metadata keys per vector | at most 50 | every vector |
| Filterable metadata | at most 2 KB | every vector |
| Total metadata | at most 40 KB | every vector |
| Non-filterable keys per index | at most 10, names at most 63 characters | index definition |
| Index name | 3 to 63 characters | index definition |
| Vectors per PutVectors | 1 to 500 | write batches |
| Keys per GetVectors | at most 100 | read-before-write |
| Request payload | at most 20 MiB | write batches, under the estimate below |
| Top K | 1 to 10,000 | queries |
| Filter constraints | at most 100 (the ENHANCED limit; applied to CLASSIC as a storage-local bound) | filter parser |

ASSUMPTIONS, not in record 003: KB is 1024 bytes and MiB 1024 * 1024 bytes; metadata bytes are
the UTF-8 bytes of each key plus the UTF-8 bytes of a string value, 8 bytes per number, 1 per boolean
and the sum of a list's strings; a request costs its keys, 4 bytes per float and its metadata.

### Keys, metadata and text

The vector key is the stable logical document key
`<documentType>|<subject ID>[|<subject ID>]|<startYear>-<endYear>|<ordinal>` with the fixed subject
arity of the index; subject IDs are core IDs or tokens without `|`, so the key is injective. The
content-addressed core `chunkId`, which hashes the text, is metadata. Reasons: one logical document
maps to one key, so replays and lost acknowledgements resolve by key; a changed text under the same
key surfaces as a conflict rather than leaving a stale near-duplicate that queries would return beside
the fresh one; and `chunkId` still pins exactly which text the vector embeds.

Metadata (`storage-vector-metadata-v1`, a Phase 8 proposal) is compact: `documentType`,
`sourceDataset`, `windowStartYear`, `windowEndYear` and the index's references are filterable; the
seven non-filterable keys above carry identity, provenance and the text pointer; `runId` is the
load (publication) run of the vector. Authoritative text is in ordinary S3 at `textS3Uri`, the
run-independent, content-addressed object at relative key
`semantic-text/<documentType>/sha256=<hex>.txt` in the semantic-context zone, written create-only
BEFORE its vector; the full URI is `s3://<bucket>/<zone prefix>/semantic-text/...` with the bucket
and prefix the caller's `ZoneMap` gives that zone (the golden record below uses the fixture's
`zone-semantic-context` prefix). `textHash` equals that object's checksum, so a reader fetches the
text and checks it.

### Filters

Accepted (record 003): `$eq` and `$ne` on string, number or boolean; `$gt`, `$gte`, `$lt`, `$lte` on
number; `$in` and `$nin` with a non-empty array of primitives; `$exists` with a boolean; `$and` and
`$or` with a non-empty array of filters; an implicit value means `$eq`. `$startsWith` on a string is
accepted only when the index is DECLARED `ENHANCED`: indexes in vector buckets created on or after
2026-09-30 are ENHANCED, older buckets have CLASSIC indexes where a filtered query may return fewer
than top K, and the future bucket's mode is unknown (record 002, D7). Storage-local restrictions,
stricter than the service: one key per filter object (combine with `$and`), one operator per
operator object, only filterable keys of the contract with a matching type, only `$exists` on a list
field, nesting depth at most 8, no null. The fake filters after top K on CLASSIC and before top K on
ENHANCED, and treats an absent key as matching `$ne` and `$nin` (assumption).

### Write path, replay and model changes

1. Validate every document and build its record; invalid documents and every document of a key that
   appears twice are `Rejected` before any call.
2. Read the index binding v2 (WO-7C-4, "Provisioned release targets" below): semantic-context
   `vector-index-bindings/v2/bucket=<bucket>/index=<indexName>/binding.json` must exist, parse
   strictly and agree with the spec (definition, embedding model and configuration revision,
   metadata schema, declared mode, logical index, bucket and index), and with the expected binding
   when the caller passes one. Anything else `Rejects` the whole load. The loader never writes a
   binding.
3. Read the index (`getIndex`): it must already exist with the same definition. The loader never
   calls `createIndex`; a missing index `Rejects` the whole load, with no fallback to creation.
4. Write each text object create-only, then read before write (GetVectors, at most 100 keys): an
   identical stored record is `Unchanged`; a record of another model or configuration is `Rejected`
   as a model mismatch; any other difference is `Rejected` as a conflict. Because PutVectors
   overwrites an existing key completely, nothing is ever put over a stored key.
5. Put the rest in batches of at most 500. After an unknown outcome or a transient failure the next
   attempt reads the batch again: a record now stored identically is `Unchanged` (this load's own
   write; a PutVectors failure is treated as partially applied and unknown, record 003), an absent
   one is put again.

An embedding model or configuration change never mixes vectors in one index: the binding conflicts
and the loader refuses. The migration path is a rebuild into a new, separately provisioned index
version (for example `researcher-profile-v2`) with its own binding, which `VectorLoaderSpec`
exercises; retiring the old index is a destructive action that needs human approval.

The golden binding below is the LEGACY v1 rendering (`storage-vector-index-binding-v1`, still
produced by `VectorLoader.bindingBytes` for the standalone guard's default mode). Since WO-7C-4 the
loader neither writes nor accepts it on the release path.

### Golden examples

The binding of `researcher-profile-v1` and the stored record of the fixture's profile document:

<!-- golden: phase7a/golden/vectors/index-binding.researcher-profile-v1.json -->
```json
{
  "dataType": "float32",
  "declaredMode": "CLASSIC",
  "dimension": 8,
  "distanceMetric": "cosine",
  "embeddingConfigRevision": "synthetic-embedding-config-v1",
  "embeddingModel": "synthetic-embedding-model-v1",
  "indexName": "researcher-profile-v1",
  "logicalIndex": "researcher-profile-v1",
  "metadataSchema": "storage-vector-metadata-v1",
  "nonFilterableMetadataKeys": [
    "chunkId",
    "embeddingConfigRevision",
    "embeddingModel",
    "metadataSchema",
    "runId",
    "textHash",
    "textS3Uri"
  ],
  "schemaVersion": "storage-vector-index-binding-v1"
}
```

<!-- golden: phase7a/golden/vectors/vector-record.researcher-profile-v1.json -->
```json
{
  "data": [
    0.25,
    0.625,
    0.625,
    0.5,
    0.25,
    -0.75,
    -0.875,
    -0.625
  ],
  "indexName": "researcher-profile-v1",
  "key": "researcher-profile|scr1:67901ca5c3c60e6e2dfe3273c40ed90b|2020-2022|0",
  "metadata": {
    "chunkId": "chk1:3770b60135fcf7e11dfa9ab8b84b40c5",
    "documentType": "researcher-profile",
    "embeddingConfigRevision": "synthetic-embedding-config-v1",
    "embeddingModel": "synthetic-embedding-model-v1",
    "metadataSchema": "storage-vector-metadata-v1",
    "researcherId": "scr1:67901ca5c3c60e6e2dfe3273c40ed90b",
    "runId": "run-31d1b67903273e03efc7ccaecf17c2f7",
    "sourceDataset": "DBLP",
    "textHash": "sha256:7a203f744fed737746a9f3ccf95912a7dbacc8843196ba21e034f66f4fda56f4",
    "textS3Uri": "s3://local-fixture-bucket/zone-semantic-context/semantic-text/researcher-profile/sha256=7a203f744fed737746a9f3ccf95912a7dbacc8843196ba21e034f66f4fda56f4.txt",
    "windowEndYear": 2022,
    "windowStartYear": 2020
  }
}
```

### Access patterns

| Operation | Lookup key | Returned fields | Boundedness | Provenance path | Write and replay rule | Owning producer |
|---|---|---|---|---|---|---|
| Check a provisioned index | semantic-context `vector-index-bindings/v2/bucket=<bucket>/index=<name>/binding.json`, then GetIndex | the binding v2, the index definition | One binding read and one index read | Binding pins release, generation, model fingerprint, model, configuration and schema | Read only (WO-7C-4): absent, invalid or different binding or index `Rejected`; never created here; provisioning belongs to P12, binding publication to P13/P14 | storage loader (`storage-engineer`) |
| Store documents | text object `semantic-text/<documentType>/sha256=<hex>.txt`, then the vector key | none | At most 500 vectors per put, 100 keys per read | `runId`, `chunkId`, `textHash`, `textS3Uri`, `embeddingModel`, `embeddingConfigRevision` | Text first; read before write; identical `Unchanged`; conflict or model mismatch `Rejected`; never overwritten | `storage-engineer` stores; `rag-engineer` renders, chunks and versions the model |
| Query an index | index, query vector, filter | key, distance, metadata | topK 1 to 10,000; at most 100 filter constraints | Metadata leads to the text and its run | Read only. Runtime callers use `publishedQuery`, which drops every match whose `runId` is not published; because `runId` is non-filterable this runs after top K, so fewer than K matches can return | runtime retrieval (`rag-engineer`) through this adapter |
| Get vectors by key | index, keys | key, data, metadata | At most 100 keys | as above | Read only | storage loader |
| Resolve a vector's text | `textS3Uri` | the authoritative text | One object | `textHash` checked against the object | Read only | `storage-engineer` |

The fake (`InMemoryVectorStore`) models the record-003 behaviors above. ASSUMPTIONS: a request with
any invalid vector is rejected whole; two vectors with one key in a request are rejected; reads see
earlier writes (record 003 lists read-after-write consistency as unverified). Not modelled:
throughput limits, KMS, pagination, deletes.

## Load locks

`LoadLocks` (`scholarchain.storage.dynamodb`, WO-7C-1, R8-2) holds one lock per load resource so
two runs cannot write the same graph target or vector index at once. Since WO-7C-3 it is wired
into the production entry point `GuardedRunCoordinator.execute` ("Guarded run" below). The
serial-loading operating rule, with at most one live invocation per run, stays in force.

Resources: `LoadResource.GraphTarget(id)` and `LoadResource.VectorIndex(bucket, indexName)`. Every
component must match the storage-local grammar `load-lock-component-v1`: 1 to 63 characters, the
first a lowercase ASCII letter or digit, the rest lowercase letters, digits, `.`, `_` or `-`. An
invalid component, an empty or duplicate resource list, or an invalid token is rejected before any
store call.

Key, one item per resource in the RunLedger table: `pk = LOCK#<kind>#<components joined by #>`,
`sk = HOLDER`, with `kind` `GRAPH_TARGET` (the id) or `VECTOR_INDEX` (bucket, then index name).
The encoding is injective: no component contains `#`, the kind tokens differ, and each kind has a
fixed number of components, so splitting the key on `#` gives the resource back
(`LoadLockKeys.resourceOf`). `VectorIndex("a.b", "c")` and `VectorIndex("a", "b.c")` therefore get
different keys, and a graph target never shares a key with an index. `LOCK#` is distinct from the
ledger's `RUN#`.

Item: `recordType = load-lock-v1`, `resourceKind`, `graphTargetId` or `bucket` and `indexName`,
`contentHash` over `{resourceKind, components}` only, `holder` (`FREE` or an attempt token) and
`holderRun` (the holding run ID, NULL when FREE). Every read checks record type, key, kind,
components and hash against the request. An item that fails a check, a held item without a valid
`holderRun`, or a FREE item with one is refused and never treated as free.

Attempt tokens (`load-lock-attempt-token-v1`): 1 to 128 characters, the first an ASCII letter or
digit, the rest letters, digits, `.`, `_`, `:` or `-`, and never `FREE`. Every new attempt must use
a token never used before; the lock cannot check this (L1).

`acquire(runId, token, resources)` works in canonical order (partition key, unsigned UTF-8). For
each resource it creates the FREE item if no item exists, then classifies the lock. It tracks its
own writes in its own bounded retry loop, because `compareAndSet`'s `Unchanged` cannot tell this
invocation's write after a lost acknowledgement from a lock held on entry. It keeps one "write that
may be in effect" state (none, FREE-to-token, or adoption from a previous token). Only an
`UNKNOWN_OUTCOME` reply sets it (an `Applied` reply decides the classification at once).
`ConditionFailed`, any other failure, and every read that shows FREE or another holder clear it.

| Observed | Classification | Write | Rolled back by this invocation |
|---|---|---|---|
| `FREE` | `NewlyAcquired` when the compare-and-set (`holder == FREE`, hash) applies, or when a later read shows `holder == token` while that compare-and-set's last reply was `UNKNOWN_OUTCOME`. After a `ConditionFailed` reply, a read of `holder == token` is `HeldOnEntry` instead | `holder = token`, `holderRun = run` | Yes, if acquisition stops |
| `FREE`, outcome still unknown at the retry bound | `Uncertain` | as above | Yes, if acquisition stops (it always does) |
| `holder == token`, `holderRun == run`, with no write of this invocation that may be in effect | `HeldOnEntry` | None | Never |
| `holderRun == run`, another token | `Adopted(previous)`: compare-and-set on `holder == previous`, `holderRun == run`, hash | `holder = token` | Never |
| Adoption outcome still unknown at the bound | `AdoptionUncertain` | as above | Never |
| `holderRun` is another run | `Refused`, naming that run | None | Not applicable |
| Unreadable item, identity mismatch, missing `holderRun` | `Refused` | None | Not applicable |
| Store failures until the bound, with no write of this invocation that may be in effect | `Failed` | None | Not applicable |

Acquisition stops at the first resource that is not `NewlyAcquired`, `HeldOnEntry` or `Adopted`;
later resources are `NotAttempted` and never read or written. Before returning, it rolls back, in
reverse order, only the `NewlyAcquired` and `Uncertain` resources, each by a compare-and-set on
`holder == token` and `holderRun == run` that sets `holder = FREE` and `holderRun = NULL`. The
result is `RolledBack` (applied, or a read shows FREE), `NotHeld` (another holder, left untouched)
or `RetainedUncertain` (not confirmed). A rollback is conditioned on this invocation's token, and
a lock is classified `NewlyAcquired` or `Uncertain` only when this invocation's own FREE-to-token
write applied or may have applied. So, as long as no other invocation runs concurrently with the
same token (L1), a rollback cannot free another attempt's lock: an attempt that adopted it holds a
different token, and a concurrent same-token holder seen after a `ConditionFailed` reply is
`HeldOnEntry` and is not rolled back. A lost acknowledgement never counts as success; only an
applied write or a confirming read does. `AcquireResult` lists every resource with its classification and rollback, and names the resources
the run still holds (`heldByRun`) or may hold (`possiblyHeldByRun`).

`release(runId, resources)` reads the run through `RunLedgerStore.read` first and refuses, with no
lock write, unless the run is `PUBLISHED` or `ABANDONED`: an absent run, `PLANNED`, `LOADING`,
`VALIDATING` and `FAILED` are refused, so `FAILED` keeps its locks. Both releasable states are
terminal, so the read cannot go stale before the lock write. Per resource: held by this run, a
compare-and-set on the observed token and `holderRun == run` sets it FREE (`Released`, from an
applied reply or a FREE read after this call's `UNKNOWN_OUTCOME` reply); already FREE, including
FREE after a `ConditionFailed` reply because another call freed it, is `AlreadyFree`; no item is
`NoLockItem`; another run's lock is `Refused` and untouched.

Supported recovery for a retained or uncertain lock of run R: (1) R calls `acquire` again, with
the same token (`HeldOnEntry`) or a new one (`Adopted`); or (2) R moves to `ABANDONED`
(`PLANNED -> ABANDONED` or `FAILED -> ABANDONED`), then calls `release`. There is no lease or
expiry.

| Operation | Lookup key | Returned fields | Boundedness | Provenance path | Write and replay rule | Owning producer |
|---|---|---|---|---|---|---|
| Acquire locks | `LOCK#<kind>#<components>` / `HOLDER`, one per resource | classification and rollback per resource | One item per requested resource; each step under the retry bound | `holderRun` names the run, `holder` the attempt | Create-only FREE item; compare-and-set on `holder`, `holderRun`, `contentHash`; same-token replay writes nothing | storage loader (`storage-engineer`) |
| Release locks | `RUN#<runId>` / `LEDGER`, then each lock item | outcome per resource | One ledger read plus one item per resource | ledger state checked first | Only in `PUBLISHED` or `ABANDONED`; compare-and-set to FREE; replay `AlreadyFree` | storage loader |

Open decisions (record 001 §4.7), not settled by this slice:

- L1: attempt-token uniqueness and generation belong to the loader wiring. Residual same-token
  ambiguity, which the current primitives cannot remove: suppose two invocations run concurrently
  with one token. One sends a FREE-to-token compare-and-set whose reply is `UNKNOWN_OUTCOME` and
  which did not apply, and its reads then fail until the bound. It is `Uncertain`, and its rollback
  (conditioned on that shared token) can free a lock the other invocation acquired. To exclude
  this, a token must be unique per running invocation, not merely per attempt. Reusing a token
  after the earlier invocation has returned (recovery path 1) is unaffected.
- L2: wiring must create the ledger entry before acquiring locks, or recovery path 2 is unavailable.
- L3: adoption lets concurrent attempts of one run share protection; refusing a second live attempt
  needs a liveness signal that does not exist.
- L4: no lease or expiry; a crashed run holds its locks until recovery path 1 or 2.

## Pre-write collision guard

`PreWriteGuard` (`scholarchain.storage.replay`, WO-7C-2; record 028 D-3 Option A item 4; R8-1) is a
standalone, read-only check of one complete graph-and-vector plan before the run's first write.
Since WO-7C-3 the production entry point `GuardedRunCoordinator.execute` ("Guarded run" below)
builds the plan from the stages that execute and runs the guard under the load locks.
`PreWriteGuardSpec` also shows the ordering with a local driver (guard first; only on `Passed`, one
recording write step that runs the real per-store loaders). Loads stay serialized: the guard is
check-then-act and sound only while one run loads a graph and index set at a time.

Input: `PreWritePlan(loadRun, graph: Option[NeptuneLoadInput], vectors: Vector[VectorPlanPart])`,
one `VectorPlanPart(spec, documents)` per bound physical index. The guard checks only what the plan
names, so the caller must pass every write the run will make: the whole `NeptuneLoadInput` (every
graph file is built from it) and every bound physical index with all of its documents.
`graph = None` is the caller's declaration that the run writes no graph; the guard then reads no
graph element. An empty plan (`graph = None` and no vector parts) returns `Passed` after zero reads.
The production orchestration must therefore build the plan from the complete set of stage inputs,
never from a subset; `execute` does so from its `GraphStage` and `VectorStage`. Ports: `GraphReadPort`,
`VectorStorePort`, `ObjectStorePort`, the `ZoneMap` and the vector bucket. The guard calls only
`node`, `relationship`, `getIndex`, `getVectors` and `get`; it never calls a mutator.

`check(plan)` returns a `PreWriteOutcome`:

| Outcome | When |
|---|---|
| `InvalidPlan(problems)` | The plan fails the existing build or validation, or a guard plan rule. No read is made. |
| `Passed(reads)` | Every read succeeded and nothing was refused. Only this releases the write step. |
| `Refused(findings, reads)` | Every read succeeded and at least one check refused. |
| `ReadFailed(failures, refusals, reads)` | At least one read returned `Left`. Refusals found by other reads are reported too. |

Each `GuardFinding` has a `FindingKind`: `FOREIGN_OWNERSHIP`, `MISSING_OWNERSHIP`,
`MALFORMED_OWNERSHIP`, `SAME_RUN_CONTENT_DIFFERS`, `RUN_LESS_CONTENT_DIFFERS`,
`UNKNOWN_CLASSIFICATION`, `INDEX_DEFINITION_INCOMPATIBLE`, `BINDING_CONFLICT`,
`MODEL_REVISION_MISMATCH`, `VECTOR_CONFLICT`, `UNEXPECTED_RECORD` or `READ_FAILURE`. `GuardReads`
counts the calls per operation.

Plan rules, before any read: the graph part is built and validated as `NeptuneGraphLoader.prepare`
does (`LoadFileBuilder.build`, `LoadValidation.validate` with the load identity, then parsing), and
its run must be the load run. Every planned row must be classified, run-owned rows must carry the
load run as string `runId`, and run-less rows must carry no `runId`. Each vector part's spec must be
valid; every document is built by `VectorLoader.record` and must name the load run; keys must be
unique in a part; and no index may be bound by two parts.

Classification list (`GuardClassification`); anything else is unknown and refused, in the plan or
in a stored element:

| Class | Ownership |
|---|---|
| `Researcher`, `Work`, `AuthorMention`, `TextChunk` | run-owned |
| `DatasetSnapshot` | run-less (the only one) |
| `AUTHORED`, `RESOLVES_TO`, `COAUTHORED_WITH`, `DERIVED_FROM`, `SUPPORTED_BY` | run-owned |
| `Venue`, `Institution`, `Topic`, `PUBLISHED_IN`, `AFFILIATED_WITH`, `HAS_TOPIC` | not listed (pending upstream): refused |

Graph rules, for every planned node and then every planned relationship ID:

- An absent element clears the check.
- A stored label or type that is not classified is refused.
- Run-owned: the stored `runId` must be a string core run ID equal to the load run. Otherwise it is
  foreign, missing or malformed, and refused. With the load run, the existing `verify` rule applies:
  label or type, endpoints and properties must equal the planned row, or it is refused.
- Run-less (`DatasetSnapshot`): the stored label and complete property map must equal the planned
  row; an extra property, including `runId`, is refused.

Vector rules (R8-1), per part in plan order:

1. `getIndex` first. `Right(None)` is an absent index: no `getVectors` for it, and the check
   continues with the rest of the plan. Every `Left` (any failure class) is a read failure, never
   absence.
2. An existing index must equal `spec.definition`, or it is refused, with no `createIndex` and no
   `getVectors`.
3. The binding object (`vector-index-bindings/index=<name>/binding.json`) is read with `get`.
   Reading it is needed: the definition does not pin the embedding model, configuration, metadata
   schema or declared mode, and the loader writes the binding create-only, so a different stored
   binding would refuse the vector load after earlier stages had written. Absent is fine; different
   bytes are `BINDING_CONFLICT`; a `Left` is a read failure. It is read even when the index is
   absent, because a binding can outlive a failed index creation.
4. Every planned key is read with `getVectors`, in plan order, at most `VectorLimits.MaxGetVectors`
   (100) keys per call. A failed batch is a read failure. A returned key that was not asked for is
   refused.
5. Each stored record: a `runId` of another run, missing, or not a string run ID is refused; another
   embedding model or configuration revision is refused (the model-change rejection, as
   `VectorLoader.classify`); with the load run and model, a different content hash is refused as a
   conflict, and an identical record passes (replay).

Order and completeness: graph nodes, graph relationships, then vector parts. The guard collects
every reason and does not stop at the first refusal or read failure, so every planned ID and key
is read unless its index is absent, incompatible, or its `getIndex` failed. It does not retry: a
caller may run it again. Limits: LOCAL FIXTURE RESULTS over fakes; the real service's missing-index
and failure responses are unverified (AWS RESULTS: NOT RUN); the guard covers Neptune and S3 Vectors
only, not ordinary S3 staging or DynamoDB.

| Operation | Lookup key | Returned fields | Boundedness | Provenance path | Write and replay rule | Owning producer |
|---|---|---|---|---|---|---|
| Pre-write check | every planned node and relationship ID; per index, its name, binding key and planned vector keys | outcome, findings, read counts | One read per planned element, one `getIndex` and one binding `get` per index, `ceil(keys / 100)` `getVectors` calls per existing index | stored `runId`, embedding model and configuration revision | Read only; refuses foreign, missing or malformed ownership, changed content, unknown classes, incompatible definitions or bindings, model changes and every read failure | storage loader (`storage-engineer`), through `GuardedRunCoordinator.execute` |

## Guarded run

`GuardedRunCoordinator.execute(entry, stages, attemptToken)` (`scholarchain.storage.replay`,
WO-7C-3) is the production whole-run entry point for fresh loads and resumes. The whole-run
dispatch `CrossStorePublisher.publish` is `private[storage]` and is called only by `execute`. The
run gate `isPublished` stays public, on the publisher and on the coordinator. Call path, as
implemented since WO-7C-4:
1. `execute(entry, stages, attemptToken, releaseId)`.
2. Validation, with no store call.
3. `RunLedgerStore.create`, then `read`.
4. By ledger state:
   - `PLANNED`: `pinBindings` (reads every target binding), then `run-targets-v2` create-only.
   - `LOADING`, `FAILED`: `checkRecorded`, which reads and compares the recorded v2 target set.
5. For `PLANNED`, `LOADING` and `FAILED`:
   1. `LoadLocks.acquire` over the recorded set.
   2. `PreWriteGuard.checkProvisioned`, the strict guard.
   3. `verifiedStagesPresent`: `verifyPresent` on the VERIFIED stages.
   4. `CrossStorePublisher.publish`, which calls `StageLoader.loadAndVerify` per non-VERIFIED store,
      then `verifyPresent` on every stage before `LOADING` → `VALIDATING` and again before
      `VALIDATING` → `PUBLISHED`, then writes the pointer.
   5. `LoadLocks.release` after a ledger read confirms `PUBLISHED`.
6. `VALIDATING`: `checkRecorded`, then `LoadLocks.acquire`, then `publish`, which dispatches no stage
   and runs `verifyPresent` on every stage before `VALIDATING` → `PUBLISHED`, then the pointer; then
   `LoadLocks.release`.
7. `PUBLISHED`: `completePointer`, then release over the recorded set.
8. `ABANDONED`: release over the recorded set.

Limits of the boundary (R5-2). It closes only the whole-run publish path. Single-stage writes stay
public and unguarded: `GraphStage.loadAndVerify`, `VectorStage.loadAndVerify`,
`NeptuneGraphLoader.load` and `VectorLoader.load` can be called from any module that depends on
storage, and they write Neptune or S3 Vectors with no lock and no guard. `private[storage]` is a
Scala package qualifier, so it is also open to any compilation unit that declares a package under
`scholarchain.storage`, including one in a module that depends on storage. Production loads must use
`GuardedRunCoordinator.execute`; that is a usage rule, not something the compiler enforces.
Narrowing the stage write surface is left to a later work order.

WO-7C-4 changed the call to `execute(entry, stages, attemptToken, releaseId)`. It also added the
binding pins, the strict guard and the presence checks in the call path above. "Provisioned release
targets" below describes them.

The coordinator is built from the ports the guard reads: a `GraphTargetPorts` (a
`LoadResource.GraphTarget` ID bound to the bulk-loader and graph-read ports of that target), the
vector port, the object port, the zone map and the vector bucket.

Graph-target identity (R5-3). The graph-target ID is supplied by the caller that composes the
`GraphTargetPorts`; storage neither derives it from the endpoint configuration nor checks it against
the physical graph. Mapping each ID to exactly one physical graph, and each physical graph to exactly
one ID, is a configuration obligation of that composing caller. If two IDs name one physical graph,
their runs take disjoint `GRAPH_TARGET` locks, so two runs can load that graph at once and the guard,
which is check-then-act, no longer protects them. The binding that `execute` does check is by
reference identity within one coordinator: a `GraphStage` must hold the same `GraphTargetPorts`
instance as the coordinator, and a `VectorStage` the same vector port, object port and zone map
instances and an equal bucket name.

Stages (`PlannedStageLoader`, which declares a `GuardInput`):

| Store | Required stage | Declaration |
|---|---|---|
| NEPTUNE | the production `GraphStage(ports, objects, zones, retrier, input)` | `Graph(input, target)`; it loads exactly `input` through `ports` |
| S3_VECTORS | the production `VectorStage(vectors, objects, zones, bucket, retrier, releaseId, parts, declarations)` | `Vectors(bucket, parts)`, plus per index a `BindingDeclaration` (WO-7C-4); it loads exactly `parts` into `bucket` through the consume-only loader, then reads every vector back (hash and text) |
| S3, DYNAMODB | any `PlannedStageLoader` | `NotGraphOrVector(reason)`, with a non-empty reason; the guard does not check its content, but its writes, including S3 staging, follow the guard |

`execute` rejects the run before any store call (`Rejected`, zero writes) when:
- the attempt token breaks `load-lock-attempt-token-v1`, or the ledger entry is invalid;
- the stages do not cover the required stores exactly once;
- a NEPTUNE stage is not a `GraphStage`, or an S3_VECTORS stage is not a `VectorStage`;
- another stage declares a graph or vector input, or gives no reason;
- the graph stage holds other `GraphTargetPorts` or another zone map than the coordinator;
- the graph input's run, window, snapshot, schema or policy revision differs from the entry;
- the vector stage holds another vector port, object port, zone map or bucket than the coordinator;
- it declares no part, two parts bind one index, or a document names another run;
- a target breaks `load-lock-component-v1`, or there is no graph or vector target at all.

Target set (closes F-B): one create-only item in the RunLedger table, key `RUN#<runId>` /
`TARGETS`. Since WO-7C-4 new runs write `recordType = run-targets-v2` (lock resources, release and
binding pins; "Provisioned release targets" below); `run-targets-v1`, holding only the lock
partition keys of every target in unsigned UTF-8 order and a `contentHash` over
`{runId, resources}`, is still read for terminal cleanup. Only a `PLANNED` run may write it: through
`ConditionalItemWriter.createOnly`, after the ledger entry exists and before any lock. An existing
item with another `contentHash` is a conflict and the run stops (`TargetsRefused`) with no lock and
no data write; an `Unchanged` result is confirmed by reading the item back, and anything but an exact
match of the decoded set also stops with `TargetsRefused`. `execute` writes the item while the run is
still `PLANNED`, and only `publish` moves `PLANNED` to `LOADING`, so every `LOADING` or `FAILED` run
that `execute` drove already has one. Lock release and terminal cleanup use the recorded set, never
the caller's.

State machine, after `create` and `read`:

| Ledger state | What `execute` does |
|---|---|
| `PUBLISHED` | Terminal replay. No acquire, no guard, no stage dispatch, no serving promotion. The pointer is completed or confirmed from the ledger entry through the same create-only write `publish` uses: an existing matching pointer is `Unchanged` (a write attempt with no content change, reported as success), a missing one is `Created`, a conflicting one is reported as `NotPublished` (conflict), and an unresolved outcome as `NotPublished` (unresolved). Then this run's residual locks are released over the recorded set. With no recorded set, nothing is released and nothing is inferred from caller input; a note says so. |
| `ABANDONED` | Lock cleanup over the recorded set only; no pointer write. With no recorded set, no lock write either. |
| `VALIDATING` | Existing recovery. The recorded set must exist, be readable, be `run-targets-v2` and equal the declared one (resources, release, binding digests), or the run stops with `TargetsRefused` (or `TargetReadFailed`) and no lock call; ownership is confirmed by acquiring it (held on entry or adopted); then `publish` checks every stage's presence, moves the run to `PUBLISHED` and writes the pointer with no stage dispatch; then release. |
| `PLANNED` | Read and pin every target binding (reads only), then initialize `run-targets-v2` create-only, or confirm an existing one matches exactly (above); then acquire the full set (anything short of `acquired` stops, with the existing LoadLocks rollback and recovery); run the strict guard on the plan built from the same `GraphStage` and `VectorStage`; only on `Passed`, dispatch through `publish`; release only after a ledger read confirms `PUBLISHED`. |
| `LOADING`, `FAILED` | Read the recorded target set first. Absent, unreadable, `run-targets-v1`, or different from the declared resources, release or binding digests: `TargetsRefused` (`TargetReadFailed` for a read `Left`) before any TARGETS write, lock call, guard, stage dispatch, transition or pointer write; the caller's set is never adopted. Equal: acquire, run the strict guard, check the presence of every VERIFIED stage's data (`NotPresent` stops with locks kept and the ledger state unchanged), then dispatch (VERIFIED stages are skipped as before). |

An interrupted `PLANNED` run (for example a crash before its first lock) may still initialize its
target set on the next `execute`, because nothing has been loaded for it. A `LOADING`, `FAILED` or
`VALIDATING` run without a recorded target set (one created before `run-targets-v1`, or loaded
outside `execute`) is different: its original targets cannot be verified, so `execute` refuses to
resume it and the refusal leaves its ledger state unchanged. The only ledger-supported ways out of
such a state lead to `ABANDONED`: `LOADING` → `FAILED` → `ABANDONED`, `FAILED` → `ABANDONED`, and
`VALIDATING` → `FAILED` → `ABANDONED` (`RunState.transitions`). `execute` then performs no lock write
for it, because no set is recorded. Any data the earlier load wrote stays in place; removing it is
destructive physical cleanup. WO-7C-3 documents these routes only: it authorizes no operator state
change and no physical cleanup.

A guard refusal or read failure stops with `GuardStopped`: the locks are kept and the ledger state is
unchanged. From `PLANNED` or `FAILED` the run can be retried with a fresh token (the locks are
adopted) or moved to `ABANDONED` and cleaned up. A `LOADING` run (left by a crash) can be retried but
cannot move to `ABANDONED` directly, because the ledger allows `LOADING` only to `VALIDATING` or
`FAILED`. Recovery route for a guard-stopped `LOADING` run (R5-4), an operator procedure that no code
automates, run only while no invocation of the run is live:
1. `RunLedgerStore.transition(runId, RunState.Loading, RunState.Failed)`;
2. then either `RunLedgerStore.transition(runId, RunState.Failed, RunState.Abandoned)`, or, after
   the cause of the refusal is resolved, retry through `execute` with a fresh token (`FAILED` moves
   back to `LOADING` and the whole guard runs again);
3. for an abandoned run, call `execute` once more: in `ABANDONED` it only releases the run's locks
   over the recorded target set.

A `FAILED` dispatch keeps the locks. A crash propagates out of `execute` with the locks
held; rerunning `execute` recovers.

`GuardedRunReport` returns the ledger path, the target-set write, the recorded set, the acquire,
guard, dispatch, pointer and release results, notes and `WriteTally(coordination, stageDispatches,
pointerWrites)`, counted at method entry: coordination counts every `putItem` and `updateItem` on the
coordinator's table port (ledger, stage, target-set and lock items, including failed writes);
stage dispatches count `loadAndVerify` calls; pointer writes count `putIfAbsent` calls for the
pointer. The stages' own data writes are not visible to the coordinator; `GuardedRunSpec` counts
them with spies.

Operating rules and limits: loads stay serialized, and at most one live invocation per run exists at
a time. The caller supplies a fresh attempt token per live invocation (L1); `execute` checks its
grammar but cannot prove uniqueness. LOCAL FIXTURE RESULTS over fakes; AWS RESULTS: NOT RUN.

| Operation | Lookup key | Returned fields | Boundedness | Provenance path | Write and replay rule | Owning producer |
|---|---|---|---|---|---|---|
| Execute a guarded run | `RUN#<runId>` / `LEDGER`, `STAGE#<store>`, `TARGETS`; one `LOCK#...` / `HOLDER` per target | ledger path, lock, guard, dispatch, pointer and release results, write tally | One target-set item; one lock item per target; the guard's bounded reads; one dispatch per non-VERIFIED stage | the ledger entry, the recorded target set, `holderRun` | Target set create-only, compared on resume; locks by compare-and-set; data only after the guard passes; release only in `PUBLISHED` or `ABANDONED` | storage loader (`storage-engineer`) |

## Provisioned release targets

WO-7C-4 (records 040 and 041). A release run consumes physical vector indexes and their bindings;
it never creates them. P12 provisions the physical index, P13 packages the binding and P14
publishes it, under their own authorization. Storage only reads them. There is no main-source
provisioner; tests provision through `scholarchain.storage.fixture.Provisioning` (test source only).

**Binding v2** (`storage-vector-index-binding-v2`, `IndexBinding` and `IndexBindingV2`):

| Field | Meaning |
|---|---|
| `schemaVersion` | `storage-vector-index-binding-v2` |
| `releaseId` | the caller-supplied release (E4); same grammar as a lock component |
| `logicalIndex` | one of the five logical index names |
| `bucket`, `indexName` | the physical index |
| `dataType`, `dimension`, `distanceMetric`, `nonFilterableMetadataKeys` | the index definition |
| `metadataSchema`, `embeddingModel`, `embeddingConfigRevision` | as in v1 |
| `generation` | `{logicalIndex, fingerprintId}` |
| `modelFingerprint` | the embedding-model fingerprint, kept separate from `generation` (E5) |
| `declaredMode` | `CLASSIC` or `ENHANCED` |

- Bytes are pretty canonical JSON (sorted keys, two-space indent, one final LF). The reader accepts
  only that exact rendering, exactly these fields, valid values, and `generation.logicalIndex ==
  logicalIndex`. It refuses v1 bytes and any unknown bytes on the release path.
- Location: semantic-context `vector-index-bindings/v2/bucket=<bucket>/index=<indexName>/binding.json`.
  It names the physical index, so two physical indexes (V0, V1) never share a binding object, even
  with the same fingerprint. One physical index therefore serves one release; a new release on a
  new generation uses a new physical index.
- PROVISIONAL representation (E5): `generation` mirrors the Phase 8 local seam
  `GenerationId(logicalIndex, fingerprintId)` as reference data only. Both fingerprints are treated
  as opaque values checked for the syntax `efp1-` plus 64 lowercase hex characters; storage never
  recomputes them and has no dependency on the Phase 8 branch. Pending the shared contract.

Example (the fixture's profile binding; illustrative, not a golden file; the fingerprint is fixture
data, not the Phase 8 algorithm):

```json
{
  "bucket": "local-vector-bucket",
  "dataType": "float32",
  "declaredMode": "CLASSIC",
  "dimension": 8,
  "distanceMetric": "cosine",
  "embeddingConfigRevision": "synthetic-embedding-config-v1",
  "embeddingModel": "synthetic-embedding-model-v1",
  "generation": {
    "fingerprintId": "efp1-d30bc8ffe50f4a081074babb64e453dc01e6a451cffc6910f2bf967647cf99e1",
    "logicalIndex": "researcher-profile-v1"
  },
  "indexName": "researcher-profile-v1",
  "logicalIndex": "researcher-profile-v1",
  "metadataSchema": "storage-vector-metadata-v1",
  "modelFingerprint": "efp1-d30bc8ffe50f4a081074babb64e453dc01e6a451cffc6910f2bf967647cf99e1",
  "nonFilterableMetadataKeys": [
    "chunkId",
    "embeddingConfigRevision",
    "embeddingModel",
    "metadataSchema",
    "runId",
    "textHash",
    "textS3Uri"
  ],
  "releaseId": "fixture-release-1",
  "schemaVersion": "storage-vector-index-binding-v2"
}
```

**Release declaration.** `execute(entry, stages, attemptToken, releaseId)` takes an explicit
release. It need not equal the ledger run ID. The `VectorStage` declares the same release and, per
index, a `BindingDeclaration(generation, modelFingerprint)`. Its expected binding is
`IndexBinding.expected(spec, bucket, releaseId, declaration)`. `execute` rejects, before any store
call:
- a different release on the stage;
- a planned index without a declaration, or a declaration for an unplanned index;
- an expected binding that breaks the schema.

**Durable pins: `run-targets-v2`.** Only a PLANNED run writes it, create-only, before any lock,
after reading every target binding. Before writing, each binding must be present, valid and equal
to the expected one; a read `Left` is `TargetReadFailed`, and anything else is `TargetsRefused`.
Fields:
- `runId`;
- `releaseId`;
- `resources`: the lock partition keys, in order;
- `bindings`: one map per vector target, `{bucket, indexName, bindingKey, bindingSha256, etag}`;
- `contentHash` over run, release, resources and each pin's `bucket`, `indexName`, `bindingKey` and
  `bindingSha256`.

The SHA-256 of the binding's actual bytes is the authoritative pin (E1). The etag is diagnostic
only: it is excluded from the hash and never compared, so a changed etag with an equal digest
passes. Object versionIds are not supported: `ObjectStorePort` exposes none, so the pin is the
byte digest alone.

LOADING, FAILED and VALIDATING require a readable v2 item that equals the declaration exactly, etag
aside: same resources, same release, and same binding digests. This means a resume cannot
substitute the release or a binding. A nonterminal run that has only `run-targets-v1` refuses a
guarded resume, because its binding pins are unavailable. PUBLISHED and ABANDONED cleanup releases
the recorded v1 or v2 resources, never caller input. Missing-TARGETS handling is unchanged ("Guarded
run").

**Strict guard** (`PreWriteGuard.checkProvisioned`, used by `execute`), per planned index, under the
locks:
- `getIndex`:
  - `Right(None)` is `TARGET_UNAVAILABLE`;
  - `Left` is a read failure;
  - a definition other than the plan's is refused.
- The binding object, read with `get`:
  - absent is `BINDING_MISSING`;
  - `Left` is a read failure;
  - not a strict v2 binding is `BINDING_MALFORMED`;
  - a digest other than the pin, or any field other than the expected binding, is
    `BINDING_CONFLICT`;
  - an observed index definition other than the binding's is refused.
- Then the existing ownership and collision checks on every planned key.

An empty provisioned index passes. The standalone default `check` is unchanged.

**Consume-only loader.** `VectorLoader.load(spec, docs, expected)` reads the binding and `getIndex`
first, and writes vectors only when both are present and agree. It never writes a binding and never
calls `createIndex`. A target that disappears fails the load; there is no fallback to creation.

**Presence before publication.** Every `PlannedStageLoader` has a read-only `verifyPresent()` that
uses the stage's original inputs and ports.

| Stage | What `verifyPresent` reads and requires |
|---|---|
| `GraphStage` | builds and parses the load files from its input, then reads every planned node and relationship by ID through the graph-read port; each must equal its load row |
| `VectorStage` | per part: `getIndex` (exists, planned definition); the binding v2 (present, strict, equal to the expected binding, hence the expected digest); every planned key through `getVectors` (at most 100 per call), its content hash and its text |
| S3 stage (test fixture) | opens the run through its completion pointer and manifest, then reads every manifest artifact and checks its checksum |
| DynamoDB stage (test fixture) | reads every expected EntityLinkCache, ArtifactRegistry and EvidenceBundle item back and checks it decodes to the expected record |

The internal `publish` calls it for every stage, VERIFIED ones included:
- before `LOADING` → `VALIDATING`;
- before `VALIDATING` → `PUBLISHED`, which also covers VALIDATING recovery.

On failure the run moves to `FAILED`. There is no `PUBLISHED` transition and no pointer, the locks
stay held, and the report lists the affected stores (`CrossStoreReport.presence`,
`GuardedRunReport.presence`). A resumed LOADING or FAILED run also checks the presence of its
VERIFIED stages after the strict guard and before any new data write. Failure gives `NotPresent`,
with the locks kept and the ledger state unchanged.

**Content, not physical incarnation (E3).** These checks prove content. They do not prove which
physical incarnation holds it. `getIndex` exposes only the definition (no ARN, creation identity or
versionId), so an index deleted and recreated with identical contents, or a binding rewritten with
identical bytes, is indistinguishable through these ports. A recreated *empty* index is detected
only when the vector stage is already VERIFIED: `verifiedStagesPresent` on resume, and the presence
checks inside `publish`, find that stage's keys missing. For a PENDING, LOADING or FAILED vector
stage, a recreation under the same bucket and index name, with identical binding bytes, is
indistinguishable from the original (E3) and is treated as restoration: the stage reloads its
documents, and the run publishes after both presence checks pass.

**Target stability and recovery.**
- Stability between verification and publication depends on P12/P14 not changing the targets.
  Storage cannot enforce it.
- A run whose target is lost or changed cannot be resumed through `execute`. Either restore the
  original target through P12/P14 under separate authorization (identical bytes, and the same data
  for VERIFIED stages), or abandon the run and start a new run. A different physical index, meaning a
  different bucket or index name, needs a new run. A same-name recreation is not a different
  physical index here; see the restoration rule above.
- This order authorizes no destructive cleanup and no operator state change.

**API boundary.** The guarantees above (zero data writes, zero provisioning calls and zero pointer
writes on refusal) hold only at `GuardedRunCoordinator.execute`. The direct APIs stay public:
`VectorLoader.load` is consume-only but unguarded and unlocked, and the stage classes and
`NeptuneGraphLoader.load` are also public.

Remaining limits: LOCAL FIXTURE RESULTS over fakes, AWS RESULTS: NOT RUN. Real error mapping,
identity, versioning and race behavior are unverified. There is no graph-target existence check in
the port.

## Binding render and verify tool

`scholarchain.storage.vectors.IndexBindingTool` (WO-7C-5) is a local command for P13 packaging.
It renders and verifies binding v2 files. It never touches an object store and never creates an
index: provisioning (P12) and binding publication (P14) stay outside it.

| Command | What it does |
|---|---|
| `render <input.json> <output.json>` | Decodes the input with the shared decoder `IndexBinding.decode`. That is every rule of the strict reader except the canonical-bytes rule, so key order and whitespace are free, but the input must hold exactly the v2 fields, including `schemaVersion`. It then writes exactly `IndexBindingV2.bytes` (`CanonicalJson.pretty`) and checks those bytes with `IndexBinding.parse`. |
| `verify <binding.json>` | Reads the file's raw bytes and runs `IndexBinding.parse`, with no normalization or repair. It succeeds only when `parse` does. |

Output file of `render`:
- If no file exists, it is created. The bytes go to a temporary file in the output's directory,
  which is then hard-linked to the output name. The link fails if the name exists, so an existing
  file is never overwritten or partially written.
- On a file system with POSIX attributes, the temporary file's permissions are set explicitly to
  `rw-r--r--` (0644) with `Files.setPosixFilePermissions` before linking, so the created output has
  mode 0644. Without that step `Files.createTempFile` would leave it owner-only (0600). On a file
  system without POSIX attributes the step is skipped, and the platform's default for a new
  temporary file applies.
- The temporary file is removed unless the process is killed. If the removal fails, a
  `render: WARNING` line goes to stderr, and the exit code already computed is kept. The leftover
  `.binding-render-*.tmp` file in the output's directory may then be deleted by hand.
- If a file exists with identical bytes, the result is success (`UNCHANGED`) and the file is not
  touched.
- If a file exists with other bytes, it is preserved and reported (`CONFLICT`), with the length and
  digest of both.
- The output's directory must already exist, and the file system must support hard links;
  otherwise the result is an I/O error.

Reports: `render: CREATED|UNCHANGED output=<path> bytes=<n> sha256:<64 hex>` and
`verify: OK path=<path> bytes=<n> sha256:<64 hex>` go to stdout. `INVALID`, `CONFLICT` and
`IO_ERROR` reports, with the reasons, go to stderr. Lengths and digests are taken from the actual
output or input bytes. Nothing but the binding bytes is written into the output file.

| Exit code | Meaning |
|---|---|
| 0 | success |
| 2 | usage error |
| 3 | invalid binding: render input fails the decoder, or verify fails `parse` (for example one extra LF, reformatted bytes, a v1 binding) |
| 4 | I/O error |
| 5 | output conflict; the existing file is preserved |

Invocation (JDK 17), from the worktree root:

```text
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 --error "export storage/Runtime/fullClasspath"
java -cp <the printed classpath> scholarchain.storage.vectors.IndexBindingTool render <input.json> <binding.json>
java -cp <the printed classpath> scholarchain.storage.vectors.IndexBindingTool verify <binding.json>
```

- The classpath is the last line `export` prints. It is the compiled `storage` and `core` classes
  plus the Scala 3 library, uPickle/ujson and Typesafe Config jars from the local coursier cache.
- `main` exits with the code through `sys.exit`. `run(args, out, err)` is the in-process form that
  tests use.
- `sbt runMain` is unsupported: `main` calls `sys.exit` inside sbt's JVM. Use the `java -cp` form.

JSON escaping. Of the binding's fields, only `embeddingModel` admits a value that needs JSON
escaping. Its rule (`EmbeddingPin.problems`) is `Text.isToken`: non-empty, at most
`Limits.MaxTokenLength` characters, well-formed, and no whitespace or control character. It
therefore admits `"` and `\`, but no control character. `IndexBindingToolSpec` renders
`synthetic-"quoted"\model-v1`, which is written as `synthetic-\"quoted\"\\model-v1`. Every other
field's grammar excludes both characters:
- `releaseId` and `bucket` use the lock-component grammar;
- `embeddingConfigRevision` is a version label;
- `indexName` uses the storage-local index-name grammar: lowercase ASCII letters, digits, `-` and
  `.`;
- the remaining fields are fixed values, enumerations or `efp1-` hex.

`IndexBindingToolSpec` writes only under fresh temporary directories in
`modules/storage/target/phase7c/binding-tool/`. LOCAL RESULTS; P13 packaging itself is not part of
this module.

## Cross-store publication rule

There is no cross-store atomic transaction. Each store commits on its own, the RunLedger records one
stage per store, and the run publication pointer, written last, is the only signal that a run is
published. `CrossStorePublisher` implements the rule as an internal (`private[storage]`) dispatch;
production runs must reach it through `GuardedRunCoordinator.execute` ("Guarded run" above, which
also states the limits of that boundary: single-stage loaders stay public and unguarded).

1. Create the RunLedger run (`PLANNED`) and one `PENDING` stage per required store, create-only.
2. Move the run to `LOADING`, from `PLANNED` or, for recovery, from `FAILED`.
3. For each store in publication order, skip a `VERIFIED` stage; otherwise move it to `LOADING`, run
   its idempotent loader, which reads its writes back, then move it to `LOADED` and `VERIFIED`. A
   failed stage moves to `FAILED`, the run moves to `FAILED`, and publication stops.
4. Move the run to `VALIDATING`, then `PUBLISHED`; the ledger refuses `PUBLISHED` unless every
   required stage is `VERIFIED` (S1). Since WO-7C-4, before each of the two transitions every
   stage's `verifyPresent` reads its data back, VERIFIED stages included; missing data moves the run
   to `FAILED` (`LOADING` → `FAILED` or `VALIDATING` → `FAILED`) with no pointer.
5. Write the run publication pointer create-only: reports `runs/run=<runId>/_PUBLISHED.json`
   (`storage-run-publication-v1`: run ID, plan hash, ledger identity hash, publication order).

Publication order: **S3** (authoritative objects and evidence, ending with the S3 completion pointer
`_COMPLETE.json`, which marks only the S3 stage), then **NEPTUNE** (edges whose evidence pointers
resolve into S3), then **S3_VECTORS** (vectors whose text is in S3), then **DYNAMODB** (runtime
tables that register the published artifacts).

| Crash or failure point | State left behind | Recovery by a fresh coordinator over retained state |
|---|---|---|
| Inside a stage loader | Run `LOADING`, that stage `LOADING`, earlier stages `VERIFIED`, later `PENDING`; no pointer | Skip `VERIFIED` stages, rerun the `LOADING` stage's idempotent loader, continue |
| Between `LOADING` and `LOADED` or `VERIFIED` of a stage | The stage `LOADING` or `LOADED` | Rerun its loader (idempotent), then mark it |
| A stage fails permanently | That stage `FAILED`, run `FAILED`; no pointer | After the cause is fixed: run `FAILED -> LOADING`, stage `FAILED -> LOADING`, rerun |
| After `PUBLISHED`, before the pointer | Run `PUBLISHED`, every stage `VERIFIED`, no pointer: not consumable | Write the pointer; no stage is loaded again |
| Identical replay of a published run | Everything present | No stage is loaded; the pointer is `Unchanged` |

What the pointer does and does not gate. Each store's partial writes are completed by its idempotent
loader, and the pointer marks the run published. But the pointer does not hide data inside the
stores:

| Reader | Sees an unpublished or partially loaded run? | Gate |
|---|---|---|
| `S3RunReader` | No: it opens a run only through the S3 completion pointer and checksums | Built in (S3 stage only; `_COMPLETE.json` is written before the other stages) |
| DynamoDB tables | YES for the items the DYNAMODB stage wrote: they are readable once written, before the pointer. The stage runs last and ArtifactRegistry registers only artifacts of a run `S3RunReader` opened | ArtifactRegistry and RunLedger items name their run, so the runtime gates them by `runId`; EntityLinkCache identity excludes the run (it is keyed by mention and policy revision), so it is a run-independent cache, not run-gated |
| Neptune query templates | YES: a loaded element is visible once its load job ran, published or not; templates do not filter by run | The runtime must drop every row whose returned `runId` is not published |
| S3 Vectors `query` | YES: a put vector is visible at once; `runId` is non-filterable metadata | `VectorLoader.publishedQuery`, which drops matches of unpublished runs after top K |

The run gate is `PublishedRuns.isPublished(runId)`, implemented by `CrossStorePublisher`: the ledger
holds the run in state `PUBLISHED` and `_PUBLISHED.json` exists with exactly the bytes the ledger
identity gives. A run loaded but not published (a crash inside a stage, a failed stage, or a crash
after `PUBLISHED` and before the pointer) is not published. `PublishedRunGateSpec` shows the
unpublished run's vectors and edge visible to ungated reads and absent from gated ones. Partial
success is therefore invisible ONLY to readers that apply this gate; a runtime reader that queries
Neptune or S3 Vectors directly without it sees loaded, unpublished data. Because a non-filterable
`runId` cannot later become filterable (record 003), making `runId` filterable, so a vector query
can gate inside top K, must be decided before any index is created (HANDOFFS P8-7).

## Replay and partial-failure experiment

`scholarchain.storage.replay.FourStoreReplaySpec` runs, for each store, a clean load, an identical
repeat, a load interrupted after a known subset of writes, recovery with a fresh loader over the
retained fake backend, a further replay, and a load whose persisted write loses its
acknowledgement; then the cross-store rule under a crash inside a stage, a failed stage, and a crash
before the pointer. Every load builds a new loader; idempotency comes from backend state and
conditions. It writes, under `modules/storage`:

- `target/phase7a/replay/four-store-replay.json` (`storage-replay-report-v1`, pretty canonical JSON)
- `target/phase7a/replay/four-store-replay.md`

Each row compares an expected value with the observed value. Write counts, store-specific counts,
logical counts, completion states, ledger states, interruption outcomes and the evidence pointer
resolved to the supporting works are stated in the test. Stable key set digests and canonical
content hashes (rows labelled "idempotency; expected from the code under test") are computed by the
code under test, its builders, serializers and record constructors, from a clean input: they show
that repeats and recoveries converge to the clean state, not that the clean state is correct, which
the golden files and the independent adversarial suites check. The experiment runs once per suite
run, whichever test runs first, so no test depends on test order; the report test runs it a second
time from fresh backends and requires byte-identical report JSON. These are LOCAL FIXTURE RESULTS.
Counts (created/unchanged/rejected/retried/failed):

| Store, counted unit | Clean | Repeat | Interrupted after | Recovery | Replay | Lost acknowledgement |
|---|---|---|---|---|---|---|
| S3, objects (8) | 8/0/0/0/0 | 0/8/0/0/0 | 3 objects | 5/3/0/0/0 | 0/8/0/0/0 | 7/1/0/1/0 |
| Neptune, load files (10; 31 elements) | 10/0/0/0/0 | 0/10/0/0/0 | 16 elements, 5 files | 5/5/0/0/0 | 0/10/0/0/0 | 0/10/0/1/0 |
| DynamoDB, items (13) | 13/0/0/0/0 | 0/13/0/0/0 | 5 items | 8/5/0/0/0 | 0/13/0/0/0 | 12/1/0/1/0 |
| S3 Vectors, vectors (5) | 5/0/0/0/0 | 0/5/0/0/0 | 3 vectors, one batch partial | 2/3/0/0/0 | 0/5/0/0/0 | 3/2/0/2/0 |

In every completed step the evidence pointer resolves to exactly `dblp:synthetic/phase7a/work-1`
and `dblp:synthetic/phase7a/work-2`; Neptune keeps exactly one `COAUTHORED_WITH` relationship with
`jointPublicationCount` 2, so no relationship is duplicated and no weight accumulates.

## Synthetic fixture

`src/test/resources/phase7a/fixture/` holds the fixture exactly as `SyntheticFixture` (test sources)
builds it through core constructors; `SyntheticFixtureSpec` checks the bytes and decodes every file
through the core codecs. Source keys are under `synthetic/phase7a/`, the snapshot is
`synthetic-phase7a-snapshot-v1`, the schema revision `storage-fixture-v1`, the resolution-policy
revision `synthetic-resolution-policy-v1`, the window 2020 to 2022, and the run ID is core
`RunId.format` of the first 16 bytes of SHA-256 of `synthetic/phase7a/run-1`.

| Content | Fixture |
|---|---|
| Repeated collaboration | Alpha and Beta coauthor work 1 (2020) and work 2 (2021) |
| Unresolved mention | Work 2, position 2, `UNRESOLVED`, no researcher, no source author ID |
| Isolated researcher | Delta, solo work 3 (2022), no coauthor edge |
| Coauthor edge | Core `ce1` ID, weight 2, first 2020, last 2021, `supportingWorksPointer` to the complete set |
| Supplied graph counts | `graph-counts.json`, validated by `GraphCountCheck`, never computed |
| Semantic document | One researcher-profile text with core `chk1` chunk ID and text hash |
| Vectors | Dimension 8, values `((SHA-256(seed)[i] & 0x0f) - 8) / 8`; storage behavior only |
| Evidence bundle | One `GRAPH_EDGE` and one `TEXT_CHUNK` evidence item, core `evb1` bundle |

## Not modelled, and assumptions

- The fakes do not model real entity tags, multipart uploads, `If-Match`, versioning, consistency,
  capacity, throttling (except when injected), secondary indexes, transactions, or the DynamoDB
  item-size formula.
- Readback after a write is assumed to see the write. The service read-consistency options are not
  in record 003 and are unverified; a future AWS suite must confirm the read mode the loaders need.
- The Neptune and S3 Vectors fakes add the assumptions listed in their sections; each is a question
  for a future, separately enabled and bounded AWS profile suite, which is NOT RUN.
- No cross-store atomic transaction is claimed; the cross-store rule above replaces one.
