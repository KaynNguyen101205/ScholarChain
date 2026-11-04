# Phase 4D frozen design, addendum 1 (orchestrator)

This addendum answers design review 02 (`09`). That review confirmed that `08` resolves every finding of `07`. The frozen design is now `08` together with this addendum, and **where they differ, this addendum wins**. All rulings are inside the human's order `00`.

## N1: §3 and §4 of `03` still apply

Correction to `08` §1 line 11. It should read: "`03` §0 to §7 apply, **with §3 and §4 as amended below and in `08` §1**." The following rules of `03` are therefore in force, and are stated here explicitly.

**Both records:**
- the field `subjectKind`, equal to `primarySubject(namespace)`;
- the closed core method `applies(kind, namespace)`;
- a subject-kind mismatch under one key is a **create and decode failure**, not a conflict.

**Group:**
- Members are strictly ascending by `observationId`, compared under `UnsignedUtf8`, and so distinct.
- `memberCount >= 2` and `subjectCount >= 2`.
- When inline:
  - `members.size == memberCount`;
  - the distinct member `subjectId` count equals `subjectCount`;
  - `provenance.sources` equals the distinct member SourceRefs, sorted by (sourceType, snapshot, recordId) under `UnsignedUtf8`;
  - the digest is recomputed and checked.
- When oversize:
  - `members = []` and `provenance.sources = []`;
  - `sourcesPointer = observations-by-group:<eig1>`.
- `memberDigest = "sha256:" + hex(SHA-256(IdHash.preimage("scholarchain.exact-identifier-group-members", "v1", sorted distinct observationIds)))`. Core provides the vector function and the incremental `ExactMemberDigest.Builder`, which refuses input out of order.
- The ID is `eig1:H(namespace, normalizedValue, memberCount, memberDigest)`, with the tag `scholarchain.exact-identifier-group`.

**Conflict:**
- `observationCount >= 2`.
- `memberDigest` uses the tag `scholarchain.exact-identifier-conflict-members` over its sorted, distinct observation IDs.
- The ID is `exc1:H(kind, namespace, sourceType, snapshot, recordId|"", subjectId|"", normalizedValue|"", observationCount, memberDigest)`, with the tag `scholarchain.exact-identifier-conflict`.
- A conflict never removes a group, and no winner is ever chosen.

## N2: counts and scope scalars, per kind

| Kind | Counts | Scope scalars present | Scope scalars None |
|---|---|---|---|
| `MULTIPLE_VALUES_ON_SUBJECT` | `subjectCount = 1`, `recordCount = 1`, `valueCount >= 2` | `recordId`, `subjectId` | `normalizedValue` |
| `KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT` | `valueCount = 1`, `recordCount >= 2`, `subjectCount == recordCount` (WORK subjects are their records' own works) | `normalizedValue` | `recordId`, `subjectId` |
| `KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD` | `recordCount = 1`, `valueCount = 1`, `subjectCount >= 2` | `recordId`, `normalizedValue` | `subjectId` |

**When the record is inline:**
- A present scalar repeats as the only member of its list: `subjectIds = [s]` and `normalizedValues = [v]`.
- The lists are complete, sorted and distinct, and their lengths equal their counts. There is **no `recordIds` list**. `recordCount` is checked by deriving each listed subject's record:
  - for a WORK subject, from `workId`;
  - for a MENTION subject, from the observation provenance, which Hadoop guarantees. Core checks only the counts the record itself carries.
- `provenance.sources` holds exactly the distinct `SourceRef(sourceType, snapshot, recordId)` of the involved records, sorted.

**When the record is oversize:**
- `observationIds = []`, `subjectIds = []`, `normalizedValues = []` and `provenance.sources = []`.
- The scope scalars and the counts stay.
- `sourcesPointer = observations-by-conflict:<exc1>`.

## N3: MISSING_KEY and MENTIONS_WITHOUT_IDENTIFIER measure DBLP only

J03 consumes only J02 `assertions`, so an OpenAlex work or mention with no assertion is invisible to it. The counters are therefore defined as follows:
- **`MISSING_KEY`** counts DBLP works with no eligible WORK-namespace observation;
- **`MENTIONS_WITHOUT_IDENTIFIER`** counts DBLP mentions with no eligible MENTION observation.

**For OpenAlex, neither value is measured by J03.** Missing and null OpenAlex IDs are already counted by J02's field tallies, for example `FIELD_NULL_AUTHOR_ID` and `FIELD_MISSING_IDS_*`. JOBS.md states this. The claim "0 by construction, asserted" in `08` §3 is withdrawn.

## N4: exact split of DBLP link counters

| Condition | Counter |
|---|---|
| `lexicalDoi` is Right and `hasDoiShape` is true, but `normalize(Doi)` is None (for example, longer than 512) | `NOT_NORMALIZED_DOI` |
| Any other DBLP link with no DOI result | `DBLP_LINKS_NOT_DOI` |

## N5: the counter catalog

**`ScholarChainIngest` stays.** Its counters:
- `INPUT`, `ACCEPTED`, `REJECTED`;
- `DUPLICATE`: one per **extra** observation of the same key on the same subject, so n observations count n − 1. It is counted in J04;
- `CONFLICT`: one per conflict record, counted in J04;
- `MISSING_KEY`, as N3 defines it;
- `SCHEMA_FAILURE`, expected 0, because it is a FAILED reason.

**J03 invariant.** The `DUPLICATE` term in `04` §8 is replaced: mapper observations = `PUBLISHED_OBSERVATIONS` + `IDENTICAL_REPEAT`.

**J04 bounds.**
- `maxGroupObservations` is the `memberLimit`. It bounds both the observation buffer of a group or key-scoped conflict and the distinct-value buffer of a subject.
- `maxSubjectObservations` and `maxMemberBytes` (from `04` §4) are **dropped**, together with the dropped `group-members` output.
- J03 keeps `maxGroupValues` and `maxGroupBytes` per observation key.

## N6: TaskSignal and failure precedence

**TaskSignal.** The `kind` of `TaskSignal` is a String (`JobSupport.scala:250-291`), so `INTEGRITY` is a constant in the new identifier files. **`JobSupport.scala` stays byte-identical.** The sentence in `08` §6 allowing an additive JobSupport edit is withdrawn.

**Precedence.** When an `INTEGRITY` signal and a bound signal both arrive, **`INTEGRITY` wins**. The outcome is FAILED with the integrity reason. The reason: an upstream integrity failure makes the bound breach meaningless. This deliberately differs from the DBLP driver's bound-first order, which stays unchanged for DBLP. A module test pins this precedence.

## N7: I-G17 seam

The seam throws a dedicated test throwable `SimulatedFatalError extends LinkageError`, which `NonFatal` does not catch. It is raised after the commit and before the outcome write. The test catches it outside `IdentifierPipeline.run`, and afterwards asserts two things: public `openIdentifier` refuses, and the test JVM is still usable for the next case.

## N8: names

- **`identifier-run-completion-v1`** `upstreams[*]` gains `policyVersion` and `evidenceClass`. The list stays strict, sorted and exact.
- **The `policyVersion` label for J03 and J04 output is `exact-identifier-v1`.**
