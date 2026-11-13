# Phase 5 identifier and feature field presence in the acquired data

Work order 5A-DS-FIELDS (record 810), under human order record 805 item 1 ("Document exactly which fields are absent from the acquired data"). Owner: `dataset-engineer`.

**No new acquisition was done.** This document was produced without any network request, AWS call, download, capture batch, or sbt run. It reads only files already held locally: tracked samples under `datasets/samples/**` and pinned private files in the ignored cache `datasets/cache/**`, each checked against the SHA-256 that `datasets/dataset-manifest.yaml` records. No gold, label, return, pool, or private-inputs path was opened.

**Counts only.** Every number below was measured on 2026-11-13 (UTC) by `datasets/scripts/count_field_presence.py` (script SHA-256 `737d701df5257cbfd2ba48bd30f9b059461d7c417eca3633f979f73736294ab4`). The script prints rule names, paths, digests, and integers, never a field value. Its tests are in `datasets/tests/test_field_presence.py`, including a check that a value planted in the input never reaches the output. To reproduce, run `python3 -B datasets/scripts/count_field_presence.py` from the repository root. The run is read-only and prints JSON. With `--out PATH`, it writes once and leaves an identical existing file alone.

None of these counts is representative, a coverage figure, a match rate, or a linkage yield. Every input is a bounded, non-representative sample or batch, as its manifest entry states.

## 1. Inputs measured

All 10 inputs had status `COUNTED`, meaning the observed SHA-256 equals the pinned value.

| Input id | Path | Tracked | Records | Manifest entry |
|---|---|---|---|---|
| dblp-real-prefix-subset-v2 | `datasets/samples/dblp-real/dblp-real-sample.xml` | yes | 10 | `dataset-manifest.yaml:185-233` |
| dblp-prefix-sample-v2-reserialized-100 (the private DBLP export) | `datasets/cache/derived/dblp/2026-10-03-policy-v2/dblp-prefix-sample-v2.reserialized-100.xml` | no | 100 | `dataset-manifest.yaml:1188-1211` |
| dblp-raw-verbatim-subset-v1 | `datasets/samples/dblp-raw/dblp-raw-subset-v1.part-01.xml` | yes | 40 | `dataset-manifest.yaml:370-471` |
| dblp-raw-shape-pass-v1 extract (bundle of the raw subset) | `datasets/cache/derived/dblp/2026-10-03-raw-shape-pass-v1/dblp-raw-shape-pass-v1.extract.xml` | no | 70,027 | `dataset-manifest.yaml:441-456` |
| api-pilot-openalex-minimized-2026-11-02-b1 | `datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl` | yes | 5 | `dataset-manifest.yaml:235-280` |
| openalex-venue-year-2026-11-11-b2 minimized | `datasets/cache/openalex/openalex-venue-year-2026-11-11-b2/openalex-venue-year-2026-11-11-b2.minimized.jsonl` | no | 5,382 | `dataset-manifest.yaml:1090-1098` |
| api-pilot-crossref-minimized-2026-11-02-b1 | `datasets/samples/api-pilot/crossref/crossref-works.minimized.jsonl` | yes | 1 | `dataset-manifest.yaml:282-323` |
| crossref-doi-cohort-2026-11-04-b1-part-01 | `datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl` | yes | 28 | `dataset-manifest.yaml:473-513` |
| orcid-csv-lookup-2026-11-02-b1 | `datasets/samples/orcid-csv/orcid-csv-lookup.csv` | yes | 1 | `dataset-manifest.yaml:325-368` |
| orcid-anchor-projection-2026-11-06-b1-record-01 | `datasets/samples/orcid-anchor/orcid-works-anchor-2026-11-06-b1.record-01.projection.json` | yes | 1 | `dataset-manifest.yaml:518-561` |

The following acquired data could not be measured now, and none of it was re-acquired:

- **OpenAlex venue-year b1.** Stage R keeps no work record, and Stage F never ran (`dataset-manifest.yaml:978`, `:992`). It has no work records to count.
- **ORCID works pilot (4I).** The raw bodies were deleted on 2026-11-06 (`dataset-manifest.yaml:805`).
- **ORCID works anchor (4K).** The raw bodies were deleted on 2026-11-08 (`dataset-manifest.yaml:914`). Only the record-01 projection above remains.
- **Full DBLP dump.** The dump (`datasets/cache/dblp/2026-10-03/dblp-2026-10-03.xml.gz`, 12,998,506 records) was not re-scanned under this order. Its only whole-stream counts are by tag and authorship (`dataset-manifest.yaml:416-426`). Its DOI coverage is recorded as unknown (`dataset-manifest.yaml:1320`).
- **Raw API response bodies in the cache.** These were not counted. They were requested with the same `select` lists as the minimized records above, so they cannot hold an unrequested field.
- **Synthetic fixtures.** The files under `datasets/samples/fixtures/` (`dataset-manifest.yaml:151-155`) are not acquired data and were not counted.

## 2. Counts

DBLP counts are over records. "pub" means the publication kinds article, inproceedings, proceedings, book, incollection, phdthesis, and mastersthesis. The two DBLP exports are inproceedings only. The raw subset holds 32 pub, 5 data, and 3 www records. The extract holds 60,027 pub, 10,000 data, and 0 www records.

| Field (rule) | dblp-real (10) | export-100 (100) | raw subset (40) | extract (70,027) |
|---|---|---|---|---|
| DOI: `ee` starting `http(s)://(dx.)doi.org/10.` | 5 | 50 | 29 (pub 24/32) | 50,910 (pub 41,044/60,027) |
| arXiv: link in `ee`/`url`/`note`/`@uri`/`@href` | 0 | 0 | 0 | 4 |
| arXiv: `ee` DOI `10.48550/arXiv.` | 0 | 0 | 0 | 4 |
| arXiv: key under `journals/corr/` | 0 | 0 | 0 | 4 |
| Semantic Scholar link (`semanticscholar.org`) | 0 | 0 | 0 | 0 |
| Repository URL, any | 0 | 0 | 4 (pub 0) | 7,248 (pub 3) |
| ... github / gitlab / bitbucket / zenodo | 0/0/0/0 | 0/0/0/0 | 0/0/0/4 | 1/0/0/7,247 |
| OpenAlex link (`openalex.org`) | 0 | 0 | 0 | 0 |
| ORCID: records with `author`/`editor` `@orcid` | 1 | 23 | 14 (pub 9) | 21,255 (pub 13,137) |
| ORCID: author elements with `@orcid` / all | 1/25 | 48/314 | 31/66 | 53,586/141,389 |
| ORCID: editor elements with `@orcid` / all | 0/0 | 0/0 | 7/17 | 4,894/29,859 |
| Affiliation: `note type="affiliation"` (www only) | 0 | 0 | 2 | 0 |
| Institution: `school` (theses) | 0 | 0 | 6 | 12,181 |
| Venue: `journal` or `booktitle` | 10 | 100 | 16 | 41,300 |
| Citations: records with `cite` (elements) | 0 (0) | 0 (0) | 0 (0) | 9 (1,683) |
| Container link: `crossref` element (not a citation) | 0 | 0 | 8 | 18,693 |
| Version link: `rel` | 0 | 0 | 5 | 7,007 |
| `url` (dblp-internal page or homepage) | 0 | 0 | 25 | 41,939 |
| Reliability candidate: `@publtype` present | 0 | 0 | 12 | 16,009 |
| ... `publtype` informal / withdrawn | 0/0 | 0/0 | 3/0 | 9/5 |
| Reliability candidate: `@mdate` present | 0 | 0 | 40 | 70,027 |
| Typed `ee` (`ee@type`) | 0 | 0 | 9 | 9,038 |

OpenAlex counts are over works unless the row names authorships or institution entries.

