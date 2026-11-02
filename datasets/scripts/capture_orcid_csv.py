#!/usr/bin/env python3
"""ONE public ORCID CSV-search lookup (Phase 3I, work order 3I-DATASET-1). Exactly one iD, one GET attempt.

Default behaviour (no flags, or --dry-run) is a local plan: no network, no file written, no directory created. It prints the
exact request, the bounds and the reasons execution would be refused.

Execution needs the flag --execute-lookup and refuses BEFORE any network use or directory creation unless every gate is clear:
  - the policy file datasets/sampling-policy/orcid-csv-2026-11-02.json parses and repeats the constants in this script;
  - the order record datasets/acquisition-orders/orcid-csv-2026-11-02.yaml has order_status ISSUED, records the human work-order
    sha256 and the policy sha256, both equal the files on disk, and the work-order sha256 equals the constant here;
  - the input iD, re-derived from the registered DBLP subset (its sha256 checked against the manifest entry
    dblp-real-prefix-subset-v2; every author orcid attribute extracted and checksum-validated, mod 11-2), is EXACTLY
    0000-0002-3950-3209 and nothing else (no iD from OpenAlex or Crossref, no name or affiliation search);
  - .gitignore ignores datasets/cache/, no component of the batch path is a link, the batch directory
    datasets/cache/orcid-csv/orcid-csv-2026-11-02-b1/ does not exist (it is created exclusively), and no earlier orcid-csv batch exists.

The one request:
  GET https://pub.orcid.org/v3.0/csv-search/?q=orcid:0000-0002-3950-3209&rows=1&fl=orcid,given-names,family-name
  Accept: text/csv, Accept-Encoding: identity, the generic User-Agent of the Phase 3H pilot, no contact address.
  No Authorization, no cookies, no token, no credentials, no account.

Bounds, fixed in code and not relaxable through the policy file:
  - exactly ONE GET attempt, verified HTTPS to pub.orcid.org on port 443 only, connect timeout 15 s, read timeout 30 s;
  - at most 262,144 (256 KiB) response-body bytes, the remaining allowance computed BEFORE each read so read(n) never asks for more.
    These are APPLICATION-LEVEL body-byte bounds, not TCP or TLS traffic bounds;
  - no redirect, no retry, no pagination, no endpoint switching, no Crossref or OpenAlex request path (none exists in this script).

The outcome is recorded and the script stops. The order record is never edited after issuance: the lookup is consumed once its
batch directory exists. The network is reached only through an injectable transport object.

Exit codes:
  0  dry-run plan printed, or the lookup ran and the outcome is OK_RECORDED
  2  usage error
  4  execution refused before any network use
  5  the lookup failed internally after the request, partial evidence kept
  6  the lookup ran and the outcome was recorded, but it is not OK_RECORDED (NO_MATCH, AMBIGUOUS_OR_UNEXPECTED_ID,
     UNSUPPORTED_FORMAT, an HTTP error, a timeout, a network error or BODY_LIMIT); nothing further is done

Run with -B:  python3 -B datasets/scripts/capture_orcid_csv.py
Execute:      python3 -B datasets/scripts/capture_orcid_csv.py --execute-lookup
"""
from __future__ import annotations

import argparse
import csv
import hashlib
import io
import json
import os
import re
import sys
import time
import xml.etree.ElementTree as ET
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Callable, Optional

import validate_manifest as vm

EXIT_OK = 0
EXIT_USAGE = 2
EXIT_REFUSED = 4
EXIT_FAILED = 5
EXIT_STOPPED = 6

