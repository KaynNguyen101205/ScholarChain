# Phase 14 deployment record — FILLABLE TEMPLATE (not a deployment record of any real run)

- Owner: `deploy-engineer` (`reports/deployments/**`). Work order: WO-P14-D1 under P14-LOCAL-01 and addendum P14-LOCAL-01-HQ; repaired under WO-P14-D1R1 and WO-P14-D1R2; clarified under WO-P14-D2.
- Prepared on branch `phase14/deployment-local`, HEAD `234cc8ccafaa29a6a35791bcc91c0465b687d8df`. This baseline holds no Terraform and no services module (record 001 §4). `scripts/` holds only `scripts/.gitkeep` (command C11, `git ls-files scripts`, in `local-rehearsal.md` §(i)).
- This file holds no approval, no acceptance, and no observed value. Every value cell reads `UNKNOWN`, `PENDING` or `NOT RUN`, or carries a stated non-value (for example "No hard-stop mechanism is known to exist", or "PENDING. No reviewed script exists"). Sign-off cells are blank. An operator fills it only during a separately authorized execution.
- Citation convention:
  - `sources/...` paths are relative to `docs/agent-runs/phase-14/p14-local-01/`.
  - `sources/p7-1581466/*` is pinned P7 commit `1581466181be4eac23bd164497bdb3dd8c1800d6`.
  - `sources/p10-632801a/*` is P10 commit `632801a496f85dbc75b46c9ab3a3a53ffc7627e4`.
  - For the STORAGE excerpt, excerpt line n is `modules/storage/STORAGE.md` line n+1924.
  - The newer P7 commit `5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131` is described only in `p7-binding-tool-delta.md`. This template keeps the pin.
- Labels:
  - **EXISTING** means behavior at the P7 pin, with a citation, or a consequence of a cited controlled file.
  - **PROPOSED** means P14 operator policy. It is not a P7 requirement.
  - **DEPENDENCY** means an artifact another owner must publish.

## 0. Status block

| State | Value |
|---|---|
| Preparation status | LOCAL PREPARATION, template drafted by `deploy-engineer` under WO-P14-D1, repaired under WO-P14-D1R1 and WO-P14-D1R2, and clarified under WO-P14-D2 |
| Rehearsal status / evidence type | TABLETOP, document-based only. See `local-rehearsal.md`. Script execution NOT RUN. API execution NOT RUN |
| Independent review status | WO-P14-T1 and WO-P14-CR1 reviewed the D1 version. WO-P14-T1R1 and WO-P14-CR2 (REQUEST_CHANGES) reviewed the D1R1 version (record 010). WO-P14-CR3 (APPROVE) and WO-P14-T1R2 reviewed the D1R2 version (record 012). Review of the WO-P14-D2 version: PENDING |
| Human acceptance status | PENDING. Leave unfilled: `__________` |
| Actual deployment status | **PENDING** |
| Phase 14 completion | NOT CLAIMED |

## 1. Operator rules for this template

1. A blank, `UNKNOWN` or `PENDING` value in any **blocking** row stops execution. The operator does not guess, default or carry forward a value.
2. Each row's "blocking mismatch" column is a stop condition. When a row stops execution, the operator records the observed value and the artifact it was compared with, then stops. Under the role laws, the operator does not improvise around a failed check.
3. **Invalidation rules (renewed verification required).** Any one of these voids the reviewed-plan, target and authorization groups. A human must then re-verify them and issue a new authorization before execution:
   - the saved plan file bytes or its SHA-256 changed;
   - the source commit, any packaged artifact, image digest or task revision changed;
   - the target account, Region, environment, state backend or workspace changed;
   - configuration changed, including the zone map, bucket or index names, or binding bytes;
   - a state assumption changed, for example a resource the plan treats as existing or absent no longer is, or the state lock or serial differs from plan time;
   - the incurred spend figure changed since authorization (§5);
   - the cost estimate changed: its amount, source or date (§5);
   - the approval expired, its scope does not cover the exact command, or the authorization was given for a different commit or plan.
