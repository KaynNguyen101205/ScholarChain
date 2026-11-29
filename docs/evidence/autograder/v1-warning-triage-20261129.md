# V1 warnings V01 and A01: what the flagged lines are (2026-11-29)

V1 (self-check 1.0.8, `selfcheck-nnguy102.csv`) reports both as warnings. Each flagged place was opened and read on 2026-11-29. Nothing was changed in the code.

## V01: hard-coded buckets, ARNs, account IDs or model IDs

The hits are in `infra/emr-b2/checks/static_checks.py` (lines 268 to 337). That file is a static checker for the Terraform root; the flagged strings are ARN **patterns** it expects to find, for example `arn:aws:s3:::repo.${var.region}.emr.amazonaws.com/*`, `arn:aws:s3:::${var.region}.elasticmapreduce/*` and `arn:aws:s3:::prod.${var.region}.appinfo.src/*` (AWS-owned read buckets of the EMR image), written with Terraform variables for region, account and bucket. A search of the whole file for runs of 12 digits found: the fictional account numbers `000000000000`, `111111111111`, `222222222222` (lines 39 to 41, commented as fictional fixtures); `000000000000` again at line 2315; the last block of a fixture UUID (`...-000000000001` and `...-000000000002`, lines 1926 and 1944); and `835128461520`, which is a stretch of the SHA-256 pin `J11_ARTIFACT_SHA256` at line 357, not an account number. No real account number, bucket name or model ID was found. Lines other than those V1 listed were searched by that pattern only, not read one by one.

## A01: Spark `.collect` to the driver

| Place | What is collected | Bound |
|---|---|---|
| `modules/spark/.../ResolutionReader.scala` around line 1060 | one small element per listed file (the code comment says "no record"): the per-file results of the single read | the number of listed files, which the reader already bounds (`listedBytesCheck`) |
| `modules/spark/.../collab/CollabEdgeEvidenceVerifier.scala` around line 976 | at most `maxListed` strings (`orderBy("k").limit(maxListed)` right before the collect), and none when `maxListed == 0` | `maxListed` |
| `modules/spark/.../collab/CollabOutputs.scala` around line 445 | one `FileDigest` per output file (path, size, status); the file bytes are streamed through a digest, not collected | the number of output files |

None of the three collects the data tables. They gather per-file results or a capped list. This is a reading of the code around the three lines, not a proof for every input size; V1 only searches for the call.
