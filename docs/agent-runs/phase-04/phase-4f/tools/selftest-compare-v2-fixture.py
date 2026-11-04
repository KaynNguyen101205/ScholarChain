"""Self-test of the fixture rule of compare-regression-runs-v2.py (orchestrator, Phase 4F step 5; 24 A-5 rule 8,
26 B-1 and B-3, 27).

Usage: python3 -I -B selftest-compare-v2-fixture.py <baseline-tree> <label> <expected-file> <work-dir>

<baseline-tree> holds the committed baseline runs fixture-r1 and fixture-r2 (modules/hadoop/target/4f/baseline,
label "baseline"; it must contain the Hadoop .crc sidecars). <expected-file> is test-engineer's
dblp-types-fixture.expected.json. <work-dir> must not exist; nothing outside it is written.

The simulated after tree F0 is built from the baseline: the label is changed at the enumerated fields only, the
expected extra lines are inserted (into part-r-00000 of each named output, interleaved after the first baseline line
where there is one), the disappearing outputs are removed, the counters, framework record counts and scalars are set
to the expected after values, and every hash binding and .crc is recomputed.

Cases and expected results:
  F0  the simulated after tree                                         -> 0 problems
  F1  F0 plus a changed character in a baseline works line (rehashed)   -> detected (changed baseline line)
  F2  F0 minus one baseline mentions line (rehashed)                    -> detected (missing baseline line)
  F3  F0 with two baseline works lines swapped (rehashed)               -> detected (reordered baseline line)
  F4  F0 plus one stray extra works line (rehashed)                     -> detected (stray extra line)
  F5  F0 minus one expected J07 stats extra line (rehashed)             -> detected (missing expected stats line)
  F6  F0 with MENTIONS one above the expected after value (rehashed)    -> detected (wrong counter delta)
  F7  F0 with a works part changed and its listing not updated          -> detected (broken binding)
  F8  F0 compared against an expected file whose fixture-r1 runId is altered -> detected (unknown runId refused)
  F9  F0 compared against an expected file with one more entry           -> detected (entry matching no tree)
  F10 F0 with the venues part of fixture-r1 removed (rehashed)          -> detected (non-enumerated disappearance)
  F11 F0 with the rejects output kept (rehashed)                        -> detected (disappearing output present)
Exit 0 only if every case gives its expected result.
"""
import copy, json, os, shutil, subprocess, sys

HERE = os.path.dirname(os.path.abspath(__file__))
TOOL = os.path.join(HERE, "compare-regression-runs-v2.py")
RUNS = ("fixture-r1", "fixture-r2")
sys.path.insert(0, HERE)


def load(path, name):
    import importlib.util
    spec = importlib.util.spec_from_file_location(name, path)
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    return m


ST = load(os.path.join(HERE, "selftest-compare-v2.py"), "stv2")
rd, wr, dumps, run_dir, sha, recrc = ST.rd, ST.wr, ST.dumps, ST.run_dir, ST.sha, ST.recrc


def label_v2(tree, cm):
    for name in RUNS:
        rdir = run_dir(tree, name)
        for d, _, fs in os.walk(rdir):
            for f in fs:
                if f.startswith("part-") and not f.endswith(".crc"):
                    rel = os.path.relpath(os.path.join(d, f), rdir).split("/")
                    key = rel[0] + "/" + rel[2] if len(rel) >= 4 and rel[1] == "output" else None
                    flds = cm.LINE_FIELDS.get(key, [])
                    if flds:
                        ST.edit_lines(os.path.join(d, f), lambda o: [cm.substitute(o, p) for p in flds])
                if f in cm.JSON_FIELDS:
                    p = os.path.join(d, f)
                    o = json.loads(rd(p))
                    for fp in cm.JSON_FIELDS[f]:
                        cm.substitute(o, fp)
                    wr(p, dumps(o))


def part_lines(p):
    if not os.path.isfile(p):
        return []
    ls = rd(p).split(b"\n")
    if ls and ls[-1] == b"":
        ls.pop()
    return ls


def write_lines(p, ls):
    wr(p, b"".join(x + b"\n" for x in ls))


def ensure_crc(p):
    """Give a new part file a Hadoop .crc sidecar (512-byte chunks); recrc fills the sums."""
    c = os.path.join(os.path.dirname(p), "." + os.path.basename(p) + ".crc")
    if not os.path.exists(c):
        wr(c, b"crc\x00" + (512).to_bytes(4, "big"))


