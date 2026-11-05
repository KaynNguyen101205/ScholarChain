"""Phase 4H H6 (orchestrator), v2 of compare-enrichment-report.py after final review 4H-H7-REVIEW finding 3: v1 plus the
per-sample partition (report partitionByRun <- expected partition.perRun; a run absent from the report must be all zero
in the expected file) and the per-run evidence classes (report runs[].evidenceClass and its DBLP and source upstream
source, policyVersion and evidenceClass <- expected identifierRuns[run]). v1 is kept unchanged.

Original v1 description: compare LocalEnrichmentReport outputs with the frozen H2 expected file, and with each other.

Usage: python3 -I -B compare-enrichment-report-v2.py <expected.json> <report-r1.json> [<report-r2.json> ...]

Mapping (report -> expected), stated so a reader can judge it against policy dblp-crossref-field-comparison-v1:
  status MEASURED                                     <- expected refused == false, refusalRules == []
  B (int), Q (int)                                    <- B.count, Q.count
  partition[<part>]                                   <- partition.union[<part>]
  J1 {count, denominator, label}                      <- J1ofQ {j1, q, label}, denominatorJ1
  J5 {dois, conflicts, excluded}                      <- J5 {dois, conflicts, excluded}
  fields[f].classCounts                               <- fieldClassCounts[f]
  fields[f].J2/J3/J4                                  <- J2[f]/J3[f]/J4[f]
  fields.title.J3_REPEATED_EXACT/_AFTER_FOLD          <- J3TitleSplit.REPEATED_EXACT/REPEATED_AFTER_FOLD
  totals / totalsWithVenuePresence                    <- totals.F_total / totals.withVenuePresence
  profile / profileWithVenuePresence                  <- profiles.F_total / profiles.withVenuePresence
  works[w]: evidence.groupId, evidence.run, crossrefWorkId, classes (orcidSet as a set), dblp/crossref values,
            and the per-work profile buckets (computed from the profile lists)  <- works[w]
  orcidGroups.groups (run, groupId)                   <- orcidGroupReport (run, groupId)
  orcidConflicts                                      <- orcidConflicts
Lists of workIds are compared as sorted lists. Fields the expected file has but the policy does not require in the
report (doiKeys, P, the Q list, B's list) are not compared here; the in-test spec CrossrefEnrichmentAdversarialSpec
compares the full identifier-run sections. Additional reports are compared with the first on the whole measurement
section after each run's identifier RunIds are masked (determinism). Prints every problem; exits 0 only if none.
"""
import json
import re
import sys

FIELDS = ("year", "title", "venue", "recordType", "authorCount", "orcidSet")
PARTS = ("J5_EXCLUDED", "NOT_QUERIED", "QUERIED_NO_CROSSREF_GROUP", "J1")
BUCKETS = ("CONFLICTING", "NEW", "REPEATED", "NONE")
problems = []


def chk(label, got, want):
    if got != want:
        problems.append(f"{label}: report={json.dumps(got)[:300]} expected={json.dumps(want)[:300]}")


def ids(x):
    return {"count": x["count"], "workIds": sorted(x["workIds"])}


def load(p):
    with open(p, encoding="utf-8") as f:
        return json.load(f)


