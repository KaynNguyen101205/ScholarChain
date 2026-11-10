"""validate_manifest.py support for the Phase 4F verbatim raw-XML sample kind, on SYNTHETIC parts built in memory.

The parts, sidecar and declarations file are produced by the real export tool from a synthetic pass in a temporary
root, then registered in an in-memory copy of the tracked manifest. Nothing here reads datasets/cache. The hard caps
(64 KiB per sample file, 512 KiB in total) are asserted unchanged.
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import copy
import hashlib
import io
import json
import tempfile
import unittest
from pathlib import Path

import dataset_test_support as support
import dblp_raw_fixtures as fx
from dataset_test_support import vm
from dblp_raw_fixtures import document, rec

import export_dblp_raw_subset as ex
import scan_dblp_raw_shapes as rs

_patches = []
_FIXTURE = {}


def setUpModule():
    _patches.extend(fx.guard_real_cache())
    tmp = tempfile.TemporaryDirectory()
    _FIXTURE["tmp"] = tmp
    ws = fx.Workspace(Path(tmp.name))
    policy = fx.pass_policy()
    code, _, err = ws.run_pass(document(fx.mixed_records(8)), policy)
    assert code == 0, err
    export_policy = copy.deepcopy(policy)
    export_policy["source"]["sha256_recorded_in_manifest"] = rs.POLICY["source"]["sha256_recorded_in_manifest"]
    export_policy["subset_export"]["max_part_bytes"] = 4096  # several parts
    out, err = io.StringIO(), io.StringIO()
    code = ex.run_export(export_policy, repo_root=ws.root, pass_dir=ws.pass_dir, declarations_path=ws.declarations, subset_dir=ws.subset_dir, check_policy_file=False, out=out, err=err)
    assert code == 0, err.getvalue()
    files = {p.relative_to(ws.root).as_posix(): p.read_bytes() for p in ws.subset_dir.iterdir()}
    _FIXTURE["files"] = files
    _FIXTURE["meta"] = json.loads(files[f"{rs.SUBSET_DIR}/{ex.META_NAME}"])


def tearDownModule():
    for patcher in _patches:
        patcher.stop()
    _FIXTURE["tmp"].cleanup()


DECL = f"{rs.SUBSET_DIR}/dblp-2023-06-28.char-entities.dtd"
META = f"{rs.SUBSET_DIR}/{ex.META_NAME}"


def entries(meta, files, review):
    doc_entries = []
    for number, part in enumerate(meta["subset"]["parts"], start=1):
        doc_entries.append(
            {
                "sample_id": f"dblp-raw-subset-v1-part-{number:02d}",
                "path": part["path"],
                "sidecar_path": META,
                "declarations_path": DECL,
                "source": "dblp",
                "classification": "REAL_SOURCE_SAMPLE",
                "sample_kind": vm.RAW_SAMPLE_KIND,
                "label": vm.RAW_SAMPLE_LABEL,
                "synthetic": False,
                "representative": False,
                "counts_as_real_linkage": False,
                "counts_as_acquisition_traffic": False,
                "acquisition_mode": "BULK_EXTRACT",
                "description": "test-only registration of synthetic parts",
                "provenance": {
                    "source_artifact_id": "dblp-gzip",
                    "release": "2026-10-03",
                    "release_id": "10.4230/dblp.xml.2026-10-03",
                    "file_sha256": meta["source"]["sha256_recorded_in_manifest"],
                    "dtd_sha256": meta["dtd"]["sha256"],
                    "declarations_sha256": meta["declarations"]["sha256"],
                    "policy_version": meta["pass"]["policy_version"],
                    "pass_measurement_sha256": meta["pass"]["measurement_sha256"],
                    "bundle_sha256": meta["pass"]["bundle_sha256"],
                    "scanner_sha256": meta["pass"]["scanner_sha256"],
                    "exporter_sha256": meta["implementation"]["exporter_sha256"],
                    "stop_reason": meta["pass"]["stop_reason"],
                    "eof_reached": meta["pass"]["eof_reached"],
                    "part_sha256": part["sha256"],
                    "part_bytes": part["bytes"],
                    "part_records": len(part["records"]),
                    "sidecar_sha256": hashlib.sha256(files[META]).hexdigest(),
                    "license_spdx": "CC0-1.0",
                    "attribution": meta["attribution"],
                    "not_measured": "test",
                },
                "redistribution_review": copy.deepcopy(review),
            }
        )
    return doc_entries


class Base(unittest.TestCase):
    def setUp(self):
        self.files = dict(_FIXTURE["files"])
        self.meta = copy.deepcopy(_FIXTURE["meta"])
        self.doc = support.real_manifest()

    def build(self):
        self.doc["real_samples"] = [e for e in self.doc["real_samples"] if e.get("sample_kind") != vm.RAW_SAMPLE_KIND]
        # Phase 4G: the crossref-doi-cohort batch is bound to the registered raw subset that this fixture replaces with
        # synthetic parts, so the in-memory copy drops that batch too (it would correctly report an unregistered input), and
        # since A4 also the batch's registered sample (which would then name no batch). Its files are hidden by the test wrapper.
        self.doc[vm.API_BATCH_KEY] = [b for b in self.doc[vm.API_BATCH_KEY] if b.get("batch_kind") != vm.CR_BATCH_KIND]
        self.doc["real_samples"] = [e for e in self.doc["real_samples"] if e.get("sample_kind") != vm.CR_SAMPLE_KIND]
        review = next(e for e in self.doc["real_samples"] if e.get("sample_kind") == vm.PREFIX_SAMPLE_KIND)["redistribution_review"]
        self.raw_entries = entries(self.meta, self.files, review)
        self.doc["real_samples"].extend(self.raw_entries)
        samples = support.samples()
        samples.update(self.files)
        return samples

    def codes(self, samples):
        return vm.validate_document(self.doc, samples).codes

    def issues(self, samples):
        return [str(issue) for issue in vm.validate_document(self.doc, samples).issues]

    def resync_meta(self):
        self.files[META] = (json.dumps(self.meta, sort_keys=True, indent=2, ensure_ascii=False) + "\n").encode("utf-8")

    def set_part(self, index, data):
        part = self.meta["subset"]["parts"][index]
        self.files[part["path"]] = data
        part["sha256"] = hashlib.sha256(data).hexdigest()
        part["bytes"] = len(data)


class Accepted(Base):
    def test_a_correct_registration_validates_cleanly(self):
        samples = self.build()
        self.assertGreater(len(self.raw_entries), 1)
        self.assertEqual([], self.issues(samples))

    def test_the_tracked_manifest_is_unchanged_and_still_clean(self):
        self.assertEqual([], [str(i) for i in support.validate(support.real_manifest()).issues])

    def test_the_hard_caps_are_not_relaxed(self):
        self.assertEqual(64 * 1024, vm.MAX_BYTES_PER_SAMPLE_FILE)
        self.assertEqual(512 * 1024, vm.MAX_TOTAL_SAMPLE_BYTES)
        self.assertEqual((40, 128 * 1024), (vm.RAW_SAMPLE_MAX_RECORDS, vm.RAW_SAMPLE_MAX_BYTES))

    def test_the_pre_closure_fixture_hides_the_raw_directory_only_when_unregistered(self):
        samples = support.samples()
        samples.update(self.files)
        codes = vm.validate_document(support.manifest(), samples).codes
        self.assertNotIn("UNREGISTERED_SAMPLE_FILE", codes)


class Rejected(Base):
    def test_a_changed_record_byte_is_not_verbatim(self):
        samples = self.build()
        part = self.meta["subset"]["parts"][0]
        data = self.files[part["path"]]
        first = part["records"][0]
        position = data.index(b"<author>", first["part_offset"]) + len(b"<author>")
        changed = data[:position] + (b"Q" if data[position:position + 1] != b"Q" else b"R") + data[position + 1:]
        self.set_part(0, changed)
        self.resync_meta()
        samples = self.build()
        self.assertIn("RAW_SAMPLE_NOT_VERBATIM", self.codes(samples))

    def test_part_drift_against_the_manifest(self):
        samples = self.build()
        self.raw_entries[0]["provenance"]["part_sha256"] = "0" * 64
        self.assertIn("FIXTURE_DRIFT", self.codes(samples))

    def test_a_part_above_the_file_cap_still_fails_the_unchanged_hard_cap(self):
        part = self.meta["subset"]["parts"][0]
        self.files[part["path"]] = self.files[part["path"]] + b" " * (64 * 1024)
        samples = self.build()
        self.assertIn("SAMPLE_FILE_TOO_LARGE", self.codes(samples))

    def test_the_kind_wide_record_and_byte_caps(self):
        samples = self.build()
        self.raw_entries[0]["provenance"]["part_records"] = 41
        self.assertIn("RAW_SAMPLE_OVER_CAP", self.codes(samples))
        samples = self.build()
        big = f"{rs.SUBSET_DIR}/extra.part.xml"
        extra = dict(copy.deepcopy(self.raw_entries[0]), sample_id="extra", path=big)
        samples[big] = b"x" * (60 * 1024)
        self.doc["real_samples"].extend([extra, dict(copy.deepcopy(extra), sample_id="extra2", path=big + "2")])
        samples[big + "2"] = b"x" * (60 * 1024)
        self.assertIn("RAW_SAMPLE_OVER_CAP", self.codes(samples))

    def test_invalid_declarations_are_rejected(self):
        header = self.files[DECL]
        for text, why in (
            (b'<!ENTITY % pe "x">\n', "parameter"),
            (b'<!ENTITY ext SYSTEM "x.ent">\n', "external"),
            (b'<!ENTITY mk "&#60;">\n', "markup"),
            (b'<!ENTITY amp "&#38;">\n', "predefined"),
            (b'<!ENTITY n "&other;">\n', "nested"),
            (b"<!ELEMENT dblp ANY>\n", "element"),
        ):
            with self.subTest(why=why):
                self.files[DECL] = header + text
                self.meta["declarations"]["sha256"] = hashlib.sha256(self.files[DECL]).hexdigest()
                self.resync_meta()
                samples = self.build()
                self.assertIn("RAW_DECLARATIONS_INVALID", self.codes(samples))

    def test_a_part_with_a_doctype_is_rejected(self):
        part = self.meta["subset"]["parts"][0]
        data = self.files[part["path"]]
        changed = data.replace(b"?>\n<dblp>", b'?>\n<!DOCTYPE dblp SYSTEM "dblp.dtd">\n<dblp>', 1)
        self.set_part(0, changed)
        self.resync_meta()
        self.assertIn("RAW_SAMPLE_PARSE_ERROR", self.codes(self.build()))

    def test_mislabels(self):
        for field, value in (("representative", True), ("synthetic", None), ("counts_as_real_linkage", True), ("label", "OTHER")):
            with self.subTest(field=field):
                samples = self.build()
                self.raw_entries[0][field] = value
                self.assertIn("RAW_SAMPLE_MISLABELLED", self.codes(samples))
        samples = self.build()
        self.raw_entries[0]["provenance"]["stop_reason"] = "WALL_CLOCK_ABORT"
        self.assertIn("RAW_SAMPLE_MISLABELLED", self.codes(samples))

    def test_a_raw_directory_file_under_another_kind_is_mislabelled(self):
        samples = self.build()
        self.raw_entries[0]["sample_kind"] = vm.PREFIX_SAMPLE_KIND
        self.assertIn("RAW_SAMPLE_MISLABELLED", self.codes(samples))

    def test_an_unregistered_part_or_declarations_file(self):
        samples = self.build()
        self.doc["real_samples"].remove(self.raw_entries[-1])
        codes = self.codes(samples)
        self.assertIn("UNREGISTERED_SAMPLE_FILE", codes)
        self.assertIn("RAW_SAMPLE_INCONSISTENT", codes)

    def test_sidecar_disagreement(self):
        samples = self.build()
        self.raw_entries[0]["provenance"]["bundle_sha256"] = "1" * 64
        self.assertIn("PROVENANCE_DISAGREES_WITH_SIDECAR", self.codes(samples))

    def test_a_source_digest_other_than_the_acquired_dump(self):
        samples = self.build()
        self.raw_entries[0]["provenance"]["file_sha256"] = "2" * 64
        self.assertIn("REAL_SAMPLE_BEFORE_EXECUTION", self.codes(samples))

    def test_a_fixture_key_is_rejected(self):
        part = self.meta["subset"]["parts"][0]
        data = self.files[part["path"]]
        first = part["records"][0]
        old_key = first["key"].encode()
        changed = data.replace(old_key, b"fixture/synthetic/" + b"x" * (len(old_key) - 18), 1) if len(old_key) > 18 else data.replace(b'key="', b'key="fixture/synthetic/k-', 1)
        self.set_part(0, changed)
        self.resync_meta()
        self.assertIn("SYNTHETIC_LABELLED_REAL", self.codes(self.build()))


if __name__ == "__main__":
    unittest.main()
