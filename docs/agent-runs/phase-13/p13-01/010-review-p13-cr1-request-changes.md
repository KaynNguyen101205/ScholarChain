# Record 010 — Code review P13-CR1: REQUEST_CHANGES

- Date: 2026-11-14. Reviewer: `code-reviewer` (read-only; it wrote nothing). Stored by the orchestrator, condensed; the findings are kept as the reviewer stated them.
- Reviewed candidate: `candidate-manifest-v1.sha256` (SHA-256 `f5a1f2a28c37bf7b34c7ddd87ba340fe66f080230b488c6e6d1f9482a5c1edda`): 23 `scripts/**` files and 19 `tests/scripts/**` files, as they stood after WO-P13-I1R2 and WO-P13-T1R1.
- Orchestrator verification:
  - The reviewer could not hash files, so after the review the orchestrator ran `sha256sum -c` on the manifest: all 42 OK. The bytes reviewed are the manifest bytes.
  - The reviewer read the P10 sources from the working tree, not from git objects. The orchestrator confirmed that `/home/namkhanh/ScholarChain-phase10-services` is at HEAD `632801a496f85dbc75b46c9ab3a3a53ffc7627e4` with no `modules/services` changes, so the reviewer's P10 reading is the 632801a content.
  - Spot check of F-3: `operator_gate.py` near L236–260 names `evidenceLabel` only in the required-key tuple.

## Verdict: REQUEST_CHANGES

### Verified defects (owner `infra-engineer`; negative tests from `test-engineer`)

| ID | Severity | Location | Defect and failure scenario |
|---|---|---|---|
| F-1 | HIGH | `scripts/lib/approval.py:346-349` (also :41-47, schema text, record 006 §4) | The human evidence quotes only `approvalId`, `sourceCommit` and the binding hashes. `approval.json` is supplied by the operator (`deploy.sh:153`). That leaves context, `scope.targets`, `costBounds`, `approvedAt`/`expiresAt` and `approver.*` self-asserted. A re-issued record with fresh times, or with `maxUsd` raised from 1 to 25, passes. The proposed contract therefore does not bind 4 of the 9 HD-3 items to human authority. |
| F-2 | MEDIUM | `scripts/lib/operator_gate.py:156-195, 221-231` | The deploy gate's decisions read `plan-meta.json` and `plan-summary.json`, and neither is bound. Editing `ecsChanges`, `createdAt` or `evidenceLabel` (and recomputing `summarySha256`) yields DEPLOY_ALLOWED for a stale or LOCAL_FIXTURE plan, or for an ECS change with no registry digest. |
| F-3 | MEDIUM | `scripts/lib/operator_gate.py:236-260` | Rollback never checks the deployment record's `evidenceLabel`. A LOCAL_FIXTURE record with a matching approval yields ROLLBACK_ALLOWED, and then `rollback.sh:169` runs `aws ecs update-service`. This contradicts the work-order rule that fixtures never authorize live execution. |
| F-4 | MEDIUM | `scripts/lib/archive_policy.py:79-108, 129-133` (and :121-125) | A symlinked middle directory bypasses the exclusions. Example: `target/p5 -> …/docs/agent-runs/phase-05`, then the item `target/p5/notes.md` is archived. Related LOW: the Phase 5 names (gold/label/ballot/return) are checked only on the last path segment. |
| F-5 | LOW | `scripts/plan.sh:190` | A retried `terraform show` appends to partial output. This fails closed as `MALFORMED_JSON`, which turns a transient error into a failure. |

### Suggestions (not blocking)

- **S-1:** `plan.sh` evidence may land under `docs/agent-runs/**`, and `plan.redacted.json` there is not git-ignored. Its redaction may miss `configuration` constants (not verified).
- **S-2:** `sc_init` does not clear `GIT_DIR`, `GIT_WORK_TREE` and related variables, or replace refs.
- **S-3:** deploy and rollback never compare `costBounds` with anything.
- **S-4:** `tests/scripts/run.sh` has no expected case count.
- **S-5:** V-AN-23 and V-AN-24 do not pin `REASON=ANCESTRY_FACTS_CONTRADICTORY`.
- **S-6:** RETAIN locators are printed unchecked.
- **S-7:** archive verify does not cross-check `PROVENANCE.json` against `SHA256SUMS`.
- **S-8:** `sc_copy_new` reopens the destination by path.

### Checked and found sound (as the reviewer reported)

- Pure validators; no cloud process in dry runs; approval flags refused first in all 9 scripts; bounded timeouts; evidence directories new with mode 700.
- **HD-1:** no test names an operator script; the operator group runs nothing; `cleanup.sh` contains no deletion command.
- **HD-2:** FULL_PASS only when every gate is PASS; the sbt gate uses PIPESTATUS.
- **HD-3 ancestry parsing:** strict `-z` parsing, with modes, renames, symlinks and gitlinks refused.
- **Smoke:** routes, headers, metric line and graph cursor fingerprint all match the P10 source.
- **package/plan:** detailed-exitcode mapping is correct; jar paths come from sbt; LOCAL_IMAGE_ID is kept apart from the registry digest; Scala variant labels are correct.
- **Ownership:** only `scripts/**`, `tests/scripts/**` and `docs/agent-runs/phase-13/` are untracked, and no controlled, build or module file changed.
- **D-5:** design text only.
- The reviewer read all 9 `scripts/*.sh` and all `scripts/lib/*` files in full, plus `run.sh`, `harness.sh`, `meta_cases.sh` and `check_cases.sh`. It read parts of `validators_test.py` and `experiment_cases.sh`, and searched the other test files with grep only.

## Routing

- WO-P13-I1R3 to `infra-engineer`: F-1 to F-5 and S-1, S-2, S-3, S-6, S-7, S-8.
  - F-1 design set by the orchestrator, for later human ratification: the evidence must quote `recordDigest`, the SHA-256 of the canonical JSON (`sort_keys`, `separators=(",",":")`, UTF-8) of the record with `provenance.evidence` removed.
  - F-2: add the `planMetaSha256` binding.
- Then a `test-engineer` order: negative cases for F-1 to F-4, S-4 and S-5, and updates to cases whose contract changed.
- Then the safe suite, the real P10 smoke, `check.sh`, the replay, and a fresh review (P13-CR2) on a new manifest.