ORCID_ID = "0000-0002-3950-3209"
ORDER_ID = "orcid-csv-2026-11-02"
BATCH_ID = "orcid-csv-2026-11-02-b1"
ORDER_PATH = "datasets/acquisition-orders/orcid-csv-2026-11-02.yaml"
ORDER_SCHEMA = "orcid-csv-order-v1"
POLICY_PATH = "datasets/sampling-policy/orcid-csv-2026-11-02.json"
POLICY_VERSION = "orcid-csv-policy-v1"
WORK_ORDER_PATH = "docs/agent-runs/phase-03/phase-3i-closure/00-work-order.txt"
WORK_ORDER_SHA256 = "39d1808065c8d8ec8f1f8f5123a60b8c3b67bf6bbe08df62a7bb5e56c95ace7d"
MANIFEST_PATH = "datasets/dataset-manifest.yaml"
SUBSET_SAMPLE_ID = "dblp-real-prefix-subset-v2"
SUBSET_PATH = "datasets/samples/dblp-real/dblp-real-sample.xml"
SUBSET_MAX_BYTES = 65536
CACHE_ROOT = "datasets/cache/orcid-csv/"
BATCH_DIR_REL = f"{CACHE_ROOT}{BATCH_ID}/"
GITIGNORE_RULES = ("/datasets/cache/", "datasets/cache/", "/datasets/cache", "datasets/cache")
TRANSPORT_FILENAME = "orcid_csv_transport.py"

HOST = "pub.orcid.org"
PORT = 443
PATH = "/v3.0/csv-search/"
QUERY_PARAMS = (("q", f"orcid:{ORCID_ID}"), ("rows", "1"), ("fl", "orcid,given-names,family-name"))
# The literal ':' and ',' are kept as in the official ORCID example; every other byte is a digit, letter or hyphen, so
# percent-encoding would change nothing and the encoded form equals the literal form.
REQUEST_TARGET = PATH + "?" + "&".join(f"{name}={value}" for name, value in QUERY_PARAMS)
URL = f"https://{HOST}{REQUEST_TARGET}"
EXPECTED_URL = "https://pub.orcid.org/v3.0/csv-search/?q=orcid:0000-0002-3950-3209&rows=1&fl=orcid,given-names,family-name"
EXPECTED_HEADER_ROW = ["orcid", "given-names", "family-name"]
REQUEST_HEADERS = {
    "Accept": "text/csv",
    "Accept-Encoding": "identity",
    "User-Agent": "ScholarChain-course-project-metadata-pilot/1 (non-commercial university course project)",
}

# Bounds. The code is the authority: the policy file must repeat exactly these values.
MAX_GET_ATTEMPTS = 1
MAX_BODY_BYTES = 262144
CONNECT_TIMEOUT_SECONDS = 15.0
READ_TIMEOUT_SECONDS = 30.0
REQUEST_DEADLINE_SECONDS = 60.0
READ_CHUNK_BYTES = 65536

ORCID_ID_RE = re.compile(r"^\d{4}-\d{4}-\d{4}-\d{3}[\dX]$")
HEADER_EXACT = frozenset({"content-type", "content-length", "etag", "last-modified", "date", "retry-after"})
HEADER_PATTERN = re.compile(r"^x-rate-?limit(-|$)")
HEADER_VALUE_MAX = 512

OK_RECORDED = "OK_RECORDED"
NO_MATCH = "NO_MATCH"
AMBIGUOUS = "AMBIGUOUS_OR_UNEXPECTED_ID"
UNSUPPORTED = "UNSUPPORTED_FORMAT"
BODY_STORING_OUTCOMES = frozenset({OK_RECORDED, NO_MATCH, AMBIGUOUS, UNSUPPORTED})

STATEMENTS = (
    "LIVE_API: one public CSV-search lookup, not a bulk release",
    "no release or snapshot attribution, because no provider snapshot was observed",
    "not DBLP-derived: only the single input iD comes from the registered DBLP subset",
    "public-registry fields from a CSV search (orcid, given-names, family-name)",
    "NOT an authenticated identity and NOT a researcher-match verdict",
    "application-level body-byte accounting, not TCP or TLS traffic accounting",
    "ORCID terms covered: Anonymous and Public APIs, limited non-commercial use; NO caching or storage clause was found, and none is claimed",
    "separate from the consumed Phase 3H batch: its unused requests are not reusable permission, and no Crossref or OpenAlex request path exists here",
)


class Refusal(Exception):
    """Execution is refused before any network use. `.reasons` lists every problem found."""

    def __init__(self, reasons: list[str]):
        super().__init__("; ".join(reasons))
        self.reasons = reasons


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


