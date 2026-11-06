#!/usr/bin/env python3
"""Phase 4I I1-DS item 3: recompute the ORCID works-pilot cohort OFFLINE from the five pinned tracked samples.

Authority: docs/agent-runs/phase-04/phase-4i/07-order-3.txt and 08-route-decision-and-i1-orders.md (I1-DS item 3). Rules:
docs/agent-runs/phase-04/next-slice-4i/03-plan.md section 3, as amended by 04 A-10 and A-12 and 05 B-3; D-1 to D-3 recorded in
docs/agent-runs/phase-04/phase-4i/01-scoped-decisions.md (N = 2, slot A then the DBLP-only slot B).

What it does, offline only (no socket, no name resolution, nothing under datasets/cache/ is read or written):
  1. Re-hashes each of the five pinned inputs against BOTH its manifest pin and the pin fixed in this script, and refuses on any
     difference: S1, S2, the 4G Crossref cohort part and its provenance file, and the OpenAlex pilot sample (05 B-3). The
     api-pilot Crossref sample and the orcid-csv sample are deliberately NOT inputs (04 A-10).
  2. Extracts every provider ORCID assertion and normalizes it (03 section 3 rule 2): the DBLP orcid attribute verbatim; OpenAlex
     and Crossref only from the exact https://orcid.org/ form; an upper-case X; the iD shape (four groups of four, the last character a digit or X); ISO 7064 mod 11-2.
  3. Applies the exclusions (rule 3), assigns the tiers (rule 4) and picks the slots (rule 5): slot A is the lowest full SHA-256
     in T1, slot B the lowest full SHA-256 in T3-B. No substitution across tiers.
  4. Builds the cohort file (each normalized iD, upper case with hyphens, followed by LF, in request order; 04 A-12) and
     INDEPENDENTLY recomputes its SHA-256. It refuses (rule 6) on an empty tier, a wrong member count, a hash collision, an input
     hash difference, or a digest that differs from the ratified one.

Output (review 4I-I2 F1). By default: the recomputed digest, the ratified digest and MATCH, nothing else, so the default
output may be kept as gate evidence. --json adds the aggregate funnel counts and each slot's tier only: no iD hash, work key, DOI,
position or line number. --private-detail prints the per-slot detail (iD hash prefixes, work keys, DOIs, positions and the
funnel); it is for the human's terminal ONLY and must never be pasted into Git, a gate log or a report unless D-8 names it. A raw
iD is never printed in any mode.

Exit codes: 0 the recomputed digest equals the ratified digest; 2 usage; 4 refused (nothing is ever written by this script).

Run:  python3 -B datasets/scripts/select_orcid_works_cohort.py
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Optional

REPO_ROOT = Path(__file__).resolve().parents[2]

EXIT_OK = 0
EXIT_USAGE = 2
EXIT_REFUSED = 4

MANIFEST_PATH = "datasets/dataset-manifest.yaml"
# The ratified cohort (D-2 N = 2, D-3 slot B = T3-B): 04 A-12, recorded in phase-4i/01. Never printed with its members.
RATIFIED_COHORT_SHA256 = "bf0020a7f9bb776156c81e81b94f19538f2ca465e036fb8afe10eb8f9410ddfe"
COHORT_SIZE = 2
SLOT_ORDER = ("A", "B")
SLOT_TIERS = {"A": "T1", "B": "T3-B"}
HASH_PREFIX_LENGTH = 12
INPUT_MAX_BYTES = 128 * 1024

# The five pinned inputs (03 section 3 rule 1, as amended by 05 B-3). Each pin is checked twice: against the manifest entry
# (sample_id, the provenance key named here) and against the value fixed below. Either difference refuses.
@dataclass(frozen=True)
class PinnedInput:
    role: str
    sample_id: str
    path: str
    manifest_key: str  # a key under the sample's provenance mapping
    sha256: str
    decoding: str


INPUTS = (
    PinnedInput("S1", "dblp-raw-verbatim-subset-v1", "datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml", "part_sha256",
                "5a13aa9d6f497bae89e678d176ca6e90cec5072a7c149c6b3701de76731ef34d", "iso-8859-1"),
    PinnedInput("S2", "dblp-real-prefix-subset-v2", "datasets/samples/dblp-real/dblp-real-sample.xml", "subset_sha256",
                "93917f5d48e8355e7e6448ccaf649a227d14e0a7630dffb0053d4466094bc2a4", "utf-8"),
    PinnedInput("CROSSREF_PART", "crossref-doi-cohort-2026-11-04-b1-part-01",
                "datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl", "part_sha256",
                "0835aa5058077e2ebfcfbf87b3a10bb7f21973e2f5c84935a4f98d8cfd4b28ea", "utf-8"),
    PinnedInput("CROSSREF_PROVENANCE", "crossref-doi-cohort-2026-11-04-b1-part-01",
                "datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.provenance.jsonl", "provenance_sha256",
                "0d931f369655eeb403471f899442bd378cef6761e1928ad48691cf4ae0b4ef2f", "utf-8"),
    PinnedInput("OPENALEX", "api-pilot-openalex-minimized-2026-11-02-b1",
                "datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl", "sample_sha256",
                "e42f707710333f3a2ebdeca930b29b93f89952ac59dc153c4d7a21dec3b2df1f", "utf-8"),
)
# Deliberately excluded (04 A-10): the api-pilot Crossref sample (0 ORCIDs) and the orcid-csv registry output.
EXCLUDED_INPUTS = (
    "datasets/samples/api-pilot/crossref/crossref-works.minimized.jsonl",
    "datasets/samples/orcid-csv/orcid-csv-lookup.csv",
)

ORCID_URI_PREFIX = "https://orcid.org/"
DOI_URL_PREFIX = "https://doi.org/"
# ASCII digits only and always with fullmatch (review 4I-I2 F11): \d matches non-ASCII digits and $ matches before a final LF.
ORCID_RE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]")
# Documentation, synthetic and fixture values (03 section 3 rule 3), identified without writing any iD: the 9999- fixture
# block, the synthetic 0000-0000-0000-00xx block, and the SHA-256 values of ORCID's published documentation examples and of the
# permitted test values (phase-4h/12 section 7).
FIXTURE_PREFIXES = ("9999-", "0000-0000-0000-00")
NON_COHORT_VALUE_SHA256 = frozenset({
    "1dad02f27ebc996207f39eddf23f6b298935f710a789bd50dd703642ffecd021",
    "6fe0c90d12893c6166b04cf29de4280b3f2df8b2706f68fd4a4d2d102b9b98db",
    "49195fca762e06776f2bbf1d3a58a97c903976ccd4570461764460293c9bcd56",
    "6dbdc127365bae0e46c70e5c809b449776623e4db35b9171906d8650e9b4e0e0",
    "81b490ed1467c59c338273c75636e1cbe3646b474ad8721926be2fca13056de5",
    "368b9cfeeef342eeed52889cfa64c74d40b18ce1a29592ff32e5508c29253768",
})

DBLP_TYPES = ("article", "inproceedings", "proceedings", "book", "incollection", "phdthesis", "mastersthesis", "www", "data", "person")
# 03 section 3 rule 3: non-accepted record types. data records are excluded; the other publication types are accepted.
NON_ACCEPTED_TYPES = frozenset({"data", "www", "person"})
RECORD_START_RE = re.compile(r"^[ \t]*<(" + "|".join(DBLP_TYPES) + r")(?:\s[^<>]*)?>")
KEY_ATTR_RE = re.compile(r'\skey="([^"]*)"')
PERSON_ELEMENT_RE = re.compile(r"<(author|editor)((?:\s[^<>]*)?)>")
ORCID_ATTR_RE = re.compile(r'\sorcid="([^"]*)"')
EE_RE = re.compile(r"<ee(?:[ \t\r\n][^<>]*)?>([^<]*)</ee>")

TIERS = ("T1", "T2", "T3-B", "T3-B2")

# Exclusion reasons, in the order they are reported.
REASONS = (
    "NON_COHORT_VALUE",  # documentation, synthetic or fixture value
    "CHECKSUM_INVALID",
    "NOT_NORMALIZABLE",  # not the exact https://orcid.org/ form (OpenAlex, Crossref) or not the iD shape
    "EDITOR_ONLY",
    "NON_ACCEPTED_RECORD_TYPE",
    "NOT_EXACTLY_ONE_DOI",
    "POSITION_CONFLICT",  # a source asserts a different iD at the same work and position
    "MULTI_CANDIDATE_AUTHOR",  # one of two or more candidates for one author anywhere
    "NO_DBLP_ASSERTION",
    "NO_TIER",
    "TWO_TIERS",
)


class Refusal(Exception):
    def __init__(self, reasons: list[str]):
        super().__init__("; ".join(reasons))
        self.reasons = reasons


def sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def id_hash(orcid_id: str) -> str:
    """SHA-256 of the normalized iD (upper-case X, hyphens kept), the hashing of phase-4h/12 section 7."""
    return sha256_hex(orcid_id.encode("ascii"))


def id_prefix(orcid_id: str) -> str:
    return id_hash(orcid_id)[:HASH_PREFIX_LENGTH]


def mod11_2_valid(orcid_id: str) -> bool:
    """ISO 7064 mod 11-2 over the 15 base digits of a 16-character iD (hyphens ignored)."""
    if not (isinstance(orcid_id, str) and ORCID_RE.fullmatch(orcid_id)):
        return False
    digits = orcid_id.replace("-", "")
    total = 0
    for char in digits[:-1]:
        total = (total + int(char)) * 2
    check = (12 - total % 11) % 11
    return digits[-1] == ("X" if check == 10 else str(check))


def check_character(base15: str) -> str:
    """The mod 11-2 check character for 15 digits. Used by tests to build synthetic iDs at run time."""
    total = 0
    for char in base15:
        total = (total + int(char)) * 2
    check = (12 - total % 11) % 11
    return "X" if check == 10 else str(check)


def cohort_text(members: list[str]) -> bytes:
    """04 A-12: each normalized iD, upper case with hyphens, followed by LF, including a final LF, in request order."""
    return "".join(f"{member}\n" for member in members).encode("ascii")


@dataclass
class Assertion:
    orcid_id: str  # normalized; held in memory only, never printed
    source: str  # dblp, crossref or openalex
    input_role: str
    line: int
    path: str
    role: str  # author or editor
    position: Optional[int]  # author position on the work, None for an editor
    doi: Optional[str]  # the work's single DOI, None when it has zero or two or more
    work: str  # a dblp key, or the DOI for crossref and openalex
    record_type: Optional[str]
    raw_form: str  # "attribute" (DBLP verbatim) or "orcid_uri"
    authenticated: Any = None  # Crossref: the raw authenticated-orcid value; DBLP: "not provided"; OpenAlex: None
    author_key: Optional[str] = None  # the source's own author identity, where one exists (OpenAlex author id)
    kept_line_sha256: Optional[str] = None  # Crossref: the provenance binding of the record line


@dataclass
class Selection:
    members: list[str] = field(default_factory=list)  # normalized iDs in request order; in memory only
    slots: list[dict] = field(default_factory=list)
    funnel: dict = field(default_factory=dict)
    cohort_sha256: str = ""
    input_hashes: dict = field(default_factory=dict)


def _regular_file_bytes(path: Path, max_bytes: int) -> Optional[bytes]:
    try:
        if path.is_symlink() or not path.is_file() or path.stat().st_size > max_bytes:
            return None
        return path.read_bytes()
    except OSError:
        return None


def _manifest_pins(repo_root: Path) -> dict:
    sys.path.insert(0, str(repo_root / "datasets" / "scripts")) if str(repo_root / "datasets" / "scripts") not in sys.path else None
    import validate_manifest as vm  # the strict loader (duplicate keys refused)

    raw = _regular_file_bytes(repo_root / MANIFEST_PATH, 4 * 1024 * 1024)
    if raw is None:
        raise Refusal(["the manifest is missing or not a readable regular file"])
    try:
        doc = vm.load_yaml_strict(raw.decode("utf-8"))
    except Exception:
        raise Refusal(["the manifest cannot be parsed"])
    samples = doc.get("real_samples") if isinstance(doc, dict) else None
    return {item.get("sample_id"): item for item in samples or [] if isinstance(item, dict)}


def load_inputs(repo_root: Path) -> tuple[dict, dict]:
    """Return (decoded text by role, sha256 by role). Refuse on any pin difference."""
    registered = _manifest_pins(repo_root)
    problems: list[str] = []
    texts: dict[str, str] = {}
    hashes: dict[str, str] = {}
    for pin in INPUTS:
        entry = registered.get(pin.sample_id)
        provenance = entry.get("provenance") if isinstance(entry, dict) else None
        manifest_sha = provenance.get(pin.manifest_key) if isinstance(provenance, dict) else None
        if manifest_sha != pin.sha256:
            problems.append(f"{pin.role}: the manifest pin {pin.sample_id} provenance.{pin.manifest_key} differs from the pin fixed in this script")
            continue
        if pin.role == "CROSSREF_PROVENANCE" and entry.get("provenance_path") != pin.path:
            problems.append(f"{pin.role}: the manifest provenance_path is not {pin.path}")
            continue
        if pin.role != "CROSSREF_PROVENANCE" and entry.get("path") != pin.path:
            problems.append(f"{pin.role}: the manifest path is not {pin.path}")
            continue
        data = _regular_file_bytes(repo_root / pin.path, INPUT_MAX_BYTES)
        if data is None:
            problems.append(f"{pin.role}: {pin.path} is missing, not a regular file, or too large")
            continue
        digest = sha256_hex(data)
        if digest != pin.sha256:
            problems.append(f"{pin.role}: {pin.path} does not hash to its pin")
            continue
        try:
            texts[pin.role] = data.decode(pin.decoding)
        except UnicodeDecodeError:
            problems.append(f"{pin.role}: {pin.path} does not decode as {pin.decoding}")
            continue
        hashes[pin.role] = digest
    if problems:
        raise Refusal(problems)
    return texts, hashes


# ---------------------------------------------------------------------------------------------
# Extraction
# ---------------------------------------------------------------------------------------------


def normalize_attribute(raw: str) -> Optional[str]:
    """DBLP: the attribute verbatim, with only an upper-case X applied. None when it is not the iD shape."""
    value = raw[:-1] + raw[-1].upper() if raw else raw
    return value if ORCID_RE.fullmatch(value or "") else None


def normalize_uri(raw: Any) -> Optional[str]:
    """OpenAlex and Crossref: only the exact https://orcid.org/ form. None otherwise."""
    if not (isinstance(raw, str) and raw.startswith(ORCID_URI_PREFIX)):
        return None
    return normalize_attribute(raw[len(ORCID_URI_PREFIX):])


