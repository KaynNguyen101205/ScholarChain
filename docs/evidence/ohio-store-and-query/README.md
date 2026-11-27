# Ohio store-and-query step (DynamoDB and S3 Vectors), 2026-11-27 UTC

**Result: observed.** The Spark graph output of EMR run 6 (graph run `run-941471ea7036c3e89b70294d35e29fe3`, see [run 6](../ohio-emr-demo-run6-hadoop/README.md)) was loaded into a new DynamoDB table and a new S3 Vectors bucket with two indexes in `us-east-2`, then read back and queried on AWS. Every apply and the load were typed by the owner; the read-only verification queries were run by the orchestrator session. The AWS account identifier is not reproduced here (`<ACCOUNT_ID>`).

## What was created and loaded

| Item | Observed |
|---|---|
| Root | `infra/emr-b2/demo-store` (DynamoDB table with on-demand billing, one S3 Vectors bucket, indexes `researcher-profile-v1` and `collaboration-community-v1`, 512 dimensions, float32, cosine) |
| Names | table and vector bucket `scholarchain-demo-store-ohio-demo-20261127-06` |
| Plan | 4 to add, 0 to change, 0 to destroy, plan file checksum `e41d1a7ce8d2b7dee288bb3bceefada500876c498d38c033e36c3f7bd585cf76`, owner-typed apply of the saved plan: `Apply complete! Resources: 4 added, 0 changed, 0 destroyed.` |
| Source | the 18 Spark tables of graph run `run-941471ea7036c3e89b70294d35e29fe3` (read from S3, 40 objects, about 246 KB); the prepare step reported these row counts: researcher-metrics 12, coauthor-edges 14, edge-evidence 14, community-summary 5, semantic-summaries 27 |
| DynamoDB items written | **73**: 28 coauthor adjacency, 5 community summary, 14 edge evidence, 14 edge summary, 12 researcher summary; 0 rejected rows at prepare time |
| Vectors written | **12** in `researcher-profile-v1` and **5** in `collaboration-community-v1` (17 in all); "already stored and equal": 0 researcher, 0 community |
| Load command | `scripts/ohio-store-load.py ... --apply` with `--expect-run ohio-demo-20261127-06` and `--expect-graph-run run-941471ea7036c3e89b70294d35e29fe3`; create-only writes; the script verifies the SHA-256 of its four input files first |

## A failed first load attempt (nothing was written)

The first `--apply` stopped with `botocore.exceptions.MissingDependencyException: ... login credential provider requires ... botocore[crt]`. The AWS profile uses `aws login` credentials, which boto3 reads only with the `awscrt` package. The failure happened while creating the session, before any call to DynamoDB or S3 Vectors, so nothing was written. Installing `botocore[crt]` into the virtual environment fixed it, and the second attempt (same command) succeeded. The README of `infra/emr-b2/demo-store` now lists the prerequisite.

## Verification after the load (read-only)

| Check | Observed |
|---|---|
| DynamoDB `scan` with `--select COUNT` | 73 |
| `s3vectors list-vectors`, researcher index | 12 |
| `s3vectors list-vectors`, community index | 5 |
| Sample query (`scripts/ohio-store-query.py --sample --run`) | items returned with `graphRunId` `run-941471ea7036c3e89b70294d35e29fe3`, `mappingPolicyVersion` `researcher-resolution-v1`, `evidenceClass` `REAL_SAMPLE_DERIVED` and a `contentHash`; record types included community summaries, edge items and coauthor adjacency items |
| Vector similarity query with the full 1,252-character text of researcher `scr1:321850e1735221349d87f265a620f6a8` (top 3, researcher index) | first result is that same researcher, distance `4.41e-06`; the next two results are at distances about `0.935` and `0.936` |

The first similarity query did not return the researcher itself because the calling shell had cut the text to 300 characters before passing it, so a different text was embedded. This was an error of the caller and not of the stored data; the query with the full text returned the expected result.

See [results.md](results.md) for the same numbers in one table.

## Limits (read these before citing this step)

- **The vectors are deterministic and not semantic.** Each vector is a hash-based 512-dimension float32 embedding labelled `deterministic-fixture-v1`. No Bedrock model was called. The similarity query shows that storing a vector and finding it again works; it does not show that similar meanings are found.
- Only a stored-and-queried path was shown, from a script run by the owner. **No REST service ran on AWS, Neptune was not used, and Bedrock was not used.** The query script reads the table and the vector indexes directly.
- The input is the small real sample (10 works, 12 nodes, 14 edges). 10K and 50K did not run on AWS.
- The Hadoop step of run 6 ran before the Spark steps in the same cluster, but its output is not the input of the Spark steps or of this load.
- The Python converter and loader reimplement the key design of the Scala converter of branch `storage-loader`; they were not compared byte for byte with it. The Python tests (31 in `scripts/tests/test_ohio_store.py`) are not part of `sbt check`.
- No actual bill was read; the load is 73 small on-demand writes and 17 vectors.
- The table and the vector bucket were still present when this record was written; the owner removes them with a reviewed destroy plan after the screen recording (see the README of `infra/emr-b2/demo-store`). Deletion is not recorded here.
