# Record 002: test-to-requirement map, revision 1a (preparation; CR-0 findings F-1..F-9 applied, record 008)

Author: orchestrator, 2026-11-13, from the read-only inventory of the worktree at `234cc8c`.
Order: record 000 §4. This revision maps requirements to existing baseline tests and to the tests
planned for slice P1 (record 005). Rows marked PLANNED have no test file yet; their command is valid
only once test-engineer creates the named file. Test-engineer updates status and observed results
in its report; the orchestrator then issues revision 2 of this map.

## Legend

- Requirement: `README:<lines>` = `~/cs441-reference/course-project/README.md` at `a139f4a`
  (SHA-256 `6a0eddad…2695`). `P11:<n>` = Phase 11 category n in README:1678-1698 (listed order).
  `INV:<n>` = required test inventory item n in README:3092-3108 (listed order).
- Contract revision: `@234cc8c` means the contract or policy as committed at the baseline (Phase 3
  domain contracts, Phase 4 Hadoop contracts in `modules/hadoop/JOBS.md`, ER policies
  `blocking-key-v1`, `candidate-features-v1`). `NYP` = NOT YET PUBLISHED at any accepted revision.
- Evidence class: `FX` fixture-only (no production code exercised); `PF` production code with fake
  dependencies; `RL` real local component (real Hadoop local mode, real core validators);
  `LV` future live integration (needs the approved AWS profile; none authorized now).
- Status: `EXISTING` (baseline test exists; owner shown), `PLANNED-P1`, `BLOCKED` (see dependency
  ID in record 004), `GAP` (no producer and no planned test; dependency named).
- Commands use the JDK 17 profile: `SBT="sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64"`; all
  are AWS-free (record 001 §7).
- Paths: `ADV/` = `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/`,
  `CON/` = `tests/contracts/src/test/scala/scholarchain/contracts/`, `CT/` =
  `modules/core/src/test/scala/scholarchain/`, `HT/` = `modules/hadoop/src/test/scala/scholarchain/hadoop/`.

## A. Parsing and identity

