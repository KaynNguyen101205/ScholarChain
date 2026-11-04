#!/usr/bin/env python3
"""Independent expected J01/J07/J08 values for the Phase 4F DBLP record types
(test-engineer, work order 4F-T1).

Run from the repository root as:

    python3 -I -B tests/adversarial/hadoop/tools/expected_dblp_types.py [--check | --format-proof]

Never import this file; -B keeps the interpreter from writing __pycache__. Standard library only
(hashlib, json, os, re, sys, unicodedata, xml.parsers.expat). It runs no Hadoop, no sbt and no
network, and reads nothing under the module source trees.

Without an option it writes five files under tests/adversarial/hadoop/src/test/resources/:
  expected/dblp-types-raw.expected.json          the tracked 40-record raw subset
  expected/dblp-types-fixture.expected.json      the extra lines of fixture-r1 and fixture-r2
  expected/dblp-types-adversarial.expected.json  the synthetic adversarial document
  dblp-types/adversarial-types.synthetic.xml     that document (generated here, byte-stable)
  dblp-types/nested-same-tag.refusal.synthetic.xml  a one-case refusal document
With --check it regenerates all five in memory and exits 1 if any committed file differs.
With --format-proof it renders the baseline fixture run (dblp-slice-v1, inproceedings only) with the
same line renderer and compares it, as a multiset per named output, with the recorded baseline tree
under docs/agent-runs/phase-04/phase-4f/raw/baseline/; it writes nothing.

Specification read (and nothing else):
  - phase-4f 22 (sections 3, 4, 8, 9) as amended by 24 (A-5, A-10, A-12), then 26 (B-1, B-3), with
    the binding clarification of 27 (extra lines are a multiset per named output);
  - the hadoop consult answers in phase-4f 21 (H1, H6, H8 Q1-Q12);
  - the hadoop module's JOBS.md (J01, J07, J08 and the Counters table), and the phase-4b2 frozen
    design section 5 and addendum 1 that 22 section 3 keeps unchanged (R2, R3, field rules);
  - the IdHash framing and the mention and booktitle-venue formulas of test-engineer's own
    tests/contracts/tools generators; the journal-venue preimage stated in the work order;
  - the tracked inputs and the dataset sidecar; the baseline output trees only for line formats.

Reference mechanism. The tracked declarations are injected into expat as an internal DOCTYPE subset
(J01 instead rewrites entity references before a StAX parse). Records are framed from expat depth-1
start and end byte positions, then every raw-subset record is cross-checked against the dataset
sidecar (offset, length, SHA-256, tag, key, author and editor counts, journal presence, shapes).

The script must not contain the module-tree path prefix; the work order checks that by text.
"""
import hashlib
import json
import os
import re
import sys
import unicodedata
import xml.parsers.expat

WORK_ORDER = "4F-T1"
GENERATOR = "tests/adversarial/hadoop/tools/expected_dblp_types.py"
COMMAND = "python3 -I -B " + GENERATOR

RAW_PART = "datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml"
RAW_META = "datasets/samples/dblp-raw/dblp-raw-subset-v1.meta.json"
DECLARATIONS = "datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd"
FIXTURE = "datasets/samples/fixtures/dblp-seed-works.synthetic.xml"
ID_VECTORS = "tests/contracts/src/test/resources/contracts/id-vectors.independent.json"
RES = "tests/adversarial/hadoop/src/test/resources"
OUT_RAW = RES + "/expected/dblp-types-raw.expected.json"
OUT_FIXTURE = RES + "/expected/dblp-types-fixture.expected.json"
OUT_ADV = RES + "/expected/dblp-types-adversarial.expected.json"
ADV_XML = RES + "/dblp-types/adversarial-types.synthetic.xml"
REFUSAL_XML = RES + "/dblp-types/nested-same-tag.refusal.synthetic.xml"
BASELINE = "docs/agent-runs/phase-04/phase-4f/raw/baseline"

POLICY_V1 = "dblp-slice-v1"
POLICY_V2 = "dblp-slice-v2"
FIXTURE_SNAPSHOT = "fixture-synthetic"
FIXTURE_RUNS = [
    ("fixture-r1", "run-4f000000000000000000000000000b01", 1),
    ("fixture-r2", "run-4f000000000000000000000000000b02", 2),
]
NEW_FIXTURE_KEYS = ["fixture/synthetic/work-0002", "fixture/synthetic/work-0005"]

J01 = "DblpExtractJob"
J07 = "PublicationTeamJob"
J08 = "CoauthorPairExpansionJob"

MAX_TOKEN = 512
MAX_EXCERPT = 256
TEAM_REPORT_THRESHOLD = 100

# ---- record types (22 section 3; 21 H1) ----------------------------------------------------------

LISTED = ["article", "inproceedings", "proceedings", "book", "incollection", "phdthesis",
          "mastersthesis", "www", "person", "data"]
ACCEPTED_V2 = ["article", "inproceedings", "proceedings", "book", "incollection", "phdthesis",
               "mastersthesis"]
ACCEPTED_V1 = ["inproceedings"]
VENUE_SOURCE = {"article": "journal", "inproceedings": "booktitle", "incollection": "booktitle",
                "proceedings": "booktitle", "book": None, "phdthesis": None, "mastersthesis": None}
VENUE_ELEMENTS = ["journal", "booktitle"]
OF_WHICH = {"editor": "EDITOR_NAMES", "school": "SCHOOL_ELEMENTS",
            "publisher": "PUBLISHER_ELEMENTS", "series": "SERIES_ELEMENTS",
            "crossref": "CROSSREF_ELEMENTS", "rel": "REL_ELEMENTS"}

# ---- the 59 J01 counters (21 Q12) ----------------------------------------------------------------

INGEST_J01 = ["INPUT", "ACCEPTED", "REJECTED", "DUPLICATE", "CONFLICT", "MISSING_KEY",
              "SCHEMA_FAILURE"]
REJECT_REASONS = ["RECORD_TOO_LARGE", "FORBIDDEN_DOCTYPE", "MALFORMED_XML",
                  "UNKNOWN_TOP_LEVEL_ELEMENT", "UNSUPPORTED_RECORD_TYPE", "UNRESOLVED_ENTITY",
                  "TOO_MANY_ENTITY_REFS", "MISSING_KEY", "INVALID_KEY", "MISSING_TITLE",
                  "MULTIPLE_TITLES", "INVALID_YEAR", "SOURCE_URL_NOT_TOKEN", "BLANK_AUTHOR",
                  "SOURCE_AUTHOR_ID_NOT_TOKEN", "MULTIPLE_VENUES", "SCHEMA_FAILURE"]
OTHERS = ["MENTIONS", "PUBLISHED_WORKS", "PUBLISHED_MENTIONS", "AUTHOR_ORCID_ASSERTIONS",
          "UNMAPPED_CHILD_ELEMENT", "UNMAPPED_RECORD_TEXT", "UNMAPPED_ATTRIBUTE",
          "SOURCE_URL_EXACT_DUPLICATE", "VENUE_NAME_VARIANT"]
DOI_OUTCOMES = ["DOI_POPULATED", "MULTI_DOI_WORK", "DOI_ABOVE_TOKEN_LIMIT", "DOI_CONTRACT_INVALID",
                "DOI_NOT_SHAPED"]
LINK = ["LINK_VALUES_INSPECTED", "LINK_VALUES_DOI_SHAPED", "LINK_VALUES_LEXICAL_LEFT"]
NEW_COUNTERS = ["EDITOR_NAMES", "EDITOR_ONLY_WORKS", "SCHOOL_ELEMENTS", "PUBLISHER_ELEMENTS",
                "SERIES_ELEMENTS", "CROSSREF_ELEMENTS", "REL_ELEMENTS", "VENUE_ELEMENT_NOT_SOURCE"]
DBLP_J01 = (["REJECT_" + r for r in REJECT_REASONS] + ["RECORD_TYPE_" + t for t in LISTED]
            + OTHERS + DOI_OUTCOMES + LINK + NEW_COUNTERS)
assert len(INGEST_J01) == 7 and len(REJECT_REASONS) == 17 and len(OTHERS) == 9
assert len(INGEST_J01) + len(DBLP_J01) == 59

