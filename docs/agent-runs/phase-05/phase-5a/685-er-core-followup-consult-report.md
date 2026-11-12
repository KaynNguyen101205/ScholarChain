# Record 685: entity-resolution-engineer 5A-ER-CORE-CONSULT-2 (order 684): CONSULT-CHANGES

Stored by the orchestrator. The consult was read-only. All five input hashes match order 684.

## Findings

1. **MEDIUM, domain-engineer: the check-3 refusal is too narrow.** The fault is in ER's own reading 1 (record 673).
   - **The rule.** candidate-features-v1 defines the second exact-ID flag "as entry 6/9". It has the same inputs and the same MISSING-by-side rule, so the two flags of a kind always share a status.
   - **What MS requires.** MS §9 item 3 therefore already requires INVALID_FEATURE_LIST for every one of these:
     - PRESENT with MISSING_*;
     - unequal MISSING_* statuses;
     - both PRESENT with a sum other than 1.
   - **What the code does now.** It admits mixed pairs. A PRESENT 0 / MISSING_* pair passes tier 1 with a false DOI_ABSENT or ORCID_ABSENT code and can be ACCEPTED in tier 2 or 3, which breaks the SD-3 guarantee. This happens only for corrupted or nonconforming candidate files.
   - **Change.** The two flags must have equal status, and if both are PRESENT their sum must be 1. Anything else is Left INVALID_FEATURE_LIST.
   - **Tests.** Mixed-status cases in both kinds. The test at MatchScoringV1Spec ~1314–1337 changes to expect refusal.
   - **Fixtures.** MatchingFixtures defaults both flags to MISSING_BOTH, so one-flag overrides build lists the catalog does not allow. The fixtures must set both flags together.
   - **Vectors.** Regenerate them if any contain mixed lists.
   - **test-engineer's reference** must adopt the refusal.
   - **MS text:** unchanged.
2. **CONFIRMED:** the WORK_WORK queue-item rule matches MS §8.
3. **CONFIRMED:** `workTier1` and `mentionTier1` keep the rules, order, codes and path of MS §3.1 and §4.1.
4. **Tests confirmed. One LOW comment fix for domain-engineer:**
   - The comment at MatchScoringV1Spec ~936–939 says W = 8 is unreachable for WORK. It is reachable: W ≡ 0 or 3 (mod 5), and the spec itself reaches POINTS=8 at ~1090.
   - Unreachable values: WORK 9, −8 and −9; MENTION 8, 9, −8 and −9.
   - Record 683 has the same slip. Corrected below.

## Successor-revision clarifications

These go to the human with the other successor items. None changes behavior.

- **(a)** The thresholds and tier-1 clauses are normative over every integer W. Conformance is shown at group level, because some boundary values cannot occur.
- **(b)** The §4.1 gloss "(so NAME > 0 and W > T_R)" follows from the v1 weights. "Otherwise" is the normative rule.
- **(c)** EV §6: a grid value that W cannot reach gives the same result as the nearest reachable value. Identical cells are not separate sensitivity evidence. Examples for WORK: T_L 9 ≡ 10, A 26 ≡ 28, R −9 ≡ −10.
- **(d)** MS §9 item 3 states the flag-pair rule explicitly.
- **(e)** The MS §11 header says that features not listed take catalog-consistent values; in particular, the paired flag is the complement.

## Advisory for the human

MS §9 item 3, read literally, also covers relations between other catalog entries, for example inter ≤ union and the status agreement of inter/union pairs. A corrupted inter > union passes the J tests. Two options:
- a later domain order adds a closed list of these checks; or
- the successor revision limits check 3 to entry-level validity plus the exact-ID flag pair.

ER does not block on this.

## Correction to record 683

The values that features cannot reach are WORK 9, −8 and −9, and MENTION 8, 9, −8 and −9. W = 8 can be reached for WORK.
