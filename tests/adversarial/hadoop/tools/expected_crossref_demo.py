#!/usr/bin/env python3
"""Independent expected J02 values for the Phase 4G Crossref slice, crossref-slice-v1
(test-engineer, work order 4G-C C2).

Run from anywhere as:

    python3 -I -B tests/adversarial/hadoop/tools/expected_crossref_demo.py [--check]

Never import this file; -B keeps the interpreter from writing __pycache__. Standard library only
(hashlib, json, os, re, sys, unicodedata). It runs no Hadoop, no sbt and no network, and reads
nothing under the module source trees.

Without an option it writes
    tests/adversarial/hadoop/src/test/resources/expected/crossref-demo.expected.json
With --check it regenerates that file in memory and exits 1 if the committed file differs.

Allowed input set (4G-C order 21, section C2; 17 section 1 as corrected by 18 section 1), and
nothing else was read to write this tool:
  - the three sample files under datasets/samples/crossref-doi-cohort/;
  - the frozen design 16, with addenda 17 and 18 (the later wins);
  - test-engineer's own tests/contracts/tools/gen_id_vectors.py (IdHash framing, mnt1, scv1),
    gen_source_assertion_vectors.py (sia1 preimage; assertion and provenance wire text) and
    gen_text_normalization_vectors.py (text-normalization-v1: whitespace set, canonical, folded,
    lexicalDoi);
  - tests/adversarial/hadoop/tools/expected_dblp_types.py (work-v1, author-mention-v1,
    provenance-v1 and venue-v1 line rendering, and the venue stats line);
  - `git show f529c2b:modules/hadoop/JOBS.md`, for the field-tallies line, the J02 work stats line
    and the source-reject-v1 field order only. Catalog names come only from 16 section 5.
Those rules are re-implemented here so the script stands alone; no file above is imported.

Every input string this tool lowercases or normalizes is checked to be already NFC and to hold
only ASCII and Latin-1 letters, so no value below depends on the interpreter's Unicode tables. No
interpreter or unicodedata version is written to the output.

The tool is fail-closed: a DEFENSIVE (unobserved) condition met on the real sample raises
Undetermined instead of predicting an outcome, because C2 predicts the real-sample run only.
"""
import hashlib
import json
import os
import re
import sys
import unicodedata

WORK_ORDER = "4G-C C2"
GENERATOR = "tests/adversarial/hadoop/tools/expected_crossref_demo.py"
COMMAND = "python3 -I -B " + GENERATOR
OUT = "tests/adversarial/hadoop/src/test/resources/expected/crossref-demo.expected.json"

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)),
                                     "..", "..", "..", ".."))

SAMPLE_DIR = "datasets/samples/crossref-doi-cohort/"
PART = SAMPLE_DIR + "crossref-doi-cohort-2026-11-04-b1.part-01.jsonl"
META = SAMPLE_DIR + "crossref-doi-cohort-2026-11-04-b1.meta.json"
PROV = SAMPLE_DIR + "crossref-doi-cohort-2026-11-04-b1.provenance.jsonl"
PHASE = "docs/agent-runs/phase-04/phase-4g/"
JOBS_AT = "git show f529c2b:modules/hadoop/JOBS.md"

# Path, SHA-256 and what the input supplies. Every file input is re-hashed on each run and a
# difference stops the tool. The JOBS.md entry is a git object: its hash is over the exact output
# of the command, taken by test-engineer at C2 time; this tool does not run git.
ALLOWED_INPUTS = [
    (PART, "0835aa5058077e2ebfcfbf87b3a10bb7f21973e2f5c84935a4f98d8cfd4b28ea",
     "the 28 records; the only data input"),
    (META, "1af57d810542685235bf1ec0805e5c23cb2193754ceda439fa20d5e2a1f0a132",
     "part hash and field_presence counts, used only as a cross-check"),
    (PROV, "0d931f369655eeb403471f899442bd378cef6761e1928ad48691cf4ae0b4ef2f",
     "hash-bound only; no value below is taken from it"),
    (PHASE + "16-design-freeze.md",
     "b1da49d2e7a24c01478bde75a5dd2d958d9fac17c547e2aa64b75cb157e08a99",
     "the frozen design: rules, catalogs (s5), bounds"),
    (PHASE + "17-design-addendum-1.md",
     "e06c167b9f18432cd61400ac878a9a9ebcc4c46c662bb1255a28678e14109979",
     "the input set (s1), Crossref wire facts, exact tally rules (s8), DEFENSIVE outcomes (s10)"),
    (PHASE + "18-design-addendum-2.md",
     "cfdf38c2588c755626b79a306bfd57f4d7ad4b83f9e612a80c2426d9f6d83290",
     "who supplies which wire form (s1)"),
    ("tests/contracts/tools/gen_id_vectors.py",
     "2691df19a73c91234e1bce7f7f736ece96c937544750c62b4f823d859b226248",
     "IdHash framing (:31), tag then v1, mnt1 and scv1 (scholarchain.venue, :265)"),
    ("tests/contracts/tools/gen_source_assertion_vectors.py",
     "089df5a74120b14bdd502aa21a640eee8bc34a291a980d319a83709f067b2fc6",
     "sia1 preimage (:90-91); assertion and provenance wire text (:347-371); ORCID check"),
    ("tests/contracts/tools/gen_text_normalization_vectors.py",
     "24e1ff410fd429dfa304db034c41e0669e3f47a9e84cf79dcbed3d05cdedb0c6",
     "whitespace set (:40-46), collapse, canonical, folded (:110-112), lexicalDoi (:144)"),
    ("tests/adversarial/hadoop/tools/expected_dblp_types.py",
     "d4045d6fd762872e288e1b273f1927d5a48d22ccd446c15a2398d34d0e0c4b2f",
     "work-v1, author-mention-v1, provenance-v1 rendering (:1226-1252); venue-v1 and the venue "
     "stats line (:1286-1308)"),
    (JOBS_AT, "301c6324f21cfd22201f8020c5e580f730c6ef9b0daad25b6bcb273edca3061f",
     "field-tallies line (:527); J02 work stats line (:529-531); source-reject-v1 order "
     "(:508-514)"),
]

# ---- run constants (16 s1 D-C9, 17 s1) ----------------------------------------------------------

SOURCE = "CROSSREF"
SNAPSHOT = "crossref-doi-cohort-2026-11-04"
BATCH_ID = "crossref-doi-cohort-2026-11-04-b1"
POLICY = "crossref-slice-v1"
PRODUCER = "SourceNormalizeJob"
EVIDENCE_CLASS = "REAL_API_SAMPLE"
RUN_ID_MASK = "<RUN_ID>"

# ---- bounds (16 s4, SourceBounds.design reused unchanged) ---------------------------------------

MAX_TOKEN = 512
MAX_RECORD_BYTES = 1024 * 1024
MAX_JSON_DEPTH = 64
MAX_AUTHORS = 5000
MAX_ARRAY_MEMBERS = 1024
MAX_ASSERTIONS = 25000
MAX_INPUT_BYTES = 32 * 1024 * 1024

# ---- catalogs, literally from 16 s5 -------------------------------------------------------------

INGEST = ["INPUT", "ACCEPTED", "REJECTED", "DUPLICATE", "CONFLICT", "MISSING_KEY",
          "SCHEMA_FAILURE"]
