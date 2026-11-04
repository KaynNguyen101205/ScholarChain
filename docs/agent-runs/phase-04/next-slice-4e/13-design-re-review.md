# 4E design re-review: code-reviewer (verbatim report) (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: Read-only re-review of docs/agent-runs/phase-04/next-slice-4e/12-proposed-design-r1.md (supersedes 06), built from 07, 08, 09 (ER), 10 (domain) and 11 (hadoop). Build variants: shared `modules/core` (`core` Scala 3, `core212` Scala 2.12) and `modules/hadoop` (Scala 3 against `core`).
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none (Read, Grep and Glob only; nothing under datasets/cache/**)
TEST RESULTS: none run
VALIDATION RESULTS: All 19 findings from 07 are resolved in substance except #2, which is only partly fixed (finding 2 below). Facts verified against the code:
- **J01 work line has exactly one SourceRef.** J01 builds its provenance from `Vector(SourceRef.create(SourceType.Dblp, snapshot, key))` (modules/hadoop/src/main/scala/scholarchain/hadoop/DblpFieldAssembly.scala:178-193). The WorkRecord contract itself does not enforce one SourceRef (SourceRecords.scala:305-359), so the planned INTEGRITY check is needed and correctly placed.
- **J05i key layout.** It matches the conflict scalars at ExactIdentifiers.scala:1165-1167: K conflicts have no recordId, M conflicts carry one, S conflicts name their subject. Because U+0000 sorts first, each group or conflict record sorts before the observations it scopes, so memory is O(1).
- **P4.** `rejectedRecords` exists in identifier-run-completion-v1 (JOBS.md:783). The demonstration run records `"rejectedRecords":0` (phase-4d/raw/demo/identifier/…/run=run-4d…d03/identifier-run-completion.json).
- **Harness limit.** The default is 600 s (JOBS.md:192) and the deadline is 180 s per job (JOBS.md:190, :774), so 7 × 180 = 1,260 s and a 1,500 s limit is needed. The 12 text is correct.
- **§6 arithmetic.**
  - Pair projection: 4 × 8 KiB × 5,000 ≈ 156 MiB.
  - Oversize-key hashes: 10,000 × 32 B ≈ 312 KiB.
  - Oversize-keys file: 10,000 × 4 KiB ≈ 39 MiB, under `maxSideInputBytes` = 64 MiB.
  - Inline block IDs: 32 × ~72 B ≈ 2.3 KB, and the line totals about 5.3 KB, under 8 KiB.
- **Counters.** The J05i, J05s, J06a and J06b totals (17, 16, 17, 19) match the counter names in 11:94-98.
- **Policy.** The ban on names containing "same" is now satisfied (`authors.positionalFamilyEqualCount`). The guard path mappings (guard-dangerous.sh:89, :92) need no change for D1. No profile outside modules/core, tests and docs uses scholarchain-config-v1, so the in-version required-field change affects no deployment. ConfigComponentContractSpec.scala:294-309 bans no member named `blocking`. The config README Hadoop row is at line 80.
- **Order constraints hold.** 12 is marked PROPOSAL, no decision text is recorded as approved, G1 and G2 stay open (12:50, :430), and there is no external-review content.
ASSUMPTIONS: J02 `mentions` lines equal the inline authors of J02 `works`. The SIDES_MENTION invariant depends on this, and I did not verify it.
RISKS: See findings 1 and 2.
MANUAL ACTION REQUIRED: none from me.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The orchestrator amends 12 (findings 1, 2 and 3), then code-reviewer checks the delta.

VERDICT: REQUEST_CHANGES

FINDINGS

1. MEDIUM. §5.2 J06a/J06b (12:253, :255-264), §5.4 (12:173-176, :297).
Evidence: J06a writes the links for pointer-form candidates. J06b reads only the staged candidates, J05s markers and the overflow set (12:257), yet 12:264 says "the links of withheld pairs are not published". No job stages or filters links. As written, J06a's `links` would publish links whose candidateId was withheld, while the completion counts `links` as a consumer output (12:297). The cross-record checks also have gaps:
- they check that link blockIds resolve, but not that every link's candidateId names a published pointer-form candidate;
- they do not check that each such candidate has exactly `blockCount` links whose digest equals `blockDigest`.
Fix:
- J06a writes internal `links-staged`, keyed for J06b by the candidate's left subject; a link line needs leftId, or a join on candidateId.
- J06b publishes only the links of kept candidates, and adds the invariant "published links = Σ blockCount over pointer-form kept candidates".
- Add both checks to the gate.

2. MEDIUM. Whole document, and §8 row 2 (12:437).
Evidence: 12 says it "replaces 06 entirely" (12:5) but drops 06's implementation ownership and sequencing table (06:395-407). Row 2's disposition cites a "§9 work order", but 12's §9 is the validation plan and holds no work order. Lost with the table:
- step 0 (the constitutional refinement is ratified before any implementation);
- the ER consult review of domain's code, which the D1 refinement itself requires "before code-reviewer" (12:66);
- the code-reviewer checkpoints;
- ownership of the hadoop specs, the adversarial tests (`tests/adversarial/**`, including the HadoopTestWiringSpec list) and the demonstration script.
Fix: Restore the step table. Have test-engineer's paired config order land before domain's single `sbt check`, and put the ER consult review step between domain's step and code-reviewer.

3. LOW. §6 core file list (12:396-405).
Evidence: Only `complete-v1.example.conf` is listed. ConfigLoaderSpec.scala:184-187 requires bad-types-v1 to report only Invalid problems ("exactly its thirteen bad values"), and :218-222 asserts an exact problem set for blank-values-v1. Without the new field, each fixture gains a Missing problem. secret-looking-v1, missing-version and wrong-version also hold a `matching` block.
Fix: List all six example files, and say which must gain the field.

4. LOW. §5.5 counter table (12:315).
Evidence: The J05-Li names in 11:96, :100 add up to 9 + 7 + 26 + 4 + 2 + SUBJECTS_IN = 49, not 47. That is still within the 64 budget.
Fix: Correct the total, and derive the 26 NOBLOCK names from the §3 outcome rules.

5. LOW. §5.4 cross-record gate checks (12:173-176, :300).
Evidence: `openCandidate` reopens everything on every read. Resolving every blockId cited by coverage, candidates and links against all published blocks, singletons included, needs a set whose size grows with subjects × keys. No memory bound is stated, which conflicts with the bounded-memory stance elsewhere.
Fix: Specify a sorted-merge check with O(1) memory, or move the full check to the in-run check, and state the bound.

6. LOW. §6 `maxCandidateLineBytes` basis (12:380).
Evidence: The arithmetic covers features, IDs and 32 inline blockIds, but leaves out `exactGroupIds` and `exactConflictIds` (12:153-154). Neither list is bounded by `maxInlineBlockIds`, so a subject in many conflicts gives a line over 8 KiB and the run ends BOUND_EXCEEDED.
Fix: Bound both lists (inline or pointer), or count them in the arithmetic and record the explicit failure in §5.3.

7. LOW. §5.2 J05s key (12:224).
Evidence: The text says "(sourceType, snapshot, recordId) from each input's SourceRef". Oversize S conflicts have empty `provenance.sources` (ExactIdentifiers.scala:1174) but keep their recordId and subjectId scalars (:1165).
Fix: Say that for S conflicts the key comes from the conflict's own scalars.

8. LOW. D4 text (12:67), R-9 (12:423).
Evidence: The text says "source breaks for positional construction". HadoopConfig cannot be constructed positionally outside core, because `make` is private[config] (ConfigComponents.scala:116-124). Its break is the case-class extractor's arity. MatchingConfig, a public `final case class` (ConfigModel.scala:77-85), breaks both construction and extraction.
Fix: Correct the wording in D4 and R-9.

On the decisions for the human: D1, D4 and P1-P4 are the genuine ones. P4 is a real availability-versus-policy trade-off, comparable to P2, and its alternative correctly needs both ER and domain. No routine item is pushed to the human. The schema staying at scholarchain-config-v1 while its required set changes is disclosed inside D4 rather than resolved silently. The D1 text and its refinement are consistent with CLAUDE.md and docs/agents.md, and they now cite 09:72-73 instead of 03 §4. The only consistency gap is finding 2: the review step the refinement mandates has no place in 12.

Relevant files:
/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/next-slice-4e/12-proposed-design-r1.md
/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/next-slice-4e/11-reconsult-hadoop.md
/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/next-slice-4e/09-reconsult-entity-resolution.md
/home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/DblpFieldAssembly.scala
/home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ExactIdentifiers.scala
/home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/config/ConfigLoaderSpec.scala
/home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/config/ConfigComponents.scala
````
