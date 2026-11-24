# ScholarChain

CS 441 course project (AWS cloud computing, Hadoop/Spark, Graph-RAG, Terraform, agentic software engineering).

**Status as of 2026-11-24: not a complete submission.** This README describes the **submission tree**: local branch `submission-prep` (worktree `/home/namkhanh/ScholarChain-submission`, HEAD `f695d0c` when read, clean tree). Composition and exclusions are in "Submission tree composition" below. AWS demonstration videos: **0 of 3 completed** (Ohio attempts O4 to O11 all stopped before compute; O9, O10 and O11 were genuine AWS runs that stopped before any EMR cluster existed; no EMR cluster was ever created). No integrated AWS data-to-answer run has succeeded. Separate local, non-AWS recordings and verified local graph runs exist (see "Final report, video, experiments"). No final tag exists and no submission composition is selected. See [docs/submission-checklist.md](docs/submission-checklist.md) for the requirement-by-requirement status and [reports/final-report.md](reports/final-report.md) for the report. Nothing here asserts instructor acceptance or a grade.

## Submission tree composition

Read from the `submission-prep` worktree on 2026-11-24. The branch is the `phase-12-terraform-local` HEAD plus the working-tree docs, evidence, `infra/emr-b2` candidate and scripts (commit `b3e9293`), plus `--no-ff` merges of `phase-06-integration-local`, `phase-07-storage-local`, `phase-08-embedding-local`, `phase-09-rag-local`, `phase-10-services-local`, `phase-11-adversarial-local`, `phase13/automation-local` and `phase14/deployment-local`, plus a scalafmt-only fix to `tests/adversarial/embedding/.../ChildProcess.scala` (`f695d0c`). Conflicts were resolved as follows: `build.sbt` rag test directories are a union, `HadoopTestWiringSpec` is a union, and `scripts/` carries the committed phase-13 v5 versions. Nothing is pushed or tagged.

Measured by file count in that tree (not by running anything): main Scala sources `modules/storage` 47, `modules/rag` 31, `modules/services` 22, `modules/spark` 17, `modules/hadoop` 53; 454 `*Spec.scala` files and 54 Python `test_*.py` files; `prompts/runtime/` holds three prompt files; `docs/agent-runs/` holds `phase-00` to `phase-14`.

**Not included** (uncommitted work that existed only in other worktrees when the merges were made; disclosed, not hidden):

- the phase-07 `modules/storage-aws` / `storageAws` work;
- phase-13 D-30-02 freeze-2 and J11 freeze-5 `tf_root`, `j11-localization`, `emr-b2` and `r56-real` scripts (the tree holds the committed v5 scripts instead);
- uncommitted owner-accepted items in the phase 8, 9, 10 and 11 worktrees (see their worktree records).

**`sbt check` on this tree: [SBT CHECK RESULT FOR FINAL TREE TO BE FILLED].** No result is claimed here. For reference only, the earlier tree `phase-12-terraform-local` (before the merges) passed on 2026-11-24: contractTests 2218, core 2808, core212 2808, hadoop 2402, sparkAnalytics 181, entityResolution 160. That result does not cover `storage`, `rag` or `services`, and is not a result for this tree.

## Identities

- Student (individual project, no teammates): Nam Khanh Nguyen, nnguy102@uic.edu. The exact university-registered spelling of the name was not checked against a registrar record by this document; the owner should confirm it before submission.
- Instructor GitHub account: `0x1DOCD00D`. Teaching assistant GitHub account: `rvarde2`. Repository access for both is a human action and is **not verified** (see the checklist).
- Repository: private GitHub repository, remote `origin`, owner `KaynNguyen101205`. Privacy and collaborator access were not checked by this document.

## Problem statement

ScholarChain links DBLP publication records to OpenAlex, Crossref and ORCID, resolves researcher identity, builds a temporal weighted coauthorship graph, and answers collaboration questions (breadth of coauthor network, connectivity and paths, bridge researchers) with evidence-backed answers. The pipeline design is Hadoop MapReduce (parsing, normalization, blocking, pair generation), Spark graph analytics, then Neptune, DynamoDB, S3 and S3 Vectors, then runtime agents and REST services. Which parts exist as source, which were exercised locally, and which were observed on AWS is in the checklist; the three are different kinds of evidence.

