# 4E step 5: hadoop-engineer report (stored verbatim by the orchestrator)

Copied from the agent's hand-back report. The harness's indentation was removed.

**Orchestrator checks, observed:**
- `modules/hadoop/target/4e/h1/h1-focused.exit.txt` and `h1-check.exit.txt` both read `exit=0`.
- Both `hashes/*.diff.txt` files are 0 bytes.
- The markTestRun lines of h1-check are contractTests 689, core 1451, core212 1451, entityResolution 0, hadoop 1054, rag 0, services 0, sparkAnalytics 5 and storage 0, all Passed, with 0 `*** FAILED ***` lines.
- `git diff --stat -- modules/hadoop` shows only JOBS.md (+234) and PublicationGate.scala (+11 −1), both on the closed list.
- The deviations listed below go to the adversarial step 6 order (`24`) and to the final review (step 8).

````text
STATUS: COMPLETE
OWNER: hadoop-engineer
WORK ORDER: 4E-HADOOP-1, step 5 of next-slice-4e/15 (/home/namkhanh/ScholarChain/docs/agent-runs/phase-04/phase-4e/22-hadoop-order.txt). It covers the seven-job candidate run: J05i, J05s, J05-L0, J05-L1, J05-L2, J06a and J06b.

BUILD VARIANT: modules/hadoop (sbt project `hadoop`), Scala 3, built against `core`. I did not touch the Scala boundary: no change to modules/core, core212, Spark or the build.

FILES CREATED (line counts after scalafmt):
- Main code, under /home/namkhanh/ScholarChain/modules/hadoop/src/main/scala/scholarchain/hadoop/:
  - CandidateCounters.scala (550): job names, roles, INTEGRITY catalog, bound kinds, counter catalogs, keys, partitioner, job keys
  - CandidateSubjectJobs.scala (1025): J05i, J05s, the attachment codec, the CandidateBinding checks, and the base mapper and reducer
  - CandidateBlockJobs.scala (665): J05-Li
  - CandidateJoinJobs.scala (791): J06a and J06b
  - CandidatePipeline.scala (2213): driver, CandidateBounds.design, params, seams, result, CandidateInvariants
  - CandidatePublication.scala (1121): CandidateUpstreams, the completion codec and writer, and CandidateGate with `openCandidate` and `openCandidateInRun`
- Tests, under /home/namkhanh/ScholarChain/modules/hadoop/src/test/scala/scholarchain/hadoop/:
  - Support: CandidateTestSupport.scala (336), LocalCandidateRunner.scala (293)
  - Specs: CandidateFinalizationSpec (151), CandidateUpstreamSpec (175), CandidateConfigSpec (235), CandidateRecordingSpec (102), CandidateCapSpec (123), CandidateGateSpec (138), CandidateSeamSpec (186), CandidateBoundsSpec (183), CandidateDeterminismSpec (133), CandidateCounterBudgetSpec (56), CandidateInvariantSpec (171)
- Local profile fixture: /home/namkhanh/ScholarChain/modules/hadoop/src/test/resources/candidate/candidate-local-profile-v1.conf (23). Placeholder buckets; values 1000/1000/100.

FILES MODIFIED (closed list only):
- PublicationGate.scala, +11 −1:
  - the enum case `CandidateGateRequired("CANDIDATE_GATE_REQUIRED")`, next to `IdentifierGateRequired`;
  - one refusal branch in `open` for `CandidateJobNames.All`. The existing first `if` became `else if`.
- JOBS.md, +234 −0: one section appended at the end. Existing text is unchanged.
- `openCandidate` is in a NEW file (CandidatePublication.scala, `CandidateGate.openCandidate`), so PublicationGate's private helpers stay untouched.
- No existing test lists every `PublicationRefusal` case: I searched modules/hadoop/src/test and tests/adversarial. No BLOCKED-ON was needed.

COMMANDS RUN (all through the offline wrapper, one sbt at a time; dev logs in modules/hadoop/target/4e/h1/logs/):
- dev01 hadoop/compile: exit 1 (my own type errors)
- dev02 hadoop/compile: exit 0
- dev03 testOnly CandidateFinalizationSpec: exit 0 (7 passed)
- dev04 testOnly Candidate*: exit 1 (compile errors in my specs)
- dev05 testOnly Candidate*: exit 1 (5 failures; fixed as described below)
- dev06 testOnly Candidate*: exit 0 (75 passed)
- dev07 hadoop/scalafmtCheckAll: exit 1 (one of my files)
- dev08 scalafmtOnly: exit 1 (I passed relative paths)
- dev09 scalafmtOnly on my files only, then scalafmtCheckAll and Test/scalafmtCheckAll: exit 0
- Gate h1-focused:
  - gate-hash pre: exit 0
  - `offline-sbt.sh "hadoop/testOnly scholarchain.hadoop.Candidate*"`: exit=0. The pattern is as ordered, and every spec of mine is named Candidate*.
  - gate-hash post: exit 0, taken after the exit file existed
