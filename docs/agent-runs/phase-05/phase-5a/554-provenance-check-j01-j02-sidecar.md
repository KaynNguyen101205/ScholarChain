# Record 554: provenance check of the J01/J02 input manifests and the OpenAlex provenance sidecar (human order 551)

Orchestrator, read-only. Tool `551-tools/provenance_check.py` (sha256 56da6505…), output `551-tools/provenance-check.out.txt` (0b5ffb7d…): **52 checks, 0 failed, exit 0. No mismatch.** It prints only hashes, counts and booleans.

"Recorded inputs" means the tracked `datasets/dataset-manifest.yaml` entries (`private_derived_artifacts` `dblp-prefix-sample-v2-reserialized-100`; `api_capture_batches` `openalex-venue-year-2026-11-11-b2`, `execution.stage_f.publication`), the batch's `batch-record.json`, and the values in records 536/549/550.

## J01 `run-5ab20000000000000000000000000d01` run-manifest (sha256 230e0638…)

The manifest matches the dataset-manifest entry:
- inputPath (absolute form of the entry path)
- inputSha256 f0e835bb…, which the current file also has
- inputBytes 37,944, which the current file size also has
- framedRecords 100 = entry records
- evidenceClass REAL_RESERIALIZED
- snapshot 2026-10-03, matching the entry's `2026-10-03-policy-v2` directory
- policyVersion dblp-slice-v2
- oversize 0 and entities 0

The entry's meta (d9ea9cfc…), derived_from sample (1acdb271…) and sampling policy (cd32f0fe…) hashes all equal their files.

## J02 `run-5ab20000000000000000000000000d02` source-run-manifest (sha256 04a2bde1…)

The manifest matches `publication.minimized`:
- inputPath
- inputSha256 e510bfc4…, which the current file also has
- inputBytes 32,761,464, equal to streamBytes and to the file size
- framedRecords 5,382, equal to the entry lines, the file lines and `distinct_records`
- snapshot = the entry `order_id` `openalex-venue-year-2026-11-11`
- source OPENALEX, evidenceClass REAL_API_SAMPLE, policy openalex-slice-v1
- the file ends in LF and has no empty line

Both manifests:
- record baseCommit f4771b29… (HEAD).
- carry the identical tree statement. It cites both entry ids, the hash prefixes f0e835bb, e510bfc4 and cfa0cdb7, and code diff 6368682059ed82bf… (record 536).

## Batch record and entry

- `batch-record.json`: sha256 5ed07eef… = entry.
- Its minimized and provenance sha256 and bytes, `distinct_records` 5,382 and `membership_sha256` 414fcef6… all equal the entry. Publication PUBLISHED; normalizer `openalex-venue-year-minimize-v1`.
- The entry's `input` names the J01 export (id and sha256 equal).
- Sampling policy file sha256 1c010d5c… = entry.
- `stage-f/requests.jsonl` sha256 = the batch record value.

## OpenAlex provenance sidecar

- **Whole file:** sha256 cfa0cdb7… equals the entry, the batch record and the run-01 recorded value. Bytes 6,148,027 equal the entry. Lines 5,382 equal the entry and the minimized file. It ends in LF with no empty line.
- **Per line, all 5,382 lines, 0 mismatches:**
  - the key set is exactly the 19 policy `provenance_fields`, in the canonical sorted key order the capture writes;
  - `workId` equals the bare `W…` of the minimized record on the same line;
  - `captureBatchId` equals the entry id;
  - `normalizerVersion` equals the entry;
  - `stage` F, `httpStatus` 200, `bylineRefetch` null;
  - `rawBodySha256` is the hash of a retained Stage F body, and `rawBodyByteLength` equals that body's size.
- **Bodies:** the 67 distinct body hashes are exactly the 67 logged Stage F requests and the 67 retained bodies.
- **Script and transport:** one distinct `scriptSha256` (45574846…) and one `transportSha256` (3bb69d0b…), each equal to the values in `stage-f/attempt-started.json`.
- **Membership:** the minimized IDs are distinct and in ascending numeric order. Their digest (sorted, LF-terminated) equals the entry `membership_sha256` 414fcef6….

## Notes

- **Remaining limit.** The run manifests are still not bound by any completion hash; that is a design property of the v1 protocols. This record fixes their current sha256 (above). Those values equal what the run-03 recheck observed before the candidate run (`run-03/recheck.txt`), and the file mtimes are the run-01 start (2026-11-11T06:49Z).
- **Scripts (checked separately, orchestrator-observed):** the current `datasets/scripts/capture_openalex_venue_year.py` hashes to 45574846… and `openalex_venue_year_transport.py` to 3bb69d0b…. Both equal the attempt-start values. The only uncommitted file in `datasets/scripts/` is `validate_manifest.py`.
- **Not checked here:** the Stage R files, beyond what the batch record covers.
- **Status.** With records 545/550 (completion, outcome and job hashes bound by the builder) and this record, the package's inputs are provenance-verified end to end, within the limits above.
