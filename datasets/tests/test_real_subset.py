"""The real DBLP prefix subset is registered apart from synthetic fixtures, and bad variants are rejected."""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import copy
import hashlib
import json
import importlib.util
import shutil
import sys
import tempfile
import unittest
from pathlib import Path

from dataset_test_support import real_manifest, samples, validate

SUBSET = "datasets/samples/dblp-real/dblp-real-sample.xml"
SIDECAR = "datasets/samples/dblp-real/dblp-real-sample.meta.json"
FIXTURE_XML = "datasets/samples/fixtures/dblp-seed-works.synthetic.xml"


def _doc():
    return real_manifest()


def _entry(doc):
    return doc["real_samples"][0]


def _codes(doc, sample_map=None):
    return validate(doc, sample_map).codes


def _retarget(sample_map, doc, content):
    """Replace the subset bytes and keep the manifest hash and size consistent, so only the rule under test fires."""
    updated = dict(sample_map)
    updated[SUBSET] = content
    _entry(doc)["provenance"]["subset_sha256"] = hashlib.sha256(content).hexdigest()
    _entry(doc)["provenance"]["subset_bytes"] = len(content)
    return updated


class RealSubsetRegistered(unittest.TestCase):
    def test_the_tracked_state_validates_and_registers_both_files(self):
        result = validate(_doc())
        self.assertEqual([], [str(issue) for issue in result.issues])

    def test_the_entry_is_labelled_a_derived_nonrepresentative_sample(self):
        entry = _entry(_doc())
        self.assertEqual("REAL_SOURCE_SAMPLE", entry["classification"])
        self.assertFalse(entry["synthetic"])
        self.assertFalse(entry["representative"])
        self.assertFalse(entry["counts_as_real_linkage"])
        self.assertFalse(entry["counts_as_acquisition_traffic"])
        provenance = entry["provenance"]
        self.assertEqual("UNDERFILLED", provenance["outcome"])
        self.assertEqual({"inproceedings": 100, "article": 0}, provenance["selected_by_kind"])
        self.assertEqual(2, len(provenance["underfilled_strata"]))
        self.assertEqual(10, provenance["subset_records"])

    def test_the_real_subset_is_outside_the_fixture_list_and_path(self):
        doc = _doc()
        self.assertNotIn(SUBSET, [item["path"] for item in doc["synthetic_fixtures"]])
        self.assertFalse(_entry(doc)["path"].startswith("datasets/samples/fixtures/"))

    def test_the_provenance_matches_the_sidecar_and_the_files(self):
        sample_map = samples()
        provenance = _entry(_doc())["provenance"]
        self.assertEqual(provenance["subset_sha256"], hashlib.sha256(sample_map[SUBSET]).hexdigest())
        sidecar = json.loads(sample_map[SIDECAR])
        self.assertEqual(provenance["bundle_sha256"], sidecar["derived_bundle"]["sha256"])
        self.assertEqual(provenance["attribution"], sidecar["attribution"])


