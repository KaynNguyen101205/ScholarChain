# Dataset manifest contract

This describes `datasets/dataset-manifest.yaml`, schema `dataset-manifest-v1`. `datasets/scripts/validate_manifest.py` enforces it.

## Four separate sections

| Section | Manifest location | Holds |
|---|---|---|
| Documented upstream release metadata | `datasets.<source>.documented_upstream_release`, `integrity.published_source_metadata` | What Phase 3A saw published. No local bytes |
| Planned acquisition routes | `datasets.<source>.planned_acquisition_routes.{bulk_extract,live_api}` | Proposed routes, destinations, and limits |
| Locally acquired artifacts | `datasets.<source>.locally_acquired_artifacts` | DBLP: four source objects from the Phase 3E run. OpenAlex, Crossref, ORCID: empty. The Phase 3H API responses are not artifacts: the executed batch is recorded in `api_capture_batches` and its bodies stay in the ignored cache |
| Synthetic fixtures | `synthetic_fixtures`, plus the sidecar | Synthetic test data |

Real samples use a fifth section, `real_samples`. It holds one derived DBLP prefix subset (`sample_kind: BOUNDED_SOURCE_ORDER_PREFIX_SAMPLE`) and, since Phase 3H stage B, two minimized live-API samples (`sample_kind: LIVE_API_MINIMIZED_RECORDS_SAMPLE`), all kept apart from synthetic fixtures. A live API batch has its own record class, `api_capture_batches`, described below.

## Assignment field map

Each entry covers spec lines 471-489.

| Assignment field | Location under `datasets.<source>` |
|---|---|
| Name and purpose | `name`, `purpose` |
| Official source and documentation links | `official_links.source`, `official_links.documentation` |
| License or reuse terms | `license_or_reuse_terms` |
| Snapshot or retrieval date | `documented_upstream_release.snapshot_date`, and `retrieval_date` on each active route |
| Retrieval command or script | `retrieval` on each active route. Status is `NOT_IMPLEMENTED`, or `CODE_PRESENT_NOT_AUTHORIZED` when downloader code exists without authorization. It names the dry-run command |
| File format and compression | `documented_upstream_release.file_format_and_compression` |
| Expected size | `documented_upstream_release.expected_source_size`, and `expected_transfer_size` on each active route |
| Observed size | `observed_downloaded_size` |
| S3 raw prefix | `s3_raw_prefix` on each active route |
| SHA-256, ETag policy, or equivalent | `integrity` |
| Schema version | `schema_version` |
| Selected subset rule | `selected_subset_rule`, and the same field on each active route |
| Incremental update strategy | `incremental_update_strategy` |
| Linkage fields | `linkage_fields` |
| Personal data and privacy | `privacy` |
| Known omissions or limitations | `known_limitations` |
| Validation commands | `validation_commands` |
| Owning agent | `owning_agent` |

## Status vocabulary

| Status | Meaning | Must carry |
|---|---|---|
| `OBSERVED_INHERITED` | Seen in Phase 3A and not re-checked in 3B | Observed content and `evidence` |
| `OBSERVED_DOCUMENTED` | Read by an identified human or agent/tool reader after Phase 3A and recorded in a later evidence file | Observed content, and `evidence` with `verification: RECORDED_DOCUMENTATION_READ`, an `observed_at` date, a path outside `phase-3a/` and `phase-3b/`, an `evidence_kind` of `SUPPLIED_SUMMARY` or `EXTRACTED_PAGE_TEXT`, and a `reader` (see Provenance below) |
| `RESOLVED_AT_ACQUISITION` | Can only be learned during acquisition. Not known, and not blocking | `next_step`, no value |
| `UNVERIFIED` | Unknown | `next_step`, no value |
| `UNRESOLVED` | An open question that needs a human reading | `next_step`, no value |
| `PENDING_ACQUISITION` | Knowable only after an approved acquisition | `next_step`, no value |
| `PENDING_DECISION`, `PENDING` | Awaiting a human decision | `next_step`, no value |
| `NONE_OBSERVED` | Looked for and not seen | `next_step`, no value |
| `NOT_IMPLEMENTED` | No implementation exists | `next_step`, no value |
| `OPEN` | An unsatisfied prerequisite | `next_step`, no value |
| `PROPOSED`, `PROPOSED_PENDING_DECISION` | A proposal, not accepted | `next_step` |
| `NOT_APPLICABLE`, `NOT_PLANNED` | Deliberately absent | `reason` |
| `SATISFIED`, `DECIDED`, `APPROVED` | Cleared | `evidence` |
| `APPROVED_CANDIDATE_SCOPE_ONLY` | Approved as candidate scope, and nothing more | `evidence` |
| `DECIDED_BATCH_SCOPE_ONLY` | A human decision taken for ONE bounded batch only (Phase 4K). Valid at exactly one place, `human_decisions.DEC-3-ORCID-SAMPLE-ROUTE` (`MISPLACED_STATUS` elsewhere). Not in any cleared set, so the decision still blocks readiness exactly as `PENDING` did | `evidence` |
| `OBSERVED_LOCALLY`, `COMPUTED_LOCALLY` | Measured on a local artifact | `artifact_id` of a listed artifact |
| `CODE_PRESENT_NOT_AUTHORIZED` | Downloader code exists, and nothing authorizes running it. The route stays BLOCKED (blocker kind `NOT_AUTHORIZED`). A human changes it to `IMPLEMENTED` only together with an execution authorization | `next_step` and `script`, a regular `.py` file under `datasets/scripts/` that is not the planner or validator |
| `IMPLEMENTED` | A route's retrieval exists | `script`: a regular `.py` file under `datasets/scripts/` that is not the planner or validator |
| `SPEC_STATEMENT` | Text from the course spec | `spec_ref` |
| `PROJECT_RISK_DECISION` | A delegated project decision to proceed although no numeric provider limit was found in the reviewed sources. It is not an observation and not a verified provider limit. Valid at exactly one place: item `download_rate_limits` of the DBLP `bulk_extract` route with the `LOCAL_CACHE` destination. Not in any cleared set | The fields listed under Unknown provider rate limit below |
| `OBSERVED_HTTP_METADATA` | HTTP HEAD response metadata for a fixed distribution URL. Not a body, a checksum, or downloaded bytes. Valid only for the DBLP distribution routes `dblp-dtd` and `dblp-dtd-md5-sidecar`. Not in `EVIDENCE_CLEARED`, and cleared only through its own check | `value` (the pinned URL), `evidence` with `verification: RECORDED_HTTP_HEAD_OBSERVATION` and `evidence_kind: HTTP_METADATA`, and `http_metadata` (see HTTP metadata below) |

Empty values fail, as do placeholder words such as `TBD` in a value field.

A `PROPOSED` field may not hold an observation. Rates, prices, and "observed at" text go in a route's `observed_service_limits`, as `OBSERVED_INHERITED` entries with evidence. The validator detects this by text pattern, so it finds the common forms and not every possible wording.

## Types

Every required section has a declared type, in `TOP_LEVEL_TYPES`, `DATASET_TYPES`, and `ROUTE_TYPES` in `validate_manifest.py`. A wrong type is a structural failure (`WRONG_TYPE`), never a skipped check.

Status-bearing fields must be mappings with an allowed status, never scalars. They are listed in `DATASET_STATUS_FIELDS` and `ROUTE_STATUS_FIELDS`. `published_source_metadata` is a list of records or a `NONE_OBSERVED` mapping.

The validator reports PASS only when all four sources were evaluated. Any other source key under `datasets` fails. So does any key that is not a known dataset or route field (`UNKNOWN_KEY`). A `NOT_PLANNED` route may hold only `mode`, `status`, and `reason`.

## Paths

Every repository path the validator compares must be canonical: relative, with no `.`, `..`, empty segment, or backslash. Anything else is `BAD_PATH`, before any allowlist or denylist comparison. This covers evidence paths, `retrieval_evidence`, retrieval scripts, fixture paths, and real sample paths. A path only counts as existing if it is a regular file whose resolved location is inside the repository.

## Required records

These must exist, so deleting one is a structural failure and blocks readiness:

- the five `SP-*` shared prerequisites, each applying to all four sources
- `DEC-1-PORTFOLIO`, `DEC-2-DBLP-FULL-DUMP-PLAN`, and `DEC-3-ORCID-SAMPLE-ROUTE`, each with the sources it must apply to
- a non-empty `unresolved_questions` list for each source

`applies_to` values must be among the four sources. A decided question stays in its list with status `DECIDED`.

## Evidence

An evidence record has `path`, `section`, `observed_at`, and `verification`. An inherited observation uses `verification: INHERITED_PHASE_3A_NOT_REVERIFIED_IN_3B`, and its path must be under `docs/agent-runs/phase-03/phase-3a/`. Any claim of fresh verification fails. A value resting on two evidence files adds `additional_evidence`, a list of the same records.

### Provenance: reader and evidence kind

`evidence_kind` separates four things that must not blur. `SUPPLIED_SUMMARY` is a summary or reported excerpt supplied by someone else. `EXTRACTED_PAGE_TEXT` is page text a reader extracted and recorded. `HTTP_METADATA` is a header-only HTTP observation. `LOCALLY_ACQUIRED_BYTES` is for a fact computed from local file bytes, and is accepted only on a `OBSERVED_LOCALLY` or `COMPUTED_LOCALLY` fact. Local bytes exist today only for the four DBLP source objects.

Evidence with `verification: RECORDED_DOCUMENTATION_READ` must carry `evidence_kind` (`SUPPLIED_SUMMARY` or `EXTRACTED_PAGE_TEXT`) and a `reader` mapping with exactly:

| Field | Meaning |
|---|---|
| `kind` | `human` or `agent_tool` |
| `identity` | Who or what read it, for example `ChatGPT web reader (supplied by the human)` |
| `read_by_claude` | Boolean |
| `read_by_human` | Boolean. `true` for a `human` reader, `false` for an `agent_tool`, so an agent is never recorded as a human read |

Every existing documentation read in the manifest is a ChatGPT summary supplied by the human: `kind: agent_tool`, `read_by_human: false`, `read_by_claude: false`, `evidence_kind: SUPPLIED_SUMMARY`. A `reader` on any other verification is rejected (`BAD_READER`). The vocabulary values are in `EVIDENCE_KINDS` and `READER_KINDS` in `validate_manifest.py`.

An observation whose cited section is labelled a proposal fails. `SATISFIED`, `DECIDED`, `APPROVED`, and `OBSERVED_DOCUMENTED` may not cite anything under `phase-3a/` or `phase-3b/`, because those stages authorize no acquisition and hold no later observation.

## Integrity

- Published MD5 and ETag metadata live in `integrity.published_source_metadata`.
- A locally computed SHA-256 lives in `integrity.local_sha256`. It is `COMPUTED_LOCALLY` for the DBLP gzip (tied by `artifact_id: dblp-gzip`) and `PENDING_ACQUISITION` for the other three sources. Each artifact also carries its own `file_sha256`. A publisher MD5 is never stored as a SHA-256 and stays under `published_source_metadata` or in a separate `publisher_md5` artifact field.
- Each ETag entry must say `is_cryptographic_content_checksum: false`. An ETag is an opaque change token.

## Bulk and API modes

- A `bulk_extract` route needs `release_binding.release_id`, and it must equal the documented release. Its prefix holds `snapshot=<partition_label>`.
- A `live_api` route needs `capture_identity`. Its prefix holds `capture_batch_id=${CAPTURE_BATCH_ID}`.
- A `live_api` route may not name a release by key or by value. It may hold no key containing `release` or `snapshot`, no value holding `snapshot=`, no value containing a bulk release identifier recorded in this manifest, and no value equal to a partition label. One exception: a date on a source time field such as `source_updated_at` or `updated_date` says when a record changed, so it may equal a partition label that is a date. Its `record_provenance_fields` may not name a release field or a bulk-only field.
- The same key and value rules apply to API-captured artifacts, API real samples, and `LIVE_API` capture fixtures. They cannot catch a release written in a form this manifest does not record.

Fixture records follow `api-capture.md`.

`${RAW_BUCKET}` and `${CAPTURE_BATCH_ID}` are the only placeholders allowed in a prefix. Prefix shapes are proposals. The spec example uses `snapshot_date=`, and the addendum's rule uses `snapshot=<release>`. This manifest uses `snapshot=` because Crossref's release has no single date.

## Readiness

Readiness is separate from structural validity. The validator computes it from the facts recorded in the manifest and ignores the declared value when computing. It fails closed: anything absent, malformed, pending, or unknown blocks.

A source is BLOCKED by any of these:

- the stage has `acquisition_execution` other than `IMPLEMENTED`
- either `authorized_limits` value is not a positive integer
- an applicable shared or source prerequisite is not `SATISFIED`
- a decision applying to the source is not `DECIDED`. The validator scans `human_decisions` directly, so removing a route's `decision_refs` clears nothing. `DEC-1-PORTFOLIO` may also stay `APPROVED_CANDIDATE_SCOPE_ONLY`. `DEC-3-ORCID-SAMPLE-ROUTE` may be `DECIDED_BATCH_SCOPE_ONLY`, which still blocks
- a license question is not `DECIDED`, or the list is absent or empty
- `schema_version` is not observed or `RESOLVED_AT_ACQUISITION`, or an upstream release fact is not observed
- `selected_subset_rule` or `incremental_update_strategy` is not `DECIDED`
- no planned route is READY

A route is blocked by any of these:

- route status is not `APPROVED`
- a route prerequisite is not `SATISFIED`
- a required acquisition evidence item is not observed or `RESOLVED_AT_ACQUISITION`
- a distribution route's location is unverified
- `expected_transfer_size` is not observed or `RESOLVED_AT_ACQUISITION`
- `selected_subset_rule` or `proposed_limits` is not `DECIDED`
- retrieval is not `IMPLEMENTED`, or names the planner or validator

"Observed" means `OBSERVED_INHERITED`, `OBSERVED_DOCUMENTED`, or `OBSERVED_LOCALLY`.

A BLOCKED route is reported even when another mode of the same source is READY. Only one READY mode is needed for a READY source.

`acquisition_readiness.declared` must equal the computed state, or structural validation fails. A value on an `UNVERIFIED` item is a structural failure, and it does not clear the item.

### The path to READY

Facts fall into two groups, and each has its own way to clear:

- **Learnable before acquisition,** for example a rate limit in documentation. A person reads the source, records it in a later evidence file under `docs/agent-runs/`, and sets `OBSERVED_DOCUMENTED`. This fact may not be deferred.
- **Learnable only during acquisition,** for example whether an anonymous GET works, or the schema of a real record. These use `RESOLVED_AT_ACQUISITION`, which does not block READY and cannot hold a value, so nothing can claim the fact is known. For `required_acquisition_evidence` it is accepted only for the items in `ACQUISITION_RESOLVED_ITEMS` in `validate_manifest.py`. It is also allowed on `schema_version` and `expected_transfer_size`. After acquisition these become `OBSERVED_LOCALLY`, tied to an artifact.

A source then also needs its decisions and policy fields `DECIDED`, its prerequisites and license questions cleared, an `APPROVED` route, an implemented script, and positive authorized limits. After the Phase 3E supplement DBLP computes READY and the other three real sources are BLOCKED. READY is not authorization.

### What readiness does not prove

Offline validation checks the shape and consistency of what the manifest says. It cannot prove any of it is true, and **READY is not evidence of authorization.**

