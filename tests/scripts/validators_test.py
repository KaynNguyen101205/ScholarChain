#!/usr/bin/env python3
"""validators_test.py: direct tests of the pure validators under scripts/lib/ (WO-P13-T1).

Owner: test-engineer. Called by tests/scripts/run.sh as
    python3 -I -B tests/scripts/validators_test.py <repo root> <work dir>
Every validator is run as its own process, `python3 -I -B scripts/lib/<name>.py ...`, with an
environment of PATH=/usr/bin:/bin, HOME and TMPDIR inside the work dir, and nothing else. All
inputs are synthetic and written under the work dir. No operator entry point is invoked (HD-1);
the decisions behind them are tested here, through the validators only.

Output: one line per case, `PASS <id> <description>` or `FAIL <id> <description>` followed by
indented detail lines. Exit 0 when every case passed, 1 otherwise.
"""

import hashlib
import json
import os
import re
import subprocess
import sys
from datetime import datetime, timedelta, timezone

sys.dont_write_bytecode = True

ROOT = os.path.realpath(sys.argv[1])
WORK = os.path.realpath(sys.argv[2])
LIB = os.path.join(ROOT, "scripts", "lib")
V = os.path.join(WORK, "v")
for d in (V, os.path.join(WORK, "home"), os.path.join(WORK, "tmp")):
    os.makedirs(d, exist_ok=True)
ENV = {"PATH": "/usr/bin:/bin", "HOME": os.path.join(WORK, "home"), "TMPDIR": os.path.join(WORK, "tmp")}
FIXTURE = os.path.join(ROOT, "tests", "scripts", "fixtures", "smoke-data-p10-fixture.json")
P10_REQUEST_SHA256 = "efe8a5b5e2a70527f26f0fb46e9c9ef93f2617e1cf99070c71f4d9ad49fa76fc"  # O4/http/3.request

COUNTS = {"PASS": 0, "FAIL": 0}

# WO-P13-T1R2 (F-1): the recordDigest is computed by an independent implementation of the contract
# (tests/scripts/lib/rdigest.py), never by approval.py. Every sealed evidence file quotes THIS value,
# so every positive approval case also proves that the validator's digest equals the independent one.
import importlib.util as _ilu

_rd_spec = _ilu.spec_from_file_location("t_rdigest", os.path.join(ROOT, "tests", "scripts", "lib", "rdigest.py"))
RD = _ilu.module_from_spec(_rd_spec)
_rd_spec.loader.exec_module(RD)
NOW = datetime.now(timezone.utc).replace(microsecond=0)


def ts(dt):
    return dt.strftime("%Y-%m-%dT%H:%M:%SZ")


def sha(data):
    return hashlib.sha256(data).hexdigest()


def blob(data):
    return hashlib.sha1(b"blob %d\0" % len(data) + data).hexdigest()


def write(name, content, mode=None):
    path = os.path.join(V, name)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    if os.path.lexists(path):
        os.unlink(path)
    data = content if isinstance(content, bytes) else (content if isinstance(content, str) else json.dumps(content, indent=1)).encode("utf-8")
    with open(path, "wb") as f:
        f.write(data)
    if mode is not None:
        os.chmod(path, mode)
    return path


def run(validator, *args):
    p = subprocess.run(
        ["python3", "-I", "-B", os.path.join(LIB, validator + ".py")] + [str(a) for a in args],
        env=ENV,
        cwd=WORK,
        capture_output=True,
        timeout=120,
    )
    return p.returncode, p.stdout.decode("utf-8", "replace"), p.stderr.decode("utf-8", "replace")


def facts(out):
    f = {}
    for line in out.splitlines():
        if "=" in line:
            k, v = line.split("=", 1)
            f.setdefault(k, v)
    return f


def report(cid, desc, errs, detail=""):
    status = "PASS" if not errs else "FAIL"
    COUNTS[status] += 1
    print("%s %s %s" % (status, cid, desc))
    if errs:
        for e in errs:
            print("  failed: %s" % e)
        if detail:
            for line in detail.strip().splitlines()[:12]:
                print("  | %s" % line)
    sys.stdout.flush()


def case(cid, desc, validator, args, rc, reason=None, verdict=None, has=(), lacks=(), check=None):
    """Runs one validator call and compares exit code, REASON, VERDICT and output text."""
    code, out, err = run(validator, *args)
    f = facts(out)
    errs = []
    if code != rc:
        errs.append("exit %d, expected %d" % (code, rc))
    if reason is not None and f.get("REASON") != reason:
        errs.append("REASON=%s, expected %s" % (f.get("REASON"), reason))
    if verdict is not None and f.get("VERDICT") != verdict:
        errs.append("VERDICT=%s, expected %s" % (f.get("VERDICT"), verdict))
    for pat in has:
        if not re.search(pat, out, re.M):
            errs.append("stdout lacks /%s/" % pat)
    for pat in lacks:
        if re.search(pat, out + err, re.M):
            errs.append("output contains forbidden /%s/" % pat)
    if check is not None:
        try:
            problem = check(code, out, err)
        except Exception as e:  # a crash in the check is a failure, not a pass
            problem = "check raised %r" % e
        if problem:
            errs.append(problem)
    report(cid, desc, errs, out + err)


# ======================================================================== approval.py (HD-3)

HEAD = "3f1c2d4e5a6b7c8d9e0f1a2b3c4d5e6f7a8b9c0d"
OTHER_COMMIT = "0123456789abcdef0123456789abcdef01234567"
PLAN_SHA = sha(b"synthetic binary plan for tests")
# Direct approval.py checks only. Gate cases bind the SHA-256 of the real plan-meta bytes they pass.
PLAN_META_SHA = sha(b"synthetic plan meta for tests")
PKG_SHA = sha(b"synthetic package manifest for tests")
ACCOUNT, REGION, ENVN = "111122223333", "us-east-1", "dev"
REPO = os.path.join(WORK, "fakerepo")
EVIDENCE_REL = "docs/agent-runs/phase-13/approvals/apr-t1-deploy-0001.md"


def evidence_text(approval_id, commit, hashes, digest=None):
    return ("# LOCAL_FIXTURE synthetic approval evidence (test only)\n\napprovalId: %s\nsourceCommit: %s\n%s\n%s"
            % (approval_id, commit, "\n".join("hash: %s" % h for h in hashes), "recordDigest: %s\n" % digest if digest else "")).encode("utf-8")


def ev_bytes(rec, omit=(), digest=None):
    """The synthetic human evidence for rec (WO-P13-T1R2): it quotes approvalId, sourceCommit, every
    bindings hash, and the recordDigest computed INDEPENDENTLY (rdigest.py). omit names quoted values
    to leave out (a bindings key, or "recordDigest"); digest replaces the quoted digest."""
    hashes = [v for k, v in rec["bindings"].items() if k != "sourceCommit" and k not in omit]
    d = None if "recordDigest" in omit else (digest or RD.digest(rec))
    return evidence_text(rec["approvalId"], rec["bindings"]["sourceCommit"], hashes, d)


def set_ev(rec, rel, data):
    rec["provenance"]["evidence"] = {"kind": "committed-human-record", "path": rel, "sha256": sha(data), "gitBlob": blob(data)}
    return rec


def file_sha(path):
    with open(path, "rb") as f:
        return sha(f.read())


def put_evidence(rel, data):
    full = os.path.join(REPO, rel)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    with open(full, "wb") as f:
        f.write(data)
    return full


EV_DATA = evidence_text("apr-t1-deploy-0001", HEAD, [PLAN_SHA, PKG_SHA])
EV_FILE = put_evidence(EVIDENCE_REL, EV_DATA)


def seal(rec, rel=None, **kw):
    """Writes rec's evidence (ev_bytes) into the fake repository and points rec at it. Returns rec.
    provenance.evidence is outside the digest, so sealing never changes the digest it quotes."""
    data = ev_bytes(rec, **kw)
    rel = rel or "docs/agent-runs/phase-13/approvals/ev-%s.md" % sha(data)[:16]
    put_evidence(rel, data)
    return set_ev(rec, rel, data)


def _apply(rec, path, value):
    cur = rec
    keys = path.split("__")
    for k in keys[:-1]:
        cur = cur[k]
    if value is DELETE:
        del cur[keys[-1]]
    else:
        cur[keys[-1]] = value


def approval(action="deploy", sealed=True, **over):
    """A valid record. Overrides outside provenance.evidence apply first; then (sealed=True) the
    evidence quoting the record's digest is written; then provenance.evidence overrides apply, so a
    case about a wrong evidence field still meets evidence that quotes everything else."""
    bindings = {"sourceCommit": HEAD}
    if action == "deploy":
        bindings.update({"planSha256": PLAN_SHA, "planMetaSha256": PLAN_META_SHA, "packageManifestSha256": PKG_SHA})
    rec = {
        "schemaVersion": "scholarchain-approval-v1",
        "approvalId": "apr-t1-deploy-0001",
        "action": action,
        "context": {"environment": ENVN, "accountId": ACCOUNT, "region": REGION},
        "bindings": bindings,
        "scope": {"targets": [ENVN]},
        "costBounds": {"maxUsd": 10, "maxDurationMinutes": 60},
        "provenance": {
            "approver": {"identity": "Human Owner", "role": "human-project-owner"},
            "approvedAt": ts(NOW - timedelta(hours=1)),
            "expiresAt": ts(NOW + timedelta(hours=23)),
            "evidence": {"kind": "committed-human-record", "path": EVIDENCE_REL, "sha256": sha(EV_DATA), "gitBlob": blob(EV_DATA)},
        },
    }
    later = [(k, v) for k, v in over.items() if k.startswith("provenance__evidence")]
    for path, value in over.items():
        if not path.startswith("provenance__evidence"):
            _apply(rec, path, value)
    if sealed:
        seal(rec)
    for path, value in later:
        _apply(rec, path, value)
    return rec


DELETE = object()


def ap_args(record_path, **o):
    args = [
        "validate", "--record", record_path, "--action", o.get("action", "deploy"), "--head", o.get("head", HEAD),
        "--now", o.get("now", ts(NOW)), "--env", o.get("env", ENVN), "--account", o.get("account", ACCOUNT),
        "--region", o.get("region", REGION), "--repo-root", REPO, "--evidence-file", o.get("evidence_file", EV_FILE),
        "--evidence-head-blob", o.get("head_blob", blob(EV_DATA)),
    ]
    if o.get("plan", PLAN_SHA):
        args += ["--plan-sha256", o.get("plan", PLAN_SHA)]
    if o.get("meta", PLAN_META_SHA):
        args += ["--plan-meta-sha256", o.get("meta", PLAN_META_SHA)]
    if o.get("pkg", PKG_SHA):
        args += ["--package-manifest-sha256", o.get("pkg", PKG_SHA)]
    for t in o.get("targets", [ENVN]):
        args += ["--target", t]
    return args + list(o.get("extra", ()))


def ev_defaults(rec, o):
    """Defaults --evidence-file and --evidence-head-blob to the record's own evidence file and the
    blob ID of its bytes (what Git would report at HEAD), unless the case sets them."""
    try:
        full = os.path.join(REPO, rec["provenance"]["evidence"]["path"])
        with open(full, "rb") as f:
            data = f.read()
    except (KeyError, TypeError, OSError):
        return o
    o = dict(o)
    o.setdefault("evidence_file", full)
    o.setdefault("head_blob", blob(data))
    return o


def ap_case(cid, desc, rec, rc, reason=None, name=None, has=(), lacks=(), check=None, **o):
    path = write("approval/%s.json" % (name or cid), rec)
    case(cid, desc, "approval", ap_args(path, **ev_defaults(rec, o)), rc, reason, has=has, lacks=lacks, check=check)


def err_has(text):
    """A check: the diagnostic (stderr) names text, so a shared REASON word is pinned to its cause."""
    return lambda code, out, err: None if text in err else "stderr does not name %s" % text


ap_case("V-AP-01", "approval.py: a well-formed, bound, unexpired deploy record validates", approval(), 0)
r = approval()
r["approved"] = True
ap_case("V-AP-02", "approval.py: an otherwise valid record plus {\"approved\": true} is SELF_ASSERTED_BOOLEAN", r, 4, "SELF_ASSERTED_BOOLEAN")
ap_case("V-AP-03", "approval.py: the bare record {\"approved\": true} is SELF_ASSERTED_BOOLEAN", {"approved": True}, 4, "SELF_ASSERTED_BOOLEAN")
r = approval()
r["approved"] = "yes"
ap_case("V-AP-04", "approval.py: an 'approved' key holding a string is still SELF_ASSERTED_BOOLEAN", r, 4, "SELF_ASSERTED_BOOLEAN")
r = approval()
r["provenance"]["approver"]["verified"] = True
ap_case("V-AP-05", "approval.py: a nested boolean anywhere in the record is SELF_ASSERTED_BOOLEAN", r, 4, "SELF_ASSERTED_BOOLEAN")
r = approval()
r["Force"] = "1"
ap_case("V-AP-06", "approval.py: a 'Force' key (any case) is SELF_ASSERTED_BOOLEAN", r, 4, "SELF_ASSERTED_BOOLEAN")
ap_case("V-AP-07", "approval.py: an expired approval is refused", approval(provenance__approvedAt=ts(NOW - timedelta(hours=50)), provenance__expiresAt=ts(NOW - timedelta(hours=1))), 4, "APPROVAL_EXPIRED")
ap_case("V-AP-08", "approval.py: now == expiresAt counts as expired", approval(provenance__approvedAt=ts(NOW - timedelta(hours=2)), provenance__expiresAt=ts(NOW)), 4, "APPROVAL_EXPIRED")
ap_case("V-AP-09", "approval.py: approvedAt one hour in the future is refused", approval(provenance__approvedAt=ts(NOW + timedelta(hours=1)), provenance__expiresAt=ts(NOW + timedelta(hours=2))), 4, "APPROVED_IN_FUTURE")
ap_case("V-AP-10", "approval.py: approvedAt within the 300 s clock-skew allowance is accepted", approval(provenance__approvedAt=ts(NOW + timedelta(seconds=240)), provenance__expiresAt=ts(NOW + timedelta(hours=2))), 0)
ap_case("V-AP-11", "approval.py: a validity window longer than 72 h is refused", approval(provenance__approvedAt=ts(NOW - timedelta(hours=1)), provenance__expiresAt=ts(NOW + timedelta(hours=72))), 4, "BAD_VALIDITY")
ap_case("V-AP-12", "approval.py: wrong account is refused", approval(), 4, "CONTEXT_MISMATCH", name="acct", account="999988887777")
ap_case("V-AP-13", "approval.py: wrong Region is refused", approval(), 4, "CONTEXT_MISMATCH", name="region", region="eu-west-1")
ap_case("V-AP-14", "approval.py: wrong environment is refused", approval(), 4, "CONTEXT_MISMATCH", name="env", env="prod")
ap_case("V-AP-15", "approval.py: plan SHA-256 differing from the bound one is refused", approval(), 4, "DIGEST_MISMATCH", name="plan", plan=sha(b"another plan"))
ap_case("V-AP-16", "approval.py: package-manifest SHA-256 differing from the bound one is refused", approval(), 4, "DIGEST_MISMATCH", name="pkg", pkg=sha(b"another manifest"))
r = approval()
r["note"] = "extra"
ap_case("V-AP-17", "approval.py: an unknown top-level key is refused", r, 4, "UNKNOWN_KEY")
r = approval()
r["context"]["profile"] = "admin"
ap_case("V-AP-18", "approval.py: an unknown nested key is refused", r, 4, "UNKNOWN_KEY")
ap_case("V-AP-19", "approval.py: costBounds.maxUsd 25.01 (> project ceiling 25) is refused", approval(costBounds__maxUsd=25.01), 4, "BAD_VALUE")
ap_case("V-AP-20", "approval.py: costBounds.maxUsd 26 is refused", approval(costBounds__maxUsd=26), 4, "BAD_VALUE")
ap_case("V-AP-21", "approval.py: costBounds.maxUsd exactly 25 is accepted", approval(costBounds__maxUsd=25), 0)
ap_case("V-AP-22", "approval.py: a negative maxUsd is refused", approval(costBounds__maxUsd=-1), 4, "BAD_VALUE")
ap_case("V-AP-23", "approval.py: maxCapacity.ecsTasks above 20 is refused", approval(costBounds__maxCapacity={"ecsTasks": 21}), 4, "BAD_VALUE")
ap_case("V-AP-24", "approval.py: a deploy record used for another action is refused", approval(), 4, "WRONG_ACTION", name="action", action="experiment", plan=None, meta=None, pkg=None)
ap_case("V-AP-25", "approval.py: sourceCommit differing from HEAD is refused", approval(), 4, "COMMIT_MISMATCH", name="commit", head=OTHER_COMMIT)
r = approval()
r["bindings"]["inventorySha256"] = PLAN_SHA
ap_case("V-AP-26", "approval.py: a binding the action does not use is refused", r, 4, "UNUSED_BINDING")
r = approval()
del r["bindings"]["packageManifestSha256"]
ap_case("V-AP-27", "approval.py: a deploy record without the package binding is refused", r, 4, "MISSING_BINDING",
        check=err_has("bindings.packageManifestSha256"))
ap_case("V-AP-28", "approval.py: evidence SHA-256 differing from the record is refused", approval(provenance__evidence__sha256=sha(b"x")), 4, "EVIDENCE_HASH_MISMATCH")
ap_case("V-AP-29", "approval.py: evidence Git blob differing from the record is refused", approval(provenance__evidence__gitBlob="f" * 40), 4, "EVIDENCE_BLOB_MISMATCH")
ap_case("V-AP-30", "approval.py: evidence that differs from the blob at HEAD is refused", approval(), 4, "EVIDENCE_NOT_COMMITTED", name="headblob", head_blob="e" * 40)
# WO-P13-T1R2: the evidence quotes everything else (approval ID, commit, plan meta and package digests,
# recordDigest), so the plan SHA-256 is the only missing quotation.
r = approval()
noquote = ev_bytes(r, omit=("planSha256",))
put_evidence("docs/agent-runs/phase-13/approvals/noquote.md", noquote)
ap_case("V-AP-31", "approval.py: evidence that does not quote the plan SHA-256 is refused",
        set_ev(r, "docs/agent-runs/phase-13/approvals/noquote.md", noquote), 4, "EVIDENCE_DOES_NOT_QUOTE", check=err_has(PLAN_SHA))
ap_case("V-AP-32", "approval.py: evidence under docs/agent-runs/phase-05 is refused", approval(provenance__evidence__path="docs/agent-runs/phase-05/x.md"), 4, "PROTECTED_PATH")
ap_case("V-AP-33", "approval.py: evidence path with '..' is refused", approval(provenance__evidence__path="docs/agent-runs/../../etc/x.md"), 4, "PATH_TRAVERSAL")
ap_case("V-AP-34", "approval.py: a non-human approver role is refused", approval(provenance__approver={"identity": "infra-engineer", "role": "agent"}), 4, "BAD_VALUE")
txt = json.dumps(approval())
dup = txt.replace('"schemaVersion"', '"action": "deploy", "schemaVersion"', 1)
case("V-AP-35", "approval.py: a duplicate JSON key is refused", "approval", ap_args(write("approval/dup.json", dup)), 4, "DUPLICATE_KEY")
nan = txt.replace('"maxUsd": 10', '"maxUsd": NaN', 1)
case("V-AP-36", "approval.py: NaN is refused", "approval", ap_args(write("approval/nan.json", nan)), 4, "NON_FINITE_NUMBER")
ap_case("V-AP-37", "approval.py: a target set differing from scope.targets is refused", approval(), 4, "TARGET_SET_MISMATCH", name="targets", targets=["prod"])
good = write("approval/good-for-link.json", approval())
link = os.path.join(V, "approval", "link.json")
if os.path.lexists(link):
    os.unlink(link)
