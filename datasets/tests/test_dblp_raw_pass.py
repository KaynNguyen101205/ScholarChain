"""Tests for datasets/scripts/scan_dblp_raw_shapes.py (policy dblp-raw-shape-pass-v1) on small SYNTHETIC dumps.

Nothing here reads datasets/cache (a module-level guard fails any attempt), opens a network connection, or runs the
pass against the real dump. Small ceilings are injected through test policies; the shipped constants are asserted
separately against the policy file and the manifest.
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import array
import ast
import gzip
import hashlib
import io
import json
import os
import random
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

import dataset_test_support as support
import dblp_raw_fixtures as fx
from dblp_raw_fixtures import FakeClock, document, rec

import scan_dblp_raw_shapes as rs

SCRIPT = support.SCRIPTS_DIR / "scan_dblp_raw_shapes.py"
OUTPUTS = (rs.BUNDLE_NAME, rs.INDEX_NAME, rs.EXTRACT_NAME, rs.MEASUREMENT_NAME)
_patches = []


def setUpModule():
    _patches.extend(fx.guard_real_cache())


def tearDownModule():
    for patcher in _patches:
        patcher.stop()


class Base(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.ws = fx.Workspace(Path(self._tmp.name))

    def run_pass(self, data, policy=None, **kwargs):
        return self.ws.run_pass(data, policy, **kwargs)

    def measurement(self, out_dir=None):
        return json.loads(((out_dir or self.ws.pass_dir) / rs.MEASUREMENT_NAME).read_text(encoding="utf-8"))

    def failure(self, out_dir=None):
        return json.loads(((out_dir or self.ws.pass_dir) / rs.FAILURE_NAME).read_text(encoding="utf-8"))

    def index(self):
        return json.loads((self.ws.pass_dir / rs.INDEX_NAME).read_text(encoding="utf-8"))

    def assert_failed_and_published_nothing(self, code, reason, out_dir=None):
        out_dir = out_dir or self.ws.pass_dir
        self.assertEqual(rs.EXIT_FAILED, code)
        for name in OUTPUTS:
            self.assertFalse((out_dir / name).exists(), name)
        self.assertEqual([], [p.name for p in out_dir.iterdir() if p.name.endswith(".partial")])
        self.assertTrue((out_dir / rs.ATTEMPT_NAME).exists(), "a failure after the open leaves the attempt marker")
        record = self.failure(out_dir)
        self.assertEqual(hashlib.sha256((out_dir / rs.ATTEMPT_NAME).read_bytes()).hexdigest(), record["attempt_marker"]["sha256"])
        self.assertEqual(reason, record["stop_reason"])
        self.assertEqual(rs.OUTCOME_FAILED, record["outcome"])
        self.assertFalse(record["successful_outputs_published"])
        self.assertEqual(rs.LABEL_FAILED, record["label"])
        return record


class VerbatimAndEof(Base):
    def test_eof_publishes_verbatim_sample_and_extract_with_the_gzip_check(self):
        data = document(fx.mixed_records(6))
        code, out, err = self.run_pass(data)
        self.assertEqual(0, code, err)
        m = self.measurement()
        self.assertEqual("EOF", m["stop_reason"])
        self.assertTrue(m["eof_reached"])
        self.assertEqual({"performed": True, "result": "PASSED"}, {k: m["gzip_whole_stream_check"][k] for k in ("performed", "result")})
        self.assertEqual(rs.LABEL_WHOLE, m["counts"]["scope"])
        self.assertEqual(54, m["counts"]["completed_top_level_records"])
        bundle = (self.ws.pass_dir / rs.BUNDLE_NAME).read_bytes()
        for entry in self.index()["records"]:
            raw = bundle[entry["bundle_offset"]:entry["bundle_offset"] + entry["bytes"]]
            self.assertEqual(data[entry["dump_offset"]:entry["dump_offset"] + entry["bytes"]], raw)
            self.assertEqual(hashlib.sha256(raw).hexdigest(), entry["sha256"])
        self.assertIn(b"M&ouml;ller", bundle)  # no entity expansion
        self.assertEqual(hashlib.sha256(bundle).hexdigest(), m["sample"]["bundle_sha256"])

    def test_the_extract_is_byte_for_byte_and_wrapped_for_j01(self):
        data = document(fx.mixed_records(3))
        self.assertEqual(0, self.run_pass(data)[0])
        extract = (self.ws.pass_dir / rs.EXTRACT_NAME).read_bytes()
        prefix = b'<?xml version="1.0" encoding="ISO-8859-1"?>\n<!DOCTYPE dblp [\n' + self.ws.declarations.read_bytes() + b"]>\n<dblp>\n"
        self.assertTrue(extract.startswith(prefix))
        self.assertTrue(extract.endswith(b"</dblp>\n"))
        found, _ = rs.scan_document(extract, doctype_mode="internal", declarations=None)
        body = data[data.index(b"<dblp>\n") + 7:]
        for record, raw in found:
            self.assertIn(raw, body)
        tags = [record.tag for record, _ in found]
        self.assertNotIn("www", tags)
        self.assertEqual(3 * 8, len(found))
        self.assertEqual(hashlib.sha256(extract).hexdigest(), self.measurement()["extract"]["sha256"])

    def test_authored_editor_only_and_neither_counts(self):
        records = [
            rec("article", "a/1", authors=("A",)),
            rec("article", "a/2", editors=("E",)),
            rec("article", "a/3"),
            rec("proceedings", "p/1", editors=("E",), authors=("A",)),
        ]
        self.assertEqual(0, self.run_pass(document(records))[0])
        by_tag = self.measurement()["counts"]["by_tag"]
        self.assertEqual({"records": 3, "authored": 1, "editor_only": 1, "neither": 1}, by_tag["article"])
        self.assertEqual({"records": 1, "authored": 1, "editor_only": 0, "neither": 0}, by_tag["proceedings"])

    def test_the_authored_article_with_journal_counter(self):
        records = [
            rec("article", "a/1", authors=("A",), journal="J"),
            rec("article", "a/2", editors=("E",), journal="J"),
            rec("article", "a/3", authors=("A",)),
            rec("inproceedings", "i/1", authors=("A",), journal="J"),
            rec("article", "a/4", authors=("<author orcid=\"0000-0002-0000-0000\">B</author>",), journal="K"),
        ]
        code, out, _ = self.run_pass(document(records))
        self.assertEqual(0, code)
        self.assertEqual(2, self.measurement()["counts"]["authored_article_with_journal"])
        self.assertIn("authored article records with a journal (bytes read): 2", out)

    def test_empty_elements_and_gt_in_attribute_values_are_bounded_exactly(self):
        records = ['<www key="w/1" note="a>b/>c"/>', rec("article", "a/1", authors=("A",)), "<www key='w/2'/>"]
        data = document(records)
        self.assertEqual(0, self.run_pass(data)[0])
        raws = [data[e["dump_offset"]:e["dump_offset"] + e["bytes"]] for e in self.index()["records"]]
        self.assertIn(b'<www key="w/1" note="a>b/>c"/>', raws)
        self.assertIn(b"<www key='w/2'/>", raws)

    def test_reading_in_tiny_chunks_gives_identical_outputs(self):
        data = document(fx.mixed_records(4))
        self.assertEqual(0, self.run_pass(data)[0])
        other = self.ws.root / "other"
        policy = fx.pass_policy(bounds={"read_chunk_bytes": 7})
        self.assertEqual(0, self.run_pass(data, policy, output_dir=other)[0])
        for name in (rs.BUNDLE_NAME, rs.INDEX_NAME, rs.EXTRACT_NAME):
            self.assertEqual((self.ws.pass_dir / name).read_bytes(), (other / name).read_bytes(), name)


class BoundedStops(Base):
    def test_the_decompressed_bound_is_a_bounded_partial_stop(self):
        data = document(fx.mixed_records(6))
        limit = len(data) // 2
        code, _, err = self.run_pass(data, fx.pass_policy(bounds={"max_decompressed_bytes": limit, "read_chunk_bytes": 1000}))
        self.assertEqual(0, code, err)
        m = self.measurement()
        self.assertEqual("DECOMPRESSED_BYTES_LIMIT", m["stop_reason"])
        self.assertEqual("BOUNDED", m["stop_kind"])
        self.assertFalse(m["eof_reached"])
        self.assertEqual(rs.LABEL_PARTIAL, m["counts"]["scope"])
        self.assertEqual({"performed": False, "result": "NOT_PERFORMED_EOF_NOT_REACHED"}, {k: m["gzip_whole_stream_check"][k] for k in ("performed", "result")})
        self.assertLessEqual(m["bytes"]["decompressed_delivered_to_parser"], limit)
        complete = data[:limit].count(b"</") - data[:limit].count(b"</author>") - data[:limit].count(b"</title>")
        self.assertLess(m["counts"]["completed_top_level_records"], 54)
        self.assertGreater(m["counts"]["completed_top_level_records"], 0)
        self.assertGreater(complete, 0)
        for name in OUTPUTS:
            self.assertTrue((self.ws.pass_dir / name).exists(), name)
        self.assertEqual("NOT_FOUND_IN_BYTES_READ (not evidence of absence)", m["shapes"]["title_markup_tt"]["status"])

    def test_the_compressed_bound_is_a_bounded_partial_stop(self):
        rng = random.Random(7)
        records = [rec("article", f"a/{i}", authors=("".join(rng.choice("abcdefghij") for _ in range(400)),)) for i in range(80)]
        data = document(records)
        gz_size = len(gzip.compress(data, mtime=0))
        code, _, err = self.run_pass(data, fx.pass_policy(bounds={"max_compressed_bytes": gz_size // 3}))
        self.assertEqual(0, code, err)
        m = self.measurement()
        self.assertEqual("COMPRESSED_BYTES_LIMIT", m["stop_reason"])
        self.assertFalse(m["eof_reached"])
        self.assertEqual(rs.LABEL_PARTIAL, m["counts"]["scope"])
        self.assertLessEqual(m["bytes"]["compressed_delivered_by_wrapped_reads"], gz_size // 3)

    def test_a_compressed_bound_equal_to_the_whole_file_ends_at_eof(self):
        data = document(fx.mixed_records(2))
        gz_size = len(gzip.compress(data, mtime=0))
        code, _, err = self.run_pass(data, fx.pass_policy(bounds={"max_compressed_bytes": gz_size}))
        self.assertEqual(0, code, err)
        self.assertEqual("EOF", self.measurement()["stop_reason"])
        self.assertEqual("PASSED", self.measurement()["gzip_whole_stream_check"]["result"])

    def test_an_incomplete_trailing_record_is_not_counted_or_retained(self):
        data = document([rec("article", "a/1", authors=("A",)), rec("article", "a/2", authors=("B",))])
        cut = data.index(b"a/2") + 10
        code, _, _ = self.run_pass(data, fx.pass_policy(bounds={"max_decompressed_bytes": cut, "read_chunk_bytes": 5}))
        self.assertEqual(0, code)
        self.assertEqual(1, self.measurement()["counts"]["completed_top_level_records"])
        self.assertEqual(["a/1"], [e["key"] for e in self.index()["records"]])


class Failures(Base):
    def test_wall_clock_is_a_failure_that_publishes_nothing(self):
        code, _, err = self.run_pass(document(fx.mixed_records(3)), fx.pass_policy(bounds={"wall_clock_seconds": 5}), clock=FakeClock(step=1.0))
        record = self.assert_failed_and_published_nothing(code, "WALL_CLOCK_ABORT")
        self.assertIn("no sample bundle and no extract", err)
        self.assertIn("counts", record)

    def test_the_wall_clock_also_covers_the_commit(self):
        clock = FakeClock()
        real_stage = rs.Publication.stage

        def stage(publication, name, chunks):
            result = real_stage(publication, name, chunks)
            if name == rs.MEASUREMENT_NAME:
                clock.now += 10_000
            return result

        with mock.patch.object(rs.Publication, "stage", stage):
            code, _, _ = self.run_pass(document(fx.mixed_records(2)), clock=clock)
        self.assert_failed_and_published_nothing(code, "WALL_CLOCK_ABORT")

    def test_memory_failure_publishes_nothing(self):
        with mock.patch.object(rs.PassSink, "__call__", side_effect=MemoryError):
            code, _, _ = self.run_pass(document(fx.mixed_records(2)))
        self.assert_failed_and_published_nothing(code, "MEMORY_ABORT")

    def test_memory_failure_during_publication_publishes_nothing(self):
        with mock.patch.object(rs, "extract_records", side_effect=MemoryError):
            code, _, _ = self.run_pass(document(fx.mixed_records(2)))
        self.assert_failed_and_published_nothing(code, "MEMORY_ABORT")

    def test_parse_error_is_a_failure(self):
        bad = (fx.HEADER + '<article key="a"><author>A</author></dblp>\n').encode()
        self.assert_failed_and_published_nothing(self.run_pass(bad)[0], "PARSE_ERROR")

    def test_an_unclosed_root_at_eof_is_a_failure(self):
        bad = (fx.HEADER + rec("article", "a/1", authors=("A",))).encode()
        self.assert_failed_and_published_nothing(self.run_pass(bad)[0], "PARSE_ERROR")

    def test_an_undeclared_entity_is_a_failure(self):
        bad = document([rec("article", "a/1", authors=("J&notdeclared;",))])
        self.assert_failed_and_published_nothing(self.run_pass(bad)[0], "PARSE_ERROR")

    def test_a_truncated_gzip_is_a_decode_failure(self):
        compressed = gzip.compress(document(fx.mixed_records(3)), mtime=0)
        path = self.ws.root / "cut.gz"
        path.write_bytes(compressed[: len(compressed) - 20])
        self.assert_failed_and_published_nothing(self.ws.run_pass(b"", gz_path=path)[0], "DECODE_ERROR")

    def test_a_crc_mismatch_is_a_decode_failure_with_the_gzip_check_failed(self):
        compressed = bytearray(gzip.compress(document(fx.mixed_records(3)), mtime=0))
        compressed[-8] ^= 0xFF  # the CRC-32 field of the trailer
        path = self.ws.root / "crc.gz"
        path.write_bytes(bytes(compressed))
        record = self.assert_failed_and_published_nothing(self.ws.run_pass(b"", gz_path=path)[0], "DECODE_ERROR")
        self.assertEqual("MEMBER_CHECK_FAILED", record["gzip_whole_stream_check"]["result"])
        self.assertFalse(record["gzip_whole_stream_check"]["performed"])
        self.assertFalse(record["eof_reached"])

    def test_a_non_final_member_crc_failure_is_member_check_failed_and_not_performed(self):
        data = document(fx.mixed_records(3))
        half = data.index(b"\n", len(data) // 2) + 1
        first = bytearray(gzip.compress(data[:half], mtime=0))
        first[-8] ^= 0xFF  # CRC-32 of the first member only
        path = self.ws.root / "multi.gz"
        path.write_bytes(bytes(first) + gzip.compress(data[half:], mtime=0))
        record = self.assert_failed_and_published_nothing(self.ws.run_pass(b"", gz_path=path)[0], "DECODE_ERROR")
        check = record["gzip_whole_stream_check"]
        self.assertEqual(("MEMBER_CHECK_FAILED", False), (check["result"], check["performed"]))
        self.assertFalse(record["eof_reached"])

    def test_valid_multi_member_gzip_reaches_eof_and_the_check_is_performed(self):
        data = document(fx.mixed_records(3))
        half = data.index(b"\n", len(data) // 2) + 1
        path = self.ws.root / "multi-ok.gz"
        path.write_bytes(gzip.compress(data[:half], mtime=0) + gzip.compress(data[half:], mtime=0))
        self.assertEqual(0, self.ws.run_pass(b"", gz_path=path)[0])
        check = self.measurement()["gzip_whole_stream_check"]
        self.assertEqual(("PASSED", True), (check["result"], check["performed"]))

    def test_an_input_hash_mismatch_is_a_recorded_input_failure(self):
        policy = fx.pass_policy(source={"sha256_recorded_in_manifest": "0" * 64})
        with mock.patch.object(rs.RecordScanner, "feed", side_effect=AssertionError("parsed")):  # parsing would be INTERNAL_ERROR
            code, _, _ = self.run_pass(document(fx.mixed_records(1)), policy)
        record = self.assert_failed_and_published_nothing(code, "INPUT_REFUSED")
        self.assertFalse(record["dump_sha256"]["matched"])
        self.assertEqual(0, record["bytes"]["decompressed_delivered_to_parser"])

    def test_an_input_size_mismatch_is_a_recorded_input_failure(self):
        policy = fx.pass_policy(source={"byte_size_recorded_in_manifest": 1})
        self.assert_failed_and_published_nothing(self.run_pass(document(fx.mixed_records(1)), policy)[0], "INPUT_REFUSED")

    def test_a_matching_manifest_hash_is_recorded(self):
        data = document(fx.mixed_records(1))
        good = hashlib.sha256(gzip.compress(data, mtime=0)).hexdigest()
        code, _, err = self.run_pass(data, fx.pass_policy(source={"sha256_recorded_in_manifest": good}))
        self.assertEqual(0, code, err)
        m = self.measurement()
        self.assertTrue(m["dump_sha256"]["matched"])
        self.assertEqual(good, m["dump_sha256"]["observed"])

    def test_external_and_internal_doctype_tricks_are_rejected(self):
        cases = (
            '<?xml version="1.0"?>\n<!DOCTYPE dblp SYSTEM "http://evil.invalid/dblp.dtd">\n<dblp>\n',
            '<?xml version="1.0"?>\n<!DOCTYPE dblp SYSTEM "dblp.dtd" [<!ENTITY x SYSTEM "file:///etc/passwd">]>\n<dblp>\n',
            '<?xml version="1.0"?>\n<!DOCTYPE dblp PUBLIC "-//x//y" "dblp.dtd">\n<dblp>\n',
            '<?xml version="1.0"?>\n<!DOCTYPE other SYSTEM "dblp.dtd">\n<dblp>\n',
        )
        for index, header in enumerate(cases):
            with self.subTest(header=header):
                out_dir = self.ws.root / f"o{index}"
                with mock.patch("socket.socket.connect", side_effect=AssertionError("network")):
                    code, _, _ = self.run_pass(document([rec("article", "a/1")], header=header), output_dir=out_dir)
                self.assert_failed_and_published_nothing(code, "EXTERNAL_RESOURCE_REJECTED", out_dir)

    def test_an_output_failure_rolls_back_every_published_file(self):
        calls = {"n": 0}
        real_link = os.link

        def link(src, dst, *args, **kwargs):
            calls["n"] += 1
            if calls["n"] == 3:
                raise OSError("disk full")
            return real_link(src, dst, *args, **kwargs)

        with mock.patch.object(rs.os, "link", link):
            code, _, _ = self.run_pass(document(fx.mixed_records(2)))
        record = self.assert_failed_and_published_nothing(code, "INTERNAL_ERROR")
        self.assertIn("disk full", record["stop_detail"])


class Refusals(Base):
    def test_an_existing_result_refuses_before_the_dump_is_opened(self):
        self.ws.pass_dir.mkdir(parents=True)
        (self.ws.pass_dir / rs.FAILURE_NAME).write_text("{}")
        with mock.patch.object(rs, "run_stream", side_effect=AssertionError("opened")):
            code, _, err = self.run_pass(document(fx.mixed_records(1)))
        self.assertEqual(rs.EXIT_REFUSED, code)
        self.assertIn("not repeated", err)

    def test_output_inside_the_acquisition_cache_is_refused(self):
        out_dir = self.ws.root / "datasets" / "cache" / "dblp" / "derived"
        with mock.patch.object(rs, "run_stream", side_effect=AssertionError("opened")):
            code, _, err = self.run_pass(document(fx.mixed_records(1)), output_dir=out_dir)
        self.assertEqual(rs.EXIT_REFUSED, code)
        self.assertIn("acquisition cache", err)
        self.assertFalse(out_dir.exists())

    def test_invalid_declarations_refuse_before_the_dump_is_opened(self):
        bad = (
            ('<!ENTITY % pe "x">\n', "PARAMETER_ENTITY"),
            ('<!ENTITY e SYSTEM "x">\n', "EXTERNAL_ENTITY"),
            ('<!ENTITY e "a<b">\n', "MARKUP_IN_VALUE"),
            ("<!ELEMENT dblp ANY>\n", "MALFORMED_DECLARATION"),
        )
        for text, reason in bad:
            with self.subTest(reason=reason):
                header = f"<!-- Source DTD SHA-256: {fx.SYNTH_DTD_SHA}; -->\n"
                self.ws.declarations.write_text(header + text, encoding="ascii")
                with mock.patch.object(rs, "run_stream", side_effect=AssertionError("opened")):
                    code, _, err = self.run_pass(document(fx.mixed_records(1)))
                self.assertEqual(rs.EXIT_REFUSED, code)
                self.assertIn(reason, err)

    def test_excluded_general_entities_refuse_before_the_dump_is_opened(self):
        cases = (
            (b'<!ENTITY mk "a&#60;b">\n', "MARKUP_IN_VALUE=1"),
            (b'<!ENTITY long "abcdefghijklmnopq">\n', "VALUE_TOO_LONG=1"),
            (b'<!ENTITY ext SYSTEM "x.ent">\n', "EXTERNAL_ENTITY=1"),
            (b'<!ENTITY nest "&#38;eacute;">\n', "NESTED_REFERENCE=1"),
            (b'<!ENTITY empty "">\n', "EMPTY_VALUE=1"),
        )
        for extra, expected in cases:
            with self.subTest(expected=expected):
                dtd = fx.SYNTH_DTD + extra
                self.ws.declarations.write_bytes(fx.declarations_bytes(dtd))
                policy = fx.pass_policy(declarations={"dtd_sha256": hashlib.sha256(dtd).hexdigest()})
                with mock.patch.object(rs, "run_stream", side_effect=AssertionError("opened")):
                    code, _, err = self.run_pass(document(fx.mixed_records(1)), policy)
                self.assertEqual(rs.EXIT_REFUSED, code)
                self.assertIn(expected, err)
                self.assertIn("the dump is not opened", err)
                self.assertFalse((self.ws.pass_dir / rs.ATTEMPT_NAME).exists())

    def test_parameter_and_predefined_exclusions_are_allowed(self):
        text = self.ws.declarations.read_text(encoding="ascii")
        self.assertIn("PARAMETER_ENTITY=1", text)
        self.assertEqual(0, self.run_pass(document(fx.mixed_records(1)))[0])
        counts = rs.declarations_exclusions(text.replace("PREDEFINED_NAME=0", "PREDEFINED_NAME=2"))
        self.assertEqual(2, counts["PREDEFINED_NAME"])

    def test_missing_or_malformed_exclusion_counts_are_refused(self):
        good = self.ws.declarations.read_text(encoding="ascii")
        for bad in (
            "\n".join(line for line in good.splitlines() if "Excluded by reason" not in line) + "\n",
            good.replace("EMPTY_VALUE=0, ", ""),
            good.replace("EMPTY_VALUE=0", "EMPTY_VALUE=x"),
        ):
            with self.subTest():
                self.ws.declarations.write_text(bad, encoding="ascii")
                with mock.patch.object(rs, "run_stream", side_effect=AssertionError("opened")):
                    code, _, err = self.run_pass(document(fx.mixed_records(1)))
                self.assertEqual(rs.EXIT_REFUSED, code, err)
                self.assertIn("excluded-by-reason", err.replace("exclusion reason", "excluded-by-reason"))
                self.assertFalse((self.ws.pass_dir / rs.ATTEMPT_NAME).exists())

    def test_a_non_lp64_host_is_refused_before_the_dump_is_opened(self):
        with mock.patch.object(rs, "native_long_bytes", return_value=4), mock.patch.object(rs, "run_stream", side_effect=AssertionError("opened")):
            code, _, err = self.run_pass(document(fx.mixed_records(1)))
        self.assertEqual(rs.EXIT_REFUSED, code)
        self.assertIn("LP64", err)
        self.assertFalse((self.ws.pass_dir / rs.ATTEMPT_NAME).exists())

    def test_the_native_long_check_equals_the_array_module_c_long_on_this_host(self):
        # The array module's 'l' item is a C long too, measured independently of struct. ctypes, the earlier oracle,
        # is not loaded under the runtime egress guard (work order 5A-DSE-A2-R3).
        self.assertEqual(array.array("l").itemsize, rs.native_long_bytes())

    def test_an_attempt_marker_without_a_result_blocks_a_second_run(self):
        self.ws.pass_dir.mkdir(parents=True)
        (self.ws.pass_dir / rs.ATTEMPT_NAME).write_text("{}")
        with mock.patch.object(rs, "run_stream", side_effect=AssertionError("opened")):
            code, _, err = self.run_pass(document(fx.mixed_records(1)))
        self.assertEqual(rs.EXIT_REFUSED, code)
        self.assertIn(rs.ATTEMPT_NAME, err)
        self.assertEqual(["{}"], [(self.ws.pass_dir / rs.ATTEMPT_NAME).read_text()])

    def test_the_attempt_marker_is_written_last_before_the_open_and_recorded(self):
        seen = {}
        real = rs.run_stream

        def stream(*args, **kwargs):
            seen["marker_before_open"] = (self.ws.pass_dir / rs.ATTEMPT_NAME).exists()
            return real(*args, **kwargs)

        with mock.patch.object(rs, "run_stream", stream):
            self.assertEqual(0, self.run_pass(document(fx.mixed_records(1)))[0])
        self.assertTrue(seen["marker_before_open"])
        marker = self.ws.pass_dir / rs.ATTEMPT_NAME
        m = self.measurement()
        self.assertEqual(rs.ATTEMPT_NAME, m["attempt_marker"]["path"])
        self.assertEqual(hashlib.sha256(marker.read_bytes()).hexdigest(), m["attempt_marker"]["sha256"])
        code, _, err = self.run_pass(document(fx.mixed_records(1)))
        self.assertEqual(rs.EXIT_REFUSED, code)

    def test_declarations_naming_another_dtd_are_refused(self):
        policy = fx.pass_policy(declarations={"dtd_sha256": "f" * 64})
        with mock.patch.object(rs, "run_stream", side_effect=AssertionError("opened")):
            code, _, err = self.run_pass(document(fx.mixed_records(1)), policy)
        self.assertEqual(rs.EXIT_REFUSED, code)
        self.assertIn("DTD sha256", err)

    def test_the_limiter_runs_before_the_dump_is_opened(self):
        order = []
        real = rs.run_stream
        with mock.patch.object(rs, "run_stream", lambda *a, **k: (order.append("stream"), real(*a, **k))[1]):
            rs.run_pass(
                fx.pass_policy(), repo_root=self.ws.root, gz_path=self.ws.dump(document(fx.mixed_records(1))),
                declarations_path=self.ws.declarations, output_dir=self.ws.pass_dir, clock=FakeClock(),
                limiter=lambda n: order.append(("limit", n)), check_policy_file=False, out=io.StringIO(), err=io.StringIO(),
            )
        self.assertEqual([("limit", 512 * 1024 * 1024), "stream"], order)


class FitRuleAndQuotas(Base):
    def sized(self, tag, key, size):
        base = rec(tag, key, authors=("A",), title="")
        pad = size - len(base.encode())
        return rec(tag, key, authors=("A",), title="x" * pad)

    def test_the_fixed_share_closes_only_the_type_whose_record_does_not_fit(self):
        records = [
            self.sized("article", "a/1", 100),
            self.sized("inproceedings", "i/1", 100),
            self.sized("article", "a/2", 100),
            self.sized("article", "a/3", 150),  # 101 + 101 + 151 > 300: closes article
            self.sized("article", "a/4", 50),  # would fit, but article is closed
            self.sized("inproceedings", "i/2", 150),  # inproceedings continues: 101 + 151 <= 300
        ]
        policy = fx.pass_policy(extract={"share_bytes": 300})
        self.assertEqual(0, self.run_pass(document(records), policy)[0])
        per_type = self.measurement()["extract"]["per_type"]
        self.assertEqual("CLOSED_BY_FIT", per_type["article"]["status"])
        self.assertEqual(2, per_type["article"]["records"])
        self.assertEqual(202, per_type["article"]["share_used_bytes"])
        self.assertEqual(1, per_type["article"]["skipped_after_close"])
        self.assertEqual({"dump_offset": document(records).index(b'<article key="a/3"'), "record_bytes": 150, "share_used_bytes": 202, "records_before_close": 2, "key": "a/3"}, per_type["article"]["closed_by"])
        self.assertEqual("OPEN", per_type["inproceedings"]["status"])
        self.assertEqual(2, per_type["inproceedings"]["records"])
        found, _ = rs.scan_document((self.ws.pass_dir / rs.EXTRACT_NAME).read_bytes(), doctype_mode="internal", declarations=None)
        self.assertEqual(["a/1", "i/1", "a/2", "i/2"], [r.key for r, _ in found])  # stream order

    def test_k_max_fills_a_type_and_counts_the_rest(self):
        records = [rec("book", f"b/{i}", authors=("A",)) for i in range(5)]
        self.assertEqual(0, self.run_pass(document(records), fx.pass_policy(extract={"k_max": 2}))[0])
        book = self.measurement()["extract"]["per_type"]["book"]
        self.assertEqual(("FULL_K_MAX", 2, 3, 0), (book["status"], book["records"], book["skipped_after_k_max"], book["skipped_after_close"]))

    def test_the_fit_rule_is_deterministic_across_runs(self):
        rng = random.Random(3)
        records = [self.sized(rng.choice(rs.QUOTA_TYPES), f"k/{i}", rng.randint(60, 140)) for i in range(60)]
        policy = fx.pass_policy(extract={"share_bytes": 700})
        data = document(records)
        self.assertEqual(0, self.run_pass(data, policy)[0])
        other = self.ws.root / "again"
        self.assertEqual(0, self.run_pass(data, policy, output_dir=other)[0])
        self.assertEqual((self.ws.pass_dir / rs.EXTRACT_NAME).read_bytes(), (other / rs.EXTRACT_NAME).read_bytes())
        for per in self.measurement()["extract"]["per_type"].values():
            self.assertLessEqual(per["share_used_bytes"], 700)

    def test_an_oversize_record_is_never_retained_and_closes_its_type(self):
        big = rec("article", "a/big", authors=("A",), title="y" * 5000)
        records = [rec("article", "a/1", authors=("A",)), big, rec("article", "a/2", authors=("A",))]
        policy = fx.pass_policy(bounds={"max_buffered_record_bytes": 1000, "oversize_tail_keep_bytes": 200, "read_chunk_bytes": 256})
        self.assertEqual(0, self.run_pass(document(records), policy)[0])
        m = self.measurement()
        self.assertEqual(1, m["counts"]["records_over_buffer_bound"])
        self.assertEqual("CLOSED_BY_FIT", m["extract"]["per_type"]["article"]["status"])
        self.assertEqual(1, m["extract"]["per_type"]["article"]["records"])
        self.assertNotIn("a/big", [e["key"] for e in self.index()["records"]])

    def test_the_extract_cap_is_an_output_failure(self):
        policy = fx.pass_policy(extract={"max_extract_bytes": 2000})
        self.assert_failed_and_published_nothing(self.run_pass(document(fx.mixed_records(4)), policy)[0], "OUTPUT_LIMIT")

    def test_the_bundle_cap_is_an_output_failure(self):
        policy = fx.pass_policy(sample={"max_bundle_bytes": 3000})
        self.assert_failed_and_published_nothing(self.run_pass(document(fx.mixed_records(4)), policy)[0], "OUTPUT_LIMIT")


class Sample(Base):
    def test_five_per_type_first_in_stream_order(self):
        records = [rec("inproceedings", f"i/{i}", authors=("A",)) for i in range(9)]
        self.assertEqual(0, self.run_pass(document(records))[0])
        keys = [e["key"] for e in self.index()["records"] if "type:inproceedings" in e["reasons"]]
        self.assertEqual([f"i/{i}" for i in range(5)], keys)
        self.assertEqual(rs.LABEL_SAMPLE, self.index()["label"])

    def test_a_record_fills_its_type_slot_and_every_open_shape_slot(self):
        records = [rec("article", f"a/{i}", authors=("A",), journal="J") for i in range(8)]
        self.assertEqual(0, self.run_pass(document(records), fx.pass_policy(sample={"per_shape_quota": 2}))[0])
        reasons = [e["reasons"] for e in self.index()["records"]]
        self.assertEqual(["type:article", "shape:journal", "shape:authored_article_with_journal"], reasons[0])
        self.assertEqual(["type:article"], reasons[2])
        self.assertEqual(5, len(reasons))

    def test_an_authored_article_with_a_journal_is_kept_after_authorless_articles(self):
        records = [rec("article", f"a/{i}", editors=("E",), journal="J") for i in range(7)]
        records += [rec("incollection", f"c/{i}", authors=("A",), journal="J") for i in range(3)]
        records.append(rec("article", "a/authored", authors=("A",), journal="J"))
        self.assertEqual(0, self.run_pass(document(records))[0])
        entries = {e["key"]: e for e in self.index()["records"]}
        self.assertIn("a/authored", entries)
        self.assertEqual(["shape:authored_article_with_journal"], entries["a/authored"]["reasons"])
        m = self.measurement()
        self.assertEqual(1, m["sample"]["authored_article_with_journal"])
        self.assertEqual(1, m["counts"]["authored_article_with_journal"])
        self.assertEqual(1, m["counts"]["shape_records"]["authored_article_with_journal"])

    def test_a_too_large_record_is_skipped_and_its_slot_stays_open(self):
        records = [rec("book", "b/1", authors=("A",), title="z" * 400), rec("book", "b/2", authors=("A",))]
        self.assertEqual(0, self.run_pass(document(records), fx.pass_policy(sample={"max_record_bytes": 200}))[0])
        self.assertEqual(["b/2"], [e["key"] for e in self.index()["records"]])
        self.assertEqual(1, self.measurement()["sample"]["skipped"]["RECORD_TOO_LARGE"])

    def test_the_record_budget_skips_and_counts(self):
        records = [rec("book", f"b/{i}", authors=("A",)) for i in range(5)]
        size = len(rec("book", "b/0", authors=("A",)).encode()) + 1
        self.assertEqual(0, self.run_pass(document(records), fx.pass_policy(sample={"record_bytes_budget": 2 * size}))[0])
        self.assertEqual(2, len(self.index()["records"]))
        self.assertEqual(3, self.measurement()["sample"]["skipped"]["BUNDLE_BUDGET"])

    def test_every_targeted_shape_is_detected(self):
        records = [
            rec("article", "a/1", authors=("J&eacute;r&ocirc;me".replace("&ocirc;", "&ouml;"),)),
            rec("article", "a/2", title="<title>A <i>b</i> c</title>"),
            rec("article", "a/3", title="<title>H<sub>2</sub>O</title>"),
            rec("article", "a/4", title="<title>x<sup>2</sup></title>"),
            rec("article", "a/5", title="<title><tt>code</tt></title>"),
            rec("article", "a/6", title="<title>two\nlines</title>"),
            rec("article", "a/7", authors=("Wei Wang 0001",)),
            rec("article", "a/8", authors=('<author orcid="0000-0002-1825-0097">O</author>',)),
            rec("article", "a/9", ee=("u1", "u2")),
            rec("article", "a/10", ee=('<ee type="oa">u</ee>',)),
            rec("incollection", "c/1", extra="<crossref>x</crossref>"),
            rec("article", "a/11", journal="J"),
            rec("article", "a/12", authors=("Au Thor",), journal="J"),
            rec("www", "w/1", extra="<rel>r</rel>"),
            rec("www", "w/2", attrs=' cdate="2020-01-01"'),
            rec("proceedings", "p/1", editors=("E",)),
        ]
        self.assertEqual(0, self.run_pass(document(records))[0])
        shapes = self.measurement()["shapes"]
        for shape in rs.SHAPE_IDS:
            self.assertEqual("FOUND", shapes[shape]["status"], shape)
            self.assertGreaterEqual(shapes[shape]["in_sample"], 1, shape)
        self.assertEqual(2, shapes["several_ee_or_ee_type_attribute"]["records_in_bytes_read"])

    def test_shape_rules_do_not_fire_on_lookalikes(self):
        records = [
            rec("article", "a/1", authors=("A &amp; B",), title="<title>&#233; &lt;i&gt; one line</title>"),
            rec("article", "a/2", authors=("Name 10001", "Name 2001x", "Name0001")),
            rec("article", "a/3", extra="<note><i>x</i></note>", attrs=' release="x"'),
            rec("article", "a/4", title="<title attr=\"a\nb\">one</title>"),
            rec("article", "a/5", editors=("E",), journal="J"),  # a journal but no direct author
            rec("article", "a/6", authors=("A",), extra="<booktitle>B</booktitle>"),  # authored, no journal
            rec("inproceedings", "i/1", authors=("A",), journal="J"),  # authored non-article with a journal
            rec("article", "a/7", extra="<ref><author>Nested</author></ref>", journal="J"),  # author not a direct child
        ]
        self.assertEqual(0, self.run_pass(document(records))[0])
        shape_records = self.measurement()["counts"]["shape_records"]
        self.assertEqual(0, self.measurement()["counts"]["authored_article_with_journal"])
        for shape in ("entity_reference", "homonym_number_name", "title_markup_i", "multiline_title", "rel", "cdate", "several_ee_or_ee_type_attribute", "authored_article_with_journal"):
            self.assertEqual(0, shape_records[shape], shape)


class ShippedPolicy(unittest.TestCase):
    def test_the_policy_file_equals_the_constants(self):
        self.assertEqual(rs.POLICY, json.loads((support.REPO_ROOT / rs.POLICY_RELATIVE_PATH).read_bytes()))

    def test_the_h1_bounds_and_quotas(self):
        p = rs.POLICY
        self.assertTrue(p["bounds"]["whole_compressed_file"])
        self.assertEqual(1107081001, p["bounds"]["max_compressed_bytes"])
        self.assertEqual(12 * 1024 ** 3, p["bounds"]["max_decompressed_bytes"])
        self.assertEqual(1800, p["bounds"]["wall_clock_seconds"])
        self.assertEqual(512 * 1024 ** 2, p["bounds"]["address_space_bytes"])
        self.assertEqual(["COMPRESSED_BYTES_LIMIT", "DECOMPRESSED_BYTES_LIMIT", "EOF"], p["stopping_rule"]["bounded_stops"])
        self.assertIn("WALL_CLOCK_ABORT", p["stopping_rule"]["failure_stops"])
        self.assertIn("MEMORY_ABORT", p["stopping_rule"]["failure_stops"])
        self.assertEqual(2621440, p["sample"]["max_bundle_bytes"])
        self.assertEqual(5, p["sample"]["per_type_quota"])
        self.assertEqual(["article", "inproceedings", "proceedings", "book", "incollection", "phdthesis", "mastersthesis", "www", "data", "person"], p["sample"]["types"])
        self.assertEqual(10000, p["extract"]["k_max"])
        self.assertEqual(12 * 1024 ** 2, p["extract"]["share_bytes"])
        self.assertEqual(96 * 1024 ** 2, p["extract"]["max_extract_bytes"])
        self.assertEqual(8 * p["extract"]["share_bytes"], p["extract"]["max_extract_bytes"])
        self.assertEqual(["article", "inproceedings", "proceedings", "book", "incollection", "phdthesis", "mastersthesis", "data"], p["extract"]["quota_types"])
        self.assertEqual(["data"], p["extract"]["provisional_types"])
        self.assertEqual(30 * 1024 ** 2, p["recut"]["max_output_bytes"])
        self.assertEqual(["article", "inproceedings", "proceedings", "book", "incollection", "phdthesis", "mastersthesis"], p["recut"]["default_types"])
        self.assertEqual((40, 128 * 1024, 64 * 1024), (p["subset_export"]["max_records"], p["subset_export"]["max_total_bytes"], p["subset_export"]["max_part_bytes"]))
        self.assertEqual(8, p["bounds"]["native_long_bytes_required"])
        self.assertEqual(["PARAMETER_ENTITY", "PREDEFINED_NAME"], p["declarations"]["allowed_exclusion_reasons"])
        self.assertIn(rs.ATTEMPT_NAME, p["outputs"]["files"])
        self.assertIn({"id": "authored_article_with_journal", "rule": rs.AUTHORED_ARTICLE_JOURNAL_RULE}, p["sample"]["targeted_shapes"])

    def test_the_source_identity_equals_the_manifest_record(self):
        artifacts = support.real_manifest()["datasets"]["dblp"]["locally_acquired_artifacts"]
        gz = next(a for a in artifacts if a["artifact_id"] == "dblp-gzip")
        self.assertEqual(gz["file_sha256"], rs.POLICY["source"]["sha256_recorded_in_manifest"])
        self.assertEqual(gz["byte_size"], rs.POLICY["source"]["byte_size_recorded_in_manifest"])
        self.assertEqual(gz["byte_size"], rs.POLICY["bounds"]["max_compressed_bytes"])
        self.assertEqual(gz["local_path"], rs.POLICY["source"]["local_path"])
        self.assertEqual(gz["release_id"], rs.POLICY["source"]["release_id"])

    def test_outputs_go_to_the_ignored_derived_cache_and_never_the_acquisition_cache(self):
        self.assertTrue(rs.DEFAULT_OUTPUT_DIR.startswith("datasets/cache/derived/"))
        self.assertEqual("datasets/samples/dblp-raw", rs.SUBSET_DIR)


SMOKE_CHILD = """
import sys, io
from pathlib import Path
sys.path.insert(0, sys.argv[1]); sys.path.insert(0, sys.argv[2])
import dblp_raw_fixtures as fx, scan_dblp_raw_shapes as rs
tmp = Path(sys.argv[3])
ws = fx.Workspace(tmp)
code = rs.main(["--execute-pass", "--input", str(ws.dump(fx.document(fx.mixed_records(300)))), "--declarations", str(ws.declarations),
                "--output-dir", str(tmp / "out")], repo_root=tmp, policy=fx.pass_policy(), check_policy_file=False)
