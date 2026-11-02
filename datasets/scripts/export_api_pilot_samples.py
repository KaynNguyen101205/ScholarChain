#!/usr/bin/env python3
"""Export minimized real samples from the ONE consumed Phase 3H live-API batch. No network, ever.

Default behaviour (no flags) does nothing: it prints this plan and exits 0. It opens no file and creates no
directory. Writing needs the explicit flag --export.

What it reads: ONLY the batch directory datasets/cache/api-pilot/api-pilot-2026-11-02-b1/ (the batch record,
requests.jsonl and the stored response bodies), plus the four capture configuration files, to compare their
hashes with the ones the batch record names. It never lists or reads any other cache path.

What it refuses (exit 4, nothing written):
  - the batch record is not the expected consumed batch (record type, batch id, order id, status COMPLETE, no
    failure, its sha256 against the pinned value);
  - the capture script, policy or transport on disk differ from the hashes the batch record names;
  - requests.jsonl differs from the hash and line count in the batch record;
  - a stored body is missing, is a link, or its sha256 or length differs from requests.jsonl or the batch record;
  - the batch directory holds a file the record does not name;
  - a body is not JSON, a forbidden field appears anywhere, a top-level key lies outside the select list, or the
    returned DOI is not the requested DOI;
  - a provider would export more than 5 records or more than 128 KiB (data file plus sidecar);
  - any output file already exists.

What it writes (exclusively, never overwriting), per provider, under datasets/samples/api-pilot/<provider>/:
  <provider>-works.minimized.jsonl     the retained objects, one per line, in source key order
  <provider>-works.minimized.meta.json the sidecar: provenance, license basis, coverage, statements

Minimization: OpenAlex keeps the work object exactly as returned (every top-level key was in the select list).
Crossref keeps only message.items[0]: the envelope, facets and query echo are dropped and their observed values
go to the sidecar. Nothing is added to a record. Abstracts, references, full text and embeddings were never
requested and are refused if present. Author names and ORCID strings stay exactly as the provider asserted
them; an ORCID string is a source assertion, not ORCID evidence.

Exit codes: 0 plan printed or export written, 2 usage error, 4 refused.

Run with -B:  python3 -B datasets/scripts/export_api_pilot_samples.py
Export:       python3 -B datasets/scripts/export_api_pilot_samples.py --export
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
from pathlib import Path
from typing import Any, Optional

EXIT_OK = 0
EXIT_USAGE = 2
EXIT_REFUSED = 4

REPO_ROOT = Path(__file__).resolve().parents[2]

BATCH_ID = "api-pilot-2026-11-02-b1"
ORDER_ID = "api-pilot-2026-11-02"
EXPECTED_RECORD_SHA256 = "b9d5e19b3f9c31790bbf246ec4e21c84b399c9d77fc5b4b4bf0d22ca88fd4abb"
CACHE_ROOT = "datasets/cache/api-pilot/"
OUT_ROOT = "datasets/samples/api-pilot/"
SCRIPT_PATH = "datasets/scripts/capture_api_pilot.py"
TRANSPORT_PATH = "datasets/scripts/api_pilot_transport.py"
POLICY_PATH = "datasets/sampling-policy/api-pilot-2026-11-02.json"
ORDER_PATH = "datasets/acquisition-orders/api-pilot-2026-11-02.yaml"
WORK_ORDER_PATH = "docs/agent-runs/phase-03/phase-3h-enrichment/00-work-order.txt"
MAX_FILE_BYTES = 1048576

PROVIDERS = ("openalex", "crossref")
MAX_RECORDS = 5
MAX_PROVIDER_BYTES = 128 * 1024
SIDECAR_SCHEMA = "api-pilot-sample-sidecar-v1"
LABEL = "REAL_API_PILOT_MINIMIZED_SAMPLE"
DOI_KEY = {"openalex": "doi", "crossref": "DOI"}
SELECTS = {
    "openalex": (
        "id", "doi", "title", "display_name", "type", "publication_year", "publication_date", "ids",
        "authorships", "primary_location", "primary_topic", "topics", "biblio", "created_date", "updated_date",
    ),
    "crossref": (
        "DOI", "title", "container-title", "author", "issued", "type", "published-print", "published-online",
        "created", "deposited", "indexed", "member", "prefix", "publisher", "ISSN", "ISBN", "is-referenced-by-count",
    ),
}
TEMPLATES = {
    "openalex": "https://api.openalex.org/works/doi:{doi}?select={select}",
    "crossref": "https://api.crossref.org/works?filter=doi:{doi}&rows=1&select={select}",
}
# The same names the capture refused, anywhere in a document, and at the top level of a work.
FORBIDDEN_ANYWHERE = frozenset({
    "abstract", "abstract_inverted_index", "referenced_works", "related_works", "reference",
    "embedding", "embeddings", "full_text", "fulltext", "content_urls",
})
FORBIDDEN_TOP = FORBIDDEN_ANYWHERE | {"locations", "link", "funder", "license"}
BODY_NAME_RE = re.compile(r"^\d{2}-(openalex|crossref)\.body$")
SHA256_RE = re.compile(r"^[0-9a-f]{64}$")
ORCID_LABEL = "source assertion, not ORCID evidence"

LICENSES = {
    "openalex": {
        "spdx": "CC0-1.0",
        "basis": [
            {
                "quote": "released under a CC0 public-domain license with no 'personal use only' carve-out and no permission to ask.",
                "origin": "inherited Phase 3A observation of pricing.md, 2026-11-01, not re-verified (datasets/LICENSES.md)",
            },
            {
                "quote": "All OpenAlex metadata is CC0 and free",
                "origin": "inherited Phase 3A observation of sync.md, 2026-11-01, not re-verified (datasets/LICENSES.md)",
            },
            {
                "quote": "everything is released under a CC0 public-domain license",
                "origin": "Phase 3H documentation read of the how-its-built page: URL supplied by ChatGPT, fetched by the orchestrator through a summarizing tool, so the wording may be paraphrased; no local capture exists",
            },
        ],
        "caveats": [
            "Not a legal conclusion.",
            "The OpenAlex privacy policy PDF was not read.",
            "Abstract reconstructions were never requested, so the open question about their CC0 coverage does not touch this sample.",
        ],
        "attribution": "Metadata from OpenAlex (https://openalex.org), live API responses retrieved on 2026-11-02 UTC under capture batch api-pilot-2026-11-02-b1. OpenAlex data is CC0; citation is requested, not required.",
    },
    "crossref": {
        "spdx": "NOASSERTION",
        "basis": [
            {
                "quote": "Almost all of the metadata we hold is reusable without restriction, with the exception of abstracts which are subject to publisher or author copyright.",
                "origin": "inherited Phase 3A observation of crossref.org/documentation/retrieve-metadata/, 2026-11-01, not re-verified (datasets/LICENSES.md)",
            },
            {
                "quote": "Facts, not subject to copyright",
                "origin": "inherited Phase 3A observation: the summary table on the same page, for bibliographic metadata (datasets/LICENSES.md)",
            },
            {
                "quote": "Crossref asserts no claims of ownership to individual items of bibliographic metadata; individual items may be cached and incorporated",
                "origin": "Phase 3H documentation read of the deprecated rest-api-doc README: URL supplied by ChatGPT, fetched by the orchestrator through a summarizing tool, so the wording may be paraphrased and is not verified against a current page; no local capture exists",
            },
        ],
        "caveats": [
            "Not a legal conclusion.",
            "No SPDX license is asserted: Crossref states reuse terms for its metadata, not an SPDX license, so the identifier is NOASSERTION.",
            "Abstracts are excluded from this sample and were never requested.",
            "The reuse statement for this API comes from a deprecated document through a summarizing tool.",
        ],
        "attribution": "Bibliographic metadata from Crossref (https://www.crossref.org) via its public REST API, retrieved on 2026-11-02 UTC under capture batch api-pilot-2026-11-02-b1. Abstracts are not included. No attribution duty was found on the pages read.",
    },
}

PLAN = (
    "export_api_pilot_samples.py: default invocation does nothing.",
    f"  would read  : {CACHE_ROOT}{BATCH_ID}/ (batch-record.json, requests.jsonl, stored bodies) and the four capture configuration files, read-only",
    f"  would write : {OUT_ROOT}openalex/ and {OUT_ROOT}crossref/ (a JSONL file and a sidecar each), only with --export, never overwriting",
    f"  limits      : at most {MAX_RECORDS} records and {MAX_PROVIDER_BYTES} bytes per provider",
    "  network     : none. This script has no network code.",
)


class Refusal(Exception):
    """Raised before anything is written."""


def _sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _regular_bytes(path: Path, what: str) -> bytes:
    try:
        if path.is_symlink() or not path.is_file():
            raise Refusal(f"{what} is missing or not a regular file: {path.name}")
        if path.stat().st_size > MAX_FILE_BYTES:
            raise Refusal(f"{what} is larger than {MAX_FILE_BYTES} bytes: {path.name}")
        return path.read_bytes()
    except OSError as exc:
        raise Refusal(f"{what} could not be read: {exc.__class__.__name__}") from exc


def _no_constant(name: str) -> Any:
    raise ValueError(f"non-finite JSON constant {name}")


def _parse_json(raw: bytes, what: str) -> Any:
    try:
        return json.loads(raw.decode("utf-8"), parse_constant=_no_constant)
    except (UnicodeDecodeError, ValueError) as exc:
        raise Refusal(f"{what} is not valid JSON") from exc


def normalize_doi(value: Any) -> Optional[str]:
    if not isinstance(value, str):
        return None
    text = value.strip().lower()
    for prefix in ("https://doi.org/", "http://doi.org/", "https://dx.doi.org/", "http://dx.doi.org/", "doi:"):
        if text.startswith(prefix):
            text = text[len(prefix):]
            break
    return text or None


def _walk_forbidden(node: Any, found: set[str], depth: int = 0) -> None:
    if depth > 200:
        raise Refusal("a response is nested too deeply")
    if isinstance(node, dict):
        for key, child in node.items():
            if isinstance(key, str) and key.lower() in FORBIDDEN_ANYWHERE:
                found.add(key)
            _walk_forbidden(child, found, depth + 1)
    elif isinstance(node, list):
        for child in node:
            _walk_forbidden(child, found, depth + 1)


def _line(obj: Any) -> bytes:
    return json.dumps(obj, ensure_ascii=False, separators=(",", ":")).encode("utf-8")


def _sidecar_bytes(obj: Any) -> bytes:
    return (json.dumps(obj, ensure_ascii=False, indent=2, sort_keys=True) + "\n").encode("utf-8")


def _orcid_strings(people: Any, getter) -> list[str]:
    found: list[str] = []
    if isinstance(people, list):
        for person in people[:5000]:
            value = getter(person)
            if isinstance(value, str) and value and value not in found:
                found.append(value)
    return found


# ---------------------------------------------------------------------------------------------
# Loading and verifying the consumed batch
# ---------------------------------------------------------------------------------------------


def load_batch(repo_root: Path, batch_id: str, expected_record_sha256: Optional[str]) -> dict:
    batch_dir = repo_root / CACHE_ROOT / batch_id
    if batch_dir.is_symlink() or not batch_dir.is_dir():
        raise Refusal("the batch directory is absent or a link, so there is no consumed batch to export")
    record_raw = _regular_bytes(batch_dir / "batch-record.json", "the batch record")
    record_sha = _sha256(record_raw)
    if expected_record_sha256 is not None and record_sha != expected_record_sha256:
        raise Refusal("the batch record sha256 is not the expected one")
    record = _parse_json(record_raw, "the batch record")
    if not isinstance(record, dict):
        raise Refusal("the batch record is not an object")
    for name, expected in (
        ("recordType", "api-pilot-batch-record-v1"),
        ("captureBatchId", batch_id),
        ("orderId", ORDER_ID),
        ("status", "COMPLETE"),
    ):
        if record.get(name) != expected:
            raise Refusal(f"the batch record {name} is not {expected!r}: not the expected consumed batch")
    if record.get("failure") is not None:
        raise Refusal("the batch record reports a failure")
    config: dict[str, str] = {}
    for key, rel, field in (
        ("script", SCRIPT_PATH, "scriptSha256"),
        ("transport", TRANSPORT_PATH, "transportModuleSha256"),
        ("policy", POLICY_PATH, "policySha256"),
    ):
        actual = _sha256(_regular_bytes(repo_root / rel, f"the capture {key} file"))
        if record.get(field) != actual:
            raise Refusal(f"the capture {key} file on disk differs from the hash the batch record names")
        config[key] = actual
    config["order"] = _sha256(_regular_bytes(repo_root / ORDER_PATH, "the order record"))
    work_order = record.get("workOrder")
    if not (isinstance(work_order, dict) and isinstance(work_order.get("sha256"), str) and SHA256_RE.match(work_order["sha256"])):
        raise Refusal("the batch record names no work-order sha256")
    jsonl_info = record.get("requestsJsonl")
    if not isinstance(jsonl_info, dict):
        raise Refusal("the batch record names no requests.jsonl")
    jsonl_raw = _regular_bytes(batch_dir / "requests.jsonl", "requests.jsonl")
    if _sha256(jsonl_raw) != jsonl_info.get("sha256"):
        raise Refusal("requests.jsonl differs from the hash in the batch record")
    requests = []
    for number, text in enumerate(jsonl_raw.decode("utf-8", errors="replace").splitlines(), start=1):
        entry = _parse_json(text.encode("utf-8"), f"requests.jsonl line {number}")
        if not isinstance(entry, dict):
            raise Refusal(f"requests.jsonl line {number} is not an object")
        requests.append(entry)
    if len(requests) != jsonl_info.get("lines"):
        raise Refusal("requests.jsonl has a different line count from the batch record")
    named = {item.get("file"): item for item in record.get("bodyFiles", []) if isinstance(item, dict)}
    expected_names = {"batch-record.json", "requests.jsonl"} | set(named)
    present = {child.name for child in batch_dir.iterdir()}
    if present != expected_names:
        raise Refusal("the batch directory holds a file the batch record does not name, or lacks one it names")
    bodies: dict[str, bytes] = {}
    for entry in requests:
        if entry.get("captureBatchId") != batch_id:
            raise Refusal("a request line names another batch")
        if not entry.get("bodyStored"):
            continue
        name = entry.get("bodyFile")
        if not (isinstance(name, str) and BODY_NAME_RE.match(name)) or name not in named:
            raise Refusal("a stored body is not named in the batch record")
        raw = _regular_bytes(batch_dir / name, f"stored body {name}")
        digest = _sha256(raw)
        if not (digest == entry.get("rawBodySha256") == named[name].get("sha256")):
            raise Refusal(f"stored body {name}: sha256 differs from requests.jsonl or the batch record")
        if not (len(raw) == entry.get("rawBodyByteLength") == named[name].get("bytes")):
            raise Refusal(f"stored body {name}: length differs from requests.jsonl or the batch record")
        bodies[name] = raw
    if set(bodies) != set(named):
        raise Refusal("the batch record names a body that no request line stored")
    return {
        "record": record,
        "record_sha256": record_sha,
        "requests": requests,
        "requests_sha256": jsonl_info["sha256"],
        "bodies": bodies,
        "config": config,
        "work_order_sha256": work_order["sha256"],
    }


# ---------------------------------------------------------------------------------------------
# Minimization
# ---------------------------------------------------------------------------------------------


def _select_names(entry: dict) -> list[str]:
    params = entry.get("requestParams")
    select = params.get("select") if isinstance(params, dict) else None
    return select.split(",") if isinstance(select, str) else []


def minimize_openalex(doc: Any, entry: dict) -> tuple[dict, dict]:
    if not isinstance(doc, dict):
        raise Refusal("an OpenAlex body is not an object")
    found: set[str] = set()
    _walk_forbidden(doc, found)
    keys = [str(key) for key in doc]
    top = {key for key in keys if key.lower() in FORBIDDEN_TOP}
    if found or top:
        raise Refusal(f"an OpenAlex body holds a forbidden field: {sorted(found | top)}")
    outside = [key for key in keys if key not in SELECTS["openalex"]]
    if outside:
        raise Refusal(f"an OpenAlex body holds a top-level key outside the select list: {outside}")
    kept = {key: doc[key] for key in doc if key in SELECTS["openalex"]}
    orcids = _orcid_strings(
        kept.get("authorships"),
        lambda a: (a.get("author") or {}).get("orcid") if isinstance(a, dict) and isinstance(a.get("author"), dict) else None,
    )
    return kept, {
        "returned_doi": kept.get("doi") if isinstance(kept.get("doi"), str) else None,
        "source_update": {
            "created_date": kept.get("created_date"),
            "updated_date": kept.get("updated_date"),
            "updated_date_meaning": "as observed: the work record's own date-time field; its semantics beyond the documentation summary are not interpreted",
        },
        "author_orcid_strings": orcids,
        "observed": {"top_level_keys": sorted(keys)},
    }


def minimize_crossref(doc: Any, entry: dict) -> tuple[dict, dict]:
    if not isinstance(doc, dict) or not isinstance(doc.get("message"), dict) or not isinstance(doc["message"].get("items"), list):
        raise Refusal("a Crossref body is not a work-list envelope")
    message = doc["message"]
    if doc.get("status") != "ok" or len(message["items"]) != 1 or not isinstance(message["items"][0], dict):
        raise Refusal("a Crossref body does not hold exactly one item with status ok")
    found: set[str] = set()
    _walk_forbidden(doc, found)
    item = message["items"][0]
    keys = [str(key) for key in item]
    top = {key for key in keys if key.lower() in FORBIDDEN_TOP}
    if found or top:
        raise Refusal(f"a Crossref body holds a forbidden field: {sorted(found | top)}")
    outside = [key for key in keys if key not in SELECTS["crossref"]]
    if outside:
        raise Refusal(f"a Crossref item holds a key outside the select list: {outside}")
    kept = {key: item[key] for key in item if key in SELECTS["crossref"]}
    orcids = _orcid_strings(kept.get("author"), lambda a: a.get("ORCID") if isinstance(a, dict) else None)
    return kept, {
        "returned_doi": kept.get("DOI") if isinstance(kept.get("DOI"), str) else None,
        "source_update": {name: kept[name] for name in ("indexed", "deposited", "created") if name in kept},
        "author_orcid_strings": orcids,
        "observed": {
            "status": doc.get("status"),
            "message-type": doc.get("message-type"),
            "message-version": doc.get("message-version"),
            "total-results": message.get("total-results"),
            "item_keys": sorted(keys),
        },
    }


MINIMIZERS = {"openalex": minimize_openalex, "crossref": minimize_crossref}


def _rate_headers(headers: Any) -> dict[str, str]:
    if not isinstance(headers, dict):
        return {}
    return {key: value for key, value in sorted(headers.items()) if isinstance(value, str) and re.match(r"^x-rate-?limit(-|$)", key)}


def _coverage(provider: str, requests: list[dict], exported: int, allowlist: list) -> dict:
    mine = [entry for entry in requests if entry.get("provider") == provider]
    not_covered = [
        {
            "request_doi": entry.get("requestDoi"),
            "seq": entry.get("seq"),
            "outcome": entry.get("outcome"),
            "http_status": entry.get("httpStatus"),
            "retrieved_at": entry.get("retrievedAt"),
            "response_headers": entry.get("responseHeaders") or {},
        }
        for entry in mine
        if entry.get("outcome") != "OK_RECORDED"
    ]
    coverage: dict[str, Any] = {
        "allowlisted_dois": len(allowlist),
        "requests_planned": len(mine),
        "records_in_sample": exported,
        "not_covered": not_covered,
        "meaning": "counts describe this hand-sized DOI allowlist only; they are not linkage yield and not a corpus statistic",
    }
    return coverage


def _statements(provider: str, exported: int, allowlist_size: int, coverage: dict) -> list[str]:
    statements = [
        "Live API capture, NOT a bulk release.",
        "No release or provider-snapshot attribution: no provider snapshot was observed for these responses.",
        "NOT DBLP-derived: only the DOI allowlist comes from the registered DBLP subset.",
        "A DOI match is a source-record linkage observation only. It is not an evaluated researcher-identity decision and not a corpus-wide linkage yield.",
        "Not representative of the provider or of any corpus.",
        f"ORCID strings in the records are {ORCID_LABEL}: they are kept exactly as the provider asserted them and no ORCID request was made.",
        "Author names are kept as the provider returned them. Nothing was added to any record.",
    ]
    if provider == "crossref" and exported < allowlist_size:
        stop = next((item for item in coverage["not_covered"] if str(item.get("outcome", "")).startswith("HTTP_")), None)
        observed = sorted(
            {f"{key} {value}" for entry in coverage.get("ok_response_rate_headers", []) for key, value in entry.items()}
        )
        reason = f"request {stop['seq']} received {stop['outcome']}" if stop else "later requests were not made"
        statements.append(
            f"Crossref covers only {exported} of {allowlist_size} allowlisted DOIs because {reason} and, per the order, the provider was stopped with no retry."
            + (f" Observed rate-limit headers on the answered request: {'; '.join(observed)}." if observed else "")
        )
    return statements


def build_provider(provider: str, batch: dict, batch_id: str) -> tuple[bytes, bytes, str, str]:
    """Return (jsonl bytes, sidecar bytes, jsonl path, sidecar path) for one provider."""
    allowlist = batch["record"].get("allowlist")
    if not isinstance(allowlist, list):
        raise Refusal("the batch record names no allowlist")
    lines: list[bytes] = []
    records: list[dict] = []
    ok_headers: list[dict] = []
    observed: dict = {}
    for entry in batch["requests"]:
        if entry.get("provider") != provider or entry.get("outcome") != "OK_RECORDED":
            continue
        if entry.get("httpStatus") != 200 or entry.get("acquisitionMode") != "LIVE_API":
            raise Refusal(f"a recorded {provider} request is not an HTTP 200 LIVE_API capture")
        if _select_names(entry) != list(SELECTS[provider]):
            raise Refusal(f"a {provider} request used a select list other than the fixed one")
        name = entry.get("bodyFile")
        if name not in batch["bodies"]:
            raise Refusal(f"a recorded {provider} request has no stored body")
        raw = batch["bodies"][name]
        kept, info = MINIMIZERS[provider](_parse_json(raw, f"stored body {name}"), entry)
        request_doi = entry.get("requestDoi")
        if request_doi not in allowlist:
            raise Refusal(f"request DOI {request_doi!r} is not in the batch allowlist")
        equals = normalize_doi(info["returned_doi"]) == normalize_doi(request_doi)
        if not equals:
            raise Refusal(f"stored body {name}: the returned DOI is not the requested DOI")
        claimed = entry.get("linkageObservation")
        if not (isinstance(claimed, dict) and claimed.get("doiEqualsRequest") is True and claimed.get("authorOrcidStrings") == info["author_orcid_strings"]):
            raise Refusal(f"stored body {name}: requests.jsonl disagrees with the body on the linkage observation")
        line = _line(kept)
        lines.append(line)
        observed = info["observed"]
        headers = entry.get("responseHeaders") or {}
        ok_headers.append(_rate_headers(headers))
        records.append(
            {
                "line": len(lines),
                "request_doi": request_doi,
                "returned_doi": info["returned_doi"],
                "doi_equals_request": True,
                "request_url": entry.get("url"),
                "request_params": entry.get("requestParams"),
                "retrieved_at": entry.get("retrievedAt"),
                "http_status": entry.get("httpStatus"),
                "raw_body_byte_length": entry.get("rawBodyByteLength"),
                "raw_body_sha256": entry.get("rawBodySha256"),
                "body_cache_file": name,
                "line_sha256": _sha256(line),
                "source_update": info["source_update"],
                "response_headers": headers,
                "author_orcid_strings_asserted_by_source": info["author_orcid_strings"],
            }
        )
    if not records:
        raise Refusal(f"no recorded {provider} response to export")
    if len(records) > MAX_RECORDS:
        raise Refusal(f"{provider} would export {len(records)} records, over the limit {MAX_RECORDS}")
    data = b"".join(line + b"\n" for line in lines)
    suffix = batch_id[len("api-pilot-"):] if batch_id.startswith("api-pilot-") else batch_id
    jsonl_rel = f"{OUT_ROOT}{provider}/{provider}-works.minimized.jsonl"
    sidecar_rel = f"{OUT_ROOT}{provider}/{provider}-works.minimized.meta.json"
    coverage = _coverage(provider, batch["requests"], len(records), allowlist)
    coverage["ok_response_rate_headers"] = ok_headers
    license_info = LICENSES[provider]
    config = batch["config"]
    sidecar = {
        "sidecar_schema": SIDECAR_SCHEMA,
        "sample_id": f"api-pilot-{provider}-minimized-{suffix}",
        "label": LABEL,
        "classification": "REAL_SOURCE_SAMPLE",
        "synthetic": False,
        "representative": False,
        "dblp_derived": False,
        "counts_as_real_linkage": False,
        "counts_as_acquisition_traffic": False,
        "acquisition_mode": "LIVE_API",
        "provider": provider,
        "capture_batch_id": batch_id,
        "sample": {
            "path": jsonl_rel,
            "sha256": _sha256(data),
            "bytes": len(data),
            "records": len(records),
        },
        "captured_with": {
            "order_path": ORDER_PATH,
            "order_sha256": config["order"],
            "policy_path": POLICY_PATH,
            "policy_sha256": config["policy"],
            "script_path": SCRIPT_PATH,
            "script_sha256": config["script"],
            "transport_path": TRANSPORT_PATH,
            "transport_sha256": config["transport"],
            "work_order_path": WORK_ORDER_PATH,
            "work_order_sha256": batch["work_order_sha256"],
            "batch_record_sha256": batch["record_sha256"],
            "requests_jsonl_sha256": batch["requests_sha256"],
        },
        "request": {
            "endpoint_template": TEMPLATES[provider],
            "select": list(SELECTS[provider]),
            "request_headers_sent": batch["record"].get("requestHeadersSent"),
            "access": "keyless basic use, no credential, no contact address" if provider == "openalex" else "public pool, no mailto, no contact address, no token",
        },
        "records": records,
        "observed_response": observed,
        "minimization": {
            "rule": "Only fields named in the request select list are kept, in the source key order, exactly as returned. Nothing is added.",
            "dropped": ["the Crossref response envelope, facets and query echo (their observed values are in observed_response)"] if provider == "crossref" else [],
            "never_requested_and_refused_if_present": sorted(FORBIDDEN_TOP),
            "orcid_label": ORCID_LABEL,
        },
        "license": {
            "spdx": license_info["spdx"],
            "basis": license_info["basis"],
            "caveats": license_info["caveats"],
        },
        "attribution": license_info["attribution"],
        "coverage": coverage,
        "statements": _statements(provider, len(records), len(allowlist), coverage),
        "traceability": "raw_body_sha256 names the stored response in the git-ignored cache. The ignored cache is not part of the repository, so the bodies themselves are not redistributed here.",
    }
    sidecar_data = _sidecar_bytes(sidecar)
    if len(data) + len(sidecar_data) > MAX_PROVIDER_BYTES:
        raise Refusal(f"{provider} would write {len(data) + len(sidecar_data)} bytes, over the limit {MAX_PROVIDER_BYTES}")
    return data, sidecar_data, jsonl_rel, sidecar_rel


def export_samples(
    repo_root: Path = REPO_ROOT,
    batch_id: str = BATCH_ID,
    expected_record_sha256: Optional[str] = EXPECTED_RECORD_SHA256,
) -> dict[str, tuple[str, str]]:
    """Verify the batch, then write every output exclusively. Returns {relative path: (sha256, bytes)} as strings."""
    batch = load_batch(repo_root, batch_id, expected_record_sha256)
    outputs: list[tuple[str, bytes]] = []
    for provider in PROVIDERS:
        data, sidecar, jsonl_rel, sidecar_rel = build_provider(provider, batch, batch_id)
        outputs += [(jsonl_rel, data), (sidecar_rel, sidecar)]
    for rel, _ in outputs:
        target = repo_root / rel
        if target.exists() or target.is_symlink():
            raise Refusal(f"an output file already exists: {rel}")
    written: dict[str, tuple[str, str]] = {}
    for rel, content in outputs:
        target = repo_root / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        with open(target, "xb") as handle:
            handle.write(content)
        written[rel] = (_sha256(content), str(len(content)))
    return written


def main(argv: Optional[list[str]] = None, repo_root: Path = REPO_ROOT, out=None) -> int:
    out = out or sys.stdout
    parser = argparse.ArgumentParser(add_help=True, allow_abbrev=False, description="Export minimized samples from the consumed Phase 3H batch.")
    parser.add_argument("--export", action="store_true", help="write the sample files (never overwrites)")
    try:
        args = parser.parse_args(argv)
    except SystemExit as exc:
        return EXIT_OK if exc.code in (0, None) else EXIT_USAGE
    if not args.export:
        for line in PLAN:
            print(line, file=out)
        return EXIT_OK
    try:
        written = export_samples(repo_root)
    except Refusal as exc:
        print(f"REFUSED: {exc}", file=out)
        return EXIT_REFUSED
    for rel, (digest, size) in sorted(written.items()):
        print(f"wrote {rel} sha256 {digest} bytes {size}", file=out)
    return EXIT_OK


if __name__ == "__main__":
    sys.exit(main())
