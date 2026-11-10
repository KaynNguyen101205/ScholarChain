"""Phase 4K work order 4K-VAL-DSE-5: the orcid-works-anchor validator rules, the DRAFT manifest entry and the DRAFT refusal.

4K-ISSUE-DSE-7 (human order docs/agent-runs/phase-04/phase-4k/11-order-rulings-and-issuance.txt item 5): the tracked entry and order
are now ISSUED, with the issuance block naming order 11 and the documentation items HUMAN_RULING with record 12 as the resolution.
Tests whose premise was "the real tree is DRAFT" now either check the ISSUED form, or build the DRAFT form IN MEMORY
(_draft_in_memory) or in a workspace copy. No test runs --execute against the real tree: the real tree gets --plan and
evaluate_gates only.

4K-POST-DSE-8 (human order docs/agent-runs/phase-04/phase-4k/15-order-post-run.txt): the tracked entry is now EXECUTED and
CONSUMED, with the execution record, the batch-record pin and the registered projection fixture. The DRAFT and ISSUED forms are
PRE-RUN forms: in memory they drop those three (_pre_run), and they are validated against the samples tree without the fixture
files (_validate), because no projection existed before the run.

Authority: the human order docs/agent-runs/phase-04/phase-4k/07-order-docs-and-validator.txt item 3, under record 06 and the
ratified DEC-3 scope. Every test is PROCESS: offline, under the fail-hard network guard of the 4I fixtures. No socket, no name
resolution, nothing under datasets/cache/ is read, listed or created.

No-echo rule (the 4I rule of orcid_works_fixtures.py): an assertion on real cohort iDs, their hashes, real anchor DOIs, tool output or
capture output uses assertTrue/assertFalse with a fixed "<no values>" message, so a failure message cannot echo those values.
"""
from __future__ import annotations

import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import contextlib
import copy
import hashlib
import io
import os
import re
import runpy
import sys
import unittest
from unittest import mock

import dataset_test_support as support
from dataset_test_support import vm

import capture_orcid_anchor_batch as cap
import openalex_venue_year_states as venue_year_states
import orcid_anchor_fixtures as afx
import orcid_works_fixtures as fx
import project_orcid_anchor as proj
import select_orcid_anchor_cohort as cohort_rules

BATCH = "orcid-works-anchor-2026-11-06-b1"
FROZEN = "bc2156e5d3c3b32584ec5d9fd61a49bc9103411dd56668c18facddbca4840f35"
PILOT_PAIR = "bf0020a7f9bb776156c81e81b94f19538f2ca465e036fb8afe10eb8f9410ddfe"
ANCHOR_LIST = "4d1387f38e19dab6918a33bc739164cd27532969851533e988f857e85ab5c327"
CUTOFF = "2026-11-30 23:59 America/Chicago"
MIB = 1048576
ORCID_SHAPE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]")
DRAFT_ORDER_REASON = "order order_status is 'DRAFT', not ISSUED: only the human issues this order (a DRAFT order is never executable)"
DRAFT_ENTRY_REASON = "the manifest batch is not ISSUED"
# 4K-CAP-DSE-6 (decision 3(i)): the capture's in-process validator gate adds this reason for the tracked DRAFT entry.
DRAFT_VERDICT_REASON = (f"validator verdict: batch {BATCH} is NOT_EXECUTABLE with 2 blockers (NOT_ISSUED, OPEN_DOCUMENTATION_ITEMS); "
                        "the capture requires NO_VALIDATOR_BLOCKER with zero blockers")
# The 69 lines of the historical 4I entry (its comment block through g2_status), hashed at HEAD 27ec567 before this work order.
PILOT_ENTRY_SHA256 = "f4354478e8dcec5df1adb291b37411796c8901fd05033237ac38389e8a77a3e5"
R2_BASELINE = support.REPO_ROOT / "docs/agent-runs/phase-04/phase-4k/gates/check-package-r2/validate-manifest.out.txt"
# Test-only stand-ins for a human issuing order and a ruling record: existing tracked files, used IN MEMORY ONLY to show the form
# that ISSUED needs. Neither is an issuing order or a ruling, and nothing here is written to the repository.
STAND_IN = "docs/agent-runs/phase-04/phase-4k/07-order-docs-and-validator.txt"
# 4K-POST-DSE-8: the human's post-run report (order 15) and the human-reported batch-record hash, verified offline in step 1(a).
POST_RUN_ORDER = {"path": "docs/agent-runs/phase-04/phase-4k/15-order-post-run.txt",
                  "sha256": "2acee95f5d3555b31134653cff1ae2474fe20fc4bc54da57a1c13dfae574592d"}
BATCH_RECORD_SHA256 = "54eca6fc373b767245d848f54eb0b071460c86c419538672b84ea5595643520f"


def _sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _entry(doc: dict) -> dict:
    return next(item for item in doc[vm.API_BATCH_KEY] if item.get("batch_kind") == vm.OA_BATCH_KIND)


def _pre_run(doc: dict) -> dict:
    """4K-POST-DSE-8: drop what exists only after the run: the execution record, the batch-record pin, DEC-3's new_batch.batch_state
    and the projection fixture's real_samples entries."""
    entry = _entry(doc)
    entry.pop("execution", None)
    entry.pop("batch_record", None)
    entry.pop("deletion", None)  # 4K-RET-DSE-12: the deletion block exists only after the run
    _new_batch(doc).pop("batch_state", None)
    doc["real_samples"] = [item for item in doc["real_samples"] if item.get("sample_kind") != vm.OP_SAMPLE_KIND]
    return doc


def _validate(doc: dict) -> "vm.ValidationResult":
    """The validator over the tracked samples tree, without the projection fixture files when the document registers none."""
    if any(item.get("sample_kind") == vm.OP_SAMPLE_KIND for item in doc.get("real_samples") or []):
        return support.validate(doc)
    return support.validate(doc, {path: data for path, data in support.samples().items() if not path.startswith(vm.OP_SAMPLES_PREFIX)})


def _codes(doc: dict) -> list[str]:
    return sorted({issue.code for issue in _validate(doc).issues})


def _new_batch(doc: dict) -> dict:
    return doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]["scoped_choice"]["k3_decision"]["new_batch"]


def _real_order() -> dict:
    return vm.load_yaml_strict((support.REPO_ROOT / vm.OA_ORDER_PATH).read_text(encoding="utf-8"))


def _stand_in() -> dict:
    return {"path": STAND_IN, "sha256": _sha((support.REPO_ROOT / STAND_IN).read_bytes())}


_REAL_OS_OPEN = os.open


def _no_create_open(path, flags, *args, **kwargs):
    """os.open that fails hard on any file creation, so a real-tree test cannot create a marker or a log even if a gate regressed."""
    if flags & os.O_CREAT:
        raise AssertionError("a file was created")
    return _REAL_OS_OPEN(path, flags, *args, **kwargs)


def _draft_in_memory():
    """4K-ISSUE-DSE-7: the full DRAFT form, IN MEMORY ONLY (the tracked tree is ISSUED): the entry, DEC-3 and the order (served to the
    validator through a patched reader) say DRAFT, with no issuance block and the documentation items OPEN with no resolution."""
    doc = _pre_run(support.real_manifest())
    entry = _entry(doc)
    entry.update(batch_state="DRAFT", note=vm.OA_NOTES["DRAFT"])
    entry.pop("issuance")
    entry["open_documentation_items"]["items_state"] = "OPEN"
    entry["open_documentation_items"].pop("resolution")
    _new_batch(doc)["order_status"] = "DRAFT"
    order = _real_order()
    order["order_status"] = "DRAFT"
    order.pop("issuance")
    order["open_documentation_items"]["status"] = "OPEN"
    order["open_documentation_items"].pop("resolution")
    return doc, order



