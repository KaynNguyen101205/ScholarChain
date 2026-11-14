# Record 001: P10-L1 preflight, verification and checkpoint

Author: orchestrator (main session launched in `/home/namkhanh/ScholarChain`), 2026-11-13. Order:
record 000. This record contains only verification, observations and decisions. It records no
implementation, test result or acceptance.

## 1. Sources read

| Source | Revision or hash | Coverage |
|---|---|---|
| `~/cs441-reference/course-project/README.md` | repo commit `a139f4a5bbd1a4b434bc017454526fd2482836a4`; file SHA-256 `6a0eddaddbb91435198ec868699ca99aec22ae8ee5ff515b6f7b34f18e362695`, 3289 lines | Read in full: lines 1-450, 670-842, 1484-1999, 2350-3289. Lines 450-669, 842-1483 and 2000-2349 (datasets, Phases 0-8, Phases 15-16, Hadoop/Spark/S3 Vectors detail) were scanned for service, REST, idempotency, health, readiness and audit terms only (no Phase 10 requirement found there beyond lines 1030 "An API specification or route reference" and 1072 "Idempotency rule" in the Phase 3 contract list) |
| `CLAUDE.md`, `docs/agents.md`, `.claude/agents/service-engineer.md` | as loaded in the main checkout (`07c494e`) and at `46f0428` | `service-engineer.md` is byte-identical in both. See §5 for the constitutional delta |
| No `AGENTS.md` | n/a | None exists in either checkout |
| Existing service/API contracts | none | `modules/services` at `46f0428` holds only `src/{main,test}/scala/.gitkeep`. There is no OpenAPI file or API reference anywhere in the tree. The only service contract is the assignment's "REST API contract" and "Error model" (lines 2388-2578) plus the P9 "Phase 10 consumer contract" (`modules/rag/RUNTIME-RAG-LOCAL.md:313-395`) |
| P9 records 000-028 | see §3 | 023 §8-§11 and Addendum A, 024, 025, 026 §1, §3-§9, 027 in full; 004 in full (launch pattern) |
| `scholarchain.rag.runtime` at `46f0428` | committed bytes | `RuntimePipeline.scala` (entry point, `RuntimeResult`), `StageRunner.scala` (`RuntimeErrorCode`, `RuntimeFailure`), `QueryPlanner.scala` (`PlanRequest`, `PlanError`, `PlanErrorCode`), `Fixture.scala`, `p9-runtime-v2.conf`, core `Ids.scala` (`QueryId`, `EvidenceId`), core `RuntimeRecords.scala` (`EvidenceItem`, `AnswerResponse`) |
| Build | `build.sbt` and `project/versions.properties` at `46f0428` | `services` project definition (lines 211-234) and its ledger |

## 2. Main repository (Phase 5, read-only)

| Item | Observed |
|---|---|
| Path | `/home/namkhanh/ScholarChain` |
| Branch | `publication/phase5-sanitized` |
| HEAD | `07c494e1ddca884ed3bda0e6e3519d1d912d2e53`, single parent `03641870867bcf0bbdc5d413e5b25119279cfed5` |
| Index | 0 staged paths |
| Working tree | 25 modified tracked paths, 829 untracked paths (not ignored). Nothing was stashed, reset, cleaned or switched. No Phase 5 label, ballot, gold-set or return file was opened |

Worktrees (`git worktree list`) before this order: the main checkout, `ScholarChain-phase06` (`234cc8c`,
`phase-06-local-prep`), `ScholarChain-phase07-storage` (`9dd4f11`), `ScholarChain-phase08-embedding`
(`eed8da8`), `ScholarChain-phase09-rag` (`46f0428`), and `scholarchain-e2-c4-32b660f` (detached).
No Phase 10 path or branch existed: `ls -d /home/namkhanh/ScholarChain*` and `git branch -a` show
no `phase10`/`phase-10`/`p10` match.

## 3. Phase 9 checkout (read-only) and handoff verification

| Item | Handoff value | Observed | Result |
|---|---|---|---|
| Path, branch | `/home/namkhanh/ScholarChain-phase09-rag`, `phase-09-rag-local` | same | match |
| Commit | `46f0428f3a94d16a22fbbd1c514ae70c2610c034` | same | match |
| Single parent | `234cc8ccafaa29a6a35791bcc91c0465b687d8df` | same (one parent) | match |
| Index | clean | 0 staged paths | match |
| Untracked | only record 028 | only `docs/agent-runs/phase-09/p9-l1/028-commit-handoff.md` (SHA-256 `cf9a286ad58e0427e423ba2abcd31192fef0e9e0b1ab4db5e32b2d5e04c4757f`) | match, preserved untouched |
| Commit scope | 94 paths | 94 files changed: `build.sbt` 1, `docs/agent-runs` 28, `modules/rag` 47, `prompts/runtime` 3, `prompts/schemas` 3, `tests/adversarial` 12 | match |
| Record 026 SHA-256 | `b3010869ab6139b9a0a67f8852696c93d2e532aa603ed497601f39128fb5c9c7` | same | match |
| Record 027 | acceptance | SHA-256 `d1b4090602003e8a08a778ef64064f2b69f5546ff4e026cab0aeb69361bc7754`. Owner text accepts "snapshot J as LOCAL PREPARATION ONLY"; "does not accept real integration contracts or close full Phase 9"; KL-1, KL-2, KL-4, KL-5 and KL-6 remain open | consistent with the order |

