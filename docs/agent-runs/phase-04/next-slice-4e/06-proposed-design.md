# 4E proposed design: J05 BlockingKey and J06 CandidateJoin (orchestrator consolidation)

**Status: PROPOSAL.** Nothing here is approved. D1, D4 and the policy confirmations P1 to P3 in §2 are the human's. The design merges the three read-only consultations: `03` (entity-resolution-engineer, policy and D1), `04` (domain-engineer, C1, C7 and D4) and `05` (hadoop-engineer, jobs). Where they differ, §3 records the resolution. Requirements and current state are in `01`. Citations like `03 §1.4` point to those reports, which cite the code by file and line.

## 1. Scope

**In scope (4E):**
- **C1 contracts in `modules/core`, for both `core` and `core212`:** `candidate-block-v1`, `candidate-coverage-v1` and `match-candidate-v1`. Their IDs, the feature representation, and the internal `candidate-side-v1` projection.
- **Pure functions in `modules/core`:** the blocking key `blocking-key-v1` and the features `candidate-features-v1`, each with a pinned binding.
- **The policy specification**, under `modules/entity-resolution/policy/**`. It is a document only, with no code.
- **C7/D4:** the Hadoop component reads three blocking fields, and the description of one field is reworded.
- **The candidate run in `modules/hadoop`:** J05s SubjectSummary, J05a BlockKeyCount, J05b BlockRoute, J06a CandidateJoin and J06b CandidateCap. These come with `CandidatePipeline`, `LocalCandidateRunner`, the public `openCandidate` gate, an additive branch in `PublicationGate.open` and a new JOBS.md section.
- **Validation:** independent expected-value scripts, adversarial and determinism tests, a preservation comparison for DBLP, J02 and J03/J04, and a bounded offline demonstration on the tracked samples.

**Out of scope:**
- Any match decision, score, threshold, confidence, ranking, cluster, `CanonicalResearcher` or graph edge. These belong to Phase 5 and 6.
- Changes to `match-decision-v1`.
- Phase 5 consumption of candidates or of J04 records. That needs its own ER consult (JOBS.md:731).
- J09 graph export.
- The data the features are missing: affiliation, cross-source venue, citations, arXiv/S2, homonym suffix (`03 §3`).
- Crossref and ORCID sources.
- EMR, S3, AWS and Terraform.
- Acquiring datasets or reading the cache.
- Any claim about scale, skew or linkage quality.
- Completing Phase 4. G1 and G2 stay open.

## 2. Decisions for the human

