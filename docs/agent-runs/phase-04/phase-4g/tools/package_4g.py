"""Builds the Phase 4G review archive (derived from the 4E builder) from an explicit allowlist and verifies it after reopening.
Usage: python3 -I -B package_4f.py <repo> <outdir> <stamp>
"""
import hashlib, io, os, re, subprocess, sys, tarfile

repo, outdir, stamp = sys.argv[1:4]
os.chdir(repo)
BASE = "f529c2beafe9487f9ffb14d689ad8dc97168b265"
E = "docs/agent-runs/phase-04/phase-4g"
PLAN = "docs/agent-runs/phase-04/next-slice-4g"
SNAP = E + "/gates/c6-2/c6-2.post.sha256"
ROOT = "ScholarChain-phase4g-review-" + stamp

def git(*a):
    env = dict(os.environ, GIT_OPTIONAL_LOCKS="0"); env.pop("GIT_EXTERNAL_DIFF", None)
    return subprocess.run(["git", *a], check=True, capture_output=True, env=env).stdout
def sha(b): return hashlib.sha256(b).hexdigest()
def read(p):
    with open(p, "rb") as f: return f.read()

if git("rev-parse", "HEAD").decode().strip() != BASE: sys.exit("HEAD differs")
snapshot = []
for line in read(SNAP).decode().splitlines():
    d, p = line.split("  ", 1)
    if sha(read(p)) != d: sys.exit("drift: " + p)
    snapshot.append(p)
delta = read(E + "/raw-4g-delta-paths.txt").decode().split("\n")
delta = [p for p in delta if p]
context = ["CLAUDE.md", "docs/agents.md"] + [".claude/agents/%s.md" % a for a in
           ("dataset-engineer", "entity-resolution-engineer", "domain-engineer", "hadoop-engineer", "test-engineer", "code-reviewer")]
evidence = []
for top in (E, PLAN):
    for d, dirs, files in os.walk(top):
        dirs[:] = [x for x in dirs if x != "__pycache__"]
        for n in files:
            p = os.path.join(d, n)
            if os.path.islink(p): sys.exit("symlink: " + p)
            if n.endswith(".pyc"): continue
            evidence.append(p)
allow = sorted(set(snapshot + context + evidence))
for p in allow:
    if os.path.islink(p) or not os.path.isfile(p): sys.exit("not regular: " + p)

tracked_diff = git("--no-pager", "diff", "--no-ext-diff", "--no-textconv", "--no-color", BASE, "--")
tracked = git("diff", "--name-only", BASE).decode().split()
status = git("status", "--porcelain=v1").decode()
state = open(E + "/35-final-review-approve-and-handoff.md").read().split("## STATE")[1].split("## END STATE")[0].strip() + "\n\nSource: all " + str(len(snapshot)) + " paths of " + SNAP + " re-hashed by this builder: no drift.\n4G delta against base: " + str(len(delta)) + " paths.\nTracked files changed against base: " + str(len(tracked)) + ".\n\ngit status --porcelain=v1 when packaged:\n" + status
gen = {
    "STATE.txt": state.encode(),
    "CHANGED-PATHS.txt": ("# 4G delta, " + str(len(delta)) + " paths, hashes at packaging\n").encode()
                         + read(E + "/raw-4g-delta.sha256"),
    "tracked-changes-against-base.diff": tracked_diff,
    "ALLOWLIST.txt": ("\n".join(allow) + "\n").encode(),
    "HANDOFF-REPORT.md": read(E + "/35-final-review-approve-and-handoff.md"),
}
lines = [f"{sha(gen[n])}  {n}" for n in sorted(gen)] + [f"{sha(read(p))}  repo/{p}" for p in allow]
gen["SHA256SUMS"] = ("\n".join(lines) + "\n").encode()

os.makedirs(outdir, exist_ok=True)
out = os.path.join(outdir, ROOT + ".tar.gz")
if os.path.exists(out): sys.exit("exists: " + out)
def info(name, size, mtime):
    t = tarfile.TarInfo(ROOT + "/" + name); t.size, t.mtime, t.mode = size, mtime, 0o644
    t.uid = t.gid = 0; t.uname = t.gname = ""; return t
mt = int(os.path.getmtime(SNAP))
with tarfile.open(out, "x:gz", format=tarfile.PAX_FORMAT) as tar:
    for n in sorted(gen): tar.addfile(info(n, len(gen[n]), mt), io.BytesIO(gen[n]))
    for p in allow:
        b = read(p); tar.addfile(info("repo/" + p, len(b), int(os.path.getmtime(p))), io.BytesIO(b))

fail, names, data = [], [], {}
with tarfile.open(out, "r:gz") as tar:
    for m in tar.getmembers():
        names.append(m.name)
        if not m.isreg(): fail.append("non-regular " + m.name); continue
        if m.name.startswith("/") or ".." in m.name.split("/") or not m.name.startswith(ROOT + "/"):
            fail.append("unsafe " + m.name)
        data[m.name[len(ROOT) + 1:]] = tar.extractfile(m).read()
if len(names) != len(set(names)): fail.append("duplicates")
sums = dict((l.split("  ", 1)[1], l.split("  ", 1)[0]) for l in data["SHA256SUMS"].decode().splitlines())
if set(data) != set(sums) | {"SHA256SUMS"}: fail.append("member set != SHA256SUMS")
bad = [n for n, d in sums.items() if sha(data[n]) != d]
live = sum(1 for p in allow if sha(read(p)) == sums["repo/" + p])
excl = [(r"(^|/)\.git(/|$)", "git"), (r"datasets/cache", "cache"), (r"(^|/)target(/|$)", "target"),
        (r"\.pyc$|__pycache__", "pyc"), (r"\.(class|jar|tasty|tar\.gz|tgz)$", "compiled/archive"),
        (r"(^|/)\.env|\.pem$|\.key$|(^|/)credentials|(^|/)id_(rsa|ed25519)|(^|/)\.(aws|ssh)/", "credential"),
        (r"(^|/)settings(\.local)?\.json$|\.mcp\.json$|\.last-test-run$|/hooks/", "control")]
hits = {lab: [n for n in data if re.search(rx, n)] for rx, lab in excl}
hits = {k: v for k, v in hits.items() if v}
secret = re.compile(rb"AKIA[0-9A-Z]{16}|ghp_[A-Za-z0-9]{20,}|github_pat_|-----BEGIN [A-Z ]*PRIVATE KEY|aws_secret_access_key\s*=")
sec = [n for n, b in data.items() if secret.search(b)]
print(out); print("bytes", os.path.getsize(out)); print("members", len(names))
print("archive sha256", sha(read(out)))
print("allowlisted", len(allow), "snapshot", len(snapshot), "context", len(context), "evidence", len(evidence))
print("hash verified in archive", len(sums) - len(bad), "of", len(sums), "| equal to live", live, "of", len(allow))
print("delta present", all("repo/" + p in data for p in delta))
print("excluded hits", hits, "| secret hits", sec, "| failures", fail)
sys.exit(1 if fail or bad or hits or sec else 0)
