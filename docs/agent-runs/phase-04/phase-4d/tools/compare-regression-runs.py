"""P3 DBLP and J02 preservation comparison for Phase 4D (derived from 4C compare-dblp-runs-v3.py) (orchestrator, 08 section 7).

Usage: python3 -I -B docs/agent-runs/phase-04/phase-4d/tools/compare-regression-runs.py <baseline-dir> <after-dir> <baseline-label> <after-label>

v3 (after final review 01, M1): the run-root labels that appear inside path strings are explicit arguments,
not derived from the directory basenames, so the comparison replays on the retained raw/ copies.
With --key-diff it also prints every differing masked key.

For each of real-r1, real-r2, fixture-r1, fixture-r2 (same RunIds in both trees):
- every file under each job's output/ directory, including job-completion.json, and run-completion.json must be
  byte-equal (Hadoop .crc sidecars included);
- run-manifest.json and run-outcome.json must be equal after masking startedAt, endedAt, peak and overshoot byte
  values, and job IDs (04 section 6.3), PLUS (v2, after v1 found them) these environment values:
  * Hadoop framework counters FileSystemCounter.* and TaskCounter COMMITTED_HEAP_BYTES, GC_TIME_MILLIS,
    CPU_MILLISECONDS, PHYSICAL_MEMORY_BYTES, VIRTUAL_MEMORY_BYTES, SPLIT_RAW_BYTES (heap, timing, and sizes that
    depend on the length of the run-root path);
  * the run-root label inside path strings (the baseline and after trees differ only in that directory name).
  Every ScholarChain counter and every other framework counter (record and group counts) is still compared exactly;
- the file sets must be equal.
Prints every difference; exits 0 only if there is none.
"""
import json, os, re, sys

base, after, label_base, label_after = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4]
KEY_DIFF = '--key-diff' in sys.argv[5:]
MASK_KEYS = re.compile(r"(?i)(startedat|endedat|peak|overshoot|jobid)")
problems, compared = [], 0

ENV_COUNTERS = {"COMMITTED_HEAP_BYTES", "GC_TIME_MILLIS", "CPU_MILLISECONDS", "PHYSICAL_MEMORY_BYTES",
                "VIRTUAL_MEMORY_BYTES", "SPLIT_RAW_BYTES"}
LABELS = [label_base, label_after]

def masked(v, group=""):
    if isinstance(v, dict):
        out = {}
        for k, x in v.items():
            if MASK_KEYS.search(k):
                out[k] = "<masked>"
            elif group.endswith("FileSystemCounter") or (group.endswith("TaskCounter") and k in ENV_COUNTERS):
                out[k] = "<masked-env>"
            else:
                out[k] = masked(x, k)
        return out
    if isinstance(v, str):
        for label in LABELS:
            v = v.replace("/" + label + "/", "/<label>/")
    if isinstance(v, list):
        return [masked(x, group) for x in v]
    if isinstance(v, str) and re.fullmatch(r"job_local\d+_\d+", v):
        return "<masked-job-id>"
    return v

def flat(v, p=""):
    out = {}
    if isinstance(v, dict):
        for k, x in v.items(): out.update(flat(x, p + "." + k))
    elif isinstance(v, list):
        for i, x in enumerate(v): out.update(flat(x, f"{p}[{i}]"))
    else:
        out[p] = v
    return out

def run_dir(root, name):
    runs = os.path.join(root, name, "runs")
    found = [os.path.join(d) for d, _, fs in os.walk(runs) if "run-manifest.json" in fs]
    if len(found) != 1:
        problems.append(f"{name}: {len(found)} run directories under {runs}")
        return None
    return found[0]

for name in ["real-r1", "real-r2", "fixture-r1", "fixture-r2", "openalex-r1", "openalex-r2"]:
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
            if KEY_DIFF:
                for k in sorted(set(flat(ja)) | set(flat(jb))):
                    if flat(ja).get(k) != flat(jb).get(k):
                        print(f"key-diff {name} {rel} {k}: {flat(ja).get(k)!r} -> {flat(jb).get(k)!r}")
            compared += 1
        elif "/output/" in "/" + rel or rel in ("run-completion.json", "source-run-completion.json"):
            if open(pa, "rb").read() != open(pb, "rb").read():
                problems.append(f"{name}: {rel} bytes differ")
            compared += 1

print(f"compared files={compared}")
print("problems=" + str(len(problems)))
for p in problems:
    print("  " + p)
sys.exit(1 if problems else 0)
