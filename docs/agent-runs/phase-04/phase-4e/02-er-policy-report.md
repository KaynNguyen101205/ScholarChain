# 4E step 1: entity-resolution-engineer policy report (stored verbatim by the orchestrator)

Copied from the agent's hand-back report. The harness's indentation was removed. Hashes recomputed by the orchestrator with `sha256sum` match the ones reported.

````text
I wrote the two policy documents (and nothing else). Both are ready for the step-1 `code-reviewer` review. No gold-set evaluation or `sbt check` was run: the order says no sbt run is needed, and there is no gold set yet.

STATUS: COMPLETE
OWNER: entity-resolution-engineer
WORK ORDER: 4E-ER-POLICY-1, /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4e/01-er-policy-order.txt (step 1 of next-slice-4e/15). Documents only. Build variants: none directly; every rule only needs constructs that both core (Scala 3) and core212 (Scala 2.12) accept, plus standard-library Python 3.
FILES CREATED:
  /home/namkhanh/ScholarChain/modules/entity-resolution/policy/blocking-key-v1.md      350 lines  sha256 73a20420a23fd9a4bd15c2e486bd5bb87f07d75c15e0f52377143e78aa68ce60
  /home/namkhanh/ScholarChain/modules/entity-resolution/policy/candidate-features-v1.md 319 lines  sha256 6af0fd305c69a9821642849ca072c86e4e32aac27ea7f108bc365be2aed288c2
FILES MODIFIED: none
COMMANDS RUN (all exit 0 except where noted):
  - Read-only reads of the order, CLAUDE.md, docs/agents.md, the role file, next-slice-4e 03/06/08/09/10/12/14/15/19, phase-4e/00-order.txt, the core sources (TextNormalization, SourceRecords, ExactIdentifiers, SourceAssertions, WireEnums, Validation, Utf8Order, Values) and modules/hadoop/JOBS.md (J01-J04 sections).
  - A throwaway Python reference under the session scratchpad, run with python3 -I (Python unicodedata 15.0.0). It recomputed the edge-case tokens, the worked-example keys with their UTF-8 byte lengths, and the feature example values. The first run failed (exit 1) because of an escaping problem in my script; it was fixed and re-run.
  - A Python check that the catalog is sorted, that no name uses a banned word, and that every Markdown table row has the right column count.
  - sed -i to correct two citations (03:90 to 03:89, 03:89-90 to 03:88-89).
  - wc -l, sha256sum, git status --porcelain. Outside next-slice-4e and phase-4e, the only new path is modules/entity-resolution/policy/. docs/agents.md is unchanged by me.
TEST RESULTS: none run (documents only).
VALIDATION RESULTS:
  - Precision, recall, F1, coverage and unresolved rate: N/A. Phase 4 makes no decisions, no gold set exists, and no gold-set evaluation was run.
  - Catalog: 22 MENTION and 18 WORK features (40 in total), each list in UTF-8 byte order.
  - Vocabulary: I checked every feature name, the 7 families, the 14 level tags, the kinds, statuses, outcomes, dispositions and both labels for the 11 banned words, as case-insensitive substrings. None matched.
  - Every Markdown table row has its table's column count.
  - I re-checked every planning-record line citation against the files.
  - Self-checked against 12 §3, 09 (A1, A3, A5-A7, A11, A13, X1-X12, the J04 sentence, the catalog changes) and 14 A-4/A-15/A-6/A-7. P1-P4, G-4E-1 and the J04 consumption sentence are quoted verbatim.
