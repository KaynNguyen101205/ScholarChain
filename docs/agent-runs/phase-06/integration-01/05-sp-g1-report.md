# SP-G1-1 report (spark-engineer), phase-06 integration-01

```text
STATUS: COMPLETE (the G1 adapter, its wiring, the feature tests and the cohort probe). One open decision remains: the mapping-scope decision (D-1) is reported, not taken.
OWNER: spark-engineer
WORK ORDER: SP-G1-1 (orchestrator record 03, including "J09 EXPORTS"; owner authorization record 00 task B)
SCALA BOUNDARY: target sbt project sparkAnalytics (modules/spark), Scala 2.12, depending on core212 only. checkScalaBoundary was clean (9 projects, 27 classpaths). Nothing outside modules/spark/** was edited.
FILES CREATED:
  modules/spark/src/main/scala/scholarchain/spark/collab/ResolutionMappingSource.scala
  modules/spark/src/test/scala/scholarchain/spark/collab/ResolutionMappingSourceSpec.scala
  modules/spark/src/test/scala/scholarchain/spark/collab/ResolutionMappingCohortProbe.scala
  modules/spark/target/phase06-int/g1/{sp-g1-report.md, probe-b2.txt, probe-4e.txt, logs/*, spark-local/ (empty Spark scratch)}
FILES MODIFIED:
  modules/spark/src/main/scala/scholarchain/spark/collab/CollabGraphJob.scala
  modules/spark/src/main/scala/scholarchain/spark/collab/CollabModel.scala
  modules/spark/src/main/scala/scholarchain/spark/collab/MentionMapping.scala
  modules/spark/src/main/scala/scholarchain/spark/collab/MappingContent.scala (doc comment only)
  modules/spark/src/test/scala/scholarchain/spark/ResolutionRunFixture.scala
  modules/spark/src/test/scala/scholarchain/spark/collab/CollabGraphJobSpec.scala
  modules/spark/src/test/scala/scholarchain/spark/collab/RealInputGateSpec.scala (doc comment only)
COMMANDS RUN: see "Commands and exit codes"
TEST RESULTS: final gate: sparkAnalytics/test, 416 succeeded, 0 failed, 3 canceled (environment assumptions, pre-existing; see below). New spec: 16/16. Mutation check: 5 of 16 new tests fail under the mutations, and the source was restored byte-identical.
VALIDATION RESULTS: cohort probe B2 and 4e: J09 reader RIGHT; manifest SHA-256 and works/authorships/pairs counts EQUAL to the manifest values; J11 opened through the adapter with the production reader and accepted set; DBLP_EXTRACT binding MATCH. Inputs hashed byte-identical before and after.
ASSUMPTIONS: see "Assumptions"
RISKS: see "Risks"
MANUAL ACTION REQUIRED: the orchestrator runs the full `sbt check` (not run here, by order). The Stop hook verify-tests-ran blocked this agent's stop for lack of a marker; it was not bypassed.
BLOCKED-ON OWNER: none for this order. The open decision D-1 goes to the human owner, with entity-resolution-engineer consult. Stale wording: test-engineer (Te1MappingContentSpec comment) and the orchestrator (record 22 G2 command flag).
BLOCKED-ON EVIDENCE: n/a
NEXT GATE: test-engineer independent G1 tests (tests/adversarial/spark/**); code-reviewer review of this delta; orchestrator full `sbt check`.
```

## 1. Adapter symbol and wiring

- **Adapter:** `scholarchain.spark.collab.ResolutionMappingSource` (final class, implements `MentionMapping`). It is built only from a `ResolutionReader.ValidatedResolution`.
  - `ResolutionMappingSource.open(spark, runDir: java.nio.file.Path, runId: RunId, snapshot: String, expected: Option[ExtractionBinding]): Either[ResolutionMappingSource.Refusal, ResolutionMappingSource]` calls `ResolutionReader.open`, which uses the production bounds and `ResolutionAcceptance.Production`.
  - `private[spark] def fromReader(opened: Either[ResolutionReader.Refusal, ValidatedResolution], expected)` is the only other entry. Tests call `ResolutionReader.openWith` themselves and pass its result here. No main class names or calls `openWith`; F-17 requires this.
  - A `ValidatedResolution` can only come from the reader, because its constructor is `private[ResolutionReader]`.