P9 results relied on as historical evidence only (not rerun here): gate I `sbt check` exit 0 with
rag 580 (record 026 §3), 12 questions x 2 replays, INJ-1, over-budget replay, CR5/CR5b APPROVE.

### Corrections carried forward from records 024-026 (verified against the committed code)

- `BUNDLE_OVER_BUDGET` hint is **429**, not 422 (record 023 §8 is superseded): `StageRunner.scala:30`
  `case BUNDLE_OVER_BUDGET extends RuntimeErrorCode(429)`. Its recorded definition
  (`StageRunner.scala:15-24`; `RUNTIME-RAG-LOCAL.md` Phase 10 consumer contract): the per-query
  context budget (at most 64 evidence items, `p9-runtime-v2.conf` `bundle.max-items = 64`) is exceeded
  at stage EVIDENCE after a valid, supported plan ran; deterministic; "Phase 9 therefore proposes
  `retryable: false`, with narrowing the request ... as the client remedy. Phase 10 owns the final
  error body."
- `PLAN_REJECTED`: when `planError` is present, `planError.httpStatusHint` governs
  (`QueryPlanner.scala:124-126`: 400 for `INVALID_QUERY_ID`, otherwise 422). `RuntimeErrorCode`
  PLAN_REJECTED alone is always 422 (CR5-1).
- Replay switches `--max-bundle-items` and `--timeout-ms` (and `--fail`, `--timeout`,
  `--semantic-empty`, `--inject`) are local CLI aids of `FixtureTraceMain`; they are not audited and
  Phase 10 must not expose them (CR5-2). The in-process equivalents are `FaultInjector`,
  `RuntimeConfig.withTimeout` and `.copy(maxBundleItems = ...)`, and the `injections` argument.
- KL-6 (CR5-3): prompt-content hash pinning before any D-LLM use.
- KL-5 (CR4-1): real-registry name matching is a Phase 5/7 integration prerequisite (record 026 §5).

### Exact runtime symbols available to Phase 10 (from `46f0428`)

- `RuntimePipeline.fixture(config: RuntimeConfig = RuntimeConfig.default, faults: FaultInjector = new FaultInjector, log: ReadLog = new ReadLog, fixture: RuntimeFixture = RuntimeFixture.load): RuntimePipeline`
- `RuntimePipeline#run(request: PlanRequest, injections: Vector[CandidateInjection] = Vector.empty, questionId: Option[String] = None): RuntimeResult`
- `new RuntimePipeline(config, fixture: RuntimeFixture, graphStores: GraphStoreFactory, registry: IdentityRegistryPort, semanticSource: SemanticContextSource, synthesizer: AnswerSynthesizer, faults: FaultInjector, clock: () => Instant = ...)`. Note: even this "production" constructor takes a `RuntimeFixture` (the planner and verifier are built from it). A non-fixture pipeline therefore cannot be built from published code today (see record 003, IR-P10-1).
- `PlanRequest(queryId: String, question: String, limit, vectorLimit, maxPathDepth, yearFrom, yearTo: Option[Int], requestedOperations, requestedTemplateIds: Vector[String])`. `queryId` must match core `QueryId` (`qry-` + 8..64 ASCII letters or digits), else PLAN_REJECTED/INVALID_QUERY_ID (400). `question` is 1..500 characters after whitespace collapse.
- `RuntimeResult(request, questionId, injectionCases, plan, planError, resolution, metrics, paths, communities, semantic, evidence: Option[EvidenceSet], injectionPremises, synthesisAttempts, candidates, verdicts, answer: Option[AnswerResponse], abstentionReason, failure: Option[RuntimeFailure], audit: QueryAuditRecord)`; `answer` is `None` exactly when `failure` is set.
- `RuntimeFailure(code: RuntimeErrorCode, stage: StageName, detail: String, planError: Option[PlanError])`; `RuntimeErrorCode` PLAN_REJECTED 422, DEPENDENCY_FAILURE 502, STAGE_TIMEOUT 504, BUNDLE_OVER_BUDGET 429, INTERNAL_ERROR 500.
- Audit/explain: `TraceJson.audit` (`p9-query-audit-v2`, schema `prompts/schemas/p9-query-audit-v2.schema.json`); allowed explain fields are listed in `RUNTIME-RAG-LOCAL.md` "Explain endpoint". Untrusted text fields (`synthesisAttempts[].rawOutput`, candidate `freeText`, semantic item text) must be omitted or served only as quoted, labelled data.
- Core `EvidenceItem` (`evidence-v1`: `evidenceId`, `evidenceType`, `subjectId`, `payloadRef`, `workId`, `sourceUri`, `chunkId`, `graphPath`, `score`, `text`, `provenance`), `EvidenceId` `ev1:<32 lowercase hex>`, `AnswerResponse` (`answer-response-v1`: `queryId`, `bundleId`, `summary`, `researchers`, `claims`, `abstained`, `answerHash`, `provenance`).
- Fixture questions (`p9-l1-runtime-fixture-v1/questions.json`): RQ1-V, RQ1-F, RQ2-V, RQ2-F, RQ2-N, RQ3-V, RQ3-F, AMB, AMB-X, MISS, WIN, EMPTY, with fixed fixture query IDs (for example RQ1-F `qry-p9l1rq1f`).
- Stage timeouts 5000 ms each (9 stages), `stage-threads = 2`, `synthesis.max-retries = 2`. `RuntimePipeline.run` creates a `StageRunner` (its own thread pool) per call. Its thread safety under concurrent `run` calls is **not documented**; Phase 10 must verify it or serialize calls (record 002 §6).

