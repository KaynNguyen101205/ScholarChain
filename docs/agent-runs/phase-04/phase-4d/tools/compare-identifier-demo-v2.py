"""Compare the 4D real-sample demonstration with independent expectations (orchestrator).

Usage: python3 -I -B docs/agent-runs/phase-04/phase-4d/tools/compare-identifier-demo-v2.py <demo-dir> <expected-json-out> [<run-dir>]

v2 (after final review L1): an optional <run-dir> replaces the absolute run.dir printed by the run, so the comparison
replays on the retained copy under docs/agent-runs/phase-04/phase-4d/raw/demo/.

Expectations: test-engineer's retained script tests/adversarial/hadoop/tools/expected_identifier_demo.py, run as a
separate process (never imported) with the demonstration's snapshot labels; its stdout is saved to <expected-json-out>.
The placeholders <DBLP_RUN>, <SOURCE_RUN>, <ID_RUN> are replaced by the demonstration's RunIds. Compared exactly:
every expected counter of J03 and J04, every line count, and every expected observation, group and conflict record
(full JSON) against the published line with the same ID; the published ID sets must equal the expected ones.
"""
import glob, json, os, re, subprocess, sys

demo, expected_out = sys.argv[1], sys.argv[2]
run_dir_override = sys.argv[3] if len(sys.argv) > 3 else None
cmd = [sys.executable, "-I", "-B", "tests/adversarial/hadoop/tools/expected_identifier_demo.py",
       "--dblp-snapshot", "2026-10-03", "--source-snapshot", "api-pilot-2026-11-02",
       "--identifier-snapshot", "2026-10-03__api-pilot-2026-11-02"]
text = subprocess.run(cmd, capture_output=True, text=True, check=True).stdout
open(expected_out, "x", encoding="utf-8").write(text)
runs = {"<DBLP_RUN>": "run-4d000000000000000000000000000d01", "<SOURCE_RUN>": "run-4d000000000000000000000000000d02",
        "<ID_RUN>": "run-4d000000000000000000000000000d03"}
for k, v in runs.items():
    text = text.replace(k, v)
exp = json.loads(text)
problems = []

out = open(os.path.join(demo, "identifier.out.txt"), encoding="utf-8").read().splitlines()
kv = dict(l.split("=", 1) for l in out if "=" in l and not l.startswith("counter "))
for k, want in [("outcome", "SUCCEEDED"), ("exitCode", "0"), ("identifier.published", "true"),
                ("identifier.run.completion", "COMMITTED"), ("evidence.class", exp["evidenceClass"])]:
    if kv.get(k) != want:
        problems.append(f"{k}={kv.get(k)} expected {want}")
got = {}
for l in out:
    m = re.match(r"counter (\S+) (\S+) (\S+)=(-?\d+)$", l)
    if m and m.group(2).startswith("ScholarChain"):
        got.setdefault(m.group(1), {})[m.group(3)] = int(m.group(4))
ncounters = 0
for job, want in exp["counters"].items():
    for name, v in want.items():
        ncounters += 1
        if got.get(job, {}).get(name, 0) != v:
            problems.append(f"counter {job}.{name}={got.get(job, {}).get(name, 0)} expected {v}")
    for name, v in got.get(job, {}).items():
        if name not in want and v != 0:
            problems.append(f"counter {job}.{name}={v} not in expectations")

run_dir = run_dir_override or kv["run.dir"]
def lines(job, name):
    acc = []
    for p in sorted(glob.glob(os.path.join(run_dir, job, "output", name, "part-*"))):
        acc += [l for l in open(p, encoding="utf-8").read().split("\n") if l]
    return acc
for key, want in exp["lineCounts"].items():
    job, name = key.split("/")
    n = len(lines(job, name))
    if n != want:
        problems.append(f"lines {key}={n} expected {want}")

def compare(job, name, idkey, expected):
    published = {json.loads(l)[idkey]: json.loads(l) for l in lines(job, name)}
    if sorted(published) != sorted(e[idkey] for e in expected):
        problems.append(f"{name}: ID sets differ")
    for e in expected:
        p = published.get(e[idkey])
        if p is not None and p != e["record"]:
            problems.append(f"{name} {e[idkey]}: record differs")
compare("ExactIdentifierIndexJob", "observations", "observationId", exp["observations"])
compare("ExactIdentifierJoinJob", "groups", "groupId", exp["groups"])
compare("ExactIdentifierJoinJob", "conflicts", "conflictId", exp["conflicts"])

print(f"expected from: {' '.join(cmd)}")
print(f"compared: counters={ncounters} lineCounts={len(exp['lineCounts'])} observations={len(exp['observations'])} "
      f"groups={len(exp['groups'])} conflicts={len(exp['conflicts'])}")
print("problems=" + str(len(problems)))
for p in problems:
    print("  " + p)
sys.exit(1 if problems else 0)