- Gate h1-check:
  - gate-hash pre: exit 0
  - `offline-sbt.sh check`: exit=0. The tool moved it to the background; I took the post-hash only after the completion notice and after the exit file existed.
  - gate-hash post: exit 0
- `sha256sum -c ... | grep -v ': OK$'`: the lines are below.

TEST RESULTS:
- h1-focused: 75 succeeded, 0 failed.
- h1-check markTestRun lines: contractTests 689, core 1451, core212 1451, entityResolution 0, hadoop 1054 (979 before, plus 75 new), rag 0, services 0, sparkAnalytics 5, storage 0. All Passed, then `[success]`. The marker was refreshed (.claude/.last-test-run 02:34).

VALIDATION RESULTS:
- Gate directories:
  - /home/namkhanh/ScholarChain/modules/hadoop/target/4e/h1: outputs h1-focused.* and h1-check.*
  - /home/namkhanh/ScholarChain/modules/hadoop/target/4e/h1/hashes
- Both brackets are identical, with empty diff files:
  - pre h1-focused: paths=354, pin-differences=3
  - post h1-focused: identical=yes, sha256-of-snapshot=032f3c63f889a7bb4b2579c908cc797818edb60784d076bea59ea3c9684dc5c0
  - pre h1-check: paths=354, pin-differences=3
  - post h1-check: identical=yes, same snapshot hash 032f3c63…
- The pin report equals base.pin-4b1.txt exactly: core domain/README.md, HadoopTestWiringSpec.scala and SpikeScratchContainmentSpec.scala.
- `sha256sum -c` lines, every one reported:
  - Under modules/core/src/main/scala/scholarchain/config/: ConfigComponents.scala, ConfigFields.scala, ConfigModel.scala, ConfigProblem.scala: FAILED
  - Under modules/core/src/main/scala/scholarchain/domain/: Ids.scala, StableIds.scala: FAILED
  - Under modules/core/src/test/resources/config/: README.md, bad-types-v1.example.conf, blank-values-v1.example.conf, complete-v1.example.conf, missing-version.example.conf, secret-looking-v1.example.conf, wrong-version.example.conf: FAILED
  - modules/core/src/test/resources/domain/README.md: FAILED
  - Under modules/core/src/test/scala/scholarchain/config/: ConfigComponentSpec.scala, ConfigDefaultsSpec.scala, ConfigLoaderSpec.scala, ConfigTestSupport.scala: FAILED
  - modules/hadoop/JOBS.md: FAILED
  - modules/hadoop/src/main/scala/scholarchain/hadoop/PublicationGate.scala: FAILED
  - Under tests/contracts/src/test/scala/scholarchain/contracts/: ConfigComponentContractSpec.scala, ConfigContractSpec.scala, ConfigEnvironmentContractSpec.scala, ConfigFixtures.scala: FAILED
  - sha256sum: WARNING: 24 computed checksums did NOT match
  - These are the 22 earlier closed-list files plus my two closed-list files. No other existing file changed.

JOB CONTRACTS: the full contracts are in the new JOBS.md section. In short:
- J05i, scope (ns, value):
  - It attaches the G group and the K and M conflict IDs to each observation, in O(1) memory.
  - Checks: ORPHAN_EXACT_RECORD, EXACT_COUNT_MISMATCH, and scope membership through core `conflictContains`.
- J05s, keyed by the record's (st, snap, recordId) from each input's own SourceRef:
  - It builds sides only through `CandidateSide.forWork` and `forMention`.
  - Each side passes the `CandidateBinding.problem` check, otherwise SIDE_BINDING_MISMATCH.
  - Bounds: MAX_GROUP_BYTES and MAX_SUMMARY_BYTES.
- J05-Li:
  - `evaluate` runs only at levels a subject reaches. The parent check uses the hashed side input, with SIDE_INPUT_CHANGED on a mismatch.
  - Oversize members are streamed into the digest. A coverage-codec refusal is INTEGRITY, never filtered.
  - It writes blocks, coverage, block-input, oversize-keys and stats.
