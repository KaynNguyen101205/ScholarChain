# Record 16: final gate and the two handoffs (orchestrator)

All checks below are LIVE and were observed by the orchestrator. Nothing is staged or committed. HEAD is still `4519e2103c04c09c2bab0478020fadfc0e095679`.

## Final gate

- **Command:** `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check`, the repository definition of done, run once.
- **Result:** EXIT 0. 1593 s by uptime, which matches sbt's 1677 s total.
- **Log:** `logs/14-sbt-check.log`, SHA-256 `c0505f03b9d0b50776751429aa625935897cce739da5b2946e4775847cb3b3ec`.
- **Boundary check:** `checkScalaBoundary: 9 projects, 27 classpaths, clean`.

`markTestRun` results:

| Project | Tests | Result |
|---|---|---|
| contractTests | 2218 | Passed |
| core | 2808 | Passed |
| core212 | 2808 | Passed |
| entityResolution | 160 | Passed |
| hadoop | 2402 | Passed |
| sparkAnalytics | 443 | Passed |
| rag, services, storage | 0 each | Passed |

- **Marker:** `.claude/.last-test-run` was written at 2026-11-14T08:54:43Z.
- **Byte binding:** the checked bytes are the pinned final delta. `13-g1-final-files.sha256` gave 13 of 13 OK after the check.

## Baseline finding (integration-induced)

The merge `4519e21` compiled clean, but it was not test-clean. Phase 5's F-17 guard (`ResolutionAcceptanceSpec`, "no main class, source or resource names … a DRAFT hash") failed on Phase 6's second literal of the accepted policy digest in `MentionMapping.scala` (record 05, `logs/g1/03-gate.log`). SP-G1-1 repaired this inside modules/spark by reading the digest from `ResolutionAcceptance.Production`. Reviews CR-G1-1 and CR-G1-2 found no change in policy-hash semantics.

## A. J09 handoff (hadoop-engineer, HE-J09-1; records 02, 04)

| | B2 | 4e |
|---|---|---|
| Upstream extraction run / snapshot | `run-5ab20000000000000000000000000d01` / `2026-10-03` (dblp-slice-v2). Completion SHA-256 `249c7a6f…8289` equals the J11 entry. | `run-4e000000000000000000000000000d01` / `2026-10-03` (dblp-slice-v1). Completion SHA-256 `25e6d04a…e7bd` equals the J11 entry. |
| Bound J11 run | `run-5a72800000000000000000000000b2c0` (`2026-10-03__openalex-venue-year-2026-11-11`). Completion `b59349f3…9640`. | `run-5a728000000000000000000000004ec0` (`2026-10-03__api-pilot-2026-11-02`). Completion `3a1c6fee…0601`. |
| Reused or new | NEW. Bounded search found no reusable J09; `export-768*` holds only match-decisions. | NEW. Same search. |
| Export run ID / path | `run-6e09000000000000000000000000b201`, `modules/hadoop/target/phase06-int/j09/b2/runs/snapshot=2026-10-03/run=run-6e09000000000000000000000000b201/GraphCandidateExportJob/output` | `run-6e090000000000000000000000004e01`, `modules/hadoop/target/phase06-int/j09/4e/runs/snapshot=2026-10-03/run=run-6e090000000000000000000000004e01/GraphCandidateExportJob/output` |
| graph-export-manifest SHA-256 | `7878b4e7c6506bf8f2729ecdd9aad1f11196f2a4483f5cb73562df6bc7332534` | `1153418fbaf95b0b1de8d94b7b2abd23054c21c91951a6a597fda3e1f3bc9256` |
| Run outcome / job completion / run manifest SHA-256 | `403c726a…3781` / `a8db7b12…45c8` / `00c5f755…e821` | `3697c281…7b76` / `421e1fe7…3e50` / `71cc04e7…12ad` |
| Production command | `hadoop/Test/runMain scholarchain.hadoop.LocalGraphExportRunner …`, exit 0 | same, exit 0 |
| Read-back | In-run gate passed; xcheck.py ALL PASS. `GraphExportReader.open` (via `ExportInput.open`, in the G1 cohort probe) returned RIGHT, with manifest SHA equal. | same |
| Table counts | works 100, authorships 314, teams 100, pairs 666. Counts read through the reader (works, authorships, pairs) equal the manifest. | works 10, authorships 25, teams 10, pairs 38. Counts read through the reader equal the manifest. |
| Missing evidence | No standalone Hadoop `PublicationGate.openGraphExport` run, because no entry point opens a path. No determinism re-run. | same |

The upstream DBLP run trees and both J11 completions hashed identical before and after (J09 logs 02/09 and 10).

## B. G1 handoff (spark-engineer SP-G1-1 and SP-G1-2; test-engineer TE-G1-1; code-reviewer CR-G1-1 and CR-G1-2)

The changed paths are pinned in `13-g1-final-files.sha256`. The final diff is `13-g1-final.diff`, SHA-256 `fc6e00e57e9225f7648ab3557f223a3140be02ca349a53d57ca190fe3d2a6f37`.

Owner spark-engineer, `modules/spark/**`:
- New: `src/main/.../collab/ResolutionMappingSource.scala`, `src/test/.../collab/ResolutionMappingSourceSpec.scala`, `src/test/.../collab/ResolutionMappingCohortProbe.scala`.
- Modified: `CollabGraphJob.scala`, `CollabModel.scala`, `MappingContent.scala` (doc only), `MentionMapping.scala`, `src/test/.../ResolutionRunFixture.scala`, `CollabGraphJobSpec.scala`, `MappingContentSpec.scala`, `RealInputGateSpec.scala` (doc only).

