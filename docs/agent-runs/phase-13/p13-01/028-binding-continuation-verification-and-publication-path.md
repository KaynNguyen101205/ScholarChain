# Record 028 — Binding packaging continuation: session verification, pinned producers, read-only publication-path inspection

- Date: 2026-11-15. Author: orchestrator.
- **Scope of the continuation instruction.** It authorizes local packaging and verification and a READ-ONLY inspection of the publication path. It does not authorize accepting v4, committing, ratifying HD-3, installing anything, cleanup, publication, or calling AWS or a provider.

## 1. Session verification (observed)

| Item | Observed |
|---|---|
| Root / HEAD / branch | `/home/namkhanh/ScholarChain-phase13`, `234cc8ccafaa29a6a35791bcc91c0465b687d8df`, `phase13/automation-local` |
| Status | Untracked only: `docs/agent-runs/`, `scripts/*`, `tests/scripts/` |
| Candidate v4 | `sha256sum -c candidate-manifest-v4.sha256` gives all 60 OK. The manifest hash is `c3e229ebf4bcd41afa5d4372909b67f31f567728ff28c7848fb34d730717f5ff` (unchanged). |
| Background shells of this session | **Two stale waiters**: PID 2595239 (started 2026-11-14 10:04 local) loops `while pgrep -f "Race 300"; sleep 5`, and PID 2662017 (10:07 local) loops `while pgrep -f "Race2 "; sleep 5`. Both were left by the BF-1 diagnosis (record 005). No `Race` process exists. Each `pgrep -f` matches its own waiter's command line, which contains the pattern, so neither loop can ever end. They only sleep. **Not terminated** (no authorization); a human may kill those two PIDs. |
| Other processes | sbt and java PIDs 4108185/4108186/4108809 and a `sleep 10` waiter (PID 4122879) run with working directory `/home/namkhanh/ScholarChain-phase06-integration`. They belong to another session's Phase 6 work and were not touched. |
| Active producer checkouts (preserved, read only) | P12: `/home/namkhanh/ScholarChain` at `e5dfa84` [phase-12-terraform-local], 178 untracked entries. P7: `/home/namkhanh/ScholarChain-phase07-storage` at `5a410da` [phase-07-storage-local], clean. Neither was modified. |
| Isolated P7 build location | `scratchpad/p7-5a410da`: `git clone --no-hardlinks --no-checkout` of this repository, then checkout of `5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131`. Clean tree. |

## 2. Pinned producers (read from Git objects)

### P12 `e5dfa8458ea9fe54e6eecd14130eadbb9590390b`

- Commit subject "phase-12: add reviewed local Terraform vector targets". Parent `230422145a660b03444128554724a0e8b9c8239e`. Branch `phase-12-terraform-local`; not on origin.
- Preview file `infra/terraform/examples/v0-serving-v1-preparing.output.preview.json`: 20,342 B, SHA-256 `d92e7b66f0df01f963b477f7c6cb9945d95051b1c2dffc52c695d5f8ceca28f3`.
  - It has 10 targets keyed `releaseId/logicalIndex`: v0 and v1 × 5 logical indexes.
  - Vector bucket `example-sc-vectors`; binding bucket `example-sc-semantic-context`; zone prefix `sc-example`.
  - **These are LOCAL_PREVIEW values, not applied outputs.**
- `infra/terraform/examples/v0-serving-v1-preparing.tfvars.json`: 6,027 B, SHA-256 `ab5ccd0f990ec975313203a3b048630aaea9608d76154e4fd9719203cc0b8ccc`. It sets `load_release_id: "v1"` and `reader_release_ids: ["v0"]`. The account `111122223333` is fictional.
- **Selected V1 target: `v1/researcher-profile-v1`**, i.e. releaseId `v1`, logicalIndex `researcher-profile-v1`, index `ix-8v3j1y46`, locator `example-sc-semantic-context` / `sc-example/vector-index-bindings/v2/bucket=example-sc-vectors/index=ix-8v3j1y46/binding.json`.
  - Why this target: the scenario's load release is v1 (`load_release_id`), and the P12 README's worked example (L165) is "V1 index `ix-8v3j1y46` = researcher-profile-v1".
  - It was chosen explicitly, not as the first entry. The other four V1 targets are out of this run's scope and are not claimed.

