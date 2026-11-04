"""Independent generator for the Phase 4D core golden files (synthetic values only).

Retained expected-value script for exact-identifier-observation-v1, exact-identifier-group-v1 and
exact-identifier-conflict-v1. It shares no code with the Scala implementation: it frames each field
as `<utf8 byte length>:<utf8 bytes>,` (domain tag first, then the scheme version `v1`), hashes with
SHA-256, keeps the first 32 hex characters for an ID and all 64 for a member digest, sorts by Python
code point order (equal to unsigned UTF-8 byte order), and writes compact JSON in the frozen field
order.

Every value is synthetic: the DBLP keys `conf/synthetic/ExactA2024` and `conf/synthetic/ExactB2024`,
`W9000000001`, the DOI `10.1234/synthetic.1`, the snapshot label, the run IDs, the policy labels and
the names are invented. `0000-0002-1825-0097` and `0000-0001-5109-3700` are ORCID's published example
iDs, used only because their check characters are known; they name nobody here. Nothing here is an
identity or a match: every record states identifier agreement or a structural inconsistency only.

Usage (from the repository root): python3 -I -B modules/core/tools/gen_exact_identifier_goldens.py \
    modules/core/src/test/resources/domain
"""
import hashlib
import json
import sys


def field(s):
    b = s.encode("utf-8")
    return str(len(b)).encode() + b":" + b + b","


def preimage(tag, fields):
    return b"".join(field(x) for x in [tag, "v1"] + fields)


def stable_id(prefix, tag, fields):
    return prefix + ":" + hashlib.sha256(preimage(tag, fields)).hexdigest()[:32]


vectors = []


def vector(name, prefix, tag, fields, full=False):
    pre = preimage(tag, fields)
    digest = hashlib.sha256(pre).hexdigest()
    value = "sha256:" + digest if full else prefix + ":" + digest[:32]
    vectors.append({
        "name": name,
        "tag": tag,
        "schemaVersion": "v1",
        "fields": fields,
        "preimage": pre.decode("utf-8"),
        "preimageHex": pre.hex(),
        "sha256": digest,
        "id": value,
    })
    return value


def compact(o):
    return json.dumps(o, separators=(",", ":"), ensure_ascii=False)


SNAP = "synthetic-snapshot-1"
DBLP_A = "conf/synthetic/ExactA2024"
DBLP_B = "conf/synthetic/ExactB2024"
OA = "W9000000001"
EXACT_RUN = "run-00112233445566778899aabbccddeeff"
DBLP_RUN = "run-a0a1a2a3a4a5a6a7a8a9aaabacadaeaf"
OA_RUN = "run-b0b1b2b3b4b5b6b7b8b9babbbcbdbebf"
ORIGIN_POLICY = "example-upstream-policy-v0"
EXACT_POLICY = "example-exact-policy-v0"
PRODUCER = "synthetic.fixture-producer"
ADA = "0000-0002-1825-0097"
OTHER = "0000-0001-5109-3700"
DOI = "10.1234/synthetic.1"

EIO_TAG = "scholarchain.exact-identifier-observation"
EIG_TAG = "scholarchain.exact-identifier-group"
EXC_TAG = "scholarchain.exact-identifier-conflict"
GROUP_MEMBERS = "scholarchain.exact-identifier-group-members"
CONFLICT_MEMBERS = "scholarchain.exact-identifier-conflict-members"
SIA_TAG = "scholarchain.source-identifier-assertion"
MNT_TAG = "scholarchain.author-mention"


def source(st, rec):
    return {"sourceType": st, "snapshot": SNAP, "recordId": rec}


def provenance(sources, pointer=None):
    return {
        "schemaVersion": "provenance-v1",
        "producer": PRODUCER,
        "sources": sources,
        "sourcesPointer": pointer,
        "runId": EXACT_RUN,
        "policyVersion": EXACT_POLICY,
        "modelVersion": None,
        "promptVersion": None,
        "textHash": None,
    }


def ns_of(st):
    return {"DBLP": "dblp", "OPENALEX": "openalex"}[st]


