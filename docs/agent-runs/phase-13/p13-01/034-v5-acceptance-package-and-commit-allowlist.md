# Record 034 — Candidate v5: acceptance package and proposed commit allowlist (not staged)

- Date: 2026-11-16. Author: orchestrator.
- This record supersedes the decision part of record 032 and adds the fresh evidence from record 033. Record 032 is left unchanged.
- **Nothing here accepts v5, authorizes or stages a commit, ratifies HD-3, or grants execution authority.**
- v5 is frozen at `93db41d65d310914f4f4f0dbcc50cc3ded57abee73344c80ff3a19afc63e2ae8`. D2 has not started. L1–L3 and the two CR5 wording observations stay **open**.

## 1. The candidate

| Item | Value |
|---|---|
| Candidate | `candidate-manifest-v5.sha256` `93db41d65d310914f4f4f0dbcc50cc3ded57abee73344c80ff3a19afc63e2ae8`: 71 files, 27 under `scripts/**` (infra-engineer) and 44 under `tests/scripts/**` (test-engineer) |
| Composition | v4 `c3e229ebf4bcd41afa5d4372909b67f31f567728ff28c7848fb34d730717f5ff` (60) overlaid with D1 `38c4cfd2db46b333d1588f4bf2b31f2f9414b2c666b70815890eb1496c1624cc` (15): 56 unchanged, 4 changed, 11 added, 0 deleted (record 031 §2) |
| Branch, base | `phase13/automation-local` at `234cc8ccafaa29a6a35791bcc91c0465b687d8df`; the index is empty and nothing is staged |
| Byte integrity | 71/71 OK after the fresh replay (record 033 §3) |
| Reviews of these bytes | P13-CR4 APPROVE: v4 bytes, which equal `v4-snapshot/` 60/60 (record 023). P13-CR5 APPROVE: the D1 bytes and the v4 regression diff (record 030 §4). The two together cover all 71 bytes. **Neither review is human acceptance.** |
| One decision | v5 is accepted or rejected as a whole. v4 needs no separate acceptance. |

## 2. Evidence (fresh vs historical vs lost)

| Area | Status | Where |
|---|---|---|
| Real `sbt check` 6,463 tests, 0 cancelled; N-5 (variable exported and scrubbed); N-6 (decoy cwd untouched) | **FRESH**, this session | record 033 §2; `/home/namkhanh/ScholarChain-p13-evidence/2026-11-16-v5-replay/` (`EVIDENCE-SHA256SUMS` `80b45200b7455da54af3efe57bf57ecb69efddf52ef33e8d3d6203d1d5a979d8`) |
| 727-case script suite | **FRESH** (replay); also historical (record 030 §3) | record 033 §2 |
| P10 fixture smoke (actual units at `632801a…`) | **FRESH**, one run | record 033 §2 |
| `package.sh` jars; plan, experiment and archive behaviour | **FRESH** | record 033 §2 |
| Binding packages A (898 B, `sha256:9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99`) and B (`v1/researcher-profile-v1`, `ix-8v3j1y46`, 861 B, `sha256:ba7619e1f784f2c978e3322cf7270526f438ce335e3a3d5c715b79264962a16e`) | **RE-VERIFIED** (byte tools; record 031 §3). CLI verify = 0 from the historical log (record 029 §4). Not rebuilt. | `/home/namkhanh/ScholarChain-p13-evidence/2026-11-16-b1/` |
| Negative extra-LF case: CLI 3, then wrapper 1, no package | HISTORICAL_LOG_AVAILABLE, plus the absence re-verified | record 031 §3 |
| Mutations: 13 of 14 MB\* killed; MB2b equivalent | HISTORICAL_LOG_AVAILABLE (test-engineer raw log, preserved) | record 031 §4–§5 |
| Replays v2/v3/v4, smoke runs 1–7, worktree check-full1, BF-1 reproduction | **HASH_ONLY_BYTES_LOST**; superseded in function by the fresh v5 replay, but not recovered | records 007–026 |
| v1–v3 candidate bytes (reviewed by CR1–CR3) | HASH_ONLY_BYTES_LOST; superseded intermediates | manifests v1–v3 |

## 3. Open limitations (unchanged in v5)

- **L1–L3:** see record 032 §4 for the table, with paths and lines verified against the v5 bytes.
  - L1: the Scala-2.12 guard is narrower than its documentation.
  - L2: binding branches without tests.
  - L3: a refused `MUT_TMP` leaves a directory behind.
  - All three are Low and open.
