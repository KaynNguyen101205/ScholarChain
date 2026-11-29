# ScholarChain final report

**Author:** Nam Khanh Nguyen (individual project, nnguy102@uic.edu). **Status as of 2026-11-24:** not a complete submission. This report describes the **submission tree**, the local branch `submission-prep` (worktree `/home/namkhanh/ScholarChain-submission`, HEAD `f695d0c` when read): the `phase-12-terraform-local` HEAD, the working-tree docs, evidence, `infra/emr-b2` candidate and scripts (`b3e9293`), `--no-ff` merges of `phase-06-integration-local`, `phase-07-storage-local`, `phase-08-embedding-local`, `phase-09-rag-local`, `phase-10-services-local`, `phase-11-adversarial-local`, `phase13/automation-local` and `phase14/deployment-local` (conflict resolutions: `build.sbt` rag test directories union, `HadoopTestWiringSpec` union, `scripts/` at the committed phase-13 v5 versions), and a scalafmt-only fix to the embedding adversarial `ChildProcess.scala`. **Not included**, because it existed only as uncommitted work in other worktrees: the phase-07 `modules/storage-aws` / `storageAws` work; phase-13 D-30-02 freeze-2 and J11 freeze-5 `tf_root`, `j11-localization`, `emr-b2` and `r56-real` scripts; and uncommitted owner-accepted items of phases 8, 9, 10 and 11. Nothing is pushed or tagged. **`sbt check` on this tree: [SBT CHECK RESULT FOR FINAL TREE TO BE FILLED].** Earlier result, on the pre-merge `phase-12-terraform-local` tree only (2026-11-24, PASS): contractTests 2218, core 2808, core212 2808, hadoop 2402, sparkAnalytics 181, entityResolution 160. The three requested integrated AWS demonstrations are 0 of 3 complete, no final tag exists, and the release identity is not selected. The report follows the 25-section structure required by the course README ("Final report structure", `~/cs441-reference/course-project/README.md` lines 2860 to 2890). Sections are based on retained phase evidence, the current HQ operational record and, for the local runs of 2026-11-23 and 2026-11-24, archived evidence outside the repository that is referenced by name and SHA-256. Historical Section 8 (8.1 to 8.9) is preserved from the original report; the original Section 6 (exposure correction) now appears as 8.10. Appendices A to C carry the contribution table, the status of deliverables D01 to D20 and the submission requirements. Anything not observed is marked as not verified. No test, score or successful AWS workload is claimed by this document that is not stated with its evidence.
## Latest status (2026-11-29)

The 50K pipeline ran end to end on AWS in one driver command twice: [run 37](../docs/evidence/run37-c50k-full-chain-ohio/README.md) (Hadoop stages as local-runner jobs on the EMR node, 24 of 24 evidence checks) and [run 39](../docs/evidence/run39-c50k-full-chain-yarn-ohio/README.md) (the same stages as 12 YARN applications, 12 succeeded, 28 of 28 checks). Both used one EMR node, 50K input, and left the evidence in the repository; both costs are estimates (about 0.56 and 0.71 USD), no bill was read. Not done: elasticity measurements (scale-out and scale-in), a screen-recorded AWS demonstration of the 50K run (pending at the time of writing), and a deployed Scala runtime-agent or services layer (the REST demo is a Python gateway over the real stores). The blocks below are dated and kept as history.

## Status as of 2026-11-24

This block supersedes the O6 sentence in Section 1 of earlier drafts and adds the O7 and O8 outcomes and the local and emulator evidence that appeared afterwards. Measured facts are stated with their evidence; interpretation is labeled.

- **O6 (small Ohio, execution `ohio-o6-20261123-01`) did not complete.** Preparation applied (51 managed resources). Intent publication succeeded once, with real t0 17:17:17Z. The independent local admission then refused it with `PARENT_CHILD_SHARED_PROVIDER_BINDING`: the receiving check required a cumulative provider-request cap of 5, while the genuine O6 receipt carries 24, which the V129 decision authorized. The defect was in the offline receiving check, not in publication. An isolated, reviewed offline successor now admits that receipt. Publication was not retried.
- **No cluster, no HTTP request and no workload ran** under O6; no watchdog was armed. The screen recording of the stopped attempt (94 seconds, about 35.7 MB) exists outside the repository; its verifier found no query or demo evidence, so it is attempt evidence and not a demonstration.
- **O6 restoration was applied, with no compute.** Per the operator closeout `P12-OHIO-O6-ACTUAL-LOGICAL-CLOSEOUT-01.json` (outside the repository; SHA-256 `104db159e607d82a493aa1f5012a02a75c05db67665037e39ce4649793d47d85`, observed 2026-11-23T18:50Z), the restoration apply reported 0 added, 2 changed, 0 destroyed at state serial 17; `computeCreated`, `httpQueryPerformed` and `watchdogApplied` are all false. An earlier retirement plan failed with HTTP 401 (expired login) and a second plan completed. The closeout's scope is controlled O6 operations only, and it does not assert that bucket readbacks equal the original baseline (the before and after bucket digests differ). The actual bill is unknown (`actualBillUSD` null). A before/after resource inventory is not in this repository; see [docs/attempt-history.md](../docs/attempt-history.md). This replaces the earlier statement here that the retirement plan had not been applied.
- **O7 (`ohio-o7-20261123-01`) also failed before compute**: its intent-publication program stopped before any mutation (`FRESH_RECORDER_PROGRESS`), and the preparation policies were then restored through a reviewed successor chain (apply exit 0, serial 18 to 19). See [attempt history](../docs/attempt-history.md).
- **O8 (`ohio-o8-20261123-01`, prefix `ohio-h-`) also failed before compute** (observed 2026-11-24 UTC). Preclock plan and apply were admitted (00:49:01Z, 00:51:49Z), the immutable intent was published and independently verified, and it was admitted with t0 00:53:17Z and create cutoff 01:08:17Z, the first lift of the intent-admission defect that stopped O6 and O7. The watchdog-arm plan was admitted at 00:55:33Z, but its apply failed at 00:57:16Z (provider host exit 3, `KeyError rev['parentProjectionSha256']` at `phase-stages-02/stage.py:501`) because the orchestrator-authored plan-review JSON lacked that field, before the operation root was created. No ARM schedule, egress, cluster or workload was created, and the cutoff could not be met, so the attempt failed at ACTIVE. Cleanup (withdrawal, retirement plan and apply on route 2) was in progress; no restoration result is claimed. See [attempt history](../docs/attempt-history.md).
- **Demonstrations: 0 of 3 meet every evidence item; small Ohio is PARTIAL (update 2026-11-26: a bounded single-run EMR demonstration, run 3, completed the Spark graph and R4 steps on EMR with `DEMO PROVEN`; no HTTP query, no actual bill and no screen recording; see `docs/evidence/ohio-emr-demo-run3/`).** In the scheduler-based attempts, O4, O5, O6, O7 and O8 all failed before compute (O8 outcome: failed at ACTIVE, create cutoff missed, no compute created). The 10K run has not started (its preparation window expired) and the 50K run is source preparation only. Attempts O4 to O11 stopped before compute. O9 and O10 were genuine AWS runs in Ohio that also stopped before compute: O9 failed at intent admission (admit cap defect, fixed) before ARM, and O10 completed preclock rebind, intent admission, ARM plan (review APPROVE) and the first real ARM apply (3 resources) on 2026-11-24, then stopped at the one-shot ack observation, about 30 s before the first scheduled invocation's REPORT was queryable. **No EMR cluster was created in O4 to O11** (O24 and O27, below, did create one). O11 (ohio-k, 2026-11-24): preclock plan and apply ADMITTED, including removal of the O10 residual IAM role policy; intent published and admitted; the watchdog-arm plan was refused by the parent-projection 'inline inventory/order' check (cached inline policy list still named the deleted policy). Nothing costly was created; no EMR cluster. O12 to O23 are not narrated here. **O24 and O27 each created a real EMR cluster in Ohio and both failed at bootstrap action 1 (the J11 localizer):** O24 ended with `localized CODE=REFUSED REFUSAL=SYMLINK_IN_ROOT_PATH` (cluster `TERMINATED_WITH_ERRORS`, stack `CREATE_FAILED`); O27 failed at the same step, with root cause that EMR symlinks `/var/tmp` to `/mnt/var/tmp` (`ln -nsf /mnt/var/tmp -T /var/tmp`) and the localizer refuses a symlink in the root path. The AWS account was returned to its clean baseline after each attempt by owner-run retirement applies. No Hadoop or Spark job ran on EMR. Sources: orchestrator-reported attempt notes and closeouts outside this repository (`/home/namkhanh/work/o24-retire/`, `/home/namkhanh/work/o27-retire/`); no raw AWS receipt for these two attempts is committed here. Later O10 retirement removed the ARM schedule and alarm; the IAM role policy remained because the 60-minute RETIRE financial window closed (state at the 15:50Z log entry). Spend is approximately zero; cumulative booked ceilings are 38.10 USD of 60 gross / 48 stop (caps, not bills). Sources: HQ `phase-routing.md` and `O11-B9-STATUS.md`, outside this repository; account identifier omitted. The pipeline is demonstrated only by local and emulator evidence.
- **Local fallback evidence (not AWS artifacts).** All items below use no AWS service. Paths are in the HQ coordination directory (outside the repository), under `hq-coordination/`.
  - `local-fallback-video-20261124-01/`: `local-demo-20261123-03.mp4` (11,575,584 bytes, SHA-256 `3f13e19bb530e493033e153db468d5492eabe26d539e04ca633b4acfe463b7bc` per its manifest) and its narrated version `local-demo-20261123-03-voiced.mp4` (13,863,315 bytes, SHA-256 `81b76abcb9aedd9e36d61dc415767c81cbdd16201c4de9679d69076236d68858`, computed 2026-11-24). It replays one captured local session on a 10-record real DBLP sample (Hadoop local runner chain, local Spark graph build with Graph COMPLETE and 14 edges, R4 PASS 14/14) and then a local REST query that runs on **synthetic fixture data**. The same directory holds `guard-probes-local-20261123-voiced.mp4` (2,043,288 bytes, SHA-256 `d1f8c0d2bc196c42b2c294d9b09b067587fde123192901030804dccfc3f9f671`), a replay of dangerous-command guard probes. Its manifest states that the probe payloads are simulated JSON built from fixture rows and that nothing was executed against AWS or Terraform; the real part is the guard's exit codes and stderr and the `test-guard.sh` totals.
  - `local-scale-video-20261124-01/`: `scale-local-demo-20261124-voiced.mp4` (6,857,821 bytes, SHA-256 `6e4d7327f549faf0e4a7136a49147df2a4bc3ea2fd2814efd1c97157cb2614f7`, computed 2026-11-24; the manifest hashes the unvoiced `scale-local-demo-20261124.mp4` as `d440ae0e89937996e52519ef262ccec5ff875844372f620b78c49cbd734f2226`). It shows two local Spark graph runs on real-sample-derived input, with evidence class `REAL_SAMPLE_DERIVED`, integration level `LOCAL_REAL_INPUT_G4_DRAFT`, gates G1 to G6 open, local only. The saved-run facts are in the table below (source: `/home/namkhanh/work/local-scale/VERIFY-REPORT.md`, SHA-256 `2cbf0b436a832cf77dea76dc8d219b25530abbcb859ae866833f27290500776c`, and the video manifest, SHA-256 `39fc162a3d9a9eb617aae05edd252ae71cc7739114ef6bc6e77ac2d7a3b5fe01`).
  - `emulator-demo-20261124-01/`: an optional-bonus run of AWS Emulator 1.0.596 against the storage adapters, `EMULATOR-REPORT.md` (SHA-256 `dacd5f3b3348e054dade3cc6032273150d692d3b2608a86a7ba1797618b2e5e2`) and `emulator-demo-voiced.mp4` (9,819,151 bytes, SHA-256 `8e0adc0a9220684af29aae5e6f00c22f127e372a8ab0d7790c68c39d44678c95`, computed 2026-11-24). Every call targeted 127.0.0.1. It is not AWS evidence (Section 10).

| Local scale run (saved) | 10K | 50K |
|---|---|---|
| Run ID | `run-3f792ed9baddeb453a3155574d1a084f` | `run-6f7c3acb6bc38ae43394b76ff150c378` |
| Graph job wall time and state | 82 s, COMPLETE | 127 s, COMPLETE |
| Readback (`CollabGraphLocalRun --verify-run`) | ACCEPTED, 18 tables, 10,000 work-inclusion rows | ACCEPTED, 18 tables, 50,000 work-inclusion rows |
| R4 edge-evidence verifier | PASS, 21/21 edges, 22 evidence rows, 0 failing, 0 orphan | PASS, 171/171 edges, 237 evidence rows, 0 failing, 0 orphan |
| Mentions accepted by entity resolution | 55 of 16,801 | 435 of 121,948 |

Interpretation: the graphs are very sparse because only pairs with two accepted endpoints become edges, so these are not rich collaboration graphs, and 21 and 171 edges are far below the course's recommended scale of 1,000,000 edges. A live rerun of the 10K job during the recording produced a different run ID (`run-2187318651ad3c339db6fd63bc046889`) and manifest hash than the saved run; run IDs and manifests are not byte-reproducible, and the cause was not investigated. The rerun was not verified by R4 or readback; the verifiers ran on the saved runs. These local runs do not change the count: **0 of 3 AWS demonstrations are complete.**

- **Cost:** no actual bill exists; see [docs/cost-and-limits.md](../docs/cost-and-limits.md). **Demo status table:** [docs/demo-status.md](../docs/demo-status.md). **Deliverable status:** [docs/submission-checklist.md](../docs/submission-checklist.md) and Appendix B.

Video links. Local and emulator entries link the owner-provided unlisted YouTube videos. The AWS rows have no video because no AWS demonstration was completed.

