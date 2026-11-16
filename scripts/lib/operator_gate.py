#!/usr/bin/env python3
"""operator_gate.py: PURE pre-mutation gate for the operator scripts.

It decides; it never acts. Each subcommand takes the facts an operator script gathered (HEAD,
dirty flag, digests it computed, the current UTC time) plus the files involved, and prints
facts and a verdict. It never runs terraform, aws, git or anything else.

Common arguments:
  --mode dry-run|live --head SHA --dirty true|false --now T --env E --account N --region R
  --approval F --repo-root DIR --evidence-file F --evidence-head-blob OID
  [--ancestry-source SHA --ancestry-is-ancestor true|false --ancestry-diff F]
  (--approval and the evidence arguments are optional in dry-run; when given they are checked.)

Reviewed commit: with an approval, the reviewed commit is the record's bindings.sourceCommit S;
without one, it is HEAD. The plan meta (deploy) and the package manifest (deploy, pipeline) must
carry exactly S and be clean. HEAD must be S, or a descendant of S whose diff from S touches only
the approval's evidence path, proven by the three ancestry facts the operator script gathers
read-only (see `approval.py --help`). The gate runs no Git itself.

Subcommands:
  deploy   --plan-meta F --plan-summary F --plan-summary-sha256 H --plan-sha256 H
           --package-manifest F --package-manifest-sha256 H --max-plan-age-minutes N
      F-2: with an approval, the SHA-256 of the plan-meta bytes the gate parsed must equal the
      approval's bindings.planMetaSha256 BEFORE any decision reads plan meta
      (PLAN_META_NOT_APPROVED otherwise). Plan meta records summarySha256, and the summary must
      match it (SUMMARY_MISMATCH), so the plan label, commit, dirty flag, context, createdAt,
      detailed exit code and the summary verdict, counts and ECS changes are all bound through
      the approval's recordDigest to the human evidence. The gate prints PLAN_META_SHA256.
      Without an approval (dry run only) plan meta and summary are unbound.
  rollback --deployment-record F --deployment-record-sha256 H --service S --target-revision ARN
      F-3: the record's evidenceLabel must be a known label (BAD_LABEL otherwise, in every
      mode); live mode accepts only REAL_INTEGRATED (FIXTURE_NOT_LIVE otherwise).
  cleanup  --inventory F --inventory-sha256 H
  pipeline --run-plan F --package-manifest F --package-manifest-sha256 H [--run-config-sha256 H]
      --run-config-sha256 is the SHA-256 the operator script computed of the run-config file it
      planned from; the run plan's configSha256 must equal it (CONFIG_HASH_MISMATCH otherwise),
      and the approval binds the computed value. run-bounded-pipeline.sh always passes it.
      Dry run: optional (CONFIG_SHA256_COMPUTED=NOT_SUPPLIED). Live (O-1): mandatory for any
      allow; without it the live gate ends PENDING (exit 3) on RUN_CONFIG_SHA256_NOT_SUPPLIED,
      on its own branch, independent of the producer dependencies, so it can never allow.
  experiment --manifest F --manifest-sha256 H
  deployment-record --label L --deployment-id dep-<32 hex> --commit SHA --env E --account N
           --region R --plan-sha256 H --approval-id ID --applied-at T --status APPLIED|APPLY_FAILED
           --cluster C --service NAME=BEFORE_ARN=AFTER_ARN [...]
      Prints a validated scholarchain-deployment-record-v1 (used by deploy.sh's live path).

Refusals (exit 4) include: dirty tree; missing, malformed, mismatched or expired approval;
plan SHA-256 differing from the approval or from plan-meta; a plan or package manifest made at
another commit than the reviewed commit, or from a dirty tree; HEAD that is neither the
reviewed commit nor an evidence-only descendant of it; a stale plan; wrong environment, account
or Region. A yes or force flag never reaches this gate: the
shell scripts refuse such flags before calling it.

Cost bounds (S-3): the approval's costBounds are compared with the pipeline run-config limits
(maxUsd, maxMinutes, maxCoreInstances against maxCapacity.emrCoreInstances) and with the
experiment manifest limits. They are NOT compared with the Terraform plan in deploy, nor with
anything in rollback or cleanup: the plan summary carries no cost estimate or capacity figure.
A reviewer compares the plan summary's highCostResources and capacity changes with costBounds.

Live mode needs an approval. Pending producer dependencies end with exit 3 and name them.

Exit codes: 0 allowed (or dry run valid), 1 gate failure, 2 usage, 3 pending, 4 refused.
"""

