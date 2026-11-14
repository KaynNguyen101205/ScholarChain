# Record 027: P10-L1 handoff (record 004 §4 step 8) and the Phases 12-13 service contract

Author: orchestrator, 2026-11-14. This record is a proposal. It records no acceptance, signature or
commit. Everything was local: no AWS, provider, network beyond loopback, image build or spending.

## 1. Checkout

| Item | Value |
|---|---|
| Worktree | `/home/namkhanh/ScholarChain-phase10-services` (the session was launched here) |
| Branch | `phase-10-services-local` |
| Baseline = HEAD | `46f0428f3a94d16a22fbbd1c514ae70c2610c034` (parent `234cc8c`). No commit was made |
| Index | empty |
| Working tree | ` M build.sbt`; untracked: 47 paths under `modules/services/**`, 8 under `tests/integration/services/**`, and 28 under `docs/agent-runs/phase-10/**` (records 000-027) |
| Records 000-016 | unchanged. `sha256sum -c` against the original manifest (copied into record 017) reports 17 OK |
| Phase 9 | `/home/namkhanh/ScholarChain-phase09-rag` at `46f0428`. Only `?? docs/agent-runs/phase-09/p9-l1/028-commit-handoff.md` is present, with SHA-256 `cf9a286a…4757f` unchanged. Untouched |
| Phase 5 | `/home/namkhanh/ScholarChain` has no path under `modules/services`, `tests/integration` or `docs/agent-runs/phase-10`. Its HEAD is now `2304221`; it was `07c494e` in record 001, and the change came from other sessions, not this one. Untouched by P10. No label or ballot was read |

### Changed paths, with owners and SHA-256 (inventory v2, the reviewed snapshot)

- Abbreviations: `M/` = `modules/services/src/main/scala/scholarchain/services/`, `T/` =
  `modules/services/src/test/scala/scholarchain/services/`, `X/` =
  `modules/services/src/test/resources/p10-examples/`, `IT/` =
  `tests/integration/services/src/test/scala/scholarchain/servicesit/`.
- The machine-readable copy is `target/p10l1-gates/CR1/inventory-v2.tsv`, SHA-256
  `35a458b46723244cb4415ac03b5019c78d0505f678d0e99f3e771bde1664f000`.

