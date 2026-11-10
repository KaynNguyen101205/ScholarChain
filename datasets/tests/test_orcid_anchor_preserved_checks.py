"""Phase 4K work order 4K-ISSUE-DSE-7 Part A (review finding 1): the checks that decision 3(i) had to PRESERVE, tested through
the REAL capture entry point.

Authority: the human order docs/agent-runs/phase-04/phase-4k/11-order-rulings-and-issuance.txt item 3 ("Preserve the existing
order-pin and one-time-consumption checks"), recorded in docs/agent-runs/phase-04/phase-4k/12-human-ruling-d1-d6-and-issuance.md.
Covered here, each refused with exit 4:
  (a) a second --execute on an ISSUED workspace whose batch directory already exists (cap.main, and the runpy CLI path once);
  (b) a manifest entry in the EXECUTED state, or marked CONSUMED;
  (c) an entry whose order.sha256 is stale;
  (d) a full first run followed by a second run in the same workspace: the second is refused and the marker is unchanged.

Every test is PROCESS and offline, and runs ONLY in a temporary workspace copy (orcid_anchor_fixtures.Workspace(issued=True), whose
ISSUED form is SYNTHETIC and authorizes nothing). No test here runs --execute against the real repository tree. Socket-level calls
fail hard AND are counted (the 4I NETWORK_TARGETS); the transport is a counting stub. Every refusal asserts zero network attempts
(factory, transport, sockets) and zero new batch-state writes: the workspace's datasets/cache tree is byte-identical before and
after, and no directory or file creation call reached it.

Where a refused fixture is also caught by the validator's verdict gate, a discriminating variant replaces that gate with a clean
verdict, so the preserved check is shown to refuse ON ITS OWN.

No-echo rule: an assertion on capture output uses assertTrue/assertFalse with a fixed "<no values>" message.
"""
from __future__ import annotations

import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import contextlib
import hashlib
import io
import os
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
NOTICE = "No marker was created, no name was resolved, no socket was opened."
CONSUMED_DIR_REASON = "the batch directory already exists: the execution is CONSUMED (no resume, no second run)"
EXECUTED_REASON = "the manifest batch is EXECUTED or CONSUMED: the one execution is used (no resume, no second run)"
STALE_PIN_REASON = "the manifest batch does not pin this order record by sha256"
SYNTHETIC_MARKER = b'{"recordType": "SYNTHETIC pre-existing attempt marker", "note": "test-only, authorizes nothing"}\n'
SYNTHETIC_LOG = b'{"event": "SYNTHETIC pre-existing log line"}\n'
CLEAN_VERDICT = {"structural": "PASS", "batch_state": "ISSUED", "verdict": "NO_VALIDATOR_BLOCKER", "blockers": 0,
                 "exit_code": vm.EXIT_READINESS_BLOCKED}

_REAL_OS_OPEN = os.open
_REAL_MKDIR = os.mkdir
_REAL_MAKEDIRS = os.makedirs


def _entry(doc: dict) -> dict:
    found = [item for item in doc[vm.API_BATCH_KEY] if item.get("id") == BATCH]
    assert len(found) == 1
    return found[0]


def cache_snapshot(ws: afx.Workspace) -> dict:
    """Every path under the WORKSPACE's datasets/cache, with its kind and, for files, the SHA-256 of its bytes. Never the real cache."""
    base = ws.root / "datasets/cache"
    if not base.resolve().is_relative_to(ws.root.resolve()):
        raise AssertionError("the snapshot base is outside the workspace")
    snapshot = {}
    if not os.path.lexists(base):
        return snapshot
    for path in sorted(base.rglob("*")):
        rel = path.relative_to(ws.root).as_posix()
        if path.is_symlink():
            snapshot[rel] = ("symlink", os.readlink(path))
        elif path.is_dir():
            snapshot[rel] = ("dir", None)
        else:
            snapshot[rel] = ("file", hashlib.sha256(path.read_bytes()).hexdigest())
    return snapshot