Owner test-engineer, `tests/**`:
- New: `tests/adversarial/spark/src/test/scala/scholarchain/spark/adversarial/g1/TeG1ResolutionMappingSpec.scala`.
- Modified: `.../collab/Te1MappingContentSpec.scala` (6c).

Not touched: core, the build files, the hadoop source, and any shared contract.

**Adapter and wiring.**
- `scholarchain.spark.collab.ResolutionMappingSource.open(spark, runDir, runId, snapshot, expected: Option[ExtractionBinding])` calls `ResolutionReader.open`, with production bounds and `ResolutionAcceptance.Production`.
- The test-only entry point is `private[spark] fromReader`.
- `CollabGraphJob.ProductionResolver` handles `--mapping-kind resolution` with `--resolution-run`, `--resolution-run-id` and `--resolution-snapshot`. The old `--snapshot` flag is now a usage error.
- After `CollabGraph.build`, the reader cache is released through `releasingMapping`.
- New refusal codes: MAPPING_SOURCE_REFUSED (a reader refusal, with the reader's code as prefix) and MAPPING_UPSTREAM_INVALID.

**Binding rules.**
- Opening identity: the J11 run's own runId and composite snapshot go only to the reader (WRONG_RUN_ID, WRONG_SNAPSHOT).
- Binding identity: the completion's single DBLP_EXTRACT upstream runId and snapshot. They are compared with the J09 manifest's `run.upstream` in the adapter (MAPPING_NOT_BOUND), and again, unchanged, by `CollabGraph.build`.
- The J09 snapshot is never compared with the composite snapshot.

**Rows.**
- Null resolution becomes UNCOVERED. ACCEPTED, REJECTED, UNRESOLVED and CONFLICT are kept as they are.
- Malformed pairs are rejected by the core212 codec, so the reader refuses with RECORD_DECODE_FAILED. The adapter never repairs a pair. `CollabGraph.build` refuses with MAPPING_ROW_INVALID.

**Integrity and provenance.**
- Provenance: kind RESOLUTION; contentOrigin RESOLUTION_RUN, set explicitly; contentSha256 none; policySha256 as accepted by the reader's check (b); evidenceClass and mappingRunId from the completion.
- What pins the input: ResolutionReader alone. It checks each listed file's size and SHA-256 against the completion, and re-checks them on recompute.
- Outside that guarantee:
  - the completion bytes and the J11 composite snapshot are not recorded in the graph manifest;
  - the outcome's `resolutionRunCompletionSha256` is not compared;
  - upstream runs are not reopened;
  - the policy bytes are not read;
  - local POSIX only.

**Fixture tests.**

| Suite | Result | Source |
|---|---|---|
| ResolutionMappingSourceSpec | 25/25 | SP gate log 15 |
| TeG1ResolutionMappingSpec | 18/18 | SP gate log 15 |
| Te1MappingContentSpec | 13 passed, 2 canceled (local runs absent) | SP gate log 15 |
| sparkAnalytics in the full check | 443 Passed | record 16 |

**Cohort probe** (read-only, no graph build, no authorization; `logs/g1/probe-*.txt`, SP log 12):
- Both cohorts: J09 reader RIGHT, adapter RIGHT, binding MATCH, and 0 J09 mentions without a mapping row.
- B2 mapping rows: 20475, of which 314 are DBLP rows inside the J09 export and 20161 are OpenAlex rows outside it.
- 4e mapping rows: 44, of which 25 are DBLP and 19 are OpenAlex.
- The probe ran before SP-G1-2. SP-G1-2 changed only the probe's output-path guard, so the probe was not re-run.

**Reviews.** CR-G1-1 APPROVE (record 09): 3 LOW findings and 1 NIT, all repaired in SP-G1-2. CR-G1-2 APPROVE (record 15): 2 NITs, documentation only, left open.

**Open decisions and limitations.**
- **D-1, mapping scope.** No filter is applied. An authorized real run would refuse with MAPPING_ROW_MISMATCH because of the OpenAlex rows, which is fail-closed. A human decision is needed, with an entity-resolution-engineer consult: whether to restrict the mapping to DBLP-source authorships of the bound DBLP_EXTRACT under record 07 decision 2, and how the manifest records the rule and the excluded count.
- **Stale record.** Record 22's G2 command still uses `--snapshot`. Record 22 is an accepted record and is not edited.
- **Not done:** no standalone `openGraphExport` run; the two NITs are open; CR-6 F1–F7 are unchanged.

## Preservation

| Item | State |
|---|---|
| `main` | `f8dc8b4`, unchanged |
| `origin/main` and `publication/phase5-sanitized` | `2304221`, unchanged |
| `phase-06-local-prep` | `49a5297`, unchanged |
| `~/ScholarChain` status fingerprint | `3fd8be4f…73a1`, unchanged |
| `~/ScholarChain-phase06` status fingerprint | `99eabfdd…cd8a`, unchanged |
| J11 completions and DBLP upstream trees | Hash-identical before and after |

No commit, push, merge, rebase, cleanup, acquisition, AWS, provider or spending.
