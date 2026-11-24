# Data lineage

Local release candidate. No submission commit is selected. This document describes retained producer evidence and identifies the bindings still needed to reproduce a complete release. It does not assert a continuous end-to-end run. No protected rows or benchmark answers are included.

## 1. Evidence and identity rules

A source revision, artifact digest, run identity, window and receiving binding answer different questions. A source review establishes behavior in inspected code; an execution receipt establishes what a particular run observed. Owner acceptance applies only to its named scope. A later commit does not turn a precommit run into a fresh-clone run.

For each receiving edge, retain the producer/source and job, reviewed revision, schema and policy, run/snapshot identity, complete part list, byte lengths/digests, and required-role counts. A required role can legitimately contain zero rows; absence is not zero. Physical row counts and logical entity counts must remain distinguishable. Receiving-profile approval/registration is separate from historical file existence.

This candidate reuses the [packaged sample draft](../README.md), [agentic-workflow candidate v3](reproducing-agentic-workflow.md) and [release-input crosswalk](release-input-handoff.md). These are local review links, not deployed release paths. The destination for this section is `docs/data-lineage.md` in a later selected release.

## 2. Registered public sample to local Hadoop outputs

The reproducible input candidate is `datasets/samples/dblp-real/dblp-real-sample.xml`, registered as `dblp-real-prefix-subset-v2`: 10 records, 3,513 bytes, SHA-256 `93917f5d48e8355e7e6448ccaf649a227d14e0a7630dffb0053d4466094bc2a4`. P3 compared its registration at `datasets/dataset-manifest.yaml:185` in both the P13 variant (`578b50651421f7f1f6d80a0aca6d7179a39f995c`, manifest `8f98993740637490f75280542e9cbca21c293b142021fa9c088d034a2146acf3`) and the G-matching producer revision (`88b3aeb1392d543baf74d84791bb0a2ac81542dc`, manifest `4d93daffeb72bf059c3a70c2dbcf9513a2f6d786d2e175e27255a441e5c45908`). Equal registration does not make the whole manifests interchangeable.

The retained r2 run used Java 17, `scholarchain.hadoop.DblpLocalMain`, the application JAR and six external Provided JARs documented in the linked sample draft. Its source was base `230422145a660b03444128554724a0e8b9c8239e` plus reviewed main/spec additions. Those bytes were later committed with README at `987949fc7e7ef386b731359d0007ed3d64398bfe`; branch publication is separate from the historical execution.

The runner delegates to the production API `DblpPipeline.run` and executes J01 extraction, J07 publication teams and J08 coauthor pair expansion. The retained local positive result was SUCCEEDED/COMMITTED, 10 teams, maximum team size 7, largest expansion 21 and 38 emitted pairs. Historical P4B2 records 19 section 2 and 21 section 3 additionally report 10 works, 25 mentions and 2 venues; do not describe those older counters as newly decoded r2 measurements.

The application JAR SHA-256 supplied by HQ is `b7d85a5bf74d18e476fe66e55639e995a26da6ee437a38e73db6e805f4ab7337`. P13 evidence root is `/home/namkhanh/ScholarChain-p13-evidence/2026-11-19-hadoop-runner-r2/`, inventory digest `43fe9113c5a7a32f7f0ccd9bb45f9d929c862230152ae8cf08a2f184c2625b4f`. P17 inspected copied receipts previously, not the original JAR binary. The initial compilation failure remains part of the history. Fresh-clone execution is pending.

**Boundary:** this local runner ends at J08. It supplies neither a J09 graph export nor a matched J11 resolution run. The ten-record XML cannot alone satisfy the Spark Graph/R4 inputs.

## 3. Historical candidates, decisions and resolution

The following results refer to pinned historical b2/4e cohorts, not the r2 sample run above. Record numbers here refer to the P6 integration-08 evidence lane; full record basenames must be carried into the release evidence index when supplied.

| Edge / result | Retained evidence | What remains separate |
|---|---|---|
| J10 candidate to decision correspondence | P6 record 277, SHA `ca45d11751f2dd8ab4bf583259b3f229b3b54414dde36849fa76a2a0b62ace87`: one real offline check over eight pinned parts; b2 2347/2347 and 4e 24/24 exact correspondence, zero overlap, exit 0 | Match quality, historical executable/JDK identity and registration |
| Candidate/decision published part-list completeness | Record 278, SHA `2f21171a88f3e0cb0dae5e5928e294abbcc43f0c5bc2c03aff19eea1494146e5`: 2/2 parts per role/cohort; no extra or missing published parts | These completion metadata omit per-part row counts; do not conflate this with other export assertions |
| Historical threshold and export part counts | Owner-qualified record 261 decision: `outputs/P6-record-261-owner-decision.md`, SHA `3f183f14ca11ffad9990268c7538f841c7ca248d924c8e306393cc8ebb04c538`; b2 1192/1155, 4e 11/13, match-thresholds-v1 across 2347/24 | Historical producer evidence only; retained source-provenance/scope qualifications apply; r2 excluded as a basis |
| J11 derived decisions | Record 301, SHA `5e71417bca38d88f4bb6dd424e8b1ffd0ed6995c6588ae7fb9d81d77e3949935`: one real offline run, 24 pinned files, 16 checks per cohort, 336/24 derived decisions; zero J10/J11 decisionId overlap | Three b2 review items declared but not consumed/scored. No activation, quality verdict or real J01/J02 upstream agreement |

