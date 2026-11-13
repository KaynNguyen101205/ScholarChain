"""Work order 5A-DS-FIELDS (record 810): the counts-only field-presence counter.

Uses small synthetic files in a temporary directory only. Never reads datasets/cache and never opens a network connection.
"""
import _egress_guard  # noqa: F401  (first statement: the runtime egress guard, _egress_guard/__init__.py)
import hashlib
import json
import tempfile
import unittest
from pathlib import Path

import dataset_test_support as support  # noqa: F401  (puts datasets/scripts on sys.path)

import count_field_presence as cfp

# A planted marker that must never reach the output: counts only, never values.
MARKER = "ZQXJ-PLANTED-VALUE-7731"

DBLP = f"""<?xml version="1.0" encoding="ISO-8859-1"?>
<!DOCTYPE dblp SYSTEM "dblp.dtd">
<dblp>
<!-- <article key="ignored/in/comment"><ee>https://arxiv.org/abs/0000.00000</ee></article> -->
<article mdate="2020-01-01" key="journals/corr/abs-{MARKER}" publtype="informal">
<author orcid="0000-0000-0000-000X">{MARKER} One</author><author>Two</author>
<title>T <i>x</i></title><journal>CoRR</journal><year>2020</year>
<ee type="oa">https://doi.org/10.48550/arXiv.{MARKER}</ee><ee>https://arxiv.org/abs/{MARKER}</ee>
<url>db/journals/corr/corr.html</url><cite>...</cite><cite>conf/x/Y</cite>
</article>
<inproceedings mdate="2020-01-01" key="conf/x/Y">
<author>Three</author><title>U</title><booktitle>X</booktitle><year>2020</year>
<ee>https://doi.org/10.1145/{MARKER}</ee><ee>https://github.com/{MARKER}/repo</ee><crossref>conf/x/2020</crossref>
</inproceedings>
<data mdate="2020-01-01" key="data/x/Z"><author>Four</author><ee>https://doi.org/10.5281/zenodo.{MARKER}</ee></data>
<www mdate="2020-01-01" key="homepages/x/y"><author orcid="0000-0000-0000-0001">Five</author><title>Home Page</title>
<note type="affiliation">{MARKER} University</note><url>https://example.org/{MARKER}</url></www>
</dblp>
""".encode("iso-8859-1")

OPENALEX = "\n".join(json.dumps(record) for record in (
    {"id": f"https://openalex.org/W{MARKER}", "doi": f"https://doi.org/10.1/{MARKER}",
     "ids": {"openalex": "W1", "doi": "d", "mag": "1"},
     "authorships": [{"author": {"id": "A1", "orcid": f"https://orcid.org/{MARKER}", "observed_orcids": ["o"]},
                      "raw_orcid": None, "institutions": [{"id": "I1", "ror": "r"}],
                      "raw_affiliation_strings": [MARKER], "affiliations": [{"raw_affiliation_string": MARKER}]},
                     {"author": {"id": None, "orcid": None, "observed_orcids": []}, "institutions": [],
                      "raw_affiliation_strings": [], "affiliations": []}],
     "primary_location": {"doi": "d", "landing_page_url": f"https://arxiv.org/abs/{MARKER}", "pdf_url": None,
                          "is_published": True, "is_accepted": False, "version": "publishedVersion",
                          "source": {"id": "S1", "display_name": MARKER, "issn_l": None, "is_core": True,
                                     "is_in_doaj": False, "listed_in": ["x"]}},
     "type": "article"},
    {"id": "https://openalex.org/W2", "doi": None, "ids": {"openalex": "W2", "arxiv": "a"}, "authorships": [],
     "primary_location": {"source": None}, "cited_by_count": 3, "referenced_works": [],
     "title": f"see https://zenodo.org/{MARKER}"},
)) + "\n"

CROSSREF = "\n".join(json.dumps(record, ensure_ascii=False) for record in (
    {"DOI": f"10.48550/arXiv.{MARKER}", "author": [{"given": MARKER, "ORCID": f"https://orcid.org/{MARKER}",
                                                    "authenticated-orcid": True, "affiliation": [{"name": MARKER}]},
                                                   {"family": "F", "affiliation": []}],
     "container-title": ["C"], "ISSN": [], "is-referenced-by-count": 0, "member": "1", "publisher": "P", "type": "t"},
    {"DOI": "10.1/x", "title": ["has separator"], "reference": [], "relation": {}},
)) + "\n"

