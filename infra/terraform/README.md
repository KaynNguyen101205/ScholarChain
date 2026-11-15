# infra/terraform: S3 Vectors indexes, semantic-context bucket and role policies (WO-P12-HCL-01)

Owner: `infra-engineer`. Scope: local authoring only.

Local authoring and R1 repairs were performed by Claude Code infra-engineer under the approved work order. Codex subsequently checked formatting, evaluated the pure variables/locals in an isolated Terraform console and exercised the generated policy subset. Final results and review disposition are in [STATIC-REVIEW.md](STATIC-REVIEW.md).

The provider is pinned to hashicorp/aws 6.44.0. Resource arguments were compared with that version's official documentation and the S3 Vectors index schema source. Provider-backed validation and Terraform init, plan and apply remain unperformed. D13 and AWS verification remain OPEN.

## Layout

One root, `infra/terraform`. The pre-existing `environments/.gitkeep` and `modules/.gitkeep` are left in place and unused.

| File | Role | Evaluable offline |
|---|---|---|
| `variables.tf` | Inputs and variable validation. | Yes (with `locals.tf`) |
| `locals.tf` | All input-derived mapping, deterministic ARNs, policy documents and output values. No resource, data, provider or `terraform` block. | Yes (with `variables.tf`) |
| `versions.tf` | `required_version = "~> 1.11.1"`, `hashicorp/aws = 6.44.0`. | No |
| `providers.tf` | `region` and `allowed_account_ids` from `var.region` and `var.account_id`. | No |
| `main.tf` | Resources, attached to locals. | No |
| `outputs.tf` | `p13_targets`, `policy_documents`, `deterministic_arns`, each a plain local. | No |
| `examples/*.tfvars.json` | Two fictional scenarios. Not named `*.auto.tfvars*`, so never auto-loaded. | n/a |
| `.gitignore` | Re-includes `examples/*.tfvars.json`, which the repository root `.gitignore` would otherwise ignore. | n/a |

`.terraform.lock.hcl` is not created: it needs `terraform init`, which was out of scope.

### Offline evaluation recipe (for a reviewer; not run by the author)

Copy only `variables.tf` and `locals.tf` into a new empty directory, then run `terraform console` there
with `-var-file` pointing at an example, and evaluate expressions such as `jsonencode(local.p13_targets)`,
`jsonencode(local.policy_documents)`, `jsonencode(local.index_targets)` and
`keys(local.index_targets)`. No `init` and no provider should be needed because neither file contains a
provider, resource or data reference. Validation blocks run when the variables load.

## Resource model

| Address | Key | Notes |
|---|---|---|
| `aws_s3vectors_vector_bucket.this` | none | `force_destroy = false`, `prevent_destroy` (a Terraform plan-time guard only, see "Decisions and limits"). Explicit `encryption_configuration { sse_type = "AES256" }`, no KMS (documented in provider 6.44.0). |
| `aws_s3vectors_index.this[...]` | `releaseId/logicalIndex`, for example `v0/researcher-profile-v1` | `for_each`, `prevent_destroy`. Explicit `encryption_configuration { sse_type = "AES256" }`, no KMS (documented in provider 6.44.0). Keys never depend on `load_release_id` or `reader_release_ids`. |
| `aws_s3_bucket.semantic_context` | none | `force_destroy = false`, `prevent_destroy`. |
| `aws_s3_bucket_public_access_block.semantic_context` | none | All four blocks `true`. |
| `aws_s3_bucket_server_side_encryption_configuration.semantic_context` | none | Explicit `AES256`. |
| `aws_s3_bucket_versioning.semantic_context` | none | `Enabled`, no lifecycle expiry. This slice makes **no claim** that P7 reads or records `versionId`. |
| `aws_s3_bucket_policy.semantic_context` | none | Binding-prefix guard, below. |
| `aws_iam_role_policy.this[...]` | role key: `provisioner`, `publisher`, `loader`, `runtime_reader` | Only when `attach_role_policies = true` (default `false`). Attaches to EXISTING roles. |

No `count`, no data sources, no other resource types. The two scenarios give identical addresses and
identical V0 target mapping because the V0 block is byte-identical and nothing is keyed by the active
release. Only IAM document contents differ, because `load_release_id` and `reader_release_ids` scope them.

Not created: IAM roles, trust policies, KMS keys, remote-state infrastructure, SCPs, lease tables, and
the ordinary-S3 binding objects.

