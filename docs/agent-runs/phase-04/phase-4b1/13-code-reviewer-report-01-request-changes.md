# code-reviewer report 01, work order 4B1-REVIEW-1 (stored by the orchestrator, as delivered)

VERDICT: REQUEST_CHANGES

One Medium test gap (F1) blocks approval. It is undisclosed and sits on a hard boundary in the human order. I found no correctness defect in the delta. F2 to F4 are Low and can be recorded without code changes, except as noted.

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: 4B1-REVIEW-1. Base fcdd3cfd5c7707cbef32b6f2dc4324430a4d194d, uncommitted delta. Variants: core (Scala 3), core212 (Scala 2.12), hadoop (Scala 3), contractTests (Scala 3).
FILES CREATED: None
FILES MODIFIED: None
COMMANDS RUN: None. I used read-only file tools only.
TEST RESULTS: None run by me. Supplied log `/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4b1/raw/repair/r2-gate2-check.out.txt`, lines 3175-3185: contractTests 541, core 1052, core212 1052, hadoop 84, sparkAnalytics 5, all Passed, wrapper_exit=0. It has no [warn], [error] or `*** FAILED` lines.

## Findings

### F1. Medium: nothing tests that the spike's Hadoop scratch paths stay in its work directory
- **File and line:** `/home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/spike/LocalJobSpike.scala:245-253` holds the behavior. A search for `hadoop-tmp` across modules/hadoop/src and tests/adversarial/hadoop hits only lines 246-252 of that file, so no test references it. `/home/namkhanh/ScholarChain/tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/SpikeResultSpec.scala:91-95` checks only the work directory's own location.
- **Concrete failure input:** delete lines 250-253 of `LocalJobSpike.scala`, so `hadoop.tmp.dir` and the three paths fall back to Hadoop defaults under `/tmp`. Jobs would still succeed and verify, and no spike test looks at those paths.
- **Why the existing check does not cover it:** `IndependentJobSpec.scala:174-185` asserts only that independent job's own directories. Its `/tmp` name snapshot (lines 108-115) would notice a spike leak only by chance, when the directory first appears between its two snapshots. Once that directory exists, it never fires again.
- **Basis:** this comes from reading the code. I did not run the mutation.
- **Expected impact:** a regression of the human order's "Write only under a fresh task-specific directory in modules/hadoop/target/" (00-work-order.txt:157-158) passes `check`. It also breaks the CLAUDE.md rule that every behavior change has a feature test. Report 09's "RULES WITH NO TEST" list does not disclose this. The only stated evidence is two manual `/tmp` statements (07:102, 11:55), and no raw log holds either.
- **Current behavior is correct.** The config sets all four paths under the work directory, and a Glob of `/tmp/hadoop*` at review time found no entry directly under `/tmp`.
- **Owning agent:** test-engineer, in tests/adversarial/hadoop. A real-run assertion that `hadoop-tmp/local` and `hadoop-tmp/staging` exist after the job would follow the pattern at `IndependentJobSpec.scala:178-179`.

### F2. Low: several report claims have no raw output in the evidence
- **File and line:** `/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4b1/03-domain-engineer-report.md:69-77`; `05-build-engineer-report.md:61-66`; `07-hadoop-engineer-report.md:102`; `11-hadoop-engineer-repair-report.md:55`; requirement at `00-work-order.txt:215-216`.
- **Concrete failure input:** the raw/ tree has no domain or build directory, and a search for "mutat" in raw/ hits only hadoop test logs. These claims therefore cannot be replayed:
  - the eight mutant kills
  - the first jar intersection counts and the 532-file positive control
  - both `/tmp` listings
- **Also:** `vector_power.py`, behind the 21-of-21 claim, exists only in the session scratchpad. Its output is archived, but the script is not.
- **Expected impact:** those statements remain owner claims. The integrated logs do cover both TextNormalizationSpec runs (check log lines 1797 and 2675), test discovery, and the final jar listing.
- **Owner:** orchestrator. Label these as unverified claims in the final report rather than rewriting earlier evidence.

### F3. Low: the review order's file count is wrong
- **File and line:** `/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4b1/12-code-reviewer-work-order.txt:16` says "20-file".
- **Concrete failure input:** `raw/integrated/03-changed-files.txt` and its `.sha256` each list 18 files. The on-disk Globs and the git status snapshot show no authored file outside those 18. The stray .pyc would make 19.
- **Expected impact:** a final report copying "20" would misstate the delta. No unreviewed file exists.
- **Owner:** orchestrator.

