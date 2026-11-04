# 4E re-consultation: domain-engineer (verbatim report) (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
STATUS: COMPLETE
OWNER: domain-engineer
WORK ORDER: 4E re-consultation, docs/agent-runs/phase-04/next-slice-4e/08-reconsult-order.txt, "domain-engineer" section: A1, A2, A3 and A5 as record shapes; A6; A12; and where the side and attachment formats live. Build variants: shared `modules/core` source for `core` (Scala 3) and `core212` (Scala 2.12). Every proposal uses only constructs both variants compile: sealed abstract classes, case objects and pattern-match tables (ExactIdentifiers.scala:23-26).
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used Read only, because Grep and Glob are not in my tool set.
TEST RESULTS: none run
VALIDATION RESULTS: none run. Every claim cites file:line.
ASSUMPTIONS:
- The key layouts are those in 06 §4.3, specifically lines 196-202.
- No deployed scholarchain-config-v1 profile exists outside the repository, because Phase 12 and later have not started.
RISKS:
- A2 publishes a singleton block for nearly every subject in every family. That is roughly subjects × families lines, and hadoop-engineer's size projection must count them.
- A12 is a break in the inputs v1 accepts: every complete v1 file now needs the third field.
- I could not search, so core specs beyond the ones listed below may hard-code field counts. The implementation grep is listed under A12, step 7.
MANUAL ACTION REQUIRED: none
BLOCKED-ON OWNER: none. Two items depend on other owners:
- entity-resolution-engineer: the R1F layout, in the AMEND to A1.
- test-engineer: the paired config work order in A12.
BLOCKED-ON EVIDENCE: n/a
NEXT GATE: The orchestrator revises 06, then code-reviewer re-reviews it.

DESIGN

A1. Block shape under level-by-level blocking: AMEND

Level-by-level blocking makes `keySize` and `memberCount` the same number. So:
- Drop `keySize`.
- `memberCount: Long` becomes required and at least 1. It is the number of subjects routed to the key.
- `oversize == memberCount > maxBlockSize`.

Validation, all inside the record:
- **The disposition is a function of the fields:**
  - `SINGLETON` exactly when `memberCount == 1`.
  - `EXPANDED` exactly when `2 <= memberCount <= maxBlockSize`.
  - `OVERSIZE_REKEYED` exactly when the block is oversize and `level` is below `BlockingPolicy.lastLevel(family)`.
  - `OVERSIZE_UNEXPANDED` exactly when the block is oversize at the last level. RX, RW and WX have only L0, so they can only end UNEXPANDED.
- **Not oversize:** `members` is complete, strictly ascending by `subjectId`, and `memberDigest` is recomputed from it. `provenance.sources` is the sorted distinct member sources. This copies the C5 rules (ExactIdentifiers.scala:1046-1092).
- **Oversize:** `members` and `provenance.sources` are empty, and `sourcesPointer = coverage-by-block:<blockId>`. The digest is streamed with the C5 Builder pattern (ExactIdentifiers.scala:284-358), tag `scholarchain.candidate-block-members`, over exactly `memberCount` subject IDs.
- **`sourceCounts`:** sorted by source-type wire value, each count at least 1, summing to `memberCount`. When the block is inline, the counts must equal the counts of its members.

`rootBlockId`:
- It is present exactly when `level >= 1`.
- It can only be checked if a level-i key text determines its level-0 key. Most of the 06 §4.3 layouts already do: R1C, W1Y, W1YA, W2A, W2AY and W3T all embed the root's fields.
- `R1F|family|g1-or-_` does not. The keys `R1|smith|j` and `R1|smith|k` both refine to `R1F|smith|_`. That merges subjects from two roots into one block and gives it two roots.
- Recommended fix (ER owns the layout): R1F becomes `R1F|family|i1|g1-or-_`, and the policy adds a pure `BlockingPolicy.rootKeyText(family, level, keyText)`. Validation then recomputes `rootBlockId = cbk1(policy, kind, family, 0, rootKeyText)`.
- With that fix, the cbk1 formula is unchanged: `cbk1:H(blockingPolicyVersion, subjectKind, family, level, keyText)`.
- If ER declines, add `rootKeyText` as a record field and as a cbk1 preimage input, with an empty string at L0. That changes the formula.

