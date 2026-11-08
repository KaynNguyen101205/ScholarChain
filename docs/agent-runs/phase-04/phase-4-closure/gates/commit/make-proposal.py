#!/usr/bin/env python3
"""Phase 4 closure (human order docs/agent-runs/phase-04/phase-4-closure/00-order.txt item 5): build and
check the commit proposal. Read-only on the repository except for the outputs in this directory. It
never stages, never touches the real index and never reads datasets/cache/.

It emits every package file itself:
  new-exclusions.txt          path<TAB>reason for each new exclusion
  excluded-retention.txt      sha256  size  path for each new exclusion
  allowlist.txt               literal proposed paths, including the package files below
  whitespace-findings.txt     every finding git diff --check reports, per file and line
  proposal-check.txt          reconciliation with git status, and the content and whitespace checks
  inventory.sha256            sha256 of every allowlisted path except inventory.sha256 and proposal-package.sha256
  proposal-package.sha256     pins of the record, the package files and the gate summary

Usage: python3 -I -B make-proposal.py   (commit-message.txt must already exist in this directory)
"""
import hashlib, json, os, re, subprocess
from collections import Counter, defaultdict

ROOT = "/home/namkhanh/ScholarChain"
os.chdir(ROOT)
OUT = "docs/agent-runs/phase-04/phase-4-closure/gates/commit"
PRIOR = [
    ("docs/agent-runs/phase-04/phase-4j/gates/pre/excluded-626.txt", True),     # lines carry a '?? ' prefix
    ("docs/agent-runs/phase-04/phase-4j/gates/4j-accept/new-exclusions.txt", False),
    ("docs/agent-runs/phase-04/phase-4k/gates/4k-commit/new-exclusions.txt", False),  # path<TAB>reason
]
SIDECAR = "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.projection.sidecar.json"
K3CA = {  # files allowed to hold the holder iD under K-3c(a)
    "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json",
    SIDECAR,
    "tests/contracts/src/test/resources/contracts/orcid-work-claims.expected.json",
}
BIG = 1 << 20
ID_RE = re.compile(rb"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]")
SECRET_RE = re.compile(rb"AKIA[0-9A-Z]{16}|aws_secret_access_key\s*[=:]\s*\S{20,}|-----BEGIN [A-Z ]*PRIVATE KEY-----")
PACKAGE = ["make-proposal.py", "commit-message.txt", "new-exclusions.txt", "excluded-retention.txt", "allowlist.txt",
           "whitespace-findings.txt", "proposal-check.txt", "inventory.sha256", "proposal-package.sha256"]
PACKAGE = [f"{OUT}/{n}" for n in PACKAGE]


def git(*a):
    return subprocess.run(["git", *a], capture_output=True).stdout.decode("utf-8", "replace")


def sha(p):
    return hashlib.sha256(open(p, "rb").read()).hexdigest()


def holder_forms():
    holders = set()
    def walk(o):
        if isinstance(o, dict):
            for k, v in o.items():
                if k == "holder" and isinstance(v, str):
                    holders.add(v)
                walk(v)
        elif isinstance(o, list):
            for v in o:
                walk(v)
    walk(json.load(open(SIDECAR)))
    out = []
    for h in holders:
        c = h.replace("-", "")
        out.append((h.encode(), None))
        out.append((c.encode(), re.compile(rb"(?<![0-9A-Za-z])" + re.escape(c.encode()) + rb"(?![0-9A-Za-z])")))
        out.append((h.replace("-", "%2D").encode(), None))
        out.append((h.replace("-", "%2d").encode(), None))
    return out


def holds_holder(data, forms):
    for lit, rx in forms:
        if (rx.search(data) if rx else lit in data):
            return True
    return False


st = [l for l in git("status", "--porcelain", "--untracked-files=all", "-z").split("\0") if l]
entries = {l[3:]: l[:2] for l in st}
prior = set()
for path, prefixed in PRIOR:
    for line in open(path).read().split("\n"):
        if not line:
            continue
        line = line.split("\t")[0]
        prior.add(line[3:] if prefixed and line.startswith("?? ") else line)
