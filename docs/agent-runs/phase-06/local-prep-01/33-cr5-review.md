# CR-5 code-reviewer verdict (orchestrator record)

**Verdict: APPROVE.**

- **Scope.** Read-only (Read, Grep, Glob; no commands run). Covers the delta since CR-4:
  - SP-5 (record 29)
  - TE-4 (record 30)
  - SP-6 (record 31)
- **Frozen tree.** `32-frozen-tree.sha256` (`6f676bc3…e7d3`), 139 files.

## Verified by the reviewer

- **Delta files.** Exactly 7 of the 139 files differ from the CR-4 snapshot (`28a-cr4-frozen-tree.sha256`, `2deb2973…0c66`), and each sits in its owner's path:
  - spark-engineer: CollabGraph, CollabGraphJob, CollabModel, CollabOutputs, InputIntegritySpec, ReaderHardeningSpec.
  - test-engineer: Te1ReaderContractSpec.
- **Unchanged files.** GraphExportReader, build.sbt, .scalafmt.conf, the record 02/08/13 carriers, the oracle, and every test resource. There is no modules/core change and no Phase 5 path.
- **B2.** R1 and the invariant use `integrityRejectedRowCount`, which counts every row, nulls included.
  - The distinct IDs and counts are still reported.
  - The literal R3 reading is intact.
  - The y7 test fails under mutation.
- **N-b.** Directories are now closed-world:
  - Legitimate partition directories and declared-empty tables still pass.
  - Nothing that `write` itself produces is refused.
  - The test would fail without the rule.
- **N-g.** One shared identity: `filesRead` maps through `pathOfUri` and then `relativeTo`, and both write and readVerified use it.
  - The mapping is injective, so encoded and decoded names stay distinct.
  - The closed-world and two-way checks are not weakened.
  - Paths given to Spark round-trip for a space, `%`, `#` and non-ASCII.
  - Glob and path-list characters are refused first.
- **Tests.** No test is vacuous.
  - Mutation evidence matches the logs: SP-5 failed 2 of 2; SP-6 failed 4 of 6 under mutation 1, and the non-ASCII test failed under mutation 2.
  - No TE assertion was weakened.
- **Documentation.** N-c, N-d and N-e now match the code.

## Non-blocking findings and disposition

These are recorded open items. The tree stays frozen; none of them was repaired in this order.

| ID | Severity | Finding | Owner | Disposition |
|---|---|---|---|---|
| N-h | LOW | The non-ASCII odd-path test depends on the host locale. With `LANG` unset or `C`, `sun.jnu.encoding` is ASCII and the test fails for environmental reasons (from documentation, not executed). | spark-engineer (skip when not UTF-8), or build-engineer (`Test / envVars` `LC_ALL=C.UTF-8`) | Open. Recommended before any CI or container run of `sbt check`. |
| N-i | LOW | No refusal test runs under an odd path (an extra, unread or hidden file under `p%20q` or `a b`). By code reading the identity is injective, so there is no risk today. | spark-engineer or test-engineer | Open. Regression hardening. |
| N-j | LOW | Schema drift under an unchanged label: work-inclusion gained `integrityRejectedRowCount` and `integrityRejectedNullIdRowCount` while keeping `collab-metrics-v0`. Runs 60680–60687 and 60688+ differ in shape. | spark-engineer (label); orchestrator (handoff) | Open. The handoff names an exact run and manifest SHA-256, never the label alone (record 34). |
| N-k | INFO | Evidence existed only in the scratchpad. | orchestrator | **Done.** These are now copied into this directory: `28a-cr4-frozen-tree.sha256`; `sp6-{t2,gate-fmt,runA,runB,verifyA,verifyB}.log.txt`; `sp5-{t1,gate-fmt,runA,runB,verifyA,verifyB}.log.txt`; `te4-run8.out.txt`. |
| N-l | NIT | `pathOfUri` could be `private`. | spark-engineer | Open, cosmetic. |
