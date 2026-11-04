# 4E design consultation: domain-engineer (verbatim report) (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
STATUS: COMPLETE
OWNER: domain-engineer
WORK ORDER: 4E design consultation, docs/agent-runs/phase-04/next-slice-4e/02-design-consultation-order.txt, "domain-engineer" section (C1, Q2, C7/D4). Read-only. The build variants are `core` (Scala 3) and `core212` (Scala 2.12). Everything proposed here is shared source and must compile and pass tests in both.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I only used Read. Grep and Glob were not in my tool set, and I did not use Bash because the order says "run nothing".
TEST RESULTS: none run (read-only)
VALIDATION RESULTS: none run. Every claim about existing code below cites a file and line I read.
ASSUMPTIONS:
- A1. No Hadoop code reads `ConfigLoader` or `HadoopConfig`. This comes from 01:50. I could not search to confirm it.
- A2. D1 places the pure blocking and feature functions in `modules/core`. Hadoop may depend only on `core`, so no other place works for code that Hadoop calls (CLAUDE.md module table).
- A3. `SourceSubjectKind` has WORK and MENTION members. ExactIdentifiers.scala:364 and :611-618 use them, and JOBS.md:694 names them.
RISKS:
- R1. The `mc1` and `cbk1` prefixes are not reserved. `VenueId`, `InstitutionId` and `TopicId` therefore accept them as namespaced IDs, which is the same issue as RR5 (JOBS.md:638) and the precedent at Ids.scala:355-359.
- R2. A candidate or block ID can repeat across runs with different bounds while some content differs. This is on purpose and copies how `eig1` treats `memberLimit` (ExactIdentifiers.scala:805, :1093-1098).
- R3. Under D4 option A, `HadoopConfig` gains a constructor parameter. That is a source break for any consumer that pattern-matches it. A1 says there are none, but I could not confirm that.
- R4. The field description "Most candidates kept per author mention" (ConfigFields.scala:503) implies truncation. I propose new wording. I have not confirmed whether any generated reference pins this description.
MANUAL ACTION REQUIRED: The human chooses D4 (option A, or the run-parameter alternative) and confirms C1. The decision texts are below.
BLOCKED-ON OWNER: none. These items depend on other owners:
- entity-resolution-engineer: the key families, fallback order, feature catalog and missing rules (D1, Q1 to Q4), and the outcome when the per-mention cap is exceeded.
- hadoop-engineer: whether block member lines are published (record B2), what J06 reads to compute features, and the driver's config-loading step.
- factory-engineer: any constitutional path refinement that D1 needs.
- test-engineer: independent vectors under `tests/contracts`.
BLOCKED-ON EVIDENCE: n/a
NEXT GATE: The orchestrator merges the three consultations, then code-reviewer reviews the design, then the human decides C1, D1 and D4.

DESIGN

1. C1: the additive records

What exists today. `MatchDecision` (`match-decision-v1`, GraphRecords.scala:598-617) is the only linkage record. Its ID is `md1:H(sourceId, targetId, policyVersion, runId)` and includes the run (StableIds.scala:303-322). Nothing in core is called a candidate apart from `CoauthorPairCandidate`, which is a same-work mention pair (SourceRecords.scala:756-759).

Proposal. Add one new file, `MatchCandidates.scala`, in package `scholarchain.domain`, with its own registry, `CandidateContracts`. `DomainContracts` stays at 20 records (PublicApiContractSpec.scala:70-78), and the C5 registry is untouched (ExactIdentifiers.scala:1750-1758). The style copies C5: sealed abstract classes and case objects, no Scala 3 `enum`, no `Option.when`, `distinctBy` or `toIntOption`, and tables written as pattern-match methods (ExactIdentifiers.scala:23-26).

B1. `CandidateBlock`, schema `candidate-block-v1`. One blocking key and its members.
- Fields:
  - `blockId: CandidateBlockId`
  - `blockingPolicyVersion`
  - `subjectKind` (`SourceSubjectKind`, WORK or MENTION only)
  - `family`: a token from the catalog of `blockingPolicyVersion`
  - `level: Int`: 0 for a primary key, n for the n-th fallback
  - `parentBlockId: Option[CandidateBlockId]`: present exactly when `level > 0`
  - `keyText`: text, not a token, because names contain spaces
  - `memberCount: Long`: distinct subjects, at least 2. Singletons are counted, not emitted.
  - `maxBlockSize: Int` and `oversize`, where `oversize == memberCount > maxBlockSize`
  - `disposition`: `EXPANDED`, `OVERSIZE_REKEYED` or `OVERSIZE_UNEXPANDED`
  - `memberDigest`, `members`, `provenance`
