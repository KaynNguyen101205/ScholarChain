#!/usr/bin/env python3
"""Layer A: independent expected values for ORCID in J03/J04 and the 4K coverage figures
(test-engineer, work order 4K-J34-TE-1; human order phase-4k/20 item 2; rulings phase-4k/21
R-1 to R-10; policy orcid-doi-listing-join-v1).

Run from any directory:

    python3 -I -B tests/adversarial/hadoop/tools/expected_orcid_identifier.py           print
    python3 -I -B tests/adversarial/hadoop/tools/expected_orcid_identifier.py --write   freeze
                                                          (refuses to overwrite either file)
    python3 -I -B tests/adversarial/hadoop/tools/expected_orcid_identifier.py --check   recompute
                                                          and require byte equality

Never import this file. Standard library only, plus two READ-ONLY in-process reuses that the
policy names as the source of the anchor set A and the pair set P (policy section 2): the tracked
cohort selector and count_orcid_anchor_pairs.py (rule orcid-anchor-pairs-v1). Both are pinned by
SHA-256 below. One subprocess: this tool's own sibling expected_identifier_demo.py, called with
NON-DEFAULT labels only (it then prints to stdout and writes nothing), to recompute the C5 base of
the OpenAlex run under that run's labels. No sbt, no Hadoop, no network, nothing under
datasets/cache/ is read, and nothing under modules/hadoop/src/main is read.

INDEPENDENCE. Layer A is frozen before any J03/J04 ORCID code exists, from:
  - the policy text (pinned) and the rulings record 21 (record forms are hadoop-engineer's; this
    file freezes SEMANTICS, not names: membership, provenance values, counts, per-run deltas and
    the policy figures; the later specs bind names through a mapping table);
  - the frozen J02 expectation orcid-work-claims.expected.json and its pin (the claim REFERENCE);
  - the frozen C5 bases: crossref-enrichment.expected.json (4H IR-S1, IR-S2) and the 4D demo
    generator recomputed under the OpenAlex run's labels (cross-checked against the frozen
    identifier-demo.expected.json for every label-independent count);
  - the registered projection sidecar, the tracked manifest entry (execution.records and
    execution.accounting only; record 21 R-9), and the cohort and pair tools.

PRIVACY (record 21 R-8; policy section 11). The output holds no raw iD, no DOI string, no
`crossref:` work ID and no bare 16-character iD. The claim is referred to by path, SHA-256, pin and
claim index; DBLP and Crossref record and subject IDs appear only as SHA-256 of their UTF-8 text.
A guard checks the rendered text against the shapes AND against every iD and anchor DOI the
tracked inputs hold before anything is printed, written or compared. Error messages name a rule
only, never a value.

Exit codes: 0 ok; 1 --check differs or --write refused; 2 REFUSED (an input or reconciliation
failed; nothing written).
"""
import hashlib
import json
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "..", ".."))

WORK_ORDER = "4K-J34-TE-1"
TOOL_REL = "tests/adversarial/hadoop/tools/expected_orcid_identifier.py"
OUT_REL = "tests/adversarial/hadoop/src/test/resources/expected/orcid-identifier.expected.json"
PIN_REL = "tests/adversarial/hadoop/src/test/resources/expected/orcid-identifier.expected.sha256"

POLICY_REL = "modules/entity-resolution/policy/orcid-doi-listing-join-v1.md"
POLICY_LABEL = "orcid-doi-listing-join-v1"
CLAIMS_REL = "tests/contracts/src/test/resources/contracts/orcid-work-claims.expected.json"
CLAIMS_PIN_REL = "tests/contracts/src/test/resources/contracts/orcid-work-claims.expected.sha256"
PROJECTION_REL = (
    "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json")
SIDECAR_REL = "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.projection.sidecar.json"
ENRICH_REL = "tests/adversarial/hadoop/src/test/resources/expected/crossref-enrichment.expected.json"
DEMO_REL = "tests/adversarial/hadoop/src/test/resources/expected/identifier-demo.expected.json"
DEMO_TOOL_REL = "tests/adversarial/hadoop/tools/expected_identifier_demo.py"
S2_REL = "datasets/samples/dblp-real/dblp-real-sample.xml"
OA_REL = "datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl"
SCRIPTS_REL = "datasets/scripts"
CLAIM_CONTRACT_REL = "modules/core/src/main/scala/scholarchain/domain/OrcidWorkClaims.scala"
MANIFEST_REL = "datasets/dataset-manifest.yaml"

# The re-reviewed policy hash. None means PENDING (record 21 section 2a; the policy is under
# repair after code-reviewer REQUEST_CHANGES): the policy text is not read, the coverage figures,
# year classes and identities are not emitted, and --write refuses. Set it only to the hash the
# orchestrator sends after the re-review.
POLICY_SHA256 = "f782546df2b9c8c5ae9bd0cccfa2c9cd14791dfed40fd4d576e537f1c84b2045"

# Every other byte input, pinned. Any difference refuses (exit 2) before any value is derived.
PINNED = [
    (CLAIMS_REL, "17b02253b737b015fcb07137edb996d8b0410db22317f47338afc5c187b26847"),
    (CLAIMS_PIN_REL, "0676fb29aa70c23173b7bb5b804488d927be355c3a6e404a7aa1085a9517daf5"),
    (PROJECTION_REL, "5613beff2dc6c2b265f86b87ac9cf1795f73f7bdfd20e084de674ce77074219a"),
    (SIDECAR_REL, "eea61650ef65df8d3c5d3e57a5dae8ea86578784735051ae9eaad561816fc1d6"),
    (ENRICH_REL, "2f60381af281ec1b09e4533226979e35bdae67d0c7cf51f7be6d6a8cb1dc68a3"),
    (DEMO_REL, "358ae0ad28b03cf21d17e1f35b0a619edbdac3f4c3cc6b46acda767109b471df"),
    (DEMO_TOOL_REL, "770cf80a44733c86e06457b68422eede40810e684abf1cb8df9a2c3943aa1498"),
    (S2_REL, "93917f5d48e8355e7e6448ccaf649a227d14e0a7630dffb0053d4466094bc2a4"),
    (OA_REL, "e42f707710333f3a2ebdeca930b29b93f89952ac59dc153c4d7a21dec3b2df1f"),
    (SCRIPTS_REL + "/select_orcid_works_cohort.py",
     "b32639c8bca2f801da3a8daf08d83eea106657b5223270fcc97801c84df2035b"),
    (SCRIPTS_REL + "/select_orcid_anchor_cohort.py",
     "963bede05da8b53a57cbede45d33ef41ad04655b12d160ad724a4cef4606feed"),
    (SCRIPTS_REL + "/count_orcid_anchor_pairs.py",
     "8dd5bac95e68cf4b323662989e7c0bfa4617fdaf6d8f6fb524a83ccec67d28c7"),
    (SCRIPTS_REL + "/finalize_orcid_works_pilot.py",
     "340bdc421f8f904b467fb26c204e164d07fcba8e42ef9c723fdce39c00bfda87"),
    (CLAIM_CONTRACT_REL, "564d0f216eff919e61ba3eca10b614c88197f84dbcd2ea27cd2c99e79ceea54a"),
]

