# Phase 14 local rehearsal — TABLETOP

**Evidence type: TABLETOP, document-based only.**
- Script execution: NOT RUN.
- Actual API execution: NOT RUN.
- AWS and provider calls: none. External spend: USD 0.

This rehearsal does not validate real timeouts, scripts, services, IAM or AWS behavior. A simulated timeout is not an observed timeout. A fixture rollback is not a live rollback.

## Status block

| State | Value |
|---|---|
| Preparation status | LOCAL PREPARATION by `deploy-engineer` under WO-P14-D1; repaired under WO-P14-D1R1 and WO-P14-D1R2; clarified under WO-P14-D2 |
| Rehearsal status / evidence type | TABLETOP. Script execution NOT RUN. API execution NOT RUN |
| Independent review status | WO-P14-T1 and WO-P14-CR1 reviewed the D1 version. WO-P14-T1R1 and WO-P14-CR2 (REQUEST_CHANGES) reviewed the D1R1 version (record 010). WO-P14-CR3 (APPROVE) and WO-P14-T1R2 reviewed the D1R2 version (record 012). Review of the WO-P14-D2 version: PENDING |
| Human acceptance status | PENDING |
| Actual deployment status | **PENDING** |
| Phase 14 completion | NOT CLAIMED |

- Owner: `deploy-engineer`. Work orders: WO-P14-D1 (P14-LOCAL-01 §5); repairs WO-P14-D1R1 and WO-P14-D1R2; clarification WO-P14-D2.
- Worktree: `/home/namkhanh/ScholarChain-phase14`, branch `phase14/deployment-local`, HEAD `234cc8ccafaa29a6a35791bcc91c0465b687d8df`.
- Citations: `sources/...` is relative to `docs/agent-runs/phase-14/p14-local-01/`.
  - `sources/p10-632801a/*` is at `632801a496f85dbc75b46c9ab3a3a53ffc7627e4`.
  - `sources/p7-1581466/*` is at `1581466181be4eac23bd164497bdb3dd8c1800d6`.
- Synthetic identifiers in this file carry the prefix `FIXTURE-`. Identifiers quoted from the P10 fixtures are quoted as they appear, and those fixtures are themselves labeled `SYNTHETIC_FIXTURE` (`sources/p10-632801a/query-response-sync.json:5-6`).
- The vector binding design comparison is a separate deliverable (`vector-binding-publication-design.md`), and so is the P7 `5a410da` delta note (`p7-binding-tool-delta.md`). Neither is rehearsal evidence.
- Command labels: D1-n and C1-C18 below are commands. They are distinct from the design requirements R1-R13 in `vector-binding-publication-design.md` §5. Commands C1-C5 were labeled R1-R5 before WO-P14-D1R2.

## Why TABLETOP

- `scripts/` holds only `scripts/.gitkeep` at this baseline (C11; record 001 §4).
- The P13 candidate scripts, **as last observed (P14 record 005 §5; not re-observed under WO-P14-D2, present status PENDING)**, were uncommitted and unreviewed in another worktree:
  - P13 record 013 reported STATUS COMPLETE from `infra-engineer`, with "NEXT GATE: code-reviewer, then human acceptance".
  - No P13-CR2 verdict and no human acceptance existed at that observation (orchestrator-observed fact in WO-P14-D1).
- No reviewed, approved local-only execution mode exists, as last observed (record 003 DP-06).
- Under P14-LOCAL-01 §5, the rehearsal is therefore document-based. No script was run, read as approved, or mocked.

## (i) Commands actually executed, with exit status as reported

In the D1R1, D1R2 and D2 sessions the tool displayed an exit code only on failure. In the D2 session this was observed directly: C13 displayed `Exit code 128`, and the successful commands displayed none. For the D1 session, how exit codes were displayed is **not attested** (T1R2 L-2). In the column "Exit (as reported; 0 = no failure reported)", "0" therefore means that no failure was reported, not that an exit code was displayed.

