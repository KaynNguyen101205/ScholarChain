"""One named regression test per review finding. Each fails on the pre-repair behaviour."""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import contextlib
import io
import json
import unittest
from pathlib import Path
from unittest import mock

import yaml

import dataset_test_support as support
from dataset_test_support import (
    manifest,
    resync_sidecar,
    route,
    samples,
    stub_every_readiness_input,
    validate,
    validate_stubbed,
    vm,
    with_sidecar,
)

import plan_acquisition as planner

FIXTURES = "datasets/samples/fixtures/"
CAPTURE = FIXTURES + "capture-provenance.synthetic.jsonl"
OPENALEX = FIXTURES + "openalex-works.synthetic.jsonl"
DBLP = FIXTURES + "dblp-seed-works.synthetic.xml"


def _lines(sample_map, path):
    return [json.loads(line) for line in sample_map[path].decode("utf-8").splitlines()]


def _store(sample_map, path, records):
    updated = dict(sample_map)
    updated[path] = ("\n".join(json.dumps(item) for item in records) + "\n").encode("utf-8")
    return resync_sidecar(updated, path)


def _changed_record(path, mutate, index=0):
    sample_map = samples()
    records = _lines(sample_map, path)
    mutate(records[index])
    return _store(sample_map, path, records)


def _changed_text(path, old, new):
    sample_map = samples()
    content = sample_map[path].decode("utf-8")
    assert old in content
    sample_map[path] = content.replace(old, new).encode("utf-8")
    return resync_sidecar(sample_map, path)


def _run_main(function, doc_or_text):
    """Run a script's main in process, on manifest text held in memory."""
    text = doc_or_text if isinstance(doc_or_text, str) else yaml.safe_dump(doc_or_text)
    stdout, stderr = io.StringIO(), io.StringIO()
    with mock.patch.object(Path, "read_text", return_value=text):
        with contextlib.redirect_stdout(stdout), contextlib.redirect_stderr(stderr):
            code = function([])
    return code, stdout.getvalue(), stderr.getvalue()


