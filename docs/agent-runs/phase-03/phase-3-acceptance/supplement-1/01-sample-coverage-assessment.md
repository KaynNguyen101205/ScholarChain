# "Representative legal sample files": coverage assessment (orchestrator, DRAFT for review)

Scope: assessment only. No sample was relabelled, no sidecar rewritten, no data collected, the dump was not resampled, and no coverage claim beyond the table below is made. Every cell was read from a tracked, registered sample file (the ignored cache was not read). Counting method: a read-only script over the tracked files (`python3 -B -I`), run 2026-11-02; counts are of elements present in the file text.

## 1. What the assignment says, and what it does not

Assignment (pinned blob d90b6665bda34378843fc689a60359a92d04a5c4, "Phase 3", dataset-engineer): "representative legal sample files under datasets/samples small enough for the repository". The text names no sample count, no sampling method and no statistical criterion. None is invented here.

## 2. Engineering interpretation (stated explicitly; a human may adopt or replace it)

For Phase 3, "representative" is read as SHAPE-AND-VARIATION coverage: the legal, repository-sized samples should show the real record shapes, identifier kinds, and the optional/absent-field variation that the Phase 3 contracts and the Phase 4–5 consumers must handle, for each selected source. It is NOT read as statistical representativeness of any population. No sample here supports a population estimate, a sampling-error claim, corpus-wide field-frequency claim or linkage-yield claim, and every sidecar says `representative: false`.

## 3. Coverage table (registered real samples only)

| Source / sample | Path | Observed fields and cases (examples of variation) |
|---|---|---|
| DBLP, 10 records (derived subset of a source-order prefix of the pinned gzip) | `datasets/samples/dblp-real/dblp-real-sample.xml`, `.meta.json` | All 10 are `inproceedings`. Venues in keys: `conf/dac` (7), `conf/igarss` (3). Years 1973 to 2022. Authors per record 1 to 7 (25 author strings). One author carries an `orcid` attribute (`conf/dac/DuanWLL0ZM22`). Four author strings carry DBLP numeric homonym suffixes (e.g. `Hai Jin 0001`). Elements present inside the wrapper root `dblp-real-sample`: `inproceedings, author, title, year, booktitle, ee`. All author strings are ASCII. Entities were expanded and title markup stripped by the sampler, so it is not a byte-identical extraction |
| OpenAlex, 5 works (live API, minimized) | `datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl`, `.meta.json` | All 5 `conference-paper`; publication years 2003, 2005, 2007, 2017, 2022. Authorships per work 1 to 7. `author.orcid` present for 7 of 7, 3 of 3, 0 of 3, 2 of 5, 1 of 1 authorships (13 total). Further candidate iDs under `author.observed_orcids` (6 beyond the 13), so some authors carry more than one candidate. Institutions listed per work 7, 5, 3, 5, 0 (one work has none). Expected 15 top-level keys per work |
| Crossref, 1 work (live API, minimized; 1 of 5 allowlisted DOIs) | `datasets/samples/api-pilot/crossref/crossref-works.minimized.jsonl`, `.meta.json` | Type `proceedings-article`; 7 authors with `given`, `family`, `sequence`, `affiliation` and `role` keys; `issued` date-parts `[2022, 7, 10]`; `container-title`, `publisher`, `prefix`, `member`, `is-referenced-by-count`, `published-online`, `published-print`; no ORCID string anywhere (inventory) |
| ORCID, 1 CSV row (live API, one lookup) | `datasets/samples/orcid-csv/orcid-csv-lookup.csv`, `.meta.json` | Header `orcid,given-names,family-name`, one data row. Public registry fields only; not an identity verdict |
| Cross-source | the above, plus `datasets/schemas/orcid-sample-inventory.md` | ORCID strings appear in two providers' records (a DBLP attribute; OpenAlex fields) and in none of the Crossref record; inventory: 32 occurrences, 19 unique iDs, all provider assertions, none chosen among |
| Synthetic fixtures (NOT real, listed only to separate them) | `datasets/samples/fixtures/` (labelled synthetic) | Parser edge cases such as several or missing `ee`, missing year, two DOIs on one work, no DBLP key. Their own notes say real shapes of symbolic entities, `rel`, title markup and homonym suffixes were unverified when written (the real DBLP sample above does show homonym suffixes) |

## 4. Variation examples versus population coverage

Examples of source/schema variation the registered samples DO show: single- and multi-author records; with and without ORCID strings; DBLP homonym suffixes; multiple candidate iDs per author; with and without institutions; a 49-year spread in DBLP years (1973 to 2022); three providers' differing schemas for one kind of work (conference paper).

What they do NOT show, and are not offered as showing: any statistical representativeness; population or corpus-wide coverage of venues, types, years, languages or fields (DBLP records come from a source-order prefix and only two conference series); field-presence rates; DOI coverage; linkage yield; behaviour of any record type outside those listed.

## 5. Remaining narrow gap (identified, NOT waived)

Under the interpretation in section 2, one requirement is left unresolved rather than met:

- **G1. Raw-fidelity and non-`inproceedings` DBLP shapes.** No registered real DBLP record is an `article`, `proceedings`, `book`, `incollection`, thesis or person (`www`) element; no real record shows raw character entities, title markup, or a `journal` field; the real subset is normalized and field-selected. Fixtures cover some of these synthetically, with their real shapes noted as unverified. Who needs it: the Phase 4 parser design. Not claimed to be required by the Phase 3 gate text; the assignment text does not say.
- **G2. ORCID record payload shape.** The only real ORCID observation is a three-field CSV row; no real ORCID record or works payload is registered, and the CSV route does not cover them.

This assessment does not declare G1 or G2 closed, waived, or acceptable. Acceptance by the human would record that the human chose to carry them as known limitations, which is the human's decision; closing them would need a new human-issued, bounded work order, which is not requested here. Crossref's single record and OpenAlex's five-work set also remain thin evidence for field-presence variation, as stated in section 4.
