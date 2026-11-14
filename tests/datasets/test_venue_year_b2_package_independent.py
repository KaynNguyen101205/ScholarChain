"""Independent tests of the actual b2 package: the ISSUED and EXECUTED batch openalex-venue-year-2026-11-11-b2 as the tree
now records it (work order 5A-TE-B2-RETARGET, record 587; record 563 section 3 gap; human order record 556 section 1),
and the historical DRAFT it was issued from (original commit a57de70e, read through `git show` at its sanitized image).

Derived from datasets/scripts/{build_openalex_venue_year_issuance,capture_openalex_venue_year,finalize_openalex_venue_year,
openalex_venue_year_transport,validate_manifest}.py and the tracked records 516, 520, 522, 524, 528, 530 and 563, not from
the owner's tests. Run:

    python3 -B -m unittest discover -s tests/datasets

What is checked against the tracked tree:
- (1) the tracked order is ISSUED with its source pin CONFIRMED, and its bytes are O' 89c29d24 (records 522 and 524);
- (2) the manifest entry is EXECUTED and CONSUMED in the completed form, with the publication hashes, bytes and lines,
      credits, GET counts and run records of records 528 and 530, and the manifest bytes are 4d93daff (record 530);
- (3) the validator reports STRUCTURAL VALIDITY PASS, exit 3, and b2 NOT_EXECUTABLE with the one blocker CONSUMED;
- (4) the original issued bytes O 0036c648 are recoverable from tracked evidence: by reverse-applying the order section of
      the pinned 524 diff to the tracked order, by applying the 516 diff's order section to the committed DRAFT, and by the
      reviewed builder on the committed DRAFT with the real issuance record 513; the committed DRAFT manifest plus the 524
      and 530 manifest changes is the tracked manifest byte for byte;
- (5) b2 never runs again: the capture refuses each stage, and each rolled-back state of the entry, before any transport,
      over the real transport with a loopback TLS connection seam that has no server to give (no network at all).
The historical checks (6) to (8) keep what still tests real code: the committed DRAFT is refused, the reviewed builder
turns it into an ISSUED b2 that the current validator and gate accept, and the code that executed b2 runs a full Stage R
of such a synthetic ISSUED b2 over loopback TLS beside the EXECUTED b1. Nothing here skips.

No network beyond 127.0.0.1. Nothing is written under datasets/** or docs/**: temporary repository roots only.
Private bytes (record 595 findings 1 and 3):
- No test here opens a file under datasets/cache/ or the private DBLP export. b2's registered paths, hashes, bytes and
  lines are compared as manifest text only. b1's three Stage R files are synthetic stand-ins with b1's file names and
  batch id, so the b1-isolation and b1-content leak checks run, and can fail, on every tree.
- The capture, gate and finalizer are only given temporary roots. The private DBLP export is replaced by a synthetic one
  through the seam test_venue_year_batches_independent.py uses.
- While this module runs, the validator's file readers refuse, and fail the test on, any real-tree read of
  datasets/cache/** or the export.
- The one real-tree touch is an existence check of the never-issued DRAFT id's directory, which must be absent.
- Importing test_venue_year_batches_independent still runs its own module-level existence checks of b1's files. Its own
  tests, not these, copy them.

What these tests do NOT show: anything about OpenAlex itself, that the ignored cache files still hold the registered
bytes (record 554 checked that; these tests never read them), or that a human-reviewed rollback of the tracked state to the
confirmed ISSUED form of record 524 would be refused (there the ignored Stage F files are the remaining guard).

Change log against the pre-retarget file (sha256 93202e39…, not preserved; record 595 finding 2):
- The six skip-guarded DRAFT tests of record 416 now run against commit a57de70e's DRAFT, or are replaced by the
  tracked-state tests above.
- Deleted from TrackedPackage.test_tracked_b2_is_the_reviewed_draft_and_not_executable: the final assertion that no b2
  order file exists at a later issuance date's path (assertFalse of openalex-venue-year-2026-11-11.yaml existing). The
  issuance of record 516 created that file by design. The tracked-order tests replace it.
- Deleted (record 595 finding 1): ConsumedB2NeverRunsAgain.test_the_gate_refuses_both_stages_on_the_tracked_tree, which
  called gate() on the real root. Temporary-root refusal tests cover it.

Retargeted by work order 5A-TE-876 (record 902, human order record 876 item 1, record 901) for the sanitized publication
history (docs/agent-runs/phase-05/phase-5a/sanitization/):
- the tracked policy file is the keyed redaction of the pinned original 1c010d5c...; base_files() copies its attestation
  datasets/sampling-policy/openalex-venue-year-v1.redaction.json into every temporary root;
- CAPTURE_SHA256 and VALIDATOR_SHA256 stay the identity of the code that executed b2, now checked against the executed git
  blobs (capture 5dd1d6ca..., validator b75fdd0f...) read at EXECUTED_COMMIT, the sanitized image of the original b2
  execution commit 13403b16; the current capture and validator, which also accept the attested redaction, are pinned
  separately (CURRENT_CAPTURE_SHA256, CURRENT_VALIDATOR_SHA256). The current capture is checked to be the executed capture
  with exactly one hunk replaced, the attested-redaction acceptance. For the validator only the executed lines it drops are
  checked (VALIDATOR_REMOVED_LINES, record 907 B-2); its added lines are fixed only by CURRENT_VALIDATOR_SHA256, not
  checked line by line. The redaction module both import is pinned too (REDACTION_SHA256);
- the Stage R runs of (8) use the current capture, so their marker names CURRENT_CAPTURE_SHA256;
- DRAFT_COMMIT is the sanitized image of the original DRAFT commit a57de70e (commit-map.tsv). The DRAFT order, manifest and
  LICENSES.md read there are pinned by SHA-256 above; the policy file is never read at a commit.
"""
from __future__ import annotations

import contextlib
import copy
import dataclasses
import difflib
import functools
import hashlib
import io
import json
import posixpath
import re
import subprocess
import tempfile
import threading
import unittest
from pathlib import Path
from unittest import mock

from loopback_tls import (BODY, RESPONSE_MARKERS, REPO_ROOT, SCRIPTS, LoopbackServer, TestPki, ensure_scripts_on_path,
                          loopback_connection_class, response_head)

ensure_scripts_on_path()
import build_openalex_venue_year_issuance as BUILDER  # noqa: E402
import capture_openalex_venue_year as CAPTURE  # noqa: E402
import finalize_openalex_venue_year as FINALIZE  # noqa: E402
import openalex_venue_year_transport as TRANSPORT  # noqa: E402
import redact_venue_year_exclusions as REDACTION  # noqa: E402
import validate_manifest as VM  # noqa: E402
import test_venue_year_batches_independent as BATCHES  # noqa: E402  (module object only: its classes are not collected here)
import test_venue_year_transport_independent as TRANSPORT_TESTS  # noqa: E402  (module object only, for its commit constants)

# Code under test: the scripts that executed b2 (records 528, 563 section 2) and the validator of record 530.
CAPTURE_SHA256 = "4557484632036506a8e02801c14390a76c6cc270c863bb51eb66c00766fde228"
TRANSPORT_SHA256 = "3bb69d0bdf41012c21c543c4e94ac47890459beaa48e972c5d4a6281911fd873"
BUILDER_SHA256 = "6d1e1f7c5cac732c31b578f247b23c8f99b9abf0f051bcdb2c18e311b273372b"
FINALIZER_SHA256 = "8041ff2062e3de324bbe585cd4f643f272ff91006300e20f9cf74dce99f0c8ef"
VALIDATOR_SHA256 = "0cffcf791573dcf4852021d2470b595a9c6f5b7c43416bcb7785dc16ddf46b9d"
# Record 902: the git blobs of the executed capture and validator, read at the sanitized image of the commit that registered
# b2's execution (original 13403b16, records 502-534), and the current versions that accept the attested redaction.
ORIGINAL_EXECUTED_COMMIT = "13403b16e2ad49facbc82f4fa43c8b3a6ee078b9"
EXECUTED_COMMIT = "88b3aeb1392d543baf74d84791bb0a2ac81542dc"
CAPTURE_GIT_BLOB = "5dd1d6ca32a8fcfc88fdf77e4601df13d6231cba"
VALIDATOR_GIT_BLOB = "b75fdd0fa1ece1fc08302946b585081acbb82685"
CURRENT_CAPTURE_SHA256 = "2a30e0bee57cb2b4d0b4363ea35d22a0b1149eefddb4deac51e4a215172382ea"  # record 901
CURRENT_VALIDATOR_SHA256 = "f6c8a12c68c7f2b8cb7dc7cb245150cdf2ff3856357e0dff59aa976ef83db90b"  # record 901
REDACTION_SHA256 = "868de54b0e64422efef0d5e48617254d0944f8e88efe0ec4283d393ec18fee1e"  # record 901, A-1 patch of record 907
# The executed capture's one refused-pin line, and what the current capture has in its place (record 901: +5/-1).
CAPTURE_EXECUTED_PIN_LINES = '        raise Refusal("the policy file does not match the manifest pin")\n'
CAPTURE_CURRENT_PIN_LINES = (
    "        # Records 877/896: the one accepted difference is a keyed redaction of the pinned original that the policy's\n"
    "        # attestation records (the validator above reports it as a NOTE). Every other difference is still refused.\n"
    "        import redact_venue_year_exclusions as redaction\n"
    "        if redaction.pin_status(repo_root, POLICY_PATH, entry[\"policy\"][\"sha256\"])[0] != redaction.ATTESTED_REDACTION:\n"
    '            raise Refusal("the policy file does not match the manifest pin")\n')
# The only executed validator lines the current validator drops (record 901: +46/-2). The added lines are not listed here;
# CURRENT_VALIDATOR_SHA256 alone fixes them (record 907 B-2).
VALIDATOR_REMOVED_LINES = [
    '                self.add("API_BATCH_HASH_MISMATCH", f"{path}.sha256", f"does not equal the sha256 of {file_path}")',
    "    return ValidationResult(checker.issues, readiness, _stage_summary(doc), batch_readiness, venue_year_readiness)",
]