**WO-P14-D1 session** (as recorded at the time in this file):

| # | Command | Exit (as reported; 0 = no failure reported) | Output |
|---|---|---|---|
| D1-1 | `cd /home/namkhanh/ScholarChain-phase14 && git status --porcelain` | n/a, blocked by `guard-dangerous.sh` before execution | Rejected as a chained command. Not executed |
| D1-2 | `git status --porcelain`, from `docs/agent-runs/phase-14/p14-local-01/sources/p7-1581466` in this worktree | 0 (D1 session; display not attested) | `?? docs/agent-runs/phase-14/` |
| D1-3 | A second `git status --porcelain` after writing, reported in the D1 hand-off with output `?? docs/agent-runs/phase-14/` and `?? reports/deployments/` | The D1 hand-off reported exit 0 (as relayed by WO-P14-D1R2 and record 010 §1, T1R1 O-1 note). **Not attested:** no repair session has a transcript of the D1 session, and the D1 version of this file and of `phase-14-local-report.md` recorded only D1-1 and D1-2. It is listed here only because the D1 hand-off reports it | Not attested |

**WO-P14-D1R1 repair session.** The session working directory was `/home/namkhanh/ScholarChain-phase14/reports/deployments/phase-14`.

| # | Command | Exit (as reported; 0 = no failure reported) | Output (verbatim) |
|---|---|---|---|
| C1 | `git ls-files --others --exclude-standard` | 0 | `deployment-record-template.md`, `local-rehearsal.md`, `phase-14-local-report.md`, `vector-binding-publication-design.md` (one per line) |
| C2 | `git ls-files --others --exclude-standard docs/agent-runs/phase-14` | 0 | `warning: could not open directory 'reports/deployments/phase-14/docs/agent-runs/': No such file or directory` (the pathspec resolved against the session directory; no file listed) |
| C3 | `git status --porcelain` (before any repair write) | 0 | `?? docs/agent-runs/phase-14/` and `?? reports/deployments/` (two lines) |
| C4 | `git rev-parse --verify HEAD` | 0 | `234cc8ccafaa29a6a35791bcc91c0465b687d8df` |
| C5 | `git status --porcelain` (after all four files were rewritten in that session) | 0 | `?? docs/agent-runs/phase-14/` and `?? reports/deployments/` (two lines) |

**WO-P14-D1R2 repair session.** The session working directory was `/home/namkhanh/ScholarChain-phase14/docs/agent-runs/phase-14/p14-local-01/sources/p7-1581466`. For the two blocked commands, the guard printed the same reason: "deploy-engineer may run one plain command at a time: approved scripts (deploy|smoke-test|rollback|run-bounded-pipeline|archive-evidence) or the read-only git forms in docs/agents.md, with no shell metacharacters". Which form rule each one broke is not stated by the guard; per `docs/agents.md` "Operator command forms", C6 places an option before the Git subcommand and C8 uses an operand that starts with `/` (this attribution is reasoning, not guard output).

| # | Command | Exit (as reported; 0 = no failure reported) | Output (verbatim or as stated) |
|---|---|---|---|
| C6 | `git -C /home/namkhanh/ScholarChain-phase14 status --porcelain` | n/a, blocked by `guard-dangerous.sh` before execution | Guard message quoted above. Not executed |
| C7 | `git status --porcelain` (before any repair write) | 0 | `?? docs/agent-runs/phase-14/` and `?? reports/deployments/` (two lines) |
| C8 | `git ls-files --others --exclude-standard /home/namkhanh/ScholarChain-phase14/reports/deployments` | n/a, blocked by `guard-dangerous.sh` before execution | Guard message quoted above. Not executed |
| C9 | `git rev-parse --verify HEAD` | 0 | `234cc8ccafaa29a6a35791bcc91c0465b687d8df` |
| C10 | `git status --porcelain` (after the template, design and report were rewritten; before this file was rewritten) | 0 | `?? docs/agent-runs/phase-14/` and `?? reports/deployments/` (two lines) |

