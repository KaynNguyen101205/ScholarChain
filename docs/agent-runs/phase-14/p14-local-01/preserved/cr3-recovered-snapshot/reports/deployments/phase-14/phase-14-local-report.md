# Phase 14 local report — P14-LOCAL-01 / WO-P14-D1, repaired under WO-P14-D1R1 and WO-P14-D1R2 (deploy-engineer)

- **DRAFT.** WO-P14-T1 and WO-P14-CR1 reviewed the D1 version; their findings were addressed under WO-P14-D1R1 (§6). WO-P14-T1R1 and WO-P14-CR2 (REQUEST_CHANGES) reviewed the D1R1 version (record 010); their findings are addressed under WO-P14-D1R2 (§6b). Review of the D1R2 version is PENDING. Human acceptance is PENDING. **Actual deployment status: PENDING.** Phase 14 completion: NOT CLAIMED.
- Worktree `/home/namkhanh/ScholarChain-phase14`, branch `phase14/deployment-local`, HEAD `234cc8ccafaa29a6a35791bcc91c0465b687d8df`. This is a historical fixture-only baseline; later integration is absent (record 001 §4).
- Citations: `sources/...` paths are relative to `docs/agent-runs/phase-14/p14-local-01/`. P7 pin `1581466181be4eac23bd164497bdb3dd8c1800d6`; P10 `632801a496f85dbc75b46c9ab3a3a53ffc7627e4`.
- No approval is recorded or implied here. There is no approved commit, plan checksum, account, Region or environment.
- Command labels: D1-n (WO-P14-D1 session) and C1-C10 (WO-P14-D1R1 and WO-P14-D1R2 sessions) are commands recorded in `local-rehearsal.md` §(i). R1-R13 are design requirements in `vector-binding-publication-design.md` §5 only.

## 1. Deliverables

| File | Content | Evidence type |
|---|---|---|
| `reports/deployments/phase-14/deployment-record-template.md` | Fillable record. Status block; operator rules (invalidation triggers, entry-point rule, per-route script limits); Provenance, Reviewed plan, Target and authorization (rollback and teardown separate), Cost and bounds, Execution, Vector release targets. Every value cell reads UNKNOWN, PENDING or NOT RUN, or carries a stated non-value; sign-off cells are blank | Template |
| `reports/deployments/phase-14/local-rehearsal.md` | Status block; commands with reported exit status; scenarios A-G, expected vs observed; fixture smoke trace; FIXTURE inventories | TABLETOP; scripts NOT RUN; API NOT RUN |
| `reports/deployments/phase-14/vector-binding-publication-design.md` | Publication order a-f, entry-point and route prerequisite, target validity, loss and restoration, 8-column comparison table | DESIGN COMPARISON against the P7 pin |
| `reports/deployments/phase-14/phase-14-local-report.md` | This report | — |

## 2. Dependency table

Updated from record 003. Readiness values:
- READY-FIXTURE: usable for tabletop or design comparison only.
- NOT READY: absent or unreviewed.
- NOT GRANTED: a human decision is missing.
- PENDING: a review verdict is missing.
- RESOLVED AT PIN: closed by reading the pinned source.

Rerun-cell values:
- an exact command line, only where the producer has published it;
- "COMMAND PENDING — producer must publish it": the artifact will be produced or checked by a command that does not yet exist or is not published;
- "n/a (human decision, not a command)": the dependency is a human decision or ratification; nothing can be rerun;
- "n/a (review verdict, not a command)": the dependency is a `code-reviewer` verdict, obtained by an orchestrator work order; nothing can be rerun by a command;
- "NOT EXACT": a command is known but not reproduced verbatim from its record.

