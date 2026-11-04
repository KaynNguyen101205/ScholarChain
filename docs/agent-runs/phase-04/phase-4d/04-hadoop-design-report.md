# hadoop-engineer design report, 4D-DESIGN-HADOOP (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
STATUS: COMPLETE
OWNER: hadoop-engineer
WORK ORDER: 4D-DESIGN-HADOOP. Read-only design check for J03 ExactIdentifierIndexJob and J04 ExactIdentifierJoinJob. Build variant: `modules/hadoop`, sbt project `hadoop`, Scala 3, against `core`. Order file: /home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4d/02-design-check-order-hadoop.txt

FILES CREATED: none
FILES MODIFIED: none

COMMANDS RUN: none. I used no shell, sbt, job or test, and made no writes. The order allowed Read, Grep and Glob, but my tool set had only Read, so I opened files at their known or inferred paths. I read every file the order lists. Exceptions: I read only the heads of `PipelineDriver.scala`, `DblpJobs.scala`, `Wire.scala` and `LocalRunSupervisor.scala`, and relied on JOBS.md for the rest of their contracts. I also read `phase-4c/04-hadoop-design-report.md` §5 for the G1–G11 definitions, plus `TextNormalization.scala` and the head of `Values.scala`. I did not read `datasets/cache/**`.

TEST RESULTS: none run (read-only order).
VALIDATION RESULTS: none run. The real-sample figures in §7 are my own hand counts from the tracked files. They are not run results.

ASSUMPTIONS:
- A1. C5 record shapes, the set of namespaces that can be indexed, which namespaces allow one value per subject, the conflict kinds, the stable-ID formulas and any fixture predicate all belong to domain-engineer. Every point marked [DEP-C5] depends on that work.
- A2. `Text.isToken` excludes control characters, U+0000 included. TextNormalization's own documentation says so. My key encoding (§2) depends on this.
- A3. "No new configuration key" refers to `ConfigComponents` (D4). Job-configuration transport keys (`scholarchain.identifier.*`) are not D4 keys, as with RR9.
- A4. The DBLP `run-outcome.json` written on success holds `runId`, `outcome` and `runCompletion`, and the source `run-outcome.json` holds `sourceRunCompletion`. That matches JOBS.md and `SourcePipeline.outcomeTree`. I did not read the DBLP renderer.
- A5. The accepted upstream run directories no longer exist, because `/tmp/hadoop` was cleared (28 §3). A demonstration needs fresh offline DBLP and OpenAlex runs on the tracked samples first.

RISKS:
- R1. A third copy of the finalize/settle/withdraw protocol (after DBLP and J02). It is mitigated by re-proving it in full (§5), as in 4C.
- R2. `PublicationGate.open` can still read the J01 output of a DBLP run that never committed. Closing that would change DBLP behaviour, because J07 reads J01 through `open`. Instead I add a separate gate for committed runs, `openDblpExtract`, and make it a review rule that J03 uses only that gate (new RR).
- R3. J03 depends on a DBLP run that committed as a whole. A DBLP run that ends BOUND_EXCEEDED on the pair budget gives J03 nothing, even though its J01 output verified.
- R4. Upstream files are read about five times: the gate at the start, the pre-scan, the job, and re-checks before publication and commit. That is acceptable under local bounds but must be revisited at corpus scale. As with F2, a file changed during the job and then restored passes.
- R5. One very common key, such as an ORCID with many mentions, sends all its records to one reducer. Memory stays constant, but time grows linearly with the key's size and only the deadline bounds it. More reducers do not help a single key.
- R6. RR2 and F7 carry over: a final-name completion that this run did not write cannot be prevented.
- R7. If the human or domain-engineer reads the conflict-kind table as "match policy", it needs entity-resolution-engineer review (D1-adjacent). See §9.

MANUAL ACTION REQUIRED: none from the human. The orchestrator must collect the [DEP-C5] answers from domain-engineer, and rule on two open choices: the indexable set (§2.2) and whether singleton groups are written (§3.1).

BLOCKED-ON OWNER: none. Dependencies on domain-engineer are listed in §10.
BLOCKED-ON EVIDENCE: n/a
NEXT GATE: code-reviewer read-only design review together with the domain C5 design. Then domain-engineer's contracts (`c1-check`, both variants), then implementation.

======================================================================
DESIGN: J03 ExactIdentifierIndexJob and J04 ExactIdentifierJoinJob
======================================================================

## 1. Inputs and gates

