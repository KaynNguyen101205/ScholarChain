# Record 008: Runs A-D replay on the P8-L2 code (orchestrator)

Executed by the orchestrator, 2026-11-13 19:06:22Z-19:07:56Z, after P8-S9 (record 007), on fresh state
`target/p8l2-runs/state-l2`. Runner: `runs/run-abcd.sh` (byte copy of
`p8-l1/runs/abcd-pb5/run-abcd.sh`), one sbt process per step. Output: `runs/abcd-l2/`; hashes
`runs/abcd-l2.SHA256SUMS` (30 entries, SHA-256 `f15f6938...b4c2`). Fake embedder and synthetic fixture
only; no provider, no AWS.

## Counts: frozen (records 002/051) versus observed

| Count | A exp/obs | B exp/obs | C exp/obs | D exp/obs |
|---|---|---|---|---|
| input / unique / duplicate | 6/5/1 = 6/5/1 | 6/5/1 = 6/5/1 | 6/5/1 = 6/5/1 | 6/5/1 = 6/5/1 |
| already current | 0/0 | 5/5 | 1/1 | 4/4 |
| embedding calls (units sent) | 5/5 | 0/0 | 4/4 | 1/1 |
| vectors written | 5/5 | 0/0 | 4/4 | 0/0 |
| rejected | 0/0 | 0/0 | 0/0 | 1/1 (wrong dimension) |
| generations created | 5/5 | 0/0 | 4/4 | 1/1 |
| selected generation changed | 5/5 | 0/0 | 4/4 | 0/0 |
| `metadataUpdated` (new) | 0 expected / 0 | 0 / 0 | 0 / 0 | 0 / 0 |
| exit | 0/0 | 0/0 | 0/0 | 2/2 |

Queries: after C, config A refused `fingerprint-mismatch` (exit 3), config C answered (exit 0);
after D, config C answered (exit 0), config D refused (exit 3). Same as record 051.

## State bytes versus record 051 (`p8-l1/runs/abcd-pb5/state-after-run-*.sha256.txt`)

File counts equal after every run (33, 41, 61, 70). Excluding event logs (`events/`, time fields),
**every file is byte-identical except the `runs/<rid>/report.json` files**. Each report differs only by the
new count: it contains `,"metadataUpdated":0}` exactly 6 times (overall plus 5 indexes), and removing
those 6 occurrences gives exactly record 051's SHA-256 (`53eb0351...`, `b75fea08...`, `e4fe14d1...`,
`96e6dda4...` for A, B, C, D). The entry point's `overall:` line also ends with `metadataUpdated=0`.

**Deviation from record 001 (stated, not hidden):** record 001's regression row expected state files
"byte-identical to record 051, event logs excluded". The four `report.json` files are not, because the
work order required the new count to be present in the report even when 0. Queue files, `live.json`,
`generation.json`, vectors, documents and `selected.json` are byte-identical, so PB1, PB2 and the
pre-check change nothing on the fixture path.

Run B (new run ID, provenance run ID changed by the fixture builder) reports `alreadyCurrent 5`,
`metadataUpdated 0`: the run-ID exclusion holds on the real entry point path.
