"""Phase 4K work order 4K-CAP-DSE-6: decision 3(i), the capture requires the validator's verdict for this exact batch.

Authority: the human order docs/agent-runs/phase-04/phase-4k/11-order-rulings-and-issuance.txt items 3 and 4, recorded in
docs/agent-runs/phase-04/phase-4k/12-human-ruling-d1-d6-and-issuance.md. Before any connection, batch-directory creation or
attempt marker, the real capture entry point requires the validator's global STRUCTURAL PASS and the verdict NO_VALIDATOR_BLOCKER
with zero blockers for orcid-works-anchor-2026-11-06-b1. Source readiness (the validator's global exit code 3) is not a gate.

Every test is PROCESS and offline. Socket-level calls fail hard AND are counted (the 4I NETWORK_TARGETS). The transport is a
counting stub. The real tracked tree is only read: on it, directory creation and O_CREAT fail hard. Every other case runs in a
temporary workspace copy (orcid_anchor_fixtures.Workspace), whose ISSUED form is SYNTHETIC and authorizes nothing.

4K-ISSUE-DSE-7: the tracked batch is now ISSUED. No test here runs --execute against the real tree (on it, --execute would reach
the cache gate under datasets/cache and then the transport): the real tree gets --plan and evaluate_gates only, and the DRAFT
refusals run in a workspace set to the DRAFT form. test_orcid_anchor_real_tree_guard.py checks this statically.

4K-POST-DSE-8 (human order docs/agent-runs/phase-04/phase-4k/15-order-post-run.txt): the tracked batch is now EXECUTED and
CONSUMED. On the real tree --plan and evaluate_gates now name the consumed refusal (the manifest gate and the validator verdict
NOT_EXECUTABLE with the blocker CONSUMED), still before the cache gate. The ISSUED workspace forms are pre-run forms.

No-echo rule: an assertion on capture output, cohort iDs or their hashes uses assertTrue/assertFalse with a fixed "<no values>"
message, so a failure message cannot echo those values.
"""
from __future__ import annotations

import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import contextlib
import copy
import io
import os
import re
import runpy
import sys
import unittest
from pathlib import Path
from unittest import mock

import dataset_test_support as support
from dataset_test_support import vm

import capture_orcid_anchor_batch as cap
import orcid_anchor_fixtures as afx
import orcid_works_fixtures as fx

BATCH = cap.BATCH_ID
SCRIPT = support.SCRIPTS_DIR / "capture_orcid_anchor_batch.py"
MIB = 1048576
ORCID_SHAPE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]")
NOTICE = "No marker was created, no name was resolved, no socket was opened."
DRAFT_ORDER_REASON = "order order_status is 'DRAFT', not ISSUED: only the human issues this order (a DRAFT order is never executable)"
DRAFT_ENTRY_REASON = "the manifest batch is not ISSUED"
DRAFT_VERDICT_REASON = (f"validator verdict: batch {BATCH} is NOT_EXECUTABLE with 2 blockers (NOT_ISSUED, OPEN_DOCUMENTATION_ITEMS); "
                        "the capture requires NO_VALIDATOR_BLOCKER with zero blockers")
PLAN_CLEAR = "Offline gates are clear. --execute also checks that the batch directory does not exist. Live execution is the human's."
CONSUMED_ENTRY_REASON = "the manifest batch is EXECUTED or CONSUMED: the one execution is used (no resume, no second run)"
CONSUMED_VERDICT_REASON = (f"validator verdict: batch {BATCH} is NOT_EXECUTABLE with 1 blockers (CONSUMED); "
                           "the capture requires NO_VALIDATOR_BLOCKER with zero blockers")
INDETERMINATE = "validator verdict: INDETERMINATE ("

_REAL_OS_OPEN = os.open
_REAL_MKDIR = os.mkdir
_REAL_MAKEDIRS = os.makedirs


