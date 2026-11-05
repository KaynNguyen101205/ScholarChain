"""Phase 4H copy of phase-4g/tools/selftest-strict.py (next-slice-4h/06 A-7): the 4G cases n1-n6 and positive, unchanged,
plus n7 on a Crossref J02 tree. The 4G file stays byte-unchanged; the strict tool is phase-4g/tools/compare-strict.py.

Usage: python3 -I -B selftest-strict-4h.py <baseline-tree> <label> <work-dir> <crossref-tree> <crossref-label>

<baseline-tree> is a C0 baseline produced by phase-4g/tools/regression-runs.sh (it must hold real-r1, openalex-r1 and
identifier-r1 with their Hadoop .crc sidecars); <label> is its directory label (e.g. c0-baseline). <work-dir> must not
exist; nothing outside it is written.

Every case copies the three runs into <work>/<case>/{base,after}, applies ONE label edit to the stated tree, RE-SEALS
the whole hash chain of the edited tree (job-completion files[]/inputs[] hashes and byte counts, .crc sidecars,
completion jobs[].completionSha256, every upstream binding including upstreams[].files[]), then runs the strict tool and,
for n1 and n6, the 4F tool as a control.

Pass rule per case (17 §2): strict reports 0 rule-A problems (no "binding broken", no ".crc" mismatch) AND at least one
problem naming the edited label site, and exits 1 (n1-n6) or 0 (positive). Controls: the 4F tool exits 0 with 0
problems on n1 (the hazard) and on n6 (the skipped file).

Cases:
  n1  BASELINE copy: dblp-slice-v2 -> dblp-slice-v1 at real-r1 DblpExtractJob/works provenance.policyVersion (1 line)
  n2  AFTER copy: real-r1 run-manifest.json policyVersion dblp-slice-v2 -> dblp-slice-v1
  n3  AFTER copy: one openalex-r1 SourceNormalizeJob works line openalex-slice-v1 -> crossref-slice-v1
  n4  AFTER copy: one identifier-r1 ExactIdentifierIndexJob observations line originPolicyVersion v2 -> v1
  n5  AFTER copy: openalex-r1 run-outcome.json counter group ScholarChainOpenAlex renamed ScholarChainOpenAlexX
  n6  BOTH copies: an injected unclassified file real-r1/<rundir>/label-note.json whose label differs
  pos identical copies -> strict exit 0, 0 problems
  n7  AFTER copy (4H): one crossref-r1 SourceNormalizeJob works line crossref-slice-v1 -> openalex-slice-v1, re-sealed,
      from <crossref-tree> (a phase-4h/tools/crossref-runs.sh baseline); strict must exit 1 at the label site
"""
import hashlib, json, os, shutil, struct, subprocess, sys, zlib

HERE = os.path.dirname(os.path.abspath(__file__))
STRICT = os.path.normpath(os.path.join(HERE, "..", "..", "phase-4g", "tools", "compare-strict.py"))
F4 = os.path.normpath(os.path.join(HERE, "..", "..", "phase-4f", "tools", "compare-regression-runs-v2.py"))
RUNS = ("real-r1", "openalex-r1", "identifier-r1")
COMPLETIONS = ("run-completion.json", "source-run-completion.json", "identifier-run-completion.json",
               "candidate-run-completion.json")
ROLE_RUN_COMPLETION = {"DBLP_EXTRACT": "run-completion.json", "SOURCE_NORMALIZE": "source-run-completion.json",
                       "IDENTIFIER": "identifier-run-completion.json"}
ROLE_JOBS = {"DBLP_EXTRACT": ["DblpExtractJob"], "SOURCE_NORMALIZE": ["SourceNormalizeJob"],
             "IDENTIFIER": ["ExactIdentifierIndexJob", "ExactIdentifierJoinJob"]}


def rd(p):
    with open(p, "rb") as f:
        return f.read()


def wr(p, b):
    with open(p, "wb") as f:
        f.write(b)


