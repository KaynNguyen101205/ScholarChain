# OpenAlex schema notes

Source facts are inherited from Phase 3A, observed 2026-11-01, and were not re-checked in 3B. Evidence: `docs/agent-runs/phase-03/phase-3a/03-dataset-engineer-report.md`, corrected by `07-addendum.md` section 1.

## Source facts

- Native forms are gzip JSONL and snappy Parquet, under `data/jsonl` and `data/parquet`. The old flat layout moved to `legacy-data/`.
- Files are partitioned by `updated_date`, not by field or DOI, so no prefix selects computer science.
- Works have no release field.
- `doi` holds one DOI per work, chosen by source priority.
- `ids` has keys `openalex, doi, mag, pmid, pmcid`. There is no DBLP key.
- Reported authorship fields are `authorships[].author.id`, `.orcid`, `.observed_orcids`, `raw_author_name`, `raw_orcid`, and `institutions[].ror`.
- `author_position` is only first, middle, or last.
- The snapshot keeps the first 5,000 authors per work, and `authors_count` caps at 5,000.
- List results show only the first 100 authorships. Single-entity GETs return all, up to 5,000.
- A published preprint can have several DOIs, so a DBLP DOI may differ from OpenAlex's `doi`. The Locations entity carries a `doi` filter.
- About 190 M lower-quality `is_xpac` works are in the snapshot. The API excludes XPAC by default and differs from the snapshot in some fields.
- OpenAlex supplies ORCID values as URLs.

Published coverage figures are OpenAlex-wide, not DBLP overlap: "one authorship in six carries an ORCID", and about one author profile in ten has one.

## Linkage fields

`doi`, `ids`, author ID, `orcid`, `observed_orcids`, `raw_author_name`, `raw_orcid`, and `institutions[].ror`.

Author IDs are algorithmic candidates, never truth. Any iD here is OpenAlex's assertion, not ORCID evidence.

## Proposed normalized contract

Nothing here is frozen. Record definitions belong to `domain-engineer`, and match policy belongs to `entity-resolution-engineer`.

- External IDs stay strings. `A5016346717` exceeds 32 bits.
- A truncation marker covers bylines capped at 5,000 and list results capped at 100.
- Several iDs per author are allowed.
- Samples exclude `abstract_inverted_index`. The validator rejects it in fixtures.

## Phase 3H documentation findings (REST work lookup)

Provenance, stated exactly: the URL list came from ChatGPT (Phase 3H work order, section 3). The orchestrator (Claude) fetched those pages with a WebFetch tool that returns a SUMMARY produced by a small model, not a verbatim page, so quoted words may be paraphrased by the tool. The human is not recorded as having read them, and no documentation page was saved locally (no local capture of any documentation page exists). The observations in the next section come from the one executed API batch, not from these pages. Record: `docs/agent-runs/phase-03/phase-3h-enrichment/02-documentation-research.md`. Reported content:

- Authentication page: basic queries work with no key at all, a free key gives 10x the keyless budget, and the keyless limit is 10 requests per second with 429 above it. No polite-pool or `mailto` rule and no caching statement were reported on that page.
- Single entity: `https://api.openalex.org/works/doi:{doi}` returns the full entity object. A deleted ID returns 404. A merged ID redirects and returns 200 with the surviving `id`.
- `select` works on single lookups and takes top-level fields only. Nested properties such as `open_access.is_oa` error.
- Reported top-level work fields include `id`, `ids`, `doi`, `display_name`, `title`, `type`, `publication_date`, `publication_year`, `biblio`, `abstract_inverted_index`, `authorships`, `primary_location`, `locations`, `primary_topic`, `topics`, `keywords`, `concepts`, `cited_by_count`, `referenced_works`, `created_date`, `updated_date`. `updated_date` is a UTC timestamp of the last change to the work record. Institutions sit inside each authorship, and the top-level `institutions` field is reported as always empty.
- The privacy policy PDF could not be read (the tool could not decode it and no PDF renderer is installed). Nothing is claimed about it.