def dblp_assertions(text: str, role: str) -> tuple[list[Assertion], list[dict]]:
    """Every author or editor orcid attribute of every top-level record. Returns (assertions, unnormalizable)."""
    found: list[Assertion] = []
    bad: list[dict] = []
    lines = text.split("\n")
    index = 0
    while index < len(lines):
        start = RECORD_START_RE.match(lines[index])
        if not start:
            index += 1
            continue
        record_type = start.group(1)
        key_match = KEY_ATTR_RE.search(lines[index])
        key = key_match.group(1) if key_match else f"<line {index + 1}>"
        end_tag = f"</{record_type}>"
        body: list[tuple[int, str]] = []
        cursor = index
        while cursor < len(lines):
            body.append((cursor + 1, lines[cursor]))
            if end_tag in lines[cursor]:
                break
            cursor += 1
        dois = []
        for _number, line in body:
            for value in EE_RE.findall(line):
                value = value.strip()
                if value.startswith(DOI_URL_PREFIX):
                    dois.append(value[len(DOI_URL_PREFIX):].lower())
        distinct = sorted(set(dois))
        doi = distinct[0] if len(distinct) == 1 else None
        positions = {"author": 0, "editor": 0}
        for number, line in body:
            for element, attributes in PERSON_ELEMENT_RE.findall(line):
                position = positions[element]
                positions[element] += 1
                orcid = ORCID_ATTR_RE.search(attributes)
                if not orcid:
                    continue
                normalized = normalize_attribute(orcid.group(1))
                where = f"{key} {element}[{position}]"
                if normalized is None:
                    bad.append({"source": "dblp", "input": role, "line": number, "where": where})
                    continue
                found.append(Assertion(
                    normalized, "dblp", role, number, f"{record_type}[@key]/{element}[{position}]/@orcid", element,
                    position if element == "author" else None, doi, f"dblp:{key}", record_type, "attribute",
                    authenticated="not provided",
                ))
        index = cursor + 1
    return found, bad