| Video | Link | Nature |
|---|---|---|
| Small real Ohio AWS demo | No video of the run exists (not recorded). Run 3 completed the Spark graph and R4 steps on EMR; evidence in `docs/evidence/ohio-emr-demo-run3/`; run 4 (optional Hadoop step) was blocked twice by an organization SCP deny on `ec2:CreateNatGateway` (`docs/evidence/ohio-emr-demo-run4-blocked/`), no cluster ran; resolved by a NAT-less root: runs 5 and 6 (`docs/evidence/ohio-emr-demo-run5-nonat/`, `docs/evidence/ohio-emr-demo-run6-hadoop/`) completed Spark graph and R4 and, in run 6, the Hadoop local-runner chain on the EMR primary node (not YARN-distributed); the Spark graph output of run 6 was then loaded into DynamoDB and S3 Vectors and queried on AWS with owner-run scripts (`docs/evidence/ohio-store-and-query/`; deterministic non-semantic vectors; no service, no Neptune, no Bedrock) | AWS, PARTIAL (no video) |
| About 10K works AWS demo | No AWS cluster demo video exists (see Known limitations) (not recorded) | AWS, PENDING |
| About 50K works AWS demo | No AWS cluster demo video exists (see Known limitations) (not recorded) | AWS, PENDING |
| Local real-sample demo, narrated (`local-demo-20261123-03-voiced.mp4`) | https://youtu.be/l-V4gBGfDDI | Local, not AWS; query uses synthetic fixture data |
| Local guard probes, narrated (`guard-probes-local-20261123-voiced.mp4`) | https://youtu.be/5fvxthZ88CA | Local, simulated payloads |
| Local 10K and 50K scale demo, narrated (`scale-local-demo-20261124-voiced.mp4`) | https://youtu.be/xcaem-g0Dvs | Local, not AWS |
| AWS Emulator optional-bonus demo (`emulator-demo-voiced.mp4`) | https://youtu.be/ZTd_G2fZXbA | Local emulator, not AWS |
## 1. Problem and motivation

Scholarly collaboration data is spread over millions of publication records, name variants, institutions, venues and identifier systems. A literal author-string count cannot say who has the broadest collaboration network, how two researchers are linked through intermediate coauthors, or who bridges separate communities. Answering those questions needs identity resolution, coauthor-pair generation, a temporal graph and auditable path evidence. The course also asks for the software itself to be produced through a controlled agentic workflow with one writer per artifact class, independent review and human gates (course README, "Overview and motivation"). Hadoop MapReduce is used for record-parallel work (parsing, normalization, blocking and pair expansion, where a paper with n authors yields n(n-1)/2 pairs), Spark for iterative graph analytics, and Neptune, DynamoDB, S3 and S3 Vectors for the roles stated in Sections 10 and 11. This is an individual project by Nam Khanh Nguyen.

### Objective and current outcome

ScholarChain connects scholarly-data processing with graph analytics and evidence-bound retrieval. The intended workflow starts with real DBLP works and enriches them using OpenAlex, Crossref and ORCID. Hadoop processing produces scholarly entities and relationships, entity resolution supplies researcher identities, and Spark builds windowed collaboration graphs and analytical summaries. Storage, embedding and API components then support answers whose evidence belongs to the selected graph, window and publication binding.

The implementation separates successful local processing, synthetic contract tests and actual AWS observations. These are useful but different kinds of evidence. In the retained local Ohio smoke, a ten-record sample reached Graph COMPLETE and R4 PASS, with all 14 edges verified and no orphan evidence keys. Synthetic service tests separately exercised receipt wiring. AWS foundation provisioning and input staging were also observed. None of these separate milestones establishes a complete AWS data-to-answer execution.

**Current integrated demonstration result: 0 of 3 owner-requested AWS HTTP demos completed; the small Ohio demonstration is PARTIAL because run 3 completed the Spark graph and R4 steps on EMR without an HTTP query (see `docs/evidence/ohio-emr-demo-run3/`) (update 2026-11-26 for the scheduler-based attempts: EMR clusters were later created in O24, O27, O30 and O32 without a completed demonstration, and O33 was blocked by a new organization policy; see the README section "EMR cluster attempts O28 to O33").** The small, approximately 10,000-work and approximately 50,000-work demonstrations remain pending. O4 ended without compute and was restored at state serial 13. The subsequent O5 attempt completed preparation policy changes but stopped before publishing intent because its credential-coverage window was insufficient. P12 restored the same 51 managed resources at serial 15; actual restoration admission is `4b94e7c45972ac35d104f30dca94587dadffe23a6ce077950f7297d02e6fad4e`, and closeout is `e291ac4f5add17fdce85fa0836ccc2fccd59566f2d28bdc7db0a592dcebeae00`. O5 produced no cluster, query or recording. The fresh 10K preparation has two genuinely published and verified program artifacts, but no data-processing or query result. O6 source integration separates preparation credential renewal from the eventual workload clock; it is not a successful run. These are preparation and restoration facts, not graph, serving or scale results. Successful future results must be inserted with their actual run and package identities; failed attempts remain part of the history.

## 2. The three collaboration research questions and required metrics

The course defines three questions: (1) which researchers have the broadest collaboration networks and the largest author teams; (2) how connected researchers are through coauthors (direct collaborators, shortest paths, components, hops); (3) which researchers connect otherwise separate communities (communities, a bridge measure such as betweenness or an approximation, cross-community degree or participation coefficient, k-core). Required per-researcher quantities are P_r (publications), C_r (distinct coauthors), T_r (coauthor occurrences), A_r (average coauthors per paper), M_r (maximum on one paper) and W_r (weighted degree). Each coauthorship edge records `jointPublicationCount`, `firstCollaborationYear`, `lastCollaborationYear` and `representativeWorkIds`. Connectivity needs `d(u,v)`, `componentId` and `componentSize`, and all metrics must be time-aware. Source: course README, "What must be measured".

Status, measured: the Spark job `scholarchain.spark.collab.CollabGraphJob` produced graph runs whose readback verifier accepted 18 output tables on both the 10K and 50K local runs, and the R4 verifier confirmed that every emitted edge had supporting evidence rows (21/21 and 171/171; Section 9). **Not verified in this edit:** which of C_r, T_r, A_r, M_r, W_r, components, communities, a bridge measure, k-core and yearly windows each of those 18 tables carries, and whether `d(u,v)` path retrieval exists outside the Spark output. The per-table schema is in `modules/spark` and [docs/architecture.md](../docs/architecture.md). No metric query was answered end to end on AWS, and no answer to the course's representative question was produced by a deployed system. The local graphs are very sparse (Section 9), so metric values on them say little about real collaboration structure.

## 3. Dataset selection and licenses

The four named data sources are DBLP, OpenAlex, Crossref and ORCID. A DOI, ROR, arXiv identifier or an ORCID namespace asserted by OpenAlex does not count as another acquired source. The retained registry is `datasets/dataset-manifest.yaml` at producer revision `88b3aeb1392d543baf74d84791bb0a2ac81542dc`, SHA-256 `4d93daffeb72bf059c3a70c2dbcf9513a2f6d786d2e175e27255a441e5c45908`.

| Source | Retained registration | Interpretation for this report |
|---|---|---|
| DBLP | Normalized ten-record subset at manifest line 185; later raw subset at 370; source declaration 1214 | Works, bylines, venues and years provide the seed. The public normalized sample has 3,513 bytes and SHA-256 `93917f5d48e8355e7e6448ccaf649a227d14e0a7630dffb0053d4466094bc2a4`. |
| OpenAlex | Five-record API sample at 235; declaration 1621; later B2 registration/review in P5 records 530/534 | Author candidates, institutions, topics and affiliation strings supply enrichment. Registration does not prove use by a particular new run. |
| Crossref | Pilot at 282 and 28-record DOI cohort at 473; declaration 1806 | Publisher metadata supports DOI/byline cross-checking. Accepted Phase 4 closure reports normalization/join use; the exact current integrated consumer receipt remains separate. |
| ORCID | CSV lookup at 325 and works-anchor projection at 518; declaration 1973 | Public identity and self-asserted works/employment evidence support resolution. Historical integration is reported, but it is not a receipt for a new AWS execution. |

The accepted Phase 4 closure is identified by `6a4182d921fed1d625607a66621ff443b14a51db`. Its historical Crossref/ORCID use should not be described as globally absent. Conversely, sample availability and historical use do not prove that all four sources were consumed in each final demonstration. The final run evidence must identify the actual consumed roles, inventories, counts and refusals.

Lineage uses producer/job, source revision, schema, policy, run/window identity, part inventory, byte size and SHA-256. A required table with a verified count of zero is different from a missing table. Physical row counts are not automatically distinct-entity counts. The report includes aggregate evidence only; private ER pairs, membership files, raw HTTP bodies, credentials and private resource identifiers are excluded.

Licenses and reuse terms per dataset are recorded in [datasets/LICENSES.md](../datasets/LICENSES.md) and in `datasets/dataset-manifest.yaml`; this report does not restate license terms from memory. Samples and schemas are under `datasets/samples/` and `datasets/schemas/`, with bounded retrieval scripts under `datasets/scripts/`. The course asks for DBLP plus at least three enrichment datasets in the actual bounded pipeline. Whether all four sources were consumed in one integrated run is not shown (see above). The course's recommended minimums (100,000 DBLP works, 10,000 embedded chunks, 1,000,000 edges) are not met by any retained run; the largest local run used 50,000 works (Section 9). No instructor approval of a smaller scale is retained in the repository except the 2026-11-19 accommodation quoted in Section 17.

## 4. Agentic software factory architecture

The build-time system follows the course's reference workflow (an orchestrator plus subagents). Present in the repository and inspected on 2026-11-24:

- 18 subagent role files in `.claude/agents/` (factory, build, domain, dataset, hadoop, entity-resolution, spark, storage, rag, service, test, code-reviewer, infra, deploy, experiment, documentation, incident-responder and dependency-updater roles), 5 project commands in `.claude/commands/` (deploy, rollback, incident, run-pipeline, experiment), hooks in `.claude/hooks/` (`guard-dangerous.sh`, `format-scala.sh`, `verify-tests-ran.sh`, `validate-agent-files.sh`, plus the test helper `test-guard.sh` and its fixtures), `.claude/settings.json`, `.mcp.json`, [CLAUDE.md](../CLAUDE.md) and [docs/agents.md](../docs/agents.md).
- Topology: the main session is the orchestrator and is not a subagent. Subagents do not invoke one another, and all routing passes through the orchestrator ([docs/agents.md](../docs/agents.md), "Topology").
- Replayed 2026-11-24 from the repository root: `bash .claude/hooks/validate-agent-files.sh` printed `validate-agent-files: 18 agents, 0 finding(s)`, exit 0.
- The agent catalog (purpose, owned paths, tool fence, example orchestrator instruction, verification command, report fields) is the candidate [docs/P1-r2-factory-catalog-remediation-v1.md](../docs/P1-r2-factory-catalog-remediation-v1.md). Its independent review and ratification are pending. Replay instructions are in [docs/reproducing-agentic-workflow.md](../docs/reproducing-agentic-workflow.md), which is proposed and has not been executed from a fresh clone.
- Why this design: the control plane makes ownership, evidence and human approval explicit so that generated work cannot silently cross artifact classes. It is not claimed to improve code quality, and Section 19 reports that no factory evaluation exists.
- Not verified here: whether the working-tree modifications to `CLAUDE.md`, `docs/agents.md`, the guard hook, its fixtures and the infra-engineer role were ratified. The tool-version record that the course requires (Claude Code client, JVM, sbt, Scala, Terraform, AWS CLI) was not located as a single file. The versions pinned in `project/versions.properties` and `infra/terraform/versions.tf` are the nearest record.

## 5. Authority and ownership design

[docs/agents.md](../docs/agents.md) is the authoritative one-writer ownership map. Each artifact class has one creating agent (for example `modules/core/**` to `domain-engineer`, `modules/hadoop/**` to `hadoop-engineer`, `infra/**` to `infra-engineer`, and `README.md` plus `docs/**` except `docs/agents.md`, `docs/agent-runs/**` and `docs/incidents/**` to `documentation-engineer`). `code-reviewer` has no write tools, `infra-engineer` may author plans but not apply them, `deploy-engineer` runs only approved scripts, and every agent declines out-of-scope work and names the owner. The module dependency graph is acyclic, and the code is Scala 3 except the Spark jobs, which are Scala 2.12 on `core212` ([CLAUDE.md](../CLAUDE.md)). Enforcement is by hooks and permission rules whose limits are documented in `docs/agents.md` ("Enforcement mechanisms and limits"): text-matching guards can be bypassed by indirection, caller identity is not authenticated, and the guard's identity handling has simulated fixture coverage only.

Measured: `bash .claude/hooks/test-guard.sh` was replayed on 2026-11-24 from the repository root with exit 0 and last line `SIMULATED guard cases: 662 fixture rows, runs pass=2433 fail=0` (the same totals were recorded on 2026-11-23). Ownership gaps found while preparing the submission are listed in [docs/submission-checklist.md](../docs/submission-checklist.md).

## 6. Human gates and repair loops

Gates defined in `docs/agents.md` ("Escalation and human gates"): constitutional changes need human ratification and a session restart; data destruction needs explicit human approval with a named scope; security changes are proposed, reviewed and then human-approved; infrastructure apply needs a human-verified plan, account, Region, cost bound and destroy list; deployment needs a human-approved commit, plan and environment; expensive scale changes need a human-approved bound. Evidence is under `docs/agent-runs/`, where the submission tree holds `phase-00` to `phase-14`. Phase 01 holds the fullest set: prompt, initial and repair reports, three repair rounds, a code-review REQUEST_CHANGES record, human gates and a commit record. Phase 05 holds numbered records (cited in Section 8). The course's per-phase file set (`prompt.md`, `agent-report.md`, `human-gate.md`, `commit.txt`) is complete by file name only for Phase 01, and other phases use different record names. In the submission tree the directories `phase-06` to `phase-11`, `phase-13` and `phase-14` are also present, merged from the local phase branches; uncommitted later worktree evidence is not included.

Repair loops visible in retained evidence: Phase 01 repairs 01 to 03 after a REQUEST_CHANGES review; Phase 05 finding B-1 and residuals R1 to R4 (Section 8); and the O4 to O10 attempt chain (Section 21), where each failure was routed to a reviewed successor rather than edited in place.

### Human, agent and manual-edit attribution

The course requires a distinction between agent-generated work accepted unchanged, agent-generated work repaired by another agent, agent-generated work edited manually, and human-authored prompts, labels and decisions. **A per-file classification was not produced.** What can be stated from evidence: the 200 entity-resolution evaluation pair labels and the decisions at human gates are human-authored (owner attestation, Section 8.1); repairs by another agent are recorded where a `repair-NN` file exists (Phase 01); manual edits are not itemized anywhere in the repository, so they are unknown, not zero.