forms = holder_forms()
cands = sorted(p for p in entries if p not in prior and not p.startswith(OUT + "/"))
new_excl = {}
for p in cands:
    if entries[p] not in (" M", "??"):
        new_excl[p] = f"unexpected status {entries[p]!r}"; continue
    if os.path.islink(p):
        new_excl[p] = "symlink"; continue
    data = open(p, "rb").read()
    if p not in K3CA and holds_holder(data, forms):
        new_excl[p] = "holds the holder iD (outside the K-3c(a) fixture set)"; continue
    if len(data) > BIG and re.search(r"\.(out|log)(\.txt)?$", p):
        new_excl[p] = "raw log over 1 MiB (4J and 4K precedent); kept with sha256 and size"
proposed = [p for p in cands if p not in new_excl]

os.makedirs(OUT, exist_ok=True)
with open(f"{OUT}/new-exclusions.txt", "w") as f:
    for p in sorted(new_excl):
        f.write(f"{p}\t{new_excl[p]}\n")
with open(f"{OUT}/excluded-retention.txt", "w") as f:
    for p in sorted(new_excl):
        if not os.path.islink(p):
            f.write(f"{sha(p)}  {os.path.getsize(p)}  {p}\n")


def group(p):
    if entries.get(p) == " M": return "modified tracked"
    if p.startswith("docs/agent-runs/phase-04/phase-4k/"): return "4K post-commit files"
    if p.startswith("docs/agent-runs/phase-04/phase-4-report/"): return "report order and review records"
    if p.startswith("docs/agent-runs/phase-04/phase-4-closure/"): return "closure records and gates"
    if p == "docs/phase-04-hadoop-report.md": return "integrated report"
    if p.split("/")[0] in ("modules", "tests", "datasets"): return "technical delta (new)"
    return "OTHER"


problems, cr, empty, secrets, sizes = [], [], [], [], []
head_ids = set(m.encode() for m in re.findall(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]",
               git("grep", "-h", "-o", "-E", "[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]", "HEAD")))
ids = Counter()
for p in proposed:
    if p.startswith("datasets/cache/") or "/target/" in p or p.startswith("target/") or "/runs/" in p:
        problems.append(f"disallowed {p}")
    if p.endswith(".pyc") or "__pycache__" in p:
        problems.append(f"bytecode {p}")
    if subprocess.run(["git", "check-ignore", "-q", p]).returncode == 0:
        problems.append(f"ignored {p}")
    data = open(p, "rb").read()
    sizes.append((len(data), p))
    if not data: empty.append(p)
    if b"\r" in data: cr.append(p)
    if SECRET_RE.search(data): secrets.append(p)
    for m in set(ID_RE.findall(data)):
        ids[m] += 1
new_ids = [m for m in ids if m not in head_ids]


def ws_scan(paths):
    ws = defaultdict(list)
    for p in paths:
        if entries.get(p) == " M":
            r = subprocess.run(["git", "diff", "--check", "--", p], capture_output=True, text=True)
        else:
            r = subprocess.run(["git", "diff", "--no-index", "--check", "--", "/dev/null", p], capture_output=True, text=True)
        for line in r.stdout.splitlines():
            m = re.match(r"^(.*?):(\d+): (.*)\.$", line)
            if m and not line.startswith("+"):
                ws[p].append((int(m.group(2)), m.group(3)))
    return ws


ws = ws_scan(proposed)
allow = sorted(set(proposed) | set(PACKAGE))
with open(f"{OUT}/allowlist.txt", "w") as f:
    f.write("".join(p + "\n" for p in allow))

