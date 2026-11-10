"""Named regressions for the second review. Each failed on the Repair 01 code."""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import unittest

import dataset_test_support as support
from dataset_test_support import manifest, route, samples, stub_every_readiness_input, validate, validate_stubbed, vm

from test_review_regressions import CAPTURE, DBLP, OPENALEX, _changed_record, _changed_text

WORK_ORDER = "docs/agent-runs/phase-03/phase-3b/00-work-order.txt"
PHASE_2_FILE = "docs/agent-runs/phase-02/evidence-index.md"
REAL_PATH = "datasets/samples/real/dblp/sample.xml"
DOCUMENTED = {
    "path": support.STUB_AUTHORIZATION_PATH,
    "section": "FAQ read",
    "observed_at": "2026-12-01",
    "verification": "RECORDED_DOCUMENTATION_READ",
    "evidence_kind": "EXTRACTED_PAGE_TEXT",
    "reader": {"kind": "human", "identity": "a named person in a test", "read_by_claude": False, "read_by_human": True},
}


def _clearance(path):
    return {"path": path, "section": "test", "observed_at": "2026-11-01", "verification": "RECORDED_GATE_EVIDENCE"}


def _satisfied(doc, path):
    doc["shared_prerequisites"][0]["status"] = "SATISFIED"
    doc["shared_prerequisites"][0]["evidence"] = _clearance(path)


def _implemented(doc, payload_bytes=0):
    doc["stage"]["acquisition_execution"] = "IMPLEMENTED"
    doc["stage"]["authorized_limits"] = {"network_requests": 0, "payload_bytes": payload_bytes}


def _bulk_artifact(identifier="dblp-test", byte_size=1, evidence=PHASE_2_FILE):
    return {
        "artifact_id": identifier,
        "acquisition_mode": "BULK_EXTRACT",
        "release_id": "10.4230/dblp.xml.2026-10-03",
        "file_sha256": "a" * 64,
        "byte_size": byte_size,
        "retrieved_at": "2026-11-01T00:00:00Z",
        "retrieval_evidence": evidence,
    }


def _api_real_sample(**provenance):
    base = {"capture_batch_id": "batch-1", "retrieved_at": "2026-11-01T00:00:00Z", "raw_body_sha256": "a" * 64}
    return {
        "sample_id": "api-real-test",
        "path": REAL_PATH,
        "source": "openalex",
        "classification": "REAL_SOURCE_SAMPLE",
        "counts_as_real_linkage": True,
        "acquisition_mode": "LIVE_API",
        "provenance": dict(base, **provenance),
        "redistribution_review": {"status": "DECIDED", "evidence": dict(support.GATE_EVIDENCE)},
    }


def _real_sample_map():
    sample_map = samples()
    sample_map[REAL_PATH] = b"{}\n"
    return sample_map


class PathNormalization(unittest.TestCase):
    def test_N1_non_canonical_evidence_paths_cannot_bypass_the_non_authorizing_rule(self):
        for path in (
            "docs/agent-runs/phase-03/./phase-3b/00-work-order.txt",
            "docs/agent-runs/../../README.md",
            "../README.md",
            "docs//agent-runs/phase-03/phase-3b/00-work-order.txt",
            "/home/namkhanh/ScholarChain/docs/agent-runs/phase-03/phase-3b/00-work-order.txt",
        ):
            with self.subTest(path=path):
                doc = manifest()
                _satisfied(doc, path)
                self.assertIn("BAD_PATH", validate(doc).codes)

    def test_guard_a_canonical_work_order_path_is_still_non_authorizing(self):
        doc = manifest()
        _satisfied(doc, WORK_ORDER)
        codes = validate(doc).codes
        self.assertIn("NON_AUTHORIZING_EVIDENCE", codes)
        self.assertNotIn("BAD_PATH", codes)

    def test_N1_a_traversing_script_path_cannot_hide_the_planner(self):
        script = "datasets/scripts/../scripts/plan_acquisition.py"
        doc = manifest()
        route(doc, "dblp", "bulk_extract")["retrieval"] = {"status": "IMPLEMENTED", "script": script}
        self.assertIn("BAD_PATH", validate(doc).codes)
        doc = stub_every_readiness_input(manifest())
        route(doc, "dblp", "bulk_extract")["retrieval"]["script"] = script
        self.assertEqual("BLOCKED", vm.compute_readiness(doc)["dblp"].state)

    def test_N1_a_retrieval_script_must_be_a_real_script_file(self):
        for script in ("datasets/scripts/.gitkeep", "datasets/scripts/notes.txt", "datasets/scripts"):
            with self.subTest(script=script):
                doc = manifest()
                route(doc, "dblp", "bulk_extract")["retrieval"] = {"status": "IMPLEMENTED", "script": script}
                self.assertIn("BAD_RETRIEVAL_SCRIPT", validate(doc).codes)

    def test_N1_a_directory_does_not_count_as_an_existing_evidence_file(self):
        self.assertFalse(vm.default_path_exists("docs/agent-runs"))

    def test_N1_artifact_evidence_paths_are_normalized(self):
        doc = manifest()
        _implemented(doc, 1)
        evidence = "docs/agent-runs/phase-03/./phase-3b/00-work-order.txt"
        doc["datasets"]["dblp"]["locally_acquired_artifacts"].append(_bulk_artifact(evidence=evidence))
        self.assertIn("BAD_PATH", validate(doc).codes)


