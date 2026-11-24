# Record 031 — Verification of recovered evidence, evidence-availability classes, and addendum to record 028

- Date: 2026-11-16. Author: orchestrator (this WSL session).
- Scope: read-only verification, plus new orchestrator evidence (preserved copies of logs). No build, CLI, test-suite or mutation run was made in this work order. No reviewed script, test, package, receipt or manifest was modified.
- The owner's checkpoint summary was treated as a report to verify, not as evidence.
- **Project Plan:** the referenced path `/Fall 2026 — CS 441/ScholarChain_Project_Plan.md` does not exist on this host. No local copy was found under `/home/namkhanh` (depth ≤3) or `/mnt/c/Users/PC` (depth ≤5). The plan was therefore not read, and nothing here is attributed to it.

## 1. Identity (checked now)

| Item | Result |
|---|---|
| Root / branch / HEAD | `/home/namkhanh/ScholarChain-phase13`, `phase13/automation-local`, `234cc8ccafaa29a6a35791bcc91c0465b687d8df` |
| Tracked changes | none (`git diff --stat HEAD` empty); 14 untracked top-level entries |
| `candidate-manifest-v4.sha256` | SHA-256 `c3e229ebf4bcd41afa5d4372909b67f31f567728ff28c7848fb34d730717f5ff`, 60 entries |
| `delta-d1-binding-packaging.sha256` | SHA-256 `38c4cfd2db46b333d1588f4bf2b31f2f9414b2c666b70815890eb1496c1624cc`, 15 entries |
| `candidate-manifest-v5.sha256` | SHA-256 `93db41d65d310914f4f4f0dbcc50cc3ded57abee73344c80ff3a19afc63e2ae8`, 71 entries |
| `v4-snapshot/` vs v4 manifest | **60/60 OK**; the snapshot holds exactly 60 files |
| The 4 recovered files vs their v4 pins | **4/4 equal**: `tests/scripts/expected-cases.txt` `f4eb7ea3d2213b22a122d411ecb84ceb74ca5041a65bd190b9365b35ffbc5a38`, `tests/scripts/mutation/mutate.py` `6840011b1d95450fa4cfa0d1b763342f5a4dd0cec50251f432d9e43cb9d5abc6`, `tests/scripts/mutation/run-mutations.sh` `751fe15b10abdc9c24b4a803431b75cd597d68ff7cca88e5940d48385df47a3b`, `tests/scripts/run.sh` `5156985ebf91cdb5f14159bf4a72ace9ac978ee59defb0c871947f79d10d5347` |
| Worktree vs D1 | **15/15 OK** |
| Worktree vs v5 | **71/71 OK** |
| Worktree vs v4 | 56 OK; 4 differ: exactly the 4 files D1 changes. The worktree is v5, not v4. v4 is reproduced only from `v4-snapshot/`. |
| Reviewed bytes vs current | P13-CR4 reviewed v4 = `v4-snapshot/` (60/60). P13-CR5 reviewed D1 = the worktree (15/15, also confirmed right after CR5 in record 030). No candidate file has changed since. |

The recovery restored **source bytes only** (record 029 §2). It does not restore any lost execution log.

## 2. Composition: v5 = v4 overlaid with D1 (by path and content)

The computation: `v5 == {**v4, **D1}` is true. No path was deleted. No D1 entry repeats a v4 hash.

- **Unchanged from v4:** 56 paths, carried into v5 byte-identically.
- **Changed (path in v4 and in D1):** 4. Diffs against `v4-snapshot/`:
  - `tests/scripts/run.sh` `5156985e…` → `c221d0f098bf3f2a3e289250ff52543c51c1379633d5e6236758fe3c36dedfe5`: adds `binding` to the `--only` help list and the lines `want binding && binding_cases`.
  - `tests/scripts/expected-cases.txt` `f4eb7ea3…` → `9f0dbe8a5425a20127c1ad9a3dfc81011c70fc2f03d3d6188db094145d8286a1`: adds the `binding BND- 64` line and its comment; total 663 → 727.
  - `tests/scripts/mutation/mutate.py` `6840011b…` → `05cad6893fbdc727860c4bde579999a1e9b41a382e51df0fdb31e3d1fbbb4d14`: 42 lines added, 0 removed (constants `B` and `BP`, plus mutations MB1–MB13 and MB2b).
  - `tests/scripts/mutation/run-mutations.sh` `751fe15b…` → `3354771c748ee561bd97ad2a619409e2aeadad5ce4ca6ac1f255bb6587dbd271`: a comment, and `BASE=$(mktemp -d "${MUT_TMP:-/tmp}/…") || exit 2; BASE=$(cd "$BASE" && pwd -P)` replacing the fixed `/tmp` path.
