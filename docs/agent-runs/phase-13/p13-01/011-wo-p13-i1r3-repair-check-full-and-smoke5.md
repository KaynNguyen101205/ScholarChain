# Record 011 — Repairs I1R2 and I1R3 (infra-engineer), full check.sh on manifest v1, smoke runs 4–5

- Date: 2026-11-14. Authors: `infra-engineer` (§1, §2, condensed) and the orchestrator (§3, §4).

## 1. WO-P13-I1R2 (LOW repairs after record 009)

- STATUS COMPLETE. 5 files changed. Before → after values were verified on disk:
  - `scripts/lib/approval.py` → `585a7c4dc9ca3e6a4222a2dcf91a5d365eeec16f521a7f75514338a25c4614de`
  - `scripts/lib/operator_gate.py` → `c06adbf585f251dcd9b6f8700881ddb3deef94851e76943f09bc07596ceab9c6`
  - `scripts/lib/common.sh` → `a0a5a2ecdc90434abac62bc59c801e47a2249f76f71c1af3bfba3f60cfdfb558`
  - `scripts/smoke-test.sh` → `0f795794888cc9735c427bd85415dc7a20598abba078a30e19fee0bead662e00`
  - `scripts/archive-evidence.sh` → `d395f632154000cd1b49b5d152e8e941d17849ab71fcdbdcea4c18b524a23011`
- F-3: the diff must contain the evidence path exactly once, as A/M 100644, with its new blob equal to `--evidence-head-blob`. Otherwise `ANCESTRY_FACTS_CONTRADICTORY`.
- F-4: the auth temp dir is created under canonical `${TMPDIR:-/tmp}` via `mktemp -d -p`. If that location is inside the repository or the evidence location, the run is refused with `AUTH_TEMP_DIR_UNSAFE`, exit 4.
- O-1: a live pipeline without `--run-config-sha256` is PENDING, exit 3, through its own branch.
- `sc_copy_new` (O_EXCL) replaces `cp -n`.
- Orchestrator rerun of the suite: `bash tests/scripts/run.sh --group safe` → **TOTAL pass=460 fail=0**, exit 0. Transcript SHA-256 `4ff24270220a6a4031d061c2961f7a32f92001482e813f589fa05fa0cae583e0`.
- The candidate at this point is `candidate-manifest-v1.sha256` (`f5a1f2a28c37bf7b34c7ddd87ba340fe66f080230b488c6e6d1f9482a5c1edda`). Code review P13-CR1 (record 010) covered these bytes.

## 2. WO-P13-I1R3 (repairs of P13-CR1 F-1..F-5, S-1/S-2/S-3/S-6/S-7/S-8)

```text
STATUS: COMPLETE. FILES MODIFIED: 13 (below). Operator scripts not executed; no sbt/terraform/cloud.
TEST RESULTS: TOTAL pass=384 fail=76. The 76 failures are reported as fixture breakage from the intended contract
  changes: 66 MISSING_BINDING (planMetaSha256); 7 EVIDENCE_DOES_NOT_QUOTE_RECORD_DIGEST (V-OG-26/31/32/33/42/48, EXP-13); remainder per the report.
NEXT GATE: test-engineer fixture update + negative cases (WO-P13-T1R2) → suite → P13-CR2 → human ratification
```

- **F-1:** `recordDigest` is the lowercase hex SHA-256 of `json.dumps(R, sort_keys=True, separators=(",",":"), ensure_ascii=False).encode("utf-8")`, where R is the parsed record (duplicate keys and NaN refused) with only `provenance.evidence` removed. Numbers are digested as written, so `1` and `1.0` differ.
  - The evidence must quote it; otherwise `EVIDENCE_DOES_NOT_QUOTE_RECORD_DIGEST` (`approval.py:400-409`).
  - New subcommand `approval.py digest --record F`.
  - The binding text was corrected (`approval.py:60-88`, schema description).
- **F-2:** deploy requires `bindings.planMetaSha256`. The gate hashes the plan-meta bytes itself; a mismatch gives `PLAN_META_NOT_APPROVED`, a non-deploy record gives `WRONG_ACTION` (`operator_gate.py:173-178`).
- **F-3:** an unknown deployment-record label gives `BAD_LABEL`. In live mode, anything other than REAL_INTEGRATED gives `FIXTURE_NOT_LIVE` (`operator_gate.py:272, 297`).
- **F-4:** `_resolve` checks every component with lstat (`SYMLINK`) and refuses `ESCAPES_ROOT`. The allowlist is re-checked on the resolved path. SECRET_NAME and PHASE5_NAME apply to every segment, with `pool` matched only as a bounded word. An evidence root inside the repository must pass the repository allowlist.
- **F-5:** `sc_retry_read_to` gives each attempt a fresh O_EXCL file and links the successful one into place.
- **S-1:** plan.sh evidence must be outside the repository or under `target/`.
- **S-2:** `sc_init` scrubs GIT_* environment and sets `GIT_NO_REPLACE_OBJECTS=1`; `sc_git_head` requires that show-toplevel equals SC_ROOT.
- **S-3:** text only. The gate does not compare costBounds with the plan, because the plan summary has no capacity or cost figures.
- **S-6:** RETAIN locators are shape-checked, and control characters are replaced when printed.
- **S-7:** verify cross-checks `PROVENANCE.json` against `SHA256SUMS`.
- **S-8:** `sc_copy_new` writes through a single descriptor.
- Risks the agent stated:
  - Quotation is a substring check.
  - The digest depends on how numbers are written.
  - The every-segment PHASE5_NAME rule can refuse legitimate paths; it fails closed.
  - A source could be swapped between plan and copy; this is caught at verify.
