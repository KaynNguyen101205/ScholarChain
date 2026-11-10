"""Phase 3I (A2): the ORCID-string inventory of the TRACKED minimized API samples.

Recomputes the inventory from the tracked JSONL files and fails if datasets/schemas/orcid-sample-inventory.md drifts.
Reads only tracked files. Never reads datasets/cache and never opens a network connection.
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import json
import re
import unittest
from pathlib import Path
from unittest import mock

import dataset_test_support as support  # noqa: F401  (puts datasets/scripts on sys.path)

import inventory_sample_orcids as inv

REPO = Path(__file__).resolve().parents[2]
DOC = REPO / inv.OUTPUT_PATH


_NETWORK_TARGETS = ("socket.socket.connect", "socket.create_connection", "socket.getaddrinfo")


def _fail_network(*args, **kwargs):
    raise AssertionError("network use in the inventory")


class InventoryTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        patchers = [mock.patch(target, side_effect=_fail_network) for target in _NETWORK_TARGETS]
        for patcher in patchers:
            patcher.start()
        try:
            cls.inventory = inv.build_inventory(REPO)
            cls.text = inv.render_markdown(cls.inventory)
        finally:
            for patcher in reversed(patchers):
                patcher.stop()

    def test_the_markdown_equals_the_recomputed_text(self):
        self.assertEqual(self.text, DOC.read_text(encoding="utf-8"), "run inventory_sample_orcids.py --write")

    def test_the_embedded_json_equals_the_recomputed_inventory(self):
        block = re.search(r"```json\n(.*)\n```", DOC.read_text(encoding="utf-8"), re.S)
        self.assertIsNotNone(block)
        self.assertEqual(self.inventory, json.loads(block.group(1)))

    def test_the_recorded_counts(self):
        totals = self.inventory["totals"]
        self.assertEqual(32, totals["occurrences"])
        self.assertEqual(19, totals["unique_normalized"])
        self.assertEqual(32, totals["checksum_valid_occurrences"])
        self.assertEqual({"occurrences": 32, "unique_normalized": 19}, totals["by_provider"]["openalex"])
        self.assertEqual({"occurrences": 0, "unique_normalized": 0}, totals["by_provider"]["crossref"])

    def test_both_json_path_kinds_are_inventoried(self):
        kinds = {row["provider_and_path_kind"]: row["occurrences"] for row in self.inventory["counts_by_path_kind"]}
        self.assertEqual(13, kinds["openalex $.authorships[].author.orcid"])
        self.assertEqual(19, kinds["openalex $.authorships[].author.observed_orcids[]"])

    def test_every_occurrence_is_normalized_checksummed_and_associated(self):
        for item in self.inventory["occurrences"]:
            self.assertFalse(item["normalized_id"].startswith("http"))
            self.assertTrue(item["raw_string"].endswith(item["normalized_id"]))
            self.assertTrue(item["checksum_valid"], item)
            self.assertTrue(item["author_id"].startswith("https://openalex.org/A"))
            self.assertTrue(item["author_display_name"])
            self.assertTrue(item["doi"])

    def test_authors_with_several_candidates_are_listed_and_not_resolved(self):
        multi = {entry["author_id"]: entry for entry in self.inventory["authors_with_more_than_one_distinct_candidate"]}
        names = {n for entry in multi.values() for n in entry["display_names"]}
        self.assertEqual({"Haobo Wang", "Xiaofei Liao", "Yong Chen", "Jing Tao Yao"}, names)
        wang = [e for e in multi.values() if e["display_names"] == ["Haobo Wang"]][0]
        self.assertEqual(4, len(wang["distinct_candidates"]))
        for entry in multi.values():
            self.assertIn("UNRESOLVED", entry["status"])
            self.assertNotIn("chosen_id", entry)

    def test_the_sidecar_under_reporting_is_documented_with_the_six_extra_ids(self):
        gap = self.inventory["sidecar_discrepancy"]
        self.assertEqual(13, gap["sidecar_strings_listed"])
        self.assertEqual(6, len(gap["normalized_ids_in_inventory_not_in_sidecar"]))
        self.assertEqual([], gap["normalized_ids_in_sidecar_not_in_inventory"])
        self.assertIn("UNDER-REPORTS", self.text)

    def test_crossref_has_no_orcid_string(self):
        self.assertEqual([], [o for o in self.inventory["occurrences"] if o["provider"] == "crossref"])
        self.assertIn("NO ORCID string", self.text)

    def test_the_document_labels_the_strings_as_assertions(self):
        self.assertIn("PROVIDER ASSERTION", self.text)
        self.assertIn("not ORCID evidence", self.text)
        self.assertIn("not a verified identity", self.text)

    def test_checksum_function(self):
        self.assertTrue(inv.checksum_valid("0000-0002-3950-3209"))
        self.assertTrue(inv.checksum_valid("0000-0001-6302-813X"))
        self.assertFalse(inv.checksum_valid("0000-0002-3950-3208"))
        self.assertFalse(inv.checksum_valid("0000-0002-3950-320"))

    def test_the_script_does_not_touch_the_cache_or_the_network(self):
        source = Path(inv.__file__).read_text(encoding="utf-8")
        self.assertNotRegex(source, r"datasets/cache")
        self.assertNotRegex(source, r"(?m)^\s*(import|from)\s+(socket|ssl|http|urllib)")

    def test_check_mode_passes_on_the_tracked_document(self):
        self.assertEqual(0, inv.main(["--check"]))


if __name__ == "__main__":
    unittest.main()
