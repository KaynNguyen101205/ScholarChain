#!/usr/bin/env python3
"""Independent checker of the 4K ORCID coverage report (test-engineer, work order 4K-J34-TE-2; human
order phase-4k/20 item 2; policy orcid-doi-listing-join-v1 at f782546d, sections 2, 3, 7 to 9).

    python3 -I -B tests/adversarial/hadoop/tools/check_orcid_coverage.py \\
        --coverage <coverage.json> --run IR-S1-CR-O=<dir> --run IR-S2-CR-O=<dir> --run IR-S2-OA-O=<dir>
    python3 -I -B tests/adversarial/hadoop/tools/check_orcid_coverage.py --self-test

Never import this file. Standard library only, plus two READ-ONLY in-process reuses the policy names
as the source of the anchor set A, the cohort order and the pair set P (policy section 2): the
tracked cohort selector and count_orcid_anchor_pairs.py, both pinned by SHA-256. No sbt, no Hadoop,
no network; nothing under datasets/cache/ is read; no directory is listed or walked: every run file
is read by the exact path its job completion lists, after its SHA-256 is checked.

What it does, in order (a second implementation from the policy text, not from the producer):
  1. PRIVACY first, fail closed (exit 3): the coverage text must hold no iD-shaped string, no
     DOI-shaped string, no `crossref:` ID, no bare 16-character iD, and none of the cohort iDs, the
     anchor DOIs, the holder, or any listing member or Crossref record value of the runs.
  2. Binds every run: its identifier completion and outcome hash to the report's runs[] entry, and
     the ORCID J02 run's outcome hash to orcidRun.
  3. Recomputes F-1 to F-26, the section 7 categories and the section 9.3 identities from the
     evidence: the tools (A, cohort, P), the tracked manifest entry, the sidecar, the J02 and J03/J04
     counters in the run outcomes, the orcid-doi-listings records of k(d), and the works of the
     upstream runs of c(d, s) for the years. Compares each with the report (exit 1 on any difference).
  4. Reconciles 29 / 12 / 2 / 1 / 1 / 10, and compares the rows with the frozen Layer A.

Output: counts, MATCH lines and rule names only. Exit codes: 0 ok; 1 a mismatch; 2 usage or an
input pin; 3 a privacy hit.
"""
import hashlib
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "..", ".."))

POLICY_REL = "modules/entity-resolution/policy/orcid-doi-listing-join-v1.md"
POLICY_SHA = "sha256:f782546df2b9c8c5ae9bd0cccfa2c9cd14791dfed40fd4d576e537f1c84b2045"
LAYER_A_REL = "tests/adversarial/hadoop/src/test/resources/expected/orcid-identifier.expected.json"
LAYER_A_SHA = "0df4af0d4412ceddef390fb491833a02d2aa761403de96d4bb69a4697c1c015c"
SIDECAR_REL = "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.projection.sidecar.json"
SIDECAR_SHA = "eea61650ef65df8d3c5d3e57a5dae8ea86578784735051ae9eaad561816fc1d6"
CLAIMS_REL = "tests/contracts/src/test/resources/contracts/orcid-work-claims.expected.json"
CLAIMS_SHA = "17b02253b737b015fcb07137edb996d8b0410db22317f47338afc5c187b26847"
SCRIPTS = "datasets/scripts"
TOOL_PINS = {
    "select_orcid_works_cohort.py": "b32639c8bca2f801da3a8daf08d83eea106657b5223270fcc97801c84df2035b",
    "select_orcid_anchor_cohort.py": "963bede05da8b53a57cbede45d33ef41ad04655b12d160ad724a4cef4606feed",
    "count_orcid_anchor_pairs.py": "8dd5bac95e68cf4b323662989e7c0bfa4617fdaf6d8f6fb524a83ccec67d28c7",
    "finalize_orcid_works_pilot.py": "340bdc421f8f904b467fb26c204e164d07fcba8e42ef9c723fdce39c00bfda87",
}
MANIFEST_REL = "datasets/dataset-manifest.yaml"
BATCH_ID = "orcid-works-anchor-2026-11-06-b1"
RUNS = ["IR-S1-CR-O", "IR-S2-CR-O", "IR-S2-OA-O"]
SOURCES = ["CROSSREF", "DBLP", "OPENALEX"]
J03, J04, J02 = "ExactIdentifierIndexJob", "ExactIdentifierJoinJob", "SourceNormalizeJob"
DBLP_JOB = "DblpExtractJob"
NOT_RETRIEVED = "PAIR_NOT_RETRIEVED"
STATES = ["PAIR_RETRIEVED_NOT_TRACKED", "PAIR_OBSERVED_NOT_PUBLISHED", "PAIR_LISTED_AS_OWN_DOI",
          "PAIR_LISTING_UNDETERMINED", "PAIR_NOT_LISTED_AS_OWN"]

EXIT_OK, EXIT_MISMATCH, EXIT_USAGE, EXIT_PRIVACY = 0, 1, 2, 3


class Stop(Exception):
    def __init__(self, code, rule):
        super().__init__(rule)
        self.code, self.rule = code, rule


def stop(code, rule):
    raise Stop(code, rule)


def sha_hex(b):
    return hashlib.sha256(b).hexdigest()


def read_bytes(path):
    with open(path, "rb") as f:
        return f.read()


def pinned(rel, want_hex):
    b = read_bytes(os.path.join(ROOT, rel))
    if sha_hex(b) != want_hex:
        stop(EXIT_USAGE, "PIN " + rel)
    return b


def jload(b):
    return json.loads(b.decode("utf-8"))


# ------------------------------------------------------------------------------- classification
# Policy 8.3 (table order, first match wins) and 9.1 (first match wins), from the policy text.
def year_class(bound, y_l, subject_years):
    if not bound:
        return "SOURCE_NOT_IN_RUN"
    if len(subject_years) == 0:
        return "NOT_JOINED"
    if len(subject_years) >= 2:
        return "AMBIGUOUS_KEY"
    y_w = subject_years[0]
    if y_l is not None and y_w is not None:
        return "REPEATED" if y_l == y_w else "DIFFERS"
    if y_l is not None:
        return "ORCID_ONLY"
    if y_w is not None:
        return "OTHER_ONLY"
    return "BOTH_ABSENT"