- Manual actions the agent listed: a human ratifies the recordDigest and planMetaSha256 contract changes; before signing a deploy approval, the human compares `highCostResources` with costBounds.

Changed files, after hashes (verified on disk 13/13; `tests/scripts/**` unchanged; no tracked file modified):

```text
c3be5a690b448866d3f13e62bf2a72dece22d1bb0aa88f9b7c96cbbc43dfba03  scripts/archive-evidence.sh
a9c57e60c1a5cf224cbbc34ab75d29e987611748d52149888b026d4dd30dff4e  scripts/cleanup.sh
0dbe820251285ee18eeb4626552d9abdddd398ca1703a33fcf533eaae50a9b27  scripts/deploy.sh
c4248d4499c479ca4e49f62a676103545af59939e90ad1b3d23eed5f0116f65e  scripts/lib/approval-record-v1.schema.json
533602f8b252c243c8967758dfb75da47638dfa4c3c68ac71581d65888b1642e  scripts/lib/approval.py
7eb27f64993856bef825926e3137f924317495e71c5b865c203227a1ee23656e  scripts/lib/archive_policy.py
41b62117b9aa173b7337e239a2b525f8642cbef5ef7926be49a6c165492db72d  scripts/lib/cleanup_inventory.py
af8ecd6e298545dc1375f7588c66208b9faf8c6aa2074bbd41c125119bd1c5ac  scripts/lib/common.sh
9ca5e4ef36cfa6a954e198d9c045ef481191934662d6a57208db7717a4a99f4a  scripts/lib/operator_gate.py
d12b17b68ceffc3c9b13c6db3e2e8832a20db729ffba7955de9e368487a9c988  scripts/plan.sh
994ba39dcf3d6bbbb1136b68c1b9c98a286f220e5b6ac5187f0226fa99903e6f  scripts/rollback.sh
c63f48ed9052f31f756a4b798c6cfd9546549a0ed709207599105735c8abbd4d  scripts/run-bounded-pipeline.sh
818fd6dc93bdcbe4b8f3aa635bd8b58675c0e2e59edce24d76442a1fec84af10  scripts/run-experiment.sh
```

## 3. Full `scripts/check.sh` on candidate manifest v1 (orchestrator, worktree)

- Command: `bash scripts/check.sh --evidence-dir <E>/check-full1`. It ran from 10:07:12Z to 11:06:19Z. Transcript SHA-256 `250fe2b280203498d4c3e2e83a770bf370e370ae1fb9ea6aca8cf1ef07e40da3`. During the run another session's sbt JVM was active on the host, which is external load.
- **Exit 3, `VERDICT=INCOMPLETE`**, with `FAILED=none`, `PENDING=shellcheck,secret-scan,terraform`, `EXCLUDED=none`. This is correct under HD-2: the run does not count as a full pass.
- Gates:
  - PASS: constitution, guard-fixtures, settings-json, shell-syntax (16 files), python-compile, and script-tests (the suite at the v1 hashes).
  - **sbt-check OK, exit 0:**
    - `markTestRun` passed for contractTests 912, core 1,737, core212 1,737, hadoop 1,980 and sparkAnalytics 97, which is 6,463 tests. entityResolution, rag, services and storage ran 0 each.
    - Total sbt time was 3,245 s.
    - `markTestRun` itself wrote `.claude/.last-test-run` at 05:06 local time; it was not hand-edited.
- **BF-1** did not recur in this run. It stays **OPEN**: the race is intermittent, and the owner's repair has not been made.
- This sbt result applies to the repository's Scala sources, which are unchanged by the candidate. The script-tests result applies to the v1 hashes only. The I1R3 changes need the suite rerun (WO-P13-T1R2) and the replay.

## 4. Real P10 fixture smoke, runs 4 and 5

| Run | Script state | Exit | Transcript SHA-256 | Run-dir manifest SHA-256 |
|---|---|---|---|---|
| 4 | post-I1R2 (`smoke-test.sh 0f795794…2e00`) | **0**, all steps OK; no `sc-smoke-auth.*` dir left in TMPDIR | `5c6d7290e9c3221680058d010991ead74f415fe8342416eb0f7858d0b811a451` | `97b88f331a4c8f7b42905d58918597a7da3f482c43c7b14777438a8f5c425634` |
| 5 | post-I1R3 (`smoke-test.sh` unchanged; `common.sh af8ecd6e…d5c66b`) | **0**, all steps OK | `df1d2b4ab701336229d1d952119221db125ac2cc722da6cf79ae13b2d4a68641` | `02df6c3bd907ecf58c2ca67f3b4f7fa7aef3f337be5fa20f7ad913601dc354cb` |

Both runs give the same observations as run 2:
- evidence `ev1:db945b605d872cdb661e66347b42fb64`, taken from the actual claim;
- replay byte-identical, with `p10_p9_runs_total` at 1 before and 1 after;
- graph: 2 pages, 3 items, 400 `INVALID_CURSOR`;
- 401 error model;
- PIDs exited 143, with 0 listeners afterwards;
- no bearer token in the run dir.
