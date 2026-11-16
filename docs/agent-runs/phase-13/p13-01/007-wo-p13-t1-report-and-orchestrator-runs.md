# Record 007 — WO-P13-T1 report (test-engineer) and orchestrator local runs, round 1

- Date: 2026-11-14. Authors: `test-engineer` (§1, condensed by the orchestrator) and the orchestrator (§2–§4).
- Scripts under test: the 23 `scripts/**` files at the record 006 §7 hashes. The orchestrator re-ran `sha256sum -c` after T1, and all of them were unchanged.

## 1. WO-P13-T1 report (test-engineer)

```text
STATUS: COMPLETE (3 intentional failures expose infra-engineer defects; left failing)
OWNER: test-engineer
FILES CREATED: 19 files under tests/scripts/ (hashes §1.3). FILES MODIFIED: none.
COMMANDS RUN: bash tests/scripts/run.sh --group safe (final: exit 1, 237 s); smoke_checks.py on the
  fixture; bash -n / ast.parse on test files; read-only git show 632801a… and P10 target/ evidence;
  mutation run in a scratch clone. NOT run: sbt (any form), full check.sh with real sbt, operator group.
TEST RESULTS: TOTAL pass=321 fail=3 (324 cases)
BLOCKED-ON OWNER: none; defect owner infra-engineer (F-1, F-2)
NEXT GATE: infra-engineer repairs → suite rerun → code-reviewer
```

### 1.1 Results by group

| Group | Pass | Fail |
|---|---|---|
| META | 5 | 0 |
| CHK (check.sh) | 11 | 0 |
| PKG (package.sh) | 11 | 0 |
| PLN (plan.sh) | 17 | 0 |
| EXP (run-experiment.sh) | 12 | 0 |
| ARC (archive-evidence.sh) | 34 | 0 |
| SMK (smoke-test.sh vs stub) | 29 | 0 |
| V-AP (approval.py) | 41 | 1 |
| V-OG (operator_gate.py) | 35 | 1 |
| V-CI (cleanup_inventory.py) | 33 | 1 |
| V-RC (run_config.py) | 15 | 0 |
| V-PS (plan_summary.py) | 17 | 0 |
| V-RG (repo_gates.py) | 18 | 0 |
| V-PM (package_manifest.py) | 13 | 0 |
| V-SM (smoke_checks.py) | 27 | 0 |
| V-EM (experiment_manifest.py) | 3 | 0 |

### 1.2 Findings (owner `infra-engineer`), routed as WO-P13-I1R1

- **F-1 (HIGH)**, V-AP-42 and V-OG-36. The HD-3 approval contract can never be satisfied. The evidence must be committed at HEAD and must quote `sourceCommit`, while `sourceCommit` must equal HEAD. That is a cycle. The same cycle exists for the plan and package `sourceCommit` in the deploy gate. The scripts fail closed, so every live approval is refused.
- **F-2 (LOW)**, V-CI-16. An S3 cleanup target equal to the declared scope root is accepted, while the local-path kind refuses its root.
- **Observations:** O-1, the pipeline gate trusts the run plan's `configSha256` field; O-2, the auth-file check and its later use by curl are separate steps (check-then-use); O-3, the REAL_INTEGRATED URL rules accept loopback.
- **Mutation check:** 7 injected mutations produced 39 FAILs, and every intended case caught its mutation.
- **check.sh with stub sbt:** with sbt passing it gives `VERDICT=INCOMPLETE` exit 3 (`PENDING=shellcheck,secret-scan,terraform,script-tests`), and FULL_PASS never appears. With sbt failing behind a `[success]` line it gives `VERDICT=FAIL` exit 1.
- **`--group operator`:** prints `GUARD-BLOCKED by HD-1; see BLOCKED-OPERATOR-CASES.md` and exits 3. META-01 asserts that no test file names an operator script; the orchestrator's grep agrees.
- **NOT COVERED:**
  - 49 operator entry-point behaviors (deploy 20, rollback 13, run-bounded-pipeline 9, cleanup 7), listed as GUARD-BLOCKED, NOT RUN in `tests/scripts/BLOCKED-OPERATOR-CASES.md`.
  - Secret-name refusals for literal `.env`/`*.pem`/`*.tfstate`-class names. The guard blocks those tokens, so substitutes were tested instead.
  - shellcheck and gitleaks pass branches; the tools are not installed.
  - The terraform gate with a configured root, the docker-absent branch, the 124 timeout paths, and REAL_INTEGRATED smoke beyond preflight.
- **Human action requested by the agent:** temp directories under `/tmp/sc-p13-tests.*` (two of about 537 MB, one of 17 MB) and scratch `clonetest/`, `mut/`. The guard blocks recursive deletion by agents and by the orchestrator, so a human removes them.

