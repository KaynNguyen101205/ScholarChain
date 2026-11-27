# Submission checklist, as of 2026-11-24

Source of requirements: `~/cs441-reference/course-project/README.md` ("Required deliverables" D01 to D20, "Demonstration requirements", "Baseline submission", "Git logistics", "README requirements", "Submission logistics", "Final report structure", "Cleanup requirements", "Incident and rollback requirements"). Deadline stated there: Wednesday 2026-11-25, 23:00 CST. Only the latest commit or tag created before the deadline is graded.

Basis: this checklist describes the **submission tree**, the local branch `submission-prep` (worktree `/home/namkhanh/ScholarChain-submission`, HEAD `97fa36d` (pre-rewrite hash `87010da`), clean when read; the earlier ancestor `b463ab3` (pre-rewrite hash `f695d0c`) is the scalafmt-only `ChildProcess.scala` fix): `phase-12-terraform-local` HEAD plus the working-tree docs, evidence, `infra/emr-b2` and scripts (`05644d0`, pre-rewrite hash `b3e9293`), `--no-ff` merges of `phase-06-integration-local`, `phase-07-storage-local`, `phase-08-embedding-local`, `phase-09-rag-local`, `phase-10-services-local`, `phase-11-adversarial-local`, `phase13/automation-local` and `phase14/deployment-local`, and a scalafmt-only fix to the embedding adversarial `ChildProcess.scala`. Not included (uncommitted in other worktrees): phase-07 `storage-aws` / `storageAws`; phase-13 D-30-02 freeze-2 and J11 freeze-5 `tf_root`, `j11-localization`, `emr-b2` and `r56-real` scripts; uncommitted owner-accepted items of phases 8 to 11. **`sbt check` on this tree: PASS, observed, exit 0 (not a fresh-clone run). Log [/home/namkhanh/work/gates/sbt-check-submission-20261124.log](/home/namkhanh/work/gates/sbt-check-submission-20261124.log) (outside the repository): line 1 `welcome to sbt 1.13.1 (Ubuntu Java 17.0.21.1)`, line 27512 `[success] Total time: 4380 s (01:13:00.0), completed Nov 24, 2026, 6:54:49 PM CST`, line 27513 `EXIT=0`; `markTestRun` lines 27502-27510, all `Passed`: contractTests 2222, core 2808, core212 2808, entityResolution 160, hadoop 2415, rag 879, services 160, sparkAnalytics 567, storage 735. Run on the submission worktree `/home/namkhanh/ScholarChain-submission` at the tested pre-rewrite commit `6197906` = post-rewrite `a01152a`; history was later rewritten message-only (2026-11-25); the sbt check ran on tree content identical to GitHub `main` before the three index commits `5d5d39e`, `8d81f3a` and `d363618`, content identical except the six `docs/agent-runs` files edited by the rewrite. A clean-clone `sbt check` of GitHub `main` is still PENDING.** The earlier pre-merge result (`phase-12-terraform-local`, 2026-11-24, PASS: contractTests 2218, core 2808, core212 2808, hadoop 2402, sparkAnalytics 181, entityResolution 160) does not cover the merged tree. Earlier basis: directory listings and file reads on `phase-12-terraform-local` (HEAD `e5dfa84`, working tree dirty) on 2026-11-23 and 2026-11-24. Commands replayed on 2026-11-24: `bash .claude/hooks/validate-agent-files.sh` (`18 agents, 0 finding(s)`, exit 0), `bash .claude/hooks/test-guard.sh` (exit 0, last line `SIMULATED guard cases: 662 fixture rows, runs pass=2433 fail=0`), `terraform fmt -check -recursive infra/terraform` and `infra/emr-b2` (exit 0 each). **Not run by this checklist's author:** sbt (the result above is the orchestrator's observed log, not replayed here), any provider-backed Terraform command, any AWS call, the scripts in `scripts/`. Marks: DONE, PARTIAL, MISSING. No item is marked DONE, because none has an observed passing gate on the current tree plus a selected release.

Who acts: **H** = human owner, **O** = orchestrator (main session), **DOC** = documentation-engineer (done in this change where possible), or the named agent.

## Cross-cutting facts

