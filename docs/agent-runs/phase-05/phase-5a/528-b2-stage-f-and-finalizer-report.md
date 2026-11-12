# Record 528: b2 Stage F and finalizer — tracked report (human order 521 §2-§3)

Orchestrator (executor), 2026-11-11. IDs, hashes, counts, stratum keys and digests only; no record content or response text.

## Stage F (run once)
`python3 -I -B datasets/scripts/capture_openalex_venue_year.py --stage-f --execute --batch-id openalex-venue-year-2026-11-11-b2 --confirmation docs/agent-runs/phase-05/phase-5a/522-b2-pin-confirmation.json` — started 2026-11-11T05:35:20Z, ended 05:36:32Z. Pre-run checks: record 527.
- **Exit 0.** Capture summary `{"cumulative_body_bytes": 34583852, "get_attempts": 67, "stage": "F", "stopped_by": null}`; stderr empty. No stop (`stopped_by` null, `stop_diagnostics` null).
- 67 list GETs (plan 67; bound 90), all HTTP 200; 0 single GETs (bound 10; `truncated_byline_refetches` 0); 34,583,852 body bytes (bound 56 MiB); largest body 868,265 bytes (bound 4 MiB); **5,382 distinct records** (= the plan's expected records; bound 9,000).
- Plan sha256 `c4ccc603fe37309e4fd9378a3509f632c4edf2880716805976d7d1ad0be0a50a` (= confirmation 522); pinned source S4210231368 only; 30 strata; membership sha256 `414fcef6ea228c40a886d59abf813ae4d9015da810aa14112e4b9fb2f30944f1`.
- Files (git-ignored `datasets/cache/openalex/openalex-venue-year-2026-11-11-b2/stage-f/`): stage-f-summary.json `e84361a0fa15d2bd46738455b4d0ed6e4623b684fffc7ffeef111e275a2a5c1e`, requests.jsonl `c86ca1074b20af40beddb4dd49d0ea0dd42aca4c6724e03460b40772e69281dd`, attempt-started.json `413de5a6168ad5a1e8dc2af67c92bdd285c87bb9eb89e57e1b5eabf473ddde14`, 67 bodies.

## Credits (D12 BD-2; per UTC day; billed vs accounted)
- b2, UTC day 2026-11-11: Stage R accounted 22 / header-stated 22 (record 520); Stage F accounted 67 / header-stated 67 (every answer stated its credits, source "header"). **Batch total 89 of the 112 ceiling.**
- Observed headroom (X-RateLimit-Remaining): 978 after Stage R; 977 after Stage F's first request; 911 after its last — the day's observed usage 89 of the 1,000 allowance.
- b1, UTC day 2026-11-09 (unchanged): header-stated (billed) 10, capture-accounted 0.

## Finalizer (offline, authorized by 521 §3)
`python3 -I -B datasets/scripts/finalize_openalex_venue_year.py --finalize --batch-id openalex-venue-year-2026-11-11-b2` (finalizer 8041ff20…) — exit 0; outputs CREATED (batch record, minimized records, provenance sidecar), written privately into the batch directory.
- batch-record.json `5ed07eef8d40901289e8152b48647e2c584f663768d785e027203952ea5d92f6` (schema openalex-venue-year-batch-record-v1; normalizer openalex-venue-year-minimize-v1; policy openalex-venue-year-v1).
- `openalex-venue-year-2026-11-11-b2.minimized.jsonl` `e510bfc4a7a7c2c6205004a31eb308de1f7f0821251ebd78d4a7ae61e1deaf0d` (32,761,464 bytes; 5,382 lines; 5,382 distinct work IDs; 30 publication years 1973-2025).
- `openalex-venue-year-2026-11-11-b2.provenance.jsonl` `cfa0cdb7fb66eebaf8a1d53473c8e0b2b427118690b57f12f48214ff603edd4b` (6,148,027 bytes; 5,382 lines).
- **Verification (orchestrator, observed):** each file's sha256 and byte count equals the batch record; line counts equal; line-by-line the record `id` equals the sidecar `workId` for 5,382 of 5,382; every sidecar line is Stage F with no byline refetch; the batch record states `publication.state` PUBLISHED, Stage F stopped 0 / `stopped_by` null, 67 attempted and accepted, Stage R 4/4 and report b17cc6b1…, stratum list d777ed72…. Publication conditions met: Stage F completed with no stop and no truncated byline left unrefetched.

## Next (human order 521 §3)
Register the authorized private outputs and provenance (dataset-engineer); then J01 on the authorized private 100-record REAL_RESERIALIZED DBLP export and the OpenAlex J02–J06 chain on these records under the compatible accepted policies (hadoop-engineer), fresh run directories, existing evidence preserved; no AWS.
