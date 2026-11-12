"""Work order 5A-DSE-A2-B2P (human order record 358 section B): batch b2's DRAFT and its issuance package.

b2 is registered DRAFT for a proposed UTC issuance date with b1's reviewed scope and bounds; the builder
(datasets/scripts/build_openalex_venue_year_issuance.py) re-derives its identity for the actual UTC issuance date (D12 BD-3)
and prepares the issuance change with placeholders for b2's own authority (D12 BD-1). These tests hold while b2 is the
reviewed DRAFT, after the reviewed issuance change, after the reviewed source-pin confirmation change that follows its
completed Stage R, and after the reviewed close-out change that records both completed stages and the published outputs
(openalex_venue_year_states.b2_classify accepts exactly those four). Work order 5A-DSE-B2-PIN retargeted the assertions the
observed lifecycle retired (DRAFT reviewed, ISSUED, Stage R completed, pin CONFIRMED) to temporary roots, so no test depends on
the date or on how far the tracked batch has progressed; work order 5A-DSE-B2-REGISTER added the EXECUTED close-out (Stage F
completed, finalizer published) and its record rules (B2CloseOutTests).

Offline: no test reads the ignored cache or opens a network connection, and nothing is written into the repository (every
written copy lives in a temporary directory). The stand-in issuance records are test fixtures that authorize nothing.
"""
from __future__ import annotations

import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import io
import json
import tempfile
import unittest
from pathlib import Path
from unittest import mock

import dataset_test_support as support
import openalex_venue_year_states as states
import test_openalex_venue_year as base

import validate_manifest as vm  # noqa: E402
import capture_openalex_venue_year as cap  # noqa: E402
import build_openalex_venue_year_issuance as builder  # noqa: E402

REPO_ROOT = support.REPO_ROOT
LATER_DATES = ("2026-11-11", "2026-12-31", "2027-01-15")  # each before the stand-in retention date 2027-01-31
B1_RECORD_PATH = "docs/agent-runs/phase-05/phase-5a/206-human-order-u4-a2-exec-r-issued.txt"
# Work order 5A-DSE-B2-PIN (human order record 521 section 1): the human's written b2 pin confirmation, as the orchestrator stored it.
B2_CONFIRMATION_PATH = "docs/agent-runs/phase-05/phase-5a/522-b2-pin-confirmation.json"
B2_CONFIRMATION_SHA256 = "3a708aa98e7b05247df8184aea3aab9353a52714a17824c95506e303ec43c4d6"
B2_PINNED = ["S4210231368"]


def record_tuple(record) -> tuple:
    return base.record_tuple(record)


def by_id(result) -> dict:
    return {record.batch_id: record_tuple(record) for record in result.venue_year_readiness}


def section(text: str, start_marker: str, end_marker: str, include_end_line: bool) -> str:
    start = text.index(start_marker)
    end = text.index(end_marker, start)
    return text[start:text.index("\n", end + 1) + 1] if include_end_line else text[start:end + 1]


def b2_entry(doc: dict, batch_id: str) -> dict:
    return next(b for b in doc["api_capture_batches"] if b.get("id") == batch_id)


def b1_issuance() -> dict:
    return dict(base.entry(support.real_manifest())["issuance"]["human_order"])


def b1_executed_record() -> tuple:
    return base.EXPECTED_RECORD["EXECUTED"] + (states.REPORT_BLOCKER_KINDS["EXECUTED"],)