## 4. Phase 10 checkout created

| Item | Value |
|---|---|
| Command | `git -C /home/namkhanh/ScholarChain worktree add -b phase-10-services-local /home/namkhanh/ScholarChain-phase10-services 46f0428f3a94d16a22fbbd1c514ae70c2610c034` (after checking that neither the path nor the branch existed) |
| Toplevel | `/home/namkhanh/ScholarChain-phase10-services` |
| Branch | `phase-10-services-local` |
| HEAD | `46f0428f3a94d16a22fbbd1c514ae70c2610c034`, parent `234cc8ccafaa29a6a35791bcc91c0465b687d8df` |
| Initial status | 0 entries (`git status --porcelain=v1 --untracked-files=all`) before records 000-004 were written |
| Effects elsewhere | Phase 9 status unchanged afterwards (only record 028 untracked); Phase 5 branch and HEAD unchanged (`publication/phase5-sanitized`, `07c494e`) |

## 5. Discrepancies and blockers

1. **Hook root (blocker for implementation from this session).** `guard-dangerous.sh:313-316`
   (`check_outside_project`) blocks every subagent Edit or Write whose canonical path is outside
   `CLAUDE_PROJECT_DIR`. This session was launched in `/home/namkhanh/ScholarChain`, so
   service-engineer, build-engineer and test-engineer cannot write the Phase 10 worktree from here.
   The same limit was recorded in P9 record 004 §1, Phase 6 records 11-12 and Phase 8 record 006,
   which also showed that `cd` or `EnterWorktree` does not move the root. Writing service code
   through Bash, or by the orchestrator inline, would bypass the guard and the one-writer rule, so
   neither is done. **Resolution:** the human launches a fresh Claude Code session inside the Phase
   10 worktree and pastes the continuation order in record 004. Everything else this order allows
   from here was done: verification, worktree creation, the contract and expected values (002), the
   dependency ledger (003), the continuation order (004) and an independent CR-0 review of 002.
2. **Constitution delta between the baseline and the main checkout (observation, not a defect).**
   `git diff --stat 46f0428 07c494e -- .claude CLAUDE.md docs/agents.md`: `docs/agents.md` +6
   lines (SD-14 and the match-scoring/clustering/resolution ownership refinements) and a 1-line
   change in `.claude/agents/hadoop-engineer.md`. The Phase 10 session will load the `46f0428`
   constitution. Neither difference concerns service-engineer, build-engineer, test-engineer or
   code-reviewer. No constitutional file is edited by this order.
3. **No published service contract.** "Follow the existing agreed service boundaries": no service
   boundary has been agreed or published in the repository. The assignment's Phase 10 work order
   (lines 1591-1622), "Runtime microservice graph" (2350-2386) and "REST API contract" (2388-2578),
   plus the P9 consumer contract, are the only sources. Record 002 therefore proposes the
   boundaries; the human may amend them before implementation.
4. **No HTTP library in the ledger.** `project/versions.properties` lists hadoop, scalatest,
   spark, typesafeConfig and upickle only. Record 002 uses the JDK's `com.sun.net.httpserver` and
   `java.net.http` (no new dependency). `services` reaches upickle and Typesafe Config only
   transitively through `core` (the same pattern as KL-4/CR1-13).
5. **Packaging.** `services` declares `JavaAppPackaging` and `DockerPlugin`, and its
   `dockerPreflight` fails when `Compile / mainClass` is empty. Three unit main classes in one
   project leave `mainClass` empty, so per-unit images need a build-engineer change (record 003,
   D-PKG). Local separately runnable units do not need it (record 002 §9).
6. **Default `java` is JDK 21.** JDK 17 is at `/usr/lib/jvm/java-17-openjdk-amd64`; sbt runs with
   `-java-home /usr/lib/jvm/java-17-openjdk-amd64` and the unit JVMs should use
   `/usr/lib/jvm/java-17-openjdk-amd64/bin/java`.
