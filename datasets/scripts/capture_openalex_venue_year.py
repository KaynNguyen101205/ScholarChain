#!/usr/bin/env python3
"""Bounded OpenAlex venue-year capture (batch kind openalex-venue-year, policy openalex-venue-year-v1, U4 option A2).

WHAT THIS IS. Prepared under human order docs/agent-runs/phase-05/phase-5a/90-human-order-commit-obligation4-u4.txt (U4,
preparation phase only) and work order 94. Preparing it authorizes NOTHING: this script makes a request only when a human
has ISSUED the order, the manifest entry is ISSUED, and the validator reports no executability blocker for the stage.

Two stages, each run at most once (an exclusive attempt marker per stage in the batch directory; a stage that was ever
started is CONSUMED, whatever its outcome, and is never retried, resumed or continued):

  Stage R (--stage-r --execute): source resolution and counts only, at most 6 GETs, 4 planned. R1 and R2 search
    /sources for the two name patterns (per_page 50; each search's meta.count is recorded, and a search whose meta.count
    exceeds 50 is flagged incomplete, which the human must acknowledge in the pin confirmation); the name rule of the policy
    marks candidates, the prior candidates are merged in, and the stage stops if more than 20 sources result; R3 and R4
    group the candidate sources' works by (source, publication_year) over the 30 strata, in the core corpus and, for
    information only, the all corpus. No work record is requested or kept. It writes stage-r-report.json with the
    candidates, the counts, the credits used and the Stage F plan for the candidates, then STOPS for the human's written
    confirmation. Stage R is refused once the manifest records the pin as CONFIRMED (the confirmation names the completed
    Stage R report, so Stage R is consumed in tracked state as well as by its ignored marker). Either stage is also refused
    when its directory already holds any file (the marker, stage-r-report.json or stage-f-summary.json, the request log or
    a body file), so deleting some of a started stage's files does not make it runnable again. LIMIT: if every file in the
    Stage R directory is deleted before the pin is CONFIRMED, no local check can tell that Stage R ran; the order forbids
    deleting them.
  Stage F (--stage-f --execute --confirmation FILE): only with the human's confirmation file naming the pinned source IDs,
    the Stage R report hash and the Stage F plan hash, and only when the manifest entry records the pin as CONFIRMED. Per
    stratum (pinned sources OR-ed, publication_year = stratum year, corpus core) it pages per_page=100 over every work when
    the Stage R count is at most 300, and over sample=300 with the policy seed otherwise, exactly the confirmed number of
    pages (there is no one-page sample mode). A list record with exactly 100 authorships is refetched once as a single
    entity (at most 10).

Fixed for every request: host api.openalex.org, paths /sources and /works only, GET, keyless (no api_key), no contact
address, no mailto, no cookie, no credential, no redirect followed, sequential, at least 1.0 s between request starts, no
retry. Stops (each coded name is what the log and the stage summary record): any 3xx (REDIRECT_STOP); any 4xx (401, 403,
429 included) or 5xx (HTTP_STATUS_STOP); an HTTP 200 whose Content-Type is not application/json (WRONG_MEDIA_TYPE); a DNS,
TCP connect or TLS handshake failure, before any request byte is sent (CONNECT_FAILED); a URL outside the transport shapes,
refused before any connection (TRANSPORT_REFUSED); once the request started to be sent, a socket error other than a timeout
(a reset or a broken pipe) or an HTTP protocol error while sending it, awaiting or reading the status line and headers, or
reading the body (PROTOCOL_ERROR); a timeout of connect, send, headers or a read, or the request deadline over connect,
headers and body (TIMEOUT); a body over 4 MiB (BODY_OVER_CAP); the cumulative cap and its precheck
(CUMULATIVE_CAP, CUMULATIVE_CAP_PRECHECK); the GET cap (GET_CAP); malformed JSON (MALFORMED_JSON), a non-object top level
(NON_OBJECT_TOP_LEVEL), a wrong envelope, a wrongly typed field, or a two-level group_by whose source count differs from the
sum of its year counts (INVALID_ENVELOPE); a forbidden field or a field outside select (FORBIDDEN_FIELD); a record outside its
stratum (RECORD_OUTSIDE_STRATUM); an inconsistent page set (PAGE_SET_INCONSISTENT); plan drift (PLAN_DRIFT: a stratum needing
more pages, an "all" stratum whose meta.count exceeds 300, or a "sample" stratum whose meta.count fell below 300); more than
20 sources after the merge (TOO_MANY_SOURCES); the single-GET cap (SINGLE_GET_CAP); the record cap (RECORD_CAP); a refetch
with another work ID (ID_MISMATCH); and the credit stops: CREDIT_HEADER_MISSING and CREDIT_HEADER_UNPARSABLE (no parsable
X-RateLimit-Credits-Used header or meta.cost_usd, or no parsable X-RateLimit-Remaining header, on an HTTP 200),
CREDITS_OVER_PLAN (a request cost more credits than planned for it), CREDIT_CAP (credits spent by both stages plus the credits
still planned exceed max_credits_total, 112) and CREDIT_HEADROOM (the remaining-credit header below the credits still
planned). Any other exception after the marker is INTERNAL_ERROR: inside a request it is logged as that request's outcome,
elsewhere it is recorded in the stage summary. PLAN_REFUSED is recorded when a plan check refuses after the marker (a Stage
F plan above the list-GET or record bound, or an invalid seed); it is unreachable under the bound policy (30 strata of at
most 3 pages are 90 list GETs and at most 9,000 records, and the validator binds the seed).

Whether the stopping request was sent: TRANSPORT_REFUSED, CONNECT_FAILED, a TIMEOUT during connect, GET_CAP,
CUMULATIVE_CAP_PRECHECK and a CREDIT_CAP before a request send no byte of it; PROTOCOL_ERROR, a TIMEOUT after connect and an INTERNAL_ERROR inside a request may follow
a request that reached OpenAlex and was billed; every other stop logged for a request follows a received answer;
TOO_MANY_SOURCES, PAGE_SET_INCONSISTENT, RECORD_CAP, SINGLE_GET_CAP and PLAN_REFUSED are checked between requests and send
nothing. Credits are counted only from an answer that stated them before the stop, so a billed request that stopped with
PROTOCOL_ERROR or TIMEOUT, or with INTERNAL_ERROR before its credits were read, is not counted.

Diagnostics (work order 225, human order 223 section 2; added fields, no existing field or counter changes meaning). A
PROTOCOL_ERROR or TIMEOUT request line also holds failure_class (a class name only, never a message: the exception the
transport wrapped, or the exception itself; null when the capture's own deadline check stopped the body read) and
failure_phase (connect, tls, send, headers or body; null when unknown). Every request line whose response headers arrived
holds framing_headers (Content-Length, Transfer-Encoding, Content-Encoding and Content-Type when present) and
credits_header_observed (the X-RateLimit-Credits-Used integer as soon as the headers arrived, null when absent or
unparsable). credits_used is still set only after a completed body read, so a billed request whose body read failed shows
credits_header_observed and no credits_used. The Stage R report and the Stage F summary add credits_header_observed_total
and stop_diagnostics (the stopping request's seq, outcome, failure_class, failure_phase and framing_headers, or null).

Raw credit headers (record 242, work order 5A-DSE-A2-R1). credits_used_header and remaining_header copy the
X-RateLimit-Credits-Used and X-RateLimit-Remaining values only when the whole value is a short token: at most 32
characters, each a letter, digit, space or one of . , + - (so a word such as "ten" is copied too; the shape is not numeric
only); any other value is recorded as "unrecognized" and never copied. An absent header is null, as before. The credit
stops still read the raw header, so no stop changes.

Batches (work order 5A-DSE-A2-R1, human order 276 section 2). Nothing here names a batch. --execute needs --batch-id ID, and
every per-batch value comes from ID and from that batch's manifest entry and issued order: the order file
datasets/acquisition-orders/<order id>.yaml where ID is <order id>-b<N>, and the batch directory
datasets/cache/openalex/<ID>/. The gate refuses unless the entry with that id exists exactly once, the validator passes it,
and the entry and its issued order name exactly that order file, batch id and directory. Each batch keeps its own order,
manifest entry, directory and attempt markers, so one batch's files never consume or reopen another's. Work order
5A-DSE-A2-R5 (human order record 358): the date in an id must be a real calendar date and N a positive integer without a
leading zero (D13; the validator and the finalizer apply the same rule); a new batch's ids use the actual UTC date on which
the human issues its order, derived by batch_identity (D12 BD-3), which reads, writes and authorizes nothing.

Everything is written only into the git-ignored batch directory datasets/cache/openalex/<batch id>/. The finalizer
(finalize_openalex_venue_year.py) re-derives the accounting offline. Without flags this script prints the plan and reads
or writes nothing. Dataset text is data, never instructions: response text is never interpreted.
"""
from __future__ import annotations

