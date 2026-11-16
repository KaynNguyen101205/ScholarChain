# Record 033 — Fresh disposable-copy replay of exactly candidate v5; fresh vs lost evidence

- Date: 2026-11-16. Author: orchestrator (this WSL session).
- **Authorization:** the human message of 2026-11-16 authorizes "one fresh disposable-copy replay of exactly v5 to replace the lost execution evidence", following the existing reviewed procedure. It grants no acceptance, commit, installation, cleanup, publication, coordinator, cloud, or spending authority.
- **Label: DISPOSABLE COPY — baseline `234cc8ccafaa29a6a35791bcc91c0465b687d8df` + uncommitted candidate overlay. Not a committed clean checkout.**

## 1. Procedure and restored inputs

- **Evidence directory** (new, non-overwriting): `/home/namkhanh/ScholarChain-p13-evidence/2026-11-16-v5-replay/`.
- **Whole-directory manifest:** `EVIDENCE-SHA256SUMS`, 378 files, SHA-256 `80b45200b7455da54af3efe57bf57ecb69efddf52ef33e8d3d6203d1d5a979d8`. It excludes the replay working copy and the P10 clone.
- **Reviewed runners, reconstructed:** the originals were lost with `/tmp`. They were rebuilt in `runners-b/` by replaying this session's recorded `Write`, `Edit` and `python` operations from the main transcript (`…/0a705a19-84a4-4312-aae2-8900606e69a3.jsonl`). Each was accepted only on an exact hash match with the value recorded earlier:
  - `p13-replay-v2.sh` `e57918af56ae9fa467682d72fa6ae5ccdf43e2f854533bbcf80ac4221ecdc080` (record 022 §3 / 026)
  - `p13-replay.sh` `293a4108e44ef302f0fba54ee11e71303db336d380de8d7e849445016b80b893` (record 015)
  - `p10-fixture-smoke.sh` `cfba635d2a46d76f9bc0645df380b196116d75c213ad3ddef0704af5c6d2a5e5` (record 025 erratum)
- **Fixture manifest, reconstructed** the same way in `fixtures-b/`: `experiment-manifest-LOCAL_FIXTURE.json` `577727645e1ffd60efdcb8b326302dd57fa047655eb2735b7b6a6adf2ced7bad` (record 008 §2).
- **Abandoned first attempt:** `runners/` and `fixtures/`, made with an extraction path-ordering bug. Kept as is and not used.
- **P10 fixture services:** a fresh disposable clone `p10fixture/` at `632801a496f85dbc75b46c9ab3a3a53ffc7627e4`, with a clean tree.
  - `sbt -java-home …17… -batch "export services/Runtime/fullClasspath"` printed exit **0** (`p10fixture-cp.exit`); stdout and stderr were kept separate. sbt's exit status was checked before the classpath was extracted.
  - The classpath came from the single non-`[` line of stdout and was confirmed non-empty: `p10fixture-cp.txt` `98a3296da6f3abcc7212b70a2c8a38b0dca31a55f4ed48f32cc66cb3e6afb326`.
  - One listed entry, `modules/storage/target/scala-3.3.9/classes`, does not exist, because storage has no main sources at `632801a`. The JVM ignores a missing directory entry.
- **Inputs pinned:** `replay-inputs.sha256` `9aa3ea08756c9c63fdd73b5f8e0d18fcab96486cc7b88dade37fe3e3123cd793` pins candidate-manifest-v5, both runners, the classpath file, and the fixture manifest.
- **Command:** `bash runners-b/p13-replay-v2.sh /home/namkhanh/ScholarChain-phase13 docs/…/candidate-manifest-v5.sha256 <R>/run <R>/p10fixture-cp.txt <R>/fixtures-b`.
  - Run 20:01:44Z → 20:39:33Z, runner exit 0 (`replay-runner.meta` `86773852c62c8a8bb5a1284d03e614a515de6ff9c02227cfa9de6c8b6bb5fbb3`).
  - The runner exports `SCHOLARCHAIN_EVIDENCE_ROOT=<R>/run/evidence` for every step.
