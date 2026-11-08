#!/usr/bin/env python3
"""Independent expected orcid-work-claim-v1 output for the registered projection (test-engineer,
work order 4K-J02-TE-1; human order phase-4k/17, Order A item 2).

Run as (from any directory; paths are resolved from this file):

    python3 -I -B tests/contracts/tools/expected_orcid_claims.py            print the expectation
    python3 -I -B tests/contracts/tools/expected_orcid_claims.py --write    freeze it (refuses to
                                                                             overwrite)
    python3 -I -B tests/contracts/tools/expected_orcid_claims.py --check    recompute and verify

Never import this file. -B keeps the interpreter from writing __pycache__. Standard library only.
Build variant: none is executed here. The future comparison spec runs in contractTests (Scala 3,
against `core` only); core212 is not exercised by contractTests.

INDEPENDENCE. Every value is derived from two sources only, and no J02 code was read:
  - the contract: modules/core/src/main/scala/scholarchain/domain/OrcidWorkClaims.scala, with the
    rules it cites (source-identifier-normalization-v1 DOI branch, Orcid.problem, Provenance,
    SourceRef, RunId, the WireCodec header and compact rendering), its SYNTHETIC goldens
    orcid-work-claim*.synthetic.golden.json for wire form, and the design records next-slice-4k/01
    s3.3 and s3.5, 04 A-4 and A-5, 06 C-1, 07 D-1, D-3 and D-4, and phase-4i/11 D-9;
  - the registered projection and its sidecar, pinned by SHA-256 below. Any other input bytes are
    refused.
This script shares no code with modules/core. It re-implements each rule from its written text.

FAIL CLOSED. Where the contract or the design records do not decide a shape (for example a null
`external-ids`, a repeated put-code, or a non-ASCII DOI that would need Java's Locale.ROOT lower-
casing tables), and the registered projection does not contain that shape, the script stops with
an error instead of guessing. It decides only what the registered projection needs.

RUN-SPECIFIC PROVENANCE. `producer`, `sources[0].snapshot`, `runId`, the three version fields and
`textHash` are chosen by the J02 run, not by the contract or the input, so no value can be derived
for them independently. They are frozen as structural rules (grammar, presence, key order), not as
values. Everything else in provenance (`schemaVersion`, one SourceRef, `sourceType` ORCID,
`recordId` equal to the holder iD, `sourcesPointer` null) is frozen as a value.

PINS. --write writes the frozen expectation and a sha256sum-format pin file (this tool, the two
registered inputs, the two SYNTHETIC goldens used by the wire-form self-test, and the output).
--check recomputes everything, runs the self-tests, and requires both files to be byte-identical.

PRIVACY. The output may hold the holder iD (K-3c (a); the registered fixture already holds it). It
must hold no other iD, no non-anchor DOI, no redaction token and no title. A guard checks this on the
rendered text before anything is written or compared.
"""
import hashlib
import json
import os
import re
import sys
import unicodedata

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", ".."))

TOOL_REL = "tests/contracts/tools/expected_orcid_claims.py"
PROJECTION_REL = (
    "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json"
)
SIDECAR_REL = "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.projection.sidecar.json"
GOLDEN_RELS = [
    "modules/core/src/test/resources/domain/orcid-work-claim.synthetic.golden.json",
    "modules/core/src/test/resources/domain/orcid-work-claim-conflict.synthetic.golden.json",
]
OUT_REL = "tests/contracts/src/test/resources/contracts/orcid-work-claims.expected.json"
PIN_REL = "tests/contracts/src/test/resources/contracts/orcid-work-claims.expected.sha256"

# Registered input pins, from the work order (record 16 package).
PROJECTION_SHA256 = "5613beff2dc6c2b265f86b87ac9cf1795f73f7bdfd20e084de674ce77074219a"
SIDECAR_SHA256 = "eea61650ef65df8d3c5d3e57a5dae8ea86578784735051ae9eaad561816fc1d6"

RECORD_ORDINAL = 1

# Contract constants (OrcidWorkClaims.scala, SourceRecords.scala, WireEnums.scala).
CLAIM_SCHEMA = "orcid-work-claim-v1"
PROVENANCE_SCHEMA = "provenance-v1"
SOURCE_TYPE_ORCID = "ORCID"
DOI_TYPE = "doi"
SELF_REL = "self"
VISIBILITY_PUBLIC = "public"
MAX_TYPE_LENGTH = 64
MIN_YEAR = 1000
MAX_TOKEN_LENGTH = 512
SENTINEL = "0000-0000-0000-0001"
RESERVED_PREFIX = "10.0000/scholarchain-redacted-v1."
MALFORMED_PREFIX = "scholarchain-redacted-v1-malformed-"
TOKEN_PREFIX = "REDACTED-v1:"
PROJECTION_RULE = "orcid-anchor-projection-v1"

