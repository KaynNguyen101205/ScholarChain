# Bulk and API-capture provenance

Source facts here are inherited from Phase 3A, observed 2026-11-01, and were not re-checked in 3B. The field lists are proposals from `docs/agent-runs/phase-03/phase-3a/07-addendum.md` section 2. They are not accepted, and they do not define `modules/core` records, which `domain-engineer` owns.

## Source facts

| Source | Bulk extraction | Live API capture | Release metadata only |
|---|---|---|---|
| DBLP | Records from `dblp-2026-10-03.xml.gz` | Not planned | DOI, MD5, ETag, size |
| OpenAlex | Records read from the 2026-10-14 bucket contents, until replaced | REST responses. "The API updates continuously" and excludes XPAC by default | Manifest date, ETag, counts. Works have no release field |
| Crossref | Records from the 2026 annual file, covering part of March 2026 | REST responses. Items "can be reindexed" during a search | Torrent DOI, 208 GB, about 180M records |
| ORCID | Members of `ORCID_2026_10_*.tar.gz`, snapshot 2026-10-13 | API responses, governed by the service terms | Figshare DOI, per-file MD5 |

## Attribution rule

A record may carry a release identifier only if it was extracted from that release. An API record uses a capture identifier instead, and it must not sit under a `snapshot=<release>` partition.

The validator enforces this as follows:

- Routes, API artifacts, and API real samples: release keys, `snapshot=` values, and values matching a bulk release identifier or partition label recorded in the manifest are rejected. A date on a source time field such as `updated_date` is allowed, because it is not a release identity. Rules are in `manifest-schema.md`.
- Every synthetic fixture record, JSONL and XML: the same rejections apply, whatever its mode. In XML this covers element names, attributes, and text, and a partition label anywhere in text. A record that carries envelope fields must state `acquisitionMode`, and every record in the capture fixture must.
- One exception: a `BULK_EXTRACT` capture fixture record needs a release to test the bulk envelope, so it may carry `releaseId` and `fileUri`. `releaseId` must be `fixture-release-*`, and `fileUri` must be exactly `s3://${RAW_BUCKET}/<source>/snapshot=<releaseId>/<file>`. Any other release key on it fails.
- A `BULK_EXTRACT` record that carries `captureBatchId` or another capture field fails.

These checks match keys and known values. A release written in a form the manifest does not record is not detectable.

## Proposed: minimum API capture fields

| Group | Fields |
|---|---|
| Mode | `acquisitionMode = LIVE_API`, `sourceType`, `captureBatchId` |
| Request | `endpointTemplate`, canonical sorted `requestParams`, `apiVersion`, with credentials and contact addresses redacted |
| Time | `retrievedAt` (UTC), excluded from all stable IDs |
| Response | `httpStatus`, `etag` and `lastModified` when present, `rawBodySha256`, `rawBodyByteLength`, `rawObjectUri` |
| Source version | `sourceUpdatedAt`: OpenAlex `updated_date`. Crossref: the batch recorded `indexed`, `deposited` and `created` as returned and chose none. The ORCID equivalent is UNVERIFIED |
| Code | `retrievalScriptCommit`, `normalizerVersion` |

`captureBatchId` points to an immutable batch manifest listing every request.

## Phase 3H pilot: what the first live batch actually records

The pilot batch `api-pilot-2026-11-02-b1` (work order `docs/agent-runs/phase-03/phase-3h-enrichment/00-work-order.txt`) turns part of the proposal above into recorded fields. The script is `datasets/scripts/capture_api_pilot.py`, the policy is `datasets/sampling-policy/api-pilot-2026-11-02.json`, and the order record is `datasets/acquisition-orders/api-pilot-2026-11-02.yaml`. The capture ran ONCE on 2026-11-02 (exit 0, run by the orchestrator under the approved order) and is consumed; these notes describe the machinery and, below, what the batch actually returned. The fields stay a dataset-side record. They do not define `modules/core` records, which `domain-engineer` owns.

Where the batch lives: the ignored cache `datasets/cache/api-pilot/<captureBatchId>/`, holding one body file per stored response, `requests.jsonl` (the immutable batch manifest, one line per planned request including skipped ones) and `batch-record.json`. The batch id is a fixed readable id and carries no release key and no `snapshot=` value.