```text
f969dc4c91535118ed6234a58ad9c8ff98f677c0f719b57bf6c9aa4dbd2094e4  build-engineer    build.sbt
12acfc8400a2b306525d46fd51d513d9846571b4c09470fed28f52454bd9cb91  service-engineer  modules/services/SERVICES-LOCAL.md
4736314ae028a4d36e628c05bd114ffe020cca030f20c8e25305abc812a0d634  service-engineer  M/common/Auth.scala
6060bd29ca3829afde929344471b6d2ffca1f76c3bf08afa7c49f2142acbc188  service-engineer  M/common/Config.scala
185251dcfc0c6f4937112ad7698fe71bf675c838a21f06601832b85c69eef37a  service-engineer  M/common/Errors.scala
8ff84e02c0d12f78d744cdaa3d6e49c2f85f36808570317a607850a4fad706b1  service-engineer  M/common/EvidenceView.scala
dad8b446f74cadb13343a7b67be3c00b8171fb1e8063a81edddb42f841fd7e67  service-engineer  M/common/Http.scala
93ca3ae95ded90036a4ebd09c37f63ee841e58781cd254d6ec45717b1de72ce8  service-engineer  M/common/Ids.scala
20c55b13bb0f48a03bdefbf96d2809b8b75d9d83c28a234e9291b7c48ecbbfee  service-engineer  M/common/Json.scala
48ecd6111b17f5fbe9ea9b3402286171bea96b4511d06e5059f5eadb2b48bd88  service-engineer  M/common/Observability.scala
53d73e817a8105887485c27b718fe511eee26ba436c2fc471b3e3fcf4a796c21  service-engineer  M/common/RecordStore.scala
d0fa8047b0864d3dceba293447a02539145ffe5d167baff4197aa8c0a267491c  service-engineer  M/common/Routes.scala
327db9243d2d69b81820e444b06d0e08a60e519807a8338d96fc857ed27510d2  service-engineer  M/evidence/EvidenceApi.scala
f56fafd0eb27555afa7c785d4949288c72c2a5fd058d468601fca759ae1335ee  service-engineer  M/evidence/Views.scala
f517771a840ddad116b851062b9c62395c43cbbe2594951d979bc015757c501d  service-engineer  M/graph/GraphApi.scala
25e74969a0eca9d2cc38be10e16da21c529ada5a941f6ad721dadb942b766e20  service-engineer  M/graph/GraphExploration.scala
1b4d26b2d54fb5e4a0563e572700bba9da359eb7529bdf3fe93a02e390fb8885  service-engineer  M/lifecycle/LifecycleScript.scala
61702d5a39b7573ce33fd2c49ab013e49cb86244c52dab324ef033c980b56f6b  service-engineer  M/lifecycle/LocalLifecycleMain.scala
fc7507965c1450a49299ff20de78d97a57e5df51c9885c53f4c3c81425a02bad  service-engineer  M/query/IdempotencyStore.scala
2255807a589f4c2459a075498911b614c5614c074c512c9439c0ef4fe02adbe2  service-engineer  M/query/JobStore.scala
3421a1b8354a34480b138cc60f8592ef9de51cb592ffd31737b6b15128dde3af  service-engineer  M/query/QueryApi.scala
785d91b308669508d3c718276887b8bd7213ff2983a78dcc589c4715cc84e101  service-engineer  M/query/QueryRequest.scala
9c9966cc44485a789f69e7a66c57d3fe23592f26582f1ea28ce563088ae80306  service-engineer  M/query/QueryService.scala
7757949798393bde999c31280c70dc56f1338a6d6405b13cbed952f0a6a96daf  service-engineer  M/query/RuntimeFactory.scala
bb02d013decc6414900f585e9b4da688736e09ee593c4a880a8dc9786010be9f  service-engineer  X/error.json
133ee866f47e615b7926544f1207a04bb28502e520ac1464c1b24cf3866140b9  service-engineer  X/evidence.json
d39ccbb1e9493c543a9584ad110fa8c61daa33fee96304a9d57e43cb77ab2ad7  service-engineer  X/explain.json
49a858af97430e77ff7cc53ac7f1bf91e385291da38c222188fdf3ac8cd060f8  service-engineer  X/graph-neighbors.json
13eeaa6e1ae0e576b9737cd3b0b0db8616cc1ee9a5c627902c395e20925c9d71  service-engineer  X/graph-node.json
339e67eca428e578cbbabedfac9b9ba7f8eaa849bbdc3e1d1511d26640743d66  service-engineer  X/job-accepted.json
d7e85fa4495eefb3a8b1b0235577d7376d1a6661188e1bc23cdec181f3e95548  service-engineer  X/job-status.json
4fdb88a7a2e8ee8bb119a0541991a0f5169defdb21453d8e2cd02a680eda2e99  service-engineer  X/query-request.json
40cde673a2ecad9edab5f09f9aaf27620e19a0967ea3667df621c6084e565fb7  service-engineer  X/query-response-sync.json
525e3249e66b99f3e669d82737c8625a4a962ece9939771f79bafe23ea6e8839  service-engineer  X/ready.json
4b1316c6a4ab630ff8d19e5082e54abd9c43b04d7ef2d48679c7c166b70818fe  service-engineer  T/AccessAndReadinessSpec.scala
65829ceece404feefd0743475d5b7f6a273b5d2d300bc67611d60bbc17280c52  service-engineer  T/DeadlineSpec.scala
9e8d29454f748bb8dfa28795a1f0fd7789c6b45e51ac66a6b8da07e9988330a8  service-engineer  T/Examples.scala
f36b8860ec290096409cf0db32ccb143e20142b3fdc8822c7e4c07b0dc46cc50  service-engineer  T/ExamplesSpec.scala
8b3d6a1c6cd1c1bf70baa2605ae070b045ce369e51a6b29bdbd8a097a1066657  service-engineer  T/FailureAndRetrySpec.scala
8fd778b4a1ae1212490cd4ab2a7fd6d395861e3bb9d065fe1f4f3df530801c24  service-engineer  T/GraphSpec.scala
5f43fa2854d1648537129020ed6ee4fb33ed2413a30f9ff9a322007019883bf4  service-engineer  T/IdsAndExplainSpec.scala
536d5fc70f4108c010f62445adb5e795f4f404bc8898755f332291a5858f9eab  service-engineer  T/JobsAndValidationSpec.scala
654239f0eaa7a73f10ceef75801743488f3b24b092564b7237fa198ebe0db8ff  service-engineer  T/LifecycleInProcessSpec.scala
22fdb1710713139fef74299133713d73d7e8a0fe3003b0c95fbf2da0534361bd  service-engineer  T/P9MappingSpec.scala
b2255070a8d7c29c599f60762bd533126545ffe7e3f3f8062e0e26d82f881856  service-engineer  T/QueryBehaviourSpec.scala
6a9c02b6303bbc79df074c09ad60258f8eedf79ffc2f06a7b3f03e4840a701af  service-engineer  T/RepairR1Spec.scala
d422659cc3b6fa77729e2cd6663259cd651a1db10e7806f8cb8d82859dc8150a  service-engineer  T/ServiceTestSupport.scala
2dfb4213726896f3e2d57bb456b2c3bedd2f0e1aee42de5042d1040adb83f1e0  service-engineer  T/StoreAndStartupSpec.scala
fc6e0c487a3caab166def8f48d2cd2b4b4ba8bffe2e7b17cb1ca9b0298cc0aba  test-engineer     IT/AssignmentCasesIT.scala
6739b3133c09450005dddaa3eb0375a7a755f61882f731af6f8ddc656be3d122  test-engineer     IT/GraphApiIT.scala
826a0807710df6a25ee1976c4b99a664d745943380a54203af39e7a84c08d6b6  test-engineer     IT/Harness.scala
91ef6e0a727af378fe33edef9b6d46aed6ce57a5a23d549fe8585aba7f2427fa  test-engineer     IT/IdempotencyIT.scala
0561c9c9f2407c38ba09cf87fe3f6b2f6b576e29ad8ce197506c568d7602a075  test-engineer     IT/LifecycleEvidenceIT.scala
7bacbeeb00925d186764f9983040d9bf45f58cd70c5cedc8a24929347fda2501  test-engineer     IT/P9MappingIT.scala
d21554483c034159821406e1b9b8dc31121658d43615ffd23e8a991ea10953e8  test-engineer     IT/StartupAndLogsIT.scala
6058837495bef6a4cf3c91906da93b7b631f88c2995c44e322cfaeb5d0ec86b4  test-engineer     IT/TransportIT.scala
```

