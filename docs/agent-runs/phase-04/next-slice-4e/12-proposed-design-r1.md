# 4E proposed design, revision 1 (orchestrator consolidation; supersedes 06)

**Status: PROPOSAL.** Nothing here is approved. D1, D4 and P1 to P4 in §2 are decisions for the human.

**What this revision is.** It replaces `06` entirely. `06` stays unchanged as the draft that `07` reviewed.

**Sources:**
- the first consultations: `03` (entity-resolution-engineer, "ER"), `04` (domain-engineer) and `05` (hadoop-engineer);
- the design review `07` (code-reviewer, REQUEST_CHANGES, 19 findings);
- the amendments put to the owners in `08`;
- the owners' answers: `09` (ER), `10` (domain) and `11` (hadoop).

Every policy item comes from ER's answer in `09`. §8 gives the disposition of each `07` finding.

## 1. Scope

**In scope (4E):**
- **C1 contracts in `modules/core`, built for both `core` and `core212`:**
  - `candidate-block-v1`
  - `candidate-coverage-v1`
  - `match-candidate-v1`
  - `candidate-block-link-v1`
  - `candidate-overflow-v1`
  - the internal codec `candidate-side-v1`
  - the new IDs `cbk1` and `mc1`
- **Pure core functions** `blocking-key-v1` and `candidate-features-v1`, each with a pinned binding.
- **ER policy documents** under `modules/entity-resolution/policy/**`. These are documents only, no code.
- **C7/D4:** one new field, `matching.blockingMaxContextKeysPerMention`; `Component.Hadoop` reads three blocking fields; one field description is reworded.
- **The candidate run in `modules/hadoop`,** seven MapReduce jobs:
  - J05i IdentifierAttach
  - J05s SubjectSummary
  - J05-L0, J05-L1 and J05-L2 BlockKey
  - J06a CandidateJoin
  - J06b CandidateCap

  It also adds `CandidatePipeline`, `LocalCandidateRunner`, the gate `openCandidate`, one additive branch in `PublicationGate.open`, and a new JOBS.md section.
- **Validation:** the independent expected-value scripts, adversarial and determinism tests, a preservation comparison for DBLP, J02 and J03/J04, and a bounded offline demonstration on the tracked samples.

**Out of scope:**
- any match decision, score, threshold, confidence, ranking, cluster, `CanonicalResearcher` or graph edge (Phases 5 and 6);
- `match-decision-v1`, which stays unchanged;
- any Phase 5 use of candidates or of J04 records, which needs its own ER consult;
- J09;
- the venue and affiliation blocking inputs, which are a partial requirement gap (§7, G-4E-1);
- citation, arXiv/S2 and homonym-suffix features;
- Crossref and ORCID sources;
- EMR, S3, AWS and Terraform;
- acquisition and cache reads;
- any claim about scale, skew or linkage quality;
- Phase 4 completion. G1 and G2 stay open.

## 2. Decisions for the human

| ID | Recommendation | Alternative | Consequences of the recommendation |
|---|---|---|---|
| **D1** | **Option A.** The pure blocking-key and feature functions, and the C1 contracts, live in `modules/core` and are written by domain-engineer. ER owns the policy, recorded under `modules/entity-resolution/policy/**`. hadoop-engineer owns the jobs and bounds. | **Option D.** A new `modules/match-policy` module owned by ER, which `hadoop` and `entityResolution` depend on. | The dependency direction is unchanged and the build is unchanged. Phase 5 reuses the same functions. The code author and the policy author are different agents, so any key or feature change needs an ER consult review. Both build variants compile the code. One constitutional path refinement is needed: factory-engineer writes it, the human ratifies it, and the session restarts. Option D needs changes to the CLAUDE.md module table, a new sbt project, an exception to the "contracts only" exchange rule, and a role-file change. |
| **D4** | **Option A, narrow.** `Component.Hadoop` adds exactly three `matching.blocking*` paths. One of them is new. Only the J05/J06 driver loads configuration. | **Run parameters.** `Component.Hadoop` is unchanged. The three bounds are required CLI parameters with no default anywhere, validated against the same ranges, and Phase 5 must refuse candidate runs whose recorded bounds differ from its configuration. | There is one source of truth shared with Phase 5. The costs are listed in full in the D4 text below. Taking the whole `matching` section is rejected, because it would put Phase 5 thresholds into Hadoop's typed configuration. |
| **P1** | **Pair scope:** mention-mention and work-work pairs only, cross-source only (one DBLP and one OpenAlex member). Within-source pairs are counted, never emitted. | Also emit within-source pairs. | Matches "cross-dataset entity-link candidates" (README 154). Pair growth per block is \|D\|×\|O\|. DBLP-internal homonym splitting is not served in 4E. |
| **P2** | **Per-mention cap:** a mention above `blockingMaxCandidatesPerMention` gets a `candidate-overflow-v1` record, and every pair touching it is withheld. There is no ranking and no top-k. The run succeeds. | Fail closed (BOUND_EXCEEDED, nothing published). Or report only (everything published). | Explicit, and the run stays available at corpus scale. Coverage loss shows in the overflow records and the counters. Report-only would make the bound meaningless. |
| **P3** | **J04 agreement never excludes a record.** Every published record goes through every family. Exact identifiers enter as the extra families RX, RW and WX, as cited group IDs and as features. | Exclude agreement members from the probabilistic families. | No decision is hidden. On the samples, exclusion would remove all 5 OpenAlex works. |
| **P4** | **Upstream identifier rejects:** the candidate run is REFUSED with `IDENTIFIER_REJECTS_PRESENT` when the identifier run's `rejectedRecords` > 0. | Read J03 `rejects` and bring back an `INDETERMINATE` feature status for the affected records. ER and domain would then extend the policy and the record. | Features never read as falsely MISSING. The cost: an identifier run with any `TOO_MANY_OBSERVATIONS` reject cannot feed a candidate run until `blocking-key-v2` or `candidate-features-v2` handles it. The demonstration's identifier run has `rejectedRecords = 0` (`phase-4d/raw/demo/identifier/…/identifier-run-completion.json`). |

