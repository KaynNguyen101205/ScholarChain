"""Phase 4K work order 4K-C-DSE-1: the ORCID anchor-batch package, tested offline. No socket, no real cache, no network.

Labels (by test-name prefix):
  test_synthetic_*  SYNTHETIC: a projection case built from invented bodies with the documented ORCID v3.0 shape only
                    (phase-4i/06 Q5). Nothing is OBSERVED: no retrieved body exists, and the deleted 4I/I6 material is never used.
  every other test  PROCESS: cohort reconciliation, the order (ISSUED since 4K-ISSUE-DSE-7), the capture gates, the manifest
                    decision and the validator. The DRAFT refusals run in workspace copies set to the DRAFT form.

No-echo rule (the 4I rule of orcid_works_fixtures.py): an assertion on real cohort iDs, their hashes, real anchor DOIs, tool output
or projection text uses assertTrue/assertFalse with a fixed message, so a failure message cannot echo those values.
"""
from __future__ import annotations

import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import contextlib
import copy
import io
import json
import re
import unittest
from pathlib import Path
from unittest import mock

import dataset_test_support as support
from dataset_test_support import vm

import capture_orcid_anchor_batch as cap
import finalize_orcid_works_pilot as doi_rules
import orcid_anchor_fixtures as afx
import orcid_works_fixtures as fx
import project_orcid_anchor as proj
import select_orcid_anchor_cohort as cohort_rules

FROZEN = "bc2156e5d3c3b32584ec5d9fd61a49bc9103411dd56668c18facddbca4840f35"
PILOT_PAIR = "bf0020a7f9bb776156c81e81b94f19538f2ca465e036fb8afe10eb8f9410ddfe"
ORCID_SHAPE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]")
MIB = 1048576


class Guarded(unittest.TestCase):
    """Every test runs under the fail-hard network guard of the 4I fixtures."""

    def setUp(self):
        self._guard = fx.start_network_guard()
        self.addCleanup(fx.stop_network_guard, self._guard)


# ---------------------------------------------------------------------------------------------
# Item 2: cohort recomputation and reconciliation
# ---------------------------------------------------------------------------------------------


class Cohort(Guarded):
    def test_every_count_reconciles_with_explicit_units(self):
        funnel = afx.selection().funnel
        self.assertEqual((29, 42, 29), (funnel["anchor_works"], funnel["accepted_works"], funnel["anchor_dois"]))
        self.assertEqual(57, funnel["distinct_ids"])
        self.assertEqual({"EDITOR_ONLY": 7, "NON_ACCEPTED_RECORD_TYPE": 18, "MULTI_CANDIDATE_AUTHOR": 10, "NO_DBLP_ASSERTION": 8},
                         {k: v for k, v in funnel["excluded_by_reason"].items() if v})
        self.assertEqual(43, funnel["excluded_total"])
        self.assertEqual(14, funnel["eligible"])
        self.assertEqual({"T1": 2, "T2": 1, "T3-B": 6, "T3-B2": 5}, funnel["tiers"])
        self.assertEqual(11, funnel["t3"])
        self.assertEqual(2, funnel["excluded_pilot_slots"])
        self.assertEqual(12, funnel["cohort"])
        self.assertEqual({"T1": 1, "T2": 1, "T3-B": 5, "T3-B2": 5}, funnel["cohort_tiers"])
        self.assertEqual(10, funnel["cohort_t3"])
        self.assertEqual(57 - 43, funnel["eligible"])

    def test_the_pilot_pair_hashes_to_the_ratified_4i_digest_with_the_4i_serialization(self):
        selection = afx.selection()
        self.assertEqual(PILOT_PAIR, selection.pilot_pair_sha256)
        original = cohort_rules.base.select(support.REPO_ROOT)
        self.assertEqual(PILOT_PAIR, cohort_rules.base.sha256_hex(cohort_rules.base.cohort_text(original.members)))
        for member in original.members:
            self.assertFalse(member in selection.members, "a 4I pilot slot is in the new cohort")

    def test_the_frozen_cohort_is_twelve_ids_ordered_by_full_sha256(self):
        selection = afx.selection()
        self.assertEqual(FROZEN, selection.cohort_sha256)
        self.assertEqual(FROZEN, cohort_rules.COHORT_SHA256)
        self.assertEqual(12, len(set(selection.members)))
        hashes = [cohort_rules.base.id_hash(member) for member in selection.members]
        self.assertTrue(sorted(hashes) == hashes, "the cohort is not ordered by full SHA-256 <no values>")
        cohort_rules.verify(selection)

    def test_the_anchor_dois_are_the_crossref_kept_dois_plus_the_excluded_pilot_doi(self):
        selection = afx.selection()
        self.assertEqual(29, len(selection.anchors))
        self.assertTrue(cohort_rules.CROSSREF_EXCLUDED_DOI in selection.anchors, "the excluded pilot DOI is not an anchor <no values>")
        for anchor in selection.anchors:
            self.assertTrue(anchor == doi_rules.normalize_doi(anchor), "an anchor DOI is not normalized <no values>")
            self.assertFalse(anchor.startswith(proj.RESERVED_PREFIX), "an anchor DOI uses the reserved prefix <no values>")

    def test_a_pilot_pair_mismatch_refuses_before_the_selection_is_used(self):
        with mock.patch.object(cohort_rules, "PILOT_PAIR_SHA256", "0" * 64):
            with self.assertRaises(cohort_rules.Refusal) as caught:
                cohort_rules.select(support.REPO_ROOT)
        self.assertTrue(any("PILOT-PAIR MISMATCH" in reason for reason in caught.exception.reasons))

    def test_a_count_difference_refuses(self):
        expected = copy.deepcopy(cohort_rules.EXPECTED)
        expected["eligible"] = 15
        with mock.patch.object(cohort_rules, "EXPECTED", expected):
            with self.assertRaises(cohort_rules.Refusal):
                cohort_rules.select(support.REPO_ROOT)

    def test_a_frozen_digest_difference_refuses(self):
        with self.assertRaises(cohort_rules.Refusal):
            cohort_rules.verify(afx.selection(), "f" * 64)

    def test_an_input_hash_difference_refuses(self):
        ws = afx.Workspace()
        self.addCleanup(ws.close)
        target = ws.root / "datasets/samples/dblp-real/dblp-real-sample.xml"
        target.write_bytes(target.read_bytes() + b" ")
        with self.assertRaises(cohort_rules.base.Refusal):
            cohort_rules.select(ws.root)

    def test_the_output_has_counts_and_digests_only(self):
        for argv in ([], ["--json"]):
            out = io.StringIO()
            with contextlib.redirect_stdout(out):
                code = cohort_rules.main(argv)
            text = out.getvalue()
            self.assertEqual(0, code)
            self.assertTrue(ORCID_SHAPE.search(text) is None, "an iD-shaped string was printed <no values>")
            for member in afx.selection().members:
                self.assertFalse(cohort_rules.base.id_hash(member) in text, "an iD hash was printed")
                self.assertFalse(cohort_rules.base.id_hash(member)[:12] in text, "an iD hash prefix was printed")
            for anchor in afx.selection().anchors:
                self.assertFalse(anchor in text, "a DOI was printed")
            self.assertTrue(FROZEN in text, "the frozen digest was not printed <no values>")
            self.assertTrue(PILOT_PAIR in text, "the pilot-pair digest was not printed <no values>")


