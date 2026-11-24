# ATTEMPT-DRAFT: Bounded B2 Spark graph attempt contributing partial evidence to Experiment A

This is a non-executable planning document. It is outside the `scholarchain-experiment-manifest-v1` schema, it authorizes nothing, and it is not an approval record. Nothing described as "intended" has been run.

## 1. Purpose and status

| Field | Value |
|---|---|
| Workload | Bounded B2 Spark graph attempt contributing partial evidence to Experiment A |
| Proposed scope | Graph production (`CollabGraphJob`) plus a fresh R4 verification (`CollabEdgeEvidenceVerifier`) |
| Phase 15 | **OPEN** |
| Paid execution | **BLOCKED** |
| Observed EMR results | **None.** No EMR run has occurred. |
| Document class | DRAFT, intended future execution only. Observed evidence goes in section 7 and stays empty until an authorized run. |
| Recorded by | P15 session, read-only inspection plus this one authorized document |

### Handoff attribution

| Handoff | Chat | Message | Full-text inspection |
|---|---|---|---|
| P12 DESIGN_ONLY v1 | `01a1d8a5-e191-7cc1-ab53-d6517e451e9e` | `msg_0dab4a9679ef2f7a016afc1de7b28887d29116f4a8643f1a88` | **UNVERIFIED.** The message is not accessible from this session, and no retained local copy of it was found (searched the main, P13 and P14 `docs/`, `~/ScholarChain-p13-evidence` and the memory directory for these IDs). |
| P13 WO-P13-EMR-B2-01 audit | `6af668f2-6b50-83ea-a5ad-5a4fcde584c6` | `90c825af-c81b-407b-a927-7ed23d1602f7` | **UNVERIFIED.** Same limitation. |

Only the owner-provided statements below and the inspected P15 checkpoint were used. No design detail from either handoff is reproduced or inferred here.

### Owner-provided status (supersedes older status wording)

- A separate EMR root and state at `infra/emr-b2` is selected.
- The path grant for it is ratified.
- Application of that grant, and its effectiveness after a restart, are **UNVERIFIED**.
- "Plan A" requires separate apply authorization.
- Watchdog readiness must be verified before per-attempt arming.
- `create_cluster=false` changes desired configuration only.
- The runner implementation, UNKNOWN-state reconciliation and resource-reclamation procedures remain **proposed**.

Session observation (not an owner statement): at inspection time, `infra/emr-b2` did not exist in any worktree searched (to depth 4).

## 2. Intended source

| Field | Value |
|---|---|
| Intended commit | `5146619fcde560ecb019e084b67965331248c9fe` (branch `phase-06-integration-local`) |
| Build rule | Build from a **clean** source snapshot of that commit, when separately authorized. |
| Excluded | The uncommitted community, path and paper additions. These include the working-tree changes to `CollabGraph.scala` (`c0c80f4d43d5636128e66feb1a28e1d9aaf5a3bc9890806ae99561d7bf2365fc`) and `CollabModel.scala` (`5a64f501362d9f7e0c82c22d8335a93a17be31143849134d4d6d21a478b0a315`), and the untracked `ClosureOutputs`, `CollabNodeExport`, `CollabPaperSummary`, `CollabPathSummary`, `CollabTemporalChange` and `ComponentPathAnalysis` main sources. |
| Why the exclusion is expected to be safe | Both modified files are additive (+54/−0 and +3/−0) and add only COMMUNITY_WINDOW summary rows. No baseline-tracked main file references the untracked files. The R4 verifier uses only members present in the baseline. (Inspected; not compiled.) |
| Assembly | **NOT BUILT.** An existing plain package jar exists but is not the required artifact (no `Main-Class`, built from the dirty tree, contains the excluded classes). |
| Dependency closure | **UNVERIFIED.** Expected from `build.sbt` inspection only: `sparkAnalytics` plus `core212`, upickle and typesafe config, with Spark and Hadoop Provided and no AWS SDK or S3A. |
| Actual argv | **UNVERIFIED** until checked (see section 4). |

## 3. Pinned inputs and local reference

### Inputs