- **CR5 wording observations (open):**
  1. Some validator refusals pass their own exit code through: `INPUT_TOO_LARGE` → 4, documented as 1; `INPUT_UNREADABLE` → 2.
  2. "The receipt is the last file written" (`package-binding.sh` help L107). `EVIDENCE.txt` and `steps.log` are appended after it; the statement is true only within `package/`.
- Other open items:
  - CR4 suggestions S-A, S-B and S-C (record 023);
  - residual risks R-1..R-4 (record 027 §4);
  - the scoped blob-hash exception (record 017);
  - BF-1 (D-24).
- **Full `scripts/check.sh`: INCOMPLETE / exit 3.** Every gate that ran passed. shellcheck and the secret scan are not installed, and the P13 baseline has no `infra/terraform/environments/<env>` root.
- **Guarded operator entry points never executed (HD-1):** `deploy.sh`, `rollback.sh`, `run-bounded-pipeline.sh`, `cleanup.sh`.
- **External and integration dependencies:** record 025 (D-01..D-29), plus:
  - **D-30 (new):** P12 Terraform exists at `e5dfa84` (root `infra/terraform/*.tf`) but does not match P13's `environments/<env>` interface (record 033 §4);
  - publication steps 1–7 (record 028 §3, corrected by record 031 §7);
  - no P7 coordinator entry point.

## 4. HD-3 (unratified) and the future publication approval binding

**Three different digests:**
- **Binding raw-byte digest:** `sha256:<hex>` over the exact `binding.json` bytes. P7 computes it and pins it in `run-targets-v2.bindings[].bindingSha256`.
- **Package digests:** bare hex over the tar archive and over `binding-package-manifest.json`. They identify the P13 artifact. P7 never sees them.
- **`recordDigest`:** defined at `scripts/lib/approval.py:21-35` and computed at `:247-255`. It is the hash of the canonical approval record without `provenance.evidence`.

**Current state** (`approval.py:113-122`): actions are `deploy|rollback|cleanup|pipeline|experiment`. `deploy` binds `planSha256`, `planMetaSha256` and `packageManifestSha256`. **That last value is the job-jar package manifest from `package.sh`. No action binds a binding package.**

**Required future binding** (description only; `deploy.sh` and `approval.py` are not modified). A publication approval would need:
- either a new action (for example `publish-binding`), or an extension of `deploy`;
- `bindings` that name, for each target:
  - the binding-package manifest SHA-256;
  - the binding raw-byte `sha256:` value;
  - the locator `{bucket, key}`;
- `scope.targets` = the exact list of `releaseId/logicalIndex` targets;
- `context` = the real account, Region and environment;
- `bindings.sourceCommit` = the reviewed P13 commit, plus the P7 and P12 revisions recorded in the package.

All of these sit inside `recordDigest`, so the committed human evidence would bind them.

**Limit, unchanged** (`approval.py:77-83`): this provides tamper detection and binding, **not human authentication.** It cannot prove that a human wrote the evidence or that the approver is real.

**Decision:** HD-3 ratification and that extension belong to the owner. The implementation would be a later scoped order (infra-engineer), followed by review.

## 5. `zone_prefix` and `LOCAL_PREVIEW`

- **`zone_prefix`: settled by existing contracts, not an owner decision.**
  - P12 README `e5dfa84` L124-127 says empty means the whole bucket.
  - P7 `LogicalNames.scala:53-55, 62, 84` has `join` and accepts an empty prefix.
  - P13 `binding_package.py:340-352` has the same rule and refuses a key that starts with `/`.
  - Actual data: B records `zonePrefix: sc-example`, which equals the P12 output; A records `adv-semantic-context`. Nothing was normalized. The empty branch is untested (L2).
- **`LOCAL_PREVIEW` stays package provenance only.**
  - It is defined for this script (`package-binding.sh:123-125`; `binding_package.py:141`, `:559-560`).
  - It is **not** a project-wide policy and **not** an execution authorization. No gate consumes binding packages today, and live gates refuse non-`REAL_INTEGRATED` inputs (`operator_gate.py:328`, `:350`).
  - **Archive incompatibility, recorded and not bypassed:** `_sclib.py:35` and `archive-evidence.sh:133` accept only `DRY_RUN|LOCAL_FIXTURE|REAL_INTEGRATED`. A `LOCAL_PREVIEW` package therefore cannot be archived under its own label, and it must **not** be relabelled to pass validation.
  - If archival is wanted, the owner decides whether to extend the shared vocabulary, which would be a scoped order with review. Until then, package B stays in the evidence directory with its manifest and receipt.

## 6. Proposed commit allowlist (PREPARED, NOT STAGED)