- No Git tag exists. No submission commit is selected. Instructor (`0x1DOCD00D`) and TA (`rvarde2`) repository access and the private setting were not verified.
- Nothing from this documentation change is committed, tagged or pushed. The working tree holds many uncommitted and untracked paths, including modified control files (`CLAUDE.md`, `docs/agents.md`, the guard hook and fixtures, the infra-engineer role).
- The submission tree holds main Scala source (file counts, not compiled by this checklist) for `core`, `hadoop` (53), `entity-resolution`, `spark` (17), `storage` (47), `rag` (31) and `services` (22), merged from the local phase branches. The `DblpLocalMain` runner is not in it. Later uncommitted worktree work is excluded (see Basis). Nothing is pushed or tagged.
- AWS demonstrations: **0 of 3** meet every evidence item; small Ohio is **PARTIAL** (run 3, 2026-11-26: Spark graph and R4 completed on EMR, `DEMO PROVEN`; no HTTP query, no actual bill, no video; see [evidence/ohio-emr-demo-run3/](evidence/ohio-emr-demo-run3/README.md); run 4, the optional Hadoop step, was blocked twice by an organization SCP deny on `ec2:CreateNatGateway`, so it did not run on that root: [evidence/ohio-emr-demo-run4-blocked/](evidence/ohio-emr-demo-run4-blocked/README.md); resolved by a NAT-less root: Spark graph and R4 on EMR PROVEN in runs 3, 5 and 6, and the Hadoop local-runner chain on the EMR primary node PROVEN in run 6, local MapReduce on the EMR master and not YARN-distributed: [run 5](evidence/ohio-emr-demo-run5-nonat/README.md), [run 6](evidence/ohio-emr-demo-run6-hadoop/README.md); REST services, Neptune, DynamoDB/S3 Vectors, Bedrock and 10K/50K were not run on AWS). In the scheduler-based attempts, O4 to O8 failed before compute. O9 and O10 (Ohio) were genuine AWS runs that stopped before any EMR cluster existed (O9 at intent admission, O10 at the one-shot ack observation after the first real ARM apply). No EMR cluster was created in O4 to O11. (Update 2026-11-26: EMR clusters were later created in O24, O27, O30 and O32 without a completed demonstration, and O33 was blocked by a new organization service control policy; see README "EMR cluster attempts O28 to O33".) O11 (ohio-k, 2026-11-24): preclock plan and apply ADMITTED, including removal of the O10 residual IAM role policy; intent published and admitted; the watchdog-arm plan was refused by the parent-projection 'inline inventory/order' check (cached inline policy list still named the deleted policy). Nothing costly was created; no EMR cluster. O12 is in preparation, with no outcome. Spend is approximately zero; booked ceilings 38.10 USD of 60 gross / 48 stop. See "Known limitations / what was and was not run on AWS" in [README.md](../README.md). Source: HQ `phase-routing.md` and `O11-B9-STATUS.md` (outside the repo).
- Local evidence that exists, none of it AWS: local real-sample demo and guard-probe videos, local 10K and 50K Spark graph runs (R4 PASS 21/21 and 171/171, very sparse), and an AWS Emulator optional-bonus run. Referenced by name and SHA-256 in [final-report.md](../reports/final-report.md), "Status as of 2026-11-24".

## Deliverables D01 to D20