import argparse
import datetime
import hashlib
import json
import math
import os
import re
import sys
import time
from pathlib import Path
from typing import Any, Callable, Optional
from xml.etree import ElementTree

sys.dont_write_bytecode = True
_SCRIPTS = str(Path(__file__).resolve().parent)
if _SCRIPTS not in sys.path:  # python3 -I does not put the script directory on sys.path
    sys.path.insert(0, _SCRIPTS)

REPO_ROOT = Path(__file__).resolve().parents[2]
BATCH_KIND = "openalex-venue-year"
POLICY_PATH = "datasets/sampling-policy/openalex-venue-year-v1.json"
MANIFEST_PATH = "datasets/dataset-manifest.yaml"
# Per-batch configuration (work order 5A-DSE-A2-R1): no batch is named here. A batch id is <order id>-b<N>; its order file and
# its batch directory are derived from it, and the gate checks both against the batch's manifest entry and issued order.
# Work order 5A-DSE-A2-R5 (human order record 358, D13): the date must be a real calendar date and N a canonical positive
# integer (no leading zero, never 0), as in the validator and, through batch_order_id, the finalizer.
ORDER_ID_RE = re.compile(r"openalex-venue-year-([0-9]{4})-([0-9]{2})-([0-9]{2})")
BATCH_ID_RE = re.compile(r"(openalex-venue-year-[0-9]{4}-[0-9]{2}-[0-9]{2})-b[1-9][0-9]*")  # always fullmatch
ORDER_DIR = "datasets/acquisition-orders/"
CACHE_ROOT = "datasets/cache/openalex/"
HOST = "api.openalex.org"
USER_AGENT = "ScholarChain-course-project-venue-year-capture/1 (non-commercial university course project)"
HEADERS = {"Accept": "application/json", "Accept-Encoding": "identity", "User-Agent": USER_AGENT}
CONFIRMATION_SCHEMA = "openalex-venue-year-pin-confirmation-v1"
STAGE_R_REPORT = "stage-r-report.json"
STAGE_F_SUMMARY = "stage-f-summary.json"
MARKER = "attempt-started.json"
REQUESTS = "requests.jsonl"
READ_CHUNK = 65536
EXIT_OK, EXIT_STOPPED, EXIT_USAGE, EXIT_REFUSED = 0, 1, 2, 4
WORK_ID_RE = re.compile(r"^https://openalex\.org/(W[0-9]{1,12})$")
SOURCE_ID_RE = re.compile(r"^https://openalex\.org/(S[0-9]{1,12})$")
SHORT_SOURCE_RE = re.compile(r"^S[0-9]{1,12}$")
SHA256_RE = re.compile(r"^[0-9a-f]{64}$")
CREDIT_HEADER = "x-ratelimit-credits-used"
REMAINING_HEADER = "x-ratelimit-remaining"
_UINT_RE = re.compile(r"^[0-9]{1,9}$")
# Diagnostics (work order 225, human order 223 section 2): fixed phase tokens, the body-framing header allowlist, and the
# shapes a recorded class name or header value must have. Nothing else from an exception or a response is recorded here.
# Every shape below is applied with fullmatch (record 241 finding 4: "$" would also accept a trailing newline).
FAILURE_PHASES = ("connect", "tls", "send", "headers", "body")
FRAMING_HEADERS = ("content-length", "transfer-encoding", "content-encoding", "content-type")
_CLASS_NAME_RE = re.compile(r"[A-Za-z_][A-Za-z0-9_]{0,63}")
_FRAMING_VALUE_RE = re.compile(r"[A-Za-z0-9 !#$%&'*+.^_`|~/;=,\"-]{0,128}")
# Record 242: the shape a raw credit header must have to be copied into the log, as sent: a short token of at most 32
# characters, each a letter, digit, space or one of . , + - (not numeric only; record 327 finding 5).
_CREDIT_VALUE_RE = re.compile(r"[0-9A-Za-z .,+-]{0,32}")
UNRECOGNIZED = "unrecognized"


class Refusal(Exception):
    """A gate refused before any network use."""


class Stop(Exception):
    """A request outcome that stops the stage. `.outcome` is the coded reason."""

    def __init__(self, outcome: str, detail: str = ""):
        super().__init__(f"{outcome}: {detail}" if detail else outcome)
        self.outcome = outcome
        self.detail = detail


# ------------------------------------------------------------------------------------------------------------------
# Pure helpers (no I/O): strata, name rule, plan, URL building, response checks
# ------------------------------------------------------------------------------------------------------------------


def sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def canonical(value: Any) -> bytes:
    return (json.dumps(value, sort_keys=True, ensure_ascii=False, separators=(",", ":")) + "\n").encode("utf-8")


def strata_from_export(xml_bytes: bytes, prefix: str) -> list[int]:
    """Distinct years of records whose key starts with the venue key prefix. Reads only key and year."""
    root = ElementTree.fromstring(xml_bytes)
    years = set()
    for element in root:
        key = element.get("key") or ""
        if key.startswith(prefix):
            text = element.findtext("year")
            if text is None or not text.isdigit():
                raise Refusal(f"record {key} has no integer year")
            years.add(int(text))
    return sorted(years)


def stratum_list_text(strata: list[int], venue: str = "conf/dac") -> bytes:
    return "".join(f"{venue}|{year}\n" for year in strata).encode("ascii")


def name_rule_match(source: dict, policy: dict) -> Optional[str]:
    """Return the matched pattern when a source passes the policy name rule, else None. Names are compared only here."""
    mapping = policy["venue_mapping"]
    names = [source.get("display_name")]
    alternates = source.get("alternate_titles")
    if isinstance(alternates, list):
        names += alternates
    names = [name.lower() for name in names if isinstance(name, str)]
    if any(bad in name for name in names for bad in mapping["excluded_patterns"]):
        return None
    for pattern in mapping["name_patterns"]:
        if any(pattern in name for name in names):
            return pattern
    return None


def stage_f_plan(policy: dict, counts: dict[str, dict[str, int]], pinned: list[str]) -> dict:
    """The Stage F plan from the Stage R core counts restricted to the pinned sources. Deterministic and hashable."""
    cap, per_page = policy["selection"]["per_stratum_cap"], policy["selection"]["per_page"]
    strata = []
    for year in policy["dblp_side"]["strata"]:
        count = sum(int(counts.get(source, {}).get(str(year), 0)) for source in pinned)
        mode = "sample" if count > cap else "all"
        pages = math.ceil(min(count, cap) / per_page)
        strata.append({"year": year, "count": count, "mode": mode, "pages": pages})
    plan = {"pinned_source_ids": sorted(pinned), "strata": strata,
            "list_get_attempts": sum(item["pages"] for item in strata),
            "expected_records": sum(min(item["count"], cap) for item in strata)}
    plan["planned_credits"] = sum(item["pages"] * stage_f_credits(policy, item["mode"] == "sample") for item in strata)
    bounds = policy["bounds"]
    if plan["list_get_attempts"] > bounds["stage_f_max_list_get_attempts"]:
        raise Refusal("the Stage F plan needs more list GETs than the order allows")
    if plan["expected_records"] > bounds["max_records"]:
        raise Refusal("the Stage F plan needs more records than the order allows")
    return plan


def stage_f_credits(policy: dict, sample: bool) -> int:
    return int(policy["requests"]["stage_f_credits"]["sample" if sample else "list"])


def stage_r_planned_credits(policy: dict) -> int:
    return sum(int(item["credits"]) for item in policy["requests"]["stage_r"])


