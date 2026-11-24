# Provider v6.44.0 references for infra/emr-b2

Pinned provider: `hashicorp/aws` `= 6.44.0`. URL pattern: `https://github.com/hashicorp/terraform-provider-aws/blob/v6.44.0/website/docs/r/<name>.html.markdown`.

The author read the cached copies in `docs/agent-runs/phase-12/emr-b2-hcl-01/provider-docs-v6.44.0/<name>.md` only, with no web access and no Terraform or MCP tools. The Cache column records how much of each copy was read:

- **full**: the whole page, or its full argument reference.
- **args**: the argument reference section.
- **partial**: part of the argument reference; fields outside the read part rely on prior knowledge.
- **header**: only the title, which confirms the page exists for v6.44.0; fields rely on prior knowledge.
- **not cached**: no cached copy was found; fields rely on prior knowledge.

A field listed here is not proof that `terraform validate` accepts it.

| Resource | URL name | Fields used | Cache |
|---|---|---|---|
| `aws_emr_cluster` | `emr_cluster` | `name`, `release_label`, `applications`, `service_role`, `log_uri`, `termination_protection`, `keep_job_flow_alive_when_no_steps`, `step_concurrency_level`, `unhealthy_node_replacement`, `auto_termination_policy.idle_timeout`, `ebs_root_volume_size`, `ec2_attributes.{subnet_id, emr_managed_master_security_group, emr_managed_slave_security_group, service_access_security_group, instance_profile}`, `master_instance_group` and `core_instance_group` `.{name, instance_type, instance_count, ebs_config.{size, type, iops, throughput, volumes_per_instance}}`, `configurations_json`, `tags`, `lifecycle.ignore_changes = [step]`; BOOTSTRAP-02 adds `bootstrap_action.{name, path, args}` from the work order's refreshed v6.44.0 URL (see below), not from the cached copy | full (bootstrap_action: cited, not re-read) |
| `aws_scheduler_schedule` | `scheduler_schedule` | `name`, `group_name`, `description`, `schedule_expression`, `schedule_expression_timezone`, `state`, `action_after_completion`, `flexible_time_window.mode`, `target.{arn, role_arn, input, retry_policy.{maximum_retry_attempts, maximum_event_age_in_seconds}}`; attributes `name`, `arn` | full |
| `aws_scheduler_schedule_group` | `scheduler_schedule_group` | `name`; attribute `name` | full |
| `aws_lambda_function` | `lambda_function` | `function_name`, `description`, `role`, `package_type`, `s3_bucket`, `s3_key`, `s3_object_version`, `code_sha256`, `runtime`, `handler`, `architectures`, `memory_size`, `timeout`, `reserved_concurrent_executions`, `publish`, `logging_config.{log_format, log_group}`, `environment.variables`; attributes `arn`, `version`, `qualified_arn`, `function_name` | full |
| `aws_lambda_function_event_invoke_config` | `lambda_function_event_invoke_config` | `function_name`, `qualifier`, `maximum_retry_attempts`, `maximum_event_age_in_seconds` | partial (examples and the end of the argument reference) |
| `aws_security_group` | `security_group` | `name`, `description`, `vpc_id`, `revoke_rules_on_delete`, `tags`; the note on removal of the default egress rule | args |
| `aws_vpc_security_group_ingress_rule` | `vpc_security_group_ingress_rule` | `security_group_id`, `referenced_security_group_id`, `ip_protocol`, `from_port`, `to_port`, `description` | args |
| `aws_vpc_security_group_egress_rule` | `vpc_security_group_egress_rule` | `security_group_id`, `referenced_security_group_id`, `cidr_ipv4`, `ip_protocol`, `from_port`, `to_port`, `description` (HCL-02 adds `primary_to_service_access_9443` with the same fields) | full (re-read in HCL-02) |
| `aws_subnet` | `subnet` | `vpc_id`, `cidr_block`, `availability_zone`, `map_public_ip_on_launch`, `tags` | args |
| `aws_nat_gateway` | `nat_gateway` | `connectivity_type`, `availability_mode`, `allocation_id`, `subnet_id`, `tags` | full |
| `aws_eip` | `eip` | `domain`, `tags` | args |
| `aws_route` | `route` | `route_table_id`, `destination_cidr_block`, `gateway_id`, `nat_gateway_id` | args |
| `aws_vpc_endpoint` | `vpc_endpoint` | `vpc_id`, `service_name`, `vpc_endpoint_type`, `route_table_ids`, `tags` | args |
| `aws_route_table` | `route_table` | `vpc_id`, `tags` (no inline routes, per the `aws_route` note) | header and notes |
| `aws_route_table_association` | `route_table_association` | `subnet_id`, `route_table_id` | header |
| `aws_internet_gateway` | `internet_gateway` | `vpc_id`, `tags` | header |
| `aws_vpc` | `vpc` | `cidr_block`, `enable_dns_support`, `enable_dns_hostnames`, `tags` | header |
| `aws_s3_bucket` | `s3_bucket` | `bucket`, `force_destroy`, `tags`; the deprecated inline arguments are deliberately unused | args |
| `aws_s3_bucket_versioning` | `s3_bucket_versioning` | `bucket`, `versioning_configuration.status` | args (the status value comes from examples) |
| `aws_s3_bucket_server_side_encryption_configuration` | `s3_bucket_server_side_encryption_configuration` | `bucket`, `rule.apply_server_side_encryption_by_default.sse_algorithm`, `rule.blocked_encryption_types` | args |
| `aws_s3_bucket_public_access_block` | `s3_bucket_public_access_block` | `bucket`, `block_public_acls`, `block_public_policy`, `ignore_public_acls`, `restrict_public_buckets` | args |
| `aws_s3_bucket_policy` | `s3_bucket_policy` | `bucket`, `policy` | args |
| `aws_iam_role` | `iam_role` | `name`, `description`, `assume_role_policy`, `max_session_duration`, `permissions_boundary`; attributes `arn`, `name`, `id` | args |
| `aws_iam_role_policy` | `iam_role_policy` | `name`, `role`, `policy` | header |
| `aws_iam_role_policy_attachment` | `iam_role_policy_attachment` | `role`, `policy_arn` | header |
| `aws_iam_instance_profile` | `iam_instance_profile` | `name`, `role`; attribute `arn` | header |
| `aws_cloudwatch_log_group` | `cloudwatch_log_group` | `name`, `retention_in_days` | header |
| `aws_cloudwatch_metric_alarm` | `cloudwatch_metric_alarm` | `alarm_name`, `alarm_description`, `namespace`, `metric_name`, `dimensions`, `statistic`, `period`, `evaluation_periods`, `datapoints_to_alarm`, `threshold`, `comparison_operator`, `alarm_actions`, `ok_actions`, `treat_missing_data` | partial (`treat_missing_data` was outside the read range) |
| `aws_sns_topic` | `sns_topic` | `name`; attribute `arn` | header |
| `aws_sns_topic_subscription` | `sns_topic_subscription` | `topic_arn`, `protocol`, `endpoint`; attribute `arn` (bound by `NOTIFICATION_CONFIRMATION_BINDING_MISMATCH`); the notes on pending email confirmation and the `pending_confirmation` attribute; the import example's subscription ARN form `<topic ARN>:<UUID>` | full (re-read in HCL-02) |
| Provider configuration | `index` (`website/docs/index.html.markdown`) | `region`, `allowed_account_ids`, `default_tags.tags` | not cached |
| `aws_s3_bucket_ownership_controls` | `s3_bucket_ownership_controls` | Not used. It was not cached, so the bucket relies on the AWS default for new buckets, which is ACLs disabled | not cached |