# 16 s5 says "REJECT_<reason> for each of the 19 existing source-reject-v1 reasons" without
# listing them. The first 18 are named in 16 s2-s4 and 17 s10; the 19th, TOO_MANY_ASSOCIATIONS, is
# named only in JOBS.md :500. See open question OQ-C2-1. Every one is 0 on this sample either way.
REJECT_REASONS_FROM_16 = [
    "RECORD_TOO_LARGE", "BLANK_LINE", "INVALID_ENCODING", "JSON_TOO_DEEP", "MALFORMED_JSON",
    "NOT_A_JSON_OBJECT", "TOO_MANY_AUTHORS", "TOO_MANY_ARRAY_MEMBERS", "TOO_MANY_ASSERTIONS",
    "MALFORMED_FIELD", "INVALID_TEXT", "MISSING_ID", "INVALID_ANCHOR", "MISSING_TITLE",
    "INVALID_YEAR", "BLANK_AUTHOR", "SCHEMA_FAILURE", "BUNDLE_TOO_LARGE",
]
REJECT_REASON_19TH = "TOO_MANY_ASSOCIATIONS"
REJECT_REASONS = REJECT_REASONS_FROM_16 + [REJECT_REASON_19TH]
CROSSREF_COUNTERS = (
    ["REJECT_" + r for r in REJECT_REASONS]
    + ["NO_FINAL_NEWLINE", "MENTIONS", "ASSERTIONS_DOI", "ASSERTIONS_ORCID", "ASSERTIONS_ROR",
       "YEAR_POPULATED", "YEAR_ABSENT", "VENUE_POPULATED", "VENUE_ABSENT", "AUTHORLESS_WORKS",
       "PUBLISHED_WORKS", "PUBLISHED_MENTIONS", "PUBLISHED_ASSERTIONS", "PUBLISHED_VENUES",
       "CONFLICT_BUNDLES", "VENUE_VARIANT"]
)
assert len(INGEST) == 7 and len(REJECT_REASONS) == 19 and len(set(REJECT_REASONS)) == 19
assert len(CROSSREF_COUNTERS) == 35 and len(INGEST) + len(CROSSREF_COUNTERS) == 42

MISSING_NULL_X = ["CONTAINER_TITLE", "AUTHOR", "ISSUED", "TYPE", "PUBLISHED_PRINT",
                  "PUBLISHED_ONLINE", "CREATED", "DEPOSITED", "INDEXED", "MEMBER", "PREFIX",
                  "PUBLISHER", "ISSN", "ISBN", "IS_REFERENCED_BY_COUNT", "GIVEN", "FAMILY",
                  "SEQUENCE", "AFFILIATION", "ROLE", "ORCID", "AUTHENTICATED_ORCID",
                  "AFFILIATION_NAME"]
BLANK_X = ["CONTAINER_TITLE", "TYPE", "GIVEN", "FAMILY", "NAME", "SEQUENCE", "ORCID",
           "AFFILIATION_NAME", "AFFILIATION_ID"]
MEMBER_TALLIES = ["NULL_MEMBER_TITLE", "BLANK_MEMBER_TITLE", "NULL_MEMBER_CONTAINER_TITLE",
                  "BLANK_MEMBER_CONTAINER_TITLE", "NULL_MEMBER_ISSN", "BLANK_MEMBER_ISSN",
                  "NULL_MEMBER_ISBN", "BLANK_MEMBER_ISBN", "NULL_MEMBER_AFFILIATION"]
NAMED_TALLIES = [
    "DOI_RAW_DIFFERS_FROM_NORMALIZED", "TITLE_EXTRA_MEMBER", "CONTAINER_TITLE_EXTRA_MEMBER",
    "ISSUED_YEAR_NULL", "ISSUED_DATE_PRECISION_DROPPED", "ISSUED_EXTRA_DATE_PARTS",
    "YEAR_CONFLICT_PUBLISHED_PRINT", "YEAR_CONFLICT_PUBLISHED_ONLINE", "YEAR_ONLY_IN_PUBLISHED_DATES",
    "NOT_STORED_FIELD", "NOT_STORED_FIELD_UNREADABLE", "ISBN_NOT_STORED", "ISSN_NOT_STORED",
    "ZERO_AUTHOR_WORK", "FAMILY_ONLY_NAME", "GIVEN_ONLY_NAME", "ORGANIZATION_NAME_AUTHOR",
    "NAME_WITH_GIVEN_OR_FAMILY", "NAME_PARTS_NOT_STORED",
    "SEQUENCE_NOT_STORED", "SEQUENCE_UNKNOWN_VALUE", "NO_FIRST_SEQUENCE_AUTHOR",
    "MULTIPLE_FIRST_SEQUENCE", "FIRST_SEQUENCE_NOT_AT_POSITION_0",
    "ORCID_NOT_NORMALIZED", "AUTHENTICATED_ORCID_TRUE", "AUTHENTICATED_ORCID_FALSE",
    "AUTHENTICATED_ORCID_UNREADABLE", "AUTHENTICATED_ORCID_WITHOUT_ORCID",
    "ROLE_NOT_STORED", "ROLE_NOT_AUTHOR", "AFFILIATION_ID_OTHER_TYPE",
    "UNMAPPED_TOP_LEVEL_FIELD", "UNMAPPED_NESTED_FIELD",
    "SUBJECT_NOT_PROCESSED", "REFERENCE_NOT_PROCESSED", "FUNDER_NOT_PROCESSED",
    "LICENSE_NOT_PROCESSED", "ABSTRACT_NOT_PROCESSED", "LINK_NOT_PROCESSED",
    "REJECT_EXCERPT_SUPPRESSED",
]
TALLIES = (["FIELD_MISSING_" + x for x in MISSING_NULL_X] + ["FIELD_NULL_" + x for x in MISSING_NULL_X]
           + ["FIELD_NULL_NAME"] + ["FIELD_BLANK_" + x for x in BLANK_X] + MEMBER_TALLIES
           + NAMED_TALLIES)
assert len(MISSING_NULL_X) == 23 and len(BLANK_X) == 9 and len(MEMBER_TALLIES) == 9
assert len(NAMED_TALLIES) == 41 and len(TALLIES) == 106 and len(set(TALLIES)) == 106
assert max(len(t) for t in TALLIES) <= 64 and max(len(c) for c in INGEST + CROSSREF_COUNTERS) <= 64

# Top-level keys (16 s2 table) and author sub-keys.
NOT_STORED_KEYS = ["published-print", "published-online", "created", "deposited", "indexed",
                   "member", "prefix", "publisher", "is-referenced-by-count"]
NOT_REQUESTED = ["subject", "reference", "funder", "license", "abstract", "link"]
MAPPED_TOP = {"DOI", "title", "container-title", "author", "issued", "type", "ISSN", "ISBN"} | \
    set(NOT_STORED_KEYS)
MAPPED_AUTHOR = {"given", "family", "name", "sequence", "ORCID", "authenticated-orcid",
                 "affiliation", "role"}
DEPOSITED_DATE_TIME = re.compile(r"[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z",
                                 re.ASCII)


class Undetermined(Exception):
    """A DEFENSIVE (unobserved) condition met on the real sample: no prediction is made."""


# ---- IdHash framing (gen_id_vectors.py :31-43) ---------------------------------------------------


def field(s):
    b = s.encode("utf-8")
    return str(len(b)).encode("ascii") + b":" + b + b","


def preimage(tag, fields):
    return b"".join(field(x) for x in [tag, "v1"] + list(fields))


def hashed(prefix, tag, fields):
    return prefix + ":" + hashlib.sha256(preimage(tag, fields)).hexdigest()[:32]


def mention_id(work_id, position, raw_name):
    return hashed("mnt1", "scholarchain.author-mention", [work_id, str(position), raw_name])


def venue_id(folded_name):
    # StableIds.venueIdFromName(CROSSREF, folded) (16 s2 container-title row).
    return hashed("scv1", "scholarchain.venue", [SOURCE, folded_name])


def assertion_id(record_id, source_path, namespace):
    # gen_source_assertion_vectors.py :90-91; the snapshot is in this preimage only (16 s1 D-C9).
    return hashed("sia1", "scholarchain.source-identifier-assertion",
                  [SOURCE, SNAPSHOT, record_id, source_path, namespace])


# ---- text-normalization-v1 (gen_text_normalization_vectors.py) -----------------------------------

WHITESPACE = ([0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x20, 0x85, 0xA0, 0x1680] + list(range(0x2000, 0x200B))
              + [0x2028, 0x2029, 0x202F, 0x205F, 0x3000])
assert len(WHITESPACE) == 25
WHITESPACE_SET = frozenset(WHITESPACE)
JAVA_SPACE_LIKE = frozenset(
    list(range(0x09, 0x0E)) + list(range(0x1C, 0x21)) + [0xA0, 0x1680] + list(range(0x2000, 0x200B))
    + [0x2028, 0x2029, 0x202F, 0x205F, 0x3000]
)
DOI_WRAPPERS = ["https://doi.org/", "http://doi.org/", "https://dx.doi.org/", "http://dx.doi.org/",
                "doi:"]


def has_unpaired_surrogate(s):
    return any(0xD800 <= ord(c) <= 0xDFFF for c in s)


