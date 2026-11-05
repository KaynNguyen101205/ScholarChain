#!/usr/bin/env python3
"""Independent expected values for the Phase 4H Crossref enrichment (test-engineer, work order
4H-H2): the two identifier runs IR-S2 and IR-S1, and the measurement of the ratified policy
dblp-crossref-field-comparison-v1.

Run from anywhere as:

    python3 -I -B tests/adversarial/hadoop/tools/expected_crossref_enrichment.py
        [--check [--against DIR]] [--out-dir DIR]

Never import this file; -B keeps the interpreter from writing __pycache__. Standard library only
(hashlib, json, os, re, subprocess, sys, unicodedata, xml.parsers.expat). It runs no Hadoop, no sbt
and no network. The one subprocess is `git cat-file blob cd53f45:modules/hadoop/JOBS.md`, which
re-hashes that allowed input on every run.

Modes:
  (default)        write the three outputs below into the repository;
  --out-dir DIR    write the same three files, by base name, into DIR instead;
  --check          regenerate in memory and compare byte for byte with the committed files, or,
                   with --against DIR, with the files of the same base names in DIR; exit 1 on any
                   difference, 0 when all three are identical.
Exit 2 means Undetermined: a value the allowed inputs do not determine was needed, and nothing
was predicted or written.

Outputs:
  tests/adversarial/hadoop/src/test/resources/expected/crossref-enrichment.expected.json
  tests/adversarial/hadoop/src/test/resources/expected/crossref-enrichment-vectors.independent.json
  tests/contracts/src/test/resources/contracts/crossref-exact-identifier-vectors.independent.json

Allowed inputs (06 A-3 as amended by 07 F2, narrowed by the H2 work order, which forbids 04): the
ALLOWED_INPUTS list below, each re-hashed on every run; any difference stops the tool. Formulas
are copied, never imported, from the allowed generators:
  - expected_identifier_demo.py: IdHash framing, eio1, eig1, exc1, member digests, the J03
    observation and counter rules, the J04 group, conflict and counter rules;
  - expected_dblp_types.py: J01 field assembly (expat framing, title, year, booktitle venue,
    authors, mention IDs, R3 doi) for the S2 sample, which holds inproceedings records only;
  - expected_crossref_demo.py: the Crossref D-C1 record ID, folded, the venue ID, the author name
    rule, the sia1 assertion ID and the ORCID normalization, cross-checked against the committed
    crossref-demo.expected.json J02 lines;
  - gen_text_normalization_vectors.py (through the two above): the 25-code-point whitespace set.
The S1 J01 works are the accepted records of the committed dblp-types-raw.expected.json, read as
stored. The measurement is a second implementation of the policy, written from its text only.

Content rule (H-7, policy section 9): the expected file holds identifiers, classes, counts and the
non-text scalars year, recordType and author counts. A title appears only as the SHA-256 of its
titleKey, and an ORCID value only as the SHA-256 of its J03 normalizedValue, everywhere. The hash
convention is stated in each output's "conventions".
"""
import hashlib
import json
import os
import re
import subprocess
import sys
import unicodedata
import xml.parsers.expat

WORK_ORDER = "4H-H2"
GENERATOR = "tests/adversarial/hadoop/tools/expected_crossref_enrichment.py"
COMMAND = "python3 -I -B " + GENERATOR

ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)),
                                     "..", "..", "..", ".."))

OUT_EXPECTED = "tests/adversarial/hadoop/src/test/resources/expected/crossref-enrichment.expected.json"
OUT_VECTORS = ("tests/adversarial/hadoop/src/test/resources/expected/"
               "crossref-enrichment-vectors.independent.json")
OUT_CONTRACT = ("tests/contracts/src/test/resources/contracts/"
                "crossref-exact-identifier-vectors.independent.json")
OUTPUTS = [OUT_EXPECTED, OUT_VECTORS, OUT_CONTRACT]

DBLP_S2 = "datasets/samples/dblp-real/dblp-real-sample.xml"
CR_PART = "datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl"
CR_PROV = "datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.provenance.jsonl"
S1_EXPECTED = "tests/adversarial/hadoop/src/test/resources/expected/dblp-types-raw.expected.json"
CR_EXPECTED = "tests/adversarial/hadoop/src/test/resources/expected/crossref-demo.expected.json"
POLICY_PATH = "modules/entity-resolution/policy/dblp-crossref-field-comparison-v1.md"
POLICY_LABEL = "dblp-crossref-field-comparison-v1"
POLICY_SHA = "0ae20590c60e9ede23252ff84f83315d276b1a0aa7f86e8ba900c09ee0fa0421"
JOBS_BLOB = "cd53f45:modules/hadoop/JOBS.md"
JOBS_KEY = "git cat-file blob " + JOBS_BLOB

ALLOWED_INPUTS = [
    (DBLP_S2, "93917f5d48e8355e7e6448ccaf649a227d14e0a7630dffb0053d4466094bc2a4",
     "the S2 DBLP sample; J01 works of the S2 run, assembled here"),
    (CR_PART, "0835aa5058077e2ebfcfbf87b3a10bb7f21973e2f5c84935a4f98d8cfd4b28ea",
     "the 28 Crossref records; J02 works and assertions, assembled here"),
    (CR_PROV, "0d931f369655eeb403471f899442bd378cef6761e1928ad48691cf4ae0b4ef2f",
     "the cohort provenance; P and Q (policy 4.3)"),
    (S1_EXPECTED, "e16d1eb1d3efb9e29487894db0a1ca34b9927a82d75979817b2b1042181d8914",
     "the J01 works of the S1 raw-subset run, read as stored"),
    (CR_EXPECTED, "ffab569cd0e2bf9a7571aca29e096aa234889ab511631ba8b90681d622df83c7",
     "the J02 works and assertions lines, a cross-check of this tool's J02 assembly"),
    ("tests/adversarial/hadoop/tools/expected_identifier_demo.py",
     "770cf80a44733c86e06457b68422eede40810e684abf1cb8df9a2c3943aa1498",
     "J03/J04 formulas, copied"),
    ("tests/adversarial/hadoop/tools/expected_openalex_demo.py",
     "14b6993db716eeb6620cf81108dfc9f7405effd20c581e581ad96c791beb4097",
     "hash-bound only (the assertion visit it supplies is OpenAlex-only)"),
    ("tests/adversarial/hadoop/tools/expected_crossref_demo.py",
     "05b319e9a425ec3aca67f212a565b9f8b536ff56698fc1379dc5cb66b8211d4a",
     "Crossref assembly formulas and folded, copied"),
    ("tests/adversarial/hadoop/tools/expected_dblp_types.py",
     "d4045d6fd762872e288e1b273f1927d5a48d22ccd446c15a2398d34d0e0c4b2f",
     "J01 field assembly, copied"),
    ("tests/contracts/tools/gen_text_normalization_vectors.py",
     "24e1ff410fd429dfa304db034c41e0669e3f47a9e84cf79dcbed3d05cdedb0c6",
     "folded and the whitespace set W (through the copies above)"),
    ("docs/agent-runs/phase-04/phase-4b2/01-frozen-design.md",
     "7e708ed0d2f152edd66f379af43378c1891c162c10c20c82af9bb6325ade1148", "J01 section 5"),
    ("docs/agent-runs/phase-04/phase-4c/08-frozen-design.md",
     "099f1395028b697e5f282672f9d56f5cbae1e73e78e793adfdcbfb9a0cc60fa4", "hash-bound"),
    ("docs/agent-runs/phase-04/phase-4c/11-frozen-design-addendum-1.md",
     "ed79330ebf76c4b2ceb60ef7da323ff3a7eb9bae18b7dbe93ba164f34fa67947", "hash-bound"),
    ("docs/agent-runs/phase-04/phase-4d/08-frozen-design.md",
     "1a00ff40b0dae6091045025ebb2b88f533766753f51c411ac3d35a477d8eb7d3",
     "J03/J04 design: observation, group, conflict, counters"),
    ("docs/agent-runs/phase-04/phase-4d/10-frozen-design-addendum-1.md",
     "36369db80b3483a2c578949e955dd7760841def85643f6722a9112fca61c11a9", "N1 to N8"),
    ("docs/agent-runs/phase-04/phase-4d/11-code-reviewer-design-report-03-approve.md",
     "039ec7e8139d04f57b46d1838783cf6a45de21ebeb06491e11476f1aa63398b1", "C1 to C3, H1"),
    ("docs/agent-runs/phase-04/phase-4d/16-ruling-key-fixed-point.md",
     "72b1a45e2835eeb13c0dd40a467b0c95649b5acc713e49ec5dacb24e3a21e161",
     "K1, the fixed-point rule used by R-4"),
    ("docs/agent-runs/phase-04/phase-4g/16-design-freeze.md",
     "b1da49d2e7a24c01478bde75a5dd2d958d9fac17c547e2aa64b75cb157e08a99", "Crossref J02 rules"),
    ("docs/agent-runs/phase-04/phase-4g/17-design-addendum-1.md",
     "e06c167b9f18432cd61400ac878a9a9ebcc4c46c662bb1255a28678e14109979", "Crossref J02 rules"),
    ("docs/agent-runs/phase-04/phase-4g/18-design-addendum-2.md",
     "cfdf38c2588c755626b79a306bfd57f4d7ad4b83f9e612a80c2426d9f6d83290", "Crossref J02 rules"),
    (JOBS_KEY, "07697ea6f1dc3856693ed574ff9b8e7c6b27c8b4c374040fd7118b8ae79eae1e",
     "J03/J04 job contracts and counters; Crossref J02 subsection"),
    (POLICY_PATH, POLICY_SHA, "the ratified measurement rules (H1)"),
    ("docs/agent-runs/phase-04/next-slice-4h/06-addendum-1.md",
     "2d7b386a8685a7b4dc419d45bb324f15d3bcb27be7be8ac33818d9d0bccd4810", "A-3, A-4, A-5"),
    ("docs/agent-runs/phase-04/next-slice-4h/07-review-approve-and-final-package.md",
     "4476d138cac271c7b77a0ad349b97514155f8ce80b0763286b77d3091712323f", "F1 labels, F4"),
    ("docs/agent-runs/phase-04/phase-4h/04-h2-work-order.md",
     "da7edae9e86ef74f1026d216af1de9e08303303bdfa7d87aae104e0133e68d60", "this work order"),
]

# ---- run constants (07 F1; JOBS.md@cd53f45; 4G) --------------------------------------------------

LABEL_S2 = "2026-10-03"
LABEL_S1 = "2026-10-03-raw-s1"
LABEL_CR = "crossref-doi-cohort-2026-11-04"
LABEL_IR = {"IR-S2": LABEL_S2 + "__" + LABEL_CR, "IR-S1": LABEL_S1 + "__" + LABEL_CR}
RUNS = ("IR-S2", "IR-S1")
DBLP_LABEL = {"IR-S2": LABEL_S2, "IR-S1": LABEL_S1}
DBLP_CLASS = {"IR-S2": "REAL_RESERIALIZED", "IR-S1": "REAL_RAW_EXTRACT"}
CR_CLASS = "REAL_API_SAMPLE"
ID_RUN = "<ID_RUN>"
DBLP_RUN = "<DBLP_RUN>"
SOURCE_RUN = "<SOURCE_RUN>"
J03 = "ExactIdentifierIndexJob"
J04 = "ExactIdentifierJoinJob"
EXACT_POLICY = "exact-identifier-v1"
DBLP_POLICY = "dblp-slice-v2"
CR_POLICY = "crossref-slice-v1"
CR_PRODUCER = "SourceNormalizeJob"
MAX_TOKEN = 512
MEMBER_LIMIT = 1024
INDEXABLE = ["doi", "openalex-work", "orcid", "openalex-author"]
NAMESPACES = ["doi", "openalex-work", "mag", "pmid", "pmcid", "openalex-ids-other",
              "openalex-author", "orcid", "openalex-institution", "ror", "openalex-topic"]
PRIMARY = {"doi": "WORK", "openalex-work": "WORK", "orcid": "MENTION", "openalex-author": "MENTION"}
KINDS = ["MULTIPLE_VALUES_ON_SUBJECT", "KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT",
         "KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD"]


class Undetermined(Exception):
    """The allowed inputs do not determine a needed value: no prediction is made."""


# ---- IdHash framing and IDs (expected_identifier_demo.py :77-120) -------------------------------


def field(s):
    b = s.encode("utf-8")
    return str(len(b)).encode("ascii") + b":" + b + b","


def preimage(tag, fields):
    return b"".join(field(x) for x in [tag, "v1"] + list(fields))


def hashed(prefix, tag, fields):
    return prefix + ":" + hashlib.sha256(preimage(tag, fields)).hexdigest()[:32]


def mention_id(work_id, position, raw_name):
    return hashed("mnt1", "scholarchain.author-mention", [work_id, str(position), raw_name])


def observation_id(source_type, snapshot, record, origin, path, namespace):
    return hashed("eio1", "scholarchain.exact-identifier-observation",
                  [source_type, snapshot, record, origin, path, namespace])


def assertion_id(source_type, snapshot, record, path, namespace):
    return hashed("sia1", "scholarchain.source-identifier-assertion",
                  [source_type, snapshot, record, path, namespace])


def booktitle_venue_id(folded_name):
    return hashed("scv1", "scholarchain.venue", ["DBLP", folded_name])


def crossref_venue_id(folded_name):
    return hashed("scv1", "scholarchain.venue", ["CROSSREF", folded_name])


def b8(s):
    return s.encode("utf-8")


def utf8_sorted(values):
    return sorted(values, key=b8)


def usort(values):
    return sorted(set(values), key=b8)


def member_digest(tag, ids):
    return "sha256:" + hashlib.sha256(preimage(tag, utf8_sorted(set(ids)))).hexdigest()


def group_id(namespace, value, count, digest):
    return hashed("eig1", "scholarchain.exact-identifier-group",
                  [namespace, value, str(count), digest])


def conflict_id(kind, namespace, source_type, snapshot, record, subject, value, count, digest):
    return hashed("exc1", "scholarchain.exact-identifier-conflict",
                  [kind, namespace, source_type, snapshot, record or "", subject or "",
                   value or "", str(count), digest])


def sha_hex(text):
    """The value-hash convention of every output: lowercase hex SHA-256 of the UTF-8 bytes."""
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


# ---- text-normalization-v1 (expected_crossref_demo.py :219-326; W is its 25-point set) ----------

WHITESPACE = ([0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x20, 0x85, 0xA0, 0x1680] + list(range(0x2000, 0x200B))
              + [0x2028, 0x2029, 0x202F, 0x205F, 0x3000])
assert len(WHITESPACE) == 25
WHITESPACE_SET = frozenset(WHITESPACE)
JAVA_SPACE_LIKE = frozenset(
    list(range(0x09, 0x0E)) + list(range(0x1C, 0x21)) + [0xA0, 0x1680] + list(range(0x2000, 0x200B))
    + [0x2028, 0x2029, 0x202F, 0x205F, 0x3000])
DOI_WRAPPERS = ["https://doi.org/", "http://doi.org/", "https://dx.doi.org/", "http://dx.doi.org/",
                "doi:"]
ORCID_URL = "https://orcid.org/"
ORCID_SHAPE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]", re.ASCII)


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


def orcid_valid(text):
    if not ORCID_SHAPE.fullmatch(text):
        return False
    total = 0
    for i, c in enumerate(text.replace("-", "")):
        total += (10 if c == "X" else ord(c) - 48) * (2 ** (15 - i))
    return total % 11 == 1


def normalize(namespace, raw):
    """SourceIdentifierNormalization.normalize for the namespaces of these runs; None otherwise."""
    if namespace == "doi":
        r = lexical_doi(raw)
        out = r[0] if r is not None and r[2] else None
    elif namespace == "orcid":
        bare = raw[len(ORCID_URL):] if raw.startswith(ORCID_URL) else raw
        out = bare if orcid_valid(bare) else None
    elif namespace in NAMESPACES:
        if namespace in INDEXABLE:
            raise Undetermined("an OpenAlex namespace in a DBLP or Crossref run: " + namespace)
        out = None      # mag, pmid, pmcid, ror, openalex-ids-other never normalize (JOBS.md)
    else:
        raise Undetermined("unknown namespace " + namespace)
    return out if out is not None and is_token(out) else None


