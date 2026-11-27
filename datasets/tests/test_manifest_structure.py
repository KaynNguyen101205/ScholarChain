"""Structural rules: required fields, duplicate keys, statuses, evidence, and integrity."""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import re
import unittest

import dataset_test_support as support
from dataset_test_support import manifest, route, validate, vm


def _delete(mapping: dict, dotted: str) -> None:
    parts = dotted.split(".")
    for part in parts[:-1]:
        mapping = mapping[part]
    del mapping[parts[-1]]


class RealManifest(unittest.TestCase):
    def test_real_manifest_and_fixtures_pass_structural_validation(self):
        result = validate(manifest())
        self.assertEqual([], [str(issue) for issue in result.issues])
        self.assertTrue(result.structural_pass)

    def test_all_four_sources_are_present(self):
        self.assertEqual(set(support.SOURCES), set(manifest()["datasets"]))

    def test_nothing_is_recorded_as_acquired_in_the_pre_closure_fixture(self):
        # Historical fixture (pre-closure). The current recorded acquisition is tested in test_closure_regressions.py.
        doc = manifest()
        self.assertEqual([], doc["real_samples"])  # the derived real subset needs the acquired gzip this fixture lacks
        for source in support.SOURCES:
            entry = doc["datasets"][source]
            self.assertEqual([], entry["locally_acquired_artifacts"])
            self.assertEqual("PENDING_ACQUISITION", entry["observed_downloaded_size"]["status"])
            self.assertEqual("PENDING_ACQUISITION", entry["integrity"]["local_sha256"]["status"])

    def test_pre_closure_stage_recorded_only_the_one_bounded_dblp_authorization(self):
        # Phase 3E: the limits are the human work order's bounds for ONE acquisition. After the supplement
        # only DBLP computes READY (a computed state, not an authorization). The other three stay BLOCKED.
        stage = manifest()["stage"]
        self.assertEqual("IMPLEMENTED", stage["acquisition_execution"])
        self.assertEqual({"network_requests": 8, "payload_bytes": 1107094320}, stage["authorized_limits"])
        readiness = support.validate(manifest()).readiness
        self.assertEqual("READY", readiness["dblp"].state)
        for source in ("openalex", "crossref", "orcid"):
            self.assertEqual("BLOCKED", readiness[source].state)

    def test_decision_two_is_delegated_and_three_is_batch_scoped_only(self):
        decisions = manifest()["human_decisions"]
        self.assertEqual("DECIDED", decisions["DEC-2-DBLP-FULL-DUMP-PLAN"]["status"])
        self.assertEqual("HUMAN_WORK_ORDER", decisions["DEC-2-DBLP-FULL-DUMP-PLAN"]["evidence"]["verification"])
        # Phase 4K (4K-C-DSE-1): decided for one bounded batch only; the status clears no readiness blocker.
        self.assertEqual("DECIDED_BATCH_SCOPE_ONLY", decisions["DEC-3-ORCID-SAMPLE-ROUTE"]["status"])

    def test_every_pending_artifact_command_is_marked_not_yet_run(self):
        doc = manifest()
        for source in support.SOURCES:
            for command in doc["datasets"][source]["validation_commands"]:
                self.assertIn(command["run_status"], ("NOT_YET_RUN", "OBSERVED_SAMPLE_ONLY"), command["command"])
                if command["run_status"] == "OBSERVED_SAMPLE_ONLY":
                    self.assertTrue(command.get("observed_in"), command["command"])

    def test_inherited_values_appear_verbatim_in_their_cited_evidence(self):
        """Covers byte sizes, digests, quote fields, and double-quoted text in statement or scope.

        Other prose in statement, scope, and value fields is not covered by this test.
        """
        checked = {"bytes": 0, "digests": 0, "quotes": 0, "embedded": 0}

        def visit(node):
            if isinstance(node, dict):
                evidence = node.get("evidence")
                if isinstance(evidence, dict) and evidence.get("verification") == vm.INHERITED:
                    text = (support.REPO_ROOT / evidence["path"]).read_text(encoding="utf-8")
                    if "value_bytes" in node:
                        self.assertIn(format(node["value_bytes"], ","), text)
                        checked["bytes"] += 1
                    if node.get("kind") in ("MD5", "ETAG"):
                        self.assertIn(node["value"], text)
                        checked["digests"] += 1
                    if "quote" in node:
                        self.assertIn(node["quote"], text)
                        checked["quotes"] += 1
                    for name in ("statement", "scope"):
                        for quoted in re.findall(r'"([^"]+)"', str(node.get(name, ""))):
                            self.assertIn(quoted, text)
                            checked["embedded"] += 1
                for child in node.values():
                    visit(child)
            elif isinstance(node, list):
                for child in node:
                    visit(child)

        visit(manifest())
        self.assertEqual(5, checked["bytes"])
        self.assertEqual(16, checked["digests"])
        self.assertGreaterEqual(checked["quotes"], 20)
        self.assertGreaterEqual(checked["embedded"], 5)