# The manifest changes for unrelated reasons (item 1 records the deletion there), so it is not
# pinned whole. The values read from it are frozen instead, with a digest of their canonical JSON.
BATCH_ID = "orcid-works-anchor-2026-11-06-b1"

# Upstream labels of the real exercise (policy section 2.1 fixes DBLP S1, DBLP S2 and Crossref;
# the OpenAlex and ORCID labels are this oracle's choice, reported as ambiguity A-4).
L_S1 = "2026-10-03-raw-s1"
L_S2 = "2026-10-03"
L_CR = "crossref-doi-cohort-2026-11-04"
L_OA = "api-pilot-2026-11-02"
L_ORCID = "orcid-works-anchor-2026-11-07"
DEMO_DEFAULT_LABELS = ("adv-dblp-real-demo", "adv-openalex-real-demo")

P_ID, P_DBLP, P_SRC, P_ORCID = "<ID_RUN>", "<DBLP_RUN>", "<SOURCE_RUN>", "<ORCID_RUN>"
J03, J04 = "ExactIdentifierIndexJob", "ExactIdentifierJoinJob"
DBLP_POLICY = "dblp-slice-v2"
CR_POLICY = "crossref-slice-v1"
OA_POLICY = "openalex-slice-v1"
ORCID_POLICY = "orcid-works-slice-v1"
EXACT_POLICY = "exact-identifier-v1"
SOURCES = ["DBLP", "CROSSREF", "OPENALEX"]
LABEL_BY = "by construction; not coverage of DBLP by ORCID"

# Figures recorded elsewhere that this tool reconciles against (policy R-2) or cites (F-26).
RECORDED = {"anchors": 29, "pairs": 12, "pairDois": 7}
F26_RECORDED = {"numerator": 1, "denominator": 4, "source": "docs/agent-runs/phase-04/phase-4k/"
                "19-j02-and-d1-handoff.md section 4, row 'Retained work summaries in record 01'"}


class Refused(Exception):
    pass


def refuse(rule):
    raise Refused(rule)


def require(cond, rule):
    if not cond:
        refuse(rule)


def sha_bytes(b):
    return hashlib.sha256(b).hexdigest()


def sha_text(s):
    return sha_bytes(s.encode("utf-8"))


def read_bytes(rel):
    with open(os.path.join(ROOT, rel), "rb") as f:
        return f.read()


def all_pins():
    """The pinned inputs, with the policy first once its re-reviewed hash is set."""
    return ([(POLICY_REL, POLICY_SHA256)] if POLICY_SHA256 else []) + PINNED


def verify_pins():
    for rel, want in all_pins():
        require(sha_bytes(read_bytes(rel)) == want, "PIN: input differs from its pin: " + rel)


def load_json(rel):
    return json.loads(read_bytes(rel).decode("utf-8"))


def ids_digest(ids):
    return sha_text("".join(i + "\n" for i in sorted(ids)))


# ------------------------------------------------------------------------------------- manifest
FLOW_ITEM = re.compile(r"^\s*([A-Za-z_][A-Za-z0-9_]*):\s*(.*)$")


def flow_map(text):
    text = text.strip()
    require(text.startswith("{") and text.endswith("}"), "MANIFEST: not a flow mapping")
    out = {}
    for part in text[1:-1].split(","):
        m = FLOW_ITEM.match(part)
        require(m is not None, "MANIFEST: flow item shape")
        out[m.group(1)] = scalar(m.group(2))
    return out


def scalar(v):
    v = v.strip()
    if re.fullmatch(r"[0-9]+", v):
        return int(v)
    if v.startswith("[") and v.endswith("]"):
        return [scalar(x) for x in v[1:-1].split(",") if x.strip()]
    if len(v) >= 2 and v[0] == v[-1] and v[0] in "\"'":
        return v[1:-1]
    return v


def manifest_entry():
    """The few fields of the batch entry the policy reads (section 2, R-4; record 21 R-9)."""
    lines = read_bytes(MANIFEST_REL).decode("utf-8").split("\n")
    starts = [i for i, l in enumerate(lines) if l == "  - id: " + BATCH_ID]
    require(len(starts) == 1, "MANIFEST: the batch entry is not listed exactly once")
    entry = []
    for l in lines[starts[0] + 1:]:
        if l.startswith("  - ") or (l and not l.startswith("    ") and not l.lstrip().startswith("#")):
            break
        entry.append(l)

    def child(block_key, indent):
        idx = [i for i, l in enumerate(entry) if l == " " * indent + block_key + ":"]
        require(len(idx) == 1, "MANIFEST: block " + block_key)
        out = []
        for l in entry[idx[0] + 1:]:
            if l.strip() and not l.startswith(" " * (indent + 2)):
                break
            out.append(l)
        return out

    def key_in(block, key, indent):
        hits = [l for l in block if l.startswith(" " * indent + key + ":")]
        require(len(hits) == 1, "MANIFEST: key " + key)
        return hits[0].split(":", 1)[1]

    cohort = flow_map(key_in(entry, "cohort", 4))
    projection = child("projection", 4)
    execution = child("execution", 4)
    records = child("records", 6)
    vals = {
        "batchState": scalar(key_in(entry, "batch_state", 4)),
        "cohortSize": cohort["size"],
        "cohortSha256": cohort["sha256"],
        "anchorDois": scalar(key_in(projection, "anchor_dois", 6)),
        "anchorDoiListSha256": scalar(key_in(projection, "anchor_doi_list_sha256", 6)),
        "consumedState": scalar(key_in(execution, "consumed_state", 6)),
        "endedBy": scalar(key_in(execution, "ended_by", 6)),
        "okRecorded": scalar(key_in(records, "ok_recorded", 8)),
        "stopped": flow_map(key_in(records, "stopped", 8)),
        "skipped": flow_map(key_in(records, "skipped", 8)),
        "accounting": flow_map(key_in(execution, "accounting", 6)),
    }
    return vals


# ---------------------------------------------------------------------- cohort and pair (read-only)
def cohort_and_pairs():
    sys.path.insert(0, os.path.join(ROOT, SCRIPTS_REL))
    import count_orcid_anchor_pairs as cnt  # noqa: E402  (pinned, read-only reuse; policy s2)
    from pathlib import Path
    anc = cnt.cohort_rules
    base = cnt.base
    sel = anc.recompute_and_verify(Path(ROOT))  # refuses unless the cohort hashes to its digest
    texts, _ = base.load_inputs(Path(ROOT))
    assertions = cnt.all_assertions(texts)
    members = list(sel.members)
    pairs = cnt.pair_set(assertions, members, sel.anchors)
    basis = cnt.pair_set(assertions, members, sel.anchors, basis_only=True)
    summary = cnt.count(Path(ROOT))
    anchor_text = "".join(d + "\n" for d in sorted(sel.anchors))
    return {
        "members": members,
        "anchors": frozenset(sel.anchors),
        "anchorListSha256": sha_text(anchor_text),
        "cohortSha256": sel.cohort_sha256,
        "trackedIds": frozenset(sel.tracked_sample_ids),
        "pairs": pairs,
        "basis": basis,
        "summary": summary,
        "acceptedWorks": anc.EXPECTED["accepted_works"],
        "anchorWorks": anc.EXPECTED["anchor_works"],
        "eligible": anc.EXPECTED["eligible"],
    }


