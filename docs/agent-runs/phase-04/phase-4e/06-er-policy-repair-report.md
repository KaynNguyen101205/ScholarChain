# 4E step 1 repair: entity-resolution-engineer report for 4E-ER-POLICY-2 (stored verbatim by the orchestrator)

Copied from the agent's hand-back report. The harness's indentation was removed. The orchestrator recomputed both SHA-256 values and the line counts with `sha256sum` and `wc -l`, and they match. `grep -c producible` is 0 for both files.

````text
I fixed F1 to F4 in the two policy documents only. Ready for code-reviewer re-review. Every §10/§17 `rootKeyText` example matches a scratch implementation of the shape rules, and the table, sort-order and banned-word checks pass. I accept option (b) as policy, so this is not BLOCKED-ON.

STATUS: COMPLETE
OWNER: entity-resolution-engineer
WORK ORDER: 4E-ER-POLICY-2, /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4e/05-er-policy-repair-order.txt (bounded repair of step 1 for 04-code-reviewer-policy-report-01.md F1-F4). Documents only. Build variants: none directly. The rules stay within what core (Scala 3) and core212 (Scala 2.12) accept, and JDK 17 APIs only.
FILES CREATED: none
FILES MODIFIED (no other path written; scratchpad leftovers are outside the repository):
  /home/namkhanh/ScholarChain/modules/entity-resolution/policy/blocking-key-v1.md      427 lines  sha256 ce9ff02c53a68493f382eb6bfa03b13f1cf09bac27f3a9cae6c2553ea69bd142
  /home/namkhanh/ScholarChain/modules/entity-resolution/policy/candidate-features-v1.md 326 lines  sha256 555de7541b8f5fecac816937eef93baca174bc4dd4cdd8cbb00c4c96a29201d4
  Both files end with LF and have no trailing whitespace.
COMMANDS RUN (all exit 0):
  - Read the review and the repair order; grep and sed -n to inspect lines.
  - Edits made with the Edit tool, an inline python3 -I replacement script (every target asserted to occur exactly once), and sed -i (removed one whitespace-only line I had introduced; updated both Status lines).
  - Scratch shape-only rootKeyText checker (root.py in the session scratchpad, python3 -I, unicodedata 15.0.0). All 21 BK §10/§17 cases gave the result the document states.
  - Table column-count check, catalog sort and banned-word check, and an inventory of the PC numbers.
  - grep for trailing whitespace, tail -c1, wc -l, sha256sum, git status --porcelain.
  - git status shows only the expected paths: modules/entity-resolution/policy/, next-slice-4e/, phase-4e/, and docs/agents.md, which I did not touch.
TEST RESULTS: none run (documents only; no sbt by order).
VALIDATION RESULTS:
  - Precision, recall, F1, coverage and unresolved rate: N/A. Phase 4 makes no decisions, no gold set exists, and no gold-set evaluation was run.
  - Every table row has its table's column count.
  - The catalog is still 22 MENTION and 18 WORK entries in UTF-8 byte order.
  - No feature name contains a banned word.
  - The word "producible" no longer appears in either document.
ASSUMPTIONS:
  - JDK 17's Character and Normalizer implement Unicode 13.0. This rests on the orchestrator's observation and the reviewer's citation of the Java SE 17 docs; I did not run a JDK.
  - Same General Category plus the same singleton NFD per code point is enough for NFC agreement as well. The reason is Unicode normalization stability: decompositions and combining classes of assigned characters never change. Any character newly assigned after 13.0 is Cn in 13.0, so its category already differs and the harness catches it.
RISKS:
  - On this machine, Python 3.12 (Unicode 15.0) and JDK 17 (Unicode 13.0) disagree on every code point assigned in 14.0 or 15.0. Vectors that contain one will fail the gate by design. Test-engineer's vectors should hold only code points whose data agree, and the harness proves that per code point.
  - The reviewer's carried risks stand: Indic Mc splitting next to R-6, and RW openalex-work blocks that produce no pairs (PC-7).
MANUAL ACTION REQUIRED: The human confirms PC-11 (flagged in CF §11) and should see PC-20 to PC-22. All other choices are as before; the reviewer judged them Accept.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: code-reviewer re-review of both documents. Steps 2a and 2b start only after APPROVE.
````

**Changes by finding (current line numbers)**

- **F1 — Unicode tables (BK):**
  - BK:14: the identical-bytes claim is now conditional on §2's Unicode rule, and a disagreement fails the gate instead of shrinking the comparison.
  - BK:39-45 is a new "Unicode version: 13.0" block:
    - **Definition:** UCD 13.0 General Category plus the NFD/NFC normalization data, which is the pinned JDK 17's data.
    - **Core obligation (domain-engineer):** record the JDK version and its Unicode version. Changing that Unicode version needs a new label or a recorded ER consult.
    - **Reference obligation (test-engineer):** record the category and canonical decomposition (NFD of the one-code-point string) for every distinct code point in the input, NFD and NFC forms, plus its own Unicode version.
    - **Harness obligation, on the JDK:** assert each recorded value equals `Character.getType` and the `Normalizer` NFD. Any difference fails. Nothing may be skipped or filtered, and a missing record also fails.
  - BK:46 classes now come from Unicode 13.0.
  - BK:55-56: the Python and NFD/NFC bullets are tied to the obligations, and the old line 49 ("both record their version") is gone.
  - BK:185 is a new §9 row for U+31350: under v1 it is Cn, giving `R1|li|_`, and a 15.0 reference fails the gate.
  - BK:391 is a new §18 source-map row.