def sha(b):
    return "sha256:" + hashlib.sha256(b).hexdigest()


def dumps(o):
    return json.dumps(o, separators=(",", ":"), ensure_ascii=False).encode()


def run_dir(tree, name):
    found = [d for d, _, fs in os.walk(os.path.join(tree, name, "runs")) if "run-manifest.json" in fs]
    assert len(found) == 1, (tree, name, found)
    return found[0]


def local(tree, label, p):
    m = "/" + label + "/"
    return os.path.join(tree, p.split(m, 1)[1]) if p.startswith("/") and m in p else p


def resolve_input(tree, label, rdir, p, ups):
    if p.startswith("/"):
        return local(tree, label, p)
    segs = p.split("/")
    base, rest = (ups[segs[0]], segs[1:]) if segs[0] in ups else (rdir, segs)
    for c in (os.path.join(base, rest[0], "output", *rest[1:]), os.path.join(base, *rest)):
        if os.path.isfile(c):
            return c
    return os.path.join(base, rest[0], "output", *rest[1:])


def upstream_dirs(tree, label, rdir):
    m = json.loads(rd(os.path.join(rdir, "run-manifest.json")))
    return {u["role"]: local(tree, label, u["runDir"]) for u in m.get("upstreams", []) if "role" in u and "runDir" in u}


def recrc(tree):
    for d, _, fs in os.walk(tree):
        for f in fs:
            if f.startswith(".") and f.endswith(".crc"):
                data_p = os.path.join(d, f[1:-4])
                if os.path.isfile(data_p):
                    c = rd(os.path.join(d, f))
                    bps = struct.unpack(">i", c[4:8])[0]
                    data = rd(data_p)
                    sums = b"".join(struct.pack(">I", zlib.crc32(data[i:i + bps])) for i in range(0, len(data), bps))
                    wr(os.path.join(d, f), c[:8] + sums)


def reseal(tree, label, runs=None):
    """Recompute every verifiable binding and .crc of every run in the tree, to a fixed point."""
    for _ in range(5):
        for name in (runs or RUNS):
            rdir = run_dir(tree, name)
            ups = upstream_dirs(tree, label, rdir)
            for d, _, fs in os.walk(rdir):
                if "job-completion.json" in fs:
                    p = os.path.join(d, "job-completion.json")
                    jc = json.loads(rd(p))
                    for e in jc.get("files", []):
                        t = os.path.join(d, e["path"])
                        e["sha256"], e["bytes"] = sha(rd(t)), os.path.getsize(t)
                    for e in jc.get("inputs", []):
                        t = resolve_input(tree, label, rdir, e["path"], ups)
                        if os.path.isfile(t):
                            e["sha256"], e["bytes"] = sha(rd(t)), os.path.getsize(t)
                    wr(p, dumps(jc))
            for f in COMPLETIONS + ("run-manifest.json", "run-outcome.json"):
                p = os.path.join(rdir, f)
                if not os.path.isfile(p):
                    continue
                doc = json.loads(rd(p))
                if f in COMPLETIONS:
                    for j in doc.get("jobs", []):
                        j["completionSha256"] = sha(rd(os.path.join(rdir, j["job"], "output", "job-completion.json")))
                for u in doc.get("upstreams", []) if isinstance(doc, dict) else []:
                    if not isinstance(u, dict) or "runDir" not in u:
                        continue
                    udir, role = local(tree, label, u["runDir"]), u.get("role")
                    if "runCompletionSha256" in u and role in ROLE_RUN_COMPLETION:
                        u["runCompletionSha256"] = sha(rd(os.path.join(udir, ROLE_RUN_COMPLETION[role])))
                    if "runOutcomeSha256" in u:
                        u["runOutcomeSha256"] = sha(rd(os.path.join(udir, "run-outcome.json")))
                    if "jobCompletionSha256" in u and role in ROLE_JOBS:
                        u["jobCompletionSha256"] = sha(rd(os.path.join(udir, ROLE_JOBS[role][0], "output", "job-completion.json")))
                    if isinstance(u.get("jobCompletionSha256s"), list) and role in ROLE_JOBS:
                        u["jobCompletionSha256s"] = [sha(rd(os.path.join(udir, jn, "output", "job-completion.json")))
                                                     for jn in ROLE_JOBS[role]][:len(u["jobCompletionSha256s"])]
                    for fe in u.get("files", []) if isinstance(u.get("files"), list) else []:
                        t = local(tree, label, fe["path"])
                        if os.path.isfile(t):
                            fe["sha256"] = sha(rd(t))
                            if "bytes" in fe:
                                fe["bytes"] = os.path.getsize(t)
                wr(p, dumps(doc))
        recrc(tree)