# U4 option A2: the manifest now also holds an openalex-venue-year entry whose order the validator reads through _repo_yaml. A
# patched reader substitutes the ORCID anchor order only, at its own path, and leaves every other path to the real reader.
_REAL_REPO_YAML = vm._repo_yaml


def _orcid_order_reader(order):
    return lambda path: order if path == vm.OA_ORDER_PATH else _REAL_REPO_YAML(path)

def _codes_with_order(doc: dict, order: dict) -> list[str]:
    with mock.patch.object(vm, "_repo_yaml", _orcid_order_reader(order)):
        return _codes(doc)


def _issued_in_memory(resolution_state: str = "HUMAN_RULING"):
    """The full ISSUED form, IN MEMORY ONLY: the entry, DEC-3 and (through a patched reader) the order all say ISSUED."""
    doc = _pre_run(support.real_manifest())
    entry = _entry(doc)
    entry.update(batch_state="ISSUED", note=vm.OA_NOTES["ISSUED"], issuance={"human_order": _stand_in()})
    entry["open_documentation_items"].update(items_state=resolution_state, resolution=_stand_in())
    _new_batch(doc)["order_status"] = "ISSUED"
    order = _real_order()
    order["order_status"] = "ISSUED"
    order["issuance"] = {"human_order": _stand_in()}
    order["open_documentation_items"]["status"] = resolution_state
    return doc, order


class Guarded(unittest.TestCase):
    """Every test runs under the fail-hard network guard of the 4I fixtures."""

    def setUp(self):
        self._guard = fx.start_network_guard()
        self.addCleanup(fx.stop_network_guard, self._guard)


# ---------------------------------------------------------------------------------------------
# Item 2: the DRAFT registration
# ---------------------------------------------------------------------------------------------


class Registration(Guarded):
    def test_the_valid_issued_registration_passes_and_every_source_stays_blocked(self):
        doc = support.real_manifest()
        result = support.validate(doc)
        self.assertEqual([], [issue.code for issue in result.issues])
        self.assertEqual(vm.EXIT_READINESS_BLOCKED, result.exit_code)
        self.assertEqual({"dblp": "BLOCKED", "openalex": "BLOCKED", "crossref": "BLOCKED", "orcid": "BLOCKED"},
                         {source: item.state for source, item in result.readiness.items()})
        self.assertEqual(30, len(result.readiness["orcid"].blockers))
        self.assertEqual({"bulk_extract": "BLOCKED", "live_api": "BLOCKED"}, result.readiness["orcid"].modes)
        decision = doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]
        self.assertEqual("DECIDED_BATCH_SCOPE_ONLY", decision["status"])
        self.assertEqual("BLOCKED", decision["scoped_choice"]["access_state"])

    def test_the_entry_is_executed_and_repeats_every_coded_value(self):
        """4K-POST-DSE-8: the entry is EXECUTED and CONSUMED and keeps every ISSUED value, the issuance block included."""
        entry = _entry(support.real_manifest())
        # 4K-RET-DSE-11 step B: the entry carries the human-confirmed deletion block, so every key is present again.
        self.assertEqual(vm.OA_BATCH_KEYS, set(entry))
        self.assertEqual(vm.OA_REQUIRED_KEYS | {"issuance", "execution", "batch_record", "deletion"}, set(entry))
        self.assertEqual((BATCH, "orcid-works-anchor-2026-11-06", "EXECUTED"), (entry["id"], entry["order_id"], entry["batch_state"]))
        self.assertEqual({"path": vm.OA_ORDER_PATH, "sha256": _sha((support.REPO_ROOT / vm.OA_ORDER_PATH).read_bytes())}, entry["order"])
        self.assertEqual({"sha256": FROZEN, "size": 12, "rule_version": "orcid-anchor-cohort-v1"}, entry["cohort"])
        self.assertEqual({"rule": "K-3e (i)", "size": 2, "pilot_pair_sha256": PILOT_PAIR}, entry["excluded_pilot_slots"])
        self.assertEqual(vm.OA_BOUNDS, entry["bounds"])
        self.assertEqual((12, 1, 1, 0, 5.0, 15.0, 30.0, 60.0, MIB, 12 * MIB), tuple(entry["bounds"][key] for key in (
            "n", "gets_per_record", "concurrency", "retries", "min_seconds_between_request_starts", "connect_timeout_seconds",
            "read_timeout_seconds", "request_deadline_seconds", "max_body_bytes_per_request", "max_cumulative_body_bytes")))
        self.assertEqual(vm.OA_PROJECTION, entry["projection"])
        self.assertEqual(CUTOFF, entry["retention"]["cutoff"])
        # 4K-ISSUE-DSE-7: the issuance block names human order 11, and record 12 is the HUMAN_RULING resolution; both hash to their files.
        self.assertEqual("HUMAN_RULING", entry["open_documentation_items"]["items_state"])
        self.assertEqual(afx.RULING_RECORD, entry["open_documentation_items"]["resolution"])
        self.assertEqual({"human_order": afx.ISSUING_ORDER}, entry["issuance"])
        for reference in (afx.ISSUING_ORDER, afx.RULING_RECORD):
            self.assertEqual(reference["sha256"], _sha((support.REPO_ROOT / reference["path"]).read_bytes()), reference["path"])
        self.assertEqual(vm.OA_DELETED_NOTE, entry["note"])  # 4K-RET-DSE-11 step B: the post-deletion note
        # 4K-POST-DSE-8: the human-reported and verified outcome, in coded form; the batch-record hash is the human-reported one.
        self.assertEqual({"date": "2026-11-07", "consumed_state": "CONSUMED", "run_state": "STOPPED", "ended_by": "BODY_OVER_CAP",
                          "records": {"ok_recorded": [1], "stopped": {"record": 2, "outcome": "BODY_OVER_CAP"},
                                      "skipped": {"first": 3, "last": 12, "reason": "AFTER_STOP"}},
                          "accounting": {"n": 12, "ok_recorded": 1, "tracked_cap_excluded": 0, "stopped": 1, "skipped": 10, "attempted": 2},
                          "human_report": POST_RUN_ORDER}, entry["execution"])
        self.assertEqual(POST_RUN_ORDER["sha256"], _sha((support.REPO_ROOT / POST_RUN_ORDER["path"]).read_bytes()))
        self.assertEqual({"path": vm.OA_BATCH_RECORD_PATH, "sha256": BATCH_RECORD_SHA256}, entry["batch_record"])
        new_batch = _new_batch(support.real_manifest())
        self.assertEqual(("ISSUED", "EXECUTED"), (new_batch["order_status"], new_batch["batch_state"]))

    def test_the_coded_values_equal_the_reviewed_package_tools(self):
        """The validator's constants are the selector's, the capture's and the projection's values, not a second copy that may drift."""
        self.assertEqual((cohort_rules.COHORT_SHA256, cohort_rules.COHORT_SIZE, cohort_rules.RULE_VERSION),
                         (vm.OA_COHORT["sha256"], vm.OA_COHORT["size"], vm.OA_COHORT["rule_version"]))
        self.assertEqual(cohort_rules.PILOT_PAIR_SHA256, vm.OA_PILOT_EXCLUSION["pilot_pair_sha256"])
        self.assertEqual(cohort_rules.EXPECTED["excluded_pilot_slots"], vm.OA_PILOT_EXCLUSION["size"])
        authorized = cap.expected_authorized()
        self.assertEqual({key: authorized[key] for key in vm.OA_BOUNDS}, vm.OA_BOUNDS)
        self.assertEqual(set(authorized), set(vm.OA_BOUNDS) | {"cookies", "credentials", "cohort_sha256"})
        self.assertEqual({key: value for key, value in cap.EXPECTED_RETENTION.items() if key != "decision_record"}, vm.OA_RETENTION)
        self.assertEqual(cap.DECISION_RECORD, cap.EXPECTED_RETENTION["decision_record"])
        self.assertEqual({"authorization_evidence": cap.AUTHORIZATION, "preparation_order": cap.PREPARATION,
                          "decision_record": cap.DECISION_RECORD}, vm.OA_FIXED_REFS)
        self.assertEqual((cap.BATCH_KIND, cap.ORDER_ID, cap.BATCH_ID, cap.ORDER_PATH, cap.ORDER_SCHEMA, cap.BATCH_DIR_REL),
                         (vm.OA_BATCH_KIND, vm.OA_ORDER_ID, vm.OA_BATCH_ID, vm.OA_ORDER_PATH, vm.OA_ORDER_SCHEMA, vm.OA_CACHE_DIR))
        self.assertEqual((cap.HOST, cap.REQUEST_HEADERS["Accept"]), (vm.OA_REQUEST["host"], vm.OA_REQUEST["accept"]))
        self.assertEqual((proj.RULE_VERSION, proj.RESERVED_PREFIX, proj.SENTINEL),
                         (vm.OA_PROJECTION["rule_version"], vm.OA_PROJECTION["reserved_doi_prefix"], vm.OA_PROJECTION["sentinel"]))
        anchors = sorted(afx.selection().anchors)
        self.assertTrue(len(anchors) == vm.OA_PROJECTION["anchor_dois"] == cohort_rules.EXPECTED["anchor_works"], "<no values>")
        listing = "".join(f"{doi}\n" for doi in anchors).encode("utf-8")
        self.assertTrue(_sha(listing) == ANCHOR_LIST == vm.OA_PROJECTION["anchor_doi_list_sha256"], "anchor-list digest <no values>")

    def test_the_tracked_order_agrees_with_the_coded_values(self):
        order = _real_order()
        self.assertEqual("ISSUED", order["order_status"])
        self.assertEqual({"human_order": afx.ISSUING_ORDER}, order["issuance"])
        self.assertEqual(dict(vm.OA_BOUNDS, cookies=False, credentials=False, cohort_sha256=FROZEN), order["authorized"])
        self.assertEqual(CUTOFF, order["retention"]["cutoff"])
        self.assertEqual(vm.OA_DOC_ITEMS, [item["id"] for item in order["open_documentation_items"]["items"]])
        self.assertEqual("HUMAN_RULING", order["open_documentation_items"]["status"])
        self.assertEqual(afx.RULING_RECORD, order["open_documentation_items"]["resolution"])
        self.assertIn(PILOT_PAIR, order["cohort"]["pilot_pair_check"])
        self.assertIn("29 DBLP cohort DOIs", order["git_tracking"]["rule"])
        self.assertIn(vm.OA_PROJECTION["sentinel"], order["git_tracking"]["may_be_tracked"][0])

    def test_the_executed_entry_is_reported_consumed_and_never_executable(self):
        """4K-POST-DSE-8: the tracked EXECUTED entry is NOT_EXECUTABLE with exactly one blocker, CONSUMED (never NOT_ISSUED)."""
        records = support.validate(support.real_manifest()).batch_readiness
        self.assertEqual([(BATCH, "EXECUTED", "NOT_EXECUTABLE")], [(r.batch_id, r.batch_state, r.state) for r in records])
        self.assertEqual(["CONSUMED"], [blocker.kind for blocker in records[0].blockers])
        self.assertIn("never run again", records[0].blockers[0].next_step)

    def test_the_issued_form_is_reported_with_no_validator_blocker(self):
        """In memory only: the ISSUED form (the tracked state before the run) has zero validator blockers (never authorization)."""
        doc, order = _issued_in_memory()
        with mock.patch.object(vm, "_repo_yaml", _orcid_order_reader(order)):
            records = _validate(doc).batch_readiness
        self.assertEqual([(BATCH, "ISSUED", "NO_VALIDATOR_BLOCKER", 0)], [(r.batch_id, r.batch_state, r.state, len(r.blockers)) for r in records])

    def test_the_draft_form_is_reported_not_executable_while_the_items_are_open(self):
        """In memory only: the DRAFT form (the tracked state before 4K-ISSUE-DSE-7) keeps its two blockers."""
        doc, order = _draft_in_memory()
        with mock.patch.object(vm, "_repo_yaml", _orcid_order_reader(order)):
            result = _validate(doc)
        self.assertEqual([], [issue.code for issue in result.issues])
        records = result.batch_readiness
        self.assertEqual([(BATCH, "DRAFT", "NOT_EXECUTABLE")], [(r.batch_id, r.batch_state, r.state) for r in records])
        self.assertEqual(["NOT_ISSUED", "OPEN_DOCUMENTATION_ITEMS"], [blocker.kind for blocker in records[0].blockers])
        self.assertIn("D1, D2, D4, D5, D6, D3", records[0].blockers[1].detail)
        self.assertIn("No waiver is recorded here.", records[0].blockers[1].next_step)