def _strict_object(pairs: list) -> dict:
    result: dict = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"duplicate key {key!r}")
        result[key] = value
    return result


def _json_lines(text: str, role: str) -> list[tuple[int, str, Any]]:
    if not text.endswith("\n"):
        raise Refusal([f"{role}: the JSONL file does not end with LF"])
    rows = []
    for number, line in enumerate(text[:-1].split("\n"), start=1):
        try:
            rows.append((number, line, json.loads(line, object_pairs_hook=_strict_object)))
        except ValueError:
            raise Refusal([f"{role}: line {number} is not strict JSON"])
    return rows


def crossref_assertions(part: str, provenance: str) -> tuple[list[Assertion], list[dict], dict]:
    """Every $.author[i].ORCID of every kept Crossref record, bound to its provenance line's kept_line_sha256.

    Returns (assertions, unnormalizable, records by DOI). A record is DOI-joined when it is kept here."""
    kept: dict[str, dict] = {}
    for _number, _line, entry in _json_lines(provenance, "CROSSREF_PROVENANCE"):
        if isinstance(entry, dict) and entry.get("outcome") == "RECORD_KEPT":
            kept[str(entry.get("doi")).lower()] = entry
    found: list[Assertion] = []
    bad: list[dict] = []
    records: dict[str, dict] = {}
    for number, line, record in _json_lines(part, "CROSSREF_PART"):
        doi = record.get("DOI") if isinstance(record, dict) else None
        if not isinstance(doi, str):
            raise Refusal([f"CROSSREF_PART: line {number} has no string DOI"])
        doi = doi.lower()
        binding = kept.get(doi)
        if binding is None or binding.get("kept_line_sha256") != sha256_hex(line.encode("utf-8")):
            raise Refusal([f"CROSSREF_PART: line {number} is not bound to a RECORD_KEPT provenance line by kept_line_sha256"])
        authors = record.get("author") if isinstance(record.get("author"), list) else []
        carries = False
        for position, author in enumerate(authors):
            if not isinstance(author, dict) or "ORCID" not in author:
                continue
            carries = True
            normalized = normalize_uri(author["ORCID"])
            if normalized is None:
                bad.append({"source": "crossref", "input": "CROSSREF_PART", "line": number, "where": f"$.author[{position}].ORCID"})
                continue
            found.append(Assertion(
                normalized, "crossref", "CROSSREF_PART", number, f"$.author[{position}].ORCID", "author", position, doi, doi,
                None, "orcid_uri", authenticated=author.get("authenticated-orcid"), kept_line_sha256=binding["kept_line_sha256"],
            ))
        records[doi] = {"line": number, "carries_orcid": carries}
    return found, bad, records