# ---------------------------------------------------------------------------------------------
# Items 1 and 3: the manifest decision and the order (ISSUED under 4K-ISSUE-DSE-7, human order phase-4k/11 item 5)
# ---------------------------------------------------------------------------------------------


class IssuedOrder(Guarded):
    def order(self) -> dict:
        return vm.load_yaml_strict((support.REPO_ROOT / cap.ORDER_PATH).read_text(encoding="utf-8"))

    def test_the_order_is_issued_with_a_new_batch_kind(self):
        order = self.order()
        self.assertEqual("ISSUED", order["order_status"])
        self.assertEqual({"human_order": afx.ISSUING_ORDER}, order["issuance"])
        self.assertEqual("orcid-works-anchor", order["batch_kind"])
        self.assertNotEqual("orcid-works-pilot", order["batch_kind"])
        self.assertEqual("datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1/", order["destination"])

    def test_the_order_carries_the_approved_limits_exactly(self):
        authorized = self.order()["authorized"]
        self.assertEqual(cap.expected_authorized(), authorized)
        self.assertEqual(12, authorized["n"])
        self.assertEqual(12, authorized["max_get_attempts"])
        self.assertEqual(MIB, authorized["max_body_bytes_per_request"])
        self.assertEqual(12 * MIB, authorized["max_cumulative_body_bytes"])
        self.assertEqual((0, 1, False, False, False, False), tuple(authorized[k] for k in (
            "retries", "concurrency", "follow_redirects", "pagination", "cookies", "credentials")))
        self.assertEqual((5.0, 15.0, 30.0, 60.0), tuple(authorized[k] for k in (
            "min_seconds_between_request_starts", "connect_timeout_seconds", "read_timeout_seconds", "request_deadline_seconds")))
        self.assertEqual(FROZEN, authorized["cohort_sha256"])
        self.assertEqual(FROZEN, self.order()["cohort"]["sha256"])

    def test_the_order_carries_the_retention_cutoff_and_notice_trigger(self):
        retention = self.order()["retention"]
        for key, value in cap.EXPECTED_RETENTION.items():
            self.assertEqual(value, retention[key])
        self.assertEqual("2026-11-30 23:59 America/Chicago", retention["cutoff"])
        self.assertIn("scoped deletion step", retention["deletion_step"])
        self.assertIn("by the cutoff", retention["deletion_step"])

    def test_the_order_states_the_4i_stop_conditions_and_the_accounting_identity(self):
        order = self.order()
        self.assertIn("unchanged", order["stop_conditions"]["rule"])
        self.assertEqual(8, len(order["stop_conditions"]["conditions"]))
        self.assertIn("OK_RECORDED + TRACKED_CAP_EXCLUDED + STOPPED + SKIPPED = N = 12", order["accounting_identity"])
        self.assertEqual(cap.pilot.REQUEST_HEADERS["User-Agent"], order["request_limits"]["user_agent"].split(":")[0])
        self.assertNotIn("@", json.dumps(order))

    def test_the_order_lists_the_open_documentation_items_and_labels_the_accept_header(self):
        """4K-C-DSE-2 finding 2: D1, D2, D4, D5, D6 and D3 (phase-4k/05), each with its dependent step. 4K-ISSUE-DSE-7: their status
        is HUMAN_RULING, with the human's ruling record 12 as the resolution."""
        order = self.order()
        block = order["open_documentation_items"]
        self.assertEqual("docs/agent-runs/phase-04/phase-4k/05-documentation-questions-d1-d7.md", block["source"]["path"])
        self.assertEqual("HUMAN_RULING", block["status"])
        self.assertEqual(afx.RULING_RECORD, block["resolution"])
        self.assertEqual(["D1", "D2", "D4", "D5", "D6", "D3"], [item["id"] for item in block["items"]])
        for item in block["items"]:
            self.assertEqual({"id", "question", "documented", "dependent_step"}, set(item), item["id"])
            self.assertTrue(item["dependent_step"].strip(), item["id"])
        steps = {item["id"]: item["dependent_step"] for item in block["items"]}
        self.assertIn("ID_MISMATCH", steps["D1"])
        self.assertIn("projection tool's input parser", steps["D1"])
        self.assertIn("ERROR_ENVELOPE", steps["D2"])
        self.assertIn("NOT_RETRIEVED(reason)", steps["D4"])
        self.assertIn("backstop", steps["D5"])
        self.assertIn("WRONG_MEDIA_TYPE", steps["D6"])
        self.assertIn("J02 dependency", steps["D3"])
        self.assertIn("documented", block["issuance_rule"])
        self.assertIn("explicit human ruling to proceed without them", block["issuance_rule"])
        self.assertIn("4I D-10", block["issuance_rule"])
        self.assertIn("issuing the batch", block["issuance_rule"])
        route = order["route"]
        self.assertEqual("application/vnd.orcid+json", route["accept"])
        self.assertIn("the human's 4I route selection", route["accept_basis"])
        self.assertIn("works_pilot.route_selection", route["accept_basis"])
        self.assertIn("NOT documented fact", route["accept_basis"])
        self.assertTrue(any("open_documentation_items.issuance_rule" in step for step in order["issue_checklist"]))

    def test_the_order_references_hash_to_their_files(self):
        order = self.order()
        for reference in [order[key] for key in ("authorization_evidence", "preparation_order", "decision_record")] + [
                order["issuance"]["human_order"], order["open_documentation_items"]["resolution"]]:
            self.assertEqual(reference["sha256"], afx._sha((support.REPO_ROOT / reference["path"]).read_bytes()), reference["path"])
        problems, _ = cap.order_problems(support.REPO_ROOT)
        self.assertEqual([], problems)

    def test_the_manifest_records_dec3_with_the_new_status_and_the_issued_batch_entry(self):
        doc = support.real_manifest()
        decision = doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]
        self.assertEqual("DECIDED_BATCH_SCOPE_ONLY", decision["status"])
        self.assertEqual("docs/agent-runs/phase-04/phase-4k/00-order.txt", decision["evidence"]["path"])
        self.assertEqual("BLOCKED", decision["scoped_choice"]["access_state"])
        k3 = decision["scoped_choice"]["k3_decision"]
        self.assertEqual(cap.ORDER_PATH, k3["new_batch"]["order"])
        self.assertEqual("ISSUED", k3["new_batch"]["order_status"])
        self.assertEqual(FROZEN, k3["new_batch"]["cohort_sha256"])
        self.assertEqual("2026-11-30 23:59 America/Chicago", k3["retention_cutoff"].split(",")[0])
        self.assertIn("K-3c (a): for this new batch only", k3["human_wording"])
        # 4K-VAL-DSE-5: exactly one entry of the new kind, registered DRAFT; 4K-ISSUE-DSE-7: then ISSUED, pinning the ISSUED order by its
        # current sha256, with the issuance block naming human order 11; 4K-POST-DSE-8: now EXECUTED and CONSUMED, the order unchanged.
        entries = [item for item in doc[vm.API_BATCH_KEY] if item.get("id") == cap.BATCH_ID]
        self.assertEqual(1, len(entries))
        self.assertEqual((cap.BATCH_KIND, "EXECUTED", "CONSUMED"), (entries[0]["batch_kind"], entries[0]["batch_state"],
                                                                    entries[0]["execution"]["consumed_state"]))
        self.assertEqual("EXECUTED", k3["new_batch"]["batch_state"])
        self.assertIn("Set EXECUTED and CONSUMED under work order 4K-POST-DSE-8", k3["new_batch"]["manifest_batch_entry"])
        self.assertEqual({"path": cap.ORDER_PATH, "sha256": afx._sha((support.REPO_ROOT / cap.ORDER_PATH).read_bytes())}, entries[0]["order"])
        self.assertEqual({"human_order": afx.ISSUING_ORDER}, entries[0]["issuance"])
        self.assertIn("registered with batch_state DRAFT", k3["new_batch"]["manifest_batch_entry"])
        self.assertIn("Set ISSUED under work order 4K-ISSUE-DSE-7", k3["new_batch"]["manifest_batch_entry"])
        self.assertNotIn("It pins the DRAFT order", k3["new_batch"]["manifest_batch_entry"])
        # The historical 4I disposition is preserved.
        pilot = next(item for item in doc[vm.API_BATCH_KEY] if item.get("id") == "orcid-works-pilot-2026-11-05-b1")
        self.assertEqual(("EXECUTED", "CONSUMED"), (pilot["batch_state"], pilot["execution"]["consumed_state"]))
        self.assertEqual({"g2_w": "CLOSED_OBSERVED_SHAPE", "g2_r": "OPEN", "g2": "PARTIALLY_CLOSED"}, pilot["g2_status"])
        self.assertEqual("2026-11-06", pilot["deletion"]["date"])

    def test_the_validator_refuses_a_bare_entry_of_the_new_kind_under_its_own_rules(self):
        """4K-VAL-DSE-5: the kind now has its own rules, so a bare ISSUED entry fails those, not the api-pilot rules."""
        doc = support.real_manifest()
        doc[vm.API_BATCH_KEY] = [item for item in doc[vm.API_BATCH_KEY] if item.get("id") != cap.BATCH_ID]
        doc[vm.API_BATCH_KEY].append({"id": cap.BATCH_ID, "batch_kind": cap.BATCH_KIND, "batch_state": "ISSUED"})
        codes = support.validate(doc).codes
        self.assertIn("MISSING_FIELD", codes)
        self.assertIn("ORCID_ANCHOR_ISSUANCE_MISSING", codes)
        self.assertIn("ORCID_ANCHOR_OPEN_ITEMS_UNRULED", codes)
        self.assertNotIn("API_BATCH_BAD_ID", codes)
        self.assertNotIn("API_BATCH_UNKNOWN_KEY", codes)