## Architecture and workflow summary

- Architecture: [docs/architecture.md](docs/architecture.md), [docs/data-lineage.md](docs/data-lineage.md) (draft release documents, see [docs/candidate-provenance.md](docs/candidate-provenance.md)).
- Module boundaries and ownership: [CLAUDE.md](CLAUDE.md) and [docs/agents.md](docs/agents.md). The factory has 18 subagents in [.claude/agents/](.claude/agents/), commands in [.claude/commands/](.claude/commands/), hooks in [.claude/hooks/](.claude/hooks/), settings in [.claude/settings.json](.claude/settings.json), MCP configuration in [.mcp.json](.mcp.json).
- Phase evidence (prompts, reports, gates) is under [docs/agent-runs/](docs/agent-runs/). In the submission tree the directories present are `phase-00` to `phase-14`, merged from the local phase branches. Later uncommitted worktree work is **not** included (see "Submission tree composition"). Nothing is pushed.
- Agent catalog (18 roles, with tool fences and example orchestrator instructions): [docs/P1-r2-factory-catalog-remediation-v1.md](docs/P1-r2-factory-catalog-remediation-v1.md). It is a candidate, with its independent review and ratification still pending.

## Required local software

Linux or WSL with Bash, Git, Python 3, JDK 17, an sbt launcher, and (only for Claude Code replay) Claude Code. The build pins versions in [project/versions.properties](project/versions.properties); `sbt` must run on the JDK named there (`checkJdk`). No AWS access is needed for the local steps below. AWS and Terraform steps need credentials that must never be placed in the repository.

## Reproducing the agentic workflow

Follow [docs/reproducing-agentic-workflow.md](docs/reproducing-agentic-workflow.md). It gives the eleven project-specific steps and one bounded exercise. It is written against the commit `987949fc7e7ef386b731359d0007ed3d64398bfe` on branch `hadoop-runner-r2-local`, not against the submission tree. It is proposed and has not been executed from a fresh clone.

Agent-system validation (read-only, no AWS, no sbt):

```bash
bash .claude/hooks/validate-agent-files.sh
```

Replayed on 2026-11-23 and again on 2026-11-24 from the repository root on this branch: output `validate-agent-files: 18 agents, 0 finding(s)`, exit 0.

Dangerous-command probe (the stored guard cases; simulated payloads, nothing is executed against AWS or Terraform):

```bash
bash .claude/hooks/test-guard.sh
```

Replayed on 2026-11-23 and again on 2026-11-24, exit 0 both times, last line: `SIMULATED guard cases: 662 fixture rows, runs pass=2433 fail=0`. It takes longer than two minutes. Fixtures: `.claude/hooks/fixtures/guard-cases.tsv`. The guard's identity handling has simulated fixture coverage only (see [docs/agents.md](docs/agents.md)).

## Build commands

Defined as sbt aliases in [build.sbt](build.sbt): `fmt`, `check`, `packageJobs`, `dockerLocal`. Per the build header, pass the JDK explicitly:

```bash
sbt -java-home "$JAVA_HOME" check
sbt -java-home "$JAVA_HOME" fmt
sbt -java-home "$JAVA_HOME" Test/compile
sbt -java-home "$JAVA_HOME" packageJobs
```

**Result for the submission tree: [SBT CHECK RESULT FOR FINAL TREE TO BE FILLED].** These lines were not replayed by this README's author, and no pass is claimed for the merged tree. The build in this tree defines `storage`, `rag` and `services` (each with main sources) and adds the `tests/adversarial/*` and `tests/integration/services` test directories to them. `requiredTestProjects` in `build.sbt` lists `core`, `core212`, `hadoop`, `sparkAnalytics`, `storage` and `contractTests`; read the final check output to see which projects it actually covered. Earlier result on the pre-merge `phase-12-terraform-local` tree, 2026-11-24, PASS: contractTests 2218, core 2808, core212 2808, hadoop 2402, sparkAnalytics 181, entityResolution 160 (that tree had no `storage`, `rag` or `services` sources).