**Proposed decision texts.** None of them is recorded as approved.

- **D1:** "D1 (4E): Blocking-key and Phase 4 candidate-feature functions, and the candidate contracts (`candidate-block-v1`, `candidate-coverage-v1`, `match-candidate-v1`, `candidate-block-link-v1`, `candidate-overflow-v1`, and the internal `candidate-side-v1`), live in `modules/core` and are written by `domain-engineer`, shared by `core` and `core212`. `entity-resolution-engineer` owns their policy: key families, key text, fallback order, feature names and definitions, allowed statuses, missing-value rules, and the labels `blocking-key-v<n>` and `candidate-features-v<n>`. It records that policy under `modules/entity-resolution/policy/**`. `hadoop-engineer` owns J05 and J06, bound enforcement and oversize handling, and changes no key or feature semantics. Thresholds, scores and match decisions remain in `modules/entity-resolution`. Hadoop does not depend on entityResolution. Phase 4 consumption of J03/J04 output is governed by the entity-resolution-engineer consult recorded in `next-slice-4e/09` ("J04 CONSUMPTION SENTENCE"). A separate consult is still required before any Phase 5 use."
- **D1 constitutional path refinement.** factory-engineer adds it to the "Path refinements" list in `docs/agents.md`. The human then ratifies it and the session restarts. No CLAUDE.md, role-file, hook or build change is needed, because `modules/core/**` and `modules/entity-resolution/**` already belong to these owners. The text: "- Blocking-key and candidate-feature code consumed by `hadoop` lives in `modules/core/**` and belongs to `domain-engineer`. Its policy specification belongs to `entity-resolution-engineer` under `modules/entity-resolution/policy/**`. A change to key or feature behavior, or to its version label, needs an `entity-resolution-engineer` consult review before `code-reviewer`. `hadoop-engineer` owns the blocking jobs and their bounds, not their key or feature semantics."
- **D4:** "For Phase 4E, Component.Hadoop interprets exactly `application`, `storage.rawBucket`, `storage.curatedBucket`, `matching.blockingMaxBlockSize`, `matching.blockingMaxCandidatesPerMention` and `matching.blockingMaxContextKeysPerMention`. Hadoop interprets no other `matching` field. The third field is new: an integer from 1 to 10,000 (`ConfigBounds.MaxContextKeysPerMention`), with environment variable `SCHOLARCHAIN_MATCHING_BLOCKING_MAX_CONTEXT_KEYS_PER_MENTION`. Like every `matching` field, it is also required for Application and EntityResolution. `MatchingConfig` gains it as its last field, and `HadoopConfig` gains `blocking: BlockingBounds` with all three values. Both are source breaks for positional construction. The schema stays `scholarchain-config-v1`: a complete v1 file without the new field no longer loads, which is acceptable because no deployed profile exists. All three blocking fields stay required with no default in any layer, code included. Only the J05/J06 driver loads configuration, once, on the client, with an injected environment. A load problem refuses the run before any write. The values reach tasks as run-scoped job keys and are recorded in the manifest and in the candidate run completion. The DBLP, J02 and J03/J04 drivers are unchanged. All other J05/J06 limits stay run parameters."
- **P1 to P4:** accepted as written in the table above.

## 3. Policy, as ER answered in `09`

**Labels.** `blocking-key-v1` for blocking keys and `candidate-features-v1` for features.

**Token rule** (`03 §1.1`):
1. Delete apostrophes.
2. Apply NFD, remove category Mn, then NFC.
3. Split on code points that are not letters or digits.
4. For names, drop tokens that are all digits.
5. Family and given part: split on one comma; otherwise the last token is the family. `g1` is the first given token, and `i1` is the first code point of `g1`.
6. Titles use the fixed stopword list.

**Families and strict ladders.** Every key above level 0 extends exactly one key of the level below (`09` X4):

| Family | Kind | L0 | L1 | L2 |
|---|---|---|---|---|
| `R1` | MENTION | `R1\|family\|i1-or-_` | `R1F\|family\|g1-or-_` | `R1C\|family\|g1-or-_\|coFamily`, one per distinct coauthor family, at most `blockingMaxContextKeysPerMention` |
| `RX` | MENTION | `RX\|orcid\|value` | — | — |
| `RW` | MENTION | `RW\|ns\|family\|i1-or-_\|value`, one per work-namespace value of the mention's work | — | — |
| `W1` | WORK | `W1\|all title tokens` | `W1Y\|tokens\|year-or-_` | `W1YA\|tokens\|year-or-_\|firstFamily-or-_` |
| `W2` | WORK | `W2\|first ≤3 significant tokens` | `W2A\|s\|firstFamily-or-_` | `W2AY\|s\|firstFamily-or-_\|year-or-_` |
| `W3` | WORK | `W3\|firstFamily\|year` | `W3T\|firstFamily\|year\|s1` | — |
| `WX` | WORK | `WX\|doi\|value` | — | — |

**Root keys.** `R1F` determines its root, because `i1` is the first code point of `g1`. If `g1` is absent, both are `_`. So `BlockingPolicy.rootKeyText(family, level, keyText)` is a pure function. This answers `10` A1: the R1F layout needs no change.

**Key text.** The `keyText` fields are separated by `|`. Every component is a letter-or-digit token or `_`, except a trailing identifier value, which is the text after the fixed number of separators.

**Outcomes** (`09` A3):
- `NO_KEY` occurs only at L0, when the family's L0 key is undefined: no letter token in the name; W2 with no significant token; W3 with no year or no authors; RX, RW or WX with no qualifying J03 value.
- `NO_FALLBACK_KEY` occurs only at L1 or higher: R1C with no coauthor family, or W3T with no significant token.
- `CONTEXT_KEY_OVERFLOW` occurs only at R1/L2. A mention above the cap gets no R1C keys, never the first k.
- `KEY_TOO_LONG` and `TOO_MANY_KEYS` withhold every key of that (subject, family, level). `TOO_MANY_KEYS` applies to every family except R1C (A7).
- `_` fills an absent refinement component only when the level's key is otherwise defined.

