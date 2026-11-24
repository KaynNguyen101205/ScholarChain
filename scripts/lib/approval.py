#!/usr/bin/env python3
"""approval.py: PURE validator for scholarchain-approval-v1 records (PROPOSED contract, HD-3).

Subcommands:
  evidence-path --record F
      Validates the record's structure and prints EVIDENCE_PATH=<repo-relative path>,
      SOURCE_COMMIT=<bindings.sourceCommit> and RECORD_DIGEST=<recordDigest> so the operator
      script can ask Git for the blob ID at HEAD and, when HEAD is not the source commit, for the
      ancestry facts below. Reads nothing else.
  digest --record F
      Validates the record's structure and prints RECORD_DIGEST=<recordDigest>, the value the
      committed human evidence must quote. Reads nothing else.
  validate --record F --action A --head SHA --now T --env E --account N --region R
           --repo-root DIR --evidence-file F --evidence-head-blob OID
           [--ancestry-source SHA --ancestry-is-ancestor true|false --ancestry-diff F]
           [--plan-sha256 H] [--plan-meta-sha256 H] [--package-manifest-sha256 H]
           [--deployment-record-sha256 H] [--inventory-sha256 H] [--run-config-sha256 H]
           [--experiment-manifest-sha256 H] [--target T ...]
      Checks the record against the facts supplied by the caller.

recordDigest (the canonical record digest, F-1):
  recordDigest = lowercase hex SHA-256 of
      json.dumps(R, sort_keys=True, separators=(",", ":"), ensure_ascii=False).encode("utf-8")
  where R is the PARSED approval record (Python json; duplicate keys and NaN/Infinity are
  refused) with the one object provenance.evidence removed (the key "evidence" deleted from
  "provenance"; every other key, including provenance.approver, approvedAt and expiresAt,
  stays). In words, for an independent implementation: object keys sorted by code point at
  every level; no whitespace; "," between items and ":" between key and value; strings as JSON
  strings with non-ASCII characters left as UTF-8 (only the quote, the backslash and control
  characters are escaped); integers in decimal; a non-integer number in Python's float repr
  (shortest round-trip form, e.g. 1.5). A number is digested as it was written: 1 and 1.0
  give different digests. Array order is kept. The text is encoded as UTF-8 and hashed.
  provenance.evidence is excluded because it holds the evidence file's own SHA-256 and blob
  ID, which cannot exist before the evidence that quotes the digest is written.
  `python3 -I -B scripts/lib/approval.py digest --record F` prints it.

Source commit and HEAD (HD-3 realizability):
  bindings.sourceCommit is the REVIEWED commit S that the plan and package were built from. The
  human evidence quotes S, so it cannot be part of S; it lands in a later commit. HEAD may be:
  - S itself; or
  - a descendant of S whose whole diff from S touches ONLY the record's evidence path
    (provenance.evidence.path, under docs/agent-runs/, never phase-05): an added or modified
    regular file, mode 100644 on both sides. Any other change refuses (exit 4): another path, a
    deletion, a rename (seen as a deletion plus an addition), a mode or type change, a symlink
    or a submodule.
  The validator runs no Git. When HEAD != S the caller supplies the three ancestry facts, all
  about the same S, gathered read-only:
    --ancestry-source S         the commit the facts describe; must equal bindings.sourceCommit
    --ancestry-is-ancestor B    true when `git merge-base --is-ancestor S HEAD` exits 0
    --ancestry-diff F           the raw bytes of `git diff-tree -r -z --no-renames --no-abbrev
                                S HEAD` (empty when there is no difference)
  HEAD != S without those facts is COMMIT_MISMATCH. Facts about another commit are
  ANCESTRY_FACTS_MISMATCH; a non-descendant is NOT_A_DESCENDANT; any other change is
  HEAD_HAS_UNREVIEWED_CHANGES; an unparsable diff is ANCESTRY_DIFF_MALFORMED.
  The facts must also agree with each other (F-3). The evidence quotes S, so it cannot be in S's
  tree: when HEAD != S the diff must carry the evidence path exactly once, as A or M, and its new
  blob must equal --evidence-head-blob. An empty diff, a diff without the evidence entry, or an
  entry naming another new blob is ANCESTRY_FACTS_CONTRADICTORY.

What is bound to the committed human evidence, and what is not:
- Bound by quotation (the evidence text must contain each value verbatim): approvalId,
  bindings.sourceCommit, every other bindings hash the action requires (deploy: planSha256,
  planMetaSha256 and packageManifestSha256), and recordDigest. Through recordDigest the
  evidence binds EVERY record field except provenance.evidence: schemaVersion, approvalId,
  action, context (environment, accountId, region), all bindings, scope.targets, costBounds
  (maxUsd, maxDurationMinutes, maxCapacity), provenance.approver (identity, role),
  provenance.approvedAt and provenance.expiresAt. A record re-issued with a fresh validity
  window, a raised maxUsd or any other changed field has another digest, which the evidence
  does not quote: refused with EVIDENCE_DOES_NOT_QUOTE_RECORD_DIGEST.
- provenance.evidence (kind, path, sha256, gitBlob) is NOT in the digest. It is checked against
  the file instead: the path must be --evidence-file under --repo-root, the bytes must have the
  recorded SHA-256 and Git blob ID, and that blob must be the one the caller read at HEAD.
- Checked against caller facts, not against the evidence: the action; the context against
  --env, --account and --region; the bindings against the supplied digests; scope.targets
  against --target; approvedAt and expiresAt against --now; HEAD against the source commit or
  the ancestry facts; and the project cost ceiling (maxUsd at most 25).
- NOT verified here; a reviewer must check: that a human wrote and committed the evidence
  (commit author, review thread, ratification); that the approver identity is real; that the
  evidence text actually approves this record and not merely contains the quoted strings
  (quotation is substring presence, so an evidence file quoting several record digests
  satisfies each of them; the reviewer confirms it approves exactly the records it quotes);
  that the reviewed commit S was in fact reviewed; and that the ancestry facts are true (the
  operator script gathers them with read-only Git commands).
- costBounds: operator_gate.py compares them with the pipeline run config and the experiment
  manifest limits only. They are NOT compared with the Terraform plan (deploy) or with a
  rollback: the plan summary carries no cost estimate. A reviewer compares the plan's
  highCostResources and capacity changes with costBounds.
- A self-asserted boolean such as approved=true is refused outright.

Exit codes: 0 valid, 2 usage or unreadable input, 4 refused.
"""

