# Dataset samples

This directory holds three separate kinds of file. Do not mix them up.

| Directory | Kind | Real? | Registered as |
|---|---|---|---|
| `fixtures/` | Synthetic test fixtures and their sidecar | No. Invented records, no real person, snapshot, or linkage | `synthetic_fixtures` (classification `SYNTHETIC_FIXTURE`, `counts_as_real_linkage: false`) |
| `dblp-real/` | One derived 10-record DBLP subset, `BULK_EXTRACT`, cut from the pinned 2026-10-03 dump | Yes | `real_samples`, kind `BOUNDED_SOURCE_ORDER_PREFIX_SAMPLE` |
| `api-pilot/` | Minimized records from the one executed Phase 3H live-API batch: 5 OpenAlex works and 1 Crossref work, `LIVE_API` | Yes | `real_samples`, kind `LIVE_API_MINIMIZED_RECORDS_SAMPLE` |
| `orcid-csv/` | The exact 63 response bytes of the one Phase 3I public ORCID CSV-search lookup (header row plus one data row of `orcid`, `given-names`, `family-name`), `LIVE_API`, with a JSON sidecar | Yes | `real_samples`, kind `LIVE_API_ORCID_CSV_LOOKUP_SAMPLE` |
| `orcid-anchor/` | The `orcid-anchor-projection-v1` replay fixture (K-3c (a)) of the one recorded record of the executed Phase 4K ORCID works anchor batch, with the projection tool's sidecar, `LIVE_API` | Yes | `real_samples`, kind `LIVE_API_ORCID_ANCHOR_PROJECTION_SAMPLE` |

The sections below up to "Real samples" describe the synthetic fixtures only.

`fixtures/fixtures.meta.yaml` is the machine-readable sidecar of the fixtures. It marks each fixture as synthetic with `counts_as_real_linkage: false`, and `datasets/scripts/validate_manifest.py` rejects any other label.

## Bounds

These are project bounds for this stage, not instructor requirements.

| Bound | Limit |
|---|---|
| Synthetic records per source, across all fixtures | 20 |
| Bytes per sample file | 64 KiB |
| Total bytes under `datasets/samples/` | 512 KiB |
| API pilot sample, per provider (Phase 3H stage B) | 5 records and 128 KiB for the data file plus its sidecar, on top of the per-file and total bounds above |

## Fixture namespaces

| Kind | Namespace |
|---|---|
| People | Names start with `Fixture ` |
| DBLP keys and bulk `recordLocator` | `fixture/synthetic/*` |
| OpenAlex IDs | `fixture-openalex:*`, and a bare `W123456`-form ID anywhere is rejected |
| DOIs | `10.0000/sc-fixture.*` |
| URLs | Hosts under `.invalid` |
| Captures and releases | `fixture-capture-*`, `fixture-release-*` |
| ORCID-shaped values | `9999-*`, declared in the sidecar |

The validator enforces each of these. People are checked on `author` and `editor` elements, on any JSON key containing `name`, and on `author`, `authors`, `editor`, `family`, and `given` values that are strings or lists of strings. A name in any other key is not detected. The prefix is a marker, not proof that a person is fictional.

Record counts have a limit. The validator counts direct children of the XML root and JSONL lines, requires XML records to be keyed and flat, and allows inline markup only inside `title`, with no keyed element there. An attribute-only child, or an array of records inside one JSONL object, still counts as one record. The byte limits bound this, so the record count is a guide and the byte limit is the hard bound.

Every file here needs a manifest entry, except the fixtures sidecar and exactly two paths: `datasets/samples/README.md` and `datasets/samples/.gitkeep`. A real sample's own sidecar is registered by its `sidecar_path`.

An ORCID-shaped value here is a format-only example. It is never an authenticated identity, and it was not checked against ORCID. Its check character and issued status are unknown. A value outside `9999-*` is rejected, which also excludes any iD that documentation uses as a real example.

## What each fixture may be used for

The sidecar's `schema_fidelity` field states how far each fixture can be trusted.

| Value | Meaning |
|---|---|
| `DTD_FIELD_NAMES_ONLY` | Element names come from the DTD list in the 3A evidence. Other details are unverified. |
| `REPORTED_FIELD_NAMES_ONLY` | Field names come from the 3A evidence. Nesting and value forms are unverified. |
| `NOT_UPSTREAM_SHAPE` | A neutral shape, because upstream field names are unverified. Do not test a source parser against it. |
| `PROPOSED_ENVELOPE_FIELDS` | Provenance fields proposed in the 3A addendum, not an accepted contract. |

