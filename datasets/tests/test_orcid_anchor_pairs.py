"""Work order 4K-ATTR-DSE-9 task 2: the eligible (iD, anchor DOI) pair count (count_orcid_anchor_pairs.py, rule orcid-anchor-pairs-v1).

The real-tree cases read only the five pinned tracked inputs through the unchanged cohort selector. The rule cases use SYNTHETIC
assertions built in memory (labelled SYNTHETIC below); they hold no real iD or DOI. No case prints an iD, an iD hash or a DOI.
"""
from __future__ import annotations

import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import contextlib
import io
import json
import re
import unittest
from unittest import mock

import dataset_test_support as support

import count_orcid_anchor_pairs as pairs_tool
import select_orcid_anchor_cohort as cohort_rules

base = cohort_rules.base

# SYNTHETIC values only: not iDs and not DOIs of any real record.
SYN_ID_A, SYN_ID_B, SYN_ID_C = "SYNTHETIC-ID-A", "SYNTHETIC-ID-B", "SYNTHETIC-ID-C"
SYN_ANCHOR_1, SYN_ANCHOR_2, SYN_OTHER = "10.0000/synthetic.anchor.1", "10.0000/synthetic.anchor.2", "10.0000/synthetic.other"

ORCID_SHAPE = re.compile(r"[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]")
DOI_SHAPE = re.compile(r"10\.[0-9]{4,9}/")
HEX_RUN = re.compile(r"[0-9a-f]{12,}")


def synthetic(orcid_id, doi, source="dblp", role="author", record_type="inproceedings"):
    """A SYNTHETIC assertion in the 4I shape."""
    return base.Assertion(orcid_id, source, "SYNTHETIC", 1, "synthetic", role, 0 if role == "author" else None, doi,
                          "synthetic-work", record_type if source == "dblp" else None, "attribute")


class PairRuleOnSyntheticAssertions(unittest.TestCase):
    """SYNTHETIC: the counting rule itself, isolated from the real inputs."""

    anchors = frozenset({SYN_ANCHOR_1, SYN_ANCHOR_2})

    def count(self, assertions, members=(SYN_ID_A, SYN_ID_B), basis_only=False):
        return len(pairs_tool.pair_set(assertions, members, self.anchors, basis_only))

    def test_each_distinct_pair_counts_once_across_assertions_and_sources(self):
        assertions = [synthetic(SYN_ID_A, SYN_ANCHOR_1), synthetic(SYN_ID_A, SYN_ANCHOR_1),
                      synthetic(SYN_ID_A, SYN_ANCHOR_1, source="crossref"), synthetic(SYN_ID_A, SYN_ANCHOR_1, source="openalex")]
        self.assertEqual(1, self.count(assertions))

    def test_a_doi_is_normalized_before_the_anchor_test(self):
        assertions = [synthetic(SYN_ID_A, "https://doi.org/10.0000/SYNTHETIC.ANCHOR.1"), synthetic(SYN_ID_A, SYN_ANCHOR_1)]
        self.assertEqual(1, self.count(assertions))

    def test_a_non_anchor_doi_a_missing_doi_and_a_non_member_do_not_count(self):
        assertions = [synthetic(SYN_ID_A, SYN_OTHER), synthetic(SYN_ID_A, None), synthetic(SYN_ID_C, SYN_ANCHOR_1)]
        self.assertEqual(0, self.count(assertions))

    def test_one_id_on_two_anchors_gives_two_pairs(self):
        assertions = [synthetic(SYN_ID_A, SYN_ANCHOR_1), synthetic(SYN_ID_A, SYN_ANCHOR_2, source="crossref")]
        self.assertEqual(2, self.count(assertions))
        self.assertEqual(1, self.count(assertions, basis_only=True))

    def test_the_basis_is_a_dblp_author_on_an_accepted_record_type(self):
        for item, expected in ((synthetic(SYN_ID_A, SYN_ANCHOR_1), 1),
                               (synthetic(SYN_ID_A, SYN_ANCHOR_1, role="editor"), 0),
                               (synthetic(SYN_ID_A, SYN_ANCHOR_1, record_type="data"), 0),
                               (synthetic(SYN_ID_A, SYN_ANCHOR_1, source="crossref"), 0),
                               (synthetic(SYN_ID_A, SYN_ANCHOR_1, source="openalex"), 0)):
            with self.subTest(source=item.source, role=item.role, record_type=item.record_type):
                self.assertEqual(expected, self.count([item], basis_only=True))
                self.assertEqual(1, self.count([item]))

    def test_a_member_without_a_basis_pair_refuses(self):
        assertions = [synthetic(SYN_ID_A, SYN_ANCHOR_1), synthetic(SYN_ID_B, SYN_ANCHOR_2, source="openalex")]
        with self.assertRaises(cohort_rules.Refusal):
            pairs_tool.summarize(assertions, [SYN_ID_A, SYN_ID_B], self.anchors)

    def test_the_summary_counts(self):
        assertions = [synthetic(SYN_ID_A, SYN_ANCHOR_1), synthetic(SYN_ID_A, SYN_ANCHOR_2, source="crossref"),
                      synthetic(SYN_ID_B, SYN_ANCHOR_1)]
        summary = pairs_tool.summarize(assertions, [SYN_ID_A, SYN_ID_B], self.anchors)
        self.assertEqual({"ids": 2, "pairs": 3, "basis_pairs": 2, "pairs_from_other_assertions_only": 1, "distinct_anchor_dois": 2,
                          "ids_by_pair_count": {"1": 1, "2": 1}}, summary)