def crossref_record_id(raw):
    """16 s1 D-C1 (expected_crossref_demo.py :340-350): None for a Left."""
    if raw is None or has_unpaired_surrogate(raw) or not is_token(raw):
        return None
    lex = lexical_doi(raw)
    if lex is None or lex[1] is not None or not lex[2]:
        return None
    return lex[0] if is_token(lex[0]) else None


def counter_name(namespace):
    return namespace.upper().replace("-", "_")


# ---- the title key of the policy (section 5.3) ----------------------------------------------------


def title_key(x):
    """Remove one final U+002E, then every trailing code point of W; nothing else."""
    if x.endswith("."):
        x = x[:-1]
    end = len(x)
    while end > 0 and ord(x[end - 1]) in WHITESPACE_SET:
        end -= 1
    return x[:end]


# ---- inputs ------------------------------------------------------------------------------------


def read(path):
    if path == JOBS_KEY:
        try:
            done = subprocess.run(["git", "-C", ROOT, "cat-file", "blob", JOBS_BLOB],
                                  stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=True)
        except (OSError, subprocess.CalledProcessError) as e:
            raise SystemExit("cannot read the allowed input %s: %s" % (JOBS_KEY, e))
        return done.stdout
    with open(os.path.join(ROOT, path), "rb") as fh:
        return fh.read()


def verify_inputs():
    rows = []
    for path, sha, supplies in ALLOWED_INPUTS:
        got = hashlib.sha256(read(path)).hexdigest()
        if got != sha:
            raise SystemExit("allowed input changed: %s is %s, bound %s" % (path, got, sha))
        rows.append({"path": path, "sha256": sha, "supplies": supplies})
    return rows


def no_duplicates(pairs):
    keys = [k for k, _ in pairs]
    if len(keys) != len(set(keys)):
        raise Undetermined("a JSON object with a duplicate key")
    return dict(pairs)


def refuse_constant(name):
    raise Undetermined("non-JSON constant " + name)


def strict_json(text):
    return json.loads(text, object_pairs_hook=no_duplicates, parse_constant=refuse_constant)


def lf_lines(data):
    """LF-framed lines; a final LF adds no line (JOBS.md framing)."""
    text = data.decode("utf-8", "strict")
    lines = text.split("\n")
    if lines and lines[-1] == "":
        lines.pop()
    return lines


# ---- J01, S2 (expected_dblp_types.py frame and assemble, inproceedings only) --------------------


class Child(object):
    def __init__(self, name, attrs):
        self.name = name
        self.attrs = attrs
        self.text = ""
        self.nested = []


class Record(object):
    def __init__(self, tag, attrs):
        self.tag = tag
        self.attrs = attrs
        self.children = []

    def attr(self, name):
        for k, v in self.attrs:
            if k == name:
                return v
        return None

    def kids(self, name):
        return [c for c in self.children if c.name == name]


def frame(data):
    p = xml.parsers.expat.ParserCreate()
    p.ordered_attributes = True
    p.buffer_text = True
    st = {"depth": 0, "rec": None, "child": None}
    records = []

    def pairs(flat):
        return [(flat[i], flat[i + 1]) for i in range(0, len(flat), 2)]

    def start(name, attrs):
        st["depth"] += 1
        d = st["depth"]
        if d == 2:
            st["rec"] = Record(name, pairs(attrs))
        elif d == 3:
            st["child"] = Child(name, pairs(attrs))
        elif d > 3:
            st["child"].nested.append(name)

    def end(name):
        d = st["depth"]
        if d == 2:
            records.append(st["rec"])
            st["rec"] = None
        elif d == 3:
            st["rec"].children.append(st["child"])
            st["child"] = None
        st["depth"] -= 1

    def chars(text):
        if st["depth"] >= 3:
            st["child"].text += text

    p.StartElementHandler = start
    p.EndElementHandler = end
    p.CharacterDataHandler = chars
    p.Parse(data, True)
    return records


S2_CHILDREN = {"author", "title", "year", "ee", "url", "booktitle"}


def s2_works():
    """The J01 works of the S2 run. Any reject path, or a shape this narrow copy does not cover,
    is Undetermined."""
    works = []
    for rec in frame(read(DBLP_S2)):
        key = rec.attr("key")
        if rec.tag != "inproceedings" or key is None or not is_token(key):
            raise Undetermined("an S2 record outside the copied J01 subset")
        if [k for k, _ in rec.attrs] != ["key"] or \
                any(c.name not in S2_CHILDREN or c.nested for c in rec.children) or \
                any(k != "orcid" for c in rec.kids("author") for k, _ in c.attrs) or \
                any(c.attrs for c in rec.children if c.name != "author"):
            raise Undetermined("an S2 record with a child, attribute or markup not copied here")
        titles = usort(t.text for t in rec.kids("title"))
        if len(titles) != 1 or canonical(titles[0]) is None:
            raise Undetermined("S2 title count")
        years = usort(y.text for y in rec.kids("year"))
        if len(years) > 1 or (years and not re.fullmatch(r"[0-9]{4}", years[0])):
            raise Undetermined("S2 year")
        year = int(years[0]) if years else None
        links = [c.text for c in rec.children if c.name in ("ee", "url")]
        if not all(is_token(v) for v in links):
            raise Undetermined("S2 SOURCE_URL_NOT_TOKEN")
        authors = rec.kids("author")
        if any(canonical(a.text) is None for a in authors) or \
                any(not is_token(v) for a in authors for k, v in a.attrs):
            raise Undetermined("S2 BLANK_AUTHOR or SOURCE_AUTHOR_ID_NOT_TOKEN")
        venues = usort(c.text for c in rec.kids("booktitle"))
        if len(venues) > 1:
            raise Undetermined("S2 MULTIPLE_VENUES")
        venue_id = None
        if venues:
            f = folded(venues[0])
            if f is None:
                raise Undetermined("S2 blank booktitle")
            venue_id = booktitle_venue_id(f)
        wid = "dblp:" + key
        urls = []
        for v in links:
            if v not in urls:
                urls.append(v)
        shaped = []
        for v in links:
            x = lexical_doi(v)
            if x is not None and x[2] and x[0] not in shaped:
                shaped.append(x[0])
        doi = shaped[0] if len(shaped) == 1 and is_token(shaped[0]) else None
        works.append({
            "recordId": key, "workId": wid, "normalizedTitle": folded(titles[0]), "year": year,
            "venueId": venue_id, "recordType": "inproceedings", "sourceUrls": urls, "doi": doi,
            "authors": [{"mentionId": mention_id(wid, i, a.text),
                         "sourceAuthorIds": [v for k, v in a.attrs if k == "orcid"]}
                        for i, a in enumerate(authors)]})
    return works


def s1_works():
    doc = strict_json(read(S1_EXPECTED).decode("utf-8"))
    if doc["policyVersion"] != DBLP_POLICY:
        raise Undetermined("S1 policy label")
    works = []
    for r in doc["records"]:
        if r["decision"] != "ACCEPTED":
            continue
        works.append({
            "recordId": r["key"], "workId": r["workId"], "normalizedTitle": r["normalizedTitle"],
            "year": r["year"], "venueId": r["venue"]["venueId"] if r["venue"] else None,
            "recordType": r["recordType"], "sourceUrls": r["sourceUrls"], "doi": r["doi"],
            "authors": [{"mentionId": a["mentionId"], "sourceAuthorIds": a["sourceAuthorIds"]}
                        for a in r["authors"]]})
    return works


# ---- J02, Crossref (expected_crossref_demo.py assemble, the stored fields only) -----------------


def crossref_j02():
    works, assertions = [], []
    for n, line in enumerate(lf_lines(read(CR_PART)), start=1):
        obj = strict_json(line)
        if not isinstance(obj, dict):
            raise Undetermined("line %d is not an object" % n)
        doi_raw = obj.get("DOI")
        record_id = crossref_record_id(doi_raw) if isinstance(doi_raw, str) else None
        if record_id is None:
            raise Undetermined("line %d INVALID_ANCHOR or MISSING_ID" % n)
        wid = "crossref:" + record_id
        title = obj.get("title")
        if not isinstance(title, list) or len(title) != 1 or not isinstance(title[0], str) or \
                canonical(title[0]) is None:
            raise Undetermined("line %d title shape" % n)
        venue_id = None
        if "container-title" in obj:
            ct = obj["container-title"]
            if not isinstance(ct, list) or not ct or \
                    any(not isinstance(m, str) or canonical(m) is None for m in ct):
                raise Undetermined("line %d container-title shape" % n)
            venue_id = crossref_venue_id(folded(ct[0]))
        rtype = obj.get("type")
        if not isinstance(rtype, str) or canonical(rtype) is None:
            raise Undetermined("line %d type" % n)
        dp = obj.get("issued", {}).get("date-parts") if isinstance(obj.get("issued"), dict) \
            else None
        if not isinstance(dp, list) or len(dp) != 1 or not isinstance(dp[0], list) or not dp[0]:
            raise Undetermined("line %d issued shape" % n)
        y = dp[0][0]
        if y is None:
            year = None
        elif isinstance(y, int) and not isinstance(y, bool) and 1000 <= y <= 9999:
            year = y
        else:
            raise Undetermined("line %d year" % n)
        work_assertions = [{"subjectKind": "WORK", "subjectId": wid, "namespace": "doi",
                            "sourcePath": "DOI", "rawValue": doi_raw,
                            "normalizedValue": record_id}]
        mentions = []
        if "author" in obj:
            al = obj["author"]
            if not isinstance(al, list) or not al:
                raise Undetermined("line %d author shape" % n)
            for i, a in enumerate(al):
                if not isinstance(a, dict) or "name" in a:
                    raise Undetermined("line %d author %d shape" % (n, i))
                given, family = a.get("given"), a.get("family")
                for part in (given, family):
                    if part is not None and (not isinstance(part, str) or canonical(part) is None):
                        raise Undetermined("line %d author %d name part" % (n, i))
                if given is not None and family is not None:
                    raw_name = given + " " + family
                elif family is not None and "given" not in a:
                    raw_name = family
                else:
                    raise Undetermined("line %d author %d name basis" % (n, i))
                mid = mention_id(wid, i, raw_name)
                mentions.append(mid)
                if "ORCID" in a:
                    raw = a["ORCID"]
                    norm = normalize("orcid", raw) if isinstance(raw, str) else None
                    if norm is None:
                        raise Undetermined("line %d author %d ORCID" % (n, i))
                    work_assertions.append({"subjectKind": "MENTION", "subjectId": mid,
                                            "namespace": "orcid",
                                            "sourcePath": "author[%d].ORCID" % i,
                                            "rawValue": raw, "normalizedValue": norm})
        for x in work_assertions:
            x["recordId"] = record_id
            x["assertionId"] = assertion_id("CROSSREF", LABEL_CR, record_id, x["sourcePath"],
                                            x["namespace"])
        assertions += work_assertions
        works.append({"workId": wid, "recordId": record_id,
                      "normalizedTitle": folded(title[0]), "year": year, "venueId": venue_id,
                      "recordType": rtype, "authors": [{"mentionId": m} for m in mentions]})
    cross_check_j02(works, assertions)
    return works, assertions


def cross_check_j02(works, assertions):
    """This assembly against the committed 4G expected J02 lines (a check, not a value source)."""
    doc = strict_json(read(CR_EXPECTED).decode("utf-8"))
    if doc["run"]["snapshot"] != LABEL_CR or doc["run"]["policyVersion"] != CR_POLICY or \
            doc["counters"]["ScholarChainIngest"]["REJECTED"] != 0 or \
            doc["namedOutputs"]["conflicts"] or doc["namedOutputs"]["rejects"]:
        raise SystemExit("crossref-demo.expected.json run facts differ")
    theirs_w = {}
    for line in doc["namedOutputs"]["works"]:
        w = strict_json(line)
        if w["provenance"]["policyVersion"] != CR_POLICY:
            raise SystemExit("a J02 work line under another policy")
        theirs_w[w["workId"]] = (w["normalizedTitle"], w["year"], w["venueId"], w["recordType"],
                                 [m["mentionId"] for m in w["authors"]])
    mine_w = {w["workId"]: (w["normalizedTitle"], w["year"], w["venueId"], w["recordType"],
                            [m["mentionId"] for m in w["authors"]]) for w in works}
    theirs_a = set()
    for line in doc["namedOutputs"]["assertions"]:
        a = strict_json(line)
        theirs_a.add((a["assertionId"], a["subjectKind"], a["subjectId"], a["namespace"],
                      a["sourcePath"], a["rawValue"], a["normalizedValue"],
                      a["provenance"]["sources"][0]["recordId"],
                      a["provenance"]["policyVersion"]))
    mine_a = {(a["assertionId"], a["subjectKind"], a["subjectId"], a["namespace"],
               a["sourcePath"], a["rawValue"], a["normalizedValue"], a["recordId"], CR_POLICY)
              for a in assertions}
    if mine_w != theirs_w or mine_a != theirs_a or len(mine_a) != len(assertions):
        raise SystemExit("J02 cross-check against crossref-demo.expected.json failed")


# ---- J03 and J04 (expected_identifier_demo.py compute, with a CROSSREF source upstream) ---------


def observation(source_type, snapshot, record, origin, namespace, path, raw, subject, sia,
                origin_run, origin_policy):
    norm = normalize(namespace, raw)
    if norm is None or namespace not in INDEXABLE:
        raise AssertionError("an ineligible value reached observation()")
    oid = observation_id(source_type, snapshot, record, origin, path, namespace)
    return {"observationId": oid, "namespace": namespace, "normalizedValue": norm,
            "subjectKind": PRIMARY[namespace], "subjectId": subject, "originKind": origin,
            "sourceType": source_type, "snapshot": snapshot, "recordId": record,
            "sourcePath": path, "sourceAssertionId": sia, "originRunId": origin_run,
            "originPolicyVersion": origin_policy}


