# Observed validation of the retained dataset samples

The manifest (`dataset-manifest.yaml`) keeps every bulk-file validation command at `NOT_YET_RUN` (the sample-only run below is recorded in the manifest as `OBSERVED_SAMPLE_ONLY`, with `observed_in` pointing here), because no bulk dump
is retained in the submission and the manifest validator requires that status for a pending artifact. This file records
what was actually run on what is retained.

Command, run from the repository root on 2026-11-27 (no network, read-only):

```
python3 -I datasets/scripts/verify_retained_samples.py
```

Observed output (exit code 0):

| Check | File | Result |
|---|---|---|
| dblp-real sample | `datasets/samples/dblp-real/dblp-real-sample.xml` | OK, SHA-256 `93917f5d48e8355e...` equals the value in its `.meta.json` |
| orcid-csv lookup | `datasets/samples/orcid-csv/orcid-csv-lookup.csv` | OK, `f760836f14346761...` |
| crossref cohort provenance | `datasets/samples/crossref-doi-cohort/...-b1.provenance.jsonl` | OK, `0d931f369655eeb4...` |
| crossref cohort part 01 | `datasets/samples/crossref-doi-cohort/...-b1.part-01.jsonl` | OK, `0835aa5058077e2e...` |
| api-pilot openalex sample | `datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl` | OK, `e42f707710333f3a...` |
| api-pilot crossref sample | `datasets/samples/api-pilot/crossref/crossref-works.minimized.jsonl` | OK, `af7386386ede90b8...` |

`checked 6, mismatches 0`.

## What is not validated here
- The DBLP dump `dblp-2026-10-03.xml.gz`, the OpenAlex manifest copy and any full ORCID or Crossref file are not part of this repository, so their
  `gzip -t`, `md5sum -c` and `sha256sum -c` commands were not run for this submission and stay `NOT_YET_RUN` in the manifest.
- The retrieval scripts refuse to run again for a consumed acquisition order (no overwrite). That is a refusal, not a verify-and-skip mode,
  and there is no full-corpus mode; every script keeps hard request and byte ceilings.

## Dataset unit tests (observed 2026-11-27)
`python3 -B -m unittest discover -s datasets/tests` ran 1781 tests in 909 s: 1776 passed, 5 failed. One failure was the script inventory,
fixed by listing `verify_retained_samples.py` (that test now passes). The other four fail identically on the earlier submission tree, so they
are not caused by this change and are **not fixed**: `test_the_report_is_byte_equal_to_the_4g_start_baseline`,
`test_record_358_a_guarded_child_trusts_the_git_variables_it_inherited`, `test_without_the_new_entry_the_report_equals_the_reviewed_r2_baseline`
and `test_manifest_stale_wording_is_narrowed_without_marking_a_bulk_snapshot_acquired` (baseline comparisons of the manifest report and one wording check).
