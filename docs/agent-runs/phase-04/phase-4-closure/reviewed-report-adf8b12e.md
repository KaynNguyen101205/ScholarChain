# ScholarChain Phase 4 report: the Hadoop MapReduce pipeline, its evidence, and the assignment reconciliation

**Checkpoint.** `main` = `origin/main` = `b0b05c77b9fe483aa518c2c7000783260a370f1f` (the 4K commit), with an empty index. Every repository path cited below exists at that commit. The latest verified build gate is r12 [GATE-r12]. No build gate, dataset suite, Hadoop run or network access was used to write this report.

## How to read this report

This report is written for a course reviewer. It describes the Hadoop stage of ScholarChain as it exists at the checkpoint, links each statement to tracked evidence, and reconciles what is still open against the assignment pinned at `a139f4a` and the Course HQ clarifications.

- **Citations.** Square-bracket tags point to the evidence index in §10. `[4G/38 §3.2 C1]` means section 3.2, row C1 of `docs/agent-runs/phase-04/phase-4g/38-acceptance-verification-and-coverage.md`. `[JOBS:13]` means line 13 of `modules/hadoop/JOBS.md`. `[A:1164]` means line 1164 of the pinned assignment README (`~/cs441-reference/course-project/README.md` at `a139f4a`, outside this repository). `[HQ-2]` means item 2 of the Course HQ clarification record [4H/01]. Source code is cited as `path:line`.
- **Measured and interpreted.** Numbers are copied from the cited record, counter, output file or frozen expectation. They are not rounded, merged or re-derived. Where a figure was not measured, the report says "not measured". Sentences that interpret (for example, what a gap means for completion) are labelled as the report's reading.
- **Units.** In this phase "authors" are author **mentions** (one author slot on one work), and "edges" are **mention-pair candidates** within one work. No researcher identity is resolved before Phase 5 [4G/38 §4]. A DOI shared by two records is identifier agreement, never identity [JOBS:827].
- **Evidence classes.** `REAL_RESERIALIZED` (real DBLP records re-serialized by a sampler), `REAL_RAW_EXTRACT` (verbatim records from the held DBLP dump), `REAL_API_SAMPLE` (bounded API captures), `REAL_SAMPLE_DERIVED` (a downstream run over real upstreams) and `SYNTHETIC` [JOBS:42] [JOBS:879]. All real samples are small and not representative.
- **Privacy.** The report contains no ORCID iD, and it does not quote the DOI tied to the one ORCID claim. The ORCID claim is described only by reference to the record that tracks it [4K/22 §3.3].
- **Scope.** Everything here is local mode (`mapreduce.framework.name=local`). Nothing has run on EMR, and no S3 prefix is set [JOBS:3] [JOBS:20].

## 1. Pipeline overview

### 1.1 The job graph as implemented

The pipeline is a set of separate **runs**, each with its own driver, run ID, run directory and commit. A run reads earlier runs only through a publication gate (§1.4). The assignment's recommended chain J01 to J09 [A:2214-2241] is implemented as follows.

```text
DBLP XML ──► DBLP run (DblpPipeline): J01 DblpExtractJob ─► J07 PublicationTeamJob ─► J08 CoauthorPairExpansionJob
                │  commit: run-completion.json
                │
                ├──────────────► J09 export run (GraphExportPipeline): GraphCandidateExportJob
                │                   commit: graph-export-manifest.json ─► Spark GraphExportReader (modules/spark)
                │
OpenAlex JSONL ─┼─► source run (SourcePipeline): J02 SourceNormalizeJob, one run per source
Crossref JSONL ─┤      commit: source-run-completion.json
ORCID JSONL  ───┘
                │
                ▼
identifier run (IdentifierPipeline): J03 ExactIdentifierIndexJob ─► J04 ExactIdentifierJoinJob
   upstreams: at most one DBLP run, at most one OpenAlex or Crossref run, at most one ORCID run
   commit: identifier-run-completion.json
                │
                ▼
candidate run (CandidatePipeline): J05i ─► J05s ─► J05-L0 ─► J05-L1 ─► J05-L2 ─► J06a ─► J06b
   upstreams: exactly one DBLP run, one OpenAlex run, and one identifier run bound to those two
   commit: candidate-run-completion.json
```

The runs, their slices and their acceptance records:

| Run | Jobs | Delivered in | Human acceptance | JOBS.md section |
|---|---|---|---|---|
| DBLP run | J01, J07, J08 | 4B2; J01 types extended in 4F | [4B2/20]; [4F/56 §1] | [JOBS:29-113] |
| Source run | J02 (OpenAlex) | 4C | [4C/30] | [JOBS:360-664] |
| Source run | J02 (Crossref) | 4G | [4G/37] | [JOBS:665-732] |
| Source run | J02 (ORCID) | 4K | record 19 accepted within its scope [4K/22 §1] | [JOBS:734-821] |
| Identifier run | J03, J04 (DBLP, OpenAlex) | 4D | [4D/29] | [JOBS:823-1044] |
| Identifier run | J03, J04 with Crossref and raw-extract DBLP | 4H | [4H/11]; [4H/12 §2] | [JOBS:829-860] |
| Identifier run | J03, J04 with an ORCID upstream | 4K | The human's 4K acceptance order (2026-11-08; not in tracked evidence at the checkpoint); code-reviewer APPROVE [4K/22 §5] | [JOBS:1046-1116] |
| Candidate run | J05i, J05s, J05-L0/L1/L2, J06a, J06b | 4E | [4E/38] | [JOBS:1118-1354] |
| Export run | J09 | 4J | [4J/39] | [JOBS:1356-1543] |

Record 22 described the J03/J04 ORCID work as "pending acceptance" [4K/22 §7], and record 24 listed the orchestrator rulings R-1 to R-10 and policy choices OJ-1 to OJ-9 for ratification [4K/24 §4]. On the human's authority, as relayed by the orchestrator for this report: the human's 4K acceptance order of 2026-11-08 accepted 4K, ratified R-1 to R-10 (with R-1a, R-2a, R-2b, R-5a and R-8a) and OJ-1 to OJ-9, and confirmed the earlier pushes of 4G to 4J. That order was carried out as commit `b0b05c77`. It is not tracked at the checkpoint, so this report states the fact without citing a file.

### 1.2 Per-job contracts

Each job's full contract (input format, key and value types, combiner, partitioner, reducer, reject conditions, reducer count, S3 prefixes, codec, idempotency and fixture) is in JOBS.md, as the assignment requires [A:2194-2210]. The table below summarises the key-value contracts and cites the section. `JobSupport.applyCommon` (`modules/hadoop/src/main/scala/scholarchain/hadoop/JobSupport.scala:124-145`) sets, for every job: map-output compression with `DefaultCodec`, uncompressed final output, speculation off for maps and reduces, the reducer count, `Text` map output keys and values, `StableKeyPartitioner` as the default partitioner, and `LazyOutputFormat` over `TextOutputFormat`. No job sets a combiner (`JobSupport.scala:121-122`) [JOBS:9-21]. Reducer value order is a per-job rule, not a common setting:
- the DBLP chain sorts values by unsigned UTF-8 bytes before any decision, and J08 keeps only its first value and compares the rest to it [JOBS:14];
- J02 sorts values the same way [JOBS:378];
- J03 buffers the distinct values of one observation ID, and its collision family holds only the first record [JOBS:893];
- in the candidate jobs no decision depends on value order: each key has one value, except J06a, whose output is a function of the set of fragments [JOBS:1171];
- in J09 any second value under a key is `DUPLICATE_ROW` or `CONFLICTING_ROW` [JOBS:1417].

| Job | Input | Mapper output key → value | Partitioner | Reducer and outputs | Counters | Section |
|---|---|---|---|---|---|---|
| J01 | One DBLP XML file through `DblpRecordInputFormat`; splits start at proven top-level element starts | `W\|workId` → work-v1; `V\|venueId` → venue-v1; `R\|offset\|reason` → reject-v1 | `StableKeyPartitioner`, whole key | One distinct value to `works` and `mentions`; differing values to `conflicts`; `venues`, `rejects`, `stats` | 59 user counters in a closed catalog | [JOBS:29-88] |
| J07 | J01 `works` through `PublicationGate` | `workId` → work line | `StableKeyPartitioner` | Exactly one work per key; `teams`, `authorships`, `oversize-teams` (report only, never truncation), `stats` | `TEAMS`, `TEAMS_ZERO_AUTHOR`, `TEAMS_SOLO`, `OVERSIZE_AUTHOR_TEAM` [JOBS:117-134] | [JOBS:90-100] |
| J08 | J07 `teams` through `PublicationGate` | `workId\|mentionIdA\|mentionIdB` → coauthor-pair-candidate-v1 | `WorkIdPartitioner`, work ID prefix only | One line per key to `pairs`; byte-equal repeats count `DUPLICATE`; a differing value fails | `EMITTED_PAIR`, `DUPLICATE` [JOBS:117-134] | [JOBS:102-113] |
| J02 OpenAlex | One JSONL file through `JsonLinesInputFormat` | `W\|workId` → source-bundle-v1; `I\|`, `T\|` entities; `R\|` rejects; `F\|name` → partial field tally | `StableKeyPartitioner` | `works`, `mentions`, `assertions`, `associations`, `institutions`, `topics`, `conflicts`, `rejects`, `stats`, `field-tallies` | 56-name catalog | [JOBS:368-574] |
| J02 Crossref | One JSONL file, one `message` per line | `W\|crossref:<recordId>` → bundle; `V\|venueId` → venue-v1; `R\|` | `StableKeyPartitioner` | OpenAlex set plus `venues`; reject excerpts always empty | 42 counters, 106 field tallies | [JOBS:665-732] |
| J02 ORCID | `orcid-works-input-v1` lines, one works record per line | `O\|holder` → orcid-claim-bundle-v1; `R\|` | `StableKeyPartitioner` | `claims`, `conflicts`, `rejects`, `stats`; no field tallies | 41 counters | [JOBS:734-821] |
| J03 | Gated J01 `works`, J02 `assertions`, and (4K) J02 ORCID `claims`, through `MultipleInputs` | `O␀ns␀value␀observationId` and `C␀observationId` → observation; `R␀lineSha256` → reject; (4K) `L␀doi␀…` → index line | `IdentifierScopePartitioner`, scope prefix | `observations`, `rejects`, `stats`; (4K) `orcid-doi-index` | Up to 64 per job; 19 measured on the broad run | [JOBS:883-913], [JOBS:945-972], [JOBS:1059-1065] |
| J04 | J03 `observations` (and, with ORCID, `orcid-doi-index`) | Families G, K, M, S, each pass A (counting) and pass B (members); (4K) family L | `IdentifierScopePartitioner` | `groups`, `conflicts`, `stats`; (4K) `orcid-doi-listings`; `EMITTED_PAIR` always 0 | 15 measured on the broad run | [JOBS:915-943], [JOBS:1067-1071] |
| J05i | J03 `observations`, J04 `groups` and `conflicts` | `X␀ns␀value␀…` scopes | `CandidateScopePartitioner` | `attachments` (internal) | 18 | [JOBS:1183-1191] |
| J05s | J01 and J02 `works`, J05i `attachments`, J04 S conflicts | `R␀sourceType␀snapshot␀recordId␀…` | `CandidateScopePartitioner` | `subjects` (candidate-side-v1, internal) | 16 | [JOBS:1193-1204] |
| J05-L0/L1/L2 | Every J05s side; level ≥ 1 also the previous level's `oversize-keys` | `B␀family␀level␀keyText␀subjectId` → side; `N␀…` → no-block coverage | `CandidateScopePartitioner` | `blocks`, `coverage`, `block-input`, `oversize-keys`, `stats` | 46 each | [JOBS:1206-1217] |
| J06a | `block-input` | `P␀a␀b` and `P␀b␀a` → fragment | Partitioned on `a` | `candidates-staged`, `links-staged`, `fanout`, `stats` (internal) | 19 | [JOBS:1219-1226] |
| J06b | Staged candidates and links, J05s sides, a hash-listed overflow side input | `S␀subject␀…` | `CandidateScopePartitioner` | `candidates`, `links`, `overflow` (match-candidate-v1 and companions) | 23 | [JOBS:1228-1237] |
| J09 | Listed part files of J01 `works`, J07 `teams` and `authorships`, J08 `pairs` | `workId␀tag␀subkey` → upstream line, byte for byte | `WorkScopePartitioner`, work ID prefix | `<table>/year=<label>/part-r-NNNNN`; no rejects | 13, closed | [JOBS:1408-1425] |

