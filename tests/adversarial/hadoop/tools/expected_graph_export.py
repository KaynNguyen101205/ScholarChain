#!/usr/bin/env python3
"""Independent expected J09 GraphCandidateExportJob values (test-engineer, work order 4J-B-TE-1).

Run from the repository root as:

    python3 -I -B tests/adversarial/hadoop/tools/expected_graph_export.py [--check | --format-proof]

Never import this file; -B keeps the interpreter from writing __pycache__. Standard library only
(collections, hashlib, json, os, re, sys, unicodedata, xml.parsers.expat). It runs no Hadoop, no
sbt and no network, and reads only the explicit paths named below. It reads nothing under the
module source trees: the module-tree path prefix does not occur in this file.

Without an option it writes two files under tests/adversarial/hadoop/src/test/resources/:
  graph-export/graph-export.synthetic.xml        the synthetic input of phase-4j 12 s7.2 as amended
                                                 by 14 B-5 (no ORCID attribute) and B-10
  expected/graph-export.expected.json            the frozen expected J09 values for S2, S1, the
                                                 synthetic input and the seed fixture
It refuses to write when any cross-check or hand count disagrees (exit 1).
With --check it regenerates both in memory, runs every cross-check, and exits 1 if a cross-check
fails or a committed file differs.
With --format-proof it renders the J01/J07 /J08 row lines of three tracked runs with the same line
renderer and compares them with the recorded run trees, as exact LF-terminated byte lines (a
multiset per named output); it writes nothing:
  required:      phase-4f raw/baseline/fixture-r1 (seed fixture, dblp-slice-v1)
  supplementary: phase-4f raw/after-2/fixture-r1 (seed fixture, dblp-slice-v2) and
                 phase-4f raw/after-2/real-r1 (S2, dblp-slice-v2)

Specification read (and nothing else):
  - phase-4j 12 s3, s4, s7 as amended by 14 B-2, B-3, B-4, B-5, B-10 and 16 C-4, C-7, with 17 s2
    and 19 S-2 as corrected by 20;
  - the hadoop module's JOBS.md (J01, J07, J08 and the Counters table);
  - the 4F tool tests/adversarial/hadoop/tools/expected_dblp_types.py, whose framing, text
    normalization, ID framing, J01 assembly and row renderer are COPIED below, never imported;
  - test-engineer's own id-vectors.independent.json (mention and venue formulas);
  - the tracked inputs, their sidecars, and the tracked run trees only for line formats.

Masking oracle: a tree walk over the parsed row (12 s4.2 with [*] per 14 B-4), never text
substitution. Canonical table content: masked lines sorted by unsigned UTF-8 bytes, each followed
by LF, duplicates kept; digest = "sha256:" + 64 lowercase hex of plain SHA-256.
"""
import collections
import hashlib
import json
import os
import re
import sys
import unicodedata
import xml.parsers.expat

WORK_ORDER = "4J-B-TE-1"
GENERATOR = "tests/adversarial/hadoop/tools/expected_graph_export.py"
COMMAND = "python3 -I -B " + GENERATOR

S2_XML = "datasets/samples/dblp-real/dblp-real-sample.xml"
S2_META = "datasets/samples/dblp-real/dblp-real-sample.meta.json"
RAW_PART = "datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml"
RAW_META = "datasets/samples/dblp-raw/dblp-raw-subset-v1.meta.json"
DECLARATIONS = "datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd"
SEED_XML = "datasets/samples/fixtures/dblp-seed-works.synthetic.xml"
ID_VECTORS = "tests/contracts/src/test/resources/contracts/id-vectors.independent.json"
RES = "tests/adversarial/hadoop/src/test/resources"
RAW_EXPECTED = RES + "/expected/dblp-types-raw.expected.json"
FIXTURE_EXPECTED = RES + "/expected/dblp-types-fixture.expected.json"
IDENTIFIER_EXPECTED = RES + "/expected/identifier-demo.expected.json"
SYN_XML = RES + "/graph-export/graph-export.synthetic.xml"
OUT = RES + "/expected/graph-export.expected.json"
PHASE4F_RAW = "docs/agent-runs/phase-04/phase-4f/raw"
BASELINE = PHASE4F_RAW + "/baseline/fixture-r1"

POLICY_V1 = "dblp-slice-v1"
POLICY_V2 = "dblp-slice-v2"
EXPORT_POLICY = "graph-export-v1"
MASK_TOKEN = "MASKED-RUN-ID"
NULL_PARTITION = "__HIVE_DEFAULT_PARTITION__"
EMPTY_DIGEST = "sha256:e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
MIN_YEAR, MAX_YEAR = 1000, 9999
RUN_ID = re.compile(r"^run-[0-9a-f]{32}\Z")
RUN_ID_ANYWHERE = re.compile(r"run-[0-9a-f]{32}")

J01 = "DblpExtractJob"
J07 = "PublicationTeamJob"
J08 = "CoauthorPairExpansionJob"
J09 = "GraphCandidateExportJob"

TABLES = ["authorships", "pairs", "teams", "works"]
RECORD_SCHEMA = {"authorships": "authorship-v1", "pairs": "coauthor-pair-candidate-v1",
                 "teams": "publication-team-v1", "works": "work-v1"}
ROW_UNIT = {"authorships": "MENTION", "pairs": "MENTION_PAIR", "teams": "WORK", "works": "WORK"}
MASKED_PATHS = {"authorships": ["provenance.runId"], "pairs": ["provenance.runId"],
                "teams": ["provenance.runId"],
                "works": ["provenance.runId", "authors[*].provenance.runId"]}
COUNT_NAMES = ["workNodeCount", "mentionNodeCount", "authoredEdgeCount", "mentionPairEdgeCount",
               "isolatedMentionCount", "zeroAuthorWorkCount"]
# 12 s3.3 labels, verbatim except that backticks are dropped; the path lists are test-engineer's
# explicit reading (assumption A-9 of the vector generator, which pins the same constant).
NON_IDENTITY_FIELDS = [
    {"paths": ["works:authors[*].rawName", "works:authors[*].normalizedName"],
     "label": "DBLP source text (homonym digits included) / its folding; provider assertion; "
              "not an identity; no match decision"},
    {"paths": ["works:authors[*].sourceAuthorIds"],
     "label": "DBLP-asserted ORCID from the orcid attribute; token check only; never a "
              "researcherId"},
    {"paths": ["works:authors[*].homonymSuffix"],
     "label": "always null under dblp-slice-v1/v2; not parsed"},
    {"paths": ["authorships:researcherId", "authorships:resolution", "authorships:confidence"],
     "label": "null, meaning \"not evaluated\""},
    {"paths": ["works:authors[*].mentionId", "authorships:mentionId", "teams:mentionIds[*]",
               "pairs:mentionIdA", "pairs:mentionIdB"],
     "label": "one occurrence (workId, position, rawName); never a person ID"},
]

# ---- pinned RunIds (4J-B-TE-1) -------------------------------------------------------------------
# run- + 24 zeros + "4a" + input code (2 hex) + role code (2 hex) + attempt (2 hex) = 32 hex.
# Input codes: 02 = S2, 01 = S1, 0a = synthetic, 0b = seed fixture. Role codes: 0d = the upstream
# DBLP pipeline run (J01, J07, J08), 0e = the J09 export run. Attempt 01 is the pinned fixture run;
# attempt 02 is an alternate for determinism variant (a) (12 s6.3), whose masked digests are equal.
RUN_ROLE = {"upstream": "0d", "export": "0e"}


def pinned_run_id(input_code, role, attempt="01"):
    rid = "run-" + "0" * 24 + "4a" + input_code + RUN_ROLE[role] + attempt
    assert RUN_ID.match(rid), rid
    return rid


# ---- record types (copied from the 4F tool; JOBS.md R1) ------------------------------------------

LISTED = ["article", "inproceedings", "proceedings", "book", "incollection", "phdthesis",
          "mastersthesis", "www", "person", "data"]
ACCEPTED_V2 = ["article", "inproceedings", "proceedings", "book", "incollection", "phdthesis",
               "mastersthesis"]
ACCEPTED_V1 = ["inproceedings"]
VENUE_SOURCE = {"article": "journal", "inproceedings": "booktitle", "incollection": "booktitle",
                "proceedings": "booktitle", "book": None, "phdthesis": None, "mastersthesis": None}
VENUE_ELEMENTS = ["journal", "booktitle"]
MAX_TOKEN = 512
MAX_EXCERPT = 256

# ---- IdHash framing and IDs (copied from the 4F tool) --------------------------------------------


def field(s):
    b = s.encode("utf-8")
    return str(len(b)).encode("ascii") + b":" + b + b","


def preimage(tag, fields):
    return b"".join(field(x) for x in [tag, "v1"] + list(fields))


def hashed(prefix, tag, fields):
    return prefix + ":" + hashlib.sha256(preimage(tag, fields)).hexdigest()[:32]


def work_id(key):
    return "dblp:" + key


def mention_id(wid, position, raw_name):
    return hashed("mnt1", "scholarchain.author-mention", [wid, str(position), raw_name])


def booktitle_venue_id(folded_name):
    return hashed("scv1", "scholarchain.venue", ["DBLP", folded_name])


def journal_venue_id(folded_name):
    return hashed("scv1", "scholarchain.venue-journal", ["DBLP", folded_name])


def sha256_hex(b):
    return hashlib.sha256(b).hexdigest()


def digest_of(b):
    return "sha256:" + sha256_hex(b)


# ---- text-normalization-v1 and the token rule (copied from the 4F tool) --------------------------

