# ScholarChain datasets

This directory records what data ScholarChain may use. Its offline contract covers the candidate portfolio of DBLP, OpenAlex, Crossref, and ORCID.

**One DBLP acquisition is complete and its authorization is consumed.** The Phase 3E run `dblp-run-f3c69bf9d717179dd8ab1cbe0b1b634f` (order `dblp-2026-10-03-phase-3e`) fetched four DBLP source objects into the ignored local cache `datasets/cache/dblp/2026-10-03/`, recorded in the manifest under `datasets.dblp.locally_acquired_artifacts`. The order record is `CONSUMED`, `SP-ACQUISITION-WORK-ORDER` is reopened, and the DBLP route computes BLOCKED, so no further DBLP transfer is authorized: a new human work order and a new order with `order_status: ISSUED` are required. The schema, record count, DOI coverage, linkage yield and parser compatibility of the DBLP data are not measured, and nothing was decompressed. Downloader code exists for the DBLP local route only, and it refuses before any network use unless every gate is clear.

**One bounded live-API batch (Phase 3H) has also run and is consumed.** Batch `api-pilot-2026-11-02-b1` (order `api-pilot-2026-11-02`, run once on 2026-11-02, 7 of 22 allowed GET attempts, 33,993 application-level body bytes) is recorded in the manifest under `api_capture_batches` as `EXECUTED`. It is separate from the DBLP order, from every bulk release and from `stage.authorized_limits`, and it is not DBLP-derived: only its DOI allowlist (5 DOIs) came from the registered DBLP subset. OpenAlex answered 5 of 5. Crossref answered 1, then the second request received HTTP 429 and Crossref was stopped, with no retry. ORCID stayed BLOCKED: no request was made. The responses are in the ignored cache; minimized samples (5 OpenAlex records, 1 Crossref record) are registered under `real_samples`. This batch makes no route READY, clears no prerequisite and authorizes nothing further. A second batch needs a new human work order and a new order record. The counts describe five hand-sized DOIs only: they are not linkage yield and not a corpus statistic.

**Phase 3I ran one ORCID lookup, now EXECUTED and CONSUMED.** `orcid_csv_lookups` registers ONE public CSV-search GET for the single iD `0000-0002-3950-3209` (order `orcid-csv-2026-11-02`, `schemas/orcid.md`). It ran once on 2026-11-02 (1 GET, HTTP 200, 63 body bytes, `OK_RECORDED`): `text/csv;charset=UTF-8`, a header row and one data row of `orcid`, `given-names`, `family-name`. Its 63 response bytes are registered as a real sample under `samples/orcid-csv/`. It is a public-registry observation, NOT an authenticated identity, NOT a researcher-match verdict between DBLP and ORCID, and NOT linkage yield. It is separate from the consumed Phase 3H batch, no further request of any kind is authorized, and ORCID stays BLOCKED for every other request (works-by-DOI, other iDs, rate behaviour and general access are unconfirmed). The six retained OpenAlex and Crossref sample records are covered by the Phase 3I scoped decision for this PRIVATE repository (full bodies stay in the ignored cache). Bulk snapshots of OpenAlex, Crossref and ORCID have NOT been acquired.

`real_samples` holds six entries: the derived 10-record DBLP subset (`samples/dblp-real/`), the two minimized API pilot samples (`samples/api-pilot/`), the exact-bytes ORCID CSV lookup sample (`samples/orcid-csv/`), the verbatim raw DBLP subset (`samples/dblp-raw/`, Phase 4F) and one part of 28 minimized Crossref records from the executed and consumed Phase 4G batch `crossref-doi-cohort-2026-11-04-b1` (`samples/crossref-doi-cohort/`). Synthetic fixtures (`samples/fixtures/`) stay separate and are never real linkage.