class PairCountOnTheTrackedInputs(unittest.TestCase):
    """The real count, from the five pinned tracked inputs only. Asserted values, so the count is reproducible."""

    @classmethod
    def setUpClass(cls):
        cls.report = pairs_tool.count(support.REPO_ROOT)

    def test_the_frozen_cohort_has_exactly_12_pairs(self):
        self.assertEqual({"ids": 12, "pairs": 12, "basis_pairs": 12, "pairs_from_other_assertions_only": 0, "distinct_anchor_dois": 7,
                          "ids_by_pair_count": {"1": 12}}, self.report["cohort"])

    def test_the_eligible_set_has_exactly_14_pairs(self):
        self.assertEqual({"ids": 14, "pairs": 14, "basis_pairs": 14, "pairs_from_other_assertions_only": 0, "distinct_anchor_dois": 8,
                          "ids_by_pair_count": {"1": 14}}, self.report["eligible"])

    def test_the_scope_is_the_29_anchor_dois_and_the_frozen_cohort(self):
        self.assertEqual(29, self.report["anchor_dois"])
        self.assertTrue(self.report["cohort_frozen_match"])
        self.assertEqual("orcid-anchor-pairs-v1", self.report["rule_version"])

    def test_the_cli_prints_counts_only(self):
        for argv in ([], ["--json"]):
            out = io.StringIO()
            with self.subTest(argv=argv), contextlib.redirect_stdout(out):
                self.assertEqual(pairs_tool.EXIT_OK, pairs_tool.main(argv, repo_root=support.REPO_ROOT))
            text = out.getvalue()
            self.assertIn("12", text)
            self.assertEqual([], ORCID_SHAPE.findall(text), "an iD-shaped string was printed <no values>")
            self.assertEqual([], DOI_SHAPE.findall(text), "a DOI-shaped string was printed <no values>")
            self.assertEqual([], HEX_RUN.findall(text), "a hash or hash prefix was printed <no values>")
        report = json.loads(out.getvalue())
        self.assertEqual((12, 14), (report["cohort"]["pairs"], report["eligible"]["pairs"]))

    def test_a_selector_refusal_refuses_the_count(self):
        with mock.patch.object(cohort_rules, "recompute_and_verify", side_effect=cohort_rules.Refusal(["synthetic refusal"])):
            with contextlib.redirect_stderr(io.StringIO()) as err:
                self.assertEqual(pairs_tool.EXIT_REFUSED, pairs_tool.main([], repo_root=support.REPO_ROOT))
        self.assertIn("REFUSED", err.getvalue())

    def test_an_unknown_or_abbreviated_flag_is_a_usage_error(self):
        for argv in (["--bogus"], ["--js"]):
            with self.subTest(argv=argv), contextlib.redirect_stderr(io.StringIO()):
                self.assertEqual(pairs_tool.EXIT_USAGE, pairs_tool.main(argv, repo_root=support.REPO_ROOT))


if __name__ == "__main__":
    unittest.main()