def guard_unicode(s):
    """Refuse any input whose NFC or lowercasing could depend on the Unicode tables in use."""
    for c in s:
        cp = ord(c)
        if cp >= 0x80 and cp not in WHITESPACE_SET and \
                not (0xC0 <= cp <= 0xFF and cp not in (0xD7, 0xF7)):
            raise Undetermined("code point U+%04X is outside ASCII and Latin-1 letters" % cp)
    if unicodedata.normalize("NFC", s) != s:
        raise Undetermined("input is not NFC")
    return s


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
    r = collapse(trim(nfc(guard_unicode(s))))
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
    """None for a Left, else (normalized, wrapper or None, shaped)."""
    if has_unpaired_surrogate(s):
        return None
    t = trim(nfc(guard_unicode(s)))
    if not is_token(t):
        return None
    wrapper, body = None, t
    for prefix in DOI_WRAPPERS:
        if ascii_lower(t[:len(prefix)]) == prefix:
            wrapper, body = prefix, t[len(prefix):]
            break
    n = nfc(body.lower())
    if n == "":
        return None
    return n, wrapper, has_doi_shape(n)


# ---- D-C1 CrossrefDoi.recordId and the DOI SIA normalization (16 s1) -----------------------------


def crossref_record_id(raw):
    """None for a Left, else the record ID, following 16 s1 D-C1 steps 1-5."""
    if raw is None or has_unpaired_surrogate(raw):
        return None
    if not is_token(raw):
        return None
    lex = lexical_doi(raw)
    if lex is None or lex[1] is not None or not lex[2]:
        return None
    return lex[0] if is_token(lex[0]) else None


def sia_normalize_doi(raw):
    # gen_source_assertion_vectors.py normalize("doi", raw).
    r = lexical_doi(raw)
    result = r[0] if r is not None and r[2] else None
    return result if result is not None and is_token(result) else None


# ---- ORCID (gen_source_assertion_vectors.py :197-217 and :252-257) -------------------------------

ORCID_SHAPE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]", re.ASCII)
ORCID_URL = "https://orcid.org/"


def orcid_valid(text):
    if not ORCID_SHAPE.fullmatch(text):
        return False
    total = 0
    for i, c in enumerate(text.replace("-", "")):
        total += (10 if c == "X" else ord(c) - 48) * (2 ** (15 - i))
    return total % 11 == 1


def sia_normalize_orcid(raw):
    if raw.startswith(ORCID_URL):
        bare = raw[len(ORCID_URL):]
        result = bare if orcid_valid(bare) else None
    else:
        result = raw if orcid_valid(raw) else None
    return result if result is not None and is_token(result) else None


# ---- line framing and the line-level checks (16 s4 precedence 1) ---------------------------------


def frame_lines(data):
    """(offset, bytes) per line: an LF ends a line, a trailing LF adds no record (JOBS :393-397)."""
    lines, start = [], 0
    while start < len(data):
        end = data.find(b"\n", start)
        if end < 0:
            lines.append((start, data[start:]))
            break
        lines.append((start, data[start:end]))
        start = end + 1
    return lines, not data.endswith(b"\n")


def json_depth(b):
    depth = top = 0
    in_str = esc = False
    for ch in b:
        if in_str:
            if esc:
                esc = False
            elif ch == 0x5C:
                esc = True
            elif ch == 0x22:
                in_str = False
        elif ch == 0x22:
            in_str = True
        elif ch in (0x5B, 0x7B):
            depth += 1
            top = max(top, depth)
        elif ch in (0x5D, 0x7D):
            depth -= 1
    return top


def no_duplicates(pairs):
    keys = [k for k, _ in pairs]
    if len(keys) != len(set(keys)):
        raise Undetermined("duplicate key: MALFORMED_JSON would apply")
    return dict(pairs)


def refuse_constant(name):
    raise Undetermined("non-JSON constant " + name)


def parse_line(raw):
    """The parsed object, or Undetermined for any line-level reject (none is expected)."""
    if len(raw) > MAX_RECORD_BYTES:
        raise Undetermined("RECORD_TOO_LARGE")
    if raw.strip(b" \t\r") == b"":
        raise Undetermined("BLANK_LINE")
    if raw.startswith(b"\xef\xbb\xbf"):
        raise Undetermined("INVALID_ENCODING (BOM)")
    text = raw.decode("utf-8", "strict")
    if json_depth(raw) > MAX_JSON_DEPTH:
        raise Undetermined("JSON_TOO_DEEP")
    obj = json.loads(text, object_pairs_hook=no_duplicates, parse_constant=refuse_constant)
    if not isinstance(obj, dict):
        raise Undetermined("NOT_A_JSON_OBJECT")
    return obj, json_depth(raw)


def all_strings(v):
    if isinstance(v, str):
        yield v
    elif isinstance(v, list):
        for x in v:
            for s in all_strings(x):
                yield s
    elif isinstance(v, dict):
        for k, x in v.items():
            yield k
            for s in all_strings(x):
                yield s


def is_int(v):
    return isinstance(v, int) and not isinstance(v, bool)


# ---- the assembler (16 s2-s4, 17 s8 and s10) ---------------------------------------------------------