class MissingFields(unittest.TestCase):
    def test_each_assignment_field_is_required_for_each_source(self):
        for source in support.SOURCES:
            for label, paths in vm.SPEC_FIELD_PATHS.items():
                for dotted in paths:
                    with self.subTest(source=source, field=label, path=dotted):
                        doc = manifest()
                        _delete(doc["datasets"][source], dotted)
                        result = validate(doc)
                        self.assertIn("MISSING_FIELD", result.codes)
                        self.assertFalse(result.structural_pass)

    def test_there_are_seventeen_assignment_fields(self):
        self.assertEqual(17, len(vm.SPEC_FIELD_PATHS))

    def test_each_top_level_field_is_required(self):
        for name in vm.TOP_LEVEL_FIELDS:
            with self.subTest(name=name):
                doc = manifest()
                del doc[name]
                self.assertFalse(validate(doc).structural_pass)

    def test_each_active_route_field_is_required(self):
        for name in vm.ACTIVE_ROUTE_FIELDS:
            with self.subTest(name=name):
                doc = manifest()
                del route(doc, "openalex", "live_api")[name]
                self.assertFalse(validate(doc).structural_pass)

    def test_a_missing_source_fails(self):
        doc = manifest()
        del doc["datasets"]["orcid"]
        doc["candidate_scope"]["sources"].remove("orcid")
        self.assertIn("MISSING_SOURCE", validate(doc).codes)

    def test_a_missing_mode_fails(self):
        doc = manifest()
        del doc["datasets"]["dblp"]["planned_acquisition_routes"]["live_api"]
        self.assertIn("MISSING_FIELD", validate(doc).codes)

    def test_empty_values_fail(self):
        for value in ("", "   ", None, [], {}):
            with self.subTest(value=value):
                doc = manifest()
                doc["datasets"]["dblp"]["purpose"] = value
                self.assertIn("EMPTY_FIELD", validate(doc).codes)

    def test_a_wrong_owner_fails(self):
        doc = manifest()
        doc["datasets"]["dblp"]["owning_agent"] = "spark-engineer"
        self.assertIn("BAD_OWNER", validate(doc).codes)


