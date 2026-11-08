"""Phase 5A post-commit H5(a): per-file sha256 of committed candidate-a against <label>/candidate-a-v1-replay. Usage: compare-v1.py <repo root> <label>. Read-only."""
import hashlib, os, sys
ROOT = sys.argv[1]
SNAP = "snapshot=2026-10-03__api-pilot-2026-11-02"
RUN = "run=run-4e000000000000000000000000000d0a"
A = os.path.join(ROOT, "docs/agent-runs/phase-04/phase-4e/raw/demo/candidate-a/runs", SNAP, RUN)
B = os.path.join(ROOT, "modules/hadoop/target/5a", sys.argv[2], "candidate-a-v1-replay/runs", SNAP, RUN)
def files(d):
    out = set()
    for r, ds, fs in os.walk(d):
        ds[:] = [x for x in ds if x not in ("hadoop-tmp", "jvm-tmp")]
        for f in fs:
            if f.endswith(".crc"):
                continue
            out.add(os.path.relpath(os.path.join(r, f), d))
    return out
def sha(p):
    return hashlib.sha256(open(p, "rb").read()).hexdigest()
fa, fb = files(A), files(B)
same = differ = 0
for rel in sorted(fa | fb):
    a = sha(os.path.join(A, rel)) if rel in fa else "ABSENT"
    b = sha(os.path.join(B, rel)) if rel in fb else "ABSENT"
    v = "SAME" if a == b else "DIFFER"
    same += v == "SAME"; differ += v == "DIFFER"
    print(f"{rel}  committed={a}  replay={b}  {v}")
pub = [r for r in sorted(fa | fb) if "/output/" in r and r.split("/output/")[0] in
       ("BlockKeyL0Job", "BlockKeyL1Job", "BlockKeyL2Job", "CandidateCapJob") and
       r.split("/output/")[1].split("/")[0] in ("blocks", "coverage", "candidates", "links", "overflow")]
jc = [r for r in sorted(fa | fb) if r.endswith("/output/job-completion.json")]
def ok(rs):
    return all(r in fa and r in fb and sha(os.path.join(A, r)) == sha(os.path.join(B, r)) for r in rs)
print(f"files compared {len(fa | fb)}: SAME {same}, DIFFER {differ}")
print(f"published parts {len(pub)} all byte-identical: {ok(pub)}")
print(f"job-completion.json {len(jc)} all byte-identical: {ok(jc)}")
