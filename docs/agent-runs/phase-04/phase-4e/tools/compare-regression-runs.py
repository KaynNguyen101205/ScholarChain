"""P3 DBLP, J02 and J03/J04 preservation comparison for Phase 4E (orchestrator).

Derived from docs/agent-runs/phase-04/phase-4d/tools/compare-regression-runs.py (v3, the 4D masked pattern), extended
to the two identifier runs identifier-r1 and identifier-r2.

Usage: python3 -I -B docs/agent-runs/phase-04/phase-4e/tools/compare-regression-runs.py <baseline-dir> <after-dir> \
         <baseline-label> <after-label> [--key-diff]

For each of real-r1, real-r2, fixture-r1, fixture-r2, openalex-r1, openalex-r2, identifier-r1, identifier-r2 (same
RunIds in both trees):
- every file under each job's output/ directory, including job-completion.json, and run-completion.json and
  source-run-completion.json must be byte-equal (Hadoop .crc sidecars included);
- run-manifest.json and run-outcome.json must be equal after the 4D masking: startedAt, endedAt, peak and overshoot
  values, job IDs, Hadoop FileSystemCounter.* and the TaskCounter environment values COMMITTED_HEAP_BYTES,
  GC_TIME_MILLIS, CPU_MILLISECONDS, PHYSICAL_MEMORY_BYTES, VIRTUAL_MEMORY_BYTES, SPLIT_RAW_BYTES, and the run-root
  label inside path strings;
- 4E extension, identifier runs only: identifier-run-completion.json and any upstream binding inside run-manifest.json
  and run-outcome.json carry each upstream's runDir (a path, masked by the label rule above) and runOutcomeSha256, the
  hash of that upstream's run-outcome.json. Upstream run-outcome.json files differ between trees only in masked
  timing fields (checked above), so runOutcomeSha256 is masked for the equality check, AND it is separately verified,
  in each tree, to equal the sha256 of that tree's upstream run-outcome.json at the recorded runDir. Every other field,
  including runCompletionSha256 and jobCompletionSha256, is compared exactly;
- the file sets must be equal.
Prints every difference; exits 0 only if there is none.
"""
import hashlib, json, os, re, sys

base, after, label_base, label_after = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4]
KEY_DIFF = '--key-diff' in sys.argv[5:]
MASK_KEYS = re.compile(r"(?i)(startedat|endedat|peak|overshoot|jobid)")
UPSTREAM_OUTCOME_KEY = "runOutcomeSha256"
problems, compared, verified_bindings = [], 0, 0

ENV_COUNTERS = {"COMMITTED_HEAP_BYTES", "GC_TIME_MILLIS", "CPU_MILLISECONDS", "PHYSICAL_MEMORY_BYTES",
                "VIRTUAL_MEMORY_BYTES", "SPLIT_RAW_BYTES"}
LABELS = [label_base, label_after]
RUNS = ["real-r1", "real-r2", "fixture-r1", "fixture-r2", "openalex-r1", "openalex-r2", "identifier-r1", "identifier-r2"]

def masked(v, group="", mask_upstream=False):
    if isinstance(v, dict):
        out = {}
        for k, x in v.items():
            if MASK_KEYS.search(k):
                out[k] = "<masked>"
            elif mask_upstream and k == UPSTREAM_OUTCOME_KEY:
                out[k] = "<masked-verified-separately>"
            elif group.endswith("FileSystemCounter") or (group.endswith("TaskCounter") and k in ENV_COUNTERS):
                out[k] = "<masked-env>"
            else:
                out[k] = masked(x, k, mask_upstream)
        return out
    if isinstance(v, str):
        for label in LABELS:
            v = v.replace("/" + label + "/", "/<label>/")
    if isinstance(v, list):
        return [masked(x, group, mask_upstream) for x in v]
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

