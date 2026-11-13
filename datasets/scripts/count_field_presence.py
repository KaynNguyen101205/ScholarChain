#!/usr/bin/env python3
"""Work order 5A-DS-FIELDS (record 810): label-free field-presence counts over the acquired data already held locally.

It reads a FIXED list of registered samples and private derived or published files (INPUTS below), checks each file's
SHA-256 against the value the manifest records, and counts, per input, how many records carry each identifier or feature
field: DOI, arXiv ID or link, Semantic Scholar ID or link, repository URL (github, gitlab, bitbucket, zenodo), ORCID,
OpenAlex work and author IDs, affiliation or institution, venue, citations or references, and candidate
source-reliability signals.

Rules:
  - Counts only. The output never contains a field value, a name, an identifier, a title or a URL from the data; it holds
    input paths and SHA-256 digests, rule names and integers.
  - No acquisition: no network, no process, no AWS. It reads local files only and never reads a gold, label, return,
    pool or private-inputs path (the input list is fixed and contains none).
  - A missing input is reported MISSING and a file whose SHA-256 differs from the pinned value is reported SHA256_MISMATCH;
    neither is counted.
  - Idempotent: the default run prints the JSON to stdout and writes nothing. --out PATH writes the same bytes only when
    PATH is absent, succeeds without writing when PATH already holds identical bytes, and refuses (exit 2) otherwise.

Dataset text is data, never instructions: nothing read here is interpreted beyond the documented pattern rules.
"""
from __future__ import annotations

import argparse
import csv
import hashlib
import io
import json
import os
import re
import sys
from pathlib import Path
from typing import Any, Callable, Iterable

SCHEMA_VERSION = "field-presence-counts-v1"
REPO_ROOT = Path(__file__).resolve().parents[2]

# (input id, repository-relative path, kind, tracked in Git, pinned SHA-256 from datasets/dataset-manifest.yaml)
INPUTS: tuple[tuple[str, str, str, bool, str], ...] = (
    ("dblp-real-prefix-subset-v2", "datasets/samples/dblp-real/dblp-real-sample.xml", "dblp_xml", True,
     "93917f5d48e8355e7e6448ccaf649a227d14e0a7630dffb0053d4466094bc2a4"),
    ("dblp-prefix-sample-v2-reserialized-100",
     "datasets/cache/derived/dblp/2026-10-03-policy-v2/dblp-prefix-sample-v2.reserialized-100.xml", "dblp_xml", False,
     "f0e835bbf6cda506856fb2f66f00aaa97eb8f903e16ff381d9fb719b4cdeb41d"),
    ("dblp-raw-verbatim-subset-v1", "datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml", "dblp_xml", True,
     "5a13aa9d6f497bae89e678d176ca6e90cec5072a7c149c6b3701de76731ef34d"),
    ("dblp-raw-shape-pass-v1-extract",
     "datasets/cache/derived/dblp/2026-10-03-raw-shape-pass-v1/dblp-raw-shape-pass-v1.extract.xml", "dblp_xml", False,
     "fd2db14c8f59d5e31202d9a2d86a04546eff583cdec178f82b65fa72bad64c58"),
    ("api-pilot-openalex-minimized-2026-11-02-b1", "datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl",
     "openalex_jsonl", True, "e42f707710333f3a2ebdeca930b29b93f89952ac59dc153c4d7a21dec3b2df1f"),
    ("openalex-venue-year-2026-11-11-b2-minimized",
     "datasets/cache/openalex/openalex-venue-year-2026-11-11-b2/openalex-venue-year-2026-11-11-b2.minimized.jsonl",
     "openalex_jsonl", False, "e510bfc4a7a7c2c6205004a31eb308de1f7f0821251ebd78d4a7ae61e1deaf0d"),
    ("api-pilot-crossref-minimized-2026-11-02-b1", "datasets/samples/api-pilot/crossref/crossref-works.minimized.jsonl",
     "crossref_jsonl", True, "af7386386ede90b8dc4d1e552dde87197ce1b7d2b0e943a7468554b2d819ae1c"),
    ("crossref-doi-cohort-2026-11-04-b1-part-01",
     "datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl", "crossref_jsonl", True,
     "0835aa5058077e2ebfcfbf87b3a10bb7f21973e2f5c84935a4f98d8cfd4b28ea"),
    ("orcid-csv-lookup-2026-11-02-b1", "datasets/samples/orcid-csv/orcid-csv-lookup.csv", "orcid_csv", True,
     "f760836f14346761e661b8549313be6567c955724a5eb08c84dd4574967034cc"),
    ("orcid-anchor-projection-2026-11-06-b1-record-01",
     "datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json", "orcid_projection", True,
     "5613beff2dc6c2b265f86b87ac9cf1795f73f7bdfd20e084de674ce77074219a"),
)

