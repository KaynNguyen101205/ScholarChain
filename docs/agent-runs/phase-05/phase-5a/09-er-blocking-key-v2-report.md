# Record 09: entity-resolution-engineer report, work order 5A-ER-P1 (`blocking-key-v2` and `candidate-features-v2` DRAFTS)

Stored by the orchestrator. Order: `06-er-blocking-key-v2-order.txt`.

**Orchestrator verification.** sha256 recomputed:

| File | Lines | sha256 |
|---|---|---|
| `modules/entity-resolution/policy/blocking-key-v2.md` (new) | 402 | `7ddd6ad20edd31dc38de3dcccef7273b6b639cea467308f5eabf99d6af75e490` |
| `modules/entity-resolution/policy/candidate-features-v2.md` (new) | 213 | `ec3d0571c4a32365831b69c8b2076b563a0182e484834459df1e8aa57520fbe6` |
| `blocking-key-v1.md` (pinned, unchanged) | | `3699513d86b59a78b605ae6eec165abfd163099119e92b8c90a3384355b524ad` |
| `candidate-features-v1.md` (pinned, unchanged) | | `6069a14b01719c09ca5fcf83abf8c6420af2062f6a24033639a33e9f609200ca` |

`git diff --stat` is empty: no tracked file changed.

## Owner's report (verbatim)

