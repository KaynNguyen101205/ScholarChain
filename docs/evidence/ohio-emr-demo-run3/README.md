# Ohio EMR demonstration, run 3 (small real sample, Spark only)

**Result: one bounded EMR run completed (observed).** Spark `CollabGraphJob` and then the R4 verifier ran on a real Amazon EMR 7.14.0 cluster in `us-east-2` (3 x m5.xlarge, Spark `3.5.8-amzn-0`, Scala 2.12.18, Java 17) and both steps finished `COMPLETED`. The cluster then ended on its own (`TERMINATED`, reason `ALL_STEPS_COMPLETED`), and the owner removed the temporary network resources by running the root's teardown.

This is **one of the three** AWS demonstrations the owner planned (small Ohio, about 10K works, about 50K works). The 10K and 50K runs have **not** been run on AWS; the local 10K and 50K runs in the README are local only.

## What ran and what did not

| Part | Where it ran |
|---|---|
| Spark `CollabGraphJob` (graph, communities, bridges, evidence) | **EMR, observed** (this folder) |
| Spark R4 edge-evidence verifier | **EMR, observed** (this folder) |
| Hadoop MapReduce parsing and entity resolution | Local only (no Hadoop MapReduce job ran on EMR) |
| REST query services | Not run against this graph; the services use synthetic fixtures |
| Neptune, DynamoDB, S3 Vectors, Bedrock | Not observed on AWS |

## Observed numbers (`collab-graph-run-manifest.json`, `r4-verification-summary.json`)

| Item | Value |
|---|---|
| Graph run id | `run-496649061ce9fa5ad3588939d244e2ab`, status `COMPLETE`, evidence class `REAL_SAMPLE_DERIVED` |
| Input | one J09 export of the real DBLP sample (`run-3eb2dddd506debf1009dd2bdc2d3250b`, snapshot `dblp-2026-10-03`) with resolution run `run-5c8846c077e72153036a3368fc34847d` |
| Works / mentions | 10 works (10 valid, 0 rejected), 25 mentions (25 valid, 12 accepted, 13 not accepted) |
| Graph | 12 nodes, 14 edges, total weight 14, one window `1973-2022` |
| Output tables | 18 tables written, all 18 read back with 0 differing rows; publication `verified: true` |
| R4 | `PASS`: 14 of 14 edges verified, 0 failed, 0 orphan evidence keys, 0 violations |
| Step times (CST, 2026-11-26) | graph step 17:02:59 to 17:05:47 (about 2 min 48 s); R4 step 17:05:47 to 17:07:09 (about 1 min 22 s) |
| Evidence check | `scripts/emr-demo-evidence.sh`: `DEMO PROVEN`, 11 of 11 checks OK (`EVIDENCE.json`) |

These counts equal the numbers of the small local sample run in `docs/demo-status.md` (10 works, 12 nodes, 14 edges, R4 14 of 14). Equal counts do not by themselves establish that the input bytes are identical; that comparison was not made. The graph is very small and sparse, so the run shows that the pipeline runs on EMR, not scale or performance.

## Files

- `EVIDENCE.json`: output of `scripts/emr-demo-evidence.sh` (redacted).
- `collab-graph-run-manifest.json`, `r4-verification-summary.json`: the two result files read from the run's S3 output.

**Redaction.** The AWS account identifier is replaced by `<ACCOUNT_ID>` (it also occurs inside the bucket name). Redaction changes the bytes of two files:

| File | SHA-256 of the original | SHA-256 of the copy here |
|---|---|---|
| `EVIDENCE.json` | `bc6ffb5b70bba9fe5e89e4094572851ec21d538796217d6c28c8234c9b58493c` | `6d6f79fa43fc903288aeb75aafa562ada77f356de452c0961617aea89a3f0b31` |
| `collab-graph-run-manifest.json` | `6541f1f1eb01cf7daecc75152e9487985cb9bdc8f69edc05c835c7bc487832cc` | `42bcabaee0f4049de096e7572b093af6660965052264677c2cd26cbaa5d6bf7b` |
| `r4-verification-summary.json` | `766544f0aa0e9d8a24db71d352a16a372ff8116b808673a92143def6d5814748` | unchanged |

The R4 summary records the original manifest hash (`sha256:6541f1f1...`), which therefore does not match the redacted copy.

## History of this root: two failed runs before the completed one

All three runs used the same root with a fresh `demo_run_id` each time; the owner typed every provisioning and teardown command.

| Run | Outcome | Cause (observed in the driver logs) and fix |
|---|---|---|
| 1 (`ohio-demo-20261127-01`) | Graph step failed after 60 s; cluster ended by design | The job refused to start: `FILE_NAME_ENCODING_UNSUPPORTED: sun.jnu.encoding is ANSI_X3.4-1968, not UTF-8`. Fix: `LC_ALL` and `LANG` set to `C.UTF-8` for the submit client, the application master and the executors. |
| 2 (`ohio-demo-20261127-02`) | Graph step failed after 246 s | Spark `INTERNAL_ERROR: Failure when resolving conflicting references in Join` at `GraphAlgorithms.bridges` on EMR Spark. Fix: the join inputs are re-projected so the two sides do not share attribute ids (58 USING joins wrapped, see the Spark commit "make bridges and other USING joins unambiguous for EMR Spark"), and a new jar was uploaded. The local Spark accepted the old form, so the local tests do not reproduce the failure. |
| 3 (`ohio-demo-20261127-03`) | Both steps completed, `DEMO PROVEN` | This folder. |

Cost: no bill exists. The estimate for one full run is under about 1 USD (3 x m5.xlarge for about 15 minutes, plus a temporary NAT gateway and Elastic IP); the three runs together are estimated at a few USD. Earlier attempts O4 to O33 are summarized in the README (the O-line used a different, scheduler-based stop design that an organization policy blocked in O33).

## How to reproduce

The root is `infra/emr-b2/demo-single` (its `README.md` has the stop design, cost bounds and teardown). Summary, every cloud-changing command typed by a human:

1. Upload the pinned Spark assembly jar to its content-addressed key (the root's `locals.tf` names it).
2. `scripts/emr-demo-preflight.sh --demo-run-id <fresh id> --tfvars <file>` (read-only checks).
3. Run the plan with `-out`, verify account, Region, resource count and checksum, then the human-typed provisioning command.
4. Hard stop 60 minutes after provisioning starts: the owner-typed EMR stop command by cluster id (the root prints it).
5. `scripts/emr-demo-evidence.sh --cluster-id <id> --demo-run-id <id>` writes `EVIDENCE.json`.
6. Run the root's teardown immediately (the NAT gateway and Elastic IP bill until then).

Every command that changes AWS needs a human, as the project rules require.