| ID | Recommendation | Alternative | Consequences of the recommendation |
|---|---|---|---|
| **D1** | **Option A.** The pure blocking-key and feature functions, and C1, live in `modules/core` (domain-engineer). ER owns the policy, written under `modules/entity-resolution/policy/**`. hadoop-engineer owns J05/J06 and their bounds. | **Option D.** A new `modules/match-policy` module owned by ER, which `hadoop` and `entityResolution` both depend on. | The dependency direction does not change. No build change. Phase 5 reuses the same functions, so there is no drift. The cost is that the code author (domain) and the policy author (ER) differ, so changes need an ER consult review. Both variants must compile the code. One constitutional path refinement is needed (factory-engineer, human ratification, then restart). Option D would need changes to the CLAUDE.md module table, a new sbt project, an exception to the "contracts only" exchange rule, and a role-file change. |
| **D4** | **Option A, narrow.** `Component.Hadoop` adds exactly three `matching.blocking*` field paths. Only the J05/J06 driver loads configuration. | **Run parameters.** `Component.Hadoop` stays as it is. The bounds are required CLI parameters with no default anywhere, validated against the same ranges, and Phase 5 must refuse candidate runs whose recorded bounds differ from its own configuration. | One source of truth for the policy bounds, shared with Phase 5. `HadoopConfig` changes shape (a source break: core specs and `tests/contracts` config fixtures). A local run needs a config file with placeholder bucket names. The DBLP, J02 and identifier drivers still load nothing. A third required field (`blockingMaxContextKeysPerMention`) means every complete example config and contract fixture gains a value. The alternative, taking the whole `matching` section, is rejected because it would put Phase 5 thresholds into Hadoop's typed configuration (`04 §3`). |
| **P1** | **Pair scope:** only mention-mention and work-work pairs, cross-source only (one DBLP and one OpenAlex member). Within-source pairs are counted, never emitted. | Also emit within-source pairs, for DBLP duplicate and homonym work. | It matches "cross-dataset entity-link candidates" (README 154) and keeps pair growth to the product \|D\|×\|O\| per block. DBLP-internal homonym splitting is not served in 4E. |
| **P2** | **Per-mention cap:** a mention whose distinct candidates exceed `blockingMaxCandidatesPerMention` gets a `candidate-overflow` record. Every pair touching it is withheld, with no ranking and no top-k. The run still succeeds. | Fail closed: BOUND_EXCEEDED, nothing published (hadoop-engineer's preference in `05 §3`). Or report only, publishing everything. | The cap is enforced explicitly and the run stays available at corpus scale, where one very common name would otherwise fail every run. Coverage loss is visible in the overflow and coverage records. It costs one map-only job, J06b. Report-only would make the bound meaningless. |
| **P3** | **J04 agreement never excludes a record.** Every published record is "unmatched" and goes through all families. Exact identifiers enter as the extra families `RX`/`WX`/`RW` and as features. | Exclude agreement members from the probabilistic families. | This hides no decision. On the samples, exclusion would remove all 5 OpenAlex works, which are all in cross-source DOI groups (`05 §1`). |

**Proposed decision texts.** None is recorded as approved.

- **D1:** "D1 (4E): Blocking-key and Phase 4 candidate-feature functions, and the MatchCandidate contract, live in `modules/core` and are written by `domain-engineer`, shared by `core` and `core212`. `entity-resolution-engineer` owns their policy: key families, key text, fallback order, feature names and definitions, missing-value rules, and the labels `blocking-key-v<n>` and `candidate-features-v<n>`. It records that policy under `modules/entity-resolution/policy/**`. `hadoop-engineer` owns J05 and J06, bound enforcement and oversize handling, and changes no key or feature semantics. Thresholds, scores and match decisions remain in `modules/entity-resolution`. Hadoop does not depend on entityResolution. The entity-resolution-engineer consult in `next-slice-4e/03` §4 satisfies the JOBS.md requirement for Phase 4 (J05) consumption of J03/J04 output. A separate consult is still required before any Phase 5 use."
- **D1 constitutional path refinement** (factory-engineer adds it to the "Path refinements" list in `docs/agents.md`; the human ratifies; the session restarts): "- Blocking-key and candidate-feature code consumed by `hadoop` lives in `modules/core/**` and belongs to `domain-engineer`. Its policy specification belongs to `entity-resolution-engineer` under `modules/entity-resolution/policy/**`. A change to key or feature behavior, or to its version label, needs an `entity-resolution-engineer` consult review before `code-reviewer`. `hadoop-engineer` owns the blocking jobs and their bounds, not their key or feature semantics."
- **D4:** "For Phase 4E, Component.Hadoop interprets exactly `application`, `storage.rawBucket`, `storage.curatedBucket`, `matching.blockingMaxBlockSize`, `matching.blockingMaxCandidatesPerMention` and `matching.blockingMaxContextKeysPerMention`. Hadoop interprets no other `matching` field. The third field is new: an integer from 1 to 10,000, required, with no default. All three blocking fields stay required, with no default in any layer, code included. HadoopConfig gains `blocking: BlockingBounds`. Only the J05/J06 driver loads configuration, once, on the client, with an injected environment. A load problem refuses the run before any write. The values reach tasks as run-scoped job keys and are recorded in the manifest and the candidate run completion. The DBLP, J02 and J03/J04 drivers are unchanged. All other J05/J06 limits stay run parameters."
- **P1 to P3:** accepted as written in the table above.

## 3. Reconciling the consultations (routine, resolved here)

| # | Difference | Resolution |
|---|---|---|
| X1 | The policy label was `blocking-key-v1` (ER) or `candidate-blocking-v1` (domain). | Use **`blocking-key-v1`**. Under D1 the policy owner names the labels. |
| X2 | Features were bool/int/null (ER) or `CandidateFeature(name, status, value: Option[Long])` with kinds (domain). | Use domain's representation, with `FLAG` holding 0 or 1. ER's "null" covers every non-`PRESENT` status. Two statuses are added to domain's four: `NOT_APPLICABLE`, where the policy deems the feature undefined (for example a family longer than 128 code points, or a `g1` that is an initial only), and `INDETERMINATE`, where an input exists but the exact value cannot be had within bounds (for example an oversize J04 conflict whose members are not listed). A value is present exactly when the status is `PRESENT`. |
| X3 | Block size could be read as routed members or as all subjects with the key. | J05a counts **every subject that produces the key**, whatever its routing. The oversize test uses that `keySize`, which is conservative and deterministic. A block record carries both `keySize` and `memberCount` (the routed members), with `memberCount ≤ keySize`. Domain's rule becomes `oversize == keySize > maxBlockSize`. |
| X4 | Ladder model: hadoop asked that each level refine the one before. ER's `R1C` refines `R1`, not `R1F`. | Rule: a subject enters level i+1 of a family only when its level-i key is oversize. Every level refines level 0. Each key of a multi-key level (`R1C`) is routed independently. With X3, routed ⊆ counted always holds, so strict nesting is not needed. |
| X5 | Missing component: ER writes `_`; hadoop has OVERSIZE_NO_FALLBACK. | ER's `_` placeholder is the policy. `NO_FALLBACK_KEY` applies only where the policy produces no key at all (for example `R1C` for a mention with no coauthors, or `W3T` with no significant title token). |
| X6 | `RW|<ns>|<value>|<family>|<i1>` puts a free-text identifier value in the middle, and DOI values may contain `|`. | Make it **`RW|<ns>|<family>|<i1>|<value>`**, with the value last. `RX|orcid|<value>` and `WX|doi|<value>` already end with the value. Every other component is a letter-or-digit token or `_` (`03 §1.1`). |
| X7 | B2 membership record (domain) or `coverage` output (hadoop). | One core contract, **`candidate-coverage-v1`**: one line per (subject, family) giving the routing outcome. It is the target of an oversize block's pointer and also shows coverage loss. B2 is dropped. |
| X8 | Domain's `CandidateBlockMember(subjectId, source)` against the summaries J06 needs. | The published `blocks` list members as `(subjectId, source)` only. J05b also writes an internal output, `block-input`, in a hadoop-local format: one line per block with every member's `candidate-side-v1` projection. Only J06a reads it, through J05b's job completion and its hashes. `CandidateSide` and its codec are core (domain), because the feature policy decides its fields. |
| X9 | RX/WX taken from J04 groups (ER), or J04 groups not read at all (hadoop). | RX, WX and RW are **ordinary families keyed on J03 observation values**. Pair scope (P1) keeps them cross-source, and `maxBlockSize` applies uniformly. They match J04 cross-source groups by construction, and the blocks cite no `eig1` IDs. J04 is read for **conflicts only** (the feature counts). The `exactGroupIds` field of `MatchCandidate` is therefore dropped, which keeps the evidence chain one hop long (candidate → block → observations). |
| X10 | Domain required `blockIds.nonEmpty || exactGroupIds.nonEmpty`. | It becomes `blockIds.nonEmpty`, since exact paths are blocks now (X9). |
| X11 | Cap semantics (ER: overflow; hadoop: fail closed). | This is a policy choice for the human (P2). The design implements P2's recommendation. |
| X12 | Context-key fan-out bound (ER: a new bound with no default; hadoop: the resource bound `maxKeysPerSubject`). | Both apply. `blockingMaxContextKeysPerMention` (configuration under D4) is the policy bound on `R1C` keys. A mention above it gets no `R1C` keys, with coverage outcome `CONTEXT_KEY_OVERFLOW`. `maxKeysPerSubject` (a run parameter) guards every other family against pathological inputs, with outcome `TOO_MANY_KEYS`. |
| X13 | Hadoop's sample oversize demonstration used a venue key. ER has no venue key. | The demonstration uses a small `blockingMaxBlockSize` on `R1` and `W3` keys instead (§6.5). |
| X14 | Work fan-out has no C7 field. | No per-work cap in 4E. A work's fan-out is bounded by at most 4 families × `maxKeysPerSubject` × `maxBlockSize`, and in total by `maxPairsTotal`. This is recorded as a risk (§7). |
| X15 | The pre-submission pair estimate was Σ n(n−1)/2 (hadoop). | Under P1 it is **Σ \|D_b\|×\|O_b\|** over the routed blocks. Within-source pairs are counted arithmetically. J05b `stats` carries the per-source member counts of each block. |

## 4. Design

### 4.1 Run kind, inputs and gates

The candidate run is a **new run kind** with driver `CandidatePipeline`. Extending the identifier run would change accepted bytes and the `openIdentifier` gate (`05 §1`).

Three upstream roles are each **required**, one run per role, sorted by role:

| Role | Gate | Read |
|---|---|---|
| `DBLP_EXTRACT` | `openDblpExtract`, with its strict outcome rule | J01 `works`, which carry their mentions (work-v1 `authors`) |
| `SOURCE_NORMALIZE` | `openSource` plus the outcome rule | J02 `works`, which carry their mentions |
| `IDENTIFIER` | `openIdentifier` | J03 `observations` and J04 `conflicts` |

**Binding.**
- The identifier run's recorded upstreams must equal the DBLP and source runs given, field by field: role, runId, snapshot, normalized runDir and the three hashes. Otherwise the run is REFUSED `UPSTREAM_SET_INCONSISTENT` before any write.
- U1 opens every upstream and pre-scans each consumed file (size, SHA-256, line count, longest line).
- The upstreams are opened again after each job and before staging. A difference is FAILED `UPSTREAM_CHANGED`.
- The evidence class is derived, never given, exactly as in JOBS.md:667.

**"Unmatched" (README 2227):** every published J01/J02 subject (P3). Rejected and conflicted upstream records are never published. They are listed as losses, not as "matched".

### 4.2 C1 contracts (core, both variants)

**Location.**
- The records go in a new file, `scholarchain/domain/MatchCandidates.scala`, under a new registry, `CandidateContracts`.
- `DomainContracts` (20 records) and the C5 registry are unchanged.
- The style follows C5: sealed abstract classes and case objects, no Scala 3-only constructs (`04 §1`).

**Subject kinds.** WORK and MENTION (`SourceSubjectKind`). Both sides of a record have the same kind.

**`candidate-block-v1` `CandidateBlock`:**
- Fields:
  - `blockId`
  - `blockingPolicyVersion`
  - `subjectKind`
  - `family` (`R1`, `W1`, `W2`, `W3`, `RX`, `RW` or `WX`)
  - `level` (0 to 2)
  - `rootBlockId`, present exactly when `level > 0`: the ID of the level-0 key that this key refines. It is unique because every level refines level 0 (X4). It is not a single level-(i−1) parent, because an `R1C` key does not refine `R1F`.
  - `keyText`, the full key including its level tag, for example `R1F|smith|john`
  - `keySize: Long`: every subject that produces the key
  - `memberCount: Option[Long]`: the routed members, present exactly for `EXPANDED`. Routed counts for oversize keys come from coverage.
  - `sourceCounts`, as (sourceType, count) pairs
  - `maxBlockSize`
  - `oversize`
  - `disposition` (`EXPANDED`, `OVERSIZE_REKEYED` or `OVERSIZE_UNEXPANDED`)
  - `memberDigest`
  - `members` (`CandidateBlockMember(subjectId, source)`)
  - `provenance`
- **`EXPANDED`** requires `!oversize`, `memberCount ≥ 2`, `memberCount ≤ keySize`, the members listed strictly ascending under UnsignedUtf8, and the digest equal to the members' digest.
- **Oversize** dispositions list no members. Their `sourcesPointer` is `coverage-by-block:<blockId>`, and `memberDigest` covers every subject that produces the key. `OVERSIZE_REKEYED` holds when the family has a next level, and `OVERSIZE_UNEXPANDED` holds at the last level. Subjects without a next-level key appear in coverage as `NO_FALLBACK_KEY`.
- Routed singletons (`memberCount` of 1) are counted, not emitted.
- **ID:** `cbk1:H(blockingPolicyVersion, subjectKind, family, level, keyText)`. It names the key, not the content. The content is bound by the counts and the digest.

**`candidate-coverage-v1` `CandidateCoverage`.** One line per (subject, family). It replaces B2 (X7).
- Fields:
  - `subjectKind`, `subjectId`, `source`
  - `family`
  - `outcome`, one of: `ROUTED`, `NO_KEY`, `OVERSIZE_LAST_LEVEL`, `NO_FALLBACK_KEY`, `CONTEXT_KEY_OVERFLOW`, `TOO_MANY_KEYS`, `KEY_TOO_LONG`
  - `level`
  - `blockIds`, sorted. A multi-key level may route to several blocks, and an oversize outcome cites the oversize block.
  - `provenance`
- The natural key is (subjectId, family). There is no ID of its own.

**`match-candidate-v1` `MatchCandidate`.** It means "these two records are worth comparing". It is not a decision.
- Fields:
  - `candidateId`, `subjectKind`
  - `leftId`, `rightId`, `left: SourceRef`, `right: SourceRef`
  - `blockIds`, sorted and non-empty
  - `exactConflictIds`, sorted: the J04 conflicts touching either side
  - `features`, which must list exactly the catalog, in name order
  - `blockingPolicyVersion`, `featureSetVersion`
  - `provenance`
- **ID:** `mc1:H(subjectKind, leftId, rightId, left.sourceType, left.snapshot, right.sourceType, right.snapshot, blockingPolicyVersion, featureSetVersion)`. It contains no run, bound, block list, feature value or clock (class C4).
- **Collision rule:** one ID with two different contents in one run is FAILED `CANDIDATE_ID_COLLISION`.
- **Validation:**
  - The ID is recomputed and checked.
  - `PairOrder.problem(leftId, rightId)`: the pair is strictly ascending and a self-pair is rejected.
  - The IDs parse for the kind.
  - Each side is bound to its source.
  - The source types of the two sides differ (P1).
  - The provenance sources are exactly the sorted distinct {left, right}.
  - Both labels are in their supported allowlists.
  - `provenance.policyVersion = blockingPolicyVersion`, and the model and prompt versions are null.

**`candidate-overflow-v1` `CandidateOverflow`, for P2.**
- Fields: `subjectKind = MENTION`, `subjectId`, `source`, `distinctCandidates: Long`, `cap`, `withheldPairs: Long`, `blockingPolicyVersion`, `featureSetVersion` and `provenance`.
- The natural key is the subject.
- `withheldPairs` counts every pair touching the subject, including pairs whose other side also overflowed. Each such pair is counted once on each side's record.

**Features.**
- `CandidateFeature(name, status, value: Option[Long])`.
- Statuses: `PRESENT`, `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `NOT_APPLICABLE` and `INDETERMINATE` (X2).
- The kinds are `COUNT`, `FLAG` and `DISTANCE`, as defined by the catalog of `featureSetVersion`.
- Values are integers only. A similarity is carried as its intersection and union counts.

**Vocabulary rules.**
- No record has a field for a decision, outcome of matching, confidence, score, threshold, rules fired, researcher ID or `decidedAt`. The strict decoders reject any extra key.
- A catalog test rejects any family or feature name containing score, confidence, probability, decision, accept, reject, threshold, same, identity, resolved or link.
- The Scaladoc says: "candidate generation only; not identity, not a match".

**Additive IDs.**
- `CandidateBlockId` (`cbk1`) and `MatchCandidateId` (`mc1`) go in Ids.scala.
- Their constructors go in StableIds.scala.
- Neither prefix is reserved. This carries the RR5/RR16 precedent.

**Reused.** From `MatchDecision`, nothing. Its `Map[String, Double]` cannot represent missing values, and its ID contains the run. `match-decision-v1` is unchanged.

### 4.3 Blocking keys, `blocking-key-v1`

**Where it lives.** The functions are pure, total and return `Either`. They go in `scholarchain.blocking` in core: `BlockingPolicy.scala` and `CandidateFeatures.scala`. They read no clock, locale, randomness or environment. ER's specification is the authority, and domain-engineer implements it (D1).

**Inputs.**
- `AuthorMention.normalizedName`, which is documented as a blocking input.
- `WorkRecord.normalizedTitle`, `year` and the authors.
- The J03 observation values for the subject.

`text-normalization-v1` is unchanged. Additional folding happens only under this label.

**Token rule.** ER's rule, `03 §1.1`:
1. Delete apostrophes.
2. Apply NFD, remove category Mn, then apply NFC.
3. Split on code points that are neither letters nor digits.
4. For names, drop tokens that are all digits.
5. Family and given name: split on one comma; otherwise the last token is the family.
6. A name with no letter token gets no key and counts `NO_NAME_KEY`.
7. Titles use a fixed stopword list.

**Families and ladders.** "Fallback" means the key that members of an oversize key move to.

| Family | Kind | L0 | L1 | L2 |
|---|---|---|---|---|
| `R1` | MENTION | `R1\|family\|i1` | `R1F\|family\|g1-or-_` | `R1C\|family\|i1\|coFamily`, one per distinct coauthor family, at most `blockingMaxContextKeysPerMention` |
| `RX` | MENTION | `RX\|orcid\|value` | — | — |
| `RW` | MENTION | `RW\|ns\|family\|i1\|value`, for the mention's work-namespace values | — | — |
| `W1` | WORK | `W1\|all title tokens` | `W1Y\|tokens\|year-or-_` | `W1YA\|tokens\|year-or-_\|firstFamily-or-_` |
| `W2` | WORK | `W2\|first ≤3 significant tokens` | `W2A\|s\|firstFamily-or-_` | `W2AY\|s\|family-or-_\|year-or-_` |
| `W3` | WORK | `W3\|firstFamily\|year` | `W3T\|firstFamily\|year\|s1` | — |
| `WX` | WORK | `WX\|doi\|value` | — | — |

**Rules.**
- No venue, affiliation, source or year-only key exists (`03 §1.2-1.3`).
- The highest level is a code constant of the policy: 3 levels.
- Shuffle keys separate fields with U+0000. Inside `keyText`, `|` separates fields. Every component except a trailing identifier value is a letter-or-digit token or `_` (X6).
- A shared key is never evidence of identity.

### 4.4 Jobs

All jobs share these properties: no combiner; values sorted by unsigned bytes; partitioning by the first 8 bytes of SHA-256 of the scope prefix, as in J03; speculation off; output in uncompressed JSONL.

1. **J05s SubjectSummaryJob.** A reduce-side join keyed by subjectId over three inputs: J01 and J02 `works` (each mention is expanded with its work context), J03 `observations`, and the members listed in J04 `conflicts`.
   - It writes `subjects`, an internal hadoop-local format: one `candidate-side-v1` projection per subject, together with its conflict IDs.
   - An oversize conflict lists no members, and its scope does not always name a subject. So a subject that could be touched by such a conflict, because one of its observations has the conflict's (namespace, value) scope, gets `INDETERMINATE` conflict features. This is counted and is never 0.
   - Summaries are bounded by `maxSummaryBytes`. A summary above the bound is BOUND_EXCEEDED, because silently thinning a subject would be truncation.
2. **J05a BlockKeyCountJob.**
   - The mapper emits `(f␀i␀key␀subjectId, ∅)` for every level of every family the subject produces.
   - Reducer scope is `f␀i␀key`. It counts distinct subjects in constant memory and streams their digest. It writes `oversize-keys` (keySize > maxBlockSize), the oversize `candidate-block-v1` records as `oversize-blocks`, and `stats`. Every oversize key therefore gets exactly one block record.
   - Per (subject, family), it records `TOO_MANY_KEYS`, `KEY_TOO_LONG` and `CONTEXT_KEY_OVERFLOW`. None of these drops the subject's other families.
   - Driver gate: more than `maxOversizeKeys` lines in `oversize-keys` is BOUND_EXCEEDED, and J05b is not submitted.
   - `OVERSIZE_BLOCK` is the number of `oversize-keys` lines, and the run outcome records the largest observed `keySize` (README 1172).
3. **J05b BlockRouteJob.**
   - Mapper setup loads J05a's published `oversize-keys` through its job completion. It re-hashes them, and a mismatch is INTEGRITY `SIDE_INPUT_CHANGED`.
   - It routes each (subject, family) according to X4 and X5.
   - The mapper emits `B␀f␀i␀key␀subjectId → side` and `V␀subjectId␀f → coverage`.
   - B reducer: it buffers at most `maxBlockSize` distinct members. Any more is INTEGRITY `BLOCK_COUNT_MISMATCH`, which can only be a defect, because routed ⊆ counted. It writes `blocks` (EXPANDED, at least 2 members; the published block set is `oversize-blocks` together with `blocks`), `block-input` (internal) and per-block `stats` with per-source counts, including singletons.
   - V reducer: it writes `coverage`.
   - No oversize key ever forms a reducer group of its members. This is the README 2245 strategy, not a larger reducer.
4. **J06a CandidateJoinJob.**
   - Before submission, the driver computes Σ\|D_b\|×\|O_b\| in exact Long arithmetic. A total above `maxPairsTotal` is BOUND_EXCEEDED. So is a projected size (pairs × `maxCandidateLineBytes` plus the shuffle estimate) larger than the remaining `maxWorkDirBytes`.
   - The mapper reads one `block-input` line (at most `maxBlockBytes`) and streams the D×O pairs without building a list.
   - It counts the exclusions (self-pair; same work; same record), which cross-source scope makes 0 by construction but which stay explicit. It counts `WITHIN_SOURCE_PAIRS_NOT_EMITTED` arithmetically.
   - It emits each pair in both directions, `(a␀b)` and `(b␀a)`, carrying a fragment of family, level, key, blockId and both sides. More than `maxPairsPerTask` is BOUND_EXCEEDED.
   - Reducer, scope = the first ID:
     - It merges equal partners. More than (families × `maxKeysPerSubject`) fragments for one pair is INTEGRITY. Sides that are not byte-identical are INTEGRITY `MEMBER_SUMMARY_MISMATCH`.
     - It computes features once per pair with core's `CandidateFeatures.compute`.
     - It writes the candidate when a < b, in unsigned UTF-8 order.
     - It writes the exact fanout of a (its distinct partners) to `fanout`.
   - The candidates are staged as `candidates-staged`, which is internal.
5. **J06b CandidateCapJob.** It is map-only.
   - The driver reads `fanout` and selects the mentions whose fanout exceeds `blockingMaxCandidatesPerMention`. More than `maxOverflowSubjects` such mentions is BOUND_EXCEEDED.
   - It writes that set as a side input, which is hash-checked.
   - The mapper copies each staged candidate to `candidates`, unless either side is in the set. A withheld candidate is counted.
   - The driver writes one `candidate-overflow-v1` per mention in the set.
   - Invariant: published + withheld = staged.

**Bounds and explicit outcomes.** No limit truncates.

| Limit | Source | When exceeded |
|---|---|---|
| `blockingMaxBlockSize` | Configuration (D4) | The key is oversize. Its members are re-keyed at the next level, or the key ends `OVERSIZE_UNEXPANDED` with a block record, a coverage outcome and `OVERSIZE_BLOCK`. |
| `blockingMaxContextKeysPerMention` | Configuration (D4) | The mention gets no `R1C` keys. Coverage records `CONTEXT_KEY_OVERFLOW`, and it is counted. |
| `blockingMaxCandidatesPerMention` | Configuration (D4) | P2: the overflow record is written and every pair touching the mention is withheld. Both are counted. |
| `maxKeysPerSubject`, `maxKeyBytes` | Run parameters | Coverage records `TOO_MANY_KEYS` or `KEY_TOO_LONG` for that (subject, family). |
| `maxOversizeKeys`, `maxOverflowSubjects` | Run parameters | BOUND_EXCEEDED before the next job. Nothing is published. |
| `maxPairsTotal`, projected bytes | Run parameters | BOUND_EXCEEDED before J06a is submitted. |
| `maxPairsPerTask`, `maxSummaryBytes`, `maxBlockBytes`, `maxCandidateLineBytes`, `maxInputBytes`, `maxInputRecords`, `maxRecordBytes`, `maxWorkDirBytes`, deadline | Run parameters | BOUND_EXCEEDED, typed, with nothing published. |

### 4.5 Canonical order, dedup and provenance

- Pairs are put in order with `PairOrder` (UnsignedUtf8). There is one candidate per (kind, leftId, rightId).
- `blockIds` lists every block that produced the pair, sorted and distinct. Each block names its family, level and key. Asymmetric features follow ID order.
- `DUPLICATE` = fragments/2 − distinct pairs.
- Provenance:
  - `sources` = {left, right}
  - producer `CandidateJoinJob`
  - the candidate RunId
  - `policyVersion = blocking-key-v1`
  - `featureSetVersion` as a record field
  - the upstream run IDs and hashes, recorded in the completion

### 4.6 Exact-identifier groups and conflicts

- **Groups are not read** (X9). Exact paths are the RX, WX and RW families over J03 values. They are cross-source by P1 and bounded by `maxBlockSize`.
- **Conflicts** give the features `exactId.conflictsA` and `exactId.conflictsB`, and the `exactConflictIds` field.
- **Neither excludes or suppresses anything** (P3).
- **Not produced:**
  - an outcome;
  - an "exact match" label;
  - transitive clustering;
  - a winner.
- `doiDisjoint` and `orcidDisjoint` are inputs for Phase 5 conflict detection. They are not outcomes.

### 4.7 Features, `candidate-features-v1`

- The catalog is ER's (`03 §3`). For a mention-mention pair it covers name, initials, position and team size, coauthor key intersection and union, title tokens and year distance of the two works, exact-ID shared and disjoint, and conflict counts. For a work-work pair it covers title equality and tokens, year distance, author counts and keys, first-family equality, DOI shared and disjoint, and conflict counts.
- `affiliation.institutionInter` and `venue.equal` are always `MISSING_BOTH` in 4E, and the policy document records why.
- The missing-value rule is ER's, mapped to the statuses in X2.
- The catalog is closed per kind and per label. Adding a feature means a new label.
- **Binding.** Each policy object pins `text-normalization-v1`, the source-identifier normalization version and the upstream schema versions. A golden test breaks if any of them changes without a new label.

### 4.8 Failure model, publication and gates

**Failure model.** As in 4D (JOBS.md:699): INTEGRITY is typed, FAILED, and takes precedence over bound signals.
- **Catalog:** the reused reasons, plus `UPSTREAM_SET_INCONSISTENT` (REFUSED), `SIDE_INPUT_CHANGED`, `BLOCK_COUNT_MISMATCH`, `MEMBER_SUMMARY_MISMATCH`, `SUBJECT_ID_COLLISION` (a `C␀` family check in J05s, as in 4D) and `CANDIDATE_ID_COLLISION`.
- **Rejects:** the only per-record outcomes are coverage outcomes and the bound rejects in a hadoop-local `candidate-reject-v1`. Neither holds a path, offset or clock.

**Publication.** The accepted protocol, re-implemented on the reused primitives:
- **File names:** `candidate-run-completion.json`, staged as `_….tmp` and withdrawn to `_….revoked`. The manifest is `candidate-run-manifest-v1`. The outcome is `candidate-run-outcome-v1`.
- **The outcome records:**
  - `candidatePublished`
  - `candidateRunCompletion`
  - `evidenceClass`
  - `failureReason`
  - both labels
  - the resolved configuration bounds
  - the configuration provenance: `configVersion`, the file SHA-256 and the `flatten` of the selected fields, with no values beyond those fields
  - the largest observed block
- **`candidate-run-completion-v1`, read strictly.** It holds:
  - exactly the five jobs, in order;
  - the three upstreams with their hashes;
  - the counts, checked against the LF counts of `oversize-blocks`, `blocks`, `coverage`, `candidates`, `overflow` and `rejects`, read from bytes whose hash equals the listed one.

**Gates.**
- The private in-run check, and the public **`openCandidate(fs, runDir, runId, snapshot)`**. The public gate applies the outcome rule (SUCCEEDED, exit 0, COMMITTED, published) and opens every upstream again on every read.
- `PublicationGate.open` refuses the five job names as `CANDIDATE_GATE_REQUIRED`. This is one additive branch and one enum case, following the 4D pattern.
- The internal outputs (`subjects`, `block-input`, `candidates-staged`, `fanout`) are listed in their job completions so the chain can be checked. They are not consumer outputs.

**Guarantees.** C-G1 to C-G17 are re-proved, not inherited, through seams: afterSummary, afterCount, afterRoute, afterJoin, beforeStage, beforeFinalSample and afterCommit. G11 and RR12 are carried.

### 4.9 Configuration and parameters

**Configuration (D4-A).** All three fields are required and have **no default in any layer**. The values the tests use are written explicitly in the specs.

| Path | Type and range | Default | Justification |
|---|---|---|---|
| `matching.blockingMaxBlockSize` | Int, 1 to 1,000,000 (exists) | none (exists, enforced) | Evaluated policy value; README 2245 |
| `matching.blockingMaxCandidatesPerMention` | Int, 1 to 100,000 (exists) | none | Evaluated policy value. New description: "Most candidates one author mention may take part in. A mention above it is an explicit, reported outcome; candidates are never dropped to fit." |
| `matching.blockingMaxContextKeysPerMention` | Int, 1 to 10,000 (**new**; the range is an engineering proposal and covers large DBLP author lists) | none | Policy bound on `R1C` fan-out, requested by ER (`03 §1.4`) |

**Run parameters.** These are design values for bounded local testing only, following the `IdentifierBounds.design` pattern (IdentifierPipeline.scala:71-84). They are not evaluated.

| Parameter | Type | Design value | Basis |
|---|---|---|---|
| `maxInputBytes`, `maxInputRecords`, `maxRecordBytes` | Long | 64 MiB, 2,000,000, 8 MiB | The same as `IdentifierBounds.design` |
| `maxKeysPerSubject` | Int | 64 | Each family other than `R1C` gives a handful of keys. A subject past this is pathological. |
| `maxKeyBytes` | Int | 4,096 | Generous for a title key. Bounds shuffle keys. |
| `maxSummaryBytes` | Long | 1 MiB | `maxRecordBytes`/8. A summary is a projection. |
| `maxOversizeKeys`, `maxOverflowSubjects` | Int | 100,000 each | Keeps each side input under about 64 MiB at `maxKeyBytes` |
| `maxBlockBytes` | Long | 64 MiB | Same as `maxGroupBytes` |
| `maxPairsTotal` | Long | 5,000,000 | Fits 256 MiB of work directory at about 1 KiB per candidate, after the shuffle |
| `maxPairsPerTask` | Long | 1,000,000 | Bounds task time locally |
| `maxCandidateLineBytes` | Int | 16,384 | Two side IDs, block IDs and about 40 integer features, with headroom |
| `maxWorkDirBytes`, deadline, kill grace, watchdog | — | 256 MiB, 300 s, 10 s, 250 ms | As 4D. The deadline is longer because the run has five jobs. |
| reducers, split bytes | Int, Long | 2, as 4D | Output does not depend on them (C2, C3) |

Validation: every parameter must be > 0. A violation refuses the run before any write.

**Loading (D4-A).**
1. `LocalCandidateRunner` takes a required `--config <file>`.
2. The driver runs the safe-path checks.
3. It calls `ConfigLoader.loadComponentFile(Component.Hadoop, path, env)` with an explicit environment map.
4. A problem refuses the run before the run directory exists. The report gives paths and variable names only, never values.
5. Tasks receive the values through `scholarchain.candidate.*` job keys, which are run-scoped like RR9.
6. A tracked local profile fixture with placeholder buckets is owned by hadoop-engineer and lives under `modules/hadoop/src/test/resources`.

### 4.10 Determinism and counters

**Determinism classes.** C1 to C6 as in 4D:
- C1: the same inputs and RunId give byte-identical output.
- C2: split size does not change output.
- C3: reducer counts of 1, 2 and 4 give the same multiset of lines.
- C4: another RunId, once masked.
- C5: the upstreams in any order.
- C6: upstreams laid out by other reducer counts.

C7 is new: the order in which side-input files are listed does not matter. No record holds a path, clock or host value.

**Counters.**
- At most 64 user counters per job, from a closed catalog of code constants, checked by a budget spec.
- They are named per job: J05a `KEYS_<FAMILY>` and `OVERSIZE_KEYS_L<i>`; J05b `ROUTED_<FAMILY>` and `UNBLOCKED_<OUTCOME>`; J06a `PAIR_FRAGMENTS`, `DUPLICATE`, `EMITTED_PAIR`, `WITHIN_SOURCE_PAIRS_NOT_EMITTED` and `EXCLUDED_<RULE>`; J06b `WITHHELD_PAIR` and `CANDIDATE_OVERFLOW`.
- Also `RECORDS_WITHOUT_CANDIDATE`, per reason.

**Driver invariants.** Each failure is INTEGRITY:
- for each family, subjects = ROUTED + UNBLOCKED;
- Σ members of expanded blocks = the routed-block memberships;
- PAIR_FRAGMENTS = 2 × (Σ\|D_b\|×\|O_b\| − EXCLUDED);
- EMITTED_PAIR + DUPLICATE = PAIR_FRAGMENTS/2;
- published + WITHHELD_PAIR = EMITTED_PAIR.

### 4.11 Preservation

**What changes:**
- **Hadoop:** new files only, plus one additive `PublicationGate` branch and enum case, and a new JOBS.md section. `UpstreamRoles` is untouched, and a new `CandidateUpstreams` sits beside it.
- **Core:** additive. New files and IDs, one new config field, the reworded description, `Component.Hadoop` with three added paths, `HadoopConfig.blocking`, the Scaladoc and README table row, and the example configs. `DomainContracts`, C5, `text-normalization-v1` and every accepted codec are unchanged.

**The proof:**
- **P1:** every accepted hadoop file other than the listed additive edits is byte-identical.
- **P2:** core's existing goldens and ID vectors are unchanged.
- **P3:** DBLP, J02 and identifier runs, before and after, show zero differences, using the 4D masked-comparison pattern.
- The full `sbt check` passes for every project.

## 5. Ownership of the implementation

| Step | Owner | Writes |
|---|---|---|
| 0 | factory-engineer | The D1 path refinement in `docs/agents.md`, after the human decides. Then human ratification and a session restart. |
| 1 | entity-resolution-engineer | `modules/entity-resolution/policy/blocking-key-v1.md` and `candidate-features-v1.md`: the frozen key text, ladders, token rule, stopwords, feature catalog, kinds, statuses and missing rules |
| 2 | domain-engineer | Core: the C1 records, IDs, `scholarchain.blocking`, `CandidateSide` and its codec, C7/D4, the description, example configs, goldens and the generator `modules/core/tools/gen_candidate_goldens.py` |
| 3 | test-engineer | Independent contract vectors and an expected-value script under `tests/contracts/**`, written from the policy document and not from domain's code. The `ConfigFixtures` update for the new field. |
| 4 | entity-resolution-engineer | A read-only consult review of step 2 against step 1 |
| 5 | hadoop-engineer | The candidate run, gate, specs, budget spec, determinism specs, a local profile fixture and JOBS.md |
| 6 | test-engineer | Adversarial Hadoop tests under `tests/adversarial/**`, and the independent demonstration expectation script |
| 7 | orchestrator | Gates in unique directories, the preservation and demonstration runs, and evidence under `docs/agent-runs/phase-04/phase-4e/` |
| 8 | code-reviewer | Read-only verdicts after steps 2 and 5, and a final verdict |

## 6. Validation plan (defined before implementation)

### 6.1 Independent expected values

- test-engineer writes `tests/contracts/tools/candidate_expected.py`, in standard-library Python. It implements the token rule, the keys and every feature from ER's policy document, and the `cbk1` and `mc1` hashes from the StableIds framing documentation.
- Its vectors are checked into `tests/contracts/src/test/resources/` and compared by a contract spec against core.
- domain's own generator, `gen_candidate_goldens.py`, is a separate, second derivation. When the two disagree, the gate fails. Neither is regenerated to match the other.

### 6.2 Adversarial and boundary cases

These are synthetic. They are cases that cover every branch, not samples of the data.

- **Names:**
  - inverted with a comma, with no comma, and with one token;
  - apostrophes ', ’ and ʼ;
  - combining marks, precomposed against decomposed;
  - digit suffixes "0001";
  - names that are initials only;
  - a name with no letters;
  - a family name longer than 128 code points;
  - CJK and Cyrillic letters, which are letters and are kept;
  - `|`, `_` and U+0000 in raw input;
  - a DOI value containing `|`, in RW, WX and the ordering checks.
- **Titles:**
  - generic titles ("Preface", "Keynote");
  - a title made only of stopwords;
  - a title that is empty after tokenizing;
  - a truncated title, as in the real "CLIMBER" shape;
  - a trailing period.
- **Years:** missing, and differing by one, as in the real 2002/2003 shape.
- **Ladders:**
  - an oversize key at L0, then L1, then L2, ending terminal;
  - `R1C` with zero coauthors;
  - `R1C` at the context cap and one above it;
  - a `_` placeholder block;
  - a key that is oversize only through subjects that were not routed (X3).
- **Pairs:**
  - the same pair from 1 family, and from every family;
  - a within-source-only block;
  - a mixed block where |D| = 1 and |O| = maxBlockSize − 1;
  - a block exactly at maxBlockSize, and one above it.
- **Cap:**
  - fanout at the cap, and one above it;
  - both sides of a pair overflowing;
  - more than `maxOverflowSubjects` overflowing mentions.
- **J04:**
  - an oversize conflict giving `INDETERMINATE`;
  - disjoint DOIs and ORCIDs;
  - one DOI on three records;
  - an identifier run bound to other upstreams;
  - an identifier run that is REVOCATION_FAILED.
- **Bounds:**
  - each run-parameter bound at, and one above, its value;
  - each config field absent, at 0, at its range end and one past it;
  - the defaults file defining a blocking field, which must fail as a defect.
- **Integrity:**
  - each INTEGRITY reason through a seam;
  - an upstream changed at each U point;
  - a tampered side input;
  - a forged final completion.
- **Empty input:** zero subjects, and zero cross-source blocks.

### 6.3 Determinism

C1 to C7 (§4.10), on synthetic runs and on the real-sample run.

### 6.4 Regression

- P1 to P3 (§4.11).
- Every existing suite passes unchanged.
- The counter budget spec passes.
- `HadoopTestWiringSpec` gains list entries only.

### 6.5 Bounded offline demonstration

**Inputs.** The tracked real samples only: 10 DBLP works with 25 mentions, and 5 OpenAlex works with 19 mentions. They pass through committed J01, J02 and J03/J04 runs built locally in gate directories. There is no network, no cache and no AWS.

**Two runs:**
- **(a)** Bounds large enough that nothing is oversize.
- **(b)** `blockingMaxBlockSize = 2` and a small cap, so the real data exercise the oversize ladder and P2. Under P1 the most that can exist is 25×19 = 475 mention pairs and 10×5 = 50 work pairs.

**Expected values.** test-engineer's script computes them from the sample files directly. The orchestrator compares, with an expectation of zero differences, the per-family key counts, blocks, coverage outcomes, candidates and their block lists, feature values, overflow records and counters.

**What the samples can and cannot show.**
- **They show:** that the logic runs on real record shapes. Those shapes include initials-only OpenAlex names, a one-year difference, a truncated title, trailing periods, curly against straight apostrophes, and affiliations present only in OpenAlex.
- **They do not show:** skew, scale, blocking recall, reduction ratio or linkage quality. No gold set exists, and every OpenAlex work was allowlisted by DOI from these same DBLP records, so cross-source agreement is there by construction.
- **Synthetic fixtures carry:** every hot-key, cap, budget and integrity case.

## 7. Risks and carried items

- **R-1. One very common key in J05a goes to one reducer.** Memory is constant and time is linear (as RR14).
- **R-2. Directed emission in J06a doubles the shuffle.** This is the price of computing exact fanout without another join.
- **R-3. The candidate gate opens three upstream protocols on every read,** so the refusal is permanent if an upstream disappears (as RR17). Re-hashing costs rise (RR13).
- **R-4. No per-work cap** (X14).
- **R-5. Block membership depends on the input set** (ER R5). A pair may be blocked at different levels in two runs over different inputs. The `mc1` ID is unaffected; `blockIds` differ.
- **R-6. Name-order ambiguity is not handled in v1,** for example "wang wei" against "wei wang" (ER R2).
- **R-7. Fold behavior depends on the JDK's Unicode tables** (RR8).
- **R-8. The `cbk1` and `mc1` prefixes are not reserved** (RR5).
- **R-9. Under D4-A, the shape change to `HadoopConfig` is a source break** for any consumer that pattern-matches it. None is known in `modules/hadoop`. This is checked at step 2.
- **R-10. Adding the enum value `CANDIDATE_GATE_REQUIRED`** may break a test that lists every case. It is fixed in the same step.
- **Carried:** G1, G2, G11, F5, F7, F8, R1 and R3, and RR1 to RR18.