| Group | Fields recorded per request in `requests.jsonl` |
|---|---|
| Mode and batch | `acquisitionMode = LIVE_API`, `captureBatchId`, `seq`, `provider` |
| Request | `requestDoi`, `endpointTemplate`, `url`, `requestParams` (canonical, sorted by name, decoded). No credentials and no contact address exist to redact |
| Time | `retrievedAt` (UTC, seconds). Skipped requests have `attempted = false` and no time |
| Response | `httpStatus`, `rawBodyByteLength`, `rawBodySha256` (set when the whole body was read), `bodyBytesCounted` (bytes charged to the bound), `bodyStored`, `bodyFile`, `responseHeaders` (whitelist only) |
| Outcome | `outcome` (OK_RECORDED, NO_MATCH, a provider-stopping code, or a SKIPPED code) and `outcomeDetail` |
| Observed schema | OpenAlex: the top-level key set. Both providers: `unexpectedTopLevelKeys`, the top-level keys outside the select list that are not forbidden (the body is stored and the keys are listed for a human, and again in the batch record `notes`). Crossref: `status`, `message-type`, `message-version`, `total-results`, and the item key set |
| Source update | OpenAlex `updated_date` and `created_date`. Crossref `indexed`, `deposited`, `created` as returned |
| Linkage observation | `returnedDoi`, `doiEqualsRequest` (normalized equality), `authorOrcidStrings` (verbatim strings present in the metadata) |

Batch-level fields in `batch-record.json`: script, policy and transport-module sha256, order id, work-order sha256, the allowlist, the bounds, the bounds actually consumed (attempts, cumulative body bytes), per-provider status, the `requests.jsonl` hash, the stored body files, the statements below, and `politePoolMailtoUsed = false`.

Retained response headers are an allowlist: `content-type`, `content-length`, `etag`, `last-modified`, `date`, `retry-after`, and headers matching `x-rate-limit-*` or `x-ratelimit-*`. Cookies, authorization and everything else are dropped.

Statements the batch record carries: live API captures and not a bulk release; no release or snapshot attribution; not DBLP-derived (only the DOI allowlist comes from the registered DBLP subset); not corpus-wide or representative; application-level body-byte accounting, not TCP or TLS traffic accounting; ORCID is BLOCKED and no ORCID request was made.

A DOI equality or an ORCID string in this record is a **source-record linkage observation**. It is not an evaluated researcher-identity decision, not a match, and not a corpus-wide linkage yield. Match policy belongs to `entity-resolution-engineer`.

Still proposed and not recorded by this batch: `apiVersion`, `etag` and `lastModified` as top-level fields (the headers are kept inside `responseHeaders`), `rawObjectUri`, `retrievalScriptCommit` (the script sha256 is recorded instead), `normalizerVersion`, and a `sourceUpdatedAt` equivalent for ORCID. `sourceUpdatedAt` for Crossref stays a labelled choice: the batch records `indexed`, `deposited` and `created` as returned and does not pick one.

The manifest records the batch in the optional top-level list `api_capture_batches` (rules in `manifest-schema.md`). The order record is not edited after issuance: the batch counts as consumed once its batch directory exists, and the result is `batch-record.json`.

### Observed in batch `api-pilot-2026-11-02-b1`

Source: the one batch, as observed by the orchestrator (`docs/agent-runs/phase-03/phase-3h-enrichment/08-capture-observations.md`, `07-batch-record.json`, `07-requests.jsonl`). These are observations of one run over five hand-sized DOIs, not documentation and not corpus statistics. No local capture of any documentation page exists.

- Accounting: 7 GET attempts of 22 allowed (10 were planned), 33,993 application-level body bytes (not TCP or TLS traffic), each response far below 1 MiB. No retry, redirect, pagination, mailto, contact address or credential. The batch record sha256 is `b9d5e19b3f9c31790bbf246ec4e21c84b399c9d77fc5b4b4bf0d22ca88fd4abb`; the record itself lives in the ignored cache.
- OpenAlex: 5 of 5 HTTP 200, all `OK_RECORDED`, the returned DOI equal to the requested DOI after normalization (OpenAlex returns DOIs lower-cased), no unexpected top-level keys.
- Crossref: request 1 HTTP 200 `OK_RECORDED`; request 2, about one second later, HTTP 429. Per the order Crossref was stopped, requests 3 to 5 were `SKIPPED_PROVIDER_STOPPED`, and nothing was retried or re-routed. Coverage: OpenAlex 5 of 5 allowlisted DOIs, Crossref 1 of 5, ORCID 0 (BLOCKED, no request). These counts are not linkage yield.
- Retained headers: OpenAlex `x-ratelimit-limit: 1000`, `x-ratelimit-remaining: 1000`, `x-ratelimit-reset: 30618` on the first response (it fell to 30613 by the fifth, about one per elapsed second, and `x-ratelimit-remaining` stayed 1000), with USD-credit fields (`x-ratelimit-limit-usd: 0.1`, `x-ratelimit-cost-usd: 0`, and similar); their meaning is not interpreted. Crossref `x-rate-limit-limit: 1` and `x-rate-limit-interval: 1s` on the answered response; the 429 response carried only `content-length: 0` and `date`, and its body was not read.
- `retrievedAt` is in whole UTC seconds. The Crossref 429 shows that `min_seconds_between_request_starts` 1.0 was not enough for the public pool's observed 1 request per 1 s window.

