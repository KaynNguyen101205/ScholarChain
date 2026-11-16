# tests/scripts/fixtures (LOCAL_FIXTURE only)

Owner: `test-engineer` (WO-P13-T1). Every file here is labelled **LOCAL_FIXTURE**. It is test data
for loopback runs and is never valid for a live mode. `scripts/lib/smoke_checks.py smoke-data` refuses
it for `--label REAL_INTEGRATED` (exit 4, `LABEL_MISMATCH`); case `V-SM-02` in
`tests/scripts/validators_test.py` asserts that refusal on every run.

## smoke-data-p10-fixture.json

Schema `scholarchain-smoke-data-v1`, `label: LOCAL_FIXTURE`. It is the smoke data for the **real** P10-L1
fixture loopback run: the orchestrator starts the P10 units from commit
`632801a496f85dbc75b46c9ab3a3a53ffc7627e4` (checkout `/home/namkhanh/ScholarChain-phase10-services`)
and runs `scripts/smoke-test.sh --label LOCAL_FIXTURE --smoke-data tests/scripts/fixtures/smoke-data-p10-fixture.json ...`
against them. The same file also drives the loopback stub (`tests/scripts/lib/p10_stub_server.py`) in the
safe group; a stub pass proves nothing about the P10 services.

Validation (observed by test-engineer, 2026-11-14):

```text
python3 -I -B scripts/lib/smoke_checks.py smoke-data --file tests/scripts/fixtures/smoke-data-p10-fixture.json --label LOCAL_FIXTURE
  -> VERDICT=SMOKE_DATA_VALID, exit 0; GRAPH_QUERY_FIRST=limit=2&edgeTypes=COAUTHORED_WITH
python3 -I -B scripts/lib/smoke_checks.py smoke-data --file ... --label REAL_INTEGRATED
  -> REASON=LABEL_MISMATCH, VERDICT=REFUSED, exit 4
python3 -I -B scripts/lib/smoke_checks.py request-body --file ... | sha256sum
  -> efe8a5b5e2a70527f26f0fb46e9c9ef93f2617e1cf99070c71f4d9ad49fa76fc (byte-identical to O4/http/3.request)
```

### Value citations

Producer evidence was read only; nothing in the P10 checkout was modified. `G` below is
`/home/namkhanh/ScholarChain-phase10-services/target/p10l1-gates` (git-ignored run evidence at
632801a). SHA-256 values are of the files as read on 2026-11-14.