# ---------------------------------------------------------------------------------------------
# Item 3: refusals, each with its specific problem code
# ---------------------------------------------------------------------------------------------


class Refusals(Guarded):
    def assert_refused(self, cases):
        for label, mutate, code in cases:
            with self.subTest(case=label):
                doc = support.real_manifest()
                mutate(_entry(doc))
                self.assertIn(code, _codes(doc))

    def test_a_malformed_entry_is_refused(self):
        def bare(entry):
            for key in list(entry):
                if key not in ("id", "batch_kind", "batch_state"):
                    del entry[key]

        self.assert_refused((
            ("bare entry", bare, "MISSING_FIELD"),
            ("cohort not a mapping", lambda e: e.__setitem__("cohort", [FROZEN]), "ORCID_ANCHOR_BAD_COHORT"),
            ("bounds not a mapping", lambda e: e.__setitem__("bounds", "12 GETs"), "ORCID_ANCHOR_BAD_BOUNDS"),
            ("order without sha256", lambda e: e.__setitem__("order", {"path": vm.OA_ORDER_PATH}), "WRONG_TYPE"),
            ("doc items not a mapping", lambda e: e.__setitem__("open_documentation_items", ["D1"]), "WRONG_TYPE"),
            ("credentials sent", lambda e: e["request"].__setitem__("credentials", True), "ORCID_ANCHOR_BAD_REQUEST"),
            ("bulk mode", lambda e: e.__setitem__("mode", "BULK_EXTRACT"), "API_BATCH_BAD_MODE"),
            ("other source", lambda e: e.__setitem__("source", "crossref"), "API_BATCH_BAD_PROVIDER"),
            ("dblp derived", lambda e: e.__setitem__("dblp_derived", True), "API_BATCH_BAD_LABEL"),
            ("other cache dir", lambda e: e.__setitem__("cache_dir", "datasets/cache/orcid/other/"), "BAD_PATH"),
            ("extra statement", lambda e: e["statements"].append("An extra statement."), "ORCID_ANCHOR_BAD_PROSE"),
            ("note of another state", lambda e: e.__setitem__("note", vm.OA_NOTES["DRAFT"]), "ORCID_ANCHOR_BAD_PROSE"),
            ("doc items reordered", lambda e: e["open_documentation_items"].__setitem__("items", sorted(vm.OA_DOC_ITEMS)), "ORCID_ANCHOR_BAD_DOC_ITEMS"),
            ("doc items rule changed", lambda e: e["open_documentation_items"].__setitem__("rule", "proceed"), "ORCID_ANCHOR_BAD_DOC_ITEMS"),
            ("release key", lambda e: e.__setitem__("release", "x"), "API_BATCH_RELEASE_ATTRIBUTION"),
        ))

    def test_a_wrong_cohort_digest_is_refused(self):
        self.assert_refused((
            ("other digest", lambda e: e["cohort"].__setitem__("sha256", "e" * 64), "ORCID_ANCHOR_BAD_COHORT"),
            ("pilot digest as cohort", lambda e: e["cohort"].__setitem__("sha256", PILOT_PAIR), "ORCID_ANCHOR_BAD_COHORT"),
            ("other rule version", lambda e: e["cohort"].__setitem__("rule_version", "orcid-anchor-cohort-v2"), "ORCID_ANCHOR_BAD_COHORT"),
            ("members listed", lambda e: e["cohort"].__setitem__("members", ["x"]), "ORCID_ANCHOR_BAD_COHORT"),
        ))

    def test_n_eleven_or_thirteen_is_refused(self):
        for n in (11, 13):
            self.assert_refused((
                (f"cohort size {n}", lambda e, n=n: e["cohort"].__setitem__("size", n), "ORCID_ANCHOR_BAD_COHORT"),
                (f"bounds n {n}", lambda e, n=n: e["bounds"].update(n=n, max_get_attempts=n, max_cumulative_body_bytes=n * MIB),
                 "ORCID_ANCHOR_BAD_BOUNDS"),
            ))

    def test_the_pilot_pair_must_be_excluded_with_the_ratified_digest(self):
        self.assert_refused((
            ("exclusion absent", lambda e: e.pop("excluded_pilot_slots"), "MISSING_FIELD"),
            ("wrong pilot digest", lambda e: e["excluded_pilot_slots"].__setitem__("pilot_pair_sha256", "f" * 64), "ORCID_ANCHOR_PILOT_NOT_EXCLUDED"),
            ("cohort digest as pilot", lambda e: e["excluded_pilot_slots"].__setitem__("pilot_pair_sha256", FROZEN), "ORCID_ANCHOR_PILOT_NOT_EXCLUDED"),
            ("one slot only", lambda e: e["excluded_pilot_slots"].__setitem__("size", 1), "ORCID_ANCHOR_PILOT_NOT_EXCLUDED"),
            ("no slot", lambda e: e["excluded_pilot_slots"].__setitem__("size", 0), "ORCID_ANCHOR_PILOT_NOT_EXCLUDED"),
            ("other rule", lambda e: e["excluded_pilot_slots"].__setitem__("rule", "K-3e (ii)"), "ORCID_ANCHOR_PILOT_NOT_EXCLUDED"),
        ))

    def test_caps_above_the_approved_values_are_refused(self):
        cases = []
        for key, value in (
            ("max_body_bytes_per_request", MIB + 1), ("max_cumulative_body_bytes", 12 * MIB + 1), ("concurrency", 2),
            ("gets_per_record", 2), ("max_get_attempts", 13), ("retries", 1), ("min_seconds_between_request_starts", 4.9),
            ("connect_timeout_seconds", 16.0), ("read_timeout_seconds", 31.0), ("request_deadline_seconds", 61.0),
            ("follow_redirects", True), ("pagination", True), ("min_seconds_between_request_starts", 5),
        ):
            cases.append((f"{key}={value!r}", lambda e, key=key, value=value: e["bounds"].__setitem__(key, value), "ORCID_ANCHOR_BAD_BOUNDS"))
        cases.append(("an extra bound", lambda e: e["bounds"].__setitem__("max_records", 13), "ORCID_ANCHOR_BAD_BOUNDS"))
        self.assert_refused(tuple(cases))

    def test_a_wrong_projection_scope_or_anchor_list_digest_is_refused(self):
        self.assert_refused((
            ("other rule version", lambda e: e["projection"].__setitem__("rule_version", "orcid-anchor-projection-v2"), "ORCID_ANCHOR_BAD_PROJECTION"),
            ("other decision", lambda e: e["projection"].__setitem__("decision", "K-3c (b)"), "ORCID_ANCHOR_BAD_PROJECTION"),
            ("thirty anchors", lambda e: e["projection"].__setitem__("anchor_dois", 30), "ORCID_ANCHOR_BAD_PROJECTION"),
            ("wrong anchor digest", lambda e: e["projection"].__setitem__("anchor_doi_list_sha256", "a" * 64), "ORCID_ANCHOR_BAD_PROJECTION"),
            ("other reserved prefix", lambda e: e["projection"].__setitem__("reserved_doi_prefix", "10.0000/other."), "ORCID_ANCHOR_BAD_PROJECTION"),
            ("other sentinel", lambda e: e["projection"].__setitem__("sentinel", fx.synthetic_id(9)), "ORCID_ANCHOR_BAD_PROJECTION"),
            ("extra scope", lambda e: e["projection"].__setitem__("non_anchor_dois", True), "ORCID_ANCHOR_BAD_PROJECTION"),
            ("projection absent", lambda e: e.pop("projection"), "MISSING_FIELD"),
        ))

    def test_a_wrong_or_missing_retention_cutoff_is_refused(self):
        self.assert_refused((
            ("later cutoff", lambda e: e["retention"].__setitem__("cutoff", "2026-12-31 23:59 America/Chicago"), "ORCID_ANCHOR_BAD_RETENTION"),
            ("other zone", lambda e: e["retention"].__setitem__("cutoff", "2026-11-30 23:59 UTC"), "ORCID_ANCHOR_BAD_RETENTION"),
            ("cutoff absent", lambda e: e["retention"].pop("cutoff"), "ORCID_ANCHOR_BAD_RETENTION"),
            ("notice trigger absent", lambda e: e["retention"].pop("notice_trigger"), "ORCID_ANCHOR_BAD_RETENTION"),
            ("period changed", lambda e: e["retention"].__setitem__("period", "until 2026-12-31 23:59 America/Chicago"), "ORCID_ANCHOR_BAD_RETENTION"),
            ("retention absent", lambda e: e.pop("retention"), "MISSING_FIELD"),
        ))

    def test_an_order_or_batch_id_mismatch_is_refused(self):
        self.assert_refused((
            ("second batch id", lambda e: e.__setitem__("id", "orcid-works-anchor-2026-11-06-b2"), "ORCID_ANCHOR_ID_MISMATCH"),
            ("pilot-kind id", lambda e: e.__setitem__("id", "orcid-works-pilot-2026-11-05-b1"), "API_BATCH_BAD_ID"),
            ("other order id", lambda e: e.__setitem__("order_id", "orcid-works-anchor-2026-11-07"), "ORCID_ANCHOR_ID_MISMATCH"),
        ))
        doc = support.real_manifest()
        _new_batch(doc)["batch_id"] = "orcid-works-anchor-2026-11-06-b2"
        self.assertIn("ORCID_ANCHOR_DECISION_MISMATCH", _codes(doc))

    def test_an_order_binding_mismatch_is_refused(self):
        pilot_order = "datasets/acquisition-orders/orcid-works-pilot-2026-11-05.yaml"
        self.assert_refused((
            ("stale order pin", lambda e: e["order"].__setitem__("sha256", "0" * 64), "API_BATCH_HASH_MISMATCH"),
            ("other order file", lambda e: e.__setitem__("order", {"path": pilot_order, "sha256": _sha((support.REPO_ROOT / pilot_order).read_bytes())}),
             "ORCID_ANCHOR_ORDER_BINDING"),
            ("other authorization", lambda e: e.__setitem__("authorization_evidence", _stand_in()), "ORCID_ANCHOR_ORDER_BINDING"),
            ("stale decision pin", lambda e: e["decision_record"].__setitem__("sha256", "1" * 64), "API_BATCH_HASH_MISMATCH"),
        ))

    def test_an_order_record_that_disagrees_is_refused(self):
        """The order's executable fields are cross-checked, so a re-pinned order cannot silently change them."""

        def first(key):
            return lambda order: order["git_tracking"]["may_be_tracked"].__setitem__(0, key)

        draft_doc, draft_order = _draft_in_memory()
        for label, mutate in (
            ("cap raised", lambda o: o["authorized"].__setitem__("max_cumulative_body_bytes", 13 * MIB)),
            ("cohort digest", lambda o: o["cohort"].__setitem__("sha256", "e" * 64)),
            ("cutoff moved", lambda o: o["retention"].__setitem__("cutoff", "2026-12-31 23:59 America/Chicago")),
            ("issued while the entry is draft", lambda o: o.__setitem__("order_status", "ISSUED")),
            ("issuance on a draft", lambda o: o.__setitem__("issuance", {"human_order": _stand_in()})),
            ("items documented in the order only", lambda o: o["open_documentation_items"].__setitem__("status", "DOCUMENTED")),
            ("items list changed", lambda o: o["open_documentation_items"]["items"].pop()),
            ("sentinel dropped", first("orcid-anchor-projection-v1 fixture")),
            ("pilot digest dropped", lambda o: o["cohort"].__setitem__("pilot_pair_check", "pair excluded")),
            ("destination moved", lambda o: o.__setitem__("destination", "datasets/cache/orcid/other/")),
            ("accept changed", lambda o: o["route"].__setitem__("accept", "application/json")),
            ("other batch id", lambda o: o.__setitem__("batch_id", "orcid-works-anchor-2026-11-06-b2")),
            ("other kind", lambda o: o.__setitem__("batch_kind", "orcid-works-pilot")),
            ("unreadable", None),
        ):
            with self.subTest(case=label):
                # 4K-ISSUE-DSE-7: against the DRAFT form in memory, so the DRAFT-specific cases keep their meaning.
                order = None
                if mutate is not None:
                    order = copy.deepcopy(draft_order)
                    mutate(order)
                self.assertIn("ORCID_ANCHOR_ORDER_BINDING", _codes_with_order(copy.deepcopy(draft_doc), order))
        # Discriminating controls: the same patched reader with the unchanged DRAFT order, and with the real ISSUED order, raises nothing.
        self.assertEqual([], _codes_with_order(copy.deepcopy(draft_doc), copy.deepcopy(draft_order)))
        with mock.patch.object(vm, "_repo_yaml", _orcid_order_reader(_real_order())):
            self.assertEqual([], _codes(support.real_manifest()))
        # On the ISSUED form: an order whose issuance differs from the entry's, or which is set back to DRAFT, is refused.
        for label, mutate in (
            ("order issuance differs", lambda o: o["issuance"]["human_order"].__setitem__("sha256", "4" * 64)),
            ("order back to draft", lambda o: o.__setitem__("order_status", "DRAFT")),
            ("order items reopened", lambda o: o["open_documentation_items"].__setitem__("status", "OPEN")),
        ):
            with self.subTest(case=label):
                order = _real_order()
                mutate(order)
                self.assertIn("ORCID_ANCHOR_ORDER_BINDING", _codes_with_order(support.real_manifest(), order))

    def test_an_unknown_key_is_refused(self):
        self.assert_refused((
            ("accounting", lambda e: e.__setitem__("accounting", {"n": 12}), "ORCID_ANCHOR_UNKNOWN_KEY"),
            ("g2 status", lambda e: e.__setitem__("g2_status", {"g2_w": "OPEN", "g2_r": "OPEN", "g2": "OPEN"}), "ORCID_ANCHOR_UNKNOWN_KEY"),
            ("execution with an extra field", lambda e: e["execution"].__setitem__("started_at", "2026-11-07"), "ORCID_ANCHOR_UNKNOWN_KEY"),
            ("policy", lambda e: e.__setitem__("policy", e["order"]), "ORCID_ANCHOR_UNKNOWN_KEY"),
            ("doc items waiver", lambda e: e["open_documentation_items"].__setitem__("waiver", "yes"), "ORCID_ANCHOR_UNKNOWN_KEY"),
        ))

    def assert_refused_from_draft(self, cases):
        """4K-ISSUE-DSE-7: the same refusal cases, applied to the DRAFT form in memory (the tracked entry is ISSUED)."""
        for label, mutate, code in cases:
            with self.subTest(case=label):
                doc, order = _draft_in_memory()
                mutate(_entry(doc))
                self.assertIn(code, _codes_with_order(doc, order))

    def test_issued_without_the_issuance_fields_is_refused(self):
        def issued(entry):
            entry.update(batch_state="ISSUED", note=vm.OA_NOTES["ISSUED"])

        def issued_bad_pin(entry):
            issued(entry)
            entry["issuance"] = {"human_order": {"path": STAND_IN, "sha256": "2" * 64}}

        def issued_extra(entry):
            issued(entry)
            entry["issuance"] = {"human_order": _stand_in(), "issued_on": "2026-11-07"}

        self.assert_refused_from_draft((
            ("ISSUED, no issuance", issued, "ORCID_ANCHOR_ISSUANCE_MISSING"),
            ("ISSUED, items OPEN", issued, "ORCID_ANCHOR_OPEN_ITEMS_UNRULED"),
            ("ISSUED, issuing order does not hash", issued_bad_pin, "API_BATCH_HASH_MISMATCH"),
            ("ISSUED, extra issuance field", issued_extra, "ORCID_ANCHOR_ISSUANCE_MISSING"),
            ("issuance on a DRAFT", lambda e: e.__setitem__("issuance", {"human_order": _stand_in()}), "API_BATCH_BAD_STATE"),
            ("EXECUTED without an execution record", lambda e: e.__setitem__("batch_state", "EXECUTED"), "API_BATCH_EXECUTION_MISSING"),
            ("PREPARED not admissible", lambda e: e.__setitem__("batch_state", "PREPARED"), "API_BATCH_BAD_STATE"),
        ))
        # On the tracked EXECUTED entry itself (4K-POST-DSE-8): removing or corrupting an issuance field refuses, as on ISSUED.
        self.assert_refused((
            ("tracked EXECUTED, no issuance", lambda e: e.pop("issuance"), "ORCID_ANCHOR_ISSUANCE_MISSING"),
            ("tracked EXECUTED, issuing order does not hash", lambda e: e["issuance"]["human_order"].__setitem__("sha256", "2" * 64), "API_BATCH_HASH_MISMATCH"),
            ("tracked EXECUTED, items reopened", lambda e: (e["open_documentation_items"].update(items_state="OPEN"),
                                                            e["open_documentation_items"].pop("resolution")), "ORCID_ANCHOR_OPEN_ITEMS_UNRULED"),
            ("tracked EXECUTED, ruling record does not hash", lambda e: e["open_documentation_items"]["resolution"].__setitem__("sha256", "3" * 64),
             "API_BATCH_HASH_MISMATCH"),
            ("tracked EXECUTED, an unknown state", lambda e: e.__setitem__("batch_state", "CONSUMED"), "API_BATCH_BAD_STATE"),
            ("tracked EXECUTED set back to ISSUED keeps its execution", lambda e: e.update(batch_state="ISSUED", note=vm.OA_NOTES["ISSUED"]),
             "API_BATCH_BAD_STATE"),
        ))

    def test_the_documentation_items_cannot_be_resolved_without_a_record(self):
        self.assert_refused_from_draft((
            ("ruling without record", lambda e: e["open_documentation_items"].__setitem__("items_state", "HUMAN_RULING"), "ORCID_ANCHOR_BAD_DOC_ITEMS"),
            ("documented without record", lambda e: e["open_documentation_items"].__setitem__("items_state", "DOCUMENTED"), "ORCID_ANCHOR_BAD_DOC_ITEMS"),
            ("OPEN with a resolution", lambda e: e["open_documentation_items"].__setitem__("resolution", _stand_in()), "ORCID_ANCHOR_BAD_DOC_ITEMS"),
            ("unknown items state", lambda e: e["open_documentation_items"].__setitem__("items_state", "WAIVED"), "ORCID_ANCHOR_BAD_DOC_ITEMS"),
            ("record does not hash", lambda e: e["open_documentation_items"].update(items_state="HUMAN_RULING", resolution={"path": STAND_IN, "sha256": "3" * 64}),
             "API_BATCH_HASH_MISMATCH"),
        ))

    def test_issued_is_reachable_only_with_every_issuance_field(self):
        """In memory only: the full ISSUED form passes, and removing any one of its fields refuses again."""
        for state in ("HUMAN_RULING", "DOCUMENTED"):
            with self.subTest(items_state=state):
                doc, order = _issued_in_memory(state)
                with mock.patch.object(vm, "_repo_yaml", _orcid_order_reader(order)):
                    result = _validate(doc)
                self.assertEqual([], [issue.code for issue in result.issues])
                self.assertEqual("NO_VALIDATOR_BLOCKER", result.batch_readiness[0].state)
                self.assertEqual(30, len(result.readiness["orcid"].blockers))
                self.assertEqual("BLOCKED", result.readiness["orcid"].state)
        for label, undo, code in (
            ("no issuance", lambda d, o: _entry(d).pop("issuance"), "ORCID_ANCHOR_ISSUANCE_MISSING"),
            ("items reopened", lambda d, o: (_entry(d)["open_documentation_items"].update(items_state="OPEN"),
                                             _entry(d)["open_documentation_items"].pop("resolution"),
                                             o["open_documentation_items"].__setitem__("status", "OPEN")), "ORCID_ANCHOR_OPEN_ITEMS_UNRULED"),
            ("order still draft", lambda d, o: o.__setitem__("order_status", "DRAFT"), "ORCID_ANCHOR_ORDER_BINDING"),
            ("order issuance differs", lambda d, o: o.__setitem__("issuance", {"human_order": dict(_stand_in(), sha256="4" * 64)}), "ORCID_ANCHOR_ORDER_BINDING"),
            ("DEC-3 still draft", lambda d, o: _new_batch(d).__setitem__("order_status", "DRAFT"), "ORCID_ANCHOR_DECISION_MISMATCH"),
        ):
            with self.subTest(case=label):
                doc, order = _issued_in_memory()
                undo(doc, order)
                with mock.patch.object(vm, "_repo_yaml", _orcid_order_reader(order)):
                    result = _validate(doc)
                self.assertIn(code, result.codes)
                self.assertEqual("NOT_EXECUTABLE", result.batch_readiness[0].state)

    def test_dec3_must_record_this_batch(self):
        for label, mutate in (
            ("status pending", lambda d: d["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"].__setitem__("status", "PENDING")),
            ("order status differs", lambda d: _new_batch(d).__setitem__("order_status", "DRAFT")),
            ("order status set to the batch state", lambda d: _new_batch(d).__setitem__("order_status", "EXECUTED")),
            ("batch state absent", lambda d: _new_batch(d).pop("batch_state")),
            ("batch state differs", lambda d: _new_batch(d).__setitem__("batch_state", "ISSUED")),
            ("cohort differs", lambda d: _new_batch(d).__setitem__("cohort_sha256", "e" * 64)),
            ("size as text", lambda d: _new_batch(d).__setitem__("cohort_size", "12")),
            ("other order", lambda d: _new_batch(d).__setitem__("order", "datasets/acquisition-orders/other.yaml")),
        ):
            with self.subTest(case=label):
                doc = support.real_manifest()
                mutate(doc)
                self.assertIn("ORCID_ANCHOR_DECISION_MISMATCH", _codes(doc))

    def test_no_id_result_hash_name_or_time_can_enter_the_entry(self):
        self.assert_refused((
            ("raw iD in the note", lambda e: e.__setitem__("note", "record 01 " + fx.synthetic_id(8)), "ORCID_ANCHOR_RAW_ID"),
            ("sentinel outside its field", lambda e: e["statements"].append("sentinel " + vm.OA_PROJECTION["sentinel"]), "ORCID_ANCHOR_RAW_ID"),
            ("outcome word", lambda e: e["statements"].append("record 01 was OK_RECORDED"), "ORCID_ANCHOR_PER_REQUEST_FIELD"),
            ("HTTP status", lambda e: e["statements"].append("record 02 got HTTP 404"), "ORCID_ANCHOR_PER_REQUEST_FIELD"),
            ("body hash", lambda e: e["statements"].append("body " + "a" * 64), "ORCID_ANCHOR_HASH_NOT_ALLOWED"),
            ("time of day", lambda e: e.__setitem__("note", "ran at 12:30"), "ORCID_ANCHOR_TIME_IN_GIT"),
            ("duration", lambda e: e["statements"].append("the run took 3.2 s"), "ORCID_ANCHOR_TIME_IN_GIT"),
            ("name key", lambda e: e.__setitem__("source_name", "x"), "ORCID_ANCHOR_NAME_FIELD"),
        ))


