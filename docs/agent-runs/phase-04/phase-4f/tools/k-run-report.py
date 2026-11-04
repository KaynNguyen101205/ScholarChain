"""Phase 4F step 5 k-run report (orchestrator; 24 A-10). Reads only run directories under modules/hadoop/target/4f/.

Usage: python3 -I -B k-run-report.py <k-run-dir> <k> [--expect-r1-r2]

For each run k<k>-r<R> under <k-run-dir>: outcome, exit, duration, peak work-directory bytes; J01 counters per type
(RECORD_TYPE_*), per-type accepted works from works.recordType; reject reasons; zero-author and editor-only works;
J07 maximum team size and the oversize-teams line count; J08 largest pair expansion and the total; J01 venue group sizes
(records per venueId from the J01 `stats` venue lines: maximum, groups above 1,024 values, distribution); the largest
works line. With --expect-r1-r2: R=1 and R=2 output multisets per named output are equal after masking the run ID.
Then the count check against the C-DS statistics (record 18) for that k. Prints JSON, then a PASS/FAIL line per check.
"""
import collections, json, os, re, sys

C_DS = {  # record 18: records, authored, mentions, pairs (sum n(n-1)/2), max n, n>100, editor-only
    500: (3027, 2140, 4899, 6236, 18, 0, 457),
    1000: (6027, 4622, 10612, 13990, 29, 0, 779),
    2000: (12027, 9248, 21387, 32287, 37, 0, 1673),
    3000: (18027, 13865, 32074, 48322, 37, 0, 2679),
}
TYPES = ["article", "inproceedings", "proceedings", "book", "incollection", "phdthesis", "mastersthesis"]


def lines(d):
    out = []
    if not os.path.isdir(d):
        return out
    for f in sorted(os.listdir(d)):
        if f.startswith("part-"):
            with open(os.path.join(d, f), "rb") as fh:
                out += [l for l in fh.read().split(b"\n") if l]
    return out


def run_dir(root):
    found = [d for d, _, fs in os.walk(os.path.join(root, "runs")) if "run-manifest.json" in fs]
    return found[0] if len(found) == 1 else None


def report(root):
    rd = run_dir(root)
    if rd is None:
        return {"error": "no single run directory"}
    o = json.load(open(os.path.join(rd, "run-outcome.json")))
    m = json.load(open(os.path.join(rd, "run-manifest.json")))
    c = {j["job"]: j.get("counters", {}) for j in o.get("jobs", [])}
    j01 = {**c.get("DblpExtractJob", {}).get("ScholarChainIngest", {}), **c.get("DblpExtractJob", {}).get("ScholarChainDblp", {})}
    j07 = {**c.get("PublicationTeamJob", {}).get("ScholarChainIngest", {}), **c.get("PublicationTeamJob", {}).get("ScholarChainDblp", {})}
    j08 = {**c.get("CoauthorPairExpansionJob", {}).get("ScholarChainIngest", {}), **c.get("CoauthorPairExpansionJob", {}).get("ScholarChainDblp", {})}
    out = os.path.join(rd, "DblpExtractJob", "output")
    works = [json.loads(l) for l in lines(os.path.join(out, "works"))]
    rejects = [json.loads(l) for l in lines(os.path.join(out, "rejects"))]
    stats = [json.loads(l) for l in lines(os.path.join(out, "stats"))]
    teams_stats = [json.loads(l) for l in lines(os.path.join(rd, "PublicationTeamJob", "output", "stats"))]
    oversize = lines(os.path.join(rd, "PublicationTeamJob", "output", "oversize-teams"))
    pairs_stats = [json.loads(l) for l in lines(os.path.join(rd, "CoauthorPairExpansionJob", "output", "stats"))]
    venue_groups = [s["values"] for s in stats if s.get("kind") == "venue"]
    hist = collections.Counter()
    for v in venue_groups:
        hist["1" if v == 1 else "2-10" if v <= 10 else "11-100" if v <= 100 else "101-1024" if v <= 1024 else ">1024"] += 1
    reasons = collections.Counter()
    for r in rejects:
        reasons[r.get("reason") or r.get("rejectReason") or "?"] += 1
    largest_line = 0
    for l in lines(os.path.join(out, "works")):
        largest_line = max(largest_line, len(l))
    return {
        "runId": m.get("runId"), "evidenceClass": m.get("evidenceClass"), "policyVersion": m.get("policyVersion"),
        "inputSha256": m.get("inputSha256"), "inputBytes": m.get("inputBytes"), "framedRecords": m.get("framedRecords"),
        "outcome": o.get("outcome"), "exitCode": o.get("exitCode"), "refusalCode": o.get("refusalCode"),
        "startedAt": o.get("startedAt"), "endedAt": o.get("endedAt"),
        "peakWorkDirBytes": o.get("peakWorkDirBytes"), "maxWorkDirBytes": o.get("maxWorkDirBytes"),
        "teams": o.get("teams"), "maxTeamSize": o.get("maxTeamSize"), "largestPairExpansion": o.get("largestPairExpansion"),
        "pairBudget": o.get("pairBudget"), "maxGroupDistinctValues": o.get("maxGroupDistinctValues"),
        "j01": j01, "j07": j07, "j08": j08,
        "worksByRecordType": dict(collections.Counter(w.get("recordType") for w in works)),
        "zeroAuthorWorks": sum(1 for w in works if not w.get("authors")),
        "rejectReasons": dict(reasons),
        "maxTeamSizeFromStats": max([t["teamSize"] for t in teams_stats] or [0]),
        "oversizeTeamLines": len(oversize),
        "largestPairExpansionFromStats": max([p["pairs"] for p in pairs_stats] or [0]),
        "pairsTotalFromStats": sum(p["pairs"] for p in pairs_stats),
        "venueGroups": {"count": len(venue_groups), "max": max(venue_groups or [0]),
                        "above1024": sum(1 for v in venue_groups if v > 1024), "histogram": dict(hist)},
        "largestWorksLineBytes": largest_line,
    }


