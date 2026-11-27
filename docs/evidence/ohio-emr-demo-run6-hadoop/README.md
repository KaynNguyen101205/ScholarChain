# Ohio EMR demonstration, run 6 (Hadoop local-runner chain, then Spark, NAT-less network)

**Result: one bounded EMR run completed (observed), with three steps.** On the NAT-less root `infra/emr-b2/demo-nonat` (see run 5 for why), the optional Hadoop step ran first, then Spark `CollabGraphJob`, then the R4 verifier. All three finished `COMPLETED` and the cluster ended on its own (`TERMINATED`, `ALL_STEPS_COMPLETED`).

## What the Hadoop step is, and is not

The seven Hadoop MapReduce runners (DBLP extract, source normalize, identifier, candidate, decision, resolution, graph-candidate export) ran as plain JVM processes on the EMR **primary node** in Hadoop's `LocalJobRunner` mode (`hadoopMode = local-runner-on-emr-master`). They did **not** run distributed on YARN: `modules/hadoop` is written for the local runner and was not changed. The chain used its own small input set (the DBLP real sample and the API pilot files, pinned by sha256) and wrote under `.../outputs/<run id>/hadoop/`. The Spark steps read the same J09/J11 inputs as runs 3 and 5, so the Hadoop output is **not** the input of the Spark steps in this run.

## What ran and what did not

| Part | Where it ran |
|---|---|
| Spark `CollabGraphJob` (graph, communities, bridges, evidence) | **EMR, observed** (this folder) |
| Spark R4 edge-evidence verifier | **EMR, observed** (this folder) |
| Hadoop MapReduce chain (seven runners, local runner on the EMR primary) | **EMR, observed** (this folder), not YARN-distributed |
| REST query services | Not run against this graph; the services use synthetic fixtures |
| Neptune, DynamoDB, S3 Vectors, Bedrock | Not observed on AWS |
| 10K and 50K scale runs | Not run on AWS (local only, see the README) |

## Observed numbers

| Item | Value |
|---|---|
| Cluster | `j-0110700FXRDUZKVXQ2R`, 2026-11-26 about 18:50 to 19:02 CST, `ALL_STEPS_COMPLETED` |
| Plan | 10 resources to add, checksum `366f87381844a3884fab720b70e28751b5011f2093a664f03468bd253713243c`, owner-typed apply |
| Steps (CST) | `demo-hadoop-chain` 18:55:19 to 18:56:35 (1 min 16 s, ran first); `demo-collab-graph` 18:56:35 to 18:59:24 (about 2 min 48 s); `demo-r4-verifier` 18:59:24 to 19:00:45 (about 1 min 20 s) |
| Hadoop chain | `chain-summary.json` status `OK`; seven completion files found; every runner's stdout `outcome=SUCCEEDED` with a COMMITTED line; map input records positive (for example `DblpExtractJob` 10, `GraphCandidateExportJob` 83) |
| Graph run id | `run-941471ea7036c3e89b70294d35e29fe3`, status `COMPLETE` |
| Graph | 12 nodes, 14 edges, total weight 14, one window `1973-2022` |
| Works / mentions | 10 works (10 valid, 0 rejected), 25 mentions (25 valid, 12 accepted, 13 not accepted) |
| Output readback | tables written and read back with 0 differing rows; publication `verified: true`, no unexpected files |
| R4 | `PASS`: 14 of 14 edges verified, 0 failed, 0 orphan evidence keys, 0 violations |
| Outputs read | 367 files, 3,180,507 bytes |
| Evidence check | `scripts/emr-demo-evidence.sh --root demo-nonat --expect-hadoop`: `DEMO PROVEN`, 19 of 19 checks OK |

The Hadoop jars were built on JDK 17 from commit `d50965f` (assembly sha256 `0105ca12fbc5e308826b13ffce88958e13895d5d598534e58160bb028ca01853`, tests jar `374393ab6b48bb140ef98e0c5978d4dfd77cc34301b8a2c3eabfa11865733bc7`) and uploaded by the owner to content-addressed keys. The Spark jar `04f18244...` is unchanged.

## Files

- `EVIDENCE.json`, `hadoop-chain-summary.json`, `private-route-table.json`, `vpc-endpoints.json`, `collab-graph-run-manifest.json`, `r4-verification-summary.json`.

**Redaction.** The AWS account identifier is replaced by `<ACCOUNT_ID>`; this changes the bytes of four files:

| File | SHA-256 of the original | SHA-256 of the copy here |
|---|---|---|
| `EVIDENCE.json` | `2b36ebf4b0ff03e7475341b4806e2fca5ddf1e4a56c97a2e3684005c123dc7b0` | `6c55c6c8a761a521f8bae8296e5d723c1573db78a7f4393d32cd2036b27af341` |
| `private-route-table.json` | `cc9757e9cac70f83f1cba93286fc2bbc958b6871b1d87f56d681cde8de9e07b3` | `9151753d5fe326890ad1d9bd97f60e0525263407b151e44960d5fbb9281b747e` |
| `vpc-endpoints.json` | `d1cef156296a7b9943192ddb7972bfc4a6c65e23c476af023e7750ec124447df` | `1e8adafdc1e6f8f9d7c4c39db584dfb2131da4f29bb61255e9eca9d1306c7a37` |
| `collab-graph-run-manifest.json` | `77af836f4de050e78cf032d4bad45682a9f7a9cace5d785aa2b7157c0f030f46` | `667fbeb7a053015b5a40ab844c939580a52b77e5daebf0fca172a225b1c63f6e` |
| `r4-verification-summary.json` | `7d8d2f02818463ac2adef87fcffbad7565bb2b4de881c8f49a950adf8e5dc7fc` | unchanged |
| `hadoop-chain-summary.json` | `cb5061f8c03c2ce1b46b422905bbccf9b41674b5c441e6f91d35d452c45c288f` | unchanged |

The R4 summary records the original manifest hash, which therefore does not match the redacted copy.

## Not verified

The Hadoop chain was run once; its outputs were checked by the evidence script's status, completion and stdout checks, not compared byte for byte with the local Hadoop run. This does not show distributed MapReduce or any scale. Teardown of the interface endpoints was run by the owner afterwards.

## How to reproduce

Upload the nine content-addressed objects with `scripts/emr-hadoop-upload.sh` (prints commands only), set `enable_hadoop_step = true` and the `hadoop_*` variables in the root, then follow the run 5 procedure with `scripts/emr-demo-evidence.sh --root demo-nonat --expect-hadoop --hadoop-command-file <file>`. Every command that changes AWS needs a human.
