#!/usr/bin/env python3
"""Offline static checks for the ScholarChain EMR B2 Terraform JSON root.

Standard library only. Reads infra/emr-b2/*.tf.json, the LOCAL_PREVIEW example
inputs, and the contract schema and example. It does not run Terraform, call
AWS, or interpret HCL expressions. It parses JSON, extracts references from
${...} templates with a brace scanner and regular expressions, and asserts
structural, security, and contract invariants. Then it applies negative
mutations to in-memory copies and requires each one to be detected by the
named check.

Passing these checks does NOT validate Terraform syntax beyond JSON, Terraform
semantics, provider schemas, or AWS behavior.

Usage: python3 -I infra/emr-b2/checks/static_checks.py
Exit codes: 0 = every check passes and every mutation is detected;
            1 = a check fails, a mutation is missed, or a check raised;
            2 = inputs could not be loaded.
"""

import ast
import copy
import hashlib
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

FOUNDATION = "foundation_count"
EGRESS = "egress_count"
WATCHDOG = "watchdog_count"
ARM = "arm_count"
CLUSTER = "cluster_count"
NOTIFY = "notification_subscription_count"

TOGGLE_OF_COUNT = {
    FOUNDATION: "enable_foundation",
    EGRESS: "enable_temporary_egress",
    WATCHDOG: "enable_watchdog_infrastructure",
    ARM: "enable_attempt_arm",
    CLUSTER: "enable_cluster",
}

PHASE_OF = {
    ("aws_vpc", "b2"): FOUNDATION,
    ("aws_subnet", "private_a"): FOUNDATION,
    ("aws_subnet", "private_b"): FOUNDATION,
    ("aws_route_table", "private_a"): FOUNDATION,
    ("aws_route_table", "private_b"): FOUNDATION,
    ("aws_route_table_association", "private_a"): FOUNDATION,
    ("aws_route_table_association", "private_b"): FOUNDATION,
    ("aws_vpc_endpoint", "s3"): FOUNDATION,
    ("aws_security_group", "primary"): FOUNDATION,
    ("aws_security_group", "core"): FOUNDATION,
    ("aws_security_group", "service_access"): FOUNDATION,
    ("aws_vpc_security_group_ingress_rule", "primary_from_primary"): FOUNDATION,
    ("aws_vpc_security_group_ingress_rule", "primary_from_core"): FOUNDATION,
    ("aws_vpc_security_group_ingress_rule", "primary_from_service_access_8443"): FOUNDATION,
    ("aws_vpc_security_group_ingress_rule", "core_from_primary"): FOUNDATION,
    ("aws_vpc_security_group_ingress_rule", "core_from_core"): FOUNDATION,
    ("aws_vpc_security_group_ingress_rule", "core_from_service_access_8443"): FOUNDATION,
    ("aws_vpc_security_group_ingress_rule", "service_access_from_primary_9443"): FOUNDATION,
    ("aws_vpc_security_group_egress_rule", "primary_to_primary"): FOUNDATION,
    ("aws_vpc_security_group_egress_rule", "primary_to_core"): FOUNDATION,
    ("aws_vpc_security_group_egress_rule", "primary_https"): FOUNDATION,
    ("aws_vpc_security_group_egress_rule", "core_to_primary"): FOUNDATION,
    ("aws_vpc_security_group_egress_rule", "core_to_core"): FOUNDATION,
    ("aws_vpc_security_group_egress_rule", "core_https"): FOUNDATION,
    ("aws_vpc_security_group_egress_rule", "service_access_to_primary_8443"): FOUNDATION,
    ("aws_vpc_security_group_egress_rule", "service_access_to_core_8443"): FOUNDATION,
    ("aws_vpc_security_group_egress_rule", "primary_to_service_access_9443"): FOUNDATION,
    ("aws_s3_bucket", "b2"): FOUNDATION,
    ("aws_s3_bucket_versioning", "b2"): FOUNDATION,
    ("aws_s3_bucket_server_side_encryption_configuration", "b2"): FOUNDATION,
    ("aws_s3_bucket_public_access_block", "b2"): FOUNDATION,
    ("aws_s3_bucket_policy", "b2"): FOUNDATION,
    ("aws_iam_role", "emr_service"): FOUNDATION,
    ("aws_iam_role", "emr_ec2"): FOUNDATION,
    ("aws_iam_role_policy_attachment", "emr_service_v2"): FOUNDATION,
    ("aws_iam_role_policy", "emr_service_passrole"): FOUNDATION,
    ("aws_iam_role_policy", "emr_ec2_platform_read"): FOUNDATION,
    ("aws_iam_instance_profile", "emr_ec2"): FOUNDATION,
    ("aws_subnet", "egress"): EGRESS,
    ("aws_route_table", "egress"): EGRESS,
    ("aws_route_table_association", "egress"): EGRESS,
    ("aws_internet_gateway", "egress"): EGRESS,
    ("aws_route", "egress_default_via_igw"): EGRESS,
    ("aws_route", "private_default_via_nat"): EGRESS,
    ("aws_eip", "egress"): EGRESS,
    ("aws_nat_gateway", "egress"): EGRESS,
    ("aws_sns_topic", "watchdog"): WATCHDOG,
    ("aws_cloudwatch_log_group", "watchdog"): WATCHDOG,
    ("aws_lambda_function", "watchdog"): WATCHDOG,
    ("aws_lambda_function_event_invoke_config", "watchdog"): WATCHDOG,
    ("aws_scheduler_schedule_group", "watchdog"): WATCHDOG,
    ("aws_iam_role", "watchdog_lambda"): WATCHDOG,
    ("aws_iam_role", "watchdog_scheduler"): WATCHDOG,
    ("aws_iam_role_policy", "watchdog_lambda_base"): WATCHDOG,
    ("aws_iam_role_policy", "watchdog_scheduler_invoke"): WATCHDOG,
    ("aws_cloudwatch_metric_alarm", "watchdog_errors"): WATCHDOG,
    ("aws_cloudwatch_metric_alarm", "watchdog_throttles"): WATCHDOG,
    ("aws_sns_topic_subscription", "watchdog_email"): NOTIFY,
    ("aws_scheduler_schedule", "attempt"): ARM,
    ("aws_iam_role_policy", "watchdog_attempt"): ARM,
    ("aws_cloudwatch_metric_alarm", "watchdog_missing_invocations"): ARM,
    ("aws_iam_role_policy", "emr_ec2_attempt_s3"): CLUSTER,
    ("aws_emr_cluster", "b2"): CLUSTER,
}

FORBIDDEN_TYPES = {
    "aws_kms_key", "aws_kms_alias", "aws_kms_grant", "aws_instance", "aws_key_pair",
    "aws_security_group_rule", "aws_default_security_group", "aws_network_acl_rule",
    "aws_emr_instance_group", "aws_emr_instance_fleet", "aws_emr_managed_scaling_policy",
    "aws_emr_security_configuration", "aws_ebs_encryption_by_default", "aws_ebs_default_kms_key",
    "aws_vpc_peering_connection", "aws_s3_bucket_lifecycle_configuration", "aws_s3_bucket_acl",
    "aws_s3_object", "aws_lambda_function_url", "aws_lambda_permission", "aws_eip_association",
    "aws_iam_user", "aws_iam_group", "aws_iam_access_key", "aws_iam_policy",
    "aws_iam_user_policy", "aws_iam_policy_attachment", "aws_s3control_bucket",
}

SG_REFS = {
    "${aws_security_group.primary[0].id}": "primary",
    "${aws_security_group.core[0].id}": "core",
    "${aws_security_group.service_access[0].id}": "service_access",
}

ROLE_KEYS = ["emr_service", "emr_ec2", "watchdog_lambda", "watchdog_scheduler"]
TRUST_OF_ROLE = {
    "emr_service": ("trust_emr_service", "elasticmapreduce.amazonaws.com"),
    "emr_ec2": ("trust_emr_ec2", "ec2.amazonaws.com"),
    "watchdog_lambda": ("trust_watchdog_lambda", "lambda.amazonaws.com"),
    "watchdog_scheduler": ("trust_watchdog_scheduler", "scheduler.amazonaws.com"),
}
ROLE_POLICY_MAP = {
    "emr_service_passrole": ("policy_emr_service_passrole", "emr_service"),
    "emr_ec2_platform_read": ("policy_emr_ec2_platform_read", "emr_ec2"),
    "emr_ec2_attempt_s3": ("policy_emr_ec2_attempt_s3", "emr_ec2"),
    "watchdog_lambda_base": ("policy_watchdog_lambda_base", "watchdog_lambda"),
    "watchdog_attempt": ("policy_watchdog_lambda_attempt", "watchdog_lambda"),
    "watchdog_scheduler_invoke": ("policy_watchdog_scheduler_invoke", "watchdog_scheduler"),
}
IDENTITY_DOCS = [
    "policy_emr_service_passrole", "policy_emr_ec2_platform_read", "policy_emr_ec2_attempt_s3",
    "policy_watchdog_lambda_base", "policy_watchdog_lambda_attempt",
    "policy_watchdog_scheduler_invoke", "policy_operator_proposed", "policy_collector_proposed",
]
WATCHDOG_DOCS = ["policy_watchdog_lambda_base", "policy_watchdog_lambda_attempt", "policy_watchdog_scheduler_invoke"]
ATTEMPT_SCOPED_DOCS = ["policy_emr_ec2_attempt_s3", "policy_watchdog_lambda_attempt", "policy_operator_proposed",
                       "policy_collector_proposed"]
UNATTACHED_DOCS = {
    "policy_operator_proposed": "b2_operator_policy_proposed_json",
    "policy_collector_proposed": "b2_collector_policy_proposed_json",
}

# Mutable working storage versus retained evidence (F3).
_B = "${local.bucket_arn}"
_A = "${var.attempt_id}"
MUTABLE_OBJECT_ARNS = {_B + "/runs/" + _A + "/working/*", _B + "/runs/" + _A + "/checkpoints/*"}
EMR_LOGS_ARN = _B + "/runs/" + _A + "/emr-logs/*"
EC2_READ_ONLY_ARNS = {_B + "/artifacts/${local.source_digest_segment}/*", _B + "/runs/" + _A + "/inputs/*"}
EC2_WRITE_ACTIONS = {"s3:PutObject", "s3:DeleteObject", "s3:AbortMultipartUpload", "s3:ListMultipartUploadParts"}
MUTABLE_REQUIRED_ACTIONS = ["s3:GetObject", "s3:PutObject", "s3:DeleteObject", "s3:AbortMultipartUpload",
                            "s3:ListMultipartUploadParts"]
COLLECTOR_PUT_ARNS = {_B + "/runs/" + _A + "/" + p + "/*" for p in ("outputs", "spark-events", "receipts")}
COLLECTOR_READ_ARNS = COLLECTOR_PUT_ARNS | {_B + "/runs/" + _A + "/working/*", EMR_LOGS_ARN}
COLLECTOR_ALLOWED_ACTIONS = {"s3:GetObject", "s3:GetObjectVersion", "s3:ListBucket", "s3:PutObject"}
COLLECTOR_REQUIRED_DENIES = ["s3:DeleteObject", "s3:DeleteObjectVersion", "s3:PutLifecycleConfiguration",
                             "s3:PutBucketVersioning", "s3:PutBucketPolicy", "s3:DeleteBucketPolicy"]
# Sample object ARNs evaluated against the bucket policy with IAM wildcard matching.
MUTABLE_SAMPLE_KEYS = [
    _B + "/runs/" + _A + "/working/outputs/graph/part-00000.parquet",
    _B + "/runs/" + _A + "/working/outputs/graph/_SUCCESS",
    _B + "/runs/" + _A + "/working/spark-events/app-1.inprogress",
    _B + "/runs/" + _A + "/working/spark-events/app-1",
    _B + "/runs/" + _A + "/checkpoints/rdd-0/part-0",
]
RETAINED_SAMPLE_KEYS = [
    _B + "/artifacts/digest/job.jar",
    _B + "/runs/" + _A + "/inputs/manifest.json",
    _B + "/runs/" + _A + "/outputs/graph/part-00000.parquet",
    _B + "/runs/" + _A + "/spark-events/app-1",
    _B + "/runs/" + _A + "/emr-logs/node/log.gz",
    _B + "/runs/" + _A + "/control/intent.json",
    _B + "/runs/" + _A + "/receipts/collection/receipt.json",
    _B + "/runs/previous-attempt/outputs/graph/part-00000.parquet",
    _B + "/runs/previous-attempt/working/outputs/graph/part-00000.parquet",
    _B + "/runs/previous-attempt/checkpoints/rdd-0/part-0",
]
REQUIRED_EXTERNAL_GATES = [
    "M5_XLARGE_EMR_7_14_0_CAPACITY_IN_SELECTED_US_EAST_2_AZ",
    "NOTIFICATION_RECIPIENT_CONFIRMATION",
    "P6_IO_RUNTIME_VERIFICATION_PENDING",
    "P13_COLLECTION_PUBLICATION_IMPLEMENTATION_PENDING",
    # LOG-CONTRACT-01: evidence that no declaration can supply.
    "P13_CAPTURE_TRANSPORT_PENDING",
    "P13_PER_STEP_SUBMIT_JAR_CONFIG_AND_ARGV_RECEIPTS_PENDING",
    "P13_PER_NODE_CLOCK_RECEIPTS_PENDING",
    "P13_GRAPH_CHECKPOINT_INVENTORY_PENDING",
    "LOG_FINALIZATION_AGGREGATION_AND_DELIVERY_COMPLETION_UNPROVEN",
    "TWO_DISTINCT_WORKER_SUCCESSFUL_TASK_JOIN_PENDING",
    "P15_FRESH_EVIDENCE_ASSESSMENT_PENDING",
    "HUMAN_DATED_BUDGET_APPROVAL",
    # BOOTSTRAP-02: the P6 raw TSV request is closed and the P13 freeze-5 checkpoint is accepted, so their
    # pending gates are gone; these stay open.
    "P6_J11_STAGED_PRODUCER_INVENTORY_AND_OBJECT_VERSIONS_PENDING",
    "J11_EXTERNAL_PACKAGING_PROVENANCE_PENDING",
    "J11_ARTIFACT_UPLOAD_VERSION_AND_PRE_CREATE_VERIFICATION_PENDING",
    "J11_EXACT_OBJECT_VERSION_ENCRYPTION_PREFLIGHT_PENDING",
    "LOCAL_BOOTSTRAP_PATH_AND_INTERPRETER_UNVERIFIED",
    "EMR_BOOTSTRAP_ARGUMENT_LENGTH_LIMIT_UNVERIFIED",
    "J11_NODE_RUNTIME_TOOLS_JAVA_AND_LOCALE_UNVERIFIED",
    "J11_POST_NODE_PRE_WORKLOAD_ELIGIBLE_HOST_GATE_PENDING",
]
CLOSED_EXTERNAL_GATES = ["P6_FULL_J11_INVENTORY_PENDING", "P13_J11_CLI_AND_ARTIFACT_CHECKPOINT_PENDING"]
NOTIFICATION_CODES = {"NOTIFICATION_RECIPIENT_MISSING", "NOTIFICATION_CONFIRMATION_MISSING",
                      "NOTIFICATION_CONFIRMATION_BINDING_MISMATCH"}