**Required set:** `docs/agent-runs/phase-13/p13-01/commit-allowlist-proposed.sha256`, SHA-256 `eac7df5cee59679159e2654c0fe9f90b6b996e528ffa58f6a52ce1e9938fe4b5`. It has 120 entries in `sha256sum` format, with full hashes, and can be checked with `sha256sum -c`.

| Group | Count | Content |
|---|---|---|
| `scripts/**` | 27 | candidate v5 (owner infra-engineer) |
| `tests/scripts/**` | 44 | candidate v5 (owner test-engineer) |
| records | 34 | `000`–`033` (human-owned orchestrator evidence) |
| manifests | 6 | `candidate-manifest-v1..v5.sha256`, `delta-d1-binding-packaging.sha256` |
| `gates/baseline/` | 5 | baseline logs cited by records 003 and 005 |
| `v4-snapshot/` (required subset) | 4 | `tests/scripts/run.sh`, `expected-cases.txt`, `mutation/mutate.py`, `mutation/run-mutations.sh`, at their v4 bytes |

**Also proposed, but not hash-listed in that file, because they cannot list their own hashes:**
- this record `034-v5-acceptance-package-and-commit-allowlist.md`;
- `commit-allowlist-proposed.sha256`;
- `commit-allowlist-optional-v4-snapshot-redundant.sha256`.

Their hashes are given with the review record and the handoff.

**Optional set:** `commit-allowlist-optional-v4-snapshot-redundant.sha256`, SHA-256 `2f1f3c142feaf98151df938b9785f101b4697f41281ea9a82d704c7446e0ffeb`. It lists 56 `v4-snapshot/` files.

### Why only 4 `v4-snapshot/` files are necessary

- The cited recovery history (record 029 §2) and P13-CR4 concern the **v4 bytes**.
- 56 of the 60 v4 files are byte-identical to the v5 files at the same paths. This was checked now, all 56 equal, and those v5 files are in the required set.
- Only the 4 changed files need their v4 bytes preserved separately.
- v4 is then fully reproducible from the commit as:
  - the 56 v5 paths;
  - plus `v4-snapshot/` for the 4 changed paths;
  - checked against `candidate-manifest-v4.sha256`.
- Including all 60 instead allows `cd v4-snapshot && sha256sum -c ../candidate-manifest-v4.sha256` as a single command, at the cost of 56 duplicate blobs. This is a convenience choice, not an evidentiary one.

### Evidence-reference closure

- **Inside the commit:**
  - every in-repo path cited by the records: candidate files, manifests v1–v5 and D1, `gates/baseline/*`, `v4-snapshot/` (the required subset; the full 60 only if the optional set is added);
  - records 000–034.
- **Outside the commit (cannot be committed; cited by path plus SHA-256):**
  - `/home/namkhanh/ScholarChain-p13-evidence/2026-11-16-b1/` (binding packages, transcripts, preserved test-engineer logs);
  - `/home/namkhanh/ScholarChain-p13-evidence/2026-11-16-v5-replay/` (fresh replay; `EVIDENCE-SHA256SUMS` `80b45200…79d8`).
- **Lost** (hash only): earlier `/tmp` evidence (§2).
- **Producer commits cited by full SHA:** P7 `5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131` and `1581466181be4eac23bd164497bdb3dd8c1800d6`; P10 `632801a496f85dbc75b46c9ab3a3a53ffc7627e4`; P12 `e5dfa8458ea9fe54e6eecd14130eadbb9590390b`; P8 `3fba7b012be5c8cd7f4ec4578511fa4d8d397a36`. They exist only on local, unpushed branches of the shared object store. Their availability depends on those refs being kept.
- **Excluded:** everything else in the worktree (none present), `.claude/.last-test-run`, and `target/`.

## 7. Genuine owner decisions

1. **Accept candidate v5** (`93db41d6…e2ae8`, 71 files) as local preparation, with L1–L3 and the two CR5 wording observations as open Low items. Or reject it, or require a D2 first (which would change the bytes and need review).
2. **Commit authorization** (separate): approve the 120-entry allowlist plus the 3 self-describing files, and choose whether to add the 56 optional `v4-snapshot/` files.
3. **HD-3:** ratify, amend or reject `scholarchain-approval-v1`, and decide whether to commission the publication-binding extension (§4).
4. **`LOCAL_PREVIEW` archival:** extend the shared label vocabulary, or keep binding-package runs outside `archive-evidence.sh`.
5. **D-03 and D-04:** shellcheck and gitleaks installation.
6. **D-30:** commission reconciliation of the P12 and P13 Terraform layout.

**Not owner decisions:**
- the `zone_prefix` behaviour (§5);
- the exit-code translation for the negative case (documented);
- 13/14 mutations killed (a fact);
- the fresh replay results (observed).