**WO-P14-D2 session.** The session working directory was not printed by any command. `git ls-files scripts` printed the path `scripts/.gitkeep`, which is relative to the working directory, so the directory is inferred to be the worktree root `/home/namkhanh/ScholarChain-phase14` (reasoning, not command output).

| # | Command | Exit (as reported; 0 = no failure reported) | Output (verbatim or as stated) |
|---|---|---|---|
| C11 | `git ls-files scripts` | 0 | `scripts/.gitkeep` (one line) |
| C12 | `git show --name-only --oneline 3fba7b012be5c8cd7f4ec4578511fa4d8d397a36` | 0 | First line `3fba7b0 feat(embedding): add verified local metadata reconciliation and failure isolation`, then the changed paths: records and gate evidence under `docs/agent-runs/phase-08/p8-l2/`; `modules/storage/EMBEDDING-LOCAL.md`; `modules/storage/src/main/scala/scholarchain/storage/embedding/{EmbeddingIngestion,EmbeddingProvider,LocalGenerationStore,LocalVectorQuery,ManifestQueue,MetadataRecords}.scala`; storage embedding tests; and `tests/adversarial/embedding/**`. No `modules/rag` path is listed (summarized; long output) |
| C13 | `git log --oneline --name-only 3fba7b012be5c8cd7f4ec4578511fa4d8d397a36 modules/rag/src/main/scala/scholarchain/rag/embedding` | 128 (displayed) | `fatal: ambiguous argument 'modules/rag/src/main/scala/scholarchain/rag/embedding': unknown revision or path not in the working tree.` followed by Git's hint to use `--`. `--` is not in the operator forms, so the `modules/rag` paths at `3fba7b0` were not re-observed |
| C14 | `git status --porcelain` (before any write in this session) | 0 | `?? docs/agent-runs/phase-14/` and `?? reports/deployments/` (two lines) |
| C15 | `git rev-parse --verify HEAD` | 0 | `234cc8ccafaa29a6a35791bcc91c0465b687d8df` |
| C16 | `git log --oneline -2 5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131` | 0 | `5a410da phase-07 storage-engineer: add binding render and verify tool` and `1581466 phase-07 storage-engineer: require provisioned release targets` |
| C17 | `git diff --name-only 1581466181be4eac23bd164497bdb3dd8c1800d6 5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131` | 0 | 39 paths: 34 under `docs/agent-runs/phase-07/phase-7c/` (records 052-061 and gate files), `modules/storage/STORAGE.md`, `modules/storage/src/main/scala/scholarchain/storage/vectors/IndexBinding.scala`, `.../vectors/IndexBindingTool.scala`, `modules/storage/src/test/scala/scholarchain/storage/vectors/IndexBindingToolSpec.scala`, and `tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/IndexBindingToolAdversarialSpec.scala`. No `LoadLocks.scala`, `GuardedRun.scala`, `PreWriteGuard.scala`, `ObjectStore.scala`, `VectorStore.scala`, `VectorLoader.scala` or `CanonicalJson.scala` path is listed |
| C18 | `git status --porcelain` (after the delta note, design, template and report were written; before this file was rewritten) | 0 | `?? docs/agent-runs/phase-14/` and `?? reports/deployments/` (two lines) |

- No script was executed in any session.
- No test was executed in any session.
- No `sbt` or `java` command was executed.
- All other inputs were read with the Read tool (§ii).

## (ii) Observed local behavior (what was actually read)

1. **Working tree.** Observed status, command by command:
   - Before the D1 deliverables were written, the only status line was `?? docs/agent-runs/phase-14/` (D1-2).
   - Every later status run printed the same two lines, `?? docs/agent-runs/phase-14/` and `?? reports/deployments/`:
     - before any write of its session: C3 (D1R1), C7 (D1R2), C14 (D2);
     - after all four files were rewritten: C5 (D1R1);
     - after the other files were written but **before this file was rewritten**: C10 (D1R2), C18 (D2).
   - No status run in any session followed the rewrite of this file. Status after the last write is reported only in the session hand-off, not here.