def _entry(doc: dict) -> dict:
    found = [item for item in doc[vm.API_BATCH_KEY] if item.get("id") == BATCH]
    assert len(found) == 1
    return found[0]


def _record(state="NO_VALIDATOR_BLOCKER", blockers=None, batch_state="ISSUED", batch_id=BATCH) -> vm.BatchReadiness:
    return vm.BatchReadiness(batch_id, batch_state, state, list(blockers or []))


def _blocker(kind="NOT_ISSUED") -> vm.Blocker:
    return vm.Blocker(kind, BATCH, "SYNTHETIC test blocker.", "None.")


class Guarded(unittest.TestCase):
    """Every socket-level target fails hard and counts its calls, so 'zero network attempts' is observed, not assumed."""

    def setUp(self):
        self.network = []
        for target in fx.NETWORK_TARGETS:
            patcher = mock.patch(target, side_effect=AssertionError("a real network operation was attempted in a test"))
            self.network.append(patcher.start())
            self.addCleanup(patcher.stop)

    def network_attempts(self) -> int:
        return sum(item.call_count for item in self.network)


class WorkspaceCase(Guarded):
    def workspace(self, issued=True) -> afx.Workspace:
        ws = afx.Workspace(issued=issued)
        self.addCleanup(ws.close)
        return ws

    def assert_refused_cleanly(self, ws, code, err, factory, transport):
        """Zero network attempts (factory, transport, sockets) and zero batch-state writes (no directory, marker or log)."""
        self.assertTrue(code == cap.EXIT_REFUSED, "the capture did not exit 4 <no values>")
        self.assertTrue(NOTICE in err, "no refusal notice <no values>")
        self.assertTrue((factory.calls, len(transport.calls), self.network_attempts()) == (0, 0, 0), "a network attempt <no values>")
        self.assertFalse((ws.root / "datasets/cache").exists(), "datasets/cache was created in the workspace <no values>")
        self.assertFalse(ws.batch_dir.exists(), "the batch directory was created <no values>")
        self.assertFalse((ws.batch_dir / cap.MARKER_NAME).exists(), "an attempt marker was created <no values>")
        self.assertFalse((ws.batch_dir / cap.REQUESTS_NAME).exists(), "requests.jsonl was created <no values>")

    def assert_only_verdict_reasons(self, ws):
        """Discriminating precondition: every other capture gate is clear, so ONLY the validator gate refuses this fixture."""
        reasons = ws.gates()["reasons"]
        self.assertTrue(reasons and all(reason.startswith(cap.VERDICT_PREFIX) for reason in reasons),
                        "a non-verdict gate also refuses this fixture <no values>")
        return reasons


# ---------------------------------------------------------------------------------------------
# Case 1a: the EXECUTED batch on the real tracked tree: --plan and the gates only, never --execute (4K-ISSUE-DSE-7; 4K-POST-DSE-8)
# ---------------------------------------------------------------------------------------------


