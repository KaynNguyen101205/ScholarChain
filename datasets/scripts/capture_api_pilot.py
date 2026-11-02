#!/usr/bin/env python3
"""Bounded Phase 3H live-API enrichment pilot: ONE batch, OpenAlex and Crossref only. ORCID is BLOCKED.

Default behaviour (no flags, or --dry-run) is a local plan: no network, no file written, no directory
created. It prints the allowlist, the planned requests, the bounds and the blocked ORCID state, and
the reasons execution would be refused.

Execution needs the flag --execute-capture and refuses BEFORE any network use or directory creation
unless every gate below is clear:
  - the policy file datasets/sampling-policy/api-pilot-2026-11-02.json parses and matches the constants
    in this script (hosts, endpoint templates, select lists, bounds, blocked ORCID);
  - the order record datasets/acquisition-orders/api-pilot-2026-11-02.yaml has order_status ISSUED,
    records the human work-order sha256 and the policy sha256, and both equal the files on disk and
    the constants here;
  - the DOI allowlist, re-derived from the registered DBLP subset (its sha256 checked against the
    manifest entry dblp-real-prefix-subset-v2), equals the policy allowlist and has at most 10 DOIs;
  - .gitignore ignores datasets/cache/, no component of the batch path is a link, the batch
    directory does not exist (it is created exclusively), and no earlier batch exists (ONE batch).

Bounds, enforced in code and not relaxable through the policy file:
  - hosts api.openalex.org and api.crossref.org over https only, certificate and host verification on;
  - at most 22 GET attempts in total (this batch plans 10), every attempt counted, failed ones included;
  - at most 1 MiB (1,048,576) response-body bytes per request and 22 MiB (23,068,672) cumulatively.
    The remaining allowance is computed BEFORE each read and read(n) asks for at most that much.
    These are APPLICATION-LEVEL body-byte bounds, not TCP or TLS traffic bounds, and they do not count
    headers, framing or transport overhead;
  - strictly sequential, at least 1.0 s between request starts, finite connect and read timeouts and a
    per-request deadline;
  - a body is refused (FORBIDDEN_OR_UNEXPECTED_FIELD, not stored, provider stopped) only for a forbidden key anywhere or a
    forbidden top-level key. A top-level key merely outside the select list is stored and recorded as unexpectedTopLevelKeys;
  - no redirect followed, no retry, no pagination, no snapshots, no annual files, no cookies, no
    credentials, no contact address, no ORCID request path.

The consumed state of the order is derived from the batch directory and its batch-record.json. The
order record is never edited after issuance. The network is reached only through an injectable
transport object.

Exit codes:
  0  dry-run plan printed, or the batch finished and batch-record.json was written
  2  usage error
  4  execution refused before any network use
  5  the batch failed after the first request, partial evidence kept

Run with -B:  python3 -B datasets/scripts/capture_api_pilot.py
Execute:      python3 -B datasets/scripts/capture_api_pilot.py --execute-capture
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import sys
import time
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Callable, Optional

import validate_manifest as vm

EXIT_OK = 0
EXIT_USAGE = 2
EXIT_REFUSED = 4
EXIT_FAILED = 5

BATCH_ID = "api-pilot-2026-11-02-b1"
ORDER_ID = "api-pilot-2026-11-02"
ORDER_PATH = "datasets/acquisition-orders/api-pilot-2026-11-02.yaml"
ORDER_SCHEMA = "api-pilot-order-v1"
POLICY_PATH = "datasets/sampling-policy/api-pilot-2026-11-02.json"
POLICY_VERSION = "api-pilot-policy-v1"
WORK_ORDER_PATH = "docs/agent-runs/phase-03/phase-3h-enrichment/00-work-order.txt"
WORK_ORDER_SHA256 = "16998bc9bdeeb537490add5ef4d97a3dc36b64988cd41e0fd0944d83a7c9d5fd"
MANIFEST_PATH = "datasets/dataset-manifest.yaml"
SUBSET_SAMPLE_ID = "dblp-real-prefix-subset-v2"
SUBSET_PATH = "datasets/samples/dblp-real/dblp-real-sample.xml"
SUBSET_MAX_BYTES = 65536
CACHE_ROOT = "datasets/cache/api-pilot/"
BATCH_DIR_REL = f"{CACHE_ROOT}{BATCH_ID}/"
GITIGNORE_RULES = ("/datasets/cache/", "datasets/cache/", "/datasets/cache", "datasets/cache")
TRANSPORT_FILENAME = "api_pilot_transport.py"

# Bounds. The code is the authority: the policy file must repeat exactly these values.
MAX_DOIS = 10
MAX_GET_ATTEMPTS = 22
PLANNED_GET_ATTEMPTS = 10
MAX_BODY_BYTES_PER_REQUEST = 1048576
MAX_CUMULATIVE_BODY_BYTES = 23068672
MIN_SECONDS_BETWEEN_STARTS = 1.0
CONNECT_TIMEOUT_SECONDS = 15.0
READ_TIMEOUT_SECONDS = 30.0
REQUEST_DEADLINE_SECONDS = 120.0
READ_CHUNK_BYTES = 65536

DOI_RE = re.compile(r"10\.\d{4,9}/\S+")
DOI_URL_RE = re.compile(r"https://doi\.org/(10\.\d{4,9}/\S+)")

REQUEST_HEADERS = {
    "Accept": "application/json",
    "Accept-Encoding": "identity",
    "User-Agent": "ScholarChain-course-project-metadata-pilot/1 (non-commercial university course project)",
}

OPENALEX = "openalex"
CROSSREF = "crossref"
PROVIDERS = (OPENALEX, CROSSREF)
HOSTS = {OPENALEX: "api.openalex.org", CROSSREF: "api.crossref.org"}
OPENALEX_SELECT = (
    "id", "doi", "title", "display_name", "type", "publication_year", "publication_date", "ids",
    "authorships", "primary_location", "primary_topic", "topics", "biblio", "created_date", "updated_date",
)
CROSSREF_SELECT = (
    "DOI", "title", "container-title", "author", "issued", "type", "published-print", "published-online",
    "created", "deposited", "indexed", "member", "prefix", "publisher", "ISSN", "ISBN", "is-referenced-by-count",
)
SELECTS = {OPENALEX: OPENALEX_SELECT, CROSSREF: CROSSREF_SELECT}
TEMPLATES = {
    OPENALEX: "https://api.openalex.org/works/doi:{doi}?select={select}",
    CROSSREF: "https://api.crossref.org/works?filter=doi:{doi}&rows=1&select={select}",
}
# Names that must never be requested and must never appear anywhere in a stored response.
FORBIDDEN_RESPONSE_KEYS = frozenset({
    "abstract", "abstract_inverted_index", "referenced_works", "related_works", "reference",
    "embedding", "embeddings", "full_text", "fulltext", "content_urls",
})
FORBIDDEN_REQUEST_NAMES = FORBIDDEN_RESPONSE_KEYS | {"locations", "link", "funder", "license"}

HEADER_EXACT = frozenset({"content-type", "content-length", "etag", "last-modified", "date", "retry-after"})
HEADER_PATTERN = re.compile(r"^x-rate-?limit(-|$)")
HEADER_VALUE_MAX = 512

OK_RECORDED = "OK_RECORDED"
NO_MATCH = "NO_MATCH"
STOP_OUTCOMES = frozenset({
    "HTTP_400", "HTTP_401", "HTTP_403", "HTTP_429", "HTTP_5XX", "HTTP_REDIRECT_NOT_FOLLOWED",
    "HTTP_UNEXPECTED_STATUS", "TIMEOUT", "NETWORK_ERROR", "BODY_LIMIT", "UNPARSEABLE_JSON",
    "FORBIDDEN_OR_UNEXPECTED_FIELD",
})
SKIPPED_PROVIDER_STOPPED = "SKIPPED_PROVIDER_STOPPED"
SKIPPED_ATTEMPT_CAP = "SKIPPED_ATTEMPT_CAP"
SKIPPED_BODY_ALLOWANCE_EXHAUSTED = "SKIPPED_BODY_ALLOWANCE_EXHAUSTED"
SKIPPED_BATCH_ABORTED = "SKIPPED_BATCH_ABORTED"

ORCID_BLOCKED_REASON = (
    "The documentation read for the work order did not confirm an exact anonymous, token-free public "
    "read endpoint or the applicable anonymous-access terms. A token needs credentials, which are "
    "forbidden, and no caching or storage clause was found. Documentation basis: "
    "docs/agent-runs/phase-03/phase-3h-enrichment/02-documentation-research.md, section ORCID."
)

STATEMENTS = (
    "live API captures, not a bulk release",
    "no release or snapshot attribution, because no provider snapshot was observed",
    "not DBLP-derived: only the DOI allowlist comes from the registered DBLP subset",
    "not corpus-wide yield and not representative of any provider",
    "application-level body-byte accounting, not TCP or TLS traffic accounting",
    "Crossref polite-pool mailto was not used and no contact address was sent",
    "ORCID is BLOCKED: no ORCID request path exists in this script and no ORCID request was made",
    "a DOI equality or an ORCID string recorded here is a source-record linkage observation, not a researcher-identity decision",
)


class Refusal(Exception):
    """Execution is refused before any network use. `.reasons` lists every problem found."""

    def __init__(self, reasons: list[str]):
        super().__init__("; ".join(reasons))
        self.reasons = reasons


@dataclass(frozen=True)
class PlannedRequest:
    seq: int
    provider: str
    doi: str
    url: str
    endpoint_template: str
    params: tuple  # sorted (name, value) pairs, decoded


# ---------------------------------------------------------------------------------------------
# Small helpers
# ---------------------------------------------------------------------------------------------


def _sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _is_int(value: Any) -> bool:
    return type(value) is int


def _utc(moment: datetime) -> str:
    return moment.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def _now() -> datetime:
    return datetime.now(timezone.utc)


def _regular_file_bytes(path: Path, max_bytes: Optional[int] = None) -> Optional[bytes]:
    try:
        if path.is_symlink() or not path.is_file():
            return None
        if max_bytes is not None and path.stat().st_size > max_bytes:
            return None
        return path.read_bytes()
    except OSError:
        return None


_UNRESERVED = frozenset("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_.-~")


def percent_encode(text: str, safe: str = "") -> str:
    """Percent-encode every UTF-8 byte except unreserved characters and the listed safe ones."""
    return "".join(
        char if (char in _UNRESERVED or char in safe) else "".join(f"%{byte:02X}" for byte in char.encode("utf-8"))
        for char in text
    )


def normalize_doi(value: Any) -> Optional[str]:
    """Lower-case a DOI and drop a resolver prefix. None for a non-string."""
    if not isinstance(value, str):
        return None
    text = value.strip().lower()
    for prefix in ("https://doi.org/", "http://doi.org/", "https://dx.doi.org/", "http://dx.doi.org/", "doi:"):
        if text.startswith(prefix):
            text = text[len(prefix):]
            break
    return text or None


# ---------------------------------------------------------------------------------------------
# Allowlist: re-derived from the registered subset at run time
# ---------------------------------------------------------------------------------------------


def extract_dois(xml_bytes: bytes) -> list[str]:
    """Direct <ee> children of the records, exact match of the DOI URL form, first-seen order, deduplicated."""
    if b"<!DOCTYPE" in xml_bytes or b"<!ENTITY" in xml_bytes:
        raise Refusal(["the subset file declares a DOCTYPE or entity, which is not accepted"])
    try:
        root = ET.fromstring(xml_bytes)
    except ET.ParseError as exc:
        raise Refusal([f"the subset file is not well-formed XML ({type(exc).__name__})"])
    found: list[str] = []
    for record in list(root):
        for child in list(record):
            if child.tag != "ee" or child.text is None:
                continue
            match = DOI_URL_RE.fullmatch(child.text)
            if match and match.group(1) not in found:
                found.append(match.group(1))
    return found


def derive_allowlist(repo_root: Path) -> list[str]:
    """Verify the registered subset file against the manifest entry, then extract its DOIs. Refuses on any doubt."""
    raw = _regular_file_bytes(repo_root / MANIFEST_PATH)
    if raw is None:
        raise Refusal(["the manifest is not a readable regular file"])
    try:
        doc = vm.load_yaml_strict(raw.decode("utf-8"))
    except (UnicodeDecodeError, vm.yaml.YAMLError):
        raise Refusal(["the manifest cannot be parsed"])
    entries = [
        item for item in (doc.get("real_samples") if isinstance(doc, dict) else None) or []
        if isinstance(item, dict) and item.get("sample_id") == SUBSET_SAMPLE_ID
    ]
    if len(entries) != 1:
        raise Refusal([f"the manifest must register exactly one real sample {SUBSET_SAMPLE_ID}"])
    entry = entries[0]
    if entry.get("path") != SUBSET_PATH:
        raise Refusal([f"the registered subset path is not {SUBSET_PATH}"])
    provenance = entry.get("provenance")
    expected = provenance.get("subset_sha256") if isinstance(provenance, dict) else None
    if not (isinstance(expected, str) and vm.SHA256_RE.match(expected)):
        raise Refusal(["the manifest entry has no valid subset_sha256"])
    data = _regular_file_bytes(repo_root / SUBSET_PATH, SUBSET_MAX_BYTES)
    if data is None:
        raise Refusal(["the registered subset file is missing, not a regular file, or larger than 64 KiB"])
    if _sha256(data) != expected:
        raise Refusal(["the subset file sha256 differs from the manifest entry"])
    dois = extract_dois(data)
    if len(dois) > MAX_DOIS:
        raise Refusal([f"the subset yields {len(dois)} DOIs, more than {MAX_DOIS}"])
    return dois


# ---------------------------------------------------------------------------------------------
# Policy and order
# ---------------------------------------------------------------------------------------------


def load_policy(repo_root: Path) -> tuple[dict, str]:
    """Return (policy, sha256 of the file bytes), or refuse. The policy must repeat the code constants exactly."""
    raw = _regular_file_bytes(repo_root / POLICY_PATH)
    if raw is None:
        raise Refusal(["the policy file is missing or not a regular file"])
    try:
        policy = json.loads(raw.decode("utf-8"))
    except (UnicodeDecodeError, ValueError):
        raise Refusal(["the policy file is not valid JSON"])
    problems: list[str] = []
    if not isinstance(policy, dict):
        raise Refusal(["the policy must be a JSON object"])

    def get(*path: str) -> Any:
        node: Any = policy
        for key in path:
            node = node.get(key) if isinstance(node, dict) else None
        return node

    expected = {
        ("policy_version",): POLICY_VERSION,
        ("batch_id",): BATCH_ID,
        ("order_id",): ORDER_ID,
        ("work_order", "path"): WORK_ORDER_PATH,
        ("work_order", "sha256"): WORK_ORDER_SHA256,
        ("input", "manifest_sample_id"): SUBSET_SAMPLE_ID,
        ("input", "source_path"): SUBSET_PATH,
        ("input", "max_dois"): MAX_DOIS,
        ("request", "headers"): REQUEST_HEADERS,
        ("bounds", "max_get_attempts"): MAX_GET_ATTEMPTS,
        ("bounds", "planned_get_attempts"): PLANNED_GET_ATTEMPTS,
        ("bounds", "max_body_bytes_per_request"): MAX_BODY_BYTES_PER_REQUEST,
        ("bounds", "max_cumulative_body_bytes"): MAX_CUMULATIVE_BODY_BYTES,
        ("bounds", "min_seconds_between_request_starts"): MIN_SECONDS_BETWEEN_STARTS,
        ("bounds", "connect_timeout_seconds"): CONNECT_TIMEOUT_SECONDS,
        ("bounds", "read_timeout_seconds"): READ_TIMEOUT_SECONDS,
        ("bounds", "request_deadline_seconds"): REQUEST_DEADLINE_SECONDS,
        ("bounds", "read_chunk_bytes"): READ_CHUNK_BYTES,
        ("bounds", "follow_redirects"): False,
        ("bounds", "retries"): 0,
        ("bounds", "pagination"): False,
        ("bounds", "sequential"): True,
        ("providers", "orcid", "state"): "BLOCKED",
        ("providers", "orcid", "implemented_request_path"): False,
        ("providers", "orcid", "planned_requests"): 0,
    }
    for provider in PROVIDERS:
        expected[("providers", provider, "host")] = HOSTS[provider]
        expected[("providers", provider, "endpoint_template")] = TEMPLATES[provider]
        expected[("providers", provider, "select")] = list(SELECTS[provider])
        expected[("providers", provider, "planned_requests")] = 5
    for path, value in expected.items():
        actual = get(*path)
        if actual != value or type(actual) is not type(value):
            problems.append("policy " + ".".join(path) + " does not equal the value fixed in the script")
    allowlist = get("input", "allowlist")
    if not (isinstance(allowlist, list) and allowlist and all(isinstance(d, str) and DOI_RE.fullmatch(d) for d in allowlist)):
        problems.append("policy input.allowlist must be a non-empty list of DOI strings")
    elif len(allowlist) > MAX_DOIS or len(set(allowlist)) != len(allowlist):
        problems.append(f"policy input.allowlist must be unique and at most {MAX_DOIS}")
    names = {name for provider in PROVIDERS for name in SELECTS[provider]}
    if names & FORBIDDEN_REQUEST_NAMES:
        problems.append("a select list names a forbidden field")
    if problems:
        raise Refusal(problems)
    return policy, _sha256(raw)


def load_order(repo_root: Path, policy_sha256: str) -> list[str]:
    """Return the list of problems with the order record. An empty list means it is a valid ISSUED order."""
    path = repo_root / ORDER_PATH
    raw = _regular_file_bytes(path)
    if raw is None:
        return ["the order record is missing or not a regular file"]
    try:
        doc = vm.load_yaml_strict(raw.decode("utf-8"))
    except (UnicodeDecodeError, vm.yaml.YAMLError):
        return ["the order record cannot be parsed"]
    if not isinstance(doc, dict):
        return ["the order record must be a mapping"]
    problems: list[str] = []
    for key, value in (
        ("order_schema_version", ORDER_SCHEMA),
        ("order_id", ORDER_ID),
        ("batch_id", BATCH_ID),
        ("mode", "live_api"),
        ("issued_by", "human"),
        ("order_status", "ISSUED"),
    ):
        if doc.get(key) != value:
            problems.append(f"order {key} must be {value!r}")
    evidence = doc.get("authorization_evidence")
    if not (isinstance(evidence, dict) and evidence.get("path") == WORK_ORDER_PATH):
        problems.append("order authorization_evidence.path must be the Phase 3H work order")
    elif evidence.get("sha256") != WORK_ORDER_SHA256:
        problems.append("order authorization_evidence.sha256 is not the recorded work-order hash")
    policy = doc.get("policy")
    if not (isinstance(policy, dict) and policy.get("path") == POLICY_PATH):
        problems.append("order policy.path must be the pilot policy file")
    elif policy.get("sha256") != policy_sha256:
        problems.append("order policy.sha256 does not equal the policy file on disk")
    actual = _regular_file_bytes(repo_root / WORK_ORDER_PATH)
    if actual is None:
        problems.append("the work-order file is missing")
    elif _sha256(actual) != WORK_ORDER_SHA256:
        problems.append("the work-order file on disk does not hash to the recorded work-order sha256")
    return problems


def order_state(repo_root: Path) -> str:
    """Derived, never stored: the order is consumed once its batch directory exists."""
    batch = repo_root / BATCH_DIR_REL
    if not os.path.lexists(batch):
        return "ISSUED_UNUSED (no batch directory)"
    if os.path.lexists(batch / "batch-record.json"):
        return "CONSUMED (batch-record.json present)"
    return "CONSUMED_INTERRUPTED (batch directory without batch-record.json)"


# ---------------------------------------------------------------------------------------------
# Requests
# ---------------------------------------------------------------------------------------------


def build_request(provider: str, doi: str, seq: int = 0) -> PlannedRequest:
    """The one place a request URL is built. There is no ORCID form and no other provider."""
    if provider not in PROVIDERS:
        if isinstance(provider, str) and provider.lower() == "orcid":
            raise Refusal(["ORCID is BLOCKED: no ORCID request is built or sent"])
        raise Refusal([f"provider {provider!r} is not one of {list(PROVIDERS)}"])
    if not (isinstance(doi, str) and DOI_RE.fullmatch(doi)):
        raise Refusal(["the DOI does not match the validated DOI pattern"])
    encoded = percent_encode(doi, "/()")
    select = ",".join(SELECTS[provider])
    if provider == OPENALEX:
        params = (("select", select),)
        url = f"https://{HOSTS[OPENALEX]}/works/doi:{encoded}?select={select}"
    else:
        params = (("filter", f"doi:{doi}"), ("rows", "1"), ("select", select))
        url = f"https://{HOSTS[CROSSREF]}/works?filter=doi:{encoded}&rows=1&select={select}"
    return PlannedRequest(seq, provider, doi, url, TEMPLATES[provider], params)


def make_plan(allowlist: list[str]) -> list[PlannedRequest]:
    """OpenAlex for every DOI, then Crossref for every DOI, in allowlist order."""
    plan: list[PlannedRequest] = []
    for provider in PROVIDERS:
        for doi in allowlist:
            plan.append(build_request(provider, doi, len(plan) + 1))
    return plan


def validate_plan(plan: list, allowlist: list[str]) -> None:
    """Refuse any request that is not exactly what build_request makes for an allowlisted DOI."""
    if len(plan) > MAX_GET_ATTEMPTS:
        raise Refusal([f"the plan has {len(plan)} requests, more than {MAX_GET_ATTEMPTS}"])
    for index, item in enumerate(plan, start=1):
        if not isinstance(item, PlannedRequest):
            raise Refusal([f"plan item {index} is not a planned request"])
        built = build_request(item.provider, item.doi, item.seq)
        if item.doi not in allowlist:
            raise Refusal([f"plan item {index} names a DOI outside the allowlist"])
        if item != built or item.seq != index:
            raise Refusal([f"plan item {index} differs from the fixed request form"])


def retained_headers(headers: Any) -> dict[str, str]:
    """Whitelist only. Never set-cookie or authorization, and nothing else."""
    kept: dict[str, str] = {}
    if not isinstance(headers, dict):
        return kept
    for name, value in headers.items():
        lowered = str(name).lower()
        if (lowered in HEADER_EXACT or HEADER_PATTERN.match(lowered)) and isinstance(value, str):
            kept[lowered] = value[:HEADER_VALUE_MAX]
    return dict(sorted(kept.items()))


# ---------------------------------------------------------------------------------------------
# Response inspection (pure functions)
# ---------------------------------------------------------------------------------------------


def _walk_keys(node: Any, found: set[str], depth: int = 0) -> None:
    if depth > 200:
        raise RecursionError("response nesting is too deep")
    if isinstance(node, dict):
        for key, child in node.items():
            if isinstance(key, str) and key.lower() in FORBIDDEN_RESPONSE_KEYS:
                found.add(key)
            _walk_keys(child, found, depth + 1)
    elif isinstance(node, list):
        for child in node:
            _walk_keys(child, found, depth + 1)


def _no_constant(name: str) -> Any:
    raise ValueError(f"non-finite JSON constant {name}")


def parse_json(body: bytes) -> Any:
    return json.loads(body.decode("utf-8"), parse_constant=_no_constant)


def _str_or_none(value: Any) -> Optional[str]:
    return value if isinstance(value, str) else None


def _orcid_strings(people: Any, getter: Callable[[Any], Any]) -> list[str]:
    """The ORCID strings present, verbatim, in first-seen order. No validation and no claim about identity."""
    strings: list[str] = []
    if isinstance(people, list):
        for person in people[:5000]:
            value = getter(person)
            if isinstance(value, str) and value and value not in strings:
                strings.append(value)
    return strings


def _split_top_level(keys: list[str], select: tuple) -> tuple[list[str], list[str]]:
    """Return (forbidden top-level keys, unexpected but harmless top-level keys).

    A body is refused only for a key in FORBIDDEN_RESPONSE_KEYS anywhere (checked by _walk_keys) or a top-level
    key named in FORBIDDEN_REQUEST_NAMES. A top-level key that is merely outside the select list, such as a
    provider-added companion field, is kept and reported for a human.
    """
    forbidden = [key for key in keys if key.lower() in FORBIDDEN_REQUEST_NAMES]
    unexpected = [key for key in keys if key not in select and key not in forbidden]
    return forbidden, unexpected


def inspect_openalex(doc: Any, doi: str) -> dict:
    """Return outcome, detail, observed schema, source-update fields and the linkage observation."""
    if not isinstance(doc, dict):
        return {"outcome": "UNPARSEABLE_JSON", "detail": "top level is not an object"}
    keys = sorted(str(key) for key in doc)
    found: set[str] = set()
    _walk_keys(doc, found)
    forbidden_top, unexpected = _split_top_level(keys, OPENALEX_SELECT)
    if found or forbidden_top:
        return {"outcome": "FORBIDDEN_OR_UNEXPECTED_FIELD", "detail": "a forbidden field is present, so the body is not stored", "offendingKeys": sorted(found | set(forbidden_top))}
    authorships = doc.get("authorships")
    return {
        "outcome": OK_RECORDED,
        "detail": "",
        "observedSchema": {"topLevelKeys": keys, "unexpectedTopLevelKeys": unexpected},
        "sourceUpdated": {"updated_date": _str_or_none(doc.get("updated_date")), "created_date": _str_or_none(doc.get("created_date"))},
        "linkageObservation": {
            "returnedDoi": _str_or_none(doc.get("doi")),
            "doiEqualsRequest": normalize_doi(doc.get("doi")) == normalize_doi(doi),
            "authorOrcidStrings": _orcid_strings(
                authorships, lambda a: (a.get("author") or {}).get("orcid") if isinstance(a, dict) and isinstance(a.get("author"), dict) else None
            ),
        },
    }


def inspect_crossref(doc: Any, doi: str) -> dict:
    if not isinstance(doc, dict) or not isinstance(doc.get("message"), dict) or not isinstance(doc["message"].get("items"), list):
        return {"outcome": "UNPARSEABLE_JSON", "detail": "not a Crossref work-list envelope"}
    message = doc["message"]
    observed = {
        "status": _str_or_none(doc.get("status")),
        "message-type": _str_or_none(doc.get("message-type")),
        "message-version": _str_or_none(doc.get("message-version")),
        "total-results": message.get("total-results") if _is_int(message.get("total-results")) else None,
    }
    if doc.get("status") != "ok":
        return {"outcome": "UNPARSEABLE_JSON", "detail": "envelope status is not ok", "observedSchema": observed}
    found: set[str] = set()
    _walk_keys(doc, found)
    items = message["items"]
    if len(items) > 1 or any(not isinstance(item, dict) for item in items):
        return {"outcome": "UNPARSEABLE_JSON", "detail": "unexpected item structure for rows=1", "observedSchema": observed}
    item_keys = sorted(str(key) for key in items[0]) if items else []
    forbidden_top, unexpected = _split_top_level(item_keys, CROSSREF_SELECT)
    if found or forbidden_top:
        return {"outcome": "FORBIDDEN_OR_UNEXPECTED_FIELD", "detail": "a forbidden field is present, so the body is not stored", "observedSchema": observed, "offendingKeys": sorted(found | set(forbidden_top))}
    observed["unexpectedTopLevelKeys"] = unexpected
    if not items:
        return {
            "outcome": NO_MATCH,
            "detail": "HTTP 200 with zero items for the exact DOI",
            "observedSchema": observed,
            "sourceUpdated": {},
            "linkageObservation": {"returnedDoi": None, "doiEqualsRequest": None, "authorOrcidStrings": []},
        }
    item = items[0]
    observed["itemKeys"] = item_keys
    return {
        "outcome": OK_RECORDED,
        "detail": "",
        "observedSchema": observed,
        "sourceUpdated": {name: item.get(name) for name in ("indexed", "deposited", "created") if name in item},
        "linkageObservation": {
            "returnedDoi": _str_or_none(item.get("DOI")),
            "doiEqualsRequest": normalize_doi(item.get("DOI")) == normalize_doi(doi),
            "authorOrcidStrings": _orcid_strings(item.get("author"), lambda a: a.get("ORCID") if isinstance(a, dict) else None),
        },
    }


INSPECTORS = {OPENALEX: inspect_openalex, CROSSREF: inspect_crossref}


# ---------------------------------------------------------------------------------------------
# The capture
# ---------------------------------------------------------------------------------------------


class _Limit(Exception):
    """The body would exceed an allowance."""


class _Truncated(Exception):
    """The body ended before its declared Content-Length."""


def _is_timeout(exc: BaseException) -> bool:
    return isinstance(exc, TimeoutError) or "timed out" in str(exc).lower()


class Capture:
    """Run a validated plan over an injected transport and write requests.jsonl in the batch directory.

    Sequential, no retry, no redirect, no pagination. A provider-stopping outcome skips that
    provider's remaining requests and never switches route.
    """

    def __init__(
        self,
        plan: list[PlannedRequest],
        allowlist: list[str],
        transport: Any,
        batch_dir: Path,
        batch_id: str = BATCH_ID,
        clock: Callable[[], float] = time.monotonic,
        sleeper: Callable[[float], None] = time.sleep,
        now: Callable[[], datetime] = _now,
    ):
        validate_plan(plan, allowlist)
        self.plan, self.transport, self.batch_dir, self.batch_id = plan, transport, batch_dir, batch_id
        self.clock, self.sleeper, self.now = clock, sleeper, now
        self.attempts = 0
        self.cumulative = 0
        self.last_start: Optional[float] = None
        self.stopped: dict[str, Optional[dict]] = {provider: None for provider in PROVIDERS}
        self.records: list[dict] = []
        self.starts: list[float] = []
        self.failure: Optional[str] = None

    # Output.

    def _emit(self, record: dict) -> None:
        self.records.append(record)
        line = json.dumps(record, sort_keys=True, separators=(",", ":"), ensure_ascii=True) + "\n"
        with open(self.batch_dir / "requests.jsonl", "ab") as handle:
            handle.write(line.encode("ascii"))
            handle.flush()
            os.fsync(handle.fileno())

    def _base(self, request: PlannedRequest) -> dict:
        return {
            "captureBatchId": self.batch_id,
            "seq": request.seq,
            "acquisitionMode": "LIVE_API",
            "provider": request.provider,
            "requestDoi": request.doi,
            "endpointTemplate": request.endpoint_template,
            "url": request.url,
            "requestParams": dict(request.params),
            "attempted": False,
            "retrievedAt": None,
            "httpStatus": None,
            "bodyRead": False,
            "bodyBytesCounted": 0,
            "rawBodyByteLength": None,
            "rawBodySha256": None,
            "bodyStored": False,
            "bodyFile": None,
            "responseHeaders": {},
            "outcome": None,
            "outcomeDetail": "",
            "observedSchema": None,
            "sourceUpdated": None,
            "linkageObservation": None,
        }

    def _skip(self, request: PlannedRequest, outcome: str) -> None:
        record = self._base(request)
        record["outcome"] = outcome
        self._emit(record)

    # Run.

    def run(self) -> None:
        try:
            for index, request in enumerate(self.plan):
                if self.stopped[request.provider] is not None:
                    self._skip(request, SKIPPED_PROVIDER_STOPPED)
                elif self.attempts >= MAX_GET_ATTEMPTS:
                    self._skip(request, SKIPPED_ATTEMPT_CAP)
                elif self.cumulative >= MAX_CUMULATIVE_BODY_BYTES:
                    self._skip(request, SKIPPED_BODY_ALLOWANCE_EXHAUSTED)
                else:
                    self._attempt(request)
        except Exception as exc:  # a programming error: keep the evidence, mark the rest unattempted
            self.failure = type(exc).__name__
            for request in self.plan[len(self.records):]:
                self._skip(request, SKIPPED_BATCH_ABORTED)

    def _space(self) -> None:
        if self.last_start is None:
            return
        for _ in range(3):  # bounded: a sleeper that returns early is asked again, never forever
            wait = MIN_SECONDS_BETWEEN_STARTS - (self.clock() - self.last_start)
            if wait <= 0:
                break
            self.sleeper(wait)

    def _attempt(self, request: PlannedRequest) -> None:
        self._space()
        self.attempts += 1
        started = self.clock()
        self.last_start = started
        self.starts.append(started)
        record = self._base(request)
        record["attempted"] = True
        record["retrievedAt"] = _utc(self.now())
        self._exchange(record, request, started)

    def _exchange(self, record: dict, request: PlannedRequest, started: float) -> None:
        response = None
        try:
            try:
                response = self.transport.request("GET", request.url, dict(REQUEST_HEADERS), CONNECT_TIMEOUT_SECONDS, READ_TIMEOUT_SECONDS)
            except OSError as exc:
                self._finish(record, request, "TIMEOUT" if _is_timeout(exc) else "NETWORK_ERROR", type(exc).__name__)
                return
            status = response.status
            record["httpStatus"] = status if _is_int(status) else None
            record["responseHeaders"] = retained_headers(getattr(response, "headers", {}))
            if not _is_int(status):
                self._finish(record, request, "HTTP_UNEXPECTED_STATUS", "non-integer status")
            elif 300 <= status < 400:
                self._finish(record, request, "HTTP_REDIRECT_NOT_FOLLOWED", f"HTTP {status}; no redirect is followed")
            elif status == 200 or (request.provider == OPENALEX and status == 404):
                self._handle_body(record, request, response, started)
            elif status in (400, 401, 403, 429):
                self._finish(record, request, f"HTTP_{status}", "body not read")
            elif 500 <= status <= 599:
                self._finish(record, request, "HTTP_5XX", f"HTTP {status}; body not read")
            else:
                self._finish(record, request, "HTTP_UNEXPECTED_STATUS", f"HTTP {status}; body not read")
        finally:
            if response is not None:
                try:
                    response.close()
                except OSError:
                    pass

    def _handle_body(self, record: dict, request: PlannedRequest, response: Any, started: float) -> None:
        record["bodyRead"] = True
        counted_before = self.cumulative
        try:
            body = self._read_body(response, started)
        except _Limit as exc:
            record["bodyBytesCounted"] = self.cumulative - counted_before
            self._finish(record, request, "BODY_LIMIT", str(exc))
            return
        except _Truncated:
            record["bodyBytesCounted"] = self.cumulative - counted_before
            self._finish(record, request, "NETWORK_ERROR", "TRUNCATED_BODY")
            return
        except OSError as exc:
            partial = getattr(exc, "partial", b"")
            if isinstance(partial, (bytes, bytearray)):
                self.cumulative += len(partial)  # bytes the failed read delivered, never counted before
            record["bodyBytesCounted"] = self.cumulative - counted_before
            if getattr(exc, "oversized", False):
                self._finish(record, request, "BODY_LIMIT", "the transport returned more bytes than requested")
            else:
                self._finish(record, request, "TIMEOUT" if _is_timeout(exc) else "NETWORK_ERROR", type(exc).__name__)
            return
        record["bodyBytesCounted"] = self.cumulative - counted_before
        record["rawBodyByteLength"] = len(body)
        record["rawBodySha256"] = _sha256(body)
        if response.status == 404:
            record["outcomeDetail"] = "HTTP 404 for the exact DOI"
            record["observedSchema"] = {"note": "404 body kept as evidence, not parsed"}
            self._store(record, request, body)
            self._finish(record, request, NO_MATCH, "HTTP 404 for the exact DOI")
            return
        try:
            doc = parse_json(body)
        except (UnicodeDecodeError, ValueError, RecursionError):
            self._finish(record, request, "UNPARSEABLE_JSON", "body is not valid UTF-8 JSON")
            return
        try:
            verdict = INSPECTORS[request.provider](doc, request.doi)
        except RecursionError:
            self._finish(record, request, "UNPARSEABLE_JSON", "response nesting is too deep")
            return
        for name in ("observedSchema", "sourceUpdated", "linkageObservation", "offendingKeys"):
            if name in verdict:
                record[name] = verdict[name]
        if verdict["outcome"] in (OK_RECORDED, NO_MATCH):
            self._store(record, request, body)
        self._finish(record, request, verdict["outcome"], verdict.get("detail", ""))

    def _read_body(self, response: Any, started: float) -> bytes:
        """Read within the allowance. The allowance is computed BEFORE each read and read(n) never asks for more."""
        declared = None
        length = getattr(response, "headers", {}).get("content-length") if isinstance(getattr(response, "headers", None), dict) else None
        if isinstance(length, str) and length.strip().isdigit():
            declared = int(length.strip())
        allowance = min(MAX_BODY_BYTES_PER_REQUEST, MAX_CUMULATIVE_BODY_BYTES - self.cumulative)
        if declared is not None and declared > allowance:
            raise _Limit("declared Content-Length exceeds the remaining allowance, nothing was read")
        chunks: list[bytes] = []
        taken = 0
        while True:
            if self.clock() - started > REQUEST_DEADLINE_SECONDS:
                raise TimeoutError("per-request deadline exceeded")
            n = min(READ_CHUNK_BYTES, allowance - taken)
            if n <= 0:
                if declared is not None and declared == taken:
                    break
                raise _Limit("the body fills the allowance and its end is not known, so it is treated as over the limit")
            data = response.read(n)
            if len(data) > n:
                self.cumulative += len(data)
                raise _Limit("the transport returned more bytes than requested")
            if not data:
                if declared is not None and declared != taken:
                    raise _Truncated("the body ended before its declared Content-Length")
                break
            taken += len(data)
            self.cumulative += len(data)
            chunks.append(bytes(data))
        return b"".join(chunks)

    def _store(self, record: dict, request: PlannedRequest, body: bytes) -> None:
        name = f"{request.seq:02d}-{request.provider}.body"
        with open(self.batch_dir / name, "xb") as handle:
            handle.write(body)
            handle.flush()
            os.fsync(handle.fileno())
        record["bodyStored"] = True
        record["bodyFile"] = name

    def _finish(self, record: dict, request: PlannedRequest, outcome: str, detail: str) -> None:
        record["outcome"] = outcome
        if detail:
            record["outcomeDetail"] = detail
        if outcome in STOP_OUTCOMES:
            self.stopped[request.provider] = {"outcome": outcome, "seq": request.seq}
        self._emit(record)


# ---------------------------------------------------------------------------------------------
# Batch record
# ---------------------------------------------------------------------------------------------


def provider_status(capture: Capture) -> dict:
    status: dict[str, dict] = {}
    for provider in PROVIDERS:
        rows = [r for r in capture.records if r["provider"] == provider]
        stop = capture.stopped[provider]
        status[provider] = {
            "state": "STOPPED" if stop else "COMPLETE",
            "stoppedBy": stop,
            "planned": len(rows),
            "attempted": sum(1 for r in rows if r["attempted"]),
            "okRecorded": sum(1 for r in rows if r["outcome"] == OK_RECORDED),
            "noMatch": sum(1 for r in rows if r["outcome"] == NO_MATCH),
            "skipped": sum(1 for r in rows if str(r["outcome"]).startswith("SKIPPED_")),
            "unexpectedTopLevelKeys": sorted({k for r in rows for k in ((r["observedSchema"] or {}).get("unexpectedTopLevelKeys") or [])}),
            "access": "keyless basic use" if provider == OPENALEX else "public pool, no mailto, no token",
        }
    status["orcid"] = {"state": "BLOCKED", "reason": ORCID_BLOCKED_REASON, "planned": 0, "attempted": 0}
    return status


def _batch_notes(capture: Capture) -> list[str]:
    notes = []
    for provider, item in provider_status(capture).items():
        keys = item.get("unexpectedTopLevelKeys")
        if keys:
            notes.append(
                f"{provider}: top-level keys outside the select list were returned and the bodies were stored (not forbidden): {', '.join(keys)}"
            )
    return notes


def build_batch_record(
    capture: Capture, allowlist: list[str], hashes: dict, started_at: str, finished_at: str
) -> dict:
    jsonl = (capture.batch_dir / "requests.jsonl").read_bytes() if (capture.batch_dir / "requests.jsonl").exists() else b""
    return {
        "recordType": "api-pilot-batch-record-v1",
        "captureBatchId": capture.batch_id,
        "orderId": ORDER_ID,
        "orderPath": ORDER_PATH,
        "workOrder": {"path": WORK_ORDER_PATH, "sha256": WORK_ORDER_SHA256},
        "scriptSha256": hashes["script"],
        "policyPath": POLICY_PATH,
        "policySha256": hashes["policy"],
        "transportModuleSha256": hashes["transport"],
        "policyVersion": POLICY_VERSION,
        "startedAt": started_at,
        "finishedAt": finished_at,
        "status": "FAILED_INTERNAL" if capture.failure else "COMPLETE",
        "failure": capture.failure,
        "allowlist": list(allowlist),
        "bounds": {
            "maxGetAttempts": MAX_GET_ATTEMPTS,
            "plannedGetAttempts": PLANNED_GET_ATTEMPTS,
            "maxBodyBytesPerRequest": MAX_BODY_BYTES_PER_REQUEST,
            "maxCumulativeBodyBytes": MAX_CUMULATIVE_BODY_BYTES,
            "minSecondsBetweenRequestStarts": MIN_SECONDS_BETWEEN_STARTS,
            "connectTimeoutSeconds": CONNECT_TIMEOUT_SECONDS,
            "readTimeoutSeconds": READ_TIMEOUT_SECONDS,
            "requestDeadlineSeconds": REQUEST_DEADLINE_SECONDS,
            "unit": "application-level HTTP body bytes returned by read(n) calls, not TCP or TLS traffic",
        },
        "consumed": {
            "getAttempts": capture.attempts,
            "cumulativeBodyBytes": capture.cumulative,
            "requestsListed": len(capture.records),
        },
        "providerStatus": provider_status(capture),
        "requestHeadersSent": dict(REQUEST_HEADERS),
        "politePoolMailtoUsed": False,
        "requestsJsonl": {"file": "requests.jsonl", "sha256": _sha256(jsonl), "lines": len(capture.records)},
        "bodyFiles": [
            {"file": r["bodyFile"], "bytes": r["rawBodyByteLength"], "sha256": r["rawBodySha256"]}
            for r in capture.records
            if r["bodyStored"]
        ],
        "statements": list(STATEMENTS),
        "notes": _batch_notes(capture),
    }


# ---------------------------------------------------------------------------------------------
# Gates, plan printing, entry point
# ---------------------------------------------------------------------------------------------


def _ignore_rule_present(repo_root: Path) -> bool:
    raw = _regular_file_bytes(repo_root / ".gitignore")
    if raw is None:
        return False
    return any(line.strip() in GITIGNORE_RULES for line in raw.decode("utf-8", "replace").splitlines())


def _batch_path_problems(repo_root: Path) -> list[str]:
    problems: list[str] = []
    problem = vm.local_cache_path_problem(BATCH_DIR_REL)
    if problem:
        return [f"batch path: {problem}"]
    current = repo_root
    for part in BATCH_DIR_REL[:-1].split("/"):
        current = current / part
        if current.is_symlink():
            problems.append(f"batch path component {part} is a symbolic link")
        elif os.path.lexists(current) and not current.is_dir():
            problems.append(f"batch path component {part} is not a directory")
    if os.path.lexists(repo_root / BATCH_DIR_REL):
        problems.append("the batch directory already exists: the order is consumed (ONE batch), nothing is overwritten")
    root = repo_root / CACHE_ROOT
    if root.is_dir() and not root.is_symlink():
        try:
            if any(root.iterdir()):
                problems.append("a batch result already exists under datasets/cache/api-pilot/ (ONE batch)")
        except OSError:
            problems.append("datasets/cache/api-pilot/ cannot be listed")
    return problems


def evaluate_gates(repo_root: Path, script_path: Path) -> dict:
    reasons: list[str] = []
    gates: dict[str, Any] = {"policy": None, "policy_sha256": None, "allowlist": None, "reasons": reasons, "hashes": None}
    try:
        gates["policy"], gates["policy_sha256"] = load_policy(repo_root)
    except Refusal as exc:
        reasons += exc.reasons
    try:
        gates["allowlist"] = derive_allowlist(repo_root)
    except Refusal as exc:
        reasons += exc.reasons
    if gates["policy"] and gates["allowlist"] is not None:
        if gates["allowlist"] != gates["policy"]["input"]["allowlist"]:
            reasons.append("the DOIs derived from the registered subset differ from the policy allowlist")
    if gates["policy_sha256"]:
        reasons += load_order(repo_root, gates["policy_sha256"])
    else:
        reasons.append("the order cannot be checked without a valid policy")
    if not _ignore_rule_present(repo_root):
        reasons.append(".gitignore does not ignore datasets/cache/")
    reasons += _batch_path_problems(repo_root)
    script_bytes = _regular_file_bytes(script_path)
    transport_bytes = _regular_file_bytes(script_path.with_name(TRANSPORT_FILENAME))
    if script_bytes is None or transport_bytes is None:
        reasons.append("the script or its transport module cannot be read, so their hashes cannot be recorded")
    elif gates["policy_sha256"]:
        gates["hashes"] = {"script": _sha256(script_bytes), "transport": _sha256(transport_bytes), "policy": gates["policy_sha256"]}
    return gates


def render_plan(repo_root: Path, gates: dict, executing: bool) -> list[str]:
    lines = [
        "API PILOT " + ("EXECUTION REQUESTED" if executing else "DRY RUN") + ". No network request is made by this step.",
        f"Batch: {BATCH_ID} (order {ORDER_ID}), ignored cache {BATCH_DIR_REL}",
        f"Derived order state: {order_state(repo_root)}",
        f"Providers: {HOSTS[OPENALEX]} (OpenAlex, keyless) and {HOSTS[CROSSREF]} (Crossref, public pool, no mailto). ORCID: BLOCKED, no request path exists.",
        f"Bounds: at most {MAX_GET_ATTEMPTS} GET attempts (planned {PLANNED_GET_ATTEMPTS}), {MAX_BODY_BYTES_PER_REQUEST} body bytes per request, "
        f"{MAX_CUMULATIVE_BODY_BYTES} cumulative (application-level, not TCP or TLS traffic), sequential, "
        f">= {MIN_SECONDS_BETWEEN_STARTS} s between starts, connect timeout {CONNECT_TIMEOUT_SECONDS} s, read timeout {READ_TIMEOUT_SECONDS} s, "
        "https with verification, no redirect, no retry, no pagination.",
    ]
    allowlist = gates["allowlist"]
    if allowlist is None:
        lines.append("Allowlist: could not be derived.")
    else:
        lines.append(f"Allowlist ({len(allowlist)} DOIs, re-derived from the registered subset): " + ", ".join(allowlist))
        try:
            for request in make_plan(allowlist):
                lines.append(f"  {request.seq:02d} GET {request.url}")
        except Refusal as exc:
            lines += [f"  plan refused: {reason}" for reason in exc.reasons]
    if gates["reasons"]:
        lines.append("Execution would be REFUSED before any network use, because:")
        lines += [f"  - {reason}" for reason in gates["reasons"]]
    else:
        lines.append("All gates are clear.")
    return lines


def build_real_transport() -> Any:
    """The only place the real transport is built. Reached only after every gate passed."""
    import api_pilot_transport

    return api_pilot_transport.HttpsTransport()


def execute(
    repo_root: Path,
    gates: dict,
    transport_factory: Optional[Callable[[], Any]],
    clock: Callable[[], float],
    sleeper: Callable[[float], None],
    now: Callable[[], datetime],
) -> int:
    allowlist = gates["allowlist"]
    plan = make_plan(allowlist)
    validate_plan(plan, allowlist)
    batch_dir = repo_root / BATCH_DIR_REL
    os.makedirs(repo_root / CACHE_ROOT, exist_ok=True)
    os.mkdir(batch_dir)  # create-exclusive: raises FileExistsError if the batch directory appeared meanwhile
    transport = (transport_factory or build_real_transport)()
    started_at = _utc(now())
    capture = Capture(plan, allowlist, transport, batch_dir, BATCH_ID, clock, sleeper, now)
    capture.run()
    record = build_batch_record(capture, allowlist, gates["hashes"], started_at, _utc(now()))
    with open(batch_dir / "batch-record.json", "xb") as handle:
        handle.write((json.dumps(record, sort_keys=True, indent=2) + "\n").encode("utf-8"))
        handle.flush()
        os.fsync(handle.fileno())
    print(f"batch {record['status']}: {capture.attempts} GET attempts, {capture.cumulative} body bytes counted (application level)")
    for provider, item in record["providerStatus"].items():
        print(f"  {provider}: {item['state']}")
    print(f"order state is now derived as CONSUMED from {BATCH_DIR_REL}batch-record.json; the order record is not edited")
    if capture.failure:
        print(f"failure after the first request: {capture.failure}", file=sys.stderr)
        return EXIT_FAILED
    return EXIT_OK


def main(
    argv: Optional[list[str]] = None,
    *,
    repo_root: Path = vm.REPO_ROOT,
    transport_factory: Optional[Callable[[], Any]] = None,
    clock: Callable[[], float] = time.monotonic,
    sleeper: Callable[[float], None] = time.sleep,
    now: Callable[[], datetime] = _now,
    script_path: Optional[Path] = None,
) -> int:
    parser = argparse.ArgumentParser(
        description="Bounded Phase 3H live-API pilot (OpenAlex and Crossref; ORCID is BLOCKED). Default is a dry run.",
        epilog="Exit codes: 0 dry run printed or batch finished; 2 usage; 4 execution refused before any network use; "
        "5 the batch failed after the first request, partial evidence kept.",
        allow_abbrev=False,
    )
    parser.add_argument("--dry-run", action="store_true", help="the default: no network, no writes")
    parser.add_argument("--execute-capture", action="store_true", help="run the ONE batch; refused unless every gate is clear")
    args = parser.parse_args(argv)
    if args.dry_run and args.execute_capture:
        print("ERROR: --dry-run and --execute-capture are exclusive", file=sys.stderr)
        return EXIT_USAGE
    gates = evaluate_gates(repo_root, script_path or Path(__file__).resolve())
    if not args.execute_capture:
        print("\n".join(render_plan(repo_root, gates, False)))
        return EXIT_OK
    if gates["reasons"]:
        print("REFUSED: execution is not authorized. No network request was made and nothing was written.", file=sys.stderr)
        for reason in gates["reasons"]:
            print(f"  - {reason}", file=sys.stderr)
        return EXIT_REFUSED
    try:
        return execute(repo_root, gates, transport_factory, clock, sleeper, now)
    except (Refusal, FileExistsError) as exc:
        print(f"REFUSED: {exc}. No network request was made.", file=sys.stderr)
        return EXIT_REFUSED


if __name__ == "__main__":
    sys.exit(main())