| producer | exact artifact/contract | required revision/hash | available revision | consumer use | readiness | exact rerun command |
|---|---|---|---|---|---|---|
| DP-01 P12 `infra-engineer` | `infra/terraform/**` reviewed environment (network, IAM, S3, DynamoDB, Neptune, S3 Vectors, ECR, ECS, observability, alarms) | Reviewed commit SHA plus `code-reviewer` APPROVE | none (baseline holds only `.gitkeep`; record 003) | Provenance, reviewed plan, alarm checks | NOT READY | COMMAND PENDING — producer must publish it |
| DP-02 P12 `infra-engineer`; human signature | Saved plan, plan SHA-256, add/change/destroy/replace summary, IAM changes, backend identity | Plan SHA-256 bound to the source commit | none | Reviewed-plan fields; scenario C | NOT READY | COMMAND PENDING — producer must publish it |
| DP-03 P12 `infra-engineer` | Vector bucket and physical index definitions and outputs; zone-map bucket for the semantic-context zone; **target mutation controls** | Reviewed outputs bound to a plan | none | Design steps a-c; vector release target fields | NOT READY | COMMAND PENDING — producer must publish it |
| DP-04 P12 `infra-engineer` and human | Cost estimate under the USD 25 combined ceiling; budget alert vs hard stop; maximum capacity | Dated estimate source | none; no hard-stop mechanism known | Cost and bounds | NOT READY | COMMAND PENDING — producer must publish it |
| DP-05 P13 `infra-engineer` | `scripts/{plan,package,deploy,smoke-test,rollback,archive-evidence,cleanup,run-bounded-pipeline}.sh`, `scripts/lib/**` | Reviewed and ratified commit | **Uncommitted** candidate v2 in `/home/namkhanh/ScholarChain-phase13` (branch `phase13/automation-local` @`234cc8c`). P13 record 013 (`013-wo-p13-i1r4-repair-and-candidate-v2.md`, SHA-256 `285ede7438651340b267fc2b48b419b3f15cb02237136da32833ce9ad46764dc`) reports STATUS COMPLETE from `infra-engineer`, "NEXT GATE: code-reviewer, then human acceptance"; `candidate-manifest-v2.sha256` SHA-256 `48a97b0d1581f1f8deba96a0899118d90754337ee8f3cfc412c58c7b2a657117`. **No P13-CR2 verdict, no human acceptance.** Orchestrator-observed fact; not read by `deploy-engineer` | Execution steps; account and Region confirmation by script output; scenarios A-G | NOT READY (newer PROPOSAL, not accepted) | Suite (test-engineer/orchestrator, in the P13 worktree): `bash tests/scripts/run.sh --group safe` (from record 003). Operator entry points: COMMAND PENDING — producer must publish it |
| DP-06 P13 `infra-engineer` | Approved cloud-free local mode for deploy, smoke, rollback, archive, with transitive commands stated | Reviewed mode | none approved | Whether a rehearsal can execute | NOT READY (rehearsal is TABLETOP) | COMMAND PENDING — producer must publish it |
| DP-07 P13 `infra-engineer` | Approval-record contract | Reviewed version | Uncommitted candidate (record 003); v2 status per DP-05 | Authorization fields | NOT READY | COMMAND PENDING — producer must publish it |
| DP-08 P13 `infra-engineer` | Binding packaging (exact bytes, digest in the P7 `sha256:<hex>` form or a stated mapping to it) **and a reviewed publication entry point** with create-only put, read-back and byte comparison after `PreconditionFailed` and after an unknown outcome, a stop in both cases, and a receipt. The entry point must be one of the five listed scripts or a newly ratified one, under a governing route still to be identified (DP-19, DP-20) | Reviewed script plus contract | Design only (record 003) | Design steps a, b, d | NOT READY | COMMAND PENDING — producer must publish it |
| DP-09 `build-engineer` (packaging); P13 `package.sh` | Job artifact checksums, immutable image digests per unit | Digests bound to the reviewed commit | none built | Provenance; scenario C | NOT READY | COMMAND PENDING — producer must publish it |
| DP-10 P10 `service-engineer` | Readiness/API contract and `p10-examples/*.json` | `632801a496f85dbc75b46c9ab3a3a53ffc7627e4` | `632801a` (local, not on this baseline); copies in `sources/p10-632801a/`. Fixture mode only (027 L227) | Smoke fixture, scenarios A and E | READY-FIXTURE | (orchestrator) `git -C /home/namkhanh/ScholarChain show 632801a496f85dbc75b46c9ab3a3a53ffc7627e4:modules/services/src/test/resources/p10-examples/query-response-sync.json` |
| DP-11 P9 `rag-engineer` | Evidence bundle, claim provenance, trace contract | `46f0428f3a94d16a22fbbd1c514ae70c2610c034` | `46f0428` (local) | Evidence-ID linkage | READY-FIXTURE | (orchestrator) `git -C /home/namkhanh/ScholarChain show 46f0428f3a94d16a22fbbd1c514ae70c2610c034:modules/rag/src/main/scala/scholarchain/rag/runtime/Evidence.scala` |
| DP-12 P7 `storage-engineer` | Binding v2 reader, run-targets-v2, ports, strict guard, consume-only loader | `1581466181be4eac23bd164497bdb3dd8c1800d6` | `1581466` (local, accepted locally, not merged); copies in `sources/p7-1581466/` | Design comparison | READY-FIXTURE (design comparison) | Inspection (orchestrator): `git -C /home/namkhanh/ScholarChain show 1581466181be4eac23bd164497bdb3dd8c1800d6:modules/storage/src/main/scala/scholarchain/storage/vectors/IndexBinding.scala`. Gate: NOT EXACT — `sbt check` in `/home/namkhanh/ScholarChain-phase07-storage` with JDK 17, paraphrased; record 003 was not re-read under WO-P14-D1R1 or WO-P14-D1R2, so its exact command line is not reproduced here. Not re-run under any of these orders |
| DP-13 P8: `rag-engineer` by path per record 003. **Ownership question for the human:** `docs/agents.md` lifecycle routing lists "Storage and loading, vector population" phases 7 and 8 under `storage-engineer`. Not resolved here | Generation and model fingerprint provenance, shared contract | Published shared contract | `3fba7b0` (local): fixture fingerprints only | Binding `generation`, `modelFingerprint` | NOT READY; owner unresolved | COMMAND PENDING — producer must publish it |
| DP-14 `spark-engineer` (P6 graph sample manifests) and `storage-engineer` (P7 storage sample manifests) | Graph and storage sample manifests for a bounded smoke dataset | Reviewed sample manifest | Not inspected under this order | Release-specific smoke data | NOT READY | COMMAND PENDING — producer must publish it |
| DP-15 `code-reviewer` | Review verdict on the repaired P14 files | APPROVE on exact hashes | CR1 verdict on the D1 version (record 008); CR2 REQUEST_CHANGES on the D1R1 version (record 010); none on the D1R2 version | Independent review state | PENDING | n/a (review verdict, not a command) |
| DP-16 human | Execution authorization. Deploy route: the human states all three deploy gates in the conversation (`.claude/commands/deploy.md:15-19`): gate 1, commit, plan checksum, account, Region, environment; gate 2, cost bounds and no unexplained destroy or stateful replacement; gate 3, the `code-reviewer` APPROVE for the commit. Pipeline route: the human approves the environment, dataset snapshot and EMR capacity bound (`.claude/commands/run-pipeline.md:15`). Separate rollback and teardown approvals | Explicit statement per the governing route file | none | Every live gate | NOT GRANTED | n/a (human decision, not a command) |
| DP-17 P7 `storage-engineer` | Digest string format of `ByteContent.checksum`, as pinned in `bindingSha256` | `ContentHash` / `ByteContent` source at `1581466` | **Resolved at the pin.** `ByteContent.checksum = ContentHash.ofBytes(bytes)` = `"sha256:"` + hex SHA-256 over the exact bytes, documented as `sha256:<64 lowercase hex>` (`sources/p7-1581466/CanonicalJson.scala.txt:105-110,131`); pins validated by `ContentHash.isValid` (`sources/p7-1581466/GuardedRun.scala.txt:452`; `sources/p7-1581466/PreWriteGuard.scala.txt:346`). Residual: `IdHash.hex` and `Text.isTextHash` are core source not in the pack, so "lowercase" rests on the doc comments (`CanonicalJson.scala.txt:29,105`). Whether P13 uses the same form stays with DP-08 | Comparing the P13 package digest with the P7 pin; a bare hex digest is compared as `sha256:<hex>` | RESOLVED AT PIN | Inspection (orchestrator, read-only): `git -C /home/namkhanh/ScholarChain show 1581466181be4eac23bd164497bdb3dd8c1800d6:modules/storage/src/main/scala/scholarchain/storage/common/CanonicalJson.scala` (blob `0c4668b1f544080fe2785b29807ba91d306906a6`, `MANIFEST-addendum-01.sha256`) |
| DP-18 P13 `infra-engineer` with P7 `storage-engineer` | Reviewed operator read path for the run-targets-v2 item and the binding object (P7 reader `readTargetRecord` exists in code, `sources/p7-1581466/GuardedRun.scala.txt:404-406`). It must run through a listed script or a newly ratified one, under a governing route still to be identified (DP-19, DP-20) | Reviewed entry point | none | Template §7 pin and read-back rows | NOT READY | COMMAND PENDING — producer must publish it |
| DP-19 `storage-engineer` (any main-source entry point) and `infra-engineer` (the script) | The operator entry point that invokes `GuardedRunCoordinator.execute`, never `VectorLoader.load` directly, through one of the five listed scripts or a newly ratified one (DP-20). The same entry point is needed for the ABANDONED-state lock cleanup, which runs inside `execute` (`sources/p7-1581466/GuardedRun.scala.txt:943-945`) | Reviewed source and script revisions | none | Design step e; design §4 abandonment; template §7 `execute` row | NOT READY | COMMAND PENDING — producer must publish it |
| DP-20 `factory-engineer` prepares; human ratifies | The approved-script-list question: does publication, read-back or `execute` get (a) a new approved script, which requires a role-file and guard allowlist change, or (b) folding into one of the five listed scripts by `infra-engineer` under review? `deploy-engineer` may run only the five listed scripts plus the read-only Git forms, enforced by the guard (`.claude/agents/deploy-engineer.md:13`; `docs/agents.md` "Operator command forms"). **Route QUESTION (not answered here):** which command route would govern binding publication, read-back and `execute`, and therefore which human gates apply? The deploy route permits only `scripts/deploy.sh` and `scripts/smoke-test.sh` (`.claude/commands/deploy.md:21`; gates L15-19); the pipeline route only `scripts/run-bounded-pipeline.sh` (`.claude/commands/run-pipeline.md:17`; its own approvals of environment, dataset snapshot and EMR capacity bound, L15); the rollback route only `scripts/rollback.sh` and `scripts/smoke-test.sh` (`.claude/commands/rollback.md:19`). `scripts/archive-evidence.sh` is in no route file | Ratified constitutional diff, or a recorded decision for option (b), naming the governing route | none | Design steps b, d, e; DP-08, DP-18, DP-19; template §1 rule 7 | NOT GRANTED | n/a (human decision, not a command) |

