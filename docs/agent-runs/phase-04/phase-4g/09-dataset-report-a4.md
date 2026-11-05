# 4G-A4: dataset-engineer report (summary, recorded by the orchestrator) and one ruling

**Order:** `08` (A4 section). **Status:** COMPLETE.
- The approved script `28b848f1…` and transport `6feee7b0…` are **unchanged** (re-checked by the orchestrator).
- There was no network. Cache reads were limited to this batch's directory.

## `--finalize` (offline)

**exit 0**, stderr empty, output in `gates/a4/finalize.out.txt`.
- run COMPLETE, stop reason NONE;
- 33 attempts, 35,567 body bytes counted;
- the batch record PRESENT and matching the log.

**Accounting:**

| Category | Count |
|---|---|
| RECORD_KEPT | 28 |
| NO_MATCH | 5 |
| RECORD_OVER_PART_CAP | 0 |
| TRACKED_CAP_EXCLUDED | 0 |
| NOT_FOUND | 0 |
| STOPPED | 0 |
| Skipped | 0 |
| **Total** | **33** |

The 5 NO_MATCH DOIs are `10.3217/4pk9w-pc814` and the four `10.5281/zenodo.*` DOIs.

## Tracked files (the orchestrator re-checked the sizes)

| File | Bytes | SHA-256 |
|---|---|---|
| `datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl` (28 records) | 29,311 | `0835aa5058077e2ebfcfbf87b3a10bb7f21973e2f5c84935a4f98d8cfd4b28ea` |
| `…meta.json` | 7,023 | `1af57d810542685235bf1ec0805e5c23cb2193754ceda439fa20d5e2a1f0a132` |
| `…provenance.jsonl` (33 lines) | 10,082 | `0d931f369655eeb403471f899442bd378cef6761e1928ad48691cf4ae0b4ef2f` |

- Records: 29,311 of the 114,688 B budget.
- Sidecar: 17,105 of the 49,152 B budget.
- Total tracked: 46,416 B.
- Every file is at most 65,536 B.

## Registration

- **`dataset-manifest.yaml`** (`99feb474…`): the batch is EXECUTED, CONSUMED and COMPLETE, with the batch record, requests and marker hashes. A new `real_samples` entry, `crossref-doi-cohort-2026-11-04-b1-part-01`, records H-CR-5 redistribution as DECIDED. **No readiness flag changed.**
- **`schemas/crossref.md`** (`17c46b5a…`): an observed section.
- **`LICENSES.md`** (`40cb0223…`): a Crossref note with the H-CR-5 attribution.
- **Test updates** for the new tracked state, with no assertion weakened:
  - the fixtures return to an in-memory ISSUED state for fake runs;
  - a new test proves that `--execute` on a copy of the tracked manifest refuses before creating anything;
  - the registered-sample lists gain the new sample, as in 4F.

## Field presence

The counts are **identical** over all 28 matching responses and the 28 kept records, because every match was kept and no item had a key outside the select list.

| Field or feature | Count |
|---|---|
| DOI, title, type, created, deposited, indexed, issued, member, prefix, publisher, is-referenced-by-count | 28 each |
| published-print / published-online | 26 / 6 |
| container-title present / absent or blank / more than one member | 22 / 6 / 5 |
| title with more than one member / absent | 0 / 0 |
| ISBN present / more than one value | 20 / 18 |
| ISSN present / more than one value | 9 / 7 |
| issued with an integer year | 27 (one record has `[[null]]`) |
| records with authors / authors in total | 16 / 47 |
| authors with given / family / organization name | 41 / 47 / 0 |
| authors with sequence first / additional / missing | 15 / 32 / 0 |
| authors with a non-ASCII name | 4 |
| authors with ORCID, all in the https form / with authenticated-orcid | 2 / 2 |
| authors with an affiliation / affiliation entries / entries with a name / entries with a ROR id | 22 / 22 / 22 / **0** |

**Other observations:**
- types: book-chapter 12, book 6, proceedings-article 6, reference-book 3, journal-article 1;
- every returned DOI equals the requested lowercase DOI;
- every response carried x-rate-limit-limit 1, interval 1s, concurrency 1, and pool `public-array`;
- every response was chunked, with no Content-Length.

**Not requested:** subject, reference, funder, license, abstract, link.

## Gates (`gates/a4/`; the orchestrator re-read them)

| Gate | Result |
|---|---|
| Dataset suite | **exit 0**, "Ran 1191 tests … OK" |
| Validator | **exit 3**, structural PASS. The whole output is **byte-identical** to `gates/g0-start`, so readiness is unchanged |
| Hash bracket | 494 paths, identical, snapshot `0173e729…4cb1` |
| `--plan` | exit 0 |

## Ruling on `--plan` (orchestrator)

- The A4 order (`08`) said `--plan` "must now refuse or report the batch as consumed, as designed". **That was an orchestrator error.** By the A1 design, which A2 approved, `--plan` reads no cache and does not inspect the manifest batch state.
- It now prints "Consumed state: not inspected by --plan … --execute refuses if the batch directory or marker exists".
- **A second execution is blocked twice by `--execute`:**
  - the manifest gate: the batch is EXECUTED, so not ISSUED, and the gate refuses. This is tested on a copy of the tracked manifest;
  - the cache gate: the batch directory and the marker exist.
- Changing `--plan` would void the hash-bound A2 APPROVE. **No change is made.** The criterion is withdrawn.

## Limitations

- The 2 ORCID strings in the new sample are not yet in `schemas/orcid-sample-inventory.md`, which covers the api-pilot only. This is stated in `crossref.md` and `LICENSES.md`.
- Byte accounting is at the application level only (A2 F7).
