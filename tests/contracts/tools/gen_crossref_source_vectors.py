#!/usr/bin/env python3
"""Independent Crossref source contract vectors (test-engineer, Phase 4G-C work order C1-T).

Run as:  python3 -I -B tests/contracts/tools/gen_crossref_source_vectors.py [--check]

Never import this file: -B keeps the interpreter from writing __pycache__, and nothing imports it.
Standard library only (hashlib, json, os, re, sys, unicodedata). Build variant under test:
contractTests, Scala 3, against `core` only. core212 is not reachable from contractTests; the
domain-engineer's shared-source spec covers it at property level (17 section 6, 18 section 7).

Sources, and nothing else:
  - the frozen design docs/agent-runs/phase-04/phase-4g/16-design-freeze.md section 1 and 7, as
    amended by 17-design-addendum-1.md sections 1 and 6 and 18-design-addendum-2.md section 1;
  - the tracked sample datasets/samples/crossref-doi-cohort/
    crossref-doi-cohort-2026-11-04-b1.part-01.jsonl, read here and checked against the SHA-256 in
    17 section 13 before anything is derived;
  - test-engineer's own earlier generators in this directory (gen_id_vectors.py for the IdHash
    framing and the mnt1 field order, gen_source_assertion_vectors.py for the sia1 preimage and the
    doi and orcid normalization, gen_text_normalization_vectors.py for text-normalization-v1). Their
    rules are re-implemented here, not imported, so this script stands alone.
Nothing under modules/ was read, and the domain-engineer's Crossref vectors were not read.

Rules implemented, with their source:

  framing    field(s) = <UTF-8 byte length>:<UTF-8 bytes>,
             H(tag, f...) = first 32 hex of SHA-256(field(tag) field("v1") field(f)...)
  D-C1       CrossrefDoi.recordId(raw), each step in order, every Left at path "$":
               1. null or an unpaired surrogate: Left
               2. Text.isToken(raw): no whitespace or control anywhere, 1 to 512 UTF-16 units
               3. TextNormalization.lexicalDoi(raw) is Right and reports no wrapper
               4. hasDoiShape(normalized)
               5. result = lexical normalized (NFC, Locale.ROOT lower case, NFC), still a token
  workId     StableIds.crossrefWorkId(raw) = recordId(raw) then workId(CROSSREF, _)
             = "crossref:" + recordId; no hash, no new prefix
  D-C2       CrossrefAuthorName.derive(given, family, name), version crossref-author-name-v1.
             A part is present when it is Some(s), s is well formed and canonical(s) is Right.
             Some(null) or an unpaired surrogate: Left at that part's path. A blank part is absent.
               given and family  -> given + " " + family  GIVEN_FAMILY
               family only       -> family                FAMILY_ONLY
               given only        -> given                 GIVEN_ONLY
               name only         -> name                  ORGANIZATION_NAME
               none present      -> Left at "$"
             Parts are used exactly as returned. nameIgnored = name present with a person part.
             normalizedName = TextNormalization.folded(rawName).
  mention    mnt1:H("scholarchain.author-mention", workId, position, rawName); position is the
             0-based author[] index; sequence is never an input
  sia1       sia1:H("scholarchain.source-identifier-assertion", "CROSSREF",
             "crossref-doi-cohort-2026-11-04", recordId, sourcePath, namespace); the DOI at
             sourcePath "DOI" namespace doi, an ORCID at "author[i].ORCID" namespace orcid
  D-C9       CrossrefSnapshot.problem(label) is None only for "crossref-doi-cohort-" followed by
             [0-9]{4}-[0-9]{2}-[0-9]{2}; a "-b<digits>" suffix gives "is a batch ID, not a snapshot
             label"

Every string that can hold an odd code point is written as space-separated UTF-16 code units in hex
(the "units" encoding); null means None or Left. A part of derive is null (None), the object
{"someNull": true} (Some(null)), or units (Some(s)). Each vector carries "evidence": OBSERVED
(read from the sample) or DEFENSIVE (a synthetic spec-built input, never claimed validated on the
sample). With --check the script regenerates in memory and exits 1 if the committed file differs.
"""
import hashlib
import json
import os
import re
import sys
import unicodedata

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", ".."))
RES = os.path.normpath(os.path.join(HERE, "..", "src", "test", "resources", "contracts"))
OUT = "crossref-source-vectors.independent.json"