# Claim wire field order: the WireCodec header, then OrcidWorkClaim.encodeFields.
CLAIM_KEYS = [
    "schemaVersion", "orcid", "putCodeOrdinal", "doiStatus", "doi", "selfDoiDistinctCount",
    "selfDoiMalformedCount", "nonSelfDoiCount", "externalIdTypes", "sourceKind",
    "assertionOriginKind", "visibility", "year", "provenance",
]
# Provenance wire field order: the WireCodec header, then Provenance.encodeFields.
PROVENANCE_KEYS = [
    "schemaVersion", "producer", "sources", "sourcesPointer", "runId", "policyVersion",
    "modelVersion", "promptVersion", "textHash",
]
# SourceRef wire field order: SourceRef.encodeFields (a ValueCodec: no header).
SOURCE_REF_KEYS = ["sourceType", "snapshot", "recordId"]

DOI_WRAPPERS = ["https://doi.org/", "http://doi.org/", "https://dx.doi.org/", "http://dx.doi.org/",
                "doi:"]
# TextNormalization.isWhitespace, ASCII members only (the script refuses non-ASCII DOI input).
ASCII_WS = {0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x20}


class Refused(Exception):
    pass


def refuse(msg):
    raise Refused(msg)


def sha256_file(rel):
    with open(os.path.join(ROOT, rel), "rb") as f:
        return hashlib.sha256(f.read()).hexdigest()


def load_pinned(rel, expected):
    with open(os.path.join(ROOT, rel), "rb") as f:
        data = f.read()
    got = hashlib.sha256(data).hexdigest()
    if got != expected:
        refuse("input " + rel + " has sha256 " + got + ", not the registered " + expected)
    return json.loads(data.decode("utf-8"))


# ---------------------------------------------------------------- ORCID iD (independent formulation)
def orcid_valid(s):
    """Bare dddd-dddd-dddd-dddc with an ISO 7064 MOD 11-2 check character.

    Formulated as the defining property, not as the iterative loop in Orcid.scala: with weights
    2^15 .. 2^1 on the first fifteen digits and weight 1 on the check value c (X = 10), the weighted
    sum is congruent to 1 modulo 11. The check value is found by search.
    """
    if not isinstance(s, str) or len(s) != 19:
        return False
    for i, ch in enumerate(s):
        if i in (4, 9, 14):
            if ch != "-":
                return False
        elif i == 18:
            if not (ch == "X" or "0" <= ch <= "9"):
                return False
        elif not "0" <= ch <= "9":
            return False
    digits = s.replace("-", "")[:15]
    weighted = sum(int(d) * (2 ** (15 - i)) for i, d in enumerate(digits))
    check = [c for c in range(11) if (weighted + c) % 11 == 1]
    want = "X" if check[0] == 10 else str(check[0])
    return s[18] == want


# ------------------------------------------------- source-identifier-normalization-v1, DOI branch
def normalize_doi(raw):
    """TextNormalization.lexicalDoi with hasDoiShape, then the Text.isToken filter.

    Exact for ASCII input. Non-ASCII input is refused (fail closed), because NFC and Java's
    toLowerCase(Locale.ROOT) would need tables this script does not claim to reproduce.
    """
    if raw is None:
        return None
    if not isinstance(raw, str):
        refuse("an external-id-value is not a string; the contract does not decide this shape")
    if any(ord(c) > 0x7E for c in raw):
        refuse("non-ASCII DOI text: outside what this oracle reproduces exactly")
    # NFC is the identity on ASCII. Trim the whitespace set at both ends.
    v = raw
    while v and ord(v[0]) in ASCII_WS:
        v = v[1:]
    while v and ord(v[-1]) in ASCII_WS:
        v = v[:-1]
    # Text.isToken on ASCII: non-empty, at most 512 units, every character 0x21..0x7E.
    if not is_ascii_token(v):
        return None
    body = v
    for w in DOI_WRAPPERS:
        if v[:len(w)].lower() == w:  # ASCII-only, so str.lower is ASCII case folding here
            body = v[len(w):]
            break
    norm = body.lower()
    if norm == "":
        return None
    # hasDoiShape: starts with "10.", a '/' after at least one more character, and a character
    # after that '/'.
    if not norm.startswith("10."):
        return None
    slash = norm.find("/", 3)
    if not (slash > 3 and slash < len(norm) - 1):
        return None
    # The final Text.isToken filter of SourceIdentifierNormalization.normalize.
    return norm if is_ascii_token(norm) else None


def is_ascii_token(s):
    return 0 < len(s) <= MAX_TOKEN_LENGTH and all(0x21 <= ord(c) <= 0x7E for c in s)