class ExecutedOnTheRealTree(Guarded):
    """Read-only on the real tree: directory creation and O_CREAT fail hard, and nothing under datasets/cache/ is stat-ed.

    4K-ISSUE-DSE-7: these tests use --plan and evaluate_gates only; every --execute runs in a workspace copy. 4K-POST-DSE-8: the
    tracked batch is EXECUTED and CONSUMED, so the gates now refuse with the consumed reasons, before the cache gate."""

    def setUp(self):
        super().setUp()
        self.created = []

        def no_create_open(path, flags, *args, **kwargs):
            if flags & os.O_CREAT:
                self.created.append("open")
                raise AssertionError("a file was created")
            return _REAL_OS_OPEN(path, flags, *args, **kwargs)

        for target in ("os.mkdir", "os.makedirs"):
            patcher = mock.patch(target, side_effect=AssertionError("a directory was created"))
            self.addCleanup(patcher.stop)
            setattr(self, target.split(".")[1], patcher.start())
        patcher = mock.patch("os.open", side_effect=no_create_open)
        self.addCleanup(patcher.stop)
        patcher.start()
        cache_gate = mock.patch.object(cap, "cache_gate_problems", side_effect=AssertionError("the cache gate was reached"))
        self.addCleanup(cache_gate.stop)
        self.cache_gate = cache_gate.start()

    def assert_nothing_created(self, factory):
        self.assertTrue((factory.calls, len(factory.transport.calls), self.network_attempts()) == (0, 0, 0), "<no values>")
        self.assertTrue((self.mkdir.call_count, self.makedirs.call_count, self.created) == (0, 0, []), "<no values>")
        self.assertTrue(self.cache_gate.call_count == 0, "the cache gate was reached <no values>")

    def test_the_real_tree_gates_refuse_with_the_consumed_verdict(self):
        gates = cap.evaluate_gates(support.REPO_ROOT, SCRIPT)
        self.assertTrue(gates["reasons"] == [CONSUMED_ENTRY_REASON, CONSUMED_VERDICT_REASON], "the reasons differ <no values>")
        self.assertTrue(gates["validator"] == {"structural": "PASS", "batch_state": "EXECUTED", "verdict": "NOT_EXECUTABLE", "blockers": 1,
                                               "exit_code": vm.EXIT_READINESS_BLOCKED}, "the verdict summary differs <no values>")
        self.assertTrue(gates["selection"] is not None and len(gates["selection"].members) == 12, "<no values>")
        self.assertTrue((self.mkdir.call_count, self.makedirs.call_count, self.created, self.network_attempts()) == (0, 0, [], 0), "<no values>")

    def test_plan_reports_the_consumed_refusal_and_the_verdict(self):
        factory = afx.CountingFactory(fx.FakeTransport(clock=fx.FakeClock()))
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            code = cap.main(["--plan"], repo_root=support.REPO_ROOT, transport_factory=factory)
        text = out.getvalue()
        self.assertTrue(code == cap.EXIT_OK, "<no values>")
        self.assertFalse(PLAN_CLEAR in text, "the plan reports clear gates on a consumed batch <no values>")
        self.assertTrue("--execute would be REFUSED before anything is created, because:" in text, "no refusal <no values>")
        for reason in (CONSUMED_ENTRY_REASON, CONSUMED_VERDICT_REASON):
            self.assertTrue(f"  - {reason}" in text, "a consumed reason is missing <no values>")
        self.assertTrue(f"Validator (in process, the CLI's rules): STRUCTURAL VALIDITY PASS; batch {BATCH} NOT_EXECUTABLE (1 blockers; "
                        "batch_state=EXECUTED); global exit code 3" in text, "no verdict summary in the plan <no values>")
        self.assertTrue(ORCID_SHAPE.search(text) is None, "an iD-shaped string was printed <no values>")
        self.assert_nothing_created(factory)

    def test_the_cli_plan_on_the_real_tree_names_the_consumed_refusal(self):
        """The runpy CLI path on the real tree, with --plan only (it replaces the earlier real-tree --execute CLI test)."""
        factory = afx.CountingFactory(fx.FakeTransport(clock=fx.FakeClock()))
        out = io.StringIO()
        with mock.patch.object(cap.pilot, "build_real_transport", factory), \
                mock.patch.object(sys, "argv", [str(SCRIPT), "--plan"]), contextlib.redirect_stdout(out), contextlib.redirect_stderr(io.StringIO()):
            with self.assertRaises(SystemExit) as raised:
                runpy.run_path(str(SCRIPT), run_name="__main__")
        self.assertTrue(raised.exception.code == cap.EXIT_OK, "<no values>")
        self.assertFalse(PLAN_CLEAR in out.getvalue(), "<no values>")
        self.assertTrue(f"  - {CONSUMED_ENTRY_REASON}" in out.getvalue() and f"  - {CONSUMED_VERDICT_REASON}" in out.getvalue(), "<no values>")
        self.assertTrue(ORCID_SHAPE.search(out.getvalue()) is None, "<no values>")
        self.assertTrue((factory.calls, self.network_attempts(), self.mkdir.call_count, self.makedirs.call_count, self.created) == (0, 0, 0, 0, []),
                        "<no values>")


