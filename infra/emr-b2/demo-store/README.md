# Ohio store-and-query demo (DynamoDB + S3 Vectors)

Owner: infra-engineer (this root), scripts under `scripts/ohio-store-*.py`. Status: AUTHORED AND PLANNED
ONLY. Nothing here has been created, loaded or queried against AWS.

## What it shows
The Spark graph tables of an EMR run (for example the 18 Parquet tables of `ohio-demo-20261127-06`)
stored in real AWS services and read back:

- DynamoDB (one PAY_PER_REQUEST table, keys `pk`/`sk`): 73 items for the run-06 sample: 12 researcher
  summaries, 14 edge summaries, 14 edge-evidence rows, 5 community summaries, plus 28 coauthor
  adjacency items (one per edge endpoint, so "coauthors of researcher X" is one Query).
- S3 Vectors (one bucket, two cosine indexes of dimension 512): 12 researcher vectors and 5 community
  vectors.
- DynamoDB items carry graph run id, mapping policy version, mapping run id, evidence class, content
  hash and loader version. Vectors carry `runId`, `textHash`, `embeddingModel` and window years; the
  mapping policy version is in `texts.ndjson` and in the matching DynamoDB items, not in the vector
  metadata (the vector metadata schema has no slot for it).

## Honest limits
- The vectors are DETERMINISTIC FIXTURE vectors (`deterministic-fixture-v1`): a SHA-256 counter hash of
  the text, L2 normalised. They are NOT semantic. Exact text gives distance about 0; a paraphrase
  gives no meaningful ranking. No Bedrock or Titan call is made.
- No Neptune, no REST service, no Lambda, no OpenSearch on AWS. Only DynamoDB and S3 Vectors.
- The researcher ids are opaque hashes (`scr1:...`); the graph tables carry no author names.
- The Python scripts implement the same key design as the Scala converter in `modules/storage`
  (package `graphload`) but are a separate implementation, not compared byte for byte; the
  `contentHash` here is the SHA-256 of sorted compact JSON of the row, which may differ from the Scala
  canonical form. The vectors carry no `textS3Uri`: the texts are not uploaded and `texts.ndjson`
  stays a local file (in the prepare output directory).
- It is not known offline whether the organization's service control policy allows creating these
  resources. DynamoDB and the vector bucket are created in parallel, so a deny on one service can
  leave the other resource created (an empty table or bucket; neither bills while empty). Check the
  console, or run the teardown below, after any failed attempt.
- The Terraform state is LOCAL (no remote backend): back up the local state file of this directory
  right after the create step and do not delete it before the teardown has been verified.

## Files
- `main.tf`: table, vector bucket and two indexes (`researcher-profile-v1`,
  `collaboration-community-v1`, float32, 512, cosine, seven non-filterable keys). Names are
  `scholarchain-demo-store-<demo_run_id>`; the run id is 8 to 39 characters so the name stays within
  63 characters.
- `scripts/ohio-store-prepare.py`: Parquet to NDJSON files and `load-report.json` (with the sha256 of
  the four data files). `scripts/ohio-store-load.py`: dry run by default. `scripts/ohio-store-query.py`:
  plan-only without `--run`. `scripts/tests/test_ohio_store.py`: offline tests.

## Owner-typed commands
Run from the repository root with `AWS_PROFILE=scholarchain-ohio AWS_REGION=us-east-2` exported. Cost:
well under 1 US dollar in total (73 small on-demand writes, 17 vectors, a few reads); nothing bills
while empty.

1. One time: `python3 -m venv ~/venv-ohio-store && ~/venv-ohio-store/bin/pip install pyarrow boto3 'botocore[crt]'`
   (`botocore[crt]` is required when the AWS profile uses `aws login` credentials: without it boto3 stops with
   `MissingDependencyException ... login credential provider ... botocore[crt]` before any AWS resource call; observed on the first load attempt, nothing was written)
