# code-reviewer design report 02, 4C-DESIGN-REVIEW-2, REQUEST_CHANGES (N1) (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
VERDICT: REQUEST_CHANGES

08 resolves H1, M1, M2, M4, M5 (a) to (g) and L1 to L6. M3 is resolved for the Hadoop side, but checking it turned up one new contract-level defect (N1, below). N1 must be ruled on now, because domain-engineer is already implementing 08 §1. All other new items are LOW and can be pinned in place without a repair cycle.

Basis: I read 08 in full and compared it with 03, 04, 05 and 07. I re-checked:
- tests/contracts/src/test/scala/scholarchain/contracts/PublicApiContractSpec.scala (lines 41-104 and 583-596);
- modules/core/src/main/scala/scholarchain/domain/RuntimeRecords.scala (lines 707-733);
- modules/core/src/test/scala/scholarchain/domain/RecordContractSpec.scala (lines 453-460);
- core and contract tests that enumerate values or reflect over methods (grep).
I wrote nothing and ran nothing.

========================================================================
NEW DEFECT
========================================================================

N1. HIGH, CONTRACT-LEVEL (route to domain-engineer now): adding the new records to `DomainContracts` breaks a pinned contract test that test-engineer owns
- **Where:**
  - 08 §1 applies 03 §0-8. 03 §8 (line 280) says "RecordContractSpec.scala (two new Cases; "20 records" becomes 22)".
  - RecordContractSpec.scala:453-460 requires its cases to equal `DomainContracts.schemaVersions` and `DomainContracts.records.size == 20`. So "20 becomes 22" means adding both new records to `DomainContracts` (RuntimeRecords.scala:707-733, documented as "The 20 required records").
- **Failure:** `tests/contracts/.../PublicApiContractSpec.scala` pins this registry and is a pre-existing file owned by test-engineer:
  - line 72: `assertResult(20)(DomainContracts.records.size)`;
  - line 73: schemaVersions must equal the fixed 20-entry golden table;
  - line 74: 20 distinct versions;
  - line 104: the type-name set must equal `requiredNames`.
  It fails as soon as `DomainContracts` holds 22 records.
- **Impact:**
  - (1) Step 1 of 08 §9, domain-engineer's `c1-check` (`sbt check` includes contractTests), fails before test-engineer's step.
  - (2) Fixing it means editing PublicApiContractSpec.scala. That file is in base.pre.sha256 (line 193) but not in the P1 exception list in 08 §7, so P1 fails.
  - (3) It changes an existing public registry, which goes against the spirit of B2.
- **Required ruling (one of these):**
  - **(A, recommended)** Leave `DomainContracts` and its 20-record tests unchanged. Register and test the two new records separately, for example in SourceAssertionSpec and SourceAssociationSpec. Correct 03 §8: RecordContractSpec is not changed, or gets additive cases outside the 20-record assertion.
  - **(B)** Add them to `DomainContracts`. Then add PublicApiContractSpec.scala, edited by test-engineer only, to the P1 exceptions, and reorder 08 §9 so domain-engineer's gate does not depend on a test-engineer edit.
- **Owner:** orchestrator (ruling); domain-engineer (implementation, already in progress); test-engineer (only under B).

========================================================================
FINDING-BY-FINDING CONFIRMATION
========================================================================

H1. Resolved.
- **Pre-counts and bounds:** maxArrayMembers, maxAssertionsPerWork and maxAssociationsPerWork are pre-counted on the parse tree before any derive. Fan-out is now bounded at about 25k plus 25k records. The render is bounded at maxBundleBytes+1.
- **LOW notes:**
  - (a) Core `WireJson.render` has no limit. The bounded render must be Hadoop-local: render each record with the existing codec and append while tracking the byte count. No core change is needed, and none may be implied.
  - (b) The declared peak should also count the work-v1 record and up to maxAuthorsPerWork mentions.
  - (c) State that a pre-count treats a container of the wrong type as zero members, so the later field visit rejects it as MALFORMED_FIELD.

M1. Resolved (08 §3 lines 113-115).
- I and T records use `sources=[]` with `sourcesPointer=associations-by-toId:<id>`. That is a valid Provenance, and the pointer is a token.
- Works, mentions, assertions and associations carry a single SourceRef, which matches 03 §4.

M2. Resolved. The consolidated table and the closed set of 19 reasons supersede 04 §3 and §7.
- The reasons add up to 19: 6 line-level, 4 pre-count, 7 field-visit, and SCHEMA_FAILURE plus BUNDLE_TOO_LARGE.
- The table is consistent with R2-R4 and R8, and with 03 §1.4 (subject fallbacks) and 03 §2.2 (sourceIndex).
- **LOW notes:**
  - (a) `authorships: []` lost its ZERO_AUTHOR_WORK tally from 04 line 192. The new table tallies it only when the field is missing or null. Pin it for the empty array too.
  - (b) `IDS_OPENALEX_DIFFERS`: compare normalized values, and count it as differing when either side is unnormalized. Otherwise a URL form and a bare form of the same ID would count.
  - (c) `type` is in neither field class. Its core validation failure, `optText`, ends as SCHEMA_FAILURE. State that.

