#!/usr/bin/env python3
"""run_config.py: PURE validator of scholarchain-run-config-v1 (bounded pipeline run configs).

Subcommand:
  plan --config F --dataset-manifest F --run-id run-<32 hex>
      Validates the config and prints the step plan as JSON: run ID, config hash, snapshot
      binding, per-job step IDs, artifacts, limits, output locations and the producer
      dependency each live submission waits on.

The snapshot binding must exist in datasets/dataset-manifest.yaml: at least one list item
`- sample_id: <id>` or `- artifact_id: <id>` whose own block holds a `...sha256: <hex>` line
equal to snapshot.sha256 (an ID may be listed again as a reference elsewhere). The manifest is read as text; no YAML library is needed and no other
manifest field is interpreted.

Every job argument is data: a token of [A-Za-z0-9._:/=@,+-] only, never a shell fragment, and it
is passed as one argv element. The config never names a command.

Exit codes: 0 valid, 2 usage or unreadable input, 4 refused.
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

SCHEMA = "scholarchain-run-config-v1"
RUN_ID = re.compile(r"^run-[0-9a-f]{32}$")
RUN_NAME = re.compile(r"^[a-z0-9][a-z0-9-]{2,62}$")
SNAPSHOT_ID = re.compile(r"^[a-z0-9][a-z0-9._-]{2,127}$")
CLASS_NAME = re.compile(r"^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*)+$")
ARG = re.compile(r"^[A-Za-z0-9._:/=@,+-]{1,256}$")
S3_PREFIX = re.compile(r"^s3://[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]/([A-Za-z0-9._=-]+/)+$")

# Job name -> (artifact, producer dependency that blocks a live submission).
JOBS = {
    "hadoop-parse": ("hadoop", "D-07"),
    "entity-resolution": ("hadoop", "D-09"),
    "spark-graph": ("sparkAnalytics", "D-08"),
}
LIVE_DEPENDENCIES = ("D-07", "D-08", "D-09", "D-11")
MANIFEST_PATH = "datasets/dataset-manifest.yaml"


def snapshot_bound(manifest_text, snap_id, sha):
    lines = manifest_text.splitlines()
    head = re.compile(r"^(\s*)- (sample_id|artifact_id): " + re.escape(snap_id) + r"\s*$")
    hits = 0
    for i, line in enumerate(lines):
        m = head.match(line)
        if not m:
            continue
        indent = len(m.group(1))
        for nxt in lines[i + 1 :]:
            if nxt.strip() == "" or nxt.lstrip().startswith("#"):
                continue
            nind = len(nxt) - len(nxt.lstrip())
            if nind <= indent:
                break
            if re.match(r"^\s*[a-z_]*sha256:\s*" + re.escape(sha) + r"\s*$", nxt):
                hits += 1
                break
    return hits


def plan(cfg, manifest_text, run_id, config_sha):
    L.expect_keys(cfg, "config", ("schemaVersion", "evidenceLabel", "runName", "context", "snapshot", "jobs", "limits", "outputs"))
    if cfg["schemaVersion"] != SCHEMA:
        L.fail(L.EX_REFUSED, "WRONG_SCHEMA", "schemaVersion must be %s" % SCHEMA)
    if cfg["evidenceLabel"] not in ("LOCAL_FIXTURE", "REAL_INTEGRATED"):
        L.fail(L.EX_REFUSED, "BAD_VALUE", "evidenceLabel must be LOCAL_FIXTURE or REAL_INTEGRATED")
    L.expect_str(cfg["runName"], "runName", RUN_NAME, 63)
    ctx = L.expect_keys(cfg["context"], "context", ("environment", "accountId", "region"))
    L.expect_str(ctx["environment"], "context.environment", L.ENV_NAME, 31)
    L.expect_str(ctx["accountId"], "context.accountId", L.ACCOUNT, 12)
    L.expect_str(ctx["region"], "context.region", L.REGION, 32)
    snap = L.expect_keys(cfg["snapshot"], "snapshot", ("id", "sha256", "manifestPath"))
    L.expect_str(snap["id"], "snapshot.id", SNAPSHOT_ID, 128)
    L.expect_str(snap["sha256"], "snapshot.sha256", L.SHA256, 64)
    if snap["manifestPath"] != MANIFEST_PATH:
        L.fail(L.EX_REFUSED, "BAD_VALUE", "snapshot.manifestPath must be %s" % MANIFEST_PATH)
    hits = snapshot_bound(manifest_text, snap["id"], snap["sha256"])
    if hits < 1:
        L.fail(L.EX_REFUSED, "SNAPSHOT_NOT_IN_MANIFEST", "no dataset manifest entry for snapshot %s holds that SHA-256" % snap["id"])
    jobs = L.expect_list(cfg["jobs"], "jobs", 1, 3)
    names = []
    steps = []
    lim = L.expect_keys(cfg["limits"], "limits", ("maxUsd", "maxMinutes", "maxCoreInstances", "maxInputBytes"))
    L.expect_number(lim["maxUsd"], "limits.maxUsd", 0, L.PROJECT_USD_CEILING)
    L.expect_int(lim["maxMinutes"], "limits.maxMinutes", 1, 720)
    L.expect_int(lim["maxCoreInstances"], "limits.maxCoreInstances", 0, 20)
    L.expect_int(lim["maxInputBytes"], "limits.maxInputBytes", 1, 2 * 1024 * 1024 * 1024)
    out = L.expect_keys(cfg["outputs"], "outputs", ("s3Prefix",))
    L.expect_str(out["s3Prefix"], "outputs.s3Prefix", S3_PREFIX, 1024)
    for i, j in enumerate(jobs):
        where = "jobs[%d]" % i
        L.expect_keys(j, where, ("name", "artifact", "mainClass", "args"))
        if j["name"] not in JOBS:
            L.fail(L.EX_REFUSED, "BAD_VALUE", "%s.name must be one of %s" % (where, ", ".join(JOBS)))
        if j["name"] in names:
            L.fail(L.EX_REFUSED, "DUPLICATE_JOB", "%s appears twice" % j["name"])
        names.append(j["name"])
        artifact, dep = JOBS[j["name"]]
        if j["artifact"] != artifact:
            L.fail(L.EX_REFUSED, "SCALA_BOUNDARY", "%s must run from the %s artifact" % (j["name"], artifact))
        L.expect_str(j["mainClass"], where + ".mainClass", CLASS_NAME, 256)
        for k, arg in enumerate(L.expect_list(j["args"], where + ".args", 0, 64)):
            L.expect_str(arg, "%s.args[%d]" % (where, k), ARG, 256)
        steps.append(
            {
                "step": i + 1,
                "stepId": "%s-%02d-%s" % (run_id, i + 1, j["name"]),
                "job": j["name"],
                "artifact": artifact,
                "mainClass": j["mainClass"],
                "argv": list(j["args"]),
                "outputLocation": "%s%s/%s/" % (out["s3Prefix"], run_id, j["name"]),
                "liveSubmission": "PENDING(%s, D-11)" % dep,
            }
        )
    return {
        "schemaVersion": "scholarchain-run-plan-v1",
        "evidenceLabel": cfg["evidenceLabel"],
        "runId": run_id,
        "runName": cfg["runName"],
        "configSha256": config_sha,
        "context": ctx,
        "snapshot": {"id": snap["id"], "sha256": snap["sha256"], "manifestPath": MANIFEST_PATH, "manifestEntriesBinding": hits},
        "limits": lim,
        "steps": steps,
        "jobNames": names,
        "liveDependencies": list(LIVE_DEPENDENCIES),
    }


def main(argv):
    if not argv or argv[0] in ("-h", "--help"):
        sys.stdout.write(__doc__)
        return L.EX_OK if argv else L.EX_USAGE
    cmd, rest = argv[0], argv[1:]
    if cmd != "plan":
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "unknown subcommand %s" % cmd)
    a = L.Args(rest, ("config", "dataset-manifest", "run-id"))
    run_id = L.expect_str(a.need("run-id"), "--run-id", RUN_ID, 36)
    raw = L.read_bytes(a.need("config"), 1024 * 1024, "run config")
    sha = hashlib.sha256(raw).hexdigest()
    cfg = L.parse_json_bytes(raw, "run config")
    text = L.read_bytes(a.need("dataset-manifest"), 32 * 1024 * 1024, "dataset manifest").decode("utf-8", "strict")
    L.dump_json(plan(cfg, text, run_id, sha))
    return L.EX_OK


if __name__ == "__main__":
    L.main_guard(main)
