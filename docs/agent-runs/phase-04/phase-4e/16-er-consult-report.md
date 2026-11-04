# 4E step 3: entity-resolution-engineer consult review of step 2a (CONSISTENT) (stored verbatim by the orchestrator)

Copied from the agent's hand-back report. The harness's indentation was removed.

**Orchestrator dispositions:**
- Finding 1 (LOW, optional): no action now. The coverage validator is wider than the policy but rejects nothing the policy allows. It is put before code-reviewer at step 4, which may ask for the tightening.
- Finding 2: already covered by the OQ-2 ruling in the step 2b-B order (`14`).
- Findings 3 and 4: carried into the step 5 hadoop order.
- Finding 5: noted for code-reviewer.

````text
STATUS: COMPLETE
OWNER: entity-resolution-engineer
WORK ORDER: 4E-ER-CONSULT-1, step 3 of next-slice-4e/15 (/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4e/15-er-consult-order.txt). This was a read-only consult review of domain-engineer's step 2a core code against the frozen blocking-key-v1 and candidate-features-v1. Build variants under review: the shared modules/core source, compiled as `core` (Scala 3) and `core212` (Scala 2.12). I raise no compatibility point because this review is about policy only.
FILES CREATED: none in the repository. One read-only helper script is in my scratchpad: /tmp/claude-1000/-home-namkhanh-ScholarChain/1b76a4f4-036b-4da3-8c62-e639f499e942/scratchpad/chk.py
FILES MODIFIED: none
COMMANDS RUN:
- `sha256sum` on both policy files. Results: 3699513d…524ad (blocking-key-v1.md) and 6069a14b…200ca (candidate-features-v1.md). Both are identical to the frozen hashes in 09-orchestrator-policy-acceptance.md.
- Read-only git commands: `git status --porcelain` and `git diff` of Ids.scala and StableIds.scala.
- grep and sed over the core sources, the specs and the planning records.
- `python3 -I -B <scratchpad>/chk.py modules/core/src/test/resources/domain/candidate-blocking-vectors.synthetic.json`, exit 0. This checked:
  - W3/1 rows whose W3/0 set is empty: there are 3, and all 3 are empty.
  - Where each outcome occurs in the core outcome vectors.
  - The smallest maxKeysPerSubject in the core vectors is 1.
- No sbt was run, as the order says. test-engineer owns the concurrent gate.
TEST RESULTS: I ran no tests. domain-engineer's report says 1451/1451 passed in each variant. I did not observe that run myself.
VALIDATION RESULTS:
- Gold-set evaluation does not apply. Phase 4 makes no match decision, and no gold set or match policy exists yet. Precision, recall and F1 are therefore N/A.
- Coverage and unresolved rate are N/A: this consult had no candidate run to measure.
- The policy hashes are unchanged, and I wrote nothing in the repository.
ASSUMPTIONS:
- J03 publishes `doi` and `openalex-work` observations on WORK subjects only, and `orcid` and `openalex-author` observations on MENTION subjects only. CandidateSide's mixed `identifiers` list depends on this: J05s has to fill it from the subject's own observations (MENTION) and from its work's WV.
- Author index equals author position. work-v1 enforces this at SourceRecords.scala:326.
RISKS:
- PC-11 (distinct-token title counts) is still pending human confirmation. The code implements it as written.
- domain-engineer's generator is not an independent derivation, so independence rests on test-engineer's part B.
MANUAL ACTION REQUIRED: the human still has to confirm PC-11. This consult adds nothing new.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: step 4, code-reviewer, after test-engineer's sbt gate.

CONSULT VERDICT: CONSISTENT

I checked every key, family, ladder, level tag, token rule, `_` placeholder rule, outcome, outcome order, keyCount, rootKeyText layout and domain, disposition, citing family, catalog entry (name, kind, allowed statuses), status precedence, missing rule, set semantics, the 128-code-point rule, CV, exactGroupIds, exactConflictIds and conflict scopes S, K and M against BK §§1-14 and CF §§1-8. I found no divergence: nothing the policy permits is rejected, and nothing computed differs from the documents. The main points, on both sides:
- `bt`, tokens, names and titles: BlockingText.scala:171-233 against BK:59-93.
- Key sets: BlockingPolicy.scala:190-239 against BK:130-155.
- Outcome order: BlockingPolicy.scala:279-292 against BK:265-272.
- rootKeyText domain: BlockingPolicy.scala:309-473, with the split keeping empty components at 334-347, against BK:212-251.
- Dispositions: MatchCandidates.scala:64-73 against BK:290-297.
- Catalogs: CandidateFeatures.scala:96-143 against CF:98-171.
- Feature values: CandidateFeatures.scala:219-306 against CF:125-192.
- Group and conflict citations: CandidateFeatures.scala:360-428 against CF:76-88 and CF:204-208.