- **No independent parser:** `rows(spark)` is `spark.createDataset(authorships.map(rowOf))` over the reader's persisted `authorships` RDD. It does no driver collect and re-reads no files outside the reader.
- **Typed refusal:** `Refusal(code: String /*CollabRefusal code*/, readerCode: Option[ResolutionReader.RefusalCode], detail)`. `toCollab` gives a `CollabRefusal` whose detail starts with `<READER_CODE>: `. There are two new `CollabRefusal` codes:
  - `MAPPING_SOURCE_REFUSED`: the reader refused.
  - `MAPPING_UPSTREAM_INVALID`: the completion does not name exactly one DBLP_EXTRACT upstream.
- **Wiring:** `CollabGraphJob.ProductionResolver`, for `--mapping-kind resolution`:
  - Required flags are `--resolution-run`, `--resolution-run-id` and `--resolution-snapshot`.
  - **`--snapshot` was renamed to `--resolution-snapshot`**, and it is documented as the J11 run's own (composite) snapshot. The old `--snapshot` is now `unknown flag` (usage, exit 2).
  - A missing argument still gives `MAPPING_SOURCE_UNAVAILABLE` (exit 3), naming the missing flags.
  - A non-RunId value for `--resolution-run-id` is `INVALID_CONFIG` (exit 2).
  - A reader refusal is `MAPPING_SOURCE_REFUSED` (exit 3).
  - The resolver passes the export's `upstreamRunId`/`snapshot` as the expected binding.
- **Unchanged:** the G4 refusal (`FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED` unless `--authorize-fixture-rule-on-real-input`) and SP-7 TSV_FILE/IN_MEMORY behavior. The whole existing suite passes.
- **Docs:** the `MentionMapping` implementation list and the `ResolutionPending` text were updated. The name is kept as historical; it now says what arguments are needed. The `CollabGraphJob` usage doc and the `MappingContent` origin doc were updated too.

## 2. Binding rules

| Identity | Source | Used for | Check |
|---|---|---|---|
| J11 opening identity | CLI `--resolution-run-id`, `--resolution-snapshot` (composite, e.g. `2026-10-03__openalex-venue-year-2026-11-11`) | `ResolutionReader.open` only | reader (a): WRONG_RUN_ID, WRONG_SNAPSHOT |
| Binding identity | the single `completion.upstreams` entry with role `DBLP_EXTRACT` (e.g. `run-5ab2…0d01` / `2026-10-03`) | `boundUpstreamRunId`, `boundSnapshot` | not exactly one entry gives MAPPING_UPSTREAM_INVALID |
| Expected export binding | J09 manifest `run.upstream.runId`/`.snapshot` (passed by `ProductionResolver`, or by the caller) | the adapter's check, then `CollabGraph.build`'s unchanged check | MAPPING_NOT_BOUND at both points |

- The J09 snapshot is never compared with the J11 composite snapshot.
  - A test shows that using the composite as the expected extraction snapshot is MAPPING_NOT_BOUND.
  - A test shows that opening with the extraction snapshot is WRONG_SNAPSHOT.
- **Missing or duplicate DBLP_EXTRACT:** the codec makes a completion with a missing or duplicate role unreadable. A completion with `IDENTIFIER` rewritten to `DBLP_EXTRACT` is refused as `MALFORMED_RUN_COMPLETION` (tested). `dblpExtractBinding` returns MAPPING_UPSTREAM_INVALID for zero or two entries built in memory (tested).

## 3. Rows, statuses, malformed ACCEPTED

- **Rows:** one `MappingRow(mentionId, workId, resolution, researcherId)` per authorship-v1 record.
  - `resolution` null becomes `UNCOVERED`.
  - ACCEPTED, REJECTED, UNRESOLVED and CONFLICT keep their wire value.
  - `researcherId` is copied unchanged.
- **Malformed pairs (what actually happens):** the core212 `AuthorshipRecord` codec rejects ACCEPTED-without-researcherId, and a researcherId on a non-ACCEPTED status. The reader then refuses the whole run with `RECORD_DECODE_FAILED`. The adapter surfaces this as `MAPPING_SOURCE_REFUSED` with readerCode `RECORD_DECODE_FAILED` (tested for both cases).
- **Chosen rule: keep the row as is, never repair.** `rowOfFields(..., Some("ACCEPTED"), None)` stays ACCEPTED/None, never UNCOVERED. Such a row reaching `CollabGraph.build` is refused `MAPPING_ROW_INVALID` (tested on the fixture path with SYNTHETIC input). The adapter adds no refusal of its own, because the codec already makes the pair unreachable.