| Field (rule) | api-pilot (5) | venue-year b2 (5,382) |
|---|---|---|
| OpenAlex work ID (`id`) | 5 | 5,382 |
| DOI (`doi`) / `ids.doi` / `primary_location.doi` | 5 / 5 / 5 | 5,342 / 5,342 / 5,337 |
| `ids.mag` / `ids.pmid` / `ids.pmcid` | 4 / 0 / 0 | 3,679 / 4 / 4 |
| arXiv: `ids.arxiv` | 0 | 0 |
| arXiv: `doi` is `10.48550/arXiv.` | 0 | 0 |
| arXiv: in `primary_location.landing_page_url` or `pdf_url` | 0 | 0 |
| arXiv: anywhere in the record | 0 | 0 |
| `locations` key | 0 | 0 |
| `landing_page_url` / `pdf_url` present | 5 / 0 | 5,382 / 489 |
| Semantic Scholar: `ids.s2`/`ids.semantic_scholar`, or anywhere | 0 | 0 |
| Repository URL (github/gitlab/bitbucket/zenodo) anywhere | 0 | 0 |
| `ids` keys other than openalex/doi/mag/pmid/pmcid | 0 | 0 |
| Works with authorships / authorships total | 5 / 19 | 5,293 / 20,161 |
| OpenAlex author ID: authorships with `author.id` (works with at least 1) | 16 (5) | 19,112 (5,246) |
| ORCID: authorships with `author.orcid` | 13 | 13,650 |
| ORCID: authorships with `raw_orcid` | 0 | 1,833 |
| ORCID: works with any `author.orcid` or `raw_orcid` | 4 | 4,050 |
| Institution: authorships with `institutions` (works) | 18 (4) | 17,943 (4,640) |
| Institution entries / with `id` / with `ror` | 20 / 20 / 20 | 19,935 / 19,935 / 19,935 |
| Affiliation: authorships with `raw_affiliation_strings` (works) | 18 (4) | 19,213 (4,941) |
| Venue: `primary_location.source.id` / `display_name` / `issn_l` | 5 / 5 / 2 | 5,382 / 5,382 / 5,382 |
| Citations: `referenced_works`, `referenced_works_count`, `cited_by_count`, `related_works`, `counts_by_year`, `fwci`, `citation_normalized_percentile`, `cited_by_percentile_year` keys | 0 each | 0 each |
| Reliability: `is_retracted`, `is_paratext`, `is_xpac`, `open_access`, `best_oa_location` keys | 0 each | 0 each |
| Reliability candidate: `primary_location.is_published` true / `is_accepted` true / `version` present | 5 / 5 / 5 | 4,993 / 4,993 / 4,993 |
| Reliability candidate: `source.is_core` true / `is_in_doaj` true / `listed_in` present | 2 / 0 / 2 | 5,382 / 0 / 5,382 |

Crossref counts are over works unless the row names authors.

| Field (rule) | api-pilot (1) | DOI cohort (28) |
|---|---|---|
| DOI (`DOI`) | 1 | 28 |
| arXiv: `DOI` is `10.48550/arXiv.`, or anywhere | 0 | 0 |
| Semantic Scholar anywhere / repository URL anywhere | 0 / 0 | 0 / 0 |
| Works with `author` / authors total | 1 / 7 | 16 / 47 |
| ORCID: authors with `ORCID` (works) | 0 (0) | 2 (1) |
| ORCID: authors with `authenticated-orcid` true | 0 | 0 |
| Affiliation: authors with `affiliation[].name` (works) | 7 (1) | 22 (1) |
| Institution ID: authors with `affiliation[].id` | 0 | 0 |
| Venue: `container-title` / `ISSN` / `ISBN` | 1 / 0 / 0 | 22 / 9 / 20 |
| `publisher` / `member` | 1 / 1 | 28 / 28 |
| Citations: `is-referenced-by-count` key | 1 | 28 |
| Citations: `reference` / `references-count` keys | 0 / 0 | 0 / 0 |
| Reliability: `update-to` / `updated-by` / `relation` keys | 0 / 0 / 0 | 0 / 0 / 0 |
| `link` / `license` / `funder` / `abstract` / `subject` / `URL` keys | 0 each | 0 each |

ORCID:

| Field (rule) | CSV lookup (1 row) | anchor projection (1 record) |
|---|---|---|
| ORCID iD | 1 (column `orcid`) | 1 (holder `path`) |
| Header columns | 3 (`orcid`, `given-names`, `family-name`) | not applicable |
| DOI | 0 (no column) | 1 external ID of type `doi` |
| arXiv | 0 (no column) | 0 external IDs of type `arxiv` |
| Other external ID types | 0 | 1 |
| Work summaries / groups | not applicable | 1 / 1 |
| Venue: `journal-title` | 0 | 1 (tokenized by the projection) |
| URL: `url` | 0 | 1 (tokenized, so no repository pattern can be read) |
| Affiliation or institution | 0 (no column) | 0 (a works summary has none) |
| Citations | 0 | 0 (`citation` key absent) |
| Reliability candidate: `source.source-orcid` / `source-client-id` / `assertion-origin-orcid` / `visibility` | not applicable | 1 / 0 / 0 / 1 |

## 3. Absent fields and why

Each absence below has one of three reasons. **Not requested** means the field was outside the policy's request or kept-field list. **Forbidden** means the manifest validator refuses the field. **Not present** means the field was requested or kept, and the source sample does not carry it.

| Field | Source and input | Absent count | Reason | Citation |
|---|---|---|---|---|
| arXiv ID | DBLP, all four | 0 in the 3 tracked or exported inputs; 4 records in the extract | Not present. DBLP has no arXiv element. arXiv appears only as a CoRR key, an arXiv DOI in `ee`, or an arxiv.org link. The extract is first in stream order, not CoRR-heavy. | `dataset-manifest.yaml:1304`, `:440-454` |
| arXiv ID | OpenAlex, both | 0 | `ids.arxiv`: not present. The `ids` keys are openalex, doi, mag, pmid, and pmcid. `locations`: forbidden, the validator refuses it in a request and at the top level of a sample. `landing_page_url` and `pdf_url`: requested, but no arXiv pattern is present. | `dataset-manifest.yaml:1691`; `scripts/validate_manifest.py:370-373`, `:400`; `sampling-policy/api-pilot-2026-11-02.json:47-54` |
| arXiv ID | Crossref, both | 0 | Not requested. `relation` (has-preprint) is outside the fixed select. | `scripts/validate_manifest.py:521-524`; `sampling-policy/crossref-doi-cohort-v1.json:88-106` |
| Semantic Scholar ID | Every input | 0 | Not requested. Semantic Scholar is not a source in the manifest portfolio, which lists dblp, openalex, crossref, and orcid only. No S2 field or route exists. It is also not present: 0 pattern matches anywhere. | `dataset-manifest.yaml:1214`, `:1621`, `:1806`, `:1973` |
| Repository URL | DBLP dblp-real and export-100 | 0 | Not present among the kept fields. The subset rule keeps key, author, title, year, journal, booktitle, and ee only, so `url` and `note` were dropped. | `dataset-manifest.yaml:197`, `:1210` |
| Repository URL | DBLP raw subset and extract | pub 0 of 32; pub 3 of 60,027 | Not present on publication records. Almost all matches are Zenodo DOIs of `data` records, the deposit itself, not a paper's code link. | counts above |
| Repository URL | OpenAlex, Crossref | 0 | OpenAlex `locations`: forbidden. Crossref `link`: forbidden. Not present in the requested fields. | `scripts/validate_manifest.py:370-373`, `:525` |
| ORCID | Crossref api-pilot | 0 of 7 authors | Not present. `author` was requested. | `sampling-policy/api-pilot-2026-11-02.json:62` |
| ORCID | DBLP dblp-real | 24 of 25 authors lack `@orcid` | Not present. The attribute is optional. | `dataset-manifest.yaml:1306` |
| OpenAlex work and author IDs | DBLP, Crossref, ORCID | 0 | Not present. These sources carry no OpenAlex IDs. Linking is by DOI only. | `dataset-manifest.yaml:1691` |
| OpenAlex author ID | OpenAlex | 3 of 19 authorships (pilot); 1,049 of 20,161 (b2) | Not present: `author.id` is null for these authorships. | counts above |
| Affiliation or institution | DBLP publication records | 0 | Not present. DBLP has affiliation only as `note type="affiliation"` on www person records. The extract holds no www record, and the exports keep inproceedings only. | `dataset-manifest.yaml:446-454`, `:197` |
| Affiliation or institution | ORCID CSV and projection | 0 | Not requested. The CSV `fl` asks for `orcid`, `given-names`, and `family-name` only. The works summary route has no employment section. | `sampling-policy/orcid-csv-2026-11-02.json:28`; `dataset-manifest.yaml:850` (works route only), `:2073` |
| Affiliation ID | Crossref | 0 authors | Not present. `affiliation[].id` (ROR) is absent, and names only appear. | `dataset-manifest.yaml:1875` |
| Venue | DBLP raw subset | 24 of 40 records without `journal`/`booktitle` | Not present for kinds that have none (proceedings, book, data, www, theses). | `dataset-manifest.yaml:1309` |
| Venue | Crossref cohort | 6 of 28 without `container-title` | Not present. | counts above |
| Citations or references: `referenced_works`, `related_works` | OpenAlex | 0 | Forbidden. The validator's `API_FORBIDDEN_FIELDS` and sample-forbidden sets refuse them, the api-pilot policy lists them as never requested, and b2's select is fixed to `OVY_SELECT`. | `scripts/validate_manifest.py:370-373`, `:396-400`, `:937`; `sampling-policy/api-pilot-2026-11-02.json:47-54`; `sampling-policy/openalex-venue-year-v1.json:61` |
| `cited_by_count`, `counts_by_year` | OpenAlex | 0 | Not requested. They are outside the 15-field select. They are not forbidden. | `sampling-policy/openalex-venue-year-v1.json:61`; `scripts/validate_manifest.py:937`; `dataset-manifest.yaml:946`, `:1032` |
| `reference` | Crossref | 0 | Forbidden: `CR_NOT_REQUESTED` and `API_FORBIDDEN_FIELDS`. | `scripts/validate_manifest.py:371`, `:525`; `sampling-policy/crossref-doi-cohort-v1.json:107-114`; `dataset-manifest.yaml:701` |
| `references-count` | Crossref | 0 | Not requested. It is outside `CR_SELECT`. | `scripts/validate_manifest.py:521-524` |
| `is-referenced-by-count` | Crossref | present in 1 of 1 and 28 of 28 | Present, as requested. | `dataset-manifest.yaml:700` |
| `cite` | DBLP dblp-real and export-100 | 0 | Not present among kept fields: dropped by the subset rule. | `dataset-manifest.yaml:197` |
| `cite` | DBLP raw subset and extract | 0 of 40; 9 of 70,027 records | Not present in nearly all records. In DBLP, `cite` is rare, a source property. | counts above |
| Source-reliability signal | OpenAlex | `is_retracted` and `is_paratext` 0 | Not requested. They are outside the select. Only provider status flags are present: `is_published`, `is_accepted`, `version`, `source.is_core`, `is_in_doaj`, and `listed_in`. | `sampling-policy/openalex-venue-year-v1.json:61` |
| Source-reliability signal | Crossref | `update-to`, `updated-by`, `relation` 0 | Not requested. They are outside `CR_SELECT`, so retraction and correction notices are not available. | `scripts/validate_manifest.py:521-524` |
| Source-reliability signal | DBLP | not applicable | DBLP has no explicit reliability field. `@publtype` (informal, withdrawn) and `@mdate` are present in the raw records only. The exports drop them. | `dataset-manifest.yaml:197` |
| Source-reliability signal | ORCID | not applicable | Only assertion-source fields remain in the projection. The CSV has none: not requested. | `sampling-policy/orcid-csv-2026-11-02.json:28` |

## 4. What this does not establish

- **Not representative.** Every input is a bounded, first-in-order, cohort, or venue-year selection. Its manifest entry says so.
- **No identity claims.** An ORCID or OpenAlex author ID is a provider assertion, never an identity or match decision.
- **Pattern rules are limited to what the script implements.** A repository or arXiv link that matches none of them, such as a shortened URL, is not counted.
- **Not a recommendation.** Whether to request any absent field belongs to a new human-issued order and a new batch. This document does neither.
