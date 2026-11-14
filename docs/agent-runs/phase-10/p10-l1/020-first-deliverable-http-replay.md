# Record 020: first deliverable, orchestrator-executed HTTP lifecycle (record 004 §4 step 4)

Author: orchestrator, 2026-11-13 (the unit clocks read 2026-11-14 UTC). Everything was local
loopback, fixture mode `SYNTHETIC_FIXTURE p9-l1-runtime-fixture-v1`. There was no network, AWS,
provider or spending. Code under test: the record 019 part A sources plus the P10-B1 `build.sbt`, not
committed.

## 1. Commands

Working directory: `/home/namkhanh/ScholarChain-phase10-services`.

```bash
# classpath (exit 0)
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "export services/Runtime/fullClasspath"
# CP = the last output line that does not start with "["

# replay (exit 0) and independent assertions (exit 0)
bash target/p10l1-gates/O1/replay.sh /home/namkhanh/ScholarChain-phase10-services <cp-file> O1
python3 -I target/p10l1-gates/O1/check.py target/p10l1-gates/O1

# the service-engineer runner, once more (exit 0)
/usr/lib/jvm/java-17-openjdk-amd64/bin/java -cp "$CP" scholarchain.services.lifecycle.LocalLifecycleMain --run O2
```

The scripts were written by the orchestrator and run from its scratchpad. Copies are kept at:
- `target/p10l1-gates/O1/replay.sh`, SHA-256 `3bbf0b7af310e63cf38ea49b40c7f4fe63b9aa3d62ed4f974d81a2b598bf586c`;
- `target/p10l1-gates/O1/check.py`, SHA-256 `2ba54f0ea7f7b27be85097cfbb0c21e440279b74f028a90b035a521433fb3490`.

The checker is independent of the service-engineer runner and of its tests. Its expectations are
literals from record 002 and P9 gate I.

Unit start commands (each was run in the background; `$OUT = target/p10l1-gates/O1`):

```bash
env SCHOLARCHAIN_SERVICE_MODE=fixture SCHOLARCHAIN_BIND_HOST=127.0.0.1 SCHOLARCHAIN_LOCAL_AUTH_FILE=$OUT/auth.json \
  SCHOLARCHAIN_QUERY_PORT=18081 SCHOLARCHAIN_RECORD_DIR=$OUT/records \
  /usr/lib/jvm/java-17-openjdk-amd64/bin/java -cp "$CP" scholarchain.services.query.QueryApiMain
env SCHOLARCHAIN_SERVICE_MODE=fixture SCHOLARCHAIN_BIND_HOST=127.0.0.1 SCHOLARCHAIN_LOCAL_AUTH_FILE=$OUT/auth.json \
  SCHOLARCHAIN_EVIDENCE_PORT=18082 SCHOLARCHAIN_RECORD_DIR=$OUT/records \
  /usr/lib/jvm/java-17-openjdk-amd64/bin/java -cp "$CP" scholarchain.services.evidence.EvidenceApiMain
env SCHOLARCHAIN_SERVICE_MODE=fixture SCHOLARCHAIN_BIND_HOST=127.0.0.1 SCHOLARCHAIN_LOCAL_AUTH_FILE=$OUT/auth.json \
  SCHOLARCHAIN_GRAPH_PORT=18083 \
  /usr/lib/jvm/java-17-openjdk-amd64/bin/java -cp "$CP" scholarchain.services.graph.GraphApiMain
```

Tokens (R15):
- Two tokens (32 random bytes, hex) were generated into a `mktemp -d /tmp/p10auth.XXXXXX` directory
  with mode 700. They were written to `client.header` and `other.header` (mode 600) as
  `Authorization: Bearer <hex>`, and sent with `-H @"$P10_AUTH_DIR/client.header"`.
- `auth.json` holds the SHA-256 hashes only.
- The shell variables were unset after hashing. Both header files were removed (`rm -f` plus
  `rmdir`), which was confirmed.
- `grep -rl 'Bearer [0-9a-f]{64}' target/p10l1-gates/` finds nothing.

Request forms (`Q`, `E` and `G` are the three units; `AC` is the client header and `AO` the other):

