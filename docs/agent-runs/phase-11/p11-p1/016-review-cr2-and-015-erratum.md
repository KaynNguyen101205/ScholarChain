# Record 016: CR-2 code-reviewer re-review (stored by the orchestrator) and erratum to record 015

Reviewer: code-reviewer (Read/Grep/Glob only; ran no command, wrote no file). Stored verbatim in
substance by the orchestrator, 2026-11-13. LOCAL PREPARATION REVIEW; it cannot establish the
integrated Phase 11 verdict.

## 1. CR-2 report

```text
VERDICT: APPROVE (scoped: local preparation; not the integrated Phase 11 verdict)
All eight CR-1 findings resolved in the files; repairs add no new test defect; no assertion weakened
or vacuous. Four new minor findings (three in record 015, one leftover word in a measure string).

Resolution of CR-1:
- F-1 resolved: P11IdentityAdversarialSpec pure ASCII; \u escapes at 57, 59, 60, 177, 178, 190, 191,
  195; premise pinned at 127-161 (indices {0,2,4,9,11}, U+0410/0435/0435/0430/043E, CYRILLIC, others
  LATIN; exact NFC/NFD code points; UTF-8 bytes differ). Header 18-22 true.
- F-2 resolved: RunIdPaths 269-275 agrees with SourceRecords.scala:26, 257-259, the oracle MaskSet and
  JOBS.md:1534 (SourceRecords.scala:10 is a comment line stating the rule). maskedProblems 296-330
  reports RunId outside allowed paths (values or keys), lines with no allowed path, allowed paths not
  holding the RunId, and raw occurrence count != allowed values. Not trivially passing; conservative
  false positive possible, none observed. Unknown output name would throw, not pass. E06 negative
  control 767-816 discriminates (text-only masking shown equal first; both rawName messages
  asserted; exact copies quiet); observed T2-21:33.
- F-3 resolved: P11GraphFixtureRecordContractSpec 22-26 cites AdversarialContractSpec:33,51
  (reversed), :73 (self-pair), IndependentIdVectorSpec:160-166, PairOrderSpec:77; record 015 §2 fixes
  B10.
- F-4 resolved: two corruptions through exportProblems (631-648) with exact messages (320-328);
  observed T2-21:29.
- F-5 resolved: logs/010-dispatch-texts.md (T1 with disclosed pointer for record 005 §5; T1a
  verbatim), logs/013-t2-dispatch.md verbatim.
- F-6 resolved in report (230-234) and record 015 §1 B03, §2 F05; leftover word N-1.
- F-7 resolved: JOBS.md:1432 (56), :1436 (586), blocking-key-v1.md:33 (175), JSON README:74; JSON
  delta only that string (014-t2-delta.patch:351-356).
- F-8 resolved by record 015 apart from N-2, N-3.

Logs and records 013-014: T2-23 pointers verified (16; 166-169; 39502-39510; 40036-40037; markTestRun
41438-41446, hadoop 1991, all Passed; 630 s at 41447; EXIT=0 at 41448); 6478 line-anchored test
lines; 0 FAILED/ABORTED/CANCELED/IGNORED/pending/[error]. T2-21 19 succeeded (8+9+2), T2-22 4, T2-20
exit 0. +1 vs T1a = E06 negative control. Patch sections match file sizes; manifest matches hashes.
Record 012 faithful; renumbering disclosed in 013 §1. Agent line ranges within ±1 (cosmetic).

Record 015: rows A04, A10, A07, B01-B04, E06, F05, NC with log lines correct; "15 tests, 4 negative
controls" correct; B10/B03/F05 corrections correct; revisions 47c79145…, 3fba7b01…, 46f0428f…,
230422145a66… agree with records 004 and 011; no fabricated SHA, path or command; D-P7/8/9 kind
correctly qualified.

N-1 minor. P11GraphFixtureAdversarialSpec.scala:593 measure string still says "p11-b03 consumable
  mention-level export (not committed)" (T2-21:28 and T2-23). Wording contradiction in evidence logs
  only. Owner test-engineer. Fix: "regenerated mention-level export"; no assertion change.
N-2 minor. 015:63 D-P10 "implementation uncommitted" disagrees with record 004:16 ("implementation
  not started; nothing committed") and is not supported by the cited sources (record 004 and
  git worktree list). Owner orchestrator. Fix: restate 004 or cite the observation.
N-3 minor. 015:70 X-2 names domain-engineer alone and files it under "available interface not yet
  exercised"; owners per 015 §3 and records 010/011 are spark-engineer + domain-engineer (CO-1) and
  rag-engineer + domain-engineer (CO-2), and the missing thing is an accepted contract text. Owner
  orchestrator. Fix: list those producers; reclassify as a contract decision not yet made.
N-4 minor (cosmetic). 015:34 labels AdversarialContractSpec.scala:33-83 "(reversed pair)" but 73-83
  is the self-pair test; PairOrderSpec is shared core source, so a core212 rerun command could be
  listed. Owner orchestrator.

Observations: O-1 record 013's F-1 row shows NFC/NFD as visually identical raw text (record only).
O-2 Write/Edit tools decode \u escapes on save; any future edit of P11IdentityAdversarialSpec should
be followed by a non-ASCII grep. O-3 CR-1 observations still hold (UUID dirs accumulate; no network,
AWS or secret use).

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: CR-2, read-only re-review of P11-P1 T2 repairs and records 012-015; LOCAL PREPARATION
  REVIEW.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none (Read, Grep, Glob only)
TEST RESULTS: not rerun; supplied results agree with the raw T2 logs.
VALIDATION RESULTS: CR-1 F-1..F-8 resolved; new checks discriminate; nothing weakened or removed; no
  expected value changed.
ASSUMPTIONS: hashes not recomputed (no Bash); contents reviewed on disk; no Phase 5 material read.
RISKS: local preparation only; AS-1..AS-8 unconfirmed; researcher-level, storage, RAG, API rows
  BLOCKED; repairing N-1 changes a test hash and needs reruns.
MANUAL ACTION REQUIRED: N-1 to test-engineer (optional); N-2, N-3, N-4 to the orchestrator as a
  record 015 amendment. Human acceptance not given here.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: orchestrator handoff record, then human acceptance of P1 local preparation.
Reviewed scope: HEAD 234cc8c, nothing committed; HadoopTestWiringSpec d328f437…3fbf, g1.synthetic.xml
  7e49d856…d306, g3.synthetic.xml ce6b17cd…1321, P11GraphFixtureAdversarialSpec 66314a9b…cf07,
  P11IdentityAdversarialSpec d453f7d1…058f, g1-expected.independent.json 9244be3f…4cac,
  P11GraphFixtureRecordContractSpec f2f16d60…2f8d; records 012-015; logs/010-dispatch-texts.md,
  logs/013-t2-dispatch.md, logs/013-test-engineer-report-t2.md (T2), logs/014-t2-delta.patch,
  logs/014-scoped-tests-diff.patch, logs/014-tested-state-manifest.txt, logs/013-t2-2{0,1,2,3}-*.log.
```

