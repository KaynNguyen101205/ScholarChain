#!/usr/bin/env python3
"""Phase 4G Stage 4G-A: ONE bounded Crossref REST-by-DOI batch over a fixed 33-DOI cohort (H-CR-1..9). Crossref only.

Authority: the human order docs/agent-runs/phase-04/phase-4g/00-order.txt approves H-CR-1..9 with the final values in
docs/agent-runs/phase-04/next-slice-4g/08-review-and-final-decisions.md (cited as 08). Every acquisition value below is an 08
value; nothing here comes from a superseded figure.

Modes (exactly one; no flag means --plan):
  --plan       Offline. Re-derives the cohort, checks the policy, order and manifest records, prints the plan and the cohort
               SHA-256. Opens no socket, resolves no name, and reads nothing under datasets/cache/.
  --execute    THE single execution. Needs --confirm-batch <batch id>. Refuses before creating anything unless every gate is
               clear. Then, in this order: creates the batch directory, creates the attempt marker with O_EXCL BEFORE any socket
               or DNS operation, creates requests.jsonl create-exclusive, and only then builds the network transport. Any later
               failure or interruption leaves the marker in place: the execution is CONSUMED. There is no resume and no retry.
  --finalize   Offline. Needs --confirm-batch <batch id>. Reads ONLY this batch's retained artifacts in the ignored cache (the
               marker, requests.jsonl, batch-record.json if present, and the raw bodies), verifies them, and writes the tracked
               minimized parts, the compact meta.json and provenance.jsonl create-exclusive under datasets/samples/. It works
               after an interrupted run. It never edits the manifest and opens no socket.

Bounds, fixed in code and repeated exactly by the policy file (08 H-CR-3, H-CR-4):
  - GET https://api.crossref.org/works?filter=doi:{doi}&rows=1&select=<the 17 pilot names>; public pool, no contact address,
    no mailto, a generic User-Agent, Accept-Encoding identity.
  - At most 33 GETs, 0 retries, concurrency 1, no redirect followed, at least 5 s between request starts, timeouts 15 s
    connect and 30 s read.
  - Per-body cap 262,144 B and cumulative cap 4,194,304 B, application-level body bytes. Before EVERY read, the read size is
    min(remaining per-body allowance, remaining cumulative allowance, 65,536): no read can pass a cap, partial bytes delivered
    with an error are counted, and no byte is read ahead uncounted. Before EVERY request, the run stops when the cumulative
    bytes received plus 262,144 would exceed 4,194,304 (CUMULATIVE_CAP_PRECHECK): no request is then sent.
  - Continue only on: 200 with a valid envelope and 1 item whose DOI string equals the requested DOI case-insensitively (a
    record), 200 with a valid envelope and 0 items (NO_MATCH), or 404 (NOT_FOUND). Every other outcome stops the provider,
    is recorded, and skips the rest: another status, a timeout, a body over the cap, a forbidden key, 2 or more items,
    DOI_MISMATCH, malformed JSON, an invalid envelope, a missing or non-string DOI, a connection, TLS or protocol error, or a
    truncated body.

Exit codes:
  0  plan printed; or the batch ran to its end (COMPLETE or STOPPED by a rule) and batch-record.json was written; or the
     finalization wrote the tracked files (or reported that no record was kept)
  2  usage error
  4  refused before anything was created (execute) or written (finalize)
  5  the execution was interrupted or failed after the marker (it stays CONSUMED), or the finalization failed

Run with -B:   python3 -B datasets/scripts/capture_crossref_cohort.py --plan
Execute:       python3 -B datasets/scripts/capture_crossref_cohort.py --execute --confirm-batch crossref-doi-cohort-2026-11-04-b1
Finalize:      python3 -B datasets/scripts/capture_crossref_cohort.py --finalize --confirm-batch crossref-doi-cohort-2026-11-04-b1
"""
from __future__ import annotations

import argparse
import functools
import hashlib
import json
import os
import re
import sys
import time
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Callable, Optional

import validate_manifest as vm

EXIT_OK = 0
EXIT_USAGE = 2
EXIT_REFUSED = 4
EXIT_FAILED = 5

POLICY_VERSION = "crossref-doi-cohort-v1"
BATCH_KIND = vm.CR_BATCH_KIND
ORDER_ID = "crossref-doi-cohort-2026-11-04"
BATCH_ID = "crossref-doi-cohort-2026-11-04-b1"
ORDER_PATH = "datasets/acquisition-orders/crossref-doi-cohort-2026-11-04.yaml"
ORDER_SCHEMA = "crossref-doi-cohort-order-v1"
POLICY_PATH = "datasets/sampling-policy/crossref-doi-cohort-v1.json"
MANIFEST_PATH = "datasets/dataset-manifest.yaml"
HUMAN_ORDER = {"path": "docs/agent-runs/phase-04/phase-4g/00-order.txt", "sha256": "1681cae33c3fa92a38dd19f16d4fbcd51891ec9646be03b11305427af77baaf5"}
AUTHORITY = {"path": "docs/agent-runs/phase-04/next-slice-4g/08-review-and-final-decisions.md", "sha256": "e4730a5ac0f09a5e4afad94cc0e4db3451f938864bb115b31a81729082d36e4d"}
INPUT_PATHS = {
    "dblp-raw-verbatim-subset-v1": "datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml",
    "dblp-real-prefix-subset-v2": "datasets/samples/dblp-real/dblp-real-sample.xml",
}
INPUT_MAX_BYTES = 65536
COHORT_SHA256 = vm.CR_COHORT_SHA256
COHORT_SIZE = vm.CR_COHORT_SIZE
EXCLUDED_DOI = vm.CR_COHORT_EXCLUDED_DOI
COHORT = (
    "10.1007/0-387-23483-7", "10.1007/978-0-387-31439-6", "10.1007/978-0-387-31439-6_100117", "10.1007/978-0-387-31439-6_100189",
    "10.1007/978-0-387-31439-6_100229", "10.1007/978-0-387-31439-6_559", "10.1007/978-1-4419-5906-5", "10.1007/978-1-4419-5906-5_423",
    "10.1007/978-1-4419-5906-5_48", "10.1007/978-1-4614-7320-6", "10.1007/978-1-4614-8495-0", "10.1007/978-1-4899-7687-1_100239",
    "10.1007/978-3-319-20883-1", "10.1007/978-3-319-24499-0", "10.1007/978-3-642-05085-5", "10.1007/978-3-642-31674-6_1",
    "10.1007/978-3-642-31674-6_12", "10.1007/978-3-642-31674-6_19", "10.1007/978-3-642-31674-6_20", "10.1007/978-981-19-9601-6",
    "10.1109/igarss.2002.1026518", "10.1109/igarss.2007.4422913", "10.1109/igarss.2017.8127922", "10.1145/1065579.1065685",
    "10.1145/154630.154641", "10.3217/4pk9w-pc814", "10.3233/ssw200006-mono", "10.3390/s18020464",
    "10.4108/icst.valuetools.2014.258172", "10.5281/zenodo.17393835", "10.5281/zenodo.17893153", "10.5281/zenodo.18005929",
    "10.5281/zenodo.18610844",
)

HOST = vm.CR_HOST
ENDPOINT_TEMPLATE = vm.CR_ENDPOINT_TEMPLATE
SELECT = vm.CR_SELECT
NOT_REQUESTED = vm.CR_NOT_REQUESTED
REQUEST_HEADERS = {
    "Accept": "application/json",
    "Accept-Encoding": "identity",
    "User-Agent": "ScholarChain-course-project-metadata-capture/1 (non-commercial university course project)",
}
MAX_DOIS = vm.CR_CEILINGS["max_dois"]
MAX_GET_ATTEMPTS = vm.CR_CEILINGS["max_get_attempts"]
MAX_BODY_BYTES = vm.CR_CEILINGS["max_body_bytes_per_request"]
MAX_CUMULATIVE_BYTES = vm.CR_CEILINGS["max_cumulative_body_bytes"]
MIN_SECONDS_BETWEEN_STARTS = vm.CR_MIN_INTERVAL_SECONDS
CONNECT_TIMEOUT_SECONDS = vm.CR_MAX_TIMEOUTS["connect_timeout_seconds"]
READ_TIMEOUT_SECONDS = vm.CR_MAX_TIMEOUTS["read_timeout_seconds"]
# Not an 08 value: an additional, stricter per-request deadline across all reads of one body. It can only stop earlier (TIMEOUT).
REQUEST_DEADLINE_SECONDS = 120.0
READ_CHUNK_BYTES = 65536  # the transport maximum for one read
TRACKED = dict(vm.CR_TRACKED_CAPS)
MAX_FILE_BYTES = TRACKED["max_bytes_per_file"]
RECORD_BUDGET = TRACKED["max_record_part_bytes_total"]
SIDECAR_BUDGET = TRACKED["max_sidecar_bytes_total"]
# An upper bound on any count derivable from at most 33 bodies of at most 262,144 bytes (every counted item takes a byte).
MAX_COUNTER_VALUE = MAX_GET_ATTEMPTS * MAX_BODY_BYTES

CACHE_ROOT = vm.CR_CACHE_PREFIX
BATCH_DIR_REL = f"{CACHE_ROOT}{BATCH_ID}/"
MARKER_NAME = "attempt-started.json"
REQUESTS_NAME = "requests.jsonl"
BATCH_RECORD_NAME = "batch-record.json"
TRACKED_DIR_REL = vm.CR_SAMPLES_PREFIX
TRACKED_BASE = f"{TRACKED_DIR_REL}{BATCH_ID}"
META_REL = f"{TRACKED_BASE}.meta.json"
PROVENANCE_REL = f"{TRACKED_BASE}.provenance.jsonl"
GITIGNORE_RULES = ("/datasets/cache/", "datasets/cache/", "/datasets/cache", "datasets/cache")
TRANSPORT_FILENAME = "crossref_cohort_transport.py"
REQUESTS_MAX_BYTES = 4 * 1024 * 1024

DOI_RE = re.compile(r"10\.[0-9]{4,9}/[A-Za-z0-9._~()/-]+")
HEADER_EXACT = frozenset({"content-type", "content-length", "content-encoding", "transfer-encoding", "etag", "last-modified", "date", "retry-after"})
HEADER_PATTERN = re.compile(r"^x-(rate-?limit|concurrency-limit|api-pool)(-|$)")
HEADER_VALUE_MAX = 512

OK_RECORDED = "OK_RECORDED"
NO_MATCH = "NO_MATCH"
NOT_FOUND = "NOT_FOUND"
CAPTURE_CONTINUE = (OK_RECORDED, NO_MATCH, NOT_FOUND)
PRECHECK = vm.CR_PRECHECK_STOP
INTERRUPTED = "INTERRUPTED"
INTERNAL_ERROR = "INTERNAL_ERROR"
BODYLESS_STOPS = vm.CR_BODYLESS_STOPS
BODY_STOPS = vm.CR_BODY_STOPS
ATTEMPT_STOPS = vm.CR_ATTEMPT_STOPS
STORED_BODY_OUTCOMES = CAPTURE_CONTINUE + BODY_STOPS
SKIP_AFTER_STOP = "SKIPPED_AFTER_STOP"
SKIP_PRECHECK = "SKIPPED_CUMULATIVE_CAP_PRECHECK"
SKIP_INTERRUPTED = "SKIPPED_INTERRUPTED"
FORBIDDEN_ANYWHERE = frozenset(vm.API_SAMPLE_FORBIDDEN_ANYWHERE)
FORBIDDEN_TOP = frozenset(vm.API_SAMPLE_FORBIDDEN_TOP)
DATE_FIELDS = ("issued", "published-print", "published-online", "created", "deposited", "indexed")

