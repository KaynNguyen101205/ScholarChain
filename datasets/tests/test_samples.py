"""Synthetic fixture labels, identifier namespaces, real-sample rules, and byte limits."""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import hashlib
import json
import unittest

import dataset_test_support as support
from dataset_test_support import manifest, real_manifest, samples, validate, validate_stubbed, vm, with_sidecar

FIXTURES = "datasets/samples/fixtures/"
CROSSREF = FIXTURES + "crossref-works.synthetic.jsonl"
OPENALEX = FIXTURES + "openalex-works.synthetic.jsonl"
ORCID = FIXTURES + "orcid-records.synthetic.jsonl"
DBLP = FIXTURES + "dblp-seed-works.synthetic.xml"
CAPTURE = FIXTURES + "capture-provenance.synthetic.jsonl"
REAL_PATH = "datasets/samples/real/dblp/sample.xml"


def _records(sample_map, path):
    return [json.loads(line) for line in sample_map[path].decode("utf-8").splitlines()]


def _with_records(sample_map, path, records):
    updated = dict(sample_map)
    updated[path] = ("\n".join(json.dumps(item) for item in records) + "\n").encode("utf-8")
    return updated


def _mutate_record(path, mutate, index=0):
    sample_map = samples()
    records = _records(sample_map, path)
    mutate(records[index])
    return _with_records(sample_map, path, records)


def _replace(path, old, new):
    sample_map = samples()
    content = sample_map[path].decode("utf-8")
    assert old in content
    sample_map[path] = content.replace(old, new).encode("utf-8")
    return sample_map


def _real_sample(**changes):
    entry = {
        "sample_id": "dblp-real-test",
        "path": REAL_PATH,
        "source": "dblp",
        "classification": "REAL_SOURCE_SAMPLE",
        "counts_as_real_linkage": True,
        "acquisition_mode": "BULK_EXTRACT",
        "provenance": {
            "release_id": "10.4230/dblp.xml.2026-10-03",
            "file_sha256": "a" * 64,
        },
        "redistribution_review": {"status": "DECIDED", "evidence": dict(support.GATE_EVIDENCE)},
    }
    entry.update(changes)
    return entry


class RealFixtures(unittest.TestCase):
    def test_each_listed_fixture_is_synthetic_and_not_real_linkage(self):
        for item in manifest()["synthetic_fixtures"]:
            self.assertEqual("SYNTHETIC_FIXTURE", item["classification"])
            self.assertIs(False, item["counts_as_real_linkage"])

    def test_real_fixture_set_is_within_the_record_limit_per_source(self):
        totals = {}
        sidecar = vm.load_yaml_strict(samples()[support.SIDECAR_PATH].decode("utf-8"))
        for fixture in sidecar["fixtures"]:
            for source, count in fixture["records_by_source"].items():
                totals[source] = totals.get(source, 0) + count
        self.assertEqual(set(support.SOURCES), set(totals))
        self.assertLessEqual(max(totals.values()), 20)

    def test_real_sample_tree_is_within_the_byte_limits(self):
        sizes = [len(content) for content in samples().values()]
        self.assertLessEqual(max(sizes), 64 * 1024)
        self.assertLessEqual(sum(sizes), 512 * 1024)

    def test_capture_digests_are_real_hashes_of_the_referenced_fixture_lines(self):
        sample_map = samples()
        checked = 0
        for record in _records(sample_map, CAPTURE):
            if record["acquisitionMode"] != "LIVE_API":
                continue
            name, line = record["fixtureRawBodyRef"].split("#")
            body = sample_map[FIXTURES + name].split(b"\n")[int(line) - 1]
            self.assertEqual(record["rawBodySha256"], hashlib.sha256(body).hexdigest())
            self.assertEqual(record["rawBodyByteLength"], len(body))
            checked += 1
        self.assertEqual(4, checked)

    def test_bulk_capture_digest_is_the_real_hash_of_the_fixture_file(self):
        sample_map = samples()
        bulk = [item for item in _records(sample_map, CAPTURE) if item["acquisitionMode"] == "BULK_EXTRACT"]
        self.assertEqual(hashlib.sha256(sample_map[DBLP]).hexdigest(), bulk[0]["fileSha256"])