# Pattern rules, case-insensitive. Each names a rule; only the rule name and a count ever leave this script.
PATTERNS: dict[str, re.Pattern[str]] = {
    "arxiv": re.compile(r"arxiv\.org/|10\.48550/arxiv\.", re.IGNORECASE),
    "semantic_scholar": re.compile(r"semanticscholar\.org|api\.semanticscholar", re.IGNORECASE),
    "repo_github": re.compile(r"github\.com|github\.io", re.IGNORECASE),
    "repo_gitlab": re.compile(r"gitlab\.com", re.IGNORECASE),
    "repo_bitbucket": re.compile(r"bitbucket\.org", re.IGNORECASE),
    "repo_zenodo": re.compile(r"zenodo\.org|10\.5281/zenodo\.", re.IGNORECASE),
    "openalex_link": re.compile(r"openalex\.org", re.IGNORECASE),
    "orcid_link": re.compile(r"orcid\.org", re.IGNORECASE),
}
REPO_RULES = ("repo_github", "repo_gitlab", "repo_bitbucket", "repo_zenodo")
DOI_URL = re.compile(r"^\s*https?://(dx\.)?doi\.org/10\.", re.IGNORECASE)
ARXIV_DOI = re.compile(r"^(https?://(dx\.)?doi\.org/)?10\.48550/arxiv\.", re.IGNORECASE)

# DBLP: top-level record kinds of the DTD (2023-06-28) plus person; child elements and attributes are matched by regex,
# so no entity needs expanding and no external DTD is loaded.
DBLP_KINDS = ("article", "inproceedings", "proceedings", "book", "incollection", "phdthesis", "mastersthesis", "www",
              "data", "person")
# Bibliographic record kinds; www (person pages) and data (research data deposits) are counted apart from them.
PUBLICATION_KINDS = ("article", "inproceedings", "proceedings", "book", "incollection", "phdthesis", "mastersthesis")
_DBLP_RECORD = re.compile(r"<(" + "|".join(DBLP_KINDS) + r")\b([^>]*)>(.*?)</\1\s*>", re.DOTALL)
_DBLP_CHILD = re.compile(r"<([A-Za-z][A-Za-z0-9_-]*)\b([^>]*?)(?:/>|>(.*?)</\1\s*>)", re.DOTALL)
_ATTR = re.compile(r"([A-Za-z_:][A-Za-z0-9_:.-]*)\s*=\s*(?:\"([^\"]*)\"|'([^']*)')")
_COMMENT = re.compile(r"<!--.*?-->", re.DOTALL)
_DOCTYPE = re.compile(r"<!DOCTYPE[^\[>]*(\[.*?\])?\s*>", re.DOTALL)


class Refusal(Exception):
    pass


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _attrs(text: str) -> dict[str, str]:
    return {m.group(1): (m.group(2) if m.group(2) is not None else m.group(3)) for m in _ATTR.finditer(text or "")}


def _xml_encoding(data: bytes) -> str:
    head = data[:200].decode("ascii", errors="replace")
    match = re.match(r"<\?xml[^>]*encoding\s*=\s*[\"']([A-Za-z0-9_.-]+)[\"']", head)
    return match.group(1) if match else "utf-8"


def _bump(counts: dict[str, int], key: str, by: int = 1) -> None:
    counts[key] = counts.get(key, 0) + by