### Contribution table

Individual project with one student. The agent column names the role that produced drafts under the owner's direction. It is not an independent contributor.

| Area (course list) | Nam Khanh Nguyen (human) | Agent system | Evidence |
|---|---|---|---|
| Architecture | Selected and defended the architecture; module boundaries and the Scala 2.12 exception recorded in CLAUDE.md | Drafts under factory, domain and build roles | [CLAUDE.md](../CLAUDE.md), [docs/agents.md](../docs/agents.md) |
| Prompting | Authored or adapted phase work orders and the numbered orders cited in Section 8 (for example order 876) | Executed work orders | `docs/agent-runs/**` (human-owned) |
| Ratification | Human gate decisions and ratification of constitutional changes where recorded | None; agents cannot ratify | [docs/agent-runs/phase-01/human-gate.md](../docs/agent-runs/phase-01/human-gate.md) and later gates |
| Implementation review | Reviewed reports and accepted or rejected phases | `code-reviewer` read-only verdicts; `test-engineer` adversarial tests | review and test reports under `docs/agent-runs/**` |
| Datasets | Chose datasets and ruled on sampling and license questions | `dataset-engineer` manifest, scripts and samples | `datasets/**` |
| Entity-resolution labels | Personally labeled all 200 evaluation pairs (owner attestation) | Policy, feature and evaluator code by role agents | Section 8, [D07](../docs/phase-05-entity-resolution-D07.md) |
| Experiments | Authorized and ran operator steps for the Ohio attempts and the local runs | Provider and program tooling by role agents | Sections 17 and 21 |
| Documentation | Reviews and accepts | `documentation-engineer` drafts | README, `docs/**`, this report |
| Demonstration | Records and narrates the videos (the owner records the narration) | Replay scripts, frames and narration text prepared on the orchestrator side | Section 1 status block |

The table describes roles from the repository and the HQ record. It is not a measured effort split; hours and line counts were not measured.

## 7. Hadoop pipeline

The offline chain and request-time chain are separate. The production Hadoop API `scholarchain.hadoop.DblpPipeline.run` performs the parsing chain. The packaged `scholarchain.hadoop.DblpLocalMain` provides the bounded J01/J07/J08 local entry point: extraction, publication teams and coauthor-pair expansion. That runner ends at J08. Spark requires a compatible J09 export and J11 resolution, not merely the input XML.

The retained packaged Hadoop r2 smoke used Java 17 and an application JAR plus six ordered external Provided JARs. The application JAR SHA-256 is `b7d85a5bf74d18e476fe66e55639e995a26da6ee437a38e73db6e805f4ab7337`. The matching reviewed source/spec and README were subsequently committed at `987949fc7e7ef386b731359d0007ed3d64398bfe`. The successful execution belongs to the tested precommit composition; branch publication does not create a fresh-clone receipt.

That local smoke completed with SUCCEEDED/COMMITTED, 10 teams, maximum team size 7, maximum pair expansion 21 and 38 emitted pairs. Its CLI suite passed 11 tests; six invalid-argument controls exited 2. The initial compile failure remains retained. Historical P4B2 records also report 10 works, 25 mentions and two venues, but those older counters must not be presented as newly measured r2 counters. The retained SLF4J no-operation logging limitation and external classpath requirement apply.

Counters, reject outputs and job contracts are documented in `modules/hadoop/JOBS.md` and in [docs/phase-04-hadoop-report.md](../docs/phase-04-hadoop-report.md) with its [addendum](../docs/phase-04-hadoop-report-addendum.md). The retained Hadoop executions are local runs (the local runner and the J09 timings in Section 17). **No EMR MapReduce run was observed**, so the course's "EMR run" evidence for Hadoop is missing. The packaged runner `DblpLocalMain` is not in the submission tree (searched `modules/`); it is at commit `987949f` on `hadoop-runner-r2-local`.

## 8. Entity-resolution method and evaluation

The full deliverable D07 is [docs/phase-05-entity-resolution-D07.md](../docs/phase-05-entity-resolution-D07.md). It holds the evidence table that maps every number to its source. This section summarizes it.

**Sources.** Every number below comes from the published held-out report ([md](../docs/phase-05-evaluation-2ccedbb5/er-evaluation-report.md), SHA-256 `3268d029…69f`; [json](../docs/phase-05-evaluation-2ccedbb5/er-evaluation-report.json), `4a876824…bf4`) or from a cited record. All of them are aggregates.

**Measured and interpreted.** Unmarked statements are measured facts. Paragraphs headed **Interpretation** give this report's reading. Values marked *derived* are quotients of cited counts.

### 8.1 Method

- **Blocking and features.**
  - Blocking under [`blocking-key-v1`](../modules/entity-resolution/policy/blocking-key-v1.md) generates candidate pairs only, and a shared key is never evidence of identity.
  - [`candidate-features-v1`](../modules/entity-resolution/policy/candidate-features-v1.md) measures 18 WORK features and 22 MENTION features.
  - The evaluated labels have no venue, affiliation, citation-neighbourhood or source-reliability evidence (R-B3; §8.5).
- **Scoring policy.** [`match-scoring-v1`](../modules/entity-resolution/policy/match-scoring-v1.md) applies an evidence hierarchy:
  1. exact identifier: DOI for works, ORCID for author mentions;
  2. deterministic bibliographic rules;
  3. blocked probabilistic scoring on an integer evidence sum `W`;
  4. a bounded LLM band;
  5. a human review queue.

  There are four outcomes: ACCEPTED, REJECTED, UNRESOLVED and CONFLICT. A shared DOI must be corroborated by bibliographic evidence, or the pair is CONFLICT and is never merged.
- **Thresholds (`match-thresholds-v1`).**

  | Threshold | Rule on `W` | Equivalent score |
  |---|---|---|
  | Accept | `W ≥ 38` | 0.93 |
  | LLM band | `9 ≤ W ≤ 37` | |
  | Reject | `W ≤ −9` | 0.35 |
  | Supporting group, `G_S` | 10 | |

  Three guards route pairs to the band instead of accepting them. The weights and thresholds were set a priori, before any label was seen, and are not calibrated.
- **LLM adjudication schema.** [`llm-adjudication-v1`](../modules/entity-resolution/policy/llm-adjudication-v1.md) defines:
  - a strict request schema and output schema ([request](../prompts/schemas/llm-adjudication-request-v1.schema.json), [output](../prompts/schemas/llm-adjudication-output-v1.schema.json));
  - an output with six members (`ACCEPT`, `REJECT` or `ABSTAIN`, and no free text);
  - a validator under which any failure is an abstention;
  - a cache key over the input, the prompt, the model and the policy.

  Only the deterministic offline stub runs. It always abstains. **Live LLM adjudication was not implemented.** No live call is authorized, and the [prompt pin](../prompts/adjudication/llm-adjudication-v1/prompt-pin.json) records an open blocker on Unicode line separators.
- **Researcher resolution.** [`researcher-resolution-v1`](../modules/entity-resolution/policy/researcher-resolution-v1.md) groups accepted mention pairs into researchers (J11).
- **Gold set.** 200 human-labeled pairs (`SAME`, `DIFFERENT` or `UNCERTAIN`), all held as an evaluation reserve ([record 552](../docs/agent-runs/phase-05/phase-5a/552-package-role-decision-b2-01.md)):

  | Cohort | Role | Selection | WORK pairs | MENTION pairs |
  |---|---|---|---|---|
  | `b2` | primary | salted hash rank | 44 | 132 |
  | `4e` | secondary | DOI-selected | 5 | 19 |

  The project owner confirms that they personally labeled all 200 evaluation pairs before receiving assistance.

  The development set is 13 WORK and 90 MENTION pairs. It is unlabeled and record-disjoint from the 200.
- **Metrics** ([`er-evaluation-v1`](../modules/entity-resolution/policy/er-evaluation-v1.md)).
  - Reported for work resolution (WORK) and for researcher resolution (MENTION), separately.
  - MENTION is measured at the pair level (J10) and at the cluster level (J11).
  - UNCERTAIN rows are excluded from precision, recall and F1, and included in the rate denominators. Bounds are given with UNCERTAIN read as SAME and as DIFFERENT.
  - Every rate carries a Wilson 95% interval.

### 8.2 Results (held-out, one attempt, freeze `2ccedbb5`)

| Set / kind / level | n | Precision | Recall | F1 | Coverage | Unresolved | Conflict |
|---|---|---|---|---|---|---|---|
| **b2 WORK** | 44 | 100.00% (25/25) [86.68%, 100.00%] | 89.29% (25/28) [72.80%, 96.29%] | 94.34% | 90.91% [78.84%, 96.41%] | 4.55% [1.26%, 15.14%] | 4.55% [1.26%, 15.14%] |
| **b2 MENTION, pair** | 132 | 100.00% (8/8) [67.56%, 100.00%] | 28.57% (8/28) [15.25%, 47.06%] | 44.44% | 65.91% [57.48%, 73.44%] | 33.33% [25.86%, 41.75%] | 0.76% [0.13%, 4.17%] |
| **b2 MENTION, cluster** | 132 | 100.00% (8/8) [67.56%, 100.00%] | 28.57% (8/28) [15.25%, 47.06%] | 44.44% | 62.88% [54.38%, 70.65%] | 33.33% [25.86%, 41.75%] | 3.79% [1.63%, 8.56%] |
| 4e WORK | 5 | 100.00% (4/4) [51.01%, 100.00%] | 80.00% (4/5) [37.55%, 96.38%] | 88.89% | 80.00% [37.55%, 96.38%] | 0.00% [0.00%, 43.45%] | 20.00% [3.62%, 62.45%] |
| 4e MENTION, pair | 19 | 100.00% (15/15) [79.61%, 100.00%] | 78.95% (15/19) [56.67%, 91.49%] | 88.24% | 78.95% [56.67%, 91.49%] | 21.05% [8.51%, 43.33%] | 0.00% [0.00%, 16.82%] |
| 4e MENTION, cluster | 19 | 100.00% (12/12) [75.75%, 100.00%] | 63.16% (12/19) [41.04%, 80.85%] | 77.42% | 63.16% [41.04%, 80.85%] | 36.84% [19.15%, 58.96%] | 0.00% [0.00%, 16.82%] |
| Pooled WORK | 49 | 100.00% (29/29) | 87.88% (29/33) | 93.55% | 89.80% | 4.08% | 6.12% |
| Pooled MENTION | 151 | 100.00% (23/23) | 48.94% (23/47) | 65.71% | 67.55% | 31.79% | 0.66% |

- **Pooled rows.** The pooled tables mix two selection rules, so they are not a population estimate. The headline is b2.
- **UNCERTAIN bounds, b2 MENTION pair** (42 of 132 rows UNCERTAIN). Read as SAME: P 100.00%, R 27.14%, F1 42.70%. Read as DIFFERENT: P 42.11%, R 28.57%, F1 34.04%. The other UNCERTAIN bounds are listed in D07 §7.3.
- **Errors.** There are 0 false positives in every set and kind. There are 28 false negatives in total.
- **R-G1 check.** 14 accepted b2 MENTION pairs carry `id_conflict = Y`, a flag that covers the parent works' DOIs only. All other sets and kinds have 0.
- **Threshold sensitivity (post-hoc, not used to select thresholds).**
  - In b2 WORK and in both 4e tables, every grid and sweep cell equals the frozen cell.
  - In b2 MENTION, precision is 100.00% in every cell. Recall falls to 21.43% at A = 51. Coverage runs from 61.36% to 65.91%. Cells with A = 26 have 16 INCOMPLETE pairs and cells with A = 32 have 12.
  - The guard and `G_S` ablations were not computed, and **no ablation number exists for the 200 pairs**. Local support now exists in a successor development revision, exercised on synthetic inputs only (§8.9).
  - No tuning was done.
- **Independent recomputation.** All 8 tables recompute EQUAL from the published JSON. An independent suite made 897 comparisons with 0 mismatches ([record 766](../docs/agent-runs/phase-05/phase-5a/766-e1-evaluation-run-and-e8-record.md)). Both were replayed for this report, with the same results.

### 8.3 Offline-stub abstentions

The stub routed 47 of the 50 unresolved pair decisions (*derived* 94.00%), and caused 25 of the 28 false negatives (*derived* 89.29%). The other 3 false negatives are EXACT_ID conflicts. By cohort:

| Set / kind | Stub-routed of unresolved | False negatives caused by the stub |
|---|---|---|
| b2 WORK | 1 of 2 | 1 of 3 |
| b2 MENTION | 42 of 44 | 20 of 20 |
| 4e WORK | 0 of 0 | 0 of 1 |
| 4e MENTION | 4 of 4 | 4 of 4 |

Across the whole real J10 runs, the stub band holds 530 of b2's 582 unresolved decisions and all 4 of 4e's 4 (record 766; [record 735](../docs/agent-runs/phase-05/phase-5a/735-hadoop-real-j10-j11-report.md)).

**Interpretation.** b2 MENTION recall is a lower bound set by an adjudicator that always abstains. It is not a measurement of adjudicated matching.

### 8.4 Scope and limits

- **Population.** The b2 estimates cover the **2,020** eligible pairs of base run B (WORK 136, MENTION 1,884). They are not estimates over all candidate pairs.
- **Blocked candidates only.** Recall is measured among blocked candidates only. Blocking recall and researcher-level precision over all minted researchers are not measured.
- **Calibration.** The scores are uncalibrated. The weights and thresholds are a-priori.
- **Sensitivity.** It is post-hoc, and the ablations are missing for the 200 pairs.
- **Development set.** 13 WORK and 90 MENTION pairs, unlabeled, against a target of 150 + 150.
- **Data.** The population is narrow: one OpenAlex venue-year sample and a 100-record DBLP export.

### 8.5 Threat-model limitations