Fixtures test parsers and validators only. They never count toward real linkage.

## Real samples

Real samples live outside `fixtures/`, under a `real_samples` entry with classification `REAL_SOURCE_SAMPLE`, their own provenance and a decided `redistribution_review`. Fixtures keep `counts_as_real_linkage: false`, and the validator rejects an empty or missing real sample, a synthetic marker or fixture namespace inside one, and a real label on a fixture. A real sample is never representative, never a linkage yield and never proof of a researcher-identity match.

### `dblp-real/`

The one derived DBLP subset, kept apart from the synthetic fixtures. It is 10 real DBLP records (inproceedings only) exported from a 100-record bundle that came from a bounded source-order prefix of the pinned 2026-10-03 gzip under policy `dblp-prefix-sample-v2`. The sampler outcome was UNDERFILLED: both article strata were empty, so there are no articles. It is a derived sample, not acquisition traffic, not representative, and not a linkage yield. It says nothing about full-corpus statistics or DOI coverage. Sampling used Python expat, so Hadoop, Spark, and EMR parser compatibility is unverified, and the gzip was not fully validated. The `.meta.json` sidecar carries the CC0-1.0 license and attribution as emitted.

### `api-pilot/` (Phase 3H stage B)

Minimized real records from the ONE executed live-API batch `api-pilot-2026-11-02-b1` (retrieved 2026-11-02 UTC). Files, written by `datasets/scripts/export_api_pilot_samples.py --export` (run once; it refuses to overwrite and reads only that batch's directory in the git-ignored cache):

| File | Holds |
|---|---|
| `openalex/openalex-works.minimized.jsonl` | 5 OpenAlex work objects, one per allowlisted DOI, exactly as returned, limited to the requested `select` fields |
| `crossref/crossref-works.minimized.jsonl` | 1 Crossref work item (`message.items[0]`), limited to the requested `select` fields. Crossref covers only 1 of 5 allowlisted DOIs: the second request got HTTP 429 and the provider was stopped (observed `x-rate-limit-limit: 1`, `x-rate-limit-interval: 1s`) |
| `*/…minimized.meta.json` | Per-provider sidecar: classification, capture batch id, order, policy, script and transport sha256, per-record request DOI, endpoint and parameters, retrieval time, HTTP status, stored-body length and sha256 (so each record traces to the ignored cache body), source-update fields, license basis and attribution, coverage, statements |

What they are not: they are live API captures, **not a bulk release**; there is no release or provider-snapshot attribution; they are **not DBLP-derived** (only the DOI allowlist came from the registered DBLP subset); a DOI match is a source-record linkage observation only, not an evaluated researcher-identity decision and not a corpus-wide yield; they are not representative. Abstracts, reference lists, full text and embeddings were never requested and are rejected if present. Author names and ORCID strings are kept exactly as the provider asserted them. An ORCID string is a **source assertion, not ORCID evidence**; no ORCID request was made for these samples. Phase 3I note (reviewer finding F3): each OpenAlex sidecar's `author_orcid_strings_asserted_by_source` lists only the `author.orcid` strings (13) and UNDER-REPORTS; the records also hold 6 further iD strings under `author.observed_orcids`, and four OpenAlex authors carry more than one distinct candidate. The sidecars are hash-pinned and stay as written (historical); the complete, generated inventory is `datasets/schemas/orcid-sample-inventory.md` (checked against these files by `datasets/tests/test_orcid_inventory.py`). The Phase 3I work order (section 2) authorizes retaining these six records, including those candidate iDs, in this PRIVATE repository as source assertions. The ignored response bodies themselves are not redistributed. Terms basis: `datasets/LICENSES.md`. The default tests check these files and the manifest without reading the ignored cache.

### `orcid-csv/` (Phase 3I, post-lookup registration)

| File | Holds |
|---|---|
| `orcid-csv-lookup.csv` | The exact 63 response bytes, unmodified, LF line endings: `orcid,given-names,family-name` and one row for `0000-0002-3950-3209` as returned. sha256 `f760836f14346761e661b8549313be6567c955724a5eb08c84dd4574967034cc` |
| `orcid-csv-lookup.meta.json` | Sidecar: classification, lookup id, request URL and parameters, UTC `retrieved_at`, HTTP status, content type, body length and hash, order, policy, script, transport, requests-record and batch-record sha256, source-terms basis, authorization (human work order section 5, `HUMAN_WORK_ORDER`) and statements |

What it is: a public-registry observation. The registry held that iD on 2026-11-02 and returned those public name fields. What it is not: **not an authenticated identity** (nobody proved control of the iD), **not a researcher-match verdict** between the DBLP author and the ORCID record, **not linkage yield**, not representative, not a bulk release, with no release or snapshot attribution, and **not DBLP-derived** (the iD came from the registered DBLP subset only as the lookup input). The sample is limited to the three selected public fields. The ORCID public client terms (Anonymous and Public APIs, limited non-commercial use) are the descriptive basis; **no caching or storage clause was found, and none is claimed**; `license_spdx` is `NOASSERTION`. Credit ORCID as the source. The full batch record and the stored body stay in the ignored cache.

### `orcid-anchor/` (Phase 4K, post-run registration)

| File | Holds |
|---|---|
| `orcid-works-anchor-2026-11-06-b1.record-01.projection.json` | The `orcid-anchor-projection-v1` projection of record 01, the one record the executed batch `orcid-works-anchor-2026-11-06-b1` recorded: the one work group that names one of the 29 anchor DOIs, with its one work summary. Titles, names, URLs, client IDs, display indexes and put-code values are replaced by `REDACTED-v1:` tokens or ordinals, timestamps are truncated to UTC midnight, the month and day are dropped, and the raw holder iD is kept (K-3c (a)). sha256 `5613beff2dc6c2b265f86b87ac9cf1795f73f7bdfd20e084de674ce77074219a` |
| `orcid-works-anchor-2026-11-06-b1.projection.sidecar.json` | The projection tool's sidecar, byte for byte: the rule version, the order and cohort pins, the anchor-list digest, the reserved prefix, the token prefix, the other-iD sentinel (its value is in the manifest's projection block), and for record 01 the holder iD, the private body's sha256, the UTC retrieval date and the kept, non-anchor and dropped-key counts. sha256 `eea61650ef65df8d3c5d3e57a5dae8ea86578784735051ae9eaad561816fc1d6` |

