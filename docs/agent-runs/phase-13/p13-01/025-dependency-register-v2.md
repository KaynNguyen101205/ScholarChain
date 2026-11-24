# Record 025 — P13-01 dependency register v2 (supersedes record 002) and erratum

- Date: 2026-11-14. Author: orchestrator. The basis is the candidate v4 scripts, records 004–024, and read-only inspection of the local Git objects.
- Status vocabulary:
  - **READY**: consumable now.
  - **LOCAL-ONLY**: present on an unmerged, unpushed local branch. It is a contract only.
  - **UNPUBLISHED**: no producer artifact exists.
  - **MISSING-TOOL**: needs a human decision about installation.
  - **BLOCKED-HD-1**: an operator entry point that may not be run.
- No revision is guessed. Full SHAs are taken from `git rev-parse`.

| # | Consumer | Producer | Exact artifact / contract | Revision or UNPUBLISHED | Rerun command | Status |
|---|---|---|---|---|---|---|
| D-01 | `check.sh` (sbt gate) | build-engineer | `check` alias, `build.sbt` `a50cd18e74671394c64fe211ce2b207bd4e22f9920e1697aa9a1641334388289` | `234cc8ccafaa29a6a35791bcc91c0465b687d8df` | `bash scripts/check.sh` | READY. Real `sbt check` passed in the v3 replay (record 021): 6,463 tests, core and core212 1,737 each, 0 CANCELED. **BF-1 is OPEN** (D-24). |
| D-02 | `check.sh` (constitution) | factory-engineer | `.claude/hooks/validate-agent-files.sh`, `test-guard.sh` + fixtures | `234cc8c…` | `bash scripts/check.sh --subset static` | READY. PASS in every run; guard fixtures pass=2406. `CLAUDE_PROJECT_DIR` is pinned to the root. |
| D-03 | `check.sh` (shell lint) | human (install) | `shellcheck` | none | `bash scripts/check.sh` | MISSING-TOOL. Reported `SHELLCHECK=PENDING`, so full check is `INCOMPLETE`. |
| D-04 | `check.sh` (secret scan) | human (install) | `gitleaks` (expected) | none | `bash scripts/check.sh` | MISSING-TOOL. Reported `SECRET_SCAN=PENDING`. |
| D-05 | `check.sh` (terraform fmt/validate) | infra-engineer (Phase 12) | `infra/terraform/environments/*` | UNPUBLISHED (Phase 12 has a design only; no outputs in the supplied handoff) | `bash scripts/check.sh` | Waiting. Reported `TERRAFORM=PENDING(D-05)`. |
| D-06 | `package.sh` (job jars) | build-engineer | `packageJobs` → `hadoop/assembly` (Scala 3, `core`) and `sparkAnalytics/assembly` (Scala 2.12, `core212`) | `234cc8c…` | `bash scripts/package.sh` | READY. Jars hadoop `f59ea0a40760c8e0f694695415ad50ee2f80a20e7f6be5a7bc2363dab81e5045` and spark `f557854743dc1152e0a8425b59281870c4306f0353608ab7c15c1aeff716a3db`, byte-identical in the baseline, worktree, and v2/v3 replays. |
| D-07 | `run-bounded-pipeline.sh` (Hadoop step) | hadoop-engineer | Hadoop job entry point | UNPUBLISHED at `234cc8c` | n/a | Waiting. BLOCKED-HD-1 for execution. |
| D-08 | `run-bounded-pipeline.sh` (Spark step) | spark-engineer | Spark jobs with an entry point | LOCAL-ONLY: `49a5297f29abff9141c274c8c4ea14fe6b08b320` (phase-06-local-prep), `4519e21…` (integration) | n/a | Waiting |
| D-09 | `run-bounded-pipeline.sh` (ER) | entity-resolution-engineer / domain-engineer | Accepted ER policy and run outputs | Phase 5 OPEN | n/a | Waiting. P13 does not touch Phase 5. |
| D-10 | `run-bounded-pipeline.sh` (snapshot) | dataset-engineer | `datasets/dataset-manifest.yaml` | `234cc8c…` | n/a | READY for reading. No acquisition is authorized. |
| D-11 | `run-bounded-pipeline.sh` (cluster) | infra-engineer (Phase 12) | EMR / S3 / IAM outputs | UNPUBLISHED | n/a | Waiting. Output names are PROPOSED only (record 006 §3). |
| D-12 | `package.sh` (service image) | service-engineer + build-engineer | Per-unit image packaging (P10 D-PKG) | LOCAL-ONLY: P10-L1 `632801a496f85dbc75b46c9ab3a3a53ffc7627e4` has three main classes and no packaging task | `bash scripts/package.sh` | Waiting. Reported `SERVICE_IMAGE=PENDING(D-12)`, exit 3. |
| D-13 | `package.sh` / `deploy.sh` (registry digest) | Phase 12 → Phase 14 | ECR repository output; pushed digest | UNPUBLISHED | n/a | Waiting. `LOCAL_IMAGE_ID` is never treated as a digest. |
| D-14 | `plan.sh` | infra-engineer (Phase 12) | Per-environment root module, backend, outputs | UNPUBLISHED | `bash scripts/plan.sh --env <env> --account-id <id> --region <r> [--dry-run]` | Waiting. Exit 3 `PENDING(D-14)`. The archive reports `MISSING plan-summary`. |
| D-15 | `plan.sh` / `deploy.sh` | human | Account ID, Region, environment names, profile names | UNPUBLISHED | n/a | Waiting (Phase 14) |
| D-16 | `deploy.sh`, `rollback.sh`, `cleanup.sh`, pipeline, experiment | human ratification | `scholarchain-approval-v1` (`scripts/lib/approval-record-v1.schema.json`), which binds `recordDigest` (canonical JSON without `provenance.evidence`), source commit, plan, plan-meta and package digests, context, scope, cost bounds and provenance | PROPOSED in candidate v4. Not ratified. | validator tests in `tests/scripts/validators_test.py` | **Awaiting HD-3 ratification.** It is binding and tamper evidence, not authentication (record 011 §2). An open human decision: the strict evidence-path rule, under which the approval JSON lives outside the repo. |
| D-17 | `deploy.sh` / `rollback.sh` | infra-engineer (Phase 12) | ECS cluster/service outputs | UNPUBLISHED (PROPOSED `ecs_cluster_name`, `ecs_service_names_csv`) | n/a | Waiting |
| D-18 | `smoke-test.sh` (contract) | service-engineer (P10-L1) | Routes, selectors and headers per P10 record 027 §6 (blob `cbf41835dbf11c873b94baee8fd06be55522717a565ca93328c993ed70fd05d4`); `p10_p9_runs_total{unit="query-api"}` | LOCAL-ONLY `632801a…` (P10 accepted locally; AD-1 approved locally per memory) | runner `p10-fixture-smoke.sh` + `smoke-test.sh --label LOCAL_FIXTURE …` (record 024 §2 step 6) | READY for **fixture loopback only**. Exit 0 in runs 2–7 and in the v2/v3 replays against the actual P10 units. |
| D-19 | `smoke-test.sh` (real) | Phase 12 → deploy-engineer | Per-service HTTPS base URLs, approved auth (D-AUTH), readiness expectations, release smoke data, deployed P9-count observation | UNPUBLISHED | `smoke-test.sh --label REAL_INTEGRATED …` | Waiting. Without a deployed metrics URL, P9-count is PENDING. No deployed verification is claimed. |
| D-20 | `run-experiment.sh` | experiment-engineer + human | Approved experiment manifest | UNPUBLISHED | `run-experiment.sh --manifest <m> --mode validate` | Waiting. Fixture validate passes; live exits 3. |
| D-21 | `archive-evidence.sh` | each producer | Test reports, plan checksum, digests, run manifests, metrics | Partial (local evidence only) | `archive-evidence.sh --spec … ; --verify …` | Partial. Missing items are listed as MISSING. |
| D-22 | `archive-evidence.sh` / `cleanup.sh` | instructor/human | Approved archival location | UNPUBLISHED | n/a | Waiting |
| D-23 | `cleanup.sh` | infra-engineer (Phase 12) | Resource inventory, deletion protection, retention | UNPUBLISHED | preview only (human invocation) | Waiting. BLOCKED-HD-1. |
| D-24 | `check.sh` (sbt gate stability) | hadoop-engineer | Repair of `LocalRunSupervisor.scala:49-58` (wait and exit-code race; record 005) | UNPUBLISHED (diagnosed, not repaired) | `sbt -java-home … "hadoop/testOnly scholarchain.adversarial.hadoop.DblpProcessAdversarialSpec"`, then `bash scripts/check.sh` | **OPEN.** It can fail any `sbt check` at roughly 2 in 10,000 spawns. It did not recur in the 4 full runs observed here. |
| D-25 | D-5 binding packaging (design only) | storage-engineer (P7) | `IndexBindingV2` canonical bytes, locator `vector-index-bindings/v2/bucket=<b>/index=<i>/binding.json`, pin `run-targets-v2.bindings[].bindingSha256` (`sha256:<hex>` over raw bytes) | LOCAL-ONLY `1581466181be4eac23bd164497bdb3dd8c1800d6` (accepted locally, not on origin/main). No main-source renderer. | n/a | **NOT IMPLEMENTED (design only).** See the chat consultation reply and record 006 §6. |
| D-26 | D-5 binding values | rag/storage-engineer (P8) | `generation{logicalIndex,fingerprintId}`, `modelFingerprint` (`efp1-`), `embeddingModel`, `embeddingConfigRevision` | LOCAL-ONLY seam `3fba7b012be5c8cd7f4ec4578511fa4d8d397a36`, "not an accepted integration contract" | n/a | Waiting |
| D-27 | D-5 binding targets | infra-engineer (Phase 12) | Vector bucket, physical index names and definitions, rag bucket/prefix, IAM | UNPUBLISHED | n/a | Waiting |
| D-28 | D-5 publication | human → deploy-engineer (Phase 14) | Authorized create-only publication, read back and digest compared | not authorized | n/a | Waiting |
| D-29 | `check.sh` full verdict | human | Install decision for shellcheck and gitleaks (D-03, D-04) | none | `bash scripts/check.sh` | Until decided, `FULL_PASS` is impossible by design (HD-2). |

## Erratum (orchestrator records)

- **Record 007 §3, "Run 2 … runner SHA-256 `82dea8650f10a8a4f8cc3980af24f4d4ad07ad2c71895b30be9faee53a2242ed`", is wrong.** The transcripts themselves show the correct mapping:
  - `82dea865…` is the **defective run-1** runner.
  - The fixed runner, used for runs 2–7 and inside both replays, is **`cfba635d2a46d76f9bc0645df380b196116d75c213ad3ddef0704af5c6d2a5e5`**. Its file mtime is 09:03:52Z, and run 2 started at 09:04:01Z.
  - Runs 5–7 did not print a runner hash. The file has not been modified since 09:03:52Z.
- **Records 008 §2 and 011 §4 say the smoke runs used "the same runner".** That remains true, and the runner is `cfba635d…`.
- Record 007 itself is left as written, so the original evidence text is preserved.
- Record 024 has been corrected.