### Registry links (v6.44.0)

| Resource | Registry | Raw source doc |
|---|---|---|
| `aws_s3vectors_vector_bucket` | https://registry.terraform.io/providers/hashicorp/aws/6.44.0/docs/resources/s3vectors_vector_bucket | https://github.com/hashicorp/terraform-provider-aws/blob/v6.44.0/website/docs/r/s3vectors_vector_bucket.html.markdown |
| `aws_s3vectors_index` | https://registry.terraform.io/providers/hashicorp/aws/6.44.0/docs/resources/s3vectors_index | https://github.com/hashicorp/terraform-provider-aws/blob/v6.44.0/website/docs/r/s3vectors_index.html.markdown |
| `aws_s3_bucket` | https://registry.terraform.io/providers/hashicorp/aws/6.44.0/docs/resources/s3_bucket | https://github.com/hashicorp/terraform-provider-aws/blob/v6.44.0/website/docs/r/s3_bucket.html.markdown |
| `aws_s3_bucket_policy` | https://registry.terraform.io/providers/hashicorp/aws/6.44.0/docs/resources/s3_bucket_policy | https://github.com/hashicorp/terraform-provider-aws/blob/v6.44.0/website/docs/r/s3_bucket_policy.html.markdown |
| `aws_s3_bucket_public_access_block` | https://registry.terraform.io/providers/hashicorp/aws/6.44.0/docs/resources/s3_bucket_public_access_block | https://github.com/hashicorp/terraform-provider-aws/blob/v6.44.0/website/docs/r/s3_bucket_public_access_block.html.markdown |
| `aws_s3_bucket_server_side_encryption_configuration` | https://registry.terraform.io/providers/hashicorp/aws/6.44.0/docs/resources/s3_bucket_server_side_encryption_configuration | https://github.com/hashicorp/terraform-provider-aws/blob/v6.44.0/website/docs/r/s3_bucket_server_side_encryption_configuration.html.markdown |
| `aws_s3_bucket_versioning` | https://registry.terraform.io/providers/hashicorp/aws/6.44.0/docs/resources/s3_bucket_versioning | https://github.com/hashicorp/terraform-provider-aws/blob/v6.44.0/website/docs/r/s3_bucket_versioning.html.markdown |
| `aws_iam_role_policy` | https://registry.terraform.io/providers/hashicorp/aws/6.44.0/docs/resources/iam_role_policy | https://github.com/hashicorp/terraform-provider-aws/blob/v6.44.0/website/docs/r/iam_role_policy.html.markdown |
| Provider (`region`, `allowed_account_ids`) | https://registry.terraform.io/providers/hashicorp/aws/6.44.0/docs | https://github.com/hashicorp/terraform-provider-aws/blob/v6.44.0/website/docs/index.html.markdown |

Fields used:

- `aws_s3vectors_vector_bucket`: `vector_bucket_name`, `force_destroy`, `tags`, block `encryption_configuration { sse_type }` (set to `AES256`; documented in provider 6.44.0).
- `aws_s3vectors_index`: `vector_bucket_name`, `index_name`, `data_type`, `dimension`, `distance_metric`, `tags`, block `metadata_configuration { non_filterable_metadata_keys }`, block `encryption_configuration { sse_type }` (set to `AES256`; documented in provider 6.44.0).
- `aws_s3_bucket`: `bucket`, `force_destroy`, `tags`.
- `aws_s3_bucket_public_access_block`: `bucket`, `block_public_acls`, `block_public_policy`, `ignore_public_acls`, `restrict_public_buckets`.
- `aws_s3_bucket_server_side_encryption_configuration`: `bucket`, `rule.apply_server_side_encryption_by_default.sse_algorithm`.
- `aws_s3_bucket_versioning`: `bucket`, `versioning_configuration.status`.
- `aws_s3_bucket_policy`: `bucket`, `policy`.
- `aws_iam_role_policy`: `name`, `role` (role name, not ARN), `policy`.
- Provider `aws`: `region`, `allowed_account_ids`.

## Input provenance for P13

