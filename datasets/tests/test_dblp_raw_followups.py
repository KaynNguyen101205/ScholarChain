"""Tests for the Phase 4F follow-up tools on SYNTHETIC pass outputs: recut_dblp_extract.py, export_dblp_raw_subset.py
and report_dblp_raw_evidence.py. Each test runs a synthetic pass in a temporary root first.

Nothing here reads datasets/cache (a module-level guard fails any attempt) or opens a network connection.
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import builtins
import hashlib
import io
import json
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

import dataset_test_support as support
import dblp_raw_fixtures as fx
from dblp_raw_fixtures import document, rec

import export_dblp_raw_subset as ex
import recut_dblp_extract as rc
import report_dblp_raw_evidence as rp
import scan_dblp_raw_shapes as rs

_patches = []


def setUpModule():
    _patches.extend(fx.guard_real_cache())


def tearDownModule():
    for patcher in _patches:
        patcher.stop()


class OpenSpy:
    def __enter__(self):
        self.opened = []
        real = builtins.open

        def spy(file, *args, **kwargs):
            self.opened.append(os.fsdecode(file) if isinstance(file, (str, bytes, os.PathLike)) else repr(file))
            return real(file, *args, **kwargs)

        self.patcher = mock.patch("builtins.open", spy)
        self.patcher.start()
        return self

    def __exit__(self, *exc):
        self.patcher.stop()


class Base(unittest.TestCase):
    RECORDS = None

    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.ws = fx.Workspace(Path(self._tmp.name))
        self.policy = fx.pass_policy()
        self.data = document(self.RECORDS if self.RECORDS is not None else fx.mixed_records(8))
        code, _, err = self.ws.run_pass(self.data, self.policy)
        self.assertEqual(0, code, err)

    def recut(self, k, types=None, policy=None, output_dir=None):
        out, err = io.StringIO(), io.StringIO()
        policy = policy or self.policy
        code = rc.run_recut(
            policy, repo_root=self.ws.root, k=k, types=types or tuple(policy["recut"]["default_types"]),
            extract_path=self.ws.pass_dir / rs.EXTRACT_NAME, measurement_path=self.ws.pass_dir / rs.MEASUREMENT_NAME,
            output_dir=output_dir or self.ws.pass_dir / "recut", check_policy_file=False, out=out, err=err,
        )
        return code, out.getvalue(), err.getvalue()

    def export(self, policy=None, subset_dir=None):
        out, err = io.StringIO(), io.StringIO()
        code = ex.run_export(
            policy or self.policy, repo_root=self.ws.root, pass_dir=self.ws.pass_dir, declarations_path=self.ws.declarations,
            subset_dir=subset_dir or self.ws.subset_dir, check_policy_file=False, out=out, err=err,
        )
        return code, out.getvalue(), err.getvalue()

    def meta(self):
        return json.loads((self.ws.subset_dir / ex.META_NAME).read_text(encoding="utf-8"))


class Recut(Base):
    def test_first_k_per_type_in_extract_order_verbatim_with_the_extract_prolog(self):
        code, out, err = self.recut(3)
        self.assertEqual(0, code, err)
        name = rc.recut_name(3, tuple(self.policy["recut"]["default_types"]), self.policy)
        data = (self.ws.pass_dir / "recut" / name).read_bytes()
        extract = (self.ws.pass_dir / rs.EXTRACT_NAME).read_bytes()
        prolog = extract[: extract.index(b"<dblp>\n") + 7]
        self.assertTrue(data.startswith(prolog))
        found, _ = rs.scan_document(data, doctype_mode="internal", declarations=None)
        all_found, _ = rs.scan_document(extract, doctype_mode="internal", declarations=None)
        expected = []
        taken = {}
        for record, raw in all_found:
            if record.tag in self.policy["recut"]["default_types"] and taken.get(record.tag, 0) < 3:
                taken[record.tag] = taken.get(record.tag, 0) + 1
                expected.append(raw)
        self.assertEqual(expected, [raw for _, raw in found])
        self.assertNotIn("data", [r.tag for r, _ in found])
        meta = json.loads((self.ws.pass_dir / "recut" / name.replace(".xml", ".meta.json")).read_text())
        self.assertEqual(21, meta["records"])
        self.assertEqual(hashlib.sha256(data).hexdigest(), meta["output"]["sha256"])

    def test_data_is_included_only_when_named(self):
        types = rc.parse_types("article,data", self.policy)
        self.assertEqual(("article", "data"), types)
        self.assertEqual(0, self.recut(2, types)[0])
        with self.assertRaises(rc.Refusal):
            rc.parse_types("www", self.policy)
        with self.assertRaises(rc.Refusal):
            rc.parse_types("article,article", self.policy)

    def test_the_cap_refuses_and_never_truncates(self):
        policy = fx.pass_policy(recut={"max_output_bytes": 1500})
        code, _, err = self.recut(5, policy=policy)
        self.assertEqual(rc.EXIT_REFUSED, code)
        self.assertIn("never truncated", err)
        self.assertFalse((self.ws.pass_dir / "recut").exists())

    def test_k_out_of_range_is_refused(self):
        for k in (0, 10001):
            with self.subTest(k=k):
                self.assertEqual(rc.EXIT_REFUSED, self.recut(k)[0])

    def test_it_reads_only_the_extract_and_the_measurement(self):
        with OpenSpy() as spy, mock.patch.object(rs, "run_stream", side_effect=AssertionError("dump")):
            self.assertEqual(0, self.recut(2)[0])
        self.assertFalse([p for p in spy.opened if p.endswith(".gz")])
        read = {Path(p).name for p in spy.opened}
        self.assertLessEqual({rs.EXTRACT_NAME, rs.MEASUREMENT_NAME}, read)

    def test_a_changed_extract_is_refused(self):
        path = self.ws.pass_dir / rs.EXTRACT_NAME
        os.chmod(path, 0o600)
        path.write_bytes(path.read_bytes().replace(b"Ann Author0", b"Ann Author9"))
        code, _, err = self.recut(2)
        self.assertEqual(rc.EXIT_REFUSED, code)
        self.assertIn("sha256", err)

    def test_a_failed_pass_cannot_be_recut(self):
        path = self.ws.pass_dir / rs.MEASUREMENT_NAME
        record = json.loads(path.read_text())
        record["outcome"] = rs.OUTCOME_FAILED
        os.chmod(path, 0o600)
        path.write_text(json.dumps(record))
        self.assertEqual(rc.EXIT_REFUSED, self.recut(2)[0])

    def test_idempotent_and_create_exclusive(self):
        self.assertEqual(0, self.recut(2)[0])
        code, out, _ = self.recut(2)
        self.assertEqual(0, code)
        self.assertIn("recut=ALREADY_PRESENT", out)

    def test_inside_the_acquisition_cache_is_refused(self):
        code, _, err = self.recut(2, output_dir=self.ws.root / "datasets" / "cache" / "dblp" / "r")
        self.assertEqual(rc.EXIT_REFUSED, code)
        self.assertIn("acquisition cache", err)

    def test_cli_needs_k_and_the_default_is_inert(self):
        self.assertEqual(rc.EXIT_USAGE, rc.main(["--execute-recut"], err=io.StringIO()))
        self.assertEqual(rc.EXIT_USAGE, rc.main(["--k", "3"], err=io.StringIO()))
        boom = AssertionError("file access")
        out = io.StringIO()
        with mock.patch("builtins.open", side_effect=boom), mock.patch("io.open", side_effect=boom), mock.patch("os.open", side_effect=boom):
            self.assertEqual(0, rc.main([], out=out))
        self.assertIn("nothing was read and nothing was written", out.getvalue())


class Export(Base):
    def test_the_subset_is_verbatim_and_within_caps(self):
        code, out, err = self.export()
        self.assertEqual(0, code, err)
        meta = self.meta()
        self.assertEqual("REAL_DBLP_RAW_VERBATIM_SUBSET", meta["label"])
        self.assertFalse(meta["representative"])
        self.assertLessEqual(meta["subset"]["records"], 40)
        self.assertLessEqual(meta["subset"]["bytes"], 128 * 1024)
        bundle = (self.ws.pass_dir / rs.BUNDLE_NAME).read_bytes()
        for part in meta["subset"]["parts"]:
            data = (self.ws.root / part["path"]).read_bytes()
            self.assertLessEqual(len(data), 64 * 1024)
            self.assertEqual(hashlib.sha256(data).hexdigest(), part["sha256"])
            for entry in part["records"]:
                raw = data[entry["part_offset"]:entry["part_offset"] + entry["bytes"]]
                self.assertEqual(entry["sha256"], hashlib.sha256(raw).hexdigest())
                self.assertEqual(self.data[entry["dump_offset"]:entry["dump_offset"] + entry["bytes"]], raw)
                self.assertIn(raw, bundle)
            self.assertNotIn(b"<!DOCTYPE", data)

    def test_the_selection_rule_and_its_precedence(self):
        self.assertEqual(0, self.export(fx.pass_policy(subset_export={"max_records": 12}))[0])
        records = [r for part in self.meta()["subset"]["parts"] for r in part["records"]]
        steps = [r["selection_step"] for r in sorted(records, key=lambda r: r["dump_offset"])]
        self.assertEqual(12, len(records))
        by_step = {}
        for r in records:
            by_step.setdefault(r["selection_step"], []).append(r)
        self.assertEqual(9, len(by_step["1-type"]))  # nine types in the fixture, one each, first in stream order
        self.assertEqual({"article", "inproceedings", "proceedings", "book", "incollection", "phdthesis", "mastersthesis", "www", "data"}, {r["tag"] for r in by_step["1-type"]})
        for r in by_step["1-type"]:
            self.assertTrue(r["key"].endswith("0") or r["key"].endswith("/0"), r["key"])
        self.assertIn("3-data", steps)  # step 3 runs before any step-4 fill
        self.assertNotIn("4-fill", steps)

    def test_every_targeted_shape_found_is_covered(self):
        self.assertEqual(0, self.export()[0])
        covered = set(self.meta()["coverage"]["shapes"])
        found = {s for s, v in json.loads((self.ws.pass_dir / rs.MEASUREMENT_NAME).read_text())["shapes"].items() if v["in_sample"]}
        self.assertEqual(found, covered)
        self.assertEqual(sum(1 for e in json.loads((self.ws.pass_dir / rs.INDEX_NAME).read_text())["records"] if e["tag"] == "data"), self.meta()["coverage"]["data_records"])

    def test_the_part_cap_splits_parts_and_the_total_cap_binds(self):
        self.assertEqual(0, self.export(fx.pass_policy(subset_export={"max_part_bytes": 1200}))[0])
        parts = self.meta()["subset"]["parts"]
        self.assertGreater(len(parts), 1)
        for part in parts:
            self.assertLessEqual(part["bytes"], 1200)
        other = self.ws.root / "datasets" / "samples" / "other"
        self.assertEqual(0, self.export(fx.pass_policy(subset_export={"max_total_bytes": 1500}), subset_dir=other)[0])
        meta = json.loads((other / ex.META_NAME).read_text())
        self.assertLessEqual(meta["subset"]["bytes"], 1500)

    def test_the_selection_is_deterministic(self):
        self.assertEqual(0, self.export()[0])
        other = self.ws.root / "datasets" / "samples" / "again"
        self.assertEqual(0, self.export(subset_dir=other)[0])
        self.assertEqual(sorted(p.name for p in self.ws.subset_dir.glob("dblp-raw-subset-v1.part-*")), sorted(p.name for p in other.glob("dblp-raw-subset-v1.part-*")))
        for path in self.ws.subset_dir.glob("dblp-raw-subset-v1.part-*"):
            self.assertEqual(path.read_bytes(), (other / path.name).read_bytes())

    def test_the_samples_tree_cap_refuses(self):
        code, _, err = self.export(fx.pass_policy(subset_export={"samples_tree_max_total_bytes": 4096}))
        self.assertEqual(ex.EXIT_REFUSED, code)
        self.assertIn("datasets/samples would hold", err)
        self.assertFalse((self.ws.subset_dir / ex.META_NAME).exists())

    def test_a_tampered_bundle_is_refused(self):
        path = self.ws.pass_dir / rs.BUNDLE_NAME
        os.chmod(path, 0o600)
        path.write_bytes(path.read_bytes().replace(b"Ann Author0", b"Ann Author9"))
        code, _, err = self.export()
        self.assertEqual(ex.EXIT_REFUSED, code)
        self.assertIn("sha256", err)

    def test_create_exclusive_and_idempotent(self):
        self.assertEqual(0, self.export()[0])
        code, out, _ = self.export()
        self.assertEqual(0, code)
        self.assertIn("ALREADY_PRESENT", out)
        part = self.ws.subset_dir / ex.PART_NAME.format(1)
        os.chmod(part, 0o600)
        part.write_bytes(part.read_bytes() + b" ")
        code, _, err = self.export()
        self.assertEqual(ex.EXIT_REFUSED, code)
        self.assertIn("never overwritten", err)

    def test_inside_the_acquisition_cache_is_refused(self):
        code, _, err = self.export(subset_dir=self.ws.root / "datasets" / "cache" / "dblp" / "s")
        self.assertEqual(ex.EXIT_REFUSED, code)
        self.assertIn("acquisition cache", err)

    def test_it_never_reads_the_dump(self):
        with OpenSpy() as spy, mock.patch.object(rs, "run_stream", side_effect=AssertionError("dump")):
            self.assertEqual(0, self.export()[0])
        self.assertFalse([p for p in spy.opened if p.endswith(".gz")])
        self.assertNotIn(rs.EXTRACT_NAME, {Path(p).name for p in spy.opened})

    def test_a_failed_pass_cannot_be_exported(self):
        path = self.ws.pass_dir / rs.MEASUREMENT_NAME
        record = json.loads(path.read_text())
        record["successful_outputs_published"] = False
        os.chmod(path, 0o600)
        path.write_text(json.dumps(record))
        self.assertEqual(ex.EXIT_REFUSED, self.export()[0])


class ExportOversize(Base):
    RECORDS = [rec("article", "a/0", authors=("A",), title="w" * 3000)] + [rec("article", f"a/{i}", authors=("A",), journal="J") for i in range(1, 6)]

    def test_a_record_larger_than_a_part_is_skipped_and_the_next_candidate_taken(self):
        self.assertEqual(0, self.export(fx.pass_policy(subset_export={"max_part_bytes": 1000}))[0])
        keys = [r["key"] for part in self.meta()["subset"]["parts"] for r in part["records"]]
        self.assertNotIn("a/0", keys)
        self.assertEqual("a/1", keys[0])


class Reports(Base):
    RECORDS = [
        rec("article", "a/1", authors=("A",), journal="J"),
        rec("article", "a/2", editors=("E",), journal="J"),
        rec("article", "a/3", authors=("B",)),
        rec("article", "a/4", authors=("C",), journal="K"),
        rec("inproceedings", "i/1", authors=("D",), journal="J"),
        rec("data", "d/1", authors=("Dat&uuml;m",), title="<title>Set <i>x</i></title>", ee=("https://doi.org/10.0000/d",), extra="<publisher>Zenodo</publisher><note type='t'>n</note><stream>s</stream>"),
    ]

    def test_journal_counts_in_the_subset_and_the_extract(self):
        self.assertEqual(0, self.export()[0])
        out = io.StringIO()
        report = rp.report_journal_counts(self.policy, pass_dir=self.ws.pass_dir, subset_dir=self.ws.subset_dir, declarations_path=self.ws.declarations, out=out)
        self.assertEqual({"article_records": 4, "authored_article_records": 3, "authored_article_records_with_journal": 2}, report["extract"])
        self.assertEqual(2, report["tracked_raw_subset"]["authored_article_records_with_journal"])
        self.assertEqual({"article_records": 4, "authored_article_records": 3, "authored_article_records_with_journal": 2}, report["raw_shape_bundle"])
        self.assertNotIn("ZERO", out.getvalue())

    def test_data_records_are_reported_with_their_fields(self):
        out = io.StringIO()
        rows = rp.report_data_records(self.policy, pass_dir=self.ws.pass_dir, declarations_path=self.ws.declarations, out=out)
        self.assertEqual(1, len(rows))
        row = rows[0]
        self.assertEqual("d/1", row["key"])
        self.assertEqual({"key": "d/1", "mdate": "2024-01-01"}, row["attributes"])
        self.assertEqual(["Datüm"], row["fields"]["author"])
        self.assertEqual(["Set x"], row["fields"]["title"])
        self.assertEqual(["Zenodo"], row["fields"]["publisher"])
        self.assertEqual([{"text": "n", "attributes": {"type": "t"}}], row["fields"]["note"])
        self.assertEqual({"stream": 1}, row["other_children"])
        self.assertIn("data, not instructions", out.getvalue())

    def test_reports_write_nothing_and_never_read_the_dump(self):
        self.assertEqual(0, self.export()[0])
        before = sorted(str(p) for p in self.ws.root.rglob("*"))
        with OpenSpy() as spy:
            self.assertEqual(0, rp.main(["--journal-counts"], repo_root=self.ws.root, policy=self.policy, out=io.StringIO()))
            self.assertEqual(0, rp.main(["--data-records"], repo_root=self.ws.root, policy=self.policy, out=io.StringIO()))
        self.assertEqual(before, sorted(str(p) for p in self.ws.root.rglob("*")))
        self.assertFalse([p for p in spy.opened if p.endswith(".gz")])

    def test_a_tampered_subset_part_is_refused(self):
        self.assertEqual(0, self.export()[0])
        part = self.ws.subset_dir / ex.PART_NAME.format(1)
        os.chmod(part, 0o600)
        part.write_bytes(part.read_bytes().replace(b"<author>A</author>", b"<author>Z</author>"))
        err = io.StringIO()
        self.assertEqual(rp.EXIT_REFUSED, rp.main(["--journal-counts"], repo_root=self.ws.root, policy=self.policy, out=io.StringIO(), err=err))
        self.assertIn("sidecar sha256", err.getvalue())

    def test_the_default_is_inert(self):
        boom = AssertionError("file access")
        out = io.StringIO()
        with mock.patch("builtins.open", side_effect=boom), mock.patch("io.open", side_effect=boom), mock.patch("os.open", side_effect=boom):
            self.assertEqual(0, rp.main([], out=out))
        self.assertIn("nothing was read and nothing was written", out.getvalue())
        self.assertEqual(rp.EXIT_USAGE, rp.main(["--journal-counts", "--data-records"], err=io.StringIO()))


class ZeroEvidence(Base):
    RECORDS = [rec("article", "a/1", editors=("E",), journal="J"), rec("article", "a/2", authors=("A",)), rec("book", "b/1", authors=("B",))]

    def test_a_zero_count_is_printed_with_the_blocking_condition_and_no_data_is_a_stated_limitation(self):
        self.assertEqual(0, self.export()[0])
        out = io.StringIO()
        report = rp.report_journal_counts(self.policy, pass_dir=self.ws.pass_dir, subset_dir=self.ws.subset_dir, declarations_path=self.ws.declarations, out=out)
        self.assertEqual(0, report["extract"]["authored_article_records_with_journal"])
        self.assertIn("ZERO authored article records with a journal in the extract", out.getvalue())
        self.assertIn("ZERO authored article records with a journal in the raw-shape bundle", out.getvalue())
        self.assertEqual(0, report["raw_shape_bundle"]["authored_article_records_with_journal"])
        self.assertIn("zero-evidence blocking condition", out.getvalue())
        out = io.StringIO()
        self.assertEqual([], rp.report_data_records(self.policy, pass_dir=self.ws.pass_dir, declarations_path=self.ws.declarations, out=out))
        self.assertIn("NO DATA RECORD was sampled", out.getvalue())


class DefaultRuns(unittest.TestCase):
    def test_each_follow_up_script_default_run_creates_no_file(self):
        for name in ("recut_dblp_extract.py", "export_dblp_raw_subset.py", "report_dblp_raw_evidence.py"):
            with self.subTest(script=name), tempfile.TemporaryDirectory() as tmp:
                result = subprocess.run([sys.executable, "-B", str(support.SCRIPTS_DIR / name)], capture_output=True, text=True, cwd=tmp, timeout=60, check=False)
                self.assertEqual(0, result.returncode, result.stderr)
                self.assertIn("DRY RUN", result.stdout)
                self.assertEqual([], os.listdir(tmp))


if __name__ == "__main__":
    unittest.main()