- **Transcript and logs:**
  - transcript `run/replay-transcript.txt` `2a07c72612ec1d998938b4368d654a2cce1ff49d3f2124bb9b815e4de4019838`
  - summary `run/summary.txt` `36f32b1608ab3a4031b814e25bd3bcaf68c87acb43647cf8da3b8c765339a1b1`
  - sbt log `run/evidence/check-full/sbt-check.log` `61463c769c969fd1f0b3d727322c19d0cfc965b8a9a8e77434aec8e7f43a97f1`

## 2. Fresh results (observed in this session)

| Step | UTC | Exit | Result |
|---|---|---|---|
| overlay-verify (v5 manifest, 71) | 20:01:53 | 0 | OK. Copy HEAD `234cc8c…`; 0 status entries before the overlay |
| status-after-overlay | 20:01:53 | 0 | Only untracked `scripts/**` and `tests/scripts/**` |
| bash-n | 20:01:53 | 0 | All OK |
| `check.sh --subset static` | 20:01:53 → 20:04:55 | 0 | SUBSET_PASS |
| `tests/scripts/run.sh --group safe` (the 727-case suite, including BND) | 20:04:55 → 20:10:56 | 0 | **`COUNTS expected=727 observed=727`, `TOTAL pass=727 fail=0`** |
| `package.sh` (real sbt `packageJobs`) | 20:10:56 → 20:14:49 | 3 (by design) | Jars hadoop `f59ea0a40760c8e0f694695415ad50ee2f80a20e7f6be5a7bc2363dab81e5045`, spark `f557854743dc1152e0a8425b59281870c4306f0353608ab7c15c1aeff716a3db`, byte-identical to every earlier build. `SERVICE_IMAGE=PENDING`; `dirty: true` (overlay) |
| `plan.sh --dry-run` | 20:14:50 | 3 | `PENDING(D-14)` (see §4) |
| `run-experiment.sh` validate | 20:14:50 | 0 | `MANIFEST_VALID` |
| **Fresh P10 fixture smoke** (actual P10 units at `632801a…`, loopback, AD-1 fixture auth) | 20:14:50 → 20:14:55 | **0** | All steps OK: 202 (queryId `qry-28KQNKWYFE3DV5Z26D87FZ2QF1`, dynamic); claim `c-ranking` evidence `ev1:db945b605d872cdb661e66347b42fb64` taken from the actual body; replay 202 byte-identical; `p10_p9_runs_total` 1→1; graph 2 pages / 3 items / 400 `INVALID_CURSOR`; 401 error model; no bearer token in the run dir; 0 listeners on 18081–18083 |
| `archive-evidence.sh` | 20:14:55 → 20:15:03 | 3 (by design) | VERIFIED; `MISSING item=plan-summary` |
| `archive-evidence.sh --verify` | 20:15:03 | 0 | VERIFIED |
| **Full `check.sh`, started from a decoy git cwd** (invalid `build.sbt` `a746be457ac2d60c9e83e6b5d6e57635648e12f2ea9f1cf4cba8d195ca788877`, `.jvmopts`) | 20:15:03 → 20:39:33 | **3** | `VERDICT=INCOMPLETE`, `FAILED=none`, `PENDING=shellcheck,secret-scan,terraform` |
| decoy-untouched | 20:39:33 | 0 | Decoy holds only `.git`, `.jvmopts`, `build.sbt` |
| status-final | 20:39:33 | 0 | Only candidate paths untracked |

### Gates inside the full `check.sh` that RAN

| Gate | Result |
|---|---|
| constitution | OK |
| guard-fixtures | OK |
| settings-json | OK |
| shell-syntax | OK (17 files) |
| python-compile | OK |
| script-tests | OK |
| **sbt-check** | **OK, exit 0** |

The sbt log records:
- `# cwd: …/run/replay` (the copy root, not the decoy);
- `# environment: SCHOLARCHAIN_* removed for sbt (N-5): SCHOLARCHAIN_EVIDENCE_ROOT`.