oa_mention = stable_id("mnt1", MNT_TAG, ["openalex:" + OA, "0", "Ada Example"])
dblp_ada = stable_id("mnt1", MNT_TAG, ["dblp:" + DBLP_A, "0", "Ada Example"])
dblp_grace = stable_id("mnt1", MNT_TAG, ["dblp:" + DBLP_A, "1", "Grace Example"])

observations = {}


def observation(name, st, rec, origin, path, ns, raw, normalized, subject_kind, subject):
    eio = vector("observation-" + name, "eio1", EIO_TAG, [st, SNAP, rec, origin, path, ns])
    sia = None
    if origin == "SOURCE_ASSERTION":
        sia = vector("assertion-" + name, "sia1", SIA_TAG, [st, SNAP, rec, path, ns])
    observations[name] = {
        "schemaVersion": "exact-identifier-observation-v1",
        "observationId": eio,
        "namespace": ns,
        "normalizedValue": normalized,
        "subjectKind": subject_kind,
        "subjectId": subject,
        "originKind": origin,
        "sourceAssertionId": sia,
        "sourcePath": path,
        "rawValue": raw,
        "originRunId": DBLP_RUN if st == "DBLP" else OA_RUN,
        "originPolicyVersion": ORIGIN_POLICY,
        "provenance": provenance([source(st, rec)]),
    }
    return observations[name]


observation("oa-orcid-observed", "OPENALEX", OA, "SOURCE_ASSERTION",
            "authorships[0].author.observed_orcids[1]", "orcid", "https://orcid.org/" + ADA, ADA,
            "MENTION", oa_mention)
observation("oa-orcid-author", "OPENALEX", OA, "SOURCE_ASSERTION",
            "authorships[0].author.orcid", "orcid", "https://orcid.org/" + OTHER, OTHER,
            "MENTION", oa_mention)
observation("dblp-a-doi", "DBLP", DBLP_A, "WORK_FIELD", "sourceUrls[0]", "doi",
            "https://doi.org/10.1234/SYNTHETIC.1", DOI, "WORK", "dblp:" + DBLP_A)
observation("dblp-b-doi", "DBLP", DBLP_B, "WORK_FIELD", "sourceUrls[0]", "doi",
            "https://doi.org/10.1234/SYNTHETIC.1", DOI, "WORK", "dblp:" + DBLP_B)
observation("oa-doi", "OPENALEX", OA, "SOURCE_ASSERTION", "doi", "doi",
            "https://doi.org/" + DOI, DOI, "WORK", "openalex:" + OA)
observation("oa-ids-doi", "OPENALEX", OA, "SOURCE_ASSERTION", "ids.doi", "doi",
            "https://doi.org/" + DOI, DOI, "WORK", "openalex:" + OA)
observation("dblp-a-ada", "DBLP", DBLP_A, "WORK_FIELD", "authors[0].sourceAuthorIds[0]",
            "orcid", ADA, ADA, "MENTION", dblp_ada)
observation("dblp-a-grace", "DBLP", DBLP_A, "WORK_FIELD", "authors[1].sourceAuthorIds[0]",
            "orcid", ADA, ADA, "MENTION", dblp_grace)


def src_key(s):
    return (s["sourceType"], s["snapshot"], s["recordId"])


def group(name, members, limit):
    obs = sorted((observations[m] for m in members), key=lambda o: o["observationId"])
    ids = [o["observationId"] for o in obs]
    digest = vector("group-digest-" + name, "", GROUP_MEMBERS, ids, full=True)
    first = obs[0]
    gid = vector("group-" + name, "eig1", EIG_TAG,
                 [first["namespace"], first["normalizedValue"], str(len(obs)), digest])
    over = len(obs) > limit
    sources = sorted({src_key(o["provenance"]["sources"][0]) for o in obs})
    return {
        "schemaVersion": "exact-identifier-group-v1",
        "groupId": gid,
        "namespace": first["namespace"],
        "normalizedValue": first["normalizedValue"],
        "subjectKind": first["subjectKind"],
        "memberCount": len(obs),
        "subjectCount": len({o["subjectId"] for o in obs}),
        "memberLimit": limit,
        "oversize": over,
        "memberDigest": digest,
        "members": [] if over else [{
            "observationId": o["observationId"],
            "source": o["provenance"]["sources"][0],
            "subjectId": o["subjectId"],
            "sourcePath": o["sourcePath"],
        } for o in obs],
        "provenance": provenance(
            [] if over else [{"sourceType": a, "snapshot": b, "recordId": c} for a, b, c in sources],
            "observations-by-group:" + gid if over else None),
    }