class RealSubsetRejections(unittest.TestCase):
    def test_a_missing_real_sample_is_rejected(self):
        sample_map = samples()
        del sample_map[SUBSET]
        codes = _codes(_doc(), sample_map)
        self.assertIn("MISSING_FILE", codes)

    def test_a_missing_sidecar_is_rejected(self):
        sample_map = samples()
        del sample_map[SIDECAR]
        self.assertIn("MISSING_FILE", _codes(_doc(), sample_map))

    def test_an_empty_real_sample_file_is_rejected(self):
        doc = _doc()
        sample_map = _retarget(samples(), doc, b"")
        self.assertIn("EMPTY_REAL_SAMPLE", _codes(doc, sample_map))

    def test_a_real_sample_with_no_records_is_rejected(self):
        doc = _doc()
        sample_map = _retarget(samples(), doc, b"<dblp-real-sample/>\n")
        self.assertIn("EMPTY_REAL_SAMPLE", _codes(doc, sample_map))

    def test_zero_record_counts_in_provenance_are_rejected(self):
        for name in ("subset_records", "bundle_records", "selected_records"):
            doc = _doc()
            _entry(doc)["provenance"][name] = 0
            self.assertIn("EMPTY_REAL_SAMPLE", _codes(doc), name)

    def test_a_record_without_an_author_is_rejected(self):
        doc = _doc()
        content = b"<dblp-real-sample><inproceedings key=\"conf/x/Y1\"><title>t</title></inproceedings></dblp-real-sample>"
        sample_map = _retarget(samples(), doc, content)
        _entry(doc)["provenance"]["subset_records"] = 1
        self.assertIn("EMPTY_REAL_SAMPLE", _codes(doc, sample_map))

    def test_a_synthetic_fixture_cannot_be_labelled_real_by_content(self):
        doc = _doc()
        sample_map = _retarget(samples(), doc, samples()[FIXTURE_XML])
        self.assertIn("SYNTHETIC_LABELLED_REAL", _codes(doc, sample_map))

    def test_a_fixture_key_in_a_real_sample_is_rejected(self):
        doc = _doc()
        content = b"<r><inproceedings key=\"fixture/synthetic/a\"><author>A</author></inproceedings></r>"
        sample_map = _retarget(samples(), doc, content)
        _entry(doc)["provenance"]["subset_records"] = 1
        self.assertIn("SYNTHETIC_LABELLED_REAL", _codes(doc, sample_map))

    def test_a_synthetic_true_real_sample_is_rejected(self):
        doc = _doc()
        _entry(doc)["synthetic"] = True
        codes = _codes(doc)
        self.assertIn("SYNTHETIC_LABELLED_REAL", codes)
        self.assertIn("PREFIX_SAMPLE_MISLABELLED", codes)

    def test_a_fixture_registered_as_a_real_sample_is_rejected(self):
        doc = _doc()
        _entry(doc)["path"] = FIXTURE_XML
        self.assertIn("REAL_SAMPLE_MISLABELLED", _codes(doc))

    def test_a_real_label_on_a_fixture_entry_is_rejected(self):
        doc = _doc()
        doc["synthetic_fixtures"][0]["classification"] = "REAL_SOURCE_SAMPLE"
        self.assertIn("FIXTURE_MISLABELLED", _codes(doc))
        doc = _doc()
        doc["synthetic_fixtures"][0]["counts_as_real_linkage"] = True
        self.assertIn("FIXTURE_MISLABELLED", _codes(doc))

    def test_the_subset_cannot_count_as_linkage_traffic_or_representative(self):
        for name in ("counts_as_real_linkage", "counts_as_acquisition_traffic", "representative"):
            doc = _doc()
            _entry(doc)[name] = True
            self.assertIn("PREFIX_SAMPLE_MISLABELLED", _codes(doc), name)

    def test_hash_drift_is_rejected(self):
        doc = _doc()
        _entry(doc)["provenance"]["subset_sha256"] = "0" * 64
        self.assertIn("FIXTURE_DRIFT", _codes(doc))

    def test_a_disagreeing_sidecar_is_rejected(self):
        doc = _doc()
        _entry(doc)["provenance"]["bundle_sha256"] = "1" * 64
        self.assertIn("PROVENANCE_DISAGREES_WITH_SIDECAR", _codes(doc))

    def test_an_underfilled_outcome_must_name_its_empty_strata(self):
        doc = _doc()
        _entry(doc)["provenance"]["underfilled_strata"] = []
        self.assertIn("MISSING_FIELD", _codes(doc))

    def test_unmeasured_limits_must_be_stated(self):
        doc = _doc()
        del _entry(doc)["provenance"]["not_measured"]
        self.assertIn("MISSING_FIELD", _codes(doc))

    def test_malformed_sampler_hash_is_rejected(self):
        doc = _doc()
        _entry(doc)["provenance"]["sampler_sha256"] = "97bf8991"
        self.assertIn("MALFORMED_INTEGRITY", _codes(doc))

    def test_an_unregistered_extra_sample_file_is_rejected(self):
        sample_map = samples()
        sample_map["datasets/samples/dblp-real/extra.xml"] = b"<x/>"
        self.assertIn("UNREGISTERED_SAMPLE_FILE", _codes(_doc(), sample_map))

    def test_a_real_sample_is_not_counted_among_fixtures(self):
        doc = _doc()
        before = copy.deepcopy(doc["synthetic_fixtures"])
        self.assertEqual(5, len(before))
        self.assertTrue(all(item["counts_as_real_linkage"] is False for item in before))


def _artifact(doc):
    return doc["datasets"]["dblp"]["locally_acquired_artifacts"][0]