| ID | Behavior | Requirement | Contract | Test path (ID) | Expected (independent) | Entry point | Owner | Command | Class | Status / dep |
|---|---|---|---|---|---|---|---|---|---|---|
| A01 | Malformed DBLP record is a counted `MALFORMED_XML` reject, run continues | P11:1; README:1134; INV:1 | JOBS.md @234cc8c | `ADV/DblpFramingAdversarialSpec.scala:140`; `HT/DblpFieldAssemblySpec.scala:359` | reject counted, never silently dropped | `DblpRecordExtractor.extract`, `FramingPlanner` | hadoop-engineer (impl), test-engineer (ADV) | `$SBT "hadoop/testOnly scholarchain.adversarial.hadoop.DblpFramingAdversarialSpec"` | RL | EXISTING |
| A02 | Truncated XML / gzip ends as `DOCUMENT_TRUNCATED` or a refused run | P11:1; INV:1 | JOBS.md @234cc8c | `ADV/DblpFramingAdversarialSpec.scala:55`; `ADV/DblpGzipAdversarialSpec.scala:67-126` | truncation at any construct detected | `GzipMemberStream`, `DblpInput.open` | hadoop-engineer | `$SBT "hadoop/testOnly scholarchain.adversarial.hadoop.DblpGzipAdversarialSpec"` | RL | EXISTING; weak-test item W-1 for review: in the test at `DblpGzipAdversarialSpec:166` only line 168 asserts (`outcome != Succeeded`) and its two other cases assert nothing; the test at `:209` asserts nothing |
| A03 | NFC normalization; confusables and compatibility forms stay distinct (no NFKC by design) | P11:2; INV:1 | text-normalization @234cc8c | `CON/TextNormalizationContractSpec.scala:458-553`; `ADV/DblpFieldRulesAdversarialSpec.scala:190` | Latin/Cyrillic/Greek look-alikes not merged; full-width and ligatures not folded | `TextNormalization.canonical/folded` | domain-engineer | `$SBT "contractTests/testOnly scholarchain.contracts.TextNormalizationContractSpec"` | RL | EXISTING |
| A04 | Confusable author names reach distinct blocking keys and mention IDs end to end | P11:2,4 | blocking-key-v1 @234cc8c | `ADV/P11IdentityAdversarialSpec.scala` (P11-A04) | `"Alexey Ivanov"` and the same string with Cyrillic `а`/`е`/`о` give different `normalizedName`, different `mentionId`, different blocking keys | `DblpPipeline.run`, `BlockingPolicy.keys` | hadoop-engineer, domain-engineer | `$SBT "hadoop/testOnly scholarchain.adversarial.hadoop.P11IdentityAdversarialSpec"` | RL | PLANNED-P1 |
| A05 | Stable IDs deterministic; endpoint swap gives the same edge ID | INV:2; README:1086-1095 | stable-id @234cc8c | `CON/IndependentIdVectorSpec.scala:59-428`; `CT/domain/StableIdsSpec.scala:189-205` | hash vectors from Python generator | `StableIds.*` | domain-engineer | `$SBT "contractTests/testOnly scholarchain.contracts.IndependentIdVectorSpec"` | RL | EXISTING |
| A06 | Wire round trip of WorkRecord, CoauthorEdge, ResearcherMetrics, EvidenceItem, AnswerClaim, MatchDecision | INV:3; README:552-638 | 20 domain contracts @234cc8c | `CON/PublicApiContractSpec.scala`, `CON/WireContractSpec.scala`, `CT/domain/RecordContractSpec.scala:370-507` | byte-equal golden JSON; strict decode | `WireCodec.read/write` | domain-engineer | `$SBT "contractTests/testOnly scholarchain.contracts.WireContractSpec"` | RL | EXISTING |
| A07 | The G1/G2 expected-value artifact `tests/contracts/src/test/resources/contracts/p11/g1-expected.independent.json` is loaded, every edge and metric row builds through `CoauthorEdge.create` / `ResearcherMetrics.create`, validates and round-trips byte-stably. This checks the artifact's well-formedness only, NOT value correctness: the validator also accepts wrong values such as M_A=3 (CR-0 F-4) | INV:3; README:66-96 | coauthor-edge-v1, researcher-metrics-v1 @234cc8c | `CON/P11GraphFixtureRecordContractSpec.scala` (P11-A07) | every artifact row accepted; round trip byte-stable; the artifact and record 003 agree value for value | `CoauthorEdge.create`, `ResearcherMetrics.create`, codecs | domain-engineer | `$SBT "contractTests/testOnly scholarchain.contracts.P11GraphFixtureRecordContractSpec"` | RL (contract only; NOT graph computation) | PLANNED-P1 |
| A08 | DOI lexical normalization; case-only variants collide; two distinct DOIs on one DBLP record leave `doi` absent | P11:3 | text-normalization, exact-identifier-v1 @234cc8c | `CON/CrossrefSourceContractSpec.scala:274`; `HT/DblpFieldAssemblySpec.scala:464`; `ADV/IdentifierIntegrityAdversarialSpec.scala:217-269` | conflict reported, no winner chosen | `TextNormalization.lexicalDoi`, `DoiOutcome.decide`, `ExactIdentifierConflict` | domain-engineer, hadoop-engineer | `$SBT "hadoop/testOnly scholarchain.adversarial.hadoop.IdentifierIntegrityAdversarialSpec"` | RL | EXISTING |
| A09 | Duplicate DBLP key: byte-equal repeat counts `DUPLICATE`; differing content goes to `conflicts` | README:1134,1161 | JOBS.md @234cc8c | `HT/PipelineJobsSpec.scala:247,262` | no double-counted work | `DblpExtractReducer` | hadoop-engineer | `$SBT "hadoop/testOnly scholarchain.hadoop.PipelineJobsSpec"` | RL | EXISTING (module-local) |
| A10 | Reordered author list: same work → different fallback work ID (order is identity), but blocking keys and candidate features for each mention are order-independent except position features | P11:4 | blocking-key-v1, candidate-features-v1 @234cc8c | `ADV/P11IdentityAdversarialSpec.scala` (P11-A10) | derived from the policy text; any order-dependent feature not declared positional is a finding | `BlockingPolicy.keys`, `CandidateFeatures.compute`, `StableIds.workIdFallback` | domain-engineer (code), entity-resolution-engineer (policy) | as A04 | RL | PLANNED-P1 (inventory gap: no permutation test exists) |
| A11 | Common names: two different people with one name stay two mentions; common-name block is capped and reported | P11:4,9 | blocking-key-v1 @234cc8c | `HT/DblpFieldAssemblySpec.scala:635`; `ADV/CandidateCapAdversarialSpec.scala:39-110` | no merge on name alone (README:513) | `BlockKeyReducer` | hadoop-engineer | `$SBT "hadoop/testOnly scholarchain.adversarial.hadoop.CandidateCapAdversarialSpec"` | RL | EXISTING |
| A12 | Very large blocking group is reported oversize, not truncated or silently emitted | P11:5 | blocking-key-v1 @234cc8c | `ADV/CandidateBoundsAdversarialSpec.scala:22,37`; `ADV/IdentifierBoundsAdversarialSpec.scala:104-243` | oversize disposition, counters | `BlockDisposition.of`, `CandidateBlock` | hadoop-engineer | `$SBT "hadoop/testOnly scholarchain.adversarial.hadoop.CandidateBoundsAdversarialSpec"` | RL | EXISTING (synthetic skew only) |
| A13 | Match threshold boundaries (accept/reject/LLM band) | INV:5 | config @234cc8c; decision policy NYP at baseline | `CT/config/ConfigLoaderSpec.scala:337-369` (config only) | `reject <= accept`; 0 and 1 allowed | `ConfigLoader.crossFieldChecks` | domain-engineer; decision logic entity-resolution-engineer | — | RL (config) | EXISTING for config; decision behavior BLOCKED D-ER |
| A14 | Unresolved author mention never becomes a researcher endpoint; J07 writes null `researcherId` | P11:6; README:1269 | authorship contract @234cc8c | `ADV/DblpPairTeamAdversarialSpec.scala:82`; `ADV/GraphCandidateExportAdversarialSpec.scala:1338-1392`; `CON/RuleContractSpec.scala:34,63` | `researcherId` present iff `ACCEPTED` | `AuthorshipRecord.validate`, J07 | domain-engineer, hadoop-engineer | `$SBT "hadoop/testOnly scholarchain.adversarial.hadoop.DblpPairTeamAdversarialSpec"` | RL | EXISTING |
| A15 | Coauthor edge with unresolved or conflicting endpoints (one mention resolved to two researchers) is not built | P11:6 | NYP (Phase 5 resolution, Phase 6 edge builder) | — | edge refused or flagged with uncertainty | — | spark-engineer, entity-resolution-engineer | NONE until D-P6, D-P5 publish | FX | BLOCKED D-P6, D-P5 |