- **Added (D1 only):** 11.
  - `scripts/package-binding.sh` `379bddbdb00b2cdbeaf7c0fcca0bb524459e7b90daa8bc62e92e01eb0de01893`
  - `scripts/lib/binding_package.py` `f29a06b6c5a5c608149e85e137532c174ce4abf41a55aa870c4e5a71147cde81`
  - `tests/scripts/cases/binding_cases.sh` `5b84762828c0dd31231c240b948532934ccba45037b75224597c80df9ce11889`
  - `tests/scripts/lib/bnd_fixture.py` `642623182f1b7586d91aa5365a84832094174ec70f7bb4cec7106110b7f97bad`
  - `tests/scripts/lib/java_stub.py` `5eb36d453675839093d0e18cb3891606508d6ad43f42340675e97493680af0fe`
  - `tests/scripts/lib/stubs/java-binding` `4e3e1df4e8b17a946b325158f443e517cda810d96b8f6529e15620ca429c01c0`
  - `tests/scripts/lib/stubs/python3-tamper` `c8e96141149610f63b67b9a8b4aa27edb0d7fea9702a82025aef582d863ee062`
  - `tests/scripts/lib/stubs/sbt-binding` `b6bf97be24a55c6cebba1a3453f9532541195b185573bc052ae8061d55506baa`
  - `tests/scripts/fixtures/p7-cli-7c5/render-input.json` `3f76b327233a77d06b1b18aa9619cb1794613187db09d299bb6f610a85f9db5c`
  - `tests/scripts/fixtures/p7-cli-7c5/binding.json` `9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99`
  - `tests/scripts/fixtures/p7-cli-7c5/binding-extra-lf.json` `af3ffdd1f682043be31c0e489f448d5d613176704439385a37d07034f4960aea`
- **Deleted:** none.

## 3. Package handoffs (checked now with byte tools only; no CLI run)

Evidence root: `/home/namkhanh/ScholarChain-p13-evidence/2026-11-16-b1/evidence/package-binding/`. All three run directories exist.

