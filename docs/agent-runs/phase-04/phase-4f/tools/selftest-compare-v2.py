"""Self-test of compare-regression-runs-v2.py (orchestrator, Phase 4F step 0; order condition 4).

Usage: python3 -I -B selftest-compare-v2.py <source-tree> <source-label> <work-dir>

<source-tree> holds committed runs real-r1 (DBLP), openalex-r1 (J02) and identifier-r1 (bound to both), for example
modules/hadoop/target/4e/baseline with label "baseline". <work-dir> must not exist; it is created under
modules/hadoop/target/4f/ and nothing outside it is written. Each case copies the two runs, mutates the copy and
runs the comparator. Both trees keep the source label inside recorded paths, so the label-in-path mask is not
exercised here (it is exercised by the real baseline/after runs).

Cases and expected results:
  T0  identical copy                                              -> 0 problems
  T1  simulated v2: label changed at the enumerated fields only, every hash chain and .crc recomputed -> 0 problems
  T2  T1 plus one changed character in a work title, hashes recomputed           -> detected (content)
  T3  the label text placed in a title in both trees (v1 in base, v2 in after),
      then T1; a global text replace would hide it                               -> detected (non-enumerated field)
  T4  T1 plus a changed works part whose job-completion listing is not updated   -> detected (hash binding)
  T5  T1 plus a wrong identifier upstreams[].runCompletionSha256                 -> detected (upstream binding)
  T6  T1 plus a new counter in the after run-outcome, not allowed                -> detected
  T6b the same counter allowed through --allowed-new-counters                    -> 0 problems
  T7  T1 plus MAP_OUTPUT_BYTES (uncompressed) changed in a label-normalized run   -> detected
  T7b T1 plus MAP_OUTPUT_MATERIALIZED_BYTES (compressed) changed                  -> 0 problems (masked, record 46)
  T8  T1 plus a wrong identifier manifest upstreams[].files[].sha256              -> detected (upstream binding)
Exit 0 only if every case gives its expected result.
"""
import hashlib, json, os, shutil, struct, subprocess, sys, zlib

HERE = os.path.dirname(os.path.abspath(__file__))
TOOL = os.path.join(HERE, "compare-regression-runs-v2.py")
V1, V2 = "dblp-slice-v1", "dblp-slice-v2"
sys.path.insert(0, HERE)


def sha(b):
    return "sha256:" + hashlib.sha256(b).hexdigest()


def rd(p):
    with open(p, "rb") as f:
        return f.read()


def wr(p, b):
    with open(p, "wb") as f:
        f.write(b)


def dumps(o):
    return json.dumps(o, separators=(",", ":"), ensure_ascii=False).encode()


def run_dir(tree, name):
    found = [d for d, _, fs in os.walk(os.path.join(tree, name, "runs")) if "run-manifest.json" in fs]
    assert len(found) == 1, (tree, name, found)
    return found[0]


def load_tool():
    import importlib.util
    spec = importlib.util.spec_from_file_location("cmpv2", TOOL)
    m = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(m)
    return m


def edit_lines(path, fn):
    out = []
    for l in rd(path).split(b"\n"):
        if l.strip():
            o = json.loads(l)
            fn(o)
            out.append(dumps(o))
        else:
            out.append(l)
    wr(path, b"\n".join(out))


def label_v2(tree, cm):
    """Change the label at the enumerated fields only, in both runs."""
    for name in ("real-r1", "identifier-r1"):
        rdir = run_dir(tree, name)
        for d, _, fs in os.walk(rdir):
            for f in fs:
                if f.startswith(("part-", )) and not f.endswith(".crc"):
                    rel = os.path.relpath(os.path.join(d, f), rdir).split("/")
                    key = rel[0] + "/" + rel[2] if len(rel) >= 4 and rel[1] == "output" else None
                    flds = cm.LINE_FIELDS.get(key, [])
                    if flds:
                        edit_lines(os.path.join(d, f), lambda o: [cm.substitute(o, p) for p in flds])
                if f in cm.JSON_FIELDS:
                    p = os.path.join(d, f)
                    o = json.loads(rd(p))
                    for fp in cm.JSON_FIELDS[f]:
                        cm.substitute(o, fp)
                    wr(p, dumps(o))