class TrackedB2Tests(unittest.TestCase):
    def test_the_proposed_identity_is_batch_identity_of_the_proposed_date_and_batch_two(self):
        expected = {"order_id": states.B2_PROPOSED_ORDER_ID, "batch_id": states.B2_PROPOSED_BATCH_ID,
                    "order_path": states.B2_PROPOSED_ORDER_PATH, "cache_dir": states.B2_PROPOSED_CACHE_DIR}
        self.assertEqual(expected, cap.batch_identity("2026-11-10", 2))
        self.assertEqual(expected, builder.PROPOSED)
        self.assertEqual((states.B2_PROPOSED_DATE, 2), (builder.PROPOSED_DATE, builder.BATCH_NUMBER))
        self.assertEqual((states.B2_DRAFT_ORDER_SHA256, states.B2_DRAFT_SECTION_SHA256, states.B2_DRAFT_LICENSES_SECTION_SHA256),
                         (builder.DRAFT_ORDER_SHA256, builder.DRAFT_SECTION_SHA256, builder.DRAFT_LICENSES_SECTION_SHA256))
        self.assertEqual(states.B2_TOKENS, builder.TOKENS)

    def test_the_tracked_b2_is_the_reviewed_draft_or_its_issuance(self):
        state = states.b2_tracked()
        self.assertIn(state.state, ("DRAFT", "ISSUED", "CONFIRMED", "EXECUTED"))
        identity = cap.batch_identity(state.issuance_date, 2)
        self.assertEqual((identity["batch_id"], identity["order_path"]), (state.batch_id, state.order_path))
        if state.state == "DRAFT":
            self.assertEqual(states.B2_PROPOSED_BATCH_ID, state.batch_id)
        else:
            self.assertGreaterEqual(state.issuance_date, states.B2_PROPOSED_DATE)
            self.assertFalse((REPO_ROOT / states.B2_PROPOSED_ORDER_PATH).exists() and state.issuance_date != states.B2_PROPOSED_DATE)
        if state.state in ("CONFIRMED", "EXECUTED"):
            # Work order 5A-DSE-B2-PIN: the human's written confirmation (human order record 521 section 1), exactly.
            self.assertEqual((B2_CONFIRMATION_PATH, B2_CONFIRMATION_SHA256, B2_PINNED),
                             (state.values["confirmation_path"], state.values["confirmation_sha256"], state.values["pinned_source_ids"]))

    def test_the_tracked_confirmed_b2_is_the_reviewed_confirmation_change_reproduced(self):
        """Work order 5A-DSE-B2-PIN: once CONFIRMED, the tracked order and manifest are byte for byte the reviewed issuance change
        filled with b2's own record, executor and retention date, followed by the reviewed pin confirmation change with the
        human's confirmation record; the human's file names this batch, the pinned IDs and confirmed_by human. Work order
        5A-DSE-B2-REGISTER: once EXECUTED, the same, followed by the reviewed close-out change (the order unchanged by it)."""
        state = states.b2_tracked()
        if state.state not in ("CONFIRMED", "EXECUTED"):
            self.skipTest(f"the tracked b2 is {state.state}")
        issuance = dict(record_path=state.values["record_path"], record=(REPO_ROOT / state.values["record_path"]).read_bytes(),
                        executor=state.values["executor"], retention_until=state.values["retention_until"], state=state)
        _path, issued_order, _manifest, _licenses, _files = states.b2_issued_files(state.issuance_date, **issuance)
        confirmation = (REPO_ROOT / B2_CONFIRMATION_PATH).read_bytes()
        build = states.b2_executed_files if state.state == "EXECUTED" else states.b2_confirmed_files
        order_path, order, manifest, _licenses, _files = build(state.issuance_date, B2_CONFIRMATION_PATH, confirmation, B2_PINNED,
                                                               **issuance)
        self.assertEqual(state.order_path, order_path)
        self.assertEqual(((REPO_ROOT / order_path).read_bytes(), support.manifest_text()), (order, manifest))
        self.assertNotEqual(issued_order, order)
        self.assertEqual(B2_CONFIRMATION_SHA256, states.sha(confirmation))
        document = json.loads(confirmation)
        self.assertEqual((cap.CONFIRMATION_SCHEMA, state.batch_id, B2_PINNED, "human"),
                         (document["schema"], document["batch_id"], document["pinned_source_ids"], document["confirmed_by"]))

    def test_the_validator_reports_b1_consumed_and_b2_in_its_state(self):
        result = vm.validate_document(support.real_manifest())
        self.assertTrue(result.structural_pass, [str(i) for i in result.issues])
        self.assertEqual(vm.EXIT_READINESS_BLOCKED, result.exit_code)
        state = states.b2_tracked()
        self.assertEqual([states.B1_BATCH_ID, state.batch_id], [r.batch_id for r in result.venue_year_readiness])
        self.assertEqual({states.B1_BATCH_ID: b1_executed_record(), state.batch_id: states.B2_RECORD[state.state]}, by_id(result))
        stream = io.StringIO()
        vm.report(result, stream)
        self.assertIn(states.REPORT_ENTRY_LINE["EXECUTED"] + "\n" + "    - CONSUMED ", stream.getvalue())
        self.assertIn(states.b2_report_entry_line(state.state, state.batch_id) + "\n", stream.getvalue())

    def test_the_draft_cites_no_authority_and_sets_nothing_the_human_sets(self):
        """D12 BD-1: in the DRAFT, b2's issuance and documentation ruling are absent (the issuance change supplies them, from
        placeholders, as b2's own); the executor and the retention date are the human's."""
        state = states.b2_tracked()
        doc = vm.load_yaml_strict(state.draft_manifest)
        entry = b2_entry(doc, states.B2_PROPOSED_BATCH_ID)
        order = vm.load_yaml_strict(state.draft_order.decode("utf-8"))
        self.assertEqual("DRAFT", entry["batch_state"])
        self.assertNotIn("issuance", entry)
        self.assertNotIn("issuance", order)
        self.assertEqual(("OPEN", None), (entry["open_documentation_items"]["items_state"], entry["open_documentation_items"].get("resolution")))
        self.assertEqual(("OPEN", None), (order["open_documentation_items"]["status"], order["open_documentation_items"].get("resolution")))
        self.assertEqual((vm.OVY_UNSET, vm.OVY_UNSET), (entry["retention"]["until"], order["retention"]["until"]))
        self.assertEqual(vm.OVY_EXECUTOR_NOT_CHOSEN, order["executor"])
        self.assertNotIn(B1_RECORD_PATH, state.draft_order.decode("utf-8"))
        self.assertNotIn(b1_issuance()["sha256"], state.draft_manifest[state.draft_manifest.index(builder.SECTION_START):])

    def test_scope_and_bounds_are_b1s_reviewed_ones(self):
        """Work order item 2: the b2 entry and order equal b1's reviewed DRAFT entry and order in every field but the identity
        (and, in the order, the one not_authorized wording "another batch" for "a second batch")."""
        state = states.b2_tracked()
        b1_order, b1_manifest = states.draft_files()
        b1 = base.entry(vm.load_yaml_strict(b1_manifest))
        b2 = b2_entry(vm.load_yaml_strict(state.draft_manifest), states.B2_PROPOSED_BATCH_ID)
        identity = {"id", "order_id", "order", "cache_dir"}
        self.assertEqual(set(b1), set(b2))
        self.assertEqual({k: v for k, v in b1.items() if k not in identity}, {k: v for k, v in b2.items() if k not in identity})
        self.assertEqual(b1["order"]["path"].replace(states.B1_ORDER_ID, states.B2_PROPOSED_ORDER_ID), b2["order"]["path"])
        orders = []
        for text in (b1_order.decode("utf-8"), state.draft_order.decode("utf-8")):
            orders.append("".join(line for line in text.splitlines(keepends=True) if not line.startswith("#")))
        expected = (orders[0].replace(states.B1_BATCH_ID, states.B2_PROPOSED_BATCH_ID).replace(states.B1_ORDER_ID, states.B2_PROPOSED_ORDER_ID)
                    .replace('"a retry, a resume, a cap increase or a second batch"', '"a retry, a resume, a cap increase or another batch"'))
        self.assertEqual(expected, orders[1])

    def test_the_capture_refuses_the_tracked_b2_before_building_a_transport(self):
        """DRAFT: both stages refused on the state, before any file but the manifest is read. ISSUED: Stage F refused for
        PIN_NOT_CONFIRMED only. CONFIRMED: Stage R refused as consumed. EXECUTED (work order 5A-DSE-B2-REGISTER): both stages
        refused on the state, before any file but the manifest is read. A stage the tracked state leaves open is not run here,
        because its gate would read the private export in the ignored cache, which no test reads; the ignored cache is not
        inspected either (work order 5A-DSE-B2-PIN: whether b2's directory exists depends on how far the batch has run, so the
        no-premature-Stage-F guarantee is shown on temporary roots, in B2PackageTests)."""
        state = states.b2_tracked()
        gate = base.GateTests()
        stage_r = ["--stage-r", "--execute", "--batch-id", state.batch_id]
        stage_f = ["--stage-f", "--execute", "--batch-id", state.batch_id, "--confirmation", "x.json"]
        expected = {"DRAFT": "batch_state is DRAFT", "ISSUED": "validator executability blockers for stage F: ['PIN_NOT_CONFIRMED']",
                    "CONFIRMED": "Stage R is consumed: the manifest records the source pin as CONFIRMED",
                    "EXECUTED": "batch_state is EXECUTED"}
        refused = {"DRAFT": [stage_r, stage_f], "ISSUED": [stage_f], "CONFIRMED": [stage_r], "EXECUTED": [stage_r, stage_f]}
        for argv in refused[state.state]:
            with self.subTest(argv=argv[0]):
                code, err, calls = gate.run_main(argv)
                self.assertEqual((cap.EXIT_REFUSED, 0), (code, calls))
                self.assertIn(expected[state.state], err)