def assemble(line_no, obj, tallies):
    """One accepted outcome. Any reject or DEFENSIVE path raises Undetermined."""

    def t(name, n=1):
        if name not in tallies:
            raise AssertionError("tally outside the 16 s5 catalog: " + name)
        tallies[name] += n

    for s in all_strings(obj):
        if "\u0000" in s or has_unpaired_surrogate(s):
            raise Undetermined("INVALID_TEXT on line %d" % line_no)

    # Pre-count bounds (16 s4 precedence 2).
    authors_raw = obj.get("author")
    if isinstance(authors_raw, list) and len(authors_raw) > MAX_AUTHORS:
        raise Undetermined("TOO_MANY_AUTHORS")
    arrays = [obj.get(k) for k in ("title", "container-title", "ISSN", "ISBN")]
    if isinstance(obj.get("issued"), dict):
        arrays.append(obj["issued"].get("date-parts"))
    for a in authors_raw if isinstance(authors_raw, list) else []:
        if isinstance(a, dict):
            arrays += [a.get("affiliation"), a.get("role")]
            for af in a.get("affiliation") or []:
                if isinstance(af, dict):
                    arrays.append(af.get("id"))
    widest = max([len(a) for a in arrays if isinstance(a, list)] + [0])
    if widest > MAX_ARRAY_MEMBERS:
        raise Undetermined("TOO_MANY_ARRAY_MEMBERS")

    # DOI (16 s1 D-C1, s2; 17 s10).
    if "DOI" not in obj:
        raise Undetermined("MISSING_ID")
    doi_raw = obj["DOI"]
    if not isinstance(doi_raw, str):
        raise Undetermined("MALFORMED_FIELD at DOI")
    if any(is_iso_control(ord(c)) for c in doi_raw):
        raise Undetermined("INVALID_TEXT at DOI")
    record_id = crossref_record_id(doi_raw)
    if record_id is None:
        raise Undetermined("INVALID_ANCHOR")
    if record_id != doi_raw:
        t("DOI_RAW_DIFFERS_FROM_NORMALIZED")
    if sia_normalize_doi(doi_raw) != record_id:
        raise AssertionError("16 s1: normalize(Doi, raw) must equal recordId(raw)")
    work_id = "crossref:" + record_id

    # title (16 s2; 17 s10).
    title_raw = obj.get("title")
    if not isinstance(title_raw, list):
        raise Undetermined("title absent, null or not an array")
    non_blank = []
    for m in title_raw:
        if m is None:
            t("NULL_MEMBER_TITLE")
            raise Undetermined("null title member")
        if not isinstance(m, str):
            raise Undetermined("MALFORMED_FIELD at title")
        if canonical(m) is None:
            t("BLANK_MEMBER_TITLE")
            raise Undetermined("blank title member")
        non_blank.append(m)
    if not non_blank:
        raise Undetermined("MISSING_TITLE")
    if len(non_blank) > 1:
        t("TITLE_EXTRA_MEMBER", len(non_blank) - 1)
        raise Undetermined("multi-member title")
    title = non_blank[0]
    normalized_title = folded(title)

    # container-title (16 s0 F-3, F-4; s2).
    venue = None
    if "container-title" not in obj:
        t("FIELD_MISSING_CONTAINER_TITLE")
    else:
        ct = obj["container-title"]
        if not isinstance(ct, list) or not ct:
            raise Undetermined("container-title null, not an array or []")
        members = []
        for m in ct:
            if not isinstance(m, str):
                raise Undetermined("null or non-string container-title member")
            if canonical(m) is None:
                raise Undetermined("blank container-title member")
            members.append(m)
        name = members[0]
        if len(members) > 1:
            t("CONTAINER_TITLE_EXTRA_MEMBER", len(members) - 1)
        fname = folded(name)
        venue = {"venueId": venue_id(fname), "name": name, "normalizedName": fname}

    # type (16 s2).
    if not isinstance(obj.get("type"), str) or canonical(obj["type"]) is None:
        raise Undetermined("type absent, null, non-string or blank")
    record_type = obj["type"]

    # issued, the year rule (16 s3; 17 s10).
    issued = obj.get("issued")
    if not isinstance(issued, dict):
        raise Undetermined("issued absent, null or not an object")
    dp = issued.get("date-parts")
    if not isinstance(dp, list) or not dp or not isinstance(dp[0], list) or not dp[0]:
        raise Undetermined("MALFORMED_FIELD at issued.date-parts")
    if len(dp) > 1:
        t("ISSUED_EXTRA_DATE_PARTS")
        raise Undetermined("extra issued date-parts")
    y = dp[0][0]
    if y is None:
        year = None
        t("ISSUED_YEAR_NULL")
        if len(dp[0]) > 1:
            raise Undetermined("[[null, ...]]")
    elif is_int(y):
        if not (1000 <= y <= 9999):
            raise Undetermined("INVALID_YEAR")
        year = y
        if len(dp[0]) > 1:
            t("ISSUED_DATE_PRECISION_DROPPED")
    else:
        raise Undetermined("MALFORMED_FIELD: year not an integer")

    # published-print and published-online: not stored, compared only (16 s2-s3; 17 s8, s10).
    published_years = []
    for key, x, conflict in (("published-print", "PUBLISHED_PRINT", "YEAR_CONFLICT_PUBLISHED_PRINT"),
                             ("published-online", "PUBLISHED_ONLINE",
                              "YEAR_CONFLICT_PUBLISHED_ONLINE")):
        if key not in obj:
            t("FIELD_MISSING_" + x)
            continue
        v = obj[key]
        if v is None:
            raise Undetermined(key + " null")
        t("NOT_STORED_FIELD")
        pdp = v.get("date-parts") if isinstance(v, dict) else None
        if not (isinstance(pdp, list) and pdp and isinstance(pdp[0], list) and pdp[0]
                and is_int(pdp[0][0])):
            t("NOT_STORED_FIELD_UNREADABLE")
            raise Undetermined(key + " unreadable")
        published_years.append(pdp[0][0])
        if year is not None and pdp[0][0] != year:
            t(conflict)
    if year is None and published_years:
        t("YEAR_ONLY_IN_PUBLISHED_DATES")

    # created, deposited, indexed, member, prefix, publisher, is-referenced-by-count (17 s10).
    for key, x, ok in (
            ("created", "CREATED", lambda v: isinstance(v, dict)),
            ("deposited", "DEPOSITED", lambda v: isinstance(v, dict) and isinstance(
                v.get("date-time"), str) and DEPOSITED_DATE_TIME.fullmatch(v["date-time"])
                is not None),
            ("indexed", "INDEXED", lambda v: isinstance(v, dict)),
            ("member", "MEMBER", lambda v: isinstance(v, str)),
            ("prefix", "PREFIX", lambda v: isinstance(v, str)),
            ("publisher", "PUBLISHER", lambda v: isinstance(v, str)),
            ("is-referenced-by-count", "IS_REFERENCED_BY_COUNT", is_int)):
        if key not in obj:
            t("FIELD_MISSING_" + x)
            continue
        if obj[key] is None:
            raise Undetermined(key + " null")
        t("NOT_STORED_FIELD")
        if not ok(obj[key]):
            t("NOT_STORED_FIELD_UNREADABLE")
            raise Undetermined(key + " unreadable")

    # ISSN and ISBN: counted loss per value (16 s0 F-2; 17 s8, s10).
    for key, x in (("ISSN", "ISSN"), ("ISBN", "ISBN")):
        if key not in obj:
            t("FIELD_MISSING_" + x)
            continue
        v = obj[key]
        if not isinstance(v, list):
            raise Undetermined(key + " null or not an array")
        for m in v:
            if not isinstance(m, str) or canonical(m) is None:
                raise Undetermined(key + " member null, blank or not a string")
            t(x + "_NOT_STORED")

    # author (16 s1 D-C2, mention identity; s2 author rows; 17 s8).
    authors = []
    assertions = [{"subjectKind": "WORK", "subjectId": work_id, "namespace": "doi",
                   "sourcePath": "DOI", "rawValue": doi_raw, "normalizedValue": record_id}]
    if "author" not in obj:
        t("FIELD_MISSING_AUTHOR")
        t("ZERO_AUTHOR_WORK")
    else:
        al = obj["author"]
        if not isinstance(al, list) or not al:
            raise Undetermined("author null, [] or not an array")
        firsts = []
        for i, a in enumerate(al):
            if not isinstance(a, dict):
                raise Undetermined("MALFORMED_FIELD: author member not an object")
            parts = {}
            for key, x in (("given", "GIVEN"), ("family", "FAMILY")):
                if key not in a:
                    t("FIELD_MISSING_" + x)
                    continue
                v = a[key]
                if not isinstance(v, str):
                    raise Undetermined("author[%d].%s null or not a string" % (i, key))
                if canonical(v) is None:
                    raise Undetermined("author[%d].%s blank" % (i, key))
                parts[key] = v
            if "name" in a:
                raise Undetermined("author[%d].name present (OBSERVED 0)" % i)
            if "given" in parts and "family" in parts:
                raw_name, basis = parts["given"] + " " + parts["family"], "GIVEN_FAMILY"
                t("NAME_PARTS_NOT_STORED")
            elif "family" in parts:
                raw_name, basis = parts["family"], "FAMILY_ONLY"
                t("FAMILY_ONLY_NAME")
            else:
                raise Undetermined("GIVEN_ONLY, ORGANIZATION_NAME or BLANK_AUTHOR")
            normalized_name = folded(raw_name)
            if normalized_name is None:
                raise Undetermined("BLANK_AUTHOR")
            mid = mention_id(work_id, i, raw_name)

            if "sequence" not in a:
                raise Undetermined("FIELD_MISSING_SEQUENCE")
            seq = a["sequence"]
            if seq not in ("first", "additional"):
                raise Undetermined("sequence null, blank or unknown")
            t("SEQUENCE_NOT_STORED")
            if seq == "first":
                firsts.append(i)

            if "ORCID" not in a:
                t("FIELD_MISSING_ORCID")
            else:
                orcid_raw = a["ORCID"]
                if not isinstance(orcid_raw, str) or canonical(orcid_raw) is None:
                    raise Undetermined("ORCID null, blank or not a string")
                if any(is_iso_control(ord(c)) for c in orcid_raw):
                    raise Undetermined("INVALID_TEXT at ORCID")
                norm = sia_normalize_orcid(orcid_raw)
                if norm is None:
                    t("ORCID_NOT_NORMALIZED")
                    raise Undetermined("non-normalizable ORCID")
                assertions.append({"subjectKind": "MENTION", "subjectId": mid,
                                   "namespace": "orcid", "sourcePath": "author[%d].ORCID" % i,
                                   "rawValue": orcid_raw, "normalizedValue": norm})

            if "authenticated-orcid" not in a:
                t("FIELD_MISSING_AUTHENTICATED_ORCID")
            else:
                ao = a["authenticated-orcid"]
                if "ORCID" not in a:
                    raise Undetermined("AUTHENTICATED_ORCID_WITHOUT_ORCID")
                if ao is False:
                    t("AUTHENTICATED_ORCID_FALSE")
                else:
                    raise Undetermined("authenticated-orcid true, null or unreadable")

            affiliations = []
            if "affiliation" not in a:
                raise Undetermined("FIELD_MISSING_AFFILIATION")
            aff = a["affiliation"]
            if not isinstance(aff, list):
                raise Undetermined("affiliation null or not an array")
            for k, entry in enumerate(aff):
                if not isinstance(entry, dict):
                    raise Undetermined("affiliation member null or not an object")
                if set(entry) != {"name"}:
                    raise Undetermined("affiliation entry with keys other than name")
                nm = entry["name"]
                if not isinstance(nm, str) or canonical(nm) is None:
                    raise Undetermined("affiliation name null, blank or not a string")
                affiliations.append(nm)

            if "role" not in a:
                raise Undetermined("FIELD_MISSING_ROLE")
            role = a["role"]
            if role != [{"vocabulary": "crossref", "role": "author"}]:
                raise Undetermined("ROLE_NOT_AUTHOR or a role shape other than U7")
            t("ROLE_NOT_STORED")

            unmapped = [k for k in a if k not in MAPPED_AUTHOR]
            if unmapped:
                t("UNMAPPED_NESTED_FIELD", len(unmapped))
                raise Undetermined("unmapped author key")
            authors.append({"position": i, "rawName": raw_name, "normalizedName": normalized_name,
                            "basis": basis, "mentionId": mid, "affiliationsRaw": affiliations,
                            "sequence": seq})
        if not firsts:
            t("NO_FIRST_SEQUENCE_AUTHOR")
        elif len(firsts) > 1:
            raise Undetermined("MULTIPLE_FIRST_SEQUENCE")
        elif firsts[0] != 0:
            raise Undetermined("FIRST_SEQUENCE_NOT_AT_POSITION_0")

    for key in NOT_REQUESTED:
        if key in obj:
            raise Undetermined("not-requested key present: " + key)
    unmapped_top = [k for k in obj if k not in MAPPED_TOP]
    if unmapped_top:
        t("UNMAPPED_TOP_LEVEL_FIELD", len(unmapped_top))
        raise Undetermined("unmapped top-level key")

    if len(assertions) > MAX_ASSERTIONS:
        raise Undetermined("TOO_MANY_ASSERTIONS")
    for x in assertions:
        x["assertionId"] = assertion_id(record_id, x["sourcePath"], x["namespace"])
    if len({x["assertionId"] for x in assertions}) != len(assertions):
        raise AssertionError("a repeated assertion ID is a J02 integrity failure (16 s4)")

    return {"line": line_no, "doi": doi_raw, "recordId": record_id, "workId": work_id,
            "title": title, "normalizedTitle": normalized_title, "year": year,
            "venue": venue, "recordType": record_type, "authors": authors,
            "assertions": assertions}