Records 017-026 (orchestrator, `docs/agent-runs/phase-10/p10-l1/`), SHA-256:
- 017 `7701166f…4f66`
- 018 `c98c00cc…af54`
- 019 `0ed1b4b7…39b0`
- 020 `a8e6ba6a…c30d`
- 021 `f748c782…162b`
- 022 `c2616338…1adf`
- 023 `6ddadb03…e9b7`
- 024 `8b701164…3221`
- 025 `f58dca45…4126`
- 026 `015caddc…1676`

Full values are in the orchestrator's return message.

## 2. Completed functionality (local, SYNTHETIC_FIXTURE)

- **Three separately runnable JVM units from one classpath**, sharing no in-process state:
  - `query-api` serves `POST /v1/query` in synchronous and asynchronous mode, `GET /v1/jobs/{jobId}`
    and `GET /v1/jobs/{jobId}/result`;
  - `evidence-api` serves `GET /v1/evidence/{evidenceId}` and `GET /v1/explain/{queryId}`;
  - `graph-api` serves `GET /v1/graph/nodes/{nodeId}` and `GET /v1/graph/nodes/{nodeId}/neighbors`;
  - each also serves `/healthz`, `/readyz` and `/metrics`.
- **P9 wiring.** `RuntimePipeline.fixture(RuntimeConfig.default, new FaultInjector, new ReadLog,
  sharedFixture)` is built fresh per attempt and run on a dedicated fixed platform pool with no
  interrupts. The answer is byte-identical to a direct P9 run (step 5b). Services add no planner,
  resolver, renderer or verifier.