# The b2 lifecycle in tracked evidence.
# The reviewed DRAFT (records 416, 420): original commit a57de70e, read at its sanitized image (commit-map.tsv).
ORIGINAL_DRAFT_COMMIT = "a57de70e69205faf6b95f878f249bc3aaf2bf866"
DRAFT_COMMIT = "3ccc4e73c35108b38d5ec41f37536aa22f13d390"
SANITIZATION_MAP = "docs/agent-runs/phase-05/phase-5a/sanitization/commit-map.tsv"
DRAFT_ORDER_SHA256 = "bbc5173dffcece187f2580966530c499a5976eeca5ff239fcf8b8923bd8336de"
DRAFT_MANIFEST_SHA256 = "3f4836ab09b8910a8c38e971b07388a520aa1e18eddc3f30dffd038e6bf0cde1"
ISSUED_ORDER_SHA256 = "0036c648b943f044424b24529d4a067a7b5f0b0141172831b8de933df1fc4dff"  # O, record 516
ISSUED_MANIFEST_SHA256 = "d47f5049a672742f4946668223d11d612f6519f3c83324b4c8ca0e7ddc4a927e"  # M, record 516
ISSUED_LICENSES_SHA256 = "a70c82f969e4bb79f7a62e8fba6dc8c07a2ecca262f4d652ed87a300b5ad9413"  # records 516, 530
CONFIRMED_ORDER_SHA256 = "89c29d24aff08945cd294de40c22118f4cbf6aeb0ca85c40f09c710a040bfb78"  # O', records 522, 524
CONFIRMED_MANIFEST_SHA256 = "8a04816ddd9fe2d3d14e744cbb7752206adb86d57e986b3a33ca0a066b407656"  # M', record 524
EXECUTED_MANIFEST_SHA256 = "4d93daffeb72bf059c3a70c2dbcf9513a2f6d786d2e175e27255a441e5c45908"  # record 530

RUNS = "docs/agent-runs/phase-05/phase-5a/"
RECORD_513 = RUNS + "513-human-order-u4-a2-exec-r-b2-issued.txt"
RECORD_513_SHA256 = "0ff15e1deb12d53d55929acc6925b60b8699d6955185319d86fb595ed057e242"
RECORD_520 = RUNS + "520-b2-stage-r-report.md"
RECORD_520_SHA256 = "6af6b7a9d33154746d8a3737669269dbecfe797773ca5f3802b8446ec00dcf03"
RECORD_522 = RUNS + "522-b2-pin-confirmation.json"
RECORD_522_SHA256 = "3a708aa98e7b05247df8184aea3aab9353a52714a17824c95506e303ec43c4d6"
RECORD_528 = RUNS + "528-b2-stage-f-and-finalizer-report.md"
RECORD_528_SHA256 = "c5f888548d1f7e0c8f7c785f8e61d5ad36794cd1573598f68c6aaae772d79b80"
RECORD_530_REPORT = RUNS + "530-dataset-b2-register-report.md"
DIFF_516 = RUNS + "516-b2-issuance.diff"
DIFF_524 = RUNS + "524-b2-pin-confirm.diff"
DIFF_530 = RUNS + "530-b2-register.diff"

ISSUANCE_DATE = "2026-11-11"
EXECUTED = CAPTURE.batch_identity(ISSUANCE_DATE, 2)  # the identity of the issued b2, observed independently of the manifest
B2 = EXECUTED["batch_id"]
PROPOSED = CAPTURE.batch_identity("2026-11-10", 2)  # record 416 item 1: the DRAFT identity
SOURCE = "S4210231368"

# Records 528 and 530: the registered execution of b2 (values transcribed from the records, not read from the manifest).
STAGE_R_REPORT_SHA256 = "b17cc6b1ea4d4650b5c05b216e2351bef6bd71eca380d6b85a1574f0b4f94bf5"
PLAN_SHA256 = "c4ccc603fe37309e4fd9378a3509f632c4edf2880716805976d7d1ad0be0a50a"
SUMMARY_SHA256 = "e84361a0fa15d2bd46738455b4d0ed6e4623b684fffc7ffeef111e275a2a5c1e"
BATCH_RECORD_SHA256 = "5ed07eef8d40901289e8152b48647e2c584f663768d785e027203952ea5d92f6"
MEMBERSHIP_SHA256 = "414fcef6ea228c40a886d59abf813ae4d9015da810aa14112e4b9fb2f30944f1"
MINIMIZED = ("e510bfc4a7a7c2c6205004a31eb308de1f7f0821251ebd78d4a7ae61e1deaf0d", 32761464, 5382)
PROVENANCE = ("cfa0cdb7fb66eebaf8a1d53473c8e0b2b427118690b57f12f48214ff603edd4b", 6148027, 5382)
DISTINCT_RECORDS = 5382
STAGE_R_CREDITS = [{"utc_date": ISSUANCE_DATE, "accounted": 22, "header_stated": 22}]
STAGE_F_CREDITS = [{"utc_date": ISSUANCE_DATE, "accounted": 67, "header_stated": 67}]
CREDIT_CEILING = 112
CONSUMED_DETAIL = "Stage R and Stage F each ran once and completed, and the finalizer published the private output"
B2_VALIDATOR_LINE = (f"  {B2}: NOT_EXECUTABLE (1 blockers; batch_state=EXECUTED; stage_r=NOT_EXECUTABLE; "
                     "stage_f=NOT_EXECUTABLE)")

B1 = BATCHES.B1
B1_DIR = BATCHES.B1_DIR
# The dates of the synthetic issuances of the historical checks: the drafted date and the actual issuance date.
ISSUANCE_DATES = ("2026-11-10", ISSUANCE_DATE)
EXECUTOR, RETENTION = "orchestrator", "2026-11-26"  # record 502 section 3, as record 513 set them
SYNTHETIC_RECORD = "docs/agent-runs/phase-05/phase-5a/te24-synthetic-b2-issuance.txt"
SYNTHETIC_RECORD_BYTES = b"Synthetic test fixture (work order 5A-TE-24): not a human order, never in the repository.\n"
DRAFT_BLOCKERS = ["NOT_ISSUED", "RETENTION_NOT_SET", "OPEN_DOCUMENTATION_ITEMS", "PIN_NOT_CONFIRMED"]  # record 416 item 4
POLICY = BATCHES.POLICY
EXIT_OK, EXIT_STOPPED, EXIT_REFUSED = BATCHES.EXIT_OK, BATCHES.EXIT_STOPPED, BATCHES.EXIT_REFUSED


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def tracked_bytes(relative: str) -> bytes:
    return (REPO_ROOT / relative).read_bytes()


def git_blob_id(data: bytes) -> str:
    return hashlib.sha1(b"blob %d\0" % len(data) + data).hexdigest()


def replace_exactly_once(text: str, old: str, new: str) -> str:
    if text.count(old) != 1:
        raise AssertionError(f"expected exactly one occurrence, found {text.count(old)}")
    return text.replace(old, new)


@functools.lru_cache(maxsize=None)
def committed(path: str, commit: str = DRAFT_COMMIT) -> bytes:
    """`git -C <root> show <hex commit>:<path>`: the one git form the datasets egress guard allows (record 358 D14a)."""
    out = subprocess.run(["git", "-C", str(REPO_ROOT), "show", f"{commit}:{path}"], check=True, capture_output=True, timeout=60)
    return out.stdout


def draft_inputs() -> tuple[str, str, str]:
    """The builder's three inputs as committed in a57de70e (DRAFT_COMMIT, its sanitized image): the DRAFT order, the DRAFT
    manifest and LICENSES.md."""
    return tuple(committed(p).decode("utf-8") for p in (PROPOSED["order_path"], CAPTURE.MANIFEST_PATH, BUILDER.LICENSES_PATH))


def entries_of(manifest_text: str, batch_id: str) -> list[dict]:
    doc = VM.load_yaml_strict(manifest_text)
    return [b for b in doc.get("api_capture_batches") or [] if isinstance(b, dict) and b.get("id") == batch_id]


def readiness(result) -> dict:
    return {r.batch_id: (r.stage_r, r.stage_f, [b.kind for b in r.blockers]) for r in result.venue_year_readiness}


# ----------------------------------------------------------------------------------------------------------------------
# A minimal unified-diff reader: a hunk applies only where every old line matches exactly, never by fuzz or offset search
# ----------------------------------------------------------------------------------------------------------------------

HUNK_RE = re.compile(r"@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@")


class DiffMismatch(Exception):
    pass


def diff_sections(text: str) -> list[dict]:
    """Every file section ("--- old" then "+++ new") with its hunks; hunk bodies are read by their stated line counts."""
    lines, sections, current, i = text.split("\n"), [], None, 0
    while i < len(lines):
        if lines[i].startswith("--- ") and i + 1 < len(lines) and lines[i + 1].startswith("+++ "):
            current = {"old": lines[i][4:], "new": lines[i + 1][4:], "hunks": []}
            sections.append(current)
            i += 2
            continue
        match = HUNK_RE.match(lines[i])
        if match and current is not None:
            old_start, old_count = int(match[1]), int(match[2] or 1)
            new_start, new_count = int(match[3]), int(match[4] or 1)
            body, seen_old, seen_new, i = [], 0, 0, i + 1
            while seen_old < old_count or seen_new < new_count:
                if i >= len(lines):
                    raise DiffMismatch("a hunk ends before its stated line counts")
                kind, rest = lines[i][:1], lines[i][1:]
                if kind not in (" ", "-", "+"):
                    raise DiffMismatch(f"an unexpected hunk line {lines[i][:20]!r}")
                seen_old += kind in (" ", "-")
                seen_new += kind in (" ", "+")
                body.append((kind, rest))
                i += 1
            current["hunks"].append((old_start, new_start, body))
            continue
        i += 1
    return sections


def section_named(sections: list[dict], new_name: str) -> dict:
    found = [s for s in sections if s["new"].split("\t", 1)[0] == new_name]
    if len(found) != 1:
        raise DiffMismatch(f"{len(found)} sections for {new_name}")
    return found[0]


