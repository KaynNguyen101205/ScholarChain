"""Phase 3I post-lookup registration (3I-DATASET-2): the repository sample of the ONE consumed ORCID CSV lookup.

Offline. Reads only the tracked manifest and tracked sample files; never datasets/cache and never the network. Every negative case
is built in memory from copies of the tracked manifest and sample map.
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import copy
import hashlib
import importlib.util
import json
import shutil
import sys
import tempfile
import unittest
from pathlib import Path

import dataset_test_support as support
from dataset_test_support import real_manifest, samples, validate

REPO = support.REPO_ROOT
CSV_PATH = "datasets/samples/orcid-csv/orcid-csv-lookup.csv"
SIDE_PATH = "datasets/samples/orcid-csv/orcid-csv-lookup.meta.json"
BODY_SHA = "f760836f14346761e661b8549313be6567c955724a5eb08c84dd4574967034cc"
GOOD = b"orcid,given-names,family-name\n0000-0002-3950-3209,Zhuohui,Duan\n"
vm = support.vm


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sample_of(doc):
    return next(item for item in doc["real_samples"] if item.get("sample_kind") == vm.ORCID_SAMPLE_KIND)


def lookup_of(doc):
    return doc["orcid_csv_lookups"][0]


def codes(doc, sample_map=None):
    return validate(doc, sample_map).codes


def with_csv(doc, content, resync=True):
    """Return (doc, samples) with the CSV replaced. resync keeps size and sample hash consistent so only content rules fire."""
    sample_map = samples()
    sample_map[CSV_PATH] = content
    if resync:
        provenance = sample_of(doc)["provenance"]
        provenance["sample_sha256"] = sha(content)
        provenance["sample_bytes"] = len(content)
    return doc, sample_map


def with_sidecar(doc, mutate):
    """Return (doc, samples) with the sidecar mutated and its registered hash resynced."""
    sample_map = samples()
    sidecar = json.loads(sample_map[SIDE_PATH].decode("utf-8"))
    mutate(sidecar)
    raw = (json.dumps(sidecar, indent=2, sort_keys=True) + "\n").encode("utf-8")
    sample_map[SIDE_PATH] = raw
    sample_of(doc)["provenance"]["sidecar_sha256"] = sha(raw)
    return doc, sample_map


class TrackedRegistration(unittest.TestCase):
    def test_the_sample_is_the_exact_63_observed_bytes(self):
        data = (REPO / CSV_PATH).read_bytes()
        self.assertEqual(GOOD, data)
        self.assertEqual(63, len(data))
        self.assertEqual(BODY_SHA, sha(data))
        self.assertNotIn(b"\r", data)

    def test_the_validator_accepts_the_registered_sample_and_lookup(self):
        result = validate(real_manifest())
        self.assertTrue(result.structural_pass, [str(i) for i in result.issues])
        self.assertEqual([], [str(i) for i in result.issues])
        item = sample_of(real_manifest())
        self.assertEqual(vm.ORCID_SAMPLE_LABEL, item["label"])
        self.assertEqual(BODY_SHA, item["provenance"]["raw_body_sha256"])
        self.assertEqual(sha((REPO / SIDE_PATH).read_bytes()), item["provenance"]["sidecar_sha256"])

    def test_the_manifest_lookup_is_executed_and_consumed_with_the_batch_record_hash(self):
        entry = lookup_of(real_manifest())
        self.assertEqual("EXECUTED", entry["lookup_state"])
        self.assertEqual("e983428fd489c496dad9f52aecb46731faac47bafa2943a6930374761af417a4", entry["batch_record"]["sha256"])
        execution = entry["execution"]
        self.assertEqual("CONSUMED", execution["consumed_state"])
        self.assertEqual({"header_row_present": True, "column_count": 3, "data_rows": 1}, execution["format_observed"])
        self.assertEqual(BODY_SHA, execution["raw_body_sha256"])
        for flag in vm.ORCID_LOOKUP_FALSE_FLAGS:
            self.assertIs(False, entry[flag])

    def test_nothing_is_cleared_and_dec3_stays_honest(self):
        doc = real_manifest()
        decision = doc["human_decisions"]["DEC-3-ORCID-SAMPLE-ROUTE"]
        self.assertEqual("DECIDED_BATCH_SCOPE_ONLY", decision["status"])  # Phase 4K; clears nothing
        self.assertEqual("BLOCKED", decision["scoped_choice"]["access_state"])
        self.assertIn("does not confirm ORCID access generally", decision["statement"])
        self.assertEqual({"BLOCKED"}, {item.state for item in validate(doc).readiness.values()})
        self.assertEqual([], doc["datasets"]["orcid"]["locally_acquired_artifacts"])
        self.assertEqual({"state": "BLOCKED", "attempted": 0}, doc["api_capture_batches"][0]["execution"]["providers"]["orcid"])

    def test_the_sidecar_carries_the_honest_statements(self):
        sidecar = json.loads((REPO / SIDE_PATH).read_text(encoding="utf-8"))
        self.assertEqual("REAL_SOURCE_SAMPLE", sidecar["classification"])
        self.assertEqual("LIVE_API", sidecar["acquisition_mode"])
        self.assertEqual("HUMAN_WORK_ORDER", sidecar["authorization"]["verification"])
        self.assertEqual("NOASSERTION", sidecar["license"]["spdx"])
        text = " ".join(sidecar["statements"])
        for phrase in ("NOT an authenticated identity", "NOT a researcher-match verdict", "NOT DBLP-derived", "NOT a bulk release", "linkage yield"):
            self.assertIn(phrase, text.replace("NOT a researcher-match verdict between", "NOT a researcher-match verdict"))
        self.assertIn("caching", sidecar["license"]["basis"])
        self.assertIn("NO caching or storage clause", sidecar["license"]["basis"])


class SampleRejections(unittest.TestCase):
    def test_content_rules(self):
        cases = (
            ("empty sample", b"", "EMPTY_REAL_SAMPLE"),
            ("whitespace only", b"\n", "EMPTY_REAL_SAMPLE"),
            ("extra header field", b"orcid,given-names,family-name,email\n0000-0002-3950-3209,Zhuohui,Duan,x@y.z\n", "ORCID_SAMPLE_EXTRA_FIELDS"),
            ("fewer header fields", b"orcid,given-names\n0000-0002-3950-3209,Zhuohui\n", "ORCID_SAMPLE_EXTRA_FIELDS"),
            ("extra row cell", b"orcid,given-names,family-name\n0000-0002-3950-3209,Zhuohui,Duan,more\n", "ORCID_SAMPLE_EXTRA_FIELDS"),
            ("different header", b"orcid,family-name,given-names\n0000-0002-3950-3209,Duan,Zhuohui\n", "ORCID_SAMPLE_BAD_CSV"),
            ("two data rows", GOOD + b"0000-0001-6302-813X,Other,Person\n", "ORCID_SAMPLE_ROWS"),
            ("no data row", b"orcid,given-names,family-name\n", "ORCID_SAMPLE_ROWS"),
            ("another iD", b"orcid,given-names,family-name\n0000-0001-6302-813X,Zhuohui,Duan\n", "ORCID_SAMPLE_OTHER_ID"),
            ("empty name", b"orcid,given-names,family-name\n0000-0002-3950-3209,,Duan\n", "EMPTY_REAL_SAMPLE"),
            ("CRLF endings", GOOD.replace(b"\n", b"\r\n"), "ORCID_SAMPLE_BAD_CSV"),
            ("not UTF-8", b"orcid,given-names,family-name\n0000-0002-3950-3209,\xff,Duan\n", "ORCID_SAMPLE_BAD_CSV"),
            ("synthetic marker", b"orcid,given-names,family-name\n0000-0002-3950-3209,SYNTHETIC_FIXTURE,Duan\n", "SYNTHETIC_LABELLED_REAL"),
        )
        for label, content, code in cases:
            with self.subTest(label=label, code=code):
                doc, sample_map = with_csv(real_manifest(), content)
                self.assertIn(code, codes(doc, sample_map))

    def test_hash_and_size_drift(self):
        doc, sample_map = with_csv(real_manifest(), GOOD.replace(b"Duan", b"Duar"), resync=False)
        self.assertIn("ORCID_SAMPLE_HASH_MISMATCH", codes(doc, sample_map))
        doc = real_manifest()
        sample_of(doc)["provenance"]["sample_bytes"] = 64
        self.assertIn("ORCID_SAMPLE_HASH_MISMATCH", codes(doc))
        doc = real_manifest()
        sample_of(doc)["provenance"]["sample_sha256"] = "1" * 64
        self.assertIn("ORCID_SAMPLE_HASH_MISMATCH", codes(doc))
        doc = real_manifest()
        sample_of(doc)["provenance"]["sidecar_sha256"] = "1" * 64
        self.assertIn("ORCID_SAMPLE_HASH_MISMATCH", codes(doc))
        doc = real_manifest()
        sample_of(doc)["provenance"]["sample_sha256"] = "XYZ"
        self.assertIn("MALFORMED_INTEGRITY", codes(doc))

    def test_manifest_entry_rejections(self):
        def drop(name):
            return lambda item: item.pop(name)

        cases = (
            ("synthetic true", lambda i: i.update(synthetic=True), "SYNTHETIC_LABELLED_REAL"),
            ("synthetic true also mislabelled", lambda i: i.update(synthetic=True), "ORCID_SAMPLE_MISLABELLED"),
            ("representative true", lambda i: i.update(representative=True), "ORCID_SAMPLE_MISLABELLED"),
            ("counts as linkage", lambda i: i.update(counts_as_real_linkage=True), "ORCID_SAMPLE_MISLABELLED"),
            ("authenticated identity", lambda i: i.update(is_authenticated_identity=True), "ORCID_SAMPLE_MISLABELLED"),
            ("researcher match verdict", lambda i: i.update(is_researcher_match_verdict=True), "ORCID_SAMPLE_MISLABELLED"),
            ("flag removed", drop("is_researcher_match_verdict"), "ORCID_SAMPLE_MISLABELLED"),
            ("dblp derived label", lambda i: i.update(dblp_derived=True), "ORCID_SAMPLE_DBLP_DERIVED"),
            ("dblp provenance key", lambda i: i["provenance"].update(bundle_sha256="a" * 64), "ORCID_SAMPLE_DBLP_DERIVED"),
            ("wrong label", lambda i: i.update(label="REAL_API_PILOT_MINIMIZED_SAMPLE"), "ORCID_SAMPLE_MISLABELLED"),
            ("wrong source", lambda i: i.update(source="crossref"), "ORCID_SAMPLE_MISLABELLED"),
            ("bulk mode", lambda i: i.update(acquisition_mode="BULK_EXTRACT"), "ORCID_SAMPLE_MISLABELLED"),
            ("classification", lambda i: i.update(classification="SYNTHETIC_FIXTURE"), "REAL_SAMPLE_MISLABELLED"),
            ("fixture path labelled real", lambda i: i.update(path="datasets/samples/fixtures/orcid-csv-lookup.csv"), "REAL_SAMPLE_MISLABELLED"),
            ("path outside the directory", lambda i: i.update(path="datasets/samples/api-pilot/orcid.csv"), "ORCID_SAMPLE_BAD_PATH"),
            ("sidecar equals sample", lambda i: i.update(sidecar_path=i["path"]), "ORCID_SAMPLE_BAD_PATH"),
            ("kind dropped", drop("sample_kind"), "ORCID_SAMPLE_MISLABELLED"),
            ("release key", lambda i: i["provenance"].update(release_id="x"), "ORCID_SAMPLE_RELEASE_ATTRIBUTION"),
            ("snapshot key", lambda i: i.update(snapshot_date="2026-10-13"), "ORCID_SAMPLE_RELEASE_ATTRIBUTION"),
            ("snapshot value", lambda i: i["provenance"].update(attribution="stored under snapshot=2026-10-14"), "ORCID_SAMPLE_RELEASE_ATTRIBUTION"),
            ("two sample records", lambda i: i["provenance"].update(sample_records=2), "ORCID_SAMPLE_ROWS"),
            ("zero sample records", lambda i: i["provenance"].update(sample_records=0), "EMPTY_REAL_SAMPLE"),
            ("status not 200", lambda i: i["provenance"].update(http_status=429), "ORCID_SAMPLE_DISAGREES_WITH_LOOKUP"),
            ("length differs from sample", lambda i: i["provenance"].update(raw_body_byte_length=64), "ORCID_SAMPLE_DISAGREES_WITH_LOOKUP"),
            ("body hash differs from sample", lambda i: i["provenance"].update(raw_body_sha256="2" * 64), "ORCID_SAMPLE_DISAGREES_WITH_LOOKUP"),
            ("bad retrieved_at", lambda i: i["provenance"].update(retrieved_at="yesterday"), "BAD_EVIDENCE"),
            ("licence missing", lambda i: i["provenance"].pop("license_spdx"), "MISSING_FIELD"),
            ("not_measured missing", lambda i: i["provenance"].pop("not_measured"), "MISSING_FIELD"),
            ("review missing", drop("redistribution_review"), "MISSING_FIELD"),
            ("review undecided", lambda i: i["redistribution_review"].update(status="PENDING"), "MISSING_EVIDENCE"),
        )
        for label, mutate, code in cases:
            with self.subTest(label=label, code=code):
                doc = real_manifest()
                mutate(sample_of(doc))
                self.assertIn(code, codes(doc))

    def test_unregistered_or_unlinked_registration_is_rejected(self):
        doc = real_manifest()
        sample_of(doc)["provenance"]["lookup_id"] = "orcid-csv-2026-11-03-b1"
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", codes(doc))
        doc = real_manifest()
        del doc["orcid_csv_lookups"]
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", codes(doc))


class LookupStateRejections(unittest.TestCase):
    def test_executed_without_its_execution_block(self):
        doc = real_manifest()
        del lookup_of(doc)["execution"]
        found = codes(doc)
        self.assertIn("ORCID_LOOKUP_EXECUTION_MISSING", found)
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", found)

    def test_executed_without_its_batch_record(self):
        doc = real_manifest()
        del lookup_of(doc)["batch_record"]
        self.assertIn("MISSING_FIELD", codes(doc))

    def test_wrong_consumed_state(self):
        for value in ("OPEN", "PLANNED", None):
            with self.subTest(value=value):
                doc = real_manifest()
                lookup_of(doc)["execution"]["consumed_state"] = value
                self.assertIn("ORCID_LOOKUP_BAD_STATE", codes(doc))

    def test_planned_lookup_cannot_back_a_real_sample(self):
        doc = real_manifest()
        entry = lookup_of(doc)
        entry["lookup_state"] = "PLANNED"
        del entry["batch_record"], entry["execution"]
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", codes(doc))

    def test_other_outcome_cannot_back_a_real_sample(self):
        doc = real_manifest()
        lookup_of(doc)["execution"]["outcome"] = "NO_MATCH"
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", codes(doc))

    def test_execution_rules(self):
        cases = (
            (lambda e: e.update(get_attempts=2), "ORCID_LOOKUP_SECOND_REQUEST"),
            (lambda e: e.update(raw_body_sha256="xyz"), "MALFORMED_INTEGRITY"),
            (lambda e: e.update(raw_body_byte_length=64), "ORCID_LOOKUP_BAD_STATE"),
            (lambda e: e.update(http_status="200"), "ORCID_LOOKUP_BAD_STATE"),
            (lambda e: e.update(content_type=" "), "ORCID_LOOKUP_BAD_STATE"),
            (lambda e: e.update(format_observed={"header_row_present": True}), "ORCID_LOOKUP_BAD_STATE"),
            (lambda e: e.update(unknown=1), "ORCID_LOOKUP_UNKNOWN_KEY"),
        )
        for index, (mutate, code) in enumerate(cases):
            with self.subTest(index=index, code=code):
                doc = real_manifest()
                mutate(lookup_of(doc)["execution"])
                self.assertIn(code, codes(doc))

    def test_sample_must_agree_with_the_lookup_record(self):
        for name in ("batch_record_sha256", "order_sha256", "policy_sha256", "script_sha256", "transport_sha256", "requests_jsonl_sha256", "request_url", "content_type"):
            with self.subTest(name=name):
                doc = real_manifest()
                sample_of(doc)["provenance"][name] = "https://pub.orcid.org/other" if name in ("request_url", "content_type") else "3" * 64
                self.assertIn("ORCID_SAMPLE_DISAGREES_WITH_LOOKUP", codes(doc))

    def test_the_other_lookup_protections_still_hold(self):
        doc = real_manifest()
        lookup_of(doc)["request"]["params"]["fl"] = "orcid,given-names,family-name,email"
        self.assertIn("ORCID_LOOKUP_EXTRA_FIELDS", codes(doc))
        doc = real_manifest()
        lookup_of(doc)["release_id"] = "x"
        self.assertIn("ORCID_LOOKUP_RELEASE_ATTRIBUTION", codes(doc))
        doc = real_manifest()
        lookup_of(doc)["dblp_derived"] = True
        self.assertIn("ORCID_LOOKUP_DBLP_DERIVED", codes(doc))


class SidecarRejections(unittest.TestCase):
    def test_sidecar_rules(self):
        cases = (
            ("wrong schema", lambda s: s.update(sidecar_schema="x"), "BAD_SIDECAR"),
            ("synthetic", lambda s: s.update(synthetic=True), "ORCID_SAMPLE_MISLABELLED"),
            ("dblp derived", lambda s: s.update(dblp_derived=True), "ORCID_SAMPLE_MISLABELLED"),
            ("authenticated identity", lambda s: s.update(is_authenticated_identity=True), "ORCID_SAMPLE_MISLABELLED"),
            ("match verdict", lambda s: s.update(is_researcher_match_verdict=True), "ORCID_SAMPLE_MISLABELLED"),
            ("release key", lambda s: s.update(release_id="x"), "ORCID_SAMPLE_RELEASE_ATTRIBUTION"),
            ("snapshot value", lambda s: s["statements"].append("snapshot=2026"), "ORCID_SAMPLE_RELEASE_ATTRIBUTION"),
            ("statements removed", lambda s: s.update(statements=[]), "MISSING_FIELD"),
            ("authorization removed", lambda s: s.pop("authorization"), "MISSING_EVIDENCE"),
            ("url differs", lambda s: s["request"].update(url="https://pub.orcid.org/x"), "PROVENANCE_DISAGREES_WITH_SIDECAR"),
            ("params differ", lambda s: s["request"]["params"].update(rows="2"), "PROVENANCE_DISAGREES_WITH_SIDECAR"),
            ("body hash differs", lambda s: s["response"].update(raw_body_sha256="4" * 64), "PROVENANCE_DISAGREES_WITH_SIDECAR"),
            ("status differs", lambda s: s["response"].update(http_status=201), "PROVENANCE_DISAGREES_WITH_SIDECAR"),
            ("script hash differs", lambda s: s["captured_with"].update(script_sha256="5" * 64), "PROVENANCE_DISAGREES_WITH_SIDECAR"),
            ("licence differs", lambda s: s["license"].update(spdx="CC0-1.0"), "PROVENANCE_DISAGREES_WITH_SIDECAR"),
        )
        for label, mutate, code in cases:
            with self.subTest(label=label, code=code):
                doc, sample_map = with_sidecar(real_manifest(), mutate)
                self.assertIn(code, codes(doc, sample_map))

    def test_non_json_sidecar(self):
        doc = real_manifest()
        sample_map = samples()
        raw = b"not json"
        sample_map[SIDE_PATH] = raw
        sample_of(doc)["provenance"]["sidecar_sha256"] = sha(raw)
        self.assertIn("BAD_SIDECAR", codes(doc, sample_map))

    def test_missing_files(self):
        sample_map = samples()
        del sample_map[CSV_PATH]
        self.assertIn("MISSING_FILE", codes(real_manifest(), sample_map))
        sample_map = samples()
        del sample_map[SIDE_PATH]
        self.assertIn("MISSING_FILE", codes(real_manifest(), sample_map))


def _production_validator():
    """A fresh copy of the validator, so the test-support wrapper that hides sample files is not in play."""
    path = REPO / "datasets" / "scripts" / "validate_manifest.py"
    spec = importlib.util.spec_from_file_location("vm_production_copy_orcid_sample", path)
    module = importlib.util.module_from_spec(spec)
    sys.modules[spec.name] = module
    spec.loader.exec_module(module)
    return module


class UnregisteredOrcidFileThroughProductionPath(unittest.TestCase):
    """The production validator, with no test wrapper, reports every unregistered file under datasets/samples/orcid-csv/."""

    def setUp(self):
        self.vm = _production_validator()
        self.tmp = tempfile.mkdtemp()
        self.addCleanup(shutil.rmtree, self.tmp, True)
        root = Path(self.tmp)
        for name in ("fixtures", "dblp-real", "api-pilot", "orcid-csv", "dblp-raw", "crossref-doi-cohort", "orcid-anchor"):  # 4G A4, 4K-POST-DSE-8
            shutil.copytree(REPO / "datasets" / "samples" / name, root / "datasets" / "samples" / name)
        self.discovered = self.vm.load_sample_tree(root)

    def test_the_production_copy_is_not_the_wrapped_validator(self):
        self.assertFalse(getattr(self.vm.validate_document, "_dataset_test_wrapped", False))
        self.assertTrue(getattr(support.vm.validate_document, "_dataset_test_wrapped", False))

    def test_the_registered_files_have_no_problem(self):
        self.assertIn(CSV_PATH, self.discovered)
        result = self.vm.validate_document(real_manifest(), self.discovered)
        self.assertEqual([], [str(issue) for issue in result.issues])

    def test_removing_the_registration_makes_both_files_unregistered(self):
        doc = real_manifest()
        doc["real_samples"] = [item for item in doc["real_samples"] if item.get("sample_kind") != self.vm.ORCID_SAMPLE_KIND]
        result = self.vm.validate_document(doc, self.discovered)
        unregistered = {str(issue.path) for issue in result.issues if issue.code == "UNREGISTERED_SAMPLE_FILE"}
        self.assertEqual({CSV_PATH, SIDE_PATH}, unregistered)

    def test_an_extra_unlisted_file_in_the_directory_is_unregistered(self):
        extra = "datasets/samples/orcid-csv/second-lookup.csv"
        discovered = dict(self.discovered)
        discovered[extra] = GOOD
        result = self.vm.validate_document(real_manifest(), discovered)
        self.assertIn(extra, {str(issue.path) for issue in result.issues if issue.code == "UNREGISTERED_SAMPLE_FILE"})

    def test_a_sample_registered_without_its_lookup_is_rejected_in_production(self):
        doc = real_manifest()
        del doc["orcid_csv_lookups"]
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", self.vm.validate_document(doc, self.discovered).codes)

    def test_a_real_file_with_a_dropped_kind_in_the_directory_is_not_hidden(self):
        doc = real_manifest()
        sample_of(doc).pop("sample_kind")
        self.assertIn("ORCID_SAMPLE_MISLABELLED", self.vm.validate_document(doc, self.discovered).codes)


class TestWrapperHidesOnlyTheOrcidDirectoryBeforeClosure(unittest.TestCase):
    """What the wrapper hides: files under datasets/samples/orcid-csv/, and only from a document with no real sample of
    kind LIVE_API_ORCID_CSV_LOOKUP_SAMPLE (the pre-closure fixture, which has no ORCID lookup). Nothing else."""

    def test_a_pre_closure_document_sees_no_orcid_file_and_no_unregistered_problem(self):
        doc = support.pre_closure_manifest()
        self.assertNotIn(vm.ORCID_SAMPLE_KIND, [item.get("sample_kind") for item in doc["real_samples"]])
        self.assertNotIn("UNREGISTERED_SAMPLE_FILE", validate(doc).codes)

    def test_the_same_pre_closure_document_through_the_production_copy_reports_them(self):
        production = _production_validator()
        result = production.validate_document(support.pre_closure_manifest(), production.load_sample_tree(REPO))
        paths = {str(issue.path) for issue in result.issues if issue.code == "UNREGISTERED_SAMPLE_FILE"}
        self.assertTrue({CSV_PATH, SIDE_PATH} <= paths)

    def test_nothing_else_is_hidden_for_a_pre_closure_document(self):
        for stray in ("datasets/samples/stray.txt", "datasets/samples/fixtures/stray.txt", "datasets/samples/dblp-real-x/stray.txt"):
            with self.subTest(stray=stray):
                sample_map = dict(samples())
                sample_map[stray] = b"x"
                self.assertIn("UNREGISTERED_SAMPLE_FILE", validate(support.pre_closure_manifest(), sample_map).codes)

    def test_a_document_that_registers_the_orcid_sample_sees_every_orcid_file(self):
        sample_map = dict(samples())
        sample_map["datasets/samples/orcid-csv/second-lookup.csv"] = GOOD
        self.assertIn("UNREGISTERED_SAMPLE_FILE", validate(real_manifest(), sample_map).codes)

    def test_the_wrapper_source_names_exactly_this_one_extra_hiding_rule(self):
        source = (REPO / "datasets/tests/dataset_test_support.py").read_text(encoding="utf-8")
        self.assertEqual(1, source.count("startswith(ORCID_SAMPLES_DIR)"))


class DefaultSuiteIndependence(unittest.TestCase):
    def test_this_module_never_reads_the_cache_or_the_network(self):
        source = Path(__file__).read_text(encoding="utf-8")
        for needle in ("socket", "urllib", "http.client", "requests"):
            self.assertNotIn("import " + needle, source)
        self.assertNotRegex(source, r"REPO\s*/\s*[\"']datasets/cache")
        self.assertNotRegex(source, r"open\([^)]*datasets/cache")


if __name__ == "__main__":
    unittest.main()