- J06a:
  - It streams the D×O pairs and emits directed fragments.
  - Fragment bound = max(1, C) + 3 × maxKeysPerSubject + 3.
  - The candidate comes from `MatchCandidate.fromSides`, in pointer form above maxInlineBlockIds. Staged links carry leftId.
  - Line limits: CANDIDATE_LINE_TOO_LARGE and LINK_LINE_TOO_LARGE.
- J06b:
  - The overflow set comes from fanout and is a hash-checked side input.
  - It keeps a candidate only when neither side overflows, and publishes links only for kept candidates.
  - It applies `formProblems` with the run's maxInlineBlockIds. WITHHELD_PAIR counts each withheld candidate once, from its left scope.
  - It counts RECORDS_WITHOUT_CANDIDATE by reason and kind, and PARTNERS_WITH_WITHHELD.

COUNTERS MEASURED (CandidateCounterBudgetSpec, broad run; each job reports exactly its catalog, budget 64):

| Job | Measured | Catalog |
|---|---|---|
| J05i | 18 | 9 README + INPUT_OBSERVATIONS, INPUT_GROUPS, INPUT_CONFLICTS_K/M, SKIPPED_CONFLICTS_S, ATTACHED_GROUP, ATTACHED_CONFLICT_K/M, SINGLE_SUBJECT_VALUES |
| J05s | 16 | 9 README + INPUT_DBLP_WORKS, INPUT_SOURCE_WORKS, INPUT_ATTACHED, INPUT_CONFLICTS_S, SIDES_WORK, SIDES_MENTION, ATTACHED_CONFLICT_S |
| J05-L0, L1, L2 | 46 each | 9 README + KEYS_<F>×7 + NOBLOCK_<OUTCOME>_<F>×23 (from the BK §11 table) + BLOCKS_<D>×4 + PARENT_MEMBERSHIPS_IN, PARENTS_WITH_KEYS, SUBJECTS_IN |
| J06a | 19 | 9 README + PAIR_FRAGMENTS, WITHIN_SOURCE_PAIRS_NOT_EMITTED, EXCLUDED_×3, CANDIDATES_MENTION/WORK, FANOUT_SUBJECTS, POINTER_FORM_CANDIDATES, STAGED_LINKS |
| J06b | 23 | 9 README + SUBJECTS_IN, KEPT, WITHHELD_PAIR, WITHHELD_LINK, PUBLISHED_LINKS, CANDIDATE_OVERFLOW, SUBJECTS_WITH_CANDIDATE, PARTNERS_WITH_WITHHELD, RECORDS_WITHOUT_CANDIDATE_<REASON>_<KIND>×6 |

REJECT TOTALS: 0. There is no per-record reject path, so the completion records `rejects = 0` and the gate requires it. The coverage outcomes are the only per-record outcomes.

DRIVER INVARIANTS (`CandidateInvariants`). A failure is FAILED INVARIANT_MISMATCH. 64 named checks were evaluated and listed in CandidateInvariantSpec.
- J05i:
  - ACCEPTED = identifier observations = INPUT_OBSERVATIONS = attachments lines
  - INPUT_GROUPS = groups
  - K + M + SKIPPED_S = conflicts
  - INPUT = observations + groups + conflicts
  - SCHEMA_FAILURE = 0; EMITTED_PAIR = 0
- J05s:
  - INPUT_ATTACHED = J05i ACCEPTED
  - INPUT_CONFLICTS_S = J05i SKIPPED_S
  - DBLP and source works = pre-scanned lines
  - SIDES_WORK = work lines = ACCEPTED
  - SIDES_MENTION = J01 + J02 mentions lines. This is unconditional; A-16 is confirmed at DblpJobs.scala:159-166 and SourceNormalizeJob.scala:297-300.
  - subjects lines = sides
  - INPUT = sum of the inputs; SCHEMA_FAILURE = 0; EMITTED_PAIR = 0
  - plus the binding stream check