2. Download (read-only): `aws s3 cp --recursive s3://scholarchain-b2-123456789012-us-east-2/runs/ohio-o3-20261123-01/working/outputs/ohio-demo-20261127-06/graph/run=run-941471ea7036c3e89b70294d35e29fe3 ~/graph06 --profile scholarchain-ohio --region us-east-2`
3. Prepare (offline): `~/venv-ohio-store/bin/python scripts/ohio-store-prepare.py --graph-dir ~/graph06 --out-dir ~/store06`
   Expect 73 items, 12 and 5 vectors, 0 rejected (observed by the author on the run-06 tables; a Parquet column of decimal, timestamp or binary type would make that table's rows rejected, and prepare then exits non-zero, which fails safe). `texts.ndjson` is written to `~/store06`.
4. Dry run (no AWS call): `~/venv-ohio-store/bin/python scripts/ohio-store-load.py --data-dir ~/store06 --table scholarchain-demo-store-ohio-demo-20261127-06 --vector-bucket scholarchain-demo-store-ohio-demo-20261127-06 --expect-run ohio-demo-20261127-06 --expect-graph-run run-941471ea7036c3e89b70294d35e29fe3`
5. Create the resources, from `infra/emr-b2/demo-store`:
   - `cp variables.tfvars.example demo.auto.tfvars` and edit the run id to `ohio-demo-20261127-06`
   - `terraform init -input=false -plugin-dir=/home/namkhanh/ScholarChain/infra/emr-b2/demo-nonat/.terraform/providers`
     (the provider is not downloaded: init uses the cached provider of the demo-nonat root, as that
     root's README does)
   - `terraform plan -input=false -out=demo.tfplan`
   - `sha256sum demo.tfplan` and `terraform show demo.tfplan | grep '^Plan:'`; the last line must read
     `Plan: 4 to add, 0 to change, 0 to destroy.` (the author's plan file checksum was
     `e41d1a7ce8d2b7dee288bb3bceefada500876c498d38c033e36c3f7bd585cf76`; a re-plan gives a different
     value, so compare the plan text, not only the checksum)
   - run the saved plan: `terraform apply demo.tfplan`
   - back up the local state file of this directory to a safe place: `cp terraform.tfstate ~/demo-store-06.tfstate.bak`
   - return to the repository root before step 6 (`cd ../..`), because steps 6 and 7 use relative `scripts/` paths
6. Load (writes; after any failure run the same command again, it skips what is already stored):
   `~/venv-ohio-store/bin/python scripts/ohio-store-load.py --data-dir ~/store06 --table scholarchain-demo-store-ohio-demo-20261127-06 --vector-bucket scholarchain-demo-store-ohio-demo-20261127-06 --expect-run ohio-demo-20261127-06 --expect-graph-run run-941471ea7036c3e89b70294d35e29fe3 --apply`
   It checks the sha256 of the four data files, the run ids and the vectors, derives the names from
   `--expect-run`, writes each item with `attribute_not_exists(pk) AND attribute_not_exists(sk)`,
   inspects the vectors first (an equal stored vector is skipped, a different one aborts before any
   write) and puts only the missing vectors in batches of at most 25. A partial failure (index 1
   written, index 2 failed) is recovered by running the same command again.
7. Query: `~/venv-ohio-store/bin/python scripts/ohio-store-query.py --table scholarchain-demo-store-ohio-demo-20261127-06 --vector-bucket scholarchain-demo-store-ohio-demo-20261127-06 --run-id run-941471ea7036c3e89b70294d35e29fe3 --sample --run`,
   then `--researcher <id> --run`, `--edge <id> --run`, `--similar-text "<exact text from texts.ndjson>" --run`
   (`--top-k` 1 to 30, `--index researcher-profile-v1` or `collaboration-community-v1`).
8. Teardown with a reviewed plan, not an auto-approved one, from `infra/emr-b2/demo-store`:
   - write the teardown plan: `terraform plan -destroy -input=false -out=teardown.tfplan`
   - check `terraform show teardown.tfplan | grep '^Plan:'` reads `Plan: 0 to add, 0 to change, 4 to destroy.`
   - run the saved teardown plan: `terraform apply teardown.tfplan` (irreversible: the table with its items and the vector bucket with all loaded vectors are deleted, `force_destroy = true`)
   - keep the local state file until the table and the vector bucket are verified gone.

## Not verified
- Creation, the load and the queries were never run against AWS. The `s3vectors` calls (`put_vectors`,
  `get_vectors`, `query_vectors`) were exercised only against recording fakes that assume the
  documented response shapes.
- Whether S3 Vectors accepts the colon and slash characters of the vector ids.
- Whether `get_vectors` returns non-filterable metadata (the re-run skip relies on `textHash` and
  `runId` being returned).