# --------------------------------------------------------------------------- the claim reference
def claim_reference():
    pin_lines = read_bytes(CLAIMS_PIN_REL).decode("ascii").split("\n")
    pinned = dict((l.split("  ", 1)[1], l.split("  ", 1)[0]) for l in pin_lines if l)
    require(pinned.get(CLAIMS_REL) == dict(PINNED)[CLAIMS_REL], "CLAIM: pin does not list it")
    doc = load_json(CLAIMS_REL)
    require(doc["cardinality"]["claims"] == 1 and len(doc["claims"]) == 1, "CLAIM: cardinality")
    fields = doc["claims"][0]["fields"]
    sidecar = load_json(SIDECAR_REL)
    rec = [r for r in sidecar["records"] if r["recordOrdinal"] == 1]
    require(len(rec) == 1 and rec[0]["holder"] == fields["orcid"], "CLAIM: holder is not sidecar's")
    require(fields["doiStatus"] == "ONE" and fields["doi"] is not None, "CLAIM: not ONE")
    require(not fields["doi"].startswith(sidecar["reservedPrefix"]), "CLAIM: redacted DOI")
    return doc, fields, sidecar


# ------------------------------------------------------------------------------------- C5 bases
def enrich_run(enrich, name):
    r = enrich["identifierRuns"][name]
    return {
        "observations": r["J03"]["observations"],
        "groups": r["J04"]["groups"],
        "conflicts": r["J04"]["conflicts"],
        "counters": r["counters"],
        "lineCounts": r["lineCounts"],
        "evidenceClass": r["evidenceClass"],
    }


def demo_run_under(dblp_label, oa_label):
    require((dblp_label, oa_label) != DEMO_DEFAULT_LABELS, "DEMO: default labels would write")
    require(dblp_label != DEMO_DEFAULT_LABELS[0] and oa_label != DEMO_DEFAULT_LABELS[1],
            "DEMO: a default label would write")
    p = subprocess.run(
        [sys.executable, "-I", "-B", os.path.join(ROOT, DEMO_TOOL_REL),
         "--dblp-snapshot", dblp_label, "--source-snapshot", oa_label],
        cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=300)
    require(p.returncode == 0, "DEMO: generator failed")
    d = json.loads(p.stdout.decode("utf-8"))
    frozen = load_json(DEMO_REL)
    # Label independence: every count equals the frozen default-label document's.
    require(d["counters"] == frozen["counters"] and d["lineCounts"] == frozen["lineCounts"],
            "DEMO: counts depend on labels")
    require(len(d["observations"]) == len(frozen["observations"]) and
            len(d["groups"]) == len(frozen["groups"]) and
            len(d["conflicts"]) == len(frozen["conflicts"]), "DEMO: record counts differ")
    require(d["evidenceClass"] == "REAL_SAMPLE_DERIVED", "DEMO: evidence class")
    return {
        "observations": d["observations"], "groups": d["groups"], "conflicts": d["conflicts"],
        "counters": d["counters"], "lineCounts": d["lineCounts"],
        "evidenceClass": d["evidenceClass"],
    }


def obs_view(o):
    return {
        "observationId": o["observationId"],
        "sourceType": o["sourceType"],
        "snapshot": o["snapshot"],
        "originKind": o["originKind"],
        "subjectKind": o["subjectKind"],
        "sourcePath": o["sourcePath"],
        "recordIdSha256": sha_text(o["recordId"]),
        "subjectIdSha256": sha_text(o["subjectId"]),
        "originRunId": o["originRunId"],
        "originPolicyVersion": o["originPolicyVersion"],
    }


# ---------------------------------------------------------------------- classification (policy)
def year_class(y_l, subject_years):
    """Policy 8.3 for one (listing, source): subject_years are the stored years of W_s(d)."""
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


def pair_state(outcome, cap_excluded, not_published, own_dois, undetermined, d):
    """Policy 9.1 (six states), first match wins."""
    if outcome != "OK_RECORDED":
        return "PAIR_NOT_RETRIEVED(" + outcome + ")"
    if cap_excluded:
        return "PAIR_RETRIEVED_NOT_TRACKED"
    if not_published:
        return "PAIR_OBSERVED_NOT_PUBLISHED"
    if d in own_dois:
        return "PAIR_LISTED_AS_OWN_DOI"
    if undetermined:
        return "PAIR_LISTING_UNDETERMINED"
    return "PAIR_NOT_LISTED_AS_OWN"


def year_classes_counted(run, claim):
    """Policy 8.3 per source in the counting run. A source not bound there is SOURCE_NOT_IN_RUN
    (record 21 R-2a, R-2b), never NOT_JOINED. Emitted only with the re-reviewed policy."""
    counted = run["j04Orcid"]["countedHere"]["bySource"]
    years = run["j04Orcid"]["subjectYearsBySource"]
    return {s: {(year_class(claim["year"], years.get(s, [])) if counted[s] == "CONSULTED"
                 else "SOURCE_NOT_IN_RUN"): 1} for s in SOURCES}


def least_utf8(ids):
    """The least ID in UnsignedUtf8 order (policy 5.1 N3)."""
    return min(ids, key=lambda i: i.encode("utf-8"))


def self_tests():
    vec = [(2018, [], "NOT_JOINED"), (2018, [2018, 2018], "AMBIGUOUS_KEY"),
           (2018, [2018], "REPEATED"), (2018, [2019], "DIFFERS"), (2018, [None], "ORCID_ONLY"),
           (None, [2018], "OTHER_ONLY"), (None, [None], "BOTH_ABSENT")]
    for y, w, want in vec:
        require(year_class(y, w) == want, "SELFTEST: year class")
    require(pair_state("BODY_OVER_CAP", True, True, {"x"}, True, "x") ==
            "PAIR_NOT_RETRIEVED(BODY_OVER_CAP)", "SELFTEST: state 1 first")
    require(pair_state("OK_RECORDED", True, True, {"x"}, True, "x") ==
            "PAIR_RETRIEVED_NOT_TRACKED", "SELFTEST: state 2 before 3")
    require(pair_state("OK_RECORDED", False, True, {"x"}, True, "x") ==
            "PAIR_OBSERVED_NOT_PUBLISHED", "SELFTEST: state 3 before 4")
    require(pair_state("OK_RECORDED", False, False, {"x"}, True, "x") ==
            "PAIR_LISTED_AS_OWN_DOI", "SELFTEST: state 4 before 5")
    require(pair_state("OK_RECORDED", False, False, set(), True, "x") ==
            "PAIR_LISTING_UNDETERMINED", "SELFTEST: state 5")
    require(pair_state("OK_RECORDED", False, False, set(), False, "x") ==
            "PAIR_NOT_LISTED_AS_OWN", "SELFTEST: state 6")
    require(least_utf8(["eio1:b", "eio1:a", "eio1:c"]) == "eio1:a", "SELFTEST: least id")
    sources = {"DBLP": "CONSULTED", "CROSSREF": "SOURCE_NOT_IN_RUN", "OPENALEX": "CONSULTED"}
    fake = {"j04Orcid": {"countedHere": {"bySource": sources},
                         "subjectYearsBySource": {"DBLP": [2018], "OPENALEX": []}}}
    got = year_classes_counted(fake, {"year": 2018})
    require(got == {"DBLP": {"REPEATED": 1}, "CROSSREF": {"SOURCE_NOT_IN_RUN": 1},
                    "OPENALEX": {"NOT_JOINED": 1}}, "SELFTEST: SOURCE_NOT_IN_RUN first")


