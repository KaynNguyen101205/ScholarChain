# 4J-F2: bounded final repair, re-review and updated acceptance handoff (orchestrator record; `35`)

**Status:** reviewed handoff. **code-reviewer APPROVE, unconditional,** on the final gate. **No HUMAN-STOP.**

**State of the repository:**
- HEAD `c356db28efa23894bf61fb4f7a0a6973a3db1968`, index empty.
- Nothing staged, committed or pushed.
- No network, AWS, acquisition or dataset-cache access.
- No permanent production change. The 626 excluded files are untouched.

**Decision needed:** Phase 4J acceptance. Commit authorization stays a separate decision.

This record updates `34`. Everything in `34` stands except the rows stated here.

## 1. Preconditions (`35` item 1)

From `gates/4j-f2/preconditions.txt`, taken at 2026-11-07T01:38:21Z:
- HEAD `c356db28…` and an empty index.
- All of the following verified:

| Pin | sha256 | Result |
|---|---|---|
| `gates/4j-f/handoff-package.sha256` | `0decc98765c65e3daebc134adb8f0a4fae7fb4513bf41e877092dcd3da4821bb` | 11/11 OK |
| `gates/4j-f/delta-cumulative-final.sha256` | `39f35a2cf737b6973cd453ab57d82148fd99a43e8aafc58e9247dd334565a0fa` | 164/164 OK |
| `gates/4j-f/tree.4j-f.sha256` | `9f388494f148d2cb601810cc4156af8ae235cd4ef5593d05b416b9efb6a0f9de` | 580/580 OK |
| `gates/4j-b/expectations.frozen.sha256` | `1f72c28e4dd6b31686d818e2714c2aeb43628ec88a204d6d3113d63bebd4d009` | 5/5 OK |
| `gates/4j-c/fixture-runs.sha256` | `aac6e022f516fec0e41aeb2d8fc6deb36e35e25441729e687fab7327cfba2358` | 96/96 OK |
| `gates/4j-d/fixture-copy.sha256` | `c35e34b1d170775e3ebaa1edccef84369235d4e8bfec52327d25e96fdfcd4751` | 98/98 OK |

## 2. LOW-1: the guard against non-mention-level author rows (closed)

The guard sits at `GraphExportJob.scala:315-316`.

The design prohibits non-null `researcherId`, `resolution` and `confidence` (`12:121`, `:136`, `:233`). The codec (`SourceRecords.scala:647-658`) allows four non-null shapes, and the tests cover all four:

| Shape | Adversarial (test-engineer, 7 tests) | Module (hadoop-engineer, `GraphExportJobSpec`, 4 tests plus control) |
|---|---|---|
| Non-ACCEPTED resolution alone | UNRESOLVED; REJECTED; CONFLICT | REJECTED |
| Resolution plus confidence | UNRESOLVED, 0.0 | UNRESOLVED, 0.5 |
| ACCEPTED plus a `scr1` researcherId | yes | yes |
| ACCEPTED plus an ORCID researcherId plus confidence | 1.0 | 0.93 |
| Control: all three fields null, same rewrite and re-chain | SUCCEEDED | SUCCEEDED |
| Reachability: researcherId alone or confidence alone | Not valid `authorship-v1`; REFUSED `UPSTREAM_DECODE_FAILED` before any job | — |

**How each case is built.** The authorship is rebuilt through `AuthorshipRecord.create`, and the upstream completions are re-chained. The run goes through the real `GraphExportPipeline.run`.

**No earlier validator can produce the failure.** Each case asserts:
- FAILED `EXPORT_ROW_MISMATCH`, with no refusal, inner reason, identity or bound;
- `run-manifest.json` exists;
- exactly one J09 job ran, and it did not succeed;
- the guard's detail: exact in the module tests, `contains` in the adversarial tests;
- nothing staged or published;
- in the module tests only, every mapper input counter is full.

**Removing the guard fails the tests** (`gates/4j-f2/he1/`). Each mutation was temporary and in place, and every run was isolated.

| Mutation | Focused result | Targeted tests failing |
|---|---|---|
| M1: guard removed | 57 passed / 9 failed | All 9 failing cases (4 module, 5 adversarial). Controls and reachability stay green |
| M2: `resolution` disjunct removed | 63 / 3 | The 3 resolution-only cases |
| M3: `researcherId` disjunct removed | 66 / 0 | None |
| M4: `confidence` disjunct removed | 66 / 0 | None |

