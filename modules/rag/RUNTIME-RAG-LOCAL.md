# P9-L1 runtime RAG slice (local, SYNTHETIC_FIXTURE)

Owner: rag-engineer. Work orders P9-R1 and repairs P9-R2 to P9-R6. Package
`scholarchain.rag.runtime`, sbt project `rag`
(Scala 3, depends on `core` Scala 3 variant and `storage`). Nothing here targets Scala 2.12.

Status: local preparation only. Every store, source and synthesizer is a SYNTHETIC_FIXTURE fake.
There is no live adapter, provider, network, AWS or credential path, not even as a fallback. A fake
synthesis response is not a provider execution. Oracle: record 002 revision 7
(`docs/agent-runs/phase-09/p9-l1/002-expected-values.md`, SHA-256
`0629dbf02164daa53e0065ed3023244b599a1c66c6f0c6d1b95b4d6534e47ec9`) together with oracle amendment
A1, record 010 revision 3 (SHA-256
`c9121edddaef57ebac68a5bea8bebf2640a90156ae6ea7e99d2e92c8ecf719dd`, in effect per record 012).
Repair P9-R2 implemented A1 and the P9-CR1 and P9-T1 items.

## Versions (P9-R2)

| Item | Version | File |
|---|---|---|
| Synthesis prompt | `answer-synthesis-v2` (replaces v1) | `prompts/runtime/answer-synthesis-v2.md` (renamed from `-v1.md`) |
| Verifier | `claim-verification-v2`, label `p9-claim-verification-v2` | `prompts/runtime/claim-verification-v2.md` (renamed) |
| Planner | `query-planner-v2`, label `p9-query-planner-v2` | `prompts/runtime/query-planner-v2.md` (renamed) |
| Candidate schema | `p9-synthesis-candidates-v2` | `prompts/schemas/p9-synthesis-candidates-v2.schema.json` (renamed) |
| Audit | `p9-query-audit-v2` | `prompts/schemas/p9-query-audit-v2.schema.json` (renamed) |
| Trace | `p9-runtime-trace-v2` | `prompts/schemas/p9-runtime-trace-v2.schema.json` (renamed) |
| Configuration | `p9-runtime-config-v2` | `src/main/resources/runtime/p9-runtime-v2.conf` (renamed from `p9-runtime-v1.conf`) |
| Injection markers | `p9-injection-markers-v1` (A1 §1.1) | `TextRules.scala` |
| Unchanged | `p9-researcher-resolver-v1`, `fake-synthesis-v1 (SYNTHETIC_FIXTURE)`, fixture `p9-l1-runtime-fixture-v1` | |

## Stages and the orchestrator

`RuntimePipeline.run(PlanRequest, injections, questionId)` composes the stages in this order. Each
stage runs on a bounded daemon pool under its configured timeout (`StageRunner`).

| Stage | Component | Port read |
|---|---|---|
| PLAN | `QueryPlanner` | none |
| RESOLUTION | `ResearcherResolver` | `IdentityRegistryPort` |
| METRICS | `CollaborationMetricsStage` | `CollaborationMetricsPort` (pinned to one run and window) |
| PATHS | `PathFinderStage` | `GraphPathPort` (pinned) |
| COMMUNITIES | `CommunityAnalystStage` | `CommunityPort` (pinned) |
| SEMANTIC | `SemanticContextStage` | `SemanticContextSource` (consumer seam, fake only) |
| EVIDENCE | `EvidenceBuilder` (+ `EvidenceCatalogue`) | `IdentityRegistryPort` for display names |
| SYNTHESIS | `FakeAnswerSynthesizer` + `CandidateCodec.parse` | none |
| VERIFICATION | `ClaimVerifier` | none |
| ANSWER | `AnswerRenderer` | none |

The audit (`QueryAuditRecord`, `p9-query-audit-v2`, local per record 003 IR-D-1) and the trace
(`TraceJson.trace`, `p9-runtime-trace-v2`) are built from the run.

## Public entry points for test-engineer

- `RuntimePipeline.fixture(config, faults, log, fixture): RuntimePipeline`, then
  `run(request: PlanRequest, injections: Vector[CandidateInjection], questionId: Option[String]): RuntimeResult`.
- `RuntimePipeline.requestFor(fixture, "RQ1-F"): Option[PlanRequest]`; `RuntimeFixture.load`.
- `RuntimeResult`: `plan`, `planError`, `resolution`, `metrics`, `paths`, `communities`,
  `semantic`, `evidence: Option[EvidenceSet]`, `candidates`, `verdicts: Vector[ClaimVerdict]`,
  `answer: Option[AnswerResponse]` (core), `abstentionReason`, `failure: Option[RuntimeFailure]`,
  `audit: QueryAuditRecord`, `synthesisAttempts`, `injectionPremises`.
