"""Tests for datasets/scripts/sample_dblp_v2.py (policy dblp-prefix-sample-v2) on small SYNTHETIC fixtures.

Nothing here reads datasets/cache (a module-level guard fails any attempt), opens a network connection
(fail-hard mocks), or runs the sampler against the real dump. Small ceilings are injected through test
policies; the shipped constants are asserted separately.
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import ast
import builtins
import copy
import gzip
import hashlib
import io
import json
import os
import random
import struct
import subprocess
import sys
import tempfile
import textwrap
import unittest
from pathlib import Path
from unittest import mock

import dataset_test_support as support

import sample_dblp as v1
import sample_dblp_v2 as sd
from test_sample_dblp import DOI, DTD, HEADER, FakeClock, NoNetwork, RecordingFile, bulk, rec, xml_bytes

REAL_CACHE = support.REPO_ROOT.joinpath("datasets", "cache").resolve()  # used only to FAIL on access
SCRIPT = support.SCRIPTS_DIR / "sample_dblp_v2.py"
V1_SCRIPT_SHA = "5904761bae799d41dae304cedfdd9479c75b23a4c0ee9445d788b496a4e95c16"
V1_POLICY_SHA = "67ffb43e0d3681c0f9ba32de742bd4cfe98a8978db36ef5cb8eb39cd116fcaf8"
_patches = []


def _guard(real):
    def guarded(file, *args, **kwargs):
        if isinstance(file, (str, bytes, os.PathLike)):
            text = os.fsdecode(file)
            if text and Path(text).resolve().is_relative_to(REAL_CACHE):
                raise AssertionError(f"the default suite must not touch the real cache: {text}")
        return real(file, *args, **kwargs)

    return guarded


def setUpModule():
    for target, real in (("builtins.open", builtins.open), ("io.open", io.open), ("os.open", os.open)):
        patcher = mock.patch(target, _guard(real))
        patcher.start()
        _patches.append(patcher)


def tearDownModule():
    for patcher in _patches:
        patcher.stop()


def make_policy(bounds=None, record_bounds=None):
    policy = copy.deepcopy(sd.POLICY)
    policy["source"]["byte_size_recorded_in_manifest"] = None
    policy["dtd"]["sha256_recorded_in_manifest"] = None
    policy["bounds"].update(bounds or {})
    policy["record_bounds"].update(record_bounds or {})
    return policy


def ineligible(count, kind="incollection", prefix=None):
    prefix = prefix or kind
    return [rec(kind, f"{prefix}/{i}", authors=(f"Ine {i}",)) for i in range(count)]


def articles(count, start=0, kind="article", with_doi=True):
    return [
        rec(kind, f"{kind[:3]}/{i}", authors=(f"Author {i} A", f"Author {i} B"), ee=((DOI + str(i),) if with_doi else ()))
        for i in range(start, start + count)
    ]


def sha_of(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


class Base(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.tmp = Path(self._tmp.name)

    def gz(self, data, name="in.xml.gz"):
        path = self.tmp / name
        path.write_bytes(gzip.compress(data, mtime=0))
        return path

    def scan(self, records, policy=None, clock=None, **kwargs):
        path = self.gz(xml_bytes(records))
        return sd.scan_prefix(policy or make_policy(), path, DTD, clock=clock or FakeClock(), **kwargs)

    def run_full(self, records, policy=None, name="out", clock=None, limiter=None, data=None):
        policy = policy or make_policy()
        gz_path = self.gz(data if data is not None else xml_bytes(records))
        dtd = self.tmp / "t.dtd"
        dtd.write_bytes(DTD)
        out_dir = self.tmp / name
        out, err = io.StringIO(), io.StringIO()
        code = sd.run_sampling(
            policy,
            repo_root=self.tmp,
            gz_path=gz_path,
            dtd_path=dtd,
            output_dir=out_dir,
            clock=clock or FakeClock(),
            limiter=limiter or (lambda limit: None),
            check_policy_file=False,
            out=out,
            err=err,
        )
        return code, out_dir, out.getvalue(), err.getvalue()

    def measurement(self, out_dir):
        return json.loads((out_dir / sd.MEASUREMENT_NAME).read_text(encoding="utf-8"))

    def noisy(self, n):
        rng = random.Random(11)
        return [
            rec("incollection", f"n/{i}", authors=(f"Name {rng.getrandbits(64):x}",), title="".join(f"{rng.getrandbits(32):x}" for _ in range(12)))
            for i in range(n)
        ]


class ShippedPolicy(Base):
    def test_the_stopping_rule_numbers_are_the_ordered_values(self):
        b = sd.POLICY["bounds"]
        self.assertEqual(20000, sd.ELIGIBLE_RECORD_LIMIT)
        self.assertEqual(20000, b["max_eligible_records_considered"])
        self.assertNotIn("max_completed_records", b)
        self.assertEqual(64 * 1024 * 1024, b["max_compressed_bytes"])
        self.assertEqual(512 * 1024 * 1024, b["max_decompressed_bytes"])
        self.assertEqual(120, b["wall_clock_seconds"])
        self.assertEqual(512 * 1024 * 1024, b["address_space_bytes"])
        self.assertEqual("dblp-prefix-sample-v2", sd.POLICY["policy_version"])
        self.assertIn("EMPTY_SELECTION", sd.POLICY["supersedes_note"])
        self.assertIn("counted ineligible kinds", sd.POLICY["supersedes_note"])

    def test_everything_but_the_stopping_rule_equals_v1(self):
        for section in ("source", "dtd", "xml", "record_bounds", "selection", "export", "release", "kind"):
            with self.subTest(section=section):
                self.assertEqual(v1.POLICY[section], sd.POLICY[section])
        keep = ("max_selected_records", "max_bundle_bytes", "tracked_subset_max_records", "tracked_subset_max_bytes", "tracked_subset_sidecar_max_bytes", "read_chunk_bytes", "wall_clock_seconds", "address_space_bytes")
        for name in keep:
            self.assertEqual(v1.POLICY["bounds"][name], sd.POLICY["bounds"][name], name)
        self.assertEqual(["article", "inproceedings"], sd.POLICY["selection"]["eligible_kinds"])
        self.assertEqual(50, sd.POLICY["selection"]["per_stratum_quota"])
        self.assertEqual(int(2.5 * 1024 * 1024), sd.POLICY["bounds"]["max_bundle_bytes"])

    def test_stop_reasons_are_classified_as_ordered(self):
        self.assertEqual(("ELIGIBLE_RECORD_LIMIT", "COMPRESSED_BYTES_LIMIT", "DECOMPRESSED_BYTES_LIMIT", "EOF"), sd.BOUNDED_STOPS)
        for reason in ("PARSE_ERROR", "DECODE_ERROR", "WALL_CLOCK_ABORT", "MEMORY_ABORT", "EXTERNAL_RESOURCE_REJECTED", "OUTPUT_LIMIT"):
            self.assertIn(reason, sd.FAILURE_STOPS)
        self.assertFalse(set(sd.BOUNDED_STOPS) & set(sd.FAILURE_STOPS))
        self.assertNotIn("RECORD_LIMIT", sd.BOUNDED_STOPS)

    def test_the_policy_file_is_the_canonical_form_of_the_constants(self):
        text = (support.REPO_ROOT / sd.POLICY_RELATIVE_PATH).read_text(encoding="utf-8")
        self.assertEqual(v1.canonical_json(sd.POLICY), text)
        self.assertEqual(hashlib.sha256(text.encode("utf-8")).hexdigest(), sd.read_policy_file(support.REPO_ROOT, sd.POLICY))
        changed = copy.deepcopy(sd.POLICY)
        changed["bounds"]["max_eligible_records_considered"] = 20001
        with self.assertRaises(sd.Refusal):
            sd.read_policy_file(support.REPO_ROOT, changed)

    def test_v1_files_are_byte_identical_to_attempt_1(self):
        self.assertEqual(V1_SCRIPT_SHA, sha_of(support.SCRIPTS_DIR / "sample_dblp.py"))
        self.assertEqual(V1_POLICY_SHA, sha_of(support.REPO_ROOT / "datasets" / "sampling-policy" / "dblp-prefix-sample-v1.json"))
        self.assertEqual("dblp-prefix-sample-v1", v1.POLICY["policy_version"])  # importing v2 did not change v1
        self.assertEqual(20000, v1.POLICY["bounds"]["max_completed_records"])
        self.assertEqual(16 * 1024 * 1024, v1.POLICY["bounds"]["max_compressed_bytes"])

    def test_rank_input_uses_the_v2_policy_version(self):
        key = "journals/x/Fixture1"
        raw = b"".join(struct.pack(">I", len(p.encode())) + p.encode() for p in ("dblp-prefix-sample-v2", "2026-10-03", key))
        digest = hashlib.sha256(raw).digest()
        self.assertEqual(digest, v1.rank_digest(sd.POLICY["policy_version"], sd.POLICY["release"], key))
        self.assertNotEqual(digest, v1.rank_digest("dblp-prefix-sample-v1", "2026-10-03", key))

    def test_output_location_is_fresh_and_never_inside_the_acquisition_cache(self):
        self.assertNotEqual(v1.DEFAULT_OUTPUT_DIR, sd.DEFAULT_OUTPUT_DIR)
        self.assertEqual("datasets/cache/derived/dblp/2026-10-03-policy-v2", sd.DEFAULT_OUTPUT_DIR)
        self.assertFalse(sd.DEFAULT_OUTPUT_DIR.startswith(v1.ACQUISITION_CACHE_DIR + "/"))
        self.assertNotEqual(sd.DEFAULT_OUTPUT_DIR, v1.ACQUISITION_CACHE_DIR)
        for name in (sd.BUNDLE_NAME, sd.MEASUREMENT_NAME, sd.FAILURE_NAME):
            self.assertIn("v2", name)
        self.assertEqual(3, len({sd.BUNDLE_NAME, sd.MEASUREMENT_NAME, sd.FAILURE_NAME} - {v1.BUNDLE_NAME, v1.MEASUREMENT_NAME, v1.FAILURE_NAME}))

    def test_a_run_whose_output_is_inside_the_acquisition_cache_is_refused_before_any_work(self):
        gz_path = self.gz(xml_bytes(articles(3)))
        dtd = self.tmp / "t.dtd"
        dtd.write_bytes(DTD)
        for sub in ("datasets/cache/dblp", "datasets/cache/dblp/2026-10-03", "datasets/cache/dblp/x/y"):
            with self.subTest(sub=sub), mock.patch.object(sd, "scan_prefix", side_effect=AssertionError("scan")):
                err = io.StringIO()
                code = sd.run_sampling(make_policy(), repo_root=self.tmp, gz_path=gz_path, dtd_path=dtd, output_dir=self.tmp / sub, check_policy_file=False, out=io.StringIO(), err=err, limiter=lambda n: None)
                self.assertEqual(sd.EXIT_REFUSED, code)
                self.assertIn("acquisition cache", err.getvalue())
                self.assertFalse((self.tmp / sub).exists())


class EligibleAllowance(Base):
    def test_a_long_ineligible_prefix_does_not_exhaust_the_eligible_count(self):
        policy = make_policy(bounds={"max_eligible_records_considered": 5})
        records = ineligible(40) + ineligible(9, "book") + ineligible(4, "proceedings") + articles(3)
        outcome = self.scan(records, policy)
        self.assertEqual("EOF", outcome.stop_reason)
        self.assertEqual(56, outcome.collector.scanned_total)
        self.assertEqual(3, outcome.collector.eligible_considered)
        self.assertEqual(3, len(outcome.collector.selected()))

    def test_sampling_continues_past_the_total_count_to_later_eligible_records(self):
        policy = make_policy(bounds={"max_eligible_records_considered": 5})
        records = ineligible(30) + articles(10)
        outcome = self.scan(records, policy)
        self.assertEqual("ELIGIBLE_RECORD_LIMIT", outcome.stop_reason)
        self.assertTrue(outcome.ok)
        self.assertEqual(35, outcome.collector.scanned_total)  # more than the eligible limit of 5
        self.assertEqual(5, outcome.collector.eligible_considered)

    def test_the_eligible_limit_stops_at_exactly_the_boundary(self):
        policy = make_policy(bounds={"max_eligible_records_considered": 4})
        records = articles(2) + ineligible(3) + articles(2, start=2) + articles(5, start=4) + ineligible(2, prefix="late")
        outcome = self.scan(records, policy)
        self.assertEqual("ELIGIBLE_RECORD_LIMIT", outcome.stop_reason)
        self.assertEqual(4, outcome.collector.eligible_considered)
        self.assertEqual(7, outcome.collector.scanned_total)  # stopped right after the 4th eligible record
        self.assertEqual({f"art/{i}" for i in range(4)}, {r["key"] for r in outcome.collector.selected()})
        self.assertNotIn("art/4", outcome.collector.seen_keys)  # record N+1 was never considered

    def test_a_limit_of_one_considers_exactly_one_record(self):
        outcome = self.scan(articles(5), make_policy(bounds={"max_eligible_records_considered": 1}))
        self.assertEqual(1, outcome.collector.eligible_considered)
        self.assertEqual(["art/0"], [r["key"] for r in outcome.collector.selected()])

    def test_skipped_eligible_records_still_count_toward_the_allowance(self):
        policy = make_policy(bounds={"max_eligible_records_considered": 4})
        records = [rec("article", "no/auth", authors=()), rec("article", None, authors=("A",)), rec("article", "dup/1"), rec("article", "dup/1")] + articles(3)
        outcome = self.scan(records, policy)
        self.assertEqual("ELIGIBLE_RECORD_LIMIT", outcome.stop_reason)
        self.assertEqual(4, outcome.collector.eligible_considered)
        self.assertEqual({"NO_AUTHORS": 1, "NO_KEY": 1, "DUPLICATE_KEY": 1}, outcome.collector.skipped)
        self.assertEqual(["dup/1"], [r["key"] for r in outcome.collector.selected()])

    def test_oversized_records_count_too(self):
        policy = make_policy(bounds={"max_eligible_records_considered": 2}, record_bounds={"max_record_bytes": 300})
        big = rec("article", "big/1", title="x" * 1000)
        outcome = self.scan([big, big.replace("big/1", "big/2"), *articles(3)], policy)
        self.assertEqual(2, outcome.collector.eligible_considered)
        self.assertEqual({"RECORD_BYTES_LIMIT": 2}, outcome.collector.skipped)
        self.assertEqual([], outcome.collector.selected())

    def test_an_incomplete_trailing_record_is_dropped_and_not_counted(self):
        records = articles(10)
        header = len(HEADER.encode())
        ends, total = [], header
        for r in records:
            total += len(r.encode())
            ends.append(total)
        limit = ends[3] + 25  # inside the fifth record
        outcome = self.scan(records, make_policy(bounds={"max_decompressed_bytes": limit}))
        self.assertEqual("DECOMPRESSED_BYTES_LIMIT", outcome.stop_reason)
        self.assertEqual(limit, outcome.decompressed_delivered)
        self.assertEqual(4, outcome.collector.eligible_considered)
        self.assertEqual(4, outcome.collector.scanned_total)

    def test_counters_are_separate_scanned_by_kind_eligible_and_selected(self):
        records = ineligible(3) + ineligible(2, "www") + [rec("article", "a/1"), rec("article", "a/2", authors=()), rec("inproceedings", "i/1"), rec("inproceedings", "i/2")] + ineligible(1, "book")
        code, out_dir, _, _ = self.run_full(records)
        self.assertEqual(sd.EXIT_OK, code)
        results = self.measurement(out_dir)["results"]
        counters = results["counters"]
        self.assertEqual(10, counters["completed_top_level_records_scanned"])
        self.assertEqual({"article": 2, "book": 1, "incollection": 3, "inproceedings": 2, "www": 2}, counters["completed_top_level_records_by_tag"])
        self.assertEqual(4, counters["eligible_records_considered"])
        self.assertEqual({"article": 2, "inproceedings": 2}, counters["eligible_records_considered_by_kind"])
        self.assertEqual(3, counters["selected_records"])
        self.assertEqual(3, results["selected_total"])
        self.assertIn("completed top-level", counters["eligible_record_definition"])
        self.assertEqual({"NO_AUTHORS": 1}, results["skipped_records_by_reason"])


class ByteAndTimeBounds(Base):
    def test_an_all_ineligible_stream_stops_at_the_decompressed_ceiling_with_an_empty_outcome(self):
        policy = make_policy(bounds={"max_decompressed_bytes": 3000, "max_eligible_records_considered": 5})
        code, out_dir, out, _ = self.run_full(ineligible(500), policy)
        self.assertEqual(sd.EXIT_OK, code)
        m = self.measurement(out_dir)
        self.assertEqual("DECOMPRESSED_BYTES_LIMIT", m["stop_reason"])
        self.assertEqual("EMPTY_SELECTION", m["outcome"])
        self.assertEqual("EMPTY_SELECTION", m["results"]["outcome"])
        self.assertEqual(3000, m["bytes"]["decompressed_delivered_to_parser"])
        self.assertEqual(0, m["results"]["counters"]["eligible_records_considered"])
        self.assertGreater(m["results"]["counters"]["completed_top_level_records_scanned"], 5)
        self.assertEqual(b"", (out_dir / sd.BUNDLE_NAME).read_bytes())
        self.assertIn("outcome=EMPTY_SELECTION", out)
        self.assertIn("cannot be exported", out)
        self.assertTrue(all(s["underfilled"] and s["selected"] == 0 for s in m["results"]["candidates_by_stratum"].values()))

    def test_an_all_ineligible_stream_stops_at_the_compressed_ceiling(self):
        limit = 2500
        files = []

        def opener(path, mode):
            wrapped = RecordingFile(open(path, mode), limit)
            files.append(wrapped)
            return wrapped

        outcome = self.scan(self.noisy(600), make_policy(bounds={"max_compressed_bytes": limit}), opener=opener)
        self.assertEqual("COMPRESSED_BYTES_LIMIT", outcome.stop_reason)
        self.assertTrue(outcome.ok)
        self.assertEqual(limit, outcome.compressed_delivered)
        self.assertEqual(0, outcome.collector.eligible_considered)
        self.assertEqual([], outcome.collector.selected())
        delivered = 0
        for request in files[0].requests:
            self.assertGreater(request, 0)
            self.assertLessEqual(request, limit - delivered)  # clamped BEFORE the read
            delivered += request
        self.assertEqual(limit, files[0].delivered)

    def test_the_decompressed_wrapper_never_requests_more_than_remains(self):
        sizes = []
        real = v1.LimitedReader.read

        def spy(self, size=-1):
            data = real(self, size)
            self_remaining_before = self.limit - (self.delivered - len(data))
            sizes.append((len(data), self_remaining_before))
            return data

        with mock.patch.object(v1.LimitedReader, "read", spy):
            outcome = self.scan(self.noisy(200), make_policy(bounds={"max_decompressed_bytes": 4097}))
        self.assertEqual("DECOMPRESSED_BYTES_LIMIT", outcome.stop_reason)
        self.assertEqual(4097, outcome.decompressed_delivered)
        for got, remaining in sizes:
            self.assertLessEqual(got, remaining)

    def test_no_read_follows_exhaustion(self):
        source = io.BytesIO(b"abcdef")
        reader = sd.LimitedReader(source, 4)
        self.assertEqual(b"abcd", reader.read(100))
        position = source.tell()
        self.assertEqual(b"", reader.read(100))
        self.assertTrue(reader.exhausted)
        self.assertEqual(position, source.tell())

    def test_an_all_ineligible_stream_hits_the_wall_clock_and_is_a_failure(self):
        code, out_dir, _, err = self.run_full(ineligible(200), clock=FakeClock(step=100.0))
        self.assertEqual(sd.EXIT_FAILED, code)
        failure = json.loads((out_dir / sd.FAILURE_NAME).read_text(encoding="utf-8"))
        self.assertEqual("WALL_CLOCK_ABORT", failure["stop_reason"])
        self.assertFalse(failure["successful_sample_published"])
        self.assertEqual("FAILED_NO_SAMPLE", failure["outcome"])
        self.assertEqual(["dblp-prefix-sample-v2.failure.json"], sorted(p.name for p in out_dir.iterdir()))
        self.assertIn("no successful sample", err)

    def test_ineligible_records_consume_the_time_budget_but_not_the_eligible_allowance(self):
        policy = make_policy(bounds={"wall_clock_seconds": 10, "max_eligible_records_considered": 3})
        clock = FakeClock(step=1.0)
        code, out_dir, _, _ = self.run_full(ineligible(40) + articles(5), policy, clock=clock)
        self.assertEqual(sd.EXIT_FAILED, code)
        self.assertEqual("WALL_CLOCK_ABORT", json.loads((out_dir / sd.FAILURE_NAME).read_text())["stop_reason"])

    def test_eof_with_no_eligible_record_is_a_bounded_empty_selection(self):
        code, out_dir, _, _ = self.run_full(ineligible(5))
        self.assertEqual(sd.EXIT_OK, code)
        m = self.measurement(out_dir)
        self.assertEqual(("EOF", "EMPTY_SELECTION"), (m["stop_reason"], m["outcome"]))

    def test_outcome_labels(self):
        code, out_dir, out, _ = self.run_full(articles(3))
        self.assertEqual("UNDERFILLED", self.measurement(out_dir)["outcome"])
        self.assertIn("outcome=UNDERFILLED", out)
        unique = [
            rec(kind, f"{kind}/{d}/{i}", authors=(f"A {i}",), ee=((DOI + str(i),) if d else ()))
            for kind in ("article", "inproceedings")
            for d in (True, False)
            for i in range(50)
        ]
        code, out_dir, out, _ = self.run_full(unique, name="full")
        self.assertEqual(sd.EXIT_OK, code)
        self.assertEqual("FULL", self.measurement(out_dir)["outcome"])


class MetricScopes(Base):
    def test_zero_denominator_ratios_are_na_never_zero(self):
        code, out_dir, _, _ = self.run_full(ineligible(8))
        m = self.measurement(out_dir)
        doi = m["results"]["doi_url_availability"]
        for kind in ("article", "inproceedings"):
            self.assertEqual("N/A", doi["prefix"][kind]["ratio"])
            self.assertEqual("N/A", doi["selected_sample"][kind]["ratio"])
        self.assertEqual("N/A", doi["prefix_all_kinds"]["ratio"])
        self.assertEqual("N/A", doi["selected_sample_all_kinds"]["ratio"])
        text = json.dumps(m["results"])
        self.assertNotIn('"ratio": 0.0', text)
        self.assertTrue(any("do not establish absence" in c or "Zero eligible records would not establish absence" in c for c in m["caveats"]))
        self.assertIn("zero eligible records do not establish absence of DOI URLs or authors in ineligible records", m["policy"]["metric_scopes"]["zero_eligible_note"])
        self.assertTrue(any("ineligible kinds" in u for u in m["unmeasured"]))

    def test_a_real_zero_numerator_over_a_nonzero_denominator_stays_numeric(self):
        code, out_dir, _, _ = self.run_full(articles(4, with_doi=False))
        doi = self.measurement(out_dir)["results"]["doi_url_availability"]
        self.assertEqual(0.0, doi["prefix"]["article"]["ratio"])
        self.assertEqual("N/A", doi["prefix"]["inproceedings"]["ratio"])

    def test_the_measurement_names_the_policy_and_both_identities(self):
        code, out_dir, _, _ = self.run_full(articles(2))
        m = self.measurement(out_dir)
        self.assertEqual("dblp-prefix-sample-v2", m["policy_version"])
        self.assertEqual("dblp-prefix-sample-measurement-v2", m["schema"])
        self.assertEqual(sd.POLICY["supersedes_note"], m["policy"]["supersedes_note"])
        self.assertEqual(sha_of(SCRIPT), m["implementation"]["sampler_sha256"])
        self.assertEqual(V1_SCRIPT_SHA, m["implementation"]["imported_sample_dblp_py_sha256"])
        for line in (out_dir / sd.BUNDLE_NAME).read_text().splitlines():
            row = json.loads(line)
            self.assertEqual("dblp-prefix-sample-v2", row["policy_version"])
            self.assertEqual(v1.rank_digest("dblp-prefix-sample-v2", "2026-10-03", row["key"]).hex(), row["rank"])


class FailureMapping(Base):
    def test_an_unexpected_scan_exception_is_a_recorded_failure_not_a_traceback(self):
        with mock.patch.object(sd.Collector, "_finish", side_effect=ZeroDivisionError("boom")):
            code, out_dir, _, err = self.run_full(articles(3))
        self.assertEqual(sd.EXIT_FAILED, code)
        failure = json.loads((out_dir / sd.FAILURE_NAME).read_text(encoding="utf-8"))
        self.assertEqual("INTERNAL_ERROR", failure["stop_reason"])
        self.assertIn("ZeroDivisionError", failure["stop_detail"])
        self.assertIn("consumed", err)
        self.assertFalse((out_dir / sd.BUNDLE_NAME).exists())
        self.assertFalse((out_dir / sd.MEASUREMENT_NAME).exists())

    def test_a_stream_contract_violation_is_an_internal_error_failure(self):
        class Greedy(io.BytesIO):
            def read(self, size=-1):
                return super().read(-1)

        def opener(path, mode):
            return Greedy(Path(path).read_bytes())

        outcome = self.scan(articles(3), opener=opener)
        self.assertEqual("INTERNAL_ERROR", outcome.stop_reason)
        self.assertFalse(outcome.ok)

    def test_a_manifest_size_mismatch_after_open_is_a_recorded_failure(self):
        policy = make_policy()
        policy["source"]["byte_size_recorded_in_manifest"] = 1
        code, out_dir, _, _ = self.run_full(articles(2), policy)
        self.assertEqual(sd.EXIT_FAILED, code)
        self.assertEqual("INPUT_REFUSED", json.loads((out_dir / sd.FAILURE_NAME).read_text())["stop_reason"])

    def test_a_missing_input_is_a_refusal_and_not_consumed(self):
        dtd = self.tmp / "t.dtd"
        dtd.write_bytes(DTD)
        code = sd.run_sampling(make_policy(), repo_root=self.tmp, gz_path=self.tmp / "missing.gz", dtd_path=dtd, output_dir=self.tmp / "o", check_policy_file=False, limiter=lambda n: None, out=io.StringIO(), err=io.StringIO())
        self.assertEqual(sd.EXIT_REFUSED, code)

    def test_the_output_directory_exists_and_is_writable_before_the_scan(self):
        seen = {}

        def spy(policy, gz_path, dtd_bytes, **kwargs):
            seen["dir"] = (self.tmp / "early").is_dir()
            seen["files"] = sorted(p.name for p in (self.tmp / "early").iterdir())
            return real(policy, gz_path, dtd_bytes, **kwargs)

        real = sd.scan_prefix
        with mock.patch.object(sd, "scan_prefix", spy):
            code, out_dir, _, _ = self.run_full(articles(2), name="early")
        self.assertEqual(sd.EXIT_OK, code)
        self.assertEqual({"dir": True, "files": []}, seen)  # the probe file is gone before the scan
        self.assertEqual(sorted([sd.BUNDLE_NAME, sd.MEASUREMENT_NAME]), sorted(p.name for p in out_dir.iterdir()))

    def test_an_unwritable_output_location_is_refused_before_the_dump_is_opened(self):
        blocker = self.tmp / "blocked"
        blocker.write_text("a file, not a directory")
        with mock.patch.object(sd, "scan_prefix", side_effect=AssertionError("scan")):
            code, out_dir, _, err = self.run_full(articles(2), name="blocked/inner")
        self.assertEqual(sd.EXIT_REFUSED, code)
        self.assertIn("REFUSED", err)

    def test_a_write_failure_after_the_scan_is_a_consumed_failure_with_a_record(self):
        real = v1.publish_exclusive

        def flaky(path, data):
            if path.name == sd.BUNDLE_NAME:
                raise OSError("disk full")
            return real(path, data)

        with mock.patch.object(v1, "publish_exclusive", flaky):
            code, out_dir, _, err = self.run_full(articles(2))
        self.assertEqual(sd.EXIT_FAILED, code)
        self.assertEqual("INTERNAL_ERROR", json.loads((out_dir / sd.FAILURE_NAME).read_text())["stop_reason"])
        self.assertIn("consumed", err)

    def test_a_second_run_never_overwrites(self):
        self.run_full(articles(2))
        code, out_dir, _, err = self.run_full(articles(2))
        self.assertEqual(sd.EXIT_REFUSED, code)
        self.assertIn("not scanning again", err)

    def test_output_limit_is_a_failure_and_publishes_no_sample(self):
        policy = make_policy(bounds={"max_bundle_bytes": 20000})
        code, out_dir, _, _ = self.run_full(articles(30), policy)
        self.assertEqual(sd.EXIT_FAILED, code)
        self.assertEqual("OUTPUT_LIMIT", json.loads((out_dir / sd.FAILURE_NAME).read_text())["stop_reason"])
        self.assertFalse((out_dir / sd.BUNDLE_NAME).exists())


class Export(Base):
    def populated(self, name="out"):
        records = [r for kind in ("article", "inproceedings") for d in (True, False) for r in articles(8, start=(0 if d else 100), kind=kind, with_doi=d)]
        code, out_dir, _, _ = self.run_full(records, name=name)
        self.assertEqual(sd.EXIT_OK, code)
        return out_dir

    def export(self, bundle, subset="subset"):
        out, err = io.StringIO(), io.StringIO()
        code = sd.export_subset(make_policy(), repo_root=self.tmp, bundle_path=bundle, subset_dir=self.tmp / subset, out=out, err=err)
        return code, out.getvalue(), err.getvalue()

    def test_a_nonempty_selection_exports_with_an_honest_sidecar(self):
        out_dir = self.populated()
        code, out, err = self.export(out_dir / sd.BUNDLE_NAME)
        self.assertEqual((sd.EXIT_OK, ""), (code, err))
        meta = json.loads((self.tmp / "subset" / v1.SUBSET_META_NAME).read_text(encoding="utf-8"))
        self.assertEqual("CC0-1.0", meta["license"]["spdx"])
        self.assertEqual("dblp-prefix-sample-v2", meta["selection_policy"]["policy_version"])
        self.assertIn("NOT a byte-identical", meta["handling"]["reserialization"])
        self.assertIn("not performed", meta["handling"]["dtd_validation"])
        self.assertIn("dblp.org", meta["attribution"])
        self.assertEqual("dblp-gzip", meta["source"]["manifest_artifact_id"])
        self.assertEqual(sha_of(out_dir / sd.BUNDLE_NAME), meta["derived_bundle"]["sha256"])
        self.assertLessEqual(meta["sample"]["records"], 20)
        self.assertLessEqual(meta["sample"]["bytes"], 64 * 1024)

    def test_an_empty_selection_cannot_be_exported(self):
        code, out_dir, _, _ = self.run_full(ineligible(10))
        self.assertEqual("EMPTY_SELECTION", self.measurement(out_dir)["outcome"])
        code, out, err = self.export(out_dir / sd.BUNDLE_NAME)
        self.assertEqual(sd.EXIT_REFUSED, code)
        self.assertIn("EMPTY_SELECTION", err)
        self.assertFalse((self.tmp / "subset").exists())  # nothing written, not even the directory
        self.assertEqual("", out)

    def test_an_empty_bundle_is_refused_even_without_a_measurement(self):
        bundle = self.tmp / "b.jsonl"
        bundle.write_bytes(b"")
        code, _, err = self.export(bundle)
        self.assertEqual(sd.EXIT_REFUSED, code)
        self.assertIn("zero records", err)
        self.assertFalse((self.tmp / "subset").exists())
        bundle.write_bytes(b"\n\n")
        self.assertEqual(sd.EXIT_REFUSED, self.export(bundle)[0])

    def test_a_nonempty_bundle_whose_measurement_says_empty_is_refused(self):
        out_dir = self.populated()
        path = out_dir / sd.MEASUREMENT_NAME
        m = json.loads(path.read_text())
        m["outcome"] = "EMPTY_SELECTION"
        path.write_text(json.dumps(m))
        code, _, err = self.export(out_dir / sd.BUNDLE_NAME)
        self.assertEqual(sd.EXIT_REFUSED, code)
        self.assertIn("EMPTY_SELECTION", err)
        self.assertFalse((self.tmp / "subset").exists())

    def test_a_bundle_without_its_measurement_or_with_a_mismatched_checksum_is_refused(self):
        out_dir = self.populated()
        bundle = out_dir / sd.BUNDLE_NAME
        copy_dir = self.tmp / "lonely"
        copy_dir.mkdir()
        (copy_dir / sd.BUNDLE_NAME).write_bytes(bundle.read_bytes())
        self.assertEqual(sd.EXIT_REFUSED, self.export(copy_dir / sd.BUNDLE_NAME)[0])
        path = out_dir / sd.MEASUREMENT_NAME
        m = json.loads(path.read_text())
        m["outputs"]["bundle"]["sha256"] = "0" * 64
        path.write_text(json.dumps(m))
        code, _, err = self.export(bundle)
        self.assertEqual(sd.EXIT_REFUSED, code)
        self.assertIn("checksum", err)
        self.assertFalse((self.tmp / "subset").exists())

    def test_a_v1_bundle_is_refused_by_the_v2_export(self):
        out_dir = self.tmp / "v1out"
        out_dir.mkdir()
        row = {"policy_version": "dblp-prefix-sample-v1", "authors": [{"name": "A"}], "key": "k", "kind": "article", "stratum": "article/doi_url_absent", "source": {"release": "2026-10-03"}, "rank": "00"}
        (out_dir / sd.BUNDLE_NAME).write_text(json.dumps(row) + "\n")
        code, _, err = self.export(out_dir / sd.BUNDLE_NAME)
        self.assertEqual(sd.EXIT_REFUSED, code)
        self.assertIn("policy_version", err)

    def test_export_inside_the_acquisition_cache_is_refused(self):
        out_dir = self.populated()
        code, _, err = self.export(out_dir / sd.BUNDLE_NAME, subset="datasets/cache/dblp/sub")
        self.assertEqual(sd.EXIT_REFUSED, code)
        self.assertIn("acquisition cache", err)

    def test_export_never_reads_the_dump(self):
        out_dir = self.populated()
        opened = []
        real = builtins.open

        def spy(file, *args, **kwargs):
            opened.append(os.fsdecode(file))
            return real(file, *args, **kwargs)

        with mock.patch("builtins.open", spy), mock.patch.object(sd, "scan_prefix", side_effect=AssertionError("scan")):
            self.assertEqual(sd.EXIT_OK, self.export(out_dir / sd.BUNDLE_NAME)[0])
        self.assertFalse(any(p.endswith(".gz") for p in opened))


class InertAndOffline(Base):
    def test_default_invocation_is_inert_and_prints_the_exact_command(self):
        boom = AssertionError("file access")
        out = io.StringIO()
        with mock.patch("builtins.open", side_effect=boom), mock.patch("io.open", side_effect=boom), mock.patch(
            "os.open", side_effect=boom
        ), mock.patch.object(Path, "mkdir", side_effect=boom), mock.patch.object(sd, "scan_prefix", side_effect=boom), mock.patch.object(
            v1, "publish_exclusive", side_effect=boom
        ):
            code = sd.main([], out=out)
        self.assertEqual(0, code)
        text = out.getvalue()
        self.assertIn("nothing was read and nothing was written", text)
        self.assertIn("dblp-prefix-sample-v2", text)
        self.assertIn("python3 -B datasets/scripts/sample_dblp_v2.py --execute-sampling", text)

    def test_the_default_script_run_creates_no_file(self):
        before = sorted(p.name for p in self.tmp.iterdir())
        result = subprocess.run([sys.executable, "-B", str(SCRIPT)], capture_output=True, text=True, cwd=self.tmp, timeout=60, check=False)
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("DRY RUN", result.stdout)
        self.assertEqual(before, sorted(p.name for p in self.tmp.iterdir()))

    def test_path_options_alone_and_both_modes_do_nothing(self):
        with mock.patch.object(sd, "scan_prefix", side_effect=AssertionError("scan")):
            self.assertEqual(sd.EXIT_USAGE, sd.main(["--input", "x.gz"], err=io.StringIO()))
            self.assertEqual(sd.EXIT_USAGE, sd.main(["--execute-sampling", "--export-subset"], err=io.StringIO()))

    def test_main_executes_only_with_the_explicit_flag(self):
        gz_path = self.gz(xml_bytes(articles(3)))
        dtd = self.tmp / "t.dtd"
        dtd.write_bytes(DTD)
        out_dir = self.tmp / "derived"
        out = io.StringIO()
        code = sd.main(
            ["--execute-sampling", "--input", str(gz_path), "--dtd", str(dtd), "--output-dir", str(out_dir)],
            repo_root=self.tmp, policy=make_policy(), check_policy_file=False, limiter=lambda n: None, clock=FakeClock(), out=out, err=io.StringIO(),
        )
        self.assertEqual(0, code)
        self.assertTrue((out_dir / sd.MEASUREMENT_NAME).exists())

    def test_the_limiter_runs_before_the_input_is_opened(self):
        order = []
        gz_path = self.gz(xml_bytes(articles(2)))
        dtd = self.tmp / "t.dtd"
        dtd.write_bytes(DTD)
        real = sd.scan_prefix
        with mock.patch.object(sd, "scan_prefix", lambda *a, **k: (order.append("scan"), real(*a, **k))[1]):
            sd.run_sampling(make_policy(), repo_root=self.tmp, gz_path=gz_path, dtd_path=dtd, output_dir=self.tmp / "o", check_policy_file=False, limiter=lambda n: order.append(("limit", n)), out=io.StringIO(), err=io.StringIO())
        self.assertEqual([("limit", 512 * 1024 * 1024), "scan"], order)

    def test_external_resolution_is_rejected_with_fail_hard_network_mocks(self):
        for system_id in ("http://evil.invalid/dblp.dtd", "file:///etc/passwd", "other.dtd"):
            with self.subTest(system_id=system_id):
                doc = f'<?xml version="1.0" encoding="UTF-8"?>\n<!DOCTYPE dblp SYSTEM "{system_id}">\n<dblp>\n{rec("article", "k/1")}</dblp>\n'
                path = self.gz(doc.encode())
                with NoNetwork() as net:
                    outcome = sd.scan_prefix(make_policy(), path, DTD, clock=FakeClock())
                self.assertEqual("EXTERNAL_RESOURCE_REJECTED", outcome.stop_reason)
                self.assertFalse(outcome.ok)
                self.assertFalse(any("passwd" in str(p) for p in net.opened))

    def test_internal_subset_and_dtd_external_references_are_rejected(self):
        cases = (
            ('<!DOCTYPE dblp SYSTEM "dblp.dtd" [<!ENTITY xxe SYSTEM "http://evil.invalid/x">]>', DTD),
            ('<!DOCTYPE dblp SYSTEM "dblp.dtd">', DTD + b'<!ENTITY % pe SYSTEM "http://evil.invalid/more.dtd">\n%pe;\n'),
            ('<!DOCTYPE dblp SYSTEM "dblp.dtd">', DTD + b'<!ENTITY % again SYSTEM "dblp.dtd">\n%again;\n'),
        )
        for doctype, dtd in cases:
            with self.subTest(doctype=doctype):
                doc = f'<?xml version="1.0" encoding="UTF-8"?>\n{doctype}\n<dblp>\n{rec("article", "k/1")}</dblp>\n'
                with NoNetwork():
                    outcome = sd.scan_prefix(make_policy(), self.gz(doc.encode()), dtd, clock=FakeClock())
                self.assertEqual("EXTERNAL_RESOURCE_REJECTED", outcome.stop_reason)

    def test_parse_error_is_a_failure_and_publishes_nothing(self):
        code, out_dir, _, _ = self.run_full(None, data=b"<?xml version='1.0'?><dblp><article key='a'></dblp>")
        self.assertEqual(sd.EXIT_FAILED, code)
        self.assertEqual("PARSE_ERROR", json.loads((out_dir / sd.FAILURE_NAME).read_text())["stop_reason"])
        self.assertFalse((out_dir / sd.BUNDLE_NAME).exists())

    def test_the_v2_script_writes_only_through_the_create_exclusive_helpers(self):
        tree = ast.parse(SCRIPT.read_text(encoding="utf-8"))
        for node in ast.walk(tree):
            if isinstance(node, ast.Call) and isinstance(node.func, ast.Name) and node.func.id == "open":
                for argument in node.args[1:2]:
                    if isinstance(argument, ast.Constant):
                        self.assertNotIn("w", argument.value)
                        self.assertNotIn("a", argument.value)
        source = SCRIPT.read_text(encoding="utf-8")
        for word in ("shutil", "subprocess", "socket", "urllib", "http", "import re\n"):
            self.assertNotIn(f"import {word}" if word != "import re\n" else word, source)


REAL_SHAPED_DTD = b"""<!-- real-shaped DBLP DTD for tests: comments, parameter entities, ATTLIST, character entities -->
<!ENTITY % field "author|editor|title|booktitle|pages|year|address|journal|volume|number|month|url|ee|cdrom|cite|publisher|note|crossref|isbn|series|school|chapter">
<!ELEMENT dblp (article|inproceedings|proceedings|book|incollection|phdthesis|mastersthesis|www|person|data)*>
<!ELEMENT article (%field;)*>
<!ATTLIST article mdate CDATA #IMPLIED key CDATA #REQUIRED publtype CDATA #IMPLIED reviewid CDATA #IMPLIED rating CDATA #IMPLIED>
<!ELEMENT inproceedings (%field;)*>
<!ATTLIST inproceedings mdate CDATA #IMPLIED key CDATA #REQUIRED publtype CDATA #IMPLIED>
<!ELEMENT incollection (%field;)*>
<!ATTLIST incollection mdate CDATA #IMPLIED key CDATA #REQUIRED>
<!ELEMENT book (%field;)*>
<!ATTLIST book mdate CDATA #IMPLIED key CDATA #REQUIRED>
<!ELEMENT proceedings (%field;)*>
<!ATTLIST proceedings mdate CDATA #IMPLIED key CDATA #REQUIRED>
<!ELEMENT www (%field;)*>
<!ATTLIST www mdate CDATA #IMPLIED key CDATA #REQUIRED>
<!ELEMENT author (#PCDATA)>
<!ATTLIST author orcid CDATA #IMPLIED aux CDATA #IMPLIED>
<!ELEMENT title (#PCDATA|sub|sup|i|tt)*>
<!-- latin-1 and friends -->
<!ENTITY Aacute "&#193;">
<!ENTITY eacute "&#233;">
<!ENTITY uuml "&#252;">
<!ENTITY ouml "&#246;">
<!ENTITY ccedil "&#231;">
<!ENTITY szlig "&#223;">
<!ENTITY ntilde "&#241;">
<!ENTITY oslash "&#248;">
"""


def real_shaped_document(count):
    parts = ['<?xml version="1.0" encoding="ISO-8859-1"?>\n<!DOCTYPE dblp SYSTEM "dblp.dtd">\n<dblp>\n']
    for i in range(count):
        kind = ("www", "incollection", "article", "inproceedings", "book")[i % 5]
        orcid = ' orcid="0000-0001-2345-6789"' if i % 7 == 0 else ""
        parts.append(
            f'<{kind} mdate="2020-01-01" key="x/{kind}/{i}"><author{orcid}>J&eacute;r&ouml;me M&uuml;ller {i}</author>'
            f"<author>Fran&ccedil;ois &Aacute;lvarez {i}</author><title>H<sub>2</sub>O &szlig; <i>study</i> {i}</title>"
            f"<year>2020</year><ee>https://doi.org/10.1000/{i}</ee><ee>https://example.org/{i}</ee></{kind}>\n"
        )
    parts.append("</dblp>\n")
    return "".join(parts).encode("utf-8")


SMOKE_CHILD = """
import sys, json, copy
from pathlib import Path
sys.path.insert(0, sys.argv[1])
import sample_dblp_v2 as sd
tmp = Path(sys.argv[2])
policy = copy.deepcopy(sd.POLICY)
policy["source"]["byte_size_recorded_in_manifest"] = None
policy["dtd"]["sha256_recorded_in_manifest"] = None
if len(sys.argv) > 3:
    policy["bounds"]["max_eligible_records_considered"] = int(sys.argv[3])
code = sd.main(["--execute-sampling", "--input", str(tmp / "in.xml.gz"), "--dtd", str(tmp / "t.dtd"), "--output-dir", str(tmp / "out")],
               repo_root=tmp, policy=policy, check_policy_file=False)
import resource
print("RLIMIT_AS", resource.getrlimit(resource.RLIMIT_AS))
sys.exit(code)
"""


class RealLimiterSmoke(Base):
    def test_the_real_address_space_limit_and_a_real_shaped_dtd_run_end_to_end(self):
        (self.tmp / "t.dtd").write_bytes(REAL_SHAPED_DTD)
        (self.tmp / "in.xml.gz").write_bytes(gzip.compress(real_shaped_document(2000), mtime=0))
        result = subprocess.run(
            [sys.executable, "-B", "-c", SMOKE_CHILD, str(support.SCRIPTS_DIR), str(self.tmp), "700"],
            capture_output=True, text=True, cwd=self.tmp, timeout=120, check=False,
        )
        self.assertEqual(0, result.returncode, result.stderr + result.stdout)
        self.assertIn("RLIMIT_AS (536870912, 536870912)", result.stdout)
        m = json.loads((self.tmp / "out" / sd.MEASUREMENT_NAME).read_text(encoding="utf-8"))
        self.assertEqual("ELIGIBLE_RECORD_LIMIT", m["stop_reason"])
        self.assertEqual(700, m["results"]["counters"]["eligible_records_considered"])
        self.assertGreater(m["results"]["counters"]["completed_top_level_records_scanned"], 700)
        self.assertEqual(
            {"article", "book", "incollection", "inproceedings", "www"},
            set(m["results"]["counters"]["completed_top_level_records_by_tag"]),
        )
        self.assertGreater(m["results"]["selected_total"], 0)
        first = json.loads((self.tmp / "out" / sd.BUNDLE_NAME).read_text().splitlines()[0])
        self.assertIn("Jérôme".replace("ô", "ö"), first["authors"][0]["name"])


if __name__ == "__main__":
    unittest.main()