STATUS: COMPLETE (both policy drafts written, marked DRAFT, pending code-reviewer review and human acceptance, not frozen)
OWNER: entity-resolution-engineer
WORK ORDER: 5A-ER-P1 (obligation #3). Authority: human order 00 §3, consult record 02 and scoping record 04 §A. Baseline: HEAD 6a4182d921fed1d625607a66621ff443b14a51db, checked with `git rev-parse HEAD`. Build variant: policy text only. The code it specifies is shared `modules/core` source for `core` (Scala 3) and `core212` (Scala 2.12). It needs no version-specific root, and both files state this in their headers.

FILES CREATED: blocking-key-v2.md (sha256 7ddd6ad2…e490); candidate-features-v2.md (sha256 ec3d0571…fbe6).
FILES MODIFIED: none.

COMMANDS RUN (no command wrote anywhere except the two new files and the session scratchpad): `git rev-parse HEAD`; `sha256sum` of every policy file, before and after; `git status --porcelain`, before and after; read-only `sed`, `grep`, `cat` and `find` on the policy files, JOBS.md, StableIds.scala, SourceAssertions.scala, ExactIdentifiers.scala, BlockingPolicy.scala, MatchCandidates.scala, GraphRecords.scala, DblpFieldAssembly.scala and the phase-4-closure/01 record; `python3 -I -B` one-liners that counted fields in the tracked demo J01 d01 `works` and `venues` parts and the J02 d02 `works`, `mentions` and `associations` parts (counts only, no record content copied); a `python3 -I -B` lint of both new files (markdown table pipe counts, vocabulary check of every new name). sbt was not run: the order's gate is the hash and status check, the change is policy text only, and `sbt check` would write `markTestRun` and build output, which this order does not permit.

TEST RESULTS: none. No code changed; gold-set evaluation not applicable. Precision, recall, F1, resolution coverage and unresolved rate N/A (0 decisions, 0 labelled pairs).

VALIDATION RESULTS: v1 files byte-unchanged (blocking-key-v1.md 3699513d…24ad and candidate-features-v1.md 6069a14b…00ca identical before and after; every other policy file also unchanged). `git status --porcelain` diff shows exactly the two new lines. An untracked `researcher-resolution-v1.md` was already present (sha256 723c4e99…bbdb8) and untouched. Table lint passed for both files; the vocabulary check found no banned word in any new name.

Facts observed and cited in the text (BK2 §11): demo DBLP run d01 (`dblp-slice-v1`): 10 `inproceedings` works, all with a venueId, 2 distinct venues, no null year. Demo OpenAlex run d02 (`openalex-slice-v1`): 0 of 5 works have a venue; 19 mentions and 20 MENTION_INSTITUTION associations over 18 mentions, with 6 distinct `openalex:I…` IDs and at most 2 per mention. No tracked `openalex-slice-v2` run tree exists. `ror` never normalizes under `source-identifier-normalization-v1` (SourceAssertions.scala:289-291).

CONTENT, mapped to the order items:
1. Scope and the 4C-ER-C1 reading folded in: BK2 §§1-2.
2. v1 families keep identical key texts; v1 producible byte-identical by label; `cbk1` and `mc1` change because the label is in their preimage, so evaluation keys on the semantic pair: BK2 §3.
3. Families WV (L0 `WV|VS|Y`, L1 `WVA|…|FF-or-_`, L2 `WVAT|…|s1-or-_`, a 14-entry venue stoplist, digit and ordinal tokens dropped) and RA (`RA|openalex-institution|family|i1-or-_|I…`): BK2 §§4-9, covering source fields per source and label; missing, one-sided and conflicting values; F10 (a folded-name venueId is only a join key inside one run; the S-id is never read); bounds and oversize; 29 counter names; rootKeyText layouts.
4. Blocking opportunity versus identity evidence: BK2 §13.
5. OpenAlex pin: v2 chain to `openalex-slice-v2` only, v1 chain to v1; all seven review points answered: BK2 §10.
6. candidate-features-v2: CF2 §§0-11. MENTION 22 entries (`affiliation.institutionInter` redefined with MISSING by side). WORK 21 entries (`venue.equal` stays NOT_APPLICABLE with reworded rationale; `venue.nameEqual`, `venue.nameTokenInter`, `venue.nameTokenUnion` added). "§17" corrected to "WORK catalog entry 17". candidate-side-v2 bound.
7. What current inputs can show, implementation and real data separate; RA real yield structurally 0 (DBLP has no affiliations; P1 needs a DBLP side): BK2 §11.
8. Synthetic worked examples: BK2 §14 (V1-V10, RA, rootKeyText) and CF2 §9 (F1-F10, A1-A6), covering every new key level and feature status including the six required cases.
9. Work items per owner (domain D1-D6, hadoop H1-H7, test T1-T3) and 11 consult review points: BK2 §16.

ASSUMPTIONS: Order item 6's "all v1 features unchanged" excludes `affiliation.institutionInter`, which the same item says to redefine; `venue.equal` keeps its v1 definition. The v2 chain refuses `openalex-slice-v1` (PC-23); otherwise every OpenAlex venue would look MISSING when simply not extracted. The venue stoplist (PC-26) and ordinal rule (PC-25) were chosen for meaning and are unevaluated; the first v2 J05 run is the first measurement.

RISKS: Real WV cross-source yield may be 0 because DBLP abbreviates names (e.g. `sigmod` vs `management data`). RA adds work for a real pair yield of 0. PC-34: no `affiliation.institutionUnion`, so Phase 5 cannot form an institution ratio (flagged for review). The 29 counter names must fit the J05 budget of 64 per job. RR-4E-1 carried unchanged. The family tag `WV` clashes with v1's value-set notation `WV(w)`; both texts write the value set as `WIDV(w)`.

MANUAL ACTION REQUIRED: after code-reviewer review, a human accepts or amends both drafts, including PC-23 to PC-34 (PC-34 in particular) and the stoplist. PC-11 (v1) still needs human confirmation.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: code-reviewer (read-only) → human acceptance → domain-engineer (D1-D6, both variants), hadoop-engineer (H1-H7, including the local v2 chain and the v1 byte-identical rerun of candidate-a), test-engineer (T1-T3) → ER consult review against BK2 §16 points 1-11 → code-reviewer. Exit evidence for #3: the accepted policy, independent vectors, and a verified J05 run under v2, implementation and real-data coverage reported separately.