class DuplicateKeys(unittest.TestCase):
    def test_top_level_duplicate_is_rejected(self):
        text = support.manifest_text() + "\nmanifest_scope: SOMETHING_ELSE\n"
        result = vm.validate_text(text, support.samples())
        self.assertEqual({"DUPLICATE_KEY"}, result.codes)
        self.assertEqual(vm.EXIT_STRUCTURAL_FAIL, result.exit_code)

    def test_nested_block_duplicate_is_rejected(self):
        with self.assertRaises(vm.DuplicateKeyError):
            vm.load_yaml_strict("a:\n  b: 1\n  c: 2\n  b: 3\n")

    def test_flow_mapping_duplicate_is_rejected(self):
        with self.assertRaises(vm.DuplicateKeyError):
            vm.load_yaml_strict("a: {b: 1, b: 2}\n")

    def test_duplicate_inside_a_list_item_is_rejected(self):
        with self.assertRaises(vm.DuplicateKeyError):
            vm.load_yaml_strict("a:\n  - b: 1\n    b: 2\n")

    def test_merge_keys_are_rejected(self):
        with self.assertRaises(vm.DuplicateKeyError):
            vm.load_yaml_strict("base: &b {x: 1}\nother:\n  <<: *b\n  x: 2\n")

    def test_duplicate_in_the_sidecar_is_rejected(self):
        sample_map = support.samples()
        sample_map[support.SIDECAR_PATH] += b"\nsidecar_schema_version: again\n"
        self.assertIn("DUPLICATE_KEY", validate(manifest(), sample_map).codes)

    def test_distinct_keys_load(self):
        self.assertEqual({"a": 1, "b": {"a": 2}}, vm.load_yaml_strict("a: 1\nb:\n  a: 2\n"))

    def test_yaml_syntax_error_is_structural(self):
        self.assertEqual({"YAML_ERROR"}, vm.validate_text("a: [", {}).codes)


class StatusesAndEvidence(unittest.TestCase):
    def _size(self, doc: dict) -> dict:
        return doc["datasets"]["dblp"]["documented_upstream_release"]["expected_source_size"]

    def test_an_unknown_value_needs_a_next_step(self):
        doc = manifest()
        del doc["datasets"]["dblp"]["observed_downloaded_size"]["next_step"]
        self.assertIn("MISSING_NEXT_STEP", validate(doc).codes)

    def test_an_unknown_status_cannot_carry_a_value(self):
        doc = manifest()
        doc["datasets"]["dblp"]["observed_downloaded_size"]["value_bytes"] = 1107081001
        self.assertIn("VALUE_WITH_UNKNOWN_STATUS", validate(doc).codes)

    def test_a_status_outside_the_vocabulary_fails(self):
        doc = manifest()
        doc["datasets"]["dblp"]["schema_version"]["status"] = "PROBABLY_FINE"
        self.assertIn("UNKNOWN_STATUS", validate(doc).codes)

    def test_a_value_with_no_status_fails(self):
        doc = manifest()
        del self._size(doc)["status"]
        self.assertIn("UNLABELLED_VALUE", validate(doc).codes)

    def test_placeholder_words_are_not_values(self):
        for word in ("TBD", "unknown", "N/A", "pending", "?"):
            with self.subTest(word=word):
                doc = manifest()
                doc["datasets"]["dblp"]["schema_version"]["value"] = word
                self.assertIn("PLACEHOLDER_VALUE", validate(doc).codes)

    def test_an_observation_needs_evidence(self):
        doc = manifest()
        del self._size(doc)["evidence"]
        self.assertIn("MISSING_EVIDENCE", validate(doc).codes)

    def test_a_fresh_verification_claim_fails(self):
        doc = manifest()
        self._size(doc)["evidence"]["verification"] = "VERIFIED_IN_3B"
        self.assertIn("FRESH_VERIFICATION_CLAIM", validate(doc).codes)

    def test_an_allowed_but_non_inherited_label_cannot_mark_an_inherited_observation(self):
        doc = manifest()
        self._size(doc)["evidence"]["verification"] = "RECORDED_GATE_EVIDENCE"
        self.assertIn("FRESH_VERIFICATION_CLAIM", validate(doc).codes)

    def test_a_label_outside_the_vocabulary_fails_on_any_evidence(self):
        doc = manifest()
        doc["human_decisions"]["DEC-1-PORTFOLIO"]["evidence"]["verification"] = "VERIFIED_IN_3B"
        self.assertIn("FRESH_VERIFICATION_CLAIM", validate(doc).codes)

    def test_evidence_fields_are_required(self):
        for name in ("path", "section", "observed_at", "verification"):
            with self.subTest(name=name):
                doc = manifest()
                del self._size(doc)["evidence"][name]
                self.assertTrue({"BAD_EVIDENCE", "FRESH_VERIFICATION_CLAIM"} & validate(doc).codes)

    def test_inherited_evidence_must_point_into_phase_3a(self):
        doc = manifest()
        self._size(doc)["evidence"]["path"] = "README.md"
        self.assertIn("BAD_EVIDENCE", validate(doc).codes)

    def test_evidence_path_must_exist(self):
        doc = manifest()
        self._size(doc)["evidence"]["path"] = "docs/agent-runs/phase-03/phase-3a/not-there.md"
        self.assertIn("BAD_EVIDENCE", validate(doc).codes)

    def test_observed_at_must_be_a_quoted_date(self):
        doc = manifest()
        self._size(doc)["evidence"]["observed_at"] = "yesterday"
        self.assertIn("BAD_EVIDENCE", validate(doc).codes)

    def test_expected_size_must_be_a_positive_integer(self):
        for value in (0, -1, "1107081001", True):
            with self.subTest(value=value):
                doc = manifest()
                self._size(doc)["value_bytes"] = value
                self.assertIn("BAD_SIZE", validate(doc).codes)

    def test_a_non_https_link_fails(self):
        doc = manifest()
        doc["datasets"]["dblp"]["official_links"]["source"].append("http://example.invalid/")
        self.assertIn("BAD_LINK", validate(doc).codes)

    def test_stage_cannot_authorize_transfer_while_not_implemented(self):
        doc = manifest()
        doc["stage"]["acquisition_execution"] = "NOT_IMPLEMENTED"  # the real manifest is IMPLEMENTED since Phase 3E
        doc["stage"]["authorized_limits"]["payload_bytes"] = 1
        self.assertIn("STAGE_LIMIT_BREACH", validate(doc).codes)