def identifier_run(dblp_works, dblp_snap, cr_assertions):
    counters = {}

    def add(name, n=1):
        counters[name] = counters.get(name, 0) + n

    observations = []
    mentions_seen = 0
    for w in dblp_works:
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
                add("NOT_NORMALIZED_DOI" if r is not None and r[2] else "DBLP_LINKS_NOT_DOI")
        keys = {normalize("doi", u) for u in w["sourceUrls"]} - {None}
        # 08 s2 M1, one way; a violation would be FAILED DBLP_DOI_INCONSISTENT.
        if not ((w["doi"] is None or keys == {w["doi"]}) and (len(keys) < 2 or w["doi"] is None)):
            raise Undetermined("DBLP_DOI_INCONSISTENT on " + w["workId"])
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
    for a in cr_assertions:
        ns = a["namespace"]
        if a["normalizedValue"] is None:
            add("NOT_NORMALIZED_" + counter_name(ns))
        elif ns not in INDEXABLE:
            add("NOT_INDEXED_" + counter_name(ns))
        else:
            if a["subjectKind"] != PRIMARY[ns] or normalize(ns, a["rawValue"]) != \
                    a["normalizedValue"]:
                raise Undetermined("a Crossref assertion the J03 contract would refuse")
            observations.append(observation("CROSSREF", LABEL_CR, a["recordId"],
                                            "SOURCE_ASSERTION", ns, a["sourcePath"], a["rawValue"],
                                            a["subjectId"], a["assertionId"], SOURCE_RUN,
                                            CR_POLICY))
    ids = [o["observationId"] for o in observations]
    if len(set(ids)) != len(ids):
        raise Undetermined("an observation ID collision")
    j03 = {"INPUT": len(dblp_works) + len(cr_assertions),
           "ACCEPTED": len(dblp_works) + len(cr_assertions), "REJECTED": 0,
           "MISSING_KEY": counters.get("MISSING_KEY", 0), "SCHEMA_FAILURE": 0,
           "INPUT_DBLP_WORKS": len(dblp_works), "INPUT_SOURCE_ASSERTIONS": len(cr_assertions),
           "DBLP_MENTIONS_SEEN": mentions_seen,
           "MENTIONS_WITHOUT_IDENTIFIER": counters.get("MENTIONS_WITHOUT_IDENTIFIER", 0),
           "DBLP_LINKS_INSPECTED": counters.get("DBLP_LINKS_INSPECTED", 0),
           "DBLP_LINKS_NOT_DOI": counters.get("DBLP_LINKS_NOT_DOI", 0),
           "REJECT_TOO_MANY_OBSERVATIONS": 0, "PUBLISHED_OBSERVATIONS": len(observations),
           "IDENTICAL_REPEAT": 0}
    for ns in INDEXABLE:
        j03["OBSERVATIONS_" + counter_name(ns)] = sum(1 for o in observations
                                                      if o["namespace"] == ns)
    for ns in NAMESPACES:
        j03["NOT_NORMALIZED_" + counter_name(ns)] = counters.get(
            "NOT_NORMALIZED_" + counter_name(ns), 0)
        if ns not in INDEXABLE:
            j03["NOT_INDEXED_" + counter_name(ns)] = counters.get(
                "NOT_INDEXED_" + counter_name(ns), 0)

    keys = {}
    for o in observations:
        keys.setdefault((o["namespace"], o["normalizedValue"]), []).append(o)
    groups, single, keys_ge2 = [], 0, 0
    for (ns, value), members in sorted(keys.items(), key=lambda kv: (b8(kv[0][0]), b8(kv[0][1]))):
        if len(members) >= 2:
            keys_ge2 += 1
        subjects = {m["subjectId"] for m in members}
        if len(subjects) < 2:
            single += 1
            continue
        if len(members) > MEMBER_LIMIT:
            raise Undetermined("an oversize group")
        ordered = sorted(members, key=lambda m: b8(m["observationId"]))
        digest = member_digest("scholarchain.exact-identifier-group-members",
                               [m["observationId"] for m in ordered])
        groups.append({"groupId": group_id(ns, value, len(ordered), digest), "namespace": ns,
                       "normalizedValue": value, "subjectKind": PRIMARY[ns],
                       "memberCount": len(ordered), "subjectCount": len(subjects),
                       "memberLimit": MEMBER_LIMIT, "oversize": False, "memberDigest": digest,
                       "crossSource": len({m["sourceType"] for m in ordered}) >= 2,
                       "members": ordered})

    conflicts = []

    def conflict(kind, ns, st, snap, members, record_id, subject_id, value):
        oids = utf8_sorted({m["observationId"] for m in members})
        if len(oids) > MEMBER_LIMIT:
            raise Undetermined("an oversize conflict")
        records = utf8_sorted({m["recordId"] for m in members})
        digest = member_digest("scholarchain.exact-identifier-conflict-members", oids)
        conflicts.append({
            "conflictId": conflict_id(kind, ns, st, snap, record_id, subject_id, value, len(oids),
                                      digest),
            "kind": kind, "namespace": ns, "subjectKind": PRIMARY[ns], "sourceType": st,
            "snapshot": snap, "recordId": record_id, "subjectId": subject_id,
            "normalizedValue": value, "observationCount": len(oids),
            "subjectCount": len({m["subjectId"] for m in members}), "recordCount": len(records),
            "valueCount": len({m["normalizedValue"] for m in members}),
            "memberLimit": MEMBER_LIMIT, "oversize": False, "memberDigest": digest,
            "observationIds": oids, "subjectIds": usort(m["subjectId"] for m in members),
            "normalizedValues": usort(m["normalizedValue"] for m in members)})

    def tkey(t):
        return tuple(b8(x) for x in t)

    s_scopes, duplicate = {}, 0
    for o in observations:
        s_scopes.setdefault((o["namespace"], o["sourceType"], o["snapshot"], o["recordId"],
                             o["subjectId"]), []).append(o)
    for (ns, st, snap, rec, subj), members in sorted(s_scopes.items(), key=lambda kv: tkey(kv[0])):
        values = {m["normalizedValue"] for m in members}
        duplicate += len(members) - len(values)
        if len(values) >= 2:
            conflict(KINDS[0], ns, st, snap, members, rec, subj, None)
    k_scopes = {}
    for o in observations:
        if o["namespace"] in ("doi", "openalex-work"):
            k_scopes.setdefault((o["namespace"], o["normalizedValue"], o["sourceType"],
                                 o["snapshot"]), []).append(o)
    for (ns, v, st, snap), members in sorted(k_scopes.items(), key=lambda kv: tkey(kv[0])):
        if len({m["recordId"] for m in members}) >= 2:
            conflict(KINDS[1], ns, st, snap, members, None, None, v)
    m_scopes = {}
    for o in observations:
        if o["namespace"] in ("orcid", "openalex-author"):
            m_scopes.setdefault((o["namespace"], o["normalizedValue"], o["sourceType"],
                                 o["snapshot"], o["recordId"]), []).append(o)
    for (ns, v, st, snap, rec), members in sorted(m_scopes.items(), key=lambda kv: tkey(kv[0])):
        if len({m["subjectId"] for m in members}) >= 2:
            conflict(KINDS[2], ns, st, snap, members, rec, None, v)
    conflicts.sort(key=lambda c: b8(c["conflictId"]))

    j04 = {"INPUT": len(observations), "ACCEPTED": len(observations), "DUPLICATE": duplicate,
           "CONFLICT": len(conflicts), "SCHEMA_FAILURE": 0, "EMITTED_PAIR": 0,
           "VALUE_KEYS": len(keys), "SINGLE_SUBJECT_KEYS": single, "GROUPS": len(groups),
           "GROUPS_CROSS_SOURCE": sum(1 for g in groups if g["crossSource"]),
           "OVERSIZE_EXACT_GROUP": 0, "OVERSIZE_EXACT_CONFLICT": 0,
           "SUBJECT_KEYS": len(s_scopes)}
    for k in KINDS:
        j04["CONFLICTS_" + k] = sum(1 for c in conflicts if c["kind"] == k)
    # Driver invariants (JOBS.md@cd53f45, J03 and J04).
    assert j03["INPUT"] == j03["ACCEPTED"] + j03["REJECTED"] == \
        j03["INPUT_DBLP_WORKS"] + j03["INPUT_SOURCE_ASSERTIONS"]
    assert sum(j03["OBSERVATIONS_" + counter_name(n)] for n in INDEXABLE) == \
        j03["PUBLISHED_OBSERVATIONS"] + j03["IDENTICAL_REPEAT"]
    assert j04["GROUPS"] + j04["SINGLE_SUBJECT_KEYS"] == j04["VALUE_KEYS"]
    assert j04["CONFLICT"] == sum(j04["CONFLICTS_" + k] for k in KINDS)
    line_counts = {J03 + "/observations": len(observations), J03 + "/rejects": 0,
                   J03 + "/stats": len(keys), J04 + "/groups": len(groups),
                   J04 + "/conflicts": len(conflicts), J04 + "/stats": keys_ge2 + len(conflicts)}
    observations.sort(key=lambda o: b8(o["observationId"]))
    groups.sort(key=lambda g: b8(g["groupId"]))
    return {"observations": observations, "groups": groups, "conflicts": conflicts,
            "counters": {J03: j03, J04: j04}, "lineCounts": line_counts}


# ---- H-7 rendering of J03/J04 records -----------------------------------------------------------


def value_fields(namespace, value, name="normalizedValue"):
    if namespace == "orcid":
        return {name + "Sha256": sha_hex(value)}
    return {name: value}


def public_observation(o):
    out = {"observationId": o["observationId"], "namespace": o["namespace"]}
    out.update(value_fields(o["namespace"], o["normalizedValue"]))
    out.update({k: o[k] for k in ("subjectKind", "subjectId", "originKind", "sourceType",
                                  "snapshot", "recordId", "sourcePath", "sourceAssertionId",
                                  "originRunId", "originPolicyVersion")})
    return out


def public_group(g):
    out = {"groupId": g["groupId"], "namespace": g["namespace"]}
    out.update(value_fields(g["namespace"], g["normalizedValue"]))
    out.update({k: g[k] for k in ("subjectKind", "memberCount", "subjectCount", "memberLimit",
                                  "oversize", "memberDigest", "crossSource")})
    out["members"] = [{"observationId": m["observationId"], "sourceType": m["sourceType"],
                       "snapshot": m["snapshot"], "recordId": m["recordId"],
                       "subjectId": m["subjectId"], "sourcePath": m["sourcePath"]}
                      for m in g["members"]]
    return out


def public_conflict(c):
    out = {k: c[k] for k in ("conflictId", "kind", "namespace", "subjectKind", "sourceType",
                             "snapshot", "recordId", "subjectId")}
    if c["namespace"] == "orcid":
        out["normalizedValueSha256"] = None if c["normalizedValue"] is None \
            else sha_hex(c["normalizedValue"])
        out["normalizedValuesSha256"] = [sha_hex(v) for v in c["normalizedValues"]]
    else:
        out["normalizedValue"] = c["normalizedValue"]
        out["normalizedValues"] = c["normalizedValues"]
    out.update({k: c[k] for k in ("observationCount", "subjectCount", "recordCount", "valueCount",
                                  "memberLimit", "oversize", "memberDigest", "observationIds",
                                  "subjectIds")})
    return out


# ---- the measurement (policy dblp-crossref-field-comparison-v1) ---------------------------------
#
# Input: a projection of the fields of policy 2.2 only, per identifier run:
#   dblpWorks    [{workId, normalizedTitle, year, venueId, recordType, authors: [{mentionId}]}]
#   observations [{namespace, normalizedValue, subjectKind, subjectId, sourceType}]
#   groups       [{groupId, namespace, normalizedValue, subjectKind, oversize,
#                  members: [{sourceType, subjectId}]}]
#   conflicts    [{conflictId, kind, namespace, sourceType, oversize, subjectIds,
#                  normalizedValue, normalizedValues}]
#   crossrefRun  the RunId (or placeholder) of the bound Crossref J02 run
# plus crossrefWorks (the J02 works, same fields as dblpWorks) and provenanceLines (the text of
# every cohort provenance line). A field missing from a works entry is absent, as is JSON null.

FIELDS = ["year", "title", "venue", "recordType", "authorCount", "orcidSet"]
F_TOTAL = ["year", "title", "recordType", "authorCount", "orcidSet"]
SCALAR_FIELDS = ["year", "title", "venue", "recordType", "authorCount"]
CLASSES = ["NEW", "REPEATED", "CONFLICTING", "DBLP_ONLY", "BOTH_ABSENT", "NOT_COMPARABLE"]
TITLE_SPLIT = ["REPEATED_EXACT", "REPEATED_AFTER_FOLD"]
PARTS = ["J5_EXCLUDED", "NOT_QUERIED", "QUERIED_NO_CROSSREF_GROUP", "J1"]
BUCKETS = ["CONFLICTING", "NEW", "REPEATED", "NONE"]
DATASET_SOURCES = ("DBLP", "CROSSREF")
J1_LABEL = "by construction; not a match rate or linkage yield"

DBLP_TYPES = ["article", "inproceedings", "incollection", "book", "proceedings", "phdthesis"]
CR_TYPES = ["journal-article", "proceedings-article", "book-chapter", "book", "reference-book"]
RECORD_TYPE_TABLE = {
    "article": ["REPEATED", "NOT_COMPARABLE", "NOT_COMPARABLE", "CONFLICTING", "CONFLICTING"],
    "inproceedings": ["NOT_COMPARABLE", "REPEATED", "NOT_COMPARABLE", "CONFLICTING",
                      "CONFLICTING"],
    "incollection": ["NOT_COMPARABLE", "NOT_COMPARABLE", "REPEATED", "CONFLICTING",
                     "CONFLICTING"],
    "book": ["CONFLICTING", "CONFLICTING", "NOT_COMPARABLE", "REPEATED", "REPEATED"],
    "proceedings": ["CONFLICTING", "CONFLICTING", "NOT_COMPARABLE", "NOT_COMPARABLE",
                    "NOT_COMPARABLE"],
    "phdthesis": ["CONFLICTING", "CONFLICTING", "NOT_COMPARABLE", "NOT_COMPARABLE",
                  "NOT_COMPARABLE"],
}


def base_class(c):
    return "REPEATED" if c in TITLE_SPLIT else c


def presence_class(d_present, c_present):
    if d_present and c_present:
        return None
    if c_present:
        return "NEW"
    if d_present:
        return "DBLP_ONLY"
    return "BOTH_ABSENT"


def int_or_absent(v, what):
    if v is None:
        return None
    if isinstance(v, bool) or not isinstance(v, int):
        raise Undetermined(what + " is not an integer")
    return v


def str_or_absent(v, what):
    if v is None:
        return None
    if not isinstance(v, str):
        raise Undetermined(what + " is not a string")
    return v


def author_count(rec):
    authors = rec.get("authors")
    if not isinstance(authors, list):
        raise Undetermined("authors is not a list")
    return len(authors) if authors else None      # a length of 0 is absent (H-6)


def classify_year(d, c):
    p = presence_class(d is not None, c is not None)
    return p if p else ("REPEATED" if d == c else "CONFLICTING")


def classify_title(d, c):
    if d is None or c is None:
        raise AssertionError("R-7 must refuse first")
    if d == c:
        return "REPEATED_EXACT"
    if title_key(d) == title_key(c):
        return "REPEATED_AFTER_FOLD"
    return "CONFLICTING"


def classify_venue(d, c):
    p = presence_class(d is not None, c is not None)
    return p if p else "NOT_COMPARABLE"


def classify_record_type(d, c):
    p = presence_class(d is not None, c is not None)
    if p:
        return p
    if d in RECORD_TYPE_TABLE and c in CR_TYPES:
        return RECORD_TYPE_TABLE[d][CR_TYPES.index(c)]
    return "NOT_COMPARABLE"


def classify_author_count(d, c):
    p = presence_class(d is not None, c is not None)
    return p if p else ("REPEATED" if d == c else "CONFLICTING")


def classify_orcid_set(d_set, c_set):
    classes = set()
    for v in d_set | c_set:
        classes.add("REPEATED" if v in d_set and v in c_set else
                    ("NEW" if v in c_set else "DBLP_ONLY"))
    if not classes:
        classes.add("BOTH_ABSENT")
    return [c for c in CLASSES if c in classes]


def bucket(classes, fields):
    seen = set()
    for f in fields:
        v = classes[f]
        for c in (v if isinstance(v, list) else [v]):
            seen.add(base_class(c))
    for b in ("CONFLICTING", "NEW", "REPEATED"):
        if b in seen:
            return b
    return "NONE"


def ids_entry(ids):
    ids = usort(ids)
    return {"count": len(ids), "workIds": ids}


def provenance_values(lines):
    """(P values, R-4 holds)."""
    values, bad = [], False
    for line in lines:
        try:
            obj = strict_json(line)
        except ValueError:
            bad = True
            continue
        if not isinstance(obj, dict) or "doi" not in obj or not isinstance(obj["doi"], str):
            bad = True
            continue
        if normalize("doi", obj["doi"]) != obj["doi"]:
            bad = True
            continue
        values.append(obj["doi"])
    return values, bad


def owners(works, mention):
    return [w["workId"] for w in works
            if any(a.get("mentionId") == mention for a in (w.get("authors") or []))]