def newly_supplied(y_l, per_source):
    """per_source: {s: (bound, [years of W_s(d)])} over the counting runs."""
    if y_l is None:
        return False
    joined = [ys for (b, ys) in per_source.values() if b and len(ys) > 0]
    return len(joined) > 0 and all(y is None for ys in joined for y in ys)


def internal_differs(listings):
    """Per key: holders with two listings carrying different present years (policy 8.3)."""
    by_holder = {}
    for h, y in listings:
        if y is not None:
            by_holder.setdefault(h, set()).add(y)
    return sum(1 for ys in by_holder.values() if len(ys) >= 2)


def pair_state(outcome, cap_excluded, not_published, own_dois, undetermined, d):
    if outcome != "OK_RECORDED":
        return NOT_RETRIEVED
    if cap_excluded:
        return "PAIR_RETRIEVED_NOT_TRACKED"
    if not_published:
        return "PAIR_OBSERVED_NOT_PUBLISHED"
    if d in own_dois:
        return "PAIR_LISTED_AS_OWN_DOI"
    if undetermined:
        return "PAIR_LISTING_UNDETERMINED"
    return "PAIR_NOT_LISTED_AS_OWN"


def c_o_qualifier(kept, non_anchor):
    if kept == 0 and non_anchor == 0:
        return "EMPTY_WORKS_LIST"
    if kept == 0:
        return "NO_ANCHOR_GROUP"
    return "ANCHOR_GROUP_NOT_OWN"


def c_j(tracked_holders, stats_records):
    """Policy 7 C-J: tracked recorded iDs whose J02 record was refused (no `stats` record line) or
    is in a bundle conflict (its `stats` record line has `conflict` true)."""
    by_key = {}
    for r in stats_records:
        if r.get("kind") == "record":
            key = r.get("key") or ""
            by_key[key[2:] if key.startswith("O|") else key] = bool(r.get("conflict"))
    return sum(1 for h in set(tracked_holders) if h not in by_key or by_key[h])


def j5(d, world):
    """dblp-crossref-field-comparison-v1 section 4.2, conditions (a) to (e), for the value d over the
    two Crossref runs. `world`: {"runs": {run: {"groups": [(value, DS set, CS set, oversize)],
    "conflicts": [(values set, subjectIds set, sourceType, oversize)], "dblpKeys": {work: DK set}}},
    "s1": run name, "s2": run name}. Returns (status, reason, a, b, c, d, e)."""
    runs = world["runs"]
    if any(g[3] for r in runs.values() for g in r["groups"]) or \
            any(c[3] for r in runs.values() for c in r["conflicts"]):
        return ("NOT_EVALUATED", "an oversize doi group or conflict lists no member", 0, 0, 0, 0, 0)
    b_set = {w for r in runs.values() for w in r["dblpKeys"]}
    a = sum(1 for r in runs.values() for (v, ds, cs, _o) in r["groups"] if v == d and len(ds) >= 2)
    b = sum(1 for r in runs.values() for (v, ds, cs, _o) in r["groups"] if v == d and len(cs) >= 2)
    c = 0
    for r in runs.values():
        bearing = {v for (v, ds, cs, _o) in r["groups"] if cs}
        for w, dk in r["dblpKeys"].items():
            if len(dk) >= 2 and d in dk and dk & bearing:
                c += 1
    s1g = runs[world["s1"]]["groups"]
    s2g = runs[world["s2"]]["groups"]
    cr_subjects = {x for (_v, _ds, cs, _o) in s1g + s2g for x in cs}
    dd = 0
    for x in sorted(cr_subjects):
        g1 = [v for (v, ds, cs, _o) in s2g if x in cs and ds]
        g2 = [v for (v, ds, cs, _o) in s1g if x in cs and ds]
        if g1 and g2 and (d in g1 or d in g2):
            dd += 1
    e = 0
    for r in runs.values():
        for (values, subjects, source_type, _o) in r["conflicts"]:
            if d in values and (source_type == "CROSSREF" and subjects or subjects & b_set):
                e += 1
    return ("EVALUATED", None, a, b, c, dd, e)


EVIDENCE_TOOL = re.compile(r"^tool (datasets/scripts/[A-Za-z0-9_./-]+) sha256:([0-9a-f]{64})$")
EVIDENCE_TRACKED = re.compile(r"^file ((?:datasets|docs|tests|modules)/[A-Za-z0-9_./=-]+) sha256:([0-9a-f]{64})( §[0-9]+)?$")
EVIDENCE_RUNFILE = re.compile(
    r"^file (IR-[A-Z0-9-]+) (?:([A-Z_]+)/)?([A-Za-z]+Job)/([a-z-]+)/(part-[a-z]-[0-9]{5}) "
    r"sha256:([0-9a-f]{64}) \(job completion sha256:([0-9a-f]{64})\)$")
EVIDENCE_COUNTER = re.compile(
    r"^counter (IR-[A-Z0-9-]+|ORCID-J02) ([A-Za-z]+Job) (ScholarChain[A-Za-z]+) ([A-Z0-9_]+) "
    r"\(run-outcome\.json sha256:([0-9a-f]{64})\)$")
EVIDENCE_MANIFEST = re.compile(
    r"^manifest datasets/dataset-manifest\.yaml api_capture_batches\[id=" + re.escape(BATCH_ID) +
    r"\]\.execution\.[a-z_.]+ \(sha256:([0-9a-f]{64})\)$")


def evidence_kind(e):
    for name, rx in (("tool", EVIDENCE_TOOL), ("tracked", EVIDENCE_TRACKED), ("runfile", EVIDENCE_RUNFILE),
                     ("counter", EVIDENCE_COUNTER), ("manifest", EVIDENCE_MANIFEST)):
        m = rx.match(e)
        if m:
            return name, m
    return None, None