def openalex_assertions(text: str) -> tuple[list[Assertion], list[dict]]:
    """Every $.authorships[i].author.orcid and $.authorships[i].author.observed_orcids[k] of every record."""
    found: list[Assertion] = []
    bad: list[dict] = []
    for number, _line, record in _json_lines(text, "OPENALEX"):
        doi_raw = record.get("doi") if isinstance(record, dict) else None
        doi = doi_raw[len(DOI_URL_PREFIX):].lower() if isinstance(doi_raw, str) and doi_raw.startswith(DOI_URL_PREFIX) else None
        for position, authorship in enumerate(record.get("authorships") or []):
            author = authorship.get("author") if isinstance(authorship, dict) else None
            if not isinstance(author, dict):
                continue
            author_key = author.get("id") if isinstance(author.get("id"), str) else f"openalex:{number}:{position}"
            values = []
            if author.get("orcid") is not None:
                values.append((f"$.authorships[{position}].author.orcid", author.get("orcid")))
            for k, value in enumerate(author.get("observed_orcids") or []):
                values.append((f"$.authorships[{position}].author.observed_orcids[{k}]", value))
            for path, value in values:
                normalized = normalize_uri(value)
                if normalized is None:
                    bad.append({"source": "openalex", "input": "OPENALEX", "line": number, "where": path})
                    continue
                found.append(Assertion(
                    normalized, "openalex", "OPENALEX", number, path, "author", position, doi, doi or f"openalex-line:{number}",
                    None, "orcid_uri", author_key=author_key,
                ))
    return found, bad