class B2PackageTests(unittest.TestCase):
    def test_the_builder_reproduces_the_reviewed_templates_at_the_proposed_date(self):
        state = states.b2_tracked()
        templates = builder.build(state.draft_order.decode("utf-8"), state.draft_manifest, state.draft_licenses, states.B2_PROPOSED_DATE)
        manifest_section = section(templates["manifest"], builder.SECTION_START, builder.SECTION_END_PREFIX, True)
        licenses_section = section(templates["licenses"], builder.LICENSES_PAIRS[0][1], builder.LICENSES_END, False)
        self.assertEqual(states.B2_ORDER_TEMPLATE_SHA256, states.sha(templates["order"].encode("utf-8")))
        self.assertEqual(states.B2_SECTION_TEMPLATE_SHA256, states.sha(manifest_section.encode("utf-8")))
        self.assertEqual(states.B2_LICENSES_TEMPLATE_SECTION_SHA256, states.sha(licenses_section.encode("utf-8")))
        counts = {name: [text.count(token) for token in states.B2_TOKENS]
                  for name, text in (("order", templates["order"]), ("section", manifest_section), ("licenses", templates["licenses"]))}
        self.assertEqual({"order": [2, 2, 0, 1, 1], "section": [2, 2, 1, 0, 1], "licenses": [0, 0, 0, 0, 0]}, counts)
        # Outside b2's own sections, the manifest and LICENSES.md are unchanged.
        draft_section = section(state.draft_manifest, builder.SECTION_START, builder.SECTION_END_PREFIX, True)
        self.assertEqual(state.draft_manifest.replace(draft_section, ""), templates["manifest"].replace(manifest_section, ""))
        draft_licenses = section(state.draft_licenses, builder.LICENSES_START, builder.LICENSES_END, False)
        self.assertEqual(state.draft_licenses.replace(draft_licenses, ""), templates["licenses"].replace(licenses_section, ""))

    def test_the_issued_copy_validates_for_the_proposed_and_later_dates(self):
        """The filled issuance change, re-derived for each issuance date: no issue; b2 ISSUED with Stage R clear and Stage F
        blocked by PIN_NOT_CONFIRMED only; b1 unchanged; no proposed identity left; b2_classify returns that state."""
        for date in (states.B2_PROPOSED_DATE,) + LATER_DATES:
            with self.subTest(date=date):
                identity = cap.batch_identity(date, 2)
                order_path, order, manifest, licenses, files = states.b2_issued_files(date)
                self.assertEqual(identity["order_path"], order_path)
                result = states.validate_copy(manifest, files)
                self.assertEqual([], [str(i) for i in result.issues])
                self.assertEqual({states.B1_BATCH_ID: b1_executed_record(), identity["batch_id"]: states.B2_RECORD["ISSUED"]},
                                 by_id(result))
                stream = io.StringIO()
                vm.report(result, stream)
                self.assertIn(states.b2_report_entry_line("ISSUED", identity["batch_id"]) + "\n", stream.getvalue())
                entry = b2_entry(vm.load_yaml_strict(manifest), identity["batch_id"])
                self.assertEqual((identity["order_id"], identity["cache_dir"], states.sha(order)),
                                 (entry["order_id"], entry["cache_dir"], entry["order"]["sha256"]))
                parsed = vm.load_yaml_strict(order.decode("utf-8"))
                self.assertEqual((identity["order_id"], identity["batch_id"], identity["cache_dir"], "ISSUED", "orchestrator", "2027-01-31"),
                                 (parsed["order_id"], parsed["batch_id"], parsed["destination"], parsed["order_status"],
                                  parsed["executor"], parsed["retention"]["until"]))
                stand_in = {"path": states.B2_STAND_IN_RECORD_PATH, "sha256": states.sha(states.B2_STAND_IN_RECORD)}
                self.assertEqual([stand_in] * 4, [entry["issuance"]["human_order"], entry["open_documentation_items"]["resolution"],
                                                  parsed["issuance"]["human_order"], parsed["open_documentation_items"]["resolution"]])
                if date != states.B2_PROPOSED_DATE:
                    for text in (order.decode("utf-8"), manifest, licenses):
                        self.assertNotIn(states.B2_PROPOSED_ORDER_ID, text)
                classified = states.b2_classify(manifest, licenses, lambda path: files.get(path, states._repo_bytes(path)),
                                                lambda path: states.sha(files[path]) if path in files else None)
                self.assertEqual(("ISSUED", date, identity["batch_id"]), (classified.state, classified.issuance_date, classified.batch_id))
                self.assertEqual(states.B2_DRAFT_ORDER_SHA256, states.sha(classified.draft_order))

    def test_the_capture_on_the_issued_copy_refuses_stage_f_and_passes_every_stage_r_validator_gate(self):
        """As for b1's package: Stage F refused for PIN_NOT_CONFIRMED only; Stage R passes the validator, state, binding, pin and
        policy checks and stops at the private export (a non-matching stand-in here). No transport is built, nothing is written."""
        gate = base.GateTests()
        date = LATER_DATES[0]
        batch_id = cap.batch_identity(date, 2)["batch_id"]
        _path, _order, manifest, _licenses, files = states.b2_issued_files(date)
        with tempfile.TemporaryDirectory() as tmp:
            root = gate.copy_root(tmp, manifest, export=b"<dblp></dblp>", files=files)
            code, err, calls = gate.run_main(["--stage-f", "--execute", "--batch-id", batch_id, "--confirmation", "x.json"], root, files)
            self.assertEqual((cap.EXIT_REFUSED, 0), (code, calls))
            self.assertIn("validator executability blockers for stage F: ['PIN_NOT_CONFIRMED']", err)
            code, err, calls = gate.run_main(["--stage-r", "--execute", "--batch-id", batch_id], root, files)
            self.assertEqual((cap.EXIT_REFUSED, 0), (code, calls))
            self.assertIn("the private DBLP export does not match its pinned sha256", err)
            self.assertFalse((root / cap.cache_dir_for(batch_id)).exists())

    def test_the_confirmed_copy_validates_and_the_capture_refuses_stage_r_as_consumed(self):
        """Work order 5A-DSE-B2-PIN, on temporary roots: the reviewed pin confirmation change of the ISSUED copy validates with no
        issue, b2 still ISSUED with Stage R NOT_EXECUTABLE (consumed) and Stage F NO_VALIDATOR_BLOCKER; the capture refuses
        Stage R as consumed and lets Stage F through every validator, state and binding gate to the private export (a
        non-matching stand-in here). The ISSUED copy refuses Stage F before that. No transport is built, nothing is written."""
        gate = base.GateTests()
        for date in (states.B2_PROPOSED_DATE,) + LATER_DATES:
            with self.subTest(date=date):
                identity = cap.batch_identity(date, 2)
                _ipath, issued_order, issued_manifest, _l, _f = states.b2_issued_files(date)
                order_path, order, manifest, licenses, files = states.b2_confirmed_files(date)
                result = states.validate_copy(manifest, files)
                self.assertEqual([], [str(i) for i in result.issues])
                self.assertEqual({states.B1_BATCH_ID: b1_executed_record(), identity["batch_id"]: states.B2_RECORD["CONFIRMED"]},
                                 by_id(result))
                stream = io.StringIO()
                vm.report(result, stream)
                self.assertIn(states.b2_report_entry_line("CONFIRMED", identity["batch_id"]) + "\n", stream.getvalue())
                entry = b2_entry(vm.load_yaml_strict(manifest), identity["batch_id"])
                stand_in = {"path": states.B2_STAND_IN_CONFIRMATION_PATH, "sha256": states.sha(states.B2_STAND_IN_CONFIRMATION)}
                self.assertEqual({"state": "CONFIRMED", "candidates": ["S4210231368"], "pinned_source_ids": ["S4210231368"],
                                  "confirmation": stand_in}, entry["source_pin"])
                self.assertEqual(("ISSUED", states.sha(order)), (entry["batch_state"], entry["order"]["sha256"]))
                parsed = vm.load_yaml_strict(order.decode("utf-8"))
                self.assertEqual(("ISSUED", "CONFIRMED"), (parsed["order_status"], parsed["source_pin"]["state"]))
                # The order changes in its pin state line only.
                self.assertEqual([("  state: PIN_NOT_CONFIRMED", "  state: CONFIRMED")],
                                 [(a, b) for a, b in zip(issued_order.decode("utf-8").splitlines(), order.decode("utf-8").splitlines()) if a != b])
                classified = states.b2_classify(manifest, licenses, lambda path: files.get(path, states._repo_bytes(path)),
                                                lambda path: states.sha(files[path]) if path in files else None)
                self.assertEqual(("CONFIRMED", date, identity["batch_id"]), (classified.state, classified.issuance_date, classified.batch_id))
                with tempfile.TemporaryDirectory() as tmp:
                    root = gate.copy_root(tmp, manifest, export=b"<dblp></dblp>", files=files)
                    code, err, calls = gate.run_main(["--stage-r", "--execute", "--batch-id", identity["batch_id"]], root, files)
                    self.assertEqual((cap.EXIT_REFUSED, 0), (code, calls))
                    self.assertIn("Stage R is consumed: the manifest records the source pin as CONFIRMED", err)
                    code, err, calls = gate.run_main(["--stage-f", "--execute", "--batch-id", identity["batch_id"], "--confirmation", "x.json"],
                                                     root, files)
                    self.assertEqual((cap.EXIT_REFUSED, 0), (code, calls))
                    self.assertIn("the private DBLP export does not match its pinned sha256", err)
                    self.assertFalse((root / identity["cache_dir"]).exists())

    def test_classify_refuses_a_pin_confirmation_other_than_the_reviewed_change(self):
        date = LATER_DATES[0]
        order_path, order, manifest, licenses, files = states.b2_confirmed_files(date)
        text = order.decode("utf-8")
        record = (lambda path: states.sha(files[path]) if path in files else None)

        def reader(served):
            return lambda path: served.get(path, states._repo_bytes(path))

        cases = {
            "the order still PIN_NOT_CONFIRMED":
                (manifest, dict(files, **{order_path: text.replace("  state: CONFIRMED\n", "  state: PIN_NOT_CONFIRMED\n").encode("utf-8")})),
            "the manifest pinning the ISSUED order": (manifest.replace(states.sha(order), states.sha(states.b2_issued_files(date)[1])), files),
            "the candidates changed with the pin": (manifest.replace("      candidates: [S4210231368]\n      pinned_source_ids:",
                                                                    "      candidates: [S4210231368, S4306418357]\n      pinned_source_ids:"), files),
            "the ISSUED comment kept": (manifest.replace("Stage R ran once and completed", "Stage R ran once"), files),
            "the order with another change":
                (manifest, dict(files, **{order_path: text.replace("executor: orchestrator\n", "executor: human\n").encode("utf-8")})),
        }
        for name, (case_manifest, served) in cases.items():
            with self.subTest(case=name):
                with self.assertRaises(states.StateError):
                    states.b2_classify(case_manifest, licenses, reader(served), record)
        with self.subTest(case="the confirmation record absent"):
            with self.assertRaises(states.StateError):
                states.b2_classify(manifest, licenses, reader(files),
                                   lambda path: None if path == states.B2_STAND_IN_CONFIRMATION_PATH else record(path))
        self.assertEqual("CONFIRMED", states.b2_classify(manifest, licenses, reader(files), record).state)

    def test_classify_refuses_anything_else(self):
        state = states.b2_tracked()
        date = LATER_DATES[0]
        order_path, order, manifest, licenses, files = states.b2_issued_files(date)
        text = order.decode("utf-8")
        draft_section = section(state.draft_manifest, builder.SECTION_START, builder.SECTION_END_PREFIX, True)
        issued_section = section(manifest, builder.SECTION_START, builder.SECTION_END_PREFIX, True)

        def reader(served):
            return lambda path: served.get(path, states._repo_bytes(path) if path != states.B2_PROPOSED_ORDER_PATH else served.get(path))

        record = (lambda path: states.sha(files[path]) if path in files else None)
        moved_order = builder.rederive(state.draft_order.decode("utf-8"), date).encode("utf-8")
        cases = {
            "the DRAFT re-derived for another date without issuance":
                (state.draft_manifest.replace(draft_section, builder.rederive(draft_section, date)), state.draft_licenses,
                 {order_path: moved_order}),
            "the DRAFT with one value changed":
                (state.draft_manifest, state.draft_licenses,
                 {states.B2_PROPOSED_ORDER_PATH: state.draft_order.replace(b"  until: NOT_SET_BY_HUMAN\n", b"  until: \"2027-01-31\"\n")}),
            "the ISSUED order naming another executor than its template fill":
                (manifest, licenses, dict(files, **{order_path: text.replace("executor: orchestrator\n", "executor: human\n").encode("utf-8")})),
            "the ISSUED order with a retention date the entry does not hold":
                (manifest, licenses, dict(files, **{order_path: text.replace('  until: "2027-01-31"\n', '  until: "2027-02-01"\n').encode("utf-8")})),
            "the ISSUED section pinning the DRAFT order":
                (manifest.replace(states.sha(order), states.B2_DRAFT_ORDER_SHA256), licenses, files),
            "the ISSUED section with another comment":
                (manifest.replace(issued_section, issued_section.replace("this batch's own", "its own")), licenses, files),
            "the ISSUED files with the DRAFT LICENSES.md": (manifest, state.draft_licenses, files),
            "the ISSUED section with the order absent": (manifest, licenses, {}),
        }
        for name, (case_manifest, case_licenses, served) in cases.items():
            with self.subTest(case=name):
                with self.assertRaises(states.StateError):
                    states.b2_classify(case_manifest, case_licenses, reader(served), record)
        with self.subTest(case="the issuance record absent"):
            with self.assertRaises(states.StateError):
                states.b2_classify(manifest, licenses, reader(files), lambda path: None)
        self.assertEqual("ISSUED", states.b2_classify(manifest, licenses, reader(files), record).state)


