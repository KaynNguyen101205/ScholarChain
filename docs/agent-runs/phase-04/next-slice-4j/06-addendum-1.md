# 4J plan addendum 1: dispositions of review 01 (orchestrator)

**How this addendum works:**
- It **supersedes** the passages of `02`-`04` named below. No earlier record is rewritten.
- Where this addendum and `02`-`04` differ, this addendum governs.
- **All 15 findings of `05` are accepted.** Findings 1, 3(b), 4, 6, 7 and 8 were re-verified against source by the orchestrator.

## A-1. Criterion 1, the pairs count (finding 1; supersedes the `pairs` row of `04` §5 criterion 1)

**The corrected row:** exported `pairs` = J08 `EMITTED_PAIR` = the J08 `pairs` line count = the upstream `run-completion.json` `emittedPairs`.

**Why:**
- `DblpJobs.scala:501-513`: `EMITTED_PAIR` is counted once per published line, and `DUPLICATE` counts repeats.
- `PipelineDriver.scala:836-841`: the driver requires `EMITTED_PAIR` = the pair budget.
- `PublicationGate.scala:318, 334`: the completion field.

**A new refusal for J09:** it refuses, before any write, an upstream whose J08 `DUPLICATE` counter is not 0, or whose `pairs` line count differs from `emittedPairs`.

**The adversarial "duplicate lines" case** (criterion 9) asserts that refusal. It does not assert a reduced count.

## A-2. 4J-0 timing and the stress run (finding 2; supersedes `03` §4 item 3 and the 4J-0 row of `04` §4)

**G-1 stands without exception for every gate of record.** `sbt check` runs alone.

**The 4J-0 gate of record, all on one pinned tree:**
1. R4 is green after the fix (A-3).
2. The isolated spec passes 20 consecutive times.
3. **3 consecutive green `sbt check` runs, each run alone.**
4. `code-reviewer` APPROVE.

**The labelled stress run, S-1.**
- One additional `sbt check` runs alongside the dataset suite. It is recorded as **"stress run, not a gate of record"**. It is the one named exception to G-1.
- Its purpose is to show that the hardened harness survives the I6 condition.
- **If it is red:** it is classified under G-2 and reported. 4J-0 is not accepted until the cause is dispositioned.
- **If it is green:** that is supporting evidence only.

**The pinned tree.**
- Every 4J-0 run uses one tree. Its paths under `modules/`, `tests/`, `project/` and `build.sbt` equal HEAD plus the 4J-0 test changes only.
- This is proved by a path-set SHA-256 snapshot before and after each run, as in earlier gates.
- **So 4J-B, the first stage that writes outside `tests/**`, starts only after the 4J-0 runs.**
- 4J-A, which is design only and writes no source, may run alongside 4J-0.

## A-3. 4J-0 scope (finding 3; supersedes `03` §4 items 1, 2 and 4, G-3, and the 4J-0 rows of `04` §3 and §4)

### (a) R4, the mechanism test

**Order of work:**
1. test-engineer writes R4 first.
2. It runs R4 against the **unhardened** `DblpAdversarialSupport.regularFiles` (`:209-215`).
3. It records the pre-fix result.
4. Only then does it harden the helper.

**If R4 never throws before the fix,** within its bound of 1000 trials or 60 s, whichever comes first, the mechanism is reported as **still INFERRED**. The hardening may still proceed as a defensive change.

**After the fix,** R4 targets the hardened helper and the hardened callers. It stays in the suite, so it runs inside `sbt check`, with a bound of 1000 trials **and** a 10 s time cap. A green R4 must not depend on the race happening.

**The stack capture (R3)** is a temporary, uncommitted debug change. It records the exception, its stack and its step.

### (b) The affected-walk inventory

The inventory is built from a grep, not from spec names. The orchestrator observed `git grep -n -E "Files\.(walk|list)\(" -- tests modules/hadoop/src/test`.

