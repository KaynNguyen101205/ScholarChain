"""U4 option A2: the openalex-venue-year batch kind, its capture, finalizer and transport, and private derived artifacts.

Every case is offline and SYNTHETIC: responses come from an in-memory fake transport, and every OpenAlex ID below
(S9000000001, W9000000001, ...) is a made-up fixture value outside the ranges OpenAlex has issued. No test reads the
ignored cache or opens a network connection.
"""
from __future__ import annotations

import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import ast
import copy
import hashlib
import io
import json
import math
import re
import tempfile
import unittest
from pathlib import Path
from unittest import mock

import dataset_test_support as support
import openalex_venue_year_states as states

import validate_manifest as vm  # noqa: E402
import capture_openalex_venue_year as cap  # noqa: E402
import finalize_openalex_venue_year as fin  # noqa: E402
import openalex_venue_year_transport as tr  # noqa: E402
import export_dblp_private_reserialized as exp  # noqa: E402
import redact_venue_year_exclusions as rve  # noqa: E402

REPO_ROOT = support.REPO_ROOT
POLICY = json.loads((REPO_ROOT / cap.POLICY_PATH).read_text(encoding="utf-8"))


def policy_copies() -> list[tuple[str, bytes | None]]:
    """The policy and, when the tracked policy is a keyed redaction (records 877/896), its attestation, for a temporary root."""
    attestation = REPO_ROOT / rve.ATTESTATION_PATH
    return [(cap.POLICY_PATH, (REPO_ROOT / cap.POLICY_PATH).read_bytes()),
            (rve.ATTESTATION_PATH, attestation.read_bytes() if attestation.is_file() else None)]
# Work order 5A-DSE-A2-R1: synthetic test-only batch ids (a far-future date, so never an issued batch). FIXTURE_BATCH_ID names
# the batch directory of the generic capture and finalizer cases; B2_BATCH_ID is the synthetic b2 configuration, which is
# not an issued order, has no manifest entry in the tracked manifest, and exists only in the copies these tests build.
FIXTURE_BATCH_ID = "openalex-venue-year-2099-01-01-b9"
B2_BATCH_ID = "openalex-venue-year-2099-01-02-b2"
B2_ORDER_ID = "openalex-venue-year-2099-01-02"


def entry_index(doc: dict) -> int:
    return next(i for i, b in enumerate(doc["api_capture_batches"]) if b.get("batch_kind") == vm.OVY_BATCH_KIND)


def entry(doc: dict) -> dict:
    return doc["api_capture_batches"][entry_index(doc)]


def validate(doc: dict) -> vm.ValidationResult:
    return vm.validate_document(doc)


# ----------------------------------------------------------------------------------------------------------------------
# Validator: the tracked entry (the reviewed DRAFT, or the reviewed issuance change once the human issues it) and its rules.
# Work order 5A-DSE-9: DRAFT-only and ISSUED-only behaviour is checked on copies (openalex_venue_year_states), so these tests
# hold, unchanged, in both tracked states, and the issuance change touches no test file.
# ----------------------------------------------------------------------------------------------------------------------


EXPECTED_RECORD = {
    "DRAFT": ("DRAFT", "NOT_EXECUTABLE", "NOT_EXECUTABLE", "NOT_EXECUTABLE"),
    "ISSUED": ("ISSUED", "NOT_EXECUTABLE", "NO_VALIDATOR_BLOCKER", "NOT_EXECUTABLE"),
    "EXECUTED": ("EXECUTED", "NOT_EXECUTABLE", "NOT_EXECUTABLE", "NOT_EXECUTABLE"),
}


def record_tuple(record) -> tuple:
    return (record.batch_state, record.state, record.stage_r, record.stage_f, [b.kind for b in record.blockers])


class TrackedEntryTests(unittest.TestCase):
    def test_tracked_manifest_passes_with_exit_three_and_openalex_still_blocked(self):
        result = validate(support.real_manifest())
        self.assertTrue(result.structural_pass, [str(i) for i in result.issues])
        self.assertEqual(vm.EXIT_READINESS_BLOCKED, result.exit_code)
        self.assertEqual("BLOCKED", result.readiness["openalex"].state)
        self.assertEqual(23, len(result.readiness["openalex"].blockers))

    def test_the_tracked_files_are_the_draft_or_the_reviewed_issuance(self):
        """Exactly three tracked states are accepted (states.classify raises for anything else); work order 5A-DSE-A2-R5
        added EXECUTED, the reviewed executed change of the issued entry."""
        self.assertIn(states.tracked().state, ("DRAFT", "ISSUED", "EXECUTED"))

    def test_the_executed_copy_validates_and_reports_the_batch_consumed(self):
        """Work order 5A-DSE-A2-R5 (D12 BD-4): on the EXECUTED copy (the reviewed executed change of the ISSUED copy): no
        issue, and both stages NOT_EXECUTABLE with the CONSUMED blocker, the order still ISSUED."""
        doc, files = states.executed_copy()
        result = states.validate_copy(doc, files)
        self.assertEqual([], [str(i) for i in result.issues])
        self.assertEqual(vm.EXIT_READINESS_BLOCKED, result.exit_code)
        # Work order 5A-DSE-A2-B2P: batch b2's entry follows b1's, in its own tracked state.
        self.assertEqual([("EXECUTED", "NOT_EXECUTABLE", "NOT_EXECUTABLE", "NOT_EXECUTABLE", ["CONSUMED", "PIN_NOT_CONFIRMED"]),
                          states.b2_tracked_record()],
                         [record_tuple(record) for record in result.venue_year_readiness])
        self.assertEqual("ISSUED", vm.load_yaml_strict(files[states.ORDER_PATH].decode("utf-8"))["order_status"])
        stream = io.StringIO()
        vm.report(result, stream)
        self.assertIn(states.REPORT_ENTRY_LINE["EXECUTED"] + "\n", stream.getvalue())
        self.assertIn("CONSUMED " + states.B1_BATCH_ID + ": batch_state is EXECUTED", stream.getvalue())

    def test_the_tracked_entry_reports_exactly_its_state(self):
        state = states.tracked().state
        records = validate(support.real_manifest()).venue_year_readiness
        # Work order 5A-DSE-A2-B2P: b2's entry follows b1's (its own state: test_openalex_venue_year_b2).
        self.assertEqual([states.B1_BATCH_ID, states.b2_tracked().batch_id], [record.batch_id for record in records])
        self.assertEqual(EXPECTED_RECORD[state] + (states.REPORT_BLOCKER_KINDS[state],), tuple(record_tuple(records[0])))

    def test_draft_entry_is_not_executable_for_both_stages(self):
        """On the DRAFT copy (5A-DSE-9: moved off the tracked files, assertions unchanged)."""
        result = states.validate_copy(*states.draft_copy())
        self.assertTrue(result.structural_pass, [str(i) for i in result.issues])
        records = result.venue_year_readiness
        self.assertEqual(2, len(records))  # work order 5A-DSE-A2-B2P: b2 follows, in its own tracked state
        self.assertEqual(states.b2_tracked_record(), record_tuple(records[1]))
        record = records[0]
        self.assertEqual((states.B1_BATCH_ID, "DRAFT", "NOT_EXECUTABLE", "NOT_EXECUTABLE", "NOT_EXECUTABLE"),
                         (record.batch_id, record.batch_state, record.state, record.stage_r, record.stage_f))
        self.assertEqual(["NOT_ISSUED", "RETENTION_NOT_SET", "OPEN_DOCUMENTATION_ITEMS", "PIN_NOT_CONFIRMED"], [b.kind for b in record.blockers])
        self.assertIn("OA-D2, OA-D7", str(record.blockers[2]))

    def test_the_filled_issued_copy_validates_and_leaves_only_the_pin(self):
        """On the ISSUED copy (the reviewed issuance change filled with a stand-in record): no issue, Stage R has no validator
        blocker, Stage F is blocked by PIN_NOT_CONFIRMED only."""
        result = states.validate_copy(*states.issued_copy())
        self.assertEqual([], [str(i) for i in result.issues])
        self.assertEqual(vm.EXIT_READINESS_BLOCKED, result.exit_code)
        self.assertEqual(2, len(result.venue_year_readiness))  # work order 5A-DSE-A2-B2P: b2 follows, in its own tracked state
        self.assertEqual(("ISSUED", "NOT_EXECUTABLE", "NO_VALIDATOR_BLOCKER", "NOT_EXECUTABLE", ["PIN_NOT_CONFIRMED"]),
                         record_tuple(result.venue_year_readiness[0]))
        self.assertEqual(states.b2_tracked_record(), record_tuple(result.venue_year_readiness[1]))

    def test_report_prints_the_section_only_when_the_entry_exists(self):
        state = states.tracked().state
        stream = io.StringIO()
        vm.report(validate(support.real_manifest()), stream)
        self.assertIn("OPENALEX VENUE-YEAR BATCH EXECUTABILITY", stream.getvalue())
        self.assertIn(states.REPORT_ENTRY_LINE[state] + "\n", stream.getvalue())
        for name, copy_ in (("DRAFT", states.draft_copy()), ("ISSUED", states.issued_copy())):
            with self.subTest(copy=name):
                stream = io.StringIO()
                vm.report(states.validate_copy(*copy_), stream)
                self.assertIn(states.REPORT_ENTRY_LINE[name] + "\n", stream.getvalue())
        stream = io.StringIO()
        vm.report(states.validate_copy(*states.draft_copy()), stream)
        self.assertIn("stage_r=NOT_EXECUTABLE; stage_f=NOT_EXECUTABLE", stream.getvalue())
        doc = support.real_manifest()
        # Work order 5A-DSE-A2-B2P: every venue-year entry (b1 and b2) is removed, so the section is not printed.
        doc["api_capture_batches"] = [b for b in doc["api_capture_batches"] if b.get("batch_kind") != vm.OVY_BATCH_KIND]
        stream = io.StringIO()
        result = validate(doc)
        vm.report(result, stream)
        self.assertTrue(result.structural_pass)
        self.assertNotIn("OPENALEX VENUE-YEAR", stream.getvalue())

    def test_the_policy_stratum_digest_recomputes(self):
        text = cap.stratum_list_text(POLICY["dblp_side"]["strata"])
        self.assertEqual(vm.OVY_STRATUM_LIST_SHA256, hashlib.sha256(text).hexdigest())
        self.assertEqual(30, len(POLICY["dblp_side"]["strata"]))
        self.assertEqual(vm.OVY_STRATA, POLICY["dblp_side"]["strata"])

    def test_policy_and_capture_constants_agree_with_the_validator(self):
        self.assertEqual(vm.OVY_SELECT, POLICY["selection"]["select"])
        self.assertEqual(vm.OVY_BOUNDS, {key: POLICY["bounds"][key] for key in vm.OVY_BOUNDS})
        # Work order 5A-DSE-A2-R1: no batch is coded; the capture and the validator derive the same per-batch paths.
        self.assertEqual(vm.OVY_POLICY_PATH, cap.POLICY_PATH)
        for batch_id in (states.B1_BATCH_ID, FIXTURE_BATCH_ID, B2_BATCH_ID):
            with self.subTest(batch_id=batch_id):
                order_id = cap.batch_order_id(batch_id)
                self.assertEqual((vm.ovy_order_path(order_id), vm.ovy_cache_dir(batch_id)),
                                 (cap.order_path_for(order_id), cap.cache_dir_for(batch_id)))
        self.assertEqual((states.B1_ORDER_ID, states.ORDER_PATH, states.B1_CACHE_DIR),
                         (cap.batch_order_id(states.B1_BATCH_ID), cap.order_path_for(states.B1_ORDER_ID), cap.cache_dir_for(states.B1_BATCH_ID)))
        self.assertNotIn("abstract_inverted_index", POLICY["selection"]["select"])


class MutationTests(unittest.TestCase):
    def assert_rejected(self, mutate, code=None, base=None):
        """base None: the tracked manifest; "DRAFT" or "ISSUED": that state's copy, validated with its file copies."""
        if base is None:
            doc, files = support.real_manifest(), {}
        else:
            doc, files = states.draft_copy() if base == "DRAFT" else states.issued_copy()
        mutate(doc)
        result = states.validate_copy(doc, files)
        self.assertFalse(result.structural_pass)
        self.assertEqual(vm.EXIT_STRUCTURAL_FAIL, result.exit_code)
        self.assertNotIn("INTERNAL_VALIDATION_ERROR", result.codes)
        if code:
            self.assertIn(code, result.codes, [str(i) for i in result.issues])
        return result

    def test_bounds_and_request_are_coded(self):
        self.assert_rejected(lambda d: entry(d)["bounds"].__setitem__("stage_f_max_list_get_attempts", 91), "OPENALEX_VENUE_YEAR_BAD_BOUNDS")
        self.assert_rejected(lambda d: entry(d)["bounds"].__setitem__("retries", 1), "OPENALEX_VENUE_YEAR_BAD_BOUNDS")
        self.assert_rejected(lambda d: entry(d)["bounds"].__setitem__("min_seconds_between_request_starts", 1), "OPENALEX_VENUE_YEAR_BAD_BOUNDS")
        self.assert_rejected(lambda d: entry(d)["request"].__setitem__("api_key", True), "OPENALEX_VENUE_YEAR_BAD_REQUEST")
        self.assert_rejected(lambda d: entry(d)["request"].__setitem__("host", "openalex.org"), "OPENALEX_VENUE_YEAR_BAD_REQUEST")
        self.assert_rejected(lambda d: entry(d)["request"]["select"].append("abstract_inverted_index"), "OPENALEX_VENUE_YEAR_BAD_REQUEST")
        self.assert_rejected(lambda d: entry(d)["request"].__setitem__("corpus", "all"), "OPENALEX_VENUE_YEAR_BAD_REQUEST")

    def test_identity_state_and_prose(self):
        self.assert_rejected(lambda d: entry(d).__setitem__("id", "openalex-venue-year-2026-11-09-b1"), "OPENALEX_VENUE_YEAR_ID_MISMATCH")
        self.assert_rejected(lambda d: entry(d).__setitem__("batch_state", "CONSUMED"), "API_BATCH_BAD_STATE")
        self.assert_rejected(lambda d: entry(d).__setitem__("note", "ready"), "OPENALEX_VENUE_YEAR_BAD_PROSE")
        self.assert_rejected(lambda d: entry(d)["statements"].pop(), "OPENALEX_VENUE_YEAR_BAD_PROSE")
        self.assert_rejected(lambda d: entry(d).__setitem__("extra", "x"), "OPENALEX_VENUE_YEAR_UNKNOWN_KEY")
        self.assert_rejected(lambda d: entry(d).__delitem__("source_pin"), "MISSING_FIELD")
        self.assert_rejected(lambda d: entry(d).__setitem__("dblp_derived", True), "API_BATCH_BAD_LABEL")
        self.assert_rejected(lambda d: entry(d).__setitem__("source", "crossref"), "API_BATCH_BAD_PROVIDER")
        self.assert_rejected(lambda d: entry(d).__setitem__("cache_dir", "datasets/cache/openalex/"), "BAD_PATH")

    def test_file_pins_and_bindings(self):
        self.assert_rejected(lambda d: entry(d)["order"].__setitem__("sha256", "0" * 64), "API_BATCH_HASH_MISMATCH")
        self.assert_rejected(lambda d: entry(d)["policy"].__setitem__("sha256", "0" * 64), "API_BATCH_HASH_MISMATCH")
        self.assert_rejected(lambda d: entry(d)["work_order"].__setitem__("sha256", "0" * 64), "API_BATCH_HASH_MISMATCH")
        self.assert_rejected(lambda d: entry(d)["input"].__setitem__("sha256", "1" * 64), "OPENALEX_VENUE_YEAR_BAD_INPUT")
        self.assert_rejected(lambda d: entry(d)["input"].__setitem__("stratum_count", 31), "OPENALEX_VENUE_YEAR_BAD_INPUT")
        # On the DRAFT copy (5A-DSE-9: moved off the tracked files, assertions unchanged): the order says DRAFT, so an ISSUED
        # entry fails its binding (and lacks the issuance block).
        result = self.assert_rejected(lambda d: entry(d).__setitem__("batch_state", "ISSUED"), "OPENALEX_VENUE_YEAR_BINDING", base="DRAFT")
        self.assertIn("OPENALEX_VENUE_YEAR_ISSUANCE_MISSING", result.codes)
        self.assertIn("OPENALEX_VENUE_YEAR_OPEN_ITEMS_UNRULED", result.codes)
        self.assertIn("OPENALEX_VENUE_YEAR_RETENTION_UNSET", result.codes)
        # On the ISSUED copy, the converse: the order says ISSUED, so a DRAFT entry fails its binding, and a DRAFT entry has no
        # issuance block; an entry naming another issuance record than the order's fails its binding too.
        result = self.assert_rejected(lambda d: entry(d).update(batch_state="DRAFT", note=vm.OVY_NOTES["DRAFT"]), "OPENALEX_VENUE_YEAR_BINDING", base="ISSUED")
        self.assertIn("API_BATCH_BAD_STATE", result.codes)
        other = {"path": support.STUB_AUTHORIZATION_PATH, "sha256": "0" * 64}
        self.assert_rejected(lambda d: entry(d)["issuance"].__setitem__("human_order", other), "OPENALEX_VENUE_YEAR_BINDING", base="ISSUED")
        for base in (None, "DRAFT", "ISSUED"):
            with self.subTest(base=base):
                self.assert_rejected(lambda d: entry(d)["source_pin"].__setitem__("candidates", ["S4210231368", "S1"]), "OPENALEX_VENUE_YEAR_BINDING", base=base)
                self.assert_rejected(lambda d: entry(d)["retention"].__setitem__("until", "2026-12-31"), "OPENALEX_VENUE_YEAR_BINDING", base=base)

    def test_source_pin_rules(self):
        self.assert_rejected(lambda d: entry(d)["source_pin"].__setitem__("candidates", ["W4210231368"]), "OPENALEX_VENUE_YEAR_BAD_SOURCE_PIN")
        self.assert_rejected(lambda d: entry(d)["source_pin"].__setitem__("state", "CONFIRMED"), "OPENALEX_VENUE_YEAR_BAD_SOURCE_PIN")
        self.assert_rejected(lambda d: entry(d)["source_pin"].__setitem__("state", "PINNED"), "OPENALEX_VENUE_YEAR_BAD_SOURCE_PIN")

    def test_documentation_item_rules(self):
        self.assert_rejected(lambda d: entry(d)["open_documentation_items"].__setitem__("items_state", "DOCUMENTED"), "OPENALEX_VENUE_YEAR_BAD_DOC_ITEMS")
        # On the DRAFT copy (5A-DSE-9: moved off the tracked files, assertion unchanged): HUMAN_RULING without a resolution.
        self.assert_rejected(lambda d: entry(d)["open_documentation_items"].__setitem__("items_state", "HUMAN_RULING"), "OPENALEX_VENUE_YEAR_BAD_DOC_ITEMS", base="DRAFT")
        # On the ISSUED copy, the same rule from the other side: the ruling's resolution removed, or kept under an OPEN state.
        self.assert_rejected(lambda d: entry(d)["open_documentation_items"].pop("resolution"), "OPENALEX_VENUE_YEAR_BAD_DOC_ITEMS", base="ISSUED")
        self.assert_rejected(lambda d: entry(d)["open_documentation_items"].__setitem__("items_state", "OPEN"), "OPENALEX_VENUE_YEAR_BAD_DOC_ITEMS", base="ISSUED")
        self.assert_rejected(lambda d: entry(d)["open_documentation_items"]["item_states"].__setitem__("OA-D7", "DONE"), "OPENALEX_VENUE_YEAR_BAD_DOC_ITEMS")
        self.assert_rejected(lambda d: entry(d)["open_documentation_items"]["items"].pop(), "OPENALEX_VENUE_YEAR_BAD_DOC_ITEMS")
        self.assert_rejected(lambda d: entry(d)["open_documentation_items"]["record"].__setitem__("sha256", "0" * 64), "API_BATCH_HASH_MISMATCH")

    def test_retention_and_git_surface(self):
        self.assert_rejected(lambda d: entry(d)["retention"].__setitem__("until", "soon"), "OPENALEX_VENUE_YEAR_BAD_RETENTION")
        self.assert_rejected(lambda d: entry(d)["retention"].__setitem__("deletion", "never"), "OPENALEX_VENUE_YEAR_BAD_RETENTION")
        self.assert_rejected(lambda d: entry(d).__setitem__("statements", list(vm.OVY_STATEMENTS[:-1]) + ["iD 0000-0002-1825-0097"]), "OPENALEX_VENUE_YEAR_RAW_ID")
        self.assert_rejected(lambda d: entry(d)["request"].__setitem__("display_name", "x"), "OPENALEX_VENUE_YEAR_NAME_FIELD")
        # 5A-DSE-9: the entry's own fixed note (DRAFT or ISSUED) plus a hash, so the case is the same in both tracked states.
        self.assert_rejected(lambda d: entry(d).__setitem__("note", entry(d)["note"] + " " + "a" * 64), "OPENALEX_VENUE_YEAR_HASH_NOT_ALLOWED")


class ExecutabilityTests(unittest.TestCase):
    """compute_venue_year_readiness over in-memory states, without structural issues."""

    def readiness(self, mutate):
        doc = support.real_manifest()
        mutate(entry(doc))
        return vm.compute_venue_year_readiness(doc, [])[0]

    @staticmethod
    def issued(batch):
        batch["batch_state"] = "ISSUED"
        batch["retention"]["until"] = "2026-12-31"
        batch["open_documentation_items"]["items_state"] = "HUMAN_RULING"

    def test_issued_and_ruled_leaves_only_the_pin_so_stage_r_has_no_validator_blocker(self):
        record = self.readiness(self.issued)
        self.assertEqual(["PIN_NOT_CONFIRMED"], [b.kind for b in record.blockers])
        self.assertEqual(("NO_VALIDATOR_BLOCKER", "NOT_EXECUTABLE", "NOT_EXECUTABLE"), (record.stage_r, record.stage_f, record.state))

    def test_confirmed_pin_clears_stage_f_and_consumes_stage_r(self):
        def mutate(batch):
            self.issued(batch)
            batch["source_pin"]["state"] = "CONFIRMED"
        record = self.readiness(mutate)
        # Repair 5A-DSE-3 (record 110 finding 9): the confirmation names the completed Stage R report, so Stage R is consumed.
        self.assertEqual(([], "NOT_EXECUTABLE", "NO_VALIDATOR_BLOCKER"), (record.blockers, record.stage_r, record.stage_f))

    def test_a_structural_issue_blocks_both_stages(self):
        doc = support.real_manifest()
        for key, value in (("batch_state", "ISSUED"), ):
            entry(doc)[key] = value
        self.issued(entry(doc))
        entry(doc)["source_pin"]["state"] = "CONFIRMED"
        index = entry_index(doc)
        record = vm.compute_venue_year_readiness(doc, [vm.Issue("X", f"api_capture_batches[{index}].bounds", "x")])[0]
        self.assertEqual(["STRUCTURAL"], [b.kind for b in record.blockers])
        self.assertEqual(("NOT_EXECUTABLE", "NOT_EXECUTABLE"), (record.stage_r, record.stage_f))


