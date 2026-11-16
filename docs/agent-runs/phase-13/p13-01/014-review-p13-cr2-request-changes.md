# Record 014 — Code review P13-CR2: REQUEST_CHANGES (CR1 F-1..F-5 closed)

- Date: 2026-11-14. Reviewer: `code-reviewer` (read-only; it wrote nothing). Stored by the orchestrator, condensed.
- **Reviewed candidate:** `candidate-manifest-v2.sha256` (`48a97b0d1581f1f8deba96a0899118d90754337ee8f3cfc412c58c7b2a657117`), 45 files. After the review the orchestrator ran `sha256sum -c` on the manifest and got **all OK**, so the reviewed bytes are the manifest bytes.
- **Ignored untracked paths in this checkout**, observed by the orchestrator with `git ls-files --others --ignored --exclude-standard --directory`: `.claude/.last-test-run`, `.variants/` (containing only `core212/target`), `modules/{core,entity-resolution,hadoop,rag,services,spark,storage}/target/`, `project/project/` (containing only `target`), `project/target/`, `target/`, `tests/contracts/target/`.

## CR1 closure (as verified by the reviewer)

- **F-1 CLOSED.**
  - The digest is self-computed: `approval.py:247-255`, evidence quote `:400-408`.
  - The canonical form is unambiguous: `_sclib.py:111-134, 154-165`.
  - The binding text is accurate.
  - `rdigest.py` is an independent implementation.
- **F-2 CLOSED:** `operator_gate.py:169-179` and `deploy.sh:196`; tests V-F2-01..16.
- **F-3 CLOSED:** `operator_gate.py:271-272, 296-297`; tests V-F3-01..10.
- **F-4 CLOSED:** `archive_policy.py:102-121, 155-158, 162-179, 220-224`; tests ARC-35..50.
- **F-5 CLOSED:** `common.sh:145-167`; tests PLN-26/27.
- **Suggestions:**
  - S-1 is closed, with one item unverified: whether redaction covers Terraform `configuration` constants and defaults.
  - S-2 is closed for the environment; the config-file residual becomes N-3.
  - S-3 is documented only, which is acceptable.
  - S-4, S-5, S-6, S-7 and S-8 are closed, S-8 apart from N-4.
- **ARC-60** is fixed.

## New findings

| ID | Severity | Owner | Location | Defect and failure scenario |
|---|---|---|---|---|
| N-1 | MEDIUM | infra-engineer | `scripts/lib/common.sh:206-216, 244-270` | The dirty rule misses build inputs that `package.sh` reads. One example is an ignored `modules/core/src/main/resources/credentials.json`, which sbt has no excludeFilter for. Another is `.variants/core212/x.sbt`: core212's base directory is fully ignored, and sbt loads `*.sbt` files there. In both cases `dirty=false`, the package manifest says `"dirty": false`, `operator_gate` accepts it, and unreviewed content enters the jars or image. |
| N-2 | MEDIUM | test-engineer | `tests/scripts/**` | The I1R4 dirty rules have no tests: rule 2 (skip-worktree and assume-unchanged), rule 4 (ignored files under consumed paths), and `.git/info/exclude` or nested `.gitignore`. Removing either block keeps the suite green, so the "every behavior change has a feature test" rule is not met. |
| N-3 | LOW | infra-engineer | `scripts/lib/common.sh:232-233` | The comment claims the result does not depend on configuration. Repo-local `.git/config` and `.git/info/attributes` still apply, so a clean filter that outputs the HEAD blob hides an edit. `core.checkStat=minimal` combined with `core.trustctime=false` does the same. |
| N-4 | LOW | infra-engineer | `scripts/lib/new_file.py:13-18`; `common.sh:403-409, 431-433` | When `timeout` kills the helper, a partial file is left behind, because Python has no SIGTERM handler and the rm is skipped on 124. The failure is still closed downstream, but the stated contract is wrong. |

## Other assessment

- **new_file.py:** correct, except for the timeout case.
- **Reading `.gitignore` from HEAD:** sound.
- **Sparse checkout:** fails closed.
- **Submodules:** none exist. Untracked content inside a submodule would not be seen.
- **Nested repositories:** count as dirty.
- **Regressions:** none. HD-1 isolation, HD-2 verdict logic, smoke fidelity (`smoke-test.sh` unchanged), validator purity, and no secret path into evidence all still hold.
- **Ownership:** only `scripts/**` and `tests/scripts/**` changed, plus orchestrator records.
- **Suggestions:**
  - `ln -T` in `sc_retry_read_to`.
  - `-c safe.directory`.
  - Treat `project/target` and `.terraform/modules` as poisonable caches.
  - Fix the usage text "untracked files count".
  - Add direct tests for `new_file.py`.

## Routing

- **WO-P13-I1R5 (infra-engineer): N-1, N-3, N-4, plus the suggestions.** Orchestrator design decision for N-1: invert the rule. Any untracked file, ignored or not, is dirty unless it lies inside an exact allowlist of generated outputs derived from this repository's project bases.
- **Then a test-engineer order:** N-2, plus N-1 path cases and `new_file.py` direct tests. After that: the suite, the P10 smoke, a v3 manifest, the replay, and P13-CR3.
- The v2 replay that is already running continues. Its result will be recorded as v2 evidence (the sbt gate and the replay procedure), not as acceptance of the final candidate.
