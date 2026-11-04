# Phase 4E: dispositions and handoff (orchestrator)

## Status

- **There is no human acceptance of 4E.** Implementation authorization (`00`) is not acceptance of the completed slice.
- Nothing is staged, committed or pushed, and nothing was cleaned up or deleted.
- HEAD is `b3af39054eea619a438d4ba203d97ebb9cf3e14a` on `main`, and the index is empty.
- `.claude/hooks/validate-agent-files.sh` reports 18 agents and 0 findings at the end, as it did at the start.
- **Scope:** `next-slice-4e/15`, governed by `19` > `14` > `12` > `09`. That covers:
  - the C1 candidate contracts;
  - the `blocking-key-v1` and `candidate-features-v1` functions in shared core, for both variants;
  - the ER policy documents;
  - the C7/D4 configuration migration;
  - the seven-job candidate run (J05i, J05s, J05-L0/L1/L2, J06a, J06b);
  - validation.
- **Phase 4 is not complete.** G1, G2 and G-4E-1 (venue and affiliation keys) stay open.
- Not done, as ordered:
  - Phase 5 match decisions, scores, thresholds and rankings;
  - any change to `match-decision-v1`;
  - J09;
  - Crossref, ORCID and other new sources;
  - AWS, EMR, S3 and Terraform.
- **Constitution:** the only constitutional change is the ratified `docs/agents.md` paragraph, which was applied before this session. No role file or other control file was touched.

## 1. Sequence and verdicts

| Step | Owner | Records | Result |
|---|---|---|---|
| 1 | entity-resolution-engineer | 01, 02 | Two policy documents |
| 1 gate | code-reviewer | 03, 04 | REQUEST_CHANGES (2 MEDIUM, 2 LOW) |
| 1 repair | entity-resolution-engineer | 05, 06 | Unicode 13.0 rule (fail-closed); one shape-only `rootKeyText` domain; PC-20 to PC-22 marked |
| 1 re-review | code-reviewer | 07 | **APPROVE**, 3 LOW clarifications |
| 1 clarification | entity-resolution-engineer, orchestrator diff | 08, 09 | Accepted; policy frozen (BK `3699513d…`, CF `6069a14b…`) |
| 2a | domain-engineer | 10, 13 | gate c1: exit 0, core 1451 / core212 1451 |
| 2b-A | test-engineer | 11, 12 | Independent standard-library Python script and vectors |
| 2b-B | test-engineer | 14, 17 | **gate t1: exit 1, exposing**: 3 failures in its own vectors; bracket invalid (early post-hash) |
| 2b repair | test-engineer, orchestrator diff | 18, 19 | **gate t1-2: exit 0**; contractTests 689, all Passed |
| 3 | entity-resolution-engineer | 15, 16 | Consult: **CONSISTENT** |
| 4 | code-reviewer | 20, 21 | **APPROVE**; LOWs routed to steps 5 and 6 |
| 5 | hadoop-engineer | 22, 23 | gates h1-focused and h1-check: exit 0, hadoop 1054 |
| 6 | test-engineer | 24, 25 | gate a1: exit 0, hadoop 1175, 0 failing tests |
| 5 repair | hadoop-engineer | 26, 27 | gate h2: exit 0 (JOBS.md only) |
| 7 | orchestrator | 28 | P3 and the demonstrations: zero differences |
| 8 | code-reviewer | 29, 30 | **APPROVE**; 4 LOW, 3 INFO |
| 8 repairs | hadoop-engineer, test-engineer | 31-34 | JOBS.md doc lines; test configs moved into the tests tree; counters value-asserted; **final gate a2: exit 0** |
| 8 delta check | code-reviewer | 35 | **APPROVE** |

Agent verdicts are not human acceptance.

## 2. Tests and runs actually executed

Every run used Java 17 through the offline wrapper or `unshare --net`. Each gate is hash-bracketed in its own directory, and copies are kept under `gates/`.