The assignment names ten counters [A:1161]. They live in the `ScholarChainIngest` group, but not every job carries all ten:
- **DBLP chain (J01, J07, J08):** all ten, spread over the three jobs. `OVERSIZE_BLOCK` is always 0 there, because the chain has no blocking [JOBS:117-128] [JOBS:124].
- **J02:** seven (`INPUT`, `ACCEPTED`, `REJECTED`, `DUPLICATE`, `CONFLICT`, `MISSING_KEY`, `SCHEMA_FAILURE`) for each source [JOBS:546] [JOBS:715] [JOBS:798].
- **J03 and J04:** eight, the seven above plus `EMITTED_PAIR`, which is always 0 [JOBS:951-958].
- **Candidate jobs (J05i to J06b):** nine, all but `OVERSIZE_AUTHOR_TEAM` [JOBS:1179] [JOBS:1271]. `OVERSIZE_BLOCK` counts oversize blocks in J05-L [JOBS:1275].
- **J09:** `INPUT` only, plus its own `ScholarChainExport` group [JOBS:1421].

### 1.3 Partitioning and reducer counts: configured and measured

Every partitioner is a subclass of `StableKeyPartitioner`. It takes the first 8 bytes of SHA-256 of a chosen key prefix, read as an unsigned number, modulo the reducer count (`JobSupport.scala:172-194`). The subclasses choose the prefix: `WorkIdPartitioner` (`DblpJobs.scala:373`), `IdentifierScopePartitioner` (`IdentifierObservations.scala:589`), `CandidateScopePartitioner` (`CandidateCounters.scala:485`) and `WorkScopePartitioner` (`GraphExportJob.scala:421`). A JVM hash is not used, so a file's content depends only on the reducer count [JOBS:13]. The number of Hadoop partitions in a job equals its reducer count, which is a run parameter with a default of 2 [JOBS:18] [JOBS:382] [JOBS:895] [JOBS:1173] [JOBS:1419].

The table separates what is configured from what recorded runs actually used. "Measured" means a recorded run with that reducer count, or a tracked listing of its part files. The 4F baseline runs [4F-BASE] were taken before the 4F code changes (DBLP policy `dblp-slice-v1`). Their 92 tracked part files were counted with `git ls-files`, and each count equals the file list in that job's `job-completion.json`. Each `run-manifest.json` records `reducers` 1 for the `-r1` runs and 2 for the `-r2` runs. An output whose partition received no record has no part file, because output is written through `LazyOutputFormat` [JOBS:15].

| Job | Configured | Reducer counts used in recorded runs (evidence class as labelled) | Physical part files in tracked evidence |
|---|---|---|---|
| J01, J07, J08 | default 2 | 1 and 2: 4F baseline runs `real-r1` and `fixture-r1` (R=1), `real-r2` and `fixture-r2` (R=2), with the reducer count recorded in each `run-manifest.json` [4F-BASE]; the k=2000 runs `k2000-r1` (R=1) and `k2000-r2` (R=2) [4F/46] [4F-KRUN-SCRIPT] | **S2 `real-r1`:** 1 part file for every output: J01 `works`, `mentions`, `venues`, `stats`; J07 `teams`, `authorships`, `stats`; J08 `pairs`, `stats` (9 files). **`real-r2`:** 2 part files for each of the same 9 outputs (18 files). **SYNTHETIC `fixture-r1`:** 1 for each of 10 outputs (J01 also has `rejects`). **`fixture-r2`:** 2 for J01 `works`, `mentions`, `stats` and all three J07 outputs; 1 for J01 `rejects` and `venues` and both J08 outputs (16 files). k=2000 run trees: not tracked |
| J02 OpenAlex | default 2 | 1 and 2: `openalex-r1` (R=1), `openalex-r2` (R=2) [4F-BASE]; also the P3 runs [4E/36 §2] | **`openalex-r1`:** 1 part file for each of 8 outputs (`works`, `mentions`, `assertions`, `associations`, `institutions`, `topics`, `stats`, `field-tallies`). **`openalex-r2`:** 2 for each (16 files) |
| J02 Crossref | default 2 | 1 and 2: `crossref-r1` and `crossref-r2`, each with 0 differences against the frozen expectation [4G/38 §3.2 C5, C6] | Not measured in tracked evidence |
| J02 ORCID | default 2 | Not stated in tracked records for the real run. C1 to C3 on SYNTHETIC input, and C1 on the registered real projection [JOBS:811] | Not measured |
| J03, J04 | default 2 | 1 and 2: `identifier-r1` (R=1), `identifier-r2` (R=2) [4F-BASE]; both 4H identifier runs at 1 and 2 [4H/12 §5] | **`identifier-r1`:** 1 part file each for J03 `observations`, `stats` and J04 `groups`, `conflicts`, `stats` (5 files). **`identifier-r2`:** 2 each (10 files) |
| J05i to J06b | default 2 | 1 and 2: demonstration (a) at R=2 against R=1, equal multisets over 10 outputs (766 lines) [4E/36 §2] | Not measured in tracked evidence |
| J09 | default 2 in the runner | S2 and S1 fixture runs: only `part-r-00000` and `part-r-00001` occur, consistent with 2 reducers; the fixture provenance files do not restate the parameter | **S1** (`graph-export-s1/`): 59 part files in 50 table-and-year directories over 17 year labels (16 years and `__HIVE_DEFAULT_PARTITION__`); 21 from reducer 0 and 38 from reducer 1; 240,257 listed bytes [FX-S1-MAN]. **S2** (`graph-export/`): 35 part files in 35 directories over 10 year labels; 13 from reducer 0 and 22 from reducer 1; 63,993 listed bytes [FX-S2-MAN] |

Reducer counts beyond 2 were exercised only on SYNTHETIC input: 1, 2 and 4 for J02 [JOBS:633] and for the candidate run [JOBS:1314]. The part-file counts above come from tracked file listings at the checkpoint: the 4F baseline trees with their `job-completion.json` files, and the J09 fixture manifests. The J09 year directories are a second, Hive-style partitioning by publication year (`year=<YYYY>` or `year=__HIVE_DEFAULT_PARTITION__`), bounded by `maxPartitions` = 1,024 [JOBS:1418] [JOBS:1486].

### 1.4 How jobs exchange state

Jobs exchange state only through **committed, gated output under run-ID and snapshot paths**. The drivers share code (the gates, the `modules/core` codecs and job-name constants), but no job receives another job's records except by reading that job's committed files through a gate [JOBS:340] [JOBS:610]. The mechanisms are the same in every run, re-implemented on shared primitives.

**Run layout and idempotency.** Every run writes under `<runRoot>/snapshot=<label>/run=<runId>/<JobName>/output/...`. An occupied run directory is refused, a new attempt needs a new run ID, a partial run stays in place, and nothing deletes anything [JOBS:23-24] [JOBS:386-387] [JOBS:1178] [JOBS:1424]. Record outputs hold no path, clock or host value [JOBS:27].

**Completion files and the commit point.** A job's output is published only when `_SUCCESS` exists, a `job-completion.json` lists every output file with its size and SHA-256, every listed file matches, and no unlisted file exists [JOBS:259-264]. A run is published by one atomic rename of a staged completion to its final name. The names differ per protocol, so no gate accepts another protocol's run: `run-completion.json` (DBLP) [JOBS:268], `source-run-completion.json` [JOBS:578], `identifier-run-completion.json` [JOBS:993], `candidate-run-completion.json` [JOBS:1296] and `graph-export-manifest.json` [JOBS:1462]. A failure after the commit withdraws it to a `.revoked` name and verifies that the gate then refuses [JOBS:288-302].

**The gates.** Each consumer reads its predecessor through exactly one gate:

| Producer → consumer | Gate | Main checks | Section |
|---|---|---|---|
| J01 → J07, J07 → J08 (inside the DBLP run) | `PublicationGate.open` | job completion, listed files | [JOBS:340] |
| DBLP run → J03 | `openDblpExtractEvidenceAccepting` (since 4H) | strict run completion, J01 `openJob`, outcome `SUCCEEDED` and committed, evidence class | [JOBS:869-871] |
| J02 run → J03 | `openIdentifierUpstream` → `openSource` as the bound source, plus the outcome rule | completion, run ID, snapshot, source, one input, rejects count | [JOBS:601-610] [JOBS:841] |
| ORCID J02 run → J03 | `openIdentifierUpstream`, role `ORCID_CLAIMS` | as above with `source = ORCID` | [JOBS:1052-1057] |
| J03 → J04 (inside the run) | in-run `openJob` | J04 inputs are exactly J03's published observations | [JOBS:919] [JOBS:999] |
| DBLP, OpenAlex and identifier runs → candidate run | `openDblpExtract`, `openSource`, `openIdentifier` | one run per role, `UPSTREAM_SET_INCONSISTENT` if the identifier run's upstreams differ | [JOBS:1135-1145] |
| DBLP run → J09 | `openDblpRunForExport` | ten ordered steps, including re-verification of J07 and J08 files and the chain | [JOBS:1393-1400] |
| J09 → Hadoop consumers | `openGraphExport` (G1 to G10) | manifest, outcome, file list, sizes, SHA-256, row counts, masked digests | [JOBS:1493-1510] |
| J09 → Spark | `GraphExportReader.open` | manifest, layout, per-file SHA-256, rows, counts, cross-table checks, with `core212` contracts only | `GraphExportReader.scala:26-72` |

**Binding and in-run checks.** A downstream driver opens every upstream at the start (U1), records the hashes of the completion, job-completion and outcome texts its gate accepted, pre-scans every consumed file, and opens every upstream again after its jobs (U2) and before staging (U3). Any difference is FAILED `UPSTREAM_CHANGED`, with nothing committed [JOBS:875] [JOBS:1145] [JOBS:1406]. Before the commit, each driver checks counter invariants such as `INPUT = ACCEPTED + REJECTED` [JOBS:41] [JOBS:535-538] [JOBS:970-972] [JOBS:1283-1292]. After the commit, a private in-run check reopens the run through its own gate rules [JOBS:999] [JOBS:1304].

**What the gates do not do.** The manifests are neither signed nor authenticated [JOBS:338]. Spark trusts the unsigned J09 manifest and does not verify masked digests [JOBS:1542]. A crash after a commit leaves the run committed until a human acts [JOBS:317]. These are accepted residuals [4J/36].

## 2. No shared mutable state

The assignment requires "No mutable shared state across map or reduce tasks" [A:1164]. This section states what was checked in the source at the checkpoint, and what was not.

**What was checked.** The 42 Scala files under `modules/hadoop/src/main/scala/scholarchain/hadoop/`, the 31 files under `modules/core/src/main/scala/` (shared code that mappers and reducers call), and the one file under `modules/spark/src/main/scala/`.

1. **Every `var` declaration, classified by its enclosing construct.** This used a text heuristic: the nearest preceding line with smaller indentation that opens a class, object, trait, method or block. It is not a compiler analysis. Results:
   - hadoop: 476 `var`s, of which 252 are class members, 105 are inside method bodies, 118 are inside local blocks and 1 is inside a closure that initialises a local `val` (`GraphExportPipeline.scala:1111-1113`);
   - core: 60, of which 11 are class members, 35 are in method bodies, 13 are in local blocks and 1 is a member of an anonymous visitor instance (`Wire.scala:76`);
   - spark: 5, none in an object.

   **No `var` is declared directly in an `object` body, and none at top level.**
2. **Member-level mutable collections, atomics and digests.** The `val` fields whose right-hand side is a mutable collection, a `java.util` type, an atomic or a `MessageDigest`: 26 are class members, 17 local, 5 in methods, 1 in a local block and 1 in an anonymous instance. **None is in an `object`.** The two found in mapper or reducer classes are:
   - `CapReducer.overflow` (`CandidateJoinJobs.scala:545`);
   - `BlockKeyMapper.oversize` (`CandidateBlockJobs.scala:170`).

   Both are instance fields, filled in `setup` from a side input whose SHA-256 is checked against the driver's listing (`CandidateJoinJobs.scala:558-575`, `CandidateBlockJobs.scala:173-200`). The atomics are in `WorkDirWatchdog` and `SubmissionGuard`, which run in the driver process, not in tasks (`PipelineDriver.scala:248-251`, `PipelineDriver.scala:319-320`). The core fields belong to per-call helper instances: `Errors` (`Validation.scala:104-105`), `ObjReader` (`Wire.scala:179-183`) and the configuration `Resolution` (`ConfigLoader.scala:330-340`).
3. **Concurrency and static-cache markers.** A search for `ThreadLocal`, `@volatile`, `synchronized`, `TrieMap` and `ConcurrentHashMap` in the three source trees found none. The `lazy val`s found are path values in a driver-side class (`GraphExportPipeline.scala:404`, `:417-420`) and an immutable codec in the abstract base class that enum companion objects extend (`WireEnums.scala:25`, `:42`).

**The per-task state pattern.** Hadoop creates a new mapper and reducer instance per task, and the code keeps all task state in instance fields set in `setup`. Examples:
- `DblpExtractMapper` builds its extractor from the stored plan (`DblpJobs.scala:58-77`);
- `DblpExtractReducer` opens its `MultipleOutputs` and reads `maxGroupValues` (`DblpJobs.scala:118-124`);
- `CoauthorPairMapper` counts `emitted` per task against `maxPairsPerTask` (`DblpJobs.scala:382-391`), which is why that bound is per task [JOBS:207];
- `GraphExportReducer` holds its own outputs and a `failed` flag (`GraphExportJob.scala:436-449`);
- `StableKeyPartitioner` holds one `MessageDigest` per partitioner instance (`JobSupport.scala:176-177`).

**The channels that do cross task boundaries** are framework or file mechanisms, not shared memory:
- Hadoop counters, which the framework aggregates;
- the read-only job configuration, for example the Base64 framing plan [JOBS:35];
- hash-listed side inputs;
- task signal files. A failing task writes one file named by signal kind and attempt ID under `<JobName>/signals/`, and the driver reads them after the job (`JobSupport.scala:263-270`) [JOBS:213].

**What was not checked.** Library internals (Hadoop, Spark, uPickle); test-classpath code such as the local harnesses; runtime behaviour. No test asserts the absence of shared state. 4K listed "an explicit no-shared-mutable-state statement and test" as a local item [4K/22 §7 (A) 3]. This section supplies the statement. **The test is not implemented** (§8, row 13).

**Counterexamples.** None was found within the scope above. In local mode every task runs in one JVM, so a mutable static would be shared there, which is why objects were checked.

## 3. Trace 1: one Crossref record through J02, J03 and J04, joined with its DBLP S1 work

The traced work is the S1 inproceedings record `conf/pepm/CharlierH93`, whose DOI is `10.1145/154630.154641`. It was chosen because no ORCID appears on it in DBLP or Crossref: its `orcidSet` class is `BOTH_ABSENT` [X-ENRICH `measurement.works`]. So it cannot be the work of the ORCID claim: every eligible pair rests on a DBLP author ORCID assertion [MANIFEST-SCHEMA:530], and no listing falls outside the counted pairs [4K/22 §3.4 F-20]. Every value below is taken from a frozen, independently derived expectation file. What is recorded about agreement with the actual runs:
- J02 Crossref: the runs matched with 0 differences at R=1 and R=2 [4G/38 §3.2 C5, C6];
- the 4H measurement: the enrichment report matched its frozen expectations with `problems=0` [4H/09 STATE];
- J01 S1 and the J03/J04 records: the values are the expectation files' own. The S1 file is the source of the 4G figures D1 to D4 [4G/38 §3.1]. This report did not re-run any comparison.

**Step 0: selection.** The cohort rule takes every `<ee>` value starting with `https://doi.org/` in S1 and S2, lowercases and deduplicates it, and removes the one DOI already answered in the 3H pilot, giving 33 DOIs [SP-CROSSREF `cohort`] [4G/38 §3.1 D15]. This DOI came from the S1 record's second link, `sourceUrls[1]` [X-DBLP-RAW, record index 35].

**Step 1: DBLP J01 (S1, `REAL_RAW_EXTRACT`, `dblp-slice-v2`).**
- Input: `datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml`, with the declarations file `datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd`.
- The record is framed at byte offset 15,917, length 461, and ACCEPTED as `inproceedings`, year 1993, 2 authors, venue source `booktitle`, `DOI_POPULATED` from 2 inspected links.
- Map key `W|dblp:conf/pepm/CharlierH93`; outputs `works` (work-v1) and 2 `mentions` (author-mention-v1, both with empty `sourceAuthorIds`).
- In J07 its team has size 2. In J08 it gives 1 pair [X-DBLP-RAW].
- Run counters: J01 `INPUT` 40, `ACCEPTED` 32, `REJECTED` 8, `DOI_POPULATED` 24, `PUBLISHED_MENTIONS` 43 [X-DBLP-RAW `counters`] [4G/38 §3.1 D1-D4].

**Step 2: Crossref J02 (`REAL_API_SAMPLE`, `crossref-slice-v1`, snapshot `crossref-doi-cohort-2026-11-04`).**
- Input: `datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl`, line 25, byte offset 19,477, length 986.
- Decision ACCEPTED. `workId = crossref:10.1145/154630.154641`, `recordType` `proceedings-article`, year 1993 from `issued`, a venue ID from the first `container-title` member, and 2 mentions built from given and family names.
- Map keys: `W|crossref:10.1145/154630.154641` (bundle) and `V|<venueId>` (venue).
- Reducer: one distinct bundle, so the `stats` line has `values` 1, `distinct` 1, `authors` 2, `assertions` 1.
- Outputs: 1 `works` line, 2 `mentions` lines, and 1 `assertions` line. The assertion is `sia1:b4619486191e8a37a9362aef3acde29c`, namespace `doi`, at source path `DOI`, raw and normalized values equal.
- Run counters: `INPUT` 28, `ACCEPTED` 28, `MENTIONS` 47, `ASSERTIONS_DOI` 28, `ASSERTIONS_ORCID` 2, `PUBLISHED_ASSERTIONS` 30 [X-CROSSREF-DEMO `lines`, `namedOutputs`, `counters`].