A2. Every block published, singletons included: ADOPT

The four dispositions above cover it. A coverage `blockId` therefore always resolves. A `MatchCandidate.blockIds` entry must resolve to an EXPANDED block that lists both sides. That is a gate check, because it spans records.

A3. `candidate-coverage-v1`: AMEND

Membership lines (outcome EXPANDED, SINGLETON, OVERSIZE_REKEYED or OVERSIZE_UNEXPANDED):
- `blockId` is required.
- The gate checks that the outcome equals the block's disposition.
- Each line is unique on (subjectId, family, level, blockId).

A routed subject has one membership line at every level it reached. For example, an L0 OVERSIZE_REKEYED line and then an L1 line. So `coverage-by-block:<id>` resolves to exactly the set the digest covers, which closes finding 3. A core spec recomputes the digest from the coverage lines.

No-block lines (outcome NO_KEY, NO_FALLBACK_KEY, CONTEXT_KEY_OVERFLOW, TOO_MANY_KEYS or KEY_TOO_LONG):
- `blockId` is null.
- At a multi-key level, two R1C keys can both be too long. That gives two lines with the same natural key, which then collide.
- Replacement: one line per (subjectId, family, level, outcome), with a new field `keyCount: Long`:
  - KEY_TOO_LONG: the number of keys dropped, at least 1.
  - TOO_MANY_KEYS and CONTEXT_KEY_OVERFLOW: the number of keys produced, which is above the bound.
  - NO_KEY and NO_FALLBACK_KEY: 0.
  - Membership lines: `keyCount` must be null.

Every line:
- Provenance holds exactly the subject's SourceRef, with `policyVersion = blocking-key-v1` and null model and prompt versions (the C5 rule, ExactIdentifiers.scala:183-203).
- `subjectId` is bound to `source` with `SourceAssertionRules.subjectProblem` (ExactIdentifiers.scala:628-630).
- No ID is needed, because the natural key is enough.

A5. Exact groups: ADOPT, with two record rules

1. `CandidateBlock` gains `exactGroupId: Option[ExactGroupId]`.
   - It is allowed only for identifier families. The policy table names RX, RW and WX.
   - It is not required even then. A key held by one subject has no group (JOBS.md:719). Two mentions of one work in an RW block share a single work subject, so no group exists either.
   - The gate checks its presence against the J05i attachment.
2. `MatchCandidate.exactGroupIds` is strictly ascending and may be empty.
   - It comes from the two sides' attached observations, not from the blocks. So a pair blocked through R1 still reports a shared ORCID group whose RX block was oversize.
   - `blockIds.nonEmpty` is restored, which reverts X10.

A6. Feature statuses: ADOPT, with one rule added

The closed set is PRESENT, MISSING_LEFT, MISSING_RIGHT, MISSING_BOTH and NOT_APPLICABLE. A value is present exactly when the status is PRESENT. Adding a status needs a new schema version.

The added rule: each catalog entry of `candidate-features-v1` lists the statuses it allows, and validation rejects any other. Affiliation and venue allow only NOT_APPLICABLE. Without this, NOT_APPLICABLE could hide a gap without anyone seeing it.

A12. Configuration changes: ADOPT, with the exact core changes

Keep `scholarchain-config-v1`, and record the break: a complete v1 file without the new field no longer loads. Bumping to v2 would also need a new defaults resource and a `ConfigVersions` entry, and nothing deployed needs that.