# ---- rendering (expected_dblp_types.py :1226-1308; gen_source_assertion_vectors.py :347-371) ----


def jdump(obj):
    return json.dumps(obj, separators=(",", ":"), ensure_ascii=False)


def guard_rendered_string(s):
    # Only strings JSON writes without escapes, so any conforming renderer gives the same bytes.
    for c in s:
        if c in "\"\\" or ord(c) < 0x20 or ord(c) in (0x7F, 0x2028, 0x2029):
            raise Undetermined("a string needs a JSON escape: %r" % s)


def provenance(record_id):
    return {"schemaVersion": "provenance-v1", "producer": PRODUCER,
            "sources": [{"sourceType": SOURCE, "snapshot": SNAPSHOT, "recordId": record_id}],
            "sourcesPointer": None, "runId": RUN_ID_MASK, "policyVersion": POLICY,
            "modelVersion": None, "promptVersion": None, "textHash": None}


def mention_obj(o, m):
    return {"schemaVersion": "author-mention-v1", "mentionId": m["mentionId"],
            "workId": o["workId"], "position": m["position"], "rawName": m["rawName"],
            "normalizedName": m["normalizedName"], "homonymSuffix": None,
            "sourceAuthorIds": [], "affiliationsRaw": m["affiliationsRaw"],
            "provenance": provenance(o["recordId"])}


def work_obj(o, mentions):
    return {"schemaVersion": "work-v1", "workId": o["workId"], "source": SOURCE,
            "sourceRecordId": o["recordId"], "title": o["title"],
            "normalizedTitle": o["normalizedTitle"], "year": o["year"],
            "venueId": o["venue"]["venueId"] if o["venue"] else None, "doi": o["recordId"],
            "arxivId": None, "recordType": o["recordType"], "sourceUrls": [],
            "authors": mentions, "abstractTextRef": None, "provenance": provenance(o["recordId"])}


def assertion_obj(o, a):
    return {"schemaVersion": "source-identifier-assertion-v1", "assertionId": a["assertionId"],
            "subjectKind": a["subjectKind"], "subjectId": a["subjectId"],
            "namespace": a["namespace"], "sourcePath": a["sourcePath"], "rawValue": a["rawValue"],
            "normalizedValue": a["normalizedValue"], "provenance": provenance(o["recordId"])}


def venue_obj(v):
    return {"schemaVersion": "venue-v1", "venueId": v["venueId"], "name": v["name"],
            "normalizedName": v["normalizedName"], "venueType": None, "externalIds": [],
            "provenance": {"schemaVersion": "provenance-v1", "producer": PRODUCER, "sources": [],
                           "sourcesPointer": "works-by-venueId:" + v["venueId"],
                           "runId": RUN_ID_MASK, "policyVersion": POLICY, "modelVersion": None,
                           "promptVersion": None, "textHash": None}}


def utf8_sorted(lines):
    return sorted(lines, key=lambda s: s.encode("utf-8"))


def render_outputs(outcomes, tallies):
    out = {k: [] for k in ["works", "mentions", "assertions", "associations", "institutions",
                           "topics", "venues", "conflicts", "rejects", "stats", "field-tallies"]}
    groups = {}
    for o in outcomes:
        for s in [o["title"], o["normalizedTitle"], o["doi"], o["recordType"]] + \
                [m[k] for m in o["authors"] for k in ("rawName", "normalizedName")] + \
                [x for m in o["authors"] for x in m["affiliationsRaw"]] + \
                [a["rawValue"] for a in o["assertions"]] + \
                ([o["venue"]["name"], o["venue"]["normalizedName"]] if o["venue"] else []):
            guard_rendered_string(s)
        mentions = [mention_obj(o, m) for m in o["authors"]]
        out["works"].append(jdump(work_obj(o, mentions)))
        out["mentions"] += [jdump(m) for m in mentions]
        out["assertions"] += [jdump(assertion_obj(o, a)) for a in o["assertions"]]
        out["stats"].append(jdump({"kind": "work", "key": "W|" + o["workId"], "values": 1,
                                   "distinct": 1, "conflict": False, "authors": len(mentions),
                                   "assertions": len(o["assertions"]), "associations": 0}))
        if o["venue"]:
            groups.setdefault(o["venue"]["venueId"], []).append(jdump(venue_obj(o["venue"])))
    variants = 0
    for vid, values in groups.items():
        distinct = sorted(set(values), key=lambda s: s.encode("utf-8"))
        out["venues"] += distinct
        if len(distinct) > 1:
            variants += 1
        out["stats"].append(jdump({"kind": "venue", "key": "V|" + vid, "values": len(values),
                                   "distinct": len(distinct)}))
    for name in TALLIES:
        if tallies[name] > 0:
            out["field-tallies"].append(jdump({"tally": name, "count": tallies[name]}))
    work_ids = [o["workId"] for o in outcomes]
    if len(work_ids) != len(set(work_ids)):
        raise Undetermined("a W group with more than one value: DUPLICATE or CONFLICT")
    for lines in out.values():
        for line in lines:
            if BATCH_ID in line:
                raise AssertionError("the batch ID must appear in no J02 output (16 s1 D-C9)")
    return {k: utf8_sorted(v) for k, v in out.items()}, variants, groups


# ---- inputs ------------------------------------------------------------------------------------------


def read(path):
    with open(os.path.join(ROOT, path), "rb") as fh:
        return fh.read()


def verify_inputs():
    rows = []
    for path, sha, supplies in ALLOWED_INPUTS:
        if path == JOBS_AT:
            rows.append({"path": path, "sha256": sha, "supplies": supplies,
                         "verifiedByTool": False,
                         "note": "SHA-256 of the exact command output, recorded by test-engineer "
                                 "at C2; this tool does not run git"})
            continue
        got = hashlib.sha256(read(path)).hexdigest()
        if got != sha:
            raise SystemExit("allowed input changed: %s is %s, bound %s" % (path, got, sha))
        rows.append({"path": path, "sha256": sha, "supplies": supplies, "verifiedByTool": True})
    return rows