class PrivateDerivedTests(unittest.TestCase):
    def assert_rejected(self, mutate, code):
        doc = support.real_manifest()
        mutate(doc["private_derived_artifacts"][0])
        result = validate(doc)
        self.assertFalse(result.structural_pass)
        self.assertIn(code, result.codes, [str(i) for i in result.issues])

    def test_tracked_entry_passes_and_binds_the_batch_input(self):
        doc = support.real_manifest()
        item = doc["private_derived_artifacts"][0]
        self.assertEqual(("REAL_RESERIALIZED", False), (item["evidence_class"], item["tracked"]))
        self.assertEqual(entry(doc)["input"]["sha256"], item["sha256"])
        doc["private_derived_artifacts"][0]["id"] = "another-id"
        self.assertIn("OPENALEX_VENUE_YEAR_BAD_INPUT", validate(doc).codes)

    def test_rules(self):
        self.assert_rejected(lambda i: i.__setitem__("path", "datasets/samples/dblp-real/dblp-real-sample.xml"), "PRIVATE_DERIVED_NOT_IN_CACHE")
        self.assert_rejected(lambda i: i.__setitem__("path", "datasets/cache/dblp/2026-10-03/x.xml"), "PRIVATE_DERIVED_NOT_IN_CACHE")
        self.assert_rejected(lambda i: i.__setitem__("path", "datasets/cache/derived/../samples/x.xml"), "PRIVATE_DERIVED_NOT_IN_CACHE")
        self.assert_rejected(lambda i: i.__setitem__("tracked", True), "PRIVATE_DERIVED_TRACKED")
        self.assert_rejected(lambda i: i.__setitem__("registered_sample", True), "PRIVATE_DERIVED_TRACKED")
        self.assert_rejected(lambda i: i.__setitem__("evidence_class", "SYNTHETIC"), "PRIVATE_DERIVED_BAD_KIND")
        self.assert_rejected(lambda i: i.__setitem__("sha256", "XYZ"), "MALFORMED_INTEGRITY")
        self.assert_rejected(lambda i: i["producer"].__setitem__("sha256", "0" * 64), "API_BATCH_HASH_MISMATCH")
        self.assert_rejected(lambda i: i["authority"]["work_order"].__setitem__("sha256", "0" * 64), "API_BATCH_HASH_MISMATCH")
        self.assert_rejected(lambda i: i.__setitem__("extra", 1), "PRIVATE_DERIVED_UNKNOWN_KEY")
        self.assert_rejected(lambda i: i.__setitem__("records", 0), "WRONG_TYPE")

    def test_duplicate_id(self):
        doc = support.real_manifest()
        doc["private_derived_artifacts"].append(copy.deepcopy(doc["private_derived_artifacts"][0]))
        self.assertIn("PRIVATE_DERIVED_DUPLICATE_ID", validate(doc).codes)

    def test_producer_script_is_the_pinned_export_script(self):
        doc = support.real_manifest()
        pinned = doc["private_derived_artifacts"][0]["producer"]
        self.assertEqual("datasets/scripts/export_dblp_private_reserialized.py", pinned["path"])
        self.assertEqual(pinned["sha256"], hashlib.sha256((REPO_ROOT / pinned["path"]).read_bytes()).hexdigest())


# ----------------------------------------------------------------------------------------------------------------------
# Transport: fixed URL shapes, refused before any connection
# ----------------------------------------------------------------------------------------------------------------------


class TransportTests(unittest.TestCase):
    def test_every_url_the_capture_builds_passes_the_shape(self):
        urls = [url for _, url in cap.stage_r_urls(POLICY, ["S9000000001", "S9000000002"])]
        urls.append(cap.stage_f_url(POLICY, ["S9000000001"], 1973, 1, False))
        urls.append(cap.stage_f_url(POLICY, ["S9000000001", "S9000000002"], 2024, 3, True))
        urls.append(cap.single_url(POLICY, "W9000000001"))
        for url in urls:
            with self.subTest(url=url):
                host, path = tr.split_url(url)
                self.assertEqual("api.openalex.org", host)
                self.assertTrue(path.startswith(("/sources?", "/works?", "/works/W")))

    def test_refusals(self):
        good = cap.stage_f_url(POLICY, ["S9000000001"], 1973, 1, False)
        for url in (
            good + "&api_key=x", good.replace("per_page=100", "per_page=200"), good.replace("page=1", "page=4"),
            good.replace("https://", "http://"), good.replace("api.openalex.org", "openalex.org"),
            good.replace("corpus=core", "corpus=all"), good + "&mailto=a", good.replace("page=1", "cursor=*"),
            "https://api.openalex.org/authors?search=x", "https://api.openalex.org/works/W1?select=abstract_inverted_index&x=1",
            "https://api.openalex.org/sources?search=anything&per_page=50", 42,
        ):
            with self.subTest(url=url):
                with self.assertRaises(tr.TransportRefused):
                    tr.split_url(url)

    def test_a_url_with_anything_after_its_shape_is_refused(self):
        """Work order 5A-DSE-A2-R2: the shapes are applied with fullmatch. With match, the closing $ also matched before a
        final newline, so a URL ending in one was accepted (the newline was not part of the sent path)."""
        urls = [url for _, url in cap.stage_r_urls(POLICY, ["S9000000001"])]
        urls += [cap.stage_f_url(POLICY, ["S9000000001"], 1973, 1, False), cap.stage_f_url(POLICY, ["S9000000001"], 2024, 3, True),
                 cap.single_url(POLICY, "W9000000001")]
        self.assertEqual(4, len({shape.pattern for shape in tr.URL_SHAPES}))
        for url in urls:
            tr.split_url(url)  # the URL itself passes
            self.assertTrue(any(shape.match(url + "\n") for shape in tr.URL_SHAPES))  # what match() accepted
            for tail in ("\n", "\r\n", "\r", " ", "\t", "#", "\n\n"):
                with self.subTest(url=url, tail=tail):
                    with self.assertRaises(tr.TransportRefused):
                        tr.split_url(url + tail)
        transport = tr.HttpsTransport(connection_class=lambda *a, **k: self.fail("no connection may be opened"))
        with self.assertRaises(tr.TransportRefused):
            transport.request("GET", urls[0] + "\n", dict(cap.HEADERS), 1.0, 1.0, 1.0)

    def test_request_refuses_before_connecting(self):
        transport = tr.HttpsTransport(connection_class=lambda *a, **k: self.fail("no connection may be opened"))
        url = cap.single_url(POLICY, "W9000000001")
        with self.assertRaises(tr.TransportRefused):
            transport.request("POST", url, dict(cap.HEADERS), 1.0, 1.0, 1.0)
        with self.assertRaises(tr.TransportRefused):
            transport.request("GET", url, dict(cap.HEADERS, Cookie="x"), 1.0, 1.0, 1.0)
        with self.assertRaises(tr.TransportRefused):
            transport.request("GET", url, dict(cap.HEADERS, **{"Accept-Encoding": "gzip"}), 1.0, 1.0, 1.0)
        with self.assertRaises(tr.TransportRefused):
            transport.request("GET", url, dict(cap.HEADERS), 0, 1.0, 1.0)
        with self.assertRaises(tr.TransportRefused):
            transport.request("GET", url, dict(cap.HEADERS), 1.0, 1.0, 0)

    def test_sample_seed_is_bound_to_the_policy_seed(self):
        """Record 110 finding 11: the sample URL is built from selection.seed, and the transport accepts only that seed."""
        url = cap.stage_f_url(POLICY, ["S9000000001"], 2024, 1, True)
        self.assertIn(f"&sample=300&seed={POLICY['selection']['seed']}&", url)
        self.assertEqual(str(POLICY["selection"]["seed"]), tr.SEED)
        self.assertIn("{seed}", POLICY["requests"]["stage_f_sample"])
        tr.split_url(url)
        other = copy.deepcopy(POLICY)
        other["selection"]["seed"] = 42
        with self.assertRaises(tr.TransportRefused):
            tr.split_url(cap.stage_f_url(other, ["S9000000001"], 2024, 1, True))
        other["selection"]["seed"] = "20261108"
        with self.assertRaises(cap.Refusal):
            cap.stage_f_url(other, ["S9000000001"], 2024, 1, True)

    def test_headers_carry_no_contact_address(self):
        self.assertEqual({"Accept", "Accept-Encoding", "User-Agent"}, set(cap.HEADERS))
        self.assertNotIn("@", cap.USER_AGENT)
        self.assertNotIn("mailto", cap.USER_AGENT.lower())


# ----------------------------------------------------------------------------------------------------------------------
# Capture and finalizer over a synthetic fake transport
# ----------------------------------------------------------------------------------------------------------------------


def documented_credits(url):
    """The documented price of a URL the capture builds (record OA-D4): search 10, group_by or list 1, single entity 0."""
    if "/sources?" in url:
        return "10"
    return "0" if "/works/W" in url else "1"


class FakeResponse:
    """credits: "auto" sends the documented price as X-RateLimit-Credits-Used, None sends no such header, else the string.
    read_error: an exception raised by the first read. on_read: a callback run before each read (a fake clock advance)."""

    def __init__(self, status=200, body=b"", headers=None, credits="auto", drop=(), read_error=None, on_read=None):
        self.status = status
        self._body = body
        self.credits = credits
        self.headers = {"Content-Type": "application/json", "X-RateLimit-Remaining": "1000", **(headers or {})}
        for name in drop:
            self.headers.pop(name, None)
        self.read_error = read_error
        self.on_read = on_read
        self.timeouts = []
        self.closed = False

    def set_read_timeout(self, seconds):
        assert seconds > 0
        self.timeouts.append(seconds)

    def read(self, size):
        if self.on_read:
            self.on_read()
        if self.read_error is not None:
            raise self.read_error
        chunk, self._body = self._body[:size], self._body[size:]
        return chunk

    def close(self):
        self.closed = True


class FakeTransport:
    """Responses in order; an exception instance in the list is raised by request() (a connect-phase failure)."""

    def __init__(self, responses):
        self.responses = list(responses)
        self.urls = []
        self.deadlines = []

    def request(self, method, url, headers, connect_timeout, read_timeout, deadline_seconds):
        assert method == "GET" and headers == cap.HEADERS
        tr.split_url(url)  # every URL the capture sends must pass the real transport's shape check
        self.urls.append(url)
        self.deadlines.append((connect_timeout, read_timeout, deadline_seconds))
        response = self.responses.pop(0)
        if isinstance(response, BaseException):
            raise response
        if getattr(response, "credits", None) == "auto":
            response.headers["X-RateLimit-Credits-Used"] = documented_credits(url)
        elif getattr(response, "credits", None) is not None:
            response.headers["X-RateLimit-Credits-Used"] = response.credits
        return response


class FakeClock:
    def __init__(self):
        self.t = 100.0
        self.sleeps = []

    def clock(self):
        return self.t

    def sleep(self, seconds):
        self.sleeps.append(seconds)
        self.t += seconds


def fake_https_connection(log, connect_error=None, send_error=None, recv_error=None, answer=b""):
    """The real http.client.HTTPSConnection with connect() replaced: no socket is ever opened. connect() raises
    connect_error or installs an in-memory socket whose sendall raises send_error and whose recv_into raises recv_error or
    returns the bytes of answer. The real request() and getresponse() run over HttpsTransport's DeadlineSocket."""

    class FakeSock:
        def __init__(self):
            self.pending = answer

        def settimeout(self, seconds):
            pass

        def sendall(self, data):
            log.append("send")
            if send_error is not None:
                raise send_error

        def recv_into(self, buffer):
            log.append("recv")
            if recv_error is not None:
                raise recv_error
            size = min(len(buffer), len(self.pending))
            buffer[:size], self.pending = self.pending[:size], self.pending[size:]
            return size

        def close(self):
            log.append("close")

    class Connection(tr.http.client.HTTPSConnection):  # reached through the transport: a test module imports no network module
        def connect(self):
            log.append("connect")
            if connect_error is not None:
                raise connect_error
            self.sock = FakeSock()

    return Connection


def body(value) -> bytes:
    return json.dumps(value).encode("utf-8")


def source(sid, name, kind="conference"):
    return {"id": f"https://openalex.org/{sid}", "display_name": name, "type": kind, "works_count": 1}


def sources_page(*items):
    return body({"meta": {"count": len(items)}, "results": list(items)})


def grouped(counts):
    return body({"meta": {"count": sum(sum(y.values()) for y in counts.values())},
                 "group_by": [{"key": f"https://openalex.org/{s}", "key_display_name": s, "count": sum(y.values()),
                               "groups": [{"key": str(k), "key_display_name": str(k), "count": v} for k, v in y.items()]}
                              for s, y in counts.items()]})


def work(n, year, sid="S9000000001", authors=2, extra=None):
    record = {"id": f"https://openalex.org/W{9000000000 + n}", "publication_year": year, "title": "Fixture title",
              "display_name": "Fixture title", "primary_location": {"source": {"id": f"https://openalex.org/{sid}"}},
              "authorships": [{"author_position": "middle", "raw_author_name": f"Fixture Author {i}"} for i in range(authors)]}
    record.update(extra or {})
    return record


def works_page(count, records):
    return body({"meta": {"count": count, "page": 1, "per_page": 100}, "results": records})


def small_policy(**bounds):
    policy = copy.deepcopy(POLICY)
    policy["dblp_side"]["strata"] = [1973, 2024]
    policy["bounds"].update(bounds)
    return policy