def rehash(tree, label, cm):
    comp = cm.Comparator(tree, tree, label, label, set(), set(), False)
    for _ in range(4):
        for name in RUNS:
            rdir = run_dir(tree, name)
            ups = comp.upstream_dirs(tree, label, rdir)
            for d, _, fs in os.walk(rdir):
                if "job-completion.json" in fs:
                    p = os.path.join(d, "job-completion.json")
                    jc = json.loads(rd(p))
                    for e in jc.get("files", []):
                        t = os.path.join(d, e["path"])
                        e["sha256"], e["bytes"] = sha(rd(t)), os.path.getsize(t)
                    for e in jc.get("inputs", []):
                        t = comp.resolve_input(tree, label, rdir, e["path"], ups)
                        if os.path.isfile(t):
                            e["sha256"], e["bytes"] = sha(rd(t)), os.path.getsize(t)
                    wr(p, dumps(jc))
            p = os.path.join(rdir, "run-completion.json")
            doc = json.loads(rd(p))
            for j in doc.get("jobs", []):
                j["completionSha256"] = sha(rd(os.path.join(rdir, j["job"], "output", "job-completion.json")))
            wr(p, dumps(doc))
        recrc(tree)


def build_after(tree, label, cm, exp):
    label_v2(tree, cm)
    for name in RUNS:
        entry = next(e for e in exp["runs"] if e["name"] == name)
        rdir = run_dir(tree, name)
        for d in entry["disappearingOutputs"]:
            out = os.path.join(rdir, d["job"], "output", d["output"])
            shutil.rmtree(out)
            p = os.path.join(rdir, d["job"], "output", "job-completion.json")
            jc = json.loads(rd(p))
            jc["files"] = [e for e in jc["files"] if not e["path"].startswith(d["output"] + "/")]
            wr(p, dumps(jc))
        for job, outs in entry["extraLines"].items():
            for out, ls in outs.items():
                if not ls:
                    continue
                od = os.path.join(rdir, job, "output", out)
                os.makedirs(od, exist_ok=True)
                p = os.path.join(od, "part-r-00000")
                new = not os.path.exists(p)
                base = part_lines(p)
                extra = [x.encode() for x in ls]
                write_lines(p, base[:1] + extra + base[1:])
                if new:
                    ensure_crc(p)
                    jp = os.path.join(rdir, job, "output", "job-completion.json")
                    jc = json.loads(rd(jp))
                    jc["files"].append({"path": f"{out}/part-r-00000", "bytes": 0, "sha256": ""})
                    jc["files"].sort(key=lambda e: e["path"])
                    wr(jp, dumps(jc))
        p = os.path.join(rdir, "run-outcome.json")
        o = json.loads(rd(p))
        fw = exp.get("frameworkCounters", {}).get("recordCounts", {})
        for j in o["jobs"]:
            for grp, cs in entry["counters"].get(j["job"], {}).items():
                g = j["counters"].setdefault(grp, {})
                for c, spec in cs.items():
                    if spec["after"] is None:
                        g.pop(c, None)
                    else:
                        g[c] = spec["after"]
            for grp, g in j["counters"].items():
                if "TaskCounter" in grp:
                    for c, spec in fw.get(j["job"], {}).items():
                        if c in g:
                            g[c] = spec["after"]
        for f, spec in entry["outcomeScalars"].items():
            o[f] = spec["after"]
        wr(p, dumps(o))
        p = os.path.join(rdir, "run-completion.json")
        o = json.loads(rd(p))
        for f, spec in entry["runCompletion"].items():
            o[f] = spec["after"]
        wr(p, dumps(o))
    rehash(tree, label, cm)


def first_part(tree, run, job, out):
    d = os.path.join(run_dir(tree, run), job, "output", out)
    return os.path.join(d, sorted(x for x in os.listdir(d) if x.startswith("part-") and os.path.getsize(os.path.join(d, x)) > 0)[0])


