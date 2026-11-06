#!/usr/bin/env python3
"""Phase 4I I1-DS item 4: the ORCID public /works pilot, at most 2 GETs (slot A then slot B). HUMAN-RUN ONLY.

Authority: docs/agent-runs/phase-04/phase-4i/07-order-3.txt (the human selects the anonymous production v3.0 public /works route;
official support for anonymous reads may remain unconfirmed) and 08-route-decision-and-i1-orders.md (I1-DS). Governing plan:
docs/agent-runs/phase-04/next-slice-4i/03 section 5 lines 119-132 (limits), 07 section E-C C.1 to C.4 (outcomes and Git rule) as
amended by 08 F-1 to F-3, and 09 (carry-forwards). No agent runs --execute: live execution is the human's, after the code-reviewer
APPROVE (H-OR-5) and the human decisions D-5a, D-5b, D-5c, D-8, D-9, D-G2 and D-10.

Modes (exactly one; no flag means --plan):
  --plan     Offline. Recomputes the cohort (hash prefixes only), checks the policy, order and manifest records, and prints the
             plan and every reason the execution would be refused. Opens no socket, resolves no name, reads nothing under
             datasets/cache/.
  --execute  THE single execution; needs --confirm-batch orcid-works-pilot-2026-11-05-b1. Refuses before creating anything
             unless every pre-flight gate is clear:
               - the cohort is recomputed from the five pinned samples and its digest equals the ratified digest;
               - the policy file equals the values fixed here (its retention block may be null or must equal the order's);
               - the order record is ISSUED by the human, names this policy by sha256, and has its D-5c retention fields set;
               - the manifest batch entry is ISSUED and pins this order and policy by sha256;
               - the cache is ignored by .gitignore and the batch directory does not exist.
             Then, in this order: the batch directory, the attempt marker (O_EXCL, BEFORE any name resolution or socket),
             requests.jsonl (O_EXCL), and only then the transport. The marker is never removed: the execution is CONSUMED
             whatever happens next. No resume, no retry, no second run.

Requests (fixed here, repeated exactly by the policy file):
  - GET https://pub.orcid.org/v3.0/{iD}/works, Accept application/vnd.orcid+json, Accept-Encoding identity, a generic
    User-Agent with no contact address; no credentials, cookies, redirects, retries or pagination; no route switch.
  - At most one GET per slot, slot A then slot B, concurrency 1, at least 5 s between request starts.
  - Timeouts: connect 15 s, read 30 s per read, an overall deadline of 60 s per request (the socket timeout before every read is
    min(30 s, the remaining deadline)).
  - Body caps (application-level body bytes): 1,048,576 per body and 2,097,152 cumulative. The read size is computed BEFORE every
    read. Before every request the pre-check refuses it (SKIPPED, CUMULATIVE_CAP_PRECHECK) when the cumulative bytes plus the
    per-body cap would exceed the cumulative cap.

Outcomes (07 section E-C): a request is ATTEMPTED once DNS resolution or a TCP connect started. The first applicable stop outcome
in precedence order ends the run; every later request is SKIPPED (AFTER_STOP). Only an OK_RECORDED body is stored. A 401 or 403
is HTTP_STATUS_STOP and is reported as an AUTHENTICATION REFUSAL (the human then decides on the registered Public API route; no
agent obtains credentials).

Console output: outcome classes and accounting totals only. No raw iD, body, name or URL is ever printed. No cache file name or
non-body cache file holds a raw iD or an iD hash; only the stored body itself holds what ORCID returned.

Exit codes:
  0  every slot OK_RECORDED; the batch record is written
  2  usage error
  4  refused before anything was created
  5  interrupted, an internal failure, or a pre-connect refusal (INTERRUPTED_BEFORE_CONNECT or INTERNAL_ERROR_BEFORE_CONNECT)
     after the marker (CONSUMED)
  6  the run STOPPED on an outcome other than an authentication refusal
  7  the run STOPPED on an AUTHENTICATION REFUSAL (HTTP 401 or 403)
  8  the run ended by the cumulative-cap pre-check only (CUMULATIVE_CAP_PRECHECK, STOPPED 0)

Plan:     python3 -B datasets/scripts/capture_orcid_works_pilot.py --plan
Execute:  python3 -B datasets/scripts/capture_orcid_works_pilot.py --execute --confirm-batch orcid-works-pilot-2026-11-05-b1
"""
from __future__ import annotations

import argparse
import functools
import hashlib
import json
import os
import re
import secrets
import sys
import time
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Callable, Optional

import orcid_works_body as body_rules
import select_orcid_works_cohort as selector
import validate_manifest as vm

EXIT_OK = 0
EXIT_USAGE = 2
EXIT_REFUSED = 4
EXIT_FAILED = 5
EXIT_STOPPED = 6
EXIT_AUTH_REFUSAL = 7
EXIT_SKIPPED = 8

POLICY_VERSION = "orcid-works-pilot-v1"
BATCH_KIND = "orcid-works-pilot"
ORDER_ID = "orcid-works-pilot-2026-11-05"
BATCH_ID = "orcid-works-pilot-2026-11-05-b1"
ORDER_PATH = "datasets/acquisition-orders/orcid-works-pilot-2026-11-05.yaml"
ORDER_SCHEMA = "orcid-works-pilot-order-v1"
POLICY_PATH = "datasets/sampling-policy/orcid-works-pilot-v1.json"
MANIFEST_PATH = "datasets/dataset-manifest.yaml"
HUMAN_ORDER = {"path": "docs/agent-runs/phase-04/phase-4i/07-order-3.txt", "sha256": "8ead6959b87079cfd09cd39a9d8a424149a0c3b9ceea8a659cdfd2f523a144a4"}
AUTHORITY = {"path": "docs/agent-runs/phase-04/phase-4i/08-route-decision-and-i1-orders.md", "sha256": "23538725eae0c1d25bcf025145430871e764f5f1dcdb4223b997b407acff4ca2"}
SCOPED_DECISIONS = {"path": "docs/agent-runs/phase-04/phase-4i/01-scoped-decisions.md", "sha256": "d85e53ca0b7dcd5920296bc9ff2c503e58741a1b8ede0ff205fa3879a30cca0f"}
ER_POLICY = {
    "path": "modules/entity-resolution/policy/orcid-works-listing-v1.md",
    "sha256": "2e213e31ba6ba9d794c3507a3517ae60fe3bf7df133e2e80b4f5d3c60585951b",
    "label": "orcid-works-listing-v1",
}

COHORT_SHA256 = selector.RATIFIED_COHORT_SHA256
COHORT_SIZE = selector.COHORT_SIZE
SLOTS = selector.SLOT_ORDER

HOST = "pub.orcid.org"
URL_TEMPLATE = "https://pub.orcid.org/v3.0/{orcid}/works"
REQUEST_HEADERS = {
    "Accept": "application/vnd.orcid+json",
    "Accept-Encoding": "identity",
    "User-Agent": "ScholarChain-course-project-metadata-pilot/1 (non-commercial university course project)",
}
MAX_GET_ATTEMPTS = 2
MAX_BODY_BYTES = 1048576
MAX_CUMULATIVE_BYTES = 2097152
MIN_SECONDS_BETWEEN_STARTS = 5.0
CONNECT_TIMEOUT_SECONDS = 15.0
READ_TIMEOUT_SECONDS = 30.0
REQUEST_DEADLINE_SECONDS = 60.0
READ_CHUNK_BYTES = 65536

