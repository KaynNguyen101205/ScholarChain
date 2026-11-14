# TE-1 result, orchestrator rulings, and erratum to record 02 (orchestrator)

## TE-1 (test-engineer) report (condensed by the orchestrator)

- **Status and owner.** STATUS COMPLETE; owner test-engineer.
- **Files created**, all under `tests/adversarial/spark/**`:
  - `src/test/scala/scholarchain/adversarial/spark/collab/` holds `Te1Support.scala`, `Te1CoreFixtureSpec.scala`, `Te1NewGraphsSpec.scala` and `Te1AdversarialInputSpec.scala`.
  - `src/test/resources/te1/oracle.out.json` is a byte copy of the oracle output (sha256 `be00cbeb…8174`, equal to record 02).
  - No file outside `tests/adversarial/spark` changed.
- **Independence.**
  - The module's helpers were used only for session and fixture plumbing.
  - The module's expected-value objects (`KnownGraphExpected`, `Record02Checks`) and its JobRecorder were not used.
  - Every expectation comes from `oracle.out.json`, records 08 and 13, or a hand calculation in comments.
- **Commands**, with JDK 17, from the worktree:
  - `sbt fmt` exited 0, twice.
  - `sbt "sparkAnalytics/testOnly …Te1AdversarialInputSpec …Te1NewGraphsSpec …Te1CoreFixtureSpec"` exited **1** both times: 14m21s at load about 50, then 6m40s.
- **Results** (final run):

  | Suite | Passed | Failed |
  |---|---|---|
  | Te1CoreFixtureSpec | 31 | 0 |
  | Te1NewGraphsSpec | 11 | 0 |
  | Te1AdversarialInputSpec | 6 | **1** |
  | **Total** | **48** | **1** |

- **What passed:**
  - Oracle cross-check of every record 02 value in all three windows, on the w1–w7 run.
  - Uncertainty checks: counts 2/2/0, 5/4/1 and 7/6/1; mentions 16/14/2/1 per record 13; U absent from all 16 non-evidence tables; the 9 U queries return MISSING_RESEARCHER.
  - New hand-checked graphs: star; K4 plus pendant; 6-cycle BFS tie; oscillation-prone LPA; aliases; window boundaries and invalid years; empty window; all-incomplete window; K12 with overlap; duplicate and reversed rows.
  - Mapping refusals.
  - An independent re-hash of all 19 tables against the manifest.
  - Readback equality as a multiset.
  - No-collect checked with a separate recorder: 236 graph jobs, 1 digest collect, no broadcast or subquery.
  - Repartition and shuffle-partition invariance.
- **The failure.** `Te1AdversarialInputSpec` L164.
  - Input: a FIXTURE mapping with label `spark-fixture-mapping-v0`, SYNTHETIC, policyVersion `researcher-resolution-v1`, policySha256 = the production hash.
  - Expected: refusal. Actual: BUILT, and every coauthor-edges row carries `mappingPolicyVersion = researcher-resolution-v1`.
  - Cause: `MentionMapping.labelProblem` checks only the label and the evidence class.
  - Classification: implementation defect, owner spark-engineer. This is the same defect as CR-1 N2.

## Orchestrator rulings

| Item | Ruling and routing |
|---|---|
| Label-check scope for the failing test | **Broad reading.** A FIXTURE mapping that claims the production policy version or hash misstates provenance on every output row, so it must be refused. Routed to spark-engineer under SP-2 (N2). The test stays as written. |
| Exclusion reason: a work whose non-ACCEPTED mention is mapping-REJECTED gets `INCOMPLETE_UNRESOLVED_MENTION` (TE-1 case i3) | The behavior matches FX-COMPLETE-WORK-0; only the reason is imprecise. Routed to SP-2, together with B1's integrity reason. w7 keeps `INCOMPLETE_UNRESOLVED_MENTION`. Any TE-1 reason assertions broken by the change are routed to test-engineer. |
| Tamper gap: `CollabOutputs.read` does not verify manifest digests, so a forged Parquet part is read back silently | Routed to SP-2 as optional. If not done, it stays an open risk for Phase 7 consumers. |
| `.scalafmt.conf` formats `tests/adversarial/spark/**` (Scala 2.12) under the scala3 dialect | Verified by the orchestrator: the only Spark override is `glob:**/modules/spark/**`. Routed to build-engineer as BE-2. |
| sbt waiters that use `pgrep -f '…sbt-launch…'` match themselves | Noted. Later orders gate on `pgrep -x java` plus a check of `/proc/<pid>/cwd`. One overlap happened: two `fmt` runs at the same time, no file outside owned paths changed. |

## Erratum to record 02 (author: orchestrator): oracle path tie rule

Record 02 says the oracle uses BFS "with min-ID parent tie-break". That is wrong. `oracle/oracle.py` L60–73 dequeues in FIFO order and scans neighbors in sorted order. A node's parent is the **first node to discover it, in BFS queue order**, not the smallest-ID candidate parent.

The two rules give different paths when shortest paths tie. On TE-1's 6-cycle, the oracle rule gives BS-BA-BY-BT and the implementation's min-ID-parent rule gives BS-BZ-BB-BT.

**Record 02's values are unaffected.** Every shortest path it lists is unique: A→F is A–C–D–F, and the 1-hop paths are trivially unique. The implementation's tie rule (min-ID parent, documented by spark-engineer) is its own stated convention. TE-1 tests it with a hand calculation, not with the oracle.

Paths are also direction-dependent under this rule: BT→BS is not the reverse of BS→BT. Downstream consumers must not assume symmetric paths.
