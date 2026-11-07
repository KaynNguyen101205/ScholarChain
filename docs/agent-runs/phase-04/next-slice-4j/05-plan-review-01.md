# 4J plan review 01 (code-reviewer, work order 4J-PLAN-REVIEW): REQUEST_CHANGES

**Stored by the orchestrator.** code-reviewer writes nothing (`docs/agents.md`).
- **Review target:** `00`-`04` as first written.
- **Verdict:** REQUEST_CHANGES.
- **Findings:** 5 MEDIUM, 7 LOW and 3 INFO.
- **Reviewer's report contract:**
  - STATUS: COMPLETE;
  - FILES CREATED: none, FILES MODIFIED: none;
  - COMMANDS RUN: none (no shell; Read, Grep and Glob only).
  - The reviewer states it read no raw `*.out.txt`, no `datasets/cache/`, no `~/.claude` and no archive path.
  - A Grep for "after-exit" matched lines in the untracked `phase-4i/21-order-10.txt`, which is not on the forbidden list.

The dispositions are in `06-addendum-1.md`. The orchestrator re-verified findings 1, 3(b), 4, 6, 7 and 8 against source before accepting them.

## Findings (as reported)

1. **MEDIUM. `04` criterion 1, pairs.** "`EMITTED_PAIR`, minus J08 `DUPLICATE`" is wrong.
   - `EMITTED_PAIR` is counted once per published `pairs` line (`DblpJobs.scala:501, :511`), and `DUPLICATE` counts extra repeats (`:513`).
   - The driver requires `EMITTED_PAIR` = the pair budget (`PipelineDriver.scala:836-841`), which forces `DUPLICATE` = 0 in a completed run.
   - **Required:** exported pairs = `EMITTED_PAIR` = the `pairs` line count = the completion's `emittedPairs`. J09 refuses an upstream with `DUPLICATE` ≠ 0.
2. **MEDIUM. `03:84` and `04:68` against `03:89` (G-1) and `04:117`.** The 4J-0 gate needs one `sbt check` "alongside the dataset suite", but G-1 forbids that.
   - **Required:** a labelled stress-run exception, or drop the run.
   - **Also required:** pin the tree for the 4J-0 runs, because 4J-B may change `modules/core` at the same time.
3. **MEDIUM. The 4J-0 scope is incomplete:**
   - (a) R4 needs a recorded pre-fix failure, or the mechanism stays INFERRED. Say what R4 targets, and whether it runs inside `sbt check`.
   - (b) The affected-walk list is incomplete. It should come from a grep: `SourceAdversarialSupport.scala:198-204`, `IdentifierAdversarialSupport.scala:295`, `SpikeScratchContainmentSpec.scala:30`, `HadoopTestWiringSpec.scala:28`, `PipelineTestSupport.scala:164-169`, `RunPathSafetySpec`, `PipelineBoundsSpec` and the spike.
   - (c) `DblpScratchContainmentAdversarialSpec.scala:78` is not a walk. The `Files.walk` is at :33 (over `/tmp/hadoop`), and the run-scratch listings at :80 and :82 use `Files.list` (`AdversarialHadoopSupport.scala:40`).
   - (d) The hadoop-engineer audit gates nothing.
   - (e) "Live run directory" is ambiguous, because cleanup can continue after SUCCEEDED (spec :158-159).
4. **MEDIUM. `04:130`, D-J2, has an out-of-date premise.** Since 4H (H-2, H-3), identifier runs accept `REAL_RAW_EXTRACT` (`JOBS.md:758`). Only the candidate run and `openDblpExtract` refuse it (`:758`, `:767`). **Required:** restate it, and name the gate function J09 will use.
5. **MEDIUM. No criterion ties the tracked Spark fixture to J09's actual output.** **Required:**
   - a cross-module test that a fresh J09 S2 export equals the fixture after RunId masking, with no hadoop dependency in `sparkAnalytics`;
   - a check that the fixture and sidecar hold no absolute local paths (`JOBS.md:331`).
6. **LOW. `02:44-45`.**
   - "The human reported a successful after-exit verification" has no committed source, because `phase-4i/20` §4 lists it as pending.
   - "No retained copy exists" contradicts §4, which lists user-controlled copies.
   - **Required:** cite a source or remove the claim, and reword.
7. **LOW. `02:27`.** The claim "not a pilot cohort iD" needs complete citations (`next-slice-4i/03:72-75, :90`; `09:61`; `04-addendum-1:129`; the D-10 digest). It should read "D-3 selected T3-B". The statement is D-8-safe.
8. **LOW. `03:22-24`.** The tally should be **8 passes** and 1 failure: h7; the i2, i3, postrun, postrun-r1, closure and closure-r1 summaries; and the i6 rerun. Also, `sbt-check-rerun.summary.txt:1` does record "rerun alone (no concurrent dataset suite)".
9. **LOW. `03:100`, `04:135`.**
   - `phase-4i/16` §6.2 covers only the six pre-I6 logs, not the i6 log.
   - R2 and R3 are undefined.
10. **LOW. `02:80-82`, `04:7`.**
    - What is blocked is ORCID's contribution to N2, not N2 itself. `phase-4f/56:77` records "The third dataset is undecided".
    - Add the portfolio choice (DEC-1) as an alternative.
    - Cite the manifest DEC-3 `next_step` (`:71`).
11. **LOW. `04:17-18`.**
    - "The only bridge to Phase 6" is overstated: J07 and J08 outputs are Hadoop outputs too. J09 is the *required* bridge.
    - "Which this order forbids" confuses the planning order's limits with the slice's.
12. **LOW. `03:70`.** "Not a production blocker" is too strong. **Reword:** no production defect was found, and the possibility is carried as a risk until the stack capture.
13. **INFO. `02` §1.2 is sound.** Strengthen it in two ways: cite a pre-run tracked source for each field and fixture, and have the review done by an instance that has not seen the private C.4(b) material.
14. **INFO. `04:29`, `:83`.** The name `mentions` collides with the J01 `mentions` output (`author-mention-v1`), but the table is built from J07 `authorships` (`authorship-v1`). Settle this in 4J-A.
15. **INFO. `03:66`.** Record whether the backgrounded test-engineer grep ended.

## Confirmed by the reviewer

- **D-8 handling is sound.** No record reconstructs deleted data, infers or bounds a per-slot outcome, or holds a raw iD, name or title.
- **Question 1:** the evidence classes are kept distinct, and the facts were verified.
- **Question 2:** both runs are preserved, and OBSERVED is separated from INFERRED. The K citations matched the source.
- **Rules:** owners, module rules and Scala-boundary statements are consistent with `docs/agents.md` and `CLAUDE.md`.
- **Citations:** every README line citation matched.
