# 4J-A design freeze: J09 `GraphCandidateExportJob`, mention level, DBLP only (orchestrator; reconciled from `11`)

**Authority:** `10` (4J-A only), together with the ratified D-J1 to D-J5 (`00`) and the approved plan, read in the order of `next-slice-4j/11` §3.

**This freeze authorizes no implementation.** Decisions that change graph semantics, retention or a ratified boundary are listed in §11 for the human. Until each is decided, the conditional parts named there stay conditional.

**Scala boundary:**
- New contracts go in `modules/core`, as shared source compiled in both `core` (Scala 3) and `core212` (Scala 2.12), with the same behaviour and the same vectors in each (domain-engineer).
- J09 is Scala 3 `modules/hadoop`.
- The reader is Scala 2.12 `sparkAnalytics`, depending only on `core212`, with no Hadoop-module dependency.
- No build change is expected.

## 1. Run shape (unanimous in `11`)

**J09 is a standalone run with its own driver,** `GraphExportPipeline`. It has its own `RunId`, run directory, `run-manifest.json`, `run-outcome.json` (`graph-export-run-outcome-v1`, Hadoop-local) and commit. It reads **exactly one** completed DBLP pipeline run (J01, J07, J08).

**Why not a fourth stage of `DblpPipeline`:** that would change `run-completion-v1`, a ratified contract that requires exactly three jobs (`PublicationGate.scala:776, :893`), and it would break every DBLP, identifier and candidate upstream test (`11`, test Q6). It is not proposed.

**Layout:** `<runRoot>/snapshot=<label>/run=<runId>/GraphCandidateExportJob/output/`, which is the **export root**. It holds:
- the four table directories;
- `graph-export-manifest.json`.

`PublicationGate.open` gets an additive branch that refuses the J09 job name (`GraphExportGateRequired`), so no existing gate takes a J09 run.

**Parameters.** `GraphExportParams(upstream, snapshot, runId, runRoot, baseCommit, treeStatement, splitBytes, reducers, bounds)`, after `IdentifierRunParams`.
- The `runId` can be injected, for parity tests (I4).
- There is no evidence-class parameter.
- **J09's `snapshot` must equal the upstream's label.**

## 2. Upstream artifacts, binding, completion and evidence classes (item 1 of the order)

### 2.1 What J09 reads from the one DBLP run

| Artifact | Use |
|---|---|
| J01 `works` | rows (`work-v1`) |
| J07 `teams` | rows (`publication-team-v1`) |
| J07 `authorships` | rows (`authorship-v1`) |
| J08 `pairs` | rows (`coauthor-pair-candidate-v1`) |
| J01 `mentions` | line count only. **Not exported** |
| `run-completion.json`, the three `job-completion.json` files, `run-outcome.json`, `run-manifest.json` | verified, and their SHA-256 values recorded |

**Not read:** venues, conflicts, rejects, `stats`, `oversize-teams`.

### 2.2 The J09-only opener, `PublicationGate.openDblpRunForExport`

It is `private[hadoop]`, in a "Phase 4J additions (additive only)" section. In order:
1. `openDblpExtractEvidenceAccepting(fs, runDir, runId, snapshot, GraphExportUpstream.EvidenceClasses)`, **unchanged**.
2. Re-read `run-completion.json`, and require its hash to equal `evidence.runCompletionSha256`. Then run `openJob` on **J07 and J08**, each `completionSha256` equal to that completion's digest.
   - This re-verifies the J07 and J08 files.
   - It closes the gap that `openDblpExtractEvidenceAccepting` "does not re-verify the J08 pair files" (`JOBS.md:780`).
   - It also verifies J07's snapshot (`11`, test Q3, mixed-snapshot case b).
3. **The chain:**
   - J07's `inputs` must equal J01's `works` listing;
   - J08's `inputs` must equal J07's `teams` listing.
4. Re-read `run-outcome.json` and require its hash to equal `evidence.runOutcomeSha256`. Its `jobs[]` must hold exactly J01, J07 and J08, each with `finalState` SUCCEEDED.
5. Read `run-manifest.json`. It must have `schemaVersion` `run-manifest-v1`, the same runId and snapshot, `evidenceClass` equal to the outcome's, and `policyVersion` in `DblpFieldAssembly.AcceptedPolicyVersions`.

**Binding.** The upstream is opened at U1 (before the pre-scan), U2 (after the job) and U3 (before staging). Any hash difference is FAILED `UPSTREAM_CHANGED`, with nothing committed.

### 2.3 Evidence classes: the raw-extract permission scoped to J09 (D-J2)

- **New** `object GraphExportUpstream { val EvidenceClasses = Set(REAL_RESERIALIZED, SYNTHETIC, REAL_RAW_EXTRACT) }`, in a new `GraphExportPublication.scala`.
  - It is an explicit list, never derived from `EvidenceClass.values`.
  - It is read only by `openDblpRunForExport`.
- **Unchanged, and pinned by a new spec:**
  - `UpstreamRoles.evidenceClasses`;
  - `identifierEvidenceClasses`;
  - `RunOutcomeReader.dblp`;
  - `openDblpExtract`, `openDblpExtractEvidence`, `openUpstream`;
  - `CandidateUpstreams.evidenceClasses`.

  The existing pin specs `DblpRawExtractEvidenceSpec`, `IdentifierSourcePairingSpec` and `SourceEvidencePinSpec` stay as they are.