**Why M3 and M4 stay green.** Under the codec, every valid row carrying a prohibited field also carries a resolution. So M3 and M4 are equivalent mutants: defence in depth that cannot be observed through the supported entry path. The reachability test is the tripwire: it fails if the codec is loosened, and then those disjuncts would need their own tests.

**The production source was restored.** The guarded file's sha256 was `54f601ef2615b215484666ed65dd054d11996b523c5ea25bc69416babef7c936` before, after each restore, and at the final gate (`final/prod-guard.check.txt`). The restored file is byte-identical to `.orig` (`he1/07-restore.txt`). The mutant copies exist only as evidence files outside any source root.

**Failed attempts preserved:**
- `he1/03a`: a harness invocation error. sbt did not start and the source stayed at its pin.
- `te1/01`: written to the repository root by mistake, then moved into the log directory. The root file no longer exists.
- M1 and M2 are the expected-red runs.

## 3. LOW-2: documentation drift (closed)

- `modules/hadoop/JOBS.md:1359` and the `GraphExportDeterminismSpec.scala:11-15` header now credit:
  - **variant (b), the fixed-run-ID reducer comparison,** and (c), to `GraphExportDeterminismSpec`;
  - **variant (a), the alternate-run-ID comparison after masking,** to `GraphExportMaskedDeterminismAdversarialSpec`.
- `GraphExportExpectedSpec` is described accurately: pinned run IDs, compared with the frozen oracle, and no determinism variant.
- The claims in `34` §6 are kept: part files and `files[]` byte-equal, asserted; two manifest hash fields differed, observed and not asserted; masked equality is not byte identity.
- The spec change is comment-only: reconstructing the file with the old comment gives the 4J-F pin `ab72fc95…` (`he1/11-determinism-comment-only.txt`).

## 4. Final gate and re-review (`35` item 5)

**Focused runs, each with a preflight and run alone:**
- `te1/02`: 73/73.
- `he1/02`: 66/66.
- `he1/07`, after restore: 66/66.
- `he1/09`: 73/73.

**Final integrated gate** (`gates/4j-f2/run-final-4jf2.sh` → `gates/4j-f2/final/`, 2026-11-07T02:02:42Z to 02:09:41Z):

| Check | Result |
|---|---|
| G-1 preflight | No other sbt or dataset suite |
| Tree `tree.4j-f2.sha256` (580) | OK before and after |
| Delta `delta-cumulative-4j-f2.sha256` (164) | 164/164 OK |
| `GraphExportJob.scala` against its 4J-F pin | OK |
| Frozen expectations, fixture runs, fixture copies | 0 not OK each |
| `expected_graph_export.py --check`, `gen_graph_export_vectors.py --check`, `orch_verify_4jc.py` | exit 0 each |
| `sbt check`, run alone | **Exit 0, 0 FAILED**. markTestRun: contractTests 912, core 1668, core212 1668, **hadoop 1746** (1734 + 7 + 5), sparkAnalytics 82. Marker refreshed 20:09:40 local |
| HADOOP-WALK-VANISHED | 0 |

**Canceled test, reported separately:** 1, `VanishToleranceSpec` "an unreadable directory is rethrown, even under the vanishable root". It is canceled under `--keep-caps`. It is not live AccessDenied coverage (owner test-engineer).

**code-reviewer: APPROVE.** The Scala boundary holds: no core, core212, Spark or build change, with identical pins. No assertion was weakened, there was no ownership breach and no permanent production change.

Changes to the 15-criterion assessment in `34` §5:

| # | Was | Now | Note |
|---|---|---|---|
| 4 | MET-WITH-LIMIT (LOW-1) | **MET** | `GraphExportJobSpec.scala:206-401`; `GraphCandidateExportAdversarialSpec.scala:1179-1425`; M1/M2 logs. Not a limit: the equivalent mutants M3/M4, guarded by the reachability tripwire |
| 5 | MET-WITH-LIMIT | MET-WITH-LIMIT (LOW-2 removed) | Still: (b) and (c) run on the seed fixture only; (a) uses 2 reducers; masked equality is not byte identity |
| 9 | MET | MET | Adversarial 52/52 |
| 10 | MET | MET | `4j-f2/final`; hadoop 1746; 1 canceled |
| 11 | MET-WITH-LIMIT (LOW-2) | **MET** | `JOBS.md:1357-1359`. INFO: JOBS.md numbers residuals 1-7, which `36` maps to H-C (1)-(8) |
| 12 | MET | MET | This APPROVE |

