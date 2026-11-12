"""U4 option A2 (work order 5A-DSE-9): the only two states the tracked openalex-venue-year files may be in, and copies of each.

The tracked order file and the venue-year section of the tracked manifest (from its "U4 option A2" comment to the entry's note
line) are either
  DRAFT:  the reviewed DRAFT order (sha256 DRAFT_ORDER_SHA256) and the reviewed DRAFT section (DRAFT_SECTION_SHA256), or
  ISSUED: exactly the reviewed issuance change, the 5A-DSE-8 templates (order ISSUED_ORDER_TEMPLATE_SHA256, manifest section
          ISSUED_SECTION_TEMPLATE_SHA256), filled with the human's issuance record path and sha256 and the issued order's sha256,
          where that record is a regular repository file under docs/agent-runs/ with that sha256.
or, since work order 5A-DSE-A2-R5 (human order record 358, D12 BD-4),
  EXECUTED: the ISSUED order unchanged (an executed order stays ISSUED) and the ISSUED section with exactly the reviewed
          executed change (EXECUTED_SECTION_PAIRS, pinned by EXECUTED_CHANGE_SHA256): batch_state EXECUTED, the execution
          record of b1's consumed Stage R, the EXECUTED note and the matching comment lines.
classify() accepts exactly those three and raises StateError for anything else. The text outside the venue-year section is
not compared here; the orchestrator compares whole files by sha256 at issuance.

draft_files() and issued_files() derive, from whichever state is tracked, copies of the DRAFT files and of the ISSUED files
filled with a test-only stand-in record (STAND_IN_RECORD_PATH, which does not exist). DRAFT-only and ISSUED-only behaviour is
tested on those copies, never on the tracked files. Copies are validated through overlay(), which serves the copies at their
paths to the validator's two file readers and leaves every other path to the real readers. Nothing here writes a file.

The replacement pairs below are the reviewed issuance change (5A-DSE-8 build_issuance.py); test_the_embedded_change_is_the
reviewed_template checks them against the template hashes, so they cannot drift from the reviewed templates unnoticed.
"""
from __future__ import annotations

import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import contextlib
import hashlib
import json
import re
from dataclasses import dataclass
from typing import Callable, Optional
from unittest import mock

import dataset_test_support as support

import validate_manifest as vm  # noqa: E402
import build_openalex_venue_year_issuance as b2_builder  # noqa: E402  (work order 5A-DSE-A2-B2P: batch b2's package)

# Batch b1's own values (work order 5A-DSE-A2-R1): the scripts and the validator no longer code any batch, so the tracked b1
# entry's ids and paths are test fixture values here, checked against the derivation rules in test_openalex_venue_year.py.
B1_BATCH_ID = "openalex-venue-year-2026-11-08-b1"
B1_ORDER_ID = "openalex-venue-year-2026-11-08"
ORDER_PATH = "datasets/acquisition-orders/openalex-venue-year-2026-11-08.yaml"
B1_CACHE_DIR = "datasets/cache/openalex/openalex-venue-year-2026-11-08-b1/"
P, H, O = "HUMAN_ISSUANCE_RECORD_PATH", "HUMAN_ISSUANCE_RECORD_SHA256", "ISSUED_ORDER_SHA256"

DRAFT_ORDER_SHA256 = "dda08b497e11f583805cafe72c4e5b78cfb667fd733169c588df929390ab2ddf"
ISSUED_ORDER_TEMPLATE_SHA256 = "ed30283209dc42b4d69b9afc259d9a7427b236a53f81e80cba6d52003c079486"
DRAFT_SECTION_SHA256 = "9e69f1f5cdea61315bacbb07baec9ff438efe3f83e0e02a46afce8d87195515d"
ISSUED_SECTION_TEMPLATE_SHA256 = "7a7035b63a2d714843767a6dde3c79ddfdc52761b9d7ddf638b124adc75783b0"

SECTION_START = ("  # U4 option A2 (work order docs/agent-runs/phase-05/phase-5a/94-dataset-a2-preparation-order.txt under human order\n")
SECTION_END_PREFIX = '\n    note: "'

# Test-only stand-in issuance record. The path does not exist; only overlay() serves it.
STAND_IN_RECORD_PATH = "docs/agent-runs/test-stub/venue-year-issuance-stand-in.txt"
STAND_IN_RECORD = b"TEST STAND-IN: not a human issuance record; it authorizes nothing.\n"

ORDER_PAIRS = [
    ("# U4 option A2: DRAFT execution-order record for ONE bounded OpenAlex venue-year batch (batch kind openalex-venue-year).\n",
     "# U4 option A2: execution-order record for ONE bounded OpenAlex venue-year batch (batch kind openalex-venue-year), ISSUED for Stage R only.\n"),
    ("# STATUS: DRAFT. NOT ISSUED. It authorizes nothing and no request has been made under it. Prepared offline by dataset-engineer\n",
     "# STATUS: ISSUED by the human for Stage R only (lines 15 to 19); Stage F needs a separate human order. Prepared offline by dataset-engineer\n"),
    ("# Only the human issues this order, after an official code-reviewer APPROVE. Issuing it needs, in one reviewed change:\n"
     "#   order_status ISSUED and an issuance block naming the human's issuing order by path and sha256; executor set to human or\n"
     "#   orchestrator (the validator refuses an ISSUED order naming anything else); retention.until set to a date; open_documentation_items ruled (OA-D2 and OA-D7 are still open); then the manifest\n",
     "# Only the human issues this order. The human issued it for Stage R only by the record issuance.human_order names (path and\n"
     "#   sha256), in one reviewed change: order_status ISSUED with that issuance block; executor orchestrator; retention.until\n"
     "#   2026-11-26; open_documentation_items HUMAN_RULING, OA-D2 and OA-D7 ruled by that record (its resolution); then the manifest\n"),
    ("order_status: DRAFT\nexecutor: \"NOT_CHOSEN: the human chooses human or orchestrator at issuance\"\n",
     f"order_status: ISSUED\nissuance:\n  human_order: {{path: {P}, sha256: {H}}}\nexecutor: orchestrator\n"),
    ("  until: NOT_SET_BY_HUMAN\n", "  until: \"2026-11-26\"\n"),
    ("  status: OPEN\n", f"  status: HUMAN_RULING\n  resolution: {{path: {P}, sha256: {H}}}\n"),
]

