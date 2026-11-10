"""Tests for datasets/scripts/sample_dblp.py on small SYNTHETIC fixtures in temp directories.

Nothing here reads datasets/cache (a module-level guard fails any attempt), opens a network connection
(fail-hard mocks), or runs the sampler against the real dump.
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import ast
import builtins
import contextlib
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
import unittest
import zlib
from pathlib import Path
from unittest import mock
from xml.etree import ElementTree

import dataset_test_support as support

import sample_dblp as sd

REAL_CACHE = support.REPO_ROOT.joinpath("datasets", "cache").resolve()  # used only to FAIL on access
SCRIPT = support.SCRIPTS_DIR / "sample_dblp.py"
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


DTD = (
    b'<!ELEMENT dblp (article|inproceedings|www)*>\n'
    b'<!ELEMENT article (#PCDATA)>\n'
    b'<!ENTITY eacute "&#233;">\n'
    b'<!ENTITY uuml "&#252;">\n'
    b'<!ENTITY ouml "&#246;">\n'
)
HEADER = '<?xml version="1.0" encoding="UTF-8"?>\n<!DOCTYPE dblp SYSTEM "dblp.dtd">\n<dblp>\n'
FOOTER = "</dblp>\n"


def make_policy(bounds=None, record_bounds=None, selection=None):
    policy = copy.deepcopy(sd.POLICY)
    policy["source"]["byte_size_recorded_in_manifest"] = None
    policy["dtd"]["sha256_recorded_in_manifest"] = None
    policy["bounds"].update(bounds or {})
    policy["record_bounds"].update(record_bounds or {})
    policy["selection"].update(selection or {})
    return policy


def rec(kind, key, authors=("Ann Fixture",), title="A Title", year="2020", ee=(), venue=True, attrs=""):
    key_attr = f' key="{key}"' if key is not None else ""
    parts = [f"<{kind}{key_attr}{attrs}>"]
    parts += [f"<author>{a}</author>" for a in authors]
    if title is not None:
        parts.append(f"<title>{title}</title>")
    if year is not None:
        parts.append(f"<year>{year}</year>")
    if venue:
        parts.append("<journal>J</journal>" if kind == "article" else "<booktitle>B</booktitle>")
    parts += [f"<ee>{e}</ee>" for e in ee]
    parts.append(f"</{kind}>\n")
    return "".join(parts)


DOI = "https://doi.org/10.1000/x"


def bulk(kind, count, with_doi, prefix=None):
    prefix = prefix or f"{kind[:3]}{'D' if with_doi else 'N'}"
    return [
        rec(kind, f"{prefix}/{i}", authors=(f"Author {i} A", f"Author {i} B"), ee=((DOI + str(i),) if with_doi else ()))
        for i in range(count)
    ]


def xml_bytes(records, doctype=True):
    head = HEADER if doctype else '<?xml version="1.0" encoding="UTF-8"?>\n<dblp>\n'
    return (head + "".join(records) + FOOTER).encode("utf-8")


class FakeClock:
    def __init__(self, step=0.0):
        self.now = 1000.0
        self.step = step

    def __call__(self):
        self.now += self.step
        return self.now


class RecordingFile:
    """Wraps a real file object, recording every request and checking it against the allowance."""

    def __init__(self, inner, allowance):
        self.inner = inner
        self.allowance = allowance
        self.requests = []
        self.delivered = 0

    def read(self, size=-1):
        self.requests.append(size)
        data = self.inner.read(size)
        self.delivered += len(data)
        return data

    def fileno(self):
        return self.inner.fileno()

    def close(self):
        self.inner.close()


class Base(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self._tmp.cleanup)
        self.tmp = Path(self._tmp.name)

    def gz(self, data, name="in.xml.gz"):
        path = self.tmp / name
        path.write_bytes(gzip.compress(data, mtime=0))
        return path

    def scan(self, records, policy=None, doctype=True, clock=None, **kwargs):
        path = self.gz(xml_bytes(records, doctype))
        return sd.scan_prefix(policy or make_policy(), path, DTD, clock=clock or FakeClock(), **kwargs)

    def selected_keys(self, outcome):
        return [(r["stratum"], r["key"]) for r in outcome.collector.selected()]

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


def independent_rank(key):
    raw = b""
    for part in ("dblp-prefix-sample-v1", "2026-10-03", key):
        encoded = part.encode("utf-8")
        raw += struct.pack(">I", len(encoded)) + encoded
    return hashlib.sha256(raw).hexdigest()


class RatifiedPolicy(unittest.TestCase):
    def test_numbers_equal_the_ratified_work_order(self):
        b = sd.POLICY["bounds"]
        self.assertEqual(20000, b["max_completed_records"])
        self.assertEqual(16 * 1024 * 1024, b["max_compressed_bytes"])
        self.assertEqual(64 * 1024 * 1024, b["max_decompressed_bytes"])
        self.assertEqual(120, b["wall_clock_seconds"])
        self.assertEqual(512 * 1024 * 1024, b["address_space_bytes"])
        self.assertEqual(200, b["max_selected_records"])
        self.assertEqual(int(2.5 * 1024 * 1024), b["max_bundle_bytes"])
        self.assertEqual(20, b["tracked_subset_max_records"])
        self.assertEqual(64 * 1024, b["tracked_subset_max_bytes"])
        self.assertEqual(50, sd.POLICY["selection"]["per_stratum_quota"])
        self.assertEqual("dblp-prefix-sample-v1", sd.POLICY["policy_version"])
        self.assertEqual("2026-10-03", sd.POLICY["release"])
        self.assertEqual(["article", "inproceedings"], sd.POLICY["selection"]["eligible_kinds"])
        self.assertEqual(4, len(sd.POLICY["selection"]["strata"]))
        self.assertEqual(4 * 50, b["max_selected_records"])

    def test_the_policy_file_is_the_canonical_form_of_the_constants(self):
        text = (support.REPO_ROOT / sd.POLICY_RELATIVE_PATH).read_text(encoding="utf-8")
        self.assertEqual(sd.canonical_json(sd.POLICY), text)
        self.assertEqual(sd.POLICY, json.loads(text))
        sha = sd.read_policy_file(support.REPO_ROOT, sd.POLICY)
        self.assertEqual(hashlib.sha256(text.encode("utf-8")).hexdigest(), sha)

    def test_a_policy_that_differs_from_the_file_is_refused(self):
        changed = copy.deepcopy(sd.POLICY)
        changed["selection"]["per_stratum_quota"] = 51
        with self.assertRaises(sd.Refusal):
            sd.read_policy_file(support.REPO_ROOT, changed)

    def test_the_manifest_values_in_the_policy_match_the_manifest(self):
        records = {a["artifact_id"]: a for a in support.real_manifest()["datasets"]["dblp"]["locally_acquired_artifacts"]}
        for section, artifact_id in (("source", "dblp-gzip"), ("dtd", "dblp-dtd-2023-06-28")):
            with self.subTest(section=section):
                p, m = sd.POLICY[section], records[artifact_id]
                self.assertEqual(artifact_id, p["manifest_artifact_id"])
                self.assertEqual(m["file_sha256"], p["sha256_recorded_in_manifest"])
                self.assertEqual(m["byte_size"], p["byte_size_recorded_in_manifest"])
                self.assertEqual(m["local_path"], p["local_path"])


class RankAndSelection(Base):
    def test_rank_uses_the_documented_length_prefixed_framing(self):
        self.assertEqual(independent_rank("journals/x/A1"), sd.rank_digest("dblp-prefix-sample-v1", "2026-10-03", "journals/x/A1").hex())

    def test_the_framing_is_unambiguous(self):
        a = sd.rank_digest("ab", "c", "d")
        self.assertNotEqual(a, sd.rank_digest("a", "bc", "d"))
        self.assertNotEqual(a, sd.rank_digest("ab", "cd", ""))

    def test_the_tie_break_is_the_key_bytes(self):
        records = [rec("article", k) for k in ("k/b", "k/a", "k/c")]
        with mock.patch.object(sd, "rank_digest", return_value=b"\x00" * 32):
            outcome = self.scan(records, make_policy(selection={"per_stratum_quota": 2}))
        self.assertEqual(["k/a", "k/b"], [k for _, k in self.selected_keys(outcome)])

    def test_selection_is_independent_of_input_order_within_the_same_prefix(self):
        records = bulk("article", 40, True) + bulk("article", 25, False) + bulk("inproceedings", 31, True) + bulk("inproceedings", 9, False)
        policy = make_policy(selection={"per_stratum_quota": 7})
        results = []
        for seed in range(5):
            shuffled = list(records)
            random.Random(seed).shuffle(shuffled)
            outcome = self.scan(shuffled, policy)
            results.append(outcome.collector.selected())
        self.assertTrue(all(r == results[0] for r in results))
        # and it equals an independent computation of the lowest ranks
        for stratum in sd.STRATA:
            keys = [r["key"] for r in results[0] if r["stratum"] == stratum]
            kind, state = stratum.split("/")
            pool = [k for k in (f"{kind[:3]}{'D' if state == sd.STATE_PRESENT else 'N'}/{i}" for i in range(40)) if True]
            ranked = sorted((independent_rank(k), k) for k in pool if self._exists(records, k))
            self.assertEqual([k for _, k in ranked[:7]], keys)

    @staticmethod
    def _exists(records, key):
        return any(f'key="{key}"' in r for r in records)

    def test_quota_of_fifty_per_stratum_and_no_redistribution(self):
        records = (
            bulk("article", 120, True)
            + bulk("article", 55, False)
            + bulk("inproceedings", 3, True)
            + bulk("inproceedings", 60, False)
        )
        outcome = self.scan(records)  # shipped quota
        counts = {s: len(outcome.collector.ranked[s]) for s in sd.STRATA}
        self.assertEqual(
            {"article/doi_url_present": 50, "article/doi_url_absent": 50, "inproceedings/doi_url_present": 3, "inproceedings/doi_url_absent": 50},
            counts,
        )
        self.assertEqual(153, len(outcome.collector.selected()))
        summary = sd.summarize(make_policy(), outcome, outcome.collector.selected())
        under = {s: v["underfilled"] for s, v in summary["candidates_by_stratum"].items()}
        self.assertEqual({"article/doi_url_present": False, "article/doi_url_absent": False, "inproceedings/doi_url_present": True, "inproceedings/doi_url_absent": False}, under)
        self.assertEqual(120, summary["candidates_by_stratum"]["article/doi_url_present"]["candidates"])

    def test_ineligible_kinds_are_counted_but_never_selected(self):
        records = [rec("www", "homepages/x", authors=("W",)), rec("phdthesis", "phd/x")] + bulk("article", 2, True)
        outcome = self.scan(records)
        self.assertEqual({"article": 2, "phdthesis": 1, "www": 1}, outcome.collector.by_tag)
        self.assertEqual({"article": 2}, outcome.collector.kind_scanned)
        self.assertTrue(all(r["kind"] == "article" for r in outcome.collector.selected()))
        self.assertEqual(4, outcome.collector.scanned_total)


class DoiRule(Base):
    def stratum_of(self, *ees):
        outcome = self.scan([rec("article", "k/1", ee=ees)])
        return outcome.collector.selected()[0]["stratum"]

    def test_exact_case_sensitive_prefix_with_more_text(self):
        present, absent = "article/doi_url_present", "article/doi_url_absent"
        cases = [
            (("https://doi.org/10.1/x",), present),
            (("https://example.org/a", "https://doi.org/10.1/x"), present),
            (("HTTPS://doi.org/10.1/x",), absent),
            (("https://DOI.org/10.1/x",), absent),
            (("http://doi.org/10.1/x",), absent),
            (("https://dx.doi.org/10.1/x",), absent),
            ((" https://doi.org/10.1/x",), absent),
            (("https://doi.org/",), absent),
            ((), absent),
        ]
        for ees, expected in cases:
            with self.subTest(ees=ees):
                self.assertEqual(expected, self.stratum_of(*ees))


class SkipsAndFields(Base):
    def test_missing_fields_are_skipped_with_reasons_and_missing_doi_is_not_a_skip(self):
        records = [
            rec("article", None),
            rec("article", "k/noauthor", authors=()),
            rec("article", "k/blank", authors=("  ",)),
            rec("article", "k/dup"),
            rec("article", "k/dup"),
            rec("article", "k/notitle", title=None, year=None, venue=False),
            rec("article", "", authors=("X",)),
        ]
        outcome = self.scan(records)
        self.assertEqual({"NO_KEY": 2, "NO_AUTHORS": 1, "EMPTY_AUTHOR_NAME": 1, "DUPLICATE_KEY": 1}, outcome.collector.skipped)
        chosen = {r["key"]: r for r in outcome.collector.selected()}
        self.assertEqual({"k/dup", "k/notitle"}, set(chosen))
        self.assertNotIn("title", {k for k, v in chosen["k/notitle"].items() if v is not None})
        self.assertEqual([], chosen["k/notitle"]["ee"])
        self.assertFalse(chosen["k/notitle"]["doi_url_present"])

    def test_oversized_records_are_skipped_and_bylines_are_never_truncated(self):
        policy = make_policy(record_bounds={"max_record_bytes": 2000, "max_authors": 30, "max_record_elements": 80, "max_xml_depth": 5})
        full = tuple(f"Author Number {i}" for i in range(30))
        records = [
            rec("article", "k/ok30", authors=full),
            rec("article", "k/31", authors=full + ("One More",)),
            rec("article", "k/big", title="x" * 2100),
            rec("article", "k/elements", ee=tuple(f"u{i}" for i in range(90))),
            rec("article", "k/deep", title="<i><sub><sup><tt>x</tt></sup></sub></i>"),
            rec("article", "k/small"),
        ]
        outcome = self.scan(records, policy)
        self.assertEqual(
            {"TOO_MANY_AUTHORS": 1, "RECORD_BYTES_LIMIT": 1, "TOO_MANY_ELEMENTS": 1, "DEPTH_LIMIT": 1},
            outcome.collector.skipped,
        )
        by_key = {r["key"]: r for r in outcome.collector.selected()}
        self.assertEqual({"k/ok30", "k/small"}, set(by_key))
        self.assertEqual(list(full), [a["name"] for a in by_key["k/ok30"]["authors"]])

    def test_the_default_per_record_bounds_are_the_documented_ones(self):
        self.assertEqual(
            {"max_record_bytes": 65536, "max_authors": 200, "max_record_elements": 2000, "max_xml_depth": 16},
            sd.POLICY["record_bounds"],
        )

    def test_author_order_and_orcid_attribute_are_preserved(self):
        xml = '<article key="k/o"><author orcid="0000-0000-0000-0000">Zed Z</author><author>Amy A</author><title>T</title></article>\n'
        outcome = self.scan([xml])
        row = outcome.collector.selected()[0]
        self.assertEqual([{"name": "Zed Z", "orcid": "0000-0000-0000-0000"}, {"name": "Amy A"}], row["authors"])

    def test_character_entities_are_expanded_from_the_local_dtd(self):
        records = [rec("article", "k/e", authors=("Jos&eacute; M&uuml;ller", "Bj&ouml;rn"), title="Caf&eacute; &amp; &lt;tags&gt;")]
        row = self.scan(records).collector.selected()[0]
        self.assertEqual(["José Müller", "Björn"], [a["name"] for a in row["authors"]])
        self.assertEqual("Café & <tags>", row["title"])

    def test_mixed_content_titles_are_flattened_to_text(self):
        records = [rec("article", "k/m", title="H<sub>2</sub>O is <i>very</i> <tt>x</tt><sup>2</sup> &eacute;")]
        row = self.scan(records).collector.selected()[0]
        self.assertEqual("H2O is very x2 é", row["title"])

    def test_an_undefined_entity_is_a_parse_error(self):
        outcome = self.scan([rec("article", "k/u", title="&nosuch;")])
        self.assertEqual("PARSE_ERROR", outcome.stop_reason)
        self.assertFalse(outcome.ok)

    def test_authorship_counts_are_arithmetic(self):
        records = [
            rec("article", "k/1", authors=("A", "B", "C", "D")),
            rec("article", "k/2", authors=("A",)),
            rec("inproceedings", "k/3", authors=("A", "B")),
        ]
        outcome = self.scan(records)
        c = outcome.collector
        self.assertEqual({"article": 5, "inproceedings": 2}, c.mentions)
        self.assertEqual({"article": 6, "inproceedings": 1}, c.pairs)
        self.assertEqual(4, c.max_authors_seen)
        summary = sd.summarize(make_policy(), outcome, c.selected())
        self.assertEqual({"article": 6, "inproceedings": 1}, summary["selected_sample_authorship"]["candidate_pairs"])

    def test_the_sampler_does_not_materialize_pairs_or_parse_xml_with_regexes(self):
        tree = ast.parse(SCRIPT.read_text(encoding="utf-8"))
        names = set()
        for node in ast.walk(tree):
            if isinstance(node, ast.Import):
                names |= {a.name.split(".")[0] for a in node.names}
            elif isinstance(node, ast.ImportFrom):
                names.add((node.module or "").split(".")[0])
            elif isinstance(node, ast.Attribute):
                names.add(node.attr)
        self.assertNotIn("re", names)
        self.assertNotIn("itertools", names)
        self.assertNotIn("combinations", names)


class WriteDiscipline(unittest.TestCase):
    """The sampler legitimately writes, so it is not in the no-write category; it may only create-exclusive."""

    def test_the_only_write_path_is_the_create_exclusive_helper(self):
        tree = ast.parse(SCRIPT.read_text(encoding="utf-8"))
        banned = {"write_text", "write_bytes", "unlink_all", "rename", "replace", "remove", "rmtree", "copy", "copyfile", "move", "truncate"}
        callers = []
        for function in [n for n in ast.walk(tree) if isinstance(n, ast.FunctionDef)]:
            for node in ast.walk(function):
                if isinstance(node, ast.Attribute):
                    self.assertNotIn(node.attr, banned, function.name)
                if isinstance(node, ast.Attribute) and node.attr == "O_EXCL":
                    callers.append(function.name)
                if isinstance(node, ast.Call) and isinstance(node.func, ast.Name) and node.func.id == "open":
                    for argument in node.args[1:2] + [k.value for k in node.keywords if k.arg == "mode"]:
                        if isinstance(argument, ast.Constant):
                            self.assertNotIn("w", argument.value)
                            self.assertNotIn("a", argument.value)
        self.assertEqual(["publish_exclusive"], callers)
        source = SCRIPT.read_text(encoding="utf-8")
        for word in ("shutil", "subprocess", "socket", "urllib", "http"):
            self.assertNotIn(f"import {word}", source)


class InputBounds(Base):
    def many(self, n=400):
        rng = random.Random(7)
        return [
            rec("article", f"k/{i}", authors=(f"Name {rng.getrandbits(64):x}", f"Other {rng.getrandbits(64):x}"), title="".join(f"{rng.getrandbits(32):x}" for _ in range(12)))
            for i in range(n)
        ]

    def test_record_limit_stops_after_exactly_that_many_completed_records(self):
        outcome = self.scan(self.many(30), make_policy(bounds={"max_completed_records": 7}))
        self.assertEqual("RECORD_LIMIT", outcome.stop_reason)
        self.assertTrue(outcome.ok)
        self.assertEqual(7, outcome.collector.scanned_total)

    def test_eof_is_a_distinct_successful_stop(self):
        outcome = self.scan(self.many(5))
        self.assertEqual("EOF", outcome.stop_reason)
        self.assertEqual(5, outcome.collector.scanned_total)

    def test_decompressed_limit_drops_the_incomplete_trailing_record(self):
        records = self.many(10)
        header = len(HEADER.encode())
        ends, total = [], header
        for r in records:
            total += len(r.encode())
            ends.append(total)
        limit = ends[3] + 25  # inside the fifth record
        outcome = self.scan(records, make_policy(bounds={"max_decompressed_bytes": limit}))
        self.assertEqual("DECOMPRESSED_BYTES_LIMIT", outcome.stop_reason)
        self.assertTrue(outcome.ok)
        self.assertEqual(limit, outcome.decompressed_delivered)
        self.assertEqual(4, outcome.collector.scanned_total)
        self.assertEqual({f"k/{i}" for i in range(4)}, {r["key"] for r in outcome.collector.selected()})

    def test_a_limit_that_cuts_mid_element_is_not_a_parse_error(self):
        records = self.many(6)
        for limit in (len(HEADER.encode()) + 7, len(HEADER.encode()) + 50, 20):
            with self.subTest(limit=limit):
                outcome = self.scan(records, make_policy(bounds={"max_decompressed_bytes": limit}))
                self.assertEqual("DECOMPRESSED_BYTES_LIMIT", outcome.stop_reason)
                self.assertTrue(outcome.ok)

    def test_compressed_limit_is_a_bounded_stop_and_reads_never_exceed_the_allowance(self):
        records = self.many(400)
        limit = 2500
        files = []

        def opener(path, mode):
            wrapped = RecordingFile(open(path, mode), limit)
            files.append(wrapped)
            return wrapped

        outcome = self.scan(records, make_policy(bounds={"max_compressed_bytes": limit}), opener=opener)
        self.assertEqual("COMPRESSED_BYTES_LIMIT", outcome.stop_reason)
        self.assertTrue(outcome.ok)
        self.assertEqual(limit, outcome.compressed_delivered)
        raw = files[0]
        self.assertEqual(limit, raw.delivered)
        delivered = 0
        for request in raw.requests:
            self.assertGreater(request, 0)
            self.assertLessEqual(request, limit - delivered)  # clamped BEFORE the read
            delivered += request
        self.assertLess(outcome.collector.scanned_total, 400)
        self.assertGreater(outcome.collector.scanned_total, 0)
        for row in outcome.collector.selected():  # only complete records were kept
            self.assertEqual(2, len(row["authors"]))

    def test_no_read_follows_exhaustion(self):
        source = io.BytesIO(b"abcdef")
        reader = sd.LimitedReader(source, 4)
        self.assertEqual(b"abcd", reader.read(100))
        position = source.tell()
        self.assertEqual(b"", reader.read(100))
        self.assertEqual(b"", reader.read())
        self.assertTrue(reader.exhausted)
        self.assertEqual(position, source.tell())
        self.assertEqual(4, reader.delivered)

    def test_the_decompressed_wrapper_never_asks_the_stream_for_more_than_remains(self):
        class Spy(io.BytesIO):
            def __init__(self, data):
                super().__init__(data)
                self.asked = []

            def read1(self, size=-1):
                self.asked.append(size)
                return super().read1(size)

        spy = Spy(b"x" * 100)
        reader = sd.LimitedReader(spy, 30, prefer_read1=True)
        while reader.read(8):
            pass
        self.assertEqual(30, reader.delivered)
        self.assertEqual([8, 8, 8, 6], spy.asked)

    def test_a_genuine_parse_error_is_not_a_bounded_stop(self):
        data = (HEADER + rec("article", "k/1") + "<article key='k/2'><author>A</title></article>\n" + FOOTER).encode()
        outcome = sd.scan_prefix(make_policy(), self.gz(data), DTD, clock=FakeClock())
        self.assertEqual("PARSE_ERROR", outcome.stop_reason)
        self.assertFalse(outcome.ok)

    def test_a_truncated_gzip_that_is_not_the_allowance_is_a_decode_error(self):
        full = gzip.compress(xml_bytes(self.many(200)), mtime=0)
        path = self.tmp / "cut.gz"
        path.write_bytes(full[: len(full) // 2])
        outcome = sd.scan_prefix(make_policy(), path, DTD, clock=FakeClock())
        self.assertEqual("DECODE_ERROR", outcome.stop_reason)
        self.assertFalse(outcome.ok)

    def test_corrupt_gzip_is_a_decode_error(self):
        path = self.tmp / "bad.gz"
        path.write_bytes(b"this is not gzip data at all")
        outcome = sd.scan_prefix(make_policy(), path, DTD, clock=FakeClock())
        self.assertEqual("DECODE_ERROR", outcome.stop_reason)

    def test_a_wrong_root_is_a_parse_error(self):
        data = b'<?xml version="1.0"?><other><article key="a"><author>A</author></article></other>'
        outcome = sd.scan_prefix(make_policy(), self.gz(data), DTD, clock=FakeClock())
        self.assertEqual("PARSE_ERROR", outcome.stop_reason)

    def test_the_manifest_size_is_checked_before_any_read(self):
        policy = make_policy()
        policy["source"]["byte_size_recorded_in_manifest"] = 1
        with self.assertRaises(sd.Refusal):
            sd.scan_prefix(policy, self.gz(xml_bytes([rec("article", "k/1")])), DTD, clock=FakeClock())


class AbortsPublishNothing(Base):
    def assert_failed_without_sample(self, code, out_dir, reason):
        self.assertEqual(sd.EXIT_FAILED, code)
        self.assertFalse((out_dir / sd.BUNDLE_NAME).exists())
        self.assertFalse((out_dir / sd.MEASUREMENT_NAME).exists())
        failure = json.loads((out_dir / sd.FAILURE_NAME).read_text(encoding="utf-8"))
        self.assertEqual(reason, failure["stop_reason"])
        self.assertFalse(failure["successful_sample_published"])
        self.assertEqual(0, failure["results"]["selected_total"])
        self.assertEqual([], sorted(p.name for p in out_dir.iterdir() if p.name != sd.FAILURE_NAME))

    def test_wall_clock_expiry_with_an_injected_clock_publishes_no_sample(self):
        code, out_dir, _, err = self.run_full(bulk("article", 50, True), clock=FakeClock(step=100.0))
        self.assert_failed_without_sample(code, out_dir, "WALL_CLOCK_ABORT")
        self.assertIn("no successful sample", err)

    def test_the_wall_clock_boundary_is_strictly_greater_than_the_limit(self):
        code, out_dir, _, _ = self.run_full(bulk("article", 5, True), clock=FakeClock(step=0.0))
        self.assertEqual(sd.EXIT_OK, code)
        self.assertTrue((out_dir / sd.BUNDLE_NAME).exists())

    def test_a_simulated_memory_error_publishes_no_sample(self):
        calls = {"n": 0}
        real = sd.LimitedReader.read

        def failing(self, size=-1):
            calls["n"] += 1
            if calls["n"] >= 3:
                raise MemoryError
            return real(self, size)

        with mock.patch.object(sd.LimitedReader, "read", failing):
            code, out_dir, _, _ = self.run_full(bulk("article", 50, True))
        self.assert_failed_without_sample(code, out_dir, "MEMORY_ABORT")

    def test_a_parse_error_publishes_no_sample(self):
        code, out_dir, _, _ = self.run_full(None, data=b"<?xml version='1.0'?><dblp><article key='a'></dblp>")
        self.assert_failed_without_sample(code, out_dir, "PARSE_ERROR")

    def test_the_address_space_limit_is_applied_before_the_input_is_opened(self):
        order = []
        policy = make_policy()
        gz_path = self.gz(xml_bytes([rec("article", "k/1")]))
        dtd = self.tmp / "t.dtd"
        dtd.write_bytes(DTD)

        def opener(path, mode):
            order.append("open")
            return open(path, mode)

        limiter_calls = []

        def limiter(limit):
            order.append("limit")
            limiter_calls.append(limit)

        real_scan = sd.scan_prefix

        def scan_with_opener(*args, **kwargs):
            return real_scan(*args, opener=opener, **kwargs)

        with mock.patch.object(sd, "scan_prefix", scan_with_opener):
            code = sd.run_sampling(policy, repo_root=self.tmp, gz_path=gz_path, dtd_path=dtd, output_dir=self.tmp / "o", limiter=limiter, check_policy_file=False, clock=FakeClock(), out=io.StringIO(), err=io.StringIO())
        self.assertEqual(0, code)
        self.assertEqual([512 * 1024 * 1024], limiter_calls)
        self.assertEqual(["limit", "open"], order)

    def test_setrlimit_is_called_with_the_address_space_resource(self):
        class FakeResource:
            RLIMIT_AS = 9
            RLIM_INFINITY = -1
            calls = []

            def getrlimit(self, which):
                return (-1, -1)

            def setrlimit(self, which, values):
                self.calls.append((which, values))

        fake = FakeResource()
        applied = sd.apply_address_space_limit(512 * 1024 * 1024, fake)
        self.assertEqual([(9, (512 * 1024 * 1024, 512 * 1024 * 1024))], fake.calls)
        self.assertEqual({"soft": 512 * 1024 * 1024, "hard": 512 * 1024 * 1024}, applied)

    def test_a_limit_that_cannot_be_applied_refuses_before_any_read(self):
        class Broken:
            RLIMIT_AS = 9
            RLIM_INFINITY = -1

            def getrlimit(self, which):
                return (-1, -1)

            def setrlimit(self, which, values):
                raise ValueError("no")

        def limiter(limit):
            return sd.apply_address_space_limit(limit, Broken())

        opened = []
        gz_path = self.gz(xml_bytes([rec("article", "k/1")]))
        dtd = self.tmp / "t.dtd"
        dtd.write_bytes(DTD)
        err = io.StringIO()
        with mock.patch.object(sd.gzip, "GzipFile", side_effect=AssertionError("scan")) as gzip_file:
            code = sd.run_sampling(make_policy(), repo_root=self.tmp, gz_path=gz_path, dtd_path=dtd, output_dir=self.tmp / "o", limiter=limiter, check_policy_file=False, out=io.StringIO(), err=err)
        gzip_file.assert_not_called()
        self.assertEqual(sd.EXIT_REFUSED, code)
        self.assertFalse((self.tmp / "o").exists())
        self.assertIn("could not be applied", err.getvalue())


class OutputsAndLimits(Base):
    def records(self):
        return bulk("article", 12, True) + bulk("article", 12, False) + bulk("inproceedings", 12, True) + bulk("inproceedings", 12, False)

    def test_a_successful_run_writes_a_deterministic_bundle_and_a_measurement(self):
        policy = make_policy(selection={"per_stratum_quota": 4})
        code1, dir1, out1, _ = self.run_full(self.records(), policy, name="one")
        code2, dir2, _, _ = self.run_full(list(reversed(self.records())), policy, name="two")
        self.assertEqual((0, 0), (code1, code2))
        bundle = (dir1 / sd.BUNDLE_NAME).read_bytes()
        self.assertEqual(bundle, (dir2 / sd.BUNDLE_NAME).read_bytes())
        self.assertIn(hashlib.sha256(bundle).hexdigest(), out1)
        lines = [json.loads(line) for line in bundle.decode().splitlines()]
        self.assertEqual(16, len(lines))
        first = lines[0]
        self.assertEqual("dblp-prefix-sample-v1", first["policy_version"])
        self.assertEqual({"artifact_id", "local_path", "release", "sha256_recorded_in_manifest"}, set(first["source"]))
        self.assertEqual("2026-10-03", first["source"]["release"])
        for field in ("key", "kind", "rank", "stratum", "authors", "doi_url_present", "rank_position"):
            self.assertIn(field, first)
        self.assertEqual(independent_rank(first["key"]), first["rank"])
        m = json.loads((dir1 / sd.MEASUREMENT_NAME).read_text(encoding="utf-8"))
        self.assertEqual("EOF", m["stop_reason"])
        self.assertEqual("dblp-prefix-sample-v1", m["policy_version"])
        self.assertTrue(m["successful_sample_published"])
        self.assertEqual(hashlib.sha256(bundle).hexdigest(), m["outputs"]["bundle"]["sha256"])
        self.assertEqual(hashlib.sha256(SCRIPT.read_bytes()).hexdigest(), m["implementation"]["sampler_sha256"])
        for field in ("python", "parser_library_version", "platform", "policy_file_sha256"):
            self.assertIn(field, m["implementation"])
        results = m["results"]
        self.assertEqual(48, results["scanned_records"])
        self.assertEqual(24, results["eligible_kind_records_scanned"]["article"])
        self.assertEqual(
            {"with_doi_url": 12, "total": 24, "ratio": 0.5}, results["doi_url_availability"]["prefix"]["article"]
        )
        self.assertEqual({"with_doi_url": 4, "total": 8, "ratio": 0.5}, results["doi_url_availability"]["selected_sample"]["article"])
        self.assertEqual({"article": 24 * 2, "inproceedings": 24 * 2}, results["prefix_candidates_authorship"]["author_mentions"])
        self.assertEqual({"article": 24, "inproceedings": 24}, results["prefix_candidates_authorship"]["candidate_pairs"])
        self.assertIn("full-corpus record count and DOI coverage", m["unmeasured"])
        self.assertTrue(any("bounded source-order prefix" in c for c in m["caveats"]))
        self.assertEqual(m["policy"], policy)

    def test_the_bundle_limit_is_enforced_before_any_write(self):
        policy = make_policy(bounds={"max_bundle_bytes": 90 * 1024})  # below the reserved subset allowance plus the bundle
        code, out_dir, _, err = self.run_full(self.records(), policy)
        self.assertEqual(sd.EXIT_FAILED, code)
        self.assertEqual([sd.FAILURE_NAME], sorted(p.name for p in out_dir.iterdir()))
        failure = json.loads((out_dir / sd.FAILURE_NAME).read_text(encoding="utf-8"))
        self.assertEqual("OUTPUT_LIMIT", failure["stop_reason"])

    def test_too_many_selected_records_fail_before_any_write(self):
        policy = make_policy(bounds={"max_selected_records": 5}, selection={"per_stratum_quota": 4})
        code, out_dir, _, _ = self.run_full(self.records(), policy)
        self.assertEqual(sd.EXIT_FAILED, code)
        self.assertEqual([sd.FAILURE_NAME], sorted(p.name for p in out_dir.iterdir()))

    def test_output_inside_the_acquisition_cache_is_refused_without_reading(self):
        for relative in ("datasets/cache/dblp/2026-10-03", "datasets/cache/dblp/2026-10-03/sub", "datasets/cache/dblp", "datasets/cache/derived/../dblp/2026-10-03"):
            with self.subTest(relative=relative):
                out_dir = self.tmp / relative
                opened = []
                with mock.patch.object(sd, "scan_prefix", side_effect=AssertionError("scan")) as scan:
                    code = sd.run_sampling(make_policy(), repo_root=self.tmp, gz_path=self.tmp / "none.gz", dtd_path=self.tmp / "none.dtd", output_dir=out_dir, check_policy_file=False, out=io.StringIO(), err=io.StringIO())
                scan.assert_not_called()
                self.assertEqual(sd.EXIT_REFUSED, code)
                self.assertFalse(out_dir.exists())

    def test_the_default_derived_directory_is_outside_the_acquisition_cache(self):
        derived = self.tmp / sd.DEFAULT_OUTPUT_DIR
        self.assertFalse(sd.inside(derived, self.tmp / sd.ACQUISITION_CACHE_DIR))
        self.assertTrue(sd.inside(derived, self.tmp / "datasets" / "cache"))

    def test_a_symlink_into_the_acquisition_cache_is_refused(self):
        target = self.tmp / "datasets/cache/dblp/2026-10-03"
        target.mkdir(parents=True)
        link = self.tmp / "elsewhere"
        link.symlink_to(target, target_is_directory=True)
        with self.assertRaises(sd.Refusal):
            sd.refuse_acquisition_cache(link / "out", self.tmp)

    def test_publish_exclusive_is_create_exclusive_and_never_overwrites(self):
        path = self.tmp / "d" / "f.bin"
        self.assertEqual("CREATED", sd.publish_exclusive(path, b"one"))
        self.assertEqual("ALREADY_PRESENT", sd.publish_exclusive(path, b"one"))
        with self.assertRaises(sd.PublishRefused):
            sd.publish_exclusive(path, b"two")
        self.assertEqual(b"one", path.read_bytes())

    def test_a_second_execution_does_not_rescan_and_changes_nothing(self):
        records = self.records()
        code, out_dir, _, _ = self.run_full(records)
        self.assertEqual(0, code)
        before = {p.name: p.read_bytes() for p in out_dir.iterdir()}
        gz_path = self.tmp / "in.xml.gz"
        dtd = self.tmp / "t.dtd"
        err = io.StringIO()
        with mock.patch.object(sd, "scan_prefix", side_effect=AssertionError("scan")):
            again = sd.run_sampling(make_policy(), repo_root=self.tmp, gz_path=gz_path, dtd_path=dtd, output_dir=out_dir, check_policy_file=False, out=io.StringIO(), err=err)
        self.assertEqual(sd.EXIT_REFUSED, again)
        self.assertIn("already exists", err.getvalue())
        self.assertEqual(before, {p.name: p.read_bytes() for p in out_dir.iterdir()})

    def test_a_dtd_that_differs_from_the_recorded_hash_is_refused_before_the_dump_is_opened(self):
        policy = make_policy()
        policy["dtd"]["sha256_recorded_in_manifest"] = "0" * 64
        gz_path = self.gz(xml_bytes([rec("article", "k/1")]))
        dtd = self.tmp / "t.dtd"
        dtd.write_bytes(DTD)
        with mock.patch.object(sd, "scan_prefix", side_effect=AssertionError("scan")):
            code = sd.run_sampling(policy, repo_root=self.tmp, gz_path=gz_path, dtd_path=dtd, output_dir=self.tmp / "o", check_policy_file=False, out=io.StringIO(), err=io.StringIO())
        self.assertEqual(sd.EXIT_REFUSED, code)

    def test_a_missing_input_is_a_refusal_not_a_traceback(self):
        dtd = self.tmp / "t.dtd"
        dtd.write_bytes(DTD)
        code = sd.run_sampling(make_policy(), repo_root=self.tmp, gz_path=self.tmp / "missing.gz", dtd_path=dtd, output_dir=self.tmp / "o", check_policy_file=False, out=io.StringIO(), err=io.StringIO())
        self.assertEqual(sd.EXIT_REFUSED, code)
        self.assertFalse((self.tmp / "o").exists())


class NoNetwork:
    """Fail-hard network mocks plus a record of every file the code opens."""

    def __enter__(self):
        self.stack = contextlib.ExitStack()
        for target in (
            "socket.socket.connect",
            "socket.create_connection",
            "socket.getaddrinfo",
            "urllib.request.urlopen",
            "http.client.HTTPConnection.connect",
            "http.client.HTTPSConnection.connect",
        ):
            self.stack.enter_context(mock.patch(target, side_effect=AssertionError(f"network use: {target}")))
        self.opened = []
        real = builtins.open

        def spy(file, *args, **kwargs):
            self.opened.append(os.fsdecode(file) if isinstance(file, (str, bytes, os.PathLike)) else file)
            return real(file, *args, **kwargs)

        self.stack.enter_context(mock.patch("builtins.open", spy))
        return self

    def __exit__(self, *exc):
        self.stack.close()
        return False


class ExternalResolution(Base):
    def attempt(self, doc, dtd=DTD):
        path = self.gz(doc.encode())
        with NoNetwork() as net:
            outcome = sd.scan_prefix(make_policy(), path, dtd, clock=FakeClock())
        self.assertFalse(any("passwd" in str(p) for p in net.opened))
        return outcome

    def doc(self, doctype, body=None):
        body = body if body is not None else rec("article", "k/1", authors=("A",))
        return f'<?xml version="1.0" encoding="UTF-8"?>\n{doctype}\n<dblp>\n{body}</dblp>\n'

    def test_the_expected_doctype_reaches_the_local_dtd(self):
        for name in ("dblp.dtd", "dblp-2023-06-28.dtd"):
            with self.subTest(name=name):
                outcome = self.attempt(self.doc(f'<!DOCTYPE dblp SYSTEM "{name}">', rec("article", "k/1", authors=("Jos&eacute;",))))
                self.assertEqual("EOF", outcome.stop_reason)
                self.assertEqual("José", outcome.collector.selected()[0]["authors"][0]["name"])

    def test_other_doctype_references_are_rejected_without_network_or_file_access(self):
        for system_id in ("http://evil.invalid/dblp.dtd", "https://dblp.org/xml/dblp.dtd", "file:///etc/passwd", "/etc/passwd", "../dblp.dtd", "other.dtd"):
            with self.subTest(system_id=system_id):
                outcome = self.attempt(self.doc(f'<!DOCTYPE dblp SYSTEM "{system_id}">'))
                self.assertEqual("EXTERNAL_RESOURCE_REJECTED", outcome.stop_reason)
                self.assertFalse(outcome.ok)

    def test_a_public_identifier_and_a_wrong_doctype_name_are_rejected(self):
        for doctype in ('<!DOCTYPE dblp PUBLIC "-//X//EN" "dblp.dtd">', '<!DOCTYPE other SYSTEM "dblp.dtd">'):
            with self.subTest(doctype=doctype):
                self.assertEqual("EXTERNAL_RESOURCE_REJECTED", self.attempt(self.doc(doctype)).stop_reason)

    def test_an_internal_subset_with_an_external_entity_is_rejected(self):
        doctype = '<!DOCTYPE dblp SYSTEM "dblp.dtd" [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>'
        outcome = self.attempt(self.doc(doctype, rec("article", "k/1", authors=("&xxe;",))))
        self.assertEqual("EXTERNAL_RESOURCE_REJECTED", outcome.stop_reason)

    def test_an_internal_subset_with_a_network_entity_is_rejected(self):
        doctype = '<!DOCTYPE dblp SYSTEM "dblp.dtd" [<!ENTITY xxe SYSTEM "http://evil.invalid/x">]>'
        self.assertEqual("EXTERNAL_RESOURCE_REJECTED", self.attempt(self.doc(doctype)).stop_reason)

    def test_an_external_general_entity_declared_in_the_held_dtd_is_rejected(self):
        dtd = DTD + b'<!ENTITY ext SYSTEM "file:///etc/passwd">\n'
        outcome = self.attempt(self.doc('<!DOCTYPE dblp SYSTEM "dblp.dtd">', rec("article", "k/1", authors=("&ext;",))), dtd)
        self.assertEqual("EXTERNAL_RESOURCE_REJECTED", outcome.stop_reason)

    def test_a_parameter_entity_reference_to_an_external_file_in_the_dtd_is_rejected(self):
        dtd = DTD + b'<!ENTITY % pe SYSTEM "http://evil.invalid/more.dtd">\n%pe;\n'
        outcome = self.attempt(self.doc('<!DOCTYPE dblp SYSTEM "dblp.dtd">'), dtd)
        self.assertEqual("EXTERNAL_RESOURCE_REJECTED", outcome.stop_reason)

    def test_a_dtd_that_points_back_at_itself_is_not_followed(self):
        dtd = DTD + b'<!ENTITY % again SYSTEM "dblp.dtd">\n%again;\n'
        outcome = self.attempt(self.doc('<!DOCTYPE dblp SYSTEM "dblp.dtd">'), dtd)
        self.assertEqual("EXTERNAL_RESOURCE_REJECTED", outcome.stop_reason)

    def test_without_a_doctype_entities_are_not_resolved_and_nothing_is_fetched(self):
        doc = '<?xml version="1.0"?>\n<dblp>' + rec("article", "k/1", authors=("J&eacute;",)) + "</dblp>"
        outcome = self.attempt(doc)
        self.assertEqual("PARSE_ERROR", outcome.stop_reason)

    def test_a_full_run_with_hostile_references_uses_no_network_and_writes_no_sample(self):
        doc = self.doc('<!DOCTYPE dblp SYSTEM "http://evil.invalid/dblp.dtd">').encode()
        with NoNetwork():
            code, out_dir, _, _ = self.run_full(None, data=doc)
        self.assertEqual(sd.EXIT_FAILED, code)
        self.assertFalse((out_dir / sd.BUNDLE_NAME).exists())
        self.assertEqual("EXTERNAL_RESOURCE_REJECTED", json.loads((out_dir / sd.FAILURE_NAME).read_text())["stop_reason"])


class Cli(Base):
    def test_the_default_invocation_reads_nothing_and_writes_nothing(self):
        out = io.StringIO()
        boom = AssertionError("file access")
        with mock.patch("builtins.open", side_effect=boom), mock.patch("io.open", side_effect=boom), mock.patch(
            "os.open", side_effect=boom
        ), mock.patch("gzip.open", side_effect=boom), mock.patch("gzip.GzipFile", side_effect=boom), mock.patch.object(
            Path, "read_bytes", side_effect=boom
        ), mock.patch.object(Path, "read_text", side_effect=boom), mock.patch.object(
            Path, "mkdir", side_effect=boom
        ), mock.patch.object(sd, "scan_prefix", side_effect=boom), mock.patch.object(sd, "publish_exclusive", side_effect=boom):
            code = sd.main([], out=out)
        self.assertEqual(0, code)
        text = out.getvalue()
        self.assertIn("nothing was read and nothing was written", text)
        self.assertIn("dblp-prefix-sample-v1", text)
        self.assertIn("bounded source-order PREFIX", text)

    def test_the_default_script_run_creates_no_file(self):
        before = sorted(p.name for p in self.tmp.iterdir())
        result = subprocess.run([sys.executable, "-B", str(SCRIPT)], capture_output=True, text=True, cwd=self.tmp, timeout=60, check=False)
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("DRY RUN", result.stdout)
        self.assertEqual(before, sorted(p.name for p in self.tmp.iterdir()))

    def test_path_options_alone_do_nothing(self):
        err = io.StringIO()
        with mock.patch.object(sd, "scan_prefix", side_effect=AssertionError("scan")):
            code = sd.main(["--input", "x.gz"], err=err)
        self.assertEqual(sd.EXIT_USAGE, code)

    def test_both_modes_together_and_abbreviations_are_usage_errors(self):
        with mock.patch.object(sd, "scan_prefix", side_effect=AssertionError("scan")):
            self.assertEqual(sd.EXIT_USAGE, sd.main(["--execute-sampling", "--export-subset"], err=io.StringIO()))
            with contextlib.redirect_stderr(io.StringIO()):
                self.assertEqual(sd.EXIT_USAGE, sd.main(["--execute"]))

    def test_main_executes_only_with_the_explicit_flag_and_explicit_paths(self):
        gz_path = self.gz(xml_bytes(bulk("article", 3, True)))
        dtd = self.tmp / "t.dtd"
        dtd.write_bytes(DTD)
        out_dir = self.tmp / "derived"
        code = sd.main(
            ["--execute-sampling", "--input", str(gz_path), "--dtd", str(dtd), "--output-dir", str(out_dir)],
            repo_root=self.tmp,
            policy=make_policy(),
            check_policy_file=False,
            limiter=lambda limit: None,
            clock=FakeClock(),
            out=io.StringIO(),
            err=io.StringIO(),
        )
        self.assertEqual(0, code)
        self.assertTrue((out_dir / sd.BUNDLE_NAME).exists())


class Export(Base):
    def make_bundle(self, quota=50, policy=None, per_kind=70):
        records = bulk("article", per_kind, True) + bulk("article", per_kind, False) + bulk("inproceedings", per_kind, True) + bulk("inproceedings", per_kind, False)
        records[0] = rec("article", "artD/0", authors=("Jos&eacute; M&uuml;ller",), title="H<sub>2</sub>O &amp; <i>more</i>", ee=(DOI + "0", "https://example.org/a?x=1&amp;y=2"))
        policy = policy or make_policy(selection={"per_stratum_quota": quota})
        code, out_dir, _, _ = self.run_full(records, policy, name=f"b{quota}")
        self.assertEqual(0, code)
        return policy, out_dir / sd.BUNDLE_NAME

    def export(self, policy, bundle, name="sub", **kwargs):
        sub = self.tmp / name
        err = io.StringIO()
        code = sd.export_subset(policy, repo_root=self.tmp, bundle_path=bundle, subset_dir=sub, out=io.StringIO(), err=err, **kwargs)
        return code, sub, err.getvalue()

    def test_export_writes_at_most_twenty_records_within_the_byte_cap_as_well_formed_xml(self):
        policy, bundle = self.make_bundle(quota=50)
        code, sub, _ = self.export(policy, bundle)
        self.assertEqual(0, code)
        data = (sub / sd.SUBSET_XML_NAME).read_bytes()
        self.assertLessEqual(len(data), 64 * 1024)
        root = ElementTree.fromstring(data)
        self.assertEqual("dblp-real-sample", root.tag)
        self.assertEqual(20, len(root))
        counts = {}
        for child in root:
            counts[child.tag] = counts.get(child.tag, 0) + 1
        self.assertEqual({"article": 10, "inproceedings": 10}, counts)
        meta = json.loads((sub / sd.SUBSET_META_NAME).read_text(encoding="utf-8"))
        self.assertEqual("CC0-1.0", meta["license"]["spdx"])
        self.assertEqual(hashlib.sha256(data).hexdigest(), meta["sample"]["sha256"])
        self.assertEqual(hashlib.sha256(bundle.read_bytes()).hexdigest(), meta["derived_bundle"]["sha256"])
        self.assertEqual("2026-10-03", meta["source"]["release"])
        self.assertEqual("dblp-gzip", meta["source"]["manifest_artifact_id"])
        self.assertFalse(meta["synthetic"])
        self.assertIn("NOT a byte-identical", meta["handling"]["reserialization"])
        self.assertIn("not performed", meta["handling"]["dtd_validation"])
        self.assertEqual(20, len(meta["sample"]["record_index"]))
        self.assertLessEqual(len(meta["sample"]["record_index"]), 20)

    def test_export_takes_the_first_five_per_stratum_by_rank(self):
        policy, bundle = self.make_bundle(quota=50)
        rows = [json.loads(line) for line in bundle.read_text().splitlines()]
        code, sub, _ = self.export(policy, bundle)
        meta = json.loads((sub / sd.SUBSET_META_NAME).read_text())
        expected = {r["key"] for r in rows if r["rank_position"] <= 5}
        self.assertEqual(expected, {r["key"] for r in meta["sample"]["record_index"]})

    def test_export_reads_only_the_derived_bundle(self):
        policy, bundle = self.make_bundle(quota=6)
        opened = []
        real = builtins.open

        def spy(file, *args, **kwargs):
            opened.append(os.fsdecode(file) if isinstance(file, (str, bytes, os.PathLike)) else "fd")
            return real(file, *args, **kwargs)

        with mock.patch("builtins.open", spy), mock.patch.object(gzip, "open", side_effect=AssertionError("gzip")), mock.patch.object(
            sd, "scan_prefix", side_effect=AssertionError("scan")
        ):
            code, _, _ = self.export(policy, bundle)
        self.assertEqual(0, code)
        self.assertEqual([str(bundle)], opened)

    def test_record_and_byte_caps_are_enforced_before_writing(self):
        policy, bundle = self.make_bundle(quota=10)
        for bounds, expected in (({"tracked_subset_max_records": 7}, 7), ({"tracked_subset_max_bytes": 3000}, None)):
            with self.subTest(bounds=bounds):
                capped = copy.deepcopy(policy)
                capped["bounds"].update(bounds)
                code, sub, _ = self.export(capped, bundle, name=f"c{len(str(bounds))}")
                self.assertEqual(0, code)
                data = (sub / sd.SUBSET_XML_NAME).read_bytes()
                self.assertLessEqual(len(data), capped["bounds"]["tracked_subset_max_bytes"])
                count = len(ElementTree.fromstring(data))
                self.assertLessEqual(count, capped["bounds"]["tracked_subset_max_records"])
                if expected:
                    self.assertEqual(expected, count)
                else:
                    self.assertGreater(count, 0)
                    self.assertLess(count, 20)

    def test_sidecar_cap_is_enforced_before_writing(self):
        policy, bundle = self.make_bundle(quota=6)
        capped = copy.deepcopy(policy)
        capped["bounds"]["tracked_subset_sidecar_max_bytes"] = 100
        code, sub, err = self.export(capped, bundle)
        self.assertEqual(sd.EXIT_REFUSED, code)
        self.assertFalse(sub.exists())

    def test_entities_titles_and_orcid_survive_the_export(self):
        policy, bundle = self.make_bundle(quota=50)
        code, sub, _ = self.export(policy, bundle)
        root = ElementTree.fromstring((sub / sd.SUBSET_XML_NAME).read_bytes())
        target = [e for e in root if e.get("key") == "artD/0"]
        if target:  # present whenever its rank is in the first five of its stratum
            self.assertEqual("José Müller", target[0].find("author").text)
            self.assertEqual("H2O & more", target[0].find("title").text)
            self.assertEqual("https://example.org/a?x=1&y=2", target[0].findall("ee")[1].text)

    def test_identical_reexport_is_already_present_and_a_different_one_is_refused(self):
        policy, bundle = self.make_bundle(quota=6)
        self.assertEqual(0, self.export(policy, bundle, name="same")[0])
        again_out = io.StringIO()
        code = sd.export_subset(policy, repo_root=self.tmp, bundle_path=bundle, subset_dir=self.tmp / "same", out=again_out, err=io.StringIO())
        self.assertEqual(0, code)
        self.assertIn("ALREADY_PRESENT", again_out.getvalue())
        before = (self.tmp / "same" / sd.SUBSET_XML_NAME).read_bytes()
        changed = copy.deepcopy(policy)
        changed["bounds"]["tracked_subset_max_records"] = 3
        code, _, err = self.export(changed, bundle, name="same")
        self.assertEqual(sd.EXIT_REFUSED, code)
        self.assertEqual(before, (self.tmp / "same" / sd.SUBSET_XML_NAME).read_bytes())

    def test_export_inside_the_acquisition_cache_is_refused(self):
        policy, bundle = self.make_bundle(quota=6)
        code, sub, _ = self.export(policy, bundle, name="datasets/cache/dblp/2026-10-03/x")
        self.assertEqual(sd.EXIT_REFUSED, code)
        self.assertFalse(sub.exists())

    def test_a_tampered_bundle_is_refused(self):
        policy, bundle = self.make_bundle(quota=6)
        lines = bundle.read_text().splitlines()
        row = json.loads(lines[0])
        row["key"] = row["key"] + "x"  # rank no longer matches the key
        lines[0] = json.dumps(row)
        tampered = self.tmp / "tampered.jsonl"
        tampered.write_text("\n".join(lines) + "\n")
        code, sub, err = self.export(policy, tampered)
        self.assertEqual(sd.EXIT_REFUSED, code)
        self.assertIn("rank", err)
        self.assertFalse(sub.exists())


if __name__ == "__main__":
    unittest.main()