modified = [p for p in allow if entries.get(p) == " M"]
with open(f"{OUT}/proposal-check.txt", "w") as f:
    w = lambda s="": f.write(s + "\n")
    w(f"HEAD {git('rev-parse', 'HEAD').strip()}; staged {len([l for l in git('diff', '--cached', '--name-only').splitlines() if l])}")
    w(f"git status entries at check time: {len(entries)} ({dict(Counter(entries.values()))})")
    w(f"prior exclusions listed: {len(prior)}; present in status as untracked: {len(prior & set(entries))}")
    w(f"new exclusions: {len(new_excl)}; by reason: {dict(Counter(new_excl.values()))}")
    w(f"proposed before package files: {len(proposed)}; groups: {dict(Counter(group(p) for p in proposed))}")
    existing_pkg = [p for p in PACKAGE if p in entries]
    w(f"package files already in status: {len(existing_pkg)}")
    w(f"reconciliation: prior {len(prior & set(entries))} + new exclusions {len(new_excl)} + proposed {len(proposed)} + package already present {len(existing_pkg)} = {len(prior & set(entries)) + len(new_excl) + len(proposed) + len(existing_pkg)} of {len(entries)}")
    w(f"allowlist: {len(allow)} paths; modified tracked {len(modified)}; added {len(allow) - len(modified)}; deleted 0")
    w(f"disallowed/ignored/bytecode: {len(problems)} {problems[:10]}")
    w(f"secret-shaped: {len(secrets)} {secrets}")
    w(f"CR characters: {len(cr)} {cr}")
    w(f"empty files: {len(empty)}")
    w(f"largest proposed: {sorted(sizes, reverse=True)[:3]}")
    w(f"ORCID-shaped values in proposed: {len(ids)} distinct; not in HEAD: {len(new_ids)} (values not printed)")
    w(f"holder iD (hyphenated, compact, percent-encoded) in proposed outside the K-3c(a) set: "
      f"{sum(1 for p in proposed if p not in K3CA and holds_holder(open(p, 'rb').read(), forms))}")
    w(f"whitespace (proposed, before package files): files {len(ws)}; findings {sum(len(v) for v in ws.values())}; "
      f"by type {dict(Counter(t for v in ws.values() for _, t in v))}")
    w(f"whitespace files by group: {dict(Counter(group(p) for p in ws))}")

# Package files are scanned after they exist (the inventory and package pin are whitespace-free sha256 lists).
ws_pkg = ws_scan([p for p in PACKAGE if os.path.exists(p) and p not in (f"{OUT}/inventory.sha256", f"{OUT}/proposal-package.sha256")])
with open(f"{OUT}/whitespace-findings.txt", "w") as f:
    for p in sorted(set(ws) | set(ws_pkg)):
        for n, t in (ws.get(p, []) + ws_pkg.get(p, [])):
            f.write(f"{p}:{n}: {t}\n")
with open(f"{OUT}/proposal-check.txt", "a") as f:
    f.write(f"whitespace in package files (excluding the two sha256 lists): {sum(len(v) for v in ws_pkg.values())}\n")

skip = {f"{OUT}/inventory.sha256", f"{OUT}/proposal-package.sha256"}
with open(f"{OUT}/inventory.sha256", "w") as f:
    for p in allow:
        if p not in skip:
            f.write(f"{sha(p)}  {p}\n")
pkg_members = ["docs/agent-runs/phase-04/phase-4-closure/03-closure-handoff-and-commit-proposal.md"] + \
    [p for p in PACKAGE if p != f"{OUT}/proposal-package.sha256"] + \
    ["docs/agent-runs/phase-04/phase-4-closure/gates/check-closure-c3/check.summary.txt",
     "docs/agent-runs/phase-04/phase-4-closure/gates/tree.closure-c3.sha256",
     "docs/phase-04-hadoop-report.md"]
with open(f"{OUT}/proposal-package.sha256", "w") as f:
    for p in pkg_members:
        if os.path.exists(p):
            f.write(f"{sha(p)}  {p}\n")
print(open(f"{OUT}/proposal-check.txt").read())