## 2. Erratum to record 015 (N-2, N-3, N-4)

Record 015 is not edited, because CR-2 reviewed it as written. These rows supersede the named parts
of record 015 §2 and §4.

| Record 015 location | Superseded text | Corrected text |
|---|---|---|
| §4 D-P10, "Known revision" | "`~/ScholarChain-phase10-services` HEAD `46f0428`, implementation uncommitted" | "`~/ScholarChain-phase10-services` HEAD `46f0428` (observed with `git worktree list`); nothing committed after `46f0428`. Record 004 recorded 'implementation not started'. This session did not inspect that worktree, so its uncommitted state is not stated here." |
| §4 X-2, whole row | kind "Available interface not yet exercised"; producer domain-engineer | Kind: contract decision not yet made. Producers: CO-1, spark-engineer (Phase 6 metric contract: whether `A_r = T/P`, `M_r` against team sizes, and `W` against edge weights are invariants) and domain-engineer (validator in `GraphRecords.scala:274-330`). CO-2, rag-engineer (verifier contract for evidence IDs absent from the bundle) and domain-engineer (`RuntimeRecords.scala:488-505`). Consumer rows: B19 delta, D08. Acceptance: an accepted contract text that requires the rule. Rerun: NOT YET AVAILABLE. |
| §2 B10, label and commands | "`CON/AdversarialContractSpec.scala:33-83` (reversed pair)" | "`CON/AdversarialContractSpec.scala:33-83` (reversed pair at 33 and 51, self pair at 73)". Commands: `$SBT "contractTests/testOnly scholarchain.contracts.AdversarialContractSpec"`, `$SBT "core/testOnly scholarchain.domain.PairOrderSpec"` and, for the Scala 2.12 variant of the shared source, `$SBT "core212/testOnly scholarchain.domain.PairOrderSpec"`. |

The "Available interface not yet exercised" kind in record 015 §4 now holds X-1 only
(`GraphExportReader`).

## 3. Open item N-1 (not repaired in this continuation)

N-1 is a measure string in `P11GraphFixtureAdversarialSpec.scala:593`. It affects log wording only,
and no assertion depends on it. Repairing it changes a test hash, so it needs another full `sbt
check` and a review. The orchestrator did not dispatch it, and lists it for the next test-engineer
work order. Records 015 §1 and this record are the authoritative description: the export is
regenerated per run and is not a kept fixture.