### F4. Low: the claim about the golden file's independent computation cannot be replayed
- **File and line:** `/home/namkhanh/ScholarChain/modules/core/src/test/resources/domain/README.md:16-17`; `/home/namkhanh/ScholarChain/modules/core/src/test/scala/scholarchain/domain/TextNormalizationSpec.scala:20-21`.
- **Concrete failure input:** report 03:84 says the Python program was inline and is not stored. Unlike `gen_id_vectors.py`, it has no retained source and no `--check`.
- **Expected impact:** the golden file's independence is unverifiable, and adding a case means rewriting the generator. This is mitigated by the separately generated contract vectors, which do have `--check`.
- **Owner:** domain-engineer.

## Orchestrator observations
- **Tree:** consistent. The session-start git status shows nothing staged and no controlled file, project/ path or .scalafmt.conf changed. I could not recheck it live.
- **Integrated check and boundary:** confirmed, including "9 projects, 27 classpaths, clean" at check log lines 12 and 15.
- **Assembly:** confirmed. The log says "up to date" and the listing shows 4923 entries with 0 test, spike or adversarial entries. The 4 TextNormalization entries match the 4 outputs in core's class directory. File times order as TextNormalization.scala, then the jar, then the spike sources.
- **Offline control:** the script text matches, and the logs show Java 17.0.20.1.
- **Final tree:** no listed source is newer than `.claude/.last-test-run`. I did not recompute the SHA-256 values because I have no hashing tool.

## Review focus results
1. **Normalization:** matches the frozen plan. This covers NFC, the 25-code-point literal set, blank handling, Locale.ROOT and non-echoing errors. No path throws for any input. Idempotence holds by reasoning and by the exhaustive tests.
2. **Lexical DOI:** wrapper list, single unwrap, ASCII-only comparison, `original`, shape boundaries and wording are all correct. There is no multi-value API.
3. **Scope:** clean. Core has no parser, policy, threshold, markup or identity logic, and there is no Hadoop-to-entityResolution edge.
4. **Scala compatibility:** the shared source is valid for both variants. core and core212 each ran 1052 tests with no warnings.
5. **Build:** only the hadoop Test roots changed, and D3 option B is honored. Tests stay out of the jar, and the ScalaBoundary tables are unchanged. D3 says resources "if needed"; WO 04 mandated the root, no such directory exists, and it is harmless.
6. **Spike:** it is a real Job with shuffle and two reducers. No path reports success after failure. Refusals all happen before the first write, and the path guard handles links, `..` and prefix siblings. Verification uses fixed expected values, and independent tests check the bytes on disk. The only gap is F1.
7. **Tests:** I found no expectation derived from the code under test, no test-order dependence, and no suite-to-suite race on the probe counters. Temp files in `/tmp` are removed. F1 is the one case where behavior could break with tests still green.
8. **Honesty:** no report or comment claims DBLP support, ORCID ingestion, linkage quality, the two-job gate, EMR capability or reducer concurrency. Counts in reports 09 and 11 reconcile with the logs and sources. Gaps are F2 to F4.

VALIDATION RESULTS: all 18 listed files, the reports, the supplied logs and the pinned README sections were read. Each finding was checked against the files.
ASSUMPTIONS: statements about Hadoop default paths come from the Hadoop defaults and repository evidence, not from a run.
RISKS, carried and not new:
- A `lexicalDoi` Right can exceed the token limit (1024 units), and `WorkRecord.doi` would then reject it.
- The 8-second hang tests can flake under heavy load.
- A link changed between the check and the first write is uncovered.
- The test resource root is unexercised.
- The .pyc adds no risk beyond a broad `git add`. It is not ignored, `python3 -I` does not load it for the script, and the Stop hook considers only project/*, *.scala and *.sbt paths.

MANUAL ACTION REQUIRED: None beyond the known .pyc.
BLOCKED-ON OWNER: None.
BLOCKED-ON EVIDENCE: None.
NEXT GATE: test-engineer closes F1 and runs its gates, then the integrated check, then re-review limited to that change. Phase 4 is not complete.

---

Orchestrator disposition:
- F1: routed to test-engineer (14-review-repair-work-order.txt).
- F2: orchestrator. vector_power.py and a fresh /tmp listing are archived in raw/; remaining claims are labelled owner claims in the final report. Earlier evidence is not rewritten.
- F3: corrected in 12-code-reviewer-work-order.txt right after issue, before this report arrived.
- F4: carried, owner domain-engineer. Low, and mitigated by the separately generated contract vectors with --check.
