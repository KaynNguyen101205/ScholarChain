"""Phase 4K work order 4K-POST-DSE-8: the consumed partial execution of orcid-works-anchor-2026-11-06-b1, its tracked projection
fixture, and the offline refusal of a second execution.

Authority: the human order docs/agent-runs/phase-04/phase-4k/15-order-post-run.txt (the human-reported outcome STOPPED /
BODY_OVER_CAP, capture exit 6, CONSUMED; record 01 OK_RECORDED, record 02 stopped on the per-body cap, records 03 to 12 SKIPPED
after the stop). It authorizes offline verification, the K-3c (a) projection of record 01 and this record, and no request.

What is tested, all offline:
  - the EXECUTED record form of the orcid-works-anchor entry (validator rules check_orcid_anchor_execution and helpers);
  - the real-sample kind LIVE_API_ORCID_ANCHOR_PROJECTION_SAMPLE (check_orcid_projection_sample and helpers);
  - the tracked fixture's content against the recomputed 29 anchor DOIs and cohort (the K-3c (a) retention rules) and the
    orcid-work-claim-v1 conformance of every kept work summary (the contract rules of
    modules/core/src/main/scala/scholarchain/domain/OrcidWorkClaims.scala, re-stated here; this is NOT the J02 normalizer);
  - the projection tool's tracked-sample scan, which skips its own fixture directory;
  - a second --execute refused by the gates, in a WORKSPACE COPY of the consumed form only. No test runs --execute against the real
    tree (test_orcid_anchor_real_tree_guard.py checks this statically), and nothing under the real datasets/cache is read.

No-echo rule: an assertion on the fixture's iDs, DOIs or the cohort uses assertTrue/assertFalse with a fixed "<no values>" message.
"""
from __future__ import annotations

import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import contextlib
import copy
import hashlib
import inspect
import io
import json
import os
import re
import runpy
import shutil
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

import dataset_test_support as support
from dataset_test_support import vm

import capture_orcid_anchor_batch as cap
import capture_orcid_works_pilot as pilot
import finalize_orcid_works_pilot as doi_rules
import orcid_anchor_fixtures as afx
import orcid_works_fixtures as fx
import project_orcid_anchor as proj
import select_orcid_works_cohort as base

BATCH = cap.BATCH_ID
SAMPLE_ID = "orcid-anchor-projection-2026-11-06-b1-record-01"
SAMPLE = "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json"
SIDECAR = "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.projection.sidecar.json"
SAMPLE_SHA256 = "5613beff2dc6c2b265f86b87ac9cf1795f73f7bdfd20e084de674ce77074219a"
SIDECAR_SHA256 = "eea61650ef65df8d3c5d3e57a5dae8ea86578784735051ae9eaad561816fc1d6"
BATCH_RECORD_SHA256 = "54eca6fc373b767245d848f54eb0b071460c86c419538672b84ea5595643520f"
ORDER_SHA256 = "8bf5dcda14a059c30cbd2904f8a05b5185cca9fee8393c3581f5f0cdcbb45e6b"
PRIVATE_BODY_SHA256 = "cd5a269905b0c5b60d67979496f772dca9f172f0da5b03396cb60808a5c9f44c"
TOOL_AS_RUN_SHA256 = "6d8d0e64fbdd14a7dc62ff8fa75bae70164964742cb2d2993cd5a03bb8d1e308"
NOTICE = "REFUSED: the execution is not started. No marker was created, no name was resolved, no socket was opened."
CONSUMED_ENTRY_REASON = "the manifest batch is EXECUTED or CONSUMED: the one execution is used (no resume, no second run)"
CONSUMED_VERDICT_REASON = (f"validator verdict: batch {BATCH} is NOT_EXECUTABLE with 1 blockers (CONSUMED); "
                           "the capture requires NO_VALIDATOR_BLOCKER with zero blockers")
ID_RE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]")
TYPE_RE = re.compile(r"[a-z0-9][a-z0-9._-]{0,63}")


def _sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _entry(doc: dict) -> dict:
    found = [item for item in doc[vm.API_BATCH_KEY] if item.get("id") == BATCH]
    assert len(found) == 1
    return found[0]


def _sample(doc: dict) -> dict:
    found = [item for item in doc["real_samples"] if item.get("sample_id") == SAMPLE_ID]
    assert len(found) == 1
    return found[0]


def _codes(doc: dict, samples: dict | None = None) -> list[str]:
    return sorted({issue.code for issue in support.validate(doc, samples).issues})


def _leaves(node, path=()):
    if isinstance(node, dict):
        for key, value in node.items():
            yield from _leaves(value, path + (key,))
    elif isinstance(node, list):
        for value in node:
            yield from _leaves(value, path + ("[]",))
    else:
        yield path, node



# U4 option A2: the manifest now also holds an openalex-venue-year entry whose order the validator reads through _repo_yaml. A
# patched reader substitutes the ORCID anchor order only, at its own path, and leaves every other path to the real reader.
_REAL_REPO_YAML = vm._repo_yaml


def _orcid_order_reader(order):
    return lambda path: order if path == vm.OA_ORDER_PATH else _REAL_REPO_YAML(path)


class Guarded(unittest.TestCase):
    def setUp(self):
        self._guard = fx.start_network_guard()
        self.addCleanup(fx.stop_network_guard, self._guard)


# ---------------------------------------------------------------------------------------------
# The EXECUTED and CONSUMED record of the batch entry
# ---------------------------------------------------------------------------------------------