LICENSE_SPDX = "NOASSERTION"
ATTRIBUTION = (
    "Bibliographic metadata from Crossref (https://www.crossref.org) via its public REST API, captured under batch "
    f"{BATCH_ID} (order {ORDER_ID}). Abstracts are not included. No attribution duty was found on the pages read."
)
NOT_MEASURED = (
    "Corpus-wide or provider-wide coverage, DOI match rate, linkage yield and researcher identity (a DOI match is a source-record "
    "observation only); subject, reference, funder, license, abstract and link (not requested); ORCID record content (an ORCID "
    "string is a deposit assertion); representativeness (the cohort is the DOIs of two small tracked DBLP samples)."
)
STATEMENTS = (
    "Live API captures from the Crossref public pool, not a bulk release, and not DBLP-derived: only the DOI cohort comes from two registered DBLP samples.",
    "No contact address and no mailto was sent, stored or inferred.",
    "Not representative and not a coverage, match-rate or linkage-yield measurement: 33 DOIs from two small tracked samples.",
    "subject, reference, funder, license, abstract and link were not requested; their counts are reported as not requested.",
    "Application-level body-byte accounting, not TCP or TLS traffic accounting.",
    "A DOI equality is a source-record observation, not a researcher-identity decision.",
)


class Refusal(Exception):
    """The step is refused before anything is created or written. `.reasons` lists every problem found."""

    def __init__(self, reasons: list[str]):
        super().__init__("; ".join(reasons))
        self.reasons = reasons


class FinalizeFailure(Exception):
    """The retained artifacts are inconsistent, or the tracked output would break a budget. Nothing is written."""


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


def _compact(value: Any, sort_keys: bool = False, ascii_only: bool = False) -> bytes:
    return json.dumps(value, sort_keys=sort_keys, separators=(",", ":"), ensure_ascii=ascii_only).encode("utf-8")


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


def build_url(doi: str) -> str:
    """The one place a request URL is built: the H-CR-3 template with the cohort DOI and the 17 select names."""
    if not (isinstance(doi, str) and DOI_RE.fullmatch(doi)):
        raise Refusal(["the DOI does not match the validated DOI pattern"])
    return ENDPOINT_TEMPLATE.format(doi=percent_encode(doi, "/()"), select=",".join(SELECT))


def _no_symlink_components(repo_root: Path, rel: str) -> list[str]:
    problems: list[str] = []
    current = repo_root
    for part in rel.rstrip("/").split("/"):
        current = current / part
        if current.is_symlink():
            problems.append(f"path component {part} of {rel} is a symbolic link")
        elif os.path.lexists(current) and not current.is_dir() and current != repo_root / rel.rstrip("/"):
            problems.append(f"path component {part} of {rel} is not a directory")
    return problems


def _create_exclusive(path: Path, data: bytes) -> None:
    descriptor = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL | getattr(os, "O_NOFOLLOW", 0), 0o644)
    try:
        view = memoryview(data)
        while view:
            written = os.write(descriptor, view)
            view = view[written:]
        os.fsync(descriptor)
    finally:
        os.close(descriptor)


@functools.lru_cache(maxsize=4)
def _parse_manifest(raw: bytes) -> Any:
    """Parse manifest bytes once per content. Callers only read the result."""
    return vm.load_yaml_strict(raw.decode("utf-8"))


# ---------------------------------------------------------------------------------------------
# Cohort: re-derived from the two registered samples (08 H-CR-4; the rule of 06 section 3)
# ---------------------------------------------------------------------------------------------


def derive_cohort(repo_root: Path) -> list[str]:
    """Verify both registered input files against their manifest entries, derive the cohort, and refuse unless it is exact."""
    raw = _regular_file_bytes(repo_root / MANIFEST_PATH)
    if raw is None:
        raise Refusal(["the manifest is not a readable regular file"])
    try:
        doc = _parse_manifest(raw)
    except (UnicodeDecodeError, vm.yaml.YAMLError):
        raise Refusal(["the manifest cannot be parsed"])
    items = doc.get("real_samples") if isinstance(doc, dict) else None
    contents: list[bytes] = []
    problems: list[str] = []
    for sample_id, digest_key, _encoding in vm.CR_INPUTS:
        entries = [item for item in items or [] if isinstance(item, dict) and item.get("sample_id") == sample_id]
        if len(entries) != 1:
            problems.append(f"the manifest must register exactly one real sample {sample_id}")
            continue
        entry = entries[0]
        wanted = INPUT_PATHS[sample_id]
        if entry.get("path") != wanted:
            problems.append(f"the registered path of {sample_id} is not {wanted}")
            continue
        expected = entry.get("provenance", {}).get(digest_key) if isinstance(entry.get("provenance"), dict) else None
        if not (isinstance(expected, str) and vm.SHA256_RE.match(expected)):
            problems.append(f"the manifest entry {sample_id} has no valid provenance.{digest_key}")
            continue
        data = _regular_file_bytes(repo_root / wanted, INPUT_MAX_BYTES)
        if data is None:
            problems.append(f"{wanted} is missing, not a regular file, or larger than 64 KiB")
        elif _sha256(data) != expected:
            problems.append(f"{wanted} does not hash to the registered provenance.{digest_key}")
        else:
            contents.append(data)
    if problems:
        raise Refusal(problems)
    try:
        cohort = vm.crossref_cohort_dois(contents[0], contents[1])
    except (UnicodeDecodeError, ValueError) as exc:
        raise Refusal([f"the cohort cannot be derived: {exc}"])
    if len(cohort) != COHORT_SIZE or _sha256(vm.crossref_cohort_text(cohort)) != COHORT_SHA256 or tuple(cohort) != COHORT:
        raise Refusal([f"the derived cohort ({len(cohort)} DOIs) differs from the fixed 33-DOI cohort and its SHA-256 {COHORT_SHA256}"])
    if len(cohort) > MAX_DOIS or len(cohort) > MAX_GET_ATTEMPTS:
        raise Refusal(["the cohort exceeds the DOI or GET ceiling"])
    return cohort


# ---------------------------------------------------------------------------------------------
# Policy and order
# ---------------------------------------------------------------------------------------------


def expected_policy() -> dict:
    """The policy file must equal this exactly (key order aside, number types included). The code is the authority."""
    return {
        "policy_version": POLICY_VERSION,
        "batch_kind": BATCH_KIND,
        "kind": "ONE bounded Crossref REST-by-DOI batch over a fixed 33-DOI cohort; live API captures, NOT a bulk release, NOT DBLP-derived, NOT representative",
        "order_id": ORDER_ID,
        "batch_id": BATCH_ID,
        "order_date_label": ORDER_ID,
        "order_date_label_note": "D-C9: the order and date label crossref-doi-cohort-YYYY-MM-DD, distinct from the batch ID crossref-doi-cohort-YYYY-MM-DD-bN",
        "authority": {
            "human_order": dict(HUMAN_ORDER),
            "final_values": dict(AUTHORITY),
            "note": "08 is the single source of the final values. Superseded figures (96 KiB per part, the 1 MiB per-body branch, subject in the select list) are not coded.",
        },
        "inputs": [
            {"sample_id": sample_id, "path": INPUT_PATHS[sample_id], "digest_key": digest_key, "decoding": encoding}
            for sample_id, digest_key, encoding in vm.CR_INPUTS
        ],
        "cohort": {
            "rule": [
                "every <ee> element, typed (type=\"oa\") or untyped, whose text starts with https://doi.org/",
                "the raw subset decoded as ISO-8859-1 and the real sample as UTF-8",
                "the DOI is the text after the prefix, lowercased",
                "deduplicate",
                f"remove {EXCLUDED_DOI}, the record already answered",
                "sort by code point",
                "join with LF, with a final LF; the SHA-256 is over those UTF-8 bytes",
            ],
            "excluded_doi": EXCLUDED_DOI,
            "size": COHORT_SIZE,
            "sha256": COHORT_SHA256,
            "dois": list(COHORT),
        },
        "request": {
            "method": "GET",
            "host": HOST,
            "endpoint_template": ENDPOINT_TEMPLATE,
            "doi_encoding": "percent-encoded UTF-8 except unreserved characters and / ( )",
            "select": list(SELECT),
            "not_requested": list(NOT_REQUESTED),
            "not_requested_report": "not requested",
            "headers": dict(REQUEST_HEADERS),
            "access": "public pool (H-CR-2): no contact address is sent, stored or inferred; no mailto parameter; no token",
            "contact_address_sent": False,
            "mailto_used": False,
        },
        "bounds": {
            "max_dois": MAX_DOIS,
            "max_get_attempts": MAX_GET_ATTEMPTS,
            "retries": 0,
            "concurrency": 1,
            "follow_redirects": False,
            "pagination": False,
            "min_seconds_between_request_starts": MIN_SECONDS_BETWEEN_STARTS,
            "connect_timeout_seconds": CONNECT_TIMEOUT_SECONDS,
            "read_timeout_seconds": READ_TIMEOUT_SECONDS,
            "request_deadline_seconds": REQUEST_DEADLINE_SECONDS,
            "request_deadline_note": "not an 08 value: a stricter per-request deadline across all reads of one body; it can only stop earlier, as TIMEOUT. Before every read the socket timeout is min(30 s, the remaining deadline), and each read makes at most one receive",
            "max_body_bytes_per_request": MAX_BODY_BYTES,
            "max_cumulative_body_bytes": MAX_CUMULATIVE_BYTES,
            "read_chunk_bytes": READ_CHUNK_BYTES,
            "read_size_rule": "before every read: min(remaining per-body allowance, remaining cumulative allowance, 65536); partial bytes delivered with an error are counted; no read ahead",
            "cumulative_precheck": "before every request: stop (CUMULATIVE_CAP_PRECHECK, no request sent) when cumulative bytes received + 262144 > 4194304",
            "doi_comparison": vm.CR_DOI_COMPARISON,
            "unit": "application-level HTTP body bytes returned by read(n) calls, not TCP or TLS traffic",
        },
        "continue_on": [
            "OK_RECORDED: HTTP 200, envelope status ok with message.items a list, exactly 1 item whose DOI string equals the requested DOI case-insensitively",
            "NO_MATCH: HTTP 200, envelope status ok with message.items a list, 0 items",
            "NOT_FOUND: HTTP 404 (a body that parses as JSON is checked for forbidden keys; a body that does not is kept as is)",
        ],
        "stop_on": {
            "HTTP_STATUS_STOP": "any other status (1xx, 2xx other than 200, 3xx not followed, other 4xx including 429, 5xx); body not read",
            "TIMEOUT": "connect or read timeout, or the per-request deadline",
            "BODY_OVER_CAP": "a declared or received body over the per-body cap, or a body that fills the cap without an established end",
            "FORBIDDEN_KEY": "a forbidden key anywhere in the response (a 404 body that parses as JSON included), or a forbidden top-level item key; the body is not stored",
            "MULTIPLE_ITEMS": "HTTP 200 with 2 or more items",
            "DOI_MISMATCH": "HTTP 200 with 1 item whose DOI differs case-insensitively; recorded, not kept",
            "MALFORMED_JSON": "a body that is not strict UTF-8 JSON (duplicate keys, non-finite numbers and lone surrogates included)",
            "INVALID_ENVELOPE": "not status ok, or message.items not a list of objects",
            "MISSING_OR_NON_STRING_DOI": "1 item without a string DOI",
            "CONNECTION_ERROR": "a connection, DNS or TLS error",
            "PROTOCOL_ERROR": "an HTTP protocol error, an invalid or exceeded Content-Length, a compressed body, or a transport over-delivery",
            "TRUNCATED_BODY": "the body ended before its declared length",
            "INTERRUPTED": "the operator interrupted the request in flight",
            "INTERNAL_ERROR": "an unexpected error in this script during the request",
            "CUMULATIVE_CAP_PRECHECK": "no request is sent; that DOI and every later one are skipped; STOPPED is 0",
        },
        "stop_effect": "the first stop records its outcome and marks every remaining cohort DOI skipped; no retry, no second batch",
        "body_storage": {
            "stored_in_cache": list(STORED_BODY_OUTCOMES),
            "not_stored": list(BODYLESS_STOPS),
            "note": "raw bodies stay in the ignored cache only (H-CR-5); an outcome that stores no body has null raw_body_sha256 and raw_body_byte_length, whatever was read before it failed; the bytes received are still counted",
        },
        "tracked_output": {
            "directory": TRACKED_DIR_REL,
            "record_parts": f"{TRACKED_BASE}.part-NN.jsonl",
            "meta": META_REL,
            "provenance": PROVENANCE_REL,
            "caps": dict(TRACKED),
            "record_line": "compact JSON of message.items[0] limited to the 17 select names, in the source's key order, no added field, UTF-8, one record per LF-terminated line",
            "kept_line_sha256": "SHA-256 of the record line's UTF-8 bytes without its LF",
            "rule": [
                "records are placed in cohort order",
                "a minimized record over 65536 B by itself (line plus LF) is excluded with reason RECORD_OVER_PART_CAP; later records are still considered",
                "a record that would push the record budget past 114688 B is excluded with reason TRACKED_CAP_EXCLUDED, and so is every later record",
                "a part is closed when the next record would push it past 65536 B",
                "if the sidecar (meta.json plus provenance.jsonl) would exceed 49152 B, finalization fails; no record or field is silently dropped",
                "no record is truncated or edited",
            ],
            "zero_kept_rule": "when no record is kept, no tracked file is written and the meta and provenance content is printed for the evidence record",
        },
        "provenance_line_fields": list(vm.CR_PROVENANCE_FIELDS),
        "provenance_line_rule": "one compact line per attempted cohort DOI, in cohort order; the request URL is derived from the template and the DOI and is not stored",
        "accounting_identity": "records kept + RECORD_OVER_PART_CAP + TRACKED_CAP_EXCLUDED + NO_MATCH + NOT_FOUND + STOPPED + skipped = 33; STOPPED is 0 or 1",
        "field_presence": "reported twice: over every 200 response with 1 matching item (from the raw bodies) and over the kept tracked records; fields not requested are reported as not requested",
        "cache": {
            "batch_dir": BATCH_DIR_REL,
            "attempt_marker": MARKER_NAME,
            "requests_jsonl": REQUESTS_NAME,
            "batch_record": BATCH_RECORD_NAME,
            "body_files": "NN.body for the request with seq NN",
            "attempt_marker_rule": "created with O_EXCL before any socket or DNS operation; never removed; its existence consumes the execution",
        },
        "license_spdx": LICENSE_SPDX,
        "attribution": ATTRIBUTION,
        "statements": list(STATEMENTS),
    }