os.symlink(good, link)
case("V-AP-38", "approval.py: a symlinked record is refused", "approval", ap_args(link), 4, "INPUT_IS_SYMLINK")
other_ev = put_evidence("docs/agent-runs/phase-13/approvals/other.md", EV_DATA)
ap_case("V-AP-39", "approval.py: --evidence-file other than the record's evidence path is refused", approval(), 4, "EVIDENCE_PATH_MISMATCH", name="evpath", evidence_file=other_ev)
r = approval()
case("V-AP-40", "approval.py evidence-path: prints the record's repository-relative evidence path and the independently computed RECORD_DIGEST",
     "approval", ["evidence-path", "--record", write("approval/ep.json", r)], 0,
     has=(r"^EVIDENCE_PATH=" + re.escape(r["provenance"]["evidence"]["path"]) + "$", r"^RECORD_DIGEST=" + RD.digest(r) + "$"))
case("V-AP-41", "approval.py evidence-path: refuses {\"approved\": true} before reading anything else", "approval", ["evidence-path", "--record", write("approval/ep-bool.json", {"approved": True})], 4, "SELF_ASSERTED_BOOLEAN")


# ------------------------------------------------------------------------ HD-3 ancestry (WO-P13-T1R1)
# One disposable Git repository, built here inside the work dir (never this checkout):
#   P0 (README.txt)  ->  S (adds two notes under docs/agent-runs/phase-13/approvals/)
# Every ancestry case checks out a fresh branch at S (or at P0 for the non-descendant cases),
# commits its own change, and takes its facts from the REAL outputs of the two read-only commands
# scripts/lib/common.sh sc_approval_args runs:
#   git merge-base --is-ancestor S HEAD                      (exit 0 -> true, 1 -> false)
#   git diff-tree -r -z --no-renames --no-abbrev S HEAD      (raw bytes; an empty file when false)
# A case overrides a fact only when the case is about a wrong, forged or malformed fact.

HD3_DIR = os.path.join(WORK, "hd3-repo")
HD3_GENV = dict(ENV, GIT_CONFIG_NOSYSTEM="1", GIT_CONFIG_GLOBAL="/dev/null")
HD3_GITC = ["git", "-c", "user.name=sc-test", "-c", "user.email=sc-test@invalid", "-c", "commit.gpgsign=false", "-c", "core.hooksPath=/dev/null",
            "-c", "core.fileMode=true", "-c", "core.symlinks=true", "-c", "init.defaultBranch=main"]
HD3_PRE = "docs/agent-runs/phase-13/approvals/pre-existing.md"
HD3_OLD = "docs/agent-runs/phase-13/approvals/old-name.md"
DIFF_CMD = ("diff-tree", "-r", "-z", "--no-renames", "--no-abbrev")


def hgit(*a, ok=(0,)):
    p = subprocess.run(HD3_GITC + ["-C", HD3_DIR] + [str(x) for x in a], env=HD3_GENV, capture_output=True, timeout=60)
    if p.returncode not in ok:
        raise RuntimeError("git %s exited %d: %s" % (" ".join(str(x) for x in a), p.returncode, p.stderr.decode("utf-8", "replace").strip()[:300]))
    return p


def hgs(*a):
    return hgit(*a).stdout.decode("utf-8").strip()


def hd3_put(rel, data, mode=0o644):
    full = os.path.join(HD3_DIR, rel)
    os.makedirs(os.path.dirname(full) or HD3_DIR, exist_ok=True)
    if os.path.lexists(full):
        os.unlink(full)
    with open(full, "wb") as f:
        f.write(data)
    os.chmod(full, mode)
    hgit("add", "--", rel)
    return full


def hd3_link(rel, target):
    full = os.path.join(HD3_DIR, rel)
    os.makedirs(os.path.dirname(full), exist_ok=True)
    os.symlink(target, full)
    hgit("add", "--", rel)


def hd3_gitlink(rel, commit):
    hgit("update-index", "--add", "--cacheinfo", "160000,%s,%s" % (commit, rel))


def hd3_setup():
    os.makedirs(HD3_DIR, exist_ok=True)
    hgit("init", "-q")
    hd3_put("README.txt", b"reviewed source\n")
    hgit("commit", "-q", "-m", "P0")
    p0 = hgs("rev-parse", "HEAD")
    hd3_put(HD3_PRE, b"pre-existing note in the reviewed commit\n")
    hd3_put(HD3_OLD, b"old note in the reviewed commit\n")
    hgit("commit", "-q", "-m", "source S")
    return p0, hgs("rev-parse", "HEAD")


HD3_STATE = {}
try:
    HD3_STATE["p0"], HD3_STATE["s"] = hd3_setup()
except Exception as ex:  # a setup failure fails every case that needs the repository
    HD3_STATE["error"] = "hd3 repository setup failed: %r" % ex


def hd3_commit(name, base, mutate):
    """Checks out a fresh branch <name> at <base>, runs mutate() (which stages its own changes),
    commits, and returns the new HEAD."""
    hgit("checkout", "-q", "-f", "-B", name, base)
    hgit("clean", "-q", "-f", "-d")
    mutate()
    hgit("commit", "-q", "--allow-empty", "-m", name)
    return hgs("rev-parse", "HEAD")


def hd3_facts(source, head):
    """The facts exactly as common.sh sc_approval_args gathers them."""
    anc = hgit("merge-base", "--is-ancestor", source, head, ok=(0, 1)).returncode == 0
    diff = hgit(*(DIFF_CMD + (source, head))).stdout if anc else b""
    return anc, diff


def hd3_blob_at(head, rel):
    p = hgit("rev-parse", "--verify", "%s:%s" % (head, rel), ok=(0, 128))
    return p.stdout.decode().strip() if p.returncode == 0 else "0" * 40


def hd3_record(approval_id, source):
    """An unsealed deploy record bound to <source>. The caller writes ev_bytes(rec) into the hd3
    repository, commits it, then points the record at it with set_ev (WO-P13-T1R2)."""
    return approval(approvalId=approval_id, bindings__sourceCommit=source, sealed=False)


def hd3_validate_args(rec_path, head, rel, head_blob, ancestry=None):
    """approval.py validate arguments for a deploy record checked at <head> of the hd3 repository.
    ancestry: None (no facts) or (source, is-ancestor bool or raw word, diff file path)."""
    args = ["validate", "--record", rec_path, "--action", "deploy", "--head", head, "--now", ts(NOW), "--env", ENVN,
            "--account", ACCOUNT, "--region", REGION, "--repo-root", HD3_DIR, "--evidence-file", os.path.join(HD3_DIR, rel),
            "--evidence-head-blob", head_blob, "--plan-sha256", PLAN_SHA, "--plan-meta-sha256", PLAN_META_SHA,
            "--package-manifest-sha256", PKG_SHA, "--target", ENVN]
    if ancestry is not None:
        src, anc, diff_path = ancestry
        args += ["--ancestry-source", src, "--ancestry-is-ancestor", anc if isinstance(anc, str) else ("true" if anc else "false"), "--ancestry-diff", diff_path]
    return args


def v_ap_42():
    """The natural HD-3 flow: S is the reviewed commit; the human evidence quoting S, the approval ID
    and the bound digests is committed in a child commit E; HEAD is E; the record binds S.
    (a) With the real read-only Git facts the record validates as an evidence-only descendant.
    (b) Without the facts it is still refused (COMMIT_MISMATCH), because a pure validator that
        sees only HEAD cannot tell this input from V-AP-25 (an unrelated HEAD)."""
    if "error" in HD3_STATE:
        return [HD3_STATE["error"]], ""
    s = HD3_STATE["s"]
    rel = "docs/agent-runs/phase-13/approvals/apr-t1-hd3-0001.md"
    rec = hd3_record("apr-t1-hd3-0001", s)
    data = ev_bytes(rec)
    e = hd3_commit("v-ap-42", s, lambda: hd3_put(rel, data))
    anc, diff = hd3_facts(s, e)
    errs, detail = [], []
    want_diff = b":000000 100644 " + b"0" * 40 + b" " + blob(data).encode() + b" A\0" + rel.encode() + b"\0"
    if not anc or diff != want_diff:
        errs.append("setup: the real facts are not the expected single evidence addition (is-ancestor=%s diff=%r)" % (anc, diff[:200]))
    diff_path = write("approval/hd3-v-ap-42.diff", diff)
    rec_path = write("approval/hd3-S.json", set_ev(rec, rel, data))
    head_blob = hd3_blob_at(e, rel)
    code, out, err = run("approval", *hd3_validate_args(rec_path, e, rel, head_blob, (s, anc, diff_path)))
    f = facts(out)
    detail.append("(a) with real facts -> exit %d VERDICT=%s HEAD_RELATION=%s REASON=%s" % (code, f.get("VERDICT"), f.get("HEAD_RELATION"), f.get("REASON")))
    if code != 0 or f.get("VERDICT") != "APPROVAL_VALID" or f.get("HEAD_RELATION") != "EVIDENCE_ONLY_DESCENDANT" or f.get("REVIEWED_COMMIT") != s:
        errs.append("(a) the record bound to S with the real ancestry facts did not validate as EVIDENCE_ONLY_DESCENDANT of S")
    if code == 0 and f.get("RECORD_DIGEST") != RD.digest(rec):
        errs.append("(a) RECORD_DIGEST %s differs from the independent digest %s" % (f.get("RECORD_DIGEST"), RD.digest(rec)))
    code2, out2, err2 = run("approval", *hd3_validate_args(rec_path, e, rel, head_blob))
    f2 = facts(out2)
    detail.append("(b) without facts -> exit %d REASON=%s" % (code2, f2.get("REASON")))
    if code2 != 4 or f2.get("REASON") != "COMMIT_MISMATCH":
        errs.append("(b) without ancestry facts HEAD != S must stay COMMIT_MISMATCH (exit 4)")
    return errs, "\n".join(detail) + "\n" + out + err + out2 + err2


try:
    v42_errs, v42_detail = v_ap_42()
except Exception as ex:  # setup failure is a test failure
    v42_errs, v42_detail = ["setup failed: %r" % ex], ""
# Revision rationale (WO-P13-T1R1, test-engineer): the T1 expectation was that the record validates
# with only --head, for sourceCommit S or E. With sourceCommit E it can never validate (the evidence
# cannot quote its own commit). With sourceCommit S and no facts, the input is identical to V-AP-25,
# which must be refused, so no pure validator can pass both. HD-3 realizability is therefore judged on
# the REAL facts the operator path gathers read-only: this repository's merge-base and diff-tree.
report("V-AP-42", "approval.py: human evidence committed in a child of the reviewed commit S validates with the real read-only Git ancestry facts "
       "and is refused without them (HD-3 realizability; revised WO-P13-T1R1: the T1 version supplied no facts, an input no pure validator can "
       "accept without also accepting V-AP-25)", v42_errs, v42_detail)


def an_case(cid, desc, rc, reason=None, mutate=None, base="s", ev_rel=None, anc=None, diff=None, diff_path=None, source=None,
            no_facts=False, edit_args=None, has=(), lacks=()):
    """One ancestry case on its own branch of the hd3 repository.
    mutate(rel, data) stages the child commit's change (default: add the evidence at rel, 100644).
    anc, diff (bytes, or f(real_diff, s, head)) and source (or f(s, head)) override a real fact;
    diff_path(written_path) replaces the diff file; edit_args(args) edits the argument list."""
    if "error" in HD3_STATE:
        report(cid, desc, [HD3_STATE["error"]])
        return
    s = HD3_STATE["s"]
    rel = ev_rel or "docs/agent-runs/phase-13/approvals/%s.md" % cid.lower()
    aid = "apr-t1r1-%s" % cid.lower()
    rec = hd3_record(aid, s)
    data = ev_bytes(rec)
    try:
        head = hd3_commit(cid.lower(), HD3_STATE[base], lambda: (mutate or (lambda r, d: hd3_put(r, d)))(rel, data))
        real_anc, real_diff = hd3_facts(s, head)
    except Exception as ex:
        report(cid, desc, ["setup failed: %r" % ex])
        return
    f_anc = real_anc if anc is None else anc
    f_diff = real_diff if diff is None else (diff(real_diff, s, head) if callable(diff) else diff)
    written = write("an/%s.diff" % cid, f_diff)
    dpath = diff_path(written) if diff_path is not None else written
    src = s if source is None else (source(s, head) if callable(source) else source)
    rec_path = write("an/%s.json" % cid, set_ev(rec, rel, data))
    args = hd3_validate_args(rec_path, head, rel, hd3_blob_at(head, rel), None if no_facts else (src, f_anc, dpath))
    if edit_args is not None:
        args = edit_args(args)
    case(cid, desc, "approval", args, rc, reason, has=tuple(h.replace("{S}", s) for h in has), lacks=lacks)


def raw_diff(a, b, *extra):
    return hgit(*(("diff-tree", "-r") + extra + (a, b))).stdout


def entry(src_mode, dst_mode, status, path, src_oid="0" * 40, dst_oid="e" * 40):
    return (":%s %s %s %s %s" % (src_mode, dst_mode, src_oid, dst_oid, status)).encode() + b"\0" + path + b"\0"


def drop_arg(name):
    def edit(args):
        i = args.index(name)
        return args[:i] + args[i + 2:]
    return edit


def set_arg(name, value):
    def edit(args):
        i = args.index(name)
        return args[:i + 1] + [value] + args[i + 2:]
    return edit


def an_symlink(written):
    link = written + ".link"
    if os.path.lexists(link):
        os.unlink(link)
    os.symlink(written, link)
    return link


UNREVIEWED = "HEAD_HAS_UNREVIEWED_CHANGES"
MALFORMED = "ANCESTRY_DIFF_MALFORMED"
EV_ONLY = (r"^HEAD_RELATION=EVIDENCE_ONLY_DESCENDANT$", r"^REVIEWED_COMMIT={S}$")

# -- accepted shapes (positive controls, so the refusals below are not vacuous)
an_case("V-AN-01", "ancestry: HEAD = S + an added 100644 evidence file only (real facts) is EVIDENCE_ONLY_DESCENDANT", 0, has=EV_ONLY)
an_case("V-AN-02", "ancestry: HEAD = S + the evidence path modified in place, 100644 on both sides (real facts) is accepted", 0, ev_rel=HD3_PRE, has=EV_ONLY)


def two_commits(rel, data):
    hd3_put(rel, b"draft of the human record\n")
    hgit("commit", "-q", "-m", "draft")
    hd3_put(rel, data)


an_case("V-AN-03", "ancestry: two evidence commits after S whose net diff is the evidence only are accepted (tree-level rule)", 0, mutate=two_commits, has=EV_ONLY)

# -- refused: anything but the record's own evidence file, as a regular 100644 file
an_case("V-AN-04", "ancestry: an extra non-evidence path in the diff (README.txt modified) is refused", 4, UNREVIEWED,
        mutate=lambda r, d: (hd3_put(r, d), hd3_put("README.txt", b"changed after review\n")))
an_case("V-AN-05", "ancestry: a second docs/agent-runs file (another approval's evidence path) in the diff is refused", 4, UNREVIEWED,
        mutate=lambda r, d: (hd3_put(r, d), hd3_put("docs/agent-runs/phase-13/approvals/another-approval.md", b"x\n")))
an_case("V-AN-06", "ancestry: the evidence added with mode 100755 is refused", 4, UNREVIEWED, mutate=lambda r, d: hd3_put(r, d, 0o755))
an_case("V-AN-07", "ancestry: the evidence path modified with a mode change 100644 -> 100755 is refused", 4, UNREVIEWED, ev_rel=HD3_PRE,
        mutate=lambda r, d: hd3_put(r, d, 0o755))


def rename_into(rel, data):
    os.makedirs(os.path.dirname(os.path.join(HD3_DIR, rel)), exist_ok=True)
    hgit("mv", "--", HD3_OLD, rel)
    hd3_put(rel, data)


an_case("V-AN-08", "ancestry: a rename of a reviewed file onto the evidence path (D + A under --no-renames) is refused", 4, UNREVIEWED, mutate=rename_into)
an_case("V-AN-09", "ancestry: a deletion of another reviewed file next to the evidence is refused", 4, UNREVIEWED,
        mutate=lambda r, d: (hd3_put(r, d), hgit("rm", "-q", "--", "README.txt")))
an_case("V-AN-10", "ancestry: a deletion of the evidence path itself is refused", 4, UNREVIEWED, ev_rel=HD3_PRE,
        mutate=lambda r, d: hgit("rm", "-q", "--", r))
an_case("V-AN-11", "ancestry: a symlink added next to the evidence (mode 120000) is refused", 4, UNREVIEWED,
        mutate=lambda r, d: (hd3_put(r, d), hd3_link("docs/agent-runs/phase-13/approvals/link.md", "../../../../README.txt")))
an_case("V-AN-12", "ancestry: the evidence path committed as a symlink (mode 120000) is refused", 4, UNREVIEWED,
        mutate=lambda r, d: hd3_link(r, "../../../../README.txt"))
an_case("V-AN-13", "ancestry: a submodule (gitlink, mode 160000) added next to the evidence is refused", 4, UNREVIEWED,
        mutate=lambda r, d: (hd3_put(r, d), hd3_gitlink("vendor/sub", HD3_STATE["s"])))
an_case("V-AN-14", "ancestry: the evidence path committed as a gitlink (mode 160000) is refused", 4, UNREVIEWED,
        mutate=lambda r, d: hd3_gitlink(r, HD3_STATE["s"]))
an_case("V-AN-15", "ancestry: a docs/agent-runs/phase-05 path added next to the evidence is refused", 4, UNREVIEWED,
        mutate=lambda r, d: (hd3_put(r, d), hd3_put("docs/agent-runs/phase-05/note.md", b"x\n")))
an_case("V-AN-16", "ancestry: evidence under docs/agent-runs/phase-05 stays PROTECTED_PATH even when the real diff touches only that path", 4,
        "PROTECTED_PATH", ev_rel="docs/agent-runs/phase-05/apr-t1r1-v-an-16.md")

# -- refused: facts that do not establish descent from S
an_case("V-AN-17", "ancestry: HEAD on a branch from P0 (not a descendant of S), real facts (is-ancestor false, empty diff) is NOT_A_DESCENDANT", 4,
        "NOT_A_DESCENDANT", base="p0")
an_case("V-AN-18", "ancestry: a non-descendant with a forged is-ancestor=true and the real diff-tree S..HEAD is refused (the diff shows S's files deleted)",
        4, UNREVIEWED, base="p0", anc=True, diff=lambda real, s, head: raw_diff(s, head, "-z", "--no-renames", "--no-abbrev"))
an_case("V-AN-19", "ancestry: an evidence-only diff with is-ancestor=false is NOT_A_DESCENDANT", 4, "NOT_A_DESCENDANT", anc=False)
an_case("V-AN-20", "ancestry: facts gathered about another source commit (P0) are ANCESTRY_FACTS_MISMATCH", 4, "ANCESTRY_FACTS_MISMATCH",
        source=lambda s, head: HD3_STATE["p0"])
an_case("V-AN-21", "ancestry: facts that name HEAD itself as the source are ANCESTRY_FACTS_MISMATCH", 4, "ANCESTRY_FACTS_MISMATCH",
        source=lambda s, head: head)
an_case("V-AN-22", "ancestry: the diff taken in the wrong direction (diff-tree HEAD S: the evidence deleted) is refused", 4, UNREVIEWED,
        diff=lambda real, s, head: raw_diff(head, s, "-z", "--no-renames", "--no-abbrev"))
# F-3 (WO-P13-T1R1, LOW, owner infra-engineer): facts that contradict each other must not pass.
# HEAD != S and the evidence quotes S, so the evidence cannot be in S's tree: the diff S..HEAD must
# carry the evidence path as A or M, and its new blob must be the --evidence-head-blob fact.
# WO-P13-T1R2 (reviewer S-5): both now pin the reason. Before, they passed on any exit 4, and with the
# F-2 contract change they passed vacuously on MISSING_BINDING (observed in the T1R2 baseline run).
an_case("V-AN-23", "ancestry: an EMPTY diff with is-ancestor=true while HEAD != S is refused (the evidence that quotes S cannot be in S, so "
        "an empty diff contradicts --evidence-head-blob)", 4, "ANCESTRY_FACTS_CONTRADICTORY", diff=b"")