def refusal_rules_before_partition(scn):
    rules = set()
    runs = scn["runs"]
    if {w["workId"] for w in runs["IR-S2"]["dblpWorks"]} & \
            {w["workId"] for w in runs["IR-S1"]["dblpWorks"]}:
        rules.add("R-1")
    if runs["IR-S2"]["crossrefRun"] != runs["IR-S1"]["crossrefRun"]:
        rules.add("R-2")
    for r in RUNS:
        for rec in runs[r]["groups"] + runs[r]["conflicts"]:
            if not isinstance(rec["oversize"], bool):
                raise Undetermined("oversize is not a boolean")
            if rec["oversize"]:
                rules.add("R-3")
    if provenance_values(scn["provenanceLines"])[1]:
        rules.add("R-4")
    for r in RUNS:
        run = runs[r]
        for o in run["observations"]:
            if o["namespace"] in ("doi", "orcid"):
                if o["sourceType"] not in DATASET_SOURCES:
                    rules.add("R-8")
                if o["namespace"] == "doi" and o["subjectKind"] != "WORK":
                    rules.add("R-8")
        for g in run["groups"]:
            if g["namespace"] in ("doi", "orcid"):
                if any(m["sourceType"] not in DATASET_SOURCES for m in g["members"]):
                    rules.add("R-8")
                if g["namespace"] == "doi" and g["subjectKind"] != "WORK":
                    rules.add("R-8")
        for c in run["conflicts"]:
            if c["namespace"] in ("doi", "orcid") and c["sourceType"] not in DATASET_SOURCES:
                rules.add("R-8")
        for o in run["observations"]:
            if o["namespace"] != "orcid":
                continue
            if o["subjectKind"] != "MENTION":
                rules.add("R-5")
                continue
            if o["sourceType"] == "DBLP":
                n = len(owners(run["dblpWorks"], o["subjectId"]))
            elif o["sourceType"] == "CROSSREF":
                n = len(owners(scn["crossrefWorks"], o["subjectId"]))
            else:
                continue                                    # R-8 already holds
            if n != 1:
                rules.add("R-5")
    return rules


def measure(scn):
    runs = scn["runs"]
    early = refusal_rules_before_partition(scn)
    if early:
        return {"refused": True, "refusalRules": sorted(early)}

    # 4.1 B, its run, DK(w)
    run_of = {}
    for r in RUNS:
        for o in runs[r]["observations"]:
            if o["namespace"] == "doi" and o["subjectKind"] == "WORK" and o["sourceType"] == "DBLP":
                if run_of.get(o["subjectId"], r) != r:
                    raise Undetermined("a B work is observed in both runs but R-1 does not hold")
                run_of[o["subjectId"]] = r
    B = usort(run_of)
    DK = {w: usort(o["normalizedValue"] for o in runs[run_of[w]]["observations"]
                   if o["namespace"] == "doi" and o["subjectKind"] == "WORK"
                   and o["sourceType"] == "DBLP" and o["subjectId"] == w) for w in B}

    # 4.2 J5
    doi_groups = {}
    for r in RUNS:
        doi_groups[r] = []
        for g in runs[r]["groups"]:
            if g["namespace"] == "doi":
                ds = usort(m["subjectId"] for m in g["members"] if m["sourceType"] == "DBLP")
                cs = usort(m["subjectId"] for m in g["members"] if m["sourceType"] == "CROSSREF")
                doi_groups[r].append((g, ds, cs))
    bearing = {r: {g["normalizedValue"] for g, _, cs in doi_groups[r] if cs} for r in RUNS}
    j5 = {}

    def name(value, cond):
        j5.setdefault(value, set()).add(cond)

    for r in RUNS:
        for g, ds, cs in doi_groups[r]:
            if len(ds) >= 2:
                name(g["normalizedValue"], "a")
            if len(cs) >= 2:
                name(g["normalizedValue"], "b")
    for w in B:
        if len(DK[w]) >= 2 and any(v in bearing[run_of[w]] for v in DK[w]):
            for v in DK[w]:
                name(v, "c")
    with_dblp = {r: {} for r in RUNS}
    for r in RUNS:
        for g, ds, cs in doi_groups[r]:
            if ds:
                for c in cs:
                    with_dblp[r].setdefault(c, []).append(g["normalizedValue"])
    for c in with_dblp["IR-S2"]:
        if c in with_dblp["IR-S1"]:
            for v in with_dblp["IR-S2"][c] + with_dblp["IR-S1"][c]:
                name(v, "d")
    b_set = set(B)
    j5_conflicts = []
    for r in RUNS:
        for k in runs[r]["conflicts"]:
            if k["namespace"] != "doi":
                continue
            listed = (k["sourceType"] == "DBLP" and any(s in b_set for s in k["subjectIds"])) or \
                (k["sourceType"] == "CROSSREF" and len(k["subjectIds"]) > 0)
            if listed:
                j5_conflicts.append((r, k))
                for v in ([k["normalizedValue"]] if k["normalizedValue"] is not None else []) + \
                        list(k["normalizedValues"]):
                    name(v, "e")
    X = {w for w in B if set(DK[w]) & set(j5)} | \
        {s for _, k in j5_conflicts for s in k["subjectIds"] if s in b_set}

    # 4.3 Q
    P = set(provenance_values(scn["provenanceLines"])[0])
    Q = {w for w in B if set(DK[w]) & P}

    # 4.5 J1 shape, 4.4 partition
    shape = {}
    for w in B:
        if w in X:
            continue
        gs = [(g, ds, cs) for g, ds, cs in doi_groups[run_of[w]] if w in ds]
        if len(gs) == 1 and len(gs[0][1]) == 1 and len(gs[0][2]) == 1:
            shape[w] = (gs[0][0], gs[0][2][0])
    part = {}
    for w in B:
        if w in X:
            part[w] = "J5_EXCLUDED"
        elif w not in Q:
            part[w] = "NOT_QUERIED"
        elif w not in shape:
            part[w] = "QUERIED_NO_CROSSREF_GROUP"
        else:
            part[w] = "J1"
    J1 = [w for w in B if part[w] == "J1"]

    # R-6 and R-7, over the J1 works
    late = set()
    lines = {}
    for w in J1:
        mine = [x for x in runs[run_of[w]]["dblpWorks"] if x["workId"] == w]
        theirs = [x for x in scn["crossrefWorks"] if x["workId"] == shape[w][1]]
        if len(mine) != 1 or len(theirs) != 1:
            late.add("R-6")
            continue
        lines[w] = (mine[0], theirs[0])
        if mine[0].get("normalizedTitle") is None or theirs[0].get("normalizedTitle") is None:
            late.add("R-7")
    if late:
        return {"refused": True, "refusalRules": sorted(late)}

    # 5.6 mention-to-work mapping (R-5 has made every mapping unique)
    def orcid_values(r, source, works, owner):
        return {o["normalizedValue"] for o in runs[r]["observations"]
                if o["namespace"] == "orcid" and o["sourceType"] == source
                and owners(works, o["subjectId"]) == [owner]}

    rows = []
    for w in J1:
        r = run_of[w]
        g, c = shape[w]
        dw, cw = lines[w]
        d_orcid = orcid_values(r, "DBLP", runs[r]["dblpWorks"], w)
        c_orcid = orcid_values(r, "CROSSREF", scn["crossrefWorks"], c)
        dy, cy = int_or_absent(dw.get("year"), "year"), int_or_absent(cw.get("year"), "year")
        dt = str_or_absent(dw.get("normalizedTitle"), "title")
        ct = str_or_absent(cw.get("normalizedTitle"), "title")
        dv = str_or_absent(dw.get("venueId"), "venueId")
        cv = str_or_absent(cw.get("venueId"), "venueId")
        dr = str_or_absent(dw.get("recordType"), "recordType")
        cr = str_or_absent(cw.get("recordType"), "recordType")
        da, ca = author_count(dw), author_count(cw)
        classes = {"year": classify_year(dy, cy), "title": classify_title(dt, ct),
                   "venue": classify_venue(dv, cv), "recordType": classify_record_type(dr, cr),
                   "authorCount": classify_author_count(da, ca),
                   "orcidSet": classify_orcid_set(d_orcid, c_orcid)}
        rows.append({
            "workId": w, "run": r, "crossrefWorkId": c, "doi": g["normalizedValue"],
            "evidence": {"policy": POLICY_LABEL, "identifierRun": r, "identifierRunId": ID_RUN,
                         "groupId": g["groupId"], "dblpWorkId": w, "crossrefWorkId": c},
            "classes": classes,
            "profile": {"F_total": bucket(classes, F_TOTAL),
                        "withVenuePresence": bucket(classes, F_TOTAL + ["venue"])},
            "values": {
                "year": {"dblp": dy, "crossref": cy},
                "titleKeySha256": {"dblp": sha_hex(title_key(dt)), "crossref": sha_hex(title_key(ct))},
                "venuePresent": {"dblp": dv is not None, "crossref": cv is not None},
                "recordType": {"dblp": dr, "crossref": cr},
                "authorCount": {"dblp": len(dw["authors"]), "crossref": len(cw["authors"])},
                "orcidSha256": {"dblp": usort(sha_hex(v) for v in d_orcid),
                                "crossref": usort(sha_hex(v) for v in c_orcid)}}})

    # 7.1 to 7.4
    def with_class(f, wanted):
        out = []
        for row in rows:
            v = row["classes"][f]
            got = [base_class(x) for x in (v if isinstance(v, list) else [v])]
            if wanted in got:
                out.append(row["workId"])
        return out

    counts = {}
    for f in FIELDS:
        counts[f] = {c: len(with_class(f, c)) for c in CLASSES}
        if f == "title":
            for s in TITLE_SPLIT:
                counts[f][s] = sum(1 for row in rows if row["classes"]["title"] == s)
    j2 = {f: ids_entry(with_class(f, "NEW")) for f in FIELDS}
    j3 = {f: ids_entry(with_class(f, "REPEATED")) for f in FIELDS}
    j4 = {f: ids_entry(with_class(f, "CONFLICTING")) for f in FIELDS}

    def totals(fields):
        return {"fields": fields,
                "J2": ids_entry(w for f in fields for w in j2[f]["workIds"]),
                "J3": ids_entry(w for f in fields for w in j3[f]["workIds"]),
                "J4": ids_entry(w for f in fields for w in j4[f]["workIds"])}

    def profile(key):
        return {b: ids_entry(row["workId"] for row in rows if row["profile"][key] == b)
                for b in BUCKETS}

    orcid_groups, orcid_conflicts = [], []
    for r in RUNS:
        for g in runs[r]["groups"]:
            if g["namespace"] == "orcid" and \
                    any(m["sourceType"] == "DBLP" for m in g["members"]) and \
                    any(m["sourceType"] == "CROSSREF" for m in g["members"]):
                orcid_groups.append({"run": r, "groupId": g["groupId"]})
        for k in runs[r]["conflicts"]:
            if k["namespace"] == "orcid":
                orcid_conflicts.append({"run": r, "conflictId": k["conflictId"],
                                        "kind": k["kind"]})

    def partition(works):
        return {p: ids_entry(w for w in works if part[w] == p) for p in PARTS}

    res = {
        "refused": False, "refusalRules": [],
        "B": {"count": len(B), "workIds": B,
              "perRun": {r: ids_entry(w for w in B if run_of[w] == r) for r in RUNS}},
        "doiKeys": [{"workId": w, "run": run_of[w], "dois": DK[w]} for w in B],
        "P": {"lines": len(scn["provenanceLines"]), "distinctValues": len(P)},
        "Q": ids_entry(Q),
        "J5": {"dois": [{"doi": v, "conditions": sorted(j5[v])} for v in usort(j5)],
               "doiCount": len(j5),
               "conflicts": [{"run": r, "conflictId": k["conflictId"], "kind": k["kind"],
                              "sourceType": k["sourceType"]} for r, k in j5_conflicts],
               "excluded": ids_entry(X)},
        "partition": {"order": PARTS, "union": partition(B),
                      "perRun": {r: partition([w for w in B if run_of[w] == r]) for r in RUNS}},
        "J1ofQ": {"j1": len(J1), "q": len(Q), "label": J1_LABEL},
        "denominatorJ1": len(J1),
        "fieldClassCounts": counts,
        "J2": j2, "J3": j3, "J4": j4,
        "J3TitleSplit": {s: ids_entry(row["workId"] for row in rows
                                      if row["classes"]["title"] == s) for s in TITLE_SPLIT},
        "totals": {"F_total": totals(F_TOTAL),
                   "withVenuePresence": totals(F_TOTAL + ["venue"])},
        "profiles": {"F_total": profile("F_total"),
                     "withVenuePresence": profile("withVenuePresence")},
        "orcidGroupReport": orcid_groups,
        "orcidConflicts": orcid_conflicts,
        "works": rows,
    }
    check_invariants(res, B, Q, J1)
    return res


def check_invariants(res, B, Q, J1):
    """Policy 7.5; a failed invariant is a defect of this tool."""
    parts = res["partition"]["union"]
    assert sum(parts[p]["count"] for p in PARTS) == len(B)
    assert set(J1) <= set(Q) <= set(B)
    n = len(J1)
    for f in SCALAR_FIELDS:
        assert sum(res["fieldClassCounts"][f][c] for c in CLASSES) == n, f
    t = res["fieldClassCounts"]["title"]
    assert t["REPEATED_EXACT"] + t["REPEATED_AFTER_FOLD"] == t["REPEATED"]
    v = res["fieldClassCounts"]["venue"]
    assert v["REPEATED"] == 0 and v["CONFLICTING"] == 0
    o = res["fieldClassCounts"]["orcidSet"]
    assert o["CONFLICTING"] == 0 and o["NOT_COMPARABLE"] == 0
    for key in ("F_total", "withVenuePresence"):
        assert sum(res["profiles"][key][b]["count"] for b in BUCKETS) == n


# ---- the real runs ----------------------------------------------------------------------------------


def projection(run_label, dblp_works, ir):
    return {
        "dblpWorks": [{"workId": w["workId"], "normalizedTitle": w["normalizedTitle"],
                       "year": w["year"], "venueId": w["venueId"], "recordType": w["recordType"],
                       "authors": [{"mentionId": a["mentionId"]} for a in w["authors"]]}
                      for w in dblp_works],
        "observations": [{k: o[k] for k in ("namespace", "normalizedValue", "subjectKind",
                                            "subjectId", "sourceType")}
                         for o in ir["observations"]],
        "groups": [{"groupId": g["groupId"], "namespace": g["namespace"],
                    "normalizedValue": g["normalizedValue"], "subjectKind": g["subjectKind"],
                    "oversize": g["oversize"],
                    "members": [{"sourceType": m["sourceType"], "subjectId": m["subjectId"]}
                                for m in g["members"]]} for g in ir["groups"]],
        "conflicts": [{k: c[k] for k in ("conflictId", "kind", "namespace", "sourceType",
                                         "oversize", "subjectIds", "normalizedValue",
                                         "normalizedValues")} for c in ir["conflicts"]],
        "crossrefRun": SOURCE_RUN,
    }


