# SP-2 and BE-2 results, and routing to the full check (orchestrator)

## SP-2 (spark-engineer)

The full report is `17-sp2-spark-engineer-report.md`. It is a verbatim copy of `modules/spark/target/phase06-local-run/sp2-report.md`, SHA-256 `58ea0abd9acd192380a6f39673a0c7f4c6c4a61349da89b0381d8ebce8ba6669`. The harness refused the agent's hand-back message twice ("one report per result"). The orchestrator therefore had it written to the agent's owned build-output path and copied it here.

### Repairs

- **B1.** A work is excluded with reason `INCOMPLETE_INTEGRITY_REJECTED_MENTION` when any of its mention rows is integrity-rejected. A work with no mention rows is excluded as `NO_AUTHOR_MENTIONS`, which is spark-engineer's own choice. A new invariant guards both.
- **Reasons per mapping class.** UNRESOLVED stays `INCOMPLETE_UNRESOLVED_MENTION`; CONFLICT, REJECTED and UNCOVERED each get their own reason. Precedence is stated, and per-class counts are recorded.
- **B2.** All 19 tables carry the run ID, mapping provenance and evidence class, and the 15 graph-derived tables also carry metricVersion. The summary text names the evidence class and the fixture-only rule.
- **B3.** A new FailClosedSpec covers:
  - ITERATION_LIMIT on components, coreness and the path walk;
  - BEYOND_MAX_DEPTH;
  - label propagation stopping with converged=false;
  - INVARIANT_FAILED and READBACK_FAILED, both with CLI exit 1.
- **N1, N2, N4, N6, N10.** Done.
- **Verifying reader.** `CollabOutputs.readVerified` is new.
- **Partly done or not done.** N3 is partial: the limits are now CLI flags, but an idle coreness round still raises k by 1. N9 is not done, because it needs a GraphExportReader change. N5, N7 and N8 stay open.

### Gate

- `sbt fmt`: exit 0.
- `sbt "sparkAnalytics/test"`: exit **1**, 1h44m at host load about 30.
  - spark-engineer's 12 suites: 190 passed, 0 failed.
  - TE-1's 3 suites: 48 passed, 1 failed.
  - The failure is `Te1NewGraphsSpec.scala:467`. It expects INCOMPLETE_UNRESOLVED_MENTION for its case i3, whose mention is mapped REJECTED, so the routed reason split changed the expected string on purpose.
  - `Te1AdversarialInputSpec` L164 now passes.
- **Format.** BE-2 saw two files misformatted at about 02:20. spark-engineer's evidence is that they were mid-edit: its `fmt` reformatted them at 02:21:12, and the final gate `fmt` at 02:25 changed nothing.

### Local runs

The earlier manifests 60680 and 60681 are unchanged. The orchestrator re-hashed both, and both match record 13.

| Run | Manifest | SHA-256 (re-hashed by the orchestrator) | Result |
|---|---|---|---|
| A, SYNTHETIC known graph w1–w7 | `modules/spark/target/phase06-local-run/synthetic/run=run-00000000000000000000000000060682/collab-graph-run-manifest.json` | `a8864075d787311950a5b6863ecc37defa082d9832bba39970acf262f5b50fc5` | Exit 0; COMPLETE; 32/32 invariants; 19/19 tables read back |
| B, S2 with the fixture mapping (SYNTHETIC_DERIVED, not real integration) | `.../s2/run=run-00000000000000000000000000060683/collab-graph-run-manifest.json` | `01c25a6e3e4bdfb73816d51783d3b8c941d19e655d291168b24c477e20b104dd` | Exit 0; COMPLETE; 32/32 invariants; 18/18 tables read back |

## BE-2 (build-engineer)

- **Diff.** `.scalafmt.conf` adds `"glob:**/tests/adversarial/spark/**" { runner.dialect = scala212 }`, with a comment. Rewrites are unchanged.
- **Gate.** `sbt scalafmtSbtCheck "sparkAnalytics/Test/scalafmtCheck"` exited 1.
  - `scalafmtSbtCheck` passed.
  - The Test check covers 20 sources, including the 4 TE-1 files, and all 4 pass under scala212.
  - The 2 misformatted files are the spark-engineer files explained above.
- **Other roots.** No other Scala 2.12 source root lacks the dialect.
- **Pending.** The full `sbt check` must re-confirm this gate.

## Next

1. **TE-1a.** test-engineer updates `Te1NewGraphsSpec:467` from its own hand calculation, with optional coverage of the new behaviors.
2. **Full check.** `sbt check` on the whole repository, as the definition of done.
3. **CR-2.** code-reviewer reviews the BE-1/BE-2 build changes, SP-1/SP-2 and TE-1/TE-1a.

## Pending human confirmation

These are fixture-scope implementation choices, not policy. All three are labelled in the code and the manifest:
- **B1 integrity exclusion.** A work with an integrity-rejected mention row is excluded entirely.
- **NO_AUTHOR_MENTIONS.** A work with no mention rows is excluded.
- **Exclusion reason precedence.** Integrity first, then UNRESOLVED, CONFLICT, REJECTED, UNCOVERED, and no mentions last.