Order item 4 (vocabulary):
- The catalog test at BlockingPolicySpec.scala:357-386 bans the 11 words over the 78 names that CF §8 lists.
- Every policy-bearing file and record Scaladoc carries "candidate generation only; not identity, not a match".
- The CandidateOverflow Scaladoc (MatchCandidates.scala:1634-1640) carries all of 19 P2: withheld pairs are not negative match decisions, the cap reduces published coverage, it is not top-k (no ranking), it is not a resource bound, and the run succeeds.

Order item 5: nothing in core decides, scores, thresholds or ranks.
- Features are computed one by one and never combined.
- The only sort is the canonical UnsignedUtf8 order.
- maxBlockSize and the key bounds are blocking bounds, not match thresholds.
- No field holds a decision, a confidence or a researcher ID.

FINDINGS

1. LOW (optional; does not block). Owner: domain-engineer.
   - Issue: `CandidateCoverage.noBlockProblem` (MatchCandidates.scala:954-964) accepts lines that §8 makes impossible:
     - TOO_MANY_KEYS at W1, W2 or W3 with keyCount ≥ 2;
     - KEY_TOO_LONG with keyCount ≥ 2 at a single-key level (R1/0, R1/1, and every W1, W2 and W3 level).
   - Policy side: BK:157 says "Only R1/L2, RX, RW and WX can hold more than one key. Every other level holds at most one." BK:278 says the W levels never reach TOO_MANY_KEYS when maxKeysPerSubject ≥ 1.
   - This is not a divergence. The validator over-approximates and rejects no line the policy allows.
   - Fix, if wanted: allow TOO_MANY_KEYS only at RX, RW and WX level 0, and require keyCount == 1 for KEY_TOO_LONG at single-key levels. Otherwise leave this to hadoop-engineer's cross-record gate.
   - The 23 counter names (BK:281) are unaffected: the W1-W3 TOO_MANY_KEYS counters just stay at 0.
2. INFO. Owner: test-engineer.
   - The independent vectors named `max-keys-per-subject-zero-*` are outside the admitted domain (ruling OQ-2).
   - Core refuses that input in two places: `BlockingKeyBounds.create` rejects 0 (BlockingPolicy.scala:96-102), and the coverage codec rejects TOO_MANY_KEYS with keyCount 1 (MatchCandidates.scala:959).
   - In part B, either drop these vectors or assert that core refuses them. Never treat them as expected outcomes.
3. INFO. Owner: hadoop-engineer (J06).
   - Each overflow record's `withheldPairs` equals its `distinctCandidates`.
   - A run-level count of withheld pairs must count each withheld candidate once. Summing over overflow records double-counts a pair whose two mentions both overflow (BK:314, "The withheld pairs ... are counted").
   - `distinctCandidates` must count partners from cross-source pairs formed in EXPANDED blocks only (BK:301, BK:320-321).
4. INFO. Owner: hadoop-engineer (J05).
   - `BlockingPolicy.evaluate` is total, so it returns NO_FALLBACK_KEY at unreachable levels: the core vectors hold such rows at R1/1, W1/1-2 and W2/1-2.
   - The coverage codec rejects NO_FALLBACK_KEY outside R1/2 and W3/1 (MatchCandidates.scala:942-947).
   - J05 must call `evaluate` only at levels a subject reaches (BK:287). If such a line ever appears, the codec's rejection is the correct integrity tripwire.
5. INFO, no action. Owner: none.
   - The private identifiers `orUnderscore` (BlockingPolicy.scala:161) and `sameRecord` (CandidateFeatures.scala:410) contain the banned substrings "score" and "same".
   - The ban applies only to family and feature names (CF:233, 12:179), so these are not a violation. I mention them so code-reviewer does not have to re-derive this.

RULINGS, ITEM 2 (domain-engineer RISKS 1-4)