def stage_f_ceiling_credits(policy: dict) -> int:
    """The most credits any Stage F plan can need: every list GET at the dearer of list and sample, plus every single GET."""
    credits = policy["requests"]["stage_f_credits"]
    bounds = policy["bounds"]
    return (bounds["stage_f_max_list_get_attempts"] * max(int(credits["list"]), int(credits["sample"]))
            + bounds["stage_f_max_single_get_attempts"] * int(credits["single"]))


def stage_r_urls(policy: dict, candidates: list[str]) -> list[tuple[str, str]]:
    years = "|".join(str(year) for year in policy["dblp_side"]["strata"])
    sources = "|".join(sorted(candidates))
    urls = []
    for item in policy["requests"]["stage_r"]:
        urls.append((item["name"], item["template"].replace("{sources}", sources).replace("{years}", years)))
    return urls


def stage_f_template(policy: dict, sample: bool) -> str:
    return policy["requests"]["stage_f_sample" if sample else "stage_f_list"]


def stage_f_url(policy: dict, pinned: list[str], year: int, page: int, sample: bool) -> str:
    seed = policy["selection"]["seed"]
    if type(seed) is not int or seed < 0:
        raise Refusal("selection.seed must be a non-negative integer")
    return (stage_f_template(policy, sample).replace("{pinned}", "|".join(sorted(pinned))).replace("{year}", str(year))
            .replace("{select}", ",".join(policy["selection"]["select"])).replace("{page}", str(page))
            .replace("{seed}", str(seed)))


def single_url(policy: dict, work_id: str) -> str:
    return policy["requests"]["stage_f_single"].replace("{work_id}", work_id).replace("{select}", ",".join(policy["selection"]["select"]))


def parse_json_object(body: bytes) -> dict:
    try:
        value = json.loads(body.decode("utf-8"))
    except (UnicodeDecodeError, ValueError) as exc:
        raise Stop("MALFORMED_JSON", type(exc).__name__) from exc
    if not isinstance(value, dict):
        raise Stop("NON_OBJECT_TOP_LEVEL")
    return value


def check_work_record(record: Any, policy: dict, year: Optional[int], pinned: Optional[set[str]]) -> str:
    """A Stage F work record: only select fields, no forbidden field, inside its stratum. Returns the short work ID."""
    if not isinstance(record, dict):
        raise Stop("INVALID_ENVELOPE", "a result is not an object")
    allowed = set(policy["selection"]["select"])
    for key in record:
        if key in policy["selection"]["forbidden_fields"] or key not in allowed:
            raise Stop("FORBIDDEN_FIELD", str(key))
    match = WORK_ID_RE.match(str(record.get("id")))
    if not match:
        raise Stop("INVALID_ENVELOPE", "a result has no OpenAlex work id")
    authorships = record.get("authorships")
    if authorships is not None and not isinstance(authorships, list):
        raise Stop("INVALID_ENVELOPE", "authorships is not a list")
    location = record.get("primary_location")
    if location is not None and not isinstance(location, dict):
        raise Stop("INVALID_ENVELOPE", "primary_location is not an object")
    source = (location or {}).get("source")
    if source is not None and not isinstance(source, dict):
        raise Stop("INVALID_ENVELOPE", "primary_location.source is not an object")
    year_value = record.get("publication_year")
    if year_value is not None and type(year_value) is not int:
        raise Stop("INVALID_ENVELOPE", "publication_year is not an integer")
    if year is not None and year_value != year:
        raise Stop("RECORD_OUTSIDE_STRATUM", "publication_year")
    if pinned is not None:
        short = SOURCE_ID_RE.match(str((source or {}).get("id")))
        if not short or short.group(1) not in pinned:
            raise Stop("RECORD_OUTSIDE_STRATUM", "primary_location.source.id")
    return match.group(1)


def authorship_count(record: dict) -> int:
    """The number of authorships of a record that check_work_record accepted (missing counts as none)."""
    return len(record.get("authorships") or [])


def check_list_envelope(document: dict, grouped: bool) -> None:
    meta = document.get("meta")
    if not isinstance(meta, dict) or type(meta.get("count")) is not int or meta["count"] < 0:
        raise Stop("INVALID_ENVELOPE", "meta.count")
    key = "group_by" if grouped else "results"
    if not isinstance(document.get(key), list):
        raise Stop("INVALID_ENVELOPE", key)


def grouped_counts(document: dict) -> dict[str, dict[str, int]]:
    """Two-level group_by (source, then year) to {S-id: {year: count}}. Each source group's count must equal the sum of its
    year counts: a partial inner level (each level returns at most per_page groups) would otherwise hide a stratum, which
    would get 0 pages, never be requested, and so never reach PLAN_DRIFT."""
    counts: dict[str, dict[str, int]] = {}
    for group in document.get("group_by", []):
        source = SOURCE_ID_RE.match(str(group.get("key"))) if isinstance(group, dict) else None
        if not source:
            raise Stop("INVALID_ENVELOPE", "group key is not a source id")
        inner = group.get("groups")
        if not isinstance(inner, list):
            raise Stop("INVALID_ENVELOPE", "group has no inner groups")
        if type(group.get("count")) is not int:
            raise Stop("INVALID_ENVELOPE", "group count")
        years: dict[str, int] = {}
        for item in inner:
            if not (isinstance(item, dict) and str(item.get("key")).isdigit() and type(item.get("count")) is int):
                raise Stop("INVALID_ENVELOPE", "inner group")
            years[str(item["key"])] = item["count"]
        if sum(years.values()) != group["count"]:
            raise Stop("INVALID_ENVELOPE", "a source group's count differs from the sum of its year counts")
        counts[source.group(1)] = years
    return counts


def utc_now() -> str:
    return datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


# ------------------------------------------------------------------------------------------------------------------
# The capture: one stage, one transport, sequential, bounded
# ------------------------------------------------------------------------------------------------------------------


def parse_credits(headers: dict, body: bytes, usd_per_credit: float) -> tuple[Optional[int], Optional[str], Optional[str]]:
    """(credits, source, problem) for one response. The X-RateLimit-Credits-Used header decides when present; without it,
    meta.cost_usd of the JSON body, converted at usd_per_credit, must be a whole number of credits. problem is the coded stop
    (CREDIT_HEADER_UNPARSABLE or CREDIT_HEADER_MISSING) when neither gives the credits."""
    header = headers.get(CREDIT_HEADER)
    if header is not None:
        if not _UINT_RE.match(header.strip()):
            return None, None, "CREDIT_HEADER_UNPARSABLE"
        return int(header.strip()), "header", None
    try:
        document = json.loads(body.decode("utf-8"))
    except (UnicodeDecodeError, ValueError):
        document = None
    meta = document.get("meta") if isinstance(document, dict) else None
    if not isinstance(meta, dict) or "cost_usd" not in meta:
        return None, None, "CREDIT_HEADER_MISSING"
    cost = meta["cost_usd"]
    if type(cost) not in (int, float) or not math.isfinite(cost) or cost < 0:
        return None, None, "CREDIT_HEADER_UNPARSABLE"
    units = cost / usd_per_credit
    if abs(units - round(units)) > 1e-6:
        return None, None, "CREDIT_HEADER_UNPARSABLE"
    return int(round(units)), "meta.cost_usd", None


def observed_header_credits(headers: dict) -> Optional[int]:
    """The X-RateLimit-Credits-Used value as soon as the headers arrived, whether or not the body is then read in full: an
    unsigned integer, else None (absent or not parsable). It is a record of what the server stated, not credit accounting."""
    header = headers.get(CREDIT_HEADER)
    return int(header.strip()) if header is not None and _UINT_RE.match(header.strip()) else None


def framing_headers(headers: dict) -> dict:
    """The allowlisted body-framing headers that are present. A value outside the plain header-token shape is recorded as
    "unrecognized" (it is never copied)."""
    return {name: (headers[name] if _FRAMING_VALUE_RE.fullmatch(headers[name]) else UNRECOGNIZED)
            for name in FRAMING_HEADERS if name in headers}


def logged_credit_header(headers: dict, name: str) -> Optional[str]:
    """Record 242: the raw value of a credit header for the request log. None when absent; the value as sent when the whole
    value is a short token (_CREDIT_VALUE_RE: at most 32 characters, each a letter, digit, space or one of . , + -; not
    numeric only, so a word is copied too); otherwise "unrecognized", never copied. Only the log is sanitized: the credit
    stops read the header itself."""
    value = headers.get(name)
    if value is None:
        return None
    return value if _CREDIT_VALUE_RE.fullmatch(value) else UNRECOGNIZED


