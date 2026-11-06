#!/usr/bin/env python3
"""Phase 4I I1-DS item 5: evaluate the stored ORCID /works bodies OFFLINE into the outside-Git listing record. Human-run, after
the capture; never part of any gate.

Evaluator for the entity-resolution policy modules/entity-resolution/policy/orcid-works-listing-v1.md (label
orcid-works-listing-v1, SHA-256 pinned in datasets/sampling-policy/orcid-works-pilot-v1.json). The policy is a PROPOSAL pending the
human's D-9 approval; this code implements its text as written, including the recommendations its section 13 says the text
implements (OC-1 to OC-8). It changes no behaviour beyond the text.

Reads ONLY this batch's retained artifacts in the ignored cache (the attempt marker, requests.jsonl, batch-record.json and the
stored bodies), the tracked policy, order and ER policy files, and the five pinned cohort inputs. Opens no socket.

Refusals (policy section 3), reported by rule number only, with no body content; on any refusal nothing is written:
  R-1  the ER policy file's SHA-256 differs from the pin, or the label differs
  R-2  the recomputed cohort digest differs from the ratified digest
  R-3  a slot's anchor DOI is not a fixed point of the DOI normalization
  R-4  a slot has no outcome or more than one, an OK_RECORDED slot lacks its stored body, a body's SHA-256 differs from its
       outside-Git pin in batch-record.json, or (dataset-engineer's stricter check) a stored body no longer classifies as
       OK_RECORDED under orcid_works_body.classify_body
  R-5  a listing path has a JSON type other than the one the policy states (DEFENSIVE; refuses the whole evaluation, OC-6)

Output: datasets/cache/orcid/orcid-works-pilot-2026-11-05-b1/listing-record.json, created exclusively, OUTSIDE GIT (07 section
E-C C.4). It holds per-slot outcomes, classes, qualifiers, name-free source classes, diagnostics, ONE filled report laid out as
policy section 8.2 states, C1 to C7 and the body pins. A refused evaluation writes nothing, so it has no filled report. It never holds a raw iD, an iD hash, a name, an ORCID-iD-valued provenance value, a title, URL, put-code, the value of
external-id-normalized, any DOI other than the anchor, or body text. Client path values are held there (outside Git) per policy
section 7.3. The console shows the same per-slot classes: it is the human's terminal, not Git.

Provider-stated provenance (policy section 7.3 and 9.1, approved under D-9; record 11 OC-5): for each listing item the source and
assertion-origin kinds, and where the provider states a client the source-client-id and assertion-origin-client-id path values
verbatim (outside Git only); an iD-shaped client path value is withheld as CLIENT_ID_WITHHELD_ID_SHAPED; a client member that is
not an object with a string path is recorded as NOT_AVAILABLE. No source-name, assertion-origin-name or ORCID-iD-valued provenance
value is ever recorded.

DOI normalization: a Python REIMPLEMENTATION of source-identifier-normalization-v1, namespace doi (modules/core
SourceIdentifierNormalization.normalize with TextNormalization.lexicalDoi), labelled as such (policy OC-8). The Scala source is
the reference; the policy's section 5.4 vectors are tested. Known reimplementation hazards handled here: the 512 limit counts
UTF-16 code units; wrapper matching folds ASCII letters only; whitespace and control characters follow Java's
Character.isWhitespace, isSpaceChar and isISOControl. Residual difference: NFC and lower-casing use Python's Unicode tables, not
the JDK's.

Exit codes: 0 the listing record was written; 2 usage; 4 refused (nothing written); 5 failed (nothing written).

Run:  python3 -B datasets/scripts/finalize_orcid_works_pilot.py --confirm-batch orcid-works-pilot-2026-11-05-b1
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import sys
import unicodedata
from pathlib import Path
from typing import Any, Optional

import capture_orcid_works_pilot as cap
import orcid_works_body as body_rules
import select_orcid_works_cohort as selector

EXIT_OK = 0
EXIT_USAGE = 2
EXIT_REFUSED = 4
EXIT_FAILED = 5

LABEL = "orcid-works-listing-v1"
NORMALIZATION_VERSION = "source-identifier-normalization-v1"
MAX_TOKEN_UTF16_UNITS = 512

# Policy section 4.3.
OWN, RELATED, UNSPECIFIED, UNDOCUMENTED = "OWN", "RELATED", "UNSPECIFIED", "UNDOCUMENTED"
RELATED_VALUES = ("part-of", "version-of", "funded-by")
# Policy section 6.1.
LISTED_AS_OWN_DOI = "LISTED_AS_OWN_DOI"
LISTED_ONLY_AS_RELATED_DOI = "LISTED_ONLY_AS_RELATED_DOI"
RETRIEVED_DOI_NOT_LISTED = "RETRIEVED_DOI_NOT_LISTED"
QUALIFIERS = (
    "EMPTY_WORKS_LIST", "ALSO_LISTED_AS_RELATED", "ANCHOR_RELATIONSHIP_UNSPECIFIED", "ANCHOR_RELATIONSHIP_UNDOCUMENTED",
    "ANCHOR_AT_GROUP_LEVEL", "ANCHOR_UNDER_OTHER_TYPE",
)
# Policy section 7.
CLIENT_SOURCED, RECORD_HOLDER_SOURCED, OTHER_ORCID_SOURCED, ABSENT, UNKNOWN, UNKNOWN_CLIENT = (
    "CLIENT_SOURCED", "RECORD_HOLDER_SOURCED", "OTHER_ORCID_SOURCED", "ABSENT", "UNKNOWN", "UNKNOWN_CLIENT")
# Policy section 7.3 (approved): client path values are recorded verbatim, outside Git only, when the client member is an object
# with a string path; otherwise NOT_AVAILABLE. An iD-shaped value (whole value, ASCII, final character a digit, X or x) is
# withheld and replaced by the marker; the kind and the client identification stay unchanged.
CLIENT_PATH_NOT_AVAILABLE = "NOT_AVAILABLE"
CLIENT_ID_WITHHELD_ID_SHAPED = "CLIENT_ID_WITHHELD_ID_SHAPED"
WITHHELD_ID_SHAPE_RE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9Xx]")
# ASCII digits only, always with fullmatch (review 4I-I2 F11): \d matches non-ASCII digits and $ matches before a final LF.
BARE_ID_RE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]")

# Policy section 8.2, layout of the filled report (exact): the 8.1 prefix once as the lead-in; then, for slots A and B in order,
# the per-class first sentence followed by the slot's qualifier names, if any; then 8.1 sentences 2 to 5 once. The prefix is never
# repeated and 8.1's first sentence never appears. A refused evaluation has no filled report.
REPORT_LEAD_IN = "ORCID public works listing (measurement-only, label `orcid-works-listing-v1`):"
# Policy section 8.1 sentences 2 to 5, with the interim closing clause of OC-1 (D-5a not yet decided).
SENTENCES_2_TO_5 = (
    "Where listed, the listing item's source is reported only as the provider-stated source class (from ORCID's source and "
    "assertion-origin fields), without names.",
    "This describes the content of that iD's public works list at retrieval time only; it does not state that the iD holder "
    "authored the work, that any DBLP or Crossref author is the iD holder, or that the link was verified or authenticated.",
    "Absence from the list does not indicate non-authorship (RETRIEVED_DOI_NOT_LISTED is UNRESOLVED, never CONFLICT).",
    # OC-1 decided (policy section 8.2): 8.1's closing clause is final, D-5a accepted (record 11).
    "Data source: ORCID Registry public data, used under the ORCID Terms of Use; ORCID does not endorse and is not affiliated with this project.",
)
FIRST_SENTENCES = {
    LISTED_AS_OWN_DOI: "For cohort slot {slot}, the ORCID Registry public works summary retrieved on {date} contained a work whose "
    "own DOI (a work-summary-level DOI external identifier with relationship `self`) equals the selected DOI under the policy's "
    "exact DOI normalization.",
    LISTED_ONLY_AS_RELATED_DOI: "For cohort slot {slot}, the ORCID Registry public works summary retrieved on {date} did not contain "
    "a work whose own DOI equals the selected DOI; the selected DOI appeared only as a related identifier (`part-of`, `version-of` "
    "or `funded-by`) of a listed work, which is not that work's own DOI.",
    RETRIEVED_DOI_NOT_LISTED: "For cohort slot {slot}, the ORCID Registry public works summary retrieved on {date} did not contain a "
    "work whose own DOI or documented related DOI equals the selected DOI under the policy's exact DOI normalization. This is "
    "UNRESOLVED, never CONFLICT.",
    "NOT_RETRIEVED": "For cohort slot {slot}, no ORCID public works summary was retrieved ({outcome}), so nothing is stated about its "
    "works list.",
}


class PolicyRefusal(Exception):
    def __init__(self, rule: str, detail: str = ""):
        super().__init__(rule)
        self.rule = rule
        self.detail = detail


class FinalizeFailure(Exception):
    pass


# ---------------------------------------------------------------------------------------------
# source-identifier-normalization-v1, namespace doi (REIMPLEMENTATION; the Scala source is the reference)
# ---------------------------------------------------------------------------------------------

DOI_WRAPPERS = ("https://doi.org/", "http://doi.org/", "https://dx.doi.org/", "http://dx.doi.org/", "doi:")
DOI_SHAPE_PREFIX = "10."


def is_text_normalization_whitespace(code_point: int) -> bool:
    """TextNormalization.isWhitespace: exactly the 25 code points of the Unicode White_Space property, as literals."""
    return (
        0x0009 <= code_point <= 0x000D or code_point in (0x0020, 0x0085, 0x00A0, 0x1680)
        or 0x2000 <= code_point <= 0x200A or code_point in (0x2028, 0x2029, 0x202F, 0x205F, 0x3000)
    )


def _java_is_whitespace(code_point: int) -> bool:
    """java.lang.Character.isWhitespace: space separators except U+00A0, U+2007 and U+202F, plus U+0009 to U+000D and U+001C to
    U+001F."""
    if 0x0009 <= code_point <= 0x000D or 0x001C <= code_point <= 0x001F:
        return True
    category = unicodedata.category(chr(code_point))
    return category in ("Zs", "Zl", "Zp") and code_point not in (0x00A0, 0x2007, 0x202F)


def _java_is_space_char(code_point: int) -> bool:
    return unicodedata.category(chr(code_point)) in ("Zs", "Zl", "Zp")


def _java_is_iso_control(code_point: int) -> bool:
    return code_point <= 0x001F or 0x007F <= code_point <= 0x009F


def _utf16_units(text: str) -> int:
    return sum(2 if ord(char) > 0xFFFF else 1 for char in text)


def _well_formed(text: str) -> bool:
    """Text.isWellFormed: no unpaired surrogate. A Python str holds a surrogate only as a lone code point (json joins pairs)."""
    return not any(0xD800 <= ord(char) <= 0xDFFF for char in text)


def is_token(text: str) -> bool:
    """Text.isToken: non-empty, at most 512 UTF-16 code units, well formed, no whitespace or control character."""
    return (
        bool(text) and _utf16_units(text) <= MAX_TOKEN_UTF16_UNITS and _well_formed(text)
        and not any(_java_is_whitespace(ord(char)) or _java_is_space_char(ord(char)) or _java_is_iso_control(ord(char)) for char in text)
    )


def _trim(text: str) -> str:
    start, end = 0, len(text)
    while start < end and is_text_normalization_whitespace(ord(text[start])):
        start += 1
    while end > start and is_text_normalization_whitespace(ord(text[end - 1])):
        end -= 1
    return text[start:end]


def _starts_with_ignoring_ascii_case(value: str, lower_prefix: str) -> bool:
    if len(value) < len(lower_prefix):
        return False
    for char, wanted in zip(value, lower_prefix):
        folded = chr(ord(char) + 32) if "A" <= char <= "Z" else char
        if folded != wanted:
            return False
    return True


def _has_doi_shape(normalized: str) -> bool:
    slash = normalized.find("/", len(DOI_SHAPE_PREFIX))
    return normalized.startswith(DOI_SHAPE_PREFIX) and slash > len(DOI_SHAPE_PREFIX) and slash < len(normalized) - 1


def normalize_doi(raw: Any) -> Optional[str]:
    """normalize(IdentifierNamespace.Doi, raw): the lexical DOI when it has the DOI shape and is a token, else None (undefined)."""
    if not isinstance(raw, str) or not _well_formed(raw):
        return None
    value = _trim(unicodedata.normalize("NFC", raw))
    if not is_token(value):
        return None
    wrapper = next((prefix for prefix in DOI_WRAPPERS if _starts_with_ignoring_ascii_case(value, prefix)), None)
    body = value[len(wrapper):] if wrapper else value
    normalized = unicodedata.normalize("NFC", body.lower())
    if not normalized or not _has_doi_shape(normalized):
        return None
    return normalized if is_token(normalized) else None


# ---------------------------------------------------------------------------------------------
# Policy sections 4, 6 and 7
# ---------------------------------------------------------------------------------------------


def _absent_null_or(value: Any, kind: type) -> bool:
    return value is None or isinstance(value, kind)


def relationship_class(external_id: dict) -> str:
    value = external_id.get("external-id-relationship")
    if value is None:
        return UNSPECIFIED
    if value == "self":
        return OWN
    if value in RELATED_VALUES:
        return RELATED
    return UNDOCUMENTED


def _external_ids(container: Any, where: str) -> list[dict]:
    """Return the external-id objects of an external-ids container, enforcing the section 4.1 types (R-5)."""
    if not _absent_null_or(container, dict):
        raise PolicyRefusal("R-5", f"{where}.external-ids")
    if container is None:
        return []
    items = container.get("external-id")
    if not _absent_null_or(items, list) or (items and any(not isinstance(item, dict) for item in items)):
        raise PolicyRefusal("R-5", f"{where}.external-ids.external-id")
    result = items or []
    for item in result:
        if "external-id-type" in item and not isinstance(item["external-id-type"], str):
            raise PolicyRefusal("R-5", "external-id-type")
        if "external-id-value" in item and not isinstance(item["external-id-value"], str):
            raise PolicyRefusal("R-5", "external-id-value")
        if not _absent_null_or(item.get("external-id-relationship"), str):
            raise PolicyRefusal("R-5", "external-id-relationship")
        if not _absent_null_or(item.get("external-id-normalized"), dict):
            raise PolicyRefusal("R-5", "external-id-normalized")
    return result


def _orcid_member_class(client: Any, orcid: Any, requested_id: str) -> str:
    """The section 7.1 table for one (client member, ORCID member) pair. UNKNOWN only for an anomaly."""
    client_absent = client is None
    orcid_absent = orcid is None
    if client_absent and orcid_absent:
        return ABSENT
    if isinstance(client, dict) and orcid_absent:
        return CLIENT_SOURCED
    if client_absent and isinstance(orcid, dict):
        path = orcid.get("path")
        if isinstance(path, str) and BARE_ID_RE.fullmatch(path):
            return RECORD_HOLDER_SOURCED if path == requested_id else OTHER_ORCID_SOURCED
    return UNKNOWN


def client_path_value(client: Any) -> Optional[str]:
    """Section 7.3: the client member's path verbatim (outside Git only), NOT_AVAILABLE, the withheld marker, or None when the
    provider states no client (the member is absent or null). Never interpreted and never used for a class."""
    if client is None:
        return None
    path = client.get("path") if isinstance(client, dict) else None
    if not isinstance(path, str):
        return CLIENT_PATH_NOT_AVAILABLE
    if WITHHELD_ID_SHAPE_RE.fullmatch(path):
        return CLIENT_ID_WITHHELD_ID_SHAPED
    return path


def source_classes(work_item: dict, requested_id: str) -> dict:
    """Section 7: source and assertion-origin kinds of one work item, and the client path values. No name is read, and no
    ORCID-iD-valued provenance field is recorded (an ORCID-iD-valued source is recorded as its kind only)."""
    source = work_item.get("source")
    if source is None:
        return {"sourceClass": ABSENT, "clientIdentification": None, "sourceClientPath": None,
                "assertionOriginClass": ABSENT, "assertionOriginImplied": True, "assertionOriginClientPath": None}
    if not isinstance(source, dict):
        return {"sourceClass": UNKNOWN, "clientIdentification": None, "sourceClientPath": None,
                "assertionOriginClass": UNKNOWN, "assertionOriginImplied": False, "assertionOriginClientPath": None}
    source_client = source.get("source-client-id")
    source_class = _orcid_member_class(source_client, source.get("source-orcid"), requested_id)
    origin_client, origin_orcid = source.get("assertion-origin-client-id"), source.get("assertion-origin-orcid")
    if origin_client is None and origin_orcid is None:
        # "If missing, source is the same as assertion origin": IMPLIED, with no client path value of its own.
        origin_class, implied, origin_path = source_class, True, None
    else:
        origin_class, implied = _orcid_member_class(origin_client, origin_orcid, requested_id), False
        origin_path = client_path_value(origin_client)
    return {
        "sourceClass": source_class,
        "clientIdentification": UNKNOWN_CLIENT if source_class == CLIENT_SOURCED else None,
        "sourceClientPath": client_path_value(source_client),
        "assertionOriginClass": origin_class,
        "assertionOriginImplied": implied,
        "assertionOriginClientPath": origin_path,
    }


def evaluate_slot(document: dict, requested_id: str, anchor: str) -> dict:
    """Sections 4 to 7 for one OK_RECORDED body. Raises PolicyRefusal("R-5") on a listing-path type anomaly."""
    # Policy section 4.1 (repaired): group is absent or a list; null is not a works response (the parser stops it as
    # ERROR_ENVELOPE), so a null group here is a type anomaly, R-5.
    if "group" in document and not isinstance(document["group"], list):
        raise PolicyRefusal("R-5", "group")
    groups = document.get("group", [])
    qualifiers: set[str] = set()
    diagnostics = {"workSummaryDoiTyped": {OWN: 0, RELATED: 0, UNSPECIFIED: 0, UNDOCUMENTED: 0}, "notNormalized": 0}
    work_items: list[dict] = []
    for g, group in enumerate(groups):
        if not isinstance(group, dict):
            raise PolicyRefusal("R-5", "group[g]")
        for external_id in _external_ids(group.get("external-ids"), "group[g]"):
            value_norm = normalize_doi(external_id.get("external-id-value"))
            if external_id.get("external-id-type") == "doi":
                if value_norm == anchor:
                    qualifiers.add("ANCHOR_AT_GROUP_LEVEL")
            elif value_norm == anchor:
                qualifiers.add("ANCHOR_UNDER_OTHER_TYPE")
        summaries = group.get("work-summary")
        if not _absent_null_or(summaries, list):
            raise PolicyRefusal("R-5", "group[g].work-summary")
        for s, item in enumerate(summaries or []):
            if not isinstance(item, dict):
                raise PolicyRefusal("R-5", "group[g].work-summary[s]")
            carriers: dict[str, list[dict]] = {OWN: [], RELATED: [], UNSPECIFIED: [], UNDOCUMENTED: []}
            normalizable_classes: set[str] = set()
            for external_id in _external_ids(item.get("external-ids"), "group[g].work-summary[s]"):
                value_norm = normalize_doi(external_id.get("external-id-value"))
                if external_id.get("external-id-type") == "doi":
                    rel = relationship_class(external_id)
                    diagnostics["workSummaryDoiTyped"][rel] += 1
                    if value_norm is None:
                        diagnostics["notNormalized"] += 1
                    else:
                        normalizable_classes.add(rel)
                    if value_norm == anchor:
                        carriers[rel].append(external_id)
                elif value_norm == anchor:
                    qualifiers.add("ANCHOR_UNDER_OTHER_TYPE")
            work_items.append({"item": item, "carriers": carriers, "normalizable": normalizable_classes})
    if not work_items:
        qualifiers.add("EMPTY_WORKS_LIST")
    if any(entry["carriers"][UNSPECIFIED] for entry in work_items):
        qualifiers.add("ANCHOR_RELATIONSHIP_UNSPECIFIED")
    if any(entry["carriers"][UNDOCUMENTED] for entry in work_items):
        qualifiers.add("ANCHOR_RELATIONSHIP_UNDOCUMENTED")
    own_items = [entry for entry in work_items if entry["carriers"][OWN]]
    related_items = [entry for entry in work_items if entry["carriers"][RELATED]]
    if own_items:
        listing_class, deciding, rel = LISTED_AS_OWN_DOI, own_items, OWN
        if related_items:
            qualifiers.add("ALSO_LISTED_AS_RELATED")
    elif related_items:
        listing_class, deciding, rel = LISTED_ONLY_AS_RELATED_DOI, related_items, RELATED
    else:
        listing_class, deciding, rel = RETRIEVED_DOI_NOT_LISTED, [], None
    listing_items = []
    for entry in deciding:
        classes = source_classes(entry["item"], requested_id)
        classes["anchorCarriers"] = [
            "NORMALIZED_PRESENT" if isinstance(carrier.get("external-id-normalized"), dict) else "NORMALIZED_ABSENT"
            for carrier in entry["carriers"][rel]
        ]
        listing_items.append(classes)
    c4 = {
        "hasWorkItem": bool(work_items),
        "workItems": len(work_items),
        "workItemsWithNormalizableOwnDoi": sum(1 for entry in work_items if OWN in entry["normalizable"]),
        "workItemsWithOnlyRelatedDois": sum(1 for entry in work_items if OWN not in entry["normalizable"] and RELATED in entry["normalizable"]),
    }
    return {
        "class": listing_class,
        "qualifiers": [name for name in QUALIFIERS if name in qualifiers],
        "listingItemCount": len(listing_items),
        "listingItems": listing_items,
        "diagnostics": diagnostics,
        "c4": c4,
    }


def slot_sentence(slot: str, listing_class: str, date: Optional[str], outcome: Optional[str], qualifiers: list[str]) -> str:
    """One slot's per-class first sentence, followed by its qualifier names, if any (names only, never prose)."""
    if listing_class.startswith("NOT_RETRIEVED"):
        first = FIRST_SENTENCES["NOT_RETRIEVED"].format(slot=slot, outcome=outcome)
    else:
        first = FIRST_SENTENCES[listing_class].format(slot=slot, date=date)
    return first + (" Qualifiers: " + ", ".join(qualifiers) + "." if qualifiers else "")