# ---------------------------------------------------------------------------------------------
# Case 1b: the DRAFT batch, in a workspace copy set to the DRAFT form (4K-ISSUE-DSE-7; formerly on the real tree)
# ---------------------------------------------------------------------------------------------


class DraftInAWorkspace(WorkspaceCase):
    def test_the_gates_add_the_validator_verdict_to_the_two_draft_reasons(self):
        ws = self.workspace(issued=False)
        gates = ws.gates()
        self.assertTrue(gates["reasons"] == [DRAFT_ORDER_REASON, DRAFT_ENTRY_REASON, DRAFT_VERDICT_REASON], "the reasons differ <no values>")
        self.assertTrue(gates["validator"] == {"structural": "PASS", "batch_state": "DRAFT", "verdict": "NOT_EXECUTABLE", "blockers": 2,
                                               "exit_code": vm.EXIT_READINESS_BLOCKED}, "the verdict summary differs <no values>")

    def test_plan_names_the_validator_verdict_refusal(self):
        ws = self.workspace(issued=False)
        transport = fx.FakeTransport(clock=fx.FakeClock())
        code, out, _err, factory = afx.run_capture(ws, transport, argv=["--plan"])
        self.assertTrue(code == cap.EXIT_OK, "<no values>")
        self.assertTrue(f"  - {DRAFT_VERDICT_REASON}" in out, "no verdict refusal in the plan <no values>")
        self.assertTrue(f"Validator (in process, the CLI's rules): STRUCTURAL VALIDITY PASS; batch {BATCH} NOT_EXECUTABLE (2 blockers; "
                        "batch_state=DRAFT); global exit code 3" in out, "no verdict summary in the plan <no values>")
        self.assertTrue(ORCID_SHAPE.search(out) is None, "an iD-shaped string was printed <no values>")
        self.assertTrue((factory.calls, len(transport.calls), self.network_attempts()) == (0, 0, 0), "<no values>")
        self.assertFalse((ws.root / "datasets/cache").exists(), "<no values>")

    def test_the_cli_execute_exits_4_naming_the_validator_verdict(self):
        """The runpy CLI path with its defaults, rooted at the DRAFT workspace through the validator's REPO_ROOT."""
        ws = self.workspace(issued=False)
        factory = afx.CountingFactory(fx.FakeTransport(clock=fx.FakeClock()))
        out, err = io.StringIO(), io.StringIO()
        with afx.validator_rooted_at(ws.root), mock.patch.object(cap.pilot, "build_real_transport", factory), \
                mock.patch.object(sys, "argv", [str(SCRIPT), "--execute", "--confirm-batch", BATCH]), \
                contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            with self.assertRaises(SystemExit) as raised:
                runpy.run_path(str(SCRIPT), run_name="__main__")
        self.assert_refused_cleanly(ws, raised.exception.code, err.getvalue(), factory, factory.transport)
        for reason in (DRAFT_ORDER_REASON, DRAFT_ENTRY_REASON, DRAFT_VERDICT_REASON):
            self.assertTrue(f"  - {reason}" in err.getvalue(), "a refusal reason is missing <no values>")
        self.assertTrue(ORCID_SHAPE.search(out.getvalue() + err.getvalue()) is None, "<no values>")

    def test_main_execute_never_reaches_the_cache_gate(self):
        ws = self.workspace(issued=False)
        transport = fx.FakeTransport(clock=fx.FakeClock())
        with mock.patch.object(cap, "cache_gate_problems", side_effect=AssertionError("cache gate reached")) as cache_gate, \
                mock.patch.object(cap, "execute", side_effect=AssertionError("execution reached")) as execute:
            code, _out, err, factory = afx.run_capture(ws, transport)
        self.assert_refused_cleanly(ws, code, err, factory, transport)
        self.assertTrue((cache_gate.call_count, execute.call_count) == (0, 0), "<no values>")