# ---------------------------------------------------------------------------------------------
# Exclusions, tiers and slots (03 section 3 rules 3 to 6)
# ---------------------------------------------------------------------------------------------


def is_non_cohort_value(orcid_id: str) -> bool:
    return orcid_id.startswith(FIXTURE_PREFIXES) or id_hash(orcid_id) in NON_COHORT_VALUE_SHA256


def select(repo_root: Path = REPO_ROOT) -> Selection:
    texts, hashes = load_inputs(repo_root)
    dblp, bad_dblp = [], []
    for role in ("S1", "S2"):
        found, bad = dblp_assertions(texts[role], role)
        dblp += found
        bad_dblp += bad
    crossref, bad_crossref, crossref_records = crossref_assertions(texts["CROSSREF_PART"], texts["CROSSREF_PROVENANCE"])
    openalex, bad_openalex = openalex_assertions(texts["OPENALEX"])
    assertions = dblp + crossref + openalex
    unnormalizable = len(bad_dblp) + len(bad_crossref) + len(bad_openalex)

    by_id: dict[str, list[Assertion]] = {}
    for item in assertions:
        by_id.setdefault(item.orcid_id, []).append(item)
    distinct = sorted(by_id)
    hashes_of = {orcid_id: id_hash(orcid_id) for orcid_id in distinct}
    if len(set(hashes_of.values())) != len(distinct):
        raise Refusal(["a SHA-256 collision between two distinct iDs"])

    # Conflicts at one work and position, across every source (author assertions on a single-DOI work).
    at_position: dict[tuple[str, int], set[str]] = {}
    for item in assertions:
        if item.role == "author" and item.doi is not None and item.position is not None:
            at_position.setdefault((item.doi, item.position), set()).add(item.orcid_id)
    conflicted = {orcid_id for ids in at_position.values() if len(ids) >= 2 for orcid_id in ids}
    # Two or more candidates for one author anywhere: one source author identity carrying two or more distinct iDs.
    per_author: dict[tuple[str, str], set[str]] = {}
    for item in assertions:
        if item.author_key is not None:
            per_author.setdefault((item.source, item.author_key), set()).add(item.orcid_id)
    multi = {orcid_id for ids in per_author.values() if len(ids) >= 2 for orcid_id in ids}

    excluded: dict[str, str] = {}
    tiers_of: dict[str, set[str]] = {}
    anchors: dict[str, Assertion] = {}
    for orcid_id in distinct:
        items = by_id[orcid_id]
        if is_non_cohort_value(orcid_id):
            excluded[orcid_id] = "NON_COHORT_VALUE"
            continue
        if not mod11_2_valid(orcid_id):
            excluded[orcid_id] = "CHECKSUM_INVALID"
            continue
        if orcid_id in multi:
            excluded[orcid_id] = "MULTI_CANDIDATE_AUTHOR"
            continue
        if orcid_id in conflicted:
            excluded[orcid_id] = "POSITION_CONFLICT"
            continue
        dblp_items = [item for item in items if item.source == "dblp"]
        if not dblp_items:
            excluded[orcid_id] = "NO_DBLP_ASSERTION"
            continue
        authors = [item for item in dblp_items if item.role == "author"]
        if not authors:
            excluded[orcid_id] = "EDITOR_ONLY"
            continue
        accepted = [item for item in authors if item.record_type not in NON_ACCEPTED_TYPES]
        if not accepted:
            excluded[orcid_id] = "NON_ACCEPTED_RECORD_TYPE"
            continue
        usable = [item for item in accepted if item.doi is not None]
        if not usable:
            excluded[orcid_id] = "NOT_EXACTLY_ONE_DOI"
            continue
        others = [item for item in items if item.source != "dblp"]
        tiers: set[str] = set()
        for anchor in usable:
            same_place = [item for item in others if item.doi == anchor.doi and item.position == anchor.position]
            sources = {item.source for item in same_place}
            if "crossref" in sources:
                tiers.add("T1")
            elif "openalex" in sources:
                tiers.add("T2")
            elif not others and anchor.doi in crossref_records:
                tiers.add("T3-B2" if crossref_records[anchor.doi]["carries_orcid"] else "T3-B")
            anchors.setdefault(orcid_id, anchor)
        if not tiers:
            excluded[orcid_id] = "NO_TIER"
        elif len(tiers) >= 2:
            excluded[orcid_id] = "TWO_TIERS"
        else:
            tiers_of[orcid_id] = tiers

    tier_members = {tier: sorted((orcid_id for orcid_id, tiers in tiers_of.items() if tier in tiers), key=lambda i: hashes_of[i]) for tier in TIERS}
    problems: list[str] = []
    members: list[str] = []
    slots: list[dict] = []
    for slot in SLOT_ORDER:
        tier = SLOT_TIERS[slot]
        if not tier_members.get(tier):
            problems.append(f"slot {slot}: tier {tier} is empty (no substitution across tiers)")
            continue
        chosen = tier_members[tier][0]  # the lowest full SHA-256
        anchor = anchors[chosen]
        members.append(chosen)
        slots.append({
            "slot": slot,
            "tier": tier,
            "id_sha256": hashes_of[chosen],
            "id_prefix": hashes_of[chosen][:HASH_PREFIX_LENGTH],
            "anchor_work": anchor.work,
            "anchor_doi": anchor.doi,
            "anchor_position": anchor.position,
            "assertions": [
                {"source": item.source, "input": item.input_role, "line": item.line, "path": item.path, "position": item.position,
                 "raw_form": item.raw_form, "authenticated": item.authenticated, "kept_line_sha256": item.kept_line_sha256}
                for item in by_id[chosen]
            ],
        })
    if len(set(members)) != len(members):
        problems.append("the two slots selected the same iD")
    if problems:
        raise Refusal(problems)
    if len(members) != COHORT_SIZE:
        raise Refusal([f"{len(members)} distinct iDs selected, not {COHORT_SIZE}"])
    digest = sha256_hex(cohort_text(members))
    funnel = {
        "assertions": len(assertions),
        "unnormalizable_strings": unnormalizable,
        "distinct_ids": len(distinct),
        "distinct_by_source": {
            source: len({item.orcid_id for item in assertions if item.source == source}) for source in ("dblp", "crossref", "openalex")
        },
        "excluded_by_reason": {reason: sum(1 for value in excluded.values() if value == reason) for reason in REASONS},
        "eligible": len(tiers_of),
        "tiers": {tier: len(tier_members[tier]) for tier in TIERS},
        "selected": len(members),
    }
    return Selection(members, slots, funnel, digest, hashes)


