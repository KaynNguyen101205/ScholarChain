# Record 505: dataset-engineer 5A-DSE-BC-R4-2 — BC-R4-2 applied with the Edit tool under the human's authorization (record 502 §1): BLOCKED-ON (gate not run after a denied scratch write); gate run by the orchestrator

Stored by the orchestrator. Order `503`. The TestPki certificate/key file names are referred to only by paraphrase here; the exact names appear only inside the two authorized source files and the stored diff.

**Orchestrator verification (observed):** `datasets/tests/_egress_guard/__init__.py` 42b852ed… (was 5f9319e2…), `datasets/tests/test_egress_guard.py` 0501d495… (was fdc980e7…); `git diff --stat -- datasets` shows only these two plus the record 463 doc changes (README, api-capture.md); the denied scratch file was never created. Diff stored as `505-bc-r4-2-guard.diff`. The owner's denied action (a Write of a helper script to the session scratchpad, outside the project root for a subagent) was not redone by the orchestrator; the gate the owner could not reach (the ordinary datasets unittest runs) is run by the orchestrator as routine verification: guard module "OK" (47); full suite `Ran 1728 tests in 787.212s`, `FAILED (failures=1)`, `inventory matches` (stored as `505-orchestrator-full-suite.txt`) — the one failure is `test_cli_and_offline.NetworkInspection.test_the_scripts_directory_holds_only_python` on a git-ignored `datasets/scripts/__pycache__/` holding only `capture_openalex_venue_year.cpython-312.pyc`, created 2026-11-10 18:21:06 local by the orchestrator's own identity check (an import without `-B`); not a defect of the change. The orchestrator's removal (a recursive delete) was blocked by `guard-dangerous.sh`; not rerouted; removal asked of the human.

## Owner report (verbatim)

STATUS: BLOCKED-ON
I applied the BC-R4-2 change and the guard's own tests pass (47, OK). The full gate did not run: one helper Write was denied, and your order says to stop on any denial. That was a scratch check file in the session scratchpad, which is outside the project root. I did not retry it or route around it. So `python3 -B -m unittest discover -s datasets/tests` and "inventory matches" have not been observed.

OWNER: dataset-engineer
WORK ORDER: 5A-DSE-BC-R4-2 (/home/namkhanh/ScholarChain/docs/agent-runs/phase-05/phase-5a/503-dataset-bc-r4-2-apply-order.txt), under human record 502 §1 and the record 373 design

FILES CREATED: none

FILES MODIFIED (all edits made with the Edit tool):
- /home/namkhanh/ScholarChain/datasets/tests/_egress_guard/__init__.py, sha256 42b852ed2669693148ce827bee03f99d88a8b709ffbe9863463101a4bf704c09
  - Imports `tempfile`.
  - Records the system temp root once, when the guard is installed (`tempfile.gettempdir()`), and a pattern for the directory name, `te14-pki-[a-z0-9_]{8}`.
  - Adds `testpki_shapes`: TestPki's three openssl commands, copied exactly from tests/datasets/loopback_tls.py (I read that file only with the Read tool). Each file operand is written as a 1-tuple holding its fixed basename: the four TestPki PEM files, plus the CSR and the extension file.
  - New `testpki_problem(rest, cwd_given)`: the command must match one shape. Every file operand must be absolute, normalized, not a symlink, and exactly `<dir>/<its basename>`, with one directory for the whole command. That directory must sit directly in the recorded temp root, match the name pattern, be a real directory, and not be a symlink. The caller must not set a cwd.
  - `openssl_problem` keeps the existing certificate-request shape exactly as before. It tries the TestPki shapes only when that one does not match. The rule against any OPENSSL_* variable applies to both.
  - `program_problem` takes a new `cwd_given` flag. Only `popen_problem` sets it (`cwd is not None`). spawn and exec have no cwd argument.
  - Two new public names, `TESTPKI_SHAPES` and `TEMP_ROOT`. Neither is in READ_ONLY_GUARD_NAMES.
  - The module docstring now describes the new rule.