SECTION_PAIRS = [
    ("  # venue-year batch of the new batch kind openalex-venue-year, registered as DRAFT. Its order\n"
     "  # datasets/acquisition-orders/openalex-venue-year-2026-11-08.yaml is DRAFT and NOT ISSUED; no request has been made or authorized.\n"
     "  # The validator reports it NOT_EXECUTABLE (NOT_ISSUED, RETENTION_NOT_SET, OPEN_DOCUMENTATION_ITEMS; Stage F also\n"
     "  # PIN_NOT_CONFIRMED). It makes no route READY, clears no readiness blocker (OpenAlex stays BLOCKED), and is not counted in\n",
     "  # venue-year batch of the new batch kind openalex-venue-year, registered as DRAFT and then ISSUED by the human for Stage R only. Its order\n"
     "  # datasets/acquisition-orders/openalex-venue-year-2026-11-08.yaml is ISSUED for Stage R only by the record issuance.human_order names.\n"
     "  # The validator reports Stage R NO_VALIDATOR_BLOCKER (not authorization) and Stage F NOT_EXECUTABLE (PIN_NOT_CONFIRMED); Stage F\n"
     "  # also needs a separate human order. It makes no route READY, clears no readiness blocker (OpenAlex stays BLOCKED), and is not counted in\n"),
    ("    batch_state: DRAFT\n"
     f"    order: {{path: datasets/acquisition-orders/openalex-venue-year-2026-11-08.yaml, sha256: {DRAFT_ORDER_SHA256}}}\n",
     "    batch_state: ISSUED\n"
     f"    order: {{path: datasets/acquisition-orders/openalex-venue-year-2026-11-08.yaml, sha256: {O}}}\n"
     "    issuance:\n"
     f"      human_order: {{path: {P}, sha256: {H}}}\n"),
    ("      items_state: OPEN\n    retention: {until: NOT_SET_BY_HUMAN, deletion: \"A separate human-approved step.\"}\n"
     "    cache_dir: datasets/cache/openalex/openalex-venue-year-2026-11-08-b1/\n",
     f"      items_state: HUMAN_RULING\n      resolution: {{path: {P}, sha256: {H}}}\n"
     "    retention: {until: \"2026-11-26\", deletion: \"A separate human-approved step.\"}\n"
     "    cache_dir: datasets/cache/openalex/openalex-venue-year-2026-11-08-b1/\n"),
    ("    note: \"DRAFT: the order is not issued, and no request has been made or authorized. Not executable. Separate from every earlier batch, whose rules are unchanged.\"\n",
     "    note: \"ISSUED by the human: each stage runs at most once, and Stage F needs the confirmed source pin. Separate from every earlier batch, whose rules are unchanged.\"\n"),
]

# Work order 5A-DSE-A2-R5 (D12 BD-4): the reviewed executed change, applied to the ISSUED section. The order file is not
# changed by it. Its values are b1's: the tracked run report (record 218), the Stage R report's sha256 as recorded there and in
# the ignored cache (never read by a test), and the credits by UTC date of the one request (0 accounted, 10 stated by the header).
EXECUTED_SECTION_PAIRS = [
    ("  # venue-year batch of the new batch kind openalex-venue-year, registered as DRAFT and then ISSUED by the human for Stage R only. Its order\n"
     "  # datasets/acquisition-orders/openalex-venue-year-2026-11-08.yaml is ISSUED for Stage R only by the record issuance.human_order names.\n"
     "  # The validator reports Stage R NO_VALIDATOR_BLOCKER (not authorization) and Stage F NOT_EXECUTABLE (PIN_NOT_CONFIRMED); Stage F\n"
     "  # also needs a separate human order. It makes no route READY,",
     "  # venue-year batch of the new batch kind openalex-venue-year, registered as DRAFT, then ISSUED by the human for Stage R only, then\n"
     "  # EXECUTED. Its order datasets/acquisition-orders/openalex-venue-year-2026-11-08.yaml stays ISSUED, by the record issuance.human_order names.\n"
     "  # Stage R ran once and stopped, so the batch ended without Stage F: the entry is EXECUTED and CONSUMED (human order record 358 D12 BD-4,\n"
     "  # work order 360), and the validator reports both stages NOT_EXECUTABLE. It makes no route READY,"),
    ("    batch_state: ISSUED\n", "    batch_state: EXECUTED\n"),
    ("    note: \"ISSUED by the human: each stage runs at most once, and Stage F needs the confirmed source pin. Separate from every earlier batch, whose rules are unchanged.\"\n",
     "    execution:\n"
     "      consumed_state: CONSUMED\n"
     "      run_report: {path: docs/agent-runs/phase-05/phase-5a/218-stage-r-outcome.md, sha256: 8e413473bbfff63156470b4c5fe769d8c762ffa9d52ff100899b22d00dfd4b17}\n"
     "      stage_r:\n"
     "        run_state: STOPPED\n"
     "        ended_by: PROTOCOL_ERROR\n"
     "        get_attempts: 1\n"
     "        credits:\n"
     "          - {utc_date: \"2026-11-09\", accounted: 0, header_stated: 10}\n"
     "        report: {path: datasets/cache/openalex/openalex-venue-year-2026-11-08-b1/stage-r/stage-r-report.json, sha256: 8007143d5b7e9cca1331fdd29a1d132290b813db8b74c8ebe8ed030d151b1ceb}\n"
     "      stage_f: NOT_RUN\n"
     "    note: \"EXECUTED and CONSUMED: Stage R ran once and stopped, so the batch ended without Stage F. No stage of it runs again, and no retry, resume, continuation or second batch is authorized by it. Separate from every earlier batch, whose rules are unchanged.\"\n"),
]
EXECUTED_SECTION_MARKER = "    batch_state: EXECUTED\n"
EXECUTED_CHANGE_SHA256 = "66254d466c84ea13d3f3e8edb5862fb5de4b216db81c85bfddfe7fe2a8f30bfb"


def executed_change_sha256() -> str:
    """The sha256 of the reviewed executed change: every pair's two sides, in order, each ended by a NUL byte."""
    return hashlib.sha256(b"".join(side.encode("utf-8") + b"\0" for pair in EXECUTED_SECTION_PAIRS for side in pair)).hexdigest()


# The validator report's venue-year entry line and blocker kinds in each state (vm.report over the tracked manifest).
REPORT_ENTRY_LINE = {
    "DRAFT": "  openalex-venue-year-2026-11-08-b1: NOT_EXECUTABLE (4 blockers; batch_state=DRAFT; stage_r=NOT_EXECUTABLE; stage_f=NOT_EXECUTABLE)",
    "ISSUED": "  openalex-venue-year-2026-11-08-b1: NOT_EXECUTABLE (1 blockers; batch_state=ISSUED; stage_r=NO_VALIDATOR_BLOCKER; stage_f=NOT_EXECUTABLE)",
    "EXECUTED": "  openalex-venue-year-2026-11-08-b1: NOT_EXECUTABLE (2 blockers; batch_state=EXECUTED; stage_r=NOT_EXECUTABLE; stage_f=NOT_EXECUTABLE)",
}
REPORT_BLOCKER_KINDS = {
    "DRAFT": ["NOT_ISSUED", "RETENTION_NOT_SET", "OPEN_DOCUMENTATION_ITEMS", "PIN_NOT_CONFIRMED"],
    "ISSUED": ["PIN_NOT_CONFIRMED"],
    "EXECUTED": ["CONSUMED", "PIN_NOT_CONFIRMED"],
}
REPORT_HEADING = ("OPENALEX VENUE-YEAR BATCH EXECUTABILITY (computed, separate from structural validity and source readiness; "
                  "never authorization):")

# Work order 5A-DSE-9 item 2: manifest datasets.openalex unresolved question (line 1530), printed as one OpenAlex readiness blocker
# line. The reviewed 4G and r2 baselines hold the BEFORE line; the tracked manifest gives the AFTER line.
PRIVACY_LINE_BEFORE = ("    - LICENSE_QUESTION UNVERIFIED: The OpenAlex privacy policy is unread because https://openalex.org/privacy returned "
                       "403. Next step: A human reads the page in a browser and records the text.")