an_case("V-AN-24", "ancestry: a diff whose evidence entry names a different new blob than --evidence-head-blob is refused (contradictory facts)", 4,
        "ANCESTRY_FACTS_CONTRADICTORY", diff=lambda real, s, head: real.replace(hd3_blob_at(head, "docs/agent-runs/phase-13/approvals/v-an-24.md").encode(), b"f" * 40))

# -- refused: malformed or unreadable diff facts
an_case("V-AN-25", "ancestry: a diff without its final NUL is ANCESTRY_DIFF_MALFORMED", 4, MALFORMED, diff=lambda real, s, head: real[:-1])
an_case("V-AN-26", "ancestry: a diff record header without its path is ANCESTRY_DIFF_MALFORMED", 4, MALFORMED,
        diff=lambda real, s, head: real.split(b"\0")[0] + b"\0")
an_case("V-AN-27", "ancestry: real diff-tree output with abbreviated object IDs (--abbrev=7) is ANCESTRY_DIFF_MALFORMED", 4, MALFORMED,
        diff=lambda real, s, head: raw_diff(s, head, "-z", "--no-renames", "--abbrev=7"))
an_case("V-AN-28", "ancestry: real diff-tree output without -z (tab and newline separated) is ANCESTRY_DIFF_MALFORMED", 4, MALFORMED,
        diff=lambda real, s, head: raw_diff(s, head, "--no-renames", "--no-abbrev"))
an_case("V-AN-29", "ancestry: a rename-format record (R100 with two paths) is ANCESTRY_DIFF_MALFORMED", 4, MALFORMED,
        diff=entry("100644", "100644", "R100", HD3_OLD.encode(), "a" * 40, "a" * 40)[:-1] + b"\0docs/agent-runs/phase-13/approvals/v-an-29.md\0")
an_case("V-AN-30", "ancestry: a record with an empty path is ANCESTRY_DIFF_MALFORMED", 4, MALFORMED, diff=entry("000000", "100644", "A", b""))
an_case("V-AN-31", "ancestry: a path that is not UTF-8 is ANCESTRY_DIFF_MALFORMED", 4, MALFORMED, diff=entry("000000", "100644", "A", b"docs/\xff.md"))
an_case("V-AN-32", "ancestry: plain text that is not diff-tree output is ANCESTRY_DIFF_MALFORMED", 4, MALFORMED, diff=b"looks fine to me\0")
an_case("V-AN-33", "ancestry: more than 1000 diff records is ANCESTRY_DIFF_MALFORMED", 4, MALFORMED,
        diff=lambda real, s, head: real * 1001)
an_case("V-AN-34", "ancestry: a diff file over 1 MiB is INPUT_TOO_LARGE", 4, "INPUT_TOO_LARGE",
        diff=lambda real, s, head: real + b"\0" * (1024 * 1024))
an_case("V-AN-35", "ancestry: a symlinked diff file is INPUT_IS_SYMLINK", 4, "INPUT_IS_SYMLINK", diff_path=an_symlink)
an_case("V-AN-36", "ancestry: a missing diff file is a usage error (exit 2)", 2, "INPUT_UNREADABLE", diff_path=lambda w: w + ".missing")
an_case("V-AN-37", "ancestry: two of the three ancestry arguments (no --ancestry-diff) is a usage error", 2, "BAD_ARGUMENT", edit_args=drop_arg("--ancestry-diff"))
an_case("V-AN-38", "ancestry: --ancestry-is-ancestor yes (not true|false) is a usage error", 2, "BAD_ARGUMENT", anc="yes")
an_case("V-AN-39", "ancestry: an empty --ancestry-source is a usage error", 2, "BAD_ARGUMENT", edit_args=set_arg("--ancestry-source", ""))
an_case("V-AN-40", "ancestry: an abbreviated --ancestry-source is refused", 4, "BAD_VALUE", source=lambda s, head: s[:12])

# ======================================================================== operator_gate.py

SUMMARY = {
    "schemaVersion": "scholarchain-plan-summary-v1", "verdict": "CHANGES", "detailedExitcode": 2, "consistency": "CONSISTENT",
    "terraformVersion": "1.9.8", "formatVersion": "1.2", "counts": {"add": 1, "change": 0, "destroy": 0, "replace": 0, "forget": 0},
    "outputChanges": 0, "iamChanges": [], "networkExposureChanges": [], "statefulReplacementsOrDeletions": [], "highCostResources": [],
    "ecsChanges": [], "humanReviewRequired": False,
}


def pkg_manifest(**over):
    m = {
        "schemaVersion": "scholarchain-package-manifest-v1", "evidenceLabel": "LOCAL_FIXTURE", "sourceCommit": HEAD, "dirty": False,
        "createdAt": ts(NOW - timedelta(minutes=30)), "builder": {"sbtAlias": "packageJobs", "pathQuery": "show <project>/assembly/assemblyOutputPath"},
        "artifacts": [
            {"name": "hadoop", "sbtProject": "hadoop", "scala": "3", "coreVariant": "core", "path": "modules/hadoop/target/h.jar", "sizeBytes": 10, "sha256": sha(b"h")},
            {"name": "sparkAnalytics", "sbtProject": "sparkAnalytics", "scala": "2.12", "coreVariant": "core212", "path": "modules/spark/target/s.jar", "sizeBytes": 11, "sha256": sha(b"s")},
        ],
        "serviceImage": {"status": "PENDING", "dependency": "D-12", "reason": "test", "localImageId": None, "tag": None, "registryDigest": None},
    }
    m.update(over)
    return m


def deploy_inputs(name, summary=None, meta_over=None, pkg=None):
    s_bytes = json.dumps(summary or SUMMARY).encode()
    s_path = write("gate/%s/plan-summary.json" % name, s_bytes)
    meta = {
        "schemaVersion": "scholarchain-plan-meta-v1", "evidenceLabel": "REAL_INTEGRATED", "planSha256": PLAN_SHA, "summarySha256": sha(s_bytes),
        "sourceCommit": HEAD, "dirty": False, "environment": ENVN, "accountId": ACCOUNT, "region": REGION,
        "createdAt": ts(NOW - timedelta(minutes=10)), "detailedExitcode": (summary or SUMMARY)["detailedExitcode"], "terraformVersion": "1.9.8",
    }
    meta.update(meta_over or {})
    m_path = write("gate/%s/plan-meta.json" % name, meta)
    p_bytes = json.dumps(pkg or pkg_manifest()).encode()
    p_path = write("gate/%s/package-manifest.json" % name, p_bytes)
    return s_path, sha(s_bytes), m_path, p_path, sha(p_bytes)


def common(mode="dry-run", dirty="false", now=None):
    return ["--mode", mode, "--head", HEAD, "--dirty", dirty, "--now", now or ts(NOW), "--env", ENVN, "--account", ACCOUNT, "--region", REGION]


def gate_ev_args(cid, rec):
    """--approval and evidence arguments for a sealed record whose evidence lives in the fake repository."""
    ev = rec["provenance"]["evidence"]
    return ["--approval", write("gate/%s/approval.json" % cid, rec), "--repo-root", REPO, "--evidence-file", os.path.join(REPO, ev["path"]),
            "--evidence-head-blob", ev["gitBlob"]]


def deploy_case(cid, desc, rc, reason=None, verdict=None, mode="dry-run", dirty="false", summary=None, meta_over=None, pkg=None,
                plan_sha=PLAN_SHA, summary_sha=None, pkg_sha=None, age="60", approval_rec=None, has=()):
    s_path, s_sha, m_path, p_path, p_sha = deploy_inputs(cid, summary, meta_over, pkg)
    if approval_rec is not None and pkg_sha is None:
        # WO-P13-T1R2 (F-2): the approval binds the exact plan-meta bytes the gate is given.
        approval_rec["bindings"]["packageManifestSha256"] = p_sha
        approval_rec["bindings"]["planMetaSha256"] = file_sha(m_path)
        seal(approval_rec, rel="docs/agent-runs/phase-13/approvals/%s.md" % cid)
        extra = gate_ev_args(cid, approval_rec)
    else:
        extra = []
    args = ["deploy"] + common(mode, dirty) + [
        "--plan-meta", m_path, "--plan-summary", s_path, "--plan-summary-sha256", summary_sha or s_sha, "--plan-sha256", plan_sha,
        "--package-manifest", p_path, "--package-manifest-sha256", pkg_sha or p_sha, "--max-plan-age-minutes", age,
    ] + extra
    case(cid, desc, "operator_gate", args, rc, reason, verdict, has=has)


deploy_case("V-OG-01", "operator_gate deploy: consistent dry-run inputs without approval give DRY_RUN_VALID", 0, verdict="DRY_RUN_VALID")
deploy_case("V-OG-02", "operator_gate deploy: a dirty tree is refused", 4, "DIRTY_TREE", dirty="true")
deploy_case("V-OG-03", "operator_gate deploy: a plan older than --max-plan-age-minutes is stale", 4, "PLAN_STALE", meta_over={"createdAt": ts(NOW - timedelta(minutes=61))})
deploy_case("V-OG-04", "operator_gate deploy: a plan dated in the future is refused", 4, "PLAN_IN_FUTURE", meta_over={"createdAt": ts(NOW + timedelta(minutes=10))})
deploy_case("V-OG-05", "operator_gate deploy: plan commit differing from HEAD is refused", 4, "PLAN_COMMIT_MISMATCH", meta_over={"sourceCommit": OTHER_COMMIT})
deploy_case("V-OG-06", "operator_gate deploy: a plan made from a dirty tree is refused", 4, "PLAN_FROM_DIRTY_TREE", meta_over={"dirty": True})
deploy_case("V-OG-07", "operator_gate deploy: plan file SHA-256 differing from plan meta is refused", 4, "PLAN_FILE_MISMATCH", plan_sha=sha(b"other"))
deploy_case("V-OG-08", "operator_gate deploy: a package manifest from a dirty tree is refused", 4, "PACKAGE_DIRTY", pkg=pkg_manifest(dirty=True))
deploy_case("V-OG-09", "operator_gate deploy: a package manifest from another commit is refused", 4, "PACKAGE_COMMIT_MISMATCH", pkg=pkg_manifest(sourceCommit=OTHER_COMMIT))
deploy_case("V-OG-10", "operator_gate deploy: package manifest bytes differing from the passed SHA-256 are refused", 4, "FILE_CHANGED", pkg_sha=sha(b"other"))
deploy_case("V-OG-11", "operator_gate deploy: a plan summary that is not the one plan meta records is refused", 4, "SUMMARY_MISMATCH", meta_over={"summarySha256": sha(b"x")})
deploy_case("V-OG-12", "operator_gate deploy: live mode without --approval is refused", 4, "APPROVAL_MISSING", mode="live")
deploy_case("V-OG-13", "operator_gate deploy: a LOCAL_FIXTURE plan is never applied (live)", 4, "PLAN_NOT_REAL", mode="live", meta_over={"evidenceLabel": "LOCAL_FIXTURE"})
deploy_case("V-OG-14", "operator_gate deploy: live with a valid bound approval gives DEPLOY_ALLOWED", 0, verdict="DEPLOY_ALLOWED", mode="live", approval_rec=approval())
nc = dict(SUMMARY, verdict="NO_CHANGES", detailedExitcode=0, counts={"add": 0, "change": 0, "destroy": 0, "replace": 0, "forget": 0})
deploy_case("V-OG-15", "operator_gate deploy: live with a no-change plan gives NOTHING_TO_APPLY", 0, verdict="NOTHING_TO_APPLY", mode="live", summary=nc, approval_rec=approval())
ecs = dict(SUMMARY, ecsChanges=[{"address": "aws_ecs_service.q", "type": "aws_ecs_service", "action": "update"}])
deploy_case("V-OG-16", "operator_gate deploy: ECS changes without a registry digest end PENDING (D-13), exit 3", 3, verdict="PENDING", summary=ecs, has=(r"^PENDING=D-13",))
deploy_case("V-OG-17", "operator_gate deploy: plan meta Region differing from the request is refused", 4, "CONTEXT_MISMATCH", meta_over={"region": "eu-west-1"})
bad_plan = approval(bindings__planSha256=sha(b"approved a different plan"))
deploy_case("V-OG-18", "operator_gate deploy: an approval bound to another plan is refused", 4, "DIGEST_MISMATCH", mode="live", approval_rec=bad_plan)
deploy_case("V-OG-19", "operator_gate deploy: --max-plan-age-minutes with a unit suffix is a usage error", 2, "BAD_ARGUMENT", age="60m")
deploy_case("V-OG-20", "operator_gate deploy: an approval with {\"approved\": true} is refused at the gate", 4, "SELF_ASSERTED_BOOLEAN", mode="live", approval_rec=dict(approval(), approved=True))

ARN = "arn:aws:ecs:%s:%s:task-definition/sc-dev-query:%d"
DEP = {
    "schemaVersion": "scholarchain-deployment-record-v1", "evidenceLabel": "REAL_INTEGRATED", "deploymentId": "dep-" + "a" * 32,
    "sourceCommit": HEAD, "environment": ENVN, "accountId": ACCOUNT, "region": REGION, "planSha256": PLAN_SHA, "approvalId": "apr-t1-deploy-0001",
    "appliedAt": ts(NOW - timedelta(hours=2)), "status": "APPLIED",
    "ecs": {"cluster": "sc-dev", "services": [{"name": "sc-dev-query", "taskDefinitionBefore": ARN % (REGION, ACCOUNT, 7), "taskDefinitionAfter": ARN % (REGION, ACCOUNT, 8)}]},
}


def rollback_case(cid, desc, rc, reason=None, verdict=None, service="sc-dev-query", target=None, dep=None):
    data = json.dumps(dep or DEP).encode()
    path = write("gate/%s/deployment-record.json" % cid, data)
    args = ["rollback"] + common() + ["--deployment-record", path, "--deployment-record-sha256", sha(data), "--service", service, "--target-revision", target or ARN % (REGION, ACCOUNT, 7)]
    case(cid, desc, "operator_gate", args, rc, reason, verdict)


rollback_case("V-OG-21", "operator_gate rollback: the recorded prior revision in dry-run is DRY_RUN_VALID", 0, verdict="DRY_RUN_VALID")
rollback_case("V-OG-22", "operator_gate rollback: a target that is not the recorded prior revision is refused", 4, "TARGET_NOT_PRIOR_REVISION", target=ARN % (REGION, ACCOUNT, 3))
rollback_case("V-OG-23", "operator_gate rollback: a service absent from the record is refused", 4, "UNKNOWN_SERVICE", service="sc-dev-graph")
rollback_case("V-OG-24", "operator_gate rollback: a task definition ARN in another account is refused", 4, "BAD_VALUE",
              dep=dict(DEP, ecs={"cluster": "sc-dev", "services": [{"name": "sc-dev-query", "taskDefinitionBefore": ARN % (REGION, "999988887777", 7), "taskDefinitionAfter": ARN % (REGION, ACCOUNT, 8)}]}))

INV_SCOPE = {"s3Prefixes": ["s3://sc-dev-bucket/runs/dev/"], "localRoots": ["/srv/scholarchain/tmp"], "resourceNamePrefix": "sc-dev-"}


def inventory(label="LOCAL_FIXTURE", targets=None, **over):
    inv = {
        "schemaVersion": "scholarchain-cleanup-inventory-v1", "evidenceLabel": label, "inventoryId": "inv-t1-0001",
        "context": {"environment": ENVN, "accountId": ACCOUNT, "region": REGION}, "scope": json.loads(json.dumps(INV_SCOPE)),
        "targets": targets if targets is not None else [
            {"id": "t-s3", "kind": "s3-prefix", "locator": "s3://sc-dev-bucket/runs/dev/run-1/", "retentionClass": "ephemeral", "requestedDecision": "DELETE", "reason": "test"},
            {"id": "t-local", "kind": "local-path", "locator": "/srv/scholarchain/tmp/run-1", "retentionClass": "run-output", "requestedDecision": "DELETE", "reason": "test"},
            {"id": "t-ecs", "kind": "ecs-service", "locator": "sc-dev-query", "retentionClass": "ephemeral", "requestedDecision": "DELETE", "reason": "test"},
        ],
    }
    inv.update(over)
    return inv


def cleanup_gate_case(cid, desc, rc, reason=None, verdict=None, mode="dry-run", label="LOCAL_FIXTURE", with_approval=False, dirty="false"):
    data = json.dumps(inventory(label)).encode()
    path = write("gate/%s/inventory.json" % cid, data)
    extra = []
    if with_approval:
        rec = approval(action="cleanup", bindings={"sourceCommit": HEAD, "inventorySha256": sha(data)}, scope={"targets": ["t-s3", "t-local", "t-ecs"]}, sealed=False)
        extra = gate_ev_args(cid, seal(rec, rel="docs/agent-runs/phase-13/approvals/%s.md" % cid))
    args = ["cleanup"] + common(mode, dirty) + ["--inventory", path, "--inventory-sha256", sha(data)] + extra
    case(cid, desc, "operator_gate", args, rc, reason, verdict)


cleanup_gate_case("V-OG-25", "operator_gate cleanup: a LOCAL_FIXTURE inventory never authorizes live deletion", 4, "FIXTURE_NOT_LIVE", mode="live", with_approval=True)
cleanup_gate_case("V-OG-26", "operator_gate cleanup: live with a REAL inventory and valid approval still ends PENDING (D-23), exit 3", 3, verdict="PENDING", mode="live", label="REAL_INTEGRATED", with_approval=True)
cleanup_gate_case("V-OG-27", "operator_gate cleanup: live without approval is refused", 4, "APPROVAL_MISSING", mode="live", label="REAL_INTEGRATED")
cleanup_gate_case("V-OG-28", "operator_gate cleanup: a dirty tree is refused even in dry-run", 4, "DIRTY_TREE", dirty="true")


def run_plan(label="LOCAL_FIXTURE", limits=None):
    return {
        "schemaVersion": "scholarchain-run-plan-v1", "evidenceLabel": label, "runId": "run-" + "b" * 32, "runName": "t1-run", "configSha256": sha(b"config"),
        "context": {"environment": ENVN, "accountId": ACCOUNT, "region": REGION}, "limits": limits or {"maxUsd": 5, "maxMinutes": 30, "maxCoreInstances": 2, "maxInputBytes": 1000},
        "steps": [], "jobNames": ["hadoop-parse"], "liveDependencies": ["D-07", "D-08", "D-09", "D-11"],
    }


def pipeline_case(cid, desc, rc, reason=None, verdict=None, mode="dry-run", label="LOCAL_FIXTURE", limits=None, with_approval=False):
    rp = write("gate/%s/run-plan.json" % cid, run_plan(label, limits))
    p_bytes = json.dumps(pkg_manifest()).encode()
    pp = write("gate/%s/package-manifest.json" % cid, p_bytes)
    extra = []
    if with_approval:
        rec = approval(action="pipeline", bindings={"sourceCommit": HEAD, "runConfigSha256": sha(b"config"), "packageManifestSha256": sha(p_bytes)},
                       scope={"targets": ["hadoop-parse"]}, costBounds={"maxUsd": 5, "maxDurationMinutes": 30, "maxCapacity": {"emrCoreInstances": 2}}, sealed=False)
        extra = gate_ev_args(cid, seal(rec, rel="docs/agent-runs/phase-13/approvals/%s.md" % cid))
    args = ["pipeline"] + common(mode) + ["--run-plan", rp, "--package-manifest", pp, "--package-manifest-sha256", sha(p_bytes)] + extra
    case(cid, desc, "operator_gate", args, rc, reason, verdict)


pipeline_case("V-OG-29", "operator_gate pipeline: dry-run of a consistent run plan is DRY_RUN_VALID", 0, verdict="DRY_RUN_VALID")
pipeline_case("V-OG-30", "operator_gate pipeline: a LOCAL_FIXTURE run plan never authorizes a live run", 4, "FIXTURE_NOT_LIVE", mode="live", with_approval=True)
pipeline_case("V-OG-31", "operator_gate pipeline: run limits above the approved cost bounds are refused", 4, "LIMITS_EXCEED_APPROVAL", mode="live", label="REAL_INTEGRATED",
              limits={"maxUsd": 6, "maxMinutes": 30, "maxCoreInstances": 2, "maxInputBytes": 1000}, with_approval=True)
