#!/usr/bin/env python3
"""plan_summary.py: PURE reader of `terraform show -json` plan documents.

Subcommands (each prints one JSON document on stdout; the exit code is the verdict):
  summarize --plan-json F --detailed-exitcode 0|2
      Counts add/change/destroy/replace/forget exactly as Terraform's summary line does
      (a replacement counts once in add and once in destroy), and lists IAM and policy changes,
      network-exposure changes, stateful replacements or deletions, high-cost resources and
      ECS service or task-definition changes. Exit 1 when the plan contradicts the
      detailed exit code (0 with resource changes).
  redact --plan-json F
      Prints the plan with every value that Terraform marks sensitive replaced by
      "(sensitive)" and every input variable value replaced by "(redacted)". `terraform show
      -json` does NOT redact sensitive values itself, so only the redacted copy is kept.
  meta --plan-sha256 H --commit SHA --dirty true|false --env E --account N --region R
       --created-at T --summary F --label L
      (the detailed exit code and Terraform version come from the summary file, whose
      SHA-256 is computed here)
      Prints the scholarchain-plan-meta-v1 record that deploy.sh later checks.

Exit codes: 0 ok, 1 inconsistent plan, 2 usage or unreadable input, 4 refused input.
"""

import hashlib
import os
import re
import sys

sys.dont_write_bytecode = True
import importlib.util as _ilu

_here = os.path.dirname(os.path.realpath(__file__))
L = sys.modules.get("sc__sclib")
if L is None:
    _spec = _ilu.spec_from_file_location("sc__sclib", os.path.join(_here, "_sclib.py"))
    L = _ilu.module_from_spec(_spec)
    sys.modules["sc__sclib"] = L
    _spec.loader.exec_module(L)

MAX_PLAN_BYTES = 512 * 1024 * 1024
TF_VERSION = re.compile(r"^[0-9]+\.[0-9]+\.[0-9]+[A-Za-z0-9.-]*$")

IAM_TYPES = {
    "aws_s3_bucket_policy",
    "aws_s3_bucket_public_access_block",
    "aws_s3_account_public_access_block",
    "aws_kms_key_policy",
    "aws_kms_grant",
    "aws_lambda_permission",
    "aws_ecr_repository_policy",
    "aws_sns_topic_policy",
    "aws_sqs_queue_policy",
    "aws_secretsmanager_secret_policy",
    "aws_vpc_endpoint_policy",
    "aws_cloudwatch_log_resource_policy",
    "aws_s3vectors_vector_bucket_policy",
}
NETWORK_TYPES = {
    "aws_security_group",
    "aws_security_group_rule",
    "aws_vpc_security_group_ingress_rule",
    "aws_vpc_security_group_egress_rule",
    "aws_lb_listener",
    "aws_lb_listener_rule",
    "aws_internet_gateway",
    "aws_route",
    "aws_network_acl_rule",
    "aws_eip",
}
STATEFUL_TYPES = {
    "aws_s3_bucket",
    "aws_dynamodb_table",
    "aws_neptune_cluster",
    "aws_neptune_cluster_instance",
    "aws_db_instance",
    "aws_rds_cluster",
    "aws_rds_cluster_instance",
    "aws_efs_file_system",
    "aws_ebs_volume",
    "aws_kms_key",
    "aws_secretsmanager_secret",
    "aws_ecr_repository",
    "aws_opensearch_domain",
    "aws_cloudwatch_log_group",
    "aws_s3vectors_vector_bucket",
    "aws_s3vectors_index",
    "aws_backup_vault",
}
HIGH_COST_TYPES = {
    "aws_neptune_cluster",
    "aws_neptune_cluster_instance",
    "aws_emr_cluster",
    "aws_emr_instance_group",
    "aws_emr_instance_fleet",
    "aws_emrserverless_application",
    "aws_nat_gateway",
    "aws_opensearch_domain",
    "aws_ecs_service",
    "aws_lb",
    "aws_db_instance",
    "aws_rds_cluster",
    "aws_rds_cluster_instance",
    "aws_eks_cluster",
    "aws_eks_node_group",
    "aws_sagemaker_endpoint",
    "aws_instance",
    "aws_autoscaling_group",
    "aws_elasticache_cluster",
    "aws_elasticache_replication_group",
    "aws_kinesis_stream",
    "aws_vpc_endpoint",
}
ECS_TYPES = {"aws_ecs_service", "aws_ecs_task_definition"}