# ---------------------------------------------------------------------------------------------
# Case 2: an ISSUED fixture with a batch-specific validator blocker
# ---------------------------------------------------------------------------------------------


class BatchSpecificBlocker(WorkspaceCase):
    def test_open_documentation_items_refuse_naming_the_validator_blocker(self):
        ws = self.workspace()

        def reopen(manifest):
            items = _entry(manifest)["open_documentation_items"]
            items["items_state"] = "OPEN"
            items.pop("resolution")

        ws.edit_manifest(reopen)
        verdict = ws.verdict().batch_readiness
        self.assertEqual(["NOT_EXECUTABLE"], [record.state for record in verdict])
        self.assertIn("OPEN_DOCUMENTATION_ITEMS", [blocker.kind for blocker in verdict[0].blockers])
        transport = fx.FakeTransport(clock=fx.FakeClock())
        code, _out, err, factory = afx.run_capture(ws, transport)
        self.assert_refused_cleanly(ws, code, err, factory, transport)
        reasons = self.assert_only_verdict_reasons(ws)
        self.assertTrue(any(f"validator verdict: batch {BATCH} is NOT_EXECUTABLE with" in reason and "OPEN_DOCUMENTATION_ITEMS" in reason
                            for reason in reasons), "the validator blocker is not named <no values>")
        self.assertTrue("OPEN_DOCUMENTATION_ITEMS" in err, "the refusal does not name the validator blocker <no values>")

    def test_a_cap_mismatch_in_the_entry_refuses_naming_the_validator_blocker(self):
        ws = self.workspace()
        ws.edit_manifest(lambda manifest: _entry(manifest)["bounds"].__setitem__("max_cumulative_body_bytes", 13 * MIB))
        result = ws.verdict()
        self.assertIn("ORCID_ANCHOR_BAD_BOUNDS", result.codes)
        self.assertEqual(["STRUCTURAL"], [blocker.kind for blocker in result.batch_readiness[0].blockers])
        transport = fx.FakeTransport(clock=fx.FakeClock())
        code, _out, err, factory = afx.run_capture(ws, transport)
        self.assert_refused_cleanly(ws, code, err, factory, transport)
        self.assert_only_verdict_reasons(ws)
        self.assertTrue(f"validator verdict: batch {BATCH} is NOT_EXECUTABLE with 1 blockers (STRUCTURAL)" in err, "<no values>")
        self.assertTrue("ORCID_ANCHOR_BAD_BOUNDS" in err, "the structural code is not named <no values>")

    def test_the_cli_refuses_the_blocked_fixture_before_any_write(self):
        """The runpy CLI path, rooted at the workspace through the validator's REPO_ROOT (the capture's default repo_root)."""
        ws = self.workspace()
        ws.edit_manifest(lambda manifest: _entry(manifest)["bounds"].__setitem__("max_cumulative_body_bytes", 13 * MIB))
        clock = fx.FakeClock()
        factory = afx.CountingFactory(fx.FakeTransport(clock=clock))
        err = io.StringIO()
        with afx.validator_rooted_at(ws.root), mock.patch.object(cap.pilot, "build_real_transport", factory), \
                mock.patch.object(sys, "argv", [str(SCRIPT), "--execute", "--confirm-batch", BATCH]), \
                contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(err):
            with self.assertRaises(SystemExit) as raised:
                runpy.run_path(str(SCRIPT), run_name="__main__")
        self.assert_refused_cleanly(ws, raised.exception.code, err.getvalue(), factory, factory.transport)
        self.assertTrue("ORCID_ANCHOR_BAD_BOUNDS" in err.getvalue(), "<no values>")


# ---------------------------------------------------------------------------------------------
# Case 3: a structural failure elsewhere in the manifest (review INFO 6)
# ---------------------------------------------------------------------------------------------