| Gate or run | Exit | Counts (markTestRun) |
|---|---|---|
| c1 (`core/test core212/test`) | 0 | core 1451, core212 1451 |
| t1 (`check`) | **1** | contractTests 686 of 689; bracket invalid. Exposing, kept |
| t1-2 (`check`) | 0 | contractTests 689, core 1451, core212 1451, hadoop 979, sparkAnalytics 5 |
| h1-focused (`hadoop/testOnly Candidate*`) | 0 | 75 |
| h1-check (`check`) | 0 | contractTests 689, core 1451, core212 1451, hadoop 1054, sparkAnalytics 5 |
| a1 (`check`) | 0 | contractTests 696, core 1451, core212 1451, hadoop 1175, sparkAnalytics 5 |
| h2 (`check`) | 0 | same as a1 |
| **a2 (`check`, final integrated)** | **0** | **contractTests 696, core 1451, core212 1451, entityResolution 0, hadoop 1175, rag 0, services 0, sparkAnalytics 5, storage 0, all Passed. Snapshot `9e79ef04…`, 383 paths** |
| P3 baseline (before any edit) and after (h2 tree) | 0 | 8 runs each: DBLP real and fixture at R=1 and R=2, J02 at R=1 and R=2, identifier at R=1 and R=2 |
| Demonstrations (h2 tree) | 0 | fresh DBLP, J02 and identifier runs; candidate runs (a), (a-r1) and (b) |

**Comparisons, all with zero differences:**
- **P3**, `tools/compare-regression-runs.py`, the 4D masked pattern extended to identifier runs: 262 files, 16 verified upstream-outcome bindings, problems=0. The replay on the retained copies: 152 files, problems=0. J08 pair files are byte-identical.
- **Demonstrations (a) and (b)** against test-engineer's independent expectations: 0 differences and 0 interpreted-counter disagreements (`raw/recompare/`). This holds on the target runs and on the retained copies. Before the final counter repair, the step 7 result was 0 differences with 1 disclosed interpreted reading (`raw/demo/compare-*`).
- **C3 determinism on real input**, (a) at R=2 against R=1: the multisets of 10 outputs (766 lines) are equal.
- **Recorded configuration:** both `run-manifest.json` and `candidate-run-completion.json` of (a) and (b) hold the three blocking values, maxKeysPerSubject, maxKeyBytes, configVersion, the config SHA-256 (equal to `sha256sum` of the files) and the base commit, plus JVM spec 17 and Unicode 13.0.
- **Tree validity:** step 7 ran on the h2 tree. From h2 to a2, no production source, policy document, build file or runner changed (`34`; confirmed in `35`).

**Versions:** JDK 17.0.20.1 (specification 17, Unicode 13.0); Python 3.12.3 with unicodedata 15.0.0. The policy defines v1 by Unicode 13.0. A fail-closed JDK harness checked 164 code points of the Python reference.

**Synthetic versus real-sample evidence:**
- **Synthetic:** every core, contract, hadoop and adversarial spec, including the oversize ladder, the P2 cap, bounds, INTEGRITY seams, and C1 to C7.
- **Real-sample:** only the demonstrations, on 10 DBLP works with 25 mentions and 5 OpenAlex works with 19 mentions. They show logic on real record shapes:
  - 120 blocks, all at L0 (56 EXPANDED, 64 SINGLETON);
  - 217 coverage lines;
  - 24 candidates (19 mention, 5 work), all published;
  - 0 links and 0 overflow;
  - 11 subjects without a cross-source partner.
- **No claim of scale, skew, blocking recall, reduction ratio or linkage quality is made.** There is no gold set, and the OpenAlex works were chosen by DOI from the same DBLP records.
- **Run (b) limitation:** on these samples, run (b) does NOT exercise the oversize ladder or P2. No key holds more than 2 subjects, and every mention has at most 1 cross-source partner. The 12 §9 expectation for (b) is unmet on real data; the ladder and P2 are shown on synthetic fixtures only.

## 3. Decisions preserved (19)

- **P1:** candidates are cross-source only, exactly one DBLP and one OpenAlex side. Within-source pairs are counted, never emitted.
- **P2:**
  - Every candidate and link incident to an overflowing mention is withheld from the published outputs. They remain only in internal staged outputs.
  - There is no top-k, and the run succeeds.
  - WITHHELD_PAIR counts each candidate once.
  - Overflow records exist, and RECORDS_WITHOUT_CANDIDATE and PARTNERS_WITH_WITHHELD are reported in the counters and in the outcome's coverage report.
  - The cap **reduces coverage** and is **not a resource bound**. Withheld candidates are **not negative match decisions** (stated in the CandidateOverflow Scaladoc and in JOBS.md).
  - J08 is byte-identical.
