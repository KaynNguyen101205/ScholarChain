# Record 018: cleanup checkpoint, background-shell disposition, and dated dependency refresh

Author: orchestrator, 2026-11-14 (inspection at 2026-11-14T07:42:03Z, local UTC-6). Order: human
"P11-P1 — FINAL LOCAL CLEANUP BEFORE HUMAN ACCEPTANCE" (this session). From this order on, session
communication is in English. Records 000-017 are not edited; this record appends dated observations
and states which earlier observations it supersedes. Human acceptance is not recorded here.

## 1. Checkpoint (observed before any change)

| Item | Observed |
|---|---|
| Root | `/home/namkhanh/ScholarChain-phase11-tests` |
| Branch | `phase-11-adversarial-local` |
| HEAD | `234cc8ccafaa29a6a35791bcc91c0465b687d8df` |
| Index | empty |
| Working tree outside records | ` M` `HadoopTestWiringSpec.scala`; `??` the six P11 files (record 014 §1 hashes) |
| Records area | 43 untracked paths under `docs/agent-runs/phase-11/p11-p1/` |

## 2. Background polling shell

- Task `bfh5qt2i6`, started 2026-11-13 about 20:40 -0600 by the orchestrator, with the command
  `until [ -f tests/target/p11-p1/test-engineer-report.md ] && ! pgrep -f "ScholarChain-phase11-tests.*sbt|sbt.*-java-home" >/dev/null; do sleep 15; done; …`.
- State at inspection: still registered as running; its output file was empty (0 bytes since
  20:40). `ps -ww` showed no process whose arguments contain `test-engineer-report.md`.
- Why it never ended: the `pgrep -f` pattern `sbt.*-java-home` also matches the text of the waiting
  shell's own command line, and any sbt run with `-java-home` in any worktree. Its exit condition
  therefore could not become true. It was obsolete from the moment record 010's report arrived.
