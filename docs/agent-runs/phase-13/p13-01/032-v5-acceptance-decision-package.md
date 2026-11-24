# Record 032 — Candidate v5: the single acceptance decision package

- Date: 2026-11-16. Author: orchestrator.
- This record prepares a decision. It ratifies, accepts and authorizes nothing.
- v5 is presented as **one** candidate: baseline v4 plus delta D1. A single owner decision covers it; v4 and v5 do not need separate acceptance.
- Acceptance and commit authorization remain **separate** decisions.

## 1. Candidate identity and scope

| Item | Value |
|---|---|
| Candidate | `docs/agent-runs/phase-13/p13-01/candidate-manifest-v5.sha256`, SHA-256 `93db41d65d310914f4f4f0dbcc50cc3ded57abee73344c80ff3a19afc63e2ae8`, 71 files |
| Composition | v4 (`c3e229ebf4bcd41afa5d4372909b67f31f567728ff28c7848fb34d730717f5ff`, 60) overlaid with D1 (`38c4cfd2db46b333d1588f4bf2b31f2f9414b2c666b70815890eb1496c1624cc`, 15): 56 unchanged, 4 changed, 11 added, 0 deleted (record 031 §2) |
| Owners | `scripts/**` (27 files): infra-engineer; `tests/scripts/**` (44 files): test-engineer |
| Location | untracked, in `/home/namkhanh/ScholarChain-phase13` on `phase13/automation-local` at `234cc8ccafaa29a6a35791bcc91c0465b687d8df`. Not committed, merged or pushed |
| Not in the candidate | orchestrator records 000–032, manifests, `v4-snapshot/`, `gates/` logs (human-owned evidence; a commit decision may include or exclude them) |
| Functional scope | `check`, `package`, `plan`, `deploy`, `rollback`, `smoke-test`, `run-bounded-pipeline`, `run-experiment`, `archive-evidence`, `cleanup` (record 024), plus `package-binding` (D1). Operator scripts are authored but **never executed** (HD-1). |

## 2. Evidence: surviving versus lost

Classes and hashes are listed in record 031 §6.

**Surviving and re-verified now:**
- all 71 candidate bytes;
- the v4 snapshot;
- both binding packages and their receipts.

**Surviving as historical logs, not re-run:**
- the real-P7 CLI runs (record 029 §4);
- the v5 suite run at 727/727;
- test-engineer `safe.out` and `mut.out` (13 of 14 mutants killed);
- the CR1–CR5 reports.

**Lost, hash only.** These went with `/tmp` at the restart:
- replay v4: real `sbt check`, 6,463 tests, 0 cancelled; N-5 and N-6 proved with real sbt;
- replays v2 and v3;
- smoke runs 1–7 against the actual P10 units;
- the worktree full-check log;
- the package and plan transcripts;
- the BF-1 reproduction logs.

The records hold their hashes and observations, but the raw logs **cannot be reproduced from the records**. If the owner wants surviving raw evidence for those claims, a fresh v5 disposable-copy replay is needed. That would be a separate work order, with real sbt run under the durable evidence root.

## 3. Review coverage and limitations

- **P13-CR4 APPROVE (record 023)** covers the v4 bytes, which equal `v4-snapshot/`.
- **P13-CR5 APPROVE (record 030 §4)** covers the D1 bytes and the v4 regression diff.
- Neither review is human acceptance.
- **Unresolved items:**
  - L1–L3 (§4).
  - The CR5 suggestions: exit-code pass-through for some validator refusals; the "last file written" wording; P14 should rely on the recorded archive digest; use a fresh P7 clone.
  - CR4's open suggestions: S-A, S-B, S-C (record 023).
  - Residual risks R-1..R-4 (record 027 §4).
  - BF-1 (hadoop-engineer; diagnosed, not repaired).
  - The scoped blob-hash exception (record 017).

## 4. L1–L3 (P13-CR5 findings, record 030 §4)

These are the **P13** findings. They are distinct from P7's own limitations or PD items. None is repaired in v5.