4. Rollback and teardown are never implied by deployment approval. Each needs its own separately recorded human approval (§4.4 and §4.5).
5. Under the role laws, no secret value is ever written here. Identifiers are recorded by name only, without secret content.
6. **Operator entry points.**
   - `deploy-engineer` may run only `scripts/deploy.sh`, `scripts/smoke-test.sh`, `scripts/rollback.sh`, `scripts/run-bounded-pipeline.sh` and `scripts/archive-evidence.sh`, plus the read-only Git forms (`.claude/agents/deploy-engineer.md:13`; `docs/agents.md` "Operator command forms"). The guard enforces this five-script list for the role (`.claude/hooks/guard-dangerous.sh:305`).
   - Every observed value below that is not a Git output must come from the output of one of those reviewed scripts, never from an ad hoc command such as an AWS CLI call.
   - At this baseline no listed script exists: `scripts/` holds only `.gitkeep` (C11).
   - Can binding publication, binding and run-targets-v2 read-back, and `GuardedRunCoordinator.execute` be reached through an existing approved script under its existing route? That is an open question (DEPENDENCY DP-19; question DP-20 in `phase-14-local-report.md`; design §2). Until it is answered and any resulting change is reviewed and approved, those functions have no entry point, and the current restrictions are not bypassed.
   - A row that needs a missing entry point blocks.
7. **Per-route script limits.** The five-script role list is necessary but not sufficient. The command route that governs the run narrows it further, and each route has its own human gates. The guard enforces only the five-script list (`.claude/hooks/guard-dangerous.sh:305`). The per-route narrowing rests on the command files and on role law:
   - deploy route: `scripts/deploy.sh` and `scripts/smoke-test.sh` only (`.claude/commands/deploy.md:21`); gates 1-3 stated by the human (`.claude/commands/deploy.md:15-19`; §4.3);
   - pipeline route: `scripts/run-bounded-pipeline.sh` only (`.claude/commands/run-pipeline.md:17`); the human approves the environment, dataset snapshot and EMR capacity bound (`.claude/commands/run-pipeline.md:15`). This template does not record those pipeline approvals; a pipeline run needs its own record of them;
   - rollback route: `scripts/rollback.sh` and `scripts/smoke-test.sh` only (`.claude/commands/rollback.md:19`); rollback gates in §4.4.
   - `scripts/archive-evidence.sh` is in the role list but in none of the three route files, so none of those routes permits it. Label: **EXISTING consequence of deploy.md/run-pipeline.md/rollback.md route texts; holding pending DP-20 is PROPOSED.** Until DP-20 is answered, the operator does not run it under any of these routes.

## 2. Provenance

| Field | Value | Operator checks | Against which artifact | Mismatch that blocks execution |
|---|---|---|---|---|
| Deployment ID | UNKNOWN | It is unique and appears in the authorization text | Human authorization (§4.3) | Absent, reused, or different from the authorization |
| Operator | UNKNOWN | The named operator is the agent or person executing | Work order and authorization scope | Executor not named in the authorization |
| Reviewer | UNKNOWN | The `code-reviewer` report names this commit with verdict APPROVE (`.claude/commands/deploy.md` gate 3). This review-artifact check is in addition to the human's own statement of gate 3 (§4.3); neither replaces the other | Review report (next rows) | Reviewer verdict is not APPROVE, or names another commit |
| Environment | UNKNOWN | It equals the authorized environment name | Human authorization; P12 environment definition (DEPENDENCY DP-01) | Any difference |
| Reviewed source commit (full 40-hex SHA) | UNKNOWN | `git rev-parse --verify HEAD` equals the approved SHA | Human authorization; review report | Any difference; short SHA only |
| Clean-tree evidence | UNKNOWN | `git status --porcelain` output is empty | Captured output, retained in evidence | Any line of output (scenario B) |
| Review report revision and acceptance reference | PENDING | The report's subject hashes equal the commit's files; an acceptance reference exists | `code-reviewer` report; human acceptance record | REQUEST_CHANGES, missing, or stale review |
| Packaged artifact checksums | UNKNOWN | Each job or service artifact's SHA-256 equals the packaging record | Packaging output (DEPENDENCY DP-09) | Any difference or missing artifact |
| Immutable image digests (`sha256:` per unit) | UNKNOWN | The deployed digest equals the digest built from the approved commit; tags alone are not accepted | Packaging record (DP-09); P10 units query-api, evidence-api, graph-api (`sources/p10-632801a/027-handoff-and-phase12-13-contract.md.txt:216-220`) | Tag-only reference, or any digest difference (scenario C) |
| Task definition revisions | UNKNOWN | The running revision equals the planned revision per unit | Reviewed plan (§3); P12 outputs | Different revision, or more than one revision running after stabilization |
| Configuration revision | UNKNOWN | The variable set by name, without secret values, equals the reviewed configuration | P10 variable list (`sources/p10-632801a/027-handoff-and-phase12-13-contract.md.txt:226-236`); P12/P13 configuration artifact (DEPENDENCY) | Unreviewed variable, or a mode other than the one reviewed |
| Dependency and schema versions | UNKNOWN | Recorded versions equal the reviewed set, e.g. `p10-query-response-v1`, `p10-ready-v1`, `storage-vector-index-binding-v2`, `run-targets-v2` | `sources/p10-632801a/query-response-sync.json:2`; `sources/p10-632801a/ready.json:2`; `sources/p7-1581466/IndexBinding.scala.txt:79`; `sources/p7-1581466/GuardedRun.scala.txt:1008` | Any difference |