WHITESPACE_SET = frozenset(
    [0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x20, 0x85, 0xA0, 0x1680] + list(range(0x2000, 0x200B))
    + [0x2028, 0x2029, 0x202F, 0x205F, 0x3000]
)
JAVA_SPACE_LIKE = frozenset(
    list(range(0x09, 0x0E)) + list(range(0x1C, 0x21))
    + [0xA0, 0x1680] + list(range(0x2000, 0x200B))
    + [0x2028, 0x2029, 0x202F, 0x205F, 0x3000]
)
DOI_WRAPPERS = ["https://doi.org/", "http://doi.org/", "https://dx.doi.org/", "http://dx.doi.org/",
                "doi:"]


def has_unpaired_surrogate(s):
    return any(0xD800 <= ord(c) <= 0xDFFF for c in s)


def nfc(s):
    return unicodedata.normalize("NFC", s)


def trim(s):
    start, end = 0, len(s)
    while start < end and ord(s[start]) in WHITESPACE_SET:
        start += 1
    while end > start and ord(s[end - 1]) in WHITESPACE_SET:
        end -= 1
    return s[start:end]


def collapse(s):
    out, in_run = [], False
    for c in s:
        if ord(c) in WHITESPACE_SET:
            if not in_run:
                out.append(" ")
            in_run = True
        else:
            out.append(c)
            in_run = False
    return "".join(out)


def is_blank(s):
    return all(ord(c) in JAVA_SPACE_LIKE for c in s)


def canonical(s):
    if has_unpaired_surrogate(s):
        return None
    r = collapse(trim(nfc(s)))
    return None if is_blank(r) else r


def folded(s):
    c = canonical(s)
    return None if c is None else nfc(c.lower())


def utf16_length(s):
    return sum(2 if ord(c) > 0xFFFF else 1 for c in s)


def is_iso_control(cp):
    return cp <= 0x1F or 0x7F <= cp <= 0x9F


def is_token(s):
    return (len(s) > 0 and utf16_length(s) <= MAX_TOKEN and not has_unpaired_surrogate(s)
            and not any(ord(c) in JAVA_SPACE_LIKE or is_iso_control(ord(c)) for c in s))


def ascii_lower(s):
    return "".join(chr(ord(c) + 32) if "A" <= c <= "Z" else c for c in s)


def has_doi_shape(n):
    if not n.startswith("10."):
        return False
    rest = n[3:]
    slash = rest.find("/")
    return 1 <= slash < len(rest) - 1


def lexical_doi(s):
    """None for a Left, else (normalized, shaped)."""
    if has_unpaired_surrogate(s):
        return None
    t = trim(nfc(s))
    if not is_token(t):
        return None
    body = t
    for prefix in DOI_WRAPPERS:
        if ascii_lower(t[:len(prefix)]) == prefix:
            body = t[len(prefix):]
            break
    n = nfc(body.lower())
    if n == "":
        return None
    return n, has_doi_shape(n)


# ---- framing and parsing with expat (copied from the 4F tool) ------------------------------------

ENTITY_REF = re.compile(rb"&([A-Za-z_:][A-Za-z0-9._:-]*);")
PREDEFINED = {b"amp", b"lt", b"gt", b"quot", b"apos"}
HOMONYM = re.compile(r" [0-9]{4}$")


class Child(object):
    def __init__(self, name, attrs, start):
        self.name = name
        self.attrs = attrs
        self.start = start
        self.end = None
        self.text = ""
        self.nested = []


class Record(object):
    def __init__(self, tag, attrs, start):
        self.tag = tag
        self.attrs = attrs
        self.start = start
        self.end = None
        self.raw = b""
        self.children = []
        self.text_runs = []
        self.pending = ""

    def attr(self, name):
        for k, v in self.attrs:
            if k == name:
                return v
        return None

    def kids(self, name):
        return [c for c in self.children if c.name == name]


def attr_pairs(flat):
    return [(flat[i], flat[i + 1]) for i in range(0, len(flat), 2)]


def frame(data, declarations, charset):
    """Parse a DBLP document; return (records, root name). Offsets are on the original bytes."""
    m = re.match(rb"<\?xml[^>]*\?>\r?\n?", data)
    head = m.end() if m else 0
    inject = b"" if declarations is None else b"<!DOCTYPE dblp [\n" + declarations + b"\n]>\n"
    doc = data[:head] + inject + data[head:]
    shift = len(inject)
    p = xml.parsers.expat.ParserCreate()
    p.ordered_attributes = True
    p.buffer_text = True
    st = {"depth": 0, "rec": None, "child": None, "root": None}
    records = []

    def end_of(name, idx):
        close = b"</" + name.encode(charset) + b">"
        if doc[idx:idx + len(close)] == close:
            return idx + len(close)
        gt = doc.index(b"/>", idx)
        return gt + 2

    def flush_record_text():
        r = st["rec"]
        if r is not None and r.pending:
            r.text_runs.append(r.pending)
            r.pending = ""

    def start(name, attrs):
        st["depth"] += 1
        d = st["depth"]
        idx = p.CurrentByteIndex
        if d == 1:
            st["root"] = name
        elif d == 2:
            st["rec"] = Record(name, attr_pairs(attrs), idx - shift)
        elif d == 3:
            flush_record_text()
            st["child"] = Child(name, attr_pairs(attrs), idx - shift - st["rec"].start)
        else:
            st["child"].nested.append((d - 3, name, attr_pairs(attrs)))

    def end(name):
        d = st["depth"]
        idx = p.CurrentByteIndex
        if d == 2:
            flush_record_text()
            r = st["rec"]
            r.end = end_of(name, idx) - shift
            r.raw = data[r.start:r.end]
            records.append(r)
            st["rec"] = None
        elif d == 3:
            c = st["child"]
            c.end = end_of(name, idx) - shift - st["rec"].start
            st["rec"].children.append(c)
            st["child"] = None
        st["depth"] -= 1

    def chars(text):
        d = st["depth"]
        if d == 2:
            st["rec"].pending += text
        elif d >= 3:
            st["child"].text += text

    p.StartElementHandler = start
    p.EndElementHandler = end
    p.CharacterDataHandler = chars
    p.Parse(doc, True)
    return records, st["root"]


def child_raw(rec, c):
    return rec.raw[c.start:c.end]


def entity_children(rec):
    names = []
    for c in rec.children:
        refs = [x for x in ENTITY_REF.findall(child_raw(rec, c)) if x not in PREDEFINED]
        if refs:
            names.append(c.name)
    return names


def shapes_of(rec):
    s = set()
    if entity_children(rec):
        s.add("entity_reference")
    for t in rec.kids("title"):
        for _, n, _ in t.nested:
            if n in ("i", "sub", "sup", "tt"):
                s.add("title_markup_" + n)
        if "\n" in t.text:
            s.add("multiline_title")
    for c in rec.kids("author") + rec.kids("editor"):
        if HOMONYM.search(c.text):
            s.add("homonym_number_name")
    if any(k == "orcid" for c in rec.kids("author") for k, _ in c.attrs):
        s.add("author_orcid_attribute")
    ees = rec.kids("ee")
    if len(ees) >= 2 or any(k == "type" for c in ees for k, _ in c.attrs):
        s.add("several_ee_or_ee_type_attribute")
    for n in ("crossref", "journal", "rel", "editor"):
        if rec.kids(n):
            s.add(n)
    if rec.tag == "article" and rec.kids("journal") and rec.kids("author"):
        s.add("authored_article_with_journal")
    if rec.attr("cdate") is not None:
        s.add("cdate")
    return s


# ---- J01 assembly (copied from the 4F tool, reduced to the fields J09 exports) -------------------


def excerpt_of(raw, charset):
    n = min(len(raw), MAX_EXCERPT)
    if charset == "UTF-8" and n < len(raw) and (raw[n] & 0xC0) == 0x80:
        raise SystemExit("an excerpt would cut a multibyte character; not predicted")
    return raw[:n].decode("utf-8" if charset == "UTF-8" else "latin-1")


def assemble(rec, accepted_types, charset):
    """One J01 outcome: a dict with 'decision' and, when accepted, the work-v1 field values."""
    out = {"key": rec.attr("key"), "tag": rec.tag, "offset": rec.start,
           "byteLength": len(rec.raw), "sha256": "sha256:" + sha256_hex(rec.raw)}

    def reject(reason):
        out["decision"] = "REJECTED"
        out["rejectReason"] = reason
        out["excerpt"] = excerpt_of(rec.raw, charset)
        return out

    if rec.tag not in LISTED:
        return reject("UNKNOWN_TOP_LEVEL_ELEMENT")
    if rec.tag not in accepted_types:
        return reject("UNSUPPORTED_RECORD_TYPE")
    links = [c.text for c in rec.children if c.name in ("ee", "url")]
    lex = [lexical_doi(v) for v in links]
    key = rec.attr("key")
    if key is None:
        return reject("MISSING_KEY")
    if not is_token(key):
        return reject("INVALID_KEY")
    titles = []
    for t in rec.kids("title"):
        if t.text not in titles:
            titles.append(t.text)
    if not titles or (len(titles) == 1 and canonical(titles[0]) is None):
        return reject("MISSING_TITLE")
    if len(titles) > 1:
        return reject("MULTIPLE_TITLES")
    years = []
    for y in rec.kids("year"):
        if y.text not in years:
            years.append(y.text)
    if len(years) > 1:
        return reject("INVALID_YEAR")
    year = None
    if years:
        if not re.fullmatch(r"[0-9]{4}", years[0]) or int(years[0]) < MIN_YEAR:
            return reject("INVALID_YEAR")
        year = int(years[0])
    if not all(is_token(v) for v in links):
        return reject("SOURCE_URL_NOT_TOKEN")
    authors = rec.kids("author")
    if any(canonical(a.text) is None for a in authors):
        return reject("BLANK_AUTHOR")
    for a in authors:
        for k, v in a.attrs:
            if k == "orcid" and not is_token(v):
                return reject("SOURCE_AUTHOR_ID_NOT_TOKEN")
    source = VENUE_SOURCE[rec.tag]
    venue = None
    if source is not None:
        values = []
        for c in rec.kids(source):
            if c.text not in values:
                values.append(c.text)
        if len(values) > 1:
            return reject("MULTIPLE_VENUES")
        if values:
            f = folded(values[0])
            if f is None:
                return reject("SCHEMA_FAILURE")
            vid = journal_venue_id(f) if source == "journal" else booktitle_venue_id(f)
            venue = {"sourceElement": source, "name": values[0], "normalizedName": f,
                     "venueId": vid, "venueType": "journal" if source == "journal" else None}
    wid = work_id(key)
    urls = []
    for v in links:
        if v not in urls:
            urls.append(v)
    shaped = []
    for x in lex:
        if x is not None and x[1] and x[0] not in shaped:
            shaped.append(x[0])
    if not shaped or len(shaped) > 1 or utf16_length(shaped[0]) > MAX_TOKEN \
            or not is_token(shaped[0]):
        doi = None
    else:
        doi = shaped[0]
    mentions = []
    for i, a in enumerate(authors):
        orcids = [v for k, v in a.attrs if k == "orcid"]
        mentions.append({"position": i, "rawName": a.text, "normalizedName": folded(a.text),
                         "sourceAuthorIds": orcids, "mentionId": mention_id(wid, i, a.text)})
    n = len(authors)
    out.update({
        "decision": "ACCEPTED", "rejectReason": None, "workId": wid, "recordType": rec.tag,
        "title": titles[0], "normalizedTitle": folded(titles[0]), "year": year,
        "authors": mentions, "venue": venue, "venueId": venue["venueId"] if venue else None,
        "doi": doi, "sourceUrls": urls, "teamSize": n, "pairs": n * (n - 1) // 2,
    })
    return out