PRIVACY_LINE_AFTER = (
    "    - LICENSE_QUESTION UNVERIFIED: The OpenAlex privacy policy is unread by Claude. HISTORY: https://openalex.org/privacy returned "
    "403 in Phase 3A. On 2026-11-09 UTC (work order docs/agent-runs/phase-05/phase-5a/172-dataset-a2-docs-and-stage-r-order.txt, row 16 "
    "of datasets/schemas/openalex-venue-year-documentation-read.md) the one authorized GET returned HTTP 200 with a script-rendered page "
    "shell holding no policy text; its description names a PDF as the canonical version, and that PDF was not fetched. Next step: A "
    "human reads the page in a browser and records the text.")

_RECORD_PATH_RE = re.compile(r"^docs/agent-runs/[A-Za-z0-9_./-]+$")
_SHA256_RE = re.compile(r"^[0-9a-f]{64}$")


class StateError(AssertionError):
    """The tracked files are neither the reviewed DRAFT nor the reviewed issuance change."""


@dataclass(frozen=True)
class State:
    state: str
    draft_order: bytes
    draft_manifest: str
    record: Optional[tuple[str, str]]


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _fill(text: str, values: dict[str, str]) -> str:
    for token, value in values.items():
        text = text.replace(token, value)
    return text


def _apply(text: str, pairs, values: dict[str, str], forward: bool) -> str:
    """Replace each pair's one side by the other, each exactly once; the ISSUED side is filled with values first."""
    for old, new in (pairs if forward else reversed(pairs)):
        filled = _fill(new, values)
        source, target = (old, filled) if forward else (filled, old)
        if text.count(source) != 1:
            raise StateError(f"expected exactly one occurrence, found {text.count(source)}: {source[:70]!r}")
        text = text.replace(source, target)
    return text


def section_bounds(manifest_text: str) -> tuple[int, int]:
    if manifest_text.count(SECTION_START) != 1:
        raise StateError("the manifest does not hold the venue-year section start exactly once")
    start = manifest_text.index(SECTION_START)
    note = manifest_text.find(SECTION_END_PREFIX, start)
    if note < 0:
        raise StateError("the venue-year section has no note line")
    return start, manifest_text.index("\n", note + 1) + 1


_TOKENS = {P: P, H: H, O: O}


def classify(order_bytes: bytes, manifest_text: str, record_sha256: Callable[[str], Optional[str]] = vm.repo_file_sha256) -> State:
    """DRAFT, ISSUED or EXECUTED exactly as reviewed; StateError for anything else."""
    start, end = section_bounds(manifest_text)
    section = manifest_text[start:end]
    name = "ISSUED"
    if EXECUTED_SECTION_MARKER in section:
        # Work order 5A-DSE-A2-R5: the executed change, undone exactly, must leave the reviewed issuance change.
        executed = section
        section = _apply(executed, EXECUTED_SECTION_PAIRS, {}, forward=False)
        if _apply(section, EXECUTED_SECTION_PAIRS, {}, forward=True) != executed:
            raise StateError("the manifest's venue-year section differs from the reviewed executed change")
        name = "EXECUTED"
    if sha(order_bytes) == DRAFT_ORDER_SHA256:
        if name == "EXECUTED":
            raise StateError("an EXECUTED section needs the ISSUED order")
        if sha(section.encode("utf-8")) != DRAFT_SECTION_SHA256:
            raise StateError("the order is the reviewed DRAFT but the manifest's venue-year section is not")
        return State("DRAFT", order_bytes, manifest_text, None)
    try:
        order_text = order_bytes.decode("utf-8")
        human_order = vm.load_yaml_strict(order_text)["issuance"]["human_order"]
        path, digest = human_order["path"], human_order["sha256"]
    except Exception as error:  # noqa: BLE001 - any unreadable order is simply not one of the two states
        raise StateError(f"the order is not the reviewed DRAFT and names no issuance record ({type(error).__name__})") from None
    if not (isinstance(path, str) and _RECORD_PATH_RE.match(path) and vm.is_canonical_repo_path(path)
            and isinstance(digest, str) and _SHA256_RE.match(digest)):
        raise StateError("the issuance record must be a canonical docs/agent-runs/ path with a sha256")
    values = {P: path, H: digest, O: sha(order_bytes)}
    draft_order = _apply(order_text, ORDER_PAIRS, values, forward=False).encode("utf-8")
    if sha(draft_order) != DRAFT_ORDER_SHA256:
        raise StateError("the order is not the reviewed issuance change of the reviewed DRAFT")
    if _apply(draft_order.decode("utf-8"), ORDER_PAIRS, values, forward=True) != order_text:
        raise StateError("the order differs from the filled template")
    draft_section = _apply(section, SECTION_PAIRS, values, forward=False)
    if sha(draft_section.encode("utf-8")) != DRAFT_SECTION_SHA256:
        raise StateError("the manifest's venue-year section is not the reviewed issuance change of the reviewed DRAFT")
    if _apply(draft_section, SECTION_PAIRS, values, forward=True) != section:
        raise StateError("the manifest's venue-year section differs from the filled template")
    if record_sha256(path) != digest:
        raise StateError("the issuance record is absent, not a regular file, or differs from its sha256")
    return State(name, draft_order, manifest_text[:start] + draft_section + manifest_text[end:], (path, digest))


def tracked() -> State:
    return classify((support.REPO_ROOT / ORDER_PATH).read_bytes(), support.manifest_text())


def templates(state: Optional[State] = None) -> tuple[str, str]:
    """The reviewed ISSUED order template and ISSUED section template, rebuilt from the DRAFT files."""
    state = state or tracked()
    start, end = section_bounds(state.draft_manifest)
    return (_apply(state.draft_order.decode("utf-8"), ORDER_PAIRS, _TOKENS, forward=True),
            _apply(state.draft_manifest[start:end], SECTION_PAIRS, _TOKENS, forward=True))


def draft_files(state: Optional[State] = None) -> tuple[bytes, str]:
    """A copy of the DRAFT order and DRAFT manifest, whichever state is tracked."""
    state = state or tracked()
    return state.draft_order, state.draft_manifest


def issued_files(state: Optional[State] = None, record_path: str = STAND_IN_RECORD_PATH,
                 record: bytes = STAND_IN_RECORD) -> tuple[bytes, str, dict[str, bytes]]:
    """A copy of the ISSUED order and manifest, filled with the given record, and the files overlay() must serve."""
    state = state or tracked()
    values = {P: record_path, H: sha(record)}
    order = _apply(state.draft_order.decode("utf-8"), ORDER_PAIRS, values, forward=True).encode("utf-8")
    values[O] = sha(order)
    start, end = section_bounds(state.draft_manifest)
    section = _apply(state.draft_manifest[start:end], SECTION_PAIRS, values, forward=True)
    return order, state.draft_manifest[:start] + section + state.draft_manifest[end:], {ORDER_PATH: order, record_path: record}


@contextlib.contextmanager
def overlay(files: dict[str, bytes]):
    """Serve the given copies at their repository paths to vm.repo_file_sha256 and vm._repo_yaml; every other path is real."""
    real_sha, real_yaml = vm.repo_file_sha256, vm._repo_yaml

    def file_sha(path):
        return sha(files[path]) if isinstance(path, str) and path in files else real_sha(path)

    def repo_yaml(path):
        return vm.load_yaml_strict(files[path].decode("utf-8")) if path in files else real_yaml(path)

    with mock.patch.object(vm, "repo_file_sha256", file_sha), mock.patch.object(vm, "_repo_yaml", repo_yaml):
        yield


