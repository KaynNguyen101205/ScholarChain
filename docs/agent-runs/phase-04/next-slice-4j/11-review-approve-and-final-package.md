# 4J planning: review 04 (APPROVE), final wording fixes and the handoff package (orchestrator)

## 1. Review 04 (code-reviewer, work order 4J-PLAN-REREVIEW-3): APPROVE

**Stored by the orchestrator.**
- **Review target:** `10-addendum-3.md`, read with `00`-`09`.
- **The review-03 findings:** F1-F6 are all **CLOSED**.
- **Readiness:** "Ready, subject to L1-L3 (wording only)".
- **Reviewer's report contract:**
  - STATUS: COMPLETE;
  - FILES CREATED: none, FILES MODIFIED: none;
  - COMMANDS RUN: none (Read and Grep only).
  - No forbidden path was read.
- **Citations verified by the reviewer:** every citation in `10`, plus `Ids.scala:273-296`, `DblpFieldAssembly.scala:251`, `IdentifierPipeline.scala:105`, `CandidatePipeline.scala:144`, the S1 and S2 `orcid=` counts, and `DblpRepeatabilityAdversarialSpec.scala:66-68`. The last is a precedent for pinned-RunId runs at different reducer counts.
- **Scala boundary:** intact. Nothing exceeds the planning order.

**Findings:**
- **L1. LOW.** D-J5 authorizes "the single" S-1, but C-3 repeats S-1 on every edited tree.
- **L2. LOW.** The fallback "(ii) without 15.3" should also drop 15.4.
- **L3. LOW.** D-J4 should say that the fixtures also hold DBLP-asserted ORCID iDs, because `DblpFieldAssembly.scala:251` copies them into `sourceAuthorIds`. The orchestrator re-verified this.
- **INFO I1-I8**, covered in §2:
  - I1: the owner of the masking and digest function;
  - I2: canonical-form edge cases;
  - I3: compare the manifest in variants (b) and (c);
  - I4: J09 RunId injection;
  - I5: the R1 60-minute bound is unmeasured;
  - I6: the attempt-cap wording;
  - I7: `06` A-5 "same table files" is superseded by C-1;
  - I8: the S1 run needs the declarations file, and its sidecar names it.

## 2. Final wording fixes (they supersede the named passages; no earlier record is rewritten)

**L1 (supersedes the S-1 item of `08` B-8 D-J5 and the "sole exception" sentence of `08` B-1).** The G-1 exception covers **one S-1 per pinned 4J-0 tree, at most three in total.** That is one tree for the first attempt plus at most two review-driven attempts (see I6). D-J5 authorizes exactly that.

**L2 (supersedes the fallback sentence of `10` C-2).** If (ii) is chosen without D-J4 (b), the human chooses either (i), or **(ii) without 15.3 and 15.4**, which is recorded as an open item.

**L3 (supersedes the content description of D-J4 in `04` §6 and `10` C-2).** Each fixture holds:
- DBLP author names;
- **DBLP-asserted ORCID iDs**, which J01 copies into `AuthorMention.sourceAuthorIds` (`DblpFieldAssembly.scala:251`).

Both are already tracked in S2 (1 `orcid` attribute) and S1 (38 `orcid` attributes). They are DBLP assertions, not D-8 material. The fixtures hold no absolute path.

**I6 (clarifies `10` C-3).** "Review-driven attempts are bounded at two" means **two re-attempts after the first attempt, so three pinned trees at most.** It is independent of the single red-run re-attempt in `08` B-1.

**Carried to the 4J-A design freeze, which must settle each one:**

| Item | What the freeze must settle |
|---|---|
| I1 | The owner and module of the masking and canonical-digest function. If it is in `modules/core`, it is domain-engineer's, as shared source compiled in both `core` (Scala 3) and `core212` (Scala 2.12). The test-engineer parity spec keeps an independent oracle |
| I2 | The canonical form of an empty table; the path syntax for array elements; the token's JSON type; codec re-encoding or text substitution |
| I3 | Variants (b) and (c) of criterion 5 also compare the run-invariant manifest byte for byte |
| I4 | A standalone J09 takes an injected `runId` in its params, as `IdentifierPipeline` and `CandidatePipeline` do |
| I5 | The R1 60-minute bound is unmeasured. Running out of time is "not met" (`10` C-3) |
| I7 | `06` A-5 "the same table files" is superseded by `10` C-1 |
| I8 | The S1 run passes `declarations` = `datasets/samples/dblp-raw/dblp-2023-06-28.char-entities.dtd`. The S1 fixture sidecar names `dblp-raw-verbatim-subset-v1` and the SHA-256 of the declarations file |

## 3. Handoff: the reading order of the plan

1. **`00`**: the order.
2. **`01`**: the baseline.
3. **`02`, amended by `06` A-6, `08` B-4 and `10` C-4 (F5)**: ORCID, question 1.
4. **`03`, amended by `06` A-3 and A-7, `08` B-1 and B-2, `10` C-3 and C-4 (F6), and §2 above**: the triage, question 2.
5. **`04`, amended by `06`, `08`, `10` and §2 above**: the recommendation and the slice.
6. **`05`, `07`, `09` and this record**: the reviews.

## 4. Decisions for the human

**For 4J (J09 mention-level export, N6):**
- **D-J1.** Accept the mention-level, DBLP-only scope. The enrichment tables are deferred, and N6 stays partially open.
- **D-J2.** Choose J09's evidence-class gate:
  - (i) the pinned family, which refuses `REAL_RAW_EXTRACT`;
  - (ii) an accepting variant, which accepts it and adds criterion 15.

  The orchestrator recommends (ii) (`06` A-4).
- **D-J3.** The output format. JSONL is proposed. Parquet would need a `build-engineer` order.
- **D-J4.** Permit the tracked export fixtures, which hold names and DBLP-asserted iDs already tracked (L3):
  - (a) S2-derived;
  - (b) S1-derived, under (ii) only.
- **D-J5.** Ratify G-1 to G-3 as amended. Authorize:
  - the test-engineer and hadoop-engineer 4J-0 orders;
  - the R1 and R3 runs;
  - one S-1 per pinned tree, at most three (L1).
- **D-J6 (optional).** Authorize the bounded R0 read of excluded local evidence (`03` §4, `06` A-7).

**For ORCID (N2), independent of 4J:**
- **DEC-3**, with its sub-decisions, given in `02` §3 and amended by `06` A-6 and `08` B-4:
  - the route;
  - the DOI-selected cohort and its bound N;
  - the endpoints (G2-R);
  - retention and Git, a successor to D-8;
  - D-5b's processing purpose.
- **Or**, if ORCID stays unavailable, a human amendment of `DEC-1-PORTFOLIO` and `candidate_scope` (manifest `:37-39`, `:42-46`) to choose a replacement third source.

## 5. Package state

- **Records:** 12 planning records, `00`-`11`, and their SHA-256 list `planning-package.sha256`. All are untracked and new.
- **What this stage changed:** only these records. The orchestrator ran no test, wrote no source, made no network request, opened no dataset cache, and did nothing in AWS. Nothing was staged, committed, pushed or cleaned up.
- **Excluded local files:** the 626 excluded local files are untouched.
