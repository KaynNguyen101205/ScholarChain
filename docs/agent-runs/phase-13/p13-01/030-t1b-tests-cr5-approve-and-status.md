# Record 030 — WO-P13-T1B tests, code review P13-CR5 (APPROVE), candidate v5 suite run, status

- Date: 2026-11-16. Author: orchestrator. No acceptance, commit, installation, cleanup, publication, Terraform, AWS or coordinator execution.

## 1. WO-P13-T1B (test-engineer, resumed after the restart), condensed

- **Result.** New group `binding` (BND-, 64 cases). Reported `COUNTS expected=727 observed=727`, `TOTAL pass=727 fail=0`. No production defect was found.
- **Failure paths covered:**
  - **sbt stage:** sbt nonzero (BND-10), timeout 124 (BND-11), empty or whitespace classpath (BND-12/13), 8 malformed shapes (BND-14..21), stderr kept separate (BND-04/22), sbt dirtying the P7 tree (BND-23). In every case java is never invoked and no package or receipt exists.
  - **P7 tool:** render exits 2/3/4/5 (BND-30..33); initial or read-back verify exits 3 (BND-34/35); fake `bytes=`/`sha256:` reports refused (BND-36..39).
  - **Package integrity:** tampering with the copy, archive or standalone file gives no receipt (BND-41..44); the archive library checks hold (BND-50..62).
  - **Extra-LF refused, not normalized:** BND-40.
  - **P12 refusals:** BND-70..82; omitting `--target` is a usage error (BND-80).
  - **P7 checkout gates:** BND-90..93.
- **Mutations.** 13 of 14 MB* mutations were killed. MB2b survives because the empty-classpath branch it removes is unreachable: the validator refuses empty input first.
- **Fixture copies** under `tests/scripts/fixtures/p7-cli-7c5/` are `cmp`-identical to the P7 `5a410da` Git objects.
- **Not covered:** real sbt and the real JVM (the orchestrator's runs, record 029 §4); the real P12 blob (synthetic previews of the same shape were used); java timeouts and wrong versions; approval-flag refusal for this script; shellcheck (not installed).
- **Leftovers:** the mutation runs left `/tmp/sc-p13-tests.*` directories behind. A human may remove them.

## 2. Delta and candidate manifests

| Manifest | SHA-256 | Files |
|---|---|---|
| `delta-d1-binding-packaging.sha256` | `38c4cfd2db46b333d1588f4bf2b31f2f9414b2c666b70815890eb1496c1624cc` | 15 |
| `candidate-manifest-v5.sha256` (v4 plus D1) | `93db41d65d310914f4f4f0dbcc50cc3ded57abee73344c80ff3a19afc63e2ae8` | 71 |

The 15 files in D1:
- `scripts/package-binding.sh`, `scripts/lib/binding_package.py`
- 9 new test files
- 4 modified v4 test files (`run.sh`, `expected-cases.txt`, `mutation/mutate.py`, `mutation/run-mutations.sh`). Their v4 bytes are preserved in `v4-snapshot/` (record 029 §2).

Candidate v4 (`c3e229eb…f5ff`) is still reproducible from `v4-snapshot/` (60/60).

## 3. Orchestrator suite run (candidate v5)

- Command: `TMPDIR=<W>/suite-tmp SCHOLARCHAIN_EVIDENCE_ROOT=<W>/suite-ev bash tests/scripts/run.sh --group safe`, with `W=/home/namkhanh/ScholarChain-p13-evidence/2026-11-16-b1`.
- Ran 18:22:35Z → 18:36:06Z, exit **0**.
- Result: **`COUNTS expected=727 observed=727`, `TOTAL pass=727 fail=0`**.
- Transcript SHA-256: `2886abf7fac86e360622dc4a91d85e4be7ab9e936fb38ec183c1b88652846e6d`.
- `candidate-manifest-v5.sha256` passed `sha256sum -c` afterwards.
- **Not re-run, deliberately:**
  - real `sbt check`: Scala sources and the build are unchanged since replay v4 (record 026);
  - full `check.sh`: its verdict cannot change, because shellcheck, the secret scan and Terraform are still missing.

  Full `check.sh` stays **INCOMPLETE / exit 3**. A full v5 disposable-copy replay has not been run.

## 4. Code review P13-CR5: **APPROVE**

- Reviewed: delta D1 plus record 028 §3. The orchestrator confirmed the reviewed bytes with `sha256sum -c` (delta 15/15 OK; v5 71/71 OK).
- **Satisfied:** checked sbt exit before java; separate stdout and stderr; no `| tail -1`; the archived classpath is never reused; external JDK 17 CLI; every nonzero exit stops the run; no normalization; independent digest checks; deterministic archive with strict extraction; receipt written last via O_EXCL; provenance outside `binding.json`; no `versionId`. Also: explicit P12 target, blob pin and pass-through; P7 checkout gates whose subshell rebinding cannot leak; HD-1 intact; v4 files changed only by adding the binding group; CR4 behaviours intact.
- **Low findings (not blocking):**
  - **L1** (infra-engineer): the Scala-boundary guard covers less than the documentation claims. `_2.12` is checked only in jar basenames, and `.variants/` only inside the P7 root. Narrow the claim, or extend the check to `scala-library-2.12*`, `/.variants/` and `/scala-2.12/` anywhere.
  - **L2** (test-engineer): untested branches: empty `zone_prefix`, a leading `/`, CLI stderr not empty, render UNCHANGED, report path mismatch, CR/control/non-UTF-8 classpath, non-integer or duplicate keys in P12 input, `versionId` refusal.
  - **L3** (test-engineer): when `MUT_TMP` is refused, `mktemp` has already created the directory, which then stays inside the repo.
  - **L4** (orchestrator record): record 028 §3 says publication is reachable without a constitutional change "only inside `deploy.sh`". **Correction:** `deploy-engineer` may run any of `deploy`, `smoke-test`, `rollback`, `run-bounded-pipeline` or `archive-evidence` (`guard-dangerous.sh:305`), plus helpers they call. The conclusion still stands: a *new* entry script would need a constitutional change. Record 028 is left as written.
- **Suggestions:**
  - Make exit codes consistent for some validator refusals.
  - Wording: the receipt is the last file *in `package/`*.
  - P14 should rely on the recorded archive digest, not rebuild the archive.
  - Require a fresh P7 clone, because allowlisted `target/` caches can be poisoned.
- **Reviewer's view on the open human decisions:**
  - An empty `zone_prefix` is consistent with the P12 README and P7 `LogicalNames`. Acceptable, but untested.
  - `LOCAL_PREVIEW` is the honest label, but it is outside the shared label set (`_sclib.py:35`, `archive-evidence.sh`). It should be added there if ratified.

## 5. Status

- **Done:** D1 is implemented, tested, independently verified with the real P7 CLI (record 029 §4), and approved by P13-CR5.
- **Not done or not claimed:** human acceptance of v4 or v5; commit; clean committed replay; full `check.sh` pass; real target readiness (P12 values are LOCAL_PREVIEW); publication (steps 1–7 of record 028 §3 MISSING/PROPOSED); Phase 13 completion.
- **Open Low follow-ups:** L1–L3. They are not fixed in v5, so the reviewed bytes stay as reviewed.