def orcid_checksum_valid(orcid_id: Any) -> bool:
    """ISO 7064 mod 11-2 over the first 15 digits against the last character."""
    if not (isinstance(orcid_id, str) and ORCID_ID_RE.match(orcid_id)):
        return False
    digits = orcid_id.replace("-", "")
    total = 0
    for char in digits[:15]:
        total = (total + int(char)) * 2
    result = (12 - total % 11) % 11
    return digits[15] == ("X" if result == 10 else str(result))


# ---------------------------------------------------------------------------------------------
# Input: re-derived from the registered subset at run time
# ---------------------------------------------------------------------------------------------


def extract_author_orcids(xml_bytes: bytes) -> list[str]:
    """Every orcid attribute of every <author> element, raw, first-seen order. Refuses on a DOCTYPE or malformed XML."""
    if b"<!DOCTYPE" in xml_bytes or b"<!ENTITY" in xml_bytes:
        raise Refusal(["the subset file declares a DOCTYPE or entity, which is not accepted"])
    try:
        root = ET.fromstring(xml_bytes)
    except ET.ParseError as exc:
        raise Refusal([f"the subset file is not well-formed XML ({type(exc).__name__})"])
    found: list[str] = []
    for element in root.iter("author"):
        value = element.get("orcid")
        if value is not None:
            found.append(value)
    return found


def derive_input(repo_root: Path) -> str:
    """Verify the registered subset against the manifest, extract the author iDs and return the single iD, or refuse."""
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
    found = extract_author_orcids(data)
    bad = [value for value in found if not orcid_checksum_valid(value)]
    if bad:
        raise Refusal([f"{len(bad)} author orcid attribute(s) in the subset are malformed or fail the mod 11-2 checksum"])
    distinct = sorted(set(found))
    if distinct != [ORCID_ID]:
        raise Refusal([f"the subset yields {len(distinct)} distinct iD(s); execution needs exactly the one fixed iD {ORCID_ID} and nothing else"])
    return distinct[0]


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
        ("input", "orcid_id"): ORCID_ID,
        ("request", "method"): "GET",
        ("request", "scheme"): "https",
        ("request", "host"): HOST,
        ("request", "port"): PORT,
        ("request", "path"): PATH,
        ("request", "parameters"): [{"name": name, "value": value} for name, value in QUERY_PARAMS],
        ("request", "url"): EXPECTED_URL,
        ("request", "request_target"): REQUEST_TARGET,
        ("request", "headers"): REQUEST_HEADERS,
        ("request", "no_authorization"): True,
        ("request", "no_cookies"): True,
        ("request", "no_token"): True,
        ("request", "no_contact_address"): True,
        ("request", "no_name_or_affiliation_query"): True,
        ("terms", "caching_or_storage_clause_found"): False,
        ("bounds", "max_get_attempts"): MAX_GET_ATTEMPTS,
        ("bounds", "planned_get_attempts"): 1,
        ("bounds", "max_body_bytes"): MAX_BODY_BYTES,
        ("bounds", "connect_timeout_seconds"): CONNECT_TIMEOUT_SECONDS,
        ("bounds", "read_timeout_seconds"): READ_TIMEOUT_SECONDS,
        ("bounds", "request_deadline_seconds"): REQUEST_DEADLINE_SECONDS,
        ("bounds", "read_chunk_bytes"): READ_CHUNK_BYTES,
        ("bounds", "follow_redirects"): False,
        ("bounds", "retries"): 0,
        ("bounds", "pagination"): False,
        ("bounds", "credentials"): False,
        ("bounds", "cookies"): False,
        ("bounds", "account_registration"): False,
        ("outcomes", "no_endpoint_switching"): True,
        ("outcomes", "no_browser"): True,
        ("outcomes", "no_credential"): True,
        ("outcomes", "error_status_bodies_are_not_read"): True,
        ("storage", "batch_dir"): BATCH_DIR_REL,
    }
    problems = []
    for path, value in expected.items():
        actual = get(*path)
        if actual != value or type(actual) is not type(value):
            problems.append("policy " + ".".join(path) + " does not equal the value fixed in the script")
    if URL != EXPECTED_URL:
        problems.append("the URL built from the script constants differs from the documented exact URL")
    if problems:
        raise Refusal(problems)
    return policy, _sha256(raw)


