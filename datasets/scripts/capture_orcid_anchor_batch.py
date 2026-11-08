#!/usr/bin/env python3
"""Phase 4K work order 4K-C-DSE-1 item 4: the ORCID public works-summary batch over the frozen 12-iD anchor cohort. HUMAN-RUN ONLY.

DRAFTED, NOT RUN. The order datasets/acquisition-orders/orcid-works-anchor-2026-11-06.yaml is DRAFT, so --execute refuses before
any marker, name resolution or socket. Authority: the human orders docs/agent-runs/phase-04/phase-4k/00-order.txt (DEC-3: K-3a,
N = 12; K-3c (a); K-3d works summary only; K-3e (i)) and 03-order-4k-0-acceptance-and-orcid-package.txt item 4. The batch kind
orcid-works-anchor supersedes the 4I orcid-works-pilot kind for this batch only (next-slice-4k/04 A-8).

It extends the reviewed 4I capture (capture_orcid_works_pilot.py, imported READ-ONLY so its 4I pins stay valid): the request,
the transport (orcid_works_transport.py, unchanged: verified HTTPS to pub.orcid.org, URL shape /v3.0/<iD>/works only), the body
rules (orcid_works_body.py, unchanged), the outcome classes, the stop precedence and the response exchange are the 4I ones. What
changes: N = 12 records instead of two slots, the cumulative cap N x 1 MiB, the cohort (select_orcid_anchor_cohort.py), the order,
the manifest gate and the record-ordinal file names (record-01.body to record-12.body; no iD or iD hash in any cache name).

Modes (exactly one; no flag means --plan):
  --plan     Offline. Recomputes the cohort (counts and digests only), checks the order and the manifest, runs the manifest
             validator in process (decision 3(i)), and prints every reason --execute would be refused. Opens no socket,
             resolves no name, reads nothing under datasets/cache/.
  --execute  THE single execution; needs --confirm-batch orcid-works-anchor-2026-11-06-b1. Refuses before creating anything unless
             every gate is clear:
               - the order is ISSUED by the human, with an issuance block naming the human's issuing order by sha256;
               - the order's authorized block repeats the bounds below and the frozen cohort digest exactly (n = 12);
               - the order's retention block holds the human's DEC-3 cutoff and notice trigger exactly;
               - the cohort recomputes offline to the frozen digest with exactly N = 12 members, and the 4I pilot pair matches;
               - the manifest records DEC-3 as DECIDED_BATCH_SCOPE_ONLY naming this order, and an api_capture_batches entry for
                 this batch (kind orcid-works-anchor) is ISSUED and pins this order by sha256;
               - decision 3(i) (4K-CAP-DSE-6): the manifest validator, run in process with its CLI's rules, reports STRUCTURAL
                 VALIDITY PASS for the whole manifest and exactly one batch verdict for this batch, NO_VALIDATOR_BLOCKER with zero
                 blockers. A validator exception, a missing, duplicate or unknown verdict refuses. Source readiness (the
                 validator's exit code 3) is not a gate;
               - .gitignore ignores datasets/cache/ and the batch directory does not exist.
             Then: the batch directory, the attempt marker (O_EXCL, BEFORE any name resolution or socket), requests.jsonl, and only
             then the transport. The marker is never removed: the execution is CONSUMED whatever happens next.

Requests: GET https://pub.orcid.org/v3.0/{iD}/works, Accept application/vnd.orcid+json, Accept-Encoding identity, the generic 4I
User-Agent with no contact address; no credentials, cookies, redirects, retries or pagination. One GET per record, in frozen cohort
order, concurrency 1, at least 5 s between request starts. Timeouts connect 15 s, read 30 s, deadline 60 s per request. Caps
1,048,576 B per body and 12,582,912 B cumulative, with the pre-check before every request.

Accounting: OK_RECORDED + STOPPED + SKIPPED = N at capture (TRACKED_CAP_EXCLUDED is assigned later by the projection and is 0
here); attempted = OK_RECORDED + STOPPED; STOPPED is 0 or 1.

Console output: outcome classes and totals only. No raw iD, body, name or URL is printed. Raw bodies, requests.jsonl and the batch
record stay PRIVATE in the ignored cache until the human's DEC-3 cutoff, 2026-11-30 23:59 America/Chicago (K-3c (a)).

Exit codes: 0 every record OK_RECORDED (and --plan, whatever it reports); 2 usage; 4 refused before anything was created
(including a validator-verdict refusal); 5 interrupted or failed after the marker; 6 STOPPED; 7 STOPPED on an authentication
refusal (401 or 403); 8 ended by the cumulative-cap pre-check only. Codes 1 and 3 are the validator's own, never this script's.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import secrets
import sys
import time
from datetime import datetime
from pathlib import Path
from typing import Any, Callable, Optional

_SCRIPTS = str(Path(__file__).resolve().parent)
if _SCRIPTS not in sys.path:  # python3 -I does not put the script directory on sys.path
    sys.path.insert(0, _SCRIPTS)

import capture_orcid_works_pilot as pilot
import select_orcid_anchor_cohort as cohort_rules
import validate_manifest as vm

EXIT_OK = pilot.EXIT_OK
EXIT_USAGE = pilot.EXIT_USAGE
EXIT_REFUSED = pilot.EXIT_REFUSED
EXIT_FAILED = pilot.EXIT_FAILED
EXIT_STOPPED = pilot.EXIT_STOPPED
EXIT_AUTH_REFUSAL = pilot.EXIT_AUTH_REFUSAL
EXIT_SKIPPED = pilot.EXIT_SKIPPED

BATCH_KIND = "orcid-works-anchor"
ORDER_ID = "orcid-works-anchor-2026-11-06"
BATCH_ID = "orcid-works-anchor-2026-11-06-b1"
ORDER_PATH = "datasets/acquisition-orders/orcid-works-anchor-2026-11-06.yaml"
ORDER_SCHEMA = "orcid-works-anchor-order-v1"
MANIFEST_PATH = "datasets/dataset-manifest.yaml"
DEC3 = "DEC-3-ORCID-SAMPLE-ROUTE"
DEC3_STATUS = "DECIDED_BATCH_SCOPE_ONLY"
AUTHORIZATION = {"path": "docs/agent-runs/phase-04/phase-4k/00-order.txt",
                 "sha256": "1a2d555ab6274a874e276688564621d037769e87cc963cf6180939996cf4bd55"}
PREPARATION = {"path": "docs/agent-runs/phase-04/phase-4k/03-order-4k-0-acceptance-and-orcid-package.txt",
               "sha256": "24e77c5a954091d43af00eca491c2d7be169fe54e6cfba2d372552569c45a7df"}
DECISION_RECORD = {"path": "docs/agent-runs/phase-04/phase-4k/01-decisions-and-preconditions.md",
                   "sha256": "79927559d267440a510b04ece42c0dcb58f021482abdd27e6007d3789407a0bb"}

COHORT_SHA256 = cohort_rules.COHORT_SHA256
COHORT_SIZE = cohort_rules.COHORT_SIZE
HOST = pilot.HOST
URL_TEMPLATE = pilot.URL_TEMPLATE
REQUEST_HEADERS = dict(pilot.REQUEST_HEADERS)
MAX_BODY_BYTES = pilot.MAX_BODY_BYTES
MAX_CUMULATIVE_BYTES = COHORT_SIZE * MAX_BODY_BYTES  # N x 1 MiB (K-3a)
MIN_SECONDS_BETWEEN_STARTS = pilot.MIN_SECONDS_BETWEEN_STARTS
CONNECT_TIMEOUT_SECONDS = pilot.CONNECT_TIMEOUT_SECONDS
READ_TIMEOUT_SECONDS = pilot.READ_TIMEOUT_SECONDS
REQUEST_DEADLINE_SECONDS = pilot.REQUEST_DEADLINE_SECONDS
READ_CHUNK_BYTES = pilot.READ_CHUNK_BYTES

CACHE_ROOT = pilot.CACHE_ROOT
BATCH_DIR_REL = f"{CACHE_ROOT}{BATCH_ID}/"
MARKER_NAME = pilot.MARKER_NAME
REQUESTS_NAME = pilot.REQUESTS_NAME
BATCH_RECORD_NAME = pilot.BATCH_RECORD_NAME
OK_RECORDED = pilot.OK_RECORDED
SKIP_PRECHECK = pilot.SKIP_PRECHECK
SKIP_INTERRUPTED = pilot.SKIP_INTERRUPTED
SKIP_INTERNAL = pilot.SKIP_INTERNAL
SKIP_AFTER_STOP = pilot.SKIP_AFTER_STOP
HASHED_SCRIPTS = (("script", None), ("transport", "orcid_works_transport.py"), ("body_rules", "orcid_works_body.py"),
                  ("pilot_capture", "capture_orcid_works_pilot.py"), ("selector", "select_orcid_anchor_cohort.py"),
                  ("pilot_selector", "select_orcid_works_cohort.py"))

RETENTION_CUTOFF = "2026-11-30 23:59 America/Chicago"
EXPECTED_RETENTION = {
    "period": "until the earlier of the human's acceptance of the ORCID slice or 2026-11-30 23:59 America/Chicago",
    "cutoff": RETENTION_CUTOFF,
    "notice_trigger": "on notice of a visibility change or deactivation of a cohort iD's record, stop using the affected data and trigger deletion",
    "decided_by": "human",
    "decision_record": dict(DECISION_RECORD),
}

STATEMENTS = (
    "Anonymous production ORCID v3.0 public works-summary route (K-3a). Official support for anonymous reads is unconfirmed; the route is not authenticated.",
    "Live API captures, not a bulk release, and not DBLP-derived: only the 12-iD cohort comes from five pinned tracked samples.",
    "No credential, token, cookie or contact address is sent, stored or inferred.",
    "Not representative and not a coverage, match-rate, identity or linkage-yield measurement (N = 12).",
    "Application-level body-byte accounting, not TCP or TLS traffic accounting.",
    "The 4I pilot iDs are excluded (K-3e (i)); nothing from the 4I batch is used, compared or referenced per slot.",
)

Refusal = pilot.Refusal


def expected_authorized() -> dict:
    return {
        "n": COHORT_SIZE, "max_get_attempts": COHORT_SIZE, "gets_per_record": 1, "retries": 0, "concurrency": 1,
        "follow_redirects": False, "pagination": False, "cookies": False, "credentials": False,
        "max_body_bytes_per_request": MAX_BODY_BYTES, "max_cumulative_body_bytes": MAX_CUMULATIVE_BYTES,
        "min_seconds_between_request_starts": MIN_SECONDS_BETWEEN_STARTS, "connect_timeout_seconds": CONNECT_TIMEOUT_SECONDS,
        "read_timeout_seconds": READ_TIMEOUT_SECONDS, "request_deadline_seconds": REQUEST_DEADLINE_SECONDS,
        "cohort_sha256": COHORT_SHA256,
    }


def _read_yaml(repo_root: Path, rel: str) -> tuple[Any, Optional[bytes]]:
    raw = pilot._regular_file_bytes(repo_root / rel)
    if raw is None:
        return None, None
    try:
        return vm.load_yaml_strict(raw.decode("utf-8")), raw
    except (UnicodeDecodeError, vm.yaml.YAMLError):
        return None, raw


def _hash_reference_problems(repo_root: Path, node: Any, reference: dict, label: str) -> list[str]:
    if not (isinstance(node, dict) and node.get("path") == reference["path"] and node.get("sha256") == reference["sha256"]):
        return [f"order {label} must name {reference['path']} with its sha256"]
    actual = pilot._regular_file_bytes(repo_root / reference["path"])
    if actual is None or pilot._sha256(actual) != reference["sha256"]:
        return [f"{reference['path']} is missing or does not hash to its recorded sha256"]
    return []


def order_problems(repo_root: Path) -> tuple[list[str], Optional[str]]:
    """Every order gate. A DRAFT order is refused here, before anything else is created."""
    doc, raw = _read_yaml(repo_root, ORDER_PATH)
    if raw is None:
        return ["the order record is missing or not a regular file"], None
    if not isinstance(doc, dict):
        return ["the order record cannot be parsed as a mapping"], pilot._sha256(raw)
    problems: list[str] = []
    status = doc.get("order_status")
    if status != "ISSUED":
        problems.append(f"order order_status is {status!r}, not ISSUED: only the human issues this order (a DRAFT order is never executable)")
    for key, value in (
        ("order_schema_version", ORDER_SCHEMA), ("order_id", ORDER_ID), ("batch_id", BATCH_ID), ("batch_kind", BATCH_KIND),
        ("mode", "live_api"), ("sources", ["orcid"]), ("hosts", [HOST]), ("issued_by", "human"), ("destination", BATCH_DIR_REL),
    ):
        if doc.get(key) != value:
            problems.append(f"order {key} must be {value!r}")
    problems += _hash_reference_problems(repo_root, doc.get("authorization_evidence"), AUTHORIZATION, "authorization_evidence")
    problems += _hash_reference_problems(repo_root, doc.get("preparation_order"), PREPARATION, "preparation_order")
    authorized = doc.get("authorized")
    if not isinstance(authorized, dict) or pilot._canonical(authorized) != pilot._canonical(expected_authorized()):
        problems.append("order authorized must repeat the bounds and the frozen cohort sha256 exactly (n = 12)")
    elif authorized.get("n") != COHORT_SIZE:
        problems.append("order authorized.n is not N = 12")
    cohort = doc.get("cohort")
    if not (isinstance(cohort, dict) and cohort.get("sha256") == COHORT_SHA256 and cohort.get("size") == COHORT_SIZE):
        problems.append("order cohort must hold the frozen cohort sha256 and size 12")
    retention = doc.get("retention")
    if not isinstance(retention, dict):
        problems.append("order retention must be a mapping holding the human's DEC-3 retention fields")
    else:
        for key, value in EXPECTED_RETENTION.items():
            if pilot._canonical(retention.get(key)) != pilot._canonical(value):
                problems.append(f"order retention.{key} must equal the human's DEC-3 value")
        problems += _hash_reference_problems(repo_root, retention.get("decision_record"), DECISION_RECORD, "retention.decision_record")
    if status == "ISSUED":
        issuance = doc.get("issuance")
        human_order = issuance.get("human_order") if isinstance(issuance, dict) else None
        if not (isinstance(human_order, dict) and isinstance(human_order.get("path"), str)
                and human_order["path"].startswith("docs/agent-runs/") and isinstance(human_order.get("sha256"), str)
                and vm.SHA256_RE.match(human_order["sha256"])):
            problems.append("order issuance.human_order must name the human's issuing order under docs/agent-runs/ with its sha256")
        else:
            actual = pilot._regular_file_bytes(repo_root / human_order["path"])
            if actual is None or pilot._sha256(actual) != human_order["sha256"]:
                problems.append("order issuance.human_order is missing or does not hash to its recorded sha256")
    return problems, pilot._sha256(raw)


def manifest_problems(repo_root: Path, order_sha256: Optional[str]) -> list[str]:
    doc, raw = _read_yaml(repo_root, MANIFEST_PATH)
    if not isinstance(doc, dict):
        return ["the manifest is not a readable mapping"]
    problems: list[str] = []
    decision = (doc.get("human_decisions") or {}).get(DEC3)
    k3 = (decision.get("scoped_choice") or {}).get("k3_decision") if isinstance(decision, dict) else None
    if not isinstance(decision, dict) or decision.get("status") != DEC3_STATUS:
        problems.append(f"the manifest does not record {DEC3} as {DEC3_STATUS}")
    elif not (isinstance(k3, dict) and isinstance(k3.get("new_batch"), dict) and k3["new_batch"].get("order") == ORDER_PATH):
        problems.append(f"the manifest's DEC-3 record does not name {ORDER_PATH}")
    batches = doc.get(vm.API_BATCH_KEY)
    found = [item for item in batches or [] if isinstance(item, dict) and item.get("id") == BATCH_ID]
    if len(found) != 1:
        problems.append(f"the manifest must record exactly one api_capture_batches entry {BATCH_ID} (none exists while the order is DRAFT)")
        return problems
    batch = found[0]
    if batch.get("batch_kind") != BATCH_KIND:
        problems.append(f"the manifest batch must have batch_kind {BATCH_KIND}")
    execution = batch.get("execution")
    if batch.get("batch_state") == "EXECUTED" or (isinstance(execution, dict) and execution.get("consumed_state") == "CONSUMED"):
        problems.append("the manifest batch is EXECUTED or CONSUMED: the one execution is used (no resume, no second run)")
    elif batch.get("batch_state") != "ISSUED":
        problems.append("the manifest batch is not ISSUED")
    if (batch.get("order") or {}).get("sha256") != order_sha256:
        problems.append("the manifest batch does not pin this order record by sha256")
    return problems


def cache_gate_problems(repo_root: Path) -> list[str]:
    """Execute only, after every other gate: the batch directory must not exist. Reads no cache file."""
    problem = vm.local_cache_path_problem(BATCH_DIR_REL)
    if problem:
        return [f"batch path: {problem}"]
    problems = pilot._no_symlink_components(repo_root, BATCH_DIR_REL)
    if os.path.lexists(repo_root / BATCH_DIR_REL):
        problems.append("the batch directory already exists: the execution is CONSUMED (no resume, no second run)")
    return problems


VERDICT_PREFIX = "validator verdict: "
VERDICT_EXECUTABLE = "NO_VALIDATOR_BLOCKER"
VERDICT_NOT_EXECUTABLE = "NOT_EXECUTABLE"


def _indeterminate(why: str) -> list[str]:
    return [f"{VERDICT_PREFIX}INDETERMINATE ({why}); a missing, invalid or indeterminate verdict refuses execution"]


def validator_verdict(repo_root: Path) -> tuple[list[str], dict]:
    """Decision 3(i) (human order docs/agent-runs/phase-04/phase-4k/11-order-rulings-and-issuance.txt item 3; record 12).

    Runs the manifest validator IN PROCESS with the checker and the compute_batch_readiness rules its CLI uses: vm.validate_text
    over this repository's manifest text and samples tree, exactly as validate_manifest.main does. No rule is reimplemented here.
    Refuses unless all of these hold:
      (a) the global STRUCTURAL VALIDITY is PASS: zero structural issues anywhere in the manifest, and every required source
          evaluated. This also closes review INFO 6, because the batch verdict alone sees only issues local to the entry;
      (b) exactly one orcid-works-anchor batch verdict has the id orcid-works-anchor-2026-11-06-b1;
      (c) that verdict is NO_VALIDATOR_BLOCKER, with zero blockers and batch_state ISSUED.
    These each refuse with their own reason: an exception inside the validator; a validator rooted at another tree than repo_root,
    because its file pins would then be checked against the wrong files; a missing manifest; a missing or duplicate verdict; and
    any unknown or inconsistent state.

    Source readiness is NOT a capture gate. The validator's global exit code 3 means a structural PASS with at least one source
    BLOCKED. It does not refuse this batch: per the human's 3(i) wording, only the structural verdict and this batch's verdict
    count. The batch verdict is computed beside source readiness and never from it, and source readiness stays BLOCKED for
    reasons outside this batch.

    Returns (reasons, summary). The summary holds states, counts and the exit code only, never a cohort value."""
    summary: dict[str, Any] = {"structural": None, "batch_state": None, "verdict": None, "blockers": None, "exit_code": None}
    try:
        root = Path(repo_root)
        if root.resolve() != Path(vm.REPO_ROOT).resolve():
            return _indeterminate("the validator is rooted at a different tree than this capture, so its verdict is not for this "
                                  "manifest"), summary
        raw = pilot._regular_file_bytes(root / MANIFEST_PATH)
        if raw is None:
            return _indeterminate("the manifest is missing or not a regular file"), summary
        # The CLI reads the manifest with Path.read_text: UTF-8 with universal newlines.
        text = raw.decode("utf-8").replace("\r\n", "\n").replace("\r", "\n")
        result = vm.validate_text(text, vm.load_sample_tree(root))
        if not isinstance(result, vm.ValidationResult):
            return _indeterminate("the validator returned no validation result"), summary
        structural = bool(result.structural_pass)
        issues = list(result.issues)
        records = [record for record in result.batch_readiness if isinstance(record, vm.BatchReadiness) and record.batch_id == BATCH_ID]
        summary["exit_code"] = result.exit_code
    except Exception as exc:  # Any failure inside the validator is an indeterminate verdict, never a pass.
        return _indeterminate(f"the validator raised {type(exc).__name__}"), summary
    reasons: list[str] = []
    summary["structural"] = "PASS" if structural else "FAIL"
    if not structural:
        codes = sorted({str(issue.code) for issue in issues if isinstance(issue, vm.Issue)})
        detail = f"{len(issues)} structural issues: {', '.join(codes)}" if codes else "not every required source was evaluated"
        reasons.append(f"{VERDICT_PREFIX}STRUCTURAL VALIDITY is FAIL ({detail}); the capture requires a structural PASS of the "
                       "whole manifest")
    if not records:
        reasons.append(f"{VERDICT_PREFIX}no {BATCH_KIND} batch verdict for {BATCH_ID} (missing); the capture requires exactly one")
        return reasons, summary
    if len(records) > 1:
        reasons.append(f"{VERDICT_PREFIX}{len(records)} {BATCH_KIND} batch verdicts for {BATCH_ID} (duplicate); the capture requires "
                       "exactly one")
        return reasons, summary
    record = records[0]
    blockers = record.blockers if isinstance(record.blockers, list) else None
    summary.update(batch_state=str(record.batch_state), verdict=str(record.state), blockers=None if blockers is None else len(blockers))
    if blockers is None or not all(isinstance(blocker, vm.Blocker) for blocker in blockers):
        reasons += _indeterminate(f"the batch verdict for {BATCH_ID} has no readable blocker list")
    elif record.state == VERDICT_EXECUTABLE and not blockers and record.batch_state == "ISSUED":
        pass
    elif record.state == VERDICT_NOT_EXECUTABLE and blockers:
        kinds = ", ".join(str(blocker.kind) for blocker in blockers)
        reasons.append(f"{VERDICT_PREFIX}batch {BATCH_ID} is {VERDICT_NOT_EXECUTABLE} with {len(blockers)} blockers ({kinds}); "
                       f"the capture requires {VERDICT_EXECUTABLE} with zero blockers")
    else:
        reasons += _indeterminate(f"the batch verdict for {BATCH_ID} is not a known executable or blocked state")
    return reasons, summary


def evaluate_gates(repo_root: Path, script_path: Path) -> dict:
    """Every gate that needs no cache access. --plan reports them; --execute requires all of them."""
    reasons: list[str] = []
    gates: dict[str, Any] = {"selection": None, "order_sha256": None, "hashes": None, "validator": None, "reasons": reasons}
    problems, gates["order_sha256"] = order_problems(repo_root)
    reasons += problems
    try:
        selection = cohort_rules.recompute_and_verify(repo_root, COHORT_SHA256)
        if len(selection.members) != COHORT_SIZE:
            reasons.append(f"cohort: {len(selection.members)} members, not N = {COHORT_SIZE}")
        else:
            gates["selection"] = selection
    except (cohort_rules.Refusal, cohort_rules.base.Refusal) as exc:
        reasons += [f"cohort: {reason}" for reason in exc.reasons]
    reasons += manifest_problems(repo_root, gates["order_sha256"])
    # Decision 3(i): the validator's structural verdict and this batch's verdict. This runs before the cache gate, the marker, any
    # directory creation and any transport factory call, which all follow evaluate_gates in main().
    problems, gates["validator"] = validator_verdict(repo_root)
    reasons += problems
    if not pilot._ignore_rule_present(repo_root):
        reasons.append(".gitignore does not ignore datasets/cache/")
    hashes = {}
    for key, name in HASHED_SCRIPTS:
        data = pilot._regular_file_bytes(script_path if name is None else script_path.with_name(name))
        if data is None:
            reasons.append(f"{name or script_path.name} cannot be read, so its hash cannot be recorded")
        else:
            hashes[key] = pilot._sha256(data)
    gates["hashes"] = hashes if len(hashes) == len(HASHED_SCRIPTS) else None
    return gates


def next_read_size(taken: int, cumulative: int) -> int:
    return max(0, min(MAX_BODY_BYTES - taken, MAX_CUMULATIVE_BYTES - cumulative, READ_CHUNK_BYTES))


class BatchFiles(pilot.BatchFiles):
    """The batch directory in the ignored cache. Bodies are named by record ordinal only."""

    def __init__(self, repo_root: Path):
        super().__init__(repo_root)
        self.dir = repo_root / BATCH_DIR_REL

    def store_body(self, slot: str, body: bytes) -> str:
        name = f"record-{slot}.body"
        target = self.dir / name
        try:
            pilot._create_exclusive(target, body)
        except BaseException:
            try:
                if os.path.lexists(target):
                    os.unlink(target)
            except OSError:
                pass
            raise
        return name


class Capture(pilot.Capture):
    """The 4I capture generalized to N = 12 records. Refuses any cohort other than the frozen one BEFORE the transport is used."""

    def __init__(self, members: list[str], transport: Any, files: BatchFiles, clock: Callable[[], float] = time.monotonic,
                 sleeper: Callable[[float], None] = time.sleep, now: Callable[[], datetime] = pilot._now):
        if len(members) != COHORT_SIZE:
            raise Refusal([f"the capture runs only the frozen cohort of N = {COHORT_SIZE} iDs, not {len(members)}"])
        if pilot._sha256(cohort_rules.base.cohort_text(members)) != COHORT_SHA256:
            raise Refusal(["the capture runs only the frozen cohort: the cohort digest differs"])
        self.members, self.transport, self.files = list(members), transport, files
        self.clock, self.sleeper, self.now = clock, sleeper, now
        self.cumulative = 0
        self.last_start: Optional[float] = None
        self.results: list[dict] = []
        self.ended_by: Optional[str] = None
        self.stopped = 0
        self.failure: Optional[str] = None

    @staticmethod
    def label(k: int) -> str:
        return f"{k:02d}"

    def run(self) -> None:
        for k, orcid_id in enumerate(self.members, start=1):
            label = self.label(k)
            if self.ended_by is not None:
                self.skip(label, SKIP_AFTER_STOP)
                continue
            if self.cumulative + MAX_BODY_BYTES > MAX_CUMULATIVE_BYTES:
                self.skip(label, SKIP_PRECHECK)
                self.ended_by = SKIP_PRECHECK
                continue
            try:
                self.space()
            except KeyboardInterrupt:
                self.skip(label, SKIP_INTERRUPTED)
                self.ended_by, self.failure = SKIP_INTERRUPTED, "KeyboardInterrupt"
                continue
            except Exception as exc:
                self.skip(label, SKIP_INTERNAL)
                self.ended_by, self.failure = SKIP_INTERNAL, type(exc).__name__
                continue
            self.attempt(label, orcid_id)

    def skip(self, slot: str, reason: str) -> None:
        record = {"event": "skip", "batchId": BATCH_ID, "slot": slot, "reason": reason, "attempted": False}
        self.files.emit(record)
        self.results.append(dict(record, outcome=None))

    def attempt(self, slot: str, orcid_id: str) -> None:
        url = pilot.build_url(orcid_id)
        result: dict = {
            "event": "outcome", "batchId": BATCH_ID, "slot": slot, "startedAt": pilot._utc(self.now()), "attempted": None,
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
        result["finishedAt"] = pilot._utc(self.now())
        self.files.emit(result)
        self.results.append(result)
        if outcome != OK_RECORDED:
            self.stopped = 1
            self.ended_by = outcome

    def read_body(self, response: Any, headers: dict, result: dict, started: float) -> bytes:
        """The 4I read loop, with the cumulative allowance N x 1 MiB."""
        declared: Optional[int] = None
        length = headers.get("content-length")
        if length is not None:
            if not (isinstance(length, str) and re.fullmatch(r"[0-9]{1,12}", length.strip())):
                raise pilot._Stop("PROTOCOL_ERROR", "the Content-Length header is not one decimal number; body not read")
            declared = int(length.strip())
            if declared > MAX_BODY_BYTES:
                raise pilot._Stop("BODY_OVER_CAP", "the declared Content-Length exceeds the per-body cap; nothing was read")
        chunks: list[bytes] = []
        taken = 0
        setter = getattr(response, "set_read_timeout", None)
        while True:
            remaining = REQUEST_DEADLINE_SECONDS - (self.clock() - started)
            if remaining <= 0:
                raise pilot._Stop("TIMEOUT", "the per-request deadline was exceeded")
            size = next_read_size(taken, self.cumulative)
            if size <= 0:
                if declared is not None and declared == taken:
                    break
                raise pilot._Stop("BODY_OVER_CAP", "the body fills the allowance and its end is not established")
            try:
                if callable(setter):
                    setter(min(READ_TIMEOUT_SECONDS, remaining))
                data = response.read(size)
            except OSError as exc:
                partial = getattr(exc, "partial", b"")
                partial = bytes(partial) if isinstance(partial, (bytes, bytearray)) else b""
                self.count(result, min(len(partial), size))
                if isinstance(exc, TimeoutError):
                    raise pilot._Stop("TIMEOUT", "a read timed out")
                if getattr(exc, "kind", None) == "incomplete":
                    raise pilot._Stop("TRUNCATED_BODY", "the body ended before its declared length")
                raise pilot._Stop("PROTOCOL_ERROR", f"read failed: {type(exc).__name__}")
            if not isinstance(data, (bytes, bytearray)):
                raise pilot._Stop("PROTOCOL_ERROR", "the transport returned a non-bytes body chunk")
            if len(data) > size:
                self.count(result, size)
                raise pilot._Stop("PROTOCOL_ERROR", "the transport returned more bytes than requested")
            if not data:
                if declared is not None and taken < declared:
                    raise pilot._Stop("TRUNCATED_BODY", "the body ended before its declared Content-Length")
                break
            taken += len(data)
            self.count(result, len(data))
            chunks.append(bytes(data))
            if declared is not None and taken > declared:
                raise pilot._Stop("PROTOCOL_ERROR", "the body is longer than its declared Content-Length")
        return b"".join(chunks)

    def accounting(self) -> dict:
        ok = sum(1 for item in self.results if item.get("outcome") == OK_RECORDED)
        skipped = sum(1 for item in self.results if item.get("event") == "skip")
        attempted = sum(1 for item in self.results if item.get("event") == "outcome")
        return {"n": COHORT_SIZE, "ok_recorded": ok, "tracked_cap_excluded": 0, "stopped": self.stopped, "skipped": skipped,
                "attempted": attempted}


def accounting_problems(accounting: dict) -> list[str]:
    problems = []
    if accounting["ok_recorded"] + accounting["tracked_cap_excluded"] + accounting["stopped"] + accounting["skipped"] != accounting["n"]:
        problems.append("OK_RECORDED + TRACKED_CAP_EXCLUDED + STOPPED + SKIPPED does not equal N")
    if accounting["attempted"] != accounting["ok_recorded"] + accounting["stopped"]:
        problems.append("attempted does not equal OK_RECORDED + STOPPED")
    if accounting["stopped"] not in (0, 1):
        problems.append("STOPPED is not 0 or 1")
    return problems


def build_real_transport() -> Any:
    """The only place the real transport is built. Reached only after every gate and the attempt marker."""
    return pilot.build_real_transport()


def execute(repo_root: Path, gates: dict, transport_factory: Optional[Callable[[], Any]], clock: Callable[[], float],
            sleeper: Callable[[float], None], now: Callable[[], datetime], out: Any = None) -> int:
    out = out or sys.stdout
    members = gates["selection"].members
    for part in ("datasets/cache", CACHE_ROOT.rstrip("/")):
        target = repo_root / part
        if not os.path.lexists(target):
            os.mkdir(target)
    files = BatchFiles(repo_root)
    started_at = pilot._utc(now())
    marker = {
        "recordType": "orcid-works-anchor-attempt-marker-v1", "batchId": BATCH_ID, "createdAt": started_at,
        "scriptSha256": gates["hashes"]["script"], "transportSha256": gates["hashes"]["transport"],
        "orderSha256": gates["order_sha256"], "cohortSha256": COHORT_SHA256,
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
            for k in range(1, COHORT_SIZE + 1):
                reason = SKIP_INTERNAL if capture.ended_by is None else SKIP_AFTER_STOP
                try:
                    capture.skip(Capture.label(k), reason)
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
        "recordType": "orcid-works-anchor-batch-record-v1",
        "batchId": BATCH_ID, "batchKind": BATCH_KIND, "orderId": ORDER_ID, "nonce": secrets.token_hex(16),
        "startedAt": started_at, "finishedAt": pilot._utc(now()),
        "order": {"path": ORDER_PATH, "sha256": gates["order_sha256"]},
        "scriptHashes": dict(gates["hashes"]),
        "attemptMarker": {"file": MARKER_NAME, "sha256": marker_sha},
        "cohort": {"size": COHORT_SIZE, "sha256": COHORT_SHA256, "order": "full SHA-256 of the normalized iD"},
        "runState": capture.run_state(), "endedBy": capture.ended_by or "NONE", "failure": capture.failure,
        "authenticationRefusal": auth, "accounting": accounting, "accountingProblems": accounting_problems(accounting),
        "cumulativeBodyBytes": capture.cumulative,
        "records": [
            {key: item.get(key) for key in ("slot", "event", "outcome", "reason", "attempted", "httpStatus", "authenticationRefusal",
                                            "contentType", "bodyFile", "rawBodySha256", "rawBodyByteLength", "bodyBytesCounted",
                                            "startedAt", "finishedAt", "detail", "offendingKeys", "unexpectedTopLevelKeyCount",
                                            "emptyWorksList")}
            for item in capture.results
        ],
        "bodyPins": [{"record": int(item["slot"]), "file": item["bodyFile"], "sha256": item["rawBodySha256"], "bytes": item["rawBodyByteLength"]}
                     for item in capture.results if item.get("bodyFile")],
        "requestsJsonl": {"file": REQUESTS_NAME, "sha256": pilot._sha256(jsonl), "lines": files.lines},
        "requestHeadersSent": dict(REQUEST_HEADERS),
        "credentialsSent": False, "cookiesSent": False, "contactAddressSent": False,
        "retention": dict(EXPECTED_RETENTION),
        "statements": list(STATEMENTS),
    }
    data = files.write_batch_record(record)
    print(f"ORCID works anchor batch {BATCH_ID}: run {record['runState']} (ended by {record['endedBy']}).", file=out)
    for item in capture.results:
        print(f"  record {item['slot']}: {item.get('outcome') or 'SKIPPED ' + str(item.get('reason'))}", file=out)
    print("accounting: " + ", ".join(f"{key} {value}" for key, value in accounting.items()), file=out)
    print(f"batch-record.json sha256 {pilot._sha256(data)} (outside Git, private until {RETENTION_CUTOFF})", file=out)
    print(f"The execution is CONSUMED ({BATCH_DIR_REL}{MARKER_NAME} exists and is never removed).", file=out)
    if record["accountingProblems"] or capture.failure is not None:
        return EXIT_FAILED
    if auth:
        print("AUTHENTICATION REFUSAL (HTTP 401 or 403): the stop rule applied. Report to the human; no agent obtains credentials.", file=out)
        return EXIT_AUTH_REFUSAL
    if capture.stopped:
        return EXIT_STOPPED
    if accounting["skipped"]:
        return EXIT_SKIPPED
    return EXIT_OK


def render_plan(gates: dict) -> list[str]:
    lines = [
        "ORCID WORKS ANCHOR BATCH PLAN (offline). No socket is opened, no name is resolved, and datasets/cache/ is not read.",
        f"Batch {BATCH_ID} (kind {BATCH_KIND}); order record {ORDER_PATH}.",
        f"Request: GET {URL_TEMPLATE} with Accept {REQUEST_HEADERS['Accept']}; anonymous; official support UNCONFIRMED.",
        f"Bounds: {COHORT_SIZE} GETs at most (1 per record), 0 retries, no redirect, >= {MIN_SECONDS_BETWEEN_STARTS} s between starts, "
        f"timeouts {CONNECT_TIMEOUT_SECONDS} s connect, {READ_TIMEOUT_SECONDS} s read, {REQUEST_DEADLINE_SECONDS} s per request; "
        f"{MAX_BODY_BYTES} B per body, {MAX_CUMULATIVE_BYTES} B cumulative.",
        f"Retention: raw bodies, requests.jsonl and the batch record private in the ignored cache until {RETENTION_CUTOFF}.",
    ]
    selection = gates["selection"]
    if selection is None:
        lines.append("Cohort: could not be recomputed, or does not equal the frozen digest.")
    else:
        lines.append(f"Cohort: {len(selection.members)} iDs; SHA-256 {selection.cohort_sha256} (frozen {COHORT_SHA256}).")
    if gates["order_sha256"]:
        lines.append(f"Order sha256 {gates['order_sha256']}")
    verdict = gates.get("validator") or {}
    if verdict.get("structural") is None:
        lines.append("Validator (in process, the CLI's rules): no verdict (see the reasons below).")
    else:
        batch = (f"batch {BATCH_ID} {verdict['verdict']} ({verdict['blockers']} blockers; batch_state={verdict['batch_state']})"
                 if verdict.get("verdict") is not None else f"batch {BATCH_ID} has no single verdict")
        lines.append(f"Validator (in process, the CLI's rules): STRUCTURAL VALIDITY {verdict['structural']}; {batch}; global exit code "
                     f"{verdict['exit_code']}, which also counts source readiness and is not a capture gate.")
    if gates["reasons"]:
        lines.append("--execute would be REFUSED before anything is created, because:")
        lines += [f"  - {reason}" for reason in gates["reasons"]]
    else:
        lines.append("Offline gates are clear. --execute also checks that the batch directory does not exist. Live execution is the human's.")
    return lines


def main(argv: Optional[list[str]] = None, *, repo_root: Path = vm.REPO_ROOT, transport_factory: Optional[Callable[[], Any]] = None,
         clock: Callable[[], float] = time.monotonic, sleeper: Callable[[float], None] = time.sleep,
         now: Callable[[], datetime] = pilot._now, script_path: Optional[Path] = None) -> int:
    parser = argparse.ArgumentParser(description="ONE bounded ORCID works-summary batch (Phase 4K, N = 12). Default is --plan. Human-run only.",
                                     allow_abbrev=False)
    group = parser.add_mutually_exclusive_group()
    group.add_argument("--plan", action="store_true", help="offline plan: no socket, no cache access (the default)")
    group.add_argument("--execute", action="store_true", help="THE single execution; needs --confirm-batch")
    parser.add_argument("--confirm-batch", metavar="BATCH_ID", help=f"must be {BATCH_ID} for --execute")
    try:
        args = parser.parse_args(argv)
    except SystemExit as exc:
        return EXIT_USAGE if exc.code else EXIT_OK
    if args.execute and args.confirm_batch != BATCH_ID:
        print(f"ERROR: --execute needs --confirm-batch {BATCH_ID}", file=sys.stderr)
        return EXIT_USAGE
    if not args.execute and args.confirm_batch is not None:
        print("ERROR: --confirm-batch is used only with --execute", file=sys.stderr)
        return EXIT_USAGE
    gates = evaluate_gates(repo_root, script_path or Path(__file__).resolve())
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