def _canonical(value: Any) -> str:
    return json.dumps(value, sort_keys=True, separators=(",", ":"), ensure_ascii=True)


def _strict_object(pairs: list) -> dict:
    result: dict = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"duplicate key {key!r}")
        result[key] = value
    return result


def load_policy(repo_root: Path) -> tuple[dict, str]:
    raw = _regular_file_bytes(repo_root / POLICY_PATH)
    if raw is None:
        raise Refusal(["the policy file is missing or not a regular file"])
    try:
        policy = json.loads(raw.decode("utf-8"), object_pairs_hook=_strict_object)
    except (UnicodeDecodeError, ValueError):
        raise Refusal(["the policy file is not valid JSON"])
    if not isinstance(policy, dict) or _canonical(policy) != _canonical(expected_policy()):
        expected = expected_policy()
        differing = sorted(key for key in set(expected) | set(policy if isinstance(policy, dict) else {})
                           if not isinstance(policy, dict) or _canonical(policy.get(key)) != _canonical(expected.get(key)))
        raise Refusal([f"the policy file does not equal the values fixed in the script (keys: {', '.join(differing) or 'top level'})"])
    if set(SELECT) & (vm.API_FORBIDDEN_FIELDS | {"subject"}):
        raise Refusal(["the select list names a forbidden or not-requested field"])
    return policy, _sha256(raw)


def load_order(repo_root: Path, policy_sha256: str) -> tuple[list[str], Optional[str]]:
    """Return (problems, order sha256). No problem means a valid ISSUED order record."""
    raw = _regular_file_bytes(repo_root / ORDER_PATH)
    if raw is None:
        return ["the order record is missing or not a regular file"], None
    try:
        doc = vm.load_yaml_strict(raw.decode("utf-8"))
    except (UnicodeDecodeError, vm.yaml.YAMLError):
        return ["the order record cannot be parsed"], None
    if not isinstance(doc, dict):
        return ["the order record must be a mapping"], None
    problems: list[str] = []
    for key, value in (
        ("order_schema_version", ORDER_SCHEMA), ("order_id", ORDER_ID), ("batch_id", BATCH_ID), ("batch_kind", BATCH_KIND),
        ("mode", "live_api"), ("sources", ["crossref"]), ("hosts", [HOST]), ("issued_by", "human"), ("order_status", "ISSUED"),
        ("destination", BATCH_DIR_REL),
    ):
        if doc.get(key) != value:
            problems.append(f"order {key} must be {value!r}")
    for key, reference in (("authorization_evidence", HUMAN_ORDER), ("authority", AUTHORITY), ("policy", {"path": POLICY_PATH, "sha256": policy_sha256})):
        node = doc.get(key)
        if not (isinstance(node, dict) and node.get("path") == reference["path"] and node.get("sha256") == reference["sha256"]):
            problems.append(f"order {key} must name {reference['path']} with its recorded sha256")
    authorized = doc.get("authorized")
    wanted = {
        "max_dois": MAX_DOIS, "max_get_attempts": MAX_GET_ATTEMPTS, "retries": 0, "concurrency": 1,
        "max_body_bytes_per_request": MAX_BODY_BYTES, "max_cumulative_body_bytes": MAX_CUMULATIVE_BYTES,
        "min_seconds_between_request_starts": MIN_SECONDS_BETWEEN_STARTS, "cohort_sha256": COHORT_SHA256,
    }
    if not isinstance(authorized, dict) or any(_canonical(authorized.get(key)) != _canonical(value) for key, value in wanted.items()):
        problems.append("order authorized must repeat the H-CR-4 bounds and the cohort sha256 exactly")
    for reference in (HUMAN_ORDER, AUTHORITY):
        actual = _regular_file_bytes(repo_root / reference["path"])
        if actual is None:
            problems.append(f"{reference['path']} is missing")
        elif _sha256(actual) != reference["sha256"]:
            problems.append(f"{reference['path']} does not hash to its recorded sha256")
    return problems, _sha256(raw)


def manifest_batch_problems(repo_root: Path, order_sha256: Optional[str], policy_sha256: Optional[str]) -> list[str]:
    """The manifest records this batch as ISSUED and bound to this order and policy. (validate_manifest.py is a separate gate.)"""
    raw = _regular_file_bytes(repo_root / MANIFEST_PATH)
    if raw is None:
        return ["the manifest is not a readable regular file"]
    try:
        doc = _parse_manifest(raw)
    except (UnicodeDecodeError, vm.yaml.YAMLError):
        return ["the manifest cannot be parsed"]
    batches = doc.get(vm.API_BATCH_KEY) if isinstance(doc, dict) else None
    found = [item for item in batches or [] if isinstance(item, dict) and item.get("id") == BATCH_ID]
    if len(found) != 1:
        return [f"the manifest must record exactly one api_capture_batches entry {BATCH_ID}"]
    batch = found[0]
    problems: list[str] = []
    if batch.get("batch_kind") != BATCH_KIND:
        problems.append(f"the manifest batch must have batch_kind {BATCH_KIND}")
    if batch.get("batch_state") != "ISSUED":
        problems.append("the manifest batch is not ISSUED: an EXECUTED batch is consumed (ONE batch)")
    if (batch.get("order") or {}).get("sha256") != order_sha256 or (batch.get("order") or {}).get("path") != ORDER_PATH:
        problems.append("the manifest batch order does not name this order record and its sha256")
    if (batch.get("policy") or {}).get("sha256") != policy_sha256 or (batch.get("policy") or {}).get("path") != POLICY_PATH:
        problems.append("the manifest batch policy does not name this policy file and its sha256")
    if batch.get("cache_dir") != BATCH_DIR_REL:
        problems.append(f"the manifest batch cache_dir must be {BATCH_DIR_REL}")
    if "execution" in batch or "batch_record" in batch:
        problems.append("the manifest batch already records an execution")
    return problems


# ---------------------------------------------------------------------------------------------
# Response inspection (pure functions)
# ---------------------------------------------------------------------------------------------


def _no_constant(name: str) -> Any:
    raise ValueError(f"non-finite JSON constant {name}")


def _walk(node: Any, keys: set[str], depth: int = 0) -> None:
    """Collect forbidden keys anywhere, and refuse lone surrogates in any key or string."""
    if depth > 200:
        raise RecursionError("response nesting is too deep")
    if isinstance(node, dict):
        for key, child in node.items():
            key.encode("utf-8")
            if key.lower() in FORBIDDEN_ANYWHERE:
                keys.add(key)
            _walk(child, keys, depth + 1)
    elif isinstance(node, list):
        for child in node:
            _walk(child, keys, depth + 1)
    elif isinstance(node, str):
        node.encode("utf-8")


def inspect_body(body: bytes, doi: str) -> dict:
    """Classify a fully read HTTP 200 body. Returns outcome, detail, and for OK_RECORDED the item."""
    try:
        doc = json.loads(body.decode("utf-8"), object_pairs_hook=_strict_object, parse_constant=_no_constant)
        found: set[str] = set()
        _walk(doc, found)
    except (UnicodeError, ValueError, RecursionError) as exc:
        return {"outcome": "MALFORMED_JSON", "detail": f"not strict UTF-8 JSON ({type(exc).__name__})"}
    if found:
        return {"outcome": "FORBIDDEN_KEY", "detail": "a forbidden key is present, so the body is not stored", "offendingKeys": sorted(found)}
    message = doc.get("message") if isinstance(doc, dict) else None
    items = message.get("items") if isinstance(message, dict) else None
    if not isinstance(doc, dict) or doc.get("status") != "ok" or not isinstance(items, list) or any(not isinstance(item, dict) for item in items):
        return {"outcome": "INVALID_ENVELOPE", "detail": "not status ok with message.items a list of objects"}
    if len(items) >= 2:
        return {"outcome": "MULTIPLE_ITEMS", "detail": f"{len(items)} items for rows=1"}
    if not items:
        return {"outcome": NO_MATCH, "detail": "HTTP 200 with zero items for the exact DOI"}
    item = items[0]
    top = sorted(key for key in item if key.lower() in FORBIDDEN_TOP)
    if top:
        return {"outcome": "FORBIDDEN_KEY", "detail": "a forbidden top-level item key is present, so the body is not stored", "offendingKeys": top}
    returned = item.get("DOI")
    if not isinstance(returned, str):
        return {"outcome": "MISSING_OR_NON_STRING_DOI", "detail": "the one item has no string DOI"}
    if returned.lower() != doi.lower():
        return {"outcome": "DOI_MISMATCH", "detail": "the returned DOI differs case-insensitively from the requested DOI", "returnedDoi": returned}
    return {
        "outcome": OK_RECORDED,
        "detail": "",
        "returnedDoi": returned,
        "item": item,
        "unexpectedTopLevelKeys": [key for key in item if key not in SELECT],
    }