### P7 `5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131`

- Commit subject "phase-07 storage-engineer: add binding render and verify tool". Parent `1581466181be4eac23bd164497bdb3dd8c1800d6`.
- Human acceptance (local) and commit authorization are recorded in P7 record 061.
- The CLI `scholarchain.storage.vectors.IndexBindingTool`:
  - `render`: decodes with `IndexBinding.decode`, self-checks with `parse`, and creates the output only via a temp file plus hard link. Identical existing bytes give exit 0 UNCHANGED. Different bytes give exit 5, and the old file is preserved.
  - `verify`: `parse` on the raw bytes.
  - Exit codes 0, 2, 3, 4, 5. Reports are `bytes=N sha256:<hex>`.
- Fixtures (`docs/agent-runs/phase-07/phase-7c/gates/cli-7c5/`):

  | File | Size | SHA-256 |
  |---|---|---|
  | `render-input.json` | 843 B | `3f76b327233a77d06b1b18aa9619cb1794613187db09d299bb6f610a85f9db5c` |
  | `binding.json` | 898 B | `9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99` |
  | `binding-extra-lf.json` | 899 B | `af3ffdd1f682043be31c0e489f448d5d613176704439385a37d07034f4960aea` |

- Fixture locator, from P7 records 054, 058 and 059: `adv-local-bucket` / `adv-semantic-context/vector-index-bindings/v2/bucket=adv-guarded-vector-bucket/index=adv-tool-topic-v1/binding.json`.
- P7's own `commands.md` used `CP=$(sbt … | tail -1)`, which is unchecked. P13 does not reuse it, and it does not reuse the archived `classpath.txt`.
- **No main-source entry point for `GuardedRunCoordinator.execute`.** The only `def main` in `modules/storage/src/main` at `5a410da` is `IndexBindingTool.scala:54`. The coordinator class is at `GuardedRun.scala:312` and `execute` at `:654`.

### Historical P7 coordinator evidence (attributed, not P13 execution)

- P7 record 060 §4 shows the CLI-rendered `binding.json` is byte-identical to the file seeded at the locator in the P7 final-gate run (records 054/058). With **fake ports**, that run gave `execute` → Published with stored `bindingSha256` `sha256:9e8b2779…0f99`. The extra-LF item gave `TargetsRefused` before dispatch.
- That is P7 evidence on fake ports. It is not P13 execution and not AWS.

## 3. Publication-path inspection (READ-ONLY; current candidate v4 bytes)

`scripts/deploy.sh` (SHA-256 `620dd53e9ee12bdbcbd66f6fb1c24520979f80d77a3b6c03b68dff31967a6cf3`, 295 lines) is an approved operator command (guard `check_operator`, `guard-dangerous.sh:305`).

Its whole live path is: preflight (`:132-147`); source/dirty (`:151-160`); copy inputs (`:162-179`); approval facts (`:182-184`); `operator_gate.py deploy` (`:187-206`, binding plan, plan-meta and package manifest only); identity check `aws sts` (`:225-229`); re-check dirty and HEAD (`:231-232`); `terraform init` (`:235-239`); ECS revisions before (`:241-262`); `terraform apply` of the copied plan (`:265-271`); ECS revisions after, plus deployment record (`:274-290`); smoke PENDING (`:293`).

**It contains no binding operation.** A grep of `scripts/**` for `put-object`, `s3api`, `if-none-match`, `binding.json`, `bindingSha256`, `run-targets`, `GuardedRun`, `coordinator` and `IndexBinding` finds no binding publication code.