- **Policy limits.** `match-scoring-v1` §10 states eight limits: no calibration data, a score that is not a probability, a small sample, recall among blocked candidates only, a narrow population, feature and identifier gaps, an LLM path without coverage, and development pairs that measure no accuracy.
- **R-X3 (poisoned records, fabricated identifiers and edges): partial.** Record 767 marks it partial, and no record cited here changes that. The consolidated threat model is [docs/phase-05-threat-model.md](../docs/phase-05-threat-model.md).
  - **Controls.** DOI corroboration with CONFLICT; J03 identifier refusals and J04 exact-ID conflicts; `GraphEdge` shape checks; and the closed LLM output, where a fabricated identifier can appear only as an extra member or a wrong echo, and every failure is an abstention.
  - **New tests.** Two synthetic suites, `ThreatPoisonedRecordAdversarialSpec` (10 tests) and `ThreatFabricationAdversarialSpec` (15 tests), pin these controls and pass in the owner's runs ([record 833](../docs/agent-runs/phase-05/phase-5a/833-test-engineer-threat-tests-report.md)). They ran inside the 2,400 `hadoop` tests of the full offline `sbt check` in [record 843](../docs/agent-runs/phase-05/phase-5a/843-full-check-805-1.md) and again in [record 854](../docs/agent-runs/phase-05/phase-5a/854-full-check-805-2.md), both exit 0. Code review: APPROVE ([record 850](../docs/agent-runs/phase-05/phase-5a/850-code-reviewer-805-code-report.md) Part B), with residuals R1 to R4 accurate to the code.
  - **Residuals and their disposition.** R1: a cross-source copy of a DOI and its bibliography is ACCEPTED. R2: a pair of bylines of a poisoned or conflicted work is still a pairwise MENTION ACCEPT by `D-M-SAME-WORK-SLOT-NAME` despite the work-level conflict; the test pins the pairwise ACCEPT, not a merge by a resolution run (record 850). R3: one duplicate DOI turns the legitimate record's WORK candidates into CONFLICT. R4: edge evidence is not tied to its endpoints or window. Under human order record 876 item 5, R1 to R3 are documented limitations of the frozen run, with follow-up routed to `entity-resolution-engineer`, and R4 is routed to the Phase 6 graph producer and consumer owners as an evidence-existence requirement ([record 881](../docs/agent-runs/phase-05/phase-5a/881-r1-r4-routing.md)). The frozen run and the published report do not change.
- **R-B1 and R-B3 (identifier namespaces and features): still partial in the evaluated configuration.** The DRAFT successors [`exact-identifier-v2`](../modules/entity-resolution/policy/exact-identifier-v2.md) (arXiv, Semantic Scholar, repository URL) and [`candidate-features-v3`](../modules/entity-resolution/policy/candidate-features-v3.md) (citation neighbourhood, source reliability, and now the identifier entries) are approved by code review and ready for human acceptance, in that order. Neither is accepted, and accepting one would not adopt it in production.
  - `exact-identifier-v2` is at D6, SHA-256 `3c90056ee43b3821427c827e1237eb5d92a173661554e80b8af9bb47b1a09d80`, and `candidate-features-v3` at D7, SHA-256 `a0479ed84bf862b7e8e313c5c4b9eca435fdf60dedc43f6477b21b495db5f7b4`. The `code-reviewer` verdict is APPROVE on both ([record 886](../docs/agent-runs/phase-05/phase-5a/886-code-reviewer-specs-d6-report.md); [record 890](../docs/agent-runs/phase-05/phase-5a/890-code-reviewer-cf3-d7-report.md)).
  - The human decisions of record 876 item 4 are applied ([record 883](../docs/agent-runs/phase-05/phase-5a/883-er-specs-d6-and-decisions-report.md); [record 888](../docs/agent-runs/phase-05/phase-5a/888-er-cf3-d7-report.md)). OQ-EI-5: the identifier annex, its restatement and the DOI-set differences are folded into `candidate-features-v3`. OQ-EI-1: an explicit source link between a preprint and its publication supports SAME, similar title and authors alone remain UNCERTAIN, and the automated identifier path abstains without that link. OQ-EI-2: Zenodo DOIs are routed as drafted, and the duplicate `doi` observation is removed. OQ-EI-3 and OQ-EI-4: bounded, read-only checks of the named official documentation are applied ([record 878](../docs/agent-runs/phase-05/phase-5a/878-oq-ei-3-4-documentation-checks.md)).
  - Caveats for acceptance: PC-11, which `candidate-features-v3` inherits, still has no recorded human confirmation; and disclosure G3 in record 890 states that under an accepted `candidate-features-v3` a pair of one stated shape cannot be ACCEPTED through the shared-arXiv rule until a later revision cites `arxiv` groups, which is intended.
  - Unwired DRAFT code in `modules/core`, for both build variants, covers both specifications ([record 832](../docs/agent-runs/phase-05/phase-5a/832-domain-cf3-unwired-report.md); [record 844](../docs/agent-runs/phase-05/phase-5a/844-domain-ei2-and-cf3-pc46-report.md)). Under order 876 it was brought to the current revisions ([record 891](../docs/agent-runs/phase-05/phase-5a/891-domain-d6-code-report.md)). The `entity-resolution-engineer` consult is CONSULT-APPROVE ([record 893](../docs/agent-runs/phase-05/phase-5a/893-er-consult-d6-code-report.md); [record 898](../docs/agent-runs/phase-05/phase-5a/898-er-consult-895-fixes-report.md)). The `code-reviewer` verdict asked for refusal-only fixes ([record 895](../docs/agent-runs/phase-05/phase-5a/895-code-reviewer-d6-code-report.md)) and then gave APPROVE ([record 899](../docs/agent-runs/phase-05/phase-5a/899-code-reviewer-895-fixes-report.md)).
  - The final full offline `sbt check` for order 876 ([record 900](../docs/agent-runs/phase-05/phase-5a/900-full-check-876-1.md)) passed with exit 0 with this code present: `core` and `core212` 2,808 tests each, `hadoop` 2,400, `contractTests` 2,218, `entityResolution` 160 and `sparkAnalytics` 181. The order-805 check ([record 854](../docs/agent-runs/phase-05/phase-5a/854-full-check-805-2.md)) had 2,759 in each core variant.
  - Nothing is wired: no evaluated label, job or configuration changed. The evaluated configuration is unchanged.
  - Real batches exercise none of the new namespaces or features. D07 §1.1 lists the fields absent from the acquired data and why ([record 827](../docs/agent-runs/phase-05/phase-5a/827-dataset-field-presence-report.md)).
- **Stub coverage.** The stub gives zero adjudication coverage, so these LLM controls have never met a live model.
- **L3 content scan residuals.** The path-class counts at the freeze tree are:

  | prompts | policy | fixtures | testResources | other |
  |---|---|---|---|---|
  | 0 | 0 | 0 | 43 | 887 |

  The human accepted the historical source-record and documentation-only matches outside the prohibited classes. Review confirmed no label-bearing, tuning or prohibited-fixture use ([record 757](../docs/agent-runs/phase-05/phase-5a/757-e1-authorization-and-listing.md); [record 760](../docs/agent-runs/phase-05/phase-5a/760-code-reviewer-e1pre-report.md)). L3 cannot rule out influence on a person's choices.

  Residual N-5 is closed: the `pool/` directory of the orchestrator's selection and scan tools is now ignored by an anchored `.gitignore` rule ([record 882](../docs/agent-runs/phase-05/phase-5a/882-build-pool-ignore-report.md)).

### 8.6 The b2 manifest conversion and its verification

- **Finding B-1.** The issued b2 manifest had 3 top-level members (`toolSha256`, `membershipSha256`, `keyMembershipSha256`) outside the frozen reader's accepted set, so the evaluator would have refused before reading labels.
  - Root cause: the reader's member list in order 606 item 5 omitted them.
  - The first authorization was not used.
- **Remedy.** b2 was transcribed into the evaluator's own form (`2787c76d…`) from the issued manifest (`712016ba…`) by a reviewed tool (`1aba7d2b…`). The evaluator, freeze and decisions were unchanged.
- **Verification.**
  - membership and key-line digests equal to the pins;
  - K recomputed for all 176;
  - (leftId, rightId) equal to the decisions, **176 of 176**;
  - provenance sources equal, **176 of 176** (b2) and **24 of 24** (4e).
- **Rulings.**
  - The ER consult ruled ACCEPT with conditions C1 to C4. C1 to C3 are met. C4 keeps the own form for this freeze only, and puts the reader fix under a new freeze manifest. The successor revision r8 now has that fix: its reader accepts and verifies the 17-member shape and refuses the old 14-member shape ([record 775](../docs/agent-runs/phase-05/phase-5a/775-er-r8-evaluator-report.md)). No freeze manifest pins r8.
  - code-reviewer: APPROVE.
  - Sources: [record 761](../docs/agent-runs/phase-05/phase-5a/761-b1-remedy-b2-ownform-and-authorization-r2.md), [record 764](../docs/agent-runs/phase-05/phase-5a/764-er-consult-b2-ownform-ruling.md), [record 765](../docs/agent-runs/phase-05/phase-5a/765-code-reviewer-b1fix-recheck-report.md).

### 8.7 Freeze and leakage controls

- **Freeze manifest.** [`er-evaluation-freeze-v1`](../modules/entity-resolution/evaluation/freeze/er-evaluation-freeze-v1.json) (`2ccedbb5…`) was committed in `d672e2e`, the child of code commit `32b660f`.
- **The four leakage guards:**

  | Guard | Checks | Result | Source |
  |---|---|---|---|
  | L1 | no label input path | 16 tests OK, 0 violations. The later A-1 test gap is closed ([record 774](../docs/agent-runs/phase-05/phase-5a/774-test-engineer-a1-report.md): L1 file 34 tests OK) | [record 748](../docs/agent-runs/phase-05/phase-5a/748-guards-l1-l2-and-evaluator-jar.md) |
  | L2 | order of events | 72 black-box tests OK | record 748 |
  | L3 | no reserved pair in tracked text | PASS | [record 747](../docs/agent-runs/phase-05/phase-5a/747-sd14-selection-and-l3-runs.md), [record 753](../docs/agent-runs/phase-05/phase-5a/753-freeze-commit-check-freeze-e2-gate.md) |
  | L4 | frozen bytes | `FREEZE_VALID` | record 753 |

- **E2 reading (b).** The evaluation ran in a detached worktree at `32b660f`, with clean trees and a byte-identical freeze copy.
- **Held-out labeling.** `heldOutResultFreezeSha256` is null and `labelsSeenDuringTuning` is false. There was one attempt, COMPLETED and published. Only the frozen evaluator opened the return files.

### 8.8 Reproducibility

- **Pinned inputs.**
  - Freeze `2ccedbb59625e4fc593f74a651ead8c76520a0ba8659a0abcff8a827d24c2fad`.
  - Code commit `32b660f38778eeee5d4fcd7b6451cae38a1f0eb9`.
  - Evaluator jar `72ed56384729bcce2e060f8ac001165fdec6cbaf3f75a3cdda3cd77d56c124dd`, built offline by `entityResolution/assembly` at `32b660f`.
- **Recorded evaluation command** (record 766):

  `java -jar <jar 72ed5638…> evaluate --authorization <r2 16d698d2…> --freeze <freeze copy 2ccedbb5…> --repo-root <detached 32b660f worktree> --report-dir /home/namkhanh/ScholarChain/docs/phase-05-evaluation-2ccedbb5`

  It is not replayable as a held-out run, because it reads the labels and the report location now exists.
- **The frozen evaluation stays reproducible.** The frozen jar copy re-hashes to `72ed5638…`, and the freeze, the accepted policies and the published report are unchanged. Reproduction uses the detached C4 worktree of `32b660f`, the jar copy and freeze `2ccedbb5…` (records 775 and 787; D07 §12.2). The six policy files and the published report re-hash to their recorded values (D07 §13).
- **Label-free replays, with matching results** (listed in D07 §13):
  - the report and freeze hashes;
  - `python3 -I -B docs/agent-runs/phase-05/phase-5a/766-recompute_e1.py docs/phase-05-evaluation-2ccedbb5/er-evaluation-report.json`;
  - the independent metrics suite over the published `.md`.
- **Publication provenance.** The publication candidate is a sanitized local branch, `publication/phase5-sanitized` at `07c494e`. Its history differs from the original local history only in the venue-year sampling-policy file, where five held-out references are replaced by keyed digests and the substitution is attested ([record 896](../docs/agent-runs/phase-05/phase-5a/896-dataset-redaction-report.md); [record 901](../docs/agent-runs/phase-05/phase-5a/901-dataset-consumer-update-report.md)). The original commit IDs cited above and in the evidence, such as the freeze's C4 pin `32b660f` and the freeze commit `d672e2e`, are reproducible from the sanitized branch with the tool and commit map in [docs/agent-runs/phase-05/phase-5a/sanitization/](../docs/agent-runs/phase-05/phase-5a/sanitization/README.md). Its README lists the limitations, and D07 §13.1 gives the replay. The original history and the C4 worktree are kept locally. Open item for the human: the keyed redaction removes the explicit pool-01 list but does not conceal pool-01 membership, because the values are already public without the label, the tracked derivation rule and samples re-derive the pairs, and the published original SHA-256 or blob ID confirms a reconstruction, so whether to publish on that basis is undecided ([record 909](../docs/agent-runs/phase-05/phase-5a/909-orchestrator-decisions-876.md), finding 2; D07 §13.1).

### 8.9 Work delivered under human order 768

This work is outside the frozen evaluation and changes none of the results above. Details and evidence are in D07 §12.