def conflict(name, kind, members, limit):
    obs = sorted((observations[m] for m in members), key=lambda o: o["observationId"])
    ids = [o["observationId"] for o in obs]
    first = obs[0]
    st = first["provenance"]["sources"][0]["sourceType"]
    subjects = sorted({o["subjectId"] for o in obs})
    values = sorted({o["normalizedValue"] for o in obs})
    records = sorted({o["provenance"]["sources"][0]["recordId"] for o in obs})
    if kind == "MULTIPLE_VALUES_ON_SUBJECT":
        record_id, subject_id, value = records[0], subjects[0], None
    elif kind == "KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT":
        record_id, subject_id, value = None, None, values[0]
    else:
        record_id, subject_id, value = records[0], None, values[0]
    digest = vector("conflict-digest-" + name, "", CONFLICT_MEMBERS, ids, full=True)
    cid = vector("conflict-" + name, "exc1", EXC_TAG,
                 [kind, first["namespace"], st, SNAP, record_id or "", subject_id or "",
                  value or "", str(len(obs)), digest])
    over = len(obs) > limit
    sources = [{"sourceType": st, "snapshot": SNAP, "recordId": r} for r in records]
    return {
        "schemaVersion": "exact-identifier-conflict-v1",
        "conflictId": cid,
        "kind": kind,
        "namespace": first["namespace"],
        "subjectKind": first["subjectKind"],
        "sourceType": st,
        "snapshot": SNAP,
        "recordId": record_id,
        "subjectId": subject_id,
        "normalizedValue": value,
        "observationCount": len(obs),
        "subjectCount": len(subjects),
        "recordCount": len(records),
        "valueCount": len(values),
        "memberLimit": limit,
        "oversize": over,
        "memberDigest": digest,
        "observationIds": [] if over else ids,
        "subjectIds": [] if over else subjects,
        "normalizedValues": [] if over else values,
        "provenance": provenance([] if over else sources,
                                 "observations-by-conflict:" + cid if over else None),
    }


doi_members = ["dblp-a-doi", "oa-doi", "oa-ids-doi"]
goldens = {
    "exact-identifier-observation-assertion": observations["oa-orcid-observed"],
    "exact-identifier-observation-work-field": observations["dblp-a-doi"],
    "exact-identifier-group": group("doi-inline", doi_members, 4),
    "exact-identifier-group-oversize": group("doi-oversize", doi_members, 2),
    "exact-identifier-conflict-multiple-values": conflict(
        "multiple-values", "MULTIPLE_VALUES_ON_SUBJECT", ["oa-orcid-observed", "oa-orcid-author"], 4),
    "exact-identifier-conflict-records": conflict(
        "records", "KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT", ["dblp-a-doi", "dblp-b-doi"], 4),
    "exact-identifier-conflict-subjects": conflict(
        "subjects", "KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD", ["dblp-a-ada", "dblp-a-grace"], 4),
}

out = sys.argv[1]
for name, value in goldens.items():
    with open(out + "/" + name + ".synthetic.golden.json", "x", encoding="utf-8",
              newline="\n") as f:
        f.write(compact(value) + "\n")
with open(out + "/exact-identifier-id-vectors.synthetic.json", "x", encoding="utf-8",
          newline="\n") as f:
    f.write(json.dumps({"synthetic": True, "vectors": vectors}, indent=1, ensure_ascii=False) + "\n")
for m in (oa_mention, dblp_ada, dblp_grace):
    print("mention", m)
for v in vectors:
    print(v["name"], v["id"])