class Guarded(unittest.TestCase):
    """Socket-level targets fail hard and count their calls, so 'zero network attempts' is observed, not assumed."""

    def setUp(self):
        self.network = []
        for target in fx.NETWORK_TARGETS:
            patcher = mock.patch(target, side_effect=AssertionError("a real network operation was attempted in a test"))
            self.network.append(patcher.start())
            self.addCleanup(patcher.stop)

    def network_attempts(self) -> int:
        return sum(item.call_count for item in self.network)

    def workspace(self) -> afx.Workspace:
        ws = afx.Workspace(issued=True)
        self.addCleanup(ws.close)
        self.assertTrue(ws.root.resolve() != support.REPO_ROOT.resolve(), "the workspace is the real tree <no values>")
        return ws

    @contextlib.contextmanager
    def creation_recorder(self, ws: afx.Workspace):
        """Records (does not block) every directory or O_CREAT file creation; any creation outside the workspace fails hard."""
        created: list = []

        def note(path):
            resolved = Path(os.fspath(path)).resolve()
            if not resolved.is_relative_to(ws.root.resolve()):
                raise AssertionError("a path outside the workspace was created")
            created.append(resolved.relative_to(ws.root.resolve()).as_posix())

        def mkdir(path, *args, **kwargs):
            note(path)
            return _REAL_MKDIR(path, *args, **kwargs)

        def makedirs(path, *args, **kwargs):
            note(path)
            return _REAL_MAKEDIRS(path, *args, **kwargs)

        def open_(path, flags, *args, **kwargs):
            if flags & os.O_CREAT:
                note(path)
            return _REAL_OS_OPEN(path, flags, *args, **kwargs)

        with mock.patch("os.mkdir", side_effect=mkdir), mock.patch("os.makedirs", side_effect=makedirs), \
                mock.patch("os.open", side_effect=open_):
            yield created

    def seed_consumed_batch_dir(self, ws: afx.Workspace) -> None:
        """A batch directory that already exists, as after an earlier run: a SYNTHETIC marker and log line (test-only bytes)."""
        ws.batch_dir.mkdir(parents=True)
        (ws.batch_dir / cap.MARKER_NAME).write_bytes(SYNTHETIC_MARKER)
        (ws.batch_dir / cap.REQUESTS_NAME).write_bytes(SYNTHETIC_LOG)

    def run_main(self, ws: afx.Workspace, transport=None, verdict_patch=None):
        """cap.main --execute against the workspace (afx.run_capture), with creation recorded and, optionally, the verdict replaced."""
        transport = transport or fx.FakeTransport(clock=fx.FakeClock())
        before = cache_snapshot(ws)
        with contextlib.ExitStack() as stack:
            if verdict_patch is not None:
                stack.enter_context(verdict_patch)
            created = stack.enter_context(self.creation_recorder(ws))
            code, out, err, factory = afx.run_capture(ws, transport)
        return code, out, err, factory, transport, before, created

    def assert_refused_without_writes(self, ws, code, err, factory, transport, before, created, reason):
        self.assertTrue(code == cap.EXIT_REFUSED, "the capture did not exit 4 <no values>")
        self.assertTrue(NOTICE in err, "no refusal notice <no values>")
        self.assertTrue(f"  - {reason}" in err, "the preserved reason is not named <no values>")
        self.assertTrue((factory.calls, len(transport.calls), self.network_attempts()) == (0, 0, 0), "a network attempt <no values>")
        self.assertTrue(created == [], "a directory or file was created <no values>")
        self.assertTrue(cache_snapshot(ws) == before, "the workspace batch state changed <no values>")


# ---------------------------------------------------------------------------------------------
# (a) a second --execute when the batch directory already exists: the one-time-consumption check
# ---------------------------------------------------------------------------------------------