| Item | Delivered state | Not done or open | Sources |
|---|---|---|---|
| R-B11 export layout | Implemented locally. The entry point `LocalDecisionExportRunner` exported both real J10 runs to `match-decisions/policy=match-scoring-v1/run_id=<run>/`: b2 2,347 records and 4e 24, with outcomes equal to record 735 (b2 392/1,353/582/20; 4e 19/0/4/1). Every part is byte-identical to its source, and a replay is byte-identical, so the export is deterministic. Review: APPROVE. Fixes for review findings F1 to F4 are delivered (order 786): after a failed move the target is re-checked (REFUSED `EXPORT_TARGET_EXISTS` if anything is there, else FAILED `EXPORT_PUBLISH_FAILED`); real-path overlap and symbolic links are refused with `UNSAFE_RUN_PATH`; every listed REFUSED and FAILED code has a test (`DecisionExportSpec` 32 tests); the JOBS.md wording is corrected. `hadoop/test`: 2,375 passed, 0 failed. A re-export into a new root is byte-identical to the first (`diff -r`). The code-reviewer re-check of the fixes (order 794): APPROVE. | Re-check INFO findings, neither blocking: N1, the untested-branch wording overstates coverage slightly (a few more branches are unreachable without a race or an invalid Dc); N2, a host whose checkout path contains a symbolic link is refused, which fails closed. Documented residuals: an empty directory that appears before the rename is still replaced; the re-check can race; a link or bind mount created after the checks is not detected. **The S3 copy was not implemented**: it is storage-engineer's Phase 7 work under separate authorization. Before then, the Hadoop-local completion contract must move into `modules/core` (review F5). | [record 781](../docs/agent-runs/phase-05/phase-5a/781-hadoop-rb11-export-report.md), [record 785](../docs/agent-runs/phase-05/phase-5a/785-code-reviewer-rb11-report.md), [record 792](../docs/agent-runs/phase-05/phase-5a/792-hadoop-rb11-followup-report.md), [record 795](../docs/agent-runs/phase-05/phase-5a/795-code-reviewer-rb11-recheck-report.md) |
| Successor evaluator r8 | A development revision marked `er-evaluation-tool-r8`. Its reader accepts and verifies the 17-member issued manifest and refuses the 14-member shape. The EV §6 guard and `G_S` ablations are implemented through a new core API, with a Frozen self-check and a label-free decisions-only count. An evaluate authorization that records no earlier held-out result (`heldOutResultFreezeSha256` null) for the b2 or 4e sets is refused with `HELD_OUT_RESULT_ALREADY_PUBLISHED` before any return file is opened. `entityResolution/test`: 160 passed, 0 failed. Code review: APPROVE. The L2 suite against the r8 jar `ad388139…6b13`: 132 tests OK. | Results exist on synthetic inputs only. **No ablation number exists for the 200 pairs.** A numeric supplement would read the evaluation labels, so it would be post-hoc and not held-out, under a new freeze manifest and a separate human authorization. Review finding F3-1 (LOW): nothing checks that a freeze's source lists are complete, so any future r8 freeze must pin `Ablation.scala` and `MatchScoringVariants.scala`. | [record 775](../docs/agent-runs/phase-05/phase-5a/775-er-r8-evaluator-report.md), [record 782](../docs/agent-runs/phase-05/phase-5a/782-domain-ablation-api-md3-report.md), [record 787](../docs/agent-runs/phase-05/phase-5a/787-er-consult-and-part-b-report.md), [record 790](../docs/agent-runs/phase-05/phase-5a/790-code-reviewer-batch3-report.md), [record 791](../docs/agent-runs/phase-05/phase-5a/791-documentation-followup-and-p1-2-run.md) |
| `decidedAt` (R-B10) | DRAFT contract `match-decision-v3`, now spec D4 (SHA-256 `dba7c280…0cbf`; D2 was `8f32c6f8…31ae`): v2's 24 members plus a declared per-run `decidedAt`, outside every ID and digest. Its codec is implemented additively in `modules/core` for both build variants and passed the ER consult. Code review: APPROVE for the codec and spec D2, and for D3 and D4. Human order record 876 item 3 adopted O-1 to O-4: run-level time for Phase 5; a successor scoring label for any v3 adoption; the successor chronology check required; the published report scoped to v1. | **Not adopted**: no run writes it, and J10, J11 and the evaluator are unchanged. R-B10 is recorded as Partial, with the run-level time reading. | [record 776](../docs/agent-runs/phase-05/phase-5a/776-er-decidedat-ruling-report.md), record 782, record 787, record 790, [record 883](../docs/agent-runs/phase-05/phase-5a/883-er-specs-d6-and-decisions-report.md), [record 888](../docs/agent-runs/phase-05/phase-5a/888-er-cf3-d7-report.md), [record 890](../docs/agent-runs/phase-05/phase-5a/890-code-reviewer-cf3-d7-report.md), [spec](../modules/entity-resolution/policy/match-decision-v3-decided-at.md) §9 |
| A-1 test gap | Closed by a new L1 test with three cases. A mutant that drops the reporting branch fails it. `tests/evaluation`: 132 tests OK. | None. | [record 774](../docs/agent-runs/phase-05/phase-5a/774-test-engineer-a1-report.md) |

### 8.10 Later prospective split and exposure correction

This subsection was Section 6 of the earlier report.

Nam Khanh Nguyen personally attests to reviewing all 200 pairs. The original immutable report evaluated all 200 and published 80 SAME, 78 DIFFERENT and 42 UNCERTAIN. Its WORK and MENTION results have distinct targets and denominators. The existing historical Section 8 must remain unchanged, including its evaluation scope and separately labeled post-hoc sensitivity. No historical result is converted into a score for the final release.

A later prospective split and separate verifier each ran once and exited 0. They established 200 unique parent pairs, verified parent hashes, no intersection and full union:

| Label | Parent | Calibration | Held-out membership |
|---|---:|---:|---:|
| SAME | 80 | 48 | 32 |
| DIFFERENT | 78 | 47 | 31 |
| UNCERTAIN | 42 | 25 | 17 |
| Total | 200 | 120 | 80 |

The aggregate receipt is `outputs/P5-ER-120-80-001-execution.json`, SHA-256 `70619e9d15e4080fae6fbfb18b992a21f9e5f522024d266ae8c4335d4605b4ea`. This closes split custody and pair-disjointness; it is not a new evaluation. All 200 had already been evaluated. The owner's attestation of independence is separate from technical proof of an unexposed holdout, and earlier uncertainty about all-agent access is not erased. The 80 SAME parent count is a label category, not the held-out membership.

**New release-bound held-out precision, recall, F1 and confusion cells: PENDING; no scoring result is supplied here.** The 80 include 63 determinate and 17 UNCERTAIN labels. All 80 must be accounted for transparently; binary-score denominators, abstentions and uncertainty must follow the frozen EV-specific protocol, with WORK and MENTION reported separately. Do not discard uncertainty silently or describe the prospective membership as an unexposed holdout. Protocol pin: `0f56839fb0fd6485bac5793ca8524ceef9886e4ef64e509394e0a4fa0df79250`. P16's administrative handoff supplies reporting scope, not authorization or evidence of a new score.

### 8.11 Job completion scope

This paragraph was part of Section 3 of the earlier report.

Entity resolution distinguishes candidate generation, match decisions and researcher resolution. J10 `MatchDecisionJob` and J11 `ResearcherResolutionJob` completions carry their own job, schema and policy scope. Byte correspondence and part-list checks establish integrity of the checked artifacts, not match accuracy. Historical b2/4e evidence must not be relabeled as results from a later selected execution.

## 9. Spark coauthorship graph, collaboration metrics, paths, communities, bridge analysis and temporal analytics

Spark's `scholarchain.spark.collab.CollabGraphJob` builds collaboration analytics, and `CollabEdgeEvidenceVerifier` checks graph evidence through R4. Run and window identities remain explicit. Community, path and paper summaries have distinct producer receipts; acceptance of one summary family or a single localized unit does not establish the others or their physical AWS delivery.

For the later local Ohio smoke, P6 record 403 binds J09 and full J11 to the same J01 lineage. Records 400/401 supply 167/167 local file checks; one Graph completed and one R4 passed with 14/14 edges and zero orphan evidence keys. This is the ten-record Ohio local result, not the older 4e2 run and not an EMR result.

**Local scale runs (2026-11-23 and 2026-11-24, not AWS).** The two saved runs in the Section 1 status table (10K: `run-3f792ed9baddeb453a3155574d1a084f`, 82 s; 50K: `run-6f7c3acb6bc38ae43394b76ff150c378`, 127 s) executed `CollabGraphJob` with Spark `local[4]`, pinned to four cores with `-Xmx8g`, on one machine. They are single-machine runs. They do not demonstrate distributed execution, and the course requirement for EMR Spark is unmet. Evidence class is `REAL_SAMPLE_DERIVED`, integration level `LOCAL_REAL_INPUT_G4_DRAFT`, gates G1 to G6 open. Verifier commands and results are in `/home/namkhanh/work/local-scale/VERIFY-REPORT.md` (SHA-256 `2cbf0b436a832cf77dea76dc8d219b25530abbcb859ae866833f27290500776c`, outside the repository). Only 55 of 16,801 (10K) and 435 of 121,948 (50K) mentions were accepted by entity resolution, so the graphs hold 21 and 171 edges. This is the main reason the output is not a representative collaboration network. Community detection, bridge scores and k-core are named in the course; their presence in the 18 verified tables was not checked here (Section 2). Temporal analytics at yearly or multi-year windows: not verified here. The Spark module in the submission tree holds 17 main Scala files, merged from `phase-06-integration-local`.

## 10. Storage architecture

Roles by design: Neptune holds graph topology and bounded path retrieval, DynamoDB holds operational state, locks and audit records, ordinary S3 holds raw, curated and generated-context objects, and S3 Vectors holds embeddings with compact metadata. These are design intentions from the course and the architecture document ([docs/architecture.md](../docs/architecture.md)); the choice of each store follows from its access pattern (graph traversal, conditional writes, durable objects, similarity search), not from a product catalog.

Source state: `modules/storage` in the submission tree holds 47 main Scala files (counted, not compiled or run by this edit) covering S3, DynamoDB, Neptune bulk-load, S3 Vectors, embedding and replay packages, merged from `phase-07-storage-local` and `phase-08-embedding-local`. The later uncommitted `storageAws` work is **not included**. **Nothing was loaded into Neptune, DynamoDB or S3 Vectors on real AWS**; the only real AWS evidence is foundation provisioning and S3 staging (Section 14).

**Optional AWS Emulator exploration (2026-11-23 and 2026-11-24, local, not AWS).** An AWS Emulator 1.0.596 instance bound to 127.0.0.1 with `--auth off` (so SigV4 signing was not tested) exercised the storage adapters of `phase-07-storage-local` (commit `5a410da`, worktree with uncommitted edits) in a copy of the modules. Reported results (`EMULATOR-REPORT.md`, SHA-256 `dacd5f3b3348e054dade3cc6032273150d692d3b2608a86a7ba1797618b2e5e2`): E1 a boto3 smoke over 33 calls across 13 services, 32 of 33 as expected, with `bedrock-runtime.InvokeModel` for a Titan embedding model returning ModelErrorException; E2 DynamoDB conditional-write locks 10/10, tested from Python and not through the Scala `LoadLocks` class because no Scala DynamoDB adapter existed on that branch; E3 to E6 S3 and S3 Vectors adapters, `sbt` output `Tests: succeeded 4, failed 0`, including publication of two real run files through `ImmutableObjectWriter` with matching SHA-256 read-back. Documented emulator limits: IAM and resource policies are not evaluated, state is in memory, fidelity varies per service. Neptune bulk load and queries, EMR jobs, embeddings, performance and cost were **not** tested. Interpretation: this shows the adapters run against an S3 and S3 Vectors API double; it is not evidence of behavior on real AWS and is an optional bonus, not baseline evidence.

## 11. S3 Vectors and optional OpenSearch design

Design intent: S3 Vectors is the durable semantic tier for researcher profiles, community summaries, abstracts and path summaries, with object keys pointing back to ordinary S3 source text; OpenSearch is an optional hot or hybrid tier and is not implemented as a baseline requirement. `infra/terraform/` defines S3 Vectors index targets and a semantic-context bucket (reviewed locally, provider-backed validate and plan not performed, Section 14). Measured: no real embedding was stored or queried in S3 Vectors on AWS, and the course target of at least 10,000 embedded chunks is unmet. The only S3 Vectors observation is the emulator run in Section 10 (put, get, cosine query order and delete of 3 vectors). Embedding generation was not tested: the emulator's Bedrock call failed, and no real Bedrock embedding call was exercised. **OpenSearch was not implemented or evaluated** in anything retained for this report.

## 12. Runtime collaboration-analysis agents

The serving design uses graph, state, object and vector storage for their respective roles: Neptune, DynamoDB, ordinary S3 and S3 Vectors. Retrieval must preserve the selected graph, index fingerprint, window and authority binding through answer construction and release. A hash of canonical answer bytes is distinct from a hash of the entire HTTP response. The intended API combines graph/vector evidence with synthesis and withholds unsupported answers. Real serving, ingestion/retrieval and component usage must be demonstrated by actual same-request receipts; local fixture success is not substituted for these observations.

Status: the runtime agent and retrieval code (`modules/rag`, prompts) in the submission tree holds 31 main Scala files (embedding and runtime packages: query planner, retrieval, claim verifier, answer synthesis, and a fixture trace main), and `prompts/runtime/` holds three prompt files (query planner, claim verification, answer synthesis; counted, not run by this edit). Merged from `phase-08-embedding-local` and `phase-09-rag-local`; uncommitted later items are not included. The only runtime evidence is synthetic: service tests with fixtures and the local replay query on synthetic data. No real graph-plus-vector workflow, no real LLM claim verification and no unsupported-claim probe were observed on AWS.

## 13. Microservice architecture and API

P10 receipt wiring on P9 m1 r1 separately passed 378/378 synthetic service tests across 45 suites, including C1 for 14 cases. Its current record includes Section 8 local owner acceptance. Degree C1d's earlier 17 focused and 315 service tests remain a separate composition. Test counts across phases and revisions overlap and are not summed as unique project-wide coverage.

The intended contract is `POST /v1/query` with `GET /v1/evidence/{evidenceId}`, `GET /v1/explain/{queryId}`, `GET /v1/graph/nodes/{nodeId}/neighbors` and `GET /v1/jobs/{jobId}` (course README, "REST API contract"). `modules/services` in the submission tree holds 22 main Scala files (query, evidence, graph, common and lifecycle packages, merged from `phase-10-services-local`); whether its routes match this contract exactly was not checked by this edit. **No service ran on AWS**, no API reference document exists, and whether at least three independently deployable services exist was not verified here. No request or response example is shown because none was captured from a real run.

## 14. Terraform architecture

Two roots: [infra/terraform](../infra/terraform/README.md) (S3 Vectors indexes, a semantic-context bucket, role policies) and [infra/emr-b2](../infra/emr-b2/README.md) (the EMR B2 root, authored as JSON HCL). Replayed 2026-11-24 from the repository root with Terraform v1.11.1, offline: `terraform fmt -check -recursive infra/terraform` and `terraform fmt -check -recursive infra/emr-b2` both exited 0. Provider-backed `init`, `validate` and `plan` for `infra/terraform` were not performed, per its README, and no plan output or security-scan output is in the repository. Offline static checks are in `infra/terraform/checks/static_checks.py` with the review in `infra/terraform/STATIC-REVIEW.md`. No Neptune, DynamoDB or ECS definitions were seen in these roots, so the course's "complete IaC" is not met by what is retained here. Infrastructure changes are applied only by a human-verified operator step; agents are blocked from applying.

