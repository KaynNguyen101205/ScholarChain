# 4E step 1 gate: code-reviewer policy review 01 (REQUEST_CHANGES) (stored verbatim by the orchestrator)

Copied from the agent's hand-back report. The harness's indentation was removed.

Orchestrator check of the reviewer's line-count risk: both documents end with LF (`tail -c1` gives 0x0a). `wc -l` (350 and 319) is correct; the Read tool counts one more line.

````text
I reviewed the two 4E policy documents under order 4E-REVIEW-POLICY-1 (read only, nothing written). Verdict: REQUEST_CHANGES, because of two MEDIUM findings. On the main question, yes: an independent Scala implementer and an independent Python implementer can produce different bytes in two places. One is the Unicode tables (F1). The other is the domain of `rootKeyText` (F2). Everything else I checked is fully determined.

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4E-REVIEW-POLICY-1, /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4e/03-code-reviewer-policy-order.txt. This is the gate of step 1 of next-slice-4e/15. Build variants under review: shared `modules/core` source for `core` (Scala 3) and `core212` (Scala 2.12), re-derived by test-engineer in standard-library Python 3.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used only Read, Grep and Glob. One Glob over `.claude/agents/*.md` timed out, so I opened the role file by its direct path.
TEST RESULTS: none run (read-only review)
VALIDATION RESULTS:
- I recomputed by hand every worked example in both documents and found no discrepancy:
  - BK §17: all keys, the byte counts 11 and 34, the rootKeyText cases and the outcome cases.
  - CF §9: all 22 MENTION values and the WORK-pair values.
- Catalog order: I checked both catalogs under unsigned UTF-8 order. MENTION has 22 entries and WORK has 18, and they match the 03 catalog after the 09 renames.
- Vocabulary: no feature, family or level tag, status, outcome, disposition or label contains any of the 11 banned words.
- Verbatim texts: P1 to P4, G-4E-1, the J04 consumption sentence and the A5 claim match 19:36-39, 09:60, 09:73 and 09:45 exactly.
- Statements present: "withheld … not negative match decisions", "not top-k", "not a resource bound", the statement that `maxKeysPerSubject` and `maxKeyBytes` reduce coverage, "a separate consult is still required before any Phase 5 use", and "candidate generation only; not identity, not a match".
- Scala variants: nothing implies a Scala-3-only or 2.13-only construct. `Character.getType(int)`, `java.text.Normalizer` and code-point iteration all exist on JDK 8+.
- Line citations: I spot-checked about 60 citations into 03, 09, 12, 14 and 19, and all were accurate.
- Facts the choices depend on, checked against code:
  - author `position` equals its index (SourceRecords.scala:325-329);
  - years are limited to 1000..9999 (Validation.scala:27-28);
  - text fields are well-formed, so there are no lone surrogates (Validation.scala:117-120);
  - conflict scalars and the K/M namespace applicability (ExactIdentifiers.scala:84-93 and 1163-1177);
  - one J04 group per key when there are 2 or more distinct subjects (JOBS.md:719);
  - identifier values are tokens with no whitespace or control characters (SourceAssertions.scala:326).
ASSUMPTIONS:
- JDK 17 implements Unicode 13.0, which is what the Java SE 17 `Character` documentation states.
- The Python version the author used is the one in 02-er-policy-report.md:17: unicodedata 15.0.0.
- The step-2b script will use whatever Python is installed unless the policy pins one.
RISKS:
- Names in Indic scripts are split at every spacing vowel sign (Mc), for example `राम` gives the tokens `र` and `म` (BK:162). This follows faithfully from 03:45, but recall on those names will be very poor. Carry it as a risk next to R-6.
- RW `openalex-work` blocks can never produce a cross-source pair today, because DBLP has no `openalex-work` value (PC-7). They add coverage lines and singleton blocks and nothing else.
- The author's report gives 350 and 319 lines. The Read tool shows 351 and 320. Most likely neither file ends with a newline. The orchestrator should confirm with `tail -c1` before it records the hashes.
MANUAL ACTION REQUIRED: The human should confirm or override PC-1 to PC-19. My judgment of each is below. PC-11 is the one I recommend the human look at.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: entity-resolution-engineer revises both documents for F1 to F4 under a new step-1 order, then code-reviewer re-reviews. Steps 2a and 2b must not start from the current text.

