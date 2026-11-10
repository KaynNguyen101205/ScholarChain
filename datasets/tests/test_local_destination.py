"""Destination-aware readiness, LOCAL_CACHE paths, and the proposed DBLP first-execution profile."""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import unittest

import dataset_test_support as support
from dataset_test_support import manifest, route, validate, vm

from test_cli_and_offline import PLANNER, REFUSAL_FLAGS, run

DBLP_LOCAL = "datasets/cache/dblp/2026-10-03/"


def blocker_ids(result, source):
    return [item.identifier for item in result.readiness[source].blockers]


class DestinationAwareReadiness(unittest.TestCase):
    def test_the_manifest_selects_the_local_cache_and_keeps_the_s3_prefix_separate(self):
        bulk = route(manifest(), "dblp", "bulk_extract")
        self.assertEqual("LOCAL_CACHE", bulk["acquisition_destination"]["kind"])
        self.assertEqual(DBLP_LOCAL, bulk["acquisition_destination"]["path"])
        self.assertEqual("s3://${RAW_BUCKET}/dblp/snapshot=2026-10-03/", bulk["s3_raw_prefix"])
        self.assertEqual([], validate(manifest()).issues)

    def test_pre_closure_local_dblp_needs_no_bucket_or_region_and_computed_ready_after_the_supplement(self):
        result = validate(manifest())
        ids = blocker_ids(result, "dblp")
        self.assertNotIn("SP-RAW-BUCKET", ids)
        # The shared prerequisites and DEC-2 clear inside their DBLP scope. After the Phase 3E supplement
        # the rate-limit, licensing-review, DTD-route, and retrieval blockers are cleared as well.
        for cleared in ("SP-PERSONAL-DATA-POSITION", "SP-EXECUTION-PATH", "SP-ACQUISITION-WORK-ORDER", "DEC-2-DBLP-FULL-DUMP-PLAN"):
            self.assertNotIn(cleared, ids)
        self.assertNotIn("SP-LOCAL-CACHE-IGNORE-RULE", ids)
        route_ids = [item.identifier for item in result.readiness["dblp"].route_blockers]
        self.assertEqual([], ids + route_ids)
        self.assertEqual("READY", result.readiness["dblp"].state)

    def test_other_sources_and_routes_still_need_the_bucket(self):
        result = validate(manifest())
        for source in ("openalex", "crossref", "orcid"):
            self.assertIn("SP-RAW-BUCKET", blocker_ids(result, source))

    def test_a_cloud_destination_for_dblp_brings_the_bucket_blocker_back(self):
        doc = manifest()
        route(doc, "dblp", "bulk_extract")["acquisition_destination"] = {
            "kind": "S3",
            "status": "PROPOSED",
            "next_step": "A later work order selects it.",
        }
        doc["datasets"]["dblp"]["acquisition_readiness"]["declared"] = "BLOCKED"  # computed READY no longer holds
        result = validate(doc)
        # The scoped rate-limit decision is valid only for a LOCAL_CACHE destination, so moving the route to S3
        # also makes that record structurally invalid. Nothing clears.
        self.assertEqual({"BAD_SPECIAL_STATUS"}, result.codes)
        self.assertIn("SP-RAW-BUCKET", blocker_ids(result, "dblp"))
        self.assertEqual("BLOCKED", result.readiness["dblp"].state)

    def test_removing_the_destination_defaults_to_s3_and_needs_the_bucket(self):
        doc = manifest()
        del route(doc, "dblp", "bulk_extract")["acquisition_destination"]
        self.assertIn("SP-RAW-BUCKET", blocker_ids(validate(doc), "dblp"))

    def test_the_bucket_prerequisite_cannot_be_narrowed_to_local_or_lose_its_marker(self):
        doc = manifest()
        bucket = next(item for item in doc["shared_prerequisites"] if item["id"] == "SP-RAW-BUCKET")
        bucket["required_for_destination"] = "LOCAL_CACHE"
        self.assertIn("BAD_DESTINATION_KIND", validate(doc).codes)
        doc = manifest()
        bucket = next(item for item in doc["shared_prerequisites"] if item["id"] == "SP-RAW-BUCKET")
        del bucket["required_for_destination"]
        self.assertIn("MISSING_FIELD", validate(doc).codes)
        doc = manifest()
        other = next(item for item in doc["shared_prerequisites"] if item["id"] == "SP-PERSONAL-DATA-POSITION")
        other["required_for_destination"] = "S3"
        self.assertIn("BAD_DESTINATION_KIND", validate(doc).codes)

    def test_a_proposed_local_destination_is_still_an_uncleared_route_blocker(self):
        doc = manifest()
        route(doc, "dblp", "bulk_extract")["acquisition_destination"]["status"] = "PROPOSED"  # DECIDED since Phase 3E
        result = validate(doc)
        self.assertIn("bulk_extract/acquisition_destination", blocker_ids(result, "dblp"))

    def test_the_ready_path_still_works_with_a_decided_local_destination(self):
        doc = support.stub_every_readiness_input(manifest())
        result = support.validate_stubbed(doc)
        self.assertEqual([], result.issues)
        self.assertEqual("READY", result.readiness["dblp"].state)


