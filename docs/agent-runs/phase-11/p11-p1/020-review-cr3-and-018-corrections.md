# Record 020: CR-3 final review (stored by the orchestrator) and corrections to record 018

Reviewer: code-reviewer (Read/Grep/Glob only; ran no command, wrote no file). Stored by the
orchestrator, 2026-11-14, verbatim in substance. LOCAL PREPARATION REVIEW; it is not the Phase 11
verdict. Human acceptance is not recorded here.

## 1. CR-3 report

```text
VERDICT: APPROVE (scoped: local preparation; not the Phase 11 verdict)
N-1: CLOSED

1. N-1 closed. P11GraphFixtureAdversarialSpec.scala:593 reads
   s"p11-b03 regenerated per-run mention-level J09 export (not committed): runDir=${e.runDir} " +
   (100 columns); no "consumable" in any P11 file. 019-t3-delta.patch is one hunk, -1/+1, inside the
   measure(...) call. 019-final-scoped-tests-diff.patch has the same 1812 lines and section offsets
   (1, 17, 31, 45, 868, 1221, 1373) as 014-scoped-tests-diff.patch; the only difference is line 643.
   File is pure ASCII. T3-30 EXIT=0 (line 9); T3-31 "succeeded 19", EXIT=0 (47, 50), measure at 28;
   T3-32 6478 anchored = 6478 total, 0 FAILED/ABORTED/CANCELED/IGNORED/pending/[error], markTestRun
   41443-41451 (hadoop 1991, all Passed), Total time 1418 s at 41452, EXIT=0 at 41453; P11 lines
   19-22, 40314-40322, 40723-40724; CO-1 at 16; measure at 40186. runDir/RunId/manifest differ
   between T3-31 and T3-32.
2. Final scope: 019-final-tested-state-manifest.txt lists exactly the 7 tests/** paths with the 019
   §4 hashes; only P11GraphFixtureAdversarialSpec differs from T2. SHA-256 not recomputed (no Bash).
3. Record 018 §3 against 020-input-dependency-command-output.txt and the reflog files: every full
   SHA, parent, ancestry result and count verified; reflog epochs converted by the reviewer match
   origin/main push 234cc8c→2304221 at 2026-11-13 23:01:33 -0600, 632801a 23:40:53, 49a5297
   23:33:30, aae84ab 23:13:25, 4519e21 23:55:38; phase-10 branch created at 46f0428 at 16:16:15
   (supports the 016-erratum explanation). tests/adversarial/spark at build.sbt:194,196 of 49a5297;
   record 41 scope; ClaimVerifier at 46f0428; 632801a text "Accepted by the owner as LOCAL
   PREPARATION ONLY (record 028, outside this commit)"; Phase 5 diffstat on the blocking/feature
   code and JOBS.md; three *.status-accepted.txt files and none for researcher-resolution-v1.
   Classifications correct; no rerun command guessed.
4. Record 019 agrees with logs and files. The load-average/Phase 13 explanation is not checkable from
   the logs but not contradicted. Record 018 corrections table agrees with the captured output.
5. No further verifiable test-quality concern.

M-1 minor. Record 018 §3 states facts the captured output does not show: Phase 5 row "Resolution and
  matching code (Resolution*, MatchDecisionV2/V3, matching/*)"; Phase 6 quote "batch k-core peeling,
  unweighted"; "distinct works, self-pairs dropped"; v1 policy files unchanged; "every revision has
  234cc8c as an ancestor" (includes f8dc8b4, not captured); --dirstat/--name-status outputs named
  but not captured; ACCEPTED inferred from file names only; JOBS.md "+795 lines" while the stat
  counts 795 changed lines including deletions; the diffstat pathspec not recorded. Provenance only.
  Owner orchestrator. Fix: capture the outputs in a new log or mark the statements unverified.
M-2 minor. Record 018 §2 states that the shell's pgrep matched its own command line, but 018 also
  observed that no process arguments contained the loop text, so the self-match is unsupported. The
  observed sufficient cause is other sbt processes with -java-home (phase06-integration was running).
  Disposition unaffected. Owner orchestrator. Fix: state the observed cause; mark the self-match as
  possible but unconfirmed.

Observations: O-1 016 erratum D-P10 statement was stale when written; reflog confirms 23:40:53.
O-2 validity scoped to 234cc8c; 2304221 changes code A04/A10 call and rewrites JOBS.md; reruns and
citation rechecks required on integration. O-3 CR-1/CR-2 observations still hold.

STATUS: COMPLETE
OWNER: code-reviewer
WORK ORDER: CR-3, final read-only review of P11-P1 (T3 and records 016-019); LOCAL PREPARATION REVIEW.
FILES CREATED: none
FILES MODIFIED: none
COMMANDS RUN: none (Read, Grep, Glob only)
TEST RESULTS: not rerun; supplied results agree with the T3 logs.
VALIDATION RESULTS: N-1 closed; final scope 7 files; 018 §3 SHAs, parents, ancestry and timestamps
  verified; classifications correct; no guessed rerun command.
ASSUMPTIONS: hashes not recomputed; commit objects judged from captured output only; no Phase 5
  evaluation material read (only ref and reflog files under /home/namkhanh/ScholarChain/.git).
RISKS: local preparation only; AS-1..AS-8 unconfirmed; no integrated snapshot; valid at 234cc8c only.
MANUAL ACTION REQUIRED: optionally resolve M-1, M-2 in a new record; human acceptance decision.
BLOCKED-ON OWNER: none
BLOCKED-ON EVIDENCE: none
NEXT GATE: human acceptance of the P1 local preparation (not the Phase 11 verdict).
Reviewed scope: HEAD 234cc8c, nothing staged or committed; HadoopTestWiringSpec d328f437…3fbf,
  g1.synthetic.xml 7e49d856…d306, g3.synthetic.xml ce6b17cd…1321, P11GraphFixtureAdversarialSpec
  1df60a94…d044 (full value 1df60a9487615ab14aafded3c18175d75cdc8765ef146dde83122c54790ed044),
  P11IdentityAdversarialSpec d453f7d1…058f, g1-expected.independent.json 9244be3f…4cac,
  P11GraphFixtureRecordContractSpec f2f16d60…2f8d; records 016-019; logs/019-t3-dispatch.md,
  logs/019-test-engineer-report-t3.md (from 296), logs/019-t3-delta.patch,
  logs/019-final-scoped-tests-diff.patch, logs/019-final-tested-state-manifest.txt,
  logs/019-t3-3{0,1,2}-*.log, logs/020-input-dependency-command-output.txt; reflogs of origin/main
  and phase-06-local-prep, phase-06-integration-local, phase-07-storage-local,
  phase-10-services-local.
```

