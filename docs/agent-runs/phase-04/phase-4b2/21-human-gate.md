# Phase 4B2 human gate

**Decision: the human accepted Phase 4B2 within its reviewed local execution scope, including the documented residual risks and evidence limitations. The baseline check passed.** The orchestrator wrote this record from the human's order in `20-human-acceptance-order.txt`, on 2026-11-03.

The human's acceptance is a project decision. It is not instructor approval, a grading determination, or completion of Phase 4. It authorizes recording the acceptance and preparing a commit proposal. It does not authorize staging, a commit, a push, cleanup, or J02 to J06 or J09. No commit exists for 4B1 or 4B2.

Earlier status lines are left unchanged: "No human acceptance exists for 4B2" in `19-acceptance-package.md`, and "No human acceptance of 4B2 exists" in `ext/10` and `ext/f6/11`. Each was true when written; this file records the later decision.

## 1. Who decided what

| Source | What it is | Record |
|---|---|---|
| The human | Project acceptance of 4B2 within local scope; this file | `20` |
| External review | The human reports: "APPROVE within the local scope. EXT-1, EXT-2 and F6 are closed within that scope." The review text itself is not in this repository | `20` |
| `code-reviewer` (agent) | APPROVE on 4B2 (`18`), on the EXT repair (`ext/09`), on the F6 repair (`ext/f6/08`), and on the JOBS.md correction (`ext/f6/10`). These agent verdicts are not human acceptance | As listed |
| Test results | Observed by the agents that ran them and by the orchestrator, from exit files and logs | `ext/f6/06`, `ext/f6/11` |

The human did not state that they personally ran or inspected every test, and this record does not claim it. The final test results come from gate `f3-check-2`, run by `hadoop-engineer`. The orchestrator checked them against the exit file, the log, and the hash snapshots before and after the gate.

## 2. Baseline check (orchestrator-observed, read-only)

| Check | Result |
|---|---|
| Branch, HEAD | `main`, `fcdd3cfd5c7707cbef32b6f2dc4324430a4d194d` |
| Staged | 0 |
| Inventory `ext/f6/gates/f3-2/f3-check-2.post.sha256` | Its SHA-256 is `7c5852c61159933f6c854fd4d32ee0dd231b63c67d45a9e08bc04d9172207fa7`, as accepted. It has 196 paths, and `sha256sum -c` reports 196 of 196 OK. It is byte-equal to its source in `modules/hadoop/target/gate-hashes-4b2/` |
| Reviewed archive | SHA-256 recomputed: `4d5dc46b1391618d2b93b2b1ad9ecd2ffd8918491fe194d4398f22f6425b651f`, as accepted |
| Marker | Last written by markTestRun in `f3-check-2` at 2026-11-03 14:06:13 -0600. Not touched |

Drift: none. No sbt command, test or job ran for this record.

## 3. Accepted scope

**Accepted:** the DBLP local vertical slice J01, J07 and J08 in `modules/hadoop`, with its module and adversarial tests and its evidence. This includes:
- the EXT-1 commit point and bound enforcement;
- the EXT-2 strict manifest decoding;
- the F6 post-commit withdrawal.

The 4B2 implementation delta is the 60 paths in `ext/f6/raw-final-4b2-delta-paths-f6.txt`. Two of them, `HadoopTestWiringSpec.scala` and `SpikeScratchContainmentSpec.scala`, belong to the 4B1-accepted inventory and were modified in 4B2.

**Not accepted, and not established:**
- Any EMR, corpus-scale, Spark-consumer or cloud-publication guarantee.
- G1 and G2.
- Any of J02 to J06 or J09.

## 4. Accepted limitations, carried

| Item | Recorded owner |
|---|---|
| R1: the commit rename reports failure after the target exists, so nothing is withdrawn | hadoop-engineer |
| R3: withdrawal after a late breach is not exercised end to end | hadoop-engineer for module tests; test-engineer for adversarial tests |
| F5: sub-second deadline tests | test-engineer |
| F2 limitation: a file restored during J01 passes both checks | hadoop-engineer |
| G1 and G2 | Open; no owner change |
| Concurrent-reader visibility between the commit and settlement | Documented in JOBS.md; by design |
| Crash and fatal-error exposure after the commit | Documented in JOBS.md |
| REVOCATION_FAILED: the pairs stay acceptable until a human acts | Documented in JOBS.md |
| Temporary-file residue, such as `_run-outcome.json.tmp` | Documented in JOBS.md |
| Historical evidence gaps: no exit files for h1, h2, t1 and r1; the expected-value script was not retained; and the limits in `19` section 8, `ext/10` and `ext/f6/11` | Recorded |
| **New, non-blocking documentation item: the `executeGuarded` comment** | hadoop-engineer |

The `executeGuarded` comment is at `modules/hadoop/src/main/scala/scholarchain/hadoop/PipelineDriver.scala:1110-1112`. It reads: "No exception leaves this method: every one becomes a FAILED result". That overstates the coverage. The code catches only `NonFatal`, at line 1129, and `JOBS.md` states the fatal-throwable limitation. The human directed that the source not be edited now. It was not edited.

## 5. Evidence-preservation decision on whitespace

The human's order asks for the whitespace to be counted. It does not decide whether the 4B2 evidence whitespace is preserved; that question is raised in `22-commit-proposal.md` section 5. The 163 lines from 4B1 were accepted earlier (`../phase-4b1/24-human-gate.md` section 6).

## 6. Not authorized

Staging, commit, push, cleanup or deletion, source or comment edits, rerunning sbt, tests or jobs, acquisition, cache reads, network, installation, MCP, AWS or Terraform, hook or marker changes, and J02 to J06 or J09.
