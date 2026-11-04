# 4F step 2 consult C-ER: entity-resolution-engineer (CONFIRMED) (stored verbatim by the orchestrator)

The text below is copied from the agent's hand-back report, with the harness's indentation removed. Note: the agent remarks that `16` names the authority file `.md`; the file is `15-h2-decision-and-step2-order.txt`.

````text
## E1 answer: CONFIRMED. The v1 policies hold for the seven H2 types, under the conditions below. No v2 label is needed.

Letting `dblp-slice-v2` DBLP runs (article, inproceedings, proceedings, book, incollection, phdthesis, mastersthesis) into J05/J06 changes the population of subjects. It does not change any key or feature semantics in `blocking-key-v1` or `candidate-features-v1`. Neither policy reads record type or venue, and neither mentions editors. Every new input shape (zero-author works, single-author theses, very large teams, generic titles) already has a defined outcome in v1.

STATUS: COMPLETE
OWNER: entity-resolution-engineer
WORK ORDER: Phase 4F step 2, read-only consult C-ER item E1 (`phase-4f/16-step2-consult-orders.md:95-99`; `next-slice-4f/04-plan-addendum-1.md` B-11)
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: read-only `cat`, `sed -n`, `grep` and `ls` on the policies, the 4F plan and consult records, `modules/hadoop/src/main/scala/scholarchain/hadoop/{DblpFieldAssembly,DblpRecordParser,CandidatePublication,Candidate*}.scala` and `modules/core/src/main/scala/scholarchain/blocking/`. I did not read `datasets/cache/**` and used no network.
TEST RESULTS: none run. This was a read-only consult with no code change. `sbt check` was not run because it writes build output and the marker, and the order forbids writes.
VALIDATION RESULTS: I checked the policy text against the current J01 and candidate code (evidence below). Gold-set metrics (precision, recall, F1, coverage, unresolved rate) do not apply: Phase 4 makes no match decisions (blocking-key-v1.md:10, §14 "nothing is matched before Phase 5"), and I ran no gold-set evaluation.
ASSUMPTIONS: J01 under `dblp-slice-v2` follows the frozen 4F type rules (`next-slice-4f/01-plan.md:186-195`; H2 in `08`): editors are never authors, `school`/`publisher`/`series` are counted but not mapped, `recordType` is the tag, and the other R2/R3 field rules are unchanged.
RISKS:
- R-ER-1, coverage rather than semantics: about 48.7k editor-only proceedings and about 31.6k no-author or no-editor articles in the whole stream (`14` §2) become zero-author WORK subjects. They follow the defined rules: `FF` is `_`, W3 is NO_KEY (PC-3), `authors.firstFamilyEqual` is MISSING, and `authors.count*` is 0. Generic proceedings and front-matter titles will make W1/W2 blocks oversize more often (§12; §9 row "preface"). The per-type count S1 (C-DS) will measure this.
- R-ER-2: articles with very large teams will hit `CONTEXT_KEY_OVERFLOW` at R1C (§11, :277), and more DBLP mentions per author will raise the P2 overflow count. Both are defined outcomes that are counted and reduce published coverage. Neither is a semantics change.
- R-ER-3, for Phase 5: one paper can now appear as several DBLP works, for example a CoRR `article` plus an `inproceedings` version. Under P1 they never pair with each other, but each can pair with the same OpenAlex work. Record-type compatibility is explicitly Phase 5 policy (candidate-features-v1.md §5), so this needs the Phase 5 consult that is already required (blocking-key-v1.md §16).
- R-ER-4: whether raw DBLP for these types carries per-author affiliation is still unverified (G1, as already worded in G-4E-1). It does not affect any value, because the feature has no inputs.
MANUAL ACTION REQUIRED: none for E1. If the human wants the :125 rationale wording made wider, that is a separate entity-resolution-engineer order and not part of 4F. My recommendation is to leave the frozen file unchanged and record the scope note below in the 4F design record.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: orchestrator consolidation of the step-2 design, then code-reviewer. The conditions C1-C5 below should be frozen as invariants of the widened candidate gate.

## DESIGN ANSWERS

**E1. Confirmed. The v1 policies hold for all seven H2 types. No `blocking-key-v2` or `candidate-features-v2` label is needed.**