**One identifier run, two jobs.** J03 then J04, with their own driver `IdentifierPipeline` and their own completion record. The DBLP and J02 drivers are untouched. Upstreams are given as run parameters. A run takes at least one upstream and at most one per role:
- role `DBLP_EXTRACT`: a DBLP run directory, RunId and snapshot;
- role `SOURCE_NORMALIZE`: an OpenAlex source run directory, RunId and snapshot.

Any other set is REFUSED `UPSTREAM_SET_INVALID`.

**DBLP gate (new, additive).** `PublicationGate.openDblpExtract(fs, runDir, runId, snapshot)` refuses unless all of these hold:
1. `run-completion.json` exists at its final name, reads strictly as run-completion-v1, and names this run and snapshot;
2. each of the three job digests it names equals the hash of the matching `job-completion.json` text;
3. `openJob(J01)` passes, and its `completionSha256` equals the `DblpExtractJob` digest. The hash is of the same text `openJob` read, which closes the read-twice gap;
4. `run-outcome.json` exists, names this RunId, and says `outcome=SUCCEEDED` and `runCompletion=COMMITTED`. Otherwise the new refusal `UPSTREAM_NOT_SUCCEEDED`.

Rule 4 is stronger than `openPairs`. It refuses a run whose revocation failed (outcome FAILED while the completion is still in place) and a run that crashed after its commit (no outcome file). So G11 and REVOCATION_FAILED exposure do not pass downstream into J03.

`openPairs` itself is not called, so the pair part files are not re-hashed. J03 does not need them. A committed run completion plus a SUCCEEDED outcome is the proof that the run committed. `open` is unchanged (R2).

**OpenAlex gate.** `openSource` is reused unchanged. On top of it, the identifier driver and gate apply the same outcome rule: `run-outcome.json` must say SUCCEEDED, with `sourceRunCompletion=COMMITTED` and a matching RunId.

**What J03 reads, only from the files the gate lists:**
- DBLP: J01 `works/part-*` (work-v1, mentions embedded). J01 `mentions/part-*` is only counted (its LF total) as a cross-check: the mentions J03 sees in works must equal that total. Mentions are not read twice. J01 `conflicts`, `rejects` and `venues` are not read.
- OpenAlex: J02 `assertions/part-*` only. J02 `works.doi` is derived from those assertions, and J02 mentions carry `sourceAuthorIds = []`.

**Values each input yields.**
- DBLP DOI. For each `WorkRecord.sourceUrls[i]`, `SourceIdentifierNormalization.normalize(Doi, url)`. A result gives an observation: subject WORK = `workId`, path `sourceUrls[i]`. No result counts `DBLP_LINKS_NOT_DOI`, as a link and not as an unnormalized DOI. `work.doi` is not observed a second time. It is a consistency check: `doi = Some(d)` exactly when the derived distinct set is `{d}`. A violation is the reject `DBLP_DOI_INCONSISTENT`. So multi-DOI works (R3 `MULTI_DOI_WORK`, `doi` None) are recovered from `sourceUrls`.
- DBLP ORCID. For each `authors[p].sourceAuthorIds[k]`, `normalize(Orcid, raw)`. A result gives an observation: subject MENTION = `mentionId`, path `authors[p].sourceAuthorIds[k]`. No result counts `NOT_NORMALIZED_ORCID`. The ORCID namespace is implied only by J01 policy `dblp-slice-v1`, so J03 requires that `policyVersion`. Any other is the reject `UNSUPPORTED_UPSTREAM_POLICY`.
- OpenAlex. Each assertion line becomes one of three things:
  - an observation, when `normalizedValue` is present and its namespace can be indexed;
  - `NOT_NORMALIZED_<NS>`, when the value is absent;
  - `NOT_INDEXED_<NS>`, when the value normalizes but its namespace is not indexed.

  The observation keeps the `assertionId`.

**What is lost (to be stated in JOBS.md):**
- DBLP:
  - whether a link came from `ee` or `url`, its XML position, and exact repeats (deduplicated at J01 and counted there);
  - DOIs in URL forms with no recognized wrapper, such as `dl.acm.org/doi/10…`, which give no DOI by rule;
  - the attribute name of an ORCID;
  - ORCIDs on `person` and `www` records (R1);
  - every identifier of a rejected or conflicted J01 record;
  - arXiv: `arxivId` is always None, and core has no arXiv normalizer.
- OpenAlex: the assertions of conflicted bundles, which are never published.
- Both: S2 has no source (owner: dataset-engineer, then domain-engineer).

