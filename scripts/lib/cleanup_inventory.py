#!/usr/bin/env python3
"""cleanup_inventory.py: PURE validator of scholarchain-cleanup-inventory-v1 (cleanup preview).

Subcommand:
  preview --inventory F [--env E --account N --region R]
      Validates the inventory and prints one TARGET line per entry with its retention decision,
      then DELETE_TARGETS (comma-separated IDs) for the approval record's scope.targets.

Refusals (exit 4), for the whole inventory, when any target requested for DELETE is:
  - empty, a glob (* ? [ ] { }), or contains whitespace or control characters;
  - a traversal ('..' or '.' segment, '//' outside the scheme, a relative local path);
  - out of scope: not strictly below a declared s3 prefix or local root (the prefix or root
    itself, with or without a trailing slash, is refused), or a resource name without the
    declared resource-name prefix;
  - a protected class: retentionClass state, logs, evidence, kms or secrets; kind kms-key,
    secret, terraform-state or cloudwatch-log-group; or a locator that names Terraform state,
    logs, evidence, KMS, Secrets Manager, docs/agent-runs or Phase 5 material.
A protected target may be listed with requestedDecision RETAIN; it is then shown as RETAIN.
S-6: a RETAIN target's locator must have the same exact shape as a DELETE target's (a
non-empty string of at most 1024 characters, no glob, whitespace, control character or
traversal); otherwise the whole inventory is refused with the same reason. Scope and
protection rules do not apply to RETAIN. In the TARGET lines every character outside
printable text (C0 and C1 controls, DEL, U+2028, U+2029) is replaced with '?', so a locator
can never inject a line break or terminal control sequence into the preview.
An inventory with no targets is refused. The inventory is data and is never executed.

Exit codes: 0 valid, 2 usage or unreadable input, 4 refused.
"""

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

SCHEMA = "scholarchain-cleanup-inventory-v1"
KINDS = (
    "s3-prefix",
    "local-path",
    "ecs-service",
    "emr-cluster",
    "ecr-image",
    "dynamodb-table",
    "neptune-cluster",
    "cloudwatch-log-group",
    "kms-key",
    "secret",
    "terraform-state",
)
PROTECTED_KINDS = ("kms-key", "secret", "terraform-state", "cloudwatch-log-group")
CLASSES = ("ephemeral", "run-output", "state", "logs", "evidence", "kms", "secrets", "dataset-raw")
PROTECTED_CLASSES = ("state", "logs", "evidence", "kms", "secrets")
PROTECTED_WORDS = re.compile(
    r"(tfstate|terraform\.state|/state/|(^|[/:_-])logs?([/:_-]|$)|evidence|:kms:|(^|[/:])kms[/:]|secretsmanager|secret|docs/agent-runs|phase-05|/pool/|gold|ballot|label)",
    re.IGNORECASE,
)
TARGET_ID = re.compile(r"^[A-Za-z0-9._-]{1,64}$")
INVENTORY_ID = re.compile(r"^inv-[a-z0-9-]{4,64}$")
S3_PREFIX = re.compile(r"^s3://[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]/([A-Za-z0-9._=-]+/)+$")
LOCAL_ABS = re.compile(r"^/[A-Za-z0-9._/-]+$")
NAME_LOCATOR = re.compile(r"^[A-Za-z0-9._:/@+-]{1,1024}$")
NAME_PREFIX = re.compile(r"^[a-z][a-z0-9-]{2,40}-$")
GLOB = set("*?[]{}")


def _printable(s):
    """S-6: the preview never prints a control character, whatever the input held."""
    return "".join("?" if (ord(c) < 32 or 127 <= ord(c) < 160 or c in "  ") else c for c in str(s))