# ---- row renderer (copied from the 4F tool's work_lines; only the four exported outputs) ---------


def jdump(obj):
    return json.dumps(obj, separators=(",", ":"), ensure_ascii=False)


def provenance(producer, key, snapshot, run_id, policy):
    return {"schemaVersion": "provenance-v1", "producer": producer,
            "sources": [{"sourceType": "DBLP", "snapshot": snapshot, "recordId": key}],
            "sourcesPointer": None, "runId": run_id, "policyVersion": policy,
            "modelVersion": None, "promptVersion": None, "textHash": None}


def mention_obj(o, m, snapshot, run_id, policy):
    return {"schemaVersion": "author-mention-v1", "mentionId": m["mentionId"],
            "workId": o["workId"], "position": m["position"], "rawName": m["rawName"],
            "normalizedName": m["normalizedName"], "homonymSuffix": None,
            "sourceAuthorIds": m["sourceAuthorIds"], "affiliationsRaw": [],
            "provenance": provenance(J01, o["key"], snapshot, run_id, policy)}


def pair_rows(o):
    """(mentionIdA, mentionIdB, positionA, positionB) in the J08 canonical order."""
    ids = [m["mentionId"] for m in o["authors"]]
    out = []
    for i in range(len(ids)):
        for j in range(i + 1, len(ids)):
            a, b = sorted([(ids[i], i), (ids[j], j)], key=lambda x: x[0].encode("utf-8"))
            out.append((a[0], b[0], a[1], b[1]))
    return out


def row_lines(o, snapshot, run_id, policy):
    """The J01 works and mentions lines, the J07 teams and authorships lines and the J08 pairs
    lines of one accepted work."""
    mentions = [mention_obj(o, m, snapshot, run_id, policy) for m in o["authors"]]
    work = {"schemaVersion": "work-v1", "workId": o["workId"], "source": "DBLP",
            "sourceRecordId": o["key"], "title": o["title"],
            "normalizedTitle": o["normalizedTitle"], "year": o["year"], "venueId": o["venueId"],
            "doi": o["doi"], "arxivId": None, "recordType": o["recordType"],
            "sourceUrls": o["sourceUrls"], "authors": mentions, "abstractTextRef": None,
            "provenance": provenance(J01, o["key"], snapshot, run_id, policy)}
    n = o["teamSize"]
    team_prov = provenance(J07, o["key"], snapshot, run_id, policy)
    pair_prov = provenance(J08, o["key"], snapshot, run_id, policy)
    return {
        "works": [jdump(work)],
        "mentions": [jdump(m) for m in mentions],
        "teams": [jdump({"schemaVersion": "publication-team-v1", "workId": o["workId"],
                         "year": o["year"], "mentionIds": [m["mentionId"] for m in o["authors"]],
                         "teamSize": n, "provenance": team_prov})],
        "authorships": [jdump({"schemaVersion": "authorship-v1", "workId": o["workId"],
                               "mentionId": m["mentionId"], "position": m["position"],
                               "year": o["year"], "researcherId": None, "resolution": None,
                               "confidence": None, "provenance": team_prov})
                        for m in o["authors"]],
        "pairs": [jdump({"schemaVersion": "coauthor-pair-candidate-v1", "mentionIdA": a,
                         "mentionIdB": b, "workId": o["workId"], "year": o["year"],
                         "positionA": pa, "positionB": pb, "teamSize": n,
                         "provenance": pair_prov})
                  for a, b, pa, pb in pair_rows(o)],
    }


# ---- the masking oracle and the canonical digest (12 s4.2, 14 B-4) -------------------------------


class MaskError(Exception):
    pass


def u8(s):
    return s.encode("utf-8")


def sort_u8(lines):
    return sorted(lines, key=u8)


def mask_path(node, steps, where):
    if not steps:
        raise MaskError("empty path")
    step, rest = steps[0], steps[1:]
    if step.endswith("[*]"):
        name = step[:-3]
        if not isinstance(node, dict) or name not in node or not isinstance(node[name], list):
            raise MaskError(where + ": " + name + " is not an array")
        for i, el in enumerate(node[name]):          # an empty array matches vacuously (B-4)
            mask_path(el, rest, where + "." + name + "[" + str(i) + "]")
        return
    if not isinstance(node, dict) or step not in node:
        raise MaskError(where + ": " + step + " does not resolve")
    if not rest:
        v = node[step]
        if not isinstance(v, str) or not RUN_ID.match(v):
            raise MaskError(where + "." + step + " is not a RunId string")
        node[step] = MASK_TOKEN
        return
    mask_path(node[step], rest, where + "." + step)


def mask_line(table, line):
    """Strict tree replacement of every M path of the table; MaskError for a Left."""
    try:
        tree = json.loads(line)
    except ValueError:
        raise MaskError("not JSON")
    if not isinstance(tree, dict) or jdump(tree) != line:
        raise MaskError("not a canonical row line")
    if tree.get("schemaVersion") != RECORD_SCHEMA[table]:
        raise MaskError("not a " + RECORD_SCHEMA[table] + " row")
    for path in MASKED_PATHS[table]:
        mask_path(tree, path.split("."), table)
    return jdump(tree)


def canonical_content(lines):
    return b"".join(u8(x) + b"\n" for x in sort_u8(lines))


def masked_digest(table, lines):
    return digest_of(canonical_content([mask_line(table, x) for x in lines]))


def unmasked_digest(lines):
    return digest_of(canonical_content(lines))


# ---- inputs ---------------------------------------------------------------------------------------


def read(path):
    with open(os.path.join(os.getcwd(), path), "rb") as fh:
        return fh.read()


def file_info(path, data):
    return {"path": path, "bytes": len(data), "sha256": digest_of(data)}


def fail(msg):
    raise SystemExit("CROSS-CHECK FAILED: " + msg)


def check_id_vectors():
    doc = json.loads(read(ID_VECTORS).decode("utf-8"))
    n = 0
    for v in doc["vectors"]:
        if v["kind"] == "mention":
            i = v["inputs"]
            if mention_id(i["workId"], i["position"], i["rawName"]) != v["id"]:
                fail("mention formula disagrees with " + ID_VECTORS + " vector " + v["name"])
            n += 1
    v = [x for x in doc["vectors"] if x["name"] == "venue-name"][0]
    if v["fields"][0] != "DBLP" or booktitle_venue_id(v["fields"][1]) != v["id"]:
        fail("booktitle venue formula disagrees with " + ID_VECTORS)
    if n < 3:
        fail("fewer than 3 mention vectors in " + ID_VECTORS)
    return "PASS: %d mention vectors and the booktitle venue vector of %s" % (n, ID_VECTORS)


# ---- the synthetic input (12 s7.2 as amended by 14 B-5 and B-10) ---------------------------------

ZOE_NFC = unicodedata.normalize("NFC", "Zoë Ångström")
ZOE_NFD = unicodedata.normalize("NFD", ZOE_NFC)
SYN_PREFIX = "graph-export/synthetic/"
SYN_WORKS = [
    # (key suffix, authors, year)
    ("w00", [], 2001),
    ("w01", ["Ada Solo"], 2001),
    ("w02", ["Ola Nord 0001", ZOE_NFC], 2002),
    ("w03", ["Kim Lee", "Kim Lee", "Ola Nord 0001"], 2003),
    ("w12", ["Big %02d" % i for i in range(1, 11)] + ["李小龍", "\U0001d504rnold"],
     None),
    ("w01n", ["Łukasz Żółć"], None),
    ("w00n", [], None),
    ("w02d", [ZOE_NFD, "Ａlpha Αλέξανδρος"],
     2002),
]
assert ZOE_NFC != ZOE_NFD and unicodedata.normalize("NFC", ZOE_NFD) == ZOE_NFC
SYN_HEADER = ("<!-- SYNTHETIC GRAPH-EXPORT DOCUMENT, test-engineer work order " + WORK_ORDER +
              ". Fictional people and works. classification=SYNTHETIC_FIXTURE "
              "counts_as_real_linkage=false. No orcid attribute (phase-4j 14 B-5). Generated by " +
              GENERATOR + "; do not edit by hand. Run it with no declarations option. -->")