CACHE_ROOT = "datasets/cache/orcid/"
BATCH_DIR_REL = f"{CACHE_ROOT}{BATCH_ID}/"
MARKER_NAME = "attempt-started.json"
REQUESTS_NAME = "requests.jsonl"
BATCH_RECORD_NAME = "batch-record.json"
LISTING_RECORD_NAME = "listing-record.json"
GITIGNORE_RULES = ("/datasets/cache/", "datasets/cache/", "/datasets/cache", "datasets/cache")
TRANSPORT_FILENAME = "orcid_works_transport.py"
BODY_MODULE_FILENAME = "orcid_works_body.py"
SELECTOR_FILENAME = "select_orcid_works_cohort.py"
DECISION_RECORD_PREFIX = "docs/agent-runs/"

# 07 section E-C C.2 (attempted requests), in precedence order, and C.3 (requests not attempted).
CONNECT_STAGE = ("DNS_FAILED", "CONNECT_FAILED", "CONNECT_TIMEOUT", "TLS_VERIFY_FAILED")
TRANSPORT_STAGE = ("INTERRUPTED", "INTERNAL_ERROR", "TIMEOUT", "PROTOCOL_ERROR", "TRUNCATED_BODY")
STOP_PRECEDENCE = CONNECT_STAGE + TRANSPORT_STAGE + ("HTTP_STATUS_STOP", "BODY_OVER_CAP") + body_rules.BODY_OUTCOMES
OK_RECORDED = body_rules.OK_RECORDED
SKIP_PRECHECK = "CUMULATIVE_CAP_PRECHECK"
SKIP_INTERRUPTED = "INTERRUPTED_BEFORE_CONNECT"
SKIP_INTERNAL = "INTERNAL_ERROR_BEFORE_CONNECT"
SKIP_AFTER_STOP = "AFTER_STOP"
SKIP_REASONS = (SKIP_PRECHECK, SKIP_INTERRUPTED, SKIP_INTERNAL, SKIP_AFTER_STOP)
AUTH_REFUSAL_STATUSES = (401, 403)
RETENTION_COVERS = (
    "the ignored-cache batch directory: stored bodies, requests.jsonl, the attempt marker, batch-record.json and listing-record.json",
    "any human-held record of per-iD results (C1 to C7, the per-slot listing classes)",
    "the minimized I6 surviving record (08 F-2), held by the human outside Git",
)

STATEMENTS = (
    "Anonymous production ORCID v3.0 public /works route, selected by the human (07-order-3). Official support for anonymous reads is unconfirmed; the route is not authenticated.",
    "Live API captures, not a bulk release, and not DBLP-derived: only the two-iD cohort comes from five pinned tracked samples.",
    "No credential, token, cookie or contact address is sent, stored or inferred.",
    "Not representative and not a coverage, match-rate, identity or linkage-yield measurement (N = 2).",
    "Application-level body-byte accounting, not TCP or TLS traffic accounting.",
    "The non-cohort diagnostic of 2026-11-05 is not a pilot observation and is kept separate from every cohort result.",
)


# Review 4I-I2 F5: printed before any per-slot line (capture and finalizer).
PER_SLOT_WARNING = ("WARNING: the per-slot and accounting lines below are per-iD results. They must not enter Git (gate logs, reports, "
                    "commit messages) unless D-8 names them (07 section E-C C.4).")


class Refusal(Exception):
    def __init__(self, reasons: list[str]):
        super().__init__("; ".join(reasons))
        self.reasons = reasons


def _sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _utc(moment: datetime) -> str:
    return moment.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def _now() -> datetime:
    return datetime.now(timezone.utc)


def _canonical(value: Any) -> str:
    return json.dumps(value, sort_keys=True, separators=(",", ":"), ensure_ascii=True)


def _regular_file_bytes(path: Path, max_bytes: Optional[int] = None) -> Optional[bytes]:
    try:
        if path.is_symlink() or not path.is_file():
            return None
        if max_bytes is not None and path.stat().st_size > max_bytes:
            return None
        return path.read_bytes()
    except OSError:
        return None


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


def _strict_object(pairs: list) -> dict:
    result: dict = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"duplicate key {key!r}")
        result[key] = value
    return result


@functools.lru_cache(maxsize=4)
def _parse_yaml(raw: bytes) -> Any:
    return vm.load_yaml_strict(raw.decode("utf-8"))


def build_url(orcid_id: str) -> str:
    """The one place a request URL is built. Never printed or stored."""
    if not (isinstance(orcid_id, str) and selector.ORCID_RE.fullmatch(orcid_id) and selector.mod11_2_valid(orcid_id)):
        raise Refusal(["the iD is not a checksum-valid normalized iD"])
    return URL_TEMPLATE.format(orcid=orcid_id)


# ---------------------------------------------------------------------------------------------
# The policy (the code is the authority; the file must equal it)
# ---------------------------------------------------------------------------------------------


