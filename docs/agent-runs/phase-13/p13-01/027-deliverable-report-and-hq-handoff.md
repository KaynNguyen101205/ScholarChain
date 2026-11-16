# Record 027 — P13-01 first deliverable: report contract, gate summary, next owner actions, HQ handoff

- Date: 2026-11-14. Author: orchestrator. This is a proposal for project-owner acceptance. It records no acceptance, makes no commit, and changes nothing live.

## 1. Deliverable index (docs/agent-runs/phase-13/p13-01/)

| Item required by record 000 §7 | Record |
|---|---|
| Source/checkpoint and ownership | 001, 004 (session verification, HD-1..HD-4) |
| Script inventory with actual options | 024 §1 (this updates 006 §3) |
| Copy-pastable local command sequence | 024 §2 |
| Actual local and dry-run transcripts | 007, 008, 011, 013, 016, 020 (worktree runs); 015, 021, 026 (replays) |
| Artifact checksum manifest and test results | candidate-manifest-v4.sha256; 022, 026 |
| Independent review verdicts | 010 (CR1, REQUEST_CHANGES), 014 (CR2, REQUEST_CHANGES), 019 (CR3, REQUEST_CHANGES), **023 (CR4, APPROVE)** |
| Dependency register | **025** (supersedes 002) |
| BF-1 diagnosis | 005 |
| Human decisions | 004 (HD-1..HD-4), 017 (scoped blob-hash exception) |
| HQ handoff | §5 below |

## 2. Report contract

```text
STATUS: COMPLETE (local candidate ready for project-owner acceptance; phase NOT complete)
OWNER: orchestrator (main session); implementation by infra-engineer (scripts/**) and test-engineer (tests/scripts/**)
WORK ORDER: P13-01 and its continuation (records 000, 004); human decision record 017
FILES CREATED:
  - candidate (untracked, uncommitted), 60 files listed in docs/agent-runs/phase-13/p13-01/candidate-manifest-v4.sha256
    (sha256 c3e229ebf4bcd41afa5d4372909b67f31f567728ff28c7848fb34d730717f5ff):
    25 under scripts/** (infra-engineer) and 35 under tests/scripts/** (test-engineer)
  - orchestrator evidence: docs/agent-runs/phase-13/p13-01/004–027, candidate-manifest-v1..v4.sha256
FILES MODIFIED: none tracked (git status shows only untracked docs/agent-runs/phase-13/, scripts/*, tests/scripts/)
COMMANDS RUN: see records 007–026. Real sbt ran in: the worktree check (record 011 §3), worktree package (007), and replays v2/v3/v4.
  No AWS, no Terraform, no registry, no network beyond 127.0.0.1, no installs, no commit/merge/push.
TEST RESULTS:
  - tests/scripts/run.sh --group safe: COUNTS expected=663 observed=663, TOTAL pass=663 fail=0 (worktree, record 022; replay v4, record 026)
  - sbt check (real, replay v4, SCHOLARCHAIN_EVIDENCE_ROOT exported, decoy cwd): exit 0 inside check.sh, 6,463 tests, 0 CANCELED
  - Real P10 fixture smoke (actual P10 units, 632801a…): exit 0, runs 2–7 and inside replays v2/v3/v4
  - Mutation suite: every listed mutation killed (test-engineer-reported; not orchestrator-observed)
VALIDATION RESULTS:
  - scripts/check.sh full: VERDICT=INCOMPLETE, exit 3, FAILED=none, PENDING=shellcheck,secret-scan,terraform (correct under HD-2)
  - Code review P13-CR4: APPROVE (record 023), with the reviewed bytes verified by sha256sum -c
ASSUMPTIONS: The P10-L1 contract at 632801a is the smoke contract (LOCAL-ONLY). The approval contract is a proposal awaiting HD-3 ratification.
RISKS: §4
MANUAL ACTION REQUIRED: §3
BLOCKED-ON OWNER: none for the local candidate; dependencies in record 025
BLOCKED-ON EVIDENCE: n/a
NEXT GATE: project-owner acceptance of candidate v4 (local only); HD-3 ratification; tool-install decision (D-03/D-04)
```

## 3. Gates, separated by outcome

| Outcome | Gate |
|---|---|
| **PASSED (observed)** | constitution validation; guard fixtures (2,406); JSON settings; `bash -n`; py_compile; script suite 663/663; real `sbt check` (6,463 tests, 0 cancelled; N-5 and N-6 verified with real sbt); `packageJobs` (jars byte-identical to baseline); P10 fixture smoke (all 9 steps); archive create, `--verify`, and tamper detection; experiment validation; plan refusals |
| **PENDING (by design or by dependency)** | shellcheck (D-03, not installed); secret scan (D-04, not installed); terraform fmt, validate and plan (D-05, D-14: no configuration); service image (D-12); registry digest (D-13); REAL_INTEGRATED smoke (D-19); deployed P9-count observation; live experiment and pipeline (D-20; D-07..D-11); archive item `plan-summary` |
| **UNAVAILABLE** | real shellcheck source resolution; real Terraform plan JSON redaction of `configuration` constants (CR1 S-1 note); compatObjectFormat Git; `safe.directory` with a second uid |
| **GUARD-BLOCKED (HD-1), NOT RUN** | every entry point of `deploy.sh`, `rollback.sh`, `run-bounded-pipeline.sh` and `cleanup.sh` (listed in `tests/scripts/BLOCKED-OPERATOR-CASES.md`). Their gate decisions are tested only through the pure validators. |
| **FAILED and diagnosed (outside the candidate)** | BF-1, the baseline `sbt check` race in `LocalRunSupervisor.scala` (record 005). Owner hadoop-engineer; repair not authorized. It did not recur in 4 later full runs. |
| **Not claimed** | clean replay from a committed checkout; phase completion; deployed verification; human authentication by the approval contract |