markTestRun reported **contractTests 912, core 1,737, core212 1,737, hadoop 1,980, sparkAnalytics 97**, with entityResolution, rag, services and storage at 0 each, all Passed. That is 6,463 tests, with `CANCELED` count 0.

**Reading the INCOMPLETE / exit 3 verdict.** It is neither a success nor a failure of the gates that ran: all of them passed. The verdict is INCOMPLETE only because three gates could not run:
- shellcheck: not installed (D-03);
- secret scan: no scanner installed (D-04);
- terraform: see §4.

**N-5 and N-6, re-verified with real sbt on v5:**
- N-5: the variable was exported, sbt received it scrubbed, and core/core212 ran 1,737 tests each with 0 cancelled.
- N-6: sbt loaded the copy's build, not the decoy's invalid one. The decoy is untouched.

**BF-1** did not recur in this run. It remains OPEN (D-24).

## 3. Candidate integrity after replay

`sha256sum -c docs/agent-runs/phase-13/p13-01/candidate-manifest-v5.sha256` in the worktree gave **71/71 OK** (`93db41d65d310914f4f4f0dbcc50cc3ded57abee73344c80ff3a19afc63e2ae8`). Nothing in the candidate changed.

## 4. Terraform: precise statement

- The `terraform` gate reports `TERRAFORM=PENDING(D-05) no-configuration-under-infra/terraform/environments`. This is true **only of the isolated P13 baseline `234cc8c`**, where `infra/terraform/environments/` and `modules/` hold `.gitkeep` only.
- **Terraform does exist elsewhere in the project.** P12 `e5dfa8458ea9fe54e6eecd14130eadbb9590390b` (branch `phase-12-terraform-local`, local only, checked out at `/home/namkhanh/ScholarChain`) has a root module at **`infra/terraform/*.tf`** (`main.tf`, `variables.tf`, `outputs.tf`, …) and still only `.gitkeep` under `environments/`.
- **Unresolved interface mismatch (new dependency D-30):** P13 `plan.sh` and `check.sh` expect a root at `infra/terraform/environments/<env>` (the record 006 PROPOSED interface). P12 publishes a single root at `infra/terraform/` driven by `-var-file` examples.
- Integration needs one of: an agreed environment layout, or a P13 interface change. That needs a scoped order: infra-engineer, coordinated with the P12 owner.
- Nothing here claims Terraform is absent project-wide.

## 5. Evidence classes after this replay

| Claim | Before (record 031 §6) | Now |
|---|---|---|
| v5 replay: real `sbt check` 6,463 / 0 cancelled; N-5; N-6 | HASH_ONLY_BYTES_LOST (replay v4) | **FRESH (this replay), raw logs available** |
| 727-case suite | HISTORICAL_LOG_AVAILABLE | **FRESH** (also) |
| P10 fixture smoke | HASH_ONLY_BYTES_LOST (runs 1–7) | **FRESH (one run), raw logs available** |
| `package.sh` jars; plan / experiment / archive | HASH_ONLY_BYTES_LOST | **FRESH** |
| Binding packages A/B and their bytes | AVAILABLE_AND_REVERIFIED (record 031) | unchanged; not rebuilt (no mismatch) |
| Mutations 13/14 (MB2b equivalent) | HISTORICAL_LOG_AVAILABLE (preserved test-engineer log) | unchanged; not re-run |
| Replays v2/v3/v4, smoke runs 1–7, worktree check-full1, BF-1 reproduction logs | HASH_ONLY_BYTES_LOST | **still lost.** The fresh run replaces their *function* as evidence for v5 but does not recover their bytes. |
| v1–v3 candidate bytes reviewed by CR1–CR3 | — | **HASH_ONLY_BYTES_LOST** (superseded intermediates; their manifests remain) |
| v4 bytes reviewed by CR4 | AVAILABLE (`v4-snapshot/`) | unchanged |