def expected_policy() -> dict:
    return {
        "policy_version": POLICY_VERSION,
        "batch_kind": BATCH_KIND,
        "kind": "ONE bounded ORCID public /works pilot over a fixed two-iD cohort (slot A then slot B); live API captures, NOT a bulk release, NOT DBLP-derived, NOT representative",
        "order_id": ORDER_ID,
        "batch_id": BATCH_ID,
        "authority": {
            "human_order": dict(HUMAN_ORDER),
            "route_decision_and_work_order": dict(AUTHORITY),
            "scoped_decisions": dict(SCOPED_DECISIONS),
            "planning_package": [
                "docs/agent-runs/phase-04/next-slice-4i/03-plan.md (section 3 selection; section 5 lines 119-132 limits; section 7 reporting)",
                "docs/agent-runs/phase-04/next-slice-4i/04-addendum-1.md (A-6, A-7, A-10, A-12)",
                "docs/agent-runs/phase-04/next-slice-4i/05-addendum-2.md (B-3)",
                "docs/agent-runs/phase-04/next-slice-4i/07-addendum-4-consolidated.md (section E-C C.1 to C.4)",
                "docs/agent-runs/phase-04/next-slice-4i/08-addendum-5.md (F-1, F-2, F-3)",
                "docs/agent-runs/phase-04/next-slice-4i/09-review-approve-and-final-package.md (carry-forwards 1 to 5)",
            ],
            "documentation_evidence": [
                "docs/agent-runs/phase-04/phase-4i/03-documentation-evidence.md",
                "docs/agent-runs/phase-04/phase-4i/06-documentation-evidence-2.md",
            ],
        },
        "er_policy": dict(ER_POLICY),
        "cohort": {
            "inputs": [
                {"role": pin.role, "sample_id": pin.sample_id, "path": pin.path, "manifest_provenance_key": pin.manifest_key, "sha256": pin.sha256}
                for pin in selector.INPUTS
            ],
            "excluded_inputs": list(selector.EXCLUDED_INPUTS),
            "rules": [
                "rule 1: only the five pinned inputs, each re-hashed against its manifest pin and the pin fixed in the selection script; refuse on any difference (03 section 3 as amended by 04 A-10 and 05 B-3)",
                "rule 2: DBLP orcid attribute verbatim; OpenAlex and Crossref only from the exact https://orcid.org/ form; upper-case X; the iD shape; ISO 7064 mod 11-2; duplicates collapsed by normalized iD, every assertion kept as provenance",
                "rule 3: exclude documentation, synthetic and fixture values, checksum-invalid values, editor attributes, non-accepted record types (data), records with zero or two or more DOIs, any iD at a work and position where a source asserts a different iD, any iD that is one of two or more candidates for one author anywhere, and any iD whose assertions fall into two tiers",
                "rule 4: T1 DBLP and Crossref agree at the same work and position; T2 DBLP and OpenAlex agree as the sole candidate; T3-B DBLP-only on a DOI-joined work whose Crossref record carries no ORCID",
                "rule 5: slot A is the lowest full SHA-256 in T1; slot B is the lowest full SHA-256 in T3-B; no substitution across tiers",
                "rule 6: refuse on an empty tier, a wrong member count, a hash collision, an input hash difference, or a recomputed digest that differs from the ratified one",
                "cohort file: each normalized iD (upper case, hyphens) followed by LF, in request order A then B; its SHA-256 is the cohort digest (04 A-12)",
            ],
            "size": COHORT_SIZE,
            "slot_order": list(SLOTS),
            "slot_tiers": dict(selector.SLOT_TIERS),
            "ratified_sha256": COHORT_SHA256,
            "printing": "the selection script has three modes: the default prints only the recomputed and ratified digests and MATCH (safe as gate evidence); --json prints the aggregate funnel counts, the digest, the match flag and each slot's tier, with no iD hash, work key, DOI, position or line number; --private-detail prints the per-slot detail (iD hash prefixes, work keys, DOIs, positions) for the human's terminal ONLY, never for Git, a gate log or a report unless D-8 names it. A raw iD is never printed in any mode or written outside the request",
        },
        "request": {
            "method": "GET",
            "host": HOST,
            "url_template": URL_TEMPLATE,
            "headers": dict(REQUEST_HEADERS),
            "access": "anonymous: no credentials, no token, no cookies, no contact address (the human's route selection, 07-order-3)",
            "official_support": "UNCONFIRMED: the anonymous request form is not documented by ORCID (phase-4i/03)",
            "authenticated": False,
            "route_switch": "never: the transport refuses every URL outside https://pub.orcid.org/v3.0/<iD>/works",
        },
        "bounds": {
            "n": COHORT_SIZE,
            "max_get_attempts": MAX_GET_ATTEMPTS,
            "gets_per_slot": 1,
            "retries": 0,
            "concurrency": 1,
            "follow_redirects": False,
            "pagination": False,
            "cookies": False,
            "credentials": False,
            "min_seconds_between_request_starts": MIN_SECONDS_BETWEEN_STARTS,
            "connect_timeout_seconds": CONNECT_TIMEOUT_SECONDS,
            "read_timeout_seconds": READ_TIMEOUT_SECONDS,
            "request_deadline_seconds": REQUEST_DEADLINE_SECONDS,
            "max_body_bytes_per_request": MAX_BODY_BYTES,
            "max_cumulative_body_bytes": MAX_CUMULATIVE_BYTES,
            "read_chunk_bytes": READ_CHUNK_BYTES,
            "read_size_rule": "before every read: min(remaining per-body allowance, remaining cumulative allowance, 65536); the socket timeout is min(30 s, the remaining 60 s deadline)",
            "cumulative_precheck": "before every request: SKIPPED (CUMULATIVE_CAP_PRECHECK, nothing sent) when cumulative bytes + 1048576 > 2097152",
            "unit": "application-level HTTP body bytes returned by read(n) calls, not TCP or TLS traffic",
            "deadline_rule": "the 60 s budget runs from the attempt boundary and is enforced before the body too: the transport bounds each TCP connect and the TLS handshake by min(15 s, remaining) and sets the socket timeout to min(30 s, remaining) before the request is sent and before the response is awaited; a budget spent before the connection is made is CONNECT_TIMEOUT, after it TIMEOUT",
            "header_phase_note": "per-receive limit: while the request is sent and the status line and headers are read, the socket timeout bounds each receive, not the header phase as a whole, so a server that trickles header bytes can extend that phase; the capture checks the 60 s budget as soon as the response headers are returned and stops with TIMEOUT if it is spent, and every body read is bounded by the remaining budget",
            "dns_timeout_note": "getaddrinfo has no timeout parameter, so name resolution itself is not bounded by the budget; the budget is checked as soon as it returns",
        },
        "outcomes": {
            "attempted": "a request for which a connection attempt to the ORCID host began: DNS resolution of the host or a TCP connect started (07 E-C C.1, 06 C-1)",
            "ok_recorded": "attempted; HTTP 200; Content-Type application/vnd.orcid+json; a body within the per-body cap; a strict JSON object; not an error envelope; the iD echo equal to the requested iD; no forbidden key. Only this body is stored",
            "stop_precedence": list(STOP_PRECEDENCE),
            "stop_effect": "STOPPED is run-level, 0 or 1. The first stop ends the run; every later request is SKIPPED with AFTER_STOP",
            "skipped_reasons": list(SKIP_REASONS),
            "skipped_note": "a pre-check or pre-connect refusal also ends the run (AFTER_STOP for later requests) and leaves STOPPED unchanged (07 E-2)",
            "accounting_identity": "OK_RECORDED + STOPPED + SKIPPED = N; attempted = OK_RECORDED + STOPPED; attempted and skipped are always reported separately (FC-5)",
            "authentication_refusal": "HTTP 401 or 403 is HTTP_STATUS_STOP, reported as an authentication refusal; the human decides on the registered Public API route; no agent creates an account or obtains credentials",
            "group_1_connect_stage": "DNS_FAILED, CONNECT_FAILED (TCP connect failed, or a TLS handshake failure other than verification), CONNECT_TIMEOUT, TLS_VERIFY_FAILED",
            "group_2_transport": "INTERRUPTED, INTERNAL_ERROR, TIMEOUT (read timeout or the 60 s deadline), PROTOCOL_ERROR (an HTTP protocol error, a transport failure after the connection, a bad or exceeded Content-Length, a compressed body, an over-delivery), TRUNCATED_BODY (the body ended before its declared length)",
            "http_status_stop": "any status other than 200, including 3xx not followed; the body is not read",
            "body_over_cap": "a declared Content-Length over the per-body cap, or a body that fills the allowance without an established end",
            "wrong_media_type": "a Content-Type other than application/vnd.orcid+json with at most the parameter charset=utf-8",
            "malformed_json": "not strict UTF-8 JSON: duplicate keys, NaN or Infinity, lone surrogates or nesting deeper than 200 included",
            "non_object_top_level": "the top level is not a JSON object",
            "valid_works_response": "a JSON object whose path equals /{iD}/works (the iD echo) and whose group is absent or a list; an empty or absent group is a valid empty works list (I1-DS item 5 (i); replaces the 08 F-1 interim rule)",
            "error_envelope": "positively: the documented error fields response-code and/or developer-message at the top level (the field names are documented for XML only, so this is DEFENSIVE); any other shape that is not a valid works response is also ERROR_ENVELOPE (fail closed, DEFENSIVE)",
            "id_mismatch": "a valid works shape whose path names a different iD",
            "forbidden_key": "a visibility value other than public anywhere (documented enumeration: private, limited, public, registered-only); a /record-only top-level key (orcid-identifier, preferences, history, person, activities-summary); a person-section key anywhere (DEFENSIVE); a credential or token key anywhere (DEFENSIVE)",
        },
        "storage": {
            "batch_dir": BATCH_DIR_REL,
            "attempt_marker": MARKER_NAME,
            "attempt_marker_rule": "created with O_EXCL before any name resolution or socket; never removed; its existence consumes the execution",
            "requests_jsonl": REQUESTS_NAME,
            "batch_record": BATCH_RECORD_NAME,
            "listing_record": LISTING_RECORD_NAME,
            "body_files": "slot-A.body and slot-B.body; written only for OK_RECORDED",
            "no_store": "a stopped request's body is never stored; an outcome that stores no body records no body hash or length",
            "names": "no raw iD and no iD hash in any cache path or in any non-body cache file; an undocumented top-level key is recorded as a count only, never by name",
            "partial_body_rule": "if writing a body file fails, the partial file is removed and the request is INTERNAL_ERROR (no body stored)",
            "batch_record_contents": "a random 128-bit nonce, exact timestamps, per-slot outcomes, HTTP status, the SHA-256 and length of every stored body (outside Git only), the accounting, and the order, policy and script hashes",
        },
        "git_rule": {
            "default": [
                "The 4I execution order was run; closure status recorded outside Git (08 F-3)",
                "the cohort SHA-256, and the order and policy hashes",
                "dates only, with no times or durations",
                "one hash of the outside-Git batch record",
                "at stage I6, the deletion confirmation (date, approver) with that same hash",
            ],
            "only_if_d8_names_it": "(a) the G2 closure status; (b) the shape skeleton; (c) any C1 to C7 figure, per-term accounting value or exact time",
            "d8_decision": "D-8 (record 11): only (a), the G2 closure status, may enter Git; (b) and (c), raw payloads and individual results stay outside Git",
            "g2_closure_rule": "D-G2 (record 11): G2-W closes only after a successful cohort retrieval has been parsed and assessed against the required works shape and the resulting evidence has been reviewed; the evidenced scope is the works-summary shape observed for n <= 2 retrieved records; G2-R stays open; G2 is reported as partially closed",
            "never": "a raw iD, any name, title, URL or put-code, contributor or affiliation content, a raw body, a per-body hash, any per-slot figure not named under D-8",
        },
        "sequencing": [
            "the human issues the order (status ISSUED, D-5c retention set); an authorized manifest update then sets the batch entry ISSUED and pins the order's new sha256",
            "after the single run, the manifest batch entry is updated to EXECUTED (the C.4 items only) BEFORE any stage I6 deletion of the batch directory",
            "--execute refuses when the manifest batch entry is EXECUTED or records CONSUMED, and whenever the batch directory exists",
        ],
        "retention": None,
        "retention_note": "null until the human decides D-5c. The decided period and deletion trigger are set by the human in the order record's retention block, which --execute requires; this block may stay null or must then equal it",
        "exit_codes": {
            "0": "every slot OK_RECORDED", "2": "usage", "4": "refused before anything was created",
            "5": "interrupted, an internal failure, or a pre-connect refusal after the marker (CONSUMED)", "6": "STOPPED, not an authentication refusal",
            "7": "STOPPED on an authentication refusal (401 or 403)", "8": "ended by the cumulative-cap pre-check only (CUMULATIVE_CAP_PRECHECK, STOPPED 0)",
        },
        "statements": list(STATEMENTS),
    }


