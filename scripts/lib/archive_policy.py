#!/usr/bin/env python3
"""archive_policy.py: PURE allowlist, exclusion and checksum logic for archive-evidence.sh.

Subcommands:
  plan --spec F --repo-root DIR [--evidence-root DIR]
      Validates a scholarchain-archive-spec-v1 file, expands each item (a file or a directory,
      walked without following symbolic links) and prints a JSON plan: files to copy with size
      and SHA-256, MISSING items, and refused paths. Any refused path refuses the whole archive
      (exit 4). Missing required items do not refuse; the shell script records a MISSING line
      for each and ends with exit 3.
  copy-list --plan F
      Prints NUL-separated source and destination pairs for the copy step.
  report --plan F
      Prints one MISSING line per missing item and one REFUSED line per refused path.
  provenance --plan F --archive-id ID --commit SHA --dirty true|false --created-at T --label L
      Prints PROVENANCE.json for the archive.
  sums --dir D --label L
      Prints SHA256SUMS content for every regular file under D/files plus D/PROVENANCE.json.
  verify --dir D
      Recomputes every checksum in D/SHA256SUMS, and fails on a mismatch, a missing file, an
      unlisted extra file, or a symbolic link. It also cross-checks D/PROVENANCE.json (S-7):
      every files[] entry must be listed in SHA256SUMS with the same SHA-256
      (PROVENANCE_MISMATCH, PROVENANCE_UNLISTED), every files/ entry of SHA256SUMS must appear
      in PROVENANCE.json (NOT_IN_PROVENANCE), and PROVENANCE.json must exist and parse.
      Because PROVENANCE.json holds the SHA-256 computed at plan time, this also detects a
      source that changed between planning and copying.

Allowed sources: repository paths under target/, reports/ or docs/agent-runs/ (never
docs/agent-runs/phase-05/), and absolute paths under --evidence-root. An evidence root inside
the repository must itself lie under one of those repository roots and pass the rules below.
Resolution (F-4): each item is resolved against its allowed root (the real repository root or
the real --evidence-root). Every path component below that root is checked with lstat, and a
symbolic link anywhere (the item, any middle directory, or a file met while walking) is
refused (SYMLINK). The resolved path (realpath) must equal the joined path and stay under its
allowed root (ESCAPES_ROOT otherwise), and the allowlist is checked again on it.
Always refused, applied to EVERY segment of the resolved path relative to its allowed root
(directories as well as the file name): secrets and key material, .env files, Terraform state
(*.tfstate*), binary plan files, *.tfvars, .terraform/, datasets, a raw/ or private/ segment,
every Phase 5 evaluation path (phase-05), any segment containing gold, label or ballot, and
any segment with the word pool or return at its start or after one of - _ . (pool also at its
end or before one of them) (PHASE5_EVALUATION; a segment exactly pool is REFUSED_SEGMENT).

Exit codes: 0 ok, 1 verification failure, 2 usage or unreadable input, 4 refused.
"""

import os
import re
import stat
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

SCHEMA = "scholarchain-archive-spec-v1"
CLASSES = (
    "test-report",
    "check-evidence",
    "plan-summary",
    "plan-meta",
    "package-manifest",
    "smoke-evidence",
    "run-plan",
    "metric-export",
    "release-metadata",
    "review-record",
)
ITEM_ID = re.compile(r"^[a-z0-9][a-z0-9-]{1,63}$")
ARCHIVE_ID = re.compile(r"^archive-[0-9]{8}T[0-9]{6}Z-[0-9a-f]{12}$")
ALLOWED_REPO_ROOTS = ("target/", "reports/", "docs/agent-runs/")
MAX_FILE = 512 * 1024 * 1024
MAX_TOTAL = 2 * 1024 * 1024 * 1024
MAX_FILES = 20000

