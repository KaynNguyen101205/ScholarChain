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

## OpenAlex venue-year batches (U4 option A2)

A batch of kind `openalex-venue-year` (policy `datasets/sampling-policy/openalex-venue-year-v1.json`, capture
`datasets/scripts/capture_openalex_venue_year.py`, transport `openalex_venue_year_transport.py`, finalizer
`finalize_openalex_venue_year.py`) records list-response provenance, which the single-lookup pilot did not need. Batch
`openalex-venue-year-2026-11-08-b1` was issued by the human for Stage R only (record 206); its Stage R ran once and is
consumed, and its files stay in its directory. The manifest records it EXECUTED and CONSUMED (work order 5A-DSE-A2-R5,
human order record 358 D12 BD-4; `datasets/schemas/manifest-schema.md`), so the validator reports both of its stages
NOT_EXECUTABLE; record 206 and the cached files are unchanged. Batch b2 is registered DRAFT and not issued (work order
5A-DSE-A2-B2P under human order record 358 section B): order
`datasets/acquisition-orders/openalex-venue-year-2026-11-10.yaml`, entry `openalex-venue-year-2026-11-10-b2`, with b1's
reviewed scope, bounds, stops and credits unchanged. Its ids carry a proposed UTC issuance date; the issuance change
re-derives them for the actual UTC date on which the human issues it (`datasets/scripts/build_openalex_venue_year_issuance.py`,
D12 BD-3), and it must cite its own issuance and ruling records, never record 206 (D12 BD-1). No other batch is registered,
and none is issued.

Credits by UTC day (human order record 358, D12 BD-2). Billed credits count against the UTC day on which the request was
made (its `retrieved_at` date), not the batch's order date. Two figures are kept apart and never merged:

- accounted credits: `credits_used`, `credits_used_total` and `credits_spent_total`, counted by the capture only after a
  completed body read; the credit stops (CREDIT_CAP within the batch's 112) use these;
- header-stated credits: the `X-RateLimit-Credits-Used` value the response headers stated, whether or not the body was then
  read (`credits_header_observed` and `credits_header_observed_total` since work order 225; for b1, whose log predates
  them, the raw `credits_used_header`).

Batch b1 made one request, R1 on 2026-11-09 UTC (order date 2026-11-08): its headers stated `X-RateLimit-Credits-Used: 10`
and `X-RateLimit-Remaining: 990`, and its body read failed (PROTOCOL_ERROR), so the capture accounted 0 (`credits_used_total`
0 in its Stage R report) while 10 credits were billed. Its EXECUTED record keeps both, per UTC date:
`{utc_date: "2026-11-09", accounted: 0, header_stated: 10}`. The billed 10 count against 2026-11-09 UTC; they never count
inside another batch's 112-credit cap. A later batch run on the same UTC day is permitted by the intended execution plan
only if its approved ceiling (112) plus the usage known for that UTC day (the header-stated credits the tracked execution
records list for that date; 10 for 2026-11-09) fits the keyless daily allowance (1,000 credits as the `x-ratelimit-limit`
header stated in the Phase 3H pilot; b1's R1 left 990), and its runtime headroom checks pass: CREDIT_HEADROOM stops a stage
when `X-RateLimit-Remaining` falls below the credits the stage still plans, and CREDIT_CAP keeps the batch within 112. The
capture does not read other batches' records: the same-day condition is checked by whoever runs the batch, from the tracked
records, before it runs; the capture enforces only the runtime checks. LIMIT: usage of the same allowance by anything else
that day (another process or user behind the same address) is not known to these records; the runtime headroom stop is the
only guard against it.

Per-batch configuration (work order 5A-DSE-A2-R1, human order 276 section 2; record 241 finding 6). No script names a
batch. A batch id is `<order id>-b<N>` with order id `openalex-venue-year-YYYY-MM-DD`, and everything else is derived from it
and bound to that batch's own manifest entry and issued order. Since work order 5A-DSE-A2-R5 (D13) the date must be a real
calendar date and `N` a positive integer without a leading zero, in the capture, the finalizer and the validator alike;
b1's id is unchanged and valid. The capture's and the finalizer's dry runs check `--batch-id` before printing anything and
refuse an invalid one with a usage error (exit 2; work order 5A-DSE-A2-R6). A new batch's order id carries the actual UTC date on which the human issues its order (D12
BD-3), derived with the batch number by the capture's `batch_identity`, and each batch cites its own issuance record (D12
BD-1, `OPENALEX_VENUE_YEAR_AUTHORITY_REUSE`):

