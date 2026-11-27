# Ohio embedding providers (Voyage, local, Bedrock, deterministic)

The store's original vectors are `deterministic-fixture-v1` hash vectors (not semantic). This step adds
**provider-specific semantic embeddings** in NEW S3 Vectors indexes of the same per-run bucket, behind one small
interface (`scripts/ohio_embed_providers.py`). The Bedrock path stays implemented and configurable.

## Why not only Bedrock
In this account Amazon Bedrock embeddings cannot be called in `us-east-2`. Observed applied quotas:

| Quota | Code | Applied | Adjustable |
|---|---|---|---|
| Titan Text Embeddings V2, on-demand requests per minute | L-26C560CE | 0 | no |
| Titan Text Embeddings V2, on-demand tokens per minute | L-DE641971 | 0 | no |
| Cohere Embed V4, global cross-region requests per minute | L-7089DC7D | 0 | yes (increase to the default 2000 requested) |
| Cohere Embed V4, global cross-region tokens per minute | L-02DFBB76 | 0 | yes (increase to the default 300000 requested) |
| Cohere Embed V4, tokens per day | L-795ADAB0 | 0 | no |

A real call of `amazon.titan-embed-text-v2:0` returned `ThrottlingException` (HTTP 429). Support case ids: `<fill in>`.
Course instructor approval (Teams thread, 2026-11-19 and 2026-11-27) for students with Bedrock quota denials:
Voyage AI (`voyage-4-lite`) for embeddings and the Anthropic API directly for synthesis, provided that the Bedrock
integration stays configurable, models, configurations and costs are documented, the other required components stay on
AWS, external costs are reported separately, no keys are committed, and the total stays within the $25 budget.

## Providers
| `--provider` | Model (default) | Dimension | Where the text goes | Needs |
|---|---|---|---|---|
| `voyage` | `voyage-4-lite` | 512 (`output_dimension`; allowed 256, 512, 1024, 2048) | to `api.voyageai.com` (external service) | `VOYAGE_API_KEY` in the environment |
| `local` | `BAAI/bge-small-en-v1.5` (fastembed, ONNX) | 384 (fixed per model) | stays on this machine | `pip install fastembed`; 65 MB model download on first use |
| `bedrock` | `amazon.titan-embed-text-v2:0` (also `global.cohere.embed-v4:0`) | 512 | to Amazon Bedrock | a Bedrock quota above 0 (currently blocked) |
| `deterministic` | `deterministic-fixture-v1` | 512 | stays on this machine | nothing (already loaded by `ohio-store-load.py`) |

Every provider validates the vector count, the dimension and finiteness, and L2 normalises the output. The index tag
comes from the model (`voyage4lite`, `bgesmall`, `titanv2`, `cohere4`); the indexes are
`researcher-profile-<tag>-v1` and `collaboration-community-<tag>-v1`.

Sources: Voyage embeddings API https://docs.voyageai.com/reference/embeddings-api, models and dimensions
https://docs.voyageai.com/docs/embeddings, pricing https://docs.voyageai.com/docs/pricing, rate limits
https://docs.voyageai.com/docs/rate-limits; AWS Titan Text Embeddings
https://docs.aws.amazon.com/bedrock/latest/userguide/model-parameters-titan-embed-text.html; AWS Cohere Embed v4
https://docs.aws.amazon.com/bedrock/latest/userguide/model-parameters-embed-v4.html.

## Owner-typed commands
Run from the repository root with `AWS_PROFILE=scholarchain-ohio AWS_REGION=us-east-2` exported. The data directory is
the one prepared for the store step (it holds `texts.ndjson` and `load-report.json`).

1. One time: `/home/namkhanh/work/ohio-store/venv/bin/pip install fastembed` (only for `--provider local`; `boto3` and `awscrt` are
   already there).