def verify(selection: Selection) -> None:
    """Rule 6: the independently recomputed digest must equal the ratified digest."""
    recomputed = sha256_hex(cohort_text(selection.members))
    if recomputed != selection.cohort_sha256 or recomputed != RATIFIED_COHORT_SHA256:
        raise Refusal([f"the recomputed cohort SHA-256 {recomputed} differs from the ratified {RATIFIED_COHORT_SHA256}"])


def recompute_and_verify(repo_root: Path = REPO_ROOT) -> Selection:
    """The capture script's pre-flight: recompute, verify, and return the selection (raw iDs stay in memory)."""
    selection = select(repo_root)
    verify(selection)
    return selection


def render_default(selection: Selection) -> list[str]:
    """The default output: the two digests only (MATCH is printed by main after verify)."""
    return [
        "ORCID WORKS-PILOT COHORT (offline recomputation). No socket, no name resolution, nothing under datasets/cache/ read or written.",
        f"Recomputed cohort SHA-256 {sha256_hex(cohort_text(selection.members))}",
        f"Ratified cohort SHA-256 {RATIFIED_COHORT_SHA256}",
    ]


def public_json(selection: Selection) -> dict:
    """--json: aggregate funnel counts, the digest and each slot's tier. No iD hash, work key, DOI, position or line number."""
    return {
        "funnel": selection.funnel,
        "cohort_sha256": selection.cohort_sha256,
        "slots": [{"slot": slot["slot"], "tier": slot["tier"]} for slot in selection.slots],
    }