def filled_report(slots: list[dict]) -> str:
    """The single filled report of one evaluation, laid out exactly as policy section 8.2 states."""
    ordered = sorted(slots, key=lambda item: cap.SLOTS.index(item["slot"]))
    sentences = [slot_sentence(item["slot"], item["class"], item["retrievalDate"], item["outcome"], item["qualifiers"]) for item in ordered]
    return " ".join([REPORT_LEAD_IN] + sentences + list(SENTENCES_2_TO_5))


# ---------------------------------------------------------------------------------------------
# Reading the batch (R-4) and producing the record
# ---------------------------------------------------------------------------------------------


def _sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _load_json(path: Path) -> Any:
    data = cap._regular_file_bytes(path, 4 * 1024 * 1024)
    if data is None:
        return None, None
    try:
        return json.loads(data.decode("utf-8"), object_pairs_hook=cap._strict_object), data
    except (UnicodeDecodeError, ValueError):
        return None, data


def check_er_policy(repo_root: Path, policy: dict) -> str:
    """R-1."""
    pin = policy.get("er_policy") or {}
    data = cap._regular_file_bytes(repo_root / cap.ER_POLICY["path"])
    if (pin.get("label") != LABEL or pin.get("sha256") != cap.ER_POLICY["sha256"] or data is None
            or _sha256(data) != pin.get("sha256")):
        raise PolicyRefusal("R-1")
    return pin["sha256"]


