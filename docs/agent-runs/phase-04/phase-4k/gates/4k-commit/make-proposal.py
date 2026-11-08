#!/usr/bin/env python3
"""Order 23 item 3: build and check the 4K commit proposal. Read-only on the repository except
for writing the outputs under docs/agent-runs/phase-04/phase-4k/gates/4k-commit/. It stages nothing
and never touches the real index. It does not read datasets/cache/.

Outputs (in this directory):
  new-exclusions.txt         new exclusions for 4K, with one reason per line (path<TAB>reason)
  excluded-log-retention.txt for each excluded file: sha256, size, path (keeps exclusions verifiable)
  allowlist.txt              the literal proposed paths, one per line
  inventory.sha256           sha256sum format for every proposed path
  proposal-check.txt         reconciliation with git status and the content and whitespace checks
  whitespace-findings.txt    every finding git diff --check reports, per file

Usage: python3 -I -B make-proposal.py
"""
import hashlib, json, os, re, subprocess, sys
from collections import Counter, defaultdict

ROOT = "/home/namkhanh/ScholarChain"
os.chdir(ROOT)
OUT = "docs/agent-runs/phase-04/phase-4k/gates/4k-commit"
E1 = "docs/agent-runs/phase-04/phase-4j/gates/pre/excluded-626.txt"
E2 = "docs/agent-runs/phase-04/phase-4j/gates/4j-accept/new-exclusions.txt"
SIDECAR = "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.projection.sidecar.json"
# Files allowed to hold the holder iD under K-3c(a): the registered fixture, its sidecar and the
# frozen J02 claim expectation (records 17-19). Everything else that holds it is excluded.
K3CA_ALLOWED = {
    "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json",
    SIDECAR,
    "tests/contracts/src/test/resources/contracts/orcid-work-claims.expected.json",
}
BIG = 1 << 20
ID_RE = re.compile(rb"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]")
SECRET_RE = re.compile(rb"AKIA[0-9A-Z]{16}|aws_secret_access_key\s*[=:]\s*\S{20,}|-----BEGIN [A-Z ]*PRIVATE KEY-----")


def git(*a, binary=False):
    r = subprocess.run(["git", *a], capture_output=True)
    return r.stdout if binary else r.stdout.decode("utf-8", "replace")


def sha(p):
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for b in iter(lambda: f.read(1 << 20), b""):
            h.update(b)
    return h.hexdigest()


def holder_ids():
    out = set()
    def walk(o):
        if isinstance(o, dict):
            for k, v in o.items():
                if k == "holder" and isinstance(v, str):
                    out.add(v.encode())
                walk(v)
        elif isinstance(o, list):
            for v in o:
                walk(v)
    walk(json.load(open(SIDECAR)))
    return out


status = [l for l in git("status", "--porcelain", "--untracked-files=all", "-z").split("\0") if l]
entries = [(l[:2], l[3:]) for l in status]
modified = sorted(p for c, p in entries if c == " M")
untracked = sorted(p for c, p in entries if c == "??")
other = sorted((c, p) for c, p in entries if c not in (" M", "??"))
prior = set(l[3:] if l.startswith("?? ") else l for l in open(E1).read().split("\n")) | set(open(E2).read().split("\n"))
prior.discard("")
prior_present = sorted(p for p in prior if os.path.lexists(p))

holders = holder_ids()
new_excl = {}  # path -> reason
for p in modified + untracked:
    if p in prior or p.startswith(OUT + "/"):
        continue
    if os.path.islink(p):
        new_excl[p] = "symlink"; continue
    data = open(p, "rb").read()
    if p not in K3CA_ALLOWED and any(h in data for h in holders):
        new_excl[p] = "holds the holder iD (outside the K-3c(a) fixture set)"; continue
    if os.path.getsize(p) > BIG and re.search(r"\.(out|log)(\.txt)?$|out\.txt$", p):
        new_excl[p] = "raw log over 1 MiB (4J precedent); kept with sha256 and size"
# Known restricted copies, listed explicitly even if the scan already caught them.
for p in untracked:
    if p.startswith("docs/agent-runs/phase-04/phase-4k/gates/dse8/replay/") or re.match(
            r"docs/agent-runs/phase-04/phase-4k/gates/j02-te1j/(frozen\.(bak|v1|v2|v3)\.json|print.*\.log)$", p):
        new_excl.setdefault(p, "known restricted copy (record 22 section 1)")

proposal_outputs = [f"{OUT}/{n}" for n in ("make-proposal.py", "new-exclusions.txt", "excluded-log-retention.txt",
                                           "allowlist.txt", "inventory.sha256", "proposal-check.txt",
                                           "whitespace-findings.txt", "commit-message.txt")]
proposed = sorted(set(p for p in modified + untracked if p not in prior and p not in new_excl and not p.startswith(OUT + "/")))
proposed_files = proposed + [p for p in proposal_outputs if p not in ("" ,)]

def group(p):
    if p in modified: return "modified tracked"
    if p.startswith("docs/agent-runs/phase-04/next-slice-4k/"): return "planning next-slice-4k"
    if p.startswith("docs/agent-runs/phase-04/phase-4k/"): return "phase-4k records and gates"
    if p.split("/")[0] in ("modules", "tests", "datasets"): return "technical delta (new)"
    return "OTHER"

