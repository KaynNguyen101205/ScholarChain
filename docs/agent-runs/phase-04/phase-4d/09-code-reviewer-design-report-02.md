# code-reviewer design report 02, 4D-DESIGN-REVIEW-2, REQUEST_CHANGES (N1-N8) (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
VERDICT: REQUEST_CHANGES

08 resolves every finding from report 07. But three new MEDIUM gaps need a short text amendment to 08 before domain-engineer starts; no redesign is needed. Two of them (N1, N2) are contract-level.

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4D-DESIGN-REVIEW-2, a delta re-review of /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4d/08-frozen-design.md against report 07
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used Read and Grep only.
TEST RESULTS: not applicable

VALIDATION RESULTS: each finding below was checked against 08, 03, 04 and the source.

RESOLUTION OF THE 07 ITEMS
- H1, resolved. 08 §1, lines 18-20: a group exists if and only if it has at least 2 distinct subjects, it has `subjectCount`, and oversize counts observations.
- H2, resolved. 08 §1, lines 37-42: conflicts have counts, an oversize rule, and every list is emptied when oversize. 08 §3, line 84 bounds J04 memory.
- H3, resolved. 08 §5, lines 127-129: two gates, and the public `openIdentifier` requires `identifier-run-outcome-v1` with SUCCEEDED and COMMITTED. I-G17 proves it.
- M1, resolved. 08 §2, lines 61-65: only the rules that always hold are enforced.
- M2, resolved:
  - `originPolicyVersion` is added (08 line 14). The values match the source: `dblp-slice-v1` (DblpFieldAssembly.scala:110) and `openalex-slice-v1` (OpenAlexWorkAssembly.scala:108).
  - The policy check is per record, and the manifest decides nothing.
  - The evidence class is read from the upstream outcome. Both outcomes carry it: PipelineDriver.scala:1016 and SourcePipeline.scala:661.
- M3, resolved. 08 §4: the TaskSignal mechanism, a closed FAILED reason catalog, and no separate drift outcome. Dropping NORMALIZATION_DRIFT is correct.
- M4, resolved. I-G16 is added, and I-G9 now includes `openDblpExtract`.
- M5, resolved:
  - DUPLICATE has one meaning.
  - IDENTICAL_REPEAT is the separate name for an identical-bytes repeat.
  - MISSING_KEY is added, with a caveat (N3 below).
- M6, resolved. 08 line 21: each group member carries `sourcePath`.
- L1 to L9, resolved. These are 08 lines 22, 40, 132-133, 53-55, 73-82 and 97-99, 146-157, 161-162, 44 and 30, 67, and 142. The label form `<dblp>__<source>` passes `isSafeLabel` (PipelineDriver.scala:344-347).

NEW FINDINGS

N1. MEDIUM, CONTRACT-LEVEL. Owner: orchestrator, to amend 08; domain-engineer uses the result.
- Where: 08 §1, line 11.
- The problem: line 11 says "`03` §0 to §2 and §5 to §7 apply". That formally removes 03 §3 (group) and §4 (conflict). The rest of 08 §1 lists only changes. These rules from 03 are then stated nowhere:
  - the `subjectKind` field on the group and the conflict;
  - members strictly ascending by observationId;
  - for an inline group, `provenance.sources` equals the sorted distinct member SourceRefs; for an oversize one, `sources = []`;
  - the digest preimage and its tags, `scholarchain.exact-identifier-group-members` and `...-conflict-members`;
  - the digest is recomputed and checked when the record is inline;
  - the `exc1` conflict ID formula (08 restates only `eig1`);
  - `observationCount >= 2`;
  - the core method `applies(kind, namespace)`;
  - a conflict never removes a group, and no winner is chosen;
  - "same key on different subject kinds" is a validation failure, not a conflict.
- Failure scenario: domain-engineer follows 08's precedence literally and leaves out the conflict ID formula or the provenance rule. Or domain-engineer and test-engineer each fill the gap differently, and the independent vectors disagree.
- Fix: say "`03` §3 and §4 apply as amended below", or give the full field lists of both records in wire order.

