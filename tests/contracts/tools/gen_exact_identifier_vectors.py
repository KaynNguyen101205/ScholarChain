#!/usr/bin/env python3
"""Independent vectors for the C5 exact-identifier contracts (test-engineer, work order
4D-TEST-CONTRACTS-1): exact-identifier-observation-v1, exact-identifier-group-v1 and
exact-identifier-conflict-v1.

Run as:  python3 -I -B tests/contracts/tools/gen_exact_identifier_vectors.py [--check]

Never import this file: -B keeps the interpreter from writing __pycache__, and nothing imports it.
Standard library only (hashlib, json, os, re, sys, unicodedata). It is a second implementation of
the frozen Phase 4D design, read in this order with the later text winning:
docs/agent-runs/phase-04/phase-4d/03 (sections 1 to 7), 08 section 1, 10 (N1, N2, N5, N8) and the
LOW items C1 to C3 of 11. It reads nothing from modules/core, shares no code with it, and was
written without reading the domain-engineer's generator (modules/core/tools/
gen_exact_identifier_goldens.py) or its outputs. Every input is synthetic.

Rules implemented here, with their source:

  Framing (IdHash scheme v1, unchanged from 4B/4C):
      field(s) = <UTF-8 byte length>:<UTF-8 bytes>,
      H        = first 128 bits of SHA-256(field(tag) field("v1") field(input)...), 32 lowercase hex
  observationId (03 s1)   eio1:H("scholarchain.exact-identifier-observation",
                                 sourceType, snapshot, recordId, originKind, sourcePath, namespace)
  memberDigest (03 s3, 10 N1)
                          "sha256:" + hex(SHA-256(field(tag) field("v1") field(id)...)) over the
                          sorted, distinct observation IDs; tag
                          scholarchain.exact-identifier-group-members for a group and
                          scholarchain.exact-identifier-conflict-members for a conflict
  groupId (03 s3, 10 N1)  eig1:H("scholarchain.exact-identifier-group",
                                 namespace, normalizedValue, memberCount, memberDigest)
  conflictId (03 s4, 10 N1)
                          exc1:H("scholarchain.exact-identifier-conflict", kind, namespace,
                                 sourceType, snapshot, recordId|"", subjectId|"",
                                 normalizedValue|"", observationCount, memberDigest)
  sourceAssertionId       sia1 of 4C, recomputed (03 s1)
  mentionId               mnt1:H("scholarchain.author-mention", workId, position, rawName)
  eligibility (03 s1, s2) the namespace is one of doi, openalex-work, orcid, openalex-author AND
                          SourceIdentifierNormalization.normalize gives a value (the 4C rules,
                          second implementation copied from gen_source_assertion_vectors.py so
                          that this script stands alone)
  WORK_FIELD paths (03 s1) sourceUrls[j] for doi, authors[i].sourceAuthorIds[k] for orcid, with
                          the 4C SourcePath grammar; nothing else
  conflict kinds (08 s1, 10 N2) the applies table and the per-kind counts and scalars
  group/conflict lists (10 N1, N2) sorted, distinct; sources sorted by (sourceType, snapshot,
                          recordId) under unsigned UTF-8 (C3); oversize empties every list and sets
                          the pointer observations-by-group:<eig1> / observations-by-conflict:<exc1>
  provenance (03 s1, C1, C2) a policyVersion, no model or prompt version; an inline record has no
                          pointer; an observation has exactly its origin record's SourceRef
  policy label (10 N8)    exact-identifier-v1 for J03 and J04 output

Field order. 03 s1 fixes the observation wire order; 08 adds originPolicyVersion, placed here right
after originRunId (an assumption, reported). 03 gives no wire order for the group and conflict, so
their texts below use the order of the 03 field lists, and the spec compares them as JSON values,
not as bytes.

Strings that can hold odd code points are stored as space-separated UTF-16 code units in hex (the
"units" encoding). A null expected value means None or Left. With --check the script regenerates in
memory and exits 1 if the committed file differs.
"""
import hashlib
import json
import os
import re
import sys
import unicodedata

RES = os.path.normpath(os.path.join(
    os.path.dirname(os.path.abspath(__file__)),
    "..", "src", "test", "resources", "contracts",
))
OUT = "exact-identifier-vectors.independent.json"

MAX_TOKEN = 512
OBS_TAG = "scholarchain.exact-identifier-observation"
GROUP_TAG = "scholarchain.exact-identifier-group"
CONFLICT_TAG = "scholarchain.exact-identifier-conflict"
GROUP_MEMBERS_TAG = "scholarchain.exact-identifier-group-members"
CONFLICT_MEMBERS_TAG = "scholarchain.exact-identifier-conflict-members"
ASSERTION_TAG = "scholarchain.source-identifier-assertion"
MENTION_TAG = "scholarchain.author-mention"
OBS_SCHEMA = "exact-identifier-observation-v1"
GROUP_SCHEMA = "exact-identifier-group-v1"
CONFLICT_SCHEMA = "exact-identifier-conflict-v1"
ASSERTION_SCHEMA = "source-identifier-assertion-v1"
GROUP_POINTER = "observations-by-group:"
CONFLICT_POINTER = "observations-by-conflict:"

# ---- framing ------------------------------------------------------------------------------------


def field(s):
    b = s.encode("utf-8")
    return str(len(b)).encode("ascii") + b":" + b + b","


def preimage(tag, fields):
    return b"".join(field(x) for x in [tag, "v1"] + list(fields))


def hashed(prefix, tag, fields):
    pre = preimage(tag, fields)
    return pre, prefix + ":" + hashlib.sha256(pre).hexdigest()[:32]


def observation_id(source_type, snapshot, record_id, origin, path, namespace):
    return hashed("eio1", OBS_TAG, [source_type, snapshot, record_id, origin, path, namespace])


def assertion_id(source_type, snapshot, record_id, path, namespace):
    return hashed("sia1", ASSERTION_TAG, [source_type, snapshot, record_id, path, namespace])


def mention_id(work_id, position, raw_name):
    return hashed("mnt1", MENTION_TAG, [work_id, str(position), raw_name])[1]


def utf8_sorted(values):
    return sorted(values, key=lambda s: s.encode("utf-8"))


def member_digest(tag, ids):
    ordered = utf8_sorted(set(ids))
    pre = preimage(tag, ordered)
    return pre, "sha256:" + hashlib.sha256(pre).hexdigest()


def group_id(namespace, value, member_count, digest):
    return hashed("eig1", GROUP_TAG, [namespace, value, str(member_count), digest])


def conflict_id(kind, namespace, source_type, snapshot, record_id, subject_id, value, count,
                digest):
    return hashed("exc1", CONFLICT_TAG, [kind, namespace, source_type, snapshot,
                                         record_id or "", subject_id or "", value or "",
                                         str(count), digest])


# ---- code point sets and normalization (second implementation, as in 4C) ------------------------