class FabricatedLocalClaims(unittest.TestCase):
    def test_observed_download_size_needs_an_artifact(self):
        doc = manifest()
        doc["datasets"]["dblp"]["observed_downloaded_size"] = {
            "status": "OBSERVED_LOCALLY",
            "value_bytes": 1107081001,
            "artifact_id": "not-there",
        }
        self.assertIn("FABRICATED_LOCAL_CLAIM", validate(doc).codes)

    def test_retrieval_date_needs_an_artifact(self):
        doc = manifest()
        route(doc, "dblp", "bulk_extract")["retrieval_date"] = {
            "status": "OBSERVED_LOCALLY",
            "value": "2026-11-01",
            "artifact_id": "not-there",
        }
        self.assertIn("FABRICATED_LOCAL_CLAIM", validate(doc).codes)

    def test_a_pending_artifact_command_cannot_claim_a_run(self):
        doc = manifest()
        doc["datasets"]["dblp"]["validation_commands"][0]["run_status"] = "PASSED"
        self.assertIn("UNRUN_COMMAND_CLAIMED", validate(doc).codes)

    def test_a_pending_command_needs_a_next_step(self):
        doc = manifest()
        del doc["datasets"]["dblp"]["validation_commands"][0]["next_step"]
        self.assertIn("MISSING_NEXT_STEP", validate(doc).codes)