def main():
    src, label, expected, work = sys.argv[1:5]
    if os.path.exists(work):
        print("refusing: work dir exists")
        return 9
    os.makedirs(work)
    cm = load(TOOL, "cmpv2")
    exp = json.loads(rd(expected))
    results = []

    def case(cid, mutate=None, expfile=expected, expect_zero=False, rehash_after=True):
        base = os.path.join(work, cid, "base")
        after = os.path.join(work, cid, "after")
        for t in (base, after):
            for name in RUNS:
                shutil.copytree(os.path.join(src, name), os.path.join(t, name), symlinks=False)
        build_after(after, label, cm, exp)
        if mutate:
            mutate(after)
            if rehash_after:
                rehash(after, label, cm)
        r = subprocess.run([sys.executable, "-I", "-B", TOOL, base, after, label, label, "--runs", ",".join(RUNS),
                            "--byte-identical-runs", "", "--fixture-runs", ",".join(RUNS),
                            "--fixture-expected", expfile, "--key-diff"], capture_output=True, text=True)
        probs = [l for l in r.stdout.splitlines() if l.startswith("problems=")]
        n = int(probs[0].split("=")[1]) if probs else -1
        ok = (r.returncode == 0 and n == 0) if expect_zero else (r.returncode == 1 and n > 0)
        results.append((cid, ok, r.returncode, n))
        with open(os.path.join(work, cid + ".out.txt"), "w") as f:
            f.write(r.stdout + r.stderr)

    case("F0", expect_zero=True)

    def f1(t):
        p = first_part(t, "fixture-r1", "DblpExtractJob", "works")
        ls = part_lines(p)
        o = json.loads(ls[-1]); o["title"] = o["title"][:-1] + "X"; ls[-1] = dumps(o)
        write_lines(p, ls)
    case("F1", f1)

    def f2(t):
        p = first_part(t, "fixture-r1", "DblpExtractJob", "mentions")
        ls = part_lines(p)
        write_lines(p, ls[:-1])
    case("F2", f2)

    def f3(t):
        p = first_part(t, "fixture-r1", "DblpExtractJob", "works")
        ls = part_lines(p)
        ls[-1], ls[-2] = ls[-2], ls[-1]
        write_lines(p, ls)
    case("F3", f3)

    def f4(t):
        p = first_part(t, "fixture-r1", "DblpExtractJob", "works")
        ls = part_lines(p)
        o = json.loads(ls[1]); o["title"] = "Stray " + o["title"]
        write_lines(p, ls + [dumps(o)])
    case("F4", f4)

    def f5(t):
        e = next(x for x in exp["runs"] if x["name"] == "fixture-r1")
        drop = e["extraLines"]["PublicationTeamJob"]["stats"][0].encode()
        d = os.path.join(run_dir(t, "fixture-r1"), "PublicationTeamJob", "output", "stats")
        for f in os.listdir(d):
            if f.startswith("part-"):
                p = os.path.join(d, f)
                ls = part_lines(p)
                if drop in ls:
                    ls.remove(drop)
                    write_lines(p, ls)
                    return
    case("F5", f5)

    def f6(t):
        p = os.path.join(run_dir(t, "fixture-r1"), "run-outcome.json")
        o = json.loads(rd(p))
        j = next(x for x in o["jobs"] if x["job"] == "DblpExtractJob")
        j["counters"]["ScholarChainDblp"]["MENTIONS"] += 1
        wr(p, dumps(o))
    case("F6", f6)

    def f7(t):
        p = first_part(t, "fixture-r1", "DblpExtractJob", "works")
        wr(p, rd(p).replace(b'"title":"', b'"title":"Z', 1))
    case("F7", f7, rehash_after=False)

    e8 = copy.deepcopy(exp)
    next(x for x in e8["runs"] if x["name"] == "fixture-r1")["runId"] = "run-4f00000000000000000000000000ffff"
    p8 = os.path.join(work, "expected-F8.json"); wr(p8, dumps(e8))
    case("F8", expfile=p8)

    e9 = copy.deepcopy(exp)
    extra = copy.deepcopy(e9["runs"][0]); extra["name"] = "fixture-r9"; extra["runId"] = "run-4f000000000000000000000000000b09"
    e9["runs"].append(extra)
    p9 = os.path.join(work, "expected-F9.json"); wr(p9, dumps(e9))
    case("F9", expfile=p9)

    def f10(t):
        rdir = run_dir(t, "fixture-r1")
        shutil.rmtree(os.path.join(rdir, "DblpExtractJob", "output", "venues"))
        p = os.path.join(rdir, "DblpExtractJob", "output", "job-completion.json")
        jc = json.loads(rd(p)); jc["files"] = [e for e in jc["files"] if not e["path"].startswith("venues/")]
        wr(p, dumps(jc))
    case("F10", f10)

    def f11(t):
        rdir = run_dir(t, "fixture-r1")
        shutil.copytree(os.path.join(run_dir(src, "fixture-r1"), "DblpExtractJob", "output", "rejects"),
                        os.path.join(rdir, "DblpExtractJob", "output", "rejects"))
        p = os.path.join(rdir, "DblpExtractJob", "output", "job-completion.json")
        jc = json.loads(rd(p)); jc["files"].append({"path": "rejects/part-r-00000", "bytes": 0, "sha256": ""})
        jc["files"].sort(key=lambda e: e["path"]); wr(p, dumps(jc))
    case("F11", f11)

    allok = True
    for cid, ok, rc, n in results:
        print(f"{cid}: exit={rc} problems={n} {'AS EXPECTED' if ok else 'UNEXPECTED'}")
        allok &= ok
    print("fixture selftest " + ("PASSED" if allok else "FAILED"))
    return 0 if allok else 1


if __name__ == "__main__":
    sys.exit(main())
