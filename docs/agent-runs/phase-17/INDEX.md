# Phase 17 (course numbering): documentation, final review and release, retrospective evidence index

**Written 2026-11-28 as a present-day index.** It is not a historical work order, review or approval, and it invents none. The course text is Phase 17 in the course project README (documentation list, final gate, release manifest). The internal HQ labels "P17" and similar in coordination records are unrelated to this course phase number.
Sources and SHA-256: [SOURCES.sha256](SOURCES.sha256). Paths marked "patch file 2 or 3" exist after the patches are applied in order. Hashes of documents that change after this index was written are re-stated when the final patch is exported.

## Required documents against what exists

| Required by the course | Where | State |
|---|---|---|
| README with name, e-mail, summary, architecture, commands, deployment path, data-run path, query | `README.md` | exists; the commands were not all replayed (see the gate below) |
| architecture, data lineage, threat model, service limits, runbook | `docs/architecture.md`, `docs/data-lineage.md`, `docs/threat-model.md`, `docs/service-limits.md`, `docs/runbook.md` | exist; not re-read for this index, so not re-verified |
| `docs/agents.md` referenced, not rewritten | `docs/agents.md` | untouched here; changes to constitutional files are in `controlled-files.patch` for the owner |
| evaluation with methods, pointers, tables, uncertainty | `docs/evaluation.md` (with a dated update block) | partial: see the Phase 16 index for what is missing |
| final report | `reports/final-report.md` | exists with 25 sections; sections 17, 18, 20, 21 and 25 carry dated 2026-11-28 update blocks above their older text |
| demo script | `docs/demo-script.md` | lists the three AWS videos as PENDING |
| API reference | `docs/api-reference.md` | exists (Scala routes and the Ohio Python gateway) |
| complete deliverable index | `docs/d01-d20-status.md` | exists; every row is PARTIAL or MISSING except D04 |

## Final gate of the course

| Gate item | State on 2026-11-28 | Evidence |
|---|---|---|
| `sbt clean check` succeeds from a clean checkout | met on a scratch clone of the merged patches (exit 0, 81 commits, nine projects, 53:53); not on the owner's pushed tree | `docs/evidence/sbt-clean-check-20261128.md` and the gzipped log |
| Terraform validates; the archived plan matches the deployed or documented final state | partly: plan summaries with transcript hashes for the EMR demo root; `infra/terraform` and `infra/terraform/runtime` have no provider-backed plan and no security scan | `docs/evidence/terraform-plans.md` |
| README commands replayed | **not met** | none |
| The bounded pipeline can be rerun | met for the Ohio driver (runs 21 and 23, and run 25 onward when recorded); not through the nine automation scripts | `docs/agent-runs/phase-14/ohio-e2e-20261127/` (patch file 2) |
| Query and evidence examples work | met on the Ohio gateway against real retained items (30-question offline benchmark) and in the REST demo of run 23 | `experiments/benchmark/`, `rest-demo.txt` of run 23 (outside the repository; hash in the Phase 15 manifest) |
| Final reviewer returns APPROVE | **not met and not claimed**: no independent final read-only review of the whole repository exists | none |
| Cleanup script rehearsed in a safe environment | **not met**: the cleanup script has no delete command; a read-only inventory script exists and the "before" inventory is recorded; there is no "after" inventory | `docs/evidence/ohio-inventory-before-20261128.txt` |
| Release manifest complete | **not met**: draft with the check result filled; final commit, artifact checksums, image digests (no image was built or deployed) and the video links are pending | `reports/deployments/release-manifest.json` |

## Components not deployed (stated so the manifest cannot be read as a deployment)

No container image was built or pushed, no ECS service, SQS queue, Neptune database cluster, OpenSearch domain or Step Functions workflow was deployed. The demonstrations used one EMR node, DynamoDB, S3 Vectors, a Neptune Analytics graph (removed after each run) and a Python gateway run locally over the real stores.

## Videos

The three recordings (small Ohio, about 10K, about 50K) are produced per run by `finish_run.py` from that run's own log and report, with narration generated from the same report. A video is listed in `docs/demo-script.md` only after its file hash, playback check and narration exist. Tools and runbook: `/home/namkhanh/work/video-kit/` and `/home/namkhanh/work/RUNBOOK-VIDEO-RUNS.md` (outside the repository; hashes in the manifest). **Status at the time of writing: none verified.**

## Documentation links

Relative links of the Markdown documents were checked on the tree with all patches applied in order; the result is in `docs/agent-runs/phase-17/link-check.txt` once that check has run on the final export.
