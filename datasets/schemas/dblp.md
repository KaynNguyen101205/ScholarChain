# DBLP schema notes

Source facts are inherited from Phase 3A, observed 2026-11-01, and were not re-checked in 3B. Evidence: `docs/agent-runs/phase-03/phase-3a/03-dataset-engineer-report.md`, corrected by `07-addendum.md` section 1.

## Source facts

- Format is XML in one gzip file, plus a DTD, version 2023-06-28.
- Fields include `author|editor|title|booktitle|pages|year|...|ee|...|crossref|stream|rel`.
- `<author>` has an optional `orcid` attribute.
- There is no `doi` element. The spec's `doi` linkage key must be derived from `<ee>` URLs, and the DTD allows multiple `<ee>` elements.
- The DTD uses `(%field;)*`, so no field is mandatory.
- `key` is `CDATA #REQUIRED` on `person`. Publication attribute details should be confirmed on implementation.
- Titles are mixed content in the DTD.
- `rel` links preprints to published versions.
- The DTD defines character entities, so it must accompany parsing.
- The 2009 manual says keys "are not changed if we correct misspelled author names or year information". That statement is dated.
- Official bounded XML routes exist, and they differ from the dump. Per-record XML "does not refer to an DTD" and uses numeric entities only.

## Linkage fields

DBLP key, `ee`-derived DOI, `author` order, `author` `orcid` attribute, `title`, `year`, and venue.

An `orcid` attribute is DBLP's assertion. It is not ORCID evidence.

## Proposed normalized contract

Nothing here is frozen. Record definitions belong to `domain-engineer`, and match policy belongs to `entity-resolution-engineer`.

- Bulk records carry the fields in `api-capture.md`, with `recordLocator` set to the DBLP key.
- Year, DOI, ORCID, title, and venue stay optional.
- One chosen DOI stays separate from a list of all DOIs.

## Open schema questions

| Question | Next step |
|---|---|
| Rule for deriving a DOI from `ee` | Inspect real `ee` values after an approved download |
| Which elements supply venue | Confirm from the full DTD |
| Homonym-suffix format | Read `dblpxml.pdf` and a real sample |
| Publication attribute details | Confirm on implementation |
| `rel` shape and attributes | Confirm from the DTD and a real sample |
| How title markup becomes text | `domain-engineer` defines it |
| Exact JDK 17 entity expansion property | `hadoop-engineer` confirms it |
| Total record count and DOI coverage | Measure after an approved download |
| Split behaviour of the gzip input | Unverified, and `hadoop-engineer` confirms it |

## Local acquisition note (Phase 3C preparation)

The planned DBLP destination is the ignored local cache `datasets/cache/dblp/2026-10-03/`, with the compressed dump, the versioned DTD, and integrity sidecars. Object sizes and checksums for the first-execution profile come from HUMAN-SUPPLIED CURSOR ADVISORY OBSERVATIONS and are unverified by Claude. The JDK 17 entity-expansion property is deferred to the later Hadoop parser work and is not a retrieval prerequisite. See `sampling-and-resource-limits.md`.

Closure note: the versioned DTD and its sidecar were downloaded in the Phase 3E run and are recorded in the manifest as locally acquired artifacts (`dblp-dtd-2023-06-28`, `dblp-dtd-md5-sidecar`). Their bytes were not parsed here, so the DTD content is still not verified against the data. The DTD is the 2023-06-28 version and keeps that label.

The planned DTD route is the versioned DROPS file `dblp-2023-06-28.dtd` and its `.md5` sidecar. Each URL has one HTTP HEAD observation recorded in the manifest as `OBSERVED_HTTP_METADATA` (2026-11-02, headers only): the DTD answered 200 with Content-Length 13134, equal to the pinned expected size, and the sidecar answered 200 `text/plain` with no Content-Length and no ETag. A HEAD response carries no body, so it verifies no body content, length of the sidecar, or checksum. The DTD ETag equals the ETag recorded for the live `dblp.dtd`, which does not show the two bodies are identical. The advisory sizes and MD5 values stay expectations that the downloader compares against received bytes. The live `https://dblp.org/xml/dblp.dtd` URL remains an inherited Phase 3A observation and is not the retrieval target. The bounded downloader is `datasets/scripts/acquire_dblp.py`. Its code is present, the route computes READY after the Phase 3E supplement, and execution still needs an official code-reviewer APPROVE and an explicit `--execute` command.

## Phase 4F raw-evidence tooling (step 1a: written and tested, not executed)

Five scripts, all plan-only by default, implement H1 of `docs/agent-runs/phase-04/next-slice-4f/08-decisions-and-summary.md` section 1 (approved by `docs/agent-runs/phase-04/phase-4f/00-order.txt`). Policies: `sampling-policy/dblp-dtd-declarations-v1.json` and `sampling-policy/dblp-raw-shape-pass-v1.json`.

| Script | Reads (in step 1b) | Writes |
|---|---|---|
| `derive_dblp_declarations.py` | the held DTD, after its size and SHA-256 check | the tracked general-character-entity declarations file under `samples/dblp-raw/` |
| `scan_dblp_raw_shapes.py` | the held dump, after its size and SHA-256 check, streamed once | counts, the raw-shape bundle and the type-quota extract under `cache/derived/` (untracked), all or nothing |
| `recut_dblp_extract.py` | the extract only | a J01 input of the first k records per selected type (k chosen at step 2) |
| `export_dblp_raw_subset.py` | the bundle only | the tracked verbatim subset under `samples/dblp-raw/` |
| `report_dblp_raw_evidence.py` | derived and tracked files only | nothing (prints the authored-article-with-journal counts and the sampled `data` records) |

Nothing here is a measurement. Until step 1b runs, the open schema questions above stay open, and every count, shape and record in the eventual outputs is labelled first-in-stream-order and NOT representative, with corpus counts PARTIAL unless EOF is reached.