def self_test():
    """SYNTHETIC (spec cases; not data): every policy S-4 state and class the real data cannot
    reach, through the checker's own classifiers. Values are synthetic placeholders, not iDs."""
    cases = []

    def case(name, ok):
        cases.append((name, bool(ok)))

    case("PAIR_RETRIEVED_NOT_TRACKED",
         pair_state("OK_RECORDED", True, True, {"d"}, True, "d") == "PAIR_RETRIEVED_NOT_TRACKED")
    case("PAIR_OBSERVED_NOT_PUBLISHED",
         pair_state("OK_RECORDED", False, True, {"d"}, True, "d") == "PAIR_OBSERVED_NOT_PUBLISHED")
    case("PAIR_LISTING_UNDETERMINED",
         pair_state("OK_RECORDED", False, False, set(), True, "d") == "PAIR_LISTING_UNDETERMINED")
    case("PAIR_NOT_LISTED_AS_OWN",
         pair_state("OK_RECORDED", False, False, {"other"}, False, "d") == "PAIR_NOT_LISTED_AS_OWN"
         and c_o_qualifier(0, 0) == "EMPTY_WORKS_LIST" and c_o_qualifier(0, 3) == "NO_ANCHOR_GROUP"
         and c_o_qualifier(1, 0) == "ANCHOR_GROUP_NOT_OWN")
    case("PAIR_NOT_RETRIEVED", pair_state("BODY_OVER_CAP", True, True, {"d"}, True, "d") == NOT_RETRIEVED)
    case("PAIR_LISTED_AS_OWN_DOI",
         pair_state("OK_RECORDED", False, False, {"d"}, True, "d") == "PAIR_LISTED_AS_OWN_DOI")
    case("SOURCE_NOT_IN_RUN", year_class(False, 2020, [2020]) == "SOURCE_NOT_IN_RUN")
    case("NOT_JOINED", year_class(True, 2020, []) == "NOT_JOINED")
    case("AMBIGUOUS_KEY", year_class(True, 2020, [2020, 2021]) == "AMBIGUOUS_KEY")
    case("REPEATED", year_class(True, 2020, [2020]) == "REPEATED")
    case("DIFFERS", year_class(True, 2020, [2019]) == "DIFFERS")
    case("ORCID_ONLY", year_class(True, 2020, [None]) == "ORCID_ONLY")
    case("OTHER_ONLY", year_class(True, None, [2019]) == "OTHER_ONLY")
    case("BOTH_ABSENT", year_class(True, None, [None]) == "BOTH_ABSENT")
    case("NEWLY_SUPPLIED",
         newly_supplied(2020, {"DBLP": (True, [None]), "CROSSREF": (True, []), "OPENALEX": (False, [])})
         and not newly_supplied(2020, {"DBLP": (True, [2019])})
         and not newly_supplied(2020, {"DBLP": (True, []), "OPENALEX": (False, [])})
         and not newly_supplied(None, {"DBLP": (True, [None])}))
    case("ORCID_INTERNAL_DIFFERS",
         internal_differs([("h1", 2020), ("h1", 2021), ("h2", 2020), ("h2", 2020), ("h3", None)]) == 1)
    # The identities of 9.3 on a SYNTHETIC partition with every state non-empty.
    st = {NOT_RETRIEVED: 3, "PAIR_RETRIEVED_NOT_TRACKED": 1, "PAIR_OBSERVED_NOT_PUBLISHED": 1,
          "PAIR_LISTED_AS_OWN_DOI": 2, "PAIR_LISTING_UNDETERMINED": 1, "PAIR_NOT_LISTED_AS_OWN": 1}
    case("IDENTITY_PARTITION", sum(st.values()) == 9 and st[NOT_RETRIEVED] + st[STATES[0]] == 4)
    case("C-J",
         c_j(["h1", "h2", "h3"], [{"kind": "record", "key": "O|h1", "conflict": False},
                                  {"kind": "record", "key": "O|h2", "conflict": True}]) == 2
         and c_j(["h1"], [{"kind": "record", "key": "h1", "conflict": False}]) == 0)
    # J5 on a SYNTHETIC world: run S1 and S2; values v1..v5, subjects are placeholders.
    world = {"s1": "S1", "s2": "S2", "runs": {
        "S1": {"groups": [("v1", {"dA", "dB"}, {"cA"}, False),            # (a) on v1
                          ("v2", {"dC"}, {"cB", "cC"}, False),            # (b) on v2
                          ("v3", {"dD"}, {"cX"}, False)],                 # (d) g2 on v3
               "conflicts": [({"v5"}, {"dE"}, "DBLP", False)],            # (e) on v5, dE in B
               "dblpKeys": {"dD": {"v3"}, "dE": {"v5"}, "dF": {"v4", "v2"}}},  # (c) dF: v2 bearing
        "S2": {"groups": [("v6", {"dG"}, {"cX"}, False)],                 # (d) g1 on v6
               "conflicts": [], "dblpKeys": {"dG": {"v6"}}}}}
    case("J5_A", j5("v1", world)[2] == 1 and j5("v1", world)[3:] == (0, 0, 0, 0))
    case("J5_B", j5("v2", world)[3] == 1)
    case("J5_C", j5("v4", world)[4] == 1 and j5("v2", world)[4] == 1)
    case("J5_D", j5("v3", world)[5] == 1 and j5("v6", world)[5] == 1 and j5("v1", world)[5] == 0)
    case("J5_E", j5("v5", world)[6] == 1)
    case("J5_NONE", j5("v9", world)[2:] == (0, 0, 0, 0, 0) and j5("v9", world)[0] == "EVALUATED")
    over = {"s1": "S1", "s2": "S2", "runs": {"S1": {"groups": [("v1", set(), set(), True)],
                                                   "conflicts": [], "dblpKeys": {}},
                                            "S2": {"groups": [], "conflicts": [], "dblpKeys": {}}}}
    case("J5_NOT_EVALUATED", j5("v1", over)[0] == "NOT_EVALUATED")
    h64 = "0" * 64
    good = ["tool datasets/scripts/x.py sha256:" + h64,
            "file datasets/samples/x.json sha256:" + h64,
            "file docs/agent-runs/x.md sha256:" + h64 + " §4",
            "file IR-S1-CR-O ExactIdentifierJoinJob/orcid-doi-listings/part-r-00000 sha256:" + h64 +
            " (job completion sha256:" + h64 + ")",
            "file IR-S1-CR-O DBLP_EXTRACT/DblpExtractJob/works/part-r-00001 sha256:" + h64 +
            " (job completion sha256:" + h64 + ")",
            "counter ORCID-J02 SourceNormalizeJob ScholarChainIngest INPUT (run-outcome.json sha256:" + h64 + ")",
            "manifest datasets/dataset-manifest.yaml api_capture_batches[id=" + BATCH_ID +
            "].execution.records (sha256:" + h64 + ")"]
    bad = ["§8.3 over the counting runs", "record docs/x.md §4", "works of IR-S1-CR-O's upstreams",
           "file /abs/path sha256:" + h64, "counter IR-S1-CR-O J ScholarChainX N (run-outcome.json)"]
    case("EVIDENCE_FORMS", all(evidence_kind(e)[0] for e in good) and not any(evidence_kind(e)[0] for e in bad))
    failed = [n for n, ok in cases if not ok]
    for n, ok in cases:
        print("SELFTEST CASE " + n + (" OK" if ok else " FAILED"))
    print("SELFTEST SYNTHETIC cases=%d failed=%d" % (len(cases), len(failed)))
    return EXIT_OK if not failed else EXIT_MISMATCH