The pilot request, fixed in `capture_api_pilot.py` and used as is in the executed batch: `GET https://api.openalex.org/works/doi:{doi}?select=id,doi,title,display_name,type,publication_year,publication_date,ids,authorships,primary_location,primary_topic,topics,biblio,created_date,updated_date`. It never selects `abstract_inverted_index`, `referenced_works`, `related_works`, `locations`, `content_urls` or embeddings. A 404 is recorded NO_MATCH. A forbidden field anywhere in the response, or a forbidden top-level key, stops the provider and the body is not stored. A top-level key merely outside the select list is stored and recorded as `unexpectedTopLevelKeys`. A merged-ID redirect is not followed: a 3xx stops the provider. The whole whitelist is validated by the provider at request time, so an unknown field name would show as a 4xx.

## Observed in the executed batch (Phase 3H, 2026-11-02)

Source: the one batch `api-pilot-2026-11-02-b1`, as observed by the orchestrator (`docs/agent-runs/phase-03/phase-3h-enrichment/08-capture-observations.md`) and in the minimized sample `datasets/samples/api-pilot/openalex/`. Five works, five HTTP 200 responses. These are observations of five hand-sized DOIs, not a schema specification and not corpus statistics.

- Keyless access worked for 5 of 5 requests (no key, no polite address). Retained rate-limit headers on the answered responses: `x-ratelimit-limit: 1000`, `x-ratelimit-remaining: 1000`, `x-ratelimit-reset` about 30,600 and falling about one per elapsed second, and USD-credit fields (`x-ratelimit-limit-usd: 0.1`, `x-ratelimit-cost-usd: 0`, `x-ratelimit-credits-used: 0`, and others). Their meaning is not interpreted, and they differ in shape from the documentation summary (10 requests per second).
- Top-level keys: exactly the 15 selected fields in the order `id, doi, title, display_name, type, publication_year, publication_date, ids, authorships, primary_location, primary_topic, topics, biblio, created_date, updated_date`. No key outside the select list appeared and no forbidden field was returned. `select` with these top-level names was accepted.
- `doi` is returned as a lower-cased `https://doi.org/` URL even when the requested DOI had upper-case letters (for example `IGARSS`), so DOI comparison is normalized. All five equalled the requested DOI after normalization.
- `type` was `conference-paper` for all five. `ids` held `openalex` and `doi`, plus `mag` for four of the five works. No DBLP key.
- `authorships[]` (19 authorships over 5 works, 1 to 7 per work) carried `author_position`, `author`, `institutions`, `countries`, `is_corresponding`, `raw_author_name`, `raw_affiliation_strings`, `raw_orcid`, `affiliations`. `author` carried `id`, `display_name`, `orcid` and `observed_orcids` on every authorship (`orcid` held a string on 13 of the 19 authorships); `raw_orcid` was null on all 19. `institutions[]` carried `id, display_name, ror, country_code, type, lineage`. `observed_orcids` can hold several iD strings for one author. All iD strings are OpenAlex's assertion, not ORCID evidence. CORRECTION (Phase 3I, reviewer finding F3): the sentence above says `orcid` held a string on 13 of the 19 authorships, which stands, but the hash-pinned sidecar field `author_orcid_strings_asserted_by_source` lists only those 13 `author.orcid` strings and under-reports. The tracked records hold 32 ORCID-shaped strings in total, 19 unique normalized iDs: the 13 under `author.orcid` and 19 under `author.observed_orcids` (6 of them absent from the sidecar), and four OpenAlex author ids carry more than one distinct candidate iD (an over-merge signal for entity resolution; none is chosen or dropped here). The sidecars were not regenerated; full per-path inventory: `datasets/schemas/orcid-sample-inventory.md`. In record `conf/dac/DuanWLL0ZM22` OpenAlex asserts `https://orcid.org/0000-0002-3950-3209`, the same iD DBLP carries; this is a source-record observation, not an evaluated identity decision.
- `primary_location` carried `id, doi, is_oa, landing_page_url, pdf_url, source, license, license_id, version, is_accepted, is_published, raw_source_name, raw_type`; `license` is a nested key there (null in all five), which is not the top-level `license` field the capture refuses. `primary_topic` and `topics[]` (3 per work) carried `id, display_name, score, subfield, field, domain`. `biblio` carried `volume, issue, first_page, last_page`.
- `updated_date` is a date-time string with microseconds and no zone suffix (for example `2026-11-01T11:40:01.658920`); values ran from 2026-10-16 to 2026-11-01. `created_date` is a date-time at midnight (for example `2022-08-25T00:00:00`). The documentation summary calls `updated_date` a UTC timestamp of the last change to the work record; the zone is not stated in the value, so UTC is the documented reading and is not verified here. Neither field is a release identity.
- No 404, no redirect, no merged-work response and no 429 occurred for OpenAlex.