class ExecutedRecord(Guarded):
    def assert_refused(self, cases, mutate_doc=False):
        for label, mutate, code in cases:
            with self.subTest(case=label):
                doc = support.real_manifest()
                mutate(doc if mutate_doc else _entry(doc))
                self.assertIn(code, _codes(doc))

    def test_the_tracked_record_passes_and_states_the_reported_outcome(self):
        result = support.validate(support.real_manifest())
        self.assertEqual([], [issue.code for issue in result.issues])
        execution = _entry(support.real_manifest())["execution"]
        accounting = execution["accounting"]
        self.assertEqual((1, 0, 1, 10, 2, 12), tuple(accounting[key] for key in ("ok_recorded", "tracked_cap_excluded", "stopped", "skipped", "attempted", "n")))
        self.assertEqual(accounting["n"], accounting["ok_recorded"] + accounting["tracked_cap_excluded"] + accounting["stopped"] + accounting["skipped"])
        self.assertEqual(("STOPPED", "BODY_OVER_CAP", "CONSUMED"), (execution["run_state"], execution["ended_by"], execution["consumed_state"]))
        self.assertEqual({"ok_recorded": [1], "stopped": {"record": 2, "outcome": "BODY_OVER_CAP"},
                          "skipped": {"first": 3, "last": 12, "reason": "AFTER_STOP"}}, execution["records"])
        self.assertEqual(BATCH_RECORD_SHA256, _entry(support.real_manifest())["batch_record"]["sha256"])
        self.assertEqual(["CONSUMED"], [b.kind for b in result.batch_readiness[0].blockers])

    def test_the_vocabulary_is_the_capture_vocabulary(self):
        self.assertEqual(tuple(pilot.STOP_PRECEDENCE), vm.OA_STOP_OUTCOMES)
        self.assertEqual(tuple(pilot.SKIP_REASONS), vm.OA_SKIP_REASONS)
        returned = set(re.findall(r'return "([A-Z_]+)"', inspect.getsource(pilot.Capture.run_state)))
        self.assertEqual(returned, set(vm.OA_RUN_STATES))
        self.assertIs(cap.Capture.run_state, pilot.Capture.run_state)
        self.assertEqual(f"{vm.OA_CACHE_DIR}{cap.BATCH_RECORD_NAME}", vm.OA_BATCH_RECORD_PATH)

    def test_the_order_stays_issued_and_unchanged_since_the_run(self):
        raw = (support.REPO_ROOT / vm.OA_ORDER_PATH).read_bytes()
        self.assertEqual(ORDER_SHA256, _sha(raw), "the order changed since the batch record pinned it")
        self.assertEqual("ISSUED", vm.load_yaml_strict(raw.decode("utf-8"))["order_status"])
        self.assertEqual({"path": vm.OA_ORDER_PATH, "sha256": ORDER_SHA256}, _entry(support.real_manifest())["order"])

    def test_an_accounting_violation_is_refused(self):
        def acc(**values):
            return lambda e: e["execution"]["accounting"].update(values)

        self.assert_refused((
            ("identity broken", acc(skipped=9), "ORCID_ANCHOR_BAD_ACCOUNTING"),
            ("attempted not recorded plus stopped", acc(attempted=12), "ORCID_ANCHOR_BAD_ACCOUNTING"),
            ("two stops", acc(stopped=2, skipped=9), "ORCID_ANCHOR_BAD_ACCOUNTING"),
            ("n eleven", acc(n=11, skipped=9), "ORCID_ANCHOR_BAD_ACCOUNTING"),
            ("a count as text", acc(skipped="10"), "ORCID_ANCHOR_BAD_ACCOUNTING"),
            ("a negative count", acc(tracked_cap_excluded=-1, skipped=11), "ORCID_ANCHOR_BAD_ACCOUNTING"),
            ("an extra count", acc(retried=0), "ORCID_ANCHOR_BAD_ACCOUNTING"),
            ("a count dropped", lambda e: e["execution"]["accounting"].pop("attempted"), "ORCID_ANCHOR_BAD_ACCOUNTING"),
        ))

    def test_records_that_disagree_are_refused(self):
        def rec(**values):
            return lambda e: e["execution"]["records"].update(values)

        self.assert_refused((
            ("a record twice", rec(ok_recorded=[1, 2]), "ORCID_ANCHOR_BAD_EXECUTION"),
            ("a gap", rec(skipped={"first": 4, "last": 12, "reason": "AFTER_STOP"}), "ORCID_ANCHOR_BAD_EXECUTION"),
            ("records out of order", rec(ok_recorded=[3], skipped={"first": 4, "last": 12, "reason": "AFTER_STOP"}), "ORCID_ANCHOR_BAD_EXECUTION"),
            ("the stop not a stop outcome", rec(stopped={"record": 2, "outcome": "OK_RECORDED"}), "ORCID_ANCHOR_BAD_EXECUTION"),
            ("the stop reason dropped", rec(stopped={"record": 2}), "ORCID_ANCHOR_BAD_EXECUTION"),
            ("another skip reason after a stop", rec(skipped={"first": 3, "last": 12, "reason": "CUMULATIVE_CAP_PRECHECK"}), "ORCID_ANCHOR_BAD_EXECUTION"),
            ("ended_by other than the stop", lambda e: e["execution"].__setitem__("ended_by", "TIMEOUT"), "ORCID_ANCHOR_BAD_EXECUTION"),
            ("a stop with run state COMPLETE", lambda e: e["execution"].__setitem__("run_state", "COMPLETE"), "ORCID_ANCHOR_BAD_EXECUTION"),
            ("an unknown run state", lambda e: e["execution"].__setitem__("run_state", "PARTIAL"), "ORCID_ANCHOR_BAD_EXECUTION"),
            ("an unknown ended_by", lambda e: e["execution"].__setitem__("ended_by", "OVERSIZE"), "ORCID_ANCHOR_BAD_EXECUTION"),
            ("records disagree with the accounting", lambda e: (e["execution"]["records"].update(
                ok_recorded=[1, 2], stopped={"record": 3, "outcome": "BODY_OVER_CAP"}, skipped={"first": 4, "last": 12, "reason": "AFTER_STOP"})),
             "ORCID_ANCHOR_BAD_EXECUTION"),
            ("ordinal 13", rec(skipped={"first": 3, "last": 13, "reason": "AFTER_STOP"}), "ORCID_ANCHOR_BAD_EXECUTION"),
            ("an extra records field", rec(retried=[]), "ORCID_ANCHOR_BAD_EXECUTION"),
            ("a stop with no stopping record", rec(stopped=None, skipped={"first": 2, "last": 12, "reason": "AFTER_STOP"}), "ORCID_ANCHOR_BAD_EXECUTION"),
        ))

    def test_the_form_is_refused_when_incomplete_or_timed(self):
        self.assert_refused((
            ("execution absent", lambda e: e.pop("execution"), "API_BATCH_EXECUTION_MISSING"),
            ("batch record absent", lambda e: e.pop("batch_record"), "MISSING_FIELD"),
            ("a field missing", lambda e: e["execution"].pop("human_report"), "MISSING_FIELD"),
            ("an extra field", lambda e: e["execution"].__setitem__("exit_code", 6), "ORCID_ANCHOR_UNKNOWN_KEY"),
            ("a time of day", lambda e: e["execution"].__setitem__("date", "2026-11-07T17:01:02Z"), "ORCID_ANCHOR_TIME_IN_GIT"),
            ("not consumed", lambda e: e["execution"].__setitem__("consumed_state", "UNCONSUMED"), "API_BATCH_BAD_STATE"),
            ("report does not hash", lambda e: e["execution"]["human_report"].__setitem__("sha256", "5" * 64), "API_BATCH_HASH_MISMATCH"),
            ("report outside docs/agent-runs", lambda e: e["execution"].__setitem__("human_report", {"path": vm.OA_ORDER_PATH, "sha256": ORDER_SHA256}), "BAD_PATH"),
            ("batch record elsewhere", lambda e: e["batch_record"].__setitem__("path", "datasets/cache/orcid/other/batch-record.json"), "BAD_PATH"),
            ("batch record with a time", lambda e: e["batch_record"].__setitem__("finished_at", "2026-11-07"), "MISSING_FIELD"),
            ("batch record hash not hex", lambda e: e["batch_record"].__setitem__("sha256", "54eca6fc"), "MALFORMED_INTEGRITY"),
            ("execution on an ISSUED entry", lambda e: e.update(batch_state="ISSUED", note=vm.OA_NOTES["ISSUED"]), "API_BATCH_BAD_STATE"),
            ("note of the ISSUED state", lambda e: e.__setitem__("note", vm.OA_NOTES["ISSUED"]), "ORCID_ANCHOR_BAD_PROSE"),
        ))

    def test_result_words_stay_out_of_every_free_text_field(self):
        self.assert_refused((
            ("outcome in the note", lambda e: e.__setitem__("note", vm.OA_NOTES["EXECUTED"] + " BODY_OVER_CAP"), "ORCID_ANCHOR_PER_REQUEST_FIELD"),
            ("skip reason in a statement", lambda e: e["statements"].append("records 03 to 12 AFTER_STOP"), "ORCID_ANCHOR_PER_REQUEST_FIELD"),
            ("outcome in a non-coded execution field", lambda e: e["execution"].__setitem__("run_state", "BODY_OVER_CAP"), "ORCID_ANCHOR_PER_REQUEST_FIELD"),
            ("an HTTP status", lambda e: e["statements"].append("record 02 got HTTP 200"), "ORCID_ANCHOR_PER_REQUEST_FIELD"),
            ("a raw iD", lambda e: e["execution"].__setitem__("ended_by", fx.synthetic_id(8)), "ORCID_ANCHOR_RAW_ID"),
            ("a body hash", lambda e: e["execution"]["records"]["stopped"].__setitem__("outcome", "b" * 64), "ORCID_ANCHOR_HASH_NOT_ALLOWED"),
        ))

    def test_the_binding_keeps_the_order_issued_and_dec3_in_step(self):
        order = vm.load_yaml_strict((support.REPO_ROOT / vm.OA_ORDER_PATH).read_text(encoding="utf-8"))
        executed_order = dict(copy.deepcopy(order), order_status="EXECUTED")
        with mock.patch.object(vm, "_repo_yaml", _orcid_order_reader(executed_order)):
            self.assertIn("ORCID_ANCHOR_ORDER_BINDING", _codes(support.real_manifest()))
        with mock.patch.object(vm, "_repo_yaml", _orcid_order_reader(copy.deepcopy(order))):
            self.assertEqual([], _codes(support.real_manifest()))
        doc = support.real_manifest()
        doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]["scoped_choice"]["k3_decision"]["new_batch"]["batch_state"] = "ISSUED"
        self.assertIn("ORCID_ANCHOR_DECISION_MISMATCH", _codes(doc))

    def test_discriminating_controls_other_admissible_executed_forms(self):
        """Forms a different single run could have produced pass the rules; only the tracked one is recorded."""
        def complete(e):
            e["execution"].update(run_state="COMPLETE", ended_by="NONE", records={"ok_recorded": list(range(1, 13)), "stopped": None, "skipped": None},
                                  accounting={"n": 12, "ok_recorded": 12, "tracked_cap_excluded": 0, "stopped": 0, "skipped": 0, "attempted": 12})

        def precheck(e):
            e["execution"].update(run_state="ENDED_BY_SKIP", ended_by="CUMULATIVE_CAP_PRECHECK",
                                  records={"ok_recorded": [1, 2], "stopped": None, "skipped": {"first": 3, "last": 12, "reason": "CUMULATIVE_CAP_PRECHECK"}},
                                  accounting={"n": 12, "ok_recorded": 2, "tracked_cap_excluded": 0, "stopped": 0, "skipped": 10, "attempted": 2})

        def capped(e):
            e["execution"]["accounting"].update(ok_recorded=0, tracked_cap_excluded=1)

        def interrupted(e):
            e["execution"].update(run_state="INTERRUPTED_OR_FAILED", ended_by="INTERRUPTED",
                                  records={"ok_recorded": [1], "stopped": {"record": 2, "outcome": "INTERRUPTED"},
                                           "skipped": {"first": 3, "last": 12, "reason": "AFTER_STOP"}})

        for label, mutate in (("complete", complete), ("ended by the pre-check", precheck), ("record 01 over the tracked cap", capped),
                              ("interrupted during record 02", interrupted)):
            with self.subTest(case=label):
                doc = support.real_manifest()
                mutate(_entry(doc))
                self.assertEqual([], [code for code in _codes(doc) if code.startswith(("ORCID_ANCHOR_", "API_BATCH_"))])


