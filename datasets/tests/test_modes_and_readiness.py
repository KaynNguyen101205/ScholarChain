"""Bulk and API attribution rules, and computed acquisition readiness."""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import unittest

import dataset_test_support as support
from dataset_test_support import manifest, route, stub_every_readiness_input, validate, validate_stubbed, vm

API_ROUTES = (("openalex", "live_api"), ("crossref", "live_api"), ("orcid", "live_api"))
BULK_ROUTES = (
    ("dblp", "bulk_extract"),
    ("openalex", "bulk_extract"),
    ("crossref", "bulk_extract"),
    ("orcid", "bulk_extract"),
)
API_ARTIFACT = {
    "artifact_id": "capture-test",
    "acquisition_mode": "LIVE_API",
    "capture_batch_id": "batch-1",
    "raw_body_sha256": "a" * 64,
    "byte_size": 1,
    "retrieved_at": "2026-11-01T00:00:00Z",
    "retrieval_evidence": support.STUB_AUTHORIZATION_PATH,
}


class ApiRecordsAndBulkReleases(unittest.TestCase):
    def test_api_routes_use_capture_identity_and_no_release(self):
        doc = manifest()
        for source, mode in API_ROUTES:
            item = route(doc, source, mode)
            self.assertEqual("captureBatchId", item["capture_identity"]["capture_id_field"])
            self.assertNotIn("release_binding", item)

    def test_bulk_routes_name_the_documented_release(self):
        doc = manifest()
        for source, mode in BULK_ROUTES:
            documented = doc["datasets"][source]["documented_upstream_release"]["release_id"]["value"]
            self.assertEqual(documented, route(doc, source, mode)["release_binding"]["release_id"])

    def test_dblp_api_is_not_planned(self):
        self.assertEqual("NOT_PLANNED", route(manifest(), "dblp", "live_api")["status"])

    def test_api_route_with_a_release_is_rejected(self):
        for source, mode in API_ROUTES:
            for key in ("release_id", "snapshot_date", "bulk_snapshot", "releaseId"):
                with self.subTest(source=source, key=key):
                    doc = manifest()
                    route(doc, source, mode)[key] = "10.13003/nggf-vt1j"
                    self.assertIn("API_RELEASE_ATTRIBUTION", validate(doc).codes)

    def test_a_release_nested_in_an_api_route_is_rejected(self):
        doc = manifest()
        route(doc, "crossref", "live_api")["capture_identity"]["snapshot"] = "2026-annual"
        self.assertIn("API_RELEASE_ATTRIBUTION", validate(doc).codes)

    def test_api_prefix_under_a_snapshot_partition_is_rejected(self):
        doc = manifest()
        route(doc, "crossref", "live_api")["s3_raw_prefix"] = "s3://${RAW_BUCKET}/crossref/snapshot=2026-annual/"
        codes = validate(doc).codes
        self.assertIn("API_RELEASE_ATTRIBUTION", codes)
        self.assertIn("BAD_RAW_PREFIX", codes)

    def test_api_route_needs_capture_identity(self):
        doc = manifest()
        del route(doc, "orcid", "live_api")["capture_identity"]
        self.assertIn("MISSING_FIELD", validate(doc).codes)

    def test_api_artifact_attributed_to_a_bulk_release_is_rejected(self):
        doc = manifest()
        artifact = dict(API_ARTIFACT, release_id="10.13003/nggf-vt1j")
        doc["datasets"]["crossref"]["locally_acquired_artifacts"].append(artifact)
        self.assertIn("API_RELEASE_ATTRIBUTION", validate(doc).codes)

    def test_api_artifact_under_a_snapshot_path_is_rejected(self):
        doc = manifest()
        artifact = dict(API_ARTIFACT, raw_object_uri="s3://${RAW_BUCKET}/crossref/snapshot=2026-annual/a.json")
        doc["datasets"]["crossref"]["locally_acquired_artifacts"].append(artifact)
        self.assertIn("API_RELEASE_ATTRIBUTION", validate(doc).codes)

    def test_a_properly_identified_api_artifact_needs_execution_and_an_authorized_byte_limit(self):
        doc = manifest()
        doc["stage"]["acquisition_execution"] = "IMPLEMENTED"
        doc["stage"]["authorized_limits"]["payload_bytes"] = 1
        doc["datasets"]["crossref"]["locally_acquired_artifacts"].append(dict(API_ARTIFACT))
        self.assertEqual([], [str(issue) for issue in validate_stubbed(doc).issues])

    def test_api_artifact_needs_capture_identity(self):
        doc = manifest()
        artifact = dict(API_ARTIFACT)
        del artifact["capture_batch_id"]
        doc["datasets"]["crossref"]["locally_acquired_artifacts"].append(artifact)
        self.assertIn("MISSING_FIELD", validate(doc).codes)

    def test_bulk_route_needs_a_release(self):
        doc = manifest()
        del route(doc, "dblp", "bulk_extract")["release_binding"]
        self.assertIn("BULK_WITHOUT_RELEASE", validate(doc).codes)

    def test_bulk_route_cannot_name_another_release(self):
        doc = manifest()
        route(doc, "dblp", "bulk_extract")["release_binding"]["release_id"] = "10.4230/dblp.xml.2026-09-01"
        self.assertIn("BULK_RELEASE_MISMATCH", validate(doc).codes)

    def test_bulk_artifact_cannot_name_another_release(self):
        doc = manifest()
        doc["datasets"]["dblp"]["locally_acquired_artifacts"].append(
            {
                "artifact_id": "x",
                "acquisition_mode": "BULK_EXTRACT",
                "release_id": "10.4230/dblp.xml.2026-09-01",
                "file_sha256": "a" * 64,
                "byte_size": 1,
                "retrieved_at": "2026-11-01T00:00:00Z",
                "retrieval_evidence": support.STUB_AUTHORIZATION_PATH,
            }
        )
        self.assertIn("BULK_RELEASE_MISMATCH", validate(doc).codes)

    def test_each_raw_prefix_uses_the_unresolved_placeholder(self):
        doc = manifest()
        for source, mode in API_ROUTES + BULK_ROUTES:
            self.assertTrue(route(doc, source, mode)["s3_raw_prefix"].startswith("s3://${RAW_BUCKET}/"))

    def test_a_real_bucket_in_a_raw_prefix_is_rejected(self):
        for prefix in ("s3://scholarchain-raw/dblp/snapshot=2026-10-03/", "s3://openalex/dblp/snapshot=2026-10-03/"):
            with self.subTest(prefix=prefix):
                doc = manifest()
                route(doc, "dblp", "bulk_extract")["s3_raw_prefix"] = prefix
                self.assertIn("BAD_RAW_PREFIX", validate(doc).codes)

    def test_an_unknown_placeholder_in_a_raw_prefix_is_rejected(self):
        doc = manifest()
        route(doc, "dblp", "bulk_extract")["s3_raw_prefix"] = "s3://${RAW_BUCKET}/${OTHER}/snapshot=2026-10-03/"
        self.assertIn("BAD_RAW_PREFIX", validate(doc).codes)

    def test_bulk_prefix_needs_its_snapshot_partition(self):
        doc = manifest()
        route(doc, "dblp", "bulk_extract")["s3_raw_prefix"] = "s3://${RAW_BUCKET}/dblp/snapshot=2026-09-01/"
        self.assertIn("BAD_RAW_PREFIX", validate(doc).codes)