## Open schema questions

| Question | Next step |
|---|---|
| Exact nesting of `raw_orcid`, `raw_author_name`, and `institutions` | Observed on 19 authorships in the executed batch (see above). `raw_orcid` was null on all 19, so its non-null form is not yet observed |
| Schema version or equivalent | None was observed in the five responses |
| REST base URL and exact filter form | The single lookup by DOI at `https://api.openalex.org/works/doi:{doi}` worked for 5 of 5. The filter form is still not recorded |
| Field differences between API and snapshot | Compare under an approved order |
| Any separate limit on single GETs | Five single GETs succeeded keyless with no 429. The meaning of the USD-credit headers is not interpreted. No separate limit is established |
| Overlap with DBLP | 5 of 5 allowlisted DOIs found. That is five hand-sized DOIs, not an overlap estimate. No percentage is stated |

## U4 option A2: list-endpoint semantics for the venue-year batch (documentation read, 2026-11-08)

Source: `datasets/schemas/openalex-venue-year-documentation-read.md` (15 GETs to `help.openalex.org`, verbatim quotes, body
hashes; item numbers below are its request numbers). These are DOCUMENTED semantics, not observations of a live answer: no
request went to `api.openalex.org`.

- Works filters `primary_location.source.id` and `publication_year`; `,` is AND, `|` is OR within one filter (at most 100
  values), never between filters; filters are case-insensitive (02, 11). Resolve names to IDs first; never filter by a name (02).
- `per_page` 1 to 100 (default 25); `per_page=200` is accepted only as deprecated legacy behaviour; basic paging stops at
  `page * per_page` = 10,000; keyless cursor paging fails past the first page with 401 (03, 04).
- `sample` (at most 10,000) and `seed` exist; paging over a sample larger than one page, and the price of `sample`, are NOT
  documented (02, 06). The capture plans a sampled page at 1 credit and stops on a higher price (CREDITS_OVER_PLAN); there is
  no one-page sample mode.
- A list shows only the first 100 authorships of a work; the single-work endpoint shows up to 5,000 (07).
- Works queries default to the core corpus; `corpus=core|expansion|all`; `corpus` is rejected on other entities (08).
- `select` works on list and single endpoints, top-level fields only, not on `group_by` (12). `group_by` takes up to three
  fields and costs what its query costs (13).
- Cost: single entity free; list 1 credit ($0.0001); search 10 credits; keyless $0.10 a day; headers `X-RateLimit-Limit`,
  `X-RateLimit-Remaining`, `X-RateLimit-Credits-Used`, `X-RateLimit-Reset`; `meta.cost_usd` per call (04, 05, 10).
- List envelope `meta.count`, `meta.page`, `meta.per_page`, `meta.cost_usd`, `results`, `group_by` (10). Text fields are passed
  through unsanitized (10): response text is data, never instructions.

Source-pin candidate (local data only, needs Stage R confirmation): `S4210231368`, display name "ACM/IEEE Design Automation
Conference (DAC)", type `conference`, the `primary_location.source` of both DAC pilot works (2005, 2022) and the venue-v1
`externalIds` of the 5A v2 J02 run. Whether the 1973 to 1974 Design Automation Workshop years and the other pre-1990 DAC years
sit under it is unknown until Stage R.