class ArtifactLimits(unittest.TestCase):
    def test_N2_an_artifact_cannot_exceed_zero_authorized_bytes(self):
        doc = manifest()
        _implemented(doc, 0)
        doc["datasets"]["dblp"]["locally_acquired_artifacts"].append(_bulk_artifact())
        self.assertIn("ARTIFACT_EXCEEDS_LIMIT", validate(doc).codes)

    def test_N2_an_artifact_at_the_limit_passes_and_one_byte_more_fails(self):
        for size, failing in ((5, False), (6, True)):
            with self.subTest(size=size):
                doc = manifest()
                _implemented(doc, 5)
                doc["datasets"]["dblp"]["locally_acquired_artifacts"].append(_bulk_artifact(byte_size=size))
                self.assertEqual(failing, "ARTIFACT_EXCEEDS_LIMIT" in validate(doc).codes)

    def test_N2_artifacts_are_summed_against_the_limit(self):
        doc = manifest()
        _implemented(doc, 5)
        artifacts = doc["datasets"]["dblp"]["locally_acquired_artifacts"]
        artifacts.extend([_bulk_artifact("one", 3), _bulk_artifact("two", 3)])
        self.assertIn("ARTIFACT_EXCEEDS_LIMIT", validate(doc).codes)


class XmlReleaseRule(unittest.TestCase):
    def assert_claim(self, old, new):
        self.assertIn("FIXTURE_REAL_SNAPSHOT_CLAIM", validate(manifest(), _changed_text(DBLP, old, new)).codes)

    def test_N3_a_release_attribute_on_an_xml_record_is_rejected(self):
        old = 'key="fixture/synthetic/work-0001"'
        self.assert_claim(old, old + ' snapshot="2026-10-03"')
        self.assert_claim(old, old + ' release="x"')

    def test_N3_release_text_in_an_xml_record_is_rejected(self):
        old = "<pages>1-2</pages>"
        for text in ("<note>snapshot=2026-10-03</note>", "<note>release 2026-10-14</note>", "<note>2026-annual</note>", "<release>x</release>"):
            with self.subTest(text=text):
                self.assert_claim(old, old + text)

    def test_N3_file_uri_is_anchored_to_the_full_fixture_form(self):
        for uri in (
            "s3://x/snapshot=2026-10-03/snapshot=fixture-release-dblp-0001/f.xml",
            "s3://${RAW_BUCKET}/dblp/snapshot=2026-10-03/snapshot=fixture-release-dblp-0001/f.xml",
            "s3://${RAW_BUCKET}/crossref/snapshot=fixture-release-dblp-0001/f.xml",
        ):
            with self.subTest(uri=uri):

                def mutate(record):
                    record["fileUri"] = uri

                codes = validate(manifest(), _changed_record(CAPTURE, mutate, index=4)).codes
                self.assertIn("FIXTURE_REAL_SNAPSHOT_CLAIM", codes)


