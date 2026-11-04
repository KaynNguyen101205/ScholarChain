# 4E re-consultation: entity-resolution-engineer (verbatim report) (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
STATUS: COMPLETE
OWNER: entity-resolution-engineer
WORK ORDER: docs/agent-runs/phase-04/next-slice-4e/08-reconsult-order.txt, entity-resolution-engineer section (read-only re-consultation). Build variants: the policy feeds shared `modules/core` (`core` Scala 3 and `core212` Scala 2.12), and `modules/hadoop` uses it against `core`.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used only Read. Grep and Glob were not available.
TEST RESULTS: none run (read-only order)
VALIDATION RESULTS: Precision, recall, F1, coverage and unresolved rate are N/A, because Phase 4 makes no decisions and no gold set exists. I checked the J04 conflict scopes at ExactIdentifiers.scala:1163-1177 and 1186-1188, and A1 against JOBS.md:724.
ASSUMPTIONS:
- I could not open the stored 03 file by name: I tried three file names and Glob was not available. I used the text of my 03 report from this session, which is what 06 cites.
- A2 from 03 still holds: DBLP `inproceedings` mentions carry no affiliation. Not verified.
RISKS:
- The A1 amendment changes the R1C key text from 03. The policy document and both expected-value scripts have to be written from the amended text.
- The volume of coverage records grows with subjects × families × levels.
MANUAL ACTION REQUIRED: none beyond the D1, D4 and P1-P3 rulings that are already pending.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: The orchestrator folds these answers into 06 and code-reviewer re-reviews. The D1 text then cites this reply, not 03 §4.

ANSWERS

A1: AMEND. Re-keying only the routed members, level by level, is what 03 §1.4 meant: "the members of an oversize key alone are re-keyed to the next level". X3's count of every producing subject was not my semantics, so `keySize = memberCount` is right. Two policy amendments:
1. Strict ladder. Change the R1C key text to `R1C|<family>|<g1 or _>|<coFamily>`. As it stood, R1C built on `i1` refined R1, not R1F, so mentions from two different oversize R1F keys (for example `smith|john` and `smith|jane`) could share one R1C key. With `g1`, every key above level 0 extends exactly one key of the level below. The W ladders already do this.
2. Oversize is decided by member count alone: a block is oversize when its distinct members exceed `blockingMaxBlockSize`. Hitting `maxBlockBytes` first is a resource failure, BOUND_EXCEEDED, and never "oversize". Otherwise a run parameter would change policy output.

A3: AMEND. Adopt the line shape and the natural key, with these policy rules:
- `NO_KEY` occurs only at L0, when the family's L0 key is undefined:
  - a name with no letter token;
  - W2 with no significant token;
  - W3 with no year or no authors;
  - RX, RW or WX with no qualifying J03 value.
- `NO_FALLBACK_KEY` occurs only at levels of 1 or more:
  - R1C for a mention with no coauthor family;
  - W3T with no significant token.
- `CONTEXT_KEY_OVERFLOW` occurs only at R1/L2.
- `KEY_TOO_LONG` and `TOO_MANY_KEYS` withhold every key of that (subject, family, level). A partial key set is never emitted.
- RX, RW and WX have no ladder: an oversize L0 block ends as `OVERSIZE_UNEXPANDED`.

A5: AMEND. Adopt RX, RW and WX keyed on J03 values, blocks that cite the J04 group of their key, and `blockIds.nonEmpty`. Definition: `exactGroupIds` lists every J04 group ID whose (namespace, value) both sides carry, whichever block produced the pair, and oversize groups count too. For RW, that is the work-namespace group that the two mentions' works share. X9 replacement text:
"For RX and WX, a level-0 block has the same subject set as the J04 group of its key when neither the block nor the group is oversize and no key outcome drops the value for any member. An RW block holds the mentions of that group's works that share a name key. Pairs are cross-source only. Agreement on a key is not identity."

A6: AMEND. Adopt the five statuses and drop INDETERMINATE. The precedence:
1. `NOT_APPLICABLE` comes first. It means the policy leaves the feature undefined for this pair, whatever data exist. Cases:
   - affiliation and venue in 4E;
   - a family name longer than 128 code points;
   - `name.firstGivenEqual` when either `g1` is a single letter.