WHITESPACE = (
    [0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x20, 0x85, 0xA0, 0x1680]
    + list(range(0x2000, 0x200B))
    + [0x2028, 0x2029, 0x202F, 0x205F, 0x3000]
)
WHITESPACE_SET = frozenset(WHITESPACE)
JAVA_SPACE_LIKE = frozenset(
    list(range(0x09, 0x0E)) + list(range(0x1C, 0x21))
    + [0xA0, 0x1680] + list(range(0x2000, 0x200B))
    + [0x2028, 0x2029, 0x202F, 0x205F, 0x3000]
)


def has_unpaired_surrogate(s):
    return any(0xD800 <= ord(c) <= 0xDFFF for c in s)


def utf16_length(s):
    return sum(2 if ord(c) > 0xFFFF else 1 for c in s)


def is_iso_control(cp):
    return cp <= 0x1F or 0x7F <= cp <= 0x9F


def is_blank(s):
    return all(ord(c) in JAVA_SPACE_LIKE for c in s)


def is_token(s):
    return (
        len(s) > 0
        and utf16_length(s) <= MAX_TOKEN
        and not has_unpaired_surrogate(s)
        and not any(ord(c) in JAVA_SPACE_LIKE or is_iso_control(ord(c)) for c in s)
    )


def nfc(s):
    return unicodedata.normalize("NFC", s)


def trim(s):
    start, end = 0, len(s)
    while start < end and ord(s[start]) in WHITESPACE_SET:
        start += 1
    while end > start and ord(s[end - 1]) in WHITESPACE_SET:
        end -= 1
    return s[start:end]


def java_trim(s):
    start, end = 0, len(s)
    while start < end and ord(s[start]) <= 0x20:
        start += 1
    while end > start and ord(s[end - 1]) <= 0x20:
        end -= 1
    return s[start:end]


def ascii_lower(s):
    return "".join(chr(ord(c) + 32) if "A" <= c <= "Z" else c for c in s)


DOI_WRAPPERS = ["https://doi.org/", "http://doi.org/", "https://dx.doi.org/", "http://dx.doi.org/",
                "doi:"]


def lexical_doi(s):
    if has_unpaired_surrogate(s):
        return None
    trimmed = trim(nfc(s))
    if not is_token(trimmed):
        return None
    body = trimmed
    for prefix in DOI_WRAPPERS:
        if ascii_lower(trimmed[:len(prefix)]) == prefix:
            body = trimmed[len(prefix):]
            break
    normalized = nfc(body.lower())
    if normalized == "":
        return None
    return normalized, has_doi_shape(normalized)


def has_doi_shape(n):
    if not n.startswith("10."):
        return False
    rest = n[3:]
    slash = rest.find("/")
    return 1 <= slash < len(rest) - 1


_ORCID_SHAPE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]", re.ASCII)


def orcid_valid(text):
    if not _ORCID_SHAPE.fullmatch(text):
        return False
    total = 0
    for i, c in enumerate(text.replace("-", "")):
        total += (10 if c == "X" else ord(c) - 48) * (2 ** (15 - i))
    return total % 11 == 1


def make_orcid(base15):
    for check in "0123456789X":
        candidate = base15 + check
        text = "-".join(candidate[i:i + 4] for i in range(0, 16, 4))
        if orcid_valid(text):
            return text
    raise AssertionError("no check character")


OPENALEX_URL = "https://openalex.org/"
ORCID_URL = "https://orcid.org/"
LETTERS = {"openalex-work": "W", "openalex-institution": "I", "openalex-topic": "T"}
AUTHOR_SENTINELS = {"A9999999999", "A5317838346"}


def letter_digits(letter, s):
    return len(s) >= 2 and s[0] == letter and all("0" <= c <= "9" for c in s[1:])


def openalex_entity(letter, raw):
    bare = raw[len(OPENALEX_URL):] if raw.startswith(OPENALEX_URL) else raw
    return bare if len(bare) <= MAX_TOKEN and letter_digits(letter, bare) else None


def openalex_author(raw):
    bare = raw[len(OPENALEX_URL):] if raw.startswith(OPENALEX_URL) else raw
    if is_blank(bare) or java_trim(bare).lower() in ("null", "deleted"):
        return None
    if len(bare) > MAX_TOKEN or bare in AUTHOR_SENTINELS:
        return None
    return bare if letter_digits("A", bare) else None


def normalize(namespace, raw):
    if namespace == "doi":
        r = lexical_doi(raw)
        result = r[0] if r is not None and r[1] else None
    elif namespace == "orcid":
        bare = raw[len(ORCID_URL):] if raw.startswith(ORCID_URL) else raw
        result = bare if orcid_valid(bare) else None
    elif namespace == "openalex-author":
        result = openalex_author(raw)
    elif namespace in LETTERS:
        result = openalex_entity(LETTERS[namespace], raw)
    elif namespace in ("mag", "pmid", "pmcid", "ror", "openalex-ids-other"):
        result = None
    else:
        raise AssertionError(namespace)
    return result if result is not None and is_token(result) else None


NAMESPACES = ["doi", "openalex-work", "mag", "pmid", "pmcid", "openalex-ids-other",
              "openalex-author", "orcid", "openalex-institution", "ror", "openalex-topic"]
INDEXABLE = ["doi", "openalex-work", "orcid", "openalex-author"]
PRIMARY = {"doi": "WORK", "openalex-work": "WORK", "mag": "WORK", "pmid": "WORK", "pmcid": "WORK",
           "openalex-ids-other": "WORK", "openalex-author": "MENTION", "orcid": "MENTION",
           "openalex-institution": "INSTITUTION", "ror": "INSTITUTION", "openalex-topic": "TOPIC"}
KINDS = ["MULTIPLE_VALUES_ON_SUBJECT", "KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT",
         "KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD"]
APPLIES = {
    "MULTIPLE_VALUES_ON_SUBJECT": set(INDEXABLE),
    "KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT": {"doi", "openalex-work"},
    "KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD": {"orcid", "openalex-author"},
}


def eligible(namespace, raw):
    return namespace in INDEXABLE and normalize(namespace, raw) is not None


# ---- SourcePath and WORK_FIELD grammar -----------------------------------------------------------

_KEY = r"[A-Za-z_][A-Za-z0-9_-]{0,63}"
_INDEX = r"(?:0|[1-9][0-9]{0,8})"
_SEGMENT = _KEY + r"(?:\[" + _INDEX + r"\])*"
_PATH = re.compile(_SEGMENT + r"(?:\." + _SEGMENT + r")*", re.ASCII)
_DOI_FIELD = re.compile(r"sourceUrls\[" + _INDEX + r"\]", re.ASCII)
_ORCID_FIELD = re.compile(r"authors\[" + _INDEX + r"\]\.sourceAuthorIds\[" + _INDEX + r"\]",
                          re.ASCII)


def path_valid(p):
    return 1 <= len(p) <= MAX_TOKEN and all(ord(c) < 128 for c in p) and _PATH.fullmatch(p) is not None