Rows 1, 2, 3, 6, 7, 8, 13, 14 and 15 stand on reused evidence, because the files they cite are unchanged. Row 2's INFO limit remains: the sourceProblem branches are untested.

**The criteria now stand at 11 MET and 4 MET-WITH-LIMIT** (rows 2, 5, 8 and 15). None is NOT MET.

**Re-review findings and how each was handled:**
1. **LOW: citations in `36`.**
   - Row (5) cited the superseded `17` L5. It now cites `19` S-1 G6 and S-5.
   - "Before any read" now reads "before any listed file is opened or stat-ed".
   - The JOBS.md range is now `:1374-1382`.
   - The orchestrator applied these after APPROVE. They change citations only and were not re-reviewed (`36` revision note).
2. **INFO, for the human:**
   - (a) confirm the H-C (1) owner;
   - (b) the common trigger in `36` is derived by the orchestrator, not set by the human. Both are labelled in `36`.
3. **INFO:** `he1/12-pin-check.txt` does not name its pin file. The restore is proven independently.
4. **INFO:** "LOW-1" labels collide in `GraphExportJobSpec.scala` (`:24`, `:403` against `:206`). Owner hadoop-engineer.
5. **INFO:** CONFLICT was not run against a mutant, because it shares one test with REJECTED.

## 5. Residual-owner table (`35` item 4; full detail in `36`)

| Item | Owner (consult) | Disposition | Trigger | Exit criterion |
|---|---|---|---|---|
| H-C (1) `REVOCATION_FAILED` invisible to Spark | spark-engineer (hadoop-engineer). **Human to confirm** | Accepted (`18`) | Common (derived) | REQUIRES FUTURE DESIGN |
| H-C (2) No post-success upstream re-check | hadoop-engineer | Accepted | Common (derived) | REQUIRES FUTURE DESIGN |
| H-C (3) I-G16 analog; window from U3 to commit | hadoop-engineer | Accepted; documented only | Common (derived) | REQUIRES FUTURE DESIGN |
| H-C (4) `run-outcome.json` binding gap (pre-existing) | hadoop-engineer | Accepted; narrowed | Common (derived) | REQUIRES FUTURE DESIGN |
| H-C (5) R-4J-A-1: in-memory sort within 64 MiB; export-sorting scalability prerequisite | **hadoop-engineer leads** (spark-engineer) | Accepted; bound enforced (G6, `BOUND_EXCEEDED`) | Before the 100k run or any corpus-scale run (`12:311`), plus the scalability decision (`18`) | Driver: single-reducer MapReduce sort stage (`12:311`). Gate side: REQUIRES FUTURE DESIGN. Scalability: human decision |
| H-C (6) Upstream refusals leave no run-directory record | hadoop-engineer | Accepted | Common (derived) | REQUIRES FUTURE DESIGN |
| H-C (7) Unsigned-manifest trust; no Spark masked-digest verification | spark-engineer | Accepted boundary | Common (derived); storage with other writers | REQUIRES FUTURE DESIGN |
| H-C (8) Occupancy race | hadoop-engineer | CLOSED by fail-if-exists (`16` C-8) | — | Not applicable |
| **N-1** | **spark-engineer** | OPEN, **blocking** | **Before Phase 6 or the 100k run** | `33` |
| N-2 | spark-engineer | Optional INFO | — | Optional test |
| A2, A3 | spark-engineer | Carried | Common (derived) | REQUIRES FUTURE DESIGN |
| F-6 | spark-engineer (hadoop-engineer) | Carried | The 100k decision | REQUIRES FUTURE DESIGN |
| INFO-D | hadoop-engineer | Later, not blocking | — | None recorded |
| LOW-1, LOW-2 | hadoop-engineer, test-engineer | **CLOSED (4J-F2)** | — | Met |
| Canceled permission test | test-engineer | Accepted (`09` §6, `10`) | An environment without `--keep-caps` | None recorded |
| Historical I6 cause | none | INFERRED, unproven | — | — |

**Carried assumptions, unchanged:**
- the unsigned-manifest trust;
- Spark's lack of masked-digest verification;
- the in-memory export sort limit;
- the unproven historical I6 cause;
- the 100k run needs a separate scalability decision.

## 6. Final delta and evidence pins (full sha256)