def apply_section(text: str, section: dict, reverse: bool = False) -> str:
    lines, out, position = text.split("\n"), [], 0
    for old_start, new_start, body in section["hunks"]:
        start = (new_start if reverse else old_start) - 1
        before = [rest for kind, rest in body if kind in (" ", "+" if reverse else "-")]
        after = [rest for kind, rest in body if kind in (" ", "-" if reverse else "+")]
        if start < position or lines[start:start + len(before)] != before:
            raise DiffMismatch(f"the hunk at line {start + 1} does not match")
        out += lines[position:start] + after
        position = start + len(before)
    return "\n".join(out + lines[position:])


def recover_issued_order(order_text: str, diff_524_text: str) -> str:
    """O from O': the order section of the pinned 524 diff, reverse-applied."""
    return apply_section(order_text, section_named(diff_sections(diff_524_text), "order@" + CONFIRMED_ORDER_SHA256[:8]), True)


# ----------------------------------------------------------------------------------------------------------------------
# No real-tree read of private bytes (record 595 finding 1). While this module's tests run, the validator's three file
# readers refuse any path under datasets/cache/ and the policy's private DBLP export. The overlay of
# test_venue_year_batches_independent.py falls back to these readers for a path a temporary root does not hold, so a
# regressed validator or entry cannot reach b2's ignored cache, b1's, or the export through them. The capture and the
# finalizer are only ever given temporary roots here. Today's validator reads no such path (observed for record 595).
# ----------------------------------------------------------------------------------------------------------------------

PRIVATE_PREFIXES = ("datasets/cache/", POLICY["dblp_side"]["path"])
MINIMIZED_PATH = f"{EXECUTED['cache_dir']}{B2}.minimized.jsonl"
DENIED: list[tuple[str, str]] = []
_GUARD_PATCHES: list = []


def _private(path) -> bool:
    """Judged on the normalized spelling (record 598 N2): "./x", "a//b" and "a/../b" forms, and an absolute path inside
    the repository, count as the repository-relative path they name."""
    if not isinstance(path, str):
        return False
    norm = posixpath.normpath(path)
    if posixpath.isabs(norm):
        root = posixpath.normpath(str(REPO_ROOT))
        if not norm.startswith(root + "/"):
            return False
        norm = norm[len(root) + 1:]
    return norm.startswith(PRIVATE_PREFIXES)


def _guarded(name: str, real):
    def reader(path, *args, **kwargs):
        if _private(path):
            DENIED.append((name, path))
            raise AssertionError(f"real-tree read of a private path refused: {name}({path})")
        return real(path, *args, **kwargs)
    return reader


def setUpModule():  # noqa: N802 - unittest's module fixture name
    for name in ("repo_file_sha256", "_repo_yaml", "default_path_exists"):
        patcher = mock.patch.object(VM, name, _guarded(name, getattr(VM, name)))
        patcher.start()
        _GUARD_PATCHES.append(patcher)


def tearDownModule():  # noqa: N802
    while _GUARD_PATCHES:
        _GUARD_PATCHES.pop().stop()


class GuardedCase(unittest.TestCase):
    """Every test also fails if any real-tree read of a private path was attempted, even one a caller swallowed."""

    def tearDown(self):
        attempted, DENIED[:] = list(DENIED), []
        self.assertEqual(attempted, [], "a real-tree read of a private path was attempted")


# ----------------------------------------------------------------------------------------------------------------------
# The checks of the tracked state, as functions of their inputs, so that a test can show each one bites on a mutation.
# Every assertion carries a label "check: <label>"; a bite test names the label it expects to fail (assertRaisesRegex).
# ----------------------------------------------------------------------------------------------------------------------


def label(name: str) -> str:
    return "check: " + name


def failing(name: str) -> str:
    """The regular expression of a failure of the assertion labelled `name`: the label ends the message."""
    return re.escape(label(name)) + r"\Z"


def check_issued_confirmed_order(tc: unittest.TestCase, order_bytes: bytes, manifest_text: str) -> None:
    """The order is b2's ISSUED order with its pin CONFIRMED, pinned by the manifest entry. Field by field: the digest pin
    O' of records 522/524 is asserted separately, by the tracked-tree test."""
    order = VM.load_yaml_strict(order_bytes.decode("utf-8"))
    tc.assertEqual((order["order_status"], order["issued_by"], order["order_id"], order["batch_id"], order["destination"]),
                   ("ISSUED", "human", EXECUTED["order_id"], B2, EXECUTED["cache_dir"]), label("order identity"))
    tc.assertEqual((order["source_pin"]["state"], order["source_pin"]["candidates"]), ("CONFIRMED", [SOURCE]),
                   label("order source pin"))
    tc.assertEqual(order["issuance"]["human_order"], {"path": RECORD_513, "sha256": RECORD_513_SHA256}, label("order issuance"))
    tc.assertEqual((order["executor"], order["retention"]["until"]), (EXECUTOR, RETENTION), label("order executor"))
    tc.assertEqual((order["open_documentation_items"]["status"], order["open_documentation_items"]["resolution"]),
                   ("HUMAN_RULING", {"path": RECORD_513, "sha256": RECORD_513_SHA256}), label("order ruling"))
    found = entries_of(manifest_text, B2)
    tc.assertEqual(len(found), 1, label("one b2 entry"))
    tc.assertEqual(found[0]["order"], {"path": EXECUTED["order_path"], "sha256": sha256(order_bytes)},
                   label("manifest pin of the order"))


def check_executed_entry(tc: unittest.TestCase, manifest_text: str) -> None:
    """The manifest entry is b2 EXECUTED and CONSUMED in the completed form, with the values records 528 and 530 register.
    Field by field, so that a change to one value fails here whatever the manifest's own digest."""
    found = entries_of(manifest_text, B2)
    tc.assertEqual(len(found), 1, label("one b2 entry"))
    entry = found[0]
    tc.assertEqual((entry["batch_kind"], entry["order_id"], entry["batch_state"], entry["cache_dir"]),
                   ("openalex-venue-year", EXECUTED["order_id"], "EXECUTED", EXECUTED["cache_dir"]), label("entry identity"))
    tc.assertEqual(entry["issuance"]["human_order"], {"path": RECORD_513, "sha256": RECORD_513_SHA256}, label("entry issuance"))
    pin = entry["source_pin"]
    tc.assertEqual((pin["state"], pin["candidates"], pin["pinned_source_ids"], pin["confirmation"]),
                   ("CONFIRMED", [SOURCE], [SOURCE], {"path": RECORD_522, "sha256": RECORD_522_SHA256}), label("entry source pin"))
    tc.assertEqual(str(entry["retention"]["until"]), RETENTION, label("entry retention"))
    execution = entry["execution"]
    tc.assertEqual(sorted(execution), ["consumed_state", "run_report", "stage_f", "stage_r"], label("execution keys"))
    tc.assertEqual((execution["consumed_state"], execution["run_report"]),
                   ("CONSUMED", {"path": RECORD_528, "sha256": RECORD_528_SHA256}), label("consumed"))
    own = EXECUTED["cache_dir"]
    stage_r = execution["stage_r"]
    tc.assertEqual((stage_r["run_state"], stage_r["get_attempts"], stage_r["credits"]), ("COMPLETED", 4, STAGE_R_CREDITS),
                   label("stage_r run"))
    tc.assertEqual(stage_r["report"], {"path": own + "stage-r/stage-r-report.json", "sha256": STAGE_R_REPORT_SHA256},
                   label("stage_r report"))
    tc.assertEqual(stage_r["run_report"], {"path": RECORD_520, "sha256": RECORD_520_SHA256}, label("stage_r run report"))
    stage_f = execution["stage_f"]
    tc.assertEqual((stage_f["run_state"], stage_f["list_get_attempts"], stage_f["single_get_attempts"], stage_f["credits"]),
                   ("COMPLETED", 67, 0, STAGE_F_CREDITS), label("stage_f run"))
    tc.assertEqual(stage_f["plan_sha256"], PLAN_SHA256, label("stage_f plan"))
    tc.assertEqual(stage_f["summary"], {"path": own + "stage-f/stage-f-summary.json", "sha256": SUMMARY_SHA256},
                   label("stage_f summary"))
    publication = stage_f["publication"]
    tc.assertEqual((publication["state"], publication["policy_version"], publication["normalizer_version"]),
                   ("PUBLISHED", "openalex-venue-year-v1", "openalex-venue-year-minimize-v1"), label("publication state"))
    tc.assertEqual(publication["batch_record"], {"path": own + "batch-record.json", "sha256": BATCH_RECORD_SHA256},
                   label("batch record"))
    for name, (digest, size, lines) in (("minimized", MINIMIZED), ("provenance", PROVENANCE)):
        tc.assertEqual(publication[name], {"path": f"{own}{B2}.{name}.jsonl", "sha256": digest, "bytes": size, "lines": lines},
                       label(name))
    tc.assertEqual(publication["distinct_records"], DISTINCT_RECORDS, label("distinct records"))
    tc.assertEqual(publication["membership_sha256"], MEMBERSHIP_SHA256, label("membership"))
    tc.assertEqual(publication["minimized"]["lines"], publication["provenance"]["lines"], label("line agreement"))
    accounted = sum(c["accounted"] for c in stage_r["credits"] + stage_f["credits"])
    tc.assertEqual((accounted, entry["bounds"]["max_credits_total"]), (89, CREDIT_CEILING), label("credit total"))
    tc.assertEqual(entry["note"][:len("EXECUTED and CONSUMED: " + CONSUMED_DETAIL)], "EXECUTED and CONSUMED: " + CONSUMED_DETAIL,
                   label("note"))


def check_structural(tc: unittest.TestCase, result) -> None:
    tc.assertEqual((result.structural_pass, [str(i) for i in result.issues]), (True, []), label("structural"))
    tc.assertEqual(result.exit_code, 3, label("exit code"))


def check_b2_consumed(tc: unittest.TestCase, result) -> None:
    records = [r for r in result.venue_year_readiness if r.batch_id == B2]
    tc.assertEqual(len(records), 1, label("one b2 readiness record"))
    record = records[0]
    tc.assertEqual((record.batch_state, record.state, record.stage_r, record.stage_f),
                   ("EXECUTED", "NOT_EXECUTABLE", "NOT_EXECUTABLE", "NOT_EXECUTABLE"), label("b2 readiness"))
    tc.assertEqual([(b.kind, b.identifier) for b in record.blockers], [("CONSUMED", B2)], label("b2 blockers"))
    tc.assertIn(CONSUMED_DETAIL, record.blockers[0].detail, label("b2 consumed form"))
    tc.assertEqual(readiness(result)[B1], BATCHES.B1_READINESS[1:], label("b1 readiness"))