ORCID_CSV = f"orcid,given-names,family-name\n0000-0000-0000-0001,{MARKER},Y\n"

ORCID_PROJECTION = json.dumps({
    "path": "0000-0000-0000-0001",
    "group": [{"work-summary": [{
        "external-ids": {"external-id": [{"external-id-type": "doi", "external-id-value": MARKER},
                                         {"external-id-type": "arxiv", "external-id-value": MARKER},
                                         {"external-id-type": "eid", "external-id-value": MARKER}]},
        "url": {"value": MARKER}, "journal-title": {"value": MARKER}, "visibility": "public",
        "source": {"source-orcid": {"path": "p"}, "source-client-id": None}}]}],
})


def _sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


class FieldPresenceTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)
        files = {
            "d.xml": ("dblp_xml", DBLP),
            "o.jsonl": ("openalex_jsonl", OPENALEX.encode()),
            "c.jsonl": ("crossref_jsonl", CROSSREF.encode()),
            "r.csv": ("orcid_csv", ORCID_CSV.encode()),
            "p.json": ("orcid_projection", ORCID_PROJECTION.encode()),
        }
        self.inputs = []
        for name, (kind, data) in files.items():
            (self.root / name).write_bytes(data)
            self.inputs.append((name, name, kind, True, _sha(data)))
        self.result = cfp.measure(self.root, self.inputs)
        self.by_id = {entry["id"]: entry for entry in self.result["inputs"]}

    def tearDown(self):
        self.tmp.cleanup()

    def counts(self, name):
        entry = self.by_id[name]
        self.assertEqual("COUNTED", entry["status"])
        return entry["counts"]

    def test_output_holds_no_value_from_the_data(self):
        rendered = cfp.render(self.result).decode("utf-8")
        self.assertNotIn(MARKER, rendered)
        self.assertNotIn("University", rendered)
        self.assertFalse(self.result["acquisition_performed"])

    def test_dblp_counts(self):
        c = self.counts("d.xml")
        self.assertEqual(4, c["records"])  # the commented-out record is not counted
        self.assertEqual(2, c["publication_records"])
        self.assertEqual(3, c["records_with_doi_ee"])  # article, inproceedings and the zenodo data record
        self.assertEqual(1, c["records_with_arxiv_doi_ee"])
        self.assertEqual(1, c["records_with_arxiv_link_in_ee_url_note_or_uri"])
        self.assertEqual(1, c["records_with_corr_key"])
        self.assertEqual(1, c["records_with_repo_github_link"])
        self.assertEqual(1, c["records_with_repo_zenodo_link"])
        self.assertEqual(2, c["records_with_any_repo_link"])
        self.assertEqual(1, c["publication_records_with_any_repo_link"])
        self.assertEqual(2, c["records_with_orcid_attr"])
        self.assertEqual(1, c["publication_records_with_orcid_attr"])
        self.assertEqual(5, c["author_elements"])
        self.assertEqual(2, c["author_elements_with_orcid_attr"])
        self.assertEqual(1, c["records_with_affiliation_note"])
        self.assertEqual(2, c["records_with_journal_or_booktitle"])
        self.assertEqual(1, c["records_with_cite"])
        self.assertEqual(2, c["cite_elements"])
        self.assertEqual(1, c["records_with_crossref_element"])
        self.assertEqual(1, c["records_with_publtype_informal"])
        self.assertEqual(1, c["records_with_typed_ee"])
        self.assertEqual(0, c["records_with_semantic_scholar_link"])

    def test_openalex_counts(self):
        c = self.counts("o.jsonl")
        self.assertEqual(2, c["records"])
        self.assertEqual(2, c["records_with_work_id"])
        self.assertEqual(1, c["records_with_doi"])
        self.assertEqual(1, c["records_with_ids_doi"])
        self.assertEqual(1, c["records_with_ids_arxiv"])
        self.assertEqual(1, c["records_with_other_ids_keys"])
        self.assertEqual(1, c["records_with_arxiv_in_landing_or_pdf_url"])
        self.assertEqual(2, c["authorships"])
        self.assertEqual(1, c["authorships_with_author_id"])
        self.assertEqual(1, c["authorships_with_author_orcid"])
        self.assertEqual(1, c["authorships_with_institutions"])
        self.assertEqual(1, c["institution_entries_with_ror"])
        self.assertEqual(1, c["records_with_source_id"])
        self.assertEqual(1, c["records_with_key_cited_by_count"])
        self.assertEqual(1, c["records_with_key_referenced_works"])
        self.assertEqual(0, c["records_with_key_related_works"])
        self.assertEqual(1, c["records_source_is_core_true"])
        self.assertEqual(1, c["records_primary_location_is_published_true"])
        self.assertEqual(0, c["records_primary_location_is_accepted_true"])
        self.assertEqual(1, c["records_matching_repo_zenodo_anywhere"])
        self.assertEqual(1, c["records_matching_arxiv_anywhere"])

    def test_crossref_counts_and_lf_only_line_split(self):
        c = self.counts("c.jsonl")
        self.assertEqual(2, c["records"])  # a U+2028 inside a string does not split the line
        self.assertEqual(1, c["records_with_arxiv_doi"])
        self.assertEqual(2, c["authors"])
        self.assertEqual(1, c["authors_with_orcid"])
        self.assertEqual(1, c["authors_with_authenticated_orcid_true"])
        self.assertEqual(1, c["authors_with_affiliation_name"])
        self.assertEqual(1, c["records_with_container_title"])
        self.assertEqual(0, c["records_with_issn"])
        self.assertEqual(1, c["records_with_key_is-referenced-by-count"])
        self.assertEqual(1, c["records_with_key_reference"])
        self.assertEqual(1, c["records_with_key_relation"])

    def test_orcid_counts(self):
        c = self.counts("r.csv")
        self.assertEqual((1, 3, 1, 1, 0), (c["records"], c["header_columns"], c["header_has_orcid"],
                                           c["records_with_orcid"], c["header_has_doi"]))
        p = self.counts("p.json")
        self.assertEqual(3, p["work_summary_external_ids"])
        self.assertEqual((1, 1, 1), (p["work_summary_external_ids_type_doi"], p["work_summary_external_ids_type_arxiv"],
                                     p["work_summary_external_ids_type_other"]))
        self.assertEqual(1, p["work_summaries_with_source_orcid"])
        self.assertEqual(0, p["work_summaries_with_source_client_id"])

    def test_missing_and_mismatched_inputs_are_not_counted(self):
        inputs = [("gone", "absent.xml", "dblp_xml", True, "0" * 64), ("bad", "d.xml", "dblp_xml", True, "0" * 64)]
        result = cfp.measure(self.root, inputs)
        self.assertEqual(["MISSING", "SHA256_MISMATCH"], [entry["status"] for entry in result["inputs"]])
        self.assertEqual([None, None], [entry["counts"] for entry in result["inputs"]])

    def test_render_is_deterministic_and_write_once_is_idempotent(self):
        payload = cfp.render(self.result)
        self.assertEqual(payload, cfp.render(cfp.measure(self.root, self.inputs)))
        out = self.root / "out" / "counts.json"
        self.assertEqual("WRITTEN", cfp.write_once(out, payload))
        self.assertEqual("UNCHANGED", cfp.write_once(out, payload))
        with self.assertRaises(cfp.Refusal):
            cfp.write_once(out, payload + b" ")
        self.assertEqual(payload, out.read_bytes())

    def test_the_fixed_input_list_avoids_gold_return_pool_and_private_input_paths(self):
        for _, path, _, _, pinned in cfp.INPUTS:
            lowered = path.lower()
            for word in ("gold", "return", "pool", "private", "inputs", "label"):
                self.assertNotIn(word, lowered)
            self.assertRegex(pinned, r"^[0-9a-f]{64}$")
            self.assertTrue(path.startswith("datasets/samples/") or path.startswith("datasets/cache/"))


if __name__ == "__main__":
    unittest.main()