(1) W3 level 1 returns an empty set when FF or Y is absent. CORRECT. The documents already decide it, as follows:
- A W3T key has no `-or-_` component for FF or Y. See BK:137 (W3T|FF|Y|s1), BK:122 ("Only the components marked 'or _' in §8 may be _"), and BK:250 (layout W3T, TOKEN, YEAR, TOKEN).
- So with FF or Y absent the key is undefined, and BK:140 says "K ... is empty exactly when the level's key is undefined."
- The input cannot be reached: W3/0 is then NO_KEY (BK:153, BK:275), and routing needs an oversize level-0 key (BK:158, BK:287).
- If evaluated, step 1 gives NO_FALLBACK_KEY with keyCount 0 (BK:268). That is what BlockingPolicy.scala:231-234 produces.

(2) `withheldPairs == distinctCandidates`. CORRECT. The documents already decide it:
- P2 counts "distinct cross-source partners after deduplication across blocks and before any withholding" (BK:314).
- Exactly one candidate exists per (kind, left, right) (BK:321), and P1 (BK:320) makes every partner a valid pair.
- Every candidate with that mention on either side is withheld (BK:314).
- So the mention's withheld candidates are exactly its distinct partners.
- See finding 3 for the run-level counter.

(3) P1 enforced as exactly {DBLP, OPENALEX}. CORRECT. The documents already decide it: P1 says verbatim "one DBLP and one OpenAlex member" (BK:313, 19:36). "The source types differ" would be wider than the approved text. The code is at MatchCandidates.scala:173-177, 1343-1362 and 1594-1600.

(4) The derived coverage occurrence rules. CORRECT. The documents already decide them:
- NO_FALLBACK_KEY only at (R1, 2) and (W3, 1) is BK:276 verbatim ("No other level can reach it").
- keyCount ≥ 2 for CONTEXT_KEY_OVERFLOW and TOO_MANY_KEYS follows from |K| > bound with every bound ≥ 1:
  - the context bound's range is 1-10,000 (12:362);
  - maxKeysPerSubject > 0 (12:366);
  - BK:278 also assumes it.
- KEY_TOO_LONG keyCount ≥ 1 is PC-5 (BK:425).
- NO_KEY only at level 0 and CONTEXT_KEY_OVERFLOW only at R1/2 are BK:275 and BK:277.
- These rules could be tighter, as an option: see finding 1.

RULINGS, ITEM 3 (test-engineer OQs)

OQ-2: maxKeysPerSubject = 0. I CONFIRM the orchestrator's ruling. It is outside the admitted domain, and the documents already decide it:
- 12:366 says each run parameter "must be > 0, or the run is refused before any write".
- BK:278 states its W-level claim under "maxKeysPerSubject ≥ 1".
- Core enforces ≥ 1 at BlockingPolicy.scala:96-102.
- The same holds for maxKeyBytes.
- No clarification is needed. See finding 2 for the effect on the vectors.

OQ-3: K(W3, 1) when FF or Y is absent. The documents already decide it: the set is empty (unreachable). See ruling (1) for the reasoning. test-engineer's treatment matches core: the core vectors hold 3 such rows, all empty.
- No clarification is needed.
- If the documents are ever reopened for a new label, the BK:154 "empty when" cell could add "FF or Y is absent (not reachable)" as wording only. This is not needed for v1 and is not a rule change.

OQ-4: NO_FALLBACK_KEY on unreachable levels. The documents already decide it, and the two passages do not conflict:
- The step table (BK:267-268) defines the total function, which is any (subject, family, level) evaluated.
- "Where each can occur" (BK:274-276) and BK:158 restrict which outcomes are reachable, given the routing of §12.
- So the pure function returns NO_FALLBACK_KEY at any empty level ≥ 1 (core and test-engineer agree). A published coverage line may carry it only at R1C and W3T, and core's codec enforces that.
- test-engineer's `routable: false` marking is the correct reading.

OQ-5: which code points count as "classified under §10 step 5". The documents already decide what the gate needs, though they do not list a minimal set:
- The reference must record at least every code point it classified (BK:42).
- The harness checks containment only: "asserts that the reference's recorded set contains all of them" (BK:43).
- So recording every code point of the whole rootKeyText input, a superset, conforms. It can only add comparisons. The worst case is a false FAIL on a VALUE or literal code point whose Unicode data differ, never a false PASS. Vectors avoid such code points under BK:43.
- Core's own spec uses the same superset (BlockingVectorsSpec.scala:92-107).
- A clarification is NOT needed for soundness. If precision is ever wanted in a later bounded order, the minimal set is: after a successful §10 step 3 split, every code point of each component whose layout class is TOKEN, TLIST, S or CP, including their `-or-_` forms when the component is not exactly `_`. YEAR, NS, literal and VALUE components consult no General Category. Recording more stays conforming.
````