The real AWS foundation milestone is separately retained: one apply took 39.147 seconds and the 38 managed resource addresses matched the saved plan. P12 completed targeted S3/IAM/network postchecks, including an empty versioned workload bucket at that postcheck. Later J09 staging verified 36 objects/74,462 bytes and J11 staging verified 12 files/116,879 bytes. Those transfers establish staging, not computation or successful retrieval. O4's later no-compute restoration disposition does not turn foundation or upload evidence into a workload result.

## 15. Build, deployment, experiment and reproduction automation

Build: sbt aliases `fmt`, `check`, `packageJobs` and `dockerLocal` are defined in [build.sbt](../build.sbt) with pins in `project/versions.properties`. **`sbt check` for the submission tree: [SBT CHECK RESULT FOR FINAL TREE TO BE FILLED]; this edit claims no result.** `scripts/` holds the committed phase-13 v5 scripts (`check`, `plan`, `deploy`, `rollback`, `smoke-test`, `run-bounded-pipeline`, `run-experiment`, `archive-evidence`, `package`, `package-binding`, a clean-up script and `lib/`), not replayed by this edit; later uncommitted freezes are not included. `load-tests/` is empty and `experiments/` holds only `ATTEMPT-DRAFT.md`. An experiment-run script (`run-experiment`) exists from `phase13/automation-local`; no experiment results exist. A review of the scripts by an owner and a replay are still required before the course's "source-controlled automation" requirement can be called met.

Reproduction instructions already exist in the candidate README, runbook and agentic-workflow documentation. They specify explicit JDK 17 selection, matching `java`/`javap`, version checks, repository-root commands and external evidence directories. The final release must carry its actual dependencies, configuration and permitted input acquisition; sibling-checkout paths and warm caches are not portable prerequisites. A separate fresh clone following the selected README through setup/build/run/tests/results is still pending in this report. No successful clean-clone execution is asserted.

## 16. Security and threat model

Integrity depends on trusted provenance as well as byte hashes. A digest proves equality to its reference, not that the reference is authorized or semantically correct. Consumers must refuse missing required roles, incompatible bindings, wrong run/window identity and unknown authority. Local tampering and retired-handle tests provide bounded evidence; fixed-clock, in-process tests do not establish real elapsed-time behavior, durable restart or distributed recovery.

Threat documents: [docs/threat-model.md](../docs/threat-model.md), [docs/phase-05-threat-model.md](../docs/phase-05-threat-model.md) and Section 8.5 (poisoned records and fabricated identifiers, with residuals R1 to R4). Controls retained as source: dangerous-command guard, secret-read denial, apply and destroy denial, and a test-stop hook ([docs/agents.md](../docs/agents.md)). Secrets are meant to come only from AWS Secrets Manager or approved placeholders; `.gitignore` carries Terraform state entries, and a file-name check on 2026-11-24 (`git ls-files` matched against Terraform state and private-key file names) found no tracked file with those names (this is not a content scan, and no secret-content scan was run for this edit). Runtime retrieved text is treated as data, not instructions, per the project rule in [CLAUDE.md](../CLAUDE.md); whether prompt-injection tests exist and pass was not verified for this report. Least-privilege IAM and encryption for the deployed stack were not demonstrated, because the full stack was never deployed.

## 17. Elasticity experiments

**Update 2026-11-28 (supersedes the PENDING cells below where they differ).** Small real Ohio runs completed on 2026-11-27 and 28 (runs 10, 11, 21 and 23); run 23 ran all seven Hadoop stages as 16 YARN applications on one EMR node, with DynamoDB, S3 Vectors, Voyage embeddings and a Neptune Analytics graph (counts checked, then removed) and a REST demo; evidence PROVEN (`docs/agent-runs/phase-14/ohio-e2e-20261127/`, `docs/evidence/`). The Spark graph and R4 ran on EMR for the 10K and 50K inputs (R4 21/21 and 171/171 edges). Step durations are in [experiments/RESULTS-ohio-single-node.md](../experiments/RESULTS-ohio-single-node.md). Hadoop at 50K ran locally. The 10K Hadoop stages ran on the EMR node in run 28 (2026-11-28, `PIPELINE OK`, LocalJobRunner not YARN, stages 44, 123, 34 and 70 s; `docs/evidence/run28-c10k-hadoop-on-emr/`); run 26 of the same step failed at a driver argument check and is kept as a failure. Full small run 25 (all seven stages, YARN J01) and the 50K Spark and R4 run 27 also ended `PIPELINE OK` on 2026-11-28 (`docs/evidence/run27-c50k-spark-r4-on-emr/`). Silent videos rebuilt from each run's own log exist for runs 25, 28 and 27; the owner records the voice, and links stay PENDING in `docs/demo-script.md` until the merged files are verified. Everything below about elasticity stays true: one fixed node, no scale-out, no scale-in, no failure injection.

**Update 2026-11-29.** Two more full runs on AWS Ohio through `scripts/ohio-e2e.py`. Run 29 (`ohio-demo-20261127-29`, about 10K): the 10K Hadoop stages on the EMR node (LocalJobRunner, not YARN), Spark graph and R4, 138 DynamoDB items, S3 Vectors, Voyage (53 texts, 15,122 tokens), a Neptune Analytics graph (queried, then removed) and the REST demo; `PIPELINE OK` at 01:07 UTC, after five attempts of one run id (login lost during the EMR stage, Voyage HTTP 429, two REST attempts that answered NO_WINDOW_DATA, one stop at preflight); the causes and repairs are in `docs/incidents/ohio-run-failures-2026-11.md`, evidence in `docs/evidence/run29-c10k-full-ohio/`. Run 30 (`ohio-demo-20261127-30`, about 50K): Spark and R4 on EMR, 1,121 DynamoDB items, 371 texts embedded (105,366 tokens), Neptune Analytics, REST; `PIPELINE OK` at 02:29 UTC on the first pass (`docs/evidence/run30-c50k-full-ohio/`). Limits that stay: one EMR node (no scale-out or scale-in, no CloudWatch elasticity evidence); Hadoop at 50K ran locally earlier, not in run 30; at 10K and 50K Spark reads the pinned Hadoop outputs produced locally on 2026-11-22, not the output of the same run's Hadoop step (the J09 export was verified byte for byte against the retained Phase 4 output; the J11 rerun on EMR matched 7 of 12 files, see `docs/evidence/hadoop-10k-j09-j11-input-check-20261129.md`); the REST similar-researchers step uses deterministic fixture vectors, not the Voyage embeddings. Estimated costs are the driver's own figures (0.25 and 0.22 USD), not bills.

**Update 2026-11-29 (chain mode, run 32).** A default-off switch (`scale_chain_spark_from_hadoop`, `scripts/emr-hadoop-scale.sh --with-export`, `scripts/emr-demo-evidence.sh --scale-chain`, `scripts/ohio-e2e.py --scale-chain`) lets the 10K Spark steps read the Hadoop output of the same run. Run 32 (`ohio-demo-20261127-32`, EMR only): j03-j04, j05-j06, j10, j11 and the J09 export ran as plain JVMs on the EMR node (LocalJobRunner, not YARN), the export (520 files) and the J11 resolution run were uploaded, and the localize step, Spark graph (COMPLETE) and R4 (PASS) read them; the evidence script reported PROVEN with 24 of 24 checks, and the 520 export files equal a local rehearsal of the same script file by file (`docs/evidence/run32-c10k-chain-ohio/`). Run 31 of the same mode failed before any stage because we had not uploaded the new script object (403 HeadObject); the driver destroyed the cluster. The J11 run uploaded by runs 32 and 33 was compared with the pinned one field by field: 7 files byte-identical (the data tables), 5 differing only in upstream completion digests, run directories, configuration path and hash, times, job id, peak work directory size and tree statement (`docs/evidence/hadoop-10k-j09-j11-input-check-20261129.md`, addendum). Not shown: YARN for run 32's stages (see run 33 next). **Run 33** (`ohio-demo-20261127-33`, EMR only) repeated the chain with the default-off `--yarn` variant (`scale/build_scale_yarn_variant.py`, `scripts/emr-hadoop-scale.sh --yarn`, Terraform `scale_hadoop_yarn`): the five stages ran their MapReduce jobs as YARN applications on the single EMR primary node (117, 326, 61, 95 and 61 s); the cluster's own application list shows 12 MapReduce applications created after the script's baseline, all FINISHED and SUCCEEDED; Spark graph COMPLETE, R4 PASS; evidence script `--scale-chain --scale-yarn` PROVEN with 28 of 28 checks; the 520 export files equal a local rehearsal file by file (`docs/evidence/run33-c10k-yarn-ohio/`). The YARN jar is a variant (the pinned scale sources with the modules/ JobSupport that has the YARN switch, plus a fat jar), not the pinned `scholarchain-scale.jar`. Still one node (no multi-node YARN, no scale-out or scale-in), EMR only.

**Update 2026-11-29 (full 10K pipeline, run 34).** One driver command (`--scale-label c10k --scale-hadoop --scale-chain --scale-yarn`, owner-typed with the three plan-checksum approvals) ran every stage on the 10K input: the Hadoop stages as 12 YARN MapReduce applications (all SUCCEEDED) with Spark and R4 reading that output, then the DynamoDB and S3 Vectors store (138 items), Voyage embedding (3 results), the Neptune Analytics graph (queried, then destroyed) and the REST demo: `PIPELINE OK`, evidence `PROVEN` with 28 of 28 checks (`docs/evidence/run34-c10k-full-chain-yarn-ohio/`; estimated cost about 0.36 USD, not a bill). Limits: one EMR node, no scale-out or scale-in, 10K only, Hadoop 50K not run on EMR, the REST similar-researchers answer uses fixture vectors, and the limits text printed in that run's stored report ("no Hadoop job", "no job ran on YARN") was out of date for this mode; the driver text is corrected and the stored report is kept as produced. The store and embed indexes of run 34 stay until the owner tears them down.

**Update 2026-11-29 (full 50K pipeline, run 37).** One driver command (`--scale-label c50k --scale-hadoop --scale-chain`, owner-typed with the three plan-checksum approvals) ran every stage on the 50K input: the Hadoop stages (j03-j04, j05-j06, j10, j11 and the J09 export) on the EMR node as local-runner jobs, about 26.5 minutes, then Spark and R4 reading that Hadoop output of the same run, then the DynamoDB and S3 Vectors store (1121 items), Voyage embedding (3 results), the Neptune Analytics graph (queried, then destroyed) and the REST demo: `PIPELINE OK`, evidence `PROVEN` with 24 of 24 checks (`docs/evidence/run37-c50k-full-chain-ohio/`; estimated cost about 0.56 USD, not a bill). This is the first run in which Hadoop 50K ran on EMR; it supersedes the earlier statements that the 50K Hadoop stages ran only locally (run 30 used pinned inputs). Limits: one EMR node, no job on YARN in this run, no scale-out or scale-in, 50K only, the REST similar-researchers answer uses fixture vectors, and the byte equality of the EMR Hadoop outputs against the Phase 4 and 5 runs was not re-compared in this repository. A first attempt (run 36) failed at cluster creation (BOOTSTRAP_FAILURE, a placeholder bucket name in the plan), was cleaned up by the driver, and was repeated as run 37. The store and embed indexes of run 37 stay until the owner tears them down.

Update 2026-11-29 (full 50K pipeline with YARN, run 39): the same seven-stage 50K pipeline ran again with the five Hadoop stages as YARN MapReduce applications on the one EMR node (`--scale-yarn`). All stages OK, `PIPELINE OK`, EMR evidence PROVEN with 28 of 28 checks, 12 of 12 YARN applications succeeded; the Hadoop step took about 39 minutes 24 seconds against about 26 minutes 34 seconds without YARN in run 37. Of 660 output paths common to runs 37 and 39, 645 are byte-identical and the 15 that differ carry run ids, times or the upstream field. Limits as for run 37: one node, 50K input, no elasticity measurement, estimated cost about 0.71 USD (not a bill). Evidence: `docs/evidence/run39-c50k-full-chain-yarn-ohio/`.



Professor Grechanik's personal November 19 accommodation requires a small real integrated AWS pipeline first, followed by complete runs at approximately 10,000 and 50,000 real DBLP works with the required AWS components used at both scales. Actual vector count must be reported independently of work count: target up to 10,000 meaningful real vectors, with any shortfall explained by data characteristics or documented resource constraints. Representative ingestion and retrieval remain required. Bounded elasticity remains required; two fixed resource configurations alone do not demonstrate automatic elasticity. A configuration comparison must hold input and processing logic fixed.

| Final demonstration | Actual integrated AWS result | Measurements and evidence to insert from that same run |
|---|---|---|
| Small real Ohio | PENDING; no completed AWS HTTP demo | Exact release/run/input identities; actual processed counts; Graph/R4 outcomes; actual ingestion and same-request response; start/end UTC and elapsed time; utilization and allocation; gross cost; video path/duration/hash; teardown observations |
| Approximately 10K real works | PENDING; source readiness is not a result | Same fields, actual work/vector counts, resource configuration and limitations; no reuse of small-run footage or receipts |
| Approximately 50K real works | PENDING; source readiness is not a result | Same fields and a supported comparison with 10K; no extrapolated timings, quality or cost |

Existing local baselines remain useful when clearly labeled: P4's reported 10K J09 took 26.017 seconds with child maximum RSS 812,724 KiB; 50K J09 took 89.060 seconds with child maximum RSS 2,000,424 KiB. These are local J09 observations, not whole-pipeline AWS elapsed time or cloud memory utilization. The producer-reported b31 local[2] measurement has 343 jobs, 1,006 completed stages, 2,734 tasks, shuffle write 11,724,198 bytes and read 11,783,766 bytes. It is not evidence for b22/4e2 or EMR scalability.

**No elasticity result exists.** No scale-out or scale-in event, CloudWatch dashboard or comparison of configurations has been measured, so the course's baseline requirement of at least one measured scale-out and scale-in event is unmet. The local 10K and 50K Spark graph runs (Section 9, 82 s and 127 s with different input sizes on one fixed configuration) are not an elasticity experiment and must not be read as scaling behavior.