**Step 3: J03 in identifier run IR-S1 (`2026-10-03-raw-s1__crossref-doi-cohort-2026-11-04`, `REAL_SAMPLE_DERIVED`).**
- Gates: the DBLP S1 run through `openDblpExtractEvidenceAccepting`, with the identifier evidence-class set, which includes `REAL_RAW_EXTRACT` [JOBS:847]; the Crossref run through `openIdentifierUpstream` as `CROSSREF` [JOBS:841].
- Two observations of the normalized DOI are emitted, each twice: as `O␀doi␀10.1145/154630.154641␀<observationId>` for the index, and as `C␀<observationId>` for collision detection [JOBS:889].
  - `eio1:97a1ff0733952e36cad931124b12fc53`: DBLP, origin `WORK_FIELD`, path `sourceUrls[1]`, policy `dblp-slice-v2`.
  - `eio1:5ab1f116c28ac11eea8e8bcc72ce7a98`: Crossref, origin `SOURCE_ASSERTION`, from the `sia1` above, policy `crossref-slice-v1`.
- IR-S1 J03 counters: `INPUT` 62 (`INPUT_DBLP_WORKS` 32 plus `INPUT_SOURCE_ASSERTIONS` 30), `OBSERVATIONS_DOI` 52, `OBSERVATIONS_ORCID` 15, `PUBLISHED_OBSERVATIONS` 67, `REJECTED` 0 [X-ENRICH `identifierRuns.IR-S1`].

**Step 4: J04.**
- Family G groups the two observations under scope `(doi, 10.1145/154630.154641)`, giving group `eig1:884519a751388d42df444d5fb4797056`, `memberCount` 2, `subjectCount` 2, `crossSource` true, not oversize.
- No conflict touches the work.
- IR-S1 J04 counters: `GROUPS` 26, `GROUPS_CROSS_SOURCE` 26, `VALUE_KEYS` 41, `SINGLE_SUBJECT_KEYS` 15, `CONFLICT` 0, `EMITTED_PAIR` 0 [X-ENRICH].

**Step 5: the 4H field comparison of the DOI-joined pair** (policy `dblp-crossref-field-comparison-v1`) [X-ENRICH `measurement.works`]:

| Field | DBLP | Crossref | Class |
|---|---|---|---|
| year | 1993 | 1993 | `REPEATED` |
| title | normalized-title hashes differ | | `CONFLICTING` |
| venue | present | present | `NOT_COMPARABLE` (venue IDs hash different source strings) [POL-FIELD §5.3] |
| recordType | `inproceedings` | `proceedings-article` | `REPEATED` |
| authorCount | 2 | 2 | `REPEATED` |
| orcidSet | empty | empty | `BOTH_ABSENT` |

The work's profile is `CONFLICTING`. Under separation rule S1, DOI equality is the only pairing rule, and a field disagreement never vetoes or confirms the pair [JOBS:854].

**The ORCID claim, by reference only.** Its path is tracked in record 22 §3.3 and is not repeated with values here [4K/22 §3.3].
- **J02 ORCID:** the registered projection gives one `claims` line (orcid-work-claim-v1) [4K/22 §3.4 F-11, F-12].
- **J03:** the claim has DOI status ONE and a joinable DOI, so it is indexed as one `orcid-doi-index` line. That line's `claimLineSha256` is the hash of the J02 claim line [JOBS:1061-1065].
- **J04:** one `orcid-doi-listings` record per DOI key. Its listing member carries `indexLineSha256`, the hash of the index line. In the counting run IR-S1-CR-O the listing attaches to an existing C5 group of two members (DBLP and Crossref) without changing its group ID [JOBS:1069-1070] [4K/22 §3.4 per-run table].
- **Reference:** the claim is identified by claim index 0 of [X-ORCID-CLAIMS], the projection's record ordinal 1 and put-code ordinal, the J02 run ID and the J04 group ID [4K/22 §3.3].

## 4. Trace 2: one DBLP work through J01, J07, J08, J09 and the Spark reader

The traced work is the S2 inproceedings record `conf/igarss/ChenHW17` (year 2017, DOI `10.1109/igarss.2017.8127922`). Its three authors carry no ORCID: each authorship has empty `sourceAuthorIds` in the exported `works` row [FX-S2-WORKS-2017]. The Spark reader spec names it as its traced example (`GraphExportReaderSpec.scala:677`).

**Step 1: J01 (S2, `REAL_RESERIALIZED`).**
- Input: `datasets/samples/dblp-real/dblp-real-sample.xml` (3,513 bytes) [X-GRAPH S2].
- One framed record is accepted. Map key `W|dblp:conf/igarss/ChenHW17`; outputs one `works` line and three `mentions` lines with mention IDs `mnt1:127334e7f24d8d50ca5b4c1c2b45d4a4` (position 0), `mnt1:c787b8174b7cddb3fe877737a62b493d` (1) and `mnt1:14af081080bd78e4a7b776412f97b239` (2) [FX-S2-WORKS-2017].
- S2 run counters: `PUBLISHED_WORKS` 10, `PUBLISHED_MENTIONS` 25 [X-GRAPH S2 `upstreamCounters`].

**Step 2: J07.**
- Map key `dblp:conf/igarss/ChenHW17`; exactly one work per key.
- Outputs: one `teams` line (publication-team-v1, `teamSize` 3, mention IDs in author order) and three `authorships` lines (authorship-v1, positions 0 to 2, with `researcherId`, `resolution` and `confidence` null) [FX-S2-TEAMS-2017] [FX-S2-AUTH-2017].
- S2 counters: `TEAMS` 10, `TEAMS_SOLO` 5, `TEAMS_ZERO_AUTHOR` 0.
- The driver's pair budget is Σ n(n−1)/2 = 38 [X-GRAPH S2] [JOBS:100].

**Step 3: J08.**
- Keys are `dblp:conf/igarss/ChenHW17|mentionIdA|mentionIdB`, with the IDs in canonical order and positions following their mentions. Partitioning is on the work ID alone [JOBS:108-109].
- The three pairs (3 = 3·2/2) are (position 0, position 2), (0, 1) and (2, 1). The last shows a position pair that follows mention-ID order, not position order [FX-S2-PAIRS-2017].
- S2 counters: `EMITTED_PAIR` 38, `DUPLICATE` 0; completion `pairBudget` = `emittedPairs` = 38 [X-GRAPH S2].

**Step 4: the DBLP run commit.**
- The atomic rename to `run-completion.json` names the SHA-256 of the three job completions [JOBS:264].
- The J09 manifest records this upstream: run `run-0000000000000000000000004a020d01`, snapshot `2026-10-03` [FX-S2-MAN `run.upstream`].

**Step 5: J09.**
- Gate: `openDblpRunForExport` [JOBS:1393-1400].
- Map keys for this work: `dblp:conf/igarss/ChenHW17␀1␀` (work), `…␀2␀` (team), `…␀3␀<position, 10 digits>` (authorships) and `…␀4␀mentionIdA␀mentionIdB` (pairs). `WorkScopePartitioner` sends all of them to one reducer, and `GraphExportReducer` checks the work scope: one work, one team, exactly `teamSize` authorships, and exactly n(n−1)/2 pairs [JOBS:1413-1417].
- The rows are written unchanged to `works/year=2017/part-r-00000` (1 row, 2,715 bytes), `teams/year=2017/…` (1 row), `authorships/year=2017/…` (3 rows) and `pairs/year=2017/…` (3 rows). Each file is listed in the manifest with its size and SHA-256 [FX-S2-MAN `content.tables`, `run.files`].
- S2 manifest counts: `workNodeCount` 10, `mentionNodeCount` 25, `authoredEdgeCount` 25, `mentionPairEdgeCount` 38, `isolatedMentionCount` 5, `zeroAuthorWorkCount` 0. Also `level` `MENTION`, `matchDecisions` `NONE` and export policy `graph-export-v1` [FX-S2-MAN].
- The pinned export run is `run-0000000000000000000000004a020e01` [FX-S2-PROV].

**Step 6: Spark.** `GraphExportReader.open(spark, exportRoot)` (`GraphExportReader.scala:251`) runs its six fail-closed stages:
1. the manifest;
2. the layout by name listing;
3. the per-file byte count and SHA-256, read once through `binaryFiles` on listed paths only;
4. row decoding with the `core212` codecs and the mention-level check;
5. per-partition counts;
6. cross-table checks.

The only driver-returning action is `count()` (`GraphExportReader.scala:26-72`). It returns `ValidatedExport` with RDDs of `WorkRecord`, `AuthorshipRecord`, `PublicationTeam` and `CoauthorPairCandidate` (`GraphExportReader.scala:159-167`). The spec test "S2 traced example dblp:conf/igarss/ChenHW17: 1 work, 3 mentions, 3 mention-pair edges" asserts:
- one work;
- the three (position, mention ID, year 2017) authorship triples;
- exactly the three expected pairs, compared both ways with `subtract` (`GraphExportReaderSpec.scala:677-706`).

This test ran in `sparkAnalytics` under gate r12, 97 tests passed [GATE-r12]. The 4K-0 repair bounded the reader to the listed byte count + 1 per file, and its test target was exactly `works/year=2017/part-r-00000`, listed at 2,715 bytes [4K/04].

## 5. The three external sources

Course HQ item 1 allows DOI-selected subsets of OpenAlex, Crossref and ORCID, provided the project describes the selection, the integration, the matching rules, the actual coverage, what each source adds to DBLP, and how missing or conflicting data is handled [HQ-1]. The join key for all three is the normalized DOI under `source-identifier-normalization-v1`: `TextNormalization.lexicalDoi` succeeds with `hasDoiShape` and the result is a token (`modules/core/src/main/scala/scholarchain/domain/SourceAssertions.scala:278-298`). The DBLP side uses the same comparison key, from J01 rule R3 [JOBS:88].

**Every figure is "by construction".** All three subsets were selected from the DOIs of the same tracked DBLP samples. Agreement is therefore not a match rate, coverage of DBLP, or linkage yield [JOBS:851] [X-IDDEMO `notLinkageYield`] [4K/22 §3.4].

### 5.1 OpenAlex (J02 in 4C; J03/J04 in 4D; candidate run in 4E)

