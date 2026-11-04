#!/usr/bin/env python3
"""Expected J03/J04 demonstration values for the two tracked real samples
(test-engineer, work order 4D-TEST-ADVERSARIAL-1).

Run from the repository root as:

    python3 -I -B tests/adversarial/hadoop/tools/expected_identifier_demo.py \
        [--dblp-snapshot L] [--source-snapshot L] [--identifier-snapshot L] [--dblp-policy P]
        [--check]

Never import this file; -B keeps the interpreter from writing __pycache__. Standard library only
(hashlib, json, os, re, sys, unicodedata, xml.etree.ElementTree). It reads
datasets/samples/dblp-real/dblp-real-sample.xml and
datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl and, with the default labels,
writes tests/adversarial/hadoop/src/test/resources/expected/identifier-demo.expected.json. With other
labels it prints the document to stdout instead, so observation, group and conflict IDs can be
recomputed for any upstream snapshot labels. It runs no Hadoop and reads nothing under modules/.

It is a second implementation of:
  - J01 field assembly (phase-4b2 01-frozen-design.md section 5): workId dblp:<key>; sourceUrls
    every ee and url value, exact text, document order, exact repeats removed; authors in document
    order with rawName the exact character data and sourceAuthorIds the orcid attribute verbatim;
    mentionId mnt1:H(workId, position, rawName); doi by R3;
  - J02's assertion visit (phase-4c 08 section 3 and 11), copied from test-engineer's own
    tests/adversarial/hadoop/tools/expected_openalex_demo.py so that this script stands alone;
  - J03 and J04 (phase-4d 08 sections 1 and 3, 10 N1 to N5 and N8, 11 C1 to C3 and H1, 16 K1):
    eligibility, the eio1/eig1/exc1 formulas, the member digests, the three conflict kinds with the
    per-kind counts of 10 N2, the counter catalog of 10 N5, the link split of 10 N4.

Where the design leaves a value open (for example the exact meaning of SUBJECT_KEYS, or which
stats lines J04 writes), the reading used is listed under "interpretations", so a disagreement can
be judged against the text. Run IDs are not known in advance: the record texts below hold the
placeholders <ID_RUN>, <DBLP_RUN> and <SOURCE_RUN>, which a comparison substitutes.

With --check the script regenerates the default document in memory and exits 1 if the committed
file differs.

--dblp-policy P (work order 4F-TEST-4, phase-4f 24 A-11) sets the J01 label that the DBLP
observations carry as originPolicyVersion; the default is DBLP_POLICY, the frozen v2 label of
phase-4f 22 s4. Any other value counts as a non-default label: the document goes to stdout, and
--check refuses it. With --dblp-policy dblp-slice-v1 the output is the pre-4F document.
"""
import hashlib
import json
import os
import re
import sys
import unicodedata
import xml.etree.ElementTree as ET

DBLP_INPUT = "datasets/samples/dblp-real/dblp-real-sample.xml"
OA_INPUT = "datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl"
OUT = "tests/adversarial/hadoop/src/test/resources/expected/identifier-demo.expected.json"
DEFAULT_DBLP_SNAPSHOT = "adv-dblp-real-demo"
DEFAULT_SOURCE_SNAPSHOT = "adv-openalex-real-demo"
MAX_TOKEN = 512
OPENALEX_URL = "https://openalex.org/"
ORCID_URL = "https://orcid.org/"
ID_RUN = "<ID_RUN>"
DBLP_RUN = "<DBLP_RUN>"
SOURCE_RUN = "<SOURCE_RUN>"
J03 = "ExactIdentifierIndexJob"
J04 = "ExactIdentifierJoinJob"
EXACT_POLICY = "exact-identifier-v1"
DBLP_POLICY = "dblp-slice-v2"
OA_POLICY = "openalex-slice-v1"
INDEXABLE = ["doi", "openalex-work", "orcid", "openalex-author"]
NAMESPACES = ["doi", "openalex-work", "mag", "pmid", "pmcid", "openalex-ids-other",
              "openalex-author", "orcid", "openalex-institution", "ror", "openalex-topic"]