| Fields | Authoritative owner or input |
|---|---|
| account, partition, region and existing role ARNs | Human-approved environment inputs. The examples are fictional. |
| releaseId, physical bucket/index names, ordinary-S3 binding bucket and zone prefix | P12 target/lifecycle declaration, coordinated with the release publisher. |
| logicalIndex | The five logical names from the P7/core contract. |
| dimension, distanceMetric, embeddingModel, embeddingConfigRevision, generation.fingerprintId and modelFingerprint | Approved P8 per-index model/generation configuration. No values are recomputed here. |
| declaredMode | P12 infrastructure declaration to be checked against the actual service before loading. P7's current index port does not observe this field. |
| dataType, schemaVersion, metadataSchema and ordered nonFilterableMetadataKeys | Fixed P7 binding/metadata contract. dataType is float32. |

The two output.preview.json files in examples were generated from the pure HCL locals with the fictional example inputs. They are declaration previews. P13 selects each binding_input and uses the P7 CLI at 5a410da to render and verify canonical bytes before handing the artifact, byte length, digest and locator to P14.

## Inputs and validation

Required: `account_id`, `region`, `vector_bucket_name`, `semantic_context_bucket_name`, `role_arns`
(`provisioner`, `publisher`, `loader`, `runtime_reader`), `releases`, `load_release_id`,
`reader_release_ids`. Optional: `partition` (default `aws`), `semantic_context_prefix` (default empty),
`attach_role_policies` (default `false`), `tags`.

Variable validation covers:

- Release keys: `load_release_id` and every `reader_release_ids` entry must be a key of `releases`; the reader list is non-empty and duplicate-free.
- Names: release ids (P7 grammar, 1 to 63 of `[a-z0-9._-]`), exactly the five logical index names, physical index names (3 to 63 of `[a-z0-9.-]`, assumed S3 Vectors grammar), and uniqueness of physical names across all releases and logical indexes.
- Per-index inputs. Each `releases[<release>].indexes[<logicalIndex>]` object carries `physical_name`, `generation_fingerprint_id`, `dimension`, `distance_metric`, `declared_mode`, `embedding_model`, `embedding_config_revision` and `model_fingerprint`. P7 supports independent per-index parameters, so nothing is release-level and no agreement across the indexes of a release is required or assumed. Checks: `dimension` integer 1 to 4096, `distance_metric` in `cosine|euclidean`, `declared_mode` in `CLASSIC|ENHANCED`, `embedding_config_revision` version label (at most 128 characters from letters, digits and `._-`, starting with a letter or digit), and `efp1-` plus 64 lowercase hex for `model_fingerprint` and `generation_fingerprint_id`. The two fingerprint fields are separate inputs; nothing infers equality between them.
- `embedding_model` follows the P7 token domain (`Text.isToken`, `MaxTokenLength` = 512 UTF-16 code units): non-empty, no whitespace or control character, and otherwise any character, including quotes, backslashes and non-ASCII text. There is no ASCII allowlist. The check rejects Unicode separators (`\p{Z}`) and U+0000 to U+0020 and U+007F to U+009F. It is a **preliminary** check: the RE2 repeat bound counts code points, and a `regexall` sum counts UTF-16 code units (one per code point up to U+FFFF, two above). The static regression checks exercise ASCII and supplementary-character boundaries. Go and Java may differ on code points unassigned in one Unicode version. The P7 render/verify CLI remains the final authority on this value.
- Role ARNs preserve optional IAM paths and must match the configured account and partition. The last slash-separated component supplies the inline-policy role name independently of the host OS. Names remain distinct across the four roles. Printable-ASCII paths are accepted except literal policy-variable syntax, which IAM would interpret inside a condition.
- Prefix: empty, or slash-separated segments that start with a letter or digit and use only letters, digits, `.`, `_`, `=`, `-`; no `..`, no `*` or `?`, no leading or trailing slash.
- Partition and Region consistency, 12-digit account, bucket-name grammars.

The five logical names and the fixed `nonFilterableMetadataKeys`
(`chunkId, embeddingConfigRevision, embeddingModel, metadataSchema, runId, textHash, textS3Uri`, in that
order) are constants in `locals.tf`. The logical-name list is repeated in a validation block because
validation cannot read locals; keep the two in step.

## P7 and P13 contract

P7 at `1581466181be4eac23bd164497bdb3dd8c1800d6` defines `storage-vector-index-binding-v2` (with
`storage-vector-metadata-v1`). The binding has no ARN, creation time or `versionId` field.

