# Record 520: b2 Stage R — tracked report (record 513 item (7); human order 502 §3)

Orchestrator (executor), 2026-11-11. Stage R ran **once**, under the issued order and record 513, with the reviewed CLI from the repository root:
`python3 -I -B datasets/scripts/capture_openalex_venue_year.py --stage-r --execute --batch-id openalex-venue-year-2026-11-11-b2`
Started 2026-11-11T04:13:50Z, ended 04:13:55Z. Pre-run checks: record 519. This report holds only OpenAlex IDs, policy search patterns, request URLs, hashes, counts, stratum keys and digests; no display name or other response text.

## Result
- Batch `openalex-venue-year-2026-11-11-b2`; policy `openalex-venue-year-v1`.
- **Exit code 0.** Capture summary: `{"cumulative_body_bytes": 249191, "get_attempts": 4, "stage": "R", "stopped_by": null}`; stderr empty.
- Stop: none (`stopped_by` null, `stop_diagnostics` null). 4 GET attempts of at most 6; 249,191 body bytes of at most 8 MiB (largest body 213,743 bytes, under 4 MiB).
- **stage-r-report.json sha256 `b17cc6b1ea4d4650b5c05b216e2351bef6bd71eca380d6b85a1574f0b4f94bf5`**; requests.jsonl `9c0f5c74c4e4739db0b74bb8404dad7d46e8d3b6a2ebb6365de266d75de8b4bb`; attempt-started.json `a3277f86006095deea298d93a3ef136e6f0e64a34e6ce0f4747ad7f9547f0362`; bodies 001 `1b0174f6…`, 002 `1db3fccc…`, 003 `77723a1b…`, 004 `fc05e770…` (all in the git-ignored `datasets/cache/openalex/openalex-venue-year-2026-11-11-b2/stage-r/`).
- Source searches: R1 meta.count 9, results 9, complete; R2 meta.count 1, results 1, complete. `source_search_complete` true.

## Candidates (source ID and matched pattern only)
| Source ID | Matched pattern |
|---|---|
| S4210231368 (prior candidate) | design automation conference |
| S4306418357 | design automation conference |
| S4363608971 | design automation conference |
| S7407106367 | design automation conference |

## Counts by source and year (corpus=core, R3)
- S4210231368: 1973:33, 1974:45, 1975:51, 1977:76, 1978:81, 1979:103, 1981:153, 1982:217, 1983:158, 1984:147, 1987:131, 1988:31, 1992:29, 1997:150, 1999:191, 2000:168, 2005:323, 2007:325, 2010:244, 2013:185, 2014:233, 2015:206, 2018:240, 2019:246, 2020:269, 2021:250, 2022:245, 2023:326, 2024:370, 2025:457 (total 5,683)
- S4306418357: 1992:6 (total 6)
- S4363608971: 1992:1 (total 1)
- S7407106367: 1987:112, 1992:93 (total 205)
- For information only, corpus=all (R4): identical except S4210231368 1997:151 and 2025:458 (total 5,685).

## Planned Stage F strata (stratum keys and page counts; not authorized)
30 strata (stratum-list sha256 `d777ed72d819c443c18f0789c8b55efc1fc5fef0f7470c09e91a7c1b7a662374`); year:mode:count:pages —
1973:all:33:1, 1974:all:45:1, 1975:all:51:1, 1977:all:76:1, 1978:all:81:1, 1979:all:103:2, 1981:all:153:2, 1982:all:217:3, 1983:all:158:2, 1984:all:147:2, 1987:all:243:3, 1988:all:31:1, 1992:all:129:2, 1997:all:150:2, 1999:all:191:2, 2000:all:168:2, 2005:sample:323:3, 2007:sample:325:3, 2010:all:244:3, 2013:all:185:2, 2014:all:233:3, 2015:all:206:3, 2018:all:240:3, 2019:all:246:3, 2020:all:269:3, 2021:all:250:3, 2022:all:245:3, 2023:sample:326:3, 2024:sample:370:3, 2025:sample:457:3.
Plan totals: pinned source IDs S4210231368, S4306418357, S4363608971, S7407106367; 69 list GETs; 69 planned credits; 5,594 expected records. Stage R 22 + Stage F 69 = 91 ≤ the 112 batch cap.

## Credits (D12 BD-2; per UTC day; billed vs accounted kept separate)
- b2, UTC day 2026-11-11: **capture-accounted 22, header-stated 22** (all four answers stated their credits; source "header"). Per request: R1 10, R2 10, R3 1, R4 1. X-RateLimit-Remaining after each: 990, 980, 979, 978 — so the day's known usage before b2 was 0 (1,000 − 990 = R1's 10).
- b1, UTC day 2026-11-09 (unchanged, record 206/218): header-stated (billed) 10, capture-accounted 0.

## Request log (no response text)
| seq | name | HTTP | outcome | body bytes | body sha256 | credits (header) | spent total | retrieved_at |
|---|---|---|---|---|---|---|---|---|
| 1 | R1 | 200 | HTTP_200 | 213,743 | 1b0174f651bf4049… | 10 | 10 | 2026-11-11T04:13:51Z |
| 2 | R2 | 200 | HTTP_200 | 22,831 | 1db3fccc7ed05184… | 10 | 20 | 2026-11-11T04:13:52Z |
| 3 | R3 | 200 | HTTP_200 | 6,281 | 77723a1b0df4840e… | 1 | 21 | 2026-11-11T04:13:53Z |
| 4 | R4 | 200 | HTTP_200 | 6,336 | fc05e7704223b8fa… | 1 | 22 | 2026-11-11T04:13:54Z |
URLs: R1 `https://api.openalex.org/sources?search=design%20automation%20conference&per_page=50`; R2 `https://api.openalex.org/sources?search=design%20automation%20workshop&per_page=50`; R3/R4 `https://api.openalex.org/works?filter=primary_location.source.id:S4210231368|S4306418357|S4363608971|S7407106367,publication_year:<the 30 years>&group_by=primary_location.source.id,publication_year&per_page=100&corpus=core` (R4 `corpus=all`).

## State after the run (human order 502 §2 close-out)
- Validator: STRUCTURAL VALIDITY PASS, exit 3; b1 NOT_EXECUTABLE (EXECUTED, CONSUMED); b2 ISSUED (stage_r NO_VALIDATOR_BLOCKER — the validator does not read the cache; stage_f NOT_EXECUTABLE, PIN_NOT_CONFIRMED). Manifest d47f5049… and issued order 0036c648… unchanged by the run.
- Per the ruling: b2 stays ISSUED; the stage directory and this report are the execution evidence; a second Stage R is refused by the capture because the stage directory holds files (not re-run to show it); no started-stage file is deleted (retention until 2026-11-26; deletion is a separate approved action). A later reviewed close-out must record "completed Stage R awaiting Stage F" distinctly from a failed terminal batch.
- Expected test consequence: `test_openalex_venue_year_b2.py:140` (asserts no b2 cache directory) now fails by design; it and the two DRAFT-state b2 tests need the post-run retarget order (with record 518 L1, manifest-schema.md).
- Not done and not authorized: Stage F, the finalizer, pin confirmation, AWS, downstream Hadoop.