class MislabelledFixtures(unittest.TestCase):
    def test_manifest_cannot_label_a_fixture_as_real(self):
        doc = manifest()
        doc["synthetic_fixtures"][0]["classification"] = "REAL_SOURCE_SAMPLE"
        self.assertIn("FIXTURE_MISLABELLED", validate(doc).codes)

    def test_manifest_cannot_count_a_fixture_as_real_linkage(self):
        for value in (True, "false", None):
            with self.subTest(value=value):
                doc = manifest()
                doc["synthetic_fixtures"][1]["counts_as_real_linkage"] = value
                self.assertIn("FIXTURE_MISLABELLED", validate(doc).codes)

    def test_sidecar_cannot_label_a_fixture_as_real(self):
        for key, value in (
            ("classification", "REAL_SOURCE_SAMPLE"),
            ("counts_as_real_linkage", True),
            ("synthetic", False),
            ("fictional_people", False),
            ("real_snapshot_claim", True),
        ):
            with self.subTest(key=key):

                def mutate(sidecar):
                    sidecar["fixtures"][2][key] = value

                result = validate(manifest(), with_sidecar(samples(), mutate))
                self.assertIn("FIXTURE_MISLABELLED", result.codes)

    def test_manifest_and_sidecar_agreeing_on_a_false_label_still_fails(self):
        for key, value in (
            ("classification", "REAL_SOURCE_SAMPLE"),
            ("counts_as_real_linkage", True),
            ("counts_as_real_linkage", "false"),
        ):
            with self.subTest(key=key, value=value):
                doc = manifest()
                doc["synthetic_fixtures"][2][key] = value

                def mutate(sidecar):
                    sidecar["fixtures"][2][key] = value

                result = validate(doc, with_sidecar(samples(), mutate))
                self.assertIn("FIXTURE_MISLABELLED", result.codes)

    def test_a_jsonl_record_cannot_be_labelled_real(self):
        for key, value in (("counts_as_real_linkage", True), ("synthetic", False)):
            with self.subTest(key=key):

                def mutate(record):
                    record[key] = value

                result = validate(manifest(), _mutate_record(ORCID, mutate))
                self.assertIn("FIXTURE_MISLABELLED", result.codes)

    def test_a_jsonl_record_cannot_drop_its_label(self):
        result = validate(manifest(), _mutate_record(ORCID, lambda record: record.pop("synthetic")))
        self.assertIn("FIXTURE_MISLABELLED", result.codes)

    def test_the_xml_fixture_needs_its_marker(self):
        result = validate(manifest(), _replace(DBLP, vm.XML_SYNTHETIC_MARK, "real data"))
        self.assertIn("FIXTURE_MISLABELLED", result.codes)

    def test_a_fixture_path_outside_the_fixture_directory_fails(self):
        doc = manifest()
        doc["synthetic_fixtures"][0]["path"] = REAL_PATH
        self.assertIn("FIXTURE_MISLABELLED", validate(doc).codes)

    def test_a_missing_sidecar_fails(self):
        sample_map = samples()
        del sample_map[support.SIDECAR_PATH]
        self.assertIn("MISSING_SIDECAR", validate(manifest(), sample_map).codes)

    def test_a_listed_fixture_without_a_sidecar_entry_fails(self):
        sample_map = with_sidecar(samples(), lambda sidecar: sidecar["fixtures"].pop(0))
        self.assertIn("FIXTURE_NOT_IN_SIDECAR", validate(manifest(), sample_map).codes)

    def test_a_sidecar_entry_not_in_the_manifest_fails(self):
        doc = manifest()
        doc["synthetic_fixtures"].pop(0)
        self.assertIn("FIXTURE_NOT_IN_MANIFEST", validate(doc).codes)

    def test_an_unregistered_sample_file_fails(self):
        sample_map = samples()
        sample_map["datasets/samples/stray.jsonl"] = b"{}\n"
        self.assertIn("UNREGISTERED_SAMPLE_FILE", validate(manifest(), sample_map).codes)

    def test_changed_fixture_bytes_are_detected(self):
        sample_map = _replace(CROSSREF, "Fixture Author Delta", "Fixture Author Sigma")
        self.assertIn("FIXTURE_DRIFT", validate(manifest(), sample_map).codes)

    def test_a_wrong_declared_record_count_is_detected(self):
        def mutate(sidecar):
            sidecar["fixtures"][0]["records_by_source"]["dblp"] = 5

        self.assertIn("FIXTURE_DRIFT", validate(manifest(), with_sidecar(samples(), mutate)).codes)


