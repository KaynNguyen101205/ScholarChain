"""Work order 5A-HE-1, H5 and H6: read-only comparison and coverage tables.

Usage: python3 -I -B analyze.py <repo root> <label>
Reads the committed candidate-a run and the runs under modules/hadoop/target/5a/<label>; writes nothing.
Every number printed is counted from the files; nothing here reads a key, block or feature as identity.
"""
import glob
import hashlib
import json
import os
import sys

ROOT, LABEL = sys.argv[1], sys.argv[2]
F = os.path.join(ROOT, "modules/hadoop/target/5a", LABEL)
SNAP = "snapshot=2026-10-03__api-pilot-2026-11-02"
COMMITTED_ID = "run-4e000000000000000000000000000d0a"
COMMITTED = os.path.join(
    ROOT, "docs/agent-runs/phase-04/phase-4e/raw/demo/candidate-a/runs", SNAP, "run=" + COMMITTED_ID
)
CONSUMER = [
    ("BlockKeyL0Job", "blocks"), ("BlockKeyL0Job", "coverage"),
    ("BlockKeyL1Job", "blocks"), ("BlockKeyL1Job", "coverage"),
    ("BlockKeyL2Job", "blocks"), ("BlockKeyL2Job", "coverage"),
    ("CandidateCapJob", "candidates"), ("CandidateCapJob", "links"), ("CandidateCapJob", "overflow"),
]


def sha(path):
    with open(path, "rb") as f:
        return hashlib.sha256(f.read()).hexdigest()


def run_dir(name, run_id):
    return os.path.join(F, name, "runs", SNAP, "run=" + run_id)


def parts(run, job, out):
    return sorted(glob.glob(os.path.join(run, job, "output", out, "part-*")))


def lines(paths):
    for p in paths:
        with open(p, encoding="utf-8") as f:
            for line in f:
                yield line.rstrip("\n")


def h5a(name, run_id):
    run = run_dir(name, run_id)
    print("== H5(a) %s (RunId %s) against committed candidate-a (%s)" % (name, run_id, COMMITTED_ID))
    all_raw, all_masked = True, True
    for job, out in CONSUMER:
        a = {os.path.basename(p): p for p in parts(COMMITTED, job, out)}
        b = {os.path.basename(p): p for p in parts(run, job, out)}
        for part in sorted(set(a) | set(b)):
            sa = sha(a[part]) if part in a else "absent"
            sb = sha(b[part]) if part in b else "absent"
            raw = sa == sb
            masked = False
            if part in a and part in b:
                with open(a[part], "rb") as fa, open(b[part], "rb") as fb:
                    masked = fa.read() == fb.read().replace(run_id.encode(), COMMITTED_ID.encode())
            all_raw &= raw
            all_masked &= masked
            print("%s/%s/%s committed=%s rerun=%s raw=%s runIdMasked=%s"
                  % (job, out, part, sa, sb, "EQUAL" if raw else "DIFFER", "EQUAL" if masked else "DIFFER"))
    print("ALL consumer parts raw-equal: %s; runId-masked-equal: %s" % (all_raw, all_masked))


def completion(run, name):
    p = os.path.join(run, name)
    return sha(p) if os.path.exists(p) else "absent"


def outcome(out_file):
    keep = ("run.dir=", "run.id=", "outcome=", "exitCode=", "detail=", "evidence.class=",
            "candidate.published=", "candidate.run.completion=", "source.published=",
            "refusal=", "failure.reason=", "supervisor.exitCode=", "coverage.kept.candidates=")
    with open(out_file, encoding="utf-8") as f:
        return [l.rstrip("\n") for l in f if l.startswith(keep)]


