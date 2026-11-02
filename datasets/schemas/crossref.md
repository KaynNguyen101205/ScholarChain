# Crossref schema notes

Source facts are inherited from Phase 3A, observed 2026-11-01, and were not re-checked in 3B. Evidence: `docs/agent-runs/phase-03/phase-3a/03-dataset-engineer-report.md`, corrected by `07-addendum.md` section 1.

## Source facts

- The public file is a tar of JSONL, 208 GB compressed by the publisher's figure, with "nearly 180 million records".
- It is annual, and it covers "up to and including part of March 2026".
- DOI is the key.
- Records carry ORCID and ROR identifiers when supplied.
- "not all records have the same completeness or quality of metadata".
- REST items "can be reindexed" during a search.
- Abstracts are subject to publisher or author copyright.

**Field names: the 3A evidence contains no Crossref field list, and the synthetic Crossref fixture uses a neutral shape for that reason, so it must not be used to test a Crossref parser.** The names of the 15 item fields that one real response returned are now observed; see "Observed in the executed batch" below. That is one record, not a schema specification.

## Linkage fields

These are logical fields, not source field names: DOI, plus ORCID and ROR when deposited. Title, author, year, and venue come from the course spec's preferred keys.

Any iD here is a deposit assertion, not ORCID evidence.

## Proposed normalized contract

Nothing here is frozen. Record definitions belong to `domain-engineer`, and match policy belongs to `entity-resolution-engineer`.

- No sample may contain abstracts.
- Found and 404 lookups are both kept as evidence.

## Phase 3H documentation findings (REST works)

Provenance, stated exactly: the URL list came from ChatGPT (Phase 3H work order, section 3). The orchestrator (Claude) fetched the pages with a WebFetch tool that returns a SUMMARY produced by a small model, not a verbatim page, so quoted words may be paraphrased by the tool. The human is not recorded as having read them, and no documentation page was saved locally (no local capture of any documentation page exists). The observations in the next section come from the one executed API batch, not from these pages. Record: `docs/agent-runs/phase-03/phase-3h-enrichment/02-documentation-research.md`. Reported content:

- Access page: three pools. The public pool needs no authentication or identification. The polite pool uses a `mailto` parameter or an agent header, which is strongly recommended but not required. Metadata Plus needs a token. Public-pool limits are listed as rate 5 and concurrency 1 with no stated time unit, and the interval is reported in the `x-rate-limit-interval` response header.
- Tips page: use `select` to retrieve only needed metadata. Default rows 20, maximum 1000. Cache responses locally. Back off on 429.
- `rest-api-doc` README (reported as deprecated in favour of `api.crossref.org`): the `doi` filter is listed as "metadata describing the DOI", and `select` is shown as `?sample=10&select=DOI,title`.
- `api_format.md`: work fields `DOI`, `title`, `container-title`, `author`, `issued`, `type`, `published-print`, `published-online`, `indexed`, `deposited`, `created`, `member`, `prefix`, `publisher`, `ISSN`, `ISBN`, `funder`, `link`, `reference`, `abstract`, `license`, `is-referenced-by-count`. Author sub-fields `given`, `family`, `ORCID`, `authenticated-orcid`, `affiliation`. `abstract` is an optional string, so it stays out of `select`. The page does not say which names `select` accepts, and the exact `filter=doi:{doi}` form was assembled from the filter table and the `select` and `rows` notes, not from a literal example. The provider validates it at request time, and an unknown name would show as a 4xx.

The pilot request, fixed in `capture_api_pilot.py`: `GET https://api.crossref.org/works?filter=doi:{doi}&rows=1&select=DOI,title,container-title,author,issued,type,published-print,published-online,created,deposited,indexed,member,prefix,publisher,ISSN,ISBN,is-referenced-by-count`. It never selects `abstract`, `reference`, `link`, `funder` or `license`. Public pool: no `mailto`, no contact address and no token, because none exists to use. The polite pool was not used. HTTP 200 with zero items is recorded NO_MATCH. A returned item key that is forbidden (`abstract`, `reference`, `link`, `funder`, `license` and the other forbidden names) stops the provider and the body is not stored. A top-level item key that is merely outside the select list, such as a provider-added companion field, does not stop the provider: the body is stored and the key is recorded as `unexpectedTopLevelKeys` for a human.