PRIMARY = {"doi": "WORK", "openalex-work": "WORK", "orcid": "MENTION", "openalex-author": "MENTION"}
KINDS = ["MULTIPLE_VALUES_ON_SUBJECT", "KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT",
         "KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD"]

# ---- IdHash framing ------------------------------------------------------------------------------


def field(s):
    b = s.encode("utf-8")
    return str(len(b)).encode("ascii") + b":" + b + b","


def preimage(tag, fields):
    return b"".join(field(x) for x in [tag, "v1"] + list(fields))


def hashed(prefix, tag, fields):
    return prefix + ":" + hashlib.sha256(preimage(tag, fields)).hexdigest()[:32]


def assertion_id(snapshot, record, path, namespace):
    return hashed("sia1", "scholarchain.source-identifier-assertion",
                  ["OPENALEX", snapshot, record, path, namespace])


def mention_id(work_id, position, raw_name):
    return hashed("mnt1", "scholarchain.author-mention", [work_id, str(position), raw_name])


def observation_id(source_type, snapshot, record, origin, path, namespace):
    return hashed("eio1", "scholarchain.exact-identifier-observation",
                  [source_type, snapshot, record, origin, path, namespace])


def utf8_sorted(values):
    return sorted(values, key=lambda s: s.encode("utf-8"))


def member_digest(tag, ids):
    return "sha256:" + hashlib.sha256(preimage(tag, utf8_sorted(set(ids)))).hexdigest()


def group_id(namespace, value, count, digest):
    return hashed("eig1", "scholarchain.exact-identifier-group",
                  [namespace, value, str(count), digest])


def conflict_id(kind, namespace, source_type, snapshot, record, subject, value, count, digest):
    return hashed("exc1", "scholarchain.exact-identifier-conflict",
                  [kind, namespace, source_type, snapshot, record or "", subject or "",
                   value or "", str(count), digest])


# ---- code point sets and normalization (as expected_openalex_demo.py) ----------------------------

WHITESPACE_SET = frozenset(
    [0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x20, 0x85, 0xA0, 0x1680] + list(range(0x2000, 0x200B))
    + [0x2028, 0x2029, 0x202F, 0x205F, 0x3000])
JAVA_SPACE_LIKE = frozenset(
    list(range(0x09, 0x0E)) + list(range(0x1C, 0x21)) + [0xA0, 0x1680]
    + list(range(0x2000, 0x200B)) + [0x2028, 0x2029, 0x202F, 0x205F, 0x3000])


def is_iso_control(cp):
    return cp <= 0x1F or 0x7F <= cp <= 0x9F


def is_blank(s):
    return all(ord(c) in JAVA_SPACE_LIKE for c in s)


def is_token(s):
    return (0 < len(s) <= MAX_TOKEN
            and not any(ord(c) in JAVA_SPACE_LIKE or is_iso_control(ord(c)) for c in s))


def trim(s):
    a, b = 0, len(s)
    while a < b and ord(s[a]) in WHITESPACE_SET:
        a += 1
    while b > a and ord(s[b - 1]) in WHITESPACE_SET:
        b -= 1
    return s[a:b]


def nfc(s):
    return unicodedata.normalize("NFC", s)


def lexical_doi(s):
    """None for a Left, else (normalized, shaped)."""
    trimmed = trim(nfc(s))
    if not is_token(trimmed):
        return None
    body = trimmed
    for prefix in ["https://doi.org/", "http://doi.org/", "https://dx.doi.org/",
                   "http://dx.doi.org/", "doi:"]:
        if "".join(chr(ord(c) + 32) if "A" <= c <= "Z" else c for c in trimmed[:len(prefix)]) == prefix:
            body = trimmed[len(prefix):]
            break
    n = nfc(body.lower())
    if n == "":
        return None
    rest = n[3:] if n.startswith("10.") else None
    shaped = rest is not None and 1 <= rest.find("/") < len(rest) - 1
    return n, shaped