def validate_copy(manifest: "str | dict", files: dict[str, bytes]) -> vm.ValidationResult:
    """Validate a manifest copy (text or parsed) with the given file copies served by overlay()."""
    with overlay(files):
        return vm.validate_text(manifest) if isinstance(manifest, str) else vm.validate_document(manifest)


def draft_copy() -> tuple[dict, dict[str, bytes]]:
    order, manifest = draft_files()
    return vm.load_yaml_strict(manifest), {ORDER_PATH: order}


def issued_copy() -> tuple[dict, dict[str, bytes]]:
    _order, manifest, files = issued_files()
    return vm.load_yaml_strict(manifest), files


def executed_files(state: Optional[State] = None, record_path: str = STAND_IN_RECORD_PATH,
                   record: bytes = STAND_IN_RECORD) -> tuple[bytes, str, dict[str, bytes]]:
    """Work order 5A-DSE-A2-R5: the ISSUED copy with the reviewed executed change applied to its section (the order is the
    ISSUED copy, unchanged), and the files overlay() must serve."""
    order, manifest, files = issued_files(state, record_path, record)
    start, end = section_bounds(manifest)
    section = _apply(manifest[start:end], EXECUTED_SECTION_PAIRS, {}, forward=True)
    return order, manifest[:start] + section + manifest[end:], files


def executed_copy() -> tuple[dict, dict[str, bytes]]:
    _order, manifest, files = executed_files()
    return vm.load_yaml_strict(manifest), files


# ----------------------------------------------------------------------------------------------------------------------
# Work order 5A-DSE-A2-B2P (human order record 358 section B): batch b2, registered DRAFT for a PROPOSED UTC issuance date and
# prepared for issuance by datasets/scripts/build_openalex_venue_year_issuance.py. b2's tracked order file and its manifest
# section (from b2_builder.SECTION_START to the end of its note line; b1's section above is separate and untouched) are either
#   DRAFT:  the reviewed DRAFT at the proposed date (B2_DRAFT_ORDER_SHA256, B2_DRAFT_SECTION_SHA256, and LICENSES.md's b2
#           section B2_DRAFT_LICENSES_SECTION_SHA256), or
#   ISSUED: the reviewed issuance change (the builder's pairs, pinned at the proposed date by B2_*_TEMPLATE_SHA256 below),
#           re-derived for the actual UTC issuance date (never before the proposed one) and filled with the human's issuance
#           record (a canonical regular file under docs/agent-runs/ with that sha256), executor and retention date, and the
#           filled order's sha256, or, since work order 5A-DSE-B2-PIN (human order record 521 section 1),
#   CONFIRMED: the ISSUED files with exactly the reviewed source-pin confirmation change applied after b2's completed Stage R
#           (B2_PIN_ORDER_PAIRS, B2_PIN_SECTION_PAIRS): the order's source_pin.state CONFIRMED (so its sha256 changes), and the
#           entry's source_pin CONFIRMED with pinned_source_ids and the human's confirmation record (a canonical regular file
#           under docs/agent-runs/ with that sha256), the re-pinned order sha256 and the matching comment lines. The batch stays
#           ISSUED; the CONFIRMED pin consumes Stage R. Which record and source IDs the tracked b2 confirms is pinned by
#           test_openalex_venue_year_b2, not here, or, since work order 5A-DSE-B2-REGISTER (human order record 521 section 3,
#           record 502 section 2),
#   EXECUTED: the CONFIRMED files with exactly the reviewed close-out change applied (B2_EXECUTED_SECTION_PAIRS, written at
#           the proposed date and re-derived for the issuance date like the issuance pairs, pinned by
#           B2_EXECUTED_CHANGE_SHA256): batch_state EXECUTED, the COMPLETED execution record of b2's two completed stages and
#           its published outputs, the completed note and the matching comment lines. The order is not changed by it.
# b2_classify accepts exactly those four and raises StateError for anything else. The pins here are independent of the
# builder's own (TrackedB2 tests compare both), so the builder cannot drift from the reviewed DRAFT and templates unnoticed.
# ----------------------------------------------------------------------------------------------------------------------
B2_PROPOSED_DATE = "2026-11-10"
B2_PROPOSED_BATCH_ID = "openalex-venue-year-2026-11-10-b2"
B2_PROPOSED_ORDER_ID = "openalex-venue-year-2026-11-10"
B2_PROPOSED_ORDER_PATH = "datasets/acquisition-orders/openalex-venue-year-2026-11-10.yaml"
B2_PROPOSED_CACHE_DIR = "datasets/cache/openalex/openalex-venue-year-2026-11-10-b2/"
B2_DRAFT_ORDER_SHA256 = "bbc5173dffcece187f2580966530c499a5976eeca5ff239fcf8b8923bd8336de"
B2_DRAFT_SECTION_SHA256 = "8c257ab55d1ee23566389c9eb7119143c395cc97e9c0b8b1fe64154f511d9eb0"
B2_DRAFT_LICENSES_SECTION_SHA256 = "f41c62f590a785184f0506052cb68e4a4490cce1d697e7d968d74d641ff4c00a"
B2_ORDER_TEMPLATE_SHA256 = "9e681e9c943a234ec139cf6a1f578f3bd106a9d15ca1c61aef4f983c63eae760"
B2_SECTION_TEMPLATE_SHA256 = "34f3d7da8cd99ce96e61a759ef14c7bf7013ad26b0e9bd5e8d117a59b77fb99e"
B2_LICENSES_TEMPLATE_SECTION_SHA256 = "0b0453c88b8718c88ad26b066733b5aa6c1979e3c3d666c6f88da0e043b90e10"
B2_TOKENS = ("HUMAN_ISSUANCE_RECORD_PATH", "HUMAN_ISSUANCE_RECORD_SHA256", "ISSUED_ORDER_SHA256", "HUMAN_EXECUTOR",
             "HUMAN_RETENTION_UNTIL")

# Test-only stand-in issuance record for b2, distinct from b1's stand-in. The path does not exist; only overlay() serves it.
B2_STAND_IN_RECORD_PATH = "docs/agent-runs/test-stub/venue-year-b2-issuance-stand-in.txt"
B2_STAND_IN_RECORD = b"TEST STAND-IN for batch b2: not a human issuance record; it authorizes nothing.\n"

