# Record 621: entity-resolution-engineer 5A-ER-EVAL-R1: evaluation runner revised for review 605 and human order 609 §4 (order 606)

Stored by the orchestrator.

The owner stopped before the full gate. The guard denied an `rm -rf` of a not-yet-existing scratch folder at the start of its CLI probe command. Nothing was deleted, and the deletion was not retried. The orchestrator then ran the remaining gates itself, using a fresh directory and no deletion.

## Orchestrator verification (observed)

- **Files.** 23 evaluation files (main and test); sha256 in `612-evaluation-runner-r1-files.sha256`. New: `PreLabel.scala`, `SyntheticTree.scala`, `EvaluatePathSpec.scala`.
- **`sbt check` alone** (`modules/entity-resolution/target/r606/orch-check.log`, 00d81df5…):
  - exit 0; `[success] Total time: 1240 s`; 0 `[error]`; boundary clean;
  - markTestRun all Passed: contractTests 2,210, core 2,526, core212 2,526, **entityResolution 81**, hadoop 2,249, sparkAnalytics 181;
  - marker 2026-11-12T00:41:20Z.
- **Packaged CLI probe (route (c) feasibility).**
  - Jar: `modules/entity-resolution/target/scala-3.3.9/entityResolution-assembly-0.1.0-SNAPSHOT.jar` (13,305,314 B, 0521d566…), built by the owner with `entityResolution/assembly` and no build.sbt change.
  - Run with JDK 17 `java -jar`:
    - `help`: exit 0;
    - `synthetic-fixture --dir <fresh>`: exit 0;
    - `synthetic-files …`: exit 0, "attempt 1 COMPLETED", md and json reports written, 0 `mc1:` IDs in either;
    - `evaluate` on the same SYN tree: exit 1 "REFUSED … a SYNTHETIC run is refused in evaluate mode (EV §1.3) … policy match-scoring-v1 is not ACCEPTED".

## Owner's report (summary)

**Review 605 findings:**
1. All label-free checks run before any label read, and a sensitivity failure becomes "Not computed". Tests show no LABELS_READ on a decision-side defect.
2. A package-private `RealConstants` seam runs the whole evaluate sequence on a REAL-classed SYN tree from disk. Public `evaluate` and the CLI use only fixed constants. There are refusal tests for `readLabelsFromPath`.
3. Card numbers appear only in the private `refusals.txt`.
4. Marginals reconcile against three independent totals; path reconciliation is stated as true by construction.
5. `ReturnFile.read` is removed.
6. Duplicate or blank set names are refused.
7. Report files are pre-checked before labels.
8. The freeze ID scan is widened (DBLP keys, OpenAlex W, `dblp:`/`openalex:`).
9. The no-Git residual is stated in help, scaladoc and the report.
10. CLI messages are fixed.

**Issued manifest reader:** exactly the 14 top-level and 9 card keys; card numbers 1..N; unique K; the membership digest is recomputed.

**Human order 609 §4:**
- field-scoped ASCII, with a Vietnamese note accepted (tested);
- no single-read rule: each attempt is logged to `attempts.jsonl` (number, UTC times, mode, authorization and freeze sha256, outcome, sets read, return sha256s, output hashes) in its own `attempt-NNN/` folder, and retries are tested;
- O1–O4 resolved; a machine-readable JSON report with per-cell counts, totals, grid and sweep cells, and `numberFormat` (HALF_UP, 2 decimals, Wilson z 1.96).

**Route (c) inputs for test-engineer:** the jar above; main class `scholarchain.evaluation.EvaluationCli`; exit codes 0 done, 1 refused, 2 usage; commands `help`, `synthetic-fixture`, `synthetic-files`, `evaluate`.

## Owner risks

- EV §5 ("refuse a non-empty private directory") and §1.2/§13 ("read once") must be revised to match the human's no-single-read decision. ER order 610 already applied record 609 §4 to EV (record 613); the orchestrator confirms the alignment in the next review.
- The issued-manifest member types are inferred from records. A mismatch refuses before labels.
- The packaging uses default sbt-assembly settings; pinning them is build-engineer's call.

**Next:** narrow code-reviewer re-review (order 622) and the test-engineer black-box CLI test (order 623).