class High(unittest.TestCase):
    def test_H1_non_mapping_datasets_is_a_structural_failure_in_both_scripts(self):
        for text in ("x", "[dblp]", "0"):
            with self.subTest(text=text):
                doc = manifest()
                doc["datasets"] = yaml.safe_load(text)
                result = validate(doc)
                self.assertEqual(vm.EXIT_STRUCTURAL_FAIL, result.exit_code)
                self.assertIn("WRONG_TYPE", result.codes)
                code, stdout, stderr = _run_main(vm.main, doc)
                self.assertEqual(1, code)
                self.assertNotIn("17 of 17", stdout)
                code, stdout, stderr = _run_main(planner.main, doc)
                self.assertEqual(1, code)
                self.assertIn("structurally invalid", stderr)
                self.assertEqual("", stdout)

    def test_H2_a_scalar_or_mistyped_scope_cannot_erase_shared_blockers(self):
        for value in ("none", 0):
            with self.subTest(value=value):
                doc = manifest()
                doc["shared_prerequisites"] = value
                result = validate(doc)
                self.assertEqual(vm.EXIT_STRUCTURAL_FAIL, result.exit_code)
                self.assertIn("WRONG_TYPE", result.codes)
                self.assertEqual("BLOCKED", result.readiness["dblp"].state)
        doc = manifest()
        doc["shared_prerequisites"][0]["applies_to"] = ["dblp", "openalex", "crossref", "orcd"]
        self.assertIn("BAD_APPLIES_TO", validate(doc).codes)
        doc = manifest()
        doc["datasets"]["orcid"]["license_or_reuse_terms"]["unresolved_questions"] = 0
        self.assertIn("WRONG_TYPE", validate(doc).codes)

    def test_H2_a_required_shared_prerequisite_cannot_be_deleted_or_narrowed(self):
        doc = manifest()
        del doc["shared_prerequisites"][0]
        self.assertIn("MISSING_REQUIRED_RECORD", validate(doc).codes)
        doc = manifest()
        doc["shared_prerequisites"][0]["applies_to"] = ["dblp", "openalex", "crossref"]
        result = validate(doc)
        self.assertIn("BAD_APPLIES_TO", result.codes)
        self.assertIn("SP-RAW-BUCKET", [item.identifier for item in result.readiness["orcid"].blockers])

    def test_H3_a_bare_scalar_cannot_replace_a_status_field(self):
        def size(doc):
            doc["datasets"]["dblp"]["observed_downloaded_size"] = 1107081001

        def date(doc):
            route(doc, "dblp", "bulk_extract")["retrieval_date"] = "2026-11-01"

        def expected(doc):
            doc["datasets"]["dblp"]["documented_upstream_release"]["expected_source_size"] = "1 GB"

        def schema(doc):
            doc["datasets"]["openalex"]["schema_version"] = "2.0"

        for mutate in (size, date, expected, schema):
            with self.subTest(mutate=mutate.__name__):
                doc = manifest()
                mutate(doc)
                result = validate(doc)
                self.assertIn("WRONG_TYPE", result.codes)
                self.assertEqual(vm.EXIT_STRUCTURAL_FAIL, result.exit_code)
        doc = manifest()
        doc["datasets"]["dblp"]["integrity"]["published_source_metadata"] = "not a checksum"
        self.assertIn("MALFORMED_INTEGRITY", validate(doc).codes)


    def test_H3_a_status_valid_elsewhere_is_rejected_on_the_wrong_field(self):
        def schema(doc):
            doc["datasets"]["dblp"]["schema_version"]["status"] = "DECIDED"
            doc["datasets"]["dblp"]["schema_version"]["evidence"] = dict(support.GATE_EVIDENCE)

        def date(doc):
            route(doc, "dblp", "bulk_extract")["retrieval_date"] = {"status": "UNVERIFIED", "next_step": "x"}

        def size(doc):
            doc["datasets"]["dblp"]["observed_downloaded_size"] = {"status": "UNVERIFIED", "next_step": "x"}

        for mutate in (schema, date, size):
            with self.subTest(mutate=mutate.__name__):
                doc = manifest()
                mutate(doc)
                self.assertIn("BAD_STATUS", validate_stubbed(doc).codes)

    def test_H1_a_fifth_source_is_rejected_even_when_the_scope_lists_it(self):
        doc = manifest()
        doc["datasets"]["fifth"] = doc["datasets"]["dblp"]
        doc["candidate_scope"]["sources"].append("fifth")
        self.assertIn("UNKNOWN_SOURCE", validate(doc).codes)

    def test_H2_applies_to_values_are_checked_on_every_prerequisite_and_decision(self):
        doc = manifest()
        doc["shared_prerequisites"].append(
            dict(doc["shared_prerequisites"][0], id="SP-EXTRA", applies_to=["orcd"])
        )
        self.assertIn("BAD_APPLIES_TO", validate(doc).codes)
        doc = manifest()
        doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]["applies_to"] = ["orcid", "orcd"]
        self.assertIn("BAD_APPLIES_TO", validate(doc).codes)