def render_private(selection: Selection) -> list[str]:
    """--private-detail: for the human's terminal ONLY. Never paste this into Git, a gate log or a report unless D-8 names it."""
    funnel = selection.funnel
    lines = [
        "PRIVATE DETAIL: for the human's terminal only. These lines must not enter Git, a gate log or a report unless D-8 names them.",
        "Inputs (re-hashed against the manifest pins and the pins fixed in this script):",
    ]
    lines += [f"  {pin.role}: {pin.path} sha256 {selection.input_hashes.get(pin.role)}" for pin in INPUTS]
    lines.append(f"Not inputs (04 A-10): {', '.join(EXCLUDED_INPUTS)}")
    lines.append(
        f"Funnel: {funnel['assertions']} assertions ({funnel['unnormalizable_strings']} not normalizable); {funnel['distinct_ids']} distinct iDs "
        f"(by source: {', '.join(f'{k} {v}' for k, v in funnel['distinct_by_source'].items())}); {funnel['eligible']} eligible."
    )
    lines.append("Excluded by reason: " + ", ".join(f"{k} {v}" for k, v in funnel["excluded_by_reason"].items()))
    lines.append("Tiers: " + ", ".join(f"{k} {v}" for k, v in funnel["tiers"].items()))
    for slot in selection.slots:
        sources = sorted({item["source"] for item in slot["assertions"]})
        lines.append(
            f"Slot {slot['slot']} ({slot['tier']}): iD hash prefix {slot['id_prefix']}; work {slot['anchor_work']}; DOI {slot['anchor_doi']}; "
            f"position {slot['anchor_position']}; asserted by {', '.join(sources)}"
        )
    lines.append(f"Cohort: {len(selection.members)} iDs in request order A then B. Recomputed SHA-256 {sha256_hex(cohort_text(selection.members))}")
    lines.append(f"Ratified SHA-256 {RATIFIED_COHORT_SHA256}")
    return lines


