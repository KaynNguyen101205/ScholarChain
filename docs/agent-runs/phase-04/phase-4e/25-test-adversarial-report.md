# 4E step 6: test-engineer adversarial report (gate a1 PASSED) (stored verbatim by the orchestrator)

Copied from the agent's hand-back report. The harness's indentation was removed.

**Orchestrator checks, observed:**
- `modules/hadoop/target/4e/a1/a1-check.exit.txt` reads `exit=0`.
- `hashes/a1-check.diff.txt` is 0 bytes, and the output has 0 `*** FAILED ***` lines.
- The markTestRun lines are contractTests 696, core 1451, core212 1451, entityResolution 0, hadoop 1175, rag 0, services 0, sparkAnalytics 5 and storage 0, all Passed.
- `git diff --stat -- tests/adversarial` shows only HadoopTestWiringSpec.scala, +11 −1 (list entries).
- The frozen vector file is still `a6ea13be…`.

**Orchestrator dispositions:**
- The LOW (J06b `ACCEPTED`) and the INFO on deviation 5 go to hadoop-engineer as bounded order `26`, before step 7, so the demonstrations run on the final tree.
- The INFO on run (b) is recorded. On the tracked real samples, run (b) (`blockingMaxBlockSize` 2, cap 1) does NOT exercise the oversize ladder or P2: no key holds more than 2 subjects, and every mention has at most 1 cross-source partner. The 12 §9 expectation that run (b) "exercises the oversize ladder and P2" therefore does not hold on these samples. The ladder and P2 are shown only on SYNTHETIC runs (the ladder and p2-cap fixtures). This goes to the handoff as a limitation. No extra demonstration run was added outside the approved plan.

````text
## Summary

Gate a1 passed and no test is failing. `sbt check` exited 0, the hash bracket is identical, and the output has 0 `*** FAILED ***` lines. None of my new tests exposes a production defect: across 11 candidate runs, every block, coverage line, candidate (features and IDs), link, overflow record, coverage report value and JOBS.md-stated counter matched my independent expectations exactly. I found three things that are not failures:
- **LOW (hadoop-engineer):** J06b's README counter `ScholarChainIngest/ACCEPTED` is 0 in every run, and JOBS.md states no meaning for it. My reading was "= KEPT". This is recorded as a measurement only.
- **INFO (hadoop-engineer):** deviation 5's "structural equality of the parsed values" treats object key order as significant. A side whose keys are only reordered fails `MEMBER_SUMMARY_MISMATCH`. That fails closed, so the test asserts the safety property, not success.
- **INFO (orchestrator, against 12 §9):** run (b) does not exercise the oversize ladder or P2 on the real samples. No key there holds more than 2 subjects, and every mention has at most 1 cross-source partner. On real data, (a) and (b) differ only in the recorded configuration. The synthetic runs cover the ladder and P2 instead.