EXPECTED_INTERPRETATIONS = [
    ("I-01", "IR-S1 exists: the work order computes two identifier runs, so H-2 (raw J01 runs "
             "accepted as identifier-run upstreams through 06 A-1) is taken as approved. If H-2 is "
             "not approved, 06 A-2 makes IR-S1 absent and this file does not apply."),
    ("I-02", "J03 treats a CROSSREF assertion exactly as 4D treats an OPENALEX one (work order: "
             "the J03 and J04 rules are unchanged apart from the source-paired policy check): "
             "originKind SOURCE_ASSERTION, sourceAssertionId the J02 sia1, originRunId the "
             "Crossref run (<SOURCE_RUN>), originPolicyVersion crossref-slice-v1, sourceType "
             "CROSSREF, snapshot crossref-doi-cohort-2026-11-04, recordId the J02 recordId, path "
             "the J02 sourcePath. INPUT_SOURCE_ASSERTIONS counts the J02 assertion lines."),
    ("I-03", "Both identifier runs read the same 30 J02 assertions, so every CROSSREF observation, "
             "with the same eio1, appears in both runs; eio1 holds no RunId."),
    ("I-04", "DBLP observations carry originPolicyVersion dblp-slice-v2 in both runs: the S1 J01 "
             "label is the one dblp-types-raw.expected.json states, and the S2 J01 run is a "
             "current (4F) J01 run, as in expected_identifier_demo.py DBLP_POLICY."),
    ("I-05", "Evidence classes: S2 J01 REAL_RESERIALIZED (expected_identifier_demo.py), S1 J01 "
             "REAL_RAW_EXTRACT (06 A-1, A-2), Crossref J02 REAL_API_SAMPLE (crossref-demo); the "
             "derived identifier class is REAL_SAMPLE_DERIVED for both runs, because no upstream "
             "is SYNTHETIC (JOBS.md@cd53f45 'Evidence class'), as 07 H-3 requests for IR-S1."),
    ("I-06", "Upstreams are listed by source (DBLP, CROSSREF), not by role: the role name of a "
             "CROSSREF upstream is not fixed by the allowed inputs, and nothing here depends on "
             "it."),
    ("I-07", "The J03 counter catalog, the stats and line-count rules and every J04 rule are "
             "those of expected_identifier_demo.py (4D), applied with the CROSSREF source; "
             "MISSING_KEY and MENTIONS_WITHOUT_IDENTIFIER measure DBLP only (10 N3)."),
    ("I-08", "RunIds: <ID_RUN>, <DBLP_RUN> and <SOURCE_RUN> each stand for the RunId of the run "
             "being described (07 F1); <ID_RUN> under IR-S2 and under IR-S1 name two different "
             "runs, and <DBLP_RUN> likewise. Every ID here (eio1, eig1, exc1, mnt1, sia1) is "
             "independent of every RunId."),
    ("I-09", "J03 and J04 records are given as field projections, not wire text: rawValue is "
             "omitted, and ORCID values appear only as normalizedValueSha256 (H-7). A comparison "
             "projects the implementation's records the same way."),
    ("I-10", "The measurement input is read from these predicted J01, J02, J03 and J04 values, "
             "restricted to the fields of policy 2.2; it equals what the gates would deliver."),
]

EXPECTED_OPEN_QUESTIONS = [
    ("OQ-H2-1", "06 A-3 and 07 F2 admit 'the 04 record without its section 4 table', but the H2 "
                "work order forbids 04 entirely. This tool follows the later, narrower work "
                "order and read no part of 04."),
    ("OQ-H2-2", "If H-2 is not approved, 06 A-2 says the expected file covers IR-S2 only. No "
                "IR-S2-only measurement variant is generated; R-1 and J5 (d) are defined over "
                "two runs and their one-run reading is not stated by the policy."),
    ("OQ-H2-3", "The role name of the CROSSREF upstream in identifier-run-completion-v1 (for "
                "example SOURCE_NORMALIZE) is not determined by the allowed inputs; it is not "
                "predicted."),
]


def expected_document(inputs, dblp2, dblp1, cr_works, cr_assertions, prov_lines):
    irs = {"IR-S2": identifier_run(dblp2, LABEL_S2, cr_assertions),
           "IR-S1": identifier_run(dblp1, LABEL_S1, cr_assertions)}
    dblp = {"IR-S2": dblp2, "IR-S1": dblp1}
    scn = {"runs": {r: projection(r, dblp[r], irs[r]) for r in RUNS},
           "crossrefWorks": [{"workId": w["workId"], "normalizedTitle": w["normalizedTitle"],
                              "year": w["year"], "venueId": w["venueId"],
                              "recordType": w["recordType"], "authors": w["authors"]}
                             for w in cr_works],
           "provenanceLines": prov_lines}
    m = measure(scn)
    runs_doc = {}
    for r in RUNS:
        ir = irs[r]
        runs_doc[r] = {
            "snapshot": LABEL_IR[r],
            "runIdPlaceholder": ID_RUN,
            "upstreams": [
                {"source": "DBLP", "job": "DblpExtractJob", "snapshot": DBLP_LABEL[r],
                 "runIdPlaceholder": DBLP_RUN, "policyVersion": DBLP_POLICY,
                 "evidenceClass": DBLP_CLASS[r], "worksLines": len(dblp[r])},
                {"source": "CROSSREF", "job": CR_PRODUCER, "snapshot": LABEL_CR,
                 "runIdPlaceholder": SOURCE_RUN, "policyVersion": CR_POLICY,
                 "evidenceClass": CR_CLASS, "assertionsLines": len(cr_assertions)}],
            "evidenceClass": "REAL_SAMPLE_DERIVED",
            "lineCounts": ir["lineCounts"],
            "counters": ir["counters"],
            "J03": {"observations": [public_observation(o) for o in ir["observations"]]},
            "J04": {"groups": [public_group(g) for g in ir["groups"]],
                    "conflicts": [public_conflict(c) for c in ir["conflicts"]]},
        }
    return {
        "generator": GENERATOR,
        "command": COMMAND,
        "workOrder": WORK_ORDER,
        "policy": {"label": POLICY_LABEL, "path": POLICY_PATH, "sha256": POLICY_SHA},
        "allowedInputs": inputs,
        "conventions": {
            "valueHash": "lowercase hexadecimal SHA-256 (64 characters, no prefix) of the UTF-8 "
                         "bytes of the value: titleKey(normalizedTitle) for a title "
                         "(titleKeySha256), the J03 normalizedValue for an ORCID iD "
                         "(normalizedValueSha256, orcidSha256)",
            "digests": "memberDigest keeps its own wire form, sha256:<64 lowercase hex>",
            "runIds": "each run's own RunId is replaced by <ID_RUN>, <DBLP_RUN> or <SOURCE_RUN> "
                      "(07 F1); no ID listed here is a function of a RunId",
            "ordering": "observations and groups by ID, conflicts by conflictId, workId lists "
                        "by unsigned UTF-8 bytes",
            "content": "identifiers, classes, counts and the non-text scalars year, recordType and "
                       "author counts only (H-7, policy section 9); no title, name or Crossref text",
        },
        "labels": {"S2 J01": LABEL_S2, "S1 J01": LABEL_S1, "Crossref J02": LABEL_CR,
                   "IR-S2": LABEL_IR["IR-S2"], "IR-S1": LABEL_IR["IR-S1"]},
        "placeholders": {"identifierRun": ID_RUN, "dblpRun": DBLP_RUN, "sourceRun": SOURCE_RUN},
        "notLinkageYield": "the cohort DOIs were drawn from these DBLP works, so every DOI-joined "
                           "pair holds by construction; nothing here is a match rate, a linkage "
                           "yield, coverage, precision or identity",
        "identifierRuns": runs_doc,
        "measurement": dict([("policyLabel", POLICY_LABEL), ("policySha256", POLICY_SHA),
                             ("identifierRunIds", {r: ID_RUN for r in RUNS}),
                             ("bindsOneCrossrefRun", SOURCE_RUN)] + list(m.items())),
        "interpretations": [{"id": i, "reading": t} for i, t in EXPECTED_INTERPRETATIONS],
        "openQuestions": [{"id": i, "question": t} for i, t in EXPECTED_OPEN_QUESTIONS],
    }


# ---- synthetic vectors ------------------------------------------------------------------------------


def orcid_with_check(digits15):
    total = 0
    for d in digits15:
        total = (total + int(d)) * 2
    result = (12 - total % 11) % 11
    s = digits15 + ("X" if result == 10 else str(result))
    out = "-".join([s[0:4], s[4:8], s[8:12], s[12:16]])
    assert orcid_valid(out)
    return out


O1 = "0000-0002-1825-0097"
O2 = orcid_with_check("000000000000001")
O3 = orcid_with_check("000000000000002")
O4 = orcid_with_check("000000000000003")
SYN_VENUE_D = "scv1:00000000000000000000000000000d01"
SYN_VENUE_C = "scv1:00000000000000000000000000000c01"


def dw(key, dois=(), title="synthetic title", year=2001, venue=None, rtype="inproceedings",
       orcids=((),)):
    """A synthetic DBLP work: one mention per entry of orcids, each with its ORCID list."""
    return {"workId": "dblp:" + key, "dois": list(dois), "normalizedTitle": title, "year": year,
            "venueId": venue, "recordType": rtype,
            "mentions": [("mnt-dblp:%s-%d" % (key, i), list(o)) for i, o in enumerate(orcids)]}


def cw(doi, title="synthetic title", year=2001, venue=SYN_VENUE_C, rtype="proceedings-article",
       orcids=((),)):
    wid = "crossref:" + doi
    return {"workId": wid, "dois": [doi], "normalizedTitle": title, "year": year,
            "venueId": venue, "recordType": rtype,
            "mentions": [("mnt-%s-%d" % (wid, i), list(o)) for i, o in enumerate(orcids)]}


def derive_run(run, dblp_spec, cr_spec):
    """Observations, groups and conflicts as J03 and J04 would derive them (opaque IDs)."""
    snaps = {"DBLP": "syn-dblp-" + run.lower(), "CROSSREF": "syn-crossref"}
    obs = []
    for source, works in (("DBLP", dblp_spec), ("CROSSREF", cr_spec)):
        for w in works:
            rec = w["workId"].split(":", 1)[1]
            for d in w["dois"]:
                obs.append({"namespace": "doi", "normalizedValue": d, "subjectKind": "WORK",
                            "subjectId": w["workId"], "sourceType": source,
                            "snapshot": snaps[source], "recordId": rec})
            for mid, orcids in w["mentions"]:
                for o in orcids:
                    obs.append({"namespace": "orcid", "normalizedValue": o,
                                "subjectKind": "MENTION", "subjectId": mid, "sourceType": source,
                                "snapshot": snaps[source], "recordId": rec})
    groups, conflicts = [], []
    by_key = {}
    for o in obs:
        by_key.setdefault((o["namespace"], o["normalizedValue"]), []).append(o)
    for (ns, v), members in sorted(by_key.items(), key=lambda kv: (b8(kv[0][0]), b8(kv[0][1]))):
        if len({m["subjectId"] for m in members}) >= 2:
            pairs = sorted({(m["sourceType"], m["subjectId"]) for m in members},
                           key=lambda p: (b8(p[0]), b8(p[1])))
            groups.append({"groupId": "g|%s|%s|%s" % (run, ns, v), "namespace": ns,
                           "normalizedValue": v, "subjectKind": PRIMARY[ns], "oversize": False,
                           "members": [{"sourceType": s, "subjectId": i} for s, i in pairs]})
    scopes = {}
    for o in obs:
        scopes.setdefault(("S", o["namespace"], o["sourceType"], o["recordId"], o["subjectId"]),
                          []).append(o)
        if o["namespace"] == "doi":
            scopes.setdefault(("K", o["namespace"], o["sourceType"], o["normalizedValue"]),
                              []).append(o)
        else:
            scopes.setdefault(("M", o["namespace"], o["sourceType"], o["normalizedValue"],
                               o["recordId"]), []).append(o)
    for scope, members in sorted(scopes.items(), key=lambda kv: tuple(b8(x) for x in kv[0])):
        values = usort(m["normalizedValue"] for m in members)
        subjects = usort(m["subjectId"] for m in members)
        records = {m["recordId"] for m in members}
        kind = value = None
        if scope[0] == "S" and len(values) >= 2:
            kind = KINDS[0]
        elif scope[0] == "K" and len(records) >= 2:
            kind, value = KINDS[1], values[0]
        elif scope[0] == "M" and len(subjects) >= 2:
            kind, value = KINDS[2], values[0]
        if kind:
            conflicts.append({"conflictId": "c|%s|%s" % (run, "|".join(scope)), "kind": kind,
                              "namespace": scope[1], "sourceType": scope[2], "oversize": False,
                              "subjectIds": subjects, "normalizedValue": value,
                              "normalizedValues": values})
    public_obs = [{k: o[k] for k in ("namespace", "normalizedValue", "subjectKind", "subjectId",
                                     "sourceType")} for o in obs]
    return public_obs, groups, conflicts


def works_projection(spec):
    out = []
    for w in spec:
        rec = {"workId": w["workId"]}
        for k in ("normalizedTitle", "year", "venueId", "recordType"):
            if w[k] != "<missing>":
                rec[k] = w[k]
        rec["authors"] = [{"mentionId": m} for m, _ in w["mentions"]]
        out.append(rec)
    return out


def scenario(s2=(), s1=(), cr=(), prov=()):
    runs = {}
    for r, spec in (("IR-S2", s2), ("IR-S1", s1)):
        o, g, c = derive_run(r, spec, cr)
        runs[r] = {"dblpWorks": works_projection(spec), "observations": o, "groups": g,
                   "conflicts": c, "crossrefRun": "<SOURCE_RUN>"}
    lines = [json.dumps({"doi": p}) for p in prov]
    return {"runs": runs, "crossrefWorks": works_projection(cr), "provenanceLines": lines}


def find_group(scn, run, ns, value):
    gs = [g for g in scn["runs"][run]["groups"] if g["namespace"] == ns
          and g["normalizedValue"] == value]
    assert len(gs) == 1
    return gs[0]


def drop_conflicts(run):
    def f(scn):
        scn["runs"][run]["conflicts"] = []
    return f


def chain(*fs):
    def f(scn):
        for g in fs:
            g(scn)
    return f


# The J1 base used by the refusal vectors: wR in IR-S2, its partner cR, an ORCID shared by both.
def refusal_base():
    return dict(s2=[dw("syn/wR", ["10.5555/r"], orcids=[[O1]])],
                s1=[dw("syn/wS", [])],
                cr=[cw("10.5555/r", orcids=[[O1]])],
                prov=["10.5555/r"])


def add_obs(run, obs):
    def f(scn):
        scn["runs"][run]["observations"].append(obs)
    return f


SCENARIOS = []


def scen(name, covers, consistent, note, build, mutate=None, hand=None):
    SCENARIOS.append({"name": name, "covers": covers, "j04Consistent": consistent, "note": note,
                      "build": build, "mutate": mutate, "hand": hand or {}})


W = "dblp:syn/"
CRW = "crossref:10.5555/"

scen("S01-worked-example", ["policy 11", "title REPEATED_AFTER_FOLD", "venue NEW",
                            "authorCount zero is absent", "profiles"], True,
     "The policy section 11 example, with its values.",
     dict(s2=[dw("syn/wA", ["10.5555/example.1"], title="graphs in practice.", year=2001,
                 venue=None, rtype="incollection", orcids=[[O1], [], []])],
          s1=[dw("syn/wZ", [])],
          cr=[cw("10.5555/example.1", title="graphs in practice", year=2001, venue=SYN_VENUE_C,
                 rtype="book-chapter", orcids=[])],
          prov=["10.5555/example.1"]),
     hand={"J1ofQ": {"j1": 1, "q": 1, "label": J1_LABEL},
           "works[0].classes": {"year": "REPEATED", "title": "REPEATED_AFTER_FOLD",
                                "venue": "NEW", "recordType": "REPEATED",
                                "authorCount": "DBLP_ONLY", "orcidSet": ["DBLP_ONLY"]},
           "works[0].profile": {"F_total": "REPEATED", "withVenuePresence": "NEW"}})

scen("S02-partition-four-parts", ["B partition per run and in union", "FC-7"], True,
     "IR-S2: wX1 and wX2 share 10.5555/p.dup (J5 by a and e); wN is in a single Crossref-bearing "
     "group but its DOI is not in P (FC-7). IR-S1: wQ is queried with no Crossref group; wJ is J1; "
     "wNone has no DOI and is not in B.",
     dict(s2=[dw("syn/wX1", ["10.5555/p.dup"]), dw("syn/wX2", ["10.5555/p.dup"]),
              dw("syn/wN", ["10.5555/p.notqueried"])],
          s1=[dw("syn/wQ", ["10.5555/p.nogroup"]), dw("syn/wJ", ["10.5555/p.j1"]),
              dw("syn/wNone", [])],
          cr=[cw("10.5555/p.notqueried"), cw("10.5555/p.j1")],
          prov=["10.5555/p.dup", "10.5555/p.nogroup", "10.5555/p.j1"]),
     hand={"B.count": 5,
           "partition.union.J5_EXCLUDED.workIds": [W + "wX1", W + "wX2"],
           "partition.union.NOT_QUERIED.workIds": [W + "wN"],
           "partition.union.QUERIED_NO_CROSSREF_GROUP.workIds": [W + "wQ"],
           "partition.union.J1.workIds": [W + "wJ"],
           "partition.perRun.IR-S2.J1.count": 0,
           "partition.perRun.IR-S1.J5_EXCLUDED.count": 0,
           "Q.workIds": [W + "wJ", W + "wQ", W + "wX1", W + "wX2"],
           "J1ofQ": {"j1": 1, "q": 4, "label": J1_LABEL}})

