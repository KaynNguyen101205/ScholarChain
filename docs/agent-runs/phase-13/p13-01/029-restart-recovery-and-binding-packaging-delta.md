# Record 029 — Workstation restart, v4 snapshot recovery, WO-P13-B1 binding packaging delta and orchestrator verification

- Date: 2026-11-16. Author: orchestrator.
- Human instruction: resume from record 028. The instruction does not accept v4, authorize a commit, install, clean up, publish, or run Terraform, AWS or the coordinator.

## 1. State after restart (observed)

- Root `/home/namkhanh/ScholarChain-phase13`, branch `phase13/automation-local`, HEAD `234cc8ccafaa29a6a35791bcc91c0465b687d8df`. Only untracked paths.
- **No jobs survived.** The two stale BF-1 waiters (record 028 §1) are gone with the restart.
- **The session scratchpad under `/tmp` was cleared.** Lost: all scratch evidence (replay copies v2–v4, smoke and check transcripts, the record 028 isolated P7 clone, and the pre-restart B1 run directories). The records keep every hash. **The artifacts themselves are no longer available.**
- Later records: none after 028.
- Partial WO-P13-T1B artifacts: new `tests/scripts/cases/binding_cases.sh`, `tests/scripts/fixtures/p7-cli-7c5/*`, `tests/scripts/lib/{bnd_fixture.py,java_stub.py}`, `tests/scripts/lib/stubs/{java-binding,python3-tamper,sbt-binding}`. The four v4 files `tests/scripts/run.sh`, `expected-cases.txt`, `mutation/mutate.py` and `mutation/run-mutations.sh` were edited in place.

## 2. Snapshot-preservation failure and recovery

- **Failure (orchestrator):** I routed WO-P13-T1B, which edits reviewed v4 test files in place, without first copying the v4 bytes into `docs/agent-runs/**`. After the restart wiped `/tmp`, the replay copies that held them were gone too.
- **Recovery:**
  - Source: the T1B subagent transcript (`…/subagents/agent-aff57a6aa2a54fcb2.jsonl`).
  - Every change it made to the four files is recorded there: 5 successful `Edit` tool calls (run.sh ×2, expected-cases.txt ×1, mutate.py ×2) and one Bash/python replacement on run-mutations.sh with two exact `old`/`new` strings.
  - These were reversed into a staging copy, never in place.
  - **All four results match the v4 pins exactly** (`sha256sum -c` against `candidate-manifest-v4.sha256`: 4/4 OK).
- **Snapshot:** `docs/agent-runs/phase-13/p13-01/v4-snapshot/` now holds all 60 candidate-v4 files: 56 copied from the worktree and 4 recovered. Checked with `sha256sum -c ../candidate-manifest-v4.sha256`: **60/60 OK**.
- Candidate v4 (manifest `c3e229eb…f5ff`) therefore stays exactly reproducible, as does the bytes basis of P13-CR4 APPROVE and replay v4. The worktree copies of those four files are now the T1B delta.

## 3. WO-P13-B1 report (infra-engineer, condensed)

```text
STATUS: COMPLETE
FILES CREATED: scripts/package-binding.sh (0755) 379bddbdb00b2cdbeaf7c0fcca0bb524459e7b90daa8bc62e92e01eb0de01893
               scripts/lib/binding_package.py      f29a06b6c5a5c608149e85e137532c174ce4abf41a55aa870c4e5a71147cde81
FILES MODIFIED: none (no v4 file changed; deploy.sh untouched)
TEST RESULTS: safe group COUNTS 663/663, TOTAL pass=663 fail=0; real runs (a) 0, (b) 1, (c) 0
```

- **Classpath rule** (`binding_package.py classpath`):
  - sbt's own exit status must be 0 first. stdout and stderr go to separate files.
  - stdout must be one non-empty UTF-8 line ending in a single LF, with no CR, whitespace or control characters, at most 1 MiB.
  - Entries must be absolute, normalized, unique, not symlinks, and existing directories or `*.jar` files.
  - Inside the P7 checkout there must be exactly `modules/storage/target/scala-3.*/classes` and `modules/core/target/scala-3.*/classes`.
  - Scala boundary: no `.variants/` and no `_2.12` entry.
  - The classpath file's hash is re-checked before java runs.
  - There is no `| tail -1`, and the archived P7 `classpath.txt` is never read.