def work_field_valid(namespace, p):
    if not path_valid(p):
        return False
    if namespace == "doi":
        return _DOI_FIELD.fullmatch(p) is not None
    if namespace == "orcid":
        return _ORCID_FIELD.fullmatch(p) is not None
    return False


# ---- encoding helpers ---------------------------------------------------------------------------


def units(s):
    if s is None:
        return None
    raw = s.encode("utf-16-be", "surrogatepass")
    return " ".join(raw[i:i + 2].hex().upper() for i in range(0, len(raw), 2))


def js(s):
    # Compact JSON string. Only printable characters reach here; non-ASCII is written as is.
    assert not any(is_iso_control(ord(c)) for c in s), s
    return json.dumps(s, ensure_ascii=False)


def jopt(s):
    return "null" if s is None else js(s)


def jarr(items):
    return "[" + ",".join(items) + "]"


# ---- synthetic constants ------------------------------------------------------------------------

DBLP = "DBLP"
OPENALEX = "OPENALEX"
DBLP_SNAP = "dblp-contract-2026-11-03"
OA_SNAP = "openalex-contract-2026-11-03"
NS_OF = {DBLP: "dblp", OPENALEX: "openalex"}


def run(label):
    return "run-" + hashlib.sha256(("t1-contracts " + label).encode("ascii")).hexdigest()[:32]


RUN_J01 = run("j01")
RUN_J02 = run("j02")
RUN_J03 = run("j03")
RUN_J04 = run("j04")
DBLP_POLICY = "dblp-slice-v1"
OA_POLICY = "openalex-slice-v1"
EXACT_POLICY = "exact-identifier-v1"
J01_PRODUCER = "DblpWorksJob"
J02_PRODUCER = "SourceNormalizeJob"
J03_PRODUCER = "ExactIdentifierIndexJob"
J04_PRODUCER = "ExactIdentifierJoinJob"
SNAP_OF = {DBLP: DBLP_SNAP, OPENALEX: OA_SNAP}


def source_json(source_type, record_id):
    return ('{"sourceType":' + js(source_type) + ',"snapshot":' + js(SNAP_OF[source_type])
            + ',"recordId":' + js(record_id) + "}")


def provenance_json(producer, sources, pointer, run_id, policy):
    return ('{"schemaVersion":"provenance-v1","producer":' + js(producer)
            + ',"sources":' + jarr([source_json(t, r) for t, r in sources])
            + ',"sourcesPointer":' + jopt(pointer) + ',"runId":' + js(run_id)
            + ',"policyVersion":' + js(policy)
            + ',"modelVersion":null,"promptVersion":null,"textHash":null}')


def sort_sources(sources):
    return sorted(set(sources), key=lambda s: (s[0].encode("utf-8"), SNAP_OF[s[0]].encode("utf-8"),
                                                s[1].encode("utf-8")))


# ---- DBLP works and OpenAlex assertions (synthetic) ---------------------------------------------

ORCID_X = "0000-0002-1825-0097"          # ORCID's documented example iD
ORCID_Y = make_orcid("000000037000001")
ORCID_Z = make_orcid("000000037000002")
ORCID_E = make_orcid("000000037000003")


def dblp_work(record_id, title, urls, authors):
    work_id = "dblp:" + record_id
    out_authors = []
    for i, (name, ids) in enumerate(authors):
        out_authors.append({"rawName": name, "sourceAuthorIds": ids,
                            "mentionId": mention_id(work_id, i, name)})
    return {"recordId": record_id, "workId": work_id, "title": title, "sourceUrls": urls,
            "authors": out_authors}


DBLP_WORKS = [
    dblp_work("conf/contract/Alpha26", "Alpha contract work",
              ["https://doi.org/10.5555/Contract.Shared", "https://example.org/alpha"],
              [("Ada Contract", [ORCID_X])]),
    dblp_work("conf/contract/Beta26", "Beta contract work",
              ["https://doi.org/10.5555/b.one", "https://doi.org/10.5555/b.two",
               "https://doi.org/10.5555/B.ONE"],
              [("Ben Contract", [])]),
    dblp_work("journals/contract/Gamma26", "Gamma contract work",
              ["https://doi.org/10.5555/C.Shared", "doi:10.5555/c.shared"],
              [("Cy Contract", [])]),
    dblp_work("journals/contract/Delta26", "Delta contract work",
              ["http://dx.doi.org/10.5555/c.shared"],
              [("Di Contract", [])]),
    dblp_work("conf/contract/Eps26", "Epsilon contract work", [],
              [("Eve Contract", [ORCID_E, ORCID_URL + ORCID_E]), ("Eva Contract", [ORCID_E])]),
    dblp_work("conf/contract/Zeta26", "Zeta contract work", [],
              [("Zed Contract", [ORCID_Z, ORCID_Y])]),
]
DBLP_BY_RECORD = {w["recordId"]: w for w in DBLP_WORKS}


def oa_mention(record, position):
    return mention_id("openalex:" + record, position, "OpenAlex Author %d" % position)


# (name, recordId, subjectKind, namespace, sourcePath, rawValue)
OA_ASSERTIONS = [
    ("oa-101-doi", "W7000000101", "WORK", "doi", "doi", "https://doi.org/10.5555/CONTRACT.shared"),
    ("oa-101-ids-doi", "W7000000101", "WORK", "doi", "ids.doi",
     "https://doi.org/10.5555/CONTRACT.shared"),
    ("oa-101-work", "W7000000101", "WORK", "openalex-work", "id", OPENALEX_URL + "W7000000101"),
    ("oa-101-orcid", "W7000000101", "MENTION", "orcid", "authorships[0].author.orcid",
     ORCID_URL + ORCID_X),
    ("oa-101-author", "W7000000101", "MENTION", "openalex-author", "authorships[0].author.id",
     OPENALEX_URL + "A7000000011"),
    ("oa-800-work-id", "W800", "WORK", "openalex-work", "id", OPENALEX_URL + "W800"),
    ("oa-800-work-ids", "W800", "WORK", "openalex-work", "ids.openalex", OPENALEX_URL + "W801"),
    ("oa-102-ids-openalex", "W7000000102", "WORK", "openalex-work", "ids.openalex",
     OPENALEX_URL + "W7000000199"),
    ("oa-103-ids-openalex", "W7000000103", "WORK", "openalex-work", "ids.openalex",
     OPENALEX_URL + "W7000000199"),
    ("oa-104-author-0", "W7000000104", "MENTION", "openalex-author", "authorships[0].author.id",
     OPENALEX_URL + "A7000000022"),
    ("oa-104-author-1", "W7000000104", "MENTION", "openalex-author", "authorships[1].author.id",
     "A7000000022"),
    ("oa-105-doi", "W7000000105", "WORK", "doi", "doi", "10.5555/ａ"),
    ("oa-105-ids-doi", "W7000000105", "WORK", "doi", "ids.doi", "10.5555/\U0001d11e"),
    ("oa-106-doi-nfc", "W7000000106", "WORK", "doi", "doi", "https://doi.org/10.5555/Café"),
]