**Oversize** means `memberCount > blockingMaxBlockSize`, and nothing else. Hitting `maxBlockBytes` first is the resource failure BOUND_EXCEEDED `MAX_BLOCK_BYTES`, never an oversize block.

**Exact paths** (`09` A5). RX, RW and WX are keyed on J03 values. Their blocks cite the J04 group of their key when one exists. The claim, as ER worded it: "For RX and WX, a level-0 block has the same subject set as the J04 group of its key when neither the block nor the group is oversize and no key outcome drops the value for any member. An RW block holds the mentions of that group's works that share a name key. Pairs are cross-source only. Agreement on a key is not identity."

**Features** (`03 §3` as amended by `09`):
- **Value types.** Values are integers only, of kind COUNT, FLAG (0 or 1) or DISTANCE.
- **Statuses**, in order of precedence:
  1. `NOT_APPLICABLE`: the policy defines no value for this pair.
  2. `MISSING_LEFT`, `MISSING_RIGHT` or `MISSING_BOTH`: a needed input is absent.
  3. `PRESENT`.

  Each catalog entry lists the statuses it allows, and validation rejects any other (`10` A6).
- **Names.** Side suffixes are `Left` and `Right`, and the feature formerly called `authors.samePositionFamilyEqualCount` is now `authors.positionalFamilyEqualCount`.
- **Exact conflict counts.** `exactId.conflictsLeft` and `exactId.conflictsRight` are exact counts of the distinct J04 conflicts whose scope contains the subject (S by subjectId, K by (ns, value, sourceType, snapshot), M by the same plus recordId), and oversize conflicts are included.
- **`work.exactIdShared`** is computed through J05s.
- **Always `NOT_APPLICABLE` in 4E:** `affiliation.institutionInter` and `venue.equal`.

## 4. Contracts (core, both variants; `10`)

All of them are in the new file `scholarchain/domain/MatchCandidates.scala`, under the new registry `CandidateContracts`. `DomainContracts` and C5 are unchanged. The style is sealed abstract classes, case objects and pattern-match tables, with no construct that only Scala 3 has.

**`candidate-block-v1` `CandidateBlock`**
- **Fields:** `blockId`, `blockingPolicyVersion`, `subjectKind`, `family`, `level`, `rootBlockId` (present exactly when `level ≥ 1`), `keyText`, `memberCount: Long ≥ 1`, `sourceCounts`, `maxBlockSize`, `oversize`, `disposition`, `exactGroupId: Option` (allowed only for RX, RW and WX), `memberDigest`, `members` and `provenance`.
- **The disposition is a function of the fields:**
  - `SINGLETON` when `memberCount == 1`.
  - `EXPANDED` when `2 ≤ memberCount ≤ maxBlockSize`.
  - `OVERSIZE_REKEYED` when oversize and `level < lastLevel(family)`.
  - `OVERSIZE_UNEXPANDED` when oversize at the last level.
- **Not oversize:** the members are complete and strictly ascending, the digest is recomputed from them, and `provenance.sources` holds the members' sources.
- **Oversize:** no members are listed, the `sourcesPointer` is `coverage-by-block:<blockId>`, and the digest is streamed over exactly `memberCount` IDs (C5 Builder pattern).
- **`sourceCounts`** are sorted and sum to `memberCount`.
- **`rootBlockId`** is recomputed from `rootKeyText`.
- **ID:** `cbk1:H(blockingPolicyVersion, subjectKind, family, level, keyText)`.

**`candidate-coverage-v1` `CandidateCoverage`**
- **Membership lines:** one per (subject, family, level, block). The outcome equals the block's disposition, and `keyCount` is null.
- **No-block lines:** one per (subject, family, level, outcome), with `blockId` null and `keyCount` set:
  - the number of keys dropped, for `KEY_TOO_LONG`;
  - the number of keys produced, for `TOO_MANY_KEYS` and `CONTEXT_KEY_OVERFLOW`;
  - 0 for `NO_KEY` and `NO_FALLBACK_KEY`.
- **Provenance:** exactly the subject's SourceRef, with `policyVersion = blocking-key-v1`. The subject is bound to its source.
- **No ID.** The natural key is enough. A routed subject has one membership line at every level it reached, so `coverage-by-block:<id>` resolves to exactly the set the digest covers.

**`match-candidate-v1` `MatchCandidate`**
- **Fields:** `candidateId`, `subjectKind`, `leftId`, `rightId`, `left`, `right`, `blockCount: Long ≥ 1`, `blockDigest`, `blockIds`, `exactGroupIds`, `exactConflictIds`, `features`, `blockingPolicyVersion`, `featureSetVersion` and `provenance`.
- **Inline or pointer:**
  - **Inline.** When `blockCount ≤ maxInlineBlockIds`, `blockIds` lists all of them, sorted, and the digest is recomputed.
  - **Pointer.** Otherwise `blockIds` is empty and `sourcesPointer = blocks-by-candidate:<mc1>` resolves to `candidate-block-link-v1` lines. This follows J04's oversize pattern (`11` A7), so an ordinary large-team pair does not fail the run.
- **`exactGroupIds`:** every J04 group whose (ns, value) both sides carry, whichever block produced the pair (`09` A5, `10` A5). It is sorted and may be empty.
- **`exactConflictIds`:** the conflicts whose scope contains either side.
- **`features`:** exactly the catalog, in name order.
- **ID:** `mc1:H(subjectKind, leftId, rightId, left.sourceType, left.snapshot, right.sourceType, right.snapshot, blockingPolicyVersion, featureSetVersion)`. It contains no run, bound, block, feature value or clock. One ID with two contents in a run is FAILED `CANDIDATE_ID_COLLISION`.
- **Validation:**
  - the ID is recomputed;
  - `PairOrder.problem`;
  - the IDs parse for the kind;
  - each side is bound to its source;
  - the source types differ (P1);
  - the provenance sources are exactly {left, right};
  - the labels are in the allowlist;
  - model and prompt versions are null.