- /home/namkhanh/ScholarChain/datasets/tests/test_egress_guard.py, sha256 0501d495a5a1f5cfec0de9143b5547338c886f05817d81e441d013ab8c265741
  - The installation import pin now includes `tempfile`.
  - New helpers `testpki_argv` and `testpki_basenames`. They build names from `GUARD.TESTPKI_SHAPES`, so the test source never writes out the PEM names. `temporary_directory` now passes its keyword arguments through.
  - Three new PinnedTools tests:
    - `test_bc_r4_2_testpki_commands_are_allowed`: all 3 commands, called with the full openssl path and with bare `openssl`.
    - `test_bc_r4_2_testpki_commands_run_under_the_guard`: runs all 3 for real in a te14-pki directory with no cwd, then checks that the output files exist and nothing is left unreported.
    - `test_bc_r4_2_every_other_testpki_form_is_refused`: 17 refused forms, plus a real run with a cwd inside expect_refusal that writes nothing. The forms: another directory name, a 9-character name, a nested directory, a missing directory, a symlinked directory, a symlinked file operand, two directories, a relative operand, an unnormalized operand, another basename, swapped basenames, an option in place of a file, an extra argument, another subject, a cwd, OPENSSL_CONF, OPENSSL_MODULES.
  - The docstring mentions the TestPki commands.
  - I edited this file because the import pin would otherwise fail and the change needs its own feature test. The order allows this file under the same tool rules.

COMMANDS RUN:
- Baseline: `python3 -B -m unittest discover -s datasets/tests -p 'test_egress_guard.py'`
- Line-length check (`awk`) and `ast.parse` syntax check on the 2 files
- The same guard-module run after the change, with `-v`
- `git diff --stat -- datasets/tests`, `sha256sum` on the 2 source files, `git status --short datasets/tests`
- No Bash command text named the fixture files, and I neither read nor hashed any PEM file.

TEST RESULTS:
- Baseline: "Ran 44 tests … OK".
- After the change: "Ran 47 tests in 19.983s OK". The 3 new tests pass, including the real openssl run under the guard.
- Full `datasets/tests` discover: NOT RUN (stopped after the denial).
- tests/datasets: not run (not in this order's gate).

VALIDATION RESULTS:
- Both files parse ("syntax ok").
- The awk check found many lines over 120 characters already in both files. No length rule is enforced, so I took no action.
- `git diff --stat`: 2 files changed, 154 insertions, 13 deletions, only the 2 files above. `git status` shows only those 2 as modified under datasets/tests.

ASSUMPTIONS:
- "Caller sets no cwd" means the Popen cwd argument is None. spawn and exec have no cwd argument and are treated as no cwd.
- Input operands are not required to exist. Only the directory must exist and be real, as the design says.
- The CSR and extension-file operands are pinned like the PEM operands. I read "every file operand" as covering them.
- The existing test_openalex_venue_year_tls shape is unchanged.

RISKS:
- Not checked: whether each refused form fails for its own specific reason rather than a general shape mismatch. The tests only check that each is refused, and the scratch check of the reasons is the call that was denied. From reading the code, each form hits its intended branch.
- If loopback_tls.py's commands change later, `testpki_shapes` will be out of date, and nothing tests for that.
- Importing `tempfile` at install time also brings in shutil and random in every guarded process and child. The guard and child-install tests pass.
- The overall gate is still open.

MANUAL ACTION REQUIRED: Decide whether this run may continue to its gate. Either way, the full suite must still be run. Code review of the guard delta is still pending, as record 502 §1 requires.

BLOCKED-ON OWNER: orchestrator, then human. The denial was a guard hook block, not an ownership question.

BLOCKED-ON EVIDENCE: PreToolUse:Write was denied on /tmp/claude-1000/-home-namkhanh-ScholarChain/d6ab4403-e83d-4c7d-9854-0dd4121e5fc7/scratchpad/reasons.py with "BLOCKED by guard-dangerous: Write on … by dataset-engineer. Why: this path is outside the project root". The file was never created.

NEXT GATE: someone allowed to run it (the orchestrator, or me under a new order) runs `cd /home/namkhanh/ScholarChain && python3 -B -m unittest discover -s datasets/tests` and must observe OK and "inventory matches", plus the guard module run. After that: code-reviewer on the guard delta, the test-engineer retargeting of tests/datasets, and the independent TLS suite run on the b2 package.

DATASET SNAPSHOTS / CHECKSUMS: no dataset, manifest or sample changed. The only checksums are the 2 source files above.

UNRESOLVED LICENSE QUESTIONS: none.