`output.p13_targets` is a map keyed `releaseId/logicalIndex`. Each entry holds `release_id`,
`logical_index`, `vector_bucket`, `index_name`, `index_arn` (informational, not a binding field),
`expected_definition` (`indexName, dataType, dimension, distanceMetric, nonFilterableMetadataKeys`),
`binding`, and `binding_input`. `binding` holds `bucket` (the ordinary S3 bucket), `key` (the complete
object key), `zone_prefix` (the semantic-context prefix as configured: no leading or trailing slash, empty when
the zone is the whole bucket), `namespace_prefix` (the full key prefix of the binding namespace,
`[<zone_prefix>/]vector-index-bindings/v2/`, ending in `/`) and `relative_key`
(`vector-index-bindings/v2/bucket=<vector bucket>/index=<physical index>/binding.json`). The complete key joins the configured zone prefix and this P7-relative key. These location fields are in `binding` only; they are **not** added to `binding_input`.

`binding_input` has exactly the fifteen P7 wire fields, each read from that index's own object (`embeddingModel`, `embeddingConfigRevision`, `modelFingerprint`, `declaredMode`, `dimension`, `distanceMetric` are per index): `schemaVersion`, `releaseId`, `logicalIndex`,
`bucket` (the vector bucket), `indexName`, `dataType`, `dimension`, `distanceMetric`,
`nonFilterableMetadataKeys`, `metadataSchema`, `embeddingModel`, `embeddingConfigRevision`,
`generation` (`{logicalIndex, fingerprintId}`), `modelFingerprint`, `declaredMode`.

Binding key, under the semantic-context zone (prefix optional):
`[<prefix>/]vector-index-bindings/v2/bucket=<vector bucket>/index=<physical index>/binding.json`.

**Terraform `jsonencode` output is not canonical binding bytes and is not a source of the final binding
SHA-256.** `binding_input` is JSON input only. The P7 CLI at `5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131`
(`IndexBindingTool render <input.json> <output.json>` and `verify <binding.json>`) renders the
canonical bytes (sorted keys, two-space indent, one final LF) and reports the SHA-256. Only those
bytes and that digest count.

## IAM

Roles and trust are not created. Policies are exported by `output.policy_documents` and, only when
`attach_role_policies = true`, attached as inline policies. Policy documents are compact JSON; the inline
policy size limit applies across the role; standalone generated document sizes are checked locally, while other attached policies remain unverified.

Resource types follow the AWS Service Authorization Reference (SAR):
https://docs.aws.amazon.com/service-authorization/latest/reference/list_s3vectors.html and
https://docs.aws.amazon.com/service-authorization/latest/reference/list_amazons3.html. The author could
not fetch these pages; the action-to-resource-type mapping is the one stated in the work order and must be
re-checked against them.

- `s3vectors` index resource type: `arn:<partition>:s3vectors:<region>:<account>:bucket/<vector bucket>/index/<index>`. Actions: `CreateIndex`, `DeleteIndex`, `GetIndex`, `GetVectors`, `PutVectors`, `DeleteVectors`, `QueryVectors`.
- `s3vectors` vector bucket resource type: `arn:<partition>:s3vectors:<region>:<account>:bucket/<vector bucket>`. Actions: `CreateVectorBucket`, `DeleteVectorBucket`, `GetVectorBucket`, `PutVectorBucketPolicy`, `DeleteVectorBucketPolicy`, `GetVectorBucketPolicy`, `ListIndexes`.
- `TagResource`, `UntagResource`, `ListTagsForResource`: index and/or bucket ARN. `ListVectorBuckets` has no resource type and is omitted.
- `s3` bucket actions use `arn:<partition>:s3:::<bucket>`; object actions use `arn:<partition>:s3:::<bucket>/<key>`.

### Role, action, resource (example: V0 serving, V1 preparing, fictional)

Scenario `v0-serving-v1-preparing`: `reader_release_ids = ["v0"]`, `load_release_id = "v1"`.
Shorthand: `VB` = `arn:aws:s3vectors:us-east-1:111122223333:bucket/example-sc-vectors`;
`OB` = `arn:aws:s3:::example-sc-semantic-context`; `Z` = `sc-example`;
V0 index `ix-9k2f7q01` = researcher-profile-v1, V1 index `ix-8v3j1y46` = researcher-profile-v1 (the other four indexes of each release follow the same pattern in the example files).

