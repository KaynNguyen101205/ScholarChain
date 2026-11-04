# 4E step 1 gate: code-reviewer policy re-review 02 (APPROVE, three LOW) (stored verbatim by the orchestrator)

Copied from the agent's hand-back report. The harness's indentation was removed.

Orchestrator disposition: the three LOW findings are clarifications on the Scala-against-Python surface. They go to entity-resolution-engineer as bounded repair 4E-ER-POLICY-3 (`08`), before steps 2a and 2b start. The orchestrator diffs that repair against the approved text (copy kept at the session scratchpad `policy-r2/`). The reviewer's risk on the runtime JVM's Unicode version is carried into the step 5 order.

````text
I re-reviewed the repaired policy documents under order 4E-REVIEW-POLICY-2 (read only, nothing written). Verdict: APPROVE. F1 to F4 are fixed, and no MEDIUM or higher finding remains. Three LOW findings remain. They are wording clarifications that change no rule, and I recommend one small repair for them before steps 2a and 2b start.

The repair introduced one new place where a Scala implementer and a Python implementer could plausibly produce different results. Splitting a key text at `|` with Java or Scala `split` drops trailing empty components, and Python's `str.split` keeps them (Finding 1). The rule text is precise, but a common Java/Scala habit breaks it and no example would catch it.

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4E-REVIEW-POLICY-2. This is the delta re-review after 4E-ER-POLICY-2, under the rules of /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4e/03-code-reviewer-policy-order.txt. Build variants under review: shared `modules/core` source for `core` (Scala 3) and `core212` (Scala 2.12) on JDK 17, plus an independent standard-library Python 3.12 reference.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used Read only.
TEST RESULTS: none run (read-only review)
VALIDATION RESULTS:
- I read the repair order (05), the author's report (06) and both documents in full.
- I could not recompute the hashes (no Bash). The Read tool shows one more line than the reported `wc -l` counts (BK 428 against 427, CF 327 against 326). It showed the same off-by-one in the first round, and the orchestrator has now checked the final LF with `tail -c1`. So this is probably how the tool numbers lines, not a file defect. I withdraw my first-round remark that the files likely had no trailing newline.
- Every rootKeyText example in BK §17 (lines 356-380) follows from §10 as written. That includes my six inputs:
  - `R1F|0001|_` gives `R1|0001|_`.
  - `W3T|smith|2019|the` gives `W3|smith|2019`.
  - `W2A|a b c d|smith` has no value.
  - `W1Y|müller|2019` gives `W1|müller` when precomposed and has no value when decomposed.
  - `W1Y|x|0999` gives `W1|x`.
  - `RX|orcid|abc` gives itself.
  - The nine no-value cases and the RW case (the value is the text after the fourth `|`) also check out.
- The §10 layout table (lines 237-250) matches the §8 key layouts and where `_` is allowed, for all 14 family-and-level pairs.
- The PC-11 Venn identity (`|A|+|B| = |A∩B|+|A∪B|`) is correct.
- The catalog is unchanged at 22 MENTION and 18 WORK entries, and no name contains a banned word.
ASSUMPTIONS:
- JDK 17 `Character` and `Normalizer` implement Unicode 13.0. This is the orchestrator's environment fact in the repair order 05:12-13.
- Unicode's stability policies hold: once a character is assigned, its canonical decomposition, its combining class and its composition status never change.
RISKS:
- The §2 rule binds every byte under this label to Unicode 13.0. The core obligation (BK:41) covers only the core implementation's test evidence. J05 and J06 runs on another JVM (for example a later EMR runtime on JDK 21, which uses Unicode 15.0) would produce bytes that are not Unicode 13.0 under the same label. Locally, `checkJdk` (build.sbt:288-295) pins JDK 17. hadoop-engineer should record the JVM and its Unicode version in the candidate manifest at step 5. This is a recommendation, not a finding against these documents.
- By design, any vector or demonstration input that contains a code point assigned after Unicode 13.0 now fails the gate, even when the output bytes happen to agree. The carried risks stay: Indic spacing marks (Mc) split names (BK:169), and PC-7's RW `openalex-work` blocks never form a cross-source pair.
MANUAL ACTION REQUIRED: The human confirms PC-11 (CF:311-316) and should see PC-20 (CF:325), PC-21 (CF:326) and PC-22 (BK:427).
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: Steps 2a (domain-engineer) and 2b (test-engineer) may start from these documents. Preferably the orchestrator first issues a short bounded repair for Findings 1 to 3. Each is a clarification or an added example and changes no rule. Otherwise, put the Finding 1 vectors into both step work orders.

ANSWERS TO THE ORDER'S CHECKS