class IdentifierNamespaces(unittest.TestCase):
    def test_an_orcid_shaped_value_outside_the_fixture_namespace_fails(self):
        for value in ("1234-5678-9012-3456", "0000-0000-0000-001X"):
            with self.subTest(value=value):
                sample_map = _replace(ORCID, "9999-9999-9999-0002", value)
                self.assertIn("FIXTURE_REAL_IDENTIFIER", validate(manifest(), sample_map).codes)

    def test_declaring_a_value_cannot_admit_it_outside_the_fixture_namespace(self):
        value = "1234-5678-9012-3456"

        def mutate(sidecar):
            declared = sidecar["fixtures"][3]["format_only_external_ids"]
            declared.append({"value": value, "id_type": "ORCID_FORMAT_ONLY", "authenticated_identity": False})

        sample_map = with_sidecar(_replace(ORCID, "9999-9999-9999-0002", value), mutate)
        issues = [str(item) for item in validate(manifest(), sample_map).issues]
        self.assertTrue([item for item in issues if "outside the fixture iD namespace" in item], issues)

    def test_an_undeclared_format_only_value_fails(self):
        sample_map = _replace(ORCID, "9999-9999-9999-0002", "9999-9999-9999-0009")
        self.assertIn("FIXTURE_REAL_IDENTIFIER", validate(manifest(), sample_map).codes)

    def test_a_format_only_value_must_not_claim_authentication(self):
        def mutate(sidecar):
            sidecar["fixtures"][3]["format_only_external_ids"][0]["authenticated_identity"] = True

        result = validate(manifest(), with_sidecar(samples(), mutate))
        self.assertIn("FIXTURE_REAL_IDENTIFIER", result.codes)

    def test_a_doi_outside_the_fixture_namespace_fails(self):
        sample_map = _replace(CROSSREF, "10.0000/sc-fixture.w0002", "10.4230/dblp.xml.2026-10-03")
        self.assertIn("FIXTURE_REAL_IDENTIFIER", validate(manifest(), sample_map).codes)

    def test_a_url_on_a_real_host_fails(self):
        sample_map = _replace(OPENALEX, "https://fixture.invalid/ror/", "https://ror.org/")
        self.assertIn("FIXTURE_REAL_IDENTIFIER", validate(manifest(), sample_map).codes)

    def test_a_person_name_outside_the_fixture_namespace_fails(self):
        for path, old in ((CROSSREF, "Fixture Author Delta"), (DBLP, "Fixture Author Epsilon")):
            with self.subTest(path=path):
                sample_map = _replace(path, old, "Ada Example")
                self.assertIn("FIXTURE_NOT_FICTIONAL", validate(manifest(), sample_map).codes)

    def test_abstracts_and_personal_fields_are_rejected(self):
        for key in ("abstract", "abstract_inverted_index", "biography", "email"):
            with self.subTest(key=key):

                def mutate(record):
                    record[key] = "x"

                result = validate(manifest(), _mutate_record(OPENALEX, mutate))
                self.assertIn("FIXTURE_BANNED_FIELD", result.codes)

    def test_a_nested_banned_field_is_rejected(self):
        def mutate(record):
            record["authorships"][0]["email"] = "x"

        self.assertIn("FIXTURE_BANNED_FIELD", validate(manifest(), _mutate_record(OPENALEX, mutate)).codes)

    def test_a_doctype_in_the_xml_fixture_is_rejected(self):
        sample_map = _replace(DBLP, "<dblp>", '<!DOCTYPE dblp SYSTEM "dblp.dtd"><dblp>')
        self.assertIn("FIXTURE_PARSE_ERROR", validate(manifest(), sample_map).codes)

    def test_malformed_jsonl_is_rejected(self):
        sample_map = samples()
        sample_map[CROSSREF] += b"{not json\n"
        self.assertIn("FIXTURE_PARSE_ERROR", validate(manifest(), sample_map).codes)

    def test_a_live_api_envelope_attributed_to_a_bulk_release_is_rejected(self):
        for key, value in (("releaseId", "10.13003/nggf-vt1j"), ("snapshot", "2026-annual")):
            with self.subTest(key=key):

                def mutate(record):
                    record[key] = value

                result = validate(manifest(), _mutate_record(CAPTURE, mutate))
                self.assertIn("API_RELEASE_ATTRIBUTION", result.codes)

    def test_a_live_api_envelope_under_a_snapshot_partition_is_rejected(self):
        def mutate(record):
            record["rawObjectUri"] = "s3://${RAW_BUCKET}/crossref/snapshot=2026-annual/a.json"

        self.assertIn("API_RELEASE_ATTRIBUTION", validate(manifest(), _mutate_record(CAPTURE, mutate)).codes)

    def test_a_live_api_envelope_needs_capture_fields(self):
        result = validate(manifest(), _mutate_record(CAPTURE, lambda record: record.pop("captureBatchId")))
        self.assertIn("MISSING_FIELD", result.codes)

    def test_a_bulk_envelope_needs_a_release(self):
        result = validate(manifest(), _mutate_record(CAPTURE, lambda record: record.pop("releaseId"), index=4))
        self.assertIn("BULK_WITHOUT_RELEASE", result.codes)

    def test_a_bulk_envelope_cannot_name_a_real_release(self):
        def mutate(record):
            record["releaseId"] = "10.4230/dblp.xml.2026-10-03"

        result = validate(manifest(), _mutate_record(CAPTURE, mutate, index=4))
        self.assertIn("FIXTURE_REAL_SNAPSHOT_CLAIM", result.codes)