def cross_check_meta(data, meta, objs, outcomes):
    """The dataset sidecar agrees with this reading of part-01 (a check, not a value source)."""
    part = meta["parts"][0]
    fp = meta["field_presence"]["kept_records"]
    authors = [a for o in objs for a in o.get("author", [])]
    mine = {
        "part.bytes": (part["bytes"], len(data)),
        "part.sha256": (part["sha256"], hashlib.sha256(data).hexdigest()),
        "part.records": (part["records"], len(objs)),
        "records": (fp["records"], len(objs)),
        "authors_total": (fp["authors_total"], len(authors)),
        "author_given": (fp["author_given"], sum(1 for a in authors if "given" in a)),
        "author_family": (fp["author_family"], sum(1 for a in authors if "family" in a)),
        "author_orcid": (fp["author_orcid"], sum(1 for a in authors if "ORCID" in a)),
        "author_sequence_first": (fp["author_sequence_first"],
                                  sum(1 for a in authors if a.get("sequence") == "first")),
        "author_sequence_additional": (fp["author_sequence_additional"],
                                       sum(1 for a in authors
                                           if a.get("sequence") == "additional")),
        "affiliation_entries": (fp["affiliation_entries"],
                                sum(len(a.get("affiliation", [])) for a in authors)),
        "records_with_author_list": (fp["records_with_author_list"],
                                     sum(1 for o in objs if "author" in o)),
        "container_title_multi_member": (fp["container_title_multi_member"],
                                         sum(1 for o in objs
                                             if len(o.get("container-title", [])) > 1)),
        "issued_year_present": (fp["issued_year_present"],
                                sum(1 for o in outcomes if o["year"] is not None)),
    }
    for k, n in fp["top_level_key_present"].items():
        mine["top_level_key_present." + k] = (n, sum(1 for o in objs if k in o))
    bad = {k: v for k, v in mine.items() if v[0] != v[1]}
    if bad:
        raise SystemExit("meta.json cross-check failed: %r" % bad)
    return len(mine)


def self_checks():
    # gen_source_assertion_vectors.py :420-423, the 03 s3 example preimage, byte for byte.
    assert preimage("scholarchain.source-identifier-assertion",
                    ["OPENALEX", "synthetic-snapshot-1", "W1", "authorships[0].author.orcid",
                     "orcid"]) == (
        b"40:scholarchain.source-identifier-assertion,2:v1,8:OPENALEX,20:synthetic-snapshot-1,"
        b"2:W1,27:authorships[0].author.orcid,5:orcid,")
    # gen_id_vectors.py :314 and gen_source_assertion_vectors.py :429-430.
    assert orcid_valid("0000-0002-1825-0097") and orcid_valid("0000-0002-1694-233X")
    assert not orcid_valid("0000-0002-1825-0098")
    # gen_text_normalization_vectors.py :221-232, the ASCII cases.
    assert canonical("  a \n b ") == "a b"
    assert lexical_doi(" DOI:10.1/AB ") == ("10.1/ab", "doi:", True)
    assert lexical_doi("10./x") == ("10./x", None, False)
    assert lexical_doi("doi:") is None
    # 16 s1 D-C1: a wrapper or surrounding whitespace is a Left for recordId, unlike lexicalDoi.
    assert crossref_record_id("10.1/a") == "10.1/a"
    assert crossref_record_id("doi:10.1/a") is None and crossref_record_id(" 10.1/a") is None
    assert crossref_record_id("10.1/A") == "10.1/a"


# ---- interpretations and open questions ----------------------------------------------------------------