def inspect_not_found(body: bytes) -> dict:
    """A 404 body that parses as strict JSON is checked for forbidden keys (FORBIDDEN_KEY: not stored). Any other body is kept."""
    try:
        doc = json.loads(body.decode("utf-8"), object_pairs_hook=_strict_object, parse_constant=_no_constant)
        found: set[str] = set()
        _walk(doc, found)
    except (UnicodeError, ValueError, RecursionError):
        return {"outcome": NOT_FOUND, "detail": "HTTP 404 for the exact DOI; the body is not JSON and is kept as is"}
    if isinstance(doc, dict):
        found |= {key for key in doc if key.lower() in FORBIDDEN_TOP}
    if found:
        return {"outcome": "FORBIDDEN_KEY", "detail": "a forbidden key is present in the 404 body, so the body is not stored", "offendingKeys": sorted(found)}
    return {"outcome": NOT_FOUND, "detail": "HTTP 404 for the exact DOI"}


def _close_quietly(response: Any) -> None:
    if response is not None:
        try:
            response.close()
        except BaseException:
            pass


def minimize(item: dict) -> dict:
    """The item limited to the select names, in the source's key order. Nothing is added or edited."""
    return {key: value for key, value in item.items() if key in SELECT}


def record_line(item: dict) -> bytes:
    """One compact UTF-8 JSON line, without its LF."""
    return _compact(minimize(item))


def retained_headers(headers: Any) -> dict[str, str]:
    kept: dict[str, str] = {}
    if not isinstance(headers, dict):
        return kept
    for name, value in headers.items():
        lowered = str(name).lower()
        if (lowered in HEADER_EXACT or HEADER_PATTERN.match(lowered)) and isinstance(value, str):
            kept[lowered] = value[:HEADER_VALUE_MAX]
    return dict(sorted(kept.items()))


def next_read_size(taken: int, cumulative: int) -> int:
    """The read size allowed BEFORE a read: min(remaining per-body, remaining cumulative, transport maximum). 0 means none."""
    return max(0, min(MAX_BODY_BYTES - taken, MAX_CUMULATIVE_BYTES - cumulative, READ_CHUNK_BYTES))


# ---------------------------------------------------------------------------------------------
# The capture
# ---------------------------------------------------------------------------------------------


class _Stop(Exception):
    def __init__(self, outcome: str, detail: str):
        super().__init__(detail)
        self.outcome = outcome
        self.detail = detail


def _classify_error(exc: BaseException) -> str:
    kind = getattr(exc, "kind", None)
    if isinstance(exc, TimeoutError):
        return "TIMEOUT"
    if kind == "refused":
        return INTERNAL_ERROR
    if kind == "incomplete":
        return "TRUNCATED_BODY"
    if kind in ("protocol", "oversized"):
        return "PROTOCOL_ERROR"
    return "CONNECTION_ERROR"


class BatchFiles:
    """The batch directory in the ignored cache. Every file is created exclusively; nothing is overwritten or removed."""

    def __init__(self, repo_root: Path):
        self.dir = repo_root / BATCH_DIR_REL
        self.requests_fd: Optional[int] = None
        self.lines = 0

    def create(self, marker: dict) -> str:
        """Create the batch directory, then the O_EXCL attempt marker, then requests.jsonl. Return the marker sha256."""
        os.mkdir(self.dir)  # exclusive: FileExistsError when it appeared meanwhile
        data = (json.dumps(marker, sort_keys=True, indent=2) + "\n").encode("utf-8")
        _create_exclusive(self.dir / MARKER_NAME, data)
        self.requests_fd = os.open(self.dir / REQUESTS_NAME, os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_APPEND | getattr(os, "O_NOFOLLOW", 0), 0o644)
        return _sha256(data)

    def emit(self, record: dict) -> None:
        if self.requests_fd is None:
            raise RuntimeError("requests.jsonl is not open")
        view = memoryview(_compact(record, sort_keys=True, ascii_only=True) + b"\n")
        while view:
            written = os.write(self.requests_fd, view)
            view = view[written:]
        os.fsync(self.requests_fd)
        self.lines += 1

    def store_body(self, seq: int, body: bytes) -> str:
        name = f"{seq:02d}.body"
        _create_exclusive(self.dir / name, body)
        return name

    def close(self) -> None:
        if self.requests_fd is not None:
            os.close(self.requests_fd)
            self.requests_fd = None

    def write_batch_record(self, record: dict) -> bytes:
        data = (json.dumps(record, sort_keys=True, indent=2) + "\n").encode("utf-8")
        _create_exclusive(self.dir / BATCH_RECORD_NAME, data)
        return data


class Capture:
    """Run the fixed cohort over an injected transport. Sequential, no retry, no redirect, the first stop skips the rest."""

    def __init__(
        self,
        cohort: list[str],
        transport: Any,
        files: BatchFiles,
        clock: Callable[[], float] = time.monotonic,
        sleeper: Callable[[float], None] = time.sleep,
        now: Callable[[], datetime] = _now,
    ):
        if tuple(cohort) != COHORT or len(cohort) > MAX_GET_ATTEMPTS:
            raise Refusal(["the capture runs only the fixed 33-DOI cohort"])
        self.cohort, self.transport, self.files = list(cohort), transport, files
        self.clock, self.sleeper, self.now = clock, sleeper, now
        self.attempts = 0
        self.cumulative = 0
        self.last_start: Optional[float] = None
        self.starts: list[float] = []
        self.outcomes: list[dict] = []
        self.stop_reason: Optional[str] = None
        self.stop_seq: Optional[int] = None
        self.run_state = "COMPLETE"
        self.failure: Optional[str] = None

    def run(self) -> None:
        for index, doi in enumerate(self.cohort):
            seq = index + 1
            if self.stop_reason is not None:
                reason = {PRECHECK: SKIP_PRECHECK, INTERRUPTED: SKIP_INTERRUPTED}.get(self.stop_reason, SKIP_AFTER_STOP)
                self.files.emit({"event": "skip", "batchId": BATCH_ID, "seq": seq, "doi": doi, "reason": reason})
                continue
            if self.cumulative + MAX_BODY_BYTES > MAX_CUMULATIVE_BYTES:
                self.stop(PRECHECK, seq, "STOPPED")
                self.files.emit({"event": "precheck_stop", "batchId": BATCH_ID, "seq": seq, "doi": doi, "cumulativeBodyBytes": self.cumulative})
                self.files.emit({"event": "skip", "batchId": BATCH_ID, "seq": seq, "doi": doi, "reason": SKIP_PRECHECK})
                continue
            try:
                self.space()
            except BaseException as exc:  # interrupted or failed between requests: nothing in flight
                self.failure = type(exc).__name__
                self.stop(INTERRUPTED, None, "INTERRUPTED")
                self.files.emit({"event": "skip", "batchId": BATCH_ID, "seq": seq, "doi": doi, "reason": SKIP_INTERRUPTED})
                continue
            self.attempt(seq, doi)

    def stop(self, reason: str, seq: Optional[int], state: str) -> None:
        self.stop_reason, self.stop_seq, self.run_state = reason, seq, state

    def space(self) -> None:
        if self.last_start is None:
            return
        for _ in range(1000):  # bounded: a sleeper that returns early is asked again; the request never starts early
            wait = MIN_SECONDS_BETWEEN_STARTS - (self.clock() - self.last_start)
            if wait <= 0:
                return
            self.sleeper(wait)
        raise RuntimeError("the clock did not advance while spacing requests")

    def attempt(self, seq: int, doi: str) -> None:
        url = build_url(doi)
        result = {
            "event": "outcome", "batchId": BATCH_ID, "seq": seq, "doi": doi, "retrievedAt": _utc(self.now()),
            "httpStatus": None, "bodyBytesCounted": 0, "excessBytesDiscarded": 0, "rawBodyByteLength": None, "rawBodySha256": None,
            "bodyFile": None, "responseHeaders": {}, "detail": "", "returnedDoi": None, "unexpectedTopLevelKeys": [], "offendingKeys": [],
        }
        self.files.emit({"event": "start", "batchId": BATCH_ID, "seq": seq, "doi": doi, "url": url, "startedAt": result["retrievedAt"]})
        # The spacing clock is read only now, after the start event is written and fsynced and immediately before the request,
        # so a slow fsync can never shorten the gap between two requests (review finding F3).
        self.attempts += 1
        started = self.clock()
        self.last_start = started
        self.starts.append(started)
        holder: dict = {}
        try:
            outcome = self.exchange_safely(url, result, doi, seq, started, holder)
        except BaseException:  # an exception the outcome cannot record (it propagates; the log keeps the start event)
            _close_quietly(holder.get("response"))
            raise
        pending: Optional[BaseException] = None
        response = holder.get("response")
        if response is not None:
            try:
                response.close()
            except Exception:
                pass
            except BaseException as exc:  # an interruption while closing: record the outcome first, then re-raise (F1)
                pending = exc
                result["detail"] = (result["detail"] + "; " if result["detail"] else "") + "interrupted while closing the response"
        if result["bodyFile"] is None:
            # F1: an outcome that stores no body carries no body hash or length, whatever was read before it failed. The bytes
            # received are still counted, in bodyBytesCounted and in the cumulative total.
            result["rawBodyByteLength"] = None
            result["rawBodySha256"] = None
        result["outcome"] = outcome
        result["cumulativeBodyBytes"] = self.cumulative
        result["finishedAt"] = _utc(self.now())
        self.files.emit(result)
        self.outcomes.append(result)
        if outcome in ATTEMPT_STOPS:
            self.stop(outcome, seq, "INTERRUPTED" if outcome == INTERRUPTED else "STOPPED")
        if pending is not None:
            self.stop(INTERRUPTED, seq, "INTERRUPTED")
            raise pending

    def exchange_safely(self, url: str, result: dict, doi: str, seq: int, started: float, holder: dict) -> str:
        """Send the one request and classify it. Every Exception and KeyboardInterrupt becomes a recorded outcome."""
        try:
            try:
                response = self.transport.request("GET", url, dict(REQUEST_HEADERS), CONNECT_TIMEOUT_SECONDS, READ_TIMEOUT_SECONDS)
            except OSError as exc:
                raise _Stop(_classify_error(exc), f"request failed: {type(exc).__name__}")
            holder["response"] = response
            return self.exchange(response, result, doi, seq, started)
        except _Stop as stop:
            result["detail"] = stop.detail
            return stop.outcome
        except KeyboardInterrupt:
            result["detail"] = "interrupted while the request was in flight"
            return INTERRUPTED
        except Exception as exc:  # a programming error or a local write failure: keep the evidence and stop
            result["detail"] = type(exc).__name__
            self.failure = type(exc).__name__
            return INTERNAL_ERROR

    def exchange(self, response: Any, result: dict, doi: str, seq: int, started: float) -> str:
        status = getattr(response, "status", None)
        result["httpStatus"] = status if _is_int(status) else None
        headers = getattr(response, "headers", {})
        headers = headers if isinstance(headers, dict) else {}
        result["responseHeaders"] = retained_headers(headers)
        if not _is_int(status) or status not in (200, 404):
            raise _Stop("HTTP_STATUS_STOP", f"HTTP {status}; body not read; no redirect is followed")
        encoding = headers.get("content-encoding")
        if encoding is not None and str(encoding).strip().lower() != "identity":
            raise _Stop("PROTOCOL_ERROR", "a compressed body was returned although identity was requested; body not read")
        body = self.read_body(response, headers, result, started)
        result["rawBodyByteLength"] = len(body)
        result["rawBodySha256"] = _sha256(body)
        if status == 404:
            verdict = inspect_not_found(body)
            if verdict["outcome"] != NOT_FOUND:
                result["detail"] = verdict["detail"]
                result["offendingKeys"] = verdict.get("offendingKeys", [])
                return verdict["outcome"]
            result["bodyFile"] = self.files.store_body(seq, body)
            result["detail"] = verdict["detail"]
            return NOT_FOUND
        verdict = inspect_body(body, doi)
        result["detail"] = verdict.get("detail", "")
        result["returnedDoi"] = verdict.get("returnedDoi")
        result["unexpectedTopLevelKeys"] = verdict.get("unexpectedTopLevelKeys", [])
        result["offendingKeys"] = verdict.get("offendingKeys", [])
        if verdict["outcome"] in STORED_BODY_OUTCOMES:
            result["bodyFile"] = self.files.store_body(seq, body)
        else:
            result["rawBodyByteLength"] = None
            result["rawBodySha256"] = None
        return verdict["outcome"]

    def count(self, result: dict, received: int) -> None:
        self.cumulative += received
        result["bodyBytesCounted"] += received

    def read_body(self, response: Any, headers: dict, result: dict, started: float) -> bytes:
        """Read within the allowances. The allowance is computed BEFORE every read and read(n) never asks for more."""
        declared: Optional[int] = None
        length = headers.get("content-length")
        if length is not None:
            if not (isinstance(length, str) and re.fullmatch(r"[0-9]{1,12}", length.strip())):
                raise _Stop("PROTOCOL_ERROR", "the Content-Length header is not one decimal number; body not read")
            declared = int(length.strip())
            if declared > MAX_BODY_BYTES:
                raise _Stop("BODY_OVER_CAP", "the declared Content-Length exceeds the per-body cap; nothing was read")
        chunks: list[bytes] = []
        taken = 0
        setter = getattr(response, "set_read_timeout", None)
        while True:
            remaining = REQUEST_DEADLINE_SECONDS - (self.clock() - started)
            if remaining <= 0:
                raise _Stop("TIMEOUT", "the per-request deadline was exceeded")
            size = next_read_size(taken, self.cumulative)
            if size <= 0:
                if declared is not None and declared == taken:
                    break
                raise _Stop("BODY_OVER_CAP", "the body fills the allowance and its end is not established, so it is treated as over the cap")
            try:
                if callable(setter):
                    # F2: before every read the socket timeout is min(read timeout, remaining deadline), and the transport reads
                    # with at most one receive per call, so one read can never carry the request past its deadline.
                    setter(min(READ_TIMEOUT_SECONDS, remaining))
                data = response.read(size)
            except OSError as exc:
                partial = getattr(exc, "partial", b"")
                partial = bytes(partial) if isinstance(partial, (bytes, bytearray)) else b""
                self.count(result, min(len(partial), size))
                result["excessBytesDiscarded"] += max(0, len(partial) - size)
                raise _Stop(_classify_error(exc), f"read failed: {type(exc).__name__}")
            if not isinstance(data, (bytes, bytearray)):
                raise _Stop("PROTOCOL_ERROR", "the transport returned a non-bytes body chunk")
            if len(data) > size:
                self.count(result, size)
                result["excessBytesDiscarded"] += len(data) - size
                raise _Stop("PROTOCOL_ERROR", "the transport returned more bytes than requested")
            if not data:
                if declared is not None and taken < declared:
                    raise _Stop("TRUNCATED_BODY", "the body ended before its declared Content-Length")
                break
            taken += len(data)
            self.count(result, len(data))
            chunks.append(bytes(data))
            if declared is not None and taken > declared:
                raise _Stop("PROTOCOL_ERROR", "the body is longer than its declared Content-Length")
        return b"".join(chunks)

    def capture_counts(self) -> dict:
        counts = {"okRecorded": 0, "noMatch": 0, "notFound": 0, "stopped": 0}
        for item in self.outcomes:
            key = {OK_RECORDED: "okRecorded", NO_MATCH: "noMatch", NOT_FOUND: "notFound"}.get(item["outcome"], "stopped")
            counts[key] += 1
        counts["skipped"] = len(self.cohort) - len(self.outcomes)
        return counts