def load_batch(repo_root: Path) -> dict:
    """R-4: one outcome per slot, consistent between requests.jsonl and batch-record.json; body pins verified."""
    batch_dir = repo_root / cap.BATCH_DIR_REL
    record, record_bytes = _load_json(batch_dir / cap.BATCH_RECORD_NAME)
    if not isinstance(record, dict) or record.get("batchId") != cap.BATCH_ID:
        raise PolicyRefusal("R-4", "batch-record.json is missing or not this batch's record")
    jsonl = cap._regular_file_bytes(batch_dir / cap.REQUESTS_NAME, cap.MAX_CUMULATIVE_BYTES)
    if jsonl is None or _sha256(jsonl) != (record.get("requestsJsonl") or {}).get("sha256"):
        raise PolicyRefusal("R-4", "requests.jsonl is missing or does not match its hash in the batch record")
    if cap._regular_file_bytes(batch_dir / cap.MARKER_NAME) is None:
        raise PolicyRefusal("R-4", "the attempt marker is missing")
    events: dict[str, list[dict]] = {slot: [] for slot in cap.SLOTS}
    for line in jsonl.decode("utf-8").splitlines():
        event = json.loads(line)
        if event.get("event") in ("outcome", "skip"):
            if event.get("slot") not in events:
                raise PolicyRefusal("R-4", "an event names an unknown slot")
            events[event["slot"]].append(event)
    slots_in_record = {item.get("slot"): item for item in record.get("slots") or []}
    pins = {item.get("slot"): item for item in record.get("bodyPins") or []}
    result: dict[str, dict] = {}
    for slot in cap.SLOTS:
        if len(events[slot]) != 1 or slot not in slots_in_record:
            raise PolicyRefusal("R-4", f"slot {slot} has no outcome or more than one")
        event = events[slot][0]
        entry = {"slot": slot, "event": event, "body": None}
        if event.get("outcome") == cap.OK_RECORDED:
            pin = pins.get(slot)
            data = cap._regular_file_bytes(batch_dir / f"slot-{slot}.body", cap.MAX_BODY_BYTES)
            if pin is None or data is None or _sha256(data) != pin.get("sha256") or _sha256(data) != event.get("rawBodySha256"):
                raise PolicyRefusal("R-4", f"slot {slot} is OK_RECORDED without a stored body matching its pin")
            entry["body"] = data
            entry["pin"] = pin
        result[slot] = entry
    return {"record": record, "record_sha256": _sha256(record_bytes), "slots": result}