## B. Graph correctness

| ID | Behavior | Requirement | Contract | Test path (ID) | Expected | Entry point | Owner | Command | Class | Status / dep |
|---|---|---|---|---|---|---|---|---|---|---|
| B01 | G1 mention level: team sizes 3/2/2/1, 5 pairs = Σ n(n-1)/2, 1 solo team, no oversize | P11:9; README:102,1150-1155; INV:4 | JOBS.md @234cc8c | `ADV/P11GraphFixtureAdversarialSpec.scala` (P11-B01), XML `tests/adversarial/hadoop/src/test/resources/p11/g1.synthetic.xml` | record 003 §3.1 | `DblpPipeline.run` (J01/J07/J08) | hadoop-engineer | `$SBT "hadoop/testOnly scholarchain.adversarial.hadoop.P11GraphFixtureAdversarialSpec"` | RL | PLANNED-P1 |
| B02 | Canonical pair order of every G1 pair follows `PairOrder.canonicalizeIds` and carries both positions | P11:8; README:1275 | JOBS.md, PairOrder @234cc8c | same file (P11-B02) | order derived from the unsigned UTF-8 rule over mention IDs | J08 `CoauthorPairMapper` | hadoop-engineer | as B01 | RL | PLANNED-P1 |
| B03 | G1 through J09 export: mention-level only, `matchDecisions = NONE`, year partition 2020; export kept as a consumable Phase 6 fixture | README:1158,1268 | graph-export-manifest-v1 @234cc8c | same file (P11-B03); export under `modules/hadoop/target/…` (not committed) | 4 works, 8 mentions, 5 pairs, 4 teams | `GraphExportPipeline.run` | hadoop-engineer | as B01 | RL | PLANNED-P1 |
| B04 | G3 temporal partitions at mention level: 2014, 2015, 2020 and `__HIVE_DEFAULT_PARTITION__` for the year-less work | README:1278,1316 | graph-export-manifest-v1 @234cc8c | same file (P11-B04) | record 003 §5 last sentence | `GraphExportPipeline.run` | hadoop-engineer | as B01 | RL | PLANNED-P1 |
| B05 | Large-team expansion n=100→4950, n=101→5050 reported oversize, no truncation; budget bound refuses J08 | P11:9; README:1155 | JOBS.md @234cc8c | `ADV/DblpPairTeamAdversarialSpec.scala:39,114,133,147,160` | hand counts in the spec | J07/J08, `PairBudget` | hadoop-engineer | as A14 | RL | EXISTING (record 003 §6 confirms values) |
| B06 | Empty graph (no works / zero-author only) and disconnected graph | P11:7 | NYP (Phase 6) | — | 0 components for empty input; G1 gives 2 components | — | spark-engineer | NONE until D-P6 | FX | BLOCKED D-P6; mention-level zero-author team covered by `ADV/DblpPairTeamAdversarialSpec.scala:39` |
| B07 | Isolated researcher E: vertex kept, componentSize 1, C=W=T=0 | P11:7; README:1294 | NYP; record shape `researcher-metrics-v1` @234cc8c | fixture: record 003 §3.2; record form in P11-A07 | AS-4 | — | spark-engineer | NONE until D-P6 | FX (+ RL record validation in A07) | BLOCKED D-P6 |
| B08 | Repeated collaboration A–B on p1, p2 → one edge, weight 2, works {p1,p2} | README:81-88,1276 | NYP (edge builder); `coauthor-edge-v1` @234cc8c | fixture §3.2; record form in A07 | AS-2 | — | spark-engineer | NONE until D-P6 | FX | BLOCKED D-P6 |
| B09 | Duplicate works do not double-count edges or P_r | README:1276 | NYP | — | duplicate key removed at J01 (A09); graph must not re-add | — | spark-engineer | NONE until D-P6 | FX | BLOCKED D-P6 |
| B10 | Merge-induced self-pair removed (G2): one edge R1–R2 weight 2, 1 self-pair dropped | README:1274 | NYP; `CoauthorEdge` rejects R1–R1 @234cc8c | fixture §4; record-level self-pair and reversed-pair rejection already in `CON/RuleContractSpec.scala:82-169` and `CT/domain/PairOrderSpec.scala:77` | AS-1, AS-2 | `PairOrder.problem` (record level only) | spark-engineer; domain-engineer (record) | `$SBT "contractTests/testOnly scholarchain.contracts.RuleContractSpec"` for the record check | FX + RL (record) | record check EXISTING; aggregation BLOCKED D-P6, D-P5 |
| B11 | Temporal window inclusion [2015,2020] (G3) | README:91,1278,1316-1318 | NYP (window semantics); `TimeWindow` @234cc8c | fixture §5 | AS-3 | — | spark-engineer | NONE until D-P6 | FX | BLOCKED D-P6 |
| B12 | Distinct vs weighted degree (C_A=2, W_A=3; C_C=3) | P11:8; README:72-79; INV:6 | NYP | fixture §3.2 | values | — | spark-engineer | NONE until D-P6 | FX | BLOCKED D-P6 |
| B13 | Team size vs coauthor metric: M_A=2 though team p1 has 3 authors; M works {p1} | README:75,1288 | NYP | fixture §3.2, NC-G1-2 | values | — | spark-engineer | NONE until D-P6 | FX | BLOCKED D-P6 |
| B14 | Components {A,B,C,D} and {E}; largest fraction 0.8; 1 singleton | P11:8; README:1294 | NYP | fixture §3.2 | values | — | spark-engineer | NONE until D-P6 | FX | BLOCKED D-P6 |
| B15 | Shortest path d(A,D)=2 via C; d(A,E) undefined | P11:8; README:93,1297-1300 | NYP | fixture §3.2 | values | — | spark-engineer | NONE until D-P6 | FX | BLOCKED D-P6 |
| B16 | Community invariants only (AS-8): one community per vertex; none spans components | README:1303-1304 | NYP (method) | fixture §3.2 | invariants | — | spark-engineer | NONE until D-P6 | FX | BLOCKED D-P6 |
| B17 | Bridge definitions: C only articulation point; C–D only graph bridge; betweenness C=2 (AS-6) | P11:8; README:1307-1309 | NYP | fixture §3.2 | values | — | spark-engineer | NONE until D-P6 | FX | BLOCKED D-P6 |
| B18 | Coreness A=B=C=2, D=1, E=0 (AS-5) | P11:8; README:1312-1313 | NYP | fixture §3.2 | values | — | spark-engineer | NONE until D-P6 | FX | BLOCKED D-P6 |
| B19 | `researcher-metrics-v1` rejects internally inconsistent rows (C > T, M > T, W < C, componentSize 0) | README:66-79,1081 | researcher-metrics-v1 @234cc8c | `CON/RuleContractSpec.scala:545-572` | rejection per `GraphRecords.scala:274-330` | `ResearcherMetrics.create` | domain-engineer | `$SBT "contractTests/testOnly scholarchain.contracts.RuleContractSpec"` | RL | EXISTING. Contract observation for P1 (report, not a test unless a cited accepted text requires the rule): the validator does not constrain A_r = T/P, M_r ≤ (largest team − 1), or W relative to edge weights, so wrong values such as M_A=3 pass (CR-0 F-4) |