class FutureRealSamples(unittest.TestCase):
    def _doc(self):
        doc = manifest()
        doc["stage"]["acquisition_execution"] = "IMPLEMENTED"
        return doc

    def _map(self):
        sample_map = samples()
        sample_map[REAL_PATH] = b"<dblp/>\n"
        return sample_map

    def test_a_properly_classified_real_sample_is_not_forbidden(self):
        doc = self._doc()
        doc["real_samples"].append(_real_sample())
        self.assertEqual([], [str(issue) for issue in validate_stubbed(doc, self._map()).issues])

    def test_a_real_sample_needs_the_real_classification(self):
        doc = self._doc()
        doc["real_samples"].append(_real_sample(classification="SYNTHETIC_FIXTURE"))
        self.assertIn("REAL_SAMPLE_MISLABELLED", validate_stubbed(doc, self._map()).codes)

    def test_a_real_sample_cannot_live_in_the_fixture_directory(self):
        path = FIXTURES + "real.xml"
        sample_map = samples()
        sample_map[path] = b"<dblp/>\n"
        doc = self._doc()
        doc["real_samples"].append(_real_sample(path=path))
        self.assertIn("REAL_SAMPLE_MISLABELLED", validate_stubbed(doc, sample_map).codes)

    def test_a_real_sample_needs_provenance(self):
        doc = self._doc()
        doc["real_samples"].append(_real_sample(provenance={}))
        self.assertTrue({"MISSING_FIELD", "EMPTY_FIELD"} <= validate_stubbed(doc, self._map()).codes)

    def test_a_real_sample_needs_a_decided_redistribution_review(self):
        doc = self._doc()
        review = {"status": "PENDING", "next_step": "Human decides."}
        doc["real_samples"].append(_real_sample(redistribution_review=review))
        self.assertIn("MISSING_EVIDENCE", validate_stubbed(doc, self._map()).codes)

    def test_a_real_sample_file_must_exist(self):
        doc = self._doc()
        doc["real_samples"].append(_real_sample())
        self.assertIn("MISSING_FILE", validate_stubbed(doc, samples()).codes)

    def test_a_real_api_sample_cannot_name_a_release(self):
        doc = self._doc()
        provenance = {
            "capture_batch_id": "batch-1",
            "retrieved_at": "2026-11-01T00:00:00Z",
            "raw_body_sha256": "a" * 64,
            "release_id": "10.4230/dblp.xml.2026-10-03",
        }
        doc["real_samples"].append(_real_sample(acquisition_mode="LIVE_API", provenance=provenance))
        self.assertIn("API_RELEASE_ATTRIBUTION", validate_stubbed(doc, self._map()).codes)

    def test_real_samples_are_still_bound_by_file_size(self):
        sample_map = self._map()
        sample_map[REAL_PATH] = b"x" * (64 * 1024 + 1)
        doc = self._doc()
        doc["real_samples"].append(_real_sample())
        self.assertIn("SAMPLE_FILE_TOO_LARGE", validate_stubbed(doc, sample_map).codes)