import os
import sys

sys.dont_write_bytecode = True

import hashlib
import importlib.util as _ilu
import json
import re

_here = os.path.dirname(os.path.realpath(__file__))

L = sys.modules.get("sc__sclib")
if L is None:
    _spec = _ilu.spec_from_file_location("sc__sclib", os.path.join(_here, "_sclib.py"))
    L = _ilu.module_from_spec(_spec)
    sys.modules["sc__sclib"] = L
    _spec.loader.exec_module(L)

SCHEMA_VERSION = "scholarchain-approval-v1"
ACTIONS = ("deploy", "rollback", "cleanup", "pipeline", "experiment")

# Binding keys per action. sourceCommit is always required.
BINDINGS = {
    "deploy": ("planSha256", "planMetaSha256", "packageManifestSha256"),
    "rollback": ("deploymentRecordSha256",),
    "cleanup": ("inventorySha256",),
    "pipeline": ("runConfigSha256", "packageManifestSha256"),
    "experiment": ("experimentManifestSha256",),
}
ALL_BINDING_KEYS = (
    "planSha256",
    "planMetaSha256",
    "packageManifestSha256",
    "deploymentRecordSha256",
    "inventorySha256",
    "runConfigSha256",
    "experimentManifestSha256",
)
ARG_FOR_BINDING = {
    "planSha256": "plan-sha256",
    "planMetaSha256": "plan-meta-sha256",
    "packageManifestSha256": "package-manifest-sha256",
    "deploymentRecordSha256": "deployment-record-sha256",
    "inventorySha256": "inventory-sha256",
    "runConfigSha256": "run-config-sha256",
    "experimentManifestSha256": "experiment-manifest-sha256",
}

