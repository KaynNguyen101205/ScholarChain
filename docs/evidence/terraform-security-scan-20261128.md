# Static security scan of the Terraform (D12), 2026-11-28

Tool: Checkov 3.4.11, installed on 2026-11-28 with the owner's permission into an isolated virtual environment outside the repository (`pip install checkov`). Command: `checkov -d infra --framework terraform --quiet --compact --skip-download -o json` on the merged tree with the controlled files applied (telemetry off; no cloud account, no plan, no network call for the scan itself). Raw JSON: [checkov-infra-20261128.json.gz](checkov-infra-20261128.json.gz), sha256 of the uncompressed file `bb15f659845e536190e1413794635b4284c1c12faf47bdb9117441f3ab7d39de`.
**Result: 81 resources scanned, 168 checks passed, 16 failed, 0 parsing errors, none skipped.** Scope: `infra/terraform`, `infra/terraform/runtime`, `infra/emr-b2/*` including the demo roots. A scan of Terraform text; it does not prove the deployed state.

| Check | Resource | File | Short reading |
|---|---|---|---|
| CKV_AWS_119 (DynamoDB not on a customer-managed KMS key) | demo store table; runtime `evidence` and `query-cache` tables | `emr-b2/demo-store`, `terraform/runtime` | AWS-owned key used; accepted for the demo to avoid KMS cost and key policy; not remediated |
| CKV_AWS_28 (DynamoDB point-in-time recovery off) | demo store table | `emr-b2/demo-store` | demo tables are rebuilt from S3 outputs; not remediated |
| CKV_AWS_26 (SNS topic not encrypted) | `aws_sns_topic.alarms` | `terraform/runtime/monitoring.tf` | runtime root, never applied; not remediated |
| CKV2_AWS_7 (EMR security groups open to the world) ×3 | demo EMR clusters of `demo-h2s`, `demo-nonat`, `demo-single` | `emr-b2/*/cluster.tf` | **flagged as reported; not triaged beyond this list**: the group rules and the clusters' lifetime (about 20 to 25 minutes per run, destroyed after) need an owner and `code-reviewer` read before any claim |
| CKV2_AWS_55 (EMR cluster without a security configuration) ×3 | same three clusters | same | no EMR security configuration is used; not remediated |
| CKV_AWS_145, CKV2_AWS_61, CKV2_AWS_62, CKV_AWS_144, CKV_AWS_18 | `aws_s3_bucket.semantic_context` | `terraform/main.tf` | bucket without KMS default encryption, lifecycle, event notifications, cross-region replication or access logging; platform root, not remediated |

Nothing in the Terraform was changed after the scan, and no finding is marked fixed. The findings are a to-do list for a security review (`infra-engineer` proposes, `code-reviewer` reviews, a human approves, per `docs/agents.md`); D12 stays PARTIAL.