| Path | Holds |
|---|---|
| `dataset-manifest.yaml` | The manifest |
| `LICENSES.md` | License and reuse notes |
| `schemas/manifest-schema.md` | Manifest contract, statuses, readiness rules, exit codes |
| `schemas/api-capture.md` | Bulk and API-capture provenance |
| `schemas/orcid-sample-inventory.md` | Generated inventory of every ORCID string in the tracked API samples (Phase 3I) |
| `schemas/{dblp,openalex,crossref,orcid}.md` | Source notes. OpenAlex and Crossref include what the one live-API batch actually returned. ORCID stays BLOCKED |
| `schemas/sampling-and-resource-limits.md` | Proposed tiers and limits |
| `sampling-policy/`, `acquisition-orders/` | The API pilot policy and order record (`api-pilot-2026-11-02.*`), frozen after the batch ran, and the ORCID CSV lookup policy and order (`orcid-csv-2026-11-02.*`, Phase 3I, frozen once issued), and the Phase 4G Crossref DOI-cohort policy and order (`crossref-doi-cohort-v1.json`, `crossref-doi-cohort-2026-11-04.yaml`; the order record stays `order_status: ISSUED` and its consumed state is derived) |
| `samples/` | `fixtures/` (synthetic, with their sidecar), `dblp-real/` (the derived 10-record DBLP subset) and `api-pilot/` (minimized records from the executed live-API batch) and `orcid-csv/` (the 63 response bytes of the one ORCID CSV lookup, with a sidecar), `dblp-raw/` (the verbatim raw DBLP subset) and `crossref-doi-cohort/` (one part of 28 minimized Crossref records with its `meta.json` and `provenance.jsonl`). See `samples/README.md` |
| `scripts/validate_manifest.py` | Offline validator |
| `scripts/plan_acquisition.py` | Dry-run planner, which refuses execution |
| `scripts/acquire_dblp.py` | Bounded DBLP downloader core. Dry run by default, refuses execution until a ready route and a human work order exist |
| `scripts/dblp_http_transport.py` | The one real HTTPS transport, loaded only after every gate passes |
| `scripts/capture_api_pilot.py` | Phase 3H live-API pilot (OpenAlex and Crossref, ORCID BLOCKED). Dry run by default. `--execute-capture` runs ONE bounded batch into the ignored cache, only after its order, policy, and allowlist gates pass |
| `scripts/api_pilot_transport.py` | The pilot's own HTTPS transport (two fixed hosts, no redirect, GET only), loaded only after every gate passes |
| `scripts/export_api_pilot_samples.py` | Phase 3H stage B. Default invocation does nothing. `--export` writes the minimized API samples once from the consumed batch directory in the ignored cache, verifying its hashes first and refusing to overwrite. No network code |
| `scripts/capture_orcid_csv.py` | Phase 3I. ONE public ORCID CSV-search lookup for the single iD `0000-0002-3950-3209`, re-derived from the registered DBLP subset. Dry run by default. `--execute-lookup` makes ONE GET (at most 262,144 body bytes) only after its order, policy, work-order hash and input gates pass, and the orchestrator runs it only after an official code-reviewer APPROVE. No Crossref or OpenAlex path |
| `scripts/orcid_csv_transport.py` | The lookup's own HTTPS transport (single host `pub.orcid.org`, single URL, one request per object, no redirect), loaded only after every gate passes |
| `scripts/capture_crossref_cohort.py` | Phase 4G Stage 4G-A. ONE bounded Crossref REST-by-DOI batch over the fixed 33-DOI cohort re-derived from the two registered DBLP samples (order `crossref-doi-cohort-2026-11-04`). The ONE execution ran on 2026-11-05 and is EXECUTED and CONSUMED: 33 GETs, 28 records kept and 5 `NO_MATCH`. A further `--execute` is refused. `--plan` (the default) is offline and reads no cache. `--execute --confirm-batch <id>` creates the O_EXCL attempt marker before any network operation and is run by the orchestrator only after code-reviewer APPROVE. `--finalize --confirm-batch <id>` is offline and writes the tracked minimized parts, `meta.json` and `provenance.jsonl` from that batch's retained artifacts |
| `scripts/crossref_cohort_transport.py` | That batch's own HTTPS transport (single host `api.crossref.org`, one URL shape, identity encoding, no redirect), loaded only after the attempt marker exists |
| `scripts/inventory_sample_orcids.py` | Phase 3I. Generates `schemas/orcid-sample-inventory.md` from the tracked API samples (every ORCID string with JSON path and author association; provider assertions, none chosen). Tracked files only, no network |
| `scripts/export_dblp_private_reserialized.py` | U4 A2. Offline. `--export` writes the private REAL_RESERIALIZED export of all 100 records of the `dblp-prefix-sample-v2` bundle into the ignored cache (create-exclusive, idempotent), registered under `private_derived_artifacts`; never tracked |
| `scripts/capture_openalex_venue_year.py` | U4 A2. ONE bounded OpenAlex venue-year batch (kind `openalex-venue-year`), Stage R then Stage F, each at most once. Order DRAFT and NOT ISSUED: `--stage-r --execute` and `--stage-f --execute` refuse before any network use until the human issues the order and the validator clears the stage. Plan only by default |
| `scripts/openalex_venue_year_transport.py` | That batch's own HTTPS transport (single host `api.openalex.org`, four fixed URL shapes, identity encoding, no redirect, no key or contact address), loaded only after every gate passes |
| `scripts/finalize_openalex_venue_year.py` | U4 A2. Offline finalizer: re-verifies the batch directory, re-derives the accounting and credits, and writes the batch record in the ignored cache; the private minimized records and their per-record provenance sidecar only for a Stage F that completed without a stop |
| `scripts/audit_cache.py` | Explicit, read-only audit of the downloaded cache against the manifest. Never part of the default tests |
| `tests/` | Local `unittest` tests |

## Commands

Run these from the repository root. `-B` keeps Python from writing bytecode, which `.gitignore` does not cover. Use it every time, including for the tests.

```bash
python3 -B datasets/scripts/validate_manifest.py
python3 -B datasets/scripts/plan_acquisition.py
python3 -B datasets/scripts/acquire_dblp.py
python3 -B datasets/scripts/capture_api_pilot.py            # plan only; the one batch is consumed and a second needs a new order
python3 -B datasets/scripts/export_api_pilot_samples.py     # plan only; --export refuses because the samples already exist
python3 -B -m unittest discover -s datasets/tests -v
```

The default tests need no downloaded data. They use small synthetic files in temporary directories, so they pass in a clean clone. The git-ignored cache `datasets/cache/dblp/2026-10-03/` is checked only when a person asks for it, on the machine that holds the download:

```bash
python3 -B datasets/scripts/audit_cache.py
```

The audit compares the five recorded files with the manifest by size, and by SHA-256 for every file under 1 MiB. It only stats the 1.1 GB gzip, and it never opens, decompresses, parses or tests it. It exits 0 on a pass, 1 on a difference, and 3 with an explanation when the cache or another prerequisite is absent. It writes nothing and uses no network.

The validator exits 3 today. That means the structure passes and at least one source (DBLP, OpenAlex, Crossref, and ORCID today) is BLOCKED, and it is not a failure. All exit codes are in `schemas/manifest-schema.md`, with what offline validation can and cannot prove. READY is never evidence of authorization.