1. Status of each first-round finding:
   - **F1: fixed.**
     - BK:39-45 now defines the label by Unicode 13.0 data.
     - The reference must record the General Category and the canonical decomposition of every code point it touches, including the NFD and NFC forms.
     - The comparing harness runs on the JDK and compares each recorded value with `Character.getType` and with `Normalizer` NFD of the one-code-point string. Any difference fails.
     - Skipping or filtering vectors is forbidden (BK:43), and BK:14 is reworded to match.
     - **No silent subset pass of differing bytes is possible.** Any byte difference already fails the core-against-reference comparison. The new rule only adds failures, for table differences that do not change the output, and it removes the option to drop vectors. The check is runnable on the JDK.
     - **The NFC argument is sound.** Combining classes, canonical decompositions and composition exclusions of assigned characters are stable across versions. A character assigned after 13.0 is Cn in 13.0 but never Cn in 15.0, so its category always differs. A post-13.0 character produced by 15.0 composition would appear in the recorded NFC form and fail the same way. The argument also holds for a reference on an older Unicode version.
     - Two scope gaps remain, both LOW: Findings 2 and 3.
   - **F2: fixed.**
     - BK:211-258 now holds one shape-only definition. It lists the family, level, splitting, tag, class and layout checks, and gives an explicit list of what is NOT checked.
     - The word "producible" is gone.
     - The examples follow from it, as listed under VALIDATION RESULTS.
   - **F3: fixed.**
     - PC-20 is marked at CF:50, :144, :188 and :325, and the CF:294 citation is corrected.
     - PC-21 is marked at CF:132 and :326.
     - PC-22 is marked at BK:118 and :427, and PC-7 is now also marked at BK:119.
   - **F4: addressed.** PC-11 is kept, with stated reasons, and flagged for human confirmation at CF:311-316.
2. New places where Scala and Python output could differ: one, the split trap in Finding 1. I found no other.
3. Rule changes beyond the findings: none.
   - The other edits are the Status lines (BK:7, CF:7), the CF:41 pointer, the new §9 row for U+31350 (BK:185, which follows from F1), the source-map rows (BK:391 and :398) and the CF:308 pointer.
   - Every rule I compared outside §2 and §10 is unchanged from the first version.

VERDICT: APPROVE

FINDINGS

1. LOW: the §10 split rule meets a Java/Scala `split` trap, and no example would catch it.
   - Where: blocking-key-v1.md:218 says "split `keyText` at every `|`. The component count must equal the layout's count".
   - Concrete input: (`R1`, 1, `R1F|a|b||`).
     - Python `str.split('|')` gives 5 components, so there is no value.
     - Java `String.split("\\|")`, and Scala's `split('|')`, which delegates to it in both 2.12 and 3, drop trailing empty strings. They give 3 components, so the result is `R1|a|b`.
     - With only one trailing `|`, both reach no value, by different routes. So the existing examples would not expose the trap.
   - Impact: core and the reference can disagree on whether `rootKeyText` has a value. That disagreement feeds the `rootBlockId` check that domain validation recomputes.
   - Fix:
     - At BK:218, state that empty components are kept, so the component count is the number of `|` plus 1.
     - Add the no-value examples (`R1`, 1, `R1F|a|b||`) and (`W1`, 0, `W1|x|`) to §17.
     - Like the existing `char`-overload warning (BK:54), name the Java/Scala trailing-empty behavior.
   - Owner: entity-resolution-engineer.

2. LOW: the reference's list of code points it touched is trusted as reported.
   - Where: BK:43 fails the gate only when the recorded set is "empty or missing for an input". A reference that leaves out some code points still passes the table check.
   - Concrete input: a reference bug that records `l` and `i` but not U+31350 for `li ` + U+31350.
   - Impact: no wrong bytes can pass, because the byte comparison still catches them. But the claim "verified code point by code point" then rests on the reference's own account.
   - Fix: add to the harness obligation that, on the JDK, the harness derives the code points of every vector input itself (the input plus its JDK NFD and NFC forms) and asserts that the recorded set contains all of them.
   - Owner: entity-resolution-engineer, with the obligation falling on test-engineer.

3. LOW: the reference obligation's definition of "touched" leaves out the §10 class checks.
   - Where: BK:42 first requires "every distinct code point it classified or normalized", then narrows it with "That means every code point of every string it passed to `bt` or `tokens`". But `rootKeyText` classifies components directly (BK:220, step 5) and never calls `bt` or `tokens`.
   - Concrete input: (`W1`, 0, `W1|` + U+31350). Python 15.0 sees a letter, so the result has a value. JDK 17 sees an unassigned code point (Cn), so it has none. Under the narrow wording, nothing obliges the reference to record U+31350.
   - Impact: no silent pass, because the outcomes differ and the comparison fails. The table check simply does not cover this path.
   - Fix: extend the "That means" sentence to cover every code point classified under §10 step 5, and point the CF:41 wording at the same scope.
   - Owner: entity-resolution-engineer.

Files reviewed:
- /home/namkhanh/ScholarChain/modules/entity-resolution/policy/blocking-key-v1.md
- /home/namkhanh/ScholarChain/modules/entity-resolution/policy/candidate-features-v1.md
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4e/05-er-policy-repair-order.txt
- /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4e/06-er-policy-repair-report.md
````