# ------------------------------------------------------------------------------------- the runs
def build_run(name, base_name, base, upstreams, doi, claim, years_by_source, is_counting_run,
              base_ref):
    obs_d = [o for o in base["observations"]
             if o["namespace"] == "doi" and o.get("normalizedValue") == doi]
    require(all(o["subjectKind"] == "WORK" for o in obs_d), "BASE: a doi subject is not a WORK")
    groups_d = [g for g in base["groups"]
                if g["namespace"] == "doi" and g.get("normalizedValue") == doi]
    conflicts_d = [c for c in base["conflicts"]
                   if c.get("namespace") == "doi" and c.get("normalizedValue") == doi]
    require(len(groups_d) <= 1, "BASE: more than one group on the key")
    present = sorted({o["sourceType"] for o in obs_d})
    subjects = {}
    for o in obs_d:
        subjects.setdefault(o["sourceType"], set()).add(o["subjectId"])
    if groups_d:
        attach = {"kind": "GROUP", "groupId": groups_d[0]["groupId"],
                  "memberCount": groups_d[0]["memberCount"],
                  "subjectCount": groups_d[0]["subjectCount"],
                  "memberCountUnchangedByListing": True}
    elif len({(o["sourceType"], o["subjectId"]) for o in obs_d}) == 1:
        attach = {"kind": "SINGLE_SUBJECT",
                  "observationId": least_utf8([o["observationId"] for o in obs_d]),
                  "rule": "the least observationId of the one subject, UnsignedUtf8 (policy 5.1)"}
    else:
        require(len(obs_d) == 0, "BASE: two or more subjects but no group")
        attach = {"kind": "NONE", "subjects": []}

    j03 = json.loads(json.dumps(base["counters"][J03]))
    j04 = json.loads(json.dumps(base["counters"][J04]))
    # Record 21 R-5a: J03 INPUT = ACCEPTED + REJECTED is kept; an ORCID claim that passes the gate
    # is accepted, so INPUT and ACCEPTED both rise by 1 per claim. Every other C5 counter, J04
    # INPUT included, and every C5 byte stays identical.
    j03_delta = {"INPUT": 1, "ACCEPTED": 1}
    for k, v in j03_delta.items():
        j03[k] = j03[k] + v
    require(j03["INPUT"] == j03["INPUT_DBLP_WORKS"] + j03["INPUT_SOURCE_ASSERTIONS"] + 1,
            "IDENTITY: record 21 R-5 INPUT")
    require(j03["INPUT"] == j03["ACCEPTED"] + j03["REJECTED"], "IDENTITY: record 21 R-5a")
    bound = sorted(u["source"] for u in upstreams if u["source"] in SOURCES)

    with_ = {s: (s in present) for s in SOURCES}
    orcid_only = len(present) == 0
    listing_counters = {
        "ORCID_DOI_KEYS": 1,
        "ORCID_DOI_KEYS_WITH_DBLP": int(with_["DBLP"]),
        "ORCID_DOI_KEYS_WITH_CROSSREF": int(with_["CROSSREF"]),
        "ORCID_DOI_KEYS_WITH_OPENALEX": int(with_["OPENALEX"]),
        "ORCID_CLAIMS_WITH_DBLP_WORK": int(with_["DBLP"]),
        "ORCID_ONLY_DOI_KEYS": int(orcid_only),
        "ORCID_CLAIMS_ORCID_ONLY": int(orcid_only),
        "ORCID_DOI_KEYS_MULTI_HOLDER": 0,
        "OVERSIZE_ORCID_LISTING": 0,
    }
    run = {
        "baseRun": base_ref,
        "upstreams": upstreams,
        "evidenceClass": "REAL_SAMPLE_DERIVED",
        "sourcesBound": bound,
        "isCountingRun": is_counting_run,
        "c5": {
            "rule": "every C5 record (exact-identifier-observation/group/conflict-v1) and every "
                    "C5 output line is byte-identical, after RunId masking, to the same run "
                    "without the ORCID upstream (policy O-S4; record 21 R-1); every C5 counter "
                    "equals the base except J03 INPUT and ACCEPTED (record 21 R-5, R-5a)",
            "lineCounts": base["lineCounts"],
            "observations": len(base["observations"]),
            "groups": len(base["groups"]),
            "conflicts": len(base["conflicts"]),
            "observationIdsSha256": ids_digest(o["observationId"] for o in base["observations"]),
            "groupIdsSha256": ids_digest(g["groupId"] for g in base["groups"]),
            "conflictIdsSha256": ids_digest(c["conflictId"] for c in base["conflicts"]),
            "idsDigestRule": "sha256 of the sorted IDs, each followed by LF",
            "counters": {J03: j03, J04: j04},
            "j03DeltaFromBase": j03_delta,
            "orcidNamespaceObservationsFromOrcidClaims": 0,
        },
        "j03Orcid": {
            "claimsRead": 1,
            "byDoiStatus": {"ONE_INDEXED": 1, "ONE_REDACTED": 0, "NONE_N0": 0, "NONE_NR": 0,
                            "MALFORMED": 0, "CONFLICT": 0},
            "counters": {"INPUT_ORCID_CLAIMS": 1, "ORCID_CLAIMS_INDEXED": 1,
                         "ORCID_CLAIMS_REDACTED_DOI": 0, "ORCID_CLAIMS_DOI_NONE": 0,
                         "ORCID_CLAIMS_DOI_MALFORMED": 0, "ORCID_CLAIMS_DOI_CONFLICT": 0,
                         "ORCID_CLAIMS_WITH_NON_SELF_DOI": 0},
            "indexRecords": 1,
            "indexRecord": {
                "namespace": "doi",
                "normalizedValue": "= claimRef claims[0].fields.doi (a fixed point; E-6)",
                "claim": "= the J02 claim line, which matches claimRef claims[0] wirePrefix and "
                         "linePattern",
                "originRunId": P_ORCID,
                "originPolicyVersion": ORCID_POLICY,
                "provenance": {
                    "producer": J03,
                    "sources": [{"sourceType": "ORCID", "snapshot": L_ORCID,
                                 "recordId": "= claimRef claims[0].fields.orcid"}],
                    "sourcesEqualClaimProvenanceSources": True,
                    "runId": P_ID,
                    "policyVersion": "NOT FROZEN (a hadoop-engineer label; record forms are "
                                     "hadoop-engineer's)",
                },
            },
        },
        "j04Orcid": {
            "listingRecords": 1,
            "listing": {
                "key": "= claimRef claims[0].fields.doi",
                "claimCount": 1,
                "distinctHolderCount": 1,
                "claims": [{
                    "holder": "= claimRef claims[0].fields.orcid",
                    "putCodeOrdinal": claim["putCodeOrdinal"],
                    "originRunId": P_ORCID,
                    "snapshot": L_ORCID,
                    "originPolicyVersion": ORCID_POLICY,
                    "sourceKind": claim["sourceKind"],
                    "assertionOriginKind": claim["assertionOriginKind"],
                    "year": claim["year"],
                }],
                "observationCount": len(obs_d),
                "observations": sorted((obs_view(o) for o in obs_d),
                                       key=lambda v: v["observationId"]),
                "sourcesPresent": present,
                "attachment": attach,
                "conflictsOnKey": len(conflicts_d),
                "oversize": False,
            },
            "counters": listing_counters,
            "multiHolderKeys": 0,
            "repeatListings": 0,
            "unjoined": orcid_only,
            "refusesR6": False,
        },
    }
    if is_counting_run:
        # Record 21 R-2a: an S1 anchor is counted in IR-S1-CR-O for every source; a source not
        # bound there is SOURCE_NOT_IN_RUN (R-2b), never "does not carry d". The class NAMES are policy
        # text, so the year classes are emitted only once the policy hash is set (build()).
        run["j04Orcid"]["countedHere"] = {
            "key": True,
            "bySource": {s: ("CONSULTED" if s in bound else "SOURCE_NOT_IN_RUN") for s in SOURCES},
        }
        run["j04Orcid"]["subjectYearsBySource"] = {
            s: years_by_source.get(s, []) for s in SOURCES if s in bound}
        run["j04Orcid"]["newlySuppliedYear"] = (
            claim["year"] is not None and len(obs_d) > 0 and
            all(y is None for s in bound for y in years_by_source.get(s, [])))
        run["j04Orcid"]["orcidInternalDiffers"] = 0
    else:
        run["j04Orcid"]["notCountingRun"] = (
            "reported per run, labelled with this run; never refuses; never summed into the "
            "coverage figures (record 21 R-2a)")
    return run, obs_d, subjects