- **Exact P9 mapping.** For PLAN_REJECTED, the status is `planError.httpStatusHint`, else the code
  hint: 400 `INVALID_QUERY_ID` and 422 `UNSUPPORTED_PLAN`. There are two distinct 429s:
  - `CONTEXT_BUDGET_EXCEEDED`, with `retryable: false`, no `Retry-After`, `stage EVIDENCE`;
  - `QUEUE_FULL`, retryable, with `Retry-After: 1`.
- **Withholding.** Verifier `reasons`, `untypedNumbers`, `schemaErrors`, atom `detail`,
  `synthesisAttempts`, `freeText`, `error.detail`, `planError.message`, non-claim `candidateId`s,
  the question text, tokens and paths are never served. `notServed` and `notAvailable` are listed.
- **Non-exposure (§10).** The replay switches stay off REST. The `src/main` grep is clean, and
  injection is reachable only through constructor seams used by tests.
- **IR-P10-2 and IR-P10-3, only what is observable.** Job `stage` covers the service stages QUEUED,
  RUNTIME, PERSIST and DONE. `lastRuntimeStage` is taken from the P9 audit after completion
  (observed: `VERIFICATION`). The trace ID is paired with the P9 audit only in the service query
  record and in explain `originTraceId`. It does not enter P9.
- **Idempotency, jobs, deadlines.**
  - Idempotency: the R7, S11, U2, U4 and V5 rules.
  - Jobs: the T3 and V1 rules, including the atomic outcome and the F1 terminal guard.
  - The I-m to I-p resolutions.
- **Write-once local record store**, using `createLink`, with the commit guard and a per-principal
  evidence index.
- **AD-1 local bearer auth** with SHA-256 hashes, constant-time compare, scopes and R3 ownership.
  It is a **proposal pending the owner's decision**.
- **Breakers, readiness and metrics.** `realIntegrationReady` is always `false`. Prometheus metrics
  include `p10_service_info`.

## 3. Executed request sequence (first deliverable)

Record 020 holds the commands and the expected-versus-observed table. Summary of the latest run
on the final code, **O4** (record 024):
- start 3 units, then healthz and readyz (6 × 200), then 2b refusal (exit 2);
- POST async (202), then poll SUCCEEDED (4 attempts), then result 200 with the gate I values;
- extract `ev1:db945b605d872cdb661e66347b42fb64` from the actual claim and compare it as a full
  value;
- evidence 200, explain 200 (`originTraceId` = POST trace; `bundleId` and `answerHash` linked;
  `c-ranking` VERIFIED), SEM-5 quarantined 200;
- foreign principal 404/404, linkage holds;
- replay 202 byte-identical with the run count unchanged;
- key reuse 409, sync 200;
- typed failures: 422 `UNSUPPORTED_PLAN`, 422 `UNSUPPORTED_CONSTRAINT`, 404, 401, explain of the
  failed query 200;
- stop own PIDs (143 each), ports free.

**54/54** orchestrator assertions passed. The service-engineer runner passed 117/117 checks in each
of its runs (S1, O2, S1B, S1R1).

Graph smoke **O5** (orchestrator, 2026-11-14, `target/p10l1-gates/O5/`):

| Request | Status | Notes |
|---|---|---|
| node `scr1:…01` | 200 | Alice Nguyen, Institution X |
| `?edgeTypes=AUTHORED` | 200 | exactly `f01, f02, f03, f07`, hop 1 (S7) |
| `?limit=2` | 200 | `02, 03` plus a cursor |
| the cursor | 200 | `04`, then `nextCursor: null` (complete) |
| the cursor with `limit=3` | 400 | `INVALID_CURSOR` |
| `depth=4` | 422 | `BOUND_VIOLATION` |
| `HAS_TOPIC` | 422 | `UNSUPPORTED_EDGE_TYPE` |
| bad ID | 400 | `INVALID_NODE_ID` |
| no token | 401 | |
| POST | 405 | |

`/metrics` carries `p10_service_info{unit="graph-api",…} 1`. The graph-api PID 225077 exited 143,
and 0 listeners remained. The token directory was removed, and the unit logs contain no `Bearer`.

## 4. Test and review evidence