def _classify(actions):
    a = list(actions)
    if a in (["no-op"], ["read"]):
        return None
    if a == ["create"]:
        return "create"
    if a == ["update"]:
        return "update"
    if a == ["delete"]:
        return "delete"
    if a in (["delete", "create"], ["create", "delete"]):
        return "replace"
    if a == ["forget"]:
        return "forget"
    L.fail(L.EX_REFUSED, "UNKNOWN_ACTIONS", "unrecognized change actions %s" % a)


def summarize(plan, detailed):
    if not isinstance(plan, dict) or "format_version" not in plan:
        L.fail(L.EX_REFUSED, "NOT_A_PLAN", "the input lacks format_version; it is not a terraform show -json plan")
    changes = plan.get("resource_changes", [])
    if not isinstance(changes, list):
        L.fail(L.EX_REFUSED, "NOT_A_PLAN", "resource_changes must be a list")
    counts = {"add": 0, "change": 0, "destroy": 0, "replace": 0, "forget": 0}
    iam, network, stateful, costly, ecs = [], [], [], [], []
    for rc in changes:
        if not isinstance(rc, dict) or not isinstance(rc.get("change"), dict):
            L.fail(L.EX_REFUSED, "NOT_A_PLAN", "a resource_changes entry is malformed")
        if rc.get("mode", "managed") != "managed":
            continue
        kind = _classify(rc["change"].get("actions", []))
        if kind is None:
            continue
        addr = str(rc.get("address", "?"))
        rtype = str(rc.get("type", "?"))
        if kind == "create":
            counts["add"] += 1
        elif kind == "update":
            counts["change"] += 1
        elif kind == "delete":
            counts["destroy"] += 1
        elif kind == "replace":
            counts["add"] += 1
            counts["destroy"] += 1
            counts["replace"] += 1
        elif kind == "forget":
            counts["forget"] += 1
        item = {"address": addr, "type": rtype, "action": kind}
        if rtype.startswith("aws_iam_") or rtype in IAM_TYPES:
            iam.append(item)
        if rtype in NETWORK_TYPES:
            network.append(item)
        if rtype in STATEFUL_TYPES and kind in ("replace", "delete", "forget"):
            stateful.append(item)
        if rtype in HIGH_COST_TYPES and kind in ("create", "update", "replace"):
            costly.append(item)
        if rtype in ECS_TYPES:
            ecs.append(item)
    resource_total = counts["add"] + counts["change"] + counts["destroy"] + counts["forget"]
    outputs = plan.get("output_changes", {}) or {}
    output_changed = 0
    if isinstance(outputs, dict):
        for v in outputs.values():
            if isinstance(v, dict) and v.get("actions") not in (["no-op"], None):
                output_changed += 1
    verdict = "NO_CHANGES" if detailed == 0 else "CHANGES"
    consistency = "CONSISTENT"
    if detailed == 0 and resource_total > 0:
        consistency = "INCONSISTENT"
    elif detailed == 2 and resource_total == 0:
        consistency = "OUTPUT_OR_DRIFT_ONLY" if output_changed or plan.get("resource_drift") else "INCONSISTENT"
    return {
        "schemaVersion": "scholarchain-plan-summary-v1",
        "verdict": verdict if consistency != "INCONSISTENT" else "FAIL",
        "detailedExitcode": detailed,
        "consistency": consistency,
        "terraformVersion": plan.get("terraform_version"),
        "formatVersion": plan.get("format_version"),
        "counts": counts,
        "outputChanges": output_changed,
        "iamChanges": iam,
        "networkExposureChanges": network,
        "statefulReplacementsOrDeletions": stateful,
        "highCostResources": costly,
        "ecsChanges": ecs,
        "humanReviewRequired": bool(iam or network or stateful or costly or counts["destroy"]),
    }


def _mask(value, mask):
    if mask is True:
        return "(sensitive)"
    if isinstance(mask, dict) and isinstance(value, dict):
        return {k: _mask(v, mask.get(k, False)) for k, v in value.items()}
    if isinstance(mask, list) and isinstance(value, list):
        return [_mask(v, mask[i] if i < len(mask) else False) for i, v in enumerate(value)]
    return value