def check_validator_consumed(tc: unittest.TestCase, result) -> None:
    check_structural(tc, result)
    check_b2_consumed(tc, result)


def check_refused_without_transport(tc: unittest.TestCase, outcome: tuple, why: str) -> None:
    """outcome = (exit code, stdout, stderr, the loopback sequence, the root tree before, the root tree after)."""
    code, out, err, sequence, before, after = outcome
    tc.assertEqual((code, out, err.startswith("REFUSED before any network use: ")), (EXIT_REFUSED, "", True),
                   f"stderr {err.strip()!r}; " + label("refused exit"))
    tc.assertIn(why, err, label("refusal reason"))
    tc.assertEqual((sequence.servers, sequence.extra, sequence.seen), ([], 0, []), label("no transport"))
    tc.assertEqual(after, before, label("root unchanged"))


# ----------------------------------------------------------------------------------------------------------------------
# Temporary repository roots (system temporary directory, removed by each test)
# ----------------------------------------------------------------------------------------------------------------------

# b1's three Stage R file names with synthetic bytes (record 595 finding 3): no file of the ignored cache is read, and the
# b1-isolation checks run, and can fail, on every tree, including a fresh clone or after b1's retention deletion.
# Each stand-in carries b1's batch id, as the real files do (record 598 N1), so check_no_b1_content can find b1 content
# copied into b2's files.
B1_STAND_INS = {name: json.dumps({"batch_id": B1, "te587_stand_in": name}).encode("ascii") + b"\n" for name in BATCHES.B1_FILES}


def check_no_b1_content(tc: unittest.TestCase, files: dict[str, bytes]) -> None:
    """No file of a b2 stage directory names b1 (b1's id is in every b1 file, real or stand-in)."""
    tc.assertEqual([name for name, data in sorted(files.items()) if B1.encode() in data], [], label("no b1 content"))


def base_files() -> dict[str, bytes]:
    """The files every temporary root holds besides the manifest and the b2 order: b1's order, the policy, the synthetic
    issuance record and export, and synthetic stand-ins for b1's Stage R files."""
    files = {BATCHES.B1_ORDER_PATH: tracked_bytes(BATCHES.B1_ORDER_PATH), CAPTURE.POLICY_PATH: tracked_bytes(CAPTURE.POLICY_PATH),
             REDACTION.ATTESTATION_PATH: tracked_bytes(REDACTION.ATTESTATION_PATH),
             SYNTHETIC_RECORD: SYNTHETIC_RECORD_BYTES, BATCHES.EXPORT_PATH: BATCHES.synthetic_export()}
    for name, data in B1_STAND_INS.items():
        files[B1_DIR + "stage-r/" + name] = data
    return files


def write_root(root: Path, files: dict[str, bytes]) -> Path:
    for relative, data in files.items():
        (root / relative).parent.mkdir(parents=True, exist_ok=True)
        (root / relative).write_bytes(data)
    return root


def new_root(tmp: Path, files: dict[str, bytes]) -> Path:
    return write_root(Path(tempfile.mkdtemp(prefix="r", dir=tmp)), files)


def executed_root(tmp: Path, manifest_text: str | None = None) -> Path:
    """The tracked executed b2 (manifest and order) with no b2 cache directory: any refusal comes from tracked state."""
    files = base_files()
    files.update({CAPTURE.MANIFEST_PATH: (manifest_text.encode("utf-8") if manifest_text is not None
                                          else tracked_bytes(CAPTURE.MANIFEST_PATH)),
                  EXECUTED["order_path"]: tracked_bytes(EXECUTED["order_path"])})
    return new_root(tmp, files)


def issued_package(date: str, record_path: str = SYNTHETIC_RECORD, record_sha256: str | None = None) -> dict[str, bytes]:
    """The reviewed builder's ISSUED b2 for `date`, in memory: build() from the committed DRAFT, then fill()."""
    order_text, manifest_text, licenses_text = draft_inputs()
    templates = BUILDER.build(order_text, manifest_text, licenses_text, date)
    return BUILDER.fill(templates, record_path, record_sha256 or sha256(SYNTHETIC_RECORD_BYTES), EXECUTOR, RETENTION, date,
                        BUILDER.authorities_of_others(manifest_text))


def issued_root(tmp: Path, date: str) -> tuple[Path, dict]:
    identity = CAPTURE.batch_identity(date, 2)
    filled = issued_package(date)
    files = base_files()
    files.update({CAPTURE.MANIFEST_PATH: filled["manifest"], identity["order_path"]: filled["order"],
                  BUILDER.LICENSES_PATH: filled["licenses"]})
    return new_root(tmp, files), identity


def draft_root(tmp: Path) -> Path:
    files = base_files()
    files.update({CAPTURE.MANIFEST_PATH: committed(CAPTURE.MANIFEST_PATH), PROPOSED["order_path"]: committed(PROPOSED["order_path"])})
    return new_root(tmp, files)


