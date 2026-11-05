"""Phase 4G-C5: compare Crossref J02 runs with test-engineer's independent expected values (orchestrator).

Usage: python3 -I -B compare-crossref-expected.py <expected.json> <run-dir> [<run-dir> ...]
       python3 -I -B compare-crossref-expected.py --same <run-dir-a> <run-dir-b>   (byte equality of every output part)

Rules (phase-4g/16 §7, 17 §1, 18 §1 and the rulings in 23):
  - every named output of the expected file: the multiset of lines across its part files, after each occurrence of
    the run's own RunId is replaced by <RUN_ID> (OQ-C2-3), must equal the expected list exactly; an output with 0
    expected lines must have no non-empty part file; any named output directory not in the expected file is a problem;
  - counters (run-outcome.json, job SourceNormalizeJob, groups ScholarChainIngest and ScholarChainCrossref): a listed 0
    is satisfied only by absence; every non-zero listed value must be present and equal; a present counter of those
    groups that is not listed is a problem (OQ-C2-4);
  - outcome SUCCEEDED, exit 0; manifest policyVersion crossref-slice-v1, snapshot crossref-doi-cohort-2026-11-04;
  - the batch ID crossref-doi-cohort-2026-11-04-b1 appears in no output byte.
Prints every problem; exits 0 only if there is none.
"""
import collections, json, os, sys


def rd(p):
    with open(p, "rb") as f:
        return f.read()


def run_dir(root):
    found = [d for d, _, fs in os.walk(root) if "run-manifest.json" in fs]
    if len(found) != 1:
        raise SystemExit(f"{root}: {len(found)} run directories")
    return found[0]


def outputs(rdir):
    base = os.path.join(rdir, "SourceNormalizeJob", "output")
    out = {}
    for name in sorted(os.listdir(base)):
        d = os.path.join(base, name)
        if not os.path.isdir(d):
            continue
        parts = sorted(f for f in os.listdir(d) if f.startswith("part-"))
        out[name] = [rd(os.path.join(d, f)) for f in parts]
    return out


def compare(expected, root, problems):
    rdir = run_dir(root)
    man = json.loads(rd(os.path.join(rdir, "run-manifest.json")))
    oc = json.loads(rd(os.path.join(rdir, "run-outcome.json")))
    rid = man["runId"]
    tag = os.path.basename(root.rstrip("/"))
    if oc.get("outcome") != "SUCCEEDED" or oc.get("exitCode") != 0:
        problems.append(f"{tag}: outcome {oc.get('outcome')} exit {oc.get('exitCode')}")
    if man.get("policyVersion") != expected["run"]["policyVersion"]:
        problems.append(f"{tag}: manifest policyVersion {man.get('policyVersion')}")
    if man.get("snapshot") != expected["run"]["snapshot"]:
        problems.append(f"{tag}: manifest snapshot {man.get('snapshot')}")
    outs = outputs(rdir)
    batch = expected["run"]["batchIdInNoLine"].encode()
    for name, parts in outs.items():
        for b in parts:
            if batch in b:
                problems.append(f"{tag}: batch ID found in output {name}")
    exp_outs = expected["namedOutputs"]
    for name in sorted(set(outs) - set(exp_outs)):
        if any(p for p in outs[name]):
            problems.append(f"{tag}: unexpected non-empty named output {name}")
    for name, exp_lines in exp_outs.items():
        got = collections.Counter()
        for b in outs.get(name, []):
            for l in b.split(b"\n"):
                if l:
                    got[l.decode("utf-8").replace(rid, "<RUN_ID>")] += 1
        want = collections.Counter(exp_lines)
        if got != want:
            miss = sum((want - got).values())
            extra = sum((got - want).values())
            problems.append(f"{tag}: {name}: {extra} unexpected line(s), {miss} expected line(s) absent")
            for x in list((got - want))[:3]:
                print(f"  diff {tag} {name} unexpected: {x[:240]}")
            for x in list((want - got))[:3]:
                print(f"  diff {tag} {name} missing:    {x[:240]}")
        if not exp_lines and any(p for p in outs.get(name, [])):
            problems.append(f"{tag}: {name}: expected no lines")
    jobs = [j for j in oc.get("jobs", []) if j.get("job") == expected["run"]["job"]]
    if len(jobs) != 1:
        problems.append(f"{tag}: {len(jobs)} {expected['run']['job']} entries in run-outcome.json")
        return
    counters = jobs[0].get("counters", {})
    for grp, exp in expected["counters"].items():
        have = counters.get(grp, {})
        for c, v in exp.items():
            if v == 0:
                if c in have:
                    problems.append(f"{tag}: counter {grp}/{c} present ({have[c]}); a 0 must be absent")
            elif have.get(c) != v:
                problems.append(f"{tag}: counter {grp}/{c} = {have.get(c)}, expected {v}")
        for c in sorted(set(have) - set(exp)):
            problems.append(f"{tag}: counter {grp}/{c} = {have[c]} is not in the expected catalog")


def same(a, b, problems):
    oa, ob = outputs(run_dir(a)), outputs(run_dir(b))
    if sorted(oa) != sorted(ob):
        problems.append("named output sets differ")
    for name in sorted(set(oa) & set(ob)):
        if oa[name] != ob[name]:
            problems.append(f"output {name} bytes differ")


def main(argv):
    problems = []
    if argv and argv[0] == "--same":
        same(argv[1], argv[2], problems)
    else:
        expected = json.loads(rd(argv[0]))
        for root in argv[1:]:
            compare(expected, root, problems)
    print("problems=" + str(len(problems)))
    for p in problems:
        print("  " + p)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