# ---------------------------------------------------------------------------------------------
# Preservation: the 4I entry and every existing batch-kind rule
# ---------------------------------------------------------------------------------------------


class Preservation(Guarded):
    def test_the_4i_entry_is_byte_for_byte_unchanged(self):
        lines = support.manifest_text().split("\n")
        start = lines.index("  # Phase 4I I1-DS item 6 (human order docs/agent-runs/phase-04/phase-4i/07-order-3.txt; route decision and work order")
        end = next(index for index in range(start, len(lines)) if lines[index].startswith("    g2_status: "))
        self.assertEqual(69, end - start + 1)
        self.assertEqual(PILOT_ENTRY_SHA256, _sha(("\n".join(lines[start:end + 1]) + "\n").encode("utf-8")))

    def test_the_4i_rules_are_unchanged_and_never_used_for_the_new_kind(self):
        self.assertEqual("orcid-works-pilot", vm.OW_BATCH_KIND)
        self.assertEqual(("PREPARED", "ISSUED", "EXECUTED"), vm.OW_BATCH_STATES)
        self.assertEqual({"sha256": PILOT_PAIR, "size": 2, "slot_order": ["A", "B"]}, vm.OW_COHORT)
        self.assertEqual(2097152, vm.OW_BOUNDS["max_cumulative_body_bytes"])
        self.assertEqual(2, vm.OW_BOUNDS["n"])
        doc = support.real_manifest()
        pilot = next(item for item in doc[vm.API_BATCH_KEY] if item.get("batch_kind") == vm.OW_BATCH_KIND)
        self.assertEqual(vm.OW_BATCH_KEYS, set(pilot))
        pilot["bounds"]["n"] = 12
        codes = _codes(doc)
        self.assertIn("ORCID_WORKS_BAD_BOUNDS", codes)
        self.assertFalse(any(code.startswith("ORCID_ANCHOR_") for code in codes))
        doc = support.real_manifest()
        _entry(doc)["bounds"]["n"] = 2
        codes = _codes(doc)
        self.assertIn("ORCID_ANCHOR_BAD_BOUNDS", codes)
        self.assertFalse(any(code.startswith("ORCID_WORKS_") for code in codes))

    def test_without_the_new_entry_the_report_equals_the_reviewed_r2_baseline(self):
        """The ONLY report changes are the new executability section and, since 4K-ISSUE-DSE-7, the DEC-3 next_step line: drop the
        entry and the report equals r2 except that ONE line, the orcid PENDING_DECISION blocker for DEC-3, whose next step now says
        the order is ISSUED (it said DRAFT in r2). Every other line, and the line count, are byte-equal. 5A-DSE-9 adds exactly one
        more differing line, the OpenAlex privacy question (manifest line 1530), checked exactly."""
        if not R2_BASELINE.is_file():
            self.skipTest("the reviewed r2 baseline is not present")
        doc = support.real_manifest()
        doc[vm.API_BATCH_KEY] = [item for item in doc[vm.API_BATCH_KEY] if item.get("batch_kind") not in (vm.OA_BATCH_KIND, vm.OVY_BATCH_KIND)]
        # U4 A2: the later openalex-venue-year entry and its private derived artifact postdate r2, so they go too.
        doc.pop(vm.PRIVATE_DERIVED_KEY, None)
        # 4K-POST-DSE-8: the projection fixture exists only with its EXECUTED batch, so it goes with the entry.
        doc["real_samples"] = [item for item in doc["real_samples"] if item.get("sample_kind") != vm.OP_SAMPLE_KIND]
        result = _validate(doc)
        self.assertEqual([], result.batch_readiness)
        out = io.StringIO()
        vm.report(result, out)
        current = out.getvalue().split("\n")
        baseline = R2_BASELINE.read_text(encoding="utf-8").split("\n")
        self.assertEqual(len(baseline), len(current))
        differing = [index for index, (old, new) in enumerate(zip(baseline, current)) if old != new]
        # 5A-DSE-9 item 2: besides the DEC-3 line, exactly the OpenAlex privacy-question line (manifest datasets.openalex, line
        # 1530) differs: r2's 403 wording, now the 403 as history plus the 2026-11-09 UTC observation. Both checked exactly.
        privacy = baseline.index(venue_year_states.PRIVACY_LINE_BEFORE)
        self.assertTrue(current[privacy] == venue_year_states.PRIVACY_LINE_AFTER, "the privacy line is not the reviewed one <no values>")
        self.assertEqual(2, len(differing))
        self.assertIn(privacy, differing)
        differing.remove(privacy)
        prefix = "    - PENDING_DECISION DEC-3-ORCID-SAMPLE-ROUTE: Decision status is DECIDED_BATCH_SCOPE_ONLY. Next step: "
        next_step = doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]["next_step"]
        self.assertTrue(baseline[differing[0]].startswith(prefix), "<no values>")
        self.assertTrue("orcid-works-anchor-2026-11-06.yaml is DRAFT and authorizes nothing" in baseline[differing[0]], "<no values>")
        self.assertTrue(current[differing[0]] == prefix + next_step, "the DEC-3 line is not the current next_step <no values>")
        self.assertTrue("orcid-works-anchor-2026-11-06.yaml is ISSUED by the human" in next_step, "<no values>")
        self.assertFalse("is DRAFT and authorizes nothing" in next_step, "<no values>")

    def test_source_readiness_and_other_entries_are_unchanged_by_the_new_entry(self):
        with_entry = support.real_manifest()
        without = support.real_manifest()
        without[vm.API_BATCH_KEY] = [item for item in without[vm.API_BATCH_KEY] if item.get("batch_kind") != vm.OA_BATCH_KIND]
        without["real_samples"] = [item for item in without["real_samples"] if item.get("sample_kind") != vm.OP_SAMPLE_KIND]
        self.assertEqual({source: (item.state, [str(b) for b in item.blockers], item.modes) for source, item in vm.compute_readiness(without).items()},
                         {source: (item.state, [str(b) for b in item.blockers], item.modes) for source, item in vm.compute_readiness(with_entry).items()})
        self.assertEqual([], _codes(without))
        # U4 A2 (work order 94) appended the openalex-venue-year entry after it; work order 5A-DSE-A2-B2P appended batch b2's.
        self.assertEqual([None, "crossref-doi-cohort", "orcid-works-pilot", "orcid-works-anchor", "openalex-venue-year", "openalex-venue-year"],
                         [item.get("batch_kind") for item in with_entry[vm.API_BATCH_KEY]])