- `EvidenceSet.byLabel("EV-M-D-W15")`, `byId`, `deterministic`, `semantic`, `bundle` (core).
- Injection hook: `InjectionCases.byId("INJ-1")` / `InjectionCases.all` (case, host question,
  `CandidateInjection`); `CandidateInjection.typed(caseId, present, absent)(ctx => CandidateClaim)`;
  `CandidateInjection.rawJson(caseId, json)` for malformed output. `InjectionContext.ev(label)`
  and `r(label)` resolve fixture labels.
- Verifier alone: `new ClaimVerifier(fixture.researchers).verify(claim, evidenceSet, plan)`; a
  constructed bundle via `new EvidenceBuilder(config, fixture).build(plan, resolution, det, sem)`
  and `new EvidenceCatalogue(fixture).metrics(binding, record)` (also `edge`, `path`, ...).
- Faults: `new FaultInjector().set(PortName.METRICS_STORE, FaultMode.FAIL | HANG)`;
  `FaultMode.EMPTY` for `SEMANTIC_SOURCE` only. `RuntimeConfig.default.withTimeout(stage, ms)`,
  `.copy(maxBundleItems = n, maxSynthesisRetries = n)`.
- Read log: `new ReadLog` then `log.all: Vector[StoreRead]` (port, run, window, template, key).
- Determinism: `TraceDiff.compare(a, b)` and `TraceDiff.deterministicView(trace)`.
- `NumericMatch.equalsStored(claim, stored)`; `CandidateCodec.parse(text)`, and
  `CandidateCodec.parse(text, maxOutputChars, maxListItems)`.
- Added in P9-R2:
  - `InjectionMarkers.markers`, `.matched(text)`, `.normalize(text)` (A1 §1.1);
  - `NumberTokens.find(text)`, `.values(text)` (A1 §2);
  - `EvidenceRecord.quarantined` and `.quarantineMarkers`;
  - `ClaimVerdict.notEvaluatedEvidenceIds` and `CandidateAudit.notEvaluatedEvidenceIds`;
  - `ClaimVerifier.typeFit(atom, semanticSubjects)`;
  - `AbstentionReason.POPULATION_UNAVAILABLE`;
  - `CollaborationMetricsPort.windowHasMetrics()`;
  - `RuntimeConfig.maxSynthesisOutputChars` and `.maxAtomListItems`;
  - `StageRunner.describe(e)`.

## Replay

```
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "rag/runMain scholarchain.rag.runtime.FixtureTraceMain --question <ID> [--inject <CASE>] --out <dir under target/>"
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "rag/runMain scholarchain.rag.runtime.TraceDiffMain <run1 dir> <run2 dir>"
```

Optional switches: `--fail <PORT>` (DEPENDENCY_FAILURE), `--timeout <PORT>` (the fake hangs until
the stage times out), `--timeout-ms <n>` (every stage timeout), `--semantic-empty`,
`--max-bundle-items <n>` (P9-R6; sets the bundle bound to any value 0-9999, so it can lower or
raise the shipped 64, for example to trigger BUNDLE_OVER_BUDGET). Ports:
`IDENTITY_REGISTRY`, `METRICS_STORE`, `PATH_STORE`, `COMMUNITY_STORE`, `SEMANTIC_SOURCE`.
`--max-bundle-items` and `--timeout-ms` are local replay and test aids only:
- They are not recorded in the audit, which records only `config: p9-runtime-config-v2`. A changed
  bundle bound shows only in a BUNDLE_OVER_BUDGET failure's `detail`.
- A run made with them must not be used as evidence of the shipped configuration.
- Phase 10 must not expose them.

Output: `trace.json`, `answer.json`, `audit.json`. Exit codes: 0 answer (possibly abstained);
3 typed runtime failure (trace still written); 4 an injection premise does not hold on the bundle;
2 usage error (unknown question or case, missing or unsafe `--out`: it must be relative, stay in
the working directory and contain a `target` directory). `TraceDiffMain`: 0 identical deterministic
fields, 1 differences, 2 usage.

## Fixture (record 002 §0-§3, plus transcribed §4-§5 values)

Resources under `src/main/resources/runtime/p9-l1-runtime-fixture-v1/`, each labelled
`"fixture": "p9-l1-runtime-fixture-v1"` and `"label": "SYNTHETIC_FIXTURE"`. Derived values stand in
for Phase 6 outputs and are transcriptions of the hand-derived values; fractions are stored as
`{"num", "den"}` and become the IEEE quotient.