class DecisionStatus(Guarded):
    def test_the_real_manifest_passes_and_every_source_stays_blocked(self):
        result = support.validate(support.real_manifest())
        self.assertTrue(result.structural_pass, [issue for issue in result.issues][:3])
        self.assertEqual({"dblp": "BLOCKED", "openalex": "BLOCKED", "crossref": "BLOCKED", "orcid": "BLOCKED"},
                         {k: v.state for k, v in result.readiness.items()})
        orcid = [b for b in result.readiness["orcid"].blockers if b.identifier == "DEC-3-ORCID-SAMPLE-ROUTE"]
        self.assertEqual(1, len(orcid))
        self.assertEqual("PENDING_DECISION", orcid[0].kind)
        self.assertEqual(30, len(result.readiness["orcid"].blockers))

    def test_the_batch_scope_status_never_clears_the_decision_blocker(self):
        doc = support.stub_every_readiness_input(support.manifest())
        self.assertEqual("READY", vm.compute_readiness(doc)["orcid"].state)
        doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]["status"] = "DECIDED_BATCH_SCOPE_ONLY"
        readiness = vm.compute_readiness(doc)["orcid"]
        self.assertEqual("BLOCKED", readiness.state)
        self.assertEqual(["DEC-3-ORCID-SAMPLE-ROUTE"], [b.identifier for b in readiness.blockers])

    def test_the_status_is_valid_only_on_dec3_and_needs_evidence(self):
        doc = support.real_manifest()
        doc["human_decisions"]["DEC-2-DBLP-FULL-DUMP-PLAN"]["status"] = "DECIDED_BATCH_SCOPE_ONLY"
        codes = support.validate(doc).codes
        self.assertIn("BAD_STATUS", codes)
        self.assertIn("MISPLACED_STATUS", codes)
        doc = support.real_manifest()
        doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"].pop("evidence")
        self.assertIn("MISSING_EVIDENCE", support.validate(doc).codes)
        doc = support.real_manifest()
        doc["datasets"]["orcid"]["selected_subset_rule"]["status"] = "DECIDED_BATCH_SCOPE_ONLY"
        self.assertIn("MISPLACED_STATUS", support.validate(doc).codes)


# ---------------------------------------------------------------------------------------------
# Item 4: the capture refuses offline, before any socket
# ---------------------------------------------------------------------------------------------