| Role | Effect | Actions | Resource (example) |
|---|---|---|---|
| provisioner | Allow | `s3vectors:CreateVectorBucket`, `GetVectorBucket`, `ListIndexes`, `ListTagsForResource`, `TagResource`, `UntagResource` | `VB` |
| provisioner | Allow | `s3vectors:CreateIndex`, `GetIndex`, `ListTagsForResource`, `TagResource`, `UntagResource` | `VB/index/ix-9k2f7q01` (V0 and V1 indexes, all ten) |
| provisioner | Allow | `s3:CreateBucket`, `ListBucket`, `GetBucket*` reads, `GetEncryptionConfiguration`, `GetLifecycleConfiguration`, `GetReplicationConfiguration`, `GetAccelerateConfiguration`, `PutBucketPolicy`, `PutBucketPublicAccessBlock`, `PutBucketTagging`, `PutBucketVersioning`, `PutEncryptionConfiguration` | `OB` |
| provisioner | Deny | `s3vectors:PutVectors`, `DeleteVectors` | all ten index ARNs |
| publisher | Allow | `s3:GetObject` | `OB/Z/vector-index-bindings/v2/bucket=example-sc-vectors/index=ix-9k2f7q01/binding.json` (and the other nine exact binding keys) |
| publisher | Allow, only with `s3:if-none-match` = `*` | `s3:PutObject` | the same ten exact binding keys |
| publisher | Deny | `s3:DeleteObject`, `s3:DeleteObjectVersion` | `OB/Z/vector-index-bindings/v2/*` |
| publisher | Deny | `s3vectors:GetVectors`, `PutVectors`, `QueryVectors`, `DeleteVectors` | all ten index ARNs |
| loader | Allow | `s3vectors:GetIndex`, `GetVectors` | `VB/index/ix-8v3j1y46` (the five V1 indexes only) |
| loader | Allow | `s3vectors:PutVectors` | the five V1 index ARNs only |
| loader | Deny | `s3vectors:PutVectors` with `NotResource` | the five V1 index ARNs (so every other index, and any other resource, is denied) |
| loader | Deny | `s3vectors:CreateIndex`, `CreateVectorBucket`, `DeleteIndex`, `DeleteVectorBucket`, `DeleteVectors`, `DeleteVectorBucketPolicy`, `PutVectorBucketPolicy`, `TagResource`, `UntagResource` | `VB` and all ten index ARNs |
| loader | Allow | `s3:GetObject` | the five V1 binding object ARNs |
| loader | Allow | `s3:GetObject` | `OB/Z/semantic-text/*` |
| loader | Allow, only with `s3:if-none-match` = `*` | `s3:PutObject` | `OB/Z/semantic-text/*` |
| runtime_reader | Allow | `s3vectors:QueryVectors`, `GetVectors` | `VB/index/ix-9k2f7q01` (the five V0 indexes only) |
| runtime_reader | Allow | `s3:GetObject` | the five V0 binding object ARNs |
| runtime_reader | Allow | `s3:GetObject` | `OB/Z/semantic-text/*` |
| runtime_reader | Deny | `s3:PutObject`, `DeleteObject`, `DeleteObjectVersion`, `s3vectors:PutVectors`, `DeleteVectors` | `OB/Z/*` and all ten index ARNs |

Decisions and limits:

- In scenario `v0-only` the load release is also `v0`, so the loader table row refers to the V0 indexes and bindings.
- The provisioner has no delete actions on any target and no IAM actions. Removal or replacement of a target needs a separate, human-approved authority. `prevent_destroy` is only a Terraform plan-time guard: it makes a plan fail while the resource block is present with the flag set. It does **not** protect a target when the resource block or the flag is removed from the configuration, when state is edited, or when anything bypasses Terraform (console, CLI, SDK, another role). Absence of delete permission in these policies, the human gate and the stated IAM limits are the controls; `prevent_destroy` is not. The provisioner does hold `s3:PutBucketPolicy` on the ordinary bucket because Terraform manages that policy, so it can edit the binding guard below. This is a residual risk.
- The runtime reader is not given `s3vectors:GetIndex`. Add it only if a readiness check needs it.
- Neither the reader nor the loader has `s3:ListBucket`. A `GetObject` on a missing key then returns an access error instead of "not found"; treat that as unreadable and stop. The publisher does not need `ListBucket`: it attempts a conditional `PutObject`, and a precondition failure means the key exists (behavior unverified).
- Pending, outside this slice and not granted: run ledger (DynamoDB) permissions, Neptune permissions, P14 pointer access. They are also listed in `policy_documents.pending_outside_slice`.
- Existing additional policies, permission boundaries, trust policies and admin paths of the four roles are **unverified**.