| ID | Deliverable | Mark | Evidence path | Reason |
|---|---|---|---|---|
| D01 | Private Git repository | PARTIAL | repo root, remote `origin` (GitHub); [README.md](../README.md) | History exists on `submission-prep` (local, unpushed; commit count not re-measured). No final tag. Phases 6 to 11, 13, 14 merged into it; later uncommitted worktree work excluded. Instructor and TA access and privacy not verified. |
| D02 | Agentic constitution | PARTIAL | [CLAUDE.md](../CLAUDE.md), [agents.md](agents.md), `.claude/agents/` (18 files), `.claude/settings.json`, `.claude/hooks/`, `.claude/commands/` (5), `.mcp.json` | All present; validator and guard fixtures replayed, 0 failures. Working-tree modifications to control files: ratification not verified. No single tool-version record located. The agent catalog is a candidate ([P1-r2-factory-catalog-remediation-v1.md](P1-r2-factory-catalog-remediation-v1.md)), review pending. |
| D03 | Agent run evidence | PARTIAL | `docs/agent-runs/phase-00` to `phase-14` | `phase-00` to `phase-14` present in the submission tree. The rubric's file set (prompt.md, agent-report.md, human-gate.md, commit.txt) is complete by file name only for phase-01; other phases use different record names. Evidence added after the merges, in other worktrees, is not included. |
| D04 | Deterministic build | PARTIAL | [build.sbt](../build.sbt), `project/versions.properties`, `project/build.properties`, `.scalafmt.conf` | Build defined and pinned. `sbt clean check` last recorded 2026-11-08; not rerun on the current tree. |
| D05 | Dataset package | PARTIAL | `datasets/dataset-manifest.yaml`, `datasets/schemas/`, `datasets/samples/`, `datasets/LICENSES.md`, `datasets/scripts/` | DBLP, OpenAlex, Crossref, ORCID registered with bounded scripts and samples. Use of all four in one actual bounded pipeline is not shown on this branch. |
| D06 | Hadoop package | PARTIAL | `modules/hadoop/`, `modules/hadoop/JOBS.md`, [phase-04-hadoop-report.md](phase-04-hadoop-report.md) | Jobs, contracts and local-run reports present. Hadoop local-runner chain ran on the EMR primary node in run 6 (not YARN-distributed): [evidence/ohio-emr-demo-run6-hadoop/](evidence/ohio-emr-demo-run6-hadoop/README.md). `DblpLocalMain` is not in the submission tree (`987949f` on `hadoop-runner-r2-local`). |
| D07 | Entity-resolution package | PARTIAL | `modules/entity-resolution/`, [phase-05-entity-resolution-D07.md](phase-05-entity-resolution-D07.md), `phase-05-evaluation-2ccedbb5/`, report Section 8 | Policy, adjudication schema, 200-pair gold set and a one-attempt held-out evaluation exist. Release-bound scores pending; independence of labels is an owner attestation; live LLM adjudication not implemented. |
| D08 | Spark package | PARTIAL | `modules/spark/`; local run evidence outside the repo (`/home/namkhanh/work/local-scale/VERIFY-REPORT.md`) | Local 10K and 50K runs COMPLETE with readback ACCEPTED and R4 PASS, single machine, very sparse graph. No EMR or distributed run. Metric coverage of the 18 output tables not itemized here. |
| D09 | Storage package | PARTIAL | `modules/storage/` (47 main files), `modules/storage/STORAGE.md`; `infra/terraform/` | Source merged from `phase-07-storage-local` and `phase-08-embedding-local`; `storageAws` not included. Local-fake and emulator-only exercise of S3 and S3 Vectors adapters (HQ `emulator-demo-20261124-01`). No Neptune, DynamoDB or S3 Vectors observation on real AWS. |
| D10 | Runtime collaboration-analysis package | PARTIAL | `prompts/` (`prompts/runtime/` has 3 files); `modules/rag/` (31 main files) | Merged from `phase-08-embedding-local` and `phase-09-rag-local`. Synthetic and local tests only; no real LLM claim verification. |
| D11 | Microservices package | PARTIAL | `modules/services/` (22 main files), `modules/services/SERVICES-LOCAL.md` | Merged from `phase-10-services-local`; synthetic-fixture tests only. No deployed service; no API reference document. |
| D12 | Terraform package | PARTIAL | `infra/terraform/`, `infra/emr-b2/`, `infra/terraform/STATIC-REVIEW.md` | Two roots authored; fmt check passes. Provider-backed validate and plan not performed; no security-scan output located. No Neptune, DynamoDB or ECS definitions seen. |
| D13 | Reproducibility automation package | PARTIAL | `scripts/` (`plan.sh`, `deploy.sh`, `smoke-test.sh`, `run-bounded-pipeline.sh`, `archive-evidence.sh`, `cleanup.sh`, `lib/`) | Committed phase-13 v5 versions merged from `phase13/automation-local` and `phase14/deployment-local`, also `check.sh`, `rollback.sh`, `run-experiment.sh`, `package.sh`, `package-binding.sh`. Not replayed here; correctness not established. Later D-30-02 freeze-2, J11 freeze-5, `tf_root`, `j11-localization`, `emr-b2` and `r56-real` scripts are not included. |
| D14 | Deployment package | PARTIAL | `scripts/`, `docs/agent-runs/phase-14` | Local deployment-preparation records and scripts merged from `phase14/deployment-local`. Still no release manifest, image digests, deployed revisions or rollback evidence, and no successful application deployment. |
| D15 | Experiment package | MISSING | `experiments/ATTEMPT-DRAFT.md` only; `reports/experiments/` empty | No manifests, raw metrics, plots, elasticity or failure-run evidence in the repository. Local scale evidence exists outside it (HQ `local-scale-video-20261124-01`). |
| D16 | Evaluation package | PARTIAL | report Section 8, [evaluation.md](evaluation.md) (draft) | Entity evaluation with caveats. Graph, retrieval, answer, performance and factory evaluations have no raw evidence. |
| D17 | Documentation package | PARTIAL | [README.md](../README.md), [architecture.md](architecture.md), [data-lineage.md](data-lineage.md), [threat-model.md](threat-model.md), [service-limits.md](service-limits.md), [runbook.md](runbook.md), [evaluation.md](evaluation.md), [demo-script.md](demo-script.md) | Drafts, not an accepted release. No API reference. README now carries identities and status; commands listed there that were not replayed are marked. |
| D18 | Final report | PARTIAL | [final-report.md](../reports/final-report.md) | Restructured on 2026-11-24 into the required 25 sections plus appendices, with a contribution table and per-deliverable status. Many sections state missing evidence (no AWS run, elasticity, retrieval evaluation, actual-bill cost, incident report). |
| D19 | Demonstration video | PARTIAL | HQ `local-fallback-video-20261124-01`, `local-scale-video-20261124-01`, `emulator-demo-20261124-01` (outside the repo) | Narrated local videos exist but are not uploaded or linked. The required demonstration items that need AWS (Neptune, DynamoDB, S3 Vectors, API, CloudWatch, scale-out and scale-in, cleanup) are missing. Not a substitute for the AWS demonstrations (0 of 3 meet every evidence item; small Ohio is PARTIAL, see run 3). |
| D20 | Cleanup evidence | PARTIAL | [attempt-history.md](attempt-history.md); operator closeouts outside the repo | Restoration after O4, O5, O6, O7 recorded; O8 cleanup was in progress when documented. O10 retirement: ARM schedule and alarm retired, IAM role policy `watchdog_attempt` still remaining at the last log entry (RETIRE window closed); no inventory in the repo. No before and after resource inventory in the repo, no planned cleanup date. |