class CaptureRefusal(Guarded):
    def workspace(self, issued=False) -> afx.Workspace:
        ws = afx.Workspace(issued=issued)
        self.addCleanup(ws.close)
        return ws

    def assert_nothing_started(self, ws, code, err, factory, transport):
        self.assertEqual(cap.EXIT_REFUSED, code)
        self.assertTrue("No marker was created, no name was resolved, no socket was opened." in err, "no refusal notice <no values>")
        self.assertEqual(0, factory.calls, "the transport factory was called")
        self.assertEqual([], transport.calls, "a transport request was made")
        self.assertFalse((ws.root / "datasets/cache").exists())

    def test_execute_refuses_while_the_order_is_draft_and_no_transport_call_happens(self):
        ws = self.workspace()
        transport = fx.FakeTransport(clock=fx.FakeClock())
        code, _out, err, factory = afx.run_capture(ws, transport)
        self.assert_nothing_started(ws, code, err, factory, transport)
        self.assertTrue("order order_status is 'DRAFT', not ISSUED" in err, "no DRAFT refusal <no values>")

    def test_execute_refuses_a_draft_order_even_when_every_other_gate_holds(self):
        """The DRAFT state refuses: the manifest entry and every other capture-side gate are satisfied in this temporary copy.
        4K-CAP-DSE-6: the validator verdict also refuses (the order no longer binds the ISSUED entry), so it is the only other reason."""
        ws = self.workspace(issued=True)

        def back_to_draft(doc):
            doc["order_status"] = "DRAFT"
            doc.pop("issuance")

        ws.edit_order(back_to_draft)
        gates = ws.gates()
        self.assertTrue(["order order_status is 'DRAFT', not ISSUED: only the human issues this order (a DRAFT order is never executable)"]
                        == gates["reasons"][:1], "the DRAFT state does not refuse first <no values>")
        self.assertTrue(len(gates["reasons"]) > 1 and all(reason.startswith(cap.VERDICT_PREFIX) for reason in gates["reasons"][1:]),
                        "a non-verdict gate also refuses <no values>")
        transport = fx.FakeTransport(clock=fx.FakeClock())
        code, _out, err, factory = afx.run_capture(ws, transport)
        self.assert_nothing_started(ws, code, err, factory, transport)

    def test_plan_names_the_draft_refusal_and_opens_nothing(self):
        ws = self.workspace()
        transport = fx.FakeTransport(clock=fx.FakeClock())
        code, out, _err, factory = afx.run_capture(ws, transport, argv=["--plan"])
        self.assertEqual(cap.EXIT_OK, code)
        self.assertTrue("--execute would be REFUSED" in out, "no refusal in the plan <no values>")
        self.assertTrue("'DRAFT', not ISSUED" in out, "no DRAFT refusal in the plan <no values>")
        self.assertTrue((0, []) == (factory.calls, transport.calls), "the plan opened a transport <no values>")
        self.assertTrue(ORCID_SHAPE.search(out) is None, "an iD-shaped string was printed <no values>")

    def test_positive_control_an_issued_workspace_reaches_the_stub_transport(self):
        """Discriminating control: with every gate satisfied (in a temporary copy only), the same call proceeds."""
        ws = self.workspace(issued=True)
        clock = fx.FakeClock()
        transport = fx.FakeTransport(clock=clock)
        code, out, err, factory = afx.run_capture(ws, transport, clock=clock)
        self.assertTrue(code == cap.EXIT_OK, "the capture did not exit 0 <no values>")
        self.assertEqual(1, factory.calls)
        self.assertEqual(12, len(transport.calls))
        starts = [call["at"] for call in transport.calls]
        self.assertTrue(all(b - a >= 5.0 for a, b in zip(starts, starts[1:])))
        requested = [call["requested"] for call in transport.calls]
        self.assertTrue(afx.selection().members == requested, "the requests are not the frozen cohort order <no values>")
        record = json.loads((ws.batch_dir / cap.BATCH_RECORD_NAME).read_text(encoding="utf-8"))
        self.assertEqual({"n": 12, "ok_recorded": 12, "tracked_cap_excluded": 0, "stopped": 0, "skipped": 0, "attempted": 12},
                         record["accounting"])
        self.assertTrue([] == record["accountingProblems"], "accounting problems were recorded <no values>")
        names = sorted(path.name for path in ws.batch_dir.iterdir())
        self.assertEqual([f"record-{k:02d}.body" for k in range(1, 13)], [n for n in names if n.endswith(".body")])
        for path in ws.batch_dir.iterdir():
            if not path.name.endswith(".body"):
                self.assertTrue(ORCID_SHAPE.search(path.read_text(encoding="utf-8")) is None, f"{path.name} holds an iD-shaped string")
        self.assertTrue(ORCID_SHAPE.search(out) is None, "an iD-shaped string was printed <no values>")

    def test_execute_refuses_a_wrong_cohort_digest_in_the_order(self):
        ws = self.workspace(issued=True)

        def wrong(doc):
            doc["authorized"]["cohort_sha256"] = "e" * 64
            doc["cohort"]["sha256"] = "e" * 64

        ws.edit_order(wrong)
        transport = fx.FakeTransport(clock=fx.FakeClock())
        code, _out, err, factory = afx.run_capture(ws, transport)
        self.assert_nothing_started(ws, code, err, factory, transport)
        self.assertTrue("order authorized must repeat the bounds and the frozen cohort sha256 exactly (n = 12)" in err, "<no values>")
        self.assertTrue("order cohort must hold the frozen cohort sha256 and size 12" in err, "<no values>")

    def test_execute_refuses_when_the_recomputed_cohort_differs_from_the_frozen_digest(self):
        ws = self.workspace(issued=True)
        transport = fx.FakeTransport(clock=fx.FakeClock())
        with mock.patch.object(cap, "COHORT_SHA256", "d" * 64):
            code, _out, err, factory = afx.run_capture(ws, transport)
        self.assert_nothing_started(ws, code, err, factory, transport)
        self.assertTrue("cohort: the recomputed cohort SHA-256" in err, "<no values>")

    def test_execute_refuses_n_other_than_twelve(self):
        ws = self.workspace(issued=True)

        def thirteen(doc):
            doc["authorized"]["n"] = 13
            doc["authorized"]["max_get_attempts"] = 13
            doc["authorized"]["max_cumulative_body_bytes"] = 13 * MIB

        ws.edit_order(thirteen)
        transport = fx.FakeTransport(clock=fx.FakeClock())
        code, _out, err, factory = afx.run_capture(ws, transport)
        self.assert_nothing_started(ws, code, err, factory, transport)
        self.assertTrue("(n = 12)" in err, "<no values>")

    def test_the_capture_itself_refuses_any_cohort_but_the_frozen_twelve(self):
        members = afx.selection().members
        transport = fx.FakeTransport(clock=fx.FakeClock())
        for wrong in (members[:11], members + [fx.synthetic_id(7)], list(reversed(members))):
            with self.assertRaises(cap.Refusal):
                cap.Capture(wrong, transport, None)
        self.assertEqual([], transport.calls)

    def test_execute_refuses_without_an_issued_manifest_entry(self):
        ws = self.workspace(issued=True)
        ws.edit_manifest(lambda m: m.__setitem__(vm.API_BATCH_KEY, [e for e in m[vm.API_BATCH_KEY] if e.get("id") != cap.BATCH_ID]))
        transport = fx.FakeTransport(clock=fx.FakeClock())
        code, _out, err, factory = afx.run_capture(ws, transport)
        self.assert_nothing_started(ws, code, err, factory, transport)
        self.assertTrue("api_capture_batches entry orcid-works-anchor-2026-11-06-b1" in err, "<no values>")

    def test_execute_refuses_a_changed_retention_cutoff(self):
        ws = self.workspace(issued=True)
        ws.edit_order(lambda doc: doc["retention"].__setitem__("cutoff", "2026-12-31 23:59 America/Chicago"))
        transport = fx.FakeTransport(clock=fx.FakeClock())
        code, _out, err, factory = afx.run_capture(ws, transport)
        self.assert_nothing_started(ws, code, err, factory, transport)
        self.assertTrue("order retention.cutoff must equal the human's DEC-3 value" in err, "<no values>")

    def test_the_cumulative_cap_is_n_times_one_mib(self):
        self.assertEqual(12 * MIB, cap.MAX_CUMULATIVE_BYTES)
        self.assertEqual(cap.READ_CHUNK_BYTES, cap.next_read_size(0, 11 * MIB))
        self.assertEqual(0, cap.next_read_size(0, 12 * MIB))
        self.assertEqual(0, cap.next_read_size(MIB, 0))