### Bootstrap authority for `attach_role_policies = true`

The applying principal needs `iam:PutRolePolicy` (plus read-back such as `iam:GetRolePolicy`) on the four
named roles. That authority is a separate prerequisite owned and approved outside this root. It is not
granted to the provisioner role, and the provisioner policy contains no IAM action. If it is absent, keep
the default `false`, review `policy_documents`, and attach the documents through an explicit
human-approved path.

## Bucket policy on the semantic-context bucket

Scope: the binding namespace `OB/<prefix>/vector-index-bindings/v2/*` only. Three explicit Deny statements
with `Principal` `{"AWS": "*"}`:

1. `DenyBindingPutWithoutIfNoneMatchStar`: `s3:PutObject` is denied when `StringNotEquals` `s3:if-none-match` = `*`. A request that omits the header has no such key, and a negated operator is true for a missing key, so it is denied. `StringNotEquals` compares `*` literally; `StringLike` is deliberately not used.
2. The bucket policy compares aws:PrincipalArn with the full configured publisher role ARN, including its path. It accepts no path-less alias. AWS documents that this context key contains the IAM role ARN for role requests. Live verification remains pending.
3. `DenyBindingDeletesForEveryone`: `s3:DeleteObject` and `s3:DeleteObjectVersion` are denied for every principal, including the publisher.

This slice supports **only small single-part binding `PUT`s**. Multipart upload and copy-based
publication are not supported; the first statement is expected to deny them because their requests carry no
`if-none-match` condition, but that behavior is unverified. The condition keys and their behavior on
missing values have not been tested against AWS.

## Publication reuse and continuity

If the binding key already exists, P14 reads the object and compares its complete bytes to the P13 artifact.
Identical bytes: reuse. Different bytes: preserve the old object and report a conflict. Unreadable: stop
before load. `START`/`END` markers, state locking and `prevent_destroy` do not prove continuity. State
locking, where a backend provides it, only serializes Terraform runs that share the same state. It is **not**
a target mutation lock: it does not stop another state, another tool, a console or CLI user, or a role with
direct S3 or S3 Vectors permissions from changing the targets, and this root configures no backend or lock.
A human controls mutation execution. P14 owns the interval from before binding publication through P7 `PUBLISHED`
and a verified matching pointer. Restoration, content-equivalence and `versionId` limitations remain.

## Validation boundaries and pending decisions

- D13 and AWS verification remain OPEN. Graph, ledger, pointer and remaining evidence permissions are outside this slice.
- Final local checks and independent review are recorded in STATIC-REVIEW.md. Provider-backed validate, init, plan, apply, IAM simulation and AWS negative calls were not run.
- Provider 6.44.0 uses a SetAttribute for non_filterable_metadata_keys. The P13 binding_input retains the required P7 list order. The real P7 adapter must be checked for deterministic normalization or semantic comparison before AWS loading. This authoring does not modify P7.
- AES256 encryption_configuration blocks and resource arguments used here are documented at 6.44.0. Availability, real replacement behavior and service read-back remain unverified.
- attach_role_policies=false exports the identity documents without attaching them. Existing role trust, other policies, boundaries and bootstrap IAM attachment authority require separate inspection and approval.
- P14 publication compares complete bytes with the reviewed P13 artifact. Identical bytes permit reuse, differing bytes preserve the old object and report conflict, and unreadable content stops before load.
- The human controls target mutation execution. P14 owns the protected interval from before binding publication through P7 PUBLISHED and verification of the matching release pointer. START/END, state locking and prevent_destroy do not prove uninterrupted target existence.
- Same-name restoration with equivalent content remains indistinguishable through current P7 ports. versionId is not supported by those ports.
- Examples contain fictional local inputs, including dimension, model, generation and fingerprint values. They establish no P8 acceptance, credits, quota, account access or remaining budget.

Provider schema detail: [v6.44.0 index resource source](https://github.com/hashicorp/terraform-provider-aws/blob/v6.44.0/internal/service/s3vectors/index.go). IAM role context: [aws:PrincipalArn](https://docs.aws.amazon.com/IAM/latest/UserGuide/reference_policies_condition-keys.html#condition-keys-principalarn).
