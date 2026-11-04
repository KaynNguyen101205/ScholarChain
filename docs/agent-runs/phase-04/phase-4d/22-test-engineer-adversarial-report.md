# test-engineer report, 4D-TEST-ADVERSARIAL-1 (exposing, exit=1) (stored verbatim by the orchestrator)

Extracted byte-exact from the agent's SubagentHandback report.

````text
Gate a1-adversarial exits 1. Of 91 tests, 90 pass and 1 fails. The failure exposes a defect in J03 collision detection (owner: hadoop-engineer). The hash bracket is identical pre and post. The real-sample demonstration matches my independent script in every value: every counter, every line count, and every observation, group and conflict record.

STATUS: COMPLETE. The gate exit is 1 because of one exposing failure, which I left in place.
OWNER: test-engineer
WORK ORDER: 4D-TEST-ADVERSARIAL-1 (`/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4d/21-test-engineer-adversarial-order.txt`). Build variant: tests/adversarial/hadoop in the hadoop Test configuration, Scala 3, against core.

FILES CREATED (all under `/home/namkhanh/ScholarChain/tests/adversarial/hadoop/`):
- `tools/expected_identifier_demo.py` (637 lines, sha256 572322b3…ffb)
- `src/test/resources/expected/identifier-demo.expected.json` (3962 lines, sha256 7e63e790…a55)
- In `src/test/scala/scholarchain/adversarial/hadoop/`:
  - `IdentifierAdversarialSupport.scala` (492 lines). Shared helpers, plus the planted-signal and failing reducers and `AdvSimulatedFatalError extends LinkageError`.
  - `IdentifierSyntheticAdversarialSpec.scala` (537)
  - `IdentifierDemoAdversarialSpec.scala` (216)
  - `IdentifierBoundsAdversarialSpec.scala` (309)
  - `IdentifierDeterminismAdversarialSpec.scala` (107)
  - `IdentifierIntegrityAdversarialSpec.scala` (305)
  - `IdentifierUpstreamAdversarialSpec.scala` (239)
  - `IdentifierGateAdversarialSpec.scala` (262)

FILES MODIFIED:
- `HadoopTestWiringSpec.scala`: list entries only. The diff is +9/−1; the −1 only adds a trailing comma to the last existing entry. The 8 entries added:
  - `"IdentifierAdversarialSupport" -> "IdentifierAdversarialSupport.tasty"`
  - `"IdentifierSyntheticAdversarialSpec" -> "IdentifierSyntheticAdversarialSpec.tasty"`
  - `"IdentifierDemoAdversarialSpec" -> "IdentifierDemoAdversarialSpec.tasty"`
  - `"IdentifierBoundsAdversarialSpec" -> "IdentifierBoundsAdversarialSpec.tasty"`
  - `"IdentifierDeterminismAdversarialSpec" -> "IdentifierDeterminismAdversarialSpec.tasty"`
  - `"IdentifierIntegrityAdversarialSpec" -> "IdentifierIntegrityAdversarialSpec.tasty"`
  - `"IdentifierUpstreamAdversarialSpec" -> "IdentifierUpstreamAdversarialSpec.tasty"`
  - `"IdentifierGateAdversarialSpec" -> "IdentifierGateAdversarialSpec.tasty"`
- No other existing file changed. I made no edits under `modules/**` or `tests/contracts/**` and deleted nothing.

COMMANDS RUN (repository root; logs in `modules/hadoop/target/4d/a1/logs/`):
- Script, exact command: `python3 -I -B tests/adversarial/hadoop/tools/expected_identifier_demo.py`.
  - It accepts optional `--dblp-snapshot`, `--source-snapshot` and `--identifier-snapshot`. With other labels it prints the recomputed document to stdout.
  - `--check` printed `identical (1 file)` (exit 0).
  - No `__pycache__` or `.pyc` exists. Nothing imports the script.
  - Logs: expected-demo-01 and expected-demo-check-01.