# ---------------------------------------------------------------------------------------------
# Item 3: the ACTUAL capture entry point. 4K-ISSUE-DSE-7: the real tree was ISSUED, so it gets --plan and the gates only; the DRAFT
# refusal through --execute runs in a workspace set to the DRAFT form. 4K-POST-DSE-8: the real tree is now EXECUTED.
# ---------------------------------------------------------------------------------------------


PLAN_CLEAR = "Offline gates are clear. --execute also checks that the batch directory does not exist. Live execution is the human's."
# 4K-POST-DSE-8: the two reasons the EXECUTED tracked tree gives, in gate order (manifest gate, then the validator verdict).
CONSUMED_ENTRY_REASON = "the manifest batch is EXECUTED or CONSUMED: the one execution is used (no resume, no second run)"
CONSUMED_VERDICT_REASON = (f"validator verdict: batch {BATCH} is NOT_EXECUTABLE with 1 blockers (CONSUMED); "
                           "the capture requires NO_VALIDATOR_BLOCKER with zero blockers")


class ExecutedRealTreeIsOnlyPlanned(Guarded):
    """The real tracked tree, with the EXECUTED entry (4K-POST-DSE-8; it was the ISSUED entry before the run). Nothing under
    datasets/cache/ is stat-ed, read or created: any directory or file creation fails hard (os.mkdir, os.makedirs, os.open with
    O_CREAT), the cache gate fails hard if reached, the transport factory counts calls, and the network guard fails hard on any
    socket. No --execute runs here (the static guard forbids it); the offline refusal of a second execution is evidenced by the
    work order's one-off harness and by the workspace tests of test_orcid_anchor_post_run.py."""

    def setUp(self):
        super().setUp()
        for target in ("os.mkdir", "os.makedirs"):
            patcher = mock.patch(target, side_effect=AssertionError("a directory was created"))
            self.addCleanup(patcher.stop)
            setattr(self, target.split(".")[1], patcher.start())
        patcher = mock.patch("os.open", side_effect=_no_create_open)
        self.addCleanup(patcher.stop)
        self.open_guard = patcher.start()
        patcher = mock.patch.object(cap, "cache_gate_problems", side_effect=AssertionError("the cache gate was reached"))
        self.addCleanup(patcher.stop)
        self.cache_gate = patcher.start()

    def assert_nothing_created(self):
        self.assertTrue((self.mkdir.call_count, self.makedirs.call_count, self.cache_gate.call_count) == (0, 0, 0), "<no values>")
        flags = [call.args[1] if len(call.args) > 1 else call.kwargs.get("flags", 0) for call in self.open_guard.call_args_list]
        self.assertFalse(any(flag & os.O_CREAT for flag in flags), "a file was created <no values>")

    def test_the_cli_plan_names_the_consumed_refusal(self):
        script = support.REPO_ROOT / "datasets/scripts/capture_orcid_anchor_batch.py"
        factory = afx.CountingFactory(fx.FakeTransport(clock=fx.FakeClock()))
        out, err = io.StringIO(), io.StringIO()
        with mock.patch.object(cap.pilot, "build_real_transport", factory), \
                mock.patch.object(sys, "argv", [str(script), "--plan"]), \
                contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            with self.assertRaises(SystemExit) as raised:
                runpy.run_path(str(script), run_name="__main__")
        text = out.getvalue() + err.getvalue()
        self.assertTrue(raised.exception.code == cap.EXIT_OK, "the CLI plan did not exit 0 <no values>")
        self.assertTrue((factory.calls, factory.transport.calls) == (0, []), "the transport was touched <no values>")
        self.assertFalse(PLAN_CLEAR in out.getvalue(), "the plan reports clear gates on a consumed batch <no values>")
        self.assertTrue("--execute would be REFUSED before anything is created, because:" in text, "no refusal in the plan <no values>")
        for reason in (CONSUMED_ENTRY_REASON, CONSUMED_VERDICT_REASON):
            self.assertTrue(f"  - {reason}" in out.getvalue(), "a consumed reason is missing <no values>")
        self.assertTrue(f"Order sha256 {_sha((support.REPO_ROOT / vm.OA_ORDER_PATH).read_bytes())}" in out.getvalue(), "<no values>")
        self.assertTrue(err.getvalue() == "", "the plan wrote to stderr <no values>")
        self.assertTrue(ORCID_SHAPE.search(text) is None, "an iD-shaped string was printed <no values>")
        self.assert_nothing_created()

    def test_the_gates_refuse_the_executed_tree_with_exactly_the_consumed_reasons(self):
        gates = cap.evaluate_gates(support.REPO_ROOT, support.REPO_ROOT / "datasets/scripts/capture_orcid_anchor_batch.py")
        self.assertTrue(gates["reasons"] == [CONSUMED_ENTRY_REASON, CONSUMED_VERDICT_REASON], "the reasons differ <no values>")
        self.assertTrue(gates["selection"] is not None and len(gates["selection"].members) == 12, "the cohort did not recompute <no values>")
        self.assertTrue(gates["validator"] == {"structural": "PASS", "batch_state": "EXECUTED", "verdict": "NOT_EXECUTABLE",
                                               "blockers": 1, "exit_code": vm.EXIT_READINESS_BLOCKED}, "<no values>")
        self.assert_nothing_created()

    def test_plan_names_no_draft_reason_and_opens_nothing(self):
        factory = afx.CountingFactory(fx.FakeTransport(clock=fx.FakeClock()))
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            code = cap.main(["--plan"], repo_root=support.REPO_ROOT, transport_factory=factory)
        text = out.getvalue()
        self.assertTrue(code == cap.EXIT_OK, "<no values>")
        self.assertFalse(PLAN_CLEAR in text, "a clear-gates line on a consumed batch <no values>")
        for reason in (DRAFT_ORDER_REASON, DRAFT_ENTRY_REASON, DRAFT_VERDICT_REASON):
            self.assertFalse(reason in text, "a DRAFT reason is printed <no values>")
        self.assertTrue(factory.calls == 0, "<no values>")
        self.assertTrue(ORCID_SHAPE.search(text) is None, "an iD-shaped string was printed <no values>")
        self.assert_nothing_created()