B2_REPORT_BLOCKER_KINDS = {
    "DRAFT": ["NOT_ISSUED", "RETENTION_NOT_SET", "OPEN_DOCUMENTATION_ITEMS", "PIN_NOT_CONFIRMED"],
    "ISSUED": ["PIN_NOT_CONFIRMED"],
    "CONFIRMED": [],
    "EXECUTED": ["CONSUMED"],
}
B2_RECORD = {  # (batch_state, state, stage_r, stage_f, blocker kinds), as test_openalex_venue_year.record_tuple gives it
    "DRAFT": ("DRAFT", "NOT_EXECUTABLE", "NOT_EXECUTABLE", "NOT_EXECUTABLE", B2_REPORT_BLOCKER_KINDS["DRAFT"]),
    "ISSUED": ("ISSUED", "NOT_EXECUTABLE", "NO_VALIDATOR_BLOCKER", "NOT_EXECUTABLE", B2_REPORT_BLOCKER_KINDS["ISSUED"]),
    # The batch stays ISSUED; the CONFIRMED pin consumes Stage R and clears Stage F's only validator blocker.
    "CONFIRMED": ("ISSUED", "NO_VALIDATOR_BLOCKER", "NOT_EXECUTABLE", "NO_VALIDATOR_BLOCKER", B2_REPORT_BLOCKER_KINDS["CONFIRMED"]),
    # Work order 5A-DSE-B2-REGISTER: both stages ran and completed; the batch is consumed (the pin stays CONFIRMED).
    "EXECUTED": ("EXECUTED", "NOT_EXECUTABLE", "NOT_EXECUTABLE", "NOT_EXECUTABLE", B2_REPORT_BLOCKER_KINDS["EXECUTED"]),
}

# Work order 5A-DSE-B2-PIN (human order record 521 section 1): the reviewed source-pin confirmation change of the ISSUED b2.
# Tokens are filled on both sides: the confirmation record's path and sha256, the pinned source IDs as a YAML flow list, and
# the order's sha256 before and after its one changed line.
B2_PIN_TOKENS = ("PIN_CONFIRMATION_PATH", "PIN_CONFIRMATION_SHA256", "PINNED_SOURCE_IDS", "ORDER_SHA256_BEFORE_PIN",
                 "ORDER_SHA256_AFTER_PIN")
B2_PIN_ORDER_PAIRS = [
    ("  state: PIN_NOT_CONFIRMED\n  candidates: [S4210231368]\n", "  state: CONFIRMED\n  candidates: [S4210231368]\n"),
]
B2_PIN_SECTION_PAIRS = [
    ("  # The validator reports Stage R NO_VALIDATOR_BLOCKER (not authorization) and Stage F NOT_EXECUTABLE (PIN_NOT_CONFIRMED); Stage F\n",
     "  # Stage R ran once and completed; the human then confirmed the pinned source IDs and the Stage F plan in writing, recorded\n"
     "  # in source_pin (CONFIRMED, the confirmation by path and sha256; the order's source_pin.state is CONFIRMED too). Stage R is\n"
     "  # therefore consumed: the validator reports Stage R NOT_EXECUTABLE and Stage F NO_VALIDATOR_BLOCKER (not authorization); Stage F\n"),
    ("sha256: ORDER_SHA256_BEFORE_PIN}\n    issuance:\n", "sha256: ORDER_SHA256_AFTER_PIN}\n    issuance:\n"),
    ("    source_pin: {state: PIN_NOT_CONFIRMED, candidates: [S4210231368]}\n",
     "    source_pin:\n      state: CONFIRMED\n      candidates: [S4210231368]\n      pinned_source_ids: PINNED_SOURCE_IDS\n"
     "      confirmation: {path: PIN_CONFIRMATION_PATH, sha256: PIN_CONFIRMATION_SHA256}\n"),
]
B2_PIN_MARKER = "    source_pin:\n      state: CONFIRMED\n"
_SOURCE_ID_RE = re.compile(r"^S[0-9]+$")

# Test-only stand-in pin confirmation for b2. The path does not exist; only overlay() serves it. It confirms nothing.
B2_STAND_IN_CONFIRMATION_PATH = "docs/agent-runs/test-stub/venue-year-b2-pin-confirmation-stand-in.json"
B2_STAND_IN_CONFIRMATION = b'{"note": "TEST STAND-IN for batch b2: not a human pin confirmation; it confirms nothing."}\n'

# Work order 5A-DSE-B2-REGISTER (human order record 521 section 3; record 502 section 2): the reviewed close-out change of the
# CONFIRMED b2, recording both completed stages and the published outputs in the validator's COMPLETED execution form. The
# order file is not changed by it. Written at the proposed date and re-derived for the issuance date (_b2_pairs). Its values
# are b2's: the tracked run reports (record 520, Stage R; record 528, Stage F and the finalizer), the credits per UTC date as
# accounted by the capture and stated by the headers, the confirmed plan's sha256 (record 522), and the cache files' sha256,
# bytes and lines as the finalizer's batch record and record 528 give them (the ignored cache is never read by a test).
B2_COMPLETED_STAGE_R_REPORT_SHA256 = "b17cc6b1ea4d4650b5c05b216e2351bef6bd71eca380d6b85a1574f0b4f94bf5"
B2_COMPLETED_PLAN_SHA256 = "c4ccc603fe37309e4fd9378a3509f632c4edf2880716805976d7d1ad0be0a50a"
_B2C = B2_PROPOSED_CACHE_DIR
_B2I = B2_PROPOSED_BATCH_ID
B2_EXECUTED_SECTION_PAIRS = [
    ("  # in source_pin (CONFIRMED, the confirmation by path and sha256; the order's source_pin.state is CONFIRMED too). Stage R is\n"
     "  # therefore consumed: the validator reports Stage R NOT_EXECUTABLE and Stage F NO_VALIDATOR_BLOCKER (not authorization); Stage F\n"
     "  # also needs a separate human order. It makes no route READY, clears no readiness blocker (OpenAlex stays BLOCKED), and is not counted in\n"
     "  # stage.authorized_limits. The source-pin candidate is derived from local data only and needs Stage R confirmation.\n",
     "  # in source_pin (CONFIRMED, the confirmation by path and sha256; the order's source_pin.state is CONFIRMED too). Stage F then\n"
     "  # ran once under human order record 521 and completed, and the finalizer published the private outputs, so the entry is\n"
     "  # EXECUTED and CONSUMED in the completed form (work order 5A-DSE-B2-REGISTER; human order record 502 section 2 keeps it\n"
     "  # distinct from b1's stopped form). Its order stays ISSUED, and the validator reports both stages NOT_EXECUTABLE.\n"
     "  # execution.stage_f.publication registers the published records and provenance sidecar (git-ignored; path, sha256, bytes\n"
     "  # and lines), kept until the retention date below; datasets/schemas/api-capture.md states how the local pipeline reads them.\n"
     "  # It makes no route READY, clears no readiness blocker (OpenAlex stays BLOCKED), and is not counted in stage.authorized_limits.\n"),
    ("    batch_state: ISSUED\n", "    batch_state: EXECUTED\n"),
    ("    note: \"ISSUED by the human: each stage runs at most once, and Stage F needs the confirmed source pin. Separate from every earlier batch, whose rules are unchanged.\"\n",
     "    execution:\n"
     "      consumed_state: CONSUMED\n"
     "      run_report: {path: docs/agent-runs/phase-05/phase-5a/528-b2-stage-f-and-finalizer-report.md, sha256: c5f888548d1f7e0c8f7c785f8e61d5ad36794cd1573598f68c6aaae772d79b80}\n"
     "      stage_r:\n"
     "        run_state: COMPLETED\n"
     "        get_attempts: 4\n"
     "        credits:\n"
     "          - {utc_date: \"2026-11-11\", accounted: 22, header_stated: 22}\n"
     f"        report: {{path: {_B2C}stage-r/stage-r-report.json, sha256: {B2_COMPLETED_STAGE_R_REPORT_SHA256}}}\n"
     "        run_report: {path: docs/agent-runs/phase-05/phase-5a/520-b2-stage-r-report.md, sha256: 6af6b7a9d33154746d8a3737669269dbecfe797773ca5f3802b8446ec00dcf03}\n"
     "      stage_f:\n"
     "        run_state: COMPLETED\n"
     "        list_get_attempts: 67\n"
     "        single_get_attempts: 0\n"
     "        credits:\n"
     "          - {utc_date: \"2026-11-11\", accounted: 67, header_stated: 67}\n"
     f"        plan_sha256: {B2_COMPLETED_PLAN_SHA256}\n"
     f"        summary: {{path: {_B2C}stage-f/stage-f-summary.json, sha256: e84361a0fa15d2bd46738455b4d0ed6e4623b684fffc7ffeef111e275a2a5c1e}}\n"
     "        publication:\n"
     "          state: PUBLISHED\n"
     "          policy_version: openalex-venue-year-v1\n"
     "          normalizer_version: openalex-venue-year-minimize-v1\n"
     f"          batch_record: {{path: {_B2C}batch-record.json, sha256: 5ed07eef8d40901289e8152b48647e2c584f663768d785e027203952ea5d92f6}}\n"
     f"          minimized: {{path: {_B2C}{_B2I}.minimized.jsonl, sha256: e510bfc4a7a7c2c6205004a31eb308de1f7f0821251ebd78d4a7ae61e1deaf0d, bytes: 32761464, lines: 5382}}\n"
     f"          provenance: {{path: {_B2C}{_B2I}.provenance.jsonl, sha256: cfa0cdb7fb66eebaf8a1d53473c8e0b2b427118690b57f12f48214ff603edd4b, bytes: 6148027, lines: 5382}}\n"
     "          distinct_records: 5382\n"
     "          membership_sha256: 414fcef6ea228c40a886d59abf813ae4d9015da810aa14112e4b9fb2f30944f1\n"
     "    note: \"EXECUTED and CONSUMED: Stage R and Stage F each ran once and completed, and the finalizer published the private outputs the execution record names. No stage of it runs again, and no retry, resume, continuation or second batch is authorized by it. Separate from every earlier batch, whose rules are unchanged.\"\n"),
]
B2_EXECUTED_MARKER = "    batch_state: EXECUTED\n"
B2_EXECUTED_CHANGE_SHA256 = "6107cf0b8c566f3fa29a0bb2a38fd9990c8909ba8390dc5dce9e886508371644"