## 3. Reviewed plan

| Field | Value | Operator checks | Against which artifact | Mismatch that blocks execution |
|---|---|---|---|---|
| Saved plan path | UNKNOWN | The file exists at the approved path | Human authorization; P12 plan record (DEPENDENCY DP-02) | Missing file, or a different path |
| Plan SHA-256 | UNKNOWN | The SHA-256 of the file bytes equals the approved checksum | Human authorization | Any difference (scenario C) |
| Plan source revision | UNKNOWN | The plan was produced from the approved commit | P12 plan record | Different or unknown commit |
| Plan review reference | PENDING | A review exists for exactly this plan checksum | `code-reviewer` report plus human signature | Missing, or names another checksum |
| Add / change / destroy / replace summary | UNKNOWN | Counts and resource addresses equal the reviewed summary | P12 plan record | Any unexplained destroy or replacement; any count difference |
| IAM and security changes | UNKNOWN | Each IAM, KMS, secret or network-exposure change was reviewed and human-approved | Escalation table in `docs/agents.md` (security change row) | An unreviewed security change |
| Stateful-resource actions (Neptune, DynamoDB, S3, S3 Vectors indexes) | UNKNOWN | No stateful destroy or replace unless separately approved | P12 plan record; human approval | Any unapproved stateful destroy or replace |
| State, backend and workspace identity (names only, no secret content) | UNKNOWN | Backend name and workspace equal the reviewed ones | P12 outputs (DEPENDENCY, Q-P12-3) | Different backend or workspace |
| Invalidation check | PENDING | None of the §1 rule 3 triggers occurred since review | Every row above and §5 | Any trigger ⇒ stop and request renewed verification |

## 4. Target and authorization

### 4.1 Target

Account and Region are not confirmed by an operator AWS command: the operator command forms permit none (§1 rule 6). Confirmation is the reviewed deploy script's own output (DEPENDENCY DP-05; no reviewed script exists at this baseline) compared with the human statement.

| Field | Value | Operator checks | Against which artifact | Mismatch that blocks execution |
|---|---|---|---|---|
| AWS account (confirmed at execution time) | UNKNOWN | The account reported by the reviewed deploy script at execution equals the account in the human statement. Not copied from this file | Human authorization; reviewed `scripts/deploy.sh` output (DEPENDENCY DP-05) | Any difference; no script output reporting the account; not confirmed at execution |
| Region (confirmed at execution time) | UNKNOWN | The Region reported by the reviewed deploy script at execution equals the Region in the human statement | Human authorization; reviewed `scripts/deploy.sh` output (DEPENDENCY DP-05) | Any difference; no script output reporting the Region |
| Environment | UNKNOWN | As in §2 | Human authorization | Any difference |

### 4.2 Command

| Field | Value | Operator checks | Against which artifact | Mismatch that blocks execution |
|---|---|---|---|---|
| Governing command route | PENDING | The route is named in the authorization: deploy (`.claude/commands/deploy.md`), pipeline (`.claude/commands/run-pipeline.md`) or rollback (`.claude/commands/rollback.md`). For binding publication, read-back and `execute`, which route governs is an open question (DP-20) | Human authorization; the route file | No route named, or the planned action belongs to another route |
| Exact approved command | PENDING. No reviewed script exists at this baseline; `scripts/` holds only `.gitkeep` (C11) | The command text equals the authorized text character for character, and the script is one the governing route permits: deploy route `scripts/deploy.sh` or `scripts/smoke-test.sh` (`.claude/commands/deploy.md:21`); pipeline route `scripts/run-bounded-pipeline.sh` only (`.claude/commands/run-pipeline.md:17`); rollback route `scripts/rollback.sh` or `scripts/smoke-test.sh` (`.claude/commands/rollback.md:19`). Being one of the five role-list scripts, the only list the guard enforces (§1 rule 6), is necessary but not sufficient (§1 rule 7) | Human authorization; governing route file; reviewed P13 script (DEPENDENCY DP-05) | Any difference; unreviewed script; a script outside the governing route's list |
| Arguments | PENDING | Exactly the authorized arguments | Human authorization | Any extra, missing or changed argument |
| Working directory | PENDING | Equals the authorized repository root at the approved commit | Human authorization | Different directory or checkout |