def build():
    verify_pins()
    self_tests()
    if POLICY_SHA256:
        policy = read_bytes(POLICY_REL).decode("utf-8")
        require(("`" + POLICY_LABEL + "`") in policy.split("\n")[0], "R-1: policy label")
    claims_doc, claim, sidecar = claim_reference()
    doi, holder = claim["doi"], claim["orcid"]
    cp = cohort_and_pairs()
    man = manifest_entry()

    # ---- R-2, R-3, R-4, R-5 ---------------------------------------------------------------------
    require(len(cp["anchors"]) == RECORDED["anchors"] == sidecar["anchorDoiCount"] ==
            man["anchorDois"], "R-2: anchor count")
    require(cp["anchorListSha256"] == sidecar["anchorDoiListSha256"] == man["anchorDoiListSha256"],
            "R-2: anchor-list digest")
    require(cp["cohortSha256"] == sidecar["cohortSha256"] == man["cohortSha256"], "R-2: cohort")
    require(len(cp["pairs"]) == RECORDED["pairs"] == cp["summary"]["cohort"]["pairs"],
            "R-2: pair count")
    require(len({d for _h, d in cp["pairs"]}) == RECORDED["pairDois"], "R-2: pair-DOI count")
    acc = man["accounting"]
    require(acc["n"] == acc["ok_recorded"] + acc["tracked_cap_excluded"] + acc["stopped"] +
            acc["skipped"], "R-4: n")
    require(acc["attempted"] == acc["ok_recorded"] + acc["tracked_cap_excluded"] + acc["stopped"],
            "R-4: attempted")
    ordinals = sorted(r["recordOrdinal"] for r in sidecar["records"])
    require(ordinals == sorted(man["okRecorded"]), "R-4: sidecar ordinals")
    tracked_recs = [r for r in sidecar["records"] if r["trackedCapExcluded"] is False]
    capped_recs = [r for r in sidecar["records"] if r["trackedCapExcluded"] is True]
    require(len(tracked_recs) + len(capped_recs) == len(sidecar["records"]),
            "R-4: trackedCapExcluded is not a boolean")
    require(len(tracked_recs) == acc["ok_recorded"], "R-4: tracked records")
    require(len(capped_recs) == acc["tracked_cap_excluded"], "R-4: cap-excluded records")
    capped_ordinals = {r["recordOrdinal"] for r in capped_recs}
    # R-3 (policy 2.2): every sidecar holder equals its record ordinal's cohort member.
    require(all(r["holder"] == cp["members"][r["recordOrdinal"] - 1] for r in sidecar["records"]),
            "R-3: a sidecar holder differs from its record ordinal's cohort member")
    require(acc["n"] == man["cohortSize"] == len(cp["members"]), "R-4: n and cohort")
    require(doi in cp["anchors"], "R-5: the claim's DOI is not an anchor")
    # Record ordinal k is cohort member k-1 (request order = frozen cohort order).
    require(cp["members"][0] == holder, "R-3: record 01 is not cohort member 1")
    skipped_range = list(range(man["skipped"]["first"], man["skipped"]["last"] + 1))
    require(len(skipped_range) == acc["skipped"], "R-4: skipped range")
    outcome_of = {}
    for k in man["okRecorded"]:
        outcome_of[k] = "OK_RECORDED"
    outcome_of[man["stopped"]["record"]] = man["stopped"]["outcome"]
    for k in skipped_range:
        outcome_of[k] = man["skipped"]["reason"]
    require(sorted(outcome_of) == list(range(1, acc["n"] + 1)), "R-4: every ordinal one outcome")

    # ---- C5 bases ---------------------------------------------------------------------------------
    enrich = load_json(ENRICH_REL)
    require(enrich["labels"]["S1 J01"] == L_S1 and enrich["labels"]["S2 J01"] == L_S2 and
            enrich["labels"]["Crossref J02"] == L_CR, "BASE: 4H labels")
    b_s1 = enrich_run(enrich, "IR-S1")
    b_s2 = enrich_run(enrich, "IR-S2")
    b_oa = demo_run_under(L_S2, L_OA)

    # Years of the joined subjects, from the frozen 4H measurement (DBLP J01 year; Crossref J02
    # year from `issued`), for the listing's run IR-S1 only.
    works = [w for w in enrich["measurement"]["works"]
             if w["doi"] == doi and w["evidence"]["identifierRun"] == "IR-S1"]
    require(len(works) == 1, "BASE: the 4H measurement does not hold the key once in IR-S1")
    years = {"DBLP": [works[0]["values"]["year"]["dblp"]],
             "CROSSREF": [works[0]["values"]["year"]["crossref"]]}

    ups = {
        "DBLP_S1": {"role": "DBLP_EXTRACT", "source": "DBLP", "snapshot": L_S1,
                    "policyVersion": DBLP_POLICY, "evidenceClass": "REAL_RAW_EXTRACT",
                    "runId": P_DBLP},
        "DBLP_S2": {"role": "DBLP_EXTRACT", "source": "DBLP", "snapshot": L_S2,
                    "policyVersion": DBLP_POLICY, "evidenceClass": "REAL_RESERIALIZED",
                    "runId": P_DBLP},
        "CR": {"role": "SOURCE_NORMALIZE", "source": "CROSSREF", "snapshot": L_CR,
               "policyVersion": CR_POLICY, "evidenceClass": "REAL_API_SAMPLE", "runId": P_SRC},
        "OA": {"role": "SOURCE_NORMALIZE", "source": "OPENALEX", "snapshot": L_OA,
               "policyVersion": OA_POLICY, "evidenceClass": "REAL_API_SAMPLE", "runId": P_SRC},
        "ORCID": {"role": "ORCID_CLAIMS", "source": "ORCID", "snapshot": L_ORCID,
                  "policyVersion": ORCID_POLICY, "evidenceClass": "REAL_API_SAMPLE",
                  "runId": P_ORCID},
    }
    enrich_ref = {"file": ENRICH_REL, "sha256": dict(PINNED)[ENRICH_REL]}
    runs = {}
    r1, o1, s1 = build_run("IR-S1-CR-O", "IR-S1", b_s1, [ups["DBLP_S1"], ups["CR"], ups["ORCID"]],
                           doi, claim, years, True, dict(enrich_ref, run="IR-S1"))
    r2, o2, _ = build_run("IR-S2-CR-O", "IR-S2", b_s2, [ups["DBLP_S2"], ups["CR"], ups["ORCID"]],
                          doi, claim, {}, False, dict(enrich_ref, run="IR-S2"))
    r3, o3, _ = build_run("IR-S2-OA-O", "demo", b_oa, [ups["DBLP_S2"], ups["OA"], ups["ORCID"]],
                          doi, claim, {}, False,
                          {"generator": DEMO_TOOL_REL,
                           "sha256": dict(PINNED)[DEMO_TOOL_REL],
                           "labels": {"dblp": L_S2, "openalex": L_OA},
                           "crossCheckedCountsAgainst": {"file": DEMO_REL,
                                                         "sha256": dict(PINNED)[DEMO_REL]}})
    runs["IR-S1-CR-O"], runs["IR-S2-CR-O"], runs["IR-S2-OA-O"] = r1, r2, r3

    # Expected structure of the one real key, as the tracked bases state it.
    require([o["sourceType"] for o in sorted(o1, key=lambda o: o["sourceType"])] ==
            ["CROSSREF", "DBLP"], "BASE: IR-S1 key is not one DBLP and one Crossref subject")
    require(r1["j04Orcid"]["listing"]["attachment"]["kind"] == "GROUP" and
            r1["j04Orcid"]["listing"]["attachment"]["memberCount"] == 2, "BASE: IR-S1 group")
    require([o["sourceType"] for o in o2] == ["CROSSREF"], "BASE: IR-S2 key")
    require(len(o3) == 0, "BASE: the OpenAlex run carries the key")
    require(len(s1["DBLP"]) == 1, "R-6: the listing's run must have exactly one DBLP work")

    # ---- coverage figures (policy 9.2), each "k of n" -------------------------------------------
    pairs_of = {}
    for h, d in cp["pairs"]:
        pairs_of.setdefault(h, set()).add(d)
    # State 3 with one J02 input line: REJECTED + CONFLICT_BUNDLES = 1. The frozen J02
    # expectation states 1 record read, 0 refused and 1 published claim, so it does not hold.
    card = claims_doc["cardinality"]
    j02_not_published = not (card["recordsRead"] == 1 and card["recordsRefused"] == 0 and
                             card["claims"] >= 1)
    require(not j02_not_published, "BASE: the J02 expectation is not one published record")
    undetermined_holder = claim["doiStatus"] in ("MALFORMED", "CONFLICT")
    states = {name: 0 for name in ("PAIR_RETRIEVED_NOT_TRACKED", "PAIR_OBSERVED_NOT_PUBLISHED",
                                   "PAIR_LISTED_AS_OWN_DOI", "PAIR_LISTING_UNDETERMINED",
                                   "PAIR_NOT_LISTED_AS_OWN")}
    for k in range(1, acc["n"] + 1):
        h = cp["members"][k - 1]
        own = {claim["doi"]} if (h == holder and claim["doiStatus"] == "ONE") else set()
        # Only record 01 has a tracked J02 line; any other tracked recorded iD is not decided
        # by the tracked inputs here, so it refuses instead of guessing.
        require(not (outcome_of[k] == "OK_RECORDED" and k not in capped_ordinals and
                     h != holder), "9.1: a tracked recorded iD without a J02 expectation")
        for d in sorted(pairs_of.get(h, set())):
            st = pair_state(outcome_of[k], k in capped_ordinals, j02_not_published, own,
                            undetermined_holder, d)
            states[st] = states.get(st, 0) + 1
    listed_pairs = states.get("PAIR_LISTED_AS_OWN_DOI", 0)
    state1 = {s: v for s, v in states.items() if s.startswith("PAIR_NOT_RETRIEVED(")}
    tracked_holder_pairs = sum(len(pairs_of.get(cp["members"][r["recordOrdinal"] - 1], ()))
                               for r in tracked_recs)
    capped_pairs = sum(len(pairs_of.get(cp["members"][k - 1], ())) for k in capped_ordinals)
    in_p = (holder, doi) in cp["pairs"]
    require(in_p, "C-X: the listing's pair is not in P (would be C-X)")
    require((holder, doi) in cp["basis"], "the listing's pair is not a DBLP basis pair")
    rec01 = [r for r in sidecar["records"] if r["recordOrdinal"] == 1][0]
    eff_origin = (claim["sourceKind"] if claim["assertionOriginKind"] == "IMPLIED"
                  else claim["assertionOriginKind"])

    def kn(k, n, unit, src, **extra):
        f = {"k": k, "n": n, "unit": unit, "source": src, "label": LABEL_BY}
        f.update(extra)
        return f

    F = {
        "F-1": kn(cp["anchorWorks"], cp["acceptedWorks"], "DBLP workId",
                  "selector recomputation; sidecar anchorDoiCount and anchorDoiListSha256"),
        "F-2": kn(len(cp["anchors"]), None, "normalized DOI", "as F-1; 1:1 with F-1"),
        "F-3": kn(len(cp["members"]), cp["eligible"], "iD", "selector; manifest n"),
        "F-4": kn(len(cp["pairs"]), None, "(iD, anchor DOI)", "orcid-anchor-pairs-v1",
                  pairDois={"k": len({d for _h, d in cp["pairs"]}), "n": len(cp["anchors"])},
                  pairsPerId=cp["summary"]["cohort"]["ids_by_pair_count"],
                  basisPairs=len(cp["basis"])),
        "F-5": kn(acc["attempted"], acc["n"], "request (1 GET per iD)", "manifest accounting"),
        "F-6": kn(acc["ok_recorded"], acc["n"], "iD", "manifest accounting",
                  ofAttempted={"k": acc["ok_recorded"], "n": acc["attempted"]}),
        "F-7": kn(acc["stopped"], acc["n"], "iD", "manifest", outcome=man["stopped"]["outcome"]),
        "F-8": kn(acc["skipped"], acc["n"], "iD", "manifest", reason=man["skipped"]["reason"]),
        "F-9": kn(acc["tracked_cap_excluded"], acc["n"], "iD",
                  "manifest accounting; sidecar trackedCapExcluded flags (R-4)"),
        "F-10": kn(sum(state1.values()), len(cp["pairs"]), "pair", "policy 9.1 state 1",
                   byOutcome=state1),
        "F-11": kn(len(tracked_recs), acc["ok_recorded"], "record",
                   "sidecar records with trackedCapExcluded false; J02 INPUT",
                   j02Input=claims_doc["cardinality"]["recordsRead"]),
        "F-12": kn(claims_doc["cardinality"]["claims"], None, "claim",
                   "J02 CLAIMS and PUBLISHED_CLAIMS", publishedClaims=1),
        "F-13": kn(None, 1, "claim", "J03 per run (J02 cross-check)",
                   byStatus={"ONE_NON_REDACTED": 1, "C-N_N-0": 0, "C-N_N-R": 0, "C-M": 0,
                             "C-C": 0, "C-R": 0}),
        "F-14": kn(1, 1, "claim", "J03 per run"),
        "F-15": kn(1, None, "DOI key (count only)", "J04, each key in k(d) = IR-S1-CR-O"),
        "F-16": kn(1, len(cp["anchors"]), "anchor DOI (count only)", "J04, each key in k(d)"),
        "F-17": kn(len(s1["DBLP"]), cp["anchorWorks"], "DBLP workId", "J04, each key in k(d)"),
        "F-18": kn(None, len(cp["pairs"]), "pair", "policy 9.1",
                   states=dict(sorted(states.items()))),
        "F-19": kn(listed_pairs, tracked_holder_pairs, "pair",
                   "policy 9.1 state 4 among the pairs of the F-11 records' holders"),
        "F-20": kn(0, None, "(holder, anchor DOI)", "C-X: J04 in k(d'), and P"),
        "F-21": kn(None, None, "key; claim", "J04, in k(d)", multiHolderKeys=0,
                   repeatListings=0),
        "F-22": kn(None, 1, "(listing, source)", "policy 8.3, each source in c(d, s)",
                   classes=year_classes_counted(runs["IR-S1-CR-O"], claim)),
        "F-23": kn(int(runs["IR-S1-CR-O"]["j04Orcid"]["newlySuppliedYear"]), 1, "listing",
                   "policy 8.3 NEWLY_SUPPLIED, over the counting runs"),
        "F-24": kn(None, 1, "listing", "claims, each listing once, in k(d)",
                   stated=[{"sourceKind": claim["sourceKind"],
                            "assertionOriginKind": claim["assertionOriginKind"], "k": 1}],
                   effective=[{"sourceKind": claim["sourceKind"],
                               "effectiveAssertionOriginKind": eff_origin, "k": 1}]),
        "F-25": kn(rec01["keptGroupCount"], rec01["keptGroupCount"] + rec01["nonAnchorGroupCount"],
                   "work group", "sidecar"),
        "F-26": dict(F26_RECORDED, unit="work summary", label=LABEL_BY,
                     status="PRIVATE-DERIVED: cited as recorded, never recomputed, not "
                            "replayable after deletion (OJ-8; record 21 R-9)"),
    }

    # ---- identities (policy 9.3) -----------------------------------------------------------------
    st = F["F-18"]["states"]
    identities = {
        "F-3 = F-6 + F-9 + F-7 + F-8":
            F["F-3"]["k"] == F["F-6"]["k"] + F["F-9"]["k"] + F["F-7"]["k"] + F["F-8"]["k"],
        "F-5 = F-6 + F-9 + F-7": F["F-5"]["k"] == F["F-6"]["k"] + F["F-9"]["k"] + F["F-7"]["k"],
        "F-4 = sum of F-18 states": F["F-4"]["k"] == sum(st.values()),
        "state 1 = F-10 = pairs of F-7 and F-8 iDs":
            sum(state1.values()) == F["F-10"]["k"] ==
            sum(len(pairs_of.get(cp["members"][k - 1], ())) for k in outcome_of
                if outcome_of[k] != "OK_RECORDED"),
        "state 2 = the pairs of the F-9 iDs":
            st.get("PAIR_RETRIEVED_NOT_TRACKED", 0) == capped_pairs,
        "states 3 + 4 + 5 + 6 = the pairs of the F-11 records' holders":
            tracked_holder_pairs == sum(v for s, v in st.items() if s in (
                "PAIR_OBSERVED_NOT_PUBLISHED", "PAIR_LISTED_AS_OWN_DOI",
                "PAIR_LISTING_UNDETERMINED", "PAIR_NOT_LISTED_AS_OWN")),
        "sidecar ordinals = ok_recorded; F-11 = F-6 = accounting.ok_recorded; cap-excluded = "
        "F-9; |ok_recorded| = F-6 + F-9":
            ordinals == sorted(man["okRecorded"]) and
            F["F-11"]["k"] == F["F-6"]["k"] == acc["ok_recorded"] and
            len(capped_recs) == F["F-9"]["k"] and
            len(man["okRecorded"]) == F["F-6"]["k"] + F["F-9"]["k"],
        "per run: claims read = PUBLISHED_CLAIMS = F-14 + C-N + C-M + C-C + C-R":
            all(r["j03Orcid"]["claimsRead"] == 1 == sum(r["j03Orcid"]["byDoiStatus"].values())
                for r in runs.values()),
        "F-12, F-13, F-14 equal across the three runs":
            len({json.dumps(r["j03Orcid"], sort_keys=True) for r in runs.values()}) == 1,
        "sum over keys of |L(d)| in its run = F-14; F-16 = F-15":
            F["F-14"]["k"] == 1 and F["F-16"]["k"] == F["F-15"]["k"],
        "F-16 = F-17": F["F-16"]["k"] == F["F-17"]["k"],
        "per source, the year classes sum to F-14":
            all(sum(c.values()) == F["F-14"]["k"] for c in F["F-22"]["classes"].values()),
        "R-4: n = ok_recorded + tracked_cap_excluded + stopped + skipped":
            acc["n"] == acc["ok_recorded"] + acc["tracked_cap_excluded"] + acc["stopped"] +
            acc["skipped"],
        "R-4: attempted = ok_recorded + tracked_cap_excluded + stopped":
            acc["attempted"] == acc["ok_recorded"] + acc["tracked_cap_excluded"] + acc["stopped"],
    }
    require(all(identities.values()), "R-7: an identity fails")

    manifest_vals = {
        "entryId": BATCH_ID, "batchState": man["batchState"], "consumedState": man["consumedState"],
        "endedBy": man["endedBy"], "cohortSize": man["cohortSize"],
        "cohortSha256": man["cohortSha256"], "anchorDois": man["anchorDois"],
        "anchorDoiListSha256": man["anchorDoiListSha256"], "okRecorded": man["okRecorded"],
        "stopped": man["stopped"], "skipped": man["skipped"], "accounting": man["accounting"],
    }
    manifest_vals["canonicalSha256"] = sha_text(json.dumps(manifest_vals, sort_keys=True))

    doc = {
        "kind": "orcid-identifier-expected-layer-a",
        "producedBy": "test-engineer, work order " + WORK_ORDER,
        "tool": TOOL_REL,
        "command": "python3 -I -B " + TOOL_REL + " --check",
        "independence": "frozen before any J03/J04 ORCID code exists; from the policy, record 21, "
                        "the frozen J02 expectation, the frozen C5 bases, the sidecar, the "
                        "manifest entry and the cohort and pair tools; nothing under "
                        "modules/hadoop/src/main was read",
        "freezes": "semantics, not names: names of counters, fields and outputs are bound by the "
                   "later spec through a mapping table (record forms are hadoop-engineer's)",
        "policy": {"label": POLICY_LABEL, "path": POLICY_REL,
                   "sha256": POLICY_SHA256 or "PENDING (record 21 section 2a)"},
        "inputs": [{"path": p, "sha256": h} for p, h in all_pins()],
        "manifestExtract": manifest_vals,
        "claimRef": {
            "file": CLAIMS_REL, "sha256": dict(PINNED)[CLAIMS_REL],
            "pin": {"file": CLAIMS_PIN_REL, "sha256": dict(PINNED)[CLAIMS_PIN_REL]},
            "claimIndex": 0,
            "projection": {"file": PROJECTION_REL, "sha256": dict(PINNED)[PROJECTION_REL],
                           "recordOrdinal": 1, "putCodeOrdinal": claim["putCodeOrdinal"]},
            "sidecar": {"file": SIDECAR_REL, "sha256": dict(PINNED)[SIDECAR_REL]},
            "j02RunId": P_ORCID,
            "fieldsUsedByReference": ["orcid", "doi"],
            "nonTextScalars": {"doiStatus": claim["doiStatus"], "year": claim["year"],
                               "sourceKind": claim["sourceKind"],
                               "assertionOriginKind": claim["assertionOriginKind"],
                               "nonSelfDoiCount": claim["nonSelfDoiCount"]},
            "facts": {"doiIsAnchor": True, "holderIsCohortMember1": True,
                      "pairInP": in_p, "pairIsDblpBasisPair": True},
        },
        "labels": {"S1 J01": L_S1, "S2 J01": L_S2, "Crossref J02": L_CR, "OpenAlex J02": L_OA,
                   "ORCID J02": L_ORCID},
        "placeholders": {"identifierRun": P_ID, "dblpRun": P_DBLP, "sourceRun": P_SRC,
                         "orcidRun": P_ORCID},
        "hashConvention": "lowercase hex SHA-256 of the UTF-8 bytes of the value (recordId, "
                          "subjectId); IDs digests as stated in idsDigestRule",
        "runs": runs,
        "countingRun": "IR-S1-CR-O for every source and for the key: the claim's DOI is an S1 "
                       "anchor (record 21 R-2a)",
        "coverage": F if POLICY_SHA256 else "PENDING the re-reviewed policy hash",
        "identities": identities if POLICY_SHA256 else "PENDING the re-reviewed policy hash",
        "notFrozen": [
            "names of counters, fields and outputs (mapping table in the later spec)",
            "the orcid-doi-index-v1 and orcid-doi-listing-v1 record forms, key order, schema "
            "texts, listing memberDigest and the index provenance policyVersion",
            "the identifier-run snapshot label (it labels only the run directory)",
        ],
        "ambiguities": AMBIGUITIES,
    }
    text = json.dumps(doc, indent=1, ensure_ascii=True, sort_keys=False) + "\n"
    privacy_guard(text, cp, holder, doi, [o1, o2, o3], b_s1, b_s2, b_oa)
    return text