- ID: `cbk1:H(blockingPolicyVersion, subjectKind, family, level, keyText)`. The ID names the key, not the content, so a J06 task can cite a block without holding its members. Content is bound by `memberCount` and `memberDigest`.
- Disposition rules:
  - `EXPANDED` requires `!oversize`.
  - `OVERSIZE_REKEYED` means the members went to fallback blocks whose `parentBlockId` is this block.
  - `OVERSIZE_UNEXPANDED` means no fallback is left, so no pairs come from this block. This is reported, never truncated.
- Members: either the complete list, strictly ascending by `subjectId` under UnsignedUtf8, or empty with `provenance.sourcesPointer = members-by-block:<blockId>`. The rules are the C5 group rules at ExactIdentifiers.scala:807-813 and :1034-1092, but listing is separate from `oversize`, so Hadoop can choose a listing limit.
- `memberDigest`: the C5 streaming `Builder` pattern (ExactIdentifiers.scala:284-358) over the sorted distinct subject IDs, with the tag `scholarchain.candidate-block-members`.
- The nested value `CandidateBlockMember(subjectId, source: SourceRef)` is a `ValueCodec`, like `ExactGroupMember` (ExactIdentifiers.scala:735-797).

B2. `CandidateBlockMembership`, schema `candidate-block-membership-v1`. This is needed only if Hadoop publishes the target of the pointer. Fields: `blockId`, `subjectKind`, `subjectId`, `provenance` (the member's SourceRef and the policy). The natural key is `(blockId, subjectId)`, so it needs no ID of its own. If J06 needs per-side data to compute features, the projection `CandidateSide` (section 2) can be nested here, so it is versioned with the feature set. This depends on hadoop-engineer.

M. `MatchCandidate`, schema `match-candidate-v1`. It means "these two records are worth comparing". It is not a decision.
- Fields:
  - `candidateId: MatchCandidateId`
  - `subjectKind` (WORK or MENTION, and the same for both sides)
  - `leftId`, `rightId`
  - `left: SourceRef`, `right: SourceRef`
  - `blockIds: Vector[CandidateBlockId]`
  - `exactGroupIds: Vector[ExactGroupId]`
  - `exactConflictIds: Vector[ExactConflictId]`
  - `features: Vector[CandidateFeature]`
  - `blockingPolicyVersion`, `featureSetVersion`
  - `provenance`
- Stable ID:
  `mc1:H(subjectKind, leftId, rightId, left.sourceType, left.snapshot, right.sourceType, right.snapshot, blockingPolicyVersion, featureSetVersion)`
  - The tag is `scholarchain.match-candidate`, with scheme `v1`, framed by `IdHash` (StableIds.scala:6-8, :42-43).
  - The run, the bounds, the block list, the features and the clock are not inputs. So a different RunId gives the same ID (class C4).
  - Snapshots are inputs, following the `eio1` location-identity precedent (StableIds.scala:479-510).
  - One ID that carries two different contents within a run is a collision. The producer must fail on it, like `OBSERVATION_ID_COLLISION` (JOBS.md:681).
- Validation:
  - The ID is recomputed.
  - `leftId` and `rightId` parse as `MentionId` or `WorkId` for the kind.
  - Pair ordering: `PairOrder.problem(leftId, rightId)`, so the order is strictly ascending and a self-pair is rejected (StableIds.scala:140-150).
  - Each side passes `datasetSource` (ExactIdentifiers.scala:205-213), and each subject is bound to its source by `SourceAssertionRules.subjectProblem` (ExactIdentifiers.scala:628-630).
  - The three ID lists are each strictly ascending, and `blockIds.nonEmpty || exactGroupIds.nonEmpty`, so every candidate has a cited reason.
  - Both labels must be in their supported allowlists. Anything else is "unsupported".
  - `provenance.sources` is exactly the sorted distinct `{left, right}`.
  - `provenance.policyVersion == blockingPolicyVersion`, and the model and prompt versions are null (the C5 `versionRules` pattern, ExactIdentifiers.scala:183-203).
  - Same-record exclusion (for example, two mentions of one work) is policy, enforced by the blocking functions and not by the schema. Whether that rule is final is ER's call (Q2).

Features. `CandidateFeature(name, status, value: Option[Long])`:
- `status` is `PRESENT`, `MISSING_LEFT`, `MISSING_RIGHT` or `MISSING_BOTH`, and `value` is present exactly when the status is `PRESENT`.
- The catalog of `featureSetVersion` gives each name a kind: `COUNT` (at least 0), `FLAG` (0 or 1) or `DISTANCE` (at least 0).
- `features` must list exactly the catalog, in name order, so a feature can never be silently left out.
- Values are integers only. A similarity is sent as its numerator and denominator counts (for example, intersection and union). This keeps any number in [0,1] that looks like a score out of Phase 4, and avoids rendering doubles.

Vocabulary rules that stop the record reading as a decision:
- There is no field for a decision, outcome, confidence, score, threshold, rules fired, reason codes, researcher ID or `decidedAt`. The strict decoder (`r.finish()`, for example GraphRecords.scala:794) rejects any extra key.
- A catalog test rejects family or feature names that contain score, confidence, probability, decision, accept, reject, threshold, same, identity, resolved or link.
- The Scaladoc states: "candidate generation only; not identity, not a match".
- J04 agreement appears only as cited group and conflict IDs. Whether it is also a feature is ER's call (Q4).

What can be reused from `MatchDecision`. None of the record itself. Its `features: Map[String, Double]` (GraphRecords.scala:604) has free-form keys, doubles and no missing state. `MatchOutcome`, `confidence` (:687) and the run in `md1` are all decision semantics. Reuse the infrastructure instead: `IdCompanion`, `IdHash`, `Errors`, `PairOrder`, `UnsignedUtf8`, `SourceRef`, `Provenance`, `SourceSubjectKind`, and the C5 digest and pointer patterns. `match-decision-v1` stays unchanged. Phase 5 can cite candidate IDs later through a new version of its own schema.

Additive ID changes:
- Ids.scala gains `CandidateBlockId` (`cbk1`) and `MatchCandidateId` (`mc1`). They are not added to `ReservedPrefixes`, following the precedent at Ids.scala:355-359.
- StableIds.scala gains `candidateBlockId(...)` and `matchCandidateId(...)`, validated the same way as `exactIdentifierGroupId` (StableIds.scala:516-536).

2. Where the pure functions live, and their versions (if D1 picks core)

Location:
- New package `scholarchain.blocking` under `modules/core/src/main/scala/scholarchain/blocking/`. A separate package gives D1 a clean path to name.
- `BlockingPolicy.scala`: the label, the family catalog, the fallback order, the exclusions, and the pure total functions `mentionKeys(work, i)`, `workKeys(work)` and `fallbackKeys(key)`. They return `Either` and read no clock, randomness, locale or environment.
- `CandidateFeatures.scala`: the catalog, the `CandidateSide` projection (`fromMention(work, i)` and `fromWork(work)`), and `compute(left, right): Vector[CandidateFeature]`.
- Records and IDs stay in `scholarchain.domain`.
- Tests go in `modules/core/src/test/scala/scholarchain/blocking/`, plus synthetic goldens and an ID-vector file in `src/test/resources/domain/`, made by `modules/core/tools/gen_candidate_goldens.py`, as in 4D.

Inputs:
- `AuthorMention.normalizedName` is the documented blocking input (SourceRecords.scala:128-129).
- `TextNormalization.folded` (TextNormalization.scala:112-116). It does no accent or punctuation folding (:58-61), so any further key folding is a new rule under the blocking label. It is never a change to `text-normalization-v1`.

Versions:
- `BlockingPolicy.Version = "candidate-blocking-v1"` and `CandidateFeatures.Version = "candidate-features-v1"`. Each has a `supported` allowlist. Both are code constants, like `TextNormalization.Version` (TextNormalization.scala:69) and the `exact-identifier-v1` policy (JOBS.md:697).
- They are not `matching.policyVersion`, which is the Phase 5 decision policy, "cited by decisions and edges" (ConfigFields.scala:445-453).
- Binding: each policy object exposes `binding: Vector[(String, String)]`. It lists `text-normalization -> TextNormalization.Version`, `source-identifier-normalization -> SourceIdentifierNormalization.Version` (used at ExactIdentifiers.scala:139), and the schema versions it reads (`work-v1`, `author-mention-v1`, `exact-identifier-group-v1`, `exact-identifier-conflict-v1`).
- A golden test pins each binding. Changing any version it binds breaks that test until a new policy label is issued.
- Supported upstream policies are checked the same way as `UNSUPPORTED_UPSTREAM_POLICY` (JOBS.md:699).
- Adding a family or feature means a new policy label, not a new schema version, because the schema checks names against the catalog of the stated label.

3. C7 and D4

What exists:
- Both fields are required, with ranges 1 to 1,000,000 and 1 to 100,000 (ConfigFields.scala:490-507).
- They are typed members of `MatchingConfig` (ConfigModel.scala:83-84) and have README rows (config/README.md:150-151).
- The defaults ban is stated in scholarchain-defaults-v1.conf:7-12 and enforced by `checkDefaultsConformance` for any field that is not defaulted (ConfigLoader.scala:494-504).

What is missing:
- `Component.Hadoop` interprets only `application`, `storage.rawBucket` and `storage.curatedBucket` (ConfigComponents.scala:58, :398-405).
- `HadoopConfig` has no blocking member (ConfigComponents.scala:107-124).
- No Hadoop driver loads configuration. The `scholarchain.*` job keys are run parameters, not D4 keys (JOBS.md:642).

Why not the whole `matching` section. Hadoop would then require `acceptThreshold`, `rejectThreshold`, the LLM band and `policyVersion` (ConfigFields.scala:445-489). Those are Phase 5 evaluated values, which breaks the shared constraint and puts thresholds into `HadoopConfig`. Rejected.

Option A (recommended): add exactly two field paths. Selection by path prefix already supports single fields (ConfigComponents.scala:88-89), and `SparkAnalytics` already selects only `matching.policyVersion` (:425).
- Sections become `application, storage.rawBucket, storage.curatedBucket, matching.blockingMaxBlockSize, matching.blockingMaxCandidatesPerMention`.
- `HadoopConfig` gains `blocking: BlockingBounds`, a new `final case class BlockingBounds(maxBlockSize: Int, maxCandidatesPerMention: Int)` in ConfigModel.scala.
- Consequences:
  - The Scaladoc table row (ConfigComponents.scala:58) and README.md:80 change in the same edit, so the table-equality test still passes.
  - The Hadoop `fieldPaths`, `envVars` and `flatten` gain the two paths and `SCHOLARCHAIN_MATCHING_BLOCKING_MAX_BLOCK_SIZE` and `SCHOLARCHAIN_MATCHING_BLOCKING_MAX_CANDIDATES_PER_MENTION`.
  - The other `matching` keys stay "known but not interpreted" (ConfigComponents.scala:37-40), so a Hadoop profile need not hold thresholds.
  - The cross-field checks look only at selected values (`got`, ConfigLoader.scala:594-618), so they are not triggered.
  - If a value is absent, the loader reports it as `Missing` and names the variables (ConfigLoader.scala:570-576).
  - The no-defaults rule needs no new code. If the defaults file defines either key, the load fails as an internal defect.
- Contract break: `HadoopConfig` changes shape. Affected consumers are the core config specs (mine) and possibly test-engineer's `tests/contracts`. A1 says there are none in `modules/hadoop`.
- Description fix: change ConfigFields.scala:503 to "Most candidates one author mention may take part in. A mention above it is an explicit, reported outcome; candidates are never dropped to fit."

How a Hadoop run would load them (hadoop-engineer implements):
- Only the J05/J06 driver loads configuration, once, in the client JVM, through `ConfigLoader.loadComponentFile(Component.Hadoop, path, env)`.
- The environment is injected (ConfigLoader.scala:183-187, :315-320). The local harness passes an explicit map, so runs are deterministic.
- The step order: the safe-path check, then the config load. A load problem refuses the run before the run directory exists, and only problem paths and variable names are reported, never values (README.md:35).
- The resolved bounds go to tasks as job-configuration keys, the RR9 mechanism. Tasks never read HOCON.
- The manifest and the candidate run completion record `configVersion`, the config file's SHA-256 and both bounds.
- The DBLP, J02 and J03/J04 drivers stay unchanged and load nothing.
- The other J05/J06 limits (memory, per-task, output growth, deadline) stay run parameters. The line is drawn here: evaluated policy bounds come from configuration, and resource guards are run parameters.
- A local profile fixture needs placeholder bucket names that pass the bucket rule. Hadoop-engineer owns that fixture.

Alternative: keep run parameters.
- `Component.Hadoop` stays unchanged.
- The driver takes both bounds as required run parameters, with no default in the driver, the harness or the defaults file.
- They are validated by a new public core function, `BlockingBounds.validate`, with the same ranges as `ConfigBounds`, and recorded in the manifest and completion.
- Consequence: Hadoop and ER could run with different values. Phase 5 would need a gate that refuses candidates whose recorded bounds differ from its own `matching` configuration. D4 then stays half open.
- A dedicated `Component.HadoopBlocking` is possible, but it is not recommended: it breaks the one-component-per-module pattern and adds a row to `Component.values`.

PROPOSED DECISION TEXTS (none is recorded as approved)

C1: "C1 adds, without changing any existing record, codec or registry, `candidate-block-v1` (CandidateBlock with CandidateBlockMember), `match-candidate-v1` (MatchCandidate) and, only if Hadoop publishes member lines, `candidate-block-membership-v1`. They are registered in a new CandidateContracts registry outside DomainContracts. The IDs are `cbk1:H(blockingPolicyVersion, subjectKind, family, level, keyText)` and `mc1:H(subjectKind, leftId, rightId, left.sourceType, left.snapshot, right.sourceType, right.snapshot, blockingPolicyVersion, featureSetVersion)`, with leftId < rightId under UnsignedUtf8. The records carry no decision, outcome, threshold, confidence, score or researcher ID. Features are integer-valued, complete, and drawn from a closed catalog named by a policy label. `match-decision-v1` is unchanged."

Q2 (if D1 picks core): "Pure blocking-key and feature functions live in `modules/core/src/main/scala/scholarchain/blocking/**`. domain-engineer writes them, implementing the entity-resolution-engineer's frozen specification. Their versions are the code labels `candidate-blocking-v1` and `candidate-features-v1`, each with a pinned binding to text-normalization-v1, the source-identifier normalization version and the upstream schema versions. They are never taken from configuration or from `matching.policyVersion`."

D4 (recommended): "For Phase 4E, Component.Hadoop interprets exactly `application`, `storage.rawBucket`, `storage.curatedBucket`, `matching.blockingMaxBlockSize` and `matching.blockingMaxCandidatesPerMention`. Hadoop interprets no other `matching` field. Both blocking fields stay required, with no default in any layer, code included. HadoopConfig gains `blocking: BlockingBounds`. Only the J05/J06 driver loads configuration, once, on the client, with an injected environment. A load problem refuses the run before any write. The values reach tasks as run-scoped job keys and are recorded in the manifest and the candidate run completion. The DBLP, J02 and J03/J04 drivers are unchanged. All other J05/J06 limits stay run parameters."

D4 (alternative): "Component.Hadoop is unchanged. The J05/J06 driver takes `maxBlockSize` and `maxCandidatesPerMention` as required run parameters with no default anywhere, validated by core's `BlockingBounds.validate` with the ConfigFields ranges and recorded in the manifest and completion. Phase 5 must refuse candidate runs whose recorded bounds differ from its `matching` configuration."

Key files:
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/config/ConfigComponents.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/config/ConfigFields.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/config/ConfigModel.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/config/ConfigLoader.scala
- /home/namkhanh/ScholarChain/modules/core/src/test/resources/config/README.md
- /home/namkhanh/ScholarChain/modules/core/src/main/resources/scholarchain-defaults-v1.conf
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/GraphRecords.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ExactIdentifiers.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/StableIds.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/Ids.scala
- /home/namkhanh/ScholarChain/modules/hadoop/JOBS.md
````