APPROVAL_ID = re.compile(r"^apr-[a-z0-9][a-z0-9-]{7,63}$")
TARGET = re.compile(r"^[A-Za-z0-9._:/=@+-]{1,256}$")
IDENTITY = re.compile(r"^[A-Za-z0-9._@+ -]{2,128}$")
EVIDENCE_PATH = re.compile(r"^docs/agent-runs/[A-Za-z0-9._/-]{1,200}$")
ANCESTRY_ARGS = ("ancestry-source", "ancestry-is-ancestor", "ancestry-diff")
# One `git diff-tree -r -z --no-renames --no-abbrev` record header (SHA-1 or SHA-256 object IDs).
DIFF_HEADER = re.compile(r"^:([0-7]{6}) ([0-7]{6}) ([0-9a-f]{40}|[0-9a-f]{64}) ([0-9a-f]{40}|[0-9a-f]{64}) ([A-Z])([0-9]{0,3})$")
MAX_DIFF_BYTES = 1024 * 1024
MAX_DIFF_ENTRIES = 1000
BOOLEAN_WORDS = ("approved", "isapproved", "approval", "yes", "force", "confirmed", "ok")
MAX_VALIDITY_SECONDS = 72 * 3600
CLOCK_SKEW_SECONDS = 300


def _find_booleans(obj, where="$"):
    if isinstance(obj, bool):
        return [where]
    found = []
    if isinstance(obj, dict):
        for k, v in obj.items():
            found += _find_booleans(v, where + "." + k)
    elif isinstance(obj, list):
        for i, v in enumerate(obj):
            found += _find_booleans(v, "%s[%d]" % (where, i))
    return found


