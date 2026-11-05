# 4G-C6: final review 01 (REQUEST_CHANGES), orchestrator rulings, record corrections, repair orders

**Order:** `31`. **Verdict: REQUEST_CHANGES** (1 MEDIUM, 1 LOW, 5 INFO). All findings are DEFENSIVE-only. **None changes the 28 OBSERVED outputs, C5, or preservation.**

## Confirmed by the reviewer

- **The hash chain:** C1, C1-T, C2, the samples and the capture tooling are unchanged since their records. The c6 diff is empty.
- **Scope:** the closed list. OpenAlexWorkAssembly, SourceBundle, SourcePublication, every DBLP, Candidate and Identifier file except the pin line, the build, the ER policy and the existing expectations are byte-unchanged.
- **The design:**
  - the catalogs are literal: 42 counters and 106 tallies, guarded;
  - the year rule has no fallback, and `YEAR_ONLY_IN_PUBLISHED_DATES` is implemented and tested;
  - the visit order is right; the excerpt is `""`;
  - the snapshot refusal is enforced before any write;
  - dispatch, `venues` for CROSSREF only, `openSource` and `openSourceEvidence`, the pin, R-C4-1 and R-C4-3.
- **Tests:** T-R1 to T-R8 are present and meaningful. The re-targets keep their intent.
- **C3 interpretations 1 and 3-6 are accepted.** Interpretation 2 was superseded by R-C4-2.
- **Claims** stay within the cohort, and the H-G1 and H-G3 limitations are in JOBS.md:725-730.

## Rulings

**R-C6-1 (finding 1, MEDIUM): `authenticated-orcid` never rejects.**
- `16` §2 says explicitly "Tallies only … Never rejects, never mapped". That specific rule governs the general "any text field" rule of `16` §2 / R-C4-2.
- **Orchestrator error, disclosed:** the R-C4-2 field list in record `29` did not name `authenticated-orcid`. My relay messages to hadoop-engineer and test-engineer for C3-R1 and C4-R1 added "authenticated-orcid when a string". That is how the departure entered the code and the tests.
- **Corrected rule:** a string `authenticated-orcid` value containing U+0000 or an unpaired surrogate is **not a reject**. It counts `AUTHENTICATED_ORCID_UNREADABLE`, as any other non-boolean value does, and is never mapped.

**R-C6-2 (finding 2, LOW): ORCID control characters before blank.**
- `17` §10, with the confirmation in `30`: an ORCID with any control character is INVALID_TEXT. The order is wrong type, then invalid text, then the field's own reason.
- So `"\t"` or `"\u001f"` is INVALID_TEXT, never `FIELD_BLANK_ORCID`. The invalid-text test runs before the blank test.

**Finding 3 (INFO):** the ORCID INVALID_TEXT and MALFORMED_FIELD adversarial assertions must check the exact path `author[0].ORCID`. test-engineer.

**Finding 7 (INFO):** the title of `SourceGateSpec.scala:87` becomes "a source other than OPENALEX or CROSSREF". This is a test-title-only addition to the closed list. hadoop-engineer.

## Record corrections (records `22` and `28` are not rewritten)

**Finding 4:** in `28`, T-R7's "with empty excerpts" applies only to the **CROSSREF-over-OpenAlex-file** case, 5 MISSING_ID rejects with `""` excerpts. The **OPENALEX-over-part-01** case (28 MISSING_ID) keeps OpenAlex excerpts, and `CrossrefDispatchSpec` asserts that they are non-empty.

**Finding 5:**
- n6's precondition was checked after the fact (orchestrator, observed). `c0-baseline`, the tree n6 ran on, has **0** natural unclassified run-tree files, so the `18` §3 injection fallback was required.
- `c0-demo-baseline` has 3 natural unclassified files (`CandidateCapJob/side-input/overflow-set.jsonl` in candidate-a, -a-r1 and -b). The strict tool byte-compared them in C5 and C5-2 with 0 problems. The 4F tool would have skipped them.

**Finding 6:** `git diff --quiet -- modules/spark` is clean, and there are 0 untracked files under `modules/spark` (orchestrator, observed). This is evidence for "Spark unchanged" that the C6 hash path set does not cover.

## Repair order 4G-C3-R2 (hadoop-engineer)

**Change, and nothing else** (anything else is BLOCKED-ON):
- `CrossrefWorkAssembly.scala`: R-C6-1, so `authenticated-orcid` never rejects (U+0000 or a surrogate string counts AUTHENTICATED_ORCID_UNREADABLE); R-C6-2, the ORCID invalid-text test before blank;
- JOBS.md :686 (remove authenticated-orcid from the INVALID_TEXT list) and :701 (keep "never a reject"), consistently;
- the `CrossrefTextRepairSpec.scala:133-135` expectation becomes "accepted, plus AUTHENTICATED_ORCID_UNREADABLE";
- tests for R-C6-2 (`"\t"` and `"\u001f"` give INVALID_TEXT);
- the `SourceGateSpec.scala:87` title.

**Gate** c3r2-focused (`hadoop/testOnly scholarchain.hadoop.*`) in `modules/hadoop/target/4g/c3-r2`: exit 0.

## Repair order 4G-C4-R2 (test-engineer, after C3-R2)

**Change, and nothing else:**
- `CrossrefFieldAdversarialSpec.scala:1357-1367`: the `authenticated-orcid` case becomes "accepted, AUTHENTICATED_ORCID_UNREADABLE, never a reject" (R-C6-1). This **corrects** an expectation that came from an orchestrator error; it is not a weakening;
- add R-C6-2 cases (`"\t"`, `"\u001f"` give INVALID_TEXT at `author[0].ORCID`);
- tighten finding 3's ORCID path assertions to the exact `author[0].ORCID`.

**Gates** c4-focused-3 and c4-check-3 in `modules/hadoop/target/4g/c4-3`: both exit 0.

**Then (orchestrator):** C5-3 re-runs, the C6-2 final check, and a delta re-review.