class Integrity(unittest.TestCase):
    def _published(self, doc: dict) -> list:
        return doc["datasets"]["dblp"]["integrity"]["published_source_metadata"]

    def test_malformed_md5_values_fail(self):
        for value in ("cbd329", "CBD329100EA1BBB2873FA2F6D414EA00", "z" * 32, "a" * 64, 123):
            with self.subTest(value=value):
                doc = manifest()
                self._published(doc)[0]["value"] = value
                self.assertIn("MALFORMED_INTEGRITY", validate(doc).codes)

    def test_unquoted_etag_fails(self):
        doc = manifest()
        self._published(doc)[1]["value"] = "41fcb729-65d1396c59225"
        self.assertIn("MALFORMED_INTEGRITY", validate(doc).codes)

    def test_etag_cannot_be_called_a_content_checksum(self):
        for value in (True, "false"):
            with self.subTest(value=value):
                doc = manifest()
                self._published(doc)[1]["is_cryptographic_content_checksum"] = value
                self.assertIn("ETAG_AS_CHECKSUM", validate(doc).codes)

    def test_etag_must_state_it_is_not_a_content_checksum(self):
        doc = manifest()
        del self._published(doc)[1]["is_cryptographic_content_checksum"]
        self.assertIn("ETAG_AS_CHECKSUM", validate(doc).codes)

    def test_unknown_integrity_kind_fails(self):
        doc = manifest()
        self._published(doc)[0]["kind"] = "CRC32"
        self.assertIn("MALFORMED_INTEGRITY", validate(doc).codes)

    def test_explicitly_pending_local_sha256_is_accepted(self):
        doc = manifest()
        self.assertEqual("PENDING_ACQUISITION", doc["datasets"]["dblp"]["integrity"]["local_sha256"]["status"])
        self.assertNotIn("MALFORMED_INTEGRITY", validate(doc).codes)

    def test_none_observed_published_metadata_is_accepted_only_as_that_status(self):
        doc = manifest()
        entry = doc["datasets"]["crossref"]["integrity"]["published_source_metadata"]
        self.assertEqual("NONE_OBSERVED", entry["status"])
        self.assertNotIn("MALFORMED_INTEGRITY", validate(doc).codes)
        entry["status"] = "UNVERIFIED"
        self.assertIn("MALFORMED_INTEGRITY", validate(doc).codes)

    def test_pending_sha256_cannot_also_hold_a_value(self):
        doc = manifest()
        doc["datasets"]["dblp"]["integrity"]["local_sha256"]["value"] = "a" * 64
        self.assertIn("VALUE_WITH_UNKNOWN_STATUS", validate(doc).codes)

    def test_a_bare_string_cannot_replace_the_local_sha256_status(self):
        doc = manifest()
        doc["datasets"]["dblp"]["integrity"]["local_sha256"] = "a" * 64
        self.assertIn("MALFORMED_INTEGRITY", validate(doc).codes)

    def test_published_md5_cannot_be_presented_as_a_local_sha256(self):
        doc = manifest()
        doc["datasets"]["dblp"]["integrity"]["local_sha256"] = {
            "status": "COMPUTED_LOCALLY",
            "value": "cbd329100ea1bbb2873fa2f6d414ea00",
            "artifact_id": "not-there",
        }
        codes = validate(doc).codes
        self.assertIn("MALFORMED_INTEGRITY", codes)
        self.assertIn("FABRICATED_LOCAL_CLAIM", codes)

    def test_a_well_formed_local_sha256_needs_execution_and_an_authorized_byte_limit(self):
        doc = manifest()
        doc["stage"]["acquisition_execution"] = "IMPLEMENTED"
        doc["stage"]["authorized_limits"]["payload_bytes"] = 1
        entry = doc["datasets"]["dblp"]
        entry["locally_acquired_artifacts"].append(
            {
                "artifact_id": "dblp-test",
                "acquisition_mode": "BULK_EXTRACT",
                "release_id": "10.4230/dblp.xml.2026-10-03",
                "file_sha256": "a" * 64,
                "byte_size": 1,
                "retrieved_at": "2026-11-01T00:00:00Z",
                "retrieval_evidence": support.STUB_AUTHORIZATION_PATH,
            }
        )
        entry["integrity"]["local_sha256"] = {
            "status": "COMPUTED_LOCALLY",
            "value": "a" * 64,
            "artifact_id": "dblp-test",
        }
        self.assertEqual([], [str(issue) for issue in support.validate_stubbed(doc).issues])


if __name__ == "__main__":
    unittest.main()
