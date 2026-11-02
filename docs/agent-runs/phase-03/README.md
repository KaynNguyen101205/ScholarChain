# Phase 3 evidence index

**Phase 3 is accepted by the human for the reviewed candidate, on the scope and conditions in [`human-gate.md`](human-gate.md)** (read that file first; it records the exact scope, evidence, carried findings and conditions G1 and G2). Acceptance is not a commit: nothing is staged or committed and no `commit.txt` exists. The earlier stage gate `phase-3b/13-human-gate.md` covered the 3B offline scope only and is unchanged. Stages 3A to 3I are archived below; later sections record the one DBLP acquisition, the one API batch and the one ORCID lookup. All data routes remain BLOCKED. The final acceptance-review package (DRAFT, for a human decision) is in `phase-3-acceptance/` (start with `09-DRAFT-acceptance-note.md`). Documentation corrections after an external hash check are in `phase-3-acceptance/supplement-1/` (start with `02-correction-supplement.md`; current draft `04-DRAFT-acceptance-note-v2.md`); the original package files there are unchanged.

## Phase 3C: local DBLP acquisition contract (preparation only)

Evidence for the Phase 3C preparation stage. It authorized planning and contract edits
only: no acquisition, no network. No human acceptance record exists for 3C. Cursor advisory
metadata is human-supplied input and was not verified by Claude or any repository agent.

| File | What it is |
|---|---|
| `phase-3c/00-work-order.txt` | Exact Phase 3C human work order |
| `phase-3c/01-build-engineer-report.md` | `.gitignore` report |
| `phase-3c/02-dataset-engineer-report.md` | `datasets/**` report |
| `phase-3c/03-orchestrator-verification.txt` | Orchestrator-observed preflight, ignore check, suite run, refusal exit codes |
| `phase-3c/04-code-reviewer-report-01-approve.md` | Read-only review, verdict APPROVE, plus orchestrator disposition |

## Phase 3E closure: acquired facts recorded, execution authorization retired (offline)

The closure order recorded the completed acquisition in the manifest and retired the consumed execution
order (`CONSUMED`; `ISSUED` is the only execution-eligible state). The reviewer returned APPROVE for the
closure snapshot. No network was used, nothing was decompressed or sampled, the cache is kept, and no
human acceptance record exists. Phase 3 remains incomplete.