def order_id_ok(order_id: Any) -> bool:
    """Work order 5A-DSE-A2-R5 (D13): the whole string is openalex-venue-year-YYYY-MM-DD and the date is a real calendar date."""
    match = ORDER_ID_RE.fullmatch(order_id) if isinstance(order_id, str) else None
    if not match:
        return False
    try:
        datetime.date(int(match.group(1)), int(match.group(2)), int(match.group(3)))
    except ValueError:
        return False
    return True


def batch_order_id(batch_id: str) -> str:
    """The order id of a batch id <order id>-b<N> (a real calendar date; N positive, no leading zero); Refusal otherwise."""
    match = BATCH_ID_RE.fullmatch(batch_id) if isinstance(batch_id, str) else None
    if not match or not order_id_ok(match.group(1)):
        raise Refusal("the batch id must be openalex-venue-year-YYYY-MM-DD-bN, with a real calendar date and N a positive "
                      "integer without a leading zero")
    return match.group(1)


def order_path_for(order_id: str) -> str:
    """The one order file an order id may name."""
    if not order_id_ok(order_id):
        raise Refusal("the order id must be openalex-venue-year-YYYY-MM-DD, with a real calendar date")
    return f"{ORDER_DIR}{order_id}.yaml"


def batch_identity(issuance_utc_date: str, batch_number: int) -> dict:
    """Work order 5A-DSE-A2-R5 (D12 BD-3): the identity of a new batch whose order the human issues on the UTC date
    issuance_utc_date (YYYY-MM-DD, the actual UTC date of issuance), as the batch number batch_number: its order id, batch
    id, order file and batch directory. Pure: it reads, writes and authorizes nothing. Refusal for a date that is not a real
    calendar date or a number that is not a positive integer."""
    if not (type(batch_number) is int and batch_number >= 1):
        raise Refusal("the batch number must be a positive integer")
    order_id = f"openalex-venue-year-{issuance_utc_date}" if isinstance(issuance_utc_date, str) else ""
    order_path = order_path_for(order_id)
    batch_id = f"{order_id}-b{batch_number}"
    return {"order_id": order_id, "batch_id": batch_id, "order_path": order_path, "cache_dir": cache_dir_for(batch_id)}


def cache_dir_for(batch_id: str) -> str:
    """The one batch directory a batch id may use."""
    batch_order_id(batch_id)
    return f"{CACHE_ROOT}{batch_id}/"


def failure_class(exc: Optional[BaseException]) -> Optional[str]:
    """The sanitized class name of a request failure: the class a transport wrapper names as `original_class`, else the
    exception's own class. Only a class name is recorded, never an exception message. None when no exception was raised
    (the capture's own deadline check)."""
    if exc is None:
        return None
    original = getattr(exc, "original_class", None)
    name = original if isinstance(original, str) else type(exc).__name__
    return name if _CLASS_NAME_RE.fullmatch(name) else UNRECOGNIZED


def failure_phase(exc: Optional[BaseException], default: Optional[str] = None) -> Optional[str]:
    """The fixed phase token the transport attached (connect, tls, send, headers), else `default`; None when unknown."""
    phase = getattr(exc, "failure_phase", None) if exc is not None else None
    phase = phase if phase in FAILURE_PHASES else default
    return phase if phase in FAILURE_PHASES else None