import resource
print("RLIMIT_AS", resource.getrlimit(resource.RLIMIT_AS))
sys.exit(code)
"""


class RealLimiterSmoke(Base):
    def test_the_real_address_space_limit_runs_end_to_end(self):
        result = subprocess.run(
            [sys.executable, "-B", "-c", SMOKE_CHILD, str(support.SCRIPTS_DIR), str(support.TESTS_DIR), str(self.ws.root)],
            capture_output=True, text=True, cwd=self.ws.root, timeout=120, check=False,
        )
        self.assertEqual(0, result.returncode, result.stderr + result.stdout)
        self.assertIn("RLIMIT_AS (536870912, 536870912)", result.stdout)
        m = json.loads((self.ws.root / "out" / rs.MEASUREMENT_NAME).read_text(encoding="utf-8"))
        self.assertEqual("EOF", m["stop_reason"])
        self.assertEqual(2700, m["counts"]["completed_top_level_records"])


class Inert(Base):
    def test_default_invocation_reads_and_writes_nothing(self):
        boom = AssertionError("file access")
        out = io.StringIO()
        with mock.patch("builtins.open", side_effect=boom), mock.patch("io.open", side_effect=boom), mock.patch(
            "os.open", side_effect=boom
        ), mock.patch.object(Path, "mkdir", side_effect=boom), mock.patch.object(rs, "run_stream", side_effect=boom):
            code = rs.main([], out=out)
        self.assertEqual(0, code)
        text = out.getvalue()
        self.assertIn("nothing was read and nothing was written", text)
        self.assertIn("python3 -B datasets/scripts/scan_dblp_raw_shapes.py --execute-pass", text)
        self.assertIn("NOT representative", text)

    def test_the_default_script_run_creates_no_file(self):
        before = sorted(p.name for p in self.ws.root.rglob("*"))
        result = subprocess.run([sys.executable, "-B", str(SCRIPT)], capture_output=True, text=True, cwd=self.ws.root, timeout=60, check=False)
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("DRY RUN", result.stdout)
        self.assertEqual(before, sorted(p.name for p in self.ws.root.rglob("*")))

    def test_path_options_alone_do_nothing(self):
        with mock.patch.object(rs, "run_pass", side_effect=AssertionError("run")):
            self.assertEqual(rs.EXIT_USAGE, rs.main(["--input", "x.gz"], err=io.StringIO()))
            self.assertEqual(rs.EXIT_USAGE, rs.main(["--output-dir", "x"], err=io.StringIO()))

    def test_the_script_writes_only_through_create_exclusive_paths(self):
        source = SCRIPT.read_text(encoding="utf-8")
        tree = ast.parse(source)
        for node in ast.walk(tree):
            if isinstance(node, ast.Call) and isinstance(node.func, ast.Name) and node.func.id == "open":
                for argument in node.args[1:2]:
                    if isinstance(argument, ast.Constant):
                        self.assertNotIn("w", argument.value)
                        self.assertNotIn("a", argument.value)
        self.assertIn("os.O_EXCL", source)
        self.assertNotIn("os.rename", source)
        self.assertNotIn("os.replace", source)


if __name__ == "__main__":
    unittest.main()