**Naming, binding and hashing several upstreams.** `identifier-run-manifest-v1` lists the upstreams sorted by role. Each entry gives:
- `role`, `source`, `runDir` (absolute, `HadoopPathSafety`-checked), `runId`, `snapshot` and `evidenceClass`;
- `runCompletionSha256`, `jobCompletionSha256` and `runOutcomeSha256`;
- every consumed file as `{path, bytes, sha256, lines, maxLineBytes}`.

J03's `job-completion.json` `inputs` lists the same files, with absolute paths, in the existing schema. The run completion binds the upstream completions (§5).

Record provenance:
- `sources = [SourceRef(upstream source, upstream snapshot, recordId)]`;
- producer `ExactIdentifierIndexJob` or `ExactIdentifierJoinJob`;
- `runId` = the identifier run;
- a policy label, e.g. `exact-identifier-v1` [DEP-C5].

Upstream RunIds are bound at run level. A per-record `upstreamRunId` field is optional and is domain-engineer's choice [DEP-C5].

The evidence class is required: `REAL_SAMPLE_DERIVED` or `SYNTHETIC`. It is REFUSED `EVIDENCE_CLASS_MISMATCH` if any upstream manifest is `SYNTHETIC` and the class is REAL.

An upstream directory inside the run directory, or the reverse, is REFUSED.

## 2. J03 ExactIdentifierIndexJob

| Field | Value |
|---|---|
| Input format | `MultipleInputs`, with the existing `PublishedLinesInputFormat` per gated file. The DBLP files go to `DblpObservationMapper`, the assertion files to `AssertionObservationMapper`. The driver checks that `linerecordreader.line.maxlength` is unset |
| Input key, value | `LongWritable` line offset; one gated line |
| Map output key | `V␀<ns>␀<normalizedValue>␀<subjectKind>␀<subjectId>␀<observationId>`, where ␀ is U+0000. Rejects use `R␀<reason>␀<sha256 of line>` |
| Map output value | One observation line [DEP-C5 observation record], or an `identifier-reject-v1` line |
| Combiner | None |
| Partitioner | `IdentifierPrefixPartitioner`: SHA-256 prefix of `V␀ns␀value`, the first three fields. All of one value's observations reach one reducer |
| Reducer | One call per observation key. Values are sorted by unsigned bytes (`SourceGroupValues`, bounded). One distinct value is written to `observations`, and byte-equal repeats count DUPLICATE. Distinct values under one observation ID all go to `observation-conflicts`, none is published, and the key counts `OBSERVATION_CONFLICT`. That case is defensive and expected to be 0. `R` keys: every value goes to `rejects` |
| Outputs | `observations`, `observation-conflicts`, `rejects` (identifier-reject-v1, Hadoop-owned: reason, job, upstream role, sourceType, snapshot, recordId when it can be decoded, line byteLength, sha256, excerpt; no path and no offset, so the output does not depend on upstream layout), `stats` |
| Reducers | 2 by default, a run parameter |
| Compression, speculation, layout, idempotency | As J02. `<runRoot>/snapshot=<label>/run=<runId>/ExactIdentifierIndexJob/output/...`. An occupied directory is refused |

**Key encoding.** U+0000 separates the fields. No token contains it (A2), and it is the smallest byte. So:
- parsing a key is unambiguous;
- one value's keys are contiguous, so the J08 interleave caveat cannot arise;
- byte order equals UnsignedUtf8 order of the tuple (ns, value, subjectKind, subjectId, observationId).

The namespace is the first field, so equal text in two namespaces always gives two keys. No length prefix or hash is needed.

**Eligibility.**
- Only values whose `normalizedValue` is present enter the index. Everything else is counted per namespace, in a closed catalog.
- Fixture values: core has no fixture predicate, so Hadoop counts them as not normalized and does not invent a rule:
  - `fixture-openalex:*` anchors are J02 rejects;
  - fixture author IDs have no normalized value;
  - `fixture.invalid` URLs are not DOI-shaped;
  - the DBLP fixture iDs fail the checksum (my hand check).

  If domain-engineer adds a predicate, J03 adds `FIXTURE_<NS>` and excludes those values [DEP-C5].
- An eligible observation whose `subjectKind` is not the namespace's primary subject cannot occur under core rules: only unnormalized values use the fallback subject. It is passed to J04 as the defensive conflict K3.

**Duplicate observations.**
- Same location twice: byte-equal, counted DUPLICATE. Within one gated run this is impossible, and a file listed twice is refused, so 0 is expected.
- Same subject and value at two paths, such as OpenAlex `doi` and `ids.doi`, or `author.orcid` and `observed_orcids[0]`: two observations of one member, counted `REPEATED_SUBJECT_OBSERVATIONS` in J04. This is neither a duplicate nor a conflict.