class SampleLimits(unittest.TestCase):
    STRAY = "datasets/samples/README.md"

    def test_a_file_at_exactly_the_limit_passes_and_one_byte_more_fails(self):
        sample_map = samples()
        sample_map[self.STRAY] = b"x" * 65536
        self.assertNotIn("SAMPLE_FILE_TOO_LARGE", validate(manifest(), sample_map).codes)
        sample_map[self.STRAY] = b"x" * 65537
        self.assertIn("SAMPLE_FILE_TOO_LARGE", validate(manifest(), sample_map).codes)

    def test_total_at_exactly_the_limit_passes_and_one_byte_more_fails(self):
        base = samples()
        del base[self.STRAY]
        room = 524288 - sum(len(content) for content in base.values())
        names = [f"datasets/samples/extra/{index}/README.md" for index in range(room // 65536 + 1)]
        filled = dict(base)
        for index, name in enumerate(names):
            filled[name] = b"x" * (65536 if index < len(names) - 1 else room % 65536)
        self.assertEqual(524288, sum(len(content) for content in filled.values()))
        # The byte total includes the derived real subset's files, so this test uses the manifest that registers them.
        self.assertNotIn("SAMPLE_TOTAL_TOO_LARGE", validate(real_manifest(), filled).codes)
        filled[self.STRAY] = b"x"
        self.assertIn("SAMPLE_TOTAL_TOO_LARGE", validate(real_manifest(), filled).codes)

    def test_a_breach_fails_structural_validation(self):
        sample_map = samples()
        sample_map[self.STRAY] = b"x" * 65537
        result = validate(manifest(), sample_map)
        self.assertEqual(vm.EXIT_STRUCTURAL_FAIL, result.exit_code)

    def test_the_manifest_cannot_relax_a_limit(self):
        for key, value in (
            ("max_synthetic_records_per_source", 21),
            ("max_bytes_per_sample_file", 65537),
            ("max_total_sample_bytes", 524289),
        ):
            with self.subTest(key=key):
                doc = manifest()
                doc["sample_limits"][key] = value
                self.assertIn("SAMPLE_LIMIT_CHANGED", validate(doc).codes)

    def test_limits_are_labelled_as_project_bounds(self):
        doc = manifest()
        doc["sample_limits"]["authority"] = "INSTRUCTOR_REQUIREMENT"
        self.assertIn("SAMPLE_LIMIT_CHANGED", validate(doc).codes)

    def _with_crossref_total(self, total):
        """Pad the Crossref fixture so Crossref has this many records across all fixtures."""
        sample_map = samples()
        records = _records(sample_map, CROSSREF)
        capture = sum(1 for item in _records(sample_map, CAPTURE) if item["sourceType"] == "CROSSREF")
        padded = [records[0]] * (total - capture)
        return _with_records(sample_map, CROSSREF, padded)

    def test_twenty_records_for_a_source_pass_and_twenty_one_fail(self):
        self.assertNotIn("SAMPLE_RECORD_LIMIT", validate(manifest(), self._with_crossref_total(20)).codes)
        self.assertIn("SAMPLE_RECORD_LIMIT", validate(manifest(), self._with_crossref_total(21)).codes)

    def test_the_xml_fixture_counts_actual_records(self):
        record = '<article key="fixture/synthetic/x"><title>Fixture.</title></article>\n'
        sample_map = _replace(DBLP, "</dblp>", record * 15 + "</dblp>")
        self.assertIn("SAMPLE_RECORD_LIMIT", validate(manifest(), sample_map).codes)


if __name__ == "__main__":
    unittest.main()