class ExistingBatchDirectory(Guarded):
    def test_main_refuses_when_the_batch_directory_exists_and_overwrites_nothing(self):
        ws = self.workspace()
        self.assertTrue(ws.gates()["reasons"] == [], "the ISSUED fixture is not otherwise clear <no values>")
        self.seed_consumed_batch_dir(ws)
        code, _out, err, factory, transport, before, created = self.run_main(ws)
        self.assert_refused_without_writes(ws, code, err, factory, transport, before, created, CONSUMED_DIR_REASON)
        self.assertTrue((ws.batch_dir / cap.MARKER_NAME).read_bytes() == SYNTHETIC_MARKER, "the marker was overwritten <no values>")
        self.assertTrue((ws.batch_dir / cap.REQUESTS_NAME).read_bytes() == SYNTHETIC_LOG, "requests.jsonl was overwritten <no values>")
        self.assertFalse((ws.batch_dir / cap.BATCH_RECORD_NAME).exists(), "a batch record was written <no values>")

    def test_an_empty_existing_batch_directory_also_refuses(self):
        ws = self.workspace()
        ws.batch_dir.mkdir(parents=True)
        code, _out, err, factory, transport, before, created = self.run_main(ws)
        self.assert_refused_without_writes(ws, code, err, factory, transport, before, created, CONSUMED_DIR_REASON)
        self.assertTrue(list(ws.batch_dir.iterdir()) == [], "something was written into the batch directory <no values>")

    def test_the_cli_refuses_when_the_batch_directory_exists(self):
        """The runpy CLI path with its defaults: repo_root is the validator's REPO_ROOT, rooted at the workspace (never the real tree)."""
        ws = self.workspace()
        self.seed_consumed_batch_dir(ws)
        clock = fx.FakeClock()
        factory = afx.CountingFactory(fx.FakeTransport(clock=clock))
        before = cache_snapshot(ws)
        err = io.StringIO()
        with afx.validator_rooted_at(ws.root), mock.patch.object(cap.pilot, "build_real_transport", factory), \
                mock.patch("time.monotonic", clock), mock.patch("time.sleep", clock.sleep), \
                mock.patch.object(cap.pilot, "_now", fx.fake_now(clock)), \
                mock.patch.object(sys, "argv", [str(SCRIPT), "--execute", "--confirm-batch", BATCH]), \
                self.creation_recorder(ws) as created, contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(err):
            self.assertTrue(Path(vm.REPO_ROOT).resolve() == ws.root.resolve(), "the CLI default root is not the workspace <no values>")
            with self.assertRaises(SystemExit) as raised:
                runpy.run_path(str(SCRIPT), run_name="__main__")
        self.assert_refused_without_writes(ws, raised.exception.code, err.getvalue(), factory, factory.transport, before, created,
                                           CONSUMED_DIR_REASON)
        self.assertTrue((ws.batch_dir / cap.MARKER_NAME).read_bytes() == SYNTHETIC_MARKER, "the marker was overwritten <no values>")

    def test_control_without_the_directory_the_same_workspace_proceeds(self):
        """Discriminating control: the identical ISSUED fixture with no batch directory reaches the stub transport."""
        ws = self.workspace()
        clock = fx.FakeClock()
        transport = fx.FakeTransport(clock=clock)
        code, _out, _err, factory = afx.run_capture(ws, transport, clock=clock)
        self.assertTrue((code, factory.calls, len(transport.calls), self.network_attempts()) == (cap.EXIT_OK, 1, 12, 0), "<no values>")


# ---------------------------------------------------------------------------------------------
# (b) an entry in the EXECUTED state, or marked CONSUMED
# ---------------------------------------------------------------------------------------------


class ExecutedOrConsumedEntry(Guarded):
    def executed(self, manifest):
        _entry(manifest)["batch_state"] = "EXECUTED"

    def consumed(self, manifest):
        _entry(manifest)["execution"] = {"consumed_state": "CONSUMED"}

    def test_an_executed_or_consumed_entry_refuses(self):
        for label, mutate in (("EXECUTED", self.executed), ("CONSUMED", self.consumed)):
            with self.subTest(state=label):
                ws = self.workspace()
                ws.edit_manifest(mutate)
                self.assertTrue(EXECUTED_REASON in ws.gates()["reasons"], "the preserved check does not refuse <no values>")
                code, _out, err, factory, transport, before, created = self.run_main(ws)
                self.assert_refused_without_writes(ws, code, err, factory, transport, before, created, EXECUTED_REASON)

    def test_the_preserved_check_refuses_on_its_own_with_a_clean_verdict(self):
        """Discriminating: the validator gate is replaced by a clean verdict, so ONLY the preserved manifest check can refuse."""
        for label, mutate in (("EXECUTED", self.executed), ("CONSUMED", self.consumed)):
            with self.subTest(state=label):
                ws = self.workspace()
                ws.edit_manifest(mutate)
                clean = mock.patch.object(cap, "validator_verdict", return_value=([], dict(CLEAN_VERDICT)))
                with clean:
                    self.assertTrue(ws.gates()["reasons"] == [EXECUTED_REASON], "a reason other than the preserved one <no values>")
                code, _out, err, factory, transport, before, created = self.run_main(
                    ws, verdict_patch=mock.patch.object(cap, "validator_verdict", return_value=([], dict(CLEAN_VERDICT))))
                self.assert_refused_without_writes(ws, code, err, factory, transport, before, created, EXECUTED_REASON)