```bash
curl -sS -X POST -H @"$P10_AUTH_DIR/client.header" -H 'Content-Type: application/json' \
  -H "Idempotency-Key: p10l1-O1-k1" -H "X-Trace-Id: 0af7651916cd43dd8448eb211c80319c" \
  --data-binary '{"question":"<RQ1-F>","execution":{"mode":"ASYNCHRONOUS"}}' http://127.0.0.1:18081/v1/query
curl -sS -H @"$P10_AUTH_DIR/client.header" http://127.0.0.1:18081/v1/jobs/<jobId>          # poll, 250 ms, max 40
curl -sS -H @"$P10_AUTH_DIR/client.header" http://127.0.0.1:18081/v1/jobs/<jobId>/result
curl -sS -H @"$P10_AUTH_DIR/client.header" http://127.0.0.1:18082/v1/evidence/<claims[0].evidenceIds[0]>
curl -sS -H @"$P10_AUTH_DIR/client.header" http://127.0.0.1:18082/v1/explain/<queryId>
```

The full sequence is in `replay.sh`.

## 2. Processes

| Unit | PID (started by this step) | Exit after SIGTERM |
|---|---|---|
| query-api | 3382846 | 143 |
| evidence-api | 3382851 | 143 |
| graph-api | 3382853 | 143 |
| 2b extra evidence-api | foreground; exit 2 before binding | n/a |

Ports 18081-18083: 0 listeners before step 1 and 0 after step 11. No other process was signalled.
Runner run O2 started and stopped its own children, and the ports were free afterwards.

## 3. Expected versus observed

Dynamic IDs are labelled.