# ------------------------------------------------------------------------------------- inputs
def tools():
    for name, h in TOOL_PINS.items():
        pinned(SCRIPTS + "/" + name, h)
    sys.path.insert(0, os.path.join(ROOT, SCRIPTS))
    import count_orcid_anchor_pairs as cnt  # noqa: E402 (pinned, read-only; policy section 2)
    from pathlib import Path
    sel = cnt.cohort_rules.recompute_and_verify(Path(ROOT))
    texts, _ = cnt.base.load_inputs(Path(ROOT))
    pairs = cnt.pair_set(cnt.all_assertions(texts), list(sel.members), sel.anchors)
    exp = cnt.cohort_rules.EXPECTED
    return {"members": list(sel.members), "anchors": sorted(sel.anchors), "pairs": pairs,
            "trackedIds": set(sel.tracked_sample_ids), "anchorWorks": exp["anchor_works"],
            "acceptedWorks": exp["accepted_works"], "eligible": exp["eligible"]}


FLOW = re.compile(r"^\s*([A-Za-z_][A-Za-z0-9_]*):\s*(.*)$")


def scalar(v):
    v = v.strip()
    if re.fullmatch(r"[0-9]+", v):
        return int(v)
    if v.startswith("[") and v.endswith("]"):
        return [scalar(x) for x in v[1:-1].split(",") if x.strip()]
    return v


def flow_map(t):
    t = t.strip()
    if not (t.startswith("{") and t.endswith("}")):
        stop(EXIT_USAGE, "MANIFEST flow")
    out = {}
    for part in t[1:-1].split(","):
        m = FLOW.match(part)
        if not m:
            stop(EXIT_USAGE, "MANIFEST item")
        out[m.group(1)] = scalar(m.group(2))
    return out


def manifest():
    lines = read_bytes(os.path.join(ROOT, MANIFEST_REL)).decode("utf-8").split("\n")
    starts = [i for i, l in enumerate(lines) if l == "  - id: " + BATCH_ID]
    if len(starts) != 1:
        stop(EXIT_USAGE, "MANIFEST entry")
    entry = []
    for l in lines[starts[0] + 1:]:
        if l.startswith("  - ") or (l and not l.startswith("    ") and not l.lstrip().startswith("#")):
            break
        entry.append(l)

    def one(prefix):
        hits = [l for l in entry if l.startswith(prefix)]
        if len(hits) != 1:
            stop(EXIT_USAGE, "MANIFEST " + prefix.strip())
        return hits[0].split(":", 1)[1]

    return {"okRecorded": scalar(one("        ok_recorded:")),
            "stopped": flow_map(one("        stopped:")),
            "skipped": flow_map(one("        skipped:")),
            "accounting": flow_map(one("      accounting:"))}


def counters(outcome, job):
    out = {}
    for j in outcome.get("jobs", []):
        if j.get("job") == job:
            for group, names in j.get("counters", {}).items():
                if group.startswith("ScholarChain"):
                    for n, v in names.items():
                        out[n] = out.get(n, 0) + v
    return out


def listed_lines(run_dir, job, output):
    """Lines of `output`, read by the exact paths the job completion lists, hash-checked."""
    base = os.path.join(run_dir, job, "output")
    jc = jload(read_bytes(os.path.join(base, "job-completion.json")))
    lines = []
    for f in sorted(jc["files"], key=lambda f: f["path"]):
        if not f["path"].startswith(output + "/"):
            continue
        b = read_bytes(os.path.join(base, f["path"]))
        if "sha256:" + sha_hex(b) != f["sha256"]:
            stop(EXIT_MISMATCH, "EVIDENCE a listed file differs from its job completion")
        lines += [l for l in b.decode("utf-8").split("\n") if l]
    return lines


class Run:
    def __init__(self, name, run_dir):
        self.name, self.dir = name, run_dir
        self.completion_bytes = read_bytes(os.path.join(run_dir, "identifier-run-completion.json"))
        self.outcome_bytes = read_bytes(os.path.join(run_dir, "run-outcome.json"))
        self.completion = jload(self.completion_bytes)
        self.outcome = jload(self.outcome_bytes)
        self.ups = {u["role"]: u for u in self.completion["upstreams"]}
        self.j03 = counters(self.outcome, J03)
        self.j04 = counters(self.outcome, J04)
        self.listings = [json.loads(l) for l in listed_lines(run_dir, J04, "orcid-doi-listings")]
        self.bound = {u["source"] for u in self.completion["upstreams"]}
        self._years = {}

    def years(self, source):
        """workId -> year of the bound upstream of `source` (works lines; year only)."""
        if source not in self._years:
            u = [x for x in self.completion["upstreams"] if x["source"] == source][0]
            job = DBLP_JOB if source == "DBLP" else J02
            ys = {}
            for l in listed_lines(u["runDir"], job, "works"):
                w = json.loads(l)
                ys[w["workId"]] = w.get("year")
            self._years[source] = ys
        return self._years[source]


# -------------------------------------------------------------------------------------- privacy
ID_SHAPE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9Xx]")
BARE_ID = re.compile(r"(?<![0-9A-Za-z])[0-9]{15}[0-9Xx](?![0-9A-Za-z])")
DOI_SHAPE = re.compile(r"10\.[0-9]{3,9}/")


