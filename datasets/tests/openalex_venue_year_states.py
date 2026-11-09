"""U4 option A2 (work order 5A-DSE-9): the only two states the tracked openalex-venue-year files may be in, and copies of each.

The tracked order file and the venue-year section of the tracked manifest (from its "U4 option A2" comment to the entry's note
line) are either
  DRAFT:  the reviewed DRAFT order (sha256 DRAFT_ORDER_SHA256) and the reviewed DRAFT section (DRAFT_SECTION_SHA256), or
  ISSUED: exactly the reviewed issuance change, the 5A-DSE-8 templates (order ISSUED_ORDER_TEMPLATE_SHA256, manifest section
          ISSUED_SECTION_TEMPLATE_SHA256), filled with the human's issuance record path and sha256 and the issued order's sha256,
          where that record is a regular repository file under docs/agent-runs/ with that sha256.
classify() accepts exactly those two and raises StateError for anything else. The text outside the venue-year section is not
compared here; the orchestrator compares whole files by sha256 at issuance.

draft_files() and issued_files() derive, from whichever state is tracked, copies of the DRAFT files and of the ISSUED files
filled with a test-only stand-in record (STAND_IN_RECORD_PATH, which does not exist). DRAFT-only and ISSUED-only behaviour is
tested on those copies, never on the tracked files. Copies are validated through overlay(), which serves the copies at their
paths to the validator's two file readers and leaves every other path to the real readers. Nothing here writes a file.

The replacement pairs below are the reviewed issuance change (5A-DSE-8 build_issuance.py); test_the_embedded_change_is_the
reviewed_template checks them against the template hashes, so they cannot drift from the reviewed templates unnoticed.
"""
from __future__ import annotations

import contextlib
import hashlib
import re
from dataclasses import dataclass
from typing import Callable, Optional
from unittest import mock

import dataset_test_support as support

import validate_manifest as vm  # noqa: E402

ORDER_PATH = vm.OVY_ORDER_PATH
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

# The validator report's venue-year entry line and blocker kinds in each state (vm.report over the tracked manifest).
REPORT_ENTRY_LINE = {
    "DRAFT": "  openalex-venue-year-2026-11-08-b1: NOT_EXECUTABLE (4 blockers; batch_state=DRAFT; stage_r=NOT_EXECUTABLE; stage_f=NOT_EXECUTABLE)",
    "ISSUED": "  openalex-venue-year-2026-11-08-b1: NOT_EXECUTABLE (1 blockers; batch_state=ISSUED; stage_r=NO_VALIDATOR_BLOCKER; stage_f=NOT_EXECUTABLE)",
}
REPORT_BLOCKER_KINDS = {
    "DRAFT": ["NOT_ISSUED", "RETENTION_NOT_SET", "OPEN_DOCUMENTATION_ITEMS", "PIN_NOT_CONFIRMED"],
    "ISSUED": ["PIN_NOT_CONFIRMED"],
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
    """DRAFT or ISSUED exactly as reviewed; StateError for anything else."""
    start, end = section_bounds(manifest_text)
    section = manifest_text[start:end]
    if sha(order_bytes) == DRAFT_ORDER_SHA256:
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
    return State("ISSUED", draft_order, manifest_text[:start] + draft_section + manifest_text[end:], (path, digest))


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