2. Create the new indexes, from `infra/emr-b2/demo-embed`:
   - `cp variables.tfvars.example demo.auto.tfvars`, then edit `demo_run_id` and keep only the tags you will load
   - `terraform init -input=false -plugin-dir=/home/namkhanh/ScholarChain/infra/emr-b2/demo-nonat/.terraform/providers`
   - `terraform plan -input=false -out=embed.tfplan`
   - `sha256sum embed.tfplan` and `terraform show embed.tfplan | grep '^Plan:'` (two indexes per tag, for example
     `Plan: 4 to add, 0 to change, 0 to destroy.`)
   - run the saved plan: `terraform apply embed.tfplan`, then `cp terraform.tfstate ~/demo-embed.tfstate.bak`
   - return to the repository root.
3. Dry run (no AWS, network or model call, no key needed):
   `/home/namkhanh/work/ohio-store/venv/bin/python scripts/ohio-embed-load.py --data-dir /home/namkhanh/work/ohio-store/store06-final --vector-bucket scholarchain-demo-store-ohio-demo-20261127-06 --provider voyage --expect-run ohio-demo-20261127-06 --expect-graph-run run-941471ea7036c3e89b70294d35e29fe3`
4. Voyage key, without putting it in history or a file: `read -s VOYAGE_API_KEY; export VOYAGE_API_KEY` (type the key,
   press Enter). Never paste it into a command line or the repository.
5. Load (writes; re-running skips equal vectors and aborts on a different one):
   same command as step 3 plus `--apply` (use `--provider local` for the local model). The usage record (provider,
   model, calls, tokens, estimated USD at list price) is written to `embed-report-<tag>.json` in the data directory.
6. Query (plan only without `--run`; embeds the question with the same provider):
   `/home/namkhanh/work/ohio-store/venv/bin/python scripts/ohio-embed-query.py --vector-bucket scholarchain-demo-store-ohio-demo-20261127-06 --run-id run-941471ea7036c3e89b70294d35e29fe3 --provider voyage --question "researchers with many coauthors" --table scholarchain-demo-store-ohio-demo-20261127-06 --run`
7. Teardown of the new indexes only, from `infra/emr-b2/demo-embed`:
   `terraform plan -destroy -input=false -out=teardown.tfplan`; check `terraform show teardown.tfplan | grep '^Plan:'`
   reads `0 to add, 0 to change, N to destroy` with N equal to two indexes per tag; then run the saved plan
   `terraform apply teardown.tfplan`. The bucket, the table and the original indexes are not in this state.

## Costs (record real values here, separately)
| Item | Basis | Expected | Observed |
|---|---|---|---|
| Voyage `voyage-4-lite` | $0.02 per million tokens; first 200 million tokens free; about 4,000 tokens for the 17 texts plus a few queries | about $0 (free tier) | `<fill from embed-report-voyage4lite.json>` |
| Local model | runs on this machine | $0 | $0 |
| AWS Bedrock | blocked (quota 0) | $0 | $0 |
| AWS S3 Vectors, DynamoDB | a few dozen small writes and reads, empty indexes cost nothing | well under $1 | `<fill from the AWS bill>` |
| Anthropic API (synthesis) | not used by this step | | `<record separately>` |

Total across AWS, Voyage and Anthropic must stay within the $25 course limit.

## Honest limits
- The 17 texts describe **numeric graph summaries** only (counts of works and coauthors, community sizes). They hold
  no titles or names, so semantic ranking is weak. Observed with the local model: for "researchers with many
  coauthors" the top three were all researchers with 4 coauthors, but their distances were 0.186 to 0.188 (almost
  flat); for "no coauthors" the top two had 0 coauthors and the third had 2. The deterministic fixture ranked the
  same queries at random. Titles exist in the J01 `works` export, not in the graph tables; embedding them per
  researcher would carry real topical meaning, but that join is not built or verified here.
- The `local` provider computes vectors **off AWS**, on the machine that runs the script. S3 Vectors only stores and
  searches them.
- `voyage` sends the text to an external service. These texts are summaries derived from public data and hold no
  secrets. The key is read only from the environment, is never logged, stored or put into an error message, and
  never appears in the usage record.
- Nothing here has been called against Voyage or Bedrock. The tests use fakes that assume the documented response
  shapes. Live S3 Vectors `get_index`, `put_vectors` and `query_vectors` shapes are also unverified.
- A model name or dimension that a provider does not support is refused before any call.