## Bounded local sample

The Hadoop DBLP local runner (`scholarchain.hadoop.DblpLocalMain`, jobs J01 to J08 on a 3,513-byte public DBLP sample) is **not in the submission tree** (a search of `modules/` for it found nothing). It exists at `987949f` on `hadoop-runner-r2-local`. Its recipe and retained r2 results are in the pre-existing candidate README at `hq-coordination/p17-release-doc-candidate-r1/README.md` (outside the repository). Do not follow those commands on this branch without first checking out that commit. The sample input exists here: `datasets/samples/dblp-real/dblp-real-sample.xml`.

## AWS prerequisites

None are needed for the local steps. For any AWS step: an account and Region chosen by the operator, a read-only profile for inspection (`SCHOLARCHAIN_AWS_READONLY_PROFILE`), a separately authorized operator profile for infrastructure changes (human approval; agents are blocked), Terraform `~> 1.11.1` with `hashicorp/aws` 6.44.0 (`infra/terraform/versions.tf`), the AWS CLI, and Bedrock model access for runtime LLM and embedding calls (not exercised). Credentials expire during long operations; the O5 and O6 attempts lost time to that (see [attempt history](docs/attempt-history.md)).

## Terraform

Format check, replayed 2026-11-23 and 2026-11-24 from the repository root with Terraform v1.11.1 (offline, exit 0 for both roots):

```bash
terraform fmt -check -recursive infra/terraform
terraform fmt -check -recursive infra/emr-b2
```

Validate and plan need `terraform init` (provider download) and an account binding. They were **not replayed**, and no plan output exists in the repository. The intended sequence is `terraform -chdir=infra/terraform init`, then `validate`, then `plan -var-file=<your tfvars> -out=<plan>`; fictional example variable files are in `infra/terraform/examples/`. Applying a plan is a human-approved step and is not documented as a command to run here.

Two roots: [infra/terraform](infra/terraform/README.md) (S3 Vectors indexes, semantic-context bucket, role policies) and [infra/emr-b2](infra/emr-b2/README.md) (EMR B2 root, JSON HCL). Per their READMEs, provider-backed `terraform validate`, `init` and `plan` for `infra/terraform` were **not performed**; offline static checks live in `infra/terraform/checks/static_checks.py` and the review in `infra/terraform/STATIC-REVIEW.md`. A recorded EMR B2 apply and restoration exist as operator evidence (see the final report), but no command here is documented as replayed. `terraform apply` needs human approval and is blocked for agents.

## Deployment, smoke tests, API queries, experiments, cleanup

In the submission tree `scripts/` holds the committed phase-13 v5 versions (`check`, `plan`, `deploy`, `rollback`, `smoke-test`, `run-bounded-pipeline`, `run-experiment`, `archive-evidence`, `package`, `package-binding` and a clean-up shell script, plus `lib/`), merged from `phase13/automation-local` and `phase14/deployment-local`. They were **not replayed** by this README's author and none is documented as a working command. Later uncommitted script versions (D-30-02 freeze-2, J11 freeze-5, `tf_root`, `j11-localization`, `emr-b2`, `r56-real`) are not in this tree. `load-tests/` is empty, `experiments/` holds only `ATTEMPT-DRAFT.md`, and `reports/experiments/` is empty, so no archived experiment results exist. No API query example is documented because no service ran on AWS. [docs/runbook.md](docs/runbook.md) and [docs/demo-script.md](docs/demo-script.md) are drafts describing intended procedures.

## API query examples

No captured request or response is included, and no service ran on AWS. The rubric's intended contract (`POST /v1/query` with `question`, `constraints`, `analysis`, `retrieval`, `output`; `GET /v1/evidence/{evidenceId}`; `GET /v1/explain/{queryId}`; `GET /v1/graph/nodes/{nodeId}/neighbors`; `GET /v1/jobs/{jobId}`) is in `~/cs441-reference/course-project/README.md`, "REST API contract". `modules/services` in the submission tree has main sources (query, evidence, graph and lifecycle packages, with a local lifecycle main and tests under `tests/integration/services`) that were exercised only by synthetic-fixture tests and the local fixture-data query; whether the routes match the rubric contract exactly was not checked by this README. No example is invented here.