**`candidate-block-link-v1` `CandidateBlockLink`.** Fields: `candidateId`, `blockId`, `family`, `level` and `provenance`. The natural key is (candidateId, blockId), and the lines are sorted.

**`candidate-overflow-v1` `CandidateOverflow`.** Fields: `subjectKind = MENTION`, `subjectId`, `source`, `distinctCandidates`, `cap`, `withheldPairs`, both labels and `provenance`.

**Internal codec `candidate-side-v1` `CandidateSide`.** It is a core codec because its fields are exactly what `BlockingPolicy` and `CandidateFeatures` consume. `CandidateFeatures.binding` pins its schema version. It is documented as internal and never published.

**Cross-record gate checks** (in the hadoop gate):
- every `blockId` cited by coverage, candidates or links resolves;
- every candidate block is EXPANDED and lists both sides;
- every `exactGroupId` agrees with the J05i attachment.

**Vocabulary rules:**
- No field holds a decision, a match outcome, confidence, score, threshold, rules fired, researcher ID or `decidedAt`. Strict decoders reject extra keys.
- A catalog test bans family and feature names that contain score, confidence, probability, decision, accept, reject, threshold, same, identity, resolved or link. ER checked the catalog against this list (`09` A11).
- The Scaladoc says: "candidate generation only; not identity, not a match".

**IDs.** `CandidateBlockId` (`cbk1`) and `MatchCandidateId` (`mc1`) are added to Ids.scala and StableIds.scala. They are not reserved (RR5).

## 5. The candidate run (hadoop; `05` and `11`)

### 5.1 Upstreams, binding, refusals

The candidate run is a new run kind. Three roles are each required:
- `DBLP_EXTRACT`, through `openDblpExtract`, which reads J01 `works`;
- `SOURCE_NORMALIZE`, through `openSource` plus the outcome rule, which reads J02 `works`;
- `IDENTIFIER`, through `openIdentifier`, which reads J03 `observations` and J04 `groups` and `conflicts`.

**Refusals, before any write:**
- `UPSTREAM_SET_INCONSISTENT`: the identifier run's two recorded upstreams must equal the given DBLP and source runs, field by field. An identifier run with only one upstream is therefore refused.
- `IDENTIFIER_REJECTS_PRESENT` (P4).
- A strict-outcome failure in any gate.

**Binding.** U1 opens and pre-scans the upstreams. They are opened again after every job and before staging, and any difference is FAILED `UPSTREAM_CHANGED`. The evidence class is derived as in JOBS.md:667. "Unmatched" means every published subject (P3).

### 5.2 Jobs

**Settings common to every job:**
- no combiner;
- values sorted by unsigned bytes;
- the partitioner takes the first 8 bytes of SHA-256 of the scope prefix;
- U+0000 separates key fields;
- speculation off;
- map output uses DefaultCodec;
- final output is uncompressed JSONL.