- A cited file only has to be canonical, exist, and sit outside `phase-3a/` and `phase-3b/`. The validator does not read it, so it cannot tell whether it authorizes anything or records what is claimed. An unrelated older file, such as a Phase 2 record, passes these checks.
- A value marked observed is taken at its word.
- A route prerequisite, evidence item, or license question outside the required records can be deleted outright and nothing here will notice. Human review of the diff is the control for that.
- A retrieval script only has to exist. The validator does not inspect what it does.
- A symlink inside the repository that points at a `phase-3a/` or `phase-3b/` file passes the denylist, because that check compares the canonical path string. The resolved location is checked only to confirm it is inside the repository.

Acquisition still needs a human work order, and the Phase 3E order is consumed (see the closure section below). Tests reach READY only with stubbed inputs and stubbed paths. They follow the path above, which shows the path works and nothing more.

## Unknown provider rate limit (Phase 3E supplement)

Two things are kept apart. An **observed provider limit** is a number found in a source, recorded as an observation. A **project decision to proceed** is a human risk decision made when no numeric limit was found in the specifically reviewed sources. The second is `PROJECT_RISK_DECISION`, and it is a project risk decision, **not a verified provider limit**. It does not mean no limit exists, does not mean the provider is unlimited, and does not override any known upstream restriction.

The validator accepts it only for item `download_rate_limits` of the DBLP `bulk_extract` route when the destination is `LOCAL_CACHE` at `datasets/cache/dblp/2026-10-03/`. It checks all of these (`rate_decision_problems` in `validate_manifest.py`), and any miss both fails validation (`BAD_SPECIAL_STATUS`) and leaves the item a readiness blocker:

- `provider_limit_state: UNKNOWN_UNVERIFIED` exactly, never `none` or `unlimited`, and `provider_limit_statement` saying what is unknown;
- `reviewed_sources` holding the three kinds `DBLP_ORG_PAGES_NOT_READ`, `DROPS_RESPONSE_HEADERS` and `SUPPLIED_PAGES_REPORT`, each with `reference`, `finding`, `limitation`, `evidence_path`, and `numeric_limit_found: false` (a found limit is an observation, not this decision). The headers entry carries `evidence_sha256`, checked against the file;
- `decision` (`kind`, `made_by`, `statement`) and `evidence` citing the human supplementary work order `docs/agent-runs/phase-03/phase-3e-supplement/00-work-order.txt` with `verification: HUMAN_WORK_ORDER` and a `sha256` equal to the pinned digest and to the file's actual hash;
- `risk_flags` with `verified_provider_limit`, `means_no_limit_exists`, `means_unlimited` and `overrides_known_upstream_restriction`, all `false`, and a `risk_statement`;
- `mitigations` equal to the validator constants (fixed URLs only, host `drops.dagstuhl.de`, 4 HEAD, 4 GET, body cap 1,107,094,320, sequential, redirects rejected, 0 retries, no resume, run fails on HTTP 429), and the route profile and stage limits matching those caps and the four pinned URLs.

The status is in no cleared set, so `UNVERIFIED` and `DECIDED` stay as they were: an `UNVERIFIED` item blocks, and `DECIDED` is not a factual clearance for evidence. The status is rejected on any other source, route, item name, destination, or location (`MISPLACED_STATUS`). The downloader's mitigations are real: the run fails on any non-200 status, HTTP 429 included, without a retry (`exchange` in `acquire_dblp.py`), and a regression test covers it.

## Licensing review (Phase 3E supplement)

The earlier requirement for the DBLP copyright page text is now `dblp_licensing_review`. A complete page capture is not required. The item is `OBSERVED_DOCUMENTED` and holds `page_url` (`https://dblp.org/db/about/copyright.html`), `quote` (the short exact excerpt "is released under the CC0 1.0 Public Domain Dedication license."), `statement` (an accurate summary), `limitations`, and `evidence` with `evidence_kind: SUPPLIED_SUMMARY` and an `agent_tool` reader. It never claims a full page capture, a local fetch, a human read, or a legal conclusion. The privacy page is a separate statement, an abridged and legally non-binding English summary, and its handling is unchanged.

## HTTP metadata observations (Phase 3E supplement)

`OBSERVED_HTTP_METADATA` records that a fixed URL answered an HTTP HEAD request. Its `http_metadata` mapping must hold `method: HEAD`, the pinned `url`, `http_status: 200`, `observed_at_utc`, `exit_code: 0`, `tool`, `redirects_followed: false`, `observed_headers`, `absent_headers`, `artifacts` (archived files with `sha256`, checked against the files under `docs/agent-runs/phase-03/phase-3e-supplement/head-check/`), `body_verified: false`, `checksum_verified: false`, `establishes`, and `does_not_establish`. An observed `content-length` that conflicts with the pinned expected size fails validation. HEAD verifies no body content and no checksum, and the downloader's own size and MD5 checks stay the integrity authority. `observed_downloaded_size` and `local_sha256` stay `PENDING_ACQUISITION`.

## Machine-readable scope on delegated approvals (Phase 3E supplement)

`SP-EXECUTION-PATH`, `SP-ACQUISITION-WORK-ORDER` and `SP-PERSONAL-DATA-POSITION` carry `scope: {sources, routes, destination_kinds}`, today `{sources: [dblp], routes: [bulk_extract], destination_kinds: [LOCAL_CACHE]}`. They still list all four sources in `applies_to` because the schema requires that, but readiness treats a `SATISFIED` record as an open blocker for any source, route mode, or destination kind outside its scope. A `SATISFIED` authorization record with no scope is rejected (`MISSING_SCOPE`) and covers nothing. A malformed scope (`BAD_SCOPE`, `UNKNOWN_KEY`) fails validation and covers nothing. OpenAlex, Crossref and ORCID are therefore not authorized by these records and list them as blockers. `SP-LOCAL-CACHE-IGNORE-RULE` is a working-tree verification note, not an approval, and stays unscoped.

## Planner output

`plan_acquisition.py` prints the stage `acquisition_execution` value, the authorized limits, each route's `retrieval` status, whether the downloader found a valid execution work-order record (read from the recorded downloader command and validated by the downloader's own code), and the computed readiness. It separates "downloader code implemented" from "execution authorized", and it never executes. The `--execute`, `--download` and `--allow-download` refusals are unchanged and happen before the manifest is read. `validate_manifest.py` prints the same stage record instead of a fixed "NOT IMPLEMENTED" line.

## Exit codes

| Script | Code | Meaning |
|---|---|---|
| `validate_manifest.py` | 0 | Structural PASS, and all four sources evaluated READY |
| | 1 | Structural FAIL |
| | 2 | Usage error, or the manifest cannot be read |
| | 3 | Structural PASS, and at least one source BLOCKED. Not a validation failure |
| `acquire_dblp.py` | 0 | Dry-run plan printed, or acquisition complete |
| | 1 | The manifest or the DBLP profile is invalid |
| | 2 | Usage error, or the manifest cannot be read |
| | 4 | Execution refused before any network use |
| | 5 | Acquisition failed after the first request, partial evidence kept |
| `plan_acquisition.py` | 0 | Plan printed, including a plan with blocked sources |
| | 1 | The manifest is structurally invalid, so no plan is printed |
| | 2 | Usage error, or the manifest cannot be read |
| | 4 | Execution or download refused |

## Future artifact and real sample records

`locally_acquired_artifacts` and `real_samples` must both be empty while `stage.acquisition_execution` is not `IMPLEMENTED`, because neither can exist without an acquisition. Any entry is a structural failure. This is a stage gate only: real samples are not forbidden, and the schema below stays available.

An artifact's `byte_size` may not exceed `stage.authorized_limits.payload_bytes`, and neither may the total across all artifacts. Real samples are not counted against that limit, because a sample is cut from an artifact already counted.

After that, an artifact needs `artifact_id`, `acquisition_mode`, a positive integer `byte_size`, `retrieved_at` as a UTC `YYYY-MM-DDTHH:MM:SSZ` string, and a `retrieval_evidence` path that exists under `docs/agent-runs/` and outside `phase-3a/` and `phase-3b/`, plus:

- `BULK_EXTRACT`: `release_id`, `file_sha256`
- `LIVE_API`: `capture_batch_id`, `raw_body_sha256`, and no release field

A real sample needs `sample_id`, `path`, `source`, `classification: REAL_SOURCE_SAMPLE`, `counts_as_real_linkage`, `acquisition_mode`, `provenance`, and a `redistribution_review` with status `DECIDED`. Its `provenance` carries the same mode-specific fields, and its path stays outside `datasets/samples/fixtures/`.

Prefix-subset rules (`sample_kind: BOUNDED_SOURCE_ORDER_PREFIX_SAMPLE`, Phase 3G attempt 2). The entry is a derived sample, not acquisition traffic: `synthetic`, `representative`, `counts_as_real_linkage`, and `counts_as_acquisition_traffic` must all be boolean false. `sidecar_path` names the export `.meta.json`, which must agree with the provenance on subset and bundle hashes, record counts, policy version, release, source artifact, license SPDX, and attribution (`PROVENANCE_DISAGREES_WITH_SIDECAR`). Provenance also carries the full sampler and imported v1 sampler SHA-256, the measurement SHA-256, the scan and selection counters, `underfilled_strata` (required when the outcome is UNDERFILLED), and `not_measured`. Any real sample, whatever its kind, is rejected when its file is empty (`EMPTY_REAL_SAMPLE`) or carries a synthetic marker or `fixture/synthetic/` key (`SYNTHETIC_LABELLED_REAL`). The prefix subset is also rejected when it parses to zero records, a record has no author, a count is not positive, or a hash drifts. A missing file is `MISSING_FILE`. Fixtures stay under `datasets/samples/fixtures/` with classification `SYNTHETIC_FIXTURE` and `counts_as_real_linkage: false`; a real label or a true linkage flag on a fixture is `FIXTURE_MISLABELLED`. Tests: `datasets/tests/test_real_subset.py`.

API-sample rules (`sample_kind: LIVE_API_MINIMIZED_RECORDS_SAMPLE`, Phase 3H stage B; function `check_api_sample` and helpers in `validate_manifest.py`; tests `datasets/tests/test_api_samples.py`). The entry is a minimized sample of live API records, not a bulk release, not DBLP-derived, and not acquisition traffic. It is judged against its own capture batch, never the DBLP stage flag: `provenance.capture_batch_id` must name an `api_capture_batches` entry that is `EXECUTED` with a `batch_record` and an `execution` block, else `REAL_SAMPLE_BEFORE_EXECUTION`. Dropping the kind does not hide an API sample (`API_SAMPLE_MISLABELLED` for a `LIVE_API` entry or a path under `datasets/samples/api-pilot/` with another kind).

| Rule | Code |
|---|---|
| `synthetic`, `representative`, `counts_as_real_linkage`, `counts_as_acquisition_traffic` and `dblp_derived` all boolean false; `label` `REAL_API_PILOT_MINIMIZED_SAMPLE`; `acquisition_mode` `LIVE_API`; `source` `openalex` or `crossref` | `API_SAMPLE_MISLABELLED`, `API_SAMPLE_DBLP_DERIVED` (also for a `dblp` source or any DBLP sampling key such as `source_artifact_id` or `bundle_sha256` in provenance) |
| `path` and `sidecar_path` under `datasets/samples/api-pilot/<source>/` | `API_SAMPLE_BAD_PATH` |
| No key containing `release` or `snapshot` and no value naming a recorded release, partition label or `snapshot=` in the entry, the sidecar, or any sample record key | `API_RELEASE_ATTRIBUTION`, `API_SAMPLE_RELEASE_ATTRIBUTION` |
| Provenance digests (`batch_record_sha256`, `order_sha256`, `policy_sha256`, `script_sha256`, `transport_sha256`, `sample_sha256`, `sidecar_sha256`) are 64 lowercase hex, and each per-record `raw_body_sha256` too | `MALFORMED_INTEGRITY` |
| `sample_sha256`, `sample_bytes` and `sidecar_sha256` equal the files | `API_SAMPLE_HASH_MISMATCH` |
| Batch hashes and the endpoint template equal the `api_capture_batches` entry; `sample_records` at most the batch's `ok_recorded` for the provider | `API_SAMPLE_BATCH_DISAGREES` |
| At most 5 records, and sample plus sidecar at most 128 KiB per provider | `API_SAMPLE_LIMIT` |
| Nonempty file, one JSON object per line, no blank line; positive counts | `EMPTY_REAL_SAMPLE`, `API_SAMPLE_BAD_RECORD` |
| Records hold only fields of the batch's `select` list and no forbidden field (`abstract`, `abstract_inverted_index`, `referenced_works`, `related_works`, `reference`, `embedding(s)`, `full_text`, `fulltext`, `content_urls` anywhere; also `locations`, `link`, `funder`, `license` at the top level) | `API_SAMPLE_UNEXPECTED_FIELD`, `API_SAMPLE_FORBIDDEN_FIELD` |
| A fixture namespace marker in the content | `SYNTHETIC_LABELLED_REAL` |
| `provenance.records` has one entry per line (request DOI on the batch allowlist, UTC `retrieved_at`, HTTP 200, positive `raw_body_byte_length`, `raw_body_sha256`); the returned DOI equals the request DOI | `API_SAMPLE_DISAGREES` |
| The sidecar (JSON, `sidecar_schema` `api-pilot-sample-sidecar-v1`) agrees with the manifest on sample id, provider, batch, sample path, hash, bytes and records, the batch hashes, endpoint template, license SPDX, attribution and the per-record fields, and has a non-empty `statements` list | `PROVENANCE_DISAGREES_WITH_SIDECAR`, `BAD_SIDECAR`, `MISSING_FIELD` |
| The sample and its sidecar exist and are registered; any other file under `datasets/samples/` is unregistered | `MISSING_FILE`, `UNREGISTERED_SAMPLE_FILE` |

Each per-record `retrieved_at` and `raw_body_sha256` live in `provenance.records` because one sample holds several responses. `check_provenance` applies this per-record form only to this kind and keeps the single-value form for every other `LIVE_API` record. The rules check recorded keys and known values, so a release written in a form the manifest does not record is not detectable. The default validation never reads the ignored cache: the raw body hashes are recorded for traceability, and verifying them needs the cache.

## Acquisition destination (Phase 3C preparation)

- A route may carry `acquisition_destination` with `kind` `LOCAL_CACHE` or `S3`. No declaration means `S3`. Any other kind is `BAD_DESTINATION_KIND`.
- `LOCAL_CACHE` needs a canonical `path` of the form `datasets/cache/<source>/<partition_label>/`. Absolute, `~`, backslash, empty, `.`, `..`, odd-character, and outside-cache paths are `BAD_LOCAL_PATH`. An `S3` destination carries no `path`, and `s3_raw_prefix` stays the separate future cloud destination.
- `required_for_destination: S3` on `SP-RAW-BUCKET` means the bucket and Region block a source only when one of its active routes selects S3. No other shared prerequisite may carry the field. Local data keeps `SP-PERSONAL-DATA-POSITION` and the other prerequisites.
- A destination not yet `DECIDED` is a route blocker.
- `proposed_first_execution_profile` must be `PROPOSED`. `deferred_downstream_requirements` lists facts for later stages that are not prerequisites of retrieval, such as the JDK entity-expansion property. `observed_downloaded_size` and `integrity.local_sha256` stay `PENDING_ACQUISITION` and never block.

## DBLP downloader, code present and not authorized (Phase 3D)

