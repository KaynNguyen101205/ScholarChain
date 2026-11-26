# ScholarChain Phase 4 report: the Hadoop MapReduce pipeline, its evidence, and the assignment reconciliation

**Checkpoint.** `main` = `origin/main` = `b0b05c77b9fe483aa518c2c7000783260a370f1f` (the 4K commit). The human accepted the reviewed version of this report (`adf8b12e…`) at that checkpoint as the basis for local closure [CLOSURE-00]. That version is preserved unchanged at `docs/agent-runs/phase-04/phase-4-closure/reviewed-report-adf8b12e.md`.

This update adds the results and dispositions of the Phase 4 closure work. That work is in the working tree for the coming commit, and is cited only from the files that belong to it: the closure records [CLOSURE-00] [CLOSURE-01] [CLOSURE-02] and the changed files under `modules/hadoop/`, `tests/adversarial/hadoop/` and `datasets/`, plus `.gitignore`. Every other cited path exists at `b0b05c77`. The gate of record for the closure tree is c3 [GATE-C3] [TREE-C3]. r12 [GATE-r12] remains the gate of the `b0b05c77` checkpoint. No build gate, dataset suite, Hadoop run or network access was run to write this report.

## Changes since the accepted version (`adf8b12e`)

- **Checkpoint paragraph:** the closure scope and the preserved accepted copy are named.
- **All `JOBS:` citations:** renumbered to the edited `modules/hadoop/JOBS.md` (152 occurrences, 115 renumbered).
- **Code citations in changed files:** 3 renumbered (`IdentifierObservations.scala`, `PipelineDriver.scala` twice).
- **§1.1 table, J02 OpenAlex row:** the v2 venue is noted.
- **§1.2 table, J02 OpenAlex and J02 Crossref rows:** the v2 `V|` key and `venues` output, the 60-name counter catalog, and the Crossref output wording.
- **§2:** rewritten. The accepted statement was incomplete. A new reflection-based check found eight shared arrays, which were repaired. The section now gives the check's exact scope and its controls.
- **§5.1:** the OpenAlex venue under `openalex-slice-v2`, the abstract disposition, the missing-data bullet and the v2 counts.
- **§8, rows 2, 3, 4, 13 and 16:** the new results and dispositions.
- **§8, rows 5–11, 19, 20 and 24:** the closure dispositions [CLOSURE-02], each with milestone, owner, deliverable and exit evidence.
- **§8, row 15:** R15 is now ordered.
- **§9:** rewritten for what is done, what can run in parallel, and the decisions taken and still pending.
- **§10:** index entries added for the closure records and the changed files.
- **After R15 (4C-DOC-2):**
  - checkpoint paragraph: gate c3 cited as the closure gate of record;
  - §2.1 Result: c3 cited for the core and hadoop 0-findings tests;
  - §2.1: the replaced arrays are described as immutable at the type level only, with the `unsafeArray` limit and the spec exclusions;
  - row 13: passed in c3;
  - row 15: R15 done, with APPROVE, the local-closure verdict and the remaining human condition;
  - row 23: gate c3 counts;
  - §9: rewritten for the verdict and the remaining human decisions;
  - §10: GATE-C3 and TREE-C3 added.

## How to read this report

This report is written for a course reviewer. It describes the Hadoop stage of ScholarChain as it exists at the checkpoint, links each statement to tracked evidence, and reconciles what is still open against the assignment pinned at `a139f4a` and the Course HQ clarifications.

- **Citations.** Square-bracket tags point to the evidence index in §10. `[4G/38 §3.2 C1]` means section 3.2, row C1 of `docs/agent-runs/phase-04/phase-4g/38-acceptance-verification-and-coverage.md`. `[JOBS:13]` means line 13 of `modules/hadoop/JOBS.md`. `[A:1164]` means line 1164 of the pinned assignment README (`~/cs441-reference/course-project/README.md` at `a139f4a`, outside this repository). `[HQ-2]` means item 2 of the Course HQ clarification record [4H/01]. Source code is cited as `path:line`.
- **Measured and interpreted.** Numbers are copied from the cited record, counter, output file or frozen expectation. They are not rounded, merged or re-derived. Where a figure was not measured, the report says "not measured". Sentences that interpret (for example, what a gap means for completion) are labelled as the report's reading.
- **Units.** In this phase "authors" are author **mentions** (one author slot on one work), and "edges" are **mention-pair candidates** within one work. No researcher identity is resolved before Phase 5 [4G/38 §4]. A DOI shared by two records is identifier agreement, never identity [JOBS:839].
- **Evidence classes.** `REAL_RESERIALIZED` (real DBLP records re-serialized by a sampler), `REAL_RAW_EXTRACT` (verbatim records from the held DBLP dump), `REAL_API_SAMPLE` (bounded API captures), `REAL_SAMPLE_DERIVED` (a downstream run over real upstreams) and `SYNTHETIC` [JOBS:42] [JOBS:891]. All real samples are small and not representative.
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
| Source run | J02 (OpenAlex) | 4C; venue (`openalex-slice-v2`) in the closure work | [4C/30]; closure order [CLOSURE-00 item 2] | [JOBS:360-676] [JOBS:1563] |
| Source run | J02 (Crossref) | 4G | [4G/37] | [JOBS:677-744] |
| Source run | J02 (ORCID) | 4K | record 19 accepted within its scope [4K/22 §1] | [JOBS:746-833] |
| Identifier run | J03, J04 (DBLP, OpenAlex) | 4D | [4D/29] | [JOBS:835-1056] |
| Identifier run | J03, J04 with Crossref and raw-extract DBLP | 4H | [4H/11]; [4H/12 §2] | [JOBS:841-872] |
| Identifier run | J03, J04 with an ORCID upstream | 4K | The human's 4K acceptance order (2026-11-08; not in tracked evidence at the checkpoint); code-reviewer APPROVE [4K/22 §5] | [JOBS:1058-1128] |
| Candidate run | J05i, J05s, J05-L0/L1/L2, J06a, J06b | 4E | [4E/38] | [JOBS:1130-1368] |
| Export run | J09 | 4J | [4J/39] | [JOBS:1370-1557] |

Record 22 described the J03/J04 ORCID work as "pending acceptance" [4K/22 §7], and record 24 listed the orchestrator rulings R-1 to R-10 and policy choices OJ-1 to OJ-9 for ratification [4K/24 §4]. On the human's authority, as relayed by the orchestrator for this report: the human's 4K acceptance order of 2026-11-08 accepted 4K, ratified R-1 to R-10 (with R-1a, R-2a, R-2b, R-5a and R-8a) and OJ-1 to OJ-9, and confirmed the earlier pushes of 4G to 4J. That order was carried out as commit `b0b05c77`. It is not tracked at the checkpoint, so this report states the fact without citing a file.

### 1.2 Per-job contracts

Each job's full contract (input format, key and value types, combiner, partitioner, reducer, reject conditions, reducer count, S3 prefixes, codec, idempotency and fixture) is in JOBS.md, as the assignment requires [A:2194-2210]. The table below summarises the key-value contracts and cites the section. `JobSupport.applyCommon` (`modules/hadoop/src/main/scala/scholarchain/hadoop/JobSupport.scala:124-145`) sets, for every job: map-output compression with `DefaultCodec`, uncompressed final output, speculation off for maps and reduces, the reducer count, `Text` map output keys and values, `StableKeyPartitioner` as the default partitioner, and `LazyOutputFormat` over `TextOutputFormat`. No job sets a combiner (`JobSupport.scala:121-122`) [JOBS:9-21]. Reducer value order is a per-job rule, not a common setting:
- the DBLP chain sorts values by unsigned UTF-8 bytes before any decision, and J08 keeps only its first value and compares the rest to it [JOBS:14];
- J02 sorts values the same way [JOBS:380];
- J03 buffers the distinct values of one observation ID, and its collision family holds only the first record [JOBS:905];
- in the candidate jobs no decision depends on value order: each key has one value, except J06a, whose output is a function of the set of fragments [JOBS:1185];
- in J09 any second value under a key is `DUPLICATE_ROW` or `CONFLICTING_ROW` [JOBS:1431].