class LocalCachePathValidation(unittest.TestCase):
    def check(self, path):
        doc = manifest()
        route(doc, "dblp", "bulk_extract")["acquisition_destination"]["path"] = path
        return validate(doc)

    def test_the_canonical_path_is_accepted(self):
        self.assertIsNone(vm.local_cache_path_problem(DBLP_LOCAL))
        self.assertNotIn("BAD_LOCAL_PATH", self.check(DBLP_LOCAL).codes)

    def test_unsafe_or_misplaced_paths_are_rejected(self):
        for bad in (
            "",
            "/datasets/cache/dblp/2026-10-03/",
            "~/datasets/cache/dblp/2026-10-03/",
            "datasets/cache/../cache/dblp/2026-10-03/",
            "datasets/cache/dblp/../dblp/2026-10-03/",
            "datasets/cache/dblp/./2026-10-03/",
            "datasets/cache//dblp/2026-10-03/",
            "datasets\\cache\\dblp\\2026-10-03\\",
            "datasets/cache/dblp/2026-10-03",
            "datasets/cache/",
            "datasets/samples/dblp/2026-10-03/",
            "datasets/cachefoo/dblp/2026-10-03/",
            "other/datasets/cache/dblp/2026-10-03/",
            "C:/datasets/cache/dblp/2026-10-03/",
            "datasets/cache/dblp/2026 10-03/",
            "datasets/cache/dblp/2026-10-03/\n",
        ):
            with self.subTest(path=bad):
                self.assertIsNotNone(vm.local_cache_path_problem(bad))
                self.assertIn("BAD_LOCAL_PATH", self.check(bad).codes)

    def test_a_source_directory_alone_is_not_the_bulk_destination(self):
        self.assertIn("BAD_LOCAL_PATH", self.check("datasets/cache/dblp/").codes)

    def test_a_non_string_path_is_rejected(self):
        for bad in (None, 5, ["datasets/cache/dblp/2026-10-03/"]):
            with self.subTest(path=bad):
                self.assertIsNotNone(vm.local_cache_path_problem(bad))
                self.assertTrue(self.check(bad).codes & {"BAD_LOCAL_PATH", "EMPTY_FIELD"})

    def test_a_valid_cache_path_for_another_source_or_partition_is_rejected(self):
        self.assertIn("BAD_LOCAL_PATH", self.check("datasets/cache/openalex/2026-10-03/").codes)
        self.assertIn("BAD_LOCAL_PATH", self.check("datasets/cache/dblp/2026-09-01/").codes)

    def test_invalid_destination_kinds_are_rejected(self):
        for bad in ("local", "LOCAL", "GCS", "", None, 3):
            with self.subTest(kind=bad):
                doc = manifest()
                route(doc, "dblp", "bulk_extract")["acquisition_destination"]["kind"] = bad
                self.assertTrue(validate(doc).codes & {"BAD_DESTINATION_KIND", "EMPTY_FIELD"})

    def test_an_s3_destination_cannot_carry_a_path_and_unknown_keys_are_rejected(self):
        doc = manifest()
        node = route(doc, "dblp", "bulk_extract")["acquisition_destination"]
        node["kind"] = "S3"
        self.assertIn("BAD_DESTINATION", validate(doc).codes)
        doc = manifest()
        route(doc, "dblp", "bulk_extract")["acquisition_destination"]["bucket"] = "x"
        self.assertIn("UNKNOWN_KEY", validate(doc).codes)


