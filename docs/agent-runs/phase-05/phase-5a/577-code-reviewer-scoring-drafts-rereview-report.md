# Record 577: code-reviewer 5A-CR-SCORE-2: REQUEST_CHANGES (order 576)

Stored by the orchestrator. The reviewer was read-only, with no Bash. The orchestrator confirmed after the review that the files still hash to the record 575 values: 80029ab8…, fc8ef6fe…, 40156f2b…, 238f0fa6….

**Status of review 571's findings:**
- 19 of 21 CLOSED, with file:line evidence; the reviewer re-checked the framed preimage lengths against `IdHash.scala`.
- 4 is PARTIAL (see N1).
- 20 is correctly recorded as pending human confirmation.

**Re-derived:** the boundary scores, grid cells, W ranges, examples E1/E2/E5–E12, the accept set (the MENTION part is exact), SD-2's claims, the SD-12 shortfall arithmetic and SD-13's code citations.

## New findings (owner: entity-resolution-engineer)

- **N1, MEDIUM (MS:197, 209; DS:33).** "Supporting group" tests the group sum, so AUTHORS can reach G_S = 10 from two +5 hints (Jaccard 2/3 plus equal team size), with no author agreement.
  - Example: a WORK pair with an equal 5-token title, missing year and missing first family gives W = 50, ACCEPTED PROBABILISTIC (0.9697).
  - −10 + 15 + 5 also "supports".
  - The rationale and the rule disagree.
  - Fix: either state the group-sum semantics and its consequences, or define AUTHORS support as containing FIRST_FAMILY_EQUAL or AUTHOR_J_GE_80, then re-derive §6 and the ablation.
- **N2, LOW (MS:258).** The "in practice" gloss is false (W = 43 accepts with no equal year). Delete it or correct it.
- **N3, LOW (EV:203-206).** The planted-overlap negative control cannot show a refusal, because exclusions (a)–(c) remove the planted keys first. Run the step-3 check on a planted list through a control-only entry, and separately show that the exclusions work.
- **N4, LOW (MS:325).** The queue item's `provenance` is undefined. Copying `modelVersion`/`promptVersion` would reveal band routing. Define it with the producer = the queue job, null model/prompt, and the two SourceRefs.
- **N5, LOW (EV:260).** The L1 scan omits `modules/rag`. Scan every module except `modules/entity-resolution`.
- **N6, LOW (EV:229, 244-252).** No owner for the development diagnostics, and no stated place where they can read the development membership.
- **N7, LOW (LA:122 vs 96; live path only).** The cache recompute rule is undefined for entries that belong to other candidate runs and for append-only history. Bind the cache completion to one candidate run and to the Dc upstream hashes.
- **N8, LOW (LA:60, 98).** The provenance-v1 members of the recomputed stub record are unspecified.
- **N9, LOW (MS:9-10, 410; EV:170).** The `PENDING-LA-ACCEPTANCE` literal appears three times. The placeholder check must read only the "Inputs, pinned" row.
- **N10, LOW.** Small corrections:
  - MS:21: position.* is also read in §5.1;
  - EV:21/201: give the full 4e digest or its source, and the source of the 24's K/P under A-2;
  - EV:175: state that no candidate ID enters the manifest;
  - EV:136: also refuse the gold-directory root;
  - MS:9: pin the md2 and other contracts by commit or file SHA-256, not "working tree of 4aec9756".

The REQUEST_CHANGES verdict rests on N1 alone; there is no critical or high finding.