def compute(repo_root: Path) -> dict:
    policy, policy_sha = cap.load_policy(repo_root)
    er_sha = check_er_policy(repo_root, policy)
    try:
        selection = selector.recompute_and_verify(repo_root)
    except selector.Refusal:
        raise PolicyRefusal("R-2")
    anchors = {}
    for slot in selection.slots:
        if normalize_doi(slot["anchor_doi"]) != slot["anchor_doi"]:
            raise PolicyRefusal("R-3")
        anchors[slot["slot"]] = slot["anchor_doi"]
    members = dict(zip(cap.SLOTS, selection.members))  # in memory only
    batch = load_batch(repo_root)
    per_slot = []
    for slot in cap.SLOTS:
        entry = batch["slots"][slot]
        event = entry["event"]
        outcome = event.get("outcome") or event.get("reason")
        date = (event.get("startedAt") or "")[:10] or None
        if entry["body"] is None:
            listing_class = f"NOT_RETRIEVED({outcome})"
            evaluation = {"class": listing_class, "qualifiers": [], "listingItemCount": 0, "listingItems": [], "diagnostics": None, "c4": None}
        else:
            verdict = body_rules.classify_body(entry["body"], event.get("contentType"), members[slot])
            if verdict["outcome"] != cap.OK_RECORDED:
                raise PolicyRefusal("R-4", f"slot {slot}'s stored body no longer classifies as OK_RECORDED")
            evaluation = evaluate_slot(body_rules.parse_strict(entry["body"]), members[slot], anchors[slot])
        per_slot.append({
            "slot": slot,
            "attempted": bool(event.get("attempted")),
            "outcome": outcome,
            "httpStatus": event.get("httpStatus"),
            "authenticationRefusal": bool(event.get("authenticationRefusal")),
            "retrievalDate": date,
            **evaluation,
            "bodyPin": entry.get("pin"),
        })
    accounting = batch["record"].get("accounting") or {}
    retrieved = [item for item in per_slot if item["outcome"] == cap.OK_RECORDED]
    figures = {
        "C1": {"attempted": accounting.get("attempted"), "n": cap.COHORT_SIZE, "skipped": accounting.get("skipped")},
        "C2": [{"slot": item["slot"], "outcome": item["outcome"], "httpStatus": item["httpStatus"]} for item in per_slot if item["attempted"]],
        "C3": {"retrieved": len(retrieved), "of_attempted": accounting.get("attempted")},
        "C4": [{"slot": item["slot"], **item["c4"]} for item in retrieved],
        "C5": [{"slot": item["slot"], "listedAsOwnDoi": f"{1 if item['class'] == LISTED_AS_OWN_DOI else 0} of 1"} for item in retrieved],
        "C6": [
            {"slot": item["slot"], "bySourceClass": _count(item["listingItems"], "sourceClass"),
             "byClientIdentification": _count(item["listingItems"], "clientIdentification"),
             "byAssertionOriginClass": _count(item["listingItems"], "assertionOriginClass")}
            for item in retrieved
        ],
        "C7": [{"slot": item["slot"], "class": item["class"], "qualifiers": item["qualifiers"]}
               for item in per_slot if item["class"].startswith("NOT_RETRIEVED") or item["class"] == RETRIEVED_DOI_NOT_LISTED],
    }
    problems = cap.accounting_problems({"n": cap.COHORT_SIZE, **{k: accounting.get(k) for k in ("ok_recorded", "stopped", "skipped", "attempted")}}) \
        if all(isinstance(accounting.get(k), int) for k in ("ok_recorded", "stopped", "skipped", "attempted")) else ["the batch record has no accounting"]
    if problems:
        raise FinalizeFailure("; ".join(problems))
    return {
        "recordType": "orcid-works-pilot-listing-record-v1",
        "label": LABEL,
        "erPolicySha256": er_sha,
        "normalizationVersion": NORMALIZATION_VERSION,
        "normalizationImplementation": "Python reimplementation (datasets/scripts/finalize_orcid_works_pilot.py); the Scala source in modules/core is the reference (policy OC-8)",
        "cohortSha256": selection.cohort_sha256,
        "batchRecordSha256": batch["record_sha256"],
        "policySha256": policy_sha,
        "accounting": accounting,
        "slots": per_slot,
        "filledReport": filled_report(per_slot),
        "figures": figures,
        "where": "outside Git only (07 section E-C C.4); a human-held per-iD result covered by D-5c",
    }