1. **J05i IdentifierAttach.**
   - **Partition scope:** `ns␀value`. The keys are:
     - `…␀0` for the G group;
     - `…␀1␀st␀snap␀0` for the K conflict;
     - `…␀1␀st␀snap␀1␀recordId␀0` for the M conflict;
     - `…␀1␀st␀snap␀1␀recordId␀1␀observationId` for an observation.

     Every record therefore sorts before the observations it covers.
   - **Memory:** O(1), the current group, K and M IDs plus the counts of each scope.
   - **INTEGRITY:** `ORPHAN_EXACT_RECORD`, and `EXACT_COUNT_MISMATCH` (an observation count that differs from the record's count).
   - **Output:** the hadoop-local `identifier-attachment-v1`, which is the observation together with its group ID and its K and M conflict IDs. It is parsed through the core codecs.
2. **J05s SubjectSummary.**
   - **Key:** (sourceType, snapshot, recordId) from each input's SourceRef. `workId` is never parsed.
   - **Order:** the work line, then S conflicts, then the attached observations.
   - **Checks:**
     - the work line has exactly one SourceRef;
     - a mention observation's subject is one of the work's mentions, and a work observation's subject is the work, otherwise `OBSERVATION_SUBJECT_NOT_IN_RECORD`;
     - an observation with no work line is `ORPHAN_OBSERVATION`.

     All three failures are INTEGRITY.
   - **Memory:** at most `maxGroupBytes` per record, or BOUND_EXCEEDED.
   - **Output:** `subjects`, one `candidate-side-v1` per work and per mention. A mention side carries its work's context and identifier values. A side above `maxSummaryBytes` is BOUND_EXCEEDED.
3. **J05-L0, J05-L1 and J05-L2 BlockKey.** All three always run.
   - **Input:**
     - L0: every side.
     - L1 and L2: each (side, oversize parent key) pair, using the level below's `oversize-keys` as a side input. The side input is held as SHA-256 key hashes (32 B each), limited by `maxSideInputBytes`, and hash-checked against the previous job's completion; a mismatch is INTEGRITY `SIDE_INPUT_CHANGED`.
   - **Mapper:** it recomputes the parent keys and emits a level key only for a parent in the set. No-block outcomes go out under `N␀subjectId␀family␀level`.
   - **Reducer**, with scope (family, level, key), members arriving in ascending subjectId order:
     - It buffers at most `maxBlockSize` sides, within `maxBlockBytes` (otherwise BOUND_EXCEEDED `MAX_BLOCK_BYTES`).
     - Past `maxBlockSize` it switches to the oversize path: the digest is streamed, and a coverage line is written for every member, buffered or later.
     - It writes `blocks`, which hold every disposition including SINGLETON; `block-input` (internal, for EXPANDED blocks with at least one DBLP and one OpenAlex member); `coverage`; `oversize-keys` (the full key text, kept for audit); and `stats` (per-source member counts and side byte sums).
   - **Effect:** no oversize scope is ever compared pairwise. That is the strategy README 2245 asks for, not a bigger reducer.
4. **J06a CandidateJoin.**
   - **Before submission,** two checks, either of which may bind:
     - the exact Σ\|D_b\|×\|O_b\| must not exceed `maxPairsTotal`;
     - the projected bytes must fit the remaining `maxWorkDirBytes`. The projection is the exact fragment bytes, 2 × Σ_b(\|O_b\|·bytes(D_b) + \|D_b\|·bytes(O_b) + overhead), plus, per pair, one full line and one marker for the J06b shuffle, the staged line and the published line, each at `maxCandidateLineBytes`.
   - **Mapper:** it streams the D×O pairs of each block-input line, counts the exclusions explicitly (self-pair, same work, same record), and counts within-source pairs arithmetically. It emits the fragments `(a␀b)` and `(b␀a)`.
   - **Reducer:**
     - It keeps the first fragment's side bytes and compares later fragments by streamed hash; a mismatch is `MEMBER_SUMMARY_MISMATCH`.
     - It holds blockIds only, at most the derived bound: max(1, context cap) for R1, plus `maxKeysPerSubject` for each of RX, RW and WX, plus 1 for each of W1, W2 and W3. More is INTEGRITY.
     - It computes the features once.
     - It writes the candidate where a < b. A pair with more than `maxInlineBlockIds` blocks gets the pointer form, and its links are written.
     - It writes `fanout` for each subject.
5. **J06b CandidateCap.**
   - **Driver:** it selects the overflow set from `fanout` (at most `maxOverflowSubjects`, otherwise BOUND_EXCEEDED) and writes it as a hash-checked side input.
   - **Mapper:** it emits the J05s subject markers, the full staged line under its left subject and a marker under its right subject.
   - **Reducer**, per subject:
     - A candidate is kept only when neither side is in the overflow set.
     - It is written from the left scope.
     - It counts `RECORDS_WITHOUT_CANDIDATE`, by reason (`NO_CROSS_SOURCE_PARTNER`, `OVER_CAP` or `ALL_PARTNERS_WITHHELD`) and by kind.
     - Memory is O(1).
   - **Overflow records:** the driver writes the `candidate-overflow-v1` records from the overflow set.
   - **Withheld pairs' links:** the links of withheld pairs are not published.

### 5.3 Limits: explicit outcomes, never truncation

| Limit | Source | When exceeded |
|---|---|---|
| `blockingMaxBlockSize` | Configuration | The key is oversize. Members are re-keyed at the next level, or the block ends OVERSIZE_UNEXPANDED. Recorded in the block record, coverage, and the `OVERSIZE_BLOCK` counter |
| `blockingMaxContextKeysPerMention` | Configuration | No R1C keys; coverage outcome `CONTEXT_KEY_OVERFLOW` |
| `blockingMaxCandidatesPerMention` | Configuration | P2: an overflow record, and every pair touching the mention is withheld |
| `maxKeysPerSubject`, `maxKeyBytes` | Run parameter | Coverage outcome `TOO_MANY_KEYS` or `KEY_TOO_LONG` for that (subject, family, level) |
| `maxInlineBlockIds` | Run parameter | The candidate switches to the pointer form. Nothing is lost |
| `maxOversizeKeys`, `maxSideInputBytes`, `maxOverflowSubjects`, `maxPairsTotal`, the projection | Run parameter | BOUND_EXCEEDED before the next job is submitted |
| `maxBlockBytes`, `maxGroupBytes`, `maxSummaryBytes`, `maxCandidateLineBytes`, `maxPairsPerTask`, input limits, `maxWorkDirBytes`, deadline | Run parameter | BOUND_EXCEEDED, typed, and nothing is published |

### 5.4 Failure model, publication, gates

- **Failure model:** as in 4D. INTEGRITY is typed and FAILED, and it takes precedence over bound signals.
- **INTEGRITY reasons:** the reused set, plus `SIDE_INPUT_CHANGED`, `ORPHAN_EXACT_RECORD`, `EXACT_COUNT_MISMATCH`, `ORPHAN_OBSERVATION`, `OBSERVATION_SUBJECT_NOT_IN_RECORD`, `MEMBER_SUMMARY_MISMATCH`, `SUBJECT_ID_COLLISION` and `CANDIDATE_ID_COLLISION`.
- **Refusals:** `UPSTREAM_SET_INCONSISTENT` and `IDENTIFIER_REJECTS_PRESENT`.
- **Per-record outcomes:** the only ones are coverage outcomes. The `candidate-reject-v1` record is hadoop-local and carries no paths or clocks.

**Publication.** The accepted protocol, re-implemented on the reused primitives:
- **Files:** `candidate-run-completion.json` (staged as `_….tmp`, withdrawn to `_….revoked`), `candidate-run-manifest-v1` and `candidate-run-outcome-v1`.
- **Outcome contents:**
  - `candidatePublished`, `candidateRunCompletion`, `evidenceClass` and `failureReason`;
  - both labels;
  - the three resolved configuration values;
  - `configVersion` and the configuration file's SHA-256;
  - the largest observed block (README 1172), per level.
- **`candidate-run-completion-v1`, read strictly:**
  - exactly the seven jobs, in order;
  - the three upstreams with their hashes;
  - `IDENTIFIER.rejectedRecords = 0`;
  - the counts of `blocks`, `coverage`, `candidates`, `links`, `overflow` and `rejects`, checked against the LF counts of bytes whose hash matches the listed one.

**Gates.**
- The private in-run check, and the public `openCandidate(fs, runDir, runId, snapshot)`. The public gate applies the outcome rule and reopens every upstream on every read.
- `PublicationGate.open` refuses the seven job names as `CANDIDATE_GATE_REQUIRED`. This is one additive branch and one enum case.
- The internal outputs (`attachments`, `subjects`, `block-input`, `candidates-staged` and `fanout`) are listed in their job completions so the chain can be checked. They are not consumer outputs.
- The guarantees C-G1 to C-G17 are re-proved through seams, not inherited. G11 and RR12 are carried.

### 5.5 Counters and driver invariants

**Counters** (`11`):
- Every job has the nine README 1161 counters: INPUT, ACCEPTED, REJECTED, DUPLICATE, CONFLICT, OVERSIZE_BLOCK, EMITTED_PAIR, MISSING_KEY and SCHEMA_FAILURE.
- The job-specific counters bring the totals to:

| Job | User counters |
|---|---|
| J05i | 17 |
| J05s | 16 |
| J05-Li | 47 |
| J06a | 17 |
| J06b | 19 |

- Every total is at most 64. A budget spec checks it.
- Membership counts per family and disposition come from `stats`, not from counters.

**Invariants.** A failure of any of them is INTEGRITY.
- **J05i:**
  - ACCEPTED = the observations in the identifier completion.
  - Groups and conflicts equal the identifier completion's counts.
- **J05s:**
  - SIDES_WORK = the number of work lines.
  - SIDES_MENTION = the J01 `mentions` lines plus the J02 `mentions` lines.
- **J05-Li:**
  - Σ KEYS = Σ block members.
  - Coverage lines = memberships + no-block lines.
  - OVERSIZE_BLOCK = the `oversize-keys` lines = the oversize blocks.
  - At level i ≥ 1, the parent memberships in = the members of OVERSIZE_REKEYED blocks at level i−1, which also equals the parents with keys plus the no-block outcomes at level i.
- **J06a:**
  - PAIR_FRAGMENTS = 2 × (Σ over EXPANDED blocks of \|D_b\|·\|O_b\| − EXCLUDED).
  - EMITTED_PAIR + DUPLICATE = PAIR_FRAGMENTS / 2.
  - Σ fanout = 2 × EMITTED_PAIR.
- **J06b:**
  - KEPT + WITHHELD_PAIR = EMITTED_PAIR.
  - KEPT = the `candidates` lines.
  - CANDIDATE_OVERFLOW = the overflow lines.
  - Subjects with a candidate + Σ RECORDS_WITHOUT_CANDIDATE = every side.

### 5.6 Determinism

C1 to C6 as in 4D:
- C1: the same inputs and RunId give byte-identical output.
- C2: any split size.
- C3: 1, 2 or 4 reducers give the same multisets.
- C4: another RunId, once masked.
- C5: the upstreams in any order.
- C6: upstreams laid out by other reducer counts.

C7 adds that the order in which a side input is listed does not matter. No record holds a path, clock or host value.

## 6. Configuration and run parameters

**Configuration (D4-A).** No field has a default in any layer. The specs pass explicit values.

| Path | Type and range | Default | Justification |
|---|---|---|---|
| `matching.blockingMaxBlockSize` | Int, 1 to 1,000,000 (exists) | none | Evaluated policy value (README 2245) |
| `matching.blockingMaxCandidatesPerMention` | Int, 1 to 100,000 (exists) | none | Evaluated policy value. New description (`10` A12): "Most candidates one author mention may take part in. A mention above it is an explicit, reported outcome; candidates are never dropped to fit." |
| `matching.blockingMaxContextKeysPerMention` | Int, 1 to 10,000 (**new**; the range is an engineering proposal) | none | Policy bound on R1C fan-out (ER). Description: "Most coauthor-context blocking keys one author mention may produce. A mention above it gets none of them, as an explicit, reported outcome." |

**Run parameters.** These are design values for bounded local testing only, as in `IdentifierBounds.design` (IdentifierPipeline.scala:71-84). They are engineering proposals, not evaluated values. Each must be > 0, or the run is refused before any write.

| Parameter | Design value | Basis |
|---|---|---|
| `maxInputBytes`, `maxInputRecords`, `maxRecordBytes` | 64 MiB, 2,000,000, 8 MiB | As in 4D |
| `maxGroupBytes` (J05s per record) | 64 MiB | As in 4D |
| `maxKeysPerSubject` | 64 | Every family except R1C gives a few keys |
| `maxKeyBytes` | 4,096 | Generous for a title key |
| `maxSummaryBytes` | 256 KiB | About 6,000 author families at about 11 B each covers the largest plausible teams (`11` A8) |
| `maxBlockBytes` | 64 MiB | As `maxGroupBytes` |
| `maxOversizeKeys` | 10,000 per level | As hashes this is about 320 KiB of mapper heap |
| `maxSideInputBytes` | 64 MiB | Limits each side-input file |
| `maxOverflowSubjects` | 10,000 | Same order as above |
| `maxInlineBlockIds` | 32 | About 2.5 KiB of IDs fits inside the line limit with the about 3 KB catalog |
| `maxCandidateLineBytes` | 8,192 | About 40 features (about 2.4 KB), plus IDs and provenance (about 0.6 KB), plus up to 32 inline block IDs |
| `maxPairsTotal` | 5,000 | 4 × 8 KiB × 5,000 is about 156 MiB, leaving about 100 MiB for fragments and other outputs, so the two pre-submission checks bind at similar sizes |
| `maxPairsPerTask` | 5,000 | Not larger than the total |
| `maxWorkDirBytes` | 256 MiB | As in 4D |
| deadline, kill grace, watchdog | 180 s per job, 10 s, 250 ms | As in 4D (JOBS.md:774) |
| harness process limit | 1,500 s | 7 × 180 s = 1,260 s is above the default of 600 s (JOBS.md:192). Without it, a healthy run would end with exit 7 |
| reducers, split bytes | as in 4D | The output does not depend on them (C2, C3) |

**Loading (D4-A):**
1. `LocalCandidateRunner --config <file>`.
2. The safe-path checks.
3. `ConfigLoader.loadComponentFile(Component.Hadoop, path, env)`, with an explicit environment map.
4. On a problem, the run is refused before the run directory exists. The report gives paths and variable names only.
5. The values reach tasks as `scholarchain.candidate.*` job keys, which are run-scoped like RR9.
6. A tracked local profile fixture, with placeholder bucket names, lives under `modules/hadoop/src/test/resources` and belongs to hadoop-engineer.

**Core and contract files affected (D4-A, `10` A12).**
- **domain-engineer:**
  - `ConfigFields.scala`: the new field and the reworded description;
  - `ConfigBounds`;
  - `ConfigModel.scala`: `MatchingConfig` and `BlockingBounds`;
  - `ConfigComponents.scala`: the matching builder, the Hadoop sections, `HadoopConfig`, and the Scaladoc row;
  - `config/README.md`, at line 80 and in a new row;
  - `complete-v1.example.conf`;
  - `ConfigTestSupport`, `ConfigComponentSpec`, and `ConfigDefaultsSpec`, which gets the forbidden lines and carries the defaults-file case through `loadTextWithDefaults`;
  - plus a grep of `modules/core/src/test` for the hard-coded counts.
- **test-engineer (a paired order):** `ConfigFixtures`, `ConfigComponentContractSpec`, `ConfigContractSpec` and `ConfigEnvironmentContractSpec`. They land before the single `sbt check`.

## 7. Requirement gaps, risks and carried items

**Requirement gap.**
- **G-4E-1, partial gap (README 1141, 2228).** ER's text: venue and affiliation are named blocking inputs, and blocking-key-v1 emits neither. No cross-source value exists today. Venue IDs are scoped by source (StableIds.scala:21-22), and OpenAlex venueId is None (JOBS.md:465). DBLP inproceedings carry no affiliation (assumed, not verified; G1). Source is the pair-scope filter (P1), not a key component. A later label, blocking-key-v2, adds these inputs once a cross-source venue or affiliation normalization exists.

**Risks.**
- **R-1. Hot keys.** A hot value in J05i, or a hot key in J05-L0, reaches one reducer. Memory stays constant, and time grows linearly (RR14).
- **R-2. Shuffle cost.** Directed fragments double the J06a shuffle.
- **R-3. Upstreams.** The candidate gate reopens three upstream protocols on every read. The refusal is permanent if an upstream disappears (RR17), and re-hashing costs follow (RR13).
- **R-4. No per-work cap.** A work's fan-out is bounded by the families, `maxKeysPerSubject`, `maxBlockSize` and `maxPairsTotal`.
- **R-5. Input-set dependence.** Block membership depends on the input set. The `mc1` ID does not, but `blockIds` does.
- **R-6. Name order.** Ambiguous name order (for example "wang wei" against "wei wang") is not handled in v1.
- **R-7. Unicode tables.** Folding depends on the JDK's Unicode tables (RR8). The Python version used is recorded and compared with the JDK's (§9).
- **R-8. Prefixes.** `cbk1` and `mc1` are not reserved (RR5).
- **R-9. Source breaks.**
  - `HadoopConfig` and `MatchingConfig` change shape, which breaks positional construction. No module outside core references them (`07`).
  - Any complete v1 config without the new field fails to load.
  - Adding the enum case `CANDIDATE_GATE_REQUIRED` may break a test that lists every case. It is fixed in the same step.
- **R-10. P4 refusal.** An identifier run with any `TOO_MANY_OBSERVATIONS` reject cannot feed a candidate run.
- **R-11. Output volume.** One coverage line per subject × family × level reached, and one singleton block per singleton key. Both grow linearly. The projection does not count them; they are covered by `maxWorkDirBytes` through the watchdog.
- **R-12. Team size.** A team so large that a side goes past `maxSummaryBytes` makes the run BOUND_EXCEEDED. This is explicit.

**Carried:** G1, G2, G11, F5, F7, F8, R1, R3, and RR1 to RR18.

## 8. Dispositions of the `07` findings

| # | Sev | Disposition |
|---|---|---|
| 1 | HIGH | **Fixed.** J05i is keyed by value scope and J05s by record (§5.2). Conflict counts are exact, oversize conflicts included. P4 covers J03 rejects (`11` A4) |
| 2 | HIGH | **Fixed.** The affected files are listed (§6). A paired test-engineer order lands before the one `sbt check` (§9 work order) |
| 3 | HIGH | **Fixed.** Blocking is level by level, and `memberCount` counts routed members only. Coverage has one line per membership, so `coverage-by-block` resolves exactly. A core spec recomputes the digest |
| 4 | MED | **Fixed.** There are membership lines and no-block lines with `keyCount`. SINGLETON blocks are published. The invariants are restated per level. The X3 risk is gone |
| 5 | MED | **Fixed.** Counters per (family, outcome) are in J05-Li, and the membership counts are in `stats`. J06b is a reduce job, and it counts RECORDS_WITHOUT_CANDIDATE by reason and kind |
| 6 | MED | **Fixed.** The fragment bound is derived per family. Inline or pointer `blockIds` means a large team does not fail the run |
| 7 | MED | **Fixed.** The side input is held as hashes, and the values are corrected. The projection is exact for fragments and counts every copy. Either check may bind |
| 8 | MED | **Fixed.** Renamed to `authors.positionalFamilyEqualCount` (ER) |
| 9 | MED | **Fixed.** Every job has the nine README 1161 counters. DefaultCodec is used for map output |
| 10 | MED | **Fixed.** ER adopted or amended every policy item in `09`. The D1 text cites `09` |
| 11 | MED | **Fixed.** The D4 text and R-9 state the effects on MatchingConfig, Application and EntityResolution, the env var, ConfigBounds, and the schema |
| 12 | MED | **Fixed.** ER's qualified claim is used. `exactGroupIds` is kept, computed from attachments rather than from blocks |
| 13 | MED | **Fixed.** Recorded as G-4E-1 |
| 14 | LOW | **Fixed.** The script uses `unicodedata.category`, records its Unicode version, and has vectors for ², Ⅳ and U+0660 (§9) |
| 15 | LOW | **Fixed.** NOT_APPLICABLE, with a per-entry list of allowed statuses |
| 16 | LOW | **Fixed.** All the contracts are listed in §1 and in the D1 text |
| 17 | LOW | **Fixed.** 180 s per job, as in 4D. A harness process limit of 1,500 s |
| 18 | LOW | **Fixed.** The defaults-file case is tested in core by domain-engineer |
| 19 | LOW | **Fixed.** The cases are added and run (b)'s values are fixed (§9). The script reads the committed upstream outputs |

## 9. Validation plan

**Independent expected values** (test-engineer):
- **The script.** `tests/contracts/tools/candidate_expected.py`, standard-library Python 3.
  - **Inputs.** It reads the committed J01, J02, J03 and J04 output files, not the raw samples.
  - **Implementation.** It implements the token rule, keys, ladders, outcomes and features from ER's policy documents, and the `cbk1` and `mc1` hashes from the documented StableIds framing.
  - **Unicode.** It classifies characters with `unicodedata.category`, never `str.isdigit`, and it records `unicodedata.unidata_version` for comparison with the JDK.
- **Vectors.** They go into `tests/contracts/src/test/resources/`, and a contract spec compares core against them.
- **Domain's generator.** `modules/core/tools/gen_candidate_goldens.py` is a separate, second derivation. When the two disagree, the gate fails. Neither is regenerated to match the other.

**Adversarial and boundary cases.** All are synthetic: they cover the branches and are not samples.
- **Names:**
  - with and without a comma, and a single token;
  - the apostrophes ', ’ and ʼ;
  - combining marks, precomposed against decomposed;
  - "0001" suffixes, ², Ⅳ and U+0660 digits;
  - initials only, no letters at all, a family name above 128 code points;
  - CJK and Cyrillic;
  - `|`, `_` and U+0000 in raw input.
- **Identifier values:** a DOI value containing `|`, in RW and WX.
- **Titles:** generic ("Preface"), stopwords only, empty after tokenizing, truncated, a trailing period.
- **Years:** missing; off by one.
- **Ladders:**
  - an oversize key at L0, then at L1, then terminal at L2;
  - mixed R1C outcomes for one mention;
  - R1C with no coauthors;
  - R1C exactly at the context cap, and one above it;
  - a `_` block;
  - TOO_MANY_KEYS and KEY_TOO_LONG at every level;
  - `maxBlockBytes` reached before `maxBlockSize` (BOUND_EXCEEDED, not oversize).
- **Blocks:** a singleton; exactly `maxBlockSize` members, and one more; a within-source-only block; \|D\| = 1 with \|O\| = `maxBlockSize` − 1.
- **Pairs:**
  - the same pair from one family, and from every family;
  - a pair sharing more than `maxInlineBlockIds` blocks (the pointer form);
  - a pair at the fragment bound;
  - the INTEGRITY case above the fragment bound, through a seam.
- **The P2 cap:** fanout at the cap and one above it; both sides over the cap; more than `maxOverflowSubjects` subjects.
- **J04:**
  - oversize K, M and S conflicts, each resolved through its scope;
  - an oversize group;
  - disjoint DOIs and ORCIDs;
  - one DOI on three records;
  - RW over work observations.
- **Upstream refusals:**
  - an identifier run with one upstream, or bound to other upstreams (`UPSTREAM_SET_INCONSISTENT`);
  - an identifier run that ended REVOCATION_FAILED;
  - `rejectedRecords` > 0 (P4).
- **Run parameters:** each one at its value, and one above.
- **Configuration fields:** each field absent, 0, at the end of its range, and one past it. The defaults-file case goes in core.
- **INTEGRITY:**
  - every reason, through seams;
  - upstream changes at each U point;
  - a tampered side input;
  - an orphan observation;
  - an orphan exact record;
  - an observation whose subject is not in its record;
  - a forged final completion.
- **Empty inputs:** zero subjects; zero cross-source blocks; an empty level.

**Determinism:** C1 to C7 on synthetic runs and on the real-sample run.

**Regression:**
- P1: every accepted hadoop file outside the listed additive edits is byte-identical.
- P2: the existing core goldens and ID vectors are unchanged.
- P3: before-and-after DBLP, J02 and identifier runs show zero differences, using the 4D masked pattern.
- All existing suites pass.
- The counter budget spec passes.
- `HadoopTestWiringSpec` changes only by list entries.

**Bounded offline demonstration:**
- **Inputs.** Only the tracked real samples: 10 DBLP works with 25 mentions, and 5 OpenAlex works with 19 mentions. They go through J01, J02 and J03/J04 runs committed locally in unique gate directories. The demonstration uses no network, cache or AWS.
- **Run (a):** `blockingMaxBlockSize = 1000`, cap = 1000, context cap = 100.
- **Run (b):** `blockingMaxBlockSize = 2`, cap = 1, context cap = 100. This exercises the oversize ladder and P2.
- **Bounds.** Under P1, at most 25×19 = 475 mention pairs and 10×5 = 50 work pairs exist.
- **Expected values.** test-engineer's script computes every count, block, coverage line, candidate, feature, overflow record and counter from the committed upstream outputs. The orchestrator then compares them, expecting zero differences.

**What the samples show, and what they do not:**
- **What they show:** the logic running on real record shapes. These include initials-only OpenAlex names, a one-year difference, a truncated title, trailing periods, a curly against a straight apostrophe, and affiliations present in OpenAlex only.
- **What they do not show:** skew, scale, blocking recall, reduction ratio or linkage quality. No gold set exists, and every OpenAlex work was chosen by DOI from these same DBLP records, so the cross-source agreement is there by construction.
- **Synthetic fixtures** carry every hot-key, cap, budget and integrity case.