assert "--" not in SYN_HEADER[4:-3]


def synthetic_xml():
    body = []
    for suffix, authors, year in SYN_WORKS:
        parts = ['<inproceedings key="' + SYN_PREFIX + suffix + '">']
        parts += ["<author>" + a + "</author>" for a in authors]
        parts.append("<title>Graph Export Synthetic Work " + suffix + ".</title>")
        if year is not None:
            parts.append("<year>%d</year>" % year)
        parts.append("<booktitle>Graph Export Synthetic Workshop</booktitle>")
        parts.append("</inproceedings>")
        body.append("".join(parts) + "\n")
    text = '<?xml version="1.0" encoding="UTF-8"?>\n' + SYN_HEADER + "\n<dblp>\n" + \
        "".join(body) + "</dblp>\n"
    for c in "<>&\"'":
        assert all(c not in a for _, authors, _ in SYN_WORKS for a in authors)
    return text.encode("utf-8")


# ---- hand values (frozen; compared, never derived) ------------------------------------------------
# 12 s7.1 (S2, S1, synthetic), 12 s7.1 S2 per year, 14 B-2.1 S1 per year and partition counts.
HAND = {
    "S2": {"works": 10, "mentions": 25, "teams": 10, "pairs": 38,
           "histogram": {1: 5, 2: 1, 3: 2, 5: 1, 7: 1}, "isolated": 5, "zeroAuthor": 0,
           "nullPartition": None,
           "perYear": {1973: (1, 1, 0), 1978: (1, 1, 0), 1981: (1, 1, 0), 1983: (1, 2, 1),
                       1988: (1, 1, 0), 2002: (1, 3, 3), 2005: (1, 1, 0), 2007: (1, 5, 10),
                       2017: (1, 3, 3), 2022: (1, 7, 21)},
           "perYearSource": "12 s7.1 (S2 per year)",
           "partitionCounts": {"works": 10, "teams": 10, "authorships": 10, "pairs": 5}},
    "S1": {"works": 32, "mentions": 43, "teams": 32, "pairs": 239,
           "histogram": {0: 15, 1: 13, 2: 2, 4: 1, 22: 1}, "isolated": 13, "zeroAuthor": 15,
           "nullPartition": (3, 0, 0),
           "perYear": {1993: (1, 2, 1), 1997: (1, 1, 0), 2005: (2, 1, 0), 2006: (1, 1, 0),
                       2007: (1, 1, 0), 2009: (1, 1, 0), 2011: (7, 7, 1), 2013: (1, 0, 0),
                       2014: (6, 1, 0), 2015: (2, 1, 0), 2016: (1, 0, 0), 2017: (1, 0, 0),
                       2018: (1, 22, 231), 2020: (1, 1, 0), 2023: (1, 0, 0), 2024: (1, 4, 6),
                       None: (3, 0, 0)},
           "perYearSource": "14 B-2.1",
           "partitionCounts": {"works": 17, "teams": 17, "authorships": 12, "pairs": 4}},
    "SYNTHETIC": {"works": 8, "mentions": 21, "teams": 8, "pairs": 71,
                  "histogram": {0: 2, 1: 2, 2: 2, 3: 1, 12: 1}, "isolated": 2, "zeroAuthor": 2,
                  "nullPartition": (3, 13, 66),
                  # test-engineer's own hand derivation from the 12 s7.2 table (not frozen in 12):
                  "perYear": {2001: (2, 1, 0), 2002: (2, 4, 2), 2003: (1, 3, 3),
                              None: (3, 13, 66)},
                  "perYearSource": "12 s7.1 null partition; other years test-engineer's hand "
                                   "derivation from the 12 s7.2 table",
                  "partitionCounts": {"works": 4, "teams": 4, "authorships": 4, "pairs": 3}},
    # DblpTrackedInputsAdversarialSpec.scala:19-24 (6 works, 3+2+1+2+2+2 = 12 mentions, 7 pairs,
    # 1 solo team, work 4 without a year); 12 s7.2 "authorships and a pair in the null partition".
    "SEED": {"works": 6, "mentions": 12, "teams": 6, "pairs": 7,
             "histogram": {1: 1, 2: 4, 3: 1}, "isolated": 1, "zeroAuthor": 0,
             "nullPartition": (1, 2, 1),
             "perYear": {2001: (1, 3, 3), 2002: (1, 2, 1), 2003: (1, 1, 0), 2005: (1, 2, 1),
                         2006: (1, 2, 1), None: (1, 2, 1)},
             "perYearSource": "DblpTrackedInputsAdversarialSpec.scala:19-24 and the tracked seed "
                              "file, by hand",
             "partitionCounts": {"works": 6, "teams": 6, "authorships": 6, "pairs": 5}},
}

# DblpTrackedInputsAdversarialSpec.scala:15-18, S2 hand counts.
S2_SPEC = {"records": 10, "tag": "inproceedings", "authorsPerRecord": [7, 2, 3, 1, 3, 1, 5, 1, 1, 1],
           "mentions": 25, "pairsPerRecord": [21, 1, 3, 0, 3, 0, 10, 0, 0, 0], "pairs": 38,
           "solo": 5, "largest": 7, "doiRecords": [1, 3, 5, 7, 9], "venues": ["DAC", "IGARSS"],
           "orcidAttributes": 1}

# 12 s3.4: the traced example (S2).
TRACED = {"workId": "dblp:conf/igarss/ChenHW17", "year": 2017,
          "mentions": [("Yong Chen 0011", "mnt1:127334e7f24d8d50ca5b4c1c2b45d4a4"),
                       ("Yong Han", "mnt1:c787b8174b7cddb3fe877737a62b493d"),
                       ("Fuzhong Weng", "mnt1:14af081080bd78e4a7b776412f97b239")],
          "pairsByPosition": [(0, 2), (0, 1), (2, 1)]}


# ---- per-input derivation -------------------------------------------------------------------------


def label_of(year):
    if year is None:
        return NULL_PARTITION
    if not isinstance(year, int) or isinstance(year, bool) or not MIN_YEAR <= year <= MAX_YEAR:
        raise SystemExit("a year outside the contract range: %r" % (year,))
    return "%04d" % year


def check_string_escapes(lines):
    """Only the escapes proven by the format proof and compat-wire-contract occur: no control
    character, DEL, C1 control or line/paragraph separator in any value."""
    for line in lines:
        for c in line:
            cp = ord(c)
            if cp < 0x20 or 0x7F <= cp <= 0x9F or cp in (0x2028, 0x2029):
                fail("a row would need an escape the format proof does not cover: U+%04X" % cp)