pipeline_case("V-OG-32", "operator_gate pipeline: core instances above the approved EMR capacity are refused", 4, "LIMITS_EXCEED_APPROVAL", mode="live", label="REAL_INTEGRATED",
              limits={"maxUsd": 5, "maxMinutes": 30, "maxCoreInstances": 3, "maxInputBytes": 1000}, with_approval=True)
pipeline_case("V-OG-33", "operator_gate pipeline: live with valid approval ends PENDING (D-07,D-08,D-09,D-11), exit 3", 3, verdict="PENDING", mode="live", label="REAL_INTEGRATED", with_approval=True)

EXP = {
    "schemaVersion": "scholarchain-experiment-manifest-v1", "evidenceLabel": "LOCAL_FIXTURE", "experimentId": "exp-t1-smoke", "owner": "experiment-engineer",
    "kind": "load-test", "description": "LOCAL_FIXTURE test manifest", "context": {"environment": ENVN, "accountId": ACCOUNT, "region": REGION},
    "limits": {"maxUsd": 1, "maxDurationMinutes": 10, "maxRequests": 100, "maxConcurrency": 2}, "inputs": [],
    "metrics": [{"name": "p95-latency", "location": "evidence:smoke/p95"}],
}
data = json.dumps(EXP).encode()
case("V-OG-34", "operator_gate experiment: a LOCAL_FIXTURE manifest never authorizes a live run", "operator_gate",
     ["experiment"] + common("live") + ["--manifest", write("gate/exp.json", data), "--manifest-sha256", sha(data)], 4, "FIXTURE_NOT_LIVE")
case("V-OG-35", "operator_gate experiment: dry-run of a valid manifest is DRY_RUN_VALID", "operator_gate",
     ["experiment"] + common() + ["--manifest", write("gate/exp2.json", data), "--manifest-sha256", sha(data)], 0, verdict="DRY_RUN_VALID")


def og_hd3(cid, desc, rc, reason=None, verdict=None, mode="live", plan_at="S", pkg_at="S", with_approval=True, with_facts=True,
           extra_mutate=None, has=(), lacks=()):
    """HD-3 at the deploy gate, on a branch of the hd3 repository. The human can only quote a plan
    SHA-256 and a package digest that exist when the evidence is written, so the plan and package
    come from the reviewed commit S and the evidence lands in a child commit E; HEAD is E. The
    ancestry facts are the real merge-base and diff-tree outputs for S..E. plan_at / pkg_at choose
    the commit the plan meta / package manifest claim (S or E)."""
    if "error" in HD3_STATE:
        report(cid, desc, [HD3_STATE["error"]])
        return
    s, p0 = HD3_STATE["s"], HD3_STATE["p0"]
    pkg_s = json.dumps(pkg_manifest(sourceCommit=s)).encode()
    aid = "apr-t1r1-%s" % cid.lower()
    rel = "docs/agent-runs/phase-13/approvals/%s.md" % cid.lower()
    # WO-P13-T1R2 (F-2): the human approves the plan meta the operator showed before the evidence was
    # written: the one made at S (at P0 when plan_at is P0). A plan meta claiming E cannot be approved
    # at all: E contains the evidence, which would have to quote the SHA-256 of a file naming E.
    _, _, m_appr, _, _ = deploy_inputs(cid + "-approved", meta_over={"sourceCommit": p0 if plan_at == "P0" else s}, pkg=pkg_manifest(sourceCommit=s))
    rec = approval(approvalId=aid, bindings={"sourceCommit": s, "planSha256": PLAN_SHA, "planMetaSha256": file_sha(m_appr), "packageManifestSha256": sha(pkg_s)},
                   sealed=False)
    ev = ev_bytes(rec)

    def mutate():
        hd3_put(rel, ev)
        if extra_mutate is not None:
            extra_mutate()

    try:
        e = hd3_commit(cid.lower(), s, mutate)
        anc, diff = hd3_facts(s, e)
    except Exception as ex:
        report(cid, desc, ["setup failed: %r" % ex])
        return
    at = {"S": s, "E": e, "P0": p0}
    s_path, s_sha, m_path, p_path, p_sha = deploy_inputs(cid, meta_over={"sourceCommit": at[plan_at]}, pkg=pkg_manifest(sourceCommit=at[pkg_at]))
    args = ["deploy", "--mode", mode, "--head", e, "--dirty", "false", "--now", ts(NOW), "--env", ENVN, "--account", ACCOUNT, "--region", REGION,
            "--plan-meta", m_path, "--plan-summary", s_path, "--plan-summary-sha256", s_sha, "--plan-sha256", PLAN_SHA,
            "--package-manifest", p_path, "--package-manifest-sha256", p_sha, "--max-plan-age-minutes", "60"]
    if with_approval:
        set_ev(rec, rel, ev)
        args += ["--approval", write("gate/%s/approval.json" % cid, rec), "--repo-root", HD3_DIR, "--evidence-file", os.path.join(HD3_DIR, rel),
                 "--evidence-head-blob", hd3_blob_at(e, rel)]
    if with_facts:
        args += ["--ancestry-source", s, "--ancestry-is-ancestor", "true" if anc else "false", "--ancestry-diff", write("gate/%s/ancestry.diff" % cid, diff)]
    case(cid, desc, "operator_gate", args, rc, reason, verdict, has=tuple(h.replace("{S}", s) for h in has), lacks=lacks)


# Revision rationale (WO-P13-T1R1, test-engineer): the T1 version passed HEAD=E and an approval,
# plan and package bound to S, with no ancestry facts. From those inputs alone the gate cannot know
# whether E is S plus the evidence or S plus unreviewed code (the deploy runs the gate code at
# HEAD), so accepting them would also accept an unrelated HEAD. The case now supplies the real
# merge-base and diff-tree facts for S..E from the disposable hd3 repository. V-OG-37 keeps the
# no-facts input and requires the refusal.
og_hd3("V-OG-36", "operator_gate deploy: plan and package from the reviewed commit S, approved by evidence committed in a child E, with the real "
       "ancestry facts, gives DEPLOY_ALLOWED (HD-3 realizability; revised WO-P13-T1R1: the T1 version supplied no facts, which the gate cannot "
       "accept without accepting an unrelated HEAD)", 0, verdict="DEPLOY_ALLOWED", has=EV_ONLY + (r"^APPROVAL_ID=apr-t1r1-v-og-36$",))
og_hd3("V-OG-37", "operator_gate deploy: the V-OG-36 inputs WITHOUT ancestry facts are refused (COMMIT_MISMATCH)", 4, "COMMIT_MISMATCH", with_facts=False)
# Revision rationale (WO-P13-T1R2, F-2): the gate now checks bindings.planMetaSha256 before it reads plan
# meta, and a plan meta naming E can never be the approved one (hash cycle, see og_hd3), so V-OG-38 is
# refused as PLAN_META_NOT_APPROVED. V-OG-51 keeps PLAN_COMMIT_MISMATCH reachable under an approval.
og_hd3("V-OG-38", "operator_gate deploy: a plan made at HEAD E instead of the reviewed commit S is refused even with valid ancestry facts "
       "(F-2: the E plan meta is not the approved S plan meta, PLAN_META_NOT_APPROVED)", 4, "PLAN_META_NOT_APPROVED", plan_at="E", lacks=(r"ALLOWED",))
og_hd3("V-OG-51", "operator_gate deploy: a plan made at P0 (not the reviewed commit S) is refused as PLAN_COMMIT_MISMATCH even though the approval "
       "binds exactly that plan meta and the ancestry facts are valid", 4, "PLAN_COMMIT_MISMATCH", plan_at="P0", lacks=(r"ALLOWED",))
og_hd3("V-OG-39", "operator_gate deploy: a package manifest made at HEAD E instead of the reviewed commit S is refused even with valid ancestry facts", 4,
       "PACKAGE_COMMIT_MISMATCH", pkg_at="E")
og_hd3("V-OG-40", "operator_gate deploy dry-run without an approval: ancestry facts do not make a plan from S acceptable at HEAD E (reviewed commit is HEAD)",
       4, "PLAN_COMMIT_MISMATCH", mode="dry-run", with_approval=False)
og_hd3("V-OG-41", "operator_gate deploy: an evidence commit that also changes a reviewed file is refused at the gate", 4, UNREVIEWED,
       extra_mutate=lambda: hd3_put("README.txt", b"changed after review\n"))


def pipeline_hd3():
    cid = "V-OG-42"
    desc = "operator_gate pipeline live: approval bound to S, HEAD = S + evidence only (real facts) reaches PENDING (exit 3) as EVIDENCE_ONLY_DESCENDANT"
    if "error" in HD3_STATE:
        report(cid, desc, [HD3_STATE["error"]])
        return
    s = HD3_STATE["s"]
    p_bytes = json.dumps(pkg_manifest(sourceCommit=s)).encode()
    aid, rel = "apr-t1r1-v-og-42", "docs/agent-runs/phase-13/approvals/v-og-42.md"
    rec = approval(action="pipeline", approvalId=aid, bindings={"sourceCommit": s, "runConfigSha256": sha(b"config"), "packageManifestSha256": sha(p_bytes)},
                   scope={"targets": ["hadoop-parse"]}, costBounds={"maxUsd": 5, "maxDurationMinutes": 30, "maxCapacity": {"emrCoreInstances": 2}}, sealed=False)
    ev = ev_bytes(rec)
    e = hd3_commit("v-og-42", s, lambda: hd3_put(rel, ev))
    anc, diff = hd3_facts(s, e)
    set_ev(rec, rel, ev)
    args = ["pipeline", "--mode", "live", "--head", e, "--dirty", "false", "--now", ts(NOW), "--env", ENVN, "--account", ACCOUNT, "--region", REGION,
            "--run-plan", write("gate/%s/run-plan.json" % cid, run_plan("REAL_INTEGRATED")), "--run-config-sha256", sha(b"config"),
            "--package-manifest", write("gate/%s/package-manifest.json" % cid, p_bytes), "--package-manifest-sha256", sha(p_bytes),
            "--approval", write("gate/%s/approval.json" % cid, rec), "--repo-root", HD3_DIR, "--evidence-file", os.path.join(HD3_DIR, rel),
            "--evidence-head-blob", hd3_blob_at(e, rel), "--ancestry-source", s, "--ancestry-is-ancestor", "true" if anc else "false",
            "--ancestry-diff", write("gate/%s/ancestry.diff" % cid, diff)]
    case(cid, desc, "operator_gate", args, 3, verdict="PENDING", has=tuple(h.replace("{S}", s) for h in EV_ONLY) + (r"^CONFIG_SHA256_COMPUTED=MATCH$",))


try:
    pipeline_hd3()
except Exception as ex:
    report("V-OG-42", "operator_gate pipeline live: evidence-only descendant reaches PENDING", ["setup failed: %r" % ex])

# ---- O-1 (WO-P13-T1R1): the pipeline gate compares the run plan's configSha256 with the SHA-256 the
# operator script computed of the run-config file (--run-config-sha256).
ABSENT = object()


def o1_case(cid, desc, rc, reason=None, verdict=None, mode="dry-run", label="LOCAL_FIXTURE", plan_cfg=None, computed=ABSENT, with_approval=False, has=(), lacks=()):
    plan = run_plan(label)
    if plan_cfg is not None:
        plan["configSha256"] = plan_cfg
    rp = write("gate/%s/run-plan.json" % cid, plan)
    p_bytes = json.dumps(pkg_manifest()).encode()
    pp = write("gate/%s/package-manifest.json" % cid, p_bytes)
    extra = []
    if with_approval:
        cfg = plan["configSha256"]
        rec = approval(action="pipeline", bindings={"sourceCommit": HEAD, "runConfigSha256": cfg, "packageManifestSha256": sha(p_bytes)},
                       scope={"targets": ["hadoop-parse"]}, costBounds={"maxUsd": 5, "maxDurationMinutes": 30, "maxCapacity": {"emrCoreInstances": 2}}, sealed=False)
        extra = gate_ev_args(cid, seal(rec, rel="docs/agent-runs/phase-13/approvals/%s.md" % cid))
    args = ["pipeline"] + common(mode) + ["--run-plan", rp, "--package-manifest", pp, "--package-manifest-sha256", sha(p_bytes)] + extra
    if computed is not ABSENT:
        args += ["--run-config-sha256", computed]
    case(cid, desc, "operator_gate", args, rc, reason, verdict, has=has, lacks=lacks)


o1_case("V-OG-43", "operator_gate pipeline (O-1): a computed run-config SHA-256 differing from the run plan's configSha256 is CONFIG_HASH_MISMATCH",
        4, "CONFIG_HASH_MISMATCH", computed=sha(b"the run-config bytes actually on disk"))
o1_case("V-OG-44", "operator_gate pipeline (O-1) live: an approval and evidence that bind a forged plan configSha256 do not launder it (CONFIG_HASH_MISMATCH)",
        4, "CONFIG_HASH_MISMATCH", mode="live", label="REAL_INTEGRATED", plan_cfg=sha(b"forged config"), computed=sha(b"config"), with_approval=True,
        lacks=(r"^VERDICT=PENDING$", r"ALLOWED"))
o1_case("V-OG-45", "operator_gate pipeline (O-1): a matching computed SHA-256 is DRY_RUN_VALID and reports CONFIG_SHA256_COMPUTED=MATCH", 0,
        verdict="DRY_RUN_VALID", computed=sha(b"config"), has=(r"^CONFIG_SHA256_COMPUTED=MATCH$",))
o1_case("V-OG-46", "operator_gate pipeline (O-1): a malformed computed SHA-256 (upper-case hex) is refused, not ignored", 4, "BAD_VALUE",
        computed=sha(b"config").upper())
o1_case("V-OG-47", "operator_gate pipeline (O-1): without --run-config-sha256 the gate says CONFIG_SHA256_COMPUTED=NOT_SUPPLIED, never MATCH", 0,
        verdict="DRY_RUN_VALID", has=(r"^CONFIG_SHA256_COMPUTED=NOT_SUPPLIED$",), lacks=(r"COMPUTED=MATCH",))
# Residual risk (reported, not a failing case): the argument is optional in live mode too. Today the
# live pipeline gate always ends PENDING (D-07,D-08,D-09,D-11), so no allow is reachable without it.
o1_case("V-OG-48", "operator_gate pipeline (O-1) live without --run-config-sha256: never allowed (PENDING exit 3) and NOT_SUPPLIED is visible", 3,
        verdict="PENDING", mode="live", label="REAL_INTEGRATED", with_approval=True, has=(r"^CONFIG_SHA256_COMPUTED=NOT_SUPPLIED$",), lacks=(r"ALLOWED",))

# ======================================================================== cleanup_inventory.py


def inv_case(cid, desc, rc, reason=None, target=None, inv=None, extra=(), has=()):
    if inv is None:
        targets = [dict({"id": "t-x", "kind": "s3-prefix", "retentionClass": "ephemeral", "requestedDecision": "DELETE", "reason": "test"}, **target)] if target is not None else None
        inv = inventory(targets=targets)
    case(cid, desc, "cleanup_inventory", ["preview", "--inventory", write("inv/%s.json" % cid, inv)] + list(extra), rc, reason, has=has)


inv_case("V-CI-01", "cleanup_inventory: an in-scope inventory previews its DELETE targets", 0, has=(r"^DELETE_TARGETS=t-s3,t-local,t-ecs$",))
inv_case("V-CI-02", "cleanup_inventory: s3 locator with '..' is a traversal", 4, "PATH_TRAVERSAL", {"locator": "s3://sc-dev-bucket/runs/dev/../prod/"})
inv_case("V-CI-03", "cleanup_inventory: local locator with '..' is a traversal", 4, "PATH_TRAVERSAL", {"kind": "local-path", "locator": "/srv/scholarchain/tmp/../../etc"})
inv_case("V-CI-04", "cleanup_inventory: '//' inside an s3 locator is a traversal", 4, "PATH_TRAVERSAL", {"locator": "s3://sc-dev-bucket/runs//dev/x/"})
inv_case("V-CI-05", "cleanup_inventory: a relative local path is refused", 4, "PATH_TRAVERSAL", {"kind": "local-path", "locator": "srv/scholarchain/tmp/run-1"})
inv_case("V-CI-06", "cleanup_inventory: a '*' glob target is refused", 4, "GLOB_TARGET", {"locator": "s3://sc-dev-bucket/runs/dev/*/"})
inv_case("V-CI-07", "cleanup_inventory: a '?' glob target is refused", 4, "GLOB_TARGET", {"kind": "local-path", "locator": "/srv/scholarchain/tmp/run-?"})
inv_case("V-CI-08", "cleanup_inventory: an empty target is refused", 4, "EMPTY_TARGET", {"locator": ""})
inv_case("V-CI-09", "cleanup_inventory: a whitespace-only target is refused", 4, "EMPTY_TARGET", {"locator": "   "})
inv_case("V-CI-10", "cleanup_inventory: a target with embedded whitespace is refused", 4, "UNSAFE_CHARACTER", {"kind": "local-path", "locator": "/srv/scholarchain/tmp/run 1"})
inv_case("V-CI-11", "cleanup_inventory: an s3 prefix outside the declared scope is refused", 4, "OUT_OF_SCOPE", {"locator": "s3://sc-dev-bucket/runs/prod/run-1/"})
inv_case("V-CI-12", "cleanup_inventory: an s3 sibling sharing the scope's text prefix is out of scope", 4, "OUT_OF_SCOPE", {"locator": "s3://sc-dev-bucket/runs/dev-other/run-1/"})
inv_case("V-CI-13", "cleanup_inventory: a local path outside the declared roots is refused", 4, "OUT_OF_SCOPE", {"kind": "local-path", "locator": "/srv/other/run-1"})
inv_case("V-CI-14", "cleanup_inventory: a local sibling sharing the root's text prefix is out of scope", 4, "OUT_OF_SCOPE", {"kind": "local-path", "locator": "/srv/scholarchain/tmp-other/run-1"})
inv_case("V-CI-15", "cleanup_inventory: the declared local root itself is not a target", 4, "OUT_OF_SCOPE", {"kind": "local-path", "locator": "/srv/scholarchain/tmp"})
inv_case("V-CI-16", "cleanup_inventory: the declared s3 scope prefix itself is not a target (consistent with local roots)", 4, "OUT_OF_SCOPE", {"locator": "s3://sc-dev-bucket/runs/dev/"})
inv_case("V-CI-17", "cleanup_inventory: a resource name without the scope's name prefix is refused", 4, "OUT_OF_SCOPE", {"kind": "ecs-service", "locator": "sc-prod-query"})
for i, cls in enumerate(("state", "logs", "evidence", "kms", "secrets")):
    inv_case("V-CI-%02d" % (18 + i), "cleanup_inventory: retentionClass %s is protected and never deleted" % cls, 4, "PROTECTED_TARGET",
             {"locator": "s3://sc-dev-bucket/runs/dev/run-%d/" % i, "retentionClass": cls})
for i, kind in enumerate(("kms-key", "secret", "terraform-state", "cloudwatch-log-group")):
    inv_case("V-CI-%02d" % (23 + i), "cleanup_inventory: kind %s is protected and never deleted" % kind, 4, "PROTECTED_TARGET", {"kind": kind, "locator": "sc-dev-thing-%d" % i})
inv_case("V-CI-27", "cleanup_inventory: a locator naming docs/agent-runs is protected", 4, "PROTECTED_TARGET", {"kind": "local-path", "locator": "/srv/scholarchain/tmp/docs/agent-runs/x"})
inv_case("V-CI-28", "cleanup_inventory: a locator naming phase-05 material is protected", 4, "PROTECTED_TARGET", {"locator": "s3://sc-dev-bucket/runs/dev/phase-05/"})
inv_case("V-CI-29", "cleanup_inventory: a protected target requested RETAIN is shown RETAIN, not deleted", 0,
         inv=inventory(targets=[{"id": "t-state", "kind": "terraform-state", "locator": "sc-dev-state", "retentionClass": "state", "requestedDecision": "RETAIN", "reason": "test"}]),
         has=(r"decision=RETAIN why=PROTECTED", r"^DELETE_TARGETS=$"))
