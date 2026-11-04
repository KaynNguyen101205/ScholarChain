# code-reviewer design report 01, 4C-DESIGN-REVIEW, REQUEST_CHANGES (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
VERDICT: REQUEST_CHANGES

The design is sound in substance and stays within B1 to B3. Nothing needs the human. Before implementation, the freeze (08) must fix one HIGH and five MEDIUM items:
- an undeclared memory bound;
- two contradictions inside the specification;
- a DBLP proof that conflicts with the planned test-engineer step;
- the Hadoop counter limit;
- several selected fields whose handling is still ambiguous.

I found nothing BLOCKING.

Verification basis: I read 00, 03, 04 and 05, next-slice-4c/03 and 04, and the cited core and hadoop sources (StableIds, Ids, Values, SourceRecords, GraphRecords 405-582, Validation, Wire, WireEnums, OpenAlexAuthorId, Orcid, TextNormalization, PublicationGate, JobSupport, DblpJobs 90-224, PipelineDriver 820-940 and 1170-1231, JOBS.md 255-315). I also read HadoopTestWiringSpec, base.pre.sha256, tools/dblp-regression-runs.sh, raw/dblp-baseline/exits.txt and the baseline run-manifest, the tracked OpenAlex sample and its meta file, and the synthetic fixture. I did not read datasets/cache/**.

========================================================================
DEFECTS
========================================================================

H1. HIGH. Unbounded fan-out in the mapper: no bound on assertions or array members per work
- Where: 04 §2 (bounds table, lines 144-162) and §3. 05 accepts 04 §1-9 as designed. 03 RISKS R4 and §9 (line 296) explicitly ask for "an assertions-per-work bound as a run parameter", and neither 04 nor 05 adds one.
- Failure input: one line under maxRecordBytes (1 MiB), for example `{"id":"W1","title":"t","authorships":[{"raw_author_name":"x","author":{"observed_orcids":["a","a",... about 260,000 times]}}]}`. The same works with institutions[], topics[], raw_affiliation_strings[] or many `ids.<key>` entries.
  - Each 4-byte member becomes one assertion of roughly 550 bytes once rendered (ID, mnt1 subject, path, provenance).
  - maxAuthorsPerWork bounds only `authorships`.
  - maxBundleBytes (4 MiB) is checked only after the whole bundle is rendered.
- Impact:
  - Peak mapper heap is an undeclared function of input, roughly 150 times maxRecordBytes in strings plus the objects behind them.
  - An OutOfMemoryError is fatal, so it is not caught by NonFatal. Before the commit, the result is a harness kill (exit 7/8) instead of a typed record reject. This is the G11 crash class, reached from ordinary input.
- Required: add explicit run parameters, recorded in the manifest, that are checked while traversing and before any derive or render, with a typed record reject such as TOO_MANY_ASSERTIONS. Either:
  - maxAssertionsPerWork and maxAssociationsPerWork; or
  - a per-array member bound for observed_orcids, institutions, topics, raw_affiliation_strings and ids keys.
- Owner: hadoop-engineer (design and implementation); orchestrator (record it in 08).

M1. MEDIUM. Contradiction: provenance of institution and topic records
- Where:
  - 04 §3 "Provenance for every record" (lines 225-230) says sources = [SourceRef(OPENALEX, snapshot, bare W)].
  - 04 §4 (line 271) reuses J01's venue pattern instead: empty sources and sourcesPointer `associations-by-toId:<id>`.
  - J01's own rule: JOBS.md:40.
- Failure input: the real sample. Institution I47720641 or topic T11181 appears under two works.
  - If per-work SourceRef is implemented, the I/T values differ by provenance alone.
  - Every shared entity is then published once per work, and INSTITUTION_VARIANT and TOPIC_VARIANT fire for nearly every group (04 §4 table, lines 252-253).
- Impact: the published `institutions` and `topics` outputs hold one record per (entity, work), and the variant counters lose their meaning.
- Required: 08 pins I/T provenance as `sources=[]` with `sourcesPointer=associations-by-toId:<id>`, and states that `sources=[SourceRef(...)]` applies to works, mentions, assertions and associations only.
- Owner: orchestrator (08); hadoop-engineer.

M2. MEDIUM. 04 §3 and §7 still contain cells that R2, R3, R4 and R8 overrule, and 05 does not supersede them explicitly
- Where: 05 line 12 accepts "04 sections 1 to 9", while R2-R4 and R8 contradict:
  - 04 line 184: ids.openalex bad grammar → INVALID_ANCHOR (R4: keep, normalized None).
  - 04 line 194: author.id bad grammar → INVALID_AUTHOR_ID, and valid → sourceAuthorIds=[bare A] (R4 and R2).
  - 04 line 200: institution id bad grammar → INVALID_INSTITUTION_ID.
  - 04 line 201: ROR "also externalIds" (R3: assertions only).
  - 04 line 204: INVALID_TOPIC_ID and "rank None or 0" (R4 and R8).
  - 04 §7 reasons 14, 16 and 17 (lines 414-417).
- Failure scenario: an implementer, or test-engineer writing the expected-value script, follows the 04 table. A work with `author.id:"fixture-openalex:A1"` is then rejected in one artifact and accepted in another.
- Required: 08 carries one consolidated field table and reject-reason list with the rulings applied.
- Owner: orchestrator.

M3. MEDIUM. The DBLP preservation proof contradicts the planned test-engineer step
- Where:
  - 04 §6 proof 1 (lines 379-380) requires tests/adversarial/hadoop/** byte-identical to base.pre.sha256 (lines 145-169).
  - Proof 2 requires every adversarial suite to "pass unmodified".
  - next-slice-4c/04 STEP 4 (lines 72-73) has test-engineer add J02 adversarial specs and update HadoopTestWiringSpec.
- Failure scenario: HadoopTestWiringSpec.scala lines 64-91 assert that the set of source files in that tree equals a fixed named list.
  - If any new adversarial spec is added, either HadoopTestWiringSpec fails, or it is edited and proof 1 fails at the final integrated check.
  - Neither result shows a DBLP regression, but the proof as written cannot pass.
- Required: scope proof 1 to the end of the hadoop-engineer step, or list HadoopTestWiringSpec.scala (owned by test-engineer) as the one permitted modified file. State that DBLP preservation is shown by the unmodified Dblp*AdversarialSpec files plus the proof-3 byte comparison.
- Owner: orchestrator (proof scope); test-engineer (owns the file).

M4. MEDIUM. Hadoop's counter limit is not accounted for
- Where: 04 §7 (lines 387-399). The pinned Hadoop is 3.4.2 (project/versions.properties:18), and mapreduce.job.counters.max defaults to 120 user counters.
- Failure scenario: the ScholarChainOpenAlex catalog alone holds about 140 counters:
  - FIELD_MISSING, FIELD_NULL and FIELD_BLANK over about 30 fields (about 75);
  - REJECT_<reason> (about 17 to 19);
  - ASSERTIONS_* (11);
  - associations (3), DOI outcomes (5), miscellaneous (about 15), reducer counters (9).
  - ScholarChainIngest adds 7. J01 uses only 33 (DblpCounters.scala).
  - Once one job touches more than 120 distinct user counters, Hadoop throws LimitExceededException and the task fails. This is likely in adversarial suites and over any large real input.
  - No module sets counters.max today (grep: none).
- Required: 08 pins the catalog size and keeps it within the limit (fold the per-field counters, or move per-field tallies into the stats output), or sets the job-level limit explicitly and proves it with a test. 08 also pins counter-name length at 64 or less.
- Owner: hadoop-engineer.

M5. MEDIUM. Selected-field handling still ambiguous after R4-R7 (item 3 of the order)
- (a) Unknown `ids.<key>` against the SourcePath grammar.
  - R1 (05:31) keeps the key in sourcePath, but the grammar (03 §4, lines 194-200) only allows `[A-Za-z_][A-Za-z0-9_-]{0,63}`.
  - Failure input: `"ids":{"arxiv.id":"x"}`, a key with a space, a non-ASCII key, or a key over 64 characters. The assertion cannot be built, and the outcome (SCHEMA_FAILURE, MALFORMED_FIELD or counted-and-dropped) is unspecified.
  - Owner: domain-engineer (grammar) and hadoop-engineer (outcome).
- (b) Score.
  - 03 §6 (lines 224-226) emits the association with score null and counts SCORE_MALFORMED.
  - 04 line 206 and R5 reject a non-number as MALFORMED_FIELD.
  - Neither covers a JSON number longer than ScoreText's 64 characters. That case would silently become null, which is inconsistent with R6's reject for IDs over 512 units.
  - Owner: orchestrator ruling; domain-engineer and hadoop-engineer.
- (c) Blank versus control character.
  - R6 rejects an ID containing any control character; R7 counts a blank ID.
  - `"\t"` is both blank (Text.isBlank) and ISO control, so the precedence is unpinned.
  - `"0000-0002-1825-0097\n"` rejects the whole work under R6. Confirm that this is intended.
- (d) Which control predicate.
  - R6 and 03 §1.2 say Character.isISOControl for ID fields; 04 §3 (line 176) says only U+0000 or an unpaired surrogate for text fields.
  - 08 must name the predicate for each field class, or core `create` will turn the mismatch into SCHEMA_FAILURE.
- (e) A null member of `authorships[]`, `institutions[]` or `topics[]`.
  - observed_orcids and raw_affiliation_strings say "null member counted and skipped". The other arrays say only "wrong type: MALFORMED_FIELD" (04 lines 192, 199, 203).
- (f) Reject precedence.
  - 04 §7 gives both a numbered reason order (lines 402-420) and a fixed field-visit order (line 401) with "first failure wins".
  - Example: title missing plus `authorships:"x"`. Field order gives MISSING_TITLE; the numbered order gives MALFORMED_FIELD (8 before 11). The retained expected-value script needs one rule.
- (g) Association sourcePath for MENTION_INSTITUTION.
  - The examples in 03 lines 130-133 imply the element path `authorships[i].institutions[j]`, which gives sourceIndex j. 04 line 200 says "rank j".
  - If the producer uses `...institutions[j].id`, sourceIndex silently becomes None. 08 must state that the association path is the element path.

L1. LOW. Claim in 05 beyond the evidence
- 05 R5 (line 35) says "the 5-record sample has only `openalex` and `doi` under `ids`".
- That is false: records 2 to 5 carry `"mag":"<digits>"` as strings, which I verified by grep on openalex-works.minimized.jsonl.
- R5's conclusion (no evidence of non-string IDs) still holds, but the fact must be corrected. The demonstration's expected values must include 4 MAG assertions with normalizedValue null.
- Owner: orchestrator.

L2. LOW. The 05 C2-C4 mapping table (lines 21-23) omits the subject-INSTITUTION and subject-TOPIC assertions
- Missing: namespaces `ror`, `openalex-institution` and `openalex-topic`, and the MENTION and WORK fallbacks.
- These are where ROR, a source-specific ID, lives under R3. They are included only by reference to 03.
- Owner: orchestrator.

L3. LOW. The counter vocabulary misses two namespaces
- 04 line 393 lists ASSERTIONS_<NS> without OPENALEX_INSTITUTION and OPENALEX_TOPIC, so assertions in those namespaces have no counter.
- Owner: hadoop-engineer.

L4. LOW. A topic or institution whose `id` does not normalize loses its score and display_name
- Under R4 (05:34) no association is made, so the provider's score for that topic is dropped.
- 08 should state that the drop is counted, for example TOPIC_SCORE_DROPPED.
- Owner: hadoop-engineer.

L5. LOW. State that I/T emission happens only after the bundle passes every check
- This includes BUNDLE_TOO_LARGE (04 §4 lines 235-239), so a rejected line emits only `R|`.
- Owner: hadoop-engineer.

L6. LOW. openSource rule 8
- "Line count of rejects" should state that it is the sum over all listed `rejects/part-*` files, counted from the same files that were hashed.
- Owner: hadoop-engineer.

========================================================================
RESIDUAL RISKS (not defects; record them in JOBS.md and 08)
========================================================================

RR1. R5 rejects a work for any non-string selected ID. If the full OpenAlex snapshot carries numeric IDs (for example `ids.mag`), whole works are rejected visibly. The evidence is only 5 API records.

RR2. The source gate cannot tell this run's commit from a final name placed by any local writer.
- G6 reports the case truthfully but cannot prevent it.
- `openJob` stays package-private and is a review rule only.
- The R4 exists-then-rename race is carried.

RR3. In source-run-completion, only rejectedRecords is cross-checked against output. Consistent tampering of inputRecords and acceptedRecords passes, while output bytes stay bound through completionSha256 and the file hashes.

RR4. The validators cannot bind a MENTION subjectId, or a MENTION_INSTITUTION fromId, to the record's own work. This is integrity at rest only, through the file hashes.

RR5. sia1 and sas1 are not reserved prefixes (03 P9 and R3), so IdGrammar.anyNodeIdProblem accepts `sia1:<hex>` as a Venue, Institution or Topic node ID.

RR6. I/T records drawn only from conflicted works are published, and their pointer resolves only into `conflicts` (04 finding 6). This is acceptable and must be documented.

RR7. Lines that differ only in unselected fields count as DUPLICATE (04 §4 known limit). The same work ID spelled bare in one line and as a URL in another becomes a CONFLICT, because the rawValue of the `id` assertion differs.

RR8. DOI normalization depends on the JDK's Unicode tables (03 R2).

RR9. A3 treats the job-configuration keys as internal transport and not as D4 keys. This follows the 4B2 precedent.

Process observation: both design agents ran read-only shell commands (ls, find, grep, sed, git grep) although their orders said "run nothing". Both disclosed it, and it is not a design defect.

========================================================================
ANSWERS TO 06 ITEMS 1-8
========================================================================

1. Mapping
- The mapping is correct in substance. C2 is work assertions, C3 is associations plus I and T IDs, and C4 is mention assertions per path.
- Two records plus supporting types: "three contracts" is not treated as three files.
- There is no verification field (03 §5): normalizedValue is lexical only, and score is never a confidence.
- No winner is chosen. WorkRecord.doi follows the J01 unique-value rule, and the raw-name fallback is counted.
- Gaps: L1 and L2.

2. Stable IDs
- The inputs (sourceType, snapshot, recordId, sourcePath, namespace or kind) are sufficient. recordId scopes every ID to its work, which settles Hadoop finding 2.
- Leaving out rawValue and subject is correct, because it keeps conflicts visible instead of minting new IDs.
- namespace is redundant given the path, but harmless.
- I checked the preimage lengths in the 03 examples (40, 31, 27, 20, 9, 10), and they are correct.
- The recompute rules (ID, normalizedValue, WORK subject equal to workId(src), sourceIndex derived from the path) are sound. Residual: RR4.
- Nothing is unsafe for Scala 2.12. The design uses sealed abstract case classes, the enum table is a method, and digits are parsed by hand. LexicalDoi.hasDoiShape exists as a public field (TextNormalization.scala:148).

3. Missing, null and malformed
- R4 to R7 are consistent in intent, but see M2 and M5.

4. Duplicates and conflicts
- J01's W, R3-DOI, R-group and stats rules fit. DUPLICATE = total − distinct, as in DblpJobs.scala:150, so ACCEPTED = PUBLISHED_WORKS + CONFLICT_BUNDLES + DUPLICATE holds.
- The venue-variant rule fits I and T with the renamed counters.
- A conflicted work publishes no mention, assertion or association, because the bundle is the unit.
- I and T records are still published: see M1 and RR6.

5. Framing and bounds
- Exactly-once ownership is sound: first byte, an LF check at s−1, a count per range, and the global plan count.
- There is no silent skip: LineRecordReader is not used, and oversize, blank, BOM and invalid UTF-8 lines are typed rejects.
- Unbounded or unaccounted resources: H1 and M4.

6. Completion and gate
- The fields, the strict decoding and the commit at the rename are sound.
- openSource reads the final name only and binds completionSha256 to the same text openJob read.
- The `open` guard closes the bypass that exists today (PublicationGate.scala:504 routes every non-J08 job to openJob).
- G1 to G10 are re-proved, not assumed. Residuals: RR2 and RR3.

7. DBLP preservation
- The proof is sufficient apart from M3. The baseline has exit 0 for all four runs, and the run-manifest holds no run-root path, so the masks are adequate.
- PublicationGate.scala is the only existing main file edited. The edit is additive: openSource, two appended PublicationRefusal cases, and a guard reached only for "SourceNormalizeJob".
- No code depends on PublicationRefusal.values (grep), and fatal warnings are off (build.sbt:44).
- TaskSignal kinds are strings, so MAX_GROUP_BYTES needs no edit to JobSupport.

8. Scope
- OpenAlex only, additive contracts, no configuration key, and no build, dependency or constitutional change.
- Work outside each owner's territory is routed: test-engineer, dataset-engineer (optional), spark-engineer and storage-engineer (later).
- The one claim beyond the evidence is L1.

========================================================================
REQUIRED BEFORE IMPLEMENTATION (all in 08, within B1 to B3)
========================================================================
H1 bound; M1 provenance of I and T records; M2 consolidated field table and reject list; M3 proof scope; M4 counter budget; M5 (a) to (g) pinned; L1 corrected. The LOW items may be fixed in 08 or carried, without a new repair cycle.

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4C-DESIGN-REVIEW (/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4c/06-code-reviewer-design-order.txt). Read-only design review. Build variants: modules/core is shared source for core (Scala 3) and core212 (Scala 2.12); modules/hadoop is Scala 3 against core.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used only the Read, Grep and Glob tools.
TEST RESULTS: none (read-only order)
VALIDATION RESULTS: I verified every finding against the cited files. Key evidence:
- datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl: `mag` in records 2-5; 3 null author.id values; 19 null raw_orcid values.
- tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala:64-91
- modules/hadoop/src/main/scala/scholarchain/hadoop/PublicationGate.scala:497-514
- modules/hadoop/src/main/scala/scholarchain/hadoop/DblpJobs.scala:149-172
- modules/hadoop/src/main/scala/scholarchain/hadoop/JobSupport.scala:200-270
- modules/hadoop/JOBS.md:40
- modules/core/src/main/scala/scholarchain/domain/Wire.scala:47-54
- project/versions.properties:18
ASSUMPTIONS: The Hadoop 3.4.2 default mapreduce.job.counters.max of 120 comes from Hadoop's documented defaults, not from a file in this repository. M4 asks for an explicit test so that this is settled by evidence.
RISKS: RR1 to RR9 above.
MANUAL ACTION REQUIRED: none from the human. The orchestrator must produce 08 with the required changes.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The orchestrator freezes the design in 08, addressing H1, M1 to M5 and L1. Then domain-engineer implements the contracts and runs `sbt check` for core and core212.

Relevant paths:
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4c/03-domain-design-report.md
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4c/04-hadoop-design-report.md
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4c/05-orchestrator-reconciliation.md
- /home/namkhanh/ScholarChain/tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala
- /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/PublicationGate.scala
- /home/namkhanh/ScholarChain/datasets/samples/api-pilot/openalex/openalex-works.minimized.jsonl
````
