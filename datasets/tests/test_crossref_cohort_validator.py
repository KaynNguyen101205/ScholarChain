"""Phase 4G A1/A4: validate_manifest.py support for the crossref-doi-cohort batch kind (H-CR-9) and its multi-part samples.

Since A4 the tracked manifest records the batch EXECUTED with its registered sample; the ISSUED-state rules are tested on the
in-memory issued_manifest() fixture. The EXECUTED state and the multi-part samples come from a finalized fake-transport
run in a temporary root (no socket, no real cache), registered in an in-memory copy of the manifest. PRESERVATION: the existing
api-pilot-2026-11-02-b1, orcid-csv and dblp-raw entries validate exactly as before, every existing ceiling is unchanged, and the
readiness report is unchanged by the new entry.
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import copy
import json
import re
import unittest
from unittest import mock

import crossref_cohort_fixtures as fx
import dataset_test_support as support
import openalex_venue_year_states as venue_year_states
from crossref_cohort_fixtures import BATCH, COHORT, FakeResponse, FakeTransport, Workspace, envelope, item
from dataset_test_support import real_manifest, validate, vm

import capture_crossref_cohort as cap

_STATE: dict = {}
_PATCHERS: list = []
BASELINE = support.REPO_ROOT / "docs/agent-runs/phase-04/phase-4g/gates/g0-start/validate-manifest.out.txt"


def big_item(doi, size):
    record = item(doi)
    record["title"] = ["x" * size]
    return record


def setUpModule():
    """One finalized run covering every accounting category: 2 kept records in 2 parts, NO_MATCH, NOT_FOUND,
    RECORD_OVER_PART_CAP, TRACKED_CAP_EXCLUDED, one HTTP 429 stop and 26 skipped."""
    _PATCHERS.extend(fx.start_network_guard())
    fsync = mock.patch("os.fsync", lambda descriptor: None)
    fsync.start()
    _PATCHERS.append(fsync)
    ws = Workspace()
    _STATE["ws"] = ws
    answers = {
        COHORT[0]: FakeResponse(200, envelope([big_item(COHORT[0], 40000)])),
        COHORT[1]: FakeResponse(200, envelope([big_item(COHORT[1], 40000)])),
        COHORT[2]: FakeResponse(200, envelope([])),
        COHORT[3]: FakeResponse(404, b'{"status":"error"}'),
        COHORT[4]: FakeResponse(200, envelope([big_item(COHORT[4], 70000)])),
        COHORT[5]: FakeResponse(200, envelope([big_item(COHORT[5], 40000)])),
        COHORT[6]: FakeResponse(429, b""),
    }
    code, _out, err = fx.run_execute(ws, FakeTransport(answers))
    assert code == cap.EXIT_OK, err
    code, _out, err = fx.run_finalize(ws)
    assert code == cap.EXIT_OK, err


def tearDownModule():
    _STATE["ws"].close()
    fx.stop_network_guard(_PATCHERS)


def crossref_batch(doc):
    return next(batch for batch in doc[vm.API_BATCH_KEY] if batch.get("batch_kind") == vm.CR_BATCH_KIND)


def without_crossref(doc):
    doc = copy.deepcopy(doc)
    doc[vm.API_BATCH_KEY] = [batch for batch in doc[vm.API_BATCH_KEY] if batch.get("batch_kind") != vm.CR_BATCH_KIND]
    doc["real_samples"] = [item for item in doc["real_samples"] if item.get("sample_kind") != vm.CR_SAMPLE_KIND]
    return doc


issued_manifest = fx.issued_manifest


def codes(doc, samples=None):
    return validate(doc, samples).codes


def issues(doc, samples=None):
    return [str(issue) for issue in validate(doc, samples).issues]


# ---------------------------------------------------------------------------------------------
# The tracked manifest
# ---------------------------------------------------------------------------------------------


class TrackedManifest(unittest.TestCase):
    def test_the_tracked_manifest_records_the_executed_batch_and_validates_with_no_issue(self):
        doc = real_manifest()
        batch = crossref_batch(doc)
        self.assertEqual(("EXECUTED", BATCH, "crossref-doi-cohort"), (batch["batch_state"], batch["id"], batch["batch_kind"]))
        execution = batch["execution"]
        self.assertEqual(("CONSUMED", "COMPLETE", "NONE", 33, 35567), (execution["consumed_state"], execution["run_state"], execution["stop_reason"], execution["get_attempts"], execution["cumulative_body_bytes"]))
        self.assertEqual({"records_kept": 28, "record_over_part_cap": 0, "tracked_cap_excluded": 0, "no_match": 5, "not_found": 0, "stopped": 0, "skipped": 0}, execution["accounting"])
        self.assertEqual(33, sum(execution["accounting"].values()))
        self.assertEqual(f"{cap.BATCH_DIR_REL}{cap.BATCH_RECORD_NAME}", batch["batch_record"]["path"])
        entries = [s for s in doc["real_samples"] if s.get("sample_kind") == vm.CR_SAMPLE_KIND]
        self.assertEqual(["crossref-doi-cohort-2026-11-04-b1-part-01"], [e["sample_id"] for e in entries])
        self.assertEqual([], issues(doc))
        self.assertEqual(3, validate(doc).exit_code)

    def test_the_tracked_sample_files_are_within_every_budget(self):
        files = {path: data for path, data in support.samples().items() if path.startswith(vm.CR_SAMPLES_PREFIX)}
        self.assertEqual(sorted([cap.META_REL, cap.PROVENANCE_REL, f"{cap.TRACKED_BASE}.part-01.jsonl"]), sorted(files))
        self.assertTrue(all(len(data) <= 65536 for data in files.values()))
        self.assertLessEqual(len(files[f"{cap.TRACKED_BASE}.part-01.jsonl"]), 114688)
        self.assertLessEqual(len(files[cap.META_REL]) + len(files[cap.PROVENANCE_REL]), 49152)
        meta = json.loads(files[cap.META_REL])
        self.assertEqual(33, meta["accounting"]["total"])
        self.assertEqual(33, sum(meta["accounting"][key] for key in vm.CR_ACCOUNTING_KEYS))
        self.assertEqual({name: "not requested" for name in cap.NOT_REQUESTED}, meta["field_presence"]["kept_records"]["not_requested"])
        self.assertLessEqual(sum(len(data) for data in support.samples().values()), vm.MAX_TOTAL_SAMPLE_BYTES)

    def test_the_issued_state_is_bound_to_the_order_policy_and_human_order_on_disk(self):
        batch = crossref_batch(real_manifest())
        self.assertEqual(cap.ORDER_PATH, batch["order"]["path"])
        self.assertEqual(cap.POLICY_PATH, batch["policy"]["path"])
        self.assertEqual(cap.HUMAN_ORDER, batch["work_order"])
        self.assertEqual(cap.AUTHORITY, batch["authority"])
        self.assertEqual(fx.sha((support.REPO_ROOT / cap.ORDER_PATH).read_bytes()), batch["order"]["sha256"])
        self.assertEqual(fx.sha((support.REPO_ROOT / cap.POLICY_PATH).read_bytes()), batch["policy"]["sha256"])
        self.assertEqual(cap.BATCH_DIR_REL, batch["cache_dir"])
        self.assertEqual([], issues(issued_manifest()))

    def test_the_script_refuses_a_second_execution_against_the_tracked_manifest(self):
        _policy, policy_sha = cap.load_policy(support.REPO_ROOT)
        problems, order_sha = cap.load_order(support.REPO_ROOT, policy_sha)
        self.assertEqual([], problems)  # the order record itself stays ISSUED; the consumed state is derived
        found = cap.manifest_batch_problems(support.REPO_ROOT, order_sha, policy_sha)
        self.assertIn("the manifest batch is not ISSUED: an EXECUTED batch is consumed (ONE batch)", found)
        self.assertIn("the manifest batch already records an execution", found)

    def test_readiness_is_unchanged_by_the_new_batch(self):
        with_batch, without = validate(real_manifest()), validate(without_crossref(real_manifest()))
        self.assertEqual(
            {source: (item.state, [str(b) for b in item.blockers], item.modes) for source, item in with_batch.readiness.items()},
            {source: (item.state, [str(b) for b in item.blockers], item.modes) for source, item in without.readiness.items()},
        )

    def test_readiness_is_unchanged_from_the_issued_state(self):
        with_batch, issued = validate(real_manifest()), validate(issued_manifest())
        self.assertEqual(
            {source: (item.state, [str(b) for b in item.blockers], item.modes) for source, item in with_batch.readiness.items()},
            {source: (item.state, [str(b) for b in item.blockers], item.modes) for source, item in issued.readiness.items()},
        )

    @unittest.skipUnless(BASELINE.is_file(), "the 4G start baseline is not present")
    def test_the_report_is_byte_equal_to_the_4g_start_baseline(self):
        """Byte-equal except the ONE DEC-3 blocker line, which Phase 4K changed on purpose (4K-C-DSE-1 item 1).

        DEC-3 moved from PENDING to DECIDED_BATCH_SCOPE_ONLY with a new next_step. That status clears nothing, so the blocker stays,
        with the same kind and identifier, at the same position; every other line, and the line count, stay byte-equal.
        5A-DSE-9 adds exactly one more differing line, the OpenAlex privacy question (manifest line 1530), checked exactly.

        4K-VAL-DSE-5 adds one section, printed only when an orcid-works-anchor entry exists: its heading, one line per such entry and
        that entry's blockers, between the source readiness and the STAGE RECORD line. It is removed here, and checked exactly, so
        the rest of the report is still compared line by line."""
        out = fx._Capture()
        vm.report(vm.validate_text(support.manifest_text()), out)
        baseline = BASELINE.read_text(encoding="utf-8").split("\n")
        current = out.text.split("\n")
        # Records 877/896: the keyed redaction of the venue-year policy adds one NOTE line per batch entry that pins it (b1, b2),
        # right after the STRUCTURAL VALIDITY line. Removed first and checked exactly; no other line changes.
        notes = [line for line in current if line.startswith("  NOTE ")]
        if (support.REPO_ROOT / vm.redaction.ATTESTATION_PATH).is_file():
            self.assertEqual(["  NOTE api_capture_batches[4].policy.sha256: INFO ", "  NOTE api_capture_batches[5].policy.sha256: INFO "],
                             [line[:len("  NOTE api_capture_batches[4].policy.sha256: INFO ")] for line in notes])
            self.assertTrue(all(" differs from pin 1c010d5caea3e2e4...: " in line for line in notes))
            self.assertEqual(current[1:1 + len(notes)], notes)
        else:
            self.assertEqual([], notes)
        current = [line for line in current if not line.startswith("  NOTE ")]
        # U4 A2 (work order 94): one more section, printed only when an openalex-venue-year entry exists, after the ORCID section: its
        # heading, the entry's NOT_EXECUTABLE line and its blocker lines. Removed first and checked exactly. 5A-DSE-9: exactly the
        # tracked state's lines (states.classify accepts only the reviewed DRAFT or the reviewed issuance change): DRAFT, the line
        # with batch_state=DRAFT and four blockers; ISSUED, the line with batch_state=ISSUED, stage_r=NO_VALIDATOR_BLOCKER and the
        # one PIN_NOT_CONFIRMED blocker.
        state = venue_year_states.tracked().state
        heading = "OPENALEX VENUE-YEAR BATCH EXECUTABILITY (computed, separate from structural validity and source readiness; never authorization):"
        self.assertEqual(venue_year_states.REPORT_HEADING, heading)
        start = current.index(heading)
        end = next(index for index in range(start + 1, len(current)) if current[index].startswith("STAGE RECORD: "))
        section = current[start:end]
        kinds = venue_year_states.REPORT_BLOCKER_KINDS[state]
        # Work order 5A-DSE-A2-B2P: batch b2's entry line and its blocker lines follow b1's, in b2's own tracked state.
        b2 = venue_year_states.b2_tracked()
        b2_kinds = venue_year_states.B2_REPORT_BLOCKER_KINDS[b2.state]
        self.assertEqual(3 + len(kinds) + len(b2_kinds), len(section))
        self.assertEqual(venue_year_states.REPORT_ENTRY_LINE[state], section[1])
        self.assertEqual(kinds, [line.split()[1] for line in section[2:2 + len(kinds)]])
        self.assertEqual(venue_year_states.b2_report_entry_line(b2.state, b2.batch_id), section[2 + len(kinds)])
        self.assertEqual(b2_kinds, [line.split()[1] for line in section[3 + len(kinds):]])
        current = current[:start] + current[end:]
        heading = "ORCID ANCHOR BATCH EXECUTABILITY (computed, separate from structural validity and source readiness; never authorization):"
        start = current.index(heading)
        end = next(index for index in range(start + 1, len(current)) if current[index].startswith("STAGE RECORD: "))
        section = current[start:end]
        # 4K-ISSUE-DSE-7: the entry was ISSUED (heading and ONE line, NO_VALIDATOR_BLOCKER). 4K-POST-DSE-8: it is EXECUTED and
        # CONSUMED, so the section is the heading, the NOT_EXECUTABLE line and its ONE blocker line, CONSUMED.
        self.assertEqual(3, len(section))
        self.assertEqual("  orcid-works-anchor-2026-11-06-b1: NOT_EXECUTABLE (1 blockers; batch_state=EXECUTED)", section[1])
        self.assertTrue(section[2].startswith("    - CONSUMED orcid-works-anchor-2026-11-06-b1: "))
        current = current[:start] + current[end:]
        self.assertEqual(len(baseline), len(current))
        differing = [index for index, (old, new) in enumerate(zip(baseline, current)) if old != new]
        # 5A-DSE-9 item 2: besides the DEC-3 line, exactly the OpenAlex privacy-question line (manifest datasets.openalex, line
        # 1530) differs: the baseline's 403 wording, now the 403 as history plus the 2026-11-09 UTC observation. Both exact.
        privacy = baseline.index(venue_year_states.PRIVACY_LINE_BEFORE)
        self.assertEqual(venue_year_states.PRIVACY_LINE_AFTER, current[privacy])
        self.assertEqual(2, len(differing))
        self.assertIn(privacy, differing)
        differing.remove(privacy)
        prefix = "    - PENDING_DECISION DEC-3-ORCID-SAMPLE-ROUTE: Decision status is "
        self.assertTrue(baseline[differing[0]].startswith(prefix + "PENDING. Next step: "))
        self.assertTrue(current[differing[0]].startswith(prefix + "DECIDED_BATCH_SCOPE_ONLY. Next step: DEC-3 is decided for ONE bounded"))


# ---------------------------------------------------------------------------------------------
# Preservation of the existing kinds and ceilings
# ---------------------------------------------------------------------------------------------


def _pilot(doc):
    return next(batch for batch in doc[vm.API_BATCH_KEY] if batch.get("id") == "api-pilot-2026-11-02-b1")


def _sample(doc, sample_id):
    return next(entry for entry in doc["real_samples"] if entry.get("sample_id") == sample_id)


PRESERVATION_CASES = {
    "pilot clean": lambda doc: None,
    "pilot bad id": lambda doc: _pilot(doc).update(id="pilot-x"),
    "pilot attempts over 22": lambda doc: _pilot(doc)["bounds"].update(max_get_attempts=23),
    "pilot body over 1 MiB": lambda doc: _pilot(doc)["bounds"].update(max_body_bytes_per_request=1048577),
    "pilot max_dois 11": lambda doc: _pilot(doc)["input"].update(max_dois=11),
    "pilot interval below 1 s": lambda doc: _pilot(doc)["bounds"].update(min_seconds_between_request_starts=0.5),
    "pilot orcid provider": lambda doc: _pilot(doc)["providers"].update(orcid={"host": "pub.orcid.org"}),
    "pilot batch_kind key": lambda doc: _pilot(doc).update(batch_kind="api-pilot"),
    "pilot execution attempts 23": lambda doc: _pilot(doc)["execution"].update(get_attempts=23),
    "pilot sample over 5 records": lambda doc: _sample(doc, "api-pilot-openalex-minimized-2026-11-02-b1")["provenance"].update(sample_records=6),
    "orcid lookup second record": lambda doc: doc[vm.ORCID_LOOKUP_KEY].append(copy.deepcopy(doc[vm.ORCID_LOOKUP_KEY][0])),
    "orcid lookup other id": lambda doc: doc[vm.ORCID_LOOKUP_KEY][0].update(orcid_id="0000-0001-0000-0000"),
    "orcid lookup body over cap": lambda doc: doc[vm.ORCID_LOOKUP_KEY][0]["bounds"].update(max_body_bytes=262145),
    "dblp-raw label": lambda doc: _sample(doc, "dblp-raw-verbatim-subset-v1").update(label="OTHER"),
    "dblp-raw part records": lambda doc: _sample(doc, "dblp-raw-verbatim-subset-v1")["provenance"].update(part_records=41),
    "dblp-raw not_measured missing": lambda doc: _sample(doc, "dblp-raw-verbatim-subset-v1")["provenance"].pop("not_measured"),
}


class Preservation(unittest.TestCase):
    def test_the_existing_ceilings_and_hard_caps_are_unchanged(self):
        self.assertEqual({"max_get_attempts": 22, "max_body_bytes_per_request": 1048576, "max_cumulative_body_bytes": 23068672}, vm.API_CEILINGS)
        self.assertEqual(r"^api-pilot-\d{4}-\d{2}-\d{2}-b\d+$", vm.API_BATCH_ID_RE.pattern)
        self.assertEqual((1.0, 300, 5, 128 * 1024), (vm.API_MIN_INTERVAL_SECONDS, vm.API_MAX_TIMEOUT_SECONDS, vm.API_SAMPLE_MAX_RECORDS, vm.API_SAMPLE_MAX_BYTES))
        self.assertEqual((65536, 524288), (vm.MAX_BYTES_PER_SAMPLE_FILE, vm.MAX_TOTAL_SAMPLE_BYTES))
        self.assertEqual((40, 128 * 1024, 64 * 1024), (vm.RAW_SAMPLE_MAX_RECORDS, vm.RAW_SAMPLE_MAX_BYTES, vm.RAW_DECLARATIONS_MAX_BYTES))
        self.assertEqual(262144, vm.ORCID_LOOKUP_MAX_BODY_BYTES)
        self.assertEqual(("PLANNED", "EXECUTED"), vm.API_BATCH_STATES)

    def test_the_existing_entries_validate_exactly_as_without_the_new_batch(self):
        for name, mutate in PRESERVATION_CASES.items():
            with self.subTest(case=name):
                with_batch, without = real_manifest(), without_crossref(real_manifest())
                mutate(with_batch)
                mutate(without)
                index = next(i for i, b in enumerate(with_batch[vm.API_BATCH_KEY]) if b.get("batch_kind") == vm.CR_BATCH_KIND)
                prefix = f"{vm.API_BATCH_KEY}[{index}]"
                found = [text for text in issues(with_batch) if not text.split("] ", 1)[1].startswith(prefix)]
                self.assertEqual(issues(without), found)
                if name != "pilot clean":
                    self.assertTrue(found)

    def test_a_batch_without_batch_kind_keeps_the_api_pilot_rules(self):
        doc = issued_manifest()
        batch = crossref_batch(doc)
        del batch["batch_kind"]
        found = codes(doc)
        self.assertIn("API_BATCH_BAD_ID", found)
        self.assertIn("API_BATCH_UNKNOWN_KEY", found)

    def test_an_api_pilot_sample_cannot_name_the_crossref_batch(self):
        doc = real_manifest()
        _sample(doc, "api-pilot-crossref-minimized-2026-11-02-b1")["provenance"]["capture_batch_id"] = BATCH
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", codes(doc))

    def test_the_pre_closure_fixture_holds_no_crossref_batch_or_sample(self):
        doc = support.pre_closure_manifest()
        self.assertNotIn(vm.API_BATCH_KEY, doc)
        self.assertFalse([s for s in doc["real_samples"] if s.get("sample_kind") == vm.CR_SAMPLE_KIND])


# ---------------------------------------------------------------------------------------------
# The ISSUED batch rules (H-CR-9 coded ceilings)
# ---------------------------------------------------------------------------------------------


def _set(path, value):
    def mutate(batch):
        node = batch
        for key in path[:-1]:
            node = node[key]
        node[path[-1]] = value
    return mutate


ISSUED_CASES = {
    "bad id": (_set(("id",), "crossref-cohort-2026-11-04-b1"), "API_BATCH_BAD_ID"),
    "other source": (_set(("source",), "openalex"), "API_BATCH_BAD_PROVIDER"),
    "bulk mode": (_set(("mode",), "BULK_EXTRACT"), "API_BATCH_BAD_MODE"),
    "dblp derived": (_set(("dblp_derived",), True), "API_BATCH_DBLP_DERIVED"),
    "linkage yield": (_set(("counts_as_real_linkage_yield",), True), "API_BATCH_BAD_LABEL"),
    "unknown key": (_set(("extra",), "x"), "API_BATCH_UNKNOWN_KEY"),
    "snapshot key": (_set(("snapshot_label",), "crossref-doi-cohort-2026-11-04"), "API_BATCH_RELEASE_ATTRIBUTION"),
    "order hash": (_set(("order", "sha256"), "0" * 64), "API_BATCH_HASH_MISMATCH"),
    "consumed dblp order": (_set(("order", "path"), "datasets/acquisition-orders/dblp-2026-10-03.yaml"), "CROSSREF_BATCH_BAD_ORDER"),
    "consumed pilot order": (_set(("order", "path"), "datasets/acquisition-orders/api-pilot-2026-11-02.yaml"), "CROSSREF_BATCH_BAD_ORDER"),
    "policy hash": (_set(("policy", "sha256"), "0" * 64), "API_BATCH_HASH_MISMATCH"),
    "authority missing": (lambda b: b.pop("authority"), "MISSING_FIELD"),
    "inputs reversed": (lambda b: b["inputs"].reverse(), "CROSSREF_BATCH_BAD_INPUT"),
    "one input": (lambda b: b["inputs"].pop(), "CROSSREF_BATCH_BAD_INPUT"),
    "input hash": (lambda b: b["inputs"][0].update(sha256="0" * 64), "CROSSREF_BATCH_BAD_INPUT"),
    "input path": (lambda b: b["inputs"][1].update(path="datasets/samples/dblp-real/other.xml"), "CROSSREF_BATCH_BAD_INPUT"),
    "cohort size": (_set(("cohort", "size"), 34), "CROSSREF_BATCH_COHORT_MISMATCH"),
    "cohort hash": (_set(("cohort", "sha256"), "0" * 64), "CROSSREF_BATCH_COHORT_MISMATCH"),
    "excluded doi": (_set(("cohort", "excluded_doi"), "10.1145/x"), "CROSSREF_BATCH_COHORT_MISMATCH"),
    "other host": (_set(("request", "host"), "api.openalex.org"), "API_BATCH_BAD_HOST"),
    "other template": (_set(("request", "endpoint_template"), "https://api.crossref.org/works?filter=doi:{doi}&rows=1&select={select}&mailto=x"), "API_BATCH_BAD_HOST"),
    "subject selected": (lambda b: b["request"]["select"].append("subject"), "API_BATCH_FORBIDDEN_FIELD"),
    "abstract selected": (lambda b: b["request"]["select"].append("abstract"), "API_BATCH_FORBIDDEN_FIELD"),
    "select missing a name": (lambda b: b["request"]["select"].remove("ISBN"), "CROSSREF_BATCH_BAD_SELECT"),
    "not_requested changed": (lambda b: b["request"]["not_requested"].remove("subject"), "CROSSREF_BATCH_BAD_SELECT"),
    "mailto used": (_set(("request", "mailto_used"), True), "CROSSREF_BATCH_CONTACT_ADDRESS"),
    "contact address": (_set(("request", "contact_address_sent"), True), "CROSSREF_BATCH_CONTACT_ADDRESS"),
    "max_dois 34": (_set(("bounds", "max_dois"), 34), "API_BATCH_BOUND_OVER_CEILING"),
    "max_dois below the cohort": (_set(("bounds", "max_dois"), 32), "API_BATCH_BOUND_MISMATCH"),
    "attempts 34": (_set(("bounds", "max_get_attempts"), 34), "API_BATCH_BOUND_OVER_CEILING"),
    "per-body cap + 1": (_set(("bounds", "max_body_bytes_per_request"), 262145), "API_BATCH_BOUND_OVER_CEILING"),
    "the superseded 1 MiB branch": (_set(("bounds", "max_body_bytes_per_request"), 1048576), "API_BATCH_BOUND_OVER_CEILING"),
    "cumulative cap + 1": (_set(("bounds", "max_cumulative_body_bytes"), 4194305), "API_BATCH_BOUND_OVER_CEILING"),
    "interval 4.9": (_set(("bounds", "min_seconds_between_request_starts"), 4.9), "API_BATCH_BOUND_MISSING"),
    "connect timeout 16": (_set(("bounds", "connect_timeout_seconds"), 16.0), "API_BATCH_BOUND_OVER_CEILING"),
    "read timeout 31": (_set(("bounds", "read_timeout_seconds"), 31.0), "API_BATCH_BOUND_OVER_CEILING"),
    "one retry": (_set(("bounds", "retries"), 1), "API_BATCH_BOUND_MISSING"),
    "concurrency 2": (_set(("bounds", "concurrency"), 2), "API_BATCH_BOUND_MISSING"),
    "redirects followed": (_set(("bounds", "follow_redirects"), True), "API_BATCH_BOUND_MISSING"),
    "case-sensitive DOI comparison": (_set(("bounds", "doi_comparison"), "doi_equals_request"), "CROSSREF_BATCH_DOI_COMPARISON"),
    "the superseded 96 KiB part": (_set(("tracked_output", "max_bytes_per_file"), 98304), "API_BATCH_BOUND_OVER_CEILING"),
    "record budget + 1": (_set(("tracked_output", "max_record_part_bytes_total"), 114689), "API_BATCH_BOUND_OVER_CEILING"),
    "sidecar budget + 1": (_set(("tracked_output", "max_sidecar_bytes_total"), 49153), "API_BATCH_BOUND_OVER_CEILING"),
    "total budget + 1": (_set(("tracked_output", "max_total_bytes"), 163841), "API_BATCH_BOUND_OVER_CEILING"),
    "records 34": (_set(("tracked_output", "max_records"), 34), "API_BATCH_BOUND_OVER_CEILING"),
    "budgets over the total": (_set(("tracked_output", "max_total_bytes"), 100000), "API_BATCH_BOUND_MISMATCH"),
    "other cache dir": (_set(("cache_dir",), "datasets/cache/api-pilot/x/"), "BAD_PATH"),
    "no statements": (_set(("statements",), ["  "]), "MISSING_FIELD"),
    "planned state": (_set(("batch_state",), "PLANNED"), "API_BATCH_BAD_STATE"),
    "issued with an execution": (_set(("execution",), {"consumed_state": "CONSUMED"}), "API_BATCH_BAD_STATE"),
    "issued with a batch record": (_set(("batch_record",), {"path": "datasets/cache/crossref/x", "sha256": "0" * 64}), "API_BATCH_BAD_STATE"),
    "executed without an execution": (_set(("batch_state",), "EXECUTED"), "API_BATCH_EXECUTION_MISSING"),
}


class IssuedBatchRules(unittest.TestCase):
    def test_every_coded_rule_fires(self):
        for name, (mutate, code) in ISSUED_CASES.items():
            with self.subTest(case=name):
                doc = issued_manifest()
                mutate(crossref_batch(doc))
                self.assertIn(code, codes(doc))

    def test_an_unregistered_input_is_refused(self):
        doc = issued_manifest()
        doc["real_samples"] = [s for s in doc["real_samples"] if s["sample_id"] != "dblp-real-prefix-subset-v2"]
        self.assertIn("API_BATCH_UNREGISTERED_INPUT", codes(doc))

    def test_a_cohort_derived_from_changed_inputs_is_refused(self):
        doc = issued_manifest()
        samples = support.samples()
        path = "datasets/samples/dblp-real/dblp-real-sample.xml"
        samples[path] = samples[path].replace(b"10.1145/1065579.1065685", b"10.1145/1065579.1065686")
        digest = fx.sha(samples[path])
        _sample(doc, "dblp-real-prefix-subset-v2")["provenance"]["subset_sha256"] = digest
        crossref_batch(doc)["inputs"][1]["sha256"] = digest
        self.assertIn("CROSSREF_BATCH_COHORT_MISMATCH", codes(doc, samples))

    def test_the_coded_ceilings_are_the_08_values(self):
        self.assertEqual({"max_dois": 33, "max_get_attempts": 33, "max_body_bytes_per_request": 262144, "max_cumulative_body_bytes": 4194304}, vm.CR_CEILINGS)
        self.assertEqual({"max_bytes_per_file": 65536, "max_record_part_bytes_total": 114688, "max_sidecar_bytes_total": 49152, "max_total_bytes": 163840, "max_records": 33}, vm.CR_TRACKED_CAPS)
        self.assertEqual((5.0, {"connect_timeout_seconds": 15.0, "read_timeout_seconds": 30.0}), (vm.CR_MIN_INTERVAL_SECONDS, vm.CR_MAX_TIMEOUTS))
        self.assertEqual(r"^crossref-doi-cohort-[0-9]{4}-[0-9]{2}-[0-9]{2}-b[0-9]+$", vm.CR_BATCH_ID_RE.pattern)
        self.assertEqual((("dblp-raw-verbatim-subset-v1", "part_sha256", "iso-8859-1"), ("dblp-real-prefix-subset-v2", "subset_sha256", "utf-8")), vm.CR_INPUTS)
        self.assertEqual(("ISSUED", "EXECUTED"), vm.CR_BATCH_STATES)
        self.assertEqual("doi_equals_request_ci", vm.CR_DOI_COMPARISON)


# ---------------------------------------------------------------------------------------------
# The EXECUTED batch and its multi-part samples, from a finalized fake-transport run
# ---------------------------------------------------------------------------------------------


class RegisteredCase(unittest.TestCase):
    def setUp(self):
        self.doc, self.samples = fx.registered_document(_STATE["ws"])

    def batch(self):
        return crossref_batch(self.doc)

    def entries(self):
        return [s for s in self.doc["real_samples"] if s.get("sample_kind") == vm.CR_SAMPLE_KIND]

    def codes(self):
        return codes(self.doc, self.samples)

    def meta_doc(self):
        return json.loads(self.samples[cap.META_REL].decode("utf-8"))

    def set_meta(self, meta):
        self.samples[cap.META_REL] = json.dumps(meta, sort_keys=True, separators=(",", ":")).encode("ascii") + b"\n"
        fx.resync(self.doc, self.samples)


class ExecutedRegistration(RegisteredCase):
    def test_the_registered_finalized_run_validates_with_no_issue(self):
        self.assertEqual(2, len(self.entries()))
        self.assertEqual([], issues(self.doc, self.samples))
        meta = self.meta_doc()
        self.assertEqual(
            {"records_kept": 2, "record_over_part_cap": 1, "tracked_cap_excluded": 1, "no_match": 1, "not_found": 1, "stopped": 1, "skipped": 26, "total": 33},
            meta["accounting"],
        )
        self.assertEqual(("STOPPED", "HTTP_STATUS_STOP", 7), (meta["run"]["run_state"], meta["run"]["stop_reason"], meta["run"]["get_attempts"]))

    def test_readiness_is_unchanged_by_the_registration(self):
        before = validate(issued_manifest())
        after = validate(self.doc, self.samples)
        self.assertEqual({s: (r.state, [str(b) for b in r.blockers]) for s, r in before.readiness.items()},
                         {s: (r.state, [str(b) for b in r.blockers]) for s, r in after.readiness.items()})

    def test_execution_rules(self):
        cases = {
            "not consumed": (lambda e: e.update(consumed_state="ISSUED"), "API_BATCH_BAD_STATE"),
            "bad run state": (lambda e: e.update(run_state="DONE"), "API_BATCH_BAD_STATE"),
            "attempts 34": (lambda e: e.update(get_attempts=34), "API_BATCH_BOUND_OVER_CEILING"),
            "cumulative over the cap": (lambda e: e.update(cumulative_body_bytes=4194305), "API_BATCH_BOUND_OVER_CEILING"),
            "identity sums to 32": (lambda e: e["accounting"].update(skipped=25), "CROSSREF_BATCH_ACCOUNTING"),
            "two stopped": (lambda e: e["accounting"].update(stopped=2, skipped=25), "CROSSREF_BATCH_ACCOUNTING"),
            "attempts disagree": (lambda e: e.update(get_attempts=8), "CROSSREF_BATCH_ACCOUNTING"),
            "complete with skips": (lambda e: e.update(run_state="COMPLETE", stop_reason="NONE"), "CROSSREF_BATCH_ACCOUNTING"),
            "precheck with a stopped attempt": (lambda e: e.update(stop_reason="CUMULATIVE_CAP_PRECHECK"), "CROSSREF_BATCH_ACCOUNTING"),
            "interrupted without that reason": (lambda e: e.update(run_state="INTERRUPTED"), "CROSSREF_BATCH_ACCOUNTING"),
            "unknown stop reason": (lambda e: e.update(stop_reason="HTTP_429"), "CROSSREF_BATCH_ACCOUNTING"),
            "missing accounting key": (lambda e: e["accounting"].pop("not_found"), "CROSSREF_BATCH_ACCOUNTING"),
            "bad marker hash": (lambda e: e.update(attempt_marker_sha256="x"), "MALFORMED_INTEGRITY"),
            "bad time": (lambda e: e.update(started_at="2026-11-05"), "BAD_EVIDENCE"),
            "unknown key": (lambda e: e.update(extra=1), "API_BATCH_UNKNOWN_KEY"),
        }
        for name, (mutate, code) in cases.items():
            with self.subTest(case=name):
                doc = copy.deepcopy(self.doc)
                mutate(crossref_batch(doc)["execution"])
                self.assertIn(code, codes(doc, self.samples))

    def test_a_batch_record_is_required_unless_the_run_was_interrupted(self):
        doc = copy.deepcopy(self.doc)
        crossref_batch(doc).pop("batch_record")
        self.assertIn("MISSING_FIELD", codes(doc, self.samples))
        execution = crossref_batch(doc)["execution"]
        execution.update(run_state="INTERRUPTED", stop_reason="INTERRUPTED")
        self.assertNotIn("MISSING_FIELD", [i.code for i in validate(doc, self.samples).issues if "batch_record" in i.path])
        crossref_batch(doc)["batch_record"] = {"path": "datasets/cache/api-pilot/x/batch-record.json", "sha256": "0" * 64}
        self.assertIn("BAD_PATH", codes(doc, self.samples))

    def test_a_sample_of_an_issued_batch_is_before_execution(self):
        doc = copy.deepcopy(self.doc)
        batch = crossref_batch(doc)
        batch["batch_state"] = "ISSUED"
        batch.pop("execution")
        batch.pop("batch_record")
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", codes(doc, self.samples))


class MultiPartSampleRules(RegisteredCase):
    def test_flags_labels_and_kind_binding(self):
        cases = {
            "representative": (lambda e: e.update(representative=True), "CROSSREF_SAMPLE_MISLABELLED"),
            "synthetic": (lambda e: e.update(synthetic=True), "CROSSREF_SAMPLE_MISLABELLED"),
            "dblp derived": (lambda e: e.update(dblp_derived=True), "API_SAMPLE_DBLP_DERIVED"),
            "label": (lambda e: e.update(label="REAL_API_PILOT_MINIMIZED_SAMPLE"), "CROSSREF_SAMPLE_MISLABELLED"),
            "other kind": (lambda e: e.update(sample_kind=vm.API_SAMPLE_KIND), "CROSSREF_SAMPLE_MISLABELLED"),
            "source": (lambda e: e.update(source="openalex"), "CROSSREF_SAMPLE_MISLABELLED"),
            "bulk mode": (lambda e: e.update(acquisition_mode="BULK_EXTRACT"), "CROSSREF_SAMPLE_MISLABELLED"),
            "dblp provenance": (lambda e: e["provenance"].update(subset_sha256="0" * 64), "API_SAMPLE_DBLP_DERIVED"),
            "release key": (lambda e: e["provenance"].update(release="2026-10-03"), "API_RELEASE_ATTRIBUTION"),
            "bad digest": (lambda e: e["provenance"].update(order_sha256="x"), "MALFORMED_INTEGRITY"),
            "other policy": (lambda e: e["provenance"].update(policy_sha256="0" * 64), "CROSSREF_SAMPLE_BATCH_DISAGREES"),
            "other script": (lambda e: e["provenance"].update(script_sha256="0" * 64), "CROSSREF_SAMPLE_BATCH_DISAGREES"),
            "no attribution": (lambda e: e["provenance"].update(attribution=" "), "MISSING_FIELD"),
            "path index": (lambda e: e["provenance"].update(part_index=5), "CROSSREF_SAMPLE_BAD_PATH"),
            "sidecar path": (lambda e: e.update(sidecar_path="datasets/samples/crossref-doi-cohort/other.meta.json"), "CROSSREF_SAMPLE_BAD_PATH"),
            "unknown batch": (lambda e: e["provenance"].update(capture_batch_id="crossref-doi-cohort-2026-11-04-b2"), "REAL_SAMPLE_BEFORE_EXECUTION"),
        }
        for name, (mutate, code) in cases.items():
            with self.subTest(case=name):
                doc = copy.deepcopy(self.doc)
                mutate([s for s in doc["real_samples"] if s.get("sample_kind") == vm.CR_SAMPLE_KIND][0])
                self.assertIn(code, codes(doc, self.samples))

    def test_a_file_under_the_cohort_directory_must_be_registered_with_the_kind(self):
        samples = dict(self.samples)
        samples[vm.CR_SAMPLES_PREFIX + "stray.jsonl"] = b"{}\n"
        self.assertIn("UNREGISTERED_SAMPLE_FILE", codes(self.doc, samples))
        doc = copy.deepcopy(self.doc)
        entry = copy.deepcopy(_sample(doc, "api-pilot-crossref-minimized-2026-11-02-b1"))
        entry.update(sample_id="x", path=vm.CR_SAMPLES_PREFIX + "x.jsonl")
        doc["real_samples"].append(entry)
        self.assertIn("CROSSREF_SAMPLE_MISLABELLED", codes(doc, self.samples))

    def test_part_bytes_must_match_and_parts_must_be_contiguous(self):
        samples = dict(self.samples)
        path = self.entries()[0]["path"]
        samples[path] = samples[path].replace(b"A test container", b"B test container")
        self.assertIn("CROSSREF_SAMPLE_HASH_MISMATCH", codes(self.doc, samples))
        doc = copy.deepcopy(self.doc)
        doc["real_samples"] = [s for s in doc["real_samples"] if not (s.get("sample_kind") == vm.CR_SAMPLE_KIND and s["provenance"]["part_index"] == 1)]
        found = codes(doc, self.samples)
        self.assertIn("CROSSREF_SAMPLE_INCONSISTENT", found)
        self.assertIn("UNREGISTERED_SAMPLE_FILE", found)

    def test_part_lines_hold_only_selected_fields_and_no_forbidden_key(self):
        cases = {
            "forbidden nested": ({"abstract": "x"}, "API_SAMPLE_FORBIDDEN_FIELD"),
            "forbidden top": ({"funder": []}, "API_SAMPLE_FORBIDDEN_FIELD"),
            "outside select": ({"subject": ["x"]}, "API_SAMPLE_UNEXPECTED_FIELD"),
            "release key": ({"snapshot": "x"}, "API_SAMPLE_RELEASE_ATTRIBUTION"),
        }
        for name, (extra, code) in cases.items():
            with self.subTest(case=name):
                doc, samples = copy.deepcopy(self.doc), dict(self.samples)
                path = [s for s in doc["real_samples"] if s.get("sample_kind") == vm.CR_SAMPLE_KIND][0]["path"]
                record = json.loads(samples[path].decode("utf-8").splitlines()[0])
                if name == "forbidden nested":
                    record["author"][0].update(extra)
                else:
                    record.update(extra)
                samples[path] = json.dumps(record, separators=(",", ":"), ensure_ascii=False).encode("utf-8") + b"\n"
                fx.resync(doc, samples)
                self.assertIn(code, codes(doc, samples))

    def test_provenance_lines_follow_the_08_field_set_and_body_rules(self):
        lines = self.samples[cap.PROVENANCE_REL].decode("ascii").splitlines()

        def with_line(index, mutate):
            doc, samples = copy.deepcopy(self.doc), dict(self.samples)
            changed = list(lines)
            record = json.loads(changed[index])
            mutate(record)
            changed[index] = json.dumps(record, separators=(",", ":"))
            samples[cap.PROVENANCE_REL] = ("\n".join(changed) + "\n").encode("ascii")
            fx.resync(doc, samples)
            meta = json.loads(samples[cap.META_REL])
            samples[cap.META_REL] = json.dumps(meta, sort_keys=True, separators=(",", ":")).encode("ascii") + b"\n"
            fx.resync(doc, samples)
            return codes(doc, samples)

        stop = len(lines) - 1
        self.assertEqual("HTTP_STATUS_STOP", json.loads(lines[stop])["outcome"])
        cases = {
            "body hash on a body-less stop": (stop, lambda r: r.update(raw_body_sha256="a" * 64, raw_body_byte_length=1)),
            "no body hash on NO_MATCH": (2, lambda r: r.update(raw_body_sha256=None)),
            "kept hash on a not-kept line": (2, lambda r: r.update(kept_line_sha256="a" * 64)),
            "wrong kept hash": (0, lambda r: r.update(kept_line_sha256="a" * 64)),
            "unknown outcome": (2, lambda r: r.update(outcome="SKIPPED")),
            "NOT_FOUND without 404": (3, lambda r: r.update(http_status=200)),
            "record without 200": (0, lambda r: r.update(http_status=404)),
            "added field": (2, lambda r: r.update(url="https://api.crossref.org/works")),
            "out of cohort order": (2, lambda r: r.update(doi=COHORT[3])),
            "bad time": (2, lambda r: r.update(retrieved_at="yesterday")),
        }
        for name, (index, mutate) in cases.items():
            with self.subTest(case=name):
                found = with_line(index, mutate)
                self.assertTrue({"CROSSREF_SAMPLE_PROVENANCE_DISAGREES", "BAD_EVIDENCE", "CROSSREF_SAMPLE_ACCOUNTING"} & set(found), found)

    def test_the_sidecar_must_agree_with_the_files_and_the_batch(self):
        cases = {
            "accounting total": (lambda m: m["accounting"].update(total=32), "CROSSREF_SAMPLE_ACCOUNTING"),
            "accounting off": (lambda m: m["accounting"].update(no_match=2, skipped=25), "CROSSREF_SAMPLE_ACCOUNTING"),
            "parts list": (lambda m: m["parts"].pop(), "PROVENANCE_DISAGREES_WITH_SIDECAR"),
            "not covered": (lambda m: m["not_covered"].pop(), "PROVENANCE_DISAGREES_WITH_SIDECAR"),
            "cohort hash": (lambda m: m["cohort"].update(sha256="0" * 64), "PROVENANCE_DISAGREES_WITH_SIDECAR"),
            "label": (lambda m: m.update(representative=True), "CROSSREF_SAMPLE_MISLABELLED"),
            "schema": (lambda m: m.update(sidecar_schema="x"), "BAD_SIDECAR"),
            "release key": (lambda m: m.update(snapshot="x"), "API_SAMPLE_RELEASE_ATTRIBUTION"),
            "run attempts": (lambda m: m["run"].update(get_attempts=8), "CROSSREF_SAMPLE_ACCOUNTING"),
            "run state": (lambda m: m["run"].update(run_state="COMPLETE", stop_reason="NONE"), "CROSSREF_SAMPLE_ACCOUNTING"),
            "no statements": (lambda m: m.update(statements=[]), "MISSING_FIELD"),
        }
        for name, (mutate, code) in cases.items():
            with self.subTest(case=name):
                self.setUp()
                meta = self.meta_doc()
                mutate(meta)
                self.set_meta(meta)
                self.assertIn(code, self.codes())
        self.setUp()
        crossref_batch(self.doc)["execution"]["accounting"]["no_match"] = 2
        crossref_batch(self.doc)["execution"]["accounting"]["skipped"] = 25
        self.assertIn("CROSSREF_SAMPLE_BATCH_DISAGREES", self.codes())

    def test_the_budgets_are_enforced_across_parts_and_sidecar(self):
        meta = self.meta_doc()
        meta["statements"].append("y" * 60000)  # a sidecar over 49,152 bytes, but under 64 KiB per file
        self.set_meta(meta)
        self.assertIn("CROSSREF_SAMPLE_OVER_CAP", self.codes())
        self.setUp()
        path = self.entries()[1]["path"]
        record = json.loads(self.samples[path].decode("utf-8"))
        record["title"] = ["x" * 70000]  # a part over 64 KiB
        self.samples[path] = json.dumps(record, separators=(",", ":")).encode("utf-8") + b"\n"
        fx.resync(self.doc, self.samples)
        found = self.codes()
        self.assertIn("CROSSREF_SAMPLE_OVER_CAP", found)
        self.assertIn("SAMPLE_FILE_TOO_LARGE", found)


if __name__ == "__main__":
    unittest.main()