**Bounded memory.** One observation key's distinct values (`maxGroupValues`, `maxGroupBytes`), plus constant state per value group for `stats`.

## 3. J04 ExactIdentifierJoinJob

Input: J03 `observations` only, from the `PublishedOutput` J03 has just verified. This is in-run `openJob`, as the DBLP driver reads J01. The mapper emits each observation under two key families:
- `G␀ns␀value␀subjectKind␀sourceType␀recordId␀subjectId␀observationId`, partitioned on `G␀ns␀value`;
- `S␀subjectKind␀subjectId␀ns␀value␀observationId`, partitioned on `S␀subjectKind␀subjectId␀ns`.

The member order is (subjectKind, sourceType, recordId, subjectId), UnsignedUtf8. That makes same-source and same-work runs contiguous [DEP-C5: member ordering]. Each full key has exactly one value, because J03 deduplicated. More than one is a defect and fails the job.

**3.1 Exact-agreement groups (G).** The reducer streams one value group across reduce calls, as J08 writes its stats:
- It holds the first member line until a second distinct subject arrives, then writes both and streams every later member to `group-members`, one line per (group, subject) with that subject's observation IDs.
- At the end of the group, which it sees on the next group or in cleanup, it writes one `groups` header: counts of observations, subjects and source types, the set of source types (a closed enum), status, a streaming `membersSha256` over the sorted member IDs, and provenance with `sourcesPointer = group-members-by-groupId:<id>`.
- Status is `MULTI_SUBJECT`, or `OVERSIZE` when subjects exceed `maxGroupMembers`. A cross-source flag is set when two or more source types are present.
- A group with a single subject writes no group and no member line. It is counted `SINGLE_SUBJECT_KEYS`, and it stays fully present in J03 `observations`, so nothing is dropped. This is a ruling for the orchestrator. The alternative, writing singletons, makes the group output grow linearly with every identifier.
- Group ID: `H(namespace, normalizedValue)`, with no run ID [DEP-C5].

**3.2 Conflicts.** The proposed kinds are [DEP-C5: final set and tables]:
- **K1 `SUBJECT_MULTI_VALUE`** (S family): a subject has two or more distinct values in a namespace marked "one value per subject". Proposed: doi/WORK, openalex-work/WORK, orcid/MENTION, openalex-author/MENTION. The reducer streams sorted values and holds the first value's member until a second arrives. It writes a `conflicts` header and `conflict-members`, one line per distinct value.
- **K2 `SAME_SOURCE_SHARED_VALUE`** (G family): two or more distinct subjects of one source type share a value in a namespace marked "unique within a source". Proposed: doi/WORK and openalex-work/WORK; not ORCID and not openalex-author. Per-source runs are contiguous, so this costs constant memory. The record refers to the group ID, and its members are that group's `group-members`.
- **K3 `SUBJECT_KIND_MISMATCH`** (G family): more than one subject kind under one key. Defensive, unreachable under core rules, expected 0.
- **K4 `SAME_WORK_SHARED_VALUE`** (G family, proposal): two mentions of one work share an orcid or openalex-author value. Contiguous by `recordId`.

No conflict chooses a winner or suppresses group output.

**3.3 Candidate expansion.** None. J04 emits no pairs, and the driver checks that `EMITTED_PAIR = 0`. Pairs add nothing to an exact group and would be the only quadratic step. A later consumer that wants them must expand only non-OVERSIZE groups, under a budget checked before submission, as J07 and J08 do.

**3.4 Skew.** A key with a very large member count is streamed: memory per reducer is constant, time is linear. OVERSIZE is a typed group status plus the `OVERSIZE_GROUP` counter. Membership is never truncated: every member is in `group-members`. Phase 5 must not expand an OVERSIZE group without a policy.

**3.5 Reducer memory.** One buffered member line. Its observation IDs are at most `maxSubjectObservations`, and the line is at most `maxMemberBytes` (`BOUND_EXCEEDED`, signals `MAX_SUBJECT_OBSERVATIONS` and `MAX_MEMBER_BYTES`). Beyond that: a running SHA-256, constant counters and a closed-enum source set. Nothing grows with group size.

J04 outputs: `groups`, `group-members`, `conflicts`, `conflict-members`, `stats` (one line per G key with two or more observations, a pure function of the group). The driver merges the stats into `maxGroupSubjects` and `maxGroupObservations`, which are reported as the largest observed group.

## 4. Bounds

All bounds are explicit run parameters in `IdentifierBounds`, recorded in the manifest, with defaults unevaluated. No configuration key is added.

