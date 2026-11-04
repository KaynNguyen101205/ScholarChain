# code-reviewer design report 01, 4D-DESIGN-REVIEW, REQUEST_CHANGES (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
VERDICT: REQUEST_CHANGES

The design may not proceed as written. Three HIGH findings need fixing first. Two of them are contract-level, and domain-engineer starts the contracts next. Nothing is BLOCKING: every fix is a contained edit to the 08 frozen design.

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4D-DESIGN-REVIEW (/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4d/06-code-reviewer-design-order.txt)
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none. I used only Read, Grep and Glob. I did not read datasets/cache/**.

TEST RESULTS: not applicable. This is a design review.

VALIDATION RESULTS: these are checks I worked out by hand from source, not test runs.

FINDINGS

H1. HIGH, CONTRACT-LEVEL. Owner: domain-engineer.
- Where: 03 §3, lines 107, 114 and 122-131; 05 R1 and R5.
- The problem: 03 says a group record exists for a key "agreed on by at least 2 distinct subjects, or that is oversize". That contradicts R5 (one subject, no group). `memberCount` counts observations, not subjects, and an oversize group has `members=[]`. So nothing in the record shows, or lets core check, that 2 or more subjects agree.
- Failure input: `memberLimit=2`, and one OpenAlex mention carries the same iD at `author.orcid`, `observed_orcids[0]` and `observed_orcids[1]`. That is 3 observations of 1 subject, so `oversize=true`. Under 03 a group record is written, a reader takes it as agreement where no two subjects agree, and `create` cannot reject it.
- Fix:
  - A group exists if and only if it has at least 2 distinct subjects, oversize or not.
  - Add `subjectCount: Long`, at least 2. When the group is inline, check it equals the distinct `members.subjectId` count.
  - State that `memberLimit` and `oversize` count observations, and align hadoop's `maxGroupMembers`, which counts subjects in 04 §3.4.
  - J04 can find the second subject in constant memory under R2's observationId order.

H2. HIGH, CONTRACT-LEVEL. Owner: domain-engineer; hadoop-engineer applies it.
- Where: 03 §4, lines 139-170.
- The problem: for conflicts, `oversize` is never defined, and only `observationIds` (and `normalizedValues` for one kind) are emptied when oversize. `subjectIds` has no bound. `KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT` covers any number of records, so its `subjectIds` grows without limit.
- Failure input: a synthetic DBLP snapshot of 1,000,000 `inproceedings` records, all with `https://doi.org/10.1/shared`. J04 must hold about 10^6 work IDs of up to 520 characters in one reducer. Otherwise it writes a record far past the token limits. R1's bounded-memory claim then fails for conflicts.
- Fix:
  - Define conflict `oversize == observationCount > memberLimit`.
  - When oversize: `observationIds=[]`, `subjectIds=[]`, `normalizedValues=[]`, plus the pointer.
  - Add `subjectCount` and `recordCount`.
  - State that the member digest streams in observationId order.

H3. HIGH. Owner: hadoop-engineer.
- Where: 04 §5 `openIdentifier`, lines 232-245, and I-G4 / I-G11, lines 253 and 260.
- The problem: 04 §1, lines 56-58, adds the SUCCEEDED/COMMITTED outcome rule so that "G11 and REVOCATION_FAILED exposure do not pass downstream into J03". `openIdentifier` does not apply that rule to the identifier run itself.
- Failure input: a post-commit fault while the revoked name is occupied gives REVOCATION_FAILED with `identifierPublished=true` (I-G4). A JVM kill between commit (step 12) and the outcome write (step 15) leaves no outcome at all. Both runs still pass `openIdentifier`, so a downstream reader gets J03/J04 output from a failed or crashed run.
- Fix:
  - Split the gate. A private in-run check serves step 13, which runs before the outcome exists. The public `openIdentifier` also requires `identifier-run-outcome-v1` with SUCCEEDED, COMMITTED and a matching run ID and snapshot.
  - Add proofs for both cases.

M1. MEDIUM. Owner: hadoop-engineer; the orchestrator rules in 08.
- Where: 03 §1, line 73, against 04 §1, line 69, under 05 R4.
- The problem: the two designs disagree on the direction of the R3 DOI cross-check.
  - 03 is one-way: if `doi = Some(d)`, the keys must be `{d}`.
  - 04 is two-way: `doi = Some(d)` exactly when the keys are `{d}`.
  - R4 turns any violation into a FAILED run.
- Failure input: one accepted J01 record with `<ee>https://doi.org/10.1/` followed by about 490 `İ` (U+0130), plus `<ee>https://doi.org/10.1/x</ee>`. Lower-casing turns each U+0130 into 2 characters (TextNormalization.scala:146, 162), so the first value goes past 512 characters.
  - R3 sees 2 shaped values, so `doi=None` (DblpFieldAssembly.scala:38-44).
  - `normalize` drops the long value through `filter(Text.isToken)` (SourceAssertions.scala:326), so the keys are `{d}`.
  - The 04 rule then fails the whole corpus run because of one valid record.
- Fix:
  - Enforce only rules that always hold: `doi=Some(d)` implies keys `{d}`, and 2 or more keys imply `doi=None`.
  - Count the over-long link as `NOT_NORMALIZED_DOI`.

M2. MEDIUM, CONTRACT-LEVEL in part. Owners: domain-engineer for the field, hadoop-engineer for the checks.
- Where: 03 §1, lines 64-75; 04 §1, lines 70 and 104; 05 R4.
- The problem: whether `authors[i].sourceAuthorIds[k]` counts as an ORCID depends on the J01 policy `dblp-slice-v1`. The observation records only J03's `policyVersion`. R4 says an unsupported policy is "REFUSED ... from the manifest", but DBLP `run-manifest.json` is not hashed by `run-completion.json` or any other gate (PipelineDriver.scala:957-995; PublicationGate.scala:565-612). The SYNTHETIC/REAL check (04 line 104) also reads that unbound manifest.
- Failure input: a manifest that says `dblp-slice-v1` above parts written under another policy passes the pre-check.
- Fix:
  - Make the per-record `provenance.policyVersion` of the work and each mention the deciding check, a FAILED outcome. Those records sit in hash-verified J01 parts.
  - Record the upstream policy and evidence class in the identifier run completion. Take the evidence class from the outcome, which is hash-bound.
  - Add a required `originPolicyVersion` to the observation, so each record shows why its value was read as an ORCID.

M3. MEDIUM. Owner: hadoop-engineer.
- Where: 05 R4 against 04 §2 (lines 118-119) and §8 (lines 323-334).
- The problem: R4 is not carried into the job design.
  - 04 still publishes `observation-conflicts` and `rejects` with `DBLP_DOI_INCONSISTENT`, `UPSTREAM_DECODE_FAILED` and `UNSUPPORTED_UPSTREAM_POLICY`.
  - Neither document says how a detection in a mapper or reducer becomes a typed FAILED with nothing published, whether by a task exception or by a fatal counter the driver checks before publication.
  - `NORMALIZATION_DRIFT` can never appear as its own outcome: decoding an assertion goes through `create`, which already rejects a wrong `normalizedValue` (SourceAssertions.scala:542-549). So the "drift" item in the validation plan cannot be exercised as written.
- Failure input: code written to 04 §2 publishes the reject lines and SUCCEEDS, which R4 forbids.
- Fix: 08 states the mechanism, the outputs and the reason catalog that remain, and the expected result of the drift test.

M4. MEDIUM. Owner: hadoop-engineer.
- Where: 04 §5 I-G list, lines 250-264.
- The problem: no proof covers an upstream that is revoked or tampered at the `afterCommit` seam, between U3 and step 13. The expected result is that the run ends REVOKED, and REVOCATION_FAILED if the revoked name is occupied.
- Also: I-G9 omits `openDblpExtract` on identifier and source runs.

M5. MEDIUM. Owner: the orchestrator rules; hadoop-engineer applies it.
- Where: 03 §4, line 171, against 04 §2 (lines 141-143) and §8.
- The problem:
  - DUPLICATE means two different things. In 03 it is the same key on the same subject more than once. In 04 it is an identical-bytes repeat, which is always 0, while the 03 case is counted as `REPEATED_SUBJECT_OBSERVATIONS`. Under 04 the duplicate counter the assignment requires (README 1138) would always read 0.
  - No counter covers records with no eligible identifier, although the assignment lists "missing key" (README 1161) and order 00 lists "missing IDs".
- Fix: define one meaning and add a missing-key counter.

M6. MEDIUM, CONTRACT-LEVEL. Owner: domain-engineer.
- Where: 03 §3 `ExactGroupMember`, line 118.
- The problem: a group member has no `sourcePath`. In a group, agreement through `observed_orcids[m]` looks the same as agreement through `author.orcid`, although 4C calls the observed values candidates (`MULTI_ORCID_CANDIDATE`, 4C 08:91).
- Real case: Haobo Wang carries 4 distinct observed iDs. Any other mention with `0009-0004-8851-6585` would form a group that looks like a primary-ORCID agreement.
- Fix: add `sourcePath` to the member. It is bounded and cheap.

LOW items (fold into 08; none blocks):
- L1. The pointers `observations-by-group:<eig1>` and `observations-by-conflict:<exc1>` are not join keys in J03 output. The contract should say how each resolves: by namespace and value for groups, and by the kind's scope for conflicts.
- L2. `openIdentifier`:
  - Rule 7 does not check the LF count of `observations`.
  - Rule 6 says "J03's inputs must equal the files those upstream gates list". It should say the consumed subset: J01 works and mentions, J02 assertions.
- L3. `openDblpExtract`:
  - It should require `jobs` to name exactly the three DBLP jobs, and read `run-outcome.json` strictly, including schema version and snapshot.
  - Document that it accepts a DBLP run whose J08 pair files would fail `openPairs`.
- L4. Names differ between 03 and 04. 08 must give one catalog for:
  - the `|` text key against U+0000;
  - `DBLP_LINK_NOT_DOI` against `DBLP_LINKS_NOT_DOI`;
  - `OVERSIZE_EXACT_GROUP` against `OVERSIZE_GROUP`;
  - `CONFLICTS_<K1-K4>` against the three kinds;
  - the `group-members` and `conflict-members` outputs, now dropped.
- L5. Preservation plan:
  - P1 must list as permitted differences the additive core edits (Ids, StableIds, Fixtures, the specs, README) and the HadoopTestWiringSpec entries.
  - P3 should reuse the 4C v3 masked comparison, because v1 failed on environment fields (4C 28 §3).
- L6. 05 does not say that step 2 remains partly open. 04 §10 and 4C 28 §5 do. 08 should state it.
- L7. Conflict kinds:
  - The stated basis of `KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT` should read "once per snapshot", not "once per record".
  - No conflict kind may be described as evidence of duplicate records.
  - All three kinds stay proposals awaiting human confirmation (03 MANUAL ACTION).
  - Ask entity-resolution-engineer for a consult review before any Phase 5 consumer uses them. This is D1-adjacent wording, not policy.
- L8. How the identifier run's `snapshot=` path label is chosen for a run with several upstreams is not specified.
- L9. Deleting an upstream directory makes `openIdentifier` refuse for good. This already happened when the reboot cleared `/tmp`. It is fail-closed by design; document it in JOBS.md.

VERIFIED SOUND (by reading)
- Namespace separation:
  - `Text.isToken` rejects ISO controls, U+0000 included (Validation.scala:64, 84-85).
  - SourceRef `snapshot` and `recordId` are tokens (Values.scala:23-24). ID local parts are tokens (Ids.scala:87). Namespace and kind wire values come from closed sets.
  - So the U+0000 keys parse one way only and sort in tuple order.
  - Two namespaces cannot share a key, and `subjectKind == primarySubject(namespace)` keeps subject kinds apart.
- K3 is a `create` failure, not a conflict, as 05 R3 says.
- Upstream gates: `openDblpExtract` with the outcome rule refuses uncommitted, revoked, REVOCATION_FAILED and crashed-after-commit DBLP runs. In DBLP the outcome file is written only after the commit, and last (PipelineDriver.scala:839-887, 1157-1229). The same holds for J02 (`sourceRunCompletion`).
- The `open()` exposure of J01 is acceptable. I-G14 is a behavioural test that would fail if J03 used `open`.
- Fixtures:
  - The DBLP fixture iDs `9999-9999-9999-0001`, `-0002`, `-000X` and `-0003` all fail MOD 11-2; the correct check digit is 9 (computed).
  - The `fixture.invalid` DOIs have no DOI shape.
  - DBLP's `0000-0002-3950-3209` is valid (computed).
- Real sample (04 §7):
  - The retained 4C J01 output (/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4c/raw/dblp-baseline/real-r1/runs/snapshot=2026-10-03/run=run-4c000000000000000000000000000a01/DblpExtractJob/output/works/part-r-00000) has 10 works, 5 DOI links, 5 ACM links and 1 ORCID.
  - The OpenAlex sample has 32 ORCID values. 4 mentions have 2 or more distinct iDs: Haobo Wang 4, Liao 2, Chen 2, Yao 2. No ORCID is shared by two mentions of one record.
  - The expectations are plausible. They are correctly not claimed as linkage yield, and everything else is labelled synthetic.
  - I did not compute the checksums of the OpenAlex iDs.
- D1 and D4: no blocking key, feature, threshold, pair or configuration key. Bounds are run parameters.
- Ownership of the planned paths is correct.

ASSUMPTIONS:
- I read the following only in part: 4C 08, 11 and 28 (28 in full, 08 and 11 by search), JOBS.md, and PipelineDriver.
- I did not read in full: SourcePipeline, SourcePublication, SourceNormalizeJob, DblpJobs, JobSupport, Wire.scala and SourceRecords.scala. Findings that touch them rely on the excerpts cited above.

RISKS:
- If H1, H2 and M6 are not fixed before domain-engineer starts, the C5 v1 wire shapes will need a new schema version later.
- R4/TOCTOU (a file changed and then restored passes) and the cost of re-reading the upstreams remain, as disclosed.

MANUAL ACTION REQUIRED:
- The human confirms the conflict kinds and the rename (03 P3).
- The orchestrator rules M1 and M5 in 08.

BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: the orchestrator writes 08 resolving H1-H3 and M1-M6. Then a delta re-review by code-reviewer of the C5 field list and the openIdentifier/R4 sections, then domain-engineer's contracts and `sbt check` on both core and core212.
````
