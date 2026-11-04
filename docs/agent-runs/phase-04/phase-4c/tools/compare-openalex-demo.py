"""Compare a 4C OpenAlex demonstration run with independently computed expectations (orchestrator).

Usage: python3 -I -B docs/agent-runs/phase-04/phase-4c/tools/compare-openalex-demo.py <demo-dir> <snapshot>

Expectations come from test-engineer's retained script, tests/adversarial/hadoop/tools/expected_openalex_demo.py.
That script is loaded unmodified; its SNAPSHOT is set to <snapshot> and its main() is called. It writes nothing.
Every counter, line count, field tally, entity ID and every field of every expected work, mention, assertion and
association is compared with the published output of the run. Prints a report; exits 0 only if everything matches.
"""
import glob, importlib.util, json, os, re, sys

sys.dont_write_bytecode = True
demo, snapshot = sys.argv[1], sys.argv[2]
root = os.getcwd()
spec = importlib.util.spec_from_file_location(
    "expected_openalex_demo", os.path.join(root, "tests/adversarial/hadoop/tools/expected_openalex_demo.py"))
mod = importlib.util.module_from_spec(spec)
spec.loader.exec_module(mod)
mod.SNAPSHOT = snapshot
exp = json.loads(mod.main(root))

problems = []
out = open(os.path.join(demo, "demo.out.txt"), encoding="utf-8").read().splitlines()
kv = dict(l.split("=", 1) for l in out if "=" in l and not l.startswith("counter "))
for key, want in [("outcome", "SUCCEEDED"), ("exitCode", "0"), ("source.published", "true"),
                  ("source.run.completion", "COMMITTED")]:
    if kv.get(key) != want:
        problems.append(f"{key}={kv.get(key)} expected {want}")
counters = {}
for l in out:
    m = re.match(r"counter (\S+) (\S+) (\S+)=(-?\d+)$", l)
    if m:
        counters.setdefault(m.group(2), {})[m.group(3)] = int(m.group(4))
for group, want in exp["counters"].items():
    got = counters.get(group, {})
    for name, v in want.items():
        if got.get(name, 0) != v:
            problems.append(f"counter {group}.{name}={got.get(name, 0)} expected {v}")
    for name, v in got.items():
        if name not in want and v != 0:
            problems.append(f"counter {group}.{name}={v} not in expectations")

run_dir = kv.get("run.dir", "")
outdir = os.path.join(run_dir, "SourceNormalizeJob", "output")
def lines(name):
    acc = []
    for p in sorted(glob.glob(os.path.join(outdir, name, "part-*"))):
        with open(p, encoding="utf-8") as fh:
            acc += [l for l in fh.read().split("\n") if l]
    return acc
for name, want in exp["lineCounts"].items():
    got = len(lines(name))
    if got != want:
        problems.append(f"lines {name}={got} expected {want}")

tallies = {}
for l in lines("field-tallies"):
    o = json.loads(l)
    tallies[o["tally"]] = o["count"]
if tallies != exp["fieldTallies"]:
    problems.append(f"field-tallies {tallies} expected {exp['fieldTallies']}")

def ids(name, key):
    return sorted(json.loads(l)[key] for l in lines(name))
if ids("institutions", "institutionId") != exp["institutions"]:
    problems.append("institution IDs differ")
if ids("topics", "topicId") != exp["topics"]:
    problems.append("topic IDs differ")

def check(name, key, expected, special=None):
    published = {}
    for l in lines(name):
        o = json.loads(l)
        published[o[key]] = o
    if sorted(published) != sorted(e[key] for e in expected):
        problems.append(f"{name}: ID set differs")
    for e in expected:
        o = published.get(e[key])
        if o is None:
            continue
        for f, v in e.items():
            got = special(f, o) if special and f in ("authors",) else o.get(f)
            if got != v:
                problems.append(f"{name} {e[key]} field {f}: {got!r} expected {v!r}")
check("works", "workId", exp["works"], special=lambda f, o: len(o["authors"]))
check("mentions", "mentionId", exp["mentions"])
check("assertions", "assertionId", exp["assertions"])
check("associations", "associationId", exp["associations"])

print(f"snapshot={snapshot} expected-input-sha256={exp['input']['sha256']}")
print(f"compared: counters={sum(len(v) for v in exp['counters'].values())} lineCounts={len(exp['lineCounts'])} "
      f"tallies={len(exp['fieldTallies'])} works={len(exp['works'])} mentions={len(exp['mentions'])} "
      f"assertions={len(exp['assertions'])} associations={len(exp['associations'])} "
      f"institutions={len(exp['institutions'])} topics={len(exp['topics'])}")
print("problems=" + str(len(problems)))
for p in problems:
    print("  " + p)
sys.exit(1 if problems else 0)