SAMPLE = ("datasets/samples/crossref-doi-cohort/"
          "crossref-doi-cohort-2026-11-04-b1.part-01.jsonl")
SAMPLE_SHA256 = "0835aa5058077e2ebfcfbf87b3a10bb7f21973e2f5c84935a4f98d8cfd4b28ea"
DESIGN = [
    ("docs/agent-runs/phase-04/phase-4g/16-design-freeze.md",
     "b1da49d2e7a24c01478bde75a5dd2d958d9fac17c547e2aa64b75cb157e08a99"),
    ("docs/agent-runs/phase-04/phase-4g/17-design-addendum-1.md",
     "e06c167b9f18432cd61400ac878a9a9ebcc4c46c662bb1255a28678e14109979"),
    ("docs/agent-runs/phase-04/phase-4g/18-design-addendum-2.md",
     "cfdf38c2588c755626b79a306bfd57f4d7ad4b83f9e612a80c2426d9f6d83290"),
]

SOURCE = "CROSSREF"
SNAPSHOT = "crossref-doi-cohort-2026-11-04"
BATCH_ID = "crossref-doi-cohort-2026-11-04-b1"
WORK_PREFIX = "crossref:"
NAME_VERSION = "crossref-author-name-v1"
MENTION_TAG = "scholarchain.author-mention"
ASSERTION_TAG = "scholarchain.source-identifier-assertion"
BATCH_MESSAGE = "is a batch ID, not a snapshot label"
MAX_TOKEN = 512

# ---- framing (gen_id_vectors.py, gen_source_assertion_vectors.py) --------------------------------


def field(s):
    b = s.encode("utf-8")
    return str(len(b)).encode("ascii") + b":" + b + b","


def preimage(tag, fields):
    return b"".join(field(x) for x in [tag, "v1"] + list(fields))


def hashed(prefix, tag, fields):
    pre = preimage(tag, fields)
    return pre, prefix + ":" + hashlib.sha256(pre).hexdigest()[:32]


# ---- text-normalization-v1 (gen_text_normalization_vectors.py) -----------------------------------

WHITESPACE = (
    [0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x20, 0x85, 0xA0, 0x1680]
    + list(range(0x2000, 0x200B))
    + [0x2028, 0x2029, 0x202F, 0x205F, 0x3000]
)
assert len(WHITESPACE) == 25
WHITESPACE_SET = frozenset(WHITESPACE)
# Character.isWhitespace or Character.isSpaceChar (JDK documentation).
JAVA_SPACE_LIKE = frozenset(
    list(range(0x09, 0x0E)) + list(range(0x1C, 0x21))
    + [0xA0, 0x1680] + list(range(0x2000, 0x200B))
    + [0x2028, 0x2029, 0x202F, 0x205F, 0x3000]
)
WRAPPERS = [
    ("https://doi.org/", "HttpsDoiOrg"),
    ("http://doi.org/", "HttpDoiOrg"),
    ("https://dx.doi.org/", "HttpsDxDoiOrg"),
    ("http://dx.doi.org/", "HttpDxDoiOrg"),
    ("doi:", "DoiScheme"),
]


def has_unpaired_surrogate(s):
    return any(0xD800 <= ord(c) <= 0xDFFF for c in s)


def nfc(s):
    return unicodedata.normalize("NFC", s)


def utf16_length(s):
    return sum(2 if ord(c) > 0xFFFF else 1 for c in s)


def is_iso_control(cp):
    return cp <= 0x1F or 0x7F <= cp <= 0x9F


def is_token(s):
    return (
        len(s) > 0
        and utf16_length(s) <= MAX_TOKEN
        and not has_unpaired_surrogate(s)
        and not any(ord(c) in JAVA_SPACE_LIKE or is_iso_control(ord(c)) for c in s)
    )


def is_blank(s):
    return all(ord(c) in JAVA_SPACE_LIKE for c in s)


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


def canonical(s):
    if has_unpaired_surrogate(s):
        return None
    result = collapse(trim(nfc(s)))
    return None if is_blank(result) else result


def folded(s):
    c = canonical(s)
    return None if c is None else nfc(c.lower())


def ascii_lower(s):
    return "".join(chr(ord(c) + 32) if "A" <= c <= "Z" else c for c in s)