inv_case("V-CI-30", "cleanup_inventory: an inventory with no targets is refused", 4, "EMPTY_INVENTORY", inv=inventory(targets=[]))
inv_case("V-CI-31", "cleanup_inventory: a requested environment differing from the inventory is refused", 4, "CONTEXT_MISMATCH", extra=("--env", "prod"))
dup_t = {"id": "t-a", "kind": "s3-prefix", "locator": "s3://sc-dev-bucket/runs/dev/a/", "retentionClass": "ephemeral", "requestedDecision": "DELETE", "reason": "test"}
inv_case("V-CI-32", "cleanup_inventory: a duplicate target id is refused", 4, "DUPLICATE_TARGET", inv=inventory(targets=[dup_t, dict(dup_t, locator="s3://sc-dev-bucket/runs/dev/b/")]))
inv_case("V-CI-33", "cleanup_inventory: an s3 scope at a bucket root is refused", 4, "BAD_SCOPE", inv=inventory(scope={"s3Prefixes": ["s3://sc-dev-bucket/"], "localRoots": [], "resourceNamePrefix": "sc-dev-"}))
inv_case("V-CI-34", "cleanup_inventory: a one-level local scope root is refused", 4, "BAD_SCOPE", inv=inventory(scope={"s3Prefixes": [], "localRoots": ["/srv"], "resourceNamePrefix": "sc-dev-"}))

# ======================================================================== run_config.py

SNAP_SHA = sha(b"snapshot bytes")
OTHER_SHA = sha(b"other snapshot bytes")
MANIFEST_TEXT = (
    "# LOCAL_FIXTURE synthetic dataset manifest (test only)\nsamples:\n"
    "  - sample_id: snap-t1-0001\n    path: datasets/samples/x\n    sha256: %s\n"
    "  - sample_id: snap-t1-0002\n    path: datasets/samples/y\n    sha256: %s\n" % (SNAP_SHA, OTHER_SHA)
)
MAN = write("rc/dataset-manifest.yaml", MANIFEST_TEXT)


def run_config(**over):
    cfg = {
        "schemaVersion": "scholarchain-run-config-v1", "evidenceLabel": "LOCAL_FIXTURE", "runName": "t1-bounded",
        "context": {"environment": ENVN, "accountId": ACCOUNT, "region": REGION},
        "snapshot": {"id": "snap-t1-0001", "sha256": SNAP_SHA, "manifestPath": "datasets/dataset-manifest.yaml"},
        "jobs": [{"name": "hadoop-parse", "artifact": "hadoop", "mainClass": "scholarchain.hadoop.Main", "args": ["--input=s3://b/in/", "--limit=10"]},
                 {"name": "spark-graph", "artifact": "sparkAnalytics", "mainClass": "scholarchain.spark.Main", "args": []}],
        "limits": {"maxUsd": 5, "maxMinutes": 60, "maxCoreInstances": 2, "maxInputBytes": 1000000},
        "outputs": {"s3Prefix": "s3://sc-dev-bucket/runs/dev/"},
    }
    for path, value in over.items():
        cur = cfg
        keys = path.split("__")
        for k in keys[:-1]:
            cur = cur[int(k)] if isinstance(cur, list) else cur[k]
        cur[keys[-1]] = value
    return cfg


RUN_ID = "run-" + "c" * 32


def rc_case(cid, desc, cfg, rc, reason=None, manifest=MAN, run_id=RUN_ID, check=None):
    raw = json.dumps(cfg).encode()
    path = write("rc/%s.json" % cid, raw)
    case(cid, desc, "run_config", ["plan", "--config", path, "--dataset-manifest", manifest, "--run-id", run_id], rc, reason, check=check)
    return raw


def rc01_check(code, out, err):
    p = json.loads(out)
    want = sha(json.dumps(run_config()).encode())
    if p["configSha256"] != want:
        return "configSha256 %s is not the SHA-256 of the config bytes %s" % (p["configSha256"], want)
    if [s["job"] for s in p["steps"]] != ["hadoop-parse", "spark-graph"] or p["runId"] != RUN_ID:
        return "steps or runId differ"
    if p["steps"][0]["argv"] != ["--input=s3://b/in/", "--limit=10"]:
        return "job args were not passed through as separate argv elements"
    return None


rc_case("V-RC-01", "run_config: a valid config gives a step plan whose configSha256 is the SHA-256 of the exact bytes", run_config(), 0, check=rc01_check)
rc_case("V-RC-02", "run_config: a snapshot ID absent from the manifest is refused", run_config(snapshot__id="snap-t1-9999"), 4, "SNAPSHOT_NOT_IN_MANIFEST")
rc_case("V-RC-03", "run_config: a snapshot SHA-256 that does not match its entry is refused", run_config(snapshot__sha256=sha(b"x")), 4, "SNAPSHOT_NOT_IN_MANIFEST")
rc_case("V-RC-04", "run_config: another entry's SHA-256 does not bind this snapshot ID", run_config(snapshot__sha256=OTHER_SHA), 4, "SNAPSHOT_NOT_IN_MANIFEST")
rc_case("V-RC-05", "run_config: a job argument with ';' is refused", run_config(jobs__0__args=["--x=1;id"]), 4, "BAD_VALUE")
rc_case("V-RC-06", "run_config: a job argument with command substitution is refused", run_config(jobs__0__args=["$(id)"]), 4, "BAD_VALUE")
rc_case("V-RC-07", "run_config: a job argument with a space is refused", run_config(jobs__0__args=["--x 1"]), 4, "BAD_VALUE")
rc_case("V-RC-08", "run_config: spark-graph on the hadoop (Scala 3) artifact is a Scala boundary violation", run_config(jobs__1__artifact="hadoop"), 4, "SCALA_BOUNDARY")
rc_case("V-RC-09", "run_config: limits.maxUsd above 25 is refused", run_config(limits__maxUsd=30), 4, "BAD_VALUE")
rc_case("V-RC-10", "run_config: limits.maxCoreInstances above 20 is refused", run_config(limits__maxCoreInstances=21), 4, "BAD_VALUE")
rc_case("V-RC-11", "run_config: a duplicate job is refused", run_config(jobs=[run_config()["jobs"][0], run_config()["jobs"][0]]), 4, "DUPLICATE_JOB")
rc_case("V-RC-12", "run_config: a malformed run ID is refused", run_config(), 4, "BAD_VALUE", run_id="run-xyz")
rc_case("V-RC-13", "run_config: a manifestPath other than datasets/dataset-manifest.yaml is refused", run_config(snapshot__manifestPath="datasets/other.yaml"), 4, "BAD_VALUE")
c = run_config()
c["command"] = "bash -c id"
rc_case("V-RC-14", "run_config: an unknown key (e.g. a command) is refused", c, 4, "UNKNOWN_KEY")


def real_manifest_snapshot():
    path = os.path.join(ROOT, "datasets", "dataset-manifest.yaml")
    lines = open(path, encoding="utf-8").read().splitlines()
    for i, line in enumerate(lines):
        if line.strip() == "- sample_id: dblp-real-prefix-subset-v2":
            ind = len(line) - len(line.lstrip())
            for nxt in lines[i + 1:]:
                if nxt.strip() and (len(nxt) - len(nxt.lstrip())) <= ind:
                    break
                m = re.match(r"^\s*[a-z_]*sha256:\s*([0-9a-f]{64})\s*$", nxt)
                if m:
                    return path, m.group(1)
    return path, None


real_path, real_sha = real_manifest_snapshot()
if real_sha is None:
    report("V-RC-15", "run_config: binds a real sample from datasets/dataset-manifest.yaml", ["no sha256 line found for dblp-real-prefix-subset-v2"])
else:
    rc_case("V-RC-15", "run_config: binds the real sample dblp-real-prefix-subset-v2 from datasets/dataset-manifest.yaml",
            run_config(snapshot__id="dblp-real-prefix-subset-v2", snapshot__sha256=real_sha), 0, manifest=real_path)

# ======================================================================== plan_summary.py


def rc_(addr, rtype, actions, mode="managed", **extra):
    d = {"address": addr, "mode": mode, "type": rtype, "change": dict({"actions": actions}, **extra)}
    return d


def plan_doc(changes, **over):
    p = {"format_version": "1.2", "terraform_version": "1.9.8", "resource_changes": changes}
    p.update(over)
    return p


def ps_case(cid, desc, plan, detailed, rc, reason=None, check=None):
    path = write("ps/%s.json" % cid, plan)
    case(cid, desc, "plan_summary", ["summarize", "--plan-json", path, "--detailed-exitcode", str(detailed)], rc, reason, check=check)


MIXED = plan_doc([
    rc_("aws_cloudwatch_dashboard.a", "aws_cloudwatch_dashboard", ["create"]),
    rc_("aws_cloudwatch_dashboard.b", "aws_cloudwatch_dashboard", ["update"]),
    rc_("aws_cloudwatch_dashboard.c", "aws_cloudwatch_dashboard", ["delete"]),
    rc_("aws_cloudwatch_dashboard.d", "aws_cloudwatch_dashboard", ["delete", "create"]),
    rc_("aws_cloudwatch_dashboard.e", "aws_cloudwatch_dashboard", ["create", "delete"]),
    rc_("aws_cloudwatch_dashboard.f", "aws_cloudwatch_dashboard", ["no-op"]),
    rc_("aws_cloudwatch_dashboard.g", "aws_cloudwatch_dashboard", ["read"]),
    rc_("aws_cloudwatch_dashboard.h", "aws_cloudwatch_dashboard", ["forget"]),
    rc_("data.aws_caller_identity.i", "aws_caller_identity", ["create"], mode="data"),
])


def counts_check(want):
    def chk(code, out, err):
        got = json.loads(out)["counts"]
        return None if got == want else "counts %s, expected %s" % (got, want)
    return chk


ps_case("V-PS-01", "plan_summary: counts match Terraform (replace counts in add and destroy; no-op, read and data ignored)", MIXED, 2, 0,
        check=counts_check({"add": 3, "change": 1, "destroy": 3, "replace": 2, "forget": 1}))


def list_check(key, addrs, review=None):
    def chk(code, out, err):
        s = json.loads(out)
        got = sorted(x["address"] for x in s[key])
        if got != sorted(addrs):
            return "%s lists %s, expected %s" % (key, got, sorted(addrs))
        if review is not None and s["humanReviewRequired"] is not review:
            return "humanReviewRequired is %s, expected %s" % (s["humanReviewRequired"], review)
        return None
    return chk


ps_case("V-PS-02", "plan_summary: IAM and resource-policy changes are listed", plan_doc([
    rc_("aws_iam_role.r", "aws_iam_role", ["create"]), rc_("aws_s3_bucket_policy.p", "aws_s3_bucket_policy", ["update"]),
    rc_("aws_cloudwatch_dashboard.x", "aws_cloudwatch_dashboard", ["create"])]), 2, 0, check=list_check("iamChanges", ["aws_iam_role.r", "aws_s3_bucket_policy.p"], True))
ps_case("V-PS-03", "plan_summary: stateful replacement and deletion are listed (DynamoDB replace, S3 bucket delete)", plan_doc([
    rc_("aws_dynamodb_table.t", "aws_dynamodb_table", ["delete", "create"]), rc_("aws_s3_bucket.b", "aws_s3_bucket", ["delete"]),
    rc_("aws_s3_bucket.c", "aws_s3_bucket", ["update"])]), 2, 0, check=list_check("statefulReplacementsOrDeletions", ["aws_dynamodb_table.t", "aws_s3_bucket.b"], True))
ps_case("V-PS-04", "plan_summary: high-cost creations are listed (Neptune, NAT gateway), a high-cost deletion is not", plan_doc([
    rc_("aws_neptune_cluster.n", "aws_neptune_cluster", ["create"]), rc_("aws_nat_gateway.g", "aws_nat_gateway", ["create"]),
    rc_("aws_emr_cluster.e", "aws_emr_cluster", ["delete"])]), 2, 0, check=list_check("highCostResources", ["aws_neptune_cluster.n", "aws_nat_gateway.g"], True))
ps_case("V-PS-05", "plan_summary: network exposure changes are listed", plan_doc([
    rc_("aws_security_group_rule.in", "aws_security_group_rule", ["create"])]), 2, 0, check=list_check("networkExposureChanges", ["aws_security_group_rule.in"], True))
ps_case("V-PS-06", "plan_summary: a harmless create alone needs no human-review flag", plan_doc([
    rc_("aws_cloudwatch_dashboard.x", "aws_cloudwatch_dashboard", ["create"])]), 2, 0, check=list_check("iamChanges", [], False))
ps_case("V-PS-07", "plan_summary: detailed exit 0 with resource changes is INCONSISTENT and fails", plan_doc([rc_("aws_cloudwatch_dashboard.x", "aws_cloudwatch_dashboard", ["create"])]), 0, 1,
        check=lambda c, o, e: None if json.loads(o)["verdict"] == "FAIL" else "verdict is not FAIL")
ps_case("V-PS-08", "plan_summary: detailed exit 2 with output changes only is OUTPUT_OR_DRIFT_ONLY", plan_doc([], output_changes={"x": {"actions": ["create"]}}), 2, 0,
        check=lambda c, o, e: None if json.loads(o)["consistency"] == "OUTPUT_OR_DRIFT_ONLY" else "consistency differs")
ps_case("V-PS-09", "plan_summary: detailed exit 2 with nothing changed is INCONSISTENT and fails", plan_doc([]), 2, 1)
ps_case("V-PS-10", "plan_summary: unknown action combinations are refused", plan_doc([rc_("aws_s3_bucket.b", "aws_s3_bucket", ["create", "update"])]), 2, 4, "UNKNOWN_ACTIONS")
ps_case("V-PS-11", "plan_summary: a document without format_version is not a plan", {"resource_changes": []}, 2, 4, "NOT_A_PLAN")
case("V-PS-12", "plan_summary: --detailed-exitcode 1 has no summary (usage error)", "plan_summary",
     ["summarize", "--plan-json", write("ps/x.json", plan_doc([])), "--detailed-exitcode", "1"], 2, "BAD_ARGUMENT")
dup_plan = '{"format_version": "1.2", "format_version": "1.2", "resource_changes": []}'
case("V-PS-13", "plan_summary: duplicate JSON keys are refused", "plan_summary", ["summarize", "--plan-json", write("ps/dup.json", dup_plan), "--detailed-exitcode", "2"], 4, "DUPLICATE_KEY")
MARK_A, MARK_B, MARK_C, MARK_D = ("SENSITIVE-MARKER-%s" % os.urandom(6).hex() for _ in range(4))
sens = plan_doc([
    rc_("aws_db_instance.d", "aws_db_instance", ["update"], before={"password": MARK_A, "name": "db"}, after={"password": MARK_B, "name": "db"},
        before_sensitive={"password": True}, after_sensitive={"password": True}),
    rc_("aws_ssm_parameter.p", "aws_ssm_parameter", ["create"], after={"values": [MARK_C, "plain"]}, after_sensitive={"values": [True, False]}),
], variables={"db_password": {"value": MARK_D}}, output_changes={})
sp = write("ps/sensitive.json", sens)


def redact_check(code, out, err):
    for m in (MARK_A, MARK_B, MARK_C, MARK_D):
        if m in out:
            return "a sensitive or variable value survived redaction"
    o = json.loads(out)
    if o["variables"]["db_password"]["value"] != "(redacted)":
        return "variables are not redacted"
    if "plain" not in out:
        return "a non-sensitive value was lost"
    return None


case("V-PS-14", "plan_summary redact: sensitive values (nested and in lists) and all variables are removed", "plan_summary", ["redact", "--plan-json", sp], 0, check=redact_check)
s_bytes = json.dumps(SUMMARY).encode()
s_path = write("ps/summary.json", s_bytes)
meta_args = ["meta", "--plan-sha256", PLAN_SHA, "--commit", HEAD, "--dirty", "false", "--env", ENVN, "--account", ACCOUNT, "--region", REGION, "--created-at", ts(NOW), "--summary", s_path]
case("V-PS-15", "plan_summary meta: binds the plan SHA-256 and the SHA-256 of the exact summary bytes", "plan_summary", meta_args + ["--label", "REAL_INTEGRATED"], 0,
     check=lambda c, o, e: None if json.loads(o)["summarySha256"] == sha(s_bytes) and json.loads(o)["planSha256"] == PLAN_SHA else "digests differ")
case("V-PS-16", "plan_summary meta: an unknown label is a usage error", "plan_summary", meta_args + ["--label", "PRODUCTION"], 2, "BAD_ARGUMENT")
bad_s = write("ps/summary-fail.json", dict(SUMMARY, verdict="FAIL"))
case("V-PS-17", "plan_summary meta: a FAIL summary cannot become plan meta", "plan_summary",
     [a if a != s_path else bad_s for a in meta_args] + ["--label", "REAL_INTEGRATED"], 4, "SUMMARY_NOT_USABLE")

# ======================================================================== repo_gates.py

FULL = ("constitution", "guard-fixtures", "settings-json", "shell-syntax", "python-compile", "shellcheck", "secret-scan", "terraform", "script-tests", "sbt-check")


def results(lines):
    return write("rg/results-%s.txt" % hashlib.md5(repr(lines).encode()).hexdigest()[:10], "".join("GATE=%s STATUS=%s DETAIL=x\n" % l for l in lines))


case("V-RG-01", "repo_gates verdict: full mode with every gate PASS is FULL_PASS", "repo_gates", ["verdict", "--mode", "full", "--results", results([(g, "PASS") for g in FULL])], 0, verdict="FULL_PASS")
case("V-RG-02", "repo_gates verdict: full mode with one PENDING is INCOMPLETE (exit 3), never FULL_PASS", "repo_gates",
     ["verdict", "--mode", "full", "--results", results([(g, "PENDING" if g == "shellcheck" else "PASS") for g in FULL])], 3, verdict="INCOMPLETE", lacks=("FULL_PASS",))
case("V-RG-03", "repo_gates verdict: full mode with a gate line missing is INCOMPLETE", "repo_gates",
     ["verdict", "--mode", "full", "--results", results([(g, "PASS") for g in FULL[:-1]])], 3, verdict="INCOMPLETE", lacks=("FULL_PASS",), has=(r"^PENDING=sbt-check$",))
case("V-RG-04", "repo_gates verdict: FAIL wins over PENDING", "repo_gates",
     ["verdict", "--mode", "full", "--results", results([(g, "FAIL" if g == "sbt-check" else ("PENDING" if g == "shellcheck" else "PASS")) for g in FULL])], 1, verdict="FAIL")
case("V-RG-05", "repo_gates verdict: a passing subset is SUBSET_PASS, never FULL_PASS", "repo_gates",
     ["verdict", "--mode", "subset", "--subset", "static", "--results", results([(g, "PASS") for g in FULL[:5]])], 0, lacks=("FULL_PASS",),
     check=lambda c, o, e: None if "VERDICT=SUBSET_PASS scope=constitution,guard-fixtures,settings-json,shell-syntax,python-compile" in o else "no SUBSET_PASS scope line")
case("V-RG-06", "repo_gates verdict: a gate outside the subset in the results is UNEXPECTED_GATE", "repo_gates",
     ["verdict", "--mode", "subset", "--subset", "sbt", "--results", results([("sbt-check", "PASS"), ("shellcheck", "PASS")])], 1, "UNEXPECTED_GATE")
case("V-RG-07", "repo_gates verdict: a malformed results line fails", "repo_gates", ["verdict", "--mode", "full", "--results", write("rg/bad.txt", "GATE=sbt-check STATUS=OK DETAIL=x\n")], 1, "MALFORMED_RESULTS")
FR = os.path.join(WORK, "fakerepo-rg")
for d in ("modules", "target", "docs/agent-runs/phase-05", "docs/agent-runs/phase-13"):
    os.makedirs(os.path.join(FR, d), exist_ok=True)
outside = os.path.join(WORK, "rg-outside")
os.makedirs(outside, exist_ok=True)


def ev_case(cid, desc, path, operator, rc, reason=None, has=()):
    case(cid, desc, "repo_gates", ["evidence-dir", "--repo-root", FR, "--path", path, "--operator", operator], rc, reason, has=has)