2. Otherwise `MISSING_LEFT`, `MISSING_RIGHT` or `MISSING_BOTH`, when an input the feature needs is absent on that side. For example, `name.firstGivenEqual` with no given token on a side is `MISSING_<side>`.
3. A value is present exactly when the status is `PRESENT`.

A7: ADOPT the R1C exemption. R1C has its own policy bound, `blockingMaxContextKeysPerMention`. Applying `maxKeysPerSubject` to it as well would let a run parameter override a policy bound without notice. The fragment formula is right: an R1 pair shares blocks at one level only, so it yields at most max(1, context cap) fragments. A mention above the cap gets no R1C keys at all, never the first k.

A11: ADOPT. The new name is `authors.positionalFamilyEqualCount`. I also amend the side suffixes to match the record: `.a`/`.b` and `A`/`B` become `Left`/`Right`. Examples: `position.left`, `teamSize.right`, `exactId.conflictsLeft`. I checked every catalog name against the ban list (06:162) and none contains a banned word.

A13: ADOPT. Exact text:
"Partial requirement gap (README 1141, 2228): venue and affiliation are named blocking inputs, and blocking-key-v1 emits neither. No cross-source value exists today. Venue IDs are scoped by source (StableIds.scala:21-22), and OpenAlex venueId is None (JOBS.md:465). DBLP inproceedings carry no affiliation (assumed, not verified; G1). Source is the pair-scope filter (P1), not a key component. A later label, blocking-key-v2, adds these inputs once a cross-source venue or affiliation normalization exists."

06 §3 ITEMS
- X1: ADOPT `blocking-key-v1`, and `candidate-features-v1` for features.
- X2, as amended by A6: ADOPT `CandidateFeature(name, status, value: Option[Long])`, with kinds COUNT, FLAG (0 or 1) and DISTANCE, under the A6 precedence.
- X4: AMEND. Replacement text:
  "A subject enters level i+1 of a family only when its level-i key of that family is oversize. Every key text above level 0 extends one key text of the level below (R1C is `R1C|<family>|<g1 or _>|<coFamily>`), so each block above level 0 refines exactly one block below it. Each key of a multi-key level is routed independently."
- X5: ADOPT. `_` fills a refinement component that is absent, such as `g1`, year or first-author family, when the level's key is otherwise defined. NO_KEY and NO_FALLBACK_KEY are used exactly as in A3.
- X6: ADOPT `RW|<ns>|<family>|<i1>|<value>`. The identifier value is the text after the fixed number of `|` separators. Every other component is a letter-or-digit token or `_`.
- X9, as amended by A5: ADOPT with the A5 replacement text.
- X12: ADOPT, with the A7 rule.

J04 CONSUMPTION SENTENCE (to cite in place of 03 §4)
"Phase 4 consult (entity-resolution-engineer, reply to 4E order 08): J05 and J06 may read J03 observations and J04 groups and conflicts, only through `openIdentifier` and only from an identifier run bound to the same DBLP and OpenAlex runs, for three uses: forming the RX, WX and RW blocks from J03 values; citing J04 group IDs in blocks and in `exactGroupIds`; and computing the `exactId.*` features and `exactConflictIds`. No agreement or conflict excludes a record, suppresses or ranks a candidate, labels a pair, clusters subjects or chooses a value. None of them is an identity or a match decision. Any Phase 5 use needs a separate consult."

FEATURE CATALOG CHANGES REQUIRED BY A4-A6
- `exactId.conflictsLeft` and `exactId.conflictsRight` (COUNT) are now exact. Each counts the distinct J04 conflicts whose scope contains the subject:
  - S: `subjectId` equals the subject;
  - K (work subjects): the subject has an observation of (namespace, value) in the conflict's (sourceType, snapshot);
  - M (mention subjects): the same, plus the record ID.
  Oversize conflicts are included. The status is PRESENT whenever the subject was seen, and 0 is a real value.
- `work.exactIdShared` (FLAG, mention pairs) can be built now that J05s carries work values to the mentions. It is MISSING on a side whose work has no work-namespace observation.
- `affiliation.institutionInter` and `venue.equal` are NOT_APPLICABLE (A6).
- Renames: A11 and the Left/Right suffixes.
- No other feature is added or removed.
````
