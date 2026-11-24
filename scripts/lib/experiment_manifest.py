#!/usr/bin/env python3
"""experiment_manifest.py: PURE validator of scholarchain-experiment-manifest-v1.

Subcommand:
  check --manifest F --mode validate|live
      Validates the manifest and prints EXPERIMENT_ID, MANIFEST_SHA256 (computed here from the
      exact file bytes), the label, Region, limits and metric locations. In live mode a
      LOCAL_FIXTURE manifest is refused: a fixture can never authorize a paid or live run.
      Approval is checked separately by operator_gate.py experiment, which binds the same
      SHA-256 through an approval record (scholarchain-approval-v1, action experiment).

The manifest is data. It names no command; `kind` is an allowlisted word.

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

SCHEMA = "scholarchain-experiment-manifest-v1"
KINDS = ("load-test", "retrieval-eval", "pipeline-scale")
EXP_ID = re.compile(r"^exp-[a-z0-9][a-z0-9-]{3,63}$")
METRIC = re.compile(r"^[a-z][a-z0-9_.-]{1,63}$")
LOCATION = re.compile(r"^(s3://[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]/([A-Za-z0-9._=-]+/)+|evidence:[A-Za-z0-9._/-]{1,200})$")


def check(m, mode):
    L.expect_keys(m, "manifest", ("schemaVersion", "evidenceLabel", "experimentId", "owner", "kind", "description", "context", "limits", "inputs", "metrics"))
    if m["schemaVersion"] != SCHEMA:
        L.fail(L.EX_REFUSED, "WRONG_SCHEMA", "schemaVersion must be %s" % SCHEMA)
    if m["evidenceLabel"] not in ("LOCAL_FIXTURE", "REAL_INTEGRATED"):
        L.fail(L.EX_REFUSED, "BAD_VALUE", "evidenceLabel must be LOCAL_FIXTURE or REAL_INTEGRATED")
    L.expect_str(m["experimentId"], "experimentId", EXP_ID, 68)
    if m["owner"] != "experiment-engineer":
        L.fail(L.EX_REFUSED, "BAD_VALUE", "owner must be experiment-engineer")
    if m["kind"] not in KINDS:
        L.fail(L.EX_REFUSED, "BAD_VALUE", "kind must be one of %s" % ", ".join(KINDS))
    L.expect_str(m["description"], "description", L.SAFE_TEXT, 512)
    ctx = L.expect_keys(m["context"], "context", ("environment", "accountId", "region"))
    L.expect_str(ctx["environment"], "context.environment", L.ENV_NAME, 31)
    L.expect_str(ctx["accountId"], "context.accountId", L.ACCOUNT, 12)
    L.expect_str(ctx["region"], "context.region", L.REGION, 32)
    lim = L.expect_keys(m["limits"], "limits", ("maxUsd", "maxDurationMinutes", "maxRequests", "maxConcurrency"))
    L.expect_number(lim["maxUsd"], "limits.maxUsd", 0, L.PROJECT_USD_CEILING)
    L.expect_int(lim["maxDurationMinutes"], "limits.maxDurationMinutes", 1, 720)
    L.expect_int(lim["maxRequests"], "limits.maxRequests", 1, 1000000)
    L.expect_int(lim["maxConcurrency"], "limits.maxConcurrency", 1, 256)
    for i, inp in enumerate(L.expect_list(m["inputs"], "inputs", 0, 100)):
        L.expect_keys(inp, "inputs[%d]" % i, ("path", "sha256"))
        L.safe_repo_relative(inp["path"], "inputs[%d].path" % i)
        if inp["path"].startswith("docs/agent-runs/phase-05/"):
            L.fail(L.EX_REFUSED, "PROTECTED_PATH", "Phase 5 evaluation material is never an experiment input")
        L.expect_str(inp["sha256"], "inputs[%d].sha256" % i, L.SHA256, 64)
    metrics = L.expect_list(m["metrics"], "metrics", 1, 50)
    for i, met in enumerate(metrics):
        L.expect_keys(met, "metrics[%d]" % i, ("name", "location"))
        L.expect_str(met["name"], "metrics[%d].name" % i, METRIC, 64)
        L.expect_str(met["location"], "metrics[%d].location" % i, LOCATION, 1024)
    if mode == "live" and m["evidenceLabel"] == "LOCAL_FIXTURE":
        L.fail(L.EX_REFUSED, "FIXTURE_NOT_LIVE", "a LOCAL_FIXTURE manifest cannot authorize a live or paid run")
    return m


def main(argv):
    if not argv or argv[0] in ("-h", "--help"):
        sys.stdout.write(__doc__)
        return L.EX_OK if argv else L.EX_USAGE
    cmd, rest = argv[0], argv[1:]
    if cmd != "check":
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "unknown subcommand %s" % cmd)
    a = L.Args(rest, ("manifest", "mode"))
    mode = a.need("mode")
    if mode not in ("validate", "live"):
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--mode must be validate or live")
    raw = L.read_bytes(a.need("manifest"), 1024 * 1024, "experiment manifest")
    m = check(L.parse_json_bytes(raw, "experiment manifest"), mode)
    facts = [
        ("EXPERIMENT_ID", m["experimentId"]),
        ("MANIFEST_SHA256", hashlib.sha256(raw).hexdigest()),
        ("EVIDENCE_LABEL", m["evidenceLabel"]),
        ("KIND", m["kind"]),
        ("ENVIRONMENT", m["context"]["environment"]),
        ("REGION", m["context"]["region"]),
        ("MAX_USD", m["limits"]["maxUsd"]),
        ("MAX_DURATION_MINUTES", m["limits"]["maxDurationMinutes"]),
        ("MAX_REQUESTS", m["limits"]["maxRequests"]),
        ("MAX_CONCURRENCY", m["limits"]["maxConcurrency"]),
    ]
    for met in m["metrics"]:
        facts.append(("METRIC_LOCATION", "%s=%s" % (met["name"], met["location"])))
    L.emit("MANIFEST_VALID", facts)
    return L.EX_OK


if __name__ == "__main__":
    L.main_guard(main)