- **P3:** no record is excluded by J04 agreement.
- **P4:** the run is REFUSED with `IDENTIFIER_REJECTS_PRESENT` before any write.
- **D4:**
  - `matching.blockingMaxContextKeysPerMention` is new, 1..10,000, and required with no default in any layer.
  - `Component.Hadoop` interprets exactly six paths. The schema stays `scholarchain-config-v1`.
  - Application, EntityResolution and Hadoop reject a v1 file without the new field. SparkAnalytics, Storage, Rag and Services still load it. Both sides are tested in core and in the contract tests.
  - Only the candidate driver loads configuration. The DBLP, J02 and J03/J04 drivers are unchanged.
  - `MatchingConfig` and `HadoopConfig` are source breaks, as worded in 14 A-8.

## 4. Changed paths (112; hashes in `raw-4e-delta.sha256`)

| Owner | Paths |
|---|---|
| ratified constitution (before this session) | `docs/agents.md` (1 paragraph) |
| entity-resolution-engineer (2) | `modules/entity-resolution/policy/blocking-key-v1.md`, `candidate-features-v1.md` |
| domain-engineer (48) | New: `MatchCandidates.scala`, `blocking/{BlockingText,BlockingPolicy,CandidateFeatures}.scala`, 7 specs and helpers, 2 config fixtures, 13 goldens and 3 vector files, and `tools/gen_candidate_goldens.py`. Closed-list edits (18): `Ids.scala`, `StableIds.scala` (both additive); `ConfigComponents`, `ConfigFields`, `ConfigModel` and `ConfigProblem`; the config README and 6 example configs; the domain README (additive); `ConfigComponentSpec`, `ConfigDefaultsSpec`, `ConfigLoaderSpec` and `ConfigTestSupport` |
| test-engineer, contracts (11) | New: `candidate_expected.py`, the 2 vector files, and `CandidateCorpus`, `CandidateVectorContractSpec`, `CandidateRecordContractSpec` and `CandidateDigestContractSpec`. Closed-list edits: `ConfigFixtures`, `ConfigComponentContractSpec`, `ConfigContractSpec`, `ConfigEnvironmentContractSpec` |
| hadoop-engineer (22) | New: 6 main files (`CandidateCounters`, `CandidateSubjectJobs`, `CandidateBlockJobs`, `CandidateJoinJobs`, `CandidatePipeline`, `CandidatePublication`), 13 test files including `LocalCandidateRunner`, and 1 profile fixture. Closed-list edits: `PublicationGate.scala` (+11/−1: one enum case, one branch) and `JOBS.md` (+236/−0: one appended section) |
| test-engineer, adversarial (28) | New: 10 specs and support files; 10 expectation files; 7 config files under `expected/configs/`. Closed-list edit: `HadoopTestWiringSpec.scala` (list entries only, +11/−1) |

- `git diff --check` exits 0. The 86 new files (84 checked at step 7, plus the 2 config copies checked after a2) have no trailing whitespace and no CR, and each ends with LF.
- Every other accepted file is byte-identical: P1, through the 25 closed-list FAILED lines of `sha256sum -c base.pre.sha256`. No existing golden or ID vector changed (P2).
- Nothing touches modules/spark, core212's consumers, or any build file.
- **Also untracked, and needed for review:** `docs/agent-runs/phase-04/next-slice-4e/` (20 planning files) and `docs/agent-runs/phase-04/phase-4e/` (this evidence).

## 5. Decisions for the human

1. **Accept or reject 4E.**
2. **Policy choices PC-1 to PC-22** (`06`, BK §19, CF §11):
   - PC-11 needs confirmation: `title.tokenCount*` counts distinct tokens.
   - PC-20 to PC-22 were added in the repair.
   - code-reviewer judged the others "Accept".
3. **Orchestrator rulings made inside the authorization:**
   - 12 §6 places maxKeysPerSubject = 0 outside the domain (OQ-2, confirmed in `16`);
   - the D1 and D2 vector repairs (`18`);
   - acceptance of the 4E-ER-POLICY-3 clarification by diff (`09`);
   - the JVM guard. A candidate run refuses `UNSUPPORTED_JVM` unless java.specification.version is 17. This is a guard added by the orchestrator from review risk `07`; it is not policy.