| ID | Finding (source) | Affected path:line (current v5 bytes) | Impact / trigger | Smallest proposed repair | Required verification | Owner | Acceptance consequence |
|---|---|---|---|---|---|---|---|
| L1 | The Scala-2.12 guard is narrower than its documentation (CR5 A.L1) | `scripts/lib/binding_package.py:238-249` (`_2.12` only on a jar basename at `:242`; `.variants/` only under the P7 root at `:246-248`); the over-claim at `binding_package.py:84-85` and `scripts/package-binding.sh:106-107` | An sbt stdout listing a `scala-library-2.12*.jar` or a foreign `…/.variants/…` or `…/scala-2.12/…` directory outside the checkout passes. The real `export storage/Runtime/fullClasspath` is not expected to emit these. | Either narrow the documentation wording, or also refuse `scala-library-2.12*` and `scala-reflect-2.12*`, and any entry containing `/.variants/` or `/scala-2.12/` | New BND cases for each refused form; a mutation that removes the new check; `run.sh --group safe`; delta re-review | infra-engineer (code); test-engineer (cases) | Low. Can be accepted as a known limitation, or repaired as delta D2 before acceptance. Repairing changes the candidate bytes, so v5 would no longer be the reviewed candidate. |
| L2 | Untested branches in the binding script (CR5 A.L2) | `binding_package.py:346-351` (empty `zone_prefix`; key with leading `/` at `:351`); `:284` `CLI_STDERR_NOT_EMPTY`; `:298` `RENDER_NOT_CREATED`; `:306` `CLI_REPORT_PATH`; `:216` `CLASSPATH_BAD_CHARACTER`; `:360-368` `NON_INTEGER_NUMBER`; P12 duplicate keys; `:194-195` `VERSION_ID_PRESENT`. Grep finds none of these reasons in `tests/scripts/cases/binding_cases.sh` (count 0). | Deleting any of these checks keeps BND 64/64 green | Add one BND case per branch, with no production change | The new cases pass on v5, and each fails under a mutation removing its check; COUNTS updated | test-engineer | Low. Test-only delta, so the `scripts/**` bytes stay as reviewed. Acceptable as a known gap, or fixable as D2 (tests only) |
| L3 | A refused `MUT_TMP` leaves a directory behind (CR5 A.L3) | `tests/scripts/mutation/run-mutations.sh:20-22`: `mktemp -d` runs before the inside-repository check, and the exit-2 path does not remove it | `MUT_TMP=<inside repo> bash tests/scripts/mutation/run-mutations.sh` leaves `…/sc-p13-mutation.XXXXXXXX/` in the tree, which makes `sc_git_dirty` true | Canonicalize `MUT_TMP` and check it before `mktemp`, or `rmdir "$BASE"` before `exit 2` | A test case with `MUT_TMP` inside a disposable clone shows nothing remains; `bash -n` | test-engineer | Low. Developer tooling only, not shipped behaviour |

## 5. Gates and dependencies that stay open

- **Full `scripts/check.sh`: INCOMPLETE / exit 3.** shellcheck (D-03) and the secret scan (D-04) are not installed, and there is no Terraform configuration (D-05). `FULL_PASS` is unreachable by design (HD-2).
- **Guarded operator entry points never executed (HD-1):** `deploy.sh`, `rollback.sh`, `run-bounded-pipeline.sh`, `cleanup.sh`. The untested behaviours are listed in `tests/scripts/BLOCKED-OPERATOR-CASES.md`.
- **External and integration dependencies** (record 025):
  - Phase 12 applied outputs (D-05, D-11, D-14, D-17, D-23, D-27; the P12 values used here are LOCAL_PREVIEW);
  - service images and digests (D-12, D-13);
  - deployed smoke inputs (D-19);
  - approved experiment manifests (D-20);
  - archival location (D-22);
  - BF-1 repair (D-24);
  - P7 coordinator entry point and the P8 accepted contract (D-25, D-26);
  - P14 publication authorization (D-28);
  - publication steps 1–7 (record 028 §3).

## 6. Contracts behind the open decisions

### 6.1 HD-3 approval contract and the three different digests

**Binding digest.** `sha256:<64 hex>` over the raw `binding.json` bytes. P7 computes it in `ByteContent.checksum` and pins it in `run-targets-v2.bindings[].bindingSha256` (P7 `1581466`/`5a410da` `GuardedRun.scala:380-388`, `:763-808`). P13 records the same value in the package manifest `member.sha256`.
- A: `sha256:9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99`
- B: `sha256:ba7619e1f784f2c978e3322cf7270526f438ce335e3a3d5c715b79264962a16e`

**Package digests.** Bare hex over the tar archive and over `binding-package-manifest.json`.
- A: archive `c8d51ba598e54cc189e2a9b332673f41b39a2285069aa2f499bdbcd1425aa7a4`, manifest `492a78833db57069b609be1bb3ff5fed515f55f7fb816d332dd2dcdfbbe9abe0`
- B: archive `ba51c693984f75fde4839cd2b953c6b8e04d3e6fc9618ae987c8e492fccd3c9a`, manifest `c78ceadc7fa2efdacd9d99469a2bbd010845cc7b7535e6abe78ea383774aa96d`

These identify the P13 artifact. P7 never sees them.

**Approval record digest (`recordDigest`).** Defined at `scripts/lib/approval.py:21-35` and computed at `:247-255`. It is the lowercase hex SHA-256 of the canonical JSON (sorted keys, `separators=(",",":")`, UTF-8) of the parsed record with `provenance.evidence` removed.
- `approval.py:60-68`: through `recordDigest` the committed human evidence binds every record field except `provenance.evidence`, namely `schemaVersion`, `approvalId`, `action`, `context`, all `bindings`, `scope.targets`, `costBounds`, `provenance.approver`, `approvedAt` and `expiresAt`. The evidence must also quote `approvalId`, `sourceCommit` and every binding hash the action requires.
- `approval.py:113-122`, as it stands: actions are `deploy|rollback|cleanup|pipeline|experiment`. `deploy` binds `planSha256`, `planMetaSha256` and `packageManifestSha256`.
- **`packageManifestSha256` is the job-jar package manifest from `package.sh`, not the binding package.** No action binds a binding-package digest today.