class HonestReadiness(unittest.TestCase):
    def _item(self, doc, name):
        items = route(doc, "dblp", "bulk_extract")["required_acquisition_evidence"]
        return [entry for entry in items if entry["item"] == name][0]

    def _documented(self, doc, evidence=None):
        item = self._item(doc, "download_rate_limits")
        item.clear()
        item.update(item="download_rate_limits", status="OBSERVED_DOCUMENTED", value="a recorded limit", evidence=evidence or dict(DOCUMENTED))
        return item

    def test_N4_a_later_documented_observation_is_accepted_and_clears_the_fact(self):
        doc = manifest()
        self._documented(doc)
        result = validate_stubbed(doc)
        self.assertEqual([], [str(issue) for issue in result.issues])
        self.assertIn("OBSERVED_DOCUMENTED", vm.EVIDENCE_CLEARED)
        cleared = [item.identifier for item in result.readiness["dblp"].route_blockers]
        self.assertNotIn("bulk_extract/download_rate_limits", cleared)

    def test_N4_a_documented_observation_needs_a_valid_non_3a_citation(self):
        for changes, code in (
            ({"path": "docs/agent-runs/phase-03/phase-3a/03-dataset-engineer-report.md"}, "NON_AUTHORIZING_EVIDENCE"),
            ({"path": WORK_ORDER}, "NON_AUTHORIZING_EVIDENCE"),
            ({"path": "docs/agent-runs/phase-03/./phase-3a/03-dataset-engineer-report.md"}, "BAD_PATH"),
            ({"observed_at": "soon"}, "BAD_EVIDENCE"),
            ({"verification": "RECORDED_GATE_EVIDENCE"}, "BAD_DOCUMENTED_OBSERVATION"),
        ):
            with self.subTest(changes=changes):
                doc = manifest()
                self._documented(doc, dict(DOCUMENTED, **changes))
                self.assertIn(code, validate_stubbed(doc).codes)

    def test_N4_a_fact_learned_during_acquisition_does_not_block_but_is_not_known(self):
        doc = manifest()
        item = self._item(doc, "anonymous_payload_get")
        self.assertEqual("RESOLVED_AT_ACQUISITION", item["status"])
        identifiers = [blocker.identifier for blocker in vm.compute_readiness(doc)["dblp"].route_blockers]
        self.assertNotIn("bulk_extract/anonymous_payload_get", identifiers)
        item["value"] = "anonymous GET works"
        self.assertIn("VALUE_WITH_UNKNOWN_STATUS", validate(doc).codes)

    def test_N4_a_pre_acquisition_fact_cannot_be_deferred_to_acquisition(self):
        doc = manifest()
        item = self._item(doc, "download_rate_limits")
        item["status"] = "RESOLVED_AT_ACQUISITION"
        self.assertIn("BAD_STATUS", validate(doc).codes)

    def test_R1_target_and_cost_facts_cannot_be_deferred_to_acquisition(self):
        for source, name in (
            ("crossref", "requester_pays_2026_object_key"),
            ("crossref", "requester_pays_current_cost"),
            ("orcid", "individual_file_urls"),
        ):
            with self.subTest(name=name):
                doc = manifest()
                items = route(doc, source, "bulk_extract")["required_acquisition_evidence"]
                item = [entry for entry in items if entry["item"] == name][0]
                self.assertEqual("UNVERIFIED", item["status"])
                identifiers = [blocker.identifier for blocker in vm.compute_readiness(doc)[source].route_blockers]
                self.assertIn(f"bulk_extract/{name}", identifiers)
                item["status"] = "RESOLVED_AT_ACQUISITION"
                self.assertIn("BAD_STATUS", validate(doc).codes)

    def test_N4_post_acquisition_fields_may_defer_and_stay_unknown(self):
        doc = manifest()
        self.assertEqual("RESOLVED_AT_ACQUISITION", doc["datasets"]["openalex"]["schema_version"]["status"])
        self.assertEqual("RESOLVED_AT_ACQUISITION", route(doc, "openalex", "live_api")["expected_transfer_size"]["status"])
        self.assertEqual([], [str(issue) for issue in validate(doc).issues])

    def test_N4_the_stub_makes_no_false_3a_citation(self):
        def visit(node):
            if isinstance(node, dict):
                if node.get("value") == "stub value":
                    self.assertEqual("OBSERVED_DOCUMENTED", node["status"])
                    self.assertFalse(node["evidence"]["path"].startswith(vm.INHERITED_PATH_PREFIX))
                for child in node.values():
                    visit(child)
            elif isinstance(node, list):
                for child in node:
                    visit(child)

        visit(stub_every_readiness_input(manifest()))


