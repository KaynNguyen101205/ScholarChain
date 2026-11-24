# Record 004 — P13-01 continuation: human decisions HD-1..HD-4 and session verification

- Date: 2026-11-14. Author: orchestrator, in a session launched in `/home/namkhanh/ScholarChain-phase13`.
- Human-owned evidence. The continuation instructions are reproduced in §3 as received.

## 1. Session verification (observed in this session)

| Item | Observed |
|---|---|
| `pwd` / `git rev-parse --show-toplevel` | `/home/namkhanh/ScholarChain-phase13` |
| Branch | `phase13/automation-local` |
| HEAD | `234cc8ccafaa29a6a35791bcc91c0465b687d8df` |
| Status | only untracked `docs/agent-runs/phase-13/p13-01/` (records 000–003 and `gates/baseline/` 5 files) |
| `CLAUDE_PROJECT_DIR` | not exported to the Bash tool environment; the session was launched in the worktree. Not changed. |
| Record SHA-256 | 000 `fcf16a3c657b0a4c0eabed1863ebdff95d7dbd26754ff4e5e3a56e4069fb287b`; 001 `436b6f87114bea55dacc227f53049e1da6345f4b8de3aa577f204553aadd6118`; 002 `5df35a9eaa3da3bc9d23ffac65088e9689ff467a802b28e4a66d0b114bac04e2`; 003 `980e177e236f80b6d8089d54e3cf552455006c1bc51a7677b132c44b721875f1` |
| Baseline logs | `exit-codes.txt` `151195de3cd7a3b2d422226da50de2a37a487802e5303bfc3e7a867b3a537bdf`; `job-jars.sha256` `623ede36c4074492ccd084e6d031307238abbbebb237322851d8e79bc09118bc`; `rerun-DblpProcessAdversarialSpec.out.txt` `0ef21105977a2be21e32174c7b7f0b4a122fe9775a83c3a5ca364bfc50c56d0e`; `sbt-check.out.txt` `b79f7486c84d45237bc640db57dec2bf90debfca62b77e3168a34e8eaa9cb4c9`; `sbt-packageJobs.out.txt` `5ca77a035f5a4b4b72827ac0589fc733cf2995d2b2a46a30cf126739fa9ebe23`. Each matches the prefix/suffix recorded in record 003 §1. |
| Constitution | `CLAUDE.md`, `docs/agents.md`, `.claude/settings.json`, `guard-dangerous.sh`, and the infra/test/build/code-reviewer role files hash exactly as in record 001 §4. `build.sbt` `a50cd18e74671394c64fe211ce2b207bd4e22f9920e1697aa9a1641334388289`. Guard rules G-1..G-6 (record 001 §8) re-read at L185–252 and unchanged. |
| Phase 12 locally | `git worktree list` and `git for-each-ref` show no Phase 12 branch, worktree, or ref. `infra/terraform/**` and `scripts/**` hold only `.gitkeep` at HEAD. |
| P10 producer | Commit `632801a496f85dbc75b46c9ab3a3a53ffc7627e4` is present in the local object store (type `commit`). Its checkout `/home/namkhanh/ScholarChain-phase10-services` is at that commit; it was read, not modified. Record 027 blob SHA-256 (`git show 632801a…:docs/agent-runs/phase-10/p10-l1/027-handoff-and-phase12-13-contract.md \| sha256sum`) = `cbf41835dbf11c873b94baee8fd06be55522717a565ca93328c993ed70fd05d4`. |
| P10 reference runner (git-ignored) | `target/p10l1-gates/O1/replay.sh` `3bbf0b7af310e63cf38ea49b40c7f4fe63b9aa3d62ed4f974d81a2b598bf586c` and `check.py` `2ba54f0ea7f7b27be85097cfbb0c21e440279b74f028a90b035a521433fb3490` exist in the P10 checkout and match record 020. They are reference material only; P13 authors its own script. |

## 2. Decisions as resolved by the continuation

| ID | Decision | Effect on P13 |
|---|---|---|
| HD-1 | No indirect invocation of `deploy.sh`, `rollback.sh`, `run-bounded-pipeline.sh`, or `cleanup.sh` through a harness, interpreter, helper, or renamed entry point. No unreviewed operator harness is handed to the human. | Scripts are implemented and inspected; `bash -n` and independently callable **pure** validators are tested directly. Every operator entry-point test stays authored-or-listed but **GUARD-BLOCKED / NOT RUN**. |
| HD-2 | No installation. | `shellcheck` and security scanners are reported PENDING. Full check cannot return success while they are unmet. A named local subset may pass with its scope stated. |
| HD-3 | `infra-engineer` proposes a versioned approval-record contract binding source commit, package-manifest digest, plan SHA-256, environment, account, Region, action scope, cost bounds, approval provenance. `approved=true` is not proof. | Proposal only; no live execution. |
| HD-4 | Phase 12 exists at DESIGN level. HQ approved D-5 ownership at design level: P12 bucket, physical index lifecycle, IAM; P8 generation/model fingerprint; P7 binding schema, reader, whole-plan preflight before writes; P13 immutable binding packaging scripts; P14 separately authorized publication before load. Promotion and retirement need separate decisions. | Record 003 HD-4 assumption ("no Phase 12 work") is **superseded**. No P12 Terraform outputs are published in the supplied handoff, and no P12 artifact exists in this repository's refs; P13 invents none. D-5 binding packaging is recorded as a proposed interface only (design only). |

## 3. Continuation instructions (as received, 2026-11-14)