## Cleanup

A clean-up script is tracked in `scripts/` in the submission tree but was not replayed for this README. The Ohio attempts were restored by operator-run reviewed Terraform plans, with evidence held outside the repository. The outcome per attempt, including O6 (0 added, 2 changed, 0 destroyed, no compute, bill unknown), is in [docs/attempt-history.md](docs/attempt-history.md). No before/after resource inventory is in the repository.

## Cost and limits

See [docs/cost-and-limits.md](docs/cost-and-limits.md). No actual bill exists; the $25 cap and the 50K scope reservation are caps, not costs.

## Environment variable names

Secret values never go in the repository. AWS access uses the operator's own authenticated profile; the MCP configuration names `GITHUB_PERSONAL_ACCESS_TOKEN`, `SCHOLARCHAIN_AWS_READONLY_PROFILE` and `AWS_REGION` ([docs/agents.md](docs/agents.md)). Build-time variables are documented in the [build.sbt](build.sbt) header.

## Final report, video, experiments

- Final report: [reports/final-report.md](reports/final-report.md).
- AWS demonstration videos (Ohio small, 10K, 50K): **PENDING, none completed or verified**. An attempt recording of the stopped O6 run exists locally and is not a demonstration. The O9, O10 and O11 attempts are summarized in "Known limitations" below; neither produced a demonstration.
- Local and emulator evidence, **none of it an AWS demonstration**. The files are outside this repository, in the HQ coordination directory, and are referenced by name and SHA-256 (full details in [reports/final-report.md](reports/final-report.md), "Status as of 2026-11-24"). Every URL below must be added by the human after upload.

| Recording | What it shows | SHA-256 | Link |
|---|---|---|---|
| `local-demo-20261123-03-voiced.mp4` | Hadoop local runner on 10 real DBLP records, local Spark graph build, R4 PASS 14/14, then a local REST query on **synthetic fixture data** | `81b76abcb9aedd9e36d61dc415767c81cbdd16201c4de9679d69076236d68858` | https://youtu.be/l-V4gBGfDDI |
| `guard-probes-local-20261123-voiced.mp4` | Dangerous-command guard probes; payloads simulated, nothing executed against AWS or Terraform; real guard exit codes and `test-guard.sh` totals | `d1f8c0d2bc196c42b2c294d9b09b067587fde123192901030804dccfc3f9f671` | https://youtu.be/5fvxthZ88CA |
| `scale-local-demo-20261124-voiced.mp4` | Local 10K and 50K Spark graph runs (below) | `6e4d7327f549faf0e4a7136a49147df2a4bc3ea2fd2814efd1c97157cb2614f7` | https://youtu.be/xcaem-g0Dvs |
| `emulator-demo-voiced.mp4` | Optional bonus: AWS Emulator 1.0.596 on 127.0.0.1 with the S3 and S3 Vectors adapters | `8e0adc0a9220684af29aae5e6f00c22f127e372a8ab0d7790c68c39d44678c95` | https://youtu.be/ZTd_G2fZXbA |

The voiced-video hashes were computed on 2026-11-24 from the files in the HQ directory; the original unvoiced files carry the hashes in their manifests.

Local scale graph runs (local only, evidence class `REAL_SAMPLE_DERIVED`, gates G1 to G6 open): 10K run `run-3f792ed9baddeb453a3155574d1a084f`, 82 s, COMPLETE, readback ACCEPTED (18 tables), R4 PASS 21/21 edges; 50K run `run-6f7c3acb6bc38ae43394b76ff150c378`, 127 s, COMPLETE, readback ACCEPTED (18 tables), R4 PASS 171/171 edges. The graphs are very sparse (55 of 16,801 and 435 of 121,948 mentions accepted by entity resolution). Source: `/home/namkhanh/work/local-scale/VERIFY-REPORT.md` (outside the repository). Emulator report: `emulator-demo-20261124-01/EMULATOR-REPORT.md` (HQ directory). Neither changes the 0 of 3 AWS count.