class Medium(unittest.TestCase):
    def test_M1_a_pending_decision_blocks_with_its_route_links_removed(self):
        doc = stub_every_readiness_input(manifest())
        doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]["status"] = "PENDING"
        doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"].pop("evidence")
        route(doc, "orcid", "bulk_extract")["decision_refs"] = []
        route(doc, "orcid", "live_api")["decision_refs"] = []
        readiness = vm.compute_readiness(doc)
        self.assertEqual("BLOCKED", readiness["orcid"].state)
        self.assertIn("DEC-3-ORCID-SAMPLE-ROUTE", [item.identifier for item in readiness["orcid"].blockers])

    def test_M1_a_decision_cannot_be_deleted_or_rescoped_away(self):
        doc = manifest()
        del doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]
        self.assertIn("MISSING_REQUIRED_RECORD", validate(doc).codes)
        self.assertEqual("BLOCKED", vm.compute_readiness(doc)["orcid"].state)
        doc = stub_every_readiness_input(manifest())
        decision = doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]
        decision.update(status="PENDING", applies_to=["dblp"])
        self.assertIn("BAD_APPLIES_TO", validate_stubbed(doc).codes)
        self.assertEqual("BLOCKED", vm.compute_readiness(doc)["orcid"].state)

    def test_M1_deleting_unresolved_questions_fails_and_blocks(self):
        doc = stub_every_readiness_input(manifest())
        del doc["datasets"]["orcid"]["license_or_reuse_terms"]["unresolved_questions"]
        self.assertIn("MISSING_FIELD", validate_stubbed(doc).codes)
        self.assertEqual("BLOCKED", vm.compute_readiness(doc)["orcid"].state)

    def test_M2_ready_cannot_coexist_with_zero_limits_a_dry_run_script_or_open_fields(self):
        def limits(doc):
            doc["stage"]["authorized_limits"] = {"network_requests": 0, "payload_bytes": 0}

        def planner_script(doc):
            route(doc, "dblp", "bulk_extract")["retrieval"]["script"] = "datasets/scripts/plan_acquisition.py"

        def schema(doc):
            doc["datasets"]["openalex"]["schema_version"] = {"status": "UNVERIFIED", "next_step": "x"}

        def transfer(doc):
            route(doc, "dblp", "bulk_extract")["expected_transfer_size"] = {"status": "UNVERIFIED", "next_step": "x"}

        def policy(doc):
            doc["datasets"]["orcid"]["selected_subset_rule"] = {"status": "PENDING_DECISION", "next_step": "x"}

        def proposed_limits(doc):
            route(doc, "dblp", "bulk_extract")["proposed_limits"]["status"] = "PROPOSED"

        for mutate, source in (
            (limits, "dblp"),
            (planner_script, "dblp"),
            (schema, "openalex"),
            (transfer, "dblp"),
            (policy, "orcid"),
            (proposed_limits, "dblp"),
        ):
            with self.subTest(mutate=mutate.__name__):
                doc = stub_every_readiness_input(manifest())
                mutate(doc)
                self.assertEqual("BLOCKED", vm.compute_readiness(doc)[source].state)

    def test_M2_a_dry_run_script_is_rejected_as_retrieval(self):
        doc = manifest()
        route(doc, "dblp", "bulk_extract")["retrieval"] = {
            "status": "IMPLEMENTED",
            "script": "datasets/scripts/plan_acquisition.py",
        }
        self.assertIn("RETRIEVAL_IS_DRY_RUN", validate(doc).codes)

    def test_M2_clearance_cannot_cite_an_order_that_authorizes_nothing(self):
        doc = manifest()
        doc["shared_prerequisites"][0]["status"] = "SATISFIED"
        doc["shared_prerequisites"][0]["evidence"] = {
            "path": "docs/agent-runs/phase-03/phase-3b/00-work-order.txt",
            "section": "test",
            "observed_at": "2026-11-01",
            "verification": "RECORDED_GATE_EVIDENCE",
        }
        self.assertIn("NON_AUTHORIZING_EVIDENCE", validate(doc).codes)

    def test_M3_a_capture_record_cannot_drop_its_mode(self):
        def mutate(record):
            del record["acquisitionMode"]
            record["releaseId"] = "2026-annual"

        codes = validate(manifest(), _changed_record(CAPTURE, mutate)).codes
        self.assertIn("MISSING_MODE", codes)
        self.assertIn("FIXTURE_REAL_SNAPSHOT_CLAIM", codes)

    def test_M3_release_keys_fail_on_a_record_with_no_mode(self):
        for key, value in (("snapshot", "2026-10-14"), ("releaseId", "manifest.date=2026-10-14")):
            with self.subTest(key=key):

                def mutate(record):
                    record[key] = value

                codes = validate(manifest(), _changed_record(OPENALEX, mutate)).codes
                self.assertIn("FIXTURE_REAL_SNAPSHOT_CLAIM", codes)

    def test_M3_a_bulk_record_cannot_carry_capture_identity(self):
        def mutate(record):
            record["captureBatchId"] = "fixture-capture-0001"

        codes = validate(manifest(), _changed_record(CAPTURE, mutate, index=4)).codes
        self.assertIn("BULK_WITH_CAPTURE_IDENTITY", codes)

    def test_M3_a_bulk_record_cannot_carry_a_snapshot_key(self):
        def mutate(record):
            record["snapshot"] = "2026-10-03"

        codes = validate(manifest(), _changed_record(CAPTURE, mutate, index=4)).codes
        self.assertIn("FIXTURE_REAL_SNAPSHOT_CLAIM", codes)

    def test_M4_a_provenance_field_list_cannot_declare_a_release(self):
        for name in ("releaseId", "fileUri"):
            with self.subTest(name=name):
                doc = manifest()
                route(doc, "crossref", "live_api")["capture_identity"]["record_provenance_fields"].append(name)
                self.assertIn("API_RELEASE_ATTRIBUTION", validate(doc).codes)

    def test_M4_a_release_value_under_an_api_route_is_rejected(self):
        for value in ("10.13003/nggf-vt1j", "manifest.date=2026-10-14", "10.4230/dblp.xml.2026-10-03", "2026-annual"):
            with self.subTest(value=value):
                doc = manifest()
                route(doc, "crossref", "live_api")["capture_identity"]["source_version"] = value
                self.assertIn("API_RELEASE_ATTRIBUTION", validate(doc).codes)

    def test_M4_a_release_value_on_an_api_artifact_is_rejected(self):
        doc = manifest()
        doc["stage"]["acquisition_execution"] = "IMPLEMENTED"
        doc["datasets"]["openalex"]["locally_acquired_artifacts"].append(
            {
                "artifact_id": "x",
                "acquisition_mode": "LIVE_API",
                "capture_batch_id": "batch-1",
                "raw_body_sha256": "a" * 64,
                "byte_size": 1,
                "retrieved_at": "2026-11-01T00:00:00Z",
                "retrieval_evidence": support.STUB_AUTHORIZATION_PATH,
                "pin": "manifest.date=2026-10-14",
            }
        )
        self.assertIn("API_RELEASE_ATTRIBUTION", validate_stubbed(doc).codes)

    def _artifact(self, **changes):
        artifact = {
            "artifact_id": "dblp-test",
            "acquisition_mode": "BULK_EXTRACT",
            "release_id": "10.4230/dblp.xml.2026-10-03",
            "file_sha256": "a" * 64,
            "byte_size": 1,
            "retrieved_at": "2026-11-01T00:00:00Z",
            "retrieval_evidence": support.STUB_AUTHORIZATION_PATH,
        }
        artifact.update(changes)
        return artifact

    def test_M5_any_artifact_fails_while_execution_is_not_implemented(self):
        doc = manifest()
        doc["stage"]["acquisition_execution"] = "NOT_IMPLEMENTED"  # the real manifest is IMPLEMENTED since Phase 3E
        doc["datasets"]["dblp"]["locally_acquired_artifacts"].append(self._artifact())
        self.assertIn("ARTIFACT_BEFORE_EXECUTION", validate_stubbed(doc).codes)

    def test_M5_future_artifacts_are_typed_and_their_evidence_must_exist(self):
        for changes, code in (
            ({"byte_size": "1"}, "WRONG_TYPE"),
            ({"byte_size": True}, "WRONG_TYPE"),
            ({"retrieved_at": "yesterday"}, "WRONG_TYPE"),
            ({"retrieval_evidence": "docs/agent-runs/test"}, "BAD_EVIDENCE"),
            ({"retrieval_evidence": "docs/agent-runs/phase-03/phase-3b/00-work-order.txt"}, "NON_AUTHORIZING_EVIDENCE"),
        ):
            with self.subTest(changes=changes):
                doc = manifest()
                doc["stage"]["acquisition_execution"] = "IMPLEMENTED"
                doc["datasets"]["dblp"]["locally_acquired_artifacts"].append(self._artifact(**changes))
                self.assertIn(code, validate_stubbed(doc).codes)

    def test_M6_a_proposal_is_not_labelled_as_an_observation(self):
        doc = manifest()
        entries = doc["datasets"]["orcid"]["known_limitations"]
        entry = [item for item in entries if "that source's claim" in item.get("statement", "")][0]
        self.assertEqual("PROPOSED", entry["status"])
        self.assertIn("next_step", entry)
        entry.update(status="OBSERVED_INHERITED", evidence=dict(support.INHERITED_EVIDENCE, section="levels, a proposal"))
        entry.pop("next_step")
        self.assertIn("PROPOSAL_AS_OBSERVATION", validate(doc).codes)

    def test_M7_a_proposal_cannot_hold_an_unattributed_observation(self):
        for text in ("Keyless rate observed at 10 req/s.", "Costs about $18.", "25,000 reads/day per IP"):
            with self.subTest(text=text):
                doc = manifest()
                route(doc, "openalex", "live_api")["proposed_limits"]["limits"].append(text)
                self.assertIn("UNATTRIBUTED_OBSERVATION", validate(doc).codes)

    def test_M7_service_limits_are_observations_with_evidence_in_the_real_manifest(self):
        doc = manifest()
        for source, mode, text in (
            ("openalex", "live_api", "10 req/s"),
            ("crossref", "live_api", "Public 5 req/s"),
            ("crossref", "bulk_extract", "$18"),
            ("orcid", "live_api", "12 req/s"),
        ):
            with self.subTest(source=source, text=text):
                items = route(doc, source, mode)["observed_service_limits"]
                matches = [item for item in items if text in item["quote"]]
                self.assertTrue(matches)
                self.assertEqual("OBSERVED_INHERITED", matches[0]["status"])
                self.assertEqual("2026-11-01", matches[0]["evidence"]["observed_at"])
                self.assertEqual([], [t for t in route(doc, source, mode)["proposed_limits"]["limits"] if text in t])

    def test_M8_dblp_keys_stay_in_the_fixture_namespace(self):
        sample_map = _changed_text(DBLP, "fixture/synthetic/work-0001", "conf/sigmod/Smith20")
        self.assertIn("FIXTURE_REAL_IDENTIFIER", validate(manifest(), sample_map).codes)

    def test_M8_openalex_ids_stay_in_the_fixture_namespace(self):
        sample_map = _changed_text(OPENALEX, "fixture-openalex:W9000000001", "W2741809807")
        self.assertIn("FIXTURE_REAL_IDENTIFIER", validate(manifest(), sample_map).codes)

    def test_M8_capture_ids_stay_in_the_fixture_namespace(self):
        def mutate(record):
            record["captureBatchId"] = "batch-2026"

        self.assertIn("FIXTURE_REAL_IDENTIFIER", validate(manifest(), _changed_record(CAPTURE, mutate)).codes)

    def test_M8_a_capture_id_with_a_matching_uri_is_still_namespaced(self):
        def mutate(record):
            record["captureBatchId"] = "batch-2026"
            record["rawObjectUri"] = "s3://${RAW_BUCKET}/crossref/api_capture/capture_batch_id=batch-2026/r.json"

        self.assertIn("FIXTURE_REAL_IDENTIFIER", validate(manifest(), _changed_record(CAPTURE, mutate)).codes)

    def test_M8_a_bare_openalex_id_is_rejected_in_any_field(self):
        def mutate(record):
            record["fixture_scenario"] = "copied from W2741809807"

        self.assertIn("FIXTURE_REAL_IDENTIFIER", validate(manifest(), _changed_record(FIXTURES + "crossref-works.synthetic.jsonl", mutate)).codes)

    def test_M8_an_openalex_id_of_another_form_is_rejected(self):
        def mutate(record):
            record["id"] = "https-style-real-id"

        self.assertIn("FIXTURE_REAL_IDENTIFIER", validate(manifest(), _changed_record(OPENALEX, mutate)).codes)

    def test_M8_any_name_key_needs_the_fixture_prefix(self):
        for key in ("display_name", "name", "family", "given"):
            with self.subTest(key=key):

                def mutate(record):
                    record[key] = "Ada Lovelace"

                codes = validate(manifest(), _changed_record(OPENALEX, mutate)).codes
                self.assertIn("FIXTURE_NOT_FICTIONAL", codes)