### 4.3 Deployment authorization

| Field | Value | Operator checks | Against which artifact | Mismatch that blocks execution |
|---|---|---|---|---|
| Human authorization reference | PENDING | The human's own statement in the session states all three deploy gates, as `.claude/commands/deploy.md:15-19` requires ("Stop unless the human has stated all of these in this conversation"): gate 1, the commit SHA, plan checksum, account, Region and environment; gate 2, the cost bounds and no unexplained destroy or stateful replacement; gate 3, the `code-reviewer` APPROVE for the commit. Separately, the review artifact itself is checked in §2 (Reviewer and Review report rows). The human's statement of gate 3 does not replace that check, and the check does not replace the statement | The human's statement in the session (gates 1-3); `code-reviewer` report (§2) | Any gate 1, gate 2 or gate 3 element missing from the human's statement (scenario B); the §2 review-artifact check failing |
| Authorization timestamp | PENDING | It is recorded and not expired under its own terms | Authorization text | Expired, or no expiry terms stated (treat as not authorized) |
| Authorized scope | PENDING | The planned action is inside the scope | Authorization text | Action outside the scope |

### 4.4 Rollback approval (recorded separately)

| Field | Value | Operator checks | Against which artifact | Mismatch that blocks execution |
|---|---|---|---|---|
| Rollback approval reference | PENDING | The human named environment and target revision (`.claude/commands/rollback.md` gate 1) | Human statement | Missing |
| Target prior revision | UNKNOWN. No prior deployment exists (scenario F) | It is a previously deployed revision (rollback gate 2) | Prior deployment record | No prior deployed revision ⇒ rollback is not available; a separately approved recovery alternative is required |
| Schema or data touched | UNKNOWN | Whether the rollback touches a schema or data, or destroys anything | Rollback plan | Yes ⇒ stop for human escalation (rollback gate 3) |

### 4.5 Teardown approval (recorded separately)

| Field | Value | Operator checks | Against which artifact | Mismatch that blocks execution |
|---|---|---|---|---|
| Teardown approval reference | PENDING | A human-only approval names the scope and the retained evidence | Human statement; cleanup classes in the course spec README L3136-3152 (at `a139f4a`) | Missing. Cleanup is human-only under the `deploy-engineer` refusal boundaries |
| Evidence archival location approved | PENDING | The instructor approved the archive location before any deletion | Course spec README L3152 | Not approved ⇒ no evidence deletion |

## 5. Cost and bounds

The USD 25 combined AWS-plus-provider ceiling is a **ceiling, not an authorization**. Historical USD 200 figures authorize nothing (record 000 L33-35). A change in the incurred figure or in the estimate after authorization is an invalidation trigger (§1 rule 3).