## 4. Integrity and provenance

- **Provenance:**
  - kind `RESOLUTION`.
  - label and policyVersion: the completion's `policyVersion` (the codec admits only `researcher-resolution-v1`).
  - `policySha256`: the completion's value, exactly as accepted by the reader's check (b) against the set it was given. No constant is substituted; a test shows the synthetic stand-in hash passes through unchanged.
  - evidenceClass: the completion's.
  - mappingRunId: the J11 runId.
  - **contentOrigin `RESOLUTION_RUN`, declared explicitly.**
  - **contentSha256 None.** No TSV digest or run digest is computed.
- **How the input is pinned:** by `ResolutionReader` alone.
  - The completion lists every artifact file. Each is read once, and its byte count and SHA-256 must equal the completion's.
  - (c)–(f) also apply: LF counts, unlisted entries, canonical decode.
  - The persisted read re-checks each file's digest on any recompute (`ListedFileChangedException`).
  - The policy is pinned as a SHA-256 string in `ResolutionAcceptance.Production`.
- **Outside the reader's guarantee:**
  - (i) The completion's own bytes are not hashed into, or recorded in, the graph manifest. The manifest records the J11 runId and the policy SHA-256, not a completion digest. So a later consumer cannot prove from the manifest which completion bytes were read.
  - (ii) The outcome's `resolutionRunCompletionSha256` is not compared (Phase 5 D4).
  - (iii) Upstream runs, DBLP_EXTRACT included, are not reopened: the upstream `completionSha256` and `runDir` are not verified by Spark. The probe shows the J11 DBLP_EXTRACT completionSha256, which record 04 found equal to the live DBLP completion.
  - (iv) The policy bytes are not read.
  - (v) The run must stay unmodified while read: local POSIX only, no S3 (G6).
  - (vi) The J09 export is pinned separately by `GraphExportReader` plus the manifest SHA-256 in `InputProvenance`.
- **Second defect fixed, present before this order (found by the gate):**
  - At HEAD 4519e21, `MentionMapping.scala` held a second literal copy of the accepted policy hash. `ResolutionAcceptanceSpec` "F-17: no main class, source or resource names … " requires that hash in `ResolutionAcceptance` alone, so that test fails at 4519e21 regardless of G1. The baseline file `git show HEAD:…/MentionMapping.scala` line 64 holds the literal.
  - Fix: `ProductionPolicySha256` is now read from `ResolutionAcceptance.Production.Accepted` (sorted head; exactly one value today), and `labelProblem` checks `ResolutionAcceptance.Production.accepts`. The accepted set is unchanged, so behavior is unchanged. Only the refusal message wording changed: it now names the set. No test asserts the old wording.

## 5. Scope decision NOT taken (open decision D-1)

- **No row filter.** Every authorship record of the J11 run becomes a row.
- **Why:**
  - Restricting to DBLP mentions is arguably the mapping-side reading of record 07 decision 2 (DBLP work universe).
  - But it needs a place in the manifest to record it, and `collab-graph-run-manifest-v1` (an accepted DRAFT) has none. Changing that layout is beyond this order.
  - It also borders on work identity (G3): whether OpenAlex-work authorships could ever stand for DBLP works.
  - So I report it instead of choosing it.
- **Effect (the probe, typed `provenance.sources[].sourceType`, no string guessing):**
  - B2: DBLP 314 rows, all inside the J09 mention set. OPENALEX 20161 rows, all outside it.
  - 4e: DBLP 25 rows, all inside. OPENALEX 19, all outside.
  - In both cohorts, no DBLP row falls outside J09, no row has a J09 mentionId with another workId, and no J09 mention lacks a row.
  - Therefore, with the adapter as is, an authorized narrow real-input run would be refused **MAPPING_ROW_MISMATCH** (B2: 20161 rows; 4e: 19). That refusal is fail-closed.