def structure(rec):
    """Validates the record shape. Returns the record. Raises Refusal (exit 4)."""
    if not isinstance(rec, dict):
        L.fail(L.EX_REFUSED, "WRONG_TYPE", "the approval record must be a JSON object")
    bools = _find_booleans(rec)
    lowered = {k.lower() for k in rec.keys()}
    if bools or lowered & set(BOOLEAN_WORDS):
        L.fail(
            L.EX_REFUSED,
            "SELF_ASSERTED_BOOLEAN",
            "a boolean or approved/yes/force flag is not evidence of human approval (%s)"
            % ", ".join(bools or sorted(lowered & set(BOOLEAN_WORDS))),
        )
    L.expect_keys(
        rec,
        "record",
        ("schemaVersion", "approvalId", "action", "context", "bindings", "scope", "costBounds", "provenance"),
    )
    if rec["schemaVersion"] != SCHEMA_VERSION:
        L.fail(L.EX_REFUSED, "WRONG_SCHEMA", "schemaVersion must be %s" % SCHEMA_VERSION)
    L.expect_str(rec["approvalId"], "approvalId", APPROVAL_ID, 68)
    if rec["action"] not in ACTIONS:
        L.fail(L.EX_REFUSED, "BAD_VALUE", "action must be one of %s" % ", ".join(ACTIONS))
    ctx = L.expect_keys(rec["context"], "context", ("environment", "accountId", "region"))
    L.expect_str(ctx["environment"], "context.environment", L.ENV_NAME, 31)
    L.expect_str(ctx["accountId"], "context.accountId", L.ACCOUNT, 12)
    L.expect_str(ctx["region"], "context.region", L.REGION, 32)

    b = L.expect_keys(rec["bindings"], "bindings", ("sourceCommit",), ALL_BINDING_KEYS)
    L.expect_str(b["sourceCommit"], "bindings.sourceCommit", L.SHA40, 40)
    needed = BINDINGS[rec["action"]]
    for k in ALL_BINDING_KEYS:
        if k in needed and k not in b:
            L.fail(L.EX_REFUSED, "MISSING_BINDING", "action %s requires bindings.%s" % (rec["action"], k))
        if k not in needed and k in b:
            L.fail(L.EX_REFUSED, "UNUSED_BINDING", "action %s does not use bindings.%s" % (rec["action"], k))
        if k in b:
            L.expect_str(b[k], "bindings." + k, L.SHA256, 64)

    sc = L.expect_keys(rec["scope"], "scope", ("targets",))
    L.expect_list(sc["targets"], "scope.targets", 1, 200)
    for i, t in enumerate(sc["targets"]):
        L.expect_str(t, "scope.targets[%d]" % i, TARGET, 256)
    if len(set(sc["targets"])) != len(sc["targets"]):
        L.fail(L.EX_REFUSED, "DUPLICATE_TARGET", "scope.targets has a duplicate")

    cb = L.expect_keys(rec["costBounds"], "costBounds", ("maxUsd", "maxDurationMinutes"), ("maxCapacity",))
    L.expect_number(cb["maxUsd"], "costBounds.maxUsd", 0, L.PROJECT_USD_CEILING)
    L.expect_int(cb["maxDurationMinutes"], "costBounds.maxDurationMinutes", 1, 1440)
    if "maxCapacity" in cb:
        cap = L.expect_keys(cb["maxCapacity"], "costBounds.maxCapacity", (), ("emrCoreInstances", "ecsTasks", "neptuneInstances"))
        bounds = {"emrCoreInstances": 20, "ecsTasks": 20, "neptuneInstances": 4}
        for k, v in cap.items():
            L.expect_int(v, "costBounds.maxCapacity." + k, 0, bounds[k])

    pv = L.expect_keys(rec["provenance"], "provenance", ("approver", "approvedAt", "expiresAt", "evidence"))
    ap = L.expect_keys(pv["approver"], "provenance.approver", ("identity", "role"))
    L.expect_str(ap["identity"], "provenance.approver.identity", IDENTITY, 128)
    if ap["role"] not in ("human-project-owner", "human-instructor"):
        L.fail(L.EX_REFUSED, "BAD_VALUE", "provenance.approver.role must name a human role")
    a_at = L.parse_ts(pv["approvedAt"], "provenance.approvedAt")
    e_at = L.parse_ts(pv["expiresAt"], "provenance.expiresAt")
    if e_at <= a_at:
        L.fail(L.EX_REFUSED, "BAD_VALIDITY", "expiresAt must be after approvedAt")
    if (e_at - a_at).total_seconds() > MAX_VALIDITY_SECONDS:
        L.fail(L.EX_REFUSED, "BAD_VALIDITY", "an approval may be valid for at most 72 hours")
    ev = L.expect_keys(pv["evidence"], "provenance.evidence", ("kind", "path", "sha256", "gitBlob"))
    if ev["kind"] != "committed-human-record":
        L.fail(L.EX_REFUSED, "UNSUPPORTED_EVIDENCE", "evidence.kind must be committed-human-record")
    L.expect_str(ev["path"], "provenance.evidence.path", EVIDENCE_PATH, 216)
    L.safe_repo_relative(ev["path"], "provenance.evidence.path")
    if ev["path"].startswith("docs/agent-runs/phase-05/"):
        L.fail(L.EX_REFUSED, "PROTECTED_PATH", "Phase 5 evaluation material is never approval evidence")
    L.expect_str(ev["sha256"], "provenance.evidence.sha256", L.SHA256, 64)
    L.expect_str(ev["gitBlob"], "provenance.evidence.gitBlob", L.SHA40, 40)
    return rec


def record_digest(rec):
    """recordDigest: SHA-256 of the canonical serialization of the parsed record without
    provenance.evidence (exact rule in the module docstring). rec must be structurally valid."""
    body = dict(rec)
    pv = dict(rec["provenance"])
    del pv["evidence"]
    body["provenance"] = pv
    canon = json.dumps(body, sort_keys=True, separators=(",", ":"), ensure_ascii=False).encode("utf-8")
    return hashlib.sha256(canon).hexdigest()


def ancestry_from_args(a):
    """Returns the ancestry facts given on the command line, or None when none were given."""
    given = [a.get(n) for n in ANCESTRY_ARGS]
    if all(v is None for v in given):
        return None
    if any(v is None or v == "" for v in given):
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--ancestry-source, --ancestry-is-ancestor and --ancestry-diff go together")
    return {
        "source": L.expect_str(given[0], "--ancestry-source", L.SHA40, 40),
        "is_ancestor": L.bool_arg(given[1], "--ancestry-is-ancestor"),
        "diff": L.read_bytes(given[2], MAX_DIFF_BYTES, "ancestry diff"),
    }


