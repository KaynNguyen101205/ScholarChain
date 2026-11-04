# domain-engineer report, 4D-DOMAIN-2 (K1 repair) (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
Ruling K1 is implemented. Groups and conflicts now refuse any key that is not a fixed point of `SourceIdentifierNormalization.normalize`. The c1-check-2 gate exits 0 on both variants, and test-engineer's previously failing contract test now passes without any change to `tests/**`.

STATUS: COMPLETE
OWNER: domain-engineer
WORK ORDER: 4D-DOMAIN-2, the targeted repair for Ruling K1 (`docs/agent-runs/phase-04/phase-4d/16-ruling-key-fixed-point.md`, in response to `15-test-engineer-contracts-report.md`).

FILES CREATED:
- `/home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/ExactIdentifierKeySpec.scala` (305 lines, 8 tests)

FILES MODIFIED:
- `/home/namkhanh/ScholarChain/modules/core/src/main/scala/scholarchain/domain/ExactIdentifiers.scala` (1727 to 1758 lines, additive validation only). This file is new in 4D and is not in `base.pre.sha256`.
  - New `ExactIdentifierRules.keyProblem(namespace, value)`. It returns None exactly when the namespace is indexed and `normalize(namespace, value) == Some(value)`. Null and non-indexed inputs are left to the existing checks.
  - New `ExactIdentifierRules.checkKey(e, path, namespace, value)`.
  - `ExactIdentifierGroup.validate` checks `normalizedValue`.
  - `ExactIdentifierConflict.validate` checks the `normalizedValue` scalar and every `normalizedValues[i]`.
  - Each check runs only on values that already pass the token rule, so a malformed value reports one error, not two.
- No wire field, schema version, golden file or vector changed. No golden was affected: every golden key is already a fixed point, which a test asserts. The generator was not rerun.

COMMANDS RUN (from the repository root):
- Development, through the offline wrapper:
  - `core/scalafmt`, `core/Test/scalafmt`
  - `core/testOnly scholarchain.domain.Exact*` and `core212/testOnly scholarchain.domain.Exact*`
  - log: `modules/hadoop/target/4d/c1-2/logs/dev-test-both-01.txt`
- Gate, with `G=docs/agent-runs/phase-04/phase-4d/tools/gate-hash.sh` and `D=modules/hadoop/target/4d/c1-2`:
  - `bash $G $D/hashes c1-check-2 pre`
  - `./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh check > $D/c1-check-2.out.txt 2>&1; echo "exit=$?" > $D/c1-check-2.exit.txt`
  - `bash $G $D/hashes c1-check-2 post`
- P1: `sha256sum -c docs/agent-runs/phase-04/phase-4d/base.pre.sha256 > $D/p1-check.out.txt`, with the exit code in `$D/p1-check.exit.txt`.

TEST RESULTS:
- Development: Exact* suites passed, 138 tests on core and 138 on core212.
- Gate exit file `modules/hadoop/target/4d/c1-2/c1-check-2.exit.txt`: `exit=0`.
- `markTestRun` lines, exactly as printed:
  - contractTests ran 642 tests: Passed
  - core ran 1295 tests: Passed (was 1287, +8)
  - core212 ran 1295 tests: Passed
  - hadoop ran 792 tests: Passed
  - sparkAnalytics ran 5 tests: Passed
  - entityResolution, rag, services and storage ran 0 tests: Passed
- The gate output has 0 `[error]`, `*** FAILED` or `[warn]` lines.
- contractTests now passes 642 of 642. The previously failing "a DOI key in a group or conflict is NFC and lower case (03 s6)" passes with the core fix alone.

VALIDATION RESULTS:
- Hash bracket:
  - pre: 264 paths.
  - post: `identical=yes`, snapshot SHA-256 `bf76cb5df3b39b7b4d6a20d0f4ad8ab0e253e91a7ebd6f383ae09de69683a96a`.
  - The 4B1 pin report shows the same 3 differences that were already recorded in `base.pin-4b1.txt`: `README.md`, `HadoopTestWiringSpec.scala` and `SpikeScratchContainmentSpec.scala`.
- P1: `exit=1`. 241 of 244 files are OK. The only non-OK lines are the three permitted, additive core files, unchanged since c1:
  ```
  modules/core/src/main/scala/scholarchain/domain/Ids.scala: FAILED
  modules/core/src/main/scala/scholarchain/domain/StableIds.scala: FAILED
  modules/core/src/test/resources/domain/README.md: FAILED
  ```
  `git diff --numstat` shows +30/−0, +110/−0 and +33/−0 for these.
- Coverage in `ExactIdentifierKeySpec`:
  - Accepted fixed points in all four namespaces: a normalized DOI (with and without a non-ASCII NFC character), bare ORCID iDs including an X check character, `A<digits>` and `W<digits>`.
  - Refused:
    - DOI: `10.5555/CONTRACT.SHARED`, an NFD form, `10.5555/cafÉ`, the URL and `doi:` forms, and a non-DOI string;
    - ORCID: the URL form, a bad checksum and a lower-case `x`;
    - OpenAlex: the author sentinel `A9999999999`, `fixture-openalex:A1` and `fixture-openalex:W1`, URL forms, a lower-case `w`, and an author ID used as a work key.
  - An inline `openalex-work` group (W9000000002 names W9000000001 in `ids.openalex`) rekeyed to `fixture-openalex:W1` is refused with exactly `[normalizedValue]`. So is an oversize group with that key.
  - Inline and oversize DOI groups with bad keys, built with correctly recomputed IDs and pointers, are each refused with exactly `[normalizedValue]`.
  - The conflict kinds:
    - KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT and KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD: a bad key is refused with exactly `[normalizedValue, normalizedValues[0]]`.
    - MULTIPLE_VALUES_ON_SUBJECT: one bad entry is refused with exactly `[normalizedValues[i]]`.
    - An oversize `openalex-work` conflict keyed `fixture-openalex:W1` is refused.
- Both variants passed from shared source only. No version-specific root was used.

ASSUMPTIONS:
- I did not apply K1 to the observation record. That record already requires `normalizedValue == normalize(namespace, rawValue)`, and the ruling names only groups and conflicts.

RISKS:
- The fixed-point rule assumes the normalizer is idempotent on its own output. That holds for every namespace in the tests, including the non-ASCII NFC DOI. If some exotic DOI normalized to a non-fixed point, J04 could not build a record for it and would fail with SCHEMA_FAILURE rather than accept it silently. RR8, the dependence on the JDK's Unicode tables, still applies.

MANUAL ACTION REQUIRED: none.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: test-engineer reruns the contract gate as `t1-contracts-2`, adding its own non-DOI fixture-key test. After that, hadoop-engineer starts J03/J04.
````