def compare_expected(rep, exp):
    chk("status", rep["status"], "MEASURED")
    chk("expected.refused", exp["refused"], False)
    chk("expected.refusalRules", exp["refusalRules"], [])
    m = rep["measurement"]
    chk("policy.label", rep["policy"]["label"], exp["policyLabel"])
    chk("policy.sha256", rep["policy"]["sha256"], exp["policySha256"])
    chk("B", m["B"], exp["B"]["count"])
    chk("Q", m["Q"], exp["Q"]["count"])
    for p in PARTS:
        chk(f"partition.{p}", ids(m["partition"][p]), ids(exp["partition"]["union"][p]))
    chk("J1.count", m["J1"]["count"], exp["J1ofQ"]["j1"])
    chk("J1.denominator", m["J1"]["denominator"], exp["J1ofQ"]["q"])
    chk("J1.denominatorJ1", m["J1"]["count"], exp["denominatorJ1"])
    chk("J1.label", m["J1"]["label"], exp["J1ofQ"]["label"])
    chk("J5.dois", m["J5"]["dois"], exp["J5"]["dois"])
    chk("J5.conflicts", m["J5"]["conflicts"], exp["J5"]["conflicts"])
    chk("J5.excluded", ids(m["J5"]["excluded"]), ids(exp["J5"]["excluded"]))
    for f in FIELDS:
        chk(f"fields.{f}.classCounts", m["fields"][f]["classCounts"], exp["fieldClassCounts"][f])
        for j in ("J2", "J3", "J4"):
            chk(f"fields.{f}.{j}", ids(m["fields"][f][j]), ids(exp[j][f]))
    for s in ("REPEATED_EXACT", "REPEATED_AFTER_FOLD"):
        chk(f"title.J3_{s}", ids(m["fields"]["title"]["J3_" + s]), ids(exp["J3TitleSplit"][s]))
    for rk, ek in (("totals", "F_total"), ("totalsWithVenuePresence", "withVenuePresence")):
        chk(f"{rk}.fields", m[rk]["fields"], exp["totals"][ek]["fields"])
        for j in ("J2", "J3", "J4"):
            chk(f"{rk}.{j}", ids(m[rk][j]), ids(exp["totals"][ek][j]))
    bucket_of = {}
    for rk, ek in (("profile", "F_total"), ("profileWithVenuePresence", "withVenuePresence")):
        for b in BUCKETS:
            chk(f"{rk}.{b}", ids(m[rk][b]), ids(exp["profiles"][ek][b]))
            for w in m[rk][b]["workIds"]:
                bucket_of.setdefault(w, {})[ek] = b
        s = sum(m[rk][b]["count"] for b in BUCKETS)
        chk(f"{rk} sums to J1", s, m["J1"]["count"])
    rw = {w["workId"]: w for w in m["works"]}
    ew = {w["workId"]: w for w in exp["works"]}
    chk("works.ids", sorted(rw), sorted(ew))
    for wid in sorted(set(rw) & set(ew)):
        r, e = rw[wid], ew[wid]
        chk(f"works[{wid}].run", r["evidence"]["run"], e["run"])
        chk(f"works[{wid}].groupId", r["evidence"]["groupId"], e["evidence"]["groupId"])
        chk(f"works[{wid}].crossrefWorkId", r["evidence"]["crossrefWorkId"], e["crossrefWorkId"])
        chk(f"works[{wid}].policy", r["evidence"]["policy"], e["evidence"]["policy"])
        rc = dict(r["classes"]); rc["orcidSet"] = sorted(rc["orcidSet"])
        ec = dict(e["classes"]); ec["orcidSet"] = sorted(ec["orcidSet"])
        chk(f"works[{wid}].classes", rc, ec)
        for k in ("year", "recordType", "authorCount", "venuePresent", "titleKeySha256", "orcidSha256"):
            for side in ("dblp", "crossref"):
                gv, wv = r[side][k], e["values"][k][side]
                if k == "orcidSha256":
                    gv, wv = sorted(gv), sorted(wv)
                chk(f"works[{wid}].{side}.{k}", gv, wv)
        chk(f"works[{wid}].profile", bucket_of.get(wid), e["profile"])
    chk("orcidGroups", sorted((g["run"], g["groupId"]) for g in m["orcidGroups"]["groups"]),
        sorted((g["run"], g["groupId"]) for g in exp["orcidGroupReport"]))
    chk("orcidConflicts", m["orcidConflicts"], exp["orcidConflicts"])
    for run, parts in exp["partition"]["perRun"].items():
        got = m["partitionByRun"].get(run)
        for p in PARTS:
            want = ids(parts[p])
            have = ids(got[p]) if got is not None else {"count": 0, "workIds": []}
            chk(f"partitionByRun.{run}.{p}", have, want)


def compare_runs(rep, full_exp):
    runs = {r["name"]: r for r in rep["runs"]}
    chk("runs.names", sorted(runs), sorted(full_exp["identifierRuns"]))
    for name, e in full_exp["identifierRuns"].items():
        r = runs.get(name)
        if r is None:
            continue
        chk(f"runs.{name}.snapshot", r["snapshot"], e["snapshot"])
        chk(f"runs.{name}.evidenceClass", r["evidenceClass"], e["evidenceClass"])
        for u, key in (("DBLP", "dblpUpstream"), ("CROSSREF", "sourceUpstream")):
            eu = [x for x in e["upstreams"] if x["source"] == u][0]
            for k in ("source", "snapshot", "policyVersion", "evidenceClass"):
                chk(f"runs.{name}.{key}.{k}", r[key][k], eu[k])


def masked(rep):
    text = json.dumps(rep["measurement"], sort_keys=True)
    return re.sub(r"run-[0-9a-f]{32}", "<RUN>", text)


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2
    full = load(argv[0])
    exp = full["measurement"]
    reps = [load(p) for p in argv[1:]]
    compare_expected(reps[0], exp)
    for r in reps:
        compare_runs(r, full)
    for i, r in enumerate(reps[1:], 2):
        if masked(r) != masked(reps[0]):
            problems.append(f"report {i} measurement differs from report 1 after RunId masking")
    for p in problems:
        print("  " + p)
    print(f"reports={len(reps)} problems={len(problems)}")
    return 0 if not problems else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