class PendingObservationsAndDeferredItems(unittest.TestCase):
    def test_pending_size_and_sha256_are_not_prerequisites_in_the_pre_closure_fixture(self):
        doc = manifest()
        dblp = doc["datasets"]["dblp"]
        self.assertEqual("PENDING_ACQUISITION", dblp["observed_downloaded_size"]["status"])
        self.assertEqual("PENDING_ACQUISITION", dblp["integrity"]["local_sha256"]["status"])
        result = validate(doc)
        for blocker in result.readiness["dblp"].blockers + result.readiness["dblp"].route_blockers:
            self.assertNotIn("observed_downloaded_size", blocker.identifier)
            self.assertNotIn("local_sha256", blocker.identifier)

    def test_the_jdk_property_is_deferred_not_a_retrieval_prerequisite(self):
        bulk = route(manifest(), "dblp", "bulk_extract")
        self.assertNotIn("jdk17_entity_expansion_property", [i["item"] for i in bulk["required_acquisition_evidence"]])
        deferred = bulk["deferred_downstream_requirements"]
        self.assertEqual("jdk17_entity_expansion_property", deferred[0]["item"])
        self.assertEqual("UNVERIFIED", deferred[0]["status"])
        result = validate(manifest())
        self.assertNotIn("bulk_extract/jdk17_entity_expansion_property", blocker_ids(result, "dblp"))
        self.assertTrue(
            all("jdk17" not in item.identifier for item in result.readiness["dblp"].route_blockers),
        )


class FirstExecutionProfile(unittest.TestCase):
    def profile(self):
        return route(manifest(), "dblp", "bulk_extract")["proposed_first_execution_profile"]

    def test_the_profile_is_proposed_and_attributed_to_the_advisory(self):
        profile = self.profile()
        self.assertEqual("PROPOSED", profile["status"])
        self.assertEqual("HUMAN_SUPPLIED_CURSOR_ADVISORY", profile["advisory_source"])
        self.assertEqual("drops.dagstuhl.de", profile["allowed_host"])
        self.assertEqual(4, len(profile["fixed_objects"]))
        for item in profile["fixed_objects"]:
            self.assertTrue(item["url"].startswith("https://drops.dagstuhl.de/"))
        self.assertEqual((4, 4, 0, False), tuple(profile[k] for k in ("max_head_requests", "max_get_requests", "automatic_retries", "resume")))
        self.assertEqual(1107094320, profile["http_response_body_cap_bytes"])
        self.assertEqual("NONE", profile["decompressed_xml_materialization"])

    def test_a_profile_cannot_claim_authorization_and_stage_limits_stay_zero(self):
        doc = manifest()
        route(doc, "dblp", "bulk_extract")["proposed_first_execution_profile"]["status"] = "APPROVED"
        self.assertTrue(validate(doc).codes & {"BAD_STATUS", "MISSING_EVIDENCE"})
        limits = manifest()["stage"]["authorized_limits"]
        self.assertEqual({"network_requests": 8, "payload_bytes": 1107094320}, limits)
        retrieval = route(manifest(), "dblp", "bulk_extract")["retrieval"]
        # Changed from CODE_PRESENT_NOT_AUTHORIZED in the Phase 3E supplement, because the route computes READY.
        self.assertEqual("IMPLEMENTED", retrieval["status"])
        self.assertEqual("datasets/scripts/acquire_dblp.py", retrieval["script"])
        self.assertEqual("IMPLEMENTED", manifest()["stage"]["acquisition_execution"])


class PlannerLocalOutput(unittest.TestCase):
    def test_the_planner_prints_the_selected_local_destination_and_the_separate_cloud_one(self):
        result = run(PLANNER, "--source", "dblp", "--mode", "bulk_extract")
        self.assertEqual(0, result.returncode, result.stderr)
        out = result.stdout
        self.assertIn(f"proposed destination: LOCAL_CACHE {DBLP_LOCAL} (DECIDED; this planner creates nothing here)", out)
        self.assertIn("future cloud destination, not selected: s3://${RAW_BUCKET}/dblp/snapshot=2026-10-03/", out)
        self.assertNotIn("SP-RAW-BUCKET", out)
        self.assertNotIn("UNVERIFIED_EVIDENCE download_rate_limits", out)  # no longer a missing prerequisite
        self.assertIn("HUMAN_SUPPLIED_CURSOR_ADVISORY, not verified by Claude", out)
        self.assertIn("deferred to later stages, not prerequisites of retrieval:", out)
        self.assertIn("network_requests=8 payload_bytes=1107094320", out)

    def test_other_sources_still_print_the_s3_destination_and_bucket_blocker(self):
        out = run(PLANNER, "--source", "openalex", "--mode", "bulk_extract").stdout
        self.assertIn("proposed destination: s3://${RAW_BUCKET}/openalex/", out)
        self.assertNotIn("LOCAL_CACHE", out)
        self.assertIn("SP-RAW-BUCKET", out)

    def test_execution_is_still_refused(self):
        for flag in REFUSAL_FLAGS:
            with self.subTest(flag=flag):
                result = run(PLANNER, flag, "--source", "dblp", "--mode", "bulk_extract")
                self.assertEqual(4, result.returncode)
                self.assertIn("REFUSED", result.stderr)
                self.assertEqual("", result.stdout)


if __name__ == "__main__":
    unittest.main()