- Development: `hadoop/testOnly` six times (dev-test-01 to 06). In dev-test-06 I also ran `hadoop/Test/scalafmtOnly` on the integrity spec and `hadoop/Test/scalafmtCheck`, which was clean. I did not run the full check.
- Comparison script: one stdin-only `python3 -I -B -` run that rewrote the integrity spec in place. I wrote nothing outside the repository and made no scratch copies.
- Gate, exactly as ordered: `gate-hash.sh … a1-adversarial pre`; `offline-sbt.sh "hadoop/testOnly <7 new suites> scholarchain.adversarial.hadoop.HadoopTestWiringSpec"`; `gate-hash.sh … post`.

EXPECTED VALUES (from the two tracked samples, default labels `adv-dblp-real-demo` and `adv-openalex-real-demo`):
- J03:
  - INPUT = ACCEPTED = 142 (10 DBLP works and 132 assertions); REJECTED 0.
  - Observations: doi 15, orcid 33, openalex-work 10, openalex-author 16; PUBLISHED_OBSERVATIONS 74; IDENTICAL_REPEAT 0.
  - NOT_NORMALIZED: MAG 4, ROR 20, every other namespace 0.
  - NOT_INDEXED: OPENALEX_INSTITUTION 20, OPENALEX_TOPIC 20.
  - DBLP: DBLP_LINKS_INSPECTED 10, DBLP_LINKS_NOT_DOI 5, MISSING_KEY 5, DBLP_MENTIONS_SEEN 25, MENTIONS_WITHOUT_IDENTIFIER 24.
- J04:
  - INPUT 74, VALUE_KEYS 45, SINGLE_SUBJECT_KEYS 39, DUPLICATE 23, EMITTED_PAIR 0.
  - GROUPS 6, all 6 cross-source:
    - 5 DOI groups (10.1145/3489517.3530546, 10.1145/1065579.1065685, 10.1109/igarss.2002.1026518, 10.1109/igarss.2007.4422913, 10.1109/igarss.2017.8127922), each with 2 subjects and 3 observations. Member paths are `sourceUrls[0]`, `doi` and `ids.doi`.
    - ORCID 0000-0002-3950-3209, with 2 subjects and 3 observations: `authors[0].sourceAuthorIds[0]`, `authorships[0].author.orcid` and `authorships[0].author.observed_orcids[0]`.
  - CONFLICT 4, all MULTIPLE_VALUES_ON_SUBJECT on OpenAlex orcid mentions: W2135148321, W2771167643 and W4293024177, each with 3 observations and 2 values; and W4293024177 with 5 observations and 4 values. The other two kinds: 0.
- Line counts: J03 observations 74, rejects 0, stats 45; J04 groups 6, conflicts 4, stats 27.
- Not linkage yield: the OpenAlex DOIs were allowlisted from these DBLP records.
- Interpretations listed in the JSON:
  - SUBJECT_KEYS is the number of S-family scopes (45).
  - J04 stats has one line per key with at least 2 observations, plus one per conflict.
  - The job agreed with both readings.
- Disagreements between script and job: none.

TEST RESULTS:
- Exit file `modules/hadoop/target/4d/a1/a1-adversarial.exit.txt` contains `exit=1`. 8 suites, 91 tests, 90 succeeded, 1 failed, 0 aborted, 0 `[warn]` lines.
- Per suite, run/failed: Synthetic 11/0, Demo 7/0, Bounds 15/0, Determinism 6/0, Integrity 18/1, Upstream 14/0, Gate 12/0, HadoopTestWiringSpec 8/0.
- The failure: `IdentifierIntegrityAdversarialSpec.scala:223`, asserted at :58, "one observation ID with two different normalized values is FAILED OBSERVATION_ID_COLLISION". Owner: hadoop-engineer.
  - Got `FAILED` with reason `SCHEMA_FAILURE` ("a scope counted 2 observations and listed 0").
  - The input is a hash-consistent J02 tamper: a second assertion at the same location gives the same eio1 with a different DOI.
  - Cause: the J03 key is `O␀namespace␀normalizedValue␀observationId` (JOBS.md:677). Two values under one ID therefore never meet in a reducer call, so J03 publishes both, and only J04 later fails.
  - 08 §3 requires FAILED `OBSERVATION_ID_COLLISION` for any same-ID, different-bytes repeat, before publication. The run still fails closed and openIdentifier refuses, but the reason is wrong and J03 is not stopped.
  - The same-value variant (another raw form of one DOI) is caught correctly, and that test passes.