- `sbt check`: **exit 0** (record 026).
  - `services`: **160** tests, of which **72** belong to service-engineer and **88** to
    test-engineer. Every test passed.
  - Inherited projects, also passed: rag 580 (equal to the historical P9 gate I count, and a fresh
    run here), core 1737, core212 1737, contractTests 912, hadoop 1980, sparkAnalytics 97.
- Reviews:
  - P10-CR1: REQUEST_CHANGES, with 1 MAJOR and 3 MINOR findings (record 022).
  - Repairs: S1R1 (record 024), F1-F5.
  - **P10-CR1b: APPROVE** on inventory v2 (record 025), with INFO items N-1 to N-3.

## 5. Exercised over HTTP versus contract-only

| Behaviour | Orchestrator curl (O1/O3/O4/O5) | Loopback HTTP in module or IT tests | Contract-only, not exercised |
|---|---|---|---|
| health and readiness, 3 units; readyz 503 on store DOWN or breaker OPEN | READY only | yes | readiness with the record-store breaker OPEN over HTTP |
| POST sync/async, jobs, result, idempotent replay and 409 | yes | yes, plus V5 concurrency (N=8/10) and the R7(b) new trace | — |
| evidence and explain, quarantine, foreign 404 | yes | yes, plus `audit:all` | — |
| graph node, neighbors, pagination, cursor, bounds | yes (O5) | yes, plus the expansion bound and GRAPH_TIMEOUT | — |
| 401 / 403 / 404 / 405 | 401, 404, 405 | all | — |
| 413 / 415 / nesting, array, string and integer bounds | — | yes | the response bound on non-query routes |
| 429 CONTEXT_BUDGET_EXCEEDED, 429 QUEUE_FULL, 502, 504 (downstream, workflow, store, graph) | — | yes, through internal factories, which are deliberately not reachable over REST | — |
| deadline races (U1, T3, V1, F1) | — | yes, gated or with a manual clock | the S3 interrupt at shutdown; the I-5 re-arm |
| `/metrics` | info line and request counts (graph-api) | yes | — |
| non-loopback, port in use, filesystem without hard links | — | non-loopback refusal tested | port in use; filesystem without hard links |
| real adapters, real auth, containers | — | — | **all contract-only or open** (§8) |

## 6. Phases 12-13 handoff

Artifacts (path, SHA-256):
- Contract (normative): records 002 + 006 + 009 + 011 + 013 + 015, with digests in record 017 §2.
  The R11 reading is in record 023.
- `modules/services/SERVICES-LOCAL.md`, `12acfc84…cb91`. It covers units, start commands,
  configuration, errors, idempotency, deadlines, persistence, evidence and explain, graph, threads,
  metrics, logs, examples and dependencies.
- Example schemas `modules/services/src/test/resources/p10-examples/*.json` (hashes in §1),
  guarded against drift by `ExamplesSpec`. There is no OpenAPI document (optional, record 002 §14).

Units and entry points:

| Unit | Main class | Default port | Port variable | Needs |
|---|---|---|---|---|
| query-api | `scholarchain.services.query.QueryApiMain` | 18081 | `SCHOLARCHAIN_QUERY_PORT` | `SCHOLARCHAIN_RECORD_DIR` (write) |
| evidence-api | `scholarchain.services.evidence.EvidenceApiMain` | 18082 | `SCHOLARCHAIN_EVIDENCE_PORT` | `SCHOLARCHAIN_RECORD_DIR` (read) |
| graph-api | `scholarchain.services.graph.GraphApiMain` | 18083 | `SCHOLARCHAIN_GRAPH_PORT` | fixture graph |

- Ports are provisional. Port 0 gives an ephemeral port.
- Launch: `/usr/lib/jvm/java-17-openjdk-amd64/bin/java -cp "$CP" <MainClass>`, where CP comes from
  `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "export services/Runtime/fullClasspath"`.

Configuration variable names (no secret values):
- Every unit needs `SCHOLARCHAIN_SERVICE_MODE` (`fixture` only; anything else refuses to start),
  `SCHOLARCHAIN_BIND_HOST` (loopback only in fixture mode) and `SCHOLARCHAIN_LOCAL_AUTH_FILE`.