1. **ConfigFields.scala.**
   - Insert after line 507, in schema order:
     ```
     required("matching.blockingMaxContextKeysPerMention", "integer 1.." + ConfigBounds.MaxContextKeysPerMention,
     p("MATCHING_BLOCKING_MAX_CONTEXT_KEYS_PER_MENTION"),
     "Most coauthor-context blocking keys one author mention may produce. A mention above it gets none of them, as an explicit, reported outcome.",
     ranged(1, ConfigBounds.MaxContextKeysPerMention), intText, _.matching.blockingMaxContextKeysPerMention)
     ```
   - Add it to `ConfigFields.all`.
   - At line 503, the description becomes: "Most candidates one author mention may take part in. A mention above it is an explicit, reported outcome; candidates are never dropped to fit."
2. **ConfigBounds** (the object used at ConfigFields.scala:492): add `MaxContextKeysPerMention = 10000`.
3. **ConfigModel.scala:77-85.**
   - `MatchingConfig` gains `blockingMaxContextKeysPerMention: Int` as its last field. This is a source break for positional construction.
   - New: `final case class BlockingBounds(maxBlockSize: Int, maxCandidatesPerMention: Int, maxContextKeysPerMention: Int)`.
4. **ConfigComponents.scala.**
   - The `matching(r)` builder (lines 330-339) reads the new field.
   - `Component.Hadoop` sections (lines 398-405) gain the three paths.
   - `HadoopConfig` and its `make` (lines 108-124) gain `blocking: BlockingBounds`.
   - The Scaladoc table row at line 58 is updated to match.
5. **config/README.md.**
   - Hadoop row at line 80.
   - New field row after line 151. ConfigDefaultsSpec.scala:238-239 requires the README rows in schema order.
6. **complete-v1.example.conf:53-61:** add the field.
7. **Core specs.**
   - ConfigTestSupport.scala:55-102 (`envSamples`): add a sample. ConfigDefaultsSpec.scala:182 requires one per path.
   - ConfigComponentSpec.scala:
     - lines 69-79 (`matchingSection`);
     - lines 81-84 (`hadoopText` gains a `matching` block with the three fields);
     - lines 198-209 (Hadoop sections and fieldPaths);
     - line 210 (46 becomes 47);
     - lines 268-274 (assert `h.blocking`).
   - ConfigDefaultsSpec.scala:110-121: add the three blocking lines to `forbidden`. This is the defaults-file case, tested through `loadTextWithDefaults` (lines 104-105).
   - Before the gate, grep `modules/core/src/test` for `46`, `38`, `MatchingConfig(`, `HadoopConfig`, `Component.Hadoop` and `blockingMaxCandidatesPerMention`. I could not run that search.
   - The environment table and the reference are derived from `ConfigFields.all` (ConfigFields.scala:7-10), so they need no edit.
   - Domain goldens are untouched, so P2 holds.
8. **test-engineer (paired order, landed before the single `sbt check`):**
   - ConfigFixtures.scala:57-65 (`complete`), :91-101 (`hadoopOnly`), :103-145 (39 required of 47; update the comment), :166 (`componentSections`);
   - ConfigComponentContractSpec, ConfigContractSpec and ConfigEnvironmentContractSpec, as listed in 07 finding 2.

Where `candidate-side-v1` and the J05i attachment line live

- **`candidate-side-v1`: a core codec.**
  - Its fields are exactly what `BlockingPolicy` and `CandidateFeatures.compute` consume. So it must be built next to them, in both variants, and test-engineer's independent vectors must be able to target it.
  - It carries `schemaVersion` and provenance (the subject's SourceRef, the blocking label, `featureSetVersion`).
  - `CandidateFeatures.binding` pins its schema version, so changing a field forces a new feature label.
  - It is registered in `CandidateContracts` and documented as internal: never a consumer output.
- **J05i attachment line: a hadoop-local format.**
  - Call it `identifier-attachment-v1`, owned by hadoop-engineer, following the precedent of `identifier-reject-v1` (JOBS.md:701).
  - It is job plumbing with no policy content, and it never leaves the run.
  - The CLAUDE.md core-contract rule is for exchange between modules.
  - Its contents must still be parsed by core: the observation through the `ExactIdentifierObservation` codec, and the IDs through `ExactGroupId.parse` and `ExactConflictId.parse`.
````