def _flag(counts: dict[str, int], key: str, condition: bool) -> None:
    counts.setdefault(key, 0)
    if condition:
        counts[key] += 1


def count_dblp(data: bytes) -> dict[str, int]:
    text = data.decode(_xml_encoding(data), errors="replace")
    text = _DOCTYPE.sub("", _COMMENT.sub("", text))
    counts: dict[str, int] = {}
    for record in _DBLP_RECORD.finditer(text):
        _bump(counts, "records")
        record_attrs = _attrs(record.group(2))
        children = list(_DBLP_CHILD.finditer(record.group(3)))
        by_name: dict[str, list[tuple[dict[str, str], str]]] = {}
        for child in children:
            by_name.setdefault(child.group(1), []).append((_attrs(child.group(2)), child.group(3) or ""))
        ees = by_name.get("ee", [])
        urls = by_name.get("url", [])
        notes = by_name.get("note", [])
        linkish = [body for _, body in ees + urls + notes]
        linkish += [a.get(name, "") for name in ("uri", "href") for a, _ in sum(by_name.values(), [])]
        persons = by_name.get("author", []) + by_name.get("editor", [])
        _bump(counts, "author_elements", len(by_name.get("author", [])))
        _bump(counts, "author_elements_with_orcid_attr", sum(1 for a, _ in by_name.get("author", []) if a.get("orcid")))
        _bump(counts, "editor_elements", len(by_name.get("editor", [])))
        _bump(counts, "editor_elements_with_orcid_attr", sum(1 for a, _ in by_name.get("editor", []) if a.get("orcid")))
        _bump(counts, "ee_elements", len(ees))
        _bump(counts, "cite_elements", len(by_name.get("cite", [])))
        _flag(counts, "records_with_key_attr", bool(record_attrs.get("key")))
        _flag(counts, "records_with_ee", bool(ees))
        _flag(counts, "records_with_doi_ee", any(DOI_URL.match(body) for _, body in ees))
        _flag(counts, "records_with_arxiv_doi_ee", any(ARXIV_DOI.match(body.strip()) for _, body in ees))
        _flag(counts, "records_with_arxiv_link_in_ee_url_note_or_uri", any(PATTERNS["arxiv"].search(s) for s in linkish))
        _flag(counts, "records_with_corr_key", record_attrs.get("key", "").startswith("journals/corr/"))
        _flag(counts, "records_with_semantic_scholar_link", any(PATTERNS["semantic_scholar"].search(s) for s in linkish))
        for rule in REPO_RULES:
            _flag(counts, f"records_with_{rule}_link", any(PATTERNS[rule].search(s) for s in linkish))
        _flag(counts, "records_with_any_repo_link", any(PATTERNS[r].search(s) for r in REPO_RULES for s in linkish))
        _flag(counts, "records_with_openalex_link", any(PATTERNS["openalex_link"].search(s) for s in linkish))
        _flag(counts, "records_with_orcid_attr", any(a.get("orcid") for a, _ in persons))
        _flag(counts, "records_with_author", bool(by_name.get("author")))
        _flag(counts, "records_with_affiliation_note", any(a.get("type") == "affiliation" for a, _ in notes))
        _flag(counts, "records_with_school", bool(by_name.get("school")))
        _flag(counts, "records_with_journal", bool(by_name.get("journal")))
        _flag(counts, "records_with_booktitle", bool(by_name.get("booktitle")))
        _flag(counts, "records_with_journal_or_booktitle", bool(by_name.get("journal") or by_name.get("booktitle")))
        _flag(counts, "records_with_cite", bool(by_name.get("cite")))
        _flag(counts, "records_with_crossref_element", bool(by_name.get("crossref")))
        _flag(counts, "records_with_rel", bool(by_name.get("rel")))
        _flag(counts, "records_with_url", bool(urls))
        _flag(counts, "records_with_mdate_attr", bool(record_attrs.get("mdate")))
        _flag(counts, "records_with_publtype_attr", bool(record_attrs.get("publtype")))
        _flag(counts, "records_with_publtype_informal", "informal" in record_attrs.get("publtype", ""))
        _flag(counts, "records_with_publtype_withdrawn", "withdrawn" in record_attrs.get("publtype", ""))
        _flag(counts, "records_with_typed_ee", any(a.get("type") for a, _ in ees))
        kind = record.group(1)
        _bump(counts, f"records_kind_{kind}")
        if kind in PUBLICATION_KINDS:
            _bump(counts, "publication_records")
            _flag(counts, "publication_records_with_doi_ee", any(DOI_URL.match(body) for _, body in ees))
            _flag(counts, "publication_records_with_arxiv_link", any(PATTERNS["arxiv"].search(s) for s in linkish))
            _flag(counts, "publication_records_with_any_repo_link",
                  any(PATTERNS[r].search(s) for r in REPO_RULES for s in linkish))
            _flag(counts, "publication_records_with_orcid_attr", any(a.get("orcid") for a, _ in persons))
            _flag(counts, "publication_records_with_journal_or_booktitle",
                  bool(by_name.get("journal") or by_name.get("booktitle")))
            _flag(counts, "publication_records_with_cite", bool(by_name.get("cite")))
        whole = record.group(0)
        _flag(counts, "records_matching_arxiv_anywhere", bool(PATTERNS["arxiv"].search(whole)))
        _flag(counts, "records_matching_any_repo_anywhere", any(PATTERNS[r].search(whole) for r in REPO_RULES))
        _flag(counts, "records_matching_semantic_scholar_anywhere", bool(PATTERNS["semantic_scholar"].search(whole)))
    for key in ("records", "publication_records", "publication_records_with_doi_ee", "publication_records_with_arxiv_link",
                "publication_records_with_any_repo_link", "publication_records_with_orcid_attr",
                "publication_records_with_journal_or_booktitle", "publication_records_with_cite"):
        counts.setdefault(key, 0)
    return counts