# ---------------------------------------------------------------------------------------------
# The real-sample kind LIVE_API_ORCID_ANCHOR_PROJECTION_SAMPLE
# ---------------------------------------------------------------------------------------------


class ProjectionSampleRules(Guarded):
    def assert_refused(self, cases):
        for label, mutate, code in cases:
            with self.subTest(case=label):
                doc = support.real_manifest()
                mutate(_sample(doc))
                self.assertIn(code, _codes(doc))

    def test_the_registered_fixture_is_the_verified_staged_output(self):
        sample = _sample(support.real_manifest())
        self.assertEqual(vm.OP_SAMPLE_KIND, sample["sample_kind"])
        self.assertEqual((SAMPLE, SIDECAR), (sample["path"], sample["sidecar_path"]))
        self.assertEqual(SAMPLE_SHA256, _sha((support.REPO_ROOT / SAMPLE).read_bytes()))
        self.assertEqual(SIDECAR_SHA256, _sha((support.REPO_ROOT / SIDECAR).read_bytes()))
        provenance = sample["provenance"]
        self.assertEqual((BATCH_RECORD_SHA256, ORDER_SHA256, PRIVATE_BODY_SHA256, TOOL_AS_RUN_SHA256, 1, "2026-11-07"),
                         tuple(provenance[key] for key in ("batch_record_sha256", "order_sha256", "private_body_sha256",
                                                           "projection_tool_sha256", "record_ordinal", "retrieval_date")))
        self.assertEqual((1, 1, 3), (provenance["kept_group_count"], provenance["kept_work_summary_count"], provenance["non_anchor_group_count"]))
        self.assertEqual("DECIDED", sample["redistribution_review"]["status"])
        sizes = {path: len(data) for path, data in support.samples().items()}
        self.assertTrue(sizes[SAMPLE] <= vm.MAX_BYTES_PER_SAMPLE_FILE and sizes[SIDECAR] <= vm.MAX_BYTES_PER_SAMPLE_FILE)
        self.assertTrue(sum(sizes.values()) <= vm.MAX_TOTAL_SAMPLE_BYTES)
        self.assertEqual({SAMPLE, SIDECAR}, {path for path in sizes if path.startswith(vm.OP_SAMPLES_PREFIX)})

    def test_labels_paths_and_scope_are_refused_when_wrong(self):
        self.assert_refused((
            ("linkage claimed", lambda s: s.__setitem__("counts_as_real_linkage", True), "ORCID_PROJECTION_MISLABELLED"),
            ("identity claimed", lambda s: s.__setitem__("is_authenticated_identity", True), "ORCID_PROJECTION_MISLABELLED"),
            ("match verdict claimed", lambda s: s.__setitem__("is_researcher_match_verdict", True), "ORCID_PROJECTION_MISLABELLED"),
            ("other label", lambda s: s.__setitem__("label", "REAL_ORCID_CSV_LOOKUP_SAMPLE"), "ORCID_PROJECTION_MISLABELLED"),
            ("other kind under the prefix", lambda s: s.__setitem__("sample_kind", vm.ORCID_SAMPLE_KIND), "ORCID_PROJECTION_MISLABELLED"),
            ("sidecar outside the prefix", lambda s: s.__setitem__("sidecar_path", "datasets/samples/orcid-csv/orcid-csv-lookup.meta.json"), "ORCID_PROJECTION_BAD_PATH"),
            ("other rule version", lambda s: s["provenance"].__setitem__("rule_version", "orcid-anchor-projection-v2"), "ORCID_PROJECTION_BAD_SCOPE"),
            ("other decision", lambda s: s["provenance"].__setitem__("decision", "K-3c (b)"), "ORCID_PROJECTION_BAD_SCOPE"),
            ("other anchor list", lambda s: s["provenance"].__setitem__("anchor_doi_list_sha256", "a" * 64), "ORCID_PROJECTION_BAD_SCOPE"),
            ("an unknown provenance key", lambda s: s["provenance"].__setitem__("title_count", 1), "ORCID_PROJECTION_UNKNOWN_KEY"),
            ("a release key", lambda s: s["provenance"].__setitem__("release", "x"), "API_BATCH_RELEASE_ATTRIBUTION"),
            ("a time of day", lambda s: s["provenance"].__setitem__("retrieval_date", "2026-11-07T17:01:02Z"), "ORCID_ANCHOR_TIME_IN_GIT"),
            ("record 13", lambda s: s["provenance"].__setitem__("record_ordinal", 13), "WRONG_TYPE"),
            ("review undecided", lambda s: s["redistribution_review"].__setitem__("status", "PENDING"), "MISSING_EVIDENCE"),
        ))

    def test_disagreement_with_the_files_or_the_batch_is_refused(self):
        self.assert_refused((
            ("sample hash", lambda s: s["provenance"].__setitem__("sample_sha256", "c" * 64), "ORCID_PROJECTION_HASH_MISMATCH"),
            ("sample size", lambda s: s["provenance"].__setitem__("sample_bytes", 3210), "ORCID_PROJECTION_HASH_MISMATCH"),
            ("sidecar hash", lambda s: s["provenance"].__setitem__("sidecar_sha256", "c" * 64), "ORCID_PROJECTION_HASH_MISMATCH"),
            ("batch-record hash", lambda s: s["provenance"].__setitem__("batch_record_sha256", "d" * 64), "ORCID_PROJECTION_DISAGREES_WITH_BATCH"),
            ("order hash", lambda s: s["provenance"].__setitem__("order_sha256", "d" * 64), "ORCID_PROJECTION_DISAGREES_WITH_BATCH"),
            ("retrieval date", lambda s: s["provenance"].__setitem__("retrieval_date", "2026-11-06"), "ORCID_PROJECTION_DISAGREES_WITH_BATCH"),
            ("the stopped record", lambda s: s["provenance"].__setitem__("record_ordinal", 2), "ORCID_PROJECTION_DISAGREES_WITH_BATCH"),
            ("a skipped record", lambda s: s["provenance"].__setitem__("record_ordinal", 7), "ORCID_PROJECTION_DISAGREES_WITH_BATCH"),
            ("other batch", lambda s: s["provenance"].__setitem__("capture_batch_id", "orcid-works-pilot-2026-11-05-b1"), "REAL_SAMPLE_BEFORE_EXECUTION"),
            ("body hash differs from the sidecar", lambda s: s["provenance"].__setitem__("private_body_sha256", "e" * 64), "ORCID_PROJECTION_BAD_CONTENT"),
            ("counts differ from the sidecar", lambda s: s["provenance"].__setitem__("non_anchor_group_count", 2), "ORCID_PROJECTION_BAD_CONTENT"),
        ))
        doc = support.real_manifest()
        _entry(doc).update(batch_state="ISSUED", note=vm.OA_NOTES["ISSUED"])
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", _codes(doc))

    def test_content_breaking_the_retention_rules_is_refused(self):
        """Altered copies of the fixture IN MEMORY, each re-pinned so only the content rule fires."""
        real = support.samples()
        document = json.loads(real[SAMPLE])
        sidecar = json.loads(real[SIDECAR])

        def other_id(d, s):
            d["group"][0]["work-summary"][0]["source"]["source-orcid"] = {"uri": "x", "path": fx.synthetic_id(7), "host": "orcid.org"}

        def timed(d, s):
            d["group"][0]["last-modified-date"] = {"value": "2026-11-07 17:01"}

        def private(d, s):
            d["group"][0]["work-summary"][0]["visibility"] = "limited"

        def sentinel_holder(d, s):
            s["records"][0]["holder"] = proj.SENTINEL

        def two_groups(d, s):
            d["group"].append(copy.deepcopy(d["group"][0]))

        def wrong_holder_path(d, s):
            d["path"] = f"/{fx.synthetic_id(6)}/works"

        for label, mutate in (("another person's iD", other_id), ("a time of day", timed), ("a non-public summary", private),
                              ("the sentinel as holder", sentinel_holder), ("a group not in the counts", two_groups),
                              ("a works path for another iD", wrong_holder_path)):
            with self.subTest(case=label):
                d, s = copy.deepcopy(document), copy.deepcopy(sidecar)
                mutate(d, s)
                samples = dict(real)
                samples[SAMPLE] = proj.encode(d)
                samples[SIDECAR] = proj.encode(s)
                doc = support.real_manifest()
                provenance = _sample(doc)["provenance"]
                provenance.update(sample_sha256=_sha(samples[SAMPLE]), sample_bytes=len(samples[SAMPLE]),
                                  sidecar_sha256=_sha(samples[SIDECAR]), sidecar_bytes=len(samples[SIDECAR]))
                codes = _codes(doc, samples)
                self.assertIn("ORCID_PROJECTION_BAD_CONTENT", codes)
                self.assertNotIn("ORCID_PROJECTION_HASH_MISMATCH", codes)

    def test_an_unregistered_file_under_the_prefix_is_refused(self):
        samples = dict(support.samples())
        samples[vm.OP_SAMPLES_PREFIX + "record-02.projection.json"] = b"{}\n"
        self.assertIn("UNREGISTERED_SAMPLE_FILE", _codes(support.real_manifest(), samples))