| Job | Input | Mapper output key → value | Partitioner | Reducer and outputs | Counters | Section |
|---|---|---|---|---|---|---|
| J01 | One DBLP XML file through `DblpRecordInputFormat`; splits start at proven top-level element starts | `W\|workId` → work-v1; `V\|venueId` → venue-v1; `R\|offset\|reason` → reject-v1 | `StableKeyPartitioner`, whole key | One distinct value to `works` and `mentions`; differing values to `conflicts`; `venues`, `rejects`, `stats` | 59 user counters in a closed catalog | [JOBS:29-88] |
| J07 | J01 `works` through `PublicationGate` | `workId` → work line | `StableKeyPartitioner` | Exactly one work per key; `teams`, `authorships`, `oversize-teams` (report only, never truncation), `stats` | `TEAMS`, `TEAMS_ZERO_AUTHOR`, `TEAMS_SOLO`, `OVERSIZE_AUTHOR_TEAM` [JOBS:117-134] | [JOBS:90-100] |
| J08 | J07 `teams` through `PublicationGate` | `workId\|mentionIdA\|mentionIdB` → coauthor-pair-candidate-v1 | `WorkIdPartitioner`, work ID prefix only | One line per key to `pairs`; byte-equal repeats count `DUPLICATE`; a differing value fails | `EMITTED_PAIR`, `DUPLICATE` [JOBS:117-134] | [JOBS:102-113] |
| J02 OpenAlex | One JSONL file through `JsonLinesInputFormat` | `W\|workId` → source-bundle-v1; `I\|`, `T\|` entities; (v2) `V\|venueId` → venue-v1; `R\|` rejects; `F\|name` → partial field tally | `StableKeyPartitioner` | `works`, `mentions`, `assertions`, `associations`, `institutions`, `topics`, `conflicts`, `rejects`, `stats`, `field-tallies`; (v2) `venues` | 60-name catalog (56 in 4C plus four v2 venue counters) [JOBS:552] | [JOBS:368-586] |
| J02 Crossref | One JSONL file, one `message` per line | `W\|crossref:<recordId>` → bundle; `V\|venueId` → venue-v1; `R\|` | `StableKeyPartitioner` | OpenAlex v1 output set plus `venues`; reject excerpts always empty | 42 counters, 106 field tallies | [JOBS:677-744] |
| J02 ORCID | `orcid-works-input-v1` lines, one works record per line | `O\|holder` → orcid-claim-bundle-v1; `R\|` | `StableKeyPartitioner` | `claims`, `conflicts`, `rejects`, `stats`; no field tallies | 41 counters | [JOBS:746-833] |
| J03 | Gated J01 `works`, J02 `assertions`, and (4K) J02 ORCID `claims`, through `MultipleInputs` | `O␀ns␀value␀observationId` and `C␀observationId` → observation; `R␀lineSha256` → reject; (4K) `L␀doi␀…` → index line | `IdentifierScopePartitioner`, scope prefix | `observations`, `rejects`, `stats`; (4K) `orcid-doi-index` | Up to 64 per job; 19 measured on the broad run | [JOBS:895-925], [JOBS:957-984], [JOBS:1071-1077] |
| J04 | J03 `observations` (and, with ORCID, `orcid-doi-index`) | Families G, K, M, S, each pass A (counting) and pass B (members); (4K) family L | `IdentifierScopePartitioner` | `groups`, `conflicts`, `stats`; (4K) `orcid-doi-listings`; `EMITTED_PAIR` always 0 | 15 measured on the broad run | [JOBS:927-955], [JOBS:1079-1083] |
| J05i | J03 `observations`, J04 `groups` and `conflicts` | `X␀ns␀value␀…` scopes | `CandidateScopePartitioner` | `attachments` (internal) | 18 | [JOBS:1197-1205] |
| J05s | J01 and J02 `works`, J05i `attachments`, J04 S conflicts | `R␀sourceType␀snapshot␀recordId␀…` | `CandidateScopePartitioner` | `subjects` (candidate-side-v1, internal) | 16 | [JOBS:1207-1218] |
| J05-L0/L1/L2 | Every J05s side; level ≥ 1 also the previous level's `oversize-keys` | `B␀family␀level␀keyText␀subjectId` → side; `N␀…` → no-block coverage | `CandidateScopePartitioner` | `blocks`, `coverage`, `block-input`, `oversize-keys`, `stats` | 46 each | [JOBS:1220-1231] |
| J06a | `block-input` | `P␀a␀b` and `P␀b␀a` → fragment | Partitioned on `a` | `candidates-staged`, `links-staged`, `fanout`, `stats` (internal) | 19 | [JOBS:1233-1240] |
| J06b | Staged candidates and links, J05s sides, a hash-listed overflow side input | `S␀subject␀…` | `CandidateScopePartitioner` | `candidates`, `links`, `overflow` (match-candidate-v1 and companions) | 23 | [JOBS:1242-1251] |
| J09 | Listed part files of J01 `works`, J07 `teams` and `authorships`, J08 `pairs` | `workId␀tag␀subkey` → upstream line, byte for byte | `WorkScopePartitioner`, work ID prefix | `<table>/year=<label>/part-r-NNNNN`; no rejects | 13, closed | [JOBS:1422-1439] |

#### 1.2a Per-job output codec, rerun and idempotency rule, and S3 output prefix

This second table covers the columns the table above omits. Every cell is copied from `modules/hadoop/JOBS.md` (cited by line) and, for the codec, checked against the code that sets it. Nothing here was run for this update.

**Codec, code check.** The drivers of every job in the tables above call `LocalJobConfig.applyCommon` (`PipelineDriver.scala:565` for J01/J07/J08, `SourcePipeline.scala:430`, `IdentifierPipeline.scala:912`, `CandidatePipeline.scala:1228`, `GraphExportPipeline.scala:934`; the J10 and J11 drivers also call it, `DecisionPipeline.scala:1078`, `ResolutionPipeline.scala:1694`). It sets `mapreduce.map.output.compress=true` with `DefaultCodec`, and `mapreduce.output.fileoutputformat.compress=false` (`JobSupport.scala:124-132`). So the codec is the same for every job: intermediate map output is compressed with Hadoop `DefaultCodec` (zlib), and final output is uncompressed UTF-8 JSONL. The `.gz` support in `GzipMemberStream` is for **input** only (J01 XML and J02 JSONL), not output [JOBS:165] [JOBS:172] [JOBS:385].

**S3 prefix, code check.** No Hadoop driver sets or reads an S3 input or output prefix. A search of `modules/hadoop/src/main` for `s3://`, `s3a://` and a prefix parameter finds none: the only `S3` matches are comments (`IdentifierObservations.scala:92`, `PublicationGate.scala:1030`, `ResolutionPipeline.scala:1277`) and a note that the S3 copy of J11 output belongs to `storage-engineer` (`DecisionExport.scala:36`). In `modules/core`, `StorageConfig` holds four bucket names only (`rawBucket`, `curatedBucket`, `graphBucket`, `ragBucket`; `modules/core/src/main/scala/scholarchain/config/ConfigModel.scala:35-42`), and no key prefix field. So **no S3 output prefix convention is defined in code or in JOBS.md**. The only layout convention that exists is the local run path `<runRoot>/snapshot=<label>/run=<runId>/<JobName>/output/...` [JOBS:23] (J09: `<table>/year=<label>/part-r-NNNNN` [JOBS:1498]). Whether that layout is later mapped under an S3 prefix is not defined. The report's own open item for it is §8 row 8.