class SmallFindings(unittest.TestCase):
    def test_N5_a_source_update_date_is_not_a_release_attribution(self):
        doc = manifest()
        _implemented(doc)
        doc["real_samples"].append(_api_real_sample(source_updated_at="2026-10-14"))
        self.assertNotIn("API_RELEASE_ATTRIBUTION", validate_stubbed(doc, _real_sample_map()).codes)

    def test_guard_a_label_on_an_identity_field_is_still_rejected(self):
        doc = manifest()
        route(doc, "openalex", "live_api")["capture_identity"]["source_version"] = "2026-10-14"
        self.assertIn("API_RELEASE_ATTRIBUTION", validate(doc).codes)
        doc = manifest()
        _implemented(doc)
        doc["real_samples"].append(_api_real_sample(source_updated_at="2026-annual"))
        self.assertIn("API_RELEASE_ATTRIBUTION", validate_stubbed(doc, _real_sample_map()).codes)
        codes = validate_stubbed(doc, _real_sample_map()).codes
        self.assertNotIn("REAL_SAMPLE_BEFORE_EXECUTION", codes)

    def test_N6_inline_title_markup_is_accepted(self):
        old = "<title>Synthetic Fixture Study of Placeholder Graphs.</title>"
        new = "<title>Synthetic <i>Fixture</i> Study of Placeholder Graphs.</title>"
        self.assertEqual([], [str(issue) for issue in validate(manifest(), _changed_text(DBLP, old, new)).issues])

    def test_guard_a_keyed_record_cannot_hide_inside_a_title(self):
        old = "<title>Synthetic Fixture Study of Placeholder Graphs.</title>"
        new = '<title>x<article key="fixture/synthetic/hidden"><year>2001</year></article></title>'
        self.assertIn("FIXTURE_PARSE_ERROR", validate(manifest(), _changed_text(DBLP, old, new)).codes)

    def test_guard_markup_outside_a_title_is_still_rejected(self):
        new = "<pages><i>1-2</i></pages>"
        self.assertIn("FIXTURE_PARSE_ERROR", validate(manifest(), _changed_text(DBLP, "<pages>1-2</pages>", new)).codes)

    def test_N7_the_single_get_quote_cites_its_c13_refinement(self):
        items = route(manifest(), "openalex", "live_api")["observed_service_limits"]
        item = [entry for entry in items if "Single-entity GETs are free" in entry["quote"]][0]
        sections = [entry["section"] for entry in item["additional_evidence"]]
        self.assertTrue([section for section in sections if "C13" in section])
        text = (support.REPO_ROOT / item["additional_evidence"][0]["path"]).read_text(encoding="utf-8")
        self.assertIn(item["refinement"], text)

    def test_N8_a_not_planned_route_cannot_hold_retrieval_values(self):
        doc = manifest()
        route(doc, "dblp", "live_api")["retrieval_date"] = "2026-11-01"
        self.assertIn("UNKNOWN_KEY", validate(doc).codes)

    def test_N8_unknown_dataset_and_route_keys_fail(self):
        doc = manifest()
        doc["datasets"]["dblp"]["downloaded_bytes"] = 1107081001
        self.assertIn("UNKNOWN_KEY", validate(doc).codes)
        doc = manifest()
        route(doc, "orcid", "bulk_extract")["downloaded_bytes"] = 1
        self.assertIn("UNKNOWN_KEY", validate(doc).codes)

    def test_N9_a_real_sample_fails_before_acquisition_execution_exists(self):
        doc = manifest()
        doc["stage"]["acquisition_execution"] = "NOT_IMPLEMENTED"  # the real manifest is IMPLEMENTED since Phase 3E
        doc["real_samples"].append(_api_real_sample())
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", validate_stubbed(doc, _real_sample_map()).codes)

    def test_M8_remainder_list_valued_author_strings_are_checked(self):
        def mutate(record):
            record["authors"] = ["Ada Lovelace"]

        self.assertIn("FIXTURE_NOT_FICTIONAL", validate(manifest(), _changed_record(OPENALEX, mutate)).codes)


if __name__ == "__main__":
    unittest.main()