# ---------------------------------------------------------------------------------------------
# The tracked fixture against the recomputed anchors and cohort, and against orcid-work-claim-v1
# ---------------------------------------------------------------------------------------------


def _doi_status(distinct: int, malformed: int) -> str:
    """OrcidDoiStatus.of (OrcidWorkClaims.scala)."""
    return "CONFLICT" if distinct >= 2 else "MALFORMED" if malformed >= 1 else "ONE" if distinct == 1 else "NONE"


def _party_kind(source: dict, client_key: str, orcid_key: str, holder: str, origin: bool):
    """OrcidSourceKind.classify and OrcidAssertionOriginKind.classify: (kind, None) or (None, problem)."""
    client = source.get(client_key) is not None
    member = source.get(orcid_key)
    path = member.get("path") if isinstance(member, dict) else None
    if member is not None and not isinstance(path, str):
        return None, "an ORCID branch with no path"
    if path is not None and client:
        return None, "both branches stated"
    if path is not None:
        if not (ID_RE.fullmatch(path) and base.mod11_2_valid(path)):
            return None, "an ORCID path that is not a bare valid iD"
        return ("HOLDER_OWN_ID" if path == holder else "OTHER_ORCID_ID"), None
    if origin and not client:
        return "IMPLIED", None
    return ("CLIENT" if client else "ABSENT"), None