`datasets/scripts/acquire_dblp.py` is downloader code for exactly one route, DBLP `bulk_extract` into the ignored local cache. **Code present is not authorization.** Phase 3D kept `stage.acquisition_execution: NOT_IMPLEMENTED` with zero authorized limits and `retrieval.status: CODE_PRESENT_NOT_AUTHORIZED`. Phase 3E records the human's work order as the limited authorization for ONE acquisition: the stage is `IMPLEMENTED` with `network_requests: 8` and `payload_bytes: 1107094320`, while `retrieval.status` stays `CODE_PRESENT_NOT_AUTHORIZED` until every readiness gate truthfully clears. The validator accepts that status, still rejects an `APPROVED` profile (the profile stays `PROPOSED`, and acceptance is recorded under `proposed_limits` and the work-order record), and still rejects nonzero stage limits while execution is `NOT_IMPLEMENTED`. Stage limits alone make no route `READY`. In the Phase 3E supplement the DBLP route's `retrieval.status` moved to `IMPLEMENTED` because every other gate then computed clear, and the route computes `READY`. That is still not an official code-reviewer APPROVE, which the human work order requires before the single execution.

- The default is a local dry run that prints the destination, the four fixed objects, the bounds, and every reason execution would be refused. It makes no request and writes nothing.
- Objects come from `proposed_first_execution_profile.fixed_objects` in the manifest. No command-line URL exists. Their sizes, MD5 values, and ETag are HUMAN-SUPPLIED CURSOR ADVISORY values. They are expectations compared against received bytes and are never recorded as observations.
- `--execute --work-order datasets/acquisition-orders/<name>.yaml` refuses before building any transport unless the DBLP `bulk_extract` route computes `READY` through the same readiness logic as the validator, the stage limits are positive, the work-order record is valid, and the working-tree `.gitignore` carries `/datasets/cache/`.
- Bounds in code: host `drops.dagstuhl.de` over HTTPS with certificate verification, no redirect followed, no retry, no resume, at most 4 HEAD and 4 GET attempts (every attempt counts, failed ones included), every received body byte counted against a per-object cap and the cumulative cap 1107094320, no decompression. A refused response body is read for at most 4096 bytes and counted.
- **What a body byte is.** The limits count application-level HTTP body bytes returned by read calls. They do not count TCP or TLS wire traffic, request or response headers, chunked-encoding framing, or any transport-layer overhead.
- **Read sizes.** Before every body read the downloader computes the allowance as the smaller of the object's remaining cap and the remaining cumulative cap, and asks for at most the smaller of that allowance and 65536 bytes. It never asks for more than the allowance, so received bytes never exceed either cap, and it makes no read once the allowance is 0. A HEAD response is never read.
- **Boundary rule.** At allowance 0 the end of the body cannot be confirmed by a read, and no probe read is made. The object is accepted only if the response declared a `Content-Length` and the received bytes equal it exactly, so that HTTP framing fixes the end. Otherwise the run fails with `OBJECT_CAP_REACHED` or `CUMULATIVE_CAP_REACHED`, keeps the `.part`, and is never `COMPLETE`. A response with no declared length therefore completes only if its end arrives before the allowance is used up.
- **Read failures.** Bytes carried by a failing read (for example `http.client.IncompleteRead.partial`) are counted against the budget and written to the `.part` within the allowance, then the run fails as `INCOMPLETE_BODY` or `TRANSPORT_ERROR_MID_BODY`.
- **Run ID.** Each execution draws one 128-bit random value from the operating system and names the run `dblp-run-<32 lowercase hex>`. The record states `run_id_scheme: random-128bit-hex-v1`. The ID holds no timestamp, so independent runs in the same second differ. `started_at` and `finished_at` are separate metadata. The same ID names the result file and the final stdout line. It is local to this downloader and is not a core contract or a shared ID system.
- The gzip streams in reads of at most 64 KiB into one `.part` file and is renamed, not copied, after the size, the published MD5, and the sidecar MD5 agree. A failure keeps the `.part`. An existing `.part`, an unverified final file, a link, or a non-file refuses the run before the network. A verified final file is reused without a request.
- The ETag is a change token only. SHA-256, sizes, timestamps, status codes, request counts, and the ETag seen are written to `acquisition-result-<run_id>.json` beside the cache, only from bytes actually held. A record from a non-real transport carries `evidence_class: FAKE_TRANSPORT_TEST_NOT_ACQUISITION_EVIDENCE`.
- Network access goes through an injectable transport object. The only real one is `datasets/scripts/dblp_http_transport.py`, imported by `acquire_dblp.build_real_transport()` after every gate passes. Its response exposes `read(n)` only. Tests exercise it only with `http.client` and `ssl` mocked and socket creation patched to raise, and never open a connection.

### Execution work-order record

A human records this YAML file, after which the downloader may run once the route is `READY`. Phase 3E records `datasets/acquisition-orders/dblp-2026-10-03.yaml`, issued through the human's submitted work order, citing `docs/agent-runs/phase-03/phase-3e/00-work-order.txt` by sha256. The record does not make the route `READY`, and the downloader still refuses until every gate clears.

```yaml
order_schema_version: dblp-acquisition-order-v1
order_id: <3 to 64 characters of letters, digits, and _ . ->
source: dblp
mode: bulk_extract
release_id: "10.4230/dblp.xml.2026-10-03"
destination: datasets/cache/dblp/2026-10-03/
issued_by: human
order_status: ISSUED
authorized:
  max_head_requests: <1 to 4>
  max_get_requests: <1 to 4>
  max_body_bytes: <1 to 1107094320>
authorization_evidence:
  path: docs/agent-runs/<a record of the human order, not under phase-3a, 3b, 3c, or 3d>
  sha256: <sha256 of that file>
```

Every bound must be within the profile and within `stage.authorized_limits` (requests, and `payload_bytes` for the body bytes). The check is structural: it cannot prove a human wrote the record, so review of the diff stays the control.

## Phase 3E closure: recorded acquisition and the consumed order

The Phase 3E closure (offline, `docs/agent-runs/phase-03/phase-3e-closure/00-work-order.txt`) records the completed DBLP run and retires its authorization.

- **Artifacts.** `datasets.dblp.locally_acquired_artifacts` lists four source objects: the gzip, its MD5 sidecar, the versioned DTD, and the DTD's MD5 sidecar. Each carries `artifact_id`, `local_path` under the ignored cache, `byte_size`, `file_sha256` (a locally computed SHA-256), `retrieved_at` (the recorded GET `attempted_at`), `upstream_url`, `upstream_version`, `order_id`, `run_id`, `evidence_kind: LOCALLY_ACQUIRED_BYTES`, `retrieval_evidence` (the archived result record) and `retrieval_evidence_sha256`. The gzip and the DTD also carry `publisher_md5`, `local_md5_computed_in_run` and `md5_agreement`, kept apart from the SHA-256. `release_id` is the pinned acquisition, a field the provenance rule requires, and `release_id_meaning` says so. The DTD keeps its own `upstream_version` (2023-06-28) and is not labelled as the 2026-10-03 release.
- **Result file.** `acquisition-result-<run_id>.json` in the cache is local result metadata written by the downloader. Its archived byte-identical copy is the retrieval evidence. It is not a source artifact and is not listed as one, and its bytes do not count toward the artifact total the validator compares with `stage.authorized_limits.payload_bytes`.
- **Sizes.** The gzip is 1107081001 bytes. The aggregate body bytes received (1107094224) also cover both sidecars and the DTD, and are a different number. `observed_downloaded_size` and `retrieval_date` are `OBSERVED_LOCALLY`, and `integrity.local_sha256` is `COMPUTED_LOCALLY`, all tied to the gzip artifact. The gzip SHA-256 comes from the downloader result record and the independent post-run check. The closure did not recompute it.
- **Not measured.** Schema content, record count, DOI coverage, linkage yield and parser compatibility remain unverified. `real_samples` holds the derived DBLP prefix subset and, since Phase 3H stage B, two minimized API samples (see the real-sample rules and the API capture batches section), none of which measures these, and `validation_commands` stay `NOT_YET_RUN`.
- **Order states.** `order_status: ISSUED` is the only execution-eligible state. `CONSUMED` is a terminal record state for an order whose run completed. The downloader's `load_work_order` requires exactly `ISSUED`, so it refuses `CONSUMED` (and any other value) before a transport is built. `validate_manifest.py` does not read order records. The closed order keeps its original text, ceilings and `authorization_evidence`, and gains a `closure` block linking the order id, run id, result evidence and the pre-closure order bytes.
- **Reopened prerequisite.** `SP-ACQUISITION-WORK-ORDER` is `OPEN`, scope kept. A SATISFIED value means a current, unconsumed execution work order exists. Open, it blocks the DBLP route (and, as a shared prerequisite, every other source), so `acquisition_readiness.declared` for DBLP is `BLOCKED`. `SP-EXECUTION-PATH`, `SP-PERSONAL-DATA-POSITION`, `DEC-2` and the licensing records are unchanged.
- **Historical ceilings.** `stage.acquisition_execution: IMPLEMENTED` and the limits 8 requests and 1107094320 bytes are kept only because the validator compares the retained artifact bytes with `payload_bytes`, and zeroing it would invalidate them. They are not reusable permission. A future transfer needs a new human work order, a new order record with `order_status: ISSUED`, the prerequisite set back to `SATISFIED` by a human-authorized change, a READY route, and an official code-reviewer APPROVE.
- **Disclosure, preserved.** In the result record, request seq 3 has `attempted_at` 2026-11-02T01:47:00Z while seq 4 has 2026-11-02T01:46:59Z. The cause is not established, and raw timestamps are not rewritten.
- **Activity, separate by authorization.** The Phase 3E downloader run made 4 HEAD and 4 GET requests. The orchestrator separately made 2 metadata HEAD requests under the supplementary order, so aggregate activity was 6 HEAD and 4 GET.

## API capture batches

Added for the Phase 3H pilot. The optional top-level list `api_capture_batches` records a live-API batch as its own record class. It is separate from `real_samples`, from bulk releases, from the DBLP acquisition order and from `stage.authorized_limits`. If the key is absent nothing is checked. If present it must be a list of mappings, and `check_api_capture_batches` in `validate_manifest.py` applies these rules to each one. All are structural: none grants authorization, none changes readiness.