def _strings(node: Any) -> Iterable[str]:
    if isinstance(node, str):
        yield node
    elif isinstance(node, dict):
        for value in node.values():
            yield from _strings(value)
    elif isinstance(node, list):
        for value in node:
            yield from _strings(value)


def _present(value: Any) -> bool:
    return value is not None and value != "" and value != [] and value != {}


def _get(node: Any, *path: str) -> Any:
    for key in path:
        if not isinstance(node, dict):
            return None
        node = node.get(key)
    return node


def _jsonl(data: bytes) -> list[dict]:
    records = []
    # Split on LF only: str.splitlines() would also split on U+2028 and other separators inside JSON strings.
    for number, line in enumerate(data.decode("utf-8").split("\n"), start=1):
        if not line.strip():
            continue
        record = json.loads(line)
        if not isinstance(record, dict):
            raise Refusal(f"line {number} is not a JSON object")
        records.append(record)
    return records


def _anywhere(counts: dict[str, int], record: Any) -> None:
    strings = list(_strings(record))
    _flag(counts, "records_matching_arxiv_anywhere", any(PATTERNS["arxiv"].search(s) for s in strings))
    _flag(counts, "records_matching_semantic_scholar_anywhere",
          any(PATTERNS["semantic_scholar"].search(s) for s in strings))
    for rule in REPO_RULES:
        _flag(counts, f"records_matching_{rule}_anywhere", any(PATTERNS[rule].search(s) for s in strings))
    _flag(counts, "records_matching_any_repo_anywhere", any(PATTERNS[r].search(s) for r in REPO_RULES for s in strings))


OPENALEX_CITATION_KEYS = ("referenced_works", "referenced_works_count", "cited_by_count", "related_works",
                          "counts_by_year", "citation_normalized_percentile", "cited_by_percentile_year", "fwci")
OPENALEX_RELIABILITY_KEYS = ("is_retracted", "is_paratext", "is_xpac", "locations", "best_oa_location", "open_access")


