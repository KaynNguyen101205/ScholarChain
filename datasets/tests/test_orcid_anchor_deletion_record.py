"""Work order 4K-RET-DSE-11: the scoped deletion record of the EXECUTED orcid-works-anchor batch, and the offline refusal of a
second execution once the batch directory is gone.

Authority: the human order docs/agent-runs/phase-04/phase-4k/20-order-retention-close-and-j03-j04.txt item 1. It authorizes the
human's deletion of exactly the batch directory and the listed private D-1 review copy (record phase-4k/19 section 3), requires
the scoped deletion to be recorded through the reviewed manifest procedure, and requires an offline check that the consumed batch
still refuses before any network or filesystem write.

SYNTHETIC, every case. The deletion blocks below are invented test values (a fixed date, a synthetic approver name and the
tracked batch-record hash), set on IN-MEMORY copies of the tracked manifest or in TEMPORARY WORKSPACE copies
(orcid_anchor_fixtures.Workspace). Since step B the tracked entry carries the human-confirmed block, which the SYNTHETIC cases
overwrite (add_synthetic_deletion) or strip (strip_deletion) in their copies. Nothing under the real datasets/cache is listed,
stat-ed, read or written, and no case depends on whether the real batch directory or review copy exists. Socket-level calls fail
hard and are counted.

The block has the 4I I6 form and rules (test_orcid_works_pilot.py, test_executed_entry_holds_only_c4_items and
test_i6_post_deletion_state_still_refuses_plan_and_execute): exactly date, approver and batch_record_sha256, the hash equal to
batch_record.sha256, admitted only on an EXECUTED entry.

Not duplicated here: test_orcid_anchor_post_run.SecondExecutionRefusedInAWorkspace already runs --execute (main() and the CLI) in
the consumed workspace WITHOUT a deletion block and with the batch directory absent. This module adds --plan in a workspace, every
variant WITH a deletion block, and the variant where the empty datasets/cache/orcid/ parent is left behind.

No-echo rule: an assertion on capture output uses assertTrue/assertFalse with a fixed "<no values>" message.
"""
from __future__ import annotations

import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import builtins
import contextlib
import copy
import datetime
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
import orcid_anchor_fixtures as afx
import orcid_works_fixtures as fx

BATCH = cap.BATCH_ID
SCRIPT = support.SCRIPTS_DIR / "capture_orcid_anchor_batch.py"
REVIEW_COPY = "datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1-d1-review/"
NOTICE = "REFUSED: the execution is not started. No marker was created, no name was resolved, no socket was opened."
REFUSAL_HEADER = "--execute would be REFUSED before anything is created, because:"
PLAN_CLEAR = "Offline gates are clear."
CONSUMED_ENTRY_REASON = "the manifest batch is EXECUTED or CONSUMED: the one execution is used (no resume, no second run)"
CONSUMED_VERDICT_REASON = (f"validator verdict: batch {BATCH} is NOT_EXECUTABLE with 1 blockers (CONSUMED); "
                           "the capture requires NO_VALIDATOR_BLOCKER with zero blockers")
ORCID_SHAPE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]")
SYNTHETIC_DATE = "2026-11-07"
SYNTHETIC_APPROVER = "Synthetic Test Approver"

_REAL_OPEN = builtins.open
_REAL_OS_OPEN = os.open


def _entry(doc: dict) -> dict:
    found = [item for item in doc[vm.API_BATCH_KEY] if item.get("id") == BATCH]
    assert len(found) == 1
    return found[0]


def add_synthetic_deletion(doc: dict) -> dict:
    """SYNTHETIC: the deletion block and the post-deletion note on the entry of this (copied) manifest."""
    entry = _entry(doc)
    entry["deletion"] = {"date": SYNTHETIC_DATE, "approver": SYNTHETIC_APPROVER, "batch_record_sha256": entry["batch_record"]["sha256"]}
    entry["note"] = vm.OA_DELETED_NOTE
    return doc


def strip_deletion(doc: dict) -> dict:
    """The pre-deletion form of the entry: no deletion block and the EXECUTED note (whatever the copied tracked form holds)."""
    entry = _entry(doc)
    entry.pop("deletion", None)
    entry["note"] = vm.OA_NOTES["EXECUTED"]
    return doc


def _issues(doc: dict) -> list:
    return support.validate(doc).issues


def _codes(doc: dict) -> list[str]:
    return sorted({issue.code for issue in _issues(doc)})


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


# ---------------------------------------------------------------------------------------------
# The deletion block: accepted and refused forms (SYNTHETIC, in-memory copies of the tracked manifest)
# ---------------------------------------------------------------------------------------------