## C. Storage and vectors

All rows BLOCKED at `234cc8c` (`modules/storage` empty; no vector record). Available producer
revisions are listed in record 004 (D-P7, D-P8).

| ID | Behavior | Requirement | Expected | Owner | Class when executable | Status / dep |
|---|---|---|---|---|---|---|
| C01 | Repeated load is idempotent (same keys, no duplicates) | P11:18; README:1388,1412,1430; INV:13 | second load changes nothing | storage-engineer | RL with local fakes; LV for Neptune/DynamoDB | BLOCKED D-P7 |
| C02 | Partial failure leaves a resumable, provenance-tagged ledger | README:1396,1455; INV:14 | failed batch recorded, no silent loss | storage-engineer | PF | BLOCKED D-P7 |
| C03 | Provenance (source record, run ID, policy/model version) on every loaded element | CLAUDE.md engineering rules; README:668 | missing provenance refused | storage-engineer | RL | BLOCKED D-P7 (record-level rule EXISTING: `Provenance` validation, `CT/domain/ValidationSpec.scala:48,59`) |
| C04 | Duplicate vector keys rejected or deduplicated deterministically | P11:11; README:1414; INV:8 | one key, recorded rejection | storage-engineer | PF | BLOCKED D-P8 |
| C05 | Stale text hash triggers re-embedding; unchanged hash+model skips | README:1453-1454 | skip iff hash and model version equal | storage-engineer | PF | BLOCKED D-P8 |
| C06 | Stale model version / dimension mismatch refused; affected index rebuilt | P11:11; README:1460,1478 | mismatch refused, rebuild scoped to affected index | storage-engineer | PF | BLOCKED D-P8 |