class Readiness(unittest.TestCase):
    def test_pre_closure_fixture_only_dblp_computes_ready_and_the_other_three_stay_blocked(self):
        # Historical fixture (pre-closure). After the closure no source computes READY, tested in test_closure_regressions.py.
        result = validate(manifest())
        self.assertEqual(set(support.SOURCES), set(result.readiness))
        self.assertEqual("READY", result.readiness["dblp"].state)
        self.assertEqual([], result.readiness["dblp"].blockers)
        self.assertEqual("READY", result.readiness["dblp"].modes["bulk_extract"])
        for source in ("openalex", "crossref", "orcid"):
            item = result.readiness[source]
            with self.subTest(source=source):
                self.assertEqual("BLOCKED", item.state)
                self.assertTrue(item.blockers)
                self.assertNotIn("READY", item.modes.values())

    def test_structural_pass_with_blocked_readiness_is_a_distinct_outcome(self):
        result = validate(manifest())
        self.assertTrue(result.structural_pass)
        self.assertEqual(vm.EXIT_READINESS_BLOCKED, result.exit_code)
        self.assertNotEqual(vm.EXIT_STRUCTURAL_FAIL, result.exit_code)
        self.assertNotEqual(vm.EXIT_ALL_READY, result.exit_code)

    def test_a_hand_written_blocked_cannot_hide_a_computed_ready(self):
        doc = manifest()
        doc["datasets"]["dblp"]["acquisition_readiness"]["declared"] = "BLOCKED"
        result = validate(doc)
        self.assertIn("READINESS_CONTRADICTION", result.codes)
        self.assertEqual("READY", result.readiness["dblp"].state)

    def test_a_hand_written_ready_cannot_pass_while_prerequisites_are_open(self):
        for source in ("openalex", "crossref", "orcid"):
            with self.subTest(source=source):
                doc = manifest()
                doc["datasets"][source]["acquisition_readiness"]["declared"] = "READY"
                result = validate(doc)
                self.assertIn("READINESS_CONTRADICTION", result.codes)
                self.assertEqual(vm.EXIT_STRUCTURAL_FAIL, result.exit_code)
                self.assertEqual("BLOCKED", result.readiness[source].state)

    def test_a_declared_value_outside_the_vocabulary_fails(self):
        doc = manifest()
        doc["datasets"]["dblp"]["acquisition_readiness"]["declared"] = "MOSTLY_READY"
        self.assertIn("BAD_STATUS", validate(doc).codes)

    def test_ready_branch_is_reachable_with_stubbed_inputs_and_proves_no_authorization(self):
        result = validate_stubbed(stub_every_readiness_input(manifest()))
        self.assertEqual([], [str(issue) for issue in result.issues])
        self.assertEqual({"READY"}, {item.state for item in result.readiness.values()})
        self.assertEqual(vm.EXIT_ALL_READY, result.exit_code)
        self.assertEqual("NOT_PLANNED", result.readiness["dblp"].modes["live_api"])

    def test_the_stub_passes_only_with_stubbed_paths(self):
        doc = stub_every_readiness_input(manifest())
        self.assertEqual(0, validate_stubbed(doc).exit_code)
        self.assertEqual(1, validate(doc).exit_code)

    def test_declaring_blocked_when_facts_compute_ready_is_a_contradiction(self):
        doc = stub_every_readiness_input(manifest())
        doc["datasets"]["dblp"]["acquisition_readiness"]["declared"] = "BLOCKED"
        self.assertIn("READINESS_CONTRADICTION", validate_stubbed(doc).codes)

    def test_each_single_open_fact_blocks_the_source(self):
        def stage(doc):
            doc["stage"]["acquisition_execution"] = "NOT_IMPLEMENTED"

        def shared(doc):
            # SP-RAW-BUCKET no longer applies to a local-cache DBLP route, so use one that does.
            item = next(i for i in doc["shared_prerequisites"] if i["id"] == "SP-PERSONAL-DATA-POSITION")
            item["status"] = "OPEN"

        def decision(doc):
            doc["human_decisions"]["DEC-2-DBLP-FULL-DUMP-PLAN"]["status"] = "PENDING"

        def license_question(doc):
            doc["datasets"]["dblp"]["license_or_reuse_terms"]["unresolved_questions"][0]["status"] = "UNVERIFIED"

        def route_status(doc):
            route(doc, "dblp", "bulk_extract")["status"] = "PROPOSED"

        def retrieval(doc):
            route(doc, "dblp", "bulk_extract")["retrieval"] = {"status": "NOT_IMPLEMENTED", "next_step": "x"}

        def zero_limits(doc):
            doc["stage"]["authorized_limits"] = {"network_requests": 0, "payload_bytes": 0}

        def schema_version(doc):
            doc["datasets"]["dblp"]["schema_version"] = {"status": "UNVERIFIED", "next_step": "x"}

        def transfer_size(doc):
            route(doc, "dblp", "bulk_extract")["expected_transfer_size"] = {"status": "UNVERIFIED", "next_step": "x"}

        def subset_rule(doc):
            route(doc, "dblp", "bulk_extract")["selected_subset_rule"]["status"] = "PROPOSED"

        def limits(doc):
            route(doc, "dblp", "bulk_extract")["proposed_limits"]["status"] = "PROPOSED"

        def dry_run_script(doc):
            route(doc, "dblp", "bulk_extract")["retrieval"]["script"] = "datasets/scripts/plan_acquisition.py"

        def required_evidence(doc):
            item = route(doc, "dblp", "bulk_extract")["required_acquisition_evidence"][1]
            item.clear()
            item.update({"item": "download_rate_limits", "status": "UNVERIFIED", "next_step": "x"})

        def distribution(doc):
            item = route(doc, "dblp", "bulk_extract")["distribution_routes"][0]
            item.clear()
            item.update({"route_id": "x", "status": "UNVERIFIED", "next_step": "x"})

        def route_prerequisite(doc):
            route(doc, "dblp", "bulk_extract")["prerequisites"].append(
                {"id": "x", "status": "OPEN", "statement": "x", "owner": "human", "next_step": "x"}
            )

        def source_prerequisite(doc):
            doc["datasets"]["dblp"]["prerequisites"].append(
                {"id": "x", "status": "OPEN", "statement": "x", "owner": "human", "next_step": "x"}
            )

        for mutate in (
            stage,
            zero_limits,
            schema_version,
            transfer_size,
            subset_rule,
            limits,
            dry_run_script,
            shared,
            decision,
            license_question,
            route_status,
            retrieval,
            required_evidence,
            distribution,
            route_prerequisite,
            source_prerequisite,
        ):
            with self.subTest(fact=mutate.__name__):
                doc = stub_every_readiness_input(manifest())
                mutate(doc)
                self.assertEqual("BLOCKED", vm.compute_readiness(doc)["dblp"].state)

    def test_a_non_empty_string_cannot_hide_unverified_evidence(self):
        doc = manifest()
        item = route(doc, "orcid", "live_api")["required_acquisition_evidence"][0]
        item["value"] = "the endpoint is probably fine"
        result = validate(doc)
        self.assertIn("VALUE_WITH_UNKNOWN_STATUS", result.codes)
        self.assertEqual("BLOCKED", result.readiness["orcid"].state)
        self.assertIn(
            "live_api/narrowest_name_endpoint",
            [blocker.identifier for blocker in result.readiness["orcid"].blockers],
        )

    def test_a_string_value_does_not_clear_a_required_item_in_the_computation(self):
        doc = stub_every_readiness_input(manifest())
        item = route(doc, "dblp", "bulk_extract")["required_acquisition_evidence"][2]
        item["status"] = "UNVERIFIED"
        self.assertEqual("stub value", item["value"])
        self.assertEqual("BLOCKED", vm.compute_readiness(doc)["dblp"].state)

    def test_required_evidence_cannot_be_empty_for_readiness(self):
        doc = stub_every_readiness_input(manifest())
        route(doc, "dblp", "bulk_extract")["required_acquisition_evidence"] = []
        self.assertEqual("BLOCKED", vm.compute_readiness(doc)["dblp"].state)

    def test_a_satisfied_prerequisite_needs_evidence(self):
        doc = manifest()
        doc["shared_prerequisites"][0]["status"] = "SATISFIED"
        self.assertIn("MISSING_EVIDENCE", validate(doc).codes)

    def test_a_prerequisite_status_outside_open_and_satisfied_fails(self):
        doc = manifest()
        doc["shared_prerequisites"][0]["status"] = "PROPOSED"
        self.assertIn("BAD_STATUS", validate(doc).codes)

    def test_pending_route_must_name_a_known_decision(self):
        doc = manifest()
        route(doc, "dblp", "bulk_extract")["status"] = "PROPOSED_PENDING_DECISION"  # APPROVED since Phase 3E
        route(doc, "dblp", "bulk_extract")["decision_refs"] = []
        self.assertIn("MISSING_FIELD", validate(doc).codes)
        doc = manifest()
        route(doc, "dblp", "bulk_extract")["decision_refs"] = ["DEC-99"]
        self.assertIn("UNKNOWN_DECISION", validate(doc).codes)

    def test_orcid_blockers_show_the_unresolved_route_decision(self):
        identifiers = [item.identifier for item in validate(manifest()).readiness["orcid"].blockers]
        self.assertIn("DEC-3-ORCID-SAMPLE-ROUTE", identifiers)

    def test_dblp_blockers_show_the_pending_dump_decision(self):
        doc = manifest()
        doc["human_decisions"]["DEC-2-DBLP-FULL-DUMP-PLAN"]["status"] = "PENDING"  # DECIDED since Phase 3E
        identifiers = [item.identifier for item in validate(doc).readiness["dblp"].blockers]
        self.assertIn("DEC-2-DBLP-FULL-DUMP-PLAN", identifiers)

    def test_a_source_with_no_active_route_is_blocked(self):
        doc = stub_every_readiness_input(manifest())
        route(doc, "dblp", "bulk_extract").clear()
        route(doc, "dblp", "bulk_extract").update({"mode": "BULK_EXTRACT", "status": "NOT_PLANNED", "reason": "x"})
        self.assertEqual("BLOCKED", vm.compute_readiness(doc)["dblp"].state)

    def test_malformed_input_never_computes_ready(self):
        self.assertEqual({}, vm.compute_readiness("not a mapping"))
        readiness = vm.compute_readiness({"datasets": {"dblp": "not a mapping"}})
        self.assertEqual("BLOCKED", readiness["dblp"].state)


if __name__ == "__main__":
    unittest.main()