| Item | Locator / value | SHA-256 |
|---|---|---|
| J09 export manifest | `/home/namkhanh/ScholarChain-phase06-integration/modules/hadoop/target/phase06-int/j09/b2/runs/snapshot=2026-10-03/run=run-6e09000000000000000000000000b201/GraphCandidateExportJob/output/graph-export-manifest.json` | `7878b4e7c6506bf8f2729ecdd9aad1f11196f2a4483f5cb73562df6bc7332534` |
| J09 export root | The `output` directory above (426 files, about 967 KB, as observed locally) | table-level masked digest is the authority; see manifest |
| J09 job completion (supplemental) | `…/GraphCandidateExportJob/output/job-completion.json` | `a8db7b12ff9149c96ed42f0093557b6612c9c11d4f83c6e73aeb50a57f7245c8` |
| J11 run directory | `/home/namkhanh/ScholarChain/modules/hadoop/target/5a/real-728/b2/j11/runs/snapshot=2026-10-03__openalex-venue-year-2026-11-11/run=run-5a72800000000000000000000000b2c0` (30 files, about 62 MB, no symlinks, as observed locally) | n/a |
| J11 completion | `…/run=run-5a72800000000000000000000000b2c0/resolution-run-completion.json` | `b59349f3d2ef5ad8f280cecc4aba7ce32743e7cd3cc4b9fb3834bffcb6de9640` |
| Resolution policy bytes (`researcher-resolution-v1`) | recorded in the J11 completion and the b22 manifest | `d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53` |
| J11 mapping run / snapshot | `run-5a72800000000000000000000000b2c0`, `2026-10-03__openalex-venue-year-2026-11-11` | n/a |
| Upstream J09 run | `run-6e09000000000000000000000000b201` (upstream `run-5ab20000000000000000000000000d01`, snapshot `2026-10-03`) | n/a |

### Fixed parameters

- Window: 1973–2025, inclusive.
- Policy: `G4-RESOLVED-PAIRS-v0` (a Spark-local draft policy; acceptance pending with the owner).
- Work identity: `identity-v0`, with `workLinkV1Applied=false`.
- Mapping: `researcher-resolution-v1`, mapping kind `resolution` (as recorded in the b22 manifest).
- AQE explicitly off (`spark.sql.adaptive.enabled=false`). The production job does not set it, so the future run must supply it.
- The other b22 Spark settings are in the b22 manifest `sparkConf`. The b22 reference ran `local[2]` with `spark.sql.shuffle.partitions=3` and `outputPartitions=2`.

### Local reference (historical, kept populated)

| Item | Locator | SHA-256 |
|---|---|---|
| Local graph run | `run-6a400000000000000000000000000b22`, manifest `…/modules/spark/target/phase06-int/g4/attempt2/b2/graph/run=run-6a400000000000000000000000000b22/collab-graph-run-manifest.json` (under `/home/namkhanh/ScholarChain-phase06-integration`) | `9a0ee7beca9059955f0ce1fa5fb317ba1c444bb805d7d40fe897115f979dcf5f` |
| Local R4 summary | `/home/namkhanh/ScholarChain-phase06-integration/docs/agent-runs/phase-06/integration-02/logs/attempt2/b2-r4-verification-summary.json` | `e77d0965bef6c7f6d1591fcc819d84cae838810e736ca264496e126b8fb8de636` |
| Local reference values | 113 researchers, 41 components, 280 edges, total weight 281, largest component 19/113, 16 singletons, 100 input works. R4: status PASS, 280/280 verified, 0 failed. | b22 `window-summary` sha256 `5dc5ac0790b9b4bd064ce935c6232e59c0062cf43e127d63cf9f9c36b5a9631f` |
| Local reference timings (historical, local) | B2 wrapper START to END 19:35:29Z to 19:38:06Z = 157 s; sbt `Total time` 138 s; Spark application start 19:35:54.8Z. These are local `local[2]` boundaries around sbt plus a forked JVM. They are not Spark stage measurements and are not EMR timings. | log: `integration-02/logs/attempt2/30-b2-graph-1.log` |

The b22 graph was produced by the test runner `CollabGraphLocalRun` and the R4 receipt by `CollabEdgeEvidenceVerifierLocalRun`, both from `src/test`. The EMR attempt would use the `src/main` entry points instead, so the argument names must be checked, not assumed (section 4).

## 4. Pre-run proof needed (all open)

Nothing below has been shown for EMR.

1. **JAR contents:** the assembly contains the graph and R4 entry points (`scholarchain.spark.collab.CollabGraphJob`, `…CollabEdgeEvidenceVerifier`) and their required dependencies, built from the clean snapshot. A `--class` argument is expected (no `Main-Class`).
2. **Actual main classes, argv, Spark configuration and filesystem locations.** UNVERIFIED. The production `main` flags have not been read. Local runs went through test runners; their command lines are retained in the cited local logs (`integration-02/logs/attempt2/30-b2-graph-1.log` and `31-b2-r4-1.log`) as historical local records only. They are not production argv and must not be copied as instructions.
3. **POSIX input access on every reading node.** `ResolutionReader` is POSIX-only. The driver and each executor open the run directory by the same absolute path, and `s3://` or `s3a://` is not accepted. Every node that reads these inputs must reach checksum-verified bytes at the required paths. Whether EMR executors can see such a path is UNVERIFIED.
4. **Preservation.** Copy the whole J11 tree and the J09 export verbatim. Preserve the input manifest bytes and relative-path bindings. A partial J11 copy changes the reader's outcome, because unlisted entries are refused.
5. **Localization mapping.** Record the S3-object-to-runtime-path mapping in a separate artifact.
6. **Readiness:** infrastructure (`infra/emr-b2`), watchdog (verified before per-attempt arming), the runner, and the recovery procedures (UNKNOWN-state reconciliation, resource reclamation). Of these, runner implementation and the recovery procedures are proposed only.
7. **Dated budget evidence and a separate execution authorization.**