SECRET_NAME = re.compile(
    r"^(\.env(\..*)?|.*\.env|\.envrc|.*\.(pem|key|p12|pfx|jks|keystore|ppk|secret|secrets)|id_(rsa|dsa|ecdsa|ed25519).*|"
    r"credentials(\..*)?|secrets\..*|\.netrc|\.pgpass|\.git-credentials|.*\.tfvars|.*\.tfvars\.json|.*\.tfstate(\..*)?|"
    r"tfplan|.*\.tfplan|terraform\.tfstate.*)$",
    re.IGNORECASE,
)
PHASE5_NAME = re.compile(r"(gold|label|ballot|^return|[-_.]return|(^|[-_.])pool([-_.]|$))", re.IGNORECASE)
SAFE_NAME = re.compile(r"^[A-Za-z0-9._+=@,-]{1,255}$")
REFUSED_SEGMENTS = {".terraform", ".aws", ".ssh", ".gnupg", "secrets", ".secrets", "raw", "private", "pool", ".git"}


def _repo_rules(rel):
    """The repository allowlist on a repository-relative path; None when allowed."""
    if not any((rel + "/").startswith(a) for a in ALLOWED_REPO_ROOTS):
        return "OUT_OF_ALLOWLIST"
    if rel.startswith("docs/agent-runs/phase-05"):
        return "PHASE5_EVALUATION"
    return refused_reason(rel)


def _resolve(base, rel):
    """Joins rel below base (a real directory path, no links in it) and checks EVERY component
    below base with lstat. Returns (full, None) or (None, reason). A component that does not
    exist ends the component check (the caller reports the item MISSING)."""
    cur = base
    for seg in rel.split("/"):
        cur = os.path.join(cur, seg)
        try:
            st = os.lstat(cur)
        except (FileNotFoundError, NotADirectoryError):
            break
        except OSError:
            return None, "UNREADABLE"
        if stat.S_ISLNK(st.st_mode):
            return None, "SYMLINK"
    full = os.path.join(base, rel)
    real = os.path.realpath(full)
    if real != full or not real.startswith(base + "/"):
        return None, "ESCAPES_ROOT"
    return full, None


def classify(rel_or_abs, root, evidence_root):
    """Returns (absolute path, None) or (None, reason). No filesystem write, no link followed.
    root and evidence_root are real paths (plan() resolves them). F-4: every component below the
    allowed root is lstat-checked, the resolved path is checked again against the allowlist,
    and the refusal rules apply to every segment of the resolved relative path."""
    p = rel_or_abs
    if not isinstance(p, str) or not p or "\n" in p or any(c in p for c in "*?[]{}"):
        return None, "BAD_PATH"
    if p.startswith("/"):
        full = os.path.normpath(p)
        if full != p.rstrip("/"):
            return None, "PATH_TRAVERSAL"
        if evidence_root is None:
            return None, "OUT_OF_ALLOWLIST"
        if not full.startswith(evidence_root + "/"):
            return None, "OUT_OF_ALLOWLIST"
        base, rel = evidence_root, os.path.relpath(full, evidence_root)
        reason = refused_reason(rel)
    else:
        try:
            L.safe_repo_relative(p.rstrip("/"), "item path")
        except L.Refusal as r:
            return None, r.reason
        base, rel = root, p.rstrip("/")
        reason = _repo_rules(rel)
    if reason:
        return None, reason
    full, reason = _resolve(base, rel)
    if reason:
        return None, reason
    # Checked again on the resolved path (equal to the joined path once no link was found).
    rel_real = os.path.relpath(os.path.realpath(full), base)
    reason = _repo_rules(rel_real) if base == root else refused_reason(rel_real)
    if reason:
        return None, reason
    return full, None


def refused_reason(rel):
    """The refusal rules, applied to EVERY segment of a relative path (F-4)."""
    parts = [s for s in rel.split("/") if s]
    low = [s.lower() for s in parts]
    if "datasets" in low:
        return "DATASET_DATA"
    if "phase-05" in low:
        return "PHASE5_EVALUATION"
    for s in low:
        if s in REFUSED_SEGMENTS:
            return "REFUSED_SEGMENT"
    for s in parts:
        if SECRET_NAME.match(s):
            return "SECRET_OR_STATE"
    for s in parts:
        if PHASE5_NAME.search(s):
            return "PHASE5_EVALUATION"
    return None