ASSUMPTIONS:
  - normalizedName and normalizedTitle are used exactly as stored and never re-folded.
  - J04 group and conflict citations (exactGroupIds, exactConflictIds, a block's group) are ER policy under 09 A5, so they are defined in features §6 and blocking §13. Their record shapes stay domain-engineer's.
RISKS:
  - Unicode tables differ between JDK and Python (R-7). Classification, NFD/NFC and the Mn removal depend on them. Both implementations must record their Unicode version.
  - PC-4/PC-5 fix one no-block outcome per (subject, family, level). 11:115 (hadoop) leaves KEY_TOO_LONG out of the level-i invariant; 12:333 covers it.
  - The 19 POLICY CHOICEs below have not been seen by a human yet.
MANUAL ACTION REQUIRED: The step-1 reviewer and the human should confirm or override PC-1 to PC-19.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: code-reviewer read-only review of the two documents (14 A-2 step 1). After that, steps 2a (domain-engineer) and 2b (test-engineer), each written from these documents only.
````

**Where each policy item is (BK = blocking-key-v1.md, CF = candidate-features-v1.md)**

| Item | Section |
|---|---|
| 12 §3 labels | BK header, §18 |
| 12 §3 token rule, stopwords | BK §§2-4 |
| 12 §3 families, ladders | BK §8 |
| 12 §3 root keys | BK §10 |
| 12 §3 key text | BK §7 |
| 12 §3 outcomes | BK §11 |
| 12 §3 oversize | BK §12 |
| 12 §3 exact paths | BK §§6, 13 |
| 12 §3 features | CF §§1-4 |
| A1 (R1C uses g1; oversize by member count only; only routed members re-keyed) | BK §§8, 12 |
| A3 | BK §§11, 12 |
| A5 | BK §§6, 13; CF §6 |
| A6 | CF §1 and every catalog entry |
| A7 | BK §11 |
| A11 | CF §§2.1, 3, 4, 8 |
| A13 (G-4E-1) | BK §15 |
| X1 | BK header |
| X2 | CF §1 |
| X3 (superseded by A1) | BK §12 |
| X4 | BK §§8, 12 |
| X5 | BK §§7, 11 |
| X6 | BK §§7-8 |
| X7 (superseded by the 12 §4 coverage record) | BK §11 coverage lines |
| X8 | CF §7 (side binding; block-input is hadoop-local, not policy) |
| X9 | BK §13 |
| X10 (reverted by A5) | BK §14 (a candidate cites every block that produced it) |
| X11 (= P2) | BK §14 |
| X12 | BK §11 |
| J04 consumption sentence | BK §16 |
| Catalog changes (exact conflict counts, scopes S/K/M, "seen", work.exactIdShared, NOT_APPLICABLE features) | CF §§2.7-2.8, 3, 4 |
| D4 (coverage-reducing run parameters) | BK §11 |
| P1-P4 | BK §14 |

**POLICY CHOICES (step 1).** Each is listed with its reason in BK §19 or CF §11.

- **PC-1:** If a name has one comma and nothing usable before it, the family is absent (NO_KEY for R1 and RW).
- **PC-2:** W1 with no title token is NO_KEY.
- **PC-3:** The first-author family comes from the author at position 0 only. If that author has no family, W3 is NO_KEY and `authors.firstFamilyEqual` is MISSING.
- **PC-4:** Outcome order is: empty key set, then the count bound (CONTEXT_KEY_OVERFLOW / TOO_MANY_KEYS), then KEY_TOO_LONG. Exactly one outcome per (subject, family, level).
- **PC-5:** keyCount for KEY_TOO_LONG is the number of keys withheld, which is all keys at that level.
- **PC-6:** W2 keeps repeated and digit tokens, in title order.
- **PC-7:** RW uses both doi and openalex-work; WX uses doi only. Namespace components are fixed literals.
- **PC-8:** R1C coauthor families include one equal to the mention's own family; authors with no family are skipped.
- **PC-9:** An S-conflict's scope also requires a matching (sourceType, snapshot, recordId), following A-7.
- **PC-10:** Empty token and key sets count as PRESENT, with value 0.
- **PC-11:** title.tokenCount* counts distinct tokens.
- **PC-12:** title.tokensEqual compares ordered token lists.
- **PC-13:** The author key is `family|i1-or-_`.
- **PC-14:** coauthor.* is MISSING only when the mention's work has one author.
- **PC-15:** positionalFamilyEqualCount counts positions below the smaller team size where both families exist and are equal.
- **PC-16:** name.familyEqual is MISSING when a side has no family.
- **PC-17:** A g1 of exactly one code point makes firstGivenEqual NOT_APPLICABLE, even when the other side has no g1.
- **PC-18:** work.exactIdShared is computed as the intersection of the two works' work-namespace value sets.
- **PC-19:** Equal initials lists count as compatible.

**Conflicts between the planning records**

1. **Key-text wording.** 12:96 and 09:68 say every component is "a letter-or-digit token or `_`". Two things don't fit: W1 and W2 components are several tokens joined by spaces (03:61-62), and the RW namespace `openalex-work` contains `-`. I resolved this in BK §7 and PC-7.
2. **TOO_MANY_KEYS scope.** 12:102 says it applies to every family "except R1C"; 14:170 (A-15) says "except R1". I applied A-15. Behavior is the same either way, because R1's levels 0 and 1 each have one key.
3. **KEY_TOO_LONG keyCount.** 10:72 ("number of keys dropped, at least 1") was written for a model that drops only the long key. 12:102 and 09:41 withhold every key at that level. Resolved by PC-5.
4. **NO_KEY list.** The NO_KEY list in 09:32-36 and 12:99 does not mention W1 with no token. Resolved by PC-2.
5. **Counter invariant.** 11:115 leaves KEY_TOO_LONG out of the level-i parent invariant; 12:333 includes all outcomes. This is hadoop-engineer's to confirm.
6. **Superseded wording, already settled by precedence:**
   - The RW layout and the J04-group-based RX/WX in 03:55-56 (replaced by X6 and A5).
   - 06:4.7 "MISSING_BOTH" for affiliation and venue (replaced by NOT_APPLICABLE in 12:120).
   - 03 NO_NAME_KEY and NO_W3_KEY (replaced by NO_KEY).

The scratch reference files are leftovers in the session scratchpad (`/tmp/claude-1000/-home-namkhanh-ScholarChain/1b76a4f4-036b-4da3-8c62-e639f499e942/scratchpad/`): `ref.py`, `edge.py`, `ex.py`, `feat.py`, `names.py`. They are not deliverables and are outside the repository.