def derive_claim_fields(summary: dict, holder: str, ordinal: int) -> tuple[dict, list[str]]:
    """The orcid-work-claim-v1 fields of one kept work summary by the contract rules (summarize, classify, fromProvider, validate).
    NOT the J02 normalizer: a conformance check that every field is derivable and admissible."""
    problems: list[str] = []
    entries = (summary.get("external-ids") or {}).get("external-id") or []
    dois: list[str] = []
    malformed = non_self = 0
    types: set = set()
    for entry in entries:
        id_type, value, relationship = entry.get("external-id-type"), entry.get("external-id-value"), entry.get("external-id-relationship")
        if not isinstance(id_type, str):
            problems.append("externalIds idType")
            continue
        if id_type == "doi" and relationship == "self":
            normalized = doi_rules.normalize_doi(value) if isinstance(value, str) else None
            if normalized is None:
                malformed += 1
            elif normalized not in dois:
                dois.append(normalized)
        elif id_type == "doi":
            non_self += 1
        elif relationship == "self":
            if TYPE_RE.fullmatch(id_type):
                types.add(id_type)
            else:
                problems.append("externalIds idType")
    status = _doi_status(len(dois), malformed)
    source = summary.get("source") or {}
    source_kind, p1 = _party_kind(source, "source-client-id", "source-orcid", holder, origin=False)
    origin_kind, p2 = _party_kind(source, "assertion-origin-client-id", "assertion-origin-orcid", holder, origin=True)
    problems += [p for p in (p1, p2) if p]
    if summary.get("visibility") != "public":
        problems.append("visibility")
    date = summary.get("publication-date")
    year_node = date.get("year") if isinstance(date, dict) else None
    year_value = year_node.get("value") if isinstance(year_node, dict) else None
    year = None
    if year_value is not None:
        if isinstance(year_value, str) and re.fullmatch(r"[0-9]{4}", year_value) and int(year_value) >= 1000:
            year = int(year_value)
        else:
            problems.append("year")
    doi = dois[0] if status == "ONE" else None
    if doi is not None and doi_rules.normalize_doi(doi) != doi:
        problems.append("doi form")
    if not (ID_RE.fullmatch(holder) and base.mod11_2_valid(holder)) or holder == proj.SENTINEL:
        problems.append("orcid")
    if ordinal < 1:
        problems.append("putCodeOrdinal")
    fields = {"orcid": holder, "putCodeOrdinal": ordinal, "doiStatus": status, "doi": doi, "selfDoiDistinctCount": len(dois),
              "selfDoiMalformedCount": malformed, "nonSelfDoiCount": non_self,
              "externalIdTypes": sorted(types, key=lambda t: t.encode("utf-8")), "sourceKind": source_kind,
              "assertionOriginKind": origin_kind, "visibility": "public", "year": year}
    return fields, problems