class DraftRefusalInADraftWorkspace(Guarded):
    """4K-ISSUE-DSE-7: the DRAFT refusal through the actual entry point, in a workspace copy set to the DRAFT form."""

    def workspace(self) -> afx.Workspace:
        ws = afx.Workspace(issued=False)
        self.addCleanup(ws.close)
        return ws

    def test_the_cli_execute_refuses_before_any_connection(self):
        ws = self.workspace()
        script = support.REPO_ROOT / "datasets/scripts/capture_orcid_anchor_batch.py"
        factory = afx.CountingFactory(fx.FakeTransport(clock=fx.FakeClock()))
        out, err = io.StringIO(), io.StringIO()
        with afx.validator_rooted_at(ws.root), mock.patch.object(cap.pilot, "build_real_transport", factory), \
                mock.patch.object(sys, "argv", [str(script), "--execute", "--confirm-batch", BATCH]), \
                contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            with self.assertRaises(SystemExit) as raised:
                runpy.run_path(str(script), run_name="__main__")
        text = out.getvalue() + err.getvalue()
        self.assertTrue(raised.exception.code == cap.EXIT_REFUSED, "the CLI did not exit 4 <no values>")
        self.assertTrue((factory.calls, factory.transport.calls) == (0, []), "the transport was touched <no values>")
        self.assertFalse((ws.root / "datasets/cache").exists(), "datasets/cache was created in the workspace <no values>")
        self.assertTrue("No marker was created, no name was resolved, no socket was opened." in err.getvalue(), "no refusal notice <no values>")
        for reason in (DRAFT_ORDER_REASON, DRAFT_ENTRY_REASON, DRAFT_VERDICT_REASON):
            self.assertTrue(reason in err.getvalue(), "a DRAFT reason is missing <no values>")
        self.assertTrue(ORCID_SHAPE.search(text) is None, "an iD-shaped string was printed <no values>")

    def test_the_gates_name_the_two_draft_reasons_and_the_validator_verdict(self):
        ws = self.workspace()
        gates = ws.gates()
        self.assertTrue(gates["reasons"] == [DRAFT_ORDER_REASON, DRAFT_ENTRY_REASON, DRAFT_VERDICT_REASON], "the reasons differ <no values>")
        self.assertTrue(gates["selection"] is not None and len(gates["selection"].members) == 12, "the cohort did not recompute <no values>")

    def test_main_execute_never_reaches_the_cache_gate_or_the_execution(self):
        ws = self.workspace()
        transport = fx.FakeTransport(clock=fx.FakeClock())
        with mock.patch.object(cap, "cache_gate_problems", side_effect=AssertionError("cache gate reached")) as cache_gate, \
                mock.patch.object(cap, "execute", side_effect=AssertionError("execution reached")) as execute:
            code, _out, _err, factory = afx.run_capture(ws, transport)
        self.assertTrue(code == cap.EXIT_REFUSED, "<no values>")
        self.assertTrue((cache_gate.call_count, execute.call_count, factory.calls) == (0, 0, 0), "a later stage was reached <no values>")

    def test_plan_names_the_draft_reasons_and_opens_nothing(self):
        ws = self.workspace()
        transport = fx.FakeTransport(clock=fx.FakeClock())
        code, text, _err, factory = afx.run_capture(ws, transport, argv=["--plan"])
        self.assertTrue(code == cap.EXIT_OK, "<no values>")
        self.assertTrue("--execute would be REFUSED before anything is created, because:" in text, "no refusal in the plan <no values>")
        for reason in (DRAFT_ORDER_REASON, DRAFT_ENTRY_REASON, DRAFT_VERDICT_REASON):
            self.assertTrue(f"  - {reason}" in text, "a DRAFT reason is missing in the plan <no values>")
        self.assertFalse("none exists while the order is DRAFT" in text, "the stale no-entry reason is printed <no values>")
        self.assertTrue(factory.calls == 0, "<no values>")
        self.assertTrue(ORCID_SHAPE.search(text) is None, "an iD-shaped string was printed <no values>")