scen("S03-J5-a-consistent", ["J5 (a)", "J5 (e) KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT"], True,
     "Two DBLP works of one snapshot carry one DOI, which a Crossref work also carries: J04 gives "
     "a group with two DBLP subjects and a K conflict, so (a) and (e) both hold.",
     dict(s2=[dw("syn/wA1", ["10.5555/a"]), dw("syn/wA2", ["10.5555/a"])],
          cr=[cw("10.5555/a")], prov=["10.5555/a"]),
     hand={"J5.dois": [{"doi": "10.5555/a", "conditions": ["a", "e"]}],
           "J5.excluded.workIds": [W + "wA1", W + "wA2"], "J1ofQ.j1": 0})

scen("S04-J5-a-only", ["J5 (a) alone"], False,
     "S03 with the IR-S2 conflicts removed, so (a) is the only condition.",
     dict(s2=[dw("syn/wA1", ["10.5555/a"]), dw("syn/wA2", ["10.5555/a"])],
          cr=[cw("10.5555/a")], prov=["10.5555/a"]),
     mutate=drop_conflicts("IR-S2"),
     hand={"J5.dois": [{"doi": "10.5555/a", "conditions": ["a"]}], "J5.conflicts": [],
           "J5.excluded.workIds": [W + "wA1", W + "wA2"]})


def add_crossref_member(scn):
    find_group(scn, "IR-S2", "doi", "10.5555/b")["members"].append(
        {"sourceType": "CROSSREF", "subjectId": "crossref:10.5555/b-alias"})


scen("S05-J5-b", ["J5 (b)"], False,
     "A doi group with two CROSSREF subjects (one added to the projection; J02 cannot produce it, "
     "because a Crossref workId is its DOI).",
     dict(s2=[dw("syn/wB", ["10.5555/b"])], cr=[cw("10.5555/b")], prov=["10.5555/b"]),
     mutate=add_crossref_member,
     hand={"J5.dois": [{"doi": "10.5555/b", "conditions": ["b"]}],
           "J5.excluded.workIds": [W + "wB"],
           "partition.union.J5_EXCLUDED.workIds": [W + "wB"]})

scen("S06-J5-c-consistent", ["J5 (c)", "J5 (e) MULTIPLE_VALUES_ON_SUBJECT", "FC-3 (c)"], True,
     "A DBLP work with two DOIs, one of them Crossref-bearing: (c) names both values (FC-3), and "
     "the MULTIPLE_VALUES_ON_SUBJECT conflict on the work gives (e) on both.",
     dict(s2=[dw("syn/wC", ["10.5555/c.1", "10.5555/c.2"])], cr=[cw("10.5555/c.1")],
          prov=["10.5555/c.1", "10.5555/c.2"]),
     hand={"J5.dois": [{"doi": "10.5555/c.1", "conditions": ["c", "e"]},
                       {"doi": "10.5555/c.2", "conditions": ["c", "e"]}],
           "J5.excluded.workIds": [W + "wC"]})

scen("S07-J5-c-only", ["J5 (c) alone"], False, "S06 with the IR-S2 conflicts removed.",
     dict(s2=[dw("syn/wC", ["10.5555/c.1", "10.5555/c.2"])], cr=[cw("10.5555/c.1")],
          prov=["10.5555/c.1", "10.5555/c.2"]),
     mutate=drop_conflicts("IR-S2"),
     hand={"J5.dois": [{"doi": "10.5555/c.1", "conditions": ["c"]},
                       {"doi": "10.5555/c.2", "conditions": ["c"]}],
           "J5.excluded.workIds": [W + "wC"]})

scen("S08-J5-d-cross-run", ["J5 (d)", "cross-run"], True,
     "Two DBLP works with different keys, one per run, share a DOI with one Crossref work, which "
     "is therefore grouped with DBLP works in both identifier runs.",
     dict(s2=[dw("syn/wD2", ["10.5555/d"])], s1=[dw("syn/wD1", ["10.5555/d"])],
          cr=[cw("10.5555/d")], prov=["10.5555/d"]),
     hand={"J5.dois": [{"doi": "10.5555/d", "conditions": ["d"]}],
           "J5.excluded.workIds": [W + "wD1", W + "wD2"],
           "partition.perRun.IR-S2.J5_EXCLUDED.workIds": [W + "wD2"],
           "partition.perRun.IR-S1.J5_EXCLUDED.workIds": [W + "wD1"], "J1ofQ.j1": 0})

scen("S09-J5-e-dblp-only", ["J5 (e) alone", "FC-3 (e)"], True,
     "A DBLP work with two DOIs, neither Crossref-bearing: (c) does not hold, the "
     "MULTIPLE_VALUES_ON_SUBJECT conflict gives (e) on both values.",
     dict(s1=[dw("syn/wE", ["10.5555/e.1", "10.5555/e.2"])], prov=["10.5555/e.1"]),
     hand={"J5.dois": [{"doi": "10.5555/e.1", "conditions": ["e"]},
                       {"doi": "10.5555/e.2", "conditions": ["e"]}],
           "J5.excluded.workIds": [W + "wE"],
           "J5.conflicts[0].kind": "MULTIPLE_VALUES_ON_SUBJECT"})


def add_crossref_conflict(scn):
    scn["runs"]["IR-S2"]["conflicts"].append(
        {"conflictId": "c|IR-S2|synthetic-crossref", "kind": KINDS[1], "namespace": "doi",
         "sourceType": "CROSSREF", "oversize": False, "subjectIds": [CRW + "f"],
         "normalizedValue": "10.5555/f", "normalizedValues": ["10.5555/f"]})


scen("S10-J5-e-crossref", ["J5 (e) on a CROSSREF work"], False,
     "A doi conflict whose sourceType is CROSSREF (added to the projection) lists a Crossref work.",
     dict(s2=[dw("syn/wF", ["10.5555/f"])], cr=[cw("10.5555/f")], prov=["10.5555/f"]),
     mutate=add_crossref_conflict,
     hand={"J5.dois": [{"doi": "10.5555/f", "conditions": ["e"]}],
           "J5.conflicts": [{"run": "IR-S2", "conflictId": "c|IR-S2|synthetic-crossref",
                             "kind": KINDS[1], "sourceType": "CROSSREF"}],
           "J5.excluded.workIds": [W + "wF"]})

scen("S11-FC-3-cross-run-exclusion", ["FC-3: a J5 DOI of one run excludes a work of the other"],
     True,
     "IR-S2 has two works sharing 10.5555/g (a, e) and no Crossref work; IR-S1's wG3 carries the "
     "same queried DOI and would be QUERIED_NO_CROSSREF_GROUP, but J5 DOIs are not run-scoped.",
     dict(s2=[dw("syn/wG1", ["10.5555/g"]), dw("syn/wG2", ["10.5555/g"])],
          s1=[dw("syn/wG3", ["10.5555/g"])], prov=["10.5555/g"]),
     hand={"partition.perRun.IR-S1.J5_EXCLUDED.workIds": [W + "wG3"],
           "partition.union.QUERIED_NO_CROSSREF_GROUP.count": 0,
           "J5.excluded.workIds": [W + "wG1", W + "wG2", W + "wG3"]})

scen("S12-FC-4-multi-doi-in-Q", ["FC-4"], False,
     "A two-DOI work with only one DOI in P and no Crossref work; conflicts removed so it is not "
     "J5-excluded: it is in Q through one key and lands in QUERIED_NO_CROSSREF_GROUP.",
     dict(s2=[dw("syn/wH", ["10.5555/h.1", "10.5555/h.2"])], prov=["10.5555/h.1"]),
     mutate=drop_conflicts("IR-S2"),
     hand={"Q.workIds": [W + "wH"],
           "partition.union.QUERIED_NO_CROSSREF_GROUP.workIds": [W + "wH"]})

scen("S13-orcid-conflict-does-not-exclude",
     ["ORCID-namespace conflicts never exclude", "orcidSet multi-class", "ORCID group report",
      "FC-10"], True,
     "One DBLP record carries O1 on two mentions (KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD); its "
     "partner carries O1 and O2. The work stays J1, D = {O1}, C = {O1, O2}.",
     dict(s2=[dw("syn/wI", ["10.5555/i"], orcids=[[O1], [O1]])],
          cr=[cw("10.5555/i", orcids=[[O1], [O2]])], prov=["10.5555/i"]),
     hand={"J1ofQ.j1": 1, "works[0].classes.orcidSet": ["NEW", "REPEATED"],
           "orcidGroupReport": [{"run": "IR-S2", "groupId": "g|IR-S2|orcid|" + O1}],
           "orcidConflicts[0].kind": KINDS[2], "J5.doiCount": 0})

scen("S14-unions-and-profiles", ["J2 J3 J4 unions without double counting",
                                 "venue variant of the totals", "both profiles",
                                 "every class of year and authorCount in one run"], True,
     "Three J1 works. u.1: year NEW, title EXACT, recordType REPEATED, authorCount NEW (DBLP 0 "
     "authors), orcidSet BOTH_ABSENT, venue NEW. u.2: year, title CONFLICTING (case is not "
     "folded), recordType NOT_COMPARABLE, authorCount REPEATED, orcidSet {NEW, REPEATED}, venue "
     "NOT_COMPARABLE. u.3 (IR-S1): year REPEATED, title AFTER_FOLD, recordType DBLP_ONLY, "
     "authorCount DBLP_ONLY, orcidSet {DBLP_ONLY}, venue NEW.",
     dict(s2=[dw("syn/u1", ["10.5555/u.1"], title="alpha", year=None, venue=None,
                 rtype="article", orcids=[]),
              dw("syn/u2", ["10.5555/u.2"], title="beta", year=2001, venue=SYN_VENUE_D,
                 rtype="inproceedings", orcids=[[O1], []])],
          s1=[dw("syn/u3", ["10.5555/u.3"], title="gamma.", year=2003, venue=None, rtype="book",
                 orcids=[[O2]])],
          cr=[cw("10.5555/u.1", title="alpha", year=2001, venue=SYN_VENUE_C,
                 rtype="journal-article", orcids=[[], []]),
              cw("10.5555/u.2", title="Beta", year=2002, venue=SYN_VENUE_C, rtype="book-chapter",
                 orcids=[[O1], [O3]]),
              cw("10.5555/u.3", title="gamma", year=2003, venue=SYN_VENUE_C, rtype=None,
                 orcids=[])],
          prov=["10.5555/u.1", "10.5555/u.2", "10.5555/u.3"]),
     hand={"J2.year.workIds": [W + "u1"], "J2.authorCount.workIds": [W + "u1"],
           "J2.orcidSet.workIds": [W + "u2"], "J2.venue.workIds": [W + "u1", W + "u3"],
           "totals.F_total.J2": {"count": 2, "workIds": [W + "u1", W + "u2"]},
           "totals.withVenuePresence.J2": {"count": 3, "workIds": [W + "u1", W + "u2", W + "u3"]},
           "totals.F_total.J3": {"count": 3, "workIds": [W + "u1", W + "u2", W + "u3"]},
           "totals.F_total.J4": {"count": 1, "workIds": [W + "u2"]},
           "profiles.F_total.CONFLICTING.workIds": [W + "u2"],
           "profiles.F_total.NEW.workIds": [W + "u1"],
           "profiles.F_total.REPEATED.workIds": [W + "u3"],
           "profiles.F_total.NONE.count": 0,
           "profiles.withVenuePresence.NEW.workIds": [W + "u1", W + "u3"],
           "profiles.withVenuePresence.REPEATED.count": 0,
           "fieldClassCounts.title": {"NEW": 0, "REPEATED": 2, "CONFLICTING": 1, "DBLP_ONLY": 0,
                                      "BOTH_ABSENT": 0, "NOT_COMPARABLE": 0,
                                      "REPEATED_EXACT": 1, "REPEATED_AFTER_FOLD": 1}})


def refusal(name, covers, consistent, note, mutate, rules, base=None):
    scen(name, covers, consistent, note, base or refusal_base(), mutate=mutate,
         hand={"refused": True, "refusalRules": rules})


def same_work_both_runs(scn):
    scn["runs"]["IR-S1"]["dblpWorks"].append(dict(scn["runs"]["IR-S2"]["dblpWorks"][0]))


def other_crossref_run(scn):
    scn["runs"]["IR-S1"]["crossrefRun"] = "<OTHER_SOURCE_RUN>"


def oversize_group(scn):
    g = find_group(scn, "IR-S2", "doi", "10.5555/r")
    g["oversize"], g["members"] = True, []


def prov_line(text):
    def f(scn):
        scn["provenanceLines"].append(text)
    return f


refusal("S20-R-1", ["R-1"], True, "One DBLP workId is a J01 works line of both runs' upstreams.",
        same_work_both_runs, ["R-1"])
refusal("S21-R-2", ["R-2"], True, "The two identifier runs bind different Crossref runs.",
        other_crossref_run, ["R-2"])
refusal("S22-R-3", ["R-3", "FC-2"], False, "The J1 work's doi group is oversize.",
        oversize_group, ["R-3"])
refusal("S23-R-4-not-object", ["R-4"], True, "A provenance line that is a JSON array.",
        prov_line("[\"10.5555/r\"]"), ["R-4"])
refusal("S24-R-4-no-doi", ["R-4"], True, "A provenance line with no doi member.",
        prov_line("{\"outcome\":\"NO_MATCH\"}"), ["R-4"])
refusal("S25-R-4-doi-not-string", ["R-4"], True, "A provenance doi that is null.",
        prov_line("{\"doi\":null}"), ["R-4"])
refusal("S26-R-4-not-normalized-case", ["R-4", "07 F4"], True,
        "A provenance doi with an upper-case letter: normalize gives another string.",
        prov_line("{\"doi\":\"10.5555/R\"}"), ["R-4"])
refusal("S27-R-4-not-normalized-wrapper", ["R-4", "07 F4"], True,
        "A provenance doi with a resolver wrapper: it is never silently normalized.",
        prov_line("{\"doi\":\"https://doi.org/10.5555/r\"}"), ["R-4"])
refusal("S28-R-4-not-a-doi", ["R-4"], True,
        "A provenance doi with no DOI shape: normalize is undefined.",
        prov_line("{\"doi\":\"not-a-doi\"}"), ["R-4"])
scen("S29-R-4-control-FC-5", ["FC-5", "R-4 control"], True,
     "Extra members, a NO_MATCH outcome and a repeated doi are accepted; P counts the value once.",
     refusal_base(),
     mutate=chain(prov_line("{\"doi\":\"10.5555/r\",\"outcome\":\"NO_MATCH\",\"x\":1}"),
                  prov_line("{\"outcome\":\"RECORD_KEPT\",\"doi\":\"10.5555/never-in-b\"}")),
     hand={"refused": False, "P": {"lines": 3, "distinctValues": 2}, "J1ofQ.j1": 1})
refusal("S30-R-5-no-work", ["R-5", "FC-6"], False,
        "A DBLP orcid observation on a mention found in no J01 work of its run.",
        add_obs("IR-S1", {"namespace": "orcid", "normalizedValue": O3, "subjectKind": "MENTION",
                          "subjectId": "mnt-orphan", "sourceType": "DBLP"}), ["R-5"])


def two_works_one_mention(scn):
    works = scn["runs"]["IR-S1"]["dblpWorks"]
    works.append({"workId": W + "wT", "normalizedTitle": "t", "year": 2001, "venueId": None,
                  "recordType": "article", "authors": [{"mentionId": "mnt-shared"}]})
    works[0]["authors"].append({"mentionId": "mnt-shared"})
    scn["runs"]["IR-S1"]["observations"].append(
        {"namespace": "orcid", "normalizedValue": O4, "subjectKind": "MENTION",
         "subjectId": "mnt-shared", "sourceType": "DBLP"})