def has_doi_shape(n):
    if not n.startswith("10."):
        return False
    rest = n[3:]
    slash = rest.find("/")
    return 1 <= slash < len(rest) - 1


def lexical_doi(s):
    """None for a Left, else (normalized, wrapper name or None, hasDoiShape)."""
    if has_unpaired_surrogate(s):
        return None
    trimmed = trim(nfc(s))
    if not is_token(trimmed):
        return None
    wrapper, body = None, trimmed
    for prefix, name in WRAPPERS:
        if ascii_lower(trimmed[:len(prefix)]) == prefix:
            wrapper, body = name, trimmed[len(prefix):]
            break
    normalized = nfc(body.lower())
    if normalized == "":
        return None
    return normalized, wrapper, has_doi_shape(normalized)


# ---- D-C1 -----------------------------------------------------------------------------------------


def record_id(raw):
    if raw is None or has_unpaired_surrogate(raw):
        return None
    if not is_token(raw):
        return None
    lex = lexical_doi(raw)
    if lex is None:
        return None
    normalized, wrapper, shape = lex
    if wrapper is not None or not shape:
        return None
    return normalized if is_token(normalized) else None


def work_id(raw):
    rid = record_id(raw)
    return None if rid is None else WORK_PREFIX + rid


# ---- doi and orcid normalization (gen_source_assertion_vectors.py) --------------------------------

ORCID_URL = "https://orcid.org/"
_ORCID_SHAPE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]", re.ASCII)


def orcid_valid(text):
    if not _ORCID_SHAPE.fullmatch(text):
        return False
    total = 0
    for i, c in enumerate(text.replace("-", "")):
        total += (10 if c == "X" else ord(c) - 48) * (2 ** (15 - i))
    return total % 11 == 1


def normalize(namespace, raw):
    if namespace == "doi":
        r = lexical_doi(raw)
        result = r[0] if r is not None and r[2] else None
    elif namespace == "orcid":
        bare = raw[len(ORCID_URL):] if raw.startswith(ORCID_URL) else raw
        result = bare if orcid_valid(bare) else None
    else:
        raise AssertionError(namespace)
    return result if result is not None and is_token(result) else None


# ---- D-C2 -----------------------------------------------------------------------------------------

SOME_NULL = object()


def derive(given, family, name):
    """("left", [paths]) or ("right", rawName, normalizedName, basis, nameIgnored)."""
    bad, present = [], {}
    for key, part in (("given", given), ("family", family), ("name", name)):
        if part is None:
            present[key] = False
        elif part is SOME_NULL or has_unpaired_surrogate(part):
            bad.append(key)
        else:
            present[key] = canonical(part) is not None
    if bad:
        return ("left", bad)
    g, f, n = present["given"], present["family"], present["name"]
    if g and f:
        raw, basis = given + " " + family, "GIVEN_FAMILY"
    elif f:
        raw, basis = family, "FAMILY_ONLY"
    elif g:
        raw, basis = given, "GIVEN_ONLY"
    elif n:
        raw, basis = name, "ORGANIZATION_NAME"
    else:
        return ("left", ["$"])
    norm = folded(raw)
    assert norm is not None, raw
    return ("right", raw, norm, basis, n and (g or f))


# ---- D-C9 -----------------------------------------------------------------------------------------

_SNAPSHOT = re.compile(r"crossref-doi-cohort-[0-9]{4}-[0-9]{2}-[0-9]{2}", re.ASCII)
_BATCH = re.compile(r"crossref-doi-cohort-[0-9]{4}-[0-9]{2}-[0-9]{2}-b[0-9]+", re.ASCII)


def snapshot_problem(label):
    return _SNAPSHOT.fullmatch(label) is None


# ---- encoding -------------------------------------------------------------------------------------


def units(s):
    if s is None:
        return None
    raw = s.encode("utf-16-be", "surrogatepass")
    return " ".join(raw[i:i + 2].hex().upper() for i in range(0, len(raw), 2))


def part_json(p):
    if p is None:
        return None
    if p is SOME_NULL:
        return {"someNull": True}
    return units(p)


# ---- the sample -----------------------------------------------------------------------------------


def reject_duplicates(pairs):
    keys = [k for k, _ in pairs]
    assert len(keys) == len(set(keys)), "duplicate JSON key"
    return dict(pairs)