class CaptureTestCase(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.runs = 0
        self.fresh()

    def fresh(self):
        """A new, empty batch directory (and clock) inside the same temporary directory, for one more run in a test. The
        directory is named by the synthetic FIXTURE_BATCH_ID, as main() names a batch's directory by its id."""
        self.runs += 1
        self.dir = Path(self.tmp.name) / f"run-{self.runs}" / FIXTURE_BATCH_ID
        self.time = FakeClock()

    def tearDown(self):
        self.tmp.cleanup()

    def capture(self, policy, stage, responses, credits_before=0):
        self.transport = FakeTransport(responses)
        return cap.Capture(policy, self.dir, stage, self.transport, clock=self.time.clock, sleep=self.time.sleep,
                           now=lambda: "2026-01-01T00:00:00Z", credits_before=credits_before, batch_id=FIXTURE_BATCH_ID)

    def log(self, stage):
        path = self.dir / ("stage-r" if stage == "R" else "stage-f") / cap.REQUESTS
        return [json.loads(line) for line in path.read_text().splitlines()]


class PureHelperTests(unittest.TestCase):
    def test_strata_read_only_key_prefix_and_year(self):
        xml = (b"<dblp-real-sample><inproceedings key='conf/dac/A'><year>1990</year></inproceedings>"
               b"<inproceedings key='conf/igarss/B'><year>1980</year></inproceedings>"
               b"<inproceedings key='conf/dac/C'><year>1975</year></inproceedings>"
               b"<inproceedings key='conf/dac/D'><year>1990</year></inproceedings></dblp-real-sample>")
        self.assertEqual([1975, 1990], cap.strata_from_export(xml, "conf/dac/"))
        self.assertEqual(b"conf/dac|1975\nconf/dac|1990\n", cap.stratum_list_text([1975, 1990]))
        with self.assertRaises(cap.Refusal):
            cap.strata_from_export(b"<r><x key='conf/dac/E'><year>n/a</year></x></r>", "conf/dac/")

    def test_name_rule(self):
        self.assertEqual("design automation conference", cap.name_rule_match(source("S1", "ACM/IEEE Design Automation Conference (DAC)"), POLICY))
        self.assertEqual("design automation workshop", cap.name_rule_match(source("S1", "Design Automation Workshop"), POLICY))
        self.assertIsNone(cap.name_rule_match(source("S1", "Asia and South Pacific Design Automation Conference (ASP-DAC)"), POLICY))
        self.assertIsNone(cap.name_rule_match(source("S1", "Design, Automation and Test in Europe (DATE)"), POLICY))
        self.assertIsNone(cap.name_rule_match(source("S1", "Journal of Something"), POLICY))
        alternate = dict(source("S1", "DAC"), alternate_titles=["Proceedings Design Automation Conference"])
        self.assertEqual("design automation conference", cap.name_rule_match(alternate, POLICY))

    def test_plan_pages_and_modes(self):
        plan = cap.stage_f_plan(small_policy(), {"S9000000001": {"1973": 40}, "S9000000002": {"1973": 5, "2024": 350}}, ["S9000000001", "S9000000002"])
        self.assertEqual([{"year": 1973, "count": 45, "mode": "all", "pages": 1}, {"year": 2024, "count": 350, "mode": "sample", "pages": 3}], plan["strata"])
        self.assertEqual((4, 345), (plan["list_get_attempts"], plan["expected_records"]))
        only_first = cap.stage_f_plan(small_policy(), {"S9000000001": {"1973": 40}, "S9000000002": {"2024": 350}}, ["S9000000001"])
        self.assertEqual([1, 0], [s["pages"] for s in only_first["strata"]])
        with self.assertRaises(cap.Refusal):
            cap.stage_f_plan(small_policy(stage_f_max_list_get_attempts=2), {"S9000000001": {"2024": 350}}, ["S9000000001"])

    def test_full_policy_ceiling_is_three_pages_per_stratum(self):
        counts = {"S9000000001": {str(y): 10000 for y in POLICY["dblp_side"]["strata"]}}
        plan = cap.stage_f_plan(POLICY, counts, ["S9000000001"])
        self.assertEqual((90, 9000, 90), (plan["list_get_attempts"], plan["expected_records"], plan["planned_credits"]))
        self.assertEqual(POLICY["bounds"]["stage_f_max_list_get_attempts"], math.ceil(300 / 100) * 30)

    def test_credit_plan_is_at_most_112(self):
        """Record 110 finding 1: Stage R 22 credits plus the Stage F ceiling of 90 list GETs at 1 credit and 0 per single."""
        self.assertEqual(22, cap.stage_r_planned_credits(POLICY))
        self.assertEqual(90, cap.stage_f_ceiling_credits(POLICY))
        self.assertEqual(POLICY["bounds"]["max_credits_total"], cap.stage_r_planned_credits(POLICY) + cap.stage_f_ceiling_credits(POLICY))
        self.assertEqual((vm.OVY_STAGE_R_CREDITS, vm.OVY_STAGE_F_CREDITS, vm.OVY_USD_PER_CREDIT, vm.OVY_SEED),
                         ([i["credits"] for i in POLICY["requests"]["stage_r"]], POLICY["requests"]["stage_f_credits"],
                          POLICY["credit_accounting"]["usd_per_credit"], POLICY["selection"]["seed"]))

    def test_parse_credits(self):
        usd = POLICY["credit_accounting"]["usd_per_credit"]
        meta = lambda cost: body({"meta": {"count": 0, "cost_usd": cost}, "results": []})  # noqa: E731
        self.assertEqual((1, "header", None), cap.parse_credits({"x-ratelimit-credits-used": "1"}, b"", usd))
        self.assertEqual((None, None, "CREDIT_HEADER_UNPARSABLE"), cap.parse_credits({"x-ratelimit-credits-used": "0.0950"}, b"", usd))
        self.assertEqual((None, None, "CREDIT_HEADER_UNPARSABLE"), cap.parse_credits({"x-ratelimit-credits-used": "-1"}, b"", usd))
        self.assertEqual((10, "meta.cost_usd", None), cap.parse_credits({}, meta(0.001), usd))
        self.assertEqual((3, "meta.cost_usd", None), cap.parse_credits({}, meta(0.0003), usd))
        self.assertEqual((None, None, "CREDIT_HEADER_UNPARSABLE"), cap.parse_credits({}, meta(0.00015), usd))
        self.assertEqual((None, None, "CREDIT_HEADER_UNPARSABLE"), cap.parse_credits({}, meta("0.0001"), usd))
        self.assertEqual((None, None, "CREDIT_HEADER_MISSING"), cap.parse_credits({}, body({"meta": {"count": 0}}), usd))
        self.assertEqual((None, None, "CREDIT_HEADER_MISSING"), cap.parse_credits({}, b"{not json", usd))


class StageRTests(CaptureTestCase):
    def responses(self):
        return [
            FakeResponse(body=sources_page(source("S9000000001", "Design Automation Conference"), source("S9000000003", "ASP-DAC Design Automation Conference"))),
            FakeResponse(body=sources_page(source("S9000000002", "Design Automation Workshop"))),
            FakeResponse(body=grouped({"S9000000001": {"2024": 250}, "S9000000002": {"1973": 12}})),
            FakeResponse(body=grouped({"S9000000001": {"2024": 260}, "S9000000002": {"1973": 12}})),
        ]

    def run_r(self, responses, policy=None):
        policy = policy or small_policy()
        return cap.run_stage_r(policy, self.capture(policy, "R", responses))

    def test_stage_r_resolves_candidates_counts_and_plan_with_four_spaced_gets(self):
        report = self.run_r(self.responses())
        self.assertIsNone(report["stopped_by"])
        self.assertEqual(4, report["get_attempts"])
        self.assertEqual(["S4210231368", "S9000000001", "S9000000002"], [c["source_id"] for c in report["candidates"]])
        self.assertEqual("PRIOR_CANDIDATE", report["candidates"][0]["matched"])
        self.assertEqual({"S9000000001": {"2024": 250}, "S9000000002": {"1973": 12}}, report["counts_core"])
        self.assertEqual([1, 3], [s["pages"] for s in report["plan_for_all_candidates"]["strata"]])
        self.assertIn("S4210231368|S9000000001|S9000000002", self.transport.urls[2])
        self.assertIn("corpus=all", self.transport.urls[3])
        self.assertTrue(all(abs(s - 1.0) < 1e-9 for s in self.time.sleeps) and len(self.time.sleeps) == 3)
        written = json.loads((self.dir / "stage-r" / cap.STAGE_R_REPORT).read_text())
        self.assertEqual(report, written)
        log = self.log("R")
        self.assertEqual(["HTTP_200"] * 4, [e["outcome"] for e in log])
        # Credits: the documented prices, summed (record 110 finding 1); the search meta.count is recorded (finding 10).
        self.assertEqual(22, report["credits_used_total"])
        self.assertEqual([10, 10, 1, 1], [e["credits_used"] for e in log])
        self.assertEqual([10, 20, 21, 22], [e["credits_spent_total"] for e in log])
        self.assertEqual([i["template"] for i in POLICY["requests"]["stage_r"]], [e["endpoint_template"] for e in log])
        self.assertEqual([(15.0, 30.0, 60.0)] * 4, self.transport.deadlines)
        self.assertTrue(report["source_search_complete"])
        self.assertEqual([{"name": "R1", "meta_count": 2, "results": 2, "complete": True},
                          {"name": "R2", "meta_count": 1, "results": 1, "complete": True}], report["source_searches"])

    def test_a_started_stage_is_consumed(self):
        self.run_r(self.responses())
        with self.assertRaises(cap.Refusal):
            self.run_r(self.responses())

    def test_stops(self):
        for name, first, outcome, attempts in (
            ("429", FakeResponse(status=429, body=b"{}", credits="0"), "HTTP_STATUS_STOP", 1),
            ("403", FakeResponse(status=403, body=b"{}"), "HTTP_STATUS_STOP", 1),
            ("301", FakeResponse(status=301, headers={"Location": "https://example.invalid/"}), "REDIRECT_STOP", 1),
            ("500", FakeResponse(status=500, body=b"x"), "HTTP_STATUS_STOP", 1),
            ("html", FakeResponse(body=b"<html>", headers={"Content-Type": "text/html"}), "WRONG_MEDIA_TYPE", 1),
            ("json", FakeResponse(body=b"{not json"), "MALFORMED_JSON", 1),
            ("envelope", FakeResponse(body=b"{\"meta\": {}}"), "INVALID_ENVELOPE", 1),
            ("credits", FakeResponse(body=sources_page(), headers={"X-RateLimit-Remaining": "5"}), "CREDIT_HEADROOM", 1),
        ):
            with self.subTest(name=name):
                self.fresh()
                responses = [first] + self.responses()[1:]
                report = self.run_r(responses)
                self.assertEqual({"outcome": outcome, "seq": attempts}, report["stopped_by"])
                self.assertEqual(attempts, len(self.transport.urls))

    def test_transport_and_timeout_stops(self):
        """Record 110 finding 5: connect-phase failures, read failures and the request deadline, with a fake clock."""
        later = self.responses()[1:]
        for name, first, outcome in (
            ("connect timeout", TimeoutError("connect"), "TIMEOUT"),
            ("connect failed", ConnectionRefusedError("refused"), "CONNECT_FAILED"),
            ("dns failed", OSError("name resolution"), "CONNECT_FAILED"),
            ("transport refused", tr.TransportRefused("shape"), "TRANSPORT_REFUSED"),
            # Record 127 finding 8: a protocol error in the header phase (request() raises TransportFailure).
            ("header-phase protocol", tr.TransportFailure("BadStatusLine"), "PROTOCOL_ERROR"),
            ("header-phase incomplete", tr.IncompleteBody("IncompleteRead"), "PROTOCOL_ERROR"),
            ("read timeout", FakeResponse(body=sources_page(), read_error=TimeoutError("read")), "TIMEOUT"),
            ("protocol", FakeResponse(body=sources_page(), read_error=tr.TransportFailure("BadStatusLine", b"{\"me")), "PROTOCOL_ERROR"),
            ("incomplete", FakeResponse(body=sources_page(), read_error=tr.IncompleteBody("IncompleteRead", b"{")), "PROTOCOL_ERROR"),
            ("oversized", FakeResponse(body=sources_page(), read_error=tr.OversizedRead(b"{\"meta\"")), "PROTOCOL_ERROR"),
        ):
            with self.subTest(name=name):
                self.fresh()
                report = self.run_r([first] + later)
                self.assertEqual({"outcome": outcome, "seq": 1}, report["stopped_by"])
                self.assertEqual(1, len(self.transport.urls))
                entry = self.log("R")[0]
                self.assertEqual(outcome, entry["outcome"])
                if isinstance(first, FakeResponse) and outcome == "PROTOCOL_ERROR":
                    self.assertEqual(len(first.read_error.partial), entry["raw_body_byte_length"])
                if isinstance(first, BaseException):
                    self.assertEqual((None, 0), (entry["http_status"], entry["raw_body_byte_length"]))

    def test_request_deadline_stops_a_slow_body(self):
        self.fresh()
        clock = self.time

        def slow():
            clock.t += 25.0

        padded = sources_page(source("S9000000001", "Design Automation Conference")) + b" " * 200000  # several chunks, 25 s each
        page = FakeResponse(body=padded, on_read=slow)
        report = self.run_r([page] + self.responses()[1:])
        self.assertEqual({"outcome": "TIMEOUT", "seq": 1}, report["stopped_by"])
        self.assertEqual("TIMEOUT", self.log("R")[0]["outcome"])
        self.assertEqual([30.0, 30.0, 10.0], page.timeouts)  # min(read timeout, time left before the 60 s deadline)

    def test_cumulative_caps(self):
        first = self.responses()[0]
        size = len(first._body)
        report = self.run_r(self.responses(), small_policy(stage_r_max_cumulative_body_bytes=size))
        self.assertEqual({"outcome": "CUMULATIVE_CAP_PRECHECK", "seq": 1}, report["stopped_by"])
        self.assertEqual(1, len(self.transport.urls))
        self.fresh()
        report = self.run_r(self.responses(), small_policy(stage_r_max_cumulative_body_bytes=size + 10))
        self.assertEqual({"outcome": "CUMULATIVE_CAP", "seq": 2}, report["stopped_by"])
        self.assertEqual(size + 11, self.log("R")[-1]["cumulative_body_bytes"])

    def test_get_cap(self):
        report = self.run_r(self.responses(), small_policy(stage_r_max_get_attempts=1))
        self.assertEqual({"outcome": "GET_CAP", "seq": 1}, report["stopped_by"])
        self.assertEqual(1, len(self.transport.urls))

    def test_body_over_cap_stops(self):
        report = self.run_r(self.responses(), small_policy(max_body_bytes_per_request=64))
        self.assertEqual({"outcome": "BODY_OVER_CAP", "seq": 1}, report["stopped_by"])
        self.assertEqual(64, self.log("R")[0]["raw_body_byte_length"])

    def test_credit_stops(self):
        """Record 110 finding 1: missing or unparsable credit headers, a request above its plan, and the 112 ceiling."""
        good = self.responses()
        cases = (
            ("no credits at all", [FakeResponse(body=sources_page(), credits=None)], "CREDIT_HEADER_MISSING", 1),
            ("credits not an integer", [FakeResponse(body=sources_page(), credits="0.0950")], "CREDIT_HEADER_UNPARSABLE", 1),
            ("remaining missing", [FakeResponse(body=sources_page(), drop=("X-RateLimit-Remaining",))], "CREDIT_HEADER_MISSING", 1),
            ("remaining not an integer", [FakeResponse(body=sources_page(), headers={"X-RateLimit-Remaining": "0.0950"})], "CREDIT_HEADER_UNPARSABLE", 1),
            ("search above plan", [FakeResponse(body=sources_page(), credits="11")], "CREDITS_OVER_PLAN", 1),
            ("group_by above plan", good[:2] + [FakeResponse(body=grouped({"S9000000001": {"2024": 1}}), credits="10")], "CREDITS_OVER_PLAN", 3),
        )
        for name, responses, outcome, seq in cases:
            with self.subTest(name=name):
                self.fresh()
                report = self.run_r(responses + self.responses()[len(responses):])
                self.assertEqual({"outcome": outcome, "seq": seq}, report["stopped_by"])
                self.assertEqual(seq, len(self.transport.urls))
        # meta.cost_usd stands in for a missing header.
        self.fresh()
        fallback = FakeResponse(body=body({"meta": {"count": 0, "cost_usd": 0.001}, "results": []}), credits=None)
        report = self.run_r([fallback] + self.responses()[1:])
        self.assertIsNone(report["stopped_by"])
        self.assertEqual((10, "meta.cost_usd"), (self.log("R")[0]["credits_used"], self.log("R")[0]["credits_source"]))
        self.assertEqual(22, report["credits_used_total"])
        # A refusal states its (zero) price and is counted.
        self.fresh()
        report = self.run_r([FakeResponse(status=429, body=b"{}", credits="0")])
        self.assertEqual(0, report["credits_used_total"])

    def test_credit_plan_above_the_ceiling_is_refused_before_the_marker(self):
        policy = small_policy(max_credits_total=111)
        with self.assertRaises(cap.Refusal):
            cap.run_stage_r(policy, self.capture(policy, "R", self.responses()))
        self.assertFalse((self.dir / "stage-r" / cap.MARKER).exists())
        self.assertEqual([], self.transport.urls)

    def test_too_many_sources_stops_before_any_count(self):
        many = [source(f"S90000000{n:02d}", f"Design Automation Conference {n}") for n in range(21)]
        responses = [FakeResponse(body=sources_page(*many)), FakeResponse(body=sources_page())]
        report = self.run_r(responses)
        self.assertEqual({"outcome": "TOO_MANY_SOURCES", "seq": 2}, report["stopped_by"])
        self.assertEqual(2, len(self.transport.urls))

    def test_the_twenty_source_limit_counts_the_merged_prior_candidate(self):
        """Record 110 finding 10: 20 matches plus the prior candidate are 21 IDs, which the transport would refuse."""
        twenty = [source(f"S90000000{n:02d}", f"Design Automation Conference {n}") for n in range(20)]
        report = self.run_r([FakeResponse(body=sources_page(*twenty)), FakeResponse(body=sources_page())])
        self.assertEqual({"outcome": "TOO_MANY_SOURCES", "seq": 2}, report["stopped_by"])
        self.assertEqual(2, len(self.transport.urls))
        self.fresh()
        nineteen = twenty[:19]
        report = self.run_r([FakeResponse(body=sources_page(*nineteen)), FakeResponse(body=sources_page())] + self.responses()[2:])
        self.assertIsNone(report["stopped_by"])
        self.assertEqual(20, len(report["candidates"]))

    def test_an_incomplete_source_search_is_flagged(self):
        more = body({"meta": {"count": 75}, "results": [source("S9000000001", "Design Automation Conference")]})
        report = self.run_r([FakeResponse(body=more)] + self.responses()[1:])
        self.assertIsNone(report["stopped_by"])
        self.assertFalse(report["source_search_complete"])
        self.assertEqual({"name": "R1", "meta_count": 75, "results": 1, "complete": False}, report["source_searches"][0])

    def test_an_internal_error_still_writes_the_report(self):
        class Broken(FakeResponse):
            @property
            def status(self):
                return "not a status"

            @status.setter
            def status(self, value):
                pass

        report = self.run_r([Broken(body=sources_page())])
        # Record 143 NIT 3: a request-level INTERNAL_ERROR keeps its exception type name as detail.
        self.assertEqual({"outcome": "INTERNAL_ERROR", "seq": 1, "detail": "ValueError"}, report["stopped_by"])
        self.assertTrue((self.dir / "stage-r" / cap.STAGE_R_REPORT).is_file())
        # Record 127 finding 3: the attempt is logged with its own INTERNAL_ERROR outcome, exactly once, with no
        # content_outcome line for it.
        log = self.log("R")
        self.assertEqual(1, len(log))
        self.assertEqual((1, "INTERNAL_ERROR", None), (log[0]["seq"], log[0]["outcome"], log[0]["http_status"]))
        self.assertNotIn("content_outcome", log[0])
        self.assertEqual(1, report["get_attempts"])

    def test_an_internal_error_after_the_status_logs_the_partial_answer(self):
        """Record 127 finding 3: an unexpected error while reading the body is logged with the status and bytes read."""
        class Exploding(FakeResponse):
            def read(self, size):
                if self._body:
                    chunk, self._body = self._body[:5], b""
                    return chunk
                raise RuntimeError("unexpected")

        report = self.run_r([Exploding(body=sources_page())])
        self.assertEqual({"outcome": "INTERNAL_ERROR", "seq": 1, "detail": "RuntimeError"}, report["stopped_by"])
        entry = self.log("R")[0]
        self.assertEqual(("INTERNAL_ERROR", 200, 5), (entry["outcome"], entry["http_status"], entry["raw_body_byte_length"]))
        self.assertEqual(5, len((self.dir / "stage-r" / entry["body_file"]).read_bytes()))

    def test_an_unexpected_transport_exception_is_logged(self):
        """Record 127 finding 3: a non-OSError from request() is still one logged attempt."""
        report = self.run_r([ValueError("unexpected")])
        self.assertEqual({"outcome": "INTERNAL_ERROR", "seq": 1, "detail": "ValueError"}, report["stopped_by"])
        self.assertEqual([(1, "INTERNAL_ERROR")], [(e["seq"], e["outcome"]) for e in self.log("R")])

    def test_grouped_counts_must_add_up(self):
        """Record 127 finding 4: a source group whose count differs from the sum of its year counts is INVALID_ENVELOPE."""
        good = {"group_by": [{"key": "https://openalex.org/S9000000001", "count": 7,
                              "groups": [{"key": "1973", "count": 3}, {"key": "2024", "count": 4}]}]}
        self.assertEqual({"S9000000001": {"1973": 3, "2024": 4}}, cap.grouped_counts(good))
        for name, change in (("partial inner level", 9), ("missing outer count", None), ("outer count not an integer", "7")):
            with self.subTest(name=name):
                bad = copy.deepcopy(good)
                bad["group_by"][0]["count"] = change
                with self.assertRaises(cap.Stop) as raised:
                    cap.grouped_counts(bad)
                self.assertEqual("INVALID_ENVELOPE", raised.exception.outcome)
        partial = json.loads(grouped({"S9000000001": {"2024": 250}, "S9000000002": {"1973": 12}}))
        partial["group_by"][0]["count"] = 400  # 150 works in some year the inner level did not return
        responses = self.responses()
        responses[2] = FakeResponse(body=body(partial))
        report = self.run_r(responses)
        self.assertEqual({"outcome": "INVALID_ENVELOPE", "seq": 3}, report["stopped_by"])
        self.assertEqual("INVALID_ENVELOPE", self.log("R")[-1]["content_outcome"])
        self.assertNotIn("plan_for_all_candidates", report)

    def test_stage_r_is_refused_when_its_report_or_log_survives_a_deleted_marker(self):
        """Record 127 risk: deleting only the ignored marker does not reopen Stage R."""
        self.run_r(self.responses())
        stage_dir = self.dir / "stage-r"
        (stage_dir / cap.MARKER).unlink()
        with self.assertRaisesRegex(cap.Refusal, "stage-r-report.json"):
            self.run_r(self.responses())
        self.assertEqual([], self.transport.urls)
        self.assertFalse((stage_dir / cap.MARKER).exists())
        (stage_dir / cap.STAGE_R_REPORT).unlink()
        with self.assertRaisesRegex(cap.Refusal, "requests.jsonl"):
            self.run_r(self.responses())
        self.assertEqual([], self.transport.urls)

    def test_a_leftover_body_file_alone_refuses_the_stage(self):
        """Record 143 NIT 2: with the marker, the report and the log deleted, a retained body file still refuses Stage R
        before any request, so a re-run can neither send R1 again nor collide with 001.body."""
        self.run_r(self.responses())
        stage_dir = self.dir / "stage-r"
        for name in (cap.MARKER, cap.STAGE_R_REPORT, cap.REQUESTS):
            (stage_dir / name).unlink()
        self.assertEqual(["001.body", "002.body", "003.body", "004.body"], sorted(p.name for p in stage_dir.iterdir()))
        with self.assertRaisesRegex(cap.Refusal, "001.body"):
            self.run_r(self.responses())
        self.assertEqual([], self.transport.urls)
        self.assertFalse((stage_dir / cap.MARKER).exists())
        for path in stage_dir.iterdir():  # an empty directory is not a started stage
            path.unlink()
        self.assertIsNone(self.run_r(self.responses())["stopped_by"])

    def run_r_over_the_real_transport(self, **errors):
        """Stage R through HttpsTransport.request with the in-memory connection of fake_https_connection (no socket)."""
        policy, log = small_policy(), []
        transport = tr.HttpsTransport(clock=lambda: 0.0, connection_class=fake_https_connection(log, **errors))
        capture = cap.Capture(policy, self.dir, "R", transport, clock=self.time.clock, sleep=self.time.sleep,
                              now=lambda: "2026-01-01T00:00:00Z")
        return cap.run_stage_r(policy, capture), log

    def test_socket_errors_after_the_request_started_are_protocol_errors(self):
        """Record 143 finding 1: a reset before the status line or a broken pipe on send happens after the request may have
        reached OpenAlex, so it is PROTOCOL_ERROR; only DNS, TCP connect and TLS handshake failures are CONNECT_FAILED."""
        for name, errors, outcome, sent in (
            ("reset before the status line", {"recv_error": ConnectionResetError(104, "reset")}, "PROTOCOL_ERROR", True),
            ("broken pipe on send", {"send_error": BrokenPipeError(32, "broken pipe")}, "PROTOCOL_ERROR", True),
            ("TLS record error after send", {"recv_error": tr.ssl.SSLEOFError("eof")}, "PROTOCOL_ERROR", True),
            ("timeout awaiting the headers", {"recv_error": TimeoutError("read")}, "TIMEOUT", True),
            ("connect refused", {"connect_error": ConnectionRefusedError(111, "refused")}, "CONNECT_FAILED", False),
            ("DNS failure", {"connect_error": OSError(-2, "name resolution")}, "CONNECT_FAILED", False),
            ("TLS handshake failure", {"connect_error": tr.ssl.SSLCertVerificationError("verify")}, "CONNECT_FAILED", False),
        ):
            with self.subTest(name=name):
                self.fresh()
                report, log = self.run_r_over_the_real_transport(**errors)
                self.assertEqual({"outcome": outcome, "seq": 1}, report["stopped_by"])
                self.assertEqual(sent, "send" in log)
                entry = self.log("R")
                self.assertEqual([(1, outcome, None, 0)], [(e["seq"], e["outcome"], e["http_status"], e["raw_body_byte_length"]) for e in entry])
                self.assertEqual(0, report["credits_used_total"])  # a request that may have been billed is not counted


class StageFTests(CaptureTestCase):
    PINNED = ["S9000000001", "S9000000002"]

    def plan(self, policy, counts):
        return cap.stage_f_plan(policy, counts, self.PINNED)

    def good_responses(self):
        r1973 = [work(n, 1973, "S9000000002") for n in range(1, 46)]
        r1973[0]["authorships"] = [{"raw_author_name": "x"}] * 100  # a byline that may be truncated
        sample = [work(n, 2024) for n in range(100, 400)]
        return [
            FakeResponse(body=works_page(45, r1973)),
            FakeResponse(body=works_page(300, sample[0:100])),
            FakeResponse(body=works_page(300, sample[100:200])),
            FakeResponse(body=works_page(300, sample[200:300])),
            FakeResponse(body=body(work(1, 1973, "S9000000002", authors=150))),
        ]

    def run_f(self, responses, policy=None, counts=None, credits_before=22):
        policy = policy or small_policy()
        plan = self.plan(policy, counts or {"S9000000001": {"2024": 350}, "S9000000002": {"1973": 45}})
        return plan, cap.run_stage_f(policy, self.capture(policy, "F", responses, credits_before=credits_before), plan)

    def finalize(self, policy=None):
        policy = policy or small_policy()
        (self.dir / "stage-r").mkdir(parents=True, exist_ok=True)
        if not (self.dir / "stage-r" / cap.MARKER).exists():
            (self.dir / "stage-r" / cap.MARKER).write_bytes(cap.canonical({"batch_id": FIXTURE_BATCH_ID, "stage": "R"}))
            (self.dir / "stage-r" / cap.STAGE_R_REPORT).write_bytes(cap.canonical({"batch_id": FIXTURE_BATCH_ID, "stopped_by": None}))
        return fin.finalize(self.dir, policy)

    def test_stage_f_pages_samples_refetches_and_finalizes(self):
        plan, summary = self.run_f(self.good_responses())
        self.assertIsNone(summary["stopped_by"])
        self.assertEqual((5, 345, 1), (summary["get_attempts"], summary["distinct_records"], summary["truncated_byline_refetches"]))
        self.assertEqual((4, 26), (summary["credits_used"], summary["credits_total_both_stages"]))
        self.assertIn("sample=300&seed=20261108", self.transport.urls[1])
        self.assertNotIn("sample=", self.transport.urls[0])
        self.assertTrue(self.transport.urls[4].startswith("https://api.openalex.org/works/W9000000001?select="))
        policy = small_policy()
        record = self.finalize(policy)
        self.assertEqual({"minimized": "CREATED", "provenance": "CREATED", "batch_record": "CREATED"}, record["outputs"])
        stage_f = record["stage_f"]
        self.assertEqual((5, 5, 0, None, 345), (stage_f["attempted"], stage_f["accepted"], stage_f["stopped"], stage_f["stop"], stage_f["distinct_records"]))
        self.assertEqual({"state": "PUBLISHED", "reasons": []}, stage_f["publication"])
        self.assertEqual(4, stage_f["credits_used"])
        self.assertEqual(summary["membership_sha256"], stage_f["membership_sha256"])
        lines = (self.dir / f"{FIXTURE_BATCH_ID}.minimized.jsonl").read_text().splitlines()
        first = json.loads(lines[0])
        self.assertEqual("https://openalex.org/W9000000001", first["id"])
        self.assertEqual(150, len(first["authorships"]))  # replaced by the single-entity refetch
        self.assertEqual(345, len(lines))
        again = fin.finalize(self.dir, policy)
        self.assertEqual({"minimized": "ALREADY_PRESENT", "provenance": "ALREADY_PRESENT", "batch_record": "ALREADY_PRESENT"}, again["outputs"])
        body_file = self.dir / "stage-f" / "002.body"
        body_file.write_bytes(body_file.read_bytes() + b" ")
        with self.assertRaises(fin.FinalizeError):
            fin.finalize(self.dir, policy)

    def test_stage_f_is_refused_when_its_summary_or_log_survives_a_deleted_marker(self):
        self.run_f(self.good_responses())
        stage_dir = self.dir / "stage-f"
        (stage_dir / cap.MARKER).unlink()
        with self.assertRaisesRegex(cap.Refusal, "stage-f-summary.json"):
            self.run_f(self.good_responses())
        self.assertEqual([], self.transport.urls)
        (stage_dir / cap.STAGE_F_SUMMARY).unlink()
        with self.assertRaisesRegex(cap.Refusal, "requests.jsonl"):
            self.run_f(self.good_responses())
        self.assertEqual([], self.transport.urls)

    def test_the_sidecar_is_written_before_the_records(self):
        """Record 127 NIT 6: an interruption between the writes leaves no minimized file without its sidecar; a rerun completes."""
        self.run_f(self.good_responses())
        original = fin.publish
        written = []

        def interrupted(path, data):
            written.append(path.name)
            if path.name.endswith(".minimized.jsonl"):
                raise OSError("interrupted")
            return original(path, data)

        fin.publish = interrupted
        try:
            with self.assertRaises(OSError):
                self.finalize()
        finally:
            fin.publish = original
        self.assertEqual([f"{FIXTURE_BATCH_ID}.provenance.jsonl", f"{FIXTURE_BATCH_ID}.minimized.jsonl"], written)
        self.assertTrue((self.dir / f"{FIXTURE_BATCH_ID}.provenance.jsonl").is_file())
        self.assertFalse((self.dir / f"{FIXTURE_BATCH_ID}.minimized.jsonl").exists())
        self.assertFalse((self.dir / "batch-record.json").exists())
        record = self.finalize()
        self.assertEqual({"minimized": "CREATED", "provenance": "ALREADY_PRESENT", "batch_record": "CREATED"}, record["outputs"])

    def test_per_record_provenance_sidecar(self):
        """Record 110 finding 3: one provenance line per minimized record, with exactly the policy provenance_fields."""
        self.run_f(self.good_responses())
        record = self.finalize()
        records = [json.loads(line) for line in (self.dir / f"{FIXTURE_BATCH_ID}.minimized.jsonl").read_text().splitlines()]
        raw = (self.dir / f"{FIXTURE_BATCH_ID}.provenance.jsonl").read_bytes()
        lines = [json.loads(line) for line in raw.decode().splitlines()]
        self.assertEqual(hashlib.sha256(raw).hexdigest(), record["stage_f"]["provenance_sha256"])
        self.assertEqual(len(records), len(lines))
        self.assertEqual([r["id"].rsplit("/", 1)[1] for r in records], [line["workId"] for line in lines])
        marker = json.loads((self.dir / "stage-f" / cap.MARKER).read_text())
        log = {e["seq"]: e for e in self.log("F") if "outcome" in e}
        for line in lines:
            self.assertEqual(sorted(POLICY["provenance_fields"]), sorted(line))  # canonical JSON sorts the keys
            entry = log[line["seq"]]
            self.assertEqual((FIXTURE_BATCH_ID, "F", fin.NORMALIZER_VERSION), (line["captureBatchId"], line["stage"], line["normalizerVersion"]))
            self.assertEqual((entry["raw_body_sha256"], entry["raw_body_byte_length"], entry["retrieved_at"], 200, entry["credits_used_header"]),
                             (line["rawBodySha256"], line["rawBodyByteLength"], line["retrievedAt"], line["httpStatus"], line["creditsUsedHeader"]))
            self.assertEqual(entry["endpoint_template"], line["endpointTemplate"])
            self.assertEqual((marker["script_sha256"], marker["transport_sha256"]), (line["scriptSha256"], line["transportSha256"]))
        first, sampled = lines[0], next(line for line in lines if line["stratumKey"] == "conf/dac|2024")
        self.assertEqual(("conf/dac|1973", {"page": 1, "position": 1}, 45, 1), (first["stratumKey"], first["pagePosition"], first["metaCount"], first["seq"]))
        self.assertEqual(5, first["bylineRefetch"]["seq"])
        self.assertEqual(POLICY["requests"]["stage_f_single"], first["bylineRefetch"]["endpointTemplate"])
        self.assertEqual(POLICY["requests"]["stage_f_list"], first["endpointTemplate"])
        self.assertEqual(("300", "20261108", "1", "core"), tuple(sampled["requestParams"][k] for k in ("sample", "seed", "page", "corpus")))
        self.assertEqual(POLICY["requests"]["stage_f_sample"], sampled["endpointTemplate"])
        self.assertIsNone(lines[1]["bylineRefetch"])

    def test_a_stopped_stage_f_is_never_published(self):
        """Record 110 finding 7: PAGE_SET_INCONSISTENT (decided after the pages were logged) and SINGLE_GET_CAP."""
        page = [work(n, 2024) for n in range(1, 101)]
        self.run_f([FakeResponse(body=works_page(150, page)), FakeResponse(body=works_page(150, page[:50]))], counts={"S9000000001": {"2024": 150}})
        record = self.finalize()
        self.assertEqual("REFUSED", record["stage_f"]["publication"]["state"])
        self.assertIn("PAGE_SET_INCONSISTENT", record["stage_f"]["publication"]["reasons"][0])
        self.assertEqual({"minimized": "NOT_PUBLISHED", "provenance": "NOT_PUBLISHED", "batch_record": "CREATED"}, record["outputs"])
        self.assertFalse((self.dir / f"{FIXTURE_BATCH_ID}.minimized.jsonl").exists())
        self.fresh()
        records = [work(n, 1973, "S9000000002", authors=100) for n in range(1, 12)]
        self.run_f([FakeResponse(body=works_page(11, records))], counts={"S9000000002": {"1973": 11}})
        record = self.finalize()
        self.assertEqual("REFUSED", record["stage_f"]["publication"]["state"])
        self.assertFalse((self.dir / f"{FIXTURE_BATCH_ID}.provenance.jsonl").exists())
        self.fresh()
        self.run_f(self.good_responses())
        (self.dir / "stage-f" / "stage-f-summary.json").unlink()
        record = self.finalize()
        self.assertEqual(["Stage F stopped: MISSING_SUMMARY"], record["stage_f"]["publication"]["reasons"])

    def test_an_unrefetched_long_byline_is_flagged(self):
        self.run_f(self.good_responses())
        verified = fin.verify_stage(self.dir / "stage-f", "F", small_policy())
        without_single = [e for e in verified["accepted_entries"] if not e["name"].startswith("S-")]
        marker = json.loads((self.dir / "stage-f" / cap.MARKER).read_text())
        _, _, _, unrefetched = fin.minimize(self.dir / "stage-f", without_single, small_policy(), marker)
        self.assertEqual(["W9000000001"], unrefetched)

    def test_content_stops(self):
        cases = {
            "FORBIDDEN_FIELD": [work(1, 1973, "S9000000002", extra={"abstract_inverted_index": {"a": [0]}})],
            "RECORD_OUTSIDE_STRATUM": [work(1, 1974, "S9000000002")],
            "RECORD_OUTSIDE_STRATUM ": [work(1, 1973, "S9000000099")],
            "INVALID_ENVELOPE": [work(1, 1973, "S9000000002", extra={"primary_location": {"source": "S1"}})],
            "INVALID_ENVELOPE ": [work(1, 1973, "S9000000002", extra={"authorships": 5})],
            "INVALID_ENVELOPE  ": [work(1, 1973, "S9000000002", extra={"primary_location": "S1"})],
            "INVALID_ENVELOPE   ": [work(1, 1973, "S9000000002", extra={"publication_year": "1973"})],
        }
        for outcome, records in cases.items():
            with self.subTest(outcome=outcome):
                self.fresh()
                _, summary = self.run_f([FakeResponse(body=works_page(1, records))], counts={"S9000000002": {"1973": 1}})
                self.assertEqual({"outcome": outcome.strip(), "seq": 1}, summary["stopped_by"])
                self.assertEqual(1, len(self.transport.urls))
                self.assertEqual(outcome.strip(), self.log("F")[-1]["content_outcome"])
                self.assertEqual("REFUSED", self.finalize()["stage_f"]["publication"]["state"])

    def test_any_wrongly_typed_content_is_a_coded_stop(self):
        """Record 110 finding 6: a content error that no explicit check names still stops as INVALID_ENVELOPE, logged."""
        original = cap.authorship_count

        def broken(record):
            raise TypeError("an unexpected shape")

        cap.authorship_count = broken
        try:
            _, summary = self.run_f([FakeResponse(body=works_page(1, [work(1, 1973, "S9000000002")]))], counts={"S9000000002": {"1973": 1}})
        finally:
            cap.authorship_count = original
        self.assertEqual({"outcome": "INVALID_ENVELOPE", "seq": 1}, summary["stopped_by"])
        self.assertEqual("INVALID_ENVELOPE", self.log("F")[-1]["content_outcome"])

    def test_page_set_and_plan_drift_stops(self):
        page = [work(n, 2024) for n in range(1, 101)]
        responses = [FakeResponse(body=works_page(150, page)), FakeResponse(body=works_page(150, page[:50]))]
        _, summary = self.run_f(responses, counts={"S9000000001": {"2024": 150}})
        self.assertEqual({"outcome": "PAGE_SET_INCONSISTENT", "seq": 2}, summary["stopped_by"])
        self.fresh()
        _, summary = self.run_f([FakeResponse(body=works_page(250, page))], counts={"S9000000001": {"2024": 100}})
        self.assertEqual({"outcome": "PLAN_DRIFT", "seq": 1}, summary["stopped_by"])

    def test_plan_drift_across_the_cap(self):
        """Record 110 finding 4: an all stratum that crossed 300 after Stage R, and a sample stratum that fell below 300."""
        page = [work(n, 2024) for n in range(1, 101)]
        plan, summary = self.run_f([FakeResponse(body=works_page(320, page))], counts={"S9000000001": {"2024": 250}})
        self.assertEqual(("all", 3), (plan["strata"][1]["mode"], plan["strata"][1]["pages"]))
        self.assertEqual({"outcome": "PLAN_DRIFT", "seq": 1}, summary["stopped_by"])
        self.assertEqual("PLAN_DRIFT", self.log("F")[-1]["content_outcome"])
        self.fresh()
        plan, summary = self.run_f([FakeResponse(body=works_page(280, page))], counts={"S9000000001": {"2024": 350}})
        self.assertEqual("sample", plan["strata"][1]["mode"])
        self.assertEqual({"outcome": "PLAN_DRIFT", "seq": 1}, summary["stopped_by"])
        self.fresh()  # a sample whose meta.count is the sample size (300) is not drift
        pages = [[work(n, 2024) for n in range(k * 100 + 1, k * 100 + 101)] for k in range(3)]
        _, summary = self.run_f([FakeResponse(body=works_page(300, p)) for p in pages], counts={"S9000000001": {"2024": 350}})
        self.assertIsNone(summary["stopped_by"])

    def test_http_stops_in_stage_f(self):
        page = [work(n, 2024) for n in range(1, 101)]
        for status, outcome in ((302, "REDIRECT_STOP"), (404, "HTTP_STATUS_STOP"), (429, "HTTP_STATUS_STOP"), (503, "HTTP_STATUS_STOP")):
            with self.subTest(status=status):
                self.fresh()
                _, summary = self.run_f([FakeResponse(body=works_page(150, page)), FakeResponse(status=status, body=b"{}")],
                                        counts={"S9000000001": {"2024": 150}})
                self.assertEqual({"outcome": outcome, "seq": 2}, summary["stopped_by"])
                self.assertEqual(2, len(self.transport.urls))

    def test_id_mismatch_on_refetch(self):
        responses = self.good_responses()
        responses[4] = FakeResponse(body=body(work(2, 1973, "S9000000002", authors=150)))
        _, summary = self.run_f(responses)
        self.assertEqual({"outcome": "ID_MISMATCH", "seq": 5}, summary["stopped_by"])
        self.assertEqual("ID_MISMATCH", self.log("F")[-1]["content_outcome"])

    def test_stage_f_caps(self):
        page = [work(n, 2024) for n in range(1, 101)]
        policy = small_policy(stage_f_max_list_get_attempts=1, stage_f_max_single_get_attempts=0)
        with self.assertRaises(cap.Refusal):  # the plan needs 2 list GETs
            self.plan(policy, {"S9000000001": {"2024": 150}})
        plan = self.plan(small_policy(), {"S9000000001": {"2024": 150}})
        capture = self.capture(policy, "F", [FakeResponse(body=works_page(150, page)), FakeResponse(body=works_page(150, page))], credits_before=22)
        summary = cap.run_stage_f(policy, capture, plan)
        self.assertEqual({"outcome": "GET_CAP", "seq": 1}, summary["stopped_by"])
        self.fresh()
        policy = small_policy(max_records=150)  # the confirmed plan fits the order; the run-time cap is tested on its own
        plan = self.plan(small_policy(), {"S9000000001": {"2024": 300}})
        pages = [work(n, 2024) for n in range(1, 301)]
        capture = self.capture(policy, "F", [FakeResponse(body=works_page(300, pages[k:k + 100])) for k in (0, 100, 200)], credits_before=22)
        summary = cap.run_stage_f(policy, capture, plan)
        self.assertEqual({"outcome": "RECORD_CAP", "seq": 3}, summary["stopped_by"])
        self.fresh()
        size = len(works_page(150, page))
        _, summary = self.run_f([FakeResponse(body=works_page(150, page)), FakeResponse(body=works_page(150, page))],
                                policy=small_policy(stage_f_max_cumulative_body_bytes=size + 5), counts={"S9000000001": {"2024": 150}})
        self.assertEqual({"outcome": "CUMULATIVE_CAP", "seq": 2}, summary["stopped_by"])

    def test_credit_stops_in_stage_f(self):
        page = [work(n, 2024) for n in range(100, 200)]
        counts = {"S9000000001": {"2024": 350}}
        _, summary = self.run_f([FakeResponse(body=works_page(350, page), credits="10")], counts=counts)
        self.assertEqual({"outcome": "CREDITS_OVER_PLAN", "seq": 1}, summary["stopped_by"])  # an undocumented sample price
        self.fresh()
        _, summary = self.run_f([FakeResponse(body=works_page(350, page), credits=None)], counts=counts)
        self.assertEqual({"outcome": "CREDIT_HEADER_MISSING", "seq": 1}, summary["stopped_by"])
        self.fresh()
        _, summary = self.run_f([FakeResponse(body=works_page(350, page), headers={"X-RateLimit-Remaining": "1"})], counts=counts)
        self.assertEqual({"outcome": "CREDIT_HEADROOM", "seq": 1}, summary["stopped_by"])  # 2 more pages still planned
        self.fresh()
        responses = self.good_responses()
        responses[4].credits = "1"  # a single entity is planned free
        _, summary = self.run_f(responses)
        self.assertEqual({"outcome": "CREDITS_OVER_PLAN", "seq": 5}, summary["stopped_by"])

    def test_credit_ceiling_refuses_or_stops(self):
        counts = {"S9000000001": {"2024": 350}}
        with self.assertRaises(cap.Refusal):  # 110 credits before plus a 3-credit plan exceed 112
            self.run_f([], counts=counts, credits_before=110)
        self.assertFalse((self.dir / "stage-f" / cap.MARKER).exists())
        self.fresh()
        policy = small_policy()
        plan = self.plan(policy, counts)
        capture = self.capture(policy, "F", [], credits_before=22)
        capture.credits_spent = 88  # as if earlier answers had used the rest of the budget
        summary = cap.run_stage_f(policy, capture, plan)
        self.assertEqual({"outcome": "CREDIT_CAP", "seq": 0}, summary["stopped_by"])
        self.assertEqual([], self.transport.urls)

    def test_single_get_cap_stops_before_any_refetch(self):
        records = [work(n, 1973, "S9000000002", authors=100) for n in range(1, 12)]
        _, summary = self.run_f([FakeResponse(body=works_page(11, records))], counts={"S9000000002": {"1973": 11}})
        self.assertEqual("SINGLE_GET_CAP", summary["stopped_by"]["outcome"])
        self.assertEqual(1, len(self.transport.urls))


class TransportDeadlineTests(unittest.TestCase):
    """Record 110 finding 8: one deadline over connect, the request, the response headers and the body, with a fake clock."""

    class Clock:
        def __init__(self):
            self.t = 0.0

        def __call__(self):
            return self.t

    def connection_class(self, clock, connect_seconds, recv_seconds, log):
        class FakeSock:
            def settimeout(self, seconds):
                log.append(("timeout", seconds))

            def sendall(self, data):
                log.append(("send", len(data)))

            def recv_into(self, buffer):
                clock.t += recv_seconds
                buffer[:2] = b"x\n"
                return 2

            def close(self):
                log.append(("close",))

        class FakeConnection:
            def __init__(self, host, port, timeout, context):
                log.append(("connect-timeout", timeout))
                self.sock = None

            def connect(self):
                clock.t += connect_seconds
                self.sock = FakeSock()

            def request(self, method, path, headers):
                self.sock.sendall(b"GET " + path.encode())

            def getresponse(self):
                stream = self.sock.makefile("rb")
                for _ in range(10):
                    stream.readline()
                raise AssertionError("the deadline must stop the header phase first")

            def close(self):
                if self.sock is not None:
                    self.sock.close()

        return FakeConnection

    def test_slow_headers_hit_the_deadline(self):
        clock, log = self.Clock(), []
        transport = tr.HttpsTransport(clock=clock, connection_class=self.connection_class(clock, 0.0, 25.0, log))
        with self.assertRaises(TimeoutError):
            transport.request("GET", cap.single_url(POLICY, "W9000000001"), dict(cap.HEADERS), 15.0, 30.0, 60.0)
        self.assertEqual(("connect-timeout", 15.0), log[0])
        self.assertEqual([30.0, 30.0, 30.0, 10.0], [entry[1] for entry in log if entry[0] == "timeout"])  # send, then 3 receives
        self.assertEqual(("close",), log[-1])

    def test_a_slow_connect_hits_the_deadline(self):
        clock, log = self.Clock(), []
        transport = tr.HttpsTransport(clock=clock, connection_class=self.connection_class(clock, 61.0, 0.0, log))
        with self.assertRaisesRegex(TimeoutError, "during connect"):
            transport.request("GET", cap.single_url(POLICY, "W9000000001"), dict(cap.HEADERS), 15.0, 30.0, 60.0)
        self.assertNotIn("send", [entry[0] for entry in log])
        self.assertEqual(("close",), log[-1])
        log.clear()  # the connect timeout never exceeds the deadline
        try:
            transport.request("GET", cap.single_url(POLICY, "W9000000001"), dict(cap.HEADERS), 15.0, 30.0, 10.0)
        except TimeoutError:
            pass
        self.assertEqual(("connect-timeout", 10.0), log[0])

    def test_deadline_socket_body_reads(self):
        clock = self.Clock()
        log = []

        class Sock:
            def settimeout(self, seconds):
                log.append(seconds)

            def recv_into(self, buffer):
                clock.t += 20.0
                buffer[:1] = b"a"
                return 1

        wrapped = tr.DeadlineSocket(Sock(), 50.0, 30.0, clock)
        stream = wrapped.makefile("rb")
        wrapped.settimeout(25.0)
        self.assertEqual(b"a", stream.read1(1))
        self.assertEqual(b"a", stream.read1(1))
        self.assertEqual(b"a", stream.read1(1))
        with self.assertRaises(TimeoutError):
            stream.read1(1)
        self.assertEqual([25.0, 25.0, 10.0], log)
        with self.assertRaises(ValueError):
            wrapped.makefile("w")


class TransportErrorPhaseTests(unittest.TestCase):
    """Record 143 finding 1: the transport tags a socket error by whether the request may have been sent."""

    def request(self, **errors):
        log = []
        transport = tr.HttpsTransport(clock=lambda: 0.0, connection_class=fake_https_connection(log, **errors))
        return transport.request("GET", cap.single_url(POLICY, "W9000000001"), dict(cap.HEADERS), 15.0, 30.0, 60.0), log

    def test_errors_from_the_first_send_on_are_request_sent_failures(self):
        for name, errors, original in (
            ("ConnectionResetError before the status line", {"recv_error": ConnectionResetError(104, "reset")}, "ConnectionResetError"),
            ("BrokenPipeError on send", {"send_error": BrokenPipeError(32, "broken pipe")}, "BrokenPipeError"),
            ("ConnectionAbortedError on send", {"send_error": ConnectionAbortedError(103, "aborted")}, "ConnectionAbortedError"),
            ("TLS record error before the status line", {"recv_error": tr.ssl.SSLEOFError("eof")}, "SSLEOFError"),
        ):
            with self.subTest(name=name):
                with self.assertRaises(tr.RequestSentFailure) as raised:
                    self.request(**errors)
                failure = raised.exception
                self.assertIsInstance(failure, tr.TransportFailure)
                self.assertEqual(("protocol", original, original), (failure.kind, str(failure), type(failure.__cause__).__name__))

    def test_errors_before_the_first_send_pass_through_unchanged(self):
        for name, error in (("connect refused", ConnectionRefusedError(111, "refused")), ("DNS", OSError(-2, "name")),
                            ("TLS handshake", tr.ssl.SSLCertVerificationError("verify"))):
            with self.subTest(name=name):
                log = []
                transport = tr.HttpsTransport(clock=lambda: 0.0, connection_class=fake_https_connection(log, connect_error=error))
                with self.assertRaises(type(error)) as raised:
                    transport.request("GET", cap.single_url(POLICY, "W9000000001"), dict(cap.HEADERS), 15.0, 30.0, 60.0)
                self.assertIs(error, raised.exception)
                self.assertNotIsInstance(raised.exception, tr.TransportFailure)
                self.assertNotIn("send", log)

    def test_timeouts_and_protocol_errors_keep_their_types(self):
        with self.assertRaises(TimeoutError) as raised:
            self.request(recv_error=TimeoutError("read"))
        self.assertNotIsInstance(raised.exception, tr.TransportFailure)
        with self.assertRaises(tr.TransportFailure) as raised:  # an empty answer: http.client's RemoteDisconnected
            self.request()
        self.assertNotIsInstance(raised.exception, tr.RequestSentFailure)
        self.assertEqual("RemoteDisconnected", str(raised.exception))

    def test_a_complete_answer_still_returns(self):
        answer = b"HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 2\r\n\r\n{}"
        response, log = self.request(answer=answer)
        self.assertEqual((200, "application/json"), (response.status, response.headers["content-type"]))
        self.assertEqual(b"{}", response.read(10))
        self.assertEqual(["connect", "send"], log[:2])


class GateTests(unittest.TestCase):
    STAGE_R = ["--stage-r", "--execute", "--batch-id", states.B1_BATCH_ID]
    STAGE_F = ["--stage-f", "--execute", "--batch-id", states.B1_BATCH_ID, "--confirmation", "x.json"]

    def run_main(self, argv, repo_root=None, files=None):
        """cap.main with the transport builder replaced by a recorded failure; returns (exit, stderr, builder calls)."""
        calls = []

        def builder():
            calls.append(True)
            raise AssertionError("no transport may be built here")

        out, err = io.StringIO(), io.StringIO()
        with mock.patch.object(cap, "build_real_transport", builder), states.overlay(files or {}):
            code = cap.main(argv, **({} if repo_root is None else {"repo_root": repo_root}), out=out, err=err)
        return code, err.getvalue(), len(calls)

    def copy_root(self, tmp, manifest_text, export=None, files=None):
        """A temporary root holding a manifest copy, the policy copy, the given order (and record) copies and, if given, a
        stand-in for the private export."""
        root = Path(tmp)
        copies = [(cap.MANIFEST_PATH, manifest_text.encode("utf-8"))] + policy_copies() + [
                  (POLICY["dblp_side"]["path"], export)] + list((files or {}).items())
        for rel, data in copies:
            if data is not None:
                (root / rel).parent.mkdir(parents=True, exist_ok=True)
                (root / rel).write_bytes(data)
        return root

    def test_main_refuses_the_draft_order_before_building_a_transport(self):
        """On the DRAFT copy (5A-DSE-9: moved off the tracked files; the Stage F refusal now also names the DRAFT state)."""
        order, manifest = states.draft_files()
        with tempfile.TemporaryDirectory() as tmp:
            root = self.copy_root(tmp, manifest)
            for argv in (self.STAGE_R, self.STAGE_F):
                with self.subTest(argv=argv):
                    code, err, calls = self.run_main(argv, root, {states.ORDER_PATH: order})
                    self.assertEqual((cap.EXIT_REFUSED, 0), (code, calls))
                    self.assertIn("batch_state is DRAFT", err)
            self.assertFalse((root / states.B1_CACHE_DIR).exists())

    def test_main_on_the_issued_copy_refuses_stage_f_and_passes_every_stage_r_validator_gate(self):
        """On the ISSUED copy: Stage F is refused for PIN_NOT_CONFIRMED only; Stage R passes the validator, state, pin and policy
        checks and is refused at the private export (a non-matching stand-in here). No transport is built and nothing is written."""
        _order, manifest, files = states.issued_files()
        with tempfile.TemporaryDirectory() as tmp:
            root = self.copy_root(tmp, manifest, export=b"<dblp></dblp>", files=files)
            code, err, calls = self.run_main(self.STAGE_F, root, files)
            self.assertEqual((cap.EXIT_REFUSED, 0), (code, calls))
            self.assertIn("validator executability blockers for stage F: ['PIN_NOT_CONFIRMED']", err)
            code, err, calls = self.run_main(self.STAGE_R, root, files)
            self.assertEqual((cap.EXIT_REFUSED, 0), (code, calls))
            self.assertIn("the private DBLP export does not match its pinned sha256", err)
            self.assertFalse((root / states.B1_CACHE_DIR).exists())

    def test_main_refuses_the_tracked_state_before_building_a_transport(self):
        """On the tracked files: DRAFT refuses both stages for the state; ISSUED refuses Stage F for PIN_NOT_CONFIRMED only.
        Stage R is not run on the tracked ISSUED files, because its gate would then read the private export in the ignored cache,
        which no test reads; the ISSUED copy above covers it."""
        state = states.tracked().state
        expected = {"DRAFT": "batch_state is DRAFT", "ISSUED": "validator executability blockers for stage F: ['PIN_NOT_CONFIRMED']",
                    "EXECUTED": "batch_state is EXECUTED"}  # work order 5A-DSE-A2-R5: refused on the state, before any file read
        runs = [self.STAGE_R, self.STAGE_F] if state in ("DRAFT", "EXECUTED") else [self.STAGE_F]
        for argv in runs:
            with self.subTest(argv=argv):
                code, err, calls = self.run_main(argv)
                self.assertEqual((cap.EXIT_REFUSED, 0), (code, calls))
                self.assertIn(expected[state], err)

    def test_usage_and_dry_run(self):
        out, err = io.StringIO(), io.StringIO()
        self.assertEqual(cap.EXIT_OK, cap.main([], out=out, err=err))
        self.assertIn("DRY RUN", out.getvalue())
        self.assertEqual(cap.EXIT_USAGE, cap.main(["--stage-r"], out=out, err=err))
        self.assertEqual(cap.EXIT_USAGE, cap.main(["--stage-r", "--stage-f", "--execute"], out=out, err=err))
        self.assertEqual(cap.EXIT_USAGE, cap.main(["--stage-r", "--execute", "--confirmation", "x"], out=out, err=err))
        self.assertEqual(fin.EXIT_OK, fin.main([], out=out, err=err))
        # Work order 5A-DSE-A2-R1: --execute and --finalize need --batch-id; no batch is a default.
        self.assertEqual(cap.EXIT_USAGE, cap.main(["--stage-r", "--execute"], out=out, err=err))
        self.assertEqual(cap.EXIT_USAGE, cap.main(["--stage-f", "--execute", "--confirmation", "x"], out=out, err=err))
        self.assertEqual(fin.EXIT_USAGE, fin.main(["--finalize"], out=out, err=err))
        # Work order 5A-DSE-A2-R2 (record 300 finding 3): the finalizer shape-checks --batch-id with and without --batch-dir,
        # and in the dry run, before anything is read.
        with tempfile.TemporaryDirectory() as tmp, \
                mock.patch.object(cap, "load_policy", side_effect=AssertionError("read before the batch id was checked")):
            for bad in ("openalex-venue-year-2099-01-02-b2\n", "../x", "openalex-venue-year-2099-01-02-b2/../b1", "b2", ""):
                for argv in (["--finalize", "--batch-id", bad, "--batch-dir", tmp], ["--finalize", "--batch-id", bad],
                             ["--batch-id", bad]):
                    with self.subTest(batch_id=bad, argv=argv[:-1]):
                        err = io.StringIO()
                        self.assertEqual(fin.EXIT_USAGE, fin.main(argv, repo_root=Path(tmp), out=io.StringIO(), err=err))
                        self.assertIn("--batch-id: the batch id must be openalex-venue-year-YYYY-MM-DD-bN", err.getvalue())
            self.assertEqual([], list(Path(tmp).iterdir()))
        dry = io.StringIO()
        self.assertEqual(fin.EXIT_OK, fin.main(["--batch-id", B2_BATCH_ID], out=dry, err=io.StringIO()))
        self.assertIn(f"datasets/cache/openalex/{B2_BATCH_ID}/", dry.getvalue())
        plan = io.StringIO()
        self.assertEqual(cap.EXIT_OK, cap.main(["--batch-id", B2_BATCH_ID], out=plan, err=err))
        self.assertIn(f"--batch-id {B2_BATCH_ID}", plan.getvalue())
        self.assertIn(f"datasets/cache/openalex/{B2_BATCH_ID}/", plan.getvalue())
        self.assertNotIn("2026-11-08", out.getvalue() + plan.getvalue())  # the generic plan names no batch
        with tempfile.TemporaryDirectory() as tmp:
            code = cap.main(["--stage-r", "--execute", "--batch-id", "openalex-venue-year-2099-01-02-b2\n"], repo_root=Path(tmp), out=out, err=err)
            self.assertEqual(cap.EXIT_REFUSED, code)
            self.assertEqual([], list(Path(tmp).iterdir()))

    def gate_with(self, pin_state, readiness):
        """Run gate() over a temporary manifest with the validator result replaced: only the gate's own checks are tested."""
        class Result:
            structural_pass = True
            venue_year_readiness = [readiness]

        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "datasets").mkdir()
            manifest = {"api_capture_batches": [{"id": FIXTURE_BATCH_ID, "batch_kind": cap.BATCH_KIND, "batch_state": "ISSUED",
                                                 "source_pin": {"state": pin_state}}]}
            (root / cap.MANIFEST_PATH).write_text(json.dumps(manifest), encoding="utf-8")
            original = vm.validate_text
            vm.validate_text = lambda text: Result()
            try:
                return cap.gate(root, "R", FIXTURE_BATCH_ID)
            finally:
                vm.validate_text = original

    def test_stage_r_is_refused_once_the_pin_is_confirmed(self):
        """Record 110 finding 9: Stage R is consumed in tracked state, whatever the ignored marker says."""
        clear = vm.VenueYearReadiness(FIXTURE_BATCH_ID, "ISSUED", "NO_VALIDATOR_BLOCKER", "NO_VALIDATOR_BLOCKER", "NO_VALIDATOR_BLOCKER", [])
        with self.assertRaisesRegex(cap.Refusal, "Stage R is consumed"):
            self.gate_with("CONFIRMED", clear)
        consumed = vm.VenueYearReadiness(FIXTURE_BATCH_ID, "ISSUED", "NO_VALIDATOR_BLOCKER", "NOT_EXECUTABLE", "NO_VALIDATOR_BLOCKER", [])
        with self.assertRaisesRegex(cap.Refusal, "NOT_EXECUTABLE"):
            self.gate_with("PIN_NOT_CONFIRMED", consumed)
        # Work order 5A-DSE-A2-R1: with every validator gate clear, an entry that does not bind its own order and directory
        # is refused before the policy is read.
        with self.assertRaisesRegex(cap.Refusal, "does not bind its own order"):
            self.gate_with("PIN_NOT_CONFIRMED", clear)

    def test_main_catch_all_reports_a_stop(self):
        def broken(policy, capture):
            raise RuntimeError("unexpected")

        with mock.patch.object(cap, "gate", lambda root, stage, batch_id, confirmation: (POLICY, {}, None, 0)), \
                mock.patch.object(cap, "build_real_transport", lambda: FakeTransport([])), \
                mock.patch.object(cap, "run_stage_r", broken), tempfile.TemporaryDirectory() as tmp:
            out, err = io.StringIO(), io.StringIO()
            self.assertEqual(cap.EXIT_STOPPED, cap.main(["--stage-r", "--execute", "--batch-id", FIXTURE_BATCH_ID], repo_root=Path(tmp),
                                                        out=out, err=err))
            self.assertIn("internal error: RuntimeError", err.getvalue())

    def confirmation_fixture(self, root, report_extra=None, batch_id=FIXTURE_BATCH_ID):
        policy = small_policy()
        report = {"batch_id": batch_id, "stopped_by": None, "candidates": [{"source_id": "S9000000001"}],
                  "counts_core": {"S9000000001": {"2024": 120}}, "credits_used_total": 22, "source_search_complete": True,
                  **(report_extra or {})}
        report_bytes = cap.canonical(report)
        (root / cap.cache_dir_for(batch_id) / "stage-r").mkdir(parents=True, exist_ok=True)
        (root / cap.cache_dir_for(batch_id) / "stage-r" / cap.STAGE_R_REPORT).write_bytes(report_bytes)
        plan = cap.stage_f_plan(policy, report["counts_core"], ["S9000000001"])
        confirmation = {"schema": cap.CONFIRMATION_SCHEMA, "batch_id": batch_id, "confirmed_by": "human",
                        "pinned_source_ids": ["S9000000001"], "stage_r_report_sha256": cap.sha256_hex(report_bytes),
                        "stage_f_plan_sha256": cap.sha256_hex(cap.canonical(plan))}
        return policy, plan, confirmation

    def write_confirmation(self, root, document, batch_id=FIXTURE_BATCH_ID):
        path = root / "confirmation.json"
        path.write_bytes(cap.canonical(document))
        entry_ = {"id": batch_id, "source_pin": {"state": "CONFIRMED", "pinned_source_ids": ["S9000000001"],
                                                 "confirmation": {"sha256": cap.sha256_hex(path.read_bytes())}}}
        return path, entry_

    def test_confirmation_must_match_the_stage_r_report_and_plan(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            policy, plan, confirmation = self.confirmation_fixture(root)
            path, entry_ = self.write_confirmation(root, confirmation)
            self.assertEqual((plan, 22), cap.confirmed_plan(root, policy, entry_, path))
            for key, value in (("stage_f_plan_sha256", "0" * 64), ("stage_r_report_sha256", "0" * 64), ("confirmed_by", "agent"),
                               ("pinned_source_ids", ["S9000000009"])):
                with self.subTest(key=key):
                    path, entry_ = self.write_confirmation(root, dict(confirmation, **{key: value}))
                    with self.assertRaises(cap.Refusal):
                        cap.confirmed_plan(root, policy, entry_, path)
            entry_["source_pin"]["state"] = "PIN_NOT_CONFIRMED"
            with self.assertRaises(cap.Refusal):
                cap.confirmed_plan(root, policy, entry_, path)

    def test_the_confirmation_is_bound_to_its_own_batch(self):
        """Work order 5A-DSE-A2-R1: Stage F reads the Stage R report in the entry's own directory, and the confirmation and
        that report must both name the entry's batch."""
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            policy, plan, confirmation = self.confirmation_fixture(root, batch_id=B2_BATCH_ID)
            path, entry_ = self.write_confirmation(root, confirmation, batch_id=B2_BATCH_ID)
            self.assertEqual((plan, 22), cap.confirmed_plan(root, policy, entry_, path))
            path, entry_ = self.write_confirmation(root, dict(confirmation, batch_id=states.B1_BATCH_ID), batch_id=B2_BATCH_ID)
            with self.assertRaisesRegex(cap.Refusal, "not a valid human pin confirmation for this batch"):
                cap.confirmed_plan(root, policy, entry_, path)
            path, entry_ = self.write_confirmation(root, confirmation, batch_id=states.B1_BATCH_ID)
            with self.assertRaises(OSError):  # b1's own directory, which holds no Stage R report in this root
                cap.confirmed_plan(root, policy, entry_, path)
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            policy, plan, confirmation = self.confirmation_fixture(root, {"batch_id": states.B1_BATCH_ID}, batch_id=B2_BATCH_ID)
            path, entry_ = self.write_confirmation(root, confirmation, batch_id=B2_BATCH_ID)
            with self.assertRaisesRegex(cap.Refusal, "names another batch"):
                cap.confirmed_plan(root, policy, entry_, path)

    def test_confirmation_rules_for_search_completeness_and_credits(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            policy, plan, confirmation = self.confirmation_fixture(root, {"source_search_complete": False})
            path, entry_ = self.write_confirmation(root, confirmation)
            with self.assertRaisesRegex(cap.Refusal, "source_search_incomplete_acknowledged"):
                cap.confirmed_plan(root, policy, entry_, path)
            path, entry_ = self.write_confirmation(root, dict(confirmation, source_search_incomplete_acknowledged=True))
            self.assertEqual((plan, 22), cap.confirmed_plan(root, policy, entry_, path))
        for extra, message in (({"credits_used_total": 111}, "max_credits_total"), ({"credits_used_total": None}, "credit total")):
            with self.subTest(extra=extra), tempfile.TemporaryDirectory() as tmp:
                root = Path(tmp)
                policy, plan, confirmation = self.confirmation_fixture(root, extra)
                path, entry_ = self.write_confirmation(root, confirmation)
                with self.assertRaisesRegex(cap.Refusal, message):
                    cap.confirmed_plan(root, policy, entry_, path)


class OrderExecutorTests(unittest.TestCase):
    """Record 127 NIT 7: the validator binds the order's executor; an ISSUED order names human or orchestrator."""

    def executor_messages(self, order_status, executor, batch_state):
        # 5A-DSE-9: built on the DRAFT copy (order and manifest), not on the tracked files, so it holds in both tracked states.
        draft_order, draft_manifest = states.draft_files()
        order = draft_order.decode("utf-8")
        old = 'executor: "NOT_CHOSEN: the human chooses human or orchestrator at issuance"\n'
        self.assertEqual(1, order.count(old))
        order = order.replace(old, f"executor: {json.dumps(executor)}\n").replace("order_status: DRAFT\n", f"order_status: {order_status}\n")
        doc = vm.load_yaml_strict(draft_manifest)
        entry(doc)["batch_state"] = batch_state
        with tempfile.TemporaryDirectory() as tmp:
            target = Path(tmp) / states.ORDER_PATH
            target.parent.mkdir(parents=True)
            target.write_text(order, encoding="utf-8")
            original = vm.REPO_ROOT
            vm.REPO_ROOT = Path(tmp)
            try:
                result = validate(doc)
            finally:
                vm.REPO_ROOT = original
        return [i.message for i in result.issues if i.code == "OPENALEX_VENUE_YEAR_BINDING" and "executor" in i.message]

    def test_the_draft_order_binds(self):
        """On the DRAFT copy (5A-DSE-9: was test_the_tracked_draft_order_binds on the tracked order; assertions unchanged)."""
        self.assertEqual([], self.executor_messages("DRAFT", "NOT_CHOSEN: the human chooses human or orchestrator at issuance", "DRAFT"))
        self.assertEqual(vm.OVY_EXECUTOR_NOT_CHOSEN, vm.load_yaml_strict(states.draft_files()[0].decode("utf-8"))["executor"])

    def test_the_tracked_order_names_the_executor_of_its_state(self):
        """The tracked DRAFT order has not chosen; the reviewed issuance change names the orchestrator (the ISSUED copy too)."""
        expected = {"DRAFT": vm.OVY_EXECUTOR_NOT_CHOSEN, "ISSUED": "orchestrator", "EXECUTED": "orchestrator"}
        tracked = vm.load_yaml_strict((REPO_ROOT / states.ORDER_PATH).read_text(encoding="utf-8"))
        self.assertEqual(expected[states.tracked().state], tracked["executor"])
        self.assertEqual("orchestrator", vm.load_yaml_strict(states.issued_files()[0].decode("utf-8"))["executor"])

    def test_an_issued_order_must_name_an_allowed_executor(self):
        for executor in ("human", "orchestrator"):
            with self.subTest(executor=executor):
                self.assertEqual([], self.executor_messages("ISSUED", executor, "ISSUED"))
        for executor in ("NOT_CHOSEN: the human chooses human or orchestrator at issuance", "dataset-engineer", "Human", ""):
            with self.subTest(executor=executor):
                self.assertEqual(1, len(self.executor_messages("ISSUED", executor, "ISSUED")))
        self.assertEqual(1, len(self.executor_messages("DRAFT", "anyone", "DRAFT")))


class TrackedStateTests(unittest.TestCase):
    """5A-DSE-9: states.classify accepts the reviewed DRAFT and the filled reviewed issuance change, and nothing else."""

    def reader(self, files):
        return lambda path: states.sha(files[path]) if path in files else None

    def test_the_embedded_change_is_the_reviewed_template(self):
        order, section = states.templates()
        self.assertEqual(states.DRAFT_ORDER_SHA256, states.sha(states.draft_files()[0]))
        self.assertEqual(states.ISSUED_ORDER_TEMPLATE_SHA256, states.sha(order.encode("utf-8")))
        self.assertEqual(states.ISSUED_SECTION_TEMPLATE_SHA256, states.sha(section.encode("utf-8")))
        self.assertEqual((2, 2, 0), (order.count(states.P), order.count(states.H), order.count(states.O)))
        self.assertEqual((2, 2, 1), (section.count(states.P), section.count(states.H), section.count(states.O)))
        self.assertFalse(vm.default_path_exists(states.STAND_IN_RECORD_PATH), "the stand-in record must not exist")

    def test_both_reviewed_states_classify(self):
        draft_order, draft_manifest = states.draft_files()
        self.assertEqual("DRAFT", states.classify(draft_order, draft_manifest).state)
        order, manifest, files = states.issued_files()
        result = states.classify(order, manifest, self.reader(files))
        self.assertEqual(("ISSUED", (states.STAND_IN_RECORD_PATH, states.sha(states.STAND_IN_RECORD))), (result.state, result.record))
        self.assertEqual((draft_order, draft_manifest), (result.draft_order, result.draft_manifest))

    def test_anything_else_is_refused(self):
        draft_order, draft_manifest = states.draft_files()
        order, manifest, files = states.issued_files()
        text = order.decode("utf-8")
        start, end = states.section_bounds(manifest)
        cases = {
            "DRAFT order, one value changed": (draft_order.replace(b"  until: NOT_SET_BY_HUMAN\n", b"  until: \"2026-11-26\"\n"), draft_manifest, files),
            "DRAFT order with the ISSUED section": (draft_order, manifest, files),
            "ISSUED order with the DRAFT section": (order, draft_manifest, files),
            "ISSUED order naming another executor": (text.replace("executor: orchestrator\n", "executor: human\n").encode("utf-8"), manifest, files),
            "ISSUED order with another retention date": (text.replace('  until: "2026-11-26"\n', '  until: "2026-12-31"\n').encode("utf-8"), manifest, files),
            "ISSUED section pinning the DRAFT order": (order, manifest.replace(states.sha(order), states.DRAFT_ORDER_SHA256), files),
            "ISSUED section with another note": (order, manifest[:start] + manifest[start:end].replace("ISSUED by the human:", "ISSUED by a human:") + manifest[end:], files),
            "issuance record absent": (order, manifest, {}),
            "issuance record with other bytes": (order, manifest, {states.STAND_IN_RECORD_PATH: b"other"}),
            "no issuance record named": (text.replace("issuance:\n  human_order:", "issued:\n  human_order:").encode("utf-8"), manifest, files),
        }
        for name, (case_order, case_manifest, case_files) in cases.items():
            with self.subTest(case=name):
                with self.assertRaises(states.StateError):
                    states.classify(case_order, case_manifest, self.reader(case_files))
        outside = "../" + states.STAND_IN_RECORD_PATH
        order2, manifest2, files2 = states.issued_files(record_path="docs/agent-runs/" + outside)
        with self.assertRaises(states.StateError):
            states.classify(order2, manifest2, self.reader(files2))


class StopNameTests(unittest.TestCase):
    """Record 127 finding 1: every stop the capture can record is named in its docstring, the policy and the order yaml."""

    NOT_STOPS = {"CONFIRMED", "GET", "HTTP_200", "ISSUED", "NO_VALIDATOR_BLOCKER", "PIN_NOT_CONFIRMED", "PRIOR_CANDIDATE"}

    def test_every_coded_stop_is_named_everywhere(self):
        import ast
        import re

        source = (REPO_ROOT / "datasets/scripts/capture_openalex_venue_year.py").read_text(encoding="utf-8")
        literals = {node.value for node in ast.walk(ast.parse(source))
                    if isinstance(node, ast.Constant) and isinstance(node.value, str) and re.fullmatch(r"[A-Z][A-Z0-9_]{2,}", node.value)}
        stops = literals - self.NOT_STOPS
        self.assertIn("WRONG_MEDIA_TYPE", stops)
        self.assertIn("PLAN_REFUSED", stops)
        order = vm.load_yaml_strict((REPO_ROOT / states.ORDER_PATH).read_text(encoding="utf-8"))
        texts = {"capture docstring": cap.__doc__, "policy stops": " ".join(POLICY["stops"]), "order stages.stops": order["stages"]["stops"]}
        for where, text in texts.items():
            for stop in sorted(stops):
                with self.subTest(where=where, stop=stop):
                    self.assertRegex(text, rf"(?<![A-Z_]){stop}(?![A-Z_])")
        self.assertNotIn("CREDITS_DISAGREE", cap.__doc__)


class PolicyBindingTests(unittest.TestCase):
    """Record 110 findings 1 and 11: the validator binds the policy seed, the sample template and the credit plan."""

    def binding_messages(self, mutate):
        policy = copy.deepcopy(POLICY)
        mutate(policy)
        with tempfile.TemporaryDirectory() as tmp:
            target = Path(tmp) / vm.OVY_POLICY_PATH
            target.parent.mkdir(parents=True)
            target.write_text(json.dumps(policy), encoding="utf-8")
            original = vm.REPO_ROOT
            vm.REPO_ROOT = Path(tmp)
            try:
                result = validate(support.real_manifest())
            finally:
                vm.REPO_ROOT = original
        # Only the policy file is replaced, so only the policy's binding messages are read.
        return [i.message for i in result.issues if i.code == "OPENALEX_VENUE_YEAR_BINDING" and "the policy's" in i.message]

    def test_the_unchanged_policy_binds(self):
        self.assertEqual([], self.binding_messages(lambda p: None))

    def test_mutations_are_rejected(self):
        for name, mutate, needle in (
            ("seed", lambda p: p["selection"].__setitem__("seed", 42), "selection.seed"),
            ("hard-coded seed", lambda p: p["requests"].__setitem__("stage_f_sample", p["requests"]["stage_f_sample"].replace("{seed}", "20261108")), "stage_f_sample"),
            ("sample credits", lambda p: p["requests"]["stage_f_credits"].__setitem__("sample", 10), "stage_f_credits"),
            ("single credits", lambda p: p["requests"]["stage_f_credits"].__setitem__("single", 1), "stage_f_credits"),
            ("search credits", lambda p: p["requests"]["stage_r"][0].__setitem__("credits", 1), "stage_r credits"),
            ("usd per credit", lambda p: p["credit_accounting"].__setitem__("usd_per_credit", 0.001), "usd_per_credit"),
        ):
            with self.subTest(name=name):
                messages = self.binding_messages(mutate)
                self.assertTrue(any(needle in m for m in messages), messages)


# ----------------------------------------------------------------------------------------------------------------------
# Private export script
# ----------------------------------------------------------------------------------------------------------------------


class ExportScriptTests(unittest.TestCase):
    def test_dry_run_reads_and_writes_nothing(self):
        out, err = io.StringIO(), io.StringIO()
        self.assertEqual(exp.EXIT_OK, exp.main([], out=out, err=err))
        self.assertIn("DRY RUN", out.getvalue())
        self.assertEqual(exp.EXIT_USAGE, exp.main(["--dir", "x"], out=out, err=err))

    def test_refuses_a_bundle_that_is_not_the_pinned_one(self):
        tracked = (REPO_ROOT / exp.TRACKED_SUBSET).read_bytes()
        with self.assertRaises(exp.Refusal):
            exp.build_export(b'{"key": "synthetic"}\n', tracked)

    def test_output_must_be_inside_the_ignored_derived_cache(self):
        for directory in ("datasets/samples/dblp-real", "datasets/cache/dblp/2026-10-03", "datasets/scripts"):
            with self.subTest(directory=directory):
                with self.assertRaises((exp.Refusal, exp.v1.Refusal)):
                    exp.check_output_dir(REPO_ROOT / directory, REPO_ROOT)
        exp.check_output_dir(REPO_ROOT / exp.DEFAULT_DIR, REPO_ROOT)

    def test_record_serializer_round_trips_the_tracked_subset(self):
        root = exp.ElementTree.fromstring((REPO_ROOT / exp.TRACKED_SUBSET).read_bytes())
        for element in root:
            again = exp.ElementTree.fromstring(exp.record_bytes(element))
            self.assertEqual(exp.record_bytes(element), exp.record_bytes(again))


# ----------------------------------------------------------------------------------------------------------------------
# Work order 225 (human order 223 section 2): failure class and phase, framing headers and the two credit fields, over the
# in-memory fake transport and the in-memory connection of fake_https_connection (no socket). The loopback TLS cases are in
# test_openalex_venue_year_tls.py.
# ----------------------------------------------------------------------------------------------------------------------

# The exact key set of batch b1's one request line (record 218, requests.sanitized.jsonl), written before work order 225.
B1_LOG_KEYS = {"body_file", "credits_spent_total", "credits_used_header", "cumulative_body_bytes", "endpoint_template", "http_status",
               "name", "outcome", "planned_credits", "raw_body_byte_length", "raw_body_sha256", "remaining_header", "retrieved_at",
               "seq", "stage", "url"}


class DiagnosticsTests(CaptureTestCase):
    def run_r(self, responses, policy=None):
        policy = policy or small_policy()
        return cap.run_stage_r(policy, self.capture(policy, "R", responses))

    def good(self):
        return StageRTests.responses(self)

    def test_a_body_failure_after_billed_headers_keeps_both_credit_fields(self):
        """The b1 case: HTTP 200 headers stating 10 credits, then a socket error before any body byte."""
        page = FakeResponse(body=b"", headers={"Transfer-Encoding": "chunked"}, read_error=ConnectionResetError(104, "secret-text-1"))
        report = self.run_r([page])
        self.assertEqual({"outcome": "PROTOCOL_ERROR", "seq": 1}, report["stopped_by"])  # unchanged shape
        [entry] = self.log("R")
        self.assertEqual(("PROTOCOL_ERROR", 200, 0, "10", 10), (entry["outcome"], entry["http_status"], entry["raw_body_byte_length"],
                                                              entry["credits_used_header"], entry["credits_header_observed"]))
        self.assertNotIn("credits_used", entry)  # credits_used keeps its meaning: only after a completed body read
        self.assertEqual(("ConnectionResetError", "body"), (entry["failure_class"], entry["failure_phase"]))
        self.assertEqual({"content-type": "application/json", "transfer-encoding": "chunked"}, entry["framing_headers"])
        self.assertEqual((0, 10), (report["credits_used_total"], report["credits_header_observed_total"]))
        self.assertEqual({"seq": 1, "outcome": "PROTOCOL_ERROR", "failure_class": "ConnectionResetError", "failure_phase": "body",
                          "framing_headers": {"content-type": "application/json", "transfer-encoding": "chunked"}},
                         report["stop_diagnostics"])
        self.assertTrue(B1_LOG_KEYS < set(entry))  # every field of the old line is still written
        text = (self.dir / "stage-r" / cap.REQUESTS).read_text() + (self.dir / "stage-r" / cap.STAGE_R_REPORT).read_text()
        self.assertNotIn("secret-text-1", text)  # never an exception message

    def test_body_failure_classes_name_the_wrapped_exception(self):
        for name, error, expected in (
            ("chunked stream ended (http.client IncompleteRead)", tr.IncompleteBody("IncompleteRead", b"", original_class="IncompleteRead"), "IncompleteRead"),
            ("Content-Length stream ended early", tr.IncompleteBody("Content-Length body ended early"), "IncompleteBody"),
            ("other protocol error", tr.TransportFailure("LineTooLong", original_class="LineTooLong"), "LineTooLong"),
            ("TLS record error", tr.ssl.SSLEOFError("secret-text-2"), "SSLEOFError"),
            ("oversized read", tr.OversizedRead(b""), "OversizedRead"),
            ("an unusable class name", tr.TransportFailure("x", original_class="bad name\n"), "unrecognized"),
        ):
            with self.subTest(name=name):
                self.fresh()
                report = self.run_r([FakeResponse(body=b"", read_error=error)])
                entry = self.log("R")[0]
                self.assertEqual(("PROTOCOL_ERROR", expected, "body"), (entry["outcome"], entry["failure_class"], entry["failure_phase"]))
                self.assertEqual(expected, report["stop_diagnostics"]["failure_class"])
                self.assertNotIn("secret-text-2", (self.dir / "stage-r" / cap.REQUESTS).read_text())

    def test_body_timeouts(self):
        report = self.run_r([FakeResponse(body=b"", read_error=TimeoutError("timed out"))])
        entry = self.log("R")[0]
        self.assertEqual(("TIMEOUT", "TimeoutError", "body", 10), (entry["outcome"], entry["failure_class"], entry["failure_phase"],
                                                                   entry["credits_header_observed"]))
        self.assertEqual((0, 10), (report["credits_used_total"], report["credits_header_observed_total"]))
        self.fresh()
        report = self.run_r([FakeResponse(body=b"", read_error=tr.RequestDeadline("request deadline"))])
        self.assertEqual(("RequestDeadline", "body"), (self.log("R")[0]["failure_class"], self.log("R")[0]["failure_phase"]))
        self.fresh()  # the capture's own deadline check raises nothing: class null, phase body

        def slow():
            self.time.t += 61.0

        report = self.run_r([FakeResponse(body=sources_page(), on_read=slow)])
        self.assertEqual({"outcome": "TIMEOUT", "seq": 1}, report["stopped_by"])
        self.assertEqual({"seq": 1, "outcome": "TIMEOUT", "failure_class": None, "failure_phase": "body",
                          "framing_headers": {"content-type": "application/json"}}, report["stop_diagnostics"])

    def test_request_phase_failures_over_the_real_transport(self):
        for name, errors, outcome, klass, phase in (
            ("reset before the status line", {"recv_error": ConnectionResetError(104, "x")}, "PROTOCOL_ERROR", "ConnectionResetError", "headers"),
            ("broken pipe on send", {"send_error": BrokenPipeError(32, "x")}, "PROTOCOL_ERROR", "BrokenPipeError", "send"),
            ("TLS record error before the status line", {"recv_error": tr.ssl.SSLEOFError("x")}, "PROTOCOL_ERROR", "SSLEOFError", "headers"),
            ("empty answer", {}, "PROTOCOL_ERROR", "RemoteDisconnected", "headers"),
            ("timeout awaiting the headers", {"recv_error": TimeoutError("x")}, "TIMEOUT", "TimeoutError", "headers"),
            ("timeout on send", {"send_error": TimeoutError("x")}, "TIMEOUT", "TimeoutError", "send"),
        ):
            with self.subTest(name=name):
                self.fresh()
                report, _ = StageRTests.run_r_over_the_real_transport(self, **errors)
                [entry] = self.log("R")
                self.assertEqual((outcome, None, klass, phase), (entry["outcome"], entry["http_status"], entry["failure_class"], entry["failure_phase"]))
                self.assertNotIn("framing_headers", entry)  # no headers arrived
                self.assertNotIn("credits_header_observed", entry)
                self.assertEqual({"seq": 1, "outcome": outcome, "failure_class": klass, "failure_phase": phase}, report["stop_diagnostics"])
                self.assertEqual((0, 0), (report["credits_used_total"], report["credits_header_observed_total"]))

    def test_other_outcomes_carry_no_failure_diagnostics(self):
        for name, errors, outcome in (
            ("connect refused", {"connect_error": ConnectionRefusedError(111, "x")}, "CONNECT_FAILED"),
            ("TLS handshake", {"connect_error": tr.ssl.SSLCertVerificationError("x")}, "CONNECT_FAILED"),
        ):
            with self.subTest(name=name):
                self.fresh()
                report, _ = StageRTests.run_r_over_the_real_transport(self, **errors)
                [entry] = self.log("R")
                self.assertEqual(outcome, entry["outcome"])
                self.assertFalse({"failure_class", "failure_phase"} & set(entry))
                self.assertIsNone(report["stop_diagnostics"])
        self.fresh()
        report = self.run_r([FakeResponse(status=503, body=b"{}", credits="0")])
        entry = self.log("R")[0]
        self.assertEqual(("HTTP_STATUS_STOP", 0, 0), (entry["outcome"], entry["credits_used"], entry["credits_header_observed"]))
        self.assertFalse({"failure_class", "failure_phase"} & set(entry))
        self.assertIsNone(report["stop_diagnostics"])

    def test_a_completed_stage_reports_equal_totals_and_no_stop_diagnostics(self):
        report = self.run_r(self.good())
        self.assertIsNone(report["stopped_by"])
        self.assertIsNone(report["stop_diagnostics"])
        self.assertEqual((22, 22), (report["credits_used_total"], report["credits_header_observed_total"]))
        for entry in self.log("R"):
            self.assertEqual(entry["credits_used"], entry["credits_header_observed"])
            self.assertEqual({"content-type": "application/json"}, entry["framing_headers"])
            self.assertFalse({"failure_class", "failure_phase"} & set(entry))
        self.fresh()  # credits from meta.cost_usd are accounted but were not stated in a header
        fallback = FakeResponse(body=body({"meta": {"count": 0, "cost_usd": 0.001}, "results": []}), credits=None)
        report = self.run_r([fallback] + self.good()[1:])
        self.assertEqual((22, 12), (report["credits_used_total"], report["credits_header_observed_total"]))
        self.assertIsNone(self.log("R")[0]["credits_header_observed"])

    def test_stage_f_summary_carries_the_same_fields(self):
        policy = small_policy()
        plan = cap.stage_f_plan(policy, {"S9000000001": {"1973": 5}}, ["S9000000001"])
        capture = self.capture(policy, "F", [FakeResponse(body=b"", read_error=ConnectionResetError(104, "x"))], credits_before=22)
        summary = cap.run_stage_f(policy, capture, plan)
        self.assertEqual({"outcome": "PROTOCOL_ERROR", "seq": 1}, summary["stopped_by"])
        self.assertEqual((0, 1), (summary["credits_used"], summary["credits_header_observed_total"]))
        self.assertEqual(("ConnectionResetError", "body"), (summary["stop_diagnostics"]["failure_class"], summary["stop_diagnostics"]["failure_phase"]))

    def test_framing_header_values_are_sanitized(self):
        headers = {"content-length": "12", "transfer-encoding": "chunked", "content-encoding": "gzip\r\nx", "content-type": "é",
                   "x-other": "never kept", "set-cookie": "never kept"}
        self.assertEqual({"content-length": "12", "transfer-encoding": "chunked", "content-encoding": "unrecognized", "content-type": "unrecognized"},
                         cap.framing_headers(headers))
        self.assertEqual("unrecognized", cap.framing_headers({"content-type": "a" * 129})["content-type"])
        self.assertEqual({}, cap.framing_headers({}))
        self.assertEqual((10, None, None), (cap.observed_header_credits({"x-ratelimit-credits-used": " 10 "}),
                                            cap.observed_header_credits({"x-ratelimit-credits-used": "1.5"}), cap.observed_header_credits({})))

    def test_the_finalizer_still_reads_the_old_log_and_the_new_one(self):
        """b1's request line and report have no work order 225 field; the finalizer accounts both shapes alike."""
        url = cap.stage_r_urls(POLICY, ["S0"])[0][1]
        old_line = {"body_file": None, "credits_spent_total": 0, "credits_used_header": "10", "cumulative_body_bytes": 0,
                    "endpoint_template": url, "http_status": 200, "name": "R1", "outcome": "PROTOCOL_ERROR", "planned_credits": 10,
                    "raw_body_byte_length": 0, "raw_body_sha256": hashlib.sha256(b"").hexdigest(), "remaining_header": "990",
                    "retrieved_at": "2026-01-01T00:00:00Z", "seq": 1, "stage": "R", "url": url}
        self.assertEqual(B1_LOG_KEYS, set(old_line))
        old_report = {"batch_id": FIXTURE_BATCH_ID, "credits_used_total": 0, "cumulative_body_bytes": 0, "get_attempts": 1, "stage": "R",
                      "stopped_by": {"outcome": "PROTOCOL_ERROR", "seq": 1}}
        stage_dir = self.dir / "stage-r"
        stage_dir.mkdir(parents=True)
        (stage_dir / cap.MARKER).write_bytes(cap.canonical({"batch_id": FIXTURE_BATCH_ID, "stage": "R"}))
        (stage_dir / cap.REQUESTS).write_bytes(cap.canonical(old_line))
        (stage_dir / cap.STAGE_R_REPORT).write_bytes(cap.canonical(old_report))
        old = fin.finalize(self.dir, POLICY)
        self.fresh()
        self.run_r([FakeResponse(body=b"", read_error=ConnectionResetError(104, "x"))])
        new = fin.finalize(self.dir, POLICY)
        for record in (old, new):
            self.assertEqual((1, 0, 1, {"seq": 1, "outcome": "PROTOCOL_ERROR"}, 0, 0),
                             tuple(record["stage_r"][k] for k in ("attempted", "accepted", "stopped", "stop", "credits_used", "cumulative_body_bytes")))
            self.assertEqual({"outcome": "PROTOCOL_ERROR", "seq": 1}, record["stage_r_stopped_by"])
            self.assertNotIn("stage_f", record)


class TransportDiagnosticsTests(unittest.TestCase):
    """Work order 225: the transport tags each request failure with a fixed phase and the wrapped class name."""

    def request(self, connection_class, clock=lambda: 0.0, deadline=60.0):
        transport = tr.HttpsTransport(clock=clock, connection_class=connection_class)
        return transport.request("GET", cap.single_url(POLICY, "W9000000001"), dict(cap.HEADERS), 15.0, 30.0, deadline)

    def test_phases_before_the_first_send(self):
        class TcpSocket:  # in memory: no socket is opened
            def close(self):
                pass

        class TcpThenTimeout(tr.http.client.HTTPSConnection):  # a TCP socket exists, then the TLS handshake times out
            def connect(self):
                self.sock = TcpSocket()
                raise TimeoutError("handshake")

        for name, connection_class, klass, phase in (
            ("connect refused", fake_https_connection([], connect_error=ConnectionRefusedError(111, "x")), ConnectionRefusedError, "connect"),
            ("certificate", fake_https_connection([], connect_error=tr.ssl.SSLCertVerificationError("x")), tr.ssl.SSLCertVerificationError, "tls"),
            ("handshake timeout", TcpThenTimeout, TimeoutError, "tls"),
        ):
            with self.subTest(name=name):
                with self.assertRaises(klass) as raised:
                    self.request(connection_class)
                self.assertEqual(phase, raised.exception.failure_phase)
                self.assertNotIsInstance(raised.exception, tr.TransportFailure)

    def test_wrappers_carry_the_original_class_and_phase(self):
        for errors, klass, phase in (({"send_error": BrokenPipeError(32, "x")}, "BrokenPipeError", "send"),
                                     ({"recv_error": ConnectionResetError(104, "x")}, "ConnectionResetError", "headers"),
                                     ({}, "RemoteDisconnected", "headers")):
            with self.subTest(klass=klass):
                with self.assertRaises(tr.TransportFailure) as raised:
                    self.request(fake_https_connection([], **errors))
                self.assertEqual((klass, phase, klass), (raised.exception.original_class, raised.exception.failure_phase, str(raised.exception)))

    def test_the_deadline_is_its_own_timeout_class(self):
        deadline = TransportDeadlineTests()
        clock, log = deadline.Clock(), []
        with self.assertRaises(tr.RequestDeadline) as raised:
            self.request(deadline.connection_class(clock, 61.0, 0.0, log), clock=clock)
        self.assertEqual("connect", raised.exception.failure_phase)
        clock, log = deadline.Clock(), []
        with self.assertRaises(tr.RequestDeadline) as raised:
            self.request(deadline.connection_class(clock, 0.0, 25.0, log), clock=clock)
        self.assertEqual("headers", raised.exception.failure_phase)
        self.assertTrue(issubclass(tr.RequestDeadline, TimeoutError))

    def test_a_content_length_body_that_ends_early_is_incomplete(self):
        """http.client returns b"" when a Content-Length stream ends early; the transport raises IncompleteBody instead."""
        answer = b"HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 10\r\n\r\n{\"a\""
        response = self.request(fake_https_connection([], answer=answer))
        self.assertEqual(b'{"a"', response.read(100))
        with self.assertRaises(tr.IncompleteBody) as raised:
            response.read(100)
        self.assertIsNone(raised.exception.original_class)
        chunked = b"HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nTransfer-Encoding: chunked\r\n\r\n"
        response = self.request(fake_https_connection([], answer=chunked))
        with self.assertRaises(tr.IncompleteBody) as raised:
            response.read(100)
        self.assertEqual("IncompleteRead", raised.exception.original_class)
        complete = b"HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 2\r\n\r\n{}"
        response = self.request(fake_https_connection([], answer=complete))
        self.assertEqual((b"{}", b""), (response.read(100), response.read(100)))
        unframed = b"HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n\r\n{}"  # read to the end of the stream
        response = self.request(fake_https_connection([], answer=unframed))
        self.assertEqual((b"{}", b""), (response.read(100), response.read(100)))


# ----------------------------------------------------------------------------------------------------------------------
# Work order 5A-DSE-A2-R1 (human order 276 section 2): record 242's raw credit headers, record 241 finding 4's whole-value
# shapes, and per-batch configuration with b1 and a synthetic b2 kept independent.
# ----------------------------------------------------------------------------------------------------------------------


class CreditHeaderLoggingTests(CaptureTestCase):
    """Record 242: credits_used_header and remaining_header are shape-checked before logging; the stops are unchanged."""

    def run_r(self, responses):
        policy = small_policy()
        return cap.run_stage_r(policy, self.capture(policy, "R", responses))

    def test_conforming_values_are_copied(self):
        report = self.run_r(StageRTests.responses(self))
        self.assertIsNone(report["stopped_by"])
        self.assertEqual([("10", "1000"), ("10", "1000"), ("1", "1000"), ("1", "1000")],
                         [(e["credits_used_header"], e["remaining_header"]) for e in self.log("R")])

    def test_other_values_are_not_copied_and_the_stops_do_not_change(self):
        for name, response, logged, outcome in (
            ("credits too long", FakeResponse(body=sources_page(), credits="1" * 33), ("unrecognized", "1000"), "CREDIT_HEADER_UNPARSABLE"),
            ("credits with a header injection", FakeResponse(body=sources_page(), credits="10\r\nSet-Cookie: secret-text-3"),
             ("unrecognized", "1000"), "CREDIT_HEADER_UNPARSABLE"),
            ("remaining with markup", FakeResponse(body=sources_page(), headers={"X-RateLimit-Remaining": "<b>secret-text-3</b>"}),
             ("10", "unrecognized"), "CREDIT_HEADER_UNPARSABLE"),
            # A value that parses after strip() but is not whole-value conforming: logged as unrecognized, accepted as before.
            ("remaining with a trailing line break", FakeResponse(body=sources_page(), headers={"X-RateLimit-Remaining": "990\n"}),
             ("10", "unrecognized"), "HTTP_200"),
            ("credits missing", FakeResponse(body=sources_page(), credits=None), (None, "1000"), "CREDIT_HEADER_MISSING"),
        ):
            with self.subTest(name=name):
                self.fresh()
                self.run_r([response] + StageRTests.responses(self)[1:])
                entry = self.log("R")[0]
                self.assertEqual(logged + (outcome,), (entry["credits_used_header"], entry["remaining_header"], entry["outcome"]))
                text = (self.dir / "stage-r" / cap.REQUESTS).read_text() + (self.dir / "stage-r" / cap.STAGE_R_REPORT).read_text()
                self.assertNotIn("secret-text-3", text)
                self.assertNotIn("Set-Cookie", text)

    def test_the_logged_shape(self):
        for value, logged in ((None, None), ("10", "10"), (" 10 ", " 10 "), ("0.0950", "0.0950"), ("-1", "-1"), ("10, 10", "10, 10"),
                              ("1" * 32, "1" * 32), ("1" * 33, "unrecognized"), ("10\n", "unrecognized"), ("é", "unrecognized"),
                              ("10;x=1", "unrecognized")):
            with self.subTest(value=value):
                headers = {} if value is None else {cap.CREDIT_HEADER: value}
                self.assertEqual(logged, cap.logged_credit_header(headers, cap.CREDIT_HEADER))

    def test_shapes_match_the_whole_value(self):
        """Record 241 finding 4: a trailing line break no longer passes a class-name or framing-value shape."""
        self.assertEqual({"transfer-encoding": "unrecognized"}, cap.framing_headers({"transfer-encoding": "chunked\n"}))
        self.assertEqual({"transfer-encoding": "chunked"}, cap.framing_headers({"transfer-encoding": "chunked"}))
        self.assertEqual("unrecognized", cap.failure_class(tr.TransportFailure("x", original_class="IncompleteRead\n")))
        self.assertEqual("IncompleteRead", cap.failure_class(tr.TransportFailure("x", original_class="IncompleteRead")))


def b2_copy() -> tuple[dict, dict[str, bytes]]:
    """The synthetic b2 configuration: the tracked manifest plus a b2 entry, and the files overlay() must serve (b2's order and
    the test-only stand-in issuance record). The b2 order is the reviewed ISSUED order's YAML with its comments dropped and
    b2's order id, batch id and destination; the entry is the ISSUED entry with b2's ids, order pin and directory. It is a
    test fixture only: not an issued order, never written to the repository, and with no tracked manifest entry."""
    issued_order, issued_manifest, _files = states.issued_files()
    text = "".join(line for line in issued_order.decode("utf-8").splitlines(keepends=True) if not line.startswith("#"))
    for old, new in ((f"order_id: {states.B1_ORDER_ID}\n", f"order_id: {B2_ORDER_ID}\n"),
                     (f"batch_id: {states.B1_BATCH_ID}\n", f"batch_id: {B2_BATCH_ID}\n"),
                     (f"destination: {states.B1_CACHE_DIR}\n", f"destination: {cap.cache_dir_for(B2_BATCH_ID)}\n")):
        assert text.count(old) == 1, old
        text = text.replace(old, new)
    order = text.encode("utf-8")
    b2 = copy.deepcopy(entry(vm.load_yaml_strict(issued_manifest)))
    b2.update(id=B2_BATCH_ID, order_id=B2_ORDER_ID, cache_dir=cap.cache_dir_for(B2_BATCH_ID),
              order={"path": cap.order_path_for(B2_ORDER_ID), "sha256": states.sha(order)})
    doc = support.real_manifest()
    doc["api_capture_batches"].append(b2)
    return doc, {cap.order_path_for(B2_ORDER_ID): order, states.STAND_IN_RECORD_PATH: states.STAND_IN_RECORD}


def b2_entry(doc: dict) -> dict:
    return next(b for b in doc["api_capture_batches"] if b.get("id") == B2_BATCH_ID)


class BatchIndependenceTests(unittest.TestCase):
    """b1 and a synthetic b2 have independent state: order, manifest entry, cache directory and attempt markers. b1's files
    still refuse a second b1 execution. No b1 value is coded in the batch-binding code paths."""

    REMOVED_NAMES = {cap: ("BATCH_ID", "ORDER_ID", "ORDER_PATH", "CACHE_DIR"),
                     vm: ("OVY_BATCH_ID", "OVY_ORDER_ID", "OVY_ORDER_PATH", "OVY_CACHE_DIR")}
    B1_VALUE_RE = re.compile(r"[0-9]{4}-[0-9]{2}-[0-9]{2}|-b1(?![0-9])")

    @classmethod
    def binding_nodes(cls, source: str, validator: bool) -> list:
        """The batch-binding code: the whole capture or finalizer module; in the validator, the OVY_* assignments and the
        venue-year functions (check_venue_year_*, compute_venue_year_readiness, ovy_order_path, ovy_cache_dir)."""
        tree = ast.parse(source)
        if not validator:
            return [tree]
        nodes = []
        for node in ast.walk(tree):
            if isinstance(node, ast.Assign) and any(isinstance(t, ast.Name) and t.id.startswith("OVY_") for t in node.targets):
                nodes.append(node)
            elif isinstance(node, ast.FunctionDef) and (node.name.startswith(("check_venue_year", "ovy_"))
                                                        or node.name == "compute_venue_year_readiness"):
                nodes.append(node)
        return nodes

    @classmethod
    def b1_values(cls, source: str, validator: bool = False) -> list:
        found = []
        for root in cls.binding_nodes(source, validator):
            for node in ast.walk(root):
                if isinstance(node, ast.Constant) and isinstance(node.value, str) and cls.B1_VALUE_RE.search(node.value):
                    found.append(node.value)
                elif isinstance(node, ast.Name) and node.id in cls.REMOVED_NAMES[cap] + cls.REMOVED_NAMES[vm]:
                    found.append(node.id)
                elif isinstance(node, ast.Attribute) and node.attr in cls.REMOVED_NAMES[cap] + cls.REMOVED_NAMES[vm]:
                    found.append(node.attr)
        return found

    def test_no_b1_value_is_coded_in_the_batch_binding_code(self):
        sources = {name: (support.SCRIPTS_DIR / name).read_text(encoding="utf-8")
                   for name in ("capture_openalex_venue_year.py", "finalize_openalex_venue_year.py", "validate_manifest.py")}
        for name, source in sources.items():
            with self.subTest(script=name):
                self.assertEqual([], self.b1_values(source, validator=name == "validate_manifest.py"))
        for module, names in self.REMOVED_NAMES.items():
            for name in names:
                with self.subTest(removed=name):
                    self.assertFalse(hasattr(module, name))
        # The check bites: a b1 id, date, order path or a reference to a removed constant is found.
        capture_source = sources["capture_openalex_venue_year.py"]
        for injected in (f'BATCH_ID = "{states.B1_BATCH_ID}"\n', f'X = "{states.ORDER_PATH}"\n', "X = CACHE_DIR\n", "X = capture.BATCH_ID\n"):
            with self.subTest(injected=injected):
                self.assertTrue(self.b1_values(capture_source + injected))
        validator_source = sources["validate_manifest.py"]
        self.assertTrue(self.b1_values(validator_source + f'OVY_BATCH_ID = "{states.B1_BATCH_ID}"\n', validator=True))
        self.assertTrue(self.b1_values(validator_source.replace("def ovy_cache_dir(batch_id: str) -> str:\n",
                                                                "def ovy_cache_dir(batch_id: str) -> str:\n    batch_id = \"x-b1\"\n"), validator=True))

    def test_b1_and_b2_validate_side_by_side_with_distinct_state(self):
        doc, files = b2_copy()
        result = states.validate_copy(doc, files)
        self.assertEqual([], [str(i) for i in result.issues])
        records = {r.batch_id: r for r in result.venue_year_readiness}
        # Work order 5A-DSE-A2-B2P: the tracked b2 entry (proposed date) sits beside them, in its own state.
        self.assertEqual({states.B1_BATCH_ID, states.b2_tracked().batch_id, B2_BATCH_ID}, set(records))
        self.assertEqual(("ISSUED", "NO_VALIDATOR_BLOCKER", ["PIN_NOT_CONFIRMED"]),
                         (records[B2_BATCH_ID].batch_state, records[B2_BATCH_ID].stage_r, [b.kind for b in records[B2_BATCH_ID].blockers]))
        b1, b2 = entry(doc), b2_entry(doc)
        self.assertEqual(states.B1_BATCH_ID, b1["id"])
        bound = {batch["id"]: (batch["order_id"], batch["order"]["path"], batch["cache_dir"], batch["cache_dir"] + "stage-r/" + cap.MARKER,
                               batch["cache_dir"] + "stage-f/" + cap.MARKER) for batch in (b1, b2)}
        self.assertEqual((states.B1_ORDER_ID, states.ORDER_PATH, states.B1_CACHE_DIR), bound[states.B1_BATCH_ID][:3])
        self.assertEqual((B2_ORDER_ID, cap.order_path_for(B2_ORDER_ID), cap.cache_dir_for(B2_BATCH_ID)), bound[B2_BATCH_ID][:3])
        for b1_value, b2_value in zip(bound[states.B1_BATCH_ID], bound[B2_BATCH_ID]):
            self.assertNotEqual(b1_value, b2_value)
            self.assertNotIn(states.B1_ORDER_ID, b2_value)
        order = vm.load_yaml_strict(files[cap.order_path_for(B2_ORDER_ID)].decode("utf-8"))
        self.assertNotIn("2026-11-08", json.dumps(order))  # no b1 value leaks into the b2 order
        self.assertNotIn("2026-11-08", json.dumps(b2))

    def test_a_b2_entry_cannot_reuse_b1_state(self):
        b2_order_path = cap.order_path_for(B2_ORDER_ID)

        def rejected(mutate, *codes, order_text=None):
            doc, files = b2_copy()
            if order_text is not None:
                files[b2_order_path] = order_text(files[b2_order_path].decode("utf-8")).encode("utf-8")
                b2_entry(doc)["order"]["sha256"] = states.sha(files[b2_order_path])
            mutate(b2_entry(doc))
            result = states.validate_copy(doc, files)
            self.assertFalse(result.structural_pass)
            self.assertNotIn("INTERNAL_VALIDATION_ERROR", result.codes)
            for code in codes:
                self.assertIn(code, result.codes, [str(i) for i in result.issues])
            # The capture's gate refuses every batch while the manifest fails structural validation; here b2's record is blocked.
            self.assertTrue(any(b.kind == "STRUCTURAL" for r in result.venue_year_readiness for b in r.blockers))

        rejected(lambda b: b.__setitem__("id", states.B1_BATCH_ID), "API_BATCH_DUPLICATE_ID", "OPENALEX_VENUE_YEAR_ID_MISMATCH")
        rejected(lambda b: b.update(id=f"{states.B1_ORDER_ID}-b2", order_id=states.B1_ORDER_ID,
                                    order={"path": states.ORDER_PATH, "sha256": states.sha((REPO_ROOT / states.ORDER_PATH).read_bytes())},
                                    cache_dir=cap.cache_dir_for(f"{states.B1_ORDER_ID}-b2")),
                 "OPENALEX_VENUE_YEAR_DUPLICATE_ORDER", "OPENALEX_VENUE_YEAR_BINDING")
        rejected(lambda b: b.__setitem__("order_id", states.B1_ORDER_ID), "OPENALEX_VENUE_YEAR_ID_MISMATCH")
        rejected(lambda b: b.__setitem__("cache_dir", states.B1_CACHE_DIR), "BAD_PATH")
        rejected(lambda b: b.__setitem__("order", {"path": states.ORDER_PATH, "sha256": states.sha((REPO_ROOT / states.ORDER_PATH).read_bytes())}),
                 "OPENALEX_VENUE_YEAR_BINDING")
        rejected(lambda b: b.__setitem__("id", B2_BATCH_ID + "\n"), "API_BATCH_BAD_ID")
        rejected(lambda b: None, "OPENALEX_VENUE_YEAR_BINDING",
                 order_text=lambda t: t.replace(f"batch_id: {B2_BATCH_ID}\n", f"batch_id: {states.B1_BATCH_ID}\n"))
        rejected(lambda b: None, "OPENALEX_VENUE_YEAR_BINDING",
                 order_text=lambda t: t.replace(f"destination: {cap.cache_dir_for(B2_BATCH_ID)}\n", f"destination: {states.B1_CACHE_DIR}\n"))
        rejected(lambda b: None, "OPENALEX_VENUE_YEAR_BINDING",
                 order_text=lambda t: t.replace(f"order_id: {B2_ORDER_ID}\n", f"order_id: {states.B1_ORDER_ID}\n"))

    def gate_root(self, tmp):
        """A temporary root for the real gate: the b1+b2 manifest copy, the policy, b1's tracked order, b2's order and the
        stand-in record, and a non-matching stand-in for the private export (tests never read the ignored cache)."""
        doc, files = b2_copy()
        disk = dict(files, **{states.ORDER_PATH: (REPO_ROOT / states.ORDER_PATH).read_bytes()})
        root = GateTests.copy_root(self, tmp, json.dumps(doc), export=b"<dblp></dblp>", files=disk)
        return root, files

    def test_the_synthetic_b2_passes_every_gate_up_to_the_private_export(self):
        """With the real gate: b2 passes the validator, the state, the pin and its own order and directory binding, and is
        refused only at the private export, before any transport is built; b1 in the same manifest is gated as b1."""
        gate = GateTests()
        with tempfile.TemporaryDirectory() as tmp:
            root, files = self.gate_root(tmp)
            # Work order 5A-DSE-A2-R5 (BD-4): b1 is refused on its EXECUTED state, before its order or the export is read.
            b1_state = states.tracked().state
            for batch_id in (B2_BATCH_ID, states.B1_BATCH_ID):
                with self.subTest(batch_id=batch_id):
                    consumed = batch_id == states.B1_BATCH_ID and b1_state == "EXECUTED"
                    code, err, calls = gate.run_main(["--stage-r", "--execute", "--batch-id", batch_id], root, files)
                    self.assertEqual((cap.EXIT_REFUSED, 0), (code, calls))
                    self.assertIn("batch_state is EXECUTED" if consumed else "the private DBLP export does not match its pinned sha256", err)
                    code, err, calls = gate.run_main(["--stage-f", "--execute", "--batch-id", batch_id, "--confirmation", "x.json"], root, files)
                    self.assertEqual((cap.EXIT_REFUSED, 0), (code, calls))
                    self.assertIn("batch_state is EXECUTED" if consumed else "validator executability blockers for stage F: ['PIN_NOT_CONFIRMED']", err)
            self.assertFalse((root / "datasets" / "cache" / "openalex").exists())
            # The gate binds the order bytes on disk, not only the validator's view: another b2 order on disk is refused.
            (root / cap.order_path_for(B2_ORDER_ID)).write_bytes(files[cap.order_path_for(B2_ORDER_ID)] + b"# changed\n")
            code, err, calls = gate.run_main(["--stage-r", "--execute", "--batch-id", B2_BATCH_ID], root, files)
            self.assertEqual((cap.EXIT_REFUSED, 0), (code, calls))
            self.assertIn("differs from the sha256 the manifest entry pins", err)
            code, err, calls = gate.run_main(["--stage-r", "--execute", "--batch-id", "openalex-venue-year-2099-01-03-b3"], root, files)
            self.assertEqual((cap.EXIT_REFUSED, 0), (code, calls))
            self.assertIn("no single openalex-venue-year entry openalex-venue-year-2099-01-03-b3", err)

    def run_main(self, root, argv, responses):
        """cap.main with every gate passed (cap.gate returns a small policy with no spacing) and a fake transport, so only the
        batch directory's own files decide. Returns (exit, stderr, transports built)."""
        built = []

        def gate(repo_root, stage, batch_id, confirmation):
            return small_policy(min_seconds_between_request_starts=0.0), {"id": batch_id}, None, 0

        def builder():
            built.append(FakeTransport(responses))
            return built[-1]

        out, err = io.StringIO(), io.StringIO()
        with mock.patch.object(cap, "gate", gate), mock.patch.object(cap, "build_real_transport", builder):
            code = cap.main(argv, repo_root=root, out=out, err=err)
        return code, err.getvalue(), built

    @staticmethod
    def b1_replica(root: Path, names=(cap.MARKER, cap.REQUESTS, cap.STAGE_R_REPORT)) -> Path:
        """Synthetic stand-ins, by name, for the files b1's consumed Stage R left (the ignored cache itself is never read)."""
        stage_dir = root / states.B1_CACHE_DIR / "stage-r"
        stage_dir.mkdir(parents=True, exist_ok=True)
        content = {cap.MARKER: {"batch_id": states.B1_BATCH_ID, "stage": "R"},
                   cap.REQUESTS: {"seq": 1, "stage": "R", "outcome": "PROTOCOL_ERROR", "body_file": None},
                   cap.STAGE_R_REPORT: {"batch_id": states.B1_BATCH_ID, "stage": "R", "stopped_by": {"outcome": "PROTOCOL_ERROR", "seq": 1}}}
        for name in names:
            (stage_dir / name).write_bytes(cap.canonical(content[name]))
        return stage_dir.parent

    @staticmethod
    def snapshot(directory: Path) -> dict:
        return {str(p.relative_to(directory)): p.read_bytes() for p in sorted(directory.rglob("*")) if p.is_file()}

    def test_b2_runs_beside_b1s_files_and_b1_stays_consumed(self):
        R1_TO_R4 = StageRTests.responses(self)
        B1, B2 = states.B1_BATCH_ID, B2_BATCH_ID
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / cap.POLICY_PATH).parent.mkdir(parents=True)
            for rel, data in policy_copies():
                if data is not None:
                    (root / rel).write_bytes(data)
            b1_dir = self.b1_replica(root)
            before = self.snapshot(b1_dir)
            # b1, with every gate passed: its own files refuse it before any request.
            code, err, built = self.run_main(root, ["--stage-r", "--execute", "--batch-id", B1], StageRTests.responses(self))
            self.assertEqual(cap.EXIT_REFUSED, code)
            self.assertIn("stage R already ran", err)
            self.assertEqual([[]], [t.urls for t in built])
            # b2 runs in its own directory with its own marker.
            code, err, built = self.run_main(root, ["--stage-r", "--execute", "--batch-id", B2], R1_TO_R4)
            self.assertEqual((cap.EXIT_OK, ""), (code, err))
            self.assertEqual(4, len(built[0].urls))
            b2_dir = root / cap.cache_dir_for(B2)
            self.assertEqual({"batch_id": B2, "stage": "R"}, {k: v for k, v in json.loads((b2_dir / "stage-r" / cap.MARKER).read_bytes()).items()
                                                               if k in ("batch_id", "stage")})
            self.assertEqual(B2, json.loads((b2_dir / "stage-r" / cap.STAGE_R_REPORT).read_bytes())["batch_id"])
            for name, data in self.snapshot(b2_dir).items():
                with self.subTest(b2_file=name):
                    self.assertNotIn(b"2026-11-08", data)
            self.assertEqual(before, self.snapshot(b1_dir))
            # b2 is now consumed by its own files; b1 stays consumed and untouched.
            for batch_id in (B2, B1):
                with self.subTest(again=batch_id):
                    code, err, built = self.run_main(root, ["--stage-r", "--execute", "--batch-id", batch_id], StageRTests.responses(self))
                    self.assertEqual(cap.EXIT_REFUSED, code)
                    self.assertEqual([[]], [t.urls for t in built])
            self.assertEqual(before, self.snapshot(b1_dir))
            # A batch's capture never writes into another batch's directory.
            with self.assertRaisesRegex(cap.Refusal, "not the directory of this batch id"):
                cap.Capture(small_policy(), b1_dir, "R", FakeTransport([]), batch_id=B2)
            # The finalizer: b2 under its own id; b2's directory under b1's id, or b1's directory under b2's id, is refused and
            # writes nothing.
            out, err = io.StringIO(), io.StringIO()
            self.assertEqual(fin.EXIT_OK, fin.main(["--finalize", "--batch-id", B2], repo_root=root, out=out, err=err), err.getvalue())
            record = json.loads((b2_dir / "batch-record.json").read_bytes())
            self.assertEqual(B2, record["batch_id"])
            b2_after = self.snapshot(b2_dir)
            for batch_id, directory in ((B1, b2_dir), (B2, b1_dir)):
                with self.subTest(finalize=batch_id):
                    self.assertEqual(fin.EXIT_FAILED, fin.main(["--finalize", "--batch-id", batch_id, "--batch-dir", str(directory)],
                                                               repo_root=root, out=out, err=err))
                    self.assertIn("attempt marker records another batch", err.getvalue())
            self.assertEqual((before, b2_after), (self.snapshot(b1_dir), self.snapshot(b2_dir)))

    def test_any_one_of_b1s_files_alone_still_refuses_b1(self):
        """No resume or reset: each of the files b1's Stage R left refuses b1 on its own (the order forbids deleting them)."""
        for name in (cap.MARKER, cap.REQUESTS, cap.STAGE_R_REPORT):
            with self.subTest(left=name), tempfile.TemporaryDirectory() as tmp:
                b1_dir = self.b1_replica(Path(tmp), names=(name,))
                before = self.snapshot(b1_dir)
                code, err, built = self.run_main(Path(tmp), ["--stage-r", "--execute", "--batch-id", states.B1_BATCH_ID],
                                                 StageRTests.responses(self))
                self.assertEqual(cap.EXIT_REFUSED, code)
                self.assertIn(name, err)
                self.assertEqual([[]], [t.urls for t in built])
                self.assertEqual(before, self.snapshot(b1_dir))



# ----------------------------------------------------------------------------------------------------------------------
# Work order 5A-DSE-A2-R5 (human order record 358): D12 BD-4 and BD-2 (the EXECUTED record), D12 BD-1 (each batch's own
# issuance authority), D13 (real dates and canonical batch numbers) and D12 BD-3 (the identity of a new batch).
# ----------------------------------------------------------------------------------------------------------------------


def executed_rejected(test, mutate, *codes, order_text=None):
    """Mutate the EXECUTED copy (and optionally its order text, re-pinned) and require a structural failure with codes."""
    doc, files = states.executed_copy()
    if order_text is not None:
        files[states.ORDER_PATH] = order_text(files[states.ORDER_PATH].decode("utf-8")).encode("utf-8")
        entry(doc)["order"]["sha256"] = states.sha(files[states.ORDER_PATH])
    mutate(entry(doc))
    result = states.validate_copy(doc, files)
    test.assertFalse(result.structural_pass)
    test.assertNotIn("INTERNAL_VALIDATION_ERROR", result.codes)
    for code in codes:
        test.assertIn(code, result.codes, [str(i) for i in result.issues])
    test.assertTrue(any(b.kind == "STRUCTURAL" for r in result.venue_year_readiness for b in r.blockers))
    return result


class ExecutedRecordTests(unittest.TestCase):
    """D12 BD-4: the reviewed EXECUTED change records b1's consumed state; the order stays ISSUED; both stages are
    NOT_EXECUTABLE. D12 BD-2: the credits are recorded per UTC date of the requests, accounted and header-stated apart."""

    def test_the_executed_change_is_the_reviewed_one(self):
        self.assertEqual(states.EXECUTED_CHANGE_SHA256, states.executed_change_sha256())
        doc, _files = states.executed_copy()
        execution = entry(doc)["execution"]
        # b1's one request: billed 10 credits by its header on 2026-11-09 UTC, accounted 0 by the capture (no body read).
        self.assertEqual([{"utc_date": "2026-11-09", "accounted": 0, "header_stated": 10}], execution["stage_r"]["credits"])
        self.assertEqual(("STOPPED", "PROTOCOL_ERROR", 1, "NOT_RUN"),
                         (execution["stage_r"]["run_state"], execution["stage_r"]["ended_by"], execution["stage_r"]["get_attempts"],
                          execution["stage_f"]))
        self.assertEqual(states.B1_CACHE_DIR + "stage-r/stage-r-report.json", execution["stage_r"]["report"]["path"])
        # The executed change undone is the reviewed issuance change: the ISSUED copy.
        order, manifest, files = states.executed_files()
        classified = states.classify(order, manifest, lambda path: states.sha(files[path]) if path in files else None)
        self.assertEqual("EXECUTED", classified.state)
        self.assertEqual(states.draft_files(), (classified.draft_order, classified.draft_manifest))

    def test_executed_classification_refuses_anything_else(self):
        order, manifest, files = states.executed_files()
        draft_order, _draft_manifest = states.draft_files()
        reader = lambda path: states.sha(files[path]) if path in files else None  # noqa: E731
        cases = {
            "another credit figure": (order, manifest.replace("accounted: 0, header_stated: 10", "accounted: 10, header_stated: 10")),
            "another run state": (order, manifest.replace("run_state: STOPPED", "run_state: COMPLETE")),
            "the ISSUED note kept": (order, manifest.replace(vm.OVY_NOTES["EXECUTED"], vm.OVY_NOTES["ISSUED"])),
            "the DRAFT order": (draft_order, manifest),
        }
        for name, (case_order, case_manifest) in cases.items():
            with self.subTest(case=name):
                self.assertNotEqual(manifest if name != "the DRAFT order" else order, case_manifest if name != "the DRAFT order" else case_order)
                with self.assertRaises(states.StateError):
                    states.classify(case_order, case_manifest, reader)

    def test_the_executed_entry_is_consumed_for_both_stages(self):
        doc = support.real_manifest()
        executed, _files = states.executed_copy()
        doc["api_capture_batches"][entry_index(doc)] = entry(executed)
        record = vm.compute_venue_year_readiness(doc, [])[0]
        self.assertEqual((["CONSUMED", "PIN_NOT_CONFIRMED"], "NOT_EXECUTABLE", "NOT_EXECUTABLE"),
                         ([b.kind for b in record.blockers], record.stage_r, record.stage_f))
        entry(doc)["source_pin"]["state"] = "CONFIRMED"
        record = vm.compute_venue_year_readiness(doc, [])[0]
        self.assertEqual((["CONSUMED"], "NOT_EXECUTABLE", "NOT_EXECUTABLE"), ([b.kind for b in record.blockers], record.stage_r, record.stage_f))

    def test_main_refuses_the_executed_copy_before_building_a_transport(self):
        _order, manifest, files = states.executed_files()
        gate = GateTests()
        with tempfile.TemporaryDirectory() as tmp:
            root = gate.copy_root(tmp, manifest, export=b"<dblp></dblp>", files=files)
            for argv in (gate.STAGE_R, gate.STAGE_F):
                with self.subTest(argv=argv):
                    code, err, calls = gate.run_main(argv, root, files)
                    self.assertEqual((cap.EXIT_REFUSED, 0), (code, calls))
                    self.assertIn("batch_state is EXECUTED", err)
            self.assertFalse((root / states.B1_CACHE_DIR).exists())

    def test_execution_record_rules(self):
        def stage_r(batch):
            return batch["execution"]["stage_r"]

        def credits(*items):
            return lambda b: stage_r(b).__setitem__("credits", list(items))

        day = {"utc_date": "2026-11-09", "accounted": 0, "header_stated": 10}
        cases = [
            (lambda b: b.pop("execution"), "API_BATCH_EXECUTION_MISSING"),
            (lambda b: b["execution"].__setitem__("consumed_state", "OPEN"), "API_BATCH_BAD_STATE"),
            (lambda b: b["execution"].__setitem__("stage_f", "RAN"), "OPENALEX_VENUE_YEAR_BAD_EXECUTION"),
            (lambda b: b["execution"].__setitem__("extra", 1), "OPENALEX_VENUE_YEAR_UNKNOWN_KEY"),
            (lambda b: b["execution"].pop("run_report"), "MISSING_FIELD"),
            (lambda b: b["execution"]["run_report"].__setitem__("sha256", "0" * 64), "API_BATCH_HASH_MISMATCH"),
            (lambda b: b["execution"]["run_report"].__setitem__("path", "datasets/README.md"), "BAD_PATH"),
            (lambda b: stage_r(b).__setitem__("run_state", "COMPLETE"), "OPENALEX_VENUE_YEAR_BAD_EXECUTION"),
            (lambda b: stage_r(b).__setitem__("ended_by", "FORBIDDEN_FIELD"), "OPENALEX_VENUE_YEAR_BAD_EXECUTION"),
            (lambda b: stage_r(b).__setitem__("ended_by", "NONE"), "OPENALEX_VENUE_YEAR_BAD_EXECUTION"),
            (lambda b: stage_r(b).__setitem__("get_attempts", 7), "OPENALEX_VENUE_YEAR_BAD_EXECUTION"),
            (lambda b: stage_r(b).__setitem__("get_attempts", 0), "OPENALEX_VENUE_YEAR_BAD_EXECUTION"),
            (lambda b: stage_r(b).__setitem__("get_attempts", True), "OPENALEX_VENUE_YEAR_BAD_EXECUTION"),
            (lambda b: stage_r(b).pop("credits"), "MISSING_FIELD"),
            (lambda b: stage_r(b).__setitem__("extra", 1), "OPENALEX_VENUE_YEAR_UNKNOWN_KEY"),
            (credits(), "OPENALEX_VENUE_YEAR_BAD_EXECUTION"),
            (credits(dict(day, utc_date="2026-02-30")), "OPENALEX_VENUE_YEAR_BAD_EXECUTION"),
            (credits(dict(day, utc_date="2026-11-09T06:38:57Z")), "OPENALEX_VENUE_YEAR_BAD_EXECUTION"),
            (credits(day, day), "OPENALEX_VENUE_YEAR_BAD_EXECUTION"),
            (credits(dict(day, utc_date="2026-11-10"), day), "OPENALEX_VENUE_YEAR_BAD_EXECUTION"),
            (credits(dict(day, accounted=-1)), "OPENALEX_VENUE_YEAR_BAD_EXECUTION"),
            (credits(dict(day, header_stated=10.0)), "OPENALEX_VENUE_YEAR_BAD_EXECUTION"),
            (credits({"utc_date": "2026-11-09", "accounted": 0}), "OPENALEX_VENUE_YEAR_BAD_EXECUTION"),
            (credits(dict(day, accounted=113)), "OPENALEX_VENUE_YEAR_BAD_EXECUTION"),
            (lambda b: stage_r(b)["report"].__setitem__("path", cap.cache_dir_for(B2_BATCH_ID) + "stage-r/stage-r-report.json"), "BAD_PATH"),
            (lambda b: stage_r(b)["report"].__setitem__("sha256", "X"), "MALFORMED_INTEGRITY"),
            (lambda b: b.__setitem__("note", vm.OVY_NOTES["ISSUED"]), "OPENALEX_VENUE_YEAR_BAD_PROSE"),
            (lambda b: b.pop("issuance"), "OPENALEX_VENUE_YEAR_ISSUANCE_MISSING"),
            (lambda b: stage_r(b).__setitem__("display_name", "x"), "OPENALEX_VENUE_YEAR_NAME_FIELD"),
        ]
        for index, (mutate, code) in enumerate(cases):
            with self.subTest(case=index, code=code):
                executed_rejected(self, mutate, code)
        # The order of an EXECUTED batch stays ISSUED: an order saying EXECUTED fails its binding.
        executed_rejected(self, lambda b: None, "OPENALEX_VENUE_YEAR_BINDING",
                          order_text=lambda t: t.replace("order_status: ISSUED\n", "order_status: EXECUTED\n"))
        # Only an EXECUTED batch has an execution record, and an EXECUTED batch needs one (on the ISSUED copy).
        doc, files = states.issued_copy()
        entry(doc)["execution"] = copy.deepcopy(entry(states.executed_copy()[0])["execution"])
        self.assertIn("API_BATCH_BAD_STATE", states.validate_copy(doc, files).codes)
        doc, files = states.issued_copy()
        entry(doc).update(batch_state="EXECUTED", note=vm.OVY_NOTES["EXECUTED"])
        self.assertIn("API_BATCH_EXECUTION_MISSING", states.validate_copy(doc, files).codes)

    def test_other_well_formed_records_are_accepted(self):
        """A Stage R whose requests spanned two UTC days, and one stopped by another Stage R stop, are well-formed records."""
        for name, values in (("two UTC days", {"get_attempts": 2, "credits": [{"utc_date": "2026-11-09", "accounted": 0, "header_stated": 10},
                                                                             {"utc_date": "2026-11-10", "accounted": 10, "header_stated": 10}]}),
                             ("another stop", {"get_attempts": 3, "ended_by": "INVALID_ENVELOPE"})):
            with self.subTest(case=name):
                doc, files = states.executed_copy()
                entry(doc)["execution"]["stage_r"].update(values)
                self.assertEqual([], [str(i) for i in states.validate_copy(doc, files).issues])


class IssuanceAuthorityTests(unittest.TestCase):
    """D12 BD-1: each batch cites its own issuance authority. A b2 entry or order citing b1's issuance record (record 206) as
    its issuance, as its documentation ruling, or under another path with the same sha256, is rejected, and the capture's
    gate refuses while the manifest fails."""

    @staticmethod
    def b1_record() -> dict:
        return dict(entry(support.real_manifest())["issuance"]["human_order"])

    def stand_in(self) -> str:
        return f"{{path: {states.STAND_IN_RECORD_PATH}, sha256: {states.sha(states.STAND_IN_RECORD)}}}"

    def rejected(self, mutate, order_text=None, extra=None):
        doc, files = b2_copy()
        files.update(extra or {})
        path = cap.order_path_for(B2_ORDER_ID)
        if order_text is not None:
            files[path] = order_text(files[path].decode("utf-8")).encode("utf-8")
            b2_entry(doc)["order"]["sha256"] = states.sha(files[path])
        mutate(b2_entry(doc))
        result = states.validate_copy(doc, files)
        self.assertFalse(result.structural_pass)
        self.assertNotIn("INTERNAL_VALIDATION_ERROR", result.codes)
        self.assertIn("OPENALEX_VENUE_YEAR_AUTHORITY_REUSE", result.codes, [str(i) for i in result.issues])
        self.assertTrue(all(any(b.kind == "STRUCTURAL" for b in r.blockers) for r in result.venue_year_readiness))
        return doc, files, result

    def test_b2_citing_b1s_issuance_record_is_rejected(self):
        b1 = self.b1_record()
        flow = f"{{path: {b1['path']}, sha256: {b1['sha256']}}}"

        def both(batch):
            batch["issuance"]["human_order"] = dict(b1)
            batch["open_documentation_items"]["resolution"] = dict(b1)
        doc, files, result = self.rejected(both, order_text=lambda t: t.replace(self.stand_in(), flow))
        self.assertNotIn("OPENALEX_VENUE_YEAR_BINDING", result.codes, [str(i) for i in result.issues])
        self.assertTrue(any(i.code == "OPENALEX_VENUE_YEAR_AUTHORITY_REUSE" and "api_capture_batches[" in i.path for i in result.issues))
        # The capture's gate refuses b2 (the manifest fails structural validation), before any transport is built.
        gate = GateTests()
        with tempfile.TemporaryDirectory() as tmp:
            disk = dict(files, **{states.ORDER_PATH: (REPO_ROOT / states.ORDER_PATH).read_bytes()})
            root = gate.copy_root(tmp, json.dumps(doc), export=b"<dblp></dblp>", files=disk)
            code, err, calls = gate.run_main(["--stage-r", "--execute", "--batch-id", B2_BATCH_ID], root, files)
            self.assertEqual((cap.EXIT_REFUSED, 0), (code, calls))
            self.assertIn("the manifest fails structural validation", err)

    def test_b2_citing_b1s_record_as_its_documentation_ruling_is_rejected(self):
        b1 = self.b1_record()
        flow = f"{{path: {b1['path']}, sha256: {b1['sha256']}}}"
        resolution = f"  resolution: {self.stand_in()}\n"
        # In the entry and the order alike, and in the order alone.
        self.rejected(lambda b: b["open_documentation_items"].__setitem__("resolution", dict(b1)),
                      order_text=lambda t: t.replace(resolution, f"  resolution: {flow}\n"))
        _doc, _files, result = self.rejected(lambda b: None, order_text=lambda t: t.replace(resolution, f"  resolution: {flow}\n"))
        self.assertTrue(any(i.code == "OPENALEX_VENUE_YEAR_AUTHORITY_REUSE" and i.path.endswith(".order") for i in result.issues))

    def test_a_copy_of_b1s_record_under_another_path_is_rejected(self):
        b1 = self.b1_record()
        copy_path = "docs/agent-runs/test-stub/venue-year-b1-issuance-copy.txt"
        record = (REPO_ROOT / b1["path"]).read_bytes()
        self.assertEqual(b1["sha256"], states.sha(record))
        flow = f"{{path: {copy_path}, sha256: {b1['sha256']}}}"

        def both(batch):
            batch["issuance"]["human_order"] = {"path": copy_path, "sha256": b1["sha256"]}
            batch["open_documentation_items"]["resolution"] = {"path": copy_path, "sha256": b1["sha256"]}
        _doc, _files, result = self.rejected(both, order_text=lambda t: t.replace(self.stand_in(), flow), extra={copy_path: record})
        self.assertTrue(any("sha256" in i.message for i in result.issues if i.code == "OPENALEX_VENUE_YEAR_AUTHORITY_REUSE"))

    def test_b2_with_its_own_authority_passes_and_one_record_may_rule_and_issue(self):
        doc, files = b2_copy()
        result = states.validate_copy(doc, files)
        self.assertEqual([], [str(i) for i in result.issues])
        b2 = b2_entry(doc)
        self.assertEqual(b2["issuance"]["human_order"], b2["open_documentation_items"]["resolution"])
        self.assertNotEqual(entry(doc)["issuance"]["human_order"], b2["issuance"]["human_order"])


VALID_IDS = ("openalex-venue-year-2026-11-08-b1", "openalex-venue-year-2028-02-29-b2", "openalex-venue-year-2099-01-02-b10",
             "openalex-venue-year-2026-12-31-b2")
INVALID_IDS = ("openalex-venue-year-2026-13-45-b2", "openalex-venue-year-2026-02-29-b2", "openalex-venue-year-2026-11-31-b2",
               "openalex-venue-year-2026-00-10-b2", "openalex-venue-year-0000-01-01-b1", "openalex-venue-year-2026-11-09-b0",
               "openalex-venue-year-2026-11-09-b01", "openalex-venue-year-2026-11-09-b00", "openalex-venue-year-2026-11-09-b",
               "openalex-venue-year-2026-11-09-b2\n", "openalex-venue-year-2026-11-9-b2")


class BatchIdRuleTests(unittest.TestCase):
    """D13: the capture, the finalizer and the validator accept exactly the same batch ids: a real calendar date and a
    canonical positive batch number. b1's id stays valid."""

    def test_the_three_agree(self):
        for batch_id in VALID_IDS + INVALID_IDS:
            valid = batch_id in VALID_IDS
            with self.subTest(batch_id=batch_id):
                order_id = vm.ovy_batch_order_id(batch_id)
                self.assertEqual(valid, order_id is not None)
                if valid:
                    self.assertEqual(order_id, cap.batch_order_id(batch_id))
                    self.assertEqual(cap.order_path_for(order_id), vm.ovy_order_path(order_id))
                    self.assertTrue(vm.ovy_order_id_ok(order_id))
                else:
                    with self.assertRaises(cap.Refusal):
                        cap.batch_order_id(batch_id)
                err = io.StringIO()
                code = fin.main(["--batch-id", batch_id], out=io.StringIO(), err=err)
                self.assertEqual(fin.EXIT_OK if valid else fin.EXIT_USAGE, code, err.getvalue())
        for order_id in ("openalex-venue-year-2026-02-30", "openalex-venue-year-2026-13-01", "openalex-venue-year-9999-99-99"):
            with self.subTest(order_id=order_id):
                self.assertFalse(vm.ovy_order_id_ok(order_id))
                with self.assertRaises(cap.Refusal):
                    cap.order_path_for(order_id)

    def test_record_378_the_capture_dry_run_checks_the_batch_id_first(self):
        """Work order 5A-DSE-A2-R6 (record 378 finding 2): the capture's dry run checks --batch-id as the finalizer does,
        before it prints a plan. Record 378's input printed a runnable --stage-r --execute line and a cache path for an id
        the finalizer and the validator refuse; now it is a usage error that prints no plan. A valid id still gets its plan."""
        for batch_id in VALID_IDS + INVALID_IDS + ("openalex-venue-year-2026-02-30-b0", "../x", ""):
            valid = batch_id in VALID_IDS
            with self.subTest(batch_id=batch_id):
                out, err = io.StringIO(), io.StringIO()
                code = cap.main(["--batch-id", batch_id], out=out, err=err)
                self.assertEqual(cap.EXIT_OK if valid else cap.EXIT_USAGE, code, err.getvalue())
                self.assertEqual(fin.EXIT_OK if valid else fin.EXIT_USAGE,
                                 fin.main(["--batch-id", batch_id], out=io.StringIO(), err=io.StringIO()))
                if valid:
                    self.assertIn(f"--stage-r --execute --batch-id {batch_id}", out.getvalue())
                    self.assertEqual("", err.getvalue())
                else:
                    self.assertEqual("", out.getvalue())
                    self.assertIn("usage: --batch-id: the batch id must be openalex-venue-year-YYYY-MM-DD-bN", err.getvalue())
        out = io.StringIO()
        self.assertEqual(cap.EXIT_OK, cap.main([], out=out, err=io.StringIO()))
        self.assertIn("--batch-id <batch id>", out.getvalue())

    def test_the_validator_rejects_an_entry_with_such_an_id(self):
        def renamed(batch_id):
            def mutate(doc):
                entry(doc).update(id=batch_id, order_id=batch_id.rsplit("-b", 1)[0], cache_dir=f"{vm.OVY_CACHE_ROOT}{batch_id}/")
            return mutate
        for batch_id in ("openalex-venue-year-2026-11-08-b0", "openalex-venue-year-2026-11-08-b01"):
            with self.subTest(batch_id=batch_id):
                MutationTests.assert_rejected(self, renamed(batch_id), "API_BATCH_BAD_ID")
        result = MutationTests.assert_rejected(self, renamed("openalex-venue-year-2026-02-30-b1"), "API_BATCH_BAD_ID")
        self.assertIn("OPENALEX_VENUE_YEAR_ID_MISMATCH", result.codes)
        self.assertIsNotNone(vm.ovy_batch_order_id(states.B1_BATCH_ID))
        self.assertEqual([], [str(i) for i in validate(support.real_manifest()).issues])


class BatchIdentityTests(unittest.TestCase):
    """D12 BD-3: a new batch's ids use the actual UTC date on which the human issues its order."""

    def test_the_identity_of_a_new_batch(self):
        identity = cap.batch_identity("2099-01-02", 2)
        self.assertEqual({"order_id": B2_ORDER_ID, "batch_id": B2_BATCH_ID, "order_path": cap.order_path_for(B2_ORDER_ID),
                          "cache_dir": cap.cache_dir_for(B2_BATCH_ID)}, identity)
        self.assertEqual(B2_ORDER_ID, vm.ovy_batch_order_id(identity["batch_id"]))
        self.assertEqual((vm.ovy_order_path(B2_ORDER_ID), vm.ovy_cache_dir(B2_BATCH_ID)), (identity["order_path"], identity["cache_dir"]))

    def test_refusals(self):
        for date, number in (("2099-02-30", 2), ("2099-1-2", 2), ("20990102", 2), (None, 2), ("2099-01-02", 0),
                             ("2099-01-02", -1), ("2099-01-02", True), ("2099-01-02", "2"), ("2099-01-02", 2.0)):
            with self.subTest(date=date, number=number):
                with self.assertRaises(cap.Refusal):
                    cap.batch_identity(date, number)


if __name__ == "__main__":
    unittest.main()