ev_case("V-RG-08", "repo_gates evidence-dir: a new directory outside the repository is accepted", os.path.join(outside, "run1"), "false", 0, has=(r"^PLACEMENT=outside-repository$",))
ev_case("V-RG-09", "repo_gates evidence-dir: tracked source (modules/) is refused", os.path.join(FR, "modules", "run1"), "false", 4, "EVIDENCE_IN_TRACKED_SOURCE")
ev_case("V-RG-10", "repo_gates evidence-dir: the ignored target/ directory is accepted", os.path.join(FR, "target", "run1"), "true", 0)
ev_case("V-RG-11", "repo_gates evidence-dir: docs/agent-runs/phase-05 is refused", os.path.join(FR, "docs/agent-runs/phase-05", "run1"), "false", 4, "EVIDENCE_IN_TRACKED_SOURCE")
ev_case("V-RG-12", "repo_gates evidence-dir: an operator may not write under docs/agent-runs", os.path.join(FR, "docs/agent-runs/phase-13", "run1"), "true", 4, "EVIDENCE_IN_TRACKED_SOURCE")
ev_case("V-RG-13", "repo_gates evidence-dir: an existing directory is never reused", outside, "false", 4, "RUN_DIR_EXISTS")
ev_case("V-RG-14", "repo_gates evidence-dir: a relative path is a usage error", "relative/run1", "false", 2, "BAD_ARGUMENT")
ev_case("V-RG-15", "repo_gates evidence-dir: a '..' segment is refused", os.path.join(outside, "..", "run1"), "false", 4, "BAD_PATH")
lnk = os.path.join(WORK, "rg-link-into-repo")
if not os.path.lexists(lnk):
    os.symlink(os.path.join(FR, "modules"), lnk)
ev_case("V-RG-16", "repo_gates evidence-dir: a symlinked parent that resolves into tracked source is refused", os.path.join(lnk, "run1"), "false", 4, "EVIDENCE_IN_TRACKED_SOURCE")
case("V-RG-17", "repo_gates context: an environment name with traversal is refused", "repo_gates", ["context", "--env", "../prod", "--account", ACCOUNT, "--region", REGION], 4, "BAD_VALUE")
case("V-RG-18", "repo_gates context: an observed caller account differing from --account is refused", "repo_gates",
     ["context", "--env", ENVN, "--account", ACCOUNT, "--region", REGION, "--observed-account", "999988887777"], 4, "ACCOUNT_MISMATCH")

# ======================================================================== package_manifest.py

PR = os.path.join(WORK, "fakerepo-pm")
HJ = os.path.join(PR, "modules/hadoop/target/scala-3.3.9/h-assembly.jar")
SJ = os.path.join(PR, "modules/spark/target/scala-2.12/s-assembly.jar")
for p, b in ((HJ, b"hadoop jar"), (SJ, b"spark jar bytes")):
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "wb") as f:
        f.write(b)


def q_case(cid, desc, log, rc, reason=None, has=()):
    case(cid, desc, "package_manifest", ["sbt-query", "--log", write("pm/%s.log" % cid, log), "--root", PR], rc, reason, has=has)


q_case("V-PM-01", "package_manifest sbt-query: one path per project and the main class are resolved, repository-relative",
       "[info] welcome\n[info] %s\n[info] %s\n[info] None\n" % (HJ, SJ), 0,
       has=(r"^HADOOP_JAR=modules/hadoop/target/scala-3.3.9/h-assembly.jar$", r"^SPARK_JAR=modules/spark/target/scala-2.12/s-assembly.jar$", r"^SERVICES_MAIN_CLASS=NONE$"))
q_case("V-PM-02", "package_manifest sbt-query: ANSI colour codes are stripped before matching",
       "\x1b[0m[\x1b[0m\x1b[0minfo\x1b[0m] \x1b[0m%s\n[info] %s\n[info] Some(a.b.Main)\n" % (HJ, SJ), 0, has=(r"^SERVICES_MAIN_CLASS=a\.b\.Main$",))
q_case("V-PM-03", "package_manifest sbt-query: two distinct hadoop paths are ambiguous", "[info] %s\n[info] %s\n[info] %s\n[info] None\n" % (HJ, HJ.replace("h-assembly", "h2"), SJ), 1, "JAR_PATH_AMBIGUOUS")
q_case("V-PM-04", "package_manifest sbt-query: no spark path fails closed", "[info] %s\n[info] None\n" % HJ, 1, "JAR_PATH_AMBIGUOUS")
q_case("V-PM-05", "package_manifest sbt-query: two main-class lines fail closed", "[info] %s\n[info] %s\n[info] None\n[info] Some(a.Main)\n" % (HJ, SJ), 1, "MAIN_CLASS_UNKNOWN")
q_case("V-PM-06", "package_manifest sbt-query: an [warn]/[error]-prefixed path is not accepted as a result", "[warn] %s\n[info] %s\n[info] None\n" % (HJ, SJ), 1, "JAR_PATH_AMBIGUOUS")


def pm_validate(cid, desc, m, rc, reason=None, clean="true", root=True):
    args = ["validate", "--manifest", write("pm/%s.json" % cid, m), "--head", HEAD, "--require-clean", clean]
    if root:
        args += ["--root", PR]
    case(cid, desc, "package_manifest", args, rc, reason)


real_arts = [
    {"name": "hadoop", "sbtProject": "hadoop", "scala": "3", "coreVariant": "core", "path": os.path.relpath(HJ, PR), "sizeBytes": 10, "sha256": sha(b"hadoop jar")},
    {"name": "sparkAnalytics", "sbtProject": "sparkAnalytics", "scala": "2.12", "coreVariant": "core212", "path": os.path.relpath(SJ, PR), "sizeBytes": 15, "sha256": sha(b"spark jar bytes")},
]
pm_validate("V-PM-07", "package_manifest validate: a clean manifest matching the jars is valid", pkg_manifest(artifacts=real_arts), 0)
pm_validate("V-PM-08", "package_manifest validate: --require-clean true refuses a dirty package", pkg_manifest(artifacts=real_arts, dirty=True), 4, "PACKAGE_DIRTY")
pm_validate("V-PM-09", "package_manifest validate: a registry digest is never accepted from package.sh", pkg_manifest(artifacts=real_arts, serviceImage={"status": "PENDING", "registryDigest": "sha256:" + "a" * 64}), 4, "UNEXPECTED_DIGEST")
pm_validate("V-PM-10", "package_manifest validate: a jar whose bytes changed fails", pkg_manifest(artifacts=[dict(real_arts[0], sha256=sha(b"x")), real_arts[1]]), 1, "ARTIFACT_CHANGED")
pm_validate("V-PM-11", "package_manifest validate: the spark artifact on Scala 3 / core is a boundary violation",
            pkg_manifest(artifacts=[real_arts[0], dict(real_arts[1], scala="3", coreVariant="core")]), 4, "SCALA_BOUNDARY")
pm_validate("V-PM-12", "package_manifest validate: a short (non 40-hex) sourceCommit is refused", pkg_manifest(artifacts=real_arts, sourceCommit=HEAD[:12]), 4, "BAD_VALUE")
case("V-PM-13", "package_manifest build: records full SHA, dirty flag, sizes and SHA-256 of the exact jar bytes", "package_manifest",
     ["build", "--root", PR, "--commit", HEAD, "--dirty", "true", "--created-at", ts(NOW), "--label", "LOCAL_FIXTURE",
      "--hadoop-jar", os.path.relpath(HJ, PR), "--spark-jar", os.path.relpath(SJ, PR), "--services-main", "NONE"], 0,
     check=lambda c, o, e: None if (json.loads(o)["sourceCommit"] == HEAD and json.loads(o)["dirty"] is True
                                    and [a["sha256"] for a in json.loads(o)["artifacts"]] == [sha(b"hadoop jar"), sha(b"spark jar bytes")]
                                    and json.loads(o)["serviceImage"]["status"] == "PENDING") else "manifest content differs")

# ======================================================================== smoke_checks.py (direct)

case("V-SM-01", "smoke_checks smoke-data: the P10 fixture smoke data is valid for LOCAL_FIXTURE", "smoke_checks", ["smoke-data", "--file", FIXTURE, "--label", "LOCAL_FIXTURE"], 0, verdict="SMOKE_DATA_VALID")
case("V-SM-02", "smoke_checks smoke-data: the LOCAL_FIXTURE smoke data is refused for REAL_INTEGRATED (live)", "smoke_checks", ["smoke-data", "--file", FIXTURE, "--label", "REAL_INTEGRATED"], 4, "LABEL_MISMATCH")
case("V-SM-03", "smoke_checks request-body: the fixture reproduces the O4 POST body byte for byte", "smoke_checks", ["request-body", "--file", FIXTURE], 0,
     check=lambda c, o, e: None if sha(o.encode("utf-8")) == P10_REQUEST_SHA256 else "request body SHA-256 %s differs from O4/http/3.request" % sha(o.encode("utf-8")))
fx = json.load(open(FIXTURE, encoding="utf-8"))


def sd_case(cid, desc, mutate, rc, reason):
    d = json.loads(json.dumps(fx))
    mutate(d)
    case(cid, desc, "smoke_checks", ["smoke-data", "--file", write("sm/%s.json" % cid, d), "--label", "LOCAL_FIXTURE"], rc, reason)


sd_case("V-SM-04", "smoke_checks smoke-data: a SYNCHRONOUS execution mode is refused", lambda d: d["query"]["request"].update(execution={"mode": "SYNCHRONOUS"}), 4, "BAD_VALUE")
sd_case("V-SM-05", "smoke_checks smoke-data: misuseLimit equal to pageLimit is refused", lambda d: d["graph"].update(misuseLimit=2), 4, "BAD_VALUE")
sd_case("V-SM-06", "smoke_checks smoke-data: an unknown key is refused", lambda d: d.update(comment="x"), 4, "UNKNOWN_KEY")
sd_case("V-SM-07", "smoke_checks smoke-data: an edge type outside the allowlist is refused", lambda d: d["graph"].update(edgeTypes=["CITES"]), 4, "BAD_VALUE")
TOKEN = "sc-test-" + os.urandom(16).hex()
a_ok = write("sm/auth-ok.header", "Authorization: Bearer %s\n" % TOKEN, 0o600)
a_loose = write("sm/auth-loose.header", "Authorization: Bearer %s\n" % TOKEN, 0o644)
a_group = write("sm/auth-group.header", "Authorization: Bearer %s\n" % TOKEN, 0o640)
a_two = write("sm/auth-two.header", "Authorization: Bearer %s\nX-Other: 1\n" % TOKEN, 0o600)
a_link = os.path.join(V, "sm", "auth-link.header")
if os.path.lexists(a_link):
    os.unlink(a_link)
os.symlink(a_ok, a_link)
case("V-SM-08", "smoke_checks auth-header: a mode-600 single Bearer line is accepted and never echoed", "smoke_checks", ["auth-header", "--file", a_ok, "--label", "LOCAL_FIXTURE"], 0, lacks=(re.escape(TOKEN),))
case("V-SM-09", "smoke_checks auth-header: mode 644 is refused", "smoke_checks", ["auth-header", "--file", a_loose, "--label", "LOCAL_FIXTURE"], 4, "AUTH_FILE_TOO_OPEN", lacks=(re.escape(TOKEN),))
case("V-SM-10", "smoke_checks auth-header: mode 640 is refused", "smoke_checks", ["auth-header", "--file", a_group, "--label", "LOCAL_FIXTURE"], 4, "AUTH_FILE_TOO_OPEN")
case("V-SM-11", "smoke_checks auth-header: a symlink is refused", "smoke_checks", ["auth-header", "--file", a_link, "--label", "LOCAL_FIXTURE"], 4, "AUTH_FILE_NOT_REGULAR")
case("V-SM-12", "smoke_checks auth-header: a second header line is refused", "smoke_checks", ["auth-header", "--file", a_two, "--label", "LOCAL_FIXTURE"], 4, "AUTH_FILE_SHAPE", lacks=(re.escape(TOKEN),))


def url_case(cid, desc, label, q, rc, reason=None):
    case(cid, desc, "smoke_checks", ["urls", "--label", label, "--query-url", q, "--evidence-url", "http://127.0.0.1:1", "--graph-url", "http://127.0.0.1:2"]
         if label == "LOCAL_FIXTURE" else ["urls", "--label", label, "--query-url", q, "--evidence-url", "https://e.example.org", "--graph-url", "https://g.example.org"], rc, reason)


url_case("V-SM-13", "smoke_checks urls: loopback http is accepted for LOCAL_FIXTURE", "LOCAL_FIXTURE", "http://127.0.0.1:18081", 0)
url_case("V-SM-14", "smoke_checks urls: a non-loopback host is refused for LOCAL_FIXTURE", "LOCAL_FIXTURE", "http://192.0.2.10:18081", 4, "URL_NOT_ALLOWED")
url_case("V-SM-15", "smoke_checks urls: 127.0.0.2 is not on the loopback allowlist", "LOCAL_FIXTURE", "http://127.0.0.2:18081", 4, "URL_NOT_ALLOWED")
url_case("V-SM-16", "smoke_checks urls: https is refused for LOCAL_FIXTURE", "LOCAL_FIXTURE", "https://127.0.0.1:18081", 4, "URL_NOT_ALLOWED")
url_case("V-SM-17", "smoke_checks urls: userinfo tricks are refused", "LOCAL_FIXTURE", "http://127.0.0.1:80@192.0.2.10:18081", 4, "URL_NOT_ALLOWED")
url_case("V-SM-18", "smoke_checks urls: plain http is refused for REAL_INTEGRATED", "REAL_INTEGRATED", "http://q.example.org", 4, "URL_NOT_ALLOWED")
case("V-SM-19", "smoke_checks metric: an absent P9 counter is PENDING (exit 3), never a pass", "smoke_checks", ["metric", "--file", write("sm/m-absent.txt", "p10_service_info{unit=\"query-api\"} 1\n")], 3, verdict="PENDING")
case("V-SM-20", "smoke_checks metric: a duplicated P9 counter fails", "smoke_checks", ["metric", "--file", write("sm/m-dup.txt", 'p10_p9_runs_total{unit="query-api"} 1\np10_p9_runs_total{unit="query-api"} 2\n')], 1, "METRIC_AMBIGUOUS")
case("V-SM-21", "smoke_checks p9-count: an increase across the replay fails", "smoke_checks", ["p9-count", "--before", "1", "--after", "2"], 1, "P9_RAN_AGAIN")
case("V-SM-22", "smoke_checks p9-count: a counter of 0 after a successful job does not observe runs", "smoke_checks", ["p9-count", "--before", "0", "--after", "0"], 1, "P9_NOT_OBSERVED")
for name, content in (("s202", "202"), ("s200", "200"), ("h", "HTTP/1.1 202 Accepted\r\nIdempotency-Replayed: true\r\n\r\n"), ("b1", '{"a":1}'), ("b2", '{"a":1} ')):
    write("sm/r-%s" % name, content)
R = lambda n: os.path.join(V, "sm", "r-" + n)
case("V-SM-23", "smoke_checks replay: a 200 replay fails", "smoke_checks", ["replay", "--first-status", R("s202"), "--first-body", R("b1"), "--replay-status", R("s200"), "--replay-headers", R("h"), "--replay-body", R("b1")], 1, "REPLAY_STATUS")
case("V-SM-24", "smoke_checks replay: one extra byte fails", "smoke_checks", ["replay", "--first-status", R("s202"), "--first-body", R("b1"), "--replay-status", R("s202"), "--replay-headers", R("h"), "--replay-body", R("b2")], 1, "REPLAY_BYTES")
case("V-SM-25", "smoke_checks graph-query: a cursor carrying '&' (parameter injection) is refused", "smoke_checks", ["graph-query", "--smoke-data", FIXTURE, "--limit", "misuse", "--cursor", "abc&limit=2"], 4, "BAD_CURSOR")
case("V-SM-26", "smoke_checks graph-query: the misuse query repeats every fingerprinted parameter with the misuse limit", "smoke_checks",
     ["graph-query", "--smoke-data", FIXTURE, "--limit", "misuse", "--cursor", "abc_DEF-1"], 0, has=(r"^GRAPH_QUERY=limit=3&edgeTypes=COAUTHORED_WITH&cursor=abc_DEF-1$",))
write("sm/job-cancel.json", '{"jobId":"job-%s","queryId":"qry-%s","state":"CANCELLED"}' % ("A" * 26, "B" * 26))
write("sm/s200", "200")
case("V-SM-27", "smoke_checks job: an unknown terminal state fails at once", "smoke_checks",
     ["job", "--status", os.path.join(V, "sm/s200"), "--body", os.path.join(V, "sm/job-cancel.json"), "--job-id", "job-" + "A" * 26, "--query-id", "qry-" + "B" * 26], 1, verdict="FAIL")

# ======================================================================== experiment_manifest.py (direct)

case("V-EM-01", "experiment_manifest check: a LOCAL_FIXTURE manifest is refused in live mode", "experiment_manifest", ["check", "--manifest", write("em/f.json", EXP), "--mode", "live"], 4, "FIXTURE_NOT_LIVE")
case("V-EM-02", "experiment_manifest check: a metric location at an S3 bucket root is refused", "experiment_manifest",
     ["check", "--manifest", write("em/loc.json", dict(EXP, metrics=[{"name": "p95", "location": "s3://sc-dev-bucket/"}])), "--mode", "validate"], 4, "BAD_VALUE")
case("V-EM-03", "experiment_manifest check: a REAL_INTEGRATED manifest passes structural checks in live mode", "experiment_manifest",
     ["check", "--manifest", write("em/real.json", dict(EXP, evidenceLabel="REAL_INTEGRATED")), "--mode", "live"], 0, verdict="MANIFEST_VALID")

# ======================================================================== WO-P13-T1R1: F-2 (cleanup scope root)

inv_case("V-CI-35", "cleanup_inventory (F-2): the declared s3 scope prefix WITHOUT its trailing slash is not a target", 4, "OUT_OF_SCOPE",
         {"locator": "s3://sc-dev-bucket/runs/dev"})
inv_case("V-CI-36", "cleanup_inventory (F-2): the s3 scope prefix with a doubled trailing slash is refused", 4, "PATH_TRAVERSAL",
         {"locator": "s3://sc-dev-bucket/runs/dev//"})
TWO_PREFIX_SCOPE = {"s3Prefixes": ["s3://sc-dev-bucket/runs/dev/", "s3://sc-dev-bucket/runs/qa/"], "localRoots": ["/srv/scholarchain/tmp"], "resourceNamePrefix": "sc-dev-"}
S3_T = {"id": "t-x", "kind": "s3-prefix", "retentionClass": "ephemeral", "requestedDecision": "DELETE", "reason": "test"}
inv_case("V-CI-37", "cleanup_inventory (F-2): the root of the SECOND declared s3 prefix is not a target either", 4, "OUT_OF_SCOPE",
         inv=inventory(scope=TWO_PREFIX_SCOPE, targets=[dict(S3_T, locator="s3://sc-dev-bucket/runs/qa/")]))
inv_case("V-CI-38", "cleanup_inventory (F-2 control): a prefix strictly below the second declared s3 prefix is a DELETE candidate", 0,
         inv=inventory(scope=TWO_PREFIX_SCOPE, targets=[dict(S3_T, locator="s3://sc-dev-bucket/runs/qa/run-1/")]), has=(r"^DELETE_TARGETS=t-x$",))
inv_case("V-CI-39", "cleanup_inventory (F-2): the declared local root with a trailing slash is not a target", 4, "OUT_OF_SCOPE",
         {"kind": "local-path", "locator": "/srv/scholarchain/tmp/"})


def cleanup_gate_root(cid, desc, locator):
    data = json.dumps(inventory(targets=[dict(S3_T, locator=locator)])).encode()
    path = write("gate/%s/inventory.json" % cid, data)
    case(cid, desc, "operator_gate", ["cleanup"] + common() + ["--inventory", path, "--inventory-sha256", sha(data)], 4, "OUT_OF_SCOPE")


cleanup_gate_root("V-OG-49", "operator_gate cleanup (F-2): the s3 scope root with its trailing slash is refused at the gate", "s3://sc-dev-bucket/runs/dev/")
cleanup_gate_root("V-OG-50", "operator_gate cleanup (F-2): the s3 scope root without a trailing slash is refused at the gate", "s3://sc-dev-bucket/runs/dev")