| Bound | Default | Enforced at | Outcome |
|---|---|---|---|
| `maxInputBytes` (sum of gated files) | 64 MiB | Driver, from the gate listing, before submission | REFUSED `INPUT_LIMIT_EXCEEDED` |
| `maxInputRecords` (sum of LF counts) | 2,000,000 | Driver pre-scan, one read giving sha, lines and max line | REFUSED `RECORD_LIMIT_EXCEEDED` |
| `maxRecordBytes` (one upstream line) | 8 MiB | Same pre-scan, so no over-long line ever reaches `LineRecordReader` | REFUSED `UPSTREAM_LINE_TOO_LARGE` |
| `maxObservationsPerRecord` | 25,000 | Mapper | Reject `TOO_MANY_OBSERVATIONS` |
| `maxGroupValues` / `maxGroupBytes` (one observation key) | 1024 / 64 MiB | J03 reducer | BOUND_EXCEEDED `MAX_GROUP_VALUES` / `MAX_GROUP_BYTES` |
| `maxGroupMembers` | 1024 subjects | J04 reducer | Group status OVERSIZE plus counter; not a failure |
| `maxSubjectObservations` / `maxMemberBytes` | 4096 / 1 MiB | J04 reducer | BOUND_EXCEEDED, signals as named |
| Emitted pairs | 0, structural | J04 driver invariant | FAILED if nonzero |
| `maxWorkDirBytes` (identifier run directory only) | 256 MiB | Watchdog, after each job, final sample plus outcome bytes, last sample | BOUND_EXCEEDED |
| `deadline` | 180 s per job | Driver | TIMED_OUT / TIMED_OUT_KILL_UNCONFIRMED |
| `killGrace`, harness process limit | 10 s, 600 s | Driver, `LocalRunSupervisor` | Harness exit 7 or 8 |

Upstream gate re-checks run on the driver thread, bounded only by the process limit and not by a job deadline. JOBS.md must state this.

## 5. Publication: a new identifier run on the accepted pattern

**Names.**
- `identifier-run-completion.json`, staged as `_identifier-run-completion.json.tmp` and withdrawn as `_identifier-run-completion.json.revoked`;
- `identifier-run-manifest-v1` and `identifier-run-outcome-v1`, with `identifierPublished` in place of `sourcePublished`.

The names differ from both other protocols, so no gate takes another's run.

**`identifier-run-completion-v1`, read strictly.** Exactly these fields:
- `schemaVersion`, `runId`, `snapshot`;
- `jobs`: exactly J03 and J04, each with `completionSha256`;
- `upstreams`: 1 or 2, sorted, distinct roles, each `{role, source, runId, snapshot, runDir, runCompletionSha256, jobCompletionSha256, runOutcomeSha256}`;
- `inputRecords`, `acceptedRecords`, `rejectedRecords`, with input = accepted + rejected in exact arithmetic;
- `observations`, `groups`, `conflicts`, and `emittedPairs = 0`.

**Driver order.**
1. Refusal checks.
2. U1: open each upstream gate, record the hashes, pre-scan.
3. Write the manifest.
4. J03, then its invariants.
5. U2: re-open the upstreams. Different hashes are FAILED `UPSTREAM_CHANGED`.
6. Publish J03 and run `openJob` on it.
7. J04, then its invariants. Publish J04 and run `openJob` on it.
8. U3: re-open the upstreams again.
9. Stage the completion.
10. Stop the watchdog and take the final sample.
11. Render the outcome until its length is stable, and check its bytes against the limit.
12. Commit: rename the staged name to the final name.
13. Post-commit `openIdentifier`.
14. Last sample.
15. Write the outcome.

Every unsuccessful path ends in `settle`: withdraw this run's commit and verify, or report a foreign final name truthfully (G6).

**`openIdentifier(fs, runDir, runId, snapshot)`.** It refuses unless all of these hold, in this order:
1. The final completion exists and reads strictly.
2. It names this run and snapshot.
3. `jobs` names exactly J03 and J04.
4. `openJob` passes for each job, and each `completionSha256` equals the hash of the same text.
5. J04's job-completion `inputs` equal J03's `observations` files exactly (path, bytes, sha).
6. Each upstream is re-opened through its own gate (`openDblpExtract`, or `openSource` plus the outcome rule) with the recorded directory, RunId and snapshot:
   - a refusal is the new `UPSTREAM_REFUSED`, with the inner refusal wire in the detail;
   - any recorded hash that differs is the new `UPSTREAM_MISMATCH`;
   - J03's `inputs` must equal the files those upstream gates list (`UPSTREAM_MISMATCH`).