## 3. Owner-routed discrepancy table

| # | Discrepancy | Evidence | Owner | Required artifact | Recheck |
|---|---|---|---|---|---|
| X-1 | Record 002 gives STORAGE line numbers that do not match the excerpt offset. E3 is cited at "L≈2058-2068", but it is excerpt L141-149 = STORAGE.md L2065-2073. "Data mode L2088-2090" is excerpt L166-167 = L2090-2091 | `sources/p7-1581466/STORAGE.md-L1925-2093.txt:141-149,166-167`; offset +1924 stated in WO-P14-D1 | Orchestrator (record 002 author) | Corrected line references in a later record | Add 1924 to each excerpt line |
| X-2 | Release exclusivity of **index contents** is not enforced. The guard and presence checks read planned keys only, `VectorStorePort` has no list, and serving filters by PUBLISHED run, not release. Record 002 §4 row 1 notes binding-immutability as the limit, but not this gap | `sources/p7-1581466/PreWriteGuard.scala.txt:183-185,495-525,734-736`; `sources/p7-1581466/VectorStore.scala.txt:33-61`; `sources/p7-1581466/VectorLoader.scala.txt:487-520` | `storage-engineer` (port/contract question); P12 `infra-engineer` (index lifecycle) | Owner decision | Re-inspect the next P7 revision |
| X-3 | **RESOLVED at the pin (WO-P14-D1R1).** The binding digest format is `sha256:` + 64 hex characters over the exact bytes, documented as lowercase; see DP-17 | `sources/p7-1581466/CanonicalJson.scala.txt:105-110,131`; `sources/p7-1581466/GuardedRun.scala.txt:452,801`; `sources/p7-1581466/PreWriteGuard.scala.txt:346` | Closed for P7. P13 package form remains with `infra-engineer` (DP-08) | None for P7 | Compare with the P13 package contract when reviewed |
| X-4 | PLANNED pinning reads bindings only, not `getIndex`. run-targets-v2 can therefore be written for a run whose index is absent; the guard then stops with locks kept. "TARGETS present" does not imply "target existed" | `sources/p7-1581466/GuardedRun.scala.txt:763-808,956-988,894-896` | `storage-engineer` (confirm intent; not asserted as a defect) | Owner statement | Re-read at the next revision |
| X-5 | An unknown outcome on create-only put can follow a persisted write (modeled in the fake). A publisher must read back after `Left` as well as after `PreconditionFailed`, and then stop for a human decision either way | `sources/p7-1581466/ObjectStore.scala.txt:85-88` | P13 `infra-engineer` | DP-08 entry point | Review its outcome handling |
| X-6 | The `c-team-size` fixture numbers (3, 4, 2022) cannot be checked against a source record: `EV-W-7` (`ev1:e6765541046823439e3fd778432b3a61`) and the `EV-M-*` evidence bodies are not in the pack. The identities of Bao Tran and Chen Wei cannot be checked either: no researcher ID for them appears in the supplied fixtures, and the `EV-I-*` bodies are not in the pack | `sources/p10-632801a/explain.json:165-167,169-212`; `sources/p10-632801a/query-response-sync.json:105`; only `evidence.json` (EV-POP-W15) supplied | Orchestrator (source pack); producer `service-engineer` / `rag-engineer` | Fixture bodies at `632801a` | Verify the claim numbers and identities against them |
| X-7 | VALIDATING recovery does not re-run the strict guard; it relies on `checkRecorded` and the presence checks in `publish`. This clarifies record 002 §3.4 and does not contradict it | `sources/p7-1581466/GuardedRun.scala.txt:946-955` | `storage-engineer` (information only) | None | — |
| X-8 | The work tree is not clean (`?? docs/agent-runs/phase-14/`, and after D1 also `?? reports/deployments/`), so a live run from this worktree would be refused under the role law | `local-rehearsal.md` §(i) D1-2, C3, C5, C7 and C10 | Orchestrator / human | A clean checkout at the approved commit | `git status --porcelain` empty |
| X-9 | No operator entry point exists for binding publication, binding or run-targets-v2 read-back, or `execute`. The role file and guard permit `deploy-engineer` only five scripts plus read-only Git forms, and each command route narrows that list further; no route has been identified for these functions | `.claude/agents/deploy-engineer.md:13`; `docs/agents.md` "Operator command forms"; `.claude/commands/deploy.md:21`; `.claude/commands/run-pipeline.md:17`; `.claude/commands/rollback.md:19` | `infra-engineer`, `storage-engineer` (DP-19); `factory-engineer` + human (DP-20) | DP-19, DP-20 | Re-check after any ratified change |
| X-10 | A run that got past `acquireAll` and did not reach PUBLISHED keeps its graph and index locks; refusals before `acquireAll` make no lock call in that invocation. A new run over the same targets gets `LocksNotAcquired` until the old run is abandoned. **The release on abandonment is in the pack:** an `execute` call on a run in state ABANDONED runs `releaseRecorded()`, which releases the recorded resources; it therefore depends on the `execute` entry point (DP-19). **Not in the pack:** the mechanism that moves a run FAILED (or LOADING) → ABANDONED; record 051 names only the route. Abandonment is an operator state change needing its own human approval | Lock retention and its limit: `sources/p7-1581466/GuardedRun.scala.txt:740-742,749-760,894-896,908-909,956-978`; `sources/p7-1581466/test-name-index.txt:26`. Release: `sources/p7-1581466/GuardedRun.scala.txt:233,716-724,943-945`; `sources/p7-1581466/STORAGE.md-L1925-2093.txt:96-97`; `sources/p7-1581466/test-name-index.txt:19` (name only). Transition absent: `sources/p7-1581466/GuardedRun.scala.txt:654-1001`; `sources/p7-1581466/051-wo-7c-4-acceptance-and-commit.md.txt:112-113`; STORAGE excerpt L154-159 | `storage-engineer` (transition mechanism, DEPENDENCY); human (approval) | Owner statement: which component and call perform the FAILED→ABANDONED ledger transition, who may invoke it, and whether the cleanup `execute` call must carry the run's original declaration so that `validate` passes | Re-read at the next revision |
| X-11 | A loss during `putVectors` has no evidence, on fakes or on AWS. 051 I1 is a loss before any vector write; I2 and I3 are later | `sources/p7-1581466/051-wo-7c-4-acceptance-and-commit.md.txt:87,94-99` | `storage-engineer` | Owner decision on whether evidence is needed | Re-inspect the next P7 revision |