refusal("S31-R-5-two-works", ["R-5"], False, "A mention ID found in two J01 works of its run.",
        two_works_one_mention, ["R-5"])
refusal("S32-R-5-not-mention", ["R-5"], False, "An orcid observation whose subjectKind is WORK.",
        add_obs("IR-S2", {"namespace": "orcid", "normalizedValue": O3, "subjectKind": "WORK",
                          "subjectId": W + "wR", "sourceType": "DBLP"}), ["R-5"])
refusal("S33-R-5-crossref-no-work", ["R-5"], False,
        "A CROSSREF orcid observation on a mention found in no J02 work.",
        add_obs("IR-S2", {"namespace": "orcid", "normalizedValue": O3, "subjectKind": "MENTION",
                          "subjectId": "mnt-crossref-orphan", "sourceType": "CROSSREF"}), ["R-5"])


def drop_dblp_line(scn):
    scn["runs"]["IR-S2"]["dblpWorks"] = [w for w in scn["runs"]["IR-S2"]["dblpWorks"]
                                         if w["workId"] != W + "wR"]


def dup_dblp_line(scn):
    works = scn["runs"]["IR-S2"]["dblpWorks"]
    works.append(dict(works[0]))


def drop_crossref_line(scn):
    scn["crossrefWorks"] = [w for w in scn["crossrefWorks"] if w["workId"] != CRW + "r"]


def r6_base():
    # As the refusal base, with no ORCID, so that removing a works line cannot also trip R-5.
    return dict(s2=[dw("syn/wR", ["10.5555/r"])], s1=[dw("syn/wS", [])], cr=[cw("10.5555/r")],
                prov=["10.5555/r"])


refusal("S34-R-6-no-dblp-line", ["R-6"], False, "The J1 work has no J01 works line.",
        drop_dblp_line, ["R-6"], base=r6_base())
refusal("S35-R-6-two-dblp-lines", ["R-6"], False, "The J1 work has two J01 works lines.",
        dup_dblp_line, ["R-6"], base=r6_base())
refusal("S36-R-6-no-crossref-line", ["R-6"], False, "The J1 partner has no J02 works line.",
        drop_crossref_line, ["R-6"], base=r6_base())
scen("S37-R-6-control-not-J1", ["R-6 applies to J1 works only"], False,
     "A NOT_QUERIED work with no J01 works line does not refuse.",
     dict(s2=[dw("syn/wR", ["10.5555/r"])], s1=[dw("syn/wS", [])], cr=[cw("10.5555/r")],
          prov=[]),
     mutate=drop_dblp_line,
     hand={"refused": False, "partition.union.NOT_QUERIED.workIds": [W + "wR"],
           "J1ofQ": {"j1": 0, "q": 0, "label": J1_LABEL}})


def null_crossref_title(scn):
    scn["crossrefWorks"][0]["normalizedTitle"] = None


def missing_dblp_title(scn):
    del scn["runs"]["IR-S2"]["dblpWorks"][0]["normalizedTitle"]


refusal("S38-R-7-crossref-null", ["R-7", "FC-11"], False,
        "The J1 partner's normalizedTitle is null.", null_crossref_title, ["R-7"])
refusal("S39-R-7-dblp-missing", ["R-7", "FC-11"], False,
        "The J1 work's normalizedTitle member is missing.", missing_dblp_title, ["R-7"])
scen("S40-R-7-control-not-J1", ["R-7 applies to J1 works only"], False,
     "A NOT_QUERIED work with a null title does not refuse.",
     dict(s2=[dw("syn/wR", ["10.5555/r"], title=None)], s1=[dw("syn/wS", [])],
          cr=[cw("10.5555/r")], prov=[]),
     hand={"refused": False, "partition.union.NOT_QUERIED.workIds": [W + "wR"]})
refusal("S41-R-8-observation-source", ["R-8"], False,
        "A doi observation whose source type is OPENALEX.",
        add_obs("IR-S2", {"namespace": "doi", "normalizedValue": "10.5555/r",
                          "subjectKind": "WORK", "subjectId": "openalex:W1",
                          "sourceType": "OPENALEX"}), ["R-8"])
refusal("S42-R-8-doi-subject-kind", ["R-8"], False,
        "A DBLP doi observation whose subjectKind is MENTION.",
        add_obs("IR-S2", {"namespace": "doi", "normalizedValue": "10.5555/r2",
                          "subjectKind": "MENTION", "subjectId": "mnt-dblp:syn/wR-0",
                          "sourceType": "DBLP"}), ["R-8"])


def openalex_member(scn):
    find_group(scn, "IR-S2", "orcid", O1)["members"].append(
        {"sourceType": "OPENALEX", "subjectId": "mnt-openalex"})


def openalex_conflict(scn):
    scn["runs"]["IR-S1"]["conflicts"].append(
        {"conflictId": "c|IR-S1|openalex", "kind": KINDS[1], "namespace": "doi",
         "sourceType": "OPENALEX", "oversize": False, "subjectIds": ["openalex:W1", "openalex:W2"],
         "normalizedValue": "10.5555/x", "normalizedValues": ["10.5555/x"]})


def mention_doi_group(scn):
    find_group(scn, "IR-S2", "doi", "10.5555/r")["subjectKind"] = "MENTION"


refusal("S43-R-8-group-member-source", ["R-8"], False,
        "An orcid group member whose source type is OPENALEX.", openalex_member, ["R-8"])
refusal("S44-R-8-conflict-source", ["R-8"], False, "A doi conflict whose sourceType is OPENALEX.",
        openalex_conflict, ["R-8"])
refusal("S45-R-8-group-subject-kind", ["R-8"], False, "A doi group whose subjectKind is MENTION.",
        mention_doi_group, ["R-8"])


def get_path(doc, path):
    cur = doc
    for part in re.findall(r"[^.\[\]]+|\[\d+\]", path):
        if part.startswith("["):
            cur = cur[int(part[1:-1])]
        else:
            cur = cur[part]
    return cur


def build_scenario(s):
    scn = scenario(**s["build"])
    if s["mutate"]:
        s["mutate"](scn)
    return scn


def scenario_vectors():
    out = []
    for s in SCENARIOS:
        scn = build_scenario(s)
        res = measure(scn)
        for path, want in s["hand"].items():
            got = get_path(res, path)
            if got != want:
                raise SystemExit("self cross-check failed: %s %s: got %r, hand-stated %r"
                                 % (s["name"], path, got, want))
        out.append({"name": s["name"], "covers": s["covers"], "j04Consistent": s["j04Consistent"],
                    "note": s["note"], "input": scn, "handStated": s["hand"], "expected": res})
    return out


def field_vectors():
    out = []

    def v(name, field_name, dblp, crossref, expected):
        fn = {"year": classify_year, "title": classify_title, "venue": classify_venue,
              "recordType": classify_record_type, "authorCount": classify_author_count}
        if field_name == "authorCount":
            got = classify_author_count(dblp if dblp else None, crossref if crossref else None)
        else:
            got = fn[field_name](dblp, crossref)
        if got != expected:
            raise SystemExit("self cross-check failed: %s: got %s, hand-stated %s"
                             % (name, got, expected))
        out.append({"name": name, "field": field_name, "dblp": dblp, "crossref": crossref,
                    "expected": expected})

    v("year-new", "year", None, 2001, "NEW")
    v("year-repeated", "year", 2001, 2001, "REPEATED")
    v("year-conflicting", "year", 2001, 2002, "CONFLICTING")
    v("year-dblp-only", "year", 2001, None, "DBLP_ONLY")
    v("year-both-absent", "year", None, None, "BOTH_ABSENT")
    v("title-exact", "title", "graphs in practice.", "graphs in practice.", "REPEATED_EXACT")
    v("title-fold-final-stop", "title", "graphs in practice.", "graphs in practice",
      "REPEATED_AFTER_FOLD")
    v("title-fold-final-stop-crossref-side", "title", "graphs in practice",
      "graphs in practice.", "REPEATED_AFTER_FOLD")
    v("title-fold-stop-then-space", "title", "graphs in practice .", "graphs in practice",
      "REPEATED_AFTER_FOLD")
    v("title-fold-stop-then-ideographic-space", "title", "graphs　.", "graphs",
      "REPEATED_AFTER_FOLD")
    v("title-fold-trailing-nbsp-only", "title", "graphs ", "graphs", "REPEATED_AFTER_FOLD")
    v("title-fold-trailing-nel-only", "title", "graphs\u0085", "graphs", "REPEATED_AFTER_FOLD")
    v("title-space-after-stop-keeps-stop", "title", "graphs. ", "graphs", "CONFLICTING")
    v("title-only-one-stop-removed", "title", "graphs..", "graphs", "CONFLICTING")
    v("title-one-stop-removed-per-side", "title", "graphs..", "graphs.", "CONFLICTING")
    v("title-stop-on-both-sides-is-exact", "title", "graphs.", "graphs.", "REPEATED_EXACT")
    v("title-other-punctuation", "title", "graphs in practice.", "graphs in practice!",
      "CONFLICTING")
    v("title-fullwidth-stop-not-removed", "title", "graphs．", "graphs", "CONFLICTING")
    v("title-zero-width-space-not-in-W", "title", "graphs​", "graphs", "CONFLICTING")
    v("title-no-case-fold", "title", "graphs", "Graphs", "CONFLICTING")
    v("title-internal-whitespace-kept", "title", "graphs  in practice", "graphs in practice",
      "CONFLICTING")
    v("title-leading-whitespace-kept", "title", " graphs", "graphs", "CONFLICTING")
    v("venue-new", "venue", None, SYN_VENUE_C, "NEW")
    v("venue-dblp-only", "venue", SYN_VENUE_D, None, "DBLP_ONLY")
    v("venue-both-absent", "venue", None, None, "BOTH_ABSENT")
    v("venue-both-present-different", "venue", SYN_VENUE_D, SYN_VENUE_C, "NOT_COMPARABLE")
    v("venue-both-present-equal", "venue", SYN_VENUE_C, SYN_VENUE_C, "NOT_COMPARABLE")
    v("recordType-new", "recordType", None, "book", "NEW")
    v("recordType-dblp-only", "recordType", "book", None, "DBLP_ONLY")
    v("recordType-both-absent", "recordType", None, None, "BOTH_ABSENT")
    v("recordType-unlisted-dblp", "recordType", "mastersthesis", "book", "NOT_COMPARABLE")
    v("recordType-unlisted-crossref", "recordType", "article", "posted-content",
      "NOT_COMPARABLE")
    v("recordType-case-not-folded", "recordType", "Article", "journal-article", "NOT_COMPARABLE")
    v("recordType-dblp-label-on-crossref-side", "recordType", "book", "article",
      "NOT_COMPARABLE")
    v("authorCount-new-zero-dblp", "authorCount", 0, 2, "NEW")
    v("authorCount-repeated", "authorCount", 3, 3, "REPEATED")
    v("authorCount-conflicting", "authorCount", 3, 2, "CONFLICTING")
    v("authorCount-dblp-only-zero-crossref", "authorCount", 3, 0, "DBLP_ONLY")
    v("authorCount-both-zero", "authorCount", 0, 0, "BOTH_ABSENT")
    return out


def record_type_vectors():
    out = []
    for d in DBLP_TYPES:
        for i, c in enumerate(CR_TYPES):
            out.append({"dblp": d, "crossref": c, "expected": RECORD_TYPE_TABLE[d][i]})
    for row in out:
        assert classify_record_type(row["dblp"], row["crossref"]) == row["expected"]
    # Hand-stated counts of the table of policy 5.5, read row by row from the policy text:
    # R 1+1+1+2+0+0 = 5, C 2+2+2+2+2+2 = 12, NC 2+2+2+1+3+3 = 13.
    tally = {k: sum(1 for r in out if r["expected"] == k) for k in
             ("REPEATED", "CONFLICTING", "NOT_COMPARABLE")}
    if tally != {"REPEATED": 5, "CONFLICTING": 12, "NOT_COMPARABLE": 13}:
        raise SystemExit("self cross-check failed: recordType table tally %r" % tally)
    return out


def title_key_vectors():
    cases = [("graphs in practice.", "graphs in practice"), ("graphs in practice", None),
             ("graphs..", "graphs."), ("graphs .", "graphs"), ("graphs. ", "graphs."),
             ("graphs　 .", "graphs"), ("graphs. ", "graphs."),
             (" .", ""), (".", ""), ("", ""), ("graphs．", None),
             ("graphs​.", "graphs​"), ("graphs᠎", None)]
    out = []
    for text, want in cases:
        want = text if want is None else want
        got = title_key(text)
        if got != want:
            raise SystemExit("self cross-check failed: titleKey(%r) = %r, hand-stated %r"
                             % (text, got, want))
        out.append({"input": text, "inputCodePoints": ["U+%04X" % ord(c) for c in text],
                    "titleKey": want, "titleKeyCodePoints": ["U+%04X" % ord(c) for c in want],
                    "titleKeySha256": sha_hex(want)})
    return out


def orcid_set_vectors():
    cases = [("both-empty", [], [], ["BOTH_ABSENT"]), ("dblp-only", [O1], [], ["DBLP_ONLY"]),
             ("new", [], [O1], ["NEW"]), ("repeated", [O1], [O1], ["REPEATED"]),
             ("multi-class", [O1, O2], [O2, O3], ["NEW", "REPEATED", "DBLP_ONLY"]),
             ("per-author-conflict-shows-as-new-plus-dblp-only", [O1], [O2],
              ["NEW", "DBLP_ONLY"]),
             ("repeats-collapse", [O1, O1], [O1], ["REPEATED"])]
    out = []
    for name, d, c, want in cases:
        got = classify_orcid_set(set(d), set(c))
        if got != want:
            raise SystemExit("self cross-check failed: orcidSet %s: %r" % (name, got))
        out.append({"name": name, "dblp": d, "crossref": c, "expected": want})
    return out


def profile_vectors():
    cases = [
        ("policy-11-example", {"year": "REPEATED", "title": "REPEATED_AFTER_FOLD", "venue": "NEW",
                               "recordType": "REPEATED", "authorCount": "DBLP_ONLY",
                               "orcidSet": ["DBLP_ONLY"]}, "REPEATED", "NEW"),
        ("conflicting-wins-over-new", {"year": "NEW", "title": "CONFLICTING", "venue": "NEW",
                                       "recordType": "REPEATED", "authorCount": "NEW",
                                       "orcidSet": ["NEW"]}, "CONFLICTING", "CONFLICTING"),
        ("orcid-set-new-wins-over-repeated",
         {"year": "REPEATED", "title": "REPEATED_EXACT", "venue": "NOT_COMPARABLE",
          "recordType": "REPEATED", "authorCount": "REPEATED",
          "orcidSet": ["NEW", "REPEATED", "DBLP_ONLY"]}, "NEW", "NEW"),
        ("none-bucket", {"year": "DBLP_ONLY", "title": "NOT_COMPARABLE", "venue": "BOTH_ABSENT",
                         "recordType": "NOT_COMPARABLE", "authorCount": "BOTH_ABSENT",
                         "orcidSet": ["BOTH_ABSENT"]}, "NONE", "NONE"),
        ("none-bucket-venue-new", {"year": "DBLP_ONLY", "title": "NOT_COMPARABLE",
                                   "venue": "NEW", "recordType": "NOT_COMPARABLE",
                                   "authorCount": "BOTH_ABSENT", "orcidSet": ["DBLP_ONLY"]},
         "NONE", "NEW"),
        ("venue-not-comparable-changes-nothing",
         {"year": "REPEATED", "title": "REPEATED_EXACT", "venue": "NOT_COMPARABLE",
          "recordType": "NOT_COMPARABLE", "authorCount": "REPEATED", "orcidSet": ["BOTH_ABSENT"]},
         "REPEATED", "REPEATED"),
    ]
    out = []
    for name, classes, f_total, with_venue in cases:
        got = (bucket(classes, F_TOTAL), bucket(classes, F_TOTAL + ["venue"]))
        if got != (f_total, with_venue):
            raise SystemExit("self cross-check failed: profile %s: %r" % (name, got))
        out.append({"name": name, "classes": classes,
                    "expected": {"F_total": f_total, "withVenuePresence": with_venue}})
    return out