class DeletionBlockRules(Guarded):
    def test_the_tracked_entry_records_the_confirmed_deletion(self):
        """Step B (4K-RET-DSE-12): the human confirmed the deletion of exactly the two directories (receipt
        docs/agent-runs/phase-04/phase-4k/gates/retention-close/deletion-apply-1.txt); the entry records it in the I6 form. The
        real --plan with this entry is run read-only by test_orcid_anchor_capture_verdict.ExecutedOnTheRealTree."""
        entry = _entry(support.real_manifest())
        self.assertEqual({"date": "2026-11-08", "approver": "human project owner",
                          "batch_record_sha256": "54eca6fc373b767245d848f54eb0b071460c86c419538672b84ea5595643520f"}, entry["deletion"])
        self.assertEqual(entry["batch_record"]["sha256"], entry["deletion"]["batch_record_sha256"])
        self.assertEqual(vm.OA_DELETED_NOTE, entry["note"])
        self.assertEqual(("EXECUTED", "CONSUMED"), (entry["batch_state"], entry["execution"]["consumed_state"]))

    def test_the_block_has_the_i6_form(self):
        self.assertEqual({"date", "approver", "batch_record_sha256"}, vm.OA_DELETION_KEYS)
        self.assertEqual(vm.OW_DELETION_KEYS, vm.OA_DELETION_KEYS)
        self.assertIn("deletion", vm.OA_BATCH_KEYS)
        self.assertNotIn("deletion", vm.OA_REQUIRED_KEYS)
        self.assertTrue(vm.OA_HASH_PATHS.search(f"{vm.API_BATCH_KEY}[1].deletion.batch_record_sha256"))
        self.assertFalse(vm.OA_HASH_PATHS.search(f"{vm.API_BATCH_KEY}[1].deletion.approver"))

    def test_a_valid_block_on_the_executed_entry_passes_and_changes_no_readiness(self):
        plain = support.validate(support.real_manifest())
        doc = add_synthetic_deletion(support.real_manifest())
        result = support.validate(doc)
        self.assertEqual([], [issue.code for issue in result.issues])
        self.assertEqual(plain.exit_code, result.exit_code)
        self.assertEqual(vm.EXIT_READINESS_BLOCKED, result.exit_code)
        self.assertEqual({source: (item.state, len(item.blockers)) for source, item in plain.readiness.items()},
                         {source: (item.state, len(item.blockers)) for source, item in result.readiness.items()})
        self.assertEqual([("EXECUTED", "NOT_EXECUTABLE", ["CONSUMED"])],
                         [(r.batch_state, r.state, [b.kind for b in r.blockers]) for r in result.batch_readiness])

    def test_other_name_forms_of_the_approver_pass(self):
        for approver in ("human project owner", "A. N. Other-Name", "O'Neill", "x" * 64):
            with self.subTest(approver=approver):
                doc = add_synthetic_deletion(support.real_manifest())
                _entry(doc)["deletion"]["approver"] = approver
                self.assertEqual([], _codes(doc))

    def test_invalid_blocks_are_refused(self):
        def put(key, value):
            return lambda d: d.__setitem__(key, value)

        def whole(value):
            return lambda e: e.__setitem__("deletion", value)

        record_sha = _entry(support.real_manifest())["batch_record"]["sha256"]
        cases = (
            ("not a mapping", whole("deleted"), None, "ORCID_ANCHOR_BAD_DELETION"),
            ("a list", whole([SYNTHETIC_DATE]), None, "ORCID_ANCHOR_BAD_DELETION"),
            ("empty", whole({}), None, "ORCID_ANCHOR_BAD_DELETION"),
            ("null", whole(None), None, "ORCID_ANCHOR_BAD_DELETION"),
            ("approver missing", lambda e: e["deletion"].pop("approver"), None, "ORCID_ANCHOR_BAD_DELETION"),
            ("hash missing", lambda e: e["deletion"].pop("batch_record_sha256"), None, "ORCID_ANCHOR_BAD_DELETION"),
            ("an extra count", lambda e: e["deletion"].__setitem__("files", 5), None, "ORCID_ANCHOR_BAD_DELETION"),
            ("an extra path key", lambda e: e["deletion"].__setitem__("review_copy", REVIEW_COPY), None, "ORCID_ANCHOR_BAD_DELETION"),
            ("a time of day", None, put("date", "2026-11-07T18:00:00Z"), "ORCID_ANCHOR_TIME_IN_GIT"),
            ("a date and a time", None, put("date", "2026-11-07 18:00"), "ORCID_ANCHOR_TIME_IN_GIT"),
            ("another date form", None, put("date", "07/11/2026"), "ORCID_ANCHOR_TIME_IN_GIT"),
            ("an unquoted YAML date", None, put("date", datetime.date(2026, 11, 7)), "ORCID_ANCHOR_TIME_IN_GIT"),
            ("a number", None, put("date", 20261107), "ORCID_ANCHOR_TIME_IN_GIT"),
            ("approver empty", None, put("approver", ""), "MISSING_FIELD"),
            ("approver with a count", None, put("approver", "human, 2 directories"), "MISSING_FIELD"),
            ("approver not text", None, put("approver", 7), "MISSING_FIELD"),
            ("approver too long", None, put("approver", "x" * 65), "MISSING_FIELD"),
            ("hash of another file", None, put("batch_record_sha256", "d" * 64), "ORCID_ANCHOR_BAD_DELETION"),
            ("hash in upper case", None, put("batch_record_sha256", record_sha.upper()), "ORCID_ANCHOR_BAD_DELETION"),
            ("hash truncated", None, put("batch_record_sha256", record_sha[:12]), "ORCID_ANCHOR_BAD_DELETION"),
            ("hash null", None, put("batch_record_sha256", None), "ORCID_ANCHOR_BAD_DELETION"),
            ("batch record absent", lambda e: e.pop("batch_record"), None, "ORCID_ANCHOR_BAD_DELETION"),
            ("pre-deletion note kept", lambda e: e.__setitem__("note", vm.OA_NOTES["EXECUTED"]), None, "ORCID_ANCHOR_BAD_PROSE"),
        )
        for label, mutate_entry, mutate_block, code in cases:
            with self.subTest(case=label):
                doc = add_synthetic_deletion(support.real_manifest())
                entry = _entry(doc)
                if mutate_entry is not None:
                    mutate_entry(entry)
                if mutate_block is not None:
                    mutate_block(entry["deletion"])
                self.assertIn(code, _codes(doc))

    def test_the_post_deletion_note_needs_the_block(self):
        doc = strip_deletion(support.real_manifest())
        self.assertEqual([], _codes(doc))
        _entry(doc)["note"] = vm.OA_DELETED_NOTE
        self.assertIn("ORCID_ANCHOR_BAD_PROSE", _codes(doc))

    def test_a_block_on_a_non_executed_entry_is_refused(self):
        """ISSUED and DRAFT forms of the entry, in memory. Discriminating control: the same form without the block has no
        deletion issue, so the issue comes from the block alone."""
        record_sha = _entry(support.real_manifest())["batch_record"]["sha256"]
        for state in ("ISSUED", "DRAFT"):
            for with_block in (True, False):
                with self.subTest(state=state, block=with_block):
                    doc = support.real_manifest()
                    entry = _entry(doc)
                    entry.update(batch_state=state, note=vm.OA_NOTES[state])
                    entry.pop("execution")
                    entry.pop("batch_record")
                    entry.pop("deletion", None)
                    if state == "DRAFT":
                        entry.pop("issuance")
                    if with_block:
                        entry["deletion"] = {"date": SYNTHETIC_DATE, "approver": SYNTHETIC_APPROVER, "batch_record_sha256": record_sha}
                    found = [(issue.code, issue.path) for issue in _issues(doc) if issue.path.endswith(".deletion")]
                    if with_block:
                        self.assertEqual(1, len(found))
                        self.assertEqual("API_BATCH_BAD_STATE", found[0][0])
                    else:
                        self.assertEqual([], found)

    def test_the_block_never_unlocks_execution(self):
        """A consumed entry stays NOT_EXECUTABLE with the blocker CONSUMED, whatever the block says."""
        doc = add_synthetic_deletion(support.real_manifest())
        for mutate in (lambda e: None, lambda e: e["deletion"].__setitem__("batch_record_sha256", "d" * 64)):
            changed = copy.deepcopy(doc)
            mutate(_entry(changed))
            records = support.validate(changed).batch_readiness
            self.assertEqual(1, len(records))
            self.assertEqual("NOT_EXECUTABLE", records[0].state)
            self.assertIn("CONSUMED", [b.kind for b in records[0].blockers])