## 2. Disposition of M-1 (orchestrator)

The missing outputs were captured read-only in `logs/020-supplementary-dependency-output.txt`
(SHA-256 `07b8790a9198caac8b12f73519a68c64f2d5ed283013faf53da559366e44cbf7`, 135 lines,
2026-11-14T08:15:58Z). Record 018 is not edited. Its §3 statements now rest on these lines:

| Record 018 statement | Evidence in `020-supplementary-dependency-output.txt` | Result |
|---|---|---|
| Every revision has `234cc8c` as an ancestor, including local `main` `f8dc8b4` | lines 3-5: `ancestor-of-234cc8c: yes`, 31 commits | supported |
| Diffstat pathspec | line 7 states the exact pathspec of the earlier diffstat | recorded |
| `JOBS.md` "+795 lines" | lines 9-10: numstat `783 12 modules/hadoop/JOBS.md` | **corrected**: +783 / −12 lines |
| v1 policies (`blocking-key-v1.md`, `candidate-features-v1.md`) unchanged at `2304221` | lines 9-11: no numstat line for either file | supported |
| Phase 5 resolution and matching code | `--name-status` section: `A …/domain/MatchDecisionV2.scala`, `MatchDecisionV3.scala`, `ResolutionIds.scala`, `ResolutionInvariants.scala`, `ResolutionModel.scala`, … | supported |
| Producer dirstats | `--dirstat` section for `2304221`, `49a5297`, `aae84ab`, `3fba7b0`, `46f0428`, `632801a` | captured |
| Phase 6 choices: unweighted coreness, distinct works, self-pairs dropped | lines 117-128: `CollabGraph.scala:961` "batch k-core peeling, unweighted, distinct neighbours"; `:1472` "self-pairs dropped, deduplicated"; `:1512` "coauthored %d distinct works"; `:72`, `:860` "no self-pair" | supported, as **code at `49a5297`**, not as an accepted shared contract; AS-1..AS-8 stay UNCONFIRMED |
| Three ER policies ACCEPTED at `2304221` | lines 130-135: each `*.status-accepted.txt` begins "Status \| **ACCEPTED.** Accepted by human acceptance record `docs/agent-runs/phase-05/phase-5a/acceptance-….md`" | supported as the policy files' own status text. The cited Phase 5 acceptance records were not opened |

## 3. Disposition of M-2 (orchestrator)

Corrected explanation for record 018 §2. The waiting loop's exit condition required that
`pgrep -f "ScholarChain-phase11-tests.*sbt|sbt.*-java-home"` match nothing. During the session,
sbt processes started with `-java-home` were running in other worktrees: Phase 7 on 2026-11-13
(record 011 §3), and Phase 6 integration and Phase 13 on 2026-11-14 (records 018 §2 and 019 §3). The
test-engineer's own gates also used `-java-home`. That is the observed and sufficient reason the
loop did not end. That the waiting shell matched its own command line is possible but unconfirmed,
because at inspection no process arguments contained the loop text. The disposition is unchanged:
the shell was obsolete, it was stopped with `TaskStop`, no `pkill` was used, and it affected no test.

## 4. Status

All review findings for slice P1 are closed: CR-1 F-1..F-8, CR-2 N-1..N-4, and CR-3 M-1 and M-2.
CO-1 and CO-2 remain contract observations; they are not defects.