**Not authentication.** `approval.py:77-83` states the contract proves binding and tamper detection only. It cannot prove that a human wrote or committed the evidence, that the approver identity is real, or that the evidence approves rather than merely quotes. Commits are unsigned.

**Genuine decision:**
- ratify, amend or reject `scholarchain-approval-v1`;
- whether to extend it so a P14 publication approval binds the binding-package manifest digest, or the binding `sha256:` values. That would be new contract work, record 028 §3 step 3.

### 6.2 `zone_prefix`: already determined by existing contracts, not an owner decision

| Source | Rule |
|---|---|
| P12 `e5dfa84` `infra/terraform/README.md:124-127` | "`zone_prefix` (the semantic-context prefix as configured: no leading or trailing slash, empty when the zone is the whole bucket) … The complete key joins the configured zone prefix and this P7-relative key" |
| P7 `5a410da` `modules/storage/src/main/scala/scholarchain/storage/common/LogicalNames.scala:53-55` | `def join(prefix, relative) = if (prefix.isEmpty) relative else prefix + "/" + relative`; `:62` `keyFor = PathRules.join(prefix, relative)`; `:84` an empty prefix is accepted |
| P13 `scripts/lib/binding_package.py:340-352` (`locator`) | key == relative key gives zone `""`; key ending in `"/" + relative` gives zone = the prefix; a leading `/` is refused (`:351`) |
| Actual data | The P12 preview entry `v1/researcher-profile-v1` has `zone_prefix` `sc-example`. Receipt and manifest B record `zonePrefix: "sc-example"`, the same key. Package A records `adv-semantic-context`. **No discrepancy, no normalization.** The empty branch has never been exercised by real data and is untested (L2). |

**Consequence:** the empty-prefix behaviour follows P12 and P7 exactly, so it is not an owner decision. Whether to test it before acceptance falls under L2.

### 6.3 `LOCAL_PREVIEW`: effect on readiness and execution

- **Definition:** `scripts/package-binding.sh:123-125` ("LOCAL_PREVIEW … is defined for this script only") and `scripts/lib/binding_package.py:141` (`LABELS = ("LOCAL_FIXTURE","LOCAL_PREVIEW")`).
- **Enforcement:** `binding_package.py:559-560` requires `--p12-preview` mode ⇔ `LOCAL_PREVIEW` (also `package-binding.sh:192-193`). Manifest B records `valuesStatus` "LOCAL_PREVIEW: declaration preview values, not applied Terraform outputs".
- **Shared vocabulary:** `scripts/lib/_sclib.py:35` `LABELS = ("DRY_RUN","LOCAL_FIXTURE","REAL_INTEGRATED")`, and `scripts/archive-evidence.sh:133` refuses any other label. So `archive-evidence.sh` cannot archive a run under the label `LOCAL_PREVIEW`. It would have to use a spec label of `LOCAL_FIXTURE`, which misstates the values.
- **Readiness and execution:** no operator gate consumes binding packages today (record 028 §3: steps 1–2 MISSING). So `LOCAL_PREVIEW` has **no execution effect**: nothing can publish with it.
- Existing live gates refuse non-`REAL_INTEGRATED` inputs, for example `operator_gate.py:328` and `:350` (`FIXTURE_NOT_LIVE`) and the deploy `PLAN_NOT_REAL` check. A future publication gate written in that style would likewise refuse `LOCAL_PREVIEW` packages for live use, but that is not implemented.
- **Genuine decision:** whether to ratify `LOCAL_PREVIEW` as a project-wide label, added to `_sclib.LABELS` and `archive-evidence.sh`, or keep it script-local and define how these runs are archived.

## 7. Genuine owner decisions (only these)

1. **Acceptance of candidate v5** (`93db41d6…e2ae8`, 71 files) as local preparation. The choices:
   - accept as is, with L1–L3 as known Low limitations;
   - require D2 first. If D2 changes `scripts/**`, the candidate bytes change and need another review.
2. **Commit authorization:** separate from acceptance, naming the exact paths and whether records, manifests and `v4-snapshot/` are included.
3. **HD-3:** ratify, amend or reject `scholarchain-approval-v1`, and whether publication approvals must bind binding-package digests.
4. **`LOCAL_PREVIEW`:** project-wide label or script-local.
5. **Tool installation (D-03/D-04):** shellcheck and gitleaks. Without them, full `check.sh` stays INCOMPLETE.
6. **Optional:** a fresh v5 disposable-copy replay with real sbt, to restore raw evidence lost with `/tmp` (§2).

**Not owner decisions:** `zone_prefix` behaviour (§6.2); the exit-code translation (documented; record 031 §3); the 13/14 mutation result (fact; record 031 §4).