def b2_executed_change_sha256() -> str:
    """The sha256 of the reviewed b2 close-out change: every pair's two sides, in order, each ended by a NUL byte."""
    return hashlib.sha256(b"".join(side.encode("utf-8") + b"\0" for pair in B2_EXECUTED_SECTION_PAIRS for side in pair)).hexdigest()


def b2_stand_in_completed_confirmation(batch_id: str, pinned: Optional[list] = None) -> bytes:
    """A test-only stand-in pin confirmation for an EXECUTED b2 copy: it carries the fields the validator binds the completed
    record to (the batch id, the pinned IDs, the Stage R report and plan sha256). It confirms nothing; only overlay() serves it."""
    return (json.dumps({"note": "TEST STAND-IN for batch b2: not a human pin confirmation; it confirms nothing.",
                        "batch_id": batch_id, "pinned_source_ids": list(pinned or ["S4210231368"]),
                        "stage_r_report_sha256": B2_COMPLETED_STAGE_R_REPORT_SHA256,
                        "stage_f_plan_sha256": B2_COMPLETED_PLAN_SHA256}, sort_keys=True) + "\n").encode("utf-8")


def b2_report_entry_line(state: str, batch_id: str) -> str:
    batch_state, readiness, stage_r, stage_f, kinds = B2_RECORD[state]
    return (f"  {batch_id}: {readiness} ({len(kinds)} blockers; batch_state={batch_state}; stage_r={stage_r}; "
            f"stage_f={stage_f})")


def _pin_values(confirmation_path: str, confirmation_sha256: str, pinned: list, before: str, after: str) -> dict[str, str]:
    return dict(zip(B2_PIN_TOKENS, (confirmation_path, confirmation_sha256, "[" + ", ".join(pinned) + "]", before, after)))


def _swap(text: str, pairs, values: dict[str, str], forward: bool) -> str:
    """Replace each pair's one side by the other, each exactly once; both sides are filled with values first."""
    for old, new in (pairs if forward else reversed(pairs)):
        old, new = _fill(old, values), _fill(new, values)
        source, target = (old, new) if forward else (new, old)
        if text.count(source) != 1:
            raise StateError(f"expected exactly one occurrence, found {text.count(source)}: {source[:70]!r}")
        text = text.replace(source, target)
    return text


def _b2_unpin(manifest_text: str, read_file: Callable[[str], Optional[bytes]],
              record_sha256: Callable[[str], Optional[str]]) -> Optional[tuple[str, str, bytes, dict]]:
    """None unless b2's section records the pin CONFIRMED; then the confirmation change undone exactly: (the manifest with
    the ISSUED section, the order path, the ISSUED order bytes, the confirmation values). StateError for anything else."""
    try:
        start, end = b2_builder.manifest_section(manifest_text)
    except b2_builder.Refusal:
        return None  # b2_classify reports it
    section = manifest_text[start:end]
    if B2_PIN_MARKER not in section:
        return None
    try:
        found = _B2_ID_RE.findall(section)
        if len(found) != 1:
            raise StateError("b2's section does not hold exactly one entry id")
        batch_id, date = found[0]
        order_path = b2_builder.identity(date)["order_path"]
        order_bytes = read_file(order_path)
        if order_bytes is None:
            raise StateError("b2's order file is absent")
        entries = [b for b in vm.load_yaml_strict(manifest_text)["api_capture_batches"] if isinstance(b, dict) and b.get("id") == batch_id]
        if len(entries) != 1:
            raise StateError("the manifest does not hold b2's entry exactly once")
        pin = entries[0]["source_pin"]
        path, digest, pinned = pin["confirmation"]["path"], pin["confirmation"]["sha256"], pin["pinned_source_ids"]
        if not (isinstance(path, str) and _RECORD_PATH_RE.match(path) and vm.is_canonical_repo_path(path)
                and isinstance(digest, str) and _B2_SHA_RE.fullmatch(digest) and isinstance(pinned, list) and pinned
                and all(isinstance(s, str) and _SOURCE_ID_RE.match(s) for s in pinned) and len(set(pinned)) == len(pinned)):
            raise StateError("b2's confirmed pin does not name a canonical record, its sha256 and distinct source IDs")
        order_text = order_bytes.decode("utf-8")
        issued_order = _swap(order_text, B2_PIN_ORDER_PAIRS, {}, forward=False).encode("utf-8")
        if _swap(issued_order.decode("utf-8"), B2_PIN_ORDER_PAIRS, {}, forward=True) != order_text:
            raise StateError("the order differs from the reviewed pin confirmation change")
        values = _pin_values(path, digest, pinned, sha(issued_order), sha(order_bytes))
        issued_section = _swap(section, B2_PIN_SECTION_PAIRS, values, forward=False)
        if _swap(issued_section, B2_PIN_SECTION_PAIRS, values, forward=True) != section:
            raise StateError("b2's section differs from the reviewed pin confirmation change")
    except (b2_builder.Refusal, KeyError, TypeError, ValueError, UnicodeDecodeError) as error:
        raise StateError(f"b2's confirmed pin is not the reviewed confirmation change ({type(error).__name__})") from None
    if record_sha256(path) != digest:
        raise StateError("b2's pin confirmation record is absent, not a regular file, or differs from its sha256")
    return (manifest_text[:start] + issued_section + manifest_text[end:], order_path, issued_order,
            {"confirmation_path": path, "confirmation_sha256": digest, "pinned_source_ids": list(pinned)})