### Concrete next owner actions

1. **Human / project owner:**
   - Accept or reject candidate v4 locally (manifest `c3e229eb…f5ff`).
   - If accepted, authorize a commit, naming the exact 60 paths plus records 000–027 and the manifests. Exclude `gates/` logs if they are to stay untracked.
2. **Human:** ratify, amend or reject the HD-3 approval contract `scholarchain-approval-v1` (`recordDigest`, `planMetaSha256`, the strict evidence-path rule).
3. **Human:** decide whether shellcheck and gitleaks may be installed (D-03, D-04). Until then, `FULL_PASS` is unreachable.
4. **hadoop-engineer** (separate order): repair BF-1 per record 005 §3. Then code-reviewer, then `sbt check`.
5. **infra-engineer** (follow-up, non-blocking CR4 suggestions):
   - S-A: make the observed `pwd -P` the logged `# cwd:` value;
   - S-C: `CDPATH`;
   - CR3 S-6: inode check on removal.
6. **test-engineer** (follow-up): S-B, probe cases for an empty or relative `SC_ROOT`.
7. **Phase 12 (infra-engineer):** publish the Terraform roots and outputs. That covers D-05, D-11, D-14, D-17, D-23, D-27, deployed auth and health exposure, and a deployed metrics path for the P9-count check.
8. **service-engineer + build-engineer:** per-unit service packaging (D-12 / P10 D-PKG).
9. **storage-engineer (P7):** a main-source canonical binding renderer/verifier entry point (D-25). **P8:** an accepted generation and fingerprint contract (D-26).
10. **Human cleanup** (the guard blocks recursive deletes): the `/tmp/sc-p13-tests.*` and `/tmp/sc-p13-mutation.*` directories listed in records 012, 018 and 022, and the session scratchpad.

## 4. Residual risks (documented, accepted for local preparation)

- **Approval contract.** It provides binding and tamper evidence, not authentication: commits are unsigned and author identity is self-asserted.
- **R-1.** Rule 2 can execute repo-local Git filters, but only when HEAD has gitlinks.
- **R-2.** Allowlisted build caches (`target/`, `project/target`, `.terraform/`) can be poisoned. Phase 14 should require a fresh checkout or a clean build before any approved package or plan.
- **R-3.** A SIGKILL can leave a partial file.
- **R-4.** `JAVA_OPTS`, `SBT_OPTS` and `JAVA_TOOL_OPTIONS` pass through to sbt. This is documented.
- **Single replica.** P10 idempotency is process-local, so a deployed smoke replay needs a single query-api replica (P10 record 027 §6).
- **Lexical URL rule.** The REAL_INTEGRATED URL rule is lexical; DNS names that resolve to loopback are not caught.

## 5. HQ handoff (concise)

> **ScholarChain P13-01: local automation candidate, ready for project-owner acceptance. Not committed, not live.**
>
> **Where:** worktree `/home/namkhanh/ScholarChain-phase13`, branch `phase13/automation-local`, HEAD `234cc8ccafaa29a6a35791bcc91c0465b687d8df`. The candidate is 60 untracked files: `scripts/**` from infra-engineer and `tests/scripts/**` from test-engineer. Manifest v4: `c3e229ebf4bcd41afa5d4372909b67f31f567728ff28c7848fb34d730717f5ff`.
>
> **Completed:**
> - `check`, `package`, `plan`, `deploy`, `rollback`, `smoke-test`, `run-bounded-pipeline`, `run-experiment`, `archive-evidence` and `cleanup` scripts, with pure validators.
> - A proposed approval contract `scholarchain-approval-v1` that binds a record digest, the source commit, plan, plan-meta and package digests, context, scope and cost.
> - A content-based dirty-tree rule, using the human-accepted Python blob hashing.
> - `SCHOLARCHAIN_*` variables are scrubbed from sbt, and sbt always runs in the repository root.
>
> **Evidence:**
> - 663/663 script tests.
> - Four review rounds, ending in **P13-CR4 APPROVE**.
> - A disposable-copy replay of v4: real `sbt check` with 6,463 tests, 0 cancelled, run from a decoy working directory with the evidence variable exported. Jars byte-identical to baseline. The smoke test against the actual P10 units (`632801a…`) passed all steps.
> - `check.sh` full verdict is `INCOMPLETE` (exit 3) because shellcheck and gitleaks are not installed and no Terraform configuration exists. That is correct.
>
> **Ready consumers:**
> - `check.sh`, `package.sh` (jars), `smoke-test.sh` (fixture loopback only), `run-experiment.sh` validate, `archive-evidence.sh`.
>
> **Waiting:**
> - Phase 12: Terraform roots and outputs, deployed auth, endpoints, metrics path.
> - Service images (D-12) and registry digests (D-13).
> - HD-3 ratification and account, Region and environment values.
> - Tool installs (D-03, D-04).
> - D-5 binding inputs: P7 renderer, P8 accepted contract, P12 targets.
> - BF-1 repair (hadoop-engineer).
>
> **Not run (guard, HD-1):** deploy, rollback, bounded pipeline, cleanup.
>
> **Next gate:** owner acceptance and commit authorization, HD-3 ratification, and the tool-install decision. No cloud action, spending, merge or push occurred.