### Demo status

| Demo | Status | Video link | Evidence still required |
|---|---|---|---|
| Small real Ohio | PENDING (O4 to O10 stopped before compute) | PENDING | Release identity, counts and hashes, Graph and R4 receipts, ingestion and same-request HTTP response, timing and utilization, gross cost, verified video, teardown inventories |
| About 10K real works | PENDING (not started) | PENDING | Same, plus actual work and vector counts and bounded elasticity evidence |
| About 50K real works | PENDING (source preparation only) | PENDING | Same, plus a supported comparison with 10K |

The video link column above reads PENDING for every AWS row. No AWS cluster demo video exists (see Known limitations). Detail per row: [docs/demo-status.md](docs/demo-status.md). Attempts, including failures: [docs/attempt-history.md](docs/attempt-history.md).
- Archived experiment results: none (`reports/experiments/` is empty).
- Resource inventory and cleanup evidence: partial and operator-held; see the checklist (D20).

## Documentation index

[Architecture](docs/architecture.md), [data lineage](docs/data-lineage.md), [runbook](docs/runbook.md), [service limits](docs/service-limits.md), [threat model](docs/threat-model.md), [evaluation](docs/evaluation.md), [demo script](docs/demo-script.md), [demo status](docs/demo-status.md), [attempt history](docs/attempt-history.md), [cost and limits](docs/cost-and-limits.md), [remaining items](docs/remaining-items.md), [entity-resolution deliverable D07](docs/phase-05-entity-resolution-D07.md), [provenance of these drafts](docs/candidate-provenance.md). No separate API reference document exists.

## Known limitations

- 0 of 3 integrated AWS demonstrations completed (small Ohio, fresh 10K, 50K); Ohio attempts O4 to O11 all stopped before compute. No EMR cluster was created. The pipeline is demonstrated only by local and emulator evidence (local-fallback, local-scale and emulator videos), none of which is AWS evidence for the pipeline. See "What was and was not run on AWS" below.
- Held-out entity-resolution scores for the release are pending; the historical Section 8 of the report is scoped to its own freeze.
- No scale or elasticity measurement exists on AWS; no cost analysis from actual bills.
- Fresh-clone reproduction, public-access behavior and dependency acquisition are unverified.
- Phases 6 to 11, 13 and 14 are merged into the local `submission-prep` branch, which is not pushed or tagged. Uncommitted later worktree work is excluded (storageAws, D-30-02 freeze-2, J11 freeze-5, and uncommitted accepted items of phases 8 to 11). No tag exists.
- `sbt check` for the merged tree: [SBT CHECK RESULT FOR FINAL TREE TO BE FILLED].
- The merged storage, rag and services code ran only against local fakes, fixtures and an emulator; nothing was loaded into Neptune, DynamoDB or S3 Vectors on AWS.
- The local 10K and 50K graphs are very sparse and single-machine; the emulator run is not AWS evidence; the local REST query used synthetic fixture data.

## Known limitations / what was and was not run on AWS

Sources: HQ coordination log `phase-routing.md` (entries to 2026-11-24 15:50Z) and the O11 status note `O11-B9-STATUS.md`, both outside this repository. These are operator-recorded statements; raw AWS receipts are not in this repository. The AWS account identifier is intentionally omitted.