def h5b():
    print("== H5(b) outcomes")
    for name in ("candidate-a-v1", "candidate-a-v1-replay", "source-v2", "identifier-v2", "candidate-v2"):
        print("-- " + name)
        for l in outcome(os.path.join(F, name + ".out.txt")):
            print("   " + l)
    src = glob.glob(os.path.join(F, "source-v2/runs/*/run=*"))[0]
    idn = glob.glob(os.path.join(F, "identifier-v2/runs/*/run=*"))[0]
    print("completion sha256:")
    print("  source-v2 source-run-completion.json %s" % completion(src, "source-run-completion.json"))
    for n in os.listdir(idn):
        if n.endswith("completion.json"):
            print("  identifier-v2 %s %s" % (n, completion(idn, n)))
    for name, rid in (("candidate-a-v1", "run-5a000000000000000000000000000a0a"),
                      ("candidate-a-v1-replay", COMMITTED_ID),
                      ("candidate-v2", "run-5a000000000000000000000000000b0a")):
        r = run_dir(name, rid)
        print("  %s candidate-run-completion.json %s" % (name, completion(r, "candidate-run-completion.json")))
    print("  committed candidate-a candidate-run-completion.json %s"
          % completion(COMMITTED, "candidate-run-completion.json"))
    for name, rid in (("candidate-a-v1", "run-5a000000000000000000000000000a0a"),
                      ("candidate-v2", "run-5a000000000000000000000000000b0a")):
        c = json.load(open(os.path.join(run_dir(name, rid), "candidate-run-completion.json")))
        print("  %s labels (%s, %s); upstream policies %s; blocks %d coverage %d candidates %d links %d overflow %d rejects %d"
              % (name, c["blockingPolicyVersion"], c["featureSetVersion"],
                 {u["role"]: u["policyVersion"] for u in c["upstreams"]},
                 c["blocks"], c["coverage"], c["candidates"], c["links"], c["overflow"], c["rejects"]))


def source_of(block):
    return {sc["sourceType"]: sc["count"] for sc in block["sourceCounts"]}


def h6():
    run = run_dir("candidate-v2", "run-5a000000000000000000000000000b0a")
    print("== H6 real-data coverage, measured inside the blocking-key-v2 run only")
    blocks = []
    for lv in ("BlockKeyL0Job", "BlockKeyL1Job", "BlockKeyL2Job"):
        blocks += [json.loads(l) for l in lines(parts(run, lv, "blocks"))]
    by_id = {b["blockId"]: b for b in blocks}
    fams = sorted({b["family"] for b in blocks})
    print("blocks by family and disposition (all levels):")
    for fam in fams:
        fb = [b for b in blocks if b["family"] == fam]
        disp = {}
        for b in fb:
            disp[b["disposition"]] = disp.get(b["disposition"], 0) + 1
        mixed = [b for b in fb if b["disposition"] == "EXPANDED"
                 and source_of(b).get("DBLP", 0) > 0 and source_of(b).get("OPENALEX", 0) > 0]
        print("  %s: %d blocks %s; EXPANDED with >=1 DBLP and >=1 OPENALEX: %d" % (fam, len(fb), disp, len(mixed)))
    wv = [b for b in blocks if b["family"] == "WV"]
    print("WV block key texts with their source counts and dispositions:")
    for b in sorted(wv, key=lambda b: b["keyText"]):
        print("  %s level=%d %s %s" % (b["keyText"], b["level"], b["disposition"], source_of(b)))
    cov = []
    for lv in ("BlockKeyL0Job", "BlockKeyL1Job", "BlockKeyL2Job"):
        cov += [json.loads(l) for l in lines(parts(run, lv, "coverage"))]
    for fam in ("WV", "RA"):
        out = {}
        for c in cov:
            if c["family"] == fam:
                k = (c["subjectId"].split(":")[0], c["outcome"])
                out[k] = out.get(k, 0) + 1
        print("coverage outcomes of %s by subject prefix: %s" % (fam, dict(sorted(out.items()))))
    cands = [json.loads(l) for l in lines(parts(run, "CandidateCapJob", "candidates"))]
    links = {}
    for l in lines(parts(run, "CandidateCapJob", "links")):
        k = json.loads(l)
        links.setdefault(k["candidateId"], []).append(k["blockId"])
    added = {"WORK": [], "MENTION": []}
    for c in cands:
        ids = c["blockIds"] if c["blockIds"] else links.get(c["candidateId"], [])
        families = {by_id[i]["family"] for i in ids}
        want = "WV" if c["subjectKind"] == "WORK" else "RA"
        if ids and families == {want}:
            added[c["subjectKind"]].append((c["leftId"], c["rightId"]))
    kinds = {}
    for c in cands:
        kinds[c["subjectKind"]] = kinds.get(c["subjectKind"], 0) + 1
    print("published candidates: %d %s; pointer-form %d" % (len(cands), kinds, sum(1 for c in cands if not c["blockIds"])))
    print("added WORK pairs (every citing block WV): %d %s" % (len(added["WORK"]), added["WORK"]))
    print("added MENTION pairs (every citing block RA): %d %s" % (len(added["MENTION"]), added["MENTION"]))
    cite_wv = sum(1 for c in cands if any(by_id[i]["family"] == "WV" for i in (c["blockIds"] or links.get(c["candidateId"], []))))
    cite_ra = sum(1 for c in cands if any(by_id[i]["family"] == "RA" for i in (c["blockIds"] or links.get(c["candidateId"], []))))
    print("candidates citing at least one WV block: %d; at least one RA block: %d" % (cite_wv, cite_ra))
    feat = {}
    for c in cands:
        for f in c["features"]:
            if f["name"].startswith("venue.") or f["name"].startswith("affiliation."):
                k = (c["subjectKind"], f["name"], f["status"])
                feat[k] = feat.get(k, 0) + 1
    print("venue/affiliation feature statuses on published candidates:")
    for k in sorted(feat):
        print("  %s %s %s: %d" % (k[0], k[1], k[2], feat[k]))
    # J05s v2 counters
    oc = json.load(open(os.path.join(run, "run-outcome.json")))
    for j in oc["jobs"]:
        if j["job"] == "SubjectSummaryJob":
            print("J05s counters: %s" % json.dumps(j["counters"]["ScholarChainCandidate"], sort_keys=True))
        if j["job"] == "BlockKeyL0Job":
            n = len(j["counters"]["ScholarChainCandidate"]) + len(j["counters"]["ScholarChainIngest"])
            print("J05-L0 user counters: %d" % n)


