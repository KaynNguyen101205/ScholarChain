#!/usr/bin/env python3
"""Bounded local downloader for the pinned DBLP release. Code present is not authorization.

Default behaviour is a local dry run: no network, no file written, a printed plan with the
reasons execution would be refused. Execution (--execute --work-order PATH) refuses BEFORE any
network use unless both hold:
  (a) the DBLP bulk_extract route computes READY from the manifest, with the LOCAL_CACHE
      destination (the same readiness logic as validate_manifest.py), and
  (b) a human execution work-order record is valid, within the manifest profile and within
      stage.authorized_limits.

Exactly four objects are fetched, all fixed by the manifest profile
(routes.bulk_extract.proposed_first_execution_profile.fixed_objects): the gzip, its .md5
sidecar, the versioned DTD, and its .md5 sidecar. URLs are never taken from the command line.

Bounds, enforced in code and not relaxable through the manifest:
  - host drops.dagstuhl.de over https only, certificate verification on, no redirect followed;
  - at most 4 HEAD and 4 GET attempts, every attempt counted, failed ones included;
  - every response-body byte received is counted, failed and incomplete responses included,
    against the per-object cap and the cumulative cap 1107094320. The unit is application-level
    HTTP body bytes returned by read(n) calls, not TCP/TLS wire traffic, headers, or transport
    overhead. Each read asks for at most the remaining allowance, so received never exceeds the
    cap, and no read is made once the allowance is 0;
  - no retry, no resume, no decompression, no XML written, the gzip streamed in chunks into one
    .part file, then renamed (not copied) after size and MD5 verification.

The ETag is a change token only. Integrity is size plus the published MD5. SHA-256 is computed
from the bytes actually held and recorded in a result file beside the cache (ignored by git).
The network is reached only through an injectable transport object.

Exit codes:
  0  dry-run plan printed, or acquisition complete
  1  the manifest or the profile is structurally invalid
  2  usage error, or the manifest cannot be read
  4  execution refused before any network use
  5  acquisition failed after the first request, partial evidence kept

Run with -B:  python3 -B datasets/scripts/acquire_dblp.py
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import sys
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Callable, Optional

import validate_manifest as vm

EXIT_OK = 0
EXIT_INVALID = 1
EXIT_USAGE = 2
EXIT_REFUSED = 4
EXIT_FAILED = 5

SOURCE = "dblp"
MODE = "bulk_extract"
ALLOWED_HOST = "drops.dagstuhl.de"
URL_RE = re.compile(r"^https://drops\.dagstuhl\.de(/storage/artifacts/dblp/xml/[0-9]{4}/[A-Za-z0-9_.-]+)$")
RELEASE_ID = "10.4230/dblp.xml.2026-10-03"
OBJECT_IDS = ("gzip", "gzip-md5-sidecar", "dtd-2023-06-28", "dtd-md5-sidecar")
GZIP_ID, GZIP_SIDECAR_ID, DTD_ID, DTD_SIDECAR_ID = OBJECT_IDS

# Ceilings in code. Editing the manifest cannot raise them.
HARD_MAX_HEAD_REQUESTS = 4
HARD_MAX_GET_REQUESTS = 4
HARD_BODY_CAP_BYTES = 1107094320
SIDECAR_BODY_CAP_BYTES = 128
READ_TIMEOUT_SECONDS = 60.0
HASH_CHUNK_BYTES = 1 << 20
MAX_READ_CHUNK_BYTES = 65536  # no single body read requests more than this
DRAIN_LIMIT_BYTES = 4096  # at most this much of a refused response body is read, and all of it is counted

ORDER_DIR = "datasets/acquisition-orders/"
ORDER_SCHEMA = "dblp-acquisition-order-v1"
# Records of the work that wrote this downloader or the preparation around it cannot authorize it.
NON_AUTHORIZING_EVIDENCE_PREFIXES = vm.NON_AUTHORIZING_PREFIXES + (
    "docs/agent-runs/phase-03/phase-3c/",
    "docs/agent-runs/phase-03/phase-3d/",
)
GITIGNORE_RULES = ("/datasets/cache/", "datasets/cache/", "/datasets/cache", "datasets/cache")
MD5_RE = re.compile(r"^[0-9a-fA-F]{32}$")
# Execution identity. The run ID IS 128 random bits in hex behind a fixed prefix. It carries no
# timestamp, so independent runs in the same second differ. It is local to this downloader and
# its result file. It is not a core contract and no shared ID system is implied.
RUN_ID_PREFIX = "dblp-run-"
RUN_ID_SCHEME = "random-128bit-hex-v1"
RUN_ID_RE = re.compile(r"^dblp-run-[0-9a-f]{32}$")
EVIDENCE_REAL = "ACQUIRED_BYTES"
EVIDENCE_FAKE = "FAKE_TRANSPORT_TEST_NOT_ACQUISITION_EVIDENCE"


class Refusal(Exception):
    """Execution is refused before any network use."""

    def __init__(self, reasons: list[str]):
        super().__init__("; ".join(reasons))
        self.reasons = reasons


class AcquisitionError(Exception):
    def __init__(self, code: str, detail: str):
        super().__init__(f"{code}: {detail}")
        self.code = code
        self.detail = detail


@dataclass(frozen=True)
class FixedObject:
    id: str
    url: str
    filename: str
    role: str  # "data" or "sidecar"
    body_cap: int
    expected_size: Optional[int] = None
    expected_md5: Optional[str] = None
    expected_etag: Optional[str] = None
    describes: Optional[str] = None  # a sidecar names the data object it covers


@dataclass(frozen=True)
class Profile:
    objects: tuple
    max_head: int
    max_get: int
    body_cap: int
    destination: str

    def get(self, object_id: str) -> FixedObject:
        return next(item for item in self.objects if item.id == object_id)


@dataclass(frozen=True)
class WorkOrder:
    order_id: str
    max_head: int
    max_get: int
    max_body_bytes: int
    evidence_path: str
    evidence_sha256: str


# ---------------------------------------------------------------------------------------------
# Profile and work order
# ---------------------------------------------------------------------------------------------


def _is_int(value: Any) -> bool:
    return type(value) is int


def load_profile(doc: Any) -> Profile:
    """Build the fixed four-object profile from the manifest, or raise Refusal with every problem."""
    problems: list[str] = []
    try:
        route = doc["datasets"][SOURCE]["planned_acquisition_routes"][MODE]
        profile = route["proposed_first_execution_profile"]
        destination = route["acquisition_destination"]
        release = route["release_binding"]["release_id"]
    except (KeyError, TypeError):
        raise Refusal(["the manifest has no DBLP bulk_extract profile and destination"]) from None
    if not isinstance(profile, dict) or not isinstance(destination, dict):
        raise Refusal(["the profile or destination is not a mapping"])
    if destination.get("kind") != "LOCAL_CACHE":
        problems.append("the selected destination is not LOCAL_CACHE")
    path = destination.get("path")
    reason = vm.local_cache_path_problem(path)
    if reason:
        problems.append(f"destination path: {reason}")
    elif path != f"{vm.LOCAL_CACHE_ROOT}{SOURCE}/2026-10-03/":
        problems.append("destination path is not datasets/cache/dblp/2026-10-03/")
    if release != RELEASE_ID:
        problems.append(f"release id is not {RELEASE_ID}")
    if profile.get("allowed_host") != ALLOWED_HOST or profile.get("scheme") != "https":
        problems.append(f"profile host and scheme must be https and {ALLOWED_HOST}")
    for key, ceiling in (("max_head_requests", HARD_MAX_HEAD_REQUESTS), ("max_get_requests", HARD_MAX_GET_REQUESTS)):
        value = profile.get(key)
        if not _is_int(value) or not 0 < value <= ceiling:
            problems.append(f"{key} must be an integer from 1 to {ceiling}")
    cap = profile.get("http_response_body_cap_bytes")
    if not _is_int(cap) or not 0 < cap <= HARD_BODY_CAP_BYTES:
        problems.append(f"http_response_body_cap_bytes must be an integer from 1 to {HARD_BODY_CAP_BYTES}")
    if profile.get("automatic_retries") != 0 or profile.get("resume") is not False:
        problems.append("automatic_retries must be 0 and resume must be false")
    if profile.get("decompressed_xml_materialization") != "NONE":
        problems.append("decompressed_xml_materialization must be NONE")
    fixed = profile.get("fixed_objects")
    if not isinstance(fixed, list) or [item.get("id") if isinstance(item, dict) else None for item in fixed] != list(OBJECT_IDS):
        problems.append(f"fixed_objects must be exactly {list(OBJECT_IDS)} in that order")
        raise Refusal(problems)
    by_id = {item["id"]: item for item in fixed}
    objects: list[FixedObject] = []
    for object_id in OBJECT_IDS:
        item = by_id[object_id]
        url = item.get("url")
        match = URL_RE.match(url) if isinstance(url, str) else None
        if not match:
            problems.append(f"{object_id}: url must be https://{ALLOWED_HOST}/storage/artifacts/dblp/xml/<year>/<name>")
            continue
        filename = match.group(1).rsplit("/", 1)[1]
        if not vm.LOCAL_SEGMENT_RE.match(filename) or filename.endswith(".part"):
            problems.append(f"{object_id}: unsafe file name")
            continue
        if object_id in (GZIP_ID, DTD_ID):
            size = item.get("expected_size_bytes")
            md5 = item.get("expected_md5") if object_id == GZIP_ID else item.get("reported_md5")
            etag = item.get("expected_etag") if object_id == GZIP_ID else None
            if not _is_int(size) or not 0 < size <= HARD_BODY_CAP_BYTES:
                problems.append(f"{object_id}: expected_size_bytes must be a positive integer within the cap")
                continue
            if not (isinstance(md5, str) and vm.MD5_RE.match(md5)):
                problems.append(f"{object_id}: expected MD5 must be 32 lowercase hex characters")
                continue
            if object_id == GZIP_ID and not (isinstance(etag, str) and vm.ETAG_RE.match(etag)):
                problems.append(f"{object_id}: expected_etag must be a quoted ETag")
                continue
            objects.append(FixedObject(object_id, url, filename, "data", size, size, md5, etag))
        else:
            objects.append(FixedObject(object_id, url, filename, "sidecar", SIDECAR_BODY_CAP_BYTES, None, None, None))
    if problems:
        raise Refusal(problems)
    # A sidecar must sit at its data object's URL plus .md5 and must state the pinned MD5.
    resolved: list[FixedObject] = []
    for item in objects:
        if item.role == "sidecar":
            target = objects[OBJECT_IDS.index(item.id) - 1]
            if item.url != target.url + ".md5":
                problems.append(f"{item.id}: url must be the data object url plus .md5")
            item = FixedObject(item.id, item.url, item.filename, "sidecar", item.body_cap, None, target.expected_md5, None, target.id)
        resolved.append(item)
    if problems:
        raise Refusal(problems)
    if sum(item.expected_size or 0 for item in resolved) > cap:
        raise Refusal(["the expected object sizes exceed the cumulative body cap"])
    return Profile(tuple(resolved), profile["max_head_requests"], profile["max_get_requests"], cap, path)


def check_order_path(repo_root: Path, relative: str) -> Optional[str]:
    if not isinstance(relative, str) or not vm.is_canonical_repo_path(relative):
        return "the work-order path must be a canonical repository path"
    if not relative.startswith(ORDER_DIR) or not relative.endswith(".yaml") or relative.count("/") != ORDER_DIR.count("/"):
        return f"the work-order path must be {ORDER_DIR}<name>.yaml"
    target = repo_root / relative
    if target.is_symlink() or not target.is_file():
        return "the work-order record is not a regular file"
    return None


def load_work_order(repo_root: Path, relative: str, profile: Profile, stage_limits: dict) -> tuple[Optional[WorkOrder], list[str]]:
    """Validate the human execution work-order record. Returns the order, and every problem found."""
    problem = check_order_path(repo_root, relative)
    if problem:
        return None, [problem]
    try:
        raw = (repo_root / relative).read_text(encoding="utf-8")
        doc = vm.load_yaml_strict(raw)
    except (OSError, UnicodeDecodeError, vm.yaml.YAMLError) as exc:
        return None, [f"the work-order record cannot be read: {type(exc).__name__}"]
    if not isinstance(doc, dict):
        return None, ["the work-order record must be a mapping"]
    problems: list[str] = []
    expected = {
        "order_schema_version": ORDER_SCHEMA,
        "source": SOURCE,
        "mode": MODE,
        "release_id": RELEASE_ID,
        "destination": profile.destination,
        "issued_by": "human",
        "order_status": "ISSUED",
    }
    for key, value in expected.items():
        if doc.get(key) != value:
            problems.append(f"{key} must be {value!r}")
    order_id = doc.get("order_id")
    if not (isinstance(order_id, str) and re.match(r"^[A-Za-z0-9_.-]{3,64}$", order_id)):
        problems.append("order_id must be 3 to 64 characters of letters, digits, and _ . -")
    bounds = doc.get("authorized")
    values = {}
    if not isinstance(bounds, dict):
        problems.append("authorized must be a mapping with max_head_requests, max_get_requests, max_body_bytes")
        bounds = {}
    for key, ceiling in (
        ("max_head_requests", profile.max_head),
        ("max_get_requests", profile.max_get),
        ("max_body_bytes", min(profile.body_cap, HARD_BODY_CAP_BYTES)),
    ):
        value = bounds.get(key)
        if not _is_int(value) or value <= 0:
            problems.append(f"authorized.{key} must be a positive integer")
        elif value > ceiling:
            problems.append(f"authorized.{key} {value} exceeds the profile bound {ceiling}")
        else:
            values[key] = value
    if len(values) == 3:
        if values["max_head_requests"] + values["max_get_requests"] > _limit(stage_limits, "network_requests"):
            problems.append("authorized requests exceed stage.authorized_limits.network_requests")
        if values["max_body_bytes"] > _limit(stage_limits, "payload_bytes"):
            problems.append("authorized.max_body_bytes exceeds stage.authorized_limits.payload_bytes")
    evidence = doc.get("authorization_evidence")
    evidence_path = evidence.get("path") if isinstance(evidence, dict) else None
    evidence_sha = evidence.get("sha256") if isinstance(evidence, dict) else None
    if not (isinstance(evidence_path, str) and vm.is_canonical_repo_path(evidence_path) and evidence_path.startswith(vm.EVIDENCE_PATH_PREFIX)):
        problems.append("authorization_evidence.path must be a canonical path under docs/agent-runs/")
    elif evidence_path.startswith(NON_AUTHORIZING_EVIDENCE_PREFIXES):
        problems.append("authorization_evidence.path is a record that cannot authorize acquisition")
    elif (repo_root / evidence_path).is_symlink() or not (repo_root / evidence_path).is_file():
        problems.append("authorization_evidence.path is not a regular file")
    elif not (isinstance(evidence_sha, str) and vm.SHA256_RE.match(evidence_sha)):
        problems.append("authorization_evidence.sha256 must be 64 lowercase hex characters")
    elif hashlib.sha256((repo_root / evidence_path).read_bytes()).hexdigest() != evidence_sha:
        problems.append("authorization_evidence.sha256 does not match the cited file")
    if problems:
        return None, problems
    return WorkOrder(order_id, values["max_head_requests"], values["max_get_requests"], values["max_body_bytes"], evidence_path, evidence_sha), []


def _limit(limits: Any, name: str) -> int:
    value = limits.get(name) if isinstance(limits, dict) else None
    return value if _is_int(value) and value > 0 else 0


# ---------------------------------------------------------------------------------------------
# Destination
# ---------------------------------------------------------------------------------------------


def resolve_destination(repo_root: Path, relative: str) -> Path:
    """Return the cache directory path, or refuse. No component may be a link or a non-directory."""
    problem = vm.local_cache_path_problem(relative)
    if problem:
        raise Refusal([f"destination path: {problem}"])
    current = repo_root
    for part in relative[:-1].split("/"):
        current = current / part
        if current.is_symlink():
            raise Refusal([f"destination component {part} is a symbolic link"])
        if current.exists() and not current.is_dir():
            raise Refusal([f"destination component {part} is not a directory"])
    base = (repo_root / "datasets" / "cache").resolve()
    if not current.resolve().is_relative_to(base):
        raise Refusal(["destination resolves outside datasets/cache/"])
    return current


def ignore_rule_present(repo_root: Path) -> bool:
    try:
        lines = (repo_root / ".gitignore").read_text(encoding="utf-8").splitlines()
    except (OSError, UnicodeDecodeError):
        return False
    return any(line.strip() in GITIGNORE_RULES for line in lines)


# ---------------------------------------------------------------------------------------------
# Gates
# ---------------------------------------------------------------------------------------------


def evaluate_gates(
    manifest_text: str,
    repo_root: Path,
    order_path: Optional[str],
    path_exists: Optional[Callable[[str], bool]] = None,
) -> dict:
    """Evaluate every execution gate without any network use. Returns profile, order, and reasons."""
    out: dict = {"profile": None, "order": None, "reasons": [], "invalid": None, "readiness": None}
    result = vm.validate_text(manifest_text, None, path_exists)
    if not result.structural_pass:
        out["invalid"] = [str(issue) for issue in result.issues]
        out["reasons"].append("the manifest is structurally invalid")
        return out
    doc = vm.load_yaml_strict(manifest_text)
    try:
        profile = load_profile(doc)
    except Refusal as exc:
        out["invalid"] = exc.reasons
        out["reasons"].append("the DBLP profile is not usable: " + "; ".join(exc.reasons))
        return out
    out["profile"] = profile
    reasons: list[str] = out["reasons"]
    readiness = result.readiness.get(SOURCE)
    state = readiness.modes.get(MODE) if readiness else None
    out["readiness"] = state
    if state != "READY":
        blockers = (readiness.route_blockers + readiness.blockers) if readiness else []
        names = sorted({item.identifier for item in blockers})
        reasons.append(f"the dblp bulk_extract route is {state}, not READY ({len(names)} distinct blockers: {', '.join(names[:6])}{', ...' if len(names) > 6 else ''})")
    limits = doc["stage"]["authorized_limits"]
    if _limit(limits, "network_requests") <= 0 or _limit(limits, "payload_bytes") <= 0:
        reasons.append("stage.authorized_limits are not positive (network_requests=%r payload_bytes=%r)" % (limits.get("network_requests"), limits.get("payload_bytes")))
    if order_path is None:
        reasons.append(f"no execution work-order record was supplied (--work-order {ORDER_DIR}<name>.yaml)")
    else:
        order, problems = load_work_order(repo_root, order_path, profile, limits)
        out["order"] = order
        reasons += [f"work order: {problem}" for problem in problems]
    if not ignore_rule_present(repo_root):
        reasons.append("the working-tree .gitignore has no /datasets/cache/ rule")
    try:
        resolve_destination(repo_root, profile.destination)
    except Refusal as exc:
        reasons += exc.reasons
    return out


# ---------------------------------------------------------------------------------------------
# Acquisition
# ---------------------------------------------------------------------------------------------


class Budget:
    def __init__(self, max_head: int, max_get: int, max_bytes: int):
        self.max_head, self.max_get, self.max_bytes = max_head, max_get, max_bytes
        self.head = self.get = self.bytes = 0

    def begin(self, method: str) -> None:
        if method == "HEAD":
            if self.head >= self.max_head:
                raise AcquisitionError("REQUEST_BUDGET_EXCEEDED", f"HEAD budget {self.max_head} is used up")
            self.head += 1
        else:
            if self.get >= self.max_get:
                raise AcquisitionError("REQUEST_BUDGET_EXCEEDED", f"GET budget {self.max_get} is used up")
            self.get += 1

    def room(self) -> int:
        return self.max_bytes - self.bytes


def parse_sidecar(content: bytes, filename: str) -> str:
    """Return the lowercase MD5 from a sidecar, or raise. Accepts `<md5>` or `<md5>  <filename>`."""
    try:
        text = content.decode("ascii")
    except UnicodeDecodeError:
        raise AcquisitionError("BAD_SIDECAR", "sidecar is not ASCII") from None
    lines = [line for line in text.splitlines() if line.strip()]
    if len(lines) != 1:
        raise AcquisitionError("BAD_SIDECAR", "sidecar must hold exactly one line")
    tokens = lines[0].split()
    if len(tokens) not in (1, 2) or not MD5_RE.match(tokens[0]):
        raise AcquisitionError("BAD_SIDECAR", "sidecar must be an MD5 and an optional file name")
    if len(tokens) == 2 and tokens[1].lstrip("*") != filename:
        raise AcquisitionError("BAD_SIDECAR", "sidecar names a different file")
    return tokens[0].lower()


def hash_file(path: Path) -> tuple[int, str, str]:
    md5 = hashlib.md5(usedforsecurity=False)
    sha = hashlib.sha256()
    size = 0
    with open(path, "rb") as handle:
        while True:
            block = handle.read(HASH_CHUNK_BYTES)
            if not block:
                break
            size += len(block)
            md5.update(block)
            sha.update(block)
    return size, md5.hexdigest(), sha.hexdigest()


def _utc(moment: datetime) -> str:
    return moment.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


class Acquisition:
    def __init__(
        self,
        profile: Profile,
        order: WorkOrder,
        transport: Any,
        destination: Path,
        clock: Callable[[], datetime] = lambda: datetime.now(timezone.utc),
        timeout: float = READ_TIMEOUT_SECONDS,
        random_source: Callable[[int], bytes] = os.urandom,
    ):
        self.profile, self.order, self.transport = profile, order, transport
        self.destination, self.clock, self.timeout = destination, clock, timeout
        self.random_source = random_source
        self.run_id: Optional[str] = None
        self.budget = Budget(
            min(profile.max_head, order.max_head, HARD_MAX_HEAD_REQUESTS),
            min(profile.max_get, order.max_get, HARD_MAX_GET_REQUESTS),
            min(profile.body_cap, order.max_body_bytes, HARD_BODY_CAP_BYTES),
        )
        self.requests: list[dict] = []
        self.objects: dict[str, dict] = {}
        self.head_etag: dict[str, str] = {}
        self.sidecar_md5: dict[str, str] = {}

    # Pre-network state of the cache. Reads only.

    def preflight(self) -> dict[str, str]:
        reasons: list[str] = []
        plan: dict[str, str] = {}
        for item in self.profile.objects:
            final = self.destination / item.filename
            part = self.destination / (item.filename + ".part")
            plan[item.id] = "fetch"
            if os.path.lexists(part):
                reasons.append(f"{item.filename}.part already exists: partial evidence is kept, nothing resumes or overwrites it")
            if not os.path.lexists(final):
                continue
            if final.is_symlink() or not final.is_file():
                reasons.append(f"{item.filename} exists and is not a regular file")
                continue
            try:
                info = self.verify_file(item, final)
            except AcquisitionError as exc:
                reasons.append(f"{item.filename} exists but fails verification ({exc.code}), so it is not overwritten")
                continue
            self.objects[item.id] = info
            plan[item.id] = "reuse"
        if reasons:
            raise Refusal(reasons)
        return plan

    def verify_file(self, item: FixedObject, path: Path) -> dict:
        size, md5, sha = hash_file(path)
        if item.role == "sidecar":
            if size > item.body_cap:
                raise AcquisitionError("SIZE_MISMATCH", "sidecar is larger than its cap")
            stated = parse_sidecar(path.read_bytes(), self.target_filename(item))
            if stated != item.expected_md5:
                raise AcquisitionError("MD5_MISMATCH", "sidecar states a different MD5 than the pinned expectation")
            self.sidecar_md5[item.describes or item.id] = stated
        else:
            if size != item.expected_size:
                raise AcquisitionError("SIZE_MISMATCH", f"{size} bytes, expected {item.expected_size}")
            if md5 != item.expected_md5:
                raise AcquisitionError("MD5_MISMATCH", "MD5 differs from the pinned expectation")
        return {
            "file": item.filename,
            "size_bytes": size,
            "md5": md5,
            "sha256": sha,
            "source": "reused_after_verification",
            "etag_seen": None,
        }

    def target_filename(self, item: FixedObject) -> str:
        return self.profile.get(item.describes).filename if item.describes else item.filename

    # Network steps.

    def exchange(self, method: str, item: FixedObject) -> tuple[Any, dict]:
        self.budget.begin(method)
        entry = {
            "seq": len(self.requests) + 1,
            "method": method,
            "object_id": item.id,
            "url": item.url,
            "attempted_at": _utc(self.clock()),
            "status": None,
            "etag_seen": None,
            "content_length_header": None,
            "body_bytes_received": 0,
            "outcome": "ATTEMPTED",
        }
        self.requests.append(entry)
        try:
            response = self.transport.request(method, item.url, self.timeout)
        except Exception as exc:
            entry["outcome"] = "TRANSPORT_ERROR"
            raise AcquisitionError("TRANSPORT_ERROR", type(exc).__name__) from None
        try:
            entry["status"] = int(response.status)
            headers = {str(k).lower(): str(v) for k, v in dict(response.headers).items()}
        except Exception:
            entry["outcome"] = "BAD_RESPONSE"
            self.close(response)
            raise AcquisitionError("BAD_RESPONSE", "status or headers unreadable") from None
        entry["etag_seen"] = headers.get("etag")
        entry["content_length_header"] = headers.get("content-length")
        entry["_headers"] = headers
        status = entry["status"]
        if 300 <= status < 400:
            self.drain(response, entry, min(item.body_cap, DRAIN_LIMIT_BYTES))
            entry["outcome"] = "REDIRECT_REJECTED"
            raise AcquisitionError("REDIRECT_REJECTED", f"HTTP {status} for {item.id}; redirects are never followed")
        if status != 200:
            self.drain(response, entry, min(item.body_cap, DRAIN_LIMIT_BYTES))
            entry["outcome"] = "HTTP_STATUS"
            raise AcquisitionError("HTTP_STATUS", f"HTTP {status} for {item.id}")
        length = headers.get("content-length")
        if length is not None:
            if not (length.isascii() and length.isdigit()):
                self.close(response)
                entry["outcome"] = "BAD_CONTENT_LENGTH"
                raise AcquisitionError("BAD_CONTENT_LENGTH", f"{item.id}: Content-Length is not a number")
            entry["_length"] = int(length)
        return response, entry

    @staticmethod
    def close(response: Any) -> None:
        closer = getattr(response, "close", None)
        if callable(closer):
            try:
                closer()
            except Exception:
                pass

    def drain(self, response: Any, entry: dict, cap: int) -> None:
        """Count a refused response's body, reading at most the drain limit, and ignore failures."""
        try:
            self.read_body(response, entry, cap, None)
        except AcquisitionError:
            pass

    def read_body(self, response: Any, entry: dict, cap: int, sink: Optional[Callable[[bytes], None]]) -> int:
        """Read a body in requested-size reads, never asking for more than the remaining allowance.

        The unit is application-level HTTP body bytes returned by response.read(n). TCP and TLS
        wire traffic, headers, and transport framing are not counted.

        Before every read: allowance = min(cap - received, cumulative room), request =
        min(allowance, MAX_READ_CHUNK_BYTES). When the allowance is 0 no further read is made.
        Received bytes therefore never exceed the object cap or the cumulative cap.

        Boundary rule (conservative). At allowance 0 the end of the body cannot be confirmed by a
        read. The body is accepted as complete only when the response declared a Content-Length
        and the bytes received equal it exactly, because HTTP framing then fixes the end of the
        body. Otherwise the cap is reported as reached and the object is never COMPLETE. No
        probe read is made at allowance 0. End of body before the allowance is used is an empty
        read. Bytes carried by a read failure (an exception's .partial) are counted and written.
        """
        received = 0
        declared = entry.get("_length")
        try:
            while True:
                object_room = cap - received
                room = min(object_room, self.budget.room())
                if room <= 0:
                    if declared is not None and received == declared:
                        break  # framed end: Content-Length bytes were all received
                    which = "OBJECT_CAP_REACHED" if object_room <= self.budget.room() else "CUMULATIVE_CAP_REACHED"
                    entry["outcome"] = which
                    raise AcquisitionError(which, f"allowance used up at {received} body bytes (object cap {cap}, cumulative {self.budget.bytes} of {self.budget.max_bytes}); end of body not confirmed")
                size = min(room, MAX_READ_CHUNK_BYTES)
                failure: Optional[BaseException] = None
                try:
                    chunk = bytes(response.read(size))
                except Exception as exc:
                    partial = getattr(exc, "partial", None)
                    chunk = bytes(partial) if isinstance(partial, (bytes, bytearray)) else b""
                    failure = exc
                if len(chunk) > size:
                    chunk = chunk[:size]  # never account beyond what was asked for
                    failure = failure or AcquisitionError("TRANSPORT_ERROR_MID_BODY", "read returned more than requested")
                if chunk:
                    self.budget.bytes += len(chunk)
                    received += len(chunk)
                    entry["body_bytes_received"] = received
                    if sink is not None:
                        sink(chunk)
                if failure is not None:
                    entry["outcome"] = "TRANSPORT_ERROR_MID_BODY"
                    raise AcquisitionError("TRANSPORT_ERROR_MID_BODY", type(failure).__name__) from None
                if not chunk:
                    break  # end of body
        finally:
            self.close(response)
        return received

    def head(self, item: FixedObject) -> None:
        response, entry = self.exchange("HEAD", item)
        self.close(response)  # a HEAD response has no body: no read is ever made
        length = entry.get("_length")
        if item.role == "data":
            if length is None or length != item.expected_size:
                entry["outcome"] = "SIZE_MISMATCH"
                raise AcquisitionError("SIZE_MISMATCH", f"{item.id}: HEAD Content-Length {length}, expected {item.expected_size}")
            if item.expected_etag is not None and entry["etag_seen"] != item.expected_etag:
                entry["outcome"] = "ETAG_CHANGED"
                raise AcquisitionError("ETAG_CHANGED", f"{item.id}: ETag {entry['etag_seen']!r} differs from the pinned change token")
        elif length is not None and length > item.body_cap:
            entry["outcome"] = "SIZE_MISMATCH"
            raise AcquisitionError("SIZE_MISMATCH", f"{item.id}: sidecar Content-Length {length} exceeds {item.body_cap}")
        if entry["etag_seen"] is not None:
            self.head_etag[item.id] = entry["etag_seen"]
        entry["outcome"] = "OK"

    def get(self, item: FixedObject) -> None:
        response, entry = self.exchange("GET", item)
        length = entry.get("_length")
        problem: Optional[AcquisitionError] = None
        if item.role == "data" and length is not None and length != item.expected_size:
            problem = AcquisitionError("SIZE_MISMATCH", f"{item.id}: GET Content-Length {length}, expected {item.expected_size}")
        elif length is not None and length > item.body_cap:
            problem = AcquisitionError("SIZE_MISMATCH", f"{item.id}: Content-Length {length} exceeds cap {item.body_cap}")
        elif item.expected_etag is not None and entry["etag_seen"] != item.expected_etag:
            problem = AcquisitionError("ETAG_CHANGED", f"{item.id}: GET ETag {entry['etag_seen']!r} differs from the pinned change token")
        elif item.id in self.head_etag and entry["etag_seen"] != self.head_etag[item.id]:
            problem = AcquisitionError("ETAG_CHANGED", f"{item.id}: GET ETag differs from the HEAD ETag")
        if problem:
            self.close(response)  # a refused response body is not read
            entry["outcome"] = problem.code
            raise problem
        part = self.destination / (item.filename + ".part")
        final = self.destination / item.filename
        md5 = hashlib.md5(usedforsecurity=False)
        sha = hashlib.sha256()
        written = 0
        with open(part, "xb") as handle:  # exclusive: never overwrites an existing file

            def sink(block: bytes) -> None:
                nonlocal written
                handle.write(block)
                md5.update(block)
                sha.update(block)
                written += len(block)

            received = self.read_body(response, entry, item.body_cap, sink)
        if length is not None and received != length:
            entry["outcome"] = "INCOMPLETE_BODY"
            raise AcquisitionError("INCOMPLETE_BODY", f"{item.id}: received {received} of {length} declared bytes")
        if item.role == "data" and received != item.expected_size:
            entry["outcome"] = "INCOMPLETE_BODY" if received < item.expected_size else "SIZE_MISMATCH"
            raise AcquisitionError(entry["outcome"], f"{item.id}: received {received} bytes, expected {item.expected_size}")
        if item.role == "sidecar":
            stated = parse_sidecar(part.read_bytes(), self.target_filename(item))
            if stated != item.expected_md5:
                entry["outcome"] = "MD5_MISMATCH"
                raise AcquisitionError("MD5_MISMATCH", f"{item.id}: sidecar MD5 differs from the pinned expectation")
            self.sidecar_md5[item.describes or item.id] = stated
        else:
            if md5.hexdigest() != item.expected_md5:
                entry["outcome"] = "MD5_MISMATCH"
                raise AcquisitionError("MD5_MISMATCH", f"{item.id}: computed MD5 differs from the pinned expectation")
            if item.id in self.sidecar_md5 and md5.hexdigest() != self.sidecar_md5[item.id]:
                entry["outcome"] = "MD5_MISMATCH"
                raise AcquisitionError("MD5_MISMATCH", f"{item.id}: computed MD5 differs from the sidecar")
        if os.path.lexists(final):
            entry["outcome"] = "FINAL_EXISTS"
            raise AcquisitionError("FINAL_EXISTS", f"{item.filename} appeared during the run and is not overwritten")
        os.rename(part, final)
        entry["outcome"] = "OK"
        self.objects[item.id] = {
            "file": item.filename,
            "size_bytes": written,
            "md5": md5.hexdigest(),
            "sha256": sha.hexdigest(),
            "source": "downloaded",
            "etag_seen": entry["etag_seen"],
        }

    def run(self, plan: Optional[dict] = None) -> dict:
        """Preflight (refuses before the network), then fetch. Always writes a result record."""
        plan = plan or self.preflight()
        raw = self.random_source(16)
        if not isinstance(raw, bytes) or len(raw) != 16:
            raise AcquisitionError("FILESYSTEM_ERROR", "the random source did not return 16 bytes")
        self.run_id = RUN_ID_PREFIX + raw.hex()  # one ID for this whole execution
        self.destination.mkdir(parents=True, exist_ok=True)
        started = self.clock()
        failure: Optional[dict] = None
        try:
            need = [item for item in self.profile.objects if plan[item.id] == "fetch"]
            sidecars = [item for item in need if item.role == "sidecar"]
            data = [item for item in need if item.role == "data"]
            for item in sidecars:
                self.head(item)
            for item in sidecars:
                self.get(item)
            for item in data:
                self.head(item)
            for item in sorted(data, key=lambda i: i.id != DTD_ID):
                self.get(item)
        except AcquisitionError as exc:
            failure = {"code": exc.code, "detail": exc.detail}
        except OSError as exc:
            failure = {"code": "FILESYSTEM_ERROR", "detail": type(exc).__name__}
        record = self.record(started, failure)
        self.write_record(record)
        return record

    def record(self, started: datetime, failure: Optional[dict]) -> dict:
        real = getattr(self.transport, "is_real_network_transport", False) is True
        requests = [{k: v for k, v in entry.items() if not k.startswith("_")} for entry in self.requests]
        return {
            "record_schema": "dblp-acquisition-result-v1",
            "run_id": self.run_id,
            "run_id_scheme": RUN_ID_SCHEME,
            "evidence_class": EVIDENCE_REAL if real else EVIDENCE_FAKE,
            "transport": {"class": type(self.transport).__name__, "is_real_network_transport": real},
            "status": "FAILED" if failure else "COMPLETE",
            "failure": failure,
            "started_at": _utc(started),
            "finished_at": _utc(self.clock()),
            "release_id": RELEASE_ID,
            "work_order_id": self.order.order_id,
            "destination": self.profile.destination,
            "budget": {
                "max_head_requests": self.budget.max_head,
                "max_get_requests": self.budget.max_get,
                "max_body_bytes": self.budget.max_bytes,
                "head_attempted": self.budget.head,
                "get_attempted": self.budget.get,
                "body_bytes_received": self.budget.bytes,
            },
            "requests": requests,
            "objects": self.objects,
            "expectations_note": "Pinned expectations are HUMAN_SUPPLIED_CURSOR_ADVISORY values compared against the bytes held. Recorded sizes and digests come only from those bytes.",
        }

    def write_record(self, record: dict) -> None:
        for attempt in range(1000):
            suffix = "" if attempt == 0 else f"-{attempt}"
            path = self.destination / f"acquisition-result-{record['run_id']}{suffix}.json"
            try:
                handle = open(path, "x", encoding="utf-8")  # exclusive: never overwrites a record
            except FileExistsError:
                continue
            with handle:
                handle.write(json.dumps(record, indent=2, sort_keys=True) + "\n")
            return
        raise AcquisitionError("FILESYSTEM_ERROR", "no free result file name")