def main(argv: Optional[list[str]] = None, *, repo_root: Path = REPO_ROOT) -> int:
    parser = argparse.ArgumentParser(description="Recompute the ORCID works-pilot cohort offline; hashes only.", allow_abbrev=False)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--json", action="store_true", help="aggregate funnel counts, the digest and slot tiers as JSON (no iD hash)")
    mode.add_argument("--private-detail", action="store_true",
                      help="per-slot detail (iD hash prefixes, work keys, DOIs): for the human's terminal ONLY, never for Git")
    try:
        args = parser.parse_args(argv)
    except SystemExit as exc:
        return EXIT_USAGE if exc.code else EXIT_OK
    try:
        selection = select(repo_root)
    except Refusal as exc:
        print("REFUSED: the cohort cannot be recomputed.", file=sys.stderr)
        for reason in exc.reasons:
            print(f"  - {reason}", file=sys.stderr)
        return EXIT_REFUSED
    problems: list[str] = []
    try:
        verify(selection)
    except Refusal as exc:
        problems = exc.reasons
    if args.json:
        print(json.dumps(dict(public_json(selection), match=not problems), sort_keys=True))
    else:
        print("\n".join(render_private(selection) if args.private_detail else render_default(selection)))
        if not problems:
            print("MATCH: the recomputed cohort SHA-256 equals the ratified digest.")
    if problems:
        print("REFUSED: " + "; ".join(problems), file=sys.stderr)
        return EXIT_REFUSED
    return EXIT_OK


if __name__ == "__main__":
    sys.exit(main())