| Field | Value | Operator checks | Against which artifact | Mismatch that blocks execution |
|---|---|---|---|---|
| Spend already incurred (AWS + provider) | UNKNOWN | A dated figure from a named source, equal to the figure the authorization was based on | Billing or cost source named by a human (DEPENDENCY DP-04) | Unknown ⇒ the remaining allowance cannot be computed ⇒ stop. Changed since authorization ⇒ invalidation |
| Remaining allowance under USD 25 | UNKNOWN | 25 minus incurred, at least the estimated maximum run cost | Previous row; estimate below | Estimate exceeds the remainder |
| Estimate source and date | UNKNOWN | A named source and a date; no invented prices; unchanged since authorization | P12 cost review (DP-04) | Missing or undated. Amount, source or date changed since authorization ⇒ invalidation |
| Maximum duration | UNKNOWN | A wall-clock bound for the whole run | P12/P13 reviewed bounds | Missing |
| Capacity and concurrency limits | UNKNOWN | Task counts, instance sizes and replicas are at or below the ratified defaults. P10 asks for one query-api replica (`sources/p10-632801a/027-handoff-and-phase12-13-contract.md.txt:267-268`) | Reviewed plan; human scale approval | Any increase beyond the ratified defaults without approval |
| Startup cost | UNKNOWN | Included in the estimate | DP-04 | Missing |
| Failure cost | UNKNOWN | Included in the estimate | DP-04 | Missing |
| Rollback cost | UNKNOWN | Included in the estimate | DP-04 | Missing |
| Retained-resource cost (per day, until teardown) | UNKNOWN | Included in the estimate, with an expiry | DP-04 | Missing |
| Stop condition | PENDING | A stated spend or time threshold that ends the run | Authorization | Missing |
| Operator monitoring and shutdown owner | PENDING | A named person or agent is responsible for watching and for shutdown | Authorization | Unnamed |
| Budget **alert** (notification only) | UNKNOWN | Whether a budget alarm exists. An alert notifies; it does not stop spending | P12 outputs (DP-04) | Treat it as an alert only |
| Immediate spending **hard stop** | **No hard-stop mechanism is known to exist** (none found at this baseline or in any reviewed artifact) | Whether any mechanism actually halts spending | P12 (DEPENDENCY) | Absent ⇒ the operator's manual stop condition and shutdown owner above are the only control and must be filled |

## 6. Execution

Rows marked "script output" are observed only through the output of a reviewed listed script that the governing route permits (§1 rules 6 and 7), never through an operator AWS command.

| Field | Value | Operator checks | Against which artifact | Mismatch that blocks execution |
|---|---|---|---|---|
| Ordered prerequisites | PENDING. Proposed order: §2 → §3 → §4 → §5 → §7 all complete | Every blocking row is filled and matching | This record | Any unfilled blocking row |
| Ordered steps | PENDING (reviewed scripts: DEPENDENCY DP-05) | The step list equals the reviewed script interface | Reviewed P13 scripts | An unreviewed step |
| Per-step deadline | UNKNOWN | Each step has a bound | Reviewed scripts and plan | Missing ⇒ no unbounded wait |
| Retry limit | UNKNOWN | A finite count per step | Reviewed scripts | Missing or unbounded |
| Total deadline | UNKNOWN | It does not exceed the maximum duration (§5) | §5 | Exceeds or missing |
| Expected outputs and evidence locations | PENDING | Each output has a retention path under `reports/deployments/**`, or an archive path from `scripts/archive-evidence.sh` (reviewed: DEPENDENCY). No route file lists `scripts/archive-evidence.sh` (EXISTING consequence of the route texts); holding it pending DP-20 is PROPOSED (§1 rule 7) | Reviewed archive script; route decision (DP-20) | Missing path; archive script run under a route that does not permit it |
| Service stabilization (script output) | UNKNOWN | All units are stable within the bounded timeout, as reported by the reviewed deploy script | Reviewed deploy script output (DEPENDENCY DP-05) | Timeout ⇒ bounded stop (scenario D); no script output ⇒ stop |
| Image digest verification (script output) | UNKNOWN | Running digest, as reported by the reviewed script, equals the §2 digest, per unit | §2; reviewed script output (DP-05) | Any difference ⇒ stop (scenario C); no script output ⇒ stop |
| Task revision verification (script output) | UNKNOWN | Running revision, as reported by the reviewed script, equals the §2 revision | §2; reviewed script output (DP-05) | Any difference; no script output ⇒ stop |
| Alarm checks (script output) | UNKNOWN | No critical alarm is active (course spec README L1997), as reported by a reviewed script | P12 alarm definitions (DEPENDENCY DP-01); reviewed script output (DP-05) | A critical alarm is active; no script output ⇒ stop |
| Health | UNKNOWN | `/healthz` returns 200 `{"status":"UP"}` per unit; liveness only | `sources/p10-632801a/027-handoff-and-phase12-13-contract.md.txt:247` | Non-200 |
| Readiness | UNKNOWN | `/readyz` 200 READY. In a real deployment, `mode` and `realIntegrationReady` are interpreted against the reviewed deployment mode; the fixture reports `"mode": "FIXTURE"` and `"realIntegrationReady": false` | `sources/p10-632801a/ready.json:4-6`; `sources/p10-632801a/027-handoff-and-phase12-13-contract.md.txt:248-250` | 503 NOT_READY; a mode not authorized |
| P10 `dataMode` (recorded on success) | UNKNOWN | The `dataMode` value from the smoke response and evidence bodies is recorded verbatim. At P10 `632801a` every unit supports fixture mode only ("`SCHOLARCHAIN_SERVICE_MODE` (`fixture` only; anything else refuses to start)"), and the fixtures carry `"dataMode": "SYNTHETIC_FIXTURE"` | `sources/p10-632801a/027-handoff-and-phase12-13-contract.md.txt:227`; `sources/p10-632801a/query-response-sync.json:5`; `sources/p10-632801a/evidence.json:73` | Value absent; or `SYNTHETIC_FIXTURE` recorded as a real-data success. A fixture-mode run may be recorded only as fixture mode, and only if fixture mode was the authorized scope |
| P10 `realIntegrationReady` (recorded on success) | UNKNOWN | The value from `/readyz` is recorded verbatim. At `632801a` it is "always `false`" | `sources/p10-632801a/027-handoff-and-phase12-13-contract.md.txt:134,248`; `sources/p10-632801a/ready.json:4-6` | Value absent; or `false` recorded as a real-integration success |
| Smoke request | PENDING | The bounded request equals the reviewed smoke request | Reviewed `scripts/smoke-test.sh` (DEPENDENCY D-INFRA, a P10 dependency identifier: "Smoke sequence for `scripts/smoke-test.sh` (infra-engineer, D-INFRA)" and the D-INFRA ledger row, `sources/p10-632801a/027-handoff-and-phase12-13-contract.md.txt:270,293`; in P14 terms approximately DP-05, an approximate mapping per T1R2 L-1); fixture model `sources/p10-632801a/query-request.json:1-30` | Unreviewed request |
| Expected evidence IDs | UNKNOWN for a real dataset. Fixture IDs apply to the fixture only | Each claim has a non-empty `evidenceIds`; each ID resolves at `/v1/evidence/{id}`; explain links `bundleId` and `answerHash` | `sources/p10-632801a/query-response-sync.json:64-77,106-120`; `sources/p10-632801a/explain.json:382-383` | Unresolvable ID; claim not VERIFIED |
| Smoke pass/fail criteria | PENDING | All of: health, readiness, evidence-backed response, evidence and explain linkage | Course spec README L1994-1998 | Any criterion fails ⇒ success withheld (scenario E) |
| Abort criteria | PENDING | Any blocking mismatch, deadline exceeded, retry limit reached, stop condition reached, or critical alarm | This record | Not applicable: these are the abort rules |
| Approved recovery decision | PENDING | The recovery path was approved before execution (rollback §4.4 or the alternative) | §4.4 | None approved ⇒ stop and escalate, with no improvised recovery |
| Post-run inventory | PENDING | Inventory taken and classified as ephemeral, stateful, retained evidence or shared | Course spec README L3136-3152 | Missing |
| Retained resources and expiry | PENDING | Each retained resource has a reason and an expiry | Teardown approval §4.5 | No reason or expiry |
| Teardown owner | PENDING (cleanup is human-only) | Named | §4.5 | Unnamed |