| # | Request | Expected | Observed |
|---|---|---|---|
| 1 | start the 3 units | each prints its bound loopback address, nothing else | 3 `"event":"bound"` lines (`127.0.0.1:18081/2/3`) |
| 2 | healthz and readyz on each unit | 200 UP; 200 READY, FIXTURE, `realIntegrationReady: false` | all 6 calls 200 as expected; query-api checks `runtime UP P9_SYNTHETIC_FIXTURE`, `recordStore UP LOCAL_DIRECTORY_PROVISIONAL`; `limits` names the process-local idempotency and job limits |
| 2b | evidence-api, record dir absent | exit nonzero, names `SCHOLARCHAIN_RECORD_DIR`, no bind | exit 2; stderr `evidence-api refused to start: SCHOLARCHAIN_RECORD_DIR must name an existing directory ...`; no bind line |
| 3 | POST RQ1-F async, `Idempotency-Key: p10l1-O1-k1`, `X-Trace-Id: 0af7651916cd43dd8448eb211c80319c` | 202 QUEUED; ID patterns; `Location` = `statusUrl` | 202 QUEUED; queryId **(dynamic)** `qry-6SXTARD0FB1PS02X6VFEN6AQ4W`; jobId **(dynamic)** `job-7B5FZ2DDCSMZCSB18P2H0THTXN`; `Location: /v1/jobs/job-7B5FZ2DDCSMZCSB18P2H0THTXN` = statusUrl; trace echoed |
| 4 | poll every 250 ms, max 40 | SUCCEEDED, DONE, resultUrl, error null, ordered timestamps | SUCCEEDED on attempt 4; stage DONE; `lastRuntimeStage: VERIFICATION`; attempts 1; created 02:36:46.534Z ≤ started .544Z ≤ completed 47.459Z = updated; updatedAt monotone |
| 5 | GET result | 200, asynchronous, answer-response-v1, same queryId, not abstained, researchers and claim as in gate I | all as expected: Dana Lopez 4 r1, Elif Kaya 4 r1, Alice Nguyen 3 r3; `c-ranking` VERIFIED with exactly the 12 gate I IDs in order; summary prefix present; bundleId **(dynamic)** `evb1:4eeb36e4ae8cbe3cfc43108faa1f1db6`; answerHash **(dynamic)** `sha256:69266e2d…54f79e` |
| 5b | byte-identical to a direct P9 run | equal | not done by curl; covered by runner steps 5b (S1 and O2, 3/3 checks each) and `LifecycleInProcessSpec` |
| 6 | extract `answer.claims[0].evidenceIds[0]` from the step 5 body | `ev1:db945b605d872cdb661e66347b42fb64` | `ev1:db945b605d872cdb661e66347b42fb64`, full-value match |
| 7a | GET that evidence (client) | 200; inBundleOf has the queryId; EV-POP-W15; not SEMANTIC; DETERMINISTIC_RECORD; payload; provenance | all as expected; `record.recordSchema: p9-runtime-trace-v2` |
| 7b | GET explain (client) | originTraceId = step 3 trace; bundleId and answerHash equal; deterministicEvidence has the step 6 ID; exactly one VERIFIED candidate citing the 12 IDs, with `candidateId: c-ranking`; notAvailable; no forbidden key; no question or free text | all as expected; both abandonment flags `false` |
| 7c | GET `ev1:5ae279cc4ec5a4db60cd8d802ad7a6b7` (SEM-5) | the T4 values | all 8 T4 values exact |
| 7d | explain and evidence as local-other | 404 QUERY_NOT_FOUND; 404 EVIDENCE_NOT_FOUND | as expected |
| 8 | linkage | query ↔ claim ↔ evidence ↔ provenance ↔ audit agree; EV-M-D-W15 `ev1:7c4c704185880753ab23bf8eaf631bee` in the claim | holds |
| 9a | replay step 3 byte for byte | 202, same queryId and jobId, `Idempotency-Replayed: true`, P9 run count unchanged | 202; body byte-identical to step 3; `Idempotency-Replayed: true`; `Idempotency-Original-Trace-Id` = step 3 trace; `p10_p9_runs_total{unit="query-api"}` equal before and after |
| 9b | same key, `graphLimit: 2` | 409 IDEMPOTENCY_KEY_REUSED, not retryable, traceId | as expected |
| 9c | sync RQ1-F, new key | 200 synchronous, new queryId, the same claim evidence IDs | as expected; queryId **(dynamic)** `qry-1BQWQHACP2CFQXZVE2R3BNAFTX` |
| 10a | "What is the weather today?" | 422 UNSUPPORTED_PLAN, PLAN_REJECTED, UNSUPPORTED_QUESTION, not retryable, traceId, `details.queryId` | as expected; `details` = `{field: question, stage: PLAN, runtimeCode: PLAN_REJECTED, planErrorCode: UNSUPPORTED_QUESTION, planErrorField: question, queryId: qry-522JENTQ7W79CRVJSBNYWPNBAQ (dynamic)}` |
| 10b | `constraints.topics` | 422 UNSUPPORTED_CONSTRAINT, `field: constraints.topics`, no queryId | as expected |
| 10c | GET `ev1:000…0` | 404 EVIDENCE_NOT_FOUND | as expected |
| 10d | POST without Authorization | 401 UNAUTHENTICATED with `WWW-Authenticate` | 401; `WWW-Authenticate: Bearer realm="scholarchain-local"` |
| 10e | explain of the 10a queryId | 200; the exact runtime.error and planError; no forbidden key; no 10a text | as expected |
| 11 | stop the started PIDs | each exits; ports free; nothing else signalled | 143 each; 0 listeners |
| L | logs | no token or question text | none found |

Results:
- Orchestrator checker: **54/54 PASS**, exit 0. `orchestrator-checks.json` SHA-256
  `1aac4032a50a88ec2e2fce2164ae81e04bcc2214f777316c99af6459624fb885`.
- Runner `--run O2`: exit 0, `pass: true`, 23 steps and 117 checks, 0 failed. `lifecycle.json` SHA-256
  `056c74441c8a8c17d6a96bf79847f8d94509ff678229b804d833715ba63e0db9`.

## 4. Observations for review (not failures under the assertions above)

- O-1. On the 10a error, `details.field` = `question`, and P9's field is also given as
  `details.planErrorField`. R18 restricts `details.field` to REST JSON paths, and `question` is one,
  so this is permitted. It is noted for P10-CR1.
- O-2. Step 9a reused the step 3 `X-Trace-Id`, so it cannot tell the "current request's trace in the
  header" from the "original trace in the body" (R7(b)). That needs a module or T1 test with a
  different trace.
- O-3. `lastRuntimeStage: VERIFICATION` is taken from the P9 audit after completion. Live P9 stage
  progress is not observable (IR-P10-2). The trace ID is linked to the P9 audit only through the
  service query record and explain `originTraceId`. It does not enter P9 (IR-P10-3).