| Field | Value | Source | Source SHA-256 |
|---|---|---|---|
| `query.request.question`, `query.request.execution` | question text, `{"mode":"ASYNCHRONOUS"}` | `G/O4/http/3.request` (the exact POST body bytes; `request-body` reproduces them byte for byte) | `efe8a5b5e2a70527f26f0fb46e9c9ef93f2617e1cf99070c71f4d9ad49fa76fc` |
| `query.idempotencyKeyPrefix` | `p10l1` | `G/O1/replay.sh` line 13, `KEY="p10l1-$RUN-k1"` (the O-series reference runner, record 020) | `3bbf0b7af310e63cf38ea49b40c7f4fe63b9aa3d62ed4f974d81a2b598bf586c` |
| `evidence.claimIndex`, `evidence.evidenceIndex` | `0`, `0` | record 020 step 6, "extract `answer.claims[0].evidenceIds[0]`" (line 94); `G/O4/http/5.body` claims[0] (`c-ranking`) evidenceIds[0] = `ev1:db945b605d872cdb661e66347b42fb64` | record 020 blob at 632801a: `a8e6ba6a8a1f1d34d5c99733739227449d22b446b4635233d7be7bdf5cb0c30d`; 5.body: `c1a3a64657d5b894ed889aa02fa04fb8f9beaab0f957eec5b7d7417f5b3f0da5` |
| `evidence.explainList` | `deterministicEvidence` | record 020 step 7b, "deterministicEvidence has the step 6 ID" (line 96); `G/O4/http/7b.body` runtime.deterministicEvidence holds `ev1:db945b605d872cdb661e66347b42fb64` | 7b.body: `1eb6202efdc33777ae3adfc2b7f268f558c8512c69d4e11bdc7468992cc9e1ba` |
| `readiness.query.fields`, `.checks` | `p10-ready-v1`, `query-api`, `READY`, `FIXTURE`, `false`, `SYNTHETIC_FIXTURE`, `p9-l1-runtime-fixture-v1`; checks runtime/UP/P9_SYNTHETIC_FIXTURE, recordStore/UP/LOCAL_DIRECTORY_PROVISIONAL | `G/O4/http/2-readyz-Q.body` | `8a794cfdfd84b9c98e11cd65ef92ef6c0ac7badd4a9171a2d9accb4639e7a7d3` |
| `readiness.evidence.fields`, `.checks` | as above with `evidence-api`; recordStore/UP/LOCAL_DIRECTORY_PROVISIONAL | `G/O4/http/2-readyz-E.body` | `836a5fdc5b33f632a99b8344843abbb2fdd73172bbfdc1f16456be62d85ce910` |
| `readiness.graph.fields`, `.checks` | as above with `graph-api`; graphSource/UP/FIXTURE_GRAPH_PROVISIONAL | `G/O4/http/2-readyz-G.body` | `3abd16aec935518add2d20d8658442fbd72199165d016b1e9ef0b33dc361a211` |
| `graph.nodeId` | `scr1:00000000000000000000000000000001` | `G/O5/http/coauth-p1.body` `nodeId` | `62227249dafbbacc47591b18503da5e17354723c3641b1d394305b084a72eae8` |
| `graph.edgeTypes` | `["COAUTHORED_WITH"]` | `G/O5/http/coauth-p1.body` `edgeTypes` | same |
| `graph.pageLimit` | `2` | `G/O5/http/coauth-p1.body` `limit` | same |
| `graph.misuseLimit` | `3` | record 027 §3, O5 table: "the cursor with `limit=3` \| 400 \| `INVALID_CURSOR`" (line 165); `G/O5/http/cursor-misuse.body` error `INVALID_CURSOR` | record 027 blob at 632801a: `cbf41835dbf11c873b94baee8fd06be55522717a565ca93328c993ed70fd05d4`; cursor-misuse.body: `38cf8ed094a4fac7f04029c8060074779575af599ebb007aa77e95be3553c046` |
| `graph.maxPages` | `2` | record 027 §3, O5 table lines 163-164: `?limit=2` returns a cursor, the cursor returns the last item and `nextCursor: null`; `G/O5/http/coauth-p2.body` `nextCursor: null` | coauth-p2.body: `3bde36e111a26e8a69f58b19e607d36d0de30bed032edbedbcbbe236593412d7` |
| `release` | `LOCAL_FIXTURE:p10-l1:632801a496f85dbc75b46c9ab3a3a53ffc7627e4` | the producer commit (record 004 §1, record 027) with the label prefixed so it stays visible | n/a |
| `label` | `LOCAL_FIXTURE` | AD-1 applies to the fixture loopback configuration only (record 004 §3) | n/a |

Not set, on purpose: `graph.direction` and `graph.depth`. `coauth-p1.body` echoes `direction: both`,
`depth: 1`, but the work order cites only nodeId, edgeTypes and limit, and the O5 request is recorded as
`?limit=2` (record 027 §3 line 163), so the script sends neither and the service defaults apply on every
page and on the misuse request alike.

Residual risk for the real run: the smoke script always sends `edgeTypes=COAUTHORED_WITH` explicitly while
the recorded O5 request relied on the default. If the producer's cursor fingerprint distinguished an
explicit from a defaulted edge type, page 2 would fail; the real run decides this, not this file.