VECTOR_INTERPRETATIONS = [
    ("V-01", "Scenario inputs are projections of the fields of policy 2.2, not wire records. "
             "Every ID in them (works, mentions, groups, conflicts, venues, the Crossref run) is "
             "an opaque synthetic label; no formula applies. A missing works member and a JSON "
             "null are both absent."),
    ("V-02", "j04Consistent is true when J04 itself could produce the groups and conflicts from "
             "the observations (each scenario derives them by the 4D G, K, M and S rules); false "
             "when the vector edits the projection to isolate one rule. The policy applies to "
             "both kinds alike."),
    ("V-03", "Refusals are reported as the set of rules that hold. Rules R-1 to R-5 and R-8 are "
             "decided over the whole input before the partition; R-6 and R-7 need the J1 works, "
             "so they are decided after it, still before any figure. Each refusal vector makes "
             "exactly one rule hold, so no order between rules is assumed."),
    ("V-04", "J5 (e): a doi conflict lists a DBLP work in B when its sourceType is DBLP and one "
             "of its subjectIds is in B, and lists a CROSSREF work when its sourceType is "
             "CROSSREF and its subjectIds is not empty (a doi conflict's subjects are WORK "
             "subjects of its own source type, 4D 08 s1)."),
    ("V-05", "Because title is in F_total and is always REPEATED_* or CONFLICTING for a J1 work "
             "(R-7 refuses otherwise), the NONE bucket of either profile is structurally empty on "
             "any input that does not refuse; the work-level profile vectors still define it."),
    ("V-06", "A provenance line that cannot be parsed as JSON counts toward R-4 ('not a JSON "
             "object'). A line with a duplicate key or a non-JSON constant is outside the rule "
             "and is Undetermined in this tool; no vector uses one."),
    ("V-07", "The value hash of the expected section of each scenario follows the expected "
             "file's convention: titleKeySha256 and orcidSha256 are lowercase hex SHA-256 of the "
             "UTF-8 bytes of the titleKey or the normalized ORCID iD."),
]


def vectors_document():
    syn = [O1, O2, O3, O4]
    return {
        "generator": GENERATOR,
        "command": COMMAND,
        "workOrder": WORK_ORDER,
        "synthetic": True,
        "policy": {"label": POLICY_LABEL, "path": POLICY_PATH, "sha256": POLICY_SHA},
        "conventions": {
            "valueHash": "lowercase hexadecimal SHA-256 of the UTF-8 bytes (64 characters, no "
                         "prefix)",
            "strings": "JSON with every non-ASCII code point escaped; titleKey vectors also list "
                       "code points",
            "dois": "synthetic, under 10.5555/ only",
            "orcids": "0000-0002-1825-0097 (the documented example iD) and synthetic "
                      "checksum-valid iDs in 0000-0000-0000-00xx, outside every issued block",
        },
        "syntheticOrcids": syn,
        "fieldsNotProducible": {
            "year": ["NOT_COMPARABLE"],
            "title": ["NEW", "DBLP_ONLY", "BOTH_ABSENT", "NOT_COMPARABLE"],
            "venue": ["REPEATED", "CONFLICTING"],
            "recordType": [],
            "authorCount": ["NOT_COMPARABLE"],
            "orcidSet": ["CONFLICTING", "NOT_COMPARABLE"],
        },
        "titleKey": title_key_vectors(),
        "fieldClasses": field_vectors(),
        "recordTypeTable": record_type_vectors(),
        "orcidSet": orcid_set_vectors(),
        "profiles": profile_vectors(),
        "scenarios": scenario_vectors(),
        "interpretations": [{"id": i, "reading": t} for i, t in VECTOR_INTERPRETATIONS],
    }


# ---- tests/contracts characterization vectors ------------------------------------------------------

C_CR_SNAP = "crossref-doi-cohort-2026-11-05"
C_DBLP_SNAP = "dblp-contract-4h-h2"


def c_run(tag):
    return "run-" + hashlib.sha256(("4H-H2 contract " + tag).encode("ascii")).hexdigest()[:32]


def c_prov(producer, sources, run, policy, pointer=None):
    return {"schemaVersion": "provenance-v1", "producer": producer,
            "sources": [{"sourceType": t, "snapshot": s, "recordId": r} for t, s, r in sources],
            "sourcesPointer": pointer, "runId": run, "policyVersion": policy,
            "modelVersion": None, "promptVersion": None, "textHash": None}


def jdump(obj):
    return json.dumps(obj, separators=(",", ":"), ensure_ascii=False)


def contract_document():
    runs = {k: c_run(k) for k in ("J01", "J02", "J03", "J04")}
    work1 = "crossref:10.5555/h2.contract.1"
    work2 = "crossref:10.5555/h2.contract.2"
    m_cr0 = mention_id(work1, 0, "Josiah Carberry")
    m_cr1 = mention_id(work1, 1, "Given Family")
    dblp_key = "conf/h2/Contract1"
    dblp_work = "dblp:" + dblp_key
    m_dblp0 = mention_id(dblp_work, 0, "Josiah Carberry")
    specs = [
        # name, recordId, subjectKind, subjectId, namespace, path, raw
        ("a-cr-doi-1", "10.5555/h2.contract.1", "WORK", work1, "doi", "DOI",
         "10.5555/h2.contract.1"),
        ("a-cr-doi-2-raw-differs", "10.5555/h2.contract.2", "WORK", work2, "doi", "DOI",
         "10.5555/H2.Contract.2"),
        ("a-cr-orcid-0", "10.5555/h2.contract.1", "MENTION", m_cr0, "orcid", "author[0].ORCID",
         "https://orcid.org/" + O1),
        ("a-cr-orcid-1", "10.5555/h2.contract.1", "MENTION", m_cr1, "orcid", "author[1].ORCID",
         "https://orcid.org/0000-0002-1694-233X"),
    ]
    assertions, observations = [], []
    for name, rid, kind, subject, ns, path, raw in specs:
        if ns == "doi" and crossref_record_id(raw) != rid:
            raise SystemExit("contract vector record ID")
        norm = normalize(ns, raw)
        sia = assertion_id("CROSSREF", C_CR_SNAP, rid, path, ns)
        a_text = jdump({"schemaVersion": "source-identifier-assertion-v1", "assertionId": sia,
                        "subjectKind": kind, "subjectId": subject, "namespace": ns,
                        "sourcePath": path, "rawValue": raw, "normalizedValue": norm,
                        "provenance": c_prov(CR_PRODUCER, [("CROSSREF", C_CR_SNAP, rid)],
                                             runs["J02"], CR_POLICY)})
        assertions.append({"name": name, "assertionId": sia, "recordId": rid, "subjectKind": kind,
                           "subjectId": subject, "namespace": ns, "sourcePath": path,
                           "rawValue": raw, "normalizedValue": norm, "text": a_text})
        oid = observation_id("CROSSREF", C_CR_SNAP, rid, "SOURCE_ASSERTION", path, ns)
        observations.append(c_observation("o" + name[1:], oid, ns, norm, kind, subject,
                                          "SOURCE_ASSERTION", sia, path, raw, runs["J02"],
                                          CR_POLICY, ("CROSSREF", C_CR_SNAP, rid), runs["J03"]))
    dblp_specs = [("o-dblp-doi-0", "doi", "WORK", dblp_work, "sourceUrls[0]",
                   "https://doi.org/10.5555/H2.Contract.1"),
                  ("o-dblp-orcid-0-0", "orcid", "MENTION", m_dblp0,
                   "authors[0].sourceAuthorIds[0]", O1)]
    for name, ns, kind, subject, path, raw in dblp_specs:
        oid = observation_id("DBLP", C_DBLP_SNAP, dblp_key, "WORK_FIELD", path, ns)
        observations.append(c_observation(name, oid, ns, normalize(ns, raw), kind, subject,
                                          "WORK_FIELD", None, path, raw, runs["J01"],
                                          DBLP_POLICY, ("DBLP", C_DBLP_SNAP, dblp_key),
                                          runs["J03"]))
    by_name = {o["name"]: o for o in observations}
    groups = []
    for gname, members in (("g-doi-dblp-crossref", ["o-dblp-doi-0", "o-cr-doi-1"]),
                           ("g-orcid-dblp-crossref", ["o-dblp-orcid-0-0", "o-cr-orcid-0"])):
        obs = sorted((by_name[m] for m in members), key=lambda o: b8(o["observationId"]))
        ns, value = obs[0]["namespace"], obs[0]["normalizedValue"]
        assert all(o["namespace"] == ns and o["normalizedValue"] == value for o in obs)
        digest = member_digest("scholarchain.exact-identifier-group-members",
                               [o["observationId"] for o in obs])
        gid = group_id(ns, value, len(obs), digest)
        srcs = sorted({o["source"] for o in obs}, key=lambda s: tuple(b8(x) for x in s))
        text = jdump({"schemaVersion": "exact-identifier-group-v1", "groupId": gid,
                      "namespace": ns, "normalizedValue": value, "subjectKind": PRIMARY[ns],
                      "memberCount": len(obs), "subjectCount": len({o["subjectId"] for o in obs}),
                      "memberLimit": MEMBER_LIMIT, "oversize": False, "memberDigest": digest,
                      "members": [{"observationId": o["observationId"],
                                   "source": {"sourceType": o["source"][0],
                                              "snapshot": o["source"][1],
                                              "recordId": o["source"][2]},
                                   "subjectId": o["subjectId"], "sourcePath": o["sourcePath"]}
                                  for o in obs],
                      "provenance": c_prov(J04, srcs, runs["J04"], EXACT_POLICY)})
        groups.append({"name": gname, "groupId": gid, "memberDigest": digest,
                       "members": [o["name"] for o in obs], "memberLimit": MEMBER_LIMIT,
                       "crossSource": True, "text": text})
    for o in observations:
        del o["source"]
    return {
        "generator": GENERATOR,
        "command": COMMAND,
        "workOrder": WORK_ORDER,
        "synthetic": True,
        "purpose": "Characterization, before any 4H implementation: core's exact-identifier "
                   "contracts already accept a CROSSREF WORK doi observation (subject "
                   "crossref:<doi>) and a CROSSREF MENTION orcid observation built from Crossref "
                   "J02 assertions, and cross-source DBLP plus CROSSREF groups.",
        "constants": {"crossrefSnapshot": C_CR_SNAP, "dblpSnapshot": C_DBLP_SNAP,
                      "runJ01": runs["J01"], "runJ02": runs["J02"], "runJ03": runs["J03"],
                      "runJ04": runs["J04"], "crossrefPolicy": CR_POLICY,
                      "dblpPolicy": DBLP_POLICY, "exactPolicy": EXACT_POLICY,
                      "j02Producer": CR_PRODUCER, "j03Producer": J03, "j04Producer": J04,
                      "memberLimit": MEMBER_LIMIT},
        "assertions": assertions,
        "observations": observations,
        "groups": groups,
    }


def c_observation(name, oid, ns, norm, kind, subject, origin, sia, path, raw, origin_run,
                  origin_policy, source, j03_run):
    text = jdump({"schemaVersion": "exact-identifier-observation-v1", "observationId": oid,
                  "namespace": ns, "normalizedValue": norm, "subjectKind": kind,
                  "subjectId": subject, "originKind": origin, "sourceAssertionId": sia,
                  "sourcePath": path, "rawValue": raw, "originRunId": origin_run,
                  "originPolicyVersion": origin_policy,
                  "provenance": c_prov(J03, [source], j03_run, EXACT_POLICY)})
    return {"name": name, "observationId": oid, "namespace": ns, "normalizedValue": norm,
            "subjectKind": kind, "subjectId": subject, "originKind": origin,
            "sourceAssertionId": sia, "sourcePath": path, "originRunId": origin_run,
            "originPolicyVersion": origin_policy, "sourceType": source[0], "snapshot": source[1],
            "recordId": source[2], "source": source, "text": text}


# ---- self checks and main -------------------------------------------------------------------------


def self_checks():
    # gen_source_assertion_vectors.py :420-423, the 03 s3 example preimage, byte for byte.
    assert preimage("scholarchain.source-identifier-assertion",
                    ["OPENALEX", "synthetic-snapshot-1", "W1", "authorships[0].author.orcid",
                     "orcid"]) == (
        b"40:scholarchain.source-identifier-assertion,2:v1,8:OPENALEX,20:synthetic-snapshot-1,"
        b"2:W1,27:authorships[0].author.orcid,5:orcid,")
    assert orcid_valid("0000-0002-1825-0097") and orcid_valid("0000-0002-1694-233X")
    assert not orcid_valid("0000-0002-1825-0098")
    assert orcid_with_check("000000021825009") == "0000-0002-1825-0097"
    assert orcid_with_check("000000021694233") == "0000-0002-1694-233X"
    assert len({O1, O2, O3, O4}) == 4
    assert canonical("  a \n b ") == "a b"
    assert lexical_doi(" DOI:10.1/AB ") == ("10.1/ab", "doi:", True)
    assert crossref_record_id("10.1/A") == "10.1/a" and crossref_record_id("doi:10.1/a") is None
    # Policy 11: the title example.
    assert title_key("graphs in practice.") == title_key("graphs in practice")
    assert title_key("graphs in practice!") != title_key("graphs in practice")
    # Policy 5.5: the four examples of section 11.
    assert classify_record_type("incollection", "book-chapter") == "REPEATED"
    assert classify_record_type("incollection", "book") == "CONFLICTING"
    assert classify_record_type("book", "book-chapter") == "NOT_COMPARABLE"
    assert classify_record_type("mastersthesis", "journal-article") == "NOT_COMPARABLE"
    # Policy 4.3 / 07 F4, R-4: the fixed-point rule of 4D 16.
    assert normalize("doi", "10.5555/r") == "10.5555/r"
    assert normalize("doi", "10.5555/R") != "10.5555/R"


def render(doc):
    return json.dumps(doc, indent=1, ensure_ascii=True) + "\n"


def build():
    self_checks()
    inputs = verify_inputs()
    dblp2 = s2_works()
    dblp1 = s1_works()
    cr_works, cr_assertions = crossref_j02()
    prov_lines = lf_lines(read(CR_PROV))
    expected = expected_document(inputs, dblp2, dblp1, cr_works, cr_assertions, prov_lines)
    return {OUT_EXPECTED: render(expected), OUT_VECTORS: render(vectors_document()),
            OUT_CONTRACT: render(contract_document())}


def arg(name):
    if name in sys.argv:
        i = sys.argv.index(name)
        if i + 1 >= len(sys.argv):
            raise SystemExit("missing value after " + name)
        return sys.argv[i + 1]
    return None


if __name__ == "__main__":
    known = {"--check", "--against", "--out-dir"}
    for i, a in enumerate(sys.argv[1:], start=1):
        if a.startswith("--") and a not in known:
            raise SystemExit("unknown option " + a)
    try:
        texts = build()
    except Undetermined as e:
        sys.stderr.write("Undetermined, no prediction made: %s\n" % e)
        sys.exit(2)
    against, out_dir = arg("--against"), arg("--out-dir")
    if "--check" in sys.argv:
        differ = []
        for rel, text in texts.items():
            path = os.path.join(against, os.path.basename(rel)) if against else \
                os.path.join(ROOT, rel)
            try:
                with open(path, "rb") as fh:
                    same = fh.read() == text.encode("utf-8")
            except FileNotFoundError:
                same = False
            if not same:
                differ.append(path)
        if differ:
            sys.stderr.write("differs from regeneration: " + ", ".join(differ) + "\n")
            sys.exit(1)
        print("identical (%d files)" % len(texts))
    else:
        for rel, text in texts.items():
            path = os.path.join(out_dir, os.path.basename(rel)) if out_dir else \
                os.path.join(ROOT, rel)
            with open(path, "wb") as fh:
                fh.write(text.encode("utf-8"))
            print("wrote " + path)