def load_order(repo_root: Path, policy_sha256: str) -> list[str]:
    """Return the list of problems with the order record. An empty list means it is a valid ISSUED order."""
    raw = _regular_file_bytes(repo_root / ORDER_PATH)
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
        ("orcid_id", ORCID_ID),
        ("host", HOST),
        ("reviewer_approve_verified_by_this_record", False),
    ):
        if doc.get(key) != value or type(doc.get(key)) is not type(value):
            problems.append(f"order {key} must be {value!r}")
    evidence = doc.get("authorization_evidence")
    if not (isinstance(evidence, dict) and evidence.get("path") == WORK_ORDER_PATH):
        problems.append("order authorization_evidence.path must be the Phase 3I work order")
    elif evidence.get("sha256") != WORK_ORDER_SHA256:
        problems.append("order authorization_evidence.sha256 is not the recorded work-order hash")
    policy = doc.get("policy")
    if not (isinstance(policy, dict) and policy.get("path") == POLICY_PATH):
        problems.append("order policy.path must be the ORCID CSV policy file")
    elif policy.get("sha256") != policy_sha256:
        problems.append("order policy.sha256 does not equal the policy file on disk")
    authorized = doc.get("authorized")
    wanted = {"max_get_attempts": MAX_GET_ATTEMPTS, "planned_get_attempts": 1, "max_body_bytes": MAX_BODY_BYTES}
    if not (isinstance(authorized, dict) and all(authorized.get(k) == v and type(authorized.get(k)) is int for k, v in wanted.items())):
        problems.append("order authorized must repeat max_get_attempts 1, planned_get_attempts 1 and max_body_bytes 262144")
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
# Response inspection (pure functions)
# ---------------------------------------------------------------------------------------------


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


def classify_csv(body: bytes, content_type: Any, requested_id: str = ORCID_ID) -> dict:
    """Judge a complete HTTP 200 body. Returns outcome, detail, formatObserved, returnedFieldNames, returnedFields, returnedOrcidIds."""
    result: dict[str, Any] = {
        "outcome": UNSUPPORTED,
        "detail": "",
        "formatObserved": {"headerRowPresent": None, "columnCount": None, "dataRows": None},
        "returnedFieldNames": [],
        "returnedFields": None,
        "returnedOrcidIds": [],
    }
    media = str(content_type).split(";", 1)[0].strip().lower() if isinstance(content_type, str) else ""
    if media != "text/csv":
        result["detail"] = f"content type {media or 'absent'} is not text/csv"
        return result
    try:
        text = body.decode("utf-8")
    except UnicodeDecodeError:
        result["detail"] = "the body is not UTF-8"
        return result
    if text.startswith("﻿"):
        text = text[1:]
    try:
        rows = [row for row in csv.reader(io.StringIO(text, newline="")) if row]
    except csv.Error as exc:
        result["detail"] = f"the body is not parseable CSV ({type(exc).__name__})"
        return result
    header = bool(rows) and rows[0] == EXPECTED_HEADER_ROW
    data = rows[1:] if header else rows
    result["formatObserved"]["headerRowPresent"] = header
    result["formatObserved"]["dataRows"] = len(data)
    if header:
        result["returnedFieldNames"] = list(EXPECTED_HEADER_ROW)
    for row in data:
        if len(row) != len(EXPECTED_HEADER_ROW):
            result["formatObserved"]["columnCount"] = len(row)
            result["detail"] = "a row does not have exactly three columns (orcid, given-names, family-name)"
            return result
        if not ORCID_ID_RE.match(row[0]):
            result["formatObserved"]["columnCount"] = len(row)
            result["detail"] = "a row's first cell is not an ORCID iD, so the first row is an unexpected header or not CSV data"
            return result
    result["formatObserved"]["columnCount"] = len(EXPECTED_HEADER_ROW) if (header or data) else None
    if not header:
        result["returnedFieldNames"] = list(EXPECTED_HEADER_ROW) if data else []
    result["returnedOrcidIds"] = [row[0] for row in data]
    if not data:
        result.update(outcome=NO_MATCH, detail="HTTP 200 with zero data rows")
    elif len(data) > 1:
        result.update(outcome=AMBIGUOUS, detail=f"{len(data)} data rows for a single-iD query with rows=1")
    elif data[0][0] != requested_id:
        result.update(outcome=AMBIGUOUS, detail="the returned orcid differs from the requested iD")
    else:
        result.update(
            outcome=OK_RECORDED,
            detail="one data row whose orcid equals the requested iD",
            returnedFields={"orcid": data[0][0], "given-names": data[0][1], "family-name": data[0][2]},
        )
    return result