- **"Mixed classes across J01, J07 and J08" cannot happen inside one run:** a run carries its class once. The case becomes three checks:
  - a class outside the set: `OUTCOME_NOT_SUCCEEDED`;
  - a run manifest whose class differs from the outcome's: `EVIDENCE_CLASS_MISMATCH`;
  - more than one upstream given: refused by the parameter shape.

## 3. The export rows (item 2 of the order)

### 3.1 Tables, graph roles and units

**Every row is the upstream line copied byte for byte.** J09 decodes each line with the core codec and requires that `write(read(line)) == line`. Rows keep their upstream `provenance`: source record, upstream `runId`, upstream `policyVersion`, producer. **J09's own RunId and policy appear only in the manifest** (OD-2).

| Table | Record | Mention-level graph role | Row unit | Natural key; multiplicity |
|---|---|---|---|---|
| `works` | `work-v1` | **work nodes** | one DBLP work published by J01 | `workId`; unique |
| `authorships` | `authorship-v1` | **mention nodes**, and the **mention-to-work (AUTHORED-role) edge** of each mention | one author slot: (work, position) | `mentionId`; unique. Exactly 1 work edge per mention |
| `teams` | `publication-team-v1` | per-work team: mention IDs in author order | one work | `workId`; unique |
| `pairs` | `coauthor-pair-candidate-v1` | **mention-pair edges**: undirected, canonical `mentionIdA < mentionIdB` (unsigned UTF-8) | an unordered pair of distinct mentions on one work | `(mentionIdA, mentionIdB)`; unique. **Edge multiplicity is 1** |

**Why multiplicity is 1.** A mention ID hashes its `workId`, so an endpoint pair belongs to one work, and J08 writes one line per `workId|A|B`. That rests on the 128-bit hash being collision-free.

**Not exported:**
- a separate `mentions` table. It is redundant with `works.authors[]` and has no year;
- `graph-node-v1` and `graph-edge-v1`. `COAUTHORED_WITH` requires researcher endpoints. Mapping rows to graph records is Phase 6 work;
- J03 and J04 observations or groups.

**No new row contract and no new stable-ID formula.**

### 3.2 Count units

The manifest names every count at mention level (D-J1). These names are never used: researcher, author, coauthor, collaboration.

| Manifest count | Unit | Must equal |
|---|---|---|
| `workNodeCount` | works | J01 `PUBLISHED_WORKS` = `works` lines = J07 `TEAMS` = `teams` lines |
| `mentionNodeCount` | author slots | `authorships` lines = Σ `teamSize` = J01 `PUBLISHED_MENTIONS` = J01 `mentions` lines |
| `authoredEdgeCount` | mention-to-work links | `mentionNodeCount` |
| `mentionPairEdgeCount` | unordered mention pairs within one work | `pairs` lines = J08 `EMITTED_PAIR` = completion `emittedPairs` = `pairBudget` = Σ n(n−1)/2 **re-derived by J09 from `teams`** |
| `isolatedMentionCount` | mentions with pair-degree 0; only solo works produce them. Each still has its one work edge | J07 `TEAMS_SOLO` |
| `zeroAuthorWorkCount` | works with no mention node | J07 `TEAMS_ZERO_AUTHOR` |
| duplicates | J08 `DUPLICATE`, read from the **J08** entry of `run-outcome.json` `jobs[].counters`. A missing counter reads as 0, since a zero-pair run has no key | **0, or J09 refuses** |

**Not refused:** J01's own `DUPLICATE`, which is a legitimate upstream count.

### 3.3 The same person appearing on two works

**At mention level, two occurrences are two distinct mention nodes.** That holds even with the same DBLP name, the same DBLP homonym suffix (for example "Yong Chen 0011") or the same DBLP-asserted ORCID.
- They have **no edge, no merge and no shared derived key** in the export.
- `researcherId`, `resolution` and `confidence` are null, which means **"not evaluated"**, not UNRESOLVED.

**The mention-level coauthor graph is a disjoint union of per-work cliques:**
- a team of n gives K_n;
- a solo work gives one isolated mention;
- a zero-author work has no mention node.

**A repeated name inside one work** gives two mentions, and J08 pairs them. This is not a J08 `DUPLICATE`. It carries no flag. Phase 5 and 6 must not let it become a researcher self-loop silently.

**Phase 6 consequence (`11`, spark §5).** On this export, components equal works, and degree equals team size minus 1. Breadth, repeat intensity, bridges and communities are **undefined** until there is a researcher-level identity.

**Identity labels** (ER `11`) go in the manifest's `nonIdentityFields` and in the `JOBS.md` J09 section:
- `works:authors[*].rawName`, `works:authors[*].normalizedName`: "DBLP source text (homonym digits included) / its folding; provider assertion; not an identity; no match decision";
- `works:authors[*].sourceAuthorIds`: "DBLP-asserted ORCID from the `orcid` attribute; token check only; never a researcherId";
- `works:authors[*].homonymSuffix`: always null under `dblp-slice-v1`/`v2`; not parsed;
- `authorships:researcherId`, `resolution` and `confidence`: null, meaning "not evaluated";
- `mentionId`: "one occurrence (workId, position, rawName); never a person ID".