N2. MEDIUM, CONTRACT-LEVEL. Owner: orchestrator in 08; domain-engineer implements.
- Where: 08 §1, lines 27-42.
- The problem: there are 4 counts (`observationCount`, `subjectCount`, `recordCount`, `valueCount`), but no rule for each kind, and no statement that the scope scalars the table does not list must be None.
- Fix: implied by the table and lines 36-42, the per-kind rules should read:

  | Kind | Counts | Scalars |
  |---|---|---|
  | `MULTIPLE_VALUES_ON_SUBJECT` | `subjectCount=1`, `recordCount=1`, `valueCount>=2` | `normalizedValue` is None |
  | `KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT` | `valueCount=1`, `recordCount>=2`, `subjectCount==recordCount` (WORK subjects are the records' own works) | `recordId` and `subjectId` are None |
  | `KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD` | `recordCount=1`, `valueCount=1`, `subjectCount>=2` | `subjectId` is None |

- Also state:
  - for an inline record, the scalar repeats as the one list member, as in `subjectIds=[s]` and `normalizedValues=[v]`;
  - there is no `recordIds` list, so for an inline record `recordCount` is checked by deriving each subject's record;
  - inline `provenance.sources` hold only the conflict's `(sourceType, snapshot)`.
- Failure scenario: without these rules, `create` accepts a `MULTIPLE_VALUES_ON_SUBJECT` record with `valueCount=1`, or a `KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT` record with `recordCount=1`.

N3. MEDIUM. Owner: hadoop-engineer; the orchestrator amends 08.
- Where: 08 §3, lines 89-92, against §5, line 132.
- The problem: J03 reads only J02 `assertions` (the consumed subset in rule 6). An OpenAlex work or mention with no assertion is therefore invisible to J03. Two claims in 08 cannot hold as written:
  - "MISSING_KEY for OpenAlex is 0 by construction, and that is asserted": the check is empty, because a missing work never reaches J03.
  - `MENTIONS_WITHOUT_IDENTIFIER` cannot count OpenAlex mentions. In the tracked sample, 04 §7 reports 3 authorships with a null author ID. Those whose ORCID is also null produce no assertion at all, so they are never counted.
- Fix, one of:
  - add the LF counts of J02 `works` and `mentions` to the consumed subset, and check them against the distinct WORK and MENTION subjects;
  - or state that both counters measure DBLP only, and that the OpenAlex value is not measured.

LOW items:
- N4. 08 line 65 counts a link that fails `normalize` as "`NOT_NORMALIZED_DOI` or `DBLP_LINKS_NOT_DOI`". Split it exactly, so independent expectations agree:
  - `lexicalDoi` Right with `hasDoiShape` true, but `normalize` None: `NOT_NORMALIZED_DOI`;
  - anything else: `DBLP_LINKS_NOT_DOI`.
- N5. Counter catalog gaps:
  - 08 §3 calls itself "the single catalog", but it does not say whether the `ScholarChainIngest` group stays. That group holds INPUT, ACCEPTED, REJECTED, DUPLICATE, CONFLICT and SCHEMA_FAILURE, and the assignment requires a conflict counter (README 1161).
  - The J03 invariant in 04 §8 still uses DUPLICATE, which should now be IDENTICAL_REPEAT.
  - Whether DUPLICATE counts each extra observation or each (subject, key) is not defined.
  - The 04 §4 bounds `maxSubjectObservations` and `maxMemberBytes` belong to the dropped `group-members` design. Re-state them or drop them.
- N6. TaskSignal and failure precedence:
  - `TaskSignal` is in JobSupport.scala:250-291, and its `kind` is a plain String. So `INTEGRITY` can be a constant in the new identifier files, and JobSupport.scala stays byte-identical. Say so in 08 §6, line 153, which now reads as if a TaskSignal edit were expected.
  - Set the precedence for when INTEGRITY and a bound signal arrive together. The DBLP driver picks the bound signal first (PipelineDriver.scala:513-523).
- N7. I-G17 should name the throwable its seam uses, one that `NonFatal` does not catch (for example a `LinkageError` subclass), and keep the test JVM usable afterwards.
- N8. Two missing names:
  - The strict field list of `identifier-run-completion-v1` (04 §5) must gain the upstream `policyVersion` and `evidenceClass` that 08 §2 records.
  - The own `policyVersion` label for J03 and J04 output is still undecided. 04 suggested `exact-identifier-v1`.

NO CONTRADICTION FOUND
Apart from N1, where 08 removes 03 §3 and §4 without restating them, I found no place where 08 contradicts 03 or 04 without an explicit override.

ASSUMPTIONS: I re-read only the sources each item needed: JobSupport TaskSignal, the PipelineDriver failed-job mapping, both evidence-class enums, and both policy constants.

RISKS: if N1 and N2 are not fixed, domain-engineer and test-engineer may encode different C5 rules, and fixing that later needs a new schema version.

MANUAL ACTION REQUIRED: none beyond 08's own list (the conflict kinds go to the human at acceptance).

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none

NEXT GATE: the orchestrator amends 08 for N1 to N3, or adds an addendum. A code-reviewer check of that text only, then domain-engineer's C5 contracts and gate `c1` (`sbt check` on core and core212).
````