# ---------------------------------------------------------------------------------------------
# The lookup
# ---------------------------------------------------------------------------------------------


class _Limit(Exception):
    """The body would exceed the allowance."""


class _Truncated(Exception):
    """The body ended before its declared Content-Length."""


def _is_timeout(exc: BaseException) -> bool:
    return isinstance(exc, TimeoutError) or "timed out" in str(exc).lower()


class Lookup:
    """Make the single GET over an injected transport and write requests.jsonl in the batch directory."""

    def __init__(
        self,
        transport: Any,
        batch_dir: Path,
        clock: Callable[[], float] = time.monotonic,
        now: Callable[[], datetime] = _now,
    ):
        self.transport, self.batch_dir, self.clock, self.now = transport, batch_dir, clock, now
        self.attempts = 0
        self.consumed = 0
        self.record: Optional[dict] = None
        self.failure: Optional[str] = None

    def _emit(self, record: dict) -> None:
        self.record = record
        line = json.dumps(record, sort_keys=True, separators=(",", ":"), ensure_ascii=True) + "\n"
        with open(self.batch_dir / "requests.jsonl", "xb") as handle:
            handle.write(line.encode("ascii"))
            handle.flush()
            os.fsync(handle.fileno())

    def _base(self) -> dict:
        return {
            "recordType": "orcid-csv-request-v1",
            "captureBatchId": BATCH_ID,
            "orderId": ORDER_ID,
            "acquisitionMode": "LIVE_API",
            "provider": "orcid",
            "requestOrcidId": ORCID_ID,
            "method": "GET",
            "url": URL,
            "requestParams": dict(QUERY_PARAMS),
            "requestHeadersSent": dict(REQUEST_HEADERS),
            "attempted": False,
            "retrievedAt": None,
            "httpStatus": None,
            "contentType": None,
            "responseHeaders": {},
            "bodyRead": False,
            "bodyBytesCounted": 0,
            "rawBodyByteLength": None,
            "rawBodySha256": None,
            "bodyStored": False,
            "bodyFile": None,
            "outcome": None,
            "outcomeDetail": "",
            "formatObserved": None,
            "returnedFieldNames": [],
            "returnedFields": None,
            "returnedOrcidIds": [],
        }

    def run(self) -> None:
        """Exactly one attempt. A programming error keeps the evidence and is recorded as a failure."""
        record = self._base()
        try:
            self.attempts += 1
            started = self.clock()
            record["attempted"] = True
            record["retrievedAt"] = _utc(self.now())
            self._exchange(record, started)
        except Exception as exc:
            self.failure = type(exc).__name__
            if self.record is None:
                record["outcome"] = "FAILED_INTERNAL"
                record["outcomeDetail"] = type(exc).__name__
                self._emit(record)

    def _exchange(self, record: dict, started: float) -> None:
        response = None
        try:
            try:
                response = self.transport.request("GET", URL, dict(REQUEST_HEADERS), CONNECT_TIMEOUT_SECONDS, READ_TIMEOUT_SECONDS)
            except OSError as exc:
                self._finish(record, "TIMEOUT" if _is_timeout(exc) else "NETWORK_ERROR", type(exc).__name__)
                return
            status = response.status
            headers = getattr(response, "headers", {})
            record["httpStatus"] = status if _is_int(status) else None
            record["responseHeaders"] = retained_headers(headers)
            content_type = headers.get("content-type") if isinstance(headers, dict) else None
            record["contentType"] = content_type[:HEADER_VALUE_MAX] if isinstance(content_type, str) else None
            if not _is_int(status):
                self._finish(record, "HTTP_UNEXPECTED_STATUS", "non-integer status")
            elif 300 <= status < 400:
                self._finish(record, "HTTP_REDIRECT_NOT_FOLLOWED", f"HTTP {status}; no redirect is followed")
            elif status == 200:
                self._handle_body(record, response, content_type, started)
            elif status in (400, 401, 403, 429):
                self._finish(record, f"HTTP_{status}", "body not read")
            elif 500 <= status <= 599:
                self._finish(record, "HTTP_5XX", f"HTTP {status}; body not read")
            else:
                self._finish(record, "HTTP_UNEXPECTED_STATUS", f"HTTP {status}; body not read")
        finally:
            if response is not None:
                try:
                    response.close()
                except OSError:
                    pass

    def _handle_body(self, record: dict, response: Any, content_type: Any, started: float) -> None:
        record["bodyRead"] = True
        try:
            body = self._read_body(response, started)
        except _Limit as exc:
            record["bodyBytesCounted"] = self.consumed
            self._finish(record, "BODY_LIMIT", str(exc))
            return
        except _Truncated:
            record["bodyBytesCounted"] = self.consumed
            self._finish(record, "NETWORK_ERROR", "TRUNCATED_BODY")
            return
        except OSError as exc:
            partial = getattr(exc, "partial", b"")
            if isinstance(partial, (bytes, bytearray)):
                self.consumed += len(partial)  # bytes the failed read delivered, never counted before
            record["bodyBytesCounted"] = self.consumed
            if getattr(exc, "oversized", False):
                self._finish(record, "BODY_LIMIT", "the transport returned more bytes than requested")
            else:
                self._finish(record, "TIMEOUT" if _is_timeout(exc) else "NETWORK_ERROR", type(exc).__name__)
            return
        record["bodyBytesCounted"] = self.consumed
        record["rawBodyByteLength"] = len(body)
        record["rawBodySha256"] = _sha256(body)
        verdict = classify_csv(body, content_type)
        for name in ("formatObserved", "returnedFieldNames", "returnedFields", "returnedOrcidIds"):
            record[name] = verdict[name]
        self._store(record, body)  # every complete 200 body within the bound is kept as evidence
        self._finish(record, verdict["outcome"], verdict["detail"])

    def _read_body(self, response: Any, started: float) -> bytes:
        """Read within the allowance. The allowance is computed BEFORE each read and read(n) never asks for more."""
        declared = None
        headers = getattr(response, "headers", None)
        length = headers.get("content-length") if isinstance(headers, dict) else None
        if isinstance(length, str) and length.strip().isdigit():
            declared = int(length.strip())
        allowance = MAX_BODY_BYTES - self.consumed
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
                self.consumed += len(data)
                raise _Limit("the transport returned more bytes than requested")
            if not data:
                if declared is not None and declared != taken:
                    raise _Truncated("the body ended before its declared Content-Length")
                break
            taken += len(data)
            self.consumed += len(data)
            chunks.append(bytes(data))
        return b"".join(chunks)

    def _store(self, record: dict, body: bytes) -> None:
        name = "01-orcid-csv.body"
        with open(self.batch_dir / name, "xb") as handle:
            handle.write(body)
            handle.flush()
            os.fsync(handle.fileno())
        record["bodyStored"] = True
        record["bodyFile"] = name

    def _finish(self, record: dict, outcome: str, detail: str) -> None:
        record["outcome"] = outcome
        if detail:
            record["outcomeDetail"] = detail
        self._emit(record)