## 7. Vector release targets

The S3 Vectors physical index and its binding v2 are consumed, not created, by the release loader:
- the loader never creates an index and never writes a binding (EXISTING: `sources/p7-1581466/VectorLoader.scala.txt:215-245`);
- P12 provisions the index, P13 packages the binding and P14 publishes it (EXISTING statement of boundary: `sources/p7-1581466/IndexBinding.scala.txt:25-26`).

Publication, read-back of the binding and of run-targets-v2, and the `execute` call have no operator entry point today. Whether an existing approved script under an existing route can reach them, and which route would govern them, is an open question (§1 rules 6 and 7; DEPENDENCY DP-08, DP-18, DP-19; question DP-20).

Fill one block per physical index.

| Field | Value | Operator checks | Against which artifact | Mismatch that blocks execution |
|---|---|---|---|---|
| `releaseId` | UNKNOWN | It satisfies the P7 name grammar (1-63 characters, lowercase letter or digit first, then lowercase letters, digits, `.`, `_` or `-`). It is equal in the binding, the release declaration and run-targets-v2 | EXISTING grammar `sources/p7-1581466/IndexBinding.scala.txt:109-121`; stage release equality `sources/p7-1581466/GuardedRun.scala.txt:591-592` | Grammar violation, or any difference between binding, declaration and recorded TARGETS |
| Physical index `bucket` | UNKNOWN | Equal to the P12 output and to the binding `bucket`. It must be the guard's vector bucket | P12 outputs (DEPENDENCY DP-03); `sources/p7-1581466/GuardedRun.scala.txt:589-590` | Any difference |
| Physical index `indexName` | UNKNOWN | Equal to the P12 output and to the binding `indexName` | DP-03; `sources/p7-1581466/IndexBinding.scala.txt:30-34` | Any difference |
| Index definition (`dataType`, `dimension`, `distanceMetric`, `nonFilterableMetadataKeys`) | UNKNOWN | P12 definition = binding definition = plan definition | EXISTING: `sources/p7-1581466/IndexBinding.scala.txt:47-48`; guard `sources/p7-1581466/PreWriteGuard.scala.txt:403-410,445-451` | Any difference (P7 reports IndexDefinitionIncompatible) |
| Binding key (exact P7 pattern) | UNKNOWN. Pattern: `vector-index-bindings/v2/bucket=<bucket>/index=<indexName>/binding.json` in the semantic-context zone | Key text equals the pattern with this index's bucket and indexName | EXISTING `sources/p7-1581466/IndexBinding.scala.txt:103-107` | Any other key |
| Binding object S3 location (zone bucket + key) | UNKNOWN | The semantic-context zone's bucket comes from the caller-injected zone map, not from source. The fake-port locator in `p7-binding-tool-delta.md` §7 is fixture-only and is never a value here | EXISTING `sources/p7-1581466/ObjectStore.scala.txt:8`; zone-map configuration (DEPENDENCY: P12 outputs + composition) | Unknown zone bucket ⇒ stop |
| Binding SHA-256 (of the exact published bytes) | UNKNOWN | The digest of the exact bytes, written `sha256:<64 lowercase hex>`, equals the reviewed P13 package digest. P7's form is `ByteContent.checksum = ContentHash.ofBytes` = `"sha256:"` + hex SHA-256 over the exact bytes, and pins must pass `ContentHash.isValid`. **A bare hex value, such as the first field printed by `sha256sum`, is compared as `sha256:<hex>`.** The bytes must also be the canonical pretty rendering `storage-canonical-json-v1`: keys sorted by unsigned UTF-8 byte order at every level, a repeated key is an error, arrays in their given order, numbers in their exact text, strings escaped as ujson escapes them without Unicode escaping and encoded as UTF-8, two-space indentation per level, `": "` after each key, one member per line with a comma after each but the last, `{}` and `[]` for empty values, and one trailing newline | EXISTING digest form `sources/p7-1581466/CanonicalJson.scala.txt:105-110,118,131`; pin validation `sources/p7-1581466/GuardedRun.scala.txt:452`, `sources/p7-1581466/PreWriteGuard.scala.txt:346-348`; canonical rule `sources/p7-1581466/CanonicalJson.scala.txt:16-31,76-102`, `sources/p7-1581466/IndexBinding.scala.txt:72-73,296-297`. Whether P13 packages use the same form: DEPENDENCY P13 `infra-engineer` (DP-08; narrowed by the P7 tool at `5a410da`, `p7-binding-tool-delta.md` §9) | Any byte difference; any digest difference after normalizing a bare hex to `sha256:<hex>`; a digest that is not 64 hex characters |
| run-targets-v2 pin | UNKNOWN | The recorded pin `{bucket, indexName, bindingKey, bindingSha256, etag}` has the binding key equal to the pattern and `bindingSha256` equal to the row above. The etag is diagnostic and never compared | EXISTING `sources/p7-1581466/GuardedRun.scala.txt:253-265,437-461`; STORAGE excerpt `sources/p7-1581466/STORAGE.md-L1925-2093.txt:88-91` (STORAGE.md L2012-2015) | Pin digest differs; pin key not its index's. No reviewed operator read path for the TARGETS item exists (DEPENDENCY DP-18; entry-point question DP-19, DP-20) ⇒ blocks |
| run ID pinned by run-targets-v2 | UNKNOWN | The TARGETS item names this run, and its contentHash covers run, release, resources and pins | EXISTING `sources/p7-1581466/GuardedRun.scala.txt:364-396,1016-1036` | Names another run |
| P8 `generation.logicalIndex` | UNKNOWN | Equal to the binding `logicalIndex` | EXISTING `sources/p7-1581466/IndexBinding.scala.txt:175-177` | Any difference |
| P8 `generation.fingerprintId` | UNKNOWN | Syntax `efp1-` + 64 lowercase hex. **P7 checks syntax only and never recomputes it** | EXISTING `sources/p7-1581466/IndexBinding.scala.txt:123-131`; P8 shared contract (DEPENDENCY DP-13; owner question, report §2b) | Syntax failure; any difference from the reviewed P8 provenance. Semantic correctness cannot be checked by P7 |
| `modelFingerprint` | UNKNOWN | As above, kept separate from `generation` | EXISTING `sources/p7-1581466/IndexBinding.scala.txt:17-21`; DP-13 | As above |
| `embeddingModel`, `embeddingConfigRevision`, `metadataSchema`, `declaredMode` | UNKNOWN | Equal to the expected binding | EXISTING `sources/p7-1581466/IndexBinding.scala.txt:183-204` | Any difference |
| Publication receipt | PENDING | The receipt records key, exact-bytes digest, the port outcome (`Written(etag)`, `PreconditionFailed` or `Left`) and, after `PreconditionFailed` or `Left`, the read-back comparison. **No version field is backed by the port** (the port exposes no versionId) | EXISTING `sources/p7-1581466/ObjectStore.scala.txt:13-22`; `sources/p7-1581466/STORAGE.md-L1925-2093.txt:89-91`; reviewed publication entry point (DEPENDENCY DP-08, DP-19; question DP-20) | Missing receipt; a version claimed without a backing port; any outcome other than `Written(etag)` ⇒ stop (next row) |
| Post-publication read-back digest | UNKNOWN | After `Written(etag)`: `get` of the binding key returns bytes whose digest equals the reviewed package digest. After `PreconditionFailed` or `Left`: the read-back is recorded, and execution **stops even if the bytes are identical** (PROPOSED P14 policy). Basis: E3 states that a binding rewritten with identical bytes is indistinguishable through the ports, so identical bytes do not show the physical incarnation (EXISTING, `sources/p7-1581466/STORAGE.md-L1925-2093.txt:141-144`). That identical bytes also do not attribute the writer, or the authorization under which they were written, is P14 reasoning, not an E3 statement. Any reuse needs a separate human decision, with the evidence retained (PROPOSED) | EXISTING `ObjectStorePort.get` `sources/p7-1581466/ObjectStore.scala.txt:32`; design step d | Any difference ⇒ stop. Any `PreconditionFailed` or `Left` ⇒ stop pending a human decision. No operator reuse, no republish (PROPOSED) |
| Target continuity control from final verification to end of load | PENDING. **No mechanism found** at the pin or the baseline | All three are present: (1) a declaration naming the mutation owner, the scope (bucket, index, binding key) and the window; (2) human acceptance of that declaration; (3) when P12 publishes no enforced control, an explicit "not enforced" record (PROPOSED; DEPENDENCY Q-P12-1) | EXISTING statement "Storage cannot enforce it" `sources/p7-1581466/STORAGE.md-L1925-2093.txt:152-153`; design step c | Any of (1), (2) or (3) missing ⇒ stop |
| `execute` entry point | PENDING. None exists (DEPENDENCY DP-19; question DP-20) | PROPOSED: the load is invoked through `GuardedRunCoordinator.execute` only, and a direct `VectorLoader.load` call is not accepted. Reason (EXISTING): the direct call is unguarded and unlocked, and with `expected = None` never compares releaseId, generation or modelFingerprint | EXISTING `sources/p7-1581466/STORAGE.md-L1925-2093.txt:161-164`; `sources/p7-1581466/VectorLoader.scala.txt:254-270,374-378` | No reviewed entry point; or any call path other than `execute` (PROPOSED) |

A passing check is **point-in-time**. It does not show that the target stays valid afterwards. See `vector-binding-publication-design.md` §4.

## 8. Role-required fields (`deploy-engineer`)

| Field | Value |
|---|---|
| Commit SHA | UNKNOWN |
| Plan checksum | UNKNOWN |
| Account | UNKNOWN |
| Region | UNKNOWN |
| Environment | UNKNOWN |
| Health | NOT RUN |
| Smoke results | NOT RUN |
| Revisions (image digests, task revisions) | UNKNOWN |
| Alarms | NOT RUN |
| Rollback | NOT RUN (no prior deployment exists) |
| Actual deployment status | PENDING |

## 9. Sign-off (leave blank)

| Role | Name | Reference | Timestamp |
|---|---|---|---|
| Operator | | | |
| Code reviewer | | | |
| Human approver (deployment) | | | |
| Human approver (rollback) | | | |
| Human approver (teardown) | | | |