AMBIGUITIES = [
    {"id": "A-1", "status": "RESOLVED (record 21 R-5a; policy section 0)",
     "text": "J03 INPUT and ACCEPTED rise by 1 per claim; every other C5 counter, J04 INPUT "
             "included, and every C5 byte stay identical."},
    {"id": "A-2", "status": "RESOLVED (record 21 R-2a, R-2b; policy 2.1, 8.3)",
     "text": "A source not bound in c(d, s) is SOURCE_NOT_IN_RUN."},
    {"id": "A-3", "status": "RESOLVED (policy 2.1)",
     "text": "c(d, s) and k(d): an S2 anchor's key is counted once, in IR-S2-CR-O."},
    {"id": "A-4", "status": "RESOLVED (policy 2.1 labels)", "text": "Labels as frozen here."},
    {"id": "A-5", "status": "RESOLVED (policy F-24)", "text": "Two tables: stated and effective."},
    {"id": "A-6", "status": "RESOLVED (policy 5.1)",
     "text": "GROUP with its eig1 groupId; SINGLE_SUBJECT with the least observationId; NONE."},
    {"id": "A-7", "status": "RESOLVED (policy C-N)", "text": "N-0/N-R split NONE claims only."},
    {"id": "A-8", "status": "RESOLVED (policy F-1, F-3)",
     "text": "The selector's verified figures."},
]