def type_admissible(t):
    """OrcidExternalIdVocabulary.typeProblem is None."""
    if not isinstance(t, str) or not (1 <= len(t) <= MAX_TYPE_LENGTH):
        return False

    def lower_alnum(c):
        return "a" <= c <= "z" or "0" <= c <= "9"

    return lower_alnum(t[0]) and all(lower_alnum(c) or c in "-_." for c in t)


# --------------------------------------------------------------------------- projection reading
def present(obj, key):
    """The provider states a branch: the key is present and its value is not null."""
    return isinstance(obj, dict) and obj.get(key) is not None


def require(cond, msg):
    if not cond:
        refuse(msg)


def party_kind(client_key, orcid_key, source, holder, label):
    """OrcidSourceKind.classify over one party's two identifier branches. Returns the kind wire
    text, or None when neither branch is stated (the caller maps that to ABSENT or IMPLIED)."""
    client = present(source, client_key)
    orcid_branch = source.get(orcid_key) if isinstance(source, dict) else None
    path = None
    if orcid_branch is not None:
        require(isinstance(orcid_branch, dict) and isinstance(orcid_branch.get("path"), str),
                label + ": an ORCID branch without a string path is not decided by the contract")
        path = orcid_branch["path"]
    if path is not None and client:
        refuse(label + ": both a client ID and an ORCID iD are stated (a Left)")
    if path is not None:
        require(orcid_valid(path), label + ": the stated ORCID path is not a bare valid iD (a Left)")
        if path == holder:
            # 07 D-3: a holder echo keeps the raw iD in uri and path; host is orcid.org.
            require(orcid_branch.get("uri") == "https://orcid.org/" + holder
                    and orcid_branch.get("host") == "orcid.org",
                    label + ": the holder iD echo in uri or host does not match")
            return "HOLDER_OWN_ID"
        return "OTHER_ORCID_ID"
    if client:
        return "CLIENT"
    return None


def source_kind_of(src, holder):
    """sourceKind: neither identifier branch stated gives ABSENT."""
    return party_kind("source-client-id", "source-orcid", src, holder, "source") or "ABSENT"


def origin_kind_of(src, holder):
    """assertionOriginKind: neither identifier branch stated gives IMPLIED, whatever the name."""
    return party_kind("assertion-origin-client-id", "assertion-origin-orcid", src, holder,
                      "assertion origin") or "IMPLIED"


def summarize_external_ids(entries):
    """OrcidExternalIdSummary.summarize over work-summary-level entries, in document order."""
    dois = []  # insertion-ordered distinct normalized values
    malformed = 0
    non_self = 0
    types = []
    trace = {"entries": len(entries), "selfDoiEntries": 0, "nonSelfDoiEntries": 0,
             "otherSelfEntries": 0, "unreadEntries": 0}
    for i, e in enumerate(entries):
        require(isinstance(e, dict), "external-id[" + str(i) + "] is not an object")
        id_type = e.get("external-id-type")
        require(isinstance(id_type, str),
                "external-id[" + str(i) + "] has no string type; not decided by the contract")
        value = e.get("external-id-value")
        rel = e.get("external-id-relationship")
        require(value is None or isinstance(value, str), "external-id-value is not a string")
        require(rel is None or isinstance(rel, str), "external-id-relationship is not a string")
        is_doi = id_type == DOI_TYPE          # exact comparison (4I OC-3)
        is_self = rel == SELF_REL             # exact comparison; absent or null is not self
        if is_doi and is_self:
            trace["selfDoiEntries"] += 1
            n = normalize_doi(value)
            if n is None:
                malformed += 1
            elif n not in dois:
                dois.append(n)
        elif is_doi:
            trace["nonSelfDoiEntries"] += 1
            non_self += 1
        elif is_self:
            trace["otherSelfEntries"] += 1
            require(type_admissible(id_type), "a self entry type fails typeProblem (a Left)")
            if id_type not in types:
                types.append(id_type)
        else:
            trace["unreadEntries"] += 1
    distinct = len(dois)
    if distinct >= 2:
        status = "CONFLICT"
    elif malformed >= 1:
        status = "MALFORMED"
    elif distinct == 1:
        status = "ONE"
    else:
        status = "NONE"
    doi = dois[0] if status == "ONE" else None
    # Unsigned UTF-8 byte order. The types are ASCII after typeProblem, so bytes order is exact.
    types_sorted = sorted(types, key=lambda t: t.encode("utf-8"))
    return status, doi, distinct, malformed, non_self, types_sorted, trace