_ORCID = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]", re.ASCII)


def orcid_valid(t):
    if not _ORCID.fullmatch(t):
        return False
    total = 0
    for i, c in enumerate(t.replace("-", "")):
        total += (10 if c == "X" else ord(c) - 48) * (2 ** (15 - i))
    return total % 11 == 1


def letter_digits(letter, s):
    return len(s) >= 2 and s[0] == letter and all("0" <= c <= "9" for c in s[1:])


def strip_url(raw):
    return raw[len(OPENALEX_URL):] if raw.startswith(OPENALEX_URL) else raw


def normalize(namespace, raw):
    if namespace == "doi":
        r = lexical_doi(raw)
        out = r[0] if r and r[1] else None
    elif namespace == "orcid":
        bare = raw[len(ORCID_URL):] if raw.startswith(ORCID_URL) else raw
        out = bare if orcid_valid(bare) else None
    elif namespace == "openalex-author":
        bare = strip_url(raw)
        out = bare if (letter_digits("A", bare) and bare not in ("A9999999999", "A5317838346")
                       and len(bare) <= MAX_TOKEN) else None
    elif namespace in ("openalex-work", "openalex-institution", "openalex-topic"):
        bare = strip_url(raw)
        letter = {"openalex-work": "W", "openalex-institution": "I", "openalex-topic": "T"}[namespace]
        out = bare if letter_digits(letter, bare) and len(bare) <= MAX_TOKEN else None
    else:
        out = None
    return out if out is not None and is_token(out) else None


def counter_name(namespace):
    return namespace.upper().replace("-", "_")


# ---- J02 assertion visit (copied from expected_openalex_demo.py, assertions only) ---------------


class Num(str):
    """The exact text of a JSON number."""


def parse_line(text):
    def pairs(items):
        keys = [k for k, _ in items]
        if len(keys) != len(set(keys)):
            raise ValueError("duplicate key")
        return dict(items)
    return json.loads(text, object_pairs_hook=pairs, parse_float=Num, parse_int=Num)


NAMED_IDS = {"openalex": "openalex-work", "doi": "doi", "mag": "mag", "pmid": "pmid",
             "pmcid": "pmcid"}


def id_state(obj, key):
    if key not in obj:
        return "missing"
    v = obj[key]
    if v is None:
        return "null"
    assert isinstance(v, str) and not isinstance(v, Num), (key, v)
    return "blank" if is_blank(v) else v


def present(state):
    return state not in ("missing", "null", "blank")