# ---------------------------------------------------------------------------------------------
# Gates, plan printing, execution
# ---------------------------------------------------------------------------------------------


def _ignore_rule_present(repo_root: Path) -> bool:
    raw = _regular_file_bytes(repo_root / ".gitignore")
    if raw is None:
        return False
    return any(line.strip() in GITIGNORE_RULES for line in raw.decode("utf-8", "replace").splitlines())


def evaluate_offline_gates(repo_root: Path, script_path: Path) -> dict:
    """Every gate that needs no cache access. --plan uses only these."""
    reasons: list[str] = []
    gates: dict[str, Any] = {"cohort": None, "policy_sha256": None, "order_sha256": None, "hashes": None, "reasons": reasons}
    try:
        gates["cohort"] = derive_cohort(repo_root)
    except Refusal as exc:
        reasons += exc.reasons
    try:
        _policy, gates["policy_sha256"] = load_policy(repo_root)
    except Refusal as exc:
        reasons += exc.reasons
    if gates["policy_sha256"]:
        problems, gates["order_sha256"] = load_order(repo_root, gates["policy_sha256"])
        reasons += problems
    else:
        reasons.append("the order cannot be checked without a valid policy")
    if not _ignore_rule_present(repo_root):
        reasons.append(".gitignore does not ignore datasets/cache/")
    script_bytes = _regular_file_bytes(script_path)
    transport_bytes = _regular_file_bytes(script_path.with_name(TRANSPORT_FILENAME))
    if script_bytes is None or transport_bytes is None:
        reasons.append("the script or its transport module cannot be read, so their hashes cannot be recorded")
    else:
        gates["hashes"] = {"script": _sha256(script_bytes), "transport": _sha256(transport_bytes)}
    return gates


def cache_gate_problems(repo_root: Path) -> list[str]:
    """Execute only: the batch path is clean and no batch exists. Reads directory entries of datasets/cache/crossref/ only."""
    problem = vm.local_cache_path_problem(BATCH_DIR_REL)
    if problem:
        return [f"batch path: {problem}"]
    problems = _no_symlink_components(repo_root, BATCH_DIR_REL)
    if os.path.lexists(repo_root / BATCH_DIR_REL):
        problems.append("the batch directory already exists: the execution is consumed (ONE batch, no resume), nothing is overwritten")
    root = repo_root / CACHE_ROOT
    if root.is_dir() and not root.is_symlink():
        try:
            if any(root.iterdir()):
                problems.append(f"a batch already exists under {CACHE_ROOT} (ONE batch)")
        except OSError:
            problems.append(f"{CACHE_ROOT} cannot be listed")
    return problems


def render_plan(gates: dict) -> list[str]:
    lines = [
        "CROSSREF DOI-COHORT PLAN (offline). No socket is opened, no name is resolved, and datasets/cache/ is not read.",
        f"Batch: {BATCH_ID} (kind {BATCH_KIND}, order {ORDER_ID}, order record {ORDER_PATH})",
        f"Authority: {HUMAN_ORDER['path']} (sha256 {HUMAN_ORDER['sha256']}); final values {AUTHORITY['path']} (sha256 {AUTHORITY['sha256']})",
        f"Request: GET {ENDPOINT_TEMPLATE} with select={','.join(SELECT)}",
        f"Not requested (reported as \"not requested\"): {', '.join(NOT_REQUESTED)}",
        "Access: public pool; no contact address, no mailto; Accept-Encoding identity; host api.crossref.org only.",
        f"Bounds: at most {MAX_GET_ATTEMPTS} GETs, 0 retries, concurrency 1, no redirect, >= {MIN_SECONDS_BETWEEN_STARTS} s between starts, "
        f"timeouts {CONNECT_TIMEOUT_SECONDS} s connect and {READ_TIMEOUT_SECONDS} s read, per-request deadline {REQUEST_DEADLINE_SECONDS} s; "
        f"per-body cap {MAX_BODY_BYTES} B, cumulative cap {MAX_CUMULATIVE_BYTES} B (application-level body bytes).",
        f"Cache (ignored): {BATCH_DIR_REL} with {MARKER_NAME} (O_EXCL, before any socket), {REQUESTS_NAME}, {BATCH_RECORD_NAME}, NN.body",
        f"Tracked output (written by --finalize only): {TRACKED_BASE}.part-NN.jsonl, {META_REL}, {PROVENANCE_REL}",
        "Consumed state: not inspected by --plan (it reads no cache). --execute refuses if the batch directory or marker exists.",
    ]
    cohort = gates["cohort"]
    if cohort is None:
        lines.append("Cohort: could not be derived.")
    else:
        lines.append(f"Cohort: {len(cohort)} DOIs, re-derived from the two registered samples. SHA-256 {_sha256(vm.crossref_cohort_text(cohort))}")
        for seq, doi in enumerate(cohort, start=1):
            lines.append(f"  {seq:02d} GET {build_url(doi)}")
    if gates["hashes"]:
        lines.append(f"Script sha256 {gates['hashes']['script']}; transport sha256 {gates['hashes']['transport']}")
    if gates["policy_sha256"]:
        lines.append(f"Policy sha256 {gates['policy_sha256']}; order sha256 {gates['order_sha256']}")
    if gates["reasons"]:
        lines.append("Execution would be REFUSED before anything is created, because:")
        lines += [f"  - {reason}" for reason in gates["reasons"]]
    else:
        lines.append("Offline gates are clear. --execute additionally checks the manifest batch state and the cache path, and the "
                     "orchestrator runs it only after the code-reviewer APPROVE (H-CR-7, gate A2).")
    return lines


def build_real_transport() -> Any:
    """The only place the real transport is built. Reached only after the attempt marker exists."""
    import crossref_cohort_transport

    return crossref_cohort_transport.HttpsTransport()