def load_policy(repo_root: Path) -> tuple[dict, str]:
    raw = _regular_file_bytes(repo_root / POLICY_PATH)
    if raw is None:
        raise Refusal(["the policy file is missing or not a regular file"])
    try:
        policy = json.loads(raw.decode("utf-8"), object_pairs_hook=_strict_object)
    except (UnicodeDecodeError, ValueError):
        raise Refusal(["the policy file is not valid JSON"])
    expected = expected_policy()
    if not isinstance(policy, dict):
        raise Refusal(["the policy file is not a JSON object"])
    differing = sorted(
        key for key in set(expected) | set(policy)
        if key != "retention" and _canonical(policy.get(key)) != _canonical(expected.get(key))
    )
    if differing or "retention" not in policy:
        raise Refusal([f"the policy file does not equal the values fixed in the script (keys: {', '.join(differing) or 'retention'})"])
    return policy, _sha256(raw)


# ---------------------------------------------------------------------------------------------
# The order and the manifest entry
# ---------------------------------------------------------------------------------------------


def retention_problems(retention: Any, repo_root: Path) -> list[str]:
    """The D-5c fields the human sets. Every one must be present and the decision record must exist and match its sha256."""
    if not isinstance(retention, dict):
        return ["order retention must be a mapping holding the D-5c fields"]
    problems: list[str] = []
    for key in ("period", "deletion_trigger"):
        value = retention.get(key)
        if not (isinstance(value, str) and value.strip()):
            problems.append(f"order retention.{key} is not set: D-5c (retention period and deletion trigger) is the human's decision")
    if retention.get("decided_by") != "human":
        problems.append("order retention.decided_by must be human")
    record = retention.get("decision_record")
    if not (isinstance(record, dict) and isinstance(record.get("path"), str) and record["path"].startswith(DECISION_RECORD_PREFIX)
            and isinstance(record.get("sha256"), str) and vm.SHA256_RE.match(record["sha256"])):
        problems.append("order retention.decision_record must name a docs/agent-runs/ record with its sha256")
    else:
        actual = _regular_file_bytes(repo_root / record["path"])
        if actual is None or _sha256(actual) != record["sha256"]:
            problems.append("order retention.decision_record is missing or does not hash to its recorded sha256")
    if retention.get("covers") != list(RETENTION_COVERS):
        problems.append("order retention.covers must list exactly the three outside-Git records")
    return problems


def expected_authorized() -> dict:
    return {
        "n": COHORT_SIZE, "max_get_attempts": MAX_GET_ATTEMPTS, "gets_per_slot": 1, "retries": 0, "concurrency": 1,
        "max_body_bytes_per_request": MAX_BODY_BYTES, "max_cumulative_body_bytes": MAX_CUMULATIVE_BYTES,
        "min_seconds_between_request_starts": MIN_SECONDS_BETWEEN_STARTS, "connect_timeout_seconds": CONNECT_TIMEOUT_SECONDS,
        "read_timeout_seconds": READ_TIMEOUT_SECONDS, "request_deadline_seconds": REQUEST_DEADLINE_SECONDS,
        "cohort_sha256": COHORT_SHA256,
    }