### 3.4 Traced example: `dblp:conf/igarss/ChenHW17` (S2)

The IDs are observed in the tracked S2 run outputs (`11`, domain). A fresh run differs only in `provenance.runId` and the policy label.

- **The source record** is `{DBLP, 2026-10-03, conf/igarss/ChenHW17}`, with year 2017.
- **`works/year=2017/`:** 1 row, `workId` `dblp:conf/igarss/ChenHW17`, embedding 3 mentions:
  - position 0, "Yong Chen 0011", `mnt1:127334e7f24d8d50ca5b4c1c2b45d4a4`;
  - position 1, "Yong Han", `mnt1:c787b8174b7cddb3fe877737a62b493d`;
  - position 2, "Fuzhong Weng", `mnt1:14af081080bd78e4a7b776412f97b239`;
  - `sourceAuthorIds` is `[]` for each.
- **`authorships/year=2017/`:** 3 rows. These are the **3 mention nodes** and the **3 mention-to-work edges**, with `researcherId`, `resolution` and `confidence` null.
- **`teams/year=2017/`:** 1 row, `mentionIds` = [127334…, c787b8…, 14af08…], `teamSize` 3.
- **`pairs/year=2017/`:** 3 rows = C(3,2), the **3 mention-pair edges**:
  - (127334…, 14af08…) at positions (0, 2);
  - (127334…, c787b8…) at (0, 1);
  - (14af08…, c787b8…) at (2, 1). Pairs are ordered by ID, not by position.
- **For this work:** 0 isolated mentions, not zero-author. Each edge has multiplicity 1.

## 4. The manifest and the canonical function (`modules/core`, domain-engineer)

### 4.1 `graph-export-manifest-v1`

**Its own registry,** `GraphExportContracts`. It is not added to `DomainContracts`, which would break six specs that assert exactly 20 records (`11`, test Q6).

**Fields:**
- `schemaVersion`.
- **`content`, run-invariant**, compared byte for byte by criteria 5 and 13:
  - `level`: `ExportLevel`, the single member `MENTION`;
  - `source`: `DBLP`;
  - `snapshot`;
  - `evidenceClass`: `ExportEvidenceClass`, exactly {`REAL_RESERIALIZED`, `SYNTHETIC`, `REAL_RAW_EXTRACT`}, pinned;
  - `matchDecisions`: `NONE`, an explicit absence (ER);
  - `upstreamPolicyVersion`;
  - `exportPolicyVersion`: `graph-export-v1`, value owned by hadoop-engineer;
  - `partitionColumn`: `year`;
  - `nullPartitionValue`: `__HIVE_DEFAULT_PARTITION__`;
  - `maskToken`: `MASKED-RUN-ID`;
  - `tables`: exactly `authorships`, `pairs`, `teams`, `works`, in that order. Each has `name`, the pinned `recordSchemaVersion`, `rowUnit` (`MENTION`, `MENTION_PAIR`, `WORK`, `WORK`), `rowCount`, the pinned `maskedPaths`, `maskedDigest` (`sha256:` plus 64 hex), and `partitions` = `[{value, rowCount}]`, non-empty partitions only, ascending by unsigned UTF-8;
  - the counts of §3.2;
  - `nonIdentityFields` of §3.3.
- **`run`, run-variant** (the closed set of `08` B-3):
  - `exportRunId`;
  - `producingCommit`;
  - `upstream`: `runId`, `snapshot`, `runCompletionSha256`, `jobCompletionSha256s` (J01, J07, J08), `runOutcomeSha256`, `runManifestSha256`;
  - `exportJobCompletionSha256`;
  - `files`: `[{table, path, bytes, sha256}]`. Each `path` is relative to the export root, for example `pairs/year=2017/part-r-00000`;
  - `provenance` (`provenance-v1`): `producer` `GraphCandidateExportJob`, `sources` `[]`, `sourcesPointer` `upstream-dblp-run`, `runId` = `exportRunId`, `policyVersion` = `exportPolicyVersion`.
- **No absolute path, clock value or Double anywhere.**

**Validator rules** (core tests, identical in both variants):
- exact table set, order, schemas and masked paths;
- each table's partition counts sum to its `rowCount`;
- each partition label is 4 digits within `Limits.MinYear`..`MaxYear`, or the null token;
- `works` and `teams` have identical partition lists;
- `authorships` and `pairs` partitions are subsets of `works`'s;
- the count identities of §3.2;
- an empty table has `rowCount` 0, `partitions` `[]` and the empty-content digest;
- `upstream.snapshot` = `content.snapshot`;
- `provenance` agrees with `run`;
- every `files` path is relative, with no `..`, and is listed once;
- the `files` list matches the tables and partitions.

### 4.2 `GraphExportCanonical`: the mask and digest (resolves `11` §2 items I1 and I2)

**The mask set M is closed, 5 paths:**
- `works`: `provenance.runId` and `authors[*].provenance.runId`;
- `authorships`, `teams`, `pairs`: `provenance.runId`.

**Path syntax:** keys joined by `.`; `[*]` means every element of that array.