class RootCase(GuardedCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory(prefix="te587-")
        self.tmp = Path(self._tmp.name)

    def tearDown(self):
        try:
            self._tmp.cleanup()
        finally:
            super().tearDown()  # the private-read check runs even if cleanup raises (record 598 N3)


# ----------------------------------------------------------------------------------------------------------------------
# Loopback TLS: one server per connection, created when the real transport connects, each answering one script
# ----------------------------------------------------------------------------------------------------------------------


def answer_script(body: bytes, credits: str):
    def script(conn, state):
        conn.send(response_head(framing={"Content-Length": len(body)}, credits=credits) + body)
        conn.close_notify()
        state["client_closed"] = conn.wait_client_close()
    return script


def truncated_script(conn, state):
    """b1's local failure signature (record 233): 20 of 200 stated body bytes, then close_notify."""
    conn.send(response_head(framing={"Content-Length": 200}))
    conn.send(BODY[:20])
    conn.close_notify()
    state["client_closed"] = conn.wait_client_close()


SEARCH_BODY = json.dumps(BATCHES.SEARCH).encode("utf-8")
GROUPS_BODY = json.dumps(BATCHES.GROUPS).encode("utf-8")
FULL_STAGE_R_SCRIPTS = (answer_script(SEARCH_BODY, "10"), answer_script(SEARCH_BODY, "10"),
                        answer_script(GROUPS_BODY, "1"), answer_script(GROUPS_BODY, "1"))


class LoopbackSequence:
    """The real transport's connection_class: each connection gets the next script's own loopback server. A connection
    beyond the planned scripts is refused before any socket is opened."""

    def __init__(self, pki: TestPki, scripts):
        self.pki, self.scripts, self.servers, self.seen, self.extra = pki, list(scripts), [], [], 0
        self.lock = threading.Lock()

    def __call__(self, host, port, *, timeout, context):
        with self.lock:
            if not self.scripts:
                self.extra += 1
                raise AssertionError("a connection beyond the planned loopback servers")
            server = LoopbackServer(self.pki, self.scripts.pop(0))
            self.servers.append(server)
        return loopback_connection_class(server.port, self.pki.ca_cert, self.seen)(host, port, timeout=timeout, context=context)

    def join(self) -> list[dict]:
        return [server.join() for server in self.servers]


def request_target(state: dict) -> str:
    return state["request"].split(b"\r\n", 1)[0].decode("ascii")


def request_headers(state: dict) -> dict:
    head = state["request"].split(b"\r\n\r\n", 1)[0].decode("ascii").split("\r\n")[1:]
    return {line.split(":", 1)[0].lower(): line.split(":", 1)[1].strip() for line in head}


def url_path(url: str) -> str:
    return "/" + url.split("://", 1)[1].split("/", 1)[1]


class LoopbackCase(RootCase):
    pki: TestPki

    @classmethod
    def setUpClass(cls):
        cls.pki = TestPki()

    @classmethod
    def tearDownClass(cls):
        cls.pki.cleanup()

    def run_capture(self, root: Path, argv: list[str], scripts=()) -> tuple:
        """main() with the real transport over the loopback seam. Returns (code, out, err, sequence, before, after)."""
        sequence = LoopbackSequence(self.pki, scripts)
        transport = TRANSPORT.HttpsTransport(connection_class=sequence)
        before = BATCHES.tree(root)
        with BATCHES.offline_main(root, transport):
            code, out, err = BATCHES.run_main(CAPTURE, argv, root)
        sequence.join()
        return code, out, err, sequence, before, BATCHES.tree(root)


def stage_argv(stage: str, batch_id: str = B2) -> list[str]:
    if stage == "R":
        return ["--stage-r", "--execute", "--batch-id", batch_id]
    return ["--stage-f", "--execute", "--batch-id", batch_id, "--confirmation", str(REPO_ROOT / RECORD_522)]


# ----------------------------------------------------------------------------------------------------------------------
# (1)-(2) The tracked package is the issued and executed b2
# ----------------------------------------------------------------------------------------------------------------------


class TrackedPackage(GuardedCase):
    def test_code_under_test_is_the_code_that_executed_b2(self):
        """The transport, builder and finalizer are byte-identical to the code that executed b2. The capture and validator
        that executed b2 are the git blobs read at EXECUTED_COMMIT, with their pinned SHA-256; the tracked ones are the
        current pinned versions. The current capture is the executed one with exactly the attested-redaction hunk replaced.
        The current validator drops exactly VALIDATOR_REMOVED_LINES from the executed one; its added lines are bounded only by
        CURRENT_VALIDATOR_SHA256 (record 907 B-2)."""
        for name, pin in (("openalex_venue_year_transport.py", TRANSPORT_SHA256), ("build_openalex_venue_year_issuance.py", BUILDER_SHA256),
                          ("finalize_openalex_venue_year.py", FINALIZER_SHA256),
                          ("capture_openalex_venue_year.py", CURRENT_CAPTURE_SHA256), ("validate_manifest.py", CURRENT_VALIDATOR_SHA256),
                          ("redact_venue_year_exclusions.py", REDACTION_SHA256)):
            with self.subTest(script=name):
                self.assertEqual(sha256((SCRIPTS / name).read_bytes()), pin)
        for name, blob, pin in (("capture_openalex_venue_year.py", CAPTURE_GIT_BLOB, CAPTURE_SHA256),
                                ("validate_manifest.py", VALIDATOR_GIT_BLOB, VALIDATOR_SHA256)):
            with self.subTest(executed=name):
                executed = committed("datasets/scripts/" + name, EXECUTED_COMMIT)
                self.assertEqual((git_blob_id(executed), sha256(executed)), (blob, pin))
        executed = committed("datasets/scripts/capture_openalex_venue_year.py", EXECUTED_COMMIT).decode("utf-8")
        current = (SCRIPTS / "capture_openalex_venue_year.py").read_text(encoding="utf-8")
        self.assertEqual(replace_exactly_once(executed, CAPTURE_EXECUTED_PIN_LINES, CAPTURE_CURRENT_PIN_LINES), current,
                         "the current capture is the executed one with only the attested-redaction acceptance added")
        executed = committed("datasets/scripts/validate_manifest.py", EXECUTED_COMMIT).decode("utf-8").splitlines()
        current = (SCRIPTS / "validate_manifest.py").read_text(encoding="utf-8").splitlines()
        removed = [line[2:] for line in difflib.ndiff(executed, current) if line.startswith("- ")]
        self.assertEqual(removed, VALIDATOR_REMOVED_LINES, "the current validator drops no other executed line")

    def test_commit_constants_are_the_sanitized_images_of_the_cited_commits(self):
        """Record 902 item 5: each commit these tests read is the sanitized image of the original commit the records cite."""
        rows = [line.split("\t") for line in tracked_bytes(SANITIZATION_MAP).decode("utf-8").splitlines()]
        self.assertTrue(rows and all(len(row) == 4 for row in rows), "commit-map.tsv has four columns")
        image = {row[0]: row[1] for row in rows}
        for original, sanitized in ((ORIGINAL_DRAFT_COMMIT, DRAFT_COMMIT), (ORIGINAL_EXECUTED_COMMIT, EXECUTED_COMMIT),
                                    (BATCHES.ORIGINAL_B1_COMMIT, BATCHES.B1_COMMIT),
                                    (TRANSPORT_TESTS.ORIGINAL_B1_COMMIT, TRANSPORT_TESTS.B1_COMMIT)):
            with self.subTest(original=original):
                self.assertEqual(image.get(original), sanitized)
                self.assertNotEqual(original, sanitized, "a commit holding the policy file changed its ID")

    def test_identity_is_the_issuance_date_rederivation(self):
        self.assertEqual(BUILDER.PROPOSED, PROPOSED)
        self.assertEqual((B2, EXECUTED["order_id"], EXECUTED["order_path"], EXECUTED["cache_dir"]),
                         ("openalex-venue-year-2026-11-11-b2", "openalex-venue-year-2026-11-11",
                          "datasets/acquisition-orders/openalex-venue-year-2026-11-11.yaml",
                          "datasets/cache/openalex/openalex-venue-year-2026-11-11-b2/"))

    def test_tracked_order_is_issued_with_its_pin_confirmed(self):
        order = tracked_bytes(EXECUTED["order_path"])
        self.assertEqual(sha256(order), CONFIRMED_ORDER_SHA256, "the order is not O' of records 522 and 524")
        check_issued_confirmed_order(self, order, tracked_bytes(CAPTURE.MANIFEST_PATH).decode("utf-8"))
        self.assertEqual(sha256(tracked_bytes(RECORD_513)), RECORD_513_SHA256)

    def test_tracked_manifest_entry_is_executed_and_consumed_with_the_registered_outputs(self):
        manifest = tracked_bytes(CAPTURE.MANIFEST_PATH)
        self.assertEqual(sha256(manifest), EXECUTED_MANIFEST_SHA256, "the manifest is not record 530's registration")
        text = manifest.decode("utf-8")
        check_executed_entry(self, text)
        start, end = BATCHES.b1_entry_span(text)
        self.assertEqual(sha256(text[start:end].encode("utf-8")), BATCHES.B1_SECTION_SHA256, "b1's entry is unchanged")

    def test_the_draft_is_gone_from_the_tree_and_no_second_b2_exists(self):
        manifest = tracked_bytes(CAPTURE.MANIFEST_PATH).decode("utf-8")
        self.assertFalse((REPO_ROOT / PROPOSED["order_path"]).exists(), "the superseded DRAFT order was removed (record 516)")
        self.assertEqual(entries_of(manifest, PROPOSED["batch_id"]), [])
        # Kept from the record 416 DRAFT test (an existence check only; nothing is listed or opened): the never-issued
        # DRAFT id has no batch directory, so nothing ever ran under it.
        self.assertFalse((REPO_ROOT / PROPOSED["cache_dir"]).exists(), "a DRAFT batch has no directory")
        doc = VM.load_yaml_strict(manifest)
        kind = [b["id"] for b in doc["api_capture_batches"] if isinstance(b, dict) and b.get("batch_kind") == "openalex-venue-year"]
        self.assertEqual(kind, [B1, B2])

    def test_registered_values_agree_with_the_tracked_run_records(self):
        for path, pin in ((RECORD_520, RECORD_520_SHA256), (RECORD_522, RECORD_522_SHA256), (RECORD_528, RECORD_528_SHA256)):
            with self.subTest(record=path):
                self.assertEqual(sha256(tracked_bytes(path)), pin)
        confirmation = json.loads(tracked_bytes(RECORD_522))
        self.assertEqual(confirmation, {"schema": "openalex-venue-year-pin-confirmation-v1", "batch_id": B2,
                                        "pinned_source_ids": [SOURCE], "stage_r_report_sha256": STAGE_R_REPORT_SHA256,
                                        "stage_f_plan_sha256": PLAN_SHA256, "confirmed_by": "human"})
        record_520 = tracked_bytes(RECORD_520).decode("utf-8")
        self.assertIn(STAGE_R_REPORT_SHA256, record_520)
        record_528 = tracked_bytes(RECORD_528).decode("utf-8")
        for digest in (PLAN_SHA256, MEMBERSHIP_SHA256, SUMMARY_SHA256, BATCH_RECORD_SHA256, MINIMIZED[0], PROVENANCE[0]):
            self.assertIn(digest, record_528)
        for text in ("32,761,464 bytes; 5,382 lines", "6,148,027 bytes; 5,382 lines", "**5,382 distinct records**",
                     "Batch total 89 of the 112 ceiling", "67 list GETs", "0 single GETs"):
            self.assertIn(text, record_528)
        self.assertIn(EXECUTED_MANIFEST_SHA256, tracked_bytes(RECORD_530_REPORT).decode("utf-8"))


# ----------------------------------------------------------------------------------------------------------------------
# (3) The validator reports b2 NOT_EXECUTABLE / CONSUMED with STRUCTURAL VALIDITY PASS
# ----------------------------------------------------------------------------------------------------------------------


class ValidatorReportsConsumed(GuardedCase):
    def test_validate_text_of_the_tracked_manifest(self):
        check_validator_consumed(self, VM.validate_text(tracked_bytes(CAPTURE.MANIFEST_PATH).decode("utf-8")))

    def test_the_validator_command_output(self):
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            code = VM.main([])  # the default manifest: the tracked one
        text = out.getvalue()
        self.assertEqual(code, 3)
        self.assertEqual(text.splitlines()[0], "STRUCTURAL VALIDITY: PASS")
        self.assertEqual(text.splitlines()[-1], "EXIT CODE: 3")
        lines = text.splitlines()
        self.assertIn(B2_VALIDATOR_LINE, lines)
        blocker = lines[lines.index(B2_VALIDATOR_LINE) + 1]
        self.assertTrue(blocker.startswith(f"    - CONSUMED {B2}: batch_state is EXECUTED and the execution is CONSUMED: "), blocker)
        self.assertIn(CONSUMED_DETAIL, blocker)


# ----------------------------------------------------------------------------------------------------------------------
# (4) The original issued bytes and the whole tracked chain are recoverable from tracked evidence
# ----------------------------------------------------------------------------------------------------------------------


class IssuedBytesRecoverable(GuardedCase):
    def test_reverse_applying_the_524_order_section_gives_the_issued_order(self):
        tracked = tracked_bytes(EXECUTED["order_path"]).decode("utf-8")
        diff = tracked_bytes(DIFF_524).decode("utf-8")
        sections = diff_sections(diff)
        self.assertEqual((sections[0]["old"], sections[0]["new"]),
                         ("order@" + ISSUED_ORDER_SHA256[:8], "order@" + CONFIRMED_ORDER_SHA256[:8]))
        original = recover_issued_order(tracked, diff)
        self.assertEqual(sha256(original.encode("utf-8")), ISSUED_ORDER_SHA256)
        self.assertEqual(apply_section(original, sections[0]), tracked, "the forward change gives O' back")
        changed = [(a, b) for a, b in zip(original.split("\n"), tracked.split("\n")) if a != b]
        self.assertEqual(changed, [("  state: PIN_NOT_CONFIRMED", "  state: CONFIRMED")], "only the order's pin state changed")
        self.assertEqual(VM.load_yaml_strict(original)["order_status"], "ISSUED")

    def test_the_516_order_section_on_the_committed_draft_gives_the_same_bytes(self):
        draft = committed(PROPOSED["order_path"])
        self.assertEqual(sha256(draft), DRAFT_ORDER_SHA256)
        section = section_named(diff_sections(tracked_bytes(DIFF_516).decode("utf-8")), EXECUTED["order_path"])
        issued = apply_section(draft.decode("utf-8"), section)
        self.assertEqual(sha256(issued.encode("utf-8")), ISSUED_ORDER_SHA256)
        self.assertEqual(issued, recover_issued_order(tracked_bytes(EXECUTED["order_path"]).decode("utf-8"),
                                                      tracked_bytes(DIFF_524).decode("utf-8")))

    def test_the_reviewed_builder_reproduces_the_real_issuance_from_the_committed_draft(self):
        self.assertEqual(sha256(tracked_bytes(RECORD_513)), RECORD_513_SHA256)
        filled = issued_package(ISSUANCE_DATE, RECORD_513, RECORD_513_SHA256)
        self.assertEqual({k: sha256(v) for k, v in filled.items()},
                         {"order": ISSUED_ORDER_SHA256, "manifest": ISSUED_MANIFEST_SHA256, "licenses": ISSUED_LICENSES_SHA256})
        self.assertEqual(sha256(tracked_bytes(BUILDER.LICENSES_PATH)), ISSUED_LICENSES_SHA256, "LICENSES.md is unchanged since")
        self.assertEqual(filled["order"].decode("utf-8"),
                         recover_issued_order(tracked_bytes(EXECUTED["order_path"]).decode("utf-8"),
                                              tracked_bytes(DIFF_524).decode("utf-8")))

    def test_the_committed_draft_manifest_plus_the_524_and_530_changes_is_the_tracked_manifest(self):
        draft = committed(CAPTURE.MANIFEST_PATH).decode("utf-8")
        self.assertEqual(sha256(draft.encode("utf-8")), DRAFT_MANIFEST_SHA256)
        name = "b/" + CAPTURE.MANIFEST_PATH
        confirmed = apply_section(draft, section_named(diff_sections(tracked_bytes(DIFF_524).decode("utf-8")), name))
        self.assertEqual(sha256(confirmed.encode("utf-8")), CONFIRMED_MANIFEST_SHA256)
        executed = apply_section(confirmed, section_named(diff_sections(tracked_bytes(DIFF_530).decode("utf-8")), name))
        self.assertEqual(sha256(executed.encode("utf-8")), EXECUTED_MANIFEST_SHA256)
        self.assertEqual(executed.encode("utf-8"), tracked_bytes(CAPTURE.MANIFEST_PATH))
        entry = entries_of(confirmed, B2)[0]
        self.assertEqual((entry["batch_state"], entry["source_pin"]["state"], "execution" in entry), ("ISSUED", "CONFIRMED", False))


# ----------------------------------------------------------------------------------------------------------------------
# (5) b2 never runs again: every stage is refused before any transport, over the loopback seam
# ----------------------------------------------------------------------------------------------------------------------

B2_ENTRY_START = f"  - id: {B2}\n"


def b2_section_edit(manifest_text: str, old: str, new: str) -> str:
    """One exact replacement inside b2's entry only."""
    start = manifest_text.index(B2_ENTRY_START)
    end = manifest_text.index("\n\n", start)
    section = manifest_text[start:end]
    if section.count(old) != 1:
        raise AssertionError(f"{section.count(old)} matches of {old!r} in b2's entry")
    return manifest_text[:start] + section.replace(old, new) + manifest_text[end:]


ROLLBACKS = {  # each a single edit of b2's tracked entry; none may make any stage reachable
    "batch_state back to ISSUED": ("    batch_state: EXECUTED\n", "    batch_state: ISSUED\n"),
    "batch_state back to DRAFT": ("    batch_state: EXECUTED\n", "    batch_state: DRAFT\n"),
    "consumed_state cleared": ("      consumed_state: CONSUMED\n", "      consumed_state: NOT_CONSUMED\n"),
    "Stage F marked not run": ("      stage_f:\n        run_state: COMPLETED\n", "      stage_f:\n        run_state: NOT_RUN\n"),
    "publication withdrawn": ("          state: PUBLISHED\n", "          state: NOT_PUBLISHED\n"),
}


class ConsumedB2NeverRunsAgain(LoopbackCase):
    # Deleted for record 595 finding 1: a test that called CAPTURE.gate(REPO_ROOT, ...) on the real repository root. Had
    # the tracked entry regressed to the ISSUED form, gate() would have gone on to read the private DBLP export or b2's
    # ignored Stage R report. The refusal it showed is covered on temporary roots by the two tests below.

    def test_both_stages_are_refused_through_main_before_any_transport(self):
        root = executed_root(self.tmp)
        for stage in ("R", "F"):
            with self.subTest(stage=stage):
                check_refused_without_transport(self, self.run_capture(root, stage_argv(stage), FULL_STAGE_R_SCRIPTS),
                                                "batch_state is EXECUTED: only an order the human ISSUED is executable")
        self.assertFalse((root / EXECUTED["cache_dir"]).exists())

    def test_no_single_rollback_of_the_tracked_entry_reaches_the_transport(self):
        tracked = tracked_bytes(CAPTURE.MANIFEST_PATH).decode("utf-8")
        for name, (old, new) in ROLLBACKS.items():
            root = executed_root(self.tmp, b2_section_edit(tracked, old, new))
            for stage in ("R", "F"):
                with self.subTest(rollback=name, stage=stage):
                    outcome = self.run_capture(root, stage_argv(stage), FULL_STAGE_R_SCRIPTS)
                    check_refused_without_transport(self, outcome, "")
                    self.assertTrue(("structural validation" in outcome[2]) or ("batch_state is " in outcome[2]), outcome[2])

    def test_the_seam_is_live_so_a_refusal_with_no_server_is_not_vacuous(self):
        """Control: the same harness on a synthetic ISSUED b2 (the builder's, from the committed DRAFT) does reach the
        transport and writes its consumed files, and each assertion of check_refused_without_transport fails on that run
        by its own label once the assertions before it are satisfied."""
        root, identity = issued_root(self.tmp, ISSUANCE_DATE)
        outcome = self.run_capture(root, stage_argv("R", identity["batch_id"]))
        code, _, err, sequence, before, after = outcome
        self.assertEqual((code, sequence.extra, sequence.servers), (EXIT_STOPPED, 1, []), err)
        self.assertNotEqual(after, before, "the stopped Stage R wrote its consumed files")
        with self.assertRaisesRegex(AssertionError, failing("refused exit")):
            check_refused_without_transport(self, outcome, "")
        refusal = "REFUSED before any network use: batch_state is EXECUTED"
        with self.assertRaisesRegex(AssertionError, failing("refusal reason")):
            check_refused_without_transport(self, (EXIT_REFUSED, "", refusal, LoopbackSequence(self.pki, ()), before, before),
                                            "structural validation")
        with self.assertRaisesRegex(AssertionError, failing("no transport")):
            check_refused_without_transport(self, (EXIT_REFUSED, "", refusal, sequence, before, before), "batch_state")
        with self.assertRaisesRegex(AssertionError, failing("root unchanged")):
            check_refused_without_transport(self, (EXIT_REFUSED, "", refusal, LoopbackSequence(self.pki, ()), before, after),
                                            "batch_state")


# ----------------------------------------------------------------------------------------------------------------------
# The checks bite: each fails on an in-memory mutation of its input, at the assertion it names (record 595 finding 4)
# ----------------------------------------------------------------------------------------------------------------------

ENTRY_MUTATIONS = [  # (old, new, the label of the assertion that must fail); each old occurs once in b2's entry
    ("batch_state: EXECUTED", "batch_state: ISSUED", "entry identity"),
    ('until: "2026-11-26"', 'until: "2026-11-27"', "entry retention"),
    ("pinned_source_ids: [S4210231368]", "pinned_source_ids: [S1]", "entry source pin"),
    ("consumed_state: CONSUMED", "consumed_state: OPEN", "consumed"),
    (RECORD_528_SHA256, "4" * 64, "consumed"),
    ("accounted: 22", "accounted: 21", "stage_r run"),
    (STAGE_R_REPORT_SHA256, "5" * 64, "stage_r report"),
    (RECORD_520_SHA256, "6" * 64, "stage_r run report"),
    ("list_get_attempts: 67", "list_get_attempts: 68", "stage_f run"),
    ("header_stated: 67", "header_stated: 66", "stage_f run"),
    (PLAN_SHA256, "2" * 64, "stage_f plan"),
    (SUMMARY_SHA256, "3" * 64, "stage_f summary"),
    ("normalizer_version: openalex-venue-year-minimize-v1", "normalizer_version: openalex-venue-year-minimize-v2",
     "publication state"),
    (BATCH_RECORD_SHA256, "0" * 64, "batch record"),
    (MINIMIZED[0], MINIMIZED[0][:-1] + "0", "minimized"),
    ("bytes: 32761464", "bytes: 32761465", "minimized"),
    (PROVENANCE[0], PROVENANCE[0][:-1] + "0", "provenance"),
    ("bytes: 6148027", "bytes: 6148028", "provenance"),
    ("distinct_records: 5382", "distinct_records: 5381", "distinct records"),
    (MEMBERSHIP_SHA256, "1" * 64, "membership"),
    ("max_credits_total: 112", "max_credits_total: 113", "credit total"),
]


class ChecksBite(GuardedCase):
    def setUp(self):
        self.order = tracked_bytes(EXECUTED["order_path"])
        self.manifest = tracked_bytes(CAPTURE.MANIFEST_PATH).decode("utf-8")

    def assert_fails_at(self, name: str, check, *args):
        with self.assertRaisesRegex(AssertionError, failing(name)):
            check(self, *args)

    def test_controls_pass_unmutated(self):
        check_issued_confirmed_order(self, self.order, self.manifest)
        check_executed_entry(self, self.manifest)
        check_validator_consumed(self, VM.validate_text(self.manifest))

    def test_order_checks_bite_on_a_wrong_state_or_pin(self):
        for name, order, manifest in (
                ("order source pin", self.order.replace(b"  state: CONFIRMED\n", b"  state: PIN_NOT_CONFIRMED\n"), self.manifest),
                ("order identity", self.order.replace(b"order_status: ISSUED", b"order_status: DRAFT"), self.manifest),
                ("order executor", self.order.replace(b'until: "2026-11-26"', b'until: "2026-11-27"'), self.manifest),
                ("manifest pin of the order", self.order + b"\n", self.manifest),
                ("manifest pin of the order", self.order, b2_section_edit(self.manifest, CONFIRMED_ORDER_SHA256, ISSUED_ORDER_SHA256))):
            with self.subTest(expected=name):
                self.assert_fails_at(name, check_issued_confirmed_order, order, manifest)

    def test_entry_checks_bite_on_each_registered_value(self):
        for old, new, name in ENTRY_MUTATIONS:
            with self.subTest(old=old[:24], expected=name):
                self.assert_fails_at(name, check_executed_entry, b2_section_edit(self.manifest, old, new))
        # "lines: 5382" occurs twice in b2's entry (minimized, then provenance): change each occurrence alone.
        start = self.manifest.index(B2_ENTRY_START)
        first = self.manifest.index("lines: 5382", start)
        second = self.manifest.index("lines: 5382", first + 1)
        for at, name in ((first, "minimized"), (second, "provenance")):
            with self.subTest(lines=name):
                self.assert_fails_at(name, check_executed_entry,
                                     self.manifest[:at] + "lines: 5381" + self.manifest[at + len("lines: 5382"):])

    def test_validator_checks_bite_on_a_changed_state(self):
        for old, new in (("consumed_state: CONSUMED", "consumed_state: OPEN"), ("batch_state: EXECUTED", "batch_state: ISSUED")):
            with self.subTest(old=old):
                self.assert_fails_at("structural", check_validator_consumed, VM.validate_text(b2_section_edit(self.manifest, old, new)))
        # Readiness, shown on in-memory edits of the tracked result, since any edit of the EXECUTED entry fails structure.
        result = VM.validate_text(self.manifest)
        b2_index = [r.batch_id for r in result.venue_year_readiness].index(B2)
        b1_index = [r.batch_id for r in result.venue_year_readiness].index(B1)
        record = result.venue_year_readiness[b2_index]
        blocker = record.blockers[0]
        for name, index, edited in (
                ("b2 readiness", b2_index, dataclasses.replace(record, stage_f="NO_VALIDATOR_BLOCKER")),
                ("b2 blockers", b2_index, dataclasses.replace(record, blockers=[dataclasses.replace(blocker, kind="PIN_NOT_CONFIRMED")])),
                ("b2 blockers", b2_index, dataclasses.replace(record, blockers=[blocker, blocker])),
                ("b2 consumed form", b2_index, dataclasses.replace(record, blockers=[dataclasses.replace(
                    blocker, detail="batch_state is EXECUTED and the execution is CONSUMED: Stage R ran once and stopped.")])),
                ("b1 readiness", b1_index, dataclasses.replace(result.venue_year_readiness[b1_index], stage_r="NO_VALIDATOR_BLOCKER"))):
            with self.subTest(expected=name):
                doctored = copy.copy(result)
                doctored.venue_year_readiness = list(result.venue_year_readiness)
                doctored.venue_year_readiness[index] = edited
                self.assert_fails_at(name, check_validator_consumed, doctored)
        doctored = copy.copy(result)
        doctored.issues = [VM.Issue("TE587_STAND_IN", "manifest", "an in-memory issue")]
        self.assert_fails_at("structural", check_validator_consumed, doctored)

    def test_the_private_read_guard_bites_directly_and_through_the_overlay_fallback(self):
        """The guard refuses before any byte is read, so b2's real files are never opened here."""
        private = [EXECUTED["cache_dir"] + "batch-record.json", MINIMIZED_PATH, POLICY["dblp_side"]["path"],
                   "./" + MINIMIZED_PATH, MINIMIZED_PATH.replace("datasets/cache/", "datasets//cache/"),
                   MINIMIZED_PATH.replace("datasets/cache/", "datasets/te587/../cache/"), str(REPO_ROOT / MINIMIZED_PATH)]
        for path in private:
            with self.subTest(path=path):
                for reader in (VM.repo_file_sha256, VM.default_path_exists):
                    with self.assertRaisesRegex(AssertionError, "private path refused"):
                        reader(path)
        for path in ("datasets/cache-te587/x", CAPTURE.MANIFEST_PATH, "/elsewhere/datasets/cache/x"):
            self.assertFalse(_private(path), path)
        self.assertEqual(len(DENIED), 2 * len(private))
        DENIED.clear()
        with tempfile.TemporaryDirectory(prefix="te587-") as tmp, BATCHES.overlay(VM, Path(tmp)):
            for reader in (VM.repo_file_sha256, VM._repo_yaml, VM.default_path_exists):
                with self.subTest(reader=reader.__name__), self.assertRaisesRegex(AssertionError, "private path refused"):
                    reader(MINIMIZED_PATH)
        self.assertEqual(len(DENIED), 3)
        DENIED.clear()  # expected attempts: the guarded tearDown would otherwise fail this test
        self.assertIsNotNone(VM.repo_file_sha256(CAPTURE.MANIFEST_PATH), "a tracked path is still readable")

    def test_recovery_bites_on_a_mutated_order_or_diff(self):
        tracked = self.order.decode("utf-8")
        diff = tracked_bytes(DIFF_524).decode("utf-8")
        with self.assertRaisesRegex(DiffMismatch, "does not match"):  # the CONFIRMED line O' must hold is gone
            recover_issued_order(tracked.replace("  state: CONFIRMED\n", "  state: CONFIRMEd\n"), diff)
        with self.assertRaisesRegex(DiffMismatch, "does not match"):  # a context line moved
            recover_issued_order("# an added first line\n" + tracked, diff)
        wrong = recover_issued_order(tracked, diff.replace("-  state: PIN_NOT_CONFIRMED", "-  state: PIN_NOT_CONFIRMEd", 1))
        self.assertNotEqual(sha256(wrong.encode("utf-8")), ISSUED_ORDER_SHA256)
        wrong = recover_issued_order(tracked.replace("order_status: ISSUED", "order_status: DRAFT"), diff)
        self.assertNotEqual(sha256(wrong.encode("utf-8")), ISSUED_ORDER_SHA256)


# ----------------------------------------------------------------------------------------------------------------------
# (6) Historical: the committed DRAFT of record 416 (commit a57de70e) is refused
# ----------------------------------------------------------------------------------------------------------------------


class HistoricalDraft(RootCase):
    def test_the_committed_draft_is_the_reviewed_one_and_not_executable(self):
        order_text, manifest_text, licenses_text = draft_inputs()
        self.assertEqual((sha256(order_text.encode("utf-8")), sha256(manifest_text.encode("utf-8"))),
                         (DRAFT_ORDER_SHA256, DRAFT_MANIFEST_SHA256))
        BUILDER.check_draft(order_text, manifest_text, licenses_text)  # the builder accepts exactly this DRAFT
        entry = entries_of(manifest_text, PROPOSED["batch_id"])[0]
        self.assertEqual((entry["batch_state"], entry["order_id"], entry["order"], entry["cache_dir"]),
                         ("DRAFT", PROPOSED["order_id"], {"path": PROPOSED["order_path"], "sha256": DRAFT_ORDER_SHA256},
                          PROPOSED["cache_dir"]))
        self.assertNotIn("issuance", entry)
        result = BATCHES.validate(draft_root(self.tmp))
        self.assertTrue(result.structural_pass, [str(i) for i in result.issues])
        self.assertEqual(readiness(result), {B1: BATCHES.B1_READINESS[1:],
                                             PROPOSED["batch_id"]: ("NOT_EXECUTABLE", "NOT_EXECUTABLE", DRAFT_BLOCKERS)})

    def test_both_stages_of_the_draft_b2_are_refused_before_any_transport(self):
        root = draft_root(self.tmp)
        confirmation = self.tmp / "confirmation.json"
        confirmation.write_text("{}", encoding="utf-8")
        for argv in (["--stage-r", "--execute", "--batch-id", PROPOSED["batch_id"]],
                     ["--stage-f", "--execute", "--batch-id", PROPOSED["batch_id"], "--confirmation", str(confirmation)]):
            with self.subTest(argv=argv):
                transport = BATCHES.FakeTransport()
                with BATCHES.offline_main(root, transport):
                    code, out, err = BATCHES.run_main(CAPTURE, argv, root)
                self.assertEqual((code, out, transport.calls), (EXIT_REFUSED, "", []))
                self.assertIn("batch_state is DRAFT", err)
        self.assertFalse((root / PROPOSED["cache_dir"]).exists())
        with BATCHES.overlay(VM, root), self.assertRaises(CAPTURE.Refusal):
            CAPTURE.gate(root, "R", PROPOSED["batch_id"])


# ----------------------------------------------------------------------------------------------------------------------
# (7) Historical: the builder's ISSUED b2 from the committed DRAFT, beside the EXECUTED b1
# ----------------------------------------------------------------------------------------------------------------------


class IssuedPackage(RootCase):
    def test_issued_b2_validates_with_only_pin_not_confirmed_and_leaves_the_rest_of_the_manifest_alone(self):
        draft_manifest = draft_inputs()[1]
        start, end = BUILDER.manifest_section(draft_manifest)
        for date in ISSUANCE_DATES:
            with self.subTest(date=date):
                root, identity = issued_root(self.tmp, date)
                manifest = (root / CAPTURE.MANIFEST_PATH).read_text(encoding="utf-8")
                istart, iend = BUILDER.manifest_section(manifest)
                self.assertEqual((manifest[:istart], manifest[iend:]), (draft_manifest[:start], draft_manifest[end:]),
                                 "the issuance changes only b2's section")
                b1_start, b1_end = BATCHES.b1_entry_span(manifest)
                self.assertEqual(sha256(manifest[b1_start:b1_end].encode("utf-8")), BATCHES.B1_SECTION_SHA256)
                result = BATCHES.validate(root)
                self.assertTrue(result.structural_pass, [str(i) for i in result.issues])
                self.assertEqual([str(i) for i in result.issues], [])
                self.assertEqual(readiness(result), {B1: BATCHES.B1_READINESS[1:],
                                                     identity["batch_id"]: ("NO_VALIDATOR_BLOCKER", "NOT_EXECUTABLE", ["PIN_NOT_CONFIRMED"])})
                entry = BATCHES.entry_of(root, identity["batch_id"])
                order = VM.load_yaml_strict((root / identity["order_path"]).read_text(encoding="utf-8"))
                self.assertEqual((entry["batch_state"], entry["order_id"], entry["order"]["path"], entry["cache_dir"]),
                                 ("ISSUED", identity["order_id"], identity["order_path"], identity["cache_dir"]))
                self.assertEqual(entry["order"]["sha256"], sha256((root / identity["order_path"]).read_bytes()))
                self.assertEqual((order["order_status"], order["batch_id"], order["destination"], order["executor"]),
                                 ("ISSUED", identity["batch_id"], identity["cache_dir"], EXECUTOR))
                self.assertEqual(entry["issuance"]["human_order"], {"path": SYNTHETIC_RECORD, "sha256": sha256(SYNTHETIC_RECORD_BYTES)})
                self.assertEqual(str(entry["retention"]["until"]), RETENTION)
                if date != ISSUANCE_DATES[0]:
                    self.assertNotIn(PROPOSED["order_id"], manifest[istart:iend])
                    self.assertNotIn(PROPOSED["order_id"], (root / identity["order_path"]).read_text(encoding="utf-8"))
                # Every gate before the network passes: the gate stops only at the private export the root does not hold.
                with BATCHES.overlay(VM, root), self.assertRaises(FileNotFoundError) as caught:
                    CAPTURE.gate(root, "R", identity["batch_id"])
                self.assertEqual(caught.exception.filename, str(root / POLICY["dblp_side"]["path"]))
                with BATCHES.overlay(VM, root), self.assertRaises(CAPTURE.Refusal) as refused:
                    CAPTURE.gate(root, "R", B1)
                self.assertIn("batch_state is EXECUTED", str(refused.exception))

    def test_b2_citing_b1s_issuance_record_is_refused_by_the_builder_and_the_validator(self):
        """D12 BD-1 on the real b2: record 206 (b1's issuance and ruling record) cannot be b2's."""
        with self.assertRaises(BUILDER.Refusal):
            issued_package(ISSUANCE_DATES[0], BATCHES.RECORD_206, BATCHES.RECORD_206_SHA256)
        with self.assertRaises(BUILDER.Refusal):  # a copy of 206 under another path, caught by its sha256
            issued_package(ISSUANCE_DATES[0], SYNTHETIC_RECORD, BATCHES.RECORD_206_SHA256)
        root, identity = issued_root(self.tmp, ISSUANCE_DATES[0])
        own = f"{{path: {SYNTHETIC_RECORD}, sha256: {sha256(SYNTHETIC_RECORD_BYTES)}}}"
        reused = f"{{path: {BATCHES.RECORD_206}, sha256: {BATCHES.RECORD_206_SHA256}}}"
        order_path = root / identity["order_path"]
        order_path.write_bytes(order_path.read_bytes().replace(own.encode(), reused.encode()))
        manifest_path = root / CAPTURE.MANIFEST_PATH
        manifest = manifest_path.read_text(encoding="utf-8")
        start, end = BUILDER.manifest_section(manifest)
        section = manifest[start:end]
        self.assertEqual(section.count(own), 2, "the issuance record and the ruling")
        section = section.replace(own, reused)
        old_pin = BATCHES.entry_of(root, identity["batch_id"])["order"]["sha256"]
        section = section.replace(old_pin, sha256(order_path.read_bytes()))
        manifest_path.write_text(manifest[:start] + section + manifest[end:], encoding="utf-8")
        result = BATCHES.validate(root)
        self.assertFalse(result.structural_pass)
        self.assertIn("OPENALEX_VENUE_YEAR_AUTHORITY_REUSE", {i.code for i in result.issues})
        with BATCHES.overlay(VM, root), self.assertRaises(CAPTURE.Refusal):
            CAPTURE.gate(root, "R", identity["batch_id"])


# ----------------------------------------------------------------------------------------------------------------------
# (8) Historical: Stage R of a synthetic ISSUED b2 by the code that executed b2, over loopback TLS
# ----------------------------------------------------------------------------------------------------------------------


class IssuedStageROverLoopbackTls(LoopbackCase):
    def run_stage_r(self, root: Path, batch_id: str, scripts) -> tuple[int, str, str, LoopbackSequence]:
        sequence = LoopbackSequence(self.pki, scripts)
        transport = TRANSPORT.HttpsTransport(connection_class=sequence)
        with BATCHES.offline_main(root, transport):
            code, out, err = BATCHES.run_main(CAPTURE, ["--stage-r", "--execute", "--batch-id", batch_id], root)
        return code, out, err, sequence

    def test_full_stage_r_of_the_issued_b2_beside_b1(self):
        expected_targets = [f"GET {url_path(url)} HTTP/1.1" for _, url in CAPTURE.stage_r_urls(POLICY, [SOURCE])]
        self.assertEqual(len(expected_targets), 4)
        for date in ISSUANCE_DATES:
            with self.subTest(date=date):
                root, identity = issued_root(self.tmp, date)
                batch_id, stage = identity["batch_id"], root / identity["cache_dir"] / "stage-r"
                b1_before = BATCHES.tree(root / B1_DIR)
                code, out, err, sequence = self.run_stage_r(root, batch_id, FULL_STAGE_R_SCRIPTS)
                states = sequence.join()
                self.assertEqual((code, err), (EXIT_OK, ""), out)
                self.assertEqual((len(states), sequence.extra, sequence.scripts), (4, 0, []))
                self.assertEqual([s["errors"] for s in states], [[]] * 4)
                self.assertEqual([request_target(s) for s in states], expected_targets)
                for state in states:
                    headers = request_headers(state)
                    self.assertEqual((headers["host"], headers["connection"], headers["accept-encoding"]),
                                     ("api.openalex.org", "close", "identity"))
                    self.assertTrue(state["client_closed"], "the client closes every connection")
                self.assertEqual({(s["host"], s["port"], s["check_hostname"]) for s in sequence.seen}, {("api.openalex.org", 443, True)})
                report = json.loads((stage / CAPTURE.STAGE_R_REPORT).read_bytes())
                marker = json.loads((stage / CAPTURE.MARKER).read_bytes())
                log_text = (stage / CAPTURE.REQUESTS).read_text(encoding="utf-8")
                self.assertEqual((report["batch_id"], report["stopped_by"], report["get_attempts"], report["credits_used_total"]),
                                 (batch_id, None, 4, 22))
                self.assertEqual(report["credits_header_observed_total"], 22)
                self.assertEqual([c["source_id"] for c in report["candidates"]], [SOURCE])
                # Record 902: this run uses the current capture, so the marker names its current pin.
                self.assertEqual((marker["batch_id"], marker["stage"], marker["script_sha256"]), (batch_id, "R", CURRENT_CAPTURE_SHA256))
                self.assertEqual(marker["transport_sha256"], TRANSPORT_SHA256)
                self.assertEqual([json.loads(line)["outcome"] for line in log_text.splitlines()], ["HTTP_200"] * 4)
                for marker_text in RESPONSE_MARKERS:
                    self.assertNotIn(marker_text, log_text)
                    self.assertNotIn(marker_text, json.dumps(report))
                stage_files = {path.name: path.read_bytes() for path in stage.iterdir()}
                check_no_b1_content(self, stage_files)
                # The leak check bites: b1 stand-in content embedded, in memory, into this run's real Stage R report.
                self.assertTrue(all(B1.encode() in data for data in B1_STAND_INS.values()))
                for name, data in B1_STAND_INS.items():
                    leaked = dict(stage_files)
                    leaked[CAPTURE.STAGE_R_REPORT] = stage_files[CAPTURE.STAGE_R_REPORT] + data
                    with self.subTest(embedded=name), self.assertRaisesRegex(AssertionError, failing("no b1 content")):
                        check_no_b1_content(self, leaked)
                self.assertEqual(BATCHES.tree(root / B1_DIR), b1_before, "b1's files are byte-identical")
                self.assertEqual(sorted(p.name for p in (root / "datasets/cache/openalex").iterdir()),
                                 sorted([batch_id, B1]))
                # b2 is consumed by its own files: a second Stage R is refused before any connection.
                code, _, err, again = self.run_stage_r(root, batch_id, FULL_STAGE_R_SCRIPTS)
                self.assertEqual((code, again.servers, again.extra), (EXIT_REFUSED, [], 0))
                self.assertIn("already ran", err)
                # The finalizer reads b2's own directory and agrees with the report.
                with BATCHES.offline_main(root, BATCHES.FakeTransport()):
                    code, _, err = BATCHES.run_main(FINALIZE, ["--finalize", "--batch-id", batch_id], root)
                self.assertEqual(code, EXIT_OK, err)
                record = json.loads((root / identity["cache_dir"] / "batch-record.json").read_bytes())
                self.assertEqual((record["batch_id"], record["stage_r"]["attempted"], record["stage_r"]["accepted"],
                                  record["stage_r"]["credits_used"]), (batch_id, 4, 4, 22))
                self.assertEqual(BATCHES.tree(root / B1_DIR), b1_before)

    def test_b1_failure_signature_stops_the_issued_b2_at_r1_and_consumes_it(self):
        """b2 stopped as b1 was (a truncated body after the headers, record 233): one connection, PROTOCOL_ERROR at R1,
        0 credits accounted beside 10 header-stated (BD-2 keeps them apart), and the stage is consumed."""
        root, identity = issued_root(self.tmp, ISSUANCE_DATES[-1])
        batch_id, stage = identity["batch_id"], root / identity["cache_dir"] / "stage-r"
        code, _, err, sequence = self.run_stage_r(root, batch_id, [truncated_script])
        states = sequence.join()
        self.assertEqual((code, len(states), sequence.extra), (EXIT_STOPPED, 1, 0), err)
        report = json.loads((stage / CAPTURE.STAGE_R_REPORT).read_bytes())
        self.assertEqual(report["stopped_by"], {"outcome": "PROTOCOL_ERROR", "seq": 1})
        self.assertEqual((report["get_attempts"], report["credits_used_total"], report["credits_header_observed_total"]), (1, 0, 10))
        self.assertEqual((report["stop_diagnostics"]["failure_class"], report["stop_diagnostics"]["failure_phase"]),
                         ("IncompleteBody", "body"))
        for marker_text in RESPONSE_MARKERS:
            self.assertNotIn(marker_text, json.dumps(report))
        code, _, err, again = self.run_stage_r(root, batch_id, FULL_STAGE_R_SCRIPTS)
        self.assertEqual((code, again.servers), (EXIT_REFUSED, []))
        self.assertIn("already ran", err)


if __name__ == "__main__":
    unittest.main()