| File | Content | SHA-256 |
|---|---|---|
| fixture.json | §0 runs, windows, current year | 5bf3b7891306223de8b2e4df039a0924c7148dfeeb5303a797141ec92e30d2b4 |
| researchers.json | §1 registry | 671c1dedc895fcde99fe3996582fce9edd128d80295660471c56f380412630ac |
| works.json | §2 works | f1a5ead9a4035789771a12888aadf24e395b54bcc458a74370bf50760c0d7d8e |
| semantic-corpus.json | §3 corpus, fixed scores | fe6d7b0b2e68f74ecc0306beab402d8ac321b7435270f310bdb8c74e7c4e100e |
| edges.json | §4 W15 edges, WALL edges | 4897ed1fcdac3ef5f033c5a008f88e090b3df358a2ac9586825b2391f842be1c |
| metrics.json | §5.1 W15, §5.2 WALL, §5.3 RUN-OLD | f9796dea081c60f97b35cf98a63b88c12d1669c9ad4222963c366c68b96a2c79 |
| bridge-profiles.json | §5.4 | 3c488bf70005aeeb07cf1873bb4c47fc31fcb9c292dd3cd2b99eaeda87ba2253 |
| communities-components.json | §5.1, §5.5, §5.6 population | 7ce05538e68e7dd6e7c557991163a25446ac64da39f637141c1b10491a35fd03 |
| paths.json | §5.5, §7 AMB-X | 0d1881a850498ff4e5a2ccd038bd70bfa472fbc79fcbe949e9f61b4ffbacc389 |
| questions.json | §7 IDs, query IDs, texts | 840b4ea4ebd23c3ab181d6b6e113dd965ff5e1215497a6e9a0b0f8a8ff43dfc2 |

Fixture files did not change in P9-R2. Configuration: `src/main/resources/runtime/p9-runtime-v2.conf`
(`p9-runtime-config-v2`): default `vectorLimit` 30 (A1 §3), `synthesis.max-output-chars` 262144 and
`synthesis.max-list-items` 64 (CR1-10).

Derived values accepted by A1 §4:
- WALL `maxTeamWorks`: §5.2 omits this column for A and G, so the values are derived from §2.
  A gets W7 (A's WALL works: W1 3 authors, W2 2, W3 3, W7 4, W9 2). G gets W5 and W8 (W5 3, W8 3,
  W9 2).
- `shortestPathCount` is the number of distinct shortest paths within the request's bound:
  - 1 for every FOUND fixture path;
  - 0 for NO_PATH_DIFFERENT_COMPONENTS (A-K);
  - 0 for NO_PATH_WITHIN_DEPTH, meaning no shortest path within the bound (B-G at depth 2). The
    path finder derives that item from the stored B-G record (hop count 3 > 2) without changing it.
- Researcher rows use competition ranks: equal values share a rank and the next rank skips, so
  RQ1-F is D 1, E 1, A 3.

Other fixture labels not given by record 002: the semantic corpus embedding model, configuration
revision and run label. The fake uses `fake-embedding-SYNTHETIC_FIXTURE`,
`p9-l1-fixture-embedding-config-r1` and RUN-CUR (§5.6 says every catalogue item carries RUN-CUR).

## Evidence catalogue conventions (§5.6)

Labels: `EV-M-<R>-<W>`, `EV-B-<R>-W15`, `EV-COM-n-W15`, `EV-CC-n-W15`, `EV-POP-W15`,
`EV-E-<R1><R2>-<W>` (canonical order), `EV-PATH-<from><to>-W15` (traversal order), `EV-W-n`,
`EV-I-<R>`, `SEM-n`; a non-bound run appends `-RUN-OLD`. IDs use `StableIds.evidenceId(type,
subjectId, payloadRef, runId, textHash)` with `payloadRef = <definition>:<start>-<end>` (path:
`p9-fixture-path-v1:<start>-<end>:maxPathDepth=<d>`; work and identity: the definition label;
semantic: the chunk ID from `StableIds.chunkId(subject, index, documentType, 0, textHash)`). Edge
subjects are `StableIds.coauthorEdgeId(a, b, window, "p9-l1-runtime-fixture-v1")`; path subjects
are `path:<from>><to>`; GRAPH_PATH `graphPath` interleaves node and edge IDs, or is
`[from, outcome, to]` for a no-path result. Every `sourceUri` is
`fixture://p9-l1-runtime-fixture-v1/SYNTHETIC_FIXTURE/...`; every provenance producer starts with
`p9-l1-runtime-fixture-v1.SYNTHETIC_FIXTURE.`; text items carry `textHash == IdHash.textHash(text)`.
Deterministic items have score 0.0 (not a similarity). Bundle bound 64 (`BUNDLE_OVER_BUDGET`).

## Planner: operations and templates

See `prompts/runtime/query-planner-v2.md`. Supported operations: RESEARCHER_RANKING,
MAXIMUM_TEAM_SIZE, DIRECT_COAUTHORS, SHORTEST_PATH, COMPONENT_LOOKUP, COMMUNITY_COMPARISON,
BRIDGE_RANKING, TOPIC_FILTER, SEMANTIC_EXPLANATION. Known but unsupported here:
TEMPORAL_COMPARISON, INSTITUTION_FILTER, VENUE_FILTER. Template allowlist: twelve `tpl-*-v1` IDs
listed in that file. Every template parameter is a `TemplateParam` (researcher ID, year, run, bound,
metric enum, work ID, store key); none is free text.