| File | What it is |
|---|---|
| `phase-3e-closure/00-work-order.txt` | Exact closure human order (its digest is cited by the live order's closure block) |
| `phase-3e-closure/01-pre-closure-execution-order.yaml` | Exact order bytes before closure, sha256 ca7305f2... (equals the pre-run snapshot digest) |
| `phase-3e-closure/02-preclosure-checks.txt` | Orchestrator pre-closure checks and preserved disclosures |
| `phase-3e-closure/03-dataset-engineer-report.md` | Owner report |
| `phase-3e-closure/04-code-reviewer-report-approve.md` | Official review of the closure snapshot, APPROVE, plus disposition |
| `phase-3e-closure/05-orchestrator-stage-record.txt` | Outcome, verification, disclosures, what was not done |
| `phase-3e-closure/raw/` | Raw hashes, final suite output, validator, planner and dry-run output, cache stats, order diff |

## Phase 3E supplement: scoped schema corrections, URL HEAD check and the ONE DBLP acquisition

The supplementary human order authorized scoped schema/readiness corrections, exactly two HEAD requests,
and the single downloader attempt only after genuine readiness and an official APPROVE. The reviewer
returned APPROVE, the attempt was made once and completed (run `dblp-run-f3c69bf9d717179dd8ab1cbe0b1b634f`).
The cache is local and git-ignored. No human acceptance record exists. Phase 3 remains incomplete.

| File | What it is |
|---|---|
| `phase-3e-supplement/00-work-order.txt` | Exact supplementary human order (its digest is cited by the manifest) |
| `phase-3e-supplement/01-supplied-external-research-addendum.md` | Supplied research attributed to ChatGPT (copyright excerpt, sidecar text) |
| `phase-3e-supplement/head-check/` | The two HEAD observations (commands, UTC times, exit codes, redacted headers) |
| `phase-3e-supplement/02-code-reviewer-report-approve.md` | Official review of the final configuration, APPROVE for the one attempt |
| `phase-3e-supplement/03-dataset-engineer-report.md` | Owner report for the patch |
| `phase-3e-supplement/raw/` | Raw hashes, suite output, validator, planner and dry-run output and exit files |
| `phase-3e-supplement/execution/` | The attempt: run.meta, stdout, stderr, result record, independent verification |
| `phase-3e-supplement/04-orchestrator-stage-record.txt` | Preflight, pre-run checks, outcome, observed facts, remaining work |

## Phase 3E: DBLP execution preparation (no acquisition performed)

The human work order authorized preparation and ONE bounded acquisition only if every gate cleared
and the code-reviewer approved. The route stayed BLOCKED (5 blockers), the reviewer verdict for
execution is REQUEST_CHANGES, and no network action was taken. The single attempt is unused. Supplied
external page research is attributed to ChatGPT; it is not a human read or a Claude read. No human
acceptance record exists for 3E.

| File | What it is |
|---|---|
| `phase-3e/00-work-order.txt` | Exact Phase 3E human work order. Its digest is cited by the execution order, so do not edit it |
| `phase-3e/01-supplied-external-research.md` | Supplied research, attributed to ChatGPT, plus the delegated decisions |
| `phase-3e/02-dataset-engineer-report.md` | Owner report: BLOCKED-ON human evidence decisions |
| `phase-3e/03-...04-prep-*-final-run.sha256` | File hashes before and after the owner's final run (identical) |
| `phase-3e/05-prep-suite.stderr.txt` | Raw suite output (355 OK) |
| `phase-3e/06-...10-*` | Raw validator, dry-run and planner output and stderr |
| `phase-3e/11-code-reviewer-report-request-changes-for-execution.md` | Reviewer: execution not permitted; preparation diff acceptable |
| `phase-3e/12-orchestrator-stage-record.txt` | Preflight, ignore and disk checks, outcome, remaining blockers |

## Phase 3D: bounded local DBLP downloader (offline only)

Downloader code exists but is not authorized: no network, no acquisition, no human acceptance
record. Authorized limits stay 0/0.

| File | What it is |
|---|---|
| `phase-3d/00-work-order.txt` | Exact Phase 3D human work order |
| `phase-3d/01-dataset-engineer-report.md` | Owner report, including observed test results and hashes |
| `phase-3d/02-code-reviewer-report-01-approve.md` | Read-only review, verdict APPROVE, plus orchestrator disposition |
| `phase-3d/03-orchestrator-inspection.txt` | Preflight, commit-requirement check, hash verification of the owner's evidence |
| `phase-3d/05-pre-final-run.sha256` | File hashes recorded before the owner's final full-suite run |
| `phase-3d/06-dataset-engineer-repair-report.md` | Targeted repair report: R1 body-read limits, R2 execution identity |
| `phase-3d/07-repair-pre-final-run.sha256`, `08-repair-post-final-run.sha256` | Raw file hashes before and after the repair's final full-suite run (identical) |
| `phase-3d/09-repair-final-suite.stdout.txt`, `10-repair-final-suite.stderr.txt` | Raw captured output of that run (stdout empty; stderr holds the unittest result) |
| `phase-3d/11-code-reviewer-repair-report-approve.md` | Read-only review of the repair, verdict APPROVE, plus orchestrator disposition |
| `phase-3d/12-orchestrator-repair-inspection.txt` | Verification of R1/R2 before delegation, hash check of the owner's evidence |

## Phase 3A: read-only assessment

| File | What it is |
|---|---|
| `phase-3a/00-work-order.txt` | Exact Phase 3A human work order |
| `phase-3a/01-dataset-engineer-work-order.txt` | Exact delegated work order |
| `phase-3a/02-domain-engineer-work-order.txt` | Exact delegated work order |
| `phase-3a/03-dataset-engineer-report.md` | Original subagent report |
| `phase-3a/04-domain-engineer-report.md` | Original subagent report |
| `phase-3a/05-orchestrator-report.md` | Original consolidated Phase 3A report |
| `phase-3a/06-addendum-work-order.txt` | Exact addendum human work order |
| `phase-3a/07-addendum.md` | Addendum, including Appendix A and Appendix B |

## Phase 3B: offline manifest and acquisition contract

| File | What it is |
|---|---|
| `phase-3b/00-work-order.txt` | Exact Phase 3B human work order |
| `phase-3b/01-dataset-engineer-report.md` | Original subagent report |
| `phase-3b/verification/` | Pre-repair output from the orchestrator's independent rerun. `01` to `09` hold stdout, stderr, and exit statuses. `10` shows a label instead of its exact command, and `11` has no exit statuses and a filtered status (review finding L7). Kept as captured |
| `phase-3b/02-code-reviewer-report-01-request-changes.md` | First review, verdict REQUEST_CHANGES |
| `phase-3b/03-review-replay-before-repair.txt` | Orchestrator replay of H1, H2, H3, and L1 inputs on the pre-repair scripts, summarized by the replay script, not raw script output |
| `phase-3b/04-dataset-engineer-repair-01-report.md` | Repair report. It lists corrections to `01-dataset-engineer-report.md`, which stays as issued |
| `phase-3b/06-code-reviewer-report-02-request-changes.md` | Second review, verdict REQUEST_CHANGES, findings N1 to N10 |
| `phase-3b/07-dataset-engineer-repair-02-report.md` | Second repair report. It lists corrections to the Repair 01 report, which stays as issued |
| `phase-3b/09-code-reviewer-report-03-request-changes.md` | Third review, verdict REQUEST_CHANGES, findings R1 and R2 |
| `phase-3b/10-dataset-engineer-repair-03-report.md` | Third repair report. It lists corrections to the Repair 02 report, which stays as issued |
| `phase-3b/verification-repair-03/` | Final rerun after Repair 03. `13-replay.txt` repeats the 17 manifest inputs through the real scripts |
| `phase-3b/11-repair-03-diff.txt` | `diff -u` of the manifest, validator, and schema notes against the orchestrator's pre-repair snapshot. The test file was not snapshotted, so its change is not in this diff |
| `phase-3b/12-code-reviewer-report-04-approve.md` | Fourth review, limited to Repair 03, verdict APPROVE with three stated conditions. It covers the 3B offline manifest and acquisition contract only, not Phase 3, acquisition, or staging |
| `phase-3b/13-human-gate.md` | Human acceptance of the 3B offline manifest and acquisition-contract scope only |
| `phase-3b/verification-repair-02/` | Rerun after Repair 02, in the same form as `verification-repair-01/`. `phase-3b/08-review-replay-after-repair-02.txt` is the out-of-process replay of manifest inputs. Fixture inputs were not replayed out of process, because the scripts read fixtures from disk |
| `phase-3b/verification-repair-01/` | Post-repair rerun with the exact command, output, and exit status in each file, which closes L7 for this capture. `phase-3b/05-review-replay-after-repair.txt` is the replay on the repaired scripts, also summarized by its script |

## Supersession

The reports are preserved as issued. Nothing in them was edited.

- `07-addendum.md` section 1 (C1 to C13) supersedes the listed statements in
  `03-dataset-engineer-report.md`, `04-domain-engineer-report.md`, and
  `05-orchestrator-report.md`.
- Appendix A of the addendum reproduces the `domain-engineer` report. Its proposals are
  superseded where section 1 says so: the git statement (C12), the 2^53 bound (C5), the
  run ID (C6), the encoder spike (C7), the "safe to adopt" list (C8), and the config gap
  (C9).
- Proposals in any report are not accepted contracts. The human approved DBLP, OpenAlex,
  Crossref, and ORCID as the candidate manifest scope only. Addendum decisions 2 and 3
  remain pending.

## Provenance of these files

- The work orders, reports, and addendum were extracted by script from the session
  transcripts. They are not retyped.
- A subagent report arrives indented inside a hand-back frame. The frame was removed and
  the indentation was dedented, with no other change. A trailing newline was added to
  each extracted file.
- `/copy` output of the addendum differs from `07-addendum.md` in table padding only, so
  the transcript text is treated as canonical. Line counts match at 861.

## Unavailable evidence

- Full subagent tool transcripts are not archived here. These files hold their work
  orders and final reports only.
- No raw capture of Phase 3A `curl` output exists. Source observations in 3A are recorded
  only as those reports state them.
- The `dataset-engineer` mutation checks in 3B were not stored as repository artifacts, so
  they cannot be replayed from the repository. They are known only from its reports.
- The Phase 3A DBLP route evidence rests on 2009 manuals, plus a search snippet of a page
  that could not be opened. Anubis gated the live pages.

## Writes outside the repository, retained and disclosed

- Addendum: two auto-saved DBLP documentation PDFs under the session `tool-results`
  directory, plus `pdfx.py`, `pdfx-req.txt`, and `pdfx-xml.txt` in the session scratchpad.
- Phase 3B archiving and replay: `scan.py`, `arch.py`, `arch2.py`, `arch3.py`,
  `replay.py`, and `replay2.py` in the session scratchpad. The replays wrote and removed
  a temporary mutated manifest there.
- Phase 3B Repair 03: `replay3.py`, `extra.py`, and `pre-r3/` (a three-file snapshot) in the session scratchpad.
- Phase 3B implementation: tool-managed background output under the session `tasks`
  directory, as disclosed in `01-dataset-engineer-report.md` and
  `04-dataset-engineer-repair-01-report.md`.

## Cleanup

`datasets/.repair-baseline/` was a temporary directory left by Repair 01, with 76 files.
The guard blocked its recursive deletion and reserves that for a human.

**Human-provided evidence:** the human reports moving it to
`/tmp/ScholarChain-phase3b-baseline.eribs1/.repair-baseline`, with the absence check
passing and `git status` no longer listing it. No agent performed this move, and no agent
accessed the retained directory. See `phase-3b/13-human-gate.md`.

Its `replay.py` used `shutil.rmtree` on its own throwaway copies, as disclosed in
`phase-3b/04-dataset-engineer-repair-01-report.md`. That script must not be rerun.

It held the only pre-repair copy of three files, because nothing is committed. Those
copies are preserved in `phase-3b/pre-repair-01-baseline/` with `SHA256SUMS`, stored with
a `.txt` suffix so that they cannot run or be mistaken for live files.

## Phase 3F: shared domain contracts, stable IDs, wire formats, configuration

Archive: `phase-3f-domain/`. Start with `14-orchestrator-stage-record.md`; the human order is
`00-work-order.txt` (sha256 da517c1a549e4273a5db4aa1ac1ec86fa4ea42569c5a0d4764ec64affa189a75, not to be edited).
Final gate: `11-final-sbt-check.out.txt` (EXIT=0), snapshot `10-final-snapshot-pre-check.sha256`. Reviewer verdict APPROVE
with 11 non-blocking findings: `13-code-reviewer-report-approve.md`. Agent reports are model output, not human acceptance.
The 484-test dataset-suite result is agent-reported and not orchestrator-observed. Phase 3 is not declared complete.

### Phase 3F stabilization follow-up (2026-11-01/02)

Archive: `phase-3f-domain/followup/`. Human order `phase-3f-domain/15-followup-work-order.txt` (sha256 7d8656453b11aa6081eed4c6f79fd562de2a5029cd5d6c116a2a364240e81fce).
Start with `followup/25-orchestrator-followup-stage-record.md`; the disposition of all 11 original findings is `followup/22-finding-disposition-table.md`.
Gate: `followup/20-followup-final-sbt-check.out.txt` (EXIT=0), snapshot `followup/19-snapshot-before-final-gate.sha256`; reviewer: `followup/24-code-reviewer-report-followup.md`
(APPROVE, 6 non-blocking findings). The original APPROVE and original gate evidence are unchanged. Not Phase 3 acceptance; no human acceptance exists.

### Phase 3F OpenAlex sentinel correction

Archive `phase-3f-domain/followup2/` (start with `06-orchestrator-stage-record.md`); gate `04-final-sbt-check.out.txt` (EXIT=0); reviewer APPROVE `05-code-reviewer-report-approve.md`. Not Phase 3 acceptance.

## Phase 3G sampling (2026-11-02)

Archive `phase-3g-sampling/` (start with `06-orchestrator-stage-record.md`). One bounded execution consumed; zero eligible records in the prefix; no real sample produced. Not Phase 3 acceptance.

### Phase 3G attempt 2 (revised bounded sampling, 2026-11-02)

Archive `phase-3g-attempt2/` (start with `10-orchestrator-stage-record.md`). Policy v2, one execution: UNDERFILLED, 100 inproceedings selected, 10-record real subset exported and registered; final dataset suite 642 OK (`08-final-suite.*`; failed run 1 preserved as `07a-`); reviewer APPROVE (`09-`). Bounded prefix sample, not representative. Not Phase 3 acceptance; no human acceptance exists.

### Phase 3G narrow hardening (2026-11-02)

Archive `phase-3g-hardening/` (start with `06-orchestrator-stage-record.md`). Duplicate-artifact-id rejection and production-path unregistered-file regression added; final dataset suite 646 OK (`04-final-suite.*`); reviewer APPROVE (`05-`). Not Phase 3 acceptance; no human acceptance exists.

### Phase 3H enrichment pilot (2026-11-02)

Archive `phase-3h-enrichment/` (start with `13-orchestrator-stage-record.md`). One bounded LIVE_API batch (OpenAlex 5/5, Crossref 1/5 then HTTP 429, ORCID BLOCKED), minimized samples registered, final dataset suite 820 OK (`11-final-suite.*`), reviewer APPROVE (`12-`). Not Phase 3 acceptance; no human acceptance exists.

### Phase 3I closure and ORCID CSV lookup (2026-11-02)

Archive `phase-3i-closure/` (start with `15-orchestrator-stage-record.md`). Scoped data decision, closure fixes, ONE ORCID CSV lookup (OK_RECORDED) and a three-field sample registered; final dataset suite 941 OK (`12-final-suite.*`); reviewer APPROVE (`14-`; the interim `13-` was an incomplete first pass, not an approval). Not Phase 3 acceptance; no human acceptance exists.