def load_order(repo_root: Path, policy: dict, policy_sha256: str, require_issued: bool = True) -> tuple[list[str], Optional[str]]:
    raw = _regular_file_bytes(repo_root / ORDER_PATH)
    if raw is None:
        return ["the order record is missing or not a regular file"], None
    try:
        doc = _parse_yaml(raw)
    except (UnicodeDecodeError, vm.yaml.YAMLError):
        return ["the order record cannot be parsed"], None
    if not isinstance(doc, dict):
        return ["the order record must be a mapping"], None
    problems: list[str] = []
    for key, value in (
        ("order_schema_version", ORDER_SCHEMA), ("order_id", ORDER_ID), ("batch_id", BATCH_ID), ("batch_kind", BATCH_KIND),
        ("mode", "live_api"), ("sources", ["orcid"]), ("hosts", [HOST]), ("issued_by", "human"), ("destination", BATCH_DIR_REL),
    ):
        if doc.get(key) != value:
            problems.append(f"order {key} must be {value!r}")
    if require_issued and doc.get("order_status") != "ISSUED":
        problems.append("order order_status is not ISSUED: only the human issues this order, after the I2 APPROVE and the human decisions")
    for key, reference in (("authorization_evidence", HUMAN_ORDER), ("authority", AUTHORITY), ("policy", {"path": POLICY_PATH, "sha256": policy_sha256}), ("er_policy", {"path": ER_POLICY["path"], "sha256": ER_POLICY["sha256"]})):
        node = doc.get(key)
        if not (isinstance(node, dict) and node.get("path") == reference["path"] and node.get("sha256") == reference["sha256"]):
            problems.append(f"order {key} must name {reference['path']} with its sha256")
    authorized = doc.get("authorized")
    if not isinstance(authorized, dict) or _canonical(authorized) != _canonical(expected_authorized()):
        problems.append("order authorized must repeat the bounds and the cohort sha256 exactly")
    for reference in (HUMAN_ORDER, AUTHORITY):
        actual = _regular_file_bytes(repo_root / reference["path"])
        if actual is None or _sha256(actual) != reference["sha256"]:
            problems.append(f"{reference['path']} is missing or does not hash to its recorded sha256")
    if require_issued:
        problems += retention_problems(doc.get("retention"), repo_root)
        if policy.get("retention") is not None and _canonical(policy.get("retention")) != _canonical(doc.get("retention")):
            problems.append("the policy retention block is set and differs from the order's retention block")
    return problems, _sha256(raw)


def manifest_batch_problems(repo_root: Path, order_sha256: Optional[str], policy_sha256: Optional[str]) -> list[str]:
    raw = _regular_file_bytes(repo_root / MANIFEST_PATH)
    if raw is None:
        return ["the manifest is not a readable regular file"]
    try:
        doc = _parse_yaml(raw)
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
    execution = batch.get("execution")
    if batch.get("batch_state") == "EXECUTED" or (isinstance(execution, dict) and execution.get("consumed_state") == "CONSUMED"):
        problems.append("the manifest batch is EXECUTED or CONSUMED: the one execution is used (no resume, no second run)")
    elif batch.get("batch_state") != "ISSUED":
        problems.append("the manifest batch is not ISSUED (PREPARED is not executable)")
    if (batch.get("order") or {}).get("sha256") != order_sha256:
        problems.append("the manifest batch does not pin this order record by sha256")
    if (batch.get("policy") or {}).get("sha256") != policy_sha256:
        problems.append("the manifest batch does not pin this policy file by sha256")
    return problems


def _ignore_rule_present(repo_root: Path) -> bool:
    raw = _regular_file_bytes(repo_root / ".gitignore")
    return raw is not None and any(line.strip() in GITIGNORE_RULES for line in raw.decode("utf-8", "replace").splitlines())


def _no_symlink_components(repo_root: Path, rel: str) -> list[str]:
    problems: list[str] = []
    current = repo_root
    for part in rel.rstrip("/").split("/"):
        current = current / part
        if current.is_symlink():
            problems.append(f"path component {part} of {rel} is a symbolic link")
        elif os.path.lexists(current) and not current.is_dir():
            problems.append(f"path component {part} of {rel} is not a directory")
    return problems


def cache_gate_problems(repo_root: Path) -> list[str]:
    """Execute only: the batch directory must not exist. Reads directory entries only; reads no cache file."""
    problem = vm.local_cache_path_problem(BATCH_DIR_REL)
    if problem:
        return [f"batch path: {problem}"]
    problems = _no_symlink_components(repo_root, BATCH_DIR_REL)
    if os.path.lexists(repo_root / BATCH_DIR_REL):
        problems.append("the batch directory already exists: the execution is CONSUMED (no resume, no second run)")
    return problems


def evaluate_gates(repo_root: Path, script_path: Path, require_issued: bool = True) -> dict:
    """Every gate that needs no cache access. --plan reports them; --execute requires them."""
    reasons: list[str] = []
    gates: dict[str, Any] = {"selection": None, "policy_sha256": None, "order_sha256": None, "hashes": None, "reasons": reasons}
    try:
        gates["selection"] = selector.recompute_and_verify(repo_root)
    except selector.Refusal as exc:
        reasons += [f"cohort: {reason}" for reason in exc.reasons]
    policy = None
    try:
        policy, gates["policy_sha256"] = load_policy(repo_root)
    except Refusal as exc:
        reasons += exc.reasons
    if policy is not None:
        problems, gates["order_sha256"] = load_order(repo_root, policy, gates["policy_sha256"], require_issued)
        reasons += problems
        if require_issued:
            reasons += manifest_batch_problems(repo_root, gates["order_sha256"], gates["policy_sha256"])
    else:
        reasons.append("the order cannot be checked without a valid policy")
    if not _ignore_rule_present(repo_root):
        reasons.append(".gitignore does not ignore datasets/cache/")
    hashes = {}
    for key, name in (("script", None), ("transport", TRANSPORT_FILENAME), ("body_rules", BODY_MODULE_FILENAME), ("selector", SELECTOR_FILENAME)):
        data = _regular_file_bytes(script_path if name is None else script_path.with_name(name))
        if data is None:
            reasons.append(f"{name or script_path.name} cannot be read, so its hash cannot be recorded")
        else:
            hashes[key] = _sha256(data)
    gates["hashes"] = hashes if len(hashes) == 4 else None
    return gates


# ---------------------------------------------------------------------------------------------
# The capture
# ---------------------------------------------------------------------------------------------


class _Stop(Exception):
    def __init__(self, outcome: str, detail: str):
        super().__init__(detail)
        self.outcome = outcome
        self.detail = detail


def next_read_size(taken: int, cumulative: int) -> int:
    return max(0, min(MAX_BODY_BYTES - taken, MAX_CUMULATIVE_BYTES - cumulative, READ_CHUNK_BYTES))


