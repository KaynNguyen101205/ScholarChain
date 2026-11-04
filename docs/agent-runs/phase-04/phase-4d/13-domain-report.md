# domain-engineer report, 4D-DOMAIN-1 (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
The C5 contracts are implemented in modules/core. Both variants compiled and passed: core 1287 tests and core212 1287 tests, up from 1157 each, so 130 new tests. The c1-check gate exited 0, the pre and post hash snapshots are identical, and P1 shows only the three permitted files as changed.

STATUS: COMPLETE
OWNER: domain-engineer
WORK ORDER: 4D-DOMAIN-1, `/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4d/12-domain-work-order.txt`. The frozen design is 03, then 08 §1, then 10 (N1, N2, N5, N8), then LOW items C1 to C3 from 11.

FILES CREATED (line counts after the repository's format hook):
- `/home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ExactIdentifiers.scala` (1727)
- `/home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ExactSamples.scala` (232)
- `/home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ExactGoldenSuite.scala` (103)
- `/home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ExactIdentifierObservationSpec.scala` (496)
- `/home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ExactIdentifierGroupSpec.scala` (353)
- `/home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ExactIdentifierConflictSpec.scala` (493)
- `/home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ExactIdentifierRulesSpec.scala` (344)
- In `/home/namkhanh/ScholarChain/modules/core/src/test/resources/domain/`, seven golden files of 1 line each:
  - `exact-identifier-observation-assertion.synthetic.golden.json`
  - `exact-identifier-observation-work-field.synthetic.golden.json`
  - `exact-identifier-group.synthetic.golden.json`
  - `exact-identifier-group-oversize.synthetic.golden.json`
  - `exact-identifier-conflict-multiple-values.synthetic.golden.json`
  - `exact-identifier-conflict-records.synthetic.golden.json`
  - `exact-identifier-conflict-subjects.synthetic.golden.json`
- `/home/namkhanh/ScholarChain/modules/core/src/test/resources/domain/exact-identifier-id-vectors.synthetic.json` (362)
- `/home/namkhanh/ScholarChain/modules/core/tools/gen_exact_identifier_goldens.py` (263), the retained generator. It was run as `python3 -I -B`, and no `__pycache__` exists under `modules/core`.

FILES MODIFIED (additive only, 0 lines removed according to `git diff --numstat`):
- `/home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/Ids.scala`: +30
- `/home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/StableIds.scala`: +110
- `/home/namkhanh/ScholarChain/modules/core/src/test/resources/domain/README.md`: +33

I did not touch `Fixtures.scala`, `StableIdsSpec.scala`, `EnumSpec.scala` or `WireStrictSpec.scala`. The new tests live in new files, so those four stay byte-identical. I used no version-specific root.

COMMANDS RUN (from the repository root, through the offline wrapper on Java 17):
- Development runs, with logs in `modules/hadoop/target/4d/c1/logs/`:
  - `dev-compile-01`, `dev-compile-02`: `core/compile` and `core212/compile`.
  - `dev-test-core-01`, `dev-test-both-02`, `dev-test-both-03`: targeted `testOnly scholarchain.domain.Exact*` runs, plus `core/scalafmt` and `core/Test/scalafmt` in run 03.
  - `gen-goldens-01`: the generator run.
- Gate, using `G=docs/agent-runs/phase-04/phase-4d/tools/gate-hash.sh` and `D=modules/hadoop/target/4d/c1`:
  - `bash $G $D/hashes c1-check pre`
  - `offline-sbt.sh check > $D/c1-check.out.txt 2>&1`, then `exit=$?` written to `$D/c1-check.exit.txt`
  - `bash $G $D/hashes c1-check post`
- P1: `sha256sum -c docs/agent-runs/phase-04/phase-4d/base.pre.sha256`, with output in `$D/p1-check.out.txt` and `$D/p1-check.exit.txt`.

TEST RESULTS:
- The exit file `modules/hadoop/target/4d/c1/c1-check.exit.txt` contains `exit=0`.
- The `markTestRun` lines, exactly:
  - `markTestRun: contractTests ran 583 tests: Passed`
  - `markTestRun: core ran 1287 tests: Passed`
  - `markTestRun: core212 ran 1287 tests: Passed`
  - `markTestRun: hadoop ran 792 tests: Passed`
  - `markTestRun: sparkAnalytics ran 5 tests: Passed`
  - entityResolution, rag, services and storage each `ran 0 tests: Passed`
- The output has 0 `[error]` or `*** FAILED` lines and 0 `[warn]` lines.
- Along the way, a development run on core212 failed once: the vocabulary test caught the `readResolve` method that Scala 2.12 adds to objects. I added a named exclusion for the JVM hooks `readResolve` and `writeReplace`, and the next run passed on both variants.

VALIDATION RESULTS:
- Hashes: pre and post both list 260 paths, `identical=yes`. The snapshot SHA-256 is `8d1c08ddd42587d8f51dca498f1cd4a4e208d145ba36206e8adc5c387cb35371`, and `c1-check.diff.txt` is empty.
- The 4B1 pin report has 3 differences: `README.md`, `HadoopTestWiringSpec.scala` and `SpikeScratchContainmentSpec.scala`. `base.pin-4b1.txt` lists the same three, so they predate this work.
- P1 output: exit=1 because of 3 expected non-OK lines; the other 241 of 244 are OK. The non-OK lines, all on the permitted list:
  ```
  modules/core/src/main/scala/scholarchain/domain/Ids.scala: FAILED
  modules/core/src/main/scala/scholarchain/domain/StableIds.scala: FAILED
  modules/core/src/test/resources/domain/README.md: FAILED
  ```
  For each of the three, the base hash equals the HEAD blob, and the diff against HEAD adds lines and removes none.
- Invariants held:
  - `DomainContracts` has 20 records, tested.
  - `SourceAssertionContracts` is unchanged, tested.
  - Every existing golden file and `id-vectors.synthetic.json` match by P1.
  - No build, hadoop or `tests/**` file changed.

Mapping of the delivered API to 08 §1 and 10 N1/N2:
- **Observation `exact-identifier-observation-v1`** (03 §1 plus 08 §1):
  - Fields, in wire order: `observationId` (eio1), `namespace`, `normalizedValue`, `subjectKind`, `subjectId`, `originKind`, `sourceAssertionId`, `sourcePath`, `rawValue`, `originRunId`, `originPolicyVersion` (M2), `provenance`.
  - Rules:
    - the namespace must be indexable;
    - `subjectKind` must equal `primarySubject(namespace)`;
    - `normalizedValue` must exist and equal `normalize(namespace, rawValue)`;
    - a SOURCE_ASSERTION observation must carry `sourceAssertionId`, recomputed as sia1;
    - a WORK_FIELD path is `sourceUrls[j]` for doi or `authors[i].sourceAuthorIds[k]` for orcid;
    - provenance is a single dataset source, no pointer, policyVersion present, no model or prompt version.
  - Factories: `fromAssertion`, `fromWorkField` (reads the value and subject from the work-v1 record) and `workFieldPaths`.
  - Shared rules: `ExactIdentifierRules.indexable`, `isEligible`, `workFieldPathProblem`.
- **Group `exact-identifier-group-v1`** (08 §1 plus N1):
  - Fields: `groupId` (eig1), `namespace`, `normalizedValue`, `subjectKind`, `memberCount` (observations), `subjectCount`, `memberLimit`, `oversize`, `memberDigest`, `members`, `provenance`.
  - `ExactGroupMember` is (`observationId`, `source`, `subjectId`, `sourcePath`).
  - Count rules: at least 2 distinct subjects; `oversize == memberCount > memberLimit`; `memberLimit` at least 2.
  - Inline rules:
    - members are strictly ascending under `UnsignedUtf8`;
    - their size equals `memberCount`;
    - their distinct subjects equal `subjectCount`;
    - each subject is checked against its own source and belongs to one source;
    - sources are the sorted distinct member sources, with no pointer (C1);
    - the digest is recomputed.
  - Oversize rules: no members, no sources, and the pointer `observations-by-group:<eig1>`.
  - Factories: `fromObservations` (repeats collapse, a collision is refused) and `oversize`.
- **Conflict `exact-identifier-conflict-v1`** (08 §1 plus N1/N2):
  - Fields:
    - identity and key: `conflictId` (exc1), `kind`, `namespace`, `subjectKind`;
    - scope: `sourceType`, `snapshot`, `recordId`, `subjectId`, `normalizedValue`;
    - counts: `observationCount`, `subjectCount`, `recordCount`, `valueCount`;
    - limits: `memberLimit`, `oversize`, `memberDigest`;
    - lists: `observationIds`, `subjectIds`, `normalizedValues`;
    - `provenance`.
  - The N2 table is enforced per kind: the required and null scalars, the counts, and `subjectCount == recordCount` for KEY_ON_MULTIPLE_RECORDS.
  - Inline: each list is complete, sorted, distinct and as long as its count, and a present scalar is the only member of its list. `recordCount` is derived from the work-ID subjects. Sources are the involved records, with no pointer.
  - Oversize: every list is emptied, the scalars and counts stay, and the pointer is `observations-by-conflict:<exc1>`.
  - C3: `sourceType` must be a dataset source; a WORK subject of MULTIPLE_VALUES_ON_SUBJECT must equal `workId(sourceType, recordId)`; sources are sorted by (sourceType, snapshot, recordId) under `UnsignedUtf8`.
  - Factories: `fromObservations` and `oversize`.
- **Shared pieces:**
  - enums `ExactObservationOrigin` (SOURCE_ASSERTION, WORK_FIELD) and `ExactConflictKind` (the three PROPOSED kinds, labelled PROPOSAL in source);
  - `ExactConflictKind.applies`;
  - `ExactMemberDigest.group`, `conflict`, and the `Builder`, which refuses out-of-order, repeated and null input, and any input after `result`;
  - `ExactIdentifierContracts` registry;
  - the ID kinds `ExactObservationId`, `ExactGroupId` and `ExactConflictId`, which are not reserved prefixes.
- **StableIds formulas:**
  - `exactIdentifierObservationId` = `eio1:H(sourceType, snapshot, recordId, originKind, sourcePath, namespace)`
  - `exactIdentifierGroupId` = `eig1:H(namespace, normalizedValue, memberCount, memberDigest)`
  - `exactIdentifierConflictId` = `exc1:H(kind, namespace, sourceType, snapshot, recordId|"", subjectId|"", normalizedValue|"", observationCount, memberDigest)`
  - Member digests are `"sha256:" + SHA-256(IdHash.preimage(tag, "v1", sorted distinct IDs))`, with the tags `scholarchain.exact-identifier-group-members` and `scholarchain.exact-identifier-conflict-members`.
- Schema versions: `exact-identifier-observation-v1`, `exact-identifier-group-v1`, `exact-identifier-conflict-v1`. There is no contract break and no existing consumer is affected.
- Vocabulary is tested. No C5 wire key, enum value or declared method name contains verif, validated, confirm, confiden, identity, match, canonical, resolv, decision, winner, sameas, researcher, score or truth. No C5 method's generic return type names ResearcherId, CanonicalResearcher, ExternalId, AnchorKey, MatchDecision, MatchOutcome or AuthorshipRecord.

ASSUMPTIONS:
- Core requires `policyVersion` to be present but does not pin it to `exact-identifier-v1` (N8, C2). Hadoop sets the value, and core hardcodes no policy label. The fixtures use invented labels.
- The DOI value in a group or conflict is checked as a token only, not checked again against `normalize`. The observation records already enforce the normalization.
- In `fromObservations`, a same-ID, different-bytes pair is refused as a Left. Hadoop maps this to `OBSERVATION_ID_COLLISION`.

RISKS:
- The golden generator is independent of the Scala code but written by the same agent. test-engineer's independent vectors (gate t1) are still owed.
- RR4-style binding still holds only at rest: core cannot prove that a MENTION subject in a decoded record belongs to its record. `fromWorkField` does bind the mention at derivation time.
- RR5 extends to eio1, eig1 and exc1: the open-namespace ID kinds accept these strings. This is pinned by a test.
- The format hook reflowed `ExactIdentifiers.scala` to 1727 lines.

MANUAL ACTION REQUIRED: none from me. The three conflict kinds are still proposals and go to the human at acceptance (08).
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: test-engineer's independent contract vectors and gate t1, then hadoop-engineer for J03/J04, then code-reviewer.
````
