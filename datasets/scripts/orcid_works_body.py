"""Phase 4I I1-DS item 5 (i) and (iii): classify one fully read ORCID public /works body. Pure functions; no I/O, no network.

Shared by capture_orcid_works_pilot.py (stop outcomes at capture time) and finalize_orcid_works_pilot.py (re-check of every stored
body). Authority: docs/agent-runs/phase-04/phase-4i/08-route-decision-and-i1-orders.md, I1-DS item 5, which REPLACES the interim
08 F-1 "lacks the top-level keys" ERROR_ENVELOPE rule.

Evidence labels (no cohort body has ever been retrieved, so nothing here is OBSERVED):
  DOCUMENTED-SHAPE  key names and shapes from the official ORCID v3.0 XSDs and read samples (phase-4i/06 Q5): the works container
                    keys last-modified-date, group and path; the iD echo path "/{iD}/works"; the visibility enumeration private,
                    limited, public, registered-only; the /record-only top-level keys of the official JSON read sample; the XML
                    error fields response-code and developer-message.
  DEFENSIVE         every rule for a shape no official source shows: the JSON form of the error envelope (only the XML form is
                    documented), any other top-level shape, a visibility value outside the enumeration, credential keys, and
                    person-section keys below the top level.

Classification order (07 section E-C C.2, items 5 to 10; BODY_OVER_CAP is decided by the capture before this is called):
  WRONG_MEDIA_TYPE, MALFORMED_JSON, NON_OBJECT_TOP_LEVEL, ERROR_ENVELOPE, ID_MISMATCH, FORBIDDEN_KEY, else OK_RECORDED.
"""
from __future__ import annotations

import json
import re
from typing import Any, Optional

MEDIA_TYPE = "application/vnd.orcid+json"
# The only media-type parameter accepted (DEFENSIVE): charset=utf-8, any case, optional. Anything else is WRONG_MEDIA_TYPE.
ALLOWED_MEDIA_PARAMETERS = {"charset": "utf-8"}

# ASCII digits only, and always used with fullmatch: Python's \d also matches non-ASCII digits and $ matches before a final
# newline, so neither is used for an iD (review 4I-I2 F11).
ORCID_PATH_RE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]")
WORKS_PATH_RE = re.compile(r"/([0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X])/works")

# DOCUMENTED-SHAPE: the /record-only top-level keys of the official JSON read sample record-full-3.0.json (phase-4i/06 Q5 (d)).
RECORD_ONLY_TOP_LEVEL_KEYS = frozenset({"orcid-identifier", "preferences", "history", "person", "activities-summary"})
# DEFENSIVE: person-section keys (03 section 5, "any person-section key") anywhere in the body. None occurs in a documented
# works summary; a works summary never carries the person envelope.
PERSON_SECTION_KEYS = frozenset({
    "person", "name", "other-names", "biography", "researcher-urls", "emails", "email", "addresses", "address", "keywords",
    "external-identifiers", "given-names", "family-name", "credit-name",
})
# DEFENSIVE: credential or token keys anywhere (compared in lower case).
CREDENTIAL_KEYS = frozenset({
    "access_token", "refresh_token", "id_token", "token", "client_secret", "password", "authorization", "cookie", "set-cookie",
    "api_key", "apikey", "bearer", "secret",
})
# DOCUMENTED-SHAPE: the visibility enumeration of common-3.0.xsd. Only "public" may appear in a stored body.
VISIBILITY_VALUES = ("private", "limited", "public", "registered-only")
ALLOWED_VISIBILITY = "public"
# DOCUMENTED-SHAPE for XML (error-3.0.xsd and the read sample error-3.0.xml); the JSON form is undocumented, so using the same
# names to recognise a JSON error is DEFENSIVE.
ERROR_FIELDS = ("response-code", "developer-message")
# The documented top-level keys of the works container (activities-3.0.xsd: last-modified-date 0..1, group 0..n, path).
WORKS_TOP_LEVEL_KEYS = ("last-modified-date", "group", "path")

MAX_DEPTH = 200

OK_RECORDED = "OK_RECORDED"
WRONG_MEDIA_TYPE = "WRONG_MEDIA_TYPE"
MALFORMED_JSON = "MALFORMED_JSON"
NON_OBJECT_TOP_LEVEL = "NON_OBJECT_TOP_LEVEL"
ERROR_ENVELOPE = "ERROR_ENVELOPE"
ID_MISMATCH = "ID_MISMATCH"
FORBIDDEN_KEY = "FORBIDDEN_KEY"
BODY_OUTCOMES = (WRONG_MEDIA_TYPE, MALFORMED_JSON, NON_OBJECT_TOP_LEVEL, ERROR_ENVELOPE, ID_MISMATCH, FORBIDDEN_KEY)