class BatchFiles:
    """The batch directory in the ignored cache. Every file is created exclusively; nothing is overwritten or removed."""

    def __init__(self, repo_root: Path):
        self.dir = repo_root / BATCH_DIR_REL
        self.requests_fd: Optional[int] = None
        self.lines = 0

    def create(self, marker: dict) -> str:
        os.mkdir(self.dir)
        data = (json.dumps(marker, sort_keys=True, indent=2) + "\n").encode("utf-8")
        _create_exclusive(self.dir / MARKER_NAME, data)
        self.requests_fd = os.open(self.dir / REQUESTS_NAME, os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_APPEND | getattr(os, "O_NOFOLLOW", 0), 0o644)
        return _sha256(data)

    def emit(self, record: dict) -> None:
        if self.requests_fd is None:
            raise RuntimeError("requests.jsonl is not open")
        view = memoryview(json.dumps(record, sort_keys=True, separators=(",", ":"), ensure_ascii=True).encode("ascii") + b"\n")
        while view:
            written = os.write(self.requests_fd, view)
            view = view[written:]
        os.fsync(self.requests_fd)
        self.lines += 1

    def store_body(self, slot: str, body: bytes) -> str:
        name = f"slot-{slot}.body"
        target = self.dir / name
        try:
            _create_exclusive(target, body)
        except BaseException:
            # Review 4I-I2 F12: never leave a partial body behind; the caller records INTERNAL_ERROR with no body stored.
            try:
                if os.path.lexists(target):
                    os.unlink(target)
            except OSError:
                pass
            raise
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
    """Run the two slots over an injected transport. Sequential; no retry; the first ending event skips the rest."""

    def __init__(self, members: list[str], transport: Any, files: BatchFiles, clock: Callable[[], float] = time.monotonic,
                 sleeper: Callable[[float], None] = time.sleep, now: Callable[[], datetime] = _now):
        if len(members) != COHORT_SIZE or _sha256(selector.cohort_text(members)) != COHORT_SHA256:
            raise Refusal(["the capture runs only the ratified two-iD cohort"])
        self.members, self.transport, self.files = list(members), transport, files
        self.clock, self.sleeper, self.now = clock, sleeper, now
        self.cumulative = 0
        self.last_start: Optional[float] = None
        self.results: list[dict] = []
        self.ended_by: Optional[str] = None  # the first event that ended the run
        self.stopped = 0
        self.failure: Optional[str] = None

    def run(self) -> None:
        for slot, orcid_id in zip(SLOTS, self.members):
            if self.ended_by is not None:
                self.skip(slot, SKIP_AFTER_STOP)
                continue
            if self.cumulative + MAX_BODY_BYTES > MAX_CUMULATIVE_BYTES:
                self.skip(slot, SKIP_PRECHECK)
                self.ended_by = SKIP_PRECHECK
                continue
            try:
                self.space()
            except KeyboardInterrupt:
                self.skip(slot, SKIP_INTERRUPTED)
                self.ended_by = SKIP_INTERRUPTED
                self.failure = "KeyboardInterrupt"
                continue
            except Exception as exc:
                self.skip(slot, SKIP_INTERNAL)
                self.ended_by = SKIP_INTERNAL
                self.failure = type(exc).__name__
                continue
            self.attempt(slot, orcid_id)

    def skip(self, slot: str, reason: str) -> None:
        record = {"event": "skip", "batchId": BATCH_ID, "slot": slot, "reason": reason, "attempted": False}
        self.files.emit(record)
        self.results.append(dict(record, outcome=None))

    def space(self) -> None:
        if self.last_start is None:
            return
        for _ in range(1000):
            wait = MIN_SECONDS_BETWEEN_STARTS - (self.clock() - self.last_start)
            if wait <= 0:
                return
            self.sleeper(wait)
        raise RuntimeError("the clock did not advance while spacing requests")

    def attempt(self, slot: str, orcid_id: str) -> None:
        url = build_url(orcid_id)
        result: dict = {
            "event": "outcome", "batchId": BATCH_ID, "slot": slot, "startedAt": _utc(self.now()), "attempted": None,
            "httpStatus": None, "authenticationRefusal": False, "contentType": None, "bodyBytesCounted": 0,
            "rawBodyByteLength": None, "rawBodySha256": None, "bodyFile": None, "detail": "", "offendingKeys": [],
            "unexpectedTopLevelKeyCount": None, "emptyWorksList": None,
        }
        self.files.emit({"event": "start", "batchId": BATCH_ID, "slot": slot, "startedAt": result["startedAt"]})
        progress = {"connect_started": False}
        started = self.clock()
        self.last_start = started
        holder: dict = {}
        outcome = self.exchange_safely(url, orcid_id, result, progress, started, holder)
        response = holder.get("response")
        if response is not None:
            try:
                response.close()
            except BaseException:
                pass
        result["attempted"] = bool(progress.get("connect_started"))
        if not result["attempted"]:
            # Nothing reached the ORCID host: the request is SKIPPED, not STOPPED (07 E-C C.3).
            reason = SKIP_INTERRUPTED if outcome == "INTERRUPTED" else SKIP_INTERNAL
            self.failure = self.failure or ("KeyboardInterrupt" if reason == SKIP_INTERRUPTED else "INTERNAL_ERROR_BEFORE_CONNECT")
            self.files.emit({"event": "skip", "batchId": BATCH_ID, "slot": slot, "reason": reason, "attempted": False, "detail": result["detail"]})
            self.results.append({"event": "skip", "slot": slot, "reason": reason, "attempted": False, "outcome": None})
            self.ended_by = reason
            return
        if result["bodyFile"] is None:
            result["rawBodyByteLength"] = None
            result["rawBodySha256"] = None
        result["outcome"] = outcome
        result["cumulativeBodyBytes"] = self.cumulative
        result["finishedAt"] = _utc(self.now())
        self.files.emit(result)
        self.results.append(result)
        if outcome != OK_RECORDED:
            self.stopped = 1
            self.ended_by = outcome

    def exchange_safely(self, url: str, orcid_id: str, result: dict, progress: dict, started: float, holder: dict) -> str:
        try:
            try:
                response = self.transport.request("GET", url, dict(REQUEST_HEADERS), CONNECT_TIMEOUT_SECONDS, READ_TIMEOUT_SECONDS, progress,
                                                  deadline_seconds=REQUEST_DEADLINE_SECONDS)
            except OSError as exc:
                raise _Stop(self.classify_request_error(exc, progress), f"request failed: {type(exc).__name__}")
            holder["response"] = response
            if self.clock() - started > REQUEST_DEADLINE_SECONDS:
                raise _Stop("TIMEOUT", "the per-request deadline was exceeded before the response")
            return self.exchange(response, orcid_id, result, started)
        except _Stop as stop:
            result["detail"] = stop.detail
            return stop.outcome
        except KeyboardInterrupt:
            result["detail"] = "interrupted"
            self.failure = "KeyboardInterrupt"
            return "INTERRUPTED"
        except Exception as exc:
            result["detail"] = type(exc).__name__
            self.failure = type(exc).__name__
            return "INTERNAL_ERROR"

    @staticmethod
    def classify_request_error(exc: BaseException, progress: dict) -> str:
        if getattr(exc, "kind", None) == "connect":
            return exc.outcome
        if getattr(exc, "kind", None) == "refused" or not progress.get("connect_started"):
            return "INTERNAL_ERROR"
        if isinstance(exc, TimeoutError):
            return "TIMEOUT"
        return "PROTOCOL_ERROR"

    def exchange(self, response: Any, orcid_id: str, result: dict, started: float) -> str:
        status = getattr(response, "status", None)
        result["httpStatus"] = status if type(status) is int else None
        headers = getattr(response, "headers", {})
        headers = headers if isinstance(headers, dict) else {}
        content_type = headers.get("content-type")
        result["contentType"] = content_type[:200] if isinstance(content_type, str) else None
        if type(status) is not int or status != 200:
            if status in AUTH_REFUSAL_STATUSES:
                result["authenticationRefusal"] = True
                raise _Stop("HTTP_STATUS_STOP", f"HTTP {status}: AUTHENTICATION REFUSAL; body not read; the stop rule applies")
            raise _Stop("HTTP_STATUS_STOP", f"HTTP {status}; body not read; no redirect is followed")
        encoding = headers.get("content-encoding")
        if encoding is not None and str(encoding).strip().lower() != "identity":
            raise _Stop("PROTOCOL_ERROR", "a compressed body was returned although identity was requested; body not read")
        body = self.read_body(response, headers, result, started)
        verdict = body_rules.classify_body(body, content_type, orcid_id)
        result["detail"] = verdict.get("detail", "")
        result["offendingKeys"] = verdict.get("offendingKeys", [])
        if verdict["outcome"] != OK_RECORDED:
            return verdict["outcome"]
        result["unexpectedTopLevelKeyCount"] = verdict.get("unexpectedTopLevelKeyCount")
        result["emptyWorksList"] = verdict.get("emptyWorksList")
        result["bodyFile"] = self.files.store_body(result["slot"], body)
        result["rawBodyByteLength"] = len(body)
        result["rawBodySha256"] = _sha256(body)
        return OK_RECORDED

    def read_body(self, response: Any, headers: dict, result: dict, started: float) -> bytes:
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
                raise _Stop("BODY_OVER_CAP", "the body fills the allowance and its end is not established")
            try:
                if callable(setter):
                    setter(min(READ_TIMEOUT_SECONDS, remaining))
                data = response.read(size)
            except OSError as exc:
                partial = getattr(exc, "partial", b"")
                partial = bytes(partial) if isinstance(partial, (bytes, bytearray)) else b""
                self.count(result, min(len(partial), size))
                kind = getattr(exc, "kind", None)
                if isinstance(exc, TimeoutError):
                    raise _Stop("TIMEOUT", "a read timed out")
                if kind == "incomplete":
                    raise _Stop("TRUNCATED_BODY", "the body ended before its declared length")
                # Review 4I-I2 F7, the policy's definitions: TRUNCATED_BODY only when the body ends before its declared length;
                # any other transport failure while reading (a reset, an SSL error, a protocol error) is PROTOCOL_ERROR.
                raise _Stop("PROTOCOL_ERROR", f"read failed: {type(exc).__name__}")
            if not isinstance(data, (bytes, bytearray)):
                raise _Stop("PROTOCOL_ERROR", "the transport returned a non-bytes body chunk")
            if len(data) > size:
                self.count(result, size)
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

    def count(self, result: dict, received: int) -> None:
        self.cumulative += received
        result["bodyBytesCounted"] += received

    def accounting(self) -> dict:
        ok = sum(1 for item in self.results if item.get("outcome") == OK_RECORDED)
        skipped = sum(1 for item in self.results if item.get("event") == "skip")
        attempted = sum(1 for item in self.results if item.get("event") == "outcome")
        return {"n": COHORT_SIZE, "ok_recorded": ok, "stopped": self.stopped, "skipped": skipped, "attempted": attempted}

    def run_state(self) -> str:
        if self.failure is not None:
            return "INTERRUPTED_OR_FAILED"
        if self.stopped:
            return "STOPPED"
        if self.ended_by is not None:
            return "ENDED_BY_SKIP"
        return "COMPLETE"