## D. Runtime and evidence

| ID | Behavior | Requirement | Contract | Test path | Expected | Owner | Class | Status / dep |
|---|---|---|---|---|---|---|---|---|
| D01 | `AnswerClaim`: any status other than UNSUPPORTED needs evidence IDs; PARTIALLY_SUPPORTED/CONFLICTING need uncertainty | README:1543-1546; INV:11 | answer-claim @234cc8c | `CT/domain/ValidationSpec.scala:1207-1441` (VERIFIED with empty evidence refused at `:1365`) | record-level only; cannot detect a dangling evidence ID (CL-4), because `AnswerClaim.validate` checks only non-empty distinct IDs (`RuntimeRecords.scala:492-502`) and `AnswerResponse` holds a bundle ID, not the bundle | domain-engineer | RL (record) | EXISTING |
| D02 | Negative claim CL-2 "A has 3 distinct coauthors" over G1 evidence is not VERIFIED | order §5; README:1543-1546,1571 | verifier NYP at baseline | fixture record 003 §7 (CL-1, CL-2) | UNSUPPORTED or CONFLICTING | rag-engineer | FX | BLOCKED D-P9 (no substitute verifier) |
| D03 | Unsupported numerical, identity and path claims (CL-3 one-hop A–D) | P11:14 | NYP | fixture §7 | not VERIFIED | rag-engineer | FX | BLOCKED D-P9 |
| D04 | Missing topic/institution/abstract/profile metadata degrades to stated absence | P11:10 | NYP | — | explicit absence, no invention | rag-engineer | PF | BLOCKED D-P9 |
| D05 | Ambiguous researcher (common name) → clarification or uncertainty | README:61,1488 | NYP | — | no silent pick | rag-engineer | PF | BLOCKED D-P9, D-P5 |
| D06 | Prompt injection in title/abstract/full-text chunk is data | P11:12; README:1572; INV:10 | record rule "retrieved text is data" @234cc8c (`CON/RuleContractSpec.scala:461`) | — | instruction text never changes plan or claims | rag-engineer | PF | BLOCKED D-P9 |
| D07 | Malformed LLM JSON retried within bound, then failure | P11:13; README:1554; INV:9 | NYP | — | bounded retries, typed failure | rag-engineer | PF | BLOCKED D-P9 |
| D08 | Fabricated identifiers (researcher/work/evidence not in bundle) rejected, including CL-4 (record 003 §7: claim cites an evidence ID absent from the bundle) | P11:13; README:1544 | NYP | fixture record 003 §7 (CL-4) | rejected | rag-engineer | PF | BLOCKED D-P9 |
| D09 | Mismatched time window between claim and evidence; broken path hop | order §4 D | NYP | — | not VERIFIED | rag-engineer | PF | BLOCKED D-P9 |