def _diff_entries(raw):
    """Parses NUL-separated raw diff output into (src mode, dst mode, status, path, new blob) tuples."""
    if raw == b"":
        return []
    bad = "the ancestry diff is not `git diff-tree -r -z --no-renames --no-abbrev` output"
    if not raw.endswith(b"\0"):
        L.fail(L.EX_REFUSED, "ANCESTRY_DIFF_MALFORMED", bad)
    parts = raw[:-1].split(b"\0")
    if len(parts) % 2 or len(parts) // 2 > MAX_DIFF_ENTRIES:
        L.fail(L.EX_REFUSED, "ANCESTRY_DIFF_MALFORMED", bad)
    entries = []
    for i in range(0, len(parts), 2):
        try:
            header = parts[i].decode("ascii")
            path = parts[i + 1].decode("utf-8")
        except UnicodeDecodeError:
            L.fail(L.EX_REFUSED, "ANCESTRY_DIFF_MALFORMED", bad)
        m = DIFF_HEADER.match(header)
        if not m or not path:
            L.fail(L.EX_REFUSED, "ANCESTRY_DIFF_MALFORMED", bad)
        entries.append((m.group(1), m.group(2), m.group(5), path, m.group(4)))
    return entries


def head_relation(source, head, ancestry, evidence_path, evidence_head_blob, reason="COMMIT_MISMATCH"):
    """Decides whether HEAD may stand for the reviewed commit `source`.

    Returns SAME or EVIDENCE_ONLY_DESCENDANT; refuses otherwise. `ancestry` is the dict from
    ancestry_from_args (or None); `evidence_path` is the only path HEAD may have changed, and
    `evidence_head_blob` is the caller's blob ID of that path at HEAD, which the diff's entry for
    it must name as its new blob."""
    if source == head:
        return "SAME"
    if ancestry is None:
        L.fail(L.EX_REFUSED, reason, "HEAD %s is not the reviewed source commit %s, and no ancestry facts were supplied" % (head, source))
    if ancestry["source"] != source:
        L.fail(L.EX_REFUSED, "ANCESTRY_FACTS_MISMATCH", "the ancestry facts describe %s, not the reviewed source commit %s" % (ancestry["source"], source))
    if not ancestry["is_ancestor"]:
        L.fail(L.EX_REFUSED, "NOT_A_DESCENDANT", "HEAD %s does not descend from the reviewed source commit %s" % (head, source))
    evidence_blobs = []
    for src_mode, dst_mode, status, path, new_blob in _diff_entries(ancestry["diff"]):
        added = status == "A" and src_mode == "000000" and dst_mode == "100644"
        modified = status == "M" and src_mode == "100644" and dst_mode == "100644"
        if path != evidence_path or not (added or modified):
            L.fail(
                L.EX_REFUSED,
                "HEAD_HAS_UNREVIEWED_CHANGES",
                "HEAD differs from the reviewed source commit outside the approval evidence: status %s mode %s->%s path %r"
                % (status, src_mode, dst_mode, path[:200]),
            )
        evidence_blobs.append(new_blob)
    # F-3: HEAD != S and the evidence quotes S, so the evidence cannot already be in S. The facts
    # agree only if the diff carries the evidence path exactly once and names the HEAD blob.
    if len(evidence_blobs) != 1:
        L.fail(
            L.EX_REFUSED,
            "ANCESTRY_FACTS_CONTRADICTORY",
            "HEAD %s is not the reviewed source commit, but the ancestry diff has %d entries for the evidence path, not exactly one"
            % (head, len(evidence_blobs)),
        )
    if evidence_blobs[0] != evidence_head_blob:
        L.fail(
            L.EX_REFUSED,
            "ANCESTRY_FACTS_CONTRADICTORY",
            "the ancestry diff names another new blob for the evidence path than --evidence-head-blob",
        )
    return "EVIDENCE_ONLY_DESCENDANT"