- Action: stopped with the session task-control tool (`TaskStop bfh5qt2i6` → "Successfully
  stopped"). No `pkill` was used. No sbt process was signalled.
- It did not run, gate or alter any test. Its non-termination says nothing about test outcomes: those
  come from the logs in records 011 and 014.
- Process check at the same time: one real sbt process was running, with cwd
  `/home/namkhanh/ScholarChain-phase06-integration` (another session's work; untouched). A second
  hit with cwd in this worktree was the inspecting shell itself matching its own pattern; it had
  exited by the next check.

## 3. Dependency refresh (local refs and commit objects only; no fetch, switch, merge or copy)

Commands: `git worktree list --porcelain`, `git for-each-ref refs/heads refs/remotes`,
`git reflog show origin/main`, `git rev-list --parents`, `git merge-base --is-ancestor`,
`git diff --stat/--dirstat/--name-status 234cc8c <rev>`, `git log -1`, `git grep <rev>`, and
`git show <rev>:<path>` for one Phase 6 acceptance record. No Phase 5 evaluation record, label,
candidate ID or review form was opened.

Every revision below has `234cc8c` as an ancestor.

| Producer | Ref (full SHA) | Parent(s) | What it publishes, from the commit text and paths | Acceptance evidence seen | Kind for P11 |
|---|---|---|---|---|---|
| Phase 5 (D-P5) | `publication/phase5-sanitized` and `origin/main` = `230422145a660b03444128554724a0e8b9c8239e` (`origin/main` updated by push at 2026-11-13 23:01:33 -0600, from `234cc8c`); local `main` = `f8dc8b4cda26bdba4980e14c9e7bae982a1ba704` | `a7704c4e5d19df3fb52da5d06d8819d6b94c09c3` | 38 commits after `234cc8c`. Resolution and matching code in `modules/core` (`Resolution*`, `MatchDecisionV2/V3`, `matching/*`). Policies `researcher-resolution-v1.md`, `match-scoring-v1.md`, `blocking-key-v2.md`, `candidate-features-v2/v3.md`, and others. `modules/hadoop/JOBS.md` +795 lines. Changes to `BlockingPolicy.scala`, `BlockingText.scala`, `CandidateFeatures.scala`, `TextNormalization.scala` | `acceptance-templates/` marks `er-evaluation-v1`, `llm-adjudication-v1` and `match-scoring-v1` as ACCEPTED. No acceptance marker was found for `researcher-resolution-v1`. Whether Phase 5 as a whole is accepted was not established, and a push is not taken as acceptance | Published artifact on another ref, absent from the P11 baseline. The resolution contract needed by A15, B10 aggregation and D05 is not shown accepted |
| Phase 6 (D-P6) | `phase-06-local-prep` = `49a5297f29abff9141c274c8c4ea14fe6b08b320` | `234cc8c` | `scholarchain.spark.collab` in `sparkAnalytics` (Scala 2.12/core212): canonical authorship, window-scoped edges, P/C/T/A/M/W, components, paths, coreness ("batch k-core peeling, unweighted"), label-propagation communities, bridge metrics. **`build.sbt` adds `tests/adversarial/spark` as `sparkAnalytics` Test roots** (`build.sbt:194,196` at that commit) | Record 41 at that commit: owner accepted SP-7 as LOCAL PRODUCER WORK ONLY. Phase 6 as a whole, shared contracts and real integration are not accepted. Manifest `collab-graph-run-manifest-v1` is a draft; G1-G6 and F1-F7 are open | Published artifact on another branch, absent from the P11 baseline. Spark test wiring exists there but not here |
| Phase 6 integration | `phase-06-integration-local` = `4519e2103c04c09c2bab0478020fadfc0e095679` | `2304221`, `49a5297` | Merge "for local co-compilation" | None in the commit message | Integration candidate on another branch; not a ratified snapshot |
| Phase 7 (D-P7) | `phase-07-storage-local` = `aae84ab8ee287823b47f199c5adfccd0c8598e26` | `47c79145031883a05dde1c192923395282ed194c` | Storage, plus "local pre-write collision checks" (4 commits after `234cc8c`) | Not established from the inspected commit text | Published on another branch, absent from the baseline |
| Phase 8 (D-P8) | `phase-08-embedding-local` = `3fba7b012be5c8cd7f4ec4578511fa4d8d397a36` | `eed8da8ec816e5393cdbf1f3a089a803eecc8c29` | Unchanged since record 004 | Unchanged since record 004 | Published on another branch, absent from the baseline |
| Phase 9 (D-P9) | `phase-09-rag-local` = `46f0428f3a94d16a22fbbd1c514ae70c2610c034` | `234cc8c` | `modules/rag/.../runtime/ClaimVerifier.scala`, `RuntimePipeline.scala`; `tests/adversarial/rag-runtime` Test roots | Unchanged since record 004 (local preparation only) | Published on another branch. **The claim verifier exists there but has not been exercised by the P11 negative claim CL-2**: it is absent from this baseline |
| Phase 10 (D-P10) | `phase-10-services-local` = `632801a496f85dbc75b46c9ab3a3a53ffc7627e4` (committed 2026-11-13 23:40:53 -0600) | `46f0428` | "local three-unit REST slice over P9 fixture runtime (P10-L1)", services Test roots, records 000-027 | Commit text says "Accepted by the owner as LOCAL PREPARATION ONLY (record 028, outside this commit)". Record 028 was not read | Published on another branch, absent from the baseline |

### Corrections to earlier observations (earlier records are not edited)

| Earlier statement | Where | Correction (as of 2026-11-14T07:42Z) |
|---|---|---|
| D-P10 "implementation not started; nothing committed" | 004 | A commit exists: `632801a496f85dbc75b46c9ab3a3a53ffc7627e4`, parent `46f0428`. |
| D-P10 "nothing committed after `46f0428`" | 016 §2 erratum | Superseded: `632801a` is committed after `46f0428`. That erratum was written from `git worktree list` output taken at the start of the previous session, before the commit at 23:40:53 -0600. |
| D-P6 "UNCOMMITTED … no commit exists" | 004, 015 §4 | Committed: `49a5297` (local producer work only; Phase 6 open). |
| D-P7 at `47c7914` | 004, 015 §4 | Branch now at `aae84ab` (parent `47c7914`). |
| `origin/main` = `234cc8c` | 001 §1 | `origin/main` = `2304221` since a push at 2026-11-13 23:01:33 -0600. The P11 baseline stays `234cc8c`; it is an ancestor. |
| D-WIRE-SPARK "not present" | 004, 015 §4 | Still not present at `234cc8c`. A `tests/adversarial/spark` root wired to `sparkAnalytics` exists at `49a5297` and is not merged here. |
| Phase 5 HEAD `230422145a66…` "not accepted" | 015 §4 | Unchanged as to Phase 5 as a whole. Three ER policies carry ACCEPTED markers at `2304221`; the resolution policy does not. |

### Consequences for the P11 tests

- **Validity is scoped to `234cc8c`.** `2304221` (now `origin/main`) changes `BlockingPolicy`,
  `BlockingText`, `CandidateFeatures` and `TextNormalization`, which P11-A04 and P11-A10 call, and
  rewrites much of `JOBS.md`, which the P11 specs cite by line. The v1 policy files the tests cite
  (`blocking-key-v1.md`, `candidate-features-v1.md`) are unchanged there. On any rebase or
  integration, rerun the P11 suites and recheck every `JOBS.md` line citation; expected values are
  rederived from accepted text, never fitted to output.
- AS-1..AS-8 remain UNCONFIRMED. The Phase 6 code makes concrete choices for several of them (for
  example unweighted coreness, distinct works, self-pairs dropped), but no accepted shared contract
  states them (record 41 excludes shared contracts).
- No rerun command changes from NOT YET AVAILABLE. Each interface above exists only on a branch
  that this checkout does not contain and is not authorized to integrate.