class TrackedFixtureContent(Guarded):
    @classmethod
    def setUpClass(cls):
        cls.document = json.loads((support.REPO_ROOT / SAMPLE).read_bytes())
        cls.sidecar = json.loads((support.REPO_ROOT / SIDECAR).read_bytes())
        cls.selection = afx.selection()
        cls.holder = cls.selection.members[0]  # record 01 is the first member in frozen cohort order

    def strings(self):
        return [(path, value) for path, value in _leaves(self.document) if isinstance(value, str)]

    def test_the_holder_is_record_01_and_the_only_id_besides_the_sentinel(self):
        self.assertTrue(self.sidecar["records"][0]["holder"] == self.holder, "the holder is not record 01 <no values>")
        for name in (SAMPLE, SIDECAR):
            found = set(ID_RE.findall((support.REPO_ROOT / name).read_text(encoding="utf-8")))
            self.assertTrue(found <= {self.holder, proj.SENTINEL}, "an iD other than the holder and the sentinel <no values>")
        self.assertTrue(self.document["path"] == f"/{self.holder}/works", "<no values>")

    def test_only_anchor_dois_appear_and_every_kept_group_names_one(self):
        anchors = self.selection.anchors
        for _path, value in self.strings():
            normalized = doi_rules.normalize_doi(value)
            if normalized is not None:
                self.assertTrue(normalized in anchors or normalized.startswith(proj.RESERVED_PREFIX), "a non-anchor DOI appears <no values>")
        for group in self.document["group"]:
            values = [v for item in proj._all_external_ids({"group": [group]}) for v in proj._strings_of(item)]
            self.assertTrue(any(doi_rules.normalize_doi(v) in anchors for v in values), "a kept group names no anchor DOI <no values>")

    def test_every_string_is_a_token_a_kept_value_or_a_holder_echo(self):
        anchors = self.selection.anchors
        holder_paths = {f"/{self.holder}/works", self.holder, proj.SENTINEL}
        uris = {proj.ORCID_URI + self.holder, proj.ORCID_URI + proj.SENTINEL}
        for path, value in self.strings():
            key = path[-1]
            normalized = doi_rules.normalize_doi(value)
            admitted = (value.startswith(proj.TOKEN_PREFIX) or value.startswith(proj.MALFORMED_PREFIX)
                        or (normalized is not None and (normalized in anchors or normalized.startswith(proj.RESERVED_PREFIX)))
                        or (key == "path" and (value in holder_paths or re.fullmatch(rf"/{re.escape(self.holder)}/work/[0-9]+", value)))
                        or (key == "uri" and value in uris) or (key == "host" and value == proj.ORCID_HOST)
                        or (key == "visibility" and value == "public")
                        or (key in ("external-id-relationship", "external-id-type", "type") and TYPE_RE.fullmatch(value))
                        or (key == "value" and len(path) > 1 and path[-2] == "year" and re.fullmatch(r"[0-9]{4}", value)))
            self.assertTrue(admitted, f"an unadmitted string kind at {'/'.join(path)} <no values>")
        self.assertFalse(any(type(v) is int and v > 10_000 and v % proj.DAY_MS != 0 for _p, v in _leaves(self.document)),
                         "an integer that is neither an ordinal nor a UTC midnight <no values>")

    def test_every_kept_work_summary_conforms_to_orcid_work_claim_v1(self):
        claims = []
        ordinals: dict = {}
        for group in self.document["group"]:
            for summary in group.get("work-summary") or []:
                ordinal = ordinals.setdefault(summary.get("put-code"), len(ordinals) + 1)
                fields, problems = derive_claim_fields(summary, self.holder, ordinal)
                self.assertTrue(problems == [], f"an inadmissible claim field: {problems} <no values>")
                claims.append(fields)
        self.assertEqual(self.sidecar["records"][0]["keptWorkSummaryCount"], len(claims))
        self.assertEqual(1, len(claims))
        claim = claims[0]
        self.assertEqual(("ONE", 1, 0), (claim["doiStatus"], claim["putCodeOrdinal"], claim["selfDoiMalformedCount"]))
        self.assertTrue(claim["doi"] in self.selection.anchors, "the claim DOI is not a joinable anchor DOI <no values>")
        self.assertIn(claim["sourceKind"], ("CLIENT", "HOLDER_OWN_ID", "OTHER_ORCID_ID", "ABSENT"))
        self.assertIn(claim["assertionOriginKind"], ("CLIENT", "HOLDER_OWN_ID", "OTHER_ORCID_ID", "IMPLIED"))
        self.assertTrue(claim["year"] is None or 1000 <= claim["year"] <= 9999)

    def test_the_contract_derivation_classifies_each_status(self):
        """The re-stated rules discriminate: NONE, CONFLICT and MALFORMED summaries are classified as the contract table says."""
        holder = afx.holder()
        cases = (([], "NONE"), ([afx.ext(afx.SYNTHETIC_ANCHOR), afx.ext(afx.SYNTHETIC_ANCHOR_TWO)], "CONFLICT"),
                 ([afx.ext("not a doi"), afx.ext(afx.SYNTHETIC_ANCHOR)], "MALFORMED"),
                 ([afx.ext(afx.SYNTHETIC_ANCHOR, relationship="part-of")], "NONE"), ([afx.ext(afx.SYNTHETIC_ANCHOR.upper())], "ONE"))
        for ids, status in cases:
            with self.subTest(status=status):
                fields, problems = derive_claim_fields(afx.summary(holder, ids, 1), holder, 1)
                self.assertEqual(([], status), (problems, fields["doiStatus"]))
        _fields, problems = derive_claim_fields(afx.summary(holder, [], 1, visibility="limited"), holder, 1)
        self.assertIn("visibility", problems)

    def test_the_sidecar_is_the_tools_own_output(self):
        record = dict(self.sidecar["records"][0])
        rebuilt = proj.sidecar(self.sidecar["order"], [record], self.selection.anchors, self.selection.cohort_sha256)
        self.assertTrue(proj.encode(rebuilt) == (support.REPO_ROOT / SIDECAR).read_bytes(), "the sidecar is not the tool's output <no values>")
        self.assertEqual(proj.encode(self.document), (support.REPO_ROOT / SAMPLE).read_bytes())

    def test_coverage_figures(self):
        """Coverage with explicit denominators: 1 retained claim of 1 kept summary; 1 of 29 anchor DOIs; 1 of 29 DBLP anchor works;
        1 of 12 iDs observed, 1 stopped, 10 skipped; the 11 unobserved stay unresolved."""
        anchors = self.selection.anchors
        matched = {doi_rules.normalize_doi(v) for item in proj._all_external_ids(self.document) for v in proj._strings_of(item)} & anchors
        self.assertTrue((len(matched), len(anchors), self.selection.funnel["anchor_works"]) == (1, 29, 29), "<no values>")
        accounting = _entry(support.real_manifest())["execution"]["accounting"]
        self.assertEqual((1, 1, 10, 12), (accounting["ok_recorded"], accounting["stopped"], accounting["skipped"], accounting["n"]))
        self.assertEqual(3, self.sidecar["records"][0]["nonAnchorGroupCount"])


