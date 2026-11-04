#!/usr/bin/env python3
"""Independent vectors for source-identifier-assertion-v1 and source-association-v1
(test-engineer, work order 4C-TEST-CONTRACTS-1).

Run as:  python3 -I tests/contracts/tools/gen_source_assertion_vectors.py [--check]

Standard library only (hashlib, json, os, re, sys). This is a second implementation of the frozen
Phase 4C design: docs/agent-runs/phase-04/phase-4c/08-frozen-design.md section 1 and
03-domain-design-report.md sections 1 to 7. It reads nothing from modules/core, shares no code with
it, and was written without reading the domain-engineer's generator
(modules/core/tools/gen_source_assertion_goldens.py) or its outputs. Every input is synthetic.

Rules implemented here, with their source:

  ID framing (IdHash, scheme v1; 03 section 3):
      field(s) = <UTF-8 byte length>:<UTF-8 bytes>,
      H        = first 128 bits of SHA-256(field(tag) field("v1") field(input)...), 32 lowercase hex
      assertionId   = sia1:H("scholarchain.source-identifier-assertion",
                             sourceType, snapshot, recordId, sourcePath, namespace)
      associationId = sas1:H("scholarchain.source-association",
                             sourceType, snapshot, recordId, sourcePath, kind)
  normalizedValue (03 section 1.3, 08 section 1):
      doi                  lexicalDoi Right and hasDoiShape -> its normalized text, else null
      orcid                exactly https://orcid.org/ + checksum-valid bare iD -> bare iD;
                           exactly a checksum-valid bare iD -> itself; else null
      openalex-author      OpenAlexAuthorId.normalize Right -> bare A<digits>; sentinels
                           A9999999999 and A5317838346 and the null/deleted markers -> null
      openalex-work, -institution, -topic
                           bare L<digits> or exactly https://openalex.org/ + bare -> bare, else null
      mag, pmid, pmcid, ror, openalex-ids-other
                           always null
      03 section 1.3 also says a Some value must be a Text.isToken. normalize is a total function
      and a normalization failure is not an error (03 section 6), so a DOI whose lower-cased form
      leaves the token limit is expected to give null. That reading is marked in the vector
      "doi-lowercase-expands-past-token-limit"; it is an interpretation, reported as such.
  rawValue (03 section 1.2): 1 to 512 UTF-16 units, no unpaired surrogate, not Text.isBlank, no
      Character.isISOControl code point; spaces kept exactly.
  SourcePath (03 section 4): ASCII, 1 to 512 characters,
      path = segment *("." segment); segment = key *("[" index "]");
      key = [A-Za-z_][A-Za-z0-9_-]{0,63}; index = 0 | [1-9][0-9]{0,8}
  sourceIndex (03 section 2.2): the index ending the last segment, else null.
  ScoreText (03 section 2.2): -?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?, ASCII, at most 64.
  Subject table (03 section 1.1 and 08 section 1).
  Wire layout (03 section 7), with Provenance written as provenance-v1.

The DOI rules (lexicalDoi, hasDoiShape) and the Text.isBlank/isToken code point sets are the same
second implementation as tests/contracts/tools/gen_text_normalization_vectors.py (test-engineer's
own earlier generator), copied here so this script stands alone.

Strings that can hold odd code points are stored as space-separated UTF-16 code units in hex. A null
expected value means None or Left. With --check the script regenerates in memory and exits 1 if the
committed file differs.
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
OUT = "source-assertion-vectors.independent.json"

MAX_TOKEN = 512
ASSERTION_TAG = "scholarchain.source-identifier-assertion"
ASSOCIATION_TAG = "scholarchain.source-association"
ASSERTION_SCHEMA = "source-identifier-assertion-v1"
ASSOCIATION_SCHEMA = "source-association-v1"

# ---- framing ------------------------------------------------------------------------------------


def field(s):
    b = s.encode("utf-8")
    return str(len(b)).encode("ascii") + b":" + b + b","


def preimage(tag, fields):
    return b"".join(field(x) for x in [tag, "v1"] + list(fields))


def hashed(prefix, tag, fields):
    pre = preimage(tag, fields)
    return pre, prefix + ":" + hashlib.sha256(pre).hexdigest()[:32]


def assertion_id(source_type, snapshot, record_id, path, namespace):
    return hashed("sia1", ASSERTION_TAG, [source_type, snapshot, record_id, path, namespace])


def association_id(source_type, snapshot, record_id, path, kind):
    return hashed("sas1", ASSOCIATION_TAG, [source_type, snapshot, record_id, path, kind])


# ---- code point sets (JDK documentation, as in gen_text_normalization_vectors.py) ---------------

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
    # String.trim: strips code units <= U+0020 at both ends.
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
    """None for a Left, else (normalized, hasDoiShape)."""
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


# ---- ORCID: weighted-sum reference (sum over 16 symbols of 2^(15-i) * v, valid when = 1 mod 11) --

_ORCID_SHAPE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]", re.ASCII)


def orcid_valid(text):
    if not _ORCID_SHAPE.fullmatch(text):
        return False
    symbols = text.replace("-", "")
    total = 0
    for i, c in enumerate(symbols):
        v = 10 if c == "X" else ord(c) - 48
        total += v * (2 ** (15 - i))
    return total % 11 == 1


def make_orcid(base15):
    for check in "0123456789X":
        candidate = base15 + check
        text = "-".join(candidate[i:i + 4] for i in range(0, 16, 4))
        if orcid_valid(text):
            return text
    raise AssertionError("no check character")


# ---- normalization ------------------------------------------------------------------------------

OPENALEX_URL = "https://openalex.org/"
ORCID_URL = "https://orcid.org/"
LETTERS = {"openalex-work": "W", "openalex-institution": "I", "openalex-topic": "T"}
AUTHOR_SENTINELS = {"A9999999999", "A5317838346"}


def letter_digits(letter, s):
    return len(s) >= 2 and s[0] == letter and all("0" <= c <= "9" for c in s[1:])


def openalex_entity(letter, raw):
    bare = raw[len(OPENALEX_URL):] if raw.startswith(OPENALEX_URL) else raw
    if len(bare) <= MAX_TOKEN and letter_digits(letter, bare):
        return bare
    return None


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
        if raw.startswith(ORCID_URL):
            bare = raw[len(ORCID_URL):]
            result = bare if orcid_valid(bare) else None
        else:
            result = raw if orcid_valid(raw) else None
    elif namespace == "openalex-author":
        result = openalex_author(raw)
    elif namespace in LETTERS:
        result = openalex_entity(LETTERS[namespace], raw)
    elif namespace in ("mag", "pmid", "pmcid", "ror", "openalex-ids-other"):
        result = None
    else:
        raise AssertionError(namespace)
    return result if result is not None and is_token(result) else None


# ---- grammars -----------------------------------------------------------------------------------

_KEY = r"[A-Za-z_][A-Za-z0-9_-]{0,63}"
_INDEX = r"(?:0|[1-9][0-9]{0,8})"
_SEGMENT = _KEY + r"(?:\[" + _INDEX + r"\])*"
_PATH = re.compile(_SEGMENT + r"(?:\." + _SEGMENT + r")*", re.ASCII)
_SCORE = re.compile(r"-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?", re.ASCII)
_LAST_INDEX = re.compile(r"\[([0-9]+)\]\Z", re.ASCII)


def path_valid(p):
    return 1 <= len(p) <= MAX_TOKEN and all(ord(c) < 128 for c in p) and _PATH.fullmatch(p) is not None


def last_index(p):
    if not path_valid(p):
        return None
    m = _LAST_INDEX.search(p)
    return int(m.group(1)) if m else None


def score_valid(s):
    return 1 <= len(s) <= 64 and all(ord(c) < 128 for c in s) and _SCORE.fullmatch(s) is not None


def raw_value_valid(s):
    return (
        1 <= utf16_length(s) <= MAX_TOKEN
        and not has_unpaired_surrogate(s)
        and not is_blank(s)
        and not any(is_iso_control(ord(c)) for c in s)
    )


SUBJECTS = ["WORK", "MENTION", "INSTITUTION", "TOPIC"]
NAMESPACES = ["doi", "openalex-work", "mag", "pmid", "pmcid", "openalex-ids-other",
              "openalex-author", "orcid", "openalex-institution", "ror", "openalex-topic"]
PRIMARY = {"doi": "WORK", "openalex-work": "WORK", "mag": "WORK", "pmid": "WORK", "pmcid": "WORK",
           "openalex-ids-other": "WORK", "openalex-author": "MENTION", "orcid": "MENTION",
           "openalex-institution": "INSTITUTION", "ror": "INSTITUTION", "openalex-topic": "TOPIC"}
FALLBACK = {"openalex-institution": "MENTION", "ror": "MENTION", "openalex-topic": "WORK"}
KINDS = ["MENTION_INSTITUTION", "WORK_TOPIC", "WORK_PRIMARY_TOPIC"]

# ---- encoding helpers ---------------------------------------------------------------------------


def units(s):
    if s is None:
        return None
    raw = s.encode("utf-16-be", "surrogatepass")
    return " ".join(raw[i:i + 2].hex().upper() for i in range(0, len(raw), 2))


def jstr(s):
    # Compact JSON string as core's renderer writes it for printable ASCII input.
    assert all(0x20 <= ord(c) < 0x7F for c in s), s
    return json.dumps(s, ensure_ascii=True)


def jopt(s):
    return "null" if s is None else jstr(s)


# ---- synthetic inputs ---------------------------------------------------------------------------

SOURCE = "OPENALEX"
SNAPSHOT = "contract-snapshot-2026-11-03"
RECORD = "W7000000001"
WORK_ID = "openalex:" + RECORD
RUN_ID = "run-" + hashlib.sha256(b"t1-contracts run").hexdigest()[:32]
PRODUCER = "SourceNormalizeJob"
POLICY = "openalex-slice-v1"


def mention(n):
    return "mnt1:" + hashlib.sha256(("t1-contracts mention %d" % n).encode("ascii")).hexdigest()[:32]


def provenance_json(record_id=RECORD, snapshot=SNAPSHOT):
    return (
        '{"schemaVersion":"provenance-v1","producer":' + jstr(PRODUCER)
        + ',"sources":[{"sourceType":' + jstr(SOURCE) + ',"snapshot":' + jstr(snapshot)
        + ',"recordId":' + jstr(record_id) + '}],"sourcesPointer":null,"runId":' + jstr(RUN_ID)
        + ',"policyVersion":' + jstr(POLICY)
        + ',"modelVersion":null,"promptVersion":null,"textHash":null}'
    )


def assertion_record(name, subject_kind, subject_id, namespace, path, raw):
    assert path_valid(path) and raw_value_valid(raw)
    assert subject_kind in (PRIMARY[namespace], FALLBACK.get(namespace))
    norm = normalize(namespace, raw)
    if subject_kind == FALLBACK.get(namespace) and namespace in ("openalex-institution",
                                                                 "openalex-topic"):
        assert norm is None, name
    _, ident = assertion_id(SOURCE, SNAPSHOT, RECORD, path, namespace)
    text = (
        '{"schemaVersion":' + jstr(ASSERTION_SCHEMA) + ',"assertionId":' + jstr(ident)
        + ',"subjectKind":' + jstr(subject_kind) + ',"subjectId":' + jstr(subject_id)
        + ',"namespace":' + jstr(namespace) + ',"sourcePath":' + jstr(path)
        + ',"rawValue":' + jstr(raw) + ',"normalizedValue":' + jopt(norm)
        + ',"provenance":' + provenance_json() + "}"
    )
    json.loads(text)
    return {"name": name, "codec": "SourceIdentifierAssertion", "id": ident,
            "normalizedValue": norm, "text": text}


def association_record(name, kind, from_id, to_id, path, score):
    assert path_valid(path) and (score is None or score_valid(score))
    assert score is None or kind != "MENTION_INSTITUTION"
    index = last_index(path)
    _, ident = association_id(SOURCE, SNAPSHOT, RECORD, path, kind)
    text = (
        '{"schemaVersion":' + jstr(ASSOCIATION_SCHEMA) + ',"associationId":' + jstr(ident)
        + ',"kind":' + jstr(kind) + ',"fromId":' + jstr(from_id) + ',"toId":' + jstr(to_id)
        + ',"sourcePath":' + jstr(path) + ',"sourceIndex":' + ("null" if index is None else str(index))
        + ',"score":' + jopt(score) + ',"provenance":' + provenance_json() + "}"
    )
    json.loads(text)
    return {"name": name, "codec": "SourceAssociation", "id": ident, "sourceIndex": index,
            "text": text}


def id_vector(name, family, source_type, snapshot, record_id, path, label):
    if family == "assertion":
        pre, ident = assertion_id(source_type, snapshot, record_id, path, label)
        tag = ASSERTION_TAG
    else:
        pre, ident = association_id(source_type, snapshot, record_id, path, label)
        tag = ASSOCIATION_TAG
    return {"name": name, "family": family, "sourceType": source_type, "snapshot": snapshot,
            "recordId": record_id, "sourcePath": path, "label": label, "tag": tag,
            "preimageHex": pre.hex(), "id": ident}


def long_path(n):
    # A valid path of exactly n characters: 63-character keys joined by '.', then a short tail key.
    parts, used = [], 0
    while n - used > 64:
        parts.append("k" * 63)
        used += 64
    parts.append("t" * (n - used))
    p = ".".join(parts)
    assert len(p) == n
    return p


def main():
    # ---- hand-worked checks of the second implementation against the specification text ----------
    # 03 section 3 example preimages, byte for byte.
    assert preimage(ASSERTION_TAG, ["OPENALEX", "synthetic-snapshot-1", "W1",
                                    "authorships[0].author.orcid", "orcid"]) == (
        b"40:scholarchain.source-identifier-assertion,2:v1,8:OPENALEX,20:synthetic-snapshot-1,"
        b"2:W1,27:authorships[0].author.orcid,5:orcid,")
    assert preimage(ASSOCIATION_TAG, ["OPENALEX", "synthetic-snapshot-1", "W1", "topics[0]",
                                      "WORK_TOPIC"]) == (
        b"31:scholarchain.source-association,2:v1,8:OPENALEX,20:synthetic-snapshot-1,2:W1,"
        b"9:topics[0],10:WORK_TOPIC,")
    # ORCID's published example iDs.
    assert orcid_valid("0000-0002-1825-0097") and orcid_valid("0000-0002-1694-233X")
    assert not orcid_valid("0000-0002-1825-0098") and not orcid_valid("0000-0002-1694-233x")
    # 03 section 2.2 sourceIndex examples.
    assert last_index("topics[2]") == 2
    assert last_index("authorships[1].institutions[0]") == 0
    assert last_index("primary_topic") is None
    # 03 section 8 score examples.
    for s in ["0", "0.0", "1.0", "1e-05", "1E+2", "0.000699999975040555"]:
        assert score_valid(s), s
    for s in ["+1", ".5", "01", "1.", "NaN", "Infinity", " 1", "9" * 65]:
        assert not score_valid(s), s
    # 03 section 8 path examples.
    for p in ["a[01]", "a[-1]", "a..b", "a[0", "é"]:
        assert not path_valid(p), p
    # 08 section 3: "\t" is blank; a trailing newline is a control character.
    assert is_blank("\t") and not raw_value_valid("\t")
    assert not raw_value_valid("0000-0002-1825-0097\n")

    orcid_x = make_orcid("000000021694233")
    orcid_d = make_orcid("000000037000004")
    assert orcid_x == "0000-0002-1694-233X"
    bad_orcid = orcid_d[:-1] + ("0" if orcid_d[-1] != "0" else "1")

    # ---- normalization vectors ------------------------------------------------------------------
    norm_cases = [
        ("doi", "doi-bare-mixed-case", "10.5555/Contract.Test"),
        ("doi", "doi-https-wrapper", "https://doi.org/10.5555/ABC"),
        ("doi", "doi-dx-wrapper-upper", "HTTP://DX.DOI.ORG/10.5555/x"),
        ("doi", "doi-scheme", "doi:10.5555/Y"),
        ("doi", "doi-leading-space-trimmed-by-lexicalDoi", " 10.5555/Lead"),
        ("doi", "doi-no-shape-no-slash", "10.5555"),
        ("doi", "doi-no-shape-empty-suffix", "10.5555/"),
        ("doi", "doi-no-shape-word", "abc"),
        ("doi", "doi-no-shape-landing-page", "https://example.org/10.5555/x"),
        ("doi", "doi-two-values", "10.5555/a 10.5555/b"),
        ("doi", "doi-decomposed-accent", "10.5555/É"),
        ("doi", "doi-lowercase-expands-past-token-limit", "10.5555/" + "İ" * 300),
        ("orcid", "orcid-uri", ORCID_URL + "0000-0002-1825-0097"),
        ("orcid", "orcid-bare", "0000-0002-1825-0097"),
        ("orcid", "orcid-check-x", ORCID_URL + orcid_x),
        ("orcid", "orcid-check-lower-x", orcid_x[:-1] + "x"),
        ("orcid", "orcid-computed", orcid_d),
        ("orcid", "orcid-checksum-failure", bad_orcid),
        ("orcid", "orcid-checksum-failure-uri", ORCID_URL + bad_orcid),
        ("orcid", "orcid-http", "http://orcid.org/0000-0002-1825-0097"),
        ("orcid", "orcid-www", "https://www.orcid.org/0000-0002-1825-0097"),
        ("orcid", "orcid-upper-host", "https://ORCID.org/0000-0002-1825-0097"),
        ("orcid", "orcid-trailing-slash", ORCID_URL + "0000-0002-1825-0097/"),
        ("orcid", "orcid-leading-space", " 0000-0002-1825-0097"),
        ("orcid", "orcid-trailing-space", "0000-0002-1825-0097 "),
        ("orcid", "orcid-no-hyphens", "0000000218250097"),
        ("orcid", "orcid-scheme-prefix", "orcid:0000-0002-1825-0097"),
        ("orcid", "orcid-host-without-scheme", "orcid.org/0000-0002-1825-0097"),
        ("orcid", "orcid-full-width-digit", "0000-0002-1825-009７"),
        ("openalex-author", "author-url", OPENALEX_URL + "A7000000011"),
        ("openalex-author", "author-bare", "A5016346717"),
        ("openalex-author", "author-sentinel-null", "A9999999999"),
        ("openalex-author", "author-sentinel-null-url", OPENALEX_URL + "A9999999999"),
        ("openalex-author", "author-sentinel-deleted", "A5317838346"),
        ("openalex-author", "author-sentinel-deleted-url", OPENALEX_URL + "A5317838346"),
        ("openalex-author", "author-marker-null", "null"),
        ("openalex-author", "author-marker-null-upper", "NULL"),
        ("openalex-author", "author-marker-deleted-url", OPENALEX_URL + "Deleted"),
        ("openalex-author", "author-work-shaped", "W7000000001"),
        ("openalex-author", "author-fixture", "fixture-openalex:A1"),
        ("openalex-author", "author-lower-a", "a123"),
        ("openalex-author", "author-letter-only", "A"),
        ("openalex-author", "author-http", "http://openalex.org/A1"),
        ("openalex-author", "author-trailing-slash", OPENALEX_URL + "A1/"),
        ("openalex-work", "work-url", OPENALEX_URL + "W7000000001"),
        ("openalex-work", "work-bare", "W1"),
        ("openalex-work", "work-fixture", "fixture-openalex:W9000000001"),
        ("openalex-work", "work-http", "http://openalex.org/W1"),
        ("openalex-work", "work-trailing-slash", OPENALEX_URL + "W1/"),
        ("openalex-work", "work-lower-w", "w1"),
        ("openalex-work", "work-lower-w-url", OPENALEX_URL + "w1"),
        ("openalex-work", "work-wrong-letter", "I1"),
        ("openalex-work", "work-namespace-prefix", "openalex:W1"),
        ("openalex-work", "work-query", OPENALEX_URL + "W1?x=1"),
        ("openalex-work", "work-fragment", OPENALEX_URL + "W1#a"),
        ("openalex-work", "work-other-host", "https://api.openalex.org/W1"),
        ("openalex-work", "work-url-twice", OPENALEX_URL + OPENALEX_URL + "W1"),
        ("openalex-work", "work-full-width-digit", "W１"),
        ("openalex-work", "work-512", "W" + "1" * 511),
        ("openalex-institution", "institution-url", OPENALEX_URL + "I7000000005"),
        ("openalex-institution", "institution-wrong-letter-author", "A7000000005"),
        ("openalex-institution", "institution-fixture", "fixture-openalex:I1"),
        ("openalex-topic", "topic-bare", "T7000000009"),
        ("openalex-topic", "topic-letter-only-url", OPENALEX_URL + "T"),
        ("openalex-topic", "topic-wrong-letter", "W7000000009"),
        ("mag", "mag-digits", "2741809807"),
        ("pmid", "pmid-url", "https://pubmed.ncbi.nlm.nih.gov/7000013"),
        ("pmcid", "pmcid-url", "https://www.ncbi.nlm.nih.gov/pmc/articles/PMC7000014"),
        ("ror", "ror-url", "https://ror.org/05contract"),
        ("openalex-ids-other", "other-wikidata", "Q42"),
        ("openalex-ids-other", "other-looks-like-doi", "10.5555/abc"),
        ("openalex-ids-other", "other-looks-like-work", OPENALEX_URL + "W1"),
        ("openalex-ids-other", "other-looks-like-orcid", "0000-0002-1825-0097"),
    ]
    normalization = [{"name": n, "namespace": ns, "raw": units(raw), "expected": units(normalize(ns, raw))}
                     for ns, n, raw in norm_cases]
    expected_somes = {
        "doi-bare-mixed-case": "10.5555/contract.test", "doi-https-wrapper": "10.5555/abc",
        "doi-dx-wrapper-upper": "10.5555/x", "doi-scheme": "10.5555/y",
        "doi-leading-space-trimmed-by-lexicalDoi": "10.5555/lead",
        "doi-decomposed-accent": "10.5555/é",
        "orcid-uri": "0000-0002-1825-0097", "orcid-bare": "0000-0002-1825-0097",
        "orcid-check-x": orcid_x, "orcid-computed": orcid_d,
        "author-url": "A7000000011", "author-bare": "A5016346717",
        "work-url": "W7000000001", "work-bare": "W1", "work-512": "W" + "1" * 511,
        "institution-url": "I7000000005", "topic-bare": "T7000000009",
    }
    for v, (ns, n, raw) in zip(normalization, norm_cases):
        assert v["expected"] == units(expected_somes.get(n)), (n, normalize(ns, raw))

    # ---- OpenAlexEntityId vectors ---------------------------------------------------------------
    entity_cases = [
        ("Work", "W", "bare", "W4293024177"),
        ("Work", "W", "url", OPENALEX_URL + "W4293024177"),
        ("Institution", "I", "bare", "I47720641"),
        ("Institution", "I", "url", OPENALEX_URL + "I47720641"),
        ("Topic", "T", "bare", "T11181"),
        ("Topic", "T", "url", OPENALEX_URL + "T11181"),
        ("Work", "W", "fixture", "fixture-openalex:W9000000001"),
        ("Institution", "I", "fixture", "fixture-openalex:I9000000001"),
        ("Topic", "T", "fixture", "fixture-openalex:T9000000001"),
        ("Work", "W", "http", "http://openalex.org/W1"),
        ("Institution", "I", "http", "http://openalex.org/I1"),
        ("Topic", "T", "http", "http://openalex.org/T1"),
        ("Work", "W", "trailing-slash", OPENALEX_URL + "W1/"),
        ("Institution", "I", "trailing-slash", OPENALEX_URL + "I1/"),
        ("Topic", "T", "trailing-slash", OPENALEX_URL + "T1/"),
        ("Work", "W", "lower-case", "w1"),
        ("Institution", "I", "lower-case-url", OPENALEX_URL + "i1"),
        ("Topic", "T", "lower-case", "t1"),
        ("Work", "W", "wrong-letter-institution", "I1"),
        ("Work", "W", "wrong-letter-author", "A1"),
        ("Institution", "I", "wrong-letter-topic-url", OPENALEX_URL + "T1"),
        ("Topic", "T", "wrong-letter-work", "W1"),
        ("Work", "W", "upper-host", "https://OPENALEX.ORG/W1"),
        ("Work", "W", "openalex-namespace", "openalex:W1"),
        ("Work", "W", "letter-only", "W"),
        ("Work", "W", "empty", ""),
        ("Work", "W", "digits-only", "1"),
        ("Work", "W", "leading-space", " W1"),
        ("Work", "W", "trailing-newline", "W1\n"),
        ("Work", "W", "sign", "W-1"),
        ("Work", "W", "decimal", "W1.0"),
        ("Work", "W", "arabic-indic-digit", "W١"),
        ("Work", "W", "at-512", "W" + "9" * 511),
        ("Work", "W", "over-512", "W" + "9" * 512),
        ("Work", "W", "url-with-512-bare", OPENALEX_URL + "W" + "9" * 511),
    ]
    entities = [{"name": k.lower() + "-" + n, "kind": k, "raw": units(raw),
                 "bare": units(openalex_entity(letter, raw))}
                for k, letter, n, raw in entity_cases]
    assert sum(1 for e in entities if e["bare"] is not None) == 8

    # ---- rawValue vectors -----------------------------------------------------------------------
    raw_cases = [
        ("one-unit", "1", True),
        ("512-units", "7" * 512, True),
        ("513-units", "7" * 513, False),
        ("510-plus-pair-is-512-units", "7" * 510 + "\U0001d11e", True),
        ("511-plus-pair-is-513-units", "7" * 511 + "\U0001d11e", False),
        ("256-pairs-is-512-units", "\U0001d11e" * 256, True),
        ("257-pairs-is-514-units", "\U0001d11e" * 257, False),
        ("empty", "", False),
        ("space", " ", False),
        ("tab-is-blank", "\t", False),
        ("ideographic-space", "　", False),
        ("em-space-and-space", "  ", False),
        ("information-separator-alone", "\u001c", False),
        ("nul-inside", "12\u000034", False),
        ("tab-inside", "12\t34", False),
        ("newline-at-end", "0000-0002-1825-0097\n", False),
        ("carriage-return-at-start", "\r1234", False),
        ("delete", "12\u007f", False),
        ("next-line-alone", "\u0085", False),
        ("c1-control-inside", "12\u009f34", False),
        ("high-surrogate-alone", "\ud800", False),
        ("low-surrogate-inside", "12\udc0034", False),
        ("reversed-pair", "\udc00\ud800", False),
        ("leading-space-kept", " 1234", True),
        ("trailing-space-kept", "1234 ", True),
        ("inner-spaces-kept", "12  34", True),
        ("nbsp-kept", " 1234", True),
        ("zero-width-space-kept", "​1234", True),
        ("line-separator-inside-kept", "12 34", True),
        ("decomposed-kept", "é", True),
        ("supplementary-kept", "\U0001f600", True),
    ]
    raw_values = []
    for n, s, expected in raw_cases:
        assert raw_value_valid(s) == expected, n
        raw_values.append({"name": n, "raw": units(s), "valid": expected})

    # ---- SourcePath vectors ---------------------------------------------------------------------
    path_cases = [
        ("simple", "id"), ("dotted", "ids.openalex"), ("underscore-start", "_x"),
        ("hyphen-in-key", "a-b"), ("digit-in-key", "a1"),
        ("index", "topics[2]"), ("index-zero", "topics[0]"), ("nested-index", "a[1][2]"),
        ("index-then-key", "authorships[1].author.observed_orcids[2]"),
        ("institution-element", "authorships[1].institutions[0]"),
        ("index-then-key-no-index-end", "authorships[1].raw_orcid"),
        ("primary-topic", "primary_topic"), ("max-index", "a[999999999]"),
        ("key-64", "k" * 64), ("key-65", "k" * 65), ("path-512", long_path(512)),
        ("path-513", long_path(513)), ("index-10-digits", "a[1234567890]"),
        ("empty", ""), ("dot", "."), ("trailing-dot", "a."), ("leading-dot", ".a"),
        ("double-dot", "a..b"), ("leading-zero", "a[01]"), ("negative", "a[-1]"),
        ("unclosed", "a[0"), ("empty-index", "a[]"), ("stray-close", "a]"),
        ("hex-index", "a[0x1]"), ("space-in-index", "a[ 1]"), ("index-first", "[0]"),
        ("digit-start", "0a"), ("hyphen-start", "-a"), ("space", "a b"),
        ("non-ascii-letter", "é"), ("full-width-letter", "ａ"),
        ("dot-then-index", "a.[0]"), ("key-after-index", "a[0]b"), ("digit-segment", "a.0"),
        ("nul", "a\u0000"), ("trailing-space", "a "), ("plus-index", "a[+1]"),
        ("arabic-indic-index", "a[١]"), ("dollar", "$.a"), ("slash", "a/b"),
    ]
    paths = []
    for n, p in path_cases:
        paths.append({"name": n, "path": units(p), "valid": path_valid(p), "lastIndex": last_index(p)})
    assert [x["valid"] for x in paths[:16]] == [True] * 14 + [False, True]
    assert not any(x["valid"] for x in paths[16:])

    # ---- ScoreText vectors ----------------------------------------------------------------------
    score_cases = [
        "0", "0.0", "1.0", "1", "-0", "-0.0", "1e-05", "1E+2", "1e5", "0.000699999975040555",
        "123456789", "-1.5e-300", "1" * 64, "1" * 65, "0." + "1" * 62, "0." + "1" * 63,
        "+1", ".5", "01", "-01", "00", "1.", "1.e5", "1e", "1e+", "-", "", "NaN", "Infinity",
        "-Infinity", " 1", "1 ", "0x1", "1_0", "1,0", "1.2.3", "--1", "１", "١",
        "1e5.0", "1E-", "0.0\n",
    ]
    scores = [{"name": "score-%02d" % i, "text": units(s), "valid": score_valid(s)}
              for i, s in enumerate(score_cases)]
    assert sum(1 for s in scores if s["valid"]) == 14

    # ---- subject table --------------------------------------------------------------------------
    table = []
    for ns in NAMESPACES:
        for subject in SUBJECTS:
            table.append({"namespace": ns, "subject": subject,
                          "primary": PRIMARY[ns] == subject,
                          "fallback": FALLBACK.get(ns) == subject,
                          "allowed": subject in (PRIMARY[ns], FALLBACK.get(ns))})
    assert sum(1 for t in table if t["allowed"]) == 14

    # ---- stable-ID vectors ----------------------------------------------------------------------
    ids = []
    for ns in NAMESPACES:
        ids.append(id_vector("assertion-ns-" + ns, "assertion", SOURCE, SNAPSHOT, RECORD,
                             "ids.same", ns))
    for kind in KINDS:
        ids.append(id_vector("association-kind-" + kind, "association", SOURCE, SNAPSHOT, RECORD,
                             "topics[0]", kind))
    ids += [
        id_vector("assertion-path-doi", "assertion", SOURCE, SNAPSHOT, RECORD, "doi", "doi"),
        id_vector("assertion-path-ids-doi", "assertion", SOURCE, SNAPSHOT, RECORD, "ids.doi", "doi"),
        id_vector("assertion-snapshot-a", "assertion", SOURCE, "snap-a", RECORD, "ids.mag", "mag"),
        id_vector("assertion-snapshot-b", "assertion", SOURCE, "snap-b", RECORD, "ids.mag", "mag"),
        id_vector("assertion-ror-under-authorship-0", "assertion", SOURCE, SNAPSHOT, RECORD,
                  "authorships[0].institutions[0].ror", "ror"),
        id_vector("assertion-ror-under-authorship-1", "assertion", SOURCE, SNAPSHOT, RECORD,
                  "authorships[1].institutions[0].ror", "ror"),
        id_vector("assertion-framing-ab-c", "assertion", SOURCE, "ab", "c", "x", "mag"),
        id_vector("assertion-framing-a-bc", "assertion", SOURCE, "a", "bc", "x", "mag"),
        id_vector("assertion-multibyte-record", "assertion", "DBLP", "snap-é",
                  "rec-é\U0001d11e", "ids.mag", "mag"),
        id_vector("assertion-path-512", "assertion", SOURCE, SNAPSHOT, RECORD, long_path(512),
                  "openalex-ids-other"),
        id_vector("assertion-spec-03-example", "assertion", SOURCE, "synthetic-snapshot-1", "W1",
                  "authorships[0].author.orcid", "orcid"),
        id_vector("association-spec-03-example", "association", SOURCE, "synthetic-snapshot-1",
                  "W1", "topics[0]", "WORK_TOPIC"),
        id_vector("association-snapshot-a", "association", SOURCE, "snap-a", RECORD, "topics[1]",
                  "WORK_TOPIC"),
        id_vector("association-snapshot-b", "association", SOURCE, "snap-b", RECORD, "topics[1]",
                  "WORK_TOPIC"),
        id_vector("association-path-topics-1", "association", SOURCE, SNAPSHOT, RECORD, "topics[1]",
                  "WORK_TOPIC"),
        id_vector("association-path-topics-10", "association", SOURCE, SNAPSHOT, RECORD,
                  "topics[10]", "WORK_TOPIC"),
    ]
    all_ids = [v["id"] for v in ids]
    assert len(set(all_ids)) == len(all_ids)
    spec_example = [v for v in ids if v["name"] == "association-spec-03-example"][0]
    assert spec_example["preimageHex"] == preimage(ASSOCIATION_TAG, ["OPENALEX", "synthetic-snapshot-1",
                                                                "W1", "topics[0]",
                                                                "WORK_TOPIC"]).hex()

    # ---- full records ---------------------------------------------------------------------------
    inst = "openalex:I7000000005"
    topic = "openalex:T7000000009"
    records = [
        assertion_record("a-mention-orcid-observed", "MENTION", mention(1), "orcid",
                         "authorships[1].author.observed_orcids[2]", ORCID_URL + orcid_x),
        assertion_record("a-mention-orcid-raw-bad-checksum", "MENTION", mention(2), "orcid",
                         "authorships[2].raw_orcid", bad_orcid),
        assertion_record("a-mention-orcid-leading-space", "MENTION", mention(2), "orcid",
                         "authorships[2].author.orcid", " " + orcid_d),
        assertion_record("a-work-mag", "WORK", WORK_ID, "mag", "ids.mag", "2741809807"),
        assertion_record("a-work-pmid", "WORK", WORK_ID, "pmid", "ids.pmid",
                         "https://pubmed.ncbi.nlm.nih.gov/7000013"),
        assertion_record("a-work-pmcid", "WORK", WORK_ID, "pmcid", "ids.pmcid",
                         "https://www.ncbi.nlm.nih.gov/pmc/articles/PMC7000014"),
        assertion_record("a-work-doi", "WORK", WORK_ID, "doi", "doi",
                         "https://doi.org/10.5555/Contract.Test"),
        assertion_record("a-work-doi-no-shape", "WORK", WORK_ID, "doi", "ids.doi", "10.5555"),
        assertion_record("a-work-openalex-id", "WORK", WORK_ID, "openalex-work", "id",
                         OPENALEX_URL + RECORD),
        assertion_record("a-work-openalex-ids-differs", "WORK", WORK_ID, "openalex-work",
                         "ids.openalex", "fixture-openalex:W9000000001"),
        assertion_record("a-work-ids-other", "WORK", WORK_ID, "openalex-ids-other", "ids.wikidata",
                         "Q42"),
        assertion_record("a-work-ids-other-doi-shaped", "WORK", WORK_ID, "openalex-ids-other",
                         "ids.extra_doi", "10.5555/abc"),
        assertion_record("a-mention-author", "MENTION", mention(1), "openalex-author",
                         "authorships[1].author.id", OPENALEX_URL + "A7000000011"),
        assertion_record("a-mention-author-sentinel", "MENTION", mention(3), "openalex-author",
                         "authorships[3].author.id", OPENALEX_URL + "A9999999999"),
        assertion_record("a-institution-id", "INSTITUTION", inst, "openalex-institution",
                         "authorships[0].institutions[3].id", OPENALEX_URL + "I7000000005"),
        assertion_record("a-institution-ror", "INSTITUTION", inst, "ror",
                         "authorships[0].institutions[3].ror", "https://ror.org/05contract"),
        assertion_record("a-mention-institution-fallback", "MENTION", mention(1),
                         "openalex-institution", "authorships[1].institutions[1].id",
                         "fixture-openalex:I1"),
        assertion_record("a-mention-ror-fallback", "MENTION", mention(1), "ror",
                         "authorships[1].institutions[1].ror", "https://ror.org/05fallback"),
        assertion_record("a-topic-id", "TOPIC", topic, "openalex-topic", "topics[4].id",
                         "T7000000009"),
        assertion_record("a-work-topic-fallback", "WORK", WORK_ID, "openalex-topic",
                         "primary_topic.id", OPENALEX_URL + "T"),
        association_record("s-work-topic-1-0", "WORK_TOPIC", WORK_ID, topic, "topics[0]", "1.0"),
        association_record("s-work-topic-long-decimal", "WORK_TOPIC", WORK_ID, topic, "topics[12]",
                           "0.000699999975040555"),
        association_record("s-work-topic-exponent", "WORK_TOPIC", WORK_ID, topic, "topics[7]",
                           "1E+2"),
        association_record("s-work-topic-negative-zero", "WORK_TOPIC", WORK_ID, topic, "topics[8]",
                           "-0.0"),
        association_record("s-work-topic-no-score", "WORK_TOPIC", WORK_ID, topic, "topics[3]", None),
        association_record("s-work-primary-topic", "WORK_PRIMARY_TOPIC", WORK_ID, topic,
                           "primary_topic", "0.9871"),
        association_record("s-mention-institution", "MENTION_INSTITUTION", mention(1), inst,
                           "authorships[1].institutions[0]", None),
        association_record("s-mention-institution-big-index", "MENTION_INSTITUTION", mention(4),
                           inst, "authorships[4].institutions[999999999]", None),
    ]
    assert len({r["id"] for r in records}) == len(records)

    doc = {
        "generator": "tests/contracts/tools/gen_source_assertion_vectors.py",
        "workOrder": "4C-TEST-CONTRACTS-1",
        "synthetic": True,
        "encoding": "raw, path, text and expected/bare are space-separated UTF-16 code units in "
                    "hex; null means None or Left",
        "constants": {"sourceType": SOURCE, "snapshot": SNAPSHOT, "recordId": RECORD,
                      "workId": WORK_ID, "runId": RUN_ID, "producer": PRODUCER, "policy": POLICY},
        "stableIds": ids,
        "normalization": normalization,
        "openAlexEntity": entities,
        "rawValue": raw_values,
        "sourcePath": paths,
        "scoreText": scores,
        "subjectTable": table,
        "records": records,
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