## 4. Questions for P12, P13 and the constitution owner (only where their artifacts are missing)

- **Q-P12-1:** What mechanism stops mutation of a provisioned vector bucket, index or binding key between P14's final verification and the end of load, and who owns it? Does any IAM or bucket-policy restriction exist or will one be published? None was found at the pin or the baseline. P7 states "Storage cannot enforce it" (`sources/p7-1581466/STORAGE.md-L1925-2093.txt:152-153`). P14 designs no IAM control.
- **Q-P12-2:** Will P12 publish an immutable target identity for indexes? If continuity beyond content equivalence is needed, the port/contract question goes to `storage-engineer`. P14 designs no extension.
- **Q-P12-3:** Which account, Region, state backend, workspace and semantic-context zone bucket names will be published (names only) for operator confirmation?
- **Q-P12-4:** Is there any immediate spending hard stop, as opposed to budget alerts? Currently none is known.
- **Q-P13-1:** The receipt "version" field: `ObjectStorePort` exposes no version (`sources/p7-1581466/ObjectStore.scala.txt:24-38`). What will the field contain, and is it backed by anything?
- **Q-P13-2 (refined per calibration C and CR1 M2):**
  - Which reviewed entry point publishes a binding by create-only put?
  - On `PreconditionFailed`, and on any `Left`/unknown outcome, does it `get` the existing object, compare the exact bytes and digest with the reviewed package, retain the evidence, and then **stop in every case**, including when the bytes are identical, so that any reuse waits for a human decision? Basis: identical bytes do not show the physical incarnation (E3, `sources/p7-1581466/STORAGE.md-L1925-2093.txt:141-144`); that they also do not attribute the writer or the authorization is P14 reasoning (PROPOSED).
  - Does its digest use the P7 form `sha256:<64 lowercase hex>` (DP-17, resolved at the pin), or a bare hex with a stated mapping?