class StructuralFailureElsewhere(WorkspaceCase):
    def check(self, mutate, code_name):
        ws = self.workspace()
        ws.edit_manifest(mutate)
        result = ws.verdict()
        self.assertFalse(result.structural_pass)
        self.assertIn(code_name, result.codes)
        # INFO 6: the entry-local batch verdict does not see this issue, so only the global structural check can refuse it.
        self.assertEqual([("NO_VALIDATOR_BLOCKER", 0)], [(record.state, len(record.blockers)) for record in result.batch_readiness])
        transport = fx.FakeTransport(clock=fx.FakeClock())
        code, _out, err, factory = afx.run_capture(ws, transport)
        self.assert_refused_cleanly(ws, code, err, factory, transport)
        reasons = self.assert_only_verdict_reasons(ws)
        self.assertTrue(any(reason.startswith("validator verdict: STRUCTURAL VALIDITY is FAIL (") and code_name in reason for reason in reasons),
                        "the structural refusal is not named <no values>")

    def test_a_broken_4i_pilot_entry_refuses_this_batch(self):
        def break_pilot(manifest):
            pilot = next(item for item in manifest[vm.API_BATCH_KEY] if item.get("batch_kind") == vm.OW_BATCH_KIND)
            pilot["bounds"]["n"] = 3

        self.check(break_pilot, "ORCID_WORKS_BAD_BOUNDS")

    def test_a_missing_dataset_field_refuses_this_batch(self):
        self.check(lambda manifest: manifest["datasets"]["openalex"].pop("license_or_reuse_terms"), "MISSING_FIELD")


# ---------------------------------------------------------------------------------------------
# Case 4: a valid ISSUED fixture while unrelated source-readiness blockers remain
# ---------------------------------------------------------------------------------------------