**Masking is strict tree replacement:**
1. Decode with the table codec, and require a canonical re-encode.
2. `WireJson.parse`.
3. Every M path must resolve, and each terminal must be a string that parses as a `RunId`. Otherwise `Left`; nothing is skipped silently.
4. Replace each with the JSON **string** `"MASKED-RUN-ID"`. It is deliberately not a valid RunId.
5. `WireJson.render`.

**Never by text substitution.**

**Canonical table content:** the masked lines sorted by unsigned UTF-8 bytes, each followed by `\n`, duplicates kept. An **empty table is the empty byte string**, with digest `sha256:e3b0c442…b855`. The digest is plain SHA-256.

**Builder:** a streaming builder accepts non-decreasing lines and fails on any line out of order.

**Placement:** `modules/core`, so that Hadoop and the tests compute identical bytes. test-engineer keeps an **independent oracle** that masks by tree walk.

## 5. The J09 job (hadoop-engineer)

| Item | Frozen choice |
|---|---|
| Input | `MultipleInputs` with `PublishedLinesInputFormat` over the four gated tables |
| Map key | `workId␀tag␀subkey`. Tags: 1 work, 2 team, 3 authorship (10-digit position), 4 pair (`A␀B`). A work's keys are contiguous and sorted |
| Map value | The upstream line, byte for byte. The mapper decodes it and checks runId, snapshot, source and policy against the upstream. A mismatch raises an `INTEGRITY` signal |
| Partitioner | `WorkScopePartitioner`: a hash of the bytes before the first ␀ |
| Combiner | None |
| Reducer | Per work, streaming: one work; one team with the work's year; exactly `teamSize` authorships at positions 0..n−1, matching the team's IDs, with null `researcherId`/`resolution`/`confidence`; exactly n(n−1)/2 pairs, endpoints in the team, positions and `teamSize` consistent; every row's year equal to the work's year. A repeated key is FAILED `DUPLICATE_ROW` (byte-equal values) or `CONFLICTING_ROW` (different values) |
| Outputs | `<table>/year=YYYY/part-r-NNNNN`, and `year=__HIVE_DEFAULT_PARTITION__` for a null year. Only non-empty partitions are written. **No `stats`, `rejects` or other directory under the export root** |
| Reducers | 2 by default; a run parameter. Speculation off. `LocalJobConfig.forRun`, so scratch is under the run directory |
| Compression | Map output `DefaultCodec`. **Final output uncompressed JSONL** (D-J3), UTF-8, no BOM, one object per line ending in LF |
| Counters | A closed catalog: `ScholarChainIngest` and `ScholarChainExport` (`INPUT_<T>`, `EXPORTED_<T>`, `MENTIONS_IN_TEAMS`, `TEAMS_ZERO_AUTHOR`, `TEAMS_SOLO`, `NULL_YEAR_WORKS`). Per-partition counts come from line counts of hash-verified files, never from counters |
| Rejects | None. Any inconsistency is a typed REFUSED or FAILED, and nothing is dropped. Exported rows equal upstream rows |
| Bounds | `maxInputBytes` 64 MiB, `maxInputRecords` 2,000,000, `maxRecordBytes` 8 MiB, `maxPartitions` 1024, `maxWorkDirBytes` 256 MiB, deadline 180 s, kill grace 10 s. Not evaluated for corpus scale |
| Idempotency | An occupied run directory is refused. A new attempt needs a new RunId. Nothing deletes anything |

## 6. Reconciliation, refusals, publication and determinism (item 3 of the order)

### 6.1 Refusal order

**Before the run directory is created** (nothing is written):
- parameter errors;
- `UNSAFE_RUN_PATH`, on the J09 root and the upstream;
- an upstream and J09 directory that contain each other: `UPSTREAM_SET_INVALID`;
- an occupied J09 run directory.