## Final report structure (25 sections)

All 25 sections now exist in [final-report.md](../reports/final-report.md) with the course numbering (Sections 1 to 25), plus Appendix A (submission requirements), B (D01 to D20 status) and C (index). Sections whose required evidence does not exist state that explicitly: 11 (OpenSearch not implemented), 17 (no elasticity), 18 (no retrieval or answer evaluation), 19 (no factory evaluation), 20 (no actual bill), 21 (no incident report). The contribution table is in Section 6. The course also asks for a classification of agent-generated, repaired, manually edited and human-authored work; none exists per file (Section 6 says so).

## Demonstration requirements (22 items), summary

Showable from this repository without AWS: 1 repository structure, 2 ownership map, 3 role file, 4 dangerous-command probe (`.claude/hooks/test-guard.sh`, replayed; the guard probe video exists locally), 8 manifest and samples, partial 9 and 10 (local evidence). Items 5 (test-stop gate), 6 (phase report and repair record), 7 (clean `sbt check`), 16 (unsupported-claim test) and 17 (clean-checkout bounded run) are unverified here. Items 11 to 15 and 18 to 22 need a working AWS deployment and are MISSING.

## Git logistics

| Requirement | Mark | Where satisfied, or what remains |
|---|---|---|
| Repository private until authorized | UNVERIFIED | **H:** confirm the repository is private in GitHub settings. |
| Instructor (`0x1DOCD00D`) and TA (`rvarde2`) access before the deadline | MISSING | **H:** add both as collaborators on the private repository and confirm the invitations. Cannot be done or checked from the repo. |
| Commit early; first meaningful commit before the deadline | PARTIAL | Commits exist on `submission-prep` (unpushed). Uncommitted work is large; **H/O:** commit the accepted state before the deadline. Not done by this change. |
| One phase per commit, messages naming phase and owning agent | PARTIAL | Recent history follows `phase-NN ...` forms; not audited commit by commit. |
| Tag the final submitted commit | MISSING | **H:** choose the submission commit, create and push the tag. Not done. |
| Do not rewrite submitted history or force-push after the deadline | n/a | Procedure for H and O. |
| No secrets, `.env`, Terraform state, full datasets, build outputs, large metrics in Git | PARTIAL | `.gitignore` has state entries. A file-name check for Terraform state and private-key names over tracked files found none (2026-11-24). **No secret-content scan was run.** `datasets/cache` and `datasets/target` exist; **O/H:** confirm they are untracked and ignored before committing. Large videos stay outside Git. |
| Complete `.gitignore` | PARTIAL | Exists (owner `build-engineer`); completeness for the final tree not audited. |