class DerivedSampleJudgedBySourceAcquisition(unittest.TestCase):
    def test_accepted_when_its_source_is_acquired(self):
        self.assertNotIn("REAL_SAMPLE_BEFORE_EXECUTION", _codes(_doc()))

    def test_rejected_when_the_source_acquisition_is_absent(self):
        doc = _doc()
        doc["datasets"]["dblp"]["locally_acquired_artifacts"] = []
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", _codes(doc))

    def test_rejected_when_the_source_artifact_id_names_nothing_acquired(self):
        doc = _doc()
        _entry(doc)["provenance"]["source_artifact_id"] = "no-such-artifact"
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", _codes(doc))

    def test_rejected_when_the_acquisition_is_pending_or_not_executed(self):
        for mutate in (
            lambda a: a.pop("run_id"),
            lambda a: a.pop("order_id"),
            lambda a: a.update(evidence_kind="SOMETHING_ELSE"),
            lambda a: a.update(file_sha256="0" * 64),
        ):
            doc = _doc()
            mutate(_artifact(doc))
            self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", _codes(doc))

    def test_rejected_when_the_stage_records_no_execution(self):
        doc = _doc()
        doc["stage"]["acquisition_execution"] = "NOT_IMPLEMENTED"
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", _codes(doc))

    def test_a_non_derived_real_sample_is_still_rejected_before_execution(self):
        doc = _doc()
        entry = _entry(doc)
        entry.pop("sample_kind")
        self.assertNotIn("REAL_SAMPLE_BEFORE_EXECUTION", _codes(doc))
        doc["stage"]["acquisition_execution"] = "NOT_IMPLEMENTED"
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", _codes(doc))

    def test_dropping_the_derived_kind_does_not_skip_the_stage_check_for_a_sample_with_no_artifact(self):
        doc = _doc()
        _entry(doc).pop("sample_kind")
        doc["datasets"]["dblp"]["locally_acquired_artifacts"] = []
        doc["stage"]["acquisition_execution"] = "NOT_IMPLEMENTED"
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", _codes(doc))


def _production_validator():
    """A fresh copy of the validator, so the test-support wrapper that hides dblp-real files is not in play."""
    path = Path(__file__).resolve().parents[1] / "scripts" / "validate_manifest.py"
    spec = importlib.util.spec_from_file_location("vm_production_copy", path)
    module = importlib.util.module_from_spec(spec)
    sys.modules[spec.name] = module
    spec.loader.exec_module(module)
    return module


class DuplicateArtifactIds(unittest.TestCase):
    def test_a_duplicate_artifact_id_in_one_dataset_is_rejected(self):
        doc = _doc()
        artifacts = doc["datasets"]["dblp"]["locally_acquired_artifacts"]
        artifacts.append(copy.deepcopy(artifacts[0]))
        self.assertIn("DUPLICATE_ARTIFACT_ID", _codes(doc))

    def test_the_tracked_registry_has_unique_ids_and_no_duplicate_issue(self):
        doc = _doc()
        for entry in doc["datasets"].values():
            ids = [a["artifact_id"] for a in entry["locally_acquired_artifacts"]]
            self.assertEqual(len(ids), len(set(ids)))
        self.assertNotIn("DUPLICATE_ARTIFACT_ID", _codes(doc))


class UnregisteredRealSampleThroughProductionPath(unittest.TestCase):
    def setUp(self):
        self.vm = _production_validator()
        self.tmp = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, self.tmp, True)
        root = Path(self.tmp)
        repo = self.vm.REPO_ROOT
        for name in ("fixtures", "dblp-real"):
            shutil.copytree(repo / "datasets" / "samples" / name, root / "datasets" / "samples" / name)
        self.discovered = self.vm.load_sample_tree(root)

    def test_the_registered_file_has_no_unregistered_problem(self):
        self.assertIn(SUBSET, self.discovered)
        self.assertTrue((Path(self.tmp) / SUBSET).is_file())
        result = self.vm.validate_document(_doc(), self.discovered)
        self.assertNotIn("UNREGISTERED_SAMPLE_FILE", result.codes)

    def test_the_same_file_without_its_registration_is_unregistered(self):
        self.assertIn(SUBSET, self.discovered)
        self.assertTrue((Path(self.tmp) / SUBSET).is_file())
        doc = _doc()
        doc["real_samples"] = []
        result = self.vm.validate_document(doc, self.discovered)
        self.assertIn("UNREGISTERED_SAMPLE_FILE", result.codes)


if __name__ == "__main__":
    unittest.main()