def _locator_shape(t):
    loc = t["locator"]
    if not isinstance(loc, str) or not loc.strip():
        return "EMPTY_TARGET"
    if len(loc) > 1024:
        return "UNSAFE_CHARACTER"
    if any(c in GLOB for c in loc):
        return "GLOB_TARGET"
    if any(c.isspace() or ord(c) < 32 or 127 <= ord(c) < 160 for c in loc):
        return "UNSAFE_CHARACTER"
    body = loc.split("://", 1)[1] if "://" in loc else loc
    if "//" in body:
        return "PATH_TRAVERSAL"
    segs = [s for s in body.split("/")]
    if any(s in (".", "..") for s in segs):
        return "PATH_TRAVERSAL"
    return None


def _in_scope(t, scope):
    kind, loc = t["kind"], t["locator"]
    if kind == "s3-prefix":
        if not S3_PREFIX.match(loc):
            return "OUT_OF_SCOPE"
        # Strictly below a declared prefix: the prefix itself, with or without its trailing
        # slash, is the whole scope and never one target (the same rule as local roots).
        for p in scope["s3Prefixes"]:
            root = p.rstrip("/")
            if loc.rstrip("/") != root and loc.startswith(root + "/"):
                return None
        return "OUT_OF_SCOPE"
    if kind == "local-path":
        if not LOCAL_ABS.match(loc) or os.path.normpath(loc) != loc.rstrip("/"):
            return "PATH_TRAVERSAL"
        for root in scope["localRoots"]:
            r = root.rstrip("/")
            if loc.rstrip("/") != r and loc.startswith(r + "/"):
                return None
        return "OUT_OF_SCOPE"
    if not NAME_LOCATOR.match(loc):
        return "UNSAFE_CHARACTER"
    last = re.split(r"[/:]", loc.rstrip("/"))[-1]
    return None if last.startswith(scope["resourceNamePrefix"]) else "OUT_OF_SCOPE"