| Check | A. P7 fixture `20261116T180442Z-4ee63913` | B. P12 LOCAL_PREVIEW `20261116T181119Z-7ac898b0` |
|---|---|---|
| Archive | `package/binding-package.tar`, one member `binding.json`, type REGTYPE, mode 0644, mtime 0, uid/gid 0. File SHA-256 equals the manifest's `archive.sha256` | same layout; equals the manifest |
| Member bytes (python `tarfile`, raw) | **898 bytes, `sha256:9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99`** | **861 bytes, `sha256:ba7619e1f784f2c978e3322cf7270526f438ce335e3a3d5c715b79264962a16e`** |
| Member equals standalone `package/binding.json` | yes | yes |
| Comparison with the referenced source | equal to `git show 5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131:docs/agent-runs/phase-07/phase-7c/gates/cli-7c5/binding.json` | parses equal to `binding_input` of key `v1/researcher-profile-v1` in `git show e5dfa8458ea9fe54e6eecd14130eadbb9590390b:infra/terraform/examples/v0-serving-v1-preparing.output.preview.json` |
| Target | releaseId `adv-release-1`, logicalIndex `topic-institution-summary-v1`, index `adv-tool-topic-v1` | releaseId **`v1`**, logicalIndex **`researcher-profile-v1`**, index **`ix-8v3j1y46`**; vector bucket `example-sc-vectors` |
| Locator (manifest; equals the preview's `binding` for B) | `adv-local-bucket` / `adv-semantic-context/vector-index-bindings/v2/bucket=adv-guarded-vector-bucket/index=adv-tool-topic-v1/binding.json` (zonePrefix `adv-semantic-context`) | `example-sc-semantic-context` / `sc-example/vector-index-bindings/v2/bucket=example-sc-vectors/index=ix-8v3j1y46/binding.json` (zonePrefix `sc-example`) |
| Producers in the manifest | p7.revision `5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131`; p12 null | p7.revision `5a410da…`; p12.revision `e5dfa8458ea9fe54e6eecd14130eadbb9590390b`, blob `5c65907e5f3253af45307a3519b12560b68b353c`, previewSha256 `d92e7b66f0df01f963b477f7c6cb9945d95051b1c2dffc52c695d5f8ceca28f3`, valuesStatus "LOCAL_PREVIEW: declaration preview values, not applied Terraform outputs" |
| P13 content pins (`p13Source`) | HEAD `234cc8c…`, dirty=true. All 7 pinned files (`package-binding.sh`, `common.sh`, `binding_package.py`, `_sclib.py`, `new_file.py`, `tree_state.py`, `repo_gates.py`) equal the current v5 bytes | same |
| Receipt | `package/handoff-receipt.txt` exists, first line `HANDOFF_READY`, SHA-256 `a3c2bfeb9035cf165946e57361796fbf4ac1dd92817c5425edbe17d135a9511f` | exists, `HANDOFF_READY`, `e387e4504ff032dcd651b2fcc085f7b9957eab30f4666f1750915f9c5fb60354` |

**Negative case** (`20261116T181024Z-f7ef462a`, the 899-byte extra-LF binding):
- From historical logs that still exist:
  - `cli/verify.exit` = **3** (P7 CLI).
  - `cli/verify.stderr` "verify: INVALID … bytes=899 sha256:af3ffdd1…".
  - `steps.log` `verify FAIL p7-exit=3`, then `finish FAIL exit=1 … no package, no receipt`.
  - Transcript `b-extra-lf.txt` `# exit: 1` (the wrapper).
- Checked now: the directory has no `package/` and no receipt.
- **The exit translation is documented and intended:** `package-binding.sh --help` L103–105 says "any non-zero sbt, render or verify exit (P7: 2 usage, 3 invalid binding, 4 I/O, 5 output conflict, or any other) stops the run with exit 1 … the P7 exit code is in the step marker (p7-exit=N) and in cli/<call>.exit". CR5 confirmed this.
- **Two unresolved wording conflicts** (CR5 suggestions, not on this path):
  - some validator refusals pass their own code through (`INPUT_TOO_LARGE` → 4, documented as 1);
  - "The receipt is the last file written" (L107) is false for `EVIDENCE.txt` and `steps.log`, which are appended afterwards. It is true within `package/`.
- `HANDOFF_READY` means a local package passed every P13 check. **It is not a publication authorization.**

## 4. Mutation survivor MB2b (read now)

- **Mutation** (`tests/scripts/mutation/mutate.py:87`): in `scripts/package-binding.sh`, replace `[ -n "${CP//[[:space:]]/}" ] || fin 1 classpath "classpath-empty` with `true || …`. This removes the shell's empty-classpath check at `package-binding.sh:364`.
- **Why it cannot fire:**
  1. Before L364, `binding_package.py classpath` (`:207-208`) already refuses empty or whitespace stdout (`CLASSPATH_EMPTY`), and also anything that is not one LF-terminated line without whitespace (`:209-216`).
  2. `package-binding.sh:361-362` require the file's SHA-256 to equal the validated bytes' digest before `CP=$(<file)` (L363). L365 re-hashes the read value.
  3. So `CP` can only hold the validated non-empty line, and L364 can never refuse. MB2b is an **equivalent mutant**.
- **Residual limit:** L364 is a redundant second line of defence. Its removal is not detectable by any test, so the suite cannot protect it from deletion. The behaviour it guards stays protected by the validator, which MB2 tests and kills.
- **Count:** **13 of 14 MB\* mutations killed** (MB2b survived); the M0-none control passes 64/64. This is stated as is, not as 14/14.
- **Source:** the test-engineer's own log `mut.out` (raw, preserved now; §5).

## 5. New orchestrator evidence (this work order)

- Preserved copies of the test-engineer's T1B logs, which survived only in volatile `/tmp`.
- Location: `/home/namkhanh/ScholarChain-p13-evidence/2026-11-16-b1/test-engineer-t1b-logs/` (copied with `cp -p`, unmodified):

| File | SHA-256 | Content |
|---|---|---|
| `mut.out` | `6e3558c5b63216aa4b9e66afd837707437d1dcbff42f6dc7d64c8f2c26b2569d` | 15 blocks: M0 control, then MB1–MB13 with MB2b. Every MB except MB2b has fail ≥ 1. |
| `MB2b-shell-empty-check-removed.out` | `b4387f050ea17448ffaa6f61c1428e0ffa11f862905002646d375ef26daa2d19` | `COUNTS 64/64`, `TOTAL pass=64 fail=0` |
| `MB2b-shell-empty-check-removed.diff` | `1bc2e9fc1066e165696793197a9a79cd5c4df71eaf51b2a29f1dcb014d2e2d03` | the mutant diff record |
| `safe.out` | `4e313e098439bbbf6cd26c4c37e39f92c6a5c6cf5d6dc6900a462c6b100521dc` | test-engineer full safe run: `COUNTS expected=727 observed=727`, `TOTAL pass=727 fail=0` |
| `SHA256SUMS` | (lists the four above) | |

## 6. Evidence-availability classes

| Claim | Class | Basis |
|---|---|---|
| v4 bytes (60) and v5 bytes (71); D1 composition | **AVAILABLE_AND_REVERIFIED** | §1–§2, checked now |
| Packages A and B: member bytes, digests, locators, producers, pins, receipts | **AVAILABLE_AND_REVERIFIED** | §3, byte tools now |
| P7 CLI `verify` = 0 on A and B, and render CREATED | **HISTORICAL_LOG_AVAILABLE** | transcripts `a-fixture.txt` `2e1f6ace…beb2a`, `c-p12-v1-researcher-profile.txt` `d6e956a2…d411`, `orchestrator-verify.txt` `dab1da47…1976` (record 029 §4); hashes re-checked now; not re-run |
| Negative case: CLI 3, wrapper 1, no package | **HISTORICAL_LOG_AVAILABLE** for the exit codes (`b-extra-lf.txt` `2444de38…dfd5`, `cli/verify.exit`); **AVAILABLE_AND_REVERIFIED** for "no package, no receipt" | §3 |
| Suite 727/727 on v5 | **HISTORICAL_LOG_AVAILABLE** | orchestrator transcript `script-suite-v5.txt` `2886abf7fac86e360622dc4a91d85e4be7ab9e936fb38ec183c1b88652846e6d` (record 030 §3), plus test-engineer `safe.out` (§5); not re-run |
| Mutations 13/14 (MB2b equivalent) | **HISTORICAL_LOG_AVAILABLE** (test-engineer raw log, preserved now). Not orchestrator-executed. | §4–§5 |
| Code reviews CR1–CR5 verdicts | **HISTORICAL_LOG_AVAILABLE** | reviewer reports stored in records 010/014/019/023/030 and in the subagent transcripts. Byte identity re-checked now for CR4 (v4-snapshot) and CR5 (D1). |
| Replays v2, v3, v4 (incl. real `sbt check` 6,463 tests, N-5/N-6 proof), worktree check-full, smoke runs 1–7, package.sh, plan/experiment/archive transcripts, pre-restart B1 runs | **HASH_ONLY_BYTES_LOST** | lost with `/tmp` at the restart. Only the hashes in records 007–026 and 029 remain. |
| BF-1 diagnosis reproduction logs (record 005) | **HASH_ONLY_BYTES_LOST** | `/tmp` |
| P13-01 human acceptance of v4 or v5; commit | **MISSING** (not given) | |
| Owner checkpoint summary in this work order | **OWNER_REPORTED_UNVERIFIED** until §1–§4. Each item now matches, with the qualifications in §3 and §4. | |
| Full `check.sh` verdict | **HASH_ONLY_BYTES_LOST** for the last run (record 026, INCOMPLETE/exit 3). The verdict cannot change while shellcheck, the secret scan and Terraform are absent. | |
| Conflicts found | none on identities or digests; two wording conflicts (§3) | |

## 7. Addendum to record 028 (record 028 is not edited)

1. **Correction (CR5 L4).** Record 028 §3 says P14 publication is reachable without a constitutional change "only if it is implemented inside `scripts/deploy.sh`" (or a helper it calls). Under `guard-dangerous.sh:305`, `deploy-engineer` may run any of `deploy|smoke-test|rollback|run-bounded-pipeline|archive-evidence`, plus any helper those scripts call (guard limit G-6). The conclusion is unchanged: a **new** separate entry script would need a constitutional change, `factory-engineer` plus human ratification.
2. **Status update.** Record 028 §4 listed WO-P13-B1 as "in progress". The evidence in records 029–030 and §1–§5 above supports:

   **"WO-P13-B1 local packaging complete."**

   That covers implementation, failure-path tests (BND 64/64, suite 727/727), independent real-P7 verification (historical log), packaged bytes re-verified now, and review P13-CR5 APPROVE.

   This is a work-order result only. It is **not**:
   - human acceptance of v5;
   - Phase 13 completion;
   - deployment, publication, promotion, or coordinator execution;
   - a full check. `scripts/check.sh` stays **INCOMPLETE / exit 3** (shellcheck, secret scan and Terraform pending).
3. **Publication path unchanged.** Steps 1–7 of record 028 §3 stay MISSING, PROPOSED or BLOCKED. The coordinator has no P7 main-source entry point.