For actual runtime measurements, task CPU seconds, peak task execution memory in bytes and allocation core-seconds must be attributed to the same application/attempt. Task execution memory is not host RSS; before/final snapshots are not continuous utilization measurements. Missing measurements remain unavailable rather than zero. The $25 cap covers gross AWS usage before credits plus external API charges. Reservations and source-operation ceilings are not bills. Safe failure/recovery, scale-out/scale-in and final cleanup require their own observed receipts; no new result is asserted here.

## 18. Retrieval and answer evaluation

**Update 2026-11-28.** A 30-question benchmark of the Ohio demo gateway (a rule-based service with no language model) now exists with raw results, run offline on the 73 items run 23 stored: 30 of 30 matched values computed independently from those items, and two negative controls (a removed adjacency item, a changed weight) were detected ([experiments/benchmark/README.md](../experiments/benchmark/README.md)). This checks fidelity of the gateway to its stored data. It is not a retrieval-quality or groundedness evaluation of the `modules/rag` runtime and not a measurement against a real model; those remain not done.

Retrieval quality, official benchmark outcomes, system performance and integrity checks are separate evaluation dimensions. Historical candidate-decision correspondence, synthetic fixtures, test counts and grading-agent CSVs do not establish precision/recall or real end-to-end quality. V1 assessed isolated no-history G; V2/V3 assessed r2, with Spark skipped at its detected Phase 5. Their authentic verdicts remain unchanged by this narrative.

**No retrieval or answer evaluation was performed on a real system.** The course asks for at least 30 benchmark questions and groundedness measurements; none are retained with raw results. The entity-resolution evaluation in Section 8 is the only quantitative evaluation with a published report. The local replay query runs on synthetic fixture data and is a functional demonstration of the local service only.

## 19. Agentic factory evaluation

Observed facts only. The agent-system validator reports 18 agents with 0 findings (replayed 2026-11-24), and the guard fixture replay passed 2,433 runs of 662 rows with 0 failures (2026-11-24). The code-reviewer role recorded REQUEST_CHANGES and APPROVE verdicts in retained records (for example Phase 01 and Phase 05, Section 8). **No systematic evaluation of the factory exists:** no measured rate of rejected-then-repaired changes, no comparison against unassisted work, no count of manual edits, and no replay of a phase from a fresh clone against archived evidence. The proposed bounded reproduction exercise in [docs/reproducing-agentic-workflow.md](../docs/reproducing-agentic-workflow.md) has not been executed.

## 20. Cost analysis

**Update 2026-11-29.** The driver's own estimates for the two 50K full-pipeline runs are about 0.56 USD for run 37 and about 0.71 USD for run 39 (EMR hours at the stated rate plus graph hours; estimates, not bills). The Voyage embedding of each run cost an estimated 0.0021 USD at list price (105,130 tokens in run 39). No bill was read; the console remains the only source of actual cost.

**Update 2026-11-28.** Still no bill was read. The driver's own estimate for run 23 was 0.26 USD (EMR hours at the stated rate plus graph hours; an estimate, not a bill), and the small Voyage embedding call cost an estimated 0.0001 USD at list price. The owner's AWS console is the only source of the real figure.

**No actual bill exists.** The owner's cap is $25 gross AWS usage plus external API charges; reservations (including further owner reservations for the O9 and O10 attempts; cumulative booked ceilings 38.10 USD of 60 gross / 48 stop) and source-operation ceilings are caps, not costs. The operator closeout for O6 records `actualBillUSD: null`. Details and limits: [docs/cost-and-limits.md](../docs/cost-and-limits.md) and [docs/attempt-history.md](../docs/attempt-history.md). The local and emulator runs incurred no AWS charge by construction (no AWS service was called). No cost per query, per work or per run can be computed from retained evidence.

## 21. Failures and incident analysis

**Update 2026-11-28.** The failures of the Ohio runs (stage failures, a permission block on NAT creation, a wrong-bucket upload, a YARN configuration problem, test timing) are written up with cause, evidence and fix in [docs/incidents/ohio-run-failures-2026-11.md](../docs/incidents/ohio-run-failures-2026-11.md) (8 incidents, I-1 to I-8). No failure was injected on purpose.

| Event | What happened (measured) | Evidence |
|---|---|---|
| O4 | Ended before compute; restored at state serial 13 | [docs/attempt-history.md](../docs/attempt-history.md) |
| O5 | Credential-coverage window too short; stopped before intent publication; restored at serial 15 | attempt history, Section 1 |
| O6 | Offline admission refused a genuine intent (`PARENT_CHILD_SHARED_PROVIDER_BINDING`); no compute; restoration 0 added, 2 changed, 0 destroyed; bill unknown | Section 1 status block, closeout SHA-256 `104db159...d47d85` |
| O7 | Intent-publication program stopped on recorder-progress freshness before any mutation; restored through a reviewed successor chain | attempt history |
| O9 | Genuine AWS. Intent published, then intent admission failed on a hard-coded provider-request cap of 5 against 24 in the authority; no ARM, no compute | HQ `phase-routing.md` (outside repo) |
| O10 | Genuine AWS, 2026-11-24. Intent admitted, ARM plan APPROVE, first real ARM apply (3 resources); one-shot ack observation ran ~30 s before the first invocation REPORT was queryable, so it failed; no NAT or cluster. ARM schedule and alarm later retired; IAM role policy remained (RETIRE window closed); spend ~0 | HQ `phase-routing.md`, `O11-B9-STATUS.md` (outside repo) |
| O11 | Genuine AWS, 2026-11-24. Preclock plan and apply ADMITTED (removed the O10 residual IAM role policy), intent published and admitted; the watchdog-arm plan was refused by the parent-projection 'inline inventory/order' check. Nothing costly created; O12 in preparation | HQ `phase-routing.md` (outside repo) |
| O8 | Watchdog-arm apply failed on a missing `parentProjectionSha256` field in an orchestrator-authored review JSON; create cutoff missed; no compute; cleanup in progress when written, no restoration result claimed | attempt history |
| Local scale rerun | Live rerun of the 10K job produced a different run ID and manifest hash than the saved run; cause not investigated | Section 1 status block |
| Emulator | Bedrock embedding call failed in the emulator; a DynamoDB Scala adapter was not written and the guard blocked the command text needed for one (the guard was not worked around) | Section 10 |
| Phase 05 B-1 | Issued b2 manifest had three members outside the frozen reader's accepted set; remedied by a reviewed transcription | Section 8.6 |

**Incident reports:** the course requires at least one safe incident exercise with an incident report (ID, times, detection, impact, trace IDs, timeline, root cause, recovery, integrity assessment, follow-up owner, preventive control). `docs/incidents/` does not exist in this repository and no such exercise was observed. This is missing evidence, and creating one is owned by `incident-responder`.

## 22. Threats to validity

- **Evidence class.** Local, synthetic-fixture, emulator and AWS observations are different kinds of evidence and are not summed. The single real AWS observations are foundation provisioning and S3 staging; no workload ran.
- **Sparse graph.** Only 55 of 16,801 and 435 of 121,948 mentions were accepted, so graph structure, bridge and component statistics from the local scale runs are not representative.
- **Synthetic serving data.** The local REST query uses synthetic fixtures; it supports no claim about real collaboration answers.
- **Entity-resolution evaluation.** Independence of the 200 labels from tuning is an owner attestation and not proof; the held-out report covers one frozen configuration with an always-abstaining stub adjudicator, uncalibrated a-priori thresholds and a narrow population (Sections 8.4 and 8.10). Release-bound scores are pending.
- **Digest semantics.** A matching hash shows equality to a reference, not that the reference is correct or authorized (Section 16).
- **Reproducibility.** Saved-run IDs and manifests were not byte-reproducible on a live rerun; fresh-clone reproduction is unverified.
- **Test counts.** Counts across phases and revisions overlap (Sections 8.5 and 13) and are not summed as unique coverage.
- **Documentation provenance.** README and `docs/**` were drafted by an agent from retained evidence and checked by link, not accepted by an independent reviewer.

## Known limitations / what was and was not run on AWS

- AWS demonstrations meeting every evidence item: **0 of 3** (small Ohio is PARTIAL: run 3 ran Spark graph and R4 on EMR, see `docs/evidence/ohio-emr-demo-run3/`; fresh 10K and 50K are pending). In the scheduler-based attempts an EMR cluster was created in four of them: O24 and O27 (both failed at bootstrap action 1, J11 localizer; O27 root cause: EMR symlinks `/var/tmp` to `/mnt/var/tmp` and the localizer refuses symlinks in the root path) and O30 and O32 (both created inside the stage window; post-create admission did not complete, so no workload was permitted). O33 was stopped by a new organization service control policy that denies creating the watchdog schedule (`AccessDeniedException`, explicit deny; policy text unreadable from the account, cause not verified); no cluster was created in O33. The account was returned to its clean 51-row baseline each time (latest state serial 151). No Hadoop or Spark job ran on EMR in those attempts; Spark (graph and R4) ran on EMR only in run 3 and no Hadoop MapReduce job ran on EMR; all other evidence in this report is local or sample-run evidence. Details and closeout hashes: README section "EMR cluster attempts O28 to O33" (evidence outside this repository).
- Run on genuine AWS (Ohio): the O9 and O10 control-plane stages described in the Status block (S3 intent publication, admission, one ARM apply of a role policy, a scheduler schedule and a CloudWatch alarm). Not run on AWS in that period: Hadoop and Spark jobs on EMR (the EMR cluster itself was created only in O24 and O27 and failed at bootstrap), Neptune, DynamoDB, S3 Vectors, services, elasticity. Later work changed part of this: see the addenda of 2026-11-27 at the end of this report (Spark and Hadoop local-runner steps on EMR in runs 3, 5 and 6; a DynamoDB and S3 Vectors load and query); Neptune, services and elasticity are still not run on AWS.
- Remaining on AWS at the last log entry read (2026-11-24 15:50Z): the IAM role policy `watchdog_attempt`; the retirement window closed. Raw receipts are outside this repository.
- Cost: approximately zero, with no actual bill attached; booked ceilings are caps.
- Pipeline evidence is local and emulator only (local-fallback, local-scale, emulator videos). The emulator run is not AWS evidence.

## 23. Limitations

The Degree contract uses a 15,000 ms budget from admission through queueing, retrieval, finalization and release, with a final deadline check. That budget does not measure pre-admission TCP/dispatcher time or prove caller latency. ReferenceMismatch permits no retry. Metadata collection bounds, response/replay-storage capacity and deployed enforcement need release-specific evidence; partition count or TTL alone is not a memory bound. Secret-pattern findings without an authorized exact disposition remain unresolved; this report exposes none of their matched values.

The principal remaining results are the three real AWS demonstrations, actual scale/elasticity and retrieval measurements, release-bound evaluation where permitted, one selected whole-release identity, and observed fresh-clone reproduction. Source readiness, locally accepted components and reviewed documentation are not substitutes. The final report should disclose unmet requirements and deviations rather than describe them as complete.

Additional limitations: 0 of 3 AWS demonstrations meet every evidence item (small Ohio is PARTIAL via run 3; the scheduler-based EMR clusters were created in O24, O27, O30 and O32 without a completed demonstration; O33 was blocked by an organization service control policy; run 4 of the single-run root, which adds an optional local-mode Hadoop step, was blocked twice at the NAT gateway by an organization service control policy and was resolved by the NAT-less root of runs 5 and 6); Hadoop MapReduce ran on EMR only as the local runner on the primary node in run 6 (not YARN-distributed; Spark ran on EMR in runs 3, 5 and 6); no Neptune data on real AWS (DynamoDB and S3 Vectors hold a small script-loaded sample, see the addendum of 2026-11-27); no OpenSearch; no measured elasticity; phases 6 to 11, 13 and 14 are merged only into the unpushed local `submission-prep` branch, with the uncommitted later work listed in the status block excluded; `sbt check` for the merged tree: [SBT CHECK RESULT FOR FINAL TREE TO BE FILLED]; no tag exists.

## 24. Lessons learned

This section is the author's interpretation of the attempt evidence in Section 21. It is not a measured result.

1. Offline admission checks must be exercised against genuine receipts before a real clock starts. The O6 refusal came from a receiving check whose provider-request cap disagreed with a decision-authorized receipt.
2. Long preparation sequences outlast short-lived credentials. O5 and O6 lost time to credential coverage and expiry, so preparation windows need credential renewal planned in.
3. Hand-authored review artifacts need schema validation. The O8 failure came from a review JSON lacking one field that a later stage required.
4. Failures are cheaper when every successor is reviewed and the original attempt record is kept. The attempt history is complete for O4 to O10 because failures were retained.
5. A local, evidence-checked replay (Sections 1 and 9) gives a verifiable fallback, but it cannot substitute for the AWS demonstration the course requires.

## 25. Reproduction and cleanup instructions

**Update 2026-11-28.** A read-only inventory script, `scripts/ohio-inventory.sh`, lists EMR clusters, NAT gateways, Elastic IPs, DynamoDB tables, S3 Vectors buckets, graphs and ECS or OpenSearch resources; the owner runs it before the demo runs and after the teardown, and the two outputs are committed under `docs/evidence/`. Teardown is owner-typed from saved destroy plans; what is retained on purpose is listed in [docs/cost-and-limits.md](../docs/cost-and-limits.md). The inventory files are not yet in the repository.

Reproduction commands are in [README.md](../README.md), "Reproducing the agentic workflow", "Build commands" and "Terraform", and in [docs/reproducing-agentic-workflow.md](../docs/reproducing-agentic-workflow.md) and [docs/runbook.md](../docs/runbook.md). Verified by replay on 2026-11-24 from the repository root: `bash .claude/hooks/validate-agent-files.sh` (exit 0), `bash .claude/hooks/test-guard.sh` (exit 0, 2433 passed, 0 failed) and the two `terraform fmt -check` commands in Section 14 (exit 0). Not replayed: `sbt check`, packaging, any `terraform init`, `validate` or `plan`, the scripts in `scripts/`, and any fresh-clone run.

Cleanup: the Ohio attempts were restored by operator-run reviewed plans (Section 1 and [docs/attempt-history.md](../docs/attempt-history.md)); O6 restoration reported 0 added, 2 changed, 0 destroyed with baseline equality not asserted. A candidate `scripts/cleanup.sh` exists but was not reviewed or replayed. **The course requires a resource inventory before and after cleanup, an explanation of retained resources and a planned cleanup date; none is in the repository.** Local and emulator runs created no AWS resources.