2. **P10 fixture chain** (read; SHA-256 values cross-checked by eye between `sources/MANIFEST.sha256:2-7` and the P10 handoff inventory `sources/p10-632801a/027-handoff-and-phase12-13-contract.md.txt:53-62`; the six fixture JSON digests appear identically in both):
   - Request `sources/p10-632801a/query-request.json`:
     - question at L2;
     - window `"yearFrom": 2015`, `"yearTo": 2024` at L4-5;
     - operations `RESEARCHER_RANKING`, `MAXIMUM_TEAM_SIZE` at L12-13;
     - `"mode": "SYNCHRONOUS"` at L28.
     - The request carries no queryId. The server assigns it.
   - Response `sources/p10-632801a/query-response-sync.json`:
     - `"queryId": "qry-2BNBAGWAAYHGH8F0ZV2H5P54EP"` at L3, repeated in `answer.queryId` at L9;
     - `"dataMode": "SYNTHETIC_FIXTURE"` at L5;
     - `"bundleId": "evb1:a2a244f182c01289dbd34de25281a3fe"` at L10;
     - claims `c-ranking` (L62) and `c-team-size` (L104), both `"verificationStatus": "VERIFIED"` (L78, L121);
     - provenance `"runId": "run-0000000000000000000000000000a901"` and `"policyVersion": "p9-claim-verification-v2"` (L95-96, L138-139);
     - `answerHash` `sha256:c58fd4ab…fdd5` at L147.
   - Evidence `sources/p10-632801a/evidence.json`:
     - `"evidenceId": "ev1:db945b605d872cdb661e66347b42fb64"` (L3), label `EV-POP-W15` (L36);
     - runId `run-0000000000000000000000000000a901` (L28);
     - window 2015-2024 (L43-46);
     - population members `scr1:…01` to `scr1:…0b` with `"size": 11` (L50-63);
     - `inBundleOfQueryIds` includes `qry-2BNBAGWAAYHGH8F0ZV2H5P54EP` (L69-71).
   - Explain `sources/p10-632801a/explain.json`:
     - same queryId (L3);
     - `deterministicEvidence` maps `EV-POP-W15` → `ev1:db945b60…fb64` (L117-119) and `EV-W-7` → `ev1:e6765541046823439e3fd778432b3a61` (L165-167);
     - candidate `c-team-size` is `VERIFIED` and `KEPT`, and its `citedEvidenceIds` (L348-362) are the same 13 IDs as the response claim (L106-120);
     - `bundleId` and `answerHash` equal the response (L382-383);
     - `"providerExecution": false` (L261).
   - Readiness `sources/p10-632801a/ready.json`: `"status": "READY"`, `"mode": "FIXTURE"`, `"realIntegrationReady": false` (L4-6).