- **Decision needed (human owner, with entity-resolution-engineer consult):**
  - Whether the RESOLUTION mapping is restricted to authorship-v1 rows whose provenance source is DBLP (of the bound DBLP_EXTRACT snapshot), excluding non-DBLP mentions, under decision 2.
  - If so, how the rule and its excluded count are recorded: a manifest field, meaning a Spark-local DRAFT revision.
  - The rule must never drop a DBLP row. A DBLP row outside the export should still be refused, not dropped.

## 6. Fixture tests (SYNTHETIC) — kept separate from the cohort probe

`ResolutionMappingSourceSpec`, 16 tests, all pass.

- **Fixture:** `ResolutionRunFixture` runs written with the core212 encoders. AUTHORSHIPS holds synthetic records for the 16 known-graph mentions (w1–w7), with one each of REJECTED, CONFLICT, null and UNRESOLVED and 12 ACCEPTED. The other artifacts are Phase 5 goldens. Runs are opened through `ResolutionReader.openWith` with the test set, or, for the "production-labelled" synthetic runs, with `ResolutionAcceptance.Production`.
- **The 16 tests:**
  1. Valid run with matching binding: binding, provenance, and rows equal to an independently computed table.
  2. Provenance: RESOLUTION_RUN, no digest, `MappingContent.problem` none, policy SHA equal to the completion's and not the constant. The production-labelled run passes `labelProblem`.
  3. Wrong J11 runId gives WRONG_RUN_ID, typed, with the code in the detail.
  4. Wrong J11 snapshot gives WRONG_SNAPSHOT, and the extraction snapshot used as the J11 snapshot also gives WRONG_SNAPSHOT.
  5. Adapter binding: wrong extraction runId, wrong extraction snapshot, the composite as extraction snapshot, and a run bound elsewhere are all MAPPING_NOT_BOUND. With no expected binding, the run opens and reports its own binding.
  6. `CollabGraph.build` binding check: wrong input upstream runId or snapshot gives MAPPING_NOT_BOUND.
  7. G4: an adapter mapping without authorization gives FIXTURE_RULE_ON_REAL_INPUT_UNAUTHORIZED, for SYNTHETIC and REAL_RESERIALIZED input classes.
  8. A run accepted only by the test set gives MAPPING_LABEL_INVALID at build.
  9. null becomes UNCOVERED and the other statuses are kept: counts 12/1/1/1/1, plus the pure-function cases.
  10. Malformed ACCEPTED, and a researcher on UNRESOLVED, give RECORD_DECODE_FAILED.
  11. A malformed pair is not repaired, and build refuses it MAPPING_ROW_INVALID.
  12. DBLP_EXTRACT none or two gives MAPPING_UPSTREAM_INVALID; a duplicate role in the file gives MALFORMED_RUN_COMPLETION.
  13. ProductionResolver with missing args gives MAPPING_SOURCE_UNAVAILABLE naming the missing flags. `--snapshot` is rejected, and a bad runId gives INVALID_CONFIG.
  14. ProductionResolver reader refusals: RUN_DIRECTORY_NOT_OPENED, POLICY_NOT_ACCEPTED for the stand-in (production set in use), and WRONG_RUN_ID.
  15. ProductionResolver returns the adapter bound to the export upstream, and build still refuses G4. Another upstream gives MAPPING_NOT_BOUND.
  16. CLI end to end over the S2 export with a bound production-labelled synthetic run: Refused FIXTURE_RULE_ON_REAL_INPUT, exit 3, no output dir. The old `--snapshot` flag gives Usage, exit 2.
- **No test passes the fixture-rule authorization, and no graph is built from a RESOLUTION mapping.**
- **Mutation check (logs/06-mutation.log):** four mutations in the adapter (null to UNRESOLVED; binding check disabled; constant policy SHA; origin IN_MEMORY) made 5 tests fail: 1, 2, 5, 9 and 15. Restored source SHA-256 `18d012ce…57c5`, identical before and after.
- **Existing tests updated, because the behavior intentionally changed:**
  - In `CollabGraphJobSpec`, the first production-CLI test now expects named missing flags, and `MAPPING_SOURCE_REFUSED`/`RUN_DIRECTORY_NOT_OPENED` for a nonexistent run dir, instead of "PENDING".
  - The `RealInputGateSpec` comment was updated.
  - `ResolutionRunFixture` gained `upstreams` and `evidenceClass` parameters with defaults equal to the old values, so existing callers are unchanged.