# ---------------------------------------------------------------------------------------------
# (c) a stale order pin
# ---------------------------------------------------------------------------------------------


class StaleOrderPin(Guarded):
    def stale_pin(self, ws):
        ws.edit_manifest(lambda manifest: _entry(manifest)["order"].__setitem__("sha256", "0" * 64))

    def changed_order(self, ws):
        """The order's bytes change after the pin was set (a trailing comment), and the entry is NOT re-pinned."""
        path = ws.root / cap.ORDER_PATH
        path.write_bytes(path.read_bytes() + b"# SYNTHETIC test-only edit after pinning\n")

    def test_a_stale_order_pin_refuses(self):
        for label, make_stale in (("pin replaced", self.stale_pin), ("order edited after pinning", self.changed_order)):
            with self.subTest(case=label):
                ws = self.workspace()
                make_stale(ws)
                self.assertTrue(STALE_PIN_REASON in ws.gates()["reasons"], "the preserved check does not refuse <no values>")
                code, _out, err, factory, transport, before, created = self.run_main(ws)
                self.assert_refused_without_writes(ws, code, err, factory, transport, before, created, STALE_PIN_REASON)

    def test_the_pin_check_refuses_on_its_own_with_a_clean_verdict(self):
        for label, make_stale in (("pin replaced", self.stale_pin), ("order edited after pinning", self.changed_order)):
            with self.subTest(case=label):
                ws = self.workspace()
                make_stale(ws)
                with mock.patch.object(cap, "validator_verdict", return_value=([], dict(CLEAN_VERDICT))):
                    self.assertTrue(ws.gates()["reasons"] == [STALE_PIN_REASON], "a reason other than the preserved one <no values>")
                code, _out, err, factory, transport, before, created = self.run_main(
                    ws, verdict_patch=mock.patch.object(cap, "validator_verdict", return_value=([], dict(CLEAN_VERDICT))))
                self.assert_refused_without_writes(ws, code, err, factory, transport, before, created, STALE_PIN_REASON)


# ---------------------------------------------------------------------------------------------
# (d) a full first run, then a second run in the same workspace
# ---------------------------------------------------------------------------------------------


class SecondRunAfterAFullRun(Guarded):
    def test_the_second_run_is_refused_and_the_marker_is_unchanged(self):
        ws = self.workspace()
        clock = fx.FakeClock()
        first = fx.FakeTransport(clock=clock)
        code, _out, _err, factory = afx.run_capture(ws, first, clock=clock)
        self.assertTrue((code, factory.calls, len(first.calls), self.network_attempts()) == (cap.EXIT_OK, 1, 12, 0), "<no values>")
        marker = (ws.batch_dir / cap.MARKER_NAME).read_bytes()
        record = (ws.batch_dir / cap.BATCH_RECORD_NAME).read_bytes()
        second = fx.FakeTransport(clock=clock)
        code, _out, err, factory, transport, before, created = self.run_main(ws, transport=second)
        self.assert_refused_without_writes(ws, code, err, factory, transport, before, created, CONSUMED_DIR_REASON)
        self.assertTrue((ws.batch_dir / cap.MARKER_NAME).read_bytes() == marker, "the marker changed <no values>")
        self.assertTrue((ws.batch_dir / cap.BATCH_RECORD_NAME).read_bytes() == record, "the batch record changed <no values>")
        self.assertTrue(len(first.calls) == 12, "the first transport was used again <no values>")


if __name__ == "__main__":
    unittest.main()