class Capture:
    def __init__(self, policy: dict, batch_dir: Path, stage: str, transport: Any, *, clock: Callable[[], float] = time.monotonic,
                 sleep: Callable[[float], None] = time.sleep, now: Callable[[], str] = utc_now,
                 script_sha256: str = "", transport_sha256: str = "", credits_before: int = 0, batch_id: Optional[str] = None):
        """batch_id (work order 5A-DSE-A2-R1): main() passes the gated batch id, which must be a batch id and the name of
        batch_dir, so the marker, the report and the summary name the batch whose directory they are written into. Without
        it the directory name is recorded (library use only; main() always passes it). No batch is a default."""
        if batch_id is not None:
            batch_order_id(batch_id)
            if Path(batch_dir).name != batch_id:
                raise Refusal("the batch directory is not the directory of this batch id")
        self.batch_id = batch_id if batch_id is not None else Path(batch_dir).name
        self.policy = policy
        self.bounds = policy["bounds"]
        self.dir = batch_dir / ("stage-r" if stage == "R" else "stage-f")
        self.stage = stage
        self.transport = transport
        self.clock, self.sleep, self.now = clock, sleep, now
        self.seq = 0
        self.cumulative = 0
        self.last_start: Optional[float] = None
        self.last_outcome: Optional[str] = None
        self.amended_seq: Optional[int] = None
        self.cap_cumulative = self.bounds["stage_r_max_cumulative_body_bytes" if stage == "R" else "stage_f_max_cumulative_body_bytes"]
        self.max_attempts = self.bounds["stage_r_max_get_attempts"] if stage == "R" else (
            self.bounds["stage_f_max_list_get_attempts"] + self.bounds["stage_f_max_single_get_attempts"])
        self.identity = {"script_sha256": script_sha256, "transport_sha256": transport_sha256}
        # Credits: both stages count against max_credits_total. Stage R also reserves the Stage F ceiling, so its projection
        # is the whole batch; Stage F starts from the credits Stage R actually used (from the confirmed Stage R report).
        if type(credits_before) is not int or credits_before < 0:
            raise Refusal("the credits used before this stage must be a non-negative integer")
        self.credits_before = credits_before
        self.credits_spent = 0
        # Diagnostics (work order 225): credits stated in response headers, summed for every request whose headers arrived,
        # even when its body was then not read in full; credits_spent keeps its meaning (accounted after a completed read).
        self.credits_header_observed = 0
        self.stop_diagnostics: Optional[dict] = None
        self.max_credits = self.bounds["max_credits_total"]
        self.usd_per_credit = policy["credit_accounting"]["usd_per_credit"]
        self.later_stage_credits = stage_f_ceiling_credits(policy) if stage == "R" else 0

    @property
    def credits_total(self) -> int:
        return self.credits_before + self.credits_spent

    def begin(self) -> None:
        """The exclusive attempt marker. Once it exists the stage is consumed, whatever happens next. A stage whose directory
        already holds any file (its marker, report or summary, request log or a body file) is refused too, so deleting some
        of a started stage's files does not reopen it."""
        self.dir.mkdir(parents=True, exist_ok=True)
        leftovers = sorted(path.name for path in self.dir.iterdir())
        if leftovers:
            raise Refusal(f"stage {self.stage} already ran (its directory holds {', '.join(leftovers)}): it is consumed and never "
                          "retried or resumed")
        try:
            descriptor = os.open(self.dir / MARKER, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        except FileExistsError as exc:
            raise Refusal(f"stage {self.stage} was already started: it is consumed and never retried or resumed") from exc
        with os.fdopen(descriptor, "wb") as stream:
            stream.write(canonical({"batch_id": self.batch_id, "stage": self.stage, "started_at": self.now(), **self.identity}))

    def log(self, entry: dict) -> None:
        with open(self.dir / REQUESTS, "ab") as stream:
            stream.write(canonical(entry))

    def get(self, name: str, url: str, template: str, planned_credits: int, credits_after: int) -> tuple[dict, bytes]:
        """One GET. Returns (headers, body) for an HTTP 200 JSON answer; raises Stop for every other outcome.

        planned_credits is what this request may cost; credits_after is what the rest of this stage is still planned to
        cost (the remaining-credit headroom); Stage R adds the Stage F ceiling for the batch projection."""
        if self.seq >= self.max_attempts:
            raise Stop("GET_CAP", f"stage {self.stage} allows {self.max_attempts} GET attempts")
        if self.cumulative >= self.cap_cumulative:
            raise Stop("CUMULATIVE_CAP_PRECHECK")
        if self.credits_total + planned_credits + credits_after + self.later_stage_credits > self.max_credits:
            raise Stop("CREDIT_CAP", "the planned credits would exceed max_credits_total before this request")
        if self.last_start is not None:
            wait = self.bounds["min_seconds_between_request_starts"] - (self.clock() - self.last_start)
            if wait > 0:
                self.sleep(wait)
        self.seq += 1
        started = self.clock()
        self.last_start = started
        entry: dict[str, Any] = {"seq": self.seq, "stage": self.stage, "name": name, "url": url, "endpoint_template": template,
                                 "planned_credits": planned_credits, "retrieved_at": self.now()}
        body = b""
        status: Optional[int] = None
        try:
            response = self.transport.request("GET", url, dict(HEADERS), self.bounds["connect_timeout_seconds"],
                                              self.bounds["read_timeout_seconds"], self.bounds["request_deadline_seconds"])
        except Stop:
            raise
        except TimeoutError as exc:
            self.diagnose(entry, "TIMEOUT", exc, failure_phase(exc))
            self.finish(entry, None, b"", "TIMEOUT")
            raise Stop("TIMEOUT", "connect or response headers") from exc
        except OSError as exc:
            # The transport raises TransportRefused (kind "refused") before opening any connection: TRANSPORT_REFUSED.
            # It raises a TransportFailure (kind "protocol" or "incomplete": an HTTP protocol error, or RequestSentFailure,
            # a socket error other than a timeout) only once the request started to be sent, so the request may have
            # reached OpenAlex and been billed: PROTOCOL_ERROR. Any other OSError comes from the DNS lookup, the TCP
            # connect or the TLS handshake, before any request byte was sent: CONNECT_FAILED.
            kind = getattr(exc, "kind", "")
            outcome = "TRANSPORT_REFUSED" if kind == "refused" else "PROTOCOL_ERROR" if kind in ("protocol", "incomplete") else "CONNECT_FAILED"
            if outcome == "PROTOCOL_ERROR":
                self.diagnose(entry, outcome, exc, failure_phase(exc))
            self.finish(entry, None, b"", outcome)
            raise Stop(outcome, type(exc).__name__) from exc
        except Exception as exc:  # noqa: BLE001 - every attempt is logged, whatever went wrong
            self.finish_internal_error(entry, None, b"")
            raise Stop("INTERNAL_ERROR", type(exc).__name__) from exc
        try:
            headers = {str(k).lower(): str(v) for k, v in getattr(response, "headers", {}).items()}
            status = int(response.status)
            entry["credits_used_header"] = logged_credit_header(headers, CREDIT_HEADER)  # record 242: shape-checked
            entry["remaining_header"] = logged_credit_header(headers, REMAINING_HEADER)
            # Diagnostics (work order 225): recorded as soon as the headers arrived, before the body is read.
            entry["framing_headers"] = framing_headers(headers)
            entry["credits_header_observed"] = observed_header_credits(headers)
            if entry["credits_header_observed"] is not None:
                self.credits_header_observed += entry["credits_header_observed"]
            per_request = self.bounds["max_body_bytes_per_request"]
            while True:
                remaining_time = self.bounds["request_deadline_seconds"] - (self.clock() - started)
                if remaining_time <= 0:
                    self.diagnose(entry, "TIMEOUT", None, "body")  # the capture's own deadline check: no exception was raised
                    self.finish(entry, status, body, "TIMEOUT")
                    raise Stop("TIMEOUT", "request deadline")
                allowance = min(READ_CHUNK, per_request + 1 - len(body), self.cap_cumulative + 1 - self.cumulative - len(body))
                if allowance <= 0:
                    break
                if hasattr(response, "set_read_timeout"):
                    response.set_read_timeout(min(self.bounds["read_timeout_seconds"], remaining_time))
                try:
                    chunk = response.read(allowance)
                except TimeoutError as exc:
                    self.diagnose(entry, "TIMEOUT", exc, "body")
                    self.finish(entry, status, body, "TIMEOUT")
                    raise Stop("TIMEOUT", "read") from exc
                except OSError as exc:
                    body += bytes(getattr(exc, "partial", b"") or b"")
                    self.diagnose(entry, "PROTOCOL_ERROR", exc, "body")
                    self.finish(entry, status, body, "PROTOCOL_ERROR")
                    raise Stop("PROTOCOL_ERROR", type(exc).__name__) from exc
                if not chunk:
                    break
                body += chunk
            # Credits are counted for every answer that states them (a refusal is free and states 0), before any stop.
            credits, credit_source, credit_problem = parse_credits(headers, body[:per_request], self.usd_per_credit)
            if credits is not None:
                self.credits_spent += credits
            entry["credits_used"] = credits
            entry["credits_source"] = credit_source
            if len(body) > per_request:
                self.finish(entry, status, body[:per_request], "BODY_OVER_CAP")
                raise Stop("BODY_OVER_CAP")
            if self.cumulative + len(body) > self.cap_cumulative:
                self.finish(entry, status, body, "CUMULATIVE_CAP")
                raise Stop("CUMULATIVE_CAP")
            if 300 <= status < 400:
                self.finish(entry, status, body, "REDIRECT_STOP")
                raise Stop("REDIRECT_STOP", str(status))
            if status != 200:
                self.finish(entry, status, body, "HTTP_STATUS_STOP")
                raise Stop("HTTP_STATUS_STOP", str(status))
            if not headers.get("content-type", "").lower().startswith("application/json"):
                self.finish(entry, status, body, "WRONG_MEDIA_TYPE")
                raise Stop("WRONG_MEDIA_TYPE")
            if credit_problem is not None:
                self.finish(entry, status, body, credit_problem)
                raise Stop(credit_problem, CREDIT_HEADER)
            if credits > planned_credits:
                self.finish(entry, status, body, "CREDITS_OVER_PLAN")
                raise Stop("CREDITS_OVER_PLAN", f"{credits} credits > {planned_credits} planned")
            if self.credits_total + credits_after + self.later_stage_credits > self.max_credits:
                self.finish(entry, status, body, "CREDIT_CAP")
                raise Stop("CREDIT_CAP", f"{self.credits_total} spent + {credits_after + self.later_stage_credits} planned > {self.max_credits}")
            remaining = headers.get(REMAINING_HEADER)
            if remaining is None:
                self.finish(entry, status, body, "CREDIT_HEADER_MISSING")
                raise Stop("CREDIT_HEADER_MISSING", REMAINING_HEADER)
            if not _UINT_RE.match(remaining.strip()):
                self.finish(entry, status, body, "CREDIT_HEADER_UNPARSABLE")
                raise Stop("CREDIT_HEADER_UNPARSABLE", REMAINING_HEADER)
            if int(remaining.strip()) < credits_after:
                self.finish(entry, status, body, "CREDIT_HEADROOM")
                raise Stop("CREDIT_HEADROOM", f"remaining {remaining} < {credits_after}")
            self.finish(entry, status, body, "HTTP_200")
            return headers, body
        except Stop:
            raise
        except Exception as exc:  # noqa: BLE001 - an error after the transport returned is logged as this request's outcome
            self.finish_internal_error(entry, status, body)
            raise Stop("INTERNAL_ERROR", type(exc).__name__) from exc
        finally:
            try:
                response.close()
            except Exception:  # noqa: BLE001 - closing never changes the outcome
                pass

    def diagnose(self, entry: dict, outcome: str, exc: Optional[BaseException], phase: Optional[str]) -> None:
        """Before a PROTOCOL_ERROR or TIMEOUT line is finished: add `failure_class` (a sanitized class name, None when the
        capture's own deadline check stopped the read) and `failure_phase` (a fixed token, None when unknown) to the line,
        and keep them, with the framing headers if the headers arrived, as the stage's stop diagnostics."""
        entry["failure_class"] = failure_class(exc)
        entry["failure_phase"] = phase if phase in FAILURE_PHASES else None
        self.stop_diagnostics = {"seq": entry["seq"], "outcome": outcome, "failure_class": entry["failure_class"],
                                 "failure_phase": entry["failure_phase"]}
        if "framing_headers" in entry:
            self.stop_diagnostics["framing_headers"] = entry["framing_headers"]

    def finish_internal_error(self, entry: dict, status: Optional[int], body: bytes) -> None:
        """Log INTERNAL_ERROR for a request that has no logged outcome yet, so every attempt is logged exactly once."""
        if "outcome" not in entry:
            self.finish(entry, status, body, "INTERNAL_ERROR")

    def finish(self, entry: dict, status: Optional[int], body: bytes, outcome: str) -> None:
        self.cumulative += len(body)
        name = f"{self.seq:03d}.body"
        if body:
            with open(self.dir / name, "xb") as stream:
                stream.write(body)
        entry.update({"http_status": status, "outcome": outcome, "raw_body_sha256": sha256_hex(body), "raw_body_byte_length": len(body),
                      "body_file": name if body else None, "cumulative_body_bytes": self.cumulative,
                      "credits_spent_total": self.credits_total})
        self.last_outcome = outcome
        self.log(entry)

    def amend_last(self, outcome: str, extra: Optional[dict] = None) -> None:
        """A content check failed after an HTTP 200 was logged: append the coded result as its own line (no rewrite)."""
        self.amended_seq = self.seq
        self.log({"seq": self.seq, "stage": self.stage, "content_outcome": outcome, **(extra or {})})

    def amend_open(self, outcome: str) -> None:
        """After an unexpected error: mark the last HTTP 200 as stopping unless it is already marked."""
        if self.seq and self.last_outcome == "HTTP_200" and self.amended_seq != self.seq:
            self.amend_last(outcome)


CONTENT_ERRORS = (TypeError, AttributeError, KeyError, ValueError, IndexError)


def content_checked(capture: Capture, check: Callable[[], Any]) -> Any:
    """Run a content check on the last accepted body. A coded Stop, or any wrongly typed content (INVALID_ENVELOPE), is
    appended to the log as the request's content outcome and stops the stage."""
    try:
        return check()
    except Stop as stop:
        capture.amend_last(stop.outcome)
        raise
    except CONTENT_ERRORS as exc:
        capture.amend_last("INVALID_ENVELOPE")
        raise Stop("INVALID_ENVELOPE", type(exc).__name__) from exc


def stopped_by(capture: Capture, outcome: str, detail: str = "") -> dict:
    """The stage's stop. detail is set only for INTERNAL_ERROR and is the Python exception type name, never response text."""
    result = {"outcome": outcome, "seq": capture.seq}
    if detail:
        result["detail"] = detail
    return result


def stopped_by_stop(capture: Capture, stop: Stop) -> dict:
    """A coded Stop: the detail of a request-level INTERNAL_ERROR (its exception type name) is kept; other details, which
    may quote response content such as a field name, are not."""
    return stopped_by(capture, stop.outcome, stop.detail if stop.outcome == "INTERNAL_ERROR" else "")


def run_stage_r(policy: dict, capture: Capture) -> dict:
    """Stage R. Returns the report written to stage-r-report.json (also on a stop, with stopped_by)."""
    report: dict[str, Any] = {"batch_id": capture.batch_id, "stage": "R", "policy_version": policy["policy_version"],
                              "stratum_list_sha256": policy["dblp_side"]["stratum_list_sha256"]}
    planned = policy["requests"]["stage_r"]
    credits = [int(item["credits"]) for item in planned]
    if stage_r_planned_credits(policy) + stage_f_ceiling_credits(policy) > policy["bounds"]["max_credits_total"]:
        raise Refusal("Stage R and the Stage F ceiling are planned above max_credits_total")
    candidates: dict[str, dict] = {}
    capture.begin()  # a refusal here (already started) propagates and writes nothing
    try:
        searches = []
        for index, item in enumerate(planned[:2]):
            _, body = capture.get(item["name"], stage_r_urls(policy, ["S0"])[index][1], item["template"], credits[index], sum(credits[index + 1:]))

            def read_sources(body: bytes = body, item: dict = item) -> None:
                document = parse_json_object(body)
                check_list_envelope(document, grouped=False)
                results = document["results"]
                searches.append({"name": item["name"], "meta_count": document["meta"]["count"], "results": len(results),
                                 "complete": document["meta"]["count"] <= len(results)})
                for source in results:
                    if not isinstance(source, dict):
                        continue
                    short = SOURCE_ID_RE.match(str(source.get("id")))
                    pattern = name_rule_match(source, policy)
                    if short and pattern:
                        candidates[short.group(1)] = {"source_id": short.group(1), "display_name": source.get("display_name"),
                                                      "type": source.get("type"), "works_count": source.get("works_count"), "matched": pattern}

            content_checked(capture, read_sources)
        report["source_searches"] = searches
        report["source_search_complete"] = all(item["complete"] for item in searches)
        for prior in policy["venue_mapping"]["source_pin_candidates"]:
            candidates.setdefault(prior["source_id"], {"source_id": prior["source_id"], "display_name": prior["display_name_observed"],
                                                       "type": prior["type_observed"], "works_count": None, "matched": "PRIOR_CANDIDATE"})
        if len(candidates) > policy["venue_mapping"]["max_matched_sources"]:
            raise Stop("TOO_MANY_SOURCES", f"{len(candidates)} sources after merging the prior candidates")
        ids = sorted(candidates)
        report["candidates"] = [candidates[key] for key in ids]
        counts = {}
        for index, (name, url) in enumerate(stage_r_urls(policy, ids)[2:4], start=2):
            _, body = capture.get(name, url, planned[index]["template"], credits[index], sum(credits[index + 1:]))

            def read_counts(body: bytes = body) -> dict:
                document = parse_json_object(body)
                check_list_envelope(document, grouped=True)
                return grouped_counts(document)

            counts[name] = content_checked(capture, read_counts)
        report["counts_core"] = counts["R3"]
        report["counts_all_information_only"] = counts["R4"]
        report["plan_for_all_candidates"] = stage_f_plan(policy, counts["R3"], ids)
        report["stopped_by"] = None
    except Stop as stop:
        report["stopped_by"] = stopped_by_stop(capture, stop)
    except Refusal as refusal:
        report["refused"] = str(refusal)
        report["stopped_by"] = stopped_by(capture, "PLAN_REFUSED")
    except Exception as exc:  # noqa: BLE001 - the catch-all: the stage is consumed, so its summary is always written
        capture.amend_open("INTERNAL_ERROR")
        report["stopped_by"] = stopped_by(capture, "INTERNAL_ERROR", type(exc).__name__)
    report["get_attempts"] = capture.seq
    report["cumulative_body_bytes"] = capture.cumulative
    report["credits_used_total"] = capture.credits_spent
    # Work order 225: credits stated in response headers, also for a request whose body was not read in full (credits_used_total
    # keeps its meaning), and the stopping request's failure class, phase and framing headers for PROTOCOL_ERROR or TIMEOUT.
    report["credits_header_observed_total"] = capture.credits_header_observed
    report["stop_diagnostics"] = capture.stop_diagnostics
    report["next_step"] = ("The human reviews the candidates and counts, then writes the pin confirmation (pinned source IDs, this "
                           "report's sha256 and the Stage F plan sha256). Stage F refuses without it.")
    data = canonical(report)
    with open(capture.dir / STAGE_R_REPORT, "xb") as stream:
        stream.write(data)
    return report


def parse_json_or_amend(capture: Capture, body: bytes) -> dict:
    return content_checked(capture, lambda: parse_json_object(body))


def run_stage_f(policy: dict, capture: Capture, plan: dict) -> dict:
    """Stage F over the confirmed plan. Returns the run summary (also written as stage-f-summary.json)."""
    pinned = set(plan["pinned_source_ids"])
    cap, per_page = policy["selection"]["per_stratum_cap"], policy["selection"]["per_page"]
    single_credits = int(policy["requests"]["stage_f_credits"]["single"])
    singles_ceiling = policy["bounds"]["stage_f_max_single_get_attempts"] * single_credits
    if capture.credits_before + plan["planned_credits"] + singles_ceiling > policy["bounds"]["max_credits_total"]:
        raise Refusal("Stage R's credits plus the Stage F plan exceed max_credits_total")
    remaining_list_credits = plan["planned_credits"]
    records_seen: set[str] = set()
    truncated: list[str] = []
    summary: dict[str, Any] = {"batch_id": capture.batch_id, "stage": "F", "plan_sha256": sha256_hex(canonical(plan)), "strata": [],
                               "credits_before": capture.credits_before}
    capture.begin()  # a refusal here (already started) propagates and writes nothing
    try:
        for stratum in plan["strata"]:
            year, pages, mode = stratum["year"], stratum["pages"], stratum["mode"]
            sample = mode == "sample"
            ids: list[str] = []
            first_count = None
            for page in range(1, pages + 1):
                page_credits = stage_f_credits(policy, sample)
                remaining_list_credits -= page_credits
                url = stage_f_url(policy, sorted(pinned), year, page, sample)
                _, body = capture.get(f"F-{year}-p{page}", url, stage_f_template(policy, sample), page_credits,
                                      remaining_list_credits + singles_ceiling)

                def read_page(body: bytes = body, page: int = page) -> int:
                    document = parse_json_object(body)
                    check_list_envelope(document, grouped=False)
                    count = document["meta"]["count"]
                    if mode == "all" and count > cap:
                        raise Stop("PLAN_DRIFT", f"stratum {year} was confirmed as all but meta.count {count} > {cap}")
                    if mode == "sample" and count < cap:
                        raise Stop("PLAN_DRIFT", f"stratum {year} was confirmed as sample but meta.count {count} < {cap}")
                    if math.ceil(min(count, cap) / per_page) > pages:
                        raise Stop("PLAN_DRIFT", f"stratum {year} now needs more pages than confirmed")
                    for record in document["results"]:
                        work = check_work_record(record, policy, year, pinned)
                        ids.append(work)
                        if authorship_count(record) >= 100:
                            truncated.append(work)
                    return count

                count = content_checked(capture, read_page)
                first_count = count if first_count is None else first_count
            expected = min(first_count or 0, cap) if pages else 0
            if len(ids) != len(set(ids)) or len(ids) != expected:
                raise Stop("PAGE_SET_INCONSISTENT", f"stratum {year}: {len(ids)} records, {len(set(ids))} distinct, {expected} expected")
            records_seen.update(ids)
            if len(records_seen) > policy["bounds"]["max_records"]:
                raise Stop("RECORD_CAP")
            summary["strata"].append({"year": year, "mode": mode, "pages": pages, "records": len(ids),
                                      "meta_count_page_1": first_count, "membership_sha256": sha256_hex("".join(f"{w}\n" for w in sorted(ids)).encode())})
        if len(set(truncated)) > policy["bounds"]["stage_f_max_single_get_attempts"]:
            raise Stop("SINGLE_GET_CAP", f"{len(set(truncated))} works may be truncated")
        refetch = sorted(set(truncated))
        for index, work in enumerate(refetch):
            _, body = capture.get(f"S-{work}", single_url(policy, work), policy["requests"]["stage_f_single"], single_credits,
                                  (len(refetch) - index - 1) * single_credits)

            def read_single(body: bytes = body, work: str = work) -> None:
                document = parse_json_object(body)
                if check_work_record(document, policy, None, None) != work:
                    raise Stop("ID_MISMATCH", work)

            content_checked(capture, read_single)
        summary["stopped_by"] = None
    except Stop as stop:
        summary["stopped_by"] = stopped_by_stop(capture, stop)
    except Refusal as refusal:
        summary["refused"] = str(refusal)
        summary["stopped_by"] = stopped_by(capture, "PLAN_REFUSED")
    except Exception as exc:  # noqa: BLE001 - the catch-all: the stage is consumed, so its summary is always written
        capture.amend_open("INTERNAL_ERROR")
        summary["stopped_by"] = stopped_by(capture, "INTERNAL_ERROR", type(exc).__name__)
    summary["get_attempts"] = capture.seq
    summary["cumulative_body_bytes"] = capture.cumulative
    summary["credits_used"] = capture.credits_spent
    summary["credits_total_both_stages"] = capture.credits_total
    summary["credits_header_observed_total"] = capture.credits_header_observed  # work order 225, as in the Stage R report
    summary["stop_diagnostics"] = capture.stop_diagnostics
    summary["distinct_records"] = len(records_seen)
    summary["truncated_byline_refetches"] = len(set(truncated))
    summary["membership_sha256"] = sha256_hex("".join(f"{w}\n" for w in sorted(records_seen)).encode())
    with open(capture.dir / STAGE_F_SUMMARY, "xb") as stream:
        stream.write(canonical(summary))
    return summary


# ------------------------------------------------------------------------------------------------------------------
# Gates (no network): the order must be ISSUED by the human and the validator must clear the stage
# ------------------------------------------------------------------------------------------------------------------


def load_policy(repo_root: Path) -> tuple[dict, str]:
    data = (repo_root / POLICY_PATH).read_bytes()
    return json.loads(data), sha256_hex(data)


def check_batch_binding(repo_root: Path, entry: dict, batch_id: str, load_yaml: Callable[[str], Any]) -> None:
    """The batch's own configuration (work order 5A-DSE-A2-R1): the entry's order_id is the batch id's order id, the entry
    pins exactly the derived order file and batch directory, and that issued order file (read here, its sha256 equal to the
    entry's pin) names the same order id, batch id, directory and state. Refusal on any difference."""
    order_id = batch_order_id(batch_id)
    order_path, cache_dir = order_path_for(order_id), cache_dir_for(batch_id)
    reference = entry.get("order") if isinstance(entry.get("order"), dict) else {}
    if entry.get("order_id") != order_id or reference.get("path") != order_path or entry.get("cache_dir") != cache_dir:
        raise Refusal(f"the manifest entry {batch_id} does not bind its own order {order_path} and directory {cache_dir}")
    order_bytes = (repo_root / order_path).read_bytes()
    if sha256_hex(order_bytes) != reference.get("sha256"):
        raise Refusal(f"the order file {order_path} differs from the sha256 the manifest entry pins")
    order = load_yaml(order_bytes.decode("utf-8"))
    if not (isinstance(order, dict) and order.get("order_id") == order_id and order.get("batch_id") == batch_id
            and order.get("destination") == cache_dir and order.get("order_status") == entry.get("batch_state")):
        raise Refusal(f"the order file {order_path} does not name this batch, its directory and its state")


def gate(repo_root: Path, stage: str, batch_id: str, confirmation: Optional[Path] = None) -> tuple[dict, dict, Optional[dict], int]:
    """Every check that precedes a request, for the batch batch_id. Returns (policy, entry, plan, credits used by Stage R);
    raises Refusal on any failure. Stage R is refused once the manifest records the pin as CONFIRMED: the confirmation names
    the completed Stage R report, so Stage R is consumed in tracked state, whatever the ignored marker says."""
    import validate_manifest as vm  # the reviewed validator decides structural validity and executability

    batch_order_id(batch_id)
    text = (repo_root / MANIFEST_PATH).read_text(encoding="utf-8")
    result = vm.validate_text(text)
    if not result.structural_pass:
        raise Refusal("the manifest fails structural validation")
    doc = vm.load_yaml_strict(text)
    entries = [b for b in doc.get("api_capture_batches") or [] if isinstance(b, dict) and b.get("id") == batch_id]
    if len(entries) != 1 or entries[0].get("batch_kind") != BATCH_KIND:
        raise Refusal(f"the manifest has no single {BATCH_KIND} entry {batch_id}")
    entry = entries[0]
    if entry.get("batch_state") != "ISSUED":
        raise Refusal(f"batch_state is {entry.get('batch_state')}: only an order the human ISSUED is executable")
    if stage == "R" and (entry.get("source_pin") or {}).get("state") == "CONFIRMED":
        raise Refusal("Stage R is consumed: the manifest records the source pin as CONFIRMED on a completed Stage R report")
    records = [r for r in result.venue_year_readiness if r.batch_id == batch_id]
    if len(records) != 1:
        raise Refusal("the validator reports no executability record for this batch")
    kinds = {blocker.kind for blocker in records[0].blockers}
    allowed = {"PIN_NOT_CONFIRMED"} if stage == "R" else set()
    if kinds - allowed:
        raise Refusal(f"validator executability blockers for stage {stage}: {sorted(kinds - allowed)}")
    if (records[0].stage_r if stage == "R" else records[0].stage_f) != "NO_VALIDATOR_BLOCKER":
        raise Refusal(f"the validator reports stage {stage} NOT_EXECUTABLE")
    check_batch_binding(repo_root, entry, batch_id, vm.load_yaml_strict)
    policy, policy_sha = load_policy(repo_root)
    if policy_sha != entry["policy"]["sha256"]:
        # Records 877/896: the one accepted difference is a keyed redaction of the pinned original that the policy's
        # attestation records (the validator above reports it as a NOTE). Every other difference is still refused.
        import redact_venue_year_exclusions as redaction
        if redaction.pin_status(repo_root, POLICY_PATH, entry["policy"]["sha256"])[0] != redaction.ATTESTED_REDACTION:
            raise Refusal("the policy file does not match the manifest pin")
    export = (repo_root / policy["dblp_side"]["path"]).read_bytes()
    if sha256_hex(export) != policy["dblp_side"]["sha256"]:
        raise Refusal("the private DBLP export does not match its pinned sha256")
    strata = strata_from_export(export, policy["dblp_side"]["venue_key_prefix"])
    if strata != policy["dblp_side"]["strata"] or sha256_hex(stratum_list_text(strata)) != policy["dblp_side"]["stratum_list_sha256"]:
        raise Refusal("the strata re-derived from the private export differ from the policy")
    plan, stage_r_credits = None, 0
    if stage == "F":
        plan, stage_r_credits = confirmed_plan(repo_root, policy, entry, confirmation)
    return policy, entry, plan, stage_r_credits


def confirmed_plan(repo_root: Path, policy: dict, entry: dict, confirmation: Optional[Path]) -> tuple[dict, int]:
    """The confirmed Stage F plan and the credits Stage R used, from the Stage R report the confirmation names. The batch is
    the entry's own: its id names the confirmation's batch and the directory whose Stage R report is read."""
    if confirmation is None:
        raise Refusal("Stage F needs --confirmation, the human's pin confirmation file")
    batch_id = entry.get("id")
    cache_dir = cache_dir_for(batch_id)
    pin = entry.get("source_pin") or {}
    recorded = pin.get("confirmation") or {}
    raw = confirmation.read_bytes()
    if pin.get("state") != "CONFIRMED" or recorded.get("sha256") != sha256_hex(raw):
        raise Refusal("the manifest does not record this confirmation file as the CONFIRMED source pin")
    document = json.loads(raw)
    report_path = repo_root / cache_dir / "stage-r" / STAGE_R_REPORT
    report_bytes = report_path.read_bytes()
    report = json.loads(report_bytes)
    pinned = document.get("pinned_source_ids")
    if not (document.get("schema") == CONFIRMATION_SCHEMA and document.get("batch_id") == batch_id
            and document.get("confirmed_by") == "human" and isinstance(pinned, list) and pinned
            and all(isinstance(s, str) and SHORT_SOURCE_RE.match(s) for s in pinned)
            and sorted(pinned) == sorted(pin.get("pinned_source_ids") or [])):
        raise Refusal("the confirmation file is not a valid human pin confirmation for this batch")
    if document.get("stage_r_report_sha256") != sha256_hex(report_bytes) or report.get("stopped_by") is not None:
        raise Refusal("the confirmation does not name the completed Stage R report")
    if report.get("batch_id") != batch_id:
        raise Refusal("the Stage R report in this batch's directory names another batch")
    if not set(pinned) <= {c["source_id"] for c in report.get("candidates", [])}:
        raise Refusal("a pinned source was not a Stage R candidate")
    if report.get("source_search_complete") is not True and document.get("source_search_incomplete_acknowledged") is not True:
        raise Refusal("a Stage R source search returned fewer results than its meta.count; the confirmation must set "
                      "source_search_incomplete_acknowledged true")
    stage_r_credits = report.get("credits_used_total")
    if type(stage_r_credits) is not int or stage_r_credits < 0:
        raise Refusal("the Stage R report records no credit total")
    plan = stage_f_plan(policy, report["counts_core"], pinned)
    if document.get("stage_f_plan_sha256") != sha256_hex(canonical(plan)):
        raise Refusal("the confirmed Stage F plan hash differs from the plan re-derived from the Stage R report")
    single_ceiling = policy["bounds"]["stage_f_max_single_get_attempts"] * int(policy["requests"]["stage_f_credits"]["single"])
    if stage_r_credits + plan["planned_credits"] + single_ceiling > policy["bounds"]["max_credits_total"]:
        raise Refusal("Stage R's credits plus the Stage F plan exceed max_credits_total")
    return plan, stage_r_credits


def build_real_transport():  # pragma: no cover - called by main() only after gate() passed; never called by a test
    import openalex_venue_year_transport as transport

    return transport.HttpsTransport()


def print_plan(out: Any, batch_id: Optional[str] = None) -> None:
    """The plan for one batch id, or the generic plan. Reads and writes nothing."""
    batch = batch_id if batch_id is not None else "<batch id>"
    print("DRY RUN: nothing was read and nothing was written. No request is made without a human-ISSUED order.", file=out)
    print(f"batch {batch} (kind {BATCH_KIND}, id <order id>-b<N>); order {ORDER_DIR}<order id>.yaml; policy {POLICY_PATH}", file=out)
    print(f"Stage R: python3 -I -B datasets/scripts/capture_openalex_venue_year.py --stage-r --execute --batch-id {batch}", file=out)
    print(f"Stage F: python3 -I -B datasets/scripts/capture_openalex_venue_year.py --stage-f --execute --batch-id {batch} "
          "--confirmation <human file>", file=out)
    print(f"Writes only under {CACHE_ROOT}{batch}/ (git-ignored). Each stage of each batch runs at most once.", file=out)


def main(argv: Optional[list[str]] = None, *, repo_root: Path = REPO_ROOT, out: Any = None, err: Any = None) -> int:
    out = out or sys.stdout
    err = err or sys.stderr
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0], allow_abbrev=False)
    parser.add_argument("--stage-r", action="store_true")
    parser.add_argument("--stage-f", action="store_true")
    parser.add_argument("--execute", action="store_true")
    parser.add_argument("--confirmation", default=None)
    parser.add_argument("--batch-id", default=None)
    try:
        args = parser.parse_args(argv)
    except SystemExit as exit_:
        return EXIT_USAGE if exit_.code else EXIT_OK
    if not (args.stage_r or args.stage_f or args.execute or args.confirmation):
        if args.batch_id is not None:  # work order 5A-DSE-A2-R6 (record 378 finding 2): no plan for an id the gate refuses
            try:
                batch_order_id(args.batch_id)
            except Refusal as error:
                print(f"usage: --batch-id: {error}", file=err)
                return EXIT_USAGE
        print_plan(out, args.batch_id)
        return EXIT_OK
    if args.stage_r == args.stage_f or not args.execute or (args.stage_r and args.confirmation) or args.batch_id is None:
        print("usage: exactly one of --stage-r and --stage-f, with --execute and --batch-id; --confirmation only with --stage-f",
              file=err)
        return EXIT_USAGE
    stage = "R" if args.stage_r else "F"
    try:
        policy, _entry, plan, stage_r_credits = gate(repo_root, stage, args.batch_id,
                                                     Path(args.confirmation) if args.confirmation else None)
    except (Refusal, OSError, ValueError, KeyError, TypeError) as error:
        print(f"REFUSED before any network use: {error}", file=err)
        return EXIT_REFUSED
    script_sha = sha256_hex(Path(__file__).read_bytes())
    transport_sha = sha256_hex((Path(_SCRIPTS) / "openalex_venue_year_transport.py").read_bytes())
    try:
        capture = Capture(policy, repo_root / cache_dir_for(args.batch_id), stage, build_real_transport(), script_sha256=script_sha,
                          transport_sha256=transport_sha, credits_before=stage_r_credits, batch_id=args.batch_id)
        result = run_stage_r(policy, capture) if stage == "R" else run_stage_f(policy, capture, plan)
    except Refusal as error:
        print(f"REFUSED: {error}", file=err)
        return EXIT_REFUSED
    except Exception as error:  # noqa: BLE001 - the stage runners write their own summary; this is the last resort
        print(f"STOPPED by an internal error: {type(error).__name__}", file=err)
        return EXIT_STOPPED
    print(json.dumps({k: result.get(k) for k in ("stage", "get_attempts", "cumulative_body_bytes", "stopped_by")}, sort_keys=True), file=out)
    return EXIT_OK if result.get("stopped_by") is None else EXIT_STOPPED


if __name__ == "__main__":
    sys.exit(main())