Policy evidence:
1. **Inputs ignore type and venue.** blocking-key-v1.md:34 lists `recordType`, `venueId` and `affiliationsRaw` among the fields not read. Keys are built only from `normalizedTitle`, `year`, `authors` (`position`, `normalizedName`), the single `SourceRef`, and J03/J04 values (:25-30). The policy states no type-specific rule anywhere. A grep of both policies finds "inproceedings" only at candidate-features-v1.md:125 and inside the G-4E-1 quotation at blocking-key-v1.md:327.
2. **Editors are not mentions.** Mention subjects are the `AuthorMention` values inside `authors` (blocking-key-v1.md:23). J01 fills `authors` only from direct `<author>` children (DblpRecordParser.scala:186), and the 4F rule keeps editors out of mentions, teams and pairs (01-plan:192; H2). So editors never become subjects and never enter `coFamilies`, `CK`, `AK` or `FF`.
3. **Zero-author works are already defined.** They produce no MENTION subjects. The WORK side falls under blocking-key-v1.md §9 row "No authors" (`_` for `FF`, W3 NO_KEY, PC-3) and candidate-features-v1.md §4 entry 3 (MISSING, `03:114`), with `authors.count*` and `authors.key*` PRESENT at 0 (PC-10). J01 v1 already accepts zero-author records (`checkAuthors` returns an empty vector, DblpFieldAssembly.scala:160-167), so this input was already legal under v1.
4. **Single-author theses are already defined.** With an empty `coFamilies`, R1C is NO_FALLBACK_KEY (:276), and `coauthor.*` is MISSING (PC-14).
5. **Article venues are not a v1 input (G-4E-1).** blocking-key-v1.md §15 (:327-329) states that v1 emits no venue key. `venue.equal` has "Inputs: none" and is always `NOT_APPLICABLE` (candidate-features-v1.md §4 entry 17). The journal-specific venue ID (`06` C-4) is still source-scoped, so G-4E-1's premise still holds.
6. **Affiliation.** At candidate-features-v1.md:125, the entry has "Inputs: none" and allows only `NOT_APPLICABLE`. Its value cannot vary with type. The sentence "DBLP `inproceedings` mentions carry no affiliation" is rationale and is narrower than the new input scope. It remains true for all seven types in what this policy consumes: J01 writes `affiliationsRaw = Vector.empty` for every DBLP mention (DblpFieldAssembly.scala:234), and v1 never reads that field anyway (:34). The second clause ("no cross-source affiliation normalization exists") is the deciding reason and is unchanged. Recommended scope note for the 4F record: "candidate-features-v1.md:125 rationale applies to every `dblp-slice-v2` accepted type; the entry's value and allowed status are unchanged."
7. **Record-type compatibility is excluded by design.** It is listed under "Not in the catalog … (Phase 5 policy)" (candidate-features-v1.md §5).
8. **Provenance stays distinguishable.** The candidate run records the upstream DBLP policy per role (CandidatePublication.scala:178), so v1-fed and v2-fed candidate runs can be told apart without changing the ER labels.

**Conditions (C1-C5). If any of them is broken, the confirmation lapses and a new label is needed:**
- C1. Editors (and `school`, `publisher`, `series`) never reach `authors` or a mention. Mapping editors to mentions would change what a MENTION subject is and would need consult plus a new label for both policies.
- C2. The work-v1 fields that v1 reads keep their meaning: `normalizedTitle` is still the `text-normalization-v1` folded title, `year` is unchanged, and `authors` are direct `<author>` children in document order with 0-based `position`.
- C3. The `candidate-side-v1` schema is unchanged (candidate-features-v1.md §7: `CandidateFeatures.binding` pins it). Adding `recordType`, venue or affiliation to a side would need `candidate-features-v2`.
- C4. No key or feature starts reading `recordType`, `venueId` or affiliation. Venue or affiliation keys are explicitly `blocking-key-v2` (G-4E-1). A type-compatibility feature is Phase 5 and would need a new feature label.
- C5. The gate change only widens the accepted DBLP label set to {`dblp-slice-v1`, `dblp-slice-v2`}. Records keep `blocking-key-v1` and `candidate-features-v1`, and the J05/J06 bounds and the P1-P4 texts are unchanged. Gate mechanics belong to hadoop-engineer (CandidatePublication.scala:176-181 and the `06` label-site list). They are not ER artifacts.

**What a v2 label would need (only if C1-C4 are broken, and outside 4F scope per B-11):** a new label, an entity-resolution-engineer policy order under `modules/entity-resolution/policy/**` that defines the new input (editor role, venue, affiliation or record type) with null and NOT_APPLICABLE rules, independent core and Python reference vectors, and a consult review before code-reviewer under the D1 path refinement in docs/agents.md.
````