def build_batch_record(capture: Capture, files: BatchFiles, gates: dict, marker_sha: str, started_at: str, finished_at: str) -> dict:
    files.close()
    jsonl = (files.dir / REQUESTS_NAME).read_bytes()
    return {
        "recordType": "crossref-doi-cohort-batch-record-v1",
        "batchId": BATCH_ID,
        "batchKind": BATCH_KIND,
        "orderId": ORDER_ID,
        "order": {"path": ORDER_PATH, "sha256": gates["order_sha256"]},
        "policy": {"path": POLICY_PATH, "sha256": gates["policy_sha256"]},
        "workOrder": dict(HUMAN_ORDER),
        "authority": dict(AUTHORITY),
        "scriptSha256": gates["hashes"]["script"],
        "transportSha256": gates["hashes"]["transport"],
        "attemptMarker": {"file": MARKER_NAME, "sha256": marker_sha},
        "cohort": {"size": len(capture.cohort), "sha256": COHORT_SHA256},
        "startedAt": started_at,
        "finishedAt": finished_at,
        "runState": capture.run_state,
        "stopReason": capture.stop_reason or "NONE",
        "stopSeq": capture.stop_seq,
        "failure": capture.failure,
        "getAttempts": capture.attempts,
        "cumulativeBodyBytes": capture.cumulative,
        "captureCounts": capture.capture_counts(),
        "requestHeadersSent": dict(REQUEST_HEADERS),
        "contactAddressSent": False,
        "mailtoUsed": False,
        "bounds": {
            "maxGetAttempts": MAX_GET_ATTEMPTS, "maxBodyBytesPerRequest": MAX_BODY_BYTES, "maxCumulativeBodyBytes": MAX_CUMULATIVE_BYTES,
            "minSecondsBetweenRequestStarts": MIN_SECONDS_BETWEEN_STARTS, "connectTimeoutSeconds": CONNECT_TIMEOUT_SECONDS,
            "readTimeoutSeconds": READ_TIMEOUT_SECONDS, "requestDeadlineSeconds": REQUEST_DEADLINE_SECONDS,
            "unit": "application-level HTTP body bytes returned by read(n) calls, not TCP or TLS traffic",
        },
        "requestsJsonl": {"file": REQUESTS_NAME, "sha256": _sha256(jsonl), "lines": files.lines},
        "bodyFiles": [
            {"file": item["bodyFile"], "bytes": item["rawBodyByteLength"], "sha256": item["rawBodySha256"]}
            for item in capture.outcomes if item["bodyFile"]
        ],
        "statements": list(STATEMENTS),
    }


def execute(
    repo_root: Path,
    gates: dict,
    transport_factory: Optional[Callable[[], Any]],
    clock: Callable[[], float],
    sleeper: Callable[[float], None],
    now: Callable[[], datetime],
) -> int:
    cohort = gates["cohort"]
    for part in ("datasets/cache", CACHE_ROOT.rstrip("/")):
        target = repo_root / part
        if not os.path.lexists(target):
            os.mkdir(target)
    files = BatchFiles(repo_root)
    started_at = _utc(now())
    marker = {
        "recordType": "crossref-doi-cohort-attempt-marker-v1",
        "batchId": BATCH_ID,
        "createdAt": started_at,
        "scriptSha256": gates["hashes"]["script"],
        "transportSha256": gates["hashes"]["transport"],
        "policySha256": gates["policy_sha256"],
        "orderSha256": gates["order_sha256"],
        "cohortSha256": COHORT_SHA256,
        "note": "Created with O_EXCL before any socket or DNS operation. Never removed. Its existence consumes the ONE execution: no resume, no retry, no second batch.",
    }
    marker_sha = files.create(marker)  # the marker exists from here on, whatever happens next
    capture: Optional[Capture] = None
    try:
        transport = (transport_factory or build_real_transport)()
        capture = Capture(cohort, transport, files, clock, sleeper, now)
        capture.run()
    except BaseException as exc:  # the transport could not be built, or an interruption escaped: still consumed
        if capture is None:
            capture = Capture(cohort, None, files, clock, sleeper, now)
            capture.failure = type(exc).__name__
            capture.stop(INTERRUPTED, None, "INTERRUPTED")
            for seq, doi in enumerate(cohort, start=1):
                try:
                    files.emit({"event": "skip", "batchId": BATCH_ID, "seq": seq, "doi": doi, "reason": SKIP_INTERRUPTED})
                except BaseException:
                    break
        else:
            capture.failure = type(exc).__name__
            capture.stop(INTERRUPTED, capture.stop_seq, "INTERRUPTED")
    record = build_batch_record(capture, files, gates, marker_sha, started_at, _utc(now()))
    data = files.write_batch_record(record)
    print(f"batch {record['runState']}: {capture.attempts} GET attempts, {capture.cumulative} body bytes counted (application level), stop reason {record['stopReason']}")
    print(f"batch-record.json sha256 {_sha256(data)}; requests.jsonl sha256 {record['requestsJsonl']['sha256']}; attempt marker sha256 {marker_sha}")
    print(f"The execution is CONSUMED ({BATCH_DIR_REL}{MARKER_NAME} exists and is never removed). The order record is not edited.")
    if capture.run_state == "INTERRUPTED" or capture.failure:
        print(f"the execution did not run to its end: {capture.failure or capture.stop_reason}", file=sys.stderr)
        return EXIT_FAILED
    return EXIT_OK


# ---------------------------------------------------------------------------------------------
# Finalization (offline, from this batch's retained artifacts only)
# ---------------------------------------------------------------------------------------------


def presence_counts(items: list) -> dict:
    """Field-presence counts over item objects. Fields outside the select list are reported as not requested."""
    authors = [author for item in items if isinstance(item.get("author"), list) for author in item["author"]]
    people = [author for author in authors if isinstance(author, dict)]
    affiliations = [entry for author in people if isinstance(author.get("affiliation"), list) for entry in author["affiliation"]]

    def nonblank_strings(value: Any) -> list:
        return [entry for entry in value if isinstance(entry, str) and entry.strip()] if isinstance(value, list) else []

    def non_ascii(author: dict) -> bool:
        return any(isinstance(author.get(name), str) and not author[name].isascii() for name in ("given", "family", "name"))

    def orcid_form(prefix: str) -> int:
        return sum(1 for author in people if isinstance(author.get("ORCID"), str) and author["ORCID"].startswith(prefix))

    def ror(entry: Any) -> bool:
        ids = entry.get("id") if isinstance(entry, dict) else None
        return isinstance(ids, list) and any(isinstance(node, dict) and str(node.get("id-type", "")).lower() == "ror" for node in ids)

    with_orcid = sum(1 for author in people if "ORCID" in author)
    https_form, http_form = orcid_form("https://orcid.org/"), orcid_form("http://orcid.org/")
    return {
        "records": len(items),
        "top_level_key_present": {name: sum(1 for item in items if name in item) for name in SELECT},
        "records_with_unexpected_top_level_keys": sum(1 for item in items if any(key not in SELECT for key in item)),
        "title_multi_member": sum(1 for item in items if len(nonblank_strings(item.get("title"))) > 1),
        "title_absent_or_blank": sum(1 for item in items if not nonblank_strings(item.get("title"))),
        "container_title_multi_member": sum(1 for item in items if len(nonblank_strings(item.get("container-title"))) > 1),
        "container_title_absent_or_blank": sum(1 for item in items if not nonblank_strings(item.get("container-title"))),
        "issn_multi_value": sum(1 for item in items if isinstance(item.get("ISSN"), list) and len(item["ISSN"]) > 1),
        "isbn_multi_value": sum(1 for item in items if isinstance(item.get("ISBN"), list) and len(item["ISBN"]) > 1),
        "issued_year_present": sum(
            1 for item in items
            if isinstance(item.get("issued"), dict) and isinstance(item["issued"].get("date-parts"), list) and item["issued"]["date-parts"]
            and isinstance(item["issued"]["date-parts"][0], list) and item["issued"]["date-parts"][0] and _is_int(item["issued"]["date-parts"][0][0])
        ),
        "date_field_present": {name: sum(1 for item in items if isinstance(item.get(name), dict)) for name in DATE_FIELDS},
        "records_with_author_list": sum(1 for item in items if isinstance(item.get("author"), list) and item["author"]),
        "authors_total": len(authors),
        "author_non_object": len(authors) - len(people),
        "author_given": sum(1 for author in people if "given" in author),
        "author_family": sum(1 for author in people if "family" in author),
        "author_organization_name": sum(1 for author in people if "name" in author),
        "author_sequence_missing": sum(1 for author in people if "sequence" not in author),
        "author_sequence_first": sum(1 for author in people if author.get("sequence") == "first"),
        "author_sequence_additional": sum(1 for author in people if author.get("sequence") == "additional"),
        "author_non_ascii_name": sum(1 for author in people if non_ascii(author)),
        "author_orcid": with_orcid,
        "author_orcid_https_form": https_form,
        "author_orcid_http_form": http_form,
        "author_orcid_other_form": with_orcid - https_form - http_form,
        "author_authenticated_orcid": sum(1 for author in people if "authenticated-orcid" in author),
        "author_with_affiliation": sum(1 for author in people if isinstance(author.get("affiliation"), list) and author["affiliation"]),
        "affiliation_entries": len(affiliations),
        "affiliation_with_name": sum(1 for entry in affiliations if isinstance(entry, dict) and "name" in entry),
        "affiliation_with_ror_id": sum(1 for entry in affiliations if ror(entry)),
        "not_requested": {name: "not requested" for name in NOT_REQUESTED},
    }


def _load_artifacts(batch_dir: Path) -> tuple[list[dict], Optional[dict], bytes, bytes]:
    marker = _regular_file_bytes(batch_dir / MARKER_NAME, 65536)
    if marker is None:
        raise Refusal(["the attempt marker is absent: nothing was executed, so there is nothing to finalize"])
    jsonl = _regular_file_bytes(batch_dir / REQUESTS_NAME, REQUESTS_MAX_BYTES)
    if jsonl is None:
        raise Refusal([f"{REQUESTS_NAME} is absent, not a regular file, or larger than {REQUESTS_MAX_BYTES} bytes"])
    events: list[dict] = []
    for number, line in enumerate(jsonl.split(b"\n"), start=1):
        if not line:
            continue
        try:
            event = json.loads(line.decode("ascii"), object_pairs_hook=_strict_object)
        except (UnicodeDecodeError, ValueError):
            if number == len(jsonl.split(b"\n")) and not jsonl.endswith(b"\n"):
                break  # a torn last line from a hard interruption carries no recorded outcome
            raise FinalizeFailure(f"{REQUESTS_NAME} line {number} is not JSON")
        if not isinstance(event, dict) or event.get("batchId") != BATCH_ID:
            raise FinalizeFailure(f"{REQUESTS_NAME} line {number} does not belong to {BATCH_ID}")
        events.append(event)
    record_bytes = _regular_file_bytes(batch_dir / BATCH_RECORD_NAME, 1024 * 1024)
    record = None
    state = "ABSENT"
    if record_bytes is not None and not record_bytes.strip():
        state = "EMPTY"
    elif record_bytes is not None:
        try:
            record = json.loads(record_bytes.decode("utf-8"))
            state = "PRESENT" if isinstance(record, dict) else "UNPARSEABLE"
        except (UnicodeDecodeError, ValueError):
            state = "UNPARSEABLE"  # a write cut short: the run did not end normally, so the log is the authority
        if state != "PRESENT":
            record = None
    return events, (record, state), jsonl, marker


def reconstruct(events: list[dict], cohort: list[str]) -> dict[int, dict]:
    """Per cohort seq: the recorded start, outcome and skip events, checked against the cohort order and the stop rule."""
    per: dict[int, dict] = {seq: {} for seq in range(1, len(cohort) + 1)}
    for event in events:
        kind, seq = event.get("event"), event.get("seq")
        if kind not in ("start", "outcome", "skip", "precheck_stop") or not _is_int(seq) or seq not in per:
            raise FinalizeFailure(f"unexpected event {kind!r} for seq {seq!r}")
        if event.get("doi") != cohort[seq - 1]:
            raise FinalizeFailure(f"seq {seq} names a DOI outside the cohort order")
        if kind in per[seq]:
            raise FinalizeFailure(f"seq {seq} records {kind} twice")
        per[seq][kind] = event
    attempted = [seq for seq, item in per.items() if "start" in item]
    if attempted != list(range(1, len(attempted) + 1)):
        raise FinalizeFailure("attempts must be the first cohort DOIs, in order")
    stopped_at = None
    for seq in attempted:
        item = per[seq]
        if "skip" in item or "precheck_stop" in item:
            raise FinalizeFailure(f"seq {seq} is both attempted and skipped")
        if "outcome" not in item and seq != attempted[-1]:
            raise FinalizeFailure(f"seq {seq} has no outcome although a later request started")
        outcome = item.get("outcome", {}).get("outcome")
        if stopped_at is not None:
            raise FinalizeFailure(f"seq {seq} was attempted after the stop at seq {stopped_at}")
        if outcome is None or outcome in ATTEMPT_STOPS:
            stopped_at = seq
        elif outcome not in CAPTURE_CONTINUE:
            raise FinalizeFailure(f"seq {seq} records an unknown outcome {outcome!r}")
    for seq, item in per.items():
        if "precheck_stop" in item and "skip" not in item:
            raise FinalizeFailure(f"seq {seq} records a pre-check stop without its skip")
        if "outcome" in item and "start" not in item:
            raise FinalizeFailure(f"seq {seq} records an outcome without a start")
    return per


