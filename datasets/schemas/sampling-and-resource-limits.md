# Proposed sampling and resource limits

**Everything here is a proposal, for a later work order, and nothing is authorized.** Phase 3B authorizes zero network requests and zero payload bytes. Only the T0 bounds are in force, as project bounds for this stage rather than instructor requirements.

Sources: `docs/agent-runs/phase-03/phase-3a/03-dataset-engineer-report.md`, `05-orchestrator-report.md`, and `07-addendum.md`.

Later work orders authorized two bounded real tracked samples that this proposal did not anticipate, each under its own work order and registered in the manifest `real_samples`: the 10-record DBLP subset (Phase 3G, under the 20-record and 64 KiB ceiling) and, in Phase 3H section 7, minimized live-API samples of at most 5 records and 128 KiB per provider (5 OpenAlex records and 1 Crossref record exist). The T1 row below stays a proposal.

## Proposed tiers

| Tier | Location | DBLP works | OpenAlex | Crossref | ORCID | Output cap | Kind |
|---|---|---|---|---|---|---|---|
| T0 | Repository | At most 20 | At most 20 | At most 20 | At most 20 | 64 KiB per file | Synthetic |
| T1 | Repository, if a human approves | At most 200 | At most 200 projected | At most 200, no abstracts | 0 | 2.5 MiB total | Real |
| T2 | S3 or ignored local path | 5,000 | See below | At most 5,000 requests | At most 1,000 iDs | 50 MiB | Real |
| T3 | S3 | At least 100,000 | See below | At most 100,000 requests | At most 25,000 reads/day | 5 GiB | Real |
| T4 | S3 | Full 2026-10-03 snapshot | In-place Parquet, human-set budget | Only if needed | Only if approved | Human bound | Real |

The T1 ORCID value of 0 concerns repository redistribution only. Real ORCID records still enter the pipeline in private tiers (addendum C3).

OpenAlex T2 and T3 are unsettled. Report 03 uses at most 50 and at most 1,000 list calls. Report 05 uses at most 5,000 records and matching DOIs. Correction C13 refines the list-call route: the $0.10/day keyless budget is inferred, single GETs are listed as free, and the API excludes XPAC works by default.

## Proposed selection rules

- T1 and T2: eligible `article` and `inproceedings` records. Rank by `sha256("scholarchain-sample-v1|2026-10-03|" + dblpKey)` ascending within year strata, take the first N, and keep complete bylines.
- T3: whole publication years, working backward from the latest complete year until the count reaches 100,000.
- T4: all eligible records.

## Spec minimums

The spec's recommended minimums are 100,000 DBLP works in the integrated run and 1,000,000 graph edges in the scale experiment. A smaller final scale needs instructor approval.

The total DBLP record count is UNVERIFIED, so neither minimum is known to be met. Measure distinct unordered pairs after download.

## Proposed DBLP resource limits

These are from addendum section 3, and they depend on decision 2, which was not made.

| Quantity | Limit |
|---|---|
| Network bytes | Exactly 1,107,081,001 for the dump, plus the MD5 sidecar and 13,134 for the DTD. Superseded by the first-execution profile below |
| Abort conditions | Content-Length or ETag mismatch, MD5 mismatch, any redirect to an unlisted host |
| Retained compressed cache | One copy, outside version control |
| Decompressed disk | 0 by default, stream only. If materialized, abort above 10 GiB. True size is UNVERIFIED |
| Sample output | Repository at most 2.5 MiB, private at most 50 MiB |
| Memory | Streaming parser, 1 GiB cap, no DOM |
| Requests | No API calls and no mirror fallback |
| Parser safety | Local DTD only, no external entity fetching |

## Proposed rules for any future fetch

Every tier needs a hard source-side limit: maximum calls, stop on any size mismatch with the pinned value, and abort on a changed ETag.

A future order authorizes execution. The planner in this stage refuses execution. Downloader code for the DBLP local route exists (`acquire_dblp.py`), and it refuses before any network use until the route is READY and a human execution work-order record exists. Code present is not authorization. The stage records the one bounded limited authorization (8 requests and 1,107,094,320 body bytes for the single DBLP acquisition). That authorization was used by run `dblp-run-f3c69bf9d717179dd8ab1cbe0b1b634f` and is CONSUMED: the stage values are now historical ceilings, not reusable permission, and a further transfer needs a new human work order.

## Proposed DBLP first-execution profile (local cache)

**PROPOSED, not authorization.** Stage limits stay at zero network requests and zero payload bytes. The object facts come from HUMAN-SUPPLIED CURSOR ADVISORY OBSERVATIONS. Claude did not verify them and made no network request. They are expectations to check at acquisition. The machine-readable form is `proposed_first_execution_profile` on the DBLP `bulk_extract` route in `datasets/dataset-manifest.yaml`.

| Quantity | Proposed bound |
|---|---|
| Release | DOI `10.4230/dblp.xml.2026-10-03` |
| Host and scheme | `drops.dagstuhl.de` only, HTTPS |
| Fixed objects | Four: gzip, gzip `.md5`, versioned DTD `dblp-2023-06-28.dtd` (13134 bytes), DTD `.md5` |
| Requests | At most 4 HEAD and 4 GET, redirects counted. No automatic retries and no resume |
| HTTP response-body cap | 1107094320 bytes of application-level HTTP body returned by read calls. Not TCP or TLS wire traffic, headers, or transport overhead. Each read asks for at most the remaining allowance, and no read follows exhaustion. See the boundary rule in `manifest-schema.md` |
| Disk | One gzip `.part` allocation, renamed without duplicating the file. No decompressed XML materialization |
| Local cache | `datasets/cache/dblp/2026-10-03/`. Retain the compressed dump, the matching DTD, and the integrity sidecars |
| Real samples | Proposed: ignored cache only, at most 200 records and 2.5 MiB. Superseded for the two bounded tracked real samples described at the top of this note, which were authorized by their own work orders |
| Memory | Streaming bound proposed at 1 GiB |
| Sampler | Exact quotas and selection semantics must be specified before a sampler is implemented |

Observed size and local SHA-256 were `PENDING_ACQUISITION` before the acquisition. They are results of an acquisition, not prerequisites for starting one. For DBLP they are now `OBSERVED_LOCALLY` and `COMPUTED_LOCALLY` for the gzip (Phase 3E closure), and they stay `PENDING_ACQUISITION` for the other three sources. Cloud acquisition keeps the S3 prefix and its bucket and Region prerequisites. Personal-data and license questions stay open for local data.

The versioned DTD URL and both `.md5` sidecar URLs here are HUMAN-SUPPLIED CURSOR ADVISORY values. The earlier live DTD URL (`https://dblp.org/xml/dblp.dtd`) stays recorded as a Phase 3A inherited observation, and no observation shows its bytes equal the versioned DROPS DTD.

Proposed order, for a later work order to accept: HEAD the two sidecars, then GET the two sidecars and compare, then HEAD the gzip and DTD and compare size and ETag, then GET the DTD, then GET the gzip. Every step stays inside the request counts above.
