# Record 019: P10-S1 part A, service-engineer (runnable units, routes, P9 wiring, runner)

Author: orchestrator, 2026-11-13. Work order: record 004 §4 step 3, split into part A (the first
runnable deliverable) and part B (the rest of the §13 tests, the R17 example files and the edge
tests), to put the first deliverable first as the owner's order asks. Owner: service-engineer. Contract:
record 002 revision 6.

## Agent report (summary; full text at `modules/services/target/p10l1-reports/S1A-report.md`, SHA-256 `4733e293439366316c3f6820ced0e9fd788b40559e350d2c74db9aafb12d23f2`)

- STATUS: COMPLETE (part A).
- Files created:
  - main: `modules/services/src/main/scala/scholarchain/services/`
    - `common/{Auth,Config,Errors,EvidenceView,Http,Ids,Json,Observability,RecordStore,Routes}.scala`
    - `query/{IdempotencyStore,JobStore,QueryApi,QueryRequest,QueryService,RuntimeFactory}.scala`
    - `evidence/{EvidenceApi,Views}.scala`
    - `graph/{GraphApi,GraphExploration}.scala`
    - `lifecycle/{LifecycleScript,LocalLifecycleMain}.scala`
  - tests: `ServiceTestSupport`, `P9MappingSpec`, `StoreAndStartupSpec`, `AccessAndReadinessSpec`,
    `LifecycleInProcessSpec`, `QueryBehaviourSpec`, `DeadlineSpec`
  - docs: `modules/services/SERVICES-LOCAL.md`
- No file outside the write scope was modified.
- Agent gates, agent-observed: `fmt` exit 0; `services/test` exit 0 with 28 succeeded, 0 failed,
  0 canceled, 0 ignored, in 6 suites; `export services/Runtime/fullClasspath` exit 0; runner
  `--run S1` exit 0.
- Main classes:
  - `scholarchain.services.query.QueryApiMain` (18081)
  - `scholarchain.services.evidence.EvidenceApiMain` (18082)
  - `scholarchain.services.graph.GraphApiMain` (18083)
  - `scholarchain.services.lifecycle.LocalLifecycleMain`, in src/main, so it is on the Runtime
    classpath
- Thread safety: record 008 Q3 confirmed by the agent with line citations. `Stores.scala:64` is
  `releaseHung`; records 008 and 009 cite `:65`, one line off. The fix is a fresh `FaultInjector` and
  `ReadLog` per run and a dedicated fixed platform pool, with no interrupts.
- I-m through I-p: all resolved as record 016 recommends. I-m, I-o and I-p are implemented and
  tested. For I-n, the job-state half is tested and the failing late write is part B.
- AD-1: implemented as specified and labelled "proposed local scheme, pending owner decision".
- BLOCKED-ON: none. Open dependencies: D-PKG, IR-P10-1..6, KL-4, D-ADAPTER-INT, D-P5..D-P8, D-LLM,
  D-INFRA.
- Agent-stated risks:
  - a synchronous request holds an HTTP thread (pool 32) until its deadline;
  - an evidence lookup scans up to 1000 records;
  - the V1 test assumes a P9 run under 3 s;
  - the runner uses fixed ports 18081-18083.

## Orchestrator verification

| Check | Observed |
|---|---|
| Changed paths | ` M build.sbt` (P10-B1); 1 `SERVICES-LOCAL.md`, 22 main and 7 test sources untracked under `modules/services/`; nothing else outside `docs/agent-runs/phase-10` |
| §10 grep: `grep -rnE 'CandidateInjection\|InjectionCases\|FixtureTraceMain\|withTimeout\|maxBundleItems' modules/services/src/main` | no match |
| `target/p10l1-gates/S1/lifecycle.json` | SHA-256 `952cb5f6030dac9a5d7e8cbd4d688fbd3ea50fd1fb1924ec7cbe28316509de0d`; `pass: true`, 23 steps, 117 checks, 0 failed |
| Ports 18081-18083 after the agent's run | free (`ss -ltn`) |
| `SERVICES-LOCAL.md` at part A | SHA-256 `59dc4f06043daceca9bf154c0425d0e8203aff695df6016d5e0e5ae1512f3ebe` (superseded by part B) |

The orchestrator did not rerun `services/test` here. The test count is agent-observed until step 7.