def year_of(summary):
    pd = summary.get("publication-date")
    if pd is None:
        return None
    require(isinstance(pd, dict), "publication-date is not an object")
    y = pd.get("year")
    if y is None:
        return None
    require(isinstance(y, dict) and "value" in y, "publication-date.year has no value key")
    raw = y["value"]
    if raw is None:
        return None
    require(isinstance(raw, str) and len(raw) == 4 and all("0" <= c <= "9" for c in raw)
            and int(raw) >= MIN_YEAR,
            "the year is not four ASCII digits between 1000 and 9999 (a Left)")
    return int(raw)


def derive():
    projection = load_pinned(PROJECTION_REL, PROJECTION_SHA256)
    sidecar = load_pinned(SIDECAR_REL, SIDECAR_SHA256)

    require(sidecar.get("ruleVersion") == PROJECTION_RULE, "sidecar rule version differs")
    require(sidecar.get("sentinel") == SENTINEL, "sidecar sentinel differs from the contract")
    require(sidecar.get("reservedPrefix") == RESERVED_PREFIX, "sidecar reserved prefix differs")
    recs = [r for r in sidecar.get("records", []) if r.get("recordOrdinal") == RECORD_ORDINAL]
    require(len(recs) == 1, "the sidecar does not list record 01 exactly once")
    rec = recs[0]

    # orcid: the request iD (the sidecar holder), checked against every response echo (01 s3.3:
    # a mismatch refuses the whole record; s3.5).
    holder = rec.get("holder")
    require(orcid_valid(holder), "the holder is not a bare checksum-valid iD")
    require(holder != SENTINEL, "the holder is the other-iD sentinel")
    require(projection.get("path") == "/" + holder + "/works",
            "the record path does not echo the holder iD")

    groups = projection.get("group")
    require(isinstance(groups, list), "the record has no group list; not decided for this oracle")
    require(len(groups) == rec.get("keptGroupCount"), "group count differs from the sidecar")

    claims = []
    traces = []
    seen_put_codes = []
    summaries_seen = 0
    for gi, g in enumerate(groups):
        require(isinstance(g, dict) and isinstance(g.get("work-summary"), list),
                "group " + str(gi) + " has no work-summary list")
        for s in g["work-summary"]:
            summaries_seen += 1
            require(isinstance(s, dict), "a work summary is not an object")
            pc = s.get("put-code")
            require(isinstance(pc, int) and not isinstance(pc, bool),
                    "a put-code is not an integer (C-1 keeps it an integer)")
            if pc in seen_put_codes:
                refuse("a repeated put-code: the contract does not decide merging; not in fixture")
            seen_put_codes.append(pc)
            ordinal = len(seen_put_codes)  # 1-based ordinal of first appearance, document order

            # 07 D-3: the work-summary path echoes /{holder}/work/{n}.
            require(s.get("path") == "/" + holder + "/work/" + str(pc),
                    "the work-summary path does not echo the holder iD")

            # visibility: only the exact text public.
            require(s.get("visibility") == VISIBILITY_PUBLIC, "a non-public visibility refuses")

            # external IDs: work-summary level only (D-9 rule 2); group-level IDs are not read.
            eids = s.get("external-ids")
            require(isinstance(eids, dict) and isinstance(eids.get("external-id"), list),
                    "work-summary external-ids is not a list; not decided for this oracle")
            status, doi, distinct, malformed, non_self, types, trace = summarize_external_ids(
                eids["external-id"])

            # sourceKind and assertionOriginKind (04 A-5; OC-4).
            source = s.get("source")
            require(source is None or isinstance(source, dict), "source is not an object")
            src = source if isinstance(source, dict) else {}
            source_kind = source_kind_of(src, holder)
            origin_kind = origin_kind_of(src, holder)

            year = year_of(s)

            claim = {
                "schemaVersion": CLAIM_SCHEMA,
                "orcid": holder,
                "putCodeOrdinal": ordinal,
                "doiStatus": status,
                "doi": doi,
                "selfDoiDistinctCount": distinct,
                "selfDoiMalformedCount": malformed,
                "nonSelfDoiCount": non_self,
                "externalIdTypes": types,
                "sourceKind": source_kind,
                "assertionOriginKind": origin_kind,
                "visibility": VISIBILITY_PUBLIC,
                "year": year,
            }
            claims.append(claim)
            traces.append({"putCodeOrdinal": ordinal, "workSummaryExternalIds": trace})

    require(summaries_seen == rec.get("keptWorkSummaryCount"),
            "work-summary count differs from the sidecar")
    for c in claims:
        if c["doi"] is not None:
            require(not c["doi"].startswith(RESERVED_PREFIX),
                    "a claim DOI is a redaction token, not an anchor DOI")

    # OrcidWorkClaim.keyOrdering: orcid in unsigned UTF-8 order, then putCodeOrdinal.
    claims.sort(key=lambda c: (c["orcid"].encode("utf-8"), c["putCodeOrdinal"]))
    return holder, claims, traces, summaries_seen, len(groups)