3. **Material claim check** (claim `c-team-size`, against the fixture source):
   - **Checked and consistent.**
     - Window: the claim's `{"startYear": 2015, "endYear": 2024}` (response L123-126) equals the evidence record's `"startYear": 2015`, `"endYear": 2024` (evidence L44-45).
     - Run: the claim's provenance runId `run-0000000000000000000000000000a901` (response L138) equals the evidence runId (evidence L28) and the explain `graphRunId` (explain L110).
     - Evidence link: the first cited ID `ev1:db945b605d872cdb661e66347b42fb64` (response L107) is the evidence object served (evidence L3), and that object lists this queryId in `inBundleOfQueryIds` (evidence L70).
     - Authors: the claim names four authors, "Alice Nguyen, Bao Tran, Chen Wei, Dana Lopez" (response L105). Two of them have a researcher ID in the supplied fixtures: Alice Nguyen `scr1:00000000000000000000000000000001` (response L44-45) and Dana Lopez `scr1:00000000000000000000000000000004` (response L14-15). Both IDs are members of the cited population `EV-POP-W15`: `"scr1:00000000000000000000000000000001"` (evidence L51) and `"scr1:00000000000000000000000000000004"` (evidence L54).
   - **Not checkable with the supplied fixtures, recorded as a mismatch in coverage.**
     - Bao Tran and Chen Wei have no researcher ID in any supplied fixture. The name-to-ID identity evidence (`EV-I-*`, explain L169-212) is not in the pack, so their population membership was **not** verified.
     - The claim's numbers 3, 4 and 2022 ("maximum coauthors on a single paper 3 … Work scw1:00000000000000000000000000000f07, year 2022, team size 4", response L105) rest on evidence `EV-W-7` = `ev1:e6765541046823439e3fd778432b3a61` (explain L165-167) and the `EV-M-*` metric records. None of these bodies is in the pack; only `EV-POP-W15` is. The numbers 3, 4 and 2022 were therefore **not** verified against a source record (X-6). The only check available is internal: four named authors with team size 4 is consistent with 3 coauthors each. That is internal consistency, not source verification.
     - Owner of the missing fixture bodies: the orchestrator, by supplying the P10 or P9 fixture for `ev1:e676…3a61`, the `EV-M-*` and the `EV-I-*` records from `632801a`; producer `service-engineer` / `rag-engineer`.
   - No linkage was invented. Every link above is a value read at the cited line.
4. **P10 handoff contract read:**
   - liveness `/healthz` always 200 `{"status":"UP"}`;
   - `/readyz` 200 READY or 503 NOT_READY;
   - one query-api replica required while stores are process-local (`sources/p10-632801a/027-handoff-and-phase12-13-contract.md.txt:247-250,267-268`);
   - every unit supports `SCHOLARCHAIN_SERVICE_MODE` `fixture` only (L227);
   - the PLAN_REJECTED mapping gives 422 `UNSUPPORTED_PLAN` (L113-114), and the executed sequence observed a typed 422 `UNSUPPORTED_PLAN` failure (L150);
   - the smoke sequence must be authored by `infra-engineer` under `scripts/` (L270-276).
5. **Rollback and cleanup gates read:** `.claude/commands/rollback.md` gates 1-3 (L15-17) and its script limit, `scripts/rollback.sh` and `scripts/smoke-test.sh` only (L19); course spec README L3136-3152 cleanup classes (at `a139f4a`).
6. **Deploy and pipeline route gates read (WO-P14-D1R2; re-read under WO-P14-D2):** `.claude/commands/deploy.md` requires the human to state gates 1-3, including the `code-reviewer` APPROVE (L15-19), and permits only `scripts/deploy.sh` and `scripts/smoke-test.sh` (L21). `.claude/commands/run-pipeline.md` requires human approval of the environment, dataset snapshot and EMR capacity bound (L15) and permits only `scripts/run-bounded-pipeline.sh` (L17). The guard enforces only the five-script role list for `deploy-engineer` (`.claude/hooks/guard-dangerous.sh:305`), so the per-route narrowing rests on these command files and role law.

## (iii) Simulated / tabletop transitions — expected-versus-observed matrix

In the "Observed" column, every entry is **TABLETOP reasoning, not execution**. No step below happened.