**After the run directory and `run-manifest.json` are created,** a refusal writes a REFUSED `run-outcome.json` and nothing under `output/`. This follows the identifier-run precedent, so every upstream refusal leaves an auditable record. That settles hadoop's H3 timing point. In gate order:
1. `UPSTREAM_REFUSED`, with the gate's inner reason: `MISSING_RUN_COMPLETION` (incomplete, staged-only or revoked), `MALFORMED_RUN_COMPLETION`, `WRONG_RUN_ID` (foreign), `WRONG_SNAPSHOT`, `COMPLETION_MISMATCH`, the `openJob` reasons (`MISSING_FILE`, `WRONG_SIZE`, `WRONG_HASH`, …), `CHAIN_MISMATCH`, `OUTCOME_NOT_SUCCEEDED` (which covers a class outside the J09 set and `REVOCATION_FAILED`), `EVIDENCE_CLASS_MISMATCH`, `UNSUPPORTED_UPSTREAM_POLICY`.
2. `UPSTREAM_DUPLICATE_PAIRS`: J08 `DUPLICATE` ≠ 0.
3. `UPSTREAM_COUNT_MISMATCH`: any §3.2 identity fails among counters, completion and line counts, **including the J09 re-derived Σ n(n−1)/2 from `teams`**. Re-deriving closes `11` test Q3, duplicate layer 4.
4. `INPUT_LIMIT_EXCEEDED`.
5. **The pre-scan**, one read per file, checked against its listed hash: `UPSTREAM_CHANGED`, `RECORD_LIMIT_EXCEEDED`, `UPSTREAM_LINE_TOO_LARGE`, `UPSTREAM_DECODE_FAILED`, `UPSTREAM_SOURCE_MISMATCH` (a row's runId, `SourceRef.snapshot` or source differs: the mixed-snapshot case c), `PARTITION_LIMIT_EXCEEDED`.

**After the job, FAILED with nothing published:**
- a reducer `INTEGRITY` failure (`DUPLICATE_ROW`, `CONFLICTING_ROW`, `EXPORT_ROW_MISMATCH`);
- an output invariant failing: exported line counts per table and per partition must equal the pre-scan expectations and the §3.2 counts;
- `UPSTREAM_CHANGED` at U2 or U3;
- a bound exceeded (`BOUND_EXCEEDED`, never truncation).

**Typed result fields are asserted, never detail text.** The exact wire names are frozen as listed. Any name not yet in code is added in 4J-C under this list.

### 6.2 The publication boundary: how incomplete output is kept from consumers

**The commit point is a single atomic rename,** `output/_graph-export-manifest.json.tmp` → `output/graph-export-manifest.json`.

**Order:**
1. Verify the job and write `GraphCandidateExportJob/output/job-completion.json`, which is Hadoop-local.
2. U3 recheck.
3. Stage the manifest.
4. Final watchdog sample.
5. Render the outcome to a stable length, and check the byte bound.
6. Rename (the commit).
7. Write the outcome text that was counted.

**Withdrawal:** `settle` renames to `_graph-export-manifest.json.revoked`.

**Final states:** `NOT_STAGED`, `STAGED_NOT_COMMITTED`, `COMMITTED`, `REVOKED`, `REVOCATION_FAILED`.

**Guarantees to re-prove with seams and no sleep:** the J09 analogs of I-G1 to I-G10, I-G12, I-G14 and I-G17. Seams: `afterJob`, `beforeStage`, `beforeFinalSample`, `afterCommit`. **I-G11, a crash after the commit and the concurrent-reader window, stays documented only.**

**Consumers:**
- **Hadoop-side consumers** go through a public J09 gate, `PublicationGate.openGraphExport`. It requires:
  - the manifest at its final name, decoded strictly;
  - no `_*.tmp` or `_*.revoked` sibling;
  - `run-outcome.json` with outcome SUCCEEDED, exit 0, `exportRunCompletion` COMMITTED and `exportManifestSha256` equal to the hash of the manifest it read;
  - every listed file present with its bytes and SHA-256, and no unlisted file.
- **The Spark reader** uses only `core212` contracts, so it **cannot read the Hadoop-local outcome**. It requires the manifest at its final name with no `_*.tmp` or `_*.revoked` sibling, the exact layout, the per-file SHA-256 values, the row checks and the counts (§8).
  - **Residual:** a `REVOCATION_FAILED` run, where the rename back failed after a post-commit failure, would still look published to Spark. This is the same class as I-G11. It is recorded, not closed.

**Post-success upstream withdrawal** (hadoop H3). The export is self-contained, with its own hashes. A later withdrawal of the upstream is not re-checked by the J09 gate, unlike identifier run I-G13. **This is a documented residual.**

**The run-outcome binding gap is pre-existing.** No upstream completion digest binds `run-outcome.json`, so its class and counters rest on the outcome text. J09 records its hash, and cross-checks the class against `run-manifest.json` and the counters against the completion and line counts. That narrows the gap without closing it.

### 6.3 Determinism (criterion 5)

**The masked comparison.** M is the set in §4.2. The before-mask, after-mask and run-invariant checks of `11` test Q5 apply:
- every M path exists before masking;
- no `run-[0-9a-f]{32}` remains after masking;
- `content` holds no RunId, completion digest, `/`-leading value or timestamp.

**The variants:**
- **(a)** Two different upstream RunIds, same snapshot label: the canonical masked contents are equal for every table, and `content` is byte-equal.
- **(b)** Reducers 1 and 2 for **both** the upstream and J09, with pinned RunIds: the unmasked sorted line multisets are equal for every table and partition, `content` is byte-equal, and `run` is compared for shape only.
- **(c)** Repeated with pinned RunIds and equal reducer counts: as (b), and the part files are byte-identical.

**The masked digest at scale.** J09 computes each table's masked digest after the job, on the driver, by sorting masked lines in memory. That is bounded by `maxInputBytes` 64 MiB. **Before any corpus-scale run, the 100k experiment, this must move to a single-reducer MapReduce sort stage.** That is recorded as residual R-4J-A-1.

## 7. Independent expected values and fixtures (item 4 of the order)

### 7.1 The independent tool, prepared before J09 code (4J-B, test-engineer)

**The tool:** `tests/adversarial/hadoop/tools/expected_graph_export.py`.
- Standard library only, run as `python3 -I -B`, with `--check` and `--format-proof`.
- It does its own expat parse, applying the J01, J07 and J08 rules of `JOBS.md`.
- It reads no `modules/**` path.
- Its framing and assembly logic is copied from the 4F tool, never imported.

**Cross-checks (exit 1 on any disagreement):**
- S1 per accepted record, and the J07 and J08 counters: `expected/dblp-types-raw.expected.json`;
- the S1 sidecar: 40 records;
- S2: the sidecar, `identifier-demo.expected.json`, and the hand counts at `DblpTrackedInputsAdversarialSpec.scala:15-18`;
- the mention-ID formula: `id-vectors.independent.json`;
- `--format-proof` against the tracked baseline `docs/agent-runs/phase-04/phase-4f/raw/baseline/fixture-r1`.

**Outputs:**
- the frozen `tests/adversarial/hadoop/src/test/resources/expected/graph-export.expected.json`;
- the generated `tests/adversarial/hadoop/src/test/resources/graph-export/graph-export.synthetic.xml`.

**Contents, per input:**
- input path, bytes and SHA-256, with declarations and their SHA-256 for S1;
- evidence class, snapshot, policy;
- all §3.2 counts and the team-size histogram;
- per-table, per-partition counts;
- masked canonical digests per table, with per-partition diagnostics;
- **with the fixture RunIds pinned (`7.3`), the full predicted unmasked lines and their digests.**

Their SHA-256 values are recorded in a 4J-B gate record **before any J09 code lands.**

**Hand values** (`11`; all counts at mention level):

| Input | Works | Mention nodes | Teams | Mention-pair edges | Team-size histogram | Isolated mentions | Zero-author works | Null-year partition (works/authorships/pairs) |
|---|---|---|---|---|---|---|---|---|
| S2 `dblp-real-sample.xml` (REAL_RESERIALIZED) | 10 | 25 | 10 | 38 | {1:5, 2:1, 3:2, 5:1, 7:1} | 5 | 0 | none |
| S1 `dblp-raw-subset-v1.part-01.xml` (REAL_RAW_EXTRACT; declarations `dblp-2023-06-28.char-entities.dtd`) | 32 | 43 | 32 | 239 | {0:15, 1:13, 2:2, 4:1, 22:1} | 13 | 15 | 3/0/0 |
| Synthetic (proposed, §7.2) | 8 | 21 | 8 | 71 | {0:2, 1:2, 2:2, 3:1, 12:1} | 2 | 2 | 3/13/66 |

**S2 per year (works/authorships/pairs):** 1973 1/1/0, 1978 1/1/0, 1981 1/1/0, 1983 1/2/1, 1988 1/1/0, 2002 1/3/3, 2005 1/1/0, 2007 1/5/10, 2017 1/3/3, 2022 1/7/21.
- So `pairs` has only 5 partitions (1983, 2002, 2007, 2017, 2022). Partition lists are per table.

**S1 per year:** as in `11` (test Q1).
- Its null-year partition exists only in `works` and `teams`: three zero-author `dblpnote` works.
- Accepted-work DBLP-asserted ORCIDs number **13 in S1 and 1 in S2**. The figure "38" in `11` L3 counted every `orcid=` line, including those on rejected and editor elements.

### 7.2 The synthetic input (tool-generated, hand-checkable)

**Works:**

| Key | Authors | Year |
|---|---|---|
| `w00` | none | 2001 |
| `w01` | "Ada Solo" | 2001 |
| `w02` | "Ola Nord 0001", "Zoë Ångström" (NFC) | 2002 |
| `w03` | "Kim Lee", "Kim Lee", "Ola Nord 0001" | 2003 |
| `w12` | "Big 01" to "Big 10", "李小龍", "𝔄rnold" (U+1D504) | none |
| `w01n` | "Łukasz Żółć" | none |
| `w00n` | none | none |
| `w02d` | NFD "Zoë Ångström", "Ａlpha Αλέξανδρος" (U+FF21) | 2002 |

**What it covers:**
- a repeated name inside one work ("Kim Lee" in `w03`);
- **the same suffixed name on two works** ("Ola Nord 0001");
- a team of at least 10 with no year (`w12`);
- Unicode, and the UTF-8 against UTF-16 sort trap (U+FF21 and U+1D504);
- zero-author and solo works, with and without a year.

**Conditional on H-D (§11):** the two "Ola Nord 0001" occurrences also carry the **same synthetic ORCID** from the approved synthetic block (`phase-4h/12` §7). That gives the "same ORCID on two works" case the ER consult asked for.

**Also reused (existing tracked synthetic inputs):**
- `adversarial-types.synthetic.xml`, with a 101-author team (5050 pairs) and 9 null-year works;
- `datasets/samples/fixtures/dblp-seed-works.synthetic.xml`, which puts authorships and a pair into the null partition.

### 7.3 The bounded fixtures (D-J4; content conditional on H-A, §11)

**Two tracked fixtures,** both produced in 4J-C from S2 and S1 runs with **pinned upstream and J09 RunIds**. The RunIds are chosen and recorded in the 4J-B gate record before J09 code.

| Fixture | Source |
|---|---|
| `modules/spark/src/test/resources/graph-export/**` | S2, REAL_RESERIALIZED: 10, 25, 10, 38 |
| `modules/spark/src/test/resources/graph-export-s1/**` | S1, REAL_RAW_EXTRACT: 32, 43, 32, 239 |

**The exact file set of each fixture:**
- the four table directories with their `part-r-*` files;
- `graph-export-manifest.json`;
- `fixture-provenance.json`: source sample ID and SHA-256, declarations SHA-256 for S1, the upstream and J09 RunIds, snapshot, evidence class, producing commit, policy versions;
- **nothing else.** No `run-manifest.json`, `run-outcome.json`, `job-completion.json`, `_SUCCESS`, `.crc`, `_*.tmp` or `_*.revoked`.

A verbatim copy of the run tree would carry absolute paths (`11`, test Q2), which is why the set is closed. **No absolute path anywhere** (criterion 14).

**Field content: rows pass through unchanged, so the fixtures contain the reviewed record fields of `work-v1`, `authorship-v1`, `publication-team-v1` and `coauthor-pair-candidate-v1`, all derived from the tracked samples.** That includes titles, normalized titles, DOIs, source URLs, venue IDs and record types, besides names and DBLP-asserted ORCID iDs. **This is decision H-A.**

**DBLP-asserted ORCID iDs keep source attribution.** They sit inside `works.authors[].sourceAuthorIds`, whose row provenance names the DBLP record, and the manifest labels them in `nonIdentityFields`.

**No ORCID pilot data and no other run tree.**

### 7.4 The parity spec: criteria 13, 14 and 15.4 (4J-E, test-engineer)

**The spec:** `GraphExportFixtureParitySpec`.
1. It reads the sidecar strictly, with its values also hard-coded in the spec. Its input digests must equal the tracked S2 and S1 files.
2. It runs the DBLP pipeline with pinned `runId` and snapshot, then J09 with its pinned `runId`. It reads J09 output only through `openGraphExport`.
3. **It compares, per table and partition:**
   - unmasked sorted line multisets;
   - `content` byte for byte;
   - `run` for shape;
   - masked digests three ways: the core function, the spec's own tree-walk oracle, and the frozen expected file. All three must equal the fixture manifest's.
4. It checks absolute paths at the text and JSON level, and the exact file set.

It uses the 4J-0 hardened helpers (G-3).

## 8. The Spark reader (4J-D, spark-engineer; Scala 2.12, `core212` only)

**The API:** `GraphExportReader.open(spark, exportRoot): Either[Refusal, ValidatedExport]`. It is fail-closed. Each step runs only if the previous one passed:
1. **On the driver,** using metadata only:
   - the manifest at its final name, strict `core212` decode, schema version checked first;
   - no `_*.tmp` or `_*.revoked` sibling;
   - the table set and record schemas exact;
   - the evidence class in the pinned set;
   - `level` = MENTION.
2. **Layout:** a Hadoop `FileSystem` listing of names only. Partition directories and files must equal the manifest, with nothing extra, missing, hidden or `_`-prefixed.
3. **On executors:** stream a SHA-256 of each listed file, join it with the expected value, and `count()` the mismatches, which must be 0.
4. **On executors:** read exactly the listed paths. In `mapPartitions`, decode with the `core212` codecs, not Spark's JSON source, giving `(partition, outcome ∈ {OK, DECODE_FAILED, PARTITION_MISMATCH, NOT_MENTION_LEVEL})`.
   - `NOT_MENTION_LEVEL` means any non-null `researcherId`, `resolution` or `confidence`, or any `orcid:`, `scr1:`, `md1:`, `ce1:` or `ge1:` value.
5. **Counts:** a full outer join against the manifest's expected `(partition, OK)` counts, filtered on mismatch. The driver receives only `Long`s.
6. **Cross-table checks,** each by `count()` of a `subtract` both ways:
   - team `mentionIds` exploded equal the authorships mention set;
   - pairs re-derived from teams equal the `pairs` table;
   - distinct keys equal row counts, which shows multiplicity 1.

**Refusal codes** are Spark-local (SP-7), as listed in `11` (spark §3). `ValidatedExport` exposes table handles only after every check passes.

**No masked digest in the reader** (SP-5). Digest equality is proved by the Scala 3 parity spec.

**The test:** `GraphExportReaderSpec`. It reads both tracked fixtures, located through `getResource` on a marker.
- It asserts acceptance plus the hand values of §7.1, through the reader and through separate `count()` calls.
- It asserts every refusal, each on a temporary copy under `target/`. A synthetic null-year authorship row is covered on a temporary copy.
- It asserts that no sidecar or row has an absolute path.

**"No `collect()`" is shown three ways:**
- a `SparkListener` in a job group asserts that every final-stage call site starts with `count at`, with a positive `collect` control in another group and a bounded wait;
- the grep backstop `git grep -n -E "\.(collect|collectAsList|collectAsMap|toLocalIterator|take|takeOrdered|top|first|head|show|countByKey|countByValue)\b" -- modules/spark/src/main` must be empty;
- review.

**"No Hadoop-module dependency" is shown three ways:**
- `checkScalaBoundary` in `sbt check`;
- the `classLoads` probe: `scholarchain.hadoop.PublicationGate` must not load;
- `git grep "scholarchain.hadoop" -- modules/spark` must be empty.

**Spark caveats:**
- The `year=` directory key shadows the row's `year` under partition discovery. That is why the reader decodes rows and compares the year, and why Phase 6 must read through `ValidatedExport`.
- The fixtures must hold no `.crc` file.

## 9. Owners, stages and files

**4J-B** (after this freeze is approved and the §11 decisions are made):
- **domain-engineer:** `modules/core/src/main/scala/scholarchain/domain/GraphExport.scala` (manifest, enums, canonical function, registry) and `GraphExportSpec.scala`;
- **test-engineer:** `tests/contracts/.../GraphExportContractSpec.scala`, `graph-export-vectors.independent.json` and `tests/contracts/tools/gen_graph_export_vectors.py`; the expected-values tool, the frozen expected file and the synthetic XML.

**4J-C, hadoop-engineer:**
- `GraphExportPipeline`, `GraphExportPublication.scala`, the job, mapper, reducer and partitioner;
- the `PublicationGate` additions;
- `LocalGraphExportRunner`;
- module specs, including the evidence-pin spec, and `GraphExportTestSupport` over the hardened helpers;
- the J09 section of `JOBS.md`, with stale `:3` and `:344` fixed;
- the two fixtures.

**4J-D, spark-engineer:** `GraphExportReader.scala` and `GraphExportReaderSpec.scala`.

**4J-E, test-engineer:**
- `GraphExportFixtureParitySpec`;
- `GraphCandidateExportAdversarialSpec`;
- the `HadoopTestWiringSpec` list. That file is in the accepted 4J-0 delta, so the orchestrator re-pins it.

**4J-F:** the final check (G-1 to G-3) and code-reviewer.

## 10. Mapping to the approved acceptance criteria (`next-slice-4j/08` consolidated, as amended by `10` and `11`)

| # | Criterion | Where this design meets it |
|---|---|---|
| 1 | Count reconciliation; `DUPLICATE` ≠ 0 refused | §3.2, §6.1 (2, 3), the reducer (§5); hand values §7.1 |
| 2 | Provenance on every row | §3.1: upstream provenance kept byte for byte; J09 provenance in the manifest |
| 3 | Partitions | §5 outputs, §4.1 validator, §8 step 4 `PARTITION_MISMATCH` |
| 4 | Mention level only; plus ER additions | §3.3; reducer null checks; §8 `NOT_MENTION_LEVEL`; no `coauthor-edge-v1`, `match-decision-v1` or `researcher-v1` line |
| 5 | Determinism (a)-(c) | §6.3 with M (§4.2) |
| 6 | Fail closed; no partial publish; re-proved guarantee | §6.1, §6.2 |
| 7 | Contract in both variants | §4 in `modules/core`; core spec in both variants; vectors in `tests/contracts` |
| 8 | Spark reads without collecting | §8 |
| 9 | Adversarial cases | the `11` test Q3 table, with reasons per §6.1 |
| 10 | `sbt check` under G-1 to G-3 | 4J-F; hardened helpers (§7.4) |
| 11 | `JOBS.md` J09 contract | §5 and §9 (4J-C) |
| 12 | Design and final APPROVE | this freeze's review (`13`); 4J-F |
| 13 | Fixture parity | §7.4 |
| 14 | No absolute paths; full provenance | §7.3 closed file set and sidecar; §4.1 relative paths |
| 15 | Raw-extract acceptance (D-J2 (ii)) | §2.3, S1 run in 4J-C (15.1-15.2), S1 fixture (15.3), parity (15.4) |

## 11. Decisions for the human (from `10`: graph semantics, retention, ratified boundary)

| ID | Kind | Decision | Recommendation |
|---|---|---|---|
| **H-A** | Retention (D-J4 scope) | Byte-for-byte rows put the **full reviewed `work-v1` fields** in the tracked S1 and S2 fixtures: titles, normalized titles, DOIs, source URLs, venue IDs and record types, besides names and **13 (S1) and 1 (S2)** DBLP-asserted ORCID iDs. All come from the tracked samples. D-J4 said "the reviewed fields", and the plan's L3 enumerated only names and iDs. **Confirm the full `work-v1` content,** or require a projected works table. A projection would need a new row contract, would lose byte-for-byte parity, and would be a design change | Confirm the full `work-v1` content |
| **H-B** | Graph semantics, acknowledgement | At mention level the coauthor graph is a **disjoint union of per-work cliques**. Phase 6 analytics on it are limited to work and team measures (components = works). A repeated name inside one work yields a mention pair. **DBLP name-key aggregation is not adopted.** It would be an unevaluated match path against README :513 and :1208, needing an ER policy and the gold set | Acknowledge; no change |
| **H-C** | Residuals at the boundary, acceptance | (1) Spark cannot see `REVOCATION_FAILED` (I-G11 class). (2) There is no post-success upstream re-check. (3) The pre-existing `run-outcome.json` binding gap. (4) The masked digest is computed in driver memory, within J09's 64 MiB bound (R-4J-A-1, before the 100k experiment) | Accept as recorded residuals |
| **H-D** | Fixture data | Allow the approved synthetic checksum-valid ORCID block (`phase-4h/12` §7) in the **new** J09 synthetic XML and expected file, for the "same ORCID on two works" case. The earlier permission named specific artifacts only | Allow it, or the case is covered by name only |

**Not a decision, recorded:** J09 is standalone. An in-pipeline J09 would change the ratified `run-completion-v1`, so it is not proposed.

## 12. First implementation step (after the freeze is approved and H-A to H-D are decided)

**4J-B begins:**
- **test-engineer** writes the independent tool and freezes `graph-export.expected.json` and the synthetic XML;
- **domain-engineer** implements `graph-export-manifest-v1` and `GraphExportCanonical` in `modules/core`, in both variants, with contract vectors.

The expected-file SHA-256 values are recorded **before any J09 code (4J-C).**