def openalex_assertions(rec, snapshot):
    """The J02 assertions of one OpenAlex work, in visit order."""
    bare_w = normalize("openalex-work", rec["id"])
    assert bare_w is not None
    work_id = "openalex:" + bare_w
    out = []

    def assertion(kind, subject, namespace, path, raw):
        out.append({"recordId": bare_w, "assertionId": assertion_id(snapshot, bare_w, path, namespace),
                    "subjectKind": kind, "subjectId": subject, "namespace": namespace,
                    "sourcePath": path, "rawValue": raw,
                    "normalizedValue": normalize(namespace, raw)})

    assertion("WORK", work_id, "openalex-work", "id", rec["id"])
    ids = rec.get("ids") or {}
    for key in ids:
        st = id_state(ids, key)
        if present(st):
            assertion("WORK", work_id, NAMED_IDS.get(key, "openalex-ids-other"), "ids." + key, st)
    st = id_state(rec, "doi")
    if present(st):
        assertion("WORK", work_id, "doi", "doi", st)
    for i, a in enumerate(rec.get("authorships") or []):
        mid = mention_id(work_id, i, a["raw_author_name"])
        base = "authorships[%d]" % i
        author = a.get("author")
        if author is not None:
            st = id_state(author, "id")
            if present(st):
                assertion("MENTION", mid, "openalex-author", base + ".author.id", st)
            st = id_state(author, "orcid")
            if present(st):
                assertion("MENTION", mid, "orcid", base + ".author.orcid", st)
            for m, value in enumerate(author.get("observed_orcids") or []):
                if value is not None and not is_blank(value):
                    assertion("MENTION", mid, "orcid", base + ".author.observed_orcids[%d]" % m, value)
        st = id_state(a, "raw_orcid")
        if present(st):
            assertion("MENTION", mid, "orcid", base + ".raw_orcid", st)
        for j, inst in enumerate(a.get("institutions") or []):
            if inst is None:
                continue
            ipath = base + ".institutions[%d]" % j
            st = id_state(inst, "id")
            inst_id = None
            if present(st):
                n = normalize("openalex-institution", st)
                if n is None:
                    assertion("MENTION", mid, "openalex-institution", ipath + ".id", st)
                else:
                    inst_id = "openalex:" + n
                    assertion("INSTITUTION", inst_id, "openalex-institution", ipath + ".id", st)
            st = id_state(inst, "ror")
            if present(st):
                assertion("INSTITUTION" if inst_id else "MENTION", inst_id or mid, "ror",
                          ipath + ".ror", st)

    def topic(t, path):
        st = id_state(t, "id")
        if present(st):
            n = normalize("openalex-topic", st)
            if n is None:
                assertion("WORK", work_id, "openalex-topic", path + ".id", st)
            else:
                assertion("TOPIC", "openalex:" + n, "openalex-topic", path + ".id", st)

    if rec.get("primary_topic") is not None:
        topic(rec["primary_topic"], "primary_topic")
    for k, t in enumerate(rec.get("topics") or []):
        if t is not None:
            topic(t, "topics[%d]" % k)
    return out


# ---- J01 field assembly (phase-4b2 01 section 5) -------------------------------------------------


def dblp_works(data):
    root = ET.fromstring(data)
    works = []
    for rec in root:
        assert rec.tag == "inproceedings", rec.tag
        key = rec.attrib["key"]
        work_id = "dblp:" + key
        urls, authors = [], []
        for child in rec:
            if child.tag in ("ee", "url"):
                text = "".join(child.itertext())
                if text not in urls:
                    urls.append(text)
            elif child.tag == "author":
                raw = "".join(child.itertext())
                ids = [child.attrib["orcid"]] if "orcid" in child.attrib else []
                authors.append({"rawName": raw, "sourceAuthorIds": ids,
                                "mentionId": mention_id(work_id, len(authors), raw)})
        shaped = {r[0] for r in (lexical_doi(u) for u in urls) if r is not None and r[1]}
        doi = next(iter(shaped)) if len(shaped) == 1 and is_token(next(iter(shaped))) else None
        works.append({"recordId": key, "workId": work_id, "sourceUrls": urls, "authors": authors,
                      "doi": doi})
    return works


# ---- J03 --------------------------------------------------------------------------------------


def provenance(sources, pointer=None, run=ID_RUN, producer=J03):
    return {"schemaVersion": "provenance-v1", "producer": producer,
            "sources": [{"sourceType": t, "snapshot": s, "recordId": r} for t, s, r in sources],
            "sourcesPointer": pointer, "runId": run, "policyVersion": EXACT_POLICY,
            "modelVersion": None, "promptVersion": None, "textHash": None}


def observation(source_type, snapshot, record, origin, namespace, path, raw, subject, sia,
                origin_run, origin_policy):
    norm = normalize(namespace, raw)
    assert norm is not None and namespace in INDEXABLE
    oid = observation_id(source_type, snapshot, record, origin, path, namespace)
    text = {"schemaVersion": "exact-identifier-observation-v1", "observationId": oid,
            "namespace": namespace, "normalizedValue": norm, "subjectKind": PRIMARY[namespace],
            "subjectId": subject, "originKind": origin, "sourceAssertionId": sia,
            "sourcePath": path, "rawValue": raw, "originRunId": origin_run,
            "originPolicyVersion": origin_policy,
            "provenance": provenance([(source_type, snapshot, record)])}
    return {"observationId": oid, "namespace": namespace, "normalizedValue": norm,
            "subjectId": subject, "sourceType": source_type, "snapshot": snapshot,
            "recordId": record, "originKind": origin, "sourcePath": path, "record": text}


