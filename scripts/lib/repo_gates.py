#!/usr/bin/env python3
"""repo_gates.py: PURE decisions for scripts/check.sh and the evidence directory rule.

Subcommands:
  gates --mode full | --mode subset --subset NAME
      Prints GATES=<ordered list> and EXCLUDED=<list>. The gate list is defined only here.
  verdict --mode full|subset [--subset NAME] --results F
      F holds one line per executed gate: `GATE=<name> STATUS=PASS|FAIL|PENDING DETAIL=<text>`.
      full:   any FAIL -> VERDICT=FAIL (exit 1); else any PENDING or missing gate ->
              VERDICT=INCOMPLETE (exit 3); else VERDICT=FULL_PASS (exit 0).
      subset: any FAIL -> FAIL (1); any PENDING -> INCOMPLETE (3); else
              VERDICT=SUBSET_PASS scope=<gates> (exit 0). A subset never prints FULL_PASS.
  json-parse --file F [--file F ...]
      Strict JSON parse (duplicate keys and NaN refused) of each file.
  py-compile --file F [--file F ...]
      Compiles each Python file in memory with compile(); writes no bytecode.
  context --env E --account N --region R [--observed-account N]
      Checks the environment name (^[a-z][a-z0-9-]{1,30}$, so no traversal), the 12-digit
      account ID and the Region, and refuses when an observed caller account differs.
  evidence-dir --repo-root R --path P --operator true|false
      Decides whether P may become a NEW run directory. It must be absolute, must not exist,
      and must lie outside the repository, or under the repository's ignored target/
      directory, or (non-operator scripts only) under docs/agent-runs/ except phase-05.

Exit codes: 0 pass, 1 gate failure, 2 usage, 3 incomplete, 4 refused.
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

FULL = (
    "constitution",
    "guard-fixtures",
    "settings-json",
    "shell-syntax",
    "python-compile",
    "shellcheck",
    "secret-scan",
    "terraform",
    "script-tests",
    "sbt-check",
)
SUBSETS = {
    "static": ("constitution", "guard-fixtures", "settings-json", "shell-syntax", "python-compile"),
    "static-tests": ("constitution", "guard-fixtures", "settings-json", "shell-syntax", "python-compile", "script-tests"),
    "sbt": ("sbt-check",),
}
LINE = re.compile(r"^GATE=([a-z-]+) STATUS=(PASS|FAIL|PENDING) DETAIL=(.*)$")


def gate_list(mode, subset):
    if mode == "full":
        if subset:
            L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--subset is only valid with --mode subset")
        return FULL
    if mode == "subset":
        if subset not in SUBSETS:
            L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--subset must be one of %s" % ", ".join(sorted(SUBSETS)))
        return SUBSETS[subset]
    L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--mode must be full or subset")


def verdict(mode, subset, results_path):
    gates = gate_list(mode, subset)
    seen = {}
    text = L.read_bytes(results_path, 1024 * 1024, "results file").decode("utf-8", "replace")
    for line in text.splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        m = LINE.match(line)
        if not m:
            L.fail(L.EX_GATE, "MALFORMED_RESULTS", line[:120])
        if m.group(1) not in gates:
            L.fail(L.EX_GATE, "UNEXPECTED_GATE", m.group(1))
        seen[m.group(1)] = (m.group(2), m.group(3))
    failed = [g for g in gates if seen.get(g, ("PENDING",))[0] == "FAIL"]
    pending = [g for g in gates if g not in seen or seen[g][0] == "PENDING"]
    excluded = [g for g in FULL if g not in gates]
    facts = [("FAILED", ",".join(failed) or "none"), ("PENDING", ",".join(pending) or "none"), ("EXCLUDED", ",".join(excluded) or "none")]
    if failed:
        L.emit("FAIL", facts)
        return L.EX_GATE
    if pending:
        L.emit("INCOMPLETE", facts)
        return L.EX_PENDING
    if mode == "full":
        L.emit("FULL_PASS", facts)
    else:
        L.emit("SUBSET_PASS scope=%s" % ",".join(gates), facts)
    return L.EX_OK


def evidence_dir(root, path, operator):
    if not path.startswith("/"):
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "the evidence directory must be an absolute path")
    if any(c in path for c in "\n\r\t*?[]{}$`'\"\\") or "/../" in path + "/" or "/./" in path + "/":
        L.fail(L.EX_REFUSED, "BAD_PATH", "the evidence directory path has a traversal or unsafe character")
    norm = os.path.normpath(path)
    if os.path.lexists(norm):
        L.fail(L.EX_REFUSED, "RUN_DIR_EXISTS", "the run directory already exists; evidence is never overwritten")
    parent = os.path.dirname(norm)
    while not os.path.exists(parent) and parent != "/":
        parent = os.path.dirname(parent)
    real = os.path.join(os.path.realpath(parent), os.path.relpath(norm, parent))
    root = os.path.realpath(root)
    if real == root or not real.startswith(root + "/"):
        L.emit("EVIDENCE_DIR_OK", [("EVIDENCE_DIR", real), ("PLACEMENT", "outside-repository")])
        return
    rel = os.path.relpath(real, root)
    if rel.startswith("target/"):
        L.emit("EVIDENCE_DIR_OK", [("EVIDENCE_DIR", real), ("PLACEMENT", "repository-target-ignored")])
        return
    if not operator and rel.startswith("docs/agent-runs/") and not rel.startswith("docs/agent-runs/phase-05"):
        L.emit("EVIDENCE_DIR_OK", [("EVIDENCE_DIR", real), ("PLACEMENT", "repository-human-evidence")])
        return
    L.fail(L.EX_REFUSED, "EVIDENCE_IN_TRACKED_SOURCE", "evidence must stay outside tracked source (outside the repository or under target/)")


def main(argv):
    if not argv or argv[0] in ("-h", "--help"):
        sys.stdout.write(__doc__)
        return L.EX_OK if argv else L.EX_USAGE
    cmd, rest = argv[0], argv[1:]
    if cmd == "gates":
        a = L.Args(rest, ("mode", "subset"))
        gates = gate_list(a.need("mode"), a.get("subset"))
        L.emit("OK", [("GATES", ",".join(gates)), ("EXCLUDED", ",".join(g for g in FULL if g not in gates) or "none")])
        return L.EX_OK
    if cmd == "verdict":
        a = L.Args(rest, ("mode", "subset", "results"))
        return verdict(a.need("mode"), a.get("subset"), a.need("results"))
    if cmd == "json-parse":
        a = L.Args(rest, (), repeatable=("file",))
        if not a.multi["file"]:
            L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--file is required")
        for f in a.multi["file"]:
            L.load_json(f, f, 4 * 1024 * 1024)
        L.emit("PASS", [("FILES", len(a.multi["file"]))])
        return L.EX_OK
    if cmd == "py-compile":
        a = L.Args(rest, (), repeatable=("file",))
        if not a.multi["file"]:
            L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--file is required")
        bad = []
        for f in a.multi["file"]:
            src = L.read_bytes(f, 4 * 1024 * 1024, f)
            try:
                compile(src, f, "exec", dont_inherit=True)
            except SyntaxError as e:
                bad.append("%s:%s" % (f, e.lineno))
        for b in bad:
            sys.stdout.write("SYNTAX_ERROR=%s\n" % b)
        L.emit("PASS" if not bad else "FAIL", [("FILES", len(a.multi["file"]))])
        return L.EX_OK if not bad else L.EX_GATE
    if cmd == "context":
        a = L.Args(rest, ("env", "account", "region", "observed-account"))
        L.expect_str(a.need("env"), "--env", L.ENV_NAME, 31)
        L.expect_str(a.need("account"), "--account", L.ACCOUNT, 12)
        L.expect_str(a.need("region"), "--region", L.REGION, 32)
        obs = a.get("observed-account")
        if obs is not None and obs != a.need("account"):
            L.fail(L.EX_REFUSED, "ACCOUNT_MISMATCH", "the credentials belong to another account than --account-id")
        L.emit("CONTEXT_OK", [("ENV", a.need("env")), ("ACCOUNT", a.need("account")), ("REGION", a.need("region"))])
        return L.EX_OK
    if cmd == "evidence-dir":
        a = L.Args(rest, ("repo-root", "path", "operator"))
        evidence_dir(a.need("repo-root"), a.need("path"), L.bool_arg(a.need("operator"), "--operator"))
        return L.EX_OK
    L.fail(L.EX_USAGE, "BAD_ARGUMENT", "unknown subcommand %s" % cmd)


if __name__ == "__main__":
    L.main_guard(main)