- Limits and timeouts: `SCHOLARCHAIN_SYNC_DEADLINE_MS`, `SCHOLARCHAIN_JOB_DEADLINE_MS`,
  `SCHOLARCHAIN_RUNTIME_WORKERS`, `SCHOLARCHAIN_MAX_PENDING_JOBS`, `SCHOLARCHAIN_QUERY_MAX_RETRIES`,
  `SCHOLARCHAIN_IDEMPOTENCY_TTL_SECONDS`, `SCHOLARCHAIN_IDEMPOTENCY_MAX_ENTRIES`,
  `SCHOLARCHAIN_JOB_TTL_SECONDS`, `SCHOLARCHAIN_JOB_MAX_ENTRIES`,
  `SCHOLARCHAIN_BREAKER_FAILURE_THRESHOLD`, `SCHOLARCHAIN_BREAKER_OPEN_MS`,
  `SCHOLARCHAIN_STORE_TIMEOUT_MS`, `SCHOLARCHAIN_GRAPH_TIMEOUT_MS`, `SCHOLARCHAIN_MAX_REQUEST_BYTES`,
  `SCHOLARCHAIN_MAX_RESPONSE_BYTES`.
- Ranges and defaults are in record 002 §2 and R7(c).

Authentication:
- Local AD-1 (proposal pending the owner): `Authorization: Bearer <token>` against SHA-256 hashes in
  `p10-local-auth-v1`.
- Scopes: `query:submit`, `query:read`, `evidence:read`, `audit:read`, `graph:read`, and the
  operator scope `audit:all`.
- Phase 12 decides deployed auth (for example ALB/Cognito or IAM with Secrets Manager). Nothing here
  claims it.

Health and readiness contract:
- `/healthz` is liveness only: always 200 `{"status":"UP"}`.
- `/readyz` returns 200 READY or 503 NOT_READY, with `mode: FIXTURE`, `realIntegrationReady: false`,
  per-check `adapter` values (`P9_SYNTHETIC_FIXTURE`, `LOCAL_DIRECTORY_PROVISIONAL`,
  `FIXTURE_GRAPH_PROVISIONAL`) and the process-local `limits`.
- Both endpoints and `/metrics` are unauthenticated. **Phase 12 must restrict `/metrics` (and
  ideally health) to the internal network.**

Policies:
- **Deadlines:** sync 15 s from receipt; job 60 s from `createdAt`. Both include queue wait. The V1
  cut-off is the step 8 outcome, so a sync response can be late by at most the store timeout plus
  encoding time.
- **Retries:** only DEPENDENCY_FAILURE and STAGE_TIMEOUT, at most 1 by default. Backoff is
  100 ms × 2^n, capped at 1 s.
- **Breakers:** runtime, recordStore and graphSource. Each opens after 5 consecutive retryable
  failures for 30 s, then half-opens for one trial call.
- **Idempotency:**
  - Scope: (principal, POST /v1/query, key). The key is optional, 1-128 characters of
    `[A-Za-z0-9._:-]`.
  - Defaults: TTL 24 h and 10,000 entries.
  - Final outcomes are stored; retryable failures release the key.
  - **Process-local:** a restart forgets keys and jobs, and replicas do not share them. Phase 12
    must run one query-api replica, or wait for D-P7.

Smoke sequence for `scripts/smoke-test.sh` (infra-engineer, D-INFRA):
- the record 002 §12 steps as amended (1, 2, 2b, 3-11 including 5b, 7a-7d and 9a-10e), with the
  assertions in record 020 §3;
- the O5 graph checks;
- the orchestrator's reference implementation is `target/p10l1-gates/O1/replay.sh` (`3bbf0b7a…586c`)
  with `check.py` (`2ba54f0e…3490`). These are git-ignored local copies; infra-engineer must author
  its own script under `scripts/`.

Items for Phase 12 (from CR1 INFO):
- I-1: a synchronous request holds one of 32 HTTP threads until its deadline. Size `query-api`
  accordingly, or prefer async.
- I-6: `LocalLifecycleMain` and `LifecycleScript` are in `src/main`. Exclude them from images.
- I-7: memory is bounded by entry counts, not bytes.
- N-2: the v1 to v2 evidence-index layout change affects local `target/` data only.

## 7. Dependency ledger (record 003, updated)

