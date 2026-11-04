"""P3 DBLP preservation comparison for Phase 4C (orchestrator, 08 section 7).

Usage: python3 -I -B docs/agent-runs/phase-04/phase-4c/tools/compare-dblp-runs.py <baseline-dir> <after-dir>

For each of real-r1, real-r2, fixture-r1, fixture-r2 (same RunIds in both trees):
- every file under each job's output/ directory, including job-completion.json, and run-completion.json must be
  byte-equal (Hadoop .crc sidecars included);
- run-manifest.json and run-outcome.json must be equal after masking startedAt, endedAt, peak and overshoot byte
  values, and job IDs (04 section 6.3);
- the file sets must be equal.
Prints every difference; exits 0 only if there is none.
"""
import json, os, re, sys

base, after = sys.argv[1], sys.argv[2]
MASK_KEYS = re.compile(r"(?i)(startedat|endedat|peak|overshoot|jobid)")
problems, compared = [], 0

def masked(v):
    if isinstance(v, dict):
        return {k: ("<masked>" if MASK_KEYS.search(k) else masked(x)) for k, x in v.items()}
    if isinstance(v, list):
        return [masked(x) for x in v]
    if isinstance(v, str) and re.fullmatch(r"job_local\d+_\d+", v):
        return "<masked-job-id>"
    return v

def run_dir(root, name):
    runs = os.path.join(root, name, "runs")
    found = [os.path.join(d) for d, _, fs in os.walk(runs) if "run-manifest.json" in fs]
    if len(found) != 1:
        problems.append(f"{name}: {len(found)} run directories under {runs}")
        return None
    return found[0]

for name in ["real-r1", "real-r2", "fixture-r1", "fixture-r2"]:
    a, b = run_dir(base, name), run_dir(after, name)
    if a is None or b is None:
        continue
    if os.path.relpath(a, os.path.join(base, name)) != os.path.relpath(b, os.path.join(after, name)):
        problems.append(f"{name}: run directory names differ")
    files_a = sorted(os.path.relpath(os.path.join(d, f), a) for d, _, fs in os.walk(a) for f in fs)
    files_b = sorted(os.path.relpath(os.path.join(d, f), b) for d, _, fs in os.walk(b) for f in fs)
    if files_a != files_b:
        problems.append(f"{name}: file sets differ: only-baseline={sorted(set(files_a)-set(files_b))} "
                        f"only-after={sorted(set(files_b)-set(files_a))}")
    for rel in sorted(set(files_a) & set(files_b)):
        pa, pb = os.path.join(a, rel), os.path.join(b, rel)
        if rel in ("run-manifest.json", "run-outcome.json"):
            ja, jb = json.load(open(pa, encoding="utf-8")), json.load(open(pb, encoding="utf-8"))
            if masked(ja) != masked(jb):
                problems.append(f"{name}: {rel} differs after masking")
            compared += 1
        elif "/output/" in "/" + rel or rel == "run-completion.json":
            if open(pa, "rb").read() != open(pb, "rb").read():
                problems.append(f"{name}: {rel} bytes differ")
            compared += 1

print(f"compared files={compared}")
print("problems=" + str(len(problems)))
for p in problems:
    print("  " + p)
sys.exit(1 if problems else 0)