def multiset(root):
    rd = run_dir(root)
    rid = json.load(open(os.path.join(rd, "run-manifest.json")))["runId"].encode()
    out = {}
    for d, _, fs in os.walk(rd):
        for f in fs:
            if f.startswith("part-"):
                rel = os.path.relpath(d, rd).split("/")
                key = rel[0] + "/" + rel[-1]
                with open(os.path.join(d, f), "rb") as fh:
                    for l in fh.read().split(b"\n"):
                        if l:
                            out.setdefault(key, collections.Counter())[l.replace(rid, b"<run>")] += 1
    return out


def main(argv):
    root, k = argv[0], int(argv[1])
    names = sorted(n for n in os.listdir(root) if re.fullmatch(rf"k{k}-r\d+", n))
    rep = {n: report(os.path.join(root, n)) for n in names}
    checks = []
    if "--expect-r1-r2" in argv:
        a, b = multiset(os.path.join(root, f"k{k}-r1")), multiset(os.path.join(root, f"k{k}-r2"))
        same = a == b
        checks.append(("R=1 and R=2 output multisets equal (run ID masked)", same,
                       "" if same else str(sorted(x for x in set(a) | set(b) if a.get(x) != b.get(x)))))
    for n, r in rep.items():
        if "error" in r:
            checks.append((f"{n}: run directory", False, r["error"]))
            continue
        checks.append((f"{n}: SUCCEEDED exit 0", r["outcome"] == "SUCCEEDED" and r["exitCode"] == 0,
                       f"{r['outcome']} {r['exitCode']} {r['refusalCode']}"))
        checks.append((f"{n}: evidence class REAL_RAW_EXTRACT, policy dblp-slice-v2",
                       r["evidenceClass"] == "REAL_RAW_EXTRACT" and r["policyVersion"] == "dblp-slice-v2",
                       f"{r['evidenceClass']} {r['policyVersion']}"))
        if k in C_DS:
            recs, authored, mentions, pairs, maxn, over, edonly = C_DS[k]
            j01, j07, j08 = r["j01"], r["j07"], r["j08"]
            rejected = j01.get("REJECTED", 0)
            exact = [
                ("records (J01 INPUT)", j01.get("INPUT"), recs),
                ("accepted (J01 ACCEPTED)", j01.get("ACCEPTED"), recs - rejected),
                ("mentions (J01 MENTIONS)", j01.get("MENTIONS"), mentions),
                ("pairs (J08 EMITTED_PAIR)", j08.get("EMITTED_PAIR"), pairs),
                ("pairs (J08 stats sum)", r["pairsTotalFromStats"], pairs),
                ("max team size", r["maxTeamSize"], maxn),
                ("teams above 100 (oversize-teams lines)", r["oversizeTeamLines"], over),
                ("editor-only works (EDITOR_ONLY_WORKS)", j01.get("EDITOR_ONLY_WORKS", 0), edonly),
                ("authored works (teams minus zero-author)", (j07.get("TEAMS", 0) - j07.get("TEAMS_ZERO_AUTHOR", 0)), authored),
            ]
            for t in TYPES:
                exact.append((f"RECORD_TYPE_{t}", j01.get(f"RECORD_TYPE_{t}", 0), 27 if t == "mastersthesis" else k))
                exact.append((f"works with recordType {t}", r["worksByRecordType"].get(t, 0), 27 if t == "mastersthesis" else k))
            for label, got, want in exact:
                ok = got == want
                checks.append((f"{n}: count check {label}", ok, f"got {got}, C-DS {want}" + ("" if rejected == 0 else f" (J01 rejected {rejected})")))
    print(json.dumps(rep, indent=1, sort_keys=True))
    allok = True
    for label, ok, detail in checks:
        print(("PASS " if ok else "FAIL ") + label + (": " + detail if detail else ""))
        allok &= ok
    print("k-run report " + ("PASSED" if allok else "FAILED"))
    return 0 if allok else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