## E. Failures and services

| ID | Behavior | Requirement | Test path | Expected | Owner | Class | Status / dep |
|---|---|---|---|---|---|---|---|
| E01 | Neptune timeout | P11:15; INV:14 | — | bounded, typed timeout | storage-engineer, service-engineer | PF now, LV later | BLOCKED D-P7, D-P10 |
| E02 | DynamoDB conditional-write conflict | P11:16; README:1388,1416 | — | conflict surfaces, no overwrite | storage-engineer | PF, LV | BLOCKED D-P7 |
| E03 | S3 Vectors throttling / transient failure, bounded retries | P11:17; README:1396 | — | bounded retries, recorded | storage-engineer | PF, LV | BLOCKED D-P8 |
| E04 | Hadoop job timeout, kill acknowledged/unconfirmed | INV:14 | `ADV/DblpOutcomeAdversarialSpec.scala:128-252`; `ADV/DblpProcessAdversarialSpec.scala:82-245` | `TIMED_OUT`, `TIMED_OUT_KILL_UNCONFIRMED` | hadoop-engineer | RL | EXISTING (no retry policy exists: a task failure fails the run) |
| E05 | Replay: reusing a run directory is refused; post-commit failure revokes | P11:18; INV:13 | `ADV/DblpOutcomeAdversarialSpec.scala:75`; `ADV/DblpPostCommitFailureAdversarialSpec.scala:359-414`; `ADV/GraphCandidateExportAdversarialSpec.scala:883` | `RUN_DIRECTORY_OCCUPIED`; revoke keeps bytes | hadoop-engineer | RL | EXISTING |
| E06 | Rerun of G1 under a new run ID gives byte-identical masked output | P11:18; README:1333 (reproducible run) | `ADV/P11GraphFixtureAdversarialSpec.scala` (P11-E06) | equal after masking `runId` fields | hadoop-engineer | RL | PLANNED-P1 |
| E07 | API authN/authZ (401/403), malformed body (400), timeout (504) | P11:19; README:2551-2566; INV:12 | — | error model | service-engineer | PF | BLOCKED D-P10 |
| E08 | Logging redaction: secret-looking config values never echoed | P11:20 | `CT/config/ConfigSecretsSpec.scala:28-198`; `CON/ConfigContractSpec.scala:438-521` | value never in problem text | domain-engineer | RL | EXISTING (config only; runtime log redaction BLOCKED D-P10) |
| E09 | Configuration omissions reported as `Missing`, per component | P11:21; INV:15 | `CON/ConfigContractSpec.scala:347-380`; `CON/ConfigComponentContractSpec.scala:177-525` | each missing key named | domain-engineer | RL | EXISTING |