# ------------------------------------------------------------------------------- wire rendering
SAFE_WIRE = re.compile(r"^[A-Za-z0-9./:_-]*$")


def wire_str(s):
    # ujson string escaping is trivial on this charset; anything else is refused.
    require(SAFE_WIRE.match(s) is not None, "a wire string outside the oracle's safe charset")
    return '"' + s + '"'


def wire_value(v):
    if v is None:
        return "null"
    if isinstance(v, bool):
        refuse("no boolean field in this contract")
    if isinstance(v, int):
        return str(v)
    if isinstance(v, str):
        return wire_str(v)
    if isinstance(v, list):
        return "[" + ",".join(wire_value(x) for x in v) + "]"
    refuse("unexpected wire value")


def wire_prefix(claim):
    """Exact compact text of a claim from '{' through '"provenance":', in contract field order."""
    parts = ['"' + k + '":' + wire_value(claim[k]) for k in CLAIM_KEYS[:-1]]
    return "{" + ",".join(parts) + ',"provenance":'


REGEX_SPECIAL = set("\\.^$|?*+()[]{}")


def rx(s):
    return "".join("\\" + c if c in REGEX_SPECIAL else c for c in s)


# A JSON string with no ASCII control, space, quote or backslash. Text.isToken forbids whitespace
# and control characters; a token containing '"' or '\' is legal in the contract but would be
# rejected by this pattern, which is stated as a limit in the output.
RX_TOKEN = '"[^\\x00-\\x20"\\\\\\x7f]+"'
RX_LABEL = '"[A-Za-z0-9][A-Za-z0-9._-]{0,127}"'
RX_OPT_LABEL = "(?:null|" + RX_LABEL + ")"


def line_pattern(claim):
    holder = claim["orcid"]
    return (
        "^" + rx(wire_prefix(claim))
        + rx('{"schemaVersion":"' + PROVENANCE_SCHEMA + '","producer":') + RX_TOKEN
        + rx(',"sources":[{"sourceType":"' + SOURCE_TYPE_ORCID + '","snapshot":') + RX_TOKEN
        + rx(',"recordId":"' + holder + '"}],"sourcesPointer":null,"runId":"run-')
        + "[0-9a-f]{32}" + rx('",')
        + rx('"policyVersion":null,"modelVersion":null,"promptVersion":null').join(
            ["(?!", ")"])
        + rx('"policyVersion":') + RX_OPT_LABEL
        + rx(',"modelVersion":') + RX_OPT_LABEL
        + rx(',"promptVersion":') + RX_OPT_LABEL
        + rx(',"textHash":') + '(?:null|"sha256:[0-9a-f]{64}")'
        + rx("}}") + "$"
    )


# ------------------------------------------------------------------------------- expected document
FIELD_RULES = {
    "schemaVersion": "constant orcid-work-claim-v1, written first (WireCodec header).",
    "orcid": "the request iD = sidecar records[recordOrdinal=1].holder; bare and checksum-valid "
             "(ISO 7064 MOD 11-2), never the sentinel; must equal every echo: record path "
             "/{iD}/works, work-summary path /{iD}/work/{put-code}, and a holder source-orcid "
             "uri/path/host (01 s3.3, s3.5; 07 D-3). A mismatch refuses the record.",
    "putCodeOrdinal": "1-based ordinal of first appearance of the work summary's put-code in "
                      "document order over group[*].work-summary[*] of the one input record "
                      "(07 D-1). The put-code value itself is not kept.",
    "doiStatus": "OrcidDoiStatus.of(V, M): V >= 2 CONFLICT; else M >= 1 MALFORMED; else V == 1 ONE; "
                 "else NONE. V and M over work-summary-level entries with type exactly 'doi' and "
                 "relationship exactly 'self' (D-9 rule 2). Group-level IDs are not read.",
    "doi": "the one normalized self DOI (source-identifier-normalization-v1) when ONE, else null.",
    "selfDoiDistinctCount": "V: distinct normalized values among self DOI entries.",
    "selfDoiMalformedCount": "M: self DOI entries whose value is absent or does not normalize "
                             "(entries, not distinct values).",
    "nonSelfDoiCount": "DOI-typed entries whose relationship is not exactly 'self', absent "
                       "included.",
    "externalIdTypes": "distinct types of self entries other than 'doi', unsigned UTF-8 order; "
                       "each must pass typeProblem. Entries neither DOI-typed nor self are not "
                       "read.",
    "sourceKind": "from source-client-id and source-orcid only (present and not null): both is a "
                  "Left; ORCID path = holder HOLDER_OWN_ID, other valid iD OTHER_ORCID_ID; client "
                  "only CLIENT; neither ABSENT. Names are never read (04 A-5).",
    "assertionOriginKind": "from assertion-origin-client-id and assertion-origin-orcid only: both "
                           "absent or null IMPLIED; otherwise the sourceKind rules on those "
                           "branches. assertion-origin-name is never read (OC-4).",
    "visibility": "exact text 'public' only; anything else refuses the record.",
    "year": "publication-date.year.value as four ASCII digits >= 1000, or null when absent.",
    "provenance": "see provenanceExpectation: fixed values plus run-specific structural rules.",
}