# ---------------------------------------------------------------------------------------------
# Batch record
# ---------------------------------------------------------------------------------------------


def build_batch_record(lookup: Lookup, hashes: dict, started_at: str, finished_at: str) -> dict:
    jsonl_path = lookup.batch_dir / "requests.jsonl"
    jsonl = jsonl_path.read_bytes() if jsonl_path.exists() else b""
    record = lookup.record or {}
    return {
        "recordType": "orcid-csv-batch-record-v1",
        "captureBatchId": BATCH_ID,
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
        "status": "FAILED_INTERNAL" if lookup.failure else "COMPLETE",
        "failure": lookup.failure,
        "provider": "orcid",
        "requestOrcidId": ORCID_ID,
        "inputDerivation": {
            "sampleId": SUBSET_SAMPLE_ID,
            "path": SUBSET_PATH,
            "derivedOrcidIds": [ORCID_ID],
            "rule": "author orcid attributes, mod 11-2 checked, refused unless exactly this one iD",
        },
        "request": {"method": "GET", "url": URL, "requestTarget": REQUEST_TARGET, "params": dict(QUERY_PARAMS), "headersSent": dict(REQUEST_HEADERS)},
        "outcome": record.get("outcome"),
        "outcomeDetail": record.get("outcomeDetail"),
        "httpStatus": record.get("httpStatus"),
        "contentType": record.get("contentType"),
        "retrievedAt": record.get("retrievedAt"),
        "rawBodyByteLength": record.get("rawBodyByteLength"),
        "rawBodySha256": record.get("rawBodySha256"),
        "formatObserved": record.get("formatObserved"),
        "returnedFieldNames": record.get("returnedFieldNames"),
        "responseHeaders": record.get("responseHeaders"),
        "bounds": {
            "maxGetAttempts": MAX_GET_ATTEMPTS,
            "maxBodyBytes": MAX_BODY_BYTES,
            "connectTimeoutSeconds": CONNECT_TIMEOUT_SECONDS,
            "readTimeoutSeconds": READ_TIMEOUT_SECONDS,
            "requestDeadlineSeconds": REQUEST_DEADLINE_SECONDS,
            "unit": "application-level HTTP body bytes returned by read(n) calls, not TCP or TLS traffic",
        },
        "consumed": {"getAttempts": lookup.attempts, "bodyBytes": lookup.consumed},
        "requestsJsonl": {"file": "requests.jsonl", "sha256": _sha256(jsonl), "lines": 1 if record else 0},
        "bodyFiles": (
            [{"file": record.get("bodyFile"), "bytes": record.get("rawBodyByteLength"), "sha256": record.get("rawBodySha256")}]
            if record.get("bodyStored") else []
        ),
        "statements": list(STATEMENTS),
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
        problems.append("the batch directory already exists: the order is consumed (ONE lookup), nothing is overwritten")
    root = repo_root / CACHE_ROOT
    if root.is_dir() and not root.is_symlink():
        try:
            if any(root.iterdir()):
                problems.append("an orcid-csv batch already exists under datasets/cache/orcid-csv/ (ONE lookup)")
        except OSError:
            problems.append("datasets/cache/orcid-csv/ cannot be listed")
    return problems


def evaluate_gates(repo_root: Path, script_path: Path) -> dict:
    reasons: list[str] = []
    gates: dict[str, Any] = {"policy": None, "policy_sha256": None, "orcid_id": None, "reasons": reasons, "hashes": None}
    try:
        gates["policy"], gates["policy_sha256"] = load_policy(repo_root)
    except Refusal as exc:
        reasons += exc.reasons
    try:
        gates["orcid_id"] = derive_input(repo_root)
    except Refusal as exc:
        reasons += exc.reasons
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
        "ORCID CSV LOOKUP " + ("EXECUTION REQUESTED" if executing else "DRY RUN") + ". No network request is made by this step.",
        f"Lookup: {BATCH_ID} (order {ORDER_ID}), ignored cache {BATCH_DIR_REL}",
        f"Derived order state: {order_state(repo_root)}",
        f"Input iD (re-derived from the registered subset): {gates['orcid_id'] or 'could not be derived'}",
        f"Request: GET {URL}",
        f"Request target: {REQUEST_TARGET}",
        "Headers: " + ", ".join(f"{name}: {value}" for name, value in REQUEST_HEADERS.items()) + " (the transport adds only Host and Connection: close)",
        f"Bounds: exactly {MAX_GET_ATTEMPTS} GET attempt, at most {MAX_BODY_BYTES} body bytes (application-level, not TCP or TLS traffic), "
        f"host {HOST} port {PORT} over verified https, connect timeout {CONNECT_TIMEOUT_SECONDS} s, read timeout {READ_TIMEOUT_SECONDS} s, "
        "no redirect, no retry, no credentials, no cookies, no account.",
    ]
    if gates["reasons"]:
        lines.append("Execution would be REFUSED before any network use, because:")
        lines += [f"  - {reason}" for reason in gates["reasons"]]
    else:
        lines.append("All gates are clear.")
    return lines