def oa_subject(record, kind, path):
    if kind == "WORK":
        return "openalex:" + record
    m = re.match(r"authorships\[([0-9]+)\]", path)
    return oa_mention(record, int(m.group(1)))


# ---- observations -------------------------------------------------------------------------------

OBS_KEYS = ["schemaVersion", "observationId", "namespace", "normalizedValue", "subjectKind",
            "subjectId", "originKind", "sourceAssertionId", "sourcePath", "rawValue", "originRunId",
            "originPolicyVersion", "provenance"]


def observation(name, source_type, record_id, origin, namespace, path, raw, subject,
                assertion=None):
    snapshot = SNAP_OF[source_type]
    assert path_valid(path)
    norm = normalize(namespace, raw)
    assert norm is not None and namespace in INDEXABLE, name
    if origin == "WORK_FIELD":
        assert work_field_valid(namespace, path), name
    _, oid = observation_id(source_type, snapshot, record_id, origin, path, namespace)
    origin_run = RUN_J01 if source_type == DBLP else RUN_J02
    origin_policy = DBLP_POLICY if source_type == DBLP else OA_POLICY
    text = (
        '{"schemaVersion":' + js(OBS_SCHEMA) + ',"observationId":' + js(oid)
        + ',"namespace":' + js(namespace) + ',"normalizedValue":' + js(norm)
        + ',"subjectKind":' + js(PRIMARY[namespace]) + ',"subjectId":' + js(subject)
        + ',"originKind":' + js(origin) + ',"sourceAssertionId":' + jopt(assertion)
        + ',"sourcePath":' + js(path) + ',"rawValue":' + js(raw)
        + ',"originRunId":' + js(origin_run) + ',"originPolicyVersion":' + js(origin_policy)
        + ',"provenance":' + provenance_json(J03_PRODUCER, [(source_type, record_id)], None,
                                             RUN_J03, EXACT_POLICY)
        + "}"
    )
    assert list(json.loads(text).keys()) == OBS_KEYS
    return {"name": name, "observationId": oid, "namespace": namespace, "normalizedValue": norm,
            "subjectId": subject, "sourceType": source_type, "snapshot": snapshot,
            "recordId": record_id, "originKind": origin, "sourcePath": path,
            "sourceAssertionId": assertion, "text": text}


def build_observations():
    out, origins = [], []
    for w in DBLP_WORKS:
        short = w["recordId"].split("/")[-1].lower()
        for j, url in enumerate(w["sourceUrls"]):
            if eligible("doi", url):
                out.append(observation("o-dblp-%s-doi-%d" % (short, j), DBLP, w["recordId"],
                                       "WORK_FIELD", "doi", "sourceUrls[%d]" % j, url,
                                       w["workId"]))
        for i, a in enumerate(w["authors"]):
            for k, v in enumerate(a["sourceAuthorIds"]):
                if eligible("orcid", v):
                    out.append(observation("o-dblp-%s-orcid-%d-%d" % (short, i, k), DBLP,
                                           w["recordId"], "WORK_FIELD", "orcid",
                                           "authors[%d].sourceAuthorIds[%d]" % (i, k), v,
                                           a["mentionId"]))
    for name, record, kind, ns, path, raw in OA_ASSERTIONS:
        subject = oa_subject(record, kind, path)
        _, sia = assertion_id(OPENALEX, OA_SNAP, record, path, ns)
        norm = normalize(ns, raw)
        atext = (
            '{"schemaVersion":' + js(ASSERTION_SCHEMA) + ',"assertionId":' + js(sia)
            + ',"subjectKind":' + js(kind) + ',"subjectId":' + js(subject)
            + ',"namespace":' + js(ns) + ',"sourcePath":' + js(path)
            + ',"rawValue":' + js(raw) + ',"normalizedValue":' + jopt(norm)
            + ',"provenance":' + provenance_json(J02_PRODUCER, [(OPENALEX, record)], None,
                                                 RUN_J02, OA_POLICY)
            + "}"
        )
        origins.append({"name": "a-" + name, "assertionId": sia, "text": atext})
        out.append(observation("o-" + name, OPENALEX, record, "SOURCE_ASSERTION", ns, path, raw,
                               subject, sia))
    return out, origins


# ---- groups and conflicts -----------------------------------------------------------------------


def group_record(name, members, limit, note):
    ns = {m["namespace"] for m in members}
    vals = {m["normalizedValue"] for m in members}
    assert len(ns) == 1 and len(vals) == 1, name
    ns, value = ns.pop(), vals.pop()
    ids = [m["observationId"] for m in members]
    assert len(set(ids)) == len(ids)
    count = len(ids)
    subjects = len({m["subjectId"] for m in members})
    assert subjects >= 2 and count >= 2, name
    _, digest = member_digest(GROUP_MEMBERS_TAG, ids)
    _, gid = group_id(ns, value, count, digest)
    oversize = count > limit
    ordered = sorted(members, key=lambda m: m["observationId"].encode("utf-8"))
    member_texts = [] if oversize else [
        '{"observationId":' + js(m["observationId"]) + ',"source":'
        + source_json(m["sourceType"], m["recordId"]) + ',"subjectId":' + js(m["subjectId"])
        + ',"sourcePath":' + js(m["sourcePath"]) + "}"
        for m in ordered
    ]
    sources = [] if oversize else sort_sources([(m["sourceType"], m["recordId"]) for m in members])
    pointer = GROUP_POINTER + gid if oversize else None
    text = (
        '{"schemaVersion":' + js(GROUP_SCHEMA) + ',"groupId":' + js(gid)
        + ',"namespace":' + js(ns) + ',"normalizedValue":' + js(value)
        + ',"subjectKind":' + js(PRIMARY[ns]) + ',"memberCount":' + str(count)
        + ',"subjectCount":' + str(subjects) + ',"memberDigest":' + js(digest)
        + ',"memberLimit":' + str(limit) + ',"oversize":' + ("true" if oversize else "false")
        + ',"members":' + jarr(member_texts)
        + ',"provenance":' + provenance_json(J04_PRODUCER, sources, pointer, RUN_J04,
                                             EXACT_POLICY)
        + "}"
    )
    json.loads(text)
    return {"name": name, "note": note, "members": [m["name"] for m in members],
            "memberOrder": [m["name"] for m in ordered], "namespace": ns,
            "normalizedValue": value, "memberCount": count, "subjectCount": subjects,
            "memberLimit": limit, "oversize": oversize, "memberDigest": digest, "groupId": gid,
            "sourcesPointer": pointer, "sources": [{"sourceType": t, "recordId": r}
                                                   for t, r in sources],
            "text": text}