- **Selection.** One bounded, keyless API pilot. It took the DOIs of S2's direct `<ee>` children matching `^https://doi.org/(10\.\d{4,9}/\S+)$`, in first-seen order and deduplicated, with at most 10. That gave 5 DOIs (5 `ee` values were not DOIs). Each DOI was fetched with a fixed `select` list. `abstract_inverted_index` was never requested [SP-PILOT `input`, `providers.openalex`]. The real evidence is these 5 records only [JOBS:366].
- **Integration.** J02 maps works, mentions, provider ID assertions (11 namespaces), institutions, topics and mention-institution and work-topic associations [JOBS:440-493]. J03 indexes `doi`, `openalex-work`, `orcid` and `openalex-author` [JOBS:906]. The candidate run accepts only DBLP plus OpenAlex [JOBS:1120].
- **Missing data.** A missing optional field is counted as a field tally, never silently defaulted [JOBS:451-481]. `venueId`, `arxivId` and `abstractTextRef` are always None [JOBS:484]. An abstract, if present, is counted `ABSTRACT_NOT_PROCESSED` and not stored [JOBS:478].
- **Conflicts.** Differing bundles under one work ID all go to `conflicts`, and nothing of that work is published [JOBS:524]. Several distinct ORCID candidates on one mention are tallied `MULTI_ORCID_CANDIDATE`, and none is chosen [JOBS:467]. In J04 such a mention becomes a `MULTIPLE_VALUES_ON_SUBJECT` conflict, a review signal and not an identity decision [4D/29].
- **Observed contribution.** J02 over the 5 records [X-OA-DEMO `counters`, `lineCounts`, `fieldTallies`]:
  - 5 works and 19 mentions;
  - 132 assertions: 16 OpenAlex author IDs, 32 ORCID, 20 ROR, 20 institution, 20 topic, 10 DOI, 10 work, 4 MAG;
  - 40 associations, 6 institutions and 14 topics;
  - 4 `MULTI_ORCID_CANDIDATE`;
  - 0 rejects.

  The join with DBLP S2 in the identifier demonstration [X-IDDEMO]:
  - **5 DOI groups**, each joining one DBLP S2 work with one OpenAlex work. Unit: J04 groups. 5 of 5 OpenAlex works, and 5 of the 5 S2 works with a valid DOI [4G/38 §3.1 D7];
  - 1 cross-source ORCID group;
  - 4 `MULTIPLE_VALUES_ON_SUBJECT` conflicts, all on OpenAlex mentions;
  - J03 `INPUT` 142, `PUBLISHED_OBSERVATIONS` 74.

  The candidate demonstration over the same samples produced 24 candidates (19 mention, 5 work) [X-CAND-A `summary`] [4E/36 §2]. No per-field enrichment comparison was defined for OpenAlex (the 4H policy covers Crossref only), so **OpenAlex's field-level contribution to DBLP is not measured**.

### 5.2 Crossref (J02 in 4G; J03/J04 join and measurement in 4H)

- **Selection.** The 33-DOI cohort described in Trace 1, Step 0 [4G/38 §3.1 D11-D15]. All 33 DOIs were requested in one batch [4H/12 §3 FC-5].
- **Integration.** J02 `crossref-slice-v1` maps DOI, first title, first `container-title` (as the venue), `type`, the `issued` year, authors and their ORCID and ROR assertions. Read-only and not-requested keys are counted only [JOBS:686-708]. J03/J04 read Crossref through `openIdentifierUpstream`. The candidate run still refuses Crossref [JOBS:721] [JOBS:849].
- **Missing data.** The year comes only from `issued.date-parts[0][0]`, with no fallback. `published-*` years are compared and counted (`YEAR_CONFLICT_*`, `YEAR_ONLY_IN_PUBLISHED_DATES`), never used [JOBS:709]. ISSN and ISBN are counted losses [JOBS:696]. At the join, absence is a class of its own: `NEW`, `DBLP_ONLY` or `BOTH_ABSENT` [POL-FIELD §5.2].
- **Conflicts.** Differing bundles for one work ID go to `conflicts` [JOBS:713]. At the join, a field difference is `CONFLICTING`, and a pair the rule cannot compare is `NOT_COMPARABLE`. Neither vetoes the DOI pair (S1), and abstentions stay visible (S7) [JOBS:854-860]. DOI join conflicts (J5): 0 [X-ENRICH `measurement.J5`].
- **Observed contribution.** The two kinds of figure below are kept separate.

**(a) Acquisition: Crossref DOI lookups.**

| Figure | Unit | Numerator | Denominator | Evidence |
|---|---|---|---|---|
| Matching DOI responses kept | DOI | **28** | 33 cohort DOIs | `accounting.records_kept` [CR-META]; 28 `RECORD_KEPT` lines [CR-PROV]; [4G/38 §3.2 C1] |
| NO_MATCH | DOI | 5 (all from rejected DBLP `data` records) | 33 | `accounting.no_match` [CR-META]; [4G/38 §3.2 C2] |
| J02 accepted | record | 28 | 28 kept | `crossref-r1` `ACCEPTED` = `INPUT` [4G/38 §3.2 C8] |

This is acquisition, not enrichment.

**(b) Work-level enrichment findings (4H).** Unit: distinct DBLP work IDs in J1, the works with a DOI-equal Crossref work. |J1| = 28: 4 in IR-S2 and 24 in IR-S1. One further DOI-bearing S2 work is `NOT_QUERIED`, because its DOI was the pilot DOI excluded from the cohort [X-ENRICH `measurement.partition`] [4H/12 §2]. Per-field class counts, each summing to 28 except `orcidSet` [X-ENRICH `measurement.fieldClassCounts`]:

| Field | NEW | REPEATED | CONFLICTING | DBLP_ONLY | BOTH_ABSENT | NOT_COMPARABLE |
|---|---|---|---|---|---|---|
| year | 0 | 22 | 5 | 1 | 0 | 0 |
| title | 0 | 21 (7 exact, 14 after fold) | 7 | 0 | 0 | 0 |
| venue (presence only) | 4 | 0 | 0 | 0 | 6 | 18 |
| recordType | 0 | 17 | 0 | 0 | 0 | 11 |
| authorCount | 0 | 16 | 0 | 0 | 12 | 0 |

- **`orcidSet`** is a set per work, so its counts do not sum to |J1|. The mutually exclusive work counts are {BOTH_ABSENT} 21, {DBLP_ONLY} 6 and {REPEATED, DBLP_ONLY} 1, for a total of 28 [4H/12 §4].
- **Totals over F_total** (year, title, recordType, authorCount, orcidSet), as set unions of works: at least one new value 0; at least one repeated value 28; at least one conflicting value 12. With venue presence added, "at least one new value" is 4 [X-ENRICH `measurement.totals`] [POL-FIELD §7.2].
- **Profiles** (each work counted once): over F_total, CONFLICTING 12, NEW 0, REPEATED 16, NONE 0; with venue presence, CONFLICTING 12, NEW 2, REPEATED 14, NONE 0 [X-ENRICH `measurement.profiles`].

In words: on these 28 works, Crossref supplied a venue for 4 works where the stored DBLP record had none. It repeated most years, titles, types and author counts. It disagreed on 5 years and 7 titles, and it supplied no ORCID that DBLP lacked.

### 5.3 ORCID (pilot in 4I; J02 and J03/J04 in 4K)

- **Selection.**
  - The anchor DOIs are the 29 DOIs of the DOI-bearing accepted S1 and S2 works.
  - From 57 distinct iDs asserted on the five pinned inputs, 14 are eligible. The two 4I pilot slots are excluded (K-3e(i)), leaving a cohort of 12 iDs [SEL-ORCID docstring] [4K/22 §3.4 F-1-F-3].
  - The eligible (iD, anchor DOI) pairs number 12, over 7 of the 29 anchor DOIs. Each pair rests on a DBLP author assertion [4K/22 §3.4 F-4] [MANIFEST-SCHEMA:530].
- **Integration.**
  - J02 turns one public works list into one claim per work summary. A claim is a provider-stated listing, never an identity or authorship statement [JOBS:740].
  - J03 indexes only claims with DOI status ONE and a joinable DOI. J04 attaches one listing record per DOI key, and never adds it as a group member or conflict subject. The holder iD is provenance only and is never an `orcid` observation [JOBS:1061-1070] [4K/24 §4.1 R-3, R-4].
  - The 4I pilot closed G2-W for the observed works-summary shape. G2-R stays open [4I/20].
- **Missing data.**
  - DOI status NONE, MALFORMED, CONFLICT and redacted DOIs are counted, never indexed [JOBS:1062].
  - An empty works list is counted `EMPTY_WORKS_LIST` and recorded as unresolved [JOBS:794].
  - An identifier not retrieved by acquisition is "unresolved acquisition", never "not listed" [4K/22 §3.4 categories].
- **Conflicts.**
  - Differing bundles under one holder go to `conflicts` [JOBS:763].
  - A year disagreement is `DIFFERS`, not `CONFLICTING` (OJ-2).
  - Two holders on one DOI never create a conflict (R-3) [4K/24 §4.1, §4.2].
- **Observed contribution.** Each row gives the evidence that record 22 §3.4 names for it. The figures were produced by the coverage producer, whose output stays in untracked run trees, and were recomputed by test-engineer's checker [4K/22 §3.3, §3.4]. The acquisition rows come from the tracked dataset manifest:

| Figure | Unit | Value | Evidence (row) |
|---|---|---|---|
| Attempted requests | request | 2 of 12 | `execution.accounting.attempted` [MANIFEST:911] (F-5) |
| Recorded iDs | iD | 1 of 12 | `execution.accounting.ok_recorded`; outcome `records.ok_recorded` [MANIFEST:908-911] (F-6) |
| Stopped iDs (`BODY_OVER_CAP`) | iD | 1 of 12 | `execution.accounting.stopped`; outcome `records.stopped` [MANIFEST:909-911] (F-7) |
| Skipped iDs (`AFTER_STOP`) | iD | 10 of 12 | `execution.accounting.skipped`; outcome `records.skipped` [MANIFEST:910-911] (F-8) |
| Cap-excluded iDs | iD | 0 of 12 | `execution.accounting.tracked_cap_excluded` [MANIFEST:911] (F-9) |
| **Eligible pairs listed as the holder's own DOI** | (iD, anchor DOI) pair | **1 of 12** | the §9.1 pair states over the manifest, sidecar and listings (F-18) |
| **Pairs unresolved by acquisition** | pair | **11 of 12** (1 stopped, 10 skipped) | manifest outcomes mapped to pairs (F-10); §9.1 states `PAIR_NOT_RETRIEVED` (F-18) |
| J02 claims | claim | `CLAIMS` 1, `PUBLISHED_CLAIMS` 1 | J02 counters (F-12) |
| Index-eligible claims | claim | 1 of 1 | J03 `ORCID_CLAIMS_INDEXED` (F-14) |
| Anchor DOIs with a listing | anchor DOI | 1 of 29 | J04 `orcid-doi-listings` parts in IR-S1-CR-O (F-16) |
| Year classes | (listing, source) | DBLP REPEATED 1; Crossref REPEATED 1; OpenAlex `SOURCE_NOT_IN_RUN` 1 | the listings of k(d), with the `observations` and `works` parts of c(d, s) (F-22) |
| Newly supplied years | listing | 0 of 1 | same as F-22 (F-23) |
| Conflicts on the key | J04 conflict | 0 | record 22 §3.4, "J04 conflicts on the key" |

