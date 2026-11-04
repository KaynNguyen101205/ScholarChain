# entity-resolution-engineer consultation, 4E (policy, D1) (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
STATUS: COMPLETE
OWNER: entity-resolution-engineer
WORK ORDER: docs/agent-runs/phase-04/next-slice-4e/02-design-consultation-order.txt, the entity-resolution-engineer section and the shared constraints (design consultation 4E, read-only)
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used only Read. The Grep and Glob tools were not available in this session, so every path below was opened directly.
TEST RESULTS: none run (read-only order)
VALIDATION RESULTS: Not applicable. The role metrics (precision, recall, F1, coverage, unresolved rate) are N/A: Phase 4 makes no decisions and no gold set exists. Blocking recall (pair completeness) and reduction ratio also need a gold set, so the tracked samples cannot measure them.
ASSUMPTIONS:
- A1. J02 `works` lines carry their `authors` mentions. The WorkRecord contract makes `authors` required (SourceRecords.scala:257, 316). I did not check J02 output.
- A2. DBLP `inproceedings` mentions have empty `affiliationsRaw`. JOBS.md does not say how J01 fills it (G1).
- A3. A DBLP `rawName` may contain a homonym number such as "0001". `homonymSuffix` is always None (4B2 R2). Not checked against data.
- A4. The J05/J06 run reads the same DBLP and OpenAlex runs that the consumed identifier run lists as its upstreams. Hadoop must enforce this.
RISKS:
- R1. Cross-source affiliation, venue, citation, arXiv/S2 and openalex-author features have no data today. Real candidates will rest mainly on name, title, year and coauthor evidence.
- R2. Name-order ambiguity (for example "wang wei" vs "wei wang") is not handled in v1, so some recall is lost.
- R3. The text of `matching.blockingMaxCandidatesPerMention` reads "Most candidates kept per author mention" (ConfigFields.scala:503). "Kept" suggests truncation. The overflow rule below contradicts that reading, and domain-engineer should reword it.
- R4. Accent stripping and lower-casing depend on the JDK's Unicode tables (as RR8).
- R5. Block size is a fact about the whole input set. Two runs over different input sets can block the same pair at different fallback levels.
MANUAL ACTION REQUIRED: The human rules on D1 (below) and on three policy choices: cross-source-only pair scope (Q2), the overflow-not-truncate rule for the per-mention cap (Q1, item 6), and exact-identifier groups as features and extra blocks, never exclusions (Q4).
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The orchestrator reconciles this with the domain-engineer and hadoop-engineer reports. factory-engineer prepares the D1 constitutional diff for human ratification. After implementation: code-reviewer, then `sbt check` on core and core212.

DESIGN

0. Shared constraints, as the policy owner reads them
- Phase 4 emits blocks and MatchCandidate records whose features are integers, booleans or null. It emits no score, threshold, confidence, outcome, ranking, cluster or "best candidate".
- Grouping candidates transitively, or choosing among them, is a Phase 5 decision.
- Blocking and feature functions are pure, use no corpus statistics (except the block-size fields named below), and read no clock or randomness.
- They compile as shared core source: no Scala 3-only syntax, as in ExactIdentifiers.scala:23-26.
- Nothing changes text-normalization-v1 or any accepted record. The new rules are new version labels, `blocking-key-v1` and `candidate-features-v1`.

1. Blocking key families (Q1)

1.1 Shared token rule, `blocking-key-v1`
Input is the already-folded value: `AuthorMention.normalizedName` or `WorkRecord.normalizedTitle`. folded() is NFC, whitespace collapse and ROOT lower-case, with deliberately no accent or punctuation removal (TextNormalization.scala:58-61, 115-116). The rule:
1. Delete U+0027, U+2019 and U+02BC, so "o'brien" becomes "obrien".
2. Apply NFD, remove every code point in category Mn, then apply NFC, so "müller" becomes "muller".
3. Split on every code point that is neither `Character.isLetter` nor `Character.isDigit`. The resulting tokens hold only letters and digits, so `|` and `_` never occur inside a key field.
4. Names only: drop tokens that are all digits (A3).
5. Names only: if the folded name holds exactly one ',', the part before it is the family part and the part after it is the given part. Otherwise the last token is the family part and the earlier tokens are the given part. `family` is the last token of the family part. `given` is the list of given tokens, `g1` is the first given token and `i1` is the first code point of `g1`.
6. A name with no letter token gets no name key and counts `NO_NAME_KEY`. A missing component inside a fallback key is written `_`.
7. Title tokens: the step 1-3 tokens. A "significant" token is one outside a fixed, versioned stopword list: a, an, the, of, for, and, in, on, to, with, via, by, from, at, toward, towards, using.