def accounting_problems(accounting: dict) -> list[str]:
    problems = []
    if accounting["ok_recorded"] + accounting["stopped"] + accounting["skipped"] != accounting["n"]:
        problems.append("OK_RECORDED + STOPPED + SKIPPED does not equal N")
    if accounting["attempted"] != accounting["ok_recorded"] + accounting["stopped"]:
        problems.append("attempted does not equal OK_RECORDED + STOPPED")
    if accounting["stopped"] not in (0, 1):
        problems.append("STOPPED is not 0 or 1")
    return problems


def build_real_transport() -> Any:
    """The only place the real transport is built. Reached only after the attempt marker exists."""
    import orcid_works_transport

    return orcid_works_transport.HttpsTransport()


def execute(repo_root: Path, gates: dict, transport_factory: Optional[Callable[[], Any]], clock: Callable[[], float],
            sleeper: Callable[[float], None], now: Callable[[], datetime], out: Any = None) -> int:
    out = out or sys.stdout
    members = gates["selection"].members
    for part in ("datasets/cache", CACHE_ROOT.rstrip("/")):
        target = repo_root / part
        if not os.path.lexists(target):
            os.mkdir(target)
    files = BatchFiles(repo_root)
    started_at = _utc(now())
    marker = {
        "recordType": "orcid-works-pilot-attempt-marker-v1", "batchId": BATCH_ID, "createdAt": started_at,
        "scriptSha256": gates["hashes"]["script"], "transportSha256": gates["hashes"]["transport"],
        "policySha256": gates["policy_sha256"], "orderSha256": gates["order_sha256"], "cohortSha256": COHORT_SHA256,
        "note": "Created with O_EXCL before any name resolution or socket. Never removed. Its existence consumes the ONE execution.",
    }
    marker_sha = files.create(marker)
    capture: Optional[Capture] = None
    try:
        transport = (transport_factory or build_real_transport)()
        capture = Capture(members, transport, files, clock, sleeper, now)
        capture.run()
    except BaseException as exc:
        if capture is None:
            capture = Capture(members, None, files, clock, sleeper, now)
            capture.failure = type(exc).__name__
            for slot in SLOTS:
                reason = SKIP_INTERNAL if capture.ended_by is None else SKIP_AFTER_STOP
                try:
                    capture.skip(slot, reason)
                except BaseException:
                    break
                capture.ended_by = capture.ended_by or reason
        else:
            capture.failure = type(exc).__name__
    files.close()
    jsonl = (files.dir / REQUESTS_NAME).read_bytes()
    accounting = capture.accounting()
    auth = any(item.get("authenticationRefusal") for item in capture.results)
    record = {
        "recordType": "orcid-works-pilot-batch-record-v1",
        "batchId": BATCH_ID, "batchKind": BATCH_KIND, "orderId": ORDER_ID,
        "nonce": secrets.token_hex(16),
        "startedAt": started_at, "finishedAt": _utc(now()),
        "order": {"path": ORDER_PATH, "sha256": gates["order_sha256"]},
        "policy": {"path": POLICY_PATH, "sha256": gates["policy_sha256"]},
        "erPolicy": dict(ER_POLICY),
        "scriptSha256": gates["hashes"]["script"], "transportSha256": gates["hashes"]["transport"],
        "bodyRulesSha256": gates["hashes"]["body_rules"], "selectorSha256": gates["hashes"]["selector"],
        "attemptMarker": {"file": MARKER_NAME, "sha256": marker_sha},
        "cohort": {"size": COHORT_SIZE, "sha256": COHORT_SHA256, "slotOrder": list(SLOTS)},
        "runState": capture.run_state(), "endedBy": capture.ended_by or "NONE", "failure": capture.failure,
        "authenticationRefusal": auth,
        "accounting": accounting,
        "accountingProblems": accounting_problems(accounting),
        "cumulativeBodyBytes": capture.cumulative,
        "slots": [
            {key: item.get(key) for key in ("slot", "event", "outcome", "reason", "attempted", "httpStatus", "authenticationRefusal",
                                            "contentType", "bodyFile", "rawBodySha256", "rawBodyByteLength", "bodyBytesCounted",
                                            "startedAt", "finishedAt", "detail", "offendingKeys", "unexpectedTopLevelKeyCount", "emptyWorksList")}
            for item in capture.results
        ],
        "bodyPins": [{"slot": item["slot"], "file": item["bodyFile"], "sha256": item["rawBodySha256"], "bytes": item["rawBodyByteLength"]}
                     for item in capture.results if item.get("bodyFile")],
        "requestsJsonl": {"file": REQUESTS_NAME, "sha256": _sha256(jsonl), "lines": files.lines},
        "requestHeadersSent": dict(REQUEST_HEADERS),
        "credentialsSent": False, "cookiesSent": False, "contactAddressSent": False,
        "statements": list(STATEMENTS),
    }
    data = files.write_batch_record(record)
    print(PER_SLOT_WARNING, file=out)  # review 4I-I2 INFO: before the run-state line, which already reflects per-slot outcomes
    print(f"ORCID works pilot {BATCH_ID}: run {record['runState']} (ended by {record['endedBy']}).", file=out)
    for item in capture.results:
        label = item.get("outcome") or f"SKIPPED {item.get('reason')}"
        print(f"  slot {item['slot']}: {label}", file=out)
    print("accounting: " + ", ".join(f"{key} {value}" for key, value in accounting.items()), file=out)
    print(f"batch-record.json sha256 {_sha256(data)} (outside Git; this hash is the C.4 item 4 value)", file=out)
    print(f"The execution is CONSUMED ({BATCH_DIR_REL}{MARKER_NAME} exists and is never removed).", file=out)
    if record["accountingProblems"]:
        print("ACCOUNTING IDENTITY VIOLATED: " + "; ".join(record["accountingProblems"]), file=out)
        return EXIT_FAILED
    if capture.failure is not None:
        return EXIT_FAILED
    if auth:
        print("AUTHENTICATION REFUSAL (HTTP 401 or 403): the stop rule applied. Report the evidence to the human, who decides on "
              "the registered Public API route. Do not create an account or obtain credentials.", file=out)
        return EXIT_AUTH_REFUSAL
    if capture.stopped:
        return EXIT_STOPPED
    if accounting["skipped"]:
        return EXIT_SKIPPED
    return EXIT_OK