# ---------------------------------------------------------------------------------------------
# Item 5: orcid-anchor-projection-v1 on SYNTHETIC bodies
# ---------------------------------------------------------------------------------------------


def project(document, k=1, record_holder=None, anchors=afx.SYNTHETIC_ANCHORS, **kwargs):
    return proj.project_record(document, record_holder or afx.holder(), k, anchors, **kwargs)


class Projection(Guarded):
    def setUp(self):
        super().setUp()
        self.h = afx.holder(2)
        self.other = afx.holder(3)

    def test_synthetic_a_non_anchor_group_is_dropped_to_a_count(self):
        body = afx.works(self.h, [
            afx.group([afx.summary(self.h, [afx.ext("10.5555/synthetic.other.one")], 11)]),
            afx.group([afx.summary(self.h, [afx.ext(afx.SYNTHETIC_ANCHOR)], 12)]),
            afx.group([afx.summary(self.h, [afx.ext("10.5555/synthetic.other.two")], 13)]),
        ])
        result = project(body)
        self.assertEqual(1, len(result.document["group"]))
        self.assertEqual((1, 1, 2), (result.sidecar_record["keptGroupCount"], result.sidecar_record["keptWorkSummaryCount"],
                                     result.sidecar_record["nonAnchorGroupCount"]))
        text = json.dumps(result.document)
        self.assertNotIn("synthetic.other", text)
        self.assertIn(afx.SYNTHETIC_ANCHOR, text)

    def test_synthetic_an_anchor_under_part_of_keeps_the_group_and_the_relationship_verbatim(self):
        # The documented sample case: a group with empty external-ids whose work carries a part-of DOI (phase-4i/06 Q5 (a)).
        item = afx.summary(self.h, [afx.ext("10.5555/synthetic.chapter", "self"), afx.ext(afx.SYNTHETIC_ANCHOR, "part-of")], 21)
        result = project(afx.works(self.h, [afx.group([item], group_ids=[])]))
        ids = result.document["group"][0]["work-summary"][0]["external-ids"]["external-id"]
        self.assertEqual(["self", "part-of"], [i["external-id-relationship"] for i in ids])
        self.assertEqual(afx.SYNTHETIC_ANCHOR, ids[1]["external-id-value"])
        self.assertEqual(f"{proj.RESERVED_PREFIX}r1.1", ids[0]["external-id-value"])
        self.assertEqual([], result.document["group"][0]["external-ids"]["external-id"])

    def test_synthetic_conflict_is_preserved_through_distinct_tokens(self):
        conflict = afx.summary(self.h, [afx.ext(afx.SYNTHETIC_ANCHOR), afx.ext("10.5555/synthetic.x"), afx.ext("10.5555/synthetic.y")], 31)
        result = project(afx.works(self.h, [afx.group([conflict])]), k=4)
        values = [i["external-id-value"] for i in result.document["group"][0]["work-summary"][0]["external-ids"]["external-id"]]
        self.assertEqual([afx.SYNTHETIC_ANCHOR, f"{proj.RESERVED_PREFIX}r4.1", f"{proj.RESERVED_PREFIX}r4.2"], values)
        normalized = [doi_rules.normalize_doi(v) for v in values]
        self.assertEqual(3, len(set(normalized)), "a CONFLICT must stay three distinct normalized DOIs")
        self.assertTrue(all(n is not None for n in normalized), "a redacted DOI must stay a valid DOI")
        self.assertTrue(all(n not in afx.SYNTHETIC_ANCHORS for n in normalized[1:]))

    def test_synthetic_normalized_variants_share_one_token(self):
        variants = [afx.ext("10.5555/Synthetic.Variant", normalized="10.5555/synthetic.variant"),
                    afx.ext("https://doi.org/10.5555/SYNTHETIC.VARIANT"), afx.ext("doi:10.5555/synthetic.variant"),
                    afx.ext("10.5555/synthetic.distinct")]
        result = project(afx.works(self.h, [afx.group([afx.summary(self.h, [afx.ext(afx.SYNTHETIC_ANCHOR)] + variants, 41)])]))
        ids = result.document["group"][0]["work-summary"][0]["external-ids"]["external-id"]
        token = f"{proj.RESERVED_PREFIX}r1.1"
        self.assertEqual([token, token, token, f"{proj.RESERVED_PREFIX}r1.2"], [i["external-id-value"] for i in ids[1:]])
        self.assertEqual(token, ids[1]["external-id-normalized"]["value"])
        self.assertIs(True, ids[1]["external-id-normalized"]["transient"])

    def test_synthetic_tokens_never_match_across_records(self):
        body = lambda holder_id: afx.works(holder_id, [afx.group([afx.summary(holder_id, [afx.ext(afx.SYNTHETIC_ANCHOR), afx.ext("10.5555/synthetic.shared")], 51)])])
        first = project(body(self.h), k=1, record_holder=self.h)
        second = project(body(self.other), k=2, record_holder=self.other)
        token = lambda result: result.document["group"][0]["work-summary"][0]["external-ids"]["external-id"][1]["external-id-value"]
        self.assertNotEqual(doi_rules.normalize_doi(token(first)), doi_rules.normalize_doi(token(second)))

    def test_synthetic_a_malformed_doi_keeps_its_malformed_class_only(self):
        item = afx.summary(self.h, [afx.ext(afx.SYNTHETIC_ANCHOR), afx.ext("SYNTHETIC not a doi"), afx.ext("SYNTHETIC also bad")], 61)
        result = project(afx.works(self.h, [afx.group([item])]), k=3)
        values = [i["external-id-value"] for i in result.document["group"][0]["work-summary"][0]["external-ids"]["external-id"]]
        self.assertEqual([f"{proj.MALFORMED_PREFIX}r3-1", f"{proj.MALFORMED_PREFIX}r3-2"], values[1:])
        self.assertTrue(all(doi_rules.normalize_doi(v) is None for v in values[1:]))

    def test_synthetic_another_persons_id_becomes_the_sentinel_in_uri_path_and_host(self):
        item = afx.summary(self.h, [afx.ext(afx.SYNTHETIC_ANCHOR)], 71, source=afx.other_person_source(self.h, self.other))
        result = project(afx.works(self.h, [afx.group([item])]))
        source = result.document["group"][0]["work-summary"][0]["source"]
        sentinel = proj.SENTINEL
        self.assertEqual({"uri": "https://orcid.org/" + sentinel, "path": sentinel, "host": "orcid.org"}, source["source-orcid"])
        self.assertEqual({"uri": "https://orcid.org/" + self.h, "path": self.h, "host": "orcid.org"}, source["assertion-origin-orcid"])
        self.assertNotIn(self.other, json.dumps(result.document))
        self.assertTrue(cohort_rules.base.mod11_2_valid(sentinel))
        self.assertEqual("0000-0000-0000-0001", sentinel)  # the 06 C-1 sentinel, check digit 1

    def test_synthetic_a_client_source_keeps_its_kind_and_loses_its_values(self):
        item = afx.summary(self.h, [afx.ext(afx.SYNTHETIC_ANCHOR)], 72, source=fx.client_source(self.h))
        source = project(afx.works(self.h, [afx.group([item])])).document["group"][0]["work-summary"][0]["source"]
        self.assertIsNone(source["source-orcid"])
        self.assertTrue(source["source-client-id"]["path"].startswith("REDACTED-v1:client-id:"))
        self.assertEqual("orcid.org", source["source-client-id"]["host"])
        self.assertNotIn("APP-SYNTHETIC", json.dumps(source))

    def test_synthetic_timestamps_are_truncated_and_keep_the_integer_type(self):
        result = project(afx.works(self.h, [afx.group([afx.summary(self.h, [afx.ext(afx.SYNTHETIC_ANCHOR)], 81)])]))
        midnight = (afx.EPOCH_MS // proj.DAY_MS) * proj.DAY_MS
        self.assertEqual(1559865600000, midnight)
        document = result.document
        stamps = [document["last-modified-date"], document["group"][0]["last-modified-date"],
                  document["group"][0]["work-summary"][0]["created-date"], document["group"][0]["work-summary"][0]["last-modified-date"]]
        for stamp in stamps:
            self.assertIs(int, type(stamp["value"]))
            self.assertEqual(midnight, stamp["value"])
        self.assertEqual(-proj.DAY_MS, proj.truncate_to_utc_midnight(-1))

    def test_synthetic_put_codes_become_ordinals_and_the_path_follows(self):
        items = [afx.summary(self.h, [afx.ext(afx.SYNTHETIC_ANCHOR)], 987654321), afx.summary(self.h, [afx.ext(afx.SYNTHETIC_ANCHOR_TWO)], 123456789)]
        summaries = project(afx.works(self.h, [afx.group(items)])).document["group"][0]["work-summary"]
        self.assertEqual([1, 2], [s["put-code"] for s in summaries])
        self.assertEqual([f"/{self.h}/work/1", f"/{self.h}/work/2"], [s["path"] for s in summaries])
        self.assertTrue(all(type(s["put-code"]) is int for s in summaries))

    def test_synthetic_nothing_but_authorized_values_survives(self):
        markers = {
            "title": "SYNTHETIC-MARK-TITLE", "subtitle": "SYNTHETIC-MARK-SUBTITLE", "name": "SYNTHETIC-MARK-NAME",
            "url": "https://synthetic.example/SYNTHETIC-MARK-URL", "journal": "SYNTHETIC-MARK-JOURNAL", "eid": "SYNTHETIC-MARK-EID",
        }
        item = afx.summary(self.h, [afx.ext(afx.SYNTHETIC_ANCHOR), afx.ext(markers["eid"], id_type="eid", url=False),
                                    afx.ext("10.5555/synthetic.non.anchor")], 555000111, source=afx.other_person_source(self.h, self.other),
                           title=markers["title"])
        item["title"]["subtitle"] = {"value": markers["subtitle"]}
        item["title"]["translated-title"] = {"value": markers["title"] + "-translated", "language-code": "xx"}
        item["source"]["source-name"] = {"value": markers["name"]}
        item["url"] = {"value": markers["url"]}
        item["journal-title"] = {"value": markers["journal"]}
        item["publication-date"] = {"year": {"value": "2019"}, "month": {"value": "07"}, "day": {"value": "13"}}
        item["undocumented-synthetic-key"] = "SYNTHETIC-MARK-UNDOCUMENTED"
        body = afx.works(self.h, [afx.group([item], group_ids=[afx.ext(afx.SYNTHETIC_ANCHOR)]),
                                  afx.group([afx.summary(self.h, [afx.ext("10.5555/synthetic.elsewhere")], 555000222, title="SYNTHETIC-MARK-DROPPED")])])
        result = project(body)
        text = json.dumps(result.document)
        for value in list(markers.values()) + ["SYNTHETIC-MARK-UNDOCUMENTED", "SYNTHETIC-MARK-DROPPED", "synthetic.non.anchor",
                                               "synthetic.elsewhere", "555000111", "555000222", self.other, "undocumented-synthetic-key"]:
            self.assertNotIn(value, text)
        self.assertEqual(1, result.sidecar_record["droppedUndocumentedKeyCount"])
        self.assertEqual({"year": {"value": "2019"}, "month": None, "day": None}, result.document["group"][0]["work-summary"][0]["publication-date"])
        allowed = (
            lambda v: v in afx.SYNTHETIC_ANCHORS or v == "https://doi.org/" or v in (self.h, proj.SENTINEL),
            lambda v: v in ("https://orcid.org/" + self.h, "https://orcid.org/" + proj.SENTINEL, "orcid.org"),
            lambda v: v in (f"/{self.h}/works",) or re.fullmatch(re.escape(f"/{self.h}/work/") + r"[0-9]+", v) is not None,
            lambda v: v.startswith((proj.RESERVED_PREFIX, proj.MALFORMED_PREFIX, proj.TOKEN_PREFIX)),
            lambda v: v in ("self", "part-of", "doi", "eid", "public", "journal-article") or re.fullmatch(r"[0-9]{4}", v) is not None,
        )
        for path, value in afx.string_leaves(result.document):
            self.assertTrue(any(rule(value) for rule in allowed), f"{path} carries an unauthorized value")
        for path, value in afx.int_leaves(result.document):
            self.assertTrue(value % proj.DAY_MS == 0 or 1 <= value <= 100, f"{path} carries an unauthorized integer")

    def test_synthetic_other_identifier_types_keep_the_type_and_lose_the_value(self):
        item = afx.summary(self.h, [afx.ext(afx.SYNTHETIC_ANCHOR), afx.ext("SYNTHETIC-2-s2.0-0000", id_type="eid", url=False)], 91)
        ids = project(afx.works(self.h, [afx.group([item])])).document["group"][0]["work-summary"][0]["external-ids"]["external-id"]
        self.assertEqual("eid", ids[1]["external-id-type"])
        self.assertEqual("REDACTED-v1:external-id-value:1", ids[1]["external-id-value"])

    def test_synthetic_an_empty_works_list_projects_to_an_empty_list(self):
        result = project(afx.works(self.h, []))
        self.assertEqual([], result.document["group"])
        self.assertEqual(0, result.sidecar_record["nonAnchorGroupCount"])

    def test_synthetic_the_projection_is_deterministic(self):
        body = afx.works(self.h, [afx.group([afx.summary(self.h, [afx.ext(afx.SYNTHETIC_ANCHOR), afx.ext("10.5555/synthetic.z")], 101)])])
        self.assertEqual(proj.encode(project(copy.deepcopy(body)).document), proj.encode(project(copy.deepcopy(body)).document))

    def test_synthetic_a_real_anchor_doi_is_kept_verbatim(self):
        anchor = sorted(afx.selection().anchors)[0]
        result = project(afx.works(self.h, [afx.group([afx.summary(self.h, [afx.ext(anchor.upper())], 111)])]), anchors=afx.selection().anchors)
        kept = result.document["group"][0]["work-summary"][0]["external-ids"]["external-id"][0]["external-id-value"]
        self.assertTrue(anchor.upper() == kept, "the real anchor DOI was not kept verbatim <no values>")

    def test_synthetic_a_vocabulary_value_with_a_dot_is_kept_verbatim(self):
        """SYNTHETIC (4K-C-DSE-2 finding 3a): the pattern is the core contract's OrcidExternalIdVocabulary, [a-z0-9][a-z0-9._-]{0,63}."""
        self.assertEqual("[a-z0-9][a-z0-9._-]{0,63}", proj.VOCABULARY_RE.pattern)
        item = afx.summary(self.h, [afx.ext(afx.SYNTHETIC_ANCHOR), afx.ext("SYNTHETIC-VALUE", id_type="synthetic.type-1", url=False),
                                    afx.ext("SYNTHETIC-VALUE-2", id_type="Synthetic.Upper", url=False)], 121, type="synthetic.kind")
        summary = project(afx.works(self.h, [afx.group([item])])).document["group"][0]["work-summary"][0]
        types = [i["external-id-type"] for i in summary["external-ids"]["external-id"]]
        self.assertEqual(["doi", "synthetic.type-1", "REDACTED-v1:external-id-type:1"], types)
        self.assertEqual("synthetic.kind", summary["type"])
        for kept in ("a", "0.x", "a" * 64):
            self.assertIsNotNone(proj.VOCABULARY_RE.fullmatch(kept), kept)
        for refused in (".a", "-a", "A", "a b", "a" * 65, ""):
            self.assertIsNone(proj.VOCABULARY_RE.fullmatch(refused), refused)

    def test_synthetic_a_null_publication_year_stays_null(self):
        """SYNTHETIC (4K-C-DSE-2 finding 3b): {value: null} is kept as null and is never a REDACTED-v1:year token."""
        null_year = afx.summary(self.h, [afx.ext(afx.SYNTHETIC_ANCHOR)], 131,
                                **{"publication-date": {"year": {"value": None}, "month": None, "day": None}})
        bad_year = afx.summary(self.h, [afx.ext(afx.SYNTHETIC_ANCHOR_TWO)], 132,
                               **{"publication-date": {"year": {"value": "SYNTHETIC-YEAR"}, "month": None, "day": None}})
        summaries = project(afx.works(self.h, [afx.group([null_year, bad_year])])).document["group"][0]["work-summary"]
        self.assertEqual({"year": {"value": None}, "month": None, "day": None}, summaries[0]["publication-date"])
        self.assertEqual({"year": {"value": "REDACTED-v1:year:1"}, "month": None, "day": None}, summaries[1]["publication-date"])
        absent = afx.summary(self.h, [afx.ext(afx.SYNTHETIC_ANCHOR)], 133, **{"publication-date": {"year": None}})
        self.assertEqual({"year": None, "month": None, "day": None},
                         project(afx.works(self.h, [afx.group([absent])])).document["group"][0]["work-summary"][0]["publication-date"])


class ProjectionRefusals(Guarded):
    def setUp(self):
        super().setUp()
        self.h = afx.holder(2)

    def refuses(self, document, fragment, **kwargs):
        with self.assertRaises(proj.ProjectionRefusal) as caught:
            project(document, record_holder=kwargs.pop("record_holder", self.h), **kwargs)
        self.assertTrue(any(fragment in reason for reason in caught.exception.reasons), caught.exception.reasons)

    def one(self, ids, **summary_kwargs):
        return afx.works(self.h, [afx.group([afx.summary(self.h, ids, 1, **summary_kwargs)])])

    def test_synthetic_a_real_doi_under_the_reserved_prefix_refuses(self):
        self.refuses(self.one([afx.ext(afx.SYNTHETIC_ANCHOR), afx.ext(proj.RESERVED_PREFIX + "r1.1")]), "reserved redaction prefix")
        self.refuses(self.one([afx.ext(afx.SYNTHETIC_ANCHOR), afx.ext(proj.MALFORMED_PREFIX + "r1-1")]), "reserved redaction prefix")
        self.refuses(self.one([afx.ext(afx.SYNTHETIC_ANCHOR)]), "anchor DOI uses the reserved", anchors={proj.RESERVED_PREFIX + "x"})
        dropped = afx.works(self.h, [afx.group([afx.summary(self.h, [afx.ext(proj.RESERVED_PREFIX + "r9.9")], 2)])])
        self.refuses(dropped, "reserved redaction prefix")  # checked over the whole body, not only kept groups

    def test_synthetic_a_sentinel_collision_refuses(self):
        body = self.one([afx.ext(afx.SYNTHETIC_ANCHOR)])
        self.refuses(body, "equals a cohort iD", cohort_ids=[proj.SENTINEL])
        self.refuses(body, "equals a tracked-sample iD", tracked_ids=[proj.SENTINEL])
        sentinel_body = afx.works(proj.SENTINEL, [])
        self.refuses(sentinel_body, "equals the holder iD", record_holder=proj.SENTINEL)

    def test_the_real_cohort_and_tracked_samples_do_not_collide_with_the_sentinel(self):
        tracked = proj.tracked_sample_ids(support.REPO_ROOT)
        self.assertTrue(set(afx.selection().tracked_sample_ids) <= tracked, "<no values>")
        self.assertTrue([] == proj.sentinel_problems(afx.selection().members, tracked), "a sentinel problem <no values>")

    def test_synthetic_an_id_echo_mismatch_refuses(self):
        self.refuses(afx.works(afx.holder(4), []), "iD echo")

    def test_synthetic_a_non_public_visibility_refuses(self):
        self.refuses(self.one([afx.ext(afx.SYNTHETIC_ANCHOR)], visibility="limited"), "not public")

    def test_synthetic_a_type_anomaly_refuses(self):
        body = self.one([afx.ext(afx.SYNTHETIC_ANCHOR)])
        body["group"][0]["work-summary"][0]["created-date"] = {"value": "1559917017189"}
        self.refuses(body, "not an integer")
        body = self.one([afx.ext(afx.SYNTHETIC_ANCHOR)])
        body["last-modified-date"] = {"value": True}
        self.refuses(body, "not an integer")
        body = self.one([afx.ext(afx.SYNTHETIC_ANCHOR)])
        body["group"][0]["work-summary"][0]["put-code"] = "1"
        self.refuses(body, "put-code")
        body = self.one([afx.ext(afx.SYNTHETIC_ANCHOR)], source=afx.other_person_source(self.h, afx.holder(3)))
        body["group"][0]["work-summary"][0]["source"]["source-orcid"]["path"] = "SYNTHETIC-not-an-id"
        self.refuses(body, "no iD-shaped path")

    def test_the_cli_refuses_without_a_batch_and_never_writes_into_the_cache(self):
        ws = afx.Workspace()
        self.addCleanup(ws.close)
        err = io.StringIO()
        with contextlib.redirect_stderr(err):
            self.assertEqual(proj.EXIT_REFUSED, proj.main(["--out", "datasets/cache/x"], repo_root=ws.root))
            self.assertEqual(proj.EXIT_REFUSED, proj.main(["--out", str(ws.root / "out")], repo_root=ws.root))
        self.assertTrue("never written into the ignored cache" in err.getvalue(), "<no values>")
        self.assertTrue("the batch record is missing" in err.getvalue(), "<no values>")
        self.assertFalse((ws.root / "out").exists())


class EndToEnd(Guarded):
    def test_the_tracked_cap_equals_the_manifest_sample_bound(self):
        self.assertEqual(support.real_manifest()["sample_limits"]["max_bytes_per_sample_file"], proj.MAX_TRACKED_BYTES)

    def captured_workspace(self, anchors):
        ws = afx.Workspace(issued=True)
        self.addCleanup(ws.close)

        def answer(requested):
            return fx.FakeResponse(200, afx.encode(afx.works(requested, [
                afx.group([afx.summary(requested, [afx.ext(anchors[0])], 7001)]),
                afx.group([afx.summary(requested, [afx.ext("10.5555/synthetic.private.work")], 7002, title="SYNTHETIC-PRIVATE")]),
            ])))

        clock = fx.FakeClock()
        transport = fx.FakeTransport(answers=[answer] * 12, clock=clock)
        code, _out, _err, _factory = afx.run_capture(ws, transport, clock=clock)
        self.assertTrue(code == cap.EXIT_OK, "the stub capture did not exit 0 <no values>")
        return ws

    def test_a_projection_over_the_tracked_cap_is_excluded_and_counted(self):
        ws = self.captured_workspace(sorted(afx.selection().anchors))
        out_dir = ws.root / "projection-out"
        with mock.patch.object(proj, "MAX_TRACKED_BYTES", 10), contextlib.redirect_stderr(io.StringIO()):
            self.assertTrue(proj.main(["--out", str(out_dir)], repo_root=ws.root) == proj.EXIT_OK, "the projection did not exit 0 <no values>")
        sidecar = json.loads((out_dir / "projection.sidecar.json").read_text(encoding="utf-8"))
        self.assertTrue(all(r["trackedCapExcluded"] for r in sidecar["records"]))
        self.assertEqual(["projection.sidecar.json"], sorted(path.name for path in out_dir.iterdir()))

    def test_stub_capture_then_projection_keeps_only_the_anchor_claims(self):
        """Temporary workspace only: a stub transport answers SYNTHETIC bodies that list one real anchor DOI each."""
        anchors = sorted(afx.selection().anchors)
        ws = self.captured_workspace(anchors)
        out_dir = ws.root / "projection-out"
        with contextlib.redirect_stderr(io.StringIO()):
            self.assertTrue(proj.main(["--out", str(out_dir)], repo_root=ws.root) == proj.EXIT_OK, "the projection did not exit 0 <no values>")
        sidecar = json.loads((out_dir / "projection.sidecar.json").read_text(encoding="utf-8"))
        self.assertEqual(proj.RULE_VERSION, sidecar["ruleVersion"])
        self.assertEqual((proj.RESERVED_PREFIX, proj.SENTINEL, FROZEN, 29), (sidecar["reservedPrefix"], sidecar["sentinel"], sidecar["cohortSha256"], sidecar["anchorDoiCount"]))
        self.assertEqual(list(range(1, 13)), [r["recordOrdinal"] for r in sidecar["records"]])
        self.assertTrue(all(r["nonAnchorGroupCount"] == 1 and r["keptGroupCount"] == 1 for r in sidecar["records"]))
        self.assertTrue(all(r["trackedCapExcluded"] is False for r in sidecar["records"]))
        self.assertTrue(all(r["retrievalDateUtc"] == "2026-11-05" for r in sidecar["records"]))
        for k in range(1, 13):
            text = (out_dir / f"record-{k:02d}.projection.json").read_text(encoding="utf-8")
            self.assertTrue(anchors[0] in text, f"record {k}: the anchor DOI is missing <no values>")
            self.assertFalse("SYNTHETIC-PRIVATE" in text, f"record {k}: a dropped title survived <no values>")
            self.assertFalse("synthetic.private.work" in text, f"record {k}: a non-anchor DOI survived <no values>")
            projected = json.loads(text)
            self.assertTrue([1] == [s["put-code"] for g in projected["group"] for s in g["work-summary"]], f"record {k}: put-codes <no values>")


if __name__ == "__main__":
    unittest.main()