## Appendix A. Submission requirements and attribution

**Submission requirements and attribution.** HQ directly read the original assignment at `~/cs441-reference/course-project/README.md:2894–2917,2953–2960,3004–3023`; the retained assignment reference is `a139f4a`. The original deadline was **November 25, 2026, 23:00 CST**. The instructor granted a 3-day extension (owner report, 2026-11-24); the exact new deadline is not confirmed in this repository. Keep the repository **private until the instructor authorizes publication**. The previous relay asserting public visibility is not an accessible verified superseding instruction and is not used here. Required package items include final tag/SHA; used agent definitions and secret-free configurations/hooks/commands; reproducible README; actual phase and repair reports; demo; final report; archived experiments; inventory/cleanup; and deviations. These are source requirements, not a claim that each item is already complete.

The owner directly confirms **Teams** as the destination and will submit personally. The exact assignment item/link is not supplied, but is not needed to prepare this narrative. No login, upload, publication, submission receipt or final tag is created by this draft.

## Appendix B. Deliverable status D01 to D20

Marks: DONE, PARTIAL, MISSING. No item is marked DONE because none has an observed passing gate and a selected release. Full reasoning, with evidence paths, is in [docs/submission-checklist.md](../docs/submission-checklist.md).

| ID | Deliverable | Status | Evidence path |
|---|---|---|---|
| D01 | Private Git repository | PARTIAL (history exists; no tag; access and privacy not verified) | repo root, [README.md](../README.md) |
| D02 | Agentic constitution | PARTIAL (all files present, validator 0 findings; ratification of working-tree edits and tool-version record not verified) | [CLAUDE.md](../CLAUDE.md), [docs/agents.md](../docs/agents.md), `.claude/` |
| D03 | Agent run evidence | PARTIAL (`phase-00` to `phase-14` present) | `docs/agent-runs/` |
| D04 | Deterministic build | DONE for the checked tree: `sbt -J-Xmx6g -J-Xss4M clean check` exit 0 on 2026-11-28 on the final 81-commit tree (git tree `540a7f75`), 53:53, nine projects, 9,000+ tests passed; record and gzipped log in `docs/evidence/sbt-clean-check-20261128.md`; a change to Scala or build files after that tree needs a new run | [build.sbt](../build.sbt), `project/versions.properties`, [check record](../docs/evidence/sbt-clean-check-20261128.md) |
| D05 | Dataset package | PARTIAL | `datasets/` |
| D06 | Hadoop package | PARTIAL (local runs; the local-runner chain also ran once on the EMR primary node, run 6, not YARN-distributed) | `modules/hadoop/`, [phase-04 report](../docs/phase-04-hadoop-report.md) |
| D07 | Entity-resolution package | PARTIAL (frozen held-out evaluation exists; release-bound scores pending) | [D07](../docs/phase-05-entity-resolution-D07.md), Section 8 |
| D08 | Spark package | PARTIAL (local 10K and 50K runs verified; single machine; sparse graph) | `modules/spark/`, Section 9 |
| D09 | Storage package | PARTIAL (source merged; emulator and local tests only; storageAws excluded) | `modules/storage/`, Section 10 |
| D10 | Runtime collaboration-analysis package | PARTIAL (source, prompts and synthetic tests merged) | `modules/rag/`, `prompts/runtime/` |
| D11 | Microservices package | PARTIAL (source and synthetic tests merged; none deployed) | `modules/services/` |
| D12 | Terraform package | PARTIAL (fmt passes; no plan or scan) | `infra/terraform/`, `infra/emr-b2/` |
| D13 | Reproducibility automation package | PARTIAL (committed phase-13 v5 scripts, unreplayed; later freezes excluded) | `scripts/` |
| D14 | Deployment package | PARTIAL (local deployment-preparation merged from `phase14/deployment-local`; no deployment, no release manifest) | `scripts/`, `docs/agent-runs/phase-14` |
| D15 | Experiment package | MISSING in the repository (local scale evidence exists outside it) | `experiments/ATTEMPT-DRAFT.md` only |
| D16 | Evaluation package | PARTIAL (entity evaluation only) | Section 8, [evaluation.md](../docs/evaluation.md) |
| D17 | Documentation package | PARTIAL (drafts; no API reference) | [README.md](../README.md), `docs/` |
| D18 | Final report | PARTIAL (25-section structure in place; many sections state missing evidence) | this file |
| D19 | Demonstration video | PARTIAL (narrated local videos exist, URLs not added; AWS demonstration MISSING) | Section 1 status block |
| D20 | Cleanup evidence | PARTIAL (operator-held restoration closeouts; no before and after inventory in the repository) | [docs/attempt-history.md](../docs/attempt-history.md) |

## Appendix C. Agent-run evidence index and open items

Agent run evidence: [docs/agent-runs/](../docs/agent-runs/). Open items for the human and orchestrator (tag, access, uploads, Teams post) are listed in [docs/submission-checklist.md](../docs/submission-checklist.md). This document creates no tag, push or submission.

## Addendum 2026-11-27: NAT-less EMR runs 5 and 6

An organization SCP now denies `ec2:CreateNatGateway`, so the root `infra/emr-b2/demo-nonat` ran the same cluster in a private subnet without NAT, Elastic IP, internet gateway or default route (five interface VPC endpoints plus the existing S3 gateway endpoint); the policy was not worked around, and every apply and destroy was typed by the owner. **Observed:** run 5 completed Spark graph and R4 (`DEMO PROVEN`, 11 of 11 checks, R4 `PASS` 14 of 14 edges); run 6 also ran the Hadoop chain first (seven MapReduce runners in `LocalJobRunner` mode on the EMR primary node, local MapReduce on the EMR master and not YARN-distributed; each runner `outcome=SUCCEEDED`), then Spark graph and R4 (`DEMO PROVEN`, 19 of 19 checks). Evidence: `docs/evidence/ohio-emr-demo-run5-nonat/` and `docs/evidence/ohio-emr-demo-run6-hadoop/`. **Status:** Spark graph and R4 on EMR PROVEN (runs 3, 5, 6); Hadoop local-runner chain on the EMR primary node PROVEN in run 6; REST services, Neptune, DynamoDB/S3 Vectors, Bedrock and 10K/50K were not run on AWS. The small Ohio row stays PARTIAL (no HTTP query on this graph, no actual bill, no screen recording). `sbt check` was not re-run after these infra and docs commits.

## Addendum 2026-11-27 (later): store-and-query step on AWS

The Spark graph output of run 6 (graph run `run-941471ea7036c3e89b70294d35e29fe3`) was loaded into a new DynamoDB table and a new S3 Vectors bucket with two indexes in `us-east-2` (root `infra/emr-b2/demo-store`, scripts `scripts/ohio-store-prepare.py`, `scripts/ohio-store-load.py`, `scripts/ohio-store-query.py`), then read back and queried. **Observed:** Terraform 4 added; 73 DynamoDB items (count confirmed by a scan), 12 researcher and 5 community vectors (counts confirmed by list calls); items carry the run id, the mapping policy version, the evidence class and a content hash; a vector query with the full text of one researcher returned that researcher first at distance 4.41e-06. A first load attempt failed before any write because the AWS profile (`aws login` credentials) needs `botocore[crt]`. Evidence: `docs/evidence/ohio-store-and-query/`.

**Not shown and limits.** The vectors are deterministic hash embeddings labelled `deterministic-fixture-v1`: they show storage and retrieval mechanics, not semantic search, and no Bedrock model was called. The load and the queries were run by owner-run scripts, not by a deployed REST service; no REST service ran on AWS, Neptune was not used, 10K and 50K did not run on AWS, the Hadoop chain of run 6 is local-runner mode and its output is not the input of the Spark steps or of this load. The Python scripts are not the Scala `storage` code and their 31 tests are not part of `sbt check` (which was not re-run on the final tree after these commits). The small Ohio row stays PARTIAL (no HTTP query through a service on this graph, no actual bill, no screen recording), and the count of complete AWS demonstrations stays **0 of 3**. The table and the vector bucket were still present when this was written; the owner removes them with a reviewed destroy plan after the screen recording.

## Addendum 2026-11-27 (late): REST gateway, Neptune Analytics, Voyage embeddings

Further observed on 2026-11-27, with details, transcripts and limits in [the addendum](../docs/evidence/ohio-semantic-graph-api/README.md): a separate Python REST gateway answered `POST /v1/query` and four read routes from the real DynamoDB table and S3 Vectors bucket (11 live read-only calls, provenance in every answer); an Amazon Neptune Analytics graph was created, loaded (`COUNTS OK`, 12/5/14/14/12/28) and queried, then destroyed; Voyage `voyage-4-lite` embeddings (17 vectors, one API call of 5,221 tokens) replaced the deterministic vectors in new indexes and a natural-language query was answered, because Bedrock quotas in this account are 0 (the owner reports the instructor allows Voyage). Not shown: the Scala services on AWS, a single automated chain, YARN (source and 6 local tests only), 10K and 50K on EMR, a bill, a video. The small Ohio row stays PARTIAL and the count stays 0 of 3.

## Addendum 2026-11-27 (run 07): one-command pipeline

Run 07 (2026-11-27, ohio-demo-20261127-07) ran the EMR steps (Hadoop local runners, Spark graph, R4: DEMO PROVEN, 18 of 18 checks) and then, through the one-command driver `scripts/ohio-e2e.py`, the store load (73 DynamoDB items, 17 vectors), Voyage embeddings (12 + 5 vectors) and the REST demo, all verified read-only afterwards. The EMR result was adopted by the driver after a fixed script defect, Neptune Analytics was skipped, and the limits (no YARN, Hadoop output not Spark input, loads driven from the owner's machine, no bill, no video) are in [the run 07 record](../docs/evidence/ohio-e2e-run07/README.md). The count stays 0 of 3.

## Addendum 2026-11-27 (run 09): Hadoop output feeds Spark

Run 09 (2026-11-27, ohio-demo-20261127-09) ran from one command: the EMR steps Hadoop, a localize step, the Spark graph and R4 (23 of 23 checks, DEMO PROVEN), where the Spark steps read the Hadoop output of the same run, then the store load (73 items) and the REST demo. Voyage and Neptune were skipped in that run. Limits (Hadoop as local runners on one node, loads driven from the owner's machine, no bill, no video) are in [the run 09 record](../docs/evidence/ohio-e2e-run09/README.md). The count stays 0 of 3.

## Addendum 2026-11-27 (run 10): every stage in one command

Run 10 (2026-11-27, ohio-demo-20261127-10) carried every stage in one command: the EMR steps (Hadoop local runners, Spark graph reading the Hadoop output of the same run, R4; 23 of 23 checks, DEMO PROVEN), the store load, Voyage embeddings (3 results), a Neptune Analytics graph (loaded, queried, removed) and the REST demo. A J01-on-YARN step failed in 8 seconds on a missing AWS SDK class (no YARN application ran); that failure and its limits (Hadoop as local runners, loads driven from the owner's machine, no bill, no video) are in [the run 10 record](../docs/evidence/ohio-e2e-run10/README.md). The count stays 0 of 3.

## Addendum 2026-11-27 (run 11): J01 on YARN

Run 11 (2026-11-27, ohio-demo-20261127-11) repeated the EMR part after the class path fix: the J01 job ran as a real MapReduce application on YARN (`application_1795773032049_0001`, FINISHED/SUCCEEDED, output line counts equal to the local runner's), and the demo stayed PROVEN 23 of 23. Only J01 ran on YARN; the other Hadoop stages remain local runners. See [the run 11 record](../docs/evidence/ohio-e2e-run11/README.md).

## Addendum 2026-11-28 (runs 21 and 23): end-to-end on Ohio and the Hadoop chain on YARN

Run 21 (2026-11-27, ohio-demo-20261127-21) carried every stage in one command: the EMR steps (Hadoop chain, a separate J01-on-YARN step, localize, Spark graph, R4; evidence PROVEN), the store load (73 items), Voyage embeddings (3 results), a Neptune Analytics graph (counts checked, then removed) and the REST demo. Run 23 (2026-11-28, ohio-demo-20261127-23) repeated it with **all seven Hadoop stages (`j01, j02, idn, cand, dec, res, exp`) submitted to YARN as MapReduce applications on the EMR node**: 16 applications, all FINISHED and SUCCEEDED, YARN-chain verdict PROVEN, EMR evidence PROVEN with no failed check, graph manifest COMPLETE, R4 PASS, and the same store, embedding, graph and REST stages. The estimated AWS cost of each of the two runs is below 0.30 USD (an estimate from stated rates; no bill was read). Limits: the cluster has one node, so YARN ran on a single machine and the run shows no scale-out; the input is the 10-work pilot sample; the REST gateway, store and graph loaders are Python demonstration tools, not the Scala services; the embeddings come from an external provider; the three owner-requested HTTP demonstrations are still counted as 0 of 3. Attempts that failed on the way and why: runs 12 and 15 (YARN staging on the local disk was not readable by the NodeManager), run 20 (the chain script passed a configuration variable the loader refuses), run 22 (the driver was started without the option that accounts for a fifth EMR step; its chain had passed). The fixes are in the history of `scripts/emr-hadoop-chain.sh` and `modules/hadoop/.../JobSupport.scala`. Copies of the evidence, with the account number masked, are in [docs/agent-runs/phase-14/ohio-e2e-20261127/](../docs/agent-runs/phase-14/ohio-e2e-20261127/README.md).

10K and 50K on EMR (Spark only): RUN-18 (10K) and RUN-19 (50K), both 2026-11-27, ran the Spark graph and R4 on a single EMR node over the resolution runs of the local scale line, using the owner-accepted policy `researcher-resolution-v2` (policy hash `bbf358124370...`, acceptance records in `docs/agent-runs/phase-05/v2-acceptance/`) read by the completion-v2 reader added in this submission. Result: EMR evidence PROVEN, graph manifests COMPLETE, R4 PASS 21 of 21 (10K) and 171 of 171 (50K), counts equal to the local runs of the same code. The Hadoop chain at 10K and 50K did **not** run on EMR: it ran locally in Phase 4 and 5 with a separate source set, packaged for reproduction in [`scale/`](../scale/README.md). A local rebuild of that set compiles but its jar hash differs from the recorded one (TASTy source-path metadata); nothing in `scale/` was run on EMR or YARN.