def read_sample():
    path = os.path.join(ROOT, SAMPLE)
    with open(path, "rb") as fh:
        data = fh.read()
    digest = hashlib.sha256(data).hexdigest()
    if digest != SAMPLE_SHA256:
        sys.stderr.write("sample SHA-256 differs: %s\n" % digest)
        sys.exit(4)
    assert data.endswith(b"\n")
    lines = data.decode("utf-8").split("\n")[:-1]
    assert len(lines) == 28
    return [json.loads(line, object_pairs_hook=reject_duplicates) for line in lines]


def opt_part(author, key):
    if key not in author:
        return None
    value = author[key]
    assert isinstance(value, str), (key, value)  # OBSERVED: strings only, no JSON null
    return value


def main():
    records = read_sample()

    # ---- hand-worked checks of the second implementation against the frozen text -------------------
    assert record_id("10.5555/AbC") == "10.5555/abc"
    assert record_id(" 10.5555/x") is None and lexical_doi(" 10.5555/x")[0] == "10.5555/x"
    assert record_id("doi:10.5555/x") is None and record_id("10.5555") is None
    assert record_id("10.5555/İ") == "10.5555/i̇"
    assert record_id("10.5555/" + "İ" * 504) is None
    assert utf16_length("10.5555/" + "İ" * 504) == 512
    assert derive("Ann", "Lee", None)[1:] == ("Ann Lee", "ann lee", "GIVEN_FAMILY", False)
    assert derive(None, None, None) == ("left", ["$"])
    assert derive("\u001c", "Lee", None)[3] == "FAMILY_ONLY"
    assert preimage(MENTION_TAG, ["crossref:10.1/a", "0", "A B"]) == (
        b"27:scholarchain.author-mention,2:v1,15:crossref:10.1/a,1:0,3:A B,")
    assert orcid_valid("0000-0002-1825-0097") and not orcid_valid("0000-0002-1825-0098")
    assert not snapshot_problem(SNAPSHOT) and snapshot_problem(BATCH_ID)

    # ---- (a) recordId and (b) crossrefWorkId: OBSERVED ---------------------------------------------
    record_vectors = []
    work_vectors = []
    dois = []
    for line, rec in enumerate(records, start=1):
        raw = rec["DOI"]
        assert isinstance(raw, str)
        rid = record_id(raw)
        # OBSERVED (16 section 1): already lowercase, bare ASCII tokens; the result equals the raw.
        assert rid == raw and all(0x21 <= ord(c) < 0x7F for c in raw) and raw == raw.lower()
        dois.append(raw)
        name = "observed-L%02d" % line
        record_vectors.append({"name": name, "evidence": "OBSERVED", "line": line,
                               "raw": units(raw), "expected": units(rid)})
        work_vectors.append({"name": name, "evidence": "OBSERVED", "line": line,
                             "raw": units(raw), "expected": units(work_id(raw))})
    assert len(set(dois)) == 28

    # ---- (a) recordId: DEFENSIVE -------------------------------------------------------------------
    secret = "zqx7Echo"  # a marker for the no-echo check; it never appears in a rule
    defensive_dois = [
        ("case-upper-suffix", "10.5555/" + secret.upper(), False),
        ("case-mixed", "10.5555/MiXeD.Case", False),
        ("case-registrant-and-suffix", "10.5555/ABC-def_GHI", False),
        ("nfd-composes", "10.5555/é", False),
        ("composes-only-after-lowercasing", "10.5555/J̌", False),
        ("dotted-capital-i", "10.5555/İ", False),
        ("dotted-capital-i-growth-past-512", "10.5555/" + "İ" * 504, True),
        ("dotted-capital-i-growth-within-512", "10.5555/" + "İ" * 252, False),
        ("sharp-s-capital", "10.5555/ẞ", False),
        ("at-512-units", "10.5555/" + "a" * 504, False),
        ("at-513-units", "10.5555/" + "a" * 505, True),
        ("astral-at-512-units", "10.5555/" + "a" * 502 + "\U0001f600", False),
        ("astral-at-513-units", "10.5555/" + "a" * 503 + "\U0001f600", True),
        ("nfc-growth-past-512", "10.5555/" + "a" * 503 + "क़", True),
        ("wrapper-https-doi-org", "https://doi.org/10.5555/" + secret, True),
        ("wrapper-http-doi-org", "http://doi.org/10.5555/x", True),
        ("wrapper-https-dx", "https://dx.doi.org/10.5555/x", True),
        ("wrapper-http-dx", "http://dx.doi.org/10.5555/x", True),
        ("wrapper-doi-scheme", "doi:10.5555/" + secret, True),
        ("wrapper-doi-scheme-upper", "DOI:10.5555/x", True),
        ("wrapper-upper-url", "HTTPS://DOI.ORG/10.5555/x", True),
        ("landing-page-not-a-wrapper", "https://example.org/10.5555/x", True),
        ("host-without-scheme", "doi.org/10.5555/x", True),
        ("leading-space", " 10.5555/" + secret, True),
        ("trailing-space", "10.5555/" + secret + " ", True),
        ("trailing-newline", "10.5555/x\n", True),
        ("inner-space", "10.5555/a " + secret, True),
        ("inner-tab", "10.5555/a\tb", True),
        ("inner-nbsp", "10.5555/a b", True),
        ("inner-ideographic-space", "10.5555/a　b", True),
        ("inner-line-separator", "10.5555/a b", True),
        ("inner-next-line-control", "10.5555/a\u0085b", True),
        ("inner-information-separator", "10.5555/a\u001cb", True),
        ("inner-nul", "10.5555/a\u0000" + secret, True),
        ("inner-delete", "10.5555/a\u007fb", True),
        ("zero-width-space-is-a-token", "10.5555/a​b", False),
        ("two-values", "10.5555/a 10.5555/b", True),
        ("empty", "", True),
        ("space", " ", True),
        ("ideographic-space-alone", "　", True),
        ("no-slash", "10.5555", True),
        ("empty-suffix", "10.5555/", True),
        ("empty-registrant", "10./x", True),
        ("wrong-directory", "11.5555/x", True),
        ("word", secret, True),
        ("high-surrogate-alone", "10.5555/" + secret + "\ud800", True),
        ("low-surrogate-inside", "10.5555/a\udc00b", True),
        ("reversed-pair", "10.5555/\udc00\ud800", True),
        ("query-kept", "10.5555/a?b=C", False),
        ("percent-kept", "10.5555/a%2Fb", False),
    ]
    for name, raw, is_left in defensive_dois:
        rid = record_id(raw)
        assert (rid is None) == is_left, (name, rid)
        record_vectors.append({"name": name, "evidence": "DEFENSIVE", "raw": units(raw),
                               "expected": units(rid), "echoProbe": secret in raw})
    record_vectors.append({"name": "null", "evidence": "DEFENSIVE", "raw": None,
                           "expected": None, "echoProbe": False})
    by_name = {v["name"]: v for v in record_vectors}
    assert by_name["nfd-composes"]["expected"] == units("10.5555/é")
    assert by_name["composes-only-after-lowercasing"]["expected"] == units("10.5555/ǰ")
    assert by_name["dotted-capital-i-growth-within-512"]["expected"] == units(
        "10.5555/" + "i̇" * 252)
    assert by_name["sharp-s-capital"]["expected"] == units("10.5555/ß")

    # ---- (b) crossrefWorkId: DEFENSIVE, Left propagation and collision pairs ------------------------
    for name, raw, is_left in defensive_dois:
        if name in ("case-mixed", "nfd-composes", "wrapper-doi-scheme", "leading-space",
                    "at-513-units", "dotted-capital-i-growth-past-512", "empty", "no-slash"):
            work_vectors.append({"name": name, "evidence": "DEFENSIVE", "raw": units(raw),
                                 "expected": units(work_id(raw))})
    collisions = []
    for name, a, b in [
        ("case-only", "10.5555/Collide.Case", "10.5555/collide.case"),
        ("case-only-registrant-digits", "10.5555/ABC", "10.5555/abc"),
        ("nfd-versus-nfc", "10.5555/café", "10.5555/café"),
        ("dotted-capital-i-versus-lowered", "10.5555/İ", "10.5555/i̇"),
    ]:
        wa, wb = work_id(a), work_id(b)
        assert wa is not None and wa == wb, name
        collisions.append({"name": name, "evidence": "DEFENSIVE", "a": units(a), "b": units(b),
                           "workId": units(wa)})

    # ---- (c) crossref-author-name-v1 and (d) mention IDs: OBSERVED ----------------------------------
    names = []
    mentions = []
    orcids = []
    for line, rec in enumerate(records, start=1):
        authors = rec.get("author")
        if authors is None:
            continue
        wid = work_id(rec["DOI"])
        for position, author in enumerate(authors):
            given = opt_part(author, "given")
            family = opt_part(author, "family")
            org = opt_part(author, "name")
            result = derive(given, family, org)
            assert result[0] == "right", (line, position)
            _, raw, norm, basis, ignored = result
            label = "observed-L%02d-a%02d" % (line, position)
            names.append({"name": label, "evidence": "OBSERVED", "line": line,
                          "position": position, "given": part_json(given),
                          "family": part_json(family), "nameField": part_json(org),
                          "expected": {"left": False, "rawName": units(raw),
                                       "normalizedName": units(norm), "basis": basis,
                                       "nameIgnored": ignored}})
            pre, mid = hashed("mnt1", MENTION_TAG, [wid, str(position), raw])
            mentions.append({"name": label, "evidence": "OBSERVED", "line": line,
                             "doi": units(rec["DOI"]), "workId": units(wid), "position": position,
                             "rawName": units(raw), "sequence": author.get("sequence"),
                             "preimageHex": pre.hex(), "id": mid})
            if "ORCID" in author:
                orcids.append((line, position, rec["DOI"], author["ORCID"]))
    bases = [n["expected"]["basis"] for n in names]
    assert len(names) == 47 and bases.count("GIVEN_FAMILY") == 41 and bases.count("FAMILY_ONLY") == 6
    assert sorted((n["line"], n["position"]) for n in names
                  if n["expected"]["basis"] == "FAMILY_ONLY") == [(22, i) for i in range(5)] + [(26, 0)]
    non_ascii = sorted((n["line"], n["position"]) for n in names
                       if any(int(u, 16) > 0x7F for u in n["expected"]["rawName"].split(" ")))
    assert non_ascii == [(9, 0), (27, 1), (27, 3), (27, 21)], non_ascii
    for n in names:  # OBSERVED: the 4 non-ASCII names are NFC and kept byte-exact
        raw = "".join(chr(int(u, 16)) for u in n["expected"]["rawName"].split(" "))
        assert nfc(raw) == raw
    l26 = [m for m in mentions if m["line"] == 26]
    assert len(l26) == 1 and l26[0]["position"] == 0 and l26[0]["sequence"] == "additional"
    assert len({m["id"] for m in mentions}) == 47

    # ---- (c) crossref-author-name-v1: DEFENSIVE -----------------------------------------------------
    N = SOME_NULL
    defensive_names = [
        ("given-only", "Ann", None, None),
        ("given-only-family-blank", "Ann", "  ", None),
        ("given-only-family-empty", "Ann", "", None),
        ("family-only-given-empty", "", "Lee", None),
        ("family-only-given-em-space", " ", "Lee", None),
        ("family-only-given-information-separator", "\u001c", "Lee", None),
        ("given-zero-width-space-is-present", "​", "Lee", None),
        ("organization-name-only", None, None, "Contract Consortium"),
        ("organization-name-blank-person-parts", " ", "\t", "Contract  Consortium"),
        ("name-ignored-with-given-family", "Ann", "Lee", "Contract Consortium"),
        ("name-ignored-with-family-only", None, "Lee", "Contract Consortium"),
        ("name-ignored-with-given-only", "Ann", None, "Contract Consortium"),
        ("name-blank-not-ignored", "Ann", "Lee", "   "),
        ("parts-kept-raw-padding", " Ann ", "Lee", None),
        ("parts-kept-raw-double-space", "Ann", "Lee  Smith", None),
        ("parts-kept-raw-nfd", "René", "Dupont", None),
        ("parts-kept-raw-case", "ANN", "LEE", None),
        ("parts-not-reordered", None, "Pavlos Vougiouklis", None),
        ("astral-given", "\U0001f600", "Lee", None),
        ("dotted-capital-i", "İpek", "Lee", None),
        ("none-present", None, None, None),
        ("all-empty", "", "", ""),
        ("all-blank", " ", "　", " "),
        ("name-only-blank", None, None, "  "),
        ("given-some-null", N, "Lee", None),
        ("family-some-null", "Ann", N, None),
        ("name-some-null", None, "Lee", N),
        ("given-high-surrogate", "Ann\ud800", "Lee", None),
        ("family-low-surrogate", "Ann", "\udc00Lee", None),
        ("name-reversed-pair", None, "Lee", "Org\udc00\ud800"),
    ]
    for name, given, family, org in defensive_names:
        result = derive(given, family, org)
        if result[0] == "left":
            expected = {"left": True, "paths": result[1]}
        else:
            _, raw, norm, basis, ignored = result
            expected = {"left": False, "rawName": units(raw), "normalizedName": units(norm),
                        "basis": basis, "nameIgnored": ignored}
        names.append({"name": name, "evidence": "DEFENSIVE", "given": part_json(given),
                      "family": part_json(family), "nameField": part_json(org),
                      "expected": expected})
    dn = {n["name"]: n["expected"] for n in names}
    assert dn["parts-kept-raw-padding"]["rawName"] == units(" Ann  Lee")
    assert dn["parts-kept-raw-padding"]["normalizedName"] == units("ann lee")
    assert dn["parts-kept-raw-nfd"]["rawName"] == units("René Dupont")
    assert dn["parts-kept-raw-nfd"]["normalizedName"] == units("rené dupont")
    assert dn["organization-name-blank-person-parts"]["rawName"] == units("Contract  Consortium")
    assert dn["organization-name-blank-person-parts"]["basis"] == "ORGANIZATION_NAME"
    assert dn["given-zero-width-space-is-present"]["basis"] == "GIVEN_FAMILY"
    assert dn["family-only-given-information-separator"]["basis"] == "FAMILY_ONLY"
    assert [dn[k]["nameIgnored"] for k in ("name-ignored-with-given-family",
                                           "name-ignored-with-family-only",
                                           "name-ignored-with-given-only",
                                           "name-blank-not-ignored",
                                           "organization-name-only")] == [True, True, True,
                                                                          False, False]
    assert dn["given-some-null"] == {"left": True, "paths": ["given"]}
    assert dn["all-blank"] == {"left": True, "paths": ["$"]}

    # ---- (e) sia1 preimages: 28 DOIs and 2 ORCIDs, OBSERVED -----------------------------------------
    assertions = []
    for line, rec in enumerate(records, start=1):
        raw = rec["DOI"]
        rid = record_id(raw)
        pre, aid = hashed("sia1", ASSERTION_TAG, [SOURCE, SNAPSHOT, rid, "DOI", "doi"])
        norm = normalize("doi", raw)
        assert norm == rid  # 16 section 1: normalize(Doi, raw) == Some(recordId(raw))
        assertions.append({"name": "observed-L%02d-doi" % line, "evidence": "OBSERVED",
                           "line": line, "subjectKind": "WORK", "recordId": units(rid),
                           "sourcePath": "DOI", "namespace": "doi", "rawValue": units(raw),
                           "normalizedValue": units(norm), "preimageHex": pre.hex(), "id": aid})
    assert [(o[0], o[1]) for o in orcids] == [(27, 0), (27, 2)]
    for line, position, doi, raw in orcids:
        rid = record_id(doi)
        path = "author[%d].ORCID" % position
        pre, aid = hashed("sia1", ASSERTION_TAG, [SOURCE, SNAPSHOT, rid, path, "orcid"])
        norm = normalize("orcid", raw)
        assert raw.startswith(ORCID_URL) and norm == raw[len(ORCID_URL):], raw
        assertions.append({"name": "observed-L%02d-a%02d-orcid" % (line, position),
                           "evidence": "OBSERVED", "line": line, "subjectKind": "MENTION",
                           "recordId": units(rid), "sourcePath": path, "namespace": "orcid",
                           "rawValue": units(raw), "normalizedValue": units(norm),
                           "preimageHex": pre.hex(), "id": aid})
    assert len(assertions) == 30 and len({a["id"] for a in assertions}) == 30
    # The snapshot is in the sia1 preimage: the batch ID in its place gives another ID.
    first = records[0]["DOI"]
    pre_b, aid_b = hashed("sia1", ASSERTION_TAG, [SOURCE, BATCH_ID, first, "DOI", "doi"])
    assert aid_b != assertions[0]["id"]
    snapshot_contrast = {"name": "batch-id-in-place-of-snapshot", "evidence": "DEFENSIVE",
                         "snapshot": BATCH_ID, "recordId": units(first), "sourcePath": "DOI",
                         "namespace": "doi", "preimageHex": pre_b.hex(), "id": aid_b,
                         "differsFrom": assertions[0]["name"]}

    # ---- (f) the snapshot predicate -----------------------------------------------------------------
    snapshot_cases = [
        ("observed-snapshot", SNAPSHOT),
        ("other-date", "crossref-doi-cohort-1999-01-31"),
        ("all-zero-digits", "crossref-doi-cohort-0000-00-00"),
        ("observed-batch-id", BATCH_ID),
        ("batch-two-digits", "crossref-doi-cohort-2026-11-04-b12"),
        ("batch-zero", "crossref-doi-cohort-2026-11-04-b0"),
        ("batch-no-digits", "crossref-doi-cohort-2026-11-04-b"),
        ("batch-upper-b", "crossref-doi-cohort-2026-11-04-B1"),
        ("batch-letters", "crossref-doi-cohort-2026-11-04-bx"),
        ("trailing-hyphen", "crossref-doi-cohort-2026-11-04-"),
        ("trailing-letter", "crossref-doi-cohort-2026-11-04x"),
        ("trailing-space", "crossref-doi-cohort-2026-11-04 "),
        ("leading-space", " crossref-doi-cohort-2026-11-04"),
        ("trailing-newline", "crossref-doi-cohort-2026-11-04\n"),
        ("short-month", "crossref-doi-cohort-2026-1-04"),
        ("short-year", "crossref-doi-cohort-26-11-04"),
        ("long-year", "crossref-doi-cohort-02026-11-04"),
        ("slashes", "crossref-doi-cohort-2026/11/04"),
        ("no-date", "crossref-doi-cohort-"),
        ("no-hyphen-before-date", "crossref-doi-cohort2026-11-04"),
        ("upper-prefix", "CROSSREF-DOI-COHORT-2026-11-04"),
        ("capitalized-prefix", "Crossref-doi-cohort-2026-11-04"),
        ("other-source-prefix", "openalex-doi-cohort-2026-11-04"),
        ("full-width-digits", "crossref-doi-cohort-２０２６-11-04"),
        ("arabic-indic-digits", "crossref-doi-cohort-٢٠٢٦-11-04"),
        ("empty", ""),
        ("prefix-twice", "crossref-doi-cohort-crossref-doi-cohort-2026-11-04"),
    ]
    snapshots = []
    for name, label in snapshot_cases:
        problem = snapshot_problem(label)
        snapshots.append({"name": name, "label": units(label), "problem": problem,
                          "batchMessage": _BATCH.fullmatch(label) is not None})
    assert [s["problem"] for s in snapshots[:3]] == [False, False, False]
    assert all(s["problem"] for s in snapshots[3:])
    assert [s["name"] for s in snapshots if s["batchMessage"]] == [
        "observed-batch-id", "batch-two-digits", "batch-zero"]

    doc = {
        "generator": "tests/contracts/tools/gen_crossref_source_vectors.py",
        "workOrder": "4G-C C1-T",
        "design": [{"path": p, "sha256": h} for p, h in DESIGN],
        "sample": {"path": SAMPLE, "sha256": SAMPLE_SHA256, "records": len(records)},
        "encoding": "raw, expected, label, names and values are space-separated UTF-16 code units "
                    "in hex; null means None or Left; a derive part is null (None), "
                    "{\"someNull\":true} (Some(null)) or units (Some)",
        "constants": {"sourceType": SOURCE, "snapshot": SNAPSHOT, "batchId": BATCH_ID,
                      "workIdPrefix": WORK_PREFIX, "authorNameVersion": NAME_VERSION,
                      "mentionTag": MENTION_TAG, "assertionTag": ASSERTION_TAG,
                      "batchMessage": BATCH_MESSAGE, "echoProbe": secret},
        "recordId": record_vectors,
        "workId": work_vectors,
        "workIdCollisions": collisions,
        "authorName": names,
        "mentions": mentions,
        "assertions": assertions,
        "snapshotContrast": snapshot_contrast,
        "snapshot": snapshots,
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