| Scenario | Precondition | Expected result | Observed (TABLETOP transition, reasoning only) | Evidence that would be retained | Future real check |
|---|---|---|---|---|---|
| **A. Happy path** | All blocking rows of `deployment-record-template.md` filled and matching; reviewed scripts exist; human authorization recorded | Prerequisites → ordered steps → bounded stabilization → digest and task-revision match → smoke passes with evidence linkage → evidence archived → post-run inventory | Walked the template in order. Each step's input exists only as a DEPENDENCY or open question (DP-01..DP-09, DP-16, DP-19, DP-20), so in this tabletop the chain halts at §2 "Reviewed source commit" with value UNKNOWN. Smoke leg on fixtures: request (query-request.json L1-30) → response queryId `qry-2BNBAGWAAYHGH8F0ZV2H5P54EP`, claims VERIFIED → evidence `ev1:db945b60…fb64` resolves → explain links bundleId and answerHash (§ii items 2-3). The fixture chain links up, except that the numeric source and two author identities for `c-team-size` are absent from the pack. The fixture `dataMode` is `SYNTHETIC_FIXTURE`, so it could never be recorded as a real-data success. Evidence archiving: `scripts/archive-evidence.sh` is in no route file (EXISTING consequence of the route texts); holding it pending DP-20 is PROPOSED (template §1 rule 7) | Filled record; command transcripts with exit status; per-unit digests and revisions; `/healthz` and `/readyz` bodies; smoke request and response; evidence and explain bodies; alarm state; archive manifest; inventory | A human-approved run of reviewed `scripts/deploy.sh` and `scripts/smoke-test.sh` against real units and real data |
| **B. Dirty tree or missing authorization** | `git status --porcelain` non-empty (e.g. FIXTURE-dirty-path `FIXTURE-modules/x.scala`), or a human statement that lacks any element of deploy gates 1-3: commit, plan checksum, account, Region and environment (gate 1); cost bounds and no unexplained destroy or stateful replacement (gate 2); the `code-reviewer` APPROVE for the commit (gate 3) | Execution rejected before any script | Template §2 "Clean-tree evidence" and §4.3 are blocking. A non-empty status or a missing gate element in the human's statement stops at the prerequisites; the §2 review-artifact check is a separate stop. Note: in every session the real status was non-empty (D1-2, C3, C5, C7, C10, C14, C18), so even an approved run would be refused here until the tree is clean. This is an observed fact (§ii item 1); the refusal itself is tabletop | Status output; the missing authorization elements, listed | Run with a deliberately dirty tree under a reviewed script and confirm refusal with no AWS call (needs a reviewed local mode, DP-06) |
| **C. Plan checksum, target, revision or digest mismatch** | E.g. plan SHA-256 `FIXTURE-sha256-aaaa…` approved, `FIXTURE-sha256-bbbb…` found; image `FIXTURE-digest-1` expected, `FIXTURE-digest-2` running; Region differs | Execution rejected (pre-run mismatches) or stopped and success withheld (post-deploy digest mismatch) | Template §3 "Plan SHA-256", §4.1 account and Region (from reviewed script output), and §2 digest rows are blocking. Before the run, any difference stops. After deploy, a digest or revision difference stops verification and moves to scenario E's evidence and rollback-gate path. Vector targets: a binding digest different from the run-targets-v2 pin is refused by P7 itself as `BINDING_CONFLICT` (EXISTING `sources/p7-1581466/PreWriteGuard.scala.txt:424-429`) | Both values side by side; their source artifacts | Reviewed script exercised with a mismatching checksum argument in an approved local mode |
| **D. Stabilization deadline exceeded** | Units not stable by the per-step deadline (value UNKNOWN; a FIXTURE bound such as `FIXTURE-deadline-600s` is used for reasoning only) | Bounded stop: no indefinite wait, no retry beyond the recorded limit; success withheld; evidence collected; rollback gate evaluated | Template §6 requires a per-step deadline, a retry limit and a total deadline. A blank value blocks execution. At the deadline, the operator stops waiting, records state and evaluates §4.4. **This is a simulated timeout, not an observed one** | Service events and task states at the deadline; the retry count used | Real stabilization timing under a reviewed deploy script with its bounded wait |
| **E. Health passes, readiness or evidence-backed smoke fails** | `/healthz` 200, but `/readyz` 503, or the smoke response lacks VERIFIED claims, lacks evidenceIds, or an evidence ID does not resolve | Deployment success withheld; evidence collected; approved rollback gate evaluated, with no improvised repair | `/healthz` is liveness only (027 L247), so it cannot by itself pass the gate. The template's smoke criteria require readiness plus the evidence chain from §ii item 2. Fixture example of a failing smoke: a typed `UNSUPPORTED_PLAN` failure. Its HTTP status 422 comes from the P10 handoff mapping (`sources/p10-632801a/027-handoff-and-phase12-13-contract.md.txt:113-114`) and the executed sequence (L150); the body `sources/p10-632801a/error.json` carries `"error": "UNSUPPORTED_PLAN"` (L2) and `"runtimeCode": "PLAN_REJECTED"` (L10) but no HTTP status. Such a response would fail an evidence-backed smoke. Rollback is then evaluated as in F | Health, readiness and smoke bodies with HTTP status; trace or request IDs; explain body | Real smoke against deployed units with a bounded real or loaded-sample question (course spec README L1996) |
| **F. Rollback** | A deployment failed and the rollback gate is evaluated | Select the recorded prior revision; require its separate human approval; validate recovery with smoke | **Limitation recorded: no prior deployment of ScholarChain exists**, so `.claude/commands/rollback.md` gate 2 ("The target is a previously deployed revision") cannot be met. A rollback is not available. A **separately human-approved recovery alternative** is required. Its form is a human decision (e.g. leave the failed stack in place for diagnosis, or human-approved teardown via §4.5). The operator does not choose one. No FIXTURE prior revision is treated as real. **A fixture rollback is not a live rollback** | The rollback-gate evaluation; the reason rollback was unavailable; the human decision reference (PENDING) | After a first successful approved deployment exists, a reviewed `scripts/rollback.sh` run to that recorded revision, under its own approval |
| **G. Teardown** | Human-only teardown approval with named scope and an approved evidence archive location | Before and after inventories; every retained resource explained; no evidence deleted before the archive location is approved | Fixture inventories below. **No cleanup command was executed or prepared** (cleanup is human-only; `deploy-engineer` refuses it) | Both inventories; retention reasons; approval reference | A human-approved cleanup by a reviewed cleanup path (owner `infra-engineer` authors; a human executes or approves) |