Made by `datasets/scripts/project_orcid_anchor.py` (sha256 `6d8d0e64fbdd14a7dc62ff8fa75bae70164964742cb2d2993cd5a03bb8d1e308`), run once to produce the fixture into a git-ignored staging directory under work order 4K-POST-DSE-8, plus one verification replay under the changed tool (sha256 `fb45a4f464fe846d7a2e92d14f02272145c4d4440494191c1aadbe6b991e426f`) with byte-identical output (human order `docs/agent-runs/phase-04/phase-4k/15-order-post-run.txt`), verified against the retention rules of the order and against `orcid-work-claim-v1`, then copied here unchanged. What it is: a provider-stated listing of one work summary in one holder's public works list. What it is not: **not an identity, authorship or match decision**, not linkage yield, not representative, not DBLP-derived, not the normalized claims (those are J02's output on this fixture; J02 now exists, work order 4K-J02-HE-1, and the normalized claims are not tracked yet). The record's three non-anchor groups appear only as the sidecar count. Records 02 to 12 have no projection: record 02 stopped the batch on the per-body cap, and records 03 to 12 were skipped after the stop. They stay unresolved. The private body was held in the batch directory in the ignored cache, which the human deleted before the retention cutoff, together with the listed private review copy (work order 4K-RET-DSE-11, human order `docs/agent-runs/phase-04/phase-4k/20-order-retention-close-and-j03-j04.txt` item 1; the human's run of `docs/agent-runs/phase-04/phase-4k/gates/retention-close/delete-b1-private.sh` on 2026-11-08 UTC, receipt `docs/agent-runs/phase-04/phase-4k/gates/retention-close/deletion-apply-1.txt`). Attribution (human order `docs/agent-runs/phase-04/phase-4k/17-order-j02-and-d1.txt`): "Source: ORCID public works summary. The project retained this minimized projection under the owner’s recorded DEC-3 and K-3c(a) decisions. See the project’s scoped terms assessment." Terms basis (the scoped terms assessment): `datasets/LICENSES.md`, section "ORCID works anchor batch (Phase 4K)".

Any further real sample needs a human decision and its own `real_samples` entry. See `datasets/schemas/manifest-schema.md`.