### 1.3 Files created (SHA-256, verified on disk by the orchestrator)

```text
7cd1c5da45d3062bf4a647975818e574fd8643665b560cb8478b01c80b797b12  tests/scripts/BLOCKED-OPERATOR-CASES.md
4552ab5e8f1738c603d682e36c89db17312e0ad0da74fb1c2b2f3660fa254418  tests/scripts/cases/archive_cases.sh
ef130d98277db8f94a622056b860a9ba41b6a8f2dffd8f90f8a28d80e011bc81  tests/scripts/cases/check_cases.sh
c4f859d8bd05dc4bd7f43b0434f8c3caac9075647579b3903f74bda083d57903  tests/scripts/cases/experiment_cases.sh
bbb3f4932a72623ee5b4f149703e377f5285fc5a5dc470c49d39b9348bacec8d  tests/scripts/cases/meta_cases.sh
2b59e0e5ddee811d2be18f7e1724cde95fa56c22c3eebb9e8763b61e90300289  tests/scripts/cases/package_cases.sh
9d9715ba438e98c5c9a3eac3b5dc4fec62723f0fdd05e9f0a92e645e9383ccb5  tests/scripts/cases/plan_cases.sh
7bc0681530dbf08395398d419dec1d5de60f9ac72259a5e684f36d1696b1f99a  tests/scripts/cases/smoke_cases.sh
bf34817d6ef734bb25874536e86c2be853eb5d6a058250d19843330953cc7536  tests/scripts/fixtures/README.md
f94f1dc819ef3fd8165245431f60a139bdbce1bcd226d320cae665ef499fa8f7  tests/scripts/fixtures/smoke-data-p10-fixture.json
d15c2a6748881ed91a522f3a29635d313ba60b2b9e2c7dc54b2084c6d65101b7  tests/scripts/lib/harness.sh
5bc3452d7ad2972f7956e19188cc2b82b20abeecb5a614abe48d75053c731856  tests/scripts/lib/jget.py
90ff7a207743d35d5fdde40c0f988021de378a2b02984f0b6c48902c36a25727  tests/scripts/lib/p10_stub_server.py
609ddeb4061aa65c1d95512448751a1eaa0b27efcb6acb330f337266d4a7b3f7  tests/scripts/lib/stubs/aws
f58d632c2eb967e0a8daa76f1f6b1ce90f0f4c1568786b3849b47c174d60acb9  tests/scripts/lib/stubs/docker
ede86627a1519b869cefd21895cd72e5147b0a2bca2986a3f7e2f52ddd92b65d  tests/scripts/lib/stubs/sbt
110c8a7e82215810c476544712fba57e0c2926e9178e5c8ea31815aad6dcb244  tests/scripts/lib/stubs/terraform
7773832fc8775cdb636ac88ffc680a74c80c4a491ad82ccd00f8fc8c8a60d6c7  tests/scripts/run.sh
ab2ab947c69ff693bb1f1297d8f0bc3e85d174cadaec747e0ec1050d7de094c6  tests/scripts/validators_test.py
```

## 2. Orchestrator runs, round 1 (pre-repair script hashes, record 006 §7)

Evidence root (session scratch, outside tracked source): `/tmp/claude-1000/-home-namkhanh-ScholarChain-phase13/0a705a19-84a4-4312-aae2-8900606e69a3/scratchpad/evidence/`. Each transcript holds the command, start and end times (UTC), the full stdout and stderr, and the exit code.

| Command | Exit | Observed | Transcript SHA-256 |
|---|---|---|---|
| `bash scripts/package.sh --evidence-dir <E>/package-run1` (real sbt `packageJobs`) | **3** (by design) | `packageJobs OK exit=0`; jar paths resolved through sbt `show` (risk R1 closed); `services-main=NONE` → `SERVICE_IMAGE=PENDING(D-12)`; manifest valid, `dirty=true` (untracked candidate files), `sourceCommit 234cc8ccafaa29a6a35791bcc91c0465b687d8df`. Jar SHA-256 hadoop `f59ea0a40760c8e0f694695415ad50ee2f80a20e7f6be5a7bc2363dab81e5045` and spark `f557854743dc1152e0a8425b59281870c4306f0353608ab7c15c1aeff716a3db`, both byte-identical to the baseline (`gates/baseline/job-jars.sha256`). Manifest SHA-256 `09c4448f898f0ee16fc97533c5ad50945f1b9771b56f734f864da03a2dcb8654`. | `fa0dc57962e3bc1c745a2f35a9a848684219f8452e815e433987111b67d46982` |
| `bash scripts/plan.sh --env fixture --account-id 000000000000 --region us-east-1 --dry-run …` (fixture placeholders, not a real account) | **3** | `PENDING(D-14) no-terraform-configuration-at-infra/terraform/environments/fixture`; no terraform call | `500d75ccc8d402fc1986c634edf7863d8fcd426213ed8a1520408532db45f43a` |
| `plan.sh --env ../x …` | **4** | `VERDICT=REFUSED invalid-context` | `fe786bd45d51fdbda18bf35556480f4e14ccd545b5cc3fd1607252906bdc080b` |
| `plan.sh … --yes` | **4** | `approval-flag-refused` | `8a43c2a927cf15f6cc53e7d204378b1266ecdfc6b7464919f0eb6c4e9fe6dfa4` |