def _walk(full, rel_prefix, base, out, refused, item_id):
    """Walks an item below its allowed real root `base` without following links."""
    st = os.lstat(full)
    if stat.S_ISLNK(st.st_mode):
        refused.append({"itemId": item_id, "path": full, "reason": "SYMLINK"})
        return
    real = os.path.realpath(full)
    if real != full or not real.startswith(base + "/"):
        refused.append({"itemId": item_id, "path": full, "reason": "ESCAPES_ROOT"})
        return
    if stat.S_ISDIR(st.st_mode):
        for name in sorted(os.listdir(full)):
            child = os.path.join(full, name)
            reason = refused_reason(name) or (None if SAFE_NAME.match(name) else "UNSAFE_NAME")
            if reason:
                refused.append({"itemId": item_id, "path": child, "reason": reason})
                continue
            _walk(child, rel_prefix + "/" + name if rel_prefix else name, base, out, refused, item_id)
        return
    if not stat.S_ISREG(st.st_mode):
        refused.append({"itemId": item_id, "path": full, "reason": "NOT_REGULAR_FILE"})
        return
    if st.st_size > MAX_FILE:
        refused.append({"itemId": item_id, "path": full, "reason": "FILE_TOO_LARGE"})
        return
    out.append({"itemId": item_id, "source": full, "dest": "files/%s/%s" % (item_id, rel_prefix or os.path.basename(full)), "sizeBytes": st.st_size, "sha256": L.sha256_file(full)})


def plan(spec, root, evidence_root):
    L.expect_keys(spec, "spec", ("schemaVersion", "archiveName", "evidenceLabel", "items"))
    if spec["schemaVersion"] != SCHEMA:
        L.fail(L.EX_REFUSED, "WRONG_SCHEMA", "schemaVersion must be %s" % SCHEMA)
    L.expect_str(spec["archiveName"], "archiveName", ITEM_ID, 64)
    if spec["evidenceLabel"] not in L.LABELS:
        L.fail(L.EX_REFUSED, "BAD_VALUE", "evidenceLabel must be one of %s" % ", ".join(L.LABELS))
    root = os.path.realpath(root)
    if evidence_root is not None:
        evidence_root = os.path.realpath(evidence_root)
        if evidence_root == "/" or evidence_root == root or root.startswith(evidence_root + "/"):
            L.fail(L.EX_REFUSED, "BAD_EVIDENCE_ROOT", "the evidence root must not contain the repository")
        # F-4: an evidence root inside the repository would bypass the repository allowlist.
        if evidence_root.startswith(root + "/") and _repo_rules(os.path.relpath(evidence_root, root)):
            L.fail(L.EX_REFUSED, "BAD_EVIDENCE_ROOT", "an evidence root inside the repository must lie under target/, reports/ or docs/agent-runs/ and pass the exclusions")
    files, missing, refused, seen = [], [], [], set()
    for i, it in enumerate(L.expect_list(spec["items"], "items", 1, 500)):
        where = "items[%d]" % i
        L.expect_keys(it, where, ("id", "class", "path", "required"))
        L.expect_str(it["id"], where + ".id", ITEM_ID, 64)
        if it["id"] in seen:
            L.fail(L.EX_REFUSED, "DUPLICATE_ITEM", "item id %s appears twice" % it["id"])
        seen.add(it["id"])
        if it["class"] not in CLASSES:
            L.fail(L.EX_REFUSED, "BAD_VALUE", "%s.class is not an allowlisted class" % where)
        L.expect_bool(it["required"], where + ".required")
        full, reason = classify(it["path"], root, evidence_root)
        if reason:
            refused.append({"itemId": it["id"], "path": it["path"], "reason": reason})
            continue
        if not os.path.lexists(full):
            missing.append({"itemId": it["id"], "path": it["path"], "required": it["required"], "class": it["class"]})
            continue
        _walk(full, "", evidence_root if it["path"].startswith("/") else root, files, refused, it["id"])
    total = sum(f["sizeBytes"] for f in files)
    if len(files) > MAX_FILES or total > MAX_TOTAL:
        L.fail(L.EX_REFUSED, "ARCHIVE_TOO_LARGE", "the archive exceeds %d files or %d bytes" % (MAX_FILES, MAX_TOTAL))
    return {
        "schemaVersion": "scholarchain-archive-plan-v1",
        "archiveName": spec["archiveName"],
        "evidenceLabel": spec["evidenceLabel"],
        "files": files,
        "missing": missing,
        "refused": refused,
        "verdict": "REFUSED" if refused else ("INCOMPLETE" if any(m["required"] for m in missing) else "COMPLETE"),
    }