Coverage, all passing except the one above:
- Preservation: exactly one observation per eligible location, with IDs, provenance, originRunId and originPolicyVersion, and the sia1 binding.
- Every ineligible value counted per namespace, including 10 N4 NOT_NORMALIZED_DOI.
- Fixture and unnormalized IDs at every origin.
- Namespace separation.
- Groups: H1, cross-source, member order and sourcePath, digest and ID.
- All three conflict kinds with their N2 scalars and counts: a DBLP multi-DOI work, two records sharing a DOI, and two mentions of one record sharing an ORCID.
- Skew: a group and a KEY_ON_MULTIPLE_RECORDS conflict of 12 observations, oversize under a limit of 4, complete through their pointers (digests recomputed).
- Bounds: every bound at its limit (succeeds) and one past it, giving REFUSED INPUT_LIMIT_EXCEEDED, RECORD_LIMIT_EXCEEDED, UPSTREAM_LINE_TOO_LARGE, a TOO_MANY_OBSERVATIONS reject, BOUND_EXCEEDED MAX_GROUP_BYTES, a work-directory breach, and TIMED_OUT. Invalid parameters are REFUSED.
- Determinism: C1, C2, C3, C5 and C6.
- Integrity: decode failure, drift, policy on work, mention and assertion, source mismatch, both M1 violations plus the one-way control, collision before maxGroupValues, IDENTICAL_REPEAT, and INTEGRITY precedence end to end with its control and the classifier.
- Upstreams REFUSED: J08 failed, REVOCATION_FAILED, missing outcome, tampered completion, outcome or part, wrong role, RunId or snapshot, and an invalid upstream set.
- I-G12, I-G13 and I-G16, both halves.
- Gate: I-G1, I-G3, I-G4, I-G6, I-G9 (both directions plus the open() guard), I-G10 (both), I-G15, and I-G17 (REVOCATION_FAILED and the fatal crash, after which the JVM is still usable).

VALIDATION RESULTS:
- Hashes: pre and post each list 294 paths, `identical=yes`, snapshot sha256 `7b2ea0cc6dae6fea4204a3647459816d3b8f6be1af0065303d706f7aa84cdd93`. `a1-adversarial.diff.txt` is empty.
- The pin report is byte-identical to `base.pin-4b1.txt`: the 3 differences predate this work.
- Gate files: `a1-adversarial.out.txt` sha256 e5c7c92c…afa; `a1-adversarial.exit.txt` sha256 cf205dbb…a22.

ASSUMPTIONS:
- J01 field rules come from phase-4b2 01 §5.
- The J02 assertion visit is copied from my 4C script (`tests/adversarial/hadoop/tools/expected_openalex_demo.py`), not imported.
- The consumed bytes for maxInputBytes are the J01 works and mentions files (08 §5 L2). Records and maxGroupBytes count read lines and observation lines without the LF. The job agreed with each of these.
- In I-G16 with the identifier revoked name occupied, I expected REVOCATION_FAILED with identifierPublished true (JOBS.md settle rule).

RISKS:
- Bounded memory under skew is not measured. Oversize groups and conflicts are shown complete only at 12 observations, and heap is not instrumented.
- I could not hit the maxWorkDirBytes and deadline bounds at their exact limit. They are tested by a breach and by a 1 ms deadline.
- maxGroupValues past its limit cannot be reached without a collision, which takes precedence (RR18).
- A DBLP REVOCATION_FAILED upstream could not be built, because DBLP seams have no afterCommit hook. It is covered by a tampered outcome and by a source REVOCATION_FAILED run.
- The real samples show logic only, not linkage yield.

MANUAL ACTION REQUIRED: none from me. Repairing the collision defect is hadoop-engineer's.
BLOCKED-ON OWNER: none for this order. Repair: hadoop-engineer.
BLOCKED-ON EVIDENCE: `modules/hadoop/target/4d/a1/a1-adversarial.out.txt` (FAILED line and message); `modules/hadoop/JOBS.md:677` (the J03 key).
NEXT GATE: a hadoop-engineer repair, then an a1 rerun under a new gate name (`a1-adversarial-2` in a fresh directory), then the orchestrator's real demonstration and P3, then code-reviewer.
````