PROVENANCE_EXPECTATION = {
    "keyOrder": PROVENANCE_KEYS,
    "sourceRefKeyOrder": SOURCE_REF_KEYS,
    "fixed": {
        "schemaVersion": PROVENANCE_SCHEMA,
        "sourcesCount": 1,
        "sources[0].sourceType": SOURCE_TYPE_ORCID,
        "sources[0].recordId": "equals the claim's orcid (the holder iD)",
        "sourcesPointer": None,
    },
    "runSpecific": {
        "producer": "Text.isToken; value chosen by the J02 implementation",
        "sources[0].snapshot": "Text.isToken; value chosen by the run",
        "runId": "run- followed by 32 lowercase hex characters; allocated per run",
        "policyVersion": "null or a version label; set by the run",
        "modelVersion": "null or a version label; set by the run",
        "promptVersion": "null or a version label; set by the run",
        "atLeastOneVersion": "at least one of policyVersion, modelVersion, promptVersion is non-null",
        "textHash": "null or sha256: followed by 64 lowercase hex characters; not decided by the "
                    "contract for this record",
    },
    "why": "These values are chosen by the run or the implementation, not by the contract or the "
           "input, so no independent derivation can give them. They are compared by structure "
           "only. Every other provenance field is compared by value.",
}


def build_document():
    holder, claims, traces, summaries, groups = derive()
    expected_claims = []
    for c in claims:
        expected_claims.append({
            "fields": c,
            "wirePrefix": wire_prefix(c),
            "linePattern": line_pattern(c),
        })
    doc = {
        "kind": "orcid-work-claims-expected",
        "producedBy": "test-engineer, work order 4K-J02-TE-1",
        "tool": TOOL_REL,
        "independence": "derived from the contract and the registered projection only; no J02 "
                        "code was read",
        "contractSchemaVersion": CLAIM_SCHEMA,
        "inputs": {
            "projection": {"path": PROJECTION_REL, "sha256": PROJECTION_SHA256},
            "sidecar": {"path": SIDECAR_REL, "sha256": SIDECAR_SHA256},
            "recordOrdinal": RECORD_ORDINAL,
        },
        "cardinality": {
            "recordsRead": 1,
            "recordsRefused": 0,
            "groupsRead": groups,
            "workSummariesRead": summaries,
            "claims": len(claims),
            "claimsPerRecord": [{"recordOrdinal": RECORD_ORDINAL, "claims": len(claims)}],
        },
        "claimOrder": "OrcidWorkClaim.keyOrdering: orcid in unsigned UTF-8 order, then "
                      "putCodeOrdinal",
        "claimKeyOrder": CLAIM_KEYS,
        "fieldRules": FIELD_RULES,
        "provenanceExpectation": PROVENANCE_EXPECTATION,
        "claims": expected_claims,
        "derivationTrace": traces,
        "linePatternNotes": "linePattern matches one complete compact claim line. It fixes every "
                            "non-provenance byte and the fixed provenance values, and checks the "
                            "run-specific provenance values by grammar. Java and Python regex "
                            "syntax. Limit: a producer or snapshot token containing a quote or a "
                            "backslash is legal in the contract but rejected by the pattern.",
    }
    text = json.dumps(doc, indent=2, ensure_ascii=True) + "\n"
    privacy_guard(text, holder, claims)
    return text, claims, holder


ORCID_SHAPE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]")
DOI_SHAPE = re.compile(r"10\.[0-9]+/[^\"\s\\]+")


def privacy_guard(text, holder, claims):
    for marker in (TOKEN_PREFIX, SENTINEL, RESERVED_PREFIX, MALFORMED_PREFIX):
        require(marker not in text, "the output holds a forbidden marker")
    for m in ORCID_SHAPE.findall(text):
        require(m == holder, "the output holds an iD other than the holder iD")
    allowed_dois = {c["doi"] for c in claims if c["doi"] is not None}
    for m in DOI_SHAPE.findall(text):
        require(m in allowed_dois, "the output holds a DOI other than an anchor claim DOI")