def rejects(run):
    p = parts(run, "SourceNormalizeJob", "rejects")
    return [json.loads(l) for l in lines(p)]


def h6_rejects():
    print("== H6 J02 rejects, same input, openalex-slice-v1 (d02) beside openalex-slice-v2 (new)")
    v1 = os.path.join(ROOT, "modules/hadoop/target/4e/demo/source/runs/snapshot=api-pilot-2026-11-02/run=run-4e000000000000000000000000000d02")
    v2 = glob.glob(os.path.join(F, "source-v2/runs/*/run=*"))[0]
    for name, run in (("openalex-slice-v1 d02", v1), ("openalex-slice-v2 new", v2)):
        oc = json.load(open(os.path.join(run, "run-outcome.json")))
        ing = oc["jobs"][0]["counters"]["ScholarChainIngest"]
        oa = oc["jobs"][0]["counters"].get("ScholarChainOpenAlex", {})
        rs = rejects(run)
        by = {}
        for r in rs:
            by[(r.get("reason"), r.get("fieldPath"))] = by.get((r.get("reason"), r.get("fieldPath")), 0) + 1
        print("  %s: INPUT=%s ACCEPTED=%s REJECTED=%s reject lines=%d by (reason, field)=%s"
              % (name, ing.get("INPUT"), ing.get("ACCEPTED"), ing.get("REJECTED", 0), len(rs), by))
        print("    policy-scoped counters: %s" % {k: v for k, v in sorted(oa.items()) if k.startswith(("VENUE", "PUBLISHED_VENUES", "REJECT"))})
    a = {(r.get("offset")): r for r in rejects(v1)}
    b = {(r.get("offset")): r for r in rejects(v2)}
    changed = [(o, a.get(o, {}).get("reason"), b.get(o, {}).get("reason")) for o in sorted(set(a) | set(b), key=str)
               if a.get(o, {}).get("reason") != b.get(o, {}).get("reason") or a.get(o, {}).get("fieldPath") != b.get(o, {}).get("fieldPath")]
    print("  lines whose reject reason or field changed between the labels: %d %s" % (len(changed), changed))


h5a("candidate-a-v1", "run-5a000000000000000000000000000a0a")
h5a("candidate-a-v1-replay", COMMITTED_ID)
h5b()
h6()
h6_rejects()