def provenance(a):
    p = L.load_json(a.need("plan"), "archive plan", 64 * 1024 * 1024)
    label = a.need("label")
    if label not in L.LABELS:
        L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--label is not a known label")
    L.parse_ts(a.need("created-at"), "--created-at")
    return {
        "schemaVersion": "scholarchain-archive-provenance-v1",
        "evidenceLabel": label,
        "archiveId": L.expect_str(a.need("archive-id"), "--archive-id", ARCHIVE_ID, 40),
        "archiveName": p.get("archiveName"),
        "sourceCommit": L.expect_str(a.need("commit"), "--commit", L.SHA40, 40),
        "sourceDirty": L.bool_arg(a.need("dirty"), "--dirty"),
        "createdAt": a.need("created-at"),
        "files": [{"itemId": f["itemId"], "dest": f["dest"], "source": f["source"], "sizeBytes": f["sizeBytes"], "sha256": f["sha256"]} for f in p.get("files", [])],
        "missing": p.get("missing", []),
    }


def _listing(d):
    out = []
    for base, dirs, names in os.walk(d, followlinks=False):
        for n in dirs + names:
            full = os.path.join(base, n)
            if os.path.islink(full):
                L.fail(L.EX_GATE, "SYMLINK_IN_ARCHIVE", full)
        for n in names:
            out.append(os.path.relpath(os.path.join(base, n), d))
    return sorted(out)


def sums(d, label):
    lines = ["# evidence-label: %s" % label, "# scholarchain archive checksums (sha256)"]
    for rel in _listing(d):
        if rel == "SHA256SUMS":
            continue
        if not (rel.startswith("files/") or rel in ("PROVENANCE.json", "ARCHIVE.txt")):
            L.fail(L.EX_GATE, "UNEXPECTED_FILE", rel)
        lines.append("%s  %s" % (L.sha256_file(os.path.join(d, rel)), rel))
    return "\n".join(lines) + "\n"


def verify(d):
    sums_path = os.path.join(d, "SHA256SUMS")
    text = L.read_bytes(sums_path, 64 * 1024 * 1024, "SHA256SUMS").decode("utf-8")
    listed = {}
    for line in text.splitlines():
        if not line or line.startswith("#"):
            continue
        m = re.match(r"^([0-9a-f]{64})  (.+)$", line)
        if not m:
            L.fail(L.EX_GATE, "MALFORMED_SUMS", line[:80])
        L.safe_repo_relative(m.group(2), "SHA256SUMS entry")
        listed[m.group(2)] = m.group(1)
    actual = [r for r in _listing(d) if r != "SHA256SUMS"]
    problems = []
    for rel in actual:
        if rel not in listed:
            problems.append("EXTRA %s" % rel)
    for rel, want in listed.items():
        full = os.path.join(d, rel)
        if not os.path.isfile(full):
            problems.append("MISSING %s" % rel)
        elif L.sha256_file(full) != want:
            problems.append("MISMATCH %s" % rel)
    problems += _provenance_problems(d, listed)
    return len(listed), problems


def _provenance_problems(d, listed):
    """S-7: PROVENANCE.json (hashes taken at plan time from the sources) against SHA256SUMS
    (hashes of the copies). Returns problem strings; never raises for a bad provenance file."""
    path = os.path.join(d, "PROVENANCE.json")
    if "PROVENANCE.json" not in listed:
        return ["PROVENANCE_NOT_LISTED PROVENANCE.json"]
    try:
        prov = L.load_json(path, "PROVENANCE.json", 64 * 1024 * 1024)
    except L.Refusal as r:
        return ["PROVENANCE_UNREADABLE %s" % r.reason]
    entries = prov.get("files") if isinstance(prov, dict) else None
    if not isinstance(entries, list):
        return ["PROVENANCE_UNREADABLE files"]
    problems, seen = [], set()
    for e in entries:
        dest = e.get("dest") if isinstance(e, dict) else None
        want = e.get("sha256") if isinstance(e, dict) else None
        if not isinstance(dest, str) or not isinstance(want, str):
            problems.append("PROVENANCE_UNREADABLE entry")
            continue
        seen.add(dest)
        if dest not in listed:
            problems.append("PROVENANCE_UNLISTED %s" % dest[:200])
        elif listed[dest] != want:
            problems.append("PROVENANCE_MISMATCH %s" % dest[:200])
    for rel in listed:
        if rel.startswith("files/") and rel not in seen:
            problems.append("NOT_IN_PROVENANCE %s" % rel)
    return problems