- **Demonstrations completed on AWS: 0 of 3** (small Ohio, fresh 10K, 50K). **No EMR cluster was created** in any attempt.
- **O9** (Ohio, genuine AWS): failed before the watchdog ARM stage. The immutable intent was published to S3, but intent admission failed on a hard-coded provider-request cap of 5 where the run's authority carried 24 (an admission defect, since fixed). The create cutoff could not be met, so no further AWS stage ran.
- **O10** (Ohio, genuine AWS, 2026-11-24): ran preclock rebind, immutable intent publication and admission, the ARM plan (independent review APPROVE) and the first real ARM apply (3 resources: role policy, scheduler schedule, CloudWatch alarm). It stopped at the one-shot watchdog acknowledgement observation, which ran about 30 s before the first scheduled invocation's REPORT was queryable. No NAT gateway or cluster was created.
- **O10 retirement:** the ARM schedule and alarm were later retired through an approved delivery plan and apply. The remaining IAM role policy could not be retired because the 60-minute RETIRE financial window closed. As of the last log entry read (15:50Z), that role policy was the only remaining resource.
- **O11** (Ohio, genuine AWS, 2026-11-24): preclock plan and apply ADMITTED, including removal of the O10 residual IAM role policy; intent published and admitted; the watchdog-arm plan was refused by the parent-projection 'inline inventory/order' check. Nothing costly was created and no EMR cluster exists. O12 is in preparation, with no outcome.
- **Deadline:** The instructor granted a 3-day extension (owner report, 2026-11-24); the exact new deadline is not confirmed in this repository.
- **Cost:** measured spend is approximately zero and no actual bill is attached. Cumulative booked ceilings are 38.10 USD against 60 USD gross and a 48 USD stop; these are caps, not costs.
- **Pipeline evidence is local and emulator only:** the local-fallback video, the local-scale video (local 10K and 50K Spark graph runs) and the emulator video. They do not demonstrate AWS EMR, Neptune, DynamoDB, S3 Vectors or a deployed service.
- No elasticity measurement, no cost analysis from an actual bill, and no deployed application exist.

## Deliverable index

[docs/submission-checklist.md](docs/submission-checklist.md) maps D01 to D20 and every other course requirement to paths and marks each DONE, PARTIAL or MISSING. No deliverable is marked DONE.

| ID | Deliverable | Status | Link |
|---|---|---|---|
| D01 | Private Git repository | PARTIAL | this repository |
| D02 | Agentic constitution | PARTIAL | [CLAUDE.md](CLAUDE.md), [docs/agents.md](docs/agents.md), [.claude/](.claude/), [.mcp.json](.mcp.json) |
| D03 | Agent run evidence | PARTIAL (`phase-00` to `phase-14` present) | [docs/agent-runs/](docs/agent-runs/) |
| D04 | Deterministic build | PARTIAL | [build.sbt](build.sbt) |
| D05 | Dataset package | PARTIAL | [datasets/](datasets/) |
| D06 | Hadoop package | PARTIAL | [modules/hadoop/](modules/hadoop/) |
| D07 | Entity-resolution package | PARTIAL | [docs/phase-05-entity-resolution-D07.md](docs/phase-05-entity-resolution-D07.md) |
| D08 | Spark package | PARTIAL | [modules/spark/](modules/spark/) |
| D09 | Storage package | PARTIAL (source and local/emulator tests merged; no real AWS load; storageAws excluded) | [modules/storage/](modules/storage/) |
| D10 | Runtime collaboration-analysis package | PARTIAL (source, prompts and synthetic tests merged; no real LLM claim verification) | [prompts/](prompts/), [modules/rag/](modules/rag/) |
| D11 | Microservices package | PARTIAL (source and synthetic tests merged; none deployed) | [modules/services/](modules/services/) |
| D12 | Terraform package | PARTIAL | [infra/terraform](infra/terraform/README.md), [infra/emr-b2](infra/emr-b2/README.md) |
| D13 | Reproducibility automation package | PARTIAL (committed phase-13 v5 scripts, not replayed; later freezes excluded) | [scripts/](scripts/) |
| D14 | Deployment package | PARTIAL (local deployment-preparation records and scripts merged; no deployment performed, no release manifest) | [scripts/](scripts/), `docs/agent-runs/phase-14` |
| D15 | Experiment package | MISSING in repository | [experiments/](experiments/) |
| D16 | Evaluation package | PARTIAL | [docs/evaluation.md](docs/evaluation.md) |
| D17 | Documentation package | PARTIAL | [Documentation index](#documentation-index) |
| D18 | Final report | PARTIAL | [reports/final-report.md](reports/final-report.md) |
| D19 | Demonstration video | PARTIAL (local only; AWS MISSING) | Section "Final report, video, experiments" |
| D20 | Cleanup evidence | PARTIAL | [docs/attempt-history.md](docs/attempt-history.md) |