The joined claim adds source evidence only: a provider-stated listing of the anchor DOI, its year (repeated), and the provider-stated provenance kinds. It supplies **no new bibliographic value and no conflict**. Because the cohort was selected from DBLP and Crossref assertions, this holds by construction. It is not independent corroboration, and it is **not ORCID coverage of DBLP** [4K/22 §3.4].

## 6. Measured graph samples

Course HQ item 2 allows a DBLP subset below 1,000,000 coauthor edges, provided the project reports the actual works, authors and edges [HQ-2]. In every row below, "mentions" are author slots and "mention pairs" are candidate coauthor pairs within one work. **Neither is a researcher count or a coauthor-edge count.** The temporal weighted coauthorship graph is Phase 6, and researcher identity is Phase 5 [4G/38 §4].

| Sample | Evidence class | Works | Mentions | Mention pairs | Other measured counts | Evidence |
|---|---|---|---|---|---|---|
| S2, J01 to J08 and J09 | REAL_RESERIALIZED | 10 | 25 | 38 | isolated mentions 5; zero-author works 0; largest team 7 | [4G/38 §4]; [4J/39 §3]; [FX-S2-MAN]; [X-GRAPH S2 `teamSizeHistogram`] |
| S1, J01 to J08 and J09 | REAL_RAW_EXTRACT | 32 (of 40 records) | 43 | 239 | isolated 13; zero-author 15; largest team 22 | [4G/38 §4]; [4J/39 §3]; [FX-S1-MAN]; [X-GRAPH S1 `teamSizeHistogram`]; [X-DBLP-RAW `J07`, `records`] |
| k=500 re-cut, J01 to J08 | REAL_RAW_EXTRACT | records read 3,027, 0 rejected | 4,899 | 6,236 | largest team 18; largest expansion 153 | [4F/45] |
| k=1000 re-cut, J01 to J08 | REAL_RAW_EXTRACT | records read 6,027, 0 rejected | 10,612 | 13,990 | largest team 29; largest expansion 406 | [4F/45] |
| k=2000 re-cut, J01 to J08 | REAL_RAW_EXTRACT | 12,027 | 21,387 | 32,287 | largest team 37; largest expansion 666; zero-author 2,779 | [4F/46]; [4G/38 §4] |
| Crossref J02 | REAL_API_SAMPLE | 28 | 47 | — (J02 makes no pairs) | | [4G/38 §4] |
| OpenAlex J02 | REAL_API_SAMPLE | 5 | 19 | — | | [X-OA-DEMO] |

The two SYNTHETIC J09 inputs are not real samples and are listed only for completeness: 8 works, 21 mentions, 71 pairs, and 6 works, 12 mentions, 7 pairs [X-GRAPH].

**Limits of these samples.**
- The k-cuts are first-in-stream prefixes [4G/38 §4].
- S1 and S2 are 40 and 10 records [4G/38 §3.1].
- The k=2000 run is not G1 closure evidence [4F/56 §3].
- None of these is the assignment's recommended 100,000-work integrated run [A:461], which has not been made (§8).

## 7. Multi-size performance evidence

Course HQ item 2 asks for an evaluation of the distributed system's performance at several data sizes [HQ-2]. The existing evidence is the 4F calibration and k-runs [4F/45] [4F/46], summarised in [4G/38 §4]:

| k | Records | Reducers | Run duration | Wall | peakWorkDirBytes |
|---|---|---|---|---|---|
| 500 | 3,027 | 1 | 5.45 s | 6.41 s | 18,064,382 B (17.23 MiB) |
| 1000 | 6,027 | 1 | 9.73 s | 10.67 s | 36,947,893 B (35.24 MiB) |
| 2000 | 12,027 | 1 | 13.46 s | 14.34 s | 76,669,539 B (73.1 MiB) |
| 2000 | 12,027 | 2 | 9.03 s | 9.89 s | 76,671,091 B (73.1 MiB) |

**What it exercises.**
- Three input sizes, k = 500, 1000 and 2000 (k records per publication type and 27 for `mastersthesis`, so 3,027, 6,027 and 12,027 records) [4F/45], through the DBLP chain only (J01, J07, J08).
- REAL_RAW_EXTRACT prefix re-cuts.
- Hadoop local mode in a single local JVM on WSL2.
- Reducer counts 1 and 2 at k=2000, with equal output multisets [4F/46] [4G/38 §4] [JOBS:3].

Every run SUCCEEDED within unchanged bounds: peak 73.1 of 256 MiB, input 5.66 of 32 MiB, pairs 32,287 of 1,000,000 [4F/46]. The linear fit gave run duration 1.168 + 0.00856·k s and peak −0.78 + 0.0360·k MiB. The calibration **missed its frozen 25% band**: the k=1000 peak was 35.24 MiB, −38.0% against the predicted 56.8 MiB. The frozen rule then selected k=2000 [4F/45].

**What it does not show.**
- Distributed execution, EMR or multi-node scaling.
- Elasticity.
- Any job other than J01, J07 and J08 at those sizes.
- Behaviour near the 100,000-work target.

4G recorded that local WSL2 timing does not predict EMR and that no 4G performance run was made [4G/38 §4]. Course HQ item 2's distributed-performance element is therefore open (§8, row 7).

## 8. Reconciliation of outstanding items

**Source codes:**
- **(i)** instructor requirement (assignment line);
- **(ii)** Course HQ clarification (item);
- **(iii)** project-selected target;
- **(iv)** project residual (ledger row R1 to R15 of [LEDGER]).

**Buckets:**
- **(A)** closable locally and offline;
- **(B)** depends on Phase 5 identity decisions;
- **(C)** needs an authorized scale or cloud run.

Owners follow `docs/agents.md`. Status is at `b0b05c77`, with the ledger rows updated from 4G to 4K. 4G, 4H, 4I/I6 and 4J were pushed earlier (`cd53f45`, `aa91958`, `cf8bc89` and `c356db2`, `27ec567`) [4K/24 §6], and 4K is committed and pushed at `b0b05c77`.