@dataclass(frozen=True)
class B2State:
    state: str
    issuance_date: str
    batch_id: str
    order_path: str
    draft_order: bytes      # the reviewed DRAFT order, at the proposed date
    draft_manifest: str     # the manifest with b2's section the reviewed DRAFT
    draft_licenses: str     # LICENSES.md with b2's section the reviewed DRAFT
    values: Optional[dict]  # ISSUED: record_path, record_sha256, executor, retention_until


_B2_ID_RE = re.compile(r"\n  - id: (openalex-venue-year-([0-9]{4}-[0-9]{2}-[0-9]{2})-b2)\n")
_B2_SHA_RE = re.compile(r"[0-9a-f]{64}")


def _b2_underive(text: str, date: str) -> str:
    """The exact inverse of b2_builder.rederive: the actual order id back to the proposed one."""
    actual = b2_builder.identity(date)["order_id"]
    if actual == B2_PROPOSED_ORDER_ID:
        return text
    if B2_PROPOSED_ORDER_ID in text:
        raise StateError("an issued b2 text still holds the proposed order id")
    return text.replace(actual, B2_PROPOSED_ORDER_ID)


def _b2_pairs(pairs, date: str):
    return [(b2_builder.rederive(old, date), b2_builder.rederive(new, date)) for old, new in pairs]


def _b2_unexecute(manifest_text: str) -> Optional[str]:
    """None unless b2's section is EXECUTED; then the manifest with the reviewed close-out change undone exactly (re-derived
    for the section's own issuance date). StateError for anything else."""
    try:
        start, end = b2_builder.manifest_section(manifest_text)
    except b2_builder.Refusal:
        return None  # b2_classify reports it
    section = manifest_text[start:end]
    if B2_EXECUTED_MARKER not in section:
        return None
    found = _B2_ID_RE.findall(section)
    if len(found) != 1:
        raise StateError("b2's section does not hold exactly one entry id")
    try:
        pairs = _b2_pairs(B2_EXECUTED_SECTION_PAIRS, found[0][1])
    except b2_builder.Refusal as error:
        raise StateError(f"b2's close-out change cannot be re-derived for its date ({type(error).__name__})") from None
    confirmed = _swap(section, pairs, {}, forward=False)
    if _swap(confirmed, pairs, {}, forward=True) != section:
        raise StateError("b2's section differs from the reviewed close-out change")
    return manifest_text[:start] + confirmed + manifest_text[end:]


def b2_classify(manifest_text: str, licenses_text: str, read_file: Callable[[str], Optional[bytes]],
                record_sha256: Callable[[str], Optional[str]] = vm.repo_file_sha256) -> B2State:
    """b2's DRAFT, ISSUED, CONFIRMED or EXECUTED state exactly as reviewed; StateError for anything else. CONFIRMED is
    classified by undoing the pin confirmation change exactly and requiring the reviewed ISSUED files underneath, and
    EXECUTED (work order 5A-DSE-B2-REGISTER) by undoing the close-out change exactly and requiring the reviewed CONFIRMED
    files underneath (the order is the CONFIRMED one, unchanged)."""
    unexecuted = _b2_unexecute(manifest_text)
    if unexecuted is not None:
        confirmed = b2_classify(unexecuted, licenses_text, read_file, record_sha256)
        if confirmed.state != "CONFIRMED":
            raise StateError("an EXECUTED b2 needs the reviewed CONFIRMED b2 underneath")
        return B2State("EXECUTED", confirmed.issuance_date, confirmed.batch_id, confirmed.order_path, confirmed.draft_order,
                       confirmed.draft_manifest, confirmed.draft_licenses, confirmed.values)
    unpinned = _b2_unpin(manifest_text, read_file, record_sha256)
    if unpinned is None:
        return _b2_classify(manifest_text, licenses_text, read_file, record_sha256)
    issued_manifest, order_path, issued_order, pin = unpinned
    issued = _b2_classify(issued_manifest, licenses_text, lambda path: issued_order if path == order_path else read_file(path),
                          record_sha256)
    if issued.state != "ISSUED":
        raise StateError("a CONFIRMED pin needs the reviewed ISSUED b2 underneath")
    return B2State("CONFIRMED", issued.issuance_date, issued.batch_id, issued.order_path, issued.draft_order, issued.draft_manifest,
                   issued.draft_licenses, dict(issued.values, **pin))