INTERPRETATIONS = [
    ("I-01", "Every one of the 28 lines passes the line-level, pre-count and field checks, so "
             "INPUT 28, ACCEPTED 28, REJECTED 0 and the rejects output is empty. Derived by this "
             "tool, which raises instead of predicting on any reject or DEFENSIVE path.",
     "16 s4 precedence 1-4; 16 s7 'C2 must derive this independently'; 17 s10"),
    ("I-02", "Named outputs for CROSSREF: works, mentions, assertions, associations, "
             "institutions, topics, conflicts, rejects, stats, field-tallies, plus venues. "
             "associations, institutions and topics have no Crossref producer and are 0 lines; "
             "with LazyOutputFormat an output with 0 lines has no part file.",
     "16 s6 'Outputs'; 16 s0 F-4, F-6; JOBS.md@f529c2b :380-381"),
    ("I-03", "Line rendering is compact JSON in declaration order with non-ASCII written as "
             "UTF-8 (no \\u escapes), as expected_dblp_types.py jdump renders J01 lines. Every "
             "rendered string is checked to need no JSON escape, so only the key order and the "
             "UTF-8 choice matter.",
     "18 s1 rows 4 and 5; expected_dblp_types.py :1226-1308"),
    ("I-04", "work-v1 field values: workId crossref:<recordId>; source CROSSREF; "
             "sourceRecordId and doi are recordId (F-1); title raw first non-blank member with "
             "no entity decoding; normalizedTitle folded; year from issued only; venueId from "
             "the first container-title member or null; recordType the raw type; arxivId, "
             "abstractTextRef null; sourceUrls []; authors embeds the full author-mention-v1 "
             "objects in position order.",
     "16 s1 D-C1 binding invariants; 16 s2 table and 'Fixed values'; 16 s3; 18 s1 row 4"),
    ("I-05", "author-mention-v1: position is the author[] index; rawName and basis per "
             "crossref-author-name-v1 (given + U+0020 + family, or family only); normalizedName "
             "folded(rawName); homonymSuffix null; sourceAuthorIds []; affiliationsRaw the "
             "affiliation names in order ([] for affiliation []).",
     "16 s1 D-C2 and 'Mention identity'; 16 s0 F-6; 16 s2 affiliation row"),
    ("I-06", "Provenance on works, mentions and assertions: producer SourceNormalizeJob, "
             "sources [{CROSSREF, crossref-doi-cohort-2026-11-04, recordId}], sourcesPointer "
             "null, policyVersion crossref-slice-v1, modelVersion, promptVersion and textHash "
             "null. The batch ID appears in no line (checked).",
     "17 s1 Crossref wire facts; 16 s1 D-C9; gen_source_assertion_vectors.py :347-354"),
    ("I-07", "Assertions: one doi assertion per work (subject WORK, sourcePath DOI, rawValue the "
             "DOI as returned, normalizedValue the recordId) and one orcid assertion per "
             "ORCID-bearing author (subject MENTION, sourcePath author[i].ORCID, rawValue the URL "
             "as returned, normalizedValue the bare checksum-valid iD). assertionId sia1 over "
             "(CROSSREF, snapshot, recordId, sourcePath, namespace). No ror assertion (OBSERVED 0 "
             "affiliation ids).",
     "16 s1 D-C1, D-C4, D-C9; 16 s2 ORCID and affiliation[k].id rows; "
     "gen_source_assertion_vectors.py :90-91, :248-257, :357-371"),
    ("I-08", "Venues: venue-v1 in the J01 form with venueType null, externalIds [], producer "
             "SourceNormalizeJob, sources [] and sourcesPointer works-by-venueId:<venueId>; "
             "venueId scv1 over (CROSSREF, folded name). Each accepted work with a venue gives "
             "one V|<venueId> value, so the venue stats 'values' is the number of works naming "
             "that venue and 'distinct' the number of distinct venue lines.",
     "16 s0 F-3, F-4; 16 s2 container-title row; 16 s4 'Venue groups'; 17 s1 venue facts; "
     "expected_dblp_types.py :1286-1308"),
    ("I-09", "Work stats line: {kind work, key W|<workId>, values 1, distinct 1, conflict false, "
             "authors = mentions, assertions = assertions in the bundle, associations 0}, one "
             "per W group. No stats line for R or F groups.",
     "17 s1 'Work stats lines: the existing J02 form'; JOBS.md@f529c2b :527-531"),
    ("I-10", "field-tallies: one {\"tally\":name,\"count\":n} line per catalog tally whose total "
             "is above 0.",
     "18 s1 JOBS row; JOBS.md@f529c2b :527"),
    ("I-11", "NOT_STORED_FIELD is +1 per present key per record for the 9 listed keys; "
             "ISSN_NOT_STORED and ISBN_NOT_STORED +1 per array value; ROLE_NOT_STORED and "
             "SEQUENCE_NOT_STORED +1 per author whose key is present; NAME_PARTS_NOT_STORED +1 "
             "per GIVEN_FAMILY author; ZERO_AUTHOR_WORK in addition to FIELD_MISSING_AUTHOR.",
     "17 s8 table"),
    ("I-12", "FIELD_MISSING_<KEY> is +1 per record, or per author for author sub-keys, where the "
             "key is absent, for every <KEY> the 16 s5 catalog lists. So FIELD_MISSING_ORCID and "
             "FIELD_MISSING_AUTHENTICATED_ORCID are each 45 (47 authors, 2 with the key), though "
             "the 17 s8 prediction column does not list them. See OQ-C2-2.",
     "17 s8 FIELD_MISSING_<KEY> row and 'C2 derives every value independently'"),
    ("I-13", "The author 'name' key is absent on all 47 authors, but the catalog has no "
             "FIELD_MISSING_NAME (only FIELD_NULL_NAME and FIELD_BLANK_NAME), so absence of "
             "'name' tallies nothing; an unknown tally name would be a J02 integrity failure.",
     "16 s5 tally catalog; 16 s4 FAILED row 'an unknown tally name'"),
    ("I-14", "affiliation [] (25 authors) is neither missing nor null, and the catalog has no "
             "blank or empty tally for it, so it tallies nothing and gives affiliationsRaw [].",
     "16 s2 affiliation row; 16 s5 catalog"),
    ("I-15", "ISSUED_DATE_PRECISION_DROPPED is +1 per record whose date-parts[0] holds more "
             "than the year (L23 [[2017,7]], L27 [[2018,2,5]]). YEAR_CONFLICT_* compare the "
             "published-* year with a non-null issued year only; L21's [[null]] has no "
             "published-* key, so YEAR_ONLY_IN_PUBLISHED_DATES is 0.",
     "16 s3; 17 s10 issued and published-* rules"),
    ("I-16", "NO_FIRST_SEQUENCE_AUTHOR is per record with at least one author and no 'first' "
             "(L26); authorless records do not count it.",
     "16 s2 sequence row 'OBSERVED 1, L26'"),
    ("I-17", "UNMAPPED_NESTED_FIELD applies to author keys; the role entries "
             "{vocabulary, role} and affiliation {name} are read by their own rows. No author "
             "has another key, so it is 0. Read-only objects (created, indexed, deposited, "
             "published-*) are not visited inside beyond the stated date-time and date-parts.",
     "16 s2 author sub-keys table, last row; 17 s10 read-only types"),
    ("I-18", "Counters count accepted lines unless the name says otherwise; PUBLISHED_VENUES is "
             "the number of lines in venues; VENUE_VARIANT counts V groups with more than one "
             "distinct line; MENTIONS and PUBLISHED_MENTIONS count mentions; ASSERTIONS_* count "
             "assertions by namespace on accepted lines; PUBLISHED_ASSERTIONS the lines in "
             "assertions.",
     "16 s5 counters and driver invariants; 17 s8 'Counting unit and scope'; 16 s4"),
    ("I-19", "Run ID masking: every line is given with the runId value replaced by the literal "
             "<RUN_ID>. The run ID occurs only as provenance.runId in these outputs (rejects, "
             "which also carry runId, are empty). Compare an actual line after replacing its "
             "run's ID text with <RUN_ID>.",
     "21 C2 'per-named-output line multisets, with the run ID masked'; 16 s9 Crossref runs. "
     "See OQ-C2-3"),
    ("I-20", "Results do not depend on the interpreter's Unicode tables: every string this tool "
             "folds or normalizes is checked to be NFC already and to hold only ASCII and "
             "Latin-1 letters (here U+00E1, U+00E3, U+00E9, U+00ED, U+00F3, U+00F6), whose "
             "toLowerCase(Locale.ROOT) and Python lower() agree.",
     "21 C2 'no interpreter or unicodedata version embedded'; 16 s1 D-C2 OBSERVED NFC names"),
    ("I-21", "Bounds: the largest line is 7,111 bytes, JSON depth at most 5, at most 22 authors "
             "and at most 22 array members (an author list; the bounded arrays of 17 s11 reach "
             "2), at most 3 assertions per work, and the input is 29,311 bytes, all inside "
             "SourceBounds.design. BUNDLE_TOO_LARGE is not reached: the bundle wire "
             "(source-bundle-v1) is outside the allowed set, but its rendered records here are a "
             "few KiB.",
     "16 s4 bounds table; 17 s11"),
]

OPEN_QUESTIONS = [
    ("OQ-C2-1", "16 s5 names the 19 REJECT_<reason> counters only as 'the 19 existing "
                "source-reject-v1 reasons'. 18 of them are named in 16 s2-s4 and 17 s10. The "
                "19th, TOO_MANY_ASSOCIATIONS, is named only in JOBS.md@f529c2b :500, and 17 s1 "
                "says catalog names come only from 16 s5. This file lists it as REJECT_"
                "TOO_MANY_ASSOCIATIONS with value 0. Every REJECT_* value is 0 whatever the "
                "name. The orchestrator should confirm the 19th name."),
    ("OQ-C2-2", "17 s8 makes FIELD_MISSING_<KEY> exact for author sub-keys, which gives "
                "FIELD_MISSING_ORCID 45 and FIELD_MISSING_AUTHENTICATED_ORCID 45. The 17 s8 "
                "prediction column lists FIELD_MISSING_* values for AUTHOR, CONTAINER_TITLE, "
                "PUBLISHED_PRINT, PUBLISHED_ONLINE, ISSN, ISBN and GIVEN only. This file follows "
                "the rule. The orchestrator should confirm before C3 that C3 tallies both."),
    ("OQ-C2-3", "The run ID mask form (the <RUN_ID> literal at provenance.runId) is this file's "
                "convention. 16 s9 cites the phase-4f/56 s2.1 wording, which is outside the C2 "
                "input set. The C4 consuming spec must apply the same substitution."),
    ("OQ-C2-4", "Counter presence: the frozen text does not say whether a zero-valued J02 "
                "counter appears in the job's counter report or is absent. This file gives every "
                "one of the 42 values; a listed 0 is satisfied by an absent counter only if the "
                "orchestrator rules so."),
]


# ---- main --------------------------------------------------------------------------------------------