STATUS: COMPLETE
OWNER: test-engineer
WORK ORDER: 4E-TEST-ADVERSARIAL-1, step 6 of next-slice-4e/15 (docs/agent-runs/phase-04/phase-4e/24-test-adversarial-order.txt). Build variants: the tests/adversarial tree (Scala 3, compiled in hadoop's Test configuration against core and hadoop); contractTests (Scala 3, test only, against core), used for the step 4 fixes only; standard-library Python. No change to modules/** or to build files.

FILES CREATED (lines):
- Under /home/namkhanh/ScholarChain/tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/:
  - CandidateAdversarialSupport.scala (688): helpers, the field-by-field expectation comparator, and seam classes (link mappers for drop, duplicate, rekey, orphan and inline target; pair mappers for side alteration and key reordering; a failing J06b reducer)
  - CandidateAdversarialFixtures.scala (123): the P2, ladder and edge fixtures, with hand derivations, and the shared p2Cap1/2/3 runs
  - CandidateExpectationAdversarialSpec.scala (227)
  - CandidateCapAdversarialSpec.scala (233)
  - CandidateLinksAdversarialSpec.scala (174)
  - CandidateConfigAdversarialSpec.scala (158)
  - CandidateUpstreamAdversarialSpec.scala (256)
  - CandidateGateAdversarialSpec.scala (291)
  - CandidateDeviationAdversarialSpec.scala (193)
  - CandidateBoundsAdversarialSpec.scala (51)
- /home/namkhanh/ScholarChain/tests/adversarial/hadoop/expected/:
  - candidate-demo-a.expected.json (sha256 8875169b…)
  - candidate-demo-b.expected.json (e808c408…)
  - candidate-synthetic-{p2-cap1,p2-cap2,p2-cap3,p2-keys1,p2-keybytes14,ladder-ctx100,ladder-ctx1,edge}.expected.json
  - configs/{p2-cap1,p2-cap2,p2-cap3,ladder-ctx100,ladder-ctx1}.conf (synthetic placeholder profiles)
- /home/namkhanh/ScholarChain/tests/contracts/src/test/resources/contracts/candidate-digest-vectors.independent.json (dedd6674…; 6 memberDigest and 3 blockDigest vectors)
- /home/namkhanh/ScholarChain/tests/contracts/src/test/scala/scholarchain/contracts/CandidateDigestContractSpec.scala (91)

FILES MODIFIED:
- HadoopTestWiringSpec.scala: list entries only. The diff is +11 −1: the comma after the last entry, plus 10 new entries.
- CandidateRecordContractSpec.scala: the three `|| true` assertions (21 finding 1) were replaced with assertions of the actual behavior, each labelled RESIDUAL:
  - coverage membership of a DBLP mention with an OpenAlex SourceRef is accepted (isRight); the producer binds the source;
  - CandidateFeatures.compute on two DBLP mentions in PairOrder is accepted (isRight); compute does not apply P1, fromSides does;
  - CandidateBlockLink.of with family R1 for an RW block is accepted (isRight); the record does not check family or level against the block ID.
- tests/contracts/tools/candidate_expected.py (2705 lines, sha256 5bfad5b2…). The change is insertion-only, proven against the frozen 3843636b… copy: 3 inserted hunks, 0 removed lines. It adds the modes `digests [--check]`, `run` and `compare`, plus docstring lines.
  - The frozen vector file is unchanged: sha256 a6ea13be….
  - `--check` stdout and stderr are byte-identical to the output before the edit.
  - Upstream-mode output is byte-identical (cmp).

COMMANDS RUN:
- Logs are in modules/hadoop/target/4e/a1/logs/dev01 to dev13. These dev runs had compile errors, format errors and my own test bugs; each was fixed before the gate.
- python3 -I -B candidate_expected.py --check / digests / digests --check / run ×12 / compare ×3: every one exit 0, except a deliberate mismatch check of compare, which reported 13 differences.
- Gate: gate-hash pre exited 0. Then `offline-sbt.sh check`, from 03:19:33 to 03:26:01, wrote exit=0. Gate-hash post exited 0 at 03:26:10, after the exit file existed.

TEST RESULTS (a1-check markTestRun lines; all Passed; 0 "*** FAILED ***"):
- contractTests 696 (689 before, plus 7 new)
- core 1451
- core212 1451
- entityResolution 0
- hadoop 1175 (1054 before, plus 121 new adversarial tests)
- rag 0
- services 0
- sparkAnalytics 5
- storage 0
- Failures: none. No owner is named, because nothing fails.

VALIDATION RESULTS:
- Exit file: modules/hadoop/target/4e/a1/a1-check.exit.txt reads exit=0 (mtime 03:26:01.587).
- Hashes:
  - pre: "a1-check paths=381 pin-differences=3". The pin lines are the 3 base.pin-4b1 lines: core domain/README.md, HadoopTestWiringSpec.scala and SpikeScratchContainmentSpec.scala.
  - post: "paths=381 identical=yes sha256-of-snapshot=6bd36b18c5385b9013e616c219a26b3f8d8fe31883b42b48c0d5b7b89983b7ee".
  - a1-check.diff.txt is 0 bytes.
  - The marker .claude/.last-test-run was written at 03:26:00.9.
- sha256sum -c base.pre.sha256 | grep -v ': OK$': 25 lines. These are the 24 lines from 23 plus HadoopTestWiringSpec.scala (closed list, 14 A-10). All 25 read FAILED:
  - modules/core/src/main/scala/scholarchain/config/{ConfigComponents,ConfigFields,ConfigModel,ConfigProblem}.scala
  - modules/core/src/main/scala/scholarchain/domain/{Ids,StableIds}.scala
  - modules/core/src/test/resources/config/{README.md,bad-types-v1,blank-values-v1,complete-v1,missing-version,secret-looking-v1,wrong-version}.example.conf
  - modules/core/src/test/resources/domain/README.md
  - modules/core/src/test/scala/scholarchain/config/{ConfigComponentSpec,ConfigDefaultsSpec,ConfigLoaderSpec,ConfigTestSupport}.scala
  - modules/hadoop/JOBS.md
  - modules/hadoop/src/main/scala/scholarchain/hadoop/PublicationGate.scala
  - tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/HadoopTestWiringSpec.scala
  - tests/contracts/src/test/scala/scholarchain/contracts/{ConfigComponentContractSpec,ConfigContractSpec,ConfigEnvironmentContractSpec,ConfigFixtures}.scala
  - "sha256sum: WARNING: 25 computed checksums did NOT match"
- Versions: Python 3.12.3 (GCC 13.3.0); unicodedata 15.0.0; JDK 17.0.20.1 (specification 17, Unicode 13.0).

COVERAGE OF THE ORDER (each item passes):
- P2:
  - at the cap and one above: cap 3 and cap 2 (DBLP Lees at 3 partners, OpenAlex Lees at 2);
  - both sides over the cap at cap 1: 6 withheld candidates counted once each, while the records' withheldPairs sum to 12;
  - maxOverflowSubjects at 4 is BOUND_EXCEEDED before J06b; at 5 the run succeeds;
  - withheld candidates and links are absent from every gate path and present only in staged outputs;
  - overflow records, WITHHELD_PAIR, and RECORDS_WITHOUT_CANDIDATE by reason and kind (2/3/3/4), PARTNERS_WITH_WITHHELD 3;
  - J08: the DBLP upstream tree and its published pairs are byte-identical after the run;
  - P1 and PairOrder.
- A-14:
  - a withheld pointer-form candidate's 2 links are not published (WITHHELD_LINK 2);
  - a link dropped is FAILED LINK_MISMATCH; a link sent twice is a typed INTEGRITY failure; links rekeyed (digest mismatch), orphaned (absent candidate) or pointed at an inline candidate are each FAILED LINK_MISMATCH.
- A-6 and A-12: a candidate line of 2484 B and a staged link line of 678 B each pass exactly at the limit, and are CANDIDATE_LINE_TOO_LARGE / LINK_LINE_TOO_LARGE one byte below it.
- D4:
  - each of the three fields absent, 0, one past its range or a non-integer is REFUSED CONFIG_REFUSED with no run directory and no run root, and the bad value is not echoed;
  - a missing storage.rawBucket and a missing file are refused;
  - every field at the end of its range succeeds;
  - all 8 values (977/971/67, 59, 4091, configVersion, a SHA-256 I computed, base commit) are in the manifest, the completion and the outcome, and the manifest and completion agree.
- P4 (IDENTIFIER_REJECTS_PRESENT) and UPSTREAM_SET_INCONSISTENT: an identifier run on another DBLP run with the same records, a byte-identical DBLP copy at another path, and an identifier run with one upstream are each refused.
- C-G counterparts:
  - C-G14: no run-outcome.json for each of the three roles, a FAILED identifier run, and a REVOCATION_FAILED source run are each refused;
  - C-G7: upstream trees unchanged;
  - C-G16: REVOKED, or REVOCATION_FAILED with the run still reported published;
  - C-G1, C-G3, C-G4, C-G6;
  - C-G8: 5 seams;
  - C-G9: other gates, the 7 job names, internal outputs never exposed;
  - C-G10;
  - C-G15: an appended part, a hash-consistent drop, a count mismatch (COMPLETION_MISMATCH), a tampered side input;
  - C-G17: a fatal error after the commit.
- Hadoop deviations:
  - 3: nine refusal kinds write no outcome and no directory;
  - 1: the overflow records are in J06b's job completion, which also lists the side-input hash, and each names its mention's bound source;
  - 5: as above;
  - 11: per-task above total is accepted; total 12 of 13 is MAX_PAIRS_TOTAL before J06a; per-task 1 is MAX_PAIRS_PER_TASK.
- Bounds: maxOversizeKeys at 6 succeeds and at 5 is BOUND_EXCEEDED; MAX_BLOCK_BYTES is reached before oversize.
- Determinism: ladder at R=3 equals the same expectation.

EXPECTATION COMMAND LINES (repository root; replace the <..> run directories with fresh committed ones):
  python3 -I -B tests/contracts/tools/candidate_expected.py run --dblp-run <DBLP_RUN_DIR> --source-run <SOURCE_RUN_DIR> --identifier-run <IDENTIFIER_RUN_DIR> --config docs/agent-runs/phase-04/phase-4e/tools/demo-a.conf --max-keys-per-subject 64 --max-key-bytes 4096 --max-inline-block-ids 32 --max-pairs-total 5000 --max-overflow-subjects 10000 --max-oversize-keys 10000 --label demo-a --out tests/adversarial/hadoop/expected/candidate-demo-a.expected.json
  (run (b): demo-b.conf, --label demo-b, ...-demo-b.expected.json)
  To compare: python3 -I -B tests/contracts/tools/candidate_expected.py compare --expected <file> --candidate-run <candidate run dir> [--runner-stdout <LocalCandidateRunner stdout>]. Exit 1 on any difference. Differences in interpreted counters are listed separately.
  Computed from baseline real-r1, openalex-r1 and identifier-r1. The snapshot labels must be 2026-10-03, api-pilot-2026-11-02 and 2026-10-03__api-pilot-2026-11-02, as in tools/candidate-demo.sh.
SUMMARY COUNTS, runs (a) and (b), identical:
- 120 blocks, all at L0: 56 EXPANDED, 64 SINGLETON, 0 oversize
- 217 coverage lines
- 24 candidates (19 MENTION, 5 WORK), all inline, all published
- 0 links, 0 overflow
- 59 subjects: 48 with a candidate; NO_CROSS_SOURCE_PARTNER 6 mentions and 5 works
- Σ|D||O| = 56; withinSourcePairsNotEmitted 0; largestBlockPerLevel [2,0,0]
- The recorded configuration SHA-256 differs between (a) and (b) (b: fedee463…)

HADOOP SOURCES READ:
- For counter names, groups and job names (used by the expectation): modules/hadoop/src/main/scala/scholarchain/hadoop/CandidateCounters.scala.
- For layout, counter meanings and invariants: modules/hadoop/JOBS.md (the new section).
- For the format only of the outcome's coverageReport key names: CandidatePipeline.scala outcomeTree.
- To build the seams, and only for API and class names, not for expected values: CandidatePipeline.scala (params, bounds, seams, refusals, finalize/settle), CandidatePublication.scala (layout names, openCandidate), CandidateJoinJobs.scala (mapper and reducer classes, StagedLinkCodec; PairReducer was read after the dev-5 observation to explain it), CandidateSubjectJobs.scala (base classes), LocalCandidateRunner.scala (stdout format), CandidateTestSupport/CandidateCapSpec/CandidateSeamSpec (API shape).
- Record wire field names: the core 4E goldens (format only).
- No value in any expectation came from hadoop or core code.

ASSUMPTIONS:
- The expected files are at tests/adversarial/hadoop/expected/, the explicit path in the order. The 4D files are under src/test/resources/expected/.
- The demo spec reads the orchestrator's demo-a.conf and demo-b.conf from docs/agent-runs/phase-04/phase-4e/tools/ (read-only), so the recorded configuration SHA-256 matches step 7.
- Readings for counters JOBS.md leaves open are listed in each file under interpretedCounters. Only J06b ACCEPTED disagrees.

RISKS:
- Several 12 §9 cases are covered only at core or contract level, or by hadoop's own specs, not by my run-level tests: name, title and year text cases; the oversize K/M/S J04 conflicts; FRAGMENT_BOUND_EXCEEDED and the other INTEGRITY reasons through seams; maxSummaryBytes and maxGroupBytes; C2, C4 and C5 determinism.
- compare's --runner-stdout path was exercised only on a synthetic stdout file.
- Residual RR-4E-1 stands: a link's family and level are not checked against its block ID by any check I found (contract residual 3).
- Every candidate-run spec is SYNTHETIC, except the two demo runs. The demo runs are real record shapes only: nothing here establishes scale, skew, recall or linkage quality.

MANUAL ACTION REQUIRED:
- hadoop-engineer states J06b ACCEPTED's meaning in JOBS.md (LOW), and clarifies deviation 5's key-order semantics (INFO).
- The orchestrator records that run (b) does not exercise oversize or P2 on these samples.
- Leftovers: the tests/contracts/tools/__pycache__ .pyc carried from 12, and run directories under modules/hadoop/target/adversarial-hadoop. Nothing was deleted.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: step 7, the orchestrator's demonstrations (a) and (b), compared with the expected files through compare mode, and the P3 preservation runs; then the step 8 code-reviewer.
````