4. **Hadoop deviations judged acceptable by the reviewer** (`23` 1-11, `30`):
   - a refused run writes no run-outcome.json;
   - overflow records are written by the J06b reducer;
   - the counter catalogs are 18/16/46/19/23, all within 64;
   - fragment sides are compared by structural equality, which is fail-closed and key-order-sensitive;
   - hadoop-local INTEGRITY reasons are added;
   - maxPairsPerTask is not required to be ≤ maxPairsTotal.
5. **Staging.** If 4E is accepted:
   - exclude `tests/contracts/tools/__pycache__/` (record `30`, finding 4). There is no `.gitignore` rule for it; a rule belongs to build-engineer, outside 4E;
   - decide whether `docs/agent-runs/phase-04/next-slice-4e/` and `phase-4e/` are committed with the code, as earlier phases' records were.

## 6. Limitations and risks carried

- **G1, G2 and G-4E-1** stay open. Venue and affiliation are not emitted.
- **RR-4E-1 (R-14):** candidate `blockIds`, `exactGroupIds`, and link `family`/`level` are guaranteed by construction and tests, not re-resolved at rest.
- R-1 to R-13 are in JOBS.md:
  - hot keys take linear time;
  - the shuffle is doubled;
  - re-hashing costs;
  - there is no per-work cap;
  - results depend on the input set;
  - name order is not handled;
  - Unicode tables are pinned to JDK 17;
  - `cbk1` and `mc1` are not reserved;
  - source breaks;
  - the P4 refusal;
  - output volume;
  - team size;
  - the `exactGroupIds` line limit, about 38 entries.
- **Policy:**
  - Indic spacing marks (Mc) split names;
  - RW `openalex-work` blocks never pair cross-source (PC-7);
  - the BK §2 reference and harness wording mismatch for rootKeyText inputs (LOW, entity-resolution-engineer; `21` finding 2).
- **Test strength:**
  - five catalog counters (J05i ATTACHED_*, SINGLE_SUBJECT_VALUES; J05s ATTACHED_CONFLICT_S) are interpreted, not value-asserted;
  - the SCHEMA_FAILURE invariants are trivially true (`30` finding 6);
  - core212 is checked against domain-engineer's second derivation, not against the independent vectors;
  - some 12 §9 text cases are covered at core and contract level only (`25`, RISKS).
- **Core helpers:** some are not total on null input (`21` finding 5). They are unreachable through the records.
- **Carried from 4D and earlier:** RR1 to RR18, F5, F7, F8, G11, and the 4D L3/L4.

## 7. Leftover files (nothing was deleted)

- **In the repository, untracked and not ignored:** `tests/contracts/tools/__pycache__/candidate_expected.cpython-312.pyc`. It is stale and must not be committed.
- **In the repository, superseded draft:** `docs/agent-runs/phase-04/phase-4e/drafts/draft-test-adversarial-order.txt`, with a README. It was kept because no deletion is authorized.
- **Build output (git-ignored):**
  - `modules/hadoop/target/4e/{baseline,after,demo,c1,t1,t1-2,h1,h2,a1,a2}`;
  - `modules/hadoop/target/h2-test-runs`;
  - `modules/hadoop/target/adversarial-hadoop`.
- **Outside the repository:**
  - The session scratchpad `/tmp/claude-1000/-home-namkhanh-ScholarChain/1b76a4f4-036b-4da3-8c62-e639f499e942/scratchpad/`:
    - agents' reference and helper scripts (ref.py, edge.py, ex.py, feat.py, names.py, root.py, chk.py, asciify.py, head.scala, tail.scala, the regen and up* files);
    - the orchestrator's frozen copies for its diffs (policy-r2/, vectors-a/, expected-a1/, JOBS-h2.md);
    - console logs;
    - the archive builder `package_4e.py`.
  - The durable archive copy in `/home/namkhanh/scholarchain-review-archives/` (see `37`).

## 8. Archive

The receipt is `37-archive-receipt.md`. It is written after the archive is built, so the archive does not contain it.