def _verify_body(batch_dir: Path, outcome_event: dict, doi: str) -> Optional[bytes]:
    outcome = outcome_event.get("outcome")
    name = outcome_event.get("bodyFile")
    seq = outcome_event["seq"]
    if outcome in STORED_BODY_OUTCOMES:
        if name != f"{seq:02d}.body":
            raise FinalizeFailure(f"seq {seq} ({outcome}) must name its stored body {seq:02d}.body")
        body = _regular_file_bytes(batch_dir / name, MAX_BODY_BYTES)
        if body is None:
            raise FinalizeFailure(f"the body file {name} is absent, not regular, or over the per-body cap")
        if len(body) != outcome_event.get("rawBodyByteLength") or _sha256(body) != outcome_event.get("rawBodySha256"):
            raise FinalizeFailure(f"the body file {name} does not match its recorded length and sha256")
        if outcome == NOT_FOUND:
            if outcome_event.get("httpStatus") != 404:
                raise FinalizeFailure(f"seq {seq} NOT_FOUND must record HTTP 404")
            if inspect_not_found(body)["outcome"] != NOT_FOUND:
                raise FinalizeFailure(f"the 404 body of seq {seq} does not re-inspect as NOT_FOUND")
        else:
            if outcome_event.get("httpStatus") != 200:
                raise FinalizeFailure(f"seq {seq} {outcome} must record HTTP 200")
            if inspect_body(body, doi)["outcome"] != outcome:
                raise FinalizeFailure(f"the body of seq {seq} does not re-inspect as {outcome}")
        return body
    if name is not None or outcome_event.get("rawBodySha256") is not None or outcome_event.get("rawBodyByteLength") is not None:
        raise FinalizeFailure(f"seq {seq} ({outcome}) stores no body, so it names no body file and no body hash")
    return None


def assign_tracked(records: list[tuple[str, bytes]]) -> tuple[dict[str, str], list[list[bytes]]]:
    """The 08 tracked-output rule over (doi, line-without-LF) in cohort order. Returns (disposition by DOI, parts)."""
    disposition: dict[str, str] = {}
    parts: list[list[bytes]] = []
    part_size = 0
    used = 0
    closed = False
    for doi, line in records:
        size = len(line) + 1
        if size > MAX_FILE_BYTES:
            disposition[doi] = "RECORD_OVER_PART_CAP"
            continue
        if closed or used + size > RECORD_BUDGET:
            disposition[doi] = "TRACKED_CAP_EXCLUDED"
            closed = True
            continue
        if not parts or part_size + size > MAX_FILE_BYTES:
            parts.append([])
            part_size = 0
        parts[-1].append(line)
        part_size += size
        used += size
        disposition[doi] = vm.CR_KEPT
    return disposition, parts


def provenance_line(doi: str, outcome: str, status: Any, retrieved_at: Any, digest: Any, length: Any, kept: Any) -> bytes:
    values = (doi, outcome, status, retrieved_at, digest, length, kept)
    return _compact(dict(zip(vm.CR_PROVENANCE_FIELDS, values)), ascii_only=True)


def build_meta(
    run: dict, accounting: dict, parts: list[dict], provenance: dict, presence: dict, not_covered: list[dict], hashes: dict
) -> bytes:
    meta = {
        "sidecar_schema": vm.CR_SAMPLE_SIDECAR_SCHEMA,
        "batch_kind": BATCH_KIND,
        "batch_id": BATCH_ID,
        "order_id": ORDER_ID,
        "label": vm.CR_SAMPLE_LABEL,
        "synthetic": False,
        "dblp_derived": False,
        "representative": False,
        "counts_as_real_linkage": False,
        "order": {"path": ORDER_PATH, "sha256": hashes["order"]},
        "policy": {"path": POLICY_PATH, "sha256": hashes["policy"]},
        "work_order": dict(HUMAN_ORDER),
        "authority": dict(AUTHORITY),
        "script_sha256": hashes["script"],
        "transport_sha256": hashes["transport"],
        "finalizer_sha256": hashes["finalizer"],
        "requests_jsonl_sha256": hashes["requests_jsonl"],
        "attempt_marker_sha256": hashes["marker"],
        "batch_record_sha256": hashes["batch_record"],
        "cohort": {"size": COHORT_SIZE, "sha256": COHORT_SHA256},
        "request": {"endpoint_template": ENDPOINT_TEMPLATE, "select": list(SELECT), "not_requested": list(NOT_REQUESTED)},
        "caps": {
            "max_get_attempts": MAX_GET_ATTEMPTS, "max_body_bytes_per_request": MAX_BODY_BYTES, "max_cumulative_body_bytes": MAX_CUMULATIVE_BYTES,
            **TRACKED,
        },
        "run": run,
        "accounting": accounting,
        "parts": parts,
        "provenance_file": provenance,
        "field_presence": presence,
        "not_covered": not_covered,
        "license": {"spdx": LICENSE_SPDX},
        "attribution": ATTRIBUTION,
        "statements": list(STATEMENTS),
    }
    return _compact(meta, sort_keys=True, ascii_only=True) + b"\n"


def compute_final(repo_root: Path, gates: dict, finalizer_sha: str) -> dict:
    """Everything --finalize writes, computed in memory from this batch's retained artifacts. Raises on any inconsistency."""
    batch_dir = repo_root / BATCH_DIR_REL
    if batch_dir.is_symlink() or not batch_dir.is_dir():
        raise Refusal([f"{BATCH_DIR_REL} is absent or not a directory: nothing to finalize"])
    events, (record, record_state), jsonl, marker_bytes = _load_artifacts(batch_dir)
    try:
        marker = json.loads(marker_bytes.decode("utf-8"))
    except (UnicodeDecodeError, ValueError):
        raise FinalizeFailure("the attempt marker is not JSON")
    if not isinstance(marker, dict) or marker.get("batchId") != BATCH_ID or marker.get("cohortSha256") != COHORT_SHA256:
        raise FinalizeFailure("the attempt marker does not belong to this batch and cohort")
    cohort = gates["cohort"]
    per = reconstruct(events, cohort)
    matching: list[dict] = []
    candidates: list[tuple[str, bytes]] = []
    attempts: list[dict] = []
    cumulative = 0
    complete_bytes = True
    stop_reason, stop_doi = None, None
    for seq, doi in enumerate(cohort, start=1):
        item = per[seq]
        if "start" not in item:
            if "skip" in item and _is_int(item.get("precheck_stop", {}).get("seq")):
                stop_reason, stop_doi = PRECHECK, doi
            continue
        outcome_event = item.get("outcome")
        if outcome_event is None:
            attempts.append({"doi": doi, "outcome": INTERRUPTED, "status": None, "at": item["start"].get("startedAt"), "sha": None, "len": None})
            complete_bytes = False
            stop_reason, stop_doi = INTERRUPTED, doi
            continue
        counted = outcome_event.get("bodyBytesCounted")
        if not _is_int(counted) or counted < 0 or counted > MAX_BODY_BYTES:
            raise FinalizeFailure(f"seq {seq} records an invalid bodyBytesCounted")
        cumulative += counted
        body = _verify_body(batch_dir, outcome_event, doi)
        outcome = outcome_event["outcome"]
        attempts.append({
            "doi": doi, "outcome": outcome, "status": outcome_event.get("httpStatus"), "at": outcome_event.get("retrievedAt"),
            "sha": outcome_event.get("rawBodySha256"), "len": outcome_event.get("rawBodyByteLength"),
        })
        if outcome == OK_RECORDED:
            found = inspect_body(body, doi)["item"]
            matching.append(found)
            candidates.append((doi, record_line(found)))
        if outcome in ATTEMPT_STOPS:
            stop_reason, stop_doi = outcome, doi
    if cumulative > MAX_CUMULATIVE_BYTES:
        raise FinalizeFailure("the recorded body bytes exceed the cumulative cap")
    attempted = len(attempts)
    skipped_events = sum(1 for item in per.values() if "skip" in item)
    log_stop_reason = stop_reason or "NONE"
    if record is None:
        # No usable batch record (absent, empty or cut short): the run did not end normally, so it is INTERRUPTED and the
        # retained log is the authority. Bytes of an attempt without an outcome line are unknown (cumulative_body_bytes_complete).
        stop_reason = INTERRUPTED
    else:
        if record.get("batchId") != BATCH_ID:
            raise FinalizeFailure(f"{BATCH_RECORD_NAME} names another batch")
        if _sha256(jsonl) != (record.get("requestsJsonl") or {}).get("sha256"):
            raise FinalizeFailure(f"{BATCH_RECORD_NAME} names another {REQUESTS_NAME} sha256")
        recorded_attempts, recorded_bytes = record.get("getAttempts"), record.get("cumulativeBodyBytes")
        if not (_is_int(recorded_attempts) and _is_int(recorded_bytes)):
            raise FinalizeFailure(f"{BATCH_RECORD_NAME} has no integer getAttempts and cumulativeBodyBytes")
        if record.get("runState") == "INTERRUPTED":
            # An interruption may follow a recorded stop (the stopping line stays on its provenance line), and it may leave a
            # start event without its outcome line. The record's count of bytes is complete and at least the log's sum.
            if recorded_attempts > attempted or recorded_bytes < cumulative:
                raise FinalizeFailure(f"{BATCH_RECORD_NAME} counts disagree with the retained requests")
            cumulative, complete_bytes = recorded_bytes, True
            stop_reason = INTERRUPTED
        else:
            for key, value in (("getAttempts", attempted), ("cumulativeBodyBytes", cumulative)):
                if record.get(key) != value:
                    raise FinalizeFailure(f"{BATCH_RECORD_NAME} {key} disagrees with the retained requests ({record.get(key)!r} != {value!r})")
            expected_state = "COMPLETE" if stop_reason is None else "STOPPED"
            if record.get("runState") != expected_state or record.get("stopReason") != (stop_reason or "NONE"):
                raise FinalizeFailure(f"{BATCH_RECORD_NAME} run state disagrees with the retained requests")
            if attempted + skipped_events != len(cohort):
                raise FinalizeFailure("a batch that ran to its end lists every cohort DOI as attempted or skipped")
    if stop_reason is None:
        run_state = "COMPLETE"
    elif stop_reason == INTERRUPTED:
        run_state = "INTERRUPTED"
    else:
        run_state = "STOPPED"
    disposition, part_lines = assign_tracked(candidates)
    lines: list[bytes] = []
    accounting = {key: 0 for key in vm.CR_ACCOUNTING_KEYS}
    kept_hashes = {doi: _sha256(line) for doi, line in candidates if disposition.get(doi) == vm.CR_KEPT}
    for entry in attempts:
        outcome = disposition.get(entry["doi"], entry["outcome"]) if entry["outcome"] == OK_RECORDED else entry["outcome"]
        accounting[vm.CR_ACCOUNTING_OF.get(outcome, "stopped")] += 1
        bodyless = outcome in BODYLESS_STOPS
        lines.append(provenance_line(
            entry["doi"], outcome, entry["status"], entry["at"], None if bodyless else entry["sha"], None if bodyless else entry["len"],
            kept_hashes.get(entry["doi"]),
        ))
        entry["final"] = outcome
    accounting["skipped"] = len(cohort) - attempted
    if sum(accounting.values()) != len(cohort):
        raise FinalizeFailure("the accounting identity does not hold")
    provenance_bytes = b"".join(line + b"\n" for line in lines)
    part_bytes = [b"".join(line + b"\n" for line in part) for part in part_lines]
    parts = [
        {"path": f"{TRACKED_BASE}.part-{index:02d}.jsonl", "sha256": _sha256(data), "bytes": len(data), "records": len(part)}
        for index, (data, part) in enumerate(zip(part_bytes, part_lines), start=1)
    ]
    final_of = {entry["doi"]: entry for entry in attempts}
    not_covered = [
        {"doi": doi, "outcome": final_of[doi]["final"] if doi in final_of else "SKIPPED", "http_status": final_of[doi]["status"] if doi in final_of else None}
        for doi in cohort if not (doi in final_of and final_of[doi]["final"] == vm.CR_KEPT)
    ]
    kept_items = [json.loads(line.decode("utf-8")) for part in part_lines for line in part]
    record_sha = _sha256((batch_dir / BATCH_RECORD_NAME).read_bytes()) if record is not None else None
    run = {
        "run_state": run_state,
        "stop_reason": stop_reason or "NONE",
        "stop_doi": stop_doi,
        "get_attempts": attempted,
        "cumulative_body_bytes": cumulative,
        "cumulative_body_bytes_complete": complete_bytes,
        "batch_record_state": record_state,
        "log_stop_reason": log_stop_reason,
        "started_at": marker.get("createdAt"),
        "finished_at": (record or {}).get("finishedAt") or (attempts[-1]["at"] if attempts else marker.get("createdAt")),
    }
    hashes = {
        "order": gates["order_sha256"], "policy": gates["policy_sha256"], "script": marker.get("scriptSha256"),
        "transport": marker.get("transportSha256"), "finalizer": finalizer_sha, "requests_jsonl": _sha256(jsonl),
        "marker": _sha256(marker_bytes), "batch_record": record_sha,
    }
    presence = {"matching_responses": presence_counts(matching), "kept_records": presence_counts(kept_items)}
    provenance = {"path": PROVENANCE_REL, "sha256": _sha256(provenance_bytes), "bytes": len(provenance_bytes), "lines": len(lines)}
    meta_bytes = build_meta(run, dict(accounting, total=len(cohort)), parts, provenance, presence, not_covered, hashes)
    if len(meta_bytes) + len(provenance_bytes) > SIDECAR_BUDGET or len(meta_bytes) > MAX_FILE_BYTES or len(provenance_bytes) > MAX_FILE_BYTES:
        raise FinalizeFailure(f"the sidecar ({len(meta_bytes)} + {len(provenance_bytes)} B) would exceed its {SIDECAR_BUDGET} B budget: finalization fails, nothing is dropped")
    if sum(len(data) for data in part_bytes) > RECORD_BUDGET or any(len(data) > MAX_FILE_BYTES for data in part_bytes):
        raise FinalizeFailure("the record parts would exceed their budget")
    return {
        "meta": meta_bytes, "provenance": provenance_bytes, "parts": part_bytes, "accounting": accounting, "run": run, "hashes": hashes,
        "presence": presence, "part_entries": parts,
    }