def derive(name, outcomes, snapshot, run_id, policy):
    accepted = [o for o in outcomes if o["decision"] == "ACCEPTED"]
    keys = [o["workId"] for o in accepted]
    if len(keys) != len(set(keys)):
        fail(name + ": a repeated work key; J01 DUPLICATE or CONFLICT would apply")
    rows = {t: [] for t in TABLES}             # (label, line)
    for o in accepted:
        r = row_lines(o, snapshot, run_id, policy)
        lab = label_of(o["year"])
        for t in TABLES:
            rows[t].extend((lab, x) for x in r[t])
    for t in TABLES:
        check_string_escapes([x for _, x in rows[t]])
    # Counts, each derived from the table rows it names (12 s3.2), then cross-checked.
    team_sizes = [json.loads(x)["teamSize"] for _, x in rows["teams"]]
    degree = collections.Counter()
    for _, x in rows["pairs"]:
        p = json.loads(x)
        degree[p["mentionIdA"]] += 1
        degree[p["mentionIdB"]] += 1
    mention_ids = [json.loads(x)["mentionId"] for _, x in rows["authorships"]]
    works_with_mentions = {json.loads(x)["workId"] for _, x in rows["authorships"]}
    counts = collections.OrderedDict([
        ("workNodeCount", len(rows["works"])),
        ("mentionNodeCount", len(rows["authorships"])),
        ("authoredEdgeCount", len(rows["authorships"])),
        ("mentionPairEdgeCount", len(rows["pairs"])),
        ("isolatedMentionCount", sum(1 for m in mention_ids if degree[m] == 0)),
        ("zeroAuthorWorkCount", sum(1 for _, x in rows["works"]
                                    if json.loads(x)["workId"] not in works_with_mentions)),
    ])
    identities = {
        "works lines = teams lines (J07 TEAMS = J01 PUBLISHED_WORKS)":
            len(rows["works"]) == len(rows["teams"]),
        "authorships lines = sum teamSize = J01 PUBLISHED_MENTIONS":
            len(rows["authorships"]) == sum(team_sizes) == sum(o["teamSize"] for o in accepted),
        "pairs lines = sum n(n-1)/2 over teams (re-derived)":
            len(rows["pairs"]) == sum(n * (n - 1) // 2 for n in team_sizes),
        "isolated mentions = teams of size 1 (J07 TEAMS_SOLO)":
            counts["isolatedMentionCount"] == sum(1 for n in team_sizes if n == 1),
        "zero-author works = teams of size 0 (J07 TEAMS_ZERO_AUTHOR)":
            counts["zeroAuthorWorkCount"] == sum(1 for n in team_sizes if n == 0),
        "mention IDs distinct": len(mention_ids) == len(set(mention_ids)),
        "pairs distinct (multiplicity 1)":
            len({x for _, x in rows["pairs"]}) == len(rows["pairs"]),
    }
    for k, ok in identities.items():
        if not ok:
            fail(name + ": count identity broken: " + k)
    histogram = collections.Counter(team_sizes)
    upstream_counters = {
        J01: {"PUBLISHED_WORKS": len(accepted), "PUBLISHED_MENTIONS": sum(team_sizes),
              "AUTHOR_ORCID_ASSERTIONS": sum(1 for o in accepted for m in o["authors"]
                                             if m["sourceAuthorIds"])},
        J07: {"TEAMS": len(accepted), "TEAMS_SOLO": histogram.get(1, 0),
              "TEAMS_ZERO_AUTHOR": histogram.get(0, 0)},
        J08: {"EMITTED_PAIR": len(rows["pairs"]), "DUPLICATE": 0},
        "completion": {"pairBudget": len(rows["pairs"]), "emittedPairs": len(rows["pairs"])},
        "outcome": {"teams": len(accepted), "pairBudget": len(rows["pairs"])},
        "absentEqualsZero": "a counter at 0 may be absent from the run's counters and reads as 0 "
                            "(14 B-3); the outcome's top-level teams and pairBudget never do (16 "
                            "C-4)",
    }
    return {"accepted": accepted, "rows": rows, "counts": counts,
            "histogram": dict(sorted(histogram.items())), "upstreamCounters": upstream_counters}


def table_doc(table, rows, upstream_alt_rows):
    lines = [x for _, x in rows]
    by_label = collections.OrderedDict()
    for lab in sorted({lab for lab, _ in rows}, key=u8):
        by_label[lab] = [x for l2, x in rows if l2 == lab]
    alt_lines = [x for _, x in upstream_alt_rows]
    md = masked_digest(table, lines)
    if masked_digest(table, alt_lines) != md:
        fail(table + ": the masked digest depends on the upstream RunId")
    if unmasked_digest(alt_lines) == unmasked_digest(lines) and lines:
        fail(table + ": the unmasked digest does not depend on the upstream RunId")
    for x in lines:
        m = mask_line(table, x)
        if RUN_ID_ANYWHERE.search(m):
            fail(table + ": a RunId-shaped string remains after masking (12 s6.3)")
    parts = []
    for lab, ls in by_label.items():
        if not ls:
            continue
        parts.append(collections.OrderedDict([
            ("value", lab), ("directory", "year=" + lab), ("rowCount", len(ls)),
            ("maskedDigest", masked_digest(table, ls)),
            ("unmaskedDigest", unmasked_digest(ls)),
            ("lines", sort_u8(ls)),
        ]))
    if not lines and md != EMPTY_DIGEST:
        fail(table + ": an empty table must have the empty-content digest")
    return collections.OrderedDict([
        ("name", table), ("recordSchemaVersion", RECORD_SCHEMA[table]),
        ("rowUnit", ROW_UNIT[table]), ("rowCount", len(lines)),
        ("maskedPaths", MASKED_PATHS[table]), ("maskedDigest", md),
        ("unmaskedDigest", unmasked_digest(lines)),
        ("partitionCount", len(parts)), ("partitions", parts),
    ])


def manifest_content(evidence, snapshot, tables, counts):
    """The run-invariant content object, in the field order and nesting of the vector
    generator's assumptions A-1 to A-12 (tests/contracts/tools/gen_graph_export_vectors.py)."""
    tabs = []
    for t in tables:
        tabs.append(collections.OrderedDict([
            ("name", t["name"]), ("recordSchemaVersion", t["recordSchemaVersion"]),
            ("rowUnit", t["rowUnit"]), ("rowCount", t["rowCount"]),
            ("maskedPaths", t["maskedPaths"]), ("maskedDigest", t["maskedDigest"]),
            ("partitions", [collections.OrderedDict([("value", p["value"]),
                                                     ("rowCount", p["rowCount"])])
                            for p in t["partitions"]]),
        ]))
    c = collections.OrderedDict([
        ("level", "MENTION"), ("source", "DBLP"), ("snapshot", snapshot),
        ("evidenceClass", evidence), ("matchDecisions", "NONE"),
        ("upstreamPolicyVersion", POLICY_V2), ("exportPolicyVersion", EXPORT_POLICY),
        ("partitionColumn", "year"), ("nullPartitionValue", NULL_PARTITION),
        ("maskToken", MASK_TOKEN), ("tables", tabs),
    ])
    for k in COUNT_NAMES:
        c[k] = counts[k]
    c["nonIdentityFields"] = NON_IDENTITY_FIELDS
    return c


def hand_compare(name, d, tables):
    """The hand-count rule: every derived total and partition count against the hand values."""
    h = HAND[name]
    rows = []

    def cmp(quantity, derived, hand, source):
        rows.append(collections.OrderedDict([("quantity", quantity), ("derived", derived),
                                             ("hand", hand), ("source", source),
                                             ("agrees", derived == hand)]))
    src = "12 s7.1" if name in ("S2", "S1", "SYNTHETIC") else h["perYearSource"]
    c = d["counts"]
    cmp("works (workNodeCount)", c["workNodeCount"], h["works"], src)
    cmp("mention nodes (mentionNodeCount)", c["mentionNodeCount"], h["mentions"], src)
    cmp("authored edges (authoredEdgeCount)", c["authoredEdgeCount"], h["mentions"], src)
    cmp("teams", len(d["rows"]["teams"]), h["teams"], src)
    cmp("mention-pair edges (mentionPairEdgeCount)", c["mentionPairEdgeCount"], h["pairs"], src)
    cmp("team-size histogram", {str(k): v for k, v in d["histogram"].items()},
        {str(k): v for k, v in sorted(h["histogram"].items())}, src)
    cmp("isolated mentions (isolatedMentionCount)", c["isolatedMentionCount"], h["isolated"], src)
    cmp("zero-author works (zeroAuthorWorkCount)", c["zeroAuthorWorkCount"], h["zeroAuthor"], src)
    by = {t["name"]: {p["value"]: p["rowCount"] for p in t["partitions"]} for t in tables}
    null = tuple(by[t].get(NULL_PARTITION, 0) for t in ("works", "authorships", "pairs"))
    cmp("null-year partition works/authorships/pairs",
        "none" if null == (0, 0, 0) else "%d/%d/%d" % null,
        "none" if h["nullPartition"] is None else "%d/%d/%d" % h["nullPartition"], src)
    if null != (0, 0, 0):
        cmp("null-year partition teams", by["teams"].get(NULL_PARTITION, 0),
            h["nullPartition"][0], src + " (teams = works)")
    for y, (w, a, p) in sorted(h["perYear"].items(), key=lambda kv: label_of(kv[0])):
        lab = label_of(y)
        cmp("year=" + lab + " works/teams/authorships/pairs",
            "%d/%d/%d/%d" % (by["works"].get(lab, 0), by["teams"].get(lab, 0),
                             by["authorships"].get(lab, 0), by["pairs"].get(lab, 0)),
            "%d/%d/%d/%d" % (w, w, a, p), h["perYearSource"])
    derived_labels = set().union(*[set(v) for v in by.values()])
    hand_labels = {label_of(y) for y in h["perYear"]}
    cmp("partition labels (union)", sorted(derived_labels, key=u8), sorted(hand_labels, key=u8),
        h["perYearSource"])
    for t in ("works", "teams", "authorships", "pairs"):
        cmp("partition count " + t, len(by[t]), h["partitionCounts"][t], h["perYearSource"])
    bad = [r for r in rows if not r["agrees"]]
    if bad:
        raise SystemExit("HAND-COUNT DISAGREEMENT for %s; nothing is frozen:\n  " % name +
                         "\n  ".join("%s: derived %r, hand %r (%s)" % (r["quantity"], r["derived"],
                                                                        r["hand"], r["source"])
                                     for r in bad))
    return rows


# ---- cross-checks ---------------------------------------------------------------------------------


def cross_check_s1_sidecar(data, decl, records):
    meta = json.loads(read(RAW_META).decode("utf-8"))
    problems = []
    part = meta["subset"]["parts"][0]
    if part["path"] != RAW_PART or part["bytes"] != len(data) or \
            part["sha256"] != sha256_hex(data):
        problems.append("part bytes or SHA-256 differ from the sidecar")
    if meta["declarations"]["sha256"] != sha256_hex(decl) or \
            meta["declarations"]["bytes"] != len(decl) or \
            meta["declarations"]["path"] != DECLARATIONS:
        problems.append("declarations differ from the sidecar")
    side = part["records"]
    if len(side) != len(records) or meta["subset"]["records"] != len(records) or len(side) != 40:
        problems.append("record count %d differs from the sidecar (40)" % len(records))
    for rec, s in zip(records, side):
        mine = {"key": rec.attr("key"), "tag": rec.tag, "part_offset": rec.start,
                "bytes": len(rec.raw), "sha256": sha256_hex(rec.raw),
                "author_count": len(rec.kids("author")), "editor_count": len(rec.kids("editor")),
                "has_journal": bool(rec.kids("journal")), "shapes": sorted(shapes_of(rec))}
        theirs = {k: s[k] for k in mine}
        theirs["shapes"] = sorted(theirs["shapes"])
        if mine != theirs:
            problems.append("record %s: %r != sidecar %r" % (s["key"], mine, theirs))
    if problems:
        fail("S1 sidecar:\n  " + "\n  ".join(problems))
    return ("PASS: %d records agree on key, tag, part offset, byte length, SHA-256, author and "
            "editor counts, journal presence and shapes; part and declarations bytes and SHA-256 "
            "agree with %s" % (len(side), RAW_META))


def cross_check_s1_expected(outcomes, d):
    doc = json.loads(read(RAW_EXPECTED).decode("utf-8"))
    recs = doc["records"]
    if len(recs) != len(outcomes):
        fail("S1: %d records here, %d in %s" % (len(outcomes), len(recs), RAW_EXPECTED))
    n_acc = 0
    for o, r in zip(outcomes, recs):
        for k in ("key", "tag", "decision", "rejectReason"):
            if o.get(k) != r.get(k):
                fail("S1 record %s: %s %r != %r" % (r["key"], k, o.get(k), r.get(k)))
        if o["decision"] != "ACCEPTED":
            continue
        n_acc += 1
        for k in ("workId", "recordType", "title", "normalizedTitle", "year", "authors", "doi",
                  "sourceUrls", "teamSize", "pairs"):
            if o[k] != r[k]:
                fail("S1 record %s: %s differs from %s" % (r["key"], k, RAW_EXPECTED))
        if (o["venue"] or {}).get("venueId") != (r["venue"] or {}).get("venueId"):
            fail("S1 record %s: venueId differs from %s" % (r["key"], RAW_EXPECTED))
        if r["frame"]["sha256"] != o["sha256"] or r["frame"]["offset"] != o["offset"]:
            fail("S1 record %s: frame differs from %s" % (r["key"], RAW_EXPECTED))
    c = doc["counters"]
    uc = d["upstreamCounters"]
    want = {
        "J01 PUBLISHED_WORKS": (c["J01"]["ScholarChainDblp"]["PUBLISHED_WORKS"],
                                uc[J01]["PUBLISHED_WORKS"]),
        "J01 PUBLISHED_MENTIONS": (c["J01"]["ScholarChainDblp"]["PUBLISHED_MENTIONS"],
                                   uc[J01]["PUBLISHED_MENTIONS"]),
        "J01 AUTHOR_ORCID_ASSERTIONS": (c["J01"]["ScholarChainDblp"]["AUTHOR_ORCID_ASSERTIONS"],
                                        uc[J01]["AUTHOR_ORCID_ASSERTIONS"]),
        "J07 TEAMS": (c["J07"]["ScholarChainDblp"]["TEAMS"], uc[J07]["TEAMS"]),
        "J07 TEAMS_SOLO": (c["J07"]["ScholarChainDblp"]["TEAMS_SOLO"], uc[J07]["TEAMS_SOLO"]),
        "J07 TEAMS_ZERO_AUTHOR": (c["J07"]["ScholarChainDblp"]["TEAMS_ZERO_AUTHOR"],
                                  uc[J07]["TEAMS_ZERO_AUTHOR"]),
        "J08 EMITTED_PAIR": (c["J08"]["ScholarChainIngest"]["EMITTED_PAIR"],
                             uc[J08]["EMITTED_PAIR"]),
        "J08 DUPLICATE": (c["J08"]["ScholarChainIngest"]["DUPLICATE"], uc[J08]["DUPLICATE"]),
        "outcome pairBudget": (doc["outcomeScalars"]["pairBudget"], uc["outcome"]["pairBudget"]),
        "outcome teams": (doc["outcomeScalars"]["teams"], uc["outcome"]["teams"]),
        "J07 team list": ([(t["workId"], t["teamSize"]) for t in doc["J07"]["teams"]],
                          [(o["workId"], o["teamSize"]) for o in d["accepted"]]),
    }
    for k, (theirs, mine) in want.items():
        if theirs != mine:
            fail("S1 %s: %r here, %r in %s" % (k, mine, theirs, RAW_EXPECTED))
    if uc[J01]["AUTHOR_ORCID_ASSERTIONS"] != 13:
        fail("S1 accepted-work DBLP-asserted ORCIDs are not 13 (12 s7.1)")
    return ("PASS: %d records (key, tag, decision, reason), %d accepted works field by field "
            "(workId, recordType, title, normalizedTitle, year, authors with mentionIds, doi, "
            "sourceUrls, venueId, teamSize, pairs, frame) and %d counters agree with %s"
            % (len(recs), n_acc, len(want), RAW_EXPECTED))


def cross_check_s2(data, records, outcomes, d):
    meta = json.loads(read(S2_META).decode("utf-8"))
    s = meta["sample"]
    problems = []
    if s["path"] != S2_XML or s["bytes"] != len(data) or s["sha256"] != sha256_hex(data):
        problems.append("sample bytes or SHA-256 differ from the sidecar")
    if s["records"] != len(records):
        problems.append("record count differs from the sidecar")
    idx = s["record_index"]
    if [x["key"] for x in idx] != [r.attr("key") for r in records]:
        problems.append("record keys or order differ from the sidecar record_index")
    for x, r in zip(idx, records):
        doi_present = any(e.text.startswith("https://doi.org/") and len(e.text) > 16
                          for e in r.kids("ee"))
        if x["stratum"] != r.tag + ("/doi_url_present" if doi_present else "/doi_url_absent"):
            problems.append("record %s: stratum %s disagrees" % (x["key"], x["stratum"]))
        kept = {"author", "title", "year", "journal", "booktitle", "ee"}
        if any(c.name not in kept for c in r.children):
            problems.append("record %s: a child outside kept_fields" % x["key"])
    if problems:
        fail("S2 sidecar:\n  " + "\n  ".join(problems))
    side = ("PASS: sample bytes, SHA-256, 10 records, key order, strata and kept_fields agree "
            "with " + S2_META)
    acc = d["accepted"]
    spec = S2_SPEC
    got = {
        "records": len(outcomes),
        "tag": sorted({o["tag"] for o in outcomes}) == [spec["tag"]] and spec["tag"],
        "authorsPerRecord": [o["teamSize"] for o in acc],
        "mentions": d["counts"]["mentionNodeCount"],
        "pairsPerRecord": [o["pairs"] for o in acc],
        "pairs": d["counts"]["mentionPairEdgeCount"],
        "solo": sum(1 for o in acc if o["teamSize"] == 1),
        "largest": max(o["teamSize"] for o in acc),
        "doiRecords": [i + 1 for i, o in enumerate(acc) if o["doi"] is not None],
        "venues": sorted({o["venue"]["name"] for o in acc if o["venue"]}),
        "orcidAttributes": sum(1 for o in acc for m in o["authors"] for _ in m["sourceAuthorIds"]),
    }
    for k, v in spec.items():
        if got[k] != v:
            fail("S2 hand count %s at DblpTrackedInputsAdversarialSpec.scala:15-18: derived %r, "
                 "hand %r" % (k, got[k], v))
    if len(acc) != len(outcomes):
        fail("S2: a record was rejected")
    spec_line = ("PASS: every S2 hand count at DblpTrackedInputsAdversarialSpec.scala:15-18 "
                 "(10 inproceedings; authors 7,2,3,1,3,1,5,1,1,1 = 25; pairs 38; 5 solo; largest "
                 "7; DOIs on records 1,3,5,7,9; venues DAC and IGARSS; one orcid attribute)")
    # identifier-demo.expected.json, its DBLP side.
    idd = json.loads(read(IDENTIFIER_EXPECTED).decode("utf-8"))
    if idd["inputs"]["dblp"]["path"] != S2_XML or \
            idd["inputs"]["dblp"]["sha256"] != digest_of(data):
        fail("identifier-demo: the DBLP input is not this S2 file")
    ix = idd["counters"]["ExactIdentifierIndexJob"]
    want = {"INPUT_DBLP_WORKS": len(acc), "DBLP_MENTIONS_SEEN": d["counts"]["mentionNodeCount"],
            "MENTIONS_WITHOUT_IDENTIFIER": sum(1 for o in acc for m in o["authors"]
                                               if not m["sourceAuthorIds"]),
            "DBLP_LINKS_INSPECTED": sum(len(o["sourceUrls"]) for o in acc),
            "DBLP_LINKS_NOT_DOI": sum(1 for o in acc if o["doi"] is None)}
    for k, v in want.items():
        if ix[k] != v:
            fail("identifier-demo %s: %r there, %r here" % (k, ix[k], v))
    by_id = {o["workId"]: o for o in acc}
    mids = {m["mentionId"]: (o, m) for o in acc for m in o["authors"]}
    n_obs = 0
    for ob in idd["observations"]:
        if ob["sourceType"] != "DBLP":
            continue
        n_obs += 1
        if ob["namespace"] == "doi":
            if by_id[ob["subjectId"]]["doi"] != ob["normalizedValue"]:
                fail("identifier-demo DOI of %s differs" % ob["subjectId"])
        elif ob["namespace"] == "orcid":
            o, m = mids[ob["subjectId"]]
            if m["sourceAuthorIds"] != [ob["normalizedValue"]] or \
                    ob["sourcePath"] != "authors[%d].sourceAuthorIds[0]" % m["position"]:
                fail("identifier-demo ORCID mention %s differs" % ob["subjectId"])
        else:
            fail("identifier-demo: an unexpected DBLP namespace " + ob["namespace"])
    ident_line = ("PASS: identifier-demo DBLP side (%s) and %d DBLP observations (5 DOIs, 1 ORCID "
                  "mention ID) agree" % (", ".join("%s %d" % kv for kv in want.items()), n_obs))
    # 12 s3.4 traced example.
    t = by_id[TRACED["workId"]]
    by_ids = sorted(pair_rows(t), key=lambda x: (u8(x[0]), u8(x[1])))   # 12 s3.4 lists by ID
    if t["year"] != TRACED["year"] or \
            [(m["rawName"], m["mentionId"]) for m in t["authors"]] != TRACED["mentions"] or \
            [(pa, pb) for _, _, pa, pb in by_ids] != TRACED["pairsByPosition"] or \
            any(m["sourceAuthorIds"] for m in t["authors"]):
        fail("12 s3.4 traced example dblp:conf/igarss/ChenHW17 differs")
    traced_line = ("PASS: 12 s3.4 traced example dblp:conf/igarss/ChenHW17: 3 mention IDs, pair "
                   "positions (0,2), (0,1), (2,1), sourceAuthorIds [] each")
    if d["upstreamCounters"][J01]["AUTHOR_ORCID_ASSERTIONS"] != 1:
        fail("S2 accepted-work DBLP-asserted ORCIDs are not 1 (12 s7.1)")
    return side, spec_line, ident_line, traced_line


def cross_check_seed(d):
    doc = json.loads(read(FIXTURE_EXPECTED).decode("utf-8"))
    uc = d["upstreamCounters"]
    msgs = []
    for run in doc["runs"]:
        c = run["counters"]
        want = {
            "J01 PUBLISHED_WORKS": (c[J01]["ScholarChainDblp"]["PUBLISHED_WORKS"]["after"],
                                    uc[J01]["PUBLISHED_WORKS"]),
            "J01 PUBLISHED_MENTIONS": (c[J01]["ScholarChainDblp"]["PUBLISHED_MENTIONS"]["after"],
                                       uc[J01]["PUBLISHED_MENTIONS"]),
            "J07 TEAMS": (c[J07]["ScholarChainDblp"]["TEAMS"]["after"], uc[J07]["TEAMS"]),
            "J07 TEAMS_SOLO": (c[J07]["ScholarChainDblp"]["TEAMS_SOLO"]["after"],
                               uc[J07]["TEAMS_SOLO"]),
            "J07 TEAMS_ZERO_AUTHOR": (c[J07]["ScholarChainDblp"]["TEAMS_ZERO_AUTHOR"]["after"]
                                      or 0, uc[J07]["TEAMS_ZERO_AUTHOR"]),
            "J08 EMITTED_PAIR": (c[J08]["ScholarChainIngest"]["EMITTED_PAIR"]["after"],
                                 uc[J08]["EMITTED_PAIR"]),
            "J08 DUPLICATE": (c[J08]["ScholarChainIngest"]["DUPLICATE"]["after"],
                              uc[J08]["DUPLICATE"]),
            "outcome pairBudget": (run["outcomeScalars"]["pairBudget"]["after"],
                                   uc["outcome"]["pairBudget"]),
        }
        for k, (theirs, mine) in want.items():
            if theirs != mine:
                fail("seed %s: %r here, %r in %s (%s)" % (k, mine, theirs, FIXTURE_EXPECTED,
                                                          run["name"]))
        # The extra lines of that file (works 0002 and 0005 under dblp-slice-v2) are reproduced
        # byte for byte by this renderer at that run's RunId and snapshot.
        acc = {o["key"]: o for o in d["accepted"]}
        for job, outs in run["extraLines"].items():
            for output, lines in outs.items():
                if output not in ("works", "teams", "authorships", "pairs"):
                    continue
                mine = []
                for k in doc["newlyAcceptedKeys"]:
                    mine += row_lines(acc[k], run["snapshot"], run["runId"], POLICY_V2)[output]
                if sort_u8(mine) != sort_u8(lines):
                    fail("seed: %s/%s extra lines of %s differ" % (job, output, run["name"]))
        msgs.append(run["name"])
    return ("PASS: seed counters (PUBLISHED_WORKS 6, PUBLISHED_MENTIONS 12, TEAMS 6, TEAMS_SOLO 1, "
            "EMITTED_PAIR 7, DUPLICATE 0, pairBudget 7) and the works/teams/authorships/pairs "
            "extra lines of %s agree with %s" % (" and ".join(msgs), FIXTURE_EXPECTED))


def seed_c7(d):
    """16 C-7: the two Fixture Author Alpha mentions (work-0001, work-0002)."""
    alpha = []
    for o in d["accepted"]:
        for m in o["authors"]:
            if m["rawName"] == "Fixture Author Alpha":
                alpha.append((o, m))
    if [o["key"] for o, _ in alpha] != ["fixture/synthetic/work-0001",
                                        "fixture/synthetic/work-0002"]:
        fail("C-7: Fixture Author Alpha is not on exactly work-0001 and work-0002")
    ids = [m["mentionId"] for _, m in alpha]
    if len(set(ids)) != 2:
        fail("C-7: the two Alpha mention IDs are equal")
    if any(m["sourceAuthorIds"] != ["9999-9999-9999-0001"] for _, m in alpha):
        fail("C-7: an Alpha mention lacks sourceAuthorIds [9999-9999-9999-0001]")
    between = [x for _, x in d["rows"]["pairs"]
               if {json.loads(x)["mentionIdA"], json.loads(x)["mentionIdB"]} == set(ids)]
    if between:
        fail("C-7: a pair joins the two Alpha mentions")
    auth = {json.loads(x)["mentionId"]: json.loads(x) for _, x in d["rows"]["authorships"]}
    same_orcid = [m["mentionId"] for o in d["accepted"] for m in o["authors"]
                  if "9999-9999-9999-0001" in m["sourceAuthorIds"]]
    return collections.OrderedDict([
        ("case", "16 C-7: the same DBLP-asserted ORCID token on two works stays two distinct "
                 "mention nodes with no edge, no merge and no shared derived key (12 s3.3)"),
        ("rawName", "Fixture Author Alpha"),
        ("mentions", [collections.OrderedDict([
            ("workId", o["workId"]), ("position", m["position"]), ("mentionId", m["mentionId"]),
            ("sourceAuthorIds", m["sourceAuthorIds"]),
            ("authorshipResearcherId", auth[m["mentionId"]]["researcherId"]),
            ("authorshipResolution", auth[m["mentionId"]]["resolution"]),
            ("authorshipConfidence", auth[m["mentionId"]]["confidence"])]) for o, m in alpha]),
        ("mentionIdsDistinct", True),
        ("pairsBetweenThem", 0),
        ("mentionsCarryingToken9999-9999-9999-0001", same_orcid),
        ("assertedIn", "4J-E GraphCandidateExportAdversarialSpec, through a J09 run over the seed "
                       "fixture (16 C-7)"),
    ])


# ---- assembling the expected document --------------------------------------------------------------

INPUTS = [
    # name, path, declarations, evidence class, snapshot, input code, charset, sample label
    ("S2", S2_XML, None, "REAL_RESERIALIZED", "2026-10-03", "02", "UTF-8",
     "the tracked re-serialized DBLP sample"),
    ("S1", RAW_PART, DECLARATIONS, "REAL_RAW_EXTRACT", "2026-10-03-raw-s1", "01", "ISO-8859-1",
     "the tracked raw DBLP subset, part 01, with its declarations"),
    ("SYNTHETIC", SYN_XML, None, "SYNTHETIC", "graph-export-synthetic", "0a", "UTF-8",
     "the generated synthetic graph-export input (12 s7.2, 14 B-5, B-10)"),
    ("SEED", SEED_XML, None, "SYNTHETIC", "fixture-synthetic", "0b", "UTF-8",
     "the tracked seed fixture (16 C-7)"),
]


def input_document(spec, syn_bytes, checks):
    name, path, decl_path, evidence, snapshot, code, charset, label = spec
    data = syn_bytes if name == "SYNTHETIC" else read(path)
    decl = read(decl_path) if decl_path else None
    records, root = frame(data, decl, charset)
    outcomes = [assemble(r, ACCEPTED_V2, charset) for r in records]
    up, up2 = pinned_run_id(code, "upstream", "01"), pinned_run_id(code, "upstream", "02")
    ex, ex2 = pinned_run_id(code, "export", "01"), pinned_run_id(code, "export", "02")
    d = derive(name, outcomes, snapshot, up, POLICY_V2)
    d_alt = derive(name, outcomes, snapshot, up2, POLICY_V2)
    tables = [table_doc(t, d["rows"][t], d_alt["rows"][t]) for t in TABLES]
    hand = hand_compare(name, d, tables)
    if name == "S1":
        checks.append(("S1 sidecar", cross_check_s1_sidecar(data, decl, records)))
        checks.append(("S1 per record and J07/J08 counters",
                       cross_check_s1_expected(outcomes, d)))
    elif name == "S2":
        if root != "dblp-real-sample":
            fail("S2 root element is not dblp-real-sample")
        for k, v in zip(("S2 sidecar", "S2 tracked-spec hand counts", "S2 identifier-demo",
                         "12 s3.4 traced example"), cross_check_s2(data, records, outcomes, d)):
            checks.append((k, v))
    elif name == "SEED":
        checks.append(("seed fixture", cross_check_seed(d)))
    if name != "S2" and root != "dblp":
        fail(name + ": root element is not dblp")
    if any(o["decision"] != "ACCEPTED" for o in outcomes) and name != "S1":
        fail(name + ": a record was rejected")
    checks.append((name + " hand-count rule", "PASS: %d quantities agree with the hand values"
                   % len(hand)))
    content = manifest_content(evidence, snapshot, tables, d["counts"])
    content_text = jdump(content)
    inp = collections.OrderedDict([("path", path), ("bytes", len(data)),
                                   ("sha256", digest_of(data))])
    doc = collections.OrderedDict([
        ("name", name),
        ("description", label),
        ("input", inp),
        ("declarations", None if decl is None else collections.OrderedDict([
            ("path", decl_path), ("bytes", len(decl)), ("sha256", digest_of(decl))])),
        ("evidenceClass", evidence),
        ("snapshot", snapshot),
        ("upstreamPolicyVersion", POLICY_V2),
        ("exportPolicyVersion", EXPORT_POLICY),
        ("pinnedRunIds", collections.OrderedDict([
            ("upstreamRunId", up), ("exportRunId", ex),
            ("alternateUpstreamRunId", up2), ("alternateExportRunId", ex2)])),
        ("upstreamRunParameters", "J01/J07/J08 with --declarations " + decl_path
         if decl_path else "J01/J07/J08 with no declarations option"),
        ("records", collections.OrderedDict([
            ("framed", len(records)),
            ("accepted", len(d["accepted"])),
            ("rejected", collections.OrderedDict(sorted(collections.Counter(
                o["rejectReason"] for o in outcomes if o["decision"] == "REJECTED").items())))])),
        ("counts", d["counts"]),
        ("teamSizeHistogram", collections.OrderedDict((str(k), v)
                                                      for k, v in d["histogram"].items())),
        ("upstreamCounters", d["upstreamCounters"]),
        ("handCountComparison", hand),
        ("tables", tables),
        ("manifestContent", collections.OrderedDict([
            ("text", content_text), ("sha256", digest_of(u8(content_text))),
            ("note", "the predicted run-invariant content object, compact, in the field order "
                     "and nesting of the vector generator's assumptions; valid only if "
                     "domain-engineer's graph-export-manifest-v1 matches those vectors")])),
        ("mentionIdsPerWork", [collections.OrderedDict([
            ("workId", o["workId"]), ("year", o["year"]), ("partition", label_of(o["year"])),
            ("teamSize", o["teamSize"]),
            ("mentions", [collections.OrderedDict([
                ("position", m["position"]), ("rawName", m["rawName"]),
                ("rawNameCodePoints", ["U+%04X" % ord(c) for c in m["rawName"]]
                 if any(ord(c) > 0x7F for c in m["rawName"]) else None),
                ("normalizedName", m["normalizedName"]),
                ("sourceAuthorIds", m["sourceAuthorIds"]),
                ("mentionId", m["mentionId"])]) for m in o["authors"]])])
            for o in d["accepted"]]),
    ])
    if name == "SEED":
        doc["c7"] = seed_c7(d)
        checks.append(("seed C-7", "PASS: two distinct Alpha mention IDs, each with "
                       "sourceAuthorIds [9999-9999-9999-0001], no pair between them"))
    return doc


INTERPRETATIONS = [
    "every exported row is the upstream J01 works, J07 teams and authorships, or J08 pairs line "
    "byte for byte (12 s3.1); J09's own RunId and policy appear only in the manifest (OD-2), so "
    "the predicted rows carry the pinned upstream RunId, the snapshot and dblp-slice-v2",
    "the partition of a row is its own year field: year=YYYY (four digits, 1000..9999) or "
    "year=__HIVE_DEFAULT_PARTITION__ for a null year; only non-empty partitions are listed, "
    "ascending by unsigned UTF-8, so the null partition sorts last",
    "counts are derived from the rows they name: workNodeCount = works lines; mentionNodeCount = "
    "authoredEdgeCount = authorships lines; mentionPairEdgeCount = pairs lines; "
    "isolatedMentionCount = authorships mentions of pair-degree 0 in pairs; zeroAuthorWorkCount = "
    "works with no authorships row; each is then cross-checked against the teams-based identity "
    "of 16 C-4 (L1-L7)",
    "masking (12 s4.2, 14 B-4): parse, require the canonical line, walk each M path, require "
    "every terminal to be a RunId string, replace it with the JSON string MASKED-RUN-ID, render "
    "compactly; [*] over an empty array matches vacuously",
    "maskedDigest = sha256: + hex SHA-256 of the masked lines sorted by unsigned UTF-8 bytes, each "
    "followed by LF, duplicates kept; unmaskedDigest is the same over the unmasked lines; an "
    "empty table is the empty byte string",
    "the per-partition lines are listed sorted by unsigned UTF-8; no part-file split is "
    "predicted, so 4J-C compares them as a multiset per table and partition",
    "the alternate RunIds (attempt 02) give equal masked digests and different unmasked digests; "
    "this tool checks that for every table",
    "J01 record rules, IDs, normalization and the row renderer are copied from the 4F tool; the "
    "row byte format is proven by --format-proof on three tracked runs",
]


def render_expected(syn_bytes):
    checks = [("mention-ID formula", check_id_vectors())]
    inputs = [input_document(spec, syn_bytes, checks) for spec in INPUTS]
    doc = collections.OrderedDict([
        ("generator", GENERATOR),
        ("command", COMMAND),
        ("workOrder", WORK_ORDER),
        ("authority", "phase-4j 12 s3, s4, s7 as amended by 14 B-2, B-3, B-4, B-5, B-10 and 16 "
                      "C-4, C-7; 17 s2; 19 S-2 as corrected by 20; human order 18 item 3; "
                      "JOBS.md J01/J07/J08"),
        ("job", J09),
        ("exportPolicyVersion", EXPORT_POLICY),
        ("maskToken", MASK_TOKEN),
        ("maskedPaths", MASKED_PATHS),
        ("partitionColumn", "year"),
        ("nullPartitionValue", NULL_PARTITION),
        ("emptyContentDigest", EMPTY_DIGEST),
        ("pinnedRunIdRule", "run- + 24 zeros + 4a + input code (02 S2, 01 S1, 0a synthetic, 0b "
                            "seed) + role code (0d upstream DBLP run, 0e J09 export run) + "
                            "attempt (01 pinned, 02 alternate)"),
        ("interpretations", INTERPRETATIONS),
        ("crossChecks", [collections.OrderedDict([("check", k), ("result", v)])
                         for k, v in checks]),
        ("inputs", inputs),
    ])
    return json.dumps(doc, indent=1, ensure_ascii=True) + "\n", checks


# ---- --format-proof --------------------------------------------------------------------------------

PROOFS = [
    # (label, run directory under PHASE4F_RAW, input, policy, accepted types, required)
    ("baseline/fixture-r1", "baseline/fixture-r1/runs/snapshot=fixture-synthetic/"
     "run=run-4f000000000000000000000000000b01", SEED_XML, POLICY_V1, ACCEPTED_V1, True),
    ("after-2/fixture-r1", "after-2/fixture-r1/runs/snapshot=fixture-synthetic/"
     "run=run-4f000000000000000000000000000b01", SEED_XML, POLICY_V2, ACCEPTED_V2, False),
    ("after-2/real-r1", "after-2/real-r1/runs/snapshot=2026-10-03/"
     "run=run-4f000000000000000000000000000a01", S2_XML, POLICY_V2, ACCEPTED_V2, False),
]
OUTPUTS = [(J01, "works"), (J01, "mentions"), (J07, "teams"), (J07, "authorships"),
           (J08, "pairs")]


def recorded_lines(d):
    out = []
    for f in sorted(os.listdir(d)):
        if not f.startswith("part-"):
            continue
        with open(os.path.join(d, f), "rb") as fh:
            b = fh.read()
        if b and not b.endswith(b"\n"):
            raise SystemExit("format proof: %s/%s does not end with LF" % (d, f))
        if b"\r" in b:
            raise SystemExit("format proof: %s/%s holds a CR" % (d, f))
        out += [x + b"\n" for x in b.split(b"\n")[:-1]]
    return out


def format_proof():
    problems = []
    for label, rel, path, policy, types, required in PROOFS:
        base = os.path.join(os.getcwd(), PHASE4F_RAW, rel)
        snapshot = rel.split("snapshot=")[1].split("/")[0]
        run_id = rel.split("run=")[1]
        with open(os.path.join(base, "run-manifest.json"), "rb") as fh:
            man = json.loads(fh.read().decode("utf-8"))
        if man["policyVersion"] != policy or man["runId"] != run_id or \
                man["snapshot"] != snapshot or man["inputSha256"] != digest_of(read(path)):
            problems.append(label + ": run manifest does not name this input, policy or run")
            continue
        records, _ = frame(read(path), None, "UTF-8")
        outcomes = [assemble(r, types, "UTF-8") for r in records]
        rendered = {}
        for o in outcomes:
            if o["decision"] == "ACCEPTED":
                for k, ls in row_lines(o, snapshot, run_id, policy).items():
                    rendered.setdefault(k, []).extend(u8(x) + b"\n" for x in ls)
        for job, output in OUTPUTS:
            got = recorded_lines(os.path.join(base, job, "output", output))
            want = rendered.get(output, [])
            if sorted(got) != sorted(want):
                problems.append("%s %s/%s: %d recorded, %d rendered, byte multisets differ"
                                % (label, job, output, len(got), len(want)))
            else:
                print("identical byte lines: %s %s/%s (%d lines, %d bytes)%s"
                      % (label, job, output, len(got), sum(len(x) for x in got),
                         "" if required else " [supplementary]"))
    if problems:
        sys.stderr.write("FORMAT PROOF FAILED:\n  " + "\n  ".join(problems) + "\n")
        sys.exit(1)
    print("format proof: the renderer reproduces every recorded works, mentions, teams, "
          "authorships and pairs line byte for byte (key order, escaping, number text, LF) in "
          "%d tracked runs" % len(PROOFS))


# ---- main ----------------------------------------------------------------------------------------


def render_all():
    syn = synthetic_xml()
    text, checks = render_expected(syn)
    return {SYN_XML: syn, OUT: text.encode("utf-8")}, checks


if __name__ == "__main__":
    args = sys.argv[1:]
    if args not in ([], ["--check"], ["--format-proof"]):
        sys.stderr.write("usage: " + COMMAND + " [--check | --format-proof]\n")
        sys.exit(2)
    if args == ["--format-proof"]:
        format_proof()
        sys.exit(0)
    rendered, checks = render_all()
    for k, v in checks:
        print("cross-check %s: %s" % (k, v))
    root = os.getcwd()
    if args == ["--check"]:
        bad = []
        for path, b in sorted(rendered.items()):
            try:
                with open(os.path.join(root, path), "rb") as fh:
                    same = fh.read() == b
            except FileNotFoundError:
                same = False
            if not same:
                bad.append(path)
        if bad:
            sys.stderr.write("differs from regeneration: " + ", ".join(bad) + "\n")
            sys.exit(1)
        print("check: identical (%d files); %d cross-checks passed" % (len(rendered), len(checks)))
    else:
        for path, b in sorted(rendered.items()):
            full = os.path.join(root, path)
            os.makedirs(os.path.dirname(full), exist_ok=True)
            with open(full, "wb") as fh:
                fh.write(b)
            print("wrote " + path)