- order file `datasets/acquisition-orders/<order id>.yaml` and batch directory `datasets/cache/openalex/<batch id>/`;
- validator (`check_venue_year_batch`, `check_venue_year_order`): the entry's `id` and `order_id` agree, its `order.path` and
  `cache_dir` are the derived ones, and its order file names the same `order_id`, `batch_id` and `destination`; ids are unique
  across `api_capture_batches` (`API_BATCH_DUPLICATE_ID`) and order ids across venue-year entries
  (`OPENALEX_VENUE_YEAR_DUPLICATE_ORDER`), so two batches never share an order file, a directory or a marker;
- capture: `--execute` needs `--batch-id`; the gate selects the one entry with that id and re-checks the derived order path
  and directory against the entry, the order file's bytes against the entry's pin, and the order's `order_id`, `batch_id`,
  `destination` and state; the attempt markers, the Stage R report and the Stage F summary record that batch id; Stage F
  reads that batch's Stage R report and requires the confirmation and the report to name that batch;
- finalizer: `--finalize` needs `--batch-id`; the default directory is that batch's; every started stage's attempt marker
  must record that batch id; `batch-record.json`, `captureBatchId` and the `<batch id>.provenance.jsonl` and
  `<batch id>.minimized.jsonl` names carry it.

Follow-up (work order 5A-DSE-A2-R2; records 300 and 312). The transport applies its four URL shapes with `re.fullmatch`
(the patterns are unchanged): with `match`, the closing `$` also matched before a final newline, so a URL ending in one
passed the check (the newline was not part of the sent path); it is now refused before any connection, and every URL the
capture builds still passes. The finalizer shape-checks `--batch-id` whenever it is given, with or without `--batch-dir`
and in the dry run, and a malformed id is a usage error before anything is read. In the tests, NetworkInspection
(`datasets/tests/test_cli_and_offline.py`) requires every venue-year `HttpsTransport` construction to pass
`connection_class` (the loopback TLS module: its own `loopback_connection_class(...)`), forbids calling the venue-year
`build_real_transport()`, follows every binding form of the TLS module's `LOOPBACK` and every reach-through form it knows,
and reports getattr with a computed name, reflection, dynamic imports, `sys.modules` lookups and unresolved file loads
instead of passing them. LIMIT: it is a syntax-tree check; the older transports (no `connection_class` seam) are left to
their modules' own fail-hard mocks, and the six exact deliberate probes of those mocks in three older test modules are
tolerated there only.

Production endpoints, host, URL shapes, request, byte, credit and timeout limits are unchanged by this. Everything stays in
`datasets/cache/openalex/<batch id>/`:

- `stage-r/` and `stage-f/`, each with `attempt-started.json` (the exclusive marker: a started stage is consumed; a stage
  whose directory holds any file, such as its report or summary, `requests.jsonl` or an `NNN.body`, is refused too, so
  deleting some of its files does not reopen it),
  `requests.jsonl` and `NNN.body` files. Each request line holds `seq`, `stage`, `name` (R1 to R4, `F-<year>-p<page>`,
  `S-<work id>`), the full `url` (endpoint template plus parameters: filter, `select`, `per_page`, `page`, `sample`, `seed`,
  `corpus`), `endpoint_template` (the policy template), `planned_credits`, UTC `retrieved_at`, `http_status`, `outcome`,
  `raw_body_sha256`, `raw_body_byte_length`, `body_file`, `cumulative_body_bytes`, `credits_used_header`,
  `remaining_header`, `credits_used` and `credits_source` (`header` or `meta.cost_usd`) and `credits_spent_total` (both
  stages). `credits_used_header` and `remaining_header` hold the raw `X-RateLimit-Credits-Used` and `X-RateLimit-Remaining`
  values only when the whole value is a short token (at most 32 characters, each a letter, digit, space or one of
  `. , + -`; the shape is not numeric only, so a word such as `ten` is copied too); any other value is recorded as
  `unrecognized` and never copied, and an absent header is null (record 242, work order 5A-DSE-A2-R1, wording corrected
  in work order 5A-DSE-A2-R2; the credit stops still read the header itself, so no stop changes). An attempt has one request line whenever the request ends by returning or by raising an `Exception`: an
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
  Added by work order 225 (human order 223 section 2; no earlier field or counter changes meaning, and a line written
  before it simply lacks these fields, which the finalizer does not read):
  - On every line whose response headers arrived: `framing_headers`, the allowlisted body-framing headers that were
    present (`content-length`, `transfer-encoding`, `content-encoding`, `content-type`; a value outside the plain
    header-token shape, or longer than 128 characters, is recorded as `unrecognized`; the whole value must match, so a
    trailing line break is not accepted either), and `credits_header_observed`, the
    `X-RateLimit-Credits-Used` integer as soon as the headers arrived (null when absent or not an unsigned integer).
    `credits_used` is still written only after a completed body read, so a billed request whose body read failed has
    `credits_header_observed` and no `credits_used`. `credits_header_observed` is a record of what the server stated, not
    credit accounting: the credit stops still use `credits_used`.
  - On a PROTOCOL_ERROR or TIMEOUT line only: `failure_class`, a class name and never a message (the class a transport
    wrapper names as its `original_class`, such as `IncompleteRead`, `RemoteDisconnected` or `ConnectionResetError`, else
    the exception's own class, such as `SSLError`, `TimeoutError`, `RequestDeadline` for the spent request deadline, or
    `IncompleteBody` for a Content-Length body that ended early; a name outside `[A-Za-z_][A-Za-z0-9_]{0,63}` is
    `unrecognized`; null when the capture's own deadline check stopped the body read without an exception), and
    `failure_phase`, one of `connect` (DNS or TCP connect, or the deadline found spent when connect returned), `tls` (the
    TLS handshake), `send`, `headers` (awaiting or reading the status line and headers) or `body`; null when unknown.
    CONNECT_FAILED, TRANSPORT_REFUSED and every other outcome carry neither field.
  - LIMIT (observed on CPython 3.12.3 with OpenSSL 3.0.13, loopback tests in `datasets/tests/test_openalex_venue_year_tls.py`):
    `http.client` wraps the socket with `suppress_ragged_eofs`, and `SSL_read_ex` reports a TCP reset as an EOF, so a reset
    and a TLS end without close_notify both read as an end of stream. After the headers they are recorded as
    `IncompleteBody` (Content-Length) or `IncompleteRead` (chunked); before the status line as `RemoteDisconnected`. The
    class therefore does not separate a reset from a clean or ragged close. An invalid TLS record is `SSLError`; its
    OpenSSL reason is not recorded. These classes are tied to that build (record 241 finding 2): the loopback tests accept
    the documented classes (a reset may also read as `ConnectionResetError`, a TLS end without close_notify as
    `SSLEOFError`) and, on another CPython or OpenSSL build, skip with the observed class and the build named instead of
    failing; outcome and phase are asserted on every build.
- `stage-r/stage-r-report.json`: candidates (source ID, display name, type, matched pattern), `source_searches` (per search
  `meta_count`, results returned, `complete`) and `source_search_complete`, the core and all-corpus (source, year) counts,
  the plan for all candidates (with `planned_credits`), `credits_used_total` and `stopped_by` (`outcome` and `seq`, plus
  `detail` for INTERNAL_ERROR, the Python exception type name; never message text from a response). No work record.
  Added by work order 225: `credits_header_observed_total` (the sum of the request lines' integer
  `credits_header_observed`, so credits a server stated for a request whose body was then not read in full stay visible;
  `credits_used_total` keeps its meaning, credits accounted after completed body reads from the header or
  `meta.cost_usd`) and `stop_diagnostics` (null, or for a PROTOCOL_ERROR or TIMEOUT stop the stopping request's `seq`,
  `outcome`, `failure_class`, `failure_phase` and, when its headers arrived, `framing_headers`). `stopped_by` keeps its
  shape. Precision for the shared stop text (record 157 NITs 2 and 3): an INTERNAL_ERROR raised outside a request (in the
  stage between requests) sends nothing; and a billed request whose headers stated its credits but whose body read failed
  is excluded from `credits_used_total` because credits are accounted only after a completed body read, not because no
  answer stated them: `credits_header_observed_total` shows them.
- `stage-f/stage-f-summary.json`: per stratum the mode (all or sample), pages, records, `meta.count` at page 1 and the
  membership digest (sorted work IDs, LF-terminated); the batch membership digest; `credits_before`, `credits_used`,
  `credits_total_both_stages`; `stopped_by` (as in the Stage R report: `detail` only for INTERNAL_ERROR, the exception type
  name, whether the error was inside a request or elsewhere in the stage); and, from work order 225,
  `credits_header_observed_total` and `stop_diagnostics` as in the Stage R report.
- Transport socket lifetime (work order 225 repair A, `openalex_venue_year_transport.py`): the transport closes the socket
  only after the response's reader is closed, as `socket.makefile` does. The transport that ran batch b1 (sha256
  `ce080e84…`) closed it as soon as `http.client` handed the connection to the response (an answer that closes the
  connection, for example with `Connection: close`), so every body receive after the one that carried the headers failed
  with `OSError` EBADF: a PROTOCOL_ERROR holding only the body bytes that had arrived with the headers (none in b1's R1);
  a body that had arrived whole with the headers was read completely, and an answer that kept the connection open was not
  affected. For the same reason, with that transport a body that stalled after a closing answer's headers was recorded as
  PROTOCOL_ERROR (EBADF on the first body receive) rather than TIMEOUT; this follows from the mechanism, holds only for
  answers that close the connection, and has no separate evidence line in record 233 (record 241 finding 5). The repaired
  transport records such a stall as TIMEOUT `TimeoutError`, phase `body` (loopback test `test_body_read_timeout`).
- Content-Length bodies that end early (work order 225 repair B): `http.client` returns `b""` at the early end of a
  Content-Length body (it raises only for a chunked body), so the b1 transport handed the short body on as if complete. The
  transport now raises `IncompleteBody` there, which changes outcomes and credit attribution (record 241 finding 3; still
  a stop, no cap weakened):
  - a cut-short 3xx answer was REDIRECT_STOP and a cut-short 4xx or 5xx answer HTTP_STATUS_STOP; now each is PROTOCOL_ERROR
    with `failure_class` `IncompleteBody`, `failure_phase` `body` and the bytes received;
  - a cut-short HTTP 200 had its header credits counted in `credits_used` and `credits_used_total`, and then stopped at the
    first failing post-read check (usually MALFORMED_JSON; a short body that still parsed would have been accepted); now it
    is PROTOCOL_ERROR, `credits_used` is not written, and its stated credits appear only in `credits_header_observed` and
    `credits_header_observed_total`;
  - a complete body, a chunked body and a body without Content-Length or chunking (read to the end of the stream) are
    unchanged.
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