def conflict_record(name, kind, members, limit, note):
    ns = {m["namespace"] for m in members}
    scope = {(m["sourceType"], m["snapshot"]) for m in members}
    assert len(ns) == 1 and len(scope) == 1, name
    ns = ns.pop()
    source_type, snapshot = scope.pop()
    assert ns in APPLIES[kind], name
    ids = [m["observationId"] for m in members]
    assert len(set(ids)) == len(ids)
    count = len(ids)
    subjects = utf8_sorted({m["subjectId"] for m in members})
    values = utf8_sorted({m["normalizedValue"] for m in members})
    records = utf8_sorted({m["recordId"] for m in members})
    sc, rc, vc = len(subjects), len(records), len(values)
    # 10 N2, per kind.
    if kind == "MULTIPLE_VALUES_ON_SUBJECT":
        assert sc == 1 and rc == 1 and vc >= 2, name
        record_id, subject_id, value = records[0], subjects[0], None
    elif kind == "KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT":
        assert vc == 1 and rc >= 2 and sc == rc, name
        record_id, subject_id, value = None, None, values[0]
    else:
        assert rc == 1 and vc == 1 and sc >= 2, name
        record_id, subject_id, value = records[0], None, values[0]
    if PRIMARY[ns] == "WORK" and subject_id is not None:
        assert subject_id == NS_OF[source_type] + ":" + record_id  # C3
    assert count >= 2
    _, digest = member_digest(CONFLICT_MEMBERS_TAG, ids)
    _, cid = conflict_id(kind, ns, source_type, snapshot, record_id, subject_id, value, count,
                         digest)
    oversize = count > limit
    sources = [] if oversize else sort_sources([(source_type, r) for r in records])
    pointer = CONFLICT_POINTER + cid if oversize else None
    list_ids = [] if oversize else utf8_sorted(ids)
    list_subjects = [] if oversize else subjects
    list_values = [] if oversize else values
    text = (
        '{"schemaVersion":' + js(CONFLICT_SCHEMA) + ',"conflictId":' + js(cid)
        + ',"kind":' + js(kind) + ',"namespace":' + js(ns)
        + ',"subjectKind":' + js(PRIMARY[ns]) + ',"sourceType":' + js(source_type)
        + ',"snapshot":' + js(snapshot) + ',"recordId":' + jopt(record_id)
        + ',"subjectId":' + jopt(subject_id) + ',"normalizedValue":' + jopt(value)
        + ',"subjectIds":' + jarr([js(s) for s in list_subjects])
        + ',"normalizedValues":' + jarr([js(v) for v in list_values])
        + ',"observationCount":' + str(count) + ',"subjectCount":' + str(sc)
        + ',"recordCount":' + str(rc) + ',"valueCount":' + str(vc)
        + ',"memberDigest":' + js(digest) + ',"memberLimit":' + str(limit)
        + ',"oversize":' + ("true" if oversize else "false")
        + ',"observationIds":' + jarr([js(i) for i in list_ids])
        + ',"provenance":' + provenance_json(J04_PRODUCER, sources, pointer, RUN_J04,
                                             EXACT_POLICY)
        + "}"
    )
    json.loads(text)
    return {"name": name, "note": note, "kind": kind, "members": [m["name"] for m in members],
            "namespace": ns, "sourceType": source_type, "snapshot": snapshot,
            "recordId": record_id, "subjectId": subject_id, "normalizedValue": value,
            "observationCount": count, "subjectCount": sc, "recordCount": rc, "valueCount": vc,
            "memberLimit": limit, "oversize": oversize, "memberDigest": digest,
            "conflictId": cid, "sourcesPointer": pointer,
            "subjectIds": [units(s) for s in subjects], "normalizedValues": [units(v) for v in values],
            "text": text}


# ---- main ---------------------------------------------------------------------------------------