# ----------------------------------------------------------------------------------- self-tests
def self_tests(claims):
    """Rule checks that would fail if a rule above were broken. Synthetic values only."""
    for good in ("0000-0002-1825-0097", "0000-0001-5109-3700", "0000-0002-1694-233X", SENTINEL):
        require(orcid_valid(good), "published example iD rejected")
    for bad in ("0000-0002-1825-0098", "0000-0002-1694-233x", "0000000218250097"):
        require(not orcid_valid(bad), "invalid iD accepted")
    vectors = [
        ("10.5555/ABC", "10.5555/abc"), ("https://doi.org/10.5555/x", "10.5555/x"),
        ("DOI:10.5555/x", "10.5555/x"), (" 10.5555/x\t", "10.5555/x"), ("10.5555/", None),
        ("10./x", None), ("11.5555/x", None), ("10.5555/a b", None), (None, None), ("", None),
        ("https://doi.org/https://doi.org/10.1/x", None),
    ]
    for raw, want in vectors:
        require(normalize_doi(raw) == want, "DOI normalization vector failed")

    def e(t, v, r):
        return {"external-id-type": t, "external-id-value": v, "external-id-relationship": r}

    cases = [
        ([], ("NONE", None, 0, 0, 0, [])),
        ([e("doi", "10.1/a", "self"), e("doi", "10.1/b", "self")], ("CONFLICT", None, 2, 0, 0, [])),
        ([e("doi", "10.1/a", "self"), e("doi", "x", "self")], ("MALFORMED", None, 1, 1, 0, [])),
        ([e("doi", "10.1/a", "self"), e("doi", "10.1/A", "self")], ("ONE", "10.1/a", 1, 0, 0, [])),
        ([e("doi", "10.1/a", "part-of"), e("doi", "10.1/b", None)], ("NONE", None, 0, 0, 2, [])),
        ([e("other-id", "q", "self"), e("arxiv", "z", "self"), e("other-id", "r", "self"),
          e("issn", "q", "part-of"), e("doi", None, "self")],
         ("MALFORMED", None, 0, 1, 0, ["arxiv", "other-id"])),
        ([e("doi", "x", "self"), e("doi", "x", "self"), e("doi", None, "self")],
         ("MALFORMED", None, 0, 3, 0, [])),
        ([e("DOI", "10.1/a", "self"), e("arxiv", "z", "self"), e("issn", "q", "part-of")],
         ("NONE", None, 0, 0, 0, ["DOI", "arxiv"])),
    ]
    for entries, want in cases:
        try:
            got = summarize_external_ids(entries)[:6]
        except Refused:
            got = "Left"
        if entries and entries[0]["external-id-type"] == "DOI":
            # 'DOI' is not the exact DOI type, and it fails typeProblem as a self type: a Left.
            require(got == "Left", "an upper-case self type was not refused")
        else:
            require(got == want, "external-ID summary vector failed")
    src = {"source-client-id": {"path": "APP"}, "source-orcid": None}
    require(party_kind("source-client-id", "source-orcid", src, "0000-0002-1825-0097", "s")
            == "CLIENT", "client kind")
    src = {"source-orcid": {"path": SENTINEL}}
    require(party_kind("source-client-id", "source-orcid", src, "0000-0002-1825-0097", "s")
            == "OTHER_ORCID_ID", "other-iD kind")
    require(party_kind("x", "y", {}, "0000-0002-1825-0097", "s") is None, "absent kind")
    h = "0000-0002-1825-0097"
    name_only = {"source-name": {"value": "n"}, "assertion-origin-name": {"value": "n"},
                 "source-client-id": None, "assertion-origin-orcid": None}
    require(source_kind_of({}, h) == "ABSENT" and source_kind_of(name_only, h) == "ABSENT",
            "a source with neither identifier branch must be ABSENT")
    require(origin_kind_of({}, h) == "IMPLIED" and origin_kind_of(name_only, h) == "IMPLIED",
            "an assertion origin with neither identifier branch must be IMPLIED")
    require(origin_kind_of({"assertion-origin-orcid": {"path": h, "uri": "https://orcid.org/" + h,
                                                       "host": "orcid.org"}}, h)
            == "HOLDER_OWN_ID", "a stated holder assertion origin")
    require(source_kind_of({"source-orcid": {"path": h, "uri": "https://orcid.org/" + h,
                                             "host": "orcid.org"}}, h) == "HOLDER_OWN_ID",
            "a holder source")
    try:
        source_kind_of({"source-client-id": {"path": "A"}, "source-orcid": {"path": h}}, h)
        refuse("both branches stated must be a Left")
    except Refused as exc:
        require("both a client ID" in str(exc), "both branches stated must be a Left")

    # Wire form against the contract's SYNTHETIC goldens: the same renderer and pattern builder must
    # reproduce each golden's non-provenance bytes exactly and match the whole golden line.
    for rel in GOLDEN_RELS:
        with open(os.path.join(ROOT, rel), "rb") as f:
            gtext = f.read().decode("utf-8").rstrip("\n")
        g = json.loads(gtext)
        require(list(g.keys()) == CLAIM_KEYS, "golden claim key order differs: " + rel)
        require(list(g["provenance"].keys()) == PROVENANCE_KEYS, "golden provenance key order")
        require(list(g["provenance"]["sources"][0].keys()) == SOURCE_REF_KEYS, "golden SourceRef")
        fields = {k: g[k] for k in CLAIM_KEYS[:-1]}
        require(gtext.startswith(wire_prefix(fields)), "wirePrefix disagrees with golden " + rel)
        require(re.fullmatch(line_pattern(fields), gtext) is not None,
                "linePattern rejects golden " + rel)

    # The line pattern accepts a well-formed instance and rejects mutations.
    for c in claims:
        pat = re.compile(line_pattern(c))
        prov_ok = ('{"schemaVersion":"provenance-v1","producer":"p","sources":[{"sourceType":'
                   '"ORCID","snapshot":"s","recordId":"' + c["orcid"] + '"}],"sourcesPointer":'
                   'null,"runId":"run-' + "0" * 32 + '","policyVersion":"v1","modelVersion":null,'
                   '"promptVersion":null,"textHash":null}}')
        good = wire_prefix(c) + prov_ok
        require(pat.fullmatch(good) is not None, "line pattern rejects a valid instance")
        mutations = [
            good.replace('"policyVersion":"v1"', '"policyVersion":null'),
            good.replace('"sourcesPointer":null', '"sourcesPointer":"x"'),
            good.replace('"sourceType":"ORCID"', '"sourceType":"DBLP"'),
            good.replace('"runId":"run-', '"runId":"run-0'),
            good.replace('"putCodeOrdinal":' + str(c["putCodeOrdinal"]),
                         '"putCodeOrdinal":' + str(c["putCodeOrdinal"] + 1)),
            good.replace('"visibility":"public"', '"visibility":"limited"'),
            good.replace('"year":' + json.dumps(c["year"]), '"year":1999'),
            good.replace('"externalIdTypes":[]', '"externalIdTypes":["issn"]'),
            good.replace('"recordId":"' + c["orcid"], '"recordId":"' + SENTINEL),
            good.replace('"assertionOriginKind":"', '"assertionOriginKind":"X'),
            good[:-1],
        ]
        for m in mutations:
            require(m != good, "a mutation did not change the line")
            require(pat.fullmatch(m) is None, "line pattern accepts a mutated line")