- **Java:** JDK 17 `java -cp` runs as an external process, with `SCHOLARCHAIN_*`, `JAVA_TOOL_OPTIONS`, `_JAVA_OPTIONS` and `JDK_JAVA_OPTIONS` scrubbed. No sbt `runMain`.
- **Modes:** `--input` (P7 `render` into a new file), `--binding` (packaged as is, never re-rendered), `--p12-preview` (exact `--target`, preview pinned to the P12 blob, `binding_input` re-serialized with no field changed).
- **Failure behaviour:**
  - Any nonzero sbt, render or verify result → exit 1 (124 on timeout). P7 exit codes 2, 3, 4 and 5 are each reported as `p7-exit=N`.
  - Nothing is normalized or repaired.
  - No package before a failure. `handoff-receipt.txt` is written last, and only after the read-back succeeds.
- **Stated assumptions needing a human decision:**
  1. An empty `zone_prefix` is accepted (key == relative_key), which the P12 README allows.
  2. `LOCAL_PREVIEW` is a label used only by this script.

## 4. Orchestrator runs after restart (durable evidence)

- **Evidence location** (outside the repo and outside `/tmp`, so it survives a restart): `/home/namkhanh/ScholarChain-p13-evidence/2026-11-16-b1/`.
- **Isolated P7 clone:** `p7-5a410da`, a disposable `git clone --no-hardlinks` at `5a410daf96d1c4aaf7fbf95d86c7b7c0578f1131`, clean.
- **Inputs:** read with `git show`.
  - `render-input.json` `3f76b327…db5c`
  - `binding-extra-lf.json` `af3ffdd1…0aea`
  - P12 preview `d92e7b66…28f3`, the blob at `e5dfa8458ea9fe54e6eecd14130eadbb9590390b`
- **Classpath:** sbt export exit 0, 11 entries. Classpath file `4a08914f9ab91dca8c4cfe634472ec453e6f2833cc2b75ea1621fadac2d85122`, which differs from the pre-restart hash only because the clone path differs. Java 17.0.21.0.3.

| Run | Exit | Package (absolute) | Member | Standalone copy | Target | Locator | Binding |
|---|---|---|---|---|---|---|---|
| (a) P7 fixture, `--input`, LOCAL_FIXTURE | **0**, HANDOFF_READY | `…/evidence/package-binding/20261116T180442Z-4ee63913/package/binding-package.tar` (sha256 `c8d51ba598e54cc189e2a9b332673f41b39a2285069aa2f499bdbcd1425aa7a4`) | `binding.json` (ustar, 0644, uid/gid 0, mtime 0) | `…/package/binding.json` | `adv-release-1` / `topic-institution-summary-v1` | `adv-local-bucket` / `adv-semantic-context/vector-index-bindings/v2/bucket=adv-guarded-vector-bucket/index=adv-tool-topic-v1/binding.json` | **898 B, `sha256:9e8b2779bfb16e7bee2bd2f1d09ab3da7867e2e6ac0f602fb013336953a10f99`** |
| (b) extra-LF, `--binding`, LOCAL_FIXTURE | **1** | none (run dir has no `package/`) | — | — | — | — | P7 verify exit **3**: "binding bytes are not the canonical rendering of their content". No receipt, no re-render. |
| (c) P12 `v1/researcher-profile-v1`, LOCAL_PREVIEW | **0**, HANDOFF_READY | `…/evidence/package-binding/20261116T181119Z-7ac898b0/package/binding-package.tar` (sha256 `ba51c693984f75fde4839cd2b953c6b8e04d3e6fc9618ae987c8e492fccd3c9a`) | `binding.json` | `…/package/binding.json` | `v1` / `researcher-profile-v1` (index `ix-8v3j1y46`) | `example-sc-semantic-context` / `sc-example/vector-index-bindings/v2/bucket=example-sc-vectors/index=ix-8v3j1y46/binding.json` | **861 B, `sha256:ba7619e1f784f2c978e3322cf7270526f438ce335e3a3d5c715b79264962a16e`** |