## README requirements

| Requirement | Mark | Where |
|---|---|---|
| Title, student identities | DONE in text, name spelling unverified | [README.md](../README.md), "Identities". **H:** confirm the university-registered name. |
| Problem statement, architecture summary, agentic workflow summary | PARTIAL | README sections of those names. |
| Local software, AWS prerequisites, environment variable names | PARTIAL | README sections of those names. |
| Exact commands: format, compile, test, package | PARTIAL | README "Build commands"; not replayed here; `sbt check` for the merged tree: PASS, observed, exit 0, 1:13:00 total, 9 projects all Passed (contractTests 2222, core 2808, core212 2808, entityResolution 160, hadoop 2415, rag 879, services 160, sparkAnalytics 567, storage 735), run on `/home/namkhanh/ScholarChain-submission` at tested pre-rewrite commit `6197906` = post-rewrite `a01152a`, log `/home/namkhanh/work/gates/sbt-check-submission-20261124.log` lines 1, 27502-27513; clean-clone `sbt check` of GitHub `main` still PENDING. |
| Bounded local or cloud sample command | PARTIAL | README "Bounded local sample": runner is on another branch, so no runnable command is given on this branch. |
| Terraform format, validate, plan commands | PARTIAL | Format replayed; validate and plan not replayed. |
| Automation commands, deployment and smoke-test commands, experiment and cleanup commands | MISSING | Scripts are unreviewed candidates; no README command is documented as working. |
| API query examples | MISSING | No service ran; none invented. |
| Final report and video links | DONE (local videos); no AWS video | Report linked. Local, guard-probe and emulator video links are filled with the owner-provided unlisted YouTube URLs; the AWS video does not exist (see Known limitations). |
| Known limitations, deliverable index | DONE | README, last two sections. |
| Agent catalog with one row per subagent | PARTIAL | Linked candidate [P1-r2-factory-catalog-remediation-v1.md](P1-r2-factory-catalog-remediation-v1.md); not inlined and not ratified. **DOC/H:** decide whether to inline it. |
| Subsection `Reproducing the agentic workflow` and a bounded exercise | PARTIAL | README plus [reproducing-agentic-workflow.md](reproducing-agentic-workflow.md); written against commit `987949f` on another branch, never executed from a fresh clone. |

## Submission logistics