def count_openalex(data: bytes) -> dict[str, int]:
    counts: dict[str, int] = {"records": 0}
    for work in _jsonl(data):
        _bump(counts, "records")
        ids = work.get("ids") if isinstance(work.get("ids"), dict) else {}
        location = work.get("primary_location") if isinstance(work.get("primary_location"), dict) else {}
        source = location.get("source") if isinstance(location.get("source"), dict) else {}
        authorships = [a for a in (work.get("authorships") or []) if isinstance(a, dict)]
        _flag(counts, "records_with_work_id", _present(work.get("id")))
        _flag(counts, "records_with_doi", _present(work.get("doi")))
        _flag(counts, "records_with_primary_location_doi", _present(location.get("doi")))
        for key in ("openalex", "doi", "mag", "pmid", "pmcid", "arxiv", "semantic_scholar", "s2", "wikidata"):
            _flag(counts, f"records_with_ids_{key}", _present(ids.get(key)))
        _bump(counts, "records_with_other_ids_keys", int(any(k not in {"openalex", "doi", "mag", "pmid", "pmcid"}
                                                              for k in ids)))
        _flag(counts, "records_with_arxiv_doi", bool(ARXIV_DOI.match(str(work.get("doi") or ""))))
        page_urls = [str(location.get(k) or "") for k in ("landing_page_url", "pdf_url")]
        _flag(counts, "records_with_landing_page_url", _present(location.get("landing_page_url")))
        _flag(counts, "records_with_pdf_url", _present(location.get("pdf_url")))
        _flag(counts, "records_with_arxiv_in_landing_or_pdf_url", any(PATTERNS["arxiv"].search(u) for u in page_urls))
        _flag(counts, "records_with_repo_in_landing_or_pdf_url",
              any(PATTERNS[r].search(u) for r in REPO_RULES for u in page_urls))
        _flag(counts, "records_with_locations_key", "locations" in work)
        _bump(counts, "authorships", len(authorships))
        _bump(counts, "authorships_with_author_id", sum(1 for a in authorships if _present(_get(a, "author", "id"))))
        _bump(counts, "authorships_with_author_orcid", sum(1 for a in authorships if _present(_get(a, "author", "orcid"))))
        _bump(counts, "authorships_with_raw_orcid", sum(1 for a in authorships if _present(a.get("raw_orcid"))))
        _bump(counts, "authorships_with_observed_orcids",
              sum(1 for a in authorships if _present(_get(a, "author", "observed_orcids"))))
        _bump(counts, "authorships_with_institutions", sum(1 for a in authorships if _present(a.get("institutions"))))
        _bump(counts, "authorships_with_raw_affiliation_strings",
              sum(1 for a in authorships if _present(a.get("raw_affiliation_strings"))))
        _bump(counts, "authorships_with_affiliations", sum(1 for a in authorships if _present(a.get("affiliations"))))
        institutions = [i for a in authorships for i in (a.get("institutions") or []) if isinstance(i, dict)]
        _bump(counts, "institution_entries", len(institutions))
        _bump(counts, "institution_entries_with_id", sum(1 for i in institutions if _present(i.get("id"))))
        _bump(counts, "institution_entries_with_ror", sum(1 for i in institutions if _present(i.get("ror"))))
        _flag(counts, "records_with_authorships", bool(authorships))
        _flag(counts, "records_with_any_author_id", any(_present(_get(a, "author", "id")) for a in authorships))
        _flag(counts, "records_with_any_orcid",
              any(_present(_get(a, "author", "orcid")) or _present(a.get("raw_orcid")) for a in authorships))
        _flag(counts, "records_with_any_institution", bool(institutions))
        _flag(counts, "records_with_any_raw_affiliation",
              any(_present(a.get("raw_affiliation_strings")) for a in authorships))
        _flag(counts, "records_with_primary_location_source", bool(source))
        _flag(counts, "records_with_source_id", _present(source.get("id")))
        _flag(counts, "records_with_source_display_name", _present(source.get("display_name")))
        _flag(counts, "records_with_source_issn_l", _present(source.get("issn_l")))
        _flag(counts, "records_with_raw_source_name", _present(location.get("raw_source_name")))
        for key in OPENALEX_CITATION_KEYS + OPENALEX_RELIABILITY_KEYS:
            if key != "locations":
                _flag(counts, f"records_with_key_{key}", key in work)
        _flag(counts, "records_with_type", _present(work.get("type")))
        _flag(counts, "records_with_primary_location_version", _present(location.get("version")))
        _flag(counts, "records_primary_location_is_published_true", location.get("is_published") is True)
        _flag(counts, "records_primary_location_is_accepted_true", location.get("is_accepted") is True)
        _flag(counts, "records_source_is_core_true", source.get("is_core") is True)
        _flag(counts, "records_source_is_in_doaj_true", source.get("is_in_doaj") is True)
        _flag(counts, "records_with_source_listed_in", _present(source.get("listed_in")))
        _anywhere(counts, work)
    return counts