## 7. Cohort probe (real artifacts, read and validate only)

Entry: `scholarchain.spark.collab.ResolutionMappingCohortProbe`, on the test classpath. It never calls `CollabGraph.build` and never passes the authorization. Its only collects are aggregated counts. Its outputs are `probe-b2.txt` (SHA-256 `48a618fc…d54`) and `probe-4e.txt` (`70930c4a…661`).

| Item | B2 | 4e |
|---|---|---|
| J09 `ExportInput.open` / `GraphExportReader.open` | RIGHT | RIGHT |
| Manifest SHA-256 (`ExportInput.manifestSha256`) | `7878b4e7…2534`, EQUAL to the order | `1153418f…9256`, EQUAL |
| exportRunId | run-6e09000000000000000000000000b201 | run-6e090000000000000000000000004e01 |
| works / authorships / pairs by count() vs manifest | 100 / 314 / 666, all EQUAL | 10 / 25 / 38, all EQUAL |
| J09 upstream (expected binding) | run-5ab20000000000000000000000000d01 / 2026-10-03 | run-4e000000000000000000000000000d01 / 2026-10-03 |
| J11 opened with (own identity) | run-5a72800000000000000000000000b2c0 / 2026-10-03__openalex-venue-year-2026-11-11 | run-5a728000000000000000000000004ec0 / 2026-10-03__api-pilot-2026-11-02 |
| Adapter (production reader and set) | RIGHT | RIGHT |
| DBLP_EXTRACT bound | run-5ab2…0d01 / 2026-10-03 (dblp-slice-v2) | run-4e00…0d01 / 2026-10-03 (dblp-slice-v1) |
| Binding check | MATCH | MATCH |
| labelProblem / contentProblem | none / none | none / none |
| Mapping rows (distinct, distinct mentionIds) | 20475 (20475, 20475) | 44 (44, 44) |
| Rows by status (rows, with researcherId) | ACCEPTED 336/336, CONFLICT 102/0, REJECTED 1043/0, UNCOVERED 18389/0, UNRESOLVED 605/0 | ACCEPTED 24/24, UNCOVERED 6/0, UNRESOLVED 14/0 |
| Rows inside / outside the J09 mention set | 314 / 20161 | 25 / 19 |
| Inside, by status | ACCEPTED 115, CONFLICT 6, REJECTED 16, UNCOVERED 100, UNRESOLVED 77 | ACCEPTED 12, UNCOVERED 6, UNRESOLVED 7 |
| Rows with a J09 mentionId but another workId | 0 | 0 |
| J09 mentions without a mapping row | 0 | 0 |
| By source (typed) | DBLP 2026-10-03: 314, all inside; OPENALEX openalex-venue-year-2026-11-11: 20161, all outside | DBLP 2026-10-03: 25, all inside; OPENALEX api-pilot-2026-11-02: 19, all outside |
| Graph build | NOT CALLED | NOT CALLED |

- **Inputs unchanged:** tree SHA-256 values of both J11 run dirs and both J09 run trees were identical before and after (logs/08 and logs/13). The J11 completion SHA-256 values equal record 01.
- **Claim limits:** these are counts of validated input. They are not graph output, not R4, and not per-edge evidence. The exploratory 77/0 and 280/14 figures were not used as assertions.

## 8. Commands and exit codes

All commands ran from /home/namkhanh/ScholarChain-phase06-integration with `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64`, one sbt at a time. Logs are in modules/spark/target/phase06-int/g1/logs/.