def preview(inv, env=None, account=None, region=None):
    L.expect_keys(inv, "inventory", ("schemaVersion", "evidenceLabel", "inventoryId", "context", "scope", "targets"))
    if inv["schemaVersion"] != SCHEMA:
        L.fail(L.EX_REFUSED, "WRONG_SCHEMA", "schemaVersion must be %s" % SCHEMA)
    if inv["evidenceLabel"] not in ("LOCAL_FIXTURE", "REAL_INTEGRATED"):
        L.fail(L.EX_REFUSED, "BAD_VALUE", "evidenceLabel must be LOCAL_FIXTURE or REAL_INTEGRATED")
    L.expect_str(inv["inventoryId"], "inventoryId", INVENTORY_ID, 68)
    ctx = L.expect_keys(inv["context"], "context", ("environment", "accountId", "region"))
    L.expect_str(ctx["environment"], "context.environment", L.ENV_NAME, 31)
    L.expect_str(ctx["accountId"], "context.accountId", L.ACCOUNT, 12)
    L.expect_str(ctx["region"], "context.region", L.REGION, 32)
    for got, want, name in ((env, ctx["environment"], "environment"), (account, ctx["accountId"], "account"), (region, ctx["region"], "Region")):
        if got is not None and got != want:
            L.fail(L.EX_REFUSED, "CONTEXT_MISMATCH", "the inventory's %s differs from the requested one" % name)
    scope = L.expect_keys(inv["scope"], "scope", ("s3Prefixes", "localRoots", "resourceNamePrefix"))
    for p in L.expect_list(scope["s3Prefixes"], "scope.s3Prefixes", 0, 50):
        if not isinstance(p, str) or not S3_PREFIX.match(p) or p.count("/") < 4:
            L.fail(L.EX_REFUSED, "BAD_SCOPE", "an s3 scope prefix must be s3://bucket/<at least one folder>/: %r" % p)
    for r in L.expect_list(scope["localRoots"], "scope.localRoots", 0, 20):
        if not isinstance(r, str) or not LOCAL_ABS.match(r) or os.path.normpath(r) != r.rstrip("/") or r.rstrip("/").count("/") < 2:
            L.fail(L.EX_REFUSED, "BAD_SCOPE", "a local scope root must be an absolute, normalized path at least two levels deep: %r" % r)
    L.expect_str(scope["resourceNamePrefix"], "scope.resourceNamePrefix", NAME_PREFIX, 41)
    targets = L.expect_list(inv["targets"], "targets", 0, 500)
    if not targets:
        L.fail(L.EX_REFUSED, "EMPTY_INVENTORY", "the inventory lists no targets")
    seen = set()
    rows, delete_ids = [], []
    for i, t in enumerate(targets):
        where = "targets[%d]" % i
        L.expect_keys(t, where, ("id", "kind", "locator", "retentionClass", "requestedDecision", "reason"))
        L.expect_str(t["id"], where + ".id", TARGET_ID, 64)
        if t["id"] in seen:
            L.fail(L.EX_REFUSED, "DUPLICATE_TARGET", "target id %s appears twice" % t["id"])
        seen.add(t["id"])
        if t["kind"] not in KINDS:
            L.fail(L.EX_REFUSED, "BAD_VALUE", "%s.kind is not an allowed kind" % where)
        if t["retentionClass"] not in CLASSES:
            L.fail(L.EX_REFUSED, "BAD_VALUE", "%s.retentionClass is not an allowed class" % where)
        if t["requestedDecision"] not in ("DELETE", "RETAIN"):
            L.fail(L.EX_REFUSED, "BAD_VALUE", "%s.requestedDecision must be DELETE or RETAIN" % where)
        L.expect_str(t["reason"], where + ".reason", L.SAFE_TEXT, 512)
        shape = _locator_shape(t)
        protected = (
            t["retentionClass"] in PROTECTED_CLASSES
            or t["kind"] in PROTECTED_KINDS
            or (isinstance(t["locator"], str) and PROTECTED_WORDS.search(t["locator"]) is not None)
        )
        if t["requestedDecision"] == "DELETE":
            if shape:
                L.fail(L.EX_REFUSED, shape, "%s (%s) is not an exact, safe target" % (t["id"], where))
            if protected:
                L.fail(L.EX_REFUSED, "PROTECTED_TARGET", "%s is a protected class (state, logs, evidence, KMS, secrets) and is never deleted by cleanup" % t["id"])
            scope_problem = _in_scope(t, scope)
            if scope_problem:
                L.fail(L.EX_REFUSED, scope_problem, "%s is outside the inventory scope" % t["id"])
            rows.append((t, "DELETE_CANDIDATE", "in scope, not protected"))
            delete_ids.append(t["id"])
        else:
            if shape:
                L.fail(L.EX_REFUSED, shape, "%s (%s) RETAIN locator is not an exact, safe target" % (t["id"], where))
            rows.append((t, "RETAIN", "PROTECTED" if protected else "requested RETAIN"))
    return rows, delete_ids


def main(argv):
    if not argv or argv[0] in ("-h", "--help"):
        sys.stdout.write(__doc__)
        return L.EX_OK if argv else L.EX_USAGE
    cmd, rest = argv[0], argv[1:]
    if cmd != "preview":
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "unknown subcommand %s" % cmd)
    a = L.Args(rest, ("inventory", "env", "account", "region"))
    inv = L.load_json(a.need("inventory"), "cleanup inventory", 4 * 1024 * 1024)
    rows, delete_ids = preview(inv, a.get("env"), a.get("account"), a.get("region"))
    for t, decision, why in rows:
        sys.stdout.write(
            "TARGET id=%s kind=%s retention=%s decision=%s why=%s locator=%s\n"
            % (t["id"], t["kind"], t["retentionClass"], decision, why.replace(" ", "_"), _printable(t["locator"]))
        )
    L.emit(
        "PREVIEW_VALID",
        [
            ("INVENTORY_ID", inv["inventoryId"]),
            ("EVIDENCE_LABEL", inv["evidenceLabel"]),
            ("TARGET_COUNT", len(rows)),
            ("DELETE_COUNT", len(delete_ids)),
            ("DELETE_TARGETS", ",".join(delete_ids)),
        ],
    )
    return L.EX_OK


if __name__ == "__main__":
    L.main_guard(main)
