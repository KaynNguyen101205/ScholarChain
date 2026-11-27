# Results, Ohio store-and-query step (observed 2026-11-27 UTC)

Graph run: `run-941471ea7036c3e89b70294d35e29fe3` (EMR run 6). Table and vector bucket: `scholarchain-demo-store-ohio-demo-20261127-06`. Account identifier: `<ACCOUNT_ID>`.

| Quantity | Value |
|---|---|
| Terraform | 4 added, 0 changed, 0 destroyed (plan checksum `e41d1a7ce8d2b7dee288bb3bceefada500876c498d38c033e36c3f7bd585cf76`) |
| DynamoDB items written / counted by scan | 73 / 73 |
| Items by record type | adjacency 28, community summary 5, edge evidence 14, edge summary 14, researcher summary 12 |
| Vectors written, researcher index / community index | 12 / 5 |
| Vectors counted by list, researcher index / community index | 12 / 5 |
| Rejected rows at prepare time | 0 |
| First load attempt | failed before any write (missing `botocore[crt]`), no resources touched |
| Self-retrieval query (full 1,252-character text of `scr1:321850e1735221349d87f265a620f6a8`) | rank 1 is the same researcher, distance 4.41e-06 |
| Ranks 2 and 3 of the same query | distances about 0.935 and 0.936 |
| Embedding | `deterministic-fixture-v1`, 512 dimensions, float32, cosine; not semantic; no Bedrock |