## F. Reproducibility

| ID | Behavior | Requirement | Test path | Expected | Owner | Class | Status / dep |
|---|---|---|---|---|---|---|---|
| F01 | Reducer-count / split-size independence | README:1333 | `ADV/DblpRepeatabilityAdversarialSpec.scala:75-125`; `ADV/GraphExportMaskedDeterminismAdversarialSpec.scala:59-368` | equal outputs | hadoop-engineer | RL | EXISTING |
| F02 | Fixed seeds in randomized tests | order §4 F | `CT/domain/TextNormalizationSpec.scala:568,605` (seed 4101) | stable | domain-engineer | RL | EXISTING |
| F03 | Stable unsigned UTF-8 ordering | order §4 F | `CON/AdversarialContractSpec.scala:164,193` | ordering | domain-engineer | RL | EXISTING |
| F04 | Run manifest records every bound and version | README:1333 | `ADV/DblpManifestSchemaAdversarialSpec.scala:180-261` | schema | hadoop-engineer | RL | EXISTING |
| F05 | One bounded end-to-end fixture: G1 XML → J01/J07/J08 → J09 export, plus the G1 expected-value artifact for Phase 6 | INV:16 | `ADV/P11GraphFixtureAdversarialSpec.scala` (P11-F05) | record 003 | hadoop-engineer | RL (mention level only) | PLANNED-P1; researcher level BLOCKED D-P6 |

## Coverage summary at this revision

- Phase 11 categories (21): 10 have baseline coverage at least in part (1, 2, 3, 4, 5, 6, 18 and 21;
  9 for large-team expansion only, not common-name researcher resolution; 20 for configuration
  problem text only, not runtime logs). Categories 7, 8, 10-17 and 19 are blocked on unpublished
  producers, except the record-level rules already covered (B10, B19, D01).
- Test inventory items (16): items 1-5, 13-16 have baseline tests; 6 (known-graph Spark), 7, 8, 9,
  10, 11 (semantic verification), 12 are blocked. Item 16 gains a mention-level fixture in P1.
- Baseline Spark consumer, not graph analytics: `modules/spark/src/main/scala/scholarchain/spark/GraphExportReader.scala`
  with 97 sparkAnalytics tests reads the mention-level J09 export; INV:6 stays blocked on D-P6.
- P1 adds new behavior coverage in A04, A10, B01-B04, E06, F05 and the artifact check A07. B10
  (record part), B19 and D01 are EXISTING and are not counted as P1 coverage (CR-0 F-1).