def bindings(v):
    """Yield (runDir, runOutcomeSha256) for every dict that carries both keys."""
    if isinstance(v, dict):
        if isinstance(v.get("runDir"), str) and isinstance(v.get(UPSTREAM_OUTCOME_KEY), str):
            yield v["runDir"], v[UPSTREAM_OUTCOME_KEY]
        for x in v.values(): yield from bindings(x)
    elif isinstance(v, list):
        for x in v: yield from bindings(x)

def verify_bindings(tree, label, name, rel, doc):
    global verified_bindings
    for run_dir, recorded in bindings(doc):
        # The recorded runDir is absolute, from the original target tree. Re-root it at <tree> through the label.
        marker = "/" + label + "/"
        if marker not in run_dir:
            problems.append(f"{name}: {rel}: upstream runDir does not contain {marker}: {run_dir}")
            continue
        local = os.path.join(tree, run_dir.split(marker, 1)[1])
        path = os.path.join(local, "run-outcome.json")
        if not os.path.isfile(path):
            problems.append(f"{name}: {rel}: upstream run-outcome.json missing at {path}")
            continue
        actual = "sha256:" + hashlib.sha256(open(path, "rb").read()).hexdigest()
        if actual != recorded:
            problems.append(f"{name}: {rel}: recorded {UPSTREAM_OUTCOME_KEY} {recorded} != actual {actual} ({path})")
        else:
            verified_bindings += 1

def run_dir(root, name):
    runs = os.path.join(root, name, "runs")
    found = [d for d, _, fs in os.walk(runs) if "run-manifest.json" in fs]
    if len(found) != 1:
        problems.append(f"{name}: {len(found)} run directories under {runs}")
        return None
    return found[0]

for name in RUNS:
    a, b = run_dir(base, name), run_dir(after, name)
    if a is None or b is None:
        continue
    ident = name.startswith("identifier-")
    if os.path.relpath(a, os.path.join(base, name)) != os.path.relpath(b, os.path.join(after, name)):
        problems.append(f"{name}: run directory names differ")
    files_a = sorted(os.path.relpath(os.path.join(d, f), a) for d, _, fs in os.walk(a) for f in fs)
    files_b = sorted(os.path.relpath(os.path.join(d, f), b) for d, _, fs in os.walk(b) for f in fs)
    if files_a != files_b:
        problems.append(f"{name}: file sets differ: only-baseline={sorted(set(files_a)-set(files_b))} "
                        f"only-after={sorted(set(files_b)-set(files_a))}")
    for rel in sorted(set(files_a) & set(files_b)):
        pa, pb = os.path.join(a, rel), os.path.join(b, rel)
        json_masked = rel in ("run-manifest.json", "run-outcome.json") or (ident and rel == "identifier-run-completion.json")
        if json_masked:
            ja, jb = json.load(open(pa, encoding="utf-8")), json.load(open(pb, encoding="utf-8"))
            if ident:
                verify_bindings(base, label_base, name, rel, ja)
                verify_bindings(after, label_after, name, rel, jb)
            if masked(ja, mask_upstream=ident) != masked(jb, mask_upstream=ident):
                problems.append(f"{name}: {rel} differs after masking")
            if KEY_DIFF:
                fa, fb = flat(ja), flat(jb)
                for k in sorted(set(fa) | set(fb)):
                    if fa.get(k) != fb.get(k):
                        print(f"key-diff {name} {rel} {k}: {fa.get(k)!r} -> {fb.get(k)!r}")
            compared += 1
        elif "/output/" in "/" + rel or rel in ("run-completion.json", "source-run-completion.json"):
            if open(pa, "rb").read() != open(pb, "rb").read():
                problems.append(f"{name}: {rel} bytes differ")
            compared += 1

print(f"compared files={compared}")
print(f"verified upstream outcome bindings={verified_bindings}")
print("problems=" + str(len(problems)))
for p in problems:
    print("  " + p)
sys.exit(1 if problems else 0)