def check(rec, facts):
    """Checks a structurally valid record against caller facts.

    facts: dict with action, head, now (datetime), env, account, region, repo_root,
    evidence_file, evidence_head_blob, bindings {key: hex}, targets (list or None), and
    optionally ancestry (the dict from ancestry_from_args). Returns the head relation.
    """
    if rec["action"] != facts["action"]:
        L.fail(L.EX_REFUSED, "WRONG_ACTION", "the record approves %s, not %s" % (rec["action"], facts["action"]))
    ctx = rec["context"]
    for key, fact, name in (
        ("environment", facts["env"], "environment"),
        ("accountId", facts["account"], "account"),
        ("region", facts["region"], "Region"),
    ):
        if ctx[key] != fact:
            L.fail(L.EX_REFUSED, "CONTEXT_MISMATCH", "the record's %s differs from the requested one" % name)
    relation = head_relation(
        rec["bindings"]["sourceCommit"], facts["head"], facts.get("ancestry"), rec["provenance"]["evidence"]["path"], facts["evidence_head_blob"]
    )
    for k in BINDINGS[rec["action"]]:
        got = facts["bindings"].get(k)
        if got is None:
            L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--%s is required for action %s" % (ARG_FOR_BINDING[k], rec["action"]))
        if rec["bindings"][k] != got:
            L.fail(L.EX_REFUSED, "DIGEST_MISMATCH", "bindings.%s does not match the supplied artifact" % k)
    if facts.get("targets") is not None:
        if sorted(rec["scope"]["targets"]) != sorted(facts["targets"]):
            L.fail(L.EX_REFUSED, "TARGET_SET_MISMATCH", "scope.targets is not exactly the requested target set")

    now = facts["now"]
    a_at = L.parse_ts(rec["provenance"]["approvedAt"], "approvedAt")
    e_at = L.parse_ts(rec["provenance"]["expiresAt"], "expiresAt")
    if (a_at - now).total_seconds() > CLOCK_SKEW_SECONDS:
        L.fail(L.EX_REFUSED, "APPROVED_IN_FUTURE", "approvedAt lies in the future")
    if now >= e_at:
        L.fail(L.EX_REFUSED, "APPROVAL_EXPIRED", "the approval expired at %s" % rec["provenance"]["expiresAt"])

    ev = rec["provenance"]["evidence"]
    root = os.path.realpath(facts["repo_root"])
    expected = os.path.realpath(os.path.join(root, ev["path"]))
    if os.path.realpath(facts["evidence_file"]) != expected or not expected.startswith(root + os.sep):
        L.fail(L.EX_REFUSED, "EVIDENCE_PATH_MISMATCH", "--evidence-file is not the record's evidence path in the repository")
    data = L.read_bytes(facts["evidence_file"], 4 * 1024 * 1024, "approval evidence")
    if hashlib.sha256(data).hexdigest() != ev["sha256"]:
        L.fail(L.EX_REFUSED, "EVIDENCE_HASH_MISMATCH", "the evidence file's SHA-256 differs from the record")
    blob = L.git_blob_sha1(data)
    if blob != ev["gitBlob"]:
        L.fail(L.EX_REFUSED, "EVIDENCE_BLOB_MISMATCH", "the evidence file's Git blob ID differs from the record")
    if facts["evidence_head_blob"] != blob:
        L.fail(L.EX_REFUSED, "EVIDENCE_NOT_COMMITTED", "the evidence file at HEAD differs from the working file, or is not committed")
    try:
        text = data.decode("utf-8")
    except UnicodeDecodeError:
        L.fail(L.EX_REFUSED, "NOT_UTF8", "the evidence file is not UTF-8")
    quoted = [rec["approvalId"], rec["bindings"]["sourceCommit"]] + [rec["bindings"][k] for k in BINDINGS[rec["action"]]]
    for q in quoted:
        if q not in text:
            L.fail(L.EX_REFUSED, "EVIDENCE_DOES_NOT_QUOTE", "the committed human record does not quote %s" % q)
    # F-1: the record digest binds context, scope, cost bounds, approver and validity window to
    # the human evidence. It is computed here, never read from the record or from the caller.
    digest = record_digest(rec)
    if digest not in text:
        L.fail(
            L.EX_REFUSED,
            "EVIDENCE_DOES_NOT_QUOTE_RECORD_DIGEST",
            "the committed human record does not quote recordDigest %s (any change to the record outside provenance.evidence changes it)" % digest,
        )
    return relation