| Item | Mark | Action |
|---|---|---|
| URL of the private repository | PARTIAL | `https://github.com/KaynNguyen101205/ScholarChain` (remote `origin`). **H:** confirm it is current and private. |
| Final tag and commit SHA before the deadline | MISSING | **H:** create after committing. |
| All agent definitions, `CLAUDE.md`, `docs/agents.md`, settings, hooks, commands, `.mcp.json` | PARTIAL | Present and validator-clean; some are modified and uncommitted. **H:** ratify and commit. |
| Reproduction instructions in README | PARTIAL | See above. |
| Phase prompts, reports, gates, repair records, hashes under `docs/agent-runs/` | PARTIAL | `phase-00` to `phase-14` on the submission tree; later uncommitted worktree evidence is excluded and disclosed. `docs/agent-runs/**` belongs to the human and orchestrator. |
| Link to demonstration video | DONE | Unlisted YouTube links for the local pipeline (https://youtu.be/l-V4gBGfDDI), guard probes (https://youtu.be/5fvxthZ88CA), local scale (https://youtu.be/xcaem-g0Dvs) and emulator (https://youtu.be/ZTd_G2fZXbA) demos. No AWS cluster demo video exists (see Known limitations). |
| Link to deployed application | MISSING | None deployed. State that explicitly in the Teams post. |
| Link to final report | PARTIAL | [reports/final-report.md](../reports/final-report.md); the link works once pushed. |
| Link to archived experiment results | MISSING | `reports/experiments/` is empty; local scale evidence is outside Git. **H/experiment-engineer:** decide whether to archive manifests and checksums under `reports/experiments/` (not done here). |
| Resource inventory and planned cleanup date | MISSING | Not in the repo. **H/infra-engineer/deploy-engineer.** |
| Instructor-approved deviations | PARTIAL | The 2026-11-19 accommodation is quoted in the report (Section 17); its original message was not located. **H:** attach it. |
| Post in Teams | MISSING | **H:** the owner submits personally (stated in the report). The Teams assignment link was not supplied. |
| Disclose manual interventions honestly | PARTIAL | Report Section 6 states that manual edits are not itemized. **H:** add a disclosure if known. |

## Other requirements

| Requirement | Mark | Note |
|---|---|---|
| At least 25 meaningful automated tests | PARTIAL | 454 `*Spec.scala` files and 54 Python `test_*.py` files by file count in the submission tree (2026-11-24); `sbt check` on the merged tree passed with markTestRun counts contractTests 2222, core 2808, core212 2808, entityResolution 160, hadoop 2415, rag 879, services 160, sparkAnalytics 567, storage 735 (log `/home/namkhanh/work/gates/sbt-check-submission-20261124.log` lines 27502-27510). Python tests are not part of `sbt check`. |
| Incident report for at least one safe incident exercise | MISSING | `docs/incidents/` does not exist. Owner: `incident-responder`; not creatable by documentation-engineer. |
| Tool-version record (Claude Code, JVM, sbt, Scala, Terraform, AWS CLI) | MISSING | No single file. Owner for the content: `factory-engineer` or a human; documentation can summarize once the versions are given. |
| Cleanup path with before and after inventories | MISSING | Candidate `scripts/cleanup.sh` unreviewed. |
| At least one measured elastic scale-out and scale-in | MISSING | No measurement. |
| Baseline: Neptune, DynamoDB, S3 Vectors, runtime services, LLM claims, Terraform environment | MISSING | None observed on real AWS. |

## Requirements that cannot be satisfied from the repository alone

1. Tag, push, collaborator access (`0x1DOCD00D`, `rvarde2`), private setting: human actions on GitHub.
2. Uploading videos and obtaining URLs; narration recordings.
3. Posting in Teams.
4. Any AWS-dependent demonstration item, elasticity measurement, cost figure from a real bill, or resource inventories.
5. Disclosing the uncommitted later worktree work that is not in `submission-prep` (storageAws, D-30-02 freeze-2, J11 freeze-5, uncommitted accepted items of phases 8 to 11).
6. Ratification of modified constitutional files and the agent catalog.
7. An incident exercise report and a tool-version record (other owners).
8. Verification that the university-registered name matches.
9. A fresh-clone replay: a clean-clone `sbt check` of GitHub `main` is still PENDING. The submission-tree result is observed: PASS, observed, exit 0, 1:13:00 total, 9 projects all Passed (contractTests 2222, core 2808, core212 2808, entityResolution 160, hadoop 2415, rag 879, services 160, sparkAnalytics 567, storage 735), run on `/home/namkhanh/ScholarChain-submission` at tested pre-rewrite commit `6197906` = post-rewrite `a01152a`, log `/home/namkhanh/work/gates/sbt-check-submission-20261124.log` lines 1, 27502-27513; clean-clone `sbt check` of GitHub `main` still PENDING.

## Ownership gap noted

`docs/agents.md` assigns only `reports/final-report.md` to `documentation-engineer` under `reports/`, so a checklist at `reports/submission-checklist.md` has no owner. This file lives under `docs/`. `docs/incidents/` is owned by `incident-responder`, which has produced nothing there.