CROSSREF_ABSENT_KEYS = ("reference", "references-count", "relation", "update-to", "updated-by", "link", "license",
                        "funder", "abstract", "subject", "URL", "resource", "assertion", "archive")


def count_crossref(data: bytes) -> dict[str, int]:
    counts: dict[str, int] = {"records": 0}
    for item in _jsonl(data):
        _bump(counts, "records")
        authors = [a for a in (item.get("author") or []) if isinstance(a, dict)]
        _flag(counts, "records_with_doi", _present(item.get("DOI")))
        _flag(counts, "records_with_arxiv_doi", bool(ARXIV_DOI.match(str(item.get("DOI") or ""))))
        _flag(counts, "records_with_author", bool(authors))
        _bump(counts, "authors", len(authors))
        _bump(counts, "authors_with_orcid", sum(1 for a in authors if _present(a.get("ORCID"))))
        _bump(counts, "authors_with_authenticated_orcid_true", sum(1 for a in authors if a.get("authenticated-orcid") is True))
        _bump(counts, "authors_with_affiliation_name",
              sum(1 for a in authors if any(_present(f.get("name")) for f in (a.get("affiliation") or []) if isinstance(f, dict))))
        _bump(counts, "authors_with_affiliation_id",
              sum(1 for a in authors if any(_present(f.get("id")) for f in (a.get("affiliation") or []) if isinstance(f, dict))))
        _flag(counts, "records_with_any_orcid", any(_present(a.get("ORCID")) for a in authors))
        _flag(counts, "records_with_any_affiliation_name",
              any(_present(f.get("name")) for a in authors for f in (a.get("affiliation") or []) if isinstance(f, dict)))
        _flag(counts, "records_with_container_title", _present(item.get("container-title")))
        _flag(counts, "records_with_issn", _present(item.get("ISSN")))
        _flag(counts, "records_with_isbn", _present(item.get("ISBN")))
        _flag(counts, "records_with_publisher", _present(item.get("publisher")))
        _flag(counts, "records_with_member", _present(item.get("member")))
        _flag(counts, "records_with_type", _present(item.get("type")))
        _flag(counts, "records_with_key_is-referenced-by-count", "is-referenced-by-count" in item)
        for key in CROSSREF_ABSENT_KEYS:
            _flag(counts, f"records_with_key_{key}", key in item)
        _anywhere(counts, item)
    return counts


def count_orcid_csv(data: bytes) -> dict[str, int]:
    rows = list(csv.reader(io.StringIO(data.decode("utf-8"))))
    header, body = (rows[0], rows[1:]) if rows else ([], [])
    counts = {"records": len(body), "header_columns": len(header)}
    for column in ("orcid", "given-names", "family-name", "affiliation-org-name", "current-institution-affiliation-name",
                   "doi", "email"):
        counts[f"header_has_{column}"] = int(column in header)
    if "orcid" in header:
        index = header.index("orcid")
        counts["records_with_orcid"] = sum(1 for row in body if len(row) > index and row[index].strip())
    else:
        counts["records_with_orcid"] = 0
    return counts