## 5. Expected evidence (what a future run must retain)

- A fresh graph manifest and table checksums, under a fresh producer run ID.
- A logical comparison against b22: 113 researchers, 41 components, 280 edges, total weight 281. Compare logical content, not Parquet bytes (part names carry random UUIDs).
- A fresh R4 receipt bound to the new graph manifest digest, with 280/280 as the local comparison target. Local R4 acceptance is not inherited.
- A Spark event log linking **successful task attempts to two distinct worker hosts**, supported by node and executor identity records. Local b22 captured no event log, so this has no local precedent.
- Runtime records, task counts, durations, shuffle read/write, failures and clock metadata.
- Resource termination and reclamation receipts, and remaining liabilities.
- Failures and raw measurements preserved, never discarded or tuned away.
- Explicit timing boundaries, kept separate for graph runtime and for R4 verification: state what each interval covers (wrapper, sbt or step, Spark application) as the local logs do.

## 6. Coverage that stays open

- Hadoop EMR baseline measurements (input and output records, task counts, duration, shuffle, failures and estimated cost for the Hadoop stages at minimum EMR capacity).
- The remaining Experiment A measurements, including Spark runtime shuffle metrics and estimated cost.
- Experiments B–F, including the Phase 15 gate's scale-out and scale-in events.

A successful bounded graph attempt supplies only the evidence of its stated scope. It does not close Experiment A.

## 7. Observed evidence (empty)

Blank fields await execution. Every identifier that can arise only during an authorized run, including cluster, step, application, executor and fresh producer run IDs, is deliberately left empty and must not be filled from planning or from local runs.

| Field | Value |
|---|---|
| Cluster ID | |
| Application ID | |
| Step ID(s) | |
| Instance group or fleet ID(s) | |
| Worker node hostnames / instance IDs | |
| Executor IDs and hosts | |
| Fresh graph run ID | |
| Fresh R4 run ID | |
| Graph manifest SHA-256 | |
| R4 receipt SHA-256 | |
| Start / end times (UTC), with boundary definitions | |
| Spark event log locator and SHA-256 | |
| Records in / out, task counts, durations, shuffle | |
| Failures (all, preserved) | |
| Termination and reclamation receipts | |
| Remaining liabilities | |
| Billed cost (actual) | |

## 8. Budget

| Field | Status |
|---|---|
| Project-wide ceiling (AWS plus external providers) | USD 25. A ceiling, not an authorization. |
| P12 model estimate | About USD 2.10 plus unresolved cost items. Attributed to P12. **The original P12 model was not read** (relayed only). |
| Proposed attempt allowance | USD 3.25. Proposed, not approved. |
| Actual AWS spend | UNVERIFIED |
| Actual provider spend | UNVERIFIED |
| Unbilled liabilities | UNVERIFIED |
| Remaining project allowance | UNVERIFIED |
| Contingency | Unresolved |
| Attempt approval | Unresolved |
| Paid execution | **BLOCKED** |

The difference between USD 3.25 and USD 2.10 is not assumed to be sufficient contingency.

## 9. Blockers

**Build prerequisites (before the assembly build):**
- A separate build authorization.
- A clean source snapshot of `5146619`, with none of the excluded additions present.
- A check that the assembly, once built, contains the graph and R4 entry points and the dependency closure in section 2 (the closure itself is UNVERIFIED until then).

**Launch-readiness prerequisites (before any cloud execution):**
- Production argv and Spark configuration confirmed from the production entry points, with AQE off supplied explicitly (needs the built jar and a read of the production `main` flags).
- `infra/emr-b2` content, with the path grant applied and effective after restart (UNVERIFIED), and a separate Plan A apply authorization.
- Watchdog readiness verified, then per-attempt arming.
- Runner implementation and the UNKNOWN reconciliation and reclamation procedures (currently proposed only).
- A verified executor input-access and localization route (section 4, items 3 to 5).
- Dated budget evidence, attempt approval and a separate execution authorization.

**Source-access gap (not a technical blocker in itself):** the full text of the P12 and P13 handoffs was not accessible to this session. The owner-provided statements in section 1 stand with the recorded attribution. The technical fields that depend on that full text, and which this draft therefore leaves unresolved, are:
- EMR cluster configuration: release label, instance types and counts, minimum and maximum capacity, scaling or fleet choice.
- S3 prefix layout, role and instance-profile names, and network names.
- The `infra/emr-b2` variable, module and output contract.
- The watchdog design and its arming procedure.
- The runner interface and the exact UNKNOWN-state reconciliation and reclamation steps.
- Deadlines, termination policy, and the line items behind the approximately USD 2.10 estimate.
- Whether the handoffs cover input localization for executors.