def registration(final: dict) -> dict:
    """Values for the A4 manifest update. Printed only: the manifest is never edited by this script."""
    hashes, run = final["hashes"], final["run"]
    execution = {
        "started_at": run["started_at"], "finished_at": run["finished_at"], "consumed_state": "CONSUMED", "run_state": run["run_state"],
        "stop_reason": run["stop_reason"], "get_attempts": run["get_attempts"], "cumulative_body_bytes": run["cumulative_body_bytes"],
        "body_bytes_unit": "application-level HTTP body bytes returned by read(n) calls, not TCP or TLS traffic",
        "accounting": dict(final["accounting"]), "script_sha256": hashes["script"], "transport_sha256": hashes["transport"],
        "requests_jsonl_sha256": hashes["requests_jsonl"], "attempt_marker_sha256": hashes["marker"],
    }
    samples = []
    for index, part in enumerate(final["part_entries"], start=1):
        provenance = {
            "capture_batch_id": BATCH_ID, "part_index": index, "part_sha256": part["sha256"], "part_bytes": part["bytes"],
            "part_records": part["records"], "sidecar_sha256": _sha256(final["meta"]), "provenance_sha256": _sha256(final["provenance"]),
            "policy_sha256": hashes["policy"], "order_sha256": hashes["order"], "script_sha256": hashes["script"],
            "transport_sha256": hashes["transport"], "requests_jsonl_sha256": hashes["requests_jsonl"],
            "endpoint_template": ENDPOINT_TEMPLATE, "license_spdx": LICENSE_SPDX, "attribution": ATTRIBUTION, "not_measured": NOT_MEASURED,
        }
        if hashes["batch_record"]:
            provenance["batch_record_sha256"] = hashes["batch_record"]
        samples.append({
            "sample_id": f"{BATCH_ID}-part-{index:02d}", "path": part["path"], "sidecar_path": META_REL, "provenance_path": PROVENANCE_REL,
            "source": "crossref", "classification": "REAL_SOURCE_SAMPLE", "sample_kind": vm.CR_SAMPLE_KIND, "label": vm.CR_SAMPLE_LABEL,
            "synthetic": False, "representative": False, "counts_as_real_linkage": False, "counts_as_acquisition_traffic": False,
            "dblp_derived": False, "acquisition_mode": "LIVE_API", "provenance": provenance,
        })
    batch_record = {"path": f"{BATCH_DIR_REL}{BATCH_RECORD_NAME}", "sha256": hashes["batch_record"]} if hashes["batch_record"] else None
    return {"execution": execution, "batch_record": batch_record, "real_samples": samples}


def finalize(repo_root: Path, gates: dict, finalizer_sha: str) -> int:
    final = compute_final(repo_root, gates, finalizer_sha)
    accounting = final["accounting"]
    print(f"run {final['run']['run_state']}, stop reason {final['run']['stop_reason']}, {final['run']['get_attempts']} GET attempts, "
          f"{final['run']['cumulative_body_bytes']} body bytes counted")
    print("accounting: " + ", ".join(f"{key} {value}" for key, value in accounting.items()) + f" (total {sum(accounting.values())})")
    if accounting["records_kept"] == 0:
        print("No record was kept, so no tracked file is written. Meta and provenance content for the evidence record follow.")
        print(final["meta"].decode("utf-8"), end="")
        print(final["provenance"].decode("utf-8"), end="")
        print(json.dumps(registration(final), sort_keys=True))
        return EXIT_OK
    targets = [repo_root / f"{TRACKED_BASE}.part-{index:02d}.jsonl" for index in range(1, len(final["parts"]) + 1)]
    targets += [repo_root / PROVENANCE_REL, repo_root / META_REL]
    existing = [str(path.relative_to(repo_root)) for path in targets if os.path.lexists(path)]
    if existing:
        raise Refusal([f"a tracked output already exists, nothing is overwritten: {', '.join(existing)}"])
    problems = _no_symlink_components(repo_root, TRACKED_DIR_REL)
    if problems:
        raise Refusal(problems)
    if not os.path.lexists(repo_root / TRACKED_DIR_REL):
        os.mkdir(repo_root / TRACKED_DIR_REL)
    for path, data in zip(targets, final["parts"] + [final["provenance"], final["meta"]]):
        _create_exclusive(path, data)
        print(f"wrote {path.relative_to(repo_root)} ({len(data)} B, sha256 {_sha256(data)})")
    print("manifest registration values (A4; the manifest is not edited by this script):")
    print(json.dumps(registration(final), sort_keys=True))
    return EXIT_OK


# ---------------------------------------------------------------------------------------------
# Entry point
# ---------------------------------------------------------------------------------------------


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
        description="ONE bounded Crossref DOI-cohort batch (Phase 4G, H-CR-1..9). Default is --plan.",
        epilog="Exit codes: 0 done; 2 usage; 4 refused before anything was created or written; 5 the execution did not run to "
        "its end (still CONSUMED) or the finalization failed.",
        allow_abbrev=False,
    )
    group = parser.add_mutually_exclusive_group()
    group.add_argument("--plan", action="store_true", help="offline plan: no socket, no cache access (the default)")
    group.add_argument("--execute", action="store_true", help="THE single execution; needs --confirm-batch")
    group.add_argument("--finalize", action="store_true", help="offline: write the tracked files from this batch's retained artifacts; needs --confirm-batch")
    parser.add_argument("--confirm-batch", metavar="BATCH_ID", help=f"must be {BATCH_ID} for --execute and --finalize")
    try:
        args = parser.parse_args(argv)
    except SystemExit as exc:
        return EXIT_USAGE if exc.code else EXIT_OK
    script = script_path or Path(__file__).resolve()
    if (args.execute or args.finalize) and args.confirm_batch != BATCH_ID:
        print(f"ERROR: --execute and --finalize need --confirm-batch {BATCH_ID}", file=sys.stderr)
        return EXIT_USAGE
    if not (args.execute or args.finalize) and args.confirm_batch is not None:
        print("ERROR: --confirm-batch is used only with --execute or --finalize", file=sys.stderr)
        return EXIT_USAGE
    gates = evaluate_offline_gates(repo_root, script)
    if not (args.execute or args.finalize):
        print("\n".join(render_plan(gates)))
        return EXIT_OK
    reasons = list(gates["reasons"])
    if args.execute:
        if not reasons:
            reasons += manifest_batch_problems(repo_root, gates["order_sha256"], gates["policy_sha256"])
            reasons += cache_gate_problems(repo_root)
        if reasons:
            print("REFUSED: the execution is not started. No marker was created, no socket was opened, nothing was written.", file=sys.stderr)
            for reason in reasons:
                print(f"  - {reason}", file=sys.stderr)
            return EXIT_REFUSED
        try:
            return execute(repo_root, gates, transport_factory, clock, sleeper, now)
        except FileExistsError as exc:
            print(f"REFUSED: {exc}. The batch already exists; nothing was overwritten.", file=sys.stderr)
            return EXIT_REFUSED
    if reasons:
        print("REFUSED: the finalization is not started. Nothing was written.", file=sys.stderr)
        for reason in reasons:
            print(f"  - {reason}", file=sys.stderr)
        return EXIT_REFUSED
    try:
        return finalize(repo_root, gates, gates["hashes"]["script"])
    except Refusal as exc:
        print("REFUSED: the finalization is not started. Nothing was written.", file=sys.stderr)
        for reason in exc.reasons:
            print(f"  - {reason}", file=sys.stderr)
        return EXIT_REFUSED
    except FinalizeFailure as exc:
        print(f"FAILED: {exc}. No tracked file was written.", file=sys.stderr)
        return EXIT_FAILED


if __name__ == "__main__":
    sys.exit(main())