- J05-Li:
  - SUBJECTS_IN = sides
  - ΣKEYS = Σ members
  - coverage lines = memberships + ΣNOBLOCK
  - blocks lines = ΣBLOCKS = stats lines
  - OVERSIZE_BLOCK = oversize-keys lines = oversize blocks
  - MISSING_KEY = ΣNO_KEY
  - no TOO_MANY_KEYS at W1, W2 or W3 (21 finding 4; KEY_TOO_LONG with keyCount ≥ 2 at a single-key level is INTEGRITY in the mapper)
  - SCHEMA_FAILURE = 0; EMITTED_PAIR = 0
  - Level 0: PARENTS_WITH_KEYS + ΣNOBLOCK = works×4 + mentions×3, and PARENT_MEMBERSHIPS_IN = 0
  - Level i ≥ 1: PARENT_MEMBERSHIPS_IN = OVERSIZE_REKEYED members at level i−1 = PARENTS_WITH_KEYS + ΣNOBLOCK, and no NO_KEY
- J06a:
  - INPUT = block-input lines
  - PAIR_FRAGMENTS = 2(Σ|D||O| − EXCLUDED)
  - EMITTED_PAIR + DUPLICATE = PAIR_FRAGMENTS/2
  - staged lines = EMITTED_PAIR = CANDIDATES_MENTION + CANDIDATES_WORK
  - Σfanout = 2 × EMITTED_PAIR
  - fanout lines = FANOUT_SUBJECTS
  - links-staged lines = STAGED_LINKS
  - WITHIN_SOURCE = stats
  - SCHEMA_FAILURE = 0
- J06b:
  - KEPT + WITHHELD_PAIR = J06a EMITTED_PAIR
  - KEPT = candidates lines = EMITTED_PAIR
  - PUBLISHED_LINKS = links lines
  - links lines + WITHHELD_LINK = links-staged lines
  - CANDIDATE_OVERFLOW = overflow set = overflow lines
  - SUBJECTS_IN = sides = SUBJECTS_WITH_CANDIDATE + ΣRWC
  - INPUT = sum of the inputs; SCHEMA_FAILURE = 0
- Also checked: the A-5 and A-1 streaming merges in the in-run check, and FANOUT_MISMATCH and LINK_MISMATCH in J06b.

LARGEST STAGED LINK LINE MEASURED: 668 B on the SYNTHETIC fixtures, under the 1,024 B design value (A-18). The largest candidate line was 2,554 B, under 8,192.

MANIFEST/COMPLETION RECORDING SPEC: `CandidateRecordingSpec`
- It uses distinct values (997/991/83, maxKeysPerSubject 61, maxKeyBytes 4093).
- It asserts that all eight values, plus javaVersion, javaSpecificationVersion "17" and unicodeVersion "13.0", are in `run-manifest.json` and in `candidate-run-completion.json`, and repeated in the outcome.
- It also shows that the three values reach tasks only as `scholarchain.candidate.blocking.*` job keys.

SPECS: what each covers
- CandidateFinalizationSpec:
  - C-G1, success with exact accounting, and the expected 6 mention plus 2 work candidates
  - C-G2, a refusal writes no run directory
  - C-G3, a post-commit refusal revokes
  - C-G5, a staged breach is not committed
  - the commit and revoke primitives
- CandidateUpstreamSpec:
  - UPSTREAM_SET_INCONSISTENT: an identifier run bound to another DBLP run, and an identifier run with one upstream
  - IDENTIFIER_REJECTS_PRESENT
  - UPSTREAM_REFUSED and UPSTREAM_SET_INVALID
  - C-G12, UPSTREAM_CHANGED with no commit
  - C-G13, a withdrawn source or identifier upstream makes openCandidate refuse
- CandidateConfigSpec:
  - each blocking field absent, at 0, or past its range: REFUSED before any write, naming the path and the variable
  - no secret-looking value appears in a report
  - a missing file
  - an injected environment value supplies a field
  - the JVM guard (UNSUPPORTED_JVM)
  - the tracked fixture loads and drives a run
  - runner arguments: --config required, 1,500 s default
  - one supervised LocalCandidateRunner child run that succeeds
- CandidateCapSpec (P2):
  - at the cap (2), nothing overflows
  - one above (1), every candidate of the overflowing mentions is withheld, 4 withheld counted once, both-sides-over pairs included
  - works have no cap
  - links of withheld candidates are not published
  - ALL_PARTNERS_WITHHELD and PARTNERS_WITH_WITHHELD
- CandidateGateSpec:
  - CANDIDATE_GATE_REQUIRED for all seven job names
  - openCandidate exposes only the consumer outputs
  - refusals: another run ID, another snapshot, a run of another protocol, a tampered file (WRONG_HASH), a missing outcome
  - strict completion and outcome readers