# ---------------------------------------------------------------------------------------------
# The projection tool's tracked-sample scan
# ---------------------------------------------------------------------------------------------


class TrackedSampleScan(Guarded):
    def test_the_scan_skips_only_the_tools_own_fixture_directory(self):
        root = Path(tempfile.mkdtemp(prefix="orcid-anchor-scan-"))
        self.addCleanup(shutil.rmtree, root, True)
        own = root / proj.TRACKED_FIXTURE_DIR
        other = root / "datasets/samples/other"
        own.mkdir(parents=True)
        other.mkdir(parents=True)
        (own / "projection.sidecar.json").write_text(json.dumps({"sentinel": proj.SENTINEL}), encoding="utf-8")
        self.assertEqual(frozenset(), proj.tracked_sample_ids(root))
        (other / "sample.json").write_text(json.dumps({"orcid": proj.SENTINEL}), encoding="utf-8")
        self.assertEqual(frozenset({proj.SENTINEL}), proj.tracked_sample_ids(root))
        (root / "datasets/samples/orcid-anchor-extra.txt").write_text(proj.SENTINEL, encoding="utf-8")
        self.assertIn(proj.SENTINEL, proj.tracked_sample_ids(root))

    def test_the_real_tree_has_no_sentinel_collision_with_the_fixture_tracked(self):
        tracked = proj.tracked_sample_ids(support.REPO_ROOT)
        self.assertTrue(proj.sentinel_problems(afx.selection().members, tracked) == [], "a sentinel problem <no values>")
        self.assertTrue(proj.SENTINEL in (support.REPO_ROOT / SIDECAR).read_text(encoding="utf-8"), "<no values>")