class DraftRefusalInATemporaryCopy(Guarded):
    """Outside the real tree: a temporary workspace (which itself needs directory creation) under the network guard."""

    def test_discriminating_control_the_draft_entry_alone_refuses(self):
        """In a temporary copy only: with the order ISSUED and every other capture-side gate clear, the DRAFT entry still refuses.
        4K-CAP-DSE-6: the validator verdict refuses this inconsistent form too, so it is the only other reason."""
        ws = afx.Workspace(issued=True)
        self.addCleanup(ws.close)
        ws.edit_manifest(lambda m: [entry.update(batch_state="DRAFT") for entry in m[vm.API_BATCH_KEY] if entry.get("id") == BATCH])
        gates = ws.gates()
        self.assertTrue(gates["reasons"][:1] == [DRAFT_ENTRY_REASON], "the DRAFT entry does not refuse first <no values>")
        self.assertTrue(len(gates["reasons"]) > 1 and all(reason.startswith(cap.VERDICT_PREFIX) for reason in gates["reasons"][1:]),
                        "a non-verdict gate also refuses <no values>")
        transport = fx.FakeTransport(clock=fx.FakeClock())
        code, _out, err, factory = afx.run_capture(ws, transport)
        self.assertTrue(code == cap.EXIT_REFUSED and factory.calls == 0 and transport.calls == [], "<no values>")
        self.assertFalse((ws.root / "datasets/cache").exists())


if __name__ == "__main__":
    unittest.main()