7. LF counts of `rejects`, `groups` and `conflicts` equal the completion counts (`COMPLETION_MISMATCH`).
8. An IOException is `READ_FAILED`.

`open` refuses both new job names as the new `IDENTIFIER_GATE_REQUIRED`.

Upstream binding is therefore exact (completion, job completion and outcome hashes) and checked again at every read. Withdrawing an upstream makes every later `openIdentifier` refuse. It cannot recall a read that already happened.

**Guarantees, re-proved as module specs with seams and no sleep.** The seams are `afterIndex`, `beforeStage`, `beforeFinalSample` and `afterCommit`.
- I-G1. SUCCEEDED ⇒ committed, `openIdentifier` passed after the commit (upstream re-open included), and the outcome text is counted.
- I-G2. Every REFUSED path, including each upstream refusal and the pre-scan bounds ⇒ no job ran, and no staged or final completion exists.
- I-G3. Each of these after the commit ⇒ REVOKED: a gate refusal (tamper a part file), an outcome write failure, an exception, a breach.
- I-G4. Revoked name occupied ⇒ REVOCATION_FAILED and `identifierPublished=true`.
- I-G5. No commit ⇒ the gate refuses, and the staged file is kept.
- I-G6. A foreign final name ⇒ reported with the gate's answer.
- I-G7. Nothing deleted or overwritten. This includes a byte check that every upstream run tree is unchanged.
- I-G8. No non-fatal exception escapes.
- I-G9. Cross-protocol checks refuse: `openPairs` and `openSource` on an identifier run, `openIdentifier` on DBLP and source runs, and `open` on the J03 and J04 names.
- I-G10. Partial files of a failed run are refused: a J03 task failure, and J03 published while J04 failed.
- I-G11. Documented only, as before.
- New, I-G12. An upstream revoked or tampered at `afterIndex` or `beforeStage` ⇒ FAILED `UPSTREAM_CHANGED` and no commit.
- New, I-G13. An upstream revoked after the identifier commit ⇒ `openIdentifier` refuses `UPSTREAM_REFUSED`, and the identifier run's own files are untouched.
- New, I-G14. An uncommitted upstream is REFUSED: a DBLP run with J01 verified and J08 failed, a REVOCATION_FAILED upstream, or an upstream with no outcome file.
- New, I-G15. A J03 part tampered after J04 read it ⇒ `openIdentifier` refuses.

## 6. Assertion, agreement and identity

- Provider assertion (input): `source-identifier-assertion-v1`, or a DBLP work-v1 field value. It says one source record carried one string at one location.
- Identifier agreement (J03 and J04 output):
  - an observation is a lexically normalized value at a location;
  - a group is two or more subjects carrying an identical normalized value in one namespace;
  - a conflict is a structural inconsistency.

  None of these says two records are the same work or person. DOI agreement is equal DOI strings. ORCID agreement is equal iDs asserted by providers.
- Identity and match decision: Phase 5, out of scope.

J03 and J04 never build `ResearcherId`, `AnchorKey`, `MatchDecision`, `MatchCandidate`, `CanonicalResearcher` or `AuthorshipRecord`. They never call `researcherIdFromOrcid`. No field is named verified, confidence, identity, matched, canonical or resolved [DEP-C5 vocabulary]. A module test decodes every output line and asserts it carries only the allowed schema versions.

## 7. Real-sample demonstration

These are hand counts from the tracked files. They must be confirmed by an independent retained script, which belongs to test-engineer.

**DBLP real sample.** 10 `inproceedings`:
- 5 DOI-shaped `ee` values, giving 5 WORK observations;
- 5 `dl.acm.org`/`portal.acm.org` links, counted `DBLP_LINKS_NOT_DOI`;
- 1 ORCID attribute, `0000-0002-3950-3209` on Zhuohui Duan. My check-digit computation gives 9, which is valid.

**OpenAlex sample.** The 132 assertions, matching the 4C demonstration:
- doi 10 and openalex-work 10, 2 per work;
- openalex-author 16, with 3 nulls giving no assertion;
- orcid 32, eligible as far as the checksums pass;
- mag 4 and ror 20, all not normalized;
- openalex-institution 20 and openalex-topic 20, not indexed if domain-engineer excludes them [DEP-C5].

**Expected J04 groups with two or more subjects:**
- 5 cross-source DOI groups, each with 2 subjects and 3 observations. Case differs (`IGARSS` vs `igarss`), and `lexicalDoi` lower-cases both;
- 1 cross-source ORCID group, `0000-0002-3950-3209`, with the DBLP mention and the OpenAlex mention, 3 observations.