# ---------------------------------------------------------------------------------------------
# Command line
# ---------------------------------------------------------------------------------------------


def build_real_transport() -> Any:
    """The only place the real transport is built. Reached only after every gate passed."""
    import dblp_http_transport

    return dblp_http_transport.HttpsTransport()


def render_plan(gates: dict, executing: bool) -> list[str]:
    profile: Optional[Profile] = gates["profile"]
    lines = [
        "DBLP DOWNLOADER " + ("EXECUTION REQUESTED" if executing else "DRY RUN") + ". No network request is made by this step.",
        "Downloader code: PRESENT. Authorization to execute: NOT GRANTED unless every gate below is clear.",
    ]
    if profile is None:
        lines.append("Profile: not usable.")
    else:
        lines.append(f"Release: {RELEASE_ID}")
        lines.append(f"Destination: LOCAL_CACHE {profile.destination} (ignored cache, only .part files and verified finals are written)")
        lines.append(f"Host: {ALLOWED_HOST} over https, certificate verification on, redirects rejected, no retry, no resume")
        lines.append(f"Bounds: at most {profile.max_head} HEAD and {profile.max_get} GET attempts, response bodies at most {profile.body_cap} bytes in total")
        lines.append("Objects, fixed by the manifest profile (advisory values, not verified by Claude):")
        for item in profile.objects:
            expect = f", size {item.expected_size}" if item.expected_size else f", at most {item.body_cap} bytes"
            md5 = f", MD5 {item.expected_md5}" if item.expected_md5 else ""
            lines.append(f"  - {item.id}: {item.url}{expect}{md5}")
        lines.append("Request order: HEAD both sidecars, GET both sidecars, HEAD gzip and DTD, GET DTD, GET gzip.")
        lines.append("Route readiness: " + str(gates["readiness"]))
        order = gates["order"]
        lines.append("Work order: " + (f"valid ({order.order_id}), bounds {order.max_head} HEAD, {order.max_get} GET, {order.max_body_bytes} bytes" if order else "none valid"))
    if gates["reasons"]:
        lines.append("Execution would be REFUSED before any network use, because:")
        lines += [f"  - {reason}" for reason in gates["reasons"]]
    else:
        lines.append("All gates are clear.")
    return lines