## 3. Real P10 fixture smoke (LOCAL_FIXTURE, loopback, AD-1 fixture configuration only)

- **Producer build:** a disposable clone, `git clone --no-hardlinks --no-checkout` of this repository into the scratch dir `p10fixture/`, then a checkout of `632801a496f85dbc75b46c9ab3a3a53ffc7627e4`. The tree was clean. `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 -batch "export services/Runtime/fullClasspath"` exited 0. The P10 checkout `/home/namkhanh/ScholarChain-phase10-services` was not modified, and nothing from P10 was merged into this branch.
- **Runner:** the orchestrator's `scratchpad/bin/p10-fixture-smoke.sh`. It starts the three ACTUAL P10 units (`QueryApiMain` 18081, `EvidenceApiMain` 18082, `GraphApiMain` 18083) with `SCHOLARCHAIN_SERVICE_MODE=fixture` and bind host 127.0.0.1. It generates a fresh 32-byte token into a mode-600 header file inside a mode-700 temp dir; `auth.json` holds only the SHA-256 hash. It then runs the candidate `scripts/smoke-test.sh`, stops only its own PIDs, removes the header, and scans the run dir for a bearer token.
- **Run 1, a runner defect, not a script result:** the P10 unit refused with `SCHOLARCHAIN_RECORD_DIR must lie under a directory named target`. On top of that, the runner's stop trap called `wait` inside a pipeline subshell, which made it exit 127 and leave the header file behind. The orchestrator then removed the header with `rm -f` and `rmdir`; no unit was still running. The runner was fixed: the record dir moved to `<run>/target/records`, and the trap no longer uses a subshell. Transcript `2078aa834fd777a240d4ad16236e44a21c15bbecba60d69d77a197dcf22cce13`.
- **Run 2:** 09:03Z→09:04Z, runner SHA-256 `82dea8650f10a8a4f8cc3980af24f4d4ad07ad2c71895b30be9faee53a2242ed`, **smoke-test.sh exit 0**. Transcript `d129fcc0f3464e12d47930cb324038e451058883ea462b9f08b3f30d97e533da`. The run directory holds 179 files; their SHA-256 manifest is `p10-smoke-run2.sha256` (`10bdbf36e65e3ad9f5ad5d0837dec563f8866d97f3f12bea843f7c5c0f12313b`).

| Step | Observed |
|---|---|
| 1 health | 6 calls; healthz UP; readyz fields and checks equal the fixture expectations on all 3 units |
| 2 post | 202; queryId `qry-1AZPMAY6ANGVK6N2K6AZZJJG2S`, jobId `job-1999W6DNX242GSDH2XEEED8J9Y` (dynamic) |
| 3 poll | SUCCEEDED after 4 attempts |
| 4 result | claim `c-ranking`; evidenceId `ev1:db945b605d872cdb661e66347b42fb64`, taken from the actual body. It equals the ID that P10's O4 run extracted. |
| 5 evidence/explain | agree on query, trace, bundle, answer hash, and evidence |
| 6 replay | 202, `Idempotency-Replayed`, body byte-identical (both `cmp` and the validator) |
| 7 P9 count | `p10_p9_runs_total{unit="query-api"}` before 1, after 1 (the O4 mechanism, read from query-api `/metrics`) |
| 8 graph | node 200; 2 pages, 3 items, last `nextCursor` null; the cursor with another limit gave 400 `INVALID_CURSOR` |
| 9 error | 401 `UNAUTHENTICATED` with `WWW-Authenticate` and the error model |
| teardown | PIDs 3296532/3296534/3296543 each exited 143; 0 listeners on 18081–18083; header removed; no bearer token found in the run dir |

**Scope of this result:** the fixture loopback configuration only, with SYNTHETIC_FIXTURE data. It is **not** deployed verification. The deployed inputs are still pending: per-service URLs (D-19), approved auth (D-AUTH), deployed readiness expectations, release-specific smoke data, and the deployed P9-count observation.

## 4. Status after round 1

- F-1 and F-2 (plus O-1..O-3) were routed to `infra-engineer` as WO-P13-I1R1.
- Full `check.sh`, `run-experiment.sh`/`archive-evidence.sh` transcripts, the replay copy, and the review follow the repair.
- BF-1 stays open (record 005).