def main():
    # Hand-worked checks of the second implementation against the specification text.
    assert preimage(OBS_TAG, ["DBLP", "s", "r", "WORK_FIELD", "sourceUrls[0]", "doi"]) == (
        b"41:scholarchain.exact-identifier-observation,2:v1,4:DBLP,1:s,1:r,10:WORK_FIELD,"
        b"13:sourceUrls[0],3:doi,")
    assert preimage(CONFLICT_TAG, ["K", "doi", "DBLP", "s", "", "", "v", "2", "d"]).count(b"0:,") == 2
    assert orcid_valid(ORCID_X) and not orcid_valid(ORCID_X[:-1] + "8")
    assert utf8_sorted(["10.5555/\U0001d11e", "10.5555/ａ"]) == ["10.5555/ａ",
                                                                     "10.5555/\U0001d11e"]
    # The UTF-16 order is the reverse, so a UTF-16 sort would fail this vector.
    assert sorted(["10.5555/\U0001d11e", "10.5555/ａ"],
                  key=lambda s: s.encode("utf-16-be")) == ["10.5555/\U0001d11e", "10.5555/ａ"]

    observations, origins = build_observations()
    by_name = {o["name"]: o for o in observations}
    assert len(by_name) == len(observations)
    assert len({o["observationId"] for o in observations}) == len(observations)

    def obs(*names):
        return [by_name[n] for n in names]

    groups = [
        group_record("g-doi-cross-source", obs("o-dblp-alpha26-doi-0", "o-oa-101-doi",
                                               "o-oa-101-ids-doi"), 10,
                     "DBLP work field and two OpenAlex assertions; 3 observations, 2 subjects"),
        group_record("g-doi-cross-source-oversize", obs("o-dblp-alpha26-doi-0", "o-oa-101-doi",
                                                        "o-oa-101-ids-doi"), 2,
                     "same members above a limit of 2: oversize, same groupId"),
        group_record("g-orcid-cross-source", obs("o-dblp-alpha26-orcid-0-0", "o-oa-101-orcid"),
                     10, "a DBLP sourceAuthorIds ORCID and an OpenAlex author.orcid"),
        group_record("g-doi-dblp-c-at-limit", obs("o-dblp-gamma26-doi-0", "o-dblp-gamma26-doi-1",
                                                  "o-dblp-delta26-doi-0"), 3,
                     "memberCount == memberLimit is inline"),
        group_record("g-doi-dblp-c-oversize", obs("o-dblp-gamma26-doi-0", "o-dblp-gamma26-doi-1",
                                                  "o-dblp-delta26-doi-0"), 2,
                     "memberCount > memberLimit is oversize"),
        group_record("g-orcid-dblp-e", obs("o-dblp-eps26-orcid-0-0", "o-dblp-eps26-orcid-0-1",
                                           "o-dblp-eps26-orcid-1-0"), 10,
                     "two mentions of one record; 3 observations, 2 subjects"),
        group_record("g-openalex-work-199", obs("o-oa-102-ids-openalex", "o-oa-103-ids-openalex"),
                     2, "openalex-work key on two works"),
        group_record("g-openalex-author-22", obs("o-oa-104-author-0", "o-oa-104-author-1"), 2,
                     "openalex-author key on two mentions"),
    ]
    assert groups[0]["groupId"] == groups[1]["groupId"]
    assert groups[3]["groupId"] == groups[4]["groupId"]
    assert [g["oversize"] for g in groups] == [False, True, False, False, True, False, False, False]

    conflicts = [
        conflict_record("c-mv-doi-dblp-beta", "MULTIPLE_VALUES_ON_SUBJECT",
                        obs("o-dblp-beta26-doi-0", "o-dblp-beta26-doi-1", "o-dblp-beta26-doi-2"),
                        10, "three DBLP links, two DOI keys, one work"),
        conflict_record("c-mv-doi-dblp-beta-oversize", "MULTIPLE_VALUES_ON_SUBJECT",
                        obs("o-dblp-beta26-doi-0", "o-dblp-beta26-doi-1", "o-dblp-beta26-doi-2"),
                        2, "the same above a limit of 2"),
        conflict_record("c-mv-openalex-work-800", "MULTIPLE_VALUES_ON_SUBJECT",
                        obs("o-oa-800-work-id", "o-oa-800-work-ids"), 10,
                        "id and ids.openalex differ"),
        conflict_record("c-mv-orcid-dblp-zeta", "MULTIPLE_VALUES_ON_SUBJECT",
                        obs("o-dblp-zeta26-orcid-0-0", "o-dblp-zeta26-orcid-0-1"), 10,
                        "one mention with two ORCID iDs"),
        conflict_record("c-mv-doi-unicode-order", "MULTIPLE_VALUES_ON_SUBJECT",
                        obs("o-oa-105-doi", "o-oa-105-ids-doi"), 10,
                        "U+FF41 sorts before U+1D11E in UTF-8 but after it in UTF-16"),
        conflict_record("c-kr-doi-dblp", "KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT",
                        obs("o-dblp-gamma26-doi-0", "o-dblp-gamma26-doi-1",
                            "o-dblp-delta26-doi-0"), 10, "one DOI on two DBLP records"),
        conflict_record("c-kr-doi-dblp-oversize", "KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT",
                        obs("o-dblp-gamma26-doi-0", "o-dblp-gamma26-doi-1",
                            "o-dblp-delta26-doi-0"), 2, "the same above a limit of 2"),
        conflict_record("c-kr-openalex-work", "KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT",
                        obs("o-oa-102-ids-openalex", "o-oa-103-ids-openalex"), 10,
                        "one openalex-work key on two OpenAlex records"),
        conflict_record("c-ks-orcid-dblp-eps", "KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD",
                        obs("o-dblp-eps26-orcid-0-0", "o-dblp-eps26-orcid-0-1",
                            "o-dblp-eps26-orcid-1-0"), 10, "one ORCID on two mentions of a record"),
        conflict_record("c-ks-orcid-dblp-eps-oversize", "KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD",
                        obs("o-dblp-eps26-orcid-0-0", "o-dblp-eps26-orcid-0-1",
                            "o-dblp-eps26-orcid-1-0"), 2, "the same above a limit of 2"),
        conflict_record("c-ks-openalex-author", "KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD",
                        obs("o-oa-104-author-0", "o-oa-104-author-1"), 10,
                        "one OpenAlex author ID on two mentions"),
    ]
    # memberLimit is not an ID input, so each oversize twin keeps its inline twin's conflictId.
    assert len({c["conflictId"] for c in conflicts}) == len(conflicts) - 3
    for c in conflicts:
        if c["oversize"]:
            twin = [x for x in conflicts if x["name"] == c["name"][:-len("-oversize")]][0]
            assert twin["conflictId"] == c["conflictId"] and not twin["oversize"]
    assert by_name["o-oa-106-doi-nfc"]["normalizedValue"] == "10.5555/café"

    # Keys that one subject carries only (single-subject keys are not groups, 03 s3, 08 s1).
    not_groups = [
        {"name": "h1-one-subject-two-paths", "members": ["o-oa-101-doi", "o-oa-101-ids-doi"],
         "subjectCount": 1, "memberCount": 2},
        {"name": "h1-one-mention-two-raw-forms",
         "members": ["o-dblp-eps26-orcid-0-0", "o-dblp-eps26-orcid-0-1"],
         "subjectCount": 1, "memberCount": 2},
        {"name": "single-observation", "members": ["o-oa-106-doi-nfc"], "subjectCount": 1,
         "memberCount": 1},
    ]

    # ---- eligibility ----------------------------------------------------------------------------
    bad_orcid = ORCID_Y[:-1] + ("0" if ORCID_Y[-1] != "0" else "1")
    elig_cases = [
        ("doi", "doi-https", "https://doi.org/10.5555/Contract.Shared"),
        ("doi", "doi-scheme", "doi:10.5555/c.shared"),
        ("doi", "doi-nfc", "10.5555/Café"),
        ("doi", "doi-non-doi-link", "https://example.org/alpha"),
        ("doi", "doi-no-suffix", "10.5555/"),
        ("doi", "doi-raw-512", "10.5555/" + "a" * 504),
        ("doi", "doi-raw-513", "10.5555/" + "a" * 505),
        ("doi", "doi-lowercase-expands-past-512", "10.5555/" + "İ" * 300),
        ("doi", "doi-landing-page", "https://example.org/10.5555/x"),
        ("orcid", "orcid-bare", ORCID_X),
        ("orcid", "orcid-uri", ORCID_URL + ORCID_X),
        ("orcid", "orcid-bad-checksum", bad_orcid),
        ("orcid", "orcid-bad-checksum-uri", ORCID_URL + bad_orcid),
        ("orcid", "orcid-http", "http://orcid.org/" + ORCID_X),
        ("orcid", "orcid-lower-x", "0000-0002-1694-233x"),
        ("orcid", "orcid-fixture", "fixture-orcid:0000-0002-1825-0097"),
        ("openalex-work", "work-url", OPENALEX_URL + "W7000000101"),
        ("openalex-work", "work-bare", "W800"),
        ("openalex-work", "work-fixture", "fixture-openalex:W9000000001"),
        ("openalex-work", "work-fixture-url", OPENALEX_URL + "fixture-openalex:W1"),
        ("openalex-work", "work-lower", "w1"),
        ("openalex-author", "author-url", OPENALEX_URL + "A7000000011"),
        ("openalex-author", "author-fixture", "fixture-openalex:A1"),
        ("openalex-author", "author-sentinel-null", "A9999999999"),
        ("openalex-author", "author-sentinel-deleted-url", OPENALEX_URL + "A5317838346"),
        ("openalex-author", "author-marker-null", "null"),
        ("openalex-author", "author-marker-deleted", "deleted"),
        ("openalex-institution", "institution-normalizes-not-indexed",
         OPENALEX_URL + "I7000000005"),
        ("openalex-topic", "topic-normalizes-not-indexed", "T7000000009"),
        ("mag", "mag", "2741809807"),
        ("pmid", "pmid", "https://pubmed.ncbi.nlm.nih.gov/7000013"),
        ("pmcid", "pmcid", "PMC7000014"),
        ("ror", "ror", "https://ror.org/05contract"),
        ("openalex-ids-other", "ids-other-doi-shaped", "10.5555/abc"),
    ]
    eligibility = []
    for ns, n, raw in elig_cases:
        norm = normalize(ns, raw)
        eligibility.append({"name": n, "namespace": ns, "raw": units(raw),
                            "normalized": units(norm), "indexable": ns in INDEXABLE,
                            "eligible": eligible(ns, raw)})
    expected_eligible = {"doi-https", "doi-scheme", "doi-nfc", "doi-raw-512", "orcid-bare",
                         "orcid-uri", "work-url", "work-bare", "author-url"}
    assert {e["name"] for e in eligibility if e["eligible"]} == expected_eligible
    assert {e["name"] for e in eligibility if e["normalized"] is not None} == \
        expected_eligible | {"institution-normalizes-not-indexed", "topic-normalizes-not-indexed"}

    # ---- WORK_FIELD path grammar ----------------------------------------------------------------
    path_cases = [
        ("doi", "sourceUrls[0]"), ("doi", "sourceUrls[12]"), ("doi", "sourceUrls[999999999]"),
        ("orcid", "authors[0].sourceAuthorIds[0]"), ("orcid", "authors[3].sourceAuthorIds[1]"),
        ("doi", "doi"), ("doi", "sourceUrls"), ("doi", "sourceUrls[01]"), ("doi", "sourceUrls[-1]"),
        ("doi", "sourceUrls[0][1]"), ("doi", "sourceUrls[0].x"), ("doi", "x.sourceUrls[0]"),
        ("doi", "sourceurls[0]"), ("doi", "sourceUrls[1234567890]"), ("doi", "ids.doi"),
        ("doi", "authors[0].sourceAuthorIds[0]"), ("orcid", "sourceUrls[0]"),
        ("orcid", "authors[0].sourceAuthorIds"), ("orcid", "authors.sourceAuthorIds[0]"),
        ("orcid", "authors[0][0].sourceAuthorIds[0]"), ("orcid", "authors[0].sourceAuthorIds[0][0]"),
        ("orcid", "authors[0].orcid"), ("orcid", "authors[00].sourceAuthorIds[0]"),
        ("orcid", "authorships[0].author.orcid"), ("orcid", "authors[0].sourceAuthorIds[0].x"),
        ("openalex-work", "sourceUrls[0]"), ("openalex-author", "authors[0].sourceAuthorIds[0]"),
        ("mag", "sourceUrls[0]"), ("doi", ""), ("doi", "sourceUrls[0] "),
    ]
    paths = [{"namespace": ns, "path": units(p), "valid": work_field_valid(ns, p)}
             for ns, p in path_cases]
    assert sum(1 for p in paths if p["valid"]) == 5 and all(p["valid"] for p in paths[:5])

    # ---- applies table --------------------------------------------------------------------------
    applies = [{"kind": k, "namespace": ns, "applies": ns in APPLIES[k]}
               for k in KINDS for ns in NAMESPACES]
    assert sum(1 for a in applies if a["applies"]) == 8

    # ---- stable-ID and digest vectors -----------------------------------------------------------
    id_vectors = []

    def eio(n, st, snap, rec, origin, path, ns):
        pre, ident = observation_id(st, snap, rec, origin, path, ns)
        id_vectors.append({"name": n, "family": "eio1", "tag": OBS_TAG,
                           "fields": [units(x) for x in [st, snap, rec, origin, path, ns]],
                           "preimageHex": pre.hex(), "id": ident})

    for ns in INDEXABLE:
        eio("eio-ns-" + ns, OPENALEX, OA_SNAP, "W7000000101", "SOURCE_ASSERTION", "ids.same", ns)
    eio("eio-origin-assertion", DBLP, DBLP_SNAP, "conf/x/Y", "SOURCE_ASSERTION", "sourceUrls[0]",
        "doi")
    eio("eio-origin-work-field", DBLP, DBLP_SNAP, "conf/x/Y", "WORK_FIELD", "sourceUrls[0]", "doi")
    eio("eio-snapshot-a", DBLP, "snap-a", "conf/x/Y", "WORK_FIELD", "sourceUrls[0]", "doi")
    eio("eio-snapshot-b", DBLP, "snap-b", "conf/x/Y", "WORK_FIELD", "sourceUrls[0]", "doi")
    eio("eio-source-openalex", OPENALEX, "snap-a", "conf/x/Y", "WORK_FIELD", "sourceUrls[0]",
        "doi")
    eio("eio-path-1", DBLP, DBLP_SNAP, "conf/x/Y", "WORK_FIELD", "sourceUrls[1]", "doi")
    eio("eio-path-10", DBLP, DBLP_SNAP, "conf/x/Y", "WORK_FIELD", "sourceUrls[10]", "doi")
    eio("eio-framing-ab-c", DBLP, "ab", "c", "WORK_FIELD", "sourceUrls[0]", "doi")
    eio("eio-framing-a-bc", DBLP, "a", "bc", "WORK_FIELD", "sourceUrls[0]", "doi")
    eio("eio-multibyte", OPENALEX, "snap-é", "rec-é\U0001d11e", "SOURCE_ASSERTION",
        "doi", "doi")

    digests = []

    def dig(n, tag, ids):
        pre, d = member_digest(tag, ids)
        digests.append({"name": n, "tag": tag, "input": ids, "sorted": utf8_sorted(set(ids)),
                        "preimageHex": pre.hex(), "digest": d})

    some = [o["observationId"] for o in observations[:5]]
    dig("group-empty", GROUP_MEMBERS_TAG, [])
    dig("group-one", GROUP_MEMBERS_TAG, some[:1])
    dig("group-five-input-order", GROUP_MEMBERS_TAG, some)
    dig("group-five-reversed-with-repeat", GROUP_MEMBERS_TAG, list(reversed(some)) + some[:2])
    dig("conflict-five", CONFLICT_MEMBERS_TAG, some)
    assert digests[2]["digest"] == digests[3]["digest"] != digests[4]["digest"]

    def eig(n, ns, value, count, digest):
        pre, ident = group_id(ns, value, count, digest)
        id_vectors.append({"name": n, "family": "eig1", "tag": GROUP_TAG,
                           "fields": [units(x) for x in [ns, value, str(count), digest]],
                           "preimageHex": pre.hex(), "id": ident})

    d5 = digests[2]["digest"]
    eig("eig-base", "doi", "10.5555/x", 5, d5)
    eig("eig-count-6", "doi", "10.5555/x", 6, d5)
    eig("eig-namespace-orcid", "orcid", "10.5555/x", 5, d5)
    eig("eig-digest-conflict-tag", "doi", "10.5555/x", 5, digests[4]["digest"])
    eig("eig-value-multibyte", "doi", "10.5555/café", 5, d5)

    def exc(n, kind, ns, st, snap, rec, subj, value, count, digest):
        pre, ident = conflict_id(kind, ns, st, snap, rec, subj, value, count, digest)
        id_vectors.append({"name": n, "family": "exc1", "tag": CONFLICT_TAG,
                           "fields": [units(x) for x in [kind, ns, st, snap]]
                           + [None if x is None else units(x) for x in [rec, subj, value]]
                           + [units(str(count)), units(digest)],
                           "preimageHex": pre.hex(), "id": ident})

    dc = digests[4]["digest"]
    exc("exc-mv", KINDS[0], "doi", DBLP, DBLP_SNAP, "conf/x/Y", "dblp:conf/x/Y", None, 2, dc)
    exc("exc-kr", KINDS[1], "doi", DBLP, DBLP_SNAP, None, None, "10.5555/x", 2, dc)
    exc("exc-ks", KINDS[2], "orcid", DBLP, DBLP_SNAP, "conf/x/Y", None, ORCID_X, 2, dc)
    exc("exc-kr-count-3", KINDS[1], "doi", DBLP, DBLP_SNAP, None, None, "10.5555/x", 3, dc)
    exc("exc-kr-snapshot-b", KINDS[1], "doi", DBLP, "snap-b", None, None, "10.5555/x", 2, dc)
    # The same text in different scalar slots must not collide (each absent slot is "0:,").
    exc("exc-slot-record", KINDS[0], "doi", DBLP, DBLP_SNAP, "x", None, None, 2, dc)
    exc("exc-slot-subject", KINDS[0], "doi", DBLP, DBLP_SNAP, None, "x", None, 2, dc)
    exc("exc-slot-value", KINDS[0], "doi", DBLP, DBLP_SNAP, None, None, "x", 2, dc)
    all_ids = [v["id"] for v in id_vectors]
    assert len(set(all_ids)) == len(all_ids)

    # ---- Ruling K1 (16): a group or conflict key is a fixed point of normalize --------------------
    # Added by work order 4D-TEST-CONTRACTS-2. fixedPoint = (normalize(namespace, v) == v), computed
    # by this script's own normalizer; the hand lists below pin the expected split.
    key_cases = [
        ("openalex-work", "W7000000199"), ("openalex-work", "W800"),
        ("openalex-work", "fixture-openalex:W1"), ("openalex-work", "fixture-openalex:W7000000199"),
        ("openalex-work", OPENALEX_URL + "W7000000199"), ("openalex-work", "w7000000199"),
        ("openalex-work", "openalex:W7000000199"), ("openalex-work", "A7000000022"),
        ("openalex-work", "W"),
        ("openalex-author", "A7000000022"), ("openalex-author", "A7000000011"),
        ("openalex-author", "A9999999999"), ("openalex-author", "A5317838346"),
        ("openalex-author", "fixture-openalex:A1"), ("openalex-author", OPENALEX_URL + "A7000000022"),
        ("openalex-author", "null"), ("openalex-author", "a7000000022"),
        ("openalex-author", "W7000000199"),
        ("orcid", ORCID_X), ("orcid", "0000-0002-1694-233X"), ("orcid", ORCID_E),
        ("orcid", ORCID_URL + ORCID_X), ("orcid", bad_orcid), ("orcid", "0000-0002-1694-233x"),
        ("orcid", "0000000218250097"), ("orcid", "fixture-orcid:" + ORCID_X),
        ("doi", "10.5555/contract.shared"), ("doi", "10.5555/café"),
        ("doi", "10.5555/CONTRACT.SHARED"), ("doi", "https://doi.org/10.5555/contract.shared"),
        ("doi", "doi:10.5555/contract.shared"), ("doi", "10.5555/café"),
    ]
    key_fixed_points = []
    for ns, v in key_cases:
        assert is_token(v), v
        key_fixed_points.append({"namespace": ns, "value": units(v),
                                 "fixedPoint": normalize(ns, v) == v})
    expected_fixed = {("openalex-work", "W7000000199"), ("openalex-work", "W800"),
                      ("openalex-author", "A7000000022"), ("openalex-author", "A7000000011"),
                      ("orcid", ORCID_X), ("orcid", "0000-0002-1694-233X"), ("orcid", ORCID_E),
                      ("doi", "10.5555/contract.shared"), ("doi", "10.5555/café")}
    assert {(ns, v) for (ns, v), k in zip(key_cases, key_fixed_points) if k["fixedPoint"]} == \
        expected_fixed

    doc = {
        "generator": "tests/contracts/tools/gen_exact_identifier_vectors.py",
        "command": "python3 -I -B tests/contracts/tools/gen_exact_identifier_vectors.py",
        "workOrder": "4D-TEST-CONTRACTS-1",
        "synthetic": True,
        "encoding": "raw, normalized, path, fields, subjectIds and normalizedValues are "
                    "space-separated UTF-16 code units in hex; null means None or Left",
        "constants": {
            "dblpSnapshot": DBLP_SNAP, "openalexSnapshot": OA_SNAP,
            "runJ01": RUN_J01, "runJ02": RUN_J02, "runJ03": RUN_J03, "runJ04": RUN_J04,
            "dblpPolicy": DBLP_POLICY, "openalexPolicy": OA_POLICY, "exactPolicy": EXACT_POLICY,
            "j01Producer": J01_PRODUCER, "j02Producer": J02_PRODUCER,
            "j03Producer": J03_PRODUCER, "j04Producer": J04_PRODUCER,
            "groupPointerPrefix": GROUP_POINTER, "conflictPointerPrefix": CONFLICT_POINTER,
            "groupMembersTag": GROUP_MEMBERS_TAG, "conflictMembersTag": CONFLICT_MEMBERS_TAG,
            "observationKeys": OBS_KEYS,
        },
        "dblpWorks": DBLP_WORKS,
        "originAssertions": origins,
        "observations": observations,
        "groups": groups,
        "notGroups": not_groups,
        "conflicts": conflicts,
        "eligibility": eligibility,
        "workFieldPaths": paths,
        "applies": applies,
        "stableIds": id_vectors,
        "memberDigests": digests,
        "keyFixedPoints": key_fixed_points,
    }
    return json.dumps(doc, indent=1, ensure_ascii=True) + "\n"


if __name__ == "__main__":
    text = main()
    path = os.path.join(RES, OUT)
    if "--check" in sys.argv:
        try:
            with open(path, encoding="utf-8") as fh:
                committed = fh.read()
        except FileNotFoundError:
            sys.stderr.write("missing: " + OUT + "\n")
            sys.exit(1)
        if committed != text:
            sys.stderr.write("differs from regeneration: " + OUT + "\n")
            sys.exit(1)
        print("identical (1 file)")
    else:
        with open(path, "w", encoding="utf-8", newline="\n") as fh:
            fh.write(text)
        print("wrote " + path)
