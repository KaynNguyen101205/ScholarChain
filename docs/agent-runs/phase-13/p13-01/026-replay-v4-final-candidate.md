# Record 026 — Disposable-copy replay of candidate manifest v4 (final local candidate)

- Date: 2026-11-14. Author: orchestrator.
- **Label: DISPOSABLE COPY. Baseline `234cc8ccafaa29a6a35791bcc91c0465b687d8df` plus the uncommitted candidate overlay. This is not a committed clean checkout.**
- Candidate: `candidate-manifest-v4.sha256` (`c3e229ebf4bcd41afa5d4372909b67f31f567728ff28c7848fb34d730717f5ff`), 60 files. After the replay, the worktree still matched v4 (`sha256sum -c` OK), so the replayed bytes are the reviewed (P13-CR4) bytes.
- Runner: `p13-replay-v2.sh` (`e57918af56ae9fa467682d72fa6ae5ccdf43e2f854533bbcf80ac4221ecdc080`), which calls `p10-fixture-smoke.sh` (`cfba635d2a46d76f9bc0645df380b196116d75c213ad3ddef0704af5c6d2a5e5`). **`SCHOLARCHAIN_EVIDENCE_ROOT` was exported for every step.** The full check ran **with a decoy git directory as the caller's working directory**. That directory held an invalid `build.sbt` (SHA-256 `a746be457ac2d60c9e83e6b5d6e57635648e12f2ea9f1cf4cba8d195ca788877`) and a `.jvmopts`.
- Transcript SHA-256 `9f04b4eb3dc1a275192db23b6959a3060b0312b05d8a550a80c584c080cf2429`; summary `64862ed09e7fee860b666e2e571a29ccc518bae0116dc46ff395f945904dcd7e`; sbt log `c641926f5f27fd9d56c08ea1585cb5925031d87d2916bf056eab7d8945d38120`.

## 1. Steps (UTC)

| Step | Start → end | Exit | Observed |
|---|---|---|---|
| overlay-verify | 20:05:12 | 0 | 60 OK |
| status-after-overlay | 20:05:12 | 0 | Only untracked candidate paths |
| bash-n | 20:05:12 | 0 | All OK |
| `check.sh --subset static` | 20:05:12 → 20:07:52 | 0 | SUBSET_PASS |
| `tests/scripts/run.sh --group safe` | 20:07:52 → 20:12:22 | 0 | **`COUNTS expected=663 observed=663`, `TOTAL pass=663 fail=0`** |
| `package.sh` | 20:12:22 → 20:15:17 | 3 (by design) | `sourceCommit 234cc8c…`, `dirty: true` (the overlay). Jars hadoop `f59ea0a4…5045` and spark `f5578547…a3db` are byte-identical to the baseline. `SERVICE_IMAGE=PENDING(D-12)` |
| `plan.sh --dry-run` | 20:15:17 | 3 | `PENDING(D-14)` |
| `run-experiment.sh` validate | 20:15:17 | 0 | `MANIFEST_VALID` |
| P10 fixture smoke (actual P10 units at `632801a…`) | 20:15:17 → 20:15:24 | 0 | All steps OK |
| `archive-evidence.sh` | 20:15:24 → 20:15:29 | 3 (by design) | VERIFIED; `MISSING plan-summary` (D-14) |
| `archive-evidence.sh --verify` | 20:15:29 | 0 | VERIFIED |
| **`check.sh` (full), started from the decoy** | 20:15:29 → 20:33:19 | **3** | The step printed `pwd -P` = decoy. Result: **`VERDICT=INCOMPLETE`, `FAILED=none`, `PENDING=shellcheck,secret-scan,terraform`.** All gates ran: constitution, guard-fixtures, settings-json, shell-syntax, python-compile, script-tests and sbt-check passed. |
| decoy-untouched | 20:33:19 | 0 | The decoy holds only `.git`, `.jvmopts` and `build.sbt`. sbt wrote no `target/` or `project/` there. |
| status-final | 20:33:19 | 0 | Only untracked candidate paths |

## 2. N-5 and N-6 on the final candidate (real sbt)

- **The sbt log records:**
  - `# cwd: …/replay-v4/replay`, the copy root.
  - `# environment: SCHOLARCHAIN_* removed for sbt (N-5): SCHOLARCHAIN_EVIDENCE_ROOT`.
- **markTestRun counts**, 6,463 in total, all Passed, with `CANCELED` count 0:

  | Project | Tests |
  |---|---|
  | contractTests | 912 |
  | core | 1,737 |
  | core212 | 1,737 |
  | entityResolution | 0 |
  | hadoop | 1,980 |
  | rag | 0 |
  | services | 0 |
  | sparkAnalytics | 97 |
  | storage | 0 |

  The marker was written **in the copy** at 20:33:18Z. The worktree marker was not touched.
- **N-6 is verified with real sbt by observation, not only by the log header.**
  - The caller's working directory was the decoy, whose `build.sbt` is invalid.
  - `sbt check` loaded the copy's build and passed.
  - The decoy received no build output, and its sbt option file `-Dp13.decoy=1` does not appear in the log.
- **N-5 is verified again** on the final candidate, with the variable exported.
- **BF-1 did not recur.** It stays OPEN (D-24).

## 3. What this replay does not show

- It is not a clean checkout of a commit, because nothing is committed.
- No operator entry point was run (HD-1).
- No shellcheck, secret scan or Terraform was run; those tools or configurations are absent.
- No REAL_INTEGRATED smoke test was run.
- The `FULL_PASS` verdict is unreachable by design until D-03, D-04 and D-05 are resolved.