class Low(unittest.TestCase):
    def test_L1_structurally_bad_sections_exit_one_without_a_traceback(self):
        def stage(doc):
            doc["stage"] = "x"

        def routes(doc):
            doc["datasets"]["dblp"]["planned_acquisition_routes"] = "x"

        for mutate in (stage, routes):
            with self.subTest(mutate=mutate.__name__):
                doc = manifest()
                mutate(doc)
                code, _, stderr = _run_main(planner.main, doc)
                self.assertEqual(1, code)
                self.assertIn("WRONG_TYPE", stderr)

    def test_L1_unhashable_status_and_verification_do_not_raise(self):
        doc = manifest()
        doc["datasets"]["dblp"]["schema_version"]["status"] = ["x"]
        self.assertIn("UNKNOWN_STATUS", validate(doc).codes)
        doc = manifest()
        doc["datasets"]["dblp"]["schema_version"]["evidence"]["verification"] = ["x"]
        self.assertIn("FRESH_VERIFICATION_CLAIM", validate(doc).codes)

    def test_L2_route_blockers_stay_visible_when_the_other_mode_is_ready(self):
        doc = stub_every_readiness_input(manifest())
        route(doc, "openalex", "live_api")["prerequisites"].append(
            {"id": "VISIBLE", "status": "OPEN", "statement": "x", "owner": "human", "next_step": "x"}
        )
        readiness = vm.compute_readiness(doc)["openalex"]
        self.assertEqual({"bulk_extract": "READY", "live_api": "BLOCKED"}, readiness.modes)
        self.assertEqual("READY", readiness.state)
        self.assertIn("live_api/VISIBLE", [item.identifier for item in readiness.route_blockers])
        lines = planner._route_lines("openalex", "live_api", route(doc, "openalex", "live_api"), readiness.route_blockers, "BLOCKED")
        text = "\n".join(lines)
        self.assertIn("VISIBLE", text)
        self.assertNotIn("none specific to this mode", text)

    def test_L3_only_the_exact_documented_paths_are_exempt(self):
        for path in ("datasets/samples/real/README.md", "datasets/samples/fixtures/README.md", "datasets/samples/real/.gitkeep"):
            with self.subTest(path=path):
                sample_map = samples()
                sample_map[path] = b"a real record"
                self.assertIn("UNREGISTERED_SAMPLE_FILE", validate(manifest(), sample_map).codes)
        self.assertEqual({"datasets/samples/.gitkeep", "datasets/samples/README.md"}, vm.EXEMPT_SAMPLE_PATHS)
        self.assertNotIn("UNREGISTERED_SAMPLE_FILE", validate(manifest()).codes)

    def test_L4_wrapping_xml_records_cannot_hide_them(self):
        sample_map = _changed_text(DBLP, "<dblp>\n", "<dblp>\n<wrap>\n")
        content = sample_map[DBLP].decode("utf-8").replace("</dblp>", "</wrap>\n</dblp>").encode("utf-8")
        sample_map[DBLP] = content
        self.assertIn("FIXTURE_PARSE_ERROR", validate(manifest(), resync_sidecar(sample_map, DBLP)).codes)

    def test_L4_a_keyed_wrapper_cannot_hide_records(self):
        old = '<inproceedings key="fixture/synthetic/work-0003">'
        new = '<wrap key="fixture/synthetic/wrap"><inner><article key="fixture/synthetic/hidden"/></inner></wrap>' + old
        self.assertIn("FIXTURE_PARSE_ERROR", validate(manifest(), _changed_text(DBLP, old, new)).codes)

    def test_L4_invented_source_buckets_are_rejected(self):
        def mutate(record):
            record["sourceType"] = "CROSSREF2"

        self.assertIn("UNKNOWN_SOURCE", validate(manifest(), _changed_record(CAPTURE, mutate)).codes)

        def sidecar(data):
            data["fixtures"][1]["source"] = "openalex2"

        doc = manifest()
        doc["synthetic_fixtures"][1]["source"] = "openalex2"
        self.assertIn("UNKNOWN_SOURCE", validate(doc, with_sidecar(samples(), sidecar)).codes)


if __name__ == "__main__":
    unittest.main()