def build():
    self_checks()
    inputs = verify_inputs()
    data = read(PART)
    meta = json.loads(read(META).decode("utf-8"))
    if len(data) > MAX_INPUT_BYTES:
        raise SystemExit("input above maxInputBytes")
    lines, no_final_newline = frame_lines(data)
    tallies = {name: 0 for name in TALLIES}
    objs, outcomes, per_line, max_depth = [], [], [], 0
    for n, (offset, raw) in enumerate(lines, start=1):
        if b"\r" in raw:
            raise Undetermined("a CR in line %d" % n)
        obj, depth = parse_line(raw)
        max_depth = max(max_depth, depth)
        o = assemble(n, obj, tallies)
        objs.append(obj)
        outcomes.append(o)
        per_line.append({
            "line": n, "offset": offset, "byteLength": len(raw),
            "sha256": hashlib.sha256(raw).hexdigest(), "decision": "ACCEPTED",
            "doi": o["doi"], "workId": o["workId"], "recordType": o["recordType"],
            "year": o["year"], "venueId": o["venue"]["venueId"] if o["venue"] else None,
            "authors": [{"position": m["position"], "rawName": m["rawName"],
                         "basis": m["basis"], "sequence": m["sequence"],
                         "mentionId": m["mentionId"]} for m in o["authors"]],
            "assertionIds": [a["assertionId"] for a in o["assertions"]],
        })
    checked = cross_check_meta(data, meta, objs, outcomes)
    outputs, variants, venue_groups = render_outputs(outcomes, tallies)

    accepted = len(outcomes)
    mentions = sum(len(o["authors"]) for o in outcomes)
    by_ns = {ns: sum(1 for o in outcomes for a in o["assertions"] if a["namespace"] == ns)
             for ns in ("doi", "orcid", "ror")}
    ingest = {"INPUT": len(lines), "ACCEPTED": accepted, "REJECTED": 0, "DUPLICATE": 0,
              "CONFLICT": 0, "MISSING_KEY": 0, "SCHEMA_FAILURE": 0}
    crossref = {"REJECT_" + r: 0 for r in REJECT_REASONS}
    crossref.update({
        "NO_FINAL_NEWLINE": 1 if no_final_newline else 0,
        "MENTIONS": mentions,
        "ASSERTIONS_DOI": by_ns["doi"], "ASSERTIONS_ORCID": by_ns["orcid"],
        "ASSERTIONS_ROR": by_ns["ror"],
        "YEAR_POPULATED": sum(1 for o in outcomes if o["year"] is not None),
        "YEAR_ABSENT": sum(1 for o in outcomes if o["year"] is None),
        "VENUE_POPULATED": sum(1 for o in outcomes if o["venue"]),
        "VENUE_ABSENT": sum(1 for o in outcomes if not o["venue"]),
        "AUTHORLESS_WORKS": sum(1 for o in outcomes if not o["authors"]),
        "PUBLISHED_WORKS": len(outputs["works"]),
        "PUBLISHED_MENTIONS": len(outputs["mentions"]),
        "PUBLISHED_ASSERTIONS": len(outputs["assertions"]),
        "PUBLISHED_VENUES": len(outputs["venues"]),
        "CONFLICT_BUNDLES": 0,
        "VENUE_VARIANT": variants,
    })
    assert list(crossref) == CROSSREF_COUNTERS
    # 16 s5 driver invariants.
    assert ingest["INPUT"] == ingest["ACCEPTED"] + ingest["REJECTED"] == len(lines)
    assert ingest["REJECTED"] == sum(crossref["REJECT_" + r] for r in REJECT_REASONS)
    assert ingest["ACCEPTED"] == crossref["YEAR_POPULATED"] + crossref["YEAR_ABSENT"] \
        == crossref["VENUE_POPULATED"] + crossref["VENUE_ABSENT"]
    assert crossref["ASSERTIONS_DOI"] == ingest["ACCEPTED"]

    predictions = [
        # (name, kind, predicted value, citation)
        ("REJECTED", "counter", 0, "16 s7 'the consults expect 0 rejects'"),
        ("MENTIONS", "counter", 47, "16 s2 author row"),
        ("AUTHORLESS_WORKS", "counter", 12, "16 s2 author row"),
        ("VENUE_ABSENT", "counter", 6, "16 s2 container-title row"),
        ("YEAR_ABSENT", "counter", 1, "16 s3 L21"),
        ("ASSERTIONS_ORCID", "counter", 2, "16 s1 D-C4"),
        ("ASSERTIONS_ROR", "counter", 0, "16 s2 affiliation[k].id row"),
        ("NOT_STORED_FIELD", "tally", 228, "17 s8"),
        ("ISSN_NOT_STORED", "tally", 16, "17 s8"),
        ("ISBN_NOT_STORED", "tally", 38, "17 s8"),
        ("ROLE_NOT_STORED", "tally", 47, "17 s8"),
        ("SEQUENCE_NOT_STORED", "tally", 47, "17 s8"),
        ("NAME_PARTS_NOT_STORED", "tally", 41, "17 s8"),
        ("FIELD_MISSING_AUTHOR", "tally", 12, "17 s8"),
        ("FIELD_MISSING_CONTAINER_TITLE", "tally", 6, "17 s8"),
        ("FIELD_MISSING_PUBLISHED_PRINT", "tally", 2, "17 s8"),
        ("FIELD_MISSING_PUBLISHED_ONLINE", "tally", 22, "17 s8"),
        ("FIELD_MISSING_ISSN", "tally", 19, "17 s8"),
        ("FIELD_MISSING_ISBN", "tally", 8, "17 s8"),
        ("FIELD_MISSING_GIVEN", "tally", 6, "17 s8"),
        ("ZERO_AUTHOR_WORK", "tally", 12, "17 s8"),
        ("FAMILY_ONLY_NAME", "tally", 6, "16 s2 author sub-keys"),
        ("NO_FIRST_SEQUENCE_AUTHOR", "tally", 1, "16 s2 sequence row"),
        ("AUTHENTICATED_ORCID_FALSE", "tally", 2, "16 s2 authenticated-orcid row"),
        ("CONTAINER_TITLE_EXTRA_MEMBER", "tally", 5, "16 s2 container-title row"),
        ("ISSUED_YEAR_NULL", "tally", 1, "16 s3"),
        ("ISSUED_DATE_PRECISION_DROPPED", "tally", 2, "16 s3"),
        ("YEAR_CONFLICT_PUBLISHED_PRINT", "tally", 0, "16 s2 published-print row"),
        ("YEAR_CONFLICT_PUBLISHED_ONLINE", "tally", 4, "16 s2 published-online row"),
        ("DOI_RAW_DIFFERS_FROM_NORMALIZED", "tally", 0, "16 s2 DOI row"),
    ]
    values = dict(ingest)
    values.update(crossref)
    values.update(tallies)
    cross = [{"name": n, "kind": k, "predicted": p, "derived": values[n], "agrees": p == values[n],
              "citation": c} for n, k, p, c in predictions]

    doc = {
        "generator": GENERATOR,
        "command": COMMAND,
        "workOrder": WORK_ORDER,
        "authority": "phase-4g 16 (frozen design) as amended by 17 then 18, the later winning; "
                     "order 21 section C2",
        "evidenceClass": EVIDENCE_CLASS,
        "allowedInputs": inputs,
        "metaCrossCheck": "PASS: %d part-01 facts agree with meta.json" % checked,
        "run": {"job": PRODUCER, "source": SOURCE, "snapshot": SNAPSHOT, "policyVersion": POLICY,
                "runIdMask": RUN_ID_MASK, "batchIdInNoLine": BATCH_ID,
                "otherRunParameters": "design bounds; any reducer count and split size (no "
                                      "value below depends on them)"},
        "matching": "each named output is a multiset of lines across its part files, compared "
                    "after the run ID is replaced by " + RUN_ID_MASK + "; lines are listed in "
                    "unsigned UTF-8 byte order and no part placement is predicted; an output "
                    "with 0 lines has no part file",
        "namedOutputLineCounts": {k: len(v) for k, v in outputs.items()},
        "namedOutputs": outputs,
        "counters": {"ScholarChainIngest": ingest, "ScholarChainCrossref": crossref},
        "counterCount": len(ingest) + len(crossref),
        "tallies": {name: tallies[name] for name in TALLIES},
        "tallyCount": len(TALLIES),
        "nonZeroTallies": sum(1 for name in TALLIES if tallies[name] > 0),
        "lines": per_line,
        "venueGroups": [{"venueId": vid, "values": len(vs), "distinct": len(set(vs))}
                        for vid, vs in sorted(venue_groups.items(),
                                              key=lambda kv: kv[0].encode("utf-8"))],
        "observedMaxima": {"lineBytes": max(len(r) for _, r in lines), "jsonDepth": max_depth,
                           "authorsPerWork": max(len(o["authors"]) for o in outcomes),
                           "assertionsPerWork": max(len(o["assertions"]) for o in outcomes),
                           "inputBytes": len(data)},
        "predictionCrossCheck": cross,
        "interpretations": [{"id": i, "reading": r, "citation": c} for i, r, c in INTERPRETATIONS],
        "openQuestions": [{"id": i, "question": q} for i, q in OPEN_QUESTIONS],
    }
    return json.dumps(doc, indent=1, ensure_ascii=True) + "\n"


if __name__ == "__main__":
    try:
        text = build()
    except Undetermined as e:
        sys.stderr.write("undetermined, no prediction made: %s\n" % e)
        sys.exit(2)
    path = os.path.join(ROOT, OUT)
    if "--check" in sys.argv:
        try:
            with open(path, "rb") as fh:
                committed = fh.read()
        except FileNotFoundError:
            sys.stderr.write("missing: " + OUT + "\n")
            sys.exit(1)
        if committed != text.encode("utf-8"):
            sys.stderr.write("differs from regeneration: " + OUT + "\n")
            sys.exit(1)
        print("identical (1 file)")
    else:
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "wb") as fh:
            fh.write(text.encode("utf-8"))
        print("wrote " + OUT)