## Observed in the executed batch (Phase 3H, 2026-11-02)

Source: the one batch `api-pilot-2026-11-02-b1`, as observed by the orchestrator (`docs/agent-runs/phase-03/phase-3h-enrichment/08-capture-observations.md`) and in the minimized sample `datasets/samples/api-pilot/crossref/`. One answered request, then HTTP 429. These are observations of a single record, not a schema specification and not corpus statistics.

- Request 1 (`filter=doi:10.1145/3489517.3530546&rows=1&select=...`) returned HTTP 200. The envelope was `status: ok`, `message-type: work-list`, `message-version: 1.0.0`; `message` held `facets`, `total-results` (1), `items` (1 item), `items-per-page` (1) and `query` (`start-index` 0, `search-terms` null). The `select` parameter was accepted. The returned `DOI` equalled the requested DOI.
- Item keys, exactly 15 and all inside the select list: `indexed, publisher, published-print, DOI, type, created, is-referenced-by-count, title, prefix, author, member, published-online, container-title, deposited, issued`. `ISSN` and `ISBN` were selected but absent for this record. No unexpected key and no forbidden field appeared.
- Shapes seen: `title` and `container-title` are arrays of strings; dates (`issued`, `published-print`, `published-online`) are `{"date-parts": [[y, m, d]]}`; `created`, `deposited` and `indexed` add `date-time` and a millisecond `timestamp`; `member` and `prefix` are strings; `is-referenced-by-count` is an integer; `type` was `proceedings-article`.
- `author[]` (7 authors) carried `given`, `family`, `sequence`, `affiliation` (a list of `{name}`) and `role` (a list of `{vocabulary, role}`). `role` is not in the author sub-field list of the documentation summary. No author carried an `ORCID` string in this record.
- Source-update fields recorded as returned, none chosen as the equivalent of `sourceUpdatedAt`: `indexed` 2026-10-28T16:55:21Z, `deposited` 2025-06-17T19:02:18Z, `created` 2022-08-23T23:19:29Z.
- Public pool, as seen in response headers: the answered response carried `x-rate-limit-limit: 1` and `x-rate-limit-interval: 1s`. Request 2 (DOI `10.1109/IGARSS.2017.8127922`), about one second after request 1, returned HTTP 429 with only `content-length: 0` and `date` retained, and its body was not read. Per the order Crossref was stopped, requests 3 to 5 were skipped, and nothing was retried or re-routed. The documentation summary had shown a rate of "5" with no unit, so the public pool was stricter in practice. This describes one run, not a general limit.
- Coverage: 1 of the 5 allowlisted DOIs. That is not a found-rate or overlap estimate.

## Open schema questions

| Question | Next step |
|---|---|
| Exact field names | 15 item fields observed on one record (see above). `ISSN` and `ISBN` were absent on it. Other records may differ |
| REST base URL | `https://api.crossref.org/works` returned HTTP 200 for the exact-DOI filter once |
| Batch DOI filter limits | Read the REST API filter documentation. The pilot issues one DOI per request |
| `sourceUpdatedAt` equivalent | The batch recorded `indexed`, `deposited` and `created` as returned. Which one is the equivalent is not chosen |
| Polite-pool mechanics | Documented above. No project contact address exists, so the pool was not used. A later batch against the public pool would need spacing well above 1 s and a new order |
| 2026 Requester Pays object key | Human-approved listing |
| 2026 sample link target | Read the page under an approved order |
| Overlap with DBLP | 1 of 5 allowlisted DOIs answered before the 429. No found or 404 rate is established and no percentage is stated |