# ---- IdHash framing and IDs ----------------------------------------------------------------------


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
    # Work order 4F-T1: "scholarchain.venue-journal", "v1", source wire, folded name.
    return hashed("scv1", "scholarchain.venue-journal", ["DBLP", folded_name])


def sha256_hex(b):
    return hashlib.sha256(b).hexdigest()


# ---- text-normalization-v1 and the token rule (as test-engineer's contract generators) -----------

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


# ---- framing and parsing with expat --------------------------------------------------------------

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
        self.nested = []        # (relative depth, name, attrs) below this child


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


def pairs(flat):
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
        gt = doc.index(b"/>", idx)          # an empty-element tag reports its end at its start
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
            st["rec"] = Record(name, pairs(attrs), idx - shift)
        elif d == 3:
            flush_record_text()
            st["child"] = Child(name, pairs(attrs), idx - shift - st["rec"].start)
        else:
            st["child"].nested.append((d - 3, name, pairs(attrs)))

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


# ---- shapes (vocabulary of the dataset sidecar) ---------------------------------------------------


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


# ---- J01 assembly --------------------------------------------------------------------------------


def excerpt_of(raw, charset):
    n = min(len(raw), MAX_EXCERPT)
    if charset == "UTF-8" and n < len(raw) and (raw[n] & 0xC0) == 0x80:
        raise SystemExit("an excerpt would cut a multibyte character; 21 Q11 is unverified, so "
                         "the reference refuses to predict it")
    return raw[:n].decode("utf-8" if charset == "UTF-8" else "latin-1")


def assemble(rec, accepted_types, charset):
    """One J01 outcome. Returns a dict with 'decision' and, when parsed, link tallies."""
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
        out["parsed"] = False
        return reject("UNSUPPORTED_RECORD_TYPE")
    out["parsed"] = True
    # LINK_VALUES_* apply to every parsed record of an accepted type, accepted or not (22 s3).
    links = [c.text for c in rec.children if c.name in ("ee", "url")]
    lex = [lexical_doi(v) for v in links]
    out["linkValues"] = {
        "inspected": len(links),
        "doiShaped": sum(1 for x in lex if x is not None and x[1]),
        "lexicalLeft": sum(1 for x in lex if x is None),
    }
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
        if not re.fullmatch(r"[0-9]{4}", years[0]) or int(years[0]) < 1000:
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
    # ---- accepted ----
    wid = work_id(key)
    urls, dup = [], 0
    for v in links:
        if v in urls:
            dup += 1
        else:
            urls.append(v)
    shaped = []
    for x in lex:
        if x is not None and x[1] and x[0] not in shaped:
            shaped.append(x[0])
    if not shaped:
        doi, outcome = None, "DOI_NOT_SHAPED"
    elif len(shaped) > 1:
        doi, outcome = None, "MULTI_DOI_WORK"
    elif utf16_length(shaped[0]) > MAX_TOKEN:
        doi, outcome = None, "DOI_ABOVE_TOKEN_LIMIT"
    elif not is_token(shaped[0]):
        doi, outcome = None, "DOI_CONTRACT_INVALID"
    else:
        doi, outcome = shaped[0], "DOI_POPULATED"
    mentions = []
    for i, a in enumerate(authors):
        orcids = [v for k, v in a.attrs if k == "orcid"]
        mentions.append({"position": i, "rawName": a.text, "normalizedName": folded(a.text),
                         "sourceAuthorIds": orcids,
                         "mentionId": mention_id(wid, i, a.text)})
    mapped = {"author", "title", "year", "ee", "url"} | ({source} if source else set())
    unmapped = [c.name for c in rec.children if c.name not in mapped]
    attrs = [k for k, _ in rec.attrs if k != "key"]
    for c in rec.children:
        attrs += [c.name + "@" + k for k, _ in c.attrs if not (c.name == "author" and k == "orcid")]
    deep_elements = [c.name + "/" + n for c in rec.children if c.name not in ("title",)
                     for _, n, _ in c.nested]
    deep_attrs = [c.name + "/" + n + "@" + k for c in rec.children for _, n, at in c.nested
                  for k, _ in at]
    editors = rec.kids("editor")
    n = len(authors)
    out.update({
        "decision": "ACCEPTED",
        "rejectReason": None,
        "workId": wid,
        "recordType": rec.tag,
        "title": titles[0],
        "normalizedTitle": folded(titles[0]),
        "year": year,
        "authors": mentions,
        "editorCount": len(editors),
        "zeroAuthor": n == 0,
        "editorOnly": n == 0 and len(editors) >= 1,
        "venue": venue,
        "venueId": venue["venueId"] if venue else None,
        "nonSourceVenueElements": [c.name for c in rec.children
                                   if c.name in VENUE_ELEMENTS and c.name != source],
        "doi": doi,
        "doiOutcome": outcome,
        "sourceUrls": urls,
        "sourceUrlExactDuplicates": dup,
        "unmappedChildElements": unmapped,
        "unmappedAttributes": attrs,
        "unmappedRecordTextRuns": sum(1 for t in rec.text_runs if not is_blank(t)),
        "elementsNestedInUnmappedChildren": deep_elements,
        "attributesNestedInChildren": deep_attrs,
        "teamSize": n,
        "pairs": n * (n - 1) // 2,
    })
    return out