Other references, not read in this session:

- Terraform JSON syntax: <https://developer.hashicorp.com/terraform/language/syntax/json>
- S3 backend (`use_lockfile`, partial configuration): <https://developer.hashicorp.com/terraform/language/backend/s3>
- Checked by the parent: <https://docs.aws.amazon.com/emr/latest/ManagementGuide/emr-iam-role.html> and <https://docs.aws.amazon.com/emr/latest/ManagementGuide/emr-data-encryption-options.html>

Primary sources for the HCL-02 repair. The work order cites them; the author did not fetch them in this session (no web, MCP, or AWS access), so the statements below are the work order's and are not independently re-verified here:

- EMR managed security groups, primary-to-service-access tcp/9443 egress required for custom managed groups on EMR 5.30 through 7.x and not added automatically: <https://docs.aws.amazon.com/emr/latest/ManagementGuide/emr-man-sec-groups.html>
- Spark 3.5.8 single event-log finalization by rename of `.inprogress` (`stop`, lines 216-218): <https://raw.githubusercontent.com/apache/spark/v3.5.8/core/src/main/scala/org/apache/spark/deploy/history/EventLogFileWriters.scala>
- Hadoop 3.4.2 S3A, rename implemented as copy plus delete: <https://hadoop.apache.org/docs/r3.4.2/hadoop-aws/tools/hadoop-aws/index.html>
- EMR S3A default for S3 schemes: <https://docs.aws.amazon.com/emr/latest/ReleaseGuide/emr-s3a-migrate.html>
- EMR magic commit protocol for S3A and its Spark flag: <https://docs.aws.amazon.com/emr/latest/ReleaseGuide/emr-spark-magic-commit-protocol.html>
- S3A MagicV2 committer `core-site` settings: <https://docs.aws.amazon.com/emr/latest/ReleaseGuide/s3a-magicv2-committer.html>

Primary sources for LOG-CONTRACT-01 (evidence contract and log plan). The parent refreshed them and the work order cites them. The author did not fetch them (no web, MCP, or AWS access in that session), so the README and `local.evidence_contract` statements built on them are the work order's and are not independently re-verified here. No claim from newer EMR 8 releases is carried into emr-7.14.0.