import hashlib
import json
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

AP = L.load_sibling("approval")
PM = L.load_sibling("package_manifest")
CI = L.load_sibling("cleanup_inventory")
EM = L.load_sibling("experiment_manifest")

COMMON = ("mode", "head", "dirty", "now", "env", "account", "region", "approval", "repo-root", "evidence-file", "evidence-head-blob") + AP.ANCESTRY_ARGS
TASKDEF_ARN = r"^arn:aws:ecs:%s:%s:task-definition/[A-Za-z0-9_-]{1,255}:[0-9]{1,9}$"
SERVICE = re.compile(r"^[A-Za-z0-9_-]{1,255}$")
CLUSTER = re.compile(r"^[A-Za-z0-9_-]{1,255}$")
DEPLOYMENT_ID = re.compile(r"^dep-[0-9a-f]{32}$")
L_SKEW = 300


def _common(a):
    mode = a.need("mode")
    if mode not in ("dry-run", "live"):
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--mode must be dry-run or live")
    f = {
        "mode": mode,
        "head": L.expect_str(a.need("head"), "--head", L.SHA40, 40),
        "dirty": L.bool_arg(a.need("dirty"), "--dirty"),
        "now": L.parse_ts(a.need("now"), "--now"),
        "env": L.expect_str(a.need("env"), "--env", L.ENV_NAME, 31),
        "account": L.expect_str(a.need("account"), "--account", L.ACCOUNT, 12),
        "region": L.expect_str(a.need("region"), "--region", L.REGION, 32),
    }
    if f["dirty"]:
        L.fail(L.EX_REFUSED, "DIRTY_TREE", "the working tree has uncommitted or untracked changes")
    return f


def _load_approval(a):
    """Loads and structurally validates the approval when one is given; None otherwise."""
    path = a.get("approval")
    if path is None:
        return None
    return AP.structure(L.load_json(path, "approval record", 1024 * 1024))


def _reviewed(rec, f):
    """The reviewed commit: the approval's bindings.sourceCommit, or HEAD without an approval."""
    return rec["bindings"]["sourceCommit"] if rec is not None else f["head"]


def _approval(a, f, action, bindings, targets, rec=None):
    """Validates the approval when given; requires it in live mode. Returns (record or None,
    head relation). A record already loaded with _load_approval is passed as rec."""
    if rec is None:
        rec = _load_approval(a)
    if rec is None:
        if f["mode"] == "live":
            L.fail(L.EX_REFUSED, "APPROVAL_MISSING", "live mode requires --approval (a scholarchain-approval-v1 record)")
        return None, "SAME"
    facts = {
        "action": action,
        "head": f["head"],
        "now": f["now"],
        "env": f["env"],
        "account": f["account"],
        "region": f["region"],
        "repo_root": a.need("repo-root"),
        "evidence_file": a.need("evidence-file"),
        "evidence_head_blob": a.need("evidence-head-blob"),
        "bindings": bindings,
        "targets": targets,
        "ancestry": AP.ancestry_from_args(a),
    }
    relation = AP.check(rec, facts)
    return rec, relation


def _file_sha(path, given, what):
    data = L.read_bytes(path, 64 * 1024 * 1024, what)
    got = hashlib.sha256(data).hexdigest()
    if got != L.expect_str(given, what + " sha256", L.SHA256, 64):
        L.fail(L.EX_REFUSED, "FILE_CHANGED", "%s changed between hashing and checking" % what)
    return data