def first_part(rdir, job, out):
    d = os.path.join(rdir, job, "output", out)
    return os.path.join(d, sorted(x for x in os.listdir(d) if x.startswith("part-") and os.path.getsize(os.path.join(d, x)) > 0)[0])


def edit_first_line(path, fn):
    lines = rd(path).split(b"\n")
    for i, l in enumerate(lines):
        if l.strip():
            o = json.loads(l)
            if fn(o):
                lines[i] = dumps(o)
                wr(path, b"\n".join(lines))
                return
    raise AssertionError("no line edited in " + path)


def run_tool(tool, base, after, label, runs):
    r = subprocess.run([sys.executable, "-I", "-B", tool, base, after, label, label, "--runs", ",".join(runs),
                        "--byte-identical-runs", "openalex-r1"], capture_output=True, text=True)
    probs = [l.strip() for l in r.stdout.splitlines() if l.startswith("  ")]
    n = [l for l in r.stdout.splitlines() if l.startswith("problems=")]
    return r.returncode, (int(n[0].split("=")[1]) if n else -1), probs, r.stdout + r.stderr


def is_rule_a(p):
    return "binding broken" in p or "crc does not match" in p or "not a Hadoop crc" in p


def main():
    src, label, work, xsrc, xlabel = sys.argv[1:6]
    if os.path.exists(work):
        print("refusing: work dir exists")
        return 9
    os.makedirs(work)
    results = []

    def case(cid, edit_tree, edit, runs, site, expect_strict_exit, control=False, tree_src=None, tree_label=None, copy_runs=None):
        tsrc, tlabel, cruns = tree_src or src, tree_label or label, copy_runs or RUNS
        base, after = os.path.join(work, cid, "base"), os.path.join(work, cid, "after")
        for t in (base, after):
            for n in cruns:
                shutil.copytree(os.path.join(tsrc, n), os.path.join(t, n))
        for t in ({"base": [base], "after": [after], "both": [base, after], None: []}[edit_tree]):
            edit(t, "base" if t == base else "after")
            reseal(t, tlabel, cruns)
        rc, n, probs, out = run_tool(STRICT, base, after, tlabel, runs)
        rule_a = [p for p in probs if is_rule_a(p)]
        at_site = [p for p in probs if site and site in p]
        ok = rc == expect_strict_exit and not rule_a and (bool(at_site) if expect_strict_exit else n == 0)
        line = f"{cid}: strict exit={rc} problems={n} ruleA={len(rule_a)} atSite={len(at_site)}"
        ctl_ok = True
        if control:
            crc, cn, cprobs, cout = run_tool(F4, base, after, label, runs)
            ctl_ok = crc == 0 and cn == 0
            line += f" | 4F control exit={crc} problems={cn}"
            with open(os.path.join(work, cid + ".4f.out.txt"), "w") as f:
                f.write(cout)
        with open(os.path.join(work, cid + ".strict.out.txt"), "w") as f:
            f.write(out)
        results.append((line, ok and ctl_ok))

    def n1(t, side):
        p = first_part(run_dir(t, "real-r1"), "DblpExtractJob", "works")
        def fn(o):
            if o.get("provenance", {}).get("policyVersion") == "dblp-slice-v2":
                o["provenance"]["policyVersion"] = "dblp-slice-v1"
                return True
            return False
        edit_first_line(p, fn)

    def n2(t, side):
        p = os.path.join(run_dir(t, "real-r1"), "run-manifest.json")
        o = json.loads(rd(p)); assert o["policyVersion"] == "dblp-slice-v2"; o["policyVersion"] = "dblp-slice-v1"; wr(p, dumps(o))

    def n3(t, side):
        rdir = run_dir(t, "openalex-r1")
        outs = [o for o in os.listdir(os.path.join(rdir, "SourceNormalizeJob", "output")) if os.path.isdir(os.path.join(rdir, "SourceNormalizeJob", "output", o))]
        for o in sorted(outs):
            d = os.path.join(rdir, "SourceNormalizeJob", "output", o)
            for f in sorted(os.listdir(d)):
                p = os.path.join(d, f)
                if f.startswith("part-") and b'"openalex-slice-v1"' in rd(p):
                    b = rd(p); i = b.index(b'"openalex-slice-v1"')
                    wr(p, b[:i] + b'"crossref-slice-v1"' + b[i + len(b'"openalex-slice-v1"'):])
                    n3.site = "SourceNormalizeJob/output/" + o
                    return
        raise AssertionError("no openalex-slice-v1 in J02 outputs")

    def n4(t, side):
        p = first_part(run_dir(t, "identifier-r1"), "ExactIdentifierIndexJob", "observations")
        def fn(o):
            if o.get("originPolicyVersion") == "dblp-slice-v2":
                o["originPolicyVersion"] = "dblp-slice-v1"
                return True
            return False
        edit_first_line(p, fn)

    def n5(t, side):
        p = os.path.join(run_dir(t, "openalex-r1"), "run-outcome.json")
        b = rd(p); assert b'"ScholarChainOpenAlex"' in b
        wr(p, b.replace(b'"ScholarChainOpenAlex"', b'"ScholarChainOpenAlexX"'))

    def n6(t, side):
        p = os.path.join(run_dir(t, "real-r1"), "label-note.json")
        wr(p, dumps({"policyVersion": "dblp-slice-v2" if side == "base" else "dblp-slice-v1"}))

    case("n1", "base", n1, ["real-r1", "openalex-r1", "identifier-r1"], "DblpExtractJob/output/works", 1, control=True)
    case("n2", "after", n2, ["real-r1"], "run-manifest.json", 1)
    n3.site = None
    base3 = os.path.join(work, "n3")
    case("n3", "after", n3, ["openalex-r1"], "SourceNormalizeJob/output", 1)
    case("n4", "after", n4, ["real-r1", "openalex-r1", "identifier-r1"], "ExactIdentifierIndexJob/output/observations", 1)
    case("n5", "after", n5, ["openalex-r1"], "run-outcome.json", 1)
    case("n6", "both", n6, ["real-r1"], "label-note.json", 1, control=True)
    case("positive", None, None, ["real-r1", "openalex-r1", "identifier-r1"], None, 0)

    def n7(t, side):
        p = first_part(run_dir(t, "crossref-r1"), "SourceNormalizeJob", "works")
        def fn(o):
            if o.get("provenance", {}).get("policyVersion") == "crossref-slice-v1":
                o["provenance"]["policyVersion"] = "openalex-slice-v1"
                return True
            return False
        edit_first_line(p, fn)

    case("n7", "after", n7, ["crossref-r1"], "SourceNormalizeJob/output/works", 1,
         tree_src=xsrc, tree_label=xlabel, copy_runs=("crossref-r1",))

    allok = True
    for line, ok in results:
        print(line + ("  AS EXPECTED" if ok else "  UNEXPECTED"))
        allok &= ok
    print("strict selftest " + ("PASSED" if allok else "FAILED"))
    return 0 if allok else 1


if __name__ == "__main__":
    sys.exit(main())