# ----------------------------------------------------------------------------------------- main
def pin_text(out_bytes):
    lines = [
        (sha256_file(TOOL_REL), TOOL_REL),
        (PROJECTION_SHA256, PROJECTION_REL),
        (SIDECAR_SHA256, SIDECAR_REL),
    ] + [(sha256_file(rel), rel) for rel in GOLDEN_RELS] + [
        (hashlib.sha256(out_bytes).hexdigest(), OUT_REL),
    ]
    return "".join(h + "  " + p + "\n" for h, p in lines)


def main(argv):
    text, claims, _holder = build_document()
    self_tests(claims)
    out_bytes = text.encode("ascii")
    out_path = os.path.join(ROOT, OUT_REL)
    pin_path = os.path.join(ROOT, PIN_REL)
    if "--write" in argv:
        if os.path.exists(out_path) or os.path.exists(pin_path):
            print("REFUSED: the frozen expectation exists; it is not overwritten", file=sys.stderr)
            return 1
        with open(out_path, "wb") as f:
            f.write(out_bytes)
        with open(pin_path, "wb") as f:
            f.write(pin_text(out_bytes).encode("ascii"))
        print("WROTE " + OUT_REL + " and " + PIN_REL + "; claims=" + str(len(claims)))
        return 0
    if "--check" in argv:
        with open(out_path, "rb") as f:
            frozen = f.read()
        if frozen != out_bytes:
            print("CHECK FAILED: the recomputed expectation differs from " + OUT_REL,
                  file=sys.stderr)
            return 1
        with open(pin_path, "rb") as f:
            pinned = f.read().decode("ascii")
        if pinned != pin_text(out_bytes):
            print("CHECK FAILED: the pin file differs (tool, inputs or output changed)",
                  file=sys.stderr)
            return 1
        print("CHECK OK: expectation byte-identical; pins match; claims=" + str(len(claims)))
        return 0
    sys.stdout.write(text)
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main(sys.argv[1:]))
    except Refused as exc:
        print("REFUSED: " + str(exc), file=sys.stderr)
        sys.exit(2)
