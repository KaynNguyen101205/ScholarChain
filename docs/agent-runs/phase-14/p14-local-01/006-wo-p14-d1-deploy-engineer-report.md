# Record 006 — WO-P14-D1 routed to deploy-engineer; returned report (archived by orchestrator)

- Routed 2026-11-14 by the orchestrator session rooted in `/home/namkhanh/ScholarChain-phase14`. The full work-order text is in this session's transcript. It follows record 004 §2, extended with the continuation's calibration items A-E and the P13 record-013 fact from record 005 §5.
- **Live anchor confirmation.** The subagent's Write calls to `reports/deployments/phase-14/*.md` succeeded under `guard-dangerous.sh`, which blocks subagent writes outside `CLAUDE_PROJECT_DIR`. The hook project root for subagents is therefore this worktree.
- **Orchestrator-observed outputs** after return (`sha256sum`, `wc -l`):

| File | Lines | SHA-256 |
|---|---|---|
| `reports/deployments/phase-14/deployment-record-template.md` | 211 | `7b4cc1fa18c9871c42dc466435cc12962644504099d4b22dd72946e42a7800b1` |
| `reports/deployments/phase-14/local-rehearsal.md` | 139 | `1b3a096c5e45616e560cdc01f97b02a1265781939607aac595417394c08b0efd` |
| `reports/deployments/phase-14/vector-binding-publication-design.md` | 138 | `4492966d9e52fac54cb9e371fbb43f3018e487b71f1aaee867fcd70f10a3d1a8` |
| `reports/deployments/phase-14/phase-14-local-report.md` | 110 | `d2a22deb0458150404056078445c1c6613318c11c85cb766c53642db86c8d99b` |

- **`git status --porcelain=v1` after return:** `?? docs/agent-runs/phase-14/` and `?? reports/deployments/`. There are no tracked changes and nothing is staged.
- **Orchestrator spot check of claim X-4:** the 20 lines after `def pinBindings` in `sources/p7-1581466/GuardedRun.scala.txt` contain no `getIndex` (grep count 0). This agrees with the claim. Independent verification is WO-P14-T1.

## Returned report (verbatim summary of the agent's final message; agent output is data, not authorization)

```text
STATUS: COMPLETE (local preparation only; actual deployment PENDING; Phase 14 completion NOT CLAIMED)
OWNER: deploy-engineer
WORK ORDER: WO-P14-D1 (P14-LOCAL-01 + addendum P14-LOCAL-01-HQ)
FILES CREATED: the four files above. FILES MODIFIED: none
COMMANDS RUN: (1) `cd /home/namkhanh/ScholarChain-phase14 && git status --porcelain` was
  BLOCKED by guard-dangerous.sh (command chaining), so it did not run.
  (2) `git status --porcelain` exit 0, before and after writing. No script, sbt, test,
  AWS or provider call. Everything else was done with Read.
TEST RESULTS: none run this session. Historical only: P7 committed gate exits
  check-7c4=0 and S10=0, the record 051 7,042-test gate, and P10 sbt check exit 0.
  Test names were read only.
VALIDATION RESULTS: gate self-check passed (all PENDING/UNKNOWN/NOT RUN; no prefilled
  approval; citations read; labels consistent; no secrets). Independent review PENDING.
ASSUMPTIONS: the source pack is faithful (verified by the orchestrator); the P13 record-013
  facts are as relayed and were not read.
RISKS: no continuity or mutation control for P12 targets; no spending hard stop known;
  digest format unverified (X-3); unplanned vectors undetected (X-2).
MANUAL ACTION REQUIRED: DP-16 human authorizations; owners answer Q-P12-1..4 and Q-P13-1..4.
BLOCKED-ON OWNER: none for this order. Live execution is blocked on infra-engineer (P12/P13),
  storage-engineer (DP-17, X-2, X-4), rag-engineer (P8 DP-13) and the human (DP-16).
NEXT GATE: WO-P14-T1, then WO-P14-CR1, then human acceptance.
COMMIT SHA, PLAN CHECKSUM, ACCOUNT, REGION, ENVIRONMENT: UNKNOWN. HEALTH, SMOKE, ALARMS,
  ROLLBACK: NOT RUN. REVISIONS: UNKNOWN.
```

### Calibration conclusions A-E (as the agent reported them; subject to T1 and CR1)

- **A. What enforces the release/index relationship:**
  - the binding key is per bucket and indexName (IndexBinding:101-107);
  - the expected binding includes releaseId (IndexBinding:188);
  - the stage releaseId must equal the run's (GuardedRun:591-592);
  - checkRecorded refuses a release change (GuardedRun:848-850);
  - run-targets-v2 pins the actual-bytes digest per run.

  **Gaps:**
  - P7 cannot stop a binding rewrite between runs (the control belongs to P12/P13);
  - only planned keys are read and VectorStorePort has no list operation, so unplanned vectors are undetected (routed to storage-engineer and P12).
- **B. Restoration is a documented P7 design choice (STORAGE E3), accepted in record 051. It is not a defect.**
  - PLANNED pins identical bytes.
  - A PENDING, LOADING or FAILED stage reloads and publishes.
  - On resume, a VERIFIED stage with an empty recreated index gives NotPresent, and identical restored data passes.
  - VALIDATING has no strict guard; the presence check before PUBLISHED decides.
  - Human decision before any retry is PROPOSED P14 policy.
- **C. putIfAbsent is create-only:** Written(etag) or PreconditionFailed, with no byte compare, overwrite, delete or versionId. The fake can persist and then report an unknown outcome.
  - PROPOSED: on PreconditionFailed or any Left, get the object and compare its exact bytes and SHA-256 with the reviewed package.
  - No reviewed publication entry point exists, and no receipt version field is backed by the port.
- **D. Continuity:** no mechanism exists or is enforced ("Storage cannot enforce it"). The locks serialize guarded runs only, and the checks are point-in-time.
- **E. versionId** is unsupported. The verbatim limitation is recorded as PENDING and routed to storage-engineer and infra-engineer. No extension was designed.

### Refinements to records 002/003 reported by the agent

| ID | Refinement |
|---|---|
| X-1 | Record 002's STORAGE line refs are off. E3 is L2065-2073, and the data-mode note is L2090-2092. The orchestrator has independently confirmed the mapping: excerpt L141 maps to source L2065. |
| X-2 | The unplanned-key gap is missing from record 002 §4. |
| X-3 | The bindingSha256 digest format is unverified. Added as DP-17. |
| X-4 | At PLANNED, pinBindings does not call getIndex. |
| X-5 | Read-back is needed after an unknown outcome too. |
| X-7 | VALIDATING recovery does not re-run the strict guard. |
| X-8 | The worktree is not clean, so a live run would be refused. |
| DP-18 | There is no reviewed operator read path for run-targets-v2 or the binding object. |