class ValidIssuedFixture(WorkspaceCase):
    def assert_ready_but_sources_blocked(self, ws):
        result = ws.verdict()
        self.assertTrue(result.structural_pass)
        self.assertEqual(vm.EXIT_READINESS_BLOCKED, result.exit_code)
        self.assertEqual({"dblp": "BLOCKED", "openalex": "BLOCKED", "crossref": "BLOCKED", "orcid": "BLOCKED"},
                         {source: item.state for source, item in result.readiness.items()})
        self.assertEqual([(BATCH, "ISSUED", "NO_VALIDATOR_BLOCKER", 0)],
                         [(r.batch_id, r.batch_state, r.state, len(r.blockers)) for r in result.batch_readiness])
        gates = ws.gates()
        self.assertTrue(gates["reasons"] == [], "a gate refuses the valid fixture <no values>")
        self.assertEqual({"structural": "PASS", "batch_state": "ISSUED", "verdict": "NO_VALIDATOR_BLOCKER", "blockers": 0,
                          "exit_code": vm.EXIT_READINESS_BLOCKED}, gates["validator"])

    def creation_spies(self, ws):
        """Every directory or created file must sit inside the workspace."""
        def inside(path):
            if not Path(os.fspath(path)).resolve().is_relative_to(ws.root.resolve()):
                raise AssertionError("a path outside the workspace was created")

        def mkdir(path, *args, **kwargs):
            inside(path)
            return _REAL_MKDIR(path, *args, **kwargs)

        def makedirs(path, *args, **kwargs):
            inside(path)
            return _REAL_MAKEDIRS(path, *args, **kwargs)

        def open_(path, flags, *args, **kwargs):
            if flags & os.O_CREAT:
                inside(path)
            return _REAL_OS_OPEN(path, flags, *args, **kwargs)

        return mock.patch("os.mkdir", side_effect=mkdir), mock.patch("os.makedirs", side_effect=makedirs), mock.patch("os.open", side_effect=open_)

    def assert_captured(self, ws, code, factory, transport):
        self.assertTrue(code == cap.EXIT_OK, "the capture did not exit 0 <no values>")
        self.assertTrue((factory.calls, len(transport.calls), self.network_attempts()) == (1, 12, 0), "<no values>")
        self.assertTrue(ws.batch_dir.resolve().is_relative_to(ws.root.resolve()), "<no values>")
        for name in (cap.MARKER_NAME, cap.REQUESTS_NAME, cap.BATCH_RECORD_NAME):
            self.assertTrue((ws.batch_dir / name).is_file(), f"{name} is missing in the workspace batch directory")

    def test_main_proceeds_to_the_stub_transport(self):
        ws = self.workspace()
        self.assert_ready_but_sources_blocked(ws)
        clock = fx.FakeClock()
        transport = fx.FakeTransport(clock=clock)
        spies = self.creation_spies(ws)
        with spies[0], spies[1], spies[2]:
            code, out, _err, factory = afx.run_capture(ws, transport, clock=clock)
        self.assert_captured(ws, code, factory, transport)
        self.assertTrue(ORCID_SHAPE.search(out) is None, "<no values>")

    def test_the_cli_proceeds_to_the_stub_transport(self):
        """The runpy CLI path with its defaults: repo_root is the validator's REPO_ROOT, rooted at the workspace."""
        ws = self.workspace()
        self.assert_ready_but_sources_blocked(ws)
        clock = fx.FakeClock()
        factory = afx.CountingFactory(fx.FakeTransport(clock=clock))
        spies = self.creation_spies(ws)
        with afx.validator_rooted_at(ws.root), mock.patch.object(cap.pilot, "build_real_transport", factory), \
                mock.patch("time.monotonic", clock), mock.patch("time.sleep", clock.sleep), \
                mock.patch.object(cap.pilot, "_now", fx.fake_now(clock)), \
                mock.patch.object(sys, "argv", [str(SCRIPT), "--execute", "--confirm-batch", BATCH]), \
                spies[0], spies[1], spies[2], contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
            with self.assertRaises(SystemExit) as raised:
                runpy.run_path(str(SCRIPT), run_name="__main__")
        self.assert_captured(ws, raised.exception.code, factory, factory.transport)


# ---------------------------------------------------------------------------------------------
# Case 5: an exception, a missing or duplicate verdict, and every unknown or indeterminate state
# ---------------------------------------------------------------------------------------------