def rehash(tree, label, cm):
    """Recompute every verifiable binding and .crc, in dependency order, to a fixpoint."""
    comp = cm.Comparator(tree, tree, label, label, set(), set(), False)
    for _ in range(4):
        for name in ("real-r1", "identifier-r1"):
            rdir = run_dir(tree, name)
            ups = comp.upstream_dirs(tree, label, rdir)
            for d, _, fs in os.walk(rdir):
                if "job-completion.json" in fs:
                    p = os.path.join(d, "job-completion.json")
                    jc = json.loads(rd(p))
                    for e in jc.get("files", []):
                        e["sha256"] = sha(rd(os.path.join(d, e["path"])))
                    for e in jc.get("inputs", []):
                        t = comp.resolve_input(tree, label, rdir, e["path"], ups)
                        if os.path.isfile(t):
                            e["sha256"] = sha(rd(t))
                    wr(p, dumps(jc))
            for f in cm.COMPLETION_NAMES + ["run-manifest.json", "run-outcome.json"]:
                p = os.path.join(rdir, f)
                if not os.path.isfile(p):
                    continue
                doc = json.loads(rd(p))
                for j in doc.get("jobs", []) if f in cm.COMPLETION_NAMES else []:
                    j["completionSha256"] = sha(rd(os.path.join(rdir, j["job"], "output", "job-completion.json")))
                for u in doc.get("upstreams", []) if isinstance(doc, dict) else []:
                    if not isinstance(u, dict) or "runDir" not in u:
                        continue
                    udir = comp.local(tree, label, u["runDir"])
                    role = u.get("role")
                    if "runCompletionSha256" in u and role in cm.ROLE_RUN_COMPLETION:
                        u["runCompletionSha256"] = sha(rd(os.path.join(udir, cm.ROLE_RUN_COMPLETION[role])))
                    if "runOutcomeSha256" in u:
                        u["runOutcomeSha256"] = sha(rd(os.path.join(udir, "run-outcome.json")))
                    if "jobCompletionSha256" in u and role in cm.ROLE_JOBS:
                        u["jobCompletionSha256"] = sha(rd(os.path.join(udir, cm.ROLE_JOBS[role][0], "output", "job-completion.json")))
                    for fe in u.get("files", []) if isinstance(u.get("files"), list) else []:
                        t = comp.local(tree, label, fe["path"])
                        if os.path.isfile(t):
                            fe["sha256"] = sha(rd(t))
                    if isinstance(u.get("jobCompletionSha256s"), list) and role in cm.ROLE_JOBS:
                        u["jobCompletionSha256s"] = [sha(rd(os.path.join(udir, jn, "output", "job-completion.json")))
                                                     for jn in cm.ROLE_JOBS[role]][:len(u["jobCompletionSha256s"])]
                wr(p, dumps(doc))
        recrc(tree)


def recrc(tree):
    for d, _, fs in os.walk(tree):
        for f in fs:
            if f.endswith(".crc") and f.startswith("."):
                c = rd(os.path.join(d, f))
                data_p = os.path.join(d, f[1:-4])
                if not os.path.isfile(data_p):
                    continue
                bps = struct.unpack(">i", c[4:8])[0]
                data = rd(data_p)
                sums = b"".join(struct.pack(">I", zlib.crc32(data[i:i + bps])) for i in range(0, len(data), bps))
                wr(os.path.join(d, f), c[:8] + sums)


def first_works_part(tree):
    rdir = run_dir(tree, "real-r1")
    wd = os.path.join(rdir, "DblpExtractJob", "output", "works")
    return os.path.join(wd, sorted(x for x in os.listdir(wd) if x.startswith("part-") and os.path.getsize(os.path.join(wd, x)) > 0)[0])


def set_title(tree, fn):
    p = first_works_part(tree)
    lines = rd(p).split(b"\n")
    o = json.loads(lines[0])
    o["title"] = fn(o["title"])
    lines[0] = dumps(o)
    wr(p, b"\n".join(lines))


def copy_case(src, label, work, case):
    base = os.path.join(work, case, "base")
    after = os.path.join(work, case, "after")
    for t in (base, after):
        for name in ("real-r1", "openalex-r1", "identifier-r1"):
            shutil.copytree(os.path.join(src, name), os.path.join(t, name), symlinks=False)
    return base, after


def compare(base, after, label, extra=()):
    r = subprocess.run([sys.executable, "-I", "-B", TOOL, base, after, label, label,
                        "--runs", "real-r1,identifier-r1", "--byte-identical-runs", "", *extra],
                       capture_output=True, text=True)
    probs = [l for l in r.stdout.splitlines() if l.startswith("problems=")]
    return r.returncode, (int(probs[0].split("=")[1]) if probs else -1), r.stdout