def _b2_classify(manifest_text: str, licenses_text: str, read_file: Callable[[str], Optional[bytes]],
                 record_sha256: Callable[[str], Optional[str]]) -> B2State:
    """b2's DRAFT or ISSUED state exactly as reviewed; StateError for anything else."""
    try:
        start, end = b2_builder.manifest_section(manifest_text)
        section = manifest_text[start:end]
        found = _B2_ID_RE.findall(section)
        if len(found) != 1:
            raise StateError("b2's section does not hold exactly one entry id")
        batch_id, date = found[0]
        identity = b2_builder.identity(date)
        if identity["batch_id"] != batch_id:
            raise StateError("b2's id is not batch_identity(date, 2)")
        order_bytes = read_file(identity["order_path"])
        if order_bytes is None:
            raise StateError("b2's order file is absent")
        if "    batch_state: DRAFT\n" in section:
            lstart, lend = b2_builder.licenses_section(licenses_text)
            if (date, sha(order_bytes), sha(section.encode("utf-8")), sha(licenses_text[lstart:lend].encode("utf-8"))) != \
                    (B2_PROPOSED_DATE, B2_DRAFT_ORDER_SHA256, B2_DRAFT_SECTION_SHA256, B2_DRAFT_LICENSES_SECTION_SHA256):
                raise StateError("b2 is DRAFT but not the reviewed DRAFT at the proposed date")
            return B2State("DRAFT", date, batch_id, identity["order_path"], order_bytes, manifest_text, licenses_text, None)
        order_text = order_bytes.decode("utf-8")
        order = vm.load_yaml_strict(order_text)
        human_order = order["issuance"]["human_order"]
        values = {"record_path": human_order["path"], "record_sha256": human_order["sha256"], "executor": order["executor"],
                  "retention_until": order["retention"]["until"]}
        if not (isinstance(values["record_path"], str) and _RECORD_PATH_RE.match(values["record_path"])
                and vm.is_canonical_repo_path(values["record_path"]) and isinstance(values["record_sha256"], str)
                and _B2_SHA_RE.fullmatch(values["record_sha256"]) and isinstance(values["executor"], str)
                and isinstance(values["retention_until"], str)):
            raise StateError("the issued b2 order does not name a canonical record, an executor and a retention date")
        tokens = dict(zip(B2_TOKENS, (values["record_path"], values["record_sha256"], sha(order_bytes), values["executor"],
                                      values["retention_until"])))
        draft_order = _b2_underive(_apply(order_text, _b2_pairs(b2_builder.ORDER_PAIRS, date), tokens, forward=False), date)
        draft_section = _b2_underive(_apply(section, _b2_pairs(b2_builder.SECTION_PAIRS, date), tokens, forward=False), date)
        lstart = licenses_text.index(b2_builder.LICENSES_PAIRS[0][1]) if licenses_text.count(b2_builder.LICENSES_PAIRS[0][1]) == 1 else -1
        if lstart < 0:
            raise StateError("LICENSES.md does not hold b2's issued section exactly once")
        lend = licenses_text.index(b2_builder.LICENSES_END, lstart) + 1
        draft_licenses = licenses_text[:lstart] + _apply(licenses_text[lstart:lend], b2_builder.LICENSES_PAIRS, {}, forward=False) \
            + licenses_text[lend:]
        draft_manifest = manifest_text[:start] + draft_section + manifest_text[end:]
        if sha(draft_order.encode("utf-8")) != B2_DRAFT_ORDER_SHA256 or sha(draft_section.encode("utf-8")) != B2_DRAFT_SECTION_SHA256:
            raise StateError("b2 is not the reviewed issuance change of the reviewed DRAFT")
        rebuilt = b2_builder.fill(b2_builder.build(draft_order, draft_manifest, draft_licenses, date), values["record_path"],
                                  values["record_sha256"], values["executor"], values["retention_until"], date, set())
        if (rebuilt["order"], rebuilt["manifest"], rebuilt["licenses"]) != \
                (order_bytes, manifest_text.encode("utf-8"), licenses_text.encode("utf-8")):
            raise StateError("b2 differs from the filled reviewed issuance change")
    except (b2_builder.Refusal, KeyError, TypeError, ValueError, UnicodeDecodeError) as error:
        raise StateError(f"b2 is neither the reviewed DRAFT nor its issuance ({type(error).__name__})") from None
    if record_sha256(values["record_path"]) != values["record_sha256"]:
        raise StateError("b2's issuance record is absent, not a regular file, or differs from its sha256")
    return B2State("ISSUED", date, batch_id, identity["order_path"], draft_order.encode("utf-8"), draft_manifest, draft_licenses,
                   values)


def _repo_bytes(path: str) -> Optional[bytes]:
    file = support.REPO_ROOT / path
    return file.read_bytes() if file.is_file() and not file.is_symlink() else None


def b2_tracked() -> B2State:
    licenses = (support.REPO_ROOT / b2_builder.LICENSES_PATH).read_text(encoding="utf-8")
    return b2_classify(support.manifest_text(), licenses, _repo_bytes)


def b2_tracked_record() -> tuple:
    """The validator's record for the tracked b2, in record_tuple form."""
    return B2_RECORD[b2_tracked().state]


def b2_issued_files(date: str = B2_PROPOSED_DATE, record_path: str = B2_STAND_IN_RECORD_PATH, record: bytes = B2_STAND_IN_RECORD,
                    executor: str = "orchestrator", retention_until: str = "2027-01-31", state: Optional[B2State] = None,
                    cited: Optional[set] = None) -> tuple[str, bytes, str, str, dict[str, bytes]]:
    """b2's ISSUED copy for the issuance date, built and filled by the builder from the reviewed DRAFT (whichever b2 state is
    tracked): (order path, order, manifest, LICENSES.md, the files overlay() must serve). cited defaults to none, so a test can
    build a copy the builder's own BD-1 check would refuse and show that the validator refuses it too."""
    state = state or b2_tracked()
    templates = b2_builder.build(state.draft_order.decode("utf-8"), state.draft_manifest, state.draft_licenses, date)
    files = b2_builder.fill(templates, record_path, sha(record), executor, retention_until, date, cited or set())
    order_path = b2_builder.identity(date)["order_path"]
    return (order_path, files["order"], files["manifest"].decode("utf-8"), files["licenses"].decode("utf-8"),
            {order_path: files["order"], record_path: record})


def b2_confirmed_files(date: str = B2_PROPOSED_DATE, confirmation_path: str = B2_STAND_IN_CONFIRMATION_PATH,
                       confirmation: bytes = B2_STAND_IN_CONFIRMATION, pinned: Optional[list] = None,
                       state: Optional[B2State] = None, record_path: str = B2_STAND_IN_RECORD_PATH,
                       record: bytes = B2_STAND_IN_RECORD, executor: str = "orchestrator",
                       retention_until: str = "2027-01-31") -> tuple[str, bytes, str, str, dict[str, bytes]]:
    """Work order 5A-DSE-B2-PIN: b2's ISSUED copy (b2_issued_files with the given issuance values, by default the stand-in
    record) with the reviewed pin confirmation change applied, confirming pinned (default the one candidate) by the given
    confirmation record: (order path, order, manifest, LICENSES.md, the files overlay() must serve)."""
    order_path, issued_order, manifest, licenses, files = b2_issued_files(date, record_path, record, executor, retention_until, state)
    order = _swap(issued_order.decode("utf-8"), B2_PIN_ORDER_PAIRS, {}, forward=True).encode("utf-8")
    values = _pin_values(confirmation_path, sha(confirmation), list(pinned or ["S4210231368"]), sha(issued_order), sha(order))
    start, end = b2_builder.manifest_section(manifest)
    manifest = manifest[:start] + _swap(manifest[start:end], B2_PIN_SECTION_PAIRS, values, forward=True) + manifest[end:]
    return order_path, order, manifest, licenses, dict(files, **{order_path: order, confirmation_path: confirmation})


def b2_executed_files(date: str = B2_PROPOSED_DATE, confirmation_path: str = B2_STAND_IN_CONFIRMATION_PATH,
                      confirmation: Optional[bytes] = None, pinned: Optional[list] = None, state: Optional[B2State] = None,
                      record_path: str = B2_STAND_IN_RECORD_PATH, record: bytes = B2_STAND_IN_RECORD, executor: str = "orchestrator",
                      retention_until: str = "2027-01-31") -> tuple[str, bytes, str, str, dict[str, bytes]]:
    """Work order 5A-DSE-B2-REGISTER: b2's CONFIRMED copy (b2_confirmed_files with the given values; by default a stand-in
    confirmation carrying the fields the completed record binds, for the date's batch id) with the reviewed close-out change
    applied, re-derived for the date: (order path, order, manifest, LICENSES.md, the files overlay() must serve). The order is
    the CONFIRMED one, unchanged."""
    if confirmation is None:
        confirmation = b2_stand_in_completed_confirmation(b2_builder.identity(date)["batch_id"], pinned)
    order_path, order, manifest, licenses, files = b2_confirmed_files(date, confirmation_path, confirmation, pinned, state, record_path,
                                                                      record, executor, retention_until)
    start, end = b2_builder.manifest_section(manifest)
    section = _swap(manifest[start:end], _b2_pairs(B2_EXECUTED_SECTION_PAIRS, date), {}, forward=True)
    return order_path, order, manifest[:start] + section + manifest[end:], licenses, files