| # | Item | Source | Status | Genuine gap? | Deliverable, owner, dependency, smallest closing action | Bucket |
|---|---|---|---|---|---|---|
| 1 | At least three additional datasets, one normalizer each | (i) [A:437] [A:1131]; (ii) HQ-1; (iv) R1, R2 | OpenAlex (4C), Crossref (4G), ORCID (4K) J02 normalizers exist, each accepted within its scope (§1.1) | No, within the HQ-1 subset allowance | — | — |
| 2 | **OpenAlex abstracts and venue** | Abstracts: (i) [A:1133]. Venue: (iv) R3; the nearest assignment text is [A:1132] and the OpenAlex row at [A:442] | Abstracts were never requested in the pilot. J02 counts `ABSTRACT_NOT_PROCESSED` and stores nothing. OpenAlex `venueId` is None [SP-PILOT] [JOBS:478] [JOBS:484] | Yes | Deliverable: an accepted human decision ("count, do not store") or an abstract-reference contract plus an OpenAlex venue mapping. Owners: human (decision); domain-engineer (contract); hadoop-engineer (J02). Dependency: the abstract-handling decision named in R3 (Crossref abstracts are excluded by license). Smallest action: the human records the decision. Real abstract evidence would need a new acquisition (C) | A |
| 3 | **arXiv and Semantic Scholar identifiers** | (i) [A:1137] [A:2222]; (iv) R4 | No namespace and no source [4D/27 §2] | Yes | Deliverable: an accepted out-of-scope decision, or a source with a namespace and a real sample. Owners: human; then dataset-engineer, domain-engineer and hadoop-engineer. Smallest action: the human's portfolio decision | A (decision); C (if a source is acquired) |
| 4 | **Wider REAL_RAW_EXTRACT use** | (iv) R7 | Partly closed: identifier runs accept it since 4H (H-2) and J09 since 4J. The candidate run and the public `openDblpExtract` still refuse it [JOBS:847] [JOBS:856] | Only if candidate runs over raw extracts are wanted | Owners: human (decision); hadoop-engineer and test-engineer. Smallest action: a human decision to accept the current boundary as a residual | A |
| 5 | **J09 researcher level** | (i) [A:1158] [A:2240]; (iv) R6 | The mention-level export is done (4J). There is no researcher-level export [JOBS:1360] | Yes | Owners: hadoop-engineer (J09), domain-engineer (export contract, both build variants) and spark-engineer (reader). Dependency: Phase 5 match decisions. Action: none in Phase 4 | B |
| 6 | **Venue and affiliation blocking; distinct-researcher counts** | (i) [A:1141]; (ii) HQ-2 ("authors"); (iv) R5 (G-4E-1) | `blocking-key-v1` emits neither venue nor affiliation [JOBS:1332]. Authors are counted as mentions only (§6) | Yes | Deliverable: `blocking-key-v2`; researcher counts after Phase 5. Owner: entity-resolution-engineer (policy), then domain-engineer. Dependency: Phase 5 match semantics | B |
| 7 | **Multi-size performance** | (ii) HQ-2 | Local single-JVM measurements at three sizes exist (§7). No distributed run | Yes, for distributed performance | Deliverable: an experiment manifest and immutable raw results at several sizes on EMR. Owners: experiment-engineer, with infra-engineer and deploy-engineer. Dependencies: row 8; human cost approval under HQ-3 | C |
| 8 | **EMR smoke script and S3 output prefixes** | (i) [A:1169] [A:2207]; (iv) R9 | No script. S3 prefixes are "Not set. Local paths only" [JOBS:20] [JOBS:383] | Yes | Deliverable: a reviewed Terraform plan and smoke script (infra-engineer, Phases 12-13), and S3 prefix parameters in the drivers (hadoop-engineer). Execution is a human-gated deploy (deploy-engineer) | A (authoring); C (plan, apply and run) |
| 9 | 100,000-work integrated run | (i) an instructor-recommended minimum [A:459-461], not a Phase 4 gate item [A:1189-1198]; a smaller final scale needs instructor approval and a written limiting factor [A:467]. (ii) HQ-2 permits fewer than 1,000,000 coauthor edges and states no works figure. (iv) R8 adopts it as a project target. The human's order for this report called it project-selected; the assignment text makes it an instructor recommendation that the project adopted as a target | Not run. Largest run 12,027 records. Prerequisites open: R-4J-A-1 (both sides), F-6, the human's scale decision, cache access [4K/04] [4J/39 §6] | Yes, as a project target | Owners: hadoop-engineer (R-4J-A-1), spark-engineer (F-6), human (scale decision). Smallest action: the human decides whether to keep the target or seek instructor approval for a smaller final scale [A:467] | C |
| 10 | **Representative maximum team size, largest pair expansion, largest blocking group** | (i) [A:1155] [A:1172]; (iv) R10 | Observed values are reported: team 37 and expansion 666 at k=2000 (§6). The largest blocking group is 2 members, in the 4E real-sample demonstration [X-CAND-A `largestBlockPerLevel`] [4E/36 §2]. Not representative | The report items are met with observed values. Representativeness is a gap | Owner: hadoop-engineer, from the row 9 run | C |
| 11 | **G1 parser residue** | (i) [A:2243]; (iv) R11 | Scoped: `rel` and `multiline_title` are open; other shapes are closed for the 40 tracked raw records only [4F/56 §3] | Yes | Owners: dataset-engineer and hadoop-engineer. Smallest action: a bounded dump read, or the human's acceptance of the residual | C (or A as an accepted residual) |
| 12 | **Combined job graph and partition table** | (i) [A:1172] [A:2194]; 4K (A) 3 | **This report supplies them** (§1.1 to §1.3), subject to review | Closes on review | documentation-engineer; code-reviewer | A |
| 13 | **No-shared-state statement** | (i) [A:1164]; 4K (A) 3 | **This report supplies the statement** from code inspection (§2). No test exists | The test is a gap | Deliverable: a test. Owner: test-engineer (`tests/**`) or hadoop-engineer (module test). Smallest action: a scan-based spec over the main sources | A |
| 14 | Course HQ item 1 per-source description; item 2 actual counts and small-sample limits | (ii) HQ-1, HQ-2 | **This report supplies them** (§5, §6), subject to review | Closes on review | documentation-engineer | A |
| 15 | **Final integrated Phase 4 code review** | (i) [A:1198]; (iv) R15 | Not done. Only per-slice APPROVE verdicts exist (for example [4H/09], [4K/22 §5], [4J/39 §4]) | Yes | Deliverable: an APPROVE over the Phase 4 job graph. Owners: code-reviewer, then human acceptance. Dependency: the ledger says "after R1, R2, R6, R8 and R9 or accepted residuals". R1, R2 and R6 (mention level) are done | A |
| 16 | **R14 carried defects** | (iv) R14 | Open, each with its owner. F7 and F8 closed in 4F; the 4J item N-1 (bounded Spark reads) closed in 4K-0 [4K/04]. Still open include: 4B2 R1 and R3; 4D L3; RR-4E-1; the 4E Unicode LOW (test-engineer); the BK §2 wording LOW (entity-resolution-engineer); 4C L1 and L3; F5; the `.gitignore` `__pycache__` rule (build-engineer); the 4G stale `CrossrefTextRepairSpec` wording; the stale review rule still at [JOBS:873] (hadoop-engineer); the 4K final-review Info items N-1 and N-2 (JOBS.md wording; open, unrelated to the 4J N-1) [4K/22 §5]; two dataset-manifest Info notes [4K/24 §2]; the unexplained first-run failure of `DblpFinalizationBreachAdversarialSpec` (test-engineer) [4I/20 §7]; H-C (1) to (7) [4J/36] [4F/56 §4.3] [4G/38 §2] [4H/12 §3] | Yes | Each owner repairs, or the human accepts the item as carried | A |
| 17 | **Remaining restricted-copy dispositions** | 4K and 4I retention records | By category: gate replay and frozen copies holding the holder iD; raw logs over 1 MiB kept outside Git; ignored build output (run trees of test runs); session scratchpad, task outputs and transcripts; the 4I after-exit items the human controls [4K/24 §5] [4I/20 §4] | Yes (decisions) | Owner: human. Smallest action: keep excluded or delete, one decision per category | A |
| 18 | Ratification of 4K rulings R-1 to R-10 and policy choices OJ-1 to OJ-9 | 4K records | Closed: ratified by the human's 4K acceptance order (2026-11-08; not in tracked evidence at the checkpoint). Record 24 had listed them for ratification [4K/24 §4] | No | — | — |
| 19 | Larger OpenAlex sample; more ORCID evidence (G2-R) | (iv) R13; [4I/20] | 5 OpenAlex records. ORCID: 1 recorded iD. More needs a cap decision and a new batch [4K/22 §7 (C)] | Yes | Owners: dataset-engineer and human (acquisition orders) | C |
| 20 | Acquisition readiness | (iv) R12 | Validator global exit 3; all four sources BLOCKED (dblp 1, openalex 23, crossref 27, orcid 30) [4K/24 §2] | Governance | Owners: human and dataset-engineer. Changes only by an ordered decision | A (decision); C (if acquisition follows) |
| 21 | AWS spend under $25 (a recommendation), billing alerts, cost monitoring and shutdown after use | (ii) HQ-3 | No cloud stage started. Recommendations are recorded [4G/38 §4] | Not yet applicable | Owner: infra-engineer (Terraform budgets and alarms), with human approval | C |
| 22 | Use of J04, J05 and J06 records (including ORCID listings) by Phase 5 | (iv) ledger Phase 5 note; [JOBS:943] [JOBS:1124] | An entity-resolution-engineer consult is required first | Yes | entity-resolution-engineer | B |
| 23 | Phase 4 gate checks other than review: real MapReduce jobs, record boundaries, pair generation, counters and rejects, repeatability, provenance, adversarial cases | (i) [A:1191-1197] | Shown per slice in local mode. Gate r12: `sbt check` exit 0 with contractTests 912, core 1737, core212 1737, hadoop 1900, sparkAnalytics 97, 1 known canceled test [GATE-r12] | No (local) | — | — |
| 24 | **J09 enrichment tables (topic, institution, other selected enrichment)** | (i) [A:1158] | J09 reads exactly one DBLP run and exports only its `works`, `teams`, `authorships` and `pairs` tables; venues are not read, and no J02 output is an input [JOBS:1364] [JOBS:1380-1389] | Yes | Deliverable: partitioned topic, institution and other selected enrichment tables for Spark, or an accepted residual. Owners: hadoop-engineer (J09), domain-engineer (export contract, both build variants), spark-engineer (reader); entity-resolution-engineer if the tables are attached to DBLP works. Dependency: a human scope decision; attachment to DBLP works needs the entity-resolution-engineer consult [JOBS:943]. OpenAlex topics, institutions and associations already exist as tracked J02 outputs [JOBS:380] [4F-BASE `openalex-r1`], but only for the 5 pilot records. Smallest action: the human decides whether the tables are required in Phase 4 | A (the decision, and tables keyed by source ID built from the tracked J02 outputs); B if the tables are attached to DBLP works through J04 DOI groups, which needs an entity-resolution-engineer consult first [JOBS:943] (row 22); a larger sample is row 19 (C) |

## 9. What controls local Phase 4 completion

This section is the report's reading of the ledger and the 4K reconciliation [LEDGER R15] [4K/22 §7] [4K/24 §6]. It is not a decision.

**Items that can run in parallel.** These have no dependency on one another, and all are bucket A:
- the R14 owner repairs (row 16);
- the no-shared-state test (row 13);
- the human scope decisions on rows 2, 3, 4, 11 (if accepted as a residual) and 24;
- the restricted-copy dispositions (row 17);
- the review of this report (rows 12 and 14).

**The single item that gates local completion** is the final integrated Phase 4 code review, R15 (row 15). The ledger makes it depend on R8 (the 100,000-work run) and R9 (the EMR smoke script), or on their acceptance as residuals. Both are bucket C. So, on the local, offline path, R15 can start only after the human records which bucket-B and bucket-C items are accepted residuals for Phase 4. The bucket-A items above should land first, or be accepted as carried, so that the review covers the final tree. Bucket-B items move to Phase 5 by the ledger's own note [LEDGER]. Bucket-C items need authorized scale, acquisition or cloud work, under the human gates in `CLAUDE.md`.

**Decisions the evidence shows are pending for the human:**
1. Which items in rows 5 to 11, 19, 20 and 24 are accepted as Phase 4 residuals (the precondition for R15). Deferring a row whose source is (i) or (ii) moves it to a later phase; it does not discharge the requirement. For the 100,000-work run (row 9), a smaller final scale needs instructor approval and a written limiting factor [A:467].
2. OpenAlex abstracts and venue: store, or accept counting (row 2).
3. arXiv and Semantic Scholar: out of scope, or a source (row 3).
4. REAL_RAW_EXTRACT for the candidate run: keep the current boundary, or extend it (row 4).
5. One disposition per restricted-copy category (row 17).
6. Whether to keep the 100,000-work run as a target, or to request instructor approval for a smaller final scale with a written limiting factor [A:467] (row 9).
7. J09 enrichment tables: add topic and institution tables, or record their exclusion as a residual (row 24).

## 10. Evidence index

### 10.1 Course HQ clarification items, verbatim

The record states that the text was relayed by the human from the instructor's Teams announcement on 2026-11-05, and that direct verification against Teams was not performed [4H/01]. The English renderings in this report are summaries. The source is the Vietnamese text:

> 1. Được dùng các tập con OpenAlex, Crossref và ORCID được chọn theo DOI. Phải mô tả cách chọn dữ liệu, cách tích hợp, quy tắc ghép bản ghi, độ bao phủ thực tế, thông tin từng nguồn bổ sung cho DBLP và cách xử lý dữ liệu thiếu hoặc mâu thuẫn.
>
> 2. Được dùng một tập con DBLP kể cả khi đồ thị có dưới 1 triệu cạnh đồng tác giả. Phải báo cáo số công trình, tác giả và cạnh thực tế, đánh giá hiệu năng của hệ thống phân tán ở nhiều kích thước dữ liệu và giải thích giới hạn của mẫu nhỏ.
>
> 3. Thầy khuyến nghị tổng chi AWS dưới $25 cho toàn dự án. Khi đến bước dùng AWS, cần cấu hình billing alerts, theo dõi chi phí và tắt tài nguyên sau khi dùng. Cảnh báo chi phí không tự chặn chi tiêu.

### 10.2 Paths

Every path below exists at `b0b05c77`. The assignment README is outside this repository and is cited by line. Some entries are background records for the slice history and are not cited inline.

