#!/usr/bin/env python3
"""Offline validator for datasets/dataset-manifest.yaml and datasets/samples/**.

This script reads local files only. It makes no network calls and writes nothing.

It reports two separate outcomes:

  Structural validity    Does the manifest obey its contract?
  Acquisition readiness  Do the facts in the manifest allow acquisition, per source?

Readiness is computed from the facts recorded in the manifest. It fails closed: a
malformed, absent, or unlinked fact blocks. A declared value that disagrees with the
computed value is a structural error, so a hand-written READY cannot pass while a
recorded prerequisite is open.

This is offline validation. It checks the shape and consistency of what the manifest
says. It cannot prove that what the manifest says is true, and it cannot detect a
fact deleted outright unless a constant here requires it. READY is therefore not
evidence of authorization. See datasets/schemas/manifest-schema.md.

Exit codes:
  0  structural PASS, and all four sources evaluated READY
  1  structural FAIL
  2  usage error, or the manifest file cannot be read
  3  structural PASS, and at least one source BLOCKED

Exit 3 is an expected outcome and is not a validation failure.

Run with Python's -B flag so that no bytecode is written:
  python3 -B datasets/scripts/validate_manifest.py [manifest-path]
"""
from __future__ import annotations

import argparse
import datetime
import hashlib
import json
import posixpath
import re
import sys
import xml.etree.ElementTree as ET
from xml.parsers import expat
from dataclasses import dataclass, field
from functools import lru_cache
from pathlib import Path
from typing import Any, Callable, Iterable, Optional

import yaml

# Work order 5A-DS-REDACT (records 877, 896): the stdlib-only, value-free rule that accepts a keyed redaction of a pinned
# sampling-policy file through its attestation. Imported, not copied, so the validator and the capture gate apply one rule.
import redact_venue_year_exclusions as redaction

EXIT_ALL_READY = 0
EXIT_STRUCTURAL_FAIL = 1
EXIT_USAGE = 2
EXIT_READINESS_BLOCKED = 3

REPO_ROOT = Path(__file__).resolve().parents[2]
DEFAULT_MANIFEST = REPO_ROOT / "datasets" / "dataset-manifest.yaml"
SAMPLES_PREFIX = "datasets/samples/"
FIXTURES_PREFIX = "datasets/samples/fixtures/"
SIDECAR_SCHEMA = "fixture-sidecar-v1"

REQUIRED_SOURCES = ("dblp", "openalex", "crossref", "orcid")
MODES = ("bulk_extract", "live_api")

# Project bounds for this stage, not instructor requirements. They are constants so
# that editing the manifest cannot relax them.
MAX_SYNTHETIC_RECORDS_PER_SOURCE = 20
MAX_BYTES_PER_SAMPLE_FILE = 64 * 1024
MAX_TOTAL_SAMPLE_BYTES = 512 * 1024
SAMPLE_LIMIT_AUTHORITY = "PROJECT_STAGE_BOUND_NOT_INSTRUCTOR_REQUIREMENT"

INHERITED = "INHERITED_PHASE_3A_NOT_REVERIFIED_IN_3B"
INHERITED_PATH_PREFIX = "docs/agent-runs/phase-03/phase-3a/"
EVIDENCE_PATH_PREFIX = "docs/agent-runs/"
# Phase 3A and 3B authorize no acquisition, so they cannot clear anything.
NON_AUTHORIZING_PREFIXES = (INHERITED_PATH_PREFIX, "docs/agent-runs/phase-03/phase-3b/")
DOCUMENTED_VERIFICATION = "RECORDED_DOCUMENTATION_READ"
# HTTP response metadata observed locally (headers only, no body). Narrow: see HTTP_METADATA_STATUS.
HTTP_METADATA_VERIFICATION = "RECORDED_HTTP_HEAD_OBSERVATION"
VERIFICATIONS = {
    INHERITED,
    "HUMAN_WORK_ORDER",
    "RECORDED_GATE_EVIDENCE",
    DOCUMENTED_VERIFICATION,
    HTTP_METADATA_VERIFICATION,
}
# What kind of thing an evidence record rests on. Kept apart on purpose: a supplied summary is
# not extracted page text, HTTP metadata is not a body, and none of them is a local file's bytes.
EVIDENCE_KINDS = {"SUPPLIED_SUMMARY", "EXTRACTED_PAGE_TEXT", "HTTP_METADATA", "LOCALLY_ACQUIRED_BYTES"}
DOCUMENTED_EVIDENCE_KINDS = {"SUPPLIED_SUMMARY", "EXTRACTED_PAGE_TEXT"}
# Who read a documentation source. An agent or tool is never recorded as a human.
READER_KEYS = {"kind", "identity", "read_by_claude", "read_by_human"}
READER_KINDS = {"human", "agent_tool"}

VALUE_KEYS = ("value", "value_bytes", "publisher_figure")
OBSERVED_CONTENT_KEYS = VALUE_KEYS + ("quote", "statement", "field")
UNKNOWN_STATUSES = {
    "UNVERIFIED",
    "UNRESOLVED",
    "PENDING_ACQUISITION",
    "PENDING_DECISION",
    "PENDING",
    "NONE_OBSERVED",
    "NOT_IMPLEMENTED",
    "OPEN",
    "RESOLVED_AT_ACQUISITION",
}
PLANNED_STATUSES = {"PROPOSED", "PROPOSED_PENDING_DECISION"}
# Downloader code exists, but nothing authorizes running it. Distinct from IMPLEMENTED,
# which a human sets only together with an execution authorization.
CODE_PRESENT_STATUS = "CODE_PRESENT_NOT_AUTHORIZED"
REASON_STATUSES = {"NOT_APPLICABLE", "NOT_PLANNED"}
# Two narrow statuses, each valid at exactly one place and cleared only through its own
# structural check. Neither is in EVIDENCE_CLEARED, ACQUISITION_CLEARED, or POLICY_CLEARED.
#   PROJECT_RISK_DECISION: a delegated project decision to proceed although no numeric provider
#     limit was found. Only item download_rate_limits of the DBLP bulk_extract route, LOCAL_CACHE.
#     It is not an observation and not a verified provider limit.
#   OBSERVED_HTTP_METADATA: HTTP HEAD response metadata for a fixed distribution URL. It is not
#     a body, a checksum, or downloaded bytes. Only the two DBLP DTD distribution routes.
PROJECT_RISK_STATUS = "PROJECT_RISK_DECISION"
HTTP_METADATA_STATUS = "OBSERVED_HTTP_METADATA"
RATE_ITEM = "download_rate_limits"
# The licensing-review requirement. It replaced the earlier requirement for the page text itself:
# a complete page capture is not required, a source-linked review with a short excerpt is.
LICENSING_ITEM = "dblp_licensing_review"
LICENSING_URL = "https://dblp.org/db/about/copyright.html"
LICENSING_EXCERPT = "is released under the CC0 1.0 Public Domain Dedication license."
RATE_PATH_RE = re.compile(r"^datasets\.dblp\.planned_acquisition_routes\.bulk_extract\.required_acquisition_evidence\[\d+\]$")
HTTP_PATH_RE = re.compile(r"^datasets\.dblp\.planned_acquisition_routes\.bulk_extract\.distribution_routes\[\d+\]$")
# Phase 4K (work order 4K-C-DSE-1 item 1; human order docs/agent-runs/phase-04/phase-4k/00-order.txt): DECIDED_BATCH_SCOPE_ONLY
# records a human decision taken for ONE bounded batch only. It is valid at exactly one place, the DEC-3 decision record, and
# needs evidence. It is in no cleared set, so it clears no readiness blocker: the decision still blocks the source exactly as
# PENDING did (_decision_blockers clears only DECIDED and, for DEC-1, APPROVED_CANDIDATE_SCOPE_ONLY).
DECISION_BATCH_SCOPE_STATUS = "DECIDED_BATCH_SCOPE_ONLY"
DECISION_BATCH_SCOPE_PATH_RE = re.compile(r"^human_decisions\.DEC-3-ORCID-SAMPLE-ROUTE$")
SPECIAL_STATUS_PATHS = {
    PROJECT_RISK_STATUS: RATE_PATH_RE,
    HTTP_METADATA_STATUS: HTTP_PATH_RE,
    DECISION_BATCH_SCOPE_STATUS: DECISION_BATCH_SCOPE_PATH_RE,
}
# The delegated decision cites this human supplementary work order by digest.
RATE_DECISION_EVIDENCE_PATH = "docs/agent-runs/phase-03/phase-3e-supplement/00-work-order.txt"
RATE_DECISION_EVIDENCE_SHA256 = "b6e893175b4361e22f78d7a136101b953ffdf49212ce889984dadbd6f4b896e7"
RATE_PROVIDER_STATE = "UNKNOWN_UNVERIFIED"
RATE_DESTINATION_PATH = "datasets/cache/dblp/2026-10-03/"
RATE_FIXED_URLS = (
    "https://drops.dagstuhl.de/storage/artifacts/dblp/xml/2026/dblp-2026-10-03.xml.gz",
    "https://drops.dagstuhl.de/storage/artifacts/dblp/xml/2026/dblp-2026-10-03.xml.gz.md5",
    "https://drops.dagstuhl.de/storage/artifacts/dblp/xml/2023/dblp-2023-06-28.dtd",
    "https://drops.dagstuhl.de/storage/artifacts/dblp/xml/2023/dblp-2023-06-28.dtd.md5",
)
# Caps as constants here, mirrored from the downloader's HARD_* constants (a test compares them).
RATE_MAX_HEAD = 4
RATE_MAX_GET = 4
RATE_BODY_CAP_BYTES = 1107094320
RATE_STAGE_MAX_REQUESTS = 8
RATE_MITIGATIONS = {
    "fixed_urls_only": True,
    "allowed_host": "drops.dagstuhl.de",
    "max_head_requests": RATE_MAX_HEAD,
    "max_get_requests": RATE_MAX_GET,
    "http_response_body_cap_bytes": RATE_BODY_CAP_BYTES,
    "sequential_requests": True,
    "redirects": "REJECTED_NEVER_FOLLOWED",
    "automatic_retries": 0,
    "resume": False,
    "http_429": "RUN_FAILS_NO_RETRY_PARTIAL_EVIDENCE_KEPT",
}
RATE_RISK_FLAGS = (
    "verified_provider_limit",
    "means_no_limit_exists",
    "means_unlimited",
    "overrides_known_upstream_restriction",
)
RATE_SOURCE_KINDS = ("DBLP_ORG_PAGES_NOT_READ", "DROPS_RESPONSE_HEADERS", "SUPPLIED_PAGES_REPORT")
RATE_ITEM_KEYS = {
    "item",
    "status",
    "evidence",
    "provider_limit_state",
    "provider_limit_statement",
    "reviewed_sources",
    "decision",
    "risk_flags",
    "risk_statement",
    "mitigations",
}
HTTP_EVIDENCE_DIR = "docs/agent-runs/phase-03/phase-3e-supplement/head-check/"
HTTP_ROUTE_URLS = {
    "dblp-dtd": "https://drops.dagstuhl.de/storage/artifacts/dblp/xml/2023/dblp-2023-06-28.dtd",
    "dblp-dtd-md5-sidecar": "https://drops.dagstuhl.de/storage/artifacts/dblp/xml/2023/dblp-2023-06-28.dtd.md5",
}
HTTP_ROUTE_KEYS = {
    "route_id",
    "description",
    "status",
    "value",
    "proposed_url",
    "advisory_source",
    "prior_status",
    "evidence",
    "http_metadata",
}
HTTP_METADATA_KEYS = {
    "method",
    "url",
    "http_status",
    "observed_at_utc",
    "exit_code",
    "tool",
    "redirects_followed",
    "observed_headers",
    "absent_headers",
    "artifacts",
    "body_verified",
    "checksum_verified",
    "establishes",
    "does_not_establish",
}
# Delegated approvals must carry a machine-readable scope, and are cleared only inside it.
AUTHORIZATION_PREREQUISITES = ("SP-EXECUTION-PATH", "SP-ACQUISITION-WORK-ORDER", "SP-PERSONAL-DATA-POSITION")
SCOPE_KEYS = ("sources", "routes", "destination_kinds")
CLEARANCE_STATUSES = {"SATISFIED", "DECIDED", "APPROVED"}
EVIDENCED_STATUSES = CLEARANCE_STATUSES | {"APPROVED_CANDIDATE_SCOPE_ONLY"}
LOCAL_STATUSES = {"OBSERVED_LOCALLY", "COMPUTED_LOCALLY"}
KNOWN_STATUSES = (
    UNKNOWN_STATUSES
    | PLANNED_STATUSES
    | REASON_STATUSES
    | EVIDENCED_STATUSES
    | LOCAL_STATUSES
    | {
        "OBSERVED_INHERITED",
        "OBSERVED_DOCUMENTED",
        "IMPLEMENTED",
        "SPEC_STATEMENT",
        CODE_PRESENT_STATUS,
        PROJECT_RISK_STATUS,
        HTTP_METADATA_STATUS,
        DECISION_BATCH_SCOPE_STATUS,
    }
)
# Statuses that clear a required fact.
EVIDENCE_CLEARED = {"OBSERVED_INHERITED", "OBSERVED_DOCUMENTED", "OBSERVED_LOCALLY"}
# A fact that can only be learned during acquisition does not block READY, but it
# stays unknown: RESOLVED_AT_ACQUISITION cannot carry a value.
ACQUISITION_CLEARED = EVIDENCE_CLEARED | {"RESOLVED_AT_ACQUISITION"}
ACQUISITION_RESOLVED_ITEMS = {
    "anonymous_payload_get",
    "anonymous_emr_access_to_bucket",
    "old_object_version_reader_access",
    "release_identifiable_after_replacement",
    "keyless_daily_budget",
    "single_get_separate_limit",
    "anonymous_figshare_download",
}
# Statuses that clear a required policy choice, such as a subset rule or limits.
POLICY_CLEARED = {"DECIDED"}
DRY_RUN_SCRIPTS = {"datasets/scripts/plan_acquisition.py", "datasets/scripts/validate_manifest.py"}
RETRIEVAL_SCRIPT_PREFIX = "datasets/scripts/"
RETRIEVAL_SCRIPT_SUFFIXES = (".py",)

PLACEHOLDER = re.compile(r"^\s*(unknown|tbd|todo|n/?a|none|null|pending|unverified|\?+|-+)\s*$", re.I)
EMPTY_LIST_OK = {"locally_acquired_artifacts", "real_samples", "prerequisites", "decision_refs", "absent_headers"}
RELEASE_KEY = re.compile(r"release|snapshot", re.I)
# A date on one of these is when a record changed, not which release holds it.
SOURCE_TIME_KEYS = {
    "source_updated_at",
    "sourceUpdatedAt",
    "updated_date",
    "retrieved_at",
    "retrievedAt",
    "last_modified",
    "lastModified",
}
BULK_ONLY_FIELD_NAMES = {"fileUri", "fileSha256", "recordLocator"}
# An observation inside a proposal string has no evidence or date of its own.
PROPOSAL_OBSERVATION_RE = re.compile(r"\bobserved at\b|req/s|reads/day|\$\d", re.I)

MD5_RE = re.compile(r"^[0-9a-f]{32}$")
PREFIX_SAMPLE_KIND = "BOUNDED_SOURCE_ORDER_PREFIX_SAMPLE"
SHA256_RE = re.compile(r"^[0-9a-f]{64}$")
ETAG_RE = re.compile(r'^(W/)?"[^"]+"$')
DATE_RE = re.compile(r"^\d{4}-\d{2}-\d{2}$")
UTC_TIME_RE = re.compile(r"^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$")
RAW_PREFIX_RE = re.compile(r"^s3://\$\{RAW_BUCKET\}/[A-Za-z0-9_.=/${}-]+/$")
PLACEHOLDER_TOKEN_RE = re.compile(r"\$\{([^}]*)\}")
ALLOWED_PREFIX_TOKENS = {"RAW_BUCKET", "CAPTURE_BATCH_ID"}

ORCID_SHAPE_RE = re.compile(r"(?<![0-9A-Za-z-])\d{4}-\d{4}-\d{4}-\d{3}[\dX](?![0-9A-Za-z])")
DOI_RE = re.compile(r"10\.\d{4,9}/[^\s\"<>]+")
URL_HOST_RE = re.compile(r"https?://([^/\s\"<>]+)")
FIXTURE_ORCID_PREFIX = "9999-"
FIXTURE_DOI_PREFIX = "10.0000/sc-fixture."
FIXTURE_HOST_SUFFIX = ".invalid"
FIXTURE_NAME_PREFIX = "Fixture "
FIXTURE_RELEASE_RE = re.compile(r"^fixture-release-[a-z0-9-]+$")
FIXTURE_CAPTURE_PREFIX = "fixture-capture-"
FIXTURE_OPENALEX_PREFIX = "fixture-openalex:"
FIXTURE_DBLP_KEY_RE = re.compile(r"^fixture/synthetic/[a-z0-9-]+$")
BARE_OPENALEX_ID_RE = re.compile(r"(?<![:\w])[WAISVPCF]\d{4,}(?!\w)")
XML_SYNTHETIC_MARK = "classification=SYNTHETIC_FIXTURE counts_as_real_linkage=false"
# Any key containing "name" is treated as a name, so a new key cannot slip past.
NAME_KEY_RE = re.compile(r"name", re.I)
PERSON_STRING_KEYS = {"author", "authors", "editor", "family", "given"}
CAPTURE_ONLY_KEYS = {
    "captureBatchId",
    "endpointTemplate",
    "requestParams",
    "apiVersion",
    "retrievedAt",
    "httpStatus",
    "rawBodySha256",
    "rawBodyByteLength",
    "rawObjectUri",
}
ENVELOPE_KEYS = CAPTURE_ONLY_KEYS | {"sourceType", "fileUri", "fileSha256", "recordLocator"}
BANNED_FIXTURE_KEYS = {
    "abstract",
    "abstract_inverted_index",
    "address",
    "addresses",
    "biography",
    "email",
    "emails",
    "keywords",
    "researcher_urls",
}

# Each assignment field (spec lines 473-489) and where the manifest records it.
SPEC_FIELD_PATHS = {
    "name and purpose": ("name", "purpose"),
    "official source and documentation links": ("official_links.source", "official_links.documentation"),
    "license or reuse terms": ("license_or_reuse_terms.bulk_data_terms", "license_or_reuse_terms.api_service_terms"),
    "snapshot or retrieval date": ("documented_upstream_release.snapshot_date",),
    "retrieval command or script": ("planned_acquisition_routes",),
    "file format and compression": ("documented_upstream_release.file_format_and_compression",),
    "expected and observed size": ("documented_upstream_release.expected_source_size", "observed_downloaded_size"),
    "S3 raw prefix": ("planned_acquisition_routes",),
    "integrity record": (
        "integrity.published_source_metadata",
        "integrity.local_sha256",
        "integrity.etag_policy",
    ),
    "schema version": ("schema_version",),
    "selected subset rule": ("selected_subset_rule",),
    "incremental update strategy": ("incremental_update_strategy",),
    "linkage fields": ("linkage_fields",),
    "personal data and privacy": ("privacy",),
    "known omissions or limitations": ("known_limitations",),
    "validation commands": ("validation_commands",),
    "owning agent": ("owning_agent",),
}
OTHER_DATASET_PATHS = (
    "documented_upstream_release.release_id",
    "documented_upstream_release.partition_label",
    "license_or_reuse_terms.unresolved_questions",
    "locally_acquired_artifacts",
    "prerequisites",
    "acquisition_readiness.declared",
)
# Phase 3H: a separate LIVE_API batch is recorded under the optional top-level list api_capture_batches. It is its own
# record class: not a bulk release, not DBLP-derived, not DBLP acquisition traffic, and outside stage.authorized_limits.
API_BATCH_KEY = "api_capture_batches"
API_BATCH_ID_RE = re.compile(r"^api-pilot-\d{4}-\d{2}-\d{2}-b\d+$")
API_BATCH_STATES = ("PLANNED", "EXECUTED")
API_PROVIDER_HOSTS = {"openalex": "api.openalex.org", "crossref": "api.crossref.org"}
API_CEILINGS = {"max_get_attempts": 22, "max_body_bytes_per_request": 1048576, "max_cumulative_body_bytes": 23068672}
API_MIN_INTERVAL_SECONDS = 1.0
API_MAX_TIMEOUT_SECONDS = 300
API_FORBIDDEN_FIELDS = {
    "abstract", "abstract_inverted_index", "referenced_works", "related_works", "reference", "locations",
    "content_urls", "embedding", "embeddings", "link", "funder", "license", "full_text", "fulltext",
}
API_BATCH_KEYS = {
    "id", "mode", "batch_state", "order", "work_order", "policy", "input", "providers", "bounds", "orcid",
    "dblp_derived", "bulk_extract_batch", "counts_as_dblp_acquisition_traffic",
    "counts_against_stage_authorized_limits", "counts_as_real_linkage_yield", "statements", "batch_record", "note",
    "execution",
}
# Phase 3H stage B: the outcome of an EXECUTED batch. Phase 3I: REQUIRED on every EXECUTED batch (API_BATCH_EXECUTION_MISSING).
API_EXECUTION_KEYS = {
    "started_at", "finished_at", "consumed_state", "get_attempts", "cumulative_body_bytes", "providers",
    "script_sha256", "transport_sha256", "requests_jsonl_sha256", "body_bytes_unit", "note",
}
API_EXECUTION_PROVIDER_STATES = ("COMPLETE", "STOPPED")
API_EXECUTION_COUNT_KEYS = ("planned", "attempted", "ok_recorded", "no_match", "skipped")
# Minimized real samples cut from an EXECUTED LIVE_API batch (Phase 3H stage B). Not DBLP-derived, not bulk, not corpus-wide.
API_SAMPLE_KIND = "LIVE_API_MINIMIZED_RECORDS_SAMPLE"
API_SAMPLE_LABEL = "REAL_API_PILOT_MINIMIZED_SAMPLE"
API_SAMPLE_SIDECAR_SCHEMA = "api-pilot-sample-sidecar-v1"
API_SAMPLES_PREFIX = "datasets/samples/api-pilot/"
API_SAMPLE_MAX_RECORDS = 5
API_SAMPLE_MAX_BYTES = 128 * 1024
API_SAMPLE_DOI_KEYS = {"openalex": "doi", "crossref": "DOI"}
# The names the capture refused anywhere in a response, and the extra names refused at the top level of a work.
API_SAMPLE_FORBIDDEN_ANYWHERE = {
    "abstract", "abstract_inverted_index", "referenced_works", "related_works", "reference", "embedding",
    "embeddings", "full_text", "fulltext", "content_urls",
}
API_SAMPLE_FORBIDDEN_TOP = API_SAMPLE_FORBIDDEN_ANYWHERE | {"locations", "link", "funder", "license"}
# Provenance a DBLP-derived sample carries. An API sample may carry none of it.
API_SAMPLE_DBLP_KEYS = {
    "source_artifact_id", "sampler_sha256", "imported_v1_sampler_sha256", "bundle_path", "bundle_sha256",
    "subset_sha256", "measurement_sha256", "records_scanned", "selected_records",
}
# Fixture namespaces (datasets/samples/README.md) that no real API record can carry.
API_SAMPLE_FIXTURE_MARKERS = (
    FIXTURE_OPENALEX_PREFIX, FIXTURE_DOI_PREFIX, FIXTURE_CAPTURE_PREFIX, "fixture-release-", FIXTURE_HOST_SUFFIX,
    '"' + FIXTURE_NAME_PREFIX,
)
API_SAMPLE_DIGESTS = (
    "batch_record_sha256", "order_sha256", "policy_sha256", "script_sha256", "transport_sha256", "sample_sha256",
    "sidecar_sha256",
)
API_BATCH_FALSE_FLAGS = (
    "dblp_derived", "bulk_extract_batch", "counts_as_dblp_acquisition_traffic",
    "counts_against_stage_authorized_limits", "counts_as_real_linkage_yield",
)
DBLP_ORDER_PATH = "datasets/acquisition-orders/dblp-2026-10-03.yaml"

# Phase 3I: ONE public ORCID CSV-search lookup is recorded under the optional top-level list orcid_csv_lookups. It is its own record
# class: not an api_capture_batches entry (whose ORCID state stays BLOCKED with 0 attempts), not a bulk release, not DBLP-derived, not
# an authenticated identity and not a researcher-match verdict. Every rule is structural: none grants authorization.
ORCID_LOOKUP_KEY = "orcid_csv_lookups"
ORCID_LOOKUP_ID_RE = re.compile(r"^orcid-csv-\d{4}-\d{2}-\d{2}-b\d+$")
ORCID_LOOKUP_STATES = ("PLANNED", "EXECUTED")
ORCID_LOOKUP_ORCID = "0000-0002-3950-3209"
ORCID_LOOKUP_HOST = "pub.orcid.org"
ORCID_LOOKUP_PATH = "/v3.0/csv-search/"
ORCID_LOOKUP_PARAMS = {"q": f"orcid:{ORCID_LOOKUP_ORCID}", "rows": "1", "fl": "orcid,given-names,family-name"}
ORCID_LOOKUP_URL = f"https://{ORCID_LOOKUP_HOST}{ORCID_LOOKUP_PATH}?q=orcid:{ORCID_LOOKUP_ORCID}&rows=1&fl=orcid,given-names,family-name"
ORCID_LOOKUP_MAX_BODY_BYTES = 262144
ORCID_LOOKUP_HEADERS = {
    "Accept": "text/csv",
    "Accept-Encoding": "identity",
    "User-Agent": "ScholarChain-course-project-metadata-pilot/1 (non-commercial university course project)",
}
ORCID_LOOKUP_CREDENTIAL_WORDS = re.compile(r"authorization|cookie|token|api[-_]?key|secret|password|bearer|credential", re.I)
ORCID_LOOKUP_KEYS = {
    "id", "mode", "lookup_state", "source", "orcid_id", "order", "work_order", "policy", "input", "request", "bounds", "terms",
    "documentation_gaps", "dblp_derived", "bulk_extract_batch", "counts_as_dblp_acquisition_traffic",
    "counts_against_stage_authorized_limits", "counts_as_real_linkage_yield", "is_authenticated_identity",
    "is_researcher_match_verdict", "statements", "note", "batch_record", "execution",
}
ORCID_LOOKUP_FALSE_FLAGS = (
    "dblp_derived", "bulk_extract_batch", "counts_as_dblp_acquisition_traffic", "counts_against_stage_authorized_limits",
    "counts_as_real_linkage_yield", "is_authenticated_identity", "is_researcher_match_verdict",
)
ORCID_LOOKUP_OUTCOMES = (
    "OK_RECORDED", "NO_MATCH", "AMBIGUOUS_OR_UNEXPECTED_ID", "UNSUPPORTED_FORMAT", "HTTP_400", "HTTP_401", "HTTP_403", "HTTP_429",
    "HTTP_5XX", "HTTP_REDIRECT_NOT_FOLLOWED", "HTTP_UNEXPECTED_STATUS", "TIMEOUT", "NETWORK_ERROR", "BODY_LIMIT",
)
ORCID_LOOKUP_EXECUTION_KEYS = {
    "started_at", "finished_at", "consumed_state", "get_attempts", "body_bytes", "outcome", "script_sha256", "transport_sha256",
    "requests_jsonl_sha256", "raw_body_sha256", "raw_body_byte_length", "body_bytes_unit", "note",
    "http_status", "content_type", "format_observed",
}
# Phase 3I post-lookup registration: the ONE repository sample of the consumed ORCID CSV lookup. It is the exact response bytes,
# limited to the three selected public fields. Not an authenticated identity, not a researcher-match verdict, not DBLP-derived,
# not a bulk release, not linkage yield, and not representative.
ORCID_SAMPLE_KIND = "LIVE_API_ORCID_CSV_LOOKUP_SAMPLE"
ORCID_SAMPLE_LABEL = "REAL_ORCID_CSV_LOOKUP_SAMPLE"
ORCID_SAMPLE_SIDECAR_SCHEMA = "orcid-csv-lookup-sidecar-v1"
ORCID_SAMPLES_PREFIX = "datasets/samples/orcid-csv/"
ORCID_SAMPLE_HEADER = "orcid,given-names,family-name"
ORCID_SAMPLE_FIELDS = ("orcid", "given-names", "family-name")
ORCID_SAMPLE_DIGESTS = (
    "batch_record_sha256", "order_sha256", "policy_sha256", "script_sha256", "transport_sha256", "requests_jsonl_sha256",
    "sample_sha256", "sidecar_sha256", "raw_body_sha256",
)
# Work order 4K-POST-DSE-8 (human order docs/agent-runs/phase-04/phase-4k/15-order-post-run.txt): the tracked replay fixture
# orcid-anchor-projection-v1 of one record of the EXECUTED orcid-works-anchor batch, with the projection tool's sidecar (K-3c (a)).
# It holds anchor-DOI groups only, the redaction tokens, the other-iD sentinel and the raw holder iD; every non-anchor group is a
# per-record count only. One real_samples entry per projected record file; the entries share the one sidecar. Not an identity,
# authorship or match decision, not linkage yield, not representative, not DBLP-derived.
OP_SAMPLE_KIND = "LIVE_API_ORCID_ANCHOR_PROJECTION_SAMPLE"
OP_SAMPLE_LABEL = "REAL_ORCID_ANCHOR_PROJECTION_FIXTURE"
OP_SAMPLES_PREFIX = "datasets/samples/orcid-anchor/"
OP_SAMPLE_DIGESTS = (
    "batch_record_sha256", "order_sha256", "cohort_sha256", "anchor_doi_list_sha256", "projection_tool_sha256",
    "private_body_sha256", "sample_sha256", "sidecar_sha256",
)
OP_SAMPLE_COUNTS = ("sample_bytes", "sidecar_bytes", "kept_group_count", "kept_work_summary_count", "non_anchor_group_count")
OP_PROVENANCE_KEYS = set(OP_SAMPLE_DIGESTS) | set(OP_SAMPLE_COUNTS) | {
    "capture_batch_id", "rule_version", "decision", "record_ordinal", "retrieval_date", "license_spdx", "attribution", "not_measured",
}
OP_SAMPLE_FLAGS = ("synthetic", "representative", "counts_as_real_linkage", "counts_as_acquisition_traffic", "dblp_derived",
                   "is_authenticated_identity", "is_researcher_match_verdict")
OP_TIME_RE = re.compile(r"\d{1,2}:\d{2}")
# Phase 4F: verbatim raw DBLP XML records exported from the one bounded full-stream pass (policy dblp-raw-shape-pass-v1).
# One real_samples entry per part file; every entry names the shared sidecar and the shared declarations file. The
# kind-wide caps below are inside the unchanged hard caps (MAX_BYTES_PER_SAMPLE_FILE, MAX_TOTAL_SAMPLE_BYTES).
RAW_SAMPLE_KIND = "VERBATIM_RAW_XML_RECORDS_SAMPLE"
RAW_SAMPLE_LABEL = "REAL_DBLP_RAW_VERBATIM_SUBSET"
RAW_SAMPLE_SIDECAR_SCHEMA = "dblp-raw-subset-meta-v1"
RAW_SAMPLES_PREFIX = "datasets/samples/dblp-raw/"
RAW_SAMPLE_POLICY = "dblp-raw-shape-pass-v1"
RAW_SAMPLE_MAX_RECORDS = 40
RAW_SAMPLE_MAX_BYTES = 128 * 1024
RAW_DECLARATIONS_MAX_BYTES = 64 * 1024
RAW_DECLARATIONS_MAX_ENTITIES = 4096
RAW_DECLARATIONS_MAX_VALUE_CODE_POINTS = 16
RAW_DTD_DOI = "10.4230/dblp.xml.dtd.2023-06-28"
RAW_DBLP_TYPES = {"article", "inproceedings", "proceedings", "book", "incollection", "phdthesis", "mastersthesis", "www", "data", "person"}
RAW_SAMPLE_DIGESTS = (
    "file_sha256", "dtd_sha256", "declarations_sha256", "pass_measurement_sha256", "bundle_sha256", "part_sha256",
    "sidecar_sha256", "scanner_sha256", "exporter_sha256",
)
RAW_PART_SUFFIX = b"\n</dblp>\n"
RAW_ENTITY_RE = re.compile(r'<!ENTITY[ \t\r\n]+([A-Za-z_:][A-Za-z0-9._:-]*)[ \t\r\n]+"([^"<%]*)"[ \t\r\n]*>')
RAW_CHAR_REF_RE = re.compile(r"&#(?:([0-9]{1,8})|x([0-9A-Fa-f]{1,8}));")
# Phase 4G (H-CR-9, docs/agent-runs/phase-04/next-slice-4g/08-review-and-final-decisions.md): a new Crossref-only batch kind,
# recorded in api_capture_batches with batch_kind crossref-doi-cohort, with its OWN coded ceilings. The api-pilot kind (a batch
# without batch_kind), every existing ceiling, MAX_BYTES_PER_SAMPLE_FILE and MAX_TOTAL_SAMPLE_BYTES are unchanged. Every rule is
# structural: none grants authorization and none changes readiness. Editing the manifest cannot relax these values.
CR_BATCH_KIND = "crossref-doi-cohort"
CR_BATCH_ID_RE = re.compile(r"^crossref-doi-cohort-[0-9]{4}-[0-9]{2}-[0-9]{2}-b[0-9]+$")
CR_BATCH_STATES = ("ISSUED", "EXECUTED")
CR_HOST = "api.crossref.org"
CR_ENDPOINT_TEMPLATE = "https://api.crossref.org/works?filter=doi:{doi}&rows=1&select={select}"
CR_SELECT = (
    "DOI", "title", "container-title", "author", "issued", "type", "published-print", "published-online",
    "created", "deposited", "indexed", "member", "prefix", "publisher", "ISSN", "ISBN", "is-referenced-by-count",
)
CR_NOT_REQUESTED = ("subject", "reference", "funder", "license", "abstract", "link")
# The two registered inputs, in this order, with the manifest provenance key that records each file's SHA-256 and the decoding
# the cohort rule (06 section 3, cited by 08 H-CR-4) prescribes.
CR_INPUTS = (
    ("dblp-raw-verbatim-subset-v1", "part_sha256", "iso-8859-1"),
    ("dblp-real-prefix-subset-v2", "subset_sha256", "utf-8"),
)
CR_COHORT_EXCLUDED_DOI = "10.1145/3489517.3530546"
CR_COHORT_SIZE = 33
CR_COHORT_SHA256 = "98fda0e0f12e77678493131d1eb8e46d794d8a93684f643da7af26308270e673"
CR_DOI_URL_PREFIX = "https://doi.org/"
CR_EE_RE = re.compile(r"<ee(?:[ \t\r\n][^<>]*)?>([^<]*)</ee>")
CR_CEILINGS = {"max_dois": 33, "max_get_attempts": 33, "max_body_bytes_per_request": 262144, "max_cumulative_body_bytes": 4194304}
CR_MIN_INTERVAL_SECONDS = 5.0
CR_MAX_TIMEOUTS = {"connect_timeout_seconds": 15.0, "read_timeout_seconds": 30.0}
CR_DOI_COMPARISON = "doi_equals_request_ci"
CR_TRACKED_CAPS = {
    "max_bytes_per_file": 65536,
    "max_record_part_bytes_total": 114688,
    "max_sidecar_bytes_total": 49152,
    "max_total_bytes": 163840,
    "max_records": 33,
}
CR_CACHE_PREFIX = "datasets/cache/crossref/"
CR_BATCH_KEYS = {
    "id", "batch_kind", "mode", "source", "batch_state", "order", "work_order", "authority", "policy", "inputs", "cohort",
    "request", "bounds", "tracked_output", "cache_dir", "dblp_derived", "bulk_extract_batch", "counts_as_dblp_acquisition_traffic",
    "counts_against_stage_authorized_limits", "counts_as_real_linkage_yield", "statements", "note", "batch_record", "execution",
}
CR_EXECUTION_KEYS = {
    "started_at", "finished_at", "consumed_state", "run_state", "stop_reason", "get_attempts", "cumulative_body_bytes",
    "body_bytes_unit", "accounting", "script_sha256", "transport_sha256", "requests_jsonl_sha256", "attempt_marker_sha256", "note",
}
CR_RUN_STATES = ("COMPLETE", "STOPPED", "INTERRUPTED")
CR_PRECHECK_STOP = "CUMULATIVE_CAP_PRECHECK"
# Outcomes of an attempted request that stop the provider (08 H-CR-4, plus the human's clarification 1 in phase-4g/00).
CR_BODYLESS_STOPS = (
    "HTTP_STATUS_STOP", "TIMEOUT", "BODY_OVER_CAP", "FORBIDDEN_KEY", "CONNECTION_ERROR", "PROTOCOL_ERROR", "TRUNCATED_BODY",
    "INTERRUPTED", "INTERNAL_ERROR",
)
CR_BODY_STOPS = ("MULTIPLE_ITEMS", "DOI_MISMATCH", "MALFORMED_JSON", "INVALID_ENVELOPE", "MISSING_OR_NON_STRING_DOI")
CR_ATTEMPT_STOPS = CR_BODYLESS_STOPS + CR_BODY_STOPS
CR_STOP_REASONS = CR_ATTEMPT_STOPS + (CR_PRECHECK_STOP,)
# The accounting outcome of every attempted cohort DOI, as it appears on a provenance line.
CR_KEPT = "RECORD_KEPT"
CR_RECORD_OUTCOMES = (CR_KEPT, "RECORD_OVER_PART_CAP", "TRACKED_CAP_EXCLUDED")
CR_CONTINUE_OUTCOMES = CR_RECORD_OUTCOMES + ("NO_MATCH", "NOT_FOUND")
CR_PROVENANCE_OUTCOMES = CR_CONTINUE_OUTCOMES + CR_ATTEMPT_STOPS
CR_ACCOUNTING_KEYS = ("records_kept", "record_over_part_cap", "tracked_cap_excluded", "no_match", "not_found", "stopped", "skipped")
CR_ACCOUNTING_OF = {
    CR_KEPT: "records_kept", "RECORD_OVER_PART_CAP": "record_over_part_cap", "TRACKED_CAP_EXCLUDED": "tracked_cap_excluded",
    "NO_MATCH": "no_match", "NOT_FOUND": "not_found",
}
CR_PROVENANCE_FIELDS = ("doi", "outcome", "http_status", "retrieved_at", "raw_body_sha256", "raw_body_byte_length", "kept_line_sha256")
# Multi-part minimized samples cut from an EXECUTED crossref-doi-cohort batch. One real_samples entry per part file; every
# entry names the shared compact meta.json sidecar and the one provenance.jsonl.
CR_SAMPLE_KIND = "LIVE_API_CROSSREF_DOI_COHORT_SAMPLE"
CR_SAMPLE_LABEL = "REAL_CROSSREF_DOI_COHORT_MINIMIZED_SAMPLE"
CR_SAMPLE_SIDECAR_SCHEMA = "crossref-doi-cohort-meta-v1"
CR_SAMPLES_PREFIX = "datasets/samples/crossref-doi-cohort/"
CR_SAMPLE_DIGESTS = (
    "part_sha256", "sidecar_sha256", "provenance_sha256", "policy_sha256", "order_sha256", "script_sha256", "transport_sha256",
    "requests_jsonl_sha256",
)
CR_PART_RE = re.compile(r"^part-([0-9]{2})$")


def crossref_cohort_dois(raw_part: bytes, real_sample: bytes) -> list[str]:
    """The 33-DOI cohort rule of 06 section 3 (cited by 08 H-CR-4), as a pure function of the two registered input files.

    Every <ee> element (typed or untyped) whose text starts with https://doi.org/; the raw subset decoded as ISO-8859-1 and
    the real sample as UTF-8; the text after the prefix, lowercased; deduplicated; the already-answered DOI removed; sorted
    by code point. An <ee> text holding '&' (an entity or character reference) is refused, because its DOI would be ambiguous.
    """
    found: set[str] = set()
    for data, encoding in ((raw_part, CR_INPUTS[0][2]), (real_sample, CR_INPUTS[1][2])):
        text = data.decode(encoding)
        for match in CR_EE_RE.finditer(text):
            value = match.group(1)
            if value.startswith(CR_DOI_URL_PREFIX):
                if "&" in value:
                    raise ValueError("an <ee> DOI URL holds an entity or character reference")
                doi = value[len(CR_DOI_URL_PREFIX):].lower()
                if doi:
                    found.add(doi)
    found.discard(CR_COHORT_EXCLUDED_DOI)
    return sorted(found)


def crossref_cohort_text(dois: list[str]) -> bytes:
    """The hashed form of the cohort: the DOIs joined with LF, with a final LF, as UTF-8."""
    return ("\n".join(dois) + "\n").encode("utf-8")


CR_EARLIER_ORDERS = (
    DBLP_ORDER_PATH, "datasets/acquisition-orders/api-pilot-2026-11-02.yaml", "datasets/acquisition-orders/orcid-csv-2026-11-02.yaml",
)


def crossref_accounting_problems(accounting: dict, run_state: Any, stop: Any, attempts: Any, size: int) -> list[str]:
    """The 08 accounting identity and the stop rules, as a list of problems (empty when consistent).

    records kept + RECORD_OVER_PART_CAP + TRACKED_CAP_EXCLUDED + NO_MATCH + NOT_FOUND + STOPPED + skipped = the cohort size.
    STOPPED is 0 or 1. A cumulative-cap pre-check stop sends no request, so STOPPED is 0 and that DOI is skipped.
    """
    problems: list[str] = []
    total = sum(accounting[key] for key in CR_ACCOUNTING_KEYS)
    if total != size:
        problems.append(f"the accounting identity sums to {total}, not the cohort size {size}")
    stopped, skipped = accounting["stopped"], accounting["skipped"]
    if stopped not in (0, 1):
        problems.append("stopped is 0 or 1: at most one attempted request stops the provider")
    if type(attempts) is int and attempts != total - skipped:
        problems.append("get_attempts must equal kept + over-part-cap + tracked-cap-excluded + no-match + not-found + stopped")
    if run_state == "COMPLETE":
        if stop != "NONE" or stopped or skipped:
            problems.append("a COMPLETE run has stop_reason NONE, stopped 0 and skipped 0")
    elif run_state == "STOPPED":
        if stop == CR_PRECHECK_STOP:
            if stopped != 0 or skipped < 1:
                problems.append("a cumulative-cap pre-check stop sends no request: stopped 0 and at least one DOI skipped")
        elif stop in CR_ATTEMPT_STOPS and stop != "INTERRUPTED":
            if stopped != 1:
                problems.append(f"a run stopped by {stop} records exactly one STOPPED attempt")
        else:
            problems.append("a STOPPED run names its stop reason")
    elif run_state == "INTERRUPTED":
        if stop != "INTERRUPTED":
            problems.append("an INTERRUPTED run has stop_reason INTERRUPTED")
    return problems


# Phase 4I I1-DS item 6 (docs/agent-runs/phase-04/phase-4i/08-route-decision-and-i1-orders.md; D-7 as recommended in
# docs/agent-runs/phase-04/next-slice-4i/09): the orcid-works-pilot batch kind in api_capture_batches. Its manifest entry holds ONLY
# the 07 section E-C C.4 default items (B-1 and 06 C-4 on every tracked surface): the cohort SHA-256, the order and policy hashes,
# dates only, one batch-record hash, the fixed-vocabulary G2 closure status (D-8, human order 6), and at stage I6 the deletion
# confirmation. It never holds a per-request outcome, a raw iD, an iD hash, a name, a per-body hash, a time of day or any per-slot
# figure. Every rule is structural: none grants authorization, none changes readiness, and the api-pilot rules (including
# API_BATCH_ORCID_REQUESTED) and the ORCID CSV lookup rules (including ORCID_LOOKUP_SECOND_REQUEST) are not used or changed for
# this kind.
OW_BATCH_KIND = "orcid-works-pilot"
OW_BATCH_ID_RE = re.compile(r"^orcid-works-pilot-[0-9]{4}-[0-9]{2}-[0-9]{2}-b[0-9]+$")
OW_BATCH_STATES = ("PREPARED", "ISSUED", "EXECUTED")
OW_COHORT = {"sha256": "bf0020a7f9bb776156c81e81b94f19538f2ca465e036fb8afe10eb8f9410ddfe", "size": 2, "slot_order": ["A", "B"]}
OW_REQUEST = {
    "method": "GET",
    "host": "pub.orcid.org",
    "url_template": "https://pub.orcid.org/v3.0/{iD}/works",
    "accept": "application/vnd.orcid+json",
    "credentials": False,
    "cookies": False,
    "authenticated": False,
    "official_support": "UNCONFIRMED",
}
OW_BOUNDS = {
    "n": 2, "max_get_attempts": 2, "gets_per_slot": 1, "retries": 0, "concurrency": 1, "follow_redirects": False,
    "min_seconds_between_request_starts": 5.0, "connect_timeout_seconds": 15.0, "read_timeout_seconds": 30.0,
    "request_deadline_seconds": 60.0, "max_body_bytes_per_request": 1048576, "max_cumulative_body_bytes": 2097152,
}
OW_ER_POLICY = {
    "path": "modules/entity-resolution/policy/orcid-works-listing-v1.md",
    "sha256": "2e213e31ba6ba9d794c3507a3517ae60fe3bf7df133e2e80b4f5d3c60585951b",
    "label": "orcid-works-listing-v1",
}
OW_CACHE_PREFIX = "datasets/cache/orcid/"
# D-G2 and D-8 (docs/agent-runs/phase-04/phase-4i/11-human-decision-record.md): only the G2 closure status may enter Git, and
# G2-W closes only after the cohort retrieval's shape evidence is parsed, assessed and reviewed; G2-R stays open.
OW_CLOSURE_NOTE = ("The 4I execution order was run. G2-W closes only after a successful cohort retrieval has been parsed and assessed "
                   "against the required works shape and the evidence reviewed; G2-R stays open; G2 is reported as partially closed at most.")
OW_BATCH_KEYS = {
    "id", "batch_kind", "mode", "source", "batch_state", "order", "policy", "work_order", "authority", "er_policy", "cohort",
    "request", "bounds", "cache_dir", "dblp_derived", "bulk_extract_batch", "counts_as_dblp_acquisition_traffic",
    "counts_against_stage_authorized_limits", "counts_as_real_linkage_yield", "statements", "note", "execution", "batch_record",
    "deletion", "g2_status",
}
OW_EXECUTION_KEYS = {"date", "consumed_state", "closure_note"}
OW_DELETION_KEYS = {"date", "approver", "batch_record_sha256"}
# Human order 6 (docs/agent-runs/phase-04/phase-4i/15-order-6.txt; D-G2 and D-8 in 11-human-decision-record.md; the accepted
# disposition in 14-post-run-review-summary.md): the fixed-vocabulary G2 closure status, the one G2 fact D-8 admits to Git. Required on
# an EXECUTED entry and refused on PREPARED and ISSUED. G2-W closes only for the observed works-summary shape. This kind cannot close
# G2-R: that would need a separately authorized /record read. g2 is derived from the two and is never set independently.
OW_G2_KEYS = {"g2_w", "g2_r", "g2"}
OW_G2_W_VALUES = ("OPEN", "CLOSED_OBSERVED_SHAPE")
OW_G2_R_VALUES = ("OPEN",)
OW_G2_DERIVED = {("OPEN", "OPEN"): "OPEN", ("CLOSED_OBSERVED_SHAPE", "OPEN"): "PARTIALLY_CLOSED"}
# The only places a 64-hex value may sit in the entry: file pins and the cohort and batch-record hashes.
OW_HASH_PATHS = re.compile(r"\.(order|policy|work_order|authority|er_policy|cohort|batch_record)\.sha256$|\.deletion\.batch_record_sha256$")
# Review 4I-I2 F4: free prose cannot carry a per-request result. statements and note are fixed texts (note per state), the
# approver is a name pattern, and every other string is scanned: hex runs of 11 or more in either case, three-digit HTTP status
# codes, "slot A" or "slot B", times of day and durations.
OW_STATEMENTS = (
    "The human selected the anonymous production ORCID v3.0 public /works route (07-order-3). Official support for anonymous reads is unconfirmed, and the route is not authenticated.",
    "Live API captures, not a bulk release, and not DBLP-derived: only the two-iD cohort comes from five pinned tracked samples.",
    "Not representative and not a coverage, identity, match-rate or linkage-yield measurement.",
    "Every per-request and per-slot result stays outside Git (07 section E-C C.4) unless D-8 names it.",
    "Not counted in stage.authorized_limits or in any consumed order's ceilings, and neither is changed by this record.",
)
_OW_NOTE_TAIL = " Separate from the consumed Phase 3H batch and from the consumed Phase 3I CSV lookup, whose rules are unchanged."
OW_NOTES = {
    "PREPARED": "PREPARED: no request has been made." + _OW_NOTE_TAIL,
    "ISSUED": ("ISSUED by the human (order 4 and its decision record): no cohort request has been sent; the earlier non-cohort "
               "diagnostic is not part of this batch and is not a pilot observation." + _OW_NOTE_TAIL),
    "EXECUTED": ("EXECUTED and CONSUMED: per-request and per-slot results stay outside Git; only the G2 closure status may enter Git "
                 "(D-8), under D-G2." + _OW_NOTE_TAIL),
}
OW_APPROVER_RE = re.compile(r"[A-Za-z][A-Za-z .'-]{0,63}")
OW_HEX_RE = re.compile(r"(?<![0-9A-Fa-f])[0-9A-Fa-f]{11,}(?![0-9A-Fa-f])")
# Single-letter and ms units are case-sensitive (so "Phase 3H" is not a duration); unit words are case-insensitive.
OW_TIME_RE = re.compile(r"\d{1,2}:\d{2}|\b\d+(?:\.\d+)?\s*(?:ms|s|h|(?i:secs?|seconds?|mins?|minutes?|hrs?|hours?))\b")
OW_STATUS_RE = re.compile(r"(?<![0-9A-Za-z.-])[1-5][0-9]{2}(?![0-9A-Za-z])")
OW_SLOT_PROSE_RE = re.compile(r"(?i)\bslot\s*[ab]\b")
# Outcome, skipped-reason and listing-class vocabulary: a per-request or per-slot result, which never enters Git by default.
OW_RESULT_WORDS = re.compile(
    r"\b(OK_RECORDED|DNS_FAILED|CONNECT_FAILED|CONNECT_TIMEOUT|TLS_VERIFY_FAILED|INTERRUPTED|INTERNAL_ERROR|TIMEOUT|PROTOCOL_ERROR|"
    r"TRUNCATED_BODY|HTTP_STATUS_STOP|BODY_OVER_CAP|WRONG_MEDIA_TYPE|MALFORMED_JSON|NON_OBJECT_TOP_LEVEL|ERROR_ENVELOPE|"
    r"ID_MISMATCH|FORBIDDEN_KEY|CUMULATIVE_CAP_PRECHECK|INTERRUPTED_BEFORE_CONNECT|INTERNAL_ERROR_BEFORE_CONNECT|AFTER_STOP|"
    r"LISTED_AS_OWN_DOI|LISTED_ONLY_AS_RELATED_DOI|RETRIEVED_DOI_NOT_LISTED|NOT_RETRIEVED)\b"
)

# Phase 4K work order 4K-VAL-DSE-5 (human order docs/agent-runs/phase-04/phase-4k/07-order-docs-and-validator.txt item 3, under
# record 06 and the ratified DEC-3 scope of phase-4k/00-order.txt): the orcid-works-anchor batch kind in api_capture_batches. It is
# ONE fixed batch, so every value is coded here and the entry must repeat it exactly, as the 4I kind does. The order record is
# bound by path and sha256 (verified, as for every earlier kind), and, new for this kind, its executable fields are cross-checked
# against the same constants so a re-pinned order cannot silently change them. Admissible states now: DRAFT (not executable) and
# ISSUED (only with the human's issuance block, equal in the order, and the open documentation items resolved by a recorded
# documentation read or human ruling). Every rule is structural: none grants authorization, and source readiness is computed
# exactly as before. The 4I orcid-works-pilot rules above are unchanged and are not used for this kind.
# Work order 4K-POST-DSE-8 (human order docs/agent-runs/phase-04/phase-4k/15-order-post-run.txt): EXECUTED is now admissible, the
# executed and CONSUMED record form after the human's single run, mirroring the 4I EXECUTED form (execution date, consumed state,
# batch-record path and sha256). Unlike 4I, K-3c (a) lets the full batch accounting enter Git (the order's git_tracking), so the
# execution block also records the run state, the stop reason, which records were recorded, stopped and skipped, and the
# accounting identity, all in coded vocabulary and checked for consistency. The order itself stays ISSUED (as the 4I order did),
# and an EXECUTED entry keeps its issuance block. It is never executable again: the readiness section reports it CONSUMED.
OA_BATCH_KIND = "orcid-works-anchor"
OA_ORDER_ID = "orcid-works-anchor-2026-11-06"
OA_BATCH_ID = "orcid-works-anchor-2026-11-06-b1"
OA_BATCH_ID_RE = re.compile(r"^orcid-works-anchor-[0-9]{4}-[0-9]{2}-[0-9]{2}-b[0-9]+$")
OA_ORDER_PATH = "datasets/acquisition-orders/orcid-works-anchor-2026-11-06.yaml"
OA_ORDER_SCHEMA = "orcid-works-anchor-order-v1"
OA_BATCH_STATES = ("DRAFT", "ISSUED", "EXECUTED")
OA_CACHE_DIR = f"{OW_CACHE_PREFIX}{OA_BATCH_ID}/"
# 4K-POST-DSE-8: the EXECUTED record form. The vocabulary is the capture's (capture_orcid_works_pilot.Capture.run_state,
# STOP_PRECEDENCE and SKIP_REASONS, reused unchanged by capture_orcid_anchor_batch.py); a test checks the two stay equal.
OA_RUN_STATES = ("COMPLETE", "STOPPED", "ENDED_BY_SKIP", "INTERRUPTED_OR_FAILED")
OA_STOP_OUTCOMES = (
    "DNS_FAILED", "CONNECT_FAILED", "CONNECT_TIMEOUT", "TLS_VERIFY_FAILED", "INTERRUPTED", "INTERNAL_ERROR", "TIMEOUT",
    "PROTOCOL_ERROR", "TRUNCATED_BODY", "HTTP_STATUS_STOP", "BODY_OVER_CAP", "WRONG_MEDIA_TYPE", "MALFORMED_JSON",
    "NON_OBJECT_TOP_LEVEL", "ERROR_ENVELOPE", "ID_MISMATCH", "FORBIDDEN_KEY",
)
OA_SKIP_REASONS = ("CUMULATIVE_CAP_PRECHECK", "INTERRUPTED_BEFORE_CONNECT", "INTERNAL_ERROR_BEFORE_CONNECT", "AFTER_STOP")
OA_EXECUTION_KEYS = {"date", "consumed_state", "run_state", "ended_by", "records", "accounting", "human_report"}
OA_EXECUTION_RECORD_KEYS = {"ok_recorded", "stopped", "skipped"}
OA_ACCOUNTING_KEYS = ("n", "ok_recorded", "tracked_cap_excluded", "stopped", "skipped", "attempted")
OA_BATCH_RECORD_PATH = f"{OA_CACHE_DIR}batch-record.json"
# The only paths where an outcome or skip word may sit in an EXECUTED entry: the coded stop reason and skip reason.
OA_RESULT_PATHS = re.compile(r"\.execution\.(ended_by|records\.stopped\.outcome|records\.skipped\.reason)$")
# The human orders and decision record the order names (phase-4k/00, 03, 01), each by its recorded sha256.
OA_FIXED_REFS = {
    "authorization_evidence": {"path": "docs/agent-runs/phase-04/phase-4k/00-order.txt",
                               "sha256": "1a2d555ab6274a874e276688564621d037769e87cc963cf6180939996cf4bd55"},
    "preparation_order": {"path": "docs/agent-runs/phase-04/phase-4k/03-order-4k-0-acceptance-and-orcid-package.txt",
                          "sha256": "24e77c5a954091d43af00eca491c2d7be169fe54e6cfba2d372552569c45a7df"},
    "decision_record": {"path": "docs/agent-runs/phase-04/phase-4k/01-decisions-and-preconditions.md",
                        "sha256": "79927559d267440a510b04ece42c0dcb58f021482abdd27e6007d3789407a0bb"},
}
# K-3e (i): the frozen cohort of the 12 eligible iDs left after excluding both 4I pilot slots (select_orcid_anchor_cohort.py).
OA_COHORT = {"sha256": "bc2156e5d3c3b32584ec5d9fd61a49bc9103411dd56668c18facddbca4840f35", "size": 12,
             "rule_version": "orcid-anchor-cohort-v1"}
# Both 4I pilot slots (A and B), whose pair hashes, in the 4I serialization, to the ratified 4I cohort digest (phase-4i/11 D-10).
OA_PILOT_EXCLUSION = {"rule": "K-3e (i)", "size": 2, "pilot_pair_sha256": OW_COHORT["sha256"]}
OA_REQUEST = dict(OW_REQUEST)
# K-3a, scaled to N: 1 GET per iD, concurrency 1, 5.0 s spacing, timeouts 15.0, 30.0 and 60.0 s, 1 MiB per body, N x 1 MiB.
OA_BOUNDS = {
    "n": 12, "max_get_attempts": 12, "gets_per_record": 1, "retries": 0, "concurrency": 1, "follow_redirects": False,
    "pagination": False, "min_seconds_between_request_starts": 5.0, "connect_timeout_seconds": 15.0, "read_timeout_seconds": 30.0,
    "request_deadline_seconds": 60.0, "max_body_bytes_per_request": 1048576, "max_cumulative_body_bytes": 12582912,
}
# K-3c (a): the approved projection scope (project_orcid_anchor.py). The anchor list is the 29 normalized DOIs of the DOI-bearing
# accepted DBLP works of S1 and S2 (select_orcid_anchor_cohort.anchor_dois), sorted by code point, each followed by LF.
OA_PROJECTION = {
    "rule_version": "orcid-anchor-projection-v1",
    "decision": "K-3c (a)",
    "anchor_dois": 29,
    "anchor_doi_list_sha256": "4d1387f38e19dab6918a33bc739164cd27532969851533e988f857e85ab5c327",
    "reserved_doi_prefix": "10.0000/scholarchain-redacted-v1.",
    "sentinel": "0000-0000-0000-0001",
}
# The human's DEC-3 retention cutoff and notice trigger (phase-4k/01), worded exactly as the order's retention block.
OA_RETENTION = {
    "period": "until the earlier of the human's acceptance of the ORCID slice or 2026-11-30 23:59 America/Chicago",
    "cutoff": "2026-11-30 23:59 America/Chicago",
    "notice_trigger": "on notice of a visibility change or deactivation of a cohort iD's record, stop using the affected data and trigger deletion",
    "decided_by": "human",
}
# The order's open_documentation_items (phase-4k/05): D1, D2, D4, D5, D6 and D3, in the order's order. OPEN admits no resolution;
# DOCUMENTED (K-3f official reads recorded) and HUMAN_RULING (an explicit ruling to proceed, as with 4I D-10) each need a
# resolution record under docs/agent-runs/ by path and sha256. Only a resolved state lets the entry be ISSUED. No waiver is
# recorded by this rule: the tracked entry is OPEN.
OA_DOC_ITEMS = ["D1", "D2", "D4", "D5", "D6", "D3"]
OA_DOC_ITEMS_SOURCE = {"path": "docs/agent-runs/phase-04/phase-4k/05-documentation-questions-d1-d7.md",
                       "sha256": "4f59e918d6d9948cfcff03a3daa8af3627590dbe331133586b9c64e6aa1cc1da"}
OA_DOC_ITEMS_STATES = ("OPEN", "DOCUMENTED", "HUMAN_RULING")
OA_DOC_ITEMS_RULE = ("The order's open_documentation_items.issuance_rule: the order may be issued only after every item is documented "
                     "by a recorded K-3f official read, or after an explicit human ruling to proceed without them, as with 4I D-10.")
OA_DOC_ITEMS_KEYS = {"source", "items", "items_state", "rule", "resolution"}
OA_BATCH_KEYS = {
    "id", "batch_kind", "order_id", "mode", "source", "batch_state", "order", "work_order", "authorization_evidence",
    "preparation_order", "decision_record", "cohort", "excluded_pilot_slots", "request", "bounds", "projection", "retention",
    "open_documentation_items", "cache_dir", "dblp_derived", "bulk_extract_batch", "counts_as_dblp_acquisition_traffic",
    "counts_against_stage_authorized_limits", "counts_as_real_linkage_yield", "statements", "note", "issuance",
    "execution", "batch_record", "deletion",
}
OA_REQUIRED_KEYS = OA_BATCH_KEYS - {"issuance", "execution", "batch_record", "deletion"}
# Work order 4K-RET-DSE-11 (human order docs/agent-runs/phase-04/phase-4k/20-order-retention-close-and-j03-j04.txt item 1): an
# EXECUTED entry may carry the optional deletion block, the human's confirmation of the scoped deletion under the order's
# retention.deletion_step: the batch directory (cache_dir) and the listed private review copy (record phase-4k/19 section 3), and
# nothing else. It has the 4I I6 form and rules exactly (OW_DELETION_KEYS): a date only, the approver's name, and
# batch_record_sha256 equal to batch_record.sha256. The validator never reads the cache, so the block records the human's
# confirmation; it is not evidence of absence, and it changes neither the CONSUMED blocker nor source readiness.
OA_DELETION_KEYS = OW_DELETION_KEYS
OA_STATEMENTS = (
    "Anonymous production ORCID v3.0 public works-summary route (K-3a). Official support for anonymous reads is unconfirmed, and the route is not authenticated.",
    "Live API captures, not a bulk release, and not DBLP-derived: only the 12-iD cohort comes from five pinned tracked samples.",
    "Both 4I pilot iDs are excluded (K-3e (i)); nothing from the 4I batch is used, compared or referenced per record.",
    "Not representative and not a coverage, identity, match-rate or linkage-yield measurement.",
    "Not counted in stage.authorized_limits or in any consumed order's ceilings, and neither is changed by this record.",
    "This record grants nothing: only the human issues the order and runs the batch, and the capture's own gates decide execution.",
)
_OA_NOTE_TAIL = " Separate from the executed 4I pilot batch, the consumed Phase 3H batch and the consumed Phase 3I CSV lookup, whose rules are unchanged."
OA_NOTES = {
    "DRAFT": "DRAFT: the order is not issued, and no request has been made or authorized. Not executable." + _OA_NOTE_TAIL,
    "ISSUED": "ISSUED by the human: no request has been made. Live execution is the human's only." + _OA_NOTE_TAIL,
    "EXECUTED": ("EXECUTED and CONSUMED: the human ran the single execution, and no second run, resume, retry or continuation is "
                 "authorized. The raw bodies, request log, marker and batch record stay private in the ignored cache until the "
                 "retention cutoff." + _OA_NOTE_TAIL),
}
# 4K-RET-DSE-11: with a deletion block, the EXECUTED note must say the private files are gone, so it cannot keep saying they stay.
OA_DELETED_NOTE = ("EXECUTED and CONSUMED: the human ran the single execution, and no second run, resume, retry or continuation is "
                   "authorized. The batch directory and the listed private review copy were deleted from the ignored cache under the "
                   "human's scoped deletion order, as the deletion block records; no other deletion is recorded here." + _OA_NOTE_TAIL)
# The only places a 64-hex value may sit in the entry: file pins, the cohort, pilot-pair and anchor-list digests, and (EXECUTED)
# the batch-record hash, the human's post-run report and (4K-RET-DSE-11) the deletion block's copy of the batch-record hash.
OA_HASH_PATHS = re.compile(
    r"\.(order|work_order|authorization_evidence|preparation_order|decision_record|cohort|source|resolution|human_order"
    r"|batch_record|human_report)\.sha256$"
    r"|\.excluded_pilot_slots\.pilot_pair_sha256$|\.projection\.anchor_doi_list_sha256$|\.deletion\.batch_record_sha256$"
)
# The only strings that may carry a time of day: the retention cutoff and the period that repeats it.
OA_TIME_PATHS = re.compile(r"\.retention\.(cutoff|period)$")

# U4 option A2 (work order 94 under human order docs/agent-runs/phase-05/phase-5a/90-human-order-commit-obligation4-u4.txt,
# preparation phase): the api_capture_batches kind openalex-venue-year, with its own coded values (OVY_*). It is checked by its
# own rules; neither the api-pilot, Crossref nor ORCID rules are used for it. Every rule is structural and grants nothing. The
# states are DRAFT, ISSUED and EXECUTED; work order 5A-DSE-A2-R5 (human order record 358, D12 BD-4) defined the EXECUTED form,
# as 4K-POST-DSE-8 did for 4K.
# Rules: datasets/schemas/manifest-schema.md section "OpenAlex venue-year batches".
OVY_BATCH_KIND = "openalex-venue-year"
# Work order 5A-DSE-A2-R1 (human order 276 section 2): no batch is coded here. Each entry is its own batch: its id is
# <order id>-b<N>, its order file is datasets/acquisition-orders/<order id>.yaml and its cache directory is
# datasets/cache/openalex/<id>/, both derived from the entry's own ids. Ids and order ids are unique across entries, so two
# batches never share an order, a directory or a marker. Both patterns are applied with fullmatch.
# Work order 5A-DSE-A2-R5 (human order record 358, D13): the date must also be a real calendar date and the batch number a
# canonical positive integer (no leading zero, never 0), in the validator, the capture and the finalizer alike
# (ovy_order_id_ok, ovy_batch_order_id; the capture's batch_order_id and order_path_for apply the same rules).
OVY_ORDER_ID_RE = re.compile(r"openalex-venue-year-([0-9]{4})-([0-9]{2})-([0-9]{2})")
OVY_BATCH_ID_RE = re.compile(r"(openalex-venue-year-[0-9]{4}-[0-9]{2}-[0-9]{2})-b[1-9][0-9]*")
OVY_ORDER_DIR = "datasets/acquisition-orders/"
OVY_CACHE_ROOT = "datasets/cache/openalex/"
OVY_ORDER_SCHEMA = "openalex-venue-year-order-v1"
OVY_POLICY_PATH = "datasets/sampling-policy/openalex-venue-year-v1.json"
OVY_POLICY_VERSION = "openalex-venue-year-v1"
# Work order 5A-DSE-A2-R5 (D12 BD-4): EXECUTED is the consumed form, recorded by a reviewed manifest change; the order file
# itself stays ISSUED (its consumed state is derived, as for the earlier kinds).
OVY_BATCH_STATES = ("DRAFT", "ISSUED", "EXECUTED")


def ovy_order_id_ok(order_id: Any) -> bool:
    """An openalex-venue-year order id: the whole string is openalex-venue-year-YYYY-MM-DD and the date is a real calendar date."""
    match = OVY_ORDER_ID_RE.fullmatch(order_id) if isinstance(order_id, str) else None
    if not match:
        return False
    try:
        datetime.date(int(match.group(1)), int(match.group(2)), int(match.group(3)))
    except ValueError:
        return False
    return True


def ovy_batch_order_id(batch_id: Any) -> Optional[str]:
    """The order id of a batch id <order id>-b<N> (N a canonical positive integer, the date a real one); None otherwise."""
    match = OVY_BATCH_ID_RE.fullmatch(batch_id) if isinstance(batch_id, str) else None
    return match.group(1) if match and ovy_order_id_ok(match.group(1)) else None


def ovy_order_path(order_id: str) -> str:
    """The one order file an openalex-venue-year order id may name."""
    return f"{OVY_ORDER_DIR}{order_id}.yaml"


def ovy_cache_dir(batch_id: str) -> str:
    """The one cache directory an openalex-venue-year batch id may use."""
    return f"{OVY_CACHE_ROOT}{batch_id}/"


OVY_FIXED_REFS = {
    "work_order": {"path": "docs/agent-runs/phase-05/phase-5a/94-dataset-a2-preparation-order.txt",
                   "sha256": "be6805fa4e7789dd011fe8f69c7619a8ff67a9db8b17e716e46fc9a9c232b706"},
    "authorization_evidence": {"path": "docs/agent-runs/phase-05/phase-5a/90-human-order-commit-obligation4-u4.txt",
                               "sha256": "198d3ab0eb5d91c62e24df9d665c8e230be4288d862f67e9b04819130d7de9bd"},
    "proposal_record": {"path": "docs/agent-runs/phase-05/phase-5a/80-dataset-u4-expansion-proposal.md",
                        "sha256": "ad7d327af7ac79c7ff7e921aace4b939bc78199525d598ee30f61bd635ebad2b"},
}
OVY_SELECT = ["id", "doi", "title", "display_name", "type", "publication_year", "publication_date", "ids", "authorships",
              "primary_location", "primary_topic", "topics", "biblio", "created_date", "updated_date"]
OVY_REQUEST = {
    "method": "GET", "host": "api.openalex.org", "paths": ["/sources", "/works"], "api_key": False, "contact_address": False,
    "credentials": False, "follow_redirects": False, "corpus": "core", "select": OVY_SELECT,
}
# Record 80 A2 with the documented per_page maximum of 100 (record datasets/schemas/openalex-venue-year-documentation-read.md,
# OA-D3): at most 3 pages of 100 per stratum, so at most 90 list GETs; the confirmed plan fixes the exact number.
OVY_BOUNDS = {
    "stage_r_max_get_attempts": 6, "stage_f_max_list_get_attempts": 90, "stage_f_max_single_get_attempts": 10,
    "max_records": 9000, "max_body_bytes_per_request": 4194304, "stage_r_max_cumulative_body_bytes": 8388608,
    "stage_f_max_cumulative_body_bytes": 58720256, "min_seconds_between_request_starts": 1.0, "connect_timeout_seconds": 15.0,
    "read_timeout_seconds": 30.0, "request_deadline_seconds": 60.0, "retries": 0, "concurrency": 1, "max_credits_total": 112,
}
# Repair 5A-DSE-3 (record 110 findings 1 and 11): the credit plan and the seed are coded too, so the policy, the capture and
# the transport agree. Stage R 10 + 10 + 1 + 1 credits; Stage F 1 credit per list GET in either mode, 0 per single GET; the
# ceiling 22 + 90 * 1 + 10 * 0 = 112 = max_credits_total. The sample template takes the seed from selection.seed.
OVY_SEED = 20261108
OVY_STAGE_R_CREDITS = [10, 10, 1, 1]
OVY_STAGE_F_CREDITS = {"list": 1, "sample": 1, "single": 0}
OVY_USD_PER_CREDIT = 0.0001
OVY_STRATA = [1973, 1974, 1975, 1977, 1978, 1979, 1981, 1982, 1983, 1984, 1987, 1988, 1992, 1997, 1999, 2000, 2005, 2007, 2010,
              2013, 2014, 2015, 2018, 2019, 2020, 2021, 2022, 2023, 2024, 2025]
OVY_STRATUM_LIST_SHA256 = "d777ed72d819c443c18f0789c8b55efc1fc5fef0f7470c09e91a7c1b7a662374"
OVY_INPUT = {"private_artifact_id": "dblp-prefix-sample-v2-reserialized-100",
             "sha256": "f0e835bbf6cda506856fb2f66f00aaa97eb8f903e16ff381d9fb719b4cdeb41d",
             "stratum_count": 30, "stratum_list_sha256": OVY_STRATUM_LIST_SHA256}
OVY_SOURCE_PIN_STATES = ("PIN_NOT_CONFIRMED", "CONFIRMED")
OVY_SOURCE_ID_RE = re.compile(r"^S[0-9]{1,12}$")
OVY_DOC_ITEMS = ["OA-D1", "OA-D2", "OA-D3", "OA-D4", "OA-D5", "OA-D6", "OA-D7"]
OVY_ITEM_STATES = ("OPEN", "DOCUMENTED", "PARTIALLY_DOCUMENTED", "NOT_READ_OFF_DOCUMENTATION_HOST", "HUMAN_RULING")
OVY_ITEMS_STATES = ("OPEN", "DOCUMENTED", "HUMAN_RULING")
OVY_DOC_RECORD_PREFIX = "datasets/schemas/"
OVY_BATCH_KEYS = {
    "id", "batch_kind", "order_id", "mode", "source", "batch_state", "order", "policy", "work_order", "authorization_evidence",
    "proposal_record", "input", "request", "bounds", "source_pin", "open_documentation_items", "retention", "cache_dir",
    "dblp_derived", "bulk_extract_batch", "counts_as_dblp_acquisition_traffic", "counts_against_stage_authorized_limits",
    "counts_as_real_linkage_yield", "statements", "note", "issuance", "execution",
}
OVY_REQUIRED_KEYS = OVY_BATCH_KEYS - {"issuance", "execution"}
OVY_STATEMENTS = (
    "Live API captures from api.openalex.org, keyless, not a bulk release, and not DBLP-derived: only the 30 (venue, year) strata come from the private DBLP export.",
    "Stage R resolves sources and counts only and keeps no work record; Stage F runs only after the human confirms the pinned source IDs in writing.",
    "Not representative and not a coverage, match-rate or linkage-yield measurement.",
    "Not counted in stage.authorized_limits or in any consumed order's ceilings, and neither is changed by this record.",
    "This record grants nothing: only the human issues the order, and the capture's own gates decide execution.",
)
_OVY_NOTE_TAIL = " Separate from every earlier batch, whose rules are unchanged."
OVY_NOTES = {
    "DRAFT": "DRAFT: the order is not issued, and no request has been made or authorized. Not executable." + _OVY_NOTE_TAIL,
    "ISSUED": "ISSUED by the human: each stage runs at most once, and Stage F needs the confirmed source pin." + _OVY_NOTE_TAIL,
    "EXECUTED": ("EXECUTED and CONSUMED: Stage R ran once and stopped, so the batch ended without Stage F. No stage of it runs "
                 "again, and no retry, resume, continuation or second batch is authorized by it." + _OVY_NOTE_TAIL),
}
# Work order 5A-DSE-A2-R5 (D12 BD-4 and BD-2): the EXECUTED record. This form records a Stage R that ran and stopped, so the
# batch ended without Stage F (the order's rule); a batch whose two stages completed has its own form (OVY_COMPLETED_*, work
# order 5A-DSE-B2-REGISTER, below), and a Stage F that ran and stopped is not defined. Coded words,
# integers, UTC dates and file pins only. Credits are recorded per UTC date of the requests that incurred them (BD-2), with
# the capture-accounted credits (counted after a completed body read) and the header-stated credits (X-RateLimit-Credits-Used
# as soon as the headers arrived) kept apart: a billed request whose body read failed is in the second and not the first.
OVY_EXECUTION_KEYS = {"consumed_state", "run_report", "stage_r", "stage_f"}
OVY_EXECUTION_STAGE_R_KEYS = {"run_state", "ended_by", "get_attempts", "credits", "report"}
OVY_EXECUTION_CREDIT_KEYS = {"utc_date", "accounted", "header_stated"}
OVY_STAGE_R_STOPS = (
    "REDIRECT_STOP", "HTTP_STATUS_STOP", "WRONG_MEDIA_TYPE", "CONNECT_FAILED", "TRANSPORT_REFUSED", "PROTOCOL_ERROR", "TIMEOUT",
    "BODY_OVER_CAP", "CUMULATIVE_CAP", "CUMULATIVE_CAP_PRECHECK", "GET_CAP", "MALFORMED_JSON", "NON_OBJECT_TOP_LEVEL",
    "INVALID_ENVELOPE", "TOO_MANY_SOURCES", "CREDIT_HEADER_MISSING", "CREDIT_HEADER_UNPARSABLE", "CREDITS_OVER_PLAN",
    "CREDIT_CAP", "CREDIT_HEADROOM", "INTERNAL_ERROR", "PLAN_REFUSED",
)
OVY_STAGE_R_REPORT = "stage-r/stage-r-report.json"
# Work order 5A-DSE-B2-REGISTER (human order record 521 section 3; record 502 section 2): the COMPLETED execution form, for a
# batch whose Stage R and Stage F each ran once and completed and whose finalizer published the private outputs. It is told
# apart from the stopped-Stage-R form above by execution.stage_f: NOT_RUN there, a Stage F record (a mapping) here. Both are
# EXECUTED and CONSUMED; the stopped form's rules are unchanged. A Stage F that ran and stopped is not defined here. Coded
# words, integers, UTC dates and file pins only: the cache is never read, so every cache file's hash and counts are recorded,
# not verified; the tracked run reports and the human's pin confirmation are verified, and the confirmation's batch id,
# pinned source IDs, Stage R report sha256 and Stage F plan sha256 must equal the record's.
OVY_COMPLETED_STAGE_R_KEYS = {"run_state", "get_attempts", "credits", "report", "run_report"}
OVY_COMPLETED_STAGE_F_KEYS = {"run_state", "list_get_attempts", "single_get_attempts", "credits", "plan_sha256", "summary",
                              "publication"}
OVY_PUBLICATION_KEYS = {"state", "policy_version", "normalizer_version", "batch_record", "minimized", "provenance",
                        "distinct_records", "membership_sha256"}
OVY_PUBLISHED_FILE_KEYS = {"path", "sha256", "bytes", "lines"}
OVY_NORMALIZER_VERSION = "openalex-venue-year-minimize-v1"  # finalize_openalex_venue_year.NORMALIZER_VERSION
OVY_STAGE_F_SUMMARY = "stage-f/stage-f-summary.json"
OVY_BATCH_RECORD = "batch-record.json"
OVY_COMPLETED_NOTE = ("EXECUTED and CONSUMED: Stage R and Stage F each ran once and completed, and the finalizer published the "
                      "private outputs the execution record names. No stage of it runs again, and no retry, resume, continuation "
                      "or second batch is authorized by it." + _OVY_NOTE_TAIL)


def ovy_completed(batch: Any) -> bool:
    """An EXECUTED openalex-venue-year entry in the COMPLETED form: its execution.stage_f is a Stage F record, not NOT_RUN."""
    return (isinstance(batch, dict) and batch.get("batch_state") == "EXECUTED"
            and isinstance(batch.get("execution"), dict) and isinstance(batch["execution"].get("stage_f"), dict))


def ovy_credit_list_ok(credits: Any) -> bool:
    """D12 BD-2: a non-empty list, in ascending order of distinct real UTC dates, of {utc_date, accounted, header_stated} with
    non-negative integer credits."""
    if not (isinstance(credits, list) and credits):
        return False
    if not all(isinstance(item, dict) and set(item) == OVY_EXECUTION_CREDIT_KEYS
               and isinstance(item["utc_date"], str) and DATE_RE.match(item["utc_date"])
               and ovy_order_id_ok("openalex-venue-year-" + item["utc_date"])
               and all(type(item[key]) is int and item[key] >= 0 for key in ("accounted", "header_stated"))
               for item in credits):
        return False
    dates = [item["utc_date"] for item in credits]
    return dates == sorted(set(dates))


OVY_RETENTION_DELETION = "A separate human-approved step."
OVY_UNSET = "NOT_SET_BY_HUMAN"
# Repair 5A-DSE-4 (record 127 finding 7): the order names who runs the capture. An ISSUED order names exactly one of these;
# a DRAFT order may still hold the fixed not-chosen text.
OVY_EXECUTORS = ("human", "orchestrator")
OVY_EXECUTOR_NOT_CHOSEN = "NOT_CHOSEN: the human chooses human or orchestrator at issuance"

# U4 option A2: private derived artifacts. A file derived locally into the git-ignored cache (never tracked, never a registered
# sample) is registered here by path and sha256, so a batch or job may bind it. The validator never reads the cache: it checks
# the form of the hashes, and verifies only the tracked producer script, policy and authority records.
PRIVATE_DERIVED_KEY = "private_derived_artifacts"
PRIVATE_DERIVED_ID_RE = re.compile(r"^[a-z0-9][a-z0-9.-]{2,80}$")
PRIVATE_DERIVED_ROOT = "datasets/cache/derived/"
PRIVATE_DERIVED_KINDS = ("PRIVATE_DERIVED_EXPORT",)
PRIVATE_DERIVED_EVIDENCE_CLASSES = ("REAL_RESERIALIZED",)
PRIVATE_DERIVED_KEYS = {
    "id", "artifact_kind", "source", "evidence_class", "path", "sha256", "bytes", "records", "meta", "derived_from", "producer",
    "authority", "tracked", "registered_sample", "representative", "counts_as_real_linkage", "statements",
}
PRIVATE_DERIVED_FALSE_FLAGS = ("tracked", "registered_sample", "representative", "counts_as_real_linkage")

DESTINATION_KINDS = ("LOCAL_CACHE", "S3")
DEFAULT_DESTINATION_KIND = "S3"
LOCAL_CACHE_ROOT = "datasets/cache/"
LOCAL_SEGMENT_RE = re.compile(r"^[A-Za-z0-9_][A-Za-z0-9_.=-]*$")
# Optional route fields. None is needed for readiness, so a source without one is unchanged.
OPTIONAL_ROUTE_FIELDS = (
    "acquisition_destination",
    "proposed_first_execution_profile",
    "deferred_downstream_requirements",
)
DESTINATION_KEYS = {"kind", "path", "status", "next_step", "evidence"}
ACTIVE_ROUTE_FIELDS = (
    "mode",
    "status",
    "next_step",
    "decision_refs",
    "distribution_routes",
    "retrieval",
    "retrieval_date",
    "expected_transfer_size",
    "s3_raw_prefix",
    "selected_subset_rule",
    "proposed_limits",
    "prerequisites",
    "required_acquisition_evidence",
)
# Required type of every required section. A wrong type is a structural failure.
TOP_LEVEL_TYPES = {
    "manifest_schema_version": str,
    "manifest_scope": str,
    "stage": dict,
    "candidate_scope": dict,
    "human_decisions": dict,
    "shared_prerequisites": list,
    "sample_limits": dict,
    "synthetic_fixture_sidecar": str,
    "synthetic_fixtures": list,
    "real_samples": list,
    "datasets": dict,
}
TOP_LEVEL_FIELDS = tuple(TOP_LEVEL_TYPES)
NESTED_TOP_LEVEL_TYPES = {
    "stage.id": str,
    "stage.acquisition_execution": str,
    "stage.authorized_limits": dict,
    "candidate_scope.sources": list,
}
DATASET_TYPES = {
    "name": str,
    "purpose": str,
    "required": bool,
    "owning_agent": str,
    "official_links": dict,
    "official_links.source": list,
    "official_links.documentation": list,
    "license_or_reuse_terms": dict,
    "license_or_reuse_terms.notes_path": str,
    "license_or_reuse_terms.bulk_data_terms": list,
    "license_or_reuse_terms.api_service_terms": (list, dict),
    "license_or_reuse_terms.unresolved_questions": list,
    "documented_upstream_release": dict,
    "documented_upstream_release.release_label": str,
    "documented_upstream_release.partition_label": str,
    "integrity": dict,
    "integrity.etag_policy": str,
    "linkage_fields": list,
    "privacy": list,
    "known_limitations": list,
    "planned_acquisition_routes": dict,
    "locally_acquired_artifacts": list,
    "prerequisites": list,
    "acquisition_readiness": dict,
    "acquisition_readiness.declared": str,
    "validation_commands": list,
}
# Fields that must be status mappings, with the statuses each one allows.
FACT_STATUSES = EVIDENCE_CLEARED | {"UNVERIFIED"}
ACQUISITION_FACT_STATUSES = FACT_STATUSES | {"RESOLVED_AT_ACQUISITION"}
POLICY_STATUSES = {"PROPOSED", "PENDING_DECISION", "DECIDED"}
DATASET_STATUS_FIELDS = {
    "observed_downloaded_size": {"PENDING_ACQUISITION", "OBSERVED_LOCALLY"},
    "schema_version": ACQUISITION_FACT_STATUSES,
    "selected_subset_rule": POLICY_STATUSES,
    "incremental_update_strategy": POLICY_STATUSES,
    "documented_upstream_release.release_id": FACT_STATUSES,
    "documented_upstream_release.snapshot_date": FACT_STATUSES,
    "documented_upstream_release.file_format_and_compression": FACT_STATUSES,
    "documented_upstream_release.expected_source_size": FACT_STATUSES,
    "documented_upstream_release.record_count": FACT_STATUSES,
    "documented_upstream_release.cadence": FACT_STATUSES,
}
DATASET_KEYS = {
    "alternative_routes",
    "documented_upstream_release",
    "integrity",
    "known_limitations",
    "license_or_reuse_terms",
    "linkage_fields",
    "name",
    "observed_downloaded_size",
    "official_links",
    "owning_agent",
    "planned_acquisition_routes",
    "prerequisites",
    "privacy",
    "purpose",
    "required",
    "schema_version",
    "selected_subset_rule",
    "incremental_update_strategy",
    "acquisition_readiness",
    "locally_acquired_artifacts",
    "validation_commands",
}
NOT_PLANNED_ROUTE_KEYS = {"mode", "status", "reason"}
ROUTE_TYPES = {
    "mode": str,
    "status": str,
    "next_step": str,
    "decision_refs": list,
    "distribution_routes": list,
    "s3_raw_prefix": str,
    "prerequisites": list,
    "required_acquisition_evidence": list,
}
ROUTE_STATUS_FIELDS = {
    "retrieval": {"NOT_IMPLEMENTED", "IMPLEMENTED", CODE_PRESENT_STATUS},
    "retrieval_date": {"PENDING_ACQUISITION", "OBSERVED_LOCALLY"},
    "expected_transfer_size": ACQUISITION_FACT_STATUSES,
    "selected_subset_rule": POLICY_STATUSES,
    "proposed_limits": POLICY_STATUSES,
}
# Fields that must be cleared before readiness, and how each one clears.
DATASET_READINESS_FIELDS = {
    "schema_version": ACQUISITION_CLEARED,
    "selected_subset_rule": POLICY_CLEARED,
    "incremental_update_strategy": POLICY_CLEARED,
    "documented_upstream_release.release_id": EVIDENCE_CLEARED,
    "documented_upstream_release.snapshot_date": EVIDENCE_CLEARED,
    "documented_upstream_release.file_format_and_compression": EVIDENCE_CLEARED,
    "documented_upstream_release.expected_source_size": EVIDENCE_CLEARED,
}
ROUTE_READINESS_FIELDS = {
    "expected_transfer_size": ACQUISITION_CLEARED,
    "selected_subset_rule": POLICY_CLEARED,
    "proposed_limits": POLICY_CLEARED,
}
# Required records. Deleting one is a structural failure, so it cannot clear a blocker.
BUCKET_PREREQUISITE = "SP-RAW-BUCKET"
REQUIRED_SHARED_PREREQUISITES = (
    "SP-RAW-BUCKET",
    "SP-EXECUTION-PATH",
    "SP-ACQUISITION-WORK-ORDER",
    "SP-PERSONAL-DATA-POSITION",
    "SP-LOCAL-CACHE-IGNORE-RULE",
)
REQUIRED_DECISIONS = {
    "DEC-1-PORTFOLIO": REQUIRED_SOURCES,
    "DEC-2-DBLP-FULL-DUMP-PLAN": ("dblp",),
    "DEC-3-ORCID-SAMPLE-ROUTE": ("orcid",),
}
SCOPE_DECISION = "DEC-1-PORTFOLIO"
SCOPE_STATUS = "APPROVED_CANDIDATE_SCOPE_ONLY"
# The one decision that may carry DECIDED_BATCH_SCOPE_ONLY (Phase 4K). It does not clear the decision blocker.
BATCH_SCOPE_DECISION = "DEC-3-ORCID-SAMPLE-ROUTE"
# The two exact sample paths that need no manifest entry.
EXEMPT_SAMPLE_PATHS = {"datasets/samples/.gitkeep", "datasets/samples/README.md"}


class DuplicateKeyError(yaml.YAMLError):
    """Raised when a YAML mapping repeats a key."""


class StrictLoader(yaml.SafeLoader):
    """SafeLoader that rejects duplicate keys and merge keys.

    PyYAML keeps the last value of a repeated key by default, which silently hides
    a value. Merge keys are refused because a merge can hide an override the same way.
    """


def _construct_strict_mapping(loader: StrictLoader, node: yaml.MappingNode) -> dict:
    seen = set()
    for key_node, _ in node.value:
        if key_node.tag == "tag:yaml.org,2002:merge":
            raise DuplicateKeyError(f"merge key is not allowed at line {key_node.start_mark.line + 1}")
        key = loader.construct_object(key_node, deep=True)
        try:
            repeated = key in seen
        except TypeError as exc:
            raise DuplicateKeyError(f"unhashable key at line {key_node.start_mark.line + 1}") from exc
        if repeated:
            raise DuplicateKeyError(f"duplicate key {key!r} at line {key_node.start_mark.line + 1}")
        seen.add(key)
    return loader.construct_mapping(node, deep=True)


StrictLoader.add_constructor(yaml.resolver.BaseResolver.DEFAULT_MAPPING_TAG, _construct_strict_mapping)


def load_yaml_strict(text: str) -> Any:
    """Parse YAML text, raising yaml.YAMLError on a syntax error or a duplicate key."""
    return yaml.load(text, Loader=StrictLoader)  # noqa: S506 - StrictLoader derives from SafeLoader


@lru_cache(maxsize=8)
def _parse_sidecar(content: bytes) -> Any:
    return load_yaml_strict(content.decode("utf-8"))


@dataclass(frozen=True)
class Issue:
    code: str
    path: str
    message: str

    def __str__(self) -> str:
        return f"[{self.code}] {self.path}: {self.message}"


@dataclass(frozen=True)
class Blocker:
    kind: str
    identifier: str
    detail: str
    next_step: str

    def __str__(self) -> str:
        return f"{self.kind} {self.identifier}: {self.detail} Next step: {self.next_step}"


@dataclass
class SourceReadiness:
    state: str
    blockers: list[Blocker] = field(default_factory=list)
    modes: dict[str, str] = field(default_factory=dict)
    # Every blocker of every mode, kept visible even when another mode is READY.
    route_blockers: list[Blocker] = field(default_factory=list)


@dataclass
class BatchReadiness:
    """Phase 4K: whether an orcid-works-anchor entry is past every validator blocker. Never authorization, never source readiness."""
    batch_id: str
    batch_state: str
    state: str
    blockers: list[Blocker] = field(default_factory=list)


@dataclass
class VenueYearReadiness:
    """U4 A2: whether an openalex-venue-year entry is past every validator blocker, per stage. Never authorization."""
    batch_id: str
    batch_state: str
    state: str
    stage_r: str
    stage_f: str
    blockers: list[Blocker] = field(default_factory=list)


@dataclass
class ValidationResult:
    issues: list[Issue]
    readiness: dict[str, SourceReadiness]
    # The stage's recorded execution state, for honest reporting. Empty when it cannot be read.
    stage_summary: str = ""
    # Phase 4K: one record per orcid-works-anchor batch entry. It does not change exit_code or source readiness.
    batch_readiness: list[BatchReadiness] = field(default_factory=list)
    # U4 A2: one record per openalex-venue-year batch entry. It does not change exit_code or source readiness.
    venue_year_readiness: list["VenueYearReadiness"] = field(default_factory=list)
    # Records 877/896: informational notes, such as an attested redaction of a pinned policy file. A note is not an issue, does
    # not change exit_code, and is always printed.
    notes: list[str] = field(default_factory=list)

    @property
    def all_sources_evaluated(self) -> bool:
        return all(source in self.readiness for source in REQUIRED_SOURCES)

    @property
    def structural_pass(self) -> bool:
        return not self.issues and self.all_sources_evaluated

    @property
    def codes(self) -> set[str]:
        return {issue.code for issue in self.issues}

    @property
    def exit_code(self) -> int:
        if not self.structural_pass:
            return EXIT_STRUCTURAL_FAIL
        if all(self.readiness[source].state == "READY" for source in REQUIRED_SOURCES):
            return EXIT_ALL_READY
        return EXIT_READINESS_BLOCKED


@lru_cache(maxsize=512)
def _raw_xml_char(cp: int) -> bool:
    return cp in (0x9, 0xA, 0xD) or 0x20 <= cp <= 0xD7FF or 0xE000 <= cp <= 0xFFFD or 0x10000 <= cp <= 0x10FFFF


def raw_declarations_problem(data: bytes, dtd_sha256: Any) -> Optional[str]:
    """None when the bytes are a valid Phase 4F declarations file: ASCII comments and general character entities only."""
    if len(data) > RAW_DECLARATIONS_MAX_BYTES:
        return f"{len(data)} bytes exceeds {RAW_DECLARATIONS_MAX_BYTES}"
    try:
        text = data.decode("ascii")
    except UnicodeDecodeError:
        return "the declarations file is not ASCII"
    if not (isinstance(dtd_sha256, str) and f"Source DTD SHA-256: {dtd_sha256};" in text):
        return "the header does not name the DTD sha256 recorded in the provenance"
    if RAW_DTD_DOI not in text:
        return f"the header does not name the DTD DOI {RAW_DTD_DOI}"
    names: set[str] = set()
    pos = 0
    while True:
        while pos < len(text) and text[pos] in " \t\r\n":
            pos += 1
        if pos >= len(text):
            break
        if text.startswith("<!--", pos):
            end = text.find("-->", pos + 4)
            if end < 0 or "--" in text[pos + 4:end]:
                return "a malformed comment"
            pos = end + 3
            continue
        match = RAW_ENTITY_RE.match(text, pos)
        if not match:
            return f"content at offset {pos} is not a comment or a general character entity declaration"
        name, raw = match.groups()
        if name in ("lt", "gt", "amp", "apos", "quot"):
            return f"a declaration of the predefined entity {name}"
        if name in names:
            return f"a second declaration of {name}"
        count, i = 0, 0
        while i < len(raw):
            if raw[i] == "&":
                ref = RAW_CHAR_REF_RE.match(raw, i)
                if not ref:
                    return f"the value of {name} holds a reference that is not a character reference"
                cp = int(ref.group(1)) if ref.group(1) else int(ref.group(2), 16)
                if cp in (0x3C, 0x26) or not _raw_xml_char(cp):
                    return f"the value of {name} resolves to markup, a reference or an invalid character"
                i = ref.end()
            else:
                if not _raw_xml_char(ord(raw[i])):
                    return f"the value of {name} holds an invalid character"
                i += 1
            count += 1
        if not 1 <= count <= RAW_DECLARATIONS_MAX_VALUE_CODE_POINTS:
            return f"the value of {name} has {count} code points"
        names.add(name)
        pos = match.end()
    if not names:
        return "the declarations file declares no entity"
    if len(names) > RAW_DECLARATIONS_MAX_ENTITIES:
        return "too many entities"
    return None


def parse_raw_part(content: bytes, declarations: bytes) -> "list[tuple[int, str, str]] | str":
    """Parse a raw part with the declarations as a foreign DTD; return (offset, tag, key) per top-level record, or a problem."""
    parser = expat.ParserCreate()
    parser.SetParamEntityParsing(expat.XML_PARAM_ENTITY_PARSING_ALWAYS)
    parser.UseForeignDTD(True)
    state = {"depth": 0, "loaded": False}
    found: list[tuple[int, str, str]] = []

    class _Reject(Exception):
        pass

    def on_external(context, base, system_id, public_id):
        if context is not None or system_id is not None or public_id is not None or state["loaded"]:
            raise _Reject("an external resource reference")
        state["loaded"] = True
        sub = parser.ExternalEntityParserCreate(context)
        sub.Parse(declarations, True)
        return 1

    def on_entity(name, is_parameter, value, base, system_id, public_id, notation):
        if is_parameter or value is None or system_id is not None or public_id is not None or notation is not None:
            raise _Reject("a declaration that is not an internal general entity")

    def on_doctype(*args):
        raise _Reject("a DOCTYPE")

    def on_skipped(name, is_parameter):
        raise _Reject(f"an undeclared entity {name}")

    def on_start(name, attrs):
        state["depth"] += 1
        if state["depth"] == 1 and name != "dblp":
            raise _Reject("the root is not dblp")
        if state["depth"] == 2:
            found.append((parser.CurrentByteIndex, name, attrs.get("key", "")))

    def on_end(name):
        state["depth"] -= 1

    parser.ExternalEntityRefHandler = on_external
    parser.EntityDeclHandler = on_entity
    parser.StartDoctypeDeclHandler = on_doctype
    parser.SkippedEntityHandler = on_skipped
    parser.StartElementHandler = on_start
    parser.EndElementHandler = on_end
    try:
        parser.Parse(content, True)
    except _Reject as reject:
        return f"rejected: {reject}"
    except expat.ExpatError as exc:
        return f"{expat.ErrorString(exc.code)} at line {exc.lineno}"
    return found


def default_path_exists(path: str) -> bool:
    """True only for a regular file that really sits inside the repository."""
    target = (REPO_ROOT / path).resolve()
    return target.is_file() and target.is_relative_to(REPO_ROOT)


def is_canonical_repo_path(path: str) -> bool:
    """True for a relative, normalized path with no ".", "..", "//", or backslash.

    Allowlist and denylist checks compare strings, so they are only sound on this form.
    """
    return (
        "\\" not in path
        and not path.startswith(("/", "~"))
        and path.split("/")[0] != ".."
        and path != "."
        and posixpath.normpath(path) == path
    )


def local_cache_path_problem(path: Any) -> Optional[str]:
    """Return why a LOCAL_CACHE path is not canonical, or None when it is.

    The form is datasets/cache/<segment>/.../ with a trailing slash. Absolute paths,
    backslashes, empty, "." and ".." segments, odd characters, and anything outside
    datasets/cache/ are rejected.
    """
    if not isinstance(path, str) or not path:
        return "must be a non-empty string"
    if "\\" in path:
        return "must not contain a backslash"
    if path.startswith(("/", "~")):
        return "must be repository-relative, not absolute"
    if not path.endswith("/"):
        return "must end with /"
    segments = path[:-1].split("/")
    if any(segment == "" for segment in segments):
        return "must not contain an empty segment"
    if any(segment in (".", "..") for segment in segments):
        return "must not contain a . or .. segment"
    if not all(LOCAL_SEGMENT_RE.match(segment) for segment in segments):
        return "has a segment with characters outside letters, digits, and _ . = -"
    if not path.startswith(LOCAL_CACHE_ROOT) or len(segments) < 3:
        return "must be inside datasets/cache/ and name a source directory"
    return None


def destination_kind(route: Any) -> str:
    """The selected destination kind of a route. No declaration means the S3 default."""
    node = route.get("acquisition_destination") if isinstance(route, dict) else None
    kind = node.get("kind") if isinstance(node, dict) else None
    return kind if kind == "LOCAL_CACHE" else DEFAULT_DESTINATION_KIND


def is_retrieval_script_name(path: str) -> bool:
    name = posixpath.basename(path)
    return path.startswith(RETRIEVAL_SCRIPT_PREFIX) and name.endswith(RETRIEVAL_SCRIPT_SUFFIXES) and not name.startswith(".")


def repo_file_sha256(path: Any) -> Optional[str]:
    """SHA-256 of a regular, non-link repository file, or None when it cannot be read."""
    if not (isinstance(path, str) and is_canonical_repo_path(path)):
        return None
    target = REPO_ROOT / path
    try:
        if target.is_symlink() or not target.is_file():
            return None
        return hashlib.sha256(target.read_bytes()).hexdigest()
    except OSError:
        return None


def _repo_bytes(path: Any) -> Optional[bytes]:
    """The bytes of a regular, non-link repository file, or None when it cannot be read."""
    if not (isinstance(path, str) and is_canonical_repo_path(path)):
        return None
    target = REPO_ROOT / path
    try:
        if target.is_symlink() or not target.is_file():
            return None
        return target.read_bytes()
    except OSError:
        return None


REDACTABLE_PREFIX = "datasets/sampling-policy/"


def attested_redaction_note(file_path: str, pinned: str, actual: str) -> Optional[str]:
    """Records 877/896: the INFO note when a sampling-policy file whose SHA-256 (actual) differs from its pin is a keyed
    redaction of the pinned original that its attestation records; None otherwise, and the mismatch stays an issue. The
    file's bytes must hash to actual, so a substituted copy is never judged by another file's attestation."""
    if not (file_path.startswith(REDACTABLE_PREFIX) and file_path.endswith(".json")):
        return None
    data = _repo_bytes(file_path)
    if data is None or hashlib.sha256(data).hexdigest() != actual:
        return None
    status, note = redaction.attested_redaction(file_path, pinned, data, _repo_bytes(redaction.attestation_path_for(file_path)))
    return note if status == redaction.ATTESTED_REDACTION else None


def _repo_yaml(path: str) -> Any:
    """The parsed YAML of a regular, non-link repository file, or None when it cannot be read or parsed."""
    if not is_canonical_repo_path(path):
        return None
    target = REPO_ROOT / path
    try:
        if target.is_symlink() or not target.is_file():
            return None
        return load_yaml_strict(target.read_text(encoding="utf-8"))
    except (OSError, UnicodeDecodeError, yaml.YAMLError):
        return None


def _same(left: Any, right: Any) -> bool:
    """Equality that does not let True equal 1 or 0 equal False."""
    return type(left) is type(right) and left == right


def scope_problem(item: Any, source: str, mode: Optional[str] = None, kind: Optional[str] = None) -> Optional[str]:
    """Why a scoped shared prerequisite does not cover this source, route mode, or destination kind.

    None means it covers them, or that the record is not an authorization-type record and has no
    scope. A SATISFIED authorization-type record with no scope, or a malformed scope, covers nothing.
    """
    if not isinstance(item, dict):
        return "the record is not a mapping"
    scope = item.get("scope")
    if scope is None:
        if item.get("id") in AUTHORIZATION_PREREQUISITES:
            return "an authorization record has no machine-readable scope, so it covers nothing"
        return None
    if not isinstance(scope, dict) or set(map(str, scope)) != set(SCOPE_KEYS):
        return f"scope must be a mapping with exactly {list(SCOPE_KEYS)}"
    for key in SCOPE_KEYS:
        values = scope[key]
        if not (isinstance(values, list) and values and all(isinstance(entry, str) for entry in values)):
            return f"scope.{key} must be a non-empty list of strings"
    if source not in scope["sources"]:
        return f"its scope covers sources {sorted(scope['sources'])}, not {source}"
    if mode is not None and mode not in scope["routes"]:
        return f"its scope covers routes {sorted(scope['routes'])}, not {mode}"
    if kind is not None and kind not in scope["destination_kinds"]:
        return f"its scope covers destinations {sorted(scope['destination_kinds'])}, not {kind}"
    return None


def _reader_problems(reader: Any) -> list[str]:
    if not isinstance(reader, dict):
        return ["reader must be a mapping with kind, identity, read_by_claude, read_by_human"]
    problems = []
    for key in sorted(set(map(str, reader)) - READER_KEYS):
        problems.append(f"unknown reader field {key}")
    kind = reader.get("kind")
    if not (isinstance(kind, str) and kind in READER_KINDS):
        problems.append(f"reader.kind must be one of {sorted(READER_KINDS)}")
    if not _nonblank(reader.get("identity")):
        problems.append("reader.identity must name the reader")
    for key in ("read_by_claude", "read_by_human"):
        if type(reader.get(key)) is not bool:
            problems.append(f"reader.{key} must be a boolean")
    if kind == "human" and reader.get("read_by_human") is not True:
        problems.append("a human reader must have read_by_human true")
    if kind == "agent_tool" and reader.get("read_by_human") is not False:
        problems.append("an agent or tool reader is never recorded as a human read")
    return problems


def rate_decision_problems(doc: Any, source: Any, mode: Any, route: Any, item: Any) -> list[str]:
    """Every reason a PROJECT_RISK_DECISION on download_rate_limits is not acceptable. [] means valid.

    The decision is a project risk decision to proceed when no numeric provider limit was found in
    the reviewed sources. It is accepted only for the pinned DBLP bulk_extract route with the
    LOCAL_CACHE destination, and only when every field below holds. It is not a provider limit.
    """
    if not isinstance(item, dict):
        return ["the item is not a mapping"]
    problems: list[str] = []
    if source != "dblp" or mode != "bulk_extract":
        problems.append(f"the project risk decision is limited to the DBLP bulk_extract route, not {source}/{mode}")
    if item.get("item") != RATE_ITEM:
        problems.append(f"the project risk decision is limited to the {RATE_ITEM} item")
    for key in sorted(set(map(str, item)) - RATE_ITEM_KEYS):
        problems.append(f"unknown field {key}")
    for key in VALUE_KEYS:
        if key in item:
            problems.append("a project risk decision records no limit value")
    route = route if isinstance(route, dict) else {}
    destination = _mapping(route.get("acquisition_destination"))
    if destination_kind(route) != "LOCAL_CACHE" or destination.get("path") != RATE_DESTINATION_PATH:
        problems.append(f"the destination must be LOCAL_CACHE {RATE_DESTINATION_PATH}")
    if item.get("provider_limit_state") != RATE_PROVIDER_STATE:
        problems.append(f"provider_limit_state must be exactly {RATE_PROVIDER_STATE}, never none or unlimited")
    if not _nonblank(item.get("provider_limit_statement")):
        problems.append("provider_limit_statement must say what is unknown")
    reviewed = item.get("reviewed_sources")
    if not (isinstance(reviewed, list) and reviewed):
        problems.append("reviewed_sources must list the sources that were reviewed")
        reviewed = []
    kinds_seen = set()
    for index, entry in enumerate(reviewed):
        if not isinstance(entry, dict):
            problems.append(f"reviewed_sources[{index}] is not a mapping")
            continue
        kind = entry.get("kind")
        kinds_seen.add(kind)
        if kind not in RATE_SOURCE_KINDS:
            problems.append(f"reviewed_sources[{index}].kind must be one of {list(RATE_SOURCE_KINDS)}")
        for key in ("reference", "finding", "limitation"):
            if not _nonblank(entry.get(key)):
                problems.append(f"reviewed_sources[{index}].{key} is required")
        if entry.get("numeric_limit_found") is not False:
            problems.append(f"reviewed_sources[{index}].numeric_limit_found must be false; a found limit is an observation, not this decision")
        path = entry.get("evidence_path")
        if not (isinstance(path, str) and is_canonical_repo_path(path) and path.startswith(EVIDENCE_PATH_PREFIX)):
            problems.append(f"reviewed_sources[{index}].evidence_path must be a canonical path under {EVIDENCE_PATH_PREFIX}")
        sha = entry.get("evidence_sha256")
        if sha is not None and (not isinstance(sha, str) or repo_file_sha256(path) != sha):
            problems.append(f"reviewed_sources[{index}].evidence_sha256 does not match the cited file")
        if kind == "DROPS_RESPONSE_HEADERS" and sha is None:
            problems.append(f"reviewed_sources[{index}] needs evidence_sha256 of the observed headers")
    for kind in RATE_SOURCE_KINDS:
        if kind not in kinds_seen:
            problems.append(f"reviewed_sources must include a {kind} entry")
    decision = item.get("decision")
    if not isinstance(decision, dict):
        problems.append("decision must be a mapping")
    else:
        if decision.get("kind") != PROJECT_RISK_STATUS:
            problems.append(f"decision.kind must be {PROJECT_RISK_STATUS}")
        for key in ("made_by", "statement"):
            if not _nonblank(decision.get(key)):
                problems.append(f"decision.{key} is required")
    evidence = item.get("evidence")
    if not isinstance(evidence, dict):
        problems.append("evidence must cite the delegated decision")
    else:
        if evidence.get("path") != RATE_DECISION_EVIDENCE_PATH:
            problems.append(f"evidence.path must be {RATE_DECISION_EVIDENCE_PATH}")
        if evidence.get("verification") != "HUMAN_WORK_ORDER":
            problems.append("evidence.verification must be HUMAN_WORK_ORDER")
        if evidence.get("sha256") != RATE_DECISION_EVIDENCE_SHA256:
            problems.append("evidence.sha256 is missing or is not the pinned digest of the decision record")
        elif repo_file_sha256(RATE_DECISION_EVIDENCE_PATH) != RATE_DECISION_EVIDENCE_SHA256:
            problems.append("the cited decision record does not hash to the recorded digest")
    flags = item.get("risk_flags")
    if not isinstance(flags, dict) or set(map(str, flags)) != set(RATE_RISK_FLAGS):
        problems.append(f"risk_flags must hold exactly {list(RATE_RISK_FLAGS)}")
    else:
        for key in RATE_RISK_FLAGS:
            if flags[key] is not False:
                problems.append(f"risk_flags.{key} must be false")
    if not _nonblank(item.get("risk_statement")):
        problems.append("risk_statement is required")
    mitigations = item.get("mitigations")
    if not isinstance(mitigations, dict) or set(map(str, mitigations)) != set(RATE_MITIGATIONS):
        problems.append(f"mitigations must hold exactly {sorted(RATE_MITIGATIONS)}")
    else:
        for key, expected in RATE_MITIGATIONS.items():
            if not _same(mitigations[key], expected):
                problems.append(f"mitigations.{key} must be {expected!r}")
    profile = _mapping(route.get("proposed_first_execution_profile"))
    checks = (
        ("max_head_requests", RATE_MAX_HEAD),
        ("max_get_requests", RATE_MAX_GET),
        ("http_response_body_cap_bytes", RATE_BODY_CAP_BYTES),
        ("automatic_retries", 0),
        ("resume", False),
        ("allowed_host", "drops.dagstuhl.de"),
        ("scheme", "https"),
    )
    for key, expected in checks:
        if not _same(profile.get(key), expected):
            problems.append(f"the execution profile {key} must be {expected!r}")
    objects = profile.get("fixed_objects")
    urls = tuple(obj.get("url") for obj in objects if isinstance(obj, dict)) if isinstance(objects, list) else ()
    if urls != RATE_FIXED_URLS:
        problems.append("the profile fixed_objects urls are not exactly the four pinned DROPS urls")
    limits = _mapping(_mapping(doc).get("stage")).get("authorized_limits")
    limits = _mapping(limits)
    requests, payload = limits.get("network_requests"), limits.get("payload_bytes")
    # Zero is allowed here: a stage with no authorization is blocked by its own gate. Raising a cap is not.
    if type(requests) is not int or not 0 <= requests <= RATE_STAGE_MAX_REQUESTS:
        problems.append(f"stage network_requests must be an integer from 0 to {RATE_STAGE_MAX_REQUESTS}")
    if type(payload) is not int or not 0 <= payload <= RATE_BODY_CAP_BYTES:
        problems.append(f"stage payload_bytes must be an integer from 0 to {RATE_BODY_CAP_BYTES}")
    return problems


def http_metadata_problems(doc: Any, source: Any, mode: Any, route: Any, item: Any) -> list[str]:
    """Every reason an OBSERVED_HTTP_METADATA distribution route is not acceptable. [] means valid.

    It records that a fixed URL answered a HEAD request. It never records a body, a checksum, or
    downloaded bytes, and the downloader's own body checks stay the integrity authority.
    """
    if not isinstance(item, dict):
        return ["the distribution route is not a mapping"]
    problems: list[str] = []
    if source != "dblp" or mode != "bulk_extract":
        problems.append(f"HTTP metadata is accepted only for the DBLP bulk_extract route, not {source}/{mode}")
    for key in sorted(set(map(str, item)) - HTTP_ROUTE_KEYS):
        problems.append(f"unknown field {key}")
    route_id = item.get("route_id")
    url = HTTP_ROUTE_URLS.get(route_id) if isinstance(route_id, str) else None
    if url is None:
        problems.append(f"HTTP metadata is accepted only for {sorted(HTTP_ROUTE_URLS)}")
    elif item.get("value") != url:
        problems.append("value must be the pinned url of this distribution route")
    evidence = item.get("evidence")
    if not isinstance(evidence, dict):
        problems.append("evidence is required")
    else:
        if evidence.get("verification") != HTTP_METADATA_VERIFICATION:
            problems.append(f"evidence.verification must be {HTTP_METADATA_VERIFICATION}")
        if evidence.get("evidence_kind") != "HTTP_METADATA":
            problems.append("evidence.evidence_kind must be HTTP_METADATA")
    meta = item.get("http_metadata")
    if not isinstance(meta, dict):
        return problems + ["http_metadata must be a mapping"]
    for key in sorted(set(map(str, meta)) - HTTP_METADATA_KEYS):
        problems.append(f"http_metadata has unknown field {key}")
    if meta.get("method") != "HEAD":
        problems.append("http_metadata.method must be HEAD")
    if url is not None and meta.get("url") != url:
        problems.append("http_metadata.url must be the pinned url")
    if not _same(meta.get("http_status"), 200):
        problems.append("http_metadata.http_status must be the integer 200")
    stamp = meta.get("observed_at_utc")
    if not (isinstance(stamp, str) and UTC_TIME_RE.match(stamp)):
        problems.append("http_metadata.observed_at_utc must be a UTC YYYY-MM-DDTHH:MM:SSZ string")
    if not _same(meta.get("exit_code"), 0):
        problems.append("http_metadata.exit_code must be the integer 0")
    if not _nonblank(meta.get("tool")):
        problems.append("http_metadata.tool is required")
    for key in ("redirects_followed", "body_verified", "checksum_verified"):
        if meta.get(key) is not False:
            problems.append(f"http_metadata.{key} must be false")
    for key in ("establishes", "does_not_establish"):
        if not _nonblank(meta.get(key)):
            problems.append(f"http_metadata.{key} is required")
    headers = meta.get("observed_headers")
    if not isinstance(headers, dict) or not headers:
        problems.append("http_metadata.observed_headers must be a non-empty mapping")
        headers = {}
    absent = meta.get("absent_headers")
    if not (isinstance(absent, list) and all(isinstance(entry, str) for entry in absent)):
        problems.append("http_metadata.absent_headers must be a list of header names, possibly empty")
    elif "content-length" in headers and "content-length" in [entry.lower() for entry in absent]:
        problems.append("content-length cannot be both observed and absent")
    profile = _mapping(route.get("proposed_first_execution_profile")) if isinstance(route, dict) else {}
    objects = profile.get("fixed_objects")
    pinned = next((obj for obj in objects if isinstance(obj, dict) and obj.get("url") == url), None) if isinstance(objects, list) else None
    if pinned is None:
        problems.append("the url is not a fixed object of the execution profile")
    length = headers.get("content-length")
    if "content-length" in headers:
        if type(length) is not int:
            problems.append("observed content-length must be an integer")
        elif isinstance(pinned, dict) and type(pinned.get("expected_size_bytes")) is int and length != pinned["expected_size_bytes"]:
            problems.append(f"observed content-length {length} conflicts with the pinned expected size {pinned['expected_size_bytes']}")
        elif isinstance(pinned, dict) and "expected_size_bytes" not in pinned and length > 128:
            problems.append("a sidecar content-length above 128 bytes exceeds the downloader's sidecar cap")
    artifacts = meta.get("artifacts")
    if not (isinstance(artifacts, list) and artifacts):
        problems.append("http_metadata.artifacts must list the archived observation files")
        artifacts = []
    for index, artifact in enumerate(artifacts):
        path = artifact.get("path") if isinstance(artifact, dict) else None
        sha = artifact.get("sha256") if isinstance(artifact, dict) else None
        if not (isinstance(path, str) and is_canonical_repo_path(path) and path.startswith(HTTP_EVIDENCE_DIR)):
            problems.append(f"http_metadata.artifacts[{index}].path must be under {HTTP_EVIDENCE_DIR}")
        elif not (isinstance(sha, str) and SHA256_RE.match(sha)) or repo_file_sha256(path) != sha:
            problems.append(f"http_metadata.artifacts[{index}].sha256 does not match the archived file")
    return problems


def _status(node: Any) -> Optional[str]:
    """Return a node's status only when it is a mapping with a string status."""
    if isinstance(node, dict) and isinstance(node.get("status"), str):
        return node["status"]
    return None


def _strings(value: Any) -> list[str]:
    return [item for item in value if isinstance(item, str)] if isinstance(value, list) else []


def _mapping(value: Any) -> dict:
    return value if isinstance(value, dict) else {}


def _orcid_checksum_valid(value: Any) -> bool:
    """A bare 0000-0000-0000-000X iD whose last character is its ISO 7064 MOD 11-2 check character."""
    if not (isinstance(value, str) and re.fullmatch(r"\d{4}-\d{4}-\d{4}-\d{3}[\dX]", value)):
        return False
    digits = value.replace("-", "")
    total = 0
    for char in digits[:-1]:
        total = (total + int(char)) * 2
    check = (12 - total % 11) % 11
    return digits[-1] == ("X" if check == 10 else str(check))


def load_sample_tree(root: Path = REPO_ROOT) -> dict[str, bytes]:
    """Read every file under datasets/samples into a {repo-relative path: bytes} map."""
    base = root / SAMPLES_PREFIX
    if not base.is_dir():
        return {}
    return {
        path.relative_to(root).as_posix(): path.read_bytes() for path in sorted(base.rglob("*")) if path.is_file()
    }


def _get(mapping: Any, dotted: str) -> Any:
    node = mapping
    for part in dotted.split("."):
        if not isinstance(node, dict) or part not in node:
            return None
        node = node[part]
    return node


def _has(mapping: Any, dotted: str) -> bool:
    node = mapping
    for part in dotted.split("."):
        if not isinstance(node, dict) or part not in node:
            return False
        node = node[part]
    return True


class _Checker:
    def __init__(self, doc: dict, samples: dict[str, bytes], path_exists: Callable[[str], bool]):
        self.doc = doc
        self.samples = samples
        self.path_exists = path_exists
        self.issues: list[Issue] = []
        self.notes: list[str] = []
        self._release_identifiers: Optional[tuple[set[str], set[str]]] = None
        self._artifact_bytes = 0
        self._ovy_order_ids: dict[str, str] = {}  # openalex-venue-year order id -> the entry path that holds it
        # Work order 5A-DSE-A2-R5 (D12 BD-1): ("path" or "sha256", value) of an issuance authority -> the entry path citing it.
        self._ovy_authorities: dict[tuple[str, str], str] = {}

    def add(self, code: str, path: str, message: str) -> None:
        self.issues.append(Issue(code, path, message))

    def run(self) -> None:
        self.check_types(self.doc, TOP_LEVEL_TYPES, "")
        self.check_types(self.doc, NESTED_TOP_LEVEL_TYPES, "")
        self.walk(self.doc, "", "")
        self.check_stage()
        self.check_scope()
        self.check_shared_prerequisites()
        self.check_decisions()
        datasets = self.doc.get("datasets")
        if isinstance(datasets, dict):
            for source in REQUIRED_SOURCES:
                if source not in datasets:
                    self.add("MISSING_SOURCE", f"datasets.{source}", "required source is absent")
            for source, entry in datasets.items():
                if source not in REQUIRED_SOURCES:
                    self.add("UNKNOWN_SOURCE", f"datasets.{source}", "not one of the four candidate sources")
                self.check_dataset(str(source), entry)
        if self._artifact_bytes > self.authorized_payload():
            self.add("ARTIFACT_EXCEEDS_LIMIT", "datasets", f"{self._artifact_bytes} artifact bytes exceed the limit")
        self.check_samples()
        self.check_api_capture_batches()
        self.check_private_derived_artifacts()
        self.check_orcid_csv_lookups()
        self.check_readiness_declarations()

    def authorized_payload(self) -> int:
        value = _get(self.doc, "stage.authorized_limits.payload_bytes")
        return value if type(value) is int and value > 0 else 0

    def check_path_form(self, path: Any, where: str) -> bool:
        if isinstance(path, str) and is_canonical_repo_path(path):
            return True
        self.add("BAD_PATH", where, f"{path!r} is not a canonical repository path")
        return False

    # Types.

    def check_types(self, owner: Any, table: dict, base: str) -> None:
        for dotted, expected in table.items():
            path = f"{base}.{dotted}" if base else dotted
            if not _has(owner, dotted):
                self.add("MISSING_FIELD", path, "required field is absent")
            elif not isinstance(_get(owner, dotted), expected):
                self.add("WRONG_TYPE", path, f"has type {type(_get(owner, dotted)).__name__}")

    def check_status_field(self, owner: Any, dotted: str, allowed: set[str], path: str) -> None:
        """A status-bearing field is a mapping with an allowed status, never a scalar."""
        if not _has(owner, dotted):
            self.add("MISSING_FIELD", path, "required status field is absent")
            return
        node = _get(owner, dotted)
        if not isinstance(node, dict):
            self.add("WRONG_TYPE", path, "must be a status mapping, not a bare value")
        elif "status" not in node:
            self.add("MISSING_FIELD", f"{path}.status", "a status field needs a status")
        elif _status(node) not in allowed:
            self.add("BAD_STATUS", f"{path}.status", f"{node['status']!r} is not allowed here")

    def check_status_list(self, items: Any, path: str) -> None:
        if not isinstance(items, list):
            return
        for index, item in enumerate(items):
            if not isinstance(item, dict):
                self.add("WRONG_TYPE", f"{path}[{index}]", "must be a status mapping")
            elif "status" not in item:
                self.add("MISSING_FIELD", f"{path}[{index}].status", "a list item needs a status")

    # Generic rules for every node.

    def walk(self, node: Any, path: str, key: str) -> None:
        if node is None:
            self.add("EMPTY_FIELD", path, "null is not a value; use an explicit status and next step")
        elif isinstance(node, str):
            if not node.strip():
                self.add("EMPTY_FIELD", path, "blank string; use an explicit status and next step")
            elif key in VALUE_KEYS + ("quote", "statement") and PLACEHOLDER.match(node):
                self.add("PLACEHOLDER_VALUE", path, f"{node!r} is not a value; use an explicit status")
        elif isinstance(node, list):
            if not node and key not in EMPTY_LIST_OK:
                self.add("EMPTY_FIELD", path, "empty list; use an explicit status and next step")
            for index, item in enumerate(node):
                self.walk(item, f"{path}[{index}]", key)
        elif isinstance(node, dict):
            if not node:
                self.add("EMPTY_FIELD", path, "empty mapping; use an explicit status and next step")
            if "status" in node:
                self.check_status(node, path)
            elif any(name in node for name in VALUE_KEYS):
                self.add("UNLABELLED_VALUE", path, "a recorded value needs a status")
            if "evidence" in node:
                self.check_evidence(node["evidence"], f"{path}.evidence", _status(node))
            if "additional_evidence" in node:
                extra = node["additional_evidence"]
                if not isinstance(extra, list):
                    self.add("WRONG_TYPE", f"{path}.additional_evidence", "must be a list")
                else:
                    for index, item in enumerate(extra):
                        self.check_evidence(item, f"{path}.additional_evidence[{index}]", _status(node))
            for child_key, child in node.items():
                self.walk(child, f"{path}.{child_key}" if path else str(child_key), str(child_key))

    def check_status(self, node: dict, path: str) -> None:
        status = node["status"]
        if not isinstance(status, str) or status not in KNOWN_STATUSES:
            self.add("UNKNOWN_STATUS", path, f"{status!r} is not in the status vocabulary")
            return
        has_value = any(name in node for name in VALUE_KEYS)
        if status in UNKNOWN_STATUSES or status in PLANNED_STATUSES:
            if not _nonblank(node.get("next_step")):
                self.add("MISSING_NEXT_STEP", path, f"status {status} needs a next_step")
            if has_value:
                self.add("VALUE_WITH_UNKNOWN_STATUS", path, f"status {status} cannot carry a recorded value")
            if status in PLANNED_STATUSES and "mode" not in node:
                self.check_proposal_text(node, path)
        elif status in REASON_STATUSES:
            if not _nonblank(node.get("reason")):
                self.add("MISSING_REASON", path, f"status {status} needs a reason")
        elif status == "OBSERVED_INHERITED":
            if "evidence" not in node:
                self.add("MISSING_EVIDENCE", path, "an observation needs its evidence source and date")
            elif _get(node, "evidence.verification") != INHERITED:
                self.add("FRESH_VERIFICATION_CLAIM", path, "an inherited observation must say it is inherited")
            elif "proposal" in str(_get(node, "evidence.section")).lower():
                self.add("PROPOSAL_AS_OBSERVATION", path, "its cited evidence section is a proposal")
            if not any(name in node for name in OBSERVED_CONTENT_KEYS):
                self.add("MISSING_VALUE", path, "an observation needs the observed content")
        elif status == "OBSERVED_DOCUMENTED":
            if "evidence" not in node:
                self.add("MISSING_EVIDENCE", path, "a documented observation needs its evidence source and date")
            elif _get(node, "evidence.verification") != DOCUMENTED_VERIFICATION:
                self.add("BAD_DOCUMENTED_OBSERVATION", path, f"evidence must say {DOCUMENTED_VERIFICATION}")
            if not any(name in node for name in OBSERVED_CONTENT_KEYS):
                self.add("MISSING_VALUE", path, "an observation needs the observed content")
        elif status in EVIDENCED_STATUSES:
            if "evidence" not in node:
                self.add("MISSING_EVIDENCE", path, f"status {status} needs evidence")
        elif status in SPECIAL_STATUS_PATHS:
            if not SPECIAL_STATUS_PATHS[status].match(path):
                self.add("MISPLACED_STATUS", path, f"status {status} is valid only at its one narrow location")
            if "evidence" not in node:
                self.add("MISSING_EVIDENCE", path, f"status {status} needs evidence")
        elif status == "SPEC_STATEMENT":
            if not _nonblank(node.get("spec_ref")):
                self.add("MISSING_EVIDENCE", path, "a spec statement needs a spec_ref")
        elif status == "IMPLEMENTED":
            self.check_retrieval_script(node, path)
        elif status == CODE_PRESENT_STATUS:
            if not _nonblank(node.get("next_step")):
                self.add("MISSING_NEXT_STEP", path, f"status {status} needs a next_step")
            self.check_retrieval_script(node, path)

    def check_retrieval_script(self, node: dict, path: str) -> None:
        script = node.get("script")
        if not _nonblank(script):
            self.add("MISSING_FIELD", f"{path}.script", "IMPLEMENTED needs the script path")
        elif not self.check_path_form(script, f"{path}.script"):
            return
        elif script in DRY_RUN_SCRIPTS:
            self.add("RETRIEVAL_IS_DRY_RUN", f"{path}.script", "a dry-run or validation script retrieves nothing")
        elif not is_retrieval_script_name(script):
            self.add("BAD_RETRIEVAL_SCRIPT", f"{path}.script", f"must be a .py script under {RETRIEVAL_SCRIPT_PREFIX}")
        elif not self.path_exists(script):
            self.add("MISSING_FILE", f"{path}.script", f"{script} does not exist")

    def check_proposal_text(self, node: Any, path: str) -> None:
        """A proposal may not hold an observation, which needs its own evidence and date."""
        if isinstance(node, dict):
            for key, child in node.items():
                self.check_proposal_text(child, f"{path}.{key}")
        elif isinstance(node, list):
            for index, child in enumerate(node):
                self.check_proposal_text(child, f"{path}[{index}]")
        elif isinstance(node, str) and PROPOSAL_OBSERVATION_RE.search(node):
            self.add("UNATTRIBUTED_OBSERVATION", path, "move this into an observation with evidence")

    def check_evidence(self, evidence: Any, path: str, status: Optional[str] = None) -> None:
        if not isinstance(evidence, dict):
            self.add("BAD_EVIDENCE", path, "evidence must be a mapping")
            return
        for name in ("path", "section", "observed_at", "verification"):
            if not _nonblank(evidence.get(name)):
                self.add("BAD_EVIDENCE", f"{path}.{name}", "required evidence field is absent or blank")
        verification = evidence.get("verification")
        if verification is not None and not (isinstance(verification, str) and verification in VERIFICATIONS):
            self.add("FRESH_VERIFICATION_CLAIM", f"{path}.verification", f"{verification!r} is not allowed")
        self.check_evidence_kind(evidence, path, status)
        observed_at = evidence.get("observed_at")
        if observed_at is not None and not (isinstance(observed_at, str) and DATE_RE.match(observed_at)):
            self.add("BAD_EVIDENCE", f"{path}.observed_at", "must be a quoted YYYY-MM-DD string")
        source = evidence.get("path")
        if isinstance(source, str) and source.strip() and self.check_path_form(source, f"{path}.path"):
            prefix = INHERITED_PATH_PREFIX if verification == INHERITED else EVIDENCE_PATH_PREFIX
            if not source.startswith(prefix):
                self.add("BAD_EVIDENCE", f"{path}.path", f"must be a repository path under {prefix}")
            elif not self.path_exists(source):
                self.add("BAD_EVIDENCE", f"{path}.path", f"{source} does not exist")
            cited_for_clearance = status in CLEARANCE_STATUSES or status in (
                "OBSERVED_DOCUMENTED",
                PROJECT_RISK_STATUS,
                HTTP_METADATA_STATUS,
            )
            if cited_for_clearance and source.startswith(NON_AUTHORIZING_PREFIXES):
                self.add("NON_AUTHORIZING_EVIDENCE", f"{path}.path", f"{source} cannot clear a fact or a gate")

    def check_evidence_kind(self, evidence: dict, path: str, status: Optional[str]) -> None:
        """Keep a supplied summary, extracted page text, HTTP metadata, and local bytes apart."""
        verification = evidence.get("verification")
        kind = evidence.get("evidence_kind")
        if "evidence_kind" in evidence and not (isinstance(kind, str) and kind in EVIDENCE_KINDS):
            self.add("BAD_EVIDENCE_KIND", f"{path}.evidence_kind", f"must be one of {sorted(EVIDENCE_KINDS)}")
            kind = None
        if verification == DOCUMENTED_VERIFICATION:
            if kind not in DOCUMENTED_EVIDENCE_KINDS:
                self.add("BAD_EVIDENCE_KIND", f"{path}.evidence_kind", f"a documentation read must be one of {sorted(DOCUMENTED_EVIDENCE_KINDS)}")
            for problem in _reader_problems(evidence.get("reader")):
                self.add("BAD_READER", f"{path}.reader", problem)
        elif "reader" in evidence:
            self.add("BAD_READER", f"{path}.reader", f"a reader is recorded only with {DOCUMENTED_VERIFICATION}")
        if kind in DOCUMENTED_EVIDENCE_KINDS and verification != DOCUMENTED_VERIFICATION:
            self.add("BAD_EVIDENCE_KIND", f"{path}.evidence_kind", f"{kind} needs verification {DOCUMENTED_VERIFICATION}")
        if verification == HTTP_METADATA_VERIFICATION and (kind != "HTTP_METADATA" or status != HTTP_METADATA_STATUS):
            self.add("BAD_EVIDENCE_KIND", f"{path}.verification", f"{HTTP_METADATA_VERIFICATION} needs evidence_kind HTTP_METADATA and status {HTTP_METADATA_STATUS}")
        if kind == "HTTP_METADATA" and verification != HTTP_METADATA_VERIFICATION:
            self.add("BAD_EVIDENCE_KIND", f"{path}.evidence_kind", f"HTTP_METADATA needs verification {HTTP_METADATA_VERIFICATION}")
        if kind == "LOCALLY_ACQUIRED_BYTES" and status not in LOCAL_STATUSES:
            self.add("BAD_EVIDENCE_KIND", f"{path}.evidence_kind", "LOCALLY_ACQUIRED_BYTES is for a locally observed or computed fact of a listed artifact")

    # Top-level sections.

    def check_stage(self) -> None:
        stage = self.doc.get("stage")
        if not isinstance(stage, dict):
            return
        execution = stage.get("acquisition_execution")
        if execution not in ("NOT_IMPLEMENTED", "IMPLEMENTED"):
            self.add("BAD_STATUS", "stage.acquisition_execution", "must be NOT_IMPLEMENTED or IMPLEMENTED")
        limits = stage.get("authorized_limits")
        if not isinstance(limits, dict):
            return
        for name in ("network_requests", "payload_bytes"):
            if name not in limits:
                self.add("MISSING_FIELD", f"stage.authorized_limits.{name}", "required limit is absent")
            elif type(limits[name]) is not int or limits[name] < 0:
                self.add("WRONG_TYPE", f"stage.authorized_limits.{name}", "must be a non-negative integer")
            elif execution != "IMPLEMENTED" and limits[name] != 0:
                self.add("STAGE_LIMIT_BREACH", "stage.authorized_limits", "must be 0 while execution is NOT_IMPLEMENTED")

    def check_scope(self) -> None:
        sources = _get(self.doc, "candidate_scope.sources")
        if isinstance(sources, list) and sorted(_strings(sources)) != sorted(REQUIRED_SOURCES):
            self.add("SCOPE_MISMATCH", "candidate_scope.sources", "must be exactly the four candidate sources")
        elif isinstance(sources, list) and len(sources) != len(REQUIRED_SOURCES):
            self.add("SCOPE_MISMATCH", "candidate_scope.sources", "must be exactly the four candidate sources")

    def check_applies_to(self, value: Any, path: str, required: tuple[str, ...]) -> None:
        if not isinstance(value, list):
            self.add("WRONG_TYPE", path, "must list sources")
            return
        for item in value:
            if not (isinstance(item, str) and item in REQUIRED_SOURCES):
                self.add("BAD_APPLIES_TO", path, f"{item!r} is not one of the four sources")
        for source in required:
            if source not in value:
                self.add("BAD_APPLIES_TO", path, f"must include {source}")

    def check_shared_prerequisites(self) -> None:
        shared = self.doc.get("shared_prerequisites")
        if not isinstance(shared, list):
            return
        seen = set()
        for index, item in enumerate(shared):
            path = f"shared_prerequisites[{index}]"
            self.check_prerequisite(item, path)
            if isinstance(item, dict):
                identifier = item.get("id")
                seen.add(identifier if isinstance(identifier, str) else None)
                required = REQUIRED_SOURCES if identifier in REQUIRED_SHARED_PREREQUISITES else ()
                if "applies_to" not in item:
                    self.add("MISSING_FIELD", f"{path}.applies_to", "must list sources")
                else:
                    self.check_applies_to(item["applies_to"], f"{path}.applies_to", required)
                self.check_prerequisite_scope(item, path)
        for identifier in REQUIRED_SHARED_PREREQUISITES:
            if identifier not in seen:
                self.add("MISSING_REQUIRED_RECORD", "shared_prerequisites", f"{identifier} is required")

    def check_prerequisite_scope(self, item: dict, path: str) -> None:
        """A delegated approval names the sources, routes, and destinations it covers, in data."""
        identifier = item.get("id")
        if "scope" not in item:
            if identifier in AUTHORIZATION_PREREQUISITES and item.get("status") == "SATISFIED":
                self.add("MISSING_SCOPE", f"{path}.scope", f"a SATISFIED {identifier} must carry a machine-readable scope")
            return
        scope = item["scope"]
        if not isinstance(scope, dict):
            self.add("WRONG_TYPE", f"{path}.scope", "must be a mapping")
            return
        for key in sorted(set(map(str, scope)) - set(SCOPE_KEYS)):
            self.add("UNKNOWN_KEY", f"{path}.scope.{key}", "not a scope field")
        vocabularies = {"sources": REQUIRED_SOURCES, "routes": MODES, "destination_kinds": DESTINATION_KINDS}
        for key in SCOPE_KEYS:
            values = scope.get(key)
            if not (isinstance(values, list) and values):
                self.add("BAD_SCOPE", f"{path}.scope.{key}", "must be a non-empty list")
                continue
            for value in values:
                if not (isinstance(value, str) and value in vocabularies[key]):
                    self.add("BAD_SCOPE", f"{path}.scope.{key}", f"{value!r} is not one of {list(vocabularies[key])}")
        applies = _strings(item.get("applies_to"))
        for value in _strings(scope.get("sources")):
            if value not in applies:
                self.add("BAD_SCOPE", f"{path}.scope.sources", f"{value} is outside applies_to")

    def check_decisions(self) -> None:
        decisions = self.doc.get("human_decisions")
        if not isinstance(decisions, dict):
            return
        for identifier in REQUIRED_DECISIONS:
            if identifier not in decisions:
                self.add("MISSING_REQUIRED_RECORD", "human_decisions", f"{identifier} is required")
        for identifier, decision in decisions.items():
            path = f"human_decisions.{identifier}"
            if not isinstance(decision, dict):
                self.add("WRONG_TYPE", path, "must be a decision mapping")
                continue
            status = _status(decision)
            allowed = ("PENDING", "DECIDED", SCOPE_STATUS) if identifier == SCOPE_DECISION else ("PENDING", "DECIDED")
            if identifier == BATCH_SCOPE_DECISION:
                allowed += (DECISION_BATCH_SCOPE_STATUS,)
            if status not in allowed:
                self.add("BAD_STATUS", f"{path}.status", f"{decision.get('status')!r} is not allowed here")
            if "applies_to" not in decision:
                self.add("MISSING_FIELD", f"{path}.applies_to", "a decision names the sources it affects")
            else:
                self.check_applies_to(decision["applies_to"], f"{path}.applies_to", REQUIRED_DECISIONS.get(identifier, ()))

    def check_prerequisite(self, item: Any, path: str) -> None:
        if not isinstance(item, dict):
            self.add("WRONG_TYPE", path, "a prerequisite must be a mapping")
            return
        for name in ("id", "status", "statement", "owner"):
            if name not in item:
                self.add("MISSING_FIELD", f"{path}.{name}", "required prerequisite field is absent")
            elif not isinstance(item[name], str):
                self.add("WRONG_TYPE", f"{path}.{name}", "must be a string")
        if "status" in item and item["status"] not in ("OPEN", "SATISFIED"):
            self.add("BAD_STATUS", f"{path}.status", "a prerequisite is OPEN or SATISFIED")
        if "required_for_destination" in item:
            kind = item["required_for_destination"]
            if not (isinstance(kind, str) and kind in DESTINATION_KINDS):
                self.add("BAD_DESTINATION_KIND", f"{path}.required_for_destination", f"must be one of {list(DESTINATION_KINDS)}")
            elif item.get("id") != BUCKET_PREREQUISITE or kind != "S3":
                self.add("BAD_DESTINATION_KIND", f"{path}.required_for_destination", "only the raw bucket prerequisite narrows, and only to S3")
        elif item.get("id") == BUCKET_PREREQUISITE:
            self.add("MISSING_FIELD", f"{path}.required_for_destination", "the raw bucket prerequisite must say S3")

    # One dataset.

    def check_dataset(self, source: str, entry: Any) -> None:
        base = f"datasets.{source}"
        if not isinstance(entry, dict):
            self.add("WRONG_TYPE", base, "a dataset entry must be a mapping")
            return
        for label, paths in SPEC_FIELD_PATHS.items():
            for dotted in paths:
                if not _has(entry, dotted):
                    self.add("MISSING_FIELD", f"{base}.{dotted}", f"assignment field: {label}")
        for dotted in OTHER_DATASET_PATHS:
            if not _has(entry, dotted):
                self.add("MISSING_FIELD", f"{base}.{dotted}", "required field is absent")
        self.check_types(entry, DATASET_TYPES, base)
        for dotted, allowed in DATASET_STATUS_FIELDS.items():
            self.check_status_field(entry, dotted, allowed, f"{base}.{dotted}")
        for dotted in (
            "linkage_fields",
            "privacy",
            "known_limitations",
            "license_or_reuse_terms.bulk_data_terms",
            "license_or_reuse_terms.unresolved_questions",
        ):
            self.check_status_list(_get(entry, dotted), f"{base}.{dotted}")
        self.check_api_terms(_get(entry, "license_or_reuse_terms.api_service_terms"), base)
        for key in sorted(set(map(str, entry)) - DATASET_KEYS):
            self.add("UNKNOWN_KEY", f"{base}.{key}", "not a dataset field, so nothing validates it")
        if entry.get("owning_agent") != "dataset-engineer":
            self.add("BAD_OWNER", f"{base}.owning_agent", "must be dataset-engineer")
        self.check_links(entry, base)
        self.check_size(entry, base)
        self.check_integrity(entry, base)
        artifacts = self.check_artifacts(source, entry, base)
        self.check_local_claims(entry, base, artifacts)
        self.check_validation_commands(entry, base, artifacts)
        prerequisites = entry.get("prerequisites")
        if isinstance(prerequisites, list):
            for index, item in enumerate(prerequisites):
                self.check_prerequisite(item, f"{base}.prerequisites[{index}]")
        routes = entry.get("planned_acquisition_routes")
        if isinstance(routes, dict):
            for extra in set(map(str, routes)) - set(MODES):
                self.add("BAD_MODE", f"{base}.planned_acquisition_routes.{extra}", "unknown acquisition mode")
            for mode in MODES:
                if mode not in routes:
                    self.add("MISSING_FIELD", f"{base}.planned_acquisition_routes.{mode}", "each mode is declared")
                else:
                    self.check_route(source, entry, mode, routes[mode], f"{base}.planned_acquisition_routes.{mode}")

    def check_api_terms(self, terms: Any, base: str) -> None:
        path = f"{base}.license_or_reuse_terms.api_service_terms"
        if isinstance(terms, list):
            self.check_status_list(terms, path)
        elif isinstance(terms, dict) and "status" not in terms:
            self.add("MISSING_FIELD", f"{path}.status", "must be a status mapping or a list of them")

    def check_links(self, entry: dict, base: str) -> None:
        for group in ("source", "documentation"):
            links = _get(entry, f"official_links.{group}")
            if isinstance(links, list):
                for index, link in enumerate(links):
                    if not (isinstance(link, str) and link.startswith("https://")):
                        self.add("BAD_LINK", f"{base}.official_links.{group}[{index}]", "must be an https URL")

    def check_size(self, entry: dict, base: str) -> None:
        expected = _get(entry, "documented_upstream_release.expected_source_size")
        if isinstance(expected, dict) and expected.get("status") == "OBSERVED_INHERITED":
            bytes_value = expected.get("value_bytes")
            if "value_bytes" in expected and (type(bytes_value) is not int or bytes_value <= 0):
                self.add("BAD_SIZE", f"{base}.documented_upstream_release.expected_source_size", "must be positive")
            elif "value_bytes" not in expected and not _nonblank(expected.get("publisher_figure")):
                self.add("BAD_SIZE", f"{base}.documented_upstream_release.expected_source_size", "needs a size")

    def check_integrity(self, entry: dict, base: str) -> None:
        integrity = entry.get("integrity")
        if not isinstance(integrity, dict):
            return
        published = integrity.get("published_source_metadata")
        path = f"{base}.integrity.published_source_metadata"
        if isinstance(published, list):
            for index, item in enumerate(published):
                self.check_published_integrity(item, f"{path}[{index}]")
        elif isinstance(published, dict):
            if published.get("status") != "NONE_OBSERVED":
                self.add("MALFORMED_INTEGRITY", path, "a mapping here must have status NONE_OBSERVED")
        elif "published_source_metadata" in integrity:
            self.add("MALFORMED_INTEGRITY", path, "must be a list of records, or a NONE_OBSERVED status mapping")
        local = integrity.get("local_sha256")
        path = f"{base}.integrity.local_sha256"
        if isinstance(local, dict):
            status = local.get("status")
            if status == "COMPUTED_LOCALLY":
                if not (isinstance(local.get("value"), str) and SHA256_RE.match(local["value"])):
                    self.add("MALFORMED_INTEGRITY", path, "a local SHA-256 needs 64 lowercase hex characters")
            elif status != "PENDING_ACQUISITION":
                self.add("MALFORMED_INTEGRITY", path, "must be PENDING_ACQUISITION or COMPUTED_LOCALLY")
        elif "local_sha256" in integrity:
            self.add("MALFORMED_INTEGRITY", path, "must be a status mapping, kept apart from published metadata")

    def check_published_integrity(self, item: Any, path: str) -> None:
        if not isinstance(item, dict):
            self.add("MALFORMED_INTEGRITY", path, "must be a mapping")
            return
        kind, value = item.get("kind"), item.get("value")
        if kind == "MD5":
            if not (isinstance(value, str) and MD5_RE.match(value)):
                self.add("MALFORMED_INTEGRITY", path, "MD5 needs 32 lowercase hex characters")
        elif kind == "SHA256":
            if not (isinstance(value, str) and SHA256_RE.match(value)):
                self.add("MALFORMED_INTEGRITY", path, "SHA-256 needs 64 lowercase hex characters")
        elif kind == "ETAG":
            if not (isinstance(value, str) and ETAG_RE.match(value)):
                self.add("MALFORMED_INTEGRITY", path, "ETag needs its quoted header form")
            if item.get("is_cryptographic_content_checksum") is not False:
                self.add("ETAG_AS_CHECKSUM", path, "an ETag is never a cryptographic content checksum")
        else:
            self.add("MALFORMED_INTEGRITY", path, f"unknown integrity kind {kind!r}")

    def check_artifacts(self, source: str, entry: dict, base: str) -> set[str]:
        artifacts = entry.get("locally_acquired_artifacts")
        ids: set[str] = set()
        if not isinstance(artifacts, list):
            return ids
        implemented = _get(self.doc, "stage.acquisition_execution") == "IMPLEMENTED"
        for index, artifact in enumerate(artifacts):
            path = f"{base}.locally_acquired_artifacts[{index}]"
            if not implemented:
                self.add("ARTIFACT_BEFORE_EXECUTION", path, "acquisition execution is NOT_IMPLEMENTED")
            if not isinstance(artifact, dict):
                self.add("WRONG_TYPE", path, "an artifact must be a mapping")
                continue
            if _nonblank(artifact.get("artifact_id")):
                if isinstance(artifact["artifact_id"], str) and artifact["artifact_id"] in ids:
                    # References resolve within this dataset's list, so a repeated id here is ambiguous.
                    self.add("DUPLICATE_ARTIFACT_ID", f"{path}.artifact_id", "artifact_id repeats within this dataset's artifacts")
                ids.add(artifact["artifact_id"])
            for name in ("artifact_id", "acquisition_mode", "byte_size", "retrieved_at", "retrieval_evidence"):
                if name not in artifact:
                    self.add("MISSING_FIELD", f"{path}.{name}", "required artifact field is absent")
            size = artifact.get("byte_size")
            if "byte_size" in artifact and (type(size) is not int or size <= 0):
                self.add("WRONG_TYPE", f"{path}.byte_size", "must be a positive integer")
            elif "byte_size" in artifact:
                self._artifact_bytes += size
            retrieved = artifact.get("retrieved_at")
            if "retrieved_at" in artifact and not (isinstance(retrieved, str) and UTC_TIME_RE.match(retrieved)):
                self.add("WRONG_TYPE", f"{path}.retrieved_at", "must be a UTC YYYY-MM-DDTHH:MM:SSZ string")
            evidence = artifact.get("retrieval_evidence")
            if "retrieval_evidence" in artifact:
                if not self.check_path_form(evidence, f"{path}.retrieval_evidence"):
                    pass
                elif not evidence.startswith(EVIDENCE_PATH_PREFIX):
                    self.add("BAD_EVIDENCE", f"{path}.retrieval_evidence", f"must be a path under {EVIDENCE_PATH_PREFIX}")
                elif evidence.startswith(NON_AUTHORIZING_PREFIXES):
                    self.add("NON_AUTHORIZING_EVIDENCE", f"{path}.retrieval_evidence", "records no acquisition")
                elif not self.path_exists(evidence):
                    self.add("BAD_EVIDENCE", f"{path}.retrieval_evidence", f"{evidence} does not exist")
            self.check_provenance(artifact, path, _get(entry, "documented_upstream_release.release_id.value"))
        return ids

    def check_provenance(self, record: dict, path: str, release_id: Any) -> None:
        """Apply the bulk and API attribution rule to an artifact or real sample."""
        mode = record.get("acquisition_mode")
        provenance = _mapping(record.get("provenance"))
        if "provenance" in record and not isinstance(record["provenance"], dict):
            self.add("WRONG_TYPE", f"{path}.provenance", "must be a mapping")
        if mode == "LIVE_API" and record.get("sample_kind") == API_SAMPLE_KIND:
            # A multi-record sample holds one capture time and one stored-body hash per record, in provenance.records.
            self.reject_release_attribution(record, path)
            if "capture_batch_id" not in provenance:
                self.add("MISSING_FIELD", f"{path}.provenance.capture_batch_id", "API capture provenance needs this field")
            entries = provenance.get("records")
            for index, entry in enumerate(entries if isinstance(entries, list) else ()):
                where = f"{path}.provenance.records[{index}]"
                if not isinstance(entry, dict):
                    self.add("WRONG_TYPE", where, "must be a mapping")
                    continue
                for name in ("request_doi", "retrieved_at", "raw_body_sha256"):
                    if name not in entry:
                        self.add("MISSING_FIELD", f"{where}.{name}", "API capture provenance needs this field")
                self.check_digest(entry, "raw_body_sha256", where)
        elif mode == "LIVE_API" and record.get("sample_kind") == CR_SAMPLE_KIND:
            # Phase 4G: a multi-record part holds one capture time and one raw-body hash per record, in its provenance.jsonl.
            self.reject_release_attribution(record, path)
            if "capture_batch_id" not in provenance:
                self.add("MISSING_FIELD", f"{path}.provenance.capture_batch_id", "API capture provenance needs this field")
        elif mode == "LIVE_API" and record.get("sample_kind") == OP_SAMPLE_KIND:
            # 4K-POST-DSE-8: a projection of one private body. The body hash and the UTC retrieval DATE (never a time) are in
            # provenance and the sidecar; check_orcid_projection_sample checks them.
            self.reject_release_attribution(record, path)
            if "capture_batch_id" not in provenance:
                self.add("MISSING_FIELD", f"{path}.provenance.capture_batch_id", "API capture provenance needs this field")
        elif mode == "LIVE_API":
            self.reject_release_attribution(record, path)
            for name in ("capture_batch_id", "retrieved_at", "raw_body_sha256"):
                if name not in record and name not in provenance:
                    self.add("MISSING_FIELD", f"{path}.{name}", "API capture provenance needs this field")
            self.check_digest(record, "raw_body_sha256", path)
        elif mode == "BULK_EXTRACT":
            for name in ("release_id", "file_sha256"):
                if name not in record and name not in provenance:
                    self.add("MISSING_FIELD", f"{path}.{name}", "bulk provenance needs this field")
            actual = record.get("release_id", provenance.get("release_id"))
            if actual is not None and actual != release_id:
                self.add("BULK_RELEASE_MISMATCH", f"{path}.release_id", "must equal the documented release")
            self.check_digest(record, "file_sha256", path)
        else:
            self.add("BAD_MODE", f"{path}.acquisition_mode", "must be BULK_EXTRACT or LIVE_API")

    def check_digest(self, record: dict, name: str, path: str) -> None:
        value = record.get(name, _mapping(record.get("provenance")).get(name))
        if value is not None and not (isinstance(value, str) and SHA256_RE.match(value)):
            self.add("MALFORMED_INTEGRITY", f"{path}.{name}", "needs 64 lowercase hex characters")

    def bulk_release_identifiers(self) -> tuple[set[str], set[str]]:
        """Return release identifiers, matched as substrings, and labels, matched exactly."""
        if self._release_identifiers is not None:
            return self._release_identifiers
        identifiers: set[str] = set()
        labels: set[str] = set()
        datasets = self.doc.get("datasets")
        for entry in datasets.values() if isinstance(datasets, dict) else ():
            value = _get(entry, "documented_upstream_release.release_id.value")
            if _nonblank(value):
                identifiers.add(value)
            binding = _get(entry, "planned_acquisition_routes.bulk_extract.release_binding.release_id")
            if _nonblank(binding):
                identifiers.add(binding)
            label = _get(entry, "documented_upstream_release.partition_label")
            if _nonblank(label):
                labels.add(label)
        self._release_identifiers = (identifiers, labels)
        return self._release_identifiers

    def names_a_release(self, value: str, key: str = "") -> bool:
        identifiers, labels = self.bulk_release_identifiers()
        if "snapshot=" in value or any(item in value for item in identifiers):
            return True
        if key in SOURCE_TIME_KEYS and (DATE_RE.match(value) or UTC_TIME_RE.match(value)):
            return False
        return value in labels

    def reject_release_attribution(
        self, node: Any, path: str, code: str = "API_RELEASE_ATTRIBUTION", key: str = ""
    ) -> None:
        """Reject a release named by key or by value, at any depth."""
        if isinstance(node, dict):
            for key, child in node.items():
                child_path = f"{path}.{key}"
                if RELEASE_KEY.search(str(key)):
                    self.add(code, child_path, "this record cannot carry a release")
                self.reject_release_attribution(child, child_path, code, str(key))
        elif isinstance(node, list):
            for index, child in enumerate(node):
                self.reject_release_attribution(child, f"{path}[{index}]", code, key)
        elif isinstance(node, str) and self.names_a_release(node, key):
            self.add(code, path, "this value names a bulk release or snapshot partition")

    def check_local_claims(self, entry: dict, base: str, artifacts: set[str]) -> None:
        """A locally observed value must point at an artifact that exists in the manifest."""

        def visit(node: Any, path: str) -> None:
            if isinstance(node, dict):
                artifact_id = node.get("artifact_id")
                if _status(node) in LOCAL_STATUSES and not (isinstance(artifact_id, str) and artifact_id in artifacts):
                    self.add("FABRICATED_LOCAL_CLAIM", path, "no matching locally acquired artifact exists")
                for key, child in node.items():
                    visit(child, f"{path}.{key}")
            elif isinstance(node, list):
                for index, child in enumerate(node):
                    visit(child, f"{path}[{index}]")

        visit(entry, base)

    def check_validation_commands(self, entry: dict, base: str, artifacts: set[str]) -> None:
        commands = entry.get("validation_commands")
        if not isinstance(commands, list):
            return
        for index, item in enumerate(commands):
            path = f"{base}.validation_commands[{index}]"
            if not isinstance(item, dict):
                self.add("WRONG_TYPE", path, "a validation command must be a mapping")
                continue
            for name in ("command", "applies_to", "run_status"):
                if name not in item:
                    self.add("MISSING_FIELD", f"{path}.{name}", "required field is absent")
            run_status = item.get("run_status")
            if run_status == "NOT_YET_RUN":
                if not _nonblank(item.get("next_step")):
                    self.add("MISSING_NEXT_STEP", path, "a pending command needs a next_step")
            elif run_status == "OBSERVED_SAMPLE_ONLY":
                # Run only on the retained samples (never on a bulk dump); it must cite the evidence file that records the run.
                if not _nonblank(item.get("observed_in")):
                    self.add("UNRUN_COMMAND_CLAIMED", path, "OBSERVED_SAMPLE_ONLY needs an observed_in citation")
            elif not artifacts or "evidence" not in item:
                self.add("UNRUN_COMMAND_CLAIMED", path, "a pending artifact's command must be NOT_YET_RUN")

    def check_route(self, source: str, entry: dict, mode: str, route: Any, path: str) -> None:
        if not isinstance(route, dict):
            self.add("WRONG_TYPE", path, "a route must be a mapping")
            return
        expected_mode = {"bulk_extract": "BULK_EXTRACT", "live_api": "LIVE_API"}[mode]
        if route.get("mode") != expected_mode:
            self.add("BAD_MODE", f"{path}.mode", f"must be {expected_mode}")
        if mode == "live_api":
            self.reject_release_attribution(route, path)
        status = _status(route)
        identity_key = "release_binding" if mode == "bulk_extract" else "capture_identity"
        allowed = set(ACTIVE_ROUTE_FIELDS) | set(OPTIONAL_ROUTE_FIELDS) | {"evidence", "observed_service_limits", identity_key}
        for key in sorted(set(map(str, route)) - (NOT_PLANNED_ROUTE_KEYS if status == "NOT_PLANNED" else allowed)):
            self.add("UNKNOWN_KEY", f"{path}.{key}", "not a field of this route, so nothing validates it")
        if status == "NOT_PLANNED":
            return
        if status not in PLANNED_STATUSES and status != "APPROVED":
            self.add("BAD_STATUS", f"{path}.status", "route status is not in the route vocabulary")
        for name in ACTIVE_ROUTE_FIELDS:
            if name not in route:
                self.add("MISSING_FIELD", f"{path}.{name}", "required route field is absent")
        for name, expected in ROUTE_TYPES.items():
            if name in route and not isinstance(route[name], expected):
                self.add("WRONG_TYPE", f"{path}.{name}", f"has type {type(route[name]).__name__}")
        for name, allowed in ROUTE_STATUS_FIELDS.items():
            if name in route:
                self.check_status_field(route, name, allowed, f"{path}.{name}")
        for name in ("distribution_routes", "required_acquisition_evidence", "observed_service_limits"):
            self.check_status_list(route.get(name), f"{path}.{name}")
        if "deferred_downstream_requirements" in route:
            if not isinstance(route["deferred_downstream_requirements"], list):
                self.add("WRONG_TYPE", f"{path}.deferred_downstream_requirements", "must be a list")
            self.check_status_list(route["deferred_downstream_requirements"], f"{path}.deferred_downstream_requirements")
        if "acquisition_destination" in route:
            self.check_destination(entry, mode, route["acquisition_destination"], f"{path}.acquisition_destination")
        if "proposed_first_execution_profile" in route:
            profile = route["proposed_first_execution_profile"]
            if not isinstance(profile, dict):
                self.add("WRONG_TYPE", f"{path}.proposed_first_execution_profile", "must be a mapping")
            elif profile.get("status") != "PROPOSED":
                self.add("BAD_STATUS", f"{path}.proposed_first_execution_profile", "a profile is PROPOSED, never an authorization")
        if "observed_service_limits" in route and not isinstance(route["observed_service_limits"], list):
            self.add("WRONG_TYPE", f"{path}.observed_service_limits", "must be a list")
        for index, item in enumerate(route.get("observed_service_limits") or []):
            if _status(item) not in ("OBSERVED_INHERITED", "OBSERVED_DOCUMENTED") and isinstance(item, dict) and "status" in item:
                self.add("BAD_STATUS", f"{path}.observed_service_limits[{index}]", "must be an observation")
        self.check_decision_refs(source, route, path)
        if isinstance(route.get("prerequisites"), list):
            for index, item in enumerate(route["prerequisites"]):
                self.check_prerequisite(item, f"{path}.prerequisites[{index}]")
        for name, problems_for in (
            ("required_acquisition_evidence", rate_decision_problems),
            ("distribution_routes", http_metadata_problems),
        ):
            special = PROJECT_RISK_STATUS if name == "required_acquisition_evidence" else HTTP_METADATA_STATUS
            for index, item in enumerate(route.get(name) if isinstance(route.get(name), list) else []):
                if _status(item) == special:
                    for problem in problems_for(self.doc, source, mode, route, item):
                        self.add("BAD_SPECIAL_STATUS", f"{path}.{name}[{index}]", problem)
        for index, item in enumerate(route.get("required_acquisition_evidence") if isinstance(route.get("required_acquisition_evidence"), list) else []):
            if _status(item) == PROJECT_RISK_STATUS and isinstance(item, dict):
                for number, reviewed in enumerate(item.get("reviewed_sources") if isinstance(item.get("reviewed_sources"), list) else []):
                    evidence_path = reviewed.get("evidence_path") if isinstance(reviewed, dict) else None
                    where = f"{path}.required_acquisition_evidence[{index}].reviewed_sources[{number}].evidence_path"
                    if isinstance(evidence_path, str) and self.check_path_form(evidence_path, where) and not self.path_exists(evidence_path):
                        self.add("BAD_EVIDENCE", where, f"{evidence_path} does not exist")
        for index, item in enumerate(route.get("required_acquisition_evidence") if isinstance(route.get("required_acquisition_evidence"), list) else []):
            if isinstance(item, dict) and item.get("item") == LICENSING_ITEM and _status(item) not in UNKNOWN_STATUSES:
                self.check_licensing_review(item, f"{path}.required_acquisition_evidence[{index}]")
        if isinstance(route.get("required_acquisition_evidence"), list):
            for index, item in enumerate(route["required_acquisition_evidence"]):
                if isinstance(item, dict) and not _nonblank(item.get("item")):
                    self.add("MISSING_FIELD", f"{path}.required_acquisition_evidence[{index}]", "needs an item name")
                elif _status(item) == "RESOLVED_AT_ACQUISITION" and item["item"] not in ACQUISITION_RESOLVED_ITEMS:
                    self.add(
                        "BAD_STATUS",
                        f"{path}.required_acquisition_evidence[{index}]",
                        "this fact can be learned before acquisition, so it cannot be deferred",
                    )
        if "s3_raw_prefix" in route:
            self.check_raw_prefix(entry, mode, route["s3_raw_prefix"], f"{path}.s3_raw_prefix")
        if mode == "bulk_extract":
            self.check_bulk_binding(entry, route, path)
        else:
            self.check_capture_identity(route, path)

    def check_licensing_review(self, item: dict, path: str) -> None:
        """A licensing review is source-linked and states its excerpt, summary, reader, kind, and limits.

        It does not claim a full page capture, a local fetch, a human read, or a legal conclusion.
        """
        if item.get("page_url") != LICENSING_URL:
            self.add("BAD_LICENSING_REVIEW", f"{path}.page_url", f"must be {LICENSING_URL}")
        if item.get("quote") != LICENSING_EXCERPT:
            self.add("BAD_LICENSING_REVIEW", f"{path}.quote", "must be the short exact excerpt, not a paraphrase")
        for key in ("statement", "limitations"):
            if not _nonblank(item.get(key)):
                self.add("BAD_LICENSING_REVIEW", f"{path}.{key}", "a licensing review needs an accurate summary and explicit limitations")
        evidence = item.get("evidence")
        if _status(item) != "OBSERVED_DOCUMENTED":
            self.add("BAD_LICENSING_REVIEW", f"{path}.status", "a recorded licensing review is OBSERVED_DOCUMENTED")
        elif isinstance(evidence, dict) and evidence.get("evidence_kind") not in DOCUMENTED_EVIDENCE_KINDS:
            self.add("BAD_LICENSING_REVIEW", f"{path}.evidence.evidence_kind", "must say whether this is a supplied summary or extracted page text")

    def check_destination(self, entry: dict, mode: str, node: Any, path: str) -> None:
        if not isinstance(node, dict):
            self.add("WRONG_TYPE", path, "must be a mapping")
            return
        for key in sorted(set(map(str, node)) - DESTINATION_KEYS):
            self.add("UNKNOWN_KEY", f"{path}.{key}", "not a field of a destination")
        if node.get("status") not in POLICY_STATUSES:
            self.add("BAD_STATUS", f"{path}.status", "a destination is PROPOSED, PENDING_DECISION, or DECIDED")
        kind = node.get("kind")
        if not (isinstance(kind, str) and kind in DESTINATION_KINDS):
            self.add("BAD_DESTINATION_KIND", f"{path}.kind", f"must be one of {list(DESTINATION_KINDS)}")
            return
        if kind == "S3":
            if "path" in node:
                self.add("BAD_DESTINATION", f"{path}.path", "an S3 destination uses s3_raw_prefix, not a path")
            return
        problem = local_cache_path_problem(node.get("path"))
        if problem:
            self.add("BAD_LOCAL_PATH", f"{path}.path", problem)
            return
        source = str(next((k for k, v in _mapping(self.doc.get("datasets")).items() if v is entry), ""))
        if source and not node["path"].startswith(f"{LOCAL_CACHE_ROOT}{source}/"):
            self.add("BAD_LOCAL_PATH", f"{path}.path", f"must be under {LOCAL_CACHE_ROOT}{source}/")
        label = _get(entry, "documented_upstream_release.partition_label")
        if mode == "bulk_extract" and source and node["path"] != f"{LOCAL_CACHE_ROOT}{source}/{label}/":
            self.add("BAD_LOCAL_PATH", f"{path}.path", "a bulk destination is datasets/cache/<source>/<partition_label>/")

    def check_decision_refs(self, source: str, route: dict, path: str) -> None:
        references = route.get("decision_refs")
        if not isinstance(references, list):
            return
        if _status(route) == "PROPOSED_PENDING_DECISION" and not references:
            self.add("MISSING_FIELD", f"{path}.decision_refs", "a pending route must name its decision")
        decisions = _mapping(self.doc.get("human_decisions"))
        for reference in references:
            if not (isinstance(reference, str) and reference in decisions):
                self.add("UNKNOWN_DECISION", f"{path}.decision_refs", f"{reference!r} is not a human decision")
            elif source not in _strings(_get(decisions[reference], "applies_to")):
                self.add("DECISION_LINK_MISMATCH", f"{path}.decision_refs", f"{reference} does not apply to {source}")

    def check_capture_identity(self, route: dict, path: str) -> None:
        identity = route.get("capture_identity")
        if "capture_identity" not in route:
            self.add("MISSING_FIELD", f"{path}.capture_identity", "an API mode uses capture identity")
            return
        if not isinstance(identity, dict):
            self.add("WRONG_TYPE", f"{path}.capture_identity", "must be a mapping")
            return
        if identity.get("capture_id_field") != "captureBatchId":
            self.add("MISSING_FIELD", f"{path}.capture_identity.capture_id_field", "must be captureBatchId")
        fields = identity.get("record_provenance_fields")
        if not isinstance(fields, list):
            self.add("WRONG_TYPE", f"{path}.capture_identity.record_provenance_fields", "must be a list")
            return
        for item in fields:
            if RELEASE_KEY.search(str(item)) or str(item) in BULK_ONLY_FIELD_NAMES:
                self.add("API_RELEASE_ATTRIBUTION", f"{path}.capture_identity", f"{item!r} is a release field")

    def check_raw_prefix(self, entry: dict, mode: str, prefix: Any, path: str) -> None:
        if not (isinstance(prefix, str) and RAW_PREFIX_RE.match(prefix)):
            self.add("BAD_RAW_PREFIX", path, "must start s3://${RAW_BUCKET}/ and end with /")
            return
        unknown = set(PLACEHOLDER_TOKEN_RE.findall(prefix)) - ALLOWED_PREFIX_TOKENS
        if unknown:
            self.add("BAD_RAW_PREFIX", path, f"unknown placeholder {sorted(unknown)}")
        if mode == "bulk_extract":
            label = _get(entry, "documented_upstream_release.partition_label")
            if f"/snapshot={label}/" not in prefix:
                self.add("BAD_RAW_PREFIX", path, "a bulk prefix needs its snapshot partition")
        elif "capture_batch_id=${CAPTURE_BATCH_ID}" not in prefix:
            self.add("BAD_RAW_PREFIX", path, "an API prefix needs capture_batch_id=${CAPTURE_BATCH_ID}")

    def check_bulk_binding(self, entry: dict, route: dict, path: str) -> None:
        if "release_binding" in route and not isinstance(route["release_binding"], dict):
            self.add("WRONG_TYPE", f"{path}.release_binding", "must be a mapping")
        release = _get(route, "release_binding.release_id")
        if not _nonblank(release):
            self.add("BULK_WITHOUT_RELEASE", f"{path}.release_binding.release_id", "a bulk mode needs its release")
            return
        documented = _get(entry, "documented_upstream_release.release_id.value")
        if release != documented:
            self.add("BULK_RELEASE_MISMATCH", f"{path}.release_binding.release_id", "must equal the documented release")
        if "releaseId" not in _strings(_get(route, "release_binding.record_provenance_fields")):
            self.add("MISSING_FIELD", f"{path}.release_binding.record_provenance_fields", "must name releaseId")

    # Samples.

    def check_samples(self) -> None:
        self.check_limit_declaration()
        self.check_sample_sizes()
        sidecar = self.load_sidecar()
        registered: set[str] = set()
        counts: dict[str, int] = {}
        listing = self.doc.get("synthetic_fixtures")
        if isinstance(listing, list):
            by_id: dict[str, dict] = {}
            for index, item in enumerate(sidecar):
                if isinstance(item, dict) and isinstance(item.get("id"), str):
                    by_id[item["id"]] = item
                else:
                    self.add("BAD_SIDECAR", f"sidecar fixtures[{index}]", "needs a mapping with a string id")
            listed_ids = set()
            for index, item in enumerate(listing):
                path = f"synthetic_fixtures[{index}]"
                if not isinstance(item, dict):
                    self.add("WRONG_TYPE", path, "a fixture entry must be a mapping")
                    continue
                identifier = item.get("id")
                if not isinstance(identifier, str):
                    self.add("WRONG_TYPE", f"{path}.id", "must be a string")
                    continue
                listed_ids.add(identifier)
                self.check_fixture_labels(item, path)
                if isinstance(item.get("path"), str):
                    registered.add(item["path"])
                detail = by_id.get(identifier)
                if detail is None:
                    self.add("FIXTURE_NOT_IN_SIDECAR", path, f"{identifier} has no sidecar entry")
                    continue
                self.check_fixture_detail(item, detail, path, counts)
            for extra in set(by_id) - listed_ids:
                self.add("FIXTURE_NOT_IN_MANIFEST", "synthetic_fixtures", f"sidecar entry {extra} is not listed")
        for source, count in sorted(counts.items()):
            if count > MAX_SYNTHETIC_RECORDS_PER_SOURCE:
                self.add(
                    "SAMPLE_RECORD_LIMIT",
                    f"synthetic records for {source}",
                    f"{count} exceeds {MAX_SYNTHETIC_RECORDS_PER_SOURCE}",
                )
        registered |= self.check_real_samples()
        self.check_unregistered(registered)

    def check_limit_declaration(self) -> None:
        limits = self.doc.get("sample_limits")
        if not isinstance(limits, dict):
            return
        expected = {
            "max_synthetic_records_per_source": MAX_SYNTHETIC_RECORDS_PER_SOURCE,
            "max_bytes_per_sample_file": MAX_BYTES_PER_SAMPLE_FILE,
            "max_total_sample_bytes": MAX_TOTAL_SAMPLE_BYTES,
            "authority": SAMPLE_LIMIT_AUTHORITY,
        }
        for name, value in expected.items():
            if limits.get(name) != value:
                self.add("SAMPLE_LIMIT_CHANGED", f"sample_limits.{name}", f"must equal {value!r} at this stage")

    def check_sample_sizes(self) -> None:
        total = 0
        for path, content in sorted(self.samples.items()):
            total += len(content)
            if len(content) > MAX_BYTES_PER_SAMPLE_FILE:
                self.add("SAMPLE_FILE_TOO_LARGE", path, f"{len(content)} bytes exceeds {MAX_BYTES_PER_SAMPLE_FILE}")
        if total > MAX_TOTAL_SAMPLE_BYTES:
            self.add("SAMPLE_TOTAL_TOO_LARGE", SAMPLES_PREFIX, f"{total} bytes exceeds {MAX_TOTAL_SAMPLE_BYTES}")

    def load_sidecar(self) -> list:
        path = self.doc.get("synthetic_fixture_sidecar")
        if not isinstance(path, str):
            return []
        content = self.samples.get(path)
        if content is None:
            self.add("MISSING_SIDECAR", "synthetic_fixture_sidecar", f"{path} is absent")
            return []
        try:
            sidecar = _parse_sidecar(content)
        except (yaml.YAMLError, UnicodeDecodeError) as exc:
            code = "DUPLICATE_KEY" if isinstance(exc, DuplicateKeyError) else "BAD_SIDECAR"
            self.add(code, path, str(exc))
            return []
        if not isinstance(sidecar, dict) or sidecar.get("sidecar_schema_version") != SIDECAR_SCHEMA:
            self.add("BAD_SIDECAR", path, f"needs sidecar_schema_version {SIDECAR_SCHEMA}")
            return []
        fixtures = sidecar.get("fixtures")
        if not isinstance(fixtures, list):
            self.add("BAD_SIDECAR", path, "needs a fixtures list")
            return []
        return fixtures

    def check_fixture_labels(self, item: dict, path: str) -> None:
        if item.get("classification") != "SYNTHETIC_FIXTURE":
            self.add("FIXTURE_MISLABELLED", f"{path}.classification", "must be SYNTHETIC_FIXTURE")
        if item.get("counts_as_real_linkage") is not False:
            self.add("FIXTURE_MISLABELLED", f"{path}.counts_as_real_linkage", "must be boolean false")
        fixture_path = item.get("path")
        if not (isinstance(fixture_path, str) and fixture_path.startswith(FIXTURES_PREFIX)):
            self.add("FIXTURE_MISLABELLED", f"{path}.path", f"must be under {FIXTURES_PREFIX}")
        else:
            self.check_path_form(fixture_path, f"{path}.path")
        source = item.get("source")
        if not (isinstance(source, str) and (source in REQUIRED_SOURCES or source == "multiple")):
            self.add("UNKNOWN_SOURCE", f"{path}.source", f"{source!r} is not a candidate source or multiple")

    def check_fixture_detail(self, item: dict, detail: dict, path: str, counts: dict[str, int]) -> None:
        side = f"sidecar:{item.get('id')}"
        self.check_fixture_labels(detail, side)
        for name, expected in (("synthetic", True), ("fictional_people", True), ("real_snapshot_claim", False)):
            if detail.get(name) is not expected:
                self.add("FIXTURE_MISLABELLED", f"{side}.{name}", f"must be boolean {expected}")
        for name in ("path", "source", "classification", "counts_as_real_linkage"):
            if detail.get(name) != item.get(name):
                self.add("FIXTURE_MISLABELLED", f"{side}.{name}", "disagrees with the manifest entry")
        fixture_path = detail.get("path")
        content = self.samples.get(fixture_path) if isinstance(fixture_path, str) else None
        if content is None:
            self.add("MISSING_FILE", path, f"{fixture_path} is absent")
            return
        if detail.get("byte_size") != len(content):
            self.add("FIXTURE_DRIFT", f"{side}.byte_size", f"actual size is {len(content)}")
        if detail.get("sha256") != hashlib.sha256(content).hexdigest():
            self.add("FIXTURE_DRIFT", f"{side}.sha256", "does not match the file bytes")
        actual = self.count_and_check_records(detail, content, side)
        if actual is None:
            return
        for source, count in actual.items():
            counts[source] = counts.get(source, 0) + count
        if detail.get("records_by_source") != actual:
            self.add("FIXTURE_DRIFT", f"{side}.records_by_source", f"actual counts are {actual}")
        self.check_fixture_namespaces(detail, content, side)

    def count_and_check_records(self, detail: dict, content: bytes, side: str) -> Optional[dict[str, int]]:
        fixture_path = str(detail.get("path"))
        try:
            text = content.decode("utf-8")
        except UnicodeDecodeError as exc:
            self.add("FIXTURE_PARSE_ERROR", side, str(exc))
            return None
        if fixture_path.endswith(".xml"):
            return self.check_xml_fixture(text, side)
        if fixture_path.endswith(".jsonl"):
            source = str(detail.get("source"))
            return self.check_jsonl_fixture(text, source, side, source == "multiple")
        self.add("FIXTURE_PARSE_ERROR", side, "unsupported fixture format")
        return None

    def check_xml_fixture(self, text: str, side: str) -> Optional[dict[str, int]]:
        if "<!DOCTYPE" in text or "<!ENTITY" in text:
            self.add("FIXTURE_PARSE_ERROR", side, "a fixture may not declare a DOCTYPE or entity")
            return None
        if XML_SYNTHETIC_MARK not in text:
            self.add("FIXTURE_MISLABELLED", side, "the XML header lacks the synthetic marker")
        try:
            root = ET.fromstring(text)
        except ET.ParseError as exc:
            self.add("FIXTURE_PARSE_ERROR", side, str(exc))
            return None
        for element in root.iter():
            if element.tag in ("author", "editor") and not (element.text or "").startswith(FIXTURE_NAME_PREFIX):
                self.add("FIXTURE_NOT_FICTIONAL", side, f"person name lacks the {FIXTURE_NAME_PREFIX!r} prefix")
            self.check_xml_release(element, side)
        for record in root:
            if "key" not in record.attrib:
                self.add("FIXTURE_PARSE_ERROR", side, "each child of the root must be a keyed record")
            elif not FIXTURE_DBLP_KEY_RE.match(record.attrib["key"]):
                self.add("FIXTURE_REAL_IDENTIFIER", side, f"{record.attrib['key']} is outside the fixture key namespace")
            for child in record:
                # Only a title may hold markup, and no keyed record may sit inside it.
                nested = any("key" in inner.attrib for inner in child.iter())
                if nested or (len(child) and child.tag != "title"):
                    self.add("FIXTURE_PARSE_ERROR", side, "records are flat, so a wrapper cannot hide records")
        return {"dblp": len(list(root))}

    def check_xml_release(self, element: ET.Element, side: str) -> None:
        """Apply the release rule to XML: names by key, values by content."""
        labels = self.bulk_release_identifiers()[1]
        for name in (element.tag, *element.attrib):
            if RELEASE_KEY.search(name):
                self.add("FIXTURE_REAL_SNAPSHOT_CLAIM", side, f"{name} names a release")
        for value in (element.text, element.tail, *element.attrib.values()):
            if value and (self.names_a_release(value) or any(label in value for label in labels)):
                self.add("FIXTURE_REAL_SNAPSHOT_CLAIM", side, f"{value.strip()!r} names a release")

    def check_jsonl_fixture(self, text: str, source: str, side: str, capture: bool) -> Optional[dict[str, int]]:
        counts: dict[str, int] = {}
        for number, line in enumerate(text.splitlines(), start=1):
            if not line.strip():
                continue
            where = f"{side}#{number}"
            try:
                record = json.loads(line)
            except json.JSONDecodeError as exc:
                self.add("FIXTURE_PARSE_ERROR", where, str(exc))
                return None
            if not isinstance(record, dict):
                self.add("FIXTURE_PARSE_ERROR", where, "a record must be a JSON object")
                return None
            if record.get("synthetic") is not True or record.get("counts_as_real_linkage") is not False:
                self.add("FIXTURE_MISLABELLED", where, "needs synthetic true and counts_as_real_linkage false")
            self.check_record_content(record, where, source)
            self.check_envelope(record, where, capture)
            owner = source
            if capture:
                source_type = record.get("sourceType")
                owner = source_type.lower() if isinstance(source_type, str) else "(none)"
                if owner not in REQUIRED_SOURCES:
                    self.add("UNKNOWN_SOURCE", f"{where}.sourceType", f"{source_type!r} is not a candidate source")
            counts[owner] = counts.get(owner, 0) + 1
        return counts

    def check_record_content(self, node: Any, where: str, source: str) -> None:
        if isinstance(node, dict):
            for key, child in node.items():
                if key in BANNED_FIXTURE_KEYS:
                    self.add("FIXTURE_BANNED_FIELD", f"{where}.{key}", "this field may not appear in a sample")
                self.check_person_name(str(key), child, where)
                if source == "openalex" and key in ("id", "openalex"):
                    if not (isinstance(child, str) and child.startswith(FIXTURE_OPENALEX_PREFIX)):
                        self.add("FIXTURE_REAL_IDENTIFIER", f"{where}.{key}", "outside the fixture OpenAlex namespace")
                self.check_record_content(child, where, source)
        elif isinstance(node, list):
            for child in node:
                self.check_record_content(child, where, source)

    def check_person_name(self, key: str, value: Any, where: str) -> None:
        if value is None:
            return
        named = NAME_KEY_RE.search(key) is not None
        strings = [value] if isinstance(value, str) else [item for item in value if isinstance(item, str)] if isinstance(value, list) else []
        if key in PERSON_STRING_KEYS and any(not item.startswith(FIXTURE_NAME_PREFIX) for item in strings):
            self.add("FIXTURE_NOT_FICTIONAL", f"{where}.{key}", "a name lacks the fixture prefix")
        elif named and not (isinstance(value, str) and value.startswith(FIXTURE_NAME_PREFIX)):
            self.add("FIXTURE_NOT_FICTIONAL", f"{where}.{key}", "a name lacks the fixture prefix")

    def check_envelope(self, record: dict, where: str, capture: bool) -> None:
        mode = record.get("acquisitionMode")
        if mode == "LIVE_API":
            self.reject_release_attribution(record, where)
            self.check_live_envelope(record, where)
        elif mode == "BULK_EXTRACT":
            rest = {key: value for key, value in record.items() if key not in ("releaseId", "fileUri")}
            self.reject_release_attribution(rest, where, "FIXTURE_REAL_SNAPSHOT_CLAIM")
            self.check_bulk_envelope(record, where)
        else:
            self.reject_release_attribution(record, where, "FIXTURE_REAL_SNAPSHOT_CLAIM")
            if "acquisitionMode" in record:
                self.add("BAD_MODE", f"{where}.acquisitionMode", "must be BULK_EXTRACT or LIVE_API")
            elif capture or ENVELOPE_KEYS & set(map(str, record)):
                self.add("MISSING_MODE", f"{where}.acquisitionMode", "a capture record must state its mode")

    def check_live_envelope(self, record: dict, where: str) -> None:
        for name in ("captureBatchId", "retrievedAt", "rawBodySha256", "rawObjectUri"):
            if not _nonblank(record.get(name)):
                self.add("MISSING_FIELD", f"{where}.{name}", "API capture provenance needs this field")
        self.check_digest(record, "rawBodySha256", where)
        batch = record.get("captureBatchId")
        if _nonblank(batch):
            if not batch.startswith(FIXTURE_CAPTURE_PREFIX):
                self.add("FIXTURE_REAL_IDENTIFIER", f"{where}.captureBatchId", "outside the fixture capture namespace")
            if f"capture_batch_id={batch}/" not in str(record.get("rawObjectUri")):
                self.add("FIXTURE_REAL_IDENTIFIER", f"{where}.rawObjectUri", "must use the fixture capture partition")

    def check_bulk_envelope(self, record: dict, where: str) -> None:
        release = record.get("releaseId")
        if not _nonblank(release):
            self.add("BULK_WITHOUT_RELEASE", f"{where}.releaseId", "a bulk record needs its release")
        elif not FIXTURE_RELEASE_RE.match(release):
            self.add("FIXTURE_REAL_SNAPSHOT_CLAIM", f"{where}.releaseId", "a fixture may not name a real release")
        prefix = f"s3://${{RAW_BUCKET}}/{str(record.get('sourceType')).lower()}/snapshot={release}/"
        uri = record.get("fileUri")
        name = uri[len(prefix) :] if isinstance(uri, str) and uri.startswith(prefix) else ""
        if not name or "/" in name:
            self.add("FIXTURE_REAL_SNAPSHOT_CLAIM", f"{where}.fileUri", f"must be a file directly under {prefix}")
        for name in sorted(CAPTURE_ONLY_KEYS & set(map(str, record))):
            self.add("BULK_WITH_CAPTURE_IDENTITY", f"{where}.{name}", "a bulk record cannot carry capture identity")
        locator = record.get("recordLocator")
        if not (isinstance(locator, str) and FIXTURE_DBLP_KEY_RE.match(locator)):
            self.add("FIXTURE_REAL_IDENTIFIER", f"{where}.recordLocator", "outside the fixture key namespace")
        self.check_digest(record, "fileSha256", where)

    def check_fixture_namespaces(self, detail: dict, content: bytes, side: str) -> None:
        text = content.decode("utf-8")
        declared: dict[str, dict] = {}
        identifiers = detail.get("format_only_external_ids")
        if "format_only_external_ids" in detail and not isinstance(identifiers, list):
            self.add("BAD_SIDECAR", f"{side}.format_only_external_ids", "must be a list")
        for item in identifiers if isinstance(identifiers, list) else ():
            if isinstance(item, dict) and isinstance(item.get("value"), str):
                declared[item["value"]] = item
            else:
                self.add("BAD_SIDECAR", f"{side}.format_only_external_ids", "each entry needs a string value")
        for value, item in declared.items():
            if item.get("id_type") != "ORCID_FORMAT_ONLY" or item.get("authenticated_identity") is not False:
                self.add("FIXTURE_REAL_IDENTIFIER", f"{side}.{value}", "must be format-only and unauthenticated")
        for match in sorted(set(ORCID_SHAPE_RE.findall(text))):
            if not match.startswith(FIXTURE_ORCID_PREFIX):
                self.add("FIXTURE_REAL_IDENTIFIER", side, f"{match} is outside the fixture iD namespace")
            elif match not in declared:
                self.add("FIXTURE_REAL_IDENTIFIER", side, f"{match} is not declared format-only in the sidecar")
        for match in sorted(set(DOI_RE.findall(text))):
            if not match.startswith(FIXTURE_DOI_PREFIX):
                self.add("FIXTURE_REAL_IDENTIFIER", side, f"{match} is outside the fixture DOI namespace")
        for host in sorted(set(URL_HOST_RE.findall(text))):
            if not host.endswith(FIXTURE_HOST_SUFFIX):
                self.add("FIXTURE_REAL_IDENTIFIER", side, f"URL host {host} is outside {FIXTURE_HOST_SUFFIX}")
        for match in sorted(set(BARE_OPENALEX_ID_RE.findall(text))):
            self.add("FIXTURE_REAL_IDENTIFIER", side, f"{match} is a bare OpenAlex-form ID")
        for identifier in sorted(self.bulk_release_identifiers()[0]):
            if identifier in text:
                self.add("FIXTURE_REAL_SNAPSHOT_CLAIM", side, f"{identifier} is a real release identifier")

    def check_real_samples(self) -> set[str]:
        """Real samples are allowed, under their own classification and provenance."""
        registered: set[str] = set()
        samples = self.doc.get("real_samples")
        if not isinstance(samples, list):
            return registered
        datasets = self.doc.get("datasets") if isinstance(self.doc.get("datasets"), dict) else {}
        for index, item in enumerate(samples):
            path = f"real_samples[{index}]"
            if isinstance(item, dict) and item.get("sample_kind") in (PREFIX_SAMPLE_KIND, RAW_SAMPLE_KIND):
                # A derived sample is judged against the executed acquisition of its source artifact, not the stage flag.
                reason = self.derived_source_problem(item, datasets)
                if reason:
                    self.add("REAL_SAMPLE_BEFORE_EXECUTION", path, reason)
            elif isinstance(item, dict) and item.get("sample_kind") == API_SAMPLE_KIND:
                # A minimized API sample is judged against its own EXECUTED capture batch, never the DBLP stage flag.
                reason = self.api_sample_batch_problem(item)
                if reason:
                    self.add("REAL_SAMPLE_BEFORE_EXECUTION", path, reason)
            elif isinstance(item, dict) and item.get("sample_kind") == ORCID_SAMPLE_KIND:
                # The ORCID lookup sample is judged against its own EXECUTED lookup record, never the DBLP stage flag.
                reason = self.orcid_sample_lookup_problem(item)
                if reason:
                    self.add("REAL_SAMPLE_BEFORE_EXECUTION", path, reason)
            elif isinstance(item, dict) and item.get("sample_kind") == CR_SAMPLE_KIND:
                # Phase 4G: a Crossref DOI-cohort part is judged against its own EXECUTED crossref-doi-cohort batch.
                reason = self.crossref_sample_batch_problem(item)
                if reason:
                    self.add("REAL_SAMPLE_BEFORE_EXECUTION", path, reason)
            elif isinstance(item, dict) and item.get("sample_kind") == OP_SAMPLE_KIND:
                # 4K-POST-DSE-8: the projection fixture is judged against its own EXECUTED orcid-works-anchor batch.
                reason = self.orcid_projection_batch_problem(item)
                if reason:
                    self.add("REAL_SAMPLE_BEFORE_EXECUTION", path, reason)
            elif _get(self.doc, "stage.acquisition_execution") != "IMPLEMENTED":
                self.add("REAL_SAMPLE_BEFORE_EXECUTION", path, "a real sample needs an acquisition that can have made it")
            if not isinstance(item, dict):
                self.add("WRONG_TYPE", path, "a real sample must be a mapping")
                continue
            for name in (
                "sample_id",
                "path",
                "source",
                "classification",
                "counts_as_real_linkage",
                "acquisition_mode",
                "provenance",
                "redistribution_review",
            ):
                if name not in item:
                    self.add("MISSING_FIELD", f"{path}.{name}", "required real-sample field is absent")
            if item.get("classification") != "REAL_SOURCE_SAMPLE":
                self.add("REAL_SAMPLE_MISLABELLED", f"{path}.classification", "must be REAL_SOURCE_SAMPLE")
            sample_path = item.get("path")
            if isinstance(sample_path, str):
                registered.add(sample_path)
                self.check_path_form(sample_path, f"{path}.path")
                if sample_path.startswith(FIXTURES_PREFIX):
                    self.add("REAL_SAMPLE_MISLABELLED", f"{path}.path", "real samples stay outside the fixture path")
                elif sample_path not in self.samples:
                    self.add("MISSING_FILE", f"{path}.path", f"{sample_path} is absent")
            if _get(item, "redistribution_review.status") != "DECIDED":
                self.add("MISSING_EVIDENCE", f"{path}.redistribution_review", "needs a DECIDED review with evidence")
            source = item.get("source")
            if not (isinstance(source, str) and source in REQUIRED_SOURCES):
                self.add("UNKNOWN_SOURCE", f"{path}.source", f"{source!r} is not a candidate source")
            entry = datasets.get(source, {}) if isinstance(source, str) else {}
            self.check_provenance(item, path, _get(entry, "documented_upstream_release.release_id.value"))
            self.check_real_sample_content(item, path)
            if item.get("sample_kind") == PREFIX_SAMPLE_KIND:
                registered |= self.check_prefix_sample(item, path)
            self.check_api_sample_kind_binding(item, path)
            if item.get("sample_kind") == API_SAMPLE_KIND:
                registered |= self.check_api_sample(item, path)
            if item.get("sample_kind") == ORCID_SAMPLE_KIND:
                registered |= self.check_orcid_sample(item, path)
            self.check_raw_sample_kind_binding(item, path)
            if item.get("sample_kind") == RAW_SAMPLE_KIND:
                registered |= self.check_raw_sample(item, path)
            self.check_crossref_sample_kind_binding(item, path)
            if item.get("sample_kind") == CR_SAMPLE_KIND:
                registered |= self.check_crossref_sample(item, path)
            self.check_orcid_projection_kind_binding(item, path)
            if item.get("sample_kind") == OP_SAMPLE_KIND:
                registered |= self.check_orcid_projection_sample(item, path)
        self.check_raw_sample_totals(samples)
        self.check_crossref_sample_totals(samples)
        return registered

    def derived_source_problem(self, item: dict, datasets: dict) -> str | None:
        """None when the derived sample's source artifact was acquired by an executed run, else the reason it was not."""
        provenance = _mapping(item.get("provenance"))
        artifact_id = provenance.get("source_artifact_id")
        source = item.get("source")
        entry = datasets.get(source) if isinstance(source, str) else None
        artifacts = entry.get("locally_acquired_artifacts") if isinstance(entry, dict) else None
        found = None
        for artifact in artifacts if isinstance(artifacts, list) else ():
            if isinstance(artifact, dict) and _nonblank(artifact_id) and artifact.get("artifact_id") == artifact_id:
                found = artifact
        if found is None:
            return "a derived sample needs its source artifact recorded as acquired in the manifest"
        if _get(self.doc, "stage.acquisition_execution") != "IMPLEMENTED":
            return "the source artifact is recorded, but the stage does not record an executed acquisition"
        if not (_nonblank(found.get("run_id")) and _nonblank(found.get("order_id"))):
            return "the source artifact has no executed run and order recorded"
        if found.get("evidence_kind") != "LOCALLY_ACQUIRED_BYTES":
            return "the source artifact is not evidenced as locally acquired bytes"
        if found.get("file_sha256") != provenance.get("file_sha256"):
            return "the source artifact digest differs from the one the sample was derived from"
        return None

    def check_real_sample_content(self, item: dict, path: str) -> None:
        """A real sample is nonempty and carries no synthetic marker or fixture identifier."""
        if item.get("synthetic") is True:
            self.add("SYNTHETIC_LABELLED_REAL", f"{path}.synthetic", "a real sample cannot be synthetic")
        sample_path = item.get("path")
        content = self.samples.get(sample_path) if isinstance(sample_path, str) else None
        if content is None:
            return
        if not content.strip():
            self.add("EMPTY_REAL_SAMPLE", f"{path}.path", "a real sample file may not be empty")
            return
        text = content.decode("utf-8", errors="replace")
        if XML_SYNTHETIC_MARK in text or "SYNTHETIC_FIXTURE" in text or "fixture/synthetic/" in text:
            self.add("SYNTHETIC_LABELLED_REAL", f"{path}.path", "the content carries a synthetic fixture marker or key")

    def check_prefix_sample(self, item: dict, path: str) -> set[str]:
        """Rules for the real DBLP bounded source-order prefix subset and its export sidecar."""
        registered: set[str] = set()
        for name, expected in (
            ("counts_as_real_linkage", False),
            ("counts_as_acquisition_traffic", False),
            ("representative", False),
            ("synthetic", False),
        ):
            if item.get(name) is not expected:
                self.add("PREFIX_SAMPLE_MISLABELLED", f"{path}.{name}", f"must be boolean {expected}")
        if item.get("source") != "dblp":
            self.add("PREFIX_SAMPLE_MISLABELLED", f"{path}.source", "the prefix subset is a DBLP sample")
        provenance = _mapping(item.get("provenance"))
        for name in ("sampler_sha256", "imported_v1_sampler_sha256", "bundle_sha256", "subset_sha256", "measurement_sha256", "file_sha256"):
            value = provenance.get(name)
            if not (isinstance(value, str) and SHA256_RE.match(value)):
                self.add("MALFORMED_INTEGRITY", f"{path}.provenance.{name}", "needs 64 lowercase hex characters")
        for name in ("policy_version", "source_artifact_id", "outcome", "stop_reason", "release", "license_spdx", "attribution"):
            if not _nonblank(provenance.get(name)):
                self.add("MISSING_FIELD", f"{path}.provenance.{name}", "prefix-sample provenance needs this field")
        for name in ("subset_records", "subset_bytes", "bundle_records", "records_scanned", "selected_records"):
            value = provenance.get(name)
            if type(value) is not int or value < 1:
                self.add("EMPTY_REAL_SAMPLE", f"{path}.provenance.{name}", "must be a positive integer for a nonempty sample")
        if provenance.get("outcome") == "UNDERFILLED" and not _strings(provenance.get("underfilled_strata")):
            self.add("MISSING_FIELD", f"{path}.provenance.underfilled_strata", "an UNDERFILLED outcome must name its empty strata")
        if not _nonblank(provenance.get("not_measured")) and not _strings(provenance.get("not_measured")):
            self.add("MISSING_FIELD", f"{path}.provenance.not_measured", "the unmeasured limits must be stated")
        sample_path = item.get("path")
        content = self.samples.get(sample_path) if isinstance(sample_path, str) else None
        if content is not None:
            if hashlib.sha256(content).hexdigest() != provenance.get("subset_sha256"):
                self.add("FIXTURE_DRIFT", f"{path}.provenance.subset_sha256", "does not match the subset bytes")
            if len(content) != provenance.get("subset_bytes"):
                self.add("FIXTURE_DRIFT", f"{path}.provenance.subset_bytes", f"actual size is {len(content)}")
            self.check_prefix_xml(content, provenance, path)
        sidecar_path = item.get("sidecar_path")
        sidecar_bytes = self.samples.get(sidecar_path) if isinstance(sidecar_path, str) else None
        if not isinstance(sidecar_path, str):
            self.add("MISSING_FIELD", f"{path}.sidecar_path", "the export sidecar must be registered")
        else:
            registered.add(sidecar_path)
            if sidecar_bytes is None:
                self.add("MISSING_FILE", f"{path}.sidecar_path", f"{sidecar_path} is absent")
            else:
                self.check_prefix_sidecar(sidecar_bytes, item, provenance, path)
        return registered

    def check_prefix_xml(self, content: bytes, provenance: dict, path: str) -> None:
        text = content.decode("utf-8", errors="replace")
        if "<!DOCTYPE" in text or "<!ENTITY" in text:
            self.add("FIXTURE_PARSE_ERROR", path, "the subset may not declare a DOCTYPE or entity")
            return
        try:
            root = ET.fromstring(content)
        except ET.ParseError as exc:
            self.add("FIXTURE_PARSE_ERROR", path, str(exc))
            return
        records = list(root)
        if not records:
            self.add("EMPTY_REAL_SAMPLE", f"{path}.path", "the subset holds no records")
        if len(records) != provenance.get("subset_records"):
            self.add("FIXTURE_DRIFT", f"{path}.provenance.subset_records", f"actual count is {len(records)}")
        for record in records:
            key = record.attrib.get("key", "")
            if record.tag not in ("article", "inproceedings") or not key or FIXTURE_DBLP_KEY_RE.match(key):
                self.add("SYNTHETIC_LABELLED_REAL", path, f"record {key!r} is not a real article or inproceedings key")
            if not any((a.text or "").strip() for a in record.findall("author")):
                self.add("EMPTY_REAL_SAMPLE", path, f"record {key!r} has no author")

    def check_prefix_sidecar(self, raw: bytes, item: dict, provenance: dict, path: str) -> None:
        try:
            sidecar = json.loads(raw.decode("utf-8"))
        except (UnicodeDecodeError, ValueError) as exc:
            self.add("BAD_SIDECAR", f"{path}.sidecar_path", f"not JSON: {exc}")
            return
        if not isinstance(sidecar, dict):
            self.add("BAD_SIDECAR", f"{path}.sidecar_path", "must be a JSON object")
            return
        if sidecar.get("label") != "REAL_DBLP_SUBSET" or sidecar.get("synthetic") is not False:
            self.add("PREFIX_SAMPLE_MISLABELLED", f"{path}.sidecar_path", "needs label REAL_DBLP_SUBSET and synthetic false")
        checks = (
            ("sample.sha256", provenance.get("subset_sha256")),
            ("sample.records", provenance.get("subset_records")),
            ("sample.bytes", provenance.get("subset_bytes")),
            ("sample.path", item.get("path")),
            ("derived_bundle.sha256", provenance.get("bundle_sha256")),
            ("derived_bundle.records_in_bundle", provenance.get("bundle_records")),
            ("selection_policy.policy_version", provenance.get("policy_version")),
            ("source.release", provenance.get("release")),
            ("source.manifest_artifact_id", provenance.get("source_artifact_id")),
            ("source.sha256_recorded_in_manifest", provenance.get("file_sha256")),
            ("license.spdx", provenance.get("license_spdx")),
            ("attribution", provenance.get("attribution")),
        )
        for dotted, expected in checks:
            if _get(sidecar, dotted) != expected:
                self.add("PROVENANCE_DISAGREES_WITH_SIDECAR", f"{path}.provenance", f"{dotted} disagrees with the manifest")

    # Phase 4F: verbatim raw DBLP XML records, one real_samples entry per part file.

    def check_raw_sample_kind_binding(self, item: dict, path: str) -> None:
        sample_path = item.get("path")
        under = isinstance(sample_path, str) and sample_path.startswith(RAW_SAMPLES_PREFIX)
        if item.get("sample_kind") == RAW_SAMPLE_KIND and not under:
            self.add("RAW_SAMPLE_MISLABELLED", f"{path}.path", f"a {RAW_SAMPLE_KIND} part lives under {RAW_SAMPLES_PREFIX}")
        elif under and item.get("sample_kind") != RAW_SAMPLE_KIND:
            self.add("RAW_SAMPLE_MISLABELLED", f"{path}.sample_kind", f"a file under {RAW_SAMPLES_PREFIX} needs sample_kind {RAW_SAMPLE_KIND}")

    def raw_sidecar(self, item: dict, path: str, report: bool = True) -> Optional[dict]:
        sidecar_path = item.get("sidecar_path")
        raw = self.samples.get(sidecar_path) if isinstance(sidecar_path, str) else None
        if raw is None:
            return None
        try:
            sidecar = json.loads(raw.decode("utf-8"))
        except (UnicodeDecodeError, ValueError) as exc:
            if report:
                self.add("BAD_SIDECAR", f"{path}.sidecar_path", f"not JSON: {exc}")
            return None
        if not isinstance(sidecar, dict):
            if report:
                self.add("BAD_SIDECAR", f"{path}.sidecar_path", "must be a JSON object")
            return None
        return sidecar

    def check_raw_sample(self, item: dict, path: str) -> set[str]:
        """Rules for one part of the tracked verbatim raw DBLP subset, its sidecar and its declarations file."""
        registered: set[str] = set()
        for name, expected in (
            ("counts_as_real_linkage", False),
            ("counts_as_acquisition_traffic", False),
            ("representative", False),
            ("synthetic", False),
        ):
            if item.get(name) is not expected:
                self.add("RAW_SAMPLE_MISLABELLED", f"{path}.{name}", f"must be boolean {expected}")
        for name, expected in (("source", "dblp"), ("acquisition_mode", "BULK_EXTRACT"), ("label", RAW_SAMPLE_LABEL)):
            if item.get(name) != expected:
                self.add("RAW_SAMPLE_MISLABELLED", f"{path}.{name}", f"must be {expected}")
        provenance = _mapping(item.get("provenance"))
        for name in RAW_SAMPLE_DIGESTS:
            value = provenance.get(name)
            if not (isinstance(value, str) and SHA256_RE.match(value)):
                self.add("MALFORMED_INTEGRITY", f"{path}.provenance.{name}", "needs 64 lowercase hex characters")
        if provenance.get("policy_version") != RAW_SAMPLE_POLICY:
            self.add("RAW_SAMPLE_MISLABELLED", f"{path}.provenance.policy_version", f"must be {RAW_SAMPLE_POLICY}")
        if provenance.get("stop_reason") not in ("COMPRESSED_BYTES_LIMIT", "DECOMPRESSED_BYTES_LIMIT", "EOF"):
            self.add("RAW_SAMPLE_MISLABELLED", f"{path}.provenance.stop_reason", "a raw subset comes only from a bounded stop")
        if type(provenance.get("eof_reached")) is not bool:
            self.add("MISSING_FIELD", f"{path}.provenance.eof_reached", "must say whether the pass reached EOF")
        for name in ("source_artifact_id", "release", "license_spdx", "attribution"):
            if not _nonblank(provenance.get(name)):
                self.add("MISSING_FIELD", f"{path}.provenance.{name}", "raw-subset provenance needs this field")
        if not _nonblank(provenance.get("not_measured")) and not _strings(provenance.get("not_measured")):
            self.add("MISSING_FIELD", f"{path}.provenance.not_measured", "the unmeasured limits must be stated")
        for name in ("part_records", "part_bytes"):
            value = provenance.get(name)
            if type(value) is not int or value < 1:
                self.add("EMPTY_REAL_SAMPLE", f"{path}.provenance.{name}", "must be a positive integer for a nonempty part")
        declarations = None
        declarations_path = item.get("declarations_path")
        if not (isinstance(declarations_path, str) and declarations_path.startswith(RAW_SAMPLES_PREFIX)):
            self.add("MISSING_FIELD", f"{path}.declarations_path", f"a raw part needs its declarations file under {RAW_SAMPLES_PREFIX}")
        else:
            registered.add(declarations_path)
            self.check_path_form(declarations_path, f"{path}.declarations_path")
            content = self.samples.get(declarations_path)
            if content is None:
                self.add("MISSING_FILE", f"{path}.declarations_path", f"{declarations_path} is absent")
            else:
                if hashlib.sha256(content).hexdigest() != provenance.get("declarations_sha256"):
                    self.add("FIXTURE_DRIFT", f"{path}.provenance.declarations_sha256", "does not match the declarations bytes")
                problem = raw_declarations_problem(content, provenance.get("dtd_sha256"))
                if problem:
                    self.add("RAW_DECLARATIONS_INVALID", f"{path}.declarations_path", problem)
                else:
                    declarations = content
        sidecar_path = item.get("sidecar_path")
        part_entry: Optional[dict] = None
        if not (isinstance(sidecar_path, str) and sidecar_path.startswith(RAW_SAMPLES_PREFIX)):
            self.add("MISSING_FIELD", f"{path}.sidecar_path", f"a raw part needs its sidecar under {RAW_SAMPLES_PREFIX}")
        else:
            registered.add(sidecar_path)
            self.check_path_form(sidecar_path, f"{path}.sidecar_path")
            raw = self.samples.get(sidecar_path)
            if raw is None:
                self.add("MISSING_FILE", f"{path}.sidecar_path", f"{sidecar_path} is absent")
            else:
                if hashlib.sha256(raw).hexdigest() != provenance.get("sidecar_sha256"):
                    self.add("FIXTURE_DRIFT", f"{path}.provenance.sidecar_sha256", "does not match the sidecar bytes")
                sidecar = self.raw_sidecar(item, path)
                if sidecar is not None:
                    part_entry = self.check_raw_sidecar(sidecar, item, provenance, path)
        sample_path = item.get("path")
        content = self.samples.get(sample_path) if isinstance(sample_path, str) else None
        if content is not None:
            if hashlib.sha256(content).hexdigest() != provenance.get("part_sha256"):
                self.add("FIXTURE_DRIFT", f"{path}.provenance.part_sha256", "does not match the part bytes")
            if len(content) != provenance.get("part_bytes"):
                self.add("FIXTURE_DRIFT", f"{path}.provenance.part_bytes", f"actual size is {len(content)}")
            self.check_raw_part(content, declarations, part_entry, provenance, path)
        return registered

    def check_raw_sidecar(self, sidecar: dict, item: dict, provenance: dict, path: str) -> Optional[dict]:
        """Check the shared sidecar against this entry; return the sidecar's record of this part, if any."""
        if sidecar.get("schema") != RAW_SAMPLE_SIDECAR_SCHEMA or sidecar.get("label") != RAW_SAMPLE_LABEL:
            self.add("RAW_SAMPLE_MISLABELLED", f"{path}.sidecar_path", f"needs schema {RAW_SAMPLE_SIDECAR_SCHEMA} and label {RAW_SAMPLE_LABEL}")
        for name in ("synthetic", "representative", "counts_as_real_linkage"):
            if sidecar.get(name) is not False:
                self.add("RAW_SAMPLE_MISLABELLED", f"{path}.sidecar_path", f"the sidecar needs {name} false")
        checks = (
            ("source.sha256_recorded_in_manifest", provenance.get("file_sha256")),
            ("source.manifest_artifact_id", provenance.get("source_artifact_id")),
            ("source.release", provenance.get("release")),
            ("dtd.sha256", provenance.get("dtd_sha256")),
            ("declarations.sha256", provenance.get("declarations_sha256")),
            ("declarations.path", item.get("declarations_path")),
            ("pass.policy_version", provenance.get("policy_version")),
            ("pass.measurement_sha256", provenance.get("pass_measurement_sha256")),
            ("pass.bundle_sha256", provenance.get("bundle_sha256")),
            ("pass.scanner_sha256", provenance.get("scanner_sha256")),
            ("pass.stop_reason", provenance.get("stop_reason")),
            ("pass.eof_reached", provenance.get("eof_reached")),
            ("implementation.exporter_sha256", provenance.get("exporter_sha256")),
            ("license.spdx", provenance.get("license_spdx")),
            ("attribution", provenance.get("attribution")),
        )
        for dotted, expected in checks:
            if _get(sidecar, dotted) != expected:
                self.add("PROVENANCE_DISAGREES_WITH_SIDECAR", f"{path}.provenance", f"{dotted} disagrees with the manifest")
        parts = _get(sidecar, "subset.parts")
        entry = None
        for part in parts if isinstance(parts, list) else ():
            if isinstance(part, dict) and part.get("path") == item.get("path"):
                entry = part
        if entry is None:
            self.add("PROVENANCE_DISAGREES_WITH_SIDECAR", f"{path}.sidecar_path", "the sidecar does not list this part")
            return None
        records = entry.get("records")
        for dotted, expected in (("sha256", provenance.get("part_sha256")), ("bytes", provenance.get("part_bytes"))):
            if entry.get(dotted) != expected:
                self.add("PROVENANCE_DISAGREES_WITH_SIDECAR", f"{path}.provenance", f"the sidecar part {dotted} disagrees with the manifest")
        if not isinstance(records, list) or len(records) != provenance.get("part_records"):
            self.add("PROVENANCE_DISAGREES_WITH_SIDECAR", f"{path}.provenance.part_records", "disagrees with the sidecar part")
        return entry

    def check_raw_part(self, content: bytes, declarations: Optional[bytes], entry: Optional[dict], provenance: dict, path: str) -> None:
        """A part is the dump's XML declaration, <dblp>, verbatim records each followed by LF, and </dblp>."""
        where = f"{path}.path"
        if not content.startswith(b"<?xml") or not content.endswith(RAW_PART_SUFFIX):
            self.add("RAW_SAMPLE_PARSE_ERROR", where, "a part begins with the dump's XML declaration and ends with LF </dblp> LF")
            return
        if b"<!DOCTYPE" in content or b"<!ENTITY" in content:
            self.add("RAW_SAMPLE_PARSE_ERROR", where, "a part may not declare a DOCTYPE or an entity; the declarations file is separate")
            return
        if declarations is None:
            return
        parsed = parse_raw_part(content, declarations)
        if isinstance(parsed, str):
            self.add("RAW_SAMPLE_PARSE_ERROR", where, parsed)
            return
        if not parsed:
            self.add("EMPTY_REAL_SAMPLE", where, "the part holds no records")
        if len(parsed) != provenance.get("part_records"):
            self.add("FIXTURE_DRIFT", f"{path}.provenance.part_records", f"actual count is {len(parsed)}")
        for start, tag, key in parsed:
            if tag not in RAW_DBLP_TYPES or not key or FIXTURE_DBLP_KEY_RE.match(key):
                self.add("SYNTHETIC_LABELLED_REAL", where, f"record {key!r} is not a real DBLP record of a known type")
        records = entry.get("records") if isinstance(entry, dict) else None
        if not isinstance(records, list) or len(records) != len(parsed):
            return
        last_end = len(content) - len(RAW_PART_SUFFIX)
        for index, ((start, tag, key), listed) in enumerate(zip(parsed, records)):
            end = parsed[index + 1][0] - 1 if index + 1 < len(parsed) else last_end
            if not isinstance(listed, dict):
                self.add("RAW_SAMPLE_NOT_VERBATIM", where, f"record {index} has no sidecar entry")
                continue
            if listed.get("part_offset") != start or listed.get("bytes") != end - start or content[end:end + 1] != b"\n":
                self.add("RAW_SAMPLE_NOT_VERBATIM", where, f"record {key!r} does not sit at its recorded offset and length")
                continue
            if hashlib.sha256(content[start:end]).hexdigest() != listed.get("sha256"):
                self.add("RAW_SAMPLE_NOT_VERBATIM", where, f"record {key!r} bytes differ from the sha256 recorded from the dump")
            if listed.get("tag") != tag or listed.get("key") != key:
                self.add("PROVENANCE_DISAGREES_WITH_SIDECAR", where, f"record {key!r} tag or key disagrees with the sidecar")
            if type(listed.get("dump_offset")) is not int or listed["dump_offset"] < 0:
                self.add("MISSING_FIELD", where, f"record {key!r} needs its decompressed dump offset")

    def check_raw_sample_totals(self, samples: list) -> None:
        """Kind-wide caps and consistency across every part of the raw subset."""
        entries = [item for item in samples if isinstance(item, dict) and item.get("sample_kind") == RAW_SAMPLE_KIND]
        if not entries:
            return
        records = sum(_mapping(item.get("provenance")).get("part_records") or 0 for item in entries if type(_mapping(item.get("provenance")).get("part_records")) is int)
        paths = [item.get("path") for item in entries]
        size = sum(len(self.samples[p]) for p in paths if isinstance(p, str) and p in self.samples)
        if records > RAW_SAMPLE_MAX_RECORDS:
            self.add("RAW_SAMPLE_OVER_CAP", "real_samples", f"{records} raw records exceed {RAW_SAMPLE_MAX_RECORDS}")
        if size > RAW_SAMPLE_MAX_BYTES:
            self.add("RAW_SAMPLE_OVER_CAP", "real_samples", f"{size} raw part bytes exceed {RAW_SAMPLE_MAX_BYTES}")
        if len(set(paths)) != len(paths):
            self.add("RAW_SAMPLE_INCONSISTENT", "real_samples", "a raw part is registered twice")
        if len({item.get("sidecar_path") for item in entries}) != 1 or len({item.get("declarations_path") for item in entries}) != 1:
            self.add("RAW_SAMPLE_INCONSISTENT", "real_samples", "every raw part names one shared sidecar and one shared declarations file")
            return
        sidecar = self.raw_sidecar(entries[0], "real_samples", report=False)
        if sidecar is None:
            return
        listed = [part.get("path") for part in _get(sidecar, "subset.parts") or [] if isinstance(part, dict)]
        if sorted(listed) != sorted(p for p in paths if isinstance(p, str)):
            self.add("RAW_SAMPLE_INCONSISTENT", "real_samples", "the sidecar parts and the registered raw parts differ")
        if _get(sidecar, "subset.records") != records or _get(sidecar, "subset.bytes") != size:
            self.add("PROVENANCE_DISAGREES_WITH_SIDECAR", "real_samples", "the sidecar subset totals disagree with the registered parts")

    # Phase 3H stage B: minimized real samples cut from an EXECUTED LIVE_API batch.

    def api_batch_of(self, item: dict) -> Optional[dict]:
        batch_id = _mapping(item.get("provenance")).get("capture_batch_id")
        batches = self.doc.get(API_BATCH_KEY)
        for batch in batches if isinstance(batches, list) else ():
            if isinstance(batch, dict) and _nonblank(batch_id) and batch.get("id") == batch_id:
                return batch
        return None

    def api_sample_batch_problem(self, item: dict) -> Optional[str]:
        """None when the sample's capture batch is recorded EXECUTED with a batch record and outcomes, else the reason."""
        batch = self.api_batch_of(item)
        if batch is None:
            return "the sample names no capture batch recorded in api_capture_batches"
        if batch.get("batch_kind") == CR_BATCH_KIND:
            return "its capture batch is a crossref-doi-cohort batch, whose samples have their own kind"
        if batch.get("batch_state") != "EXECUTED":
            return "its capture batch is not recorded as EXECUTED"
        if not isinstance(batch.get("batch_record"), dict):
            return "its capture batch records no batch record"
        if not isinstance(batch.get("execution"), dict):
            return "its capture batch records no execution outcomes"
        return None

    def check_api_sample_kind_binding(self, item: dict, path: str) -> None:
        """Dropping the kind must not hide an API sample, and the kind must not label something else."""
        sample_path = item.get("path")
        in_api_dir = isinstance(sample_path, str) and sample_path.startswith(API_SAMPLES_PREFIX)
        in_orcid_dir = isinstance(sample_path, str) and sample_path.startswith(ORCID_SAMPLES_PREFIX)
        if item.get("sample_kind") == API_SAMPLE_KIND:
            return
        if item.get("sample_kind") == ORCID_SAMPLE_KIND:
            return
        if item.get("sample_kind") == CR_SAMPLE_KIND:
            return  # Phase 4G: bound by check_crossref_sample_kind_binding
        if item.get("sample_kind") == OP_SAMPLE_KIND:
            return  # 4K-POST-DSE-8: bound by check_orcid_projection_kind_binding
        if in_orcid_dir or item.get("label") == ORCID_SAMPLE_LABEL:
            self.add("ORCID_SAMPLE_MISLABELLED", f"{path}.sample_kind", f"a file under {ORCID_SAMPLES_PREFIX} needs sample_kind {ORCID_SAMPLE_KIND}")
            return
        if in_api_dir or item.get("acquisition_mode") == "LIVE_API" or item.get("label") == API_SAMPLE_LABEL:
            self.add("API_SAMPLE_MISLABELLED", f"{path}.sample_kind", f"a LIVE_API sample or a file under {API_SAMPLES_PREFIX} needs sample_kind {API_SAMPLE_KIND}")

    def check_api_sample(self, item: dict, path: str) -> set[str]:
        """Rules for a minimized real sample of one provider's live API records, and its sidecar."""
        registered: set[str] = set()
        for name in ("counts_as_real_linkage", "counts_as_acquisition_traffic", "representative", "synthetic"):
            if item.get(name) is not False:
                self.add("API_SAMPLE_MISLABELLED", f"{path}.{name}", "must be boolean false")
        if item.get("dblp_derived") is not False:
            self.add("API_SAMPLE_DBLP_DERIVED", f"{path}.dblp_derived", "must be boolean false: the sample is cut from live API responses, not from DBLP")
        if item.get("label") != API_SAMPLE_LABEL:
            self.add("API_SAMPLE_MISLABELLED", f"{path}.label", f"must be {API_SAMPLE_LABEL}")
        if item.get("acquisition_mode") != "LIVE_API":
            self.add("API_SAMPLE_MISLABELLED", f"{path}.acquisition_mode", "must be LIVE_API")
        source = item.get("source")
        if source == "dblp":
            self.add("API_SAMPLE_DBLP_DERIVED", f"{path}.source", "an API pilot sample is never a DBLP sample")
        elif source not in API_PROVIDER_HOSTS:
            self.add("API_SAMPLE_MISLABELLED", f"{path}.source", f"must be one of {sorted(API_PROVIDER_HOSTS)}")
        provenance = _mapping(item.get("provenance"))
        for name in sorted(API_SAMPLE_DBLP_KEYS & set(map(str, provenance))):
            self.add("API_SAMPLE_DBLP_DERIVED", f"{path}.provenance.{name}", "DBLP sampling provenance cannot sit on an API pilot sample")
        sample_path, sidecar_path = item.get("path"), item.get("sidecar_path")
        wanted = f"{API_SAMPLES_PREFIX}{source}/" if isinstance(source, str) else API_SAMPLES_PREFIX
        for name, value in (("path", sample_path), ("sidecar_path", sidecar_path)):
            if not (isinstance(value, str) and value.startswith(wanted)):
                self.add("API_SAMPLE_BAD_PATH", f"{path}.{name}", f"must be a file under {wanted}")
        if isinstance(sample_path, str) and sample_path == sidecar_path:
            self.add("API_SAMPLE_BAD_PATH", f"{path}.sidecar_path", "must differ from the sample path")
        for name in API_SAMPLE_DIGESTS:
            value = provenance.get(name)
            if not (isinstance(value, str) and SHA256_RE.match(value)):
                self.add("MALFORMED_INTEGRITY", f"{path}.provenance.{name}", "needs 64 lowercase hex characters")
        for name in ("capture_batch_id", "endpoint_template", "license_spdx", "attribution", "not_measured"):
            if not _nonblank(provenance.get(name)):
                self.add("MISSING_FIELD", f"{path}.provenance.{name}", "API sample provenance needs this field")
        count = provenance.get("sample_records")
        size = provenance.get("sample_bytes")
        if type(count) is not int or count < 1:
            self.add("EMPTY_REAL_SAMPLE", f"{path}.provenance.sample_records", "must be a positive integer for a nonempty sample")
        elif count > API_SAMPLE_MAX_RECORDS:
            self.add("API_SAMPLE_LIMIT", f"{path}.provenance.sample_records", f"{count} exceeds {API_SAMPLE_MAX_RECORDS} records per provider")
        if type(size) is not int or size < 1:
            self.add("EMPTY_REAL_SAMPLE", f"{path}.provenance.sample_bytes", "must be a positive integer for a nonempty sample")
        entries = provenance.get("records")
        batch = self.api_batch_of(item)
        allowlist = _mapping(batch.get("input") if batch else None).get("allowlist_dois")
        listed: list[tuple] = []
        if not (isinstance(entries, list) and entries):
            self.add("MISSING_FIELD", f"{path}.provenance.records", "needs one record per sample line")
        else:
            if type(count) is int and len(entries) != count:
                self.add("API_SAMPLE_DISAGREES", f"{path}.provenance.records", f"lists {len(entries)} records but sample_records is {count}")
            seen: set = set()
            for index, entry in enumerate(entries):
                where = f"{path}.provenance.records[{index}]"
                if not isinstance(entry, dict):
                    continue
                doi = entry.get("request_doi")
                if doi in seen:
                    self.add("API_SAMPLE_DISAGREES", f"{where}.request_doi", "duplicate request DOI")
                seen.add(doi)
                if isinstance(allowlist, list) and doi not in allowlist:
                    self.add("API_SAMPLE_DISAGREES", f"{where}.request_doi", "is not in the batch DOI allowlist")
                retrieved = entry.get("retrieved_at")
                if not (isinstance(retrieved, str) and UTC_TIME_RE.match(retrieved)):
                    self.add("BAD_EVIDENCE", f"{where}.retrieved_at", "must be a UTC YYYY-MM-DDTHH:MM:SSZ string")
                if entry.get("http_status") != 200 or type(entry.get("http_status")) is not int:
                    self.add("API_SAMPLE_DISAGREES", f"{where}.http_status", "a sampled record comes from an HTTP 200 response")
                length = entry.get("raw_body_byte_length")
                if type(length) is not int or length < 1:
                    self.add("MISSING_FIELD", f"{where}.raw_body_byte_length", "needs a positive integer")
                listed.append((doi, retrieved, entry.get("http_status"), length, entry.get("raw_body_sha256")))
        self.check_api_sample_batch_agreement(item, provenance, batch, path)
        select = _mapping(batch.get("providers") if batch else None).get(source)
        select = select.get("select") if isinstance(select, dict) else None
        content = self.samples.get(sample_path) if isinstance(sample_path, str) else None
        sidecar_bytes = self.samples.get(sidecar_path) if isinstance(sidecar_path, str) else None
        if content is not None:
            if hashlib.sha256(content).hexdigest() != provenance.get("sample_sha256"):
                self.add("API_SAMPLE_HASH_MISMATCH", f"{path}.provenance.sample_sha256", "does not match the sample bytes")
            if len(content) != size:
                self.add("API_SAMPLE_HASH_MISMATCH", f"{path}.provenance.sample_bytes", f"actual size is {len(content)}")
            self.check_api_sample_lines(content, source, select, listed, count, path)
        if not isinstance(sidecar_path, str):
            self.add("MISSING_FIELD", f"{path}.sidecar_path", "the export sidecar must be registered")
        else:
            registered.add(sidecar_path)
            if sidecar_bytes is None:
                self.add("MISSING_FILE", f"{path}.sidecar_path", f"{sidecar_path} is absent")
            else:
                if hashlib.sha256(sidecar_bytes).hexdigest() != provenance.get("sidecar_sha256"):
                    self.add("API_SAMPLE_HASH_MISMATCH", f"{path}.provenance.sidecar_sha256", "does not match the sidecar bytes")
                self.check_api_sample_sidecar(sidecar_bytes, item, provenance, listed, path)
        if content is not None and sidecar_bytes is not None and len(content) + len(sidecar_bytes) > API_SAMPLE_MAX_BYTES:
            self.add("API_SAMPLE_LIMIT", f"{path}.path", f"{len(content) + len(sidecar_bytes)} bytes of sample and sidecar exceed {API_SAMPLE_MAX_BYTES}")
        coverage = _mapping(provenance.get("coverage"))
        if not coverage:
            self.add("MISSING_FIELD", f"{path}.provenance.coverage", "needs the allowlist coverage of the sample")
        elif coverage.get("records_in_sample") != count:
            self.add("API_SAMPLE_DISAGREES", f"{path}.provenance.coverage.records_in_sample", "must equal sample_records")
        return registered

    def check_api_sample_batch_agreement(self, item: dict, provenance: dict, batch: Optional[dict], path: str) -> None:
        if batch is None:
            return
        source = item.get("source")
        expected = (
            ("batch_record_sha256", _mapping(batch.get("batch_record")).get("sha256")),
            ("order_sha256", _mapping(batch.get("order")).get("sha256")),
            ("policy_sha256", _mapping(batch.get("policy")).get("sha256")),
            ("script_sha256", _mapping(batch.get("execution")).get("script_sha256")),
            ("transport_sha256", _mapping(batch.get("execution")).get("transport_sha256")),
            ("endpoint_template", _mapping(_mapping(batch.get("providers")).get(source)).get("endpoint_template")),
        )
        for name, value in expected:
            if value is not None and provenance.get(name) != value:
                self.add("API_SAMPLE_BATCH_DISAGREES", f"{path}.provenance.{name}", "differs from the capture batch record in api_capture_batches")
        outcomes = _mapping(_mapping(_mapping(batch.get("execution")).get("providers")).get(source))
        count = provenance.get("sample_records")
        if type(count) is int and type(outcomes.get("ok_recorded")) is int and count > outcomes["ok_recorded"]:
            self.add("API_SAMPLE_BATCH_DISAGREES", f"{path}.provenance.sample_records", "exceeds the OK_RECORDED responses of the batch")

    def check_api_sample_lines(self, content: bytes, source: Any, select: Any, listed: list, count: Any, path: str) -> None:
        """Parse the JSONL sample: nonempty, one object per line, only selected fields, no forbidden field, DOI as requested."""
        if not content.strip():
            return
        text = content.decode("utf-8", errors="replace")
        lines = text.split("\n")
        if lines and lines[-1] == "":
            lines.pop()
        if not lines or any(not line.strip() for line in lines):
            self.add("EMPTY_REAL_SAMPLE", f"{path}.path", "the sample holds a blank line or no record")
            return
        for marker in API_SAMPLE_FIXTURE_MARKERS:
            if marker in text:
                self.add("SYNTHETIC_LABELLED_REAL", f"{path}.path", f"the content carries the fixture namespace marker {marker!r}")
        if len(lines) > API_SAMPLE_MAX_RECORDS:
            self.add("API_SAMPLE_LIMIT", f"{path}.path", f"{len(lines)} records exceed {API_SAMPLE_MAX_RECORDS} per provider")
        if type(count) is int and len(lines) != count:
            self.add("API_SAMPLE_HASH_MISMATCH", f"{path}.provenance.sample_records", f"actual count is {len(lines)}")
        for index, line in enumerate(lines):
            where = f"{path}.path line {index + 1}"
            try:
                record = json.loads(line)
            except ValueError as exc:
                self.add("API_SAMPLE_BAD_RECORD", where, f"not JSON: {exc}")
                continue
            if not isinstance(record, dict) or not record:
                self.add("API_SAMPLE_BAD_RECORD", where, "must be a nonempty JSON object")
                continue
            found: set[str] = set()
            self.api_walk_keys(record, found, set())
            for name in sorted(found):
                self.add("API_SAMPLE_FORBIDDEN_FIELD", where, f"{name} must never appear in a sample")
            for key in record:
                if str(key).lower() in API_SAMPLE_FORBIDDEN_TOP:
                    self.add("API_SAMPLE_FORBIDDEN_FIELD", where, f"top-level {key} must never appear in a sample")
                elif isinstance(select, list) and key not in select:
                    self.add("API_SAMPLE_UNEXPECTED_FIELD", where, f"{key} is outside the request select list")
            releases: set[str] = set()
            self.api_walk_keys(record, set(), releases)
            for name in sorted(releases):
                self.add("API_SAMPLE_RELEASE_ATTRIBUTION", where, f"key {name} cannot attribute a sample to a release or snapshot")
            doi_key = API_SAMPLE_DOI_KEYS.get(source) if isinstance(source, str) else None
            if doi_key and index < len(listed):
                returned = record.get(doi_key)
                if not (isinstance(returned, str) and isinstance(listed[index][0], str) and self.normalize_doi(returned) == self.normalize_doi(listed[index][0])):
                    self.add("API_SAMPLE_DISAGREES", where, "the returned DOI is not the requested DOI listed in provenance.records")

    @staticmethod
    def normalize_doi(value: str) -> str:
        text = value.strip().lower()
        for prefix in ("https://doi.org/", "http://doi.org/", "https://dx.doi.org/", "http://dx.doi.org/", "doi:"):
            if text.startswith(prefix):
                return text[len(prefix):]
        return text

    def api_walk_keys(self, node: Any, forbidden: set[str], release_keys: set[str], depth: int = 0) -> None:
        if depth > 200:
            forbidden.add("<nesting too deep>")
            return
        if isinstance(node, dict):
            for key, child in node.items():
                name = str(key)
                if name.lower() in API_SAMPLE_FORBIDDEN_ANYWHERE:
                    forbidden.add(name)
                if RELEASE_KEY.search(name):
                    release_keys.add(name)
                self.api_walk_keys(child, forbidden, release_keys, depth + 1)
        elif isinstance(node, list):
            for child in node:
                self.api_walk_keys(child, forbidden, release_keys, depth + 1)

    def check_api_sample_sidecar(self, raw: bytes, item: dict, provenance: dict, listed: list, path: str) -> None:
        try:
            sidecar = json.loads(raw.decode("utf-8"))
        except (UnicodeDecodeError, ValueError) as exc:
            self.add("BAD_SIDECAR", f"{path}.sidecar_path", f"not JSON: {exc}")
            return
        if not isinstance(sidecar, dict):
            self.add("BAD_SIDECAR", f"{path}.sidecar_path", "must be a JSON object")
            return
        if sidecar.get("sidecar_schema") != API_SAMPLE_SIDECAR_SCHEMA:
            self.add("BAD_SIDECAR", f"{path}.sidecar_path", f"needs sidecar_schema {API_SAMPLE_SIDECAR_SCHEMA}")
        if sidecar.get("label") != API_SAMPLE_LABEL or sidecar.get("synthetic") is not False or sidecar.get("dblp_derived") is not False:
            self.add("API_SAMPLE_MISLABELLED", f"{path}.sidecar_path", f"needs label {API_SAMPLE_LABEL}, synthetic false and dblp_derived false")
        self.reject_release_attribution(sidecar, f"{path}.sidecar_path", "API_SAMPLE_RELEASE_ATTRIBUTION")
        statements = sidecar.get("statements")
        if not (isinstance(statements, list) and statements and all(_nonblank(entry) for entry in statements)):
            self.add("MISSING_FIELD", f"{path}.sidecar_path", "the sidecar needs a non-empty statements list")
        checks = (
            ("sample_id", item.get("sample_id")),
            ("provider", item.get("source")),
            ("classification", item.get("classification")),
            ("acquisition_mode", item.get("acquisition_mode")),
            ("capture_batch_id", provenance.get("capture_batch_id")),
            ("sample.path", item.get("path")),
            ("sample.sha256", provenance.get("sample_sha256")),
            ("sample.bytes", provenance.get("sample_bytes")),
            ("sample.records", provenance.get("sample_records")),
            ("captured_with.batch_record_sha256", provenance.get("batch_record_sha256")),
            ("captured_with.order_sha256", provenance.get("order_sha256")),
            ("captured_with.policy_sha256", provenance.get("policy_sha256")),
            ("captured_with.script_sha256", provenance.get("script_sha256")),
            ("captured_with.transport_sha256", provenance.get("transport_sha256")),
            ("request.endpoint_template", provenance.get("endpoint_template")),
            ("license.spdx", provenance.get("license_spdx")),
            ("attribution", provenance.get("attribution")),
        )
        for dotted, expected in checks:
            if _get(sidecar, dotted) != expected:
                self.add("PROVENANCE_DISAGREES_WITH_SIDECAR", f"{path}.provenance", f"{dotted} disagrees with the manifest")
        side_records = sidecar.get("records")
        side = [
            (entry.get("request_doi"), entry.get("retrieved_at"), entry.get("http_status"), entry.get("raw_body_byte_length"), entry.get("raw_body_sha256"))
            for entry in side_records
            if isinstance(entry, dict)
        ] if isinstance(side_records, list) else None
        if side != listed:
            self.add("PROVENANCE_DISAGREES_WITH_SIDECAR", f"{path}.provenance.records", "the per-record request DOI, time, status, length and hash disagree with the sidecar")

    # Phase 3I post-lookup registration: the one sample of the consumed ORCID CSV lookup.

    def orcid_lookup_of(self, item: dict) -> Optional[dict]:
        lookup_id = _mapping(item.get("provenance")).get("lookup_id")
        lookups = self.doc.get(ORCID_LOOKUP_KEY)
        for lookup in lookups if isinstance(lookups, list) else ():
            if isinstance(lookup, dict) and _nonblank(lookup_id) and lookup.get("id") == lookup_id:
                return lookup
        return None

    def orcid_sample_lookup_problem(self, item: dict) -> Optional[str]:
        """None when the sample's lookup is recorded EXECUTED with an OK_RECORDED outcome, else the reason."""
        lookup = self.orcid_lookup_of(item)
        if lookup is None:
            return "the sample names no lookup recorded in orcid_csv_lookups"
        if lookup.get("lookup_state") != "EXECUTED":
            return "its lookup is not recorded as EXECUTED"
        execution = lookup.get("execution")
        if not isinstance(execution, dict):
            return "its lookup records no execution outcome"
        if execution.get("outcome") != "OK_RECORDED":
            return "its lookup outcome is not OK_RECORDED"
        return None

    # 4K-POST-DSE-8: the orcid-anchor-projection-v1 fixture (OP_SAMPLE_KIND). Structural only; none grants authorization.

    def orcid_anchor_batch_entry(self) -> Optional[dict]:
        batches = self.doc.get(API_BATCH_KEY)
        found = [b for b in batches or [] if isinstance(b, dict) and b.get("batch_kind") == OA_BATCH_KIND and b.get("id") == OA_BATCH_ID]
        return found[0] if len(found) == 1 else None

    def orcid_projection_batch_problem(self, item: dict) -> Optional[str]:
        """None when the sample names the orcid-works-anchor batch and that batch is recorded EXECUTED, else the reason."""
        if _mapping(item.get("provenance")).get("capture_batch_id") != OA_BATCH_ID:
            return f"the sample must name the orcid-works-anchor batch {OA_BATCH_ID} in provenance.capture_batch_id"
        batch = self.orcid_anchor_batch_entry()
        if batch is None:
            return f"no single api_capture_batches entry {OA_BATCH_ID} is recorded"
        if batch.get("batch_state") != "EXECUTED":
            return "its batch is not recorded as EXECUTED: a projection exists only after the human's single run"
        return None

    def check_orcid_projection_kind_binding(self, item: dict, path: str) -> None:
        sample_path = item.get("path")
        under = isinstance(sample_path, str) and sample_path.startswith(OP_SAMPLES_PREFIX)
        if (under or item.get("label") == OP_SAMPLE_LABEL) and item.get("sample_kind") != OP_SAMPLE_KIND:
            self.add("ORCID_PROJECTION_MISLABELLED", f"{path}.sample_kind", f"a file under {OP_SAMPLES_PREFIX} needs sample_kind {OP_SAMPLE_KIND}")

    def check_orcid_projection_sample(self, item: dict, path: str) -> set[str]:
        """Rules for one record file of the orcid-anchor-projection-v1 replay fixture, and the shared projection sidecar."""
        registered: set[str] = set()
        for name in OP_SAMPLE_FLAGS:
            if item.get(name) is not False:
                self.add("ORCID_PROJECTION_MISLABELLED", f"{path}.{name}", "must be boolean false")
        for name, wanted in (("label", OP_SAMPLE_LABEL), ("acquisition_mode", "LIVE_API"), ("source", "orcid")):
            if item.get(name) != wanted:
                self.add("ORCID_PROJECTION_MISLABELLED", f"{path}.{name}", f"must be {wanted}")
        self.reject_release_attribution(item, path, "API_BATCH_RELEASE_ATTRIBUTION")
        sample_path, sidecar_path = item.get("path"), item.get("sidecar_path")
        for name, value in (("path", sample_path), ("sidecar_path", sidecar_path)):
            if not (isinstance(value, str) and value.startswith(OP_SAMPLES_PREFIX) and value.endswith(".json")):
                self.add("ORCID_PROJECTION_BAD_PATH", f"{path}.{name}", f"must be a .json file under {OP_SAMPLES_PREFIX}")
        if isinstance(sample_path, str) and sample_path == sidecar_path:
            self.add("ORCID_PROJECTION_BAD_PATH", f"{path}.sidecar_path", "must differ from the sample path")
        provenance = _mapping(item.get("provenance"))
        where = f"{path}.provenance"
        for key in sorted(set(map(str, provenance)) - OP_PROVENANCE_KEYS):
            self.add("ORCID_PROJECTION_UNKNOWN_KEY", f"{where}.{key}", "not a field of a projection fixture's provenance")
        for name in OP_SAMPLE_DIGESTS:
            if not (isinstance(provenance.get(name), str) and SHA256_RE.match(provenance[name])):
                self.add("MALFORMED_INTEGRITY", f"{where}.{name}", "needs 64 lowercase hex characters")
        for name in OP_SAMPLE_COUNTS:
            if type(provenance.get(name)) is not int or provenance[name] < 0:
                self.add("EMPTY_REAL_SAMPLE" if name.endswith("bytes") else "WRONG_TYPE", f"{where}.{name}", "must be a non-negative integer")
        for name in ("license_spdx", "attribution", "not_measured"):
            if not _nonblank(provenance.get(name)):
                self.add("MISSING_FIELD", f"{where}.{name}", "projection fixture provenance needs this field")
        for name, wanted in (("rule_version", OA_PROJECTION["rule_version"]), ("decision", OA_PROJECTION["decision"]),
                             ("cohort_sha256", OA_COHORT["sha256"]), ("anchor_doi_list_sha256", OA_PROJECTION["anchor_doi_list_sha256"])):
            if provenance.get(name) != wanted:
                self.add("ORCID_PROJECTION_BAD_SCOPE", f"{where}.{name}", f"must be the K-3c (a) value {wanted}")
        ordinal = provenance.get("record_ordinal")
        if not (type(ordinal) is int and 1 <= ordinal <= OA_BOUNDS["n"]):
            self.add("WRONG_TYPE", f"{where}.record_ordinal", "must be the record ordinal, an integer from 1 to 12")
            ordinal = None
        if not (isinstance(provenance.get("retrieval_date"), str) and DATE_RE.match(provenance["retrieval_date"])):
            self.add("ORCID_ANCHOR_TIME_IN_GIT", f"{where}.retrieval_date", "a UTC date only (YYYY-MM-DD), never a time of day")
        self.check_orcid_projection_batch_agreement(provenance, ordinal, where)
        content = self.samples.get(sample_path) if isinstance(sample_path, str) else None
        sidecar_bytes = self.samples.get(sidecar_path) if isinstance(sidecar_path, str) else None
        for name, data, digest, size in (("sample", content, "sample_sha256", "sample_bytes"),
                                         ("sidecar", sidecar_bytes, "sidecar_sha256", "sidecar_bytes")):
            if data is None:
                continue
            if hashlib.sha256(data).hexdigest() != provenance.get(digest):
                self.add("ORCID_PROJECTION_HASH_MISMATCH", f"{where}.{digest}", f"does not match the {name} bytes")
            if len(data) != provenance.get(size):
                self.add("ORCID_PROJECTION_HASH_MISMATCH", f"{where}.{size}", f"actual {name} size is {len(data)}")
        if not isinstance(sidecar_path, str):
            self.add("MISSING_FIELD", f"{path}.sidecar_path", "the projection sidecar must be registered")
        else:
            registered.add(sidecar_path)
            if sidecar_bytes is None:
                self.add("MISSING_FILE", f"{path}.sidecar_path", f"{sidecar_path} is absent")
        if content is not None and sidecar_bytes is not None:
            self.check_orcid_projection_content(content, sidecar_bytes, provenance, ordinal, path)
        return registered

    def check_orcid_projection_batch_agreement(self, provenance: dict, ordinal: Optional[int], where: str) -> None:
        batch = self.orcid_anchor_batch_entry()
        if batch is None or batch.get("batch_state") != "EXECUTED":
            return  # reported once, as REAL_SAMPLE_BEFORE_EXECUTION
        execution = _mapping(batch.get("execution"))
        for name, wanted in (("batch_record_sha256", _mapping(batch.get("batch_record")).get("sha256")),
                             ("order_sha256", _mapping(batch.get("order")).get("sha256")),
                             ("retrieval_date", execution.get("date"))):
            if provenance.get(name) != wanted:
                self.add("ORCID_PROJECTION_DISAGREES_WITH_BATCH", f"{where}.{name}", f"must equal the EXECUTED batch {OA_BATCH_ID}")
        recorded = _mapping(execution.get("records")).get("ok_recorded")
        if ordinal is not None and not (isinstance(recorded, list) and ordinal in recorded):
            self.add("ORCID_PROJECTION_DISAGREES_WITH_BATCH", f"{where}.record_ordinal", "only a record the capture recorded (OK_RECORDED) has a body to project")

    def check_orcid_projection_content(self, content: bytes, sidecar_bytes: bytes, provenance: dict, ordinal: Optional[int], path: str) -> None:
        """The fixture and its sidecar against each other and the provenance: the K-3c (a) iD rule (the holder and the sentinel
        only), no time of day, public visibility only, the recorded counts. The DOI rule (anchor DOIs only) needs the recomputed
        anchor list, so the dataset tests check it, not this validator."""
        try:
            document = json.loads(content.decode("utf-8"))
            sidecar = json.loads(sidecar_bytes.decode("utf-8"))
        except (UnicodeDecodeError, ValueError):
            self.add("ORCID_PROJECTION_BAD_CONTENT", f"{path}.path", "the fixture and its sidecar must be UTF-8 JSON")
            return
        if not (isinstance(document, dict) and isinstance(sidecar, dict)):
            self.add("ORCID_PROJECTION_BAD_CONTENT", f"{path}.path", "the fixture and its sidecar must be JSON objects")
            return
        problems: list[tuple[str, str]] = []
        for key, wanted in (("ruleVersion", OA_PROJECTION["rule_version"]), ("cohortSha256", OA_COHORT["sha256"]),
                            ("anchorDoiCount", OA_PROJECTION["anchor_dois"]), ("anchorDoiListSha256", OA_PROJECTION["anchor_doi_list_sha256"]),
                            ("reservedPrefix", OA_PROJECTION["reserved_doi_prefix"]), ("sentinel", OA_PROJECTION["sentinel"])):
            if not _same(sidecar.get(key), wanted):
                problems.append(("sidecar_path", f"the sidecar's {key} must be the K-3c (a) value"))
        if _canonical_json(sidecar.get("order")) != _canonical_json({"path": OA_ORDER_PATH, "sha256": provenance.get("order_sha256")}):
            problems.append(("sidecar_path", "the sidecar's order must name the order with provenance.order_sha256"))
        records = sidecar.get("records")
        mine = [r for r in records if isinstance(r, dict) and r.get("recordOrdinal") == ordinal] if isinstance(records, list) else []
        holder = mine[0].get("holder") if len(mine) == 1 else None
        if len(mine) != 1:
            problems.append(("sidecar_path", "the sidecar must hold exactly one record for provenance.record_ordinal"))
        else:
            record = mine[0]
            for key, wanted in (("privateBodySha256", provenance.get("private_body_sha256")), ("retrievalDateUtc", provenance.get("retrieval_date")),
                                ("keptGroupCount", provenance.get("kept_group_count")), ("keptWorkSummaryCount", provenance.get("kept_work_summary_count")),
                                ("nonAnchorGroupCount", provenance.get("non_anchor_group_count")), ("trackedCapExcluded", False)):
                if not _same(record.get(key), wanted):
                    problems.append(("sidecar_path", f"the sidecar record's {key} must equal the provenance"))
            if not _orcid_checksum_valid(holder) or holder == OA_PROJECTION["sentinel"]:
                problems.append(("sidecar_path", "the sidecar record's holder must be a checksum-valid iD and never the sentinel"))
                holder = None
        allowed = {OA_PROJECTION["sentinel"]} | ({holder} if holder else set())
        for name, data in (("path", content), ("sidecar_path", sidecar_bytes)):
            text = data.decode("utf-8")
            if any(found not in allowed for found in ORCID_SHAPE_RE.findall(text)):
                problems.append((name, "an iD other than the record's holder and the sentinel is present (K-3c (a))"))
            if OP_TIME_RE.search(text):
                problems.append((name, "a time of day is present; the projection keeps UTC midnights and dates only"))
        if holder and document.get("path") != f"/{holder}/works":
            problems.append(("path", "the fixture's works path must name the sidecar record's holder"))
        groups = document.get("group")
        if not isinstance(groups, list) or any(not isinstance(g, dict) for g in groups):
            problems.append(("path", "the fixture's group must be a list of objects"))
        else:
            summaries = [s for g in groups for s in (g.get("work-summary") or []) if isinstance(s, dict)]
            if len(groups) != provenance.get("kept_group_count") or len(summaries) != provenance.get("kept_work_summary_count"):
                problems.append(("path", "the fixture's group and work-summary counts must equal the provenance"))
            if any(s.get("visibility") != "public" for s in summaries):
                problems.append(("path", "every kept work summary is public"))
        for name, message in problems:
            self.add("ORCID_PROJECTION_BAD_CONTENT", f"{path}.{name}", message)

    def check_orcid_sample(self, item: dict, path: str) -> set[str]:
        """Rules for the exact-bytes CSV sample of the one ORCID lookup, and its sidecar."""
        registered: set[str] = set()
        for name in ("counts_as_real_linkage", "counts_as_acquisition_traffic", "representative", "synthetic",
                     "is_authenticated_identity", "is_researcher_match_verdict"):
            if item.get(name) is not False:
                self.add("ORCID_SAMPLE_MISLABELLED", f"{path}.{name}", "must be boolean false")
        if item.get("dblp_derived") is not False:
            self.add("ORCID_SAMPLE_DBLP_DERIVED", f"{path}.dblp_derived", "must be boolean false: only the lookup input iD came from DBLP")
        if item.get("label") != ORCID_SAMPLE_LABEL:
            self.add("ORCID_SAMPLE_MISLABELLED", f"{path}.label", f"must be {ORCID_SAMPLE_LABEL}")
        if item.get("acquisition_mode") != "LIVE_API":
            self.add("ORCID_SAMPLE_MISLABELLED", f"{path}.acquisition_mode", "must be LIVE_API")
        if item.get("source") != "orcid":
            self.add("ORCID_SAMPLE_MISLABELLED", f"{path}.source", "must be orcid")
        provenance = _mapping(item.get("provenance"))
        for name in sorted(API_SAMPLE_DBLP_KEYS & set(map(str, provenance))):
            self.add("ORCID_SAMPLE_DBLP_DERIVED", f"{path}.provenance.{name}", "DBLP sampling provenance cannot sit on an ORCID lookup sample")
        self.reject_release_attribution(item, path, "ORCID_SAMPLE_RELEASE_ATTRIBUTION")
        sample_path, sidecar_path = item.get("path"), item.get("sidecar_path")
        for name, value in (("path", sample_path), ("sidecar_path", sidecar_path)):
            if not (isinstance(value, str) and value.startswith(ORCID_SAMPLES_PREFIX)):
                self.add("ORCID_SAMPLE_BAD_PATH", f"{path}.{name}", f"must be a file under {ORCID_SAMPLES_PREFIX}")
        if isinstance(sample_path, str) and sample_path == sidecar_path:
            self.add("ORCID_SAMPLE_BAD_PATH", f"{path}.sidecar_path", "must differ from the sample path")
        for name in ORCID_SAMPLE_DIGESTS:
            value = provenance.get(name)
            if not (isinstance(value, str) and SHA256_RE.match(value)):
                self.add("MALFORMED_INTEGRITY", f"{path}.provenance.{name}", "needs 64 lowercase hex characters")
        for name in ("lookup_id", "capture_batch_id", "request_url", "content_type", "license_spdx", "attribution", "not_measured"):
            if not _nonblank(provenance.get(name)):
                self.add("MISSING_FIELD", f"{path}.provenance.{name}", "ORCID lookup sample provenance needs this field")
        retrieved = provenance.get("retrieved_at")
        if not (isinstance(retrieved, str) and UTC_TIME_RE.match(retrieved)):
            self.add("BAD_EVIDENCE", f"{path}.provenance.retrieved_at", "must be a UTC YYYY-MM-DDTHH:MM:SSZ string")
        if provenance.get("http_status") != 200 or type(provenance.get("http_status")) is not int:
            self.add("ORCID_SAMPLE_DISAGREES_WITH_LOOKUP", f"{path}.provenance.http_status", "a sampled body comes from an HTTP 200 response")
        count, size, length = provenance.get("sample_records"), provenance.get("sample_bytes"), provenance.get("raw_body_byte_length")
        if type(count) is not int or count < 1:
            self.add("EMPTY_REAL_SAMPLE", f"{path}.provenance.sample_records", "must be a positive integer for a nonempty sample")
        elif count != 1:
            self.add("ORCID_SAMPLE_ROWS", f"{path}.provenance.sample_records", "exactly one data row was authorized and returned")
        if type(size) is not int or size < 1:
            self.add("EMPTY_REAL_SAMPLE", f"{path}.provenance.sample_bytes", "must be a positive integer for a nonempty sample")
        if type(length) is not int or length < 1 or (type(size) is int and length != size):
            self.add("ORCID_SAMPLE_DISAGREES_WITH_LOOKUP", f"{path}.provenance.raw_body_byte_length", "the sample is the exact response body, so the lengths must be equal")
        if provenance.get("sample_sha256") != provenance.get("raw_body_sha256"):
            self.add("ORCID_SAMPLE_DISAGREES_WITH_LOOKUP", f"{path}.provenance.raw_body_sha256", "the sample is the exact response body, so the hashes must be equal")
        content = self.samples.get(sample_path) if isinstance(sample_path, str) else None
        sidecar_bytes = self.samples.get(sidecar_path) if isinstance(sidecar_path, str) else None
        if content is not None:
            if hashlib.sha256(content).hexdigest() != provenance.get("sample_sha256"):
                self.add("ORCID_SAMPLE_HASH_MISMATCH", f"{path}.provenance.sample_sha256", "does not match the sample bytes")
            if len(content) != size:
                self.add("ORCID_SAMPLE_HASH_MISMATCH", f"{path}.provenance.sample_bytes", f"actual size is {len(content)}")
            self.check_orcid_sample_csv(content, path)
        if not isinstance(sidecar_path, str):
            self.add("MISSING_FIELD", f"{path}.sidecar_path", "the sidecar must be registered")
        else:
            registered.add(sidecar_path)
            if sidecar_bytes is None:
                self.add("MISSING_FILE", f"{path}.sidecar_path", f"{sidecar_path} is absent")
            else:
                if hashlib.sha256(sidecar_bytes).hexdigest() != provenance.get("sidecar_sha256"):
                    self.add("ORCID_SAMPLE_HASH_MISMATCH", f"{path}.provenance.sidecar_sha256", "does not match the sidecar bytes")
                self.check_orcid_sample_sidecar(sidecar_bytes, item, provenance, path)
        self.check_orcid_sample_lookup_agreement(item, provenance, path)
        return registered

    def check_orcid_sample_csv(self, content: bytes, path: str) -> None:
        """The sample is a header row plus exactly one data row of exactly the three selected fields for the one iD."""
        try:
            text = content.decode("utf-8")
        except UnicodeDecodeError:
            self.add("ORCID_SAMPLE_BAD_CSV", f"{path}.path", "must be UTF-8 text")
            return
        if "\r" in text:
            self.add("ORCID_SAMPLE_BAD_CSV", f"{path}.path", "the observed body has LF line endings and no CR")
        lines = text.split("\n")
        if lines and lines[-1] == "":
            lines.pop()
        if not lines or lines[0] != ORCID_SAMPLE_HEADER:
            columns = lines[0].split(",") if lines else []
            code = "ORCID_SAMPLE_EXTRA_FIELDS" if len(columns) != len(ORCID_SAMPLE_FIELDS) else "ORCID_SAMPLE_BAD_CSV"
            self.add(code, f"{path}.path", f"the header row must be exactly {ORCID_SAMPLE_HEADER}: no other field is selected")
            return
        rows = lines[1:]
        if len(rows) != 1:
            self.add("ORCID_SAMPLE_ROWS", f"{path}.path", f"holds {len(rows)} data rows but exactly one was authorized and returned")
            return
        cells = rows[0].split(",")
        if len(cells) != len(ORCID_SAMPLE_FIELDS):
            self.add("ORCID_SAMPLE_EXTRA_FIELDS", f"{path}.path", "the data row must hold exactly the three selected fields")
        elif cells[0] != ORCID_LOOKUP_ORCID:
            self.add("ORCID_SAMPLE_OTHER_ID", f"{path}.path", f"the data row must be for {ORCID_LOOKUP_ORCID}: no other iD is authorized")
        elif not (cells[1].strip() and cells[2].strip()):
            self.add("EMPTY_REAL_SAMPLE", f"{path}.path", "the name fields may not be empty")

    def check_orcid_sample_sidecar(self, raw: bytes, item: dict, provenance: dict, path: str) -> None:
        try:
            sidecar = json.loads(raw.decode("utf-8"))
        except (UnicodeDecodeError, ValueError) as exc:
            self.add("BAD_SIDECAR", f"{path}.sidecar_path", f"not JSON: {exc}")
            return
        if not isinstance(sidecar, dict):
            self.add("BAD_SIDECAR", f"{path}.sidecar_path", "must be a JSON object")
            return
        if sidecar.get("sidecar_schema") != ORCID_SAMPLE_SIDECAR_SCHEMA:
            self.add("BAD_SIDECAR", f"{path}.sidecar_path", f"needs sidecar_schema {ORCID_SAMPLE_SIDECAR_SCHEMA}")
        if sidecar.get("label") != ORCID_SAMPLE_LABEL or sidecar.get("synthetic") is not False or sidecar.get("dblp_derived") is not False:
            self.add("ORCID_SAMPLE_MISLABELLED", f"{path}.sidecar_path", f"needs label {ORCID_SAMPLE_LABEL}, synthetic false and dblp_derived false")
        for flag in ("is_authenticated_identity", "is_researcher_match_verdict", "counts_as_real_linkage", "representative"):
            if sidecar.get(flag) is not False:
                self.add("ORCID_SAMPLE_MISLABELLED", f"{path}.sidecar_path", f"{flag} must be false")
        self.reject_release_attribution(sidecar, f"{path}.sidecar_path", "ORCID_SAMPLE_RELEASE_ATTRIBUTION")
        statements = sidecar.get("statements")
        if not (isinstance(statements, list) and statements and all(_nonblank(entry) for entry in statements)):
            self.add("MISSING_FIELD", f"{path}.sidecar_path", "the sidecar needs a non-empty statements list")
        authorization = _mapping(sidecar.get("authorization"))
        if authorization.get("verification") != "HUMAN_WORK_ORDER" or not _nonblank(authorization.get("path")):
            self.add("MISSING_EVIDENCE", f"{path}.sidecar_path", "the sidecar needs its HUMAN_WORK_ORDER authorization")
        checks = (
            ("sample_id", item.get("sample_id")),
            ("provider", item.get("source")),
            ("classification", item.get("classification")),
            ("acquisition_mode", item.get("acquisition_mode")),
            ("lookup_id", provenance.get("lookup_id")),
            ("capture_batch_id", provenance.get("capture_batch_id")),
            ("sample.path", item.get("path")),
            ("sample.sha256", provenance.get("sample_sha256")),
            ("sample.bytes", provenance.get("sample_bytes")),
            ("sample.data_rows", provenance.get("sample_records")),
            ("response.raw_body_sha256", provenance.get("raw_body_sha256")),
            ("response.raw_body_byte_length", provenance.get("raw_body_byte_length")),
            ("response.retrieved_at", provenance.get("retrieved_at")),
            ("response.http_status", provenance.get("http_status")),
            ("response.content_type", provenance.get("content_type")),
            ("request.url", provenance.get("request_url")),
            ("captured_with.batch_record_sha256", provenance.get("batch_record_sha256")),
            ("captured_with.order_sha256", provenance.get("order_sha256")),
            ("captured_with.policy_sha256", provenance.get("policy_sha256")),
            ("captured_with.script_sha256", provenance.get("script_sha256")),
            ("captured_with.transport_sha256", provenance.get("transport_sha256")),
            ("captured_with.requests_jsonl_sha256", provenance.get("requests_jsonl_sha256")),
            ("license.spdx", provenance.get("license_spdx")),
            ("attribution", provenance.get("attribution")),
        )
        for dotted, expected in checks:
            if _get(sidecar, dotted) != expected:
                self.add("PROVENANCE_DISAGREES_WITH_SIDECAR", f"{path}.provenance", f"{dotted} disagrees with the manifest")
        if _mapping(sidecar.get("request")).get("params") != ORCID_LOOKUP_PARAMS:
            self.add("PROVENANCE_DISAGREES_WITH_SIDECAR", f"{path}.provenance", "request.params disagree with the one authorized request")

    def check_orcid_sample_lookup_agreement(self, item: dict, provenance: dict, path: str) -> None:
        lookup = self.orcid_lookup_of(item)
        if lookup is None:
            return
        execution = _mapping(lookup.get("execution"))
        record = _mapping(lookup.get("batch_record"))
        pairs = (
            ("capture_batch_id", lookup.get("id")),
            ("batch_record_sha256", record.get("sha256")),
            ("order_sha256", _mapping(lookup.get("order")).get("sha256")),
            ("policy_sha256", _mapping(lookup.get("policy")).get("sha256")),
            ("script_sha256", execution.get("script_sha256")),
            ("transport_sha256", execution.get("transport_sha256")),
            ("requests_jsonl_sha256", execution.get("requests_jsonl_sha256")),
            ("raw_body_sha256", execution.get("raw_body_sha256")),
            ("raw_body_byte_length", execution.get("raw_body_byte_length")),
            ("http_status", execution.get("http_status")),
            ("content_type", execution.get("content_type")),
            ("request_url", _mapping(lookup.get("request")).get("url")),
        )
        for name, expected in pairs:
            if provenance.get(name) != expected:
                self.add("ORCID_SAMPLE_DISAGREES_WITH_LOOKUP", f"{path}.provenance.{name}", "disagrees with the EXECUTED lookup record")
        if item.get("source") != lookup.get("source"):
            self.add("ORCID_SAMPLE_DISAGREES_WITH_LOOKUP", f"{path}.source", "disagrees with the lookup record")

    def check_api_execution(self, execution: Any, batch: dict, path: str) -> None:
        """The recorded outcome of an EXECUTED batch. Structural: it grants nothing and clears nothing."""
        if not isinstance(execution, dict):
            self.add("WRONG_TYPE", path, "must be a mapping")
            return
        for key in sorted(set(map(str, execution)) - API_EXECUTION_KEYS):
            if not RELEASE_KEY.search(key):
                self.add("API_BATCH_UNKNOWN_KEY", f"{path}.{key}", "not a field of an execution record")
        if execution.get("consumed_state") != "CONSUMED":
            self.add("API_BATCH_BAD_STATE", f"{path}.consumed_state", "an EXECUTED batch is CONSUMED: no second batch is authorized by it")
        for name in ("started_at", "finished_at"):
            value = execution.get(name)
            if not (isinstance(value, str) and UTC_TIME_RE.match(value)):
                self.add("BAD_EVIDENCE", f"{path}.{name}", "must be a UTC YYYY-MM-DDTHH:MM:SSZ string")
        for name in ("script_sha256", "transport_sha256", "requests_jsonl_sha256"):
            value = execution.get(name)
            if not (isinstance(value, str) and SHA256_RE.match(value)):
                self.add("MALFORMED_INTEGRITY", f"{path}.{name}", "needs 64 lowercase hex characters")
        if not _nonblank(execution.get("body_bytes_unit")):
            self.add("MISSING_FIELD", f"{path}.body_bytes_unit", "must state that the unit is application-level body bytes")
        attempts, total = execution.get("get_attempts"), execution.get("cumulative_body_bytes")
        if type(attempts) is not int or attempts < 0:
            self.add("API_BATCH_BOUND_MISSING", f"{path}.get_attempts", "needs a non-negative integer")
        elif attempts > API_CEILINGS["max_get_attempts"]:
            self.add("API_BATCH_BOUND_OVER_CEILING", f"{path}.get_attempts", "exceeds the attempt ceiling")
        if type(total) is not int or total < 0:
            self.add("API_BATCH_BOUND_MISSING", f"{path}.cumulative_body_bytes", "needs a non-negative integer")
        elif total > API_CEILINGS["max_cumulative_body_bytes"]:
            self.add("API_BATCH_BOUND_OVER_CEILING", f"{path}.cumulative_body_bytes", "exceeds the cumulative body ceiling")
        providers = execution.get("providers")
        if not isinstance(providers, dict) or not providers:
            self.add("MISSING_FIELD", f"{path}.providers", "needs the per-provider outcomes")
            return
        planned_providers = _mapping(batch.get("providers"))
        attempted_total = 0
        for name, outcome in providers.items():
            where = f"{path}.providers.{name}"
            if name == "orcid":
                if not (isinstance(outcome, dict) and outcome.get("state") == "BLOCKED" and outcome.get("attempted") == 0 and type(outcome.get("attempted")) is int):
                    self.add("API_BATCH_ORCID_REQUESTED", where, "ORCID stays BLOCKED with 0 attempts")
                continue
            if name not in API_PROVIDER_HOSTS or not isinstance(outcome, dict):
                self.add("API_BATCH_BAD_PROVIDER", where, f"must be one of {sorted(API_PROVIDER_HOSTS)} or orcid")
                continue
            if outcome.get("state") not in API_EXECUTION_PROVIDER_STATES:
                self.add("API_BATCH_BAD_STATE", f"{where}.state", f"must be one of {list(API_EXECUTION_PROVIDER_STATES)}")
            counts = {key: outcome.get(key) for key in API_EXECUTION_COUNT_KEYS}
            if any(type(value) is not int or value < 0 for value in counts.values()):
                self.add("API_BATCH_EXECUTION_INCONSISTENT", where, f"{list(API_EXECUTION_COUNT_KEYS)} must be non-negative integers")
                continue
            attempted_total += counts["attempted"]
            stopped = outcome.get("state") == "STOPPED"
            planned = _mapping(planned_providers.get(name)).get("planned_requests")
            if type(planned) is int and counts["planned"] != planned:
                self.add("API_BATCH_EXECUTION_INCONSISTENT", f"{where}.planned", "must equal the provider's planned_requests")
            if counts["attempted"] != counts["ok_recorded"] + counts["no_match"] + (1 if stopped else 0):
                self.add("API_BATCH_EXECUTION_INCONSISTENT", f"{where}.attempted", "must equal the recorded, no-match and stopping attempts")
            if counts["attempted"] + counts["skipped"] != counts["planned"]:
                self.add("API_BATCH_EXECUTION_INCONSISTENT", f"{where}.skipped", "attempted plus skipped must equal planned")
            if stopped and not (_nonblank(_mapping(outcome.get("stopped_by")).get("outcome")) and type(_mapping(outcome.get("stopped_by")).get("seq")) is int):
                self.add("API_BATCH_EXECUTION_INCONSISTENT", f"{where}.stopped_by", "a STOPPED provider names the stopping outcome and request seq")
            if not stopped and "stopped_by" in outcome:
                self.add("API_BATCH_EXECUTION_INCONSISTENT", f"{where}.stopped_by", "only a STOPPED provider has stopped_by")
        if type(attempts) is int and attempted_total != attempts:
            self.add("API_BATCH_EXECUTION_INCONSISTENT", f"{path}.get_attempts", f"must equal the providers' attempts ({attempted_total})")

    def check_unregistered(self, registered: set[str]) -> None:
        exempt = EXEMPT_SAMPLE_PATHS | {str(self.doc.get("synthetic_fixture_sidecar"))}
        for path in self.samples:
            if path not in registered and path not in exempt:
                self.add("UNREGISTERED_SAMPLE_FILE", path, "every sample file needs a manifest entry")

    # Readiness.

    # Phase 3H: separate LIVE_API batches. Optional list. Every rule is a structural rule, none grants authorization.

    def check_api_capture_batches(self) -> None:
        if API_BATCH_KEY not in self.doc:
            return
        batches = self.doc[API_BATCH_KEY]
        if not isinstance(batches, list):
            self.add("WRONG_TYPE", API_BATCH_KEY, "must be a list of batch records")
            return
        seen: set[Any] = set()
        for index, batch in enumerate(batches):
            path = f"{API_BATCH_KEY}[{index}]"
            if not isinstance(batch, dict):
                self.add("WRONG_TYPE", path, "a batch record must be a mapping")
                continue
            if batch.get("id") in seen:
                self.add("API_BATCH_DUPLICATE_ID", f"{path}.id", "batch ids must be unique")
            seen.add(batch.get("id"))
            self.check_api_batch(batch, path)

    def check_api_batch(self, batch: dict, path: str) -> None:
        if batch.get("batch_kind") == CR_BATCH_KIND:
            # Phase 4G (H-CR-9): its own kind with its own coded ceilings. A batch without batch_kind keeps the api-pilot rules.
            self.check_crossref_batch(batch, path)
            return
        if batch.get("batch_kind") == OW_BATCH_KIND:
            # Phase 4I (D-7): its own kind, holding only the section E-C C.4 items. The api-pilot rules are not used for it.
            self.check_orcid_works_batch(batch, path)
            return
        if batch.get("batch_kind") == OA_BATCH_KIND:
            # Phase 4K (4K-VAL-DSE-5): its own kind and its own coded values. Neither the api-pilot nor the 4I rules are used for it.
            self.check_orcid_anchor_batch(batch, path)
            return
        if batch.get("batch_kind") == OVY_BATCH_KIND:
            # U4 A2 (work order 94): its own kind and its own coded values (OVY_*). No other kind's rules are used for it.
            self.check_venue_year_batch(batch, path)
            return
        for key in sorted(set(map(str, batch)) - API_BATCH_KEYS):
            if not RELEASE_KEY.search(key):
                self.add("API_BATCH_UNKNOWN_KEY", f"{path}.{key}", "not a field of an API capture batch, so nothing validates it")
        self.reject_release_attribution(batch, path, "API_BATCH_RELEASE_ATTRIBUTION")
        if not (isinstance(batch.get("id"), str) and API_BATCH_ID_RE.match(batch["id"])):
            self.add("API_BATCH_BAD_ID", f"{path}.id", "must look like api-pilot-YYYY-MM-DD-bN")
        if batch.get("mode") != "LIVE_API":
            self.add("API_BATCH_BAD_MODE", f"{path}.mode", "an API capture batch is LIVE_API, never BULK_EXTRACT")
        for flag in API_BATCH_FALSE_FLAGS:
            if flag not in batch:
                self.add("MISSING_FIELD", f"{path}.{flag}", "the distinctness label is required")
            elif batch[flag] is not False:
                code = "API_BATCH_DBLP_DERIVED" if flag in ("dblp_derived", "counts_as_dblp_acquisition_traffic") else "API_BATCH_BAD_LABEL"
                self.add(code, f"{path}.{flag}", "must be false: this batch is separate from the DBLP order, bulk releases, and stage limits")
        state = batch.get("batch_state")
        if state not in API_BATCH_STATES:
            self.add("API_BATCH_BAD_STATE", f"{path}.batch_state", f"must be one of {list(API_BATCH_STATES)}")
        record = batch.get("batch_record")
        if state == "EXECUTED":
            if not isinstance(record, dict):
                self.add("MISSING_FIELD", f"{path}.batch_record", "an EXECUTED batch records its batch-record path and sha256")
            else:
                # The record lives in the ignored cache, so its hash is recorded and never verified from here.
                self.check_api_file_ref(record, f"{path}.batch_record", "datasets/cache/api-pilot/", verify=False)
            # Phase 3I (finding F1): the execution block is REQUIRED on an EXECUTED batch. Nothing is invented for a batch that lacks it.
            if "execution" not in batch:
                self.add("API_BATCH_EXECUTION_MISSING", f"{path}.execution", "an EXECUTED batch must record its execution outcomes")
            else:
                self.check_api_execution(batch["execution"], batch, f"{path}.execution")
        elif "batch_record" in batch:
            self.add("API_BATCH_BAD_STATE", f"{path}.batch_record", "only an EXECUTED batch has a batch record")
        if state != "EXECUTED" and "execution" in batch:
            self.add("API_BATCH_BAD_STATE", f"{path}.execution", "only an EXECUTED batch has execution outcomes")
        for name, prefix, suffix in (
            ("order", "datasets/acquisition-orders/", ".yaml"),
            ("policy", "datasets/sampling-policy/", ".json"),
            ("work_order", "docs/agent-runs/", ""),
        ):
            reference = batch.get(name)
            if not isinstance(reference, dict):
                self.add("MISSING_FIELD" if name not in batch else "WRONG_TYPE", f"{path}.{name}", "needs a mapping with path and sha256")
                continue
            self.check_api_file_ref(reference, f"{path}.{name}", prefix, suffix=suffix)
            if name == "order" and reference.get("path") == DBLP_ORDER_PATH:
                self.add("API_BATCH_DBLP_DERIVED", f"{path}.order.path", "the consumed DBLP order cannot authorize an API batch")
        self.check_api_input(batch.get("input"), f"{path}.input")
        planned = self.check_api_providers(batch.get("providers"), f"{path}.providers")
        self.check_api_bounds(batch.get("bounds"), f"{path}.bounds", planned)
        self.check_api_orcid(batch.get("orcid"), f"{path}.orcid")
        statements = batch.get("statements")
        if not (isinstance(statements, list) and statements and all(_nonblank(item) for item in statements)):
            self.add("MISSING_FIELD", f"{path}.statements", "needs a non-empty list of distinctness statements")

    # Phase 4I (I1-DS item 6): the orcid-works-pilot batch kind. Structural only; the entry holds only section E-C C.4 items.

    def check_orcid_works_batch(self, batch: dict, path: str) -> None:
        for key in sorted(set(map(str, batch)) - OW_BATCH_KEYS):
            self.add("ORCID_WORKS_UNKNOWN_KEY", f"{path}.{key}", "not a field of an orcid-works-pilot batch: the entry holds only the section E-C C.4 items")
        self.reject_release_attribution(batch, path, "API_BATCH_RELEASE_ATTRIBUTION")
        identifier = batch.get("id")
        if not (isinstance(identifier, str) and OW_BATCH_ID_RE.match(identifier)):
            self.add("API_BATCH_BAD_ID", f"{path}.id", "must look like orcid-works-pilot-YYYY-MM-DD-bN")
            identifier = None
        if batch.get("mode") != "LIVE_API":
            self.add("API_BATCH_BAD_MODE", f"{path}.mode", "an API capture batch is LIVE_API, never BULK_EXTRACT")
        if batch.get("source") != "orcid":
            self.add("API_BATCH_BAD_PROVIDER", f"{path}.source", "an orcid-works-pilot batch requests ORCID only")
        for flag in API_BATCH_FALSE_FLAGS:
            if flag not in batch:
                self.add("MISSING_FIELD", f"{path}.{flag}", "the distinctness label is required")
            elif batch[flag] is not False:
                self.add("API_BATCH_BAD_LABEL", f"{path}.{flag}", "must be false: this batch is separate from the DBLP order, bulk releases, and stage limits")
        for name, prefix, suffix in (
            ("order", "datasets/acquisition-orders/", ".yaml"),
            ("policy", "datasets/sampling-policy/", ".json"),
            ("work_order", "docs/agent-runs/", ""),
            ("authority", "docs/agent-runs/", ""),
            ("er_policy", "modules/entity-resolution/policy/", ".md"),
        ):
            reference = batch.get(name)
            if not isinstance(reference, dict):
                self.add("MISSING_FIELD" if name not in batch else "WRONG_TYPE", f"{path}.{name}", "needs a mapping with path and sha256")
                continue
            self.check_api_file_ref(reference, f"{path}.{name}", prefix, suffix=suffix)
        er_policy = batch.get("er_policy")
        if isinstance(er_policy, dict) and _canonical_json(er_policy) != _canonical_json(OW_ER_POLICY):
            self.add("ORCID_WORKS_BAD_ER_POLICY", f"{path}.er_policy", "must pin orcid-works-listing-v1 by its recorded path, sha256 and label")
        if _canonical_json(batch.get("cohort")) != _canonical_json(OW_COHORT):
            self.add("ORCID_WORKS_BAD_COHORT", f"{path}.cohort", "must be the ratified cohort: its SHA-256, size 2 and slot order A then B, and nothing else")
        if _canonical_json(batch.get("request")) != _canonical_json(OW_REQUEST):
            self.add("ORCID_WORKS_BAD_REQUEST", f"{path}.request", "must be the human's selected anonymous /works route exactly")
        if _canonical_json(batch.get("bounds")) != _canonical_json(OW_BOUNDS):
            self.add("ORCID_WORKS_BAD_BOUNDS", f"{path}.bounds", "must repeat the 03 section 5 limits exactly")
        wanted_cache = f"{OW_CACHE_PREFIX}{identifier}/" if identifier else None
        if wanted_cache is None or batch.get("cache_dir") != wanted_cache or local_cache_path_problem(wanted_cache):
            self.add("BAD_PATH", f"{path}.cache_dir", f"must be {OW_CACHE_PREFIX}<batch id>/ in the ignored local cache")
        if batch.get("statements") != list(OW_STATEMENTS):
            self.add("ORCID_WORKS_BAD_PROSE", f"{path}.statements", "must be exactly the fixed distinctness statements (no free prose can carry a result)")
        state = batch.get("batch_state")
        if state not in OW_BATCH_STATES:
            self.add("API_BATCH_BAD_STATE", f"{path}.batch_state", f"must be one of {list(OW_BATCH_STATES)}")
        if "note" in batch and batch.get("note") != OW_NOTES.get(state):
            self.add("ORCID_WORKS_BAD_PROSE", f"{path}.note", "must be exactly the fixed note for the batch state (no free prose can carry a result)")
        if state == "EXECUTED":
            self.check_orcid_works_execution(batch, path, wanted_cache)
        else:
            for name in ("execution", "batch_record", "deletion"):
                if name in batch:
                    self.add("API_BATCH_BAD_STATE", f"{path}.{name}", f"only an EXECUTED batch has {name}")
            if "g2_status" in batch:
                self.add("ORCID_WORKS_BAD_G2_STATUS", f"{path}.g2_status", "only an EXECUTED batch records a G2 closure status (D-G2)")
        self.check_orcid_works_git_surface(batch, path)

    def check_orcid_works_execution(self, batch: dict, path: str, wanted_cache: Optional[str]) -> None:
        execution = batch.get("execution")
        if not isinstance(execution, dict):
            self.add("API_BATCH_EXECUTION_MISSING", f"{path}.execution", "an EXECUTED batch records its date, consumed state and closure note")
        else:
            for key in sorted(set(map(str, execution)) - OW_EXECUTION_KEYS):
                self.add("ORCID_WORKS_PER_REQUEST_FIELD", f"{path}.execution.{key}", "the execution record holds only the date, the consumed state and the closure note")
            if not (isinstance(execution.get("date"), str) and DATE_RE.match(execution["date"])):
                self.add("ORCID_WORKS_NOT_A_DATE", f"{path}.execution.date", "a date only (YYYY-MM-DD), with no time or duration")
            if execution.get("consumed_state") != "CONSUMED":
                self.add("API_BATCH_BAD_STATE", f"{path}.execution.consumed_state", "an EXECUTED batch is CONSUMED")
            if execution.get("closure_note") != OW_CLOSURE_NOTE:
                self.add("ORCID_WORKS_BAD_CLOSURE_NOTE", f"{path}.execution.closure_note", f"must read exactly: {OW_CLOSURE_NOTE}")
        record = batch.get("batch_record")
        if not isinstance(record, dict) or set(record) != {"path", "sha256"}:
            self.add("MISSING_FIELD", f"{path}.batch_record", "an EXECUTED batch records only its batch-record path and sha256")
        else:
            # The record lives in the ignored cache: its hash is recorded and never verified from here.
            self.check_api_file_ref(record, f"{path}.batch_record", wanted_cache or OW_CACHE_PREFIX, verify=False)
        deletion = batch.get("deletion")
        if deletion is not None:
            if not isinstance(deletion, dict) or set(deletion) != OW_DELETION_KEYS:
                self.add("ORCID_WORKS_BAD_DELETION", f"{path}.deletion", "the I6 confirmation holds only the date, the approver and the batch-record hash")
            else:
                if not (isinstance(deletion["date"], str) and DATE_RE.match(deletion["date"])):
                    self.add("ORCID_WORKS_NOT_A_DATE", f"{path}.deletion.date", "a date only (YYYY-MM-DD)")
                if not (isinstance(deletion["approver"], str) and OW_APPROVER_RE.fullmatch(deletion["approver"])):
                    self.add("MISSING_FIELD", f"{path}.deletion.approver", "the human who approved the deletion: a name only (letters, spaces, . ' -)")
                if not isinstance(record, dict) or deletion["batch_record_sha256"] != record.get("sha256"):
                    self.add("ORCID_WORKS_BAD_DELETION", f"{path}.deletion.batch_record_sha256", "must equal the batch-record hash")
        self.check_orcid_works_g2_status(batch, path)

    def check_orcid_works_g2_status(self, batch: dict, path: str) -> None:
        """EXECUTED only: the fixed-vocabulary G2 closure status (human order 6; D-G2, D-8). Structural: it grants and clears nothing."""
        where = f"{path}.g2_status"
        if "g2_status" not in batch:
            self.add("ORCID_WORKS_BAD_G2_STATUS", where, "an EXECUTED batch records its G2 closure status: g2_w, g2_r and the derived g2 (D-G2)")
            return
        status = batch["g2_status"]
        if not isinstance(status, dict) or set(status) != OW_G2_KEYS:
            self.add("ORCID_WORKS_BAD_G2_STATUS", where, "must be a mapping with exactly the keys g2_w, g2_r and g2")
            return
        g2_w, g2_r, g2 = status["g2_w"], status["g2_r"], status["g2"]
        valid_w = isinstance(g2_w, str) and g2_w in OW_G2_W_VALUES
        valid_r = isinstance(g2_r, str) and g2_r in OW_G2_R_VALUES
        if not valid_w:
            self.add("ORCID_WORKS_BAD_G2_STATUS", f"{where}.g2_w", f"must be one of {list(OW_G2_W_VALUES)} (G2-W closes only for the observed works-summary shape)")
        if not valid_r:
            self.add("ORCID_WORKS_BAD_G2_STATUS", f"{where}.g2_r", "must be OPEN: this batch kind cannot close G2-R, which needs a separately authorized /record read")
        if not (isinstance(g2, str) and g2 in set(OW_G2_DERIVED.values())):
            self.add("ORCID_WORKS_BAD_G2_STATUS", f"{where}.g2", f"must be one of {sorted(set(OW_G2_DERIVED.values()))}")
        elif valid_w and valid_r and g2 != OW_G2_DERIVED[(g2_w, g2_r)]:
            self.add("ORCID_WORKS_BAD_G2_STATUS", f"{where}.g2", "is derived: PARTIALLY_CLOSED when g2_w is CLOSED_OBSERVED_SHAPE and g2_r is OPEN, OPEN when both are OPEN")

    def check_orcid_works_git_surface(self, node: Any, path: str) -> None:
        """Every string in the entry: no raw iD, no hash outside the pin fields, no per-request or per-slot result, no time."""
        if isinstance(node, dict):
            for key, child in node.items():
                if NAME_KEY_RE.search(str(key)):
                    self.add("ORCID_WORKS_NAME_FIELD", f"{path}.{key}", "no name field may enter Git")
                self.check_orcid_works_git_surface(child, f"{path}.{key}")
        elif isinstance(node, list):
            for index, child in enumerate(node):
                self.check_orcid_works_git_surface(child, f"{path}[{index}]")
        elif isinstance(node, str):
            if ORCID_SHAPE_RE.search(node):
                self.add("ORCID_WORKS_RAW_ID", path, "a raw iD never enters Git")
            pin = OW_HASH_PATHS.search(path) and SHA256_RE.fullmatch(node)
            if OW_HEX_RE.search(node) and not pin:
                self.add("ORCID_WORKS_HASH_NOT_ALLOWED", path, "only the file pins, the cohort hash and the batch-record hash may enter Git (no iD hash, no per-body hash)")
            if OW_RESULT_WORDS.search(node) or OW_SLOT_PROSE_RE.search(node) or (not pin and OW_STATUS_RE.search(node)):
                self.add("ORCID_WORKS_PER_REQUEST_FIELD", path, "a per-request outcome, HTTP status or per-slot result never enters Git unless D-8 names it")
            if OW_TIME_RE.search(node) and not path.endswith(".url_template"):
                self.add("ORCID_WORKS_TIME_IN_GIT", path, "dates only: no time of day or duration in Git")

    # Phase 4K (4K-VAL-DSE-5): the orcid-works-anchor batch kind. Structural only; one fixed batch with coded values.

    def check_orcid_anchor_batch(self, batch: dict, path: str) -> None:
        present = set(map(str, batch))
        for key in sorted(present - OA_BATCH_KEYS):
            self.add("ORCID_ANCHOR_UNKNOWN_KEY", f"{path}.{key}", "not a field of an orcid-works-anchor batch, so nothing validates it")
        for key in sorted(OA_REQUIRED_KEYS - present):
            self.add("MISSING_FIELD", f"{path}.{key}", "a required field of an orcid-works-anchor batch")
        self.reject_release_attribution(batch, path, "API_BATCH_RELEASE_ATTRIBUTION")
        identifier = batch.get("id")
        if not (isinstance(identifier, str) and OA_BATCH_ID_RE.match(identifier)):
            self.add("API_BATCH_BAD_ID", f"{path}.id", "must look like orcid-works-anchor-YYYY-MM-DD-bN")
        elif identifier != OA_BATCH_ID:
            self.add("ORCID_ANCHOR_ID_MISMATCH", f"{path}.id", f"this kind has exactly one batch, {OA_BATCH_ID}")
        if "order_id" in batch and batch.get("order_id") != OA_ORDER_ID:
            self.add("ORCID_ANCHOR_ID_MISMATCH", f"{path}.order_id", f"must be {OA_ORDER_ID}, the order this batch belongs to")
        if batch.get("mode") != "LIVE_API":
            self.add("API_BATCH_BAD_MODE", f"{path}.mode", "an API capture batch is LIVE_API, never BULK_EXTRACT")
        if batch.get("source") != "orcid":
            self.add("API_BATCH_BAD_PROVIDER", f"{path}.source", "an orcid-works-anchor batch requests ORCID only")
        for flag in API_BATCH_FALSE_FLAGS:
            if flag in batch and batch[flag] is not False:
                self.add("API_BATCH_BAD_LABEL", f"{path}.{flag}", "must be false: this batch is separate from the DBLP order, bulk releases, and stage limits")
        for name, prefix, suffix in (
            ("order", "datasets/acquisition-orders/", ".yaml"),
            ("work_order", "docs/agent-runs/", ""),
            ("authorization_evidence", "docs/agent-runs/", ""),
            ("preparation_order", "docs/agent-runs/", ""),
            ("decision_record", "docs/agent-runs/", ""),
        ):
            reference = batch.get(name)
            if name not in batch:
                continue
            if not isinstance(reference, dict) or set(reference) != {"path", "sha256"}:
                self.add("WRONG_TYPE", f"{path}.{name}", "needs a mapping with exactly path and sha256")
                continue
            self.check_api_file_ref(reference, f"{path}.{name}", prefix, suffix=suffix)
            if name in OA_FIXED_REFS and _canonical_json(reference) != _canonical_json(OA_FIXED_REFS[name]):
                self.add("ORCID_ANCHOR_ORDER_BINDING", f"{path}.{name}", f"must name {OA_FIXED_REFS[name]['path']} with its recorded sha256")
        if isinstance(batch.get("order"), dict) and batch["order"].get("path") != OA_ORDER_PATH:
            self.add("ORCID_ANCHOR_ORDER_BINDING", f"{path}.order.path", f"must be {OA_ORDER_PATH}")
        for name, expected, code, what in (
            ("cohort", OA_COHORT, "ORCID_ANCHOR_BAD_COHORT", "the frozen K-3e (i) cohort: its SHA-256, size 12 and rule version, and nothing else"),
            ("excluded_pilot_slots", OA_PILOT_EXCLUSION, "ORCID_ANCHOR_PILOT_NOT_EXCLUDED", "K-3e (i): both 4I pilot slots excluded, size 2, with the ratified 4I pilot-pair digest"),
            ("request", OA_REQUEST, "ORCID_ANCHOR_BAD_REQUEST", "the human's selected anonymous /works route exactly"),
            ("bounds", OA_BOUNDS, "ORCID_ANCHOR_BAD_BOUNDS", "the K-3a limits exactly, with their number types (1 GET per iD, concurrency 1, 5.0 s, 15.0, 30.0 and 60.0 s, 1,048,576 B and 12,582,912 B)"),
            ("projection", OA_PROJECTION, "ORCID_ANCHOR_BAD_PROJECTION", "the K-3c (a) scope: orcid-anchor-projection-v1 over the 29 anchor DOIs (their list digest), the reserved prefix and the sentinel"),
            ("retention", OA_RETENTION, "ORCID_ANCHOR_BAD_RETENTION", "the human's DEC-3 retention period, cutoff 2026-11-30 23:59 America/Chicago and notice trigger exactly"),
        ):
            if name in batch and _canonical_json(batch.get(name)) != _canonical_json(expected):
                self.add(code, f"{path}.{name}", f"must be {what}")
        if "cache_dir" in batch and (batch.get("cache_dir") != OA_CACHE_DIR or local_cache_path_problem(OA_CACHE_DIR)):
            self.add("BAD_PATH", f"{path}.cache_dir", f"must be {OA_CACHE_DIR} in the ignored local cache")
        if "statements" in batch and batch.get("statements") != list(OA_STATEMENTS):
            self.add("ORCID_ANCHOR_BAD_PROSE", f"{path}.statements", "must be exactly the fixed distinctness statements")
        state = batch.get("batch_state")
        if state not in OA_BATCH_STATES:
            self.add("API_BATCH_BAD_STATE", f"{path}.batch_state", f"must be one of {list(OA_BATCH_STATES)}")
            state = None
        elif "note" in batch and batch.get("note") != (OA_DELETED_NOTE if state == "EXECUTED" and "deletion" in batch else OA_NOTES[state]):
            self.add("ORCID_ANCHOR_BAD_PROSE", f"{path}.note", "must be exactly the fixed note for the batch state (and, once EXECUTED, "
                     "for whether a deletion block is recorded)")
        items_state = self.check_orcid_anchor_doc_items(batch.get("open_documentation_items"), f"{path}.open_documentation_items")
        if state in ("ISSUED", "EXECUTED"):
            # 4K-POST-DSE-8: an EXECUTED batch was ISSUED first, so it keeps the issuance block and the ruled documentation items.
            human_order = _mapping(batch.get("issuance")).get("human_order")
            if not (isinstance(batch.get("issuance"), dict) and set(batch["issuance"]) == {"human_order"}
                    and isinstance(human_order, dict) and set(human_order) == {"path", "sha256"}):
                self.add("ORCID_ANCHOR_ISSUANCE_MISSING", f"{path}.issuance",
                         f"an {state} batch needs exactly issuance.human_order, the human's issuing order by path and sha256")
            else:
                self.check_api_file_ref(human_order, f"{path}.issuance.human_order", "docs/agent-runs/")
            if items_state not in ("DOCUMENTED", "HUMAN_RULING"):
                self.add("ORCID_ANCHOR_OPEN_ITEMS_UNRULED", f"{path}.open_documentation_items.items_state",
                         f"an {state} batch needs every open documentation item documented or an explicit human ruling (issuance_rule)")
        elif state == "DRAFT" and "issuance" in batch:
            self.add("API_BATCH_BAD_STATE", f"{path}.issuance", "only an ISSUED or EXECUTED batch has an issuance block")
        if state == "EXECUTED":
            self.check_orcid_anchor_execution(batch, path)
            self.check_orcid_anchor_deletion(batch, path)
        else:
            for name in ("execution", "batch_record", "deletion"):
                if name in batch:
                    self.add("API_BATCH_BAD_STATE", f"{path}.{name}", f"only an EXECUTED batch has {name}")
        self.check_orcid_anchor_order_binding(batch, path, state, items_state)
        self.check_orcid_anchor_decision(batch, path, state)
        self.check_orcid_anchor_git_surface(batch, path)

    def check_orcid_anchor_execution(self, batch: dict, path: str) -> None:
        """4K-POST-DSE-8: the EXECUTED and CONSUMED record. Coded vocabulary and integers only, checked for consistency: the
        accounting identity, attempted = OK_RECORDED + STOPPED, STOPPED 0 or 1, and the recorded, stopped and skipped record
        ordinals partitioning 1..n. A date only, never a time. Structural: it grants and clears nothing."""
        where = f"{path}.execution"
        execution = batch.get("execution")
        if not isinstance(execution, dict):
            self.add("API_BATCH_EXECUTION_MISSING", where, "an EXECUTED batch records its execution: date, consumed state, run state, "
                     "stop reason, record ordinals, accounting and the human's post-run report")
        else:
            present = set(map(str, execution))
            for key in sorted(present - OA_EXECUTION_KEYS):
                self.add("ORCID_ANCHOR_UNKNOWN_KEY", f"{where}.{key}", "not a field of the execution record")
            for key in sorted(OA_EXECUTION_KEYS - present):
                self.add("MISSING_FIELD", f"{where}.{key}", "a required field of the execution record")
            if "date" in execution and not (isinstance(execution["date"], str) and DATE_RE.match(execution["date"])):
                self.add("ORCID_ANCHOR_TIME_IN_GIT", f"{where}.date", "a UTC date only (YYYY-MM-DD), with no time or duration")
            if "consumed_state" in execution and execution["consumed_state"] != "CONSUMED":
                self.add("API_BATCH_BAD_STATE", f"{where}.consumed_state", "an EXECUTED batch is CONSUMED")
            run_state, ended_by = execution.get("run_state"), execution.get("ended_by")
            if "run_state" in execution and run_state not in OA_RUN_STATES:
                self.add("ORCID_ANCHOR_BAD_EXECUTION", f"{where}.run_state", f"must be one of {list(OA_RUN_STATES)}")
            if "ended_by" in execution and ended_by not in OA_STOP_OUTCOMES + OA_SKIP_REASONS + ("NONE",):
                self.add("ORCID_ANCHOR_BAD_EXECUTION", f"{where}.ended_by", "must be a capture stop outcome, a skip reason or NONE")
            report = execution.get("human_report")
            if "human_report" in execution:
                if not (isinstance(report, dict) and set(report) == {"path", "sha256"}):
                    self.add("WRONG_TYPE", f"{where}.human_report", "needs exactly the human's post-run report by path and sha256")
                else:
                    self.check_api_file_ref(report, f"{where}.human_report", "docs/agent-runs/")
            accounting = self.check_orcid_anchor_accounting(execution.get("accounting"), f"{where}.accounting")
            self.check_orcid_anchor_records(execution.get("records"), f"{where}.records", accounting, run_state, ended_by)
        record = batch.get("batch_record")
        if not (isinstance(record, dict) and set(record) == {"path", "sha256"}):
            self.add("MISSING_FIELD", f"{path}.batch_record", "an EXECUTED batch records only its batch-record path and sha256")
        elif record.get("path") != OA_BATCH_RECORD_PATH:
            self.add("BAD_PATH", f"{path}.batch_record.path", f"must be {OA_BATCH_RECORD_PATH}")
        else:
            # The record lives in the ignored cache: its hash is recorded and never verified from here.
            self.check_api_file_ref(record, f"{path}.batch_record", OA_CACHE_DIR, verify=False)

    def check_orcid_anchor_deletion(self, batch: dict, path: str) -> None:
        """4K-RET-DSE-11: the optional deletion block of an EXECUTED entry, with the 4I I6 form and rules. Structural only: the
        cache is never read, so this checks the record of the human's confirmation, not the absence of the directories."""
        if "deletion" not in batch:
            return
        where = f"{path}.deletion"
        deletion = batch["deletion"]
        if not (isinstance(deletion, dict) and set(map(str, deletion)) == OA_DELETION_KEYS):
            self.add("ORCID_ANCHOR_BAD_DELETION", where, "the deletion confirmation holds exactly the date, the approver and the batch-record hash")
            return
        if not (isinstance(deletion["date"], str) and DATE_RE.match(deletion["date"])):
            self.add("ORCID_ANCHOR_TIME_IN_GIT", f"{where}.date", "a date only (YYYY-MM-DD), with no time or duration")
        if not (isinstance(deletion["approver"], str) and OW_APPROVER_RE.fullmatch(deletion["approver"])):
            self.add("MISSING_FIELD", f"{where}.approver", "the human who approved the deletion: a name only (letters, spaces, . ' -)")
        record = batch.get("batch_record")
        if not (isinstance(record, dict) and isinstance(deletion["batch_record_sha256"], str)
                and deletion["batch_record_sha256"] == record.get("sha256")):
            self.add("ORCID_ANCHOR_BAD_DELETION", f"{where}.batch_record_sha256", "must equal the batch-record hash")

    def check_orcid_anchor_accounting(self, node: Any, where: str) -> Optional[dict]:
        if not (isinstance(node, dict) and set(node) == set(OA_ACCOUNTING_KEYS)
                and all(type(node[key]) is int and node[key] >= 0 for key in OA_ACCOUNTING_KEYS)):
            self.add("ORCID_ANCHOR_BAD_ACCOUNTING", where, f"must hold exactly the non-negative integers {list(OA_ACCOUNTING_KEYS)}")
            return None
        problems = []
        if node["n"] != OA_BOUNDS["n"]:
            problems.append(f"n must be N = {OA_BOUNDS['n']}")
        if node["ok_recorded"] + node["tracked_cap_excluded"] + node["stopped"] + node["skipped"] != node["n"]:
            problems.append("OK_RECORDED + TRACKED_CAP_EXCLUDED + STOPPED + SKIPPED must equal N")
        if node["stopped"] not in (0, 1):
            problems.append("STOPPED must be 0 or 1")
        if node["attempted"] != node["ok_recorded"] + node["tracked_cap_excluded"] + node["stopped"]:
            problems.append("attempted must equal the recorded (OK_RECORDED + TRACKED_CAP_EXCLUDED) plus STOPPED")
        for problem in problems:
            self.add("ORCID_ANCHOR_BAD_ACCOUNTING", where, problem)
        return None if problems else node

    def check_orcid_anchor_records(self, node: Any, where: str, accounting: Optional[dict], run_state: Any, ended_by: Any) -> None:
        """Which records were recorded, which one stopped the batch and which were skipped: ordinals and coded words only."""
        if not (isinstance(node, dict) and set(node) == OA_EXECUTION_RECORD_KEYS):
            self.add("ORCID_ANCHOR_BAD_EXECUTION", where, f"must hold exactly {sorted(OA_EXECUTION_RECORD_KEYS)}")
            return
        n = OA_BOUNDS["n"]
        ok, stopped, skipped = node["ok_recorded"], node["stopped"], node["skipped"]
        ordinal = lambda value: type(value) is int and 1 <= value <= n  # noqa: E731
        problems = []
        if not (isinstance(ok, list) and all(ordinal(k) for k in ok) and ok == sorted(set(ok))):
            problems.append(("ok_recorded", "must be the ascending, distinct ordinals (1 to 12) of the recorded records"))
            ok = None
        if stopped is not None and not (isinstance(stopped, dict) and set(stopped) == {"record", "outcome"} and ordinal(stopped["record"])
                                        and stopped["outcome"] in OA_STOP_OUTCOMES):
            problems.append(("stopped", "must be null or exactly {record, outcome}: the stopping record's ordinal and its stop outcome"))
            stopped = False
        if skipped is not None and not (isinstance(skipped, dict) and set(skipped) == {"first", "last", "reason"} and ordinal(skipped["first"])
                                        and ordinal(skipped["last"]) and skipped["first"] <= skipped["last"]
                                        and skipped["reason"] in OA_SKIP_REASONS):
            problems.append(("skipped", "must be null or exactly {first, last, reason}: one contiguous range of ordinals and its skip reason"))
            skipped = False
        if ok is not None and stopped is not False and skipped is not False:
            covered = list(ok) + ([stopped["record"]] if stopped else []) + (list(range(skipped["first"], skipped["last"] + 1)) if skipped else [])
            if sorted(covered) != list(range(1, n + 1)):
                problems.append(("", "the recorded, stopped and skipped ordinals must partition 1 to 12, each record once"))
            if stopped and (any(k > stopped["record"] for k in ok) or (skipped and skipped["first"] != stopped["record"] + 1)):
                problems.append(("", "records run in frozen order: every recorded record precedes the stop, and the skips follow it"))
            if accounting is not None:
                # ok_recorded lists every record the capture recorded; the projection may later count some TRACKED_CAP_EXCLUDED.
                if (len(ok), 1 if stopped else 0,
                        (skipped["last"] - skipped["first"] + 1) if skipped else 0) != (
                        accounting["ok_recorded"] + accounting["tracked_cap_excluded"], accounting["stopped"], accounting["skipped"]):
                    problems.append(("", "the record ordinals must agree with the accounting"))
            # The capture's run_state is INTERRUPTED_OR_FAILED whenever a failure was recorded, whatever ended the run, so that
            # state is admissible beside each of the three forms below.
            if stopped:
                if run_state not in ("STOPPED", "INTERRUPTED_OR_FAILED") or ended_by != stopped["outcome"]:
                    problems.append(("", "a stopped record means run_state STOPPED (or INTERRUPTED_OR_FAILED) and ended_by equal to its outcome"))
                if skipped and skipped["reason"] != "AFTER_STOP":
                    problems.append(("skipped", "the records after a stop are skipped with reason AFTER_STOP"))
            elif run_state == "STOPPED":
                problems.append(("stopped", "a STOPPED run names its stopping record"))
            elif skipped:
                if run_state not in ("ENDED_BY_SKIP", "INTERRUPTED_OR_FAILED") or ended_by != skipped["reason"] or skipped["reason"] == "AFTER_STOP":
                    problems.append(("", "a run ended by skips with no stop is ENDED_BY_SKIP (or INTERRUPTED_OR_FAILED), ended by its skip reason, never AFTER_STOP"))
            elif run_state not in ("COMPLETE", "INTERRUPTED_OR_FAILED") or ended_by != "NONE":
                problems.append(("", "a run with no stop and no skip is COMPLETE (or INTERRUPTED_OR_FAILED) and ended by NONE"))
        for key, message in problems:
            self.add("ORCID_ANCHOR_BAD_EXECUTION", f"{where}.{key}" if key else where, message)

    def check_orcid_anchor_doc_items(self, node: Any, path: str) -> Optional[str]:
        """The order's open documentation items, mirrored. Returns the items state when the block is well formed."""
        if node is None:
            return None
        if not isinstance(node, dict):
            self.add("WRONG_TYPE", path, "needs a mapping with source, items, items_state and rule")
            return None
        for key in sorted(set(map(str, node)) - OA_DOC_ITEMS_KEYS):
            self.add("ORCID_ANCHOR_UNKNOWN_KEY", f"{path}.{key}", "not a field of the open documentation items")
        problems = []
        if _canonical_json(node.get("source")) != _canonical_json(OA_DOC_ITEMS_SOURCE):
            problems.append(("source", "must name phase-4k/05-documentation-questions-d1-d7.md with its recorded sha256"))
        else:
            self.check_api_file_ref(node["source"], f"{path}.source", "docs/agent-runs/")
        if node.get("items") != OA_DOC_ITEMS:
            problems.append(("items", f"must list exactly {OA_DOC_ITEMS}, as the order does"))
        if node.get("rule") != OA_DOC_ITEMS_RULE:
            problems.append(("rule", "must restate the order's issuance rule exactly"))
        state = node.get("items_state")
        if state not in OA_DOC_ITEMS_STATES:
            problems.append(("items_state", f"must be one of {list(OA_DOC_ITEMS_STATES)}"))
            state = None
        resolution = node.get("resolution")
        if state == "OPEN" and "resolution" in node:
            problems.append(("resolution", "an OPEN items state has no resolution: nothing is documented or ruled"))
        elif state in ("DOCUMENTED", "HUMAN_RULING"):
            if not (isinstance(resolution, dict) and set(resolution) == {"path", "sha256"}):
                problems.append(("resolution", f"{state} needs the record of the reads or the human ruling, by path and sha256"))
                state = None
            else:
                self.check_api_file_ref(resolution, f"{path}.resolution", "docs/agent-runs/")
        for key, message in problems:
            self.add("ORCID_ANCHOR_BAD_DOC_ITEMS", f"{path}.{key}", message)
        return state if not problems else None

    def check_orcid_anchor_order_binding(self, batch: dict, path: str, state: Optional[str], items_state: Optional[str]) -> None:
        """The order record's executable fields against the coded values, and its state fields against the entry."""
        reference = batch.get("order")
        if not (isinstance(reference, dict) and reference.get("path") == OA_ORDER_PATH):
            return
        order = _repo_yaml(OA_ORDER_PATH)
        where = f"{path}.order"
        if not isinstance(order, dict):
            self.add("ORCID_ANCHOR_ORDER_BINDING", where, "the order record cannot be read as a mapping")
            return
        route = _mapping(order.get("route"))
        cohort = _mapping(order.get("cohort"))
        retention = _mapping(order.get("retention"))
        tracking = _mapping(order.get("git_tracking"))
        tracked = tracking.get("may_be_tracked")
        documentation = _mapping(order.get("open_documentation_items"))
        authorized = dict(OA_BOUNDS, cookies=OA_REQUEST["cookies"], credentials=OA_REQUEST["credentials"], cohort_sha256=OA_COHORT["sha256"])
        items = documentation.get("items")
        expected: list[tuple[str, Any, Any]] = [
            ("order_schema_version", order.get("order_schema_version"), OA_ORDER_SCHEMA),
            ("order_id", order.get("order_id"), OA_ORDER_ID),
            ("batch_id", order.get("batch_id"), OA_BATCH_ID),
            ("batch_kind", order.get("batch_kind"), OA_BATCH_KIND),
            ("mode", order.get("mode"), "live_api"),
            ("sources", order.get("sources"), ["orcid"]),
            ("hosts", order.get("hosts"), [OA_REQUEST["host"]]),
            ("issued_by", order.get("issued_by"), "human"),
            ("destination", order.get("destination"), OA_CACHE_DIR),
            ("route.request", route.get("request"), f"{OA_REQUEST['method']} {OA_REQUEST['url_template']}"),
            ("route.accept", route.get("accept"), OA_REQUEST["accept"]),
            ("route.authenticated", route.get("authenticated"), OA_REQUEST["authenticated"]),
            ("authorized", order.get("authorized"), authorized),
            ("cohort.sha256", cohort.get("sha256"), OA_COHORT["sha256"]),
            ("cohort.size", cohort.get("size"), OA_COHORT["size"]),
            ("cohort.rule_version", cohort.get("rule_version"), OA_COHORT["rule_version"]),
            ("retention.decision_record", retention.get("decision_record"), OA_FIXED_REFS["decision_record"]),
            ("open_documentation_items.items", [_mapping(item).get("id") for item in items] if isinstance(items, list) else None, OA_DOC_ITEMS),
            ("open_documentation_items.source.path", _mapping(documentation.get("source")).get("path"), OA_DOC_ITEMS_SOURCE["path"]),
        ]
        expected += [(name, order.get(name), value) for name, value in OA_FIXED_REFS.items()]
        expected += [(f"retention.{key}", retention.get(key), value) for key, value in OA_RETENTION.items()]
        if state is not None:
            # 4K-POST-DSE-8: the order is the human's ISSUED order; an EXECUTED entry leaves it ISSUED, as the 4I order was left.
            expected.append(("order_status", order.get("order_status"), "ISSUED" if state == "EXECUTED" else state))
        if items_state is not None:
            expected.append(("open_documentation_items.status", documentation.get("status"), items_state))
        for field_name, actual, wanted in expected:
            if _canonical_json(actual) != _canonical_json(wanted):
                self.add("ORCID_ANCHOR_ORDER_BINDING", where, f"the order's {field_name} does not equal the coded or recorded value")
        for field_name, text, needles in (
            ("cohort.pilot_pair_check", cohort.get("pilot_pair_check"), (OA_PILOT_EXCLUSION["pilot_pair_sha256"],)),
            ("cohort.funnel.excluded_pilot_slots", _mapping(cohort.get("funnel")).get("excluded_pilot_slots"),
             (f"{OA_PILOT_EXCLUSION['size']} iDs", OA_PILOT_EXCLUSION["rule"])),
            ("git_tracking.rule", tracking.get("rule"), (OA_PROJECTION["decision"], f"{OA_PROJECTION['anchor_dois']} DBLP cohort DOIs")),
            ("git_tracking.may_be_tracked[0]", tracked[0] if isinstance(tracked, list) and tracked else None,
             (OA_PROJECTION["rule_version"], OA_PROJECTION["sentinel"])),
        ):
            if not (isinstance(text, str) and all(needle in text for needle in needles)):
                self.add("ORCID_ANCHOR_ORDER_BINDING", where, f"the order's {field_name} does not state the coded value")
        if state in ("ISSUED", "EXECUTED"):
            issuance = _mapping(order.get("issuance"))
            if _canonical_json(issuance.get("human_order")) != _canonical_json(_mapping(batch.get("issuance")).get("human_order")):
                self.add("ORCID_ANCHOR_ORDER_BINDING", where, "the order's issuance.human_order does not equal the entry's")
        elif state == "DRAFT" and "issuance" in order:
            self.add("ORCID_ANCHOR_ORDER_BINDING", where, "a DRAFT order has no issuance block")

    def check_orcid_anchor_decision(self, batch: dict, path: str, state: Optional[str]) -> None:
        """DEC-3 records this batch: DECIDED_BATCH_SCOPE_ONLY, and k3_decision.new_batch names the same order, batch and cohort."""
        decision = _mapping(_mapping(self.doc.get("human_decisions")).get(BATCH_SCOPE_DECISION))
        new_batch = _mapping(_mapping(_mapping(decision.get("scoped_choice")).get("k3_decision")).get("new_batch"))
        wanted = {"order": OA_ORDER_PATH, "batch_id": OA_BATCH_ID, "batch_kind": OA_BATCH_KIND,
                  "cohort_sha256": OA_COHORT["sha256"], "cohort_size": OA_COHORT["size"]}
        if state is not None:
            # 4K-POST-DSE-8: new_batch.order_status is the order's status (ISSUED once executed); new_batch.batch_state, required
            # once EXECUTED and otherwise optional, is the entry's state.
            wanted["order_status"] = "ISSUED" if state == "EXECUTED" else state
            if state == "EXECUTED" or "batch_state" in new_batch:
                wanted["batch_state"] = state
        if decision.get("status") != DECISION_BATCH_SCOPE_STATUS:
            self.add("ORCID_ANCHOR_DECISION_MISMATCH", f"human_decisions.{BATCH_SCOPE_DECISION}.status",
                     f"{path} needs {BATCH_SCOPE_DECISION} recorded as {DECISION_BATCH_SCOPE_STATUS}")
        where = f"human_decisions.{BATCH_SCOPE_DECISION}.scoped_choice.k3_decision.new_batch"
        for key, value in wanted.items():
            if not _same(new_batch.get(key), value):
                self.add("ORCID_ANCHOR_DECISION_MISMATCH", f"{where}.{key}", f"must equal the value of {path}")

    def check_orcid_anchor_git_surface(self, node: Any, path: str, root: str = "") -> None:
        """Every string in the entry: no iD but the sentinel, no hash outside the pins, no per-request result, no time but the cutoff."""
        root = root or path
        if isinstance(node, dict):
            for key, child in node.items():
                if NAME_KEY_RE.search(str(key)):
                    self.add("ORCID_ANCHOR_NAME_FIELD", f"{path}.{key}", "no name field may enter this entry")
                self.check_orcid_anchor_git_surface(child, f"{path}.{key}", root)
        elif isinstance(node, list):
            for index, child in enumerate(node):
                self.check_orcid_anchor_git_surface(child, f"{path}[{index}]", root)
        elif isinstance(node, str):
            sentinel = path == f"{root}.projection.sentinel" and node == OA_PROJECTION["sentinel"]
            if ORCID_SHAPE_RE.search(node) and not sentinel:
                self.add("ORCID_ANCHOR_RAW_ID", path, "no iD enters this entry; only the reserved sentinel, in projection.sentinel")
            pin = OA_HASH_PATHS.search(path) and SHA256_RE.fullmatch(node)
            if OW_HEX_RE.search(node) and not pin:
                self.add("ORCID_ANCHOR_HASH_NOT_ALLOWED", path, "only the file pins and the cohort, pilot-pair and anchor-list digests may sit here")
            # 4K-POST-DSE-8: an EXECUTED entry's coded stop and skip reasons (K-3c (a) admits the full batch accounting); the
            # vocabulary is enforced by check_orcid_anchor_records, and every free-text field is still scanned.
            coded = OA_RESULT_PATHS.search(path) and node in OA_STOP_OUTCOMES + OA_SKIP_REASONS + ("NONE",)
            if (OW_RESULT_WORDS.search(node) and not coded) or OW_SLOT_PROSE_RE.search(node) or (not pin and not sentinel and OW_STATUS_RE.search(node)):
                self.add("ORCID_ANCHOR_PER_REQUEST_FIELD", path, "a per-request outcome, HTTP status or per-record result never enters this entry")
            if OW_TIME_RE.search(node) and not path.endswith(".url_template") and not OA_TIME_PATHS.search(path):
                self.add("ORCID_ANCHOR_TIME_IN_GIT", path, "no time of day or duration here, except the retention cutoff")

    # U4 option A2: openalex-venue-year batches and private derived artifacts.

    def check_venue_year_batch(self, batch: dict, path: str) -> None:
        present = set(map(str, batch))
        for key in sorted(present - OVY_BATCH_KEYS):
            self.add("OPENALEX_VENUE_YEAR_UNKNOWN_KEY", f"{path}.{key}", "not a field of an openalex-venue-year batch, so nothing validates it")
        for key in sorted(OVY_REQUIRED_KEYS - present):
            self.add("MISSING_FIELD", f"{path}.{key}", "a required field of an openalex-venue-year batch")
        self.reject_release_attribution(batch, path, "API_BATCH_RELEASE_ATTRIBUTION")
        identifier = batch.get("id")
        id_order = ovy_batch_order_id(identifier)  # D13: a real calendar date and a canonical positive batch number
        if id_order is None:
            self.add("API_BATCH_BAD_ID", f"{path}.id", "must look like openalex-venue-year-YYYY-MM-DD-bN, with a real calendar date "
                     "and N a positive integer without a leading zero")
        order_id = batch.get("order_id")
        if "order_id" in batch:
            if not ovy_order_id_ok(order_id):
                self.add("OPENALEX_VENUE_YEAR_ID_MISMATCH", f"{path}.order_id", "must look like openalex-venue-year-YYYY-MM-DD, with a real calendar date")
            elif id_order is not None and id_order != order_id:
                self.add("OPENALEX_VENUE_YEAR_ID_MISMATCH", f"{path}.order_id", f"the batch id must be <order id>-bN, so the order id is {id_order}")
            else:
                # Work order 5A-DSE-A2-R1: one batch per order, so two entries never share an order file, a directory or a marker.
                seen = self._ovy_order_ids
                if order_id in seen:
                    self.add("OPENALEX_VENUE_YEAR_DUPLICATE_ORDER", f"{path}.order_id", f"the order {order_id} already belongs to {seen[order_id]}")
                else:
                    seen[order_id] = path
        own_order = ovy_order_path(order_id) if ovy_order_id_ok(order_id) else None
        own_cache = ovy_cache_dir(identifier) if id_order is not None else None
        if batch.get("mode") != "LIVE_API":
            self.add("API_BATCH_BAD_MODE", f"{path}.mode", "an API capture batch is LIVE_API, never BULK_EXTRACT")
        if batch.get("source") != "openalex":
            self.add("API_BATCH_BAD_PROVIDER", f"{path}.source", "an openalex-venue-year batch requests OpenAlex only")
        for flag in API_BATCH_FALSE_FLAGS:
            if flag in batch and batch[flag] is not False:
                self.add("API_BATCH_BAD_LABEL", f"{path}.{flag}", "must be false: this batch is separate from the DBLP order, bulk releases, and stage limits")
        for name, prefix, suffix in (("order", "datasets/acquisition-orders/", ".yaml"), ("policy", "datasets/sampling-policy/", ".json"),
                                     ("work_order", "docs/agent-runs/", ""), ("authorization_evidence", "docs/agent-runs/", ""),
                                     ("proposal_record", "docs/agent-runs/", "")):
            reference = batch.get(name)
            if name not in batch:
                continue
            if not (isinstance(reference, dict) and set(reference) == {"path", "sha256"}):
                self.add("WRONG_TYPE", f"{path}.{name}", "needs a mapping with exactly path and sha256")
                continue
            self.check_api_file_ref(reference, f"{path}.{name}", prefix, suffix=suffix)
            if name in OVY_FIXED_REFS and _canonical_json(reference) != _canonical_json(OVY_FIXED_REFS[name]):
                self.add("OPENALEX_VENUE_YEAR_BINDING", f"{path}.{name}", f"must name {OVY_FIXED_REFS[name]['path']} with its recorded sha256")
        if isinstance(batch.get("order"), dict) and (own_order is None or batch["order"].get("path") != own_order):
            self.add("OPENALEX_VENUE_YEAR_BINDING", f"{path}.order.path", f"must be {own_order or ovy_order_path('<order id>')}, the order file of the entry's order_id")
        if isinstance(batch.get("policy"), dict) and batch["policy"].get("path") != OVY_POLICY_PATH:
            self.add("OPENALEX_VENUE_YEAR_BINDING", f"{path}.policy.path", f"must be {OVY_POLICY_PATH}")
        for name, expected, code, what in (
            ("input", OVY_INPUT, "OPENALEX_VENUE_YEAR_BAD_INPUT", "the registered private DBLP export, its sha256 and the 30-stratum list digest exactly"),
            ("request", OVY_REQUEST, "OPENALEX_VENUE_YEAR_BAD_REQUEST", "the keyless GET route to api.openalex.org /sources and /works, corpus core and the 15 select fields exactly"),
            ("bounds", OVY_BOUNDS, "OPENALEX_VENUE_YEAR_BAD_BOUNDS", "the coded A2 bounds exactly, with their number types"),
        ):
            if name in batch and _canonical_json(batch.get(name)) != _canonical_json(expected):
                self.add(code, f"{path}.{name}", f"must be {what}")
        if "cache_dir" in batch and (own_cache is None or batch.get("cache_dir") != own_cache or local_cache_path_problem(own_cache)):
            self.add("BAD_PATH", f"{path}.cache_dir", f"must be {own_cache or ovy_cache_dir('<batch id>')}, the directory of the entry's id, in the ignored local cache")
        if "statements" in batch and batch.get("statements") != list(OVY_STATEMENTS):
            self.add("OPENALEX_VENUE_YEAR_BAD_PROSE", f"{path}.statements", "must be exactly the fixed distinctness statements")
        state = batch.get("batch_state")
        if state not in OVY_BATCH_STATES:
            self.add("API_BATCH_BAD_STATE", f"{path}.batch_state", f"must be one of {list(OVY_BATCH_STATES)}")
            state = None
        elif "note" in batch and batch.get("note") != (OVY_COMPLETED_NOTE if ovy_completed(batch) else OVY_NOTES[state]):
            # Work order 5A-DSE-B2-REGISTER: an EXECUTED entry's note is the one of its execution form.
            self.add("OPENALEX_VENUE_YEAR_BAD_PROSE", f"{path}.note", "must be exactly the fixed note for the batch state and execution form")
        self.check_venue_year_input_registered(batch, path)
        pin_state = self.check_venue_year_source_pin(batch.get("source_pin"), f"{path}.source_pin")
        items_state = self.check_venue_year_doc_items(batch.get("open_documentation_items"), f"{path}.open_documentation_items")
        until = self.check_venue_year_retention(batch.get("retention"), f"{path}.retention")
        if state in ("ISSUED", "EXECUTED"):
            # Work order 5A-DSE-A2-R5 (BD-4): an EXECUTED batch was ISSUED first, so it keeps its issuance block, its ruled
            # documentation items and its retention date.
            human_order = _mapping(batch.get("issuance")).get("human_order")
            if not (isinstance(batch.get("issuance"), dict) and set(batch["issuance"]) == {"human_order"}
                    and isinstance(human_order, dict) and set(human_order) == {"path", "sha256"}):
                self.add("OPENALEX_VENUE_YEAR_ISSUANCE_MISSING", f"{path}.issuance", f"an {state} batch needs exactly issuance.human_order by path and sha256")
            else:
                self.check_api_file_ref(human_order, f"{path}.issuance.human_order", "docs/agent-runs/")
            if items_state not in ("DOCUMENTED", "HUMAN_RULING"):
                self.add("OPENALEX_VENUE_YEAR_OPEN_ITEMS_UNRULED", f"{path}.open_documentation_items.items_state",
                         f"an {state} batch needs every documentation item documented or an explicit human ruling")
            if until == OVY_UNSET:
                self.add("OPENALEX_VENUE_YEAR_RETENTION_UNSET", f"{path}.retention.until", f"an {state} batch needs the human's retention date")
        elif state == "DRAFT" and "issuance" in batch:
            self.add("API_BATCH_BAD_STATE", f"{path}.issuance", "only an ISSUED or EXECUTED batch has an issuance block")
        if state == "EXECUTED":
            self.check_venue_year_execution(batch.get("execution"), f"{path}.execution", own_cache, batch)
        elif "execution" in batch:
            self.add("API_BATCH_BAD_STATE", f"{path}.execution", "only an EXECUTED batch has an execution record")
        self.check_venue_year_authority(batch, path)
        self.check_venue_year_policy(batch, path)
        self.check_venue_year_order(batch, path, state, pin_state, items_state, until, own_order, own_cache)
        self.check_venue_year_git_surface(batch, path)

    def check_venue_year_authority(self, batch: dict, path: str, order: Any = None) -> None:
        """Work order 5A-DSE-A2-R5 (human order record 358, D12 BD-1): each batch cites its own issuance authority. The
        records an entry cites as issuance.human_order and as the documentation items' resolution (and, through
        check_venue_year_order, the same two in its order file) are its authority; none of them may be a record, by path or
        by sha256, that another openalex-venue-year entry already cites as its authority. One entry may cite the same record
        for both, as an issuance record that also rules the documentation items does. The retention date has no source
        field: it is authorized by the issuance record, so a reused date is not judged here. The first entry in manifest
        order to cite a record keeps it, so a reuse is reported at whichever entry comes later (record 378 finding 3); being
        coded OPENALEX_VENUE_YEAR_*, it blocks every venue-year entry, the earlier one included (D12 BD-5)."""
        node = order if order is not None else batch
        references = [_mapping(node.get("issuance")).get("human_order"), _mapping(node.get("open_documentation_items")).get("resolution")]
        keys = set()
        for reference in references:
            if isinstance(reference, dict):
                for field_name in ("path", "sha256"):
                    if isinstance(reference.get(field_name), str):
                        keys.add((field_name, reference[field_name]))
        owners = self._ovy_authorities
        where = f"{path}.order" if order is not None else path
        for key in sorted(keys):
            owner = owners.get(key)
            if owner is not None and owner != path:
                self.add("OPENALEX_VENUE_YEAR_AUTHORITY_REUSE", where,
                         f"cites the {key[0]} {key[1]} that {owner} already cites as its issuance authority; each batch needs its own")
            else:
                owners[key] = path

    def check_venue_year_execution(self, node: Any, where: str, own_cache: Optional[str], batch: Any = None) -> None:
        """Work order 5A-DSE-A2-R5 (D12 BD-4, BD-2): the EXECUTED and CONSUMED record of a batch whose Stage R ran once and
        stopped, so the batch ended without Stage F. Structural only: the cache is never read, so the Stage R report's hash
        is recorded and not verified; the run report under docs/agent-runs/ is verified. It grants and clears nothing.
        Work order 5A-DSE-B2-REGISTER: when stage_f is a Stage F record (a mapping) instead of NOT_RUN, the record is the
        COMPLETED form, checked by check_venue_year_completed; the keys, consumed state and run report rules are shared."""
        if not isinstance(node, dict):
            self.add("API_BATCH_EXECUTION_MISSING", where, "an EXECUTED batch records its execution: consumed state, run report, "
                     "Stage R and Stage F")
            return
        present = set(map(str, node))
        for key in sorted(present - OVY_EXECUTION_KEYS):
            self.add("OPENALEX_VENUE_YEAR_UNKNOWN_KEY", f"{where}.{key}", "not a field of the execution record")
        for key in sorted(OVY_EXECUTION_KEYS - present):
            self.add("MISSING_FIELD", f"{where}.{key}", "a required field of the execution record")
        if "consumed_state" in node and node["consumed_state"] != "CONSUMED":
            self.add("API_BATCH_BAD_STATE", f"{where}.consumed_state", "an EXECUTED batch is CONSUMED")
        completed = isinstance(node.get("stage_f"), dict)
        if "stage_f" in node and not completed and node["stage_f"] != "NOT_RUN":
            self.add("OPENALEX_VENUE_YEAR_BAD_EXECUTION", f"{where}.stage_f",
                     "must be NOT_RUN: this record form is for a batch whose Stage R stopped, so it ended without Stage F "
                     "(a completed batch records a Stage F mapping instead)")
        report = node.get("run_report")
        if "run_report" in node:
            if not (isinstance(report, dict) and set(report) == {"path", "sha256"}):
                self.add("WRONG_TYPE", f"{where}.run_report", "needs exactly the tracked run report by path and sha256")
            else:
                self.check_api_file_ref(report, f"{where}.run_report", "docs/agent-runs/")
        if completed:
            self.check_venue_year_completed(node, where, own_cache, _mapping(batch))
            return
        stage_r = node.get("stage_r")
        if "stage_r" not in node:
            return
        if not isinstance(stage_r, dict):
            self.add("WRONG_TYPE", f"{where}.stage_r", f"needs a mapping with exactly {sorted(OVY_EXECUTION_STAGE_R_KEYS)}")
            return
        present = set(map(str, stage_r))
        for key in sorted(present - OVY_EXECUTION_STAGE_R_KEYS):
            self.add("OPENALEX_VENUE_YEAR_UNKNOWN_KEY", f"{where}.stage_r.{key}", "not a field of the Stage R execution record")
        for key in sorted(OVY_EXECUTION_STAGE_R_KEYS - present):
            self.add("MISSING_FIELD", f"{where}.stage_r.{key}", "a required field of the Stage R execution record")
        if "run_state" in stage_r and stage_r["run_state"] != "STOPPED":
            self.add("OPENALEX_VENUE_YEAR_BAD_EXECUTION", f"{where}.stage_r.run_state", "must be STOPPED: only a stopped Stage R ends the batch")
        if "ended_by" in stage_r and stage_r["ended_by"] not in OVY_STAGE_R_STOPS:
            self.add("OPENALEX_VENUE_YEAR_BAD_EXECUTION", f"{where}.stage_r.ended_by", f"must be a Stage R stop outcome: one of {list(OVY_STAGE_R_STOPS)}")
        attempts = stage_r.get("get_attempts")
        if "get_attempts" in stage_r and not (type(attempts) is int and 1 <= attempts <= OVY_BOUNDS["stage_r_max_get_attempts"]):
            self.add("OPENALEX_VENUE_YEAR_BAD_EXECUTION", f"{where}.stage_r.get_attempts",
                     f"must be an integer from 1 to {OVY_BOUNDS['stage_r_max_get_attempts']} (this form records a Stage R that made a request)")
        credits = stage_r.get("credits")
        if "credits" in stage_r:
            dates = [item.get("utc_date") for item in credits if isinstance(item, dict)] if isinstance(credits, list) else []
            if not (isinstance(credits, list)
                    and all(isinstance(item, dict) and set(item) == OVY_EXECUTION_CREDIT_KEYS
                            and isinstance(item["utc_date"], str) and DATE_RE.match(item["utc_date"])
                            and ovy_order_id_ok("openalex-venue-year-" + item["utc_date"])
                            and all(type(item[key]) is int and item[key] >= 0 for key in ("accounted", "header_stated"))
                            for item in credits)
                    and dates == sorted(set(dates)) and credits):
                self.add("OPENALEX_VENUE_YEAR_BAD_EXECUTION", f"{where}.stage_r.credits",
                         "must list, in ascending order of distinct real UTC dates, {utc_date, accounted, header_stated} with "
                         "non-negative integer credits for each UTC day on which a Stage R request was made")
            elif sum(item["accounted"] for item in credits) > OVY_BOUNDS["max_credits_total"]:
                self.add("OPENALEX_VENUE_YEAR_BAD_EXECUTION", f"{where}.stage_r.credits",
                         f"the accounted credits exceed max_credits_total ({OVY_BOUNDS['max_credits_total']})")
        report = stage_r.get("report")
        if "report" in stage_r:
            expected = f"{own_cache}{OVY_STAGE_R_REPORT}" if own_cache else None
            if not (isinstance(report, dict) and set(report) == {"path", "sha256"}):
                self.add("WRONG_TYPE", f"{where}.stage_r.report", "needs exactly the Stage R report by path and sha256")
            elif expected is None or report.get("path") != expected:
                self.add("BAD_PATH", f"{where}.stage_r.report.path", f"must be {expected or '<batch directory>' + OVY_STAGE_R_REPORT}, this batch's own Stage R report")
            else:
                # The report lives in the ignored cache: its hash is recorded and never verified from here.
                self.check_api_file_ref(report, f"{where}.stage_r.report", expected, verify=False)

    def check_venue_year_completed(self, node: dict, where: str, own_cache: Optional[str], batch: dict) -> None:
        """Work order 5A-DSE-B2-REGISTER (human order record 521 section 3; record 502 section 2): the EXECUTED and CONSUMED
        record of a batch whose Stage R and Stage F each ran once and completed and whose finalizer published the private
        outputs. execution.run_report is the tracked report of the last run (Stage F and the finalizer); stage_r.run_report is
        the tracked Stage R report. Each stage's credits are listed per UTC date, accounted and header-stated apart (D12
        BD-2), and the accounted credits of both stages together are at most max_credits_total. The published files are the
        batch's own, in its own directory, recorded by sha256, bytes and lines (never read from here); the records, the
        provenance sidecar and distinct_records agree. The source pin must be CONFIRMED and the human's confirmation must name
        this batch, the pinned IDs, this Stage R report and this Stage F plan. Structural only; it grants and clears nothing."""
        bad = "OPENALEX_VENUE_YEAR_BAD_EXECUTION"
        identifier = batch.get("id")
        stages: dict[str, dict] = {}
        accounted = 0
        credits_ok = True
        for stage, keys in (("stage_r", OVY_COMPLETED_STAGE_R_KEYS), ("stage_f", OVY_COMPLETED_STAGE_F_KEYS)):
            record = node.get(stage)
            if not isinstance(record, dict):
                self.add("WRONG_TYPE", f"{where}.{stage}", f"a completed batch needs a mapping with exactly {sorted(keys)}")
                credits_ok = False
                continue
            stages[stage] = record
            present = set(map(str, record))
            for key in sorted(present - keys):
                self.add("OPENALEX_VENUE_YEAR_UNKNOWN_KEY", f"{where}.{stage}.{key}", "not a field of the completed stage record")
            for key in sorted(keys - present):
                self.add("MISSING_FIELD", f"{where}.{stage}.{key}", "a required field of the completed stage record")
            if "run_state" in record and record["run_state"] != "COMPLETED":
                self.add(bad, f"{where}.{stage}.run_state", "must be COMPLETED: this record form is for a batch whose two stages completed")
            if "credits" in record:
                if ovy_credit_list_ok(record["credits"]):
                    accounted += sum(item["accounted"] for item in record["credits"])
                else:
                    credits_ok = False
                    self.add(bad, f"{where}.{stage}.credits",
                             "must list, in ascending order of distinct real UTC dates, {utc_date, accounted, header_stated} with "
                             "non-negative integer credits for each UTC day on which a request of this stage was made")
            else:
                credits_ok = False
        if credits_ok and accounted > OVY_BOUNDS["max_credits_total"]:
            self.add(bad, f"{where}.stage_f.credits",
                     f"the accounted credits of both stages exceed max_credits_total ({OVY_BOUNDS['max_credits_total']})")
        stage_r, stage_f = stages.get("stage_r", {}), stages.get("stage_f", {})
        # Stage R: the attempt count, its own report in the cache (recorded) and its tracked run report (verified).
        attempts = stage_r.get("get_attempts")
        if "get_attempts" in stage_r and not (type(attempts) is int and 1 <= attempts <= OVY_BOUNDS["stage_r_max_get_attempts"]):
            self.add(bad, f"{where}.stage_r.get_attempts", f"must be an integer from 1 to {OVY_BOUNDS['stage_r_max_get_attempts']}")
        self.check_venue_year_cache_ref(stage_r, "report", f"{where}.stage_r", own_cache, OVY_STAGE_R_REPORT, {"path", "sha256"})
        if "run_report" in stage_r:
            report = stage_r["run_report"]
            if not (isinstance(report, dict) and set(report) == {"path", "sha256"}):
                self.add("WRONG_TYPE", f"{where}.stage_r.run_report", "needs exactly the tracked Stage R run report by path and sha256")
            else:
                self.check_api_file_ref(report, f"{where}.stage_r.run_report", "docs/agent-runs/")
        # Stage F: the GET counts within the bounds, the confirmed plan's sha256 and the stage summary in the cache.
        for key, low, high in (("list_get_attempts", 1, OVY_BOUNDS["stage_f_max_list_get_attempts"]),
                               ("single_get_attempts", 0, OVY_BOUNDS["stage_f_max_single_get_attempts"])):
            value = stage_f.get(key)
            if key in stage_f and not (type(value) is int and low <= value <= high):
                self.add(bad, f"{where}.stage_f.{key}", f"must be an integer from {low} to {high}")
        if "plan_sha256" in stage_f and not (isinstance(stage_f["plan_sha256"], str) and SHA256_RE.match(stage_f["plan_sha256"])):
            self.add("MALFORMED_INTEGRITY", f"{where}.stage_f.plan_sha256", "needs 64 lowercase hex characters")
        self.check_venue_year_cache_ref(stage_f, "summary", f"{where}.stage_f", own_cache, OVY_STAGE_F_SUMMARY, {"path", "sha256"})
        # The publication: PUBLISHED by the finalizer under the coded versions, its three files in the batch's own directory.
        publication = stage_f.get("publication")
        if "publication" in stage_f:
            if not isinstance(publication, dict):
                self.add("WRONG_TYPE", f"{where}.stage_f.publication", f"needs a mapping with exactly {sorted(OVY_PUBLICATION_KEYS)}")
            else:
                ppath = f"{where}.stage_f.publication"
                present = set(map(str, publication))
                for key in sorted(present - OVY_PUBLICATION_KEYS):
                    self.add("OPENALEX_VENUE_YEAR_UNKNOWN_KEY", f"{ppath}.{key}", "not a field of the publication record")
                for key in sorted(OVY_PUBLICATION_KEYS - present):
                    self.add("MISSING_FIELD", f"{ppath}.{key}", "a required field of the publication record")
                for key, wanted in (("state", "PUBLISHED"), ("policy_version", OVY_POLICY_VERSION),
                                    ("normalizer_version", OVY_NORMALIZER_VERSION)):
                    if key in publication and publication[key] != wanted:
                        self.add(bad, f"{ppath}.{key}", f"must be {wanted}")
                self.check_venue_year_cache_ref(publication, "batch_record", ppath, own_cache, OVY_BATCH_RECORD, {"path", "sha256"})
                lines = []
                for key, suffix in (("minimized", ".minimized.jsonl"), ("provenance", ".provenance.jsonl")):
                    name = f"{identifier}{suffix}" if isinstance(identifier, str) else f"<batch id>{suffix}"
                    if self.check_venue_year_cache_ref(publication, key, ppath, own_cache, name, OVY_PUBLISHED_FILE_KEYS):
                        item = publication[key]
                        for count in ("bytes", "lines"):
                            if not (type(item.get(count)) is int and item[count] > 0):
                                self.add("WRONG_TYPE", f"{ppath}.{key}.{count}", "must be a positive integer")
                        lines.append(item.get("lines"))
                distinct = publication.get("distinct_records")
                if "distinct_records" in publication and not (type(distinct) is int and 1 <= distinct <= OVY_BOUNDS["max_records"]):
                    self.add(bad, f"{ppath}.distinct_records", f"must be an integer from 1 to {OVY_BOUNDS['max_records']}")
                elif len(lines) == 2 and any(value != distinct for value in lines):
                    self.add(bad, ppath, "the minimized records, the provenance sidecar and distinct_records must agree: one line per record")
                membership = publication.get("membership_sha256")
                if "membership_sha256" in publication and not (isinstance(membership, str) and SHA256_RE.match(membership)):
                    self.add("MALFORMED_INTEGRITY", f"{ppath}.membership_sha256", "needs 64 lowercase hex characters")
        # The pin: Stage F runs only on the human's written confirmation, which binds this batch, its Stage R report and plan.
        pin = _mapping(batch.get("source_pin"))
        if pin.get("state") != "CONFIRMED":
            self.add(bad, f"{where}.stage_f", "a completed Stage F needs the source pin CONFIRMED by the human in writing")
            return
        confirmation = _mapping(pin.get("confirmation"))
        cpath = confirmation.get("path")
        if not (isinstance(cpath, str) and repo_file_sha256(cpath) == confirmation.get("sha256")):
            return  # check_venue_year_source_pin reports a missing or changed confirmation record
        document = _mapping(_repo_yaml(cpath))
        for field_name, wanted in (("batch_id", identifier), ("pinned_source_ids", pin.get("pinned_source_ids")),
                                   ("stage_r_report_sha256", _mapping(stage_r.get("report")).get("sha256")),
                                   ("stage_f_plan_sha256", stage_f.get("plan_sha256"))):
            if _canonical_json(document.get(field_name)) != _canonical_json(wanted):
                self.add(bad, f"{where}.stage_f", f"the human's pin confirmation's {field_name} does not equal this batch's recorded value")

    def check_venue_year_cache_ref(self, node: dict, key: str, where: str, own_cache: Optional[str], name: str, keys: set) -> bool:
        """A file of the batch's own directory, <cache_dir><name>, by exactly keys (path and sha256, and for a published file
        bytes and lines). The cache is never read: the sha256 is checked for form only. True when the reference is well formed."""
        if key not in node:
            return False
        reference = node[key]
        expected = f"{own_cache}{name}" if own_cache else None
        if not (isinstance(reference, dict) and set(map(str, reference)) == keys):
            self.add("WRONG_TYPE", f"{where}.{key}", f"needs exactly {sorted(keys)}")
            return False
        if expected is None or reference.get("path") != expected:
            self.add("BAD_PATH", f"{where}.{key}.path", f"must be {expected or '<batch directory>' + name}, this batch's own file")
            return False
        before = len(self.issues)
        self.check_api_file_ref(reference, f"{where}.{key}", expected, verify=False)
        return len(self.issues) == before

    def check_venue_year_input_registered(self, batch: dict, path: str) -> None:
        wanted = _mapping(batch.get("input"))
        registered = self.doc.get(PRIVATE_DERIVED_KEY)
        found = [item for item in (registered if isinstance(registered, list) else []) if isinstance(item, dict) and item.get("id") == wanted.get("private_artifact_id")]
        if len(found) != 1 or found[0].get("sha256") != wanted.get("sha256") or found[0].get("evidence_class") != "REAL_RESERIALIZED":
            self.add("OPENALEX_VENUE_YEAR_BAD_INPUT", f"{path}.input", f"must name exactly one {PRIVATE_DERIVED_KEY} entry with the same sha256 and evidence class REAL_RESERIALIZED")

    def check_venue_year_source_pin(self, node: Any, path: str) -> Optional[str]:
        if node is None:
            return None
        state = _mapping(node).get("state")
        candidates = _mapping(node).get("candidates")
        keys = {"state", "candidates"} | ({"pinned_source_ids", "confirmation"} if state == "CONFIRMED" else set())
        problems = []
        if not isinstance(node, dict) or set(map(str, node)) != keys:
            problems.append(f"must hold exactly {sorted(keys)}")
        if state not in OVY_SOURCE_PIN_STATES:
            problems.append(f"state must be one of {list(OVY_SOURCE_PIN_STATES)}")
        if not (isinstance(candidates, list) and candidates and all(isinstance(c, str) and OVY_SOURCE_ID_RE.match(c) for c in candidates)):
            problems.append("candidates must be a non-empty list of OpenAlex source IDs (S followed by digits)")
        if state == "CONFIRMED" and isinstance(node, dict):
            pinned = node.get("pinned_source_ids")
            if not (isinstance(pinned, list) and pinned and all(isinstance(c, str) and OVY_SOURCE_ID_RE.match(c) for c in pinned)
                    and len(set(pinned)) == len(pinned)):
                problems.append("pinned_source_ids must be distinct OpenAlex source IDs")
            confirmation = node.get("confirmation")
            if not (isinstance(confirmation, dict) and set(confirmation) == {"path", "sha256"}):
                problems.append("confirmation needs the human's confirmation record by path and sha256")
            else:
                self.check_api_file_ref(confirmation, f"{path}.confirmation", "docs/agent-runs/")
        for problem in problems:
            self.add("OPENALEX_VENUE_YEAR_BAD_SOURCE_PIN", path, problem)
        return None if problems else state

    def check_venue_year_doc_items(self, node: Any, path: str) -> Optional[str]:
        if node is None:
            return None
        if not isinstance(node, dict):
            self.add("WRONG_TYPE", path, "needs a mapping with record, items, item_states and items_state")
            return None
        allowed = {"record", "items", "item_states", "items_state", "resolution"}
        for key in sorted(set(map(str, node)) - allowed):
            self.add("OPENALEX_VENUE_YEAR_UNKNOWN_KEY", f"{path}.{key}", "not a field of the documentation items")
        problems = []
        record = node.get("record")
        if not (isinstance(record, dict) and set(record) == {"path", "sha256"}):
            problems.append(("record", "needs the documentation-read record by path and sha256"))
        else:
            self.check_api_file_ref(record, f"{path}.record", OVY_DOC_RECORD_PREFIX, suffix=".md")
        if node.get("items") != OVY_DOC_ITEMS:
            problems.append(("items", f"must list exactly {OVY_DOC_ITEMS}"))
        states = node.get("item_states")
        if not (isinstance(states, dict) and list(states) == OVY_DOC_ITEMS and all(value in OVY_ITEM_STATES for value in states.values())):
            problems.append(("item_states", f"must map each of {OVY_DOC_ITEMS}, in order, to one of {list(OVY_ITEM_STATES)}"))
            states = None
        state = node.get("items_state")
        if state not in OVY_ITEMS_STATES:
            problems.append(("items_state", f"must be one of {list(OVY_ITEMS_STATES)}"))
            state = None
        elif state == "DOCUMENTED" and states is not None and any(value != "DOCUMENTED" for value in states.values()):
            problems.append(("items_state", "DOCUMENTED needs every item DOCUMENTED"))
        elif state == "OPEN" and states is not None and all(value == "DOCUMENTED" for value in states.values()):
            problems.append(("items_state", "every item is DOCUMENTED, so the state is DOCUMENTED, not OPEN"))
        resolution = node.get("resolution")
        if state == "HUMAN_RULING":
            if not (isinstance(resolution, dict) and set(resolution) == {"path", "sha256"}):
                problems.append(("resolution", "HUMAN_RULING needs the human's ruling record by path and sha256"))
            else:
                self.check_api_file_ref(resolution, f"{path}.resolution", "docs/agent-runs/")
        elif "resolution" in node:
            problems.append(("resolution", "only a HUMAN_RULING items state has a resolution"))
        for key, message in problems:
            self.add("OPENALEX_VENUE_YEAR_BAD_DOC_ITEMS", f"{path}.{key}", message)
        return None if problems else state

    def check_venue_year_retention(self, node: Any, path: str) -> Optional[str]:
        if node is None:
            return None
        until = _mapping(node).get("until")
        if not (isinstance(node, dict) and set(node) == {"until", "deletion"} and node.get("deletion") == OVY_RETENTION_DELETION
                and (until == OVY_UNSET or (isinstance(until, str) and DATE_RE.match(until)))):
            self.add("OPENALEX_VENUE_YEAR_BAD_RETENTION", path, f"must hold exactly until ({OVY_UNSET} or the human's YYYY-MM-DD date) and deletion ({OVY_RETENTION_DELETION!r})")
            return None
        return until

    def check_venue_year_policy(self, batch: dict, path: str) -> None:
        reference = batch.get("policy")
        if not (isinstance(reference, dict) and reference.get("path") == OVY_POLICY_PATH):
            return
        try:
            policy = json.loads((REPO_ROOT / OVY_POLICY_PATH).read_bytes())
        except (OSError, ValueError):
            self.add("OPENALEX_VENUE_YEAR_BINDING", f"{path}.policy", "the policy file cannot be read as JSON")
            return
        side, selection, bounds = _mapping(_mapping(policy).get("dblp_side")), _mapping(_mapping(policy).get("selection")), _mapping(_mapping(policy).get("bounds"))
        requests = _mapping(_mapping(policy).get("requests"))
        stage_r, sample_template = requests.get("stage_r"), requests.get("stage_f_sample")
        strata = side.get("strata")
        digest = hashlib.sha256("".join(f"conf/dac|{year}\n" for year in strata).encode("ascii")).hexdigest() if isinstance(strata, list) and all(type(y) is int for y in strata) else None
        for field_name, actual, wanted in (
            ("policy_version", _mapping(policy).get("policy_version"), OVY_POLICY_VERSION),
            ("dblp_side.private_artifact_id", side.get("private_artifact_id"), OVY_INPUT["private_artifact_id"]),
            ("dblp_side.sha256", side.get("sha256"), OVY_INPUT["sha256"]),
            ("dblp_side.strata", strata, OVY_STRATA),
            ("dblp_side.stratum_count", side.get("stratum_count"), OVY_INPUT["stratum_count"]),
            ("dblp_side.stratum_list_sha256", side.get("stratum_list_sha256"), OVY_STRATUM_LIST_SHA256),
            ("stratum list digest recomputed from dblp_side.strata", digest, OVY_STRATUM_LIST_SHA256),
            ("selection.select", selection.get("select"), OVY_SELECT),
            ("selection.corpus", selection.get("corpus"), OVY_REQUEST["corpus"]),
            ("bounds (the coded keys)", {key: bounds.get(key) for key in OVY_BOUNDS}, OVY_BOUNDS),
            ("selection.seed", selection.get("seed"), OVY_SEED),
            ("requests.stage_r credits", [_mapping(item).get("credits") for item in stage_r] if isinstance(stage_r, list) else None, OVY_STAGE_R_CREDITS),
            ("requests.stage_f_credits", requests.get("stage_f_credits"), OVY_STAGE_F_CREDITS),
            ("credit_accounting.usd_per_credit", _mapping(_mapping(policy).get("credit_accounting")).get("usd_per_credit"), OVY_USD_PER_CREDIT),
            ("requests.stage_f_sample takes the seed from selection.seed",
             isinstance(sample_template, str) and "&seed={seed}&" in sample_template and str(OVY_SEED) not in sample_template, True),
        ):
            if _canonical_json(actual) != _canonical_json(wanted):
                self.add("OPENALEX_VENUE_YEAR_BINDING", f"{path}.policy", f"the policy's {field_name} does not equal the coded value")

    def check_venue_year_order(self, batch: dict, path: str, state: Optional[str], pin_state: Optional[str], items_state: Optional[str],
                               until: Optional[str], own_order: Optional[str], own_cache: Optional[str]) -> None:
        """The entry's own order file (work order 5A-DSE-A2-R1): its ids and destination are the entry's own, never another
        batch's. Without a well-formed own order path and directory the id rules above have already failed."""
        reference = batch.get("order")
        if own_order is None or own_cache is None or not (isinstance(reference, dict) and reference.get("path") == own_order):
            return
        order = _repo_yaml(own_order)
        where = f"{path}.order"
        if not isinstance(order, dict):
            self.add("OPENALEX_VENUE_YEAR_BINDING", where, "the order record cannot be read as a mapping")
            return
        route, pin, retention = _mapping(order.get("route")), _mapping(order.get("source_pin")), _mapping(order.get("retention"))
        documentation = _mapping(order.get("open_documentation_items"))
        items = documentation.get("items")
        entry_items = _mapping(batch.get("open_documentation_items"))
        expected: list[tuple[str, Any, Any]] = [
            ("order_schema_version", order.get("order_schema_version"), OVY_ORDER_SCHEMA),
            ("order_id", order.get("order_id"), batch.get("order_id")),
            ("batch_id", order.get("batch_id"), batch.get("id")),
            ("batch_kind", order.get("batch_kind"), OVY_BATCH_KIND),
            ("mode", order.get("mode"), "live_api"),
            ("sources", order.get("sources"), ["openalex"]),
            ("hosts", order.get("hosts"), [OVY_REQUEST["host"]]),
            ("paths", order.get("paths"), OVY_REQUEST["paths"]),
            ("issued_by", order.get("issued_by"), "human"),
            ("destination", order.get("destination"), own_cache),
            ("policy", order.get("policy"), batch.get("policy")),
            ("authorization_evidence", order.get("authorization_evidence"), OVY_FIXED_REFS["authorization_evidence"]),
            ("preparation_order", order.get("preparation_order"), OVY_FIXED_REFS["work_order"]),
            ("proposal_record", order.get("proposal_record"), OVY_FIXED_REFS["proposal_record"]),
            ("route.method", route.get("method"), OVY_REQUEST["method"]),
            ("route.follow_redirects", route.get("follow_redirects"), False),
            ("route.corpus", route.get("corpus"), OVY_REQUEST["corpus"]),
            ("route.select", route.get("select"), OVY_SELECT),
            ("authorized", order.get("authorized"), dict(OVY_BOUNDS, stratum_list_sha256=OVY_STRATUM_LIST_SHA256)),
            ("source_pin.candidates", pin.get("candidates"), _mapping(batch.get("source_pin")).get("candidates")),
            ("open_documentation_items.record", documentation.get("record"), entry_items.get("record")),
            ("open_documentation_items.items", [_mapping(item).get("id") for item in items] if isinstance(items, list) else None, OVY_DOC_ITEMS),
            ("open_documentation_items item states", {_mapping(i).get("id"): _mapping(i).get("state") for i in items} if isinstance(items, list) else None,
             entry_items.get("item_states")),
            ("retention.deletion", retention.get("deletion"), OVY_RETENTION_DELETION),
        ]
        if state is not None:
            # Work order 5A-DSE-A2-R5 (BD-4): the order of an EXECUTED batch stays ISSUED; its consumed state is the entry's.
            expected.append(("order_status", order.get("order_status"), "ISSUED" if state == "EXECUTED" else state))
        if pin_state is not None:
            expected.append(("source_pin.state", pin.get("state"), pin_state))
        if items_state is not None:
            expected.append(("open_documentation_items.status", documentation.get("status"), items_state))
        if until is not None:
            expected.append(("retention.until", retention.get("until"), until))
        for field_name, actual, wanted in expected:
            if _canonical_json(actual) != _canonical_json(wanted):
                self.add("OPENALEX_VENUE_YEAR_BINDING", where, f"the order's {field_name} does not equal the coded or recorded value")
        executor = order.get("executor")
        self.check_venue_year_authority(batch, path, order)
        if state in ("ISSUED", "EXECUTED"):
            if _canonical_json(_mapping(order.get("issuance")).get("human_order")) != _canonical_json(_mapping(batch.get("issuance")).get("human_order")):
                self.add("OPENALEX_VENUE_YEAR_BINDING", where, "the order's issuance.human_order does not equal the entry's")
            if not (isinstance(executor, str) and executor in OVY_EXECUTORS):
                self.add("OPENALEX_VENUE_YEAR_BINDING", where, f"an ISSUED order's executor must be one of {list(OVY_EXECUTORS)}")
        elif state == "DRAFT":
            if "issuance" in order:
                self.add("OPENALEX_VENUE_YEAR_BINDING", where, "a DRAFT order has no issuance block")
            if not (isinstance(executor, str) and (executor in OVY_EXECUTORS or executor == OVY_EXECUTOR_NOT_CHOSEN)):
                self.add("OPENALEX_VENUE_YEAR_BINDING", where, f"a DRAFT order's executor must be one of {list(OVY_EXECUTORS)} or the fixed not-chosen text")

    def check_venue_year_git_surface(self, node: Any, path: str) -> None:
        """No iD, no name field, and no 64-hex value outside a sha256 key: the entry holds IDs, hashes, counts and digests only."""
        if isinstance(node, dict):
            for key, child in node.items():
                if NAME_KEY_RE.search(str(key)):
                    self.add("OPENALEX_VENUE_YEAR_NAME_FIELD", f"{path}.{key}", "no name field may enter this entry")
                self.check_venue_year_git_surface(child, f"{path}.{key}")
        elif isinstance(node, list):
            for index, child in enumerate(node):
                self.check_venue_year_git_surface(child, f"{path}[{index}]")
        elif isinstance(node, str):
            if ORCID_SHAPE_RE.search(node):
                self.add("OPENALEX_VENUE_YEAR_RAW_ID", path, "no ORCID iD enters this entry")
            if OW_HEX_RE.search(node) and not (path.endswith("sha256") and SHA256_RE.fullmatch(node)):
                self.add("OPENALEX_VENUE_YEAR_HASH_NOT_ALLOWED", path, "a hash may sit only in a sha256 field")

    def check_private_derived_artifacts(self) -> None:
        if PRIVATE_DERIVED_KEY not in self.doc:
            return
        items = self.doc[PRIVATE_DERIVED_KEY]
        if not isinstance(items, list) or not items:
            self.add("WRONG_TYPE", PRIVATE_DERIVED_KEY, "must be a non-empty list of private derived artifact records")
            return
        samples = self.doc.get("real_samples")
        sample_paths = {_get(item, "provenance.path") for item in (samples if isinstance(samples, list) else []) if isinstance(item, dict)}
        seen: set[Any] = set()
        for index, item in enumerate(items):
            path = f"{PRIVATE_DERIVED_KEY}[{index}]"
            if not isinstance(item, dict):
                self.add("WRONG_TYPE", path, "a private derived artifact record must be a mapping")
                continue
            present = set(map(str, item))
            for key in sorted(present - PRIVATE_DERIVED_KEYS):
                self.add("PRIVATE_DERIVED_UNKNOWN_KEY", f"{path}.{key}", "not a field of a private derived artifact")
            for key in sorted(PRIVATE_DERIVED_KEYS - present):
                self.add("MISSING_FIELD", f"{path}.{key}", "a required field of a private derived artifact")
            identifier = item.get("id")
            if not (isinstance(identifier, str) and PRIVATE_DERIVED_ID_RE.match(identifier)):
                self.add("PRIVATE_DERIVED_BAD_ID", f"{path}.id", "a lowercase id of letters, digits, dots and hyphens")
            if identifier in seen:
                self.add("PRIVATE_DERIVED_DUPLICATE_ID", f"{path}.id", "ids must be unique")
            seen.add(identifier)
            if "artifact_kind" in item and item["artifact_kind"] not in PRIVATE_DERIVED_KINDS:
                self.add("PRIVATE_DERIVED_BAD_KIND", f"{path}.artifact_kind", f"must be one of {list(PRIVATE_DERIVED_KINDS)}")
            if "evidence_class" in item and item["evidence_class"] not in PRIVATE_DERIVED_EVIDENCE_CLASSES:
                self.add("PRIVATE_DERIVED_BAD_KIND", f"{path}.evidence_class", f"must be one of {list(PRIVATE_DERIVED_EVIDENCE_CLASSES)}")
            if "source" in item and item["source"] not in REQUIRED_SOURCES:
                self.add("PRIVATE_DERIVED_BAD_KIND", f"{path}.source", "must be one of the four candidate sources")
            for flag in PRIVATE_DERIVED_FALSE_FLAGS:
                if flag in item and item[flag] is not False:
                    self.add("PRIVATE_DERIVED_TRACKED", f"{path}.{flag}", "a private derived artifact is never tracked, never a registered sample, not representative and not a linkage yield")
            for name in ("bytes", "records"):
                if name in item and not (type(item[name]) is int and item[name] > 0):
                    self.add("WRONG_TYPE", f"{path}.{name}", "must be a positive integer")
            self.check_private_cache_ref({"path": item.get("path"), "sha256": item.get("sha256")}, path, sample_paths)
            for name in ("meta", "derived_from"):
                node = item.get(name)
                keys = {"path", "sha256"} | ({"policy"} if name == "derived_from" else set())
                if name not in item:
                    continue
                if not (isinstance(node, dict) and set(node) == keys):
                    self.add("WRONG_TYPE", f"{path}.{name}", f"needs exactly {sorted(keys)}")
                    continue
                self.check_private_cache_ref(node, f"{path}.{name}", sample_paths)
                if name == "derived_from":
                    policy = node.get("policy")
                    if not (isinstance(policy, dict) and set(policy) == {"path", "sha256"}):
                        self.add("WRONG_TYPE", f"{path}.derived_from.policy", "needs exactly path and sha256")
                    else:
                        self.check_api_file_ref(policy, f"{path}.derived_from.policy", "datasets/sampling-policy/", suffix=".json")
            producer = item.get("producer")
            if "producer" in item:
                if not (isinstance(producer, dict) and set(producer) == {"path", "sha256"}):
                    self.add("WRONG_TYPE", f"{path}.producer", "needs exactly the tracked producer script by path and sha256")
                else:
                    self.check_api_file_ref(producer, f"{path}.producer", RETRIEVAL_SCRIPT_PREFIX, suffix=".py")
            authority = item.get("authority")
            if "authority" in item:
                if not (isinstance(authority, dict) and set(authority) == {"human_order", "work_order"}
                        and all(isinstance(ref, dict) and set(ref) == {"path", "sha256"} for ref in authority.values())):
                    self.add("WRONG_TYPE", f"{path}.authority", "needs exactly human_order and work_order, each by path and sha256")
                else:
                    for name, ref in authority.items():
                        self.check_api_file_ref(ref, f"{path}.authority.{name}", "docs/agent-runs/")
            statements = item.get("statements")
            if "statements" in item and not (isinstance(statements, list) and statements and all(_nonblank(s) for s in statements)):
                self.add("WRONG_TYPE", f"{path}.statements", "must be a non-empty list of statements")

    def check_private_cache_ref(self, reference: dict, path: str, sample_paths: set) -> None:
        """A path in the ignored derived cache and a well-formed sha256. The cache is never read from here."""
        file_path, digest = reference.get("path"), reference.get("sha256")
        if not (isinstance(file_path, str) and is_canonical_repo_path(file_path) and file_path.startswith(PRIVATE_DERIVED_ROOT)
                and not local_cache_path_problem(file_path.rsplit("/", 1)[0] + "/")):
            self.add("PRIVATE_DERIVED_NOT_IN_CACHE", f"{path}.path", f"must be a canonical file path under {PRIVATE_DERIVED_ROOT} (git-ignored)")
        elif file_path in sample_paths or file_path.startswith(SAMPLES_PREFIX):
            self.add("PRIVATE_DERIVED_TRACKED", f"{path}.path", "a private derived artifact is never a registered or tracked sample")
        if not (isinstance(digest, str) and SHA256_RE.match(digest)):
            self.add("MALFORMED_INTEGRITY", f"{path}.sha256", "needs 64 lowercase hex characters")

    def check_api_file_ref(self, reference: dict, path: str, prefix: str, suffix: str = "", verify: bool = True) -> None:
        file_path, digest = reference.get("path"), reference.get("sha256")
        if not (isinstance(file_path, str) and is_canonical_repo_path(file_path) and file_path.startswith(prefix) and file_path.endswith(suffix)):
            self.add("BAD_PATH", f"{path}.path", f"must be a canonical repository path under {prefix}")
            return
        if not (isinstance(digest, str) and SHA256_RE.match(digest)):
            self.add("MALFORMED_INTEGRITY", f"{path}.sha256", "needs 64 lowercase hex characters")
            return
        if verify:
            actual = repo_file_sha256(file_path)
            if actual is None:
                self.add("MISSING_FILE", f"{path}.path", f"{file_path} is absent")
            elif actual != digest:
                note = attested_redaction_note(file_path, digest, actual)
                if note is None:
                    self.add("API_BATCH_HASH_MISMATCH", f"{path}.sha256", f"does not equal the sha256 of {file_path}")
                else:
                    self.notes.append(f"{path}.sha256: {note}")

    def check_api_input(self, node: Any, path: str) -> None:
        if not isinstance(node, dict):
            self.add("MISSING_FIELD" if node is None else "WRONG_TYPE", path, "needs a mapping naming the registered sample the DOI allowlist comes from")
            return
        sample_id = node.get("sample_id")
        registered = {item.get("sample_id") for item in self.doc.get("real_samples") or [] if isinstance(item, dict)}
        if sample_id not in registered:
            self.add("API_BATCH_UNREGISTERED_INPUT", f"{path}.sample_id", "the allowlist source must be a registered real sample")
        if not (type(node.get("max_dois")) is int and 0 < node["max_dois"] <= 10):
            self.add("API_BATCH_BOUND_OVER_CEILING", f"{path}.max_dois", "must be an integer from 1 to 10")

    def check_api_providers(self, providers: Any, path: str) -> int:
        """Return the total planned requests. Only the two fixed hosts are allowed, and ORCID is not one of them."""
        if not isinstance(providers, dict) or not providers:
            self.add("MISSING_FIELD" if providers is None else "WRONG_TYPE", path, "needs a mapping of provider records")
            return 0
        total = 0
        for name, item in providers.items():
            where = f"{path}.{name}"
            if str(name).lower() == "orcid":
                self.add("API_BATCH_ORCID_REQUESTED", where, "ORCID is BLOCKED and cannot be in the request list")
                continue
            if name not in API_PROVIDER_HOSTS:
                self.add("API_BATCH_BAD_PROVIDER", where, f"must be one of {sorted(API_PROVIDER_HOSTS)}")
                continue
            if not isinstance(item, dict):
                self.add("WRONG_TYPE", where, "a provider record must be a mapping")
                continue
            host = API_PROVIDER_HOSTS[name]
            if item.get("host") != host:
                self.add("API_BATCH_BAD_HOST", f"{where}.host", f"must be {host}")
            template = item.get("endpoint_template")
            if not (isinstance(template, str) and template.startswith(f"https://{host}/")):
                self.add("API_BATCH_BAD_HOST", f"{where}.endpoint_template", f"must be an https URL on {host}")
            select = item.get("select")
            if not (isinstance(select, list) and select and all(isinstance(field, str) and field for field in select)):
                self.add("MISSING_FIELD", f"{where}.select", "needs a non-empty field whitelist")
            else:
                for field in select:
                    if field.lower() in API_FORBIDDEN_FIELDS:
                        self.add("API_BATCH_FORBIDDEN_FIELD", f"{where}.select", f"{field} must never be requested")
            count = item.get("planned_requests")
            if type(count) is not int or count < 0:
                self.add("MISSING_FIELD" if count is None else "WRONG_TYPE", f"{where}.planned_requests", "needs a non-negative integer")
            else:
                total += count
        return total

    def check_api_bounds(self, bounds: Any, path: str, planned: int) -> None:
        if not isinstance(bounds, dict):
            self.add("MISSING_FIELD" if bounds is None else "WRONG_TYPE", path, "needs the numeric bounds")
            return
        for name, ceiling in API_CEILINGS.items():
            value = bounds.get(name)
            if type(value) is not int or value <= 0:
                self.add("API_BATCH_BOUND_MISSING", f"{path}.{name}", "needs a positive integer")
            elif value > ceiling:
                self.add("API_BATCH_BOUND_OVER_CEILING", f"{path}.{name}", f"{value} exceeds the work-order ceiling {ceiling}")
        attempts = bounds.get("planned_get_attempts")
        if type(attempts) is not int or attempts <= 0:
            self.add("API_BATCH_BOUND_MISSING", f"{path}.planned_get_attempts", "needs a positive integer")
        else:
            if attempts > API_CEILINGS["max_get_attempts"]:
                self.add("API_BATCH_BOUND_OVER_CEILING", f"{path}.planned_get_attempts", "exceeds the attempt ceiling")
            if attempts != planned:
                self.add("API_BATCH_BOUND_MISMATCH", f"{path}.planned_get_attempts", f"must equal the providers' planned requests ({planned})")
        interval = bounds.get("min_seconds_between_request_starts")
        if type(interval) not in (int, float) or interval < API_MIN_INTERVAL_SECONDS:
            self.add("API_BATCH_BOUND_MISSING", f"{path}.min_seconds_between_request_starts", f"needs a number of at least {API_MIN_INTERVAL_SECONDS}")
        for name in ("connect_timeout_seconds", "read_timeout_seconds"):
            value = bounds.get(name)
            if type(value) not in (int, float) or not (0 < value <= API_MAX_TIMEOUT_SECONDS):
                self.add("API_BATCH_BOUND_MISSING", f"{path}.{name}", f"needs a finite timeout above 0 and at most {API_MAX_TIMEOUT_SECONDS}")
        for name, required in (("sequential", True), ("follow_redirects", False), ("pagination", False)):
            if bounds.get(name) is not required:
                self.add("API_BATCH_BOUND_MISSING", f"{path}.{name}", f"must be {str(required).lower()}")
        if bounds.get("retries") != 0 or type(bounds.get("retries")) is not int:
            self.add("API_BATCH_BOUND_MISSING", f"{path}.retries", "must be the integer 0")
        if not _nonblank(bounds.get("unit")):
            self.add("MISSING_FIELD", f"{path}.unit", "must state that the unit is application-level body bytes")

    def check_api_orcid(self, orcid: Any, path: str) -> None:
        if not isinstance(orcid, dict):
            self.add("MISSING_FIELD" if orcid is None else "WRONG_TYPE", path, "needs the ORCID state record")
            return
        if orcid.get("state") != "BLOCKED":
            self.add("API_BATCH_ORCID_NOT_BLOCKED", f"{path}.state", "ORCID stays BLOCKED until access and terms are confirmed from an official ORCID page")
        if not _nonblank(orcid.get("reason")):
            self.add("MISSING_REASON", f"{path}.reason", "a blocked ORCID state needs its reason")
        if "requests" in orcid or orcid.get("planned_requests") not in (None, 0):
            self.add("API_BATCH_ORCID_REQUESTED", path, "a BLOCKED ORCID state has no requests")

    # Phase 4G (H-CR-9): the crossref-doi-cohort batch kind in api_capture_batches. Every rule is structural: none grants
    # authorization, none changes readiness, and the api-pilot rules above are not used or changed for this kind.

    def crossref_registered_input(self, sample_id: str) -> Optional[dict]:
        items = self.doc.get("real_samples")
        for item in items if isinstance(items, list) else ():
            if isinstance(item, dict) and item.get("sample_id") == sample_id:
                return item
        return None

    def crossref_cohort_from_samples(self) -> Optional[list[str]]:
        """The cohort derived from the two registered input files, or None if an input is absent or not its registered bytes."""
        contents: list[bytes] = []
        for sample_id, digest_key, _encoding in CR_INPUTS:
            item = self.crossref_registered_input(sample_id)
            if item is None or not isinstance(item.get("path"), str):
                return None
            content = self.samples.get(item["path"])
            if content is None or hashlib.sha256(content).hexdigest() != _mapping(item.get("provenance")).get(digest_key):
                return None
            contents.append(content)
        try:
            return crossref_cohort_dois(contents[0], contents[1])
        except (UnicodeDecodeError, ValueError):
            return []

    def check_crossref_batch(self, batch: dict, path: str) -> None:
        for key in sorted(set(map(str, batch)) - CR_BATCH_KEYS):
            if not RELEASE_KEY.search(key):
                self.add("API_BATCH_UNKNOWN_KEY", f"{path}.{key}", "not a field of a crossref-doi-cohort batch, so nothing validates it")
        self.reject_release_attribution(batch, path, "API_BATCH_RELEASE_ATTRIBUTION")
        identifier = batch.get("id")
        if not (isinstance(identifier, str) and CR_BATCH_ID_RE.match(identifier)):
            self.add("API_BATCH_BAD_ID", f"{path}.id", "must look like crossref-doi-cohort-YYYY-MM-DD-bN")
            identifier = None
        if batch.get("mode") != "LIVE_API":
            self.add("API_BATCH_BAD_MODE", f"{path}.mode", "an API capture batch is LIVE_API, never BULK_EXTRACT")
        if batch.get("source") != "crossref":
            self.add("API_BATCH_BAD_PROVIDER", f"{path}.source", "a crossref-doi-cohort batch requests Crossref only")
        for flag in API_BATCH_FALSE_FLAGS:
            if flag not in batch:
                self.add("MISSING_FIELD", f"{path}.{flag}", "the distinctness label is required")
            elif batch[flag] is not False:
                code = "API_BATCH_DBLP_DERIVED" if flag in ("dblp_derived", "counts_as_dblp_acquisition_traffic") else "API_BATCH_BAD_LABEL"
                self.add(code, f"{path}.{flag}", "must be false: this batch is separate from the DBLP order, bulk releases, and stage limits")
        for name, prefix, suffix in (
            ("order", "datasets/acquisition-orders/", ".yaml"),
            ("policy", "datasets/sampling-policy/", ".json"),
            ("work_order", "docs/agent-runs/", ""),
            ("authority", "docs/agent-runs/", ""),
        ):
            reference = batch.get(name)
            if not isinstance(reference, dict):
                self.add("MISSING_FIELD" if name not in batch else "WRONG_TYPE", f"{path}.{name}", "needs a mapping with path and sha256")
                continue
            self.check_api_file_ref(reference, f"{path}.{name}", prefix, suffix=suffix)
            if name == "order" and reference.get("path") in CR_EARLIER_ORDERS:
                self.add("CROSSREF_BATCH_BAD_ORDER", f"{path}.order.path", "a consumed earlier order cannot authorize this batch")
        size = self.check_crossref_inputs_and_cohort(batch, path)
        self.check_crossref_request(batch.get("request"), f"{path}.request")
        self.check_crossref_bounds(batch.get("bounds"), f"{path}.bounds", size)
        self.check_crossref_tracked_output(batch.get("tracked_output"), f"{path}.tracked_output")
        wanted_cache = f"{CR_CACHE_PREFIX}{identifier}/" if identifier else None
        if wanted_cache is None or batch.get("cache_dir") != wanted_cache or local_cache_path_problem(wanted_cache):
            self.add("BAD_PATH", f"{path}.cache_dir", f"must be {CR_CACHE_PREFIX}<batch id>/ in the ignored local cache")
        statements = batch.get("statements")
        if not (isinstance(statements, list) and statements and all(_nonblank(item) for item in statements)):
            self.add("MISSING_FIELD", f"{path}.statements", "needs a non-empty list of distinctness statements")
        state = batch.get("batch_state")
        if state not in CR_BATCH_STATES:
            self.add("API_BATCH_BAD_STATE", f"{path}.batch_state", f"must be one of {list(CR_BATCH_STATES)}")
        if state == "EXECUTED":
            if "execution" not in batch:
                self.add("API_BATCH_EXECUTION_MISSING", f"{path}.execution", "an EXECUTED batch must record its execution outcomes")
            else:
                self.check_crossref_execution(batch["execution"], f"{path}.execution", size)
            record = batch.get("batch_record")
            run_state = _mapping(batch.get("execution")).get("run_state")
            if isinstance(record, dict):
                # The record lives in the ignored cache, so its hash is recorded and never verified from here.
                self.check_api_file_ref(record, f"{path}.batch_record", wanted_cache or CR_CACHE_PREFIX, verify=False)
            elif "batch_record" in batch:
                self.add("WRONG_TYPE", f"{path}.batch_record", "needs a mapping with path and sha256")
            elif run_state != "INTERRUPTED":
                self.add("MISSING_FIELD", f"{path}.batch_record", "an EXECUTED batch records its batch-record path and sha256 (only an INTERRUPTED run may lack one)")
        else:
            for name in ("batch_record", "execution"):
                if name in batch:
                    self.add("API_BATCH_BAD_STATE", f"{path}.{name}", f"only an EXECUTED batch has {name}")

    def check_crossref_inputs_and_cohort(self, batch: dict, path: str) -> Optional[int]:
        """Bind the inputs to the two registered samples and the cohort to the coded hash. Return the cohort size when well formed."""
        inputs = batch.get("inputs")
        expected_ids = [sample_id for sample_id, _key, _encoding in CR_INPUTS]
        if not (isinstance(inputs, list) and [item.get("sample_id") if isinstance(item, dict) else None for item in inputs] == expected_ids):
            self.add("CROSSREF_BATCH_BAD_INPUT", f"{path}.inputs", f"must list exactly the registered samples {expected_ids}, in that order")
        else:
            for index, (item, (sample_id, digest_key, _encoding)) in enumerate(zip(inputs, CR_INPUTS)):
                where = f"{path}.inputs[{index}]"
                registered = self.crossref_registered_input(sample_id)
                if registered is None:
                    self.add("API_BATCH_UNREGISTERED_INPUT", f"{where}.sample_id", "the cohort source must be a registered real sample")
                    continue
                digest = item.get("sha256")
                if not (isinstance(digest, str) and SHA256_RE.match(digest)) or digest != _mapping(registered.get("provenance")).get(digest_key):
                    self.add("CROSSREF_BATCH_BAD_INPUT", f"{where}.sha256", f"must equal the registered provenance.{digest_key} of {sample_id}")
                if item.get("path") != registered.get("path"):
                    self.add("CROSSREF_BATCH_BAD_INPUT", f"{where}.path", f"must equal the registered path of {sample_id}")
                if not _nonblank(item.get("role")):
                    self.add("MISSING_FIELD", f"{where}.role", "needs a role statement")
        cohort = batch.get("cohort")
        if not isinstance(cohort, dict):
            self.add("MISSING_FIELD" if cohort is None else "WRONG_TYPE", f"{path}.cohort", "needs the cohort size, sha256, excluded DOI and rule")
            return None
        size = cohort.get("size")
        if type(size) is not int or size != CR_COHORT_SIZE:
            self.add("CROSSREF_BATCH_COHORT_MISMATCH", f"{path}.cohort.size", f"must be the integer {CR_COHORT_SIZE}")
            size = None
        if cohort.get("sha256") != CR_COHORT_SHA256:
            self.add("CROSSREF_BATCH_COHORT_MISMATCH", f"{path}.cohort.sha256", "must equal the coded cohort SHA-256 of 08 H-CR-4")
        if cohort.get("excluded_doi") != CR_COHORT_EXCLUDED_DOI:
            self.add("CROSSREF_BATCH_COHORT_MISMATCH", f"{path}.cohort.excluded_doi", f"must be {CR_COHORT_EXCLUDED_DOI}")
        if not _nonblank(cohort.get("rule")):
            self.add("MISSING_FIELD", f"{path}.cohort.rule", "needs the derivation rule")
        derived = self.crossref_cohort_from_samples()
        if derived is not None and (len(derived) != CR_COHORT_SIZE or hashlib.sha256(crossref_cohort_text(derived)).hexdigest() != CR_COHORT_SHA256):
            self.add("CROSSREF_BATCH_COHORT_MISMATCH", f"{path}.cohort", "the cohort derived from the registered input files differs from the coded cohort")
        return size

    def check_crossref_request(self, request: Any, path: str) -> None:
        if not isinstance(request, dict):
            self.add("MISSING_FIELD" if request is None else "WRONG_TYPE", path, "needs the fixed request record")
            return
        if request.get("host") != CR_HOST:
            self.add("API_BATCH_BAD_HOST", f"{path}.host", f"must be {CR_HOST}")
        if request.get("endpoint_template") != CR_ENDPOINT_TEMPLATE:
            self.add("API_BATCH_BAD_HOST", f"{path}.endpoint_template", f"must be exactly {CR_ENDPOINT_TEMPLATE}")
        select = request.get("select")
        if isinstance(select, list):
            for field_name in select:
                if isinstance(field_name, str) and field_name.lower() in API_FORBIDDEN_FIELDS | {"subject"}:
                    self.add("API_BATCH_FORBIDDEN_FIELD", f"{path}.select", f"{field_name} must never be requested")
        if select != list(CR_SELECT):
            self.add("CROSSREF_BATCH_BAD_SELECT", f"{path}.select", "must be exactly the 17 pilot select names of 08 H-CR-3, in order")
        if request.get("not_requested") != list(CR_NOT_REQUESTED):
            self.add("CROSSREF_BATCH_BAD_SELECT", f"{path}.not_requested", f"must be exactly {list(CR_NOT_REQUESTED)}")
        for name in ("contact_address_sent", "mailto_used"):
            if request.get(name) is not False:
                self.add("CROSSREF_BATCH_CONTACT_ADDRESS", f"{path}.{name}", "must be false: the public pool, no contact address sent, stored or inferred (H-CR-2)")
        if not _nonblank(request.get("access")):
            self.add("MISSING_FIELD", f"{path}.access", "needs the access statement")

    def check_crossref_bounds(self, bounds: Any, path: str, size: Optional[int]) -> None:
        if not isinstance(bounds, dict):
            self.add("MISSING_FIELD" if bounds is None else "WRONG_TYPE", path, "needs the numeric bounds")
            return
        for name, ceiling in CR_CEILINGS.items():
            value = bounds.get(name)
            if type(value) is not int or value <= 0:
                self.add("API_BATCH_BOUND_MISSING", f"{path}.{name}", "needs a positive integer")
            elif value > ceiling:
                self.add("API_BATCH_BOUND_OVER_CEILING", f"{path}.{name}", f"{value} exceeds the H-CR-9 ceiling {ceiling}")
        if size is not None and type(bounds.get("max_dois")) is int and bounds["max_dois"] < size:
            self.add("API_BATCH_BOUND_MISMATCH", f"{path}.max_dois", "is below the cohort size")
        interval = bounds.get("min_seconds_between_request_starts")
        if type(interval) not in (int, float) or interval < CR_MIN_INTERVAL_SECONDS:
            self.add("API_BATCH_BOUND_MISSING", f"{path}.min_seconds_between_request_starts", f"needs a number of at least {CR_MIN_INTERVAL_SECONDS}")
        for name, ceiling in CR_MAX_TIMEOUTS.items():
            value = bounds.get(name)
            if type(value) not in (int, float) or not (0 < value <= ceiling):
                self.add("API_BATCH_BOUND_OVER_CEILING", f"{path}.{name}", f"needs a finite timeout above 0 and at most {ceiling}")
        for name in ("follow_redirects", "pagination"):
            if bounds.get(name) is not False:
                self.add("API_BATCH_BOUND_MISSING", f"{path}.{name}", "must be false")
        for name, required in (("retries", 0), ("concurrency", 1)):
            if bounds.get(name) != required or type(bounds.get(name)) is not int:
                self.add("API_BATCH_BOUND_MISSING", f"{path}.{name}", f"must be the integer {required}")
        if bounds.get("doi_comparison") != CR_DOI_COMPARISON:
            self.add("CROSSREF_BATCH_DOI_COMPARISON", f"{path}.doi_comparison", f"must be {CR_DOI_COMPARISON}")
        if not _nonblank(bounds.get("unit")):
            self.add("MISSING_FIELD", f"{path}.unit", "must state that the unit is application-level body bytes")

    def check_crossref_tracked_output(self, node: Any, path: str) -> None:
        if not isinstance(node, dict):
            self.add("MISSING_FIELD" if node is None else "WRONG_TYPE", path, "needs the tracked-output budgets")
            return
        for name, ceiling in CR_TRACKED_CAPS.items():
            value = node.get(name)
            if type(value) is not int or value <= 0:
                self.add("API_BATCH_BOUND_MISSING", f"{path}.{name}", "needs a positive integer")
            elif value > ceiling:
                self.add("API_BATCH_BOUND_OVER_CEILING", f"{path}.{name}", f"{value} exceeds the H-CR-9 ceiling {ceiling}")
        records, sidecar, total = (node.get(name) for name in ("max_record_part_bytes_total", "max_sidecar_bytes_total", "max_total_bytes"))
        if all(type(value) is int for value in (records, sidecar, total)) and records + sidecar > total:
            self.add("API_BATCH_BOUND_MISMATCH", path, "the record and sidecar budgets exceed the total budget")

    def check_crossref_execution(self, execution: Any, path: str, size: Optional[int]) -> None:
        """The recorded outcome of an EXECUTED crossref-doi-cohort batch, including the 08 accounting identity."""
        if not isinstance(execution, dict):
            self.add("WRONG_TYPE", path, "must be a mapping")
            return
        for key in sorted(set(map(str, execution)) - CR_EXECUTION_KEYS):
            if not RELEASE_KEY.search(key):
                self.add("API_BATCH_UNKNOWN_KEY", f"{path}.{key}", "not a field of an execution record")
        if execution.get("consumed_state") != "CONSUMED":
            self.add("API_BATCH_BAD_STATE", f"{path}.consumed_state", "an EXECUTED batch is CONSUMED: no second batch is authorized by it")
        run_state = execution.get("run_state")
        if run_state not in CR_RUN_STATES:
            self.add("API_BATCH_BAD_STATE", f"{path}.run_state", f"must be one of {list(CR_RUN_STATES)}")
        for name in ("started_at", "finished_at"):
            value = execution.get(name)
            if not (isinstance(value, str) and UTC_TIME_RE.match(value)):
                self.add("BAD_EVIDENCE", f"{path}.{name}", "must be a UTC YYYY-MM-DDTHH:MM:SSZ string")
        for name in ("script_sha256", "transport_sha256", "requests_jsonl_sha256", "attempt_marker_sha256"):
            value = execution.get(name)
            if not (isinstance(value, str) and SHA256_RE.match(value)):
                self.add("MALFORMED_INTEGRITY", f"{path}.{name}", "needs 64 lowercase hex characters")
        if not _nonblank(execution.get("body_bytes_unit")):
            self.add("MISSING_FIELD", f"{path}.body_bytes_unit", "must state that the unit is application-level body bytes")
        attempts, total = execution.get("get_attempts"), execution.get("cumulative_body_bytes")
        if type(attempts) is not int or attempts < 0:
            self.add("API_BATCH_BOUND_MISSING", f"{path}.get_attempts", "needs a non-negative integer")
            attempts = None
        elif attempts > CR_CEILINGS["max_get_attempts"]:
            self.add("API_BATCH_BOUND_OVER_CEILING", f"{path}.get_attempts", "exceeds the attempt ceiling")
        if type(total) is not int or total < 0:
            self.add("API_BATCH_BOUND_MISSING", f"{path}.cumulative_body_bytes", "needs a non-negative integer")
        elif total > CR_CEILINGS["max_cumulative_body_bytes"]:
            self.add("API_BATCH_BOUND_OVER_CEILING", f"{path}.cumulative_body_bytes", "exceeds the cumulative body ceiling")
        stop = execution.get("stop_reason")
        accounting = execution.get("accounting")
        if not (isinstance(accounting, dict) and set(accounting) == set(CR_ACCOUNTING_KEYS)
                and all(type(accounting[key]) is int and accounting[key] >= 0 for key in CR_ACCOUNTING_KEYS)):
            self.add("CROSSREF_BATCH_ACCOUNTING", f"{path}.accounting", f"needs exactly the non-negative integers {list(CR_ACCOUNTING_KEYS)}")
            return
        for problem in crossref_accounting_problems(accounting, run_state, stop, attempts, size or CR_COHORT_SIZE):
            self.add("CROSSREF_BATCH_ACCOUNTING", f"{path}.accounting", problem)

    # Phase 4G: multi-part minimized samples of an EXECUTED crossref-doi-cohort batch.

    def crossref_batch_of(self, item: dict) -> Optional[dict]:
        batch_id = _mapping(item.get("provenance")).get("capture_batch_id")
        batches = self.doc.get(API_BATCH_KEY)
        for batch in batches if isinstance(batches, list) else ():
            if isinstance(batch, dict) and _nonblank(batch_id) and batch.get("id") == batch_id and batch.get("batch_kind") == CR_BATCH_KIND:
                return batch
        return None

    def crossref_sample_batch_problem(self, item: dict) -> Optional[str]:
        batch = self.crossref_batch_of(item)
        if batch is None:
            return "the sample names no crossref-doi-cohort batch recorded in api_capture_batches"
        if batch.get("batch_state") != "EXECUTED":
            return "its crossref-doi-cohort batch is not recorded as EXECUTED"
        if not isinstance(batch.get("execution"), dict):
            return "its crossref-doi-cohort batch records no execution outcomes"
        return None

    def check_crossref_sample_kind_binding(self, item: dict, path: str) -> None:
        sample_path = item.get("path")
        under = isinstance(sample_path, str) and sample_path.startswith(CR_SAMPLES_PREFIX)
        if item.get("sample_kind") == CR_SAMPLE_KIND and not under:
            self.add("CROSSREF_SAMPLE_MISLABELLED", f"{path}.path", f"a {CR_SAMPLE_KIND} part lives under {CR_SAMPLES_PREFIX}")
        elif (under or item.get("label") == CR_SAMPLE_LABEL) and item.get("sample_kind") != CR_SAMPLE_KIND:
            self.add("CROSSREF_SAMPLE_MISLABELLED", f"{path}.sample_kind", f"a file under {CR_SAMPLES_PREFIX} needs sample_kind {CR_SAMPLE_KIND}")

    def check_crossref_sample(self, item: dict, path: str) -> set[str]:
        """Rules for one part file. The rules across parts, the sidecar and the provenance file are in check_crossref_sample_totals."""
        registered: set[str] = set()
        for name in ("counts_as_real_linkage", "counts_as_acquisition_traffic", "representative", "synthetic"):
            if item.get(name) is not False:
                self.add("CROSSREF_SAMPLE_MISLABELLED", f"{path}.{name}", "must be boolean false")
        if item.get("dblp_derived") is not False:
            self.add("API_SAMPLE_DBLP_DERIVED", f"{path}.dblp_derived", "must be boolean false: the sample is cut from live API responses, not from DBLP")
        if item.get("label") != CR_SAMPLE_LABEL:
            self.add("CROSSREF_SAMPLE_MISLABELLED", f"{path}.label", f"must be {CR_SAMPLE_LABEL}")
        if item.get("acquisition_mode") != "LIVE_API":
            self.add("CROSSREF_SAMPLE_MISLABELLED", f"{path}.acquisition_mode", "must be LIVE_API")
        if item.get("source") != "crossref":
            self.add("CROSSREF_SAMPLE_MISLABELLED", f"{path}.source", "must be crossref")
        provenance = _mapping(item.get("provenance"))
        for name in sorted(API_SAMPLE_DBLP_KEYS & set(map(str, provenance))):
            self.add("API_SAMPLE_DBLP_DERIVED", f"{path}.provenance.{name}", "DBLP sampling provenance cannot sit on a Crossref cohort sample")
        for name in CR_SAMPLE_DIGESTS:
            value = provenance.get(name)
            if not (isinstance(value, str) and SHA256_RE.match(value)):
                self.add("MALFORMED_INTEGRITY", f"{path}.provenance.{name}", "needs 64 lowercase hex characters")
        for name in ("capture_batch_id", "endpoint_template", "license_spdx", "attribution", "not_measured"):
            if not _nonblank(provenance.get(name)):
                self.add("MISSING_FIELD", f"{path}.provenance.{name}", "Crossref cohort sample provenance needs this field")
        batch_id = provenance.get("capture_batch_id")
        index = provenance.get("part_index")
        sample_path, sidecar_path, provenance_path = item.get("path"), item.get("sidecar_path"), item.get("provenance_path")
        if not (isinstance(batch_id, str) and CR_BATCH_ID_RE.match(batch_id)) or type(index) is not int or not 1 <= index <= 99:
            self.add("CROSSREF_SAMPLE_BAD_PATH", f"{path}.provenance.part_index", "needs a part_index from 1 to 99 and a crossref-doi-cohort capture_batch_id")
        else:
            base = f"{CR_SAMPLES_PREFIX}{batch_id}"
            for name, value, wanted in (
                ("path", sample_path, f"{base}.part-{index:02d}.jsonl"),
                ("sidecar_path", sidecar_path, f"{base}.meta.json"),
                ("provenance_path", provenance_path, f"{base}.provenance.jsonl"),
            ):
                if value != wanted:
                    self.add("CROSSREF_SAMPLE_BAD_PATH", f"{path}.{name}", f"must be {wanted}")
        for name, value in (("sidecar_path", sidecar_path), ("provenance_path", provenance_path)):
            if isinstance(value, str):
                registered.add(value)
                if value not in self.samples:
                    self.add("MISSING_FILE", f"{path}.{name}", f"{value} is absent")
            else:
                self.add("MISSING_FIELD", f"{path}.{name}", "the shared sidecar and provenance files must be registered")
        batch = self.crossref_batch_of(item)
        if batch is not None:
            execution = _mapping(batch.get("execution"))
            for name, value in (
                ("policy_sha256", _mapping(batch.get("policy")).get("sha256")),
                ("order_sha256", _mapping(batch.get("order")).get("sha256")),
                ("script_sha256", execution.get("script_sha256")),
                ("transport_sha256", execution.get("transport_sha256")),
                ("requests_jsonl_sha256", execution.get("requests_jsonl_sha256")),
                ("endpoint_template", _mapping(batch.get("request")).get("endpoint_template")),
                ("batch_record_sha256", _mapping(batch.get("batch_record")).get("sha256")),
            ):
                if provenance.get(name) != value:
                    self.add("CROSSREF_SAMPLE_BATCH_DISAGREES", f"{path}.provenance.{name}", "differs from the crossref-doi-cohort batch record")
        content = self.samples.get(sample_path) if isinstance(sample_path, str) else None
        if content is not None:
            if hashlib.sha256(content).hexdigest() != provenance.get("part_sha256"):
                self.add("CROSSREF_SAMPLE_HASH_MISMATCH", f"{path}.provenance.part_sha256", "does not match the part bytes")
            if len(content) != provenance.get("part_bytes"):
                self.add("CROSSREF_SAMPLE_HASH_MISMATCH", f"{path}.provenance.part_bytes", f"actual size is {len(content)}")
            if len(content) > CR_TRACKED_CAPS["max_bytes_per_file"]:
                self.add("CROSSREF_SAMPLE_OVER_CAP", f"{path}.path", f"{len(content)} bytes exceed {CR_TRACKED_CAPS['max_bytes_per_file']} per file")
            select = _mapping(batch.get("request") if batch else None).get("select")
            lines = self.check_crossref_part_lines(content, select, path)
            if lines is not None and len(lines) != provenance.get("part_records"):
                self.add("CROSSREF_SAMPLE_HASH_MISMATCH", f"{path}.provenance.part_records", f"actual count is {len(lines)}")
        return registered

    @staticmethod
    def crossref_lines(content: bytes) -> Optional[list[bytes]]:
        """The lines of LF-terminated content, or None unless it is a non-empty run of non-blank LF-terminated lines."""
        if not content.endswith(b"\n"):
            return None
        lines = content[:-1].split(b"\n")
        if any(not line.strip() for line in lines):
            return None
        return lines

    def check_crossref_part_lines(self, content: bytes, select: Any, path: str) -> Optional[list[bytes]]:
        lines = self.crossref_lines(content)
        if lines is None:
            self.add("EMPTY_REAL_SAMPLE", f"{path}.path", "a part holds one compact JSON record per LF-terminated line, with no blank line")
            return None
        text = content.decode("utf-8", errors="replace")
        for marker in API_SAMPLE_FIXTURE_MARKERS:
            if marker in text:
                self.add("SYNTHETIC_LABELLED_REAL", f"{path}.path", f"the content carries the fixture namespace marker {marker!r}")
        for number, line in enumerate(lines, start=1):
            where = f"{path}.path line {number}"
            try:
                record = json.loads(line.decode("utf-8"))
            except (UnicodeDecodeError, ValueError) as exc:
                self.add("CROSSREF_SAMPLE_BAD_RECORD", where, f"not UTF-8 JSON: {exc}")
                continue
            if not isinstance(record, dict) or not record:
                self.add("CROSSREF_SAMPLE_BAD_RECORD", where, "must be a nonempty JSON object")
                continue
            found: set[str] = set()
            releases: set[str] = set()
            self.api_walk_keys(record, found, releases)
            for name in sorted(found):
                self.add("API_SAMPLE_FORBIDDEN_FIELD", where, f"{name} must never appear in a sample")
            for name in sorted(releases):
                self.add("API_SAMPLE_RELEASE_ATTRIBUTION", where, f"key {name} cannot attribute a sample to a release or snapshot")
            for key in record:
                if str(key).lower() in API_SAMPLE_FORBIDDEN_TOP:
                    self.add("API_SAMPLE_FORBIDDEN_FIELD", where, f"top-level {key} must never appear in a sample")
                elif isinstance(select, list) and key not in select:
                    self.add("API_SAMPLE_UNEXPECTED_FIELD", where, f"{key} is outside the request select list")
            if not isinstance(record.get("DOI"), str):
                self.add("CROSSREF_SAMPLE_BAD_RECORD", where, "a kept record carries its returned DOI string")
        return lines

    def check_crossref_sample_totals(self, samples: list) -> None:
        """Across the parts of one batch: contiguous parts, shared files, the H-CR-9 budgets, the sidecar and the provenance lines."""
        groups: dict[str, list[dict]] = {}
        for item in samples:
            if isinstance(item, dict) and item.get("sample_kind") == CR_SAMPLE_KIND:
                groups.setdefault(str(_mapping(item.get("provenance")).get("capture_batch_id")), []).append(item)

        def index_of(item: dict) -> int:
            value = _mapping(item.get("provenance")).get("part_index")
            return value if type(value) is int else 0

        for batch_id, entries in sorted(groups.items()):
            where = f"real_samples ({CR_SAMPLE_KIND} {batch_id})"
            entries = sorted(entries, key=index_of)
            if [index_of(item) for item in entries] != list(range(1, len(entries) + 1)):
                self.add("CROSSREF_SAMPLE_INCONSISTENT", where, "part_index values must run 1..N with no gap or repeat")
            shared = {
                (item.get("sidecar_path"), item.get("provenance_path"), _mapping(item.get("provenance")).get("sidecar_sha256"), _mapping(item.get("provenance")).get("provenance_sha256"))
                for item in entries
            }
            if len(shared) != 1:
                self.add("CROSSREF_SAMPLE_INCONSISTENT", where, "every part names the same sidecar and provenance files and hashes")
                continue
            sidecar_path, provenance_path, sidecar_sha, provenance_sha = next(iter(shared))
            parts = [self.samples.get(item.get("path")) if isinstance(item.get("path"), str) else None for item in entries]
            meta = self.samples.get(sidecar_path) if isinstance(sidecar_path, str) else None
            lines_file = self.samples.get(provenance_path) if isinstance(provenance_path, str) else None
            if any(part is None for part in parts) or meta is None or lines_file is None:
                continue  # MISSING_FILE is reported per entry
            if hashlib.sha256(meta).hexdigest() != sidecar_sha:
                self.add("CROSSREF_SAMPLE_HASH_MISMATCH", f"{where}.sidecar_sha256", "does not match the sidecar bytes")
            if hashlib.sha256(lines_file).hexdigest() != provenance_sha:
                self.add("CROSSREF_SAMPLE_HASH_MISMATCH", f"{where}.provenance_sha256", "does not match the provenance bytes")
            record_bytes = sum(len(part) for part in parts)
            sidecar_bytes = len(meta) + len(lines_file)
            for size, cap, label in (
                (record_bytes, CR_TRACKED_CAPS["max_record_part_bytes_total"], "record part bytes"),
                (sidecar_bytes, CR_TRACKED_CAPS["max_sidecar_bytes_total"], "sidecar bytes (meta.json plus provenance.jsonl)"),
                (record_bytes + sidecar_bytes, CR_TRACKED_CAPS["max_total_bytes"], "tracked bytes"),
                (len(meta), CR_TRACKED_CAPS["max_bytes_per_file"], "meta.json bytes"),
                (len(lines_file), CR_TRACKED_CAPS["max_bytes_per_file"], "provenance.jsonl bytes"),
            ):
                if size > cap:
                    self.add("CROSSREF_SAMPLE_OVER_CAP", where, f"{size} {label} exceed {cap}")
            kept = [line for part in parts for line in (self.crossref_lines(part) or [])]
            if len(kept) > CR_TRACKED_CAPS["max_records"]:
                self.add("CROSSREF_SAMPLE_OVER_CAP", where, f"{len(kept)} records exceed {CR_TRACKED_CAPS['max_records']}")
            self.check_crossref_sidecar_files(meta, lines_file, entries, parts, kept, self.crossref_batch_of(entries[0]), where)

    def check_crossref_sidecar_files(self, meta_bytes: bytes, lines_file: bytes, entries: list, parts: list, kept: list, batch: Optional[dict], where: str) -> None:
        cohort = self.crossref_cohort_from_samples()
        provenance_lines = self.check_crossref_provenance_lines(lines_file, cohort, kept, where)
        try:
            meta = json.loads(meta_bytes.decode("utf-8"))
        except (UnicodeDecodeError, ValueError) as exc:
            self.add("BAD_SIDECAR", f"{where}.sidecar_path", f"not JSON: {exc}")
            return
        if not isinstance(meta, dict):
            self.add("BAD_SIDECAR", f"{where}.sidecar_path", "must be a JSON object")
            return
        if meta.get("sidecar_schema") != CR_SAMPLE_SIDECAR_SCHEMA:
            self.add("BAD_SIDECAR", f"{where}.sidecar_path", f"needs sidecar_schema {CR_SAMPLE_SIDECAR_SCHEMA}")
        if meta.get("label") != CR_SAMPLE_LABEL or any(meta.get(name) is not False for name in ("synthetic", "dblp_derived", "representative", "counts_as_real_linkage")):
            self.add("CROSSREF_SAMPLE_MISLABELLED", f"{where}.sidecar_path", f"needs label {CR_SAMPLE_LABEL} and synthetic, dblp_derived, representative and counts_as_real_linkage false")
        self.reject_release_attribution(meta, f"{where}.sidecar_path", "API_SAMPLE_RELEASE_ATTRIBUTION")
        statements = meta.get("statements")
        if not (isinstance(statements, list) and statements and all(_nonblank(entry) for entry in statements)):
            self.add("MISSING_FIELD", f"{where}.sidecar_path", "the sidecar needs a non-empty statements list")
        first = _mapping(entries[0].get("provenance"))
        checks = (
            ("batch_kind", CR_BATCH_KIND),
            ("batch_id", first.get("capture_batch_id")),
            ("cohort.size", CR_COHORT_SIZE),
            ("cohort.sha256", CR_COHORT_SHA256),
            ("policy.sha256", first.get("policy_sha256")),
            ("order.sha256", first.get("order_sha256")),
            ("script_sha256", first.get("script_sha256")),
            ("transport_sha256", first.get("transport_sha256")),
            ("requests_jsonl_sha256", first.get("requests_jsonl_sha256")),
            ("request.endpoint_template", first.get("endpoint_template")),
            ("license.spdx", first.get("license_spdx")),
            ("attribution", first.get("attribution")),
            ("provenance_file.path", entries[0].get("provenance_path")),
            ("provenance_file.sha256", first.get("provenance_sha256")),
            ("provenance_file.bytes", len(lines_file)),
            ("provenance_file.lines", len(provenance_lines) if provenance_lines is not None else None),
        )
        for dotted, expected in checks:
            if _get(meta, dotted) != expected:
                self.add("PROVENANCE_DISAGREES_WITH_SIDECAR", f"{where}.sidecar_path", f"{dotted} disagrees with the manifest or the files")
        listed_parts = [
            {"path": item.get("path"), "sha256": _mapping(item.get("provenance")).get("part_sha256"), "bytes": len(part), "records": len(self.crossref_lines(part) or [])}
            for item, part in zip(entries, parts)
        ]
        if meta.get("parts") != listed_parts:
            self.add("PROVENANCE_DISAGREES_WITH_SIDECAR", f"{where}.sidecar_path", "parts must list every registered part (path, sha256, bytes, records) in index order")
        accounting = meta.get("accounting")
        if not (isinstance(accounting, dict) and set(accounting) == set(CR_ACCOUNTING_KEYS) | {"total"}
                and all(type(accounting[key]) is int and accounting[key] >= 0 for key in accounting)):
            self.add("CROSSREF_SAMPLE_ACCOUNTING", f"{where}.sidecar_path", f"accounting needs exactly {list(CR_ACCOUNTING_KEYS) + ['total']} as non-negative integers")
            return
        counts = {key: accounting[key] for key in CR_ACCOUNTING_KEYS}
        run = _mapping(meta.get("run"))
        attempts = run.get("get_attempts") if type(run.get("get_attempts")) is int else None
        for problem in crossref_accounting_problems(counts, run.get("run_state"), run.get("stop_reason"), attempts, CR_COHORT_SIZE):
            self.add("CROSSREF_SAMPLE_ACCOUNTING", f"{where}.sidecar_path", problem)
        if accounting["total"] != CR_COHORT_SIZE:
            self.add("CROSSREF_SAMPLE_ACCOUNTING", f"{where}.sidecar_path", f"accounting.total must be {CR_COHORT_SIZE}")
        if counts["records_kept"] != len(kept):
            self.add("CROSSREF_SAMPLE_ACCOUNTING", f"{where}.sidecar_path", "records_kept must equal the record lines over all parts")
        if provenance_lines is not None:
            counted = {key: 0 for key in CR_ACCOUNTING_KEYS}
            for line in provenance_lines:
                counted[CR_ACCOUNTING_OF.get(line.get("outcome"), "stopped")] += 1
            counted["skipped"] = CR_COHORT_SIZE - len(provenance_lines)
            if counted != counts:
                self.add("CROSSREF_SAMPLE_ACCOUNTING", f"{where}.sidecar_path", "the accounting disagrees with the provenance lines")
            if attempts is not None and attempts != len(provenance_lines):
                self.add("CROSSREF_SAMPLE_ACCOUNTING", f"{where}.sidecar_path", "run.get_attempts must equal the provenance lines")
            covered = {line.get("doi") for line in provenance_lines if line.get("outcome") == CR_KEPT}
            not_covered = meta.get("not_covered")
            listed = [entry.get("doi") if isinstance(entry, dict) else None for entry in not_covered] if isinstance(not_covered, list) else None
            if listed is None or (cohort is not None and listed != [doi for doi in cohort if doi not in covered]):
                self.add("PROVENANCE_DISAGREES_WITH_SIDECAR", f"{where}.sidecar_path", "not_covered must list every cohort DOI without a kept record, in cohort order")
        if batch is not None:
            execution = _mapping(batch.get("execution"))
            if execution.get("accounting") != counts:
                self.add("CROSSREF_SAMPLE_BATCH_DISAGREES", f"{where}.sidecar_path", "the sidecar accounting differs from the batch execution accounting")
            for name in ("get_attempts", "run_state", "stop_reason", "cumulative_body_bytes"):
                if run.get(name) != execution.get(name):
                    self.add("CROSSREF_SAMPLE_BATCH_DISAGREES", f"{where}.sidecar_path", f"run.{name} differs from the batch execution record")

    def check_crossref_provenance_lines(self, content: bytes, cohort: Optional[list[str]], kept: list, where: str) -> Optional[list[dict]]:
        """One compact line per attempted cohort DOI, in cohort order, with exactly the 08 field set."""
        if content == b"":
            return []  # no request was attempted (the cumulative pre-check stopped the run before the first)
        lines = self.crossref_lines(content)
        if lines is None:
            self.add("CROSSREF_SAMPLE_PROVENANCE_DISAGREES", f"{where}.provenance_path", "needs one LF-terminated JSON line per attempted DOI")
            return None
        parsed: list[dict] = []
        for number, line in enumerate(lines, start=1):
            at = f"{where}.provenance_path line {number}"
            try:
                record = json.loads(line.decode("utf-8"))
            except (UnicodeDecodeError, ValueError):
                self.add("CROSSREF_SAMPLE_PROVENANCE_DISAGREES", at, "not UTF-8 JSON")
                return None
            if not isinstance(record, dict) or list(record) != list(CR_PROVENANCE_FIELDS):
                self.add("CROSSREF_SAMPLE_PROVENANCE_DISAGREES", at, f"needs exactly the fields {list(CR_PROVENANCE_FIELDS)}, in that order")
                return None
            parsed.append(record)
        if cohort is not None and [line["doi"] for line in parsed] != cohort[: len(parsed)]:
            self.add("CROSSREF_SAMPLE_PROVENANCE_DISAGREES", f"{where}.provenance_path", "the lines must be the first attempted cohort DOIs, in cohort order")
        line_hashes = []
        for number, line in enumerate(parsed, start=1):
            at = f"{where}.provenance_path line {number}"
            outcome = line["outcome"]
            if outcome not in CR_PROVENANCE_OUTCOMES:
                self.add("CROSSREF_SAMPLE_PROVENANCE_DISAGREES", at, f"outcome must be one of {list(CR_PROVENANCE_OUTCOMES)}")
                continue
            if not (isinstance(line["retrieved_at"], str) and UTC_TIME_RE.match(line["retrieved_at"])):
                self.add("BAD_EVIDENCE", at, "retrieved_at must be a UTC YYYY-MM-DDTHH:MM:SSZ string")
            status = line["http_status"]
            if status is not None and type(status) is not int:
                self.add("CROSSREF_SAMPLE_PROVENANCE_DISAGREES", at, "http_status must be an integer or null")
            if outcome in CR_RECORD_OUTCOMES + ("NO_MATCH",) + CR_BODY_STOPS and status != 200:
                self.add("CROSSREF_SAMPLE_PROVENANCE_DISAGREES", at, f"{outcome} comes from an HTTP 200 response")
            if outcome == "NOT_FOUND" and status != 404:
                self.add("CROSSREF_SAMPLE_PROVENANCE_DISAGREES", at, "NOT_FOUND comes from an HTTP 404 response")
            bodyless = outcome in CR_BODYLESS_STOPS
            digest, length = line["raw_body_sha256"], line["raw_body_byte_length"]
            if bodyless and (digest is not None or length is not None):
                self.add("CROSSREF_SAMPLE_PROVENANCE_DISAGREES", at, f"{outcome} stores no body, so raw_body_sha256 and raw_body_byte_length are null")
            if not bodyless and not (isinstance(digest, str) and SHA256_RE.match(digest) and type(length) is int and 0 <= length <= CR_CEILINGS["max_body_bytes_per_request"]):
                self.add("CROSSREF_SAMPLE_PROVENANCE_DISAGREES", at, f"{outcome} records a 64-hex raw_body_sha256 and a raw_body_byte_length within the per-body cap")
            kept_hash = line["kept_line_sha256"]
            if outcome == CR_KEPT:
                line_hashes.append(kept_hash)
            elif kept_hash is not None:
                self.add("CROSSREF_SAMPLE_PROVENANCE_DISAGREES", at, "only a RECORD_KEPT line names a kept_line_sha256")
            if outcome in CR_ATTEMPT_STOPS and number != len(parsed):
                self.add("CROSSREF_SAMPLE_PROVENANCE_DISAGREES", at, "a stopping outcome is the last attempted line: the rest are skipped")
        if line_hashes != [hashlib.sha256(line).hexdigest() for line in kept]:
            self.add("CROSSREF_SAMPLE_PROVENANCE_DISAGREES", f"{where}.provenance_path", "the RECORD_KEPT lines must name the SHA-256 of each part line (without its LF), in order")
        else:
            kept_lines = [line for line in parsed if line["outcome"] == CR_KEPT]
            for record_line, provenance in zip(kept, kept_lines):
                try:
                    returned = json.loads(record_line.decode("utf-8")).get("DOI")
                except (UnicodeDecodeError, ValueError, AttributeError):
                    continue
                if not (isinstance(returned, str) and isinstance(provenance["doi"], str) and returned.lower() == provenance["doi"].lower()):
                    self.add("CROSSREF_SAMPLE_PROVENANCE_DISAGREES", f"{where}.provenance_path", f"the kept record for {provenance['doi']} does not carry that DOI ({CR_DOI_COMPARISON})")
        return parsed

    # Phase 3I: ONE public ORCID CSV-search lookup. Optional list. Every rule is structural, none grants authorization.

    def check_orcid_csv_lookups(self) -> None:
        if ORCID_LOOKUP_KEY not in self.doc:
            return
        lookups = self.doc[ORCID_LOOKUP_KEY]
        if not isinstance(lookups, list):
            self.add("WRONG_TYPE", ORCID_LOOKUP_KEY, "must be a list of lookup records")
            return
        if len(lookups) > 1:
            self.add("ORCID_LOOKUP_SECOND_REQUEST", ORCID_LOOKUP_KEY, "exactly one lookup is authorized, so a second record is a second request")
        seen: set[Any] = set()
        for index, lookup in enumerate(lookups):
            path = f"{ORCID_LOOKUP_KEY}[{index}]"
            if not isinstance(lookup, dict):
                self.add("WRONG_TYPE", path, "a lookup record must be a mapping")
                continue
            if lookup.get("id") in seen:
                self.add("ORCID_LOOKUP_DUPLICATE_ID", f"{path}.id", "lookup ids must be unique")
            seen.add(lookup.get("id"))
            self.check_orcid_lookup(lookup, path)

    def check_orcid_lookup(self, lookup: dict, path: str) -> None:
        for key in sorted(set(map(str, lookup)) - ORCID_LOOKUP_KEYS):
            if not RELEASE_KEY.search(key):
                self.add("ORCID_LOOKUP_UNKNOWN_KEY", f"{path}.{key}", "not a field of an ORCID CSV lookup, so nothing validates it")
        self.reject_release_attribution(lookup, path, "ORCID_LOOKUP_RELEASE_ATTRIBUTION")
        if not (isinstance(lookup.get("id"), str) and ORCID_LOOKUP_ID_RE.match(lookup["id"])):
            self.add("ORCID_LOOKUP_BAD_ID", f"{path}.id", "must look like orcid-csv-YYYY-MM-DD-bN")
        if lookup.get("mode") != "LIVE_API":
            self.add("ORCID_LOOKUP_BAD_MODE", f"{path}.mode", "an ORCID CSV lookup is LIVE_API, never BULK_EXTRACT")
        if lookup.get("source") != "orcid":
            self.add("ORCID_LOOKUP_BAD_SOURCE", f"{path}.source", "must be orcid: no Crossref or OpenAlex request is authorized here")
        for flag in ORCID_LOOKUP_FALSE_FLAGS:
            if flag not in lookup:
                self.add("MISSING_FIELD", f"{path}.{flag}", "the distinctness label is required")
            elif lookup[flag] is not False:
                code = "ORCID_LOOKUP_DBLP_DERIVED" if flag in ("dblp_derived", "counts_as_dblp_acquisition_traffic") else "ORCID_LOOKUP_BAD_LABEL"
                self.add(code, f"{path}.{flag}", "must be false: this lookup is separate from the DBLP order, bulk releases and stage limits, and is no identity verdict")
        if lookup.get("orcid_id") != ORCID_LOOKUP_ORCID:
            self.add("ORCID_LOOKUP_OTHER_ID", f"{path}.orcid_id", f"must be exactly {ORCID_LOOKUP_ORCID}: no other iD is authorized")
        state = lookup.get("lookup_state")
        if state not in ORCID_LOOKUP_STATES:
            self.add("ORCID_LOOKUP_BAD_STATE", f"{path}.lookup_state", f"must be one of {list(ORCID_LOOKUP_STATES)}")
        record = lookup.get("batch_record")
        if state == "EXECUTED":
            if not isinstance(record, dict):
                self.add("MISSING_FIELD", f"{path}.batch_record", "an EXECUTED lookup records its batch-record path and sha256")
            else:
                self.check_api_file_ref(record, f"{path}.batch_record", "datasets/cache/orcid-csv/", verify=False)
            if "execution" not in lookup:
                self.add("ORCID_LOOKUP_EXECUTION_MISSING", f"{path}.execution", "an EXECUTED lookup must record its outcome")
            else:
                self.check_orcid_lookup_execution(lookup["execution"], f"{path}.execution")
        else:
            for name in ("batch_record", "execution"):
                if name in lookup:
                    self.add("ORCID_LOOKUP_BAD_STATE", f"{path}.{name}", "only an EXECUTED lookup has a batch record or an outcome")
        for name, prefix, suffix in (
            ("order", "datasets/acquisition-orders/", ".yaml"),
            ("policy", "datasets/sampling-policy/", ".json"),
            ("work_order", "docs/agent-runs/", ""),
        ):
            reference = lookup.get(name)
            if not isinstance(reference, dict):
                self.add("MISSING_FIELD" if name not in lookup else "WRONG_TYPE", f"{path}.{name}", "needs a mapping with path and sha256")
                continue
            before = len(self.issues)
            self.check_api_file_ref(reference, f"{path}.{name}", prefix, suffix=suffix)
            self.issues[before:] = [
                Issue("ORCID_LOOKUP_HASH_MISMATCH", item.path, item.message) if item.code == "API_BATCH_HASH_MISMATCH" else item
                for item in self.issues[before:]
            ]
            if name == "order" and reference.get("path") in (DBLP_ORDER_PATH, "datasets/acquisition-orders/api-pilot-2026-11-02.yaml"):
                self.add("ORCID_LOOKUP_BAD_ORDER", f"{path}.order.path", "a consumed DBLP or Phase 3H order cannot authorize this lookup")
        self.check_orcid_lookup_input(lookup.get("input"), f"{path}.input")
        self.check_orcid_lookup_request(lookup.get("request"), f"{path}.request")
        self.check_orcid_lookup_bounds(lookup.get("bounds"), f"{path}.bounds")
        terms = lookup.get("terms")
        if not isinstance(terms, dict):
            self.add("MISSING_FIELD" if terms is None else "WRONG_TYPE", f"{path}.terms", "needs the terms record")
        else:
            if terms.get("caching_clause_found") is not False:
                self.add("ORCID_LOOKUP_BAD_LABEL", f"{path}.terms.caching_clause_found", "must be false: no caching or storage clause was found and none is claimed")
            for name in ("covered", "note"):
                if not _nonblank(terms.get(name)):
                    self.add("MISSING_FIELD", f"{path}.terms.{name}", "must state the covered terms and that no caching clause was found")
        gaps = lookup.get("documentation_gaps")
        if not (isinstance(gaps, list) and gaps and all(_nonblank(item) for item in gaps)):
            self.add("MISSING_FIELD", f"{path}.documentation_gaps", "needs the documentation gaps the single request tests")
        statements = lookup.get("statements")
        if not (isinstance(statements, list) and statements and all(_nonblank(item) for item in statements)):
            self.add("MISSING_FIELD", f"{path}.statements", "needs a non-empty list of distinctness statements")

    def check_orcid_lookup_input(self, node: Any, path: str) -> None:
        if not isinstance(node, dict):
            self.add("MISSING_FIELD" if node is None else "WRONG_TYPE", path, "needs a mapping naming the registered sample the iD comes from")
            return
        registered = {item.get("sample_id") for item in self.doc.get("real_samples") or [] if isinstance(item, dict)}
        if node.get("sample_id") != "dblp-real-prefix-subset-v2" or node.get("sample_id") not in registered:
            self.add("ORCID_LOOKUP_UNREGISTERED_INPUT", f"{path}.sample_id", "the iD must come from the registered DBLP subset dblp-real-prefix-subset-v2")
        if not _nonblank(node.get("role")):
            self.add("MISSING_FIELD", f"{path}.role", "must say the sample is the input iD source only")

    def check_orcid_lookup_request(self, request: Any, path: str) -> None:
        if not isinstance(request, dict):
            self.add("MISSING_FIELD" if request is None else "WRONG_TYPE", path, "needs the exact request")
            return
        if request.get("method") != "GET":
            self.add("ORCID_LOOKUP_BAD_REQUEST", f"{path}.method", "must be GET")
        if request.get("host") != ORCID_LOOKUP_HOST:
            self.add("ORCID_LOOKUP_BAD_HOST", f"{path}.host", f"must be {ORCID_LOOKUP_HOST}")
        if request.get("port") != 443 or type(request.get("port")) is not int:
            self.add("ORCID_LOOKUP_BAD_REQUEST", f"{path}.port", "must be the integer 443")
        if request.get("path") != ORCID_LOOKUP_PATH:
            self.add("ORCID_LOOKUP_BAD_REQUEST", f"{path}.path", f"must be {ORCID_LOOKUP_PATH}")
        url = request.get("url")
        if not (isinstance(url, str) and url.startswith(f"https://{ORCID_LOOKUP_HOST}/")):
            self.add("ORCID_LOOKUP_BAD_HOST", f"{path}.url", f"must be an https URL on {ORCID_LOOKUP_HOST}")
        elif url != ORCID_LOOKUP_URL:
            self.add("ORCID_LOOKUP_BAD_REQUEST", f"{path}.url", "must equal the single documented request URL")
        params = request.get("params")
        if not isinstance(params, dict):
            self.add("MISSING_FIELD" if params is None else "WRONG_TYPE", f"{path}.params", "needs the query parameters")
        else:
            for name in sorted(set(map(str, params)) - set(ORCID_LOOKUP_PARAMS)):
                self.add("ORCID_LOOKUP_BAD_QUERY", f"{path}.params.{name}", "not an allowed query parameter: only q, rows and fl")
            q = params.get("q")
            if q != ORCID_LOOKUP_PARAMS["q"]:
                code = "ORCID_LOOKUP_OTHER_ID" if isinstance(q, str) and re.fullmatch(r"orcid:\d{4}-\d{4}-\d{4}-\d{3}[\dX]", q) else "ORCID_LOOKUP_BAD_QUERY"
                self.add(code, f"{path}.params.q", f"must be exactly {ORCID_LOOKUP_PARAMS['q']}: an exact orcid-field query, no name or affiliation search")
            if params.get("rows") != "1" or type(params.get("rows")) is not str:
                self.add("ORCID_LOOKUP_ROWS", f"{path}.params.rows", 'must be the string "1"')
            if params.get("fl") != ORCID_LOOKUP_PARAMS["fl"]:
                self.add("ORCID_LOOKUP_EXTRA_FIELDS", f"{path}.params.fl", f"must be exactly {ORCID_LOOKUP_PARAMS['fl']}")
        headers = request.get("headers")
        if not isinstance(headers, dict):
            self.add("MISSING_FIELD" if headers is None else "WRONG_TYPE", f"{path}.headers", "needs the request headers")
        else:
            for name in headers:
                if ORCID_LOOKUP_CREDENTIAL_WORDS.search(str(name)):
                    self.add("ORCID_LOOKUP_CREDENTIALS", f"{path}.headers.{name}", "no credential, cookie or token header is allowed")
            if headers != ORCID_LOOKUP_HEADERS and not any(ORCID_LOOKUP_CREDENTIAL_WORDS.search(str(name)) for name in headers):
                self.add("ORCID_LOOKUP_BAD_REQUEST", f"{path}.headers", "must be exactly Accept text/csv, Accept-Encoding identity and the generic User-Agent")
        for name in sorted(set(map(str, request)) - {"method", "host", "port", "path", "url", "params", "headers", "encoding_choice"}):
            self.add("ORCID_LOOKUP_CREDENTIALS" if ORCID_LOOKUP_CREDENTIAL_WORDS.search(name) else "ORCID_LOOKUP_UNKNOWN_KEY", f"{path}.{name}", "not a field of the exact request")
        if not _nonblank(request.get("encoding_choice")):
            self.add("MISSING_FIELD", f"{path}.encoding_choice", "must state the encoding choice for ':' and ','")

    def check_orcid_lookup_bounds(self, bounds: Any, path: str) -> None:
        if not isinstance(bounds, dict):
            self.add("MISSING_FIELD" if bounds is None else "WRONG_TYPE", path, "needs the numeric bounds")
            return
        attempts = bounds.get("max_get_attempts")
        if type(attempts) is not int or attempts <= 0:
            self.add("API_BATCH_BOUND_MISSING", f"{path}.max_get_attempts", "needs the positive integer 1")
        elif attempts != 1:
            self.add("ORCID_LOOKUP_SECOND_REQUEST", f"{path}.max_get_attempts", "exactly one GET attempt is authorized")
        size = bounds.get("max_body_bytes")
        if type(size) is not int or size <= 0:
            self.add("API_BATCH_BOUND_MISSING", f"{path}.max_body_bytes", "needs a positive integer")
        elif size > ORCID_LOOKUP_MAX_BODY_BYTES:
            self.add("ORCID_LOOKUP_OVER_CEILING", f"{path}.max_body_bytes", f"{size} exceeds the ceiling {ORCID_LOOKUP_MAX_BODY_BYTES}")
        for name in ("connect_timeout_seconds", "read_timeout_seconds"):
            value = bounds.get(name)
            if type(value) not in (int, float) or not (0 < value <= API_MAX_TIMEOUT_SECONDS):
                self.add("API_BATCH_BOUND_MISSING", f"{path}.{name}", f"needs a finite timeout above 0 and at most {API_MAX_TIMEOUT_SECONDS}")
        for name in ("follow_redirects", "pagination", "credentials", "cookies"):
            if bounds.get(name) is not False:
                self.add("ORCID_LOOKUP_CREDENTIALS" if name in ("credentials", "cookies") else "API_BATCH_BOUND_MISSING", f"{path}.{name}", "must be false")
        if bounds.get("retries") != 0 or type(bounds.get("retries")) is not int:
            self.add("API_BATCH_BOUND_MISSING", f"{path}.retries", "must be the integer 0")
        if not _nonblank(bounds.get("unit")):
            self.add("MISSING_FIELD", f"{path}.unit", "must state that the unit is application-level body bytes")

    def check_orcid_lookup_execution(self, execution: Any, path: str) -> None:
        if not isinstance(execution, dict):
            self.add("WRONG_TYPE", path, "must be a mapping")
            return
        for key in sorted(set(map(str, execution)) - ORCID_LOOKUP_EXECUTION_KEYS):
            if not RELEASE_KEY.search(key):
                self.add("ORCID_LOOKUP_UNKNOWN_KEY", f"{path}.{key}", "not a field of a lookup outcome")
        if execution.get("consumed_state") != "CONSUMED":
            self.add("ORCID_LOOKUP_BAD_STATE", f"{path}.consumed_state", "an EXECUTED lookup is CONSUMED: no second lookup is authorized by it")
        for name in ("started_at", "finished_at"):
            value = execution.get(name)
            if not (isinstance(value, str) and UTC_TIME_RE.match(value)):
                self.add("BAD_EVIDENCE", f"{path}.{name}", "must be a UTC YYYY-MM-DDTHH:MM:SSZ string")
        for name in ("script_sha256", "transport_sha256", "requests_jsonl_sha256"):
            value = execution.get(name)
            if not (isinstance(value, str) and SHA256_RE.match(value)):
                self.add("MALFORMED_INTEGRITY", f"{path}.{name}", "needs 64 lowercase hex characters")
        if execution.get("outcome") not in ORCID_LOOKUP_OUTCOMES:
            self.add("ORCID_LOOKUP_BAD_STATE", f"{path}.outcome", f"must be one of {list(ORCID_LOOKUP_OUTCOMES)}")
        attempts, size = execution.get("get_attempts"), execution.get("body_bytes")
        if type(attempts) is not int or attempts != 1:
            self.add("ORCID_LOOKUP_SECOND_REQUEST", f"{path}.get_attempts", "an executed lookup made exactly one GET attempt")
        if type(size) is not int or size < 0:
            self.add("API_BATCH_BOUND_MISSING", f"{path}.body_bytes", "needs a non-negative integer")
        elif size > ORCID_LOOKUP_MAX_BODY_BYTES:
            self.add("ORCID_LOOKUP_OVER_CEILING", f"{path}.body_bytes", "exceeds the body ceiling")
        if not _nonblank(execution.get("body_bytes_unit")):
            self.add("MISSING_FIELD", f"{path}.body_bytes_unit", "must state that the unit is application-level body bytes")
        for name in ("raw_body_sha256",):
            if name in execution and not (isinstance(execution[name], str) and SHA256_RE.match(execution[name])):
                self.add("MALFORMED_INTEGRITY", f"{path}.{name}", "needs 64 lowercase hex characters")
        if "raw_body_byte_length" in execution and (type(execution["raw_body_byte_length"]) is not int or execution["raw_body_byte_length"] != size):
            self.add("ORCID_LOOKUP_BAD_STATE", f"{path}.raw_body_byte_length", "must equal body_bytes for an OK_RECORDED body")
        if "http_status" in execution and (type(execution["http_status"]) is not int or not 100 <= execution["http_status"] <= 599):
            self.add("ORCID_LOOKUP_BAD_STATE", f"{path}.http_status", "must be an integer HTTP status")
        if "content_type" in execution and not _nonblank(execution["content_type"]):
            self.add("ORCID_LOOKUP_BAD_STATE", f"{path}.content_type", "must be a nonblank string")
        if "format_observed" in execution:
            observed = execution["format_observed"]
            if not (isinstance(observed, dict) and set(observed) == {"header_row_present", "column_count", "data_rows"}
                    and type(observed.get("header_row_present")) is bool and type(observed.get("column_count")) is int
                    and type(observed.get("data_rows")) is int):
                self.add("ORCID_LOOKUP_BAD_STATE", f"{path}.format_observed", "needs header_row_present (bool), column_count and data_rows (int)")

    def check_readiness_declarations(self) -> None:
        computed = compute_readiness(self.doc)
        datasets = self.doc.get("datasets")
        if not isinstance(datasets, dict):
            return
        for source, entry in datasets.items():
            declared = _get(entry, "acquisition_readiness.declared")
            if declared is None or source not in computed:
                continue
            if declared not in ("READY", "BLOCKED"):
                self.add("BAD_STATUS", f"datasets.{source}.acquisition_readiness.declared", "READY or BLOCKED")
            elif declared != computed[source].state:
                self.add(
                    "READINESS_CONTRADICTION",
                    f"datasets.{source}.acquisition_readiness.declared",
                    f"declared {declared}, but the manifest facts compute {computed[source].state}",
                )


def _canonical_json(value: Any) -> str:
    """A type-exact canonical form: 5 and 5.0 differ, so a bound must keep its recorded number type."""
    try:
        return json.dumps(value, sort_keys=True, separators=(",", ":"), ensure_ascii=True)
    except (TypeError, ValueError):
        return f"<unserializable {type(value).__name__}>"


def _nonblank(value: Any) -> bool:
    return isinstance(value, str) and bool(value.strip())


def _malformed(identifier: str, detail: str) -> Blocker:
    return Blocker("MALFORMED", identifier, detail, "Repair the manifest.")


def _prerequisite_blockers(items: Iterable[Any], kind: str) -> list[Blocker]:
    blockers = []
    for item in items:
        if not isinstance(item, dict):
            blockers.append(_malformed(kind, "A prerequisite is not a mapping."))
        elif item.get("status") != "SATISFIED":
            detail = str(item.get("statement", "open prerequisite"))
            step = str(item.get("next_step", "No next step recorded."))
            blockers.append(Blocker(kind, str(item.get("id", "(no id)")), detail, f"{step} Owner: {item.get('owner')}."))
    return blockers


def _field_blockers(owner: dict, table: dict) -> list[Blocker]:
    """A required field blocks unless its own status clears it."""
    blockers = []
    for dotted, cleared in table.items():
        node = _get(owner, dotted)
        status = _status(node)
        if status not in cleared:
            step = str(node.get("next_step", "Record it.")) if isinstance(node, dict) else "Record it."
            blockers.append(Blocker("UNCLEARED_FIELD", dotted, f"Status is {status}.", step))
    return blockers


def _item_blockers(
    items: Any,
    kind: str,
    name_key: str,
    listing: str,
    cleared: set[str],
    special: Optional[tuple[str, Callable[[Any], list[str]]]] = None,
) -> list[Blocker]:
    """Blockers for a list of status items. `special` is one narrow status and its own checker.

    An item carrying the special status is cleared only when its checker finds no problem, so the
    status can never clear anything by being listed in `cleared`.
    """
    if not isinstance(items, list) or not items:
        return [Blocker(kind, listing, "Nothing is listed.", "List it.")]
    blockers = []
    for item in items:
        status = _status(item)
        if special is not None and status == special[0]:
            problems = special[1](item)
            if problems:
                name = str(item.get(name_key)) if isinstance(item, dict) else "(malformed)"
                blockers.append(Blocker(kind, name, f"Status {status} is not acceptable here: " + "; ".join(problems[:4]), "Repair the record or leave the item blocked."))
            continue
        if status not in cleared:
            name = str(item.get(name_key)) if isinstance(item, dict) else "(malformed)"
            step = str(item.get("next_step", "Record evidence.")) if isinstance(item, dict) else "Repair it."
            blockers.append(Blocker(kind, name, f"Status is {status}.", step))
    return blockers


def _route_blockers(route: dict, doc: Any = None, source: Any = None, mode: Any = None) -> list[Blocker]:
    """Route blockers. Without doc, source, and mode the two narrow statuses cannot be checked, so they block."""
    prerequisites = route.get("prerequisites")
    if isinstance(prerequisites, list):
        blockers = _prerequisite_blockers(prerequisites, "ROUTE_PREREQUISITE")
    else:
        blockers = [_malformed("prerequisites", "Route prerequisites are not a list.")]
    if "acquisition_destination" in route and _status(route["acquisition_destination"]) != "DECIDED":
        node = route["acquisition_destination"]
        step = str(node.get("next_step", "Decide it.")) if isinstance(node, dict) else "Repair it."
        blockers.append(Blocker("UNCLEARED_FIELD", "acquisition_destination", f"Status is {_status(node)}.", step))
    if route.get("status") != "APPROVED":
        step = str(route.get("next_step", "Record an approval."))
        blockers.append(Blocker("ROUTE_NOT_APPROVED", "status", f"Route status is {route.get('status')}.", step))
    blockers += _item_blockers(
        route.get("required_acquisition_evidence"),
        "UNVERIFIED_EVIDENCE",
        "item",
        "required_acquisition_evidence",
        ACQUISITION_CLEARED,
        (PROJECT_RISK_STATUS, lambda item: rate_decision_problems(doc, source, mode, route, item)),
    )
    blockers += _item_blockers(
        route.get("distribution_routes"),
        "UNRESOLVED_ROUTE",
        "route_id",
        "distribution_routes",
        EVIDENCE_CLEARED,
        (HTTP_METADATA_STATUS, lambda item: http_metadata_problems(doc, source, mode, route, item)),
    )
    blockers += _field_blockers(route, ROUTE_READINESS_FIELDS)
    retrieval = _mapping(route.get("retrieval"))
    script = retrieval.get("script")
    if _status(retrieval) == CODE_PRESENT_STATUS:
        step = str(retrieval.get("next_step", "Record an execution authorization."))
        blockers.append(Blocker("NOT_AUTHORIZED", "retrieval", "Downloader code exists, but execution is not authorized.", step))
    elif _status(retrieval) != "IMPLEMENTED":
        step = str(retrieval.get("next_step", "Implement it."))
        blockers.append(Blocker("NOT_IMPLEMENTED", "retrieval", "Acquisition execution is not implemented.", step))
    elif not (
        isinstance(script, str)
        and is_canonical_repo_path(script)
        and script not in DRY_RUN_SCRIPTS
        and is_retrieval_script_name(script)
    ):
        blockers.append(Blocker("NOT_IMPLEMENTED", "retrieval", "The script retrieves nothing.", "Name a real script."))
    return blockers


def _stage_blockers(doc: dict) -> list[Blocker]:
    stage = _mapping(doc.get("stage"))
    blockers = []
    if stage.get("acquisition_execution") != "IMPLEMENTED":
        blockers.append(
            Blocker("STAGE_GATE", "acquisition_execution", "Stage execution is NOT IMPLEMENTED.", "Await a work order.")
        )
    limits = _mapping(stage.get("authorized_limits"))
    for name in ("network_requests", "payload_bytes"):
        value = limits.get(name)
        if type(value) is not int or value <= 0:
            blockers.append(Blocker("STAGE_GATE", name, f"Authorized limit is {value!r}.", "Await an authorized limit."))
    return blockers


def _source_destination_kinds(entry: Any) -> set[str]:
    """Destination kinds of a source's planned routes. A route with none declared uses S3."""
    routes = _mapping(entry.get("planned_acquisition_routes")) if isinstance(entry, dict) else {}
    kinds = {
        destination_kind(route)
        for route in routes.values()
        if isinstance(route, dict) and route.get("status") != "NOT_PLANNED"
    }
    return kinds or {DEFAULT_DESTINATION_KIND}


def _scope_blocker(item: dict, problem: str) -> Blocker:
    step = "Record a separate, scoped approval for this source and route. This record is not one."
    return Blocker("SHARED_PREREQUISITE", str(item.get("id", "(no id)")), f"SATISFIED, but outside its scope: {problem}.", step)


def _route_scope_blockers(doc: dict, source: str, mode: str, route: dict) -> list[Blocker]:
    """Scoped shared records that do not cover this route mode or its destination kind."""
    shared = doc.get("shared_prerequisites")
    if not isinstance(shared, list):
        return []
    kind = destination_kind(route)
    blockers = []
    for item in shared:
        if not (isinstance(item, dict) and item.get("status") == "SATISFIED" and source in _strings(item.get("applies_to"))):
            continue
        problem = scope_problem(item, source, mode, kind)
        if problem and scope_problem(item, source) is None:
            blockers.append(_scope_blocker(item, problem))
    return blockers


def _shared_blockers(doc: dict, source: str, kinds: Optional[set[str]] = None) -> list[Blocker]:
    shared = doc.get("shared_prerequisites")
    if not isinstance(shared, list) or not shared:
        return [_malformed("shared_prerequisites", "Shared prerequisites are not a populated list.")]
    applicable = [item for item in shared if not isinstance(item, dict) or source in _strings(item.get("applies_to"))]
    needed = [
        item
        for item in applicable
        if not isinstance(item, dict)
        or kinds is None
        or "required_for_destination" not in item
        or item["required_for_destination"] in kinds
        or item["required_for_destination"] not in DESTINATION_KINDS
    ]
    blockers = _prerequisite_blockers(needed, "SHARED_PREREQUISITE")
    for item in needed:
        # A SATISFIED record covers only what its scope says. Outside it, the record is an open blocker.
        if isinstance(item, dict) and item.get("status") == "SATISFIED":
            problem = scope_problem(item, source)
            if problem:
                blockers.append(_scope_blocker(item, problem))
    seen = {item.get("id") for item in applicable if isinstance(item, dict) and isinstance(item.get("id"), str)}
    for identifier in REQUIRED_SHARED_PREREQUISITES:
        if identifier not in seen:
            blockers.append(_malformed(identifier, "This required prerequisite does not apply here."))
    return blockers


def _decision_blockers(doc: dict, source: str) -> list[Blocker]:
    """Scan the decision records directly, so removing a route link cannot clear one."""
    decisions = doc.get("human_decisions")
    if not isinstance(decisions, dict):
        return [_malformed("human_decisions", "Decisions are not a mapping.")]
    blockers = []
    for identifier, needed in REQUIRED_DECISIONS.items():
        if source in needed and identifier not in decisions:
            blockers.append(_malformed(identifier, "This required decision is absent."))
    for identifier, decision in decisions.items():
        if not isinstance(decision, dict):
            blockers.append(_malformed(str(identifier), "A decision is not a mapping."))
            continue
        status = _status(decision)
        cleared = status == "DECIDED" or (identifier == SCOPE_DECISION and status == SCOPE_STATUS)
        affected = source in _strings(decision.get("applies_to")) or source in REQUIRED_DECISIONS.get(identifier, ())
        if affected and not cleared:
            step = str(decision.get("next_step", "Record the decision."))
            blockers.append(Blocker("PENDING_DECISION", str(identifier), f"Decision status is {status}.", step))
    return blockers


def _question_blockers(entry: dict) -> list[Blocker]:
    questions = _get(entry, "license_or_reuse_terms.unresolved_questions")
    if not isinstance(questions, list) or not questions:
        return [_malformed("unresolved_questions", "The required question list is absent or empty.")]
    blockers = []
    for question in questions:
        status = _status(question)
        if status != "DECIDED":
            text = str(question.get("question")) if isinstance(question, dict) else "(malformed)"
            step = str(question.get("next_step", "Resolve it.")) if isinstance(question, dict) else "Repair it."
            blockers.append(Blocker("LICENSE_QUESTION", str(status), text, step))
    return blockers


def _evaluate_source(doc: dict, source: str, entry: Any) -> SourceReadiness:
    if not isinstance(entry, dict):
        return SourceReadiness("BLOCKED", [_malformed(source, "The dataset entry is not a mapping.")])
    blockers = _stage_blockers(doc) + _shared_blockers(doc, source, _source_destination_kinds(entry)) + _decision_blockers(doc, source)
    prerequisites = entry.get("prerequisites")
    if isinstance(prerequisites, list):
        blockers += _prerequisite_blockers(prerequisites, "SOURCE_PREREQUISITE")
    else:
        blockers.append(_malformed("prerequisites", "Source prerequisites are not a list."))
    blockers += _question_blockers(entry) + _field_blockers(entry, DATASET_READINESS_FIELDS)
    routes = _mapping(entry.get("planned_acquisition_routes"))
    modes: dict[str, str] = {}
    route_blockers: list[Blocker] = []
    for mode in MODES:
        route = routes.get(mode)
        if not isinstance(route, dict):
            modes[mode] = "BLOCKED"
            route_blockers.append(_malformed(f"{mode}/route", "The route is missing or not a mapping."))
        elif route.get("status") == "NOT_PLANNED":
            modes[mode] = "NOT_PLANNED"
        else:
            found = _route_blockers(route, doc, source, mode) + _route_scope_blockers(doc, source, mode, route)
            modes[mode] = "BLOCKED" if found or blockers else "READY"
            route_blockers += [
                Blocker(item.kind, f"{mode}/{item.identifier}", item.detail, item.next_step) for item in found
            ]
    if "READY" not in modes.values():
        blockers = blockers + route_blockers
    if all(state == "NOT_PLANNED" for state in modes.values()):
        blockers.append(Blocker("NO_ACTIVE_ROUTE", source, "No route is planned.", "Plan a route."))
    return SourceReadiness("READY" if not blockers else "BLOCKED", blockers, modes, route_blockers)


def compute_readiness(doc: Any) -> dict[str, SourceReadiness]:
    """Compute readiness per source from manifest facts. Declared values are ignored.

    A source is READY only when no stage, shared, decision, license, or field blocker
    exists and at least one planned route has no blockers. Anything unknown, pending,
    absent, or malformed blocks. Decisions are scanned directly, not through links.
    """
    datasets = doc.get("datasets") if isinstance(doc, dict) else None
    if not isinstance(datasets, dict):
        return {}
    return {str(source): _evaluate_source(doc, str(source), entry) for source, entry in datasets.items()}


def compute_batch_readiness(doc: Any, issues: Iterable[Issue] = ()) -> list[BatchReadiness]:
    """Phase 4K (4K-VAL-DSE-5): the validator-side blockers of each orcid-works-anchor entry, reported beside source readiness.

    A DRAFT entry, an EXECUTED (CONSUMED) entry (4K-POST-DSE-8), an entry whose open documentation items are OPEN without a
    recorded read or human ruling (the order's issuance_rule), and an entry that fails its structural rules are NOT_EXECUTABLE.
    With none of these the state is
    NO_VALIDATOR_BLOCKER, which is not authorization: the capture's own gates and the human decide. Source readiness and the exit
    code are computed exactly as before."""
    batches = doc.get(API_BATCH_KEY) if isinstance(doc, dict) else None
    found = list(issues)
    records: list[BatchReadiness] = []
    for index, batch in enumerate(batches if isinstance(batches, list) else ()):
        if not (isinstance(batch, dict) and batch.get("batch_kind") == OA_BATCH_KIND):
            continue
        prefix = f"{API_BATCH_KEY}[{index}]"
        identifier = str(batch.get("id"))
        state = batch.get("batch_state")
        blockers: list[Blocker] = []
        if any(issue.path == prefix or issue.path.startswith(prefix + ".") or issue.code.startswith("ORCID_ANCHOR_") for issue in found):
            blockers.append(Blocker("STRUCTURAL", identifier, "The entry, or the order or decision it binds, fails structural validation.",
                                    "Correct it under a reviewed order; the structural issues are listed above."))
        if state == "EXECUTED":
            # 4K-POST-DSE-8: the one execution is used. Never executable again: no second run, resume, retry or continuation.
            blockers.append(Blocker("CONSUMED", identifier, "batch_state is EXECUTED and the execution is CONSUMED: the one execution is used.",
                                    "Nothing: a consumed batch is never run again. Any further ORCID request needs a new human order and a new batch."))
        elif state != "ISSUED":
            blockers.append(Blocker("NOT_ISSUED", identifier, f"batch_state is {state}. Only the human issues the order; a DRAFT batch is never executable.",
                                    "The human issues the order; an authorized manifest update then sets this entry ISSUED with its issuance block and re-pins the order."))
        items = _mapping(batch.get("open_documentation_items"))
        listed = items.get("items")
        names = ", ".join(map(str, listed)) if isinstance(listed, list) and listed else "the open documentation items"
        resolved = items.get("items_state") in ("DOCUMENTED", "HUMAN_RULING") and isinstance(items.get("resolution"), dict)
        if not resolved:
            blockers.append(Blocker("OPEN_DOCUMENTATION_ITEMS", "open_documentation_items",
                                    f"{names}: items_state is {items.get('items_state')}, with no recorded documentation read or human ruling (the order's issuance_rule).",
                                    "Record the K-3f official reads, or the human rules to proceed without them, as with 4I D-10. No waiver is recorded here."))
        records.append(BatchReadiness(identifier, str(state), "NOT_EXECUTABLE" if blockers else "NO_VALIDATOR_BLOCKER", blockers))
    return records


def compute_venue_year_readiness(doc: Any, issues: Iterable[Issue] = ()) -> list[VenueYearReadiness]:
    """U4 A2: the validator-side blockers of each openalex-venue-year entry, per stage, reported beside source readiness.

    Stage R is NOT_EXECUTABLE while any blocker other than PIN_NOT_CONFIRMED exists, and once the pin is CONFIRMED (the
    confirmation names the completed Stage R report, so Stage R is consumed); Stage F while any blocker exists. A DRAFT
    entry (NOT_ISSUED), an EXECUTED entry in either execution form (CONSUMED: work order 5A-DSE-A2-R5, D12 BD-4; the
    completed form, work order 5A-DSE-B2-REGISTER), an unset retention date,
    documentation items that are neither all DOCUMENTED nor ruled by the human, and a structural failure all block both
    stages; an unconfirmed source pin blocks Stage F only. NO_VALIDATOR_BLOCKER is not authorization: the capture's own gates
    and the human decide. Source readiness and the exit code are unchanged."""
    batches = doc.get(API_BATCH_KEY) if isinstance(doc, dict) else None
    found = list(issues)
    records: list[VenueYearReadiness] = []
    for index, batch in enumerate(batches if isinstance(batches, list) else ()):
        if not (isinstance(batch, dict) and batch.get("batch_kind") == OVY_BATCH_KIND):
            continue
        prefix = f"{API_BATCH_KEY}[{index}]"
        identifier = str(batch.get("id"))
        state = batch.get("batch_state")
        blockers: list[Blocker] = []
        if any(issue.path == prefix or issue.path.startswith(prefix + ".") or issue.code.startswith(("OPENALEX_VENUE_YEAR_", "PRIVATE_DERIVED_"))
               or issue.path.startswith(PRIVATE_DERIVED_KEY) for issue in found):
            blockers.append(Blocker("STRUCTURAL", identifier, "The entry, or the order, policy or private artifact it binds, fails structural validation.",
                                    "Correct it under a reviewed order; the structural issues are listed above."))
        if state == "EXECUTED":
            # Work order 5A-DSE-A2-R5 (BD-4): the batch ran and is consumed; neither stage runs again. Work order
            # 5A-DSE-B2-REGISTER: the reason names the execution form.
            how = ("Stage R and Stage F each ran once and completed, and the finalizer published the private outputs." if ovy_completed(batch)
                   else "Stage R ran once and stopped, so the batch ended without Stage F.")
            blockers.append(Blocker("CONSUMED", identifier, f"batch_state is EXECUTED and the execution is CONSUMED: {how}",
                                    "Nothing: a consumed batch is never run again. Any further OpenAlex request needs a new human order and a new batch with its own issuance record."))
        elif state != "ISSUED":
            blockers.append(Blocker("NOT_ISSUED", identifier, f"batch_state is {state}. Only the human issues the order; a DRAFT batch is never executable.",
                                    "After an official code-reviewer APPROVE the human issues the order; a reviewed manifest update then sets this entry ISSUED with its issuance block and re-pins the order."))
        if _mapping(batch.get("retention")).get("until") == OVY_UNSET or not isinstance(_mapping(batch.get("retention")).get("until"), str):
            blockers.append(Blocker("RETENTION_NOT_SET", "retention.until", "The human has not set the private retention date for this batch.",
                                    "The human sets the date in the issued order (record 80 section 3 text, item 3)."))
        items = _mapping(batch.get("open_documentation_items"))
        if items.get("items_state") not in ("DOCUMENTED", "HUMAN_RULING"):
            states = items.get("item_states")
            open_items = [key for key, value in states.items() if value != "DOCUMENTED"] if isinstance(states, dict) else ["unknown"]
            blockers.append(Blocker("OPEN_DOCUMENTATION_ITEMS", "open_documentation_items",
                                    f"{', '.join(map(str, open_items)) or 'none'} not DOCUMENTED, and no human ruling is recorded (items_state {items.get('items_state')}).",
                                    "The human rules to proceed under the capture's guards, or authorizes a further documentation read. No waiver is recorded here."))
        if _mapping(batch.get("source_pin")).get("state") != "CONFIRMED":
            blockers.append(Blocker("PIN_NOT_CONFIRMED", "source_pin", "Stage F only: the human has not confirmed the pinned source IDs and the Stage F plan in writing.",
                                    "After Stage R, the human writes the pin confirmation and a reviewed change records it as source_pin CONFIRMED."))
        stage_r_consumed = _mapping(batch.get("source_pin")).get("state") == "CONFIRMED"
        stage_r = "NOT_EXECUTABLE" if stage_r_consumed or any(b.kind != "PIN_NOT_CONFIRMED" for b in blockers) else "NO_VALIDATOR_BLOCKER"
        stage_f = "NOT_EXECUTABLE" if blockers else "NO_VALIDATOR_BLOCKER"
        records.append(VenueYearReadiness(identifier, str(state), "NOT_EXECUTABLE" if blockers else "NO_VALIDATOR_BLOCKER", stage_r, stage_f, blockers))
    return records


def validate_document(
    doc: Any,
    samples: Optional[dict[str, bytes]] = None,
    path_exists: Optional[Callable[[str], bool]] = None,
) -> ValidationResult:
    """Validate a parsed manifest. Tests pass in-memory samples and path checks."""
    if not isinstance(doc, dict):
        return ValidationResult([Issue("MISSING_FIELD", "", "the manifest must be a mapping")], {})
    checker = _Checker(
        doc,
        load_sample_tree() if samples is None else samples,
        path_exists or default_path_exists,
    )
    try:
        checker.run()
        readiness = compute_readiness(doc)
        batch_readiness = compute_batch_readiness(doc, checker.issues)
        venue_year_readiness = compute_venue_year_readiness(doc, checker.issues)
    except (AttributeError, IndexError, KeyError, RecursionError, TypeError, ValueError) as exc:
        # A safety net only. Typed checks above are the real rules.
        checker.add("INTERNAL_VALIDATION_ERROR", "manifest", f"{type(exc).__name__}: {exc}")
        readiness = {}
        batch_readiness = []
        venue_year_readiness = []
    return ValidationResult(checker.issues, readiness, _stage_summary(doc), batch_readiness, venue_year_readiness,
                            checker.notes)


def _stage_summary(doc: dict) -> str:
    stage = _mapping(doc.get("stage"))
    limits = _mapping(stage.get("authorized_limits"))
    return (
        f"stage.acquisition_execution={stage.get('acquisition_execution')} "
        f"authorized network_requests={limits.get('network_requests')} payload_bytes={limits.get('payload_bytes')}"
    )


def validate_text(
    text: str,
    samples: Optional[dict[str, bytes]] = None,
    path_exists: Optional[Callable[[str], bool]] = None,
) -> ValidationResult:
    """Parse and validate manifest text. A duplicate key is a structural failure."""
    try:
        doc = load_yaml_strict(text)
    except DuplicateKeyError as exc:
        return ValidationResult([Issue("DUPLICATE_KEY", "manifest", str(exc))], {})
    except yaml.YAMLError as exc:
        return ValidationResult([Issue("YAML_ERROR", "manifest", str(exc))], {})
    return validate_document(doc, samples, path_exists)


def report(result: ValidationResult, stream: Any = None) -> None:
    out = stream or sys.stdout
    print(f"STRUCTURAL VALIDITY: {'PASS' if result.structural_pass else 'FAIL'}", file=out)
    for issue in result.issues:
        print(f"  {issue}", file=out)
    for note in result.notes:
        print(f"  NOTE {note}", file=out)
    if result.structural_pass:
        print(f"ASSIGNMENT FIELDS: {len(SPEC_FIELD_PATHS)} of {len(SPEC_FIELD_PATHS)} present per source", file=out)
    else:
        print("ASSIGNMENT FIELDS: NOT CONFIRMED, structural validation failed", file=out)
    print("ACQUISITION READINESS (computed, separate from structural validity):", file=out)
    if not result.readiness:
        print("  NOT EVALUATED", file=out)
    for source, item in result.readiness.items():
        modes = ", ".join(f"{mode}={state}" for mode, state in item.modes.items())
        print(f"  {source}: {item.state} ({len(item.blockers)} blockers; {modes})", file=out)
        for blocker in item.blockers:
            print(f"    - {blocker}", file=out)
        for blocker in item.route_blockers:
            if blocker not in item.blockers:
                print(f"    - (other mode, does not gate this source) {blocker}", file=out)
    if result.batch_readiness:
        # Phase 4K: printed only when an orcid-works-anchor entry exists, so every other manifest reports exactly as before.
        print("ORCID ANCHOR BATCH EXECUTABILITY (computed, separate from structural validity and source readiness; never authorization):", file=out)
        for record in result.batch_readiness:
            print(f"  {record.batch_id}: {record.state} ({len(record.blockers)} blockers; batch_state={record.batch_state})", file=out)
            for blocker in record.blockers:
                print(f"    - {blocker}", file=out)
    if result.venue_year_readiness:
        # U4 A2: printed only when an openalex-venue-year entry exists, so every other manifest reports exactly as before.
        print("OPENALEX VENUE-YEAR BATCH EXECUTABILITY (computed, separate from structural validity and source readiness; never authorization):", file=out)
        for record in result.venue_year_readiness:
            print(f"  {record.batch_id}: {record.state} ({len(record.blockers)} blockers; batch_state={record.batch_state}; "
                  f"stage_r={record.stage_r}; stage_f={record.stage_f})", file=out)
            for blocker in record.blockers:
                print(f"    - {blocker}", file=out)
    summary = result.stage_summary or "stage state not readable"
    print(f"STAGE RECORD: {summary}. This validator never executes or downloads anything, and READY is not authorization.", file=out)
    print(f"EXIT CODE: {result.exit_code}", file=out)


def main(argv: Optional[list[str]] = None) -> int:
    parser = argparse.ArgumentParser(
        description="Validate the dataset manifest offline.",
        epilog="Exit codes: 0 structural PASS and all four sources READY; 1 structural FAIL; 2 usage or unreadable manifest; "
        "3 structural PASS and at least one source BLOCKED, which is not a validation failure.",
    )
    parser.add_argument("manifest", nargs="?", type=Path, default=DEFAULT_MANIFEST)
    args = parser.parse_args(argv)
    try:
        text = args.manifest.read_text(encoding="utf-8")
    except (OSError, UnicodeDecodeError) as exc:
        print(f"ERROR: cannot read manifest: {exc}", file=sys.stderr)
        return EXIT_USAGE
    result = validate_text(text)
    report(result)
    return result.exit_code


if __name__ == "__main__":
    sys.exit(main())