M3. Resolved for the Hadoop side.
- The HadoopTestWiringSpec exception is scoped to list entries only.
- The modules/core exceptions match the files 03 §8 names.
- P3 uses the retained script, the same RunIds and the masks from 04 §6.3. The baseline run-manifest holds no run-root path, so the masks are sufficient.
- It is incomplete for tests/contracts: see N1.

M4. Resolved. The output stays deterministic.
- **Budget:** 7 + 19 + 2 + 11 + 3 + 5 + 6 + 3 = 56 user counters, well under 120. Names are at most 64 characters and come from code constants.
- **Why `F|` stays deterministic:**
  - Each map task sums its tallies and emits `F|<name>` partial counts once, in cleanup.
  - Partial counts are non-negative and summing is associative, so the totals do not depend on split size.
  - StableKeyPartitioner hashes the whole key, so where an `F|` line lands depends only on the name and R.
  - Keys are sorted within a reducer, so each part file is byte-stable for a fixed R (class C2). The sorted concatenation is stable across R (class C3).
  - Exempting `F|` groups from the distinct-value buffer is correct: with maxSplits at 4096, up to 4096 distinct partial values can arrive. Value order does not matter for a sum.
  - Local mode has no speculation, and a failed attempt's map output is discarded, so retries do not double-count.
- **LOW notes:**
  - (a) Pin the emission rule: either only nonzero partial counts, so a line exists exactly when the total is above 0, or always the full catalog. The expected-value script needs one.
  - (b) State that `F|` groups produce no `stats` line.
  - (c) The field tallies include fields visited on lines that were later rejected (08 line 130: "a rejected line emits ... its tallies"). Document that meaning in JOBS.md.
  - (d) The test asserting at most 110 counters with framework counters included may be brittle, since Hadoop's own counters number about 40-50. Asserting on user counters against the limit is the real check. This is not a defect.

M5. Resolved.
- (a) An `ids` key outside the SourcePath grammar is rejected as MALFORMED_FIELD.
- (b) A score that is not a number, is over 64 characters, or falls outside the grammar is rejected as MALFORMED_FIELD. SCORE_MALFORMED is removed.
- (c) Blank is tested before control characters: `"\t"` is blank, and a trailing `\n` is rejected.
- (d) The control-character predicate is set per field class.
- (e) A null member is skipped in institutions and topics, and rejected in authorships, with the reason given.
- (f) One precedence rule.
- (g) The association uses the element path, so sourceIndex is j or k, and None for primary_topic.
- **LOW note:** 08 §3 step 3 says "wrong type, then text (INVALID_TEXT), then the field's own reason". For `"id":"\t"`, that order gives INVALID_TEXT, while the ID-class rule (lines 67-71) plus the table give MISSING_ID. State that the ID-class blank test comes before the INVALID_TEXT check.

L1 to L6. All resolved:
- L1: correction in 08 line 7;
- L2: §1 table rows 28-30;
- L3: 11 namespaces, including OPENALEX_INSTITUTION and OPENALEX_TOPIC;
- L4: TOPIC_SCORE_DROPPED;
- L5: emission only after every check passes;
- L6: openSource rule 8 counts over every listed `rejects/part-*` file, from verified bytes.

Contradictions with 03 and 04 outside explicit overrides: none of substance.
- The precedence clause in 08 line 5 covers the 03 §6 rows (_NOT_STRING, _MALFORMED, _TOO_LONG, SCORE_*), the 04 §7 counter list and the 04 §4 provenance text.
- The one live conflict is 03 §8 against the existing tests/contracts pin (N1).

========================================================================
REQUIRED CHANGE
========================================================================
Rule on N1, option A or B, and tell domain-engineer before it edits `DomainContracts` or `RecordContractSpec`. The LOW notes may be recorded in 08 or JOBS.md without another review cycle.

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4C-DESIGN-REVIEW-2. Read-only confirmation of /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4c/08-frozen-design.md against review 07. Build variants: modules/core is shared source for core (Scala 3) and core212 (Scala 2.12); modules/hadoop is Scala 3 against core.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none (Read and Grep tools only)
TEST RESULTS: none (read-only)
VALIDATION RESULTS:
- I confirmed H1, M1, M2, M4, M5 and L1-L6 as resolved, with LOW notes.
- M3 is resolved for the Hadoop side. N1 is new: HIGH, contract-level.
- N1 evidence: PublicApiContractSpec.scala:70-78 and 104; RecordContractSpec.scala:453-460; RuntimeRecords.scala:707-733; base.pre.sha256:193; 03 line 280.
ASSUMPTIONS: domain-engineer follows 03 §8 ("20 becomes 22") unless told otherwise.
RISKS: RR1 to RR9 as carried in 08 §8. The counter-count test may be brittle (LOW).
MANUAL ACTION REQUIRED: none from the human. The orchestrator must rule on N1 and route it to domain-engineer immediately.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The orchestrator rules on N1. Then domain-engineer runs `c1-check` (`sbt check`, both variants).

Relevant paths:
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4c/08-frozen-design.md
- /home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/PublicApiContractSpec.scala
- /home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/RuntimeRecords.scala
- /home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/RecordContractSpec.scala
````