def build_real_transport() -> Any:
    """The only place the real transport is built. Reached only after every gate passed."""
    import orcid_csv_transport

    return orcid_csv_transport.HttpsTransport()


def execute(
    repo_root: Path,
    gates: dict,
    transport_factory: Optional[Callable[[], Any]],
    clock: Callable[[], float],
    now: Callable[[], datetime],
) -> int:
    batch_dir = repo_root / BATCH_DIR_REL
    os.makedirs(repo_root / CACHE_ROOT, exist_ok=True)
    os.mkdir(batch_dir)  # create-exclusive: raises FileExistsError if the batch directory appeared meanwhile
    transport = (transport_factory or build_real_transport)()
    started_at = _utc(now())
    lookup = Lookup(transport, batch_dir, clock, now)
    lookup.run()
    record = build_batch_record(lookup, gates["hashes"], started_at, _utc(now()))
    with open(batch_dir / "batch-record.json", "xb") as handle:
        handle.write((json.dumps(record, sort_keys=True, indent=2) + "\n").encode("utf-8"))
        handle.flush()
        os.fsync(handle.fileno())
    outcome = (lookup.record or {}).get("outcome")
    print(f"lookup {record['status']}: outcome {outcome}, {lookup.attempts} GET attempt, {lookup.consumed} body bytes counted (application level)")
    print(f"order state is now derived as CONSUMED from {BATCH_DIR_REL}batch-record.json; the order record is not edited")
    if lookup.failure:
        print(f"failure after the request: {lookup.failure}", file=sys.stderr)
        return EXIT_FAILED
    return EXIT_OK if outcome == OK_RECORDED else EXIT_STOPPED