ID_SHAPE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9Xx]")
BARE_ID = re.compile(r"(?<![0-9A-Za-z])[0-9]{15}[0-9Xx](?![0-9A-Za-z])")
DOI_SHAPE = re.compile(r"10\.[0-9]{3,9}/")


def privacy_guard(text, cp, holder, doi, obs_lists, *bases):
    require(ID_SHAPE.search(text) is None, "PRIVACY: an iD-shaped string")
    require(BARE_ID.search(text) is None, "PRIVACY: a bare 16-character iD")
    require(DOI_SHAPE.search(text) is None, "PRIVACY: a DOI-shaped string")
    require("crossref:" not in text, "PRIVACY: a crossref work ID")
    lower = text.lower()
    forbidden = set(cp["trackedIds"]) | set(cp["members"]) | {holder} | set(cp["anchors"]) | {doi}
    for ol in obs_lists:
        for o in ol:
            forbidden.add(o["recordId"])
            forbidden.add(o["subjectId"])
    for s in forbidden:
        require(s.lower() not in lower, "PRIVACY: a forbidden value")


# ----------------------------------------------------------------------------------------- main
def pin_text(out_bytes):
    rows = [(sha_bytes(read_bytes(TOOL_REL)), TOOL_REL)] + [(h, p) for p, h in all_pins()] + \
           [(sha_bytes(out_bytes), OUT_REL)]
    return "".join(h + "  " + p + "\n" for h, p in rows)