# ======================================================================== WO-P13-T1R1: O-3 (smoke URL rules)


def urls_case(cid, desc, label, rc, reason=None, q=None, e=None, g=None, m=None, has=(), lacks=()):
    d = {"LOCAL_FIXTURE": ("http://127.0.0.1:1", "http://127.0.0.1:2", "http://127.0.0.1:3"),
         "REAL_INTEGRATED": ("https://q.example.org", "https://e.example.org", "https://g.example.org")}[label]
    args = ["urls", "--label", label, "--query-url", q or d[0], "--evidence-url", e or d[1], "--graph-url", g or d[2]]
    if m is not None:
        args += ["--metrics-url", m]
    if rc != 0:
        lacks = tuple(lacks) + (r"^VERDICT=URLS_OK$", r"^METRICS_SCOPE=")
    case(cid, desc, "smoke_checks", args, rc, reason, has=has, lacks=lacks)


urls_case("V-SM-28", "smoke_checks urls (O-3 control): REAL_INTEGRATED https DNS names are accepted; no metrics URL gives METRICS_SCOPE=UNSPECIFIED",
          "REAL_INTEGRATED", 0, has=(r"^METRICS_SCOPE=UNSPECIFIED$",))
urls_case("V-SM-29", "smoke_checks urls (O-3 control): a REAL_INTEGRATED https DNS /metrics URL gives METRICS_SCOPE=SUPPLIED_URL_ONLY",
          "REAL_INTEGRATED", 0, m="https://m.example.org/metrics", has=(r"^METRICS_SCOPE=SUPPLIED_URL_ONLY$",))
urls_case("V-SM-30", "smoke_checks urls (O-3 control): LOCAL_FIXTURE localhost and [::1] with a loopback /metrics give METRICS_SCOPE=LOCAL_FIXTURE_LOOPBACK",
          "LOCAL_FIXTURE", 0, q="http://localhost:1", e="http://[::1]:2", m="http://127.0.0.1:1/metrics", has=(r"^METRICS_SCOPE=LOCAL_FIXTURE_LOOPBACK$",))
n = 31
for u in ("https://127.0.0.1", "https://127.0.0.1:8443", "https://localhost", "https://localhost:8443", "https://api.localhost",
          "https://q.example.localhost", "https://[::1]", "https://[::1]:8443", "https://0x7f.0.0.1", "https://0x7f000001", "https://2130706433",
          "https://017700000001", "https://127.1", "https://0177.0.0.1", "https://192.0.2.10", "https://[::ffff:127.0.0.1]",
          "http://q.example.org", "http://q.example.org:443", "https://LOCALHOST", "https://localhost./", "https://q.example.org@127.0.0.1",
          "https://127.0.0.1#@q.example.org", "https://user:pw@q.example.org"):
    urls_case("V-SM-%02d" % n, "smoke_checks urls (O-3): REAL_INTEGRATED refuses the query URL %s" % u, "REAL_INTEGRATED", 4, "URL_NOT_ALLOWED", q=u)
    n += 1
urls_case("V-SM-%02d" % n, "smoke_checks urls (O-3): REAL_INTEGRATED refuses a loopback evidence URL", "REAL_INTEGRATED", 4, "URL_NOT_ALLOWED", e="https://127.0.0.1")
n += 1
urls_case("V-SM-%02d" % n, "smoke_checks urls (O-3): REAL_INTEGRATED refuses a localhost graph URL", "REAL_INTEGRATED", 4, "URL_NOT_ALLOWED", g="https://localhost")
n += 1
for m in ("http://127.0.0.1:18081/metrics", "https://127.0.0.1/metrics", "https://localhost/metrics", "https://metrics.localhost/metrics",
          "https://[::1]/metrics", "https://0x7f.0.0.1/metrics", "http://m.example.org/metrics", "https://m.example.org/other"):
    urls_case("V-SM-%02d" % n, "smoke_checks urls (O-3): REAL_INTEGRATED refuses the metrics URL %s (never counted)" % m, "REAL_INTEGRATED", 4, "URL_NOT_ALLOWED", m=m)
    n += 1
for u in ("http://q.example.org:18081", "http://localhost.localdomain:18081", "http://127.0.0.1.nip.io:18081", "http://0x7f.0.0.1:18081",
          "http://2130706433:18081", "http://127.1:18081", "http://[::ffff:127.0.0.1]:18081", "http://localhost"):
    urls_case("V-SM-%02d" % n, "smoke_checks urls (O-3): LOCAL_FIXTURE refuses the non-allowlisted query URL %s" % u, "LOCAL_FIXTURE", 4, "URL_NOT_ALLOWED", q=u)
    n += 1
for m in ("http://192.0.2.10:1/metrics", "http://m.example.org:1/metrics", "http://127.0.0.1:1/other", "https://127.0.0.1:1/metrics"):
    urls_case("V-SM-%02d" % n, "smoke_checks urls (O-3): LOCAL_FIXTURE refuses the metrics URL %s" % m, "LOCAL_FIXTURE", 4, "URL_NOT_ALLOWED", m=m)
    n += 1

# ======================================================================== WO-P13-T1R2: F-1 (recordDigest)
# Every case first proves its ORIGINAL record validates with its own evidence (so the refusal is not
# vacuous), then re-issues the record with one change while keeping the original provenance.evidence,
# and requires EVIDENCE_DOES_NOT_QUOTE_RECORD_DIGEST. The evidence quotes the independent digest.


def two_runs(cid, desc, runs):
    """runs: list of (label, validator, args, rc, reason, verdict, has, lacks). Every run must match."""
    errs, detail = [], []
    for label, validator, args, rc, reason, verdict, has, lacks in runs:
        code, out, err = run(validator, *args)
        f = facts(out)
        detail.append("[%s] exit %d REASON=%s VERDICT=%s" % (label, code, f.get("REASON"), f.get("VERDICT")))
        if code != rc:
            errs.append("%s: exit %d, expected %d" % (label, code, rc))
        if reason is not None and f.get("REASON") != reason:
            errs.append("%s: REASON=%s, expected %s" % (label, f.get("REASON"), reason))
        if verdict is not None and f.get("VERDICT") != verdict:
            errs.append("%s: VERDICT=%s, expected %s" % (label, f.get("VERDICT"), verdict))
        for pat in has:
            if not re.search(pat, out, re.M):
                errs.append("%s: stdout lacks /%s/" % (label, pat))
        for pat in lacks:
            if re.search(pat, out + err, re.M):
                errs.append("%s: output contains forbidden /%s/" % (label, pat))
        if code != rc or errs:
            detail.append(out + err)
    report(cid, desc, errs, "\n".join(detail))


def f1_case(cid, desc, base=None, reissue=None, action="deploy", o=None, o_new=None):
    """base: approval() overrides for the original; reissue(rec): edits a copy; o: ap_args facts for both
    runs; o_new: facts that differ for the re-issued run (its own context or targets)."""
    o = dict(o or {})
    orig = approval(action=action, **(base or {}))
    new = json.loads(json.dumps(orig))
    reissue(new)
    if RD.digest(new) == RD.digest(orig):
        report(cid, desc, ["test setup: the re-issue did not change the independent digest"])
        return
    po = write("f1/%s-original.json" % cid, orig)
    pn = write("f1/%s-reissued.json" % cid, new)
    oo = ev_defaults(orig, o)
    on = ev_defaults(orig, dict(o, **(o_new or {})))
    two_runs(cid, desc, [
        ("original with its evidence", "approval", ap_args(po, **oo), 0, None, "APPROVAL_VALID", (r"^RECORD_DIGEST=%s$" % RD.digest(orig),), ()),
        ("re-issued with the original evidence", "approval", ap_args(pn, **on), 4, "EVIDENCE_DOES_NOT_QUOTE_RECORD_DIGEST", None, (), (r"APPROVAL_VALID",)),
    ])


def setp(path, value):
    return lambda r: _apply(r, path, value)


f1_case("V-F1-01", "F-1: re-issued expiresAt (validity extended, still within 72 h) with the old evidence is refused",
        reissue=setp("provenance__expiresAt", ts(NOW + timedelta(hours=47))))
f1_case("V-F1-02", "F-1: re-issued approvedAt alone with the old evidence is refused", reissue=setp("provenance__approvedAt", ts(NOW - timedelta(minutes=30))))


def fresh_window(r):
    r["provenance"]["approvedAt"] = ts(NOW - timedelta(hours=1))
    r["provenance"]["expiresAt"] = ts(NOW + timedelta(hours=23))


# The original expired; its control run therefore expects APPROVAL_EXPIRED, not validity.
orig_exp = approval(provenance__approvedAt=ts(NOW - timedelta(hours=50)), provenance__expiresAt=ts(NOW - timedelta(hours=1)))
new_exp = json.loads(json.dumps(orig_exp))
fresh_window(new_exp)
two_runs("V-F1-03", "F-1: an EXPIRED approval re-issued with a fresh approvedAt/expiresAt window and the old evidence is refused", [
    ("original (expired)", "approval", ap_args(write("f1/V-F1-03-original.json", orig_exp), **ev_defaults(orig_exp, {})), 4, "APPROVAL_EXPIRED", None, (), ()),
    ("re-issued fresh window", "approval", ap_args(write("f1/V-F1-03-reissued.json", new_exp), **ev_defaults(orig_exp, {})), 4,
     "EVIDENCE_DOES_NOT_QUOTE_RECORD_DIGEST", None, (), (r"APPROVAL_VALID",)),
])
f1_case("V-F1-04", "F-1: costBounds.maxUsd raised from 1 to 25 (the project ceiling) with the old evidence is refused",
        base={"costBounds__maxUsd": 1}, reissue=setp("costBounds__maxUsd", 25))
f1_case("V-F1-05", "F-1: costBounds.maxDurationMinutes raised from 60 to 1440 with the old evidence is refused",
        reissue=setp("costBounds__maxDurationMinutes", 1440))
f1_case("V-F1-06", "F-1: costBounds.maxCapacity added (ecsTasks 20) with the old evidence is refused", reissue=setp("costBounds__maxCapacity", {"ecsTasks": 20}))


def ctx_env(r):
    r["context"]["environment"] = "qa"
    r["scope"]["targets"] = ["qa"]


f1_case("V-F1-07", "F-1: context.environment changed dev -> qa (validated for qa) with the old evidence is refused", reissue=ctx_env,
        o_new={"env": "qa", "targets": ["qa"]})
f1_case("V-F1-08", "F-1: context.region changed (validated for that Region) with the old evidence is refused", reissue=setp("context__region", "eu-west-1"),
        o_new={"region": "eu-west-1"})
f1_case("V-F1-09", "F-1: context.accountId changed (validated for that account) with the old evidence is refused", reissue=setp("context__accountId", "999988887777"),
        o_new={"account": "999988887777"})
INV_SHA_F1 = sha(b"f1 inventory")
f1_case("V-F1-10", "F-1: scope.targets widened [t-a] -> [t-a, t-b] (cleanup, validated for both) with the old evidence is refused",
        action="cleanup", base={"bindings": {"sourceCommit": HEAD, "inventorySha256": INV_SHA_F1}, "scope": {"targets": ["t-a"]}},
        reissue=setp("scope__targets", ["t-a", "t-b"]),
        o={"action": "cleanup", "plan": None, "meta": None, "pkg": None, "targets": ["t-a"], "extra": ["--inventory-sha256", INV_SHA_F1]},
        o_new={"targets": ["t-a", "t-b"]})
f1_case("V-F1-11", "F-1: provenance.approver.identity changed with the old evidence is refused", reissue=setp("provenance__approver__identity", "Someone Else"))
f1_case("V-F1-12", "F-1: provenance.approver.role changed (project owner -> instructor) with the old evidence is refused",
        reissue=setp("provenance__approver__role", "human-instructor"))
f1_case("V-F1-13", "F-1: scope.targets changed for a rollback (another service=revision target) with the old evidence is refused",
        action="rollback", base={"bindings": {"sourceCommit": HEAD, "deploymentRecordSha256": INV_SHA_F1}, "scope": {"targets": ["svc-a=rev-1"]}},
        reissue=setp("scope__targets", ["svc-b=rev-1"]),
        o={"action": "rollback", "plan": None, "meta": None, "pkg": None, "targets": ["svc-a=rev-1"], "extra": ["--deployment-record-sha256", INV_SHA_F1]},
        o_new={"targets": ["svc-b=rev-1"]})

# ---- canonicalization: the digest is a property of the parsed record, not of its bytes


def reorder(v):
    if isinstance(v, dict):
        return {k: reorder(v[k]) for k in sorted(v, reverse=True)}
    if isinstance(v, list):
        return [reorder(x) for x in v]
    return v


KREC = approval()
KD = RD.digest(KREC)
variants = {
    "indent1": json.dumps(KREC, indent=1).encode(),
    "reversed-keys-spaced-crlf": json.dumps(reorder(KREC), indent=7, separators=(" ,  ", "  :   ")).replace("\n", "\r\n").encode(),
    "compact": json.dumps(KREC, separators=(",", ":")).encode(),
    "escaped-ascii": json.dumps(KREC, indent=2).replace('"dev"', '"\\u0064\\u0065v"').replace('"Human Owner"', '"Human\\u0020Owner"').encode(),
}


def k1_check():
    errs, detail = [], []
    if '"\\u0064' not in variants["escaped-ascii"].decode():
        errs.append("test setup: the escaped variant has no escape")
    for name, raw in variants.items():
        if RD.digest_bytes(raw) != KD:
            errs.append("test setup: independent digest differs for %s" % name)
        path = write("f1/k1-%s.json" % name, raw)
        code, out, err = run("approval", "digest", "--record", path)
        got = facts(out).get("RECORD_DIGEST")
        detail.append("%s: digest exit %d RECORD_DIGEST=%s" % (name, code, got))
        if code != 0 or got != KD:
            errs.append("%s: approval.py digest gave %s (exit %d), independent digest %s" % (name, got, code, KD))
        code, out, err = run("approval", *ap_args(path, **ev_defaults(KREC, {})))
        detail.append("%s: validate with the original evidence exit %d" % (name, code))
        if code != 0 or facts(out).get("RECORD_DIGEST") != KD:
            errs.append("%s: validate with the original evidence did not pass with RECORD_DIGEST=%s" % (name, KD))
    return errs, "\n".join(detail)


report("V-F1-14", "F-1 canonicalization: key reordering at every level, indentation, odd separators, CRLF and \\u-escaped ASCII give the same "
       "digest (approval.py digest = independent rdigest.py) and validate with the original evidence", *k1_check())

KF = approval(costBounds__maxUsd=10.0)
KI = json.loads(json.dumps(KF))
KI["costBounds"]["maxUsd"] = 10
two_runs("V-F1-15", "F-1 canonicalization (documented number rule): maxUsd 10 and 10.0 digest differently; the 10 record is refused with the 10.0 evidence, "
         "and approval.py digest agrees with the independent digest for both", [
             ("digest 10.0", "approval", ["digest", "--record", write("f1/k-float.json", KF)], 0, None, "DIGEST_OK", (r"^RECORD_DIGEST=%s$" % RD.digest(KF),), ()),
             ("digest 10", "approval", ["digest", "--record", write("f1/k-int.json", KI)], 0, None, "DIGEST_OK", (r"^RECORD_DIGEST=%s$" % RD.digest(KI),), ()),
             ("10 record, 10.0 evidence", "approval", ap_args(os.path.join(V, "f1/k-int.json"), **ev_defaults(KF, {})), 4,
              "EVIDENCE_DOES_NOT_QUOTE_RECORD_DIGEST", None, (), ()),
         ])

KN = approval(sealed=False)
body = json.loads(json.dumps(KN))
del body["provenance"]["evidence"]
noncanon = sha(json.dumps(body, sort_keys=True).encode("utf-8"))  # default separators ", " and ": "
seal(KN, rel="docs/agent-runs/phase-13/approvals/f1-noncanonical.md", digest=noncanon)
ap_case("V-F1-16", "F-1: evidence quoting a NON-canonical digest of the same record (default JSON separators) is refused", KN, 4,
        "EVIDENCE_DOES_NOT_QUOTE_RECORD_DIGEST", check=lambda c, o, e: None if noncanon != RD.digest(KN) else "test setup: digests coincide")
KW = approval(sealed=False)
body = json.loads(json.dumps(KW))
withev = sha(RD.canonical(body).encode("utf-8"))  # provenance.evidence NOT removed
seal(KW, rel="docs/agent-runs/phase-13/approvals/f1-with-evidence.md", digest=withev)
ap_case("V-F1-17", "F-1: evidence quoting the canonical digest computed WITHOUT removing provenance.evidence is refused", KW, 4,
        "EVIDENCE_DOES_NOT_QUOTE_RECORD_DIGEST")
KM = approval()
ap_case("V-F1-18", "F-1: evidence quoting everything except recordDigest is refused (the binding quotations alone are not enough)",
        seal(KM, rel="docs/agent-runs/phase-13/approvals/f1-nodigest.md", omit=("recordDigest",)), 4, "EVIDENCE_DOES_NOT_QUOTE_RECORD_DIGEST")
KE = approval()
KE2 = json.loads(json.dumps(KE))
KE2["provenance"]["evidence"] = {"kind": "committed-human-record", "path": "docs/agent-runs/phase-13/approvals/other-place.md", "sha256": "1" * 64, "gitBlob": "2" * 40}
case("V-F1-19", "F-1: approval.py digest excludes provenance.evidence only: another evidence object gives the same digest",
     "approval", ["digest", "--record", write("f1/ke2.json", KE2)], 0, verdict="DIGEST_OK", has=(r"^RECORD_DIGEST=%s$" % RD.digest(KE),))
case("V-F1-20", "F-1: approval.py digest refuses {\"approved\": true} (SELF_ASSERTED_BOOLEAN) and prints no digest", "approval",
     ["digest", "--record", write("f1/bool.json", {"approved": True})], 4, "SELF_ASSERTED_BOOLEAN", lacks=(r"RECORD_DIGEST=",))


def f1_gate_deploy():
    cid = "V-F1-21"
    s_path, s_sha, m_path, p_path, p_sha = deploy_inputs(cid)
    orig = approval(costBounds__maxUsd=1, sealed=False)
    orig["bindings"].update({"planMetaSha256": file_sha(m_path), "packageManifestSha256": p_sha})
    seal(orig, rel="docs/agent-runs/phase-13/approvals/%s.md" % cid)
    new = json.loads(json.dumps(orig))
    new["costBounds"]["maxUsd"] = 25
    base = ["deploy"] + common("live") + ["--plan-meta", m_path, "--plan-summary", s_path, "--plan-summary-sha256", s_sha, "--plan-sha256", PLAN_SHA,
                                          "--package-manifest", p_path, "--package-manifest-sha256", p_sha, "--max-plan-age-minutes", "60"]
    ev = orig["provenance"]["evidence"]
    ea = ["--repo-root", REPO, "--evidence-file", os.path.join(REPO, ev["path"]), "--evidence-head-blob", ev["gitBlob"]]
    two_runs(cid, "F-1 at the deploy gate (live): the original approval gives DEPLOY_ALLOWED; the same approval re-issued with maxUsd 1 -> 25 and the old "
             "evidence is refused", [
                 ("original", "operator_gate", base + ["--approval", write("gate/%s/a-orig.json" % cid, orig)] + ea, 0, None, "DEPLOY_ALLOWED", (), ()),
                 ("re-issued", "operator_gate", base + ["--approval", write("gate/%s/a-new.json" % cid, new)] + ea, 4,
                  "EVIDENCE_DOES_NOT_QUOTE_RECORD_DIGEST", None, (), (r"ALLOWED",)),
             ])


