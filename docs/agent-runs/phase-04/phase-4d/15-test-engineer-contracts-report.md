# test-engineer report, 4D-TEST-CONTRACTS-1 (exposing, exit=1) (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
The t1-contracts gate exits 1: of the 59 new tests, 1 fails, and it exposes a gap in core (owner: domain-engineer). Core accepts group and conflict DOI keys that are not NFC lower case. Hashes are identical pre and post. I left the failing test in place.

STATUS: COMPLETE. The gate exit is 1 because of that one failure.
OWNER: test-engineer
WORK ORDER: 4D-TEST-CONTRACTS-1 (`/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4d/14-test-engineer-contracts-order.txt`). Build variant: contractTests, Scala 3, against `core` only. I did not test Scala 2.12.

FILES CREATED (all new, under `tests/contracts/**`):
- `/home/namkhanh/ScholarChain/tests/contracts/tools/gen_exact_identifier_vectors.py` (969 lines, sha256 c48af0f8…4a96)
- `/home/namkhanh/ScholarChain/tests/contracts/src/test/resources/contracts/exact-identifier-vectors.independent.json` (2328 lines, sha256 2faea079…753d)
- `/home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/ExactIdentifierContractSpec.scala` (1906 lines after scalafmt, sha256 5c6bbcf6…d3)

FILES MODIFIED: none. `git status` shows no `M` under `tests/`, so `PublicApiContractSpec.scala` and every other existing file are byte-identical. I deleted nothing.

COMMANDS RUN (repository root; logs in `modules/hadoop/target/4d/t1/logs/`):
- Generator, exact command: `python3 -I -B tests/contracts/tools/gen_exact_identifier_vectors.py` (gen-vectors-01, which hit my own wrong assertion and was fixed; gen-vectors-02 exited 0). Then `... --check`, which printed `identical (1 file)` with exit 0 (gen-vectors-check-01). No `__pycache__` or `.pyc` exists under `tests` or `modules/core`. Nothing imports the generator.
- Development runs through the offline wrapper:
  - dev-test-01 to 03: `contractTests/testOnly …ExactIdentifierContractSpec`.
  - dev-test-04: `contractTests/Test/scalafmt`, `contractTests/Test/scalafmtCheck` (clean), then testOnly.
- After my vectors were final: a stdin-only Python comparison against domain-engineer's goldens (compare-domain-goldens-01).
- Gate, exactly as ordered, with `G=docs/agent-runs/phase-04/phase-4d/tools/gate-hash.sh` and `D=modules/hadoop/target/4d/t1`:
  - `bash $G $D/hashes t1-contracts pre`
  - `offline-sbt.sh "contractTests/test" > $D/t1-contracts.out.txt 2>&1; echo "exit=$?" > $D/t1-contracts.exit.txt`
  - `bash $G $D/hashes t1-contracts post`
- I did not run the full check.

VECTOR COUNTS (all synthetic):
- dblpWorks 6, originAssertions 14, observations 27.
- groups 8 (2 oversize). notGroups 3 (the H1 cases and a single observation).
- conflicts 11: MULTIPLE_VALUES_ON_SUBJECT 5, KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT 3, KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD 3; 3 of the 11 are oversize.
- eligibility 34 (9 eligible). workFieldPaths 30 (5 valid). applies 33 (8 true).
- stableIds 27 (14 eio1, 5 eig1, 8 exc1). memberDigests 5.

TEST RESULTS:
- Exit file `modules/hadoop/target/4d/t1/t1-contracts.exit.txt` contains `exit=1`.
- Gate totals: 642 tests in 12 suites, 641 succeeded, 1 failed, 0 aborted, 0 `[warn]` lines. The 583 tests in the other suites all pass (the same count as in c1). ExactIdentifierContractSpec: 59 tests, 58 passed, 1 failed.
- The failure: "a DOI key in a group or conflict is NFC and lower case (03 s6)" (ExactIdentifierContractSpec.scala:1901). Owner: domain-engineer. Core accepts all 6 sub-cases, each built with a correctly recomputed ID and pointer:
  - an inline and an oversize group keyed `10.5555/CONTRACT.SHARED`;
  - an oversize group keyed by an NFD form;
  - an oversize group keyed `10.5555/cafÉ`;
  - an oversize KEY_ON_MULTIPLE_RECORDS conflict with `normalizedValue` `10.5555/C.SHARED`;
  - an inline MULTIPLE_VALUES conflict listing `10.5555/B.ONE`.
- Cause: `ExactIdentifierGroup.validate` and `ExactIdentifierConflict.validate` check the key only with `e.token`. 03 §6 says "DOI values are NFC, lower case and well formed". Domain-engineer's report 13 states the opposite reading as an assumption ("checked as a token only"). The orchestrator should decide whether §6 binds these two records. The test's own sanity check confirms that none of the stated values is a fixed point of `normalize(doi, …)`.