def main(
    argv: Optional[list[str]] = None,
    *,
    repo_root: Path = vm.REPO_ROOT,
    transport_factory: Optional[Callable[[], Any]] = None,
    path_exists: Optional[Callable[[str], bool]] = None,
    clock: Optional[Callable[[], datetime]] = None,
) -> int:
    parser = argparse.ArgumentParser(
        description="Bounded local DBLP downloader. Default is a dry run. Code present is not authorization.",
        epilog="Exit codes: 0 dry run printed or acquisition complete; 1 invalid manifest or profile; 2 usage or unreadable "
        "manifest; 4 execution refused before any network use; 5 acquisition failed, partial evidence kept.",
        allow_abbrev=False,
    )
    parser.add_argument("--manifest", type=Path, default=vm.DEFAULT_MANIFEST)
    parser.add_argument("--dry-run", action="store_true", help="the default")
    parser.add_argument("--execute", action="store_true", help="refused unless every gate is clear")
    parser.add_argument("--work-order", default=None, help=f"{ORDER_DIR}<name>.yaml, a human execution work-order record")
    args = parser.parse_args(argv)
    if args.dry_run and args.execute:
        print("ERROR: --dry-run and --execute are exclusive", file=sys.stderr)
        return EXIT_USAGE
    try:
        text = args.manifest.read_text(encoding="utf-8")
    except (OSError, UnicodeDecodeError) as exc:
        print(f"ERROR: cannot read manifest: {exc}", file=sys.stderr)
        return EXIT_USAGE
    gates = evaluate_gates(text, repo_root, args.work_order, path_exists)
    if gates["invalid"] is not None:
        print("ERROR: the manifest or the DBLP profile is invalid, so no plan is printed.", file=sys.stderr)
        for item in gates["invalid"]:
            print(f"  {item}", file=sys.stderr)
        return EXIT_INVALID
    if not args.execute:
        print("\n".join(render_plan(gates, False)))
        return EXIT_OK
    if gates["reasons"]:
        print("REFUSED: execution is not authorized. No network request was made and nothing was downloaded.", file=sys.stderr)
        for reason in gates["reasons"]:
            print(f"  - {reason}", file=sys.stderr)
        return EXIT_REFUSED
    profile, order = gates["profile"], gates["order"]
    destination = resolve_destination(repo_root, profile.destination)
    acquisition_kwargs = {} if clock is None else {"clock": clock}
    try:
        acquisition = Acquisition(profile, order, None, destination, **acquisition_kwargs)
        plan = acquisition.preflight()  # refuses before a transport exists
        acquisition.transport = (transport_factory or build_real_transport)()
        record = acquisition.run(plan)
    except Refusal as exc:
        print("REFUSED: the cache state does not allow a clean run. No network request was made.", file=sys.stderr)
        for reason in exc.reasons:
            print(f"  - {reason}", file=sys.stderr)
        return EXIT_REFUSED
    print(f"acquisition {record['status']}: run {record['run_id']}, evidence class {record['evidence_class']}")
    if record["failure"]:
        print(f"failure: {record['failure']['code']}: {record['failure']['detail']}", file=sys.stderr)
        return EXIT_FAILED
    return EXIT_OK


if __name__ == "__main__":
    sys.exit(main())