Rerun commands assume JDK 17 and this worktree after the named artifact exists on a common baseline.

| ID | Producer / owner | Artifact / contract | Required revision | Observed revision | Blocked capability | Rerun |
|---|---|---|---|---|---|---|
| D-PKG | build-engineer | Per-unit packaging, one `mainClass` per image, excluding the lifecycle runner (I-6) | A packaging order and review | NOT PUBLISHED. `dockerPreflight` still refuses `services` | Three deployable images | the packaging task, then `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` |
| D-AUTH / AD-1 | Human (now); infra-engineer and service-engineer (Phase 12) | Local bearer scheme (record 002 §7, R3); deployed ingress auth | Owner decision on AD-1; Phase 12 auth decision | AD-1 implemented as a proposal, not approved | Approved local auth; deployed auth | `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 services/test` |
| D-INFRA | infra-engineer | `scripts/smoke-test.sh` from §6; per-unit task definitions using the §6 variables; internal-only `/metrics` | Phase 12-13 orders | NOT PUBLISHED | Deployed smoke test | `bash -n scripts/smoke-test.sh`, then a human-approved run |
| D-P7 | storage-engineer | (a) Persistence with conditional writes and `queriesCitingOwnedBy` (CR1b risk) replacing `LocalDirectoryRecordStore` and the process-local idempotency and jobs; (b) identity; (c) metrics, paths and communities; (d) Neptune neighbour reads | A port contract on a baseline containing `46f0428` | Phase 7 branch at `47c7914`/`aae84ab` (per memory). Not on this baseline. (a) and (d): NOT PUBLISHED | Durable idempotency, shared jobs, real evidence and graph | `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 storage/test services/test` |
| D-P5 | entity-resolution-engineer, domain-engineer, hadoop-engineer | An accepted resolution run plus a shared match-key contract (KL-5) | An accepted run ID and match-key label | NOT PUBLISHED (Phase 5 open) | Real resolution behind POST /v1/query | `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/test services/test` |
| D-P6 | spark-engineer | Accepted metrics, edge, community and path exports with a graph run ID | An accepted manifest | NOT PUBLISHED (Phase 6 awaiting acceptance) | Real metrics in answers and in graph-api | as D-P5 |
| D-P8 / D-P8-COND | rag-engineer, storage-engineer | A `semantic-context-v1` adapter; non-textual labels and no internal `sourcePointer` | An accepted Phase 8 on a common baseline | `33ca7b0` accepted locally; branch at `3fba7b0`; `eed8da8` history left to HQ. Not consumed | Real semantic context | as D-P5 |
| D-LLM | Human; rag-engineer | Real provider with pinned versions; KL-1 and KL-6 closed | A human authorization within USD 25 | NOT PUBLISHED, none authorized | Real synthesis | n/a |
| D-BENCH | rag-engineer, experiment-engineer | Reviewed benchmark of ≥ 30 questions | A reviewed revision | NOT PUBLISHED | Benchmark over REST | n/a |
| IR-P10-1 | rag-engineer | Non-fixture `RuntimePipeline` constructor | A published factory | NOT PUBLISHED | Any mode other than `fixture` | `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/test services/test` |
| IR-P10-2 | rag-engineer | Stage-progress listener on `run` | A published API | NOT PUBLISHED | Live P9 stage in job status | as IR-P10-1 |
| IR-P10-3 | rag-engineer (+ domain-engineer IR-D-1) | Trace parameter on `run` and a `traceId` in the audit | A published field | NOT PUBLISHED | Trace inside P9 | as IR-P10-1 |
| IR-P10-4 | rag-engineer | Audit fields for ranking metric and tie rule, and for index names | A published field | NOT PUBLISHED (served as `notAvailable`) | Explain "score components", "indexes queried" | as IR-P10-1 |
| IR-P10-5 | rag-engineer | Consumer-contract text: verifier details, reasons and `candidateId` are untrusted | A revised `RUNTIME-RAG-LOCAL.md` | NOT PUBLISHED (services already withhold) | Accurate D-LLM contract | as IR-P10-1 |
| IR-P10-6 | rag-engineer | `StageRunner` handles `InterruptedException` and emits an audit | A P9 revision | NOT PUBLISHED | Audit for an interrupted run | as IR-P10-1 |
| IR-D-1..3 | domain-engineer | Core promotion of audit, community, path and identity records | Published core contracts | NOT PUBLISHED | Typed explain shared with Phase 7 | `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 core/test core212/test contractTests/test services/test` |
| D-ADAPTER-INT | storage-engineer, rag-engineer | Real adapters honour interruption within a bound | A contract clause and a test per adapter | NOT PUBLISHED | Bounded timed-out stage threads | `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 storage/test rag/test services/test` |
| D-TESTROOT | build-engineer | `services` Test roots for `tests/integration/services` | P10-B1 | **Done locally** (record 018), not committed | — | `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 services/test` |
| KL-4 | build-engineer | `services` reaches upickle and Config only transitively | A build decision | Open (inherited) | Build hygiene | `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check` |
| KL-1, 2, 5, 6 | rag-engineer (+ Phase 5/7) | P9 record 026 §5, §7 | As in P9 | Open (inherited) | Real provider and registry | as P9 record 026 |
| N-1 | test-engineer | The IT harness `SwitchableStore` forwards `queriesCitingOwnedBy` | A test-only repair | Open (INFO) | IT coverage of the per-principal index path | `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 services/test` |