class IndeterminateVerdict(WorkspaceCase):
    def refuses(self, patches=(), edit=None, root_validator=True, needle=INDETERMINATE, only_verdict=True):
        ws = self.workspace()
        if edit is not None:
            ws.edit_manifest(edit)
        transport = fx.FakeTransport(clock=fx.FakeClock())
        with contextlib.ExitStack() as stack:
            for patch in patches:
                stack.enter_context(patch)
            code, _out, err, factory = afx.run_capture(ws, transport, root_validator=root_validator)
            self.assert_refused_cleanly(ws, code, err, factory, transport)
            if only_verdict and root_validator:
                self.assert_only_verdict_reasons(ws)
        self.assertTrue(needle in err, "the specific reason is missing <no values>")
        return err

    def test_an_exception_inside_the_validator_refuses(self):
        self.refuses([mock.patch.object(vm, "validate_text", side_effect=RuntimeError("SYNTHETIC failure"))],
                     needle="validator verdict: INDETERMINATE (the validator raised RuntimeError)")

    def test_an_exception_inside_the_batch_rules_refuses(self):
        self.refuses([mock.patch.object(vm, "compute_batch_readiness", side_effect=RuntimeError("SYNTHETIC failure"))],
                     needle="validator verdict: INDETERMINATE (the validator raised RuntimeError)")

    def test_an_error_the_validator_absorbs_refuses_as_structural_fail_and_missing(self):
        err = self.refuses([mock.patch.object(vm, "compute_batch_readiness", side_effect=ValueError("SYNTHETIC failure"))],
                           needle="INTERNAL_VALIDATION_ERROR")
        self.assertTrue(f"validator verdict: no {cap.BATCH_KIND} batch verdict for {BATCH} (missing)" in err, "<no values>")

    def test_a_missing_verdict_refuses(self):
        self.refuses([mock.patch.object(vm, "compute_batch_readiness", return_value=[])],
                     needle=f"validator verdict: no {cap.BATCH_KIND} batch verdict for {BATCH} (missing)")

    def test_a_verdict_for_another_batch_only_refuses_as_missing(self):
        other = _record(batch_id="orcid-works-anchor-2026-11-06-b2")
        self.refuses([mock.patch.object(vm, "compute_batch_readiness", return_value=[other])],
                     needle=f"validator verdict: no {cap.BATCH_KIND} batch verdict for {BATCH} (missing)")

    def test_a_duplicate_verdict_refuses(self):
        self.refuses([mock.patch.object(vm, "compute_batch_readiness", return_value=[_record(), _record()])],
                     needle=f"validator verdict: 2 {cap.BATCH_KIND} batch verdicts for {BATCH} (duplicate)")

    def test_a_missing_entry_in_the_manifest_refuses(self):
        """The capture's own manifest gate refuses this too; the verdict gate names it independently."""
        def drop(manifest):
            manifest[vm.API_BATCH_KEY] = [item for item in manifest[vm.API_BATCH_KEY] if item.get("id") != BATCH]

        self.refuses(edit=drop, only_verdict=False, needle=f"validator verdict: no {cap.BATCH_KIND} batch verdict for {BATCH} (missing)")

    def test_a_duplicate_entry_in_the_manifest_refuses(self):
        """The capture's own manifest gate refuses this too; the verdict gate names it independently."""
        def duplicate(manifest):
            manifest[vm.API_BATCH_KEY].append(copy.deepcopy(_entry(manifest)))

        self.refuses(edit=duplicate, only_verdict=False,
                     needle=f"validator verdict: 2 {cap.BATCH_KIND} batch verdicts for {BATCH} (duplicate)")

    def test_unknown_and_inconsistent_states_refuse(self):
        for label, record in (
            ("unknown state", _record(state="SYNTHETIC_UNKNOWN")),
            ("executable with a blocker", _record(blockers=[_blocker()])),
            ("blocked with zero blockers", _record(state="NOT_EXECUTABLE")),
            ("executable while not ISSUED", _record(batch_state="DRAFT")),
            ("unreadable blocker list", vm.BatchReadiness(BATCH, "ISSUED", "NO_VALIDATOR_BLOCKER", None)),
            ("non-blocker item", vm.BatchReadiness(BATCH, "ISSUED", "NOT_EXECUTABLE", ["SYNTHETIC"])),
        ):
            with self.subTest(case=label):
                self.refuses([mock.patch.object(vm, "compute_batch_readiness", return_value=[record])])

    def test_a_non_result_from_the_validator_refuses(self):
        self.refuses([mock.patch.object(vm, "validate_text", return_value=None)],
                     needle="validator verdict: INDETERMINATE (the validator returned no validation result)")

    def test_a_validator_rooted_at_another_tree_refuses(self):
        self.refuses(root_validator=False, needle="validator verdict: INDETERMINATE (the validator is rooted at a different tree")

    def test_controls_the_same_patches_with_a_valid_record_proceed(self):
        """Discriminating control: an executable record through the same patch point proceeds."""
        ws = self.workspace()
        clock = fx.FakeClock()
        transport = fx.FakeTransport(clock=clock)
        with mock.patch.object(vm, "compute_batch_readiness", return_value=[_record()]):
            code, _out, _err, factory = afx.run_capture(ws, transport, clock=clock)
        self.assertTrue((code, factory.calls, len(transport.calls), self.network_attempts()) == (cap.EXIT_OK, 1, 12, 0), "<no values>")


if __name__ == "__main__":
    unittest.main()