| # | Command | Exit |
|---|---|---|
| 01 | `checkScalaBoundary "sparkAnalytics/Test/compile"` | 0 |
| 02 | `"sparkAnalytics/testOnly scholarchain.spark.collab.ResolutionMappingSourceSpec"` | 0 (16/16) |
| 03 | `checkScalaBoundary "sparkAnalytics/Test/compile" "sparkAnalytics/test" "sparkAnalytics/scalafmtCheckAll"` | 1: 414 passed, 2 failed (ResolutionAcceptanceSpec F-17 ×2), 3 canceled. Format check not reached. |
| 04 | `"sparkAnalytics/Test/compile" "sparkAnalytics/testOnly scholarchain.spark.ResolutionAcceptanceSpec …ResolutionMappingSourceSpec …RealInputGateSpec …MappingContentSpec …ProvenanceRulesSpec" "sparkAnalytics/scalafmtCheckAll"` | 1: tests 56/56 pass; 2 main files unformatted |
| 05 | `"sparkAnalytics/Compile/scalafmt" "sparkAnalytics/scalafmtCheckAll"` | 0 |
| 06 | Mutation: same testOnly on a mutated adapter, then restore | 1 (expected: 5 failed); restored byte-identical |
| 07 | `checkScalaBoundary "sparkAnalytics/Test/compile" "sparkAnalytics/test" "sparkAnalytics/scalafmtCheckAll"` | **0: 416 succeeded, 0 failed, 3 canceled**; boundary clean; format clean |
| 09 | Probe runMain (first attempt) | 1: FileSystemNotFoundException locating the target dir from a jar classpath, before any read or Spark session; nothing written |
| 10 | `Test/compile`, `scalafmtCheckAll`, probes | 1: probe file unformatted (probes not reached) |
| 11 | `"sparkAnalytics/Test/scalafmtOnly <probe file>" "sparkAnalytics/scalafmtCheckAll"` | 0 |
| 12 | `"sparkAnalytics/Test/compile"`, then `"sparkAnalytics/Test/runMain scholarchain.spark.collab.ResolutionMappingCohortProbe --cohort b2 … --out …/g1/probe-b2.txt"` and the same for 4e (full arguments in logs/12-probe.log) | **0** |

- **Probe changed after gate 07:** the probe file was edited after 07 (output-root derivation, then formatting). It is a test-classpath main, not a test. Its final bytes compiled (12) and passed the format check (11). Every other source file is byte-identical to its state during gate 07.
- **Canceled tests (pre-existing, environment):** Te1MappingContentSpec (7a) and (7b) report "local runs absent", and Te1ReaderContractSpec reports "no local run pair A/B is present". These are assumptions about historical local runs that are not in this worktree.
- **Not run:** the full `sbt check`, as ordered.

## 9. Assumptions

- `--resolution-snapshot` replaces `--snapshot`. Fail-closed: the old flag is a usage error.
- A reader refusal maps to the new code MAPPING_SOURCE_REFUSED, not to MAPPING_SOURCE_UNAVAILABLE, which is kept for missing arguments.
- `CollabModel.OpenGates` still lists G1. G1 closure needs review and acceptance, so the manifest claims nothing new.
- The production-labelled synthetic fixtures state the accepted SHA-256 and REAL_SAMPLE_DERIVED only to reach the binding and G4 checks. They are opened through the test seam and never used to build a graph.

## 10. Risks and follow-ups for other owners

- **Te1 test (test-engineer):** `tests/adversarial/spark/.../Te1MappingContentSpec.scala` (around lines 812–826) expects `MAPPING_SOURCE_UNAVAILABLE` with a `"snapshot"` arg and a comment saying "the real source is pending". It still passes, but now because `resolution-snapshot` is missing. The comment and premise are stale.
- **Record 22 (orchestrator):** the G2 command in record 22 uses `--snapshot`. It must become `--resolution-snapshot <J11 composite snapshot>`.
- **Completion bytes unpinned:** see §4 (i). Pinning the completion SHA-256 in the manifest would need a manifest revision.
- **D-1 (§5):** with no decision, any authorized real run refuses MAPPING_ROW_MISMATCH.
- **Cache:** `ProductionResolver` opens and persists the reader's records before `CollabGraph.build`. On a build refusal, the cache is released only when Spark stops.

## 11. Open decisions and remaining R4 conditions (G1 view)

- **D-1:** mapping scope for non-DBLP authorships (§5).
- **G4:** an accepted incomplete-work policy. Until then the G4 refusal stands, and a narrow test needs explicit human authorization.
- **G3:** work identity and deduplication (identity-v0 only).
- **G1 acceptance:** independent tests (test-engineer), review (code-reviewer), the orchestrator's `sbt check`, and human acceptance.
- **Bound inputs available:** both cohorts have a J09 export whose upstream equals the J11 DBLP_EXTRACT binding (MATCH above).
- **Per-edge evidence verification:** not implemented or run here. Nothing here claims it.