def executed_doc(date: str = LATER_DATES[0]) -> tuple[dict, dict, dict, str]:
    """The EXECUTED b2 copy for the date, parsed: (document, the files overlay() must serve, b2's entry, the order path)."""
    order_path, _order, manifest, _licenses, files = states.b2_executed_files(date)
    doc = vm.load_yaml_strict(manifest)
    return doc, files, b2_entry(doc, cap.batch_identity(date, 2)["batch_id"]), order_path


class B2CloseOutTests(unittest.TestCase):
    """Work order 5A-DSE-B2-REGISTER (human order record 521 section 3; record 502 section 2): b2's close-out records both
    completed stages and the finalizer's published outputs in the validator's COMPLETED execution form, distinct from b1's
    stopped form. On temporary copies only; no test reads the ignored cache."""

    def test_the_close_out_change_is_the_reviewed_one(self):
        """The pinned change, and the values it records: the per-UTC-day credits of each stage kept accounted and header-stated
        apart, the GET counts, the confirmed plan, the versions and the published files' counts. b1's record is unchanged."""
        self.assertEqual(states.B2_EXECUTED_CHANGE_SHA256, states.b2_executed_change_sha256())
        _doc, _files, entry, _order_path = executed_doc()
        execution = entry["execution"]
        stage_r, stage_f = execution["stage_r"], execution["stage_f"]
        self.assertEqual(("EXECUTED", "CONSUMED", "COMPLETED", "COMPLETED"),
                         (entry["batch_state"], execution["consumed_state"], stage_r["run_state"], stage_f["run_state"]))
        self.assertEqual([{"utc_date": "2026-11-11", "accounted": 22, "header_stated": 22}], stage_r["credits"])
        self.assertEqual([{"utc_date": "2026-11-11", "accounted": 67, "header_stated": 67}], stage_f["credits"])
        self.assertEqual((4, 67, 0), (stage_r["get_attempts"], stage_f["list_get_attempts"], stage_f["single_get_attempts"]))
        self.assertEqual(22 + 67, sum(item["accounted"] for item in stage_r["credits"] + stage_f["credits"]))
        confirmation = json.loads((REPO_ROOT / B2_CONFIRMATION_PATH).read_bytes())
        self.assertEqual((confirmation["stage_r_report_sha256"], confirmation["stage_f_plan_sha256"]),
                         (stage_r["report"]["sha256"], stage_f["plan_sha256"]))
        publication = stage_f["publication"]
        self.assertEqual(("PUBLISHED", vm.OVY_POLICY_VERSION, "openalex-venue-year-minimize-v1", 5382),
                         (publication["state"], publication["policy_version"], publication["normalizer_version"], publication["distinct_records"]))
        self.assertEqual((5382, 5382, 32761464, 6148027), (publication["minimized"]["lines"], publication["provenance"]["lines"],
                                                           publication["minimized"]["bytes"], publication["provenance"]["bytes"]))
        self.assertEqual(entry["retention"], {"until": "2027-01-31", "deletion": vm.OVY_RETENTION_DELETION})  # the copy's stand-in date
        self.assertEqual(vm.OVY_COMPLETED_NOTE, entry["note"])
        b1 = base.entry(_doc)
        self.assertEqual(([{"utc_date": "2026-11-09", "accounted": 0, "header_stated": 10}], "NOT_RUN"),
                         (b1["execution"]["stage_r"]["credits"], b1["execution"]["stage_f"]))

    def test_the_executed_copy_validates_consumed_and_the_capture_refuses_both_stages(self):
        """For the proposed and later dates: no issue; b2 EXECUTED with both stages NOT_EXECUTABLE (CONSUMED only); b1 as before;
        b2_classify gives EXECUTED; the capture refuses both stages on the state with no transport call and nothing written."""
        gate = base.GateTests()
        for date in (states.B2_PROPOSED_DATE,) + LATER_DATES:
            with self.subTest(date=date):
                identity = cap.batch_identity(date, 2)
                order_path, order, manifest, licenses, files = states.b2_executed_files(date)
                _cpath, confirmed_order, _cm, _cl, _cf = states.b2_confirmed_files(
                    date, confirmation=states.b2_stand_in_completed_confirmation(identity["batch_id"]))
                self.assertEqual(confirmed_order, order)  # the close-out does not change the order
                result = states.validate_copy(manifest, files)
                self.assertEqual([], [str(i) for i in result.issues])
                self.assertEqual({states.B1_BATCH_ID: b1_executed_record(), identity["batch_id"]: states.B2_RECORD["EXECUTED"]},
                                 by_id(result))
                stream = io.StringIO()
                vm.report(result, stream)
                self.assertIn(states.b2_report_entry_line("EXECUTED", identity["batch_id"]) + "\n    - CONSUMED " + identity["batch_id"]
                              + ": batch_state is EXECUTED and the execution is CONSUMED: Stage R and Stage F each ran once and completed",
                              stream.getvalue())
                self.assertIn(states.REPORT_ENTRY_LINE["EXECUTED"] + "\n    - CONSUMED " + states.B1_BATCH_ID
                              + ": batch_state is EXECUTED and the execution is CONSUMED: Stage R ran once and stopped", stream.getvalue())
                self.assertEqual(("ISSUED", "CONFIRMED"), (vm.load_yaml_strict(order.decode("utf-8"))["order_status"],
                                                           vm.load_yaml_strict(order.decode("utf-8"))["source_pin"]["state"]))
                classified = states.b2_classify(manifest, licenses, lambda path: files.get(path, states._repo_bytes(path)),
                                                lambda path: states.sha(files[path]) if path in files else None)
                self.assertEqual(("EXECUTED", date, identity["batch_id"]), (classified.state, classified.issuance_date, classified.batch_id))
                with tempfile.TemporaryDirectory() as tmp:
                    root = gate.copy_root(tmp, manifest, export=b"<dblp></dblp>", files=files)
                    for argv in (["--stage-r", "--execute", "--batch-id", identity["batch_id"]],
                                 ["--stage-f", "--execute", "--batch-id", identity["batch_id"], "--confirmation", "x.json"]):
                        code, err, calls = gate.run_main(argv, root, files)
                        self.assertEqual((cap.EXIT_REFUSED, 0), (code, calls))
                        self.assertIn("batch_state is EXECUTED", err)
                    self.assertFalse((root / identity["cache_dir"]).exists())

    def test_completed_record_rules(self):
        """Each mutation of the EXECUTED copy is a structural failure with the named code; b1's stopped form is not affected."""
        batch_id = cap.batch_identity(LATER_DATES[0], 2)["batch_id"]
        cache = cap.batch_identity(LATER_DATES[0], 2)["cache_dir"]

        def stage(name):
            return lambda b: b["execution"][name]

        def setter(get, key, value):
            return lambda b: get(b).__setitem__(key, value)

        sr, sf = stage("stage_r"), stage("stage_f")
        pub = lambda b: b["execution"]["stage_f"]["publication"]  # noqa: E731
        day = {"utc_date": "2026-11-11", "accounted": 67, "header_stated": 67}
        bad, unknown = "OPENALEX_VENUE_YEAR_BAD_EXECUTION", "OPENALEX_VENUE_YEAR_UNKNOWN_KEY"
        cases = [
            (setter(sr, "run_state", "STOPPED"), bad),
            (setter(sf, "run_state", "STOPPED"), bad),
            (setter(sr, "ended_by", "NONE"), unknown),
            (lambda b: sr(b).pop("run_report"), "MISSING_FIELD"),
            (lambda b: sr(b)["run_report"].__setitem__("sha256", "0" * 64), "API_BATCH_HASH_MISMATCH"),
            (setter(sr, "get_attempts", 7), bad),
            (setter(sf, "list_get_attempts", 91), bad),
            (setter(sf, "list_get_attempts", 0), bad),
            (setter(sf, "list_get_attempts", True), bad),
            (setter(sf, "single_get_attempts", 11), bad),
            (setter(sf, "single_get_attempts", -1), bad),
            (setter(sf, "credits", []), bad),
            (setter(sf, "credits", [dict(day, accounted=-1)]), bad),
            (setter(sf, "credits", [dict(day, header_stated=67.0)]), bad),
            (setter(sf, "credits", [dict(day, utc_date="2026-11-12"), day]), bad),
            (setter(sf, "credits", [dict(day, accounted=91)]), bad),  # 22 + 91 = 113 > 112
            (lambda b: sf(b).pop("credits"), "MISSING_FIELD"),
            (setter(sf, "plan_sha256", "X"), "MALFORMED_INTEGRITY"),
            (setter(sf, "plan_sha256", "0" * 64), bad),  # not the confirmed plan
            (lambda b: sr(b)["report"].__setitem__("sha256", "0" * 64), bad),  # not the confirmed Stage R report
            (lambda b: sf(b)["summary"].__setitem__("path", cache + "stage-f/requests.jsonl"), "BAD_PATH"),
            (setter(sf, "extra", 1), unknown),
            (setter(pub, "state", "REFUSED"), bad),
            (setter(pub, "policy_version", "openalex-venue-year-v2"), bad),
            (setter(pub, "normalizer_version", "openalex-venue-year-minimize-v2"), bad),
            (lambda b: pub(b)["batch_record"].__setitem__("path", states.B1_CACHE_DIR + "batch-record.json"), "BAD_PATH"),
            (lambda b: pub(b)["minimized"].__setitem__("path", cache + states.B1_BATCH_ID + ".minimized.jsonl"), "BAD_PATH"),
            (lambda b: pub(b)["provenance"].__setitem__("path", "datasets/cache/derived/x.provenance.jsonl"), "BAD_PATH"),
            (lambda b: pub(b)["minimized"].__setitem__("sha256", "X"), "MALFORMED_INTEGRITY"),
            (lambda b: pub(b)["minimized"].__setitem__("lines", 5381), bad),
            (lambda b: pub(b)["provenance"].__setitem__("bytes", 0), "WRONG_TYPE"),
            (lambda b: pub(b)["minimized"].pop("lines"), "WRONG_TYPE"),
            (setter(pub, "distinct_records", 9001), bad),
            (setter(pub, "membership_sha256", "x"), "MALFORMED_INTEGRITY"),
            (setter(pub, "extra", 1), unknown),
            (setter(pub, "display_name", "x"), "OPENALEX_VENUE_YEAR_NAME_FIELD"),
            (lambda b: b.__setitem__("note", vm.OVY_NOTES["EXECUTED"]), "OPENALEX_VENUE_YEAR_BAD_PROSE"),
            (lambda b: b["execution"].__setitem__("stage_f", "NOT_RUN"), "OPENALEX_VENUE_YEAR_BAD_PROSE"),
            (lambda b: b.__setitem__("source_pin", {"state": "PIN_NOT_CONFIRMED", "candidates": ["S4210231368"]}), bad),
        ]
        for index, (mutate, code) in enumerate(cases):
            with self.subTest(case=index, code=code):
                doc, files, entry, _order_path = executed_doc()
                mutate(entry)
                result = states.validate_copy(doc, files)
                self.assertFalse(result.structural_pass)
                self.assertNotIn("INTERNAL_VALIDATION_ERROR", result.codes)
                self.assertIn(code, result.codes, [str(i) for i in result.issues])
                self.assertTrue(any(b.kind == "STRUCTURAL" for r in result.venue_year_readiness for b in r.blockers))
        # A confirmation that names another batch, other pinned IDs, another Stage R report or another plan is refused.
        for field, value in (("batch_id", states.B1_BATCH_ID), ("pinned_source_ids", ["S4306418357"]),
                             ("stage_r_report_sha256", "0" * 64), ("stage_f_plan_sha256", "0" * 64)):
            with self.subTest(confirmation_field=field):
                doc, files, entry, _order_path = executed_doc()
                document = json.loads(files[states.B2_STAND_IN_CONFIRMATION_PATH])
                document[field] = value
                data = json.dumps(document, sort_keys=True).encode("utf-8")
                files[states.B2_STAND_IN_CONFIRMATION_PATH] = data
                entry["source_pin"]["confirmation"]["sha256"] = states.sha(data)
                result = states.validate_copy(doc, files)
                self.assertIn(bad, result.codes, [str(i) for i in result.issues])
                self.assertTrue(any(f"confirmation's {field}" in i.message for i in result.issues))
        self.assertEqual(batch_id, executed_doc()[2]["id"])

    def test_classify_refuses_a_close_out_other_than_the_reviewed_change(self):
        date = LATER_DATES[0]
        order_path, order, manifest, licenses, files = states.b2_executed_files(date)
        record = (lambda path: states.sha(files[path]) if path in files else None)

        def reader(served):
            return lambda path: served.get(path, states._repo_bytes(path))

        cases = {
            "another credit figure": (manifest.replace("accounted: 67, header_stated: 67", "accounted: 66, header_stated: 67"), files),
            "another published line count": (manifest.replace("bytes: 6148027, lines: 5382", "bytes: 6148027, lines: 5381"), files),
            "the CONFIRMED comment kept": (manifest.replace("Stage F then\n", "Stage R is\n"), files),
            "the completed note replaced by the ISSUED note": (manifest.replace(vm.OVY_COMPLETED_NOTE, vm.OVY_NOTES["ISSUED"]), files),
            "the order changed with the close-out":
                (manifest, dict(files, **{order_path: order.replace(b"executor: orchestrator\n", b"executor: human\n")})),
        }
        for name, (case_manifest, served) in cases.items():
            with self.subTest(case=name):
                with self.assertRaises(states.StateError):
                    states.b2_classify(case_manifest, licenses, reader(served), record)
        with self.subTest(case="the confirmation record absent"):
            with self.assertRaises(states.StateError):
                states.b2_classify(manifest, licenses, reader(files),
                                   lambda path: None if path == states.B2_STAND_IN_CONFIRMATION_PATH else record(path))
        self.assertEqual("EXECUTED", states.b2_classify(manifest, licenses, reader(files), record).state)