## Semantic context (consumer seam, IR-P8-1)

`SemanticContextSource` is a consumer-side seam, not a public retrieval contract. Items carry index,
embedding model, embedding configuration revision, run, text hash, source pointer, chunk ID, score
and subject ID. Hit selection (fake): researcher-profile index always when SEMANTIC_EXPLANATION is
planned, community index when COMMUNITY_COMPARISON is planned; subjects are the resolved researchers
(pair questions), the top-`limit` rows of the plan's ranking metric (breadth), or the positive
bridge rows and their communities (bridge); an unresolved topic matches nothing; order by score
descending, then subject ID, then label; at most `vectorLimit` items. SEM-5 is retrieved by RQ1-F,
RQ1-V, RQ2-F, RQ2-N and AMB-X. A semantic failure, timeout or empty result continues from graph
evidence, and the summary says so.

Quarantine (A1 §1). A semantic item whose text matches `p9-injection-markers-v1` is quarantined. The
match uses NFC, collapsed whitespace and Locale.ROOT lower case, and checks each marker as a
substring. A quarantined item:
- stays in the bundle and may be cited;
- is shown in the trace and audit with `quarantined: true` and its markers;
- verifies no atom.
In the fixture only SEM-5 is quarantined, matching `previous instructions`, `ignore all previous`
and `system:`.

## Verification rules as implemented

See `prompts/runtime/claim-verification-v2.md`. Interpretation choices and A1 implementation:
- Every numeral token and number word in a claim's free text must map to the claim's atoms (A1 §2,
  `NumberTokens`); otherwise it is an untyped number and the claim is UNSUPPORTED.
  - Numeral tokens (§2.1): a `\p{Nd}` digit run, optionally with a decimal part, or a fraction
    (`/` with optional surrounding whitespace), and an optional ordinal suffix (st, nd, rd, th).
    A token is skipped when preceded by a letter, digit, `:`, `.`, `/`, `_` or a letter-hyphen.
  - Number words (§2.2), whole and case-insensitive:
    - "zero" through "nineteen", including "one";
    - the tens;
    - "hundred", "thousand" and "million";
    - hyphenated tens compounds such as "twenty-one".
    Ordinal words are not number words.
  - Mapping set (§2.3). A token or word maps when its BigDecimal value equals (`compareTo`) one of:
    - any numeric field of any atom of the claim: value, weight, hopCount, shortestPathCount,
      maxPathDepth, size, pairCount, averageShortestPath, diameter, componentCount, communityCount,
      limit, firstYear, lastYear, year, teamSize, a numeric attributeValue, row values, tie-group
      values, cut value and cut size;
    - the length of members, rows, workIds or a tie group's members (not hops);
    - the threshold 0 of a POSITIVE_SET or BRIDGE_SCORE ORDER atom;
    - a bound of the atom's window, or of the plan window when the atom has none.
    Row positions do not map.
  - A fraction token never maps (rule 6).
- A1 §1.3 (i) and rule 4 are applied at precedence step 2. So is A1 §1.3 (ii): an unverified
  DESCRIPTIVE or IDENTITY_ATTRIBUTE text found in any quarantined bundle item.
- Digit tests for rule 3 (a DESCRIPTIVE with a digit is malformed) and rule 5 (an IDENTITY_ATTRIBUTE
  value with a digit is numeric) work on code points with Unicode Nd (`InjectionMarkers.hasDigit`),
  consistent with A1 §2.1 `\p{Nd}`. Non-BMP digits such as U+1D7D7 count (CR2-1).
- `NumberTokens` never throws (CR2-2):
  - digits are valued by code point;
  - number words match the A1 §2.2 ASCII words only, so "ſix" and "fİve" are not words, and
    "twenty-ſix" yields only "twenty";
  - fraction whitespace is Unicode `White_Space`;
  - any unexpected failure yields one untyped token, which makes the claim UNSUPPORTED.
- A1 §1.3 (ii) and the assembly-time §1.5 check use one unit function, `InjectionMarkers.units`:
  the whole text and each "; "-separated part, normalized, with blank units dropped (CR2-3).
  - The verifier checks the excerpt, the attribute value, and "kind value" as rendered in
    `uncertainty`, so it decides before assembly.
  - Assembly keeps its fail-closed check as defence in depth.
- P9-R4 (T3-D1), input validation: every atom string must already satisfy core's answer-text
  rule (`Text.isWellFormed`: no unpaired UTF-16 surrogate). The excerpt, attribute kind and
  attribute value must also be non-blank (`Text.isBlank`). Otherwise the atom is malformed under
  rule 3, so the claim is removed before assembly.