| # | Operation | Where today | Status | Owner |
|---|---|---|---|---|
| 1 | Receive the binding package | `deploy.sh` takes `--plan-dir` and `--package-manifest` (job jars) only (`:15`, `:162-179`). No binding-package input. | **MISSING** | infra-engineer (P13 authors; extend `deploy.sh`) |
| 2 | Validate the package manifest and the packaged binding (P7 `verify` on the extracted bytes, digest equal to the manifest) | Implemented for **packaging** only by the new P13 packaging delta (WO-P13-B1, record 029 to follow). On the deploy side there is nothing. `operator_gate.py deploy` (`:190-206`) checks plan, plan-meta and package manifest, not bindings. | **MISSING** on the publication side; packaging-side check pending WO-P13-B1 | infra-engineer |
| 3 | Approval bound to the binding package | `approval.py:113-122`: actions `deploy\|rollback\|cleanup\|pipeline\|experiment`. `deploy` binds `planSha256`, `planMetaSha256`, `packageManifestSha256`. **No binding-package digest is bound.** | **MISSING** (contract extension; needs HD-3 ratification) | infra-engineer (proposal); human (ratify) |
| 4 | Publish exact bytes create-only (for example `s3api put-object --if-none-match '*'`) to the P12 binding locator | Not present. P12 README (`e5dfa84`, L222, L238) states the intended P14 rule. P12 declares a `publisher` role (tfvars `role_arns`), but its outputs are LOCAL_PREVIEW and not applied (D-27). | **MISSING** (P13 must author it); execution is **P14**, under separate authorization | infra-engineer (author); deploy-engineer (P14 executes) |
| 5 | Read back; compare bytes and `sha256:` with the package | Not present | **MISSING** | infra-engineer |
| 6 | On conflict, preserve the old object and fail. On an unreadable or unverifiable outcome, fail closed. Identical verified bytes mean reuse. | Not present. Design only: record 006 §6, the HQ consultation reply, and P12 README L222/L238. P7's own `IndexBindingTool.render` implements the same rule for **local files**. | **PROPOSED** (design) | infra-engineer |
| 7 | Call the coordinator only after every required binding is verified | No P13 script calls it. `run-bounded-pipeline.sh` live always ends PENDING (`:6-7`, `:38`; D-07..D-11). P7 has **no main-source coordinator entry point**. P7's own `execute` re-reads each binding and pins its raw-byte digest (`GuardedRun.scala:763-808`). | **BLOCKED** (no entry point) and **MISSING** in P13 | storage-engineer (P7 entry point); infra-engineer (P13 wiring) |

### Three different "publications"

1. **Binding publication** (P14, before load): create-only write of the reviewed binding bytes to the P12 locator. Steps 4–6.
2. **Loaded-run publication** (P7 coordinator): the ledger transition to PUBLISHED and the create-only run pointer, after the guarded load (`GuardedRun.scala`; STORAGE.md "Guarded run"). Nothing in P13 invokes it.
3. **Serving promotion**: switching readers to a release. In P12 the `reader_release_ids` variable governs IAM read scope. It is a separate decision and is not authorized; P13 has no script for it.

### Guard and ownership facts (quoted, current)

- `guard-dangerous.sh:251`: `rule_separated "${SCRIPT}(deploy|run-bounded-pipeline)\.sh" "running a live deployment or pipeline script by $WHO" "live execution belongs to the operator role" "deploy-engineer, after human approval"`. This applies to everyone except `deploy-engineer`.
- `guard-dangerous.sh:305`: `deploy-engineer) scripts='deploy|smoke-test|rollback|run-bounded-pipeline|archive-evidence' ;;`
- `guard-dangerous.sh:309-310`: anything else gives `block … "$AGENT may run one plain command at a time: approved scripts ($scripts) or the read-only git forms in docs/agents.md, with no shell metacharacters"`.
- Arguments must match `script_arg='^[A-Za-z0-9_./:=@+,-]+$'` (`:291`).
- **Concrete effect.** `deploy-engineer` can run `scripts/deploy.sh` with plain arguments. It **cannot** run any other script, including a new `scripts/package-binding.sh` or a hypothetical `scripts/publish-binding.sh`. Therefore:
  - P13 packaging runs outside the operator role, which is correct because it is P13 work.
  - P14 publication is reachable without any constitutional change **only if it is implemented inside `scripts/deploy.sh`**, or in a helper that `deploy.sh` calls (the guard does not inspect inner commands, G-6). A separate publication entry script would need `factory-engineer` to change the operator list with human ratification.
- **No constitutional change is proposed here.**

## 4. Next

- WO-P13-B1 (infra-engineer, packaging delta) is in progress. Test coverage and review follow.
- Publication steps 1–7 stay MISSING or PROPOSED in this continuation. Authoring them inside `deploy.sh` needs a separate P13 work order. Executing them is P14 and needs human authorization.