**Other expected results:**
- 0 groups for openalex-work and openalex-author: their 5 and 16 keys each have one subject.
- K1 orcid/MENTION conflicts on 4 mentions, if the checksums pass and orcid is "one value per subject": Haobo Wang 4 distinct iDs, Xiaofei Liao 2, Yong Chen 2, Jing Yao 2. This is real provider data showing several candidate iDs.
- K2, K3 and K4: 0. Rejects: 0.

**Why this is not linkage yield.** The OpenAlex sample is 5 select-limited API records fetched by an allowlist of DOIs taken from these DBLP records. 5 of 5 DOI agreement is true by construction. The one ORCID agreement comes from the same selection, the same paper. Nothing here estimates coverage, precision, identity or corpus behaviour. The DBLP sample is re-serialized (G1), and ORCID semantics stay open (G2).

**Synthetic only.** The tracked fixtures cannot show these:
- OpenAlex synthetic lines are all `INVALID_ANCHOR`;
- DBLP fixture DOIs are `fixture.invalid` URLs, not DOI-shaped;
- DBLP fixture iDs fail the checksum;
- works 0002 and 0005 are `article`, which J01 rejects.

So spec-built synthetic inputs, all labelled SYNTHETIC, are needed for: K1 on DOI (DBLP multi-DOI), K2, K3, K4, `IDS_OPENALEX_DIFFERS` agreement, OVERSIZE and skew, every bound, fixture and unnormalized counts beyond mag and ror, observation conflicts and duplicates, `DBLP_DOI_INCONSISTENT`, upstream decode and policy rejects, and every publication fault.

## 8. Counters, determinism, tests, paths and preservation

**Counters.** At most 64 user counters per job, names at most 64 characters and from code constants. The total per job report, framework counters included, is measured against 120.
- `ScholarChainIngest`: INPUT, ACCEPTED, REJECTED, DUPLICATE, CONFLICT, SCHEMA_FAILURE.
- `ScholarChainIdentifier`, J03 (about 32):
  - INPUT_DBLP_WORKS, INPUT_SOURCE_ASSERTIONS, DBLP_MENTIONS_SEEN;
  - OBSERVATIONS_<4 indexable namespaces>;
  - NOT_NORMALIZED_<11 namespaces>, NOT_INDEXED_<2 namespaces>;
  - DBLP_LINKS_INSPECTED, DBLP_LINKS_NOT_DOI;
  - REJECT_<6 reasons: UPSTREAM_DECODE_FAILED, UPSTREAM_SOURCE_MISMATCH, UNSUPPORTED_UPSTREAM_POLICY, DBLP_DOI_INCONSISTENT, TOO_MANY_OBSERVATIONS, SCHEMA_FAILURE>;
  - PUBLISHED_OBSERVATIONS, OBSERVATION_CONFLICT.
- `ScholarChainIdentifier`, J04 (about 16): INPUT, VALUE_KEYS, SINGLE_SUBJECT_KEYS, GROUPS, GROUPS_CROSS_SOURCE, OVERSIZE_GROUP, GROUP_MEMBERS, REPEATED_SUBJECT_OBSERVATIONS, SUBJECT_KEYS, CONFLICTS_<K1–K4>, CONFLICT_MEMBERS, EMITTED_PAIR (always 0).

**Driver invariants (FAILED before publication).**
- J03:
  - INPUT = Σ upstream LF counts = ACCEPTED + REJECTED;
  - REJECTED = Σ REJECT_*;
  - DBLP_MENTIONS_SEEN = LF count of J01 mentions;
  - each accepted assertion counts in exactly one of OBSERVATIONS, NOT_NORMALIZED or NOT_INDEXED;
  - mapper observations = PUBLISHED_OBSERVATIONS + DUPLICATE + the conflicted;
  - published = output LF count.
- J04:
  - INPUT = J03 PUBLISHED_OBSERVATIONS;
  - G and S observation totals each equal INPUT;
  - output LF counts equal their counters;
  - EMITTED_PAIR = 0.

**Determinism classes.**
- C1: the same upstreams and RunId give byte-identical parts, job completions and run completion.
- C2: any split size gives byte-identical parts.
- C3: reducer counts 1, 2 and 4 give the same line multisets. All keys of a group share a partition.
- C4: another RunId gives the same output once masked.
- C5: upstream order given in either order gives identical output.
- C6: upstream runs made with different reducer counts give identical J03 and J04 lines. Only the job completions' `inputs` differ.