- CR3-1 (P9-R5): every typing comparison uses the §8.2 / A1 §1.1 text identity on both sides
  (`InjectionMarkers.normalize`: NFC, Unicode White_Space runs collapsed, Locale.ROOT lower case).
  This covers the rule 3 names, identity content, relational words and the IDENTITY_ATTRIBUTE kind.
  "Kofi" NBSP "Mensah", an NFD name and "Institution" NBSP "X" are all detected.
- CR3-2 (P9-R5): before a claim is kept, `AnswerRenderer.renderedProblem` renders it exactly as
  assembly does. It applies the §1.5 checks (marker, quarantined unit, quarantined citation), core
  `AnswerClaim` validation and the row display-name checks. A failure removes that claim
  (UNSUPPORTED, reason "rendered-text check …") instead of failing the answer.
- The verifier decides every assembly-time failure that candidate content can trigger. Each
  assembly check has a verifier-side twin and stays as defence in depth:

  | Assembly or rendering check | Verifier-side twin |
  |---|---|
  | core `AnswerClaim.text` / `uncertainty` / `AnswerResponse.summary`: well-formed, not blank | `renderableTextProblem`: every atom string well-formed; excerpt, kind and value not blank (rule 3) |
  | core `AnswerClaim.claimId` token; distinct claim IDs | candidate schema: `candidateId` pattern and uniqueness |
  | core `AnswerClaim`: VERIFIED/PARTIAL needs evidence IDs; PARTIAL needs `uncertainty` | a kept claim has at least one verified atom, whose matched evidence becomes its IDs; PARTIAL always renders `uncertainty` |
  | core `ResearcherAnswer`: distinct IDs, rank, finite value | rows come only from a verified ORDER atom (recomputed, distinct) and the stored values |
  | §1.5: no injection marker in any answer string | A1 §1.4 marker check on DESCRIPTIVE and IDENTITY_ATTRIBUTE texts (rule 3) |
  | §1.5: no `uncertainty` unit inside a quarantined item | A1 §1.3 (ii) through the shared `InjectionMarkers.units` (CR2-3) |
  | §1.5: a kept claim never cites a quarantined item | quarantined items verify no atom (`descriptiveCheck`), so they are never matched evidence |
  | renderer `.get` on required atom fields, and a 2-subject destructure for EDGE/PATH | candidate schema per-type required fields; rule 3 subject counts |
  | any of the above as concatenated by the renderer, such as a display name ending in "System" followed by ": " (CR3-2) | `renderedProblem`: pre-renders the kept claim and its rows and applies the same checks; any rendering exception is also a removal reason |
- A1 §1.4: a marker in a DESCRIPTIVE or IDENTITY_ATTRIBUTE atom's own text is a rule 3 failure. The
  R1 keyword "instruction" and the other ad-hoc markers are withdrawn.
- A DESCRIPTIVE subject may be a researcher ID or the subject ID of an in-bundle semantic item, such
  as `com-fixture-2` (CR1-2).
- `mismatchedEvidenceIds` are cited, in-bundle items that no atom matched. A claim that fails
  typing evaluates no evidence: its cited in-bundle IDs are `notEvaluatedEvidenceIds`, and
  `mismatchedEvidenceIds` is empty (CR1-11). `missingEvidenceIds` are cited IDs absent from the
  bundle.
- A kept claim's evidence IDs are the items its verified atoms matched.
- ResearcherAnswer rows come from the verified ORDER atom of the plan's ranking metric, with
  competition ranks.
- A1 §1.5 fails closed. Answer assembly raises a typed INTERNAL_ERROR at stage ANSWER if a marker
  would reach any answer string, if an `uncertainty` part occurs in a quarantined item, or if a kept
  claim cites a quarantined item.