def main(
    argv: Optional[list[str]] = None,
    *,
    repo_root: Path = vm.REPO_ROOT,
    transport_factory: Optional[Callable[[], Any]] = None,
    clock: Callable[[], float] = time.monotonic,
    now: Callable[[], datetime] = _now,
    script_path: Optional[Path] = None,
) -> int:
    parser = argparse.ArgumentParser(
        description="ONE public ORCID CSV-search lookup for a single fixed iD. Default is a dry run.",
        epilog="Exit codes: 0 dry run printed or OK_RECORDED; 2 usage; 4 execution refused before any network use; "
        "5 internal failure after the request; 6 outcome recorded but not OK_RECORDED.",
        allow_abbrev=False,
    )
    parser.add_argument("--dry-run", action="store_true", help="the default: no network, no writes")
    parser.add_argument("--execute-lookup", action="store_true", help="make the ONE request; refused unless every gate is clear")
    args = parser.parse_args(argv)
    if args.dry_run and args.execute_lookup:
        print("ERROR: --dry-run and --execute-lookup are exclusive", file=sys.stderr)
        return EXIT_USAGE
    gates = evaluate_gates(repo_root, script_path or Path(__file__).resolve())
    if not args.execute_lookup:
        print("\n".join(render_plan(repo_root, gates, False)))
        return EXIT_OK
    if gates["reasons"]:
        print("REFUSED: execution is not authorized. No network request was made and nothing was written.", file=sys.stderr)
        for reason in gates["reasons"]:
            print(f"  - {reason}", file=sys.stderr)
        return EXIT_REFUSED
    try:
        return execute(repo_root, gates, transport_factory, clock, now)
    except (Refusal, FileExistsError) as exc:
        print(f"REFUSED: {exc}. No network request was made.", file=sys.stderr)
        return EXIT_REFUSED


if __name__ == "__main__":
    sys.exit(main())