def render_plan(gates: dict) -> list[str]:
    lines = [
        "ORCID WORKS PILOT PLAN (offline). No socket is opened, no name is resolved, and datasets/cache/ is not read.",
        f"Batch {BATCH_ID} (kind {BATCH_KIND}); order record {ORDER_PATH}; policy {POLICY_PATH}.",
        f"Request: GET {URL_TEMPLATE} with Accept {REQUEST_HEADERS['Accept']}; anonymous; official support UNCONFIRMED.",
        f"Bounds: at most {MAX_GET_ATTEMPTS} GETs (1 per slot, A then B), 0 retries, no redirect, >= {MIN_SECONDS_BETWEEN_STARTS} s between starts, "
        f"timeouts {CONNECT_TIMEOUT_SECONDS} s connect, {READ_TIMEOUT_SECONDS} s read, {REQUEST_DEADLINE_SECONDS} s per request; "
        f"{MAX_BODY_BYTES} B per body, {MAX_CUMULATIVE_BYTES} B cumulative.",
    ]
    selection = gates["selection"]
    if selection is None:
        lines.append("Cohort: could not be recomputed or does not equal the ratified digest.")
    else:
        # Review 4I-I2 F1: no iD hash prefix, work key or DOI in the plan; slots by label and tier only.
        lines.append("Slots: " + ", ".join(f"{slot['slot']} ({slot['tier']})" for slot in selection.slots))
        lines.append(f"Cohort SHA-256 {selection.cohort_sha256} (ratified {COHORT_SHA256})")
    if gates["policy_sha256"]:
        lines.append(f"Policy sha256 {gates['policy_sha256']}; order sha256 {gates['order_sha256']}")
    if gates["hashes"]:
        lines.append("Script hashes: " + ", ".join(f"{key} {value}" for key, value in sorted(gates["hashes"].items())))
    if gates["reasons"]:
        lines.append("--execute would be REFUSED before anything is created, because:")
        lines += [f"  - {reason}" for reason in gates["reasons"]]
    else:
        lines.append("Offline gates are clear. --execute also checks that the batch directory does not exist. Live execution is the human's.")
    return lines


def main(argv: Optional[list[str]] = None, *, repo_root: Path = vm.REPO_ROOT, transport_factory: Optional[Callable[[], Any]] = None,
         clock: Callable[[], float] = time.monotonic, sleeper: Callable[[float], None] = time.sleep, now: Callable[[], datetime] = _now,
         script_path: Optional[Path] = None) -> int:
    parser = argparse.ArgumentParser(description="ONE bounded ORCID public /works pilot (Phase 4I). Default is --plan. Human-run only.",
                                     allow_abbrev=False)
    group = parser.add_mutually_exclusive_group()
    group.add_argument("--plan", action="store_true", help="offline plan: no socket, no cache access (the default)")
    group.add_argument("--execute", action="store_true", help="THE single execution; needs --confirm-batch")
    parser.add_argument("--confirm-batch", metavar="BATCH_ID", help=f"must be {BATCH_ID} for --execute")
    try:
        args = parser.parse_args(argv)
    except SystemExit as exc:
        return EXIT_USAGE if exc.code else EXIT_OK
    script = script_path or Path(__file__).resolve()
    if args.execute and args.confirm_batch != BATCH_ID:
        print(f"ERROR: --execute needs --confirm-batch {BATCH_ID}", file=sys.stderr)
        return EXIT_USAGE
    if not args.execute and args.confirm_batch is not None:
        print("ERROR: --confirm-batch is used only with --execute", file=sys.stderr)
        return EXIT_USAGE
    gates = evaluate_gates(repo_root, script)
    if not args.execute:
        print("\n".join(render_plan(gates)))
        return EXIT_OK
    reasons = list(gates["reasons"])
    if not reasons:
        reasons += cache_gate_problems(repo_root)
    if reasons:
        print("REFUSED: the execution is not started. No marker was created, no name was resolved, no socket was opened.", file=sys.stderr)
        for reason in reasons:
            print(f"  - {reason}", file=sys.stderr)
        return EXIT_REFUSED
    try:
        return execute(repo_root, gates, transport_factory, clock, sleeper, now)
    except FileExistsError as exc:
        print(f"REFUSED: {exc}. The batch already exists; nothing was overwritten.", file=sys.stderr)
        return EXIT_REFUSED


if __name__ == "__main__":
    sys.exit(main())