- **Q-P13-3:** Will a reviewed, cloud-free local mode exist that `deploy-engineer` may run in the guard's plain-command form?
- **Q-P13-4:** Will a reviewed read path for run-targets-v2 and binding read-back exist (DP-18)?
- **Q-P13-5:** Will publication, read-back and the `execute` invocation (including the ABANDONED-state cleanup) be folded into one of the five listed scripts (DP-19)? If so, **which command route would govern each function, and therefore which human gates would apply?** The deploy route permits only `deploy.sh` and `smoke-test.sh`, the pipeline route only `run-bounded-pipeline.sh`, and the rollback route only `rollback.sh` and `smoke-test.sh` (DP-20). Not answered here.
- **Q-F-1 (to `factory-engineer` for the human):** If those functions need a new approved script, will a role-file and guard allowlist change be prepared for ratification (DP-20)? In either case, **which command route (an existing route file or a new one) would govern binding publication, read-back and `execute`, and which human gates would it carry?** Also, `scripts/archive-evidence.sh` is in the role list but in no route file: which route, if any, permits it? Not answered here.

## 5. Source statements that refine or contradict records 002/003

- **X-1:** line-number offsets.
- **X-2:** content exclusivity gap, not in record 002.
- **X-4:** pinning does not check the index.
- **X-5:** unknown outcome after persist.
- **X-10, X-11:** lock retention (only past `acquireAll`), abandonment release (in the pack, inside `execute`) versus the FAILED→ABANDONED transition (not in the pack), and the scope of loss evidence.
- **DP-13:** P8 ownership attribution in record 003 versus `docs/agents.md` lifecycle routing (question, not resolved).
- Record 002 §4's five HQ verdicts otherwise agree with the sources read.