def compute(dblp_data, oa_data, dblp_snap, source_snap, identifier_snap):
    counters = {}

    def add(name, n=1):
        counters[name] = counters.get(name, 0) + n

    observations = []
    works = dblp_works(dblp_data)
    mentions_seen = 0
    for w in works:
        work_obs = 0
        for j, url in enumerate(w["sourceUrls"]):
            add("DBLP_LINKS_INSPECTED")
            if normalize("doi", url) is not None:
                observations.append(observation("DBLP", dblp_snap, w["recordId"], "WORK_FIELD",
                                                "doi", "sourceUrls[%d]" % j, url, w["workId"],
                                                None, DBLP_RUN, DBLP_POLICY))
                work_obs += 1
            else:
                r = lexical_doi(url)
                add("NOT_NORMALIZED_DOI" if r is not None and r[1] else "DBLP_LINKS_NOT_DOI")
        keys = {normalize("doi", u) for u in w["sourceUrls"]} - {None}
        # 08 section 2 M1, one way: doi Some(d) => keys == {d}; >= 2 keys => doi None.
        assert (w["doi"] is None or keys == {w["doi"]}) and (len(keys) < 2 or w["doi"] is None)
        if work_obs == 0:
            add("MISSING_KEY")
        for i, a in enumerate(w["authors"]):
            mentions_seen += 1
            seen = 0
            for k, v in enumerate(a["sourceAuthorIds"]):
                if normalize("orcid", v) is not None:
                    observations.append(observation(
                        "DBLP", dblp_snap, w["recordId"], "WORK_FIELD", "orcid",
                        "authors[%d].sourceAuthorIds[%d]" % (i, k), v, a["mentionId"], None,
                        DBLP_RUN, DBLP_POLICY))
                    seen += 1
                else:
                    add("NOT_NORMALIZED_ORCID")
            if seen == 0:
                add("MENTIONS_WITHOUT_IDENTIFIER")

    assert oa_data.endswith(b"\n")
    oa_lines = oa_data[:-1].split(b"\n")
    assertions = []
    for line in oa_lines:
        assertions += openalex_assertions(parse_line(line.decode("utf-8")), source_snap)
    for a in assertions:
        ns = a["namespace"]
        if a["normalizedValue"] is None:
            add("NOT_NORMALIZED_" + counter_name(ns))
        elif ns not in INDEXABLE:
            add("NOT_INDEXED_" + counter_name(ns))
        else:
            assert a["subjectKind"] == PRIMARY[ns]
            observations.append(observation("OPENALEX", source_snap, a["recordId"],
                                            "SOURCE_ASSERTION", ns, a["sourcePath"], a["rawValue"],
                                            a["subjectId"], a["assertionId"], SOURCE_RUN,
                                            OA_POLICY))
    ids = [o["observationId"] for o in observations]
    assert len(set(ids)) == len(ids), "an observation ID collision in the samples"
    for ns in INDEXABLE:
        counters["OBSERVATIONS_" + counter_name(ns)] = sum(1 for o in observations
                                                          if o["namespace"] == ns)
    j03 = {"INPUT": len(works) + len(assertions), "ACCEPTED": len(works) + len(assertions),
           "REJECTED": 0, "MISSING_KEY": counters.get("MISSING_KEY", 0), "SCHEMA_FAILURE": 0,
           "INPUT_DBLP_WORKS": len(works), "INPUT_SOURCE_ASSERTIONS": len(assertions),
           "DBLP_MENTIONS_SEEN": mentions_seen,
           "MENTIONS_WITHOUT_IDENTIFIER": counters.get("MENTIONS_WITHOUT_IDENTIFIER", 0),
           "DBLP_LINKS_INSPECTED": counters.get("DBLP_LINKS_INSPECTED", 0),
           "DBLP_LINKS_NOT_DOI": counters.get("DBLP_LINKS_NOT_DOI", 0),
           "REJECT_TOO_MANY_OBSERVATIONS": 0, "PUBLISHED_OBSERVATIONS": len(observations),
           "IDENTICAL_REPEAT": 0}
    for ns in INDEXABLE:
        j03["OBSERVATIONS_" + counter_name(ns)] = counters["OBSERVATIONS_" + counter_name(ns)]
    for ns in NAMESPACES:
        j03["NOT_NORMALIZED_" + counter_name(ns)] = counters.get("NOT_NORMALIZED_" + counter_name(ns), 0)
        if ns not in INDEXABLE:
            j03["NOT_INDEXED_" + counter_name(ns)] = counters.get("NOT_INDEXED_" + counter_name(ns), 0)

    # ---- J04 ----------------------------------------------------------------------------------
    keys = {}
    for o in observations:
        keys.setdefault((o["namespace"], o["normalizedValue"]), []).append(o)
    groups, single, value_keys, keys_ge2 = [], 0, len(keys), 0
    for (ns, value), members in sorted(keys.items(), key=lambda kv: (kv[0][0], kv[0][1].encode())):
        if len(members) >= 2:
            keys_ge2 += 1
        subjects = {m["subjectId"] for m in members}
        if len(subjects) < 2:
            single += 1
            continue
        ordered = sorted(members, key=lambda m: m["observationId"])
        digest = member_digest("scholarchain.exact-identifier-group-members",
                               [m["observationId"] for m in ordered])
        gid = group_id(ns, value, len(ordered), digest)
        srcs = sorted({(m["sourceType"], m["snapshot"], m["recordId"]) for m in ordered},
                      key=lambda s: tuple(x.encode() for x in s))
        record = {"schemaVersion": "exact-identifier-group-v1", "groupId": gid, "namespace": ns,
                  "normalizedValue": value, "subjectKind": PRIMARY[ns],
                  "memberCount": len(ordered), "subjectCount": len(subjects),
                  "memberLimit": 1024, "oversize": False, "memberDigest": digest,
                  "members": [{"observationId": m["observationId"],
                               "source": {"sourceType": m["sourceType"], "snapshot": m["snapshot"],
                                          "recordId": m["recordId"]},
                               "subjectId": m["subjectId"], "sourcePath": m["sourcePath"]}
                              for m in ordered],
                  "provenance": provenance(srcs, producer=J04)}
        groups.append({"groupId": gid, "namespace": ns, "normalizedValue": value,
                       "memberCount": len(ordered), "subjectCount": len(subjects),
                       "crossSource": len({m["sourceType"] for m in ordered}) >= 2,
                       "members": [[m["sourceType"], m["recordId"], m["subjectId"], m["sourcePath"]]
                                   for m in ordered],
                       "record": record})

    conflicts = []

    def conflict(kind, ns, st, snap, members, record_id, subject_id, value):
        ids = utf8_sorted({m["observationId"] for m in members})
        subjects = utf8_sorted({m["subjectId"] for m in members})
        values = utf8_sorted({m["normalizedValue"] for m in members})
        records = utf8_sorted({m["recordId"] for m in members})
        digest = member_digest("scholarchain.exact-identifier-conflict-members", ids)
        cid = conflict_id(kind, ns, st, snap, record_id, subject_id, value, len(ids), digest)
        srcs = [(st, snap, r) for r in records]
        record = {"schemaVersion": "exact-identifier-conflict-v1", "conflictId": cid, "kind": kind,
                  "namespace": ns, "subjectKind": PRIMARY[ns], "sourceType": st, "snapshot": snap,
                  "recordId": record_id, "subjectId": subject_id, "normalizedValue": value,
                  "observationCount": len(ids), "subjectCount": len(subjects),
                  "recordCount": len(records), "valueCount": len(values), "memberLimit": 1024,
                  "oversize": False, "memberDigest": digest, "observationIds": ids,
                  "subjectIds": subjects, "normalizedValues": values,
                  "provenance": provenance(srcs, producer=J04)}
        conflicts.append({"conflictId": cid, "kind": kind, "namespace": ns, "sourceType": st,
                          "snapshot": snap, "recordId": record_id, "subjectId": subject_id,
                          "normalizedValue": value, "observationCount": len(ids),
                          "subjectCount": len(subjects), "recordCount": len(records),
                          "valueCount": len(values), "record": record})

    s_scopes, duplicate = {}, 0
    for o in observations:
        s_scopes.setdefault((o["namespace"], o["sourceType"], o["snapshot"], o["recordId"],
                             o["subjectId"]), []).append(o)
    for (ns, st, snap, rec, subj), members in sorted(s_scopes.items()):
        values = {m["normalizedValue"] for m in members}
        duplicate += len(members) - len(values)
        if len(values) >= 2:
            conflict(KINDS[0], ns, st, snap, members, rec, subj, None)
    k_scopes = {}
    for o in observations:
        if o["namespace"] in ("doi", "openalex-work"):
            k_scopes.setdefault((o["namespace"], o["normalizedValue"], o["sourceType"],
                                 o["snapshot"]), []).append(o)
    for (ns, v, st, snap), members in sorted(k_scopes.items()):
        if len({m["recordId"] for m in members}) >= 2:
            conflict(KINDS[1], ns, st, snap, members, None, None, v)
    m_scopes = {}
    for o in observations:
        if o["namespace"] in ("orcid", "openalex-author"):
            m_scopes.setdefault((o["namespace"], o["normalizedValue"], o["sourceType"],
                                 o["snapshot"], o["recordId"]), []).append(o)
    for (ns, v, st, snap, rec), members in sorted(m_scopes.items()):
        if len({m["subjectId"] for m in members}) >= 2:
            conflict(KINDS[2], ns, st, snap, members, rec, None, v)
    conflicts.sort(key=lambda c: c["conflictId"])

    j04 = {"INPUT": len(observations), "ACCEPTED": len(observations), "DUPLICATE": duplicate,
           "CONFLICT": len(conflicts), "SCHEMA_FAILURE": 0, "EMITTED_PAIR": 0,
           "VALUE_KEYS": value_keys, "SINGLE_SUBJECT_KEYS": single, "GROUPS": len(groups),
           "GROUPS_CROSS_SOURCE": sum(1 for g in groups if g["crossSource"]),
           "OVERSIZE_EXACT_GROUP": 0, "OVERSIZE_EXACT_CONFLICT": 0,
           "SUBJECT_KEYS": len(s_scopes)}
    for k in KINDS:
        j04["CONFLICTS_" + k] = sum(1 for c in conflicts if c["kind"] == k)
    line_counts = {
        J03 + "/observations": len(observations), J03 + "/rejects": 0,
        J03 + "/stats": value_keys,
        J04 + "/groups": len(groups), J04 + "/conflicts": len(conflicts),
        J04 + "/stats": keys_ge2 + len(conflicts)}
    observations.sort(key=lambda o: o["observationId"])
    groups.sort(key=lambda g: g["groupId"])
    return {
        "generator": "tests/adversarial/hadoop/tools/expected_identifier_demo.py",
        "command": "python3 -I -B tests/adversarial/hadoop/tools/expected_identifier_demo.py",
        "workOrder": "4D-TEST-ADVERSARIAL-1",
        "inputs": {
            "dblp": {"path": DBLP_INPUT, "bytes": len(dblp_data),
                     "sha256": "sha256:" + hashlib.sha256(dblp_data).hexdigest(),
                     "evidenceClass": "REAL_RESERIALIZED"},
            "openalex": {"path": OA_INPUT, "bytes": len(oa_data),
                         "sha256": "sha256:" + hashlib.sha256(oa_data).hexdigest(),
                         "lines": len(oa_lines), "evidenceClass": "REAL_API_SAMPLE"}},
        "snapshots": {"dblp": dblp_snap, "source": source_snap, "identifier": identifier_snap},
        "evidenceClass": "REAL_SAMPLE_DERIVED",
        "placeholders": {"identifierRun": ID_RUN, "dblpRun": DBLP_RUN, "sourceRun": SOURCE_RUN},
        "notLinkageYield": "the OpenAlex DOIs were allowlisted from these DBLP records, so every "
                           "agreement here holds by construction; nothing here is linkage yield, "
                           "coverage, precision or identity",
        "interpretations": [
            "SUBJECT_KEYS is read as the number of distinct (namespace, sourceType, snapshot, "
            "recordId, subjectId) scopes, the S family of JOBS.md",
            "VALUE_KEYS is the number of distinct (namespace, normalizedValue) keys",
            "J03 stats holds one line per key; J04 stats one line per key with two or more "
            "observations plus one per conflict (JOBS.md, J03 and J04 job contracts)",
            "DUPLICATE is the sum over S scopes of observations minus distinct values (10 N5)",
            "NOT_NORMALIZED_<NS> counts an assertion with no normalizedValue in any namespace; "
            "NOT_INDEXED_<NS> an assertion whose value normalizes in a non-indexable namespace",
            "every count of a namespace with no value is written as 0"],
        "counters": {J03: j03, J04: j04},
        "lineCounts": line_counts,
        "observations": [{k: o[k] for k in ("observationId", "namespace", "normalizedValue",
                                            "subjectId", "sourceType", "recordId", "originKind",
                                            "sourcePath", "record")} for o in observations],
        "groups": groups,
        "conflicts": conflicts,
    }