# ---------------------------------------------------------------------------------------------
# A second execution is refused by the gates: WORKSPACE COPY of the consumed form only
# ---------------------------------------------------------------------------------------------


class SecondExecutionRefusedInAWorkspace(Guarded):
    def workspace(self, **kwargs) -> afx.Workspace:
        ws = afx.Workspace(**kwargs)
        self.addCleanup(ws.close)
        return ws

    def snapshot(self, ws):
        base_dir = ws.root / "datasets/cache"
        if not os.path.lexists(base_dir):
            return {}
        return {p.relative_to(ws.root).as_posix(): (_sha(p.read_bytes()) if p.is_file() else "dir") for p in sorted(base_dir.rglob("*"))}

    def test_the_consumed_workspace_refuses_before_the_cache_gate_with_no_network_or_write(self):
        ws = self.workspace(executed=True)
        transport = fx.FakeTransport(clock=fx.FakeClock())
        with mock.patch.object(cap, "cache_gate_problems", side_effect=AssertionError("cache gate reached")) as gate, \
                mock.patch.object(cap, "execute", side_effect=AssertionError("execution reached")) as execute:
            code, out, err, factory = afx.run_capture(ws, transport)
        self.assertTrue(code == cap.EXIT_REFUSED and out == "", "<no values>")
        self.assertTrue(err.split("\n")[0] == NOTICE, "not the pre-marker refusal form <no values>")
        self.assertTrue(f"  - {CONSUMED_ENTRY_REASON}" in err and f"  - {CONSUMED_VERDICT_REASON}" in err, "<no values>")
        self.assertTrue((gate.call_count, execute.call_count, factory.calls, len(transport.calls)) == (0, 0, 0, 0), "<no values>")
        self.assertFalse((ws.root / "datasets/cache").exists(), "datasets/cache was created <no values>")

    def test_with_the_batch_directory_present_nothing_in_it_changes(self):
        ws = self.workspace(executed=True)
        ws.batch_dir.mkdir(parents=True)
        for name in (cap.MARKER_NAME, cap.REQUESTS_NAME, cap.BATCH_RECORD_NAME, "record-01.body"):
            (ws.batch_dir / name).write_bytes(f"SYNTHETIC {name}\n".encode("utf-8"))
        before = self.snapshot(ws)
        transport = fx.FakeTransport(clock=fx.FakeClock())
        code, _out, err, factory = afx.run_capture(ws, transport)
        self.assertTrue(code == cap.EXIT_REFUSED and err.split("\n")[0] == NOTICE, "<no values>")
        self.assertFalse("batch directory already exists" in err, "the cache gate refused instead of the consumed record <no values>")
        self.assertTrue((factory.calls, len(transport.calls)) == (0, 0), "<no values>")
        self.assertEqual(before, self.snapshot(ws))

    def test_the_cli_execute_refuses_in_the_consumed_workspace(self):
        ws = self.workspace(executed=True)
        script = support.REPO_ROOT / "datasets/scripts/capture_orcid_anchor_batch.py"
        factory = afx.CountingFactory(fx.FakeTransport(clock=fx.FakeClock()))
        out, err = io.StringIO(), io.StringIO()
        with afx.validator_rooted_at(ws.root), mock.patch.object(cap.pilot, "build_real_transport", factory), \
                mock.patch.object(sys, "argv", [str(script), "--execute", "--confirm-batch", BATCH]), \
                contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            with self.assertRaises(SystemExit) as raised:
                runpy.run_path(str(script), run_name="__main__")
        self.assertTrue(raised.exception.code == cap.EXIT_REFUSED, "the CLI did not exit 4 <no values>")
        self.assertTrue((factory.calls, factory.transport.calls) == (0, []), "the transport was touched <no values>")

    def test_discriminating_control_the_pre_run_form_of_the_same_workspace_is_clear(self):
        ws = self.workspace(issued=True)
        self.assertTrue(ws.gates()["reasons"] == [], "the ISSUED pre-run form is not clear <no values>")
        executed = self.workspace(executed=True)
        self.assertTrue(executed.gates()["reasons"] == [CONSUMED_ENTRY_REASON, CONSUMED_VERDICT_REASON], "<no values>")


if __name__ == "__main__":
    unittest.main()