- **F1 — consequence pointer (CF):** CF:41 now says the BK §2 Unicode obligations bind every feature. This is an addition beyond the order's named lines; it changes no rule, it only states the consequence.
- **F2 — rootKeyText domain (BK):**
  - The old "producible" paragraph is replaced by BK:211-258, one shape-only definition with these checks:
    - family;
    - level ≤ lastLevel;
    - splitting rules, including the RX/WX prefix and the RW split at the fourth `|`;
    - tag;
    - component classes TOKEN, TLIST, S (1-3 tokens), CP, YEAR, NS, VALUE (non-empty) and X-or-_;
    - a layout table for all 14 family-and-level pairs.
  - An explicit NOT-checked list: stopwords, letter presence, bt invariance, year range, identifier grammar, and consistency between components.
  - BK:361-380 (§17): one more positive example (RW), the reviewer's six inputs with their shape-only results, and nine no-value cases (including the old wrong-tag case):
    - `R1F|0001|_` gives `R1|0001|_`
    - `W3T|smith|2019|the` gives `W3|smith|2019`
    - `W2A|a b c d|smith` has no value
    - `W1Y|müller|2019` gives `W1|müller` when precomposed, and has no value when decomposed
    - `W1Y|x|0999` gives `W1|x`
    - `RX|orcid|abc` gives itself
  - BK:398: the §18 row is updated.
- **F3 — unmarked choices:**
  - (a) PC-20 marked at CF:50, 144, 188. The CF:294 citation now reads "Name tokens: `03:100`. Title tokens: no source states set or multiset; PC-20". Listed at CF:325.
  - (b) PC-21 marked at CF:132, listed at CF:326.
  - (c) PC-22 marked at BK:118 (PC-7 is also marked at BK:119), listed at BK:427. CF:308 now points to it.
- **F4 — PC-11:** kept, at CF:311-316. Reasons:
  - The counts are grouped with inter and union over the same set TT, so the four numbers describe one Venn diagram (inter ≤ count ≤ union, and countL + countR = inter + union).
  - The list length would only add repeat information that no other v1 title feature uses.
  - It is flagged for human confirmation. Switching to `|titleTokens|` would touch only entries 12 and 13.
- **Other edits:** both Status lines (BK:7, CF:7) now say "as repaired by 4E-ER-POLICY-2". This is not a rule change.

**Full POLICY CHOICES list**

- PC-1: a name with one comma and no token before it has no family, so NO_KEY for R1 and RW.
- PC-2: W1 with no title token is NO_KEY.
- PC-3: the first-author family comes from position 0 only; if absent, W3 is NO_KEY and `authors.firstFamilyEqual` is MISSING.
- PC-4: outcome order is empty key set, then the count bound, then KEY_TOO_LONG; one outcome per (subject, family, level).
- PC-5: keyCount for KEY_TOO_LONG is |K|, all keys withheld.
- PC-6: significant tokens keep repeats and digit tokens, in order.
- PC-7: RW uses doi and openalex-work, WX uses doi only; namespace components are fixed literals.
- PC-8: coauthor families include the mention's own family when a coauthor has it, and skip authors with no family.
- PC-9: S-conflict scope also requires the matching (sourceType, snapshot, recordId).
- PC-10: empty token and key sets are PRESENT, with value 0.
- PC-11: `title.tokenCount*` counts distinct tokens (kept; for human confirmation).
- PC-12: `title.tokensEqual` compares ordered lists, repeats included.
- PC-13: the author key is `family|i1-or-_`; an author with no family has no key.
- PC-14: `coauthor.*` is MISSING only when the work has team size 1.
- PC-15: `positionalFamilyEqualCount` counts positions below the smaller team size where both families exist and are equal.
- PC-16: `name.familyEqual` is MISSING when a side has no family.
- PC-17: a one-code-point g1 makes `firstGivenEqual` NOT_APPLICABLE, even when the other side has no g1.
- PC-18: `work.exactIdShared` is the intersection of the two works' WV sets.
- PC-19: equal initials lists count as compatible.
- PC-20: title tokens are compared as distinct sets (TT) in every inter and union.
- PC-21: `name.familyEditDistance` is MISSING by side when a side has no family, checked after the 128-code-point NOT_APPLICABLE rule.
- PC-22: the T and S token-list components are exempt from the 12:96 single-token wording.

No other rule changed. Leftover scratch file from this round: `/tmp/claude-1000/-home-namkhanh-ScholarChain/1b76a4f4-036b-4da3-8c62-e639f499e942/scratchpad/root.py`, next to the earlier ones.