def media_type_ok(content_type: Any) -> bool:
    """True only for application/vnd.orcid+json, with at most the parameter charset=utf-8 (any case)."""
    if not isinstance(content_type, str):
        return False
    parts = [part.strip() for part in content_type.split(";")]
    if parts[0].lower() != MEDIA_TYPE:
        return False
    seen: set[str] = set()
    for parameter in parts[1:]:
        if "=" not in parameter:
            return False
        key, value = (item.strip().lower() for item in parameter.split("=", 1))
        value = value.strip('"')
        if key in seen or ALLOWED_MEDIA_PARAMETERS.get(key) != value:
            return False
        seen.add(key)
    return True


def _strict_object(pairs: list) -> dict:
    result: dict = {}
    for key, value in pairs:
        if key in result:
            raise ValueError("duplicate key")
        result[key] = value
    return result


def _no_constant(name: str) -> Any:
    raise ValueError("non-finite JSON constant")


def _check_text(node: Any, depth: int = 0) -> None:
    """Refuse lone surrogates in any key or string, and a nesting deeper than MAX_DEPTH."""
    if depth > MAX_DEPTH:
        raise RecursionError("nesting too deep")
    if isinstance(node, dict):
        for key, child in node.items():
            key.encode("utf-8")
            _check_text(child, depth + 1)
    elif isinstance(node, list):
        for child in node:
            _check_text(child, depth + 1)
    elif isinstance(node, str):
        node.encode("utf-8")


def parse_strict(body: bytes) -> Any:
    """Strict UTF-8 JSON: no BOM-less decoding errors, no duplicate keys, no NaN or Infinity, no lone surrogates."""
    document = json.loads(body.decode("utf-8"), object_pairs_hook=_strict_object, parse_constant=_no_constant)
    _check_text(document)
    return document


def forbidden_keys(document: dict) -> list[str]:
    """Return the sorted names of every forbidden key found (the names are schema vocabulary, never values)."""
    found: set[str] = set()
    for key in document:
        if key in RECORD_ONLY_TOP_LEVEL_KEYS:
            found.add(key)

    def walk(node: Any, depth: int) -> None:
        if depth > MAX_DEPTH:
            return
        if isinstance(node, dict):
            for key, child in node.items():
                if key in PERSON_SECTION_KEYS:
                    found.add(key)
                if key.lower() in CREDENTIAL_KEYS:
                    found.add(key)
                if key == "visibility" and child != ALLOWED_VISIBILITY:
                    found.add("visibility")
                walk(child, depth + 1)
        elif isinstance(node, list):
            for child in node:
                walk(child, depth + 1)

    walk(document, 0)
    return sorted(found)


def classify_body(body: bytes, content_type: Any, requested_id: str) -> dict:
    """Classify a 200 body that was read completely within the cap. Returns {"outcome", "detail", ...}.

    `requested_id` is the normalized requested iD, used in memory only; it is never placed in the result."""
    if not media_type_ok(content_type):
        return {"outcome": WRONG_MEDIA_TYPE, "detail": "the Content-Type is not application/vnd.orcid+json"}
    try:
        document = parse_strict(body)
    except (UnicodeError, ValueError, RecursionError) as exc:
        return {"outcome": MALFORMED_JSON, "detail": f"not strict UTF-8 JSON ({type(exc).__name__})"}
    if not isinstance(document, dict):
        return {"outcome": NON_OBJECT_TOP_LEVEL, "detail": "the top level is not a JSON object"}
    present_error_fields = [name for name in ERROR_FIELDS if name in document]
    if present_error_fields:
        return {"outcome": ERROR_ENVELOPE, "detail": "the documented error fields are present: " + ", ".join(present_error_fields),
                "label": "DEFENSIVE (the JSON error envelope is undocumented; the field names are the documented XML ones)"}
    path = document.get("path")
    match = WORKS_PATH_RE.fullmatch(path) if isinstance(path, str) else None
    group = document.get("group", [])
    if match is None or not (isinstance(group, list)):
        return {"outcome": ERROR_ENVELOPE, "detail": "not a valid works response: the path is not /{iD}/works or group is neither absent nor a list",
                "label": "DEFENSIVE (fail closed on an unknown shape)"}
    if match.group(1) != requested_id:
        return {"outcome": ID_MISMATCH, "detail": "the path echo names a different iD than the one requested"}
    offending = forbidden_keys(document)
    if offending:
        return {"outcome": FORBIDDEN_KEY, "detail": "a forbidden key or a non-public visibility is present", "offendingKeys": offending}
    return {
        "outcome": OK_RECORDED,
        "detail": "valid works response" + (" (empty works list)" if not group else ""),
        "emptyWorksList": not group,
        # A count only: an undocumented key name is not schema vocabulary and is never recorded (review 4I-I2 F12).
        "unexpectedTopLevelKeyCount": sum(1 for key in document if key not in WORKS_TOP_LEVEL_KEYS),
    }