- EMR log archiving to the cluster `LogUri`, step logs under `<LogUri>/<clusterId>/steps/<stepId>/`, node logs under `node/<instanceId>/`, and archival on scale-down documented for EMR 6.9 and later: <https://docs.aws.amazon.com/emr/latest/ManagementGuide/emr-plan-debugging.html>
- Log file locations, including the `containers/` path for YARN container stdout, stderr, and launch diagnostics: <https://docs.aws.amazon.com/emr/latest/ManagementGuide/emr-manage-view-web-log-files.html>
- Spark 3.5.8 event logging (`spark.eventLog.dir`, `spark.eventLog.enabled`, rolling event logs, `.inprogress` files) and the monitoring REST data used for executor and task identity: <https://spark.apache.org/docs/3.5.8/monitoring.html>
- Enforcing conditional writes on S3 (a direct CopyObject to an enforced prefix fails, so the future transport is a version-pinned GetObject plus an exact-byte conditional PutObject, or a separately verified conditional multipart completion): <https://docs.aws.amazon.com/AmazonS3/latest/userguide/conditional-writes-enforce.html>
- P6 source excerpts (`ResolutionReader.scala` lines 42-46: the J11 reader needs a local POSIX path that every executor sees) and P15 package readback (JAR SHA-256 `88bd0e4b6e9f80fd016222dc980af6a5f180004e9a78a6db3d6ee95defab1fa2`, 5225645 bytes): `docs/agent-runs/phase-12/emr-b2-hcl-01/P6-IO-SOURCE-EVIDENCE.json` and `P15-PACKAGE-READBACK.json`. The `CollabGraph.scala` lines 130-136 statement (adaptive broadcast and runtime bloom filters disabled, not full AQE) is the work order's. The author did not read that file.

Sources for BOOTSTRAP-02 (J11 bootstrap wiring). The parent refreshed them and the work order cites them. The author did not fetch them (no web, MCP, AWS, or shell access in that session), so the statements built on them are the work order's:

- Provider v6.44.0 `aws_emr_cluster` `bootstrap_action` (`name`, `path`, `args`), which describes a local path as possible: <https://raw.githubusercontent.com/hashicorp/terraform-provider-aws/v6.44.0/website/docs/r/emr_cluster.html.markdown>
- AWS CLI `emr create-cluster` `--bootstrap-actions`, local path wording: <https://docs.aws.amazon.com/cli/latest/reference/emr/create-cluster.html>
- EMR API `ScriptBootstrapActionConfig`, whose current `Path` wording describes an Amazon S3 location: <https://docs.aws.amazon.com/emr/latest/APIReference/API_ScriptBootstrapActionConfig.html>. This discrepancy is the gate `LOCAL_BOOTSTRAP_PATH_AND_INTERPRETER_UNVERIFIED`. Offline checks do not prove that EMR accepts a local path.
- S3 conditional-write enforcement (`s3:if-none-match` with `Null`, `s3:ObjectCreationOperation` exempting multipart initiation and parts, CopyObject unable to target enforced prefixes): <https://docs.aws.amazon.com/AmazonS3/latest/userguide/conditional-writes-enforce.html>
- Accepted P13 sources read for the argv mapping and limits (read-only): `/home/namkhanh/ScholarChain-phase13/scripts/j11-localization/{README.md, bootstrap/header.sh, j11loc/cli.py, j11loc/bootstrap.py, j11loc/inventory.py, j11loc/paths.py}`. `j11loc/transport.py` was not read, so the exact AWS CLI subcommands of the localizer are taken from `bootstrap.py` and the P13 README (version-pinned GetObject, a single `s3api put-object` with `If-None-Match: *`, HeadObject and version GET on 412).
- Encryption: SSE-KMS is unsupported in this bounded candidate; the bucket stays SSE-S3 with no new key.

From prior knowledge, not verified in this session: IAM resource wildcards span `/` within the S3 object part of an ARN (the reason `runs/*/outputs/*` also matched `runs/<attemptId>/working/outputs/...`); `NotResource` in a bucket-policy `Deny`; the `s3:if-none-match` condition key with the `Null` operator; and the S3 request-to-action mapping for multipart (`CompleteMultipartUpload` to `s3:PutObject`, abort to `s3:AbortMultipartUpload`, part listing to `s3:ListMultipartUploadParts`, bucket-level `s3:ListBucketMultipartUploads`) as stated in the work order.

Terraform language features used, from prior knowledge of Terraform 1.11 and not verified here: `lifecycle.precondition`, `prevent_destroy`, `ignore_changes`, `one()`, `try()`, `can()`, `coalesce()`, `format()`, `startswith()`, `endswith()`, `strcontains()`, `trimspace()`, `trimprefix()`, `regex()`, `sha256()`, `timeadd()`, `timecmp()`, `plantimestamp()`, `nonsensitive()` (applied only to booleans derived from the sensitive recipient), `jsonencode()`, `sort()` with a `for` expression, variable `nullable`, `sensitive`, and `validation`, and `depends_on` on counted resources. BOOTSTRAP-02 adds `file()` on `path.module`, `concat()`, `tostring()`, a JSON-syntax string holding a single interpolation that yields a list (`args`), and `null` elements in a local list that is evaluated in the cluster body only when the cluster exists.