Minimized repository samples cut from this batch (Phase 3H stage B) are registered in `real_samples` with kind `LIVE_API_MINIMIZED_RECORDS_SAMPLE`: `datasets/samples/api-pilot/openalex/` (5 records) and `datasets/samples/api-pilot/crossref/` (1 record). Each sidecar carries, per record, the request DOI, actual endpoint and parameters, `retrievedAt`, HTTP status, `rawBodyByteLength` and `rawBodySha256` of the stored response in the ignored cache, plus the source-update fields, so every sample line traces to the cache body. They carry a capture batch id, not a release.

## Proposed: bulk record fields

`acquisitionMode = BULK_EXTRACT`, `releaseId`, `fileUri`, `fileSha256`, and `recordLocator`, which is a DBLP key or a tar member path.

## Open questions

- The mode-aware provenance reference needs a decision by `domain-engineer`. The addendum says `Provenance.sources` cannot be `snapshot` alone.
- `sourceUpdatedAt` for Crossref and ORCID is UNVERIFIED.
- Keeping raw ORCID bodies conflicts with minimization, and no retention period exists. The Phase 3H batch made no ORCID request, so this stays open.
- Whether a stored OpenAlex or Crossref body may be redistributed beyond the minimized samples is undecided. The bodies stay in the ignored cache; only the minimized samples are in the repository.
- Whether provider-asserted ORCID iD strings in a tracked sample may be kept is treated as a source assertion in CC0 or factual metadata, flagged for human confirmation.
- The Crossref public pool's practical limit (1 request per 1 s window observed, against a documentation summary of "5" with no unit) means any later batch needs a larger spacing and a new order.
- Whether manifest date and ETag alone identify an OpenAlex release after replacement is UNVERIFIED.

## ORCID CSV lookup (Phase 3I)

The one authorized ORCID public CSV-search lookup is NOT recorded here or under `api_capture_batches`. It has its own order (`datasets/acquisition-orders/orcid-csv-2026-11-02.yaml`), policy (`datasets/sampling-policy/orcid-csv-2026-11-02.json`), script (`datasets/scripts/capture_orcid_csv.py`), transport and manifest list (`orcid_csv_lookups`). Its cache is `datasets/cache/orcid-csv/<batch>/` with `01-orcid-csv.body` (only for a stored 200 body), `requests.jsonl` and `batch-record.json`; its provenance fields are the request (URL and parameters), UTC `retrievedAt`, HTTP status, `rawBodyByteLength`, `rawBodySha256`, content type, whitelisted response headers, the observed format (header row, column count), the script, policy and transport sha256, the order id and work-order sha256, and the bounds consumed. It is a LIVE_API request with no release or snapshot attribution, not DBLP-derived, not an authenticated identity and not a researcher-match verdict. Details: `datasets/schemas/orcid.md`.

**Observed (2026-11-02, the one lookup, now consumed).** Batch `orcid-csv-2026-11-02-b1`: 1 GET attempt, 63 application-level body bytes, HTTP 200, `text/csv;charset=UTF-8`, header row present, 1 data row, 3 columns, outcome `OK_RECORDED`, `rawBodySha256` `f760836f14346761e661b8549313be6567c955724a5eb08c84dd4574967034cc`. The request record has `requestHeadersSent` (what was sent) and `responseHeaders` (the whitelisted headers that came back: `content-length`, `content-type`, `date`). There is NO field named `retainedHeaders`; `responseHeaders` is not null. The whitelist (`content-type`, `content-length`, `etag`, `last-modified`, `date`, `retry-after`, `x-rate-limit*`) kept three headers and the response carried none of the others that it covers, so no rate-limit header was seen. Anything else the server sent was dropped by design (no cookie or authorization is ever kept). The exact bytes are the repository sample `datasets/samples/orcid-csv/orcid-csv-lookup.csv` with a sidecar; registration rules are in `schemas/manifest-schema.md`.

## OpenAlex venue-year batch (U4 option A2, DRAFT, not issued)

