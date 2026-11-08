#!/usr/bin/env python3
"""Phase 4K work order 4K-C-DSE-1 item 5: the minimized replay projection orcid-anchor-projection-v1 (K-3c (a)). Offline only.

Authority: the human order docs/agent-runs/phase-04/phase-4k/00-order.txt (DEC-3, K-3c (a): for this new batch only, the reviewed
minimized Git fixture orcid-anchor-projection-v1 and the permitted claims may carry raw iDs, limited to the 29 DBLP cohort DOIs) and
03-order-4k-0-acceptance-and-orcid-package.txt item 4. The rule is docs/agent-runs/phase-04/next-slice-4k/04 A-4, as amended by
05 B-5 (timestamps), 06 C-1 (tokens), 07 D-1 (claim key; private equivalence check) and 07 D-3 (path, uri, host, malformed class).
05 B-2 and every option (b) text are retired (08 E-1, 09 F-2) and are not implemented.

What one record's projection keeps (record ordinal k = 1-based position in the frozen cohort order, never derived from the iD):
  - every work group in which ANY external ID, at group or work-summary level, of any type and with any relationship, has a
    value (or an ORCID external-id-normalized value) that normalizes (source-identifier-normalization-v1) to one of the 29 anchor
    DOIs; and every work summary within such a group;
  - the documented key structure of those elements (phase-4i/06 Q5), so the projection stays schema-shaped;
  - relationships verbatim; external-id types, the visibility and the work type verbatim; the publication year verbatim (a null
    year value stays null);
  - the anchor DOI values verbatim (raw form kept, so the normalization replays exactly);
  - the holder's raw iD (K-3c (a)), in the works path and in every holder echo (uri, path, host).
What it replaces (06 C-1 and 07 D-3):
  - a non-anchor DOI that normalizes      -> 10.0000/scholarchain-redacted-v1.r<k>.<n>, n the ordinal of the NORMALIZED value
  - a DOI-typed value that does not        -> scholarchain-redacted-v1-malformed-r<k>-<n> (the malformed class only)
  - a put-code                             -> the integer ordinal n
  - a work-summary path                    -> /{holder}/work/{n}, n the put-code ordinal
  - title, names, URLs and other strings   -> REDACTED-v1:<kind>:<n>
  - another person's iD                    -> the sentinel 0000-0000-0000-0001 in uri, path and host
  - an epoch-ms timestamp                  -> the epoch ms of that UTC day's midnight (still an integer)
  Ordinals are 1-based, per record and per kind, in document order of the kept elements, so equal values share a token and
  distinct values stay distinct within a record (CONFLICT and de-duplication replay), and no token can match across records.
What it drops: every non-anchor group, represented ONLY by the per-record count in the sidecar; undocumented keys (a per-record
count only, never the key name); the publication month and day (the claim uses the year only).

Refusals (nothing is written): a real DOI already under the reserved prefix (or any value naming the reserved malformed prefix);
a sentinel that equals a cohort, holder or tracked-sample iD; an iD-echo mismatch; a non-public visibility; a type anomaly on a
path the rule reads (timestamp not an integer, put-code not an integer, an ORCID-iD member that is not an iD-shaped path).

The J02 normalizer itself is hadoop-engineer's later work and is not implemented here. Raw bodies stay PRIVATE in the ignored
cache (K-3c (a)); this tool reads them only when the human runs it after an ISSUED batch has executed.

Exit codes: 0 written; 2 usage; 4 refused (nothing written).
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import sys
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Iterable, Optional

_SCRIPTS = str(Path(__file__).resolve().parent)
if _SCRIPTS not in sys.path:  # python3 -I does not put the script directory on sys.path
    sys.path.insert(0, _SCRIPTS)

import finalize_orcid_works_pilot as doi_rules
import select_orcid_works_cohort as base

EXIT_OK = 0
EXIT_USAGE = 2
EXIT_REFUSED = 4

RULE_VERSION = "orcid-anchor-projection-v1"
RESERVED_PREFIX = "10.0000/scholarchain-redacted-v1."
MALFORMED_PREFIX = "scholarchain-redacted-v1-malformed-"
RESERVED_MARK = "scholarchain-redacted-v1"
TOKEN_PREFIX = "REDACTED-v1:"
SENTINEL = "0000-0000-0000-0001"
ORCID_URI = "https://orcid.org/"
ORCID_HOST = "orcid.org"
DAY_MS = 86_400_000
# The per-file bound of the manifest sample_limits.max_bytes_per_sample_file. A record whose projection exceeds it is not written and
# is counted TRACKED_CAP_EXCLUDED in the accounting identity (the order, accounting_identity).
MAX_TRACKED_BYTES = 65536
BARE_ID_RE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]")
# The bounded vocabulary shape of the core contract's OrcidExternalIdVocabulary (orcid-work-claim-v1), so a value the contract
# accepts is never tokenized here (4K-C-DSE-2, review finding 3a).
VOCABULARY_RE = re.compile(r"[a-z0-9][a-z0-9._-]{0,63}")
YEAR_RE = re.compile(r"[0-9]{4}")
ALLOWED_VISIBILITY = "public"

# The documented keys (phase-4i/06 Q5). Anything else is dropped and counted, never named.
WORKS_KEYS = ("last-modified-date", "group", "path")
GROUP_KEYS = ("last-modified-date", "external-ids", "work-summary")
SUMMARY_KEYS = ("put-code", "created-date", "last-modified-date", "source", "title", "external-ids", "url", "type",
                "publication-date", "journal-title", "visibility", "path", "display-index")
EXTERNAL_ID_KEYS = ("external-id-type", "external-id-value", "external-id-normalized", "external-id-normalized-error",
                    "external-id-url", "external-id-relationship")
SOURCE_KEYS = ("source-orcid", "source-client-id", "source-name", "assertion-origin-orcid", "assertion-origin-client-id",
               "assertion-origin-name")
TITLE_KEYS = ("title", "subtitle", "translated-title")


class ProjectionRefusal(Exception):
    def __init__(self, reasons: list[str]):
        super().__init__("; ".join(reasons))
        self.reasons = reasons


def _sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _is_int(value: Any) -> bool:
    return type(value) is int


def truncate_to_utc_midnight(epoch_ms: int) -> int:
    """05 B-5: the epoch milliseconds of that UTC day's midnight. Floor division, so a negative instant goes to its own day."""
    return (epoch_ms // DAY_MS) * DAY_MS


def sentinel_problems(cohort_ids: Iterable[str], tracked_sample_ids: Iterable[str], holder: Optional[str] = None) -> list[str]:
    """06 C-1: the sentinel must equal no cohort iD, no holder iD and no tracked-sample iD."""
    problems = []
    if not (BARE_ID_RE.fullmatch(SENTINEL) and base.mod11_2_valid(SENTINEL)):
        problems.append("the sentinel is not a checksum-valid iD")
    if SENTINEL in set(cohort_ids):
        problems.append("the sentinel equals a cohort iD")
    if SENTINEL in set(tracked_sample_ids):
        problems.append("the sentinel equals a tracked-sample iD")
    if holder is not None and holder == SENTINEL:
        problems.append("the sentinel equals the holder iD")
    return problems


# 4K-POST-DSE-8: this tool's own tracked output (the registered orcid-anchor-projection-v1 fixture and its sidecar). It holds only
# the holder iD, which is a cohort iD and is checked as one, and the sentinel itself, so it is not a source of colliding iDs.
TRACKED_FIXTURE_DIR = "datasets/samples/orcid-anchor"


def tracked_sample_ids(repo_root: Path) -> frozenset:
    """Every iD-shaped string in the tracked files under datasets/samples/ (a superset of the pinned inputs' assertions), except
    this tool's own tracked fixture directory: its sidecar names the sentinel by design, which would otherwise make every later
    replay refuse (4K-POST-DSE-8)."""
    found: set = set()
    shape = re.compile(r"(?<![0-9])[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9Xx](?![0-9A-Za-z])")
    samples = repo_root / "datasets" / "samples"
    own = repo_root / TRACKED_FIXTURE_DIR
    for path in sorted(samples.rglob("*")) if samples.is_dir() else []:
        if path.is_relative_to(own):
            continue
        if path.is_file() and not path.is_symlink():
            text = path.read_bytes().decode("utf-8", "replace")
            found.update(match.upper() for match in shape.findall(text))
    return frozenset(found)


@dataclass
class _Record:
    holder: str
    k: int
    anchors: frozenset
    ordinals: dict = field(default_factory=dict)
    dropped_keys: int = 0

    def ordinal(self, kind: str, key: Any) -> int:
        table = self.ordinals.setdefault(kind, {})
        return table.setdefault(key, len(table) + 1)

    def token(self, kind: str, value: Any) -> str:
        return f"{TOKEN_PREFIX}{kind}:{self.ordinal(kind, json.dumps(value, sort_keys=True))}"


def _strings_of(external_id: dict) -> list[str]:
    values = [external_id.get("external-id-value")]
    normalized = external_id.get("external-id-normalized")
    if isinstance(normalized, dict):
        values.append(normalized.get("value"))
    return [value for value in values if isinstance(value, str)]


def _external_ids(container: Any, where: str) -> list[dict]:
    if container is None:
        return []
    if not isinstance(container, dict):
        raise ProjectionRefusal([f"{where}: external-ids is not an object"])
    items = container.get("external-id")
    if items is None:
        return []
    if not isinstance(items, list) or any(not isinstance(item, dict) for item in items):
        raise ProjectionRefusal([f"{where}: external-ids.external-id is not a list of objects"])
    return items


def _all_external_ids(document: dict) -> list[dict]:
    found: list[dict] = []
    for g_index, group in enumerate(document.get("group") or []):
        if not isinstance(group, dict):
            raise ProjectionRefusal([f"group[{g_index}] is not an object"])
        found += _external_ids(group.get("external-ids"), f"group[{g_index}]")
        summaries = group.get("work-summary") or []
        if not isinstance(summaries, list):
            raise ProjectionRefusal([f"group[{g_index}].work-summary is not a list"])
        for s_index, summary in enumerate(summaries):
            if not isinstance(summary, dict):
                raise ProjectionRefusal([f"group[{g_index}].work-summary[{s_index}] is not an object"])
            found += _external_ids(summary.get("external-ids"), f"group[{g_index}].work-summary[{s_index}]")
    return found


def reserved_prefix_problems(document: dict, anchors: Iterable[str]) -> list[str]:
    """06 C-1: refuse if any real DOI already starts with the reserved prefix, or a value names the reserved mark."""
    problems = []
    if any(str(anchor).startswith(RESERVED_PREFIX) or RESERVED_MARK in str(anchor).lower() for anchor in anchors):
        problems.append("an anchor DOI uses the reserved redaction prefix")
    for item in _all_external_ids(document):
        for value in _strings_of(item):
            normalized = doi_rules.normalize_doi(value)
            if (normalized is not None and normalized.startswith(RESERVED_PREFIX)) or RESERVED_MARK in value.lower():
                problems.append("a real external-id value already uses the reserved redaction prefix")
                return problems
    return problems


def _is_anchor_group(group: dict, anchors: frozenset, where: str) -> bool:
    items = _external_ids(group.get("external-ids"), where)
    for s_index, summary in enumerate(group.get("work-summary") or []):
        items = items + _external_ids(summary.get("external-ids"), f"{where}.work-summary[{s_index}]")
    return any(doi_rules.normalize_doi(value) in anchors for item in items for value in _strings_of(item))


def _timestamp(record: _Record, node: Any, where: str) -> Any:
    if node is None:
        return None
    if not isinstance(node, dict) or not _is_int(node.get("value")):
        raise ProjectionRefusal([f"{where}: the timestamp value is not an integer (epoch ms)"])
    out = {"value": truncate_to_utc_midnight(node["value"])}
    record.dropped_keys += sum(1 for key in node if key != "value")
    return out


def _identifier_value(record: _Record, value: Any, id_type: Any, where: str) -> str:
    if not isinstance(value, str):
        raise ProjectionRefusal([f"{where}: an external-id value is not a string"])
    normalized = doi_rules.normalize_doi(value)
    if normalized is not None and normalized in record.anchors:
        return value
    if normalized is not None:
        return f"{RESERVED_PREFIX}r{record.k}.{record.ordinal('doi', normalized)}"
    if id_type == "doi":
        return f"{MALFORMED_PREFIX}r{record.k}-{record.ordinal('malformed-doi', value)}"
    return record.token("external-id-value", value)


def _external_id(record: _Record, item: dict, where: str) -> dict:
    out: dict = {}
    id_type = item.get("external-id-type")
    for key in item:
        value = item[key]
        if key == "external-id-type":
            if not isinstance(value, str):
                raise ProjectionRefusal([f"{where}: external-id-type is not a string"])
            out[key] = value if VOCABULARY_RE.fullmatch(value) else record.token("external-id-type", value)
        elif key == "external-id-value":
            out[key] = _identifier_value(record, value, id_type, where)
        elif key == "external-id-normalized":
            if value is None:
                out[key] = None
            elif isinstance(value, dict):
                inner = {"value": _identifier_value(record, value.get("value"), id_type, f"{where}.external-id-normalized")}
                if "transient" in value:
                    inner["transient"] = value["transient"] if isinstance(value["transient"], bool) else True
                record.dropped_keys += sum(1 for name in value if name not in ("value", "transient"))
                out[key] = inner
            else:
                raise ProjectionRefusal([f"{where}: external-id-normalized is not an object"])
        elif key == "external-id-normalized-error":
            if value is None:
                out[key] = None
            else:
                inner = {"value": record.token("normalized-error", value.get("value") if isinstance(value, dict) else value)}
                if isinstance(value, dict) and "transient" in value:
                    inner["transient"] = value["transient"] if isinstance(value["transient"], bool) else True
                out[key] = inner
        elif key == "external-id-url":
            out[key] = None if value is None else {"value": record.token("url", value.get("value") if isinstance(value, dict) else value)}
        elif key == "external-id-relationship":
            if value is not None and not isinstance(value, str):
                raise ProjectionRefusal([f"{where}: external-id-relationship is not a string"])
            out[key] = value  # verbatim (04 A-4 item 3)
        else:
            record.dropped_keys += 1
    return out


def _external_ids_out(record: _Record, container: Any, where: str) -> Any:
    if container is None:
        return None
    items = _external_ids(container, where)
    record.dropped_keys += sum(1 for key in container if key != "external-id")
    return {"external-id": [_external_id(record, item, f"{where}.external-id[{i}]") for i, item in enumerate(items)]}


def _orcid_member(record: _Record, member: Any, where: str) -> Any:
    if member is None:
        return None
    path = member.get("path") if isinstance(member, dict) else None
    if not (isinstance(path, str) and BARE_ID_RE.fullmatch(path)):
        raise ProjectionRefusal([f"{where}: an ORCID-iD member has no iD-shaped path"])
    record.dropped_keys += sum(1 for key in member if key not in ("uri", "path", "host"))
    shown = record.holder if path == record.holder else SENTINEL  # 06 C-1 and 07 D-3: other iDs become the sentinel
    return {"uri": ORCID_URI + shown, "path": shown, "host": ORCID_HOST}


def _client_member(record: _Record, member: Any, where: str) -> Any:
    if member is None:
        return None
    if not isinstance(member, dict):
        raise ProjectionRefusal([f"{where}: a client member is not an object"])
    key = member.get("path")
    record.dropped_keys += sum(1 for name in member if name not in ("uri", "path", "host"))
    return {
        "uri": record.token("client-uri", member.get("uri")),
        "path": record.token("client-id", key),
        "host": ORCID_HOST if member.get("host") == ORCID_HOST else record.token("client-host", member.get("host")),
    }


def _named_value(record: _Record, node: Any, kind: str) -> Any:
    if node is None:
        return None
    return {"value": record.token(kind, node.get("value") if isinstance(node, dict) else node)}


def _source(record: _Record, source: Any, where: str) -> Any:
    if source is None:
        return None
    if not isinstance(source, dict):
        raise ProjectionRefusal([f"{where}: source is not an object"])
    out: dict = {}
    for key in source:
        if key in ("source-orcid", "assertion-origin-orcid"):
            out[key] = _orcid_member(record, source[key], f"{where}.{key}")
        elif key in ("source-client-id", "assertion-origin-client-id"):
            out[key] = _client_member(record, source[key], f"{where}.{key}")
        elif key in ("source-name", "assertion-origin-name"):
            out[key] = _named_value(record, source[key], key)
        else:
            record.dropped_keys += 1
    return out


def _title(record: _Record, title: Any) -> Any:
    if title is None:
        return None
    if not isinstance(title, dict):
        return {"title": {"value": record.token("title", title)}}
    out: dict = {}
    for key in title:
        if key in TITLE_KEYS:
            node = title[key]
            if node is None:
                out[key] = None
            else:
                inner = {"value": record.token("title", node.get("value") if isinstance(node, dict) else node)}
                if isinstance(node, dict) and "language-code" in node:
                    inner["language-code"] = record.token("language-code", node["language-code"])
                out[key] = inner
        else:
            record.dropped_keys += 1
    return out


def _publication_date(record: _Record, node: Any, where: str) -> Any:
    if node is None:
        return None
    if not isinstance(node, dict):
        raise ProjectionRefusal([f"{where}: publication-date is not an object"])
    year = node.get("year")
    out_year = None
    if isinstance(year, dict):
        value = year.get("value")
        if value is None:
            out_year = {"value": None}  # a null year stays null, never a token (4K-C-DSE-2, review finding 3b)
        else:
            out_year = {"value": value if isinstance(value, str) and YEAR_RE.fullmatch(value) else record.token("year", value)}
    elif year is not None:
        out_year = {"value": record.token("year", year)}
    return {"year": out_year, "month": None, "day": None}


def _work_summary(record: _Record, summary: dict, where: str) -> dict:
    if "put-code" not in summary or not _is_int(summary["put-code"]):
        raise ProjectionRefusal([f"{where}: put-code is absent or not an integer"])
    if summary.get("visibility") != ALLOWED_VISIBILITY:
        raise ProjectionRefusal([f"{where}: the visibility is not public"])
    n = record.ordinal("put-code", summary["put-code"])
    out: dict = {}
    for key in summary:
        value = summary[key]
        if key == "put-code":
            out[key] = n
        elif key in ("created-date", "last-modified-date"):
            out[key] = _timestamp(record, value, f"{where}.{key}")
        elif key == "source":
            out[key] = _source(record, value, f"{where}.source")
        elif key == "title":
            out[key] = _title(record, value)
        elif key == "external-ids":
            out[key] = _external_ids_out(record, value, f"{where}.external-ids")
        elif key == "url":
            out[key] = _named_value(record, value, "url")
        elif key == "type":
            out[key] = value if isinstance(value, str) and VOCABULARY_RE.fullmatch(value) else record.token("work-type", value)
        elif key == "publication-date":
            out[key] = _publication_date(record, value, f"{where}.publication-date")
        elif key == "journal-title":
            out[key] = _named_value(record, value, "journal-title")
        elif key == "visibility":
            out[key] = value
        elif key == "path":
            out[key] = f"/{record.holder}/work/{n}"  # 07 D-3
        elif key == "display-index":
            out[key] = record.token("display-index", value)
        else:
            record.dropped_keys += 1
    return out


@dataclass
class Projection:
    document: dict
    sidecar_record: dict


def project_record(document: Any, holder: str, k: int, anchors: Iterable[str], cohort_ids: Iterable[str] = (),
                   tracked_ids: Iterable[str] = (), body_sha256: str = "", retrieval_date_utc: str = "") -> Projection:
    """Project ONE retrieved works summary. Raises ProjectionRefusal; never returns a partial projection."""
    anchors = frozenset(anchors)
    problems: list[str] = []
    if not (isinstance(holder, str) and BARE_ID_RE.fullmatch(holder) and base.mod11_2_valid(holder)):
        problems.append("the holder is not a checksum-valid normalized iD")
    if not (_is_int(k) and k >= 1):
        problems.append("the record ordinal k must be a positive integer")
    if not isinstance(document, dict):
        problems.append("the body is not a JSON object")
    if problems:
        raise ProjectionRefusal(problems)
    problems += sentinel_problems(cohort_ids, tracked_ids, holder)
    if document.get("path") != f"/{holder}/works":
        problems.append("the iD echo (path) does not name the holder")
    groups = document.get("group", [])
    if groups is None or not isinstance(groups, list):
        problems.append("group is neither absent nor a list")
    if problems:
        raise ProjectionRefusal(problems)
    problems += reserved_prefix_problems(document, anchors)
    if problems:
        raise ProjectionRefusal(problems)

    record = _Record(holder, k, anchors)
    out: dict = {}
    kept = dropped = kept_summaries = 0
    for key in document:
        if key == "last-modified-date":
            out[key] = _timestamp(record, document[key], key)
        elif key == "path":
            out[key] = f"/{holder}/works"
        elif key == "group":
            projected = []
            for g_index, group in enumerate(groups):
                where = f"group[{g_index}]"
                if not _is_anchor_group(group, anchors, where):
                    dropped += 1  # 04 A-4 item 5: a count only
                    continue
                kept += 1
                g_out: dict = {}
                for g_key in group:
                    if g_key == "last-modified-date":
                        g_out[g_key] = _timestamp(record, group[g_key], f"{where}.last-modified-date")
                    elif g_key == "external-ids":
                        g_out[g_key] = _external_ids_out(record, group[g_key], f"{where}.external-ids")
                    elif g_key == "work-summary":
                        summaries = group[g_key] or []
                        g_out[g_key] = [_work_summary(record, item, f"{where}.work-summary[{i}]") for i, item in enumerate(summaries)]
                        kept_summaries += len(summaries)
                    else:
                        record.dropped_keys += 1
                projected.append(g_out)
            out[key] = projected
        else:
            record.dropped_keys += 1
    sidecar_record = {
        "recordOrdinal": k,
        "holder": holder,
        "privateBodySha256": body_sha256,
        "retrievalDateUtc": retrieval_date_utc,
        "keptGroupCount": kept,
        "keptWorkSummaryCount": kept_summaries,
        "nonAnchorGroupCount": dropped,
        "droppedUndocumentedKeyCount": record.dropped_keys,
    }
    return Projection(out, sidecar_record)


def sidecar(order: dict, records: list[dict], anchors: Iterable[str], cohort_sha256: str) -> dict:
    """The fixture sidecar (06 C-1): the rule version, the order, the reserved prefix and the sentinel, and per record the
    private body SHA-256, the UTC retrieval date and the non-anchor count."""
    anchors = sorted(anchors)
    return {
        "ruleVersion": RULE_VERSION,
        "order": dict(order),
        "cohortSha256": cohort_sha256,
        "anchorDoiCount": len(anchors),
        "anchorDoiListSha256": _sha256("".join(f"{doi}\n" for doi in anchors).encode("utf-8")),
        "reservedPrefix": RESERVED_PREFIX,
        "malformedPrefix": MALFORMED_PREFIX,
        "tokenPrefix": TOKEN_PREFIX,
        "sentinel": SENTINEL,
        "records": records,
        "statements": [
            "orcid-anchor-projection-v1 under K-3c (a): an explicit reversal of the 4I no-raw-iD rule for this batch only.",
            "A DOI listing is not an identity, authorship or match decision.",
            "Provider-stated provenance is preserved as kinds only: no client ID, no name, and never another person's iD.",
        ],
    }


def encode(document: Any) -> bytes:
    return (json.dumps(document, sort_keys=False, indent=2, ensure_ascii=False) + "\n").encode("utf-8")


# ---------------------------------------------------------------------------------------------
# Human-run CLI (after an ISSUED batch has executed). Reads the private bodies; never run by tests on the real cache.
# ---------------------------------------------------------------------------------------------


def run(repo_root: Path, out_dir: Path) -> int:
    import capture_orcid_anchor_batch as cap
    import select_orcid_anchor_cohort as cohort

    batch_dir = repo_root / cap.BATCH_DIR_REL
    record_bytes = cap.pilot._regular_file_bytes(batch_dir / cap.BATCH_RECORD_NAME)
    if record_bytes is None:
        raise ProjectionRefusal(["the batch record is missing"])
    batch = json.loads(record_bytes.decode("utf-8"))
    try:
        selection = cohort.recompute_and_verify(repo_root)
    except (cohort.Refusal, base.Refusal) as exc:
        raise ProjectionRefusal([f"cohort: {reason}" for reason in exc.reasons])
    if batch.get("cohort", {}).get("sha256") != selection.cohort_sha256:
        raise ProjectionRefusal(["the batch record's cohort digest differs from the frozen cohort"])
    order_bytes = cap.pilot._regular_file_bytes(repo_root / cap.ORDER_PATH)
    order = {"path": cap.ORDER_PATH, "sha256": _sha256(order_bytes or b"")}
    if batch.get("order", {}).get("sha256") != order["sha256"]:
        raise ProjectionRefusal(["the batch record does not pin the current order"])
    tracked = tracked_sample_ids(repo_root)
    problems = sentinel_problems(selection.members, tracked)
    if problems:
        raise ProjectionRefusal(problems)
    date = str(batch.get("startedAt", ""))[:10]
    projections: list[tuple[int, Projection]] = []
    for pin in batch.get("bodyPins", []):
        k = int(pin["record"])
        body = cap.pilot._regular_file_bytes(batch_dir / pin["file"])
        if body is None or _sha256(body) != pin["sha256"]:
            raise ProjectionRefusal([f"record {k}: the stored body is missing or differs from its pin"])
        document = json.loads(body.decode("utf-8"))
        projections.append((k, project_record(document, selection.members[k - 1], k, selection.anchors, selection.members,
                                              tracked, _sha256(body), date)))
    if os.path.lexists(out_dir):
        raise ProjectionRefusal(["the output directory already exists; nothing is overwritten"])
    out_dir.mkdir(parents=True)
    for k, projection in projections:
        data = encode(projection.document)
        projection.sidecar_record["trackedCapExcluded"] = len(data) > MAX_TRACKED_BYTES
        if not projection.sidecar_record["trackedCapExcluded"]:
            (out_dir / f"record-{k:02d}.projection.json").write_bytes(data)
    (out_dir / "projection.sidecar.json").write_bytes(
        encode(sidecar(order, [p.sidecar_record for _, p in projections], selection.anchors, selection.cohort_sha256)))
    return EXIT_OK


def main(argv: Optional[list[str]] = None, *, repo_root: Optional[Path] = None) -> int:
    parser = argparse.ArgumentParser(description="orcid-anchor-projection-v1: project the private ORCID bodies (human-run).",
                                     allow_abbrev=False)
    parser.add_argument("--out", required=True, type=Path, help="a new directory outside datasets/cache/")
    try:
        args = parser.parse_args(argv)
    except SystemExit as exc:
        return EXIT_USAGE if exc.code else EXIT_OK
    root = repo_root or Path(__file__).resolve().parents[2]
    out = args.out if args.out.is_absolute() else root / args.out
    if "datasets/cache" in out.resolve().as_posix():
        print("REFUSED: the projection is never written into the ignored cache.", file=sys.stderr)
        return EXIT_REFUSED
    try:
        return run(root, out)
    except ProjectionRefusal as exc:
        print("REFUSED: nothing was written.", file=sys.stderr)
        for reason in exc.reasons:
            print(f"  - {reason}", file=sys.stderr)
        return EXIT_REFUSED


if __name__ == "__main__":
    sys.exit(main())