def privacy(text, forbidden):
    if ID_SHAPE.search(text) or BARE_ID.search(text) or DOI_SHAPE.search(text) or "crossref:" in text:
        stop(EXIT_PRIVACY, "PRIVACY a forbidden shape")
    low = text.lower()
    for v in forbidden:
        if v and v.lower() in low:
            stop(EXIT_PRIVACY, "PRIVACY a forbidden value")


# ----------------------------------------------------------------------------------------- check
def check(coverage_path, run_dirs):
    cov_text = read_bytes(coverage_path).decode("utf-8")
    t = tools()
    sidecar = jload(pinned(SIDECAR_REL, SIDECAR_SHA))
    claim = jload(pinned(CLAIMS_REL, CLAIMS_SHA))["claims"][0]["fields"]
    runs = {n: Run(n, run_dirs[n]) for n in RUNS}
    forbidden = set(t["members"]) | set(t["anchors"]) | t["trackedIds"] | {claim["orcid"], claim["doi"]}
    for r in runs.values():
        for l in r.listings:
            forbidden.add(l["normalizedValue"])
            for m in l["listings"]:
                forbidden.add(m["orcid"])
            for o in l["observations"]:
                if o["sourceType"] in ("CROSSREF", "ORCID"):
                    forbidden.add(o["recordId"])
                    forbidden.add(o["subjectId"])
    privacy(cov_text, forbidden)  # 1. first, fail closed
    cov = json.loads(cov_text)
    diffs = []

    def eq(label, got, want):
        if got != want:
            diffs.append(label)

    eq("status", cov["status"], "MEASURED")
    eq("policy", cov["policy"]["sha256"], POLICY_SHA)
    if "sha256:" + sha_hex(read_bytes(os.path.join(ROOT, POLICY_REL))) != POLICY_SHA:
        stop(EXIT_USAGE, "PIN policy")

    # 2. bind the runs
    by_name = {r["run"]: r for r in cov["runs"]}
    for n, r in runs.items():
        e = by_name.get(n, {})
        eq(n + " runId", e.get("runId"), r.outcome["runId"])
        eq(n + " completion", e.get("completionSha256"), "sha256:" + sha_hex(r.completion_bytes))
        eq(n + " outcome", e.get("outcomeSha256"), "sha256:" + sha_hex(r.outcome_bytes))
        eq(n + " evidence", e.get("evidenceClass"), r.outcome["evidenceClass"])
        eq(n + " REAL", r.outcome["evidenceClass"], "REAL_SAMPLE_DERIVED")
    orcid_dirs = {r.ups["ORCID_CLAIMS"]["runDir"] for r in runs.values()}
    eq("one ORCID upstream", len(orcid_dirs), 1)
    orcid_dir = sorted(orcid_dirs)[0]
    j02_bytes = read_bytes(os.path.join(orcid_dir, "run-outcome.json"))
    j02 = counters(jload(j02_bytes), J02)
    eq("orcidRun outcome", cov["orcidRun"]["outcomeSha256"], "sha256:" + sha_hex(j02_bytes))

    # 3. recompute
    m = manifest()
    acc = m["accounting"]
    members, anchors, pairs = t["members"], set(t["anchors"]), t["pairs"]
    s1_anchor = set()
    dblp_s1 = runs["IR-S1-CR-O"].ups["DBLP_EXTRACT"]["runDir"]
    for l in listed_lines(dblp_s1, DBLP_JOB, "works"):
        w = json.loads(l)
        if w.get("doi") in anchors:
            s1_anchor.add(w["doi"])

    def k(d):
        return "IR-S1-CR-O" if d in s1_anchor else "IR-S2-CR-O"

    def c(d, s):
        if d in s1_anchor:
            return "IR-S1-CR-O"
        return "IR-S2-OA-O" if s == "OPENALEX" else "IR-S2-CR-O"

    def listing_of(run, d):
        hits = [l for l in runs[run].listings if l["normalizedValue"] == d]
        return hits[0] if hits else None

    keys = sorted({l["normalizedValue"] for r in runs.values() for l in r.listings})
    in_k = [listing_of(k(d), d) for d in keys if listing_of(k(d), d) is not None]
    f13 = {}
    per_run_status = []
    for n in RUNS:
        j = runs[n].j03
        s = {"ONE": j.get("ORCID_CLAIMS_INDEXED", 0),
             "C-N": j.get("ORCID_CLAIMS_DOI_NONE", 0),
             "N-R": j.get("ORCID_CLAIMS_DOI_NONE_NON_SELF", 0),
             "C-M": j.get("ORCID_CLAIMS_DOI_MALFORMED", 0),
             "C-C": j.get("ORCID_CLAIMS_DOI_CONFLICT", 0),
             "C-R": j.get("ORCID_CLAIMS_REDACTED_DOI", 0)}
        s["N-0"] = s["C-N"] - s["N-R"]
        per_run_status.append((json.dumps(s, sort_keys=True), j.get("INPUT_ORCID_CLAIMS", 0)))
        f13 = s
    eq("F-12..F-14 equal across runs", len(set(per_run_status)), 1)
    published = j02.get("PUBLISHED_CLAIMS", 0)
    f14 = f13["ONE"]

    # pairs and states (9.1)
    skipped = list(range(m["skipped"]["first"], m["skipped"]["last"] + 1))
    outcome_of = {o: "OK_RECORDED" for o in m["okRecorded"]}
    outcome_of[m["stopped"]["record"]] = m["stopped"]["outcome"]
    for o in skipped:
        outcome_of[o] = m["skipped"]["reason"]
    side = {r["recordOrdinal"]: r for r in sidecar["records"]}
    for o, r in side.items():
        eq("R-3 holder of record %d" % o, r["holder"] == members[o - 1], True)
    own = {}
    for l in in_k:
        for mm in l["listings"]:
            own.setdefault(mm["orcid"], set()).add(l["normalizedValue"])
    undetermined = f13["C-M"] + f13["C-C"] > 0
    not_published = j02.get("REJECTED", 0) + j02.get("CONFLICT_BUNDLES", 0) > 0
    states = {s: 0 for s in [NOT_RETRIEVED] + STATES}
    by_outcome = {}
    qualifiers = {}
    for o in range(1, acc["n"] + 1):
        h = members[o - 1]
        cap = side.get(o, {}).get("trackedCapExcluded", False) is True
        for (hh, d) in sorted(pairs):
            if hh != h:
                continue
            s = pair_state(outcome_of[o], cap, not_published, own.get(h, set()), undetermined, d)
            states[s] += 1
            if s == NOT_RETRIEVED:
                by_outcome[outcome_of[o]] = by_outcome.get(outcome_of[o], 0) + 1
            if s == "PAIR_NOT_LISTED_AS_OWN":
                q = c_o_qualifier(side[o]["keptGroupCount"], side[o]["nonAnchorGroupCount"])
                qualifiers[q] = qualifiers.get(q, 0) + 1
    tracked = [r for r in sidecar["records"] if r["trackedCapExcluded"] is False]
    tracked_pairs = sum(1 for (h, _d) in pairs for r in tracked if members[r["recordOrdinal"] - 1] == h)
    cx = sum(1 for l in in_k for mm in l["listings"] if (mm["orcid"], l["normalizedValue"]) not in pairs)

    # years (8.3), each source in c(d, s)
    classes = {s: {} for s in SOURCES}
    newly = 0
    internal = 0
    for l in in_k:
        d = l["normalizedValue"]
        internal += internal_differs([(mm["orcid"], mm.get("year")) for mm in l["listings"]])
        for mm in l["listings"]:
            per = {}
            for s in SOURCES:
                run = runs[c(d, s)]
                bound = s in run.bound
                subjects = []
                lc = listing_of(c(d, s), d)
                if bound and lc is not None:
                    subjects = sorted({o["subjectId"] for o in lc["observations"] if o["sourceType"] == s})
                ys = [run.years(s).get(x) for x in subjects] if bound else []
                per[s] = (bound, ys)
                cls = year_class(bound, mm.get("year"), ys)
                classes[s][cls] = classes[s].get(cls, 0) + 1
            newly += 1 if newly_supplied(mm.get("year"), per) else 0

    kinds_stated, kinds_eff = {}, {}
    for l in in_k:
        for mm in l["listings"]:
            sk, ao = mm["sourceKind"], mm["assertionOriginKind"]
            eff = sk if ao == "IMPLIED" else ao
            kinds_stated[sk + " x " + ao] = kinds_stated.get(sk + " x " + ao, 0) + 1
            kinds_eff[sk + " x " + eff] = kinds_eff.get(sk + " x " + eff, 0) + 1

    # F-18 names state 1 per outcome (policy 9.1 `PAIR_NOT_RETRIEVED(<outcome>)`); the per-outcome
    # counts come from the manifest's per-record outcomes (execution.records), through by_outcome.
    f18_split = {NOT_RETRIEVED + "(" + o + ")": v for o, v in by_outcome.items()}
    f18_split.update({st_name: states[st_name] for st_name in STATES})
    f15 = len(in_k)
    f16 = sum(1 for l in in_k if l["normalizedValue"] in anchors)
    f17 = len({o["subjectId"] for l in in_k for o in l["observations"] if o["sourceType"] == "DBLP"})
    multi = sum(1 for l in in_k if len({mm["orcid"] for mm in l["listings"]}) >= 2)
    repeats = sum(len(l["listings"]) - len({mm["orcid"] for mm in l["listings"]}) for l in in_k)
    f9 = acc["tracked_cap_excluded"]
    want = {
        "F-1": (t["anchorWorks"], t["acceptedWorks"]),
        "F-2": (len(anchors), None),
        "F-3": (len(members), t["eligible"]),
        "F-4": (len(pairs), None),
        "F-5": (acc["attempted"], len(members)),
        "F-6": (acc["ok_recorded"], len(members)),
        "F-7": (acc["stopped"], len(members)),
        "F-8": (acc["skipped"], len(members)),
        "F-9": (f9, len(members)),
        "F-10": (by_outcome, len(pairs)),
        "F-11": ({"sidecarRecords": len(tracked), "j02Input": j02.get("INPUT", 0)}, acc["ok_recorded"]),
        "F-12": ({"CLAIMS": j02.get("CLAIMS", 0), "PUBLISHED_CLAIMS": published}, None),
        "F-13": (f13, published),
        "F-14": (f14, published),
        "F-15": (f15, None),
        "F-16": (f16, len(anchors)),
        "F-17": (f17, t["anchorWorks"]),
        "F-18": (f18_split, len(pairs)),
        "F-19": (states["PAIR_LISTED_AS_OWN_DOI"], tracked_pairs),
        "F-20": (cx, None),
        "F-21": ({"multiHolderKeys": multi, "repeatListings": repeats}, None),
        "F-22": ({s: v for s, v in classes.items()}, f14),
        "F-23": (newly, f14),
        "F-24": ({"stated": kinds_stated, "effective": kinds_eff}, f14),
        "F-25": (sum(r["keptGroupCount"] for r in sidecar["records"]),
                 sum(r["keptGroupCount"] + r["nonAnchorGroupCount"] for r in sidecar["records"])),
        "F-26": (1, 4),
    }
    got = {f["id"]: (f["numerator"], f["denominator"]) for f in cov["figures"]}
    eq("figure set", sorted(got), sorted(want))
    row_diffs = [i for i in sorted(want, key=lambda x: int(x[2:])) if got.get(i) != want[i]]
    diffs += ["row " + i for i in row_diffs]
    print("CHECK ROWS recomputed=%d differing=%d" % (len(want), len(row_diffs)))

    # keys (policy 5.1, 11): per key in k(d), its attachment and its allowed reference
    want_keys = []
    for l in sorted(in_k, key=lambda x: t["anchors"].index(x["normalizedValue"])
                    if x["normalizedValue"] in anchors else 10 ** 6):
        d = l["normalizedValue"]
        single = sorted({(o["sourceType"], o["subjectId"]) for o in l["observations"]})
        if l.get("exactGroupId"):
            att, ref = "GROUP", l["exactGroupId"]
        elif l.get("attachmentObservationId"):
            # Policy 11: one subject is referred to by its DBLP or OpenAlex work ID; any other key
            # (a Crossref-only key included) by an ordinal or a hash only, so no reference here.
            att = "SINGLE_SUBJECT"
            ref = single[0][1] if len(single) == 1 and single[0][0] in ("DBLP", "OPENALEX") else None
        else:
            att, ref = "NONE", None
        by_src = {}
        for o in l["observations"]:
            by_src.setdefault(o["sourceType"], set()).add(o["subjectId"])
        want_keys.append({
            "anchorOrdinal": t["anchors"].index(d) + 1 if d in anchors else None,
            "countingRun": k(d),
            "attachment": att,
            "reference": ref,
            "listingCount": len(l["listings"]),
            "holderCount": len({mm["orcid"] for mm in l["listings"]}),
            "subjectsBySource": {s2: len(v) for s2, v in by_src.items()},
        })
    got_keys = [{x: e.get(x) for x in ("anchorOrdinal", "countingRun", "attachment", "reference",
                                        "listingCount", "holderCount", "subjectsBySource")}
                for e in cov["keys"]]
    keys_ok = got_keys == want_keys and all(
        e["reference"] is None or e["reference"].startswith(("eig1:", "dblp:", "openalex:")) for e in got_keys)
    print("CHECK KEYS recomputed=%d %s" % (len(want_keys), "MATCH" if keys_ok else "MISMATCH"))
    if not keys_ok:
        diffs.append("keys")

    # J5 (4H policy 4.2) per key, recomputed from both Crossref runs' J03 and J04 doi records
    j5_runs = ["IR-S1-CR-O", "IR-S2-CR-O"]
    world = {"s1": "IR-S1-CR-O", "s2": "IR-S2-CR-O", "runs": {}}
    for n in j5_runs:
        r = runs[n]
        groups = []
        for x in listed_lines(r.dir, J04, "groups"):
            g = json.loads(x)
            if g["namespace"] != "doi":
                continue
            ds = {m["subjectId"] for m in g["members"] if m["source"]["sourceType"] == "DBLP"}
            cs = {m["subjectId"] for m in g["members"] if m["source"]["sourceType"] == "CROSSREF"}
            groups.append((g["normalizedValue"], ds, cs, bool(g["oversize"])))
        conflicts = []
        for x in listed_lines(r.dir, J04, "conflicts"):
            cf = json.loads(x)
            if cf["namespace"] != "doi":
                continue
            values = set(cf.get("normalizedValues") or []) | ({cf["normalizedValue"]} if cf.get("normalizedValue") else set())
            conflicts.append((values, set(cf.get("subjectIds") or []), cf["sourceType"], bool(cf["oversize"])))
        dk = {}
        for x in listed_lines(r.dir, J03, "observations"):
            o = json.loads(x)
            if o["namespace"] == "doi" and o["provenance"]["sources"][0]["sourceType"] == "DBLP":
                dk.setdefault(o["subjectId"], set()).add(o["normalizedValue"])
        world["runs"][n] = {"groups": groups, "conflicts": conflicts, "dblpKeys": dk}
    j5_diffs = 0
    for e, l in zip(cov["keys"], sorted(in_k, key=lambda x: t["anchors"].index(x["normalizedValue"])
                                        if x["normalizedValue"] in anchors else 10 ** 6)):
        st_, reason, a, b, c3, d3, e3 = j5(l["normalizedValue"], world)
        want_j5 = {"status": st_, "runs": j5_runs, "a": a, "b": b, "c": c3, "d": d3, "e": e3,
                   "j5Doi": a + b + c3 + d3 + e3 > 0}
        got_j5 = {x: e.get("j5", {}).get(x) for x in want_j5}
        reason_ok = (reason is None) == (e.get("j5", {}).get("reason") is None)
        if got_j5 != want_j5 or not reason_ok:
            j5_diffs += 1
    print("CHECK J5 keys=%d %s" % (len(cov["keys"]), "MATCH" if j5_diffs == 0 else "MISMATCH"))
    if j5_diffs:
        diffs.append("j5")

    # Evidence (record 21 R-6): every row cites one of the five allowed kinds, and every cited
    # hash verifies against the bytes it names.
    manifest_sha = sha_hex(read_bytes(os.path.join(ROOT, MANIFEST_REL)))
    outcome_sha = {n: sha_hex(r.outcome_bytes) for n, r in runs.items()}
    outcome_sha["ORCID-J02"] = sha_hex(j02_bytes)
    bad_kind, bad_hash, cited = 0, 0, 0
    for f in cov["figures"]:
        if not f["evidence"]:
            bad_kind += 1
        for ev in f["evidence"]:
            cited += 1
            kind, mt = evidence_kind(ev)
            if kind is None:
                bad_kind += 1
                continue
            if kind in ("tool", "tracked"):
                path = os.path.join(ROOT, mt.group(1))
                ok = os.path.isfile(path) and sha_hex(read_bytes(path)) == mt.group(2)
            elif kind == "counter":
                ok = outcome_sha.get(mt.group(1)) == mt.group(5)
            elif kind == "manifest":
                ok = manifest_sha == mt.group(1)
            else:
                run, role, job, output, part, part_sha, jc_sha = mt.groups()
                base = runs[run].dir if role is None else runs[run].ups[role]["runDir"]
                out = os.path.join(base, job, "output")
                ok = sha_hex(read_bytes(os.path.join(out, output, part))) == part_sha and \
                    sha_hex(read_bytes(os.path.join(out, "job-completion.json"))) == jc_sha
            if not ok:
                bad_hash += 1
    print("CHECK EVIDENCE cited=%d badKind=%d badHash=%d %s" % (
        cited, bad_kind, bad_hash, "MATCH" if bad_kind == bad_hash == 0 else "MISMATCH"))
    if bad_kind or bad_hash:
        diffs.append("evidence")

    # categories (7)
    cats = cov["categories"]
    eq("C-M", cats["C-M"], f13["C-M"])
    eq("C-C", cats["C-C"], f13["C-C"])
    eq("C-N", cats["C-N"], {"total": f13["C-N"], "N-0": f13["N-0"], "N-R": f13["N-R"]})
    eq("C-R", cats["C-R"], f13["C-R"])
    eq("C-U", cats["C-U"], {"ids": acc["stopped"] + acc["skipped"], "pairs": states[NOT_RETRIEVED]})
    eq("C-T", cats["C-T"], {"ids": f9, "pairs": states["PAIR_RETRIEVED_NOT_TRACKED"]})
    eq("C-D", cats["C-D"], states["PAIR_LISTING_UNDETERMINED"])
    eq("C-O", cats["C-O"], {"pairs": states["PAIR_NOT_LISTED_AS_OWN"], "qualifiers": qualifiers})
    eq("C-X", cats["C-X"], cx)
    # C-J (policy 7), independently: tracked holders vs the J02 `stats` record lines; with one J02
    # input line it must also equal REJECTED + CONFLICT_BUNDLES (policy 9.1 state 3).
    j02_stats = [json.loads(x) for x in listed_lines(orcid_dir, J02, "stats")]
    tracked_holders = [members[r["recordOrdinal"] - 1] for r in tracked]
    cj = c_j(tracked_holders, j02_stats)
    if j02.get("INPUT", 0) == 1:
        eq("C-J counters", cj, j02.get("REJECTED", 0) + j02.get("CONFLICT_BUNDLES", 0))
    eq("C-J", cats["C-J"], cj)
    print("CHECK C-J recomputed=%d %s" % (cj, "MATCH" if cats["C-J"] == cj else "MISMATCH"))
    eq("yearSummary", cov["yearSummary"], {"NEWLY_SUPPLIED": newly, "ORCID_INTERNAL_DIFFERS": internal})

    # identities (9.3), recomputed, and the report's own all hold
    ids_ok = [
        len(members) == acc["ok_recorded"] + f9 + acc["stopped"] + acc["skipped"],
        acc["attempted"] == acc["ok_recorded"] + f9 + acc["stopped"],
        len(pairs) == sum(states.values()),
        states[NOT_RETRIEVED] == sum(by_outcome.values()),
        tracked_pairs == sum(states[s] for s in STATES[1:]),
        sorted(side) == sorted(m["okRecorded"]) and len(tracked) == acc["ok_recorded"],
        all(runs[n].j03.get("INPUT_ORCID_CLAIMS", 0) == published for n in RUNS),
        published == f14 + f13["C-N"] + f13["C-M"] + f13["C-C"] + f13["C-R"],
        sum(len(l["listings"]) for l in in_k) == f14,
        f16 == f15 and f16 == f17,
        all(sum(v.values()) == f14 for v in classes.values()),
    ]
    eq("identities recomputed", all(ids_ok), True)
    eq("identities reported", all(i["holds"] for i in cov["identities"]), True)

    # 4. reconcile and compare with Layer A
    rec = (want["F-2"][0], want["F-4"][0], want["F-5"][0], want["F-6"][0], want["F-7"][0],
           want["F-8"][0])
    rec_ok = rec == (29, 12, 2, 1, 1, 10) and want["F-1"][0] == 29 and want["F-3"][0] == 12
    print("CHECK RECONCILE 29/12/2/1/1/10 " + ("MATCH" if rec_ok else "MISMATCH"))
    if not rec_ok:
        diffs.append("reconcile")
    la = jload(pinned(LAYER_A_REL, LAYER_A_SHA))["coverage"]
    la_diffs = []
    for i, (num, den) in want.items():
        f = la[i]
        if i == "F-26":
            ok = (num, den) == (f["numerator"], f["denominator"])
        elif i == "F-10":
            ok = den == f["n"] and sum(num.values()) == f["k"] and \
                {("PAIR_NOT_RETRIEVED(" + o + ")"): v for o, v in num.items()} == f["byOutcome"]
        elif i == "F-11":
            ok = num["sidecarRecords"] == f["k"] and den == f["n"] and num["j02Input"] == f["j02Input"]
        elif i == "F-12":
            ok = num["CLAIMS"] == f["k"] and num["PUBLISHED_CLAIMS"] == f["publishedClaims"]
        elif i == "F-13":
            b = f["byStatus"]
            ok = den == f["n"] and num["ONE"] == b["ONE_NON_REDACTED"] and num["N-0"] == b["C-N_N-0"] \
                and num["N-R"] == b["C-N_N-R"] and num["C-M"] == b["C-M"] and num["C-C"] == b["C-C"] \
                and num["C-R"] == b["C-R"]
        elif i == "F-18":
            ok = den == f["n"] and num == f["states"]
        elif i == "F-21":
            ok = num == {"multiHolderKeys": f["multiHolderKeys"], "repeatListings": f["repeatListings"]}
        elif i == "F-22":
            ok = den == f["n"] and num == f["classes"]
        elif i == "F-24":
            st = {e["sourceKind"] + " x " + e["assertionOriginKind"]: e["k"] for e in f["stated"]}
            ef = {e["sourceKind"] + " x " + e["effectiveAssertionOriginKind"]: e["k"] for e in f["effective"]}
            ok = num == {"stated": st, "effective": ef} and den == f["n"]
        else:
            ok = num == f["k"] and den == f["n"]
        if not ok:
            la_diffs.append(i)
    print("CHECK LAYER-A " + ("MATCH" if not la_diffs else "MISMATCH " + ",".join(la_diffs)))
    diffs += ["layerA " + i for i in la_diffs]
    print("CHECK CATEGORIES-IDENTITIES " + ("MATCH" if not [d for d in diffs if not d.startswith(("row", "layerA", "reconcile", "keys", "j5", "evidence"))] else "MISMATCH"))
    print("CHECK PRIVACY clean")
    if diffs:
        print("CHECK FAILED " + ",".join(sorted(set(d.split(" of record")[0] for d in diffs))))
        return EXIT_MISMATCH
    print("CHECK OK runs=%d rows=%d keys=%d" % (len(runs), len(want), f15))
    return EXIT_OK


def main(argv):
    if argv == ["--self-test"]:
        return self_test()
    coverage, run_dirs = None, {}
    i = 0
    while i < len(argv):
        if argv[i] == "--coverage" and i + 1 < len(argv):
            coverage = argv[i + 1]
            i += 2
        elif argv[i] == "--run" and i + 1 < len(argv) and "=" in argv[i + 1]:
            n, d = argv[i + 1].split("=", 1)
            run_dirs[n] = d
            i += 2
        else:
            print("CHECK USAGE")
            return EXIT_USAGE
    if coverage is None or sorted(run_dirs) != sorted(RUNS):
        print("CHECK USAGE")
        return EXIT_USAGE
    try:
        return check(coverage, run_dirs)
    except Stop as s:
        print("CHECK STOPPED " + s.rule)
        return s.code


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