def f1_gate_pipeline():
    cid = "V-F1-22"
    rp = write("gate/%s/run-plan.json" % cid, run_plan("REAL_INTEGRATED", {"maxUsd": 6, "maxMinutes": 30, "maxCoreInstances": 2, "maxInputBytes": 1000}))
    p_bytes = json.dumps(pkg_manifest()).encode()
    pp = write("gate/%s/package-manifest.json" % cid, p_bytes)
    orig = approval(action="pipeline", bindings={"sourceCommit": HEAD, "runConfigSha256": sha(b"config"), "packageManifestSha256": sha(p_bytes)},
                    scope={"targets": ["hadoop-parse"]}, costBounds={"maxUsd": 5, "maxDurationMinutes": 30, "maxCapacity": {"emrCoreInstances": 2}}, sealed=False)
    seal(orig, rel="docs/agent-runs/phase-13/approvals/%s.md" % cid)
    new = json.loads(json.dumps(orig))
    new["costBounds"]["maxUsd"] = 25
    ev = orig["provenance"]["evidence"]
    base = ["pipeline"] + common("live") + ["--run-plan", rp, "--run-config-sha256", sha(b"config"), "--package-manifest", pp, "--package-manifest-sha256", sha(p_bytes),
                                            "--repo-root", REPO, "--evidence-file", os.path.join(REPO, ev["path"]), "--evidence-head-blob", ev["gitBlob"]]
    two_runs(cid, "F-1 at the pipeline gate (live): run limits above the approved maxUsd 5 are LIMITS_EXCEED_APPROVAL; re-issuing the approval with maxUsd 25 "
             "and the old evidence is refused, never PENDING", [
                 ("original", "operator_gate", base + ["--approval", write("gate/%s/a-orig.json" % cid, orig)], 4, "LIMITS_EXCEED_APPROVAL", None, (), ()),
                 ("re-issued", "operator_gate", base + ["--approval", write("gate/%s/a-new.json" % cid, new)], 4,
                  "EVIDENCE_DOES_NOT_QUOTE_RECORD_DIGEST", None, (), (r"^VERDICT=PENDING$",)),
             ])


f1_gate_deploy()
f1_gate_pipeline()
KT = approval(sealed=False)
ap_case("V-F1-23", "F-1: evidence quoting only a 32-hex prefix of the recordDigest is refused (the full 64-hex digest must be quoted)",
        seal(KT, rel="docs/agent-runs/phase-13/approvals/f1-truncated.md", digest=RD.digest(KT)[:32]), 4, "EVIDENCE_DOES_NOT_QUOTE_RECORD_DIGEST")

# ======================================================================== WO-P13-T1R2: F-2 (planMetaSha256)


def f2_case(cid, desc, rc, reason=None, verdict=None, mode="live", summary=None, meta_over=None, edit=None, age="60", has=(), lacks=()):
    """The approval binds the plan-meta bytes deploy_inputs wrote; edit(meta, summary) then rewrites the
    plan meta (and the summary, with summarySha256 recomputed) AFTER approval. edit may return raw meta
    bytes for a byte-level change."""
    s_path, s_sha, m_path, p_path, p_sha = deploy_inputs(cid, summary, meta_over)
    rec = approval(sealed=False)
    rec["bindings"].update({"planMetaSha256": file_sha(m_path), "packageManifestSha256": p_sha})
    seal(rec, rel="docs/agent-runs/phase-13/approvals/%s.md" % cid)
    if edit is not None:
        meta = json.load(open(m_path, encoding="utf-8"))
        summ = json.load(open(s_path, encoding="utf-8"))
        res = edit(meta, summ)
        s_bytes = json.dumps(summ).encode()
        write("gate/%s/plan-summary.json" % cid, s_bytes)
        s_sha = sha(s_bytes)
        if isinstance(res, bytes):
            write("gate/%s/plan-meta.json" % cid, res)
        else:
            meta["summarySha256"] = s_sha
            write("gate/%s/plan-meta.json" % cid, meta)
    args = ["deploy"] + common(mode) + ["--plan-meta", m_path, "--plan-summary", s_path, "--plan-summary-sha256", s_sha, "--plan-sha256", PLAN_SHA,
                                        "--package-manifest", p_path, "--package-manifest-sha256", p_sha, "--max-plan-age-minutes", age] + gate_ev_args(cid, rec)
    case(cid, desc, "operator_gate", args, rc, reason, verdict, has=has, lacks=lacks)
    return m_path


def drop_ecs(meta, summ):
    summ["ecsChanges"] = []


m = f2_case("V-F2-01", "F-2 control: the approved, unedited plan meta gives DEPLOY_ALLOWED and PLAN_META_SHA256 is the SHA-256 of its bytes", 0,
            verdict="DEPLOY_ALLOWED")
f2_case("V-F2-02", "F-2 control: an approved plan with ECS changes and no registry digest is PENDING (D-13), not allowed", 3, verdict="PENDING", summary=ecs,
        lacks=(r"ALLOWED",))
f2_case("V-F2-03", "F-2: ecsChanges removed from the summary after approval (summarySha256 recomputed in plan meta) is PLAN_META_NOT_APPROVED, never allowed",
        4, "PLAN_META_NOT_APPROVED", summary=ecs, edit=drop_ecs, lacks=(r"ALLOWED", r"^VERDICT=PENDING$"))
f2_case("V-F2-04", "F-2 control: an approved plan meta 120 minutes old is PLAN_STALE", 4, "PLAN_STALE", meta_over={"createdAt": ts(NOW - timedelta(minutes=120))})
f2_case("V-F2-05", "F-2: createdAt refreshed after approval (stale plan made fresh) is PLAN_META_NOT_APPROVED", 4, "PLAN_META_NOT_APPROVED",
        meta_over={"createdAt": ts(NOW - timedelta(minutes=120))}, edit=lambda m_, s_: m_.update(createdAt=ts(NOW - timedelta(minutes=5))), lacks=(r"ALLOWED",))
f2_case("V-F2-06", "F-2 control: an approved LOCAL_FIXTURE plan meta is PLAN_NOT_REAL in live mode", 4, "PLAN_NOT_REAL", meta_over={"evidenceLabel": "LOCAL_FIXTURE"})
f2_case("V-F2-07", "F-2: evidenceLabel LOCAL_FIXTURE -> REAL_INTEGRATED after approval is PLAN_META_NOT_APPROVED", 4, "PLAN_META_NOT_APPROVED",
        meta_over={"evidenceLabel": "LOCAL_FIXTURE"}, edit=lambda m_, s_: m_.update(evidenceLabel="REAL_INTEGRATED"), lacks=(r"ALLOWED",))
f2_case("V-F2-08", "F-2: a byte-only change to plan meta (same values, other whitespace) is PLAN_META_NOT_APPROVED (the binding is on bytes)", 4,
        "PLAN_META_NOT_APPROVED", edit=lambda m_, s_: (m_.update(summarySha256=sha(json.dumps(s_).encode())), json.dumps(m_, indent=4).encode())[1])
f2_case("V-F2-09", "F-2: plan meta edited to an unknown label after approval is PLAN_META_NOT_APPROVED (the binding is checked before any plan-meta decision)",
        4, "PLAN_META_NOT_APPROVED", edit=lambda m_, s_: m_.update(evidenceLabel="PRODUCTION"))
f2_case("V-F2-10", "F-2: in dry-run WITH an approval the binding still applies: a refreshed createdAt is PLAN_META_NOT_APPROVED", 4, "PLAN_META_NOT_APPROVED",
        mode="dry-run", meta_over={"createdAt": ts(NOW - timedelta(minutes=120))}, edit=lambda m_, s_: m_.update(createdAt=ts(NOW - timedelta(minutes=5))))


def f2_meta_fact():
    s_path, s_sha, m_path, p_path, p_sha = deploy_inputs("V-F2-11")
    rec = approval(sealed=False)
    rec["bindings"].update({"planMetaSha256": file_sha(m_path), "packageManifestSha256": p_sha})
    seal(rec, rel="docs/agent-runs/phase-13/approvals/V-F2-11.md")
    args = ["deploy"] + common("live") + ["--plan-meta", m_path, "--plan-summary", s_path, "--plan-summary-sha256", s_sha, "--plan-sha256", PLAN_SHA,
                                          "--package-manifest", p_path, "--package-manifest-sha256", p_sha, "--max-plan-age-minutes", "60"] + gate_ev_args("V-F2-11", rec)
    case("V-F2-11", "F-2: the deploy gate prints PLAN_META_SHA256 equal to an independent SHA-256 of the plan-meta bytes, and RECORD_DIGEST equal to rdigest.py",
         "operator_gate", args, 0, verdict="DEPLOY_ALLOWED", has=(r"^PLAN_META_SHA256=%s$" % file_sha(m_path), r"^RECORD_DIGEST=%s$" % RD.digest(rec)))


f2_meta_fact()


def f2_wrong_action():
    cid = "V-F2-12"
    s_path, s_sha, m_path, p_path, p_sha = deploy_inputs(cid)
    rec = approval(action="rollback", bindings={"sourceCommit": HEAD, "deploymentRecordSha256": file_sha(m_path)}, sealed=False)
    seal(rec, rel="docs/agent-runs/phase-13/approvals/%s.md" % cid)
    args = ["deploy"] + common("live") + ["--plan-meta", m_path, "--plan-summary", s_path, "--plan-summary-sha256", s_sha, "--plan-sha256", PLAN_SHA,
                                          "--package-manifest", p_path, "--package-manifest-sha256", p_sha, "--max-plan-age-minutes", "60"] + gate_ev_args(cid, rec)
    case(cid, "F-2: a valid rollback approval handed to the deploy gate is WRONG_ACTION (not a crash on the missing planMetaSha256)", "operator_gate", args, 4,
         "WRONG_ACTION", lacks=(r"Traceback", r"ALLOWED"))


f2_wrong_action()
r = approval()
del r["bindings"]["planMetaSha256"]
ap_case("V-F2-13", "F-2: a deploy record without bindings.planMetaSha256 is MISSING_BINDING", r, 4, "MISSING_BINDING", check=err_has("bindings.planMetaSha256"))
ap_case("V-F2-14", "F-2: approval.py validate for deploy without --plan-meta-sha256 is a usage error (exit 2), never a pass", approval(), 2, "BAD_ARGUMENT",
        name="f2-nometa", meta=None, check=err_has("--plan-meta-sha256"))
ap_case("V-F2-15", "F-2: approval.py validate with another --plan-meta-sha256 is DIGEST_MISMATCH", approval(), 4, "DIGEST_MISMATCH", name="f2-othermeta",
        meta=sha(b"edited plan meta"), check=err_has("planMetaSha256"))
r = approval()
ap_case("V-F2-16", "F-2: evidence quoting everything except planMetaSha256 is EVIDENCE_DOES_NOT_QUOTE", seal(r, rel="docs/agent-runs/phase-13/approvals/f2-nometa.md",
        omit=("planMetaSha256",)), 4, "EVIDENCE_DOES_NOT_QUOTE", check=err_has(PLAN_META_SHA))

# ======================================================================== WO-P13-T1R2: F-3 (rollback record label)

TARGET_REV = ARN % (REGION, ACCOUNT, 7)


def f3_case(cid, desc, rc, reason=None, verdict=None, mode="live", label="REAL_INTEGRATED", with_approval=True, drop_label=False, lacks=()):
    dep = dict(DEP, evidenceLabel=label)
    if drop_label:
        del dep["evidenceLabel"]
    data = json.dumps(dep).encode()
    path = write("gate/%s/deployment-record.json" % cid, data)
    extra = []
    if with_approval:
        rec = approval(action="rollback", bindings={"sourceCommit": HEAD, "deploymentRecordSha256": sha(data)},
                       scope={"targets": ["sc-dev-query=%s" % TARGET_REV]}, sealed=False)
        extra = gate_ev_args(cid, seal(rec, rel="docs/agent-runs/phase-13/approvals/%s.md" % cid))
    args = ["rollback"] + common(mode) + ["--deployment-record", path, "--deployment-record-sha256", sha(data), "--service", "sc-dev-query",
                                          "--target-revision", TARGET_REV] + extra
    case(cid, desc, "operator_gate", args, rc, reason, verdict, lacks=lacks)


f3_case("V-F3-01", "F-3 control: live rollback of a REAL_INTEGRATED deployment record with a matching approval is ROLLBACK_ALLOWED", 0, verdict="ROLLBACK_ALLOWED")
f3_case("V-F3-02", "F-3: live rollback of a LOCAL_FIXTURE deployment record WITH a matching approval is FIXTURE_NOT_LIVE", 4, "FIXTURE_NOT_LIVE",
        label="LOCAL_FIXTURE", lacks=(r"ALLOWED",))
f3_case("V-F3-03", "F-3: live rollback of a DRY_RUN deployment record with a matching approval is FIXTURE_NOT_LIVE", 4, "FIXTURE_NOT_LIVE", label="DRY_RUN",
        lacks=(r"ALLOWED",))
f3_case("V-F3-04", "F-3: live rollback of a deployment record with an unknown label (PRODUCTION) is BAD_LABEL", 4, "BAD_LABEL", label="PRODUCTION", lacks=(r"ALLOWED",))
f3_case("V-F3-05", "F-3: an unknown label in lower case (real_integrated) is BAD_LABEL, not REAL_INTEGRATED", 4, "BAD_LABEL", label="real_integrated",
        lacks=(r"ALLOWED",))
f3_case("V-F3-06", "F-3: an unknown deployment-record label is BAD_LABEL in dry-run too", 4, "BAD_LABEL", mode="dry-run", label="PRODUCTION", with_approval=False)
f3_case("V-F3-07", "F-3 control: a LOCAL_FIXTURE deployment record is still DRY_RUN_VALID in dry-run", 0, verdict="DRY_RUN_VALID", mode="dry-run",
        label="LOCAL_FIXTURE", with_approval=False)
f3_case("V-F3-08", "F-3: a deployment record without evidenceLabel is MISSING_KEY in live mode", 4, "MISSING_KEY", drop_label=True, lacks=(r"ALLOWED",))
case("V-F3-09", "F-3: operator_gate deployment-record refuses an unknown --label (usage error, exit 2)", "operator_gate",
     ["deployment-record", "--label", "PRODUCTION", "--deployment-id", "dep-" + "a" * 32, "--commit", HEAD, "--env", ENVN, "--account", ACCOUNT, "--region", REGION,
      "--plan-sha256", PLAN_SHA, "--approval-id", "apr-t1-deploy-0001", "--applied-at", ts(NOW), "--status", "APPLIED", "--cluster", "sc-dev",
      "--service", "sc-dev-query=%s=%s" % (TARGET_REV, ARN % (REGION, ACCOUNT, 8))], 2, "BAD_ARGUMENT")
deploy_case("V-F3-10", "F-3: a plan meta with an unknown label (dry-run, no approval) is BAD_LABEL", 4, "BAD_LABEL", meta_over={"evidenceLabel": "PRODUCTION"})

# ======================================================================== WO-P13-T1R2: S-6 (RETAIN locators)

FORGED = "TARGET id=forged kind=s3-prefix retention=ephemeral decision=DELETE_CANDIDATE"
GOOD_DELETE = {"id": "t-ok", "kind": "s3-prefix", "locator": "s3://sc-dev-bucket/runs/dev/run-9/", "retentionClass": "ephemeral", "requestedDecision": "DELETE", "reason": "test"}


def s6_case(cid, desc, locator, reason, kind="terraform-state", cls="state"):
    t = {"id": "t-r", "kind": kind, "locator": locator, "retentionClass": cls, "requestedDecision": "RETAIN", "reason": "test"}
    inv_raw = json.dumps(inventory(targets=[GOOD_DELETE, t]), ensure_ascii=False).encode("utf-8")
    case(cid, desc, "cleanup_inventory", ["preview", "--inventory", write("inv/%s.json" % cid, inv_raw)], 4, reason,
         lacks=(r"^TARGET ", r"^DELETE_TARGETS=", r"\x1b", "\x85", "\x9b", " ", " ", r"^" + re.escape(FORGED)))


s6_case("V-S6-01", "S-6: a RETAIN locator with a newline that forges a TARGET line refuses the whole inventory (UNSAFE_CHARACTER)", "sc-dev-state\n" + FORGED,
        "UNSAFE_CHARACTER")
s6_case("V-S6-02", "S-6: a RETAIN locator with a carriage return is refused", "sc-dev-state\r" + FORGED, "UNSAFE_CHARACTER")
s6_case("V-S6-03", "S-6: a RETAIN locator with a terminal escape (ESC c, no bracket) is refused", "sc-dev-state\x1bcok", "UNSAFE_CHARACTER")
s6_case("V-S6-04", "S-6: a RETAIN locator with a C1 control (U+0085 next line) is refused", "sc-dev-state\x85" + FORGED, "UNSAFE_CHARACTER")
s6_case("V-S6-05", "S-6: a RETAIN locator with a C1 CSI (U+009B) is refused", "sc-dev-state\x9b2K", "UNSAFE_CHARACTER")
s6_case("V-S6-06", "S-6: a RETAIN locator with U+2028 (line separator) is refused", "sc-dev-state " + FORGED, "UNSAFE_CHARACTER")
s6_case("V-S6-07", "S-6: a RETAIN locator with U+2029 (paragraph separator) is refused", "sc-dev-state x", "UNSAFE_CHARACTER")
s6_case("V-S6-08", "S-6: a RETAIN locator with DEL (U+007F) is refused", "sc-dev-state\x7f", "UNSAFE_CHARACTER")
s6_case("V-S6-09", "S-6: a RETAIN locator with a tab is refused", "sc-dev-state\tx", "UNSAFE_CHARACTER")
s6_case("V-S6-10", "S-6: a RETAIN locator with a NUL is refused", "sc-dev-state\x00x", "UNSAFE_CHARACTER")
s6_case("V-S6-11", "S-6: a RETAIN glob locator is refused (GLOB_TARGET)", "s3://sc-dev-bucket/runs/*/", "GLOB_TARGET", kind="s3-prefix", cls="evidence")
s6_case("V-S6-12", "S-6: a RETAIN traversal locator is refused (PATH_TRAVERSAL)", "/srv/scholarchain/tmp/../../etc", "PATH_TRAVERSAL", kind="local-path", cls="logs")
s6_case("V-S6-13", "S-6: an empty RETAIN locator is refused (EMPTY_TARGET)", "", "EMPTY_TARGET")
s6_case("V-S6-14", "S-6: a RETAIN locator of 1025 characters is refused", "s" * 1025, "UNSAFE_CHARACTER")
s6_case("V-S6-15", "S-6: a non-string RETAIN locator is refused (EMPTY_TARGET), not printed", 12345, "EMPTY_TARGET")
s6_case("V-S6-16", "S-6: a RETAIN locator with a doubled slash is refused (PATH_TRAVERSAL)", "s3://sc-dev-bucket/runs//dev/", "PATH_TRAVERSAL", kind="s3-prefix", cls="evidence")
OKLOC = "arn:aws:kms:us-east-1:111122223333:key/abcd-1234@v+1"
inv_case("V-S6-17", "S-6 control: an exact protected RETAIN locator (ARN with : / @ +) is printed verbatim as RETAIN", 0,
         inv=inventory(targets=[GOOD_DELETE, {"id": "t-k", "kind": "kms-key", "locator": OKLOC, "retentionClass": "kms", "requestedDecision": "RETAIN", "reason": "test"}]),
         has=(r"^TARGET id=t-k kind=kms-key retention=kms decision=RETAIN why=PROTECTED locator=%s$" % re.escape(OKLOC), r"^DELETE_TARGETS=t-ok$"))


def s6_gate():
    t = {"id": "t-r", "kind": "terraform-state", "locator": "sc-dev-state\n" + FORGED, "retentionClass": "state", "requestedDecision": "RETAIN", "reason": "test"}
    data = json.dumps(inventory(targets=[GOOD_DELETE, t])).encode()
    path = write("gate/V-S6-18/inventory.json", data)
    case("V-S6-18", "S-6 at the cleanup gate: a RETAIN locator with a newline refuses the dry-run preview (UNSAFE_CHARACTER)", "operator_gate",
         ["cleanup"] + common() + ["--inventory", path, "--inventory-sha256", sha(data)], 4, "UNSAFE_CHARACTER", lacks=(r"^" + re.escape(FORGED), r"DRY_RUN_VALID"))


s6_gate()

print("VALIDATORS pass=%d fail=%d" % (COUNTS["PASS"], COUNTS["FAIL"]))
sys.exit(0 if COUNTS["FAIL"] == 0 else 1)