def main():
    src, label, work = sys.argv[1:4]
    if os.path.exists(work):
        print("refusing: work dir exists")
        return 9
    os.makedirs(work)
    cm = load_tool()
    results = []

    def record(case, rc, n, out, expect_zero):
        ok = (rc == 0 and n == 0) if expect_zero else (rc == 1 and n > 0)
        results.append((case, ok, rc, n))
        with open(os.path.join(work, case + ".out.txt"), "w") as f:
            f.write(out)

    b, a = copy_case(src, label, work, "T0")
    record("T0", *compare(b, a, label), True)

    b, a = copy_case(src, label, work, "T1")
    label_v2(a, cm); rehash(a, label, cm)
    record("T1", *compare(b, a, label), True)

    b, a = copy_case(src, label, work, "T2")
    label_v2(a, cm); set_title(a, lambda t: t[:-1] + ("X" if t[-1] != "X" else "Y")); rehash(a, label, cm)
    record("T2", *compare(b, a, label), False)

    b, a = copy_case(src, label, work, "T3")
    set_title(b, lambda t: V1 + " " + t); rehash(b, label, cm)
    set_title(a, lambda t: V2 + " " + t); label_v2(a, cm); rehash(a, label, cm)
    record("T3", *compare(b, a, label), False)

    b, a = copy_case(src, label, work, "T4")
    label_v2(a, cm); rehash(a, label, cm)
    p = first_works_part(a)
    wr(p, rd(p).replace(b'"title":"', b'"title":"Z', 1))
    record("T4", *compare(b, a, label), False)

    b, a = copy_case(src, label, work, "T5")
    label_v2(a, cm); rehash(a, label, cm)
    p = os.path.join(run_dir(a, "identifier-r1"), "identifier-run-completion.json")
    o = json.loads(rd(p)); o["upstreams"][0]["runCompletionSha256"] = "sha256:" + "0" * 64; wr(p, dumps(o))
    record("T5", *compare(b, a, label), False)

    for case, allow in (("T6", False), ("T6b", True)):
        b, a = copy_case(src, label, work, case)
        label_v2(a, cm); rehash(a, label, cm)
        p = os.path.join(run_dir(a, "real-r1"), "run-outcome.json")
        o = json.loads(rd(p))
        job = o["jobs"][0]
        grp = next(g for g in job["counters"] if "ScholarChain" in g)
        job["counters"][grp]["SELFTEST_NEW_COUNTER"] = 0
        wr(p, dumps(o)); rehash(a, label, cm)
        extra = ()
        if allow:
            af = os.path.join(work, "allowed.txt")
            with open(af, "w") as f:
                f.write("SELFTEST_NEW_COUNTER\n")
            extra = ("--allowed-new-counters", af)
        record(case, *compare(b, a, label, extra), allow)

    # Added in step 5 (record 46): the compressed-counter mask is narrow, and upstream files[] hashes are bound per tree.
    for case, counter, expect_zero in (("T7", "MAP_OUTPUT_BYTES", False), ("T7b", "MAP_OUTPUT_MATERIALIZED_BYTES", True)):
        b, a = copy_case(src, label, work, case)
        label_v2(a, cm); rehash(a, label, cm)
        p = os.path.join(run_dir(a, "real-r1"), "run-outcome.json")
        o = json.loads(rd(p))
        tc = next(g for g in o["jobs"][0]["counters"] if g.endswith("TaskCounter"))
        o["jobs"][0]["counters"][tc][counter] += 1
        wr(p, dumps(o)); rehash(a, label, cm)
        record(case, *compare(b, a, label), expect_zero)

    b, a = copy_case(src, label, work, "T8")
    label_v2(a, cm); rehash(a, label, cm)
    p = os.path.join(run_dir(a, "identifier-r1"), "run-manifest.json")
    o = json.loads(rd(p)); o["upstreams"][0]["files"][0]["sha256"] = "sha256:" + "0" * 64; wr(p, dumps(o))
    record("T8", *compare(b, a, label), False)

    allok = True
    for case, ok, rc, n in results:
        print(f"{case}: exit={rc} problems={n} {'AS EXPECTED' if ok else 'UNEXPECTED'}")
        allok &= ok
    print("selftest " + ("PASSED" if allok else "FAILED"))
    return 0 if allok else 1


if __name__ == "__main__":
    sys.exit(main())
