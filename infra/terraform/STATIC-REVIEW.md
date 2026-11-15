# P12 local static review

Date 2026-11-14, America/Chicago. Work orders WO-P12-HCL-01 and R1.
Scope is the vector-target and ordinary-S3 binding slice under infra/terraform.

## Observed local results

| Check | Result | Actor |
|---|---|---|
| Terraform 1.11.1 fmt -check -recursive -diff | Exit 0 | Codex |
| python3 checks/static_checks.py | 97/97 passed | Codex |
| Offline expression evaluation | 5 V0 targets and 10 overlap targets | Codex |
| V0 preservation across the two examples | All five target declarations, definitions, binding locators and binding inputs equal | Codex |
| Binding v2 shape and metadata key ordering | Exact fifteen fields and the seven P7 keys in order | Codex |
| IAM policy subset | V1-only loader vector writes, V0 runtime reads, write/delete denial cases passed | Codex |
| Publication policy subset | Exact star header accepted, missing/wrong header denied, nonpublisher writes and all binding deletes denied | Codex |
| P7 input regressions | Per-index model/definition, quoted model, UTF-16 length bounds and role paths passed | Codex |
| Provider argument comparison | Compared with official hashicorp/aws v6.44.0 docs and index source | Codex |
| Independent review | APPROVE for local authoring and static-review scope | code-reviewer |

The check helper copies only variables.tf and locals.tf to a temporary directory. It removes inherited AWS/TF environment overrides, disables version checks, uses an empty CLI configuration, and evaluates pure expressions through terraform console. It loads no provider and uses no project backend or state. Its policy evaluator covers the StringEquals and StringNotEquals conditions emitted here, explicit deny precedence and Resource/NotResource matching. It is a focused regression check and does not implement the complete IAM engine.

The five V0 for_each keys remain identical when V1 is added. HCL uses aws_s3vectors_index.this with for_each=local.index_targets. The stable keys are releaseId/logicalIndex. This is a source and expression comparison. The change/destroy/replacement result against real Terraform state remains for a separately authorized plan.

## Independent review history

The first independent review verified snapshot hashes and returned REQUEST_CHANGES. Six findings were repaired: per-index model parameters, P7-compatible model tokens, role paths, lifecycle wording, explicit ordinary-S3 prefixes and current source/check attribution.

Additional final corrections keep the full publisher role ARN without a path-less alias, derive role names without host path semantics, reject policy-variable syntax in role ARNs, and export the P7 zone-relative binding key.

The independent reviewer verified all sixteen snapshot-2 hashes, inspected the repaired files and helper, and returned APPROVE for local authoring/static review only. All six initial findings were resolved. The reviewer also acknowledged the final comment-only locator correction. The reviewer executed no commands or tests and attributed the 97/97 result to Codex. Final hashes are archived in FILE-MANIFEST.sha256. Human acceptance and execution authorization remain separate.

## Versioned sources

- Provider [6.44.0 configuration](https://github.com/hashicorp/terraform-provider-aws/blob/v6.44.0/website/docs/index.html.markdown) for region and allowed_account_ids.
- [Vector bucket](https://registry.terraform.io/providers/hashicorp/aws/6.44.0/docs/resources/s3vectors_vector_bucket), [vector index](https://registry.terraform.io/providers/hashicorp/aws/6.44.0/docs/resources/s3vectors_index) and [index schema source](https://github.com/hashicorp/terraform-provider-aws/blob/v6.44.0/internal/service/s3vectors/index.go).
- [S3 bucket](https://registry.terraform.io/providers/hashicorp/aws/6.44.0/docs/resources/s3_bucket), [bucket policy](https://registry.terraform.io/providers/hashicorp/aws/6.44.0/docs/resources/s3_bucket_policy), [public access block](https://registry.terraform.io/providers/hashicorp/aws/6.44.0/docs/resources/s3_bucket_public_access_block), [encryption](https://registry.terraform.io/providers/hashicorp/aws/6.44.0/docs/resources/s3_bucket_server_side_encryption_configuration), [versioning](https://registry.terraform.io/providers/hashicorp/aws/6.44.0/docs/resources/s3_bucket_versioning) and [inline role policy](https://registry.terraform.io/providers/hashicorp/aws/6.44.0/docs/resources/iam_role_policy).
- [S3 Vectors action/resource types](https://docs.aws.amazon.com/service-authorization/latest/reference/list_s3vectors.html), [ordinary S3 operation permissions](https://docs.aws.amazon.com/AmazonS3/latest/userguide/using-with-s3-policy-actions.html), [conditional writes](https://docs.aws.amazon.com/AmazonS3/latest/userguide/conditional-writes-enforce.html), [conditional key existence](https://docs.aws.amazon.com/AmazonS3/latest/userguide/conditional-writes.html) and [principal ARN context](https://docs.aws.amazon.com/IAM/latest/UserGuide/reference_policies_condition-keys.html#condition-keys-principalarn).

The versioned index source represents non_filterable_metadata_keys as SetAttribute. Terraform output preserves the P7 binding list order, but the real adapter must verify deterministic normalization or semantic comparison on service read-back. That integration question belongs to P7 and remains open.

P7 references are binding/reader revision 1581466181be4eac23bd164497bdb3dd8c1800d6 and render/verify CLI revision 5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131. The P7 CLI was inspected and was not executed during this task.

## Delivery and limitations

- versions.tf, providers.tf, variables.tf, locals.tf, main.tf and outputs.tf contain the HCL.
- examples contains the fictional V0-only and V0-serving/V1-preparing input files and their HCL-generated output previews.
- checks/static_checks.py reproduces the offline checks.
- README.md contains inputs, ownership, the role/action/resource matrix, pinned schema links, publication behavior and the operational interval.

Identity policies are exported by default. attach_role_policies=false leaves existing role policies untouched. Attaching them later requires explicitly approved existing roles and bootstrap IAM attachment authority. Existing trust, other policies, permission boundaries, aggregated inline-policy size, real ARN ownership and account/region/quota remain unverified.

The code creates no role or trust policy, KMS key, remote-state infrastructure, SCP or lease table. Ordinary-S3 encryption is AES256. Versioning is enabled with no lifecycle expiry. P7 currently does not pin versionId. The publisher has no binding-delete permission, and the prefix bucket policy explicitly denies deletes to all principals. Changing that policy for authorized retirement requires a separate reviewed operation.

The human controls target mutation execution. P14 owns the protected interval from before binding publication through P7 PUBLISHED and a verified matching release pointer. START/END, Terraform state locking and prevent_destroy do not establish uninterrupted existence. Same-name restoration can only be checked as equivalent content through current P7 ports.

Terraform init, validate with the AWS provider, plan and apply were not run. No account access, AWS calls, IAM simulation, project model calls, P13/P14 script edits, provisioning or Git mutation was performed. D13 and AWS verification remain OPEN.