## 6. WO-P14-D1R1 repair record

- Findings came from WO-P14-D1R1, which relays T1 (record 007) and CR1 (record 008). The D1R1 session reported that it could not open records 006-008 because their file names could not be enumerated within the operator command forms from that session's directory (command C2 in `local-rehearsal.md` §(i)). Each finding was verified against the source pack and these four files instead. No finding was rejected. (CR2 O2 notes that this reason is not established, since the Read tool was available; this note is recorded, not resolved.)
- Commands run in that session, with verbatim outputs, are C1-C5 in `local-rehearsal.md` §(i) (labeled R1-R5 before WO-P14-D1R2). The final status run (C5), after all four files were rewritten, printed `?? docs/agent-runs/phase-14/` and `?? reports/deployments/`.

## 6b. WO-P14-D1R2 repair record

- Findings came from record 010 (T1R1 and CR2), read directly in this session together with record 009 and `.claude/commands/deploy.md`, `run-pipeline.md` and `rollback.md`. Each finding was verified against those files and the source pack before it was applied. None was rebutted.
- Applied: N1 (all three deploy gates in the human statement; review-artifact check kept in §2), N2 (per-route script limits; route question added to design option (b), DP-20, Q-P13-5 and Q-F-1, not answered), N3 (abandonment release is in the pack, inside `execute`; the FAILED→ABANDONED transition is not), N4 (lock retention limited to runs past `acquireAll`), CR2 O1 / T1R1 OBS-5, CR2 O3, CR2 O4 / T1R1 OBS-4, T1R1 OBS-1, OBS-3 and OBS-6. Not in this order's scope and left as noted: CR2 O2 (§6 note), O5 (DP-17 residual already states it), O6 and T1R1 OBS-2 and OBS-7 (no change requested).
- Commands run in this session, with reported outputs, are C6-C10 in `local-rehearsal.md` §(i).