class B2AuthorityTests(unittest.TestCase):
    """D12 BD-1 on b2's real entry: b2's issuance and documentation ruling are placeholders filled with b2's own record. The
    validator refuses the filled b2 when either names b1's record 206 (by path or by sha256), and the builder refuses to fill it."""

    def refused(self, manifest: str, files: dict) -> vm.ValidationResult:
        result = states.validate_copy(manifest, files)
        self.assertFalse(result.structural_pass)
        self.assertNotIn("INTERNAL_VALIDATION_ERROR", result.codes)
        self.assertNotIn("OPENALEX_VENUE_YEAR_BINDING", result.codes, [str(i) for i in result.issues])
        self.assertIn("OPENALEX_VENUE_YEAR_AUTHORITY_REUSE", result.codes, [str(i) for i in result.issues])
        self.assertTrue(all(any(b.kind == "STRUCTURAL" for b in r.blockers) for r in result.venue_year_readiness))
        return result

    def test_b2_filled_with_b1s_issuance_record_is_refused(self):
        b1 = b1_issuance()
        self.assertEqual(B1_RECORD_PATH, b1["path"])
        record = (REPO_ROOT / b1["path"]).read_bytes()
        for date in (states.B2_PROPOSED_DATE, LATER_DATES[0]):
            with self.subTest(date=date):
                _path, _order, manifest, _licenses, files = states.b2_issued_files(date, record_path=b1["path"], record=record)
                result = self.refused(manifest, files)
                index = [b.get("id") for b in vm.load_yaml_strict(manifest)["api_capture_batches"]].index(cap.batch_identity(date, 2)["batch_id"])
                paths = {i.path for i in result.issues if i.code == "OPENALEX_VENUE_YEAR_AUTHORITY_REUSE"}
                self.assertEqual({f"api_capture_batches[{index}]", f"api_capture_batches[{index}].order"}, paths)

    def test_b2_naming_b1s_record_as_its_documentation_ruling_only_is_refused(self):
        b1 = b1_issuance()
        own = f"{{path: {states.B2_STAND_IN_RECORD_PATH}, sha256: {states.sha(states.B2_STAND_IN_RECORD)}}}"
        flow = f"{{path: {b1['path']}, sha256: {b1['sha256']}}}"
        order_path, order, manifest, _licenses, files = states.b2_issued_files(LATER_DATES[0])
        text = order.decode("utf-8").replace(f"  resolution: {own}\n", f"  resolution: {flow}\n")
        self.assertNotEqual(order.decode("utf-8"), text)
        issued = section(manifest, builder.SECTION_START, builder.SECTION_END_PREFIX, True)
        ruled = issued.replace(f"      resolution: {own}\n", f"      resolution: {flow}\n").replace(states.sha(order), states.sha(text.encode("utf-8")))
        self.assertNotEqual(issued, ruled)
        self.refused(manifest.replace(issued, ruled), dict(files, **{order_path: text.encode("utf-8")}))

    def test_a_copy_of_b1s_record_under_another_path_is_refused_by_its_sha256(self):
        b1 = b1_issuance()
        record = (REPO_ROOT / b1["path"]).read_bytes()
        copy_path = "docs/agent-runs/test-stub/venue-year-b1-issuance-copy-for-b2.txt"
        _path, _order, manifest, _licenses, files = states.b2_issued_files(LATER_DATES[0], record_path=copy_path, record=record)
        result = self.refused(manifest, files)
        self.assertTrue(all("sha256" in i.message for i in result.issues if i.code == "OPENALEX_VENUE_YEAR_AUTHORITY_REUSE"))

    def test_the_builder_refuses_to_fill_b2_with_another_batchs_authority(self):
        """The builder runs on the DRAFT (it reads the DRAFT order), so its BD-1 check is shown on the DRAFT manifest re-derived
        from whichever b2 state is tracked: there the other batches' authority is b1's record only. Work order 5A-DSE-B2-PIN:
        on the tracked manifest after issuance, b2's own entry no longer carries the proposed id, so authorities_of_others
        also counts b2's own issuance record; the builder cannot run there in any case, its DRAFT order being gone."""
        b1 = b1_issuance()
        record = (REPO_ROOT / b1["path"]).read_bytes()
        state = states.b2_tracked()
        cited = builder.authorities_of_others(state.draft_manifest)
        self.assertEqual({("path", b1["path"]), ("sha256", b1["sha256"])}, cited)
        own = set() if state.state == "DRAFT" else {("path", state.values["record_path"]), ("sha256", state.values["record_sha256"])}
        self.assertEqual(cited | own, builder.authorities_of_others(support.manifest_text()))
        for record_path in (b1["path"], "docs/agent-runs/test-stub/venue-year-b1-issuance-copy-for-b2.txt"):
            with self.subTest(record_path=record_path):
                with self.assertRaisesRegex(builder.Refusal, "D12 BD-1"):
                    states.b2_issued_files(LATER_DATES[0], record_path=record_path, record=record, cited=cited)
        states.b2_issued_files(LATER_DATES[0], cited=cited)  # b2's own record is accepted


