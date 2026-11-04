# 4E design review: code-reviewer (verbatim report) (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: Read-only design review of docs/agent-runs/phase-04/next-slice-4e/06-proposed-design.md (Phase 4E, J05/J06). Build variants: shared `modules/core` (`core` Scala 3 and `core212` Scala 2.12), and `modules/hadoop` (Scala 3 against `core`).
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used only Read, Grep and Glob. I read nothing under datasets/cache/**. Under datasets/samples I only counted author tags.
TEST RESULTS: none run
VALIDATION RESULTS: I checked each finding against the cited file:line. Verified as claimed: the PairOrder.problem semantics (Utf8Order.scala:132-139), selecting a single field by path (ConfigComponents.scala:88-89, :425), loadComponentFile with an injected env (ConfigLoader.scala:227-240), the defaults conformance check (ConfigLoader.scala:494-504, plus ConfigDefaultsSpec banning "matching."), cross-field checks that read only selected values (ConfigLoader.scala:594-618), the PublicationGate.open branch pattern (PublicationGate.scala:529-535), the 64-counter budget (JOBS.md:735), IdentifierBounds.design (IdentifierPipeline.scala:71-84), and that no module outside core references HadoopConfig or MatchingConfig. The sample counts are 25 DBLP author lines and 19 OpenAlex authorships, so the maxima 475 and 50 are correct upper bounds. Constraint compliance holds: nothing is recorded as approved, G1 and G2 stay open, and there is no ChatGPT or external-review content.
ASSUMPTIONS: The JDK and Python Unicode semantics in finding 14 come from my own knowledge of the platforms. I did not verify them in this repository.
RISKS: Findings 1-3 make the design unimplementable or unverifiable as written.
MANUAL ACTION REQUIRED: none from me. The orchestrator routes the fixes.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The orchestrator revises 06 and routes the ER policy items (finding 10) to entity-resolution-engineer. Then code-reviewer re-reviews.

VERDICT: REQUEST_CHANGES

FINDINGS

1. HIGH. §4.4 J05s (06:214-216), §4.3 RW row (06:198), §4.7.
Evidence: J05s is described as "a reduce-side join keyed by subjectId". A work's DOI or openalex-work observation has subjectId = workId (JOBS.md:692-694). So a join keyed by mentionId never sees the work's values, and the RW keys and the mention feature `work.exactIdShared` cannot be built. Oversize J04 conflicts list no members (JOBS.md:724). For K and M conflicts the scope is (namespace, value, sourceType, snapshot[, recordId]) with subjectId empty (JOBS.md:720-721; ExactIdentifiers.scala:1186-1188). A subjectId-keyed join cannot reach the subjects those conflicts touch. The stated match rule, "(namespace, value)", also ignores sourceType and snapshot, although every conflict lies within one (sourceType, snapshot) (JOBS.md:726). Subjects of the other source would therefore be marked INDETERMINATE wrongly.
Fix: Split J05s into two stages.
- Stage 1 keys by the conflict scope tuple of each kind, so oversize K and M conflicts resolve to subjectIds. S conflicts already name their subject.
- Stage 2 keys by workId, which carries the work's observations onto its inline mentions.
- Define INDETERMINATE for each conflict kind with the full scope.
- Add an adversarial case per kind.

2. HIGH. §5 steps 2-3 (06:401-402), §2 D4 consequences.
Evidence: Adding a required field under `matching` and three Hadoop paths breaks test-engineer files beyond ConfigFixtures:
- ConfigFixtures.scala:91-101 (`hadoopOnly` no longer loads for Hadoop), :106-145 (requiredPaths) and :166 (componentSections).
- ConfigComponentContractSpec.scala:149-171 (the exact Hadoop flatten list), :173-187 ("exactly its four missing values") and :189-203 (env-only load).
- ConfigContractSpec.scala:92, :190, :207-208 (hard-coded 38 required and 46 fields).
- Every okOf(Component.Hadoop, hadoopOnly) in ConfigEnvironmentContractSpec.scala.
At step 2, domain-engineer's gate (`sbt check`) therefore fails until step 3 lands.
Fix: List every affected tests/contracts file. Make the config part of step 3 a paired work order delivered before step 2's gate, with one `sbt check` after both. The domain owner must not edit tests/**.

3. HIGH. §4.2 block (06:113-114), X3 and X7 (06:50, 54).
Evidence: An oversize block's pointer is `coverage-by-block:<blockId>`, and its digest "covers every subject that produces the key". Coverage has one line per (subject, family), and that line cites the block where the subject finally landed. The members of an OVERSIZE_REKEYED L0 block (later routed at L1) never cite it. The R1C producers that were routed at R1F (the X3 conservative count) cite no R1C block. So the pointer resolves to a proper subset of the set the digest covers, and neither keySize nor memberDigest can be checked. That breaks the CLAUDE.md provenance rule and X7's claim.
Fix: Give each coverage line a bounded trail of every key it produced at every level, as (level, blockId, oversize?). `coverage-by-block` then resolves to exactly the producer set. Add a gate test that recomputes the digest from coverage.

4. MEDIUM. §4.2 coverage (06:118-126), X4 (06:51), §4.10 (06:378).
Evidence: `outcome` and `level` are single values. A mention whose R1C keys are routed independently can have some keys ROUTED and others OVERSIZE_LAST_LEVEL, which the record cannot express. Routed singletons "are counted, not emitted" (06:115), so a ROUTED blockId may name an unpublished block. The invariant "Σ members of expanded blocks = routed-block memberships" mixes (subject, family) counts with (subject, block) counts and ignores singletons. The X3 coverage loss (an R1C key that is oversize only because of unrouted producers) is also missing from §7.
Fix: Give each blockId its own outcome, add a SINGLETON outcome or mark unpublished blocks, define the invariant on memberships including singletons, and add the missing risk.

5. MEDIUM. §4.10 invariants and counters (06:373-380).
Evidence: "For each family, subjects = ROUTED + UNBLOCKED" needs counts per (family, outcome), but the counters are `UNBLOCKED_<OUTCOME>` only. No job can compute `RECORDS_WITHOUT_CANDIDATE` per reason: J06b is map-only over candidates, and `fanout` lists only subjects that have partners.
Fix: Compute these from a driver scan of `coverage` joined with `fanout`, or add a small job, and name which one.

6. MEDIUM. §4.4 J06a reducer (06:237) against X12 (06:59).
Evidence: More than families × `maxKeysPerSubject` fragments for one pair is INTEGRITY. But X12 exempts R1C from `maxKeysPerSubject`, and R1C keys reach `blockingMaxContextKeysPerMention`, which can be 10,000. Two mentions that share many coauthor families can legitimately exceed 3 × 64 fragments, and the run would be FAILED.
Fix: Derive the bound from the per-family maxima, including the context cap, or apply `maxKeysPerSubject` to R1C as well, and state which.

7. MEDIUM. §4.9 run parameters (06:341, 343, 345).
Evidence:
- 100,000 oversize keys × 4,096 B is about 391 MiB, not "about 64 MiB". That is mapper heap in J05b.
- 5,000,000 pairs × 1 KiB is about 4.8 GiB, not 256 MiB.
- With `maxCandidateLineBytes` = 16 KiB, the projected-bytes check refuses above roughly 16k pairs, so `maxPairsTotal` never binds.
- The projection also leaves out J06b's second copy (`candidates-staged` plus `candidates`) and the fragments, which carry both sides.
Fix: Correct the values, or add `maxSideInputBytes`, and include every output copy in the projection.

8. MEDIUM. §4.2 vocabulary rule (06:162) against §4.7 (06:288).
Evidence: The ban on names containing "same" rejects ER's feature `authors.samePositionFamilyEqualCount` (03:113), which §4.7 adopts.
Fix: ER renames the feature, or the ban is narrowed.

9. MEDIUM. §4.10 counters, §4.4 (06:212).
Evidence: README 1161 requires counters for input, accepted, rejected, duplicate, conflict, missing key and schema failure. §4.10 drops INPUT, ACCEPTED, REJECTED, CONFLICT, MISSING_KEY and SCHEMA_FAILURE, all of which 05 §5 had. README 1165 requires intermediate compression, and §4.4 states only "uncompressed JSONL", without the accepted map-output DefaultCodec (JOBS.md:685).
Fix: Restore the README 1161 counters for each job, and state map-output compression.

10. MEDIUM. §3 X2, X3, X4, X6, X9 (06:49-56), D1 text (06:39), §5 step 1.
Evidence: Under D1, ER owns the key text, families, missing-value rules and statuses. The orchestrator nonetheless resolved, as "routine":
- the RW key layout (X6);
- RX/WX built from J03 values instead of ER's J04 G groups (03:55, 64, 104, 131);
- new statuses (X2);
- oversize counting (X3).
The D1 text then cites 03 §4 as satisfying JOBS.md:731, although 03 §4 describes the superseded design.
Fix: Have ER adopt or reject each X-item explicitly in step 1, or in a short re-consult before the human rules on D1. Cite that record, not 03 §4, in the D1 text.

11. MEDIUM. §2 D4 text (06:41), R-9 (06:508), §4.11.
Evidence: The new field sits in `matching`, so Application and EntityResolution also require it. MatchingConfig (ConfigModel.scala:77-85, a public `final case class`) changes shape, and a new env var and a ConfigBounds constant are needed. D4 and R-9 mention only HadoopConfig.
Fix: State all of these consequences in the D4 text and in R-9.

12. MEDIUM. X9 (06:56), §4.6.
Evidence: The claim that RX/WX "match J04 cross-source groups by construction" fails in three cases:
- a key above `blockingMaxBlockSize` but within `maxGroupObservations` = 1024 (JOBS.md:771) has no pairs, though J04 lists the group;
- TOO_MANY_KEYS or KEY_TOO_LONG drops the key, while J04 keeps it;
- the membership units differ (observations against subjects).
Fix: Restate the claim as "same subject sets when neither side is oversize and no key outcome drops the value". The claim must not be used to justify removing `exactGroupIds` without that qualifier.

13. MEDIUM. §1 out of scope, P1 (06:20, 33).
Evidence: README 1141 and 2228 name venue and affiliation (and source) as blocking inputs, and the design emits neither. The reason is real (03:57, 65), but the deviation never appears as a requirement gap in §7 or in P1's consequences, so the human does not see it.
Fix: Record it as a partial requirement gap, as JOBS.md:817 does for step 3, and add it to P1's consequences.

14. LOW. §6.1 (06:413), §6.2.
Evidence (not verified in the repository; from platform semantics): Python `str.isdigit()` accepts category No (for example "²"), while Java `Character.isDigit` accepts Nd only. Python's unicodedata version can also differ from the JDK's.
Fix: Have the script use `unicodedata.category`, pin the Unicode version, and add vectors for ², Ⅳ and U+0660.

15. LOW. §4.7 (06:289) against X2.
Evidence: "Always MISSING_BOTH" for affiliation and venue misstates the status when one side has data (OpenAlex affiliations; DBLP venue).
Fix: Use NOT_APPLICABLE.

16. LOW. §1 (06:8), D1 text.
Evidence: `candidate-overflow-v1` is defined in §4.2 but missing from the C1 scope list. The D1 text names only "the MatchCandidate contract".
Fix: List all four contracts.

17. LOW. §4.9 deadline (06:346).
Evidence: The 4D deadline is 180 s per job (JOBS.md:774), so "longer because five jobs" does not follow.
Fix: Justify the value per job.

18. LOW. §6.2 bounds, "defaults file defining a blocking field".
Evidence: This is testable only through private[config] `loadTextWithDefaults` (ConfigLoader.scala:262), which test-engineer cannot reach through the public API.
Fix: Assign this case to domain-engineer's core tests.

19. LOW. §6.2 and §6.5.
Evidence:
- Adversarial cases are missing for: mixed R1C outcomes, oversize K/M/S conflicts by scope, RW over work observations, an identifier run with one upstream (allowed, JOBS.md:783), a pair in more than 192 R1C blocks, and a block that names a singleton.
- Run (b) leaves the cap value open.
- It is unclear whether the expected-value script reads the raw samples or the committed J01/J02/J03/J04 outputs.
Fix: Add the cases, fix the cap value, and state that the script reads the committed upstream outputs.

Relevant files:
/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/next-slice-4e/06-proposed-design.md
/home/namkhanh/ScholarChain/modules/hadoop/JOBS.md
/home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/config/ConfigComponents.scala
/home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/config/ConfigModel.scala
/home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/config/ConfigLoader.scala
/home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ExactIdentifiers.scala
/home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/ConfigFixtures.scala
/home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/ConfigComponentContractSpec.scala
/home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/ConfigContractSpec.scala
````