**Module tests (new), under `/home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/`:**
- `IdentifierObservationSpec`, `IdentifierKeySpec` (U+0000 order, partition prefix, `|` in values, no interleave);
- `IdentifierIndexJobSpec`, `IdentifierJoinJobSpec` (groups, singletons, K1–K4, OVERSIZE, a large group with a small heap and a small `maxGroupMembers`);
- `IdentifierBoundsSpec` (each bound at and one past its limit);
- `IdentifierUpstreamGateSpec` (`openDblpExtract`, the outcome rule, I-G12–I-G14);
- `IdentifierFinalizationSpec`, `IdentifierPostCommitWithdrawalSpec`, `IdentifierGateSpec` (I-G1–I-G15);
- `IdentifierDeterminismSpec` (C1–C6), `IdentifierCounterBudgetSpec`;
- `IdentifierRealSampleSpec`, which runs both upstream pipelines on the tracked samples and then the identifier run against retained expectations;
- `LocalIdentifierRunner.scala`, the Test-classpath harness, which reuses `LocalRunSupervisor` unchanged.

**Main paths (new), under `/home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/`:** `IdentifierObservations.scala`, `IdentifierJobs.scala`, `IdentifierPipeline.scala`, `IdentifierPublication.scala`, `IdentifierRejectRecord.scala`, `IdentifierCounters.scala`.

**Modified, additively:**
- `/home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/PublicationGate.scala`: `openDblpExtract`, `openIdentifier`, the refusals `IDENTIFIER_GATE_REQUIRED`, `UPSTREAM_REFUSED`, `UPSTREAM_MISMATCH` and `UPSTREAM_NOT_SUCCEEDED`, and the `open` guard for the two new job names;
- `/home/namkhanh/ScholarChain/modules/hadoop/JOBS.md`: a new J03/J04 section; existing text unchanged.

**Owned by others:**
- test-engineer: the independent expectation script and JSON, adversarial specs, and the `HadoopTestWiringSpec` list entries under `tests/adversarial/hadoop/**`;
- orchestrator: the demonstration and regression tools under `docs/agent-runs/phase-04/phase-4d/**`;
- build-engineer: none expected, since `MultipleInputs` ships with mapreduce-client-core.

**Preservation.**
- P1: hash equality of every pre-existing file except `PublicationGate.scala` and `JOBS.md`, `PipelineDriver`, `SourcePipeline`, `SourcePublication`, `SourceNormalizeJob`, `DblpJobs` and `JobSupport` included.
- P2: every existing suite passes unmodified.
- P3: DBLP and J02 regression runs, byte-compared against baselines taken before any edit.

## 9. D1 and D4

Neither blocks this slice.
- **D1** (blocking and feature ownership) gates J05 and J06. J03 and J04 emit no blocking keys, no match features, no thresholds, no scores and no MatchCandidate. Their only "rules" are contract semantics from domain-engineer: the "one value per subject" and "unique within a source" tables and the conflict kinds. These are facts with no thresholds.
  - Recommendation: proceed. Record in JOBS.md that J04 output is agreement evidence, not candidates, and that J05 must not consume it until D1 is ruled. If the human counts the conflict tables as match policy, add entity-resolution-engineer as a reviewer, not as an owner.
- **D4/C7.** No configuration key is added. Every bound is an explicit `IdentifierBounds` run parameter, carried by `scholarchain.identifier.*` transport keys (the RR9 pattern). C7 (blocking and team-size bounds) is not needed.

## 10. Dependencies on domain-engineer [DEP-C5], and conflicts with the order

Dependencies:
1. The observation record: fields, an origin of either `assertionId` or a work-v1 field path, provenance, an optional `upstreamRunId`, and a stable ID based on location.
2. The indexable set. I recommend doi, orcid, openalex-author and openalex-work. openalex-institution and openalex-topic would only ever form groups with one subject, because the value is the subject's own ID.
3. A group header with no embedded member list, separate member records, `membersSha256`, status values, the group-ID formula, and member order (subjectKind, sourceType, recordId, subjectId).
4. The conflict kinds and the two namespace tables, K1–K4.
5. An optional fixture predicate.
6. Confirmation of A2: no token contains U+0000.

Conflicts with the human's order: none material. Four points to state:
- (a) J01 "mentions" are only counted, not read, because works embed them.
- (b) "Fixture IDs are counted" is met without any fixture-detection rule in Hadoop, unless domain-engineer adds one.
- (c) `open` stays unguarded for J01 to keep DBLP behaviour (R2).
- (d) J03 needs a DBLP run that committed as a whole and SUCCEEDED (R3).

Assignment gaps carried: arXiv and S2 indexes (step 3), and step 2 coverage beyond OpenAlex.
````