```text
Continue P13-01 inside this existing isolated worktree.

First verify:
- Actual project root: /home/namkhanh/ScholarChain-phase13
- Branch: phase13/automation-local
- Actual HEAD and working-tree status
- Existing records 000–003 under docs/agent-runs/phase-13/p13-01/

Read record 003 and the current ownership/hooks before acting.
Do not recreate the worktree, change CLAUDE_PROJECT_DIR, or touch Phase 5.
Preserve existing untracked evidence. Use full recorded hashes, not the
abbreviated hashes copied into chat.

Proceed with all independent local implementation authorized by P13-01.
The following instructions resolve the continuation choices without
expanding live authority:

HD-1 — Guarded operator commands
Do not invoke prohibited scripts indirectly through a harness, interpreter,
helper, or renamed entry point. Do not ask the human to execute an unreviewed
operator harness. Implement and inspect the scripts; run permitted syntax
checks and independently callable pure validation tests. Record exact
operator entry-point tests that remain blocked. Do not claim those passed.

HD-2 — Tools
No installation is authorized by this continuation. Use installed tools.
Record shellcheck/security-scanner gates as pending when unavailable.
Full check must not return success while required gates remain unmet.
An explicitly named local subset may pass with its scope clearly stated.

HD-3 — Approval record
Have infra-engineer propose a versioned approval-record contract for review.
Bind source commit, package manifest digest, plan SHA-256, environment,
account, Region, action scope, cost bounds, and approval provenance.
A self-asserted approved=true field is not proof of human authorization.
No live execution is authorized.

HD-4 — Phase 12 exists
Replace the assumption that no Phase 12 work exists.
HQ approved D-5 ownership at DESIGN level:
P12 owns bucket, physical index lifecycle and IAM.
P8 supplies authoritative generation/model fingerprint.
P7 owns binding schema, reader and whole-plan preflight before writes.
P13 owns immutable binding packaging scripts.
P14 performs separately authorized publication before load.
Promotion and retirement require separate decisions.

P12 has design work but no published Terraform outputs in the supplied
handoff. Record that distinction. Do not invent outputs or overwrite
shared operational scripts without checking their current owner handoff.

HTTP SMOKE HANDOFF

Producer: P10-L1
Commit: 632801a496f85dbc75b46c9ab3a3a53ffc7627e4
Record: 027-handoff-and-phase12-13-contract.md, section 6
Evidence: O4/O5 and lifecycle loopback runs.

Read the exact committed record and route/runner sources through local
Git objects if available. Do not merge P10 or modify its checkout.
Do not invent route paths, JSON selectors, headers or pagination tokens.

Implement scripts/smoke-test.sh to:
1. Check health/readiness of all three services.
2. POST an asynchronous query; obtain queryId and jobId from the response.
3. Poll with bounded timeout until SUCCEEDED; fail on terminal errors.
4. Obtain evidence ID from a claim in the actual result.
5. Fetch that evidence and compare it with explain for the same query.
6. Replay the same principal, exact request body and idempotency key.
   Assert 202 and byte-identical response body using raw saved bytes.
7. Verify the P9 execution count does not increase, using the actual
   observation mechanism supplied by O4. Do not infer this from response
   equality and do not add a production debug endpoint.
8. Exercise graph pagination exactly as specified by O5.

AD-1 applies only to the fixture loopback configuration.
Deployment inputs still include per-service base URLs, approved auth,
readiness expectations and release-specific smoke data.
If the deployment P9-count observation is unspecified, record that
assertion as pending rather than claiming deployed verification.

Reuse existing P10 fixture runners unmodified where permitted. If the
producer checkout or artifact is unavailable, report its exact dependency
and continue the independent script work. Do not use the old baseline's
empty services module as evidence that accepted P10 services do not exist.

D-5 BINDING PREPARATION

For this continuation, the binding example supplied in chat is DESIGN ONLY.
Do not implement a new P7 wire schema or invent a generation algorithm.
You may record the proposed packaging/publication interface and its missing
producer inputs. Binding implementation needs the published P7 schema and
P8/P12 exports, or a later explicit implementation work order.

Packaging must preserve exact serialized binding bytes and hash those
bytes only. Publication receipts carry reference/version/digest separately.
Required rerun semantics:
- verified identical bytes: reuse;
- different bytes at the same locator: conflict, preserve the old object;
- unreadable/unverifiable existing object: fail closed.
No publication, promotion or retirement is authorized.

BASELINE FAILURE BF-1

Route diagnosis to test-engineer. Reuse baseline logs and compare the
whole-suite failure with the isolated 6/6 pass.
Do not label it flaky, increase timeouts, delete the test, or suppress the
failure without a diagnosed cause and owner-reviewed repair.
Continue independent automation work while BF-1 remains open.

NEXT DELIVERABLE

Implement available local scripts using actual repo tasks and contracts.
Keep the original no-cloud/no-paid-call/no-new-data limits.
Maintain the dependency register with producer, exact artifact/contract,
revision or UNPUBLISHED, and rerun command.

Run permitted checks and independent tests, assemble a truthful replay
transcript, then obtain read-only code-reviewer review of the exact diff.
Separate passed, failed, unavailable and guard-blocked checks.
Do not claim clean-checkout replay or phase completion without evidence.

Return the repository report contract, concrete next owner actions and
a concise HQ handoff. Do not commit, merge, push or execute live operations.
```

Note: the "binding example supplied in chat" referenced above was not present in the message received by this session. Nothing is derived from it.