| Tag | Path |
|---|---|
| A:n | `~/cs441-reference/course-project/README.md` at `a139f4a`, line n (outside the repository) |
| HQ-n | Item n of `docs/agent-runs/phase-04/phase-4h/01-course-hq-clarification.txt` (Vietnamese text, relayed by the human) |
| 4H/01 | `docs/agent-runs/phase-04/phase-4h/01-course-hq-clarification.txt` |
| LEDGER | `docs/agent-runs/phase-04/next-slice-4g/03-reconciliation.md` |
| JOBS:n | `modules/hadoop/JOBS.md`, line n |
| GATE-r12 | `docs/agent-runs/phase-04/phase-4k/gates/check-j34-r12/check.summary.txt` |
| 4B1/23 | `docs/agent-runs/phase-04/phase-4b1/23-human-acceptance-order.txt` |
| 4B2/19 | `docs/agent-runs/phase-04/phase-4b2/19-acceptance-package.md` |
| 4B2/20 | `docs/agent-runs/phase-04/phase-4b2/20-human-acceptance-order.txt` |
| 4C/28 | `docs/agent-runs/phase-04/phase-4c/28-dispositions-and-handoff.md` |
| 4C/30 | `docs/agent-runs/phase-04/phase-4c/30-human-acceptance-order.txt` |
| 4C/32 | `docs/agent-runs/phase-04/phase-4c/32-acceptance-clarifications.md` |
| 4D/27 | `docs/agent-runs/phase-04/phase-4d/27-dispositions-and-handoff.md` |
| 4D/29 | `docs/agent-runs/phase-04/phase-4d/29-human-acceptance-order.txt` |
| 4E/09 | `docs/agent-runs/phase-04/phase-4e/09-orchestrator-policy-acceptance.md` |
| 4E/36 | `docs/agent-runs/phase-04/phase-4e/36-dispositions-and-handoff.md` |
| 4E/38 | `docs/agent-runs/phase-04/phase-4e/38-human-acceptance-order.txt` |
| 4F/45 | `docs/agent-runs/phase-04/phase-4f/45-calibration-and-k-decision.md` |
| 4F/46 | `docs/agent-runs/phase-04/phase-4f/46-step5-runs-and-preservation.md` |
| 4F/49 | `docs/agent-runs/phase-04/phase-4f/49-final-integrated-check.md` |
| 4F/54 | `docs/agent-runs/phase-04/phase-4f/54-dispositions-and-handoff.md` |
| 4F/56 | `docs/agent-runs/phase-04/phase-4f/56-human-acceptance.md` |
| 4F-BASE | The eight 4F baseline run directories, each holding `run-manifest.json` and one `job-completion.json` per job: `docs/agent-runs/phase-04/phase-4f/raw/baseline/fixture-r1/runs/snapshot=fixture-synthetic/run=run-4f000000000000000000000000000b01/`; `docs/agent-runs/phase-04/phase-4f/raw/baseline/fixture-r2/runs/snapshot=fixture-synthetic/run=run-4f000000000000000000000000000b02/`; `docs/agent-runs/phase-04/phase-4f/raw/baseline/identifier-r1/runs/snapshot=2026-10-03__api-pilot-2026-11-02/run=run-4f000000000000000000000000000e01/`; `docs/agent-runs/phase-04/phase-4f/raw/baseline/identifier-r2/runs/snapshot=2026-10-03__api-pilot-2026-11-02/run=run-4f000000000000000000000000000e02/`; `docs/agent-runs/phase-04/phase-4f/raw/baseline/openalex-r1/runs/snapshot=api-pilot-2026-11-02/run=run-4f000000000000000000000000000c01/`; `docs/agent-runs/phase-04/phase-4f/raw/baseline/openalex-r2/runs/snapshot=api-pilot-2026-11-02/run=run-4f000000000000000000000000000c02/`; `docs/agent-runs/phase-04/phase-4f/raw/baseline/real-r1/runs/snapshot=2026-10-03/run=run-4f000000000000000000000000000a01/`; `docs/agent-runs/phase-04/phase-4f/raw/baseline/real-r2/runs/snapshot=2026-10-03/run=run-4f000000000000000000000000000a02/` |
| 4F-KRUN-SCRIPT | `docs/agent-runs/phase-04/phase-4f/tools/k-runs.sh` |
| 4F-KRUN-REPORT | `docs/agent-runs/phase-04/phase-4f/gates/krun-2000/report.txt` |
| 4G/35 | `docs/agent-runs/phase-04/phase-4g/35-final-review-approve-and-handoff.md` |
| 4G/37 | `docs/agent-runs/phase-04/phase-4g/37-human-acceptance-4g.txt` |
| 4G/38 | `docs/agent-runs/phase-04/phase-4g/38-acceptance-verification-and-coverage.md` |
| 4H/03 | `docs/agent-runs/phase-04/phase-4h/03-h1-policy.md` |
| 4H/09 | `docs/agent-runs/phase-04/phase-4h/09-final-review-and-handoff.md` |
| 4H/11 | `docs/agent-runs/phase-04/phase-4h/11-human-acceptance-4h.txt` |
| 4H/12 | `docs/agent-runs/phase-04/phase-4h/12-acceptance-record.md` |
| 4I/20 | `docs/agent-runs/phase-04/phase-4i/20-acceptance-and-i6-record.md` |
| 4J/36 | `docs/agent-runs/phase-04/phase-4j/36-residual-owners.md` |
| 4J/37 | `docs/agent-runs/phase-04/phase-4j/37-4j-f2-review-and-acceptance-handoff.md` |
| 4J/39 | `docs/agent-runs/phase-04/phase-4j/39-acceptance-and-commit-proposal.md` |
| 4K/04 | `docs/agent-runs/phase-04/phase-4k/04-4k-0-acceptance-record.md` |
| 4K/19 | `docs/agent-runs/phase-04/phase-4k/19-j02-and-d1-handoff.md` |
| 4K/22 | `docs/agent-runs/phase-04/phase-4k/22-retention-and-j03-j04-handoff.md` |
| 4K/24 | `docs/agent-runs/phase-04/phase-4k/24-step-b-and-commit-proposal.md` |
| X-ENRICH | `tests/adversarial/hadoop/src/test/resources/expected/crossref-enrichment.expected.json` |
| X-IDDEMO | `tests/adversarial/hadoop/src/test/resources/expected/identifier-demo.expected.json` |
| X-CROSSREF-DEMO | `tests/adversarial/hadoop/src/test/resources/expected/crossref-demo.expected.json` |
| X-OA-DEMO | `tests/adversarial/hadoop/src/test/resources/expected/openalex-demo.expected.json` |
| X-DBLP-RAW | `tests/adversarial/hadoop/src/test/resources/expected/dblp-types-raw.expected.json` |
| X-GRAPH | `tests/adversarial/hadoop/src/test/resources/expected/graph-export.expected.json` |
| X-CAND-A | `tests/adversarial/hadoop/expected/candidate-demo-a.expected.json` |
| FX-S2-MAN | `modules/spark/src/test/resources/graph-export/graph-export-manifest.json` |
| FX-S1-MAN | `modules/spark/src/test/resources/graph-export-s1/graph-export-manifest.json` |
| FX-S2-PROV | `modules/spark/src/test/resources/graph-export/fixture-provenance.json` |
| FX-S2-WORKS-2017 | `modules/spark/src/test/resources/graph-export/works/year=2017/part-r-00000` |
| FX-S2-TEAMS-2017 | `modules/spark/src/test/resources/graph-export/teams/year=2017/part-r-00000` |
| FX-S2-AUTH-2017 | `modules/spark/src/test/resources/graph-export/authorships/year=2017/part-r-00000` |
| FX-S2-PAIRS-2017 | `modules/spark/src/test/resources/graph-export/pairs/year=2017/part-r-00000` |
| POL-FIELD | `modules/entity-resolution/policy/dblp-crossref-field-comparison-v1.md` |
| POL-ORCID-JOIN | `modules/entity-resolution/policy/orcid-doi-listing-join-v1.md` |
| POL-ORCID-LIST | `modules/entity-resolution/policy/orcid-works-listing-v1.md` |
| POL-BK | `modules/entity-resolution/policy/blocking-key-v1.md` |
| POL-CF | `modules/entity-resolution/policy/candidate-features-v1.md` |
| SP-PILOT | `datasets/sampling-policy/api-pilot-2026-11-02.json` |
| SP-CROSSREF | `datasets/sampling-policy/crossref-doi-cohort-v1.json` |
| CR-META | `datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.meta.json` |
| CR-PROV | `datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.provenance.jsonl` |
| X-ORCID-CLAIMS | `tests/contracts/src/test/resources/contracts/orcid-work-claims.expected.json` |
| SEL-ORCID | `datasets/scripts/select_orcid_anchor_cohort.py` |
| PAIRS-ORCID | `datasets/scripts/count_orcid_anchor_pairs.py` |
| MANIFEST:n | `datasets/dataset-manifest.yaml`, line n |
| MANIFEST-SCHEMA:530 | `datasets/schemas/manifest-schema.md`, line 530 |
| Samples | `datasets/samples/dblp-real/dblp-real-sample.xml`; `datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml`; `datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd`; `datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl`; `datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl` |
| Hadoop sources | `modules/hadoop/src/main/scala/scholarchain/hadoop/JobSupport.scala`, `DblpJobs.scala`, `GraphExportJob.scala`, `GraphExportPipeline.scala`, `CandidateBlockJobs.scala`, `CandidateJoinJobs.scala`, `CandidateCounters.scala`, `IdentifierObservations.scala`, `PipelineDriver.scala` (same directory) |
| Core sources | `modules/core/src/main/scala/scholarchain/domain/SourceAssertions.scala`, `modules/core/src/main/scala/scholarchain/domain/Validation.scala`, `modules/core/src/main/scala/scholarchain/domain/Wire.scala`, `modules/core/src/main/scala/scholarchain/domain/WireEnums.scala`, `modules/core/src/main/scala/scholarchain/config/ConfigLoader.scala` |
| Spark | `modules/spark/src/main/scala/scholarchain/spark/GraphExportReader.scala`; `modules/spark/src/test/scala/scholarchain/spark/GraphExportReaderSpec.scala`; `modules/spark/src/test/scala/scholarchain/spark/GraphExportReaderBoundSpec.scala` |
| Ownership and human gates | `docs/agents.md`; `CLAUDE.md` |
