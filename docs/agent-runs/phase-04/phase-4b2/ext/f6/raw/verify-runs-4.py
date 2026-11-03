"""Verify a finished run directory: job completions chain to run completion, listed files match size and sha256."""
import hashlib, json, os, sys

def sha(p):
    h = hashlib.sha256()
    with open(p, "rb") as f:
        h.update(f.read())
    return h.hexdigest()

for run_root in sys.argv[1:]:
    rcs = [os.path.join(d, "run-completion.json") for d, _, fs in os.walk(run_root) if "run-completion.json" in fs]
    assert len(rcs) == 1, rcs
    rd = os.path.dirname(rcs[0])
    rc = json.load(open(rcs[0]))
    listed = ok = 0
    problems = []
    for j in rc["jobs"]:
        jc = os.path.join(rd, j["job"], "output", "job-completion.json")
        if "sha256:" + sha(jc) != j["completionSha256"]:
            problems.append("completion hash " + j["job"])
        doc = json.load(open(jc))
        for f in doc.get("files", []):
            listed += 1
            p = os.path.join(rd, j["job"], "output", f["path"]) if "path" in f else None
            if p is None or not os.path.isfile(p):
                problems.append("missing " + json.dumps(f)[:120]); continue
            want = f.get("sha256", "")
            got = "sha256:" + sha(p) if want.startswith("sha256:") else sha(p)
            size_ok = ("bytes" not in f) or f["bytes"] == os.path.getsize(p)
            if got == want and size_ok: ok += 1
            else: problems.append("mismatch " + f["path"])
    others = sorted(os.listdir(rd))
    print(f"{run_root}: runId={rc['runId']} pairBudget={rc['pairBudget']} emittedPairs={rc['emittedPairs']} "
          f"listed={listed} verified={ok} problems={problems} runDirEntries={others}")