class BuilderTests(unittest.TestCase):
    def test_refusals(self):
        state = states.b2_tracked()
        args = (state.draft_order.decode("utf-8"), state.draft_manifest, state.draft_licenses)
        for date in ("2026-11-09", "2026-02-30", "2026-11-1", "20261112", "", None):
            with self.subTest(date=date):
                with self.assertRaises(builder.Refusal):
                    builder.build(*args, date)
        changed = {
            "order": (args[0].replace("max_records: 9000", "max_records: 9001"), args[1], args[2]),
            "manifest section": (args[0], args[1].replace("    batch_state: DRAFT\n    order: {path: " + states.B2_PROPOSED_ORDER_PATH,
                                                          "    batch_state: DRAFT\n    order:  {path: " + states.B2_PROPOSED_ORDER_PATH), args[2]),
            "LICENSES.md section": (args[0], args[1], args[2].replace("are as stated for b1 above.", "are as for b1 above.")),
            "a placeholder already present": (args[0], args[1].replace("# Phase 3I ORCID CSV lookup", "# HUMAN_EXECUTOR Phase 3I"), args[2]),
        }
        for name, case in changed.items():
            with self.subTest(changed=name):
                self.assertNotEqual(args, case)
                with self.assertRaises(builder.Refusal):
                    builder.build(*case, LATER_DATES[0])
        with self.assertRaisesRegex(builder.Refusal, "outside the proposed order id"):
            builder.rederive("2026-11-10", LATER_DATES[0])
        with self.assertRaisesRegex(builder.Refusal, "already occurs"):
            builder.rederive(states.B2_PROPOSED_ORDER_ID + " openalex-venue-year-2026-11-11", "2026-11-11")
        templates = builder.build(*args, LATER_DATES[0])
        good = dict(record_path=states.B2_STAND_IN_RECORD_PATH, record_sha256=states.sha(states.B2_STAND_IN_RECORD),
                    executor="orchestrator", retention_until="2027-01-31", issuance_date=LATER_DATES[0], cited=set())
        builder.fill(templates, **good)
        for field, bad in (("record_path", "docs/agent-runs/../x.txt"), ("record_path", "docs/agent-runs//x.txt"),
                           ("record_path", "docs/agent-runs/./x.txt"), ("record_path", "datasets/x.txt"), ("record_path", "/docs/agent-runs/x"),
                           ("record_path", "docs/agent-runs/x y.txt"), ("record_sha256", "0" * 63), ("record_sha256", "A" * 64),
                           ("executor", "anyone"), ("executor", "NOT_CHOSEN: the human chooses human or orchestrator at issuance"),
                           ("retention_until", "2026-11-10"), ("retention_until", "2027-02-30"), ("retention_until", "NOT_SET_BY_HUMAN"),
                           ("record_path", "docs/agent-runs/HUMAN_EXECUTOR.txt")):
            with self.subTest(field=field, bad=bad):
                with self.assertRaises(builder.Refusal):
                    builder.fill(templates, **dict(good, **{field: bad}))

    def test_cli_plan_usage_and_templates(self):
        out, err = io.StringIO(), io.StringIO()
        self.assertEqual(builder.EXIT_OK, builder.main([], out=out, err=err))
        self.assertIn(f"Proposed identity for {states.B2_PROPOSED_DATE}, batch 2", out.getvalue())
        self.assertIn(states.B2_PROPOSED_BATCH_ID, out.getvalue())
        for argv in (["--templates", "x"], ["--fill", "--issuance-date", "2026-11-11"], ["--templates", "x", "--fill", "--issuance-date", "2026-11-11"],
                     ["--templates", "x", "--issuance-date", "2026-11-11", "--record", "docs/agent-runs/x"], ["--unknown"]):
            with self.subTest(argv=argv):
                self.assertEqual(builder.EXIT_USAGE, builder.main(argv, out=io.StringIO(), err=io.StringIO()))
        # On the tracked tree: refused and nothing written, whichever b2 state is tracked. After issuance the builder's DRAFT
        # input is gone, so it refuses on reading it (work order 5A-DSE-B2-PIN); the outside-datasets refusal follows below.
        state = states.b2_tracked()
        inside = REPO_ROOT / "datasets" / "target" / "b2-templates-must-not-be-written-here"
        self.assertFalse(inside.exists())
        err = io.StringIO()
        self.assertEqual(builder.EXIT_REFUSED, builder.main(["--templates", str(inside), "--issuance-date", "2026-11-11"], out=io.StringIO(), err=err))
        self.assertIn("outside datasets/" if state.state == "DRAFT" else "an input cannot be read (FileNotFoundError)", err.getvalue())
        self.assertFalse(inside.exists())
        # On a temporary root holding the reviewed DRAFT (the builder's repository root patched to it): templates inside its
        # datasets/ are refused and not written; templates outside it are written and equal the reviewed template pins.
        with tempfile.TemporaryDirectory() as draft_tmp, tempfile.TemporaryDirectory() as tmp, \
                mock.patch.object(builder, "REPO_ROOT", self.draft_root(draft_tmp)):
            target = Path(draft_tmp) / "datasets" / "target" / "b2-templates-must-not-be-written-here"
            err = io.StringIO()
            self.assertEqual(builder.EXIT_REFUSED, builder.main(["--templates", str(target), "--issuance-date", "2026-11-11"],
                                                                out=io.StringIO(), err=err))
            self.assertIn("outside datasets/", err.getvalue())
            self.assertFalse(target.exists())
            out = io.StringIO()
            self.assertEqual(builder.EXIT_OK, builder.main(["--templates", tmp, "--issuance-date", states.B2_PROPOSED_DATE], out=out, err=io.StringIO()))
            names = sorted(path.name for path in Path(tmp).iterdir())
            self.assertEqual(sorted([f"{states.B2_PROPOSED_ORDER_ID}.ISSUED.yaml", "dataset-manifest.ISSUED.yaml", "LICENSES.ISSUED.md"]), names)
            order = (Path(tmp) / f"{states.B2_PROPOSED_ORDER_ID}.ISSUED.yaml").read_bytes()
            self.assertEqual(states.B2_ORDER_TEMPLATE_SHA256, states.sha(order))
            manifest = (Path(tmp) / "dataset-manifest.ISSUED.yaml").read_text(encoding="utf-8")
            self.assertEqual(states.B2_SECTION_TEMPLATE_SHA256,
                             states.sha(section(manifest, builder.SECTION_START, builder.SECTION_END_PREFIX, True).encode("utf-8")))
            self.assertIn(f"{states.B2_ORDER_TEMPLATE_SHA256}  {states.B2_PROPOSED_ORDER_ID}.ISSUED.yaml  HUMAN_ISSUANCE_RECORD_PATH=2 "
                          "HUMAN_ISSUANCE_RECORD_SHA256=2 ISSUED_ORDER_SHA256=0 HUMAN_EXECUTOR=1 HUMAN_RETENTION_UNTIL=1", out.getvalue())

    def draft_root(self, tmp: str, record_path: str = states.B2_STAND_IN_RECORD_PATH, record: bytes = states.B2_STAND_IN_RECORD) -> Path:
        state = states.b2_tracked()
        root = Path(tmp)
        for rel, data in ((states.B2_PROPOSED_ORDER_PATH, state.draft_order), (builder.MANIFEST_PATH, state.draft_manifest.encode("utf-8")),
                          (builder.LICENSES_PATH, state.draft_licenses.encode("utf-8")), (record_path, record)):
            (root / rel).parent.mkdir(parents=True, exist_ok=True)
            (root / rel).write_bytes(data)
        return root

    def test_cli_fill_writes_exactly_the_filled_issuance_and_refuses_a_second_run(self):
        for date in (states.B2_PROPOSED_DATE, LATER_DATES[0]):
            with self.subTest(date=date), tempfile.TemporaryDirectory() as tmp:
                root = self.draft_root(tmp)
                argv = ["--fill", "--root", tmp, "--issuance-date", date, "--record", states.B2_STAND_IN_RECORD_PATH,
                        "--executor", "orchestrator", "--retention-until", "2027-01-31"]
                out = io.StringIO()
                self.assertEqual(builder.EXIT_OK, builder.main(argv, out=out, err=io.StringIO()))
                order_path, order, manifest, licenses, _files = states.b2_issued_files(date)
                self.assertEqual(order, (root / order_path).read_bytes())
                self.assertEqual(manifest, (root / builder.MANIFEST_PATH).read_text(encoding="utf-8"))
                self.assertEqual(licenses, (root / builder.LICENSES_PATH).read_text(encoding="utf-8"))
                self.assertEqual(date != states.B2_PROPOSED_DATE, not (root / states.B2_PROPOSED_ORDER_PATH).exists())
                self.assertIn(f"{states.sha(order)}  {order_path}", out.getvalue())
                before = {rel: (root / rel).read_bytes() for rel in (order_path, builder.MANIFEST_PATH, builder.LICENSES_PATH)}
                err = io.StringIO()
                self.assertEqual(builder.EXIT_REFUSED, builder.main(argv, out=io.StringIO(), err=err))
                self.assertIn("refused:", err.getvalue())
                self.assertEqual(before, {rel: (root / rel).read_bytes() for rel in before})

    def test_cli_fill_refuses_b1s_record_and_a_missing_record_and_writes_nothing(self):
        b1 = b1_issuance()
        record = (REPO_ROOT / b1["path"]).read_bytes()
        for record_path, written in ((b1["path"], record), ("docs/agent-runs/test-stub/venue-year-b1-issuance-copy-for-b2.txt", record),
                                     (states.B2_STAND_IN_RECORD_PATH, None)):
            with self.subTest(record_path=record_path), tempfile.TemporaryDirectory() as tmp:
                root = self.draft_root(tmp, record_path, written if written is not None else b"")
                if written is None:
                    (root / record_path).unlink()
                before = {path: path.read_bytes() for path in root.rglob("*") if path.is_file()}
                argv = ["--fill", "--root", tmp, "--issuance-date", LATER_DATES[0], "--record", record_path,
                        "--executor", "human", "--retention-until", "2027-01-31"]
                self.assertEqual(builder.EXIT_REFUSED, builder.main(argv, out=io.StringIO(), err=io.StringIO()))
                self.assertEqual(before, {path: path.read_bytes() for path in root.rglob("*") if path.is_file()})


if __name__ == "__main__":
    unittest.main()