## 7. Report contract

```text
STATUS: COMPLETE (local preparation and text repair only; deployment PENDING)
OWNER: deploy-engineer
WORK ORDER: WO-P14-D1R2 (second text repair of WO-P14-D1 / D1R1 under P14-LOCAL-01 + P14-LOCAL-01-HQ)
FILES CREATED: none in this repair
FILES MODIFIED:
  /home/namkhanh/ScholarChain-phase14/reports/deployments/phase-14/deployment-record-template.md
  /home/namkhanh/ScholarChain-phase14/reports/deployments/phase-14/local-rehearsal.md
  /home/namkhanh/ScholarChain-phase14/reports/deployments/phase-14/vector-binding-publication-design.md
  /home/namkhanh/ScholarChain-phase14/reports/deployments/phase-14/phase-14-local-report.md
COMMANDS RUN: C6-C10 (read-only Git forms, one at a time; C6 and C8 blocked by the guard before execution); see local-rehearsal.md §(i)
TEST RESULTS: none executed; historical committed gate exits only (P7 check-7c4=0, S10=0)
VALIDATION RESULTS: self-check per WO-P14-D1R2 gate; re-review PENDING
ASSUMPTIONS: source pack copies are faithful (orchestrator-verified manifests); P13 record 013 facts as relayed by the orchestrator; the D1 hand-off's exit report for D1-3 as relayed in record 010
RISKS: X-2, R7 (no continuity control), X-9 (no operator entry points; no governing route), X-10 (lock retention; FAILED→ABANDONED transition not in the pack), X-11 (no mid-putVectors loss evidence), no hard stop on spend; P13 digest form unconfirmed (DP-08)
MANUAL ACTION REQUIRED: human decisions DP-16, DP-20 (including the route question), DP-13 ownership; owner answers Q-P12-*, Q-P13-*, Q-F-1, X-10
BLOCKED-ON OWNER: none for this order; live execution blocked on infra-engineer (P12/P13), storage-engineer, the P8 owner (DP-13), factory-engineer + human (DP-20), human (DP-16)
BLOCKED-ON EVIDENCE: DP-01..DP-09, DP-13, DP-14, DP-16, DP-18..DP-20 NOT READY or NOT GRANTED; DP-15 PENDING
NEXT GATE: WO-P14-CR3 re-review of the new hashes; test-engineer re-check of the affected items; then human acceptance
COMMIT SHA: UNKNOWN (no approved commit)
PLAN CHECKSUM: UNKNOWN
ACCOUNT: UNKNOWN
REGION: UNKNOWN
ENVIRONMENT: UNKNOWN
HEALTH: NOT RUN
SMOKE RESULTS: NOT RUN (fixture tabletop only)
REVISIONS: UNKNOWN
ALARMS: NOT RUN
ROLLBACK: NOT RUN (no prior deployment exists)
```