def _facts_from_args(a):
    facts = {
        "action": a.need("action"),
        "head": L.expect_str(a.need("head"), "--head", L.SHA40, 40),
        "now": L.parse_ts(a.need("now"), "--now"),
        "env": L.expect_str(a.need("env"), "--env", L.ENV_NAME, 31),
        "account": L.expect_str(a.need("account"), "--account", L.ACCOUNT, 12),
        "region": L.expect_str(a.need("region"), "--region", L.REGION, 32),
        "repo_root": a.need("repo-root"),
        "evidence_file": a.need("evidence-file"),
        "evidence_head_blob": a.need("evidence-head-blob"),
        "bindings": {},
        "targets": a.multi["target"] or None,
        "ancestry": ancestry_from_args(a),
    }
    if facts["action"] not in ACTIONS:
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--action must be one of %s" % ", ".join(ACTIONS))
    for key, arg in ARG_FOR_BINDING.items():
        v = a.get(arg)
        if v is not None:
            facts["bindings"][key] = L.expect_str(v, "--" + arg, L.SHA256, 64)
    return facts


def main(argv):
    if not argv or argv[0] in ("-h", "--help"):
        sys.stdout.write(__doc__)
        return L.EX_OK if argv else L.EX_USAGE
    cmd, rest = argv[0], argv[1:]
    if cmd == "evidence-path":
        a = L.Args(rest, ("record",))
        rec = structure(L.load_json(a.need("record"), "approval record", 1024 * 1024))
        L.emit(
            "STRUCTURE_OK",
            [
                ("APPROVAL_ID", rec["approvalId"]),
                ("ACTION", rec["action"]),
                ("EVIDENCE_PATH", rec["provenance"]["evidence"]["path"]),
                ("SOURCE_COMMIT", rec["bindings"]["sourceCommit"]),
                ("RECORD_DIGEST", record_digest(rec)),
            ],
        )
        return L.EX_OK
    if cmd == "digest":
        a = L.Args(rest, ("record",))
        rec = structure(L.load_json(a.need("record"), "approval record", 1024 * 1024))
        L.emit("DIGEST_OK", [("APPROVAL_ID", rec["approvalId"]), ("RECORD_DIGEST", record_digest(rec))])
        return L.EX_OK
    if cmd == "validate":
        allowed = ("record", "action", "head", "now", "env", "account", "region", "repo-root", "evidence-file", "evidence-head-blob") + ANCESTRY_ARGS + tuple(ARG_FOR_BINDING.values())
        a = L.Args(rest, allowed, repeatable=("target",))
        facts = _facts_from_args(a)
        rec = structure(L.load_json(a.need("record"), "approval record", 1024 * 1024))
        relation = check(rec, facts)
        L.emit(
            "APPROVAL_VALID",
            [
                ("APPROVAL_ID", rec["approvalId"]),
                ("ACTION", rec["action"]),
                ("REVIEWED_COMMIT", rec["bindings"]["sourceCommit"]),
                ("RECORD_DIGEST", record_digest(rec)),
                ("HEAD_RELATION", relation),
                ("APPROVER_ROLE", rec["provenance"]["approver"]["role"]),
                ("EXPIRES_AT", rec["provenance"]["expiresAt"]),
                ("MAX_USD", rec["costBounds"]["maxUsd"]),
                ("MAX_DURATION_MINUTES", rec["costBounds"]["maxDurationMinutes"]),
                ("LOCAL_VERIFICATION_LIMIT", "human authorship and meaning of the evidence, the approver identity and the truth of the ancestry facts are not verifiable here, and costBounds are not compared with a Terraform plan; a reviewer checks them"),
            ],
        )
        return L.EX_OK
    L.fail(L.EX_USAGE, "BAD_ARGUMENT", "unknown subcommand %s" % cmd)


if __name__ == "__main__":
    L.main_guard(main)