**Changed in 4J-F2** (`gates/4j-f2/delta-4j-f2.sha256`):

| Path | sha256 | Supersedes |
|---|---|---|
| `modules/hadoop/JOBS.md` | `367e069e09027e31a99bbe5caf4d73a418c47c9aedd124ad37cc6b3f9906c52f` | 4J-C r1 `f2667f0f…` |
| `modules/hadoop/src/test/scala/scholarchain/hadoop/GraphExportDeterminismSpec.scala` | `cba8eb33d6fe8caf2b1828f9cdf051ae8d097bb54eab07e68a156130227503aa` | 4J-C r1 `ab72fc95…` |
| `modules/hadoop/src/test/scala/scholarchain/hadoop/GraphExportJobSpec.scala` | `13c5ebda8d22b885f9467953273ea4cba7bf26475d45d0acfb38d948869e31c9` | 4J-C r1 `c5d6479e…` |
| `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/GraphCandidateExportAdversarialSpec.scala` | `dad873c065060ea76dc10dad5b040b41312851a70c1fa158ea266a67e03bf02b` | 4J-F `16023424…` |

**Unchanged production file under the temporary mutation:**

| Path | sha256 |
|---|---|
| `modules/hadoop/src/main/scala/scholarchain/hadoop/GraphExportJob.scala` | `54f601ef2615b215484666ed65dd054d11996b523c5ea25bc69416babef7c936` |

**Pins:**

| Pin | sha256 |
|---|---|
| `gates/4j-f2/delta-4j-f2.sha256` (4 paths) | `2c81a80df73cdb64e97995048dce026ef7374447999f260739222aaa31c8f6dc` |
| `gates/4j-f2/delta-cumulative-4j-f2.sha256` (164 paths; the final 4J delta) | `bfe785e618c8fc0a01ff96047eada14d14855051f3d08cf79892226ed1c45f26` |
| `gates/4j-f2/delta-cumulative-supersessions.txt` | `99e4c12ecdd6a6729cd8a580d6fed08b6c75cb50ad9364db3e23af61c2261883` |
| `gates/4j-f2/tree.4j-f2.sha256` (580 files) | `70126c19d2236f56533467594291682cbd71d53569066502ac6672055ab7c965` |
| `gates/4j-f2/run-final-4jf2.sh` | `1860e0b291b7c69ede94ff6b5b24eea5a4935cb4e00b3737a1eb5490575f35ea` |
| `gates/4j-f2/final/final.summary.txt` | `42b2dae0cbdfd002961498d6460c103adbc8827f8963ba6ac5fb9bd53e5b42c4` |
| `gates/4j-f2/preconditions.txt` | `456bd6fa08f86790e20e2c2e3524bccb3719b859c05204cd4112a2b6a08d6fe6` |
| `35-order-4j-f2.txt` | `1f72dffcda045673d6c05f0debbf7cbde7ad5c5e786d1b31438b4ef2086957cb` |
| `36-residual-owners.md` (after revision) | `99b86520879eb6b63551685a150226499965d2cebf973c8a5d4dc4a22d0af12c` |

**The handoff package,** including this record, is pinned in `gates/4j-f2/handoff-package.sha256`.

**Superseded paths:**
- The four paths above. The earlier supersessions in `gates/4j-f/delta-cumulative-supersessions.txt` still apply.
- `gates/4j-f/delta-cumulative-final.sha256` and `tree.4j-f.sha256` are superseded as the current pins by their 4J-F2 counterparts. Every historical pin and record (4J-0 to 4J-F, records `00`-`34`) is kept unchanged.

**Logs, outside Git tracking:**
- test-engineer: `tests/adversarial/hadoop/target/4j-f2/te1/`, copied to `gates/4j-f2/te1/`;
- hadoop-engineer: `modules/hadoop/target/4j-f2/he1/`, copied to `gates/4j-f2/he1/`;
- orchestrator: `gates/4j-f2/`;
- code-reviewer wrote nothing.

## 7. Decisions for the human

1. **Phase 4J acceptance,** at 11 MET and 4 MET-WITH-LIMIT, with the residual owners in §5.
2. **The H-C (1) owner:** confirm spark-engineer (consulting hadoop-engineer) or reassign it.
3. **The derived common trigger in `36`:** confirm it or set another.
4. **Commit authorization:** a separate decision. N-1 still blocks Phase 6 and the 100k run.