def main(argv):
    if not argv or argv[0] in ("-h", "--help"):
        sys.stdout.write(__doc__)
        return L.EX_OK if argv else L.EX_USAGE
    cmd, rest = argv[0], argv[1:]
    if cmd == "plan":
        a = L.Args(rest, ("spec", "repo-root", "evidence-root"))
        p = plan(L.load_json(a.need("spec"), "archive spec", 1024 * 1024), a.need("repo-root"), a.get("evidence-root"))
        L.dump_json(p)
        return L.EX_REFUSED if p["refused"] else L.EX_OK
    if cmd == "copy-list":
        a = L.Args(rest, ("plan",))
        p = L.load_json(a.need("plan"), "archive plan", 64 * 1024 * 1024)
        if p.get("refused"):
            L.fail(L.EX_REFUSED, "PLAN_HAS_REFUSALS", "a refused plan is never copied")
        out = sys.stdout.buffer
        for f in p.get("files", []):
            L.safe_repo_relative(f["dest"], "dest")
            if not f["dest"].startswith("files/"):
                L.fail(L.EX_REFUSED, "BAD_PATH", "dest must be under files/")
            out.write(f["source"].encode("utf-8") + b"\0" + f["dest"].encode("utf-8") + b"\0")
        out.flush()
        return L.EX_OK
    if cmd == "report":
        a = L.Args(rest, ("plan",))
        p = L.load_json(a.need("plan"), "archive plan", 64 * 1024 * 1024)
        for m in p.get("missing", []):
            sys.stdout.write("MISSING item=%s class=%s required=%s path=%s\n" % (m["itemId"], m["class"], str(m["required"]).lower(), m["path"]))
        for r in p.get("refused", []):
            sys.stdout.write("REFUSED item=%s reason=%s path=%s\n" % (r["itemId"], r["reason"], r["path"]))
        req_missing = sum(1 for m in p.get("missing", []) if m["required"])
        label = p.get("evidenceLabel")
        if label not in L.LABELS:
            L.fail(L.EX_REFUSED, "BAD_VALUE", "the plan has no known evidence label")
        L.emit(p.get("verdict", "FAIL"), [("FILES", len(p.get("files", []))), ("MISSING_REQUIRED", req_missing), ("REFUSED", len(p.get("refused", []))), ("LABEL", label)])
        return L.EX_OK
    if cmd == "provenance":
        a = L.Args(rest, ("plan", "archive-id", "commit", "dirty", "created-at", "label"))
        L.dump_json(provenance(a))
        return L.EX_OK
    if cmd == "sums":
        a = L.Args(rest, ("dir", "label"))
        if a.need("label") not in L.LABELS:
            L.fail(L.EX_USAGE, "BAD_ARGUMENT", "--label is not a known label")
        sys.stdout.write(sums(a.need("dir"), a.need("label")))
        return L.EX_OK
    if cmd == "verify":
        a = L.Args(rest, ("dir",))
        n, problems = verify(a.need("dir"))
        for p in problems:
            sys.stdout.write("PROBLEM=%s\n" % p)
        L.emit("VERIFIED" if not problems else "FAIL", [("CHECKED", n), ("PROBLEMS", len(problems))])
        return L.EX_OK if not problems else L.EX_GATE
    L.fail(L.EX_USAGE, "BAD_ARGUMENT", "unknown subcommand %s" % cmd)


if __name__ == "__main__":
    L.main_guard(main)