| Job | Map-output codec | Final-output codec | S3 output prefix | Rerun and idempotency rule | Source |
|---|---|---|---|---|---|
| J01, J07, J08 | `DefaultCodec` | None (uncompressed JSONL) | Not set. Local paths only | An occupied run directory is refused. A new attempt needs a new `RunId`. A partial run stays in place, and nothing deletes anything | [JOBS:16-17] [JOBS:20] [JOBS:24] |
| J02 (OpenAlex, Crossref, ORCID) | `DefaultCodec` | None. Input may be plain or `.gz` | Not yet set. Local paths only. Crossref and ORCID inherit the OpenAlex contract [JOBS:679] [JOBS:748] | Same rule as above, with `RunId` | [JOBS:385-389] |
| J03 | `DefaultCodec` | None | Not yet set. Local paths only | An occupied run directory is refused. A new attempt needs a new `RunId`. Nothing deletes anything | [JOBS:908-912] |
| J04 | `DefaultCodec` (same `applyCommon`; JOBS.md gives the row for J03's section only) | None (same) | Not set (J04 runs in the same identifier run as J03) | Same identifier-run rule as J03 (one run directory for J03 and J04) | [JOBS:908-912]; `IdentifierPipeline.scala:912` |
| J05i, J05s, J05-L0/L1/L2, J06a, J06b | `DefaultCodec` | None | Not yet set. Local paths only | An occupied run directory is refused. A new attempt needs a new `RunId`. A partial run stays in place, and nothing deletes anything | [JOBS:1203-1207] |
| J09 | `DefaultCodec` | None: UTF-8, no BOM, one object per LF-terminated line (D-J3) | Not set. Local mode only; no S3, EMR or AWS path exists in this slice | An occupied run directory is refused. The leaf is created fail-if-exists. A new attempt needs a new `RunId`. Nothing deletes anything | [JOBS:1501] [JOBS:1503-1504] |

**Reading of the table (the report's interpretation, not a measurement).** The rerun rule is "never overwrite, never delete, use a new run ID", so a rerun produces a second run directory and leaves the first. Idempotency here means a refused second write into the same directory, not an overwrite that gives the same bytes. Determinism is a separate property: for the same input and reducer count the output files are the same [JOBS:13]. J10 and J11 are outside the per-job tables of this report. Their rules are in JOBS.md (J10 `RUN_DIRECTORY_OCCUPIED` at [JOBS:1714] and [JOBS:1744]; the decision-run export step (J10 output to the README layout) refuses any existing target at [JOBS:1923] and [JOBS:1928]), and their S3 copy is stated as `storage-engineer`'s, Phase 7 [JOBS:1968].

The assignment names ten counters [A:1161]. They live in the `ScholarChainIngest` group, but not every job carries all ten:
- **DBLP chain (J01, J07, J08):** all ten, spread over the three jobs. `OVERSIZE_BLOCK` is always 0 there, because the chain has no blocking [JOBS:117-128] [JOBS:124].
- **J02:** seven (`INPUT`, `ACCEPTED`, `REJECTED`, `DUPLICATE`, `CONFLICT`, `MISSING_KEY`, `SCHEMA_FAILURE`) for each source [JOBS:556] [JOBS:727] [JOBS:810].
- **J03 and J04:** eight, the seven above plus `EMITTED_PAIR`, which is always 0 [JOBS:963-970].
- **Candidate jobs (J05i to J06b):** nine, all but `OVERSIZE_AUTHOR_TEAM` [JOBS:1193] [JOBS:1285]. `OVERSIZE_BLOCK` counts oversize blocks in J05-L [JOBS:1289].
- **J09:** `INPUT` only, plus its own `ScholarChainExport` group [JOBS:1435].

### 1.3 Partitioning and reducer counts: configured and measured

Every partitioner is a subclass of `StableKeyPartitioner`. It takes the first 8 bytes of SHA-256 of a chosen key prefix, read as an unsigned number, modulo the reducer count (`JobSupport.scala:172-194`). The subclasses choose the prefix: `WorkIdPartitioner` (`DblpJobs.scala:373`), `IdentifierScopePartitioner` (`IdentifierObservations.scala:592`), `CandidateScopePartitioner` (`CandidateCounters.scala:485`) and `WorkScopePartitioner` (`GraphExportJob.scala:421`). A JVM hash is not used, so a file's content depends only on the reducer count [JOBS:13]. The number of Hadoop partitions in a job equals its reducer count, which is a run parameter with a default of 2 [JOBS:18] [JOBS:384] [JOBS:907] [JOBS:1187] [JOBS:1433].

The table separates what is configured from what recorded runs actually used. "Measured" means a recorded run with that reducer count, or a tracked listing of its part files. The 4F baseline runs [4F-BASE] were taken before the 4F code changes (DBLP policy `dblp-slice-v1`). Their 92 tracked part files were counted with `git ls-files`, and each count equals the file list in that job's `job-completion.json`. Each `run-manifest.json` records `reducers` 1 for the `-r1` runs and 2 for the `-r2` runs. An output whose partition received no record has no part file, because output is written through `LazyOutputFormat` [JOBS:15].

| Job | Configured | Reducer counts used in recorded runs (evidence class as labelled) | Physical part files in tracked evidence |
|---|---|---|---|
| J01, J07, J08 | default 2 | 1 and 2: 4F baseline runs `real-r1` and `fixture-r1` (R=1), `real-r2` and `fixture-r2` (R=2), with the reducer count recorded in each `run-manifest.json` [4F-BASE]; the k=2000 runs `k2000-r1` (R=1) and `k2000-r2` (R=2) [4F/46] [4F-KRUN-SCRIPT] | **S2 `real-r1`:** 1 part file for every output: J01 `works`, `mentions`, `venues`, `stats`; J07 `teams`, `authorships`, `stats`; J08 `pairs`, `stats` (9 files). **`real-r2`:** 2 part files for each of the same 9 outputs (18 files). **SYNTHETIC `fixture-r1`:** 1 for each of 10 outputs (J01 also has `rejects`). **`fixture-r2`:** 2 for J01 `works`, `mentions`, `stats` and all three J07 outputs; 1 for J01 `rejects` and `venues` and both J08 outputs (16 files). k=2000 run trees: not tracked |
| J02 OpenAlex | default 2 | 1 and 2: `openalex-r1` (R=1), `openalex-r2` (R=2) [4F-BASE]; also the P3 runs [4E/36 §2] | **`openalex-r1`:** 1 part file for each of 8 outputs (`works`, `mentions`, `assertions`, `associations`, `institutions`, `topics`, `stats`, `field-tallies`). **`openalex-r2`:** 2 for each (16 files) |
| J02 Crossref | default 2 | 1 and 2: `crossref-r1` and `crossref-r2`, each with 0 differences against the frozen expectation [4G/38 §3.2 C5, C6] | Not measured in tracked evidence |
| J02 ORCID | default 2 | Not stated in tracked records for the real run. C1 to C3 on SYNTHETIC input, and C1 on the registered real projection [JOBS:823] | Not measured |
| J03, J04 | default 2 | 1 and 2: `identifier-r1` (R=1), `identifier-r2` (R=2) [4F-BASE]; both 4H identifier runs at 1 and 2 [4H/12 §5] | **`identifier-r1`:** 1 part file each for J03 `observations`, `stats` and J04 `groups`, `conflicts`, `stats` (5 files). **`identifier-r2`:** 2 each (10 files) |
| J05i to J06b | default 2 | 1 and 2: demonstration (a) at R=2 against R=1, equal multisets over 10 outputs (766 lines) [4E/36 §2] | Not measured in tracked evidence |
| J09 | default 2 in the runner | S2 and S1 fixture runs: only `part-r-00000` and `part-r-00001` occur, consistent with 2 reducers; the fixture provenance files do not restate the parameter | **S1** (`graph-export-s1/`): 59 part files in 50 table-and-year directories over 17 year labels (16 years and `__HIVE_DEFAULT_PARTITION__`); 21 from reducer 0 and 38 from reducer 1; 240,257 listed bytes [FX-S1-MAN]. **S2** (`graph-export/`): 35 part files in 35 directories over 10 year labels; 13 from reducer 0 and 22 from reducer 1; 63,993 listed bytes [FX-S2-MAN] |

Reducer counts beyond 2 were exercised only on SYNTHETIC input: 1, 2 and 4 for J02 [JOBS:645] and for the candidate run [JOBS:1328]. The part-file counts above come from tracked file listings at the checkpoint: the 4F baseline trees with their `job-completion.json` files, and the J09 fixture manifests. The J09 year directories are a second, Hive-style partitioning by publication year (`year=<YYYY>` or `year=__HIVE_DEFAULT_PARTITION__`), bounded by `maxPartitions` = 1,024 [JOBS:1432] [JOBS:1500].

### 1.4 How jobs exchange state

Jobs exchange state only through **committed, gated output under run-ID and snapshot paths**. The drivers share code (the gates, the `modules/core` codecs and job-name constants), but no job receives another job's records except by reading that job's committed files through a gate [JOBS:340] [JOBS:622]. The mechanisms are the same in every run, re-implemented on shared primitives.

**Run layout and idempotency.** Every run writes under `<runRoot>/snapshot=<label>/run=<runId>/<JobName>/output/...`. An occupied run directory is refused, a new attempt needs a new run ID, a partial run stays in place, and nothing deletes anything [JOBS:23-24] [JOBS:388-389] [JOBS:1192] [JOBS:1438]. Record outputs hold no path, clock or host value [JOBS:27].

**Completion files and the commit point.** A job's output is published only when `_SUCCESS` exists, a `job-completion.json` lists every output file with its size and SHA-256, every listed file matches, and no unlisted file exists [JOBS:259-264]. A run is published by one atomic rename of a staged completion to its final name. The names differ per protocol, so no gate accepts another protocol's run: `run-completion.json` (DBLP) [JOBS:268], `source-run-completion.json` [JOBS:590], `identifier-run-completion.json` [JOBS:1005], `candidate-run-completion.json` [JOBS:1310] and `graph-export-manifest.json` [JOBS:1476]. A failure after the commit withdraws it to a `.revoked` name and verifies that the gate then refuses [JOBS:288-302].

**The gates.** Each consumer reads its predecessor through exactly one gate:

| Producer → consumer | Gate | Main checks | Section |
|---|---|---|---|
| J01 → J07, J07 → J08 (inside the DBLP run) | `PublicationGate.open` | job completion, listed files | [JOBS:340] |
| DBLP run → J03 | `openDblpExtractEvidenceAccepting` (since 4H) | strict run completion, J01 `openJob`, outcome `SUCCEEDED` and committed, evidence class | [JOBS:881-883] |
| J02 run → J03 | `openIdentifierUpstream` → `openSource` as the bound source, plus the outcome rule | completion, run ID, snapshot, source, one input, rejects count | [JOBS:613-622] [JOBS:853] |
| ORCID J02 run → J03 | `openIdentifierUpstream`, role `ORCID_CLAIMS` | as above with `source = ORCID` | [JOBS:1064-1069] |
| J03 → J04 (inside the run) | in-run `openJob` | J04 inputs are exactly J03's published observations | [JOBS:931] [JOBS:1011] |
| DBLP, OpenAlex and identifier runs → candidate run | `openDblpExtract`, `openSource`, `openIdentifier` | one run per role, `UPSTREAM_SET_INCONSISTENT` if the identifier run's upstreams differ | [JOBS:1147-1157] |
| DBLP run → J09 | `openDblpRunForExport` | ten ordered steps, including re-verification of J07 and J08 files and the chain | [JOBS:1407-1414] |
| J09 → Hadoop consumers | `openGraphExport` (G1 to G10) | manifest, outcome, file list, sizes, SHA-256, row counts, masked digests | [JOBS:1507-1524] |
| J09 → Spark | `GraphExportReader.open` | manifest, layout, per-file SHA-256, rows, counts, cross-table checks, with `core212` contracts only | `GraphExportReader.scala:26-72` |

**Binding and in-run checks.** A downstream driver opens every upstream at the start (U1), records the hashes of the completion, job-completion and outcome texts its gate accepted, pre-scans every consumed file, and opens every upstream again after its jobs (U2) and before staging (U3). Any difference is FAILED `UPSTREAM_CHANGED`, with nothing committed [JOBS:887] [JOBS:1157] [JOBS:1420]. Before the commit, each driver checks counter invariants such as `INPUT = ACCEPTED + REJECTED` [JOBS:41] [JOBS:544-547] [JOBS:982-984] [JOBS:1297-1306]. After the commit, a private in-run check reopens the run through its own gate rules [JOBS:1011] [JOBS:1318].

**What the gates do not do.** The manifests are neither signed nor authenticated [JOBS:338]. Spark trusts the unsigned J09 manifest and does not verify masked digests [JOBS:1556]. A crash after a commit leaves the run committed until a human acts [JOBS:317]. These are accepted residuals [4J/36].

## 2. No shared mutable state

The assignment requires "No mutable shared state across map or reduce tasks" [A:1164]. This section was rewritten after the accepted version. Its statement was **incomplete**. A reflection-based regression check, added in the closure work, found eight arrays held as `val`s in global objects that the accepted version's text search had missed. They were repaired, and the check is now the primary evidence (§2.1). The claim that task state is set in `setup` remains a code-inspection claim (§2.2).

### 2.1 The regression check

**The test.** `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/NoSharedMutableStateAdversarialSpec.scala`, with the checker `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/SharedStateChecker.scala` and the fixtures `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/NoSharedStateFixtures.scala` (test-engineer, work order 4C-TE-1).

**What it checks**, from the spec header (`NoSharedMutableStateAdversarialSpec.scala:16-41`). It walks every compiled class of the hadoop main output (package `scholarchain.hadoop`) and of the core main output (`scholarchain.domain`, `scholarchain.blocking`, `scholarchain.config`), as loaded on the hadoop test classpath, and inspects each class by reflection:
1. Every static field of every class must be final. In Scala 3 this catches a `var` in an `object` and a `@static var`.
2. Every instance field of a global object (a module class with its own `static final MODULE$`), inherited fields included, must be final.
3. No such static or object field may have a mutable declared type, or hold a value whose runtime class is mutable. Mutable includes:
   - an array of any type;
   - `scala.collection.mutable` and the atomics;
   - `java.util` collections and maps, `ThreadLocal` and `MessageDigest`;
   - buffers and streams;
   - one level deep, a project class with a non-final instance field.
4. Every `scholarchain.hadoop` subclass of a Hadoop task type declares no static field other than a lazy-val offset. When concrete, it has a public no-argument constructor, which is how Hadoop makes one instance per task.

Exemptions are recognised by exact compiled form, and there is no allow-list (`:37-41`).

**What it does not check** (`:42-53`):
- mutable state deeper than one level of immutable references, or inside library classes;
- library and test-classpath code;
- where in a task class a field is assigned;
- external resources such as files, signal files, counters, the job configuration, side inputs, the environment and system properties;
- runtime sharing of an instance between threads;
- Spark (`modules/spark`, Scala 2.12) is not scanned. Core is scanned only in its Scala 3 build.

**Negative and clean controls.**
- **15 negative fixtures**, each flagged by the expected rule (`NoSharedMutableStateAdversarialSpec.scala:144-223`): a `var` in an object; a `mutable.Map`, an atomic, an array and a `java.util.HashMap` held as vals in objects; mutable values behind immutable declared types; a lazy mutable val, checked before and after forcing; a project class with a `var` held by an object; an inherited `var`; a fake lazy-holder name; a fake `$values` field; a Java-style static non-final field; a mapper keeping state in its companion object; a reducer with a static field; a reducer with no no-argument constructor.
- **3 clean controls** that pass (`:227-248`): immutable vals, constants, regexes and lazy vals; an enum companion with the compiler's `$values` array; and a mapper with per-task fields set in `setup` and an immutable companion.

**The finding and its repair.** The check found eight `Array` fields held as `val`s in global objects. These compile to `static final` arrays that every task of the local JVM shares:
- `EntityRewriter`: `CommentOpen`, `CommentClose`, `CdataOpen`, `CdataClose`, `PiOpen`, `PiClose` (`EntityTable.scala:556-566`);
- `FramingScanner`: `CdataWord`, `DoctypeWord` (`FramingScanner.scala:712-713`).

No code wrote to them. hadoop-engineer replaced them with `scala.collection.immutable.ArraySeq.ofByte` and `ArraySeq.ofInt` values, with the bytes and behaviour unchanged [JOBS:1575]. These wrappers are immutable at the type level, not physically: each still exposes its backing array through `unsafeArray`, which no production code calls. The check treats `scala.collection.immutable` types as immutable. That limit falls within its stated exclusions, mutable state reachable through immutable references or inside library classes (`NoSharedMutableStateAdversarialSpec.scala:42-45`).

**Result.**
- Gate c3 passed with 0 failures, and its summary shows hadoop at 1979 tests [GATE-C3]. The suite includes the two production tests, each of which asserts 0 findings: "core main classes hold no global mutable state" (`NoSharedMutableStateAdversarialSpec.scala:113`) and "hadoop main classes hold no global mutable state" (`:118`). The c3 raw test log lists both as passed. That log is not cited, because of its size; the summary does not name individual tests.
- JOBS.md also records 0 hadoop production findings [JOBS:1575].

**Why the accepted version missed them.** Its text search matched only mutable constructors written on the right-hand side of a `val` (for example `mutable.HashMap.empty`). An array returned by a helper (`ascii("<!--")`) or by `.toCharArray.map(...)` did not match.

### 2.2 Code-inspection claims kept from the accepted version

**The per-task state pattern.** Hadoop creates a new mapper and reducer instance per task. The check's rule 4 enforces the no-static and constructor shape, but where a field is assigned is not checked. That fields are set in `setup` stays a code-inspection claim. Examples:
- `DblpExtractMapper` builds its extractor from the stored plan (`DblpJobs.scala:58-77`);
- `DblpExtractReducer` opens its `MultipleOutputs` and reads `maxGroupValues` (`DblpJobs.scala:118-124`);
- `CoauthorPairMapper` counts `emitted` per task against `maxPairsPerTask` (`DblpJobs.scala:382-391`), which is why that bound is per task [JOBS:207];
- `GraphExportReducer` holds its own outputs and a `failed` flag (`GraphExportJob.scala:436-449`);
- `CapReducer.overflow` (`CandidateJoinJobs.scala:545`) and `BlockKeyMapper.oversize` (`CandidateBlockJobs.scala:170`) are instance fields filled in `setup` from hash-checked side inputs (`CandidateJoinJobs.scala:558-575`, `CandidateBlockJobs.scala:173-200`);
- `StableKeyPartitioner` holds one `MessageDigest` per partitioner instance (`JobSupport.scala:176-177`).

The atomics in `WorkDirWatchdog` and `SubmissionGuard` run in the driver process, not in tasks (`PipelineDriver.scala:262-265`, `PipelineDriver.scala:333-334`).

**The channels that do cross task boundaries** are framework or file mechanisms, outside the check's scope:
- Hadoop counters, which the framework aggregates;
- the read-only job configuration, for example the Base64 framing plan [JOBS:35];
- hash-listed side inputs;
- task signal files. A failing task writes one file named by signal kind and attempt ID under `<JobName>/signals/`, and the driver reads them after the job (`JobSupport.scala:263-270`) [JOBS:213].

**Not checked at all.** Library internals and runtime behaviour. The Spark reader was inspected only by the accepted version's text search, which found no `var` in an object there.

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
- Gates: the DBLP S1 run through `openDblpExtractEvidenceAccepting`, with the identifier evidence-class set, which includes `REAL_RAW_EXTRACT` [JOBS:859]; the Crossref run through `openIdentifierUpstream` as `CROSSREF` [JOBS:853].
- Two observations of the normalized DOI are emitted, each twice: as `O␀doi␀10.1145/154630.154641␀<observationId>` for the index, and as `C␀<observationId>` for collision detection [JOBS:901].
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

The work's profile is `CONFLICTING`. Under separation rule S1, DOI equality is the only pairing rule, and a field disagreement never vetoes or confirms the pair [JOBS:866].

**The ORCID claim, by reference only.** Its path is tracked in record 22 §3.3 and is not repeated with values here [4K/22 §3.3].
- **J02 ORCID:** the registered projection gives one `claims` line (orcid-work-claim-v1) [4K/22 §3.4 F-11, F-12].
- **J03:** the claim has DOI status ONE and a joinable DOI, so it is indexed as one `orcid-doi-index` line. That line's `claimLineSha256` is the hash of the J02 claim line [JOBS:1073-1077].
- **J04:** one `orcid-doi-listings` record per DOI key. Its listing member carries `indexLineSha256`, the hash of the index line. In the counting run IR-S1-CR-O the listing attaches to an existing C5 group of two members (DBLP and Crossref) without changing its group ID [JOBS:1081-1082] [4K/22 §3.4 per-run table].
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
- Gate: `openDblpRunForExport` [JOBS:1407-1414].
- Map keys for this work: `dblp:conf/igarss/ChenHW17␀1␀` (work), `…␀2␀` (team), `…␀3␀<position, 10 digits>` (authorships) and `…␀4␀mentionIdA␀mentionIdB` (pairs). `WorkScopePartitioner` sends all of them to one reducer, and `GraphExportReducer` checks the work scope: one work, one team, exactly `teamSize` authorships, and exactly n(n−1)/2 pairs [JOBS:1427-1431].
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

**Every figure is "by construction".** All three subsets were selected from the DOIs of the same tracked DBLP samples. Agreement is therefore not a match rate, coverage of DBLP, or linkage yield [JOBS:863] [X-IDDEMO `notLinkageYield`] [4K/22 §3.4].

### 5.1 OpenAlex (J02 in 4C, venue in the closure; J03/J04 in 4D; candidate run in 4E)

- **Selection.** One bounded, keyless API pilot. It took the DOIs of S2's direct `<ee>` children matching `^https://doi.org/(10\.\d{4,9}/\S+)$`, in first-seen order and deduplicated, with at most 10. That gave 5 DOIs (5 `ee` values were not DOIs). Each DOI was fetched with a fixed `select` list. `abstract_inverted_index` was never requested [SP-PILOT `input`, `providers.openalex`]. The real evidence is these 5 records only [JOBS:366].
- **Integration.** J02 maps works, mentions, provider ID assertions (11 namespaces), institutions, topics and mention-institution and work-topic associations [JOBS:442-500]. J03 indexes `doi`, `openalex-work`, `orcid` and `openalex-author` [JOBS:918]. The candidate run accepts only DBLP plus OpenAlex [JOBS:1132].
- **Venue (changed since the accepted version).** A new label, `openalex-slice-v2`, is the default. It applies the v1 rules plus a venue from `primary_location.source` [JOBS:368]:
  - `venueId = StableIds.venueIdFromName(OPENALEX, folded primary_location.source.display_name)`, with `venueType` None [JOBS:484];
  - `externalIds = [openalex:S…]`, taken from `primary_location.source.id`, which keeps the provider's source ID as the assignment asks [A:1132] [JOBS:483] [JOBS:1563];
  - a new `venues` output [JOBS:382].

  `openalex-slice-v1` is still produced on request, byte-identical to the 4C rules [JOBS:368]. A spec compares v1 output on the real sample byte for byte with the tracked 4F baseline `openalex-r1` (`modules/hadoop/src/test/scala/scholarchain/hadoop/OpenAlexTrackedInputsSpec.scala:103`). J03/J04 accept either label [JOBS:850] (`modules/hadoop/src/test/scala/scholarchain/hadoop/IdentifierOpenAlexLabelSpec.scala`). The candidate run stays pinned to v1 until an entity-resolution-engineer review of `candidate-features-v1` §17 and `blocking-key-v1`. A v2 chain is refused `UPSTREAM_SET_INCONSISTENT` before any write [JOBS:1163] (`modules/hadoop/src/test/scala/scholarchain/hadoop/CandidateOpenAlexPinSpec.scala`). Further evidence:
  - `modules/hadoop/src/test/scala/scholarchain/hadoop/OpenAlexVenueSpec.scala` (SYNTHETIC rules);
  - the frozen expectation [X-OA-DEMO-V2], generated by `tests/adversarial/hadoop/tools/expected_openalex_venue_demo.py`.
- **Abstracts (disposition recorded).** Count only; nothing is stored.
  - The retention boundary is the Phase 3I scoped decision recorded in the manifest's `redistribution_review`: "no abstracts, full text, contact details or account data are authorized for repository samples" [MANIFEST:273].
  - The same entry records that the five retained records hold no `abstract` or `abstract_inverted_index` key [MANIFEST:273]. The pilot never requested abstracts [SP-PILOT].
  - The assignment asks to preserve abstracts "when available" [A:1133]. Later sections speak of "permitted abstracts" [A:1459] [A:2305].
  - So the recorded human decision is compatible with the assignment text: in the retained, authorized inputs, no abstract is available or permitted. The human kept this boundary in the closure order [CLOSURE-00 item 2].
- **Missing data.** A missing optional field is counted as a field tally, never silently defaulted [JOBS:453-487]. `arxivId` and `abstractTextRef` are always None. `venueId` is None under v1, and under v2 when no usable source name exists [JOBS:490]. An abstract, if present, is counted `ABSTRACT_NOT_PROCESSED` and not stored [JOBS:480].
- **Conflicts.** Differing bundles under one work ID all go to `conflicts`, and nothing of that work is published [JOBS:532]. Several distinct ORCID candidates on one mention are tallied `MULTI_ORCID_CANDIDATE`, and none is chosen [JOBS:469]. In J04 such a mention becomes a `MULTIPLE_VALUES_ON_SUBJECT` conflict, a review signal and not an identity decision [4D/29].
- **Observed contribution.** J02 over the 5 records [X-OA-DEMO `counters`, `lineCounts`, `fieldTallies`]:
  - 5 works and 19 mentions;
  - 132 assertions: 16 OpenAlex author IDs, 32 ORCID, 20 ROR, 20 institution, 20 topic, 10 DOI, 10 work, 4 MAG;
  - 40 associations, 6 institutions and 14 topics;
  - 4 `MULTI_ORCID_CANDIDATE`;
  - 0 rejects;
  - under `openalex-slice-v2` (changed): `VENUE_POPULATED` 5 of 5 works, `VENUE_ABSENT` 0, `PUBLISHED_VENUES` 2, `VENUE_VARIANT` 0, giving 2 `venues` lines, each with one `openalex` source ID [X-OA-DEMO-V2 `counters`, `venues`] [JOBS:1563].

  The join with DBLP S2 in the identifier demonstration [X-IDDEMO]:
  - **5 DOI groups**, each joining one DBLP S2 work with one OpenAlex work. Unit: J04 groups. 5 of 5 OpenAlex works, and 5 of the 5 S2 works with a valid DOI [4G/38 §3.1 D7];
  - 1 cross-source ORCID group;
  - 4 `MULTIPLE_VALUES_ON_SUBJECT` conflicts, all on OpenAlex mentions;
  - J03 `INPUT` 142, `PUBLISHED_OBSERVATIONS` 74.

  The candidate demonstration over the same samples produced 24 candidates (19 mention, 5 work) [X-CAND-A `summary`] [4E/36 §2]. No per-field enrichment comparison was defined for OpenAlex (the 4H policy covers Crossref only), so **OpenAlex's field-level contribution to DBLP is not measured**.

### 5.2 Crossref (J02 in 4G; J03/J04 join and measurement in 4H)

- **Selection.** The 33-DOI cohort described in Trace 1, Step 0 [4G/38 §3.1 D11-D15]. All 33 DOIs were requested in one batch [4H/12 §3 FC-5].
- **Integration.** J02 `crossref-slice-v1` maps DOI, first title, first `container-title` (as the venue), `type`, the `issued` year, authors and their ORCID and ROR assertions. Read-only and not-requested keys are counted only [JOBS:698-720]. J03/J04 read Crossref through `openIdentifierUpstream`. The candidate run still refuses Crossref [JOBS:733] [JOBS:861].
- **Missing data.** The year comes only from `issued.date-parts[0][0]`, with no fallback. `published-*` years are compared and counted (`YEAR_CONFLICT_*`, `YEAR_ONLY_IN_PUBLISHED_DATES`), never used [JOBS:721]. ISSN and ISBN are counted losses [JOBS:708]. At the join, absence is a class of its own: `NEW`, `DBLP_ONLY` or `BOTH_ABSENT` [POL-FIELD §5.2].
- **Conflicts.** Differing bundles for one work ID go to `conflicts` [JOBS:725]. At the join, a field difference is `CONFLICTING`, and a pair the rule cannot compare is `NOT_COMPARABLE`. Neither vetoes the DOI pair (S1), and abstentions stay visible (S7) [JOBS:866-872]. DOI join conflicts (J5): 0 [X-ENRICH `measurement.J5`].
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
  - J02 turns one public works list into one claim per work summary. A claim is a provider-stated listing, never an identity or authorship statement [JOBS:752].
  - J03 indexes only claims with DOI status ONE and a joinable DOI. J04 attaches one listing record per DOI key, and never adds it as a group member or conflict subject. The holder iD is provenance only and is never an `orcid` observation [JOBS:1073-1082] [4K/24 §4.1 R-3, R-4].
  - The 4I pilot closed G2-W for the observed works-summary shape. G2-R stays open [4I/20].
- **Missing data.**
  - DOI status NONE, MALFORMED, CONFLICT and redacted DOIs are counted, never indexed [JOBS:1074].
  - An empty works list is counted `EMPTY_WORKS_LIST` and recorded as unresolved [JOBS:806].
  - An identifier not retrieved by acquisition is "unresolved acquisition", never "not listed" [4K/22 §3.4 categories].
- **Conflicts.**
  - Differing bundles under one holder go to `conflicts` [JOBS:775].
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
| 2 | **OpenAlex abstracts and venue** | Abstracts: (i) [A:1133]. Venue: (iv) R3; the nearest assignment text is [A:1132] and the OpenAlex row at [A:442] | **Changed.**<br>• **Venue:** delivered for the retained inputs under `openalex-slice-v2`: `VENUE_POPULATED` 5, `PUBLISHED_VENUES` 2, with the provider source ID kept in `externalIds` (§5.1) [JOBS:1563].<br>• **Abstracts:** count only, by the recorded Phase 3I scoped decision [MANIFEST:273], kept by the human in the closure order [CLOSURE-00 item 2]. The retained records hold no abstract, and A:1133 asks for abstracts "when available" | Venue: no. Abstracts: no for the authorized inputs. The obligation applies again if permitted abstracts become available through a future acquisition | Owners: hadoop-engineer (v2 mapping, done); human (retention boundary, decided). The candidate run's v1 pin is carried until an entity-resolution-engineer review [JOBS:1163] | — |
| 3 | **arXiv and Semantic Scholar identifiers** | (i) [A:1137] [A:2222]; (iv) R4 | **Changed (inspection recorded).** The authorized inputs hold 0 usable arXiv or Semantic Scholar fields:<br>• DBLP S1 and S2 `ee` and `url` links: 0 `arxiv.org`, 0 `10.48550`, 0 `semanticscholar`;<br>• OpenAlex `ids` keys: `openalex`, `doi` and `mag` only;<br>• Crossref: no `relation` or `link` key.<br>No acquisition is proposed, and the human kept the source portfolio [CLOSURE-00 item 2] | Yes. The requirement stays OPEN | Deliverable: a namespace plus a real sample, which would need a new source. Owners: human (portfolio, decided: unchanged); then dataset-engineer, domain-engineer and hadoop-engineer. Smallest action: none while the portfolio stands | C (if a source is ever acquired) |
| 4 | **Wider REAL_RAW_EXTRACT use** | (iv) R7 | **Changed: accepted current boundary.** Identifier runs accept it since 4H (H-2), and J09 since 4J. The candidate run's refusal is kept, as the human ordered [CLOSURE-00 item 2] [JOBS:859] [JOBS:868] | No | — | — |
| 5 | **J09 researcher level** | (i) [A:1158] [A:2240]; (iv) R6 | **Carried, OPEN** [CLOSURE-02 row 5]. The mention-level export is done (4J). The researcher level needs Phase 5 [JOBS:1374] | Yes | Milestone: Phase 5, then Phase 6. Owners: hadoop-engineer (J09), domain-engineer (export contract, both build variants) and spark-engineer (reader), after entity-resolution-engineer's match decisions. Deliverable: a researcher-level J09 export and reader over accepted match decisions. Exit evidence: J09 run outputs with `matchDecisions` set; reader specs; code-reviewer APPROVE | B |
| 6 | **Venue and affiliation blocking; distinct-researcher counts** | (i) [A:1141]; (ii) HQ-2 ("authors"); (iv) R5 (G-4E-1) | **Carried, OPEN** [CLOSURE-02 row 6]. `blocking-key-v1` emits neither venue nor affiliation [JOBS:1346]. Authors are counted as mentions only (§6) | Yes | Milestone: Phase 5. Owners: entity-resolution-engineer (policy `blocking-key-v2`), then domain-engineer and hadoop-engineer. Deliverable: `blocking-key-v2`, plus researcher counts from accepted resolution. Exit evidence: the approved policy; J05 runs under v2; a researcher-count table in the Phase 5 report | B |
| 7 | **Multi-size performance** | (ii) HQ-2 | **Carried, OPEN; baseline recorded** [CLOSURE-02 row 7]. The local single-JVM measurements of §7 are the recorded baseline, as the human ordered [CLOSURE-00]. They do not show distributed scaling | Yes, for distributed performance | Milestone: Phase 15, Experiments A and B. Owners: experiment-engineer, with infra-engineer and deploy-engineer. Deliverable: experiment manifests and immutable raw results at several sizes on EMR, compared with the local baseline. Exit evidence: committed manifests; raw metrics; a results summary with limits; human cost approval under HQ-3 | C |
| 8 | **EMR smoke script and S3 output prefixes** | (i) [A:1169] [A:2207]; (iv) R9 | **Carried, OPEN** [CLOSURE-02 row 8]. No script exists, and S3 prefixes are "Not set. Local paths only" [JOBS:20] [JOBS:385] | Yes | Milestones: authoring in Phases 12–13, execution in Phase 14. Owners: infra-engineer (Terraform and script), hadoop-engineer (S3 prefix parameters), deploy-engineer (approved run). Deliverable: a reviewed Terraform plan and smoke script, plus S3 prefix parameters in the drivers. Exit evidence: `terraform validate` and `plan` reviewed; a human-approved apply; a smoke-run report | A (authoring); C (plan, apply and run) |
| 9 | 100,000-work integrated run | (i) an instructor-recommended minimum [A:459-461], not a Phase 4 gate item [A:1189-1198]; a smaller final scale needs instructor approval and a written limiting factor [A:467]. (ii) HQ-2 permits fewer than 1,000,000 coauthor edges and states no works figure. (iv) R8 adopts it as a project target. The human's order for this report called it project-selected; the assignment text makes it an instructor recommendation that the project adopted as a target | **Changed: target KEPT by the human; OPEN** [CLOSURE-00] [CLOSURE-02 row 9]. Not run; the largest run is 12,027 records | Yes | Milestone: the final-scale run, before Phase 15 evaluation. Owners: hadoop-engineer (R-4J-A-1), spark-engineer (F-6), human (scale and cache-access decisions). Deliverable: the 100,000-work integrated run; its prerequisites are R-4J-A-1 on both sides, F-6 and cache access [4K/04]. Exit evidence: a run manifest and outputs of at least 100,000 works, with actual work, author and edge counts (HQ-2) | C |
| 10 | **Representative maximum team size, largest pair expansion, largest blocking group** | (i) [A:1155] [A:1172]; (iv) R10 | **Partly met** [CLOSURE-02 row 10]. Observed values are reported: team 37 and expansion 666 at k=2000 (§6); the largest blocking group is 2 members, in the 4E real-sample demonstration [X-CAND-A `largestBlockPerLevel`] [4E/36 §2]. Representative values stay OPEN | Representativeness is a gap | Milestone: with row 9. Owner: hadoop-engineer. Deliverable: the three values from the row 9 run. Exit evidence: counters in the row 9 run outputs | C |
| 11 | **G1 parser residue** | (i) [A:2243]; (iv) R11 | **Carried, OPEN** [CLOSURE-02 row 11]. `rel` and `multiline_title` are open; other shapes are closed for the 40 tracked raw records only [4F/56 §3] | Yes | Milestone: with row 9, which needs dump or cache access. Owners: dataset-engineer and hadoop-engineer. Deliverable: each shape parsed from a tracked raw record, or the human's acceptance of the residual. Exit evidence: a tracked raw record per shape and a passing J01 spec | C |
| 12 | **Combined job graph and partition table** | (i) [A:1172] [A:2194]; 4K (A) 3 | **This report supplies them** (§1.1 to §1.3), subject to review | Closes on review | documentation-engineer; code-reviewer | A |
| 13 | **No-shared-state statement** | (i) [A:1164]; 4K (A) 3 | **Changed: closed for its stated scope; passed in gate c3** [GATE-C3]. The reflection-based regression check, with 15 negative and 3 clean controls, now exists (§2.1). It found eight shared arrays, which were repaired. That fields are set in `setup` stays a code-inspection claim, and Spark is not scanned (§2) | No, within the stated scope | test-engineer (check); hadoop-engineer (repair) | — |
| 14 | Course HQ item 1 per-source description; item 2 actual counts and small-sample limits | (ii) HQ-1, HQ-2 | **This report supplies them** (§5, §6), subject to review | Closes on review | documentation-engineer | A |
| 15 | **Final integrated Phase 4 code review** | (i) [A:1198]; (iv) R15 | **Changed: done.** Code-reviewer R15 review 4C-R15, ordered by the closure order item 4 [CLOSURE-00 item 4], as relayed by the orchestrator (no review record is cited):<br>• **APPROVE** for the closure delta; its condition was met by gate c3 [GATE-C3];<br>• **local Phase 4 closure: YES, with no blocker**;<br>• one remaining condition, a human act: recording that the carried dispositions of rows 3, 5–11, 19, 20 and 24 are accepted residuals. This is the ledger precondition "after R1, R2, R6, R8 and R9 or accepted residuals" [LEDGER R15].<br>Owner repairs made after the review:<br>• F1, F2, F5, F6 and C1 by hadoop-engineer (work orders 4C-HE-2 and 4C-HE-3): JOBS.md wording; the fail-closed existence check before the commit (`PipelineSeams.targetExists`) [JOBS:274]; refusal of an explicit OpenAlex label on a non-OpenAlex run; refusal of an empty or blank `--openalex-policy` [JOBS:368] [JOBS:661];<br>• F4 and F8 by the orchestrator.<br>Gate c2 was stopped for C1 and is superseded by c3 | No, once the human records the residual acceptance | Owner of the remaining act: human | — |
| 16 | **R14 carried defects** | (iv) R14 | **Changed.**<br>• **Repaired in the closure work** [JOBS:1565-1575]: 4B2 R1 (commit-state decision, with seam tests); 4B2 R3 (`DblpPostCommitWithdrawalSpec`); F5 (deadline-after-planning test seam); 4D L3 (evidence-class re-derivation); 4C L1; 4C L3 (message); the 4G `CrossrefTextRepairSpec` wording; the review-rule wording, in JOBS.md and the `IdentifierCounters` comment; the 4K final-review Info items N-1 and N-2; the two manifest and schema Info notes [MANIFEST:102] [SCHEMA:492]; the `.gitignore` `__pycache__/` and `*.pyc` rule [GITIGNORE].<br>• **Earlier closures:** F7 and F8 in 4F; the 4J item N-1 (bounded Spark reads) in 4K-0 [4K/04].<br>• **Closed by recorded consult:** the BK §2 wording LOW [CLOSURE-01].<br>• **Carried** [JOBS:1577]: RR-4E-1 (design); H-C (1) to (7), accepted residuals with their trigger [4J/36]; the historical cause of the `DblpFinalizationBreachAdversarialSpec` first-run failure, which needs an excluded raw log [4I/20 §7]. Also carried, on the orchestrator's disposition for this order: the 4E Unicode LOW (a fix would change frozen pins) and the OpenAlex reject-excerpt hardening (it would change v1 reject bytes). The 4F evidence limits E3 and E4 are carried as listed in [4F/56 §4.2] | Yes, for the carried items | Each carried item stays with its owner and trigger | A (carried items: by owner) |
| 17 | **Remaining restricted-copy dispositions** | 4K and 4I retention records | By category: gate replay and frozen copies holding the holder iD; raw logs over 1 MiB kept outside Git; ignored build output (run trees of test runs); session scratchpad, task outputs and transcripts; the 4I after-exit items the human controls [4K/24 §5] [4I/20 §4] | Yes (decisions) | Owner: human. Smallest action: keep excluded or delete, one decision per category | A |
| 18 | Ratification of 4K rulings R-1 to R-10 and policy choices OJ-1 to OJ-9 | 4K records | Closed: ratified by the human's 4K acceptance order (2026-11-08; not in tracked evidence at the checkpoint). Record 24 had listed them for ratification [4K/24 §4] | No | — | — |
| 19 | Larger OpenAlex sample; more ORCID evidence (G2-R) | (iv) R13; [4I/20] | **Carried, OPEN** [CLOSURE-02 row 19]. OpenAlex has 5 records. ORCID has 1 recorded iD, with 11 of 12 pairs unresolved [4K/22 §3.4] | Yes | Milestone: before Phase 16 evaluation (HQ-1 coverage). Owners: dataset-engineer, with human acquisition orders. Deliverable: acquisition orders and executed batches. Exit evidence: manifest entries EXECUTED; coverage tables recomputed | C |
| 20 | Acquisition readiness | (iv) R12 | **Governance, OPEN** [CLOSURE-02 row 20]. Validator global exit 3; all four sources BLOCKED (dblp 1, openalex 23, crossref 27, orcid 30) [4K/24 §2]. It changes only by ordered decisions | Governance | Milestone: ongoing; it tracks row 19. Owners: human and dataset-engineer. Deliverable: ordered readiness decisions. Exit evidence: the validator output after each order | A (decision); C (if acquisition follows) |
| 21 | AWS spend under $25 (a recommendation), billing alerts, cost monitoring and shutdown after use | (ii) HQ-3 | No cloud stage started. Recommendations are recorded [4G/38 §4] | Not yet applicable | Owner: infra-engineer (Terraform budgets and alarms), with human approval | C |
| 22 | Use of J04, J05 and J06 records (including ORCID listings) by Phase 5 | (iv) ledger Phase 5 note; [JOBS:955] [JOBS:1136] | An entity-resolution-engineer consult is required first | Yes | entity-resolution-engineer | B |
| 23 | Phase 4 gate checks other than review: real MapReduce jobs, record boundaries, pair generation, counters and rejects, repeatability, provenance, adversarial cases | (i) [A:1191-1197] | Shown per slice in local mode. **Changed: gate c3** on the closure tree [GATE-C3] [TREE-C3]:<br>• `sbt check` exit 0 with 0 FAILED: contractTests 912, core 1737, core212 1737, hadoop 1979, sparkAnalytics 97, and 1 known canceled permission test;<br>• dataset suite 1502 OK;<br>• validator STRUCTURAL PASS;<br>• 6 of 6 oracles;<br>• pin and tree pre-check and post-check OK.<br>The checkpoint gate was r12 [GATE-r12] | No (local) | — | — |
| 24 | **J09 enrichment tables (topic, institution, other selected enrichment)** | (i) [A:1158] | **Changed: dependency documented; nothing implemented; OPEN** [CLOSURE-02 row 24]. J09 reads exactly one DBLP run and exports only its `works`, `teams`, `authorships` and `pairs` tables [JOBS:1378] [JOBS:1394-1403]. The closure record finds that:<br>• no Phase 6 computation needs a topic or institution table before Phase 5;<br>• attaching OpenAlex topics to DBLP works through J04 DOI groups needs a new entity-resolution label;<br>• every export option, the identity-free DBLP `venues` table included, needs an expansion of `graph-export-manifest-v1` in both `core` and `core212`, and none is approved | Yes | Milestone: Phase 5 or 6, or earlier only by a human decision. The required order: (1) the human scope decision; (2) for attachment to DBLP works, an entity-resolution label; (3) the domain-engineer contract expansion in both variants; (4) the hadoop-engineer J09 input change; (5) the spark-engineer reader. The first candidate, if an expansion is approved, is the DBLP `venues` table from the J01 run J09 already reads [CLOSURE-02] | B (attachment and researcher-linked consumers); A only if the human orders a source-keyed table and approves the contract expansion |

## 9. What controls local Phase 4 completion

This section is the report's reading of the ledger, the closure order and the R15 result [LEDGER R15] [CLOSURE-00] [CLOSURE-02]. It is not a decision. It was updated after the accepted version.

**Done in the closure work:**
- the bounded R14 repairs, with the remainder carried (row 16);
- the no-shared-state test, passed in gate c3 (row 13);
- the OpenAlex venue mapping and the abstract disposition (row 2);
- the arXiv and Semantic Scholar inspection (row 3);
- the REAL_RAW_EXTRACT boundary (row 4);
- the dispositions of rows 5–11, 19, 20 and 24 [CLOSURE-02];
- the integrated check, gate c3 (row 23);
- the final integrated review, R15 (row 15).

**The R15 verdict** (4C-R15, as relayed by the orchestrator): APPROVE for the closure delta, with its condition met by gate c3. **Local Phase 4 closure: YES, with no blocker.**

**Local completion now depends only on one human act:** recording that the carried dispositions of rows 3, 5–11, 19, 20 and 24 are accepted residuals for Phase 4. Every carried row stays OPEN at its milestone. A carry moves an obligation; it does not discharge it [CLOSURE-02].

**What can still run in parallel:** the restricted-copy dispositions (row 17), which the closure order keeps separate, and the commit proposal [CLOSURE-00 item 5].

**Decisions already taken by the human** [CLOSURE-00]:
- keep the 100,000-work target (row 9);
- record the local single-JVM measurements as the baseline (row 7);
- keep the abstract retention boundary (row 2);
- keep the source portfolio (row 3);
- keep the candidate run's REAL_RAW_EXTRACT refusal (row 4).

**Decisions still pending for the human:**
1. Accept the carried dispositions of rows 3, 5–11, 19, 20 and 24 as Phase 4 residuals. This is the R15 condition. Rows 11 and 3 are included here:
   - row 11: accept the G1 residue now, or wait for the dump-access run with row 9 [CLOSURE-02 row 11];
   - row 3: the arXiv and Semantic Scholar requirement stays OPEN. The portfolio decision leaves no source for it, so the human must decide how it is carried.
2. Row 24 scope: whether to order earlier J09 enrichment work, which would need an approved contract expansion and, for attachment to DBLP works, an entity-resolution label. Otherwise it stays at Phase 5 or 6 [CLOSURE-02].
3. One disposition per restricted-copy category (row 17).

Deferring a row whose source is (i) or (ii) moves it to a later phase and does not discharge it. For the 100,000-work run, a smaller final scale would need instructor approval and a written limiting factor [A:467].

## 10. Evidence index

### 10.1 Course HQ clarification items, verbatim

The record states that the text was relayed by the human from the instructor's Teams announcement on 2026-11-05, and that direct verification against Teams was not performed [4H/01]. The English renderings in this report are summaries. The source is the Vietnamese text:

> 1. Được dùng các tập con OpenAlex, Crossref và ORCID được chọn theo DOI. Phải mô tả cách chọn dữ liệu, cách tích hợp, quy tắc ghép bản ghi, độ bao phủ thực tế, thông tin từng nguồn bổ sung cho DBLP và cách xử lý dữ liệu thiếu hoặc mâu thuẫn.
>
> 2. Được dùng một tập con DBLP kể cả khi đồ thị có dưới 1 triệu cạnh đồng tác giả. Phải báo cáo số công trình, tác giả và cạnh thực tế, đánh giá hiệu năng của hệ thống phân tán ở nhiều kích thước dữ liệu và giải thích giới hạn của mẫu nhỏ.
>
> 3. Thầy khuyến nghị tổng chi AWS dưới $25 cho toàn dự án. Khi đến bước dùng AWS, cần cấu hình billing alerts, theo dõi chi phí và tắt tài nguyên sau khi dùng. Cảnh báo chi phí không tự chặn chi tiêu.

### 10.2 Paths

Every path below exists at `b0b05c77`, except entries marked "working tree", which belong to the coming closure commit. The assignment README is outside this repository and is cited by line. Some entries are background records for the slice history and are not cited inline.

| Tag | Path |
|---|---|
| A:n | `~/cs441-reference/course-project/README.md` at `a139f4a`, line n (outside the repository) |
| HQ-n | Item n of `docs/agent-runs/phase-04/phase-4h/01-course-hq-clarification.txt` (Vietnamese text, relayed by the human) |
| 4H/01 | `docs/agent-runs/phase-04/phase-4h/01-course-hq-clarification.txt` |
| LEDGER | `docs/agent-runs/phase-04/next-slice-4g/03-reconciliation.md` |
| JOBS:n | `modules/hadoop/JOBS.md`, line n |
| GATE-r12 | `docs/agent-runs/phase-04/phase-4k/gates/check-j34-r12/check.summary.txt` (the `b0b05c77` checkpoint gate) |
| GATE-C3 | `docs/agent-runs/phase-04/phase-4-closure/gates/check-closure-c3/check.summary.txt`, sha256 `3ec68f7fb54ada116276bebde0c3840a669f225109c2ae5a691f4c899649882c` (the closure gate of record; working tree) |
| TREE-C3 | `docs/agent-runs/phase-04/phase-4-closure/gates/tree.closure-c3.sha256` (the c3 tree pin; working tree) |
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
| X-OA-DEMO-V2 | `tests/adversarial/hadoop/src/test/resources/expected/openalex-demo-v2.expected.json` (working tree) |
| Closure tests | `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/NoSharedMutableStateAdversarialSpec.scala`; `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/SharedStateChecker.scala`; `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/NoSharedStateFixtures.scala`; `modules/hadoop/src/test/scala/scholarchain/hadoop/OpenAlexVenueSpec.scala`; `modules/hadoop/src/test/scala/scholarchain/hadoop/OpenAlexTrackedInputsSpec.scala`; `modules/hadoop/src/test/scala/scholarchain/hadoop/CandidateOpenAlexPinSpec.scala`; `modules/hadoop/src/test/scala/scholarchain/hadoop/IdentifierOpenAlexLabelSpec.scala`; `modules/hadoop/src/test/scala/scholarchain/hadoop/DblpPostCommitWithdrawalSpec.scala`; `tests/adversarial/hadoop/tools/expected_openalex_venue_demo.py` (working tree) |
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
| MANIFEST:n | `datasets/dataset-manifest.yaml`, line n (working tree; lines 102 and 273 cited for the closure) |
| SCHEMA:492 | `datasets/schemas/manifest-schema.md`, line 492 (working tree) |
| GITIGNORE | `.gitignore` (working tree; the `__pycache__/` and `*.pyc` lines) |
| CLOSURE-00 | `docs/agent-runs/phase-04/phase-4-closure/00-order.txt` (the human closure order; working tree) |
| CLOSURE-01 | `docs/agent-runs/phase-04/phase-4-closure/01-er-consult-bk2-reading.md` (working tree) |
| CLOSURE-02 | `docs/agent-runs/phase-04/phase-4-closure/02-row-dispositions.md` (working tree) |
| ACCEPTED | `docs/agent-runs/phase-04/phase-4-closure/reviewed-report-adf8b12e.md` (the accepted version, preserved; working tree) |
| MANIFEST-SCHEMA:530 | `datasets/schemas/manifest-schema.md`, line 530 |
| Samples | `datasets/samples/dblp-real/dblp-real-sample.xml`; `datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml`; `datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd`; `datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl`; `datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl` |
| Hadoop sources | `modules/hadoop/src/main/scala/scholarchain/hadoop/JobSupport.scala`, `DblpJobs.scala`, `GraphExportJob.scala`, `GraphExportPipeline.scala`, `CandidateBlockJobs.scala`, `CandidateJoinJobs.scala`, `CandidateCounters.scala`, `IdentifierObservations.scala`, `PipelineDriver.scala` (same directory) |
| Core sources | `modules/core/src/main/scala/scholarchain/domain/SourceAssertions.scala`, `modules/core/src/main/scala/scholarchain/domain/Validation.scala`, `modules/core/src/main/scala/scholarchain/domain/Wire.scala`, `modules/core/src/main/scala/scholarchain/domain/WireEnums.scala`, `modules/core/src/main/scala/scholarchain/config/ConfigLoader.scala` |
| Spark | `modules/spark/src/main/scala/scholarchain/spark/GraphExportReader.scala`; `modules/spark/src/test/scala/scholarchain/spark/GraphExportReaderSpec.scala`; `modules/spark/src/test/scala/scholarchain/spark/GraphExportReaderBoundSpec.scala` |
| Ownership and human gates | `docs/agents.md`; `CLAUDE.md` |