groups = Counter(group(p) for p in proposed)

# Content checks on the proposed set (excluding the proposal outputs, which are written below).
problems = []
ids_now = Counter()
head_ids = set(m.encode() for m in re.findall(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]", git("grep", "-h", "-o", "-E", "[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]", "HEAD")))
cr_files, empty_files, secret_files, sizes = [], [], [], []
for p in proposed:
    if p.startswith("datasets/cache/") or "/target/" in p or p.startswith("target/") or "/runs/" in p:
        problems.append(f"disallowed path {p}")
    if p.endswith(".pyc") or "__pycache__" in p:
        problems.append(f"bytecode {p}")
    if subprocess.run(["git", "check-ignore", "-q", p]).returncode == 0:
        problems.append(f"ignored {p}")
    data = open(p, "rb").read()
    sizes.append((len(data), p))
    if not data: empty_files.append(p)
    if b"\r" in data: cr_files.append(p)
    if SECRET_RE.search(data): secret_files.append(p)
    for m in set(ID_RE.findall(data)):
        ids_now[m] += 1
new_ids = sorted(m for m in ids_now if m not in head_ids)

# Whitespace: what git diff --check reports, without staging.
ws = defaultdict(list)
for p in proposed:
    if p in modified:
        r = subprocess.run(["git", "diff", "--check", "--", p], capture_output=True, text=True)
    else:
        r = subprocess.run(["git", "diff", "--no-index", "--check", "--", "/dev/null", p], capture_output=True, text=True)
    for line in r.stdout.splitlines():
        m = re.match(r"^(.*?):(\d+): (.*)\.$", line)
        if m:
            ws[p].append((int(m.group(2)), m.group(3)))
ws_types = Counter(t for v in ws.values() for _, t in v)

os.makedirs(OUT, exist_ok=True)
with open(f"{OUT}/new-exclusions.txt", "w") as f:
    for p in sorted(new_excl):
        f.write(f"{p}\t{new_excl[p]}\n")
with open(f"{OUT}/excluded-log-retention.txt", "w") as f:
    for p in sorted(new_excl):
        if not os.path.islink(p):
            f.write(f"{sha(p)}  {os.path.getsize(p)}  {p}\n")
with open(f"{OUT}/whitespace-findings.txt", "w") as f:
    for p in sorted(ws):
        for n, t in ws[p]:
            f.write(f"{p}:{n}: {t}\n")
with open(f"{OUT}/allowlist.txt", "w") as f:
    for p in sorted(set(proposed_files)):
        f.write(p + "\n")

with open(f"{OUT}/proposal-check.txt", "w") as f:
    w = lambda s="": f.write(s + "\n")
    w(f"HEAD {git('rev-parse', 'HEAD').strip()}; staged entries {len([l for l in git('diff', '--cached', '--name-only').splitlines() if l])}")
    w(f"git status entries: {len(entries)} ({len(modified)} ' M', {len(untracked)} '??', {len(other)} other)")
    w(f"other status codes: {other}")
    w(f"prior exclusions listed: {len(prior)}; present: {len(prior_present)}; in git status as untracked: {len(set(untracked) & prior)}")
    w(f"new exclusions: {len(new_excl)}; by reason: {dict(Counter(new_excl.values()))}")
    w(f"proposal outputs (this directory): {len(proposal_outputs)}")
    w(f"proposed (before the proposal outputs): {len(proposed)}; groups: {dict(groups)}")
    acc = len(prior & (set(modified) | set(untracked))) + len(new_excl) + len(proposed) + len([p for p in modified + untracked if p.startswith(OUT + '/')])
    w(f"reconciliation: prior-in-status {len(prior & (set(modified)|set(untracked)))} + new exclusions {len(new_excl)} + proposed {len(proposed)} + existing proposal outputs {len([p for p in modified + untracked if p.startswith(OUT + '/')])} = {acc} of {len(modified) + len(untracked)}")
    w(f"disallowed or ignored or bytecode problems: {len(problems)} {problems[:10]}")
    w(f"secret-shaped values: {len(secret_files)} {secret_files}")
    w(f"CR characters: {len(cr_files)} {cr_files}")
    w(f"empty files: {len(empty_files)} {empty_files}")
    sizes.sort(reverse=True)
    w(f"largest proposed files: {sizes[:3]}")
    w(f"distinct ORCID-shaped values in proposed files: {len(ids_now)}; not in HEAD: {len(new_ids)} (values not printed)")
    w(f"holder iD in proposed files outside the K-3c(a) set: {sum(1 for p in proposed if p not in K3CA_ALLOWED and any(h in open(p,'rb').read() for h in holders))}")
    w(f"whitespace: files with findings {len(ws)}; findings {sum(len(v) for v in ws.values())}; by type {dict(ws_types)}")
    w(f"whitespace files by group: {dict(Counter(group(p) for p in ws))}")
print(open(f"{OUT}/proposal-check.txt").read())
for m in new_ids:
    print("NEW-ID-SHAPED value (not in HEAD) present in:", sum(1 for p in proposed if m in open(p, 'rb').read()), "file(s)",
          "| equals holder:", m in holders)