PAIRS = (("before", "before_sensitive"), ("after", "after_sensitive"), ("values", "sensitive_values"))


def redact(node):
    if isinstance(node, dict):
        out = {}
        for k, v in node.items():
            out[k] = redact(v)
        for vk, mk in PAIRS:
            if vk in node and mk in node:
                out[vk] = _mask(redact(node[vk]), node[mk])
        if node.get("sensitive") is True and "value" in node:
            out["value"] = "(sensitive)"
        return out
    if isinstance(node, list):
        return [redact(v) for v in node]
    return node


def redact_plan(plan):
    if not isinstance(plan, dict) or "format_version" not in plan:
        L.fail(L.EX_REFUSED, "NOT_A_PLAN", "the input is not a terraform show -json plan")
    out = redact(plan)
    if isinstance(out.get("variables"), dict):
        out["variables"] = {k: {"value": "(redacted)"} for k in out["variables"]}
    out["scholarchainRedaction"] = "values marked sensitive and all input variable values are replaced; regenerate from the mode-600 binary plan if needed"
    return out


def meta(a):
    label = a.need("label")
    if label not in L.LABELS:
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--label must be one of %s" % ", ".join(L.LABELS))
    created = a.need("created-at")
    L.parse_ts(created, "--created-at")
    raw = L.read_bytes(a.need("summary"), 64 * 1024 * 1024, "plan summary")
    summary = L.parse_json_bytes(raw, "plan summary")
    if not isinstance(summary, dict) or summary.get("verdict") not in ("CHANGES", "NO_CHANGES"):
        L.fail(L.EX_REFUSED, "SUMMARY_NOT_USABLE", "the plan summary verdict is not CHANGES or NO_CHANGES")
    tfv = summary.get("terraformVersion")
    if not isinstance(tfv, str) or not TF_VERSION.match(tfv):
        L.fail(L.EX_REFUSED, "BAD_VALUE", "the plan summary has no Terraform version")
    return {
        "schemaVersion": "scholarchain-plan-meta-v1",
        "evidenceLabel": label,
        "planSha256": L.expect_str(a.need("plan-sha256"), "--plan-sha256", L.SHA256, 64),
        "summarySha256": hashlib.sha256(raw).hexdigest(),
        "sourceCommit": L.expect_str(a.need("commit"), "--commit", L.SHA40, 40),
        "dirty": L.bool_arg(a.need("dirty"), "--dirty"),
        "environment": L.expect_str(a.need("env"), "--env", L.ENV_NAME, 31),
        "accountId": L.expect_str(a.need("account"), "--account", L.ACCOUNT, 12),
        "region": L.expect_str(a.need("region"), "--region", L.REGION, 32),
        "createdAt": created,
        "detailedExitcode": summary["detailedExitcode"],
        "terraformVersion": tfv,
    }


def main(argv):
    if not argv or argv[0] in ("-h", "--help"):
        sys.stdout.write(__doc__)
        return L.EX_OK if argv else L.EX_USAGE
    cmd, rest = argv[0], argv[1:]
    if cmd == "summarize":
        a = L.Args(rest, ("plan-json", "detailed-exitcode"))
        d = a.need("detailed-exitcode")
        if d not in ("0", "2"):
            L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--detailed-exitcode must be 0 or 2 (1 is a failed plan and has no summary)")
        s = summarize(L.load_json(a.need("plan-json"), "plan JSON", MAX_PLAN_BYTES), int(d))
        L.dump_json(s)
        return L.EX_GATE if s["verdict"] == "FAIL" else L.EX_OK
    if cmd == "redact":
        a = L.Args(rest, ("plan-json",))
        L.dump_json(redact_plan(L.load_json(a.need("plan-json"), "plan JSON", MAX_PLAN_BYTES)))
        return L.EX_OK
    if cmd == "meta":
        a = L.Args(
            rest,
            ("plan-sha256", "commit", "dirty", "env", "account", "region", "created-at", "summary", "label"),
        )
        L.dump_json(meta(a))
        return L.EX_OK
    L.fail(L.EX_USAGE, "BAD_ARGUMENT", "unknown subcommand %s" % cmd)


if __name__ == "__main__":
    L.main_guard(main)