Batch `openalex-venue-year-2026-11-08-b1` (kind `openalex-venue-year`, policy `datasets/sampling-policy/openalex-venue-year-v1.json`,
capture `datasets/scripts/capture_openalex_venue_year.py`, transport `openalex_venue_year_transport.py`, finalizer
`finalize_openalex_venue_year.py`) records list-response provenance, which the single-lookup pilot did not need. Everything
stays in `datasets/cache/openalex/<batch id>/`:

- `stage-r/` and `stage-f/`, each with `attempt-started.json` (the exclusive marker: a started stage is consumed; a stage
  whose directory holds any file, such as its report or summary, `requests.jsonl` or an `NNN.body`, is refused too, so
  deleting some of its files does not reopen it),
  `requests.jsonl` and `NNN.body` files. Each request line holds `seq`, `stage`, `name` (R1 to R4, `F-<year>-p<page>`,
  `S-<work id>`), the full `url` (endpoint template plus parameters: filter, `select`, `per_page`, `page`, `sample`, `seed`,
  `corpus`), `endpoint_template` (the policy template), `planned_credits`, UTC `retrieved_at`, `http_status`, `outcome`,
  `raw_body_sha256`, `raw_body_byte_length`, `body_file`, `cumulative_body_bytes`, `credits_used_header`,
  `remaining_header`, `credits_used` and `credits_source` (`header` or `meta.cost_usd`) and `credits_spent_total` (both
  stages). An attempt has one request line whenever the request ends by returning or by raising an `Exception`: an
  unexpected error inside a request is that line's `outcome` INTERNAL_ERROR; a DNS, TCP connect or TLS handshake failure
  (no request byte sent) is CONNECT_FAILED; and once the request started to be sent, a socket error other than a timeout
  or an HTTP protocol error, in the send, the status line and headers or the body, is PROTOCOL_ERROR (the request may have
  been sent and billed). LIMIT: an attempt can have no line when a `BaseException` that is not an `Exception` (such as
  `KeyboardInterrupt` or `SystemExit`) interrupts the request or the body read, or when writing the line itself fails
  (`finish`: the body file or the log write); such a failure in `finish` can also count that body twice in the stage's
  running byte total. The marker still consumes the stage, and the finalizer re-derives the accounting from the log and
  the retained bodies. A content check that fails after an HTTP 200,
  including a wrongly typed field or a source group whose count differs from the sum of its year counts (INVALID_ENVELOPE)
  or an unexpected error (INTERNAL_ERROR), adds a separate line with `content_outcome`; nothing is rewritten.
- `stage-r/stage-r-report.json`: candidates (source ID, display name, type, matched pattern), `source_searches` (per search
  `meta_count`, results returned, `complete`) and `source_search_complete`, the core and all-corpus (source, year) counts,
  the plan for all candidates (with `planned_credits`), `credits_used_total` and `stopped_by` (`outcome` and `seq`, plus
  `detail` for INTERNAL_ERROR, the Python exception type name; never message text from a response). No work record.
- `stage-f/stage-f-summary.json`: per stratum the mode (all or sample), pages, records, `meta.count` at page 1 and the
  membership digest (sorted work IDs, LF-terminated); the batch membership digest; `credits_before`, `credits_used`,
  `credits_total_both_stages`; `stopped_by` (as in the Stage R report: `detail` only for INTERNAL_ERROR, the exception type
  name, whether the error was inside a request or elsewhere in the stage).
- From the finalizer, only when Stage F completed (no stop in the summary or the log, and every byline of 100 authorships
  refetched): `<batch id>.provenance.jsonl`, then `<batch id>.minimized.jsonl` (the 15 select fields; a truncated byline
  replaced by its single-entity refetch), so the records never exist without their sidecar. Always: `batch-record.json` (accounting and credits re-derived from the retained
  bodies, hashes and digests, and `stage_f.publication` PUBLISHED, or REFUSED with the reasons).

Per-record provenance for downstream jobs is the sidecar `<batch id>.provenance.jsonl`: one line per minimized record, same
order, with exactly the policy `provenance_fields` (`workId`, `captureBatchId`, `stage`, `seq`, `endpointTemplate`,
`requestParams`, `retrievedAt`, `httpStatus`, `rawBodySha256`, `rawBodyByteLength`, `metaCount`, `pagePosition` (page and
1-based position), `stratumKey` (`conf/dac|<year>`), `updated_date`, `creditsUsedHeader`, `scriptSha256`, `transportSha256`,
`normalizerVersion`, and `bylineRefetch`, null or the request fields of the refetch that replaced the byline). No release
or snapshot attribution. Git may later hold only OpenAlex IDs, hashes, counts, stratum keys and membership digests.