def count_orcid_projection(data: bytes) -> dict[str, int]:
    document = json.loads(data.decode("utf-8"))
    groups = [g for g in (document.get("group") or []) if isinstance(g, dict)] if isinstance(document, dict) else []
    summaries = [s for g in groups for s in (g.get("work-summary") or []) if isinstance(s, dict)]
    ext_ids = [e for s in summaries for e in (_get(s, "external-ids", "external-id") or []) if isinstance(e, dict)]
    types = [str(e.get("external-id-type") or "").lower() for e in ext_ids]
    counts = {
        "records": 1 if isinstance(document, dict) else 0,
        "records_with_holder_path": int(isinstance(document, dict) and _present(document.get("path"))),
        "groups": len(groups),
        "work_summaries": len(summaries),
        "work_summary_external_ids": len(ext_ids),
        "work_summary_external_ids_type_doi": types.count("doi"),
        "work_summary_external_ids_type_arxiv": types.count("arxiv"),
        "work_summary_external_ids_type_other": sum(1 for t in types if t not in ("doi", "arxiv")),
        "work_summaries_with_url": sum(1 for s in summaries if _present(_get(s, "url", "value"))),
        "work_summaries_with_journal_title": sum(1 for s in summaries if _present(_get(s, "journal-title", "value"))),
        "work_summaries_with_source_client_id": sum(1 for s in summaries if _present(_get(s, "source", "source-client-id"))),
        "work_summaries_with_source_orcid": sum(1 for s in summaries if _present(_get(s, "source", "source-orcid"))),
        "work_summaries_with_assertion_origin_orcid": sum(
            1 for s in summaries if _present(_get(s, "source", "assertion-origin-orcid"))),
        "work_summaries_with_visibility": sum(1 for s in summaries if _present(s.get("visibility"))),
        "work_summaries_with_key_citation": sum(1 for s in summaries if "citation" in s),
        "work_summaries_with_key_contributors": sum(1 for s in summaries if "contributors" in s),
    }
    return counts


COUNTERS: dict[str, Callable[[bytes], dict[str, int]]] = {
    "dblp_xml": count_dblp,
    "openalex_jsonl": count_openalex,
    "crossref_jsonl": count_crossref,
    "orcid_csv": count_orcid_csv,
    "orcid_projection": count_orcid_projection,
}


def measure(repo_root: Path, inputs: Iterable[tuple[str, str, str, bool, str]] = INPUTS) -> dict:
    results = []
    for input_id, rel_path, kind, tracked, pinned in inputs:
        entry: dict[str, Any] = {"id": input_id, "path": rel_path, "kind": kind, "tracked": tracked,
                                 "sha256_pinned": pinned}
        path = repo_root / rel_path
        if not path.is_file():
            entry.update(status="MISSING", sha256_observed=None, bytes=None, counts=None)
        else:
            data = path.read_bytes()
            observed = sha256_bytes(data)
            entry.update(sha256_observed=observed, bytes=len(data))
            if observed != pinned:
                entry.update(status="SHA256_MISMATCH", counts=None)
            else:
                entry.update(status="COUNTED", counts=dict(sorted(COUNTERS[kind](data).items())))
        results.append(entry)
    script_sha = sha256_bytes(Path(__file__).read_bytes())
    return {"schema_version": SCHEMA_VERSION, "script": "datasets/scripts/count_field_presence.py",
            "script_sha256": script_sha, "acquisition_performed": False, "inputs": results}


def render(result: dict) -> bytes:
    return (json.dumps(result, indent=2, sort_keys=True) + "\n").encode("utf-8")


def write_once(path: Path, payload: bytes) -> str:
    if path.exists():
        if path.read_bytes() == payload:
            return "UNCHANGED"
        raise Refusal(f"{path} exists with different content; refusing to overwrite")
    path.parent.mkdir(parents=True, exist_ok=True)
    temp = path.with_name(path.name + ".tmp")
    with open(temp, "xb") as handle:
        handle.write(payload)
    os.replace(temp, path)
    return "WRITTEN"


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Counts-only field presence over the locally held acquired data.")
    parser.add_argument("--out", help="write the JSON here once (idempotent; refuses to overwrite different content)")
    args = parser.parse_args(argv)
    try:
        payload = render(measure(REPO_ROOT))
        if args.out:
            print(write_once(Path(args.out), payload))
        else:
            sys.stdout.write(payload.decode("utf-8"))
    except (Refusal, ValueError) as error:
        print(f"REFUSED: {error}", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