**Owned by test-engineer (`tests/**`):**
- `AdversarialHadoopSupport.scala:40` (`Files.list`; reached by `entryNames`);
- `DblpAdversarialSupport.scala:212`;
- `DblpScratchContainmentAdversarialSpec.scala:33` (a walk over `/tmp/hadoop`; its run-scratch listings are the `entryNames` calls at :80 and :82, **correcting `03`'s ":78"**);
- `HadoopTestWiringSpec.scala:28`;
- `IdentifierAdversarialSupport.scala:295`;
- `SourceAdversarialSupport.scala:201`;
- `SpikeScratchContainmentSpec.scala:30`;
- `tests/contracts/.../ExactIdentifierContractSpec.scala:1699` (`Files.list`).

**Owned by hadoop-engineer (`modules/hadoop/src/test/**`):**
- `CandidateFinalizationSpec.scala:26`;
- `FinalizationProtocolSpec.scala:21, :69, :133`;
- `IdentifierFinalizationSpec.scala:34`;
- `PipelineBoundsSpec.scala:401`;
- `PipelineJobsSpec.scala:418`;
- `PipelineTestSupport.scala:167, :209`;
- `RunPathSafetySpec.scala:18`;
- `SourceFinalizationSpec.scala:24`;
- `spike/LocalJobSpike.scala:239, :307, :314`;
- `spike/LocalJobSpikeSpec.scala:96`.

**How each site is classified:**
- **EXPOSED:** it lists or walks a run directory, its `hadoop-tmp`, or `/tmp/hadoop`, whenever the call happens (see (e)).
- **NOT EXPOSED:** it lists a static tree, with a one-line reason.

### (c) The line correction

This is folded into (b).

### (d) The hadoop-engineer audit now gates

**What hadoop-engineer does:** a separate hadoop-engineer order classifies its 15 sites, then fixes every EXPOSED site under `modules/hadoop/src/test/**`, or records a reasoned exemption.

**Gate:** code-reviewer reviews the classification and the fixes.

**4J-C cannot be accepted until** both the test-engineer and the hadoop-engineer parts are accepted. The 4J-0 gate of record (A-2) runs on a tree that includes both.

### (e) G-3, restated

A "live run directory" is **any run directory, its `hadoop-tmp`, or the local runner's `/tmp/hadoop`, at any time after a job in that JVM was submitted.**
- **Why so broad:** Hadoop's post-SUCCEEDED cleanup can still be running after the driver returns (`03` K4; spec :158-159).
- **The rule:** every test walk or listing of such a directory must tolerate vanishing entries. A `walkFileTree` visitor that continues on `visitFileFailed` and `postVisitDirectory` meets this, as does treating an `IOException` or `UncheckedIOException` as "not settled".

## A-4. D-J2 restated (finding 4; supersedes `04` §6 D-J2)

**The evidence classes today** (`modules/hadoop/JOBS.md:758`, `:767`):
- Identifier runs accept `REAL_RAW_EXTRACT` through `openIdentifierUpstream` (`openDblpExtractEvidenceAccepting`, `RunOutcomeReader.dblpAccepting`), since 4H H-2 and H-3.
- `openDblpExtract`, `openUpstream` and the candidate run keep {`REAL_RESERIALIZED`, `SYNTHETIC`}.

**D-J2 asks the human to choose J09's gate function, which settles the inheritance:**
- **(i) The pinned family** (`RunOutcomeReader.dblp`, `openDblpExtract`). J09 **refuses** `REAL_RAW_EXTRACT`.
- **(ii) An accepting variant**, like the identifier run. J09 accepts `REAL_RAW_EXTRACT` and records the evidence class in the export manifest.

**The orchestrator's recommendation is (ii).** The planned integrated run of at least 100,000 works and the 4F k-prefix runs are raw extracts of the pinned dump. Under (i), J09 could not export them, and N6 would have to be revisited at the integrated run.

**The design consults in 4J-A confirm** which classes J01, J07 and J08 runs themselves carry, before the freeze.

## A-5. The fixture is tied to J09's real output (finding 5; adds criteria 13 and 14 to `04` §5)

**Criterion 13. The fixture equals J09's output.** A cross-module test by test-engineer, in `tests/adversarial/hadoop/src/test/scala/scholarchain/adversarial/hadoop/GraphExportFixtureParitySpec.scala`, compares two things:
- a fresh J09 export of S2;
- the tracked fixture at `modules/spark/src/test/resources/graph-export/**`, which it reads as a file.

The two must be equal after RunId masking: the same table files, the same line multisets, and the same manifest, masked.
- `sparkAnalytics` gains no dependency.
- `build.sbt` is unchanged, unless a separate build-engineer order is needed for test resources.

**Criterion 14. No absolute local paths in the fixture.**
- No line may contain the repository root, a home directory, `/tmp/`, or any value that begins with `/`.
- The same parity test asserts it.
- Completion `inputs` paths may be absolute (`JOBS.md:331`), so the fixture's provenance sidecar records repository-relative paths and hashes only.

**Files in scope** (`04` §3, test-engineer row): add the parity spec above.

## A-6. ORCID wording (findings 6, 7, 10 and 13; supersede the named passages of `02`)

**`02` §1.2, after-exit (finding 6).** The source for "the human reported a successful after-exit verification" is the committed message of `c356db28efa23894bf61fb4f7a0a6973a3db1968`. It says: "Manual after-exit cleanup was pending when record 20 was written. The owner subsequently reported that the check, apply and final verification each returned ALL PASS."
- Record `phase-4i/20` §4 still lists those items as pending, as the account at that time.
- "No retained copy exists" is replaced by: **"no copy is available to the project, and none may be used or reconstructed."** The user-controlled copies listed in `phase-4i/20` §4 are outside the project's reach and outside this plan.

**`02` §1.1, the CSV iD and the cohort (finding 7).** It is replaced by:
- The CSV-looked-up iD is the T2 candidate `ed7876dc58b9` (`next-slice-4i/03-plan.md:90`).
- **D-3 selected T3-B.** The ratified cohort is `1e88424fac1c` and `1e5b33fdd679` (`next-slice-4i/04-addendum-1.md:129`), with digest `bf0020a7…` ratified in D-10 (`phase-4i/11`). The T2 alternative has a different digest (`04-addendum-1.md:130`).
- This is a pre-run selection fact, and it reveals no per-slot outcome.

**`02` §3 and `04` §1, the scope of the block (finding 10).** **What is blocked is ORCID's contribution to N2, not N2 itself.**
- `phase-4f/56:77` records "The third dataset is undecided".
- The deduction at README :3054 does not name a source.
- So the human has **an alternative to DEC-3: a portfolio choice under DEC-1** (manifest `DEC-1-PORTFOLIO`, `APPROVED_CANDIDATE_SCOPE_ONLY`). The human could choose another third enrichment source, such as OpenCitations or Semantic Scholar (README :443, :447). That source would then need its own acquisition order and manifest entry.

**`02` §3 item 1 (finding 10).** It additionally cites the manifest DEC-3 `next_step` (`datasets/dataset-manifest.yaml:71`). Any other ORCID request "needs the exact anonymous endpoint and terms confirmed from an official page without credentials".

**`02` §1.2, the normalizer caution (finding 13).** Any future ORCID works normalizer must meet two conditions:
- Each field and fixture choice cites a **pre-run tracked source**: `modules/entity-resolution/policy/orcid-works-listing-v1.md`, `datasets/scripts/orcid_works_body.py`, `phase-4i/03` and `06`.
- Its review is done by an instance that has **not** seen the private C.4 (b) material. The post-run reviewer has seen it. **This planning session has not:** its transcript began after I6.

## A-7. Triage record corrections (findings 8, 9, 12 and 15; supersede the named passages of `03`)

**§1, the tally (finding 8): 8 passes and 1 failure** on the same `modules/`, `tests/` and build tree. The passes are:
- `phase-4h/gates/h7`;
- `phase-4i/gates/i2`, `i3`, `postrun`, `postrun-r1`, `closure` and `closure-r1`;
- the i6 rerun.

Each shows "hadoop ran 1542 tests: Passed" (orchestrator grep). That is still too few for a rate.
- The rerun's isolation **is** recorded: `sbt-check-rerun.summary.txt:1` reads "rerun alone (no concurrent dataset suite)".
- The *first* run's concurrency remains the orchestrator's account.

**§4, R0 (finding 9).** The i6 raw log is not covered by `phase-4i/16` §6.2. Its content class comes from `phase-4i/20` §8, which says the raw `sbt-check*.out.txt` logs hold "times of day and the pre-existing test ORCID strings".

**The reproduction labels, defined (test-engineer's labels; finding 9):**

| Label | What it is |
|---|---|
| R0 | the bounded evidence read (needs the human's authorization) |
| R1 | the isolated stress loop of the single spec |
| R2 | R1 under concurrent IO load |
| R3 | the uncommitted debug-only stack capture in `FillBeforeFinalCheckControl.fill` |
| R4 | the mechanism test |

`04` §6 D-J6's "the stack capture" means R3.

**§4, the first paragraph (finding 12).** It is replaced by: **"No production defect was found.** The production possibility (estimated at about 10%) is carried as a risk until the R3 stack capture in 4J-0. The throw site is unknown, and the shaded `hadoop-client-runtime` classes were not inspected."

**§3, the process note (finding 15).** The test-engineer agent's backgrounded grep **ended**: the agent's final completion notification reported no live background work. Its report was unchanged.

## A-8. Ranking wording (finding 11; supersedes the J09 and 100k rows of `04` §1)

**The J09 row:**
- J09 is **the bridge the assignment requires** (Job 7 at README :1158, and J09 at :2239-2240).
- J07 `teams` and J08 `pairs` are already Hadoop outputs that Spark could read under :2249. J09 supplies the **partitioned, manifest-described, contract-versioned** form that Job 7 asks for.

**The 100k row:** it ranks second because it is **better run after J09**, so that the integrated run exercises the export. When it runs, it will also need a separate order authorizing access to the dataset cache.

## A-9. The table name (finding 14)

The table that `04` calls `mentions` is renamed **`authorships`**. It is built from J07 `authorships` (`authorship-v1`).
- Whether the export also carries J01 `mentions` (`author-mention-v1`) is a 4J-A design decision.
- `04` criterion 1's mention row reads: exported `authorships` = the J07 `authorships` line count.