These are blocking inputs only. A shared key is never evidence of identity: SourceRecords.scala:128-129 says the same of `normalizedName`.

1.2 Researcher-mention families (key text; fallback on oversize)
- `R1|<family>|<i1>`. Family plus first initial is the primary key. Expected skew is the highest of any family: common surname-initial pairs are heavy-tailed. Fallback L1 is `R1F|<family>|<g1 or _>`. Fallback L2 is `R1C|<family>|<i1>|<coFamily>`, one key per distinct coauthor family (the coauthors come from the mention's own work). That is the "coauthor context" family. Its fan-out needs a bound with no default (see 1.4). After L2 the block is terminal OVERSIZE.
- `RX|orcid|<value>`. Taken from cross-source J04 `G` groups (JOBS.md:719). Skew is minimal: such a group usually holds 2 members. No fallback: an oversize J04 group (`members = []`, JOBS.md:724) is a terminal OVERSIZE block.
- `RW|<namespace>|<value>|<family>|<i1>`. Mentions of the works that share one cross-source work-namespace group. This is coauthor and work context. Skew is minimal. No fallback.
- Affiliation: not emitted in 4E. DBLP has no affiliations (A2), so an affiliation key could only pair OpenAlex with OpenAlex, which is outside the scope in Q2.
- Source: not a key component. It is a member attribute used to filter pair scope.

1.3 Work families
- `W1|<all title tokens, space-joined>`. Exact-token title. Skew is low, except generic titles such as "preface", "keynote", "introduction" and "editorial". Fallback L1 is `W1Y|<tokens>|<year or _>`. Fallback L2 is `W1YA|<tokens>|<year or _>|<first-author family or _>`. Then terminal OVERSIZE.
- `W2|<first three significant tokens>`. Near title. Skew is medium. Fallback L1 is `W2A|<s1 s2 s3>|<first-author family or _>`. Fallback L2 is `W2AY|<s1 s2 s3>|<family or _>|<year or _>`. Then terminal OVERSIZE. A title with no significant token gets no W2 key. The primary key has no year, because preprint and proceedings years can differ by one.
- `W3|<first-author family>|<year>`. Author plus year. Skew is medium to high. A work with no year or no authors gets no W3 key and counts `NO_W3_KEY`. Fallback L1 is `W3T|<family>|<year>|<s1>`. Then terminal OVERSIZE.
- `WX|doi|<value>`. Taken from cross-source J04 groups, the same way as RX.
- Venue: not emitted. Venue IDs are scoped by source, `scv1:H(source, normalizedName)` (StableIds.scala:21-22), and OpenAlex `venueId` is None (JOBS.md:465), so no cross-source venue key can exist today.
- Year alone: never a key, because the skew is extreme. Year is used only as a refinement level and as a feature.

1.4 Oversize policy (README 2245)
1. A block is oversize when its total member count exceeds `matching.blockingMaxBlockSize`.
2. The members of an oversize key alone are re-keyed to the next level of that family. A record lands at exactly one level per family.
3. A terminal oversize block emits no pairs and is never truncated or sampled. It emits a block record with its member count and a pointer, and counts `OVERSIZE_BLOCK`. Its members keep their candidates from other families.
4. A record that ends with no candidate counts as `RECORDS_WITHOUT_CANDIDATE`, split by reason, so the loss of coverage stays visible to Phase 5.
5. The L2 coauthor fan-out needs a bound, `blockingMaxContextKeysPerMention`, with no default. If a mention would exceed it, the mention emits no R1C keys and counts the overflow. Where that bound lives follows D4 (domain-engineer). It is not a new threshold.
6. Per-mention cap. When a mention's distinct candidates exceed `blockingMaxCandidatesPerMention`, the mention is reported as `CANDIDATE_OVERFLOW`. Every pair that touches it is withheld, with an overflow record giving the count, and no pair is chosen by rank. Choosing the top k would be scoring, which is Phase 5 work. The other option is to fail the run as BOUND_EXCEEDED. I recommend the overflow record.

2. Candidate pair scope (Q2)
- Kinds: mention-mention and work-work only. There is no mention-researcher pair, because no researchers exist, and no pair mixes kinds.
- Sources: cross-source only in 4E, one DBLP member and one OpenAlex member. This matches goal 5, "cross-dataset entity-link candidates" (README 154). Within-source pairs grow quadratically with common names. They are not enumerated, only counted arithmetically per block as `WITHIN_SOURCE_PAIRS_NOT_EMITTED`. A block whose members all come from one source counts `SINGLE_SOURCE_BLOCKS`.
- Exclusions:
  - a self-pair;
  - two mentions of one work, who are coauthors (cross-source scope already makes this impossible, but it stays an explicit rule);
  - records from J01 or J02 `conflicts` or `rejects`, which are never published.
- Pair order: `PairOrder.canonicalizeIds`, as CoauthorPairCandidate does (SourceRecords.scala:756-760, 803). Asymmetric features follow the ID order.
- Deduplication: one candidate per (kind, idA, idB). It lists every (family, level, key) that produced it, sorted.

3. Phase 4 feature set, `candidate-features-v1` (Q3)
Rules:
- Only integers, booleans or null. No doubles, so all output is exact and identical across variants.
- Phase 5 computes any ratio from the inter and union counts.
- The feature set is closed per kind. Every candidate carries every key, and an absent value is null.
- Missing-value rule: a feature is null when either side lacks an input it needs. Null never means 0 or false.
- Features are pair-local: they read the two records, a mention's own work, and J04 output. The exceptions are the record fields `minBlockSize` and `blockingKeys`, which depend on the input set. They are recorded as such and are useful for common-name cases (README 1197).

Mention-mention features:
- `name.foldedEqual` (bool): the two `normalizedName` values are equal.
- `name.familyEqual` (bool): the two `family` values are equal.
- `name.familyEditDistance` (int): Levenshtein distance over code points. Null if either family is longer than 128 code points, a policy constant.
- `name.initialsCompatible` (bool): one initials sequence is a prefix of the other. Null if either side has no given token.
- `name.firstGivenEqual` (bool): null if either `g1` is a single letter or absent.
- `name.tokenInter`, `name.tokenUnion` (int): over the distinct name tokens.
- `position.a`, `position.b`, `teamSize.a`, `teamSize.b` (int): author order.
- `coauthor.keyInter`, `coauthor.keyUnion` (int): over the `family|i1` keys of the coauthors. Null if either side has no coauthors.
- `work.titleTokenInter`, `work.titleTokenUnion`, `work.yearDistance` (int): about the mentions' own works.
- `work.exactIdShared` (bool): the two works are in one cross-source J04 group. Null if either work has no work-namespace observation.
- `exactId.orcidShared`, `exactId.orcidDisjoint` (bool): null unless both sides have ORCID observations.
- `exactId.conflictsA`, `exactId.conflictsB` (int): J04 conflicts on each subject.
- `affiliation.institutionInter` (int): always null in 4E (A2).

Work-work features:
- `title.foldedEqual`, `title.tokensEqual` (bool).
- `title.tokenInter`, `title.tokenUnion`, `title.tokenCountA`, `title.tokenCountB` (int). There is no title edit distance, because its cost grows with the product of title lengths.
- `year.distance` (int).
- `authors.countA`, `authors.countB`, `authors.keyInter`, `authors.keyUnion`, `authors.samePositionFamilyEqualCount` (int).
- `authors.firstFamilyEqual` (bool): null if either work has zero authors.
- `exactId.doiShared`, `exactId.doiDisjoint` (bool): null unless both sides have DOI observations.
- `exactId.conflictsA`, `exactId.conflictsB` (int).
- `venue.equal` (bool): always null in 4E.

Needed but not available today:
- affiliation on DBLP;
- cross-source venue;
- citation neighborhood (no citation data);
- arXiv and S2 IDs (JOBS.md:817);
- openalex-author on the DBLP side;
- the homonym suffix;
- sparse DBLP ORCIDs (G2).

Two features are Phase 5 policy, not Phase 4 features: "source reliability" (README 1218) is a prior, and record-type compatibility uses vocabularies that differ by source.

4. How J04 groups and conflicts enter (Q4)
- As extra blocks: RX and WX from cross-source `G` groups only. These are "exact-path" candidates, so Phase 5 can report metrics by match path (README 1232).
- As features: shared or disjoint per namespace, and conflict counts per side.
- Never as exclusions:
  - A record in an agreement group still enters name and title blocking. The group is not a decision (JOBS.md:650), and Phase 5 needs the competing candidates, for example one DOI on three records.
  - A conflict removes nothing.
- "Unmatched records" (README 2227) therefore means every published record, because nothing is matched before Phase 5.
- Within-source groups and conflicts produce no pairs. They stay structural signals, as 30-human-gate.md §2 confirms.
- Where it stops: no outcome or "exact match" label, no suppression of other candidates for a record that agrees on an identifier, no transitive clustering of group members, and no winner when values disagree. `doiDisjoint` and `orcidDisjoint` are inputs to Phase 5 conflict detection (README 1221). They are not conflict outcomes.
- This answers the consult that JOBS.md:731 requires for Phase 4 consumption. A separate consult is still needed before Phase 5 uses these records.

5. D1: where blocking and feature logic lives (Q5)

Recommendation (Option A):
- The pure blocking-key and feature functions, and the C1 contract, live in `modules/core` as shared source for both variants. domain-engineer writes them.
- entity-resolution-engineer specifies the policy in `modules/entity-resolution/policy/` (for example `blocking-key-v1.md` and `candidate-features-v1.md`), with vectors that test-engineer reproduces independently.
- hadoop-engineer owns J05 and J06: routing, the count pass, enforcing bounds, oversize mechanics, counters and publication. It changes no key or feature meaning.
- Phase 5 entity resolution depends on `core` (allowed by the CLAUDE.md module table) and reuses the same functions, so there is one implementation and no drift.
- Dependencies stay as they are: hadoop → core and entityResolution → core. This follows the existing pattern: ExactIdentifierRules and normalization live in core and Hadoop consumes them (ExactIdentifiers.scala:97-124; JOBS.md:691).

Alternative (Option D): a new module, for example `modules/match-policy`, owned by entity-resolution-engineer, depending only on `core`, with `hadoop` and `entityResolution` depending on it.
- Gain: entity-resolution-engineer writes its own policy code.
- Cost:
  - a CLAUDE.md module-table change;
  - a new sbt project from build-engineer;
  - an exception to "Batch modules exchange data only through versioned modules/core contracts... never through direct code dependencies";
  - a role-file change, because the role file allows only `modules/entity-resolution/**`.

Options I rejected:
- hadoop depending on entityResolution: forbidden.
- hadoop-engineer implementing the policy inside `modules/hadoop`: this gives two implementations, Phase 5 would re-derive the features, and drift risk follows.

Consequences of Option A:
- The code author (domain) and the policy author (entity resolution) are different agents, so changes need a consult review.
- Blocking code must also compile for Scala 2.12, even though Spark does not use it.
- No build change is needed.
- docs/agents.md:18 is unchanged, because the course matrix is transcribed verbatim. Only a path refinement is added.

Exact proposed decision text:
"D1 (4E): Blocking-key and Phase 4 candidate-feature functions, and the MatchCandidate contract, live in `modules/core` and are written by `domain-engineer`, shared by `core` and `core212`. `entity-resolution-engineer` owns their policy: key families, key text, fallback order, feature names and definitions, missing-value rules, and the labels `blocking-key-v<n>` and `candidate-features-v<n>`. It records that policy under `modules/entity-resolution/policy/**`. `hadoop-engineer` owns J05 and J06, bound enforcement and oversize handling, and changes no key or feature semantics. Thresholds, scores and match decisions remain in `modules/entity-resolution`. Hadoop does not depend on entityResolution."

Constitutional diff (owner: factory-engineer; needs human ratification). Add to the "Path refinements" list in docs/agents.md:
"- Blocking-key and candidate-feature code consumed by `hadoop` lives in `modules/core/**` and belongs to `domain-engineer`. Its policy specification belongs to `entity-resolution-engineer` under `modules/entity-resolution/policy/**`. A change to key or feature behavior, or to its version label, needs an `entity-resolution-engineer` consult review before `code-reviewer`. `hadoop-engineer` owns the blocking jobs and their bounds, not their key or feature semantics."
No CLAUDE.md, role-file or build change is needed under Option A.

6. Dependencies on the other owners
- domain-engineer:
  - the C1 record, with typed int, bool or null features. MatchDecision's `Map[String, Double]` (GraphRecords.scala:604) cannot represent null, so do not reuse it.
  - a candidate ID without the RunId, so gold labels attach across runs. I suggest keying the gold set by (kind, idA, idB).
  - a provenance policy label that pins both policies.
  - the reworded field text in R3.
  - the home of the context-key bound (D4).
- hadoop-engineer:
  - the count-then-route pass that applies 1.4;
  - deduplication across families;
  - overflow records;
  - the upstream equality check of A4;
  - counters within the 64-counter limit;
  - the J04 gate through `openIdentifier`.
- test-engineer: an independent expected-value script for the token rule, keys and features. Synthetic cases:
  - common-name oversize through all levels;
  - inverted names, apostrophes, diacritics and digit suffixes;
  - missing year;
  - generic titles;
  - oversize J04 groups;
  - disjoint DOIs and ORCIDs.
  The tracked samples (10 DBLP records, 5 OpenAlex records) show logic only. They show no skew, scale or linkage quality, and their DOI agreements exist by construction (27 §3).

Relevant files:
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/TextNormalization.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/SourceRecords.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/GraphRecords.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ExactIdentifiers.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/StableIds.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/config/ConfigFields.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/config/ConfigComponents.scala
- /home/namkhanh/ScholarChain/modules/hadoop/JOBS.md
- /home/namkhanh/ScholarChain/docs/agents.md
````