UUID_RE = re.compile(r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
RFC3339_RE = re.compile(r"\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d+)?(Z|[+-]\d{2}:\d{2})")

ALLOWED_ALLOW_ACTIONS = {
    "iam:PassRole",
    "s3:GetObject", "s3:GetObjectVersion", "s3:ListBucket", "s3:ListBucketVersions",
    "s3:ListBucketMultipartUploads", "s3:PutObject", "s3:AbortMultipartUpload",
    "s3:ListMultipartUploadParts", "s3:DeleteObject",
    "logs:CreateLogStream", "logs:PutLogEvents",
    "elasticmapreduce:ListClusters", "elasticmapreduce:DescribeCluster", "elasticmapreduce:ListSteps",
    "elasticmapreduce:DescribeStep", "elasticmapreduce:ListInstances", "elasticmapreduce:ListInstanceGroups",
    "elasticmapreduce:TerminateJobFlows", "elasticmapreduce:AddJobFlowSteps", "elasticmapreduce:CancelSteps",
    "ec2:DescribeInstances", "ec2:DescribeVolumes", "ec2:DescribeNetworkInterfaces",
    "ec2:DescribeNatGateways", "ec2:DescribeAddresses",
    "sns:Publish", "lambda:InvokeFunction",
}
WILDCARD_OK = {
    "elasticmapreduce:ListClusters", "ec2:DescribeInstances", "ec2:DescribeVolumes",
    "ec2:DescribeNetworkInterfaces", "ec2:DescribeNatGateways", "ec2:DescribeAddresses",
}
AWS_OWNED_READ = {
    "arn:aws:s3:::repo.${var.region}.emr.amazonaws.com/*",
    "arn:aws:s3:::repo.${var.region}.amazonaws.com/*",
    "arn:aws:s3:::${var.region}.elasticmapreduce/*",
    "arn:aws:s3:::prod.${var.region}.appinfo.src/*",
}
EMR_MUTATIONS = {
    "elasticmapreduce:TerminateJobFlows", "elasticmapreduce:AddJobFlowSteps", "elasticmapreduce:CancelSteps",
    "elasticmapreduce:SetTerminationProtection", "elasticmapreduce:ModifyCluster",
    "elasticmapreduce:ModifyInstanceGroups", "elasticmapreduce:PutAutoScalingPolicy",
}
WATCHDOG_FORBIDDEN_PREFIXES = (
    "elasticmapreduce:RunJobFlow", "elasticmapreduce:AddJobFlowSteps", "elasticmapreduce:Put",
    "elasticmapreduce:Modify", "elasticmapreduce:SetTermination", "iam:", "sts:",
    "ec2:Terminate", "ec2:Delete", "ec2:Run", "ec2:Create", "ec2:Modify", "ec2:Release", "ec2:Disassociate",
    "s3:Delete", "s3:PutBucket", "s3:PutLifecycle", "s3:PutEncryption",
)
TAG_CONDITION = {
    "aws:ResourceTag/scholarchain:b2-attempt-id": "${var.attempt_id}",
    "aws:ResourceTag/scholarchain:b2-root": "${local.root_tag_value}",
}

EXPECTED_SPARK = {
    "spark.master": "yarn",
    "spark.submit.deployMode": "cluster",
    "spark.executor.instances": "2",
    "spark.executor.cores": "2",
    "spark.executor.memory": "6g",
    "spark.executor.memoryOverhead": "1024m",
    "spark.driver.memory": "2g",
    "spark.driver.memoryOverhead": "512m",
    "spark.driver.cores": "1",
    "spark.dynamicAllocation.enabled": "false",
    "spark.sql.adaptive.enabled": "false",
    "spark.memory.offHeap.enabled": "false",
    "spark.sql.shuffle.partitions": "8",
    "spark.default.parallelism": "8",
    "spark.eventLog.enabled": "true",
    "spark.eventLog.dir": "${local.working_spark_events_uri}",
    "spark.eventLog.rolling.enabled": "false",
    "spark.sql.execution.datasources.SQLEmrOptimizedCommitProtocol.leverageMagicCommitProtocol": "true",
    "spark.hadoop.mapreduce.fileoutputcommitter.marksuccessfuljobs": "true",
}
EXPECTED_YARN = {
    "yarn.nodemanager.resource.memory-mb": "12288",
    "yarn.nodemanager.resource.cpu-vcores": "4",
    "yarn.scheduler.minimum-allocation-mb": "256",
    "yarn.scheduler.increment-allocation-mb": "256",
    "yarn.scheduler.maximum-allocation-mb": "12288",
}
EXPECTED_CORE_SITE = {
    "mapreduce.outputcommitter.factory.scheme.s3a": "org.apache.hadoop.fs.s3a.commit.S3ACommitterFactory",
    "fs.s3a.committer.magic.enabled": "true",
    "fs.s3a.committer.name": "magicv2",
    "fs.s3a.committer.magic.track.commits.in.memory.enabled": "true",
}
EXPECTED_EBS = {"size": 64, "type": "gp3", "iops": 3000, "throughput": 125, "volumes_per_instance": 1}

EXPECTED_PREFIX_LOCALS = {
    "bucket_arn": "arn:aws:s3:::${var.bucket_name}",
    "runs_prefix": "runs/${var.attempt_id}/",
    "inputs_prefix": "runs/${var.attempt_id}/inputs/",
    "outputs_prefix": "runs/${var.attempt_id}/outputs/",
    "checkpoints_prefix": "runs/${var.attempt_id}/checkpoints/",
    "spark_events_prefix": "runs/${var.attempt_id}/spark-events/",
    "emr_logs_prefix": "runs/${var.attempt_id}/emr-logs/",
    "control_prefix": "runs/${var.attempt_id}/control/",
    "receipts_prefix": "runs/${var.attempt_id}/receipts/",
    "working_outputs_prefix": "runs/${var.attempt_id}/working/outputs/",
    "working_spark_events_prefix": "runs/${var.attempt_id}/working/spark-events/",
    "working_outputs_uri": "s3a://${var.bucket_name}/runs/${var.attempt_id}/working/outputs/",
    "working_spark_events_uri": "s3a://${var.bucket_name}/runs/${var.attempt_id}/working/spark-events/",
    "checkpoints_uri": "s3a://${var.bucket_name}/runs/${var.attempt_id}/checkpoints/",
    "collection_receipts_prefix": "runs/${var.attempt_id}/receipts/collection/",
    "publication_receipts_prefix": "runs/${var.attempt_id}/receipts/publication/",
    "log_uri": "s3://${var.bucket_name}/runs/${var.attempt_id}/emr-logs/",
    "emr_cluster_arn_pattern": "arn:aws:elasticmapreduce:${var.region}:${var.account_id}:cluster/*",
    "watchdog_function_arn": "arn:aws:lambda:${var.region}:${var.account_id}:function:${local.watchdog_function_name}",
    "sns_topic_arn": "arn:aws:sns:${var.region}:${var.account_id}:${local.sns_topic_name}",
    "schedule_group_arn": "arn:aws:scheduler:${var.region}:${var.account_id}:schedule-group/${local.schedule_group_name}",
    "root_tag_value": "infra/emr-b2",
    "attempt_tag_key": "scholarchain:b2-attempt-id",
}

# Retained prefixes of this attempt, named literally. A runs/*/<prefix>/* pattern would also match
# runs/<attempt>/working/<prefix>/... because an IAM wildcard spans "/".
RETAINED_DELETE_DENY = {
    "${local.bucket_arn}/artifacts/*",
    "${local.bucket_arn}/runs/${var.attempt_id}/inputs/*",
    "${local.bucket_arn}/runs/${var.attempt_id}/outputs/*",
    "${local.bucket_arn}/runs/${var.attempt_id}/spark-events/*",
    "${local.bucket_arn}/runs/${var.attempt_id}/emr-logs/*",
    "${local.bucket_arn}/runs/${var.attempt_id}/control/*",
    "${local.bucket_arn}/runs/${var.attempt_id}/receipts/*",
}

# BOOTSTRAP-02: accepted P13 freeze-5 J11 bootstrap wiring. The pins are the work order's accepted inputs.
J11_ARTIFACT_SHA256 = "3769e96abda87d5392767fa835128461520d558069b5d5c8b7a34af85cef92da"
J11_ARTIFACT_SIZE = 328883
J11_ARTIFACT_KEY = "artifacts/%s/j11-localization-bootstrap.sh" % J11_ARTIFACT_SHA256
J11_P6_SOURCE = "5146619fcde560ecb019e084b67965331248c9fe"
J11_ARTIFACT_ARN = _B + "/${local.j11_artifact_key}"
J11_INPUTS_ARN = _B + "/runs/" + _A + "/inputs/j11/*"
J11_RECEIPT_ARN = _B + "/runs/" + _A + "/receipts/j11-localization/i-*.json"
J11_RECEIPT_PREFIX_ARN = _B + "/runs/" + _A + "/receipts/j11-localization/*"
J11_CODES = ["J11_LOCALIZATION_INPUT_MISSING", "J11_LOCALIZATION_BINDING_MISMATCH",
             "J11_LOCALIZATION_SOURCE_PIN_MISMATCH"]
J11_KEY_PATTERN = "^([A-Za-z0-9_=-][A-Za-z0-9._=-]*/)*[A-Za-z0-9_=-][A-Za-z0-9._=-]*$"
J11_PREFIX_PATTERN = "^([A-Za-z0-9_=-][A-Za-z0-9._=-]*/)+$"
J11_PATH_PATTERN = "^(/[A-Za-z0-9_+-][A-Za-z0-9._+-]*)+$"
J11_VERSION_PATTERN = "^[!-~]{1,1024}$"
J11_HEX_PATTERN = "^[0-9a-f]{64}$"
J11_ACCEPTED = {
    "acceptance": "OWNER_ACCEPTED_FREEZE_5_LOCAL_ONLY",
    "p13Baseline": "578b50651421f7f1f6d80a0aca6d7179a39f995c",
    "candidateManifestSha256": "181b183a8cd1b0d390b7d46d12e9876eeedf0168781408f723eb891fdf658ce8",
    "candidateManifestSourceFiles": 25,
    "artifactFileName": "j11-localization-bootstrap.sh",
    "artifactSha256": J11_ARTIFACT_SHA256,
    "artifactSizeBytes": J11_ARTIFACT_SIZE,
    "artifactDigestIsSourceDigest": False,
    "ownerAcceptanceRecord005Sha256": "a3b61bb8f56cf4b950a5741fbfede8313808889c75d154ad55ba5c8b3711f60a",
    "p6SourceCommit": J11_P6_SOURCE,
    "p6JarSha256": "88bd0e4b6e9f80fd016222dc980af6a5f180004e9a78a6db3d6ee95defab1fa2",
}
J11_TSV = {"sha256": "d8c57225219caf93d19365ffd681ef56fcba75313c4e5a9487ba6efe40286feb", "sizeBytes": 4520,
           "entries": 30, "coveredFileBytes": 61960099}
J11_EXPECTED_LOCALS = {
    "j11_artifact_key": J11_ARTIFACT_KEY,
    "j11_inputs_prefix": "runs/${var.attempt_id}/inputs/j11/",
    "j11_receipts_prefix": "runs/${var.attempt_id}/receipts/j11-localization/",
    "j11_destination": "/var/tmp/scholarchain-b2/${var.attempt_id}/j11",
    "j11_launcher_source_path": "${path.module}/bootstrap/launch_j11.py",
    "j11_bootstrap_args": '${concat(["-I", "-c", file(local.j11_launcher_source_path)], local.j11_launcher_args, '
                          '["--"], local.j11_artifact_args)}',
}
J11_LAUNCHER_ARGS = [
    "--bucket", "${try(var.j11_localization.artifact.bucket, null)}",
    "--key", "${try(var.j11_localization.artifact.key, null)}",
    "--version-id", "${try(var.j11_localization.artifact.version_id, null)}",
    "--sha256", "${try(var.j11_localization.artifact.sha256, null)}",
    "--size", "${try(tostring(var.j11_localization.artifact.size_bytes), null)}",
    "--account-id", "${var.account_id}",
    "--region", "${var.region}",
    "--aws", "${try(var.j11_localization.aws_cli_path, null)}",
]
# Accepted P13 caller-facing argv, read from bootstrap/header.sh and j11loc/cli.py (_remote_args and the remote
# subparser). The header adds the subcommand and the three reserved arguments itself.
J11_ARTIFACT_ARGS = [
    "--attempt-id", "${var.attempt_id}",
    "--account-id", "${var.account_id}",
    "--region", "${var.region}",
    "--input-inventory-bucket", "${try(var.j11_localization.inventory.bucket, null)}",
    "--input-inventory-key", "${try(var.j11_localization.inventory.key, null)}",
    "--input-inventory-version-id", "${try(var.j11_localization.inventory.version_id, null)}",
    "--input-inventory-sha256", "${try(var.j11_localization.inventory.sha256, null)}",
    "--destination", "${local.j11_destination}",
    "--receipts-bucket", "${var.bucket_name}",
    "--receipts-prefix", "${local.j11_receipts_prefix}",
    "--java", "${try(var.j11_localization.java_path, null)}",
    "--aws", "${try(var.j11_localization.aws_cli_path, null)}",
    "--create-parents",
]
P13_REMOTE_REQUIRED = {"--attempt-id", "--account-id", "--region", "--input-inventory-bucket", "--input-inventory-key",
                       "--input-inventory-version-id", "--input-inventory-sha256", "--destination",
                       "--receipts-bucket", "--receipts-prefix", "--work-dir", "--java"}
P13_REMOTE_OPTIONAL = {"--create-parents", "--stdout-path", "--stderr-path", "--aws"}
P13_HEADER_RESERVED = {"--work-dir", "--stdout-path", "--stderr-path"}
LAUNCHER_REL = "bootstrap/launch_j11.py"
LAUNCHER_CHECKS_REL = "checks/bootstrap_launcher_checks.py"
LAUNCHER_MAX_BYTES = 8192  # P12 review heuristic for an inline bootstrap argument, not an AWS-documented limit.
LAUNCHER_IMPORTS = {"hashlib", "json", "os", "re", "signal", "stat", "subprocess", "sys", "tempfile"}
LAUNCHER_REQUIRED = [
    '"--version-id", a["--version-id"]', '"--expected-bucket-owner"', '"--region", a["--region"]',
    '"--cli-connect-timeout"', '"--cli-read-timeout"', "timeout=FETCH_TIMEOUT_S", "timeout=RUN_TIMEOUT_S",
    'WORK_PARENT = "/var/tmp"', 'BASH = "/bin/bash"', "tempfile.mkdtemp(", "os.umask(0o077)", "os.O_NOFOLLOW",
    "stat.S_ISREG", "h.hexdigest() != sha256", 'resp.get("VersionId")', 'got != a["--version-id"]',
    "os.lseek(fd, 0, os.SEEK_SET)", '"/proc/self/fd/%d" % fd', "pass_fds=(fd,)", "return rc if rc >= 0 else 128 - rc",
]
LAUNCHER_FORBIDDEN = ["shell=True", "os.system", "eval(", "exec(", "create-cluster", "run-job-flow", "put-object",
                      "delete-object", "rmtree", "os.remove", "os.unlink", "AWS_SECRET", "AWS_ACCESS_KEY",
                      "aws_secret", "urllib", "socket", "B2J11_STUB", "B2J11_FAKE", "os.popen"]
LAUNCHER_CHECKS_FORBIDDEN = ["/usr/bin/aws", "import j11loc", "from j11loc", "ScholarChain-phase13",
                             "ScholarChain-p13-evidence", "urllib", "socket", "http.client", "shell=True"]
LAUNCHER_CHECKS_IMPORTS = {"argparse", "base64", "contextlib", "hashlib", "io", "json", "os", "re", "shutil", "stat",
                           "subprocess", "sys", "tempfile", "time", "types"}
DOC_NEEDLES = ["LOCAL_BOOTSTRAP_PATH_AND_INTERPRETER_UNVERIFIED", "API_ScriptBootstrapActionConfig.html",
               "v6.44.0/website/docs/r/emr_cluster.html.markdown", "reference/emr/create-cluster.html",
               "conditional-writes-enforce.html", "SSE-KMS"]
J11_TRY_RE = re.compile(r"\$\{try\((tostring\()?var\.j11_localization\.[a-z0-9_.]+\)?, null\)\}")

# Readiness codes and the exact or required text of each declared check.
READINESS_EXACT = {
    "INPUT_MODE_NOT_APPROVED": '${var.input_mode != "APPROVED"}',
    "FOUNDATION_DISABLED": "${!var.enable_foundation}",
    "TEMPORARY_EGRESS_DISABLED": "${!var.enable_temporary_egress}",
    "WATCHDOG_INFRASTRUCTURE_DISABLED": "${!var.enable_watchdog_infrastructure}",
    "ATTEMPT_ARM_DISABLED": "${!var.enable_attempt_arm}",
    "SOURCE_PIN_MISSING": "${var.source_commit == null || var.source_digest == null}",
    "JAR_PIN_MISSING": "${var.job_jar == null}",
    "INPUT_PIN_MISSING": "${var.job_input == null}",
    "J11_LOCALIZATION_NOT_WIRED": "${!local.j11_localization_wired}",
    "J11_LOCALIZATION_INPUT_MISSING": "${var.j11_localization == null}",
    "WATCHDOG_ARTIFACT_MISSING": "${var.watchdog_artifact == null}",
    "ATTEMPT_INTENT_MISSING": "${var.attempt_intent == null}",
    "ATTEMPT_ACKNOWLEDGEMENT_MISSING": "${var.attempt_acknowledgement == null}",
    "NOTIFICATION_RECIPIENT_MISSING": "${!local.notification_recipient_present}",
    "NOTIFICATION_CONFIRMATION_MISSING": "${var.notification_confirmation == null}",
}
RECIPIENT_PRESENT = "${try(nonsensitive(length(trimspace(var.notification_email)) > 0), false)}"
READINESS_BINDINGS = {
    "JAR_PIN_BINDING_MISMATCH": [
        "${var.job_jar != null && try(",
        "var.job_jar.bucket != var.bucket_name",
        'startswith(var.job_jar.key, format("artifacts/%s/", var.source_digest))',
    ],
    "INPUT_PIN_BINDING_MISMATCH": [
        "${var.job_input != null && try(",
        "var.job_input.bucket != var.bucket_name",
        "startswith(var.job_input.key, local.inputs_prefix)",
    ],
    "WATCHDOG_ARTIFACT_BINDING_MISMATCH": [
        "${var.watchdog_artifact != null && try(",
        "var.watchdog_artifact.s3_bucket != var.bucket_name",
    ],
    "ATTEMPT_INTENT_BINDING_MISMATCH": [
        "${var.attempt_intent != null && try(",
        "var.attempt_intent.attempt_id != var.attempt_id",
        "var.attempt_intent.account_id != var.account_id",
        "var.attempt_intent.region != var.region",
        "var.attempt_intent.bucket != var.bucket_name",
        "startswith(var.attempt_intent.key, local.control_prefix)",
    ],
    "ATTEMPT_ACKNOWLEDGEMENT_BINDING_MISMATCH": [
        "${var.attempt_acknowledgement != null && try(",
        "var.attempt_acknowledgement.attempt_id != var.attempt_id",
        "var.attempt_acknowledgement.account_id != var.account_id",
        "var.attempt_acknowledgement.region != var.region",
        "var.attempt_acknowledgement.intent_key != var.attempt_intent.key",
        "var.attempt_acknowledgement.intent_version_id != var.attempt_intent.version_id",
        "var.attempt_acknowledgement.intent_sha256 != var.attempt_intent.sha256",
        "var.attempt_acknowledgement.watchdog_code_sha256 != var.watchdog_artifact.code_sha256",
        "var.attempt_acknowledgement.schedule_name != local.schedule_name",
        "startswith(var.attempt_acknowledgement.receipt_key, local.receipts_prefix)",
        "length(var.attempt_acknowledgement.receipt_version_id) == 0",
    ],
    "NOTIFICATION_CONFIRMATION_BINDING_MISMATCH": [
        "${var.notification_confirmation != null && try(",
        "var.notification_confirmation.topic_arn != local.sns_topic_arn",
        "var.notification_confirmation.topic_arn != one(aws_sns_topic.watchdog[*].arn)",
        "var.notification_confirmation.account_id != var.account_id",
        "var.notification_confirmation.region != var.region",
        '!startswith(var.notification_confirmation.subscription_arn, format("%s:", local.sns_topic_arn))',
        "trimprefix(var.notification_confirmation.subscription_arn, format(\"%s:\", local.sns_topic_arn))",
        "var.notification_confirmation.subscription_arn != one(aws_sns_topic_subscription.watchdog_email[*].arn)",
        '!can(timeadd(var.notification_confirmation.confirmed_at_utc, "0s"))',
        "length(trimspace(var.notification_confirmation.confirmation_receipt_id)) == 0",
        "try(nonsensitive(sha256(var.notification_email) != var.notification_confirmation.recipient_sha256), true)",
    ],
    "J11_LOCALIZATION_BINDING_MISMATCH": [
        "${var.j11_localization != null && try(",
        "var.j11_localization.artifact.bucket != var.bucket_name",
        "var.j11_localization.artifact.key != local.j11_artifact_key",
        "var.j11_localization.artifact.sha256 != local.j11_accepted.artifactSha256",
        "var.j11_localization.artifact.size_bytes != local.j11_accepted.artifactSizeBytes",
        "var.j11_localization.artifact.sha256 == var.source_digest",
        '!can(regex("%s", var.j11_localization.artifact.version_id))' % J11_VERSION_PATTERN,
        'var.j11_localization.artifact.version_id == "null"',
        "var.j11_localization.inventory.bucket != var.bucket_name",
        'var.j11_localization.inventory.inventory_class != "PRODUCER"',
        '!can(regex("%s", var.j11_localization.inventory.sha256))' % J11_HEX_PATTERN,
        '!can(regex("%s", var.j11_localization.inventory.version_id))' % J11_VERSION_PATTERN,
        'var.j11_localization.inventory.version_id == "null"',
        '!can(regex("%s", var.j11_localization.inventory.key))' % J11_KEY_PATTERN,
        "!startswith(var.j11_localization.inventory.key, local.j11_inputs_prefix)",
        '!can(regex("%s", var.j11_localization.producer_run_prefix))' % J11_PREFIX_PATTERN,
        "!startswith(var.j11_localization.producer_run_prefix, local.j11_inputs_prefix)",
        "startswith(var.j11_localization.inventory.key, var.j11_localization.producer_run_prefix)",
        'startswith(var.attempt_id, "local-")',
        'startswith(var.attempt_id, "synthetic-")',
        '!can(regex("%s", var.j11_localization.java_path))' % J11_PATH_PATTERN,
        '!can(regex("%s", var.j11_localization.aws_cli_path))' % J11_PATH_PATTERN,
    ],
    "J11_LOCALIZATION_SOURCE_PIN_MISMATCH": [
        "${var.j11_localization != null && try(",
        "var.source_commit != local.j11_accepted.p6SourceCommit",
        "var.job_jar.sha256 != local.j11_accepted.p6JarSha256",
    ],
}
J11_VALIDATION_NEEDLES = [
    "var.j11_localization == null ? true : try(",
    'var.j11_localization.artifact.sha256 == "%s"' % J11_ARTIFACT_SHA256,
    "var.j11_localization.artifact.size_bytes == %d" % J11_ARTIFACT_SIZE,
    'var.j11_localization.artifact.key == "%s"' % J11_ARTIFACT_KEY,
    'var.j11_localization.artifact.version_id != "null"',
    'var.j11_localization.inventory.inventory_class == "PRODUCER"',
    'can(regex("%s", var.j11_localization.inventory.sha256))' % J11_HEX_PATTERN,
    'var.j11_localization.inventory.version_id != "null"',
    'can(regex("%s", var.j11_localization.inventory.key))' % J11_KEY_PATTERN,
    'can(regex("%s", var.j11_localization.producer_run_prefix))' % J11_PREFIX_PATTERN,
    "!startswith(var.j11_localization.inventory.key, var.j11_localization.producer_run_prefix)",
    'can(regex("%s", var.j11_localization.java_path))' % J11_PATH_PATTERN,
    'can(regex("%s", var.j11_localization.aws_cli_path))' % J11_PATH_PATTERN,
]
ACK_FIELDS = [
    "receipt_id", "receipt_key", "receipt_version_id", "attempt_id", "account_id", "region",
    "intent_key", "intent_version_id", "intent_sha256", "watchdog_code_sha256",
    "watchdog_function_version", "schedule_name", "sweep_observed_at_utc",
]
NULLABLE_INPUTS = [
    "source_commit", "source_digest", "job_jar", "job_input", "watchdog_artifact",
    "attempt_intent", "attempt_acknowledgement", "notification_email", "notification_confirmation",
    "j11_localization",
]

# LOG-CONTRACT-01: the exported P12/P13/P15 evidence contract (config.collection.evidenceContract).
J11_BLOCKER = "J11_LOCALIZATION_NOT_WIRED"
EVIDENCE_VERSION = "b2-evidence-contract/v1-draft"
SELECTED_JAR_SHA256 = "88bd0e4b6e9f80fd016222dc980af6a5f180004e9a78a6db3d6ee95defab1fa2"
EVIDENCE_STEPS = ["GRAPH", "R4"]
OBSERVED_SLOT_KEYS = {"receipts", "hostReceipts", "observedNodes"}
JAR_RECEIPT_FIELDS = ["attemptId", "graphRunId", "stepId", "argv", "sourceArtifactLocator", "sourceArtifactVersionId",
                      "resolvedSubmittedJarLocator", "sizeBytes", "actualSubmittedJarSha256", "verifiedAtUtc"]
SUBMITTED_CONFIG_FIELDS = ["stepId", "argv", "submittedProperties", "propertiesFilesWithSha256",
                           "resolvedSubmittedSparkSettings"]
SUBMITTED_RESOLVED_KEYS = [
    "spark.sql.adaptive.enabled", "spark.eventLog.enabled", "spark.eventLog.dir", "spark.eventLog.rolling.enabled",
    "spark.executor.instances", "spark.executor.cores", "spark.executor.memory", "spark.driver.cores",
    "spark.driver.memory", "spark.default.parallelism", "spark.sql.shuffle.partitions",
    "spark.sql.execution.datasources.SQLEmrOptimizedCommitProtocol.leverageMagicCommitProtocol",
    "mapreduce.outputcommitter.factory.scheme.s3a", "fs.s3a.committer.name",
]
CLOCK_FIELDS = ["instanceId", "clockSourceOrReference", "observedAtUtc", "synchronizationState", "observedOffset",
                "offsetUnits", "offsetSignAndReferenceConvention", "uncertainty", "rawMeasurementReceiptOrSha256"]
CHECKPOINT_FIELDS = ["declaredRoot", "resolvedSparkCheckpointDir", "generatedChildPath", "filesystem", "attemptId",
                     "applicationId", "applicationAttemptId", "capturedAtUtc", "recursiveListing", "retainedFileSha256"]
CHECKPOINT_ENTRY_FIELDS = ["relativePath", "type", "sizeBytes", "objectVersionIdWhereApplicable"]
LOG_ITEM_STATES = ["COLLECTED", "VERIFIED_EMPTY", "NOT_APPLICABLE", "PENDING", "MISSING"]
LOG_INCOMPLETE_WHEN = ["REQUIRED_ITEM_PENDING", "REQUIRED_ITEM_MISSING", "FINALIZATION_UNPROVEN",
                       "AGGREGATION_UNPROVEN", "DELIVERY_UNPROVEN"]
LOG_NOT_COMPLETION = ["TERMINAL_CLUSTER_STATE", "TWO_UNCHANGED_LISTINGS"]
EVENT_LOG_GATE_REQUIRES = ["FINAL_OBJECT_WITHOUT_INPROGRESS_SUFFIX", "PARSEABLE_FULL_EVENT_STREAM",
                           "MATCHING_APPLICATION_AND_ATTEMPT_ID", "APPLICATION_END_EVENT",
                           "EXACT_SOURCE_VERSION_AND_SHA256_TO_RETAINED_BINDING"]
TWO_WORKER_JOIN = ["SUCCESSFUL_TASK_ATTEMPTS", "EXECUTOR_IDS_AND_LIFETIMES", "YARN_CONTAINERS",
                   "OBSERVED_EC2_WORKER_INSTANCE_IDS"]
PUBLICATION_COMPLETE_REQUIRES = [
    "EXPECTED_FILE_SET_PRESENT", "DESTINATION_READBACK", "DESTINATION_SHA256_MATCH", "DESTINATION_CLOSED_WORLD_LISTING",
    "PER_STEP_SUBMIT_AND_CONFIG_RECEIPTS", "J11_LOCALIZATION_RECEIPTS", "GRAPH_CHECKPOINT_INVENTORY",
    "REQUIRED_LOG_ITEMS_RESOLVED", "LOG_FINALIZATION_AGGREGATION_AND_DELIVERY_PROVEN",
]
MAPPING_FIELDS = ["sourceBucket", "sourceKey", "sourceVersionId", "retainedBucket", "retainedKey", "retainedVersionId",
                  "relativePath", "sizeBytes", "sha256", "readbackResult"]
EXPECTED_LAYOUT = {
    "runsPrefix": "${local.runs_prefix}",
    "workingSparkEventsPrefix": "${local.working_spark_events_prefix}",
    "workingGraphOutputsPrefix": "${local.working_outputs_prefix}graph/",
    "workingR4OutputsPrefix": "${local.working_outputs_prefix}r4/",
    "retainedSparkEventsPrefix": "${local.spark_events_prefix}",
    "retainedGraphOutputsPrefix": "${local.outputs_prefix}graph/",
    "retainedR4OutputsPrefix": "${local.outputs_prefix}r4/",
    "collectionReceiptsPrefix": "${local.collection_receipts_prefix}",
    "publicationReceiptsPrefix": "${local.publication_receipts_prefix}",
    "emrLogsPrefix": "${local.emr_logs_prefix}",
    "originalRootMapping": "EXTERNAL_RECEIPT_NEVER_MANIFEST_REWRITE",
}

VAR_RE = re.compile(r"(?<![\w.])var\.([A-Za-z_][A-Za-z0-9_]*)")
LOCAL_RE = re.compile(r"(?<![\w.])local\.([A-Za-z_][A-Za-z0-9_]*)")
RES_RE = re.compile(r"(?<![\w.])(aws_[a-z0-9_]+)\.([A-Za-z_][A-Za-z0-9_-]*)")
DATA_RE = re.compile(r"(?<![\w.])data\.([a-z0-9_]+)\.([A-Za-z_][A-Za-z0-9_-]*)")
ADDR_RE = re.compile(r"(aws_[a-z0-9_]+)\.([A-Za-z_][A-Za-z0-9_-]*)")


# ---------------------------------------------------------------- loading


def load_model(root):
    tf = {}
    for path in sorted(root.glob("*.tf.json")):
        tf[path.name] = json.loads(path.read_text(encoding="utf-8"))
    listing = []
    texts = {}
    for path in sorted(root.rglob("*")):
        rel_parts = path.relative_to(root).parts
        if "__pycache__" in rel_parts:
            continue
        rel = "/".join(rel_parts)
        listing.append(rel + "/" if path.is_dir() else rel)
        if path.is_file() and path.suffix in (".json", ".md", ".py"):
            texts[rel] = path.read_text(encoding="utf-8")

    def read_json(*parts):
        return json.loads(root.joinpath(*parts).read_text(encoding="utf-8"))

    return {
        "tf": tf,
        "preview": read_json("examples", "LOCAL_PREVIEW.tfvars.json"),
        "schema": read_json("contract", "b2-infra-contract.schema.json"),
        "example": read_json("contract", "b2-infra-contract.example.json"),
        "listing": listing,
        "texts": texts,
    }


class View:
    """Merged, read-only view of the Terraform JSON documents."""

    def __init__(self, model):
        self.resources = {}
        self.data = {}
        self.variables = {}
        self.locals = {}
        self.outputs = {}
        self.terraform = []
        self.providers = []
        self.modules = {}
        self.unknown = []
        self.duplicates = []
        for fname in sorted(model["tf"]):
            doc = model["tf"][fname]
            if not isinstance(doc, dict):
                self.unknown.append("%s: top level is not an object" % fname)
                continue
            for key in sorted(doc):
                val = doc[key]
                if key == "//":
                    continue
                if key in ("resource", "data"):
                    target = self.resources if key == "resource" else self.data
                    for rtype in sorted(val):
                        for rname in sorted(val[rtype]):
                            if rname == "//":
                                continue
                            if (rtype, rname) in target:
                                self.duplicates.append("%s.%s" % (rtype, rname))
                            target[(rtype, rname)] = val[rtype][rname]
                elif key == "variable":
                    self._merge(self.variables, val, "variable")
                elif key == "locals":
                    for block in (val if isinstance(val, list) else [val]):
                        self._merge(self.locals, block, "local")
                elif key == "output":
                    self._merge(self.outputs, val, "output")
                elif key == "terraform":
                    self.terraform.extend(val if isinstance(val, list) else [val])
                elif key == "provider":
                    self.providers.append(val)
                elif key == "module":
                    self._merge(self.modules, val, "module")
                else:
                    self.unknown.append("%s: unexpected top-level key %r" % (fname, key))

    def _merge(self, target, block, kind):
        for name in sorted(block):
            if name == "//":
                continue
            if name in target:
                self.duplicates.append("%s.%s" % (kind, name))
            target[name] = block[name]

    def res(self, rtype, rname):
        body = self.resources.get((rtype, rname))
        return body if isinstance(body, dict) else {}


# ---------------------------------------------------------------- helpers


def interpolations(text):
    """Inner text of each ${...} in a template string, brace balanced."""
    out = []
    i = 0
    while True:
        j = text.find("${", i)
        if j < 0:
            return out
        if j > 0 and text[j - 1] == "$":
            i = j + 2
            continue
        depth = 0
        k = j + 1
        while k < len(text):
            ch = text[k]
            if ch == "{":
                depth += 1
            elif ch == "}":
                depth -= 1
                if depth == 0:
                    break
            k += 1
        out.append(text[j + 2:k])
        i = k + 1


def walk_strings(value):
    if isinstance(value, str):
        yield value
    elif isinstance(value, dict):
        for key in sorted(value):
            if key == "//":
                continue
            yield from walk_strings(value[key])
    elif isinstance(value, list):
        for item in value:
            yield from walk_strings(item)


def refs_of(value):
    found = {"var": set(), "local": set(), "res": set(), "data": set()}
    for s in walk_strings(value):
        for expr in interpolations(s):
            found["var"].update(VAR_RE.findall(expr))
            found["local"].update(LOCAL_RE.findall(expr))
            found["res"].update(RES_RE.findall(expr))
            found["data"].update(DATA_RE.findall(expr))
    return found


def body_refs(body):
    if not isinstance(body, dict):
        return refs_of(body), []
    found = refs_of({k: v for k, v in body.items() if k != "depends_on"})
    bad = []
    deps = body.get("depends_on", [])
    for dep in deps if isinstance(deps, list) else [deps]:
        match = ADDR_RE.fullmatch(dep) if isinstance(dep, str) else None
        if match:
            found["res"].add((match.group(1), match.group(2)))
        else:
            bad.append(dep)
    return found, bad


def blk(value):
    if isinstance(value, list) and len(value) == 1 and isinstance(value[0], dict):
        return value[0]
    if isinstance(value, dict):
        return value
    return None


def lifecycle(body):
    return blk(body.get("lifecycle")) or {}


def preconditions(body):
    pre = lifecycle(body).get("precondition", [])
    if isinstance(pre, dict):
        pre = [pre]
    return [p.get("condition", "") for p in pre if isinstance(p, dict)]


def as_list(value):
    if value is None:
        return []
    return value if isinstance(value, list) else [value]


def statements(doc):
    if not isinstance(doc, dict):
        return []
    sts = doc.get("Statement", [])
    sts = sts if isinstance(sts, list) else [sts]
    return [s for s in sts if isinstance(s, dict)]


def strict_equal(a, b):
    if isinstance(a, bool) or isinstance(b, bool):
        return type(a) is type(b) and a == b
    return a == b


def deps_of(body):
    deps = body.get("depends_on", [])
    return deps if isinstance(deps, list) else []


def iam_glob(pattern, value):
    """IAM resource wildcard match: * spans any characters, including '/'; ? is one character."""
    if not isinstance(pattern, str) or not isinstance(value, str):
        return False
    rx = "".join(".*" if ch == "*" else "." if ch == "?" else re.escape(ch) for ch in pattern)
    return re.fullmatch(rx, value, re.S) is not None


# ---------------------------------------------------------------- checks


def check_root_settings(v, model):
    errs = []
    if len(v.terraform) != 1:
        errs.append("exactly one terraform block is required, found %d" % len(v.terraform))
    tb = v.terraform[0] if v.terraform and isinstance(v.terraform[0], dict) else {}
    if tb.get("required_version") != "~> 1.11.1":
        errs.append("required_version must be '~> 1.11.1'")
    rp = tb.get("required_providers", {})
    rp = blk(rp) or {}
    if set(rp) != {"aws"}:
        errs.append("required_providers must declare only aws, found %s" % sorted(rp))
    if rp.get("aws") != {"source": "hashicorp/aws", "version": "= 6.44.0"}:
        errs.append("aws provider must be hashicorp/aws pinned to exactly '= 6.44.0'")
    if "cloud" in tb:
        errs.append("a cloud block is not allowed; state uses the approved partial S3 backend")
    backend = tb.get("backend")
    if not isinstance(backend, dict) or set(backend) != {"s3"}:
        errs.append("backend must be exactly one partial s3 backend (no local or other backend)")
    else:
        cfg = blk(backend["s3"]) or {}
        extra = set(cfg) - {"encrypt", "use_lockfile"}
        if extra:
            errs.append("backend s3 declares %s; bucket, key, region, and credentials must come only from "
                        "an approved external -backend-config" % sorted(extra))
        if cfg.get("encrypt") is not True or cfg.get("use_lockfile") is not True:
            errs.append("backend s3 must set encrypt = true and use_lockfile = true")
    names = []
    for block in v.providers:
        for item in (block if isinstance(block, list) else [block]):
            if isinstance(item, dict):
                names.extend(sorted(item))
    if names != ["aws"]:
        errs.append("exactly one provider block (aws) is allowed, found %s" % names)
    aws = {}
    for block in v.providers:
        for item in (block if isinstance(block, list) else [block]):
            if isinstance(item, dict) and "aws" in item:
                aws = blk(item["aws"]) or {}
    if aws.get("region") != "${var.region}":
        errs.append("provider region must be ${var.region}")
    if aws.get("allowed_account_ids") != ["${var.account_id}"]:
        errs.append("provider allowed_account_ids must be exactly [${var.account_id}]")
    for key in ("access_key", "secret_key", "token", "profile", "shared_credentials_files",
                "shared_config_files", "assume_role", "assume_role_with_web_identity"):
        if key in aws:
            errs.append("provider must not declare credentials or role settings (%s)" % key)
    if v.modules:
        errs.append("module blocks are not allowed (no shared module or vector-root dependency): %s"
                    % sorted(v.modules))
    if v.data:
        errs.append("data sources are not used by this root; found %s"
                    % sorted("%s.%s" % a for a in v.data))
    errs.extend(v.unknown)
    for fname in sorted(model["tf"]):
        for s in walk_strings(model["tf"][fname]):
            low = s.lower()
            for needle in ("infra/terraform", "../", "terraform_remote_state", "s3vectors", "archive_file"):
                if needle in low:
                    errs.append("%s: forbidden dependency text %r in %r" % (fname, needle, s[:80]))
    return errs


def check_files(v, model):
    errs = []
    names = set()
    for entry in model["listing"]:
        name = entry.rstrip("/")
        names.add(name)
        base = name.split("/")[-1]
        if base in (".terraform", ".terraform.lock.hcl") or name.startswith(".terraform/"):
            errs.append("%s must not exist; init and the dependency lock file are later approved gates" % name)
        if ".tfstate" in base or base.endswith(".tfplan") or base == "tfplan":
            errs.append("%s: state or plan files must not exist in the candidate" % name)
        if base.endswith(".tf"):
            errs.append("%s: native HCL files are outside the static model; use *.tf.json" % name)
        if (base.endswith(".tfvars") or base.endswith(".tfvars.json")) and not name.startswith("examples/"):
            errs.append("%s: real var-files must not live in this root" % name)
        if ".auto.tfvars" in base:
            errs.append("%s: auto-loaded var-files are not allowed" % name)
    for required in ("versions.tf.json", "providers.tf.json", "variables.tf.json", "locals.tf.json",
                     "network.tf.json", "storage.tf.json", "iam.tf.json", "watchdog.tf.json",
                     "cluster.tf.json", "outputs.tf.json", "README.md", "DOCS-REFERENCES.md",
                     "checks/static_checks.py", "contract/b2-infra-contract.schema.json",
                     "contract/b2-infra-contract.example.json", "examples/LOCAL_PREVIEW.tfvars.json",
                     LAUNCHER_REL, LAUNCHER_CHECKS_REL):
        if required not in names:
            errs.append("required file %s is missing" % required)
    return errs


def check_references(v, model):
    errs = ["duplicate declaration: %s" % d for d in v.duplicates]
    edges = {}
    used_vars = set()
    used_locals = set()

    def verify(where, found, bad_deps=()):
        for name in sorted(found["var"]):
            used_vars.add(name)
            if name not in v.variables:
                errs.append("%s references undefined var.%s" % (where, name))
        for name in sorted(found["local"]):
            used_locals.add(name)
            if name not in v.locals:
                errs.append("%s references undefined local.%s" % (where, name))
        for addr in sorted(found["res"]):
            if addr not in v.resources:
                errs.append("%s references undefined resource %s.%s" % (where, addr[0], addr[1]))
        for addr in sorted(found["data"]):
            errs.append("%s references data source data.%s.%s" % (where, addr[0], addr[1]))
        for dep in bad_deps:
            errs.append("%s has an invalid depends_on entry %r" % (where, dep))

    for addr in sorted(v.resources):
        found, bad = body_refs(v.resources[addr])
        verify("%s.%s" % addr, found, bad)
        edges[("res",) + addr] = {("res",) + r for r in found["res"]} | {("local", n) for n in found["local"]}
    for name in sorted(v.locals):
        found = refs_of(v.locals[name])
        verify("local.%s" % name, found)
        edges[("local", name)] = {("res",) + r for r in found["res"]} | {("local", n) for n in found["local"]}
    for name in sorted(v.outputs):
        verify("output.%s" % name, refs_of(v.outputs[name]))
    for block in v.providers:
        verify("provider", refs_of(block))
    for name in sorted(v.variables):
        found = refs_of(v.variables[name].get("validation", []) if isinstance(v.variables[name], dict) else [])
        for ref in sorted(found["var"]):
            if ref not in v.variables:
                errs.append("variable %s validation references undefined var.%s" % (name, ref))
        if found["res"] or found["local"]:
            errs.append("variable %s validation must not reference resources or locals" % name)
    for name in sorted(set(v.variables) - used_vars):
        errs.append("variable %s is declared but never used" % name)
    for name in sorted(set(v.locals) - used_locals):
        errs.append("local %s is declared but never used" % name)
    cycle = find_cycle(edges)
    if cycle:
        errs.append("dependency cycle: %s" % " -> ".join(".".join(n[1:]) for n in cycle))
    return errs


def find_cycle(edges):
    white, gray, black = 0, 1, 2
    color = {n: white for n in edges}
    for start in sorted(edges):
        if color[start] != white:
            continue
        color[start] = gray
        path = [start]
        stack = [iter(sorted(edges.get(start, ())))]
        while stack:
            nxt = next(stack[-1], None)
            if nxt is None:
                color[path[-1]] = black
                stack.pop()
                path.pop()
                continue
            if nxt not in color:
                continue
            if color[nxt] == gray:
                return path[path.index(nxt):] + [nxt]
            if color[nxt] == white:
                color[nxt] = gray
                path.append(nxt)
                stack.append(iter(sorted(edges.get(nxt, ()))))
    return None


def check_toggles(v, model):
    errs = []
    for count_local, var in sorted(TOGGLE_OF_COUNT.items()):
        decl = v.variables.get(var)
        if not isinstance(decl, dict):
            errs.append("toggle variable %s is missing" % var)
            continue
        if decl.get("type") != "bool" or decl.get("default", "MISSING") is not False \
                or decl.get("nullable") is not False:
            errs.append("toggle %s must be a non-nullable bool defaulting to false" % var)
        if v.locals.get(count_local) != "${var.%s ? 1 : 0}" % var:
            errs.append("local.%s must be exactly ${var.%s ? 1 : 0}" % (count_local, var))
    ns = v.locals.get(NOTIFY)
    if not (isinstance(ns, str) and "var.enable_watchdog_infrastructure &&" in ns
            and "local.notification_recipient_present" in ns):
        errs.append("local.%s must require watchdog infrastructure and a non-blank recipient" % NOTIFY)
    if v.locals.get("notification_recipient_present") != RECIPIENT_PRESENT:
        errs.append("local.notification_recipient_present must be exactly %s" % RECIPIENT_PRESENT)
    actual = set(v.resources)
    for addr in sorted(actual - set(PHASE_OF)):
        errs.append("unexpected resource %s.%s (not in the reviewed phase map)" % addr)
    for addr in sorted(set(PHASE_OF) - actual):
        errs.append("required resource %s.%s is missing" % addr)
    for addr in sorted(actual & set(PHASE_OF)):
        want = "${local.%s}" % PHASE_OF[addr]
        if v.resources[addr].get("count") != want:
            errs.append("%s.%s count must be %s, found %r" % (addr[0], addr[1], want, v.resources[addr].get("count")))
    return errs


def check_forbidden_types(v, model):
    return ["forbidden resource type %s.%s" % addr for addr in sorted(v.resources) if addr[0] in FORBIDDEN_TYPES]


def check_network(v, model):
    errs = []
    for addr in sorted(v.resources):
        rtype, rname = addr
        body = v.resources[addr] if isinstance(v.resources[addr], dict) else {}
        where = "%s.%s" % addr
        if rtype == "aws_security_group":
            if "ingress" in body or "egress" in body:
                errs.append("%s must not use inline ingress or egress rules" % where)
            if body.get("revoke_rules_on_delete") is not True:
                errs.append("%s must set revoke_rules_on_delete = true" % where)
            if (body.get("tags") or {}).get("for-use-with-amazon-emr-managed-policies") != "true":
                errs.append("%s needs the for-use-with-amazon-emr-managed-policies tag" % where)
            if body.get("vpc_id") != "${aws_vpc.b2[0].id}":
                errs.append("%s must be in the dedicated B2 VPC" % where)
        elif rtype == "aws_vpc_security_group_ingress_rule":
            target = SG_REFS.get(body.get("security_group_id"))
            source = SG_REFS.get(body.get("referenced_security_group_id"))
            proto = str(body.get("ip_protocol"))
            if target is None:
                errs.append("%s must attach to a B2 security group" % where)
            for key in ("cidr_ipv4", "cidr_ipv6", "prefix_list_id"):
                if key in body:
                    errs.append("%s: ingress from %s is not allowed (no CIDR or public ingress)" % (where, key))
            if source is None:
                errs.append("%s: ingress source must be a B2 security group" % where)
            if proto == "-1":
                if target not in ("primary", "core") or source not in ("primary", "core"):
                    errs.append("%s: all-protocol ingress is allowed only between primary and core" % where)
            else:
                fp, tp = body.get("from_port"), body.get("to_port")
                if not isinstance(fp, int) or not isinstance(tp, int) or isinstance(fp, bool):
                    errs.append("%s: ports must be explicit integers" % where)
                elif fp <= 22 <= tp:
                    errs.append("%s: SSH ingress is not allowed" % where)
                elif (fp, tp) not in ((8443, 8443), (9443, 9443)) or proto != "tcp":
                    errs.append("%s: unexpected ingress %s %s-%s" % (where, proto, fp, tp))
        elif rtype == "aws_vpc_security_group_egress_rule":
            target = SG_REFS.get(body.get("security_group_id"))
            proto = str(body.get("ip_protocol"))
            if target is None:
                errs.append("%s must attach to a B2 security group" % where)
            if "cidr_ipv6" in body or "prefix_list_id" in body:
                errs.append("%s: IPv6 or prefix-list egress is not declared by B2" % where)
            if "cidr_ipv4" in body:
                if "referenced_security_group_id" in body:
                    errs.append("%s: mixes CIDR and group destinations" % where)
                if not (proto == "tcp" and body.get("from_port") == 443 and body.get("to_port") == 443):
                    errs.append("%s: CIDR egress is limited to tcp/443" % where)
                if target == "service_access":
                    errs.append("%s: service access group gets no CIDR egress" % where)
            else:
                dest = SG_REFS.get(body.get("referenced_security_group_id"))
                if dest is None:
                    errs.append("%s: egress destination must be a B2 security group" % where)
                if proto == "-1" and (target not in ("primary", "core") or dest not in ("primary", "core")):
                    errs.append("%s: all-protocol egress is allowed only between primary and core" % where)
                elif proto != "-1" and (proto != "tcp" or (body.get("from_port"), body.get("to_port"))
                                        not in ((8443, 8443), (9443, 9443))):
                    errs.append("%s: unexpected group egress %s %s-%s"
                                % (where, proto, body.get("from_port"), body.get("to_port")))
        elif rtype == "aws_subnet":
            if body.get("map_public_ip_on_launch") is not False:
                errs.append("%s must set map_public_ip_on_launch = false" % where)
            for key in ("assign_ipv6_address_on_creation", "ipv6_cidr_block", "ipv6_native"):
                if key in body:
                    errs.append("%s: IPv6 settings are not part of B2" % where)
        elif rtype == "aws_vpc_endpoint":
            if body.get("vpc_endpoint_type") != "Gateway" or body.get("service_name") != "com.amazonaws.${var.region}.s3":
                errs.append("%s: only the S3 gateway endpoint is allowed (no paid interface endpoints)" % where)
            if body.get("route_table_ids") != ["${aws_route_table.private_a[0].id}", "${aws_route_table.private_b[0].id}"]:
                errs.append("%s must serve both private route tables" % where)
        elif rtype == "aws_route":
            if "gateway_id" in body and not (rname == "egress_default_via_igw"
                                             and body.get("route_table_id") == "${aws_route_table.egress[0].id}"):
                errs.append("%s: an internet gateway route is allowed only in the egress route table" % where)
    sa = v.res("aws_vpc_security_group_ingress_rule", "service_access_from_primary_9443")
    if not (sa.get("from_port") == 9443 and sa.get("to_port") == 9443 and sa.get("ip_protocol") == "tcp"
            and SG_REFS.get(sa.get("security_group_id")) == "service_access"
            and SG_REFS.get(sa.get("referenced_security_group_id")) == "primary"):
        errs.append("the service access group needs tcp/9443 ingress from the primary group")
    pe = v.res("aws_vpc_security_group_egress_rule", "primary_to_service_access_9443")
    if not (pe.get("from_port") == 9443 and pe.get("to_port") == 9443 and pe.get("ip_protocol") == "tcp"
            and SG_REFS.get(pe.get("security_group_id")) == "primary"
            and SG_REFS.get(pe.get("referenced_security_group_id")) == "service_access"
            and not any(k in pe for k in ("cidr_ipv4", "cidr_ipv6", "prefix_list_id"))):
        errs.append("the primary group needs tcp/9443 egress to the service access group with no CIDR "
                    "(sender side; AWS does not add it for custom managed groups on EMR 5.30 through 7.x)")
    expected_az = {
        "private_a": "${var.availability_zone_a}",
        "private_b": "${var.availability_zone_b}",
        "egress": "${local.selected_az}",
    }
    for name, az in sorted(expected_az.items()):
        if v.res("aws_subnet", name).get("availability_zone") != az:
            errs.append("aws_subnet.%s availability_zone must be %s" % (name, az))
    if v.locals.get("selected_az") != '${var.attempt_az == "a" ? var.availability_zone_a : var.availability_zone_b}':
        errs.append("local.selected_az must select one of the two explicit AZ inputs by attempt_az")
    for name, rtype in (("selected_private_subnet_id", "aws_subnet"),
                        ("selected_private_route_table_id", "aws_route_table")):
        val = v.locals.get(name)
        if not (isinstance(val, str) and val.startswith('${var.attempt_az == "a" ? one(%s.private_a[*].id)' % rtype)
                and "one(%s.private_b[*].id)" % rtype in val):
            errs.append("local.%s must select the attempt-AZ private %s" % (name, rtype))
    for name in ("private_a", "private_b"):
        assoc = v.res("aws_route_table_association", name)
        if assoc.get("route_table_id") != "${aws_route_table.%s[0].id}" % name \
                or assoc.get("subnet_id") != "${aws_subnet.%s[0].id}" % name:
            errs.append("aws_route_table_association.%s must pair the private subnet with its private route table" % name)
    nats = [a for a in v.resources if a[0] == "aws_nat_gateway"]
    eips = [a for a in v.resources if a[0] == "aws_eip"]
    if len(nats) != 1 or len(eips) != 1:
        errs.append("exactly one NAT gateway and one EIP are allowed")
    nat = v.res("aws_nat_gateway", "egress")
    if nat.get("connectivity_type") != "public" or nat.get("availability_mode") != "zonal" \
            or nat.get("subnet_id") != "${aws_subnet.egress[0].id}" \
            or nat.get("allocation_id") != "${aws_eip.egress[0].id}" \
            or "aws_internet_gateway.egress" not in deps_of(nat):
        errs.append("aws_nat_gateway.egress must be one zonal public NAT in the attempt-AZ egress subnet")
    if v.res("aws_eip", "egress").get("domain") != "vpc":
        errs.append("aws_eip.egress must set domain = vpc")
    route = v.res("aws_route", "private_default_via_nat")
    if route.get("route_table_id") != "${local.selected_private_route_table_id}" \
            or route.get("nat_gateway_id") != "${aws_nat_gateway.egress[0].id}" \
            or route.get("destination_cidr_block") != "0.0.0.0/0":
        errs.append("aws_route.private_default_via_nat must route only the attempt-AZ private table to the NAT")
    attrs = blk(v.res("aws_emr_cluster", "b2").get("ec2_attributes")) or {}
    for key in ("key_name", "additional_master_security_groups", "additional_slave_security_groups", "subnet_ids"):
        if key in attrs:
            errs.append("aws_emr_cluster.b2 ec2_attributes must not set %s" % key)
    return errs


def check_storage(v, model):
    errs = []
    bucket = v.res("aws_s3_bucket", "b2")
    if bucket.get("bucket") != "${var.bucket_name}":
        errs.append("aws_s3_bucket.b2 must use var.bucket_name")
    if bucket.get("force_destroy") is not False:
        errs.append("aws_s3_bucket.b2 must set force_destroy = false explicitly")
    if lifecycle(bucket).get("prevent_destroy") is not True:
        errs.append("aws_s3_bucket.b2 must set lifecycle prevent_destroy = true")
    for key in ("acl", "grant", "policy", "lifecycle_rule", "website", "versioning", "cors_rule",
                "server_side_encryption_configuration", "replication_configuration", "logging"):
        if key in bucket:
            errs.append("aws_s3_bucket.b2 must not use inline %s" % key)
    vc = blk(v.res("aws_s3_bucket_versioning", "b2").get("versioning_configuration")) or {}
    if vc.get("status") != "Enabled":
        errs.append("bucket versioning must be Enabled")
    rule = blk(v.res("aws_s3_bucket_server_side_encryption_configuration", "b2").get("rule")) or {}
    default = blk(rule.get("apply_server_side_encryption_by_default")) or {}
    if default.get("sse_algorithm") != "AES256" or "kms_master_key_id" in default:
        errs.append("bucket encryption must be SSE-S3 (AES256) with no KMS key")
    pab = v.res("aws_s3_bucket_public_access_block", "b2")
    for key in ("block_public_acls", "block_public_policy", "ignore_public_acls", "restrict_public_buckets"):
        if pab.get(key) is not True:
            errs.append("public access block %s must be true" % key)
    pol = v.res("aws_s3_bucket_policy", "b2")
    if pol.get("policy") != "${jsonencode(local.policy_bucket_b2)}":
        errs.append("aws_s3_bucket_policy.b2 must render local.policy_bucket_b2")
    if "aws_s3_bucket_public_access_block.b2" not in deps_of(pol):
        errs.append("aws_s3_bucket_policy.b2 must depend on the public access block")
    sts = statements(v.locals.get("policy_bucket_b2"))
    bucket_arn = "${local.bucket_arn}"
    role_arns = {"${local.role_arns.%s}" % r for r in ROLE_KEYS}
    for st in sts:
        if st.get("Effect") != "Deny":
            errs.append("bucket policy statement %r must be a Deny; the bucket policy grants nothing" % st.get("Sid"))
    tls = [st for st in sts if st.get("Effect") == "Deny" and st.get("Principal") == "*"
           and "s3:*" in as_list(st.get("Action"))
           and {bucket_arn, bucket_arn + "/*"} <= set(as_list(st.get("Resource")))
           and ((st.get("Condition") or {}).get("Bool") or {}).get("aws:SecureTransport") == "false"]
    if not tls:
        errs.append("bucket policy must deny every non-HTTPS request")

    def deny_for_roles(action, needed):
        for st in sts:
            if st.get("Effect") != "Deny" or action not in as_list(st.get("Action")):
                continue
            if not set(needed) <= set(as_list(st.get("Resource"))):
                continue
            cond = st.get("Condition") or {}
            principals = set(as_list((cond.get("ArnEquals") or {}).get("aws:PrincipalArn")))
            principals |= set(as_list((cond.get("ArnLike") or {}).get("aws:PrincipalArn")))
            if role_arns <= principals:
                return True
        return False

    if not deny_for_roles("s3:DeleteObjectVersion", [bucket_arn + "/*"]):
        errs.append("bucket policy must deny version purge to every B2 role")
    if not deny_for_roles("s3:DeleteObject", sorted(RETAINED_DELETE_DENY)):
        errs.append("bucket policy must deny retained-prefix deletes to every B2 role")

    def delete_deny_matches(st, key):
        if st.get("Effect") != "Deny" or "s3:DeleteObject" not in as_list(st.get("Action")):
            return False
        if "Resource" in st and any(iam_glob(r, key) for r in as_list(st.get("Resource"))):
            return True
        if "NotResource" in st and not any(iam_glob(r, key) for r in as_list(st.get("NotResource"))):
            return True
        return False

    def principals_of(st):
        cond = st.get("Condition") or {}
        found = set(as_list((cond.get("ArnEquals") or {}).get("aws:PrincipalArn")))
        return found | set(as_list((cond.get("ArnLike") or {}).get("aws:PrincipalArn")))

    ec2_arn = "${local.role_arns.emr_ec2}"
    for key in MUTABLE_SAMPLE_KEYS:
        for st in sts:
            scoped = principals_of(st)
            if (not scoped or ec2_arn in scoped) and delete_deny_matches(st, key):
                errs.append("bucket policy statement %r denies deleting mutable working key %s; S3A event-log "
                            "finalization (copy plus delete) and working cleanup would fail" % (st.get("Sid"), key))
    for key in RETAINED_SAMPLE_KEYS:
        if not any(role_arns <= principals_of(st) and delete_deny_matches(st, key) for st in sts):
            errs.append("bucket policy does not deny every B2 role deleting retained key %s" % key)
    for action in ("s3:DeleteBucket", "s3:PutLifecycleConfiguration", "s3:PutBucketVersioning", "s3:PutBucketPolicy"):
        if not deny_for_roles(action, [bucket_arn]):
            errs.append("bucket policy must deny %s to every B2 role" % action)
    errs.extend(check_j11_bucket_policy(sts, principals_of))
    for name, want in sorted(EXPECTED_PREFIX_LOCALS.items()):
        if v.locals.get(name) != want:
            errs.append("local.%s must be %r" % (name, want))
    art = v.locals.get("artifacts_prefix")
    if art != '${var.source_digest == null ? null : format("artifacts/%s/", var.source_digest)}':
        errs.append("local.artifacts_prefix must be artifacts/<sourceDigest>/ or null")
    return errs


def check_j11_bucket_policy(sts, principals_of):
    """BOOTSTRAP-02: the accepted artifact key and this attempt's inputs/j11/ prefix are protected from delete
    and version purge for every principal, and object creation there and under the J11 host-receipt prefix
    must carry If-None-Match (MPU initiation and parts exempted by s3:ObjectCreationOperation). The rule must
    not reach mutable working or checkpoint keys or EMR log delivery."""
    errs = []
    protected = [J11_ARTIFACT_ARN, J11_INPUTS_ARN]
    conditional = protected + [J11_RECEIPT_PREFIX_ARN]

    def everyone(st):
        return st.get("Effect") == "Deny" and st.get("Principal") == "*" and not principals_of(st)

    for action in ("s3:DeleteObject", "s3:DeleteObjectVersion"):
        if not any(everyone(st) and action in as_list(st.get("Action"))
                   and set(protected) <= set(as_list(st.get("Resource"))) for st in sts):
            errs.append("bucket policy must deny %s on the accepted J11 artifact key and this attempt's "
                        "inputs/j11/ prefix for every principal" % action)
    put_denies = [st for st in sts if st.get("Effect") == "Deny" and "s3:PutObject" in as_list(st.get("Action"))]
    good = [st for st in put_denies if everyone(st)
            and ((st.get("Condition") or {}).get("Null") or {}).get("s3:if-none-match") == "true"
            and ((st.get("Condition") or {}).get("Bool") or {}).get("s3:ObjectCreationOperation") == "true"]
    if not any(set(conditional) <= set(as_list(st.get("Resource"))) for st in good):
        errs.append("bucket policy must deny object creation without If-None-Match (Null s3:if-none-match plus "
                    "Bool s3:ObjectCreationOperation) on the J11 artifact key, inputs/j11/, and the J11 host-receipt "
                    "prefix")
    untouchable = MUTABLE_SAMPLE_KEYS + [_B + "/runs/" + _A + "/emr-logs/node/log.gz"]
    for st in put_denies:
        for key in untouchable:
            if any(iam_glob(r, key) for r in as_list(st.get("Resource"))):
                errs.append("bucket policy statement %r enforces conditional creation on %s; mutable working, "
                            "checkpoint, and EMR log keys stay unconditional" % (st.get("Sid"), key))
    return errs


def resource_ok(action, resource):
    service = action.split(":")[0]
    if resource == "*":
        return action in WILDCARD_OK
    if service == "s3":
        if resource in AWS_OWNED_READ:
            return action == "s3:GetObject"
        if resource == "${local.bucket_arn}/*":
            return False
        return resource == "${local.bucket_arn}" or resource.startswith("${local.bucket_arn}/")
    if service == "logs":
        return resource == "${local.watchdog_log_group_arn}:*"
    if service == "elasticmapreduce":
        return resource == "${local.emr_cluster_arn_pattern}"
    if service == "sns":
        return resource == "${local.sns_topic_arn}"
    if service == "lambda":
        return resource in ("${local.watchdog_function_arn}", "${local.watchdog_function_arn}:*")
    if service == "iam":
        return resource == "${local.role_arns.emr_ec2}"
    return False


def check_iam(v, model):
    errs = []
    for name in sorted(v.locals):
        if not name.startswith(("policy_", "trust_")):
            continue
        doc = v.locals[name]
        if not isinstance(doc, dict) or doc.get("Version") != "2012-10-17" or not statements(doc):
            errs.append("local.%s must be a 2012-10-17 policy document with statements" % name)
        for s in walk_strings(doc):
            if "${aws:" in s:
                errs.append("local.%s uses an IAM policy variable inside a Terraform template" % name)
            if "vector" in s.lower():
                errs.append("local.%s mentions vectors (%r); B2 grants nothing to vector resources" % (name, s[:60]))
    for name in sorted(v.locals):
        for s in walk_strings(v.locals[name]):
            if ":role/" in s and not s.startswith("arn:aws:iam::${var.account_id}:role/${local.role_names."):
                errs.append("local.%s names a non-B2 role ARN %r" % (name, s[:80]))
    role_names = v.locals.get("role_names") or {}
    if sorted(role_names) != sorted(ROLE_KEYS) or any(
            not str(role_names.get(k, "")).startswith("scholarchain-b2-") for k in ROLE_KEYS):
        errs.append("local.role_names must name exactly the four dedicated scholarchain-b2- roles")
    for name in IDENTITY_DOCS:
        doc = v.locals.get(name)
        if doc is None:
            errs.append("policy document local.%s is missing" % name)
            continue
        for st in statements(doc):
            sid = st.get("Sid")
            where = "local.%s[%s]" % (name, sid)
            for key in ("Principal", "NotPrincipal", "NotAction", "NotResource"):
                if key in st:
                    errs.append("%s must not use %s in an identity policy" % (where, key))
            actions = as_list(st.get("Action"))
            resources = as_list(st.get("Resource"))
            if st.get("Effect") != "Allow":
                continue
            for action in actions:
                if not isinstance(action, str) or "*" in action:
                    errs.append("%s: wildcard or invalid action %r" % (where, action))
                    continue
                if action.lower().startswith("s3vectors:"):
                    errs.append("%s: S3 Vectors privileges are forbidden" % where)
                if action not in ALLOWED_ALLOW_ACTIONS:
                    errs.append("%s: action %s is outside the reviewed allowlist" % (where, action))
                if name in WATCHDOG_DOCS and action.startswith(WATCHDOG_FORBIDDEN_PREFIXES):
                    errs.append("%s: the watchdog must not hold %s" % (where, action))
                for resource in resources:
                    if not isinstance(resource, str) or not resource_ok(action, resource):
                        errs.append("%s: %s is not allowed on %r" % (where, action, resource))
            if any(a in EMR_MUTATIONS for a in actions):
                cond = (st.get("Condition") or {}).get("StringEquals") or {}
                if any(cond.get(k) != want for k, want in TAG_CONDITION.items()) \
                        or resources != ["${local.emr_cluster_arn_pattern}"]:
                    errs.append("%s: EMR mutation must be limited to account, Region, cluster ARN, and the "
                                "attempt and root tags" % where)
            if "iam:PassRole" in actions:
                cond = (st.get("Condition") or {}).get("StringEquals") or {}
                if name != "policy_emr_service_passrole" or resources != ["${local.role_arns.emr_ec2}"] \
                        or cond.get("iam:PassedToService") != "ec2.amazonaws.com":
                    errs.append("%s: PassRole only for the EMR service, only the B2 instance role, only to EC2" % where)
            if "s3:DeleteObject" in actions:
                if name != "policy_emr_ec2_attempt_s3" or any(r not in MUTABLE_OBJECT_ARNS for r in resources):
                    errs.append("%s: deletes are allowed only on this attempt's mutable working and checkpoint "
                                "objects" % where)
            if {"s3:ListBucket", "s3:ListBucketVersions"} & set(actions):
                prefixes = as_list(((st.get("Condition") or {}).get("StringLike") or {}).get("s3:prefix"))
                if not prefixes or any(not (str(p).startswith("runs/${var.attempt_id}")
                                            or str(p).startswith("artifacts/${local.source_digest_segment}/"))
                                       for p in prefixes):
                    errs.append("%s: bucket listing must be limited to the attempt and digest prefixes" % where)
            if name in ATTEMPT_SCOPED_DOCS:
                for resource in resources:
                    j11_artifact_ok = resource == J11_ARTIFACT_ARN and name in (
                        "policy_emr_ec2_attempt_s3", "policy_operator_proposed")
                    if str(resource).startswith("${local.bucket_arn}/") and not (
                            "/runs/${var.attempt_id}/" in resource
                            or "/artifacts/${local.source_digest_segment}/" in resource or j11_artifact_ok):
                        errs.append("%s: object access must be attempt- or digest-scoped, found %r" % (where, resource))
    op = statements(v.locals.get("policy_operator_proposed"))
    denies = [st for st in op if st.get("Effect") == "Deny"]

    def denied(action, resource=None):
        for st in denies:
            if action in as_list(st.get("Action")) and (resource is None or resource in as_list(st.get("Resource"))):
                return True
        return False

    if not denied("elasticmapreduce:RunJobFlow", "*"):
        errs.append("the proposed operator policy must deny RunJobFlow (Terraform is the only creation path)")
    if not denied("iam:PassRole"):
        errs.append("the proposed operator policy must deny PassRole")
    for action in ("s3:DeleteObject", "s3:DeleteObjectVersion", "s3:PutLifecycleConfiguration", "s3:DeleteBucket"):
        if not denied(action, "${local.bucket_arn}/*") and not denied(action, "${local.bucket_arn}"):
            errs.append("the proposed operator policy must deny %s on the B2 bucket" % action)
    for doc_name, out_name in sorted(UNATTACHED_DOCS.items()):
        if (v.outputs.get(out_name) or {}).get("value") != "${jsonencode(local.%s)}" % doc_name:
            errs.append("output %s must render local.%s" % (out_name, doc_name))
        for addr in sorted(v.resources):
            if doc_name in refs_of(v.resources[addr])["local"]:
                errs.append("%s.%s attaches local.%s; proposed policies must stay unattached" % (addr + (doc_name,)))
    errs.extend(check_ec2_attempt_policy(v))
    errs.extend(check_collector_policy(v))
    for role_key, (trust_name, service) in sorted(TRUST_OF_ROLE.items()):
        sts = statements(v.locals.get(trust_name))
        if len(sts) != 1:
            errs.append("local.%s must have exactly one statement" % trust_name)
            continue
        st = sts[0]
        principal = st.get("Principal")
        if st.get("Effect") != "Allow" or st.get("Action") != "sts:AssumeRole" \
                or not isinstance(principal, dict) or principal != {"Service": service}:
            errs.append("local.%s must allow only %s to sts:AssumeRole" % (trust_name, service))
        cond = st.get("Condition") or {}
        if trust_name == "trust_emr_service":
            if (cond.get("StringEquals") or {}).get("aws:SourceAccount") != "${var.account_id}" or \
                    (cond.get("ArnLike") or {}).get("aws:SourceArn") != "arn:aws:elasticmapreduce:${var.region}:${var.account_id}:*":
                errs.append("local.trust_emr_service must condition on aws:SourceAccount and aws:SourceArn")
        if trust_name == "trust_watchdog_scheduler":
            se = cond.get("StringEquals") or {}
            if se.get("aws:SourceAccount") != "${var.account_id}" or se.get("aws:SourceArn") != "${local.schedule_group_arn}":
                errs.append("local.trust_watchdog_scheduler must condition on aws:SourceAccount and the B2 schedule group")
        body = v.res("aws_iam_role", role_key)
        if body.get("assume_role_policy") != "${jsonencode(local.%s)}" % trust_name:
            errs.append("aws_iam_role.%s must use local.%s" % (role_key, trust_name))
        if body.get("name") != "${local.role_names.%s}" % role_key:
            errs.append("aws_iam_role.%s must be named from local.role_names" % role_key)
        if body.get("permissions_boundary") != "${var.iam_permissions_boundary_arn}":
            errs.append("aws_iam_role.%s must pass var.iam_permissions_boundary_arn" % role_key)
        for key in ("inline_policy", "managed_policy_arns"):
            if key in body:
                errs.append("aws_iam_role.%s must not use %s" % (role_key, key))
    for addr in sorted(v.resources):
        if addr[0] == "aws_iam_role_policy" and addr[1] not in ROLE_POLICY_MAP:
            errs.append("unexpected inline role policy %s" % addr[1])
        if addr[0] == "aws_iam_role" and addr[1] not in TRUST_OF_ROLE:
            errs.append("unexpected IAM role %s" % addr[1])
    for rp, (doc, role) in sorted(ROLE_POLICY_MAP.items()):
        body = v.res("aws_iam_role_policy", rp)
        if body.get("policy") != "${jsonencode(local.%s)}" % doc or body.get("role") != "${aws_iam_role.%s[0].id}" % role:
            errs.append("aws_iam_role_policy.%s must attach local.%s to aws_iam_role.%s" % (rp, doc, role))
    attachments = sorted(a for a in v.resources if a[0] == "aws_iam_role_policy_attachment")
    if attachments != [("aws_iam_role_policy_attachment", "emr_service_v2")]:
        errs.append("only the EMR service v2 managed policy attachment is allowed, found %s" % attachments)
    att = v.res("aws_iam_role_policy_attachment", "emr_service_v2")
    if att.get("policy_arn") != "arn:aws:iam::aws:policy/service-role/AmazonEMRServicePolicy_v2" \
            or att.get("role") != "${aws_iam_role.emr_service[0].name}":
        errs.append("emr_service_v2 must attach AmazonEMRServicePolicy_v2 to the B2 EMR service role")
    return errs


def check_ec2_attempt_policy(v):
    """Runtime IAM: read-only inputs, mutable working and checkpoints, append-only EMR logs (F3)."""
    errs = []
    allows = [st for st in statements(v.locals.get("policy_emr_ec2_attempt_s3")) if st.get("Effect") == "Allow"]
    j11_read = {J11_ARTIFACT_ARN, J11_RECEIPT_ARN}
    for st in allows:
        acts = set(as_list(st.get("Action")))
        conditional = ((st.get("Condition") or {}).get("Null") or {}).get("s3:if-none-match") == "false"
        for r in as_list(st.get("Resource")):
            if r == J11_RECEIPT_ARN and acts & EC2_WRITE_ACTIONS:
                # BOOTSTRAP-02: the one runtime receipt write, create-only.
                if acts != {"s3:PutObject"} or not conditional:
                    errs.append("cluster nodes may only PutObject J11 host receipts, and only with s3:if-none-match "
                                "present; %s grants %s" % (st.get("Sid"), sorted(acts)))
            elif acts & EC2_WRITE_ACTIONS and r not in MUTABLE_OBJECT_ARNS | {EMR_LOGS_ARN}:
                errs.append("cluster nodes may write only this attempt's working, checkpoint, and emr-logs objects "
                            "and J11 host receipts; %s grants %s on %r"
                            % (st.get("Sid"), sorted(acts & EC2_WRITE_ACTIONS), r))
            if acts & {"s3:GetObject", "s3:GetObjectVersion"} and r not in EC2_READ_ONLY_ARNS | MUTABLE_OBJECT_ARNS | j11_read:
                errs.append("cluster nodes may read only pinned artifacts, attempt inputs, mutable objects, the accepted "
                            "J11 artifact key, and J11 host receipts; %s reads %r" % (st.get("Sid"), r))
            if r in j11_read and acts - {"s3:GetObject", "s3:GetObjectVersion", "s3:PutObject"}:
                errs.append("the J11 localizer scope gets no delete, purge, list, multipart, or other action; %s grants "
                            "%s on %r" % (st.get("Sid"), sorted(acts), r))
            if r == J11_ARTIFACT_ARN and "s3:PutObject" in acts:
                errs.append("cluster nodes must not write the J11 bootstrap artifact (%s)" % st.get("Sid"))
    for r, needed in ((J11_ARTIFACT_ARN, ("s3:GetObject", "s3:GetObjectVersion")),
                      (J11_RECEIPT_ARN, ("s3:GetObject", "s3:GetObjectVersion")),
                      (_B + "/runs/" + _A + "/inputs/*", ("s3:GetObject", "s3:GetObjectVersion"))):
        for action in needed:
            if not any(action in as_list(st.get("Action")) and r in as_list(st.get("Resource")) for st in allows):
                errs.append("cluster nodes need %s on %s (J11 artifact fetch, inventory and producer reads, receipt "
                            "read-back)" % (action, r))
    if not any("s3:PutObject" in as_list(st.get("Action")) and J11_RECEIPT_ARN in as_list(st.get("Resource"))
               and ((st.get("Condition") or {}).get("Null") or {}).get("s3:if-none-match") == "false" for st in allows):
        errs.append("cluster nodes need create-only PutObject (s3:if-none-match present) on the J11 host receipts")
    for r in sorted(MUTABLE_OBJECT_ARNS):
        for action in MUTABLE_REQUIRED_ACTIONS:
            if not any(action in as_list(st.get("Action")) and r in as_list(st.get("Resource")) for st in allows):
                errs.append("cluster nodes need %s on %s (S3A rename is copy plus delete; multipart writes)"
                            % (action, r))
    if not any("s3:ListBucketMultipartUploads" in as_list(st.get("Action")) for st in allows):
        errs.append("cluster nodes need bucket-level s3:ListBucketMultipartUploads")
    return errs


def check_collector_policy(v):
    """Proposed, unattached collector: read and list, create-only publication, no delete (F3)."""
    errs = []
    sts = statements(v.locals.get("policy_collector_proposed"))
    for st in sts:
        if st.get("Effect") != "Allow":
            continue
        sid = st.get("Sid")
        acts = set(as_list(st.get("Action")))
        res = set(as_list(st.get("Resource")))
        if acts - COLLECTOR_ALLOWED_ACTIONS:
            errs.append("collector %s may only read, list, and create; found %s" % (sid, sorted(acts - COLLECTOR_ALLOWED_ACTIONS)))
        if "s3:PutObject" in acts:
            if not res <= COLLECTOR_PUT_ARNS:
                errs.append("collector %s may publish only to this attempt's retained outputs, spark-events, and "
                            "receipts; found %s" % (sid, sorted(res - COLLECTOR_PUT_ARNS)))
            if ((st.get("Condition") or {}).get("Null") or {}).get("s3:if-none-match") != "false":
                errs.append("collector %s PutObject must be create-only (s3:if-none-match present)" % sid)
        if acts & {"s3:GetObject", "s3:GetObjectVersion"} and not res <= COLLECTOR_READ_ARNS:
            errs.append("collector %s reads outside this attempt's sources and destinations: %s"
                        % (sid, sorted(res - COLLECTOR_READ_ARNS)))
    for action in COLLECTOR_REQUIRED_DENIES:
        if not any(st.get("Effect") == "Deny" and action in as_list(st.get("Action"))
                   and "${local.bucket_arn}/*" in as_list(st.get("Resource")) for st in sts):
            errs.append("the proposed collector policy must deny %s on the B2 bucket" % action)
    return errs


def check_cluster(v, model):
    errs = []
    clusters = [a for a in v.resources if a[0] == "aws_emr_cluster"]
    if clusters != [("aws_emr_cluster", "b2")]:
        errs.append("aws_emr_cluster.b2 must be the only cluster resource, found %s" % clusters)
    c = v.res("aws_emr_cluster", "b2")
    if c.get("release_label") != "${local.release_label}" or v.locals.get("release_label") != "emr-7.14.0":
        errs.append("release label must be emr-7.14.0 via local.release_label")
    if "Spark" not in as_list(c.get("applications")):
        errs.append("applications must include Spark")
    if c.get("service_role") != "${aws_iam_role.emr_service[0].arn}":
        errs.append("service_role must be the dedicated B2 EMR service role")
    if c.get("log_uri") != "${local.log_uri}":
        errs.append("log_uri must be local.log_uri (runs/<attemptId>/emr-logs/)")
    exact = {"termination_protection": False, "keep_job_flow_alive_when_no_steps": True,
             "step_concurrency_level": 1, "ebs_root_volume_size": 32, "unhealthy_node_replacement": False}
    for key, want in sorted(exact.items()):
        if not strict_equal(c.get(key), want):
            errs.append("%s must be %r" % (key, want))
    if (blk(c.get("auto_termination_policy")) or {}).get("idle_timeout") != 300:
        errs.append("auto_termination_policy idle_timeout must be 300")
    # bootstrap_action is allowed only in the exact BOOTSTRAP-02 form, checked by check_j11.
    for key in ("step", "autoscaling_role", "scale_down_behavior", "master_instance_fleet",
                "core_instance_fleet", "placement_group_config", "kerberos_attributes", "custom_ami_id",
                "visible_to_all_users", "security_configuration", "log_encryption_kms_key_id", "additional_info"):
        if key in c:
            errs.append("aws_emr_cluster.b2 must not set %s" % key)
    for group, count in (("master_instance_group", 1), ("core_instance_group", 2)):
        g = blk(c.get(group)) or {}
        if g.get("instance_type") != "m5.xlarge" or not strict_equal(g.get("instance_count"), count):
            errs.append("%s must be %d x m5.xlarge" % (group, count))
        for key in ("bid_price", "autoscaling_policy"):
            if key in g:
                errs.append("%s must not set %s (On-Demand, no scaling)" % (group, key))
        ebs = blk(g.get("ebs_config")) or {}
        if any(not strict_equal(ebs.get(k), want) for k, want in EXPECTED_EBS.items()):
            errs.append("%s ebs_config must be one 64 GiB gp3 volume at 3000 IOPS and 125 MiB/s" % group)
    attrs = blk(c.get("ec2_attributes")) or {}
    want_attrs = {
        "subnet_id": "${local.selected_private_subnet_id}",
        "emr_managed_master_security_group": "${aws_security_group.primary[0].id}",
        "emr_managed_slave_security_group": "${aws_security_group.core[0].id}",
        "service_access_security_group": "${aws_security_group.service_access[0].id}",
        "instance_profile": "${aws_iam_instance_profile.emr_ec2[0].arn}",
    }
    for key, want in sorted(want_attrs.items()):
        if attrs.get(key) != want:
            errs.append("ec2_attributes.%s must be %s" % (key, want))
    if c.get("configurations_json") != "${jsonencode(local.emr_configurations)}":
        errs.append("configurations_json must render local.emr_configurations")
    if (c.get("tags") or {}).get("scholarchain:b2-attempt-id") != "${var.attempt_id}":
        errs.append("the cluster must carry the attempt tag used by termination conditions")
    if "step" not in as_list(lifecycle(c).get("ignore_changes")):
        errs.append("lifecycle ignore_changes must include step (externally added P13 steps)")
    pre = preconditions(c)
    if "${length(local.readiness_blockers) == 0}" not in pre:
        errs.append("the cluster must be gated by ${length(local.readiness_blockers) == 0}")
    if not any("var.attempt_acknowledgement.watchdog_function_version" in p and "aws_lambda_function.watchdog" in p
               for p in pre):
        errs.append("the cluster must require the acknowledgement to name the declared watchdog version")
    if not any("plantimestamp()" in p and "local.deadlines.terminationStartUtc" in p for p in pre):
        errs.append("the cluster must refuse creation after the intent's termination-start deadline")
    for dep in ("aws_scheduler_schedule.attempt", "aws_iam_role_policy.emr_ec2_attempt_s3",
                "aws_route.private_default_via_nat", "aws_s3_bucket_policy.b2"):
        if dep not in deps_of(c):
            errs.append("the cluster must depend on %s" % dep)
    # Every standalone rule of the three EMR groups, derived from the declared resources, must be a
    # cluster dependency; otherwise the cluster can launch before a required rule exists.
    rule_types = ("aws_vpc_security_group_ingress_rule", "aws_vpc_security_group_egress_rule")
    sg_rules = sorted("%s.%s" % addr for addr in v.resources
                      if addr[0] in rule_types and SG_REFS.get(v.res(*addr).get("security_group_id")) is not None)
    if not sg_rules:
        errs.append("no standalone security group rules found for the EMR groups")
    for dep in sg_rules:
        if dep not in deps_of(c):
            errs.append("the cluster must depend on %s (it would otherwise race its own security group rules)" % dep)
    if "${length(local.readiness_blockers) == 0}" not in preconditions(v.res("aws_iam_role_policy", "emr_ec2_attempt_s3")):
        errs.append("aws_iam_role_policy.emr_ec2_attempt_s3 must carry the readiness precondition")
    if v.locals.get("spark_defaults") != EXPECTED_SPARK:
        errs.append("local.spark_defaults must equal the reviewed Spark configuration (event log in the working "
                    "prefix over s3a, rolling off, magic commit protocol flag, marksuccessfuljobs)")
    if v.locals.get("s3a_committer_core_site") != EXPECTED_CORE_SITE:
        errs.append("local.s3a_committer_core_site must equal the reviewed S3A magicv2 committer settings")
    confs = v.locals.get("emr_configurations")
    want_confs = [{"Classification": "spark", "Properties": {"maximizeResourceAllocation": "false"}},
                  {"Classification": "spark-defaults", "Properties": "${local.spark_defaults}"},
                  {"Classification": "yarn-site", "Properties": "${local.yarn_site}"},
                  {"Classification": "core-site", "Properties": "${local.s3a_committer_core_site}"}]
    if confs != want_confs:
        errs.append("local.emr_configurations must be spark (maximizeResourceAllocation=false), spark-defaults, "
                    "yarn-site, and core-site (S3A committer)")
    if v.locals.get("yarn_site") != EXPECTED_YARN:
        errs.append("local.yarn_site must equal the reviewed YARN configuration (worker memory and vcores, "
                    "scheduler minimum, increment and maximum)")
    return errs


def check_watchdog(v, model):
    errs = []
    fn = v.res("aws_lambda_function", "watchdog")
    if "vpc_config" in fn:
        errs.append("the watchdog Lambda must run outside any VPC")
    exact = {"memory_size": 256, "reserved_concurrent_executions": 1, "publish": True, "package_type": "Zip",
             "architectures": ["x86_64"]}
    for key, want in sorted(exact.items()):
        if not strict_equal(fn.get(key), want) and not (isinstance(want, list) and fn.get(key) == want):
            errs.append("aws_lambda_function.watchdog %s must be %r" % (key, want))
    timeout = fn.get("timeout")
    if not isinstance(timeout, int) or isinstance(timeout, bool) or not 1 <= timeout <= 55:
        errs.append("the watchdog timeout must be bounded at 1-55 seconds")
    for key in ("filename", "image_uri", "layers", "source_code_hash", "image_config", "snap_start", "durable_config"):
        if key in fn:
            errs.append("aws_lambda_function.watchdog must not set %s (pinned S3 package only)" % key)
    for key, field in (("s3_bucket", "s3_bucket"), ("s3_key", "s3_key"), ("s3_object_version", "s3_object_version"),
                       ("code_sha256", "code_sha256"), ("runtime", "runtime"), ("handler", "handler")):
        if fn.get(key) != "${var.watchdog_artifact.%s}" % field:
            errs.append("aws_lambda_function.watchdog %s must come from var.watchdog_artifact.%s" % (key, field))
    if "${var.watchdog_artifact != null}" not in preconditions(fn):
        errs.append("the watchdog must refuse to exist without a pinned package")
    env = ((blk(fn.get("environment")) or {}).get("variables")) or {}
    for key in env:
        if re.search(r"SECRET|TOKEN|PASSWORD|PRIVATE", key, re.I):
            errs.append("watchdog environment variable %s looks like a secret" % key)
    art = v.variables.get("watchdog_artifact") or {}
    if art.get("default", "MISSING") is not None:
        errs.append("var.watchdog_artifact must default to null (no invented package)")
    art_type = str(art.get("type", ""))
    for field in ("s3_bucket", "s3_key", "s3_object_version", "code_sha256", "runtime", "handler"):
        if "%s = string" % field not in art_type:
            errs.append("var.watchdog_artifact type must include %s" % field)
    if "{43}=$" not in json.dumps(art.get("validation", [])):
        errs.append("var.watchdog_artifact must validate a base64 SHA-256")
    inv = v.res("aws_lambda_function_event_invoke_config", "watchdog")
    if inv.get("qualifier") != "${aws_lambda_function.watchdog[0].version}" \
            or not isinstance(inv.get("maximum_retry_attempts"), int) or inv.get("maximum_retry_attempts") > 2 \
            or not isinstance(inv.get("maximum_event_age_in_seconds"), int) or inv.get("maximum_event_age_in_seconds") > 300:
        errs.append("the watchdog event invoke config must bound retries and event age for the published version")
    sched = v.res("aws_scheduler_schedule", "attempt")
    if sched.get("schedule_expression") != "rate(1 minute)":
        errs.append("the arm schedule must be rate(1 minute)")
    ftw = blk(sched.get("flexible_time_window")) or {}
    if ftw.get("mode") != "OFF" or "maximum_window_in_minutes" in ftw:
        errs.append("the arm schedule flexible time window must be OFF")
    if "end_date" in sched:
        errs.append("the arm schedule must not have an end_date that could disarm before reclamation")
    if sched.get("state") != "ENABLED" or sched.get("action_after_completion") != "NONE":
        errs.append("the arm schedule must be ENABLED with action_after_completion NONE")
    target = blk(sched.get("target")) or {}
    if target.get("arn") != "${aws_lambda_function.watchdog[0].qualified_arn}":
        errs.append("the arm schedule must target the published watchdog version")
    if target.get("role_arn") != "${aws_iam_role.watchdog_scheduler[0].arn}":
        errs.append("the arm schedule must use the B2 scheduler role")
    if target.get("input") != "${jsonencode(local.watchdog_event)}":
        errs.append("the arm schedule input must be local.watchdog_event")
    retry = blk(target.get("retry_policy")) or {}
    if not isinstance(retry.get("maximum_retry_attempts"), int) or retry.get("maximum_retry_attempts") > 5 \
            or not isinstance(retry.get("maximum_event_age_in_seconds"), int) or retry.get("maximum_event_age_in_seconds") > 300:
        errs.append("the arm schedule must declare bounded retries")
    pre = " ".join(preconditions(sched))
    for needle in ("var.enable_watchdog_infrastructure", "var.attempt_intent != null",
                   "ATTEMPT_INTENT_BINDING_MISMATCH", "!local.readiness_checks.NOTIFICATION_RECIPIENT_MISSING",
                   "!local.readiness_checks.NOTIFICATION_CONFIRMATION_MISSING",
                   "!local.readiness_checks.NOTIFICATION_CONFIRMATION_BINDING_MISMATCH", "JAR_PIN_MISSING"):
        if needle not in pre:
            errs.append("the arm schedule preconditions must include %s" % needle)
    event = v.locals.get("watchdog_event") or {}
    want_intent = {"key": "${try(var.attempt_intent.key, null)}",
                   "versionId": "${try(var.attempt_intent.version_id, null)}",
                   "sha256": "${try(var.attempt_intent.sha256, null)}"}
    if event.get("intent") != want_intent:
        errs.append("the watchdog event must bind the exact intent key, version, and SHA-256")
    for key, want in (("accountId", "${var.account_id}"), ("region", "${var.region}"),
                      ("attemptId", "${var.attempt_id}"), ("bucket", "${var.bucket_name}"),
                      ("watchdogCodeSha256", "${try(var.watchdog_artifact.code_sha256, null)}"),
                      ("deadlines", "${local.deadlines}")):
        if event.get(key) != want:
            errs.append("the watchdog event %s must be %s" % (key, want))
    if (event.get("clusterSelector") or {}) != {"tagKey": "${local.attempt_tag_key}", "tagValue": "${var.attempt_id}"}:
        errs.append("the watchdog event must select the cluster by the attempt tag")
    timing = v.locals.get("watchdog_timing") or {}
    if timing.get("termination_start_offset") != "55m" or timing.get("objective_offset") != "60m" \
            or timing.get("objective_is_billing_cap") is not False or timing.get("schedule_expression") != "rate(1 minute)":
        errs.append("watchdog timing must start termination at 55m toward a 60m objective that is not a billing cap")
    deadlines = v.locals.get("deadlines") or {}
    if "timeadd(var.attempt_intent.t0_utc, local.watchdog_timing.termination_start_offset)" not in str(deadlines.get("terminationStartUtc")) \
            or "timeadd(var.attempt_intent.t0_utc, local.watchdog_timing.objective_offset)" not in str(deadlines.get("objectiveUtc")) \
            or deadlines.get("objectiveIsBillingCap") is not False:
        errs.append("deadlines must derive from the intent t0 with the declared offsets")
    alarms = {
        "watchdog_errors": ("Errors", "GreaterThanThreshold", None),
        "watchdog_missing_invocations": ("Invocations", "LessThanThreshold", "breaching"),
    }
    for name, (metric, op, missing) in sorted(alarms.items()):
        a = v.res("aws_cloudwatch_metric_alarm", name)
        if a.get("metric_name") != metric or a.get("comparison_operator") != op \
                or "${aws_sns_topic.watchdog[0].arn}" not in as_list(a.get("alarm_actions")) \
                or (a.get("dimensions") or {}).get("FunctionName") != "${local.watchdog_function_name}":
            errs.append("aws_cloudwatch_metric_alarm.%s must alarm on %s to the B2 topic" % (name, metric))
        if missing and a.get("treat_missing_data") != missing:
            errs.append("aws_cloudwatch_metric_alarm.%s must treat missing data as %s" % (name, missing))
    sub = v.res("aws_sns_topic_subscription", "watchdog_email")
    if sub.get("protocol") != "email" or sub.get("endpoint") != "${var.notification_email}":
        errs.append("the notification subscription must be email to var.notification_email")
    if (v.variables.get("notification_email") or {}).get("sensitive") is not True:
        errs.append("var.notification_email must be sensitive")
    return errs


def notification_binding_ok(v, vals, conf, recipient_present, declared):
    """Offline mirror of NOTIFICATION_CONFIRMATION_BINDING_MISMATCH (negated). declared supplies the
    subscription ARN that the declared aws_sns_topic_subscription would carry; Terraform knows it only
    after creation."""
    def g(key):
        return conf.get(key) if isinstance(conf, dict) else None

    topic = "arn:aws:sns:%s:%s:%s" % (vals.get("region"), vals.get("account_id"), v.locals.get("sns_topic_name"))
    watchdog_on = vals.get("enable_watchdog_infrastructure") is True
    declared_topic = topic if watchdog_on else None
    declared_sub = (declared or {}).get("subscription_arn") if watchdog_on and recipient_present else None
    sub = g("subscription_arn")
    suffix = sub[len(topic) + 1:] if isinstance(sub, str) and sub.startswith(topic + ":") else None
    confirmed = g("confirmed_at_utc")
    receipt = g("confirmation_receipt_id")
    email = vals.get("notification_email")
    fingerprint = hashlib.sha256(email.encode("utf-8")).hexdigest() if recipient_present else None
    return (g("topic_arn") == topic and g("topic_arn") == declared_topic
            and g("account_id") == vals.get("account_id") and g("region") == vals.get("region")
            and suffix is not None and UUID_RE.fullmatch(suffix) is not None
            and sub is not None and sub == declared_sub
            and isinstance(confirmed, str) and RFC3339_RE.fullmatch(confirmed) is not None
            and isinstance(receipt, str) and receipt.strip() != ""
            and fingerprint is not None and g("recipient_sha256") == fingerprint)


def j11_blockers(vals):
    """Offline mirror of the three BOOTSTRAP-02 J11 readiness checks. Tied to the Terraform expressions only by
    the required sub-expressions in READINESS_BINDINGS, not evaluated from HCL."""
    j = vals.get("j11_localization")
    if j is None:
        return {"J11_LOCALIZATION_INPUT_MISSING"}

    def g(obj, *path):
        for key in path:
            obj = obj.get(key) if isinstance(obj, dict) else None
        return obj

    def full(pattern, value):
        return isinstance(value, str) and re.fullmatch(pattern, value) is not None

    def version_ok(value):
        return full(J11_VERSION_PATTERN, value) and value != "null"

    attempt = vals.get("attempt_id")
    bucket = vals.get("bucket_name")
    prefix = "runs/%s/inputs/j11/" % attempt
    key = g(j, "inventory", "key")
    run_prefix = g(j, "producer_run_prefix")
    size = g(j, "artifact", "size_bytes")
    out = set()
    if (g(j, "artifact", "bucket") != bucket or g(j, "artifact", "key") != J11_ARTIFACT_KEY
            or g(j, "artifact", "sha256") != J11_ARTIFACT_SHA256
            or not isinstance(size, int) or isinstance(size, bool) or size != J11_ARTIFACT_SIZE
            or g(j, "artifact", "sha256") == vals.get("source_digest")
            or not version_ok(g(j, "artifact", "version_id"))
            or g(j, "inventory", "bucket") != bucket or g(j, "inventory", "inventory_class") != "PRODUCER"
            or not full(J11_HEX_PATTERN, g(j, "inventory", "sha256"))
            or not version_ok(g(j, "inventory", "version_id"))
            or not full(J11_KEY_PATTERN, key) or not key.startswith(prefix)
            or not full(J11_PREFIX_PATTERN, run_prefix) or not run_prefix.startswith(prefix)
            or key.startswith(run_prefix)
            or str(attempt).startswith(("local-", "synthetic-"))
            or not full(J11_PATH_PATTERN, g(j, "java_path")) or not full(J11_PATH_PATTERN, g(j, "aws_cli_path"))):
        out.add("J11_LOCALIZATION_BINDING_MISMATCH")
    if vals.get("source_commit") != J11_P6_SOURCE or g(vals.get("job_jar"), "sha256") != SELECTED_JAR_SHA256:
        out.add("J11_LOCALIZATION_SOURCE_PIN_MISMATCH")
    return out


def expected_blockers(v, tfvars, declared=None):
    vals = {}
    for name, decl in v.variables.items():
        if name in tfvars:
            vals[name] = tfvars[name]
        elif isinstance(decl, dict) and "default" in decl:
            vals[name] = decl["default"]
        else:
            vals[name] = None

    def g(obj, key):
        return obj.get(key) if isinstance(obj, dict) else None

    def starts(value, prefix):
        return isinstance(value, str) and prefix is not None and value.startswith(prefix)

    attempt = vals.get("attempt_id")
    digest = vals.get("source_digest")
    bucket = vals.get("bucket_name")
    blockers = set()
    if vals.get("input_mode") != "APPROVED":
        blockers.add("INPUT_MODE_NOT_APPROVED")
    for code, var in (("FOUNDATION_DISABLED", "enable_foundation"),
                      ("TEMPORARY_EGRESS_DISABLED", "enable_temporary_egress"),
                      ("WATCHDOG_INFRASTRUCTURE_DISABLED", "enable_watchdog_infrastructure"),
                      ("ATTEMPT_ARM_DISABLED", "enable_attempt_arm")):
        if vals.get(var) is not True:
            blockers.add(code)
    if vals.get("source_commit") is None or digest is None:
        blockers.add("SOURCE_PIN_MISSING")
    jar = vals.get("job_jar")
    if jar is None:
        blockers.add("JAR_PIN_MISSING")
    elif digest is None or g(jar, "bucket") != bucket or not starts(g(jar, "key"), "artifacts/%s/" % digest):
        blockers.add("JAR_PIN_BINDING_MISMATCH")
    inp = vals.get("job_input")
    if inp is None:
        blockers.add("INPUT_PIN_MISSING")
    elif g(inp, "bucket") != bucket or not starts(g(inp, "key"), "runs/%s/inputs/" % attempt):
        blockers.add("INPUT_PIN_BINDING_MISMATCH")
    # Mirrors ${!local.j11_localization_wired}; anything other than a literal true stays blocked (fail closed).
    if v.locals.get("j11_localization_wired") is not True:
        blockers.add(J11_BLOCKER)
    blockers |= j11_blockers(vals)
    art = vals.get("watchdog_artifact")
    if art is None:
        blockers.add("WATCHDOG_ARTIFACT_MISSING")
    elif g(art, "s3_bucket") != bucket:
        blockers.add("WATCHDOG_ARTIFACT_BINDING_MISMATCH")
    intent = vals.get("attempt_intent")
    if intent is None:
        blockers.add("ATTEMPT_INTENT_MISSING")
    elif (g(intent, "attempt_id") != attempt or g(intent, "account_id") != vals.get("account_id")
          or g(intent, "region") != vals.get("region") or g(intent, "bucket") != bucket
          or not starts(g(intent, "key"), "runs/%s/control/" % attempt)):
        blockers.add("ATTEMPT_INTENT_BINDING_MISMATCH")
    ack = vals.get("attempt_acknowledgement")
    if ack is None:
        blockers.add("ATTEMPT_ACKNOWLEDGEMENT_MISSING")
    elif (intent is None or art is None or g(ack, "attempt_id") != attempt
          or g(ack, "account_id") != vals.get("account_id") or g(ack, "region") != vals.get("region")
          or g(ack, "intent_key") != g(intent, "key") or g(ack, "intent_version_id") != g(intent, "version_id")
          or g(ack, "intent_sha256") != g(intent, "sha256")
          or g(ack, "watchdog_code_sha256") != g(art, "code_sha256")
          or g(ack, "schedule_name") != "b2-watchdog-%s" % attempt
          or not starts(g(ack, "receipt_key"), "runs/%s/receipts/" % attempt)
          or not g(ack, "receipt_version_id")):
        blockers.add("ATTEMPT_ACKNOWLEDGEMENT_BINDING_MISMATCH")
    email = vals.get("notification_email")
    recipient_present = isinstance(email, str) and email.strip() != ""
    if not recipient_present:
        blockers.add("NOTIFICATION_RECIPIENT_MISSING")
    conf = vals.get("notification_confirmation")
    if conf is None:
        blockers.add("NOTIFICATION_CONFIRMATION_MISSING")
    elif not notification_binding_ok(v, vals, conf, recipient_present, declared):
        blockers.add("NOTIFICATION_CONFIRMATION_BINDING_MISMATCH")
    return sorted(blockers)


# Fictional fixture recipients for the offline notification scenarios. Never printed.
_FIXTURE_RECIPIENT = "b2-alerts" + "@" + "example.invalid"
_OTHER_RECIPIENT = "someone-else" + "@" + "example.invalid"


def notification_scenarios(v, preview):
    """Targeted negative cases for the notification binding. Messages name the scenario only."""
    errs = []
    account, region = "111111111111", "us-east-2"
    topic = "arn:aws:sns:%s:%s:%s" % (region, account, v.locals.get("sns_topic_name"))
    sub = topic + ":0a1b2c3d-0000-4000-8000-000000000001"
    good = {
        "subscription_arn": sub, "topic_arn": topic, "account_id": account, "region": region,
        "recipient_sha256": hashlib.sha256(_FIXTURE_RECIPIENT.encode("utf-8")).hexdigest(),
        "confirmed_at_utc": "2026-11-17T00:00:00Z", "confirmation_receipt_id": "local-fixture-receipt",
    }

    def conf(**kw):
        return {"notification_confirmation": dict(good, **kw)}

    mismatch = {"NOTIFICATION_CONFIRMATION_BINDING_MISMATCH"}
    cases = [
        ("valid binding", {}, set()),
        ("absent recipient", {"notification_email": None}, {"NOTIFICATION_RECIPIENT_MISSING"} | mismatch),
        ("blank recipient", {"notification_email": "  "}, {"NOTIFICATION_RECIPIENT_MISSING"} | mismatch),
        ("absent record", {"notification_confirmation": None}, {"NOTIFICATION_CONFIRMATION_MISSING"}),
        ("empty record", {"notification_confirmation": {k: "" for k in good}}, mismatch),
        ("wrong topic", conf(topic_arn=topic + "-other"), mismatch),
        ("wrong subscription", conf(subscription_arn=topic + ":0a1b2c3d-0000-4000-8000-000000000002"), mismatch),
        ("malformed subscription", conf(subscription_arn=topic + ":not-a-subscription-id"), mismatch),
        ("wrong recipient", conf(recipient_sha256=hashlib.sha256(_OTHER_RECIPIENT.encode("utf-8")).hexdigest()),
         mismatch),
        ("wrong account", conf(account_id="222222222222"), mismatch),
        ("wrong region", conf(region="us-west-2"), mismatch),
        ("subscription not declared", {"enable_watchdog_infrastructure": False}, mismatch),
        ("non-RFC3339 confirmation time", conf(confirmed_at_utc="yesterday"), mismatch),
        ("blank receipt id", conf(confirmation_receipt_id=" "), mismatch),
    ]
    for name, overrides, want in cases:
        tfvars = dict(preview)
        tfvars.update({"account_id": account, "region": region, "enable_watchdog_infrastructure": True,
                       "notification_email": _FIXTURE_RECIPIENT, "notification_confirmation": good})
        tfvars.update(overrides)
        got = set(expected_blockers(v, tfvars, {"subscription_arn": sub})) & NOTIFICATION_CODES
        if got != want:
            errs.append("notification scenario %r: expected %s, got %s" % (name, sorted(want), sorted(got)))
    return errs


ALL_READINESS_CODES = sorted(set(READINESS_EXACT) | set(READINESS_BINDINGS))


def check_readiness(v, model):
    errs = []
    checks = v.locals.get("readiness_checks")
    if not isinstance(checks, dict):
        return ["local.readiness_checks must be an object of blocker code to condition"]
    if sorted(checks) != ALL_READINESS_CODES:
        errs.append("readiness codes differ from the reviewed set: missing %s, extra %s"
                    % (sorted(set(ALL_READINESS_CODES) - set(checks)), sorted(set(checks) - set(ALL_READINESS_CODES))))
    for code, want in sorted(READINESS_EXACT.items()):
        if code in checks and checks[code] != want:
            errs.append("readiness %s must be exactly %s" % (code, want))
    for code, needles in sorted(READINESS_BINDINGS.items()):
        expr = checks.get(code)
        if not isinstance(expr, str):
            continue
        for needle in needles:
            if needle not in expr:
                errs.append("readiness %s must bind %s" % (code, needle))
        if not expr.endswith(", true)}"):
            errs.append("readiness %s must fail closed (try(..., true))" % code)
    if v.locals.get("readiness_blockers") != "${sort([for code, blocked in local.readiness_checks : code if blocked])}":
        errs.append("local.readiness_blockers must list every true readiness check")
    if v.locals.get("declaration_readiness") != '${length(local.readiness_blockers) == 0 ? "DECLARATION_READY" : "NOT_READY"}':
        errs.append("local.declaration_readiness must be DECLARATION_READY only with zero blockers")
    ack_type = str((v.variables.get("attempt_acknowledgement") or {}).get("type", ""))
    if not ack_type.startswith("object(") or any("%s = string" % f not in ack_type for f in ACK_FIELDS):
        errs.append("var.attempt_acknowledgement must be a receipt object binding intent, package, and schedule, not a flag")
    for name in NULLABLE_INPUTS:
        decl = v.variables.get(name) or {}
        if decl.get("default", "MISSING") is not None or decl.get("nullable") is not True:
            errs.append("var.%s must be nullable and default to null" % name)
    example_blockers = ((model.get("example") or {}).get("readiness") or {}).get("blockers")
    want = expected_blockers(v, model.get("preview") or {})
    if example_blockers != want:
        errs.append("example contract blockers %s differ from the preview-input model %s" % (example_blockers, want))
    errs.extend(notification_scenarios(v, model.get("preview") or {}))
    conf_validation = json.dumps((v.variables.get("notification_confirmation") or {}).get("validation", []))
    for needle in ("recipient_sha256", "confirmation_receipt_id", "timeadd(var.notification_confirmation.confirmed_at_utc"):
        if needle not in conf_validation:
            errs.append("var.notification_confirmation validation must check %s" % needle)
    conf_type = str((v.variables.get("notification_confirmation") or {}).get("type", ""))
    for field in ("subscription_arn", "topic_arn", "account_id", "region", "recipient_sha256", "confirmed_at_utc",
                  "confirmation_receipt_id"):
        if "%s = string" % field not in conf_type:
            errs.append("var.notification_confirmation type must include %s" % field)
    return errs


def validate_schema(inst, schema, path="$"):
    errs = []
    if not isinstance(schema, dict):
        return errs
    if "const" in schema and not strict_equal(inst, schema["const"]):
        errs.append("%s must be %r" % (path, schema["const"]))
    if "enum" in schema and not any(strict_equal(inst, e) for e in schema["enum"]):
        errs.append("%s must be one of %r" % (path, schema["enum"]))
    if "type" in schema:
        kinds = as_list(schema["type"])
        ok = False
        for kind in kinds:
            if kind == "null" and inst is None:
                ok = True
            elif kind == "string" and isinstance(inst, str):
                ok = True
            elif kind == "object" and isinstance(inst, dict):
                ok = True
            elif kind == "array" and isinstance(inst, list):
                ok = True
            elif kind == "boolean" and isinstance(inst, bool):
                ok = True
            elif kind == "integer" and isinstance(inst, int) and not isinstance(inst, bool):
                ok = True
        if not ok:
            errs.append("%s must be of type %s" % (path, kinds))
    if isinstance(inst, dict):
        for req in schema.get("required", []):
            if req not in inst:
                errs.append("%s.%s is required" % (path, req))
        for key, sub in sorted((schema.get("properties") or {}).items()):
            if key in inst:
                errs.extend(validate_schema(inst[key], sub, "%s.%s" % (path, key)))
    if isinstance(inst, list):
        if len(inst) < schema.get("minItems", 0):
            errs.append("%s needs at least %d items" % (path, schema["minItems"]))
        if "items" in schema:
            for i, item in enumerate(inst):
                errs.extend(validate_schema(item, schema["items"], "%s[%d]" % (path, i)))
    return errs


def check_contract(v, model):
    errs = []
    schema = model.get("schema") or {}
    if sorted(v.outputs) != ["b2_collector_policy_proposed_json", "b2_infra_contract", "b2_operator_policy_proposed_json"]:
        errs.append("outputs must be exactly b2_infra_contract and the two unattached proposed policy documents "
                    "(no p13_targets)")
    out = (v.outputs.get("b2_infra_contract") or {}).get("value")
    if not isinstance(out, dict):
        return errs + ["output b2_infra_contract must be an object"]
    if "notification_email" in refs_of(out)["var"]:
        errs.append("the contract must never reference var.notification_email (recipient exposure)")
    gates = as_list(v.locals.get("external_gates_pending"))
    for gate in REQUIRED_EXTERNAL_GATES:
        if gate not in gates:
            errs.append("local.external_gates_pending must include %s" % gate)
    for name in ("collection_receipts_prefix", "publication_receipts_prefix"):
        val = str(v.locals.get(name))
        if not val.startswith("runs/${var.attempt_id}/receipts/") or any(
                seg in val for seg in ("/outputs/", "/spark-events/", "/working/")):
            errs.append("local.%s must sit under this attempt's receipts prefix, outside graph, R4, and working "
                        "run trees" % name)
    if (v.outputs.get("b2_infra_contract") or {}).get("sensitive"):
        errs.append("b2_infra_contract must not be sensitive (it holds no secrets)")
    props = schema.get("properties") or {}
    for section in ("", "config", "observed", "readiness"):
        sub_schema = schema if not section else props.get(section) or {}
        sub_out = out if not section else out.get(section)
        if not isinstance(sub_out, dict):
            errs.append("contract section %s must be an object" % (section or "root"))
            continue
        if sorted(sub_out) != sorted(sub_schema.get("required", [])):
            errs.append("contract section %s keys differ from the schema: %s vs %s"
                        % (section or "root", sorted(sub_out), sorted(sub_schema.get("required", []))))
    for key in ("contractKind", "producer", "distinctFrom"):
        if not strict_equal(out.get(key), (props.get(key) or {}).get("const")):
            errs.append("contract %s must be %r" % (key, (props.get(key) or {}).get("const")))
    if out.get("contractVersion") != "${local.contract_version}" or \
            v.locals.get("contract_version") != (props.get("contractVersion") or {}).get("const"):
        errs.append("contractVersion must come from local.contract_version and match the schema")
    observed = out.get("observed") or {}
    for key, val in sorted(observed.items()):
        if key == "source":
            if val != "P13_OBSERVATION_RECEIPT_REQUIRED":
                errs.append("observed.source must be P13_OBSERVATION_RECEIPT_REQUIRED")
        elif val is not None:
            errs.append("observed.%s must stay null until a P13 observation receipt exists" % key)
    readiness = out.get("readiness") or {}
    for key in ("deploymentClaim", "liveProtectionClaim", "watchdogSweepClaim"):
        if readiness.get(key) != "NONE":
            errs.append("readiness.%s must be NONE; outputs describe declaration readiness only" % key)
    if readiness.get("humanFallbackRequired") is not True:
        errs.append("readiness.humanFallbackRequired must be true")
    for key, want in (("declarationReadiness", "${local.declaration_readiness}"),
                      ("blockers", "${local.readiness_blockers}"),
                      ("externalGatesPending", "${local.external_gates_pending}")):
        if readiness.get(key) != want:
            errs.append("readiness.%s must be %s" % (key, want))
    if "not a guaranteed billing cap" not in str(readiness.get("terminationObjective")):
        errs.append("readiness.terminationObjective must state that the 60-minute objective is not a billing cap")
    cfg = out.get("config") or {}
    if cfg.get("kmsKeyRef") is not None or cfg.get("encryption") != "SSE-S3":
        errs.append("config.kmsKeyRef must be null for SSE-S3")
    resource_fields = {
        "serviceRoleArn": "${one(aws_iam_role.emr_service[*].arn)}",
        "instanceProfileArn": "${one(aws_iam_instance_profile.emr_ec2[*].arn)}",
        "subnetId": "${local.selected_private_subnet_id}",
    }
    for key, want in sorted(resource_fields.items()):
        if cfg.get(key) != want:
            errs.append("config.%s must be %s (resource attribute, never constructed)" % (key, want))
    for key, val in sorted((cfg.get("securityGroupIds") or {}).items()):
        if not str(val).startswith("${one(aws_security_group."):
            errs.append("config.securityGroupIds.%s must come from the resource" % key)
    wd = cfg.get("watchdog") or {}
    for key in ("functionName", "functionArn", "functionVersion", "functionQualifiedArn", "scheduleGroupName",
                "scheduleName", "scheduleArn", "notificationTopicArn"):
        if not str(wd.get(key)).startswith("${one(aws_"):
            errs.append("config.watchdog.%s must come from a declared resource attribute" % key)
    for s in walk_strings(out):
        if "arn:aws:" in s:
            errs.append("the contract output must not construct ARNs (%r)" % s[:60])
    if cfg.get("yarn") != "${local.yarn_site}":
        errs.append("config.yarn must be local.yarn_site")
    if cfg.get("spark") != "${local.spark_defaults}":
        errs.append("config.spark must be local.spark_defaults")
    io = cfg.get("io") or {}
    col = cfg.get("collection") or {}
    na = cfg.get("notificationAcknowledgement") or {}
    wanted = (
        ("workingOutputsPrefix", cfg.get("workingOutputsPrefix"), "${local.working_outputs_prefix}"),
        ("workingSparkEventsPrefix", cfg.get("workingSparkEventsPrefix"), "${local.working_spark_events_prefix}"),
        ("io.workingOutputsUri", io.get("workingOutputsUri"), "${local.working_outputs_uri}"),
        ("io.workingSparkEventsUri", io.get("workingSparkEventsUri"), "${local.working_spark_events_uri}"),
        ("io.checkpointsUri", io.get("checkpointsUri"), "${local.checkpoints_uri}"),
        ("io.retainedOutputsPrefix", io.get("retainedOutputsPrefix"), "${local.outputs_prefix}"),
        ("io.retainedSparkEventsPrefix", io.get("retainedSparkEventsPrefix"), "${local.spark_events_prefix}"),
        ("io.sparkEventLog.dir", (io.get("sparkEventLog") or {}).get("dir"), "${local.working_spark_events_uri}"),
        ("io.expectedCommitter.coreSite", (io.get("expectedCommitter") or {}).get("coreSite"),
         "${local.s3a_committer_core_site}"),
        ("collection.collectionReceiptsPrefix", col.get("collectionReceiptsPrefix"), "${local.collection_receipts_prefix}"),
        ("collection.publicationReceiptsPrefix", col.get("publicationReceiptsPrefix"),
         "${local.publication_receipts_prefix}"),
        ("collection.destinations.outputsPrefix", (col.get("destinations") or {}).get("outputsPrefix"),
         "${local.outputs_prefix}"),
        ("collection.sources.workingOutputsPrefix", (col.get("sources") or {}).get("workingOutputsPrefix"),
         "${local.working_outputs_prefix}"),
        ("notificationAcknowledgement.declaredSubscriptionArn", na.get("declaredSubscriptionArn"),
         "${one(aws_sns_topic_subscription.watchdog_email[*].arn)}"),
        ("notificationAcknowledgement.recipientDeclared", na.get("recipientDeclared"),
         "${local.notification_recipient_present}"),
    )
    for label, got, want in wanted:
        if got != want:
            errs.append("config.%s must be %s" % (label, want))
    if "!local.readiness_checks.NOTIFICATION_CONFIRMATION_BINDING_MISMATCH" not in str(na.get("bindingValid")):
        errs.append("config.notificationAcknowledgement.bindingValid must derive from the binding check")
    c = v.res("aws_emr_cluster", "b2")
    cap = cfg.get("capacity") or {}
    for key, group in (("primary", "master_instance_group"), ("core", "core_instance_group")):
        g = blk(c.get(group)) or {}
        entry = cap.get(key) or {}
        if entry.get("instanceType") != g.get("instance_type") or entry.get("count") != g.get("instance_count") \
                or entry.get("market") != "ON_DEMAND":
            errs.append("config.capacity.%s must match the declared %s" % (key, group))
    for key, val in (("task", None), ("spot", False), ("scaling", "NONE"),
                     ("stepConcurrencyLevel", c.get("step_concurrency_level")),
                     ("terminationProtection", c.get("termination_protection")),
                     ("keepAliveWhenNoSteps", c.get("keep_job_flow_alive_when_no_steps")),
                     ("idleTimeoutSeconds", (blk(c.get("auto_termination_policy")) or {}).get("idle_timeout"))):
        if not strict_equal(cap.get(key), val):
            errs.append("config.capacity.%s must be %r" % (key, val))
    ebs = cfg.get("ebs") or {}
    core_ebs = blk((blk(c.get("core_instance_group")) or {}).get("ebs_config")) or {}
    data = ebs.get("data") or {}
    if data.get("sizeGiB") != core_ebs.get("size") or data.get("type") != core_ebs.get("type") \
            or data.get("iops") != core_ebs.get("iops") or data.get("throughputMiBps") != core_ebs.get("throughput"):
        errs.append("config.ebs.data must match the declared core ebs_config")
    if (ebs.get("root") or {}).get("sizeGiB") != c.get("ebs_root_volume_size") or ebs.get("accountDefaultsChanged") is not False:
        errs.append("config.ebs.root must match ebs_root_volume_size and account defaults must be unchanged")
    errs.extend(check_example(v, model))
    return errs


TOKEN_RE = re.compile(r"\$\{((?:var|local)\.[a-z0-9_]+)\}")


def render(value, v, preview, depth=0):
    """Substitute plain ${var.x} and ${local.x} tokens with preview inputs and local values. Anything else
    stays unrendered, so it can never equal the example. This is token substitution, not HCL evaluation."""
    if depth > 8:
        return value
    if isinstance(value, dict):
        return {k: render(x, v, preview, depth) for k, x in value.items() if k != "//"}
    if isinstance(value, list):
        return [render(x, v, preview, depth) for x in value]
    if not isinstance(value, str):
        return value
    whole = TOKEN_RE.fullmatch(value)
    if whole and whole.group(1).startswith("local.") and \
            isinstance(v.locals.get(whole.group(1)[6:]), (dict, list, bool)):
        return render(v.locals[whole.group(1)[6:]], v, preview, depth + 1)

    def sub(match):
        name = match.group(1)
        if name.startswith("var."):
            val = preview.get(name[4:])
            return val if isinstance(val, str) else match.group(0)
        loc = v.locals.get(name[6:])
        if isinstance(loc, str):
            done = render(loc, v, preview, depth + 1)
            return done if "${" not in done else match.group(0)
        return match.group(0)

    return TOKEN_RE.sub(sub, value)


def check_example(v, model):
    errs = []
    ex = model.get("example") or {}
    preview = model.get("preview") or {}
    errs.extend("example: %s" % e for e in validate_schema(ex, model.get("schema") or {}))
    cfg = ex.get("config") or {}
    readiness = ex.get("readiness") or {}
    for key, val in sorted((ex.get("observed") or {}).items()):
        if key != "source" and val is not None:
            errs.append("example observed.%s must be null" % key)
    blockers = readiness.get("blockers")
    state = readiness.get("declarationReadiness")
    if state == "DECLARATION_READY":
        if blockers:
            errs.append("example: DECLARATION_READY requires zero blockers")
        for key in ("sourceCommit", "sourceDigest", "jarPin", "inputPin", "attemptIntent",
                    "attemptAcknowledgement"):
            if cfg.get(key) is None:
                errs.append("example: DECLARATION_READY with null %s" % key)
        if (cfg.get("notificationAcknowledgement") or {}).get("bindingValid") is not True:
            errs.append("example: DECLARATION_READY without a valid notification binding")
        if (cfg.get("watchdog") or {}).get("artifact") is None:
            errs.append("example: DECLARATION_READY with a null watchdog artifact")
    elif state == "NOT_READY" and not blockers:
        errs.append("example: NOT_READY requires at least one blocker")
    for key, local in (("cleanupAllowlist", "cleanup_allowlist"), ("retainedResources", "retained_resources"),
                       ("retainedSupportResources", "retained_support_resources"),
                       ("cleanupOrderingRule", "cleanup_ordering_rule"), ("retentionNote", "retention_note")):
        if cfg.get(key) != v.locals.get(local):
            errs.append("example config.%s must equal local.%s" % (key, local))
    if readiness.get("externalGatesPending") != v.locals.get("external_gates_pending"):
        errs.append("example readiness.externalGatesPending must equal local.external_gates_pending")
    for addr in as_list(v.locals.get("cleanup_allowlist")) + as_list(v.locals.get("retained_resources")):
        match = ADDR_RE.match(str(addr))
        if not match or (match.group(1), match.group(2)) not in v.resources:
            errs.append("cleanup or retention entry %r names no declared resource" % addr)
    lists = [("cleanup_allowlist", as_list(v.locals.get("cleanup_allowlist"))),
             ("retained_resources", as_list(v.locals.get("retained_resources"))),
             ("retained_support_resources", as_list(v.locals.get("retained_support_resources")))]
    seen = {}
    for name, entries in lists:
        for addr in entries:
            base = str(addr).split(" ")[0]
            if base in seen and seen[base] != name:
                errs.append("resource %s is in both %s and %s" % (base, seen[base], name))
            seen.setdefault(base, name)
    declared = {"%s.%s" % key for key in v.resources}
    for addr in sorted(declared - set(seen)):
        errs.append("declared resource %s is in no teardown or retention list" % addr)
    if any(str(a).startswith("aws_s3_bucket") for a in as_list(v.locals.get("cleanup_allowlist"))):
        errs.append("the bucket and its evidence must never be on the cleanup allowlist")
    attempt = preview.get("attempt_id")
    bucket = preview.get("bucket_name")
    for key, sub in (("runsPrefix", ""), ("inputsPrefix", "inputs/"), ("outputsPrefix", "outputs/"),
                     ("checkpointsPrefix", "checkpoints/"), ("sparkEventsPrefix", "spark-events/"),
                     ("workingOutputsPrefix", "working/outputs/"), ("workingSparkEventsPrefix", "working/spark-events/"),
                     ("emrLogsPrefix", "emr-logs/"), ("controlPrefix", "control/"), ("receiptsPrefix", "receipts/")):
        if cfg.get(key) != "runs/%s/%s" % (attempt, sub):
            errs.append("example config.%s must match the preview attempt" % key)
    if cfg.get("logUri") != "s3://%s/runs/%s/emr-logs/" % (bucket, attempt):
        errs.append("example config.logUri must match the preview bucket and attempt")
    if cfg.get("yarn") != EXPECTED_YARN:
        errs.append("example config.yarn must equal the reviewed YARN configuration")
    if cfg.get("spark") != render(EXPECTED_SPARK, v, preview):
        errs.append("example config.spark must equal the reviewed Spark configuration for the preview inputs")
    out_cfg = (((v.outputs.get("b2_infra_contract") or {}).get("value")) or {}).get("config") or {}
    for key in ("spark", "workingOutputsPrefix", "workingSparkEventsPrefix", "io", "collection", "costDelta"):
        if render(out_cfg.get(key), v, preview) != cfg.get(key):
            errs.append("example config.%s must equal the rendered output for the preview inputs" % key)
    toggles = cfg.get("toggles") or {}
    pairs = (("foundation", "enable_foundation"), ("temporaryEgress", "enable_temporary_egress"),
             ("watchdogInfrastructure", "enable_watchdog_infrastructure"), ("attemptArm", "enable_attempt_arm"),
             ("cluster", "enable_cluster"))
    for key, var in pairs:
        if toggles.get(key) is not preview.get(var):
            errs.append("example toggles.%s must equal the preview %s" % (key, var))
    if cfg.get("inputMode") != preview.get("input_mode") or cfg.get("accountId") != preview.get("account_id"):
        errs.append("example inputMode and accountId must equal the preview inputs")
    return errs


def check_preview(v, model):
    errs = []
    pv = model.get("preview") or {}
    for key in sorted(pv):
        if key not in v.variables:
            errs.append("preview sets undeclared variable %s" % key)
    for name, decl in sorted(v.variables.items()):
        if isinstance(decl, dict) and "default" not in decl and name not in pv:
            errs.append("preview omits required variable %s" % name)
    if pv.get("input_mode") != "LOCAL_PREVIEW":
        errs.append("preview input_mode must be LOCAL_PREVIEW")
    for var in TOGGLE_OF_COUNT.values():
        if pv.get(var) is not False:
            errs.append("preview %s must be false" % var)
    for name in NULLABLE_INPUTS:
        if pv.get(name, None) is not None:
            errs.append("preview %s must be null (no invented pins or receipts)" % name)
    if pv.get("account_id") != "000000000000":
        errs.append("preview account_id must be the fictional 000000000000")
    bucket = str(pv.get("bucket_name"))
    if "local-preview" not in bucket or "not-real" not in bucket:
        errs.append("preview bucket_name must be visibly fictional")
    if "local-preview" not in str(pv.get("attempt_id")):
        errs.append("preview attempt_id must be visibly fictional")
    return errs


def check_secrets(v, model):
    errs = []
    key_id = re.compile(r"(?<![A-Z0-9])(AKIA|ASIA)[A-Z0-9]{16}(?![A-Z0-9])")
    pem = re.compile("-" * 5 + "BEGIN [A-Z ]*PRIVATE KEY")
    assignment = re.compile(r"(?i)(aws_secret_access_key|aws_session_token|password|passwd)\"?\s*[:=]\s*\"?[^\s\",}]")
    email = re.compile(r"[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+\.[A-Za-z0-9.-]*[A-Za-z]{2,}")
    for rel in sorted(model.get("texts") or {}):
        text = model["texts"][rel]
        if key_id.search(text):
            errs.append("%s contains an AWS access key ID pattern" % rel)
        if pem.search(text):
            errs.append("%s contains a private key block" % rel)
        if not rel.endswith(".py") and assignment.search(text):
            errs.append("%s contains a credential assignment" % rel)
        if rel.endswith(".json") and email.search(text):
            errs.append("%s contains an email address; recipients belong only in an approved var-file" % rel)
    return errs


def observed_slots(value, path):
    """Yield (path, value) for every receipt slot in the evidence contract."""
    if isinstance(value, dict):
        for key in sorted(value):
            sub = "%s.%s" % (path, key)
            if key in OBSERVED_SLOT_KEYS:
                yield sub, value[key]
            else:
                yield from observed_slots(value[key], sub)
    elif isinstance(value, list):
        for i, item in enumerate(value):
            yield from observed_slots(item, "%s[%d]" % (path, i))


def check_evidence(v, model):
    """LOG-CONTRACT-01 safeguards on the declared evidence contract. Static text checks only: they prove the
    declaration states the requirement, not that any receipt, log, or runtime value exists."""
    errs = []
    ec = v.locals.get("evidence_contract")
    if not isinstance(ec, dict):
        return ["local.evidence_contract must be an object"]
    out = (v.outputs.get("b2_infra_contract") or {}).get("value") or {}
    col = (out.get("config") or {}).get("collection") or {}
    if col.get("evidenceContract") != "${local.evidence_contract}":
        errs.append("config.collection.evidenceContract must be ${local.evidence_contract}")
    if ec.get("version") != EVIDENCE_VERSION or ec.get("observedValuesInThisOutput") != "NONE":
        errs.append("the evidence contract must carry version %s and observedValuesInThisOutput NONE" % EVIDENCE_VERSION)
    ex_ec = ((((model.get("example") or {}).get("config") or {}).get("collection")) or {}).get("evidenceContract")
    for label, doc in (("local.evidence_contract", ec), ("example evidenceContract", ex_ec)):
        for path, val in observed_slots(doc, label):
            if val is not None:
                errs.append("%s must stay null; HCL and the preview never fabricate a receipt" % path)

    # BOOTSTRAP-02: J11 is wired (literal true) with fail-closed input, binding, and source-pin checks. The
    # J11_LOCALIZATION_NOT_WIRED code stays as a structural guard against reverting the wiring.
    if v.locals.get("j11_localization_wired") is not True:
        errs.append("local.j11_localization_wired must be the literal true (BOOTSTRAP-02 wiring)")
    if (v.locals.get("readiness_checks") or {}).get(J11_BLOCKER) != "${!local.j11_localization_wired}":
        errs.append("readiness must carry %s = ${!local.j11_localization_wired}" % J11_BLOCKER)
    j11 = ec.get("j11Bootstrap") or {}
    if j11.get("j11LocalizationWired") != "${local.j11_localization_wired}" \
            or sorted(as_list(j11.get("readinessBlockers"))) != sorted([J11_BLOCKER] + J11_CODES) \
            or j11.get("clusterEnablingBlockedWhileAnyBlockerHolds") is not True \
            or j11.get("cliFlagsWired") is not True or j11.get("bootstrapActionDeclared") is not True \
            or j11.get("wiringIsDeploymentProofOrHostReceipt") is not False \
            or j11.get("configSection") != "config.j11Localization":
        errs.append("j11Bootstrap must state the wired declaration, every J11 blocker, the blocked cluster while any "
                    "holds, and that wiring is not deployment proof or a host receipt")
    ex_cfg = (model.get("example") or {}).get("config") or {}
    ex_ready = (model.get("example") or {}).get("readiness") or {}
    if ex_cfg.get("inputMode") == "LOCAL_PREVIEW" and (
            ex_ready.get("declarationReadiness") != "NOT_READY"
            or "J11_LOCALIZATION_INPUT_MISSING" not in as_list(ex_ready.get("blockers"))):
        errs.append("a disabled LOCAL_PREVIEW example must stay NOT_READY with J11_LOCALIZATION_INPUT_MISSING")

    # Config layers: intended, submitted, and runtime-effective stay distinct.
    layers = ec.get("configLayers") or {}
    if layers.get("intendedIsSubmitReceipt") is not False or layers.get("submittedIsRuntimeEffective") is not False \
            or layers.get("unobservedRuntimeEffectiveValue") != "UNKNOWN":
        errs.append("configLayers must keep intended, submitted, and runtime-effective config distinct "
                    "(unobserved runtime value UNKNOWN)")

    # 1. Per-step actual JAR receipt.
    sub = ec.get("stepSubmission") or {}
    if as_list(sub.get("requiredPerStep")) != EVIDENCE_STEPS:
        errs.append("stepSubmission must require a receipt for each of %s" % EVIDENCE_STEPS)
    missing = [f for f in JAR_RECEIPT_FIELDS if f not in as_list(sub.get("receiptFields"))]
    if missing:
        errs.append("stepSubmission receipts must record %s" % missing)
    if sub.get("selectedExpectedJarSha256") != SELECTED_JAR_SHA256 \
            or sub.get("bindingRequires") != "IMMUTABLE_HOLD_OR_VERSION_PINNED_MATERIALIZATION" \
            or sub.get("globalExpectedShaSufficient") is not False \
            or sub.get("laterHashOfMutableKeySufficient") is not False or sub.get("submitterImplemented") is not False:
        errs.append("stepSubmission must bind the actual submitted bytes under an immutable hold or version pin; a "
                    "global expected SHA or a later hash of a mutable key is insufficient")

    # 3. Submitted config: explicit AQE=false for both steps, resolved settings recorded.
    sc = ec.get("submittedConfig") or {}
    if as_list(sc.get("requiredPerStep")) != EVIDENCE_STEPS:
        errs.append("submittedConfig must require a receipt for each of %s" % EVIDENCE_STEPS)
    explicit = sc.get("requiredExplicitSubmittedSettings") or {}
    for step in EVIDENCE_STEPS:
        if (explicit.get(step) or {}).get("spark.sql.adaptive.enabled") != "false":
            errs.append("submittedConfig must require an explicit submitted spark.sql.adaptive.enabled=false for %s"
                        % step)
    missing = [f for f in SUBMITTED_CONFIG_FIELDS if f not in as_list(sc.get("receiptFields"))]
    missing += [k for k in SUBMITTED_RESOLVED_KEYS if k not in as_list(sc.get("requiredResolvedKeys"))]
    if missing:
        errs.append("submittedConfig must record %s" % missing)
    if "not full AQE" not in str(sc.get("producerSourceNote")):
        errs.append("submittedConfig must state that the producer source does not disable full AQE")

    # 2. Per-node clocks: UNKNOWN or null when unavailable, never zero.
    clk = ec.get("nodeClocks") or {}
    missing = [f for f in CLOCK_FIELDS if f not in as_list(clk.get("receiptFields"))]
    if missing:
        errs.append("nodeClocks receipts must record %s" % missing)
    if clk.get("unavailableValue") != "UNKNOWN_OR_NULL_NEVER_ZERO" or clk.get("requiredPerEligibleNode") is not True \
            or clk.get("replacementNodeRequiresOwnMeasurement") is not True or clk.get("numericTolerance") is not None \
            or clk.get("continuousSynchronizationClaim") != "NONE" \
            or clk.get("identityCorrelation") != "IDS_NOT_TIMESTAMPS_ALONE" \
            or "BEFORE_WORKLOAD" not in as_list(clk.get("sampleTimes")):
        errs.append("nodeClocks must record UNKNOWN or null (never zero), sample before the workload, measure "
                    "replacements, invent no tolerance, and correlate by IDs")

    # 4. Graph checkpoint inventory.
    cp = ec.get("checkpointInventory") or {}
    missing = [f for f in CHECKPOINT_FIELDS if f not in as_list(cp.get("receiptFields"))]
    missing += [f for f in CHECKPOINT_ENTRY_FIELDS if f not in as_list(cp.get("listingEntryFields"))]
    if missing:
        errs.append("checkpointInventory must record %s" % missing)
    if cp.get("declaredRoot") != "${local.checkpoints_uri}" or "GRAPH" not in as_list(cp.get("requiredForSteps")) \
            or cp.get("receiptPrefix") != "${local.collection_receipts_prefix}" \
            or cp.get("receiptInsideProducerOrJ11Closure") is not False \
            or cp.get("missingListingMeans") != "COLLECTION_GAP_NOT_VERIFIED_EMPTY" \
            or cp.get("cleanupAuthority") != "NONE":
        errs.append("checkpointInventory must be required for the graph step, rooted at local.checkpoints_uri, "
                    "receipted outside producer and J11 trees, treat a missing listing as a gap, and grant no cleanup")

    # Layout accepted by P15.
    lay = ec.get("layout") or {}
    for key, want in sorted(EXPECTED_LAYOUT.items()):
        if lay.get(key) != want:
            errs.append("layout.%s must be %s" % (key, want))

    # Log delivery, finalization, coverage, and watchdog precedence.
    logs = ec.get("logDelivery") or {}
    if as_list(logs.get("itemStates")) != LOG_ITEM_STATES or logs.get("missingIsEmpty") is not False \
            or logs.get("notApplicableRequiresReason") is not True:
        errs.append("logDelivery item states must be %s, with MISSING never empty and NOT_APPLICABLE reasoned"
                    % LOG_ITEM_STATES)
    missing = [c for c in LOG_INCOMPLETE_WHEN if c not in as_list(logs.get("publicationIncompleteWhen"))]
    missing += [c for c in LOG_NOT_COMPLETION if c not in as_list(logs.get("deliveryCompletionNotEstablishedBy"))]
    if missing or logs.get("uploadCompleteSentinel") != "NONE_INVENTED" \
            or logs.get("universalFilenameAssumption") is not False:
        errs.append("logDelivery must keep publication INCOMPLETE on pending, missing, or unproven finalization, "
                    "aggregation, or delivery, and invent no completion signal: %s" % missing)
    wd = logs.get("watchdogPrecedence") or {}
    if wd.get("watchdogDeadlineOverridesCollection") is not True or wd.get("extendDeadlineForLogs") is not False:
        errs.append("the watchdog deadline must override collection and never be extended to wait for logs")
    chans = {c.get("name"): c for c in as_list(logs.get("channels")) if isinstance(c, dict)}
    if (chans.get("CLOUDWATCH_EMR_STREAMING") or {}).get("configured") != "NOT_CONFIGURED" or \
            (chans.get("SPARK_EVENT_LOG") or {}).get("expectedLocation") != "${local.working_spark_events_prefix}":
        errs.append("logDelivery must state CloudWatch EMR streaming is not configured and the Spark event log is "
                    "written directly to the working prefix")

    # Conditional successful-event-log gate and the two-worker join.
    gate = ec.get("successfulEventLogGate") or {}
    if gate.get("appliesOnlyAfter") != "WRITER_OBSERVED_SINGLE_FILE_NONROLLING" \
            or any(r not in as_list(gate.get("requires")) for r in EVENT_LOG_GATE_REQUIRES) \
            or gate.get("applicationEndAloneProvesProducerSuccess") is not False:
        errs.append("the successful event-log gate applies only after an observed single-file nonrolling writer and "
                    "needs every binding; ApplicationEnd alone proves nothing")
    two = ec.get("twoWorkerEvidence") or {}
    if as_list(two.get("joinChain")) != TWO_WORKER_JOIN or not strict_equal(two.get("requiredDistinctWorkers"), 2) \
            or two.get("sameExecutionRequired") is not True or two.get("configuredExecutorCountSufficient") is not False:
        errs.append("two-worker evidence must join %s to two distinct observed workers in one execution" % TWO_WORKER_JOIN)

    # Publication completeness, inventory, and transport.
    missing = [r for r in PUBLICATION_COMPLETE_REQUIRES if r not in as_list(col.get("publicationCompleteRequires"))]
    missing += [f for f in MAPPING_FIELDS if f not in as_list(col.get("mappingFields"))]
    if "J11_FULL_CLOSURE" not in as_list(col.get("inputInventoryMustInclude")):
        missing.append("inputInventoryMustInclude J11_FULL_CLOSURE")
    if missing:
        errs.append("collection publication completeness and inventory must include %s" % missing)
    outcomes = ec.get("outcomes") or {}
    if outcomes.get("anyOutcomeImpliesAnother") is not False or outcomes.get("byteCopySuccessIsCompleteEvidence") is not False:
        errs.append("producer, R4, and publication outcomes must stay independent; a byte copy is not complete evidence")
    tr = ec.get("publicationTransport") or {}
    if tr.get("directCopyObjectToConditionalWriteEnforcedPrefix") != "FAILS_NOT_A_PUBLICATION_PATH" \
            or tr.get("conditionalPublishImpliesCopyCompatibility") is not False or tr.get("implemented") is not False:
        errs.append("publicationTransport must not treat CopyObject as a conditional publication path")
    return errs


def render_j11(value, v, preview):
    """render() plus the J11 forms it cannot substitute: try(var.j11_localization..., null), the whole input, and
    the declared-state local. With a null preview binding they render to null and NOT_DECLARED. Token
    substitution only, not HCL evaluation."""
    if isinstance(value, dict):
        return {k: render_j11(x, v, preview) for k, x in value.items() if k != "//"}
    if isinstance(value, list):
        return [render_j11(x, v, preview) for x in value]
    if not isinstance(value, str):
        return value
    if preview.get("j11_localization") is None:
        if J11_TRY_RE.fullmatch(value) or value == "${var.j11_localization}":
            return None
        if value == "${local.j11_declared_input_state}":
            return "NOT_DECLARED"
    whole = TOKEN_RE.fullmatch(value)
    if whole and whole.group(1).startswith("local.") and \
            isinstance(v.locals.get(whole.group(1)[6:]), (dict, list, bool)):
        return render_j11(v.locals[whole.group(1)[6:]], v, preview)
    return render(value, v, preview)


def j11_scenarios(v):
    """Targeted cases for the J11 binding mirror. Every value is a visibly fictional fixture."""
    errs = []
    bind = {"J11_LOCALIZATION_BINDING_MISMATCH"}
    pin = {"J11_LOCALIZATION_SOURCE_PIN_MISMATCH"}

    def good(attempt):
        pfx = "runs/%s/inputs/j11/" % attempt
        return {
            "artifact": {"bucket": "scholarchain-b2-fixture-not-real", "key": J11_ARTIFACT_KEY,
                         "version_id": "FIXTURE-artifact-version-not-real", "sha256": J11_ARTIFACT_SHA256,
                         "size_bytes": J11_ARTIFACT_SIZE},
            "inventory": {"bucket": "scholarchain-b2-fixture-not-real", "key": pfx + "inventory/producer-inventory.json",
                          "version_id": "FIXTURE-inventory-version-not-real", "sha256": "ab" * 32,
                          "inventory_class": "PRODUCER"},
            "producer_run_prefix": pfx + "producer/snapshot=fixture/run=fixture/",
            "java_path": "/opt/fixture/jvm/bin/java",
            "aws_cli_path": "/opt/fixture/bin/aws",
        }

    def mod(changes, attempt="b2-fixture-0001"):
        doc = copy.deepcopy(good(attempt))
        for dotted, value in changes.items():
            target = doc
            parts = dotted.split(".")
            for part in parts[:-1]:
                target = target[part]
            target[parts[-1]] = value
        return doc

    pfx = "runs/b2-fixture-0001/inputs/j11/"
    other_sha = "ef" * 32
    cases = [
        ("valid binding", mod({}), {}, set()),
        ("absent binding", None, {}, {"J11_LOCALIZATION_INPUT_MISSING"}),
        ("LOCAL_SOURCE inventory", mod({"inventory.inventory_class": "LOCAL_SOURCE"}), {}, bind),
        ("SYNTHETIC inventory", mod({"inventory.inventory_class": "SYNTHETIC"}), {}, bind),
        ("artifact in another bucket", mod({"artifact.bucket": "other-bucket-not-real"}), {}, bind),
        ("inventory in another bucket", mod({"inventory.bucket": "other-bucket-not-real"}), {}, bind),
        ("other artifact digest", mod({"artifact.sha256": other_sha,
                                       "artifact.key": "artifacts/%s/j11-localization-bootstrap.sh" % other_sha}), {}, bind),
        ("wrong artifact size", mod({"artifact.size_bytes": J11_ARTIFACT_SIZE - 1}), {}, bind),
        ("artifact key not content-addressed", mod({"artifact.key": "artifacts/j11-localization-bootstrap.sh"}), {}, bind),
        ("artifact digest equals source_digest", mod({}), {"source_digest": J11_ARTIFACT_SHA256}, bind),
        ("artifact version 'null'", mod({"artifact.version_id": "null"}), {}, bind),
        ("empty inventory version", mod({"inventory.version_id": ""}), {}, bind),
        ("uppercase inventory SHA-256", mod({"inventory.sha256": "AB" * 32}), {}, bind),
        ("inventory under another attempt", mod({"inventory.key": "runs/other-attempt/inputs/j11/inv.json"}), {}, bind),
        ("inventory outside inputs/j11/", mod({"inventory.key": "runs/b2-fixture-0001/inputs/inv.json"}), {}, bind),
        ("inventory key traversal", mod({"inventory.key": pfx + "../control/intent.json"}), {}, bind),
        ("inventory key query", mod({"inventory.key": pfx + "inv.json?versionId=x"}), {}, bind),
        ("inventory key fragment", mod({"inventory.key": pfx + "inv.json#x"}), {}, bind),
        ("inventory key control character", mod({"inventory.key": pfx + "inv\n.json"}), {}, bind),
        ("producer prefix under another attempt", mod({"producer_run_prefix": "runs/other-attempt/inputs/j11/p/"}), {}, bind),
        ("producer prefix without trailing slash", mod({"producer_run_prefix": pfx + "producer"}), {}, bind),
        ("inventory inside the producer prefix",
         mod({"inventory.key": pfx + "producer/snapshot=fixture/run=fixture/inv.json"}), {}, bind),
        ("producer prefix is the whole J11 subtree", mod({"producer_run_prefix": pfx}), {}, bind),
        ("relative java path", mod({"java_path": "bin/java"}), {}, bind),
        ("AWS CLI path traversal", mod({"aws_cli_path": "/usr/../bin/aws"}), {}, bind),
        ("PRODUCER inventory for a local- attempt", mod({}, "local-fixture-0001"), {"attempt_id": "local-fixture-0001"},
         bind),
        ("source commit differs", mod({}), {"source_commit": "0" * 40}, pin),
        ("JAR SHA-256 differs", mod({}), {"job_jar": {"sha256": "00" * 32}}, pin),
        ("JAR pin absent", mod({}), {"job_jar": None}, pin),
    ]
    for name, binding, overrides, want in cases:
        vals = {"attempt_id": "b2-fixture-0001", "bucket_name": "scholarchain-b2-fixture-not-real",
                "source_commit": J11_P6_SOURCE, "source_digest": "cd" * 32,
                "job_jar": {"sha256": SELECTED_JAR_SHA256}, "j11_localization": binding}
        vals.update(overrides)
        got = j11_blockers(vals) & set(J11_CODES)
        if got != want:
            errs.append("J11 scenario %r: expected %s, got %s" % (name, sorted(want), sorted(got)))
    return errs


def check_j11(v, model):
    """BOOTSTRAP-02: nullable bound J11 inputs, the exact HCL launcher and accepted P13 argv, the owned launcher
    source, operator proposal scope, the j11Localization contract, docs, and the binding scenarios. Static text
    and structure only: it proves the declaration states each rule, not that EMR accepts or runs it."""
    errs = []
    texts = model.get("texts") or {}
    loc = v.locals
    decl = v.variables.get("j11_localization") or {}
    jtype = str(decl.get("type", ""))
    for field in ("artifact = object(", "inventory = object(", "producer_run_prefix = string", "java_path = string",
                  "aws_cli_path = string", "version_id = string", "size_bytes = number", "inventory_class = string"):
        if field not in jtype:
            errs.append("var.j11_localization type must include %s" % field)
    cond = " ".join(str(x.get("condition", "")) for x in as_list(decl.get("validation")) if isinstance(x, dict))
    for needle in J11_VALIDATION_NEEDLES:
        if needle not in cond:
            errs.append("var.j11_localization validation must include %s" % needle)
    if not cond.endswith(", false)}"):
        errs.append("var.j11_localization validation must fail closed (try(..., false))")

    acc = loc.get("j11_accepted") or {}
    for key, want in sorted(J11_ACCEPTED.items()):
        if not strict_equal(acc.get(key), want):
            errs.append("local.j11_accepted.%s must be %r" % (key, want))
    if "reran none" not in str(acc.get("p13ReportedEvidence")):
        errs.append("local.j11_accepted must state that P12 reran no P13 test or verification")
    tsv = loc.get("j11_source_tsv_provenance") or {}
    for key, want in sorted(J11_TSV.items()):
        if not strict_equal(tsv.get(key), want):
            errs.append("local.j11_source_tsv_provenance.%s must be %r" % (key, want))
    if tsv.get("status") != "P6_RAW_TSV_REQUEST_CLOSED" or tsv.get("notListedIsAuthorityClass") is not False \
            or tsv.get("remoteThirtyFileSuccessClaim") is not False or tsv.get("localSourceFeedsRemoteBootstrap") is not False:
        errs.append("the TSV provenance must be CLOSED, external only, keep NOT_LISTED out of authority, and claim no "
                    "remote 30-file success")
    for name, want in sorted(J11_EXPECTED_LOCALS.items()):
        if loc.get(name) != want:
            errs.append("local.%s must be %r" % (name, want))
    if loc.get("j11_launcher_args") != J11_LAUNCHER_ARGS:
        errs.append("local.j11_launcher_args must be exactly the reviewed launcher locator, version, SHA-256, size, "
                    "account, Region, and AWS CLI arguments")
    if loc.get("j11_artifact_args") != J11_ARTIFACT_ARGS:
        errs.append("local.j11_artifact_args must be exactly the accepted P13 caller-facing argv")
    args = as_list(loc.get("j11_artifact_args"))
    flags = [a for a in args if isinstance(a, str) and a.startswith("--")]
    if "remote" in args or set(flags) & P13_HEADER_RESERVED or len(flags) != len(set(flags)) \
            or set(flags) != (P13_REMOTE_REQUIRED - P13_HEADER_RESERVED) | {"--aws", "--create-parents"} \
            or set(flags) - P13_REMOTE_REQUIRED - P13_REMOTE_OPTIONAL:
        errs.append("artifact argv must hold each accepted remote flag once, never the subcommand or the header's "
                    "reserved --work-dir, --stdout-path, or --stderr-path")

    c = v.res("aws_emr_cluster", "b2")
    want_ba = [{"name": "scholarchain-b2-j11-localization", "path": "/usr/bin/python3",
                "args": "${local.j11_bootstrap_args}"}]
    if c.get("bootstrap_action") != want_ba:
        errs.append("aws_emr_cluster.b2 bootstrap_action must be exactly the local /usr/bin/python3 launcher with "
                    "local.j11_bootstrap_args (no S3 or unversioned bootstrap path)")
    for dep in ("aws_iam_role_policy.emr_ec2_attempt_s3", "aws_s3_bucket_policy.b2"):
        if dep not in deps_of(c):
            errs.append("the cluster must depend on %s before any node bootstraps" % dep)
    for fname in sorted(model["tf"]):
        for s in walk_strings(model["tf"][fname]):
            for expr in interpolations(s):
                if re.search(r"(?<![\w.])(file|filesha256|filebase64|templatefile|fileexists|fileset)\(", expr) \
                        and expr != 'concat(["-I", "-c", file(local.j11_launcher_source_path)], ' \
                                    'local.j11_launcher_args, ["--"], local.j11_artifact_args)':
                    errs.append("%s: file functions may read only the owned launcher under path.module (%r)"
                                % (fname, expr[:80]))

    text = texts.get(LAUNCHER_REL)
    if text is None:
        errs.append("%s is missing" % LAUNCHER_REL)
    else:
        if len(text.encode("utf-8")) > LAUNCHER_MAX_BYTES:
            errs.append("%s exceeds the %d-byte review bound for an inline bootstrap argument"
                        % (LAUNCHER_REL, LAUNCHER_MAX_BYTES))
        try:
            tree = ast.parse(text, filename=LAUNCHER_REL, feature_version=(3, 9))
        except SyntaxError as exc:
            errs.append("%s is not Python 3.9 syntax: %s" % (LAUNCHER_REL, exc))
            tree = None
        if tree is not None:
            imported = set()
            for node in ast.walk(tree):
                if isinstance(node, ast.Import):
                    imported.update(a.name.split(".")[0] for a in node.names)
                elif isinstance(node, ast.ImportFrom):
                    imported.add((node.module or "").split(".")[0])
            if imported - LAUNCHER_IMPORTS:
                errs.append("%s imports outside the stdlib allowlist: %s" % (LAUNCHER_REL, sorted(imported - LAUNCHER_IMPORTS)))
        for needle in LAUNCHER_REQUIRED:
            if needle not in text:
                errs.append("%s must contain %r (exact-version fetch, bounded timeouts, descriptor verification, "
                            "descriptor execution, exit propagation)" % (LAUNCHER_REL, needle))
        for bad in LAUNCHER_FORBIDDEN:
            if bad in text:
                errs.append("%s must not contain %r" % (LAUNCHER_REL, bad))
        for opt in as_list(loc.get("j11_launcher_args"))[0::2]:
            if '"%s":' % opt not in text:
                errs.append("%s does not accept the HCL launcher option %s" % (LAUNCHER_REL, opt))
    tests = texts.get(LAUNCHER_CHECKS_REL)
    if tests is None:
        errs.append("%s is missing" % LAUNCHER_CHECKS_REL)
    else:
        for bad in LAUNCHER_CHECKS_FORBIDDEN:
            if bad in tests:
                errs.append("%s must not contain %r (fake AWS CLI and owned stub only)" % (LAUNCHER_CHECKS_REL, bad))
        try:
            ttree = ast.parse(tests, filename=LAUNCHER_CHECKS_REL, feature_version=(3, 9))
        except SyntaxError as exc:
            errs.append("%s is not Python 3.9 syntax: %s" % (LAUNCHER_CHECKS_REL, exc))
            ttree = None
        if ttree is not None:
            timported = set()
            for node in ast.walk(ttree):
                if isinstance(node, ast.Import):
                    timported.update(a.name.split(".")[0] for a in node.names)
                elif isinstance(node, ast.ImportFrom):
                    timported.add((node.module or "").split(".")[0])
            if timported - LAUNCHER_CHECKS_IMPORTS:
                errs.append("%s imports outside the stdlib allowlist: %s"
                            % (LAUNCHER_CHECKS_REL, sorted(timported - LAUNCHER_CHECKS_IMPORTS)))

    op = statements(loc.get("policy_operator_proposed"))
    puts = [st for st in op if st.get("Effect") == "Allow" and "s3:PutObject" in as_list(st.get("Action"))
            and J11_ARTIFACT_ARN in as_list(st.get("Resource"))]
    if not puts or any(((st.get("Condition") or {}).get("Null") or {}).get("s3:if-none-match") != "false"
                       or as_list(st.get("Resource")) != [J11_ARTIFACT_ARN] for st in puts):
        errs.append("the unattached operator proposal may create the J11 artifact key only with s3:if-none-match "
                    "present, in a statement scoped to that exact key")
    for action in ("s3:GetObject", "s3:GetObjectVersion"):
        if not any(st.get("Effect") == "Allow" and action in as_list(st.get("Action"))
                   and J11_ARTIFACT_ARN in as_list(st.get("Resource")) for st in op):
            errs.append("the operator proposal needs %s on the exact J11 artifact key for pre-create verification"
                        % action)

    out = (v.outputs.get("b2_infra_contract") or {}).get("value") or {}
    cfg = out.get("config") or {}
    jl = cfg.get("j11Localization")
    ex_jl = ((model.get("example") or {}).get("config") or {}).get("j11Localization")
    if not isinstance(jl, dict):
        errs.append("config.j11Localization must be an object")
        jl = {}
    states = jl.get("states") or {}
    if states.get("localStructureWired") != "${local.j11_localization_wired}" \
            or states.get("declaredInputConsistency") != "${local.j11_declared_input_state}" \
            or states.get("acceptedP13LocalEvidence") != "OWNER_ACCEPTED_FREEZE_5_LOCAL_ONLY_NOT_RERUN_BY_P12" \
            or states.get("emrReadiness") != "NOT_OBSERVED":
        errs.append("j11Localization.states must keep local wiring, declared consistency, accepted P13 local evidence, "
                    "and unobserved EMR readiness distinct")
    for key, want in (("acceptance", "${local.j11_accepted}"), ("input", "${var.j11_localization}"),
                      ("sourceTsvProvenance", "${local.j11_source_tsv_provenance}"),
                      ("destination", "${local.j11_destination}"), ("inputsPrefix", "${local.j11_inputs_prefix}")):
        if jl.get(key) != want:
            errs.append("j11Localization.%s must be %s" % (key, want))
    ba = jl.get("bootstrapAction") or {}
    for key, want in (("path", "/usr/bin/python3"), ("launcherArgs", "${local.j11_launcher_args}"),
                      ("artifactArgs", "${local.j11_artifact_args}"), ("argumentDelimiter", "--"),
                      ("pathGate", "LOCAL_BOOTSTRAP_PATH_AND_INTERPRETER_UNVERIFIED")):
        if ba.get(key) != want:
            errs.append("j11Localization.bootstrapAction.%s must be %r" % (key, want))
    if "ScriptBootstrapActionConfig" not in str(ba.get("pathGateReason")):
        errs.append("j11Localization.bootstrapAction must cite the EMR API ScriptBootstrapActionConfig discrepancy")
    rb = jl.get("receiptBinding") or {}
    if rb.get("bucket") != "${var.bucket_name}" or rb.get("prefix") != "${local.j11_receipts_prefix}" \
            or rb.get("keyPattern") != "${local.j11_receipts_prefix}i-*.json" \
            or rb.get("authorshipAuthenticated") is not False or rb.get("receiptSchemaChanged") is not False \
            or rb.get("receiptCarriesArtifactVersionOrSha256") is not False:
        errs.append("j11Localization.receiptBinding must bind the B2 bucket and J11 receipt prefix, change no P13 "
                    "receipt schema, and claim no authorship")
    gates = jl.get("readinessGates") or {}
    pre = gates.get("preCreatePinGate") or {}
    post = gates.get("postNodePreWorkloadHostGate") or {}
    if sorted(as_list(pre.get("codes"))) != sorted([J11_BLOCKER] + J11_CODES) \
            or pre.get("requiresHostReceipt") is not False or pre.get("provesEmrReadiness") is not False \
            or post.get("status") != "NOT_OBSERVED" or post.get("requiredBeforeWorkload") is not True \
            or post.get("checksConsistencyNotAuthorship") is not True:
        errs.append("the pre-create pin gate must never need a host receipt, and the post-node pre-workload host gate "
                    "must stay separate and NOT_OBSERVED")
    enc = jl.get("encryption") or {}
    if enc.get("bucketDefault") != "SSE-S3" or enc.get("sseKmsSupported") is not False \
            or enc.get("bucketDefaultProvesExistingObjectEncryption") is not False or "NB2" not in str(enc.get("nb2")):
        errs.append("j11Localization.encryption must state SSE-S3 only, SSE-KMS unsupported, no proof from the bucket "
                    "default, and NB2 still conditional")
    limits = " ".join(str(x) for x in as_list(jl.get("retainedLimits")))
    for needle in ("N2-N6", "NB1-NB4", "G1-G12", "NB4 clarification", "No staged PRODUCER inventory"):
        if needle not in limits:
            errs.append("j11Localization.retainedLimits must keep %r" % needle)
    external = as_list(loc.get("external_gates_pending"))
    for gate in as_list(jl.get("openGates")):
        if gate not in external:
            errs.append("j11Localization.openGates entry %s is not in local.external_gates_pending" % gate)
    for gate in CLOSED_EXTERNAL_GATES:
        if gate in external:
            errs.append("%s is closed (P6 raw TSV supplied, P13 freeze-5 accepted); drop the pending gate" % gate)
    for label, doc in (("config.j11Localization", jl), ("example j11Localization", ex_jl)):
        for path, val in observed_slots(doc, label):
            if val is not None:
                errs.append("%s must stay null; no host receipt or node ID is invented" % path)
    preview = model.get("preview") or {}
    if render_j11(jl, v, preview) != ex_jl:
        errs.append("example config.j11Localization must equal the rendered output for the preview inputs")
    for tok in ("${try(var.j11_localization.artifact.sha256, null)}",
                "${try(var.j11_localization.inventory.sha256, null)}"):
        if render_j11(tok, v, {"j11_localization": None}) is not None:
            errs.append("render_j11 must render %s to null for a null J11 preview" % tok)
    ra =(cfg.get("io") or {}).get("runtimeAccess") or {}
    if "receiptsPrefix" in as_list(ra.get("noRuntimeWrite")) \
            or "j11LocalizationHostReceiptKeyPattern" not in as_list(ra.get("createOnlyConditionalAndReadBack")) \
            or "j11BootstrapArtifactKey" not in as_list(ra.get("readOnly")):
        errs.append("io.runtimeAccess must state the narrow J11 host-receipt write exception and the read-only J11 "
                    "artifact key instead of a global no-write on receipts")
    cd = cfg.get("costDelta") or {}
    if cd.get("j11UsageIsActualSpendOrAvailableCredit") is not False or cd.get("newPaidServiceOrCapacityForJ11") is not False \
            or "OWNER-REPORTED" not in str(cd.get("accountAndBudget")) or cd.get("budgetOrCreditClaim") != "NONE":
        errs.append("costDelta must keep J11 usage inside the estimate, claim no spend or credit, and mark billing as "
                    "owner-reported")
    for rel in ("README.md", "DOCS-REFERENCES.md"):
        for needle in DOC_NEEDLES:
            if needle not in texts.get(rel, ""):
                errs.append("%s must mention %s" % (rel, needle))
    errs.extend(j11_scenarios(v))
    return errs


# Ohio shape arithmetic (successor candidate). The YARN figures are read from local.yarn_site, which is
# rendered into the cluster configuration; whether EMR honors each property on a real cluster is UNVERIFIED.
# The vCPU quota is the owner-observed us-east-2 Standard On-Demand figure; account evidence is unverified.
SHAPE_VCPU_QUOTA = 16
SHAPE_NODE_TYPE = "m5.xlarge"
SHAPE_NODE_VCPU = 4
SHAPE_CONSERVATIVE_AM_MIB = 3072


def _spark_mib(text):
    m = re.fullmatch(r"([0-9]+)([mg])", str(text))
    if not m:
        raise ValueError("unrecognized Spark memory %r" % (text,))
    return int(m.group(1)) * (1024 if m.group(2) == "g" else 1)


def _yarn_int(yarn, key):
    value = yarn.get(key)
    if not isinstance(value, str) or not value.isdigit() or int(value) < 1:
        raise ValueError("%s must be a positive integer string" % key)
    return int(value)


def _round_up(mem, step):
    return -(-mem // step) * step


def shape_placement(spark, yarn, core_nodes, am_override_mib=None):
    """First-fit placement of the cluster-mode driver/AM, then every executor, on core NodeManagers.

    Container sizes are heap plus declared overhead, raised to the scheduler minimum and rounded up to
    the scheduler increment. A container above the scheduler maximum is refused.
    Returns (placed, detail).
    """
    node_mem = _yarn_int(yarn, "yarn.nodemanager.resource.memory-mb")
    node_vcores = _yarn_int(yarn, "yarn.nodemanager.resource.cpu-vcores")
    minimum = _yarn_int(yarn, "yarn.scheduler.minimum-allocation-mb")
    step = _yarn_int(yarn, "yarn.scheduler.increment-allocation-mb")
    maximum = _yarn_int(yarn, "yarn.scheduler.maximum-allocation-mb")
    if maximum > node_mem:
        return False, "scheduler maximum %d MiB exceeds the worker memory %d MiB" % (maximum, node_mem)
    raw_am = _spark_mib(spark["spark.driver.memory"]) + _spark_mib(spark["spark.driver.memoryOverhead"])
    if am_override_mib is not None:
        raw_am = max(raw_am, am_override_mib)
    raw_ex = _spark_mib(spark["spark.executor.memory"]) + _spark_mib(spark["spark.executor.memoryOverhead"])
    am = _round_up(max(raw_am, minimum), step)
    ex = _round_up(max(raw_ex, minimum), step)
    am_cores = int(spark["spark.driver.cores"])
    ex_cores = int(spark["spark.executor.cores"])
    free = [[node_mem, node_vcores] for _ in range(core_nodes)]
    want = [("driver/AM", am, am_cores)] + [("executor", ex, ex_cores)] * int(spark["spark.executor.instances"])
    for label, mem, cores in want:
        if mem > maximum:
            return False, "%s container %d MiB exceeds the scheduler maximum %d MiB" % (label, mem, maximum)
        for node in free:
            if node[0] >= mem and node[1] >= cores:
                node[0] -= mem
                node[1] -= cores
                break
        else:
            return False, "%s (%d MiB, %d vcores) does not fit; free per node %s" % (label, mem, cores, free)
    return True, "placed (AM %d MiB, executor %d MiB); free per node (MiB, vcores) %s" % (am, ex, free)


def check_shape(v, model):
    errs = []
    c = v.res("aws_emr_cluster", "b2")
    total_vcpu = 0
    core_nodes = 0
    for group in ("master_instance_group", "core_instance_group"):
        g = blk(c.get(group)) or {}
        if g.get("instance_type") != SHAPE_NODE_TYPE:
            errs.append("%s must be %s for the Ohio shape" % (group, SHAPE_NODE_TYPE))
            continue
        count = g.get("instance_count")
        if type(count) is not int or count < 1:
            errs.append("%s instance_count must be a positive integer" % group)
            continue
        total_vcpu += count * SHAPE_NODE_VCPU
        if group == "core_instance_group":
            core_nodes = count
    if total_vcpu > SHAPE_VCPU_QUOTA:
        errs.append("total %d vCPU exceeds the observed Standard On-Demand quota %d" % (total_vcpu, SHAPE_VCPU_QUOTA))
    if total_vcpu != 12:
        errs.append("the Ohio shape must be 12 vCPU (1 primary + 2 core %s), found %d" % (SHAPE_NODE_TYPE, total_vcpu))
    confs = [x for x in (v.locals.get("emr_configurations") or []) if isinstance(x, dict)]
    if not any(x.get("Classification") == "yarn-site" and x.get("Properties") == "${local.yarn_site}" for x in confs):
        errs.append("the cluster configuration must render the yarn-site classification from local.yarn_site")
    spark, yarn = v.locals.get("spark_defaults") or {}, v.locals.get("yarn_site") or {}
    for label, am_override in (("declared", None), ("conservative %d MiB AM" % SHAPE_CONSERVATIVE_AM_MIB,
                                                       SHAPE_CONSERVATIVE_AM_MIB)):
        try:
            placed, detail = shape_placement(spark, yarn, core_nodes, am_override)
        except (KeyError, ValueError) as exc:
            errs.append("shape inputs not usable (%s): %s" % (label, exc))
        else:
            if not placed:
                errs.append("Spark containers cannot be placed on the core nodes (%s): %s" % (label, detail))
    return errs


def check_intent_receipt(v, model):
    """F1 (whole-second UTC t0_utc) and F9 (create-only watchdog receipts for this attempt)."""
    errs = []
    decl = v.variables.get("attempt_intent") or {}
    conds = [x.get("condition", "") for x in as_list(decl.get("validation")) if isinstance(x, dict)]
    pattern = '^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z$'
    if not any(pattern in c.replace('\\"', '"') and "var.attempt_intent.t0_utc" in c and "||" not in c
               and "&& can(regex(" in c.replace('\\"', '"') for c in conds):
        errs.append("attempt_intent validation must require t0_utc as whole-second UTC YYYY-MM-DDTHH:MM:SSZ")
    doc = v.locals.get("policy_watchdog_lambda_attempt") or {}
    puts = [st for st in statements(doc) if st.get("Effect") == "Allow"
            and "s3:PutObject" in as_list(st.get("Action"))]
    want_res = "${local.bucket_arn}/runs/${var.attempt_id}/receipts/watchdog/*"
    if len(puts) != 1:
        errs.append("the watchdog attempt policy must have exactly one Allow s3:PutObject statement")
    for st in puts:
        if as_list(st.get("Resource")) != [want_res]:
            errs.append("watchdog PutObject must be limited to %s" % want_res)
        cond = st.get("Condition") or {}
        if (cond.get("Null") or {}).get("s3:if-none-match") != "false" \
                or (cond.get("StringEquals") or {}).get("s3:if-none-match") != "*":
            errs.append("watchdog PutObject must require s3:if-none-match present and equal to *")
        if set(cond) != {"Null", "StringEquals"}:
            errs.append("watchdog PutObject condition must be exactly Null and StringEquals on s3:if-none-match")
    return errs


REQUIRED_TEARDOWN = [
    "aws_emr_cluster.b2", "aws_nat_gateway.egress", "aws_eip.egress",
    "aws_route.private_default_via_nat", "aws_route.egress_default_via_igw", "aws_route_table.egress",
    "aws_route_table_association.egress", "aws_subnet.egress", "aws_internet_gateway.egress",
    "aws_scheduler_schedule.attempt",
]
EXPECTED_EBS_ROOT_CONTRACT = {
    "sizeGiB": 32,
    "intendedButNotDeclared": {"type": "gp3", "iops": 3000, "throughputMiBps": 125},
    "declaredInTerraform": "SIZE_ONLY",
    "observedType": None,
    "pricingBasis": "ROOT_TYPE_UNOBSERVED_PRICE_AT_THE_HIGHER_PLAUSIBLE_DEFAULT_UNTIL_OBSERVED",
}


def check_contract_binding(v, model):
    """Capacity gate, teardown coverage, root-volume fields and the YARN and root schema bindings."""
    errs = []
    gates = as_list(v.locals.get("external_gates_pending"))
    ex_gates = as_list(((model.get("example") or {}).get("readiness") or {}).get("externalGatesPending"))
    for name, found in (("local.external_gates_pending", gates), ("example readiness.externalGatesPending", ex_gates)):
        if "M5_XLARGE_EMR_7_14_0_CAPACITY_IN_SELECTED_US_EAST_2_AZ" not in found:
            errs.append("%s must name the m5.xlarge us-east-2 capacity gate" % name)
        if any(str(g).startswith("C4_") for g in found):
            errs.append("%s still names a c4 capacity gate" % name)
    cleanup = [str(a).split(" ")[0] for a in as_list(v.locals.get("cleanup_allowlist"))]
    retained = [str(a).split(" ")[0] for a in as_list(v.locals.get("retained_resources"))
                + as_list(v.locals.get("retained_support_resources"))]
    for addr in REQUIRED_TEARDOWN:
        if addr not in cleanup:
            errs.append("%s must be on the per-attempt teardown list" % addr)
        if addr in retained:
            errs.append("%s must not be on a retained list" % addr)
    for addr in as_list(v.locals.get("retained_support_resources")):
        match = ADDR_RE.match(str(addr))
        if not match or (match.group(1), match.group(2)) not in v.resources:
            errs.append("retained support entry %r names no declared resource" % addr)
    out = (v.outputs.get("b2_infra_contract") or {}).get("value") or {}
    out_ebs = ((out.get("config") or {}).get("ebs") or {})
    ex_ebs = (((model.get("example") or {}).get("config") or {}).get("ebs") or {})
    for label, ebs in (("output", out_ebs), ("example", ex_ebs)):
        if ebs.get("root") != EXPECTED_EBS_ROOT_CONTRACT:
            errs.append("%s ebs.root must equal the reviewed size-only root declaration" % label)
    props = (((model.get("schema") or {}).get("properties") or {}).get("config") or {}).get("properties") or {}
    sroot = ((props.get("ebs") or {}).get("properties") or {}).get("root") or {}
    sprops = sroot.get("properties") or {}
    if sorted(sroot.get("required") or []) != sorted(EXPECTED_EBS_ROOT_CONTRACT) \
            or (sprops.get("sizeGiB") or {}).get("const") != 32 \
            or (sprops.get("declaredInTerraform") or {}).get("const") != "SIZE_ONLY" \
            or (sprops.get("observedType") or {}).get("type") != "null" \
            or (sprops.get("pricingBasis") or {}).get("const") != EXPECTED_EBS_ROOT_CONTRACT["pricingBasis"]:
        errs.append("schema config.ebs.root must pin size, SIZE_ONLY, a null observed type and the pricing basis")
    syarn = props.get("yarn") or {}
    if sorted(syarn.get("required") or []) != sorted(EXPECTED_YARN) \
            or {k: (x or {}).get("const") for k, x in (syarn.get("properties") or {}).items()} != EXPECTED_YARN:
        errs.append("schema config.yarn must require and pin every reviewed YARN property")
    return errs


CHECKS = [
    ("root_settings", check_root_settings),
    ("files", check_files),
    ("references", check_references),
    ("toggles", check_toggles),
    ("forbidden_types", check_forbidden_types),
    ("network", check_network),
    ("storage", check_storage),
    ("iam", check_iam),
    ("cluster", check_cluster),
    ("shape", check_shape),
    ("intent_receipt", check_intent_receipt),
    ("contract_binding", check_contract_binding),
    ("watchdog", check_watchdog),
    ("readiness", check_readiness),
    ("contract", check_contract),
    ("preview", check_preview),
    ("secrets", check_secrets),
    ("evidence", check_evidence),
    ("j11", check_j11),
]

INTERNAL = "INTERNAL ERROR"


def run_checks(model):
    try:
        view = View(model)
    except Exception as exc:  # noqa: BLE001 - report, never mask
        return {name: ["%s building view: %s: %s" % (INTERNAL, type(exc).__name__, exc)] for name, _ in CHECKS}
    results = {}
    for name, fn in CHECKS:
        try:
            results[name] = list(fn(view, model))
        except Exception as exc:  # noqa: BLE001 - report, never mask
            results[name] = ["%s: %s: %s" % (INTERNAL, type(exc).__name__, exc)]
    return results


# ---------------------------------------------------------------- mutations

MUTATIONS = []


def mutation(mid, check, description):
    def register(fn):
        MUTATIONS.append((mid, check, description, fn))
        return fn
    return register


def R(model, rtype, rname):
    for fname in sorted(model["tf"]):
        block = model["tf"][fname].get("resource", {})
        if rtype in block and rname in block[rtype]:
            return block[rtype][rname]
    raise KeyError("%s.%s" % (rtype, rname))


def add_resource(model, fname, rtype, rname, body):
    model["tf"][fname].setdefault("resource", {}).setdefault(rtype, {})[rname] = body


def L(model):
    return model["tf"]["locals.tf.json"]["locals"]


def V(model):
    return model["tf"]["variables.tf.json"]["variable"]


def O(model):
    return model["tf"]["outputs.tf.json"]["output"]


def T(model):
    return model["tf"]["versions.tf.json"]["terraform"]


def S(doc, sid):
    for st in doc["Statement"]:
        if st.get("Sid") == sid:
            return st
    raise KeyError(sid)


def contract_out(model):
    return O(model)["b2_infra_contract"]["value"]


@mutation("M01", "network", "public SSH ingress from 0.0.0.0/0")
def _m01(m):
    add_resource(m, "network.tf.json", "aws_vpc_security_group_ingress_rule", "ssh_world", {
        "count": "${local.foundation_count}", "security_group_id": "${aws_security_group.primary[0].id}",
        "cidr_ipv4": "0.0.0.0/0", "ip_protocol": "tcp", "from_port": 22, "to_port": 22})


@mutation("M02", "network", "inline security group ingress")
def _m02(m):
    R(m, "aws_security_group", "primary")["ingress"] = [
        {"from_port": 0, "to_port": 0, "protocol": "-1", "cidr_blocks": ["0.0.0.0/0"]}]


@mutation("M03", "network", "all-protocol egress to the internet")
def _m03(m):
    rule = R(m, "aws_vpc_security_group_egress_rule", "primary_https")
    rule["ip_protocol"] = "-1"
    rule.pop("from_port")
    rule.pop("to_port")


@mutation("M04", "network", "private subnet maps public IPs")
def _m04(m):
    R(m, "aws_subnet", "private_a")["map_public_ip_on_launch"] = True


@mutation("M05", "network", "paid interface endpoint")
def _m05(m):
    R(m, "aws_vpc_endpoint", "s3")["vpc_endpoint_type"] = "Interface"


@mutation("M06", "forbidden_types", "new KMS key")
def _m06(m):
    add_resource(m, "storage.tf.json", "aws_kms_key", "b2", {"count": "${local.foundation_count}"})


@mutation("M07", "storage", "bucket force_destroy = true")
def _m07(m):
    R(m, "aws_s3_bucket", "b2")["force_destroy"] = True


@mutation("M08", "storage", "bucket prevent_destroy removed")
def _m08(m):
    R(m, "aws_s3_bucket", "b2")["lifecycle"].pop("prevent_destroy")


@mutation("M09", "storage", "public access block relaxed")
def _m09(m):
    R(m, "aws_s3_bucket_public_access_block", "b2")["restrict_public_buckets"] = False


@mutation("M10", "storage", "versioning suspended")
def _m10(m):
    R(m, "aws_s3_bucket_versioning", "b2")["versioning_configuration"]["status"] = "Suspended"


@mutation("M11", "storage", "encryption switched to KMS")
def _m11(m):
    rule = R(m, "aws_s3_bucket_server_side_encryption_configuration", "b2")["rule"]
    rule["apply_server_side_encryption_by_default"] = {"sse_algorithm": "aws:kms", "kms_master_key_id": "alias/x"}


@mutation("M12", "storage", "HTTPS-only statement removed")
def _m12(m):
    doc = L(m)["policy_bucket_b2"]
    doc["Statement"] = [s for s in doc["Statement"] if s.get("Sid") != "DenyInsecureTransport"]


@mutation("M13", "forbidden_types", "seven-day expiration lifecycle")
def _m13(m):
    add_resource(m, "storage.tf.json", "aws_s3_bucket_lifecycle_configuration", "b2", {
        "count": "${local.foundation_count}", "bucket": "${aws_s3_bucket.b2[0].id}",
        "rule": {"id": "expire", "status": "Enabled", "expiration": {"days": 7}}})


@mutation("M14", "iam", "S3 Vectors privilege for cluster nodes")
def _m14(m):
    st = S(L(m)["policy_emr_ec2_attempt_s3"], "ReadOnlyPinnedArtifactsAndAttemptInputs")
    st["Action"] = st["Action"] + ["s3vectors:PutVectors"]


@mutation("M15", "iam", "watchdog gains RunJobFlow")
def _m15(m):
    L(m)["policy_watchdog_lambda_base"]["Statement"].append(
        {"Sid": "Bad", "Effect": "Allow", "Action": "elasticmapreduce:RunJobFlow", "Resource": "*"})


@mutation("M16", "iam", "watchdog gains PassRole")
def _m16(m):
    L(m)["policy_watchdog_lambda_attempt"]["Statement"].append(
        {"Sid": "Bad", "Effect": "Allow", "Action": "iam:PassRole", "Resource": "${local.role_arns.emr_ec2}"})


@mutation("M17", "iam", "watchdog gains EC2 terminate")
def _m17(m):
    L(m)["policy_watchdog_lambda_base"]["Statement"].append(
        {"Sid": "Bad", "Effect": "Allow", "Action": "ec2:TerminateInstances", "Resource": "*"})


@mutation("M18", "iam", "TerminateJobFlows without tag conditions")
def _m18(m):
    S(L(m)["policy_watchdog_lambda_attempt"], "TerminateOnlyThisAttemptsTaggedCluster").pop("Condition")


@mutation("M19", "iam", "s3:* on every resource")
def _m19(m):
    L(m)["policy_emr_ec2_attempt_s3"]["Statement"].append(
        {"Sid": "Bad", "Effect": "Allow", "Action": "s3:*", "Resource": "*"})


@mutation("M20", "iam", "EMR service trust without confused-deputy conditions")
def _m20(m):
    L(m)["trust_emr_service"]["Statement"][0].pop("Condition")


@mutation("M21", "iam", "operator policy no longer denies RunJobFlow")
def _m21(m):
    doc = L(m)["policy_operator_proposed"]
    doc["Statement"] = [s for s in doc["Statement"] if s.get("Sid") != "DenyClusterCreationOutsideTerraform"]


@mutation("M22", "iam", "PassRole on every role")
def _m22(m):
    S(L(m)["policy_emr_service_passrole"], "PassOnlyB2InstanceRoleToEc2")["Resource"] = "*"


@mutation("M23", "iam", "watchdog assumes a vector-root role")
def _m23(m):
    L(m)["policy_watchdog_lambda_base"]["Statement"].append({
        "Sid": "Bad", "Effect": "Allow", "Action": "sts:AssumeRole",
        "Resource": "arn:aws:iam::${var.account_id}:role/scholarchain-vector-loader"})


@mutation("M24", "toggles", "cluster toggle defaults on")
def _m24(m):
    V(m)["enable_cluster"]["default"] = True


@mutation("M25", "toggles", "cluster count unconditional")
def _m25(m):
    R(m, "aws_emr_cluster", "b2")["count"] = 1


@mutation("M26", "cluster", "readiness precondition removed from the cluster")
def _m26(m):
    lc = R(m, "aws_emr_cluster", "b2")["lifecycle"]
    lc["precondition"] = [p for p in lc["precondition"] if p["condition"] != "${length(local.readiness_blockers) == 0}"]


@mutation("M27", "cluster", "three core nodes")
def _m27(m):
    R(m, "aws_emr_cluster", "b2")["core_instance_group"]["instance_count"] = 3


@mutation("M28", "cluster", "Spot bid on core")
def _m28(m):
    R(m, "aws_emr_cluster", "b2")["core_instance_group"]["bid_price"] = "0.10"


@mutation("M29", "cluster", "placeholder JAR step")
def _m29(m):
    R(m, "aws_emr_cluster", "b2")["step"] = [{"name": "placeholder", "action_on_failure": "CONTINUE",
                                               "hadoop_jar_step": {"jar": "command-runner.jar", "args": []}}]


@mutation("M30", "cluster", "termination protection on")
def _m30(m):
    R(m, "aws_emr_cluster", "b2")["termination_protection"] = True


@mutation("M31", "cluster", "external steps no longer ignored")
def _m31(m):
    R(m, "aws_emr_cluster", "b2")["lifecycle"]["ignore_changes"] = []


@mutation("M32", "cluster", "different release label")
def _m32(m):
    L(m)["release_label"] = "emr-7.13.0"


@mutation("M33", "cluster", "larger data volume")
def _m33(m):
    R(m, "aws_emr_cluster", "b2")["core_instance_group"]["ebs_config"]["size"] = 128


@mutation("M34", "cluster", "dynamic allocation on")
def _m34(m):
    L(m)["spark_defaults"]["spark.dynamicAllocation.enabled"] = "true"


@mutation("M35", "network", "SSH key pair on the cluster")
def _m35(m):
    R(m, "aws_emr_cluster", "b2")["ec2_attributes"]["key_name"] = "b2-debug"


@mutation("M36", "watchdog", "watchdog inside a VPC")
def _m36(m):
    R(m, "aws_lambda_function", "watchdog")["vpc_config"] = {
        "subnet_ids": ["${aws_subnet.private_a[0].id}"], "security_group_ids": ["${aws_security_group.core[0].id}"]}


@mutation("M37", "watchdog", "watchdog memory 1024")
def _m37(m):
    R(m, "aws_lambda_function", "watchdog")["memory_size"] = 1024


@mutation("M38", "watchdog", "placeholder local package")
def _m38(m):
    fn = R(m, "aws_lambda_function", "watchdog")
    for key in ("s3_bucket", "s3_key", "s3_object_version"):
        fn.pop(key)
    fn["filename"] = "watchdog-placeholder.zip"


@mutation("M39", "watchdog", "schedule end date")
def _m39(m):
    R(m, "aws_scheduler_schedule", "attempt")["end_date"] = "2026-12-01T00:00:00Z"


@mutation("M40", "watchdog", "flexible window enabled")
def _m40(m):
    R(m, "aws_scheduler_schedule", "attempt")["flexible_time_window"] = {"mode": "FLEXIBLE", "maximum_window_in_minutes": 15}


@mutation("M41", "watchdog", "event drops the intent SHA-256")
def _m41(m):
    L(m)["watchdog_event"]["intent"].pop("sha256")


@mutation("M42", "watchdog", "schedule retry policy removed")
def _m42(m):
    R(m, "aws_scheduler_schedule", "attempt")["target"].pop("retry_policy")


@mutation("M43", "watchdog", "unbounded watchdog concurrency")
def _m43(m):
    R(m, "aws_lambda_function", "watchdog").pop("reserved_concurrent_executions")


@mutation("M44", "readiness", "acknowledgement mismatch replaced by a constant")
def _m44(m):
    L(m)["readiness_checks"]["ATTEMPT_ACKNOWLEDGEMENT_BINDING_MISMATCH"] = "${false}"


@mutation("M45", "readiness", "acknowledgement-missing blocker removed")
def _m45(m):
    L(m)["readiness_checks"].pop("ATTEMPT_ACKNOWLEDGEMENT_MISSING")


@mutation("M46", "readiness", "acknowledgement reduced to a boolean flag")
def _m46(m):
    V(m)["attempt_acknowledgement"]["type"] = "bool"


@mutation("M47", "readiness", "intent mismatch fails open")
def _m47(m):
    checks = L(m)["readiness_checks"]
    checks["ATTEMPT_INTENT_BINDING_MISMATCH"] = checks["ATTEMPT_INTENT_BINDING_MISMATCH"].replace(", true)}", ", false)}")


@mutation("M48", "root_settings", "remote state read from the vector root")
def _m48(m):
    m["tf"]["versions.tf.json"]["data"] = {"terraform_remote_state": {"vector": {
        "backend": "s3", "config": {"key": "infra/terraform/terraform.tfstate"}}}}


@mutation("M49", "root_settings", "backend no longer partial")
def _m49(m):
    T(m)["backend"]["s3"].update({"bucket": "some-state-bucket", "key": "b2.tfstate"})


@mutation("M50", "root_settings", "local backend")
def _m50(m):
    T(m)["backend"] = {"local": {"path": "terraform.tfstate"}}


@mutation("M51", "root_settings", "provider version range")
def _m51(m):
    T(m)["required_providers"]["aws"]["version"] = "~> 6.0"


@mutation("M52", "root_settings", "shared module from the vector root")
def _m52(m):
    m["tf"]["versions.tf.json"]["module"] = {"vector": {"source": "../terraform"}}


@mutation("M53", "contract", "observed cluster ID filled from state")
def _m53(m):
    contract_out(m)["observed"]["clusterId"] = "${one(aws_emr_cluster.b2[*].id)}"


@mutation("M54", "contract", "kmsKeyRef set")
def _m54(m):
    contract_out(m)["config"]["kmsKeyRef"] = "alias/aws/s3"


@mutation("M55", "contract", "deployment claimed")
def _m55(m):
    contract_out(m)["readiness"]["deploymentClaim"] = "DEPLOYED"


@mutation("M56", "contract", "p13_targets output added")
def _m56(m):
    O(m)["p13_targets"] = {"value": {}}


@mutation("M57", "contract", "example claims readiness without pins")
def _m57(m):
    m["example"]["readiness"]["declarationReadiness"] = "DECLARATION_READY"
    m["example"]["readiness"]["blockers"] = []


@mutation("M58", "contract", "example invents an observed cluster ID")
def _m58(m):
    m["example"]["observed"]["clusterId"] = "j-EXAMPLE"


@mutation("M59", "preview", "preview enables the cluster")
def _m59(m):
    m["preview"]["enable_cluster"] = True


@mutation("M60", "secrets", "access key ID in a preview file")
def _m60(m):
    m["texts"]["examples/LOCAL_PREVIEW.tfvars.json"] += "AKIA" + "ABCDEFGHIJKLMNOP"


@mutation("M61", "references", "security group depends on its own rule")
def _m61(m):
    R(m, "aws_security_group", "primary")["tags"]["Loop"] = "${aws_vpc_security_group_ingress_rule.primary_from_core[0].id}"


@mutation("M62", "references", "undefined subnet reference")
def _m62(m):
    R(m, "aws_emr_cluster", "b2")["ec2_attributes"]["subnet_id"] = "${aws_subnet.private_c[0].id}"


@mutation("M63", "network", "NAT subnet in the other AZ")
def _m63(m):
    R(m, "aws_subnet", "egress")["availability_zone"] = "${var.availability_zone_b}"


@mutation("M64", "watchdog", "invented default watchdog package")
def _m64(m):
    V(m)["watchdog_artifact"]["default"] = {
        "s3_bucket": "x", "s3_key": "artifacts/x.zip", "s3_object_version": "v", "code_sha256": "A" * 43 + "=",
        "runtime": "python3.12", "handler": "h.h"}


@mutation("M65", "storage", "bucket policy grants public read")
def _m65(m):
    L(m)["policy_bucket_b2"]["Statement"].append({
        "Sid": "Bad", "Effect": "Allow", "Principal": "*", "Action": "s3:GetObject", "Resource": "${local.bucket_arn}/*"})


@mutation("M66", "files", "dependency lock file created")
def _m66(m):
    m["listing"].append(".terraform.lock.hcl")


@mutation("M67", "files", "native HCL file added")
def _m67(m):
    m["listing"].append("extra.tf")


@mutation("M68", "network", "all-protocol ingress to the service access group")
def _m68(m):
    add_resource(m, "network.tf.json", "aws_vpc_security_group_ingress_rule", "service_access_all", {
        "count": "${local.foundation_count}", "security_group_id": "${aws_security_group.service_access[0].id}",
        "referenced_security_group_id": "${aws_security_group.core[0].id}", "ip_protocol": "-1"})


@mutation("M69", "watchdog", "missing invocations no longer alarm")
def _m69(m):
    R(m, "aws_cloudwatch_metric_alarm", "watchdog_missing_invocations")["treat_missing_data"] = "notBreaching"


@mutation("M70", "iam", "cluster nodes may delete retained outputs")
def _m70(m):
    S(L(m)["policy_emr_ec2_attempt_s3"], "MutateThisAttemptWorkingAndCheckpointsOnly")["Resource"].append(
        "${local.bucket_arn}/runs/${var.attempt_id}/outputs/*")


@mutation("M71", "contract", "contract constructs a role ARN")
def _m71(m):
    contract_out(m)["config"]["serviceRoleArn"] = "arn:aws:iam::${var.account_id}:role/scholarchain-b2-emr-service"


@mutation("M72", "watchdog", "schedule targets the unpublished function")
def _m72(m):
    R(m, "aws_scheduler_schedule", "attempt")["target"]["arn"] = "${aws_lambda_function.watchdog[0].arn}"


@mutation("M73", "cluster", "different primary instance type")
def _m73(m):
    R(m, "aws_emr_cluster", "b2")["master_instance_group"]["instance_type"] = "c4.2xlarge"


@mutation("M74", "iam", "EMR service role trusts any AWS principal")
def _m74(m):
    L(m)["trust_emr_service"]["Statement"][0]["Principal"] = {"AWS": "*"}


@mutation("M75", "readiness", "example blockers drift from the preview inputs")
def _m75(m):
    m["example"]["readiness"]["blockers"] = m["example"]["readiness"]["blockers"][1:]


# ---- HCL-02 repairs: F1 network egress, F2 cluster ordering, F3 working versus retained, F4 notification.

def _rules(m, kind):
    return m["tf"]["network.tf.json"]["resource"]["aws_vpc_security_group_%s_rule" % kind]


def _cluster_deps(m):
    return R(m, "aws_emr_cluster", "b2")["depends_on"]


@mutation("M76", "network", "F1 primary-to-service-access tcp/9443 egress removed")
def _m76(m):
    _rules(m, "egress").pop("primary_to_service_access_9443")
    _cluster_deps(m).remove("aws_vpc_security_group_egress_rule.primary_to_service_access_9443")


@mutation("M77", "network", "F1 egress widened to a public CIDR")
def _m77(m):
    rule = _rules(m, "egress")["primary_to_service_access_9443"]
    rule.pop("referenced_security_group_id")
    rule["cidr_ipv4"] = "0.0.0.0/0"


@mutation("M78", "cluster", "F2 cluster no longer waits for the 9443 egress rule")
def _m78(m):
    _cluster_deps(m).remove("aws_vpc_security_group_egress_rule.primary_to_service_access_9443")


@mutation("M79", "cluster", "F2 cluster no longer waits for core ingress from primary")
def _m79(m):
    _cluster_deps(m).remove("aws_vpc_security_group_ingress_rule.core_from_primary")


@mutation("M80", "storage", "F3 retained delete deny reverts to runs/*/ wildcards that also match working keys")
def _m80(m):
    S(L(m)["policy_bucket_b2"], "DenyRetainedEvidenceDeleteByB2Roles")["Resource"] = [
        "${local.bucket_arn}/artifacts/*"] + ["${local.bucket_arn}/runs/*/%s/*" % p for p in (
            "inputs", "outputs", "spark-events", "emr-logs", "control", "receipts")]


@mutation("M81", "storage", "F3 catch-all delete deny removed (other attempts' evidence unprotected)")
def _m81(m):
    doc = L(m)["policy_bucket_b2"]
    doc["Statement"] = [s for s in doc["Statement"] if s.get("Sid") != "DenyEveryOtherDeleteByB2Roles"]


@mutation("M82", "iam", "F3 cluster nodes regain write on retained outputs")
def _m82(m):
    S(L(m)["policy_emr_ec2_attempt_s3"], "AppendThisAttemptEmrLogsNoDelete")["Resource"] = [
        "${local.bucket_arn}/runs/${var.attempt_id}/emr-logs/*", "${local.bucket_arn}/runs/${var.attempt_id}/outputs/*"]


@mutation("M83", "iam", "F3 cluster nodes lose delete on the working prefix (event-log rename fails)")
def _m83(m):
    st = S(L(m)["policy_emr_ec2_attempt_s3"], "MutateThisAttemptWorkingAndCheckpointsOnly")
    st["Action"] = [a for a in st["Action"] if a != "s3:DeleteObject"]


@mutation("M84", "iam", "F3 cluster nodes gain DeleteObjectVersion on the working prefix")
def _m84(m):
    st = S(L(m)["policy_emr_ec2_attempt_s3"], "MutateThisAttemptWorkingAndCheckpointsOnly")
    st["Action"] = st["Action"] + ["s3:DeleteObjectVersion"]


@mutation("M85", "cluster", "F3 event log written to the retained spark-events prefix")
def _m85(m):
    L(m)["spark_defaults"]["spark.eventLog.dir"] = "s3a://${var.bucket_name}/runs/${var.attempt_id}/spark-events/"


@mutation("M86", "cluster", "F3 rolling event logs enabled")
def _m86(m):
    L(m)["spark_defaults"]["spark.eventLog.rolling.enabled"] = "true"


@mutation("M87", "cluster", "F3 committer switched to the generic file committer")
def _m87(m):
    L(m)["s3a_committer_core_site"]["fs.s3a.committer.name"] = "file"


@mutation("M88", "iam", "F3 proposed collector may delete")
def _m88(m):
    st = S(L(m)["policy_collector_proposed"], "PublishCreateOnlyToThisAttemptRetainedDestinations")
    st["Action"] = ["s3:PutObject", "s3:DeleteObject"]


@mutation("M89", "iam", "F3 proposed collector publishes without the create-only condition")
def _m89(m):
    S(L(m)["policy_collector_proposed"], "PublishCreateOnlyToThisAttemptRetainedDestinations").pop("Condition")


@mutation("M90", "iam", "F3 proposed collector policy attached to the cluster role")
def _m90(m):
    add_resource(m, "iam.tf.json", "aws_iam_role_policy", "collector", {
        "count": "${local.cluster_count}", "name": "b2-collector", "role": "${aws_iam_role.emr_ec2[0].id}",
        "policy": "${jsonencode(local.policy_collector_proposed)}"})


@mutation("M91", "contract", "F3 collection receipts placed inside the retained outputs tree")
def _m91(m):
    L(m)["collection_receipts_prefix"] = "runs/${var.attempt_id}/outputs/_receipts/"


@mutation("M92", "readiness", "F4 recipient fingerprint dropped from the notification binding")
def _m92(m):
    checks = L(m)["readiness_checks"]
    checks["NOTIFICATION_CONFIRMATION_BINDING_MISMATCH"] = checks["NOTIFICATION_CONFIRMATION_BINDING_MISMATCH"].replace(
        " || try(nonsensitive(sha256(var.notification_email) != var.notification_confirmation.recipient_sha256), true)",
        "")


@mutation("M93", "readiness", "F4 notification binding replaced by a constant")
def _m93(m):
    L(m)["readiness_checks"]["NOTIFICATION_CONFIRMATION_BINDING_MISMATCH"] = "${false}"


@mutation("M94", "watchdog", "F4 arm accepts any non-null confirmation record")
def _m94(m):
    lc = R(m, "aws_scheduler_schedule", "attempt")["lifecycle"]
    lc["precondition"] = [p if "NOTIFICATION_" not in p["condition"] else
                          {"condition": "${var.notification_confirmation != null}", "error_message": "x"}
                          for p in lc["precondition"]]


@mutation("M95", "readiness", "F4 recipient-missing blocker removed")
def _m95(m):
    L(m)["readiness_checks"].pop("NOTIFICATION_RECIPIENT_MISSING")


@mutation("M96", "contract", "F4 contract exposes the recipient")
def _m96(m):
    contract_out(m)["config"]["notificationAcknowledgement"]["recipient"] = "${var.notification_email}"


@mutation("M97", "contract", "F3 P6 IO runtime gate dropped")
def _m97(m):
    L(m)["external_gates_pending"].remove("P6_IO_RUNTIME_VERIFICATION_PENDING")


@mutation("M98", "contract", "F3 output IO contract drifts from the schema-validated example")
def _m98(m):
    contract_out(m)["config"]["io"]["sparkEventLog"]["rollingEnabled"] = True


# ---- LOG-CONTRACT-01: bootstrap dependency blocker and the exported evidence contract.

def EC(m):
    return L(m)["evidence_contract"]


@mutation("M99", "readiness", "J11 localization blocker removed from readiness")
def _m99(m):
    L(m)["readiness_checks"].pop(J11_BLOCKER)


# M100 and M101 are redefined by BOOTSTRAP-02: their LOG-CONTRACT-01 meaning ("wired before the inputs exist")
# no longer applies now that the accepted inputs are wired.
@mutation("M100", "evidence", "J11 wiring reverted to the literal false")
def _m100(m):
    L(m)["j11_localization_wired"] = False


@mutation("M101", "j11", "bootstrap action switched to an unversioned S3 artifact path with free-form args")
def _m101(m):
    R(m, "aws_emr_cluster", "b2")["bootstrap_action"] = [
        {"name": "j11-localize", "path": "s3://${var.bucket_name}/artifacts/bootstrap.sh", "args": ["--proposed-flag"]}]


@mutation("M102", "evidence", "per-step receipt drops the actual submitted JAR SHA-256 (global expected SHA only)")
def _m102(m):
    fields = EC(m)["stepSubmission"]["receiptFields"]
    fields.remove("actualSubmittedJarSha256")


@mutation("M103", "evidence", "R4 step loses its explicit submitted AQE=false")
def _m103(m):
    EC(m)["submittedConfig"]["requiredExplicitSubmittedSettings"]["R4"] = {}


@mutation("M104", "evidence", "intended HCL config accepted as the submit receipt")
def _m104(m):
    EC(m)["configLayers"]["intendedIsSubmitReceipt"] = True


@mutation("M105", "evidence", "unavailable node clock offset recorded as zero")
def _m105(m):
    EC(m)["nodeClocks"]["unavailableValue"] = "ZERO"


@mutation("M106", "evidence", "missing checkpoint listing treated as verified-empty")
def _m106(m):
    EC(m)["checkpointInventory"]["missingListingMeans"] = "VERIFIED_EMPTY"


@mutation("M107", "evidence", "unproven log finalization no longer keeps publication INCOMPLETE")
def _m107(m):
    EC(m)["logDelivery"]["publicationIncompleteWhen"].remove("FINALIZATION_UNPROVEN")


@mutation("M108", "evidence", "watchdog deadline extended to wait for logs")
def _m108(m):
    EC(m)["logDelivery"]["watchdogPrecedence"]["extendDeadlineForLogs"] = True


@mutation("M109", "evidence", "successful event-log gate applied without an observed single-file nonrolling writer")
def _m109(m):
    EC(m)["successfulEventLogGate"]["appliesOnlyAfter"] = "ALWAYS"


@mutation("M110", "evidence", "two-worker proof accepts the configured executor count")
def _m110(m):
    EC(m)["twoWorkerEvidence"]["configuredExecutorCountSufficient"] = True


@mutation("M111", "evidence", "fabricated successful submit receipt in the preview example")
def _m111(m):
    m["example"]["config"]["collection"]["evidenceContract"]["stepSubmission"]["receipts"] = [
        {"stepId": "s-PREVIEW", "actualSubmittedJarSha256": SELECTED_JAR_SHA256}]


@mutation("M112", "contract", "per-step submit receipt gate dropped from externalGatesPending")
def _m112(m):
    L(m)["external_gates_pending"].remove("P13_PER_STEP_SUBMIT_JAR_CONFIG_AND_ARGV_RECEIPTS_PENDING")


# ---- BOOTSTRAP-02: bound J11 inputs, exact-version launcher, receipt-only IAM, immutable J11 scope.

def _swap(text, old, new):
    if old not in text:
        raise KeyError("mutation anchor not found: %r" % old[:60])
    return text.replace(old, new)


def _launcher(m, old, new):
    m["texts"][LAUNCHER_REL] = _swap(m["texts"][LAUNCHER_REL], old, new)


def J11L(m):
    return contract_out(m)["config"]["j11Localization"]


@mutation("M113", "readiness", "J11 binding check replaced by a constant")
def _m113(m):
    L(m)["readiness_checks"]["J11_LOCALIZATION_BINDING_MISMATCH"] = "${false}"


@mutation("M114", "readiness", "J11 binding check fails open")
def _m114(m):
    checks = L(m)["readiness_checks"]
    checks["J11_LOCALIZATION_BINDING_MISMATCH"] = _swap(checks["J11_LOCALIZATION_BINDING_MISMATCH"], ", true)}", ", false)}")


@mutation("M115", "readiness", "J11 binding no longer requires a PRODUCER inventory")
def _m115(m):
    checks = L(m)["readiness_checks"]
    checks["J11_LOCALIZATION_BINDING_MISMATCH"] = _swap(
        checks["J11_LOCALIZATION_BINDING_MISMATCH"], ' || var.j11_localization.inventory.inventory_class != "PRODUCER"', "")


@mutation("M116", "j11", "accepted artifact SHA-256 pin changed")
def _m116(m):
    L(m)["j11_accepted"]["artifactSha256"] = "00" * 32


@mutation("M117", "j11", "artifact key no longer content-addressed")
def _m117(m):
    L(m)["j11_artifact_key"] = "artifacts/j11-localization-bootstrap.sh"


@mutation("M118", "j11", "launcher SHA-256 argument taken from var.source_digest (digest domains merged)")
def _m118(m):
    L(m)["j11_launcher_args"][7] = "${var.source_digest}"


@mutation("M119", "j11", "artifact argv passes the header-reserved --work-dir")
def _m119(m):
    L(m)["j11_artifact_args"].extend(["--work-dir", "/var/tmp/j11-work"])


@mutation("M120", "j11", "artifact argv passes the remote subcommand itself")
def _m120(m):
    L(m)["j11_artifact_args"].insert(0, "remote")


@mutation("M121", "j11", "host receipts moved to receipts/collection/")
def _m121(m):
    L(m)["j11_receipts_prefix"] = "runs/${var.attempt_id}/receipts/collection/"


@mutation("M122", "iam", "node receipt PutObject no longer create-only")
def _m122(m):
    S(L(m)["policy_emr_ec2_attempt_s3"], "CreateOnlyJ11LocalizationHostReceipts").pop("Condition")


@mutation("M123", "iam", "node may delete J11 host receipts")
def _m123(m):
    S(L(m)["policy_emr_ec2_attempt_s3"], "CreateOnlyJ11LocalizationHostReceipts")["Action"] = [
        "s3:PutObject", "s3:DeleteObject"]


@mutation("M124", "iam", "node artifact read widened to every artifact")
def _m124(m):
    S(L(m)["policy_emr_ec2_attempt_s3"], "ReadOnlyAcceptedJ11BootstrapArtifactExactKey")["Resource"] = (
        "${local.bucket_arn}/artifacts/*")


@mutation("M125", "storage", "J11 delete and version-purge protection removed")
def _m125(m):
    doc = L(m)["policy_bucket_b2"]
    doc["Statement"] = [s for s in doc["Statement"] if s.get("Sid") != "DenyJ11ProtectedDeleteAndVersionPurgeForEveryone"]


@mutation("M126", "storage", "conditional-create enforcement extended to the mutable working prefix")
def _m126(m):
    S(L(m)["policy_bucket_b2"], "RequireIfNoneMatchForJ11ProtectedAndHostReceiptCreation")["Resource"].append(
        "${local.bucket_arn}/runs/${var.attempt_id}/working/*")


@mutation("M127", "storage", "host receipts no longer need If-None-Match")
def _m127(m):
    st = S(L(m)["policy_bucket_b2"], "RequireIfNoneMatchForJ11ProtectedAndHostReceiptCreation")
    st["Resource"] = [r for r in st["Resource"] if r != J11_RECEIPT_PREFIX_ARN]


@mutation("M128", "j11", "contract fabricates an observed host receipt")
def _m128(m):
    J11L(m)["receiptBinding"]["hostReceipts"] = [{"instanceId": "i-0123456789abcdef0", "result": "VALID"}]


@mutation("M129", "j11", "example invents observed node IDs")
def _m129(m):
    m["example"]["config"]["j11Localization"]["readinessGates"]["postNodePreWorkloadHostGate"]["observedNodes"] = [
        "i-0123456789abcdef0"]


@mutation("M130", "j11", "launcher skips the SHA-256 comparison")
def _m130(m):
    _launcher(m, "h.hexdigest() != sha256", "False")


@mutation("M131", "j11", "launcher uses a shell")
def _m131(m):
    m["texts"][LAUNCHER_REL] += "\nsubprocess.run('true', shell=True)\n"


@mutation("M132", "contract", "local bootstrap path gate dropped from externalGatesPending")
def _m132(m):
    L(m)["external_gates_pending"].remove("LOCAL_BOOTSTRAP_PATH_AND_INTERPRETER_UNVERIFIED")


@mutation("M133", "j11", "destination moved under /home")
def _m133(m):
    L(m)["j11_destination"] = "/home/hadoop/scholarchain-b2/${var.attempt_id}/j11"


@mutation("M134", "preview", "preview binds a fabricated J11 input")
def _m134(m):
    m["preview"]["j11_localization"] = {"artifact": {"bucket": "x", "key": J11_ARTIFACT_KEY, "version_id": "v",
                                                     "sha256": J11_ARTIFACT_SHA256, "size_bytes": J11_ARTIFACT_SIZE}}


@mutation("M135", "j11", "launcher reopens the replaceable path instead of the verified descriptor")
def _m135(m):
    _launcher(m, '"/proc/self/fd/%d" % fd', "path")


@mutation("M136", "j11", "operator proposal may overwrite the J11 artifact unconditionally")
def _m136(m):
    L(m)["policy_operator_proposed"]["Statement"].append(
        {"Sid": "Bad", "Effect": "Allow", "Action": "s3:PutObject", "Resource": J11_ARTIFACT_ARN})


@mutation("M137", "j11", "SSE-KMS claimed supported")
def _m137(m):
    J11L(m)["encryption"]["sseKmsSupported"] = True


@mutation("M138", "j11", "input validation accepts a LOCAL_SOURCE inventory")
def _m138(m):
    v = V(m)["j11_localization"]["validation"][0]
    v["condition"] = _swap(v["condition"], 'inventory_class == "PRODUCER"', 'inventory_class != "SYNTHETIC"')


@mutation("M139", "j11", "pre-create gate requires a real host receipt")
def _m139(m):
    J11L(m)["readinessGates"]["preCreatePinGate"]["requiresHostReceipt"] = True


@mutation("M140", "readiness", "invented default J11 binding")
def _m140(m):
    V(m)["j11_localization"]["default"] = {"producer_run_prefix": "runs/x/inputs/j11/p/"}


@mutation("M141", "j11", "runtime access restores the inaccurate global receipts no-write")
def _m141(m):
    contract_out(m)["config"]["io"]["runtimeAccess"]["noRuntimeWrite"].append("receiptsPrefix")


@mutation("M142", "j11", "closed P6 raw TSV request re-listed as pending")
def _m142(m):
    L(m)["external_gates_pending"].append("P6_FULL_J11_INVENTORY_PENDING")


@mutation("M143", "j11", "launcher imports a network library")
def _m143(m):
    m["texts"][LAUNCHER_REL] += "\nimport urllib.request\n"


# ---------------------------------------------------------------- main


@mutation("M144", "shape", "a fourth core node exceeds the vCPU quota")
def _m144(m):
    R(m, "aws_emr_cluster", "b2")["core_instance_group"]["instance_count"] = 4


@mutation("M145", "shape", "executor heap too large for one worker")
def _m145(m):
    L(m)["spark_defaults"]["spark.executor.memory"] = "12g"


@mutation("M146", "shape", "a third executor cannot be placed")
def _m146(m):
    L(m)["spark_defaults"]["spark.executor.instances"] = "3"


@mutation("M147", "shape", "primary no longer m5.xlarge")
def _m147(m):
    R(m, "aws_emr_cluster", "b2")["master_instance_group"]["instance_type"] = "c4.2xlarge"


@mutation("M148", "shape", "driver overhead pushes the AM node past capacity")
def _m148(m):
    L(m)["spark_defaults"]["spark.driver.memoryOverhead"] = "6g"


@mutation("M149", "shape", "worker YARN memory below the executor container")
def _m149(m):
    L(m)["yarn_site"]["yarn.nodemanager.resource.memory-mb"] = "8192"


@mutation("M150", "shape", "scheduler maximum below the executor container")
def _m150(m):
    L(m)["yarn_site"]["yarn.scheduler.maximum-allocation-mb"] = "6144"


@mutation("M151", "shape", "worker vcores too few for the AM plus an executor")
def _m151(m):
    L(m)["yarn_site"]["yarn.nodemanager.resource.cpu-vcores"] = "2"


@mutation("M152", "shape", "large scheduler increment rounds the containers out of the worker")
def _m152(m):
    L(m)["yarn_site"]["yarn.scheduler.increment-allocation-mb"] = "5120"


@mutation("M153", "shape", "yarn-site classification dropped from the cluster configuration")
def _m153(m):
    L(m)["emr_configurations"] = [x for x in L(m)["emr_configurations"] if x.get("Classification") != "yarn-site"]


@mutation("M154", "contract", "contract output no longer carries the YARN configuration")
def _m154(m):
    m["tf"]["outputs.tf.json"]["output"]["b2_infra_contract"]["value"]["config"]["yarn"] = {}


@mutation("M155", "contract", "a declared resource is in no teardown or retention list")
def _m155(m):
    L(m)["retained_support_resources"].remove("aws_lambda_function.watchdog")


@mutation("M156", "contract", "a resource is both torn down and retained")
def _m156(m):
    L(m)["cleanup_allowlist"].append("aws_vpc.b2")


@mutation("M157", "contract", "the NAT gateway moves to the retained list")
def _m157(m):
    L(m)["cleanup_allowlist"].remove("aws_nat_gateway.egress")
    L(m)["retained_resources"].append("aws_nat_gateway.egress")


@mutation("M158", "intent_receipt", "t0_utc validation accepts any RFC 3339 value again")
def _m158(m):
    var = m["tf"]["variables.tf.json"]["variable"]["attempt_intent"]["validation"][0]
    old = var["condition"]
    var["condition"] = old.replace(
        'can(regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z$", var.attempt_intent.t0_utc)) && ', "")
    assert var["condition"] != old, "mutation did not change the condition"


@mutation("M159", "intent_receipt", "watchdog receipts no longer require if-none-match")
def _m159(m):
    S(L(m)["policy_watchdog_lambda_attempt"], "WriteThisAttemptWatchdogReceiptsCreateOnly").pop("Condition")


@mutation("M160", "intent_receipt", "watchdog receipts accept any if-none-match value")
def _m160(m):
    S(L(m)["policy_watchdog_lambda_attempt"], "WriteThisAttemptWatchdogReceiptsCreateOnly")["Condition"].pop("StringEquals")


@mutation("M161", "intent_receipt", "watchdog receipts widen to every receipt prefix")
def _m161(m):
    S(L(m)["policy_watchdog_lambda_attempt"], "WriteThisAttemptWatchdogReceiptsCreateOnly")["Resource"] = \
        "${local.bucket_arn}/runs/${var.attempt_id}/receipts/*"


@mutation("M162", "intent_receipt", "a second unconditioned receipt write is added")
def _m162(m):
    L(m)["policy_watchdog_lambda_attempt"]["Statement"].append(
        {"Sid": "Extra", "Effect": "Allow", "Action": "s3:PutObject",
         "Resource": "${local.bucket_arn}/runs/${var.attempt_id}/receipts/watchdog/*"})


@mutation("M163", "contract_binding", "root pricing basis dropped from the contract output")
def _m163(m):
    m["tf"]["outputs.tf.json"]["output"]["b2_infra_contract"]["value"]["config"]["ebs"]["root"].pop("pricingBasis")


@mutation("M164", "contract_binding", "example claims an observed root type")
def _m164(m):
    m["example"]["config"]["ebs"]["root"]["observedType"] = "gp3"


@mutation("M165", "contract_binding", "YARN schema loosened to a bare object")
def _m165(m):
    m["schema"]["properties"]["config"]["properties"]["yarn"] = {"type": "object"}


@mutation("M166", "contract_binding", "NAT gateway moved to retained in the locals and the example together")
def _m166(m):
    for holder in (L(m), m["example"]["config"]):
        key = "cleanup_allowlist" if holder is L(m) else "cleanupAllowlist"
        rkey = "retained_resources" if holder is L(m) else "retainedResources"
        holder[key].remove("aws_nat_gateway.egress")
        holder[rkey].append("aws_nat_gateway.egress")


@mutation("M167", "contract_binding", "a retained support entry names no declared resource")
def _m167(m):
    L(m)["retained_support_resources"].append("aws_nat_gateway.ghost")
    m["example"]["config"]["retainedSupportResources"].append("aws_nat_gateway.ghost")


@mutation("M168", "contract_binding", "the c4 capacity gate returns in the locals and the example")
def _m168(m):
    L(m)["external_gates_pending"].append("C4_2XLARGE_EMR_7_14_0_CAPACITY_IN_SELECTED_AZ")
    m["example"]["readiness"]["externalGatesPending"].append("C4_2XLARGE_EMR_7_14_0_CAPACITY_IN_SELECTED_AZ")


@mutation("M169", "contract_binding", "the m5.xlarge capacity gate is removed from the locals and the example")
def _m169(m):
    gate = "M5_XLARGE_EMR_7_14_0_CAPACITY_IN_SELECTED_US_EAST_2_AZ"
    L(m)["external_gates_pending"].remove(gate)
    m["example"]["readiness"]["externalGatesPending"].remove(gate)


@mutation("M170", "contract_binding", "the requested root type fields return in the output and the example")
def _m170(m):
    for root in (m["tf"]["outputs.tf.json"]["output"]["b2_infra_contract"]["value"]["config"]["ebs"]["root"],
                 m["example"]["config"]["ebs"]["root"]):
        root["requestedType"] = "gp3"


@mutation("M171", "intent_receipt", "the t0_utc regex sits in an alternative branch")
def _m171(m):
    var = m["tf"]["variables.tf.json"]["variable"]["attempt_intent"]["validation"][0]
    var["condition"] = ('${var.attempt_intent == null ? true : try(can(regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:'
                        '[0-9]{2}:[0-9]{2}Z$", var.attempt_intent.t0_utc)) || can(timeadd(var.attempt_intent.t0_utc, '
                        '"0s")), false)}')


def main():
    try:
        model = load_model(ROOT)
    except Exception as exc:  # noqa: BLE001
        print("STATIC-CHECKS LOAD-ERROR: %s: %s" % (type(exc).__name__, exc))
        return 2
    print("STATIC-CHECKS ROOT: %s" % ROOT.name)
    print("STATIC-CHECKS NOTE: JSON and static checks do not validate Terraform or provider semantics.")
    failed = False
    baseline = run_checks(model)
    for name, _ in CHECKS:
        findings = baseline[name]
        print("STATIC-CHECK %-16s %s" % (name, "PASS" if not findings else "FAIL (%d)" % len(findings)))
        for finding in findings:
            print("  - %s" % finding)
        if findings:
            failed = True
    missed = 0
    for mid, check, description, fn in MUTATIONS:
        mutated = copy.deepcopy(model)
        try:
            fn(mutated)
        except Exception as exc:  # noqa: BLE001
            print("MUTATION %s %-16s SETUP-ERROR %s: %s (%s)" % (mid, check, type(exc).__name__, exc, description))
            missed += 1
            continue
        findings = run_checks(mutated).get(check, [])
        real = [f for f in findings if not f.startswith(INTERNAL)]
        if real:
            print("MUTATION %s %-16s DETECTED  %s" % (mid, check, description))
        else:
            reason = "internal error" if findings else "no finding"
            print("MUTATION %s %-16s MISSED    %s (%s)" % (mid, check, description, reason))
            for finding in findings:
                print("  - %s" % finding)
            missed += 1
    if missed:
        failed = True
    print("STATIC-CHECKS MUTATIONS: %d total, %d missed" % (len(MUTATIONS), missed))
    print("STATIC-CHECKS RESULT: %s" % ("FAIL" if failed else "PASS"))
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