# ---------------------------------------------------------------------------------------------
# After the deletion: the consumed batch still refuses --plan and --execute (SYNTHETIC workspace copies only)
# ---------------------------------------------------------------------------------------------


class PostDeletionRefusal(Guarded):
    """Workspace copies of the tracked EXECUTED form, with the batch directory absent (as after the deletion). Variants: with or
    without a SYNTHETIC deletion block, and with the datasets/cache/orcid/ parent absent or left behind empty. During each capture
    call, directory creation, O_CREAT and any write-mode open fail hard, and the workspace tree is compared before and after."""

    def workspace(self, with_deletion: bool, parent_left: bool) -> afx.Workspace:
        ws = afx.Workspace(executed=True)
        self.addCleanup(ws.close)
        ws.edit_manifest(add_synthetic_deletion if with_deletion else strip_deletion)
        if parent_left:
            ws.batch_dir.parent.mkdir(parents=True)
        return ws

    def tree(self, ws) -> dict:
        found = {}
        for directory, dirnames, filenames in os.walk(ws.root):
            for name in dirnames:
                found[os.path.relpath(os.path.join(directory, name), ws.root)] = "dir"
            for name in filenames:
                path = os.path.join(directory, name)
                with _REAL_OPEN(path, "rb") as handle:
                    found[os.path.relpath(path, ws.root)] = hashlib.sha256(handle.read()).hexdigest()
        return found

    @contextlib.contextmanager
    def no_writes(self):
        writes = []

        def guarded_os_open(path, flags, *args, **kwargs):
            if flags & (os.O_CREAT | os.O_WRONLY | os.O_RDWR | os.O_APPEND | os.O_TRUNC):
                writes.append("os.open")
                raise AssertionError("a file was opened for writing")
            return _REAL_OS_OPEN(path, flags, *args, **kwargs)

        def guarded_open(file, mode="r", *args, **kwargs):
            if any(flag in mode for flag in "wax+"):
                writes.append("open")
                raise AssertionError("a file was opened for writing")
            return _REAL_OPEN(file, mode, *args, **kwargs)

        with mock.patch("os.mkdir", side_effect=AssertionError("a directory was created")) as mkdir, \
                mock.patch("os.makedirs", side_effect=AssertionError("a directory was created")) as makedirs, \
                mock.patch("os.open", side_effect=guarded_os_open), mock.patch("builtins.open", guarded_open), \
                mock.patch("io.open", guarded_open), \
                mock.patch.object(cap, "cache_gate_problems", side_effect=AssertionError("the cache gate was reached")) as gate, \
                mock.patch.object(cap, "execute", side_effect=AssertionError("the execution was reached")) as execute:
            yield writes
        self.assertTrue((mkdir.call_count, makedirs.call_count, writes) == (0, 0, []), "a filesystem write was attempted <no values>")
        self.assertTrue((gate.call_count, execute.call_count) == (0, 0), "the cache gate or the execution was reached <no values>")

    def assert_consumed_reasons(self, lines: list[str]) -> None:
        reasons = [line[4:] for line in lines if line.startswith("  - ")]
        self.assertTrue(reasons == [CONSUMED_ENTRY_REASON, CONSUMED_VERDICT_REASON], "the refusal reasons differ <no values>")
        self.assertTrue(sum(reason.startswith("the manifest batch is EXECUTED or CONSUMED") for reason in reasons) == 1,
                        "not exactly one EXECUTED-or-CONSUMED refusal <no values>")

    def variants(self):
        for with_deletion in (False, True):
            for parent_left in (False, True):
                yield with_deletion, parent_left

    def test_the_write_guard_is_not_vacuous(self):
        """Discriminating control: each write form the capture could use fails inside no_writes() (workspace paths only)."""
        ws = self.workspace(False, False)
        for label, probe in (
            ("Path.write_text", lambda: (ws.root / "probe.txt").write_text("SYNTHETIC", encoding="utf-8")),
            ("open for append", lambda: open(ws.root / "probe.txt", "a")),
            ("Path.mkdir", lambda: (ws.root / "probe-dir").mkdir()),
            ("os.makedirs", lambda: os.makedirs(ws.root / "probe-dir" / "inner")),
            ("os.open with O_CREAT", lambda: os.open(ws.root / "probe.bin", os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)),
        ):
            with self.subTest(probe=label):
                with self.assertRaises(AssertionError):
                    with self.no_writes():
                        probe()
                self.assertFalse(os.path.lexists(ws.root / "probe.txt") or os.path.lexists(ws.root / "probe-dir")
                                 or os.path.lexists(ws.root / "probe.bin"))

    def test_preconditions_each_variant_is_valid_consumed_and_has_no_batch_directory(self):
        for with_deletion, parent_left in self.variants():
            with self.subTest(deletion=with_deletion, empty_parent=parent_left):
                ws = self.workspace(with_deletion, parent_left)
                entry = _entry(ws.read_yaml("datasets/dataset-manifest.yaml"))
                self.assertEqual(("EXECUTED", "CONSUMED"), (entry["batch_state"], entry["execution"]["consumed_state"]))
                self.assertEqual(with_deletion, "deletion" in entry)
                self.assertFalse(os.path.lexists(ws.batch_dir))
                self.assertFalse(os.path.lexists(ws.root / REVIEW_COPY))
                self.assertEqual(parent_left, os.path.lexists(ws.batch_dir.parent))
                result = ws.verdict()
                self.assertEqual([], [issue.code for issue in result.issues])
                self.assertEqual([["CONSUMED"]], [[b.kind for b in r.blockers] for r in result.batch_readiness])

    def test_plan_reports_the_consumed_refusal_and_writes_nothing(self):
        for with_deletion, parent_left in self.variants():
            with self.subTest(deletion=with_deletion, empty_parent=parent_left):
                ws = self.workspace(with_deletion, parent_left)
                before = self.tree(ws)
                transport = fx.FakeTransport(clock=fx.FakeClock())
                with self.no_writes():
                    code, out, err, factory = afx.run_capture(ws, transport, argv=["--plan"])
                lines = out.splitlines()
                self.assertTrue(code == cap.EXIT_OK and err == "", "<no values>")
                self.assertTrue(REFUSAL_HEADER in lines and PLAN_CLEAR not in out, "the plan does not refuse <no values>")
                self.assert_consumed_reasons(lines)
                self.assertTrue(f"STRUCTURAL VALIDITY PASS; batch {BATCH} NOT_EXECUTABLE (1 blockers; batch_state=EXECUTED)" in out,
                                "the validator verdict differs <no values>")
                self.assertTrue(ORCID_SHAPE.search(out) is None, "an iD-shaped string was printed <no values>")
                self.assertTrue((factory.calls, len(transport.calls), self.network_attempts()) == (0, 0, 0), "<no values>")
                self.assertEqual(before, self.tree(ws))

    def test_execute_exits_4_before_any_transport_call_and_creates_nothing(self):
        for with_deletion, parent_left in self.variants():
            with self.subTest(deletion=with_deletion, empty_parent=parent_left):
                ws = self.workspace(with_deletion, parent_left)
                before = self.tree(ws)
                transport = fx.FakeTransport(clock=fx.FakeClock())
                with self.no_writes():
                    code, out, err, factory = afx.run_capture(ws, transport)
                self.assertTrue(code == cap.EXIT_REFUSED == 4 and out == "", "the capture did not exit 4 <no values>")
                self.assertTrue(err.split("\n")[0] == NOTICE, "not the pre-marker refusal form <no values>")
                self.assert_consumed_reasons(err.splitlines())
                self.assertFalse("batch directory already exists" in err, "<no values>")
                self.assertTrue((factory.calls, len(transport.calls), self.network_attempts()) == (0, 0, 0), "a network attempt <no values>")
                self.assertFalse(os.path.lexists(ws.batch_dir), "the batch directory was created <no values>")
                self.assertEqual(before, self.tree(ws))

    def test_the_cli_plan_and_execute_refuse_in_the_post_deletion_workspace(self):
        """The runpy CLI path, rooted at the workspace, with the SYNTHETIC deletion block and the batch directory absent."""
        ws = self.workspace(True, False)
        before = self.tree(ws)
        for argv, expected in (([str(SCRIPT), "--plan"], cap.EXIT_OK), ([str(SCRIPT), "--execute", "--confirm-batch", BATCH], cap.EXIT_REFUSED)):
            with self.subTest(mode=argv[1]):
                factory = afx.CountingFactory(fx.FakeTransport(clock=fx.FakeClock()))
                out, err = io.StringIO(), io.StringIO()
                with self.no_writes(), afx.validator_rooted_at(ws.root), mock.patch.object(cap.pilot, "build_real_transport", factory), \
                        mock.patch.object(sys, "argv", argv), contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
                    with self.assertRaises(SystemExit) as raised:
                        runpy.run_path(str(SCRIPT), run_name="__main__")
                self.assertTrue(raised.exception.code == expected, "the CLI exit code differs <no values>")
                self.assert_consumed_reasons((out.getvalue() + err.getvalue()).splitlines())
                self.assertTrue((factory.calls, factory.transport.calls, self.network_attempts()) == (0, [], 0), "<no values>")
        self.assertFalse(os.path.lexists(ws.batch_dir))
        self.assertEqual(before, self.tree(ws))


if __name__ == "__main__":
    unittest.main()