- **Package files, SHA-256:**
  - (a): manifest `492a78833db57069b609be1bb3ff5fed515f55f7fb816d332dd2dcdfbbe9abe0`, receipt `a3c2bfeb9035cf165946e57361796fbf4ac1dd92817c5425edbe17d135a9511f`.
  - (c): manifest `c78ceadc7fa2efdacd9d99469a2bbd010845cc7b7535e6abe78ea383774aa96d`, receipt `e387e4504ff032dcd651b2fcc085f7b9957eab30f4666f1750915f9c5fb60354`.
  - Both archive SHA-256 values equal those of the pre-restart runs, so the archive is deterministic.
- **Provenance recorded in each manifest:** P7 revision; P12 revision and blob `5c65907e5f3253af45307a3519b12560b68b353c` for (c); P13 source identity (HEAD `234cc8c…`, dirty=true because the candidate is untracked, plus SHA-256 of `package-binding.sh`, `binding_package.py`, `common.sh`, `_sclib.py`, `new_file.py`, `tree_state.py`, `repo_gates.py`); classpath file hash; java version.
- No `versionId` appears in any binding or manifest (grep count 0).

### Independent orchestrator verification of the created packages

- The orchestrator's checks used separate code: python `tarfile`, the P7 CLI run directly, `cmp`, `wc -c` and `sha256sum`. They read the classpath from the run's own fresh sbt export, after confirming `sbt.exit` = 0.
- **(a):**
  - The tar has exactly one regular member, `binding.json`, 898 B.
  - The extracted copy passes P7 `verify` (exit 0) at 898 B, `sha256:9e8b2779…0f99`.
  - `cmp` against the standalone copy: identical. **`cmp` against `git show 5a410da:docs/agent-runs/phase-07/phase-7c/gates/cli-7c5/binding.json`: identical.**
- **(c):**
  - One regular member, 861 B. P7 `verify` exit 0, `sha256:ba7619e1…a16e`. Identical to the standalone copy.
  - The parsed binding equals the preview's `v1/researcher-profile-v1.binding_input`: all 15 fields, none invented or overridden.
- **(b):** P7 `verify` on the committed extra-LF file directly: exit 3. The run directory has no `package/` and no receipt.
- **Transcripts (SHA-256):**
  - `a-fixture.txt` `2e1f6ace5480286e5ba5bc82cd289bda4321ab8d40ca1de014f5a8efa26beb2a`
  - `b-extra-lf.txt` `2444de38c9b22cecb4bc886df747e91aeed5a280a79b439f013f9a07cfabdfd5`
  - `c-p12-v1-researcher-profile.txt` `d6e956a2eb5196f556b10ff8da0653c802c6aa203cff655a5fb337b45a47d411`
  - `orchestrator-verify.txt` `dab1da47efe3fb9e96fce651434b042b11fc12b088ee00bc11cf0f8520ec1976`

## 5. P14 local artifact handoff (proposal; nothing published)

For each target P14 receives:
- the package directory: `binding-package.tar`, the standalone `binding.json`, `binding-package-manifest.json`, and `handoff-receipt.txt` (the **only** handoff marker);
- the locator (bucket and key);
- the binding byte length and `sha256:<hex>`, computed over exactly the member bytes;
- the P7, P12 and P13 provenance.

P14, under separate authorization, should:
1. Re-extract the member and re-verify it with P7 at the pinned revision.
2. Write those exact bytes create-only.
3. Read back and compare the full bytes and the digest. Identical bytes already present mean reuse. Different bytes mean conflict, and the old object is preserved. Unreadable or unverifiable means fail closed.
4. Only then let the P7 coordinator pin `bindingSha256` itself from the object it reads.

The P12 values are LOCAL_PREVIEW and the targets are not provisioned, so this is **not** a ready real target.