def render(dblp_snap, source_snap, identifier_snap):
    root = os.getcwd()
    with open(os.path.join(root, DBLP_INPUT), "rb") as fh:
        dblp_data = fh.read()
    with open(os.path.join(root, OA_INPUT), "rb") as fh:
        oa_data = fh.read()
    doc = compute(dblp_data, oa_data, dblp_snap, source_snap, identifier_snap)
    return json.dumps(doc, indent=1, ensure_ascii=True) + "\n"


def arg(name, default):
    if name in sys.argv:
        return sys.argv[sys.argv.index(name) + 1]
    return default


if __name__ == "__main__":
    dblp_snap = arg("--dblp-snapshot", DEFAULT_DBLP_SNAPSHOT)
    source_snap = arg("--source-snapshot", DEFAULT_SOURCE_SNAPSHOT)
    identifier_snap = arg("--identifier-snapshot", dblp_snap + "__" + source_snap)
    default_policy = DBLP_POLICY
    DBLP_POLICY = arg("--dblp-policy", default_policy)
    text = render(dblp_snap, source_snap, identifier_snap)
    defaults = (dblp_snap, source_snap) == (DEFAULT_DBLP_SNAPSHOT, DEFAULT_SOURCE_SNAPSHOT) and \
        identifier_snap == DEFAULT_DBLP_SNAPSHOT + "__" + DEFAULT_SOURCE_SNAPSHOT and \
        DBLP_POLICY == default_policy
    target = os.path.join(os.getcwd(), OUT)
    if "--check" in sys.argv:
        if not defaults:
            sys.stderr.write("--check compares the default labels only\n")
            sys.exit(2)
        try:
            with open(target, encoding="utf-8") as fh:
                same = fh.read() == text
        except FileNotFoundError:
            same = False
        if not same:
            sys.stderr.write("differs from regeneration: " + OUT + "\n")
            sys.exit(1)
        print("identical (1 file)")
    elif defaults:
        with open(target, "w", encoding="utf-8", newline="\n") as fh:
            fh.write(text)
        print("wrote " + target)
    else:
        sys.stdout.write(text)