## 8. Fixture versus real-integration status

- Every result above is **SYNTHETIC_FIXTURE `p9-l1-runtime-fixture-v1`**, on loopback, with the
  provisional `LocalDirectoryRecordStore` and `FixtureGraphExplorationSource`.
- **Real integration is OPEN:** Phases 5, 6, 7 and 8, a real synthesis provider, KL-1, KL-2, KL-4,
  KL-5 and KL-6, the 30-question benchmark, deployed authentication, container images, and
  multi-replica durability.
- `/readyz` reports `realIntegrationReady: false` in every unit.

## 9. Proposals for the owner (not recorded as given)

**Local acceptance proposal.** Accept P10-L1 as LOCAL PREPARATION ONLY on the inventory v2 snapshot
(§1). The basis:
- `sbt check` exit 0, with services 160 tests (72 + 88);
- CR1b APPROVE;
- the first deliverable executed over HTTP (O4 54/54; runner 117/117);
- the graph smoke O5.

It would not accept real integration, deployed auth or packaging.

**Owner decisions needed:**
1. AD-1: approve, amend or reject the local bearer scheme. It is implemented as a proposal.
2. Acceptance of the inventory v2 snapshot as above.
3. Whether to authorize a commit.

**Commit proposal (not executed).** One commit on `phase-10-services-local`, with exactly these
paths:
- `build.sbt`;
- the 47 `modules/services/**` paths and the 8 `tests/integration/services/**` paths of inventory
  v2;
- `docs/agent-runs/phase-10/p10-l1/000-027` and any acceptance record the owner adds.

It must not include `target/**` or `.claude/.last-test-run`. Proposed message:
`feat(services): add local three-unit REST slice over P9 fixture runtime (P10-L1)`. Before staging,
re-verify inventory v2 with `sha256sum -c`. No push, merge or cherry-pick is proposed.

## 10. HQ handoff (for the owner to relay)

> ScholarChain P10-L1 (local REST over the P9 fixture runtime) is complete on
> `phase-10-services-local` at baseline `46f0428`, uncommitted.
> - Three loopback JVM units ran the full query → job → result → claim evidence → evidence →
>   explain lifecycle: query-api on 18081, evidence-api on 18082, graph-api on 18083. The extracted
>   evidence ID `ev1:db945b605d872cdb661e66347b42fb64` matched in full.
> - Idempotent replay and typed errors behaved as specified, and both 429 cases are distinct.
> - `sbt check` exited 0, with 160 new services tests: 72 by the module owner and 88 independent.
> - The code review approved after repairs (CR1b).
> - Remaining for Phases 12-13: per-unit images (D-PKG), deployed auth (AD-1 pending, then
>   Phase 12), the smoke script, and an internal-only `/metrics`.
> - Real integration stays open: Phases 5-8 adapters (D-P5..D-P8), IR-P10-1..6, a provider, and
>   the KL items.
> - Nothing was pushed, deployed or spent.