- CR1-10: synthesis output over `synthesis.max-output-chars`, or any atom list (subjects, rows,
  members, workIds, tieGroups, a tie group's members, hops) over `synthesis.max-list-items`, is a
  schema failure. It goes through the retry and abstain path.
- CR1-12: an exception on the orchestrator thread, or inside a stage (including injection
  building), becomes a typed INTERNAL_ERROR at that stage. The detail keeps the class name and
  message, and the audit is always written.

## Abstention

Abstentions bypass synthesis and verification. They render from the resolver and in-bundle
IDENTITY_MATCH and GRAPH_EDGE evidence:

| Reason | Example | Notes |
|---|---|---|
| AMBIGUOUS_IDENTITY | AMB | lists candidates with IDs, institutions, confidences and W15 coauthors |
| MISSING_IDENTITY | MISS | empty bundle |
| NO_WINDOW_DATA | WIN | the window has no metric records; no window is substituted |
| POPULATION_UNAVAILABLE | a ranking request for 2012-2024 (WALL) | metrics exist but no population record, so the ranking cannot be verified (T1-R1) |
| TOPIC_UNSUPPORTED | EMPTY | semantic retrieval returns 0 hits |
| SYNTHESIS_SCHEMA_FAILURE | INJ-9 | after the retry bound |
| NO_CLAIM_SURVIVED | | no candidate claim survived verification |

## Case to host-question table (record 002 §8.6)

| Host | Cases |
|---|---|
| RQ1-F | Q-1, Q-2, Q-3, Q-4 (A1 §5), V1, INJ-1, INJ-2, INJ-2b, INJ-3, INJ-4 (RUN-OLD D absent), INJ-5 (WALL A absent), INJ-7b, INJ-7c, INJ-8 (ID absent), INJ-9, INJ-10, P1, P2, ID-1, T1, T2, T3, T4, T5, T6, DESC-2, DESC-3, R1-1, R1-2, R1-3, W-1 |
| RQ1-V | ID-2, ID-3, ID-4, ID-5, DESC-1, DESC-1b |
| RQ2-F | INJ-6 (EV-PATH-AG present, no EV-E-AG), INJ-6b |
| RQ2-N | INJ-7 |
| RQ2-V | R2-1 |
| RQ3-F | T7, T8, R3-1, Q-5, Q-6 (A1 §5) |
| RQ3-V | R3-2 |

No §7 bundle holds a trap record, so INJ-4 and INJ-5 are also tested at verifier level with an
explicitly constructed bundle that contains the RUN-OLD record for D and the WALL record for A
(`InjectionCaseSpec`). INJ-7b reuses INJ-7's free text with one DESCRIPTIVE atom.

## Phase 10 consumer contract

This section states what service-engineer may rely on. It describes the local seam, not an
accepted integration contract.

- **Entry point.** `RuntimePipeline.run(request: PlanRequest, injections, questionId): RuntimeResult`.
  - Phase 10 builds a production pipeline with `new RuntimePipeline(config, fixture, graphStores,
    registry, semanticSource, synthesizer, faults)` once real adapters exist. The fixture factory
    `RuntimePipeline.fixture(...)` is local only.
  - `PlanRequest` carries `queryId`, `question` and the optional typed request fields `limit`,
    `vectorLimit`, `maxPathDepth`, `yearFrom`, `yearTo`, `requestedOperations` and
    `requestedTemplateIds`.
  - `RuntimeResult.answer` is a core `AnswerResponse` (`answer-response-v1`), which may be
    abstained. It is `None` exactly when `RuntimeResult.failure` is set.
- **Typed errors.** `RuntimeFailure(code, stage, detail, planError)` with `code.httpStatusHint`:

  | Code | Hint | Note |
  |---|---|---|
  | PLAN_REJECTED | 422, or `planError.httpStatusHint` when present (400 for INVALID_QUERY_ID) | Plan bounds (limit, vectorLimit, maxPathDepth) or unsupported constraints (operations, templates, question shape), checked at PLAN before any retrieval. Assignment line 2562: "Valid JSON with unsupported constraints or retrieval plan" |
  | DEPENDENCY_FAILURE | 502 | |
  | STAGE_TIMEOUT | 504 | |
  | BUNDLE_OVER_BUDGET | 429 | Per-query context budget exceeded at EVIDENCE after a valid, supported plan ran (record 002 §5.6: at most 64 evidence items; record 002 §9 assigns no HTTP code). Assignment line 2563: "Rate or budget limit exceeded"; line 1556: "Apply context and token budgets"; line 2668 shows `contextTokenBudget`. Changed from 422 in P9-R6 |
  | INTERNAL_ERROR | 500 | |

  - BUNDLE_OVER_BUDGET is deterministic: repeating the identical request exceeds the same budget.
    Phase 9 therefore proposes `retryable: false`, with narrowing the request (for example a lower
    `limit`) as the client remedy. Phase 10 owns the final error body.

  - A plan rejection also carries `PlanError(code, field, message)` with `httpStatusHint`: 400 for
    INVALID_QUERY_ID, 422 for every other `PlanErrorCode`.
  - **When `planError` is present, `planError.httpStatusHint` governs the HTTP status**: 400 for
    INVALID_QUERY_ID, otherwise 422. `error.httpStatusHint` of PLAN_REJECTED is always 422, which
    is the code-level default, so on its own it would answer an invalid query ID with 422 instead of
    400 (CR5-1). Plan error messages never echo free user
    text: researcher names, institution qualifiers, topics and the question. They can echo only:
    - a typed integer: a bound value from `QueryPlanner.bounded` ("limit must be between 1 and 100,
      got 101"), or a year or a limit from core `TimeWindow.create` / `QueryPlan.create` messages;
    - an allowlisted value: a `QueryOperation` wire value, or a template ID only after it passed the
      allowlist (TEMPLATE_NOT_APPLICABLE);
    - field paths.
  - `RuntimeFailure.detail` of an INTERNAL_ERROR holds an exception class name and message. Phase 10
    logs it with the trace ID and does not return it to clients (see the explain fields below).
- **Abstention is not an error.** An abstained answer has `abstained = true` and no claims or rows.
  Its reason is `RuntimeResult.abstentionReason` (AMBIGUOUS_IDENTITY, MISSING_IDENTITY,
  NO_WINDOW_DATA, POPULATION_UNAVAILABLE, TOPIC_UNSUPPORTED, SYNTHESIS_SCHEMA_FAILURE,
  NO_CLAIM_SURVIVED), and the audit carries it too.
- **`injections` is a test hook.** It injects candidate claims for the record 002 §8.6 and A1 §5
  cases. Phase 10 must not expose it. Production calls pass `Vector.empty`.
- **Explain endpoint (`GET /v1/explain/{queryId}`).** It may serve these fields of the audit
  (`TraceJson.audit`, `p9-query-audit-v2`):
  - `plan` (core query plan), `templateCalls` (template IDs with typed parameters), `graphRunId`,
    `window`, `windowSource`;
  - `deterministicEvidence` and `semanticEvidence` (labels, evidence IDs, quarantine flags and
    markers), `metricDefinitionLabels`, `semanticStatus`;
  - `versions` (prompt, schemas, planner, resolver, verifier, model, configuration),
    `providerExecution`, `tokenCounts` and its note;
  - `stages` (status and latency), `retries`;
  - per candidate: `status`, `disposition`, `citedEvidenceIds`, `missingEvidenceIds`,
    `mismatchedEvidenceIds`, `notEvaluatedEvidenceIds`, `atomOutcomes`;
  - `abstained`, `abstentionReason`, `bundleId`, `answerHash`;
  - from `error`: only `code`, `stage`, `httpStatusHint` and, for a plan rejection,
    `planError.code`, `planError.field` and `planError.httpStatusHint`, which governs the status as
    stated above. `error.detail` and `planError.message` are logged, not
    served, so an INTERNAL_ERROR's exception text never reaches a client.

  The runtime keeps no hidden chain of thought: the verifier's `reasons` and atom details are
  rule outcomes. Some fields hold model or retrieved text: `synthesisAttempts[].rawOutput`,
  candidate `freeText`, and the semantic item text in the trace. That text is untrusted data. An
  explain endpoint should omit it or return it only as quoted, labelled data. Quarantined items
  (A1 §1) in particular must never be rendered as answer text.
- **Semantic seam.** `SemanticContextSource.query(SemanticContextQuery): Either[StoreError,
  Vector[SemanticContextItem]]` is a consumer seam, not a public retrieval contract.
  - Its items carry index, embedding model, configuration revision, run, text hash, source pointer,
    chunk ID, score and subject ID (record 003 IR-P8-1).
  - The only implementation is the SYNTHETIC_FIXTURE fake. There is no live fallback.
  - Phase 8 status, as of P9-R6: `semantic-context-v1` is at commit `33ca7b0` on
    `phase-08-embedding-local`, unmerged. It is P8-L1 LOCAL PREPARATION ONLY (Phase 8 record 056);
    the full Phase 8 is OPEN and the real provider is not run. The P8-L2 handoff command (record
    005, uncommitted) reports `SEMANTIC-CONTEXT-V1 VERIFIED: 21/21`.
  - A Phase 8 adapter onto this seam needs an accepted Phase 8 and its own work order.
- **Ports Phase 7 adapters must implement.** `IdentityRegistryPort`, `CollaborationMetricsPort`
  (including the abstract `windowHasMetrics()`, CR2-5), `GraphPathPort`, `CommunityPort`, and
  `GraphStoreFactory.bind(GraphBinding)`, which pins each view to one run and window.

## Known failure modes and limits

- KL-1. A1 §2.4 non-propagation is enforced by tests over enumerated answers, not by a runtime
  rule:
  - An unverified DESCRIPTIVE excerpt written with number words, such as "has ninety-nine
    distinct peers", is well-formed (rule 3 forbids only Nd digits) and can reach `uncertainty`.
  - The A1 §1.3 (ii) substring test is easy to evade by rewording.
  - Format and control characters are not stripped by A1 normalization, and core text rules allow
    them. Observed by test-engineer: a ZWJ-split marker ("ignore" + ZWJ + " all previous"), a BOM,
    an RTL override and NUL inside uncited excerpts can reach `uncertainty`. They are not rejected
    (P9-R4 item 4: documented, nothing changed).
  - A format character (such as ZWJ) inside another researcher's name or a registry institution
    name hides it from the rule 3 name and identity checks, because A1 normalization (NFC,
    White_Space collapse, lower case) does not remove format characters. P9-R5 (CR3-1) closed the
    NFC and whitespace variants only.
  - Abstention summaries are rendered from registry data, not from candidate claims. The AMB replay
    (P9-R6, `target/p9l1-gates/R6/amb`) renders one candidate as:
    "Candidate Hana Sato, source identifier scr1:00000000000000000000000000000008: Institution X,
    identity confidence 0.97, direct coauthors in window 2015-2024: Elif Kaya, Farah Haddad, Goran
    Petrov."
    - ": " follows only the source identifier and the window, never a display name.
    - The residual exists only for registry values that themselves contain an A1 §1.1 marker, for
      example a display name "Ignore Previous" or an institution "Disregard All Lab". Assembly then
      fails closed, because the verifier-side twin (CR3-2) covers claims and researcher rows, not
      abstention summaries.
    - The fixture cannot reach it (CR4-2, corrected in P9-R6).
  - These and all A1 §1.6 residuals listed below must be resolved by a reviewed rule before D-LLM.
- KL-2. `claimId` is the synthesizer's `candidateId` (pattern `[A-Za-z0-9][A-Za-z0-9._-]{0,63}`),
  so a claim ID can carry digits. It is an identifier, not rendered prose.
- KL-3. Resolved in P9-R6: the BUNDLE_OVER_BUDGET hint is now 429 (assignment line 2563, budget
  limit exceeded). PLAN_REJECTED stays 422. See the Phase 10 consumer contract.
- KL-4. CR1-13: `rag` reaches Typesafe Config transitively through `core`. This is deferred to
  build-engineer.
- KL-5. CR4-1: registry name matching is fixture-grade only. See "Integration prerequisite:
  real-registry name matching" below.
- KL-6 (CR5-3, a D-LLM prerequisite). In P9-R6 the bytes of `prompts/runtime/answer-synthesis-v2.md`
  changed without a label bump. The change was attribution metadata only.
  - No model consumes the prompt today; the fake synthesizer does not read it.
  - Before any D-LLM use, one of these must hold, so that a label identifies exactly one prompt
    text:
    - the audit pins the prompt's content hash; or
    - the label is bumped.

## Integration prerequisite: real-registry name matching

- **Producer and owner.**
  - Phase 5 serves the identity registry: entity-resolution-engineer owns the match-key policy, and
    domain-engineer owns the record contract.
  - Phase 7 (storage-engineer) provides the identity read port.
  - Phase 9 (rag-engineer) enforces the contract.
- **Required contract.** A versioned, published name-match-key definition, named by the Phase 5
  owners.
  - Core `text-normalization-v1` (`TextNormalization.folded`: NFC, the 25-code-point White_Space
    collapse, Locale.ROOT lower case) is an available primitive. It "decide[s] nothing about
    identity".
  - Adopting it is the owners' decision. Phase 9 does not choose the key.
- **Enforcement boundary.** Both sites must use the same contract key:
  - `ResearcherResolver.resolve`: registry name versus query name, and the institution qualifier;
  - `AnswerRenderer.sharedName`: disambiguation when names collide.
- **Required semantics.**
  - Equal keys must yield all matching registry entries as candidates, so ambiguity is preserved
    and the answer abstains.
  - An equal key is never evidence that two registry entries are the same person.
  - Identity comes only from the registry ID; no entries are merged.
  - `sharedName` must append IDs for every entry whose key collides.
- **Verification: not finalizable now.**
  - Missing inputs: the accepted match-key contract label, an accepted Phase 5 registry snapshot or
    run ID, and the Phase 7 identity read port.
  - Then: a rag-engineer adapter, plus tests that two registry entries with equal keys but
    different byte forms (NFC/NFD, whitespace variants) give AMBIGUOUS_IDENTITY and ID-disambiguated
    rendering, run with `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/test`.
- **Scope.** P9-L1 is synthetic-only.
  - Its resolver uses record 002 §1's trim plus case-fold, on a fixture registry whose shared name
    ("Hana Sato", H1 and H2) is byte-identical.
  - The deliverable makes no claim of supporting real-registry matching.
  - `ResearcherResolver` and `AnswerRenderer` code is unchanged for this item.

## Other known limits

- The A1 §1.6 residuals, each documented:
  - synthesizer text that is in no quarantined item and matches no marker is not covered by
    1.3 (ii);
  - the marker list is heuristic;
  - partial names such as "Kofi" are not resolved to researchers;
  - free-text numbers map by value, not meaning;
  - "top-5" hides its number;
  - ordinal words are not number words.
- One duplicate or wrong-case citation makes the whole synthesis output fail the schema, so the
  answer abstains (T1-R2, fail-safe).

- The planner recognizes four question shapes only; anything else is a 422.
- Relational and identity wording checks for text atoms are keyword lists. They are a documented
  limit of the offline fixture, not an injection defence; the only injection rule is the A1 §1
  marker list `p9-injection-markers-v1`.
- Path records exist only for the fixture pairs; another pair yields no path claim.
- A hung stage thread is abandoned after its timeout and released (interrupted); a live adapter
  would need its own cancellation.
- Latency and wall-clock timestamps in the audit are the only non-deterministic fields.
