# test-engineer report, 4D-TEST-CONTRACTS-2 (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
Gate t1-contracts-2 exits 0. All 646 contract tests pass, including 4 new tests for ruling K1. Hashes are identical pre and post. Core's K1 repair holds against my independent fixed-point vectors in all four indexable namespaces, so I found no new defect.

STATUS: COMPLETE
OWNER: test-engineer
WORK ORDER: 4D-TEST-CONTRACTS-2, the independent K1 key tests (`docs/agent-runs/phase-04/phase-4d/16-ruling-key-fixed-point.md`, with 17 read). Build variant: contractTests, Scala 3, against `core` only. I did not test Scala 2.12.

FILES CREATED: none in this order.

FILES MODIFIED (all three are my own untracked files from 4D-TEST-CONTRACTS-1; no other file changed, and I deleted nothing):
- `/home/namkhanh/ScholarChain/tests/contracts/tools/gen_exact_identifier_vectors.py`
  - 1003 lines, sha256 d6fc331b…ae9b.
  - Adds a `keyFixedPoints` section. Each entry records whether `normalize(namespace, v) == v` under the script's own normalizer, and a hand-written expected list pins the result.
- `/home/namkhanh/ScholarChain/tests/contracts/src/test/resources/contracts/exact-identifier-vectors.independent.json`
  - Regenerated: 2490 lines, sha256 d8735494…5513.
  - It has 32 key vectors, 9 of them fixed points.
  - Earlier sections are unchanged, because the new section is appended last.
- `/home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/ExactIdentifierContractSpec.scala`
  - 2075 lines, sha256 35e5e4c8…2b7d.
  - The section-size map gains `"keyFixedPoints" -> 32`, and there are 4 new tests:
    1. The vector split agrees with core's `normalize`, and every value is a token.
    2. Control: every fixed point is accepted by every rekeyed group and conflict of its namespace. Every case recomputes its ID and pointer. Each vector must yield at least 3 cases. The cases cover the inline and oversize vector records, the `oversize` factories, conflict scalars, and MULTIPLE_VALUES list entries.
    3. Every non-fixed point is refused in all of those cases. Each test reports all failing cases, not just the first.
    4. Named non-DOI cases are refused at the key itself, while the unchanged records stay valid:
       - `fixture-openalex:W1` in an `openalex-work` inline group, an oversize group, a KEY_ON_MULTIPLE_RECORDS conflict and a MULTIPLE_VALUES list;
       - `A9999999999` and the URL form in an `openalex-author` group, and `A9999999999` in a KEY_ON_MULTIPLE_SUBJECTS conflict;
       - the ORCID URL form in a group and in an oversize KEY_ON_MULTIPLE_SUBJECTS conflict.

The non-fixed key vectors cover:
- fixture-prefixed work, author and ORCID values;
- URL forms of work, author and ORCID, plus the `doi.org` URL and `doi:` forms;
- both author sentinels and the `null` marker;
- lower-case `w`, `a` and `x`;
- `openalex:W…` and the letter alone (`W`);
- an author ID used as a work key and a work ID used as an author key;
- a bad ORCID checksum and an ORCID without hyphens;
- an upper-case DOI and an NFD DOI.

I derived these expectations from 16, not from domain-engineer's tests.

COMMANDS RUN (repository root; logs in `modules/hadoop/target/4d/t1-2/logs/`):
- Generator:
  - `python3 -I -B tests/contracts/tools/gen_exact_identifier_vectors.py` exited 0 (gen-vectors-01).
  - `... --check` printed `identical (1 file)` and exited 0 (gen-vectors-check-01).
  - No `__pycache__` or `.pyc` exists under `tests` or `modules/core`.
- Development run: `contractTests/Test/scalafmt`, `contractTests/Test/scalafmtCheck` and `contractTests/testOnly …ExactIdentifierContractSpec` exited 0. The spec passed 63 of 63 (dev-test-01).
- Gate, with `G=docs/agent-runs/phase-04/phase-4d/tools/gate-hash.sh` and `D=modules/hadoop/target/4d/t1-2`:
  - `bash $G $D/hashes t1-contracts-2 pre`
  - `mkdir -p $D && ./docs/agent-runs/phase-04/phase-4b1/tools/offline-sbt.sh "contractTests/test" > $D/t1-contracts-2.out.txt 2>&1; echo "exit=$?" > $D/t1-contracts-2.exit.txt`
  - `bash $G $D/hashes t1-contracts-2 post`

TEST RESULTS:
- `modules/hadoop/target/4d/t1-2/t1-contracts-2.exit.txt` contains `exit=0`.
- 646 tests in 12 suites: 646 succeeded, 0 failed, 0 aborted, 0 `[error]` lines, 0 `[warn]` lines.
- ExactIdentifierContractSpec ran 63 tests (59 from before plus 4 new); the other 11 suites ran 583. The earlier failing test, "a DOI key in a group or conflict is NFC and lower case (03 s6)", now passes unchanged.
- No failures, so no owners to name.
- The exposing gate is kept: `modules/hadoop/target/4d/t1/t1-contracts.exit.txt` still reads `exit=1`, and I did not touch it.

VALIDATION RESULTS:
- Hashes: pre and post each list 264 paths. Post reports `identical=yes`, snapshot sha256 `256ffb8a8d1878b60214f26fe2dd6e083e6c871de2a43f65399e5664a5c4dbf9`, and `t1-contracts-2.diff.txt` is empty.
- The 4B1 pin report lists 3 differences and is byte-identical to `base.pin-4b1.txt`, so they predate this work.

ASSUMPTIONS:
- K1 does not apply to the observation record, which already recomputes `normalizedValue` from `rawValue`. 16 names only groups and conflicts.
- An oversize MULTIPLE_VALUES conflict carries no key, because its lists are empty and its `normalizedValue` is None, so it is not rekeyed.

RISKS:
- Even with K1, an inline group's key is not bound to its members' values. A member set agreeing on one valid key can still be relabelled with another valid fixed point and pass at rest. Only J04 provenance prevents that.
- Oversize digests and counts are still checked only structurally.
- In 4D-TEST-CONTRACTS-1 I wrote one file outside the repository, `/tmp/claude-1000/-home-namkhanh-ScholarChain/17b65c24-b83e-4bb1-bd08-ac8c2116dfdf/scratchpad/s6.scala`. It is still there because the orders say to delete nothing. I wrote nothing outside the repository in this order.

MANUAL ACTION REQUIRED: none. Removing the scratchpad file above is optional and for a human to decide.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: hadoop-engineer J03/J04, then test-engineer adversarial tests and gate a1.
````