def _context(obj, f, what):
    for key, fact, name in (("environment", "env", "environment"), ("accountId", "account", "account"), ("region", "region", "Region")):
        if obj.get(key) != f[fact]:
            L.fail(L.EX_REFUSED, "CONTEXT_MISMATCH", "%s %s differs from the requested one" % (what, name))


def deploy(a):
    f = _common(a)
    pre = _load_approval(a)
    reviewed = _reviewed(pre, f)
    meta_raw = L.read_bytes(a.need("plan-meta"), 1024 * 1024, "plan meta")
    meta_sha = hashlib.sha256(meta_raw).hexdigest()
    # F-2: every later decision reads plan meta (and, through summarySha256, the summary), so
    # the approval's binding is checked against the bytes actually parsed, before any of them.
    if pre is not None and pre["action"] != "deploy":
        L.fail(L.EX_REFUSED, "WRONG_ACTION", "the record approves %s, not deploy" % pre["action"])
    if pre is not None and pre["bindings"]["planMetaSha256"] != meta_sha:
        L.fail(L.EX_REFUSED, "PLAN_META_NOT_APPROVED", "the plan meta's SHA-256 differs from the approval's bindings.planMetaSha256")
    meta = L.parse_json_bytes(meta_raw, "plan meta")
    L.expect_keys(
        meta,
        "plan meta",
        ("schemaVersion", "evidenceLabel", "planSha256", "summarySha256", "sourceCommit", "dirty", "environment", "accountId", "region", "createdAt", "detailedExitcode", "terraformVersion"),
    )
    if meta["schemaVersion"] != "scholarchain-plan-meta-v1":
        L.fail(L.EX_REFUSED, "WRONG_SCHEMA", "plan meta schemaVersion is wrong")
    if meta["evidenceLabel"] not in L.LABELS:
        L.fail(L.EX_REFUSED, "BAD_LABEL", "plan meta evidenceLabel is not a known label")
    if meta["evidenceLabel"] != "REAL_INTEGRATED" and f["mode"] == "live":
        L.fail(L.EX_REFUSED, "PLAN_NOT_REAL", "a %s plan cannot be applied" % meta["evidenceLabel"])
    plan_sha = L.expect_str(a.need("plan-sha256"), "--plan-sha256", L.SHA256, 64)
    if meta["planSha256"] != plan_sha:
        L.fail(L.EX_REFUSED, "PLAN_FILE_MISMATCH", "the plan file's SHA-256 differs from plan meta")
    if meta["sourceCommit"] != reviewed:
        L.fail(
            L.EX_REFUSED,
            "PLAN_COMMIT_MISMATCH",
            "the plan was made at %s, not at the reviewed commit %s (%s)"
            % (meta["sourceCommit"], reviewed, "the approval's sourceCommit" if pre is not None else "HEAD; without an approval the reviewed commit is HEAD"),
        )
    if meta["dirty"] is not False:
        L.fail(L.EX_REFUSED, "PLAN_FROM_DIRTY_TREE", "the plan was made from a dirty tree")
    _context(meta, f, "plan")
    created = L.parse_ts(meta["createdAt"], "plan createdAt")
    raw_age = a.need("max-plan-age-minutes")
    if not raw_age.isdigit():
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--max-plan-age-minutes must be an integer")
    max_age = L.expect_int(int(raw_age), "--max-plan-age-minutes", 1, 1440)
    age = (f["now"] - created).total_seconds()
    if age < -L_SKEW:
        L.fail(L.EX_REFUSED, "PLAN_IN_FUTURE", "plan createdAt lies in the future")
    if age > max_age * 60:
        L.fail(L.EX_REFUSED, "PLAN_STALE", "the plan is %d minutes old; the bound is %d" % (age // 60, max_age))
    summary_raw = _file_sha(a.need("plan-summary"), a.need("plan-summary-sha256"), "plan summary")
    if hashlib.sha256(summary_raw).hexdigest() != meta["summarySha256"]:
        L.fail(L.EX_REFUSED, "SUMMARY_MISMATCH", "the plan summary is not the one plan meta records")
    summary = L.parse_json_bytes(summary_raw, "plan summary")
    if summary.get("verdict") not in ("CHANGES", "NO_CHANGES") or summary.get("detailedExitcode") != meta["detailedExitcode"]:
        L.fail(L.EX_REFUSED, "SUMMARY_INCONSISTENT", "the plan summary verdict is not usable")

    pm_raw = _file_sha(a.need("package-manifest"), a.need("package-manifest-sha256"), "package manifest")
    image = PM.validate(L.parse_json_bytes(pm_raw, "package manifest"), reviewed, True)

    rec, relation = _approval(
        a,
        f,
        "deploy",
        {"planSha256": plan_sha, "planMetaSha256": meta_sha, "packageManifestSha256": hashlib.sha256(pm_raw).hexdigest()},
        [f["env"]],
        pre,
    )
    facts = [
        ("REVIEWED_COMMIT", reviewed),
        ("HEAD_RELATION", relation),
        ("PLAN_SHA256", plan_sha),
        ("PLAN_META_SHA256", meta_sha),
        ("RECORD_DIGEST", AP.record_digest(rec) if rec else "NONE"),
        ("PLAN_DETAILED_EXITCODE", meta["detailedExitcode"]),
        ("PLAN_AGE_SECONDS", int(age)),
        ("COUNTS", "add=%(add)d change=%(change)d destroy=%(destroy)d replace=%(replace)d" % summary["counts"]),
        ("IAM_CHANGES", len(summary.get("iamChanges", []))),
        ("STATEFUL_REPLACEMENTS", len(summary.get("statefulReplacementsOrDeletions", []))),
        ("HIGH_COST", len(summary.get("highCostResources", []))),
        ("SERVICE_IMAGE", image),
        ("APPROVAL_ID", rec["approvalId"] if rec else "NONE"),
    ]
    if summary.get("ecsChanges") and image != "REGISTRY_DIGEST":
        facts.append(("PENDING", "D-13 (the plan changes ECS services or task definitions, and no registry digest is published)"))
        L.emit("PENDING", facts)
        return L.EX_PENDING
    if f["mode"] == "dry-run":
        L.emit("DRY_RUN_VALID", facts)
        return L.EX_OK
    if meta["detailedExitcode"] == 0:
        L.emit("NOTHING_TO_APPLY", facts)
        return L.EX_OK
    L.emit("DEPLOY_ALLOWED", facts)
    return L.EX_OK



def _deployment_record(raw, f):
    d = L.parse_json_bytes(raw, "deployment record")
    L.expect_keys(
        d,
        "deployment record",
        ("schemaVersion", "evidenceLabel", "deploymentId", "sourceCommit", "environment", "accountId", "region", "planSha256", "approvalId", "appliedAt", "status", "ecs"),
    )
    if d["schemaVersion"] != "scholarchain-deployment-record-v1":
        L.fail(L.EX_REFUSED, "WRONG_SCHEMA", "deployment record schemaVersion is wrong")
    if d["evidenceLabel"] not in L.LABELS:
        L.fail(L.EX_REFUSED, "BAD_LABEL", "deployment record evidenceLabel is not a known label")
    L.expect_str(d["deploymentId"], "deploymentId", DEPLOYMENT_ID, 36)
    L.expect_str(d["sourceCommit"], "sourceCommit", L.SHA40, 40)
    L.expect_str(d["planSha256"], "planSha256", L.SHA256, 64)
    L.parse_ts(d["appliedAt"], "appliedAt")
    if d["status"] not in ("APPLIED", "APPLY_FAILED"):
        L.fail(L.EX_REFUSED, "BAD_VALUE", "deployment record status is unknown")
    _context(d, f, "deployment record")
    ecs = L.expect_keys(d["ecs"], "ecs", ("cluster", "services"))
    L.expect_str(ecs["cluster"], "ecs.cluster", CLUSTER, 255)
    arn = re.compile(TASKDEF_ARN % (re.escape(f["region"]), f["account"]))
    for i, s in enumerate(L.expect_list(ecs["services"], "ecs.services", 1, 20)):
        L.expect_keys(s, "ecs.services[%d]" % i, ("name", "taskDefinitionBefore", "taskDefinitionAfter"))
        L.expect_str(s["name"], "ecs.services[%d].name" % i, SERVICE, 255)
        for k in ("taskDefinitionBefore", "taskDefinitionAfter"):
            L.expect_str(s[k], "ecs.services[%d].%s" % (i, k), arn, 512)
    return d


def rollback(a):
    f = _common(a)
    raw = _file_sha(a.need("deployment-record"), a.need("deployment-record-sha256"), "deployment record")
    d = _deployment_record(raw, f)
    # F-3: only a deployment that really happened can be rolled back live.
    if f["mode"] == "live" and d["evidenceLabel"] != "REAL_INTEGRATED":
        L.fail(L.EX_REFUSED, "FIXTURE_NOT_LIVE", "a %s deployment record cannot authorize a live rollback" % d["evidenceLabel"])
    service = L.expect_str(a.need("service"), "--service", SERVICE, 255)
    target = a.need("target-revision")
    match = [s for s in d["ecs"]["services"] if s["name"] == service]
    if len(match) != 1:
        L.fail(L.EX_REFUSED, "UNKNOWN_SERVICE", "the deployment record does not list service %s" % service)
    if target != match[0]["taskDefinitionBefore"]:
        L.fail(L.EX_REFUSED, "TARGET_NOT_PRIOR_REVISION", "the target revision is not the prior revision recorded for %s" % service)
    if target == match[0]["taskDefinitionAfter"]:
        L.fail(L.EX_REFUSED, "TARGET_IS_CURRENT", "the target revision equals the deployed revision")
    rec, relation = _approval(a, f, "rollback", {"deploymentRecordSha256": hashlib.sha256(raw).hexdigest()}, ["%s=%s" % (service, target)])
    facts = [
        ("REVIEWED_COMMIT", _reviewed(rec, f)),
        ("HEAD_RELATION", relation),
        ("DEPLOYMENT_ID", d["deploymentId"]),
        ("CLUSTER", d["ecs"]["cluster"]),
        ("SERVICE", service),
        ("TARGET_REVISION", target),
        ("FROM_REVISION", match[0]["taskDefinitionAfter"]),
        ("APPROVAL_ID", rec["approvalId"] if rec else "NONE"),
    ]
    L.emit("DRY_RUN_VALID" if f["mode"] == "dry-run" else "ROLLBACK_ALLOWED", facts)
    return L.EX_OK


def cleanup(a):
    f = _common(a)
    raw = _file_sha(a.need("inventory"), a.need("inventory-sha256"), "cleanup inventory")
    rows, delete_ids = CI.preview(L.parse_json_bytes(raw, "cleanup inventory"), f["env"], f["account"], f["region"])
    inv = L.parse_json_bytes(raw, "cleanup inventory")
    if f["mode"] == "live" and inv["evidenceLabel"] != "REAL_INTEGRATED":
        L.fail(L.EX_REFUSED, "FIXTURE_NOT_LIVE", "a LOCAL_FIXTURE inventory cannot authorize deletion")
    if f["mode"] == "live" and not delete_ids:
        L.fail(L.EX_REFUSED, "EMPTY_TARGET_SET", "nothing is marked DELETE")
    rec, relation = _approval(a, f, "cleanup", {"inventorySha256": hashlib.sha256(raw).hexdigest()}, delete_ids or None)
    facts = [("REVIEWED_COMMIT", _reviewed(rec, f)), ("HEAD_RELATION", relation), ("DELETE_TARGETS", ",".join(delete_ids)), ("APPROVAL_ID", rec["approvalId"] if rec else "NONE")]
    if f["mode"] == "dry-run":
        L.emit("DRY_RUN_VALID", facts)
        return L.EX_OK
    facts.append(("PENDING", "D-23 (Phase 12 inventory outputs, deletion protection flags and retention classes are unpublished; no deletion mechanism is authorized in P13)"))
    L.emit("PENDING", facts)
    return L.EX_PENDING


def pipeline(a):
    f = _common(a)
    pre = _load_approval(a)
    reviewed = _reviewed(pre, f)
    plan = L.load_json(a.need("run-plan"), "run plan", 1024 * 1024)
    if not isinstance(plan, dict) or plan.get("schemaVersion") != "scholarchain-run-plan-v1":
        L.fail(L.EX_REFUSED, "WRONG_SCHEMA", "run plan schemaVersion is wrong")
    _context(plan.get("context", {}), f, "run config")
    if f["mode"] == "live" and plan.get("evidenceLabel") != "REAL_INTEGRATED":
        L.fail(L.EX_REFUSED, "FIXTURE_NOT_LIVE", "a LOCAL_FIXTURE run config cannot authorize a live run")
    config_sha = L.expect_str(plan.get("configSha256"), "configSha256", L.SHA256, 64)
    computed = a.get("run-config-sha256")
    if computed is not None:
        computed = L.expect_str(computed, "--run-config-sha256", L.SHA256, 64)
        if computed != config_sha:
            L.fail(L.EX_REFUSED, "CONFIG_HASH_MISMATCH", "the run plan's configSha256 is not the SHA-256 of the run-config file")
    pm_raw = _file_sha(a.need("package-manifest"), a.need("package-manifest-sha256"), "package manifest")
    PM.validate(L.parse_json_bytes(pm_raw, "package manifest"), reviewed, True)
    rec, relation = _approval(
        a,
        f,
        "pipeline",
        {"runConfigSha256": config_sha, "packageManifestSha256": hashlib.sha256(pm_raw).hexdigest()},
        list(plan.get("jobNames", [])),
        pre,
    )
    lim = plan.get("limits", {})
    if rec is not None:
        cb = rec["costBounds"]
        if lim.get("maxUsd", 0) > cb["maxUsd"] or lim.get("maxMinutes", 0) > cb["maxDurationMinutes"]:
            L.fail(L.EX_REFUSED, "LIMITS_EXCEED_APPROVAL", "the run config limits exceed the approved cost bounds")
        if lim.get("maxCoreInstances", 0) > cb.get("maxCapacity", {}).get("emrCoreInstances", 0):
            L.fail(L.EX_REFUSED, "LIMITS_EXCEED_APPROVAL", "maxCoreInstances exceeds the approved EMR capacity")
    facts = [
        ("REVIEWED_COMMIT", reviewed),
        ("HEAD_RELATION", relation),
        ("RUN_ID", plan.get("runId")),
        ("CONFIG_SHA256", config_sha),
        ("CONFIG_SHA256_COMPUTED", "MATCH" if computed is not None else "NOT_SUPPLIED"),
        ("APPROVAL_ID", rec["approvalId"] if rec else "NONE"),
    ]
    if f["mode"] == "dry-run":
        L.emit("DRY_RUN_VALID", facts)
        return L.EX_OK
    # O-1: a live decision needs the operator-computed run-config SHA-256. Without it the gate
    # stops here, before any producer-dependency branch, so no later allow path can be reached.
    # It stays PENDING (exit 3), as V-OG-48 pins, never an allow.
    if computed is None:
        facts.append(("PENDING", "RUN_CONFIG_SHA256_NOT_SUPPLIED (a live pipeline decision requires --run-config-sha256; run-bounded-pipeline.sh computes it)"))
        L.emit("PENDING", facts)
        return L.EX_PENDING
    facts.append(("PENDING", "D-07,D-08,D-09,D-11 (no Hadoop entry point, no Spark job entry point, no accepted entity-resolution run, no published EMR outputs)"))
    L.emit("PENDING", facts)
    return L.EX_PENDING


def experiment(a):
    f = _common(a)
    raw = _file_sha(a.need("manifest"), a.need("manifest-sha256"), "experiment manifest")
    m = EM.check(L.parse_json_bytes(raw, "experiment manifest"), "live" if f["mode"] == "live" else "validate")
    _context(m["context"], f, "experiment manifest")
    rec, relation = _approval(a, f, "experiment", {"experimentManifestSha256": hashlib.sha256(raw).hexdigest()}, [m["experimentId"]])
    if rec is not None:
        cb = rec["costBounds"]
        if m["limits"]["maxUsd"] > cb["maxUsd"] or m["limits"]["maxDurationMinutes"] > cb["maxDurationMinutes"]:
            L.fail(L.EX_REFUSED, "LIMITS_EXCEED_APPROVAL", "the manifest limits exceed the approved cost bounds")
    facts = [("REVIEWED_COMMIT", _reviewed(rec, f)), ("HEAD_RELATION", relation), ("EXPERIMENT_ID", m["experimentId"]), ("APPROVAL_ID", rec["approvalId"] if rec else "NONE")]
    if f["mode"] == "dry-run":
        L.emit("DRY_RUN_VALID", facts)
        return L.EX_OK
    facts.append(("PENDING", "D-20 (no approved experiment manifest or runner exists under experiments/**; experiment-engineer owns runners)"))
    L.emit("PENDING", facts)
    return L.EX_PENDING


def deployment_record(a):
    """Builds the deployment record that rollback.sh later reads, from facts the live path
    gathered. --service is repeatable: NAME=BEFORE_ARN=AFTER_ARN."""
    f = {
        "env": L.expect_str(a.need("env"), "--env", L.ENV_NAME, 31),
        "account": L.expect_str(a.need("account"), "--account", L.ACCOUNT, 12),
        "region": L.expect_str(a.need("region"), "--region", L.REGION, 32),
    }
    services = []
    for s in a.multi["service"]:
        parts = s.split("=")
        if len(parts) != 3:
            L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--service must be NAME=BEFORE_ARN=AFTER_ARN")
        services.append({"name": parts[0], "taskDefinitionBefore": parts[1], "taskDefinitionAfter": parts[2]})
    rec = {
        "schemaVersion": "scholarchain-deployment-record-v1",
        "evidenceLabel": a.need("label"),
        "deploymentId": a.need("deployment-id"),
        "sourceCommit": a.need("commit"),
        "environment": f["env"],
        "accountId": f["account"],
        "region": f["region"],
        "planSha256": a.need("plan-sha256"),
        "approvalId": a.need("approval-id"),
        "appliedAt": a.need("applied-at"),
        "status": a.need("status"),
        "ecs": {"cluster": a.need("cluster"), "services": services},
    }
    if rec["evidenceLabel"] not in L.LABELS:
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--label is not a known label")
    _deployment_record(json.dumps(rec).encode("utf-8"), f)
    L.dump_json(rec)
    return L.EX_OK


SUBCOMMANDS = {
    "deploy": (deploy, ("plan-meta", "plan-summary", "plan-summary-sha256", "plan-sha256", "package-manifest", "package-manifest-sha256", "max-plan-age-minutes")),
    "rollback": (rollback, ("deployment-record", "deployment-record-sha256", "service", "target-revision")),
    "cleanup": (cleanup, ("inventory", "inventory-sha256")),
    "pipeline": (pipeline, ("run-plan", "package-manifest", "package-manifest-sha256", "run-config-sha256")),
    "experiment": (experiment, ("manifest", "manifest-sha256")),
}


def main(argv):
    if not argv or argv[0] in ("-h", "--help"):
        sys.stdout.write(__doc__)
        return L.EX_OK if argv else L.EX_USAGE
    cmd, rest = argv[0], argv[1:]
    if cmd == "deployment-record":
        allowed = ("label", "deployment-id", "commit", "env", "account", "region", "plan-sha256", "approval-id", "applied-at", "status", "cluster")
        return deployment_record(L.Args(rest, allowed, repeatable=("service",)))
    if cmd not in SUBCOMMANDS:
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "unknown subcommand %s" % cmd)
    fn, extra = SUBCOMMANDS[cmd]
    return fn(L.Args(rest, COMMON + extra))


if __name__ == "__main__":
    L.main_guard(main)