### G — FIXTURE inventories (synthetic; no real resource)

The classes follow course spec README L3138-3152.

**Before (FIXTURE):**

| FIXTURE resource | README class | Classification | Planned disposition |
|---|---|---|---|
| `FIXTURE-emr-cluster-01` | Ephemeral EMR resources | ephemeral | Remove after the run (human-approved) |
| `FIXTURE-ecs-service-query-api` / `-evidence-api` / `-graph-api` and their tasks | ECS services and tasks | ephemeral | Remove (human-approved) |
| `FIXTURE-alb-01`, `FIXTURE-vpc-endpoints` | Load balancers and networking | ephemeral or shared (decided per P12 output) | Remove only if not shared |
| `FIXTURE-neptune-cluster-01` | Neptune resources | stateful | Requires explicit stateful-destroy approval |
| `FIXTURE-ddb-run-ledger` | DynamoDB tables | stateful | Holds run ledger, locks and run-targets-v2; requires stateful approval and evidence export first |
| `FIXTURE-vector-bucket-01` / `FIXTURE-index-researcher-profile` | S3 Vectors indexes and buckets | stateful | Release-exclusive index; destroy only with approval. Binding objects are evidence of the release |
| `FIXTURE-ecr-repo-services` | ECR images | retained evidence (digests) | Retain until digests are archived |
| `FIXTURE-s3-evidence-bucket` | S3 buckets and retained evidence | retained evidence | **Retain** until the instructor approves the archive location |
| `FIXTURE-tf-state-backend` | Terraform state | shared | Retain |
| `FIXTURE-kms-key`, `FIXTURE-secret-ref` | KMS and Secrets Manager retention | shared (retention windows) | Retain; scheduled deletion only per approval |

**After (FIXTURE, the expected state after a hypothetical approved teardown).** One row per before-row resource.