def run_counters(outcomes):
    """J01, J07 and J08 ScholarChain counters for one run (absent = 0 here; presence is separate)."""
    j01 = {k: 0 for k in INGEST_J01 + DBLP_J01}
    venues = {}
    for o in outcomes:
        j01["INPUT"] += 1
        if o["tag"] in LISTED:
            j01["RECORD_TYPE_" + o["tag"]] += 1
        if o.get("parsed"):
            j01["LINK_VALUES_INSPECTED"] += o["linkValues"]["inspected"]
            j01["LINK_VALUES_DOI_SHAPED"] += o["linkValues"]["doiShaped"]
            j01["LINK_VALUES_LEXICAL_LEFT"] += o["linkValues"]["lexicalLeft"]
        if o["decision"] == "REJECTED":
            j01["REJECTED"] += 1
            j01["REJECT_" + o["rejectReason"]] += 1
            if o["rejectReason"] in ("MISSING_KEY", "SCHEMA_FAILURE"):
                j01[o["rejectReason"]] += 1
            continue
        j01["ACCEPTED"] += 1
        j01["MENTIONS"] += o["teamSize"]
        j01["AUTHOR_ORCID_ASSERTIONS"] += sum(1 for m in o["authors"] if m["sourceAuthorIds"])
        j01["UNMAPPED_CHILD_ELEMENT"] += len(o["unmappedChildElements"])
        j01["UNMAPPED_ATTRIBUTE"] += len(o["unmappedAttributes"])
        j01["UNMAPPED_RECORD_TEXT"] += o["unmappedRecordTextRuns"]
        j01["SOURCE_URL_EXACT_DUPLICATE"] += o["sourceUrlExactDuplicates"]
        j01[o["doiOutcome"]] += 1
        for name in o["unmappedChildElements"]:
            if name in OF_WHICH:
                j01[OF_WHICH[name]] += 1
        j01["VENUE_ELEMENT_NOT_SOURCE"] += len(o["nonSourceVenueElements"])
        j01["EDITOR_ONLY_WORKS"] += 1 if o["editorOnly"] else 0
        if o["venue"]:
            venues.setdefault(o["venueId"], set()).add(o["venue"]["name"])
    accepted = [o for o in outcomes if o["decision"] == "ACCEPTED"]
    keys = [o["workId"] for o in accepted]
    assert len(keys) == len(set(keys)), "no tracked or synthetic input repeats a key"
    j01["PUBLISHED_WORKS"] = len(accepted)
    j01["PUBLISHED_MENTIONS"] = j01["MENTIONS"]
    j01["VENUE_NAME_VARIANT"] = sum(1 for v in venues.values() if len(v) > 1)
    assert j01["INPUT"] == j01["ACCEPTED"] + j01["REJECTED"]
    assert sum(j01[k] for k in DOI_OUTCOMES) == j01["ACCEPTED"]
    sizes = [o["teamSize"] for o in accepted]
    j07 = {"INPUT": len(accepted), "ACCEPTED": len(accepted), "TEAMS": len(accepted),
           "TEAMS_ZERO_AUTHOR": sum(1 for n in sizes if n == 0),
           "TEAMS_SOLO": sum(1 for n in sizes if n == 1),
           "OVERSIZE_AUTHOR_TEAM": sum(1 for n in sizes if n > TEAM_REPORT_THRESHOLD)}
    budget = sum(n * (n - 1) // 2 for n in sizes)
    j08 = {"INPUT": len(accepted), "ACCEPTED": budget, "EMITTED_PAIR": budget, "DUPLICATE": 0}
    group_max = max([1] + [len(v) for v in venues.values()]) if accepted else 0
    scalars = {"teams": len(accepted), "maxTeamSize": max(sizes) if sizes else 0,
               "largestPairExpansion": max([n * (n - 1) // 2 for n in sizes]) if sizes else 0,
               "pairBudget": budget, "maxGroupDistinctValues": group_max}
    return j01, j07, j08, scalars, venues


def venue_list(outcomes):
    seen = {}
    for o in outcomes:
        if o["decision"] == "ACCEPTED" and o["venue"]:
            v = o["venue"]
            k = (v["venueId"], v["name"])
            seen.setdefault(k, {"venueId": v["venueId"], "name": v["name"],
                                "normalizedName": v["normalizedName"],
                                "venueType": v["venueType"], "sourceElement": v["sourceElement"],
                                "works": 0})
            seen[k]["works"] += 1
    return sorted(seen.values(), key=lambda x: (x["venueId"].encode("utf-8"),
                                                x["name"].encode("utf-8")))


def per_type(outcomes):
    out = {t: 0 for t in ACCEPTED_V2}
    for o in outcomes:
        if o["decision"] == "ACCEPTED":
            out[o["recordType"]] += 1
    return out


def public_record(o):
    """The per-record view written to the expected files."""
    if o["decision"] == "REJECTED":
        return {"key": o["key"], "tag": o["tag"], "decision": "REJECTED",
                "rejectReason": o["rejectReason"], "parsed": o.get("parsed", False),
                "linkValues": o.get("linkValues"),
                "reject": {"offsetBasis": "FILE_BYTE", "offset": o["offset"],
                           "byteLength": o["byteLength"], "sha256": o["sha256"],
                           "excerpt": o["excerpt"]}}
    r = {k: o[k] for k in ["key", "tag", "decision", "rejectReason", "workId", "recordType",
                           "title", "normalizedTitle", "year", "authors", "editorCount",
                           "zeroAuthor", "editorOnly", "venue", "nonSourceVenueElements", "doi",
                           "doiOutcome", "sourceUrls", "linkValues", "unmappedChildElements",
                           "unmappedAttributes", "unmappedRecordTextRuns", "teamSize", "pairs"]}
    r["frame"] = {"offset": o["offset"], "byteLength": o["byteLength"], "sha256": o["sha256"]}
    return r


# ---- code-point table (20 T4) --------------------------------------------------------------------


def cps(s):
    return ["U+%04X" % ord(c) for c in s]


def code_point_table(strings):
    points, seqs = {}, {}
    for s in strings:
        if s is None or all(ord(c) < 0x80 for c in s):
            continue
        n = nfc(s)
        seqs[s] = {"input": s, "inputCodePoints": cps(s), "nfc": cps(n),
                   "toLowerCaseRootOfNfc": cps(n.lower()), "nfcOfThat": cps(nfc(n.lower()))}
        for c in s:
            if ord(c) >= 0x80:
                points[ord(c)] = {"codePoint": "U+%04X" % ord(c),
                                  "name": unicodedata.name(c, "<unnamed>"),
                                  "nfcAlone": cps(nfc(c)), "toLowerCaseRoot": cps(c.lower())}
    return {
        "assertedAgainst": "JDK 17 java.text.Normalizer NFC and String.toLowerCase(Locale.ROOT) "
                           "(20 T4); this table was computed with Python " +
                           sys.version.split()[0] + ", unicodedata " + unicodedata.unidata_version,
        "codePoints": [points[k] for k in sorted(points)],
        "strings": [seqs[k] for k in sorted(seqs, key=lambda x: x.encode("utf-8"))],
    }


def expected_strings(records):
    out = []
    for r in records:
        if r["decision"] != "ACCEPTED":
            continue
        out += [r["title"], r["normalizedTitle"]]
        for m in r["authors"]:
            out += [m["rawName"], m["normalizedName"]]
        if r["venue"]:
            out += [r["venue"]["name"], r["venue"]["normalizedName"]]
    return out


# ---- inputs --------------------------------------------------------------------------------------


def read(path):
    with open(os.path.join(os.getcwd(), path), "rb") as fh:
        return fh.read()


def file_info(path, data):
    return {"path": path, "bytes": len(data), "sha256": "sha256:" + sha256_hex(data)}


def check_own_vectors():
    doc = json.loads(read(ID_VECTORS).decode("utf-8"))
    v = [x for x in doc["vectors"] if x["name"] == "venue-name"][0]
    got = booktitle_venue_id(v["fields"][1])
    if v["fields"][0] != "DBLP" or got != v["id"]:
        raise SystemExit("booktitle venue formula disagrees with " + ID_VECTORS)
    m = [x for x in doc["vectors"] if x["name"] == "mention-ascii"][0]
    if mention_id(*m["fields"][:1], int(m["fields"][1]), m["fields"][2]) != m["id"]:
        raise SystemExit("mention formula disagrees with " + ID_VECTORS)


# ---- raw subset ----------------------------------------------------------------------------------

G1_SHAPES = [
    # (shape, A-12 label, where it is mapped, counter that counts it when not mapped)
    ("entity_reference", "mapped", "title text and author names", None),
    ("title_markup_i", "mapped", "title text", None),
    ("title_markup_sub", "mapped", "title text", None),
    ("title_markup_sup", "mapped", "title text", None),
    ("title_markup_tt", "mapped", "title text", None),
    ("homonym_number_name", "mapped", "author rawName and normalizedName", None),
    ("author_orcid_attribute", "mapped", "sourceAuthorIds", None),
    ("several_ee", "mapped", "sourceUrls and doi", None),
    ("journal", "mapped", "venue (journal namespace)", None),
    ("authored_article_with_journal", "mapped", "work, mentions and journal venue", None),
    ("editor", "counted-only", None, "EDITOR_NAMES"),
    ("crossref", "counted-only", None, "CROSSREF_ELEMENTS"),
    ("ee_type_attribute", "counted-only", None, "UNMAPPED_ATTRIBUTE"),
    ("cdate", "counted-only", None, "UNMAPPED_ATTRIBUTE"),
    ("rel", "not-eligible", None, "REL_ELEMENTS"),
    ("multiline_title", "not-found", None, None),
]


def g1_position(rec, o, shape):
    """'mapped', 'counted' or None for one accepted-type record and one shape."""
    authors_raw = [c for c in rec.kids("author")]
    if shape == "entity_reference":
        kids = entity_children(rec)
        if not kids:
            return None
        return "mapped" if any(k in ("title", "author") for k in kids) else "counted"
    if shape.startswith("title_markup_"):
        n = shape[len("title_markup_"):]
        return "mapped" if any(x == n for t in rec.kids("title") for _, x, _ in t.nested) else None
    if shape == "homonym_number_name":
        if any(HOMONYM.search(a.text) for a in authors_raw):
            return "mapped"
        if any(HOMONYM.search(e.text) for e in rec.kids("editor")):
            return "counted"
        return None
    if shape == "author_orcid_attribute":
        return "mapped" if any(k == "orcid" for a in authors_raw for k, _ in a.attrs) else None
    if shape == "several_ee":
        return "mapped" if len(rec.kids("ee")) >= 2 else None
    if shape == "journal":
        if not rec.kids("journal"):
            return None
        return "mapped" if VENUE_SOURCE.get(rec.tag) == "journal" else "counted"
    if shape == "authored_article_with_journal":
        return "mapped" if rec.tag == "article" and rec.kids("journal") and authors_raw else None
    if shape == "editor":
        return "counted" if rec.kids("editor") else None
    if shape == "crossref":
        return "counted" if rec.kids("crossref") else None
    if shape == "ee_type_attribute":
        return "counted" if any(k == "type" for e in rec.kids("ee") for k, _ in e.attrs) else None
    if shape == "cdate":
        return "counted" if rec.attr("cdate") is not None else None
    if shape == "rel":
        return "counted" if rec.kids("rel") else None
    if shape == "multiline_title":
        return "mapped" if any("\n" in t.text for t in rec.kids("title")) else None
    raise AssertionError(shape)


def g1_table(records, outcomes):
    rows = []
    for shape, label, where, counter in G1_SHAPES:
        mapped, counted, rejected = [], [], []
        for rec, o in zip(records, outcomes):
            pos_shape = shape
            if o["decision"] == "REJECTED":
                s = shapes_of(rec)
                probe = {"several_ee": "several_ee_or_ee_type_attribute",
                         "ee_type_attribute": "several_ee_or_ee_type_attribute"}.get(shape, shape)
                if probe in s:
                    rejected.append(o["key"])
                continue
            pos = g1_position(rec, o, pos_shape)
            if pos == "mapped":
                mapped.append(o["key"])
            elif pos == "counted":
                counted.append(o["key"])
        rows.append({"shape": shape, "label": label, "mappedInto": where, "counter": counter,
                     "acceptedKeysMapped": mapped, "acceptedKeysCountedOnly": counted,
                     "rejectedKeysOnly": rejected})
    for r in rows:
        if r["label"] == "mapped" and not r["acceptedKeysMapped"]:
            raise SystemExit("a mapped G1 shape has no accepted-type record: " + r["shape"])
        if r["shape"] == "rel" and (r["acceptedKeysMapped"] or r["acceptedKeysCountedOnly"]):
            raise SystemExit("rel now appears in an accepted-type record; 22 s9 must be revisited")
        if r["shape"] == "multiline_title" and (r["acceptedKeysMapped"] or r["rejectedKeysOnly"]):
            raise SystemExit("multiline_title now appears; 22 s9 must be revisited")
    return rows


def cross_check_sidecar(data, decl, records, meta):
    problems = []
    part = meta["subset"]["parts"][0]
    if part["path"] != RAW_PART or part["bytes"] != len(data) or \
            part["sha256"] != sha256_hex(data):
        problems.append("part bytes or SHA-256 differ from the sidecar")
    if meta["declarations"]["sha256"] != sha256_hex(decl) or \
            meta["declarations"]["bytes"] != len(decl):
        problems.append("declarations differ from the sidecar")
    side = part["records"]
    if len(side) != len(records) or meta["subset"]["records"] != len(records):
        problems.append("record count %d differs from the sidecar" % len(records))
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
        raise SystemExit("sidecar cross-check failed:\n  " + "\n  ".join(problems))
    return len(side)


def presence_convention():
    return ("every J01 counter of the 59 is listed with its value; a counter absent from a run's "
            "counters equals 0 (CounterTally skips 0), so a listed 0 may be absent")


def counters_doc(j01, j07, j08):
    return {
        "J01": {"ScholarChainIngest": {k: j01[k] for k in INGEST_J01},
                "ScholarChainDblp": {k: j01[k] for k in DBLP_J01},
                "newCountersOf22s8": {k: j01[k] for k in NEW_COUNTERS}},
        "J07": {"ScholarChainIngest": {"INPUT": j07["INPUT"], "ACCEPTED": j07["ACCEPTED"],
                                       "OVERSIZE_AUTHOR_TEAM": j07["OVERSIZE_AUTHOR_TEAM"]},
                "ScholarChainDblp": {"TEAMS": j07["TEAMS"],
                                     "TEAMS_ZERO_AUTHOR": j07["TEAMS_ZERO_AUTHOR"],
                                     "TEAMS_SOLO": j07["TEAMS_SOLO"]}},
        "J08": {"ScholarChainIngest": {k: j08[k] for k in
                                       ["INPUT", "ACCEPTED", "EMITTED_PAIR", "DUPLICATE"]}},
        "absentEqualsZero": presence_convention(),
    }


COMMON_INTERPRETATIONS = [
    "R1 (22 s3): accepted article, inproceedings, proceedings, book, incollection, phdthesis, "
    "mastersthesis; www, person and data are UNSUPPORTED_RECORD_TYPE rejects, never parsed, so "
    "they add to no LINK, assembly or new counter; RECORD_TYPE_<tag> counts every listed tag",
    "venue source (22 s3, 21 H1/Q7): article journal -> journal ID, venueType journal; "
    "inproceedings, incollection, proceedings booktitle -> booktitle ID, venueType null; book, "
    "phdthesis, mastersthesis none. MULTIPLE_VENUES compares the source element's raw exact text "
    "(Q5); a blank single source value is SCHEMA_FAILURE (21 H1)",
    "journal ID: scv1: + first 32 hex of SHA-256 over IdHash fields scholarchain.venue-journal, "
    "v1, DBLP, folded name; booktitle ID: the same with scholarchain.venue; mention ID mnt1 over "
    "workId, position, rawName; workId dblp:<key>",
    "UNMAPPED_CHILD_ELEMENT counts direct children of the record (depth 2) other than author, "
    "title, year, ee, url and the type's venue source element; editor, school, publisher, series, "
    "crossref, rel and a non-source journal or booktitle are counted there and also in their own "
    "'of which' counter (22 s3, Q1-Q4); markup nested in a title is title text (A-12 'mapped'), "
    "not a child element",
    "UNMAPPED_ATTRIBUTE counts every attribute on the record element and on its direct children, "
    "except key on the record and orcid on an author (phase-4b2 addendum item 15, Q2, Q3)",
    "UNMAPPED_RECORD_TEXT counts non-whitespace text runs directly in the record element; the "
    "whitespace between children is not a run (the baseline fixture run, indented, has no such "
    "counter)",
    "the assembly counters (MENTIONS to SOURCE_URL_EXACT_DUPLICATE) and the eight new counters "
    "count accepted records only; LINK_VALUES_* count every ee and url value of every parsed "
    "record of an accepted type, accepted or not",
    "title is the exact concatenated character data of the single distinct title (nested markup "
    "concatenated with no separator); rawName is the exact author text; normalizedTitle and "
    "normalizedName are text-normalization-v1 folded; homonymSuffix is always null (R2)",
    "year: four ASCII digits; no tracked or synthetic year lies near the contract bounds, so "
    "the exact bounds do not affect any value here",
    "doi by R3: lexicalDoi on each ee and url value, distinct normalized shaped values; exactly "
    "one and a token -> populated",
    "a SCHEMA_FAILURE reject adds 1 to REJECT_SCHEMA_FAILURE and 1 to ScholarChainIngest "
    "SCHEMA_FAILURE, as a MISSING_KEY reject adds to both MISSING_KEY counters (phase-4b2 s10)",
    "only direct author children become authors (C1 of 17, 22 s3): an author inside an editor, "
    "a nested record-type element or any other child never becomes a mention",
    "zero-author works, editor-only or not, are accepted works, reported separately and never "
    "counted toward the 100,000-work minimum (22 s3)",
]


def raw_document():
    data = read(RAW_PART)
    decl = read(DECLARATIONS)
    meta = json.loads(read(RAW_META).decode("utf-8"))
    records, root = frame(data, decl, "ISO-8859-1")
    assert root == "dblp"
    n = cross_check_sidecar(data, decl, records, meta)
    outcomes = [assemble(r, ACCEPTED_V2, "ISO-8859-1") for r in records]
    for o in outcomes:
        if o["decision"] == "ACCEPTED" and (o["elementsNestedInUnmappedChildren"] or
                                            o["attributesNestedInChildren"]):
            raise SystemExit("raw record %s has nested unmapped content; an open question "
                             "would decide its counters" % o["key"])
    j01, j07, j08, scalars, _ = run_counters(outcomes)
    recs = [public_record(o) for o in outcomes]
    for i, r in enumerate(recs):
        r["index"] = i
    teams = [{"workId": o["workId"], "teamSize": o["teamSize"]}
             for o in outcomes if o["decision"] == "ACCEPTED"]
    accepted = [o for o in outcomes if o["decision"] == "ACCEPTED"]
    doc = {
        "generator": GENERATOR,
        "command": COMMAND,
        "workOrder": WORK_ORDER,
        "authority": "phase-4f 22 s3/s4/s8/s9 as amended by 24 A-5/A-10/A-12 and 26 B-1/B-3, "
                     "with 27; 21 H1/H6/H8; JOBS.md J01/J07/J08",
        "evidenceClass": "REAL_DBLP_RAW_VERBATIM_SUBSET",
        "inputs": {"part": file_info(RAW_PART, data), "declarations": file_info(DECLARATIONS, decl),
                   "sidecar": file_info(RAW_META, read(RAW_META)),
                   "runParameters": "--declarations " + DECLARATIONS + "; design bounds; any "
                                    "snapshot and run ID (no value below depends on them)"},
        "sidecarCrossCheck": "PASS: %d records agree on key, tag, part offset, byte length, "
                             "SHA-256, author and editor counts, journal presence and shapes" % n,
        "policyVersion": POLICY_V2,
        "interpretations": COMMON_INTERPRETATIONS,
        "openQuestions": [],
        "records": recs,
        "summary": {
            "records": len(outcomes),
            "acceptedPerRecordType": per_type(outcomes),
            "rejectedPerTag": {t: sum(1 for o in outcomes if o["decision"] == "REJECTED"
                                      and o["tag"] == t) for t in ["www", "person", "data"]},
            "zeroAuthorWorks": sum(1 for o in accepted if o["zeroAuthor"]),
            "editorOnlyWorks": sum(1 for o in accepted if o["editorOnly"]),
            "zeroAuthorNotEditorOnly": sum(1 for o in accepted
                                           if o["zeroAuthor"] and not o["editorOnly"]),
            "worksWithJournalVenue": sum(1 for o in accepted if o["venue"] and
                                         o["venue"]["sourceElement"] == "journal"),
            "worksWithBooktitleVenue": sum(1 for o in accepted if o["venue"] and
                                           o["venue"]["sourceElement"] == "booktitle"),
            "worksWithoutVenue": sum(1 for o in accepted if not o["venue"]),
        },
        "venues": venue_list(outcomes),
        "counters": counters_doc(j01, j07, j08),
        "J07": {"teams": teams, "teamCount": len(teams),
                "maxTeamSize": scalars["maxTeamSize"]},
        "J08": {"pairCount": j08["EMITTED_PAIR"],
                "largestPairExpansion": scalars["largestPairExpansion"]},
        "outcomeScalars": scalars,
        "G1": {
            "rule": "22 s9 and 24 A-12: a shape may be named in the closure statement only when "
                    "J01 parses it in a committed test on these real raw bytes, against these "
                    "independent values; 'mapped' shapes need acceptedKeysMapped, counted-only "
                    "shapes are counted, not mapped",
            "shapes": g1_table(records, outcomes),
        },
        "codePointTable": code_point_table(expected_strings(recs)),
    }
    return doc


# ---- synthetic adversarial document --------------------------------------------------------------


def hundred_and_one():
    return "".join("<author>Crowd Member %03d</author>" % i for i in range(1, 102))


ADV_RECORDS = [
    # (case, record text)
    ("editor-only proceedings with a booktitle venue; editor orcid and series href unmapped",
     '<proceedings mdate="2020-01-01" key="adv4f/proc/editor-only">'
     '<editor orcid="0000-0002-0000-0001">Edith Editor</editor><editor>Eddie Editor 0002</editor>'
     "<title>Proceedings Edited Only.</title><publisher>Adversarial Press</publisher>"
     '<year>2020</year><series href="db/series/adv/index.html">Adversarial Series</series>'
     "<booktitle>Editor Only Proceedings</booktitle></proceedings>"),
    ("article with journal and booktitle (booktitle not the source), and an editor who is not "
     "an author",
     '<article key="adv4f/article/journal-and-booktitle"><author>Ann Alpha</author>'
     "<author>Ben Beta</author><editor>Ed Ignored</editor>"
     "<title>Journal Wins Over Booktitle.</title><year>2021</year>"
     "<booktitle>Booktitle Ignored For Articles</booktitle>"
     "<journal>Journal of Adversarial Types</journal>"
     "<ee>https://doi.org/10.4242/JandB.1</ee></article>"),
    ("two journals with different raw text (case only): MULTIPLE_VENUES; still parsed, so its "
     "one ee is inspected",
     '<article key="adv4f/article/two-journals-differ"><author>Cy Gamma</author>'
     "<title>Two Journals.</title><journal>Twin Journal</journal><journal>twin journal</journal>"
     "<ee>https://doi.org/10.4242/twin</ee></article>"),
    ("two journals with equal raw text: accepted, one venue",
     '<article key="adv4f/article/two-journals-same"><author>Di Delta</author>'
     "<title>Echo.</title><journal>Echo Journal</journal><journal>Echo Journal</journal>"
     "</article>"),
    ("nested title markup i, sub, sup, tt",
     '<article key="adv4f/article/nested-markup"><author>Eve Epsilon</author>'
     "<title>A <i>Nested</i> H<sub>2</sub>O and 2<sup><i>k</i></sup> <tt>Title</tt>.</title>"
     "<year>2019</year><journal>Markup Letters</journal></article>"),
    ("entities from the tracked declarations, a numeric reference, predefined entities, a "
     "decomposed name and non-Latin-1 text",
     '<article key="adv4f/article/entities"><author>Bodo M&ouml;ller</author>'
     "<author>Jos&eacute; N&uacute;&ntilde;ez</author><author>Jose\u0301 Decomposed</author>"
     "<author>\u674e \u5c0f\u9f8d</author>"
     "<title>Fl&auml;che &amp; &lt;Ma&szlig;&gt; &#8230; \u0130stanbul &#x4E2D;</title>"
     "<year>2018</year><journal>Revue G&eacute;n&eacute;rale</journal></article>"),
    ("a record-type tag nested inside another record: an unmapped child; its author is not an "
     "author (C1); its key is an unmapped attribute",
     '<article key="adv4f/article/nested-type-tag"><author>Outer Author</author>'
     "<title>Outer Record.</title>"
     '<inproceedings key="adv4f/nested/inner"><author>Inner Author</author>'
     "<title>Inner Record.</title></inproceedings>"
     "<journal>Outer Journal</journal></article>"),
    ("www record: rejected, not parsed",
     '<www key="adv4f/www/home"><author>Wanda Web</author><title>Home Page</title>'
     "<url>https://example.invalid/home</url></www>"),
    ("person record: rejected, not parsed",
     '<person key="adv4f/person/p1"><author>Pat Person</author></person>'),
    ("data record with rel: rejected, not parsed, so REL_ELEMENTS does not count it",
     '<data key="adv4f/data/d1"><author>Dana Data</author><title>A Dataset.</title>'
     '<rel type="versionOf" uri="https://doi.org/10.4242/d0">v0</rel></data>'),
    ("a journal and a booktitle with the same folded name (1 of 2): journal namespace",
     '<article key="adv4f/article/shared-name-journal"><author>Sam Shared</author>'
     "<title>Shared Name As Journal.</title><journal>Shared Name Venue</journal></article>"),
    ("a journal and a booktitle with the same folded name (2 of 2): booktitle namespace",
     '<inproceedings key="adv4f/inproc/shared-name-booktitle"><author>Sam Shared</author>'
     "<title>Shared Name As Booktitle.</title><booktitle>shared name venue</booktitle>"
     "</inproceedings>"),
    ("phdthesis with school, publisher and series; no venue",
     '<phdthesis key="adv4f/phd/school"><author>Phil Doctor</author>'
     "<title>A Thesis With A School.</title><year>2017</year>"
     "<school>Universit&auml;t Adversarial</school><publisher>Thesis Press</publisher>"
     '<series href="db/series/theses/index.html">Theses</series>'
     "<ee>https://doi.org/10.4242/thesis</ee></phdthesis>"),
    ("zero-author article, dblpnote shape: accepted, no venue, not editor-only",
     '<article mdate="2017-06-08" key="adv4f/dblpnote/zero-author" publtype="informal">'
     "<title>(was never published)</title></article>"),
    ("101-author article: oversize team report, 5050 pairs, never truncated",
     '<article key="adv4f/article/hundred-and-one">' + hundred_and_one() +
     "<title>One Hundred And One Authors.</title><year>2016</year>"
     "<journal>Large Team Letters</journal></article>"),
    ("journal name variant (1 of 2)",
     '<article key="adv4f/article/variant-upper"><author>Vic Variant</author>'
     "<title>Variant Upper.</title><journal>Variant Journal</journal></article>"),
    ("journal name variant (2 of 2): same folded name, so same journal venue ID, another name",
     '<article key="adv4f/article/variant-lower"><author>Vic Variant</author>'
     "<title>Variant Lower.</title><journal>variant journal</journal></article>"),
    ("book with booktitle and journal (both not the source) and one editor: editor-only",
     '<book key="adv4f/book/both-venues"><editor>Bo Booker</editor>'
     "<title>A Book.</title><year>2015</year><booktitle>Book Booktitle</booktitle>"
     "<journal>Book Journal</journal><publisher>Book Press</publisher></book>"),
    ("incollection with booktitle and crossref",
     '<incollection key="adv4f/incoll/crossref"><author>Cole Collected</author>'
     "<title>Collected Chapter.</title><booktitle>Collected Works</booktitle>"
     "<crossref>adv4f/book/both-venues</crossref><url>db/adv/collected.html</url>"
     "</incollection>"),
    ("inproceedings with a non-source journal and a rel element (accepted-type rel, synthetic)",
     '<inproceedings key="adv4f/inproc/rel-and-journal"><author>Rhea Rel</author>'
     "<author>Ray Rel</author><title>Related.</title><booktitle>Rel Conf</booktitle>"
     "<journal>Not Source Journal</journal>"
     '<rel type="versionOf" uri="https://doi.org/10.4242/rel0">v0</rel>'
     '<ee type="oa">https://example.invalid/rel</ee></inproceedings>'),
    ("mastersthesis with school",
     '<mastersthesis key="adv4f/ms/plain"><author>Max Master</author>'
     "<title>A Masters Thesis.</title><year>2014</year><school>Adversarial College</school>"
     "</mastersthesis>"),
    ("article with a blank journal: SCHEMA_FAILURE",
     '<article key="adv4f/article/blank-journal"><author>Bea Blank</author>'
     "<title>Blank Journal.</title><journal>   </journal></article>"),
]

ADV_HEADER = ("<!-- SYNTHETIC ADVERSARIAL DOCUMENT, test-engineer work order 4F-T1. Fictional "
              "people, works and identifiers. classification=SYNTHETIC_FIXTURE "
              "counts_as_real_linkage=false. Generated by " + GENERATOR + "; do not edit by "
              "hand. Run it with the declarations option set to " + DECLARATIONS + ". -->")
assert "--" not in ADV_HEADER[4:-3]


def adversarial_xml():
    body = "".join(r + "\n" for _, r in ADV_RECORDS)
    text = '<?xml version="1.0" encoding="UTF-8"?>\n' + ADV_HEADER + "\n<dblp>\n" + body + \
        "</dblp>\n"
    return text.encode("utf-8")


REFUSAL_TEXT = (
    '<?xml version="1.0" encoding="UTF-8"?>\n'
    "<!-- SYNTHETIC ONE-CASE REFUSAL DOCUMENT, test-engineer work order 4F-T1. An article nested "
    "in an article, now that article is an accepted type. Generated by " + GENERATOR + ". -->\n"
    "<dblp>\n"
    '<article key="adv4f/refuse/outer"><author>Out Er</author><title>Outer.</title>'
    '<article key="adv4f/refuse/inner"><author>In Ner</author><title>Inner.</title></article>'
    "</article>\n"
    "</dblp>\n"
)


def adversarial_document(xml_bytes):
    decl = read(DECLARATIONS)
    records, root = frame(xml_bytes, decl, "UTF-8")
    assert root == "dblp" and len(records) == len(ADV_RECORDS)
    outcomes = [assemble(r, ACCEPTED_V2, "UTF-8") for r in records]
    open_questions = []
    oq_nested = None
    for o in outcomes:
        if o["decision"] == "ACCEPTED" and o["attributesNestedInChildren"]:
            raise SystemExit("an attribute below a direct child would need an open question")
        if o["decision"] == "ACCEPTED" and o["elementsNestedInUnmappedChildren"]:
            oq_nested = o
    j01, j07, j08, scalars, _ = run_counters(outcomes)
    counters = counters_doc(j01, j07, j08)
    if oq_nested is not None:
        extra = len(oq_nested["elementsNestedInUnmappedChildren"])
        # OQ-T1-2, set in work order 4F-TEST-4 item 6 under the rulings of phase-4f 35 and 39:
        # the value is the direct-children-only candidate. It is not an independent value.
        counters["J01"]["ScholarChainDblp"]["UNMAPPED_CHILD_ELEMENT"] = {
            "value": j01["UNMAPPED_CHILD_ELEMENT"],
            "openQuestion": "OQ-T1-2",
            "ifDirectChildrenOnly": j01["UNMAPPED_CHILD_ELEMENT"],
            "ifElementsInsideUnmappedChildrenAlsoCount": j01["UNMAPPED_CHILD_ELEMENT"] + extra,
            "interpretation": "post-hoc from the documented existing behaviour (DblpRecordParser "
                              "direct-children rule, record 39); not independent",
        }
        open_questions.append({
            "id": "OQ-T1-2",
            "question": "Does UNMAPPED_CHILD_ELEMENT count elements nested inside an unmapped "
                        "direct child (here " + ", ".join(
                            oq_nested["elementsNestedInUnmappedChildren"]) + " inside record " +
                        oq_nested["key"] + ")? 22 s3 and 21 Q9 fix that only direct children "
                        "become author, title or venue; neither says whether deeper elements "
                        "are counted. Every other value here is independent of the answer.",
        })
    recs = [public_record(o) for o in outcomes]
    for i, (r, (case, _)) in enumerate(zip(recs, ADV_RECORDS)):
        r["index"] = i
        r["case"] = case
    accepted = [o for o in outcomes if o["decision"] == "ACCEPTED"]
    open_questions.append({
        "id": "OQ-T1-3",
        "question": "For the refusal document, the frozen text fixes the outcome (REFUSED, exit "
                    "2, FRAMING_FAILED TOP_LEVEL_TEXT, no job) but not the refusalOffset or the "
                    "detail text; those are not asserted.",
    })
    refusal = REFUSAL_TEXT.encode("utf-8")
    doc = {
        "generator": GENERATOR,
        "command": COMMAND,
        "workOrder": WORK_ORDER,
        "authority": "phase-4f 20 T1 cases; 22 s3 as amended by 24 and 26; 21 H1/H8; JOBS.md",
        "evidenceClass": "SYNTHETIC",
        "notEvidence": "synthetic input is never evidence of an upstream shape (JOBS.md); nothing "
                       "here counts toward G1",
        "inputs": {"document": file_info(ADV_XML, xml_bytes),
                   "declarations": file_info(DECLARATIONS, decl),
                   "runParameters": "--declarations " + DECLARATIONS + "; design bounds "
                                    "(teamReportThreshold 100); any snapshot and run ID"},
        "policyVersion": POLICY_V2,
        "interpretations": COMMON_INTERPRETATIONS + [
            "a record-type tag nested in a record with a different name is an ordinary unmapped "
            "direct child; only a nested child with the record's own name ends the record early "
            "(JOBS.md TOP_LEVEL_TEXT), which the refusal document exercises",
            "the excerpt of every rejected record here is plain ASCII within its first 256 bytes, "
            "so 21 Q11's unverified multibyte-cut behaviour is not exercised",
        ],
        "openQuestions": open_questions,
        "records": recs,
        "summary": {
            "records": len(outcomes),
            "acceptedPerRecordType": per_type(outcomes),
            "rejected": [{"key": o["key"], "tag": o["tag"], "reason": o["rejectReason"]}
                         for o in outcomes if o["decision"] == "REJECTED"],
            "zeroAuthorWorks": sum(1 for o in accepted if o["zeroAuthor"]),
            "editorOnlyWorks": sum(1 for o in accepted if o["editorOnly"]),
            "oversizeTeams": [o["workId"] for o in accepted
                              if o["teamSize"] > TEAM_REPORT_THRESHOLD],
        },
        "venues": venue_list(outcomes),
        "counters": counters,
        "J07": {"teams": [{"workId": o["workId"], "teamSize": o["teamSize"]} for o in accepted],
                "teamCount": len(accepted), "maxTeamSize": scalars["maxTeamSize"],
                "oversizeTeamsLines": j07["OVERSIZE_AUTHOR_TEAM"]},
        "J08": {"pairCount": j08["EMITTED_PAIR"],
                "largestPairExpansion": scalars["largestPairExpansion"]},
        "outcomeScalars": scalars,
        "refusalDocuments": [{
            "document": file_info(REFUSAL_XML, refusal),
            "case": "an article nested inside an article: the inner close tag ends the record "
                    "early and the outer close tag is a stray end tag directly in the root",
            "expected": {"outcome": "REFUSED", "exitCode": 2, "refusalCode": "FRAMING_FAILED",
                         "reason": "TOP_LEVEL_TEXT", "jobsRun": 0, "runCompletion": "NOT_STAGED",
                         "pairsPublished": False},
            "notAsserted": ["refusalOffset", "detail"],
            "openQuestion": "OQ-T1-3",
        }],
        "codePointTable": code_point_table(expected_strings(recs)),
    }
    return doc


# ---- fixture-r1 / fixture-r2 extra lines (24 A-5, 26 B-1/B-3, 27) --------------------------------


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


def work_lines(o, snapshot, run_id, policy):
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
    ids = [m["mentionId"] for m in o["authors"]]
    pairs_out = []
    for i in range(n):
        for j in range(i + 1, n):
            a, b = sorted([(ids[i], i), (ids[j], j)], key=lambda x: x[0].encode("utf-8"))
            pairs_out.append(jdump({"schemaVersion": "coauthor-pair-candidate-v1",
                                    "mentionIdA": a[0], "mentionIdB": b[0],
                                    "workId": o["workId"], "year": o["year"],
                                    "positionA": a[1], "positionB": b[1], "teamSize": n,
                                    "provenance": pair_prov}))
    return {
        (J01, "works"): [jdump(work)],
        (J01, "mentions"): [jdump(m) for m in mentions],
        (J01, "stats"): [jdump({"kind": "work", "key": "W|" + o["workId"], "values": 1,
                                "distinct": 1, "conflict": False, "authors": n})],
        (J07, "teams"): [jdump({"schemaVersion": "publication-team-v1", "workId": o["workId"],
                                "year": o["year"], "mentionIds": ids, "teamSize": n,
                                "provenance": team_prov})],
        (J07, "authorships"): [jdump({"schemaVersion": "authorship-v1", "workId": o["workId"],
                                      "mentionId": m["mentionId"], "position": m["position"],
                                      "year": o["year"], "researcherId": None,
                                      "resolution": None, "confidence": None,
                                      "provenance": team_prov}) for m in o["authors"]],
        (J07, "stats"): [jdump({"workId": o["workId"], "teamSize": n})],
        (J08, "pairs"): pairs_out,
        (J08, "stats"): [jdump({"workId": o["workId"], "pairs": len(pairs_out)})]
        if pairs_out else [],
    }


def venue_lines(outcomes, snapshot, run_id, policy):
    lines, stats = [], []
    groups = {}
    for o in outcomes:
        if o["decision"] == "ACCEPTED" and o["venue"]:
            groups.setdefault(o["venueId"], []).append(o["venue"])
    for vid, vs in groups.items():
        distinct = []
        for v in vs:
            line = jdump({"schemaVersion": "venue-v1", "venueId": vid, "name": v["name"],
                          "normalizedName": v["normalizedName"], "venueType": v["venueType"],
                          "externalIds": [],
                          "provenance": {"schemaVersion": "provenance-v1", "producer": J01,
                                         "sources": [], "sourcesPointer": "works-by-venueId:" +
                                         vid, "runId": run_id, "policyVersion": policy,
                                         "modelVersion": None, "promptVersion": None,
                                         "textHash": None}})
            if line not in distinct:
                distinct.append(line)
        lines += distinct
        stats.append(jdump({"kind": "venue", "key": "V|" + vid, "values": len(vs),
                            "distinct": len(distinct)}))
    return lines, stats


def reject_line(o, snapshot, run_id):
    return jdump({"schemaVersion": "reject-v1", "reason": o["rejectReason"], "job": J01,
                  "source": "DBLP", "snapshot": snapshot, "runId": run_id,
                  "offsetBasis": "FILE_BYTE", "offset": o["offset"],
                  "byteLength": o["byteLength"], "sha256": o["sha256"], "excerpt": o["excerpt"],
                  "tag": o["tag"], "key": o["key"]})


def fixture_outcomes(accepted_types):
    data = read(FIXTURE)
    records, root = frame(data, None, "UTF-8")
    assert root == "dblp"
    return data, [assemble(r, accepted_types, "UTF-8") for r in records]


def presence(before, after, absent_equals_zero=False):
    d = {"baseline": before, "after": after}
    if absent_equals_zero:
        d["absentEqualsZero"] = True
    return d


def fixture_counter_deltas(v1, v2):
    """Baseline (v1) and after (v2) counters; None = absent from the run's counters."""
    b01, b07, b08, bs, _ = v1
    a01, a07, a08, as_, _ = v2
    # Presence: counters at 0 are absent (CounterTally skips 0), except the Ingest DUPLICATE
    # counters that the baseline records at 0 for J01 and J08.
    def shown(d, k, keep_zero=()):
        return d[k] if (d[k] != 0 or k in keep_zero) else None
    j01 = {"ScholarChainIngest": {}, "ScholarChainDblp": {}}
    for k in INGEST_J01:
        j01["ScholarChainIngest"][k] = presence(shown(b01, k, ("DUPLICATE",)),
                                                shown(a01, k, ("DUPLICATE",)),
                                                k == "REJECTED")
    for k in DBLP_J01:
        j01["ScholarChainDblp"][k] = presence(shown(b01, k), shown(a01, k),
                                              k == "REJECT_UNSUPPORTED_RECORD_TYPE")
    j07 = {"ScholarChainIngest": {k: presence(shown(b07, k), shown(a07, k))
                                  for k in ["INPUT", "ACCEPTED", "OVERSIZE_AUTHOR_TEAM"]},
           "ScholarChainDblp": {k: presence(shown(b07, k), shown(a07, k))
                                for k in ["TEAMS", "TEAMS_ZERO_AUTHOR", "TEAMS_SOLO"]}}
    j08 = {"ScholarChainIngest": {k: presence(shown(b08, k, ("DUPLICATE",)),
                                              shown(a08, k, ("DUPLICATE",)))
                                  for k in ["INPUT", "ACCEPTED", "EMITTED_PAIR", "DUPLICATE"]}}
    return {J01: j01, J07: j07, J08: j08}


def fixture_document():
    data, out_v1 = fixture_outcomes(ACCEPTED_V1)
    _, out_v2 = fixture_outcomes(ACCEPTED_V2)
    c1 = run_counters(out_v1)
    c2 = run_counters(out_v2)
    # The frozen expectations of 24 A-5 and 21 H6, checked against this reference.
    assert (c1[0]["ACCEPTED"], c2[0]["ACCEPTED"]) == (4, 6)
    assert (c1[0]["REJECTED"], c2[0]["REJECTED"]) == (2, 0)
    assert (c1[0]["MENTIONS"], c2[0]["MENTIONS"]) == (8, 12)
    assert (c1[0]["PUBLISHED_WORKS"], c2[0]["PUBLISHED_WORKS"]) == (4, 6)
    assert c2[0]["AUTHOR_ORCID_ASSERTIONS"] - c1[0]["AUTHOR_ORCID_ASSERTIONS"] == 2
    assert c2[0]["DOI_NOT_SHAPED"] - c1[0]["DOI_NOT_SHAPED"] == 2
    assert c2[0]["LINK_VALUES_INSPECTED"] - c1[0]["LINK_VALUES_INSPECTED"] == 3
    assert (c1[1]["TEAMS"], c2[1]["TEAMS"]) == (4, 6)
    assert (c1[2]["EMITTED_PAIR"], c2[2]["EMITTED_PAIR"]) == (5, 7)
    assert all(c2[0][k] == 0 for k in NEW_COUNTERS)
    newly = [o for o in out_v2 if o["key"] in NEW_FIXTURE_KEYS]
    assert [o["key"] for o in newly] == NEW_FIXTURE_KEYS and \
        all(o["decision"] == "ACCEPTED" and o["recordType"] == "article" and o["venue"] is None
            for o in newly)
    deltas = fixture_counter_deltas(c1, c2)

    def fw(c, out):
        works_with_venue = sum(1 for o in out if o["decision"] == "ACCEPTED" and o["venue"])
        n_venues = len({o["venueId"] for o in out if o["decision"] == "ACCEPTED" and o["venue"]})
        mo = c[0]["ACCEPTED"] + works_with_venue + c[0]["REJECTED"]
        return {
            J01: {"MAP_INPUT_RECORDS": c[0]["INPUT"], "MAP_OUTPUT_RECORDS": mo,
                  "REDUCE_INPUT_RECORDS": mo,
                  "REDUCE_INPUT_GROUPS": c[0]["ACCEPTED"] + n_venues + c[0]["REJECTED"]},
            J07: {"MAP_INPUT_RECORDS": c[1]["INPUT"], "MAP_OUTPUT_RECORDS": c[1]["INPUT"],
                  "REDUCE_INPUT_RECORDS": c[1]["INPUT"], "REDUCE_INPUT_GROUPS": c[1]["INPUT"]},
            J08: {"MAP_INPUT_RECORDS": c[2]["INPUT"], "MAP_OUTPUT_RECORDS": c[2]["EMITTED_PAIR"],
                  "REDUCE_INPUT_RECORDS": c[2]["EMITTED_PAIR"],
                  "REDUCE_INPUT_GROUPS": c[2]["EMITTED_PAIR"]},
        }
    fw1, fw2 = fw(c1, out_v1), fw(c2, out_v2)
    framework = {j: {k: {"baseline": fw1[j][k], "after": fw2[j][k]} for k in fw1[j]}
                 for j in (J01, J07, J08)}
    runs = []
    for name, run_id, reducers in FIXTURE_RUNS:
        extra = {}
        for o in newly:
            for (job, output), lines in work_lines(o, FIXTURE_SNAPSHOT, run_id,
                                                   POLICY_V2).items():
                extra.setdefault(job, {}).setdefault(output, []).extend(lines)
        for job in extra:
            for output in extra[job]:
                extra[job][output] = sorted(extra[job][output], key=lambda s: s.encode("utf-8"))
        runs.append({
            "name": name,
            "runId": run_id,
            "snapshot": FIXTURE_SNAPSHOT,
            "reducers": reducers,
            "extraLines": extra,
            "extraLineCounts": {job: {out: len(v) for out, v in extra[job].items()}
                                for job in extra},
            "namedOutputsWithNoExtraLines": {J01: ["venues", "conflicts"],
                                             J07: ["oversize-teams"]},
            "disappearingOutputs": [{"job": J01, "output": "rejects", "baselineLines": 2,
                                     "baselineKeys": NEW_FIXTURE_KEYS}],
            "counters": deltas,
            "outcomeScalars": {
                "teams": {"baseline": c1[3]["teams"], "after": c2[3]["teams"]},
                "pairBudget": {"baseline": c1[3]["pairBudget"], "after": c2[3]["pairBudget"]},
            },
            "unchangedOutcomeScalars": {k: c2[3][k] for k in
                                        ["maxTeamSize", "largestPairExpansion",
                                         "maxGroupDistinctValues"]},
            "runCompletion": {"pairBudget": {"baseline": c1[3]["pairBudget"],
                                             "after": c2[3]["pairBudget"]},
                              "emittedPairs": {"baseline": c1[2]["EMITTED_PAIR"],
                                               "after": c2[2]["EMITTED_PAIR"]}},
        })
    return {
        "generator": GENERATOR,
        "command": COMMAND,
        "workOrder": WORK_ORDER,
        "authority": "phase-4f 24 A-5 as amended by 26 B-1 and B-3, with the binding "
                     "clarification of 27; 21 H6; 22 s8",
        "evidenceClass": "SYNTHETIC",
        "input": file_info(FIXTURE, data),
        "policyVersion": POLICY_V2,
        "newlyAcceptedKeys": NEW_FIXTURE_KEYS,
        "matching": "extra lines are a multiset per named output (works, mentions, stats; teams, "
                    "authorships, stats; pairs, stats) across that output's part files; no part "
                    "placement is predicted (27). Baseline lines keep their relative order "
                    "within each part file (24 A-5 rule 1). Baseline lines are compared after "
                    "label normalization at the enumerated fields; the extra lines below carry "
                    "dblp-slice-v2 and the run's own ID. Each entry is bound to its runId and "
                    "snapshot (26 B-3)",
        "counterRule": "every listed counter must equal 'after' exactly; null means absent from "
                       "the run's counters; absent equals 0 only where absentEqualsZero is true "
                       "(J01 REJECTED and REJECT_UNSUPPORTED_RECORD_TYPE, 24 A-5 rule 4). None of "
                       "the eight new counters appears",
        "runs": runs,
        "frameworkCounters": {
            "status": "OPEN QUESTION OQ-T1-1: informational, not authoritative",
            "recordCounts": framework,
            "undeterminedByteCounters": ["MAP_OUTPUT_BYTES", "MAP_OUTPUT_MATERIALIZED_BYTES",
                                         "REDUCE_SHUFFLE_BYTES", "SPILLED_RECORDS",
                                         "FileInputFormatCounter BYTES_READ",
                                         "FileSystemCounter (masked by the comparator)"],
        },
        "openQuestions": [{
            "id": "OQ-T1-1",
            "question": "24 A-5 rule 4 enumerates ScholarChain counters only, but the existing "
                        "comparator also compares Hadoop TaskCounter values outside its "
                        "environment mask, FileInputFormatCounter and Shuffle Errors. The frozen "
                        "text does not say how those groups are treated under the fixture rule. "
                        "The record-count values are derivable from JOBS.md and are given above "
                        "for information; the byte-valued ones are not determined by the frozen "
                        "text. The step-5 comparator order must decide (mask, or compare to a "
                        "value this file does not give).",
        }],
    }


# ---- --format-proof against the recorded baseline tree --------------------------------------------


def format_proof():
    data, out_v1 = fixture_outcomes(ACCEPTED_V1)
    problems = []
    for name, run_id, _ in FIXTURE_RUNS:
        expected = {}
        for o in out_v1:
            if o["decision"] == "ACCEPTED":
                for k, lines in work_lines(o, FIXTURE_SNAPSHOT, run_id, POLICY_V1).items():
                    expected.setdefault(k, []).extend(lines)
            else:
                expected.setdefault((J01, "rejects"), []).append(
                    reject_line(o, FIXTURE_SNAPSHOT, run_id))
        vl, vs = venue_lines(out_v1, FIXTURE_SNAPSHOT, run_id, POLICY_V1)
        expected.setdefault((J01, "venues"), []).extend(vl)
        expected.setdefault((J01, "stats"), []).extend(vs)
        base = os.path.join(os.getcwd(), BASELINE, name, "runs", "snapshot=" + FIXTURE_SNAPSHOT,
                            "run=" + run_id)
        for (job, output), lines in sorted(expected.items()):
            d = os.path.join(base, job, "output", output)
            got = []
            for f in sorted(os.listdir(d)):
                if f.startswith("part-"):
                    with open(os.path.join(d, f), "rb") as fh:
                        got += fh.read().decode("utf-8").splitlines()
            if sorted(got) != sorted(lines):
                problems.append("%s %s/%s: %d recorded, %d rendered, multisets differ"
                                % (name, job, output, len(got), len(lines)))
            else:
                print("identical multiset: %s %s/%s (%d lines)" % (name, job, output, len(got)))
    if problems:
        sys.stderr.write("\n".join(problems) + "\n")
        sys.exit(1)
    print("format proof: the renderer reproduces every recorded baseline fixture line")


# ---- main ----------------------------------------------------------------------------------------


def render_all():
    check_own_vectors()
    adv = adversarial_xml()
    files = {
        OUT_RAW: json.dumps(raw_document(), indent=1, ensure_ascii=True) + "\n",
        OUT_FIXTURE: json.dumps(fixture_document(), indent=1, ensure_ascii=True) + "\n",
        OUT_ADV: json.dumps(adversarial_document(adv), indent=1, ensure_ascii=True) + "\n",
    }
    out = {k: v.encode("utf-8") for k, v in files.items()}
    out[ADV_XML] = adv
    out[REFUSAL_XML] = REFUSAL_TEXT.encode("utf-8")
    return out


if __name__ == "__main__":
    if "--format-proof" in sys.argv:
        format_proof()
        sys.exit(0)
    rendered = render_all()
    root = os.getcwd()
    if "--check" in sys.argv:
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
        print("identical (%d files)" % len(rendered))
    else:
        for path, b in sorted(rendered.items()):
            full = os.path.join(root, path)
            os.makedirs(os.path.dirname(full), exist_ok=True)
            with open(full, "wb") as fh:
                fh.write(b)
            print("wrote " + path)
