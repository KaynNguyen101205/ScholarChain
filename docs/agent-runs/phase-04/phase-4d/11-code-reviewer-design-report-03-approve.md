# code-reviewer design report 03, 4D-DESIGN-REVIEW-3, APPROVE (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
VERDICT: APPROVE

Addendum 10, read with 08 §1 and 03 §3 and §4, gives domain-engineer complete and consistent field lists and rules for `exact-identifier-group-v1` and `exact-identifier-conflict-v1`. N1 to N8 close as stated. Nothing in 10 contradicts 08, 03 or 04: the order of precedence (10 over 08 over 03 and 04) settles every place where they differ.

Four LOW items remain, three of them contract-level (C1 to C3). None blocks. They can go straight into domain-engineer's C5 work order, with no further design round.

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4D-DESIGN-REVIEW-3. A text check of /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4d/10-frozen-design-addendum-1.md against my report 09.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used Read and Grep only.
TEST RESULTS: not applicable

VALIDATION RESULTS:

1. Contract field lists (N1, N2): complete and consistent.

Group:
- The fields are those of 03 §3, plus `subjectCount` and each member's `sourcePath` (08 §1).
- Rules: a group exists only with at least 2 distinct subjects; `oversize` counts observations; members are strictly ascending by `observationId`.
- Inline: the distinct subject count equals `subjectCount`, `provenance.sources` is the sorted list of member SourceRefs, and the digest is recomputed.
- Oversize: `members = []`, `sources = []` and a pointer.
- The digest tag and the `eig1` formula are stated explicitly (10 lines 14-26).

Conflict:
- Every field and count is defined: the scope scalars, the four counts, `memberLimit` and `oversize`, the three lists, the digest tag and the `exc1` formula.
- The per-kind table (10 lines 36-40) agrees with 08's scope table and with 03 §4's shapes, and its None scalars match the `|""` terms of the `exc1` formula.
- The inline rule "the scalar repeats as the only member of its list, and each list's length equals its count" is consistent for all three kinds.
- `recordCount` can be checked at rest in every case:
  - `KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT` covers WORK namespaces only, so each record comes from its `workId`, which is `<namespace>:<recordId>` (StableIds.scala:48-53);
  - every MENTION-subject kind has `recordCount = 1` and a `recordId` scalar.

2. N3 to N8 close as stated.
- N3: the counters now cover DBLP only. The cited J02 tallies exist as generated names: FieldTally `FIELD_NULL_<F>` and `FIELD_MISSING_<F>`, with `AUTHOR_ID` and `IDS_*` (SourceCounters.scala:115-151, 231-233). As 10 says, they are tallies, not counters.
- N4: the two DBLP link counters split every link with no DOI result between them, with no overlap.
- N5:
  - DUPLICATE counts n-1 for n observations, and CONFLICT counts one per conflict record.
  - The J03 invariant now uses IDENTICAL_REPEAT.
  - The buffers stay bounded: the distinct values of an inline record, and its subjects, number at most its observations, which are at most `memberLimit`.
- N6: confirmed. `TaskSignal.kind` is a String (JobSupport.scala:250), so JobSupport.scala can stay byte-identical. Putting INTEGRITY first applies only to the new identifier driver.
- N7: `NonFatal` does not match a `LinkageError`, so the seam works as described.
- N8: closed.

LOW items for the domain-engineer work order:
- C1, LOW, CONTRACT-LEVEL. The `sourcesPointer` of an inline group or conflict must be None. `Provenance.validate` accepts both sources and a pointer together (SourceRecords.scala:66-72), so the C5 rules must forbid it.
  - Failure case: an inline group carrying a stray `observations-by-group:` pointer would pass validation.
- C2, LOW, CONTRACT-LEVEL. Group and conflict provenance should follow the observation's rule: `policyVersion` required (`exact-identifier-v1`, from N8), and `modelVersion` and `promptVersion` None. 03 states this only for the observation, and `Provenance` makes `policyVersion` optional (SourceRecords.scala:75).
- C3, LOW, CONTRACT-LEVEL. Three smaller rules:
  - `sourceType` on groups and conflicts must be a dataset source with a work namespace, as `singleSource` requires for assertions.
  - For `MULTIPLE_VALUES_ON_SUBJECT` on `doi` or `openalex-work`, core should check that `subjectId == workId(sourceType, recordId)`.
  - The sort order of a conflict's `provenance.sources` should be stated as the group's: (sourceType, snapshot, recordId) under `UnsignedUtf8`.
- H1, LOW, owner hadoop-engineer. J03's `ScholarChainIngest/MISSING_KEY` means "a DBLP work with no eligible WORK identifier". J01's counter of the same name means "a record with no DBLP key" (DblpCounters.scala:24). JOBS.md must define the counter separately for each job.

ASSUMPTIONS: I checked only what 10 cites, plus Provenance validation and the J01 MISSING_KEY counter.

RISKS: if C1 and C2 are not given to domain-engineer, provenance rules for groups and conflicts that are weaker than intended may enter v1.

MANUAL ACTION REQUIRED: none new. The conflict kinds go to the human at acceptance (08).

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none

NEXT GATE: domain-engineer implements C5 with C1 to C3 included, then gate `c1` (`sbt check` on core and core212). After that comes test-engineer's gate `t1`.
````