| FIXTURE resource | Present after | Reason |
|---|---|---|
| `FIXTURE-emr-cluster-01` | No | Ephemeral, removed under the human approval |
| `FIXTURE-ecs-service-query-api` / `-evidence-api` / `-graph-api` and their tasks | No | Ephemeral, removed under the human approval |
| `FIXTURE-alb-01` | No, only if P12 output classifies it as not shared; otherwise Yes | Its classification depends on P12 output, which does not exist. A shared resource is retained |
| `FIXTURE-vpc-endpoints` | Yes (retained) unless P12 output classifies them as not shared and the approval names them | No P12 output exists to classify them, so no removal is assumed. Endpoints used by shared networking are retained as shared |
| `FIXTURE-neptune-cluster-01` | Yes, unless separately approved | Stateful; no stateful-destroy approval assumed |
| `FIXTURE-ddb-run-ledger` | Yes, unless separately approved | Stateful; holds ledger, locks and run-targets-v2, which are release evidence; export first |
| `FIXTURE-vector-bucket-01` | Yes, unless separately approved | Stateful; no approval assumed |
| `FIXTURE-index-researcher-profile` | Yes, unless separately approved | Stateful, release-exclusive physical index; its binding object is evidence of the release. Destroying it is a stateful action that needs its own approval |
| `FIXTURE-ecr-repo-services` | Yes | Retained evidence (image digests) until the digests are archived |
| `FIXTURE-s3-evidence-bucket` | Yes | Retained evidence pending the instructor-approved archive |
| `FIXTURE-tf-state-backend` | Yes | Shared |
| `FIXTURE-kms-key`, `FIXTURE-secret-ref` | Yes | Retention-governed; scheduled deletion only per approval |

## Test evidence: historical versus this session

| Kind | Evidence | Status |
|---|---|---|
| Committed historical gate exits at the P7 pin | `check-7c4/check.exit=0`, `S10/storage-test.exit=0` (`sources/p7-1581466/committed-gate-exits.txt:1-2`) | HISTORICAL, read from committed files, not re-run |
| Committed historical gate exits at P7 `5a410da` (delta note only) | `check-7c5/check.exit => 0`, `T8/testOnly.exit => 0` (`sources/p7-5a410da/committed-gate-exits.txt:1-2`) | HISTORICAL, read from committed files, not re-run |
| P7 record 051's cited gate | "Reuse the passing 7,042-test Java 17 gate" (`sources/p7-1581466/051-wo-7c-4-acceptance-and-commit.md.txt:17`; reuse recorded at L141) | HISTORICAL, cited, not re-run |
| P10 handoff gate | `sbt check` exit 0 with services 160 tests (`sources/p10-632801a/027-handoff-and-phase12-13-contract.md.txt:177-181`) | HISTORICAL, cited, not re-run |
| Test names | `sources/p7-1581466/test-name-index.txt` | NAMES ONLY. Reading a name does not establish its assertions or behavior. It lists no `LoadLocks` spec |
| Tests executed in the D1, D1R1, D1R2 or D2 session | none | NOT RUN |

## (iv) Future real integration checks

1. Reviewed and ratified P13 scripts (DP-05), plus a reviewed cloud-free local mode (DP-06), so that scenarios B, C and D can execute instead of being reasoned through.
2. A real smoke over deployed units with a bounded real or loaded-sample question. Retain the response, every cited evidence body, and explain (course spec README L1996).
3. Real stabilization timing and digest verification against images built from the approved commit (DP-09).
4. Alarm state checks against P12 alarm definitions (DP-01).
5. Supply and check the `EV-W-7`, `EV-M-*` and `EV-I-*` evidence bodies so that the `c-team-size` numbers and the Bao Tran and Chen Wei identities are verified against source records.
6. Rollback: only after a first approved deployment exists.
7. Teardown: human-approved inventories on real resources.
8. Operator entry points for binding publication, read-back and `execute`, including the ABANDONED-state lock cleanup: first an answer to whether an existing approved script under an existing route can reach them, and which route governs them (DP-19, DP-20). A constitutional change only if that answer requires one.