def main(argv):
    text = build()
    out = text.encode("ascii")
    out_path, pin_path = os.path.join(ROOT, OUT_REL), os.path.join(ROOT, PIN_REL)
    if "--write" in argv:
        if not POLICY_SHA256:
            print("REFUSED: the policy hash is PENDING; nothing is frozen before the re-reviewed "
                  "policy hash is set (record 21 section 2a)", file=sys.stderr)
            return 1
        if os.path.exists(out_path) or os.path.exists(pin_path):
            print("REFUSED: the frozen expectation exists; it is not overwritten", file=sys.stderr)
            return 1
        with open(out_path, "wb") as f:
            f.write(out)
        with open(pin_path, "wb") as f:
            f.write(pin_text(out).encode("ascii"))
        print("WROTE " + OUT_REL + " and " + PIN_REL)
        return 0
    if "--check" in argv:
        if not (os.path.exists(out_path) and os.path.exists(pin_path)):
            print("CHECK FAILED: no frozen expectation (the policy hash is " +
                  ("set" if POLICY_SHA256 else "PENDING") + ")", file=sys.stderr)
            return 1
        with open(out_path, "rb") as f:
            frozen = f.read()
        if frozen != out:
            print("CHECK FAILED: the recomputed expectation differs from " + OUT_REL,
                  file=sys.stderr)
            return 1
        with open(pin_path, "rb") as f:
            if f.read().decode("ascii") != pin_text(out):
                print("CHECK FAILED: the pin file differs (tool, inputs or output changed)",
                      file=sys.stderr)
                return 1
        print("CHECK OK: expectation byte-identical; " + str(len(all_pins()) + 2) +
              " pins match; privacy guard passed; runs=3; identities=" +
              str(len(json.loads(text)["identities"])) + " hold")
        return 0
    sys.stdout.write(text)
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main(sys.argv[1:]))
    except Refused as exc:
        print("REFUSED: " + str(exc), file=sys.stderr)
        sys.exit(2)
