"""Independent generator for the Phase 4C core golden files (synthetic values only).

Retained expected-value script for source-identifier-assertion-v1 and source-association-v1. It
shares no code with the Scala implementation: it frames each field as
`<utf8 byte length>:<utf8 bytes>,` (domain tag first, then the scheme version `v1`), hashes with
SHA-256 and keeps the first 32 hex characters, then writes compact JSON in the frozen field order.

Every value is synthetic: `W9000000001`, `I9000000001`, `T9000000001`, the snapshot labels and the
names are invented. `0000-0002-1825-0097` is ORCID's published example iD, used only because its
check character is known; it names nobody here.

Usage (from the repository root): python3 -I modules/core/tools/gen_source_assertion_goldens.py \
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


def vector(name, prefix, tag, fields):
    pre = preimage(tag, fields)
    digest = hashlib.sha256(pre).hexdigest()
    return {
        "name": name,
        "tag": tag,
        "schemaVersion": "v1",
        "fields": fields,
        "preimage": pre.decode("utf-8"),
        "preimageHex": pre.hex(),
        "sha256": digest,
        "id": prefix + ":" + digest[:32],
    }


def compact(o):
    return json.dumps(o, separators=(",", ":"), ensure_ascii=False)


SNAP = "synthetic-snapshot-1"
REC = "W9000000001"
WORK = "openalex:" + REC
RUN = "run-00112233445566778899aabbccddeeff"
SIA_TAG = "scholarchain.source-identifier-assertion"
SAS_TAG = "scholarchain.source-association"

mention = stable_id("mnt1", "scholarchain.author-mention", [WORK, "0", "Ada Example"])

provenance = {
    "schemaVersion": "provenance-v1",
    "producer": "synthetic.fixture-producer",
    "sources": [{"sourceType": "OPENALEX", "snapshot": SNAP, "recordId": REC}],
    "sourcesPointer": None,
    "runId": RUN,
    "policyVersion": "example-policy-v0",
    "modelVersion": None,
    "promptVersion": None,
    "textHash": None,
}

vectors = [
    vector("source-identifier-assertion-orcid", "sia1", SIA_TAG,
           ["OPENALEX", SNAP, REC, "authorships[0].author.observed_orcids[1]", "orcid"]),
    vector("source-identifier-assertion-mag", "sia1", SIA_TAG,
           ["OPENALEX", SNAP, REC, "ids.mag", "mag"]),
    vector("source-identifier-assertion-other-snapshot", "sia1", SIA_TAG,
           ["OPENALEX", "synthetic-snapshot-2", REC, "ids.mag", "mag"]),
    vector("source-identifier-assertion-other-path", "sia1", SIA_TAG,
           ["OPENALEX", SNAP, REC, "authorships[0].author.orcid", "orcid"]),
    vector("source-association-work-topic", "sas1", SAS_TAG,
           ["OPENALEX", SNAP, REC, "topics[0]", "WORK_TOPIC"]),
    vector("source-association-mention-institution", "sas1", SAS_TAG,
           ["OPENALEX", SNAP, REC, "authorships[0].institutions[0]", "MENTION_INSTITUTION"]),
    vector("source-association-multibyte-snapshot", "sas1", SAS_TAG,
           ["OPENALEX", "snapshot-～\U0001F600", REC, "primary_topic", "WORK_PRIMARY_TOPIC"]),
    vector("mention-openalex-sample", "mnt1", "scholarchain.author-mention",
           [WORK, "0", "Ada Example"]),
]
by_name = {v["name"]: v["id"] for v in vectors}


def record(version, body):
    out = {"schemaVersion": version}
    out.update(body)
    return out


goldens = {
    "source-identifier-assertion": record("source-identifier-assertion-v1", {
        "assertionId": by_name["source-identifier-assertion-orcid"],
        "subjectKind": "MENTION",
        "subjectId": mention,
        "namespace": "orcid",
        "sourcePath": "authorships[0].author.observed_orcids[1]",
        "rawValue": "https://orcid.org/0000-0002-1825-0097",
        "normalizedValue": "0000-0002-1825-0097",
        "provenance": provenance,
    }),
    "source-identifier-assertion-unnormalized": record("source-identifier-assertion-v1", {
        "assertionId": by_name["source-identifier-assertion-mag"],
        "subjectKind": "WORK",
        "subjectId": WORK,
        "namespace": "mag",
        "sourcePath": "ids.mag",
        "rawValue": "9000000001",
        "normalizedValue": None,
        "provenance": provenance,
    }),
    "source-association": record("source-association-v1", {
        "associationId": by_name["source-association-work-topic"],
        "kind": "WORK_TOPIC",
        "fromId": WORK,
        "toId": "openalex:T9000000001",
        "sourcePath": "topics[0]",
        "sourceIndex": 0,
        "score": "1.0",
        "provenance": provenance,
    }),
    "source-association-mention-institution": record("source-association-v1", {
        "associationId": by_name["source-association-mention-institution"],
        "kind": "MENTION_INSTITUTION",
        "fromId": mention,
        "toId": "openalex:I9000000001",
        "sourcePath": "authorships[0].institutions[0]",
        "sourceIndex": 0,
        "score": None,
        "provenance": provenance,
    }),
}

out = sys.argv[1]
for name, value in goldens.items():
    path = out + "/" + name + ".synthetic.golden.json"
    with open(path, "x", encoding="utf-8", newline="\n") as f:
        f.write(compact(value) + "\n")
with open(out + "/source-assertion-id-vectors.synthetic.json", "x", encoding="utf-8",
          newline="\n") as f:
    f.write(json.dumps({"synthetic": True, "vectors": vectors}, indent=1, ensure_ascii=False) + "\n")
print("mention", mention)
for v in vectors:
    print(v["name"], v["id"])