| Field | Rule |
|---|---|
| `batch_kind` | absent for the api-pilot kind. A batch with `batch_kind: crossref-doi-cohort` follows the separate rules in "Crossref DOI-cohort batches" below, `orcid-works-pilot` those in "ORCID works-pilot batches", and `orcid-works-anchor` those in "ORCID works anchor batch", and none of the rules in this table |
| `id` | `api-pilot-YYYY-MM-DD-bN`, unique |
| `mode` | exactly `LIVE_API` |
| `batch_state` | `PLANNED` or `EXECUTED`. This key is deliberately not `status`, so the status vocabulary above does not apply. `EXECUTED` needs `batch_record` (`path` under `datasets/cache/api-pilot/` and a 64-hex `sha256`), and `PLANNED` must not have one |
| `dblp_derived`, `bulk_extract_batch`, `counts_as_dblp_acquisition_traffic`, `counts_against_stage_authorized_limits`, `counts_as_real_linkage_yield` | all required and all exactly `false` |
| `order`, `policy`, `work_order` | `path` plus `sha256`. The order lives under `datasets/acquisition-orders/` and is not the DBLP order. The policy lives under `datasets/sampling-policy/`. The work order is under `docs/agent-runs/`. Each sha256 must equal the file on disk |
| `input` | `sample_id` of a registered real sample, and `max_dois` from 1 to 10 |
| `providers` | only `openalex` (host `api.openalex.org`) and `crossref` (host `api.crossref.org`). Each has `host`, an https `endpoint_template` on that host, a non-empty `select` list that names no forbidden field, and `planned_requests`. A provider named `orcid`, or any other name, is rejected |
| `bounds` | positive integers within the work-order ceilings: `max_get_attempts` at most 22, `max_body_bytes_per_request` at most 1,048,576, `max_cumulative_body_bytes` at most 23,068,672, and `planned_get_attempts` equal to the providers' planned requests. `min_seconds_between_request_starts` at least 1.0, finite `connect_timeout_seconds` and `read_timeout_seconds` up to 300, `sequential` true, `follow_redirects` false, `pagination` false, `retries` 0, and a `unit` statement |
| `execution` | REQUIRED on every `EXECUTED` batch (Phase 3I, reviewer finding F1: `API_BATCH_EXECUTION_MISSING` when absent, and nothing is invented for a batch that lacks it), forbidden on a `PLANNED` one (`API_BATCH_BAD_STATE`), and also required by any real sample that names the batch. Holds `started_at` and `finished_at` (UTC), `consumed_state` `CONSUMED`, `get_attempts` (at most 22), `cumulative_body_bytes` (at most 23,068,672), the `script_sha256`, `transport_sha256` and `requests_jsonl_sha256` of the run, a `body_bytes_unit`, and `providers`: for `openalex` and `crossref` a `state` (`COMPLETE` or `STOPPED`) with `planned` (equal to the provider's `planned_requests`), `attempted`, `ok_recorded`, `no_match`, `skipped` (attempted equals recorded plus no-match plus one stopping attempt when `STOPPED`, and attempted plus skipped equals planned), and `stopped_by` (`outcome`, `seq`) only when `STOPPED`; for `orcid`, `state: BLOCKED` and `attempted: 0`. The provider attempts must add up to `get_attempts`. Errors: `API_BATCH_EXECUTION_INCONSISTENT` and the other `API_BATCH_*` codes |
| `orcid` | `state` must be `BLOCKED` with a `reason`, and no requests |
| Release attribution | no key containing `release` or `snapshot` and no value naming a recorded bulk release identifier, a partition label, or `snapshot=`, at any depth |
| `statements` | a non-empty list of distinctness statements |

Error codes are `API_BATCH_*`: `RELEASE_ATTRIBUTION`, `BOUND_MISSING`, `BOUND_OVER_CEILING`, `BOUND_MISMATCH`, `ORCID_REQUESTED`, `ORCID_NOT_BLOCKED`, `BAD_HOST`, `BAD_PROVIDER`, `FORBIDDEN_FIELD`, `DBLP_DERIVED`, `BAD_LABEL`, `BAD_MODE`, `BAD_STATE`, `BAD_ID`, `HASH_MISMATCH`, `UNREGISTERED_INPUT`, `UNKNOWN_KEY`, `DUPLICATE_ID`, `EXECUTION_INCONSISTENT`, `EXECUTION_MISSING`. The rules check recorded keys and known values, so a release written in a form the manifest does not record is not detectable.

Recorded state of `api-pilot-2026-11-02-b1`: `batch_state: EXECUTED`, `consumed_state: CONSUMED`, 7 GET attempts, 33,993 application-level body bytes. OpenAlex `COMPLETE` (5 of 5). Crossref `STOPPED` at `HTTP_429` (seq 7) after 1 of 5. ORCID `BLOCKED`, 0 attempts. The `batch_record.sha256` is the hash of `datasets/cache/api-pilot/api-pilot-2026-11-02-b1/batch-record.json`, which lives in the git-ignored cache and is also listed in `docs/agent-runs/phase-03/phase-3h-enrichment/07-batch-hashes.sha256`. The validator checks that value's form only (`verify=False`) and never opens the cache, and the default tests do not read the record either. An `EXECUTED` batch records a consumed one-off run. It is not reusable permission: a second batch needs a new human work order and a new order record, `stage.authorized_limits` and every route's readiness are unchanged, and `SP-ACQUISITION-WORK-ORDER` stays open.

`human_decisions.DEC-3-ORCID-SAMPLE-ROUTE` keeps the status `PENDING` and gains a `scoped_choice` record: a small anonymous or public-API ORCID pilot for this non-commercial course project, not the annual public-file route, not blanket approval of every ORCID operation, and `access_state: BLOCKED` until the exact anonymous endpoint and terms are confirmed from an official ORCID page. No new status is added, and no readiness blocker is cleared.

Phase 4K update (human order `docs/agent-runs/phase-04/phase-4k/00-order.txt`; recorded under work order 4K-C-DSE-1, human order `phase-4k/03-order-4k-0-acceptance-and-orcid-package.txt` item 3): the human adopted DEC-3 as K-3a to K-3f (`next-slice-4k/06`, with the K-3c line of `next-slice-4k/10`), selecting K-3c (a) and K-3e (i), for ONE bounded ORCID works-summary batch. The status is now `DECIDED_BATCH_SCOPE_ONLY`, the one new status value, valid only on this record and requiring `evidence`. It records the decision without clearing anything: `_decision_blockers` clears only `DECIDED` (and `APPROVED_CANDIDATE_SCOPE_ONLY` on `DEC-1`), so ORCID keeps its `PENDING_DECISION` blocker, `access_state` stays `BLOCKED` and no route becomes READY. Issuing the new batch does not change that either. The sentences above that say the status stays `PENDING` describe the state before this decision. `scoped_choice.k3_decision` holds the human's wording, K-3a to K-3f, the retention cutoff `2026-11-30 23:59 America/Chicago`, what K-3a supersedes for the new batch only, and `new_batch`, which names the order `datasets/acquisition-orders/orcid-works-anchor-2026-11-06.yaml`. Under work order 4K-VAL-DSE-5 (human order `phase-4k/07-order-docs-and-validator.txt` item 3) the batch was registered as a DRAFT `api_capture_batches` entry; DRAFT was its state before issuance. Under work order 4K-ISSUE-DSE-7 (human order `phase-4k/11-order-rulings-and-issuance.txt` item 5) the human's order and the entry are ISSUED, and `new_batch.order_status` and `new_batch.manifest_batch_entry` say so (see "ORCID works anchor batch" below). The 4I disposition is unchanged.

## ORCID CSV lookups (Phase 3I)

The optional top-level list `orcid_csv_lookups` records the ONE authorized public ORCID CSV-search lookup (human work order `docs/agent-runs/phase-03/phase-3i-closure/00-work-order.txt`, section 5) as its own record class. It is NOT an `api_capture_batches` entry, because the api-pilot batches there keep ORCID `BLOCKED` with 0 attempts (the Phase 4I `orcid-works-pilot` kind has its own rules; see "ORCID works-pilot batches"), and it is separate from `real_samples`, bulk releases, the consumed DBLP order, the consumed Phase 3H batch (its unused requests are not reusable permission) and `stage.authorized_limits`. If the key is absent nothing is checked. If present it must be a list of at most ONE mapping, and `check_orcid_csv_lookups` applies these structural rules, none of which grants authorization or changes readiness:

| Field | Rule |
|---|---|
| `id` | `orcid-csv-YYYY-MM-DD-bN`, unique; a second record is `ORCID_LOOKUP_SECOND_REQUEST` |
| `mode`, `source` | exactly `LIVE_API` and `orcid` |
| `lookup_state` | `PLANNED` or `EXECUTED` (deliberately not `status`). `EXECUTED` needs a `batch_record` (`path` under `datasets/cache/orcid-csv/`, 64-hex `sha256`) and an `execution` outcome; `PLANNED` has neither |
| `orcid_id` | exactly `0000-0002-3950-3209` (`ORCID_LOOKUP_OTHER_ID` otherwise) |
| `dblp_derived`, `bulk_extract_batch`, `counts_as_dblp_acquisition_traffic`, `counts_against_stage_authorized_limits`, `counts_as_real_linkage_yield`, `is_authenticated_identity`, `is_researcher_match_verdict` | all required and exactly `false` |
| `order`, `policy`, `work_order` | `path` plus `sha256`, each equal to the file on disk (`ORCID_LOOKUP_HASH_MISMATCH`); missing hash is `MALFORMED_INTEGRITY`; the order cannot be the DBLP or Phase 3H order (`ORCID_LOOKUP_BAD_ORDER`) |
| `input` | `sample_id` `dblp-real-prefix-subset-v2` (a registered sample) and a `role` |
| `request` | `GET`, host `pub.orcid.org` (`ORCID_LOOKUP_BAD_HOST`), port 443, path `/v3.0/csv-search/`, `params` exactly `q` = `orcid:0000-0002-3950-3209` (`ORCID_LOOKUP_BAD_QUERY` for a name or affiliation query, `ORCID_LOOKUP_OTHER_ID` for another iD), `rows` = `"1"` (`ORCID_LOOKUP_ROWS`), `fl` = `orcid,given-names,family-name` (`ORCID_LOOKUP_EXTRA_FIELDS`), `url` equal to the one documented URL, `headers` exactly `Accept: text/csv`, `Accept-Encoding: identity` and the generic User-Agent; any Authorization, Cookie, token or key header or field is `ORCID_LOOKUP_CREDENTIALS`; `encoding_choice` states the literal `:` and `,` decision |
| `bounds` | `max_get_attempts` exactly 1 (`ORCID_LOOKUP_SECOND_REQUEST`), `max_body_bytes` at most 262,144 (`ORCID_LOOKUP_OVER_CEILING`), finite timeouts up to 300 s, `follow_redirects`, `pagination`, `credentials` and `cookies` false, `retries` 0, a `unit` stating application-level body bytes |
| `terms` | `caching_clause_found: false`, with `covered` and `note` stating the terms and that NO caching or storage clause was found |
| `documentation_gaps`, `statements` | non-empty lists. The gaps carry the three undocumented points of the request |
| Release attribution | no key containing `release` or `snapshot` and no value naming a bulk release identifier or `snapshot=` (`ORCID_LOOKUP_RELEASE_ATTRIBUTION`) |
| `execution` (EXECUTED only) | UTC `started_at`/`finished_at`, `consumed_state: CONSUMED`, `get_attempts` exactly 1, `body_bytes` within the ceiling, an `outcome` from the fixed list, three 64-hex hashes, a `body_bytes_unit`; absence is `ORCID_LOOKUP_EXECUTION_MISSING`. Optional observed keys (3I-DATASET-2): `raw_body_sha256` (64-hex), `raw_body_byte_length` (equal to `body_bytes`), `http_status` (integer), `content_type`, and `format_observed` (`header_row_present` bool, `column_count` and `data_rows` ints); wrong forms are `ORCID_LOOKUP_BAD_STATE` or `MALFORMED_INTEGRITY` |

Recorded state of `orcid-csv-2026-11-02-b1`: `lookup_state: EXECUTED`, `consumed_state: CONSUMED`, 1 GET attempt, 63 body bytes, `OK_RECORDED`, HTTP 200, `text/csv;charset=UTF-8`, header row present, 1 data row, 3 columns. `batch_record.sha256` is `e983428fd489c496dad9f52aecb46731faac47bafa2943a6930374761af417a4`, the hash of `datasets/cache/orcid-csv/orcid-csv-2026-11-02-b1/batch-record.json` in the git-ignored cache (listed in `docs/agent-runs/phase-03/phase-3i-closure/09-batch-hashes.sha256`); the validator checks its form only. `DEC-3-ORCID-SAMPLE-ROUTE` keeps status `PENDING`; its statement and `scoped_choice.single_lookup` record that one public-CSV lookup was run for the single iD, and its `access_state` stays `BLOCKED` for every other ORCID request (one observation does not confirm ORCID access). No route is READY and no prerequisite is cleared.

### ORCID CSV lookup sample (`sample_kind: LIVE_API_ORCID_CSV_LOOKUP_SAMPLE`)

The exact response bytes of the one lookup are a `real_samples` entry. `check_orcid_sample` applies these structural rules (none grants authorization):

| Field | Rule |
|---|---|
| `sample_kind`, `label` | `LIVE_API_ORCID_CSV_LOOKUP_SAMPLE` and `REAL_ORCID_CSV_LOOKUP_SAMPLE`. A file under `datasets/samples/orcid-csv/`, or that label, with another kind is `ORCID_SAMPLE_MISLABELLED`; an unregistered file there is `UNREGISTERED_SAMPLE_FILE` |
| flags | `synthetic`, `representative`, `counts_as_real_linkage`, `counts_as_acquisition_traffic`, `is_authenticated_identity`, `is_researcher_match_verdict` and `dblp_derived` all exactly `false` (`ORCID_SAMPLE_MISLABELLED`, `ORCID_SAMPLE_DBLP_DERIVED`); `source` `orcid`, `acquisition_mode` `LIVE_API`, `classification` `REAL_SOURCE_SAMPLE` |
| lookup | `provenance.lookup_id` names an `orcid_csv_lookups` record that is `EXECUTED` with outcome `OK_RECORDED` (`REAL_SAMPLE_BEFORE_EXECUTION` otherwise); batch-record, order, policy, script, transport, requests-record and body hashes, body length, status, content type and URL must equal that record (`ORCID_SAMPLE_DISAGREES_WITH_LOOKUP`) |
| bytes | `sample_sha256` equals `raw_body_sha256` equals the file hash, `sample_bytes` equals `raw_body_byte_length` equals the file size (`ORCID_SAMPLE_HASH_MISMATCH`); an empty file is `EMPTY_REAL_SAMPLE` |
| content | header exactly `orcid,given-names,family-name` and exactly one data row of three cells for `0000-0002-3950-3209`: more or different fields is `ORCID_SAMPLE_EXTRA_FIELDS`, more rows `ORCID_SAMPLE_ROWS`, another iD `ORCID_SAMPLE_OTHER_ID`, other defects `ORCID_SAMPLE_BAD_CSV` |
| release attribution | no key containing `release` or `snapshot` and no value naming a recorded release, in the entry or the sidecar (`ORCID_SAMPLE_RELEASE_ATTRIBUTION`) |
| sidecar | JSON, `sidecar_schema` `orcid-csv-lookup-sidecar-v1`, the labels and false flags above, a `HUMAN_WORK_ORDER` `authorization`, non-empty `statements`, and every provenance value in agreement (`PROVENANCE_DISAGREES_WITH_SIDECAR`) |
| `redistribution_review` | `DECIDED`, with evidence citing the human work order section 5 |

Its terms basis is descriptive (`license_spdx: NOASSERTION`): the ORCID public client terms, with no caching or storage clause found.

## Verbatim raw DBLP XML subset (Phase 4F, `sample_kind: VERBATIM_RAW_XML_RECORDS_SAMPLE`)

**Validator support was added in step 1a. One entry of this kind is now registered:** `dblp-raw-verbatim-subset-v1` (one part, 40 records), registered in Phase 4F step 1b under order `docs/agent-runs/phase-04/phase-4f/10-dataset-order-1b.txt`, after code-reviewer approved the tools. Authority: `docs/agent-runs/phase-04/phase-4f/00-order.txt`, which approves H1 in `docs/agent-runs/phase-04/next-slice-4f/08-decisions-and-summary.md` section 1 (item 4: up to 40 verbatim records, at most 128 KiB in files of at most 64 KiB, plus the declarations file).

The subset is exported by `datasets/scripts/export_dblp_raw_subset.py` from the raw-shape bundle of the one pass `scan_dblp_raw_shapes.py` (policy `dblp-raw-shape-pass-v1`). Each part file is one `real_samples` entry. Every entry names one shared `sidecar_path` (`dblp-raw-subset-v1.meta.json`) and one shared `declarations_path` (the tracked general-character-entity file made by `derive_dblp_declarations.py`, policy `dblp-dtd-declarations-v1`). The validator registers all three, so any other file under `datasets/samples/dblp-raw/` is `UNREGISTERED_SAMPLE_FILE`. It is judged like the prefix subset against the acquired `dblp-gzip` artifact (`REAL_SAMPLE_BEFORE_EXECUTION` otherwise). Functions `check_raw_sample`, `check_raw_sidecar`, `check_raw_part`, `check_raw_sample_totals`, `raw_declarations_problem` and `parse_raw_part`; tests `datasets/tests/test_raw_sample_validator.py`.

| Rule | Code |
|---|---|
| `synthetic`, `representative`, `counts_as_real_linkage`, `counts_as_acquisition_traffic` boolean false; `source` `dblp`; `acquisition_mode` `BULK_EXTRACT`; `label` `REAL_DBLP_RAW_VERBATIM_SUBSET`; `provenance.policy_version` `dblp-raw-shape-pass-v1`; `provenance.stop_reason` a bounded stop (`COMPRESSED_BYTES_LIMIT`, `DECOMPRESSED_BYTES_LIMIT`, `EOF`) | `RAW_SAMPLE_MISLABELLED` |
| A part lives under `datasets/samples/dblp-raw/`, and a file there has this kind | `RAW_SAMPLE_MISLABELLED` |
| Digests `file_sha256`, `dtd_sha256`, `declarations_sha256`, `pass_measurement_sha256`, `bundle_sha256`, `part_sha256`, `sidecar_sha256`, `scanner_sha256`, `exporter_sha256` are 64 lowercase hex | `MALFORMED_INTEGRITY` |
| `part_sha256`, `part_bytes`, `part_records`, `declarations_sha256`, `sidecar_sha256` equal the files | `FIXTURE_DRIFT` |
| The declarations file is ASCII, at most 64 KiB, holds only comments and `<!ENTITY name "...">` declarations whose values are 1 to 16 code points of literal characters or character references, never `<`, `&` or a predefined name, and its header names the DTD SHA-256 and DOI `10.4230/dblp.xml.dtd.2023-06-28` | `RAW_DECLARATIONS_INVALID` |
| A part begins with the dump's XML declaration, holds no DOCTYPE or entity declaration, ends with LF `</dblp>` LF, and parses with the declarations supplied as a foreign DTD (nothing else is resolved) | `RAW_SAMPLE_PARSE_ERROR` |
| Each record sits at its sidecar `part_offset` with its `bytes`, followed by one LF, and its bytes hash to the sidecar `sha256` (which the pass computed from the decompressed dump) | `RAW_SAMPLE_NOT_VERBATIM` |
| Each record has a known DBLP type and a non-fixture key | `SYNTHETIC_LABELLED_REAL` |
| The sidecar (schema `dblp-raw-subset-meta-v1`) agrees with the provenance on source, DTD, declarations, pass, scanner, exporter, license and attribution, and lists this part | `PROVENANCE_DISAGREES_WITH_SIDECAR`, `BAD_SIDECAR` |
| Across all parts: at most 40 records and 128 KiB; one shared sidecar and declarations file; the sidecar's parts equal the registered parts | `RAW_SAMPLE_OVER_CAP`, `RAW_SAMPLE_INCONSISTENT` |

The hard caps are unchanged: every sample file at most 64 KiB (`SAMPLE_FILE_TOO_LARGE`) and the whole `datasets/samples/` tree at most 512 KiB (`SAMPLE_TOTAL_TOO_LARGE`). The kind-wide caps above sit inside them. The default validation never reads the ignored cache: the dump, bundle and measurement hashes are recorded for traceability, and verifying them needs the cache.

## Crossref DOI-cohort batches (Phase 4G, `batch_kind: crossref-doi-cohort`)

Authority: the human order `docs/agent-runs/phase-04/phase-4g/00-order.txt` approves H-CR-1 to H-CR-9 with the final values in `docs/agent-runs/phase-04/next-slice-4g/08-review-and-final-decisions.md`. H-CR-9 authorizes this Crossref-only batch kind with its own coded ceilings (the `CR_*` constants in `validate_manifest.py`). An `api_capture_batches` entry with `batch_kind: crossref-doi-cohort` is checked by `check_crossref_batch` and its helpers. The api-pilot rules above, every existing ceiling, `MAX_BYTES_PER_SAMPLE_FILE` and `MAX_TOTAL_SAMPLE_BYTES` are unchanged, and preservation tests (`datasets/tests/test_crossref_cohort_validator.py`) prove that the existing api-pilot, ORCID CSV and raw DBLP entries validate exactly as before. Every rule is structural: none grants authorization, and readiness is computed exactly as before.

| Field | Rule | Code |
|---|---|---|
| `id` | `^crossref-doi-cohort-[0-9]{4}-[0-9]{2}-[0-9]{2}-b[0-9]+$`, unique | `API_BATCH_BAD_ID`, `API_BATCH_DUPLICATE_ID` |
| `mode`, `source` | `LIVE_API` and `crossref` | `API_BATCH_BAD_MODE`, `API_BATCH_BAD_PROVIDER` |
| `batch_state` | `ISSUED` (the order is issued and the capture has not run: no `execution`, no `batch_record`) or `EXECUTED`. Deliberately not `status` | `API_BATCH_BAD_STATE` |
| distinctness flags | the five api-pilot flags, all exactly `false` | `API_BATCH_DBLP_DERIVED`, `API_BATCH_BAD_LABEL` |
| `order`, `policy`, `work_order`, `authority` | `path` plus `sha256`, each equal to the file on disk; the order is under `datasets/acquisition-orders/` and is none of the consumed DBLP, Phase 3H or Phase 3I orders | `API_BATCH_HASH_MISMATCH`, `CROSSREF_BATCH_BAD_ORDER` |
| `inputs` | exactly `dblp-raw-verbatim-subset-v1` then `dblp-real-prefix-subset-v2`, each registered, with the registered `path` and with `sha256` equal to the registered `provenance.part_sha256` and `provenance.subset_sha256`, and a `role` | `CROSSREF_BATCH_BAD_INPUT`, `API_BATCH_UNREGISTERED_INPUT` |
| `cohort` | `size` 33, `sha256` `98fda0e0f12e77678493131d1eb8e46d794d8a93684f643da7af26308270e673`, `excluded_doi` `10.1145/3489517.3530546`, a `rule`. When both input files are present with their registered bytes, the validator re-derives the cohort (`crossref_cohort_dois`) and it must hash to that value | `CROSSREF_BATCH_COHORT_MISMATCH` |
| `request` | host `api.crossref.org`; `endpoint_template` exactly `https://api.crossref.org/works?filter=doi:{doi}&rows=1&select={select}`; `select` exactly the 17 pilot names in order; `not_requested` exactly `subject, reference, funder, license, abstract, link`; `contact_address_sent` and `mailto_used` false (H-CR-2); an `access` statement | `API_BATCH_BAD_HOST`, `API_BATCH_FORBIDDEN_FIELD`, `CROSSREF_BATCH_BAD_SELECT`, `CROSSREF_BATCH_CONTACT_ADDRESS` |
| `bounds` | `max_dois` and `max_get_attempts` at most 33 (and `max_dois` at least the cohort size), `max_body_bytes_per_request` at most 262,144, `max_cumulative_body_bytes` at most 4,194,304, `min_seconds_between_request_starts` at least 5.0, `connect_timeout_seconds` at most 15, `read_timeout_seconds` at most 30, `retries` 0, `concurrency` 1, `follow_redirects` and `pagination` false, `doi_comparison` exactly `doi_equals_request_ci`, a `unit` | `API_BATCH_BOUND_OVER_CEILING`, `API_BATCH_BOUND_MISSING`, `API_BATCH_BOUND_MISMATCH`, `CROSSREF_BATCH_DOI_COMPARISON` |
| `tracked_output` | `max_bytes_per_file` at most 65,536 (sidecars included), `max_record_part_bytes_total` at most 114,688, `max_sidecar_bytes_total` at most 49,152, `max_total_bytes` at most 163,840 and at least records plus sidecar, `max_records` at most 33 | `API_BATCH_BOUND_OVER_CEILING`, `API_BATCH_BOUND_MISMATCH` |
| `cache_dir` | exactly `datasets/cache/crossref/<id>/` | `BAD_PATH` |
| `statements` | a non-empty list | `MISSING_FIELD` |
| `execution` (EXECUTED only, required) | `consumed_state` `CONSUMED`; `run_state` `COMPLETE`, `STOPPED` or `INTERRUPTED`; UTC `started_at` and `finished_at`; `get_attempts` at most 33; `cumulative_body_bytes` at most 4,194,304; 64-hex `script_sha256`, `transport_sha256`, `requests_jsonl_sha256`, `attempt_marker_sha256`; a `body_bytes_unit`; `stop_reason` `NONE` or one of the stop reasons below; `accounting` with exactly `records_kept`, `record_over_part_cap`, `tracked_cap_excluded`, `no_match`, `not_found`, `stopped`, `skipped` | `API_BATCH_EXECUTION_MISSING`, `API_BATCH_BAD_STATE`, `API_BATCH_BOUND_OVER_CEILING`, `MALFORMED_INTEGRITY`, `BAD_EVIDENCE` |
| accounting identity (08) | the seven counts sum to 33; `stopped` is 0 or 1; `get_attempts` equals the counts less `skipped`; `COMPLETE` has stop reason `NONE`, `stopped` 0 and `skipped` 0; `STOPPED` by `CUMULATIVE_CAP_PRECHECK` has `stopped` 0 and at least one skipped (no request was sent); `STOPPED` by an attempt outcome has `stopped` 1; `INTERRUPTED` has stop reason `INTERRUPTED` | `CROSSREF_BATCH_ACCOUNTING` |
| `batch_record` (EXECUTED) | `path` under `cache_dir` and a 64-hex `sha256`, never read from here; only an `INTERRUPTED` run may lack one | `MISSING_FIELD`, `BAD_PATH` |

Stop reasons. Body-less (the provenance line has null `raw_body_sha256` and `raw_body_byte_length`): `HTTP_STATUS_STOP`, `TIMEOUT`, `BODY_OVER_CAP`, `FORBIDDEN_KEY`, `CONNECTION_ERROR`, `PROTOCOL_ERROR`, `TRUNCATED_BODY`, `INTERRUPTED`, `INTERNAL_ERROR`. With a stored body: `MULTIPLE_ITEMS`, `DOI_MISMATCH`, `MALFORMED_JSON`, `INVALID_ENVELOPE`, `MISSING_OR_NON_STRING_DOI`. Plus `CUMULATIVE_CAP_PRECHECK`, which sends no request. Continue outcomes: a record (200, a valid envelope, 1 item whose DOI equals the request case-insensitively), `NO_MATCH` (200, a valid envelope, 0 items) and `NOT_FOUND` (404; a 404 body that parses as JSON is checked for forbidden keys, and one found is `FORBIDDEN_KEY` with no stored body). An outcome that stores no body always records null body fields, whatever was read before it failed; the bytes received still count toward the cumulative total.

Recorded state of `crossref-doi-cohort-2026-11-04-b1`: `batch_state: EXECUTED`, `consumed_state: CONSUMED`, `run_state: COMPLETE`, stop reason `NONE`. It ran once (A3, 2026-11-05): 33 GET attempts, all HTTP 200, 35,567 application-level body bytes; 28 records kept and 5 `NO_MATCH`, so the identity is 28 + 5 = 33. Its one part, with `meta.json` and `provenance.jsonl`, is registered under `datasets/samples/crossref-doi-cohort/` as `crossref-doi-cohort-2026-11-04-b1-part-01`. The `batch_record.sha256` is the hash of the batch record in the git-ignored cache, and the validator checks that value's form only. The batch is consumed and authorizes no retry, resume or second batch, and the entry clears no readiness blocker. The machinery is `datasets/scripts/capture_crossref_cohort.py` with its own transport `datasets/scripts/crossref_cohort_transport.py` (host `api.crossref.org` only), the policy `datasets/sampling-policy/crossref-doi-cohort-v1.json` and the order `datasets/acquisition-orders/crossref-doi-cohort-2026-11-04.yaml`.

### Crossref DOI-cohort sample (`sample_kind: LIVE_API_CROSSREF_DOI_COHORT_SAMPLE`)

Written by `capture_crossref_cohort.py --finalize` from one EXECUTED batch's retained cache artifacts, and registered in A4. One `real_samples` entry per part file `datasets/samples/crossref-doi-cohort/<batch id>.part-NN.jsonl`. Every entry names the shared compact `sidecar_path` `<batch id>.meta.json` and `provenance_path` `<batch id>.provenance.jsonl`, and the validator registers both, so any other file in that directory is `UNREGISTERED_SAMPLE_FILE`. Functions `check_crossref_sample`, `check_crossref_sample_totals`, `check_crossref_sidecar_files`, `check_crossref_provenance_lines`.

| Rule | Code |
|---|---|
| `synthetic`, `representative`, `counts_as_real_linkage`, `counts_as_acquisition_traffic` and `dblp_derived` false; `label` `REAL_CROSSREF_DOI_COHORT_MINIMIZED_SAMPLE`; `source` `crossref`; `acquisition_mode` `LIVE_API`; no DBLP sampling provenance; no release attribution | `CROSSREF_SAMPLE_MISLABELLED`, `API_SAMPLE_DBLP_DERIVED`, `API_RELEASE_ATTRIBUTION` |
| A part lives under `datasets/samples/crossref-doi-cohort/`, and a file there (or the label) has this kind | `CROSSREF_SAMPLE_MISLABELLED` |
| `provenance.capture_batch_id` names an EXECUTED `crossref-doi-cohort` batch with an `execution` block | `REAL_SAMPLE_BEFORE_EXECUTION` |
| Paths follow the batch ID and `part_index` (1 to 99) | `CROSSREF_SAMPLE_BAD_PATH` |
| Digests `part_sha256`, `sidecar_sha256`, `provenance_sha256`, `policy_sha256`, `order_sha256`, `script_sha256`, `transport_sha256`, `requests_jsonl_sha256` are 64-hex and equal the files and the batch record (and `batch_record_sha256` the batch's record) | `MALFORMED_INTEGRITY`, `CROSSREF_SAMPLE_HASH_MISMATCH`, `CROSSREF_SAMPLE_BATCH_DISAGREES` |
| A part is one compact UTF-8 JSON object per LF-terminated line, keys inside the batch `select`, no forbidden key at any depth or at the top, no release key, no fixture marker, a string `DOI` | `EMPTY_REAL_SAMPLE`, `CROSSREF_SAMPLE_BAD_RECORD`, `API_SAMPLE_FORBIDDEN_FIELD`, `API_SAMPLE_UNEXPECTED_FIELD`, `API_SAMPLE_RELEASE_ATTRIBUTION`, `SYNTHETIC_LABELLED_REAL` |
| Across the parts: `part_index` runs 1..N; one shared sidecar and provenance file; record parts at most 114,688 B in total, meta.json plus provenance.jsonl at most 49,152 B, everything at most 163,840 B, each file at most 65,536 B, at most 33 records | `CROSSREF_SAMPLE_INCONSISTENT`, `CROSSREF_SAMPLE_OVER_CAP` |
| `provenance.jsonl`: one line per attempted cohort DOI in cohort order, with exactly `doi, outcome, http_status, retrieved_at, raw_body_sha256, raw_body_byte_length, kept_line_sha256`; an outcome from `RECORD_KEPT`, `RECORD_OVER_PART_CAP`, `TRACKED_CAP_EXCLUDED`, `NO_MATCH`, `NOT_FOUND` or a stop reason; body fields null exactly for body-less stops; `kept_line_sha256` only on `RECORD_KEPT` lines and equal, in order, to the SHA-256 of each part line without its LF; a kept record's `DOI` equals its line's `doi` case-insensitively; a stop is the last line | `CROSSREF_SAMPLE_PROVENANCE_DISAGREES`, `BAD_EVIDENCE` |
| `meta.json` (schema `crossref-doi-cohort-meta-v1`): the labels and flags above; batch, cohort, policy, order, script, transport, request log, endpoint, license and attribution agree; `parts` equals the registered parts; `provenance_file` equals the file; `accounting` (plus `total` 33) satisfies the identity, matches the provenance lines and the batch execution; `run` agrees with the batch execution; `not_covered` lists every cohort DOI without a kept record, in cohort order; non-empty `statements` | `PROVENANCE_DISAGREES_WITH_SIDECAR`, `CROSSREF_SAMPLE_ACCOUNTING`, `CROSSREF_SAMPLE_BATCH_DISAGREES`, `BAD_SIDECAR`, `MISSING_FIELD` |

The hard caps are unchanged and still apply (`SAMPLE_FILE_TOO_LARGE`, `SAMPLE_TOTAL_TOO_LARGE`). When no record is kept, `--finalize` writes no tracked file and prints the meta and provenance content for the evidence record instead. The validator never reads the cache.

## ORCID works-pilot batches (Phase 4I, `batch_kind: orcid-works-pilot`)

Authority: the human order `docs/agent-runs/phase-04/phase-4i/07-order-3.txt` and the route decision and work order `docs/agent-runs/phase-04/phase-4i/08-route-decision-and-i1-orders.md` (I1-DS item 6; D-7 as recommended in `docs/agent-runs/phase-04/next-slice-4i/09`). An `api_capture_batches` entry with `batch_kind: orcid-works-pilot` is checked by `check_orcid_works_batch` and its helpers. The api-pilot rules (including `API_BATCH_ORCID_REQUESTED`) and the ORCID CSV lookup rules (including `ORCID_LOOKUP_SECOND_REQUEST`) are unchanged and are not used for this kind; preservation tests are in `datasets/tests/test_orcid_works_pilot.py`. Every rule is structural: none grants authorization, and readiness is computed exactly as before.

**The entry holds only the 07 section E-C C.4 items** (B-1 and 06 C-4 apply to every tracked surface): the cohort SHA-256, the order, policy and authority hashes, dates only, one batch-record hash, the fixed-vocabulary G2 closure status (D-8), and at stage I6 the deletion confirmation. Every per-request and per-slot result (outcomes, HTTP status, accounting values, listing classes, body hashes, exact times) stays outside Git unless D-8 names it.

| Field | Rule | Code |
|---|---|---|
| keys | only the keys listed here | `ORCID_WORKS_UNKNOWN_KEY` |
| `id` | `^orcid-works-pilot-[0-9]{4}-[0-9]{2}-[0-9]{2}-b[0-9]+$`, unique | `API_BATCH_BAD_ID`, `API_BATCH_DUPLICATE_ID` |
| `mode`, `source` | `LIVE_API` and `orcid` | `API_BATCH_BAD_MODE`, `API_BATCH_BAD_PROVIDER` |
| `batch_state` | `PREPARED` (not executable), `ISSUED` (the human issued the order) or `EXECUTED` | `API_BATCH_BAD_STATE` |
| distinctness flags | the five api-pilot flags, all exactly `false` | `API_BATCH_BAD_LABEL` |
| `order`, `policy`, `work_order`, `authority`, `er_policy` | `path` plus `sha256`, each equal to the file on disk; `er_policy` is exactly `modules/entity-resolution/policy/orcid-works-listing-v1.md` with its recorded sha256 and the label `orcid-works-listing-v1` | `API_BATCH_HASH_MISMATCH`, `ORCID_WORKS_BAD_ER_POLICY` |
| `cohort` | exactly `sha256` `bf0020a7f9bb776156c81e81b94f19538f2ca465e036fb8afe10eb8f9410ddfe`, `size` 2, `slot_order` `[A, B]`; no member, iD or iD hash | `ORCID_WORKS_BAD_COHORT` |
| `request` | exactly GET, host `pub.orcid.org`, `url_template` `https://pub.orcid.org/v3.0/{iD}/works`, `accept` `application/vnd.orcid+json`, `credentials`, `cookies` and `authenticated` false, `official_support` `UNCONFIRMED` | `ORCID_WORKS_BAD_REQUEST` |
| `bounds` | exactly the `03` section 5 limits (N 2, 2 GETs, 1 per slot, 0 retries, concurrency 1, no redirect, 5.0 s, 15.0 s, 30.0 s, 60.0 s, 1,048,576 B, 2,097,152 B), with their number types | `ORCID_WORKS_BAD_BOUNDS` |
| `cache_dir` | exactly `datasets/cache/orcid/<id>/` | `BAD_PATH` |
| `statements`, `note` | exactly the validator constants `OW_STATEMENTS` and `OW_NOTES[batch_state]` (fixed texts, so no free prose can carry a per-request result) | `ORCID_WORKS_BAD_PROSE` |
| `execution` (EXECUTED only, required) | exactly `date` (YYYY-MM-DD), `consumed_state` `CONSUMED`, and `closure_note` equal to the validator constant `OW_CLOSURE_NOTE` (D-G2 and D-8, `docs/agent-runs/phase-04/phase-4i/11-human-decision-record.md`: G2-W closes only after the cohort retrieval's shape evidence is parsed, assessed and reviewed; G2-R stays open; G2 partially closed at most) | `API_BATCH_EXECUTION_MISSING`, `ORCID_WORKS_PER_REQUEST_FIELD`, `ORCID_WORKS_NOT_A_DATE`, `ORCID_WORKS_BAD_CLOSURE_NOTE` |
| `batch_record` (EXECUTED only, required) | exactly `path` under `cache_dir` and a 64-hex `sha256`, never read from here | `MISSING_FIELD`, `BAD_PATH` |
| `deletion` (EXECUTED only, optional; stage I6) | exactly `date`, `approver` and `batch_record_sha256` equal to `batch_record.sha256` | `ORCID_WORKS_BAD_DELETION`, `ORCID_WORKS_NOT_A_DATE` |
| `g2_status` (EXECUTED only, required; refused on `PREPARED` and `ISSUED`) | the G2 closure status, the one G2 fact D-8 admits to Git (human order `docs/agent-runs/phase-04/phase-4i/15-order-6.txt`; D-G2 in `11-human-decision-record.md`). A mapping with exactly `g2_w`, `g2_r` and `g2`, each a string from a fixed vocabulary (validator constants `OW_G2_W_VALUES`, `OW_G2_R_VALUES`, `OW_G2_DERIVED`). `g2_w` is `OPEN` or `CLOSED_OBSERVED_SHAPE` (closed only for the observed works-summary shape). `g2_r` is `OPEN` only: this kind cannot close G2-R, which would need a separately authorized `/record` read. `g2` is derived, never set independently: `PARTIALLY_CLOSED` when `g2_w` is `CLOSED_OBSERVED_SHAPE` and `g2_r` is `OPEN`, `OPEN` when both are `OPEN`. No value under `g2_status` may be a hash. The field is structural: it grants nothing, clears no blocker and does not change readiness | `ORCID_WORKS_BAD_G2_STATUS` |
| every string in the entry | no raw iD; no hex run of 11 or more characters except the pins above; no outcome, skipped-reason or listing-class word; no time of day; no key containing `name` | `ORCID_WORKS_RAW_ID`, `ORCID_WORKS_HASH_NOT_ALLOWED`, `ORCID_WORKS_PER_REQUEST_FIELD`, `ORCID_WORKS_TIME_IN_GIT`, `ORCID_WORKS_NAME_FIELD` |

Recorded state of `orcid-works-pilot-2026-11-05-b1`: `batch_state: EXECUTED`, `consumed_state: CONSUMED`. It was issued by the human (human order `docs/agent-runs/phase-04/phase-4i/10-order-4.txt`, decisions in `11-human-decision-record.md`), and the human ran the single run (human order 5, redacted copy `docs/agent-runs/phase-04/phase-4i/13-order-5-redacted.txt`). `execution.date` is the UTC retrieval date, 2026-11-06. G2 status is recorded per D-G2: G2-W closure for the observed works-summary shape (n ≤ 2 retrieved records); G2-R open; G2 partially closed. Under human order 6 (`docs/agent-runs/phase-04/phase-4i/15-order-6.txt`), which accepted that disposition (`14-post-run-review-summary.md`), the entry records it as `g2_status: {g2_w: CLOSED_OBSERVED_SHAPE, g2_r: OPEN, g2: PARTIALLY_CLOSED}`. `DEC-3-ORCID-SAMPLE-ROUTE` stays `PENDING` with `access_state` `BLOCKED`, no route is READY, and `stage.authorized_limits` is unchanged. The `batch_record.sha256` is the hash of the batch record that was held in the git-ignored cache, and the validator checks that value's form only. I6 (human order 9, `docs/agent-runs/phase-04/phase-4i/19-order-9.txt`): the human accepted Phase 4I within its recorded scope, which triggered the human's D-5c retention decision, and approved the I6 deletions. The raw batch directory and its private review directory were deleted on 2026-11-06 (UTC). The `deletion` block records this: `date` 2026-11-06, `approver` `human project owner`, and `batch_record_sha256` equal to `batch_record.sha256`. It records only those two deletions. The entry stays `EXECUTED` and `CONSUMED`, so the capture still refuses any second run with the batch directory gone (tests `test_the_real_entry_with_its_deletion_block_still_refuses_plan` and `test_i6_post_deletion_state_still_refuses_plan_and_execute`). The earlier non-cohort diagnostic is not part of this batch. The machinery is `datasets/scripts/select_orcid_works_cohort.py` (offline cohort recomputation, hashes only), `datasets/scripts/capture_orcid_works_pilot.py` with its own transport `datasets/scripts/orcid_works_transport.py` (host `pub.orcid.org`, URL shape `/v3.0/<iD>/works` only) and body rules `datasets/scripts/orcid_works_body.py`, the finalizer `datasets/scripts/finalize_orcid_works_pilot.py` (evaluator for `orcid-works-listing-v1`, writing the outside-Git listing record), the policy `datasets/sampling-policy/orcid-works-pilot-v1.json` and the order `datasets/acquisition-orders/orcid-works-pilot-2026-11-05.yaml`. The capture refuses unless the order is ISSUED with the human's D-5c retention fields set and this entry is ISSUED with the order's new sha256, so with the entry EXECUTED and CONSUMED, `--plan` names that refusal reason and `--execute` refuses before anything is created. The order record keeps `order_status: ISSUED`, and the order and policy pins are unchanged. Live execution was the human's only.

## ORCID works anchor batch (Phase 4K, `batch_kind: orcid-works-anchor`), EXECUTED and CONSUMED

Authority: the human orders `docs/agent-runs/phase-04/phase-4k/00-order.txt` (DEC-3), `03-order-4k-0-acceptance-and-orcid-package.txt` (items 3 and 4, offline preparation only) and `07-order-docs-and-validator.txt` (item 3: these rules and the DRAFT entry, under record 06 and the ratified DEC-3 scope). An `api_capture_batches` entry with `batch_kind: orcid-works-anchor` is checked by `check_orcid_anchor_batch` and its helpers (validator constants `OA_*`). The api-pilot rules and the 4I `orcid-works-pilot` rules are unchanged and are not used for this kind. Every rule is structural: none grants authorization, source readiness is computed exactly as before, and the exit code is unchanged. Tests: `datasets/tests/test_orcid_anchor_validator.py`.

The kind has exactly ONE batch, so every value is coded in the validator and the entry repeats it exactly, as the 4I kind does. The tracked entry `orcid-works-anchor-2026-11-06-b1` is now `EXECUTED` and CONSUMED and carries the `deletion` block (both recorded below in this paragraph). History, in order: it became `ISSUED` when the human issued it under human order `phase-4k/11-order-rulings-and-issuance.txt` item 5 (work order 4K-ISSUE-DSE-7), and its documentation items are `HUMAN_RULING` with the ruling record `phase-4k/12-human-ruling-d1-d6-and-issuance.md` as the resolution. `DRAFT` was its state before issuance, from its registration under 4K-VAL-DSE-5. **Post-run (work order 4K-POST-DSE-8, human order `docs/agent-runs/phase-04/phase-4k/15-order-post-run.txt`):** the human ran the single execution, and the entry is now `EXECUTED` and CONSUMED: the run stopped on the per-body cap (`BODY_OVER_CAP`) at record 02 after record 01 was recorded, and records 03 to 12 were skipped (`AFTER_STOP`). The order itself stays `ISSUED`, as the 4I order did. **Retention closed (work orders 4K-RET-DSE-11 and 4K-RET-DSE-12, human orders `docs/agent-runs/phase-04/phase-4k/20-order-retention-close-and-j03-j04.txt` item 1 and `docs/agent-runs/phase-04/phase-4k/23-order-step-b-and-commit-proposal.txt`):** the human deleted the batch directory `datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1/` and the listed private review copy `datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1-d1-review/` in the human's own terminal run of the reviewed script `docs/agent-runs/phase-04/phase-4k/gates/retention-close/delete-b1-private.sh` on 2026-11-08 (UTC); its receipt `docs/agent-runs/phase-04/phase-4k/gates/retention-close/deletion-apply-1.txt` records both directories absent by exact path (RESULT APPLY PASS). The entry records this in its `deletion` block (date, approver `human project owner`, and `batch_record_sha256` equal to `batch_record.sha256`) with the note `OA_DELETED_NOTE`, and stays `EXECUTED` and CONSUMED. No other deletion is recorded.

| Field | Rule | Code |
|---|---|---|
| keys | exactly the listed keys; every key but `issuance`, `execution`, `batch_record` and `deletion` is required | `ORCID_ANCHOR_UNKNOWN_KEY`, `MISSING_FIELD` |
| `id`, `order_id` | `id` matches `^orcid-works-anchor-[0-9]{4}-[0-9]{2}-[0-9]{2}-b[0-9]+$` and is exactly `orcid-works-anchor-2026-11-06-b1`, unique; `order_id` is exactly `orcid-works-anchor-2026-11-06` | `API_BATCH_BAD_ID`, `ORCID_ANCHOR_ID_MISMATCH`, `API_BATCH_DUPLICATE_ID` |
| `mode`, `source`, distinctness flags | `LIVE_API`, `orcid`, and the five api-pilot flags exactly `false` | `API_BATCH_BAD_MODE`, `API_BATCH_BAD_PROVIDER`, `API_BATCH_BAD_LABEL` |
| `batch_state` | `DRAFT` (not executable), `ISSUED`, or `EXECUTED` (consumed, never executable again; since 4K-POST-DSE-8). `execution`, `batch_record` and the optional `deletion` exist only on `EXECUTED` | `API_BATCH_BAD_STATE` |
| `execution` (EXECUTED only, required) | exactly `date` (a UTC date, `YYYY-MM-DD`, never a time), `consumed_state` `CONSUMED`, `run_state` (`COMPLETE`, `STOPPED`, `ENDED_BY_SKIP` or `INTERRUPTED_OR_FAILED`, the capture's values), `ended_by` (a capture stop outcome, a skip reason, or `NONE`), `records`, `accounting` and `human_report` (the human's post-run report under `docs/agent-runs/`, by path and its verified sha256). `records` is exactly `ok_recorded` (the ascending record ordinals the capture recorded), `stopped` (null, or `{record, outcome}` with a stop outcome) and `skipped` (null, or `{first, last, reason}`, one contiguous range with a skip reason). The three must partition 1 to 12, recorded records precede the stop and the skips follow it, and a stop means `run_state` `STOPPED`, `ended_by` equal to its outcome and skip reason `AFTER_STOP`; skips with no stop mean `ENDED_BY_SKIP` and `ended_by` equal to the skip reason (never `AFTER_STOP`); neither means `COMPLETE` and `NONE`. `INTERRUPTED_OR_FAILED` is admissible in each of the three forms, because the capture reports it whenever a failure was recorded. `accounting` is exactly the non-negative integers `n` (12), `ok_recorded`, `tracked_cap_excluded`, `stopped` (0 or 1), `skipped` and `attempted`, with `ok_recorded + tracked_cap_excluded + stopped + skipped = n` and `attempted = ok_recorded + tracked_cap_excluded + stopped`, and the record ordinals agree with it. K-3c (a) admits the full batch accounting to Git (the order's `git_tracking.may_be_tracked`) | `API_BATCH_EXECUTION_MISSING`, `ORCID_ANCHOR_BAD_EXECUTION`, `ORCID_ANCHOR_BAD_ACCOUNTING`, `ORCID_ANCHOR_TIME_IN_GIT`, `ORCID_ANCHOR_UNKNOWN_KEY`, `MISSING_FIELD` |
| `batch_record` (EXECUTED only, required) | exactly `path` `datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1/batch-record.json` and its `sha256`, recorded and never verified from here (the file is private in the ignored cache) | `MISSING_FIELD`, `BAD_PATH` |
| `deletion` (EXECUTED only, optional; since 4K-RET-DSE-11) | the 4I I6 form and rules: exactly `date` (a date only, `YYYY-MM-DD`, a quoted string), `approver` (the human who approved the deletion, a name only: a letter, then up to 63 letters, spaces or `. ' -`) and `batch_record_sha256`, equal to `batch_record.sha256`. It records the human's confirmation of the scoped deletion under the order's `retention.deletion_step`: the batch directory `cache_dir` and the listed private review copy `datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1-d1-review/` (record `phase-4k/19` §3), and nothing else. With the block, `note` must be `OA_DELETED_NOTE`; without it, `OA_NOTES["EXECUTED"]`. An entry in any other state that carries `deletion` is refused | `ORCID_ANCHOR_BAD_DELETION`, `ORCID_ANCHOR_TIME_IN_GIT`, `MISSING_FIELD`, `ORCID_ANCHOR_BAD_PROSE`, `API_BATCH_BAD_STATE` |
| `order`, `work_order`, `authorization_evidence`, `preparation_order`, `decision_record` | exactly `path` and `sha256`, each equal to the file on disk. `order` is the order record above; the last three are exactly `phase-4k/00`, `03` and `01` with their recorded hashes (the values the order names) | `WRONG_TYPE`, `API_BATCH_HASH_MISMATCH`, `ORCID_ANCHOR_ORDER_BINDING` |
| `cohort` | exactly `sha256` `bc2156e5d3c3b32584ec5d9fd61a49bc9103411dd56668c18facddbca4840f35`, `size` 12, `rule_version` `orcid-anchor-cohort-v1`; no member, iD or iD hash | `ORCID_ANCHOR_BAD_COHORT` |
| `excluded_pilot_slots` | exactly `rule` `K-3e (i)`, `size` 2, `pilot_pair_sha256` `bf0020a7f9bb776156c81e81b94f19538f2ca465e036fb8afe10eb8f9410ddfe` (the ratified 4I digest) | `ORCID_ANCHOR_PILOT_NOT_EXCLUDED` |
| `request` | exactly the 4I route values: GET, host `pub.orcid.org`, `url_template` `https://pub.orcid.org/v3.0/{iD}/works`, `accept` `application/vnd.orcid+json`, `credentials`, `cookies`, `authenticated` false, `official_support` `UNCONFIRMED` | `ORCID_ANCHOR_BAD_REQUEST` |
| `bounds` | exactly, with number types: `n` 12, `max_get_attempts` 12, `gets_per_record` 1, `retries` 0, `concurrency` 1, `follow_redirects` and `pagination` false, `min_seconds_between_request_starts` 5.0, timeouts 15.0, 30.0 and 60.0 (connect, read, deadline), `max_body_bytes_per_request` 1,048,576, `max_cumulative_body_bytes` 12,582,912. Any other value, higher or lower, is refused | `ORCID_ANCHOR_BAD_BOUNDS` |
| `projection` | exactly the K-3c (a) scope: `rule_version` `orcid-anchor-projection-v1`, `decision` `K-3c (a)`, `anchor_dois` 29, `anchor_doi_list_sha256` `4d1387f38e19dab6918a33bc739164cd27532969851533e988f857e85ab5c327` (the 29 normalized anchor DOIs of `select_orcid_anchor_cohort.anchor_dois`, sorted by code point, each followed by LF), `reserved_doi_prefix` `10.0000/scholarchain-redacted-v1.` and `sentinel` `0000-0000-0000-0001` | `ORCID_ANCHOR_BAD_PROJECTION` |
| `retention` | exactly the order's `period`, `cutoff` `2026-11-30 23:59 America/Chicago`, `notice_trigger` and `decided_by` `human` | `ORCID_ANCHOR_BAD_RETENTION` |
| `open_documentation_items` | `source` exactly `phase-4k/05-documentation-questions-d1-d7.md` with its sha256; `items` exactly `[D1, D2, D4, D5, D6, D3]`; `rule` the fixed restatement of the order's `issuance_rule`; `items_state` `OPEN`, `DOCUMENTED` or `HUMAN_RULING`. `OPEN` has no `resolution`. `DOCUMENTED` (the K-3f official reads, recorded) and `HUMAN_RULING` (an explicit ruling to proceed, as with 4I D-10) each need a `resolution` record under `docs/agent-runs/` by path and sha256. The validator checks that record's form and hash, not its content; the reviewer and the human judge the content. The tracked entry is `HUMAN_RULING` with ruling record `phase-4k/12` (it was `OPEN` until issuance; corrected under 4K-POST-DSE-8) | `ORCID_ANCHOR_BAD_DOC_ITEMS`, `ORCID_ANCHOR_UNKNOWN_KEY` |
| `issuance` (ISSUED and EXECUTED, required) | exactly `human_order` with `path` under `docs/agent-runs/` and the file's `sha256`. A `DRAFT` entry has none | `ORCID_ANCHOR_ISSUANCE_MISSING`, `API_BATCH_HASH_MISMATCH`, `API_BATCH_BAD_STATE` |
| ISSUED or EXECUTED and the documentation items | an `ISSUED` or `EXECUTED` entry needs `items_state` `DOCUMENTED` or `HUMAN_RULING` with its resolution record | `ORCID_ANCHOR_OPEN_ITEMS_UNRULED` |
| `cache_dir` | exactly `datasets/cache/orcid/orcid-works-anchor-2026-11-06-b1/` | `BAD_PATH` |
| `statements`, `note` | exactly `OA_STATEMENTS` and `OA_NOTES[batch_state]`, except that an `EXECUTED` entry with a `deletion` block has `OA_DELETED_NOTE` | `ORCID_ANCHOR_BAD_PROSE` |
| the order record (cross-check) | the order file is parsed (never executed) and must agree: schema version, order, batch and kind, `live_api`, `[orcid]`, `[pub.orcid.org]`, `issued_by: human`, the destination, the route request, Accept and `authenticated`, the whole `authorized` block (the bounds plus `cookies` and `credentials` false and the cohort digest), the cohort digest, size and rule version, the pilot-pair digest in `cohort.pilot_pair_check`, `2 iDs` and `K-3e (i)` in the funnel, the three human references, the retention block and its decision record, `K-3c (a)` and `29 DBLP cohort DOIs` in `git_tracking.rule`, the projection rule version and the sentinel in the first `may_be_tracked` item, the documentation item ids and source path; `order_status` equals `batch_state` (and is `ISSUED` for an `EXECUTED` entry), the order's documentation status equals `items_state`, an ISSUED or EXECUTED entry's order has an `issuance.human_order` equal to the entry's, and a DRAFT order has no `issuance` | `ORCID_ANCHOR_ORDER_BINDING` |
| DEC-3 (cross-check) | `DEC-3-ORCID-SAMPLE-ROUTE` is `DECIDED_BATCH_SCOPE_ONLY`, and `scoped_choice.k3_decision.new_batch` names the same `order`, `batch_id`, `batch_kind`, `cohort_sha256`, `cohort_size` and an `order_status` equal to `batch_state` (`ISSUED` for an `EXECUTED` entry); `new_batch.batch_state` is required and equal to `EXECUTED` for an `EXECUTED` entry, and equal to `batch_state` whenever present | `ORCID_ANCHOR_DECISION_MISMATCH` |
| every string in the entry | no iD except the sentinel in `projection.sentinel`; no hex run of 11 or more characters except the pins, the three digests and (EXECUTED) the batch-record and post-run report hashes and `deletion.batch_record_sha256`; no outcome word, HTTP status or per-record result except the coded `execution.ended_by`, `execution.records.stopped.outcome` and `execution.records.skipped.reason`; no time of day or duration except in `retention.cutoff` and `retention.period`; no key containing `name` | `ORCID_ANCHOR_RAW_ID`, `ORCID_ANCHOR_HASH_NOT_ALLOWED`, `ORCID_ANCHOR_PER_REQUEST_FIELD`, `ORCID_ANCHOR_TIME_IN_GIT`, `ORCID_ANCHOR_NAME_FIELD` |
| release attribution | no key containing `release` or `snapshot` and no value naming a recorded release | `API_BATCH_RELEASE_ATTRIBUTION` |

**Deletion record (work order 4K-RET-DSE-11, human order `docs/agent-runs/phase-04/phase-4k/20-order-retention-close-and-j03-j04.txt` item 1).** The optional `deletion` block above is how the scoped deletion is recorded. It is structural only. The validator never lists, stats or reads `datasets/cache/`, so the block records the human's confirmation and is not evidence that the directories are absent; that check is the human's and the orchestrator's, by exact path. The block grants nothing. The entry stays `EXECUTED` and CONSUMED, the executability section still reports `NOT_EXECUTABLE` with the blocker `CONSUMED`, and source readiness and the exit code are unchanged. After the deletion the capture's cache gate can no longer refuse, because the batch directory is gone, but it is never reached: the capture still refuses on the consumed entry and the validator verdict, before any marker, directory, name resolution or socket. Tests, all SYNTHETIC (in-memory manifest copies and temporary workspaces; nothing under the real cache): `datasets/tests/test_orcid_anchor_deletion_record.py`.

**Order binding.** The entry pins the order by `path` and `sha256`, which the validator verifies against the file, as every earlier kind does. That pin changes whenever the order changes, including at issuance. So any edit to the order, executable or not, fails validation until a reviewed manifest update re-pins it in the same delta, and the capture requires the same pin. That is the precedent and the tamper evidence. A re-pin alone would not show what changed, so the validator also parses the order and compares its executable fields with the coded values. A re-pinned order therefore cannot quietly change a cap, the cohort, the cutoff or the projection scope, and every problem code names the field that differs.

**Executability (readiness).** After source readiness, the report prints the section `ORCID ANCHOR BATCH EXECUTABILITY`, only when an entry of this kind exists. It is computed by `compute_batch_readiness` and gives one state per entry. The state is `NOT_EXECUTABLE` with blockers `CONSUMED` (an `EXECUTED` entry: the one execution is used; since 4K-POST-DSE-8), `NOT_ISSUED` (any other state but `ISSUED`), `OPEN_DOCUMENTATION_ITEMS` (`items_state` is not `DOCUMENTED` or `HUMAN_RULING` with a resolution record) and `STRUCTURAL` (the entry, or the order or decision it binds, fails a rule above). Otherwise it is `NO_VALIDATOR_BLOCKER`. That is not authorization: the capture's own gates and the human decide. The section changes neither source readiness nor the exit code. With the DRAFT entry, the section shows `NOT_EXECUTABLE` with `NOT_ISSUED` and `OPEN_DOCUMENTATION_ITEMS`. Without an entry of this kind, the report is byte-equal to the reviewed 4K r2 baseline, which a test checks.

**The capture.** `capture_orcid_anchor_batch.py` checks the entry's state and order pin, and, since decision 3(i) (work order 4K-CAP-DSE-6, human order `phase-4k/11-order-rulings-and-issuance.txt` item 3), it also runs these validator rules in process and requires a structural PASS and this batch's `NO_VALIDATOR_BLOCKER` with zero blockers. On the tracked EXECUTED entry (since 4K-POST-DSE-8), `--plan` names two refusal reasons, the manifest batch being EXECUTED or CONSUMED and the validator verdict `NOT_EXECUTABLE` with the blocker `CONSUMED`, and `--execute` refuses on them before the cache gate. Before the run, on the ISSUED entry, `--plan` reported that the offline gates were clear. `--execute` refuses before any marker, directory, name resolution or socket whenever a gate refuses. History, the state before issuance: with the DRAFT entry registered, `--plan` named the DRAFT order, `the manifest batch is not ISSUED` and, after 3(i), the validator verdict `NOT_EXECUTABLE`; before the entry existed, the second reason was that no entry existed.

The machinery, offline and unrun against any cache:
- `datasets/scripts/select_orcid_anchor_cohort.py` (rule `orcid-anchor-cohort-v1`): recomputes the cohort from the five pinned inputs, reconciles 29 anchor works (42 accepted), 57 distinct iDs, 43 exclusions by reason, 14 eligible iDs (T1 2, T2 1, T3 11, of which T3-B 6), checks the 4I pilot pair against `bf0020a7f9bb776156c81e81b94f19538f2ca465e036fb8afe10eb8f9410ddfe` with the original 4I serialization, and freezes the remaining 12 (T1 1, T2 1, T3 10, of which T3-B 5) as `bc2156e5d3c3b32584ec5d9fd61a49bc9103411dd56668c18facddbca4840f35`. It prints counts and digests only. It imports the pinned 4I selector read-only and cross-checks its own funnel and pilot pair against it.
- `datasets/scripts/count_orcid_anchor_pairs.py` (rule `orcid-anchor-pairs-v1`, work order 4K-ATTR-DSE-9, human order `phase-4k/17-order-j02-and-d1.txt`): imports the cohort selector read-only, requires the cohort to recompute to the frozen digest, and counts the distinct (normalized iD, normalized anchor DOI) pairs, for the frozen 12-iD cohort and for the 14 eligible iDs, such that at least one assertion of the five pinned inputs (the 4I extraction: DBLP author or editor attributes, Crossref `$.author[i].ORCID` of a `RECORD_KEPT` record, OpenAlex authorship `orcid` and `observed_orcids`) carries that iD on a work whose single DOI normalizes under source-identifier-normalization-v1 to one of the 29 anchor DOIs. Each pair counts once. It also counts the basis subset (a DBLP author assertion on an accepted record type) and refuses when an iD has no basis pair. It prints counts only. Results, asserted in `datasets/tests/test_orcid_anchor_pairs.py`: cohort 12 pairs (12 iDs, one pair each, 7 distinct anchor DOIs); eligible 14 pairs (14 iDs, one pair each, 8 distinct anchor DOIs); in both, every pair is a basis pair.
- `datasets/scripts/capture_orcid_anchor_batch.py`: the 4I capture generalized to N = 12, with the 4I transport and body rules unchanged and a cumulative cap of 12,582,912 B. `--execute` refuses before any marker, name resolution or socket unless the order is `ISSUED` with an issuance block, its bounds, cohort digest and retention block equal the values fixed in the script, the cohort recomputes to the frozen digest with 12 members, DEC-3 is `DECIDED_BATCH_SCOPE_ONLY` naming the order, an `ISSUED` manifest entry pins the order, and the batch directory does not exist.
- `datasets/scripts/project_orcid_anchor.py` (rule `orcid-anchor-projection-v1`, K-3c (a)): the minimized replay projection of `next-slice-4k/04` A-4 as amended by `05` B-5, `06` C-1 and `07` D-1 and D-3. It is run after an executed batch. Under 4K-POST-DSE-8 it was run once on record 01 to produce the fixture, into a git-ignored staging directory, and its verified output is the real sample of the section below; it was then run once more, as a verification replay under `fb45a4f464fe846d7a2e92d14f02272145c4d4440494191c1aadbe6b991e426f`, with byte-identical output. Its CLI re-checks that the batch record pins the current order (the order is unchanged since the run, so it still does), and it refuses when the sentinel equals an iD in a tracked sample. Since 4K-POST-DSE-8 that scan skips the tool's own fixture directory `datasets/samples/orcid-anchor/`, whose sidecar names the sentinel by design; without that, every replay would refuse once the fixture is tracked. The fixture was produced by the tool at sha256 `6d8d0e64fbdd14a7dc62ff8fa75bae70164964742cb2d2993cd5a03bb8d1e308`, before that change, which alters only the scan.

### ORCID anchor projection fixture (Phase 4K, `sample_kind: LIVE_API_ORCID_ANCHOR_PROJECTION_SAMPLE`)

Authority: work order 4K-POST-DSE-8, human order `docs/agent-runs/phase-04/phase-4k/15-order-post-run.txt`, under DEC-3 K-3c (a) and the order's `git_tracking`. One `real_samples` entry per projected record file under `datasets/samples/orcid-anchor/`; the entries share one sidecar, the projection tool's own `projection.sidecar.json`, copied unchanged. `check_orcid_projection_sample` and its helpers (validator constants `OP_*`) apply these structural rules; none grants authorization. Tests: `datasets/tests/test_orcid_anchor_post_run.py`.

| Field | Rule | Code |
|---|---|---|
| `sample_kind`, `label` | `LIVE_API_ORCID_ANCHOR_PROJECTION_SAMPLE` and `REAL_ORCID_ANCHOR_PROJECTION_FIXTURE`; a file under `datasets/samples/orcid-anchor/`, or that label, with another kind is refused; an unregistered file there is `UNREGISTERED_SAMPLE_FILE` | `ORCID_PROJECTION_MISLABELLED` |
| flags | `synthetic`, `representative`, `counts_as_real_linkage`, `counts_as_acquisition_traffic`, `dblp_derived`, `is_authenticated_identity`, `is_researcher_match_verdict` exactly `false`; `source` `orcid`, `acquisition_mode` `LIVE_API`, `classification` `REAL_SOURCE_SAMPLE` | `ORCID_PROJECTION_MISLABELLED` |
| paths | `path` and `sidecar_path` are distinct `.json` files under `datasets/samples/orcid-anchor/` | `ORCID_PROJECTION_BAD_PATH` |
| batch | `provenance.capture_batch_id` names `orcid-works-anchor-2026-11-06-b1`, which must be `EXECUTED`; `batch_record_sha256`, `order_sha256` and `retrieval_date` equal that entry's batch-record hash, order pin and execution date, and `record_ordinal` is one of its `records.ok_recorded` | `REAL_SAMPLE_BEFORE_EXECUTION`, `ORCID_PROJECTION_DISAGREES_WITH_BATCH` |
| provenance | exactly the listed keys: the eight digests (64 lowercase hex), the five non-negative counts, `rule_version` `orcid-anchor-projection-v1`, `decision` `K-3c (a)`, the frozen cohort digest and the 29-DOI anchor-list digest, `record_ordinal` 1 to 12, `retrieval_date` a UTC date only, and non-blank `license_spdx`, `attribution`, `not_measured` | `ORCID_PROJECTION_UNKNOWN_KEY`, `MALFORMED_INTEGRITY`, `ORCID_PROJECTION_BAD_SCOPE`, `ORCID_ANCHOR_TIME_IN_GIT`, `MISSING_FIELD` |
| bytes | `sample_sha256` and `sample_bytes`, `sidecar_sha256` and `sidecar_bytes` equal the files | `ORCID_PROJECTION_HASH_MISMATCH` |
| content | both files are JSON objects. The sidecar repeats the rule version, cohort and anchor-list digests, 29 anchor DOIs, the reserved prefix, the sentinel and the order with `order_sha256`, and holds exactly one record for `record_ordinal` whose body hash, retrieval date and counts equal the provenance, with `trackedCapExcluded` false and a checksum-valid holder iD that is not the sentinel. The fixture's works path names that holder. In both files, every iD-shaped string is the holder or the sentinel (K-3c (a)), and no time of day appears. The fixture's group and work-summary counts equal the provenance, and every kept work summary is `public` | `ORCID_PROJECTION_BAD_CONTENT` |
| release attribution | no key containing `release` or `snapshot` and no value naming a recorded release | `API_BATCH_RELEASE_ATTRIBUTION` |
| `redistribution_review` | `DECIDED`, with evidence citing the human DEC-3 order and the post-run order | `MISSING_EVIDENCE` |

The DOI rule (only the 29 anchor DOIs appear verbatim; every other DOI is under the reserved prefix) needs the anchor list, which is recomputed from the five pinned inputs, so the dataset tests check it on the tracked fixture together with the `orcid-work-claim-v1` conformance of every kept work summary, not the validator. The registered entry is `orcid-anchor-projection-2026-11-06-b1-record-01` (record 01: one kept group, one kept work summary, three non-anchor groups as a count). Records 02 to 12 have no projection and stay unresolved: record 02 stopped the batch on the per-body cap, and records 03 to 12 were skipped after the stop.

## OpenAlex venue-year batches (U4 option A2, `batch_kind: openalex-venue-year`)

Work order 94 under human order `docs/agent-runs/phase-05/phase-5a/90-human-order-commit-obligation4-u4.txt` (preparation
phase only). Each entry is checked by `check_venue_year_batch` with the kind's coded values (`OVY_*`); no other kind's
rules apply to it. Every rule is structural and grants nothing. The tracked manifest holds two entries, batch 1 (b1) and
batch 2 (b2); each entry's id, state and records are in the manifest itself, and the validator reports each state, so this
section does not repeat them. b1 was ISSUED for Stage R only and is EXECUTED and CONSUMED: its Stage R ran once and stopped,
so the batch ended without Stage F (work order 5A-DSE-A2-R5 under human order record 358, D12 BD-4). b2 (work order
5A-DSE-A2-B2P under record 358 section B) has b1's scope and bounds. It was registered DRAFT for a proposed UTC issuance date,
and `datasets/scripts/build_openalex_venue_year_issuance.py` re-derives its ids for the actual UTC issuance date in the
issuance change (D12 BD-3), so its id carries that date. Its issuance and ruling records are b2's own, never b1's (D12
BD-1). After a completed Stage R, a reviewed change records the human's pin confirmation as `source_pin` CONFIRMED (the
pinned IDs and the confirmation by path and sha256) in the entry, with the order's `source_pin.state` CONFIRMED too, which
consumes Stage R; the batch stays ISSUED (work order 5A-DSE-B2-PIN). After Stage F completed and the finalizer published, a
reviewed close-out records the batch EXECUTED and CONSUMED in the completed execution form below, with its published
outputs registered; the order is not changed by it (work order 5A-DSE-B2-REGISTER under human order record 521 section 3,
which record 502 section 2 requires to stay distinct from a failed, terminal batch). Work order 5A-DSE-A2-R1 (human order
276 section 2) made the rules per batch: no batch id is coded, and each entry is bound to its own order file and directory.

- Exact key set; `mode: LIVE_API`, `source: openalex` and the five false distinctness flags as for other kinds.
- `id` is `<order id>-b<N>` and `order_id` is `openalex-venue-year-YYYY-MM-DD` (whole-string match). The date must be a
  real calendar date and `N` a positive integer without a leading zero (so no `-b0` or `-b02`); the capture and the
  finalizer apply the same rule (D13). A new batch's order id carries the actual UTC date on which the human issues its
  order (D12 BD-3; the capture's `batch_identity` derives the four ids and paths from that date and the batch number);
  `order.path` is
  `datasets/acquisition-orders/<order_id>.yaml` and `cache_dir` is `datasets/cache/openalex/<id>/`. The order file's
  `order_id`, `batch_id` and `destination` equal the entry's `order_id`, `id` and `cache_dir`. Ids are unique across
  `api_capture_batches` (`API_BATCH_DUPLICATE_ID`), and no two venue-year entries share an `order_id`
  (`OPENALEX_VENUE_YEAR_DUPLICATE_ORDER`), so batches never share an order, a directory or an attempt marker.
- `order`, `policy`, `work_order` (record 94), `authorization_evidence` (record 90) and `proposal_record` (record 80) by path
  and sha256, each verified; the three records are coded. They are the kind's preparation authority, shared by every batch.
- Each batch's own issuance authority (D12 BD-1, `OPENALEX_VENUE_YEAR_AUTHORITY_REUSE`): the records an entry cites as
  `issuance.human_order` and as `open_documentation_items.resolution`, and the same two fields of its order file, must not
  be a record (by path or by sha256) that another venue-year entry cites as one of those. One entry may cite one record for
  both. The retention date has no source field and is not compared across batches: its authority is the issuance record.
  The first entry in `api_capture_batches` order to cite a record keeps it, so a reuse is reported at the later entry (or
  its `.order`); as an `OPENALEX_VENUE_YEAR_*` issue it still blocks every venue-year entry (D12 BD-5).
- `input` names exactly one `private_derived_artifacts` entry (same id and sha256, evidence class REAL_RESERIALIZED) and the
  30-stratum list digest. The policy's strata recompute to that digest (lines `conf/dac|<year>` + LF).
- `request` and `bounds` equal the coded values exactly, with number types: keyless GET to `api.openalex.org` `/sources` and
  `/works`, no contact address, no credentials, no redirect, `corpus: core`, the 15 pilot select fields; Stage R at most 6
  GETs and 8 MiB; Stage F at most 90 list GETs, 10 single GETs, 9,000 records and 56 MiB; 4 MiB per body; 1.0 s spacing;
  timeouts 15, 30 and 60 s; no retry; concurrency 1; at most 112 credits. The policy's bounds and select must agree, and so
  must its coded seed (`selection.seed` 20261108, which the `stage_f_sample` template takes as `{seed}` and never hard-codes)
  and credit plan (Stage R 10, 10, 1, 1; Stage F `stage_f_credits` list 1, sample 1, single 0; `usd_per_credit` 0.0001), so
  22 + 90 + 0 = 112.
- `source_pin`: `state` and `candidates` (OpenAlex source IDs) in both states; `PIN_NOT_CONFIRMED` holds exactly those two,
  and `CONFIRMED` also holds `pinned_source_ids` (distinct source IDs) and the human's `confirmation` record under
  `docs/agent-runs/` by path and sha256 (verified).
- `open_documentation_items`: the read record under `datasets/schemas/` by path and sha256, `items` OA-D1 to OA-D7,
  `item_states` (OPEN, DOCUMENTED, PARTIALLY_DOCUMENTED, NOT_READ_OFF_DOCUMENTATION_HOST, HUMAN_RULING), and `items_state`
  (OPEN; DOCUMENTED only when every item is; HUMAN_RULING only with the human's ruling record as `resolution`).
- `retention`: `until` (`NOT_SET_BY_HUMAN` or a date) and the fixed `deletion` text.
- `batch_state` is DRAFT, ISSUED or EXECUTED. ISSUED needs `issuance.human_order`, ruled items and a retention date, and
  EXECUTED keeps all three. Fixed `statements` and a fixed `note` per state and, for EXECUTED, per execution form.
- EXECUTED (D12 BD-4) needs `execution`, and only an EXECUTED entry has it. It has two forms, told apart by
  `execution.stage_f`: the string NOT_RUN (the stopped form) or a Stage F mapping (the completed form). Both are CONSUMED and
  share the exact keys `consumed_state`, `run_report`, `stage_r` and `stage_f`. A Stage F that ran and stopped has no form
  yet.
- The stopped form records a Stage R that made at least one request and stopped, so the batch ended without Stage F.
  Exact keys: `consumed_state` CONSUMED; `run_report`, the tracked report of the run under `docs/agent-runs/` by path and
  sha256 (verified); `stage_f` NOT_RUN; and `stage_r` with exactly `run_state` STOPPED, `ended_by` (a Stage R stop outcome
  of the capture), `get_attempts` (1 to 6), `report` (the batch's own `<cache_dir>stage-r/stage-r-report.json` by path and
  sha256; the cache is never read, so the hash is recorded, not verified) and `credits`. `credits` (D12 BD-2) lists, for
  each UTC date on which a Stage R request was made, in ascending order of distinct real dates, `utc_date`, `accounted`
  (the capture's credits, counted only after a completed body read; their sum is at most 112) and `header_stated` (the
  `X-RateLimit-Credits-Used` integers the response headers stated, whether or not the body was then read). b1 records
  `{utc_date: "2026-11-09", accounted: 0, header_stated: 10}`: its one request was billed 10 credits by the header, and
  the capture accounted 0 because the body read failed (PROTOCOL_ERROR). Its note is
  `EXECUTED and CONSUMED: Stage R ran once and stopped, …`.
- The completed form (work order 5A-DSE-B2-REGISTER, `check_venue_year_completed`) records a batch whose Stage R and Stage
  F each ran once and completed and whose finalizer published the private outputs. It needs `source_pin` CONFIRMED. Exact
  keys:
  - `consumed_state` CONSUMED; `run_report`, the tracked report of the last run (Stage F and the finalizer), verified.
  - `stage_r`: `run_state` COMPLETED, `get_attempts` (1 to 6), `credits`, `report` (the batch's own
    `<cache_dir>stage-r/stage-r-report.json`, recorded) and `run_report` (the tracked Stage R report, verified). No
    `ended_by`.
  - `stage_f`: `run_state` COMPLETED, `list_get_attempts` (1 to 90), `single_get_attempts` (0 to 10), `credits`,
    `plan_sha256` (the confirmed Stage F plan), `summary` (`<cache_dir>stage-f/stage-f-summary.json`, recorded) and
    `publication`.
  - `publication`: `state` PUBLISHED, `policy_version` `openalex-venue-year-v1`, `normalizer_version`
    `openalex-venue-year-minimize-v1`, `batch_record` (`<cache_dir>batch-record.json`), `minimized`
    (`<cache_dir><id>.minimized.jsonl`) and `provenance` (`<cache_dir><id>.provenance.jsonl`), each of the last two with
    exactly `path`, `sha256`, `bytes` and `lines` (positive integers), `distinct_records` (1 to 9,000, equal to both line
    counts: one record and one provenance line per work), and `membership_sha256` (the finalizer's digest of the sorted work
    IDs). The cache is never read, so these hashes and counts are recorded, not verified.
  - `credits` in each stage has the stopped form's shape (per UTC date, `accounted` and `header_stated` apart), and the
    accounted credits of both stages together are at most 112.
  - The human's confirmation record (read from `source_pin.confirmation`) must name the entry's `id` as `batch_id`, its
    `pinned_source_ids`, `stage_r.report.sha256` as `stage_r_report_sha256` and `stage_f.plan_sha256` as
    `stage_f_plan_sha256`.
  - Its note is `EXECUTED and CONSUMED: Stage R and Stage F each ran once and completed, …`.
  - b2 records Stage R `{utc_date: "2026-11-11", accounted: 22, header_stated: 22}` and Stage F
    `{utc_date: "2026-11-11", accounted: 67, header_stated: 67}` (89 of 112). b1's stopped record is unchanged.
  - The retention date and deletion rule of the entry cover the published files as well as the stage directories.
- The order file's executable fields equal the coded values and its state fields equal the entry's (order status, pin state
  and candidates, item states, retention date, issuance). The order of an EXECUTED entry stays `order_status: ISSUED`: its
  consumed state is recorded in the entry, not in the order. Its `executor` is `human` or `orchestrator` once ISSUED; a DRAFT
  order may still hold the fixed text `NOT_CHOSEN: the human chooses human or orchestrator at issuance`.
- Git surface: no name-keyed field, no ORCID-shaped string, and a 64-hex value only in a `sha256` field.

Executability (`OPENALEX VENUE-YEAR BATCH EXECUTABILITY`, printed only when such an entry exists; it changes neither source
readiness nor the exit code): blockers STRUCTURAL, NOT_ISSUED, CONSUMED (an EXECUTED entry in either form; its reason
names the form), RETENTION_NOT_SET,
OPEN_DOCUMENTATION_ITEMS and PIN_NOT_CONFIRMED. Stage R is NOT_EXECUTABLE while any blocker except PIN_NOT_CONFIRMED exists,
and once the pin is CONFIRMED (the confirmation names the completed Stage R report, so Stage R is consumed); Stage F while
any exists.
NO_VALIDATOR_BLOCKER is never authorization. The capture refuses before any network use unless the entry is ISSUED and its
stage has no blocker. One record per entry; a structural issue coded `OPENALEX_VENUE_YEAR_*` blocks every venue-year entry
(fail-closed; D12 BD-5 keeps this rule). The validator does not read the cache, so an ISSUED batch whose Stage R already ran
can still show NO_VALIDATOR_BLOCKER until a reviewed change records it EXECUTED: the capture refuses it because the stage's
directory holds files. Both batches are recorded EXECUTED (b1 in the stopped form, b2 in the completed form), so the
validator reports each CONSUMED with both stages NOT_EXECUTABLE.

## Private derived artifacts (U4 option A2, top-level `private_derived_artifacts`)

Optional list. Each record registers ONE file derived locally into the git-ignored cache so that a batch or job can bind it by
id and sha256. Checked by `check_private_derived_artifacts`:

- Exact key set: `id`, `artifact_kind` (PRIVATE_DERIVED_EXPORT), `source` (one of the four), `evidence_class`
  (REAL_RESERIALIZED), `path`, `sha256`, `bytes`, `records`, `meta` and `derived_from` (each path and sha256; `derived_from`
  also the tracked `policy`), `producer` (the tracked script), `authority` (`human_order` and `work_order`), the false flags
  `tracked`, `registered_sample`, `representative` and `counts_as_real_linkage`, and `statements`.
- `path`, `meta.path` and `derived_from.path` are canonical paths under `datasets/cache/derived/` (git-ignored), never a
  sample path; their sha256 values are checked for form only, because the validator never reads the cache. The producer
  script, the policy and the authority records are tracked files and are verified by sha256.
- Ids are unique. A private derived artifact is never a real sample, never counted in sample limits, and never tracked.

## Validation command status `OBSERVED_SAMPLE_ONLY`

A validation command normally stays `NOT_YET_RUN` until the artifact it checks exists. A command that was actually run, but only on the retained
sample files (never on a bulk dump), may carry `run_status: OBSERVED_SAMPLE_ONLY` and an `observed_in` citation of the file that records the run
(for example `datasets/VALIDATION-OBSERVED.md`). It does not clear any readiness blocker and does not mark a bulk artifact acquired.