- CandidateSeamSpec:
  - a mention bound to the wrong source: FAILED SIDE_BINDING_MISMATCH
  - the binding stream check
  - a pointer-form candidate with blockCount 1: FAILED CANDIDATE_FORM_MISMATCH in J06b, or a gate refusal by the in-run check and openCandidate
  - SIDE_INPUT_CHANGED
  - INVARIANT_MISMATCH
  - INTEGRITY takes precedence over a bound
- CandidateBoundsSpec:
  - the L0, L1 and L2 ladder, with an R1C pair formed and largest blocks 4/3/2
  - OVERSIZE_UNEXPANDED
  - KEY_TOO_LONG and TOO_MANY_KEYS reduce coverage and the run succeeds
  - each BOUND_EXCEEDED kind: MAX_BLOCK_BYTES, MAX_SUMMARY_BYTES, MAX_GROUP_BYTES, MAX_PAIRS_TOTAL, WORK_DIR_PROJECTION, MAX_PAIRS_PER_TASK, CANDIDATE_LINE_TOO_LARGE, LINK_LINE_TOO_LARGE, MAX_OVERSIZE_KEYS, MAX_SIDE_INPUT_BYTES, MAX_OVERFLOW_SUBJECTS
- CandidateDeterminismSpec: C1 to C7
- CandidateCounterBudgetSpec and CandidateInvariantSpec: as above

DEVIATIONS from 12, 14 and 19 (for review):
1. J06b's reducer writes the overflow records, not the driver. The driver selects the set and writes the hash-checked side input; the reducer adds the source from the J05s marker. This keeps the records inside J06b's job completion and hash chain.
2. No `candidate-reject-v1` exists, because there is no reject path. `rejects = 0` is recorded and gated.
3. Every refusal is decided before the run directory exists, so a refused run has no run-outcome.json. This includes the upstream gates, P4, the set check and the pre-scan bounds, which in 4D wrote run-outcome.json.
4. The counter catalogs differ from 12 and 14:
   - J05i has 18, adding SKIPPED_CONFLICTS_S.
   - J06a has 19, adding POINTER_FORM_CANDIDATES and STAGED_LINKS.
   - J06b has 23, adding SUBJECTS_IN, PUBLISHED_LINKS and PARTNERS_WITH_WITHHELD.
   - J05-Li stays at 46, as in 14 A-4.
5. J06a compares later fragments with the first fragment's sides by structural equality of the parsed values, not by a streamed hash.
6. I added hadoop-local INTEGRITY reasons, listed in JOBS.md: DUPLICATE_UPSTREAM_RECORD, SIDE_BINDING_MISMATCH, EXACT_GROUP_MISMATCH, KEY_RULE_VIOLATED, FRAGMENT_BOUND_EXCEEDED, CANDIDATE_FORM_MISMATCH, LINK_MISMATCH, ORPHAN_CANDIDATE, FANOUT_MISMATCH and INVARIANT_MISMATCH.
7. The completion's upstream records use `jobCompletionSha256s`, a list: J03 and J04 for the identifier run. The `recorded` block also holds maxInlineBlockIds and the JVM facts.
8. `CandidateReducer` overrides Reducer.run so that cleanup does not finish a half-built scope after a failure. Without this, a secondary INTEGRITY signal masked bound failures; dev05 showed it.
9. C6 uses the same upstream RunIds, because the internal attachments embed the upstream observation provenance.
10. The 4D guarantees I-G4, I-G6 to I-G10 and I-G14 to I-G17 are not separately re-proved for this run in step 5; I left them to step 6. JOBS.md says so.
11. I did not enforce maxPairsPerTask ≤ maxPairsTotal.

ASSUMPTIONS:
- The JOBS.md "Detailed Hadoop requirements" fields are those of the J02 and J03/J04 contract tables (README 2192-2245 is not in the repository).
- The JVM guard is testable through a `jvm` seam. Production reads the real system properties.

RISKS: R-1 to R-14 and RR-4E-1, as written in JOBS.md. In addition:
- Every spec is SYNTHETIC. Nothing establishes scale or linkage quality.
- The 668 B link margin depends on the lengths of labels and record IDs.
- CandidatePipeline.scala is large (2,213 lines after scalafmt).

MANUAL ACTION REQUIRED: none from me. Test run directories remain under modules/hadoop/target/h2-test-runs; nothing was deleted.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: step 6, test-engineer adversarial tests (including HadoopTestWiringSpec list entries if needed), then the orchestrator's step 7 demonstrations and P3 preservation runs, then step 8 code-reviewer.
````
