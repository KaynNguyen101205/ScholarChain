# Record 571: code-reviewer 5A-CR-SCORE: REQUEST_CHANGES (order 567)

Stored by the orchestrator. The reviewer was read-only and has no Bash. The orchestrator confirmed after the review that the reviewed files still hash to the record 566 values: 303a7bf1…, 6b408a46…, 75db436d…, 65ff102e….

## Found correct

- **Threshold arithmetic, re-derived independently:**
  - s(38)=0.93301, s(37)=0.92855, s(9)=0.65109, s(8)=0.63518, s(−9)=0.34891, s(−8)=0.36482;
  - all sensitivity-grid cells;
  - W ranges [−100, 80] for WORK and [−35, 55] for MENTION;
  - E1, E3, E5 and E7–E10 exact.
- **Determinism:** integer ratio tests; the single floating-point step never decides an outcome.
- **Features:** every referenced feature exists in candidate-features-v1 with the stated kind.
- **Contracts:** md2 member types fit (`Text.isToken` values, score in (0,1), never −0); X-14 is kept; the three new contracts are additive.
- **LLM schema:** closed; any invalid output becomes UNRESOLVED.
- **Requirement coverage:** R-B4..B10, R-E2..E6, R-G1..G5, R-X1 and R-X3 are specified. The timestamp is explicitly deferred to the run level. R-G6 is only partly covered.

## Findings (owner entity-resolution-engineer unless noted)

**MEDIUM**
1. The LLM-adjudication label is neither pinned by the scoring label nor accepted with it, yet its identities enter `inputDigest`, the md2 ID and provenance (MS:9-10; EV:212-213).
2. The "subjectKind wire token" in the digest preimages is ambiguous between `WORK`/`MENTION` and `WORK_WORK`/`MENTION_MENTION` (MS:279; LA:83).
3. Ordered comparisons on absent-capable features are undefined (MS:25-27 vs MS:74, 154, 159).
4. The "two positive groups" accept guard does not enforce the claimed "two strong, independent agreements" (MS:202, 243; DS:41). Example: no authors on either side, a 3-token equal title and a missing year give W=45, ACCEPTED.
5. The development-set disjointness test cannot be computed against SHA-256 digests (EV:194).
6. The cache key does not bind what the model is shown: the J01/J02 completion hashes, or the request bytes, are missing from `inputHash` (LA:82-88).

**LOW**

7. The stub's reason-code order is ambiguous (MS:216/222; LA:105).
8. Tier 2 does not block `initialsCompatible=0` (MS:138).
9. Advisory: same work, different slot, same name is accepted at pair level (homonymous coauthors). Add to the decision sheet.
10. A score on UNRESOLVED records versus RR §9 #5 (MS:208).
11. Pair review-queue items leak suggested answers through `rulesFired`/`reasonCodes` (MS:303-304).
12. The stub's `adj1:` references dangle, because no stub record is persisted (LA:90, 104, 114).
13. The R-G6 leakage guard is unspecified (EV:12, 235; MS:353).
14. Return-CSV label folding must be ASCII-only, since U+017F would fold to "S" (EV:33).
15. The 4e return file is miscited: it is the human's 24-pair file per records 168/169, not record 05 (EV:21).
16. Label-derived outputs are written into the human-owned gold directory (EV:127, 224 vs record 169 U2).
17. Precedence in the cluster-level mapping is undefined (EV:94-97).
18. Freeze-manifest gaps: J11 runs on b2 only; the development digest and zero-intersection counts are missing (EV:159-168, 214).
19. SD-8 overstates the protection of tracked error entries, which can be matched back to candidates (DS:116; EV §5).
20. Ownership gap: no author or path is named for the development-selection tool (EV:232; DS:149-150). Owner of the decision: human, with factory-engineer recording it.
21. Example inputs E2 and E6 are underspecified (MS:333, 337).

The REQUEST_CHANGES verdict rests on findings 1–6. There is no critical or high finding.

## Orchestrator note on finding 20

Precedent: the blind-package builder was authored by the orchestrator in `pool/`, which is excluded from commits, reviewed three times by code-reviewer and run once (record 545). The orchestrator proposes the same arrangement for the development-selection tool and lists it for human confirmation. It does not treat the gap as closed.