VERDICT: REQUEST_CHANGES

FINDINGS

1. MEDIUM: the bytes depend on the Unicode tables, and the two platforms this project uses differ.
   - Evidence:
     - blocking-key-v1.md:14 claims both implementations "produce identical bytes".
     - :39 takes classes from "the running platform's Unicode tables".
     - :49 only asks both implementations to record their Unicode version, and says nothing about what happens when the versions differ.
     - The build requires JDK 17 (project/versions.properties:11 `java=17`, enforced by build.sbt:288-295 `checkJdk`), which is Unicode 13.0.
     - The author's Python reference ran unicodedata 15.0.0 (02-er-policy-report.md:17).
     - 12-proposed-design-r1.md:420 (R-7) says only "recorded and compared".
   - Concrete failure input:
     - `normalizedName` = `li ` followed by U+31350, a CJK Extension H ideograph: category Lo in Unicode 15.0, unassigned (Cn) in 13.0.
     - Python 3.12 gives the tokens [`li`, U+31350], so the key is `R1|<U+31350>|l`.
     - Core on JDK 17 treats U+31350 as a separator, so the key is `R1|li|_`.
     - Any Mn mark added after 13.0 diverges too: it is deleted in Python and splits a token in Java.
   - Impact:
     - Step 2a and step 2b can disagree on keys, NO_KEY outcomes and every name or title feature. The contract gate then fails, or the vectors quietly avoid such code points.
     - A later JDK change would also change `blocking-key-v1` bytes without a new label.
   - Fix: state the rule in BK §2. Either:
     - (a) v1 is defined by one named Unicode version, 13.0 to match the pinned JDK. The Python reference must assert `unicodedata.unidata_version == "13.0.0"` (Python 3.9 or 3.10), or stop. A change of the core JDK's Unicode version needs a new label or a recorded consult; or
     - (b) the byte-identity claim holds only for inputs whose code points have the same General Category and canonical decomposition in both recorded versions. When the versions differ, the comparison is void and the gate fails instead of passing on a subset.
     - Then reword :14 to match.
   - Owner: entity-resolution-engineer. The consequences fall on test-engineer (the Python version) and domain-engineer (recording the JDK's Unicode version).

2. MEDIUM: `rootKeyText` has two definitions of its domain that disagree.
   - Evidence:
     - blocking-key-v1.md:201 says it is "Defined only on producible key texts".
     - The same paragraph then defines "producible" as a shape and class check only: the tag, and each component a token, token list, year, literal or `_`, with a non-empty trailing value.
     - "Producible" is stricter. It also implies that a name component has a letter (§3:64), that S has 1 to 3 tokens and no stopword, that `s1` is not a stopword (§4:82-85), that the year is in 1000..9999 (§5:89), that tokens are fixed points of `bt`, and that identifier values are normalized.
   - Concrete failure inputs. An implementer following the class check returns a root for each of these; one following "producible" reports a failure:
     - (`R1`, 1, `R1F|0001|_`): `0001` is a §2 token but never a family.
     - (`W3`, 1, `W3T|smith|2019|the`): a stopword as `s1`.
     - (`W2`, 1, `W2A|a b c d|smith`): four tokens and stopwords in S.
     - (`W1`, 1, `W1Y|müller|2019`): `ü` is Ll, but `bt` would have stripped the diaeresis.
     - (`W1`, 1, `W1Y|x|0999`): a year outside 1000..9999.
     - (`RX`, 0, `RX|orcid|abc`): not a normalized ORCID iD.
   - Impact:
     - Step 2a's recomputation of `rootBlockId` in validation (12:136) and step 2b's negative vectors disagree on whether a value exists.
     - The document itself asks testers to check the "no value" cases (BK:305).
   - Fix: keep one definition and list every check. I recommend shape only: tag, component count, each component's class, the 1-to-3 token count for S, `_` only where allowed, and a non-empty trailing value. Then state explicitly that stopwords, letter presence, `bt` invariance, the year range and identifier grammar are not checked, and drop the word "producible". The full-producibility alternative is also acceptable if it is enumerated the same way.
   - Owner: entity-resolution-engineer.

3. LOW: three policy choices are made without a "POLICY CHOICE (step 1)" marker.
   - (a) Title tokens are compared as distinct sets (CF:50 `TT`, entries 20, 21, 14 and 15 at CF:144-145 and :188-189, and PC-11). The 03 records say "distinct" only for name tokens (03:100). 03:103 and 03:111 say nothing about titles. Yet the source map at CF:294 cites 03:100 for all token sets. Work order 01 explicitly asked for set versus multiset to be fixed.
   - (b) `name.familyEditDistance` is MISSING by side when a side has no family (CF:132). The records give only the over-128 rule (03:97, 09:50). PC-16 marks exactly this reasoning for `name.familyEqual` but not here.
   - (c) BK §7:111-112 exempts token-list components and namespace literals from 12:96, which says "every component is a letter-or-digit token or `_`". The report notes this as conflict 1, but in the document only the namespace-literal half is marked, through PC-7.
   - Impact: the bytes are fully determined, but the human cannot see these choices.
   - Fix: mark each one and list it in §19 or §11, and correct the CF:294 citation.
   - Owner: entity-resolution-engineer.

4. LOW: PC-11 (`title.tokenCount*` counts distinct tokens, CF:186 and :311) is defensible but not the plainest reading.
   - "Token count" most naturally means `|titleTokens|`. The stated reason, that it keeps `tokenInter ≤ tokenCount`, is a design preference rather than a reading of 03:111.
   - Failure input: the title `on the the road` gives 3 under PC-11 and 4 under the plain reading.
   - Fix: the human confirms PC-11, or the policy switches to the list length and marks that choice.
   - Owner: entity-resolution-engineer (the choice) and the human (confirmation).

POLICY CHOICE JUDGMENTS

| Choice | Judgment | Note |
|---|---|---|
| PC-1 | Accept | Narrowest reading, consistent with 03:47. It extends the 09 A3 NO_KEY list, and that is marked. |
| PC-2 | Accept | |
| PC-3 | Accept | |
| PC-4 | Accept | The records give no order. The one-outcome rule matches 12:333. |
| PC-5 | Accept | Follows 12:142 with 12:102. |
| PC-6 | Accept | |
| PC-7 | Accept | See the RW volume risk above. |
| PC-8 | Accept | |
| PC-9 | Accept | Verified against ExactIdentifiers.scala:1165. |
| PC-10 | Accept | |
| PC-11 | Confirm | Finding 4. |
| PC-12 | Accept | |
| PC-13 | Accept | |
| PC-14 | Accept | |
| PC-15 | Accept | `position` equals its index, so this is unambiguous. |
| PC-16 | Accept | Apply the same marker to entry 8 (finding 3b). |
| PC-17 | Accept | |
| PC-18 | Accept | The claim holds under JOBS.md:719. |
| PC-19 | Accept | |

The five noted conflicts between planning records are each resolved correctly by precedence, or left to the right owner (number 5 is hadoop-engineer's).

Not findings:
- §9 edge consequences: all are correct for the stated classes.
- Outcomes and keyCount: the precedence, the counter total of 23, the dispositions and the level routing are all fully determined.
- Feature definitions and their status rules: deterministic once F1 is fixed.
- Scope: nothing beyond cited context touches wire formats or job mechanics.

Files reviewed:
- /home/namkhanh/ScholarChain/modules/entity-resolution/policy/blocking-key-v1.md
- /home/namkhanh/ScholarChain/modules/entity-resolution/policy/candidate-features-v1.md
````