What passes, against independently computed values:
- eio1, eig1, exc1 and member digest preimages, byte for byte.
- Observation byte round trip and the 03 §1 key order.
- `fromAssertion`, `fromWorkField` and `workFieldPaths`.
- `fromObservations` and `oversize` for every group and conflict.
- ID tampers, and the run, policy and raw form not being ID inputs.
- Eligibility: fixture IDs, a bad ORCID checksum, sentinels, the null markers, an over-long DOI, and 512 accepted.
- The WORK_FIELD path grammar, the sia1 binding and `originPolicyVersion`.
- Groups:
  - H1 refused by both factories and by a hand-built record;
  - `subjectCount`;
  - oversize counted on observations, including the memberCount == limit boundary;
  - inline against oversize lists and pointers, with C1;
  - member order;
  - one subject under two sources refused;
  - digest and ID tampers;
  - Builder misuse.
- Conflicts:
  - every N2 count and scalar, inline and oversize;
  - the applies table;
  - unsigned UTF-8 against UTF-16 ordering;
  - C3 workId binding and dataset `sourceType`;
  - provenance sort and snapshot;
  - C2.
- Strict decoding: every missing key, unknown and duplicate keys, nested strictness, types, a wrong schemaVersion including `exact-conflict-v1`, and overflow.
- Messages do not echo the input.
- Vocabulary: wire keys, field names, enum values, and a reflection scan of the core `scholarchain.domain` classes.
- Registries: DomainContracts 20, ExactIdentifierContracts 3, SourceAssertionContracts unchanged.

VALIDATION RESULTS:
- Hashes: pre and post each list 263 paths. Post reports `identical=yes`, snapshot sha256 `8a1e2fe17c98a446c2ebbae98807eb464e4f4146f6bbdf8bfb57f42f130b0bb7`, and `t1-contracts.diff.txt` is empty.
- The 4B1 pin report lists 3 differences (core README.md, HadoopTestWiringSpec.scala, SpikeScratchContainmentSpec.scala). It is byte-identical to `base.pin-4b1.txt`, so these predate this work.
- Comparison with domain-engineer's goldens, read only after my vectors were final: 17 ID vectors, 5 digest vectors and 7 goldens all recompute, with 0 content disagreements. Two differences remain:
  - Interpretation: the 03 §6 DOI rule, as above.
  - Wire order: the group and conflict key order (for example `memberDigest` after `oversize`, and the conflict lists after the counts) differs from the order of the 03 field lists. 03 fixes no wire order for these two records, so my spec compares them as JSON values. This is not a defect.

ASSUMPTIONS:
- `originPolicyVersion` sits right after `originRunId` in the observation wire order. 08 does not place it; core agrees.
- 03 §6's DOI rule binds the group and conflict keys. This is the single failure.
- Producer names in the vectors are synthetic labels.

RISKS:
- Out-of-scope write: I wrote one temporary file outside the repository, `/tmp/claude-1000/-home-namkhanh-ScholarChain/17b65c24-b83e-4bb1-bd08-ac8c2116dfdf/scratchpad/s6.scala`. It was a staging copy of one test block and is not needed. I did not delete it, because the order says to delete nothing; a human may remove it.
- Accepted by design but unverifiable at rest:
  - For oversize groups and conflicts, the digest, `subjectCount` and the per-kind counts are checked only structurally, so any well-formed digest is accepted.
  - Group members carry no value, so an inline group's key is not bound to its members' values. That is why the inline sub-case above passes.
  - A MENTION subject is checked by grammar only (RR4).
- Not tested: whether a non-DOI group or conflict key must be a normalization fixed point, for example a `fixture-openalex:` key in an openalex-work group. Core checks it as a token only.
- The class-scan vocabulary test covers core main classes in `scholarchain.domain` on Scala 3 only. In c1, core212 needed a `readResolve` exclusion. Scala 2.12 behaviour is not covered here.
- The three conflict kinds are still proposals.

MANUAL ACTION REQUIRED:
- Rule on 03 §6 for the group and conflict DOI keys. Either domain-engineer adds the check, or the orchestrator records that §6 does not apply and the test is withdrawn.
- Optionally, remove the scratchpad file named above.

BLOCKED-ON OWNER: none for this order. The repair, if ruled, belongs to domain-engineer.
BLOCKED-ON EVIDENCE: `modules/hadoop/target/4d/t1/t1-contracts.out.txt` (the FAILED line and message), and `modules/core/src/main/scala/scholarchain/domain/ExactIdentifiers.scala` (group validate `e.token("normalizedValue", …)`; conflict validate `e.optToken("normalizedValue", …)` and `e.tokens("normalizedValues", …)`).
NEXT GATE: an orchestrator ruling on 03 §6. If the check is required, domain-engineer repairs it and reruns c1, and then t1 is rerun with a `-2` gate name. Then hadoop-engineer J03/J04.
````