The readable P5 reconciliation at outputs/P5-record335-profile-review-and-record340-reconciliation.md (external retained evidence, not bundled: ../../../outputs/P5-record335-profile-review-and-record340-reconciliation.md), SHA `d8b200f1ee509deb463cee978fcd70861c2c0cbc57160baef246066dae8fc8cf`, separates confirmed producer requirements from new receiving-profile proposals:

- Confirmed J10 job/schema: `MatchDecisionJob` / `job-completion-v1`; J11: `ResearcherResolutionJob` / `job-completion-v1`.
- Confirmed own-policy arrays: `[match-scoring-v1]` and `[researcher-resolution-v1]`. J10 threshold binding remains separately required.
- Proposed ordered auxiliary kinds for the new receiving profile: `[RUN_MANIFEST, RUN_OUTCOME]`, with role-specific decision/resolution schemas. Historical wrappers do not retroactively bind these manifests.
- The receiving InputBinding is not an invented historical producer output. J11's six output artifact categories remain a separate closure obligation.
- Record 340 accounts for 22/51 locator cells per cohort (13 RECORDED, 9 ADMITTED); 29 remain UNKNOWN: eight J01/J02 part paths, eight size/hash cells and thirteen per-part row counts. J01_VENUES total is a further, separate unknown. These numbers are P5's retained reconciliation, not a new payload inspection.

## 4. Graph and semantic-summary lineage

The accepted local graph baseline at P6 commit `5146619fcde560ecb019e084b67965331248c9fe` has distinct graph runs:

| Graph run | Inclusive window | Local graph / R4 observation |
|---|---|---|
| `run-6a400000000000000000000000000b22` | 1973-2025 | 113 nodes, 280 edges, weight 281; R4 280/280 |
| `run-6a4000000000000000000000000004e2` | 1983-2022 | 12 nodes, 14 edges, weight 14; R4 14/14 |

Producer acceptance is recorded in P6 `integration-02/41-owner-acceptance-integration-02.txt`. It is local, AQE-off evidence with retained limitations. The b22/b23 repeat establishes logical edge/evidence equality, not Parquet byte identity. No repeat is claimed for 4e2. Later stage/shuffle measurements from b31 cannot be attributed to these runs.

Community, path and paper summaries have separate producer versions and receipts. The b24 COMMUNITY_WINDOW consumer unit is not a path or paper unit. P8's original b24 parser integration ends at one verified 1,688-byte UTF-8 summary with SHA `384a75f5c55b73144d7d6c76f672bb7df37b7a765a67a03c974a35fd1709630d`. Source: P8 `docs/agent-runs/phase-08/p8-p6-parser-01/010-b24-retry-result.md`; receipt inventory digest `441752b2a7dd2fb08fbd9a068e47b676f44352197e53a56e909f48fdac79fadb`.

A later single P7-localized b24 unit was read by the unchanged P8 reader: exit 0, 27/27 checks, one matching row, reference-identical summary bytes; 68/69 fields equal, with only runRoot changed as expected. P8 `p8-p6-localized-readback-01/001-result.md` SHA `5587cb353ef5788414b94b8a2a6560e7467c6a83dbeff5732117de4c5fbd317f`; `gates/receipt.SHA256SUMS` SHA `da3c150c78fc9fd4ead39154080ebbf3ffd2668a83e1edffbeda772045e8b7ec`. This remains fake-port/local publication and localization. Physical delivery and the other five units remain open; no embedding or AWS load follows automatically from parser success.

## 5. Gaps that block a complete lineage claim

1. Producer full-context completion and role inventories must be supplied and bound to each receiving cohort. P4 reports thirteen role inventories and receiving work-context completion unavailable in its consulted records; this is scoped absence, not proof that no artifact exists anywhere.
2. Review/registration of an exact real receiving profile and actual J01/J02 upstream agreement remain separate from synthetic composer tests and historical J10/J11 checks.
3. Physical storage delivery, real embedding ingestion/retrieval and service consumption need the same selected run/window/binding identity. Local component receipts cannot be concatenated into a fictitious integrated run.
4. Select a release revision, map every evidence locator to retained distributable files, and verify reproduction through its README. Do not copy private ER/gold/benchmark rows into the report.

Evidence attribution: the P5 reconciliation and linked local draft were read for this candidate; P6/P7/P8 results and hashes are HQ/producer handoffs, not new independent rehashes of their runtime artifacts. No new run or registration occurred.

## Portable candidate scope

Historical hashes identify source artifacts, not this relocated successor. External evidence locators are provenance references, not bundled runnable inputs. See [candidate provenance](candidate-provenance.md) for current reporting deltas and pending release verification.