def _count(items: list[dict], key: str) -> dict:
    counts: dict[str, int] = {}
    for item in items:
        name = item.get(key) or "NONE"
        counts[name] = counts.get(name, 0) + 1
    return dict(sorted(counts.items()))


def main(argv: Optional[list[str]] = None, *, repo_root: Path = cap.vm.REPO_ROOT, out: Any = None) -> int:
    out = out or sys.stdout
    parser = argparse.ArgumentParser(description="Evaluate the stored ORCID works bodies into the outside-Git listing record.", allow_abbrev=False)
    parser.add_argument("--confirm-batch", metavar="BATCH_ID", required=False)
    try:
        args = parser.parse_args(argv)
    except SystemExit as exc:
        return EXIT_USAGE if exc.code else EXIT_OK
    if args.confirm_batch != cap.BATCH_ID:
        print(f"ERROR: --confirm-batch {cap.BATCH_ID} is required", file=sys.stderr)
        return EXIT_USAGE
    target = repo_root / cap.BATCH_DIR_REL / cap.LISTING_RECORD_NAME
    try:
        if os.path.lexists(target):
            raise PolicyRefusal("R-4", "the listing record already exists; nothing is overwritten")
        record = compute(repo_root)
    except PolicyRefusal as exc:
        print(f"REFUSED: {exc.rule}. Nothing was written.", file=sys.stderr)
        return EXIT_REFUSED
    except cap.Refusal as exc:
        print("REFUSED: the policy file does not equal the values fixed in the capture script. Nothing was written.", file=sys.stderr)
        return EXIT_REFUSED
    except FinalizeFailure as exc:
        print(f"FAILED: {exc}. Nothing was written.", file=sys.stderr)
        return EXIT_FAILED
    data = (json.dumps(record, sort_keys=True, indent=2, ensure_ascii=False) + "\n").encode("utf-8")
    cap._create_exclusive(target, data)
    print(f"listing record written outside Git: {cap.BATCH_DIR_REL}{cap.LISTING_RECORD_NAME} (sha256 {_sha256(data)})", file=out)
    print(cap.PER_SLOT_WARNING, file=out)
    for item in record["slots"]:
        qualifiers = f" [{', '.join(item['qualifiers'])}]" if item["qualifiers"] else ""
        print(f"  slot {item['slot']}: {item['class']}{qualifiers}", file=out)
    print(f"Git-safe by default (C.4): cohort {record['cohortSha256']}; batch record sha256 {record['batchRecordSha256']}; "
          "per-slot classes stay outside Git unless D-8 names them.", file=out)
    return EXIT_OK


if __name__ == "__main__":
    sys.exit(main())
