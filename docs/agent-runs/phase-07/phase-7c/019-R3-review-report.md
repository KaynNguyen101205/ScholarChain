# Record 019: R3 code-reviewer verdict on the WO-7C-2 delta (read-only)

Received 2026-11-13.
- The reviewer used only Read and Grep, and ran no git, sbt or hashing.
- Findings are reproduced in full. The answers are condensed by the orchestrator.

**VERDICT: APPROVE.** There are two Low findings and one Info item. None blocks approval.

## Findings

**R3-1 | Low | `PreWriteGuard.scala:20-24, :287-295, :394-399`; `STORAGE.md:1693`**

*Defect:*
- The graph part is optional (`Option[NeptuneLoadInput]`), but record 016 §4 describes it as a
  `NeptuneLoadInput`.
- An empty plan returns `Passed`, the release signal, after zero reads.
- STORAGE.md shows the type, but does not say that `None` means the caller declares no graph writes,
  or that an empty plan passes trivially.

*Failure input:*
- `PreWritePlan(run, None, Vector.empty)` returns `Passed(GuardReads.zero)`.
- A future orchestrator that drops the graph part would get a pass without any graph check.

*Fix:*
- Document in STORAGE.md that `graph = None` asserts the run writes no graph, that the caller must
  pass every write it will make, and that an empty plan passes.
- Alternatively, return InvalidPlan for an empty plan.
- Carry this to the production-orchestration work order.

*Owner:* storage-engineer.

**R3-2 | Low | `PreWriteGuard.scala:194-237` (reimplements `BulkLoad.scala:383-425`) and `:582-595`
(mirrors the private `VectorLoader.scala:234-244`)**

*Defect:*
- The guard's plan validation, and its model and content rules, are copies, not calls.
- No test pins them as equivalent to `NeptuneGraphLoader.prepare` or `VectorLoader.classify`.
- A future check added to `prepare` or `classify` would leave the guard passing plans the loader
  refuses. That is safe today, but it is silent drift. Record 017 reports this risk itself.

*Failure input:*
- A future change adds a new `Left` condition to `prepare` but not to `graphRows`.
- The guard returns Passed, the loader returns NotLoaded, and no test fails.

*Fix:*
- Add a module test that runs a set of valid and invalid `NeptuneLoadInput`s through both
  `NeptuneGraphLoader.prepare` (with a stub `NeptuneLoaderPort`) and the guard.
- It should assert InvalidPlan exactly when `prepare` is Left.
- Optionally, add a similar check for `classify` through `VectorLoader.load` outcomes.

*Owner:* storage-engineer.

**R3-3 | Info | `PreWriteGuard.scala:178-185`**

*Observation:*
- The guard builds a full `VectorLoader`, wired to the live ports, so it can reuse pure builders.
- The guard is read-only today, by inspection and by spy evidence.
- A later edit that calls `naming.load` or `naming.query` would compile and could mutate.

*Failure input:* none today.

*Fix, optional:* move `record`, `bindingRef` and `bindingBytes` into a port-free object in a later
work order. That would change an existing file, so it is outside WO-7C-2's scope.

*Owner:* storage-engineer.

## Answers (condensed)

**Q1, read-only.**
- The guard calls only these ports:
  - `graph.node` and `graph.relationship` (`:311`, `:320`);
  - `getIndex` (`:333`);
  - `objects.get` (`:351`);
  - `getVectors` (`:369`).
- No mutator is called on any path.
- Every `Left` is recorded as a failure.
- The outcome precedence is ReadFailed, then Refused, then Passed (`:397-399`).

**Q2, graph.**
- Every ID is read. An absent element clears the check.
- Ownership:
  - the stored owner must be a string RunId equal to the load run;
  - missing, malformed and foreign ownership are each refused (`:405-421`).
- The same-run rule equals the loader's `verify` exactly.
- The DatasetSnapshot rule requires the full map to be equal.
- Unknown classifications are refused, whether planned or stored.
- The classification list is pinned to `EdgeClassBindings`.

**Q3, vectors and R8-1.**
- `getIndex` is called first. `None` skips `getVectors` and continues. `Left` is a read failure.
- An incompatible index is refused with no `createIndex` and no `getVectors`.
- The binding checksum comparison equals the comparison the loader's create-only binding write makes
  (`RunPublication.scala:131-138`). There is no disagreement between them.
- Batches are at most 100 keys and cover every planned key.
- Unrequested records are refused.
- The model rule agrees with `classify`.

**Q4, plan validation.** It is faithful today. The guard is stricter on run equality and planned-row
classification. The drift risk is R3-2.

**Q5, design choices.**
- These are accepted under record 016:
  - every vector document must belong to the load run;
  - a same-run vector conflict refuses the whole plan;
  - UNEXPECTED_RECORD;
  - no retry.
- The optional graph part and the passing empty plan are acceptable once documented (R3-1).

**Q6, tests.**
- Both suites spy on every mutator at method entry, and seed before observation starts.
- They assert on the call log as well as on the fake counters.
- T1-T5 are met.
- The requested mutants (a) to (e) are each killed. File:line references are in the reviewer's
  report.

**Q7, STORAGE.md (`1683-1770`).** The section is accurate. It states that orchestration is pending,
locks are unwired, loading stays serial, and results are fake-only.

**Q8, scope.** Only the four delta paths changed, per git status. The reviewer did not run a diff.

**Next gate:** the final `check`. If R3-1 or R3-2 changes a reviewed file, R3 is refreshed on the new
hashes.

## Orchestrator disposition

- Under the human's step 3 ("Repair findings within ownership scope and rerun affected gates"),
  R3-1 and R3-2 are routed to storage-engineer as **S4**, within the existing S3 paths:
  - **R3-1:** documentation in STORAGE.md. The guard's behavior is unchanged: `None` means no graph
    writes, and an empty plan passes. This must be carried into the orchestration work order.
  - **R3-2:** an equivalence module test against `NeptuneGraphLoader.prepare`, plus the optional
    `classify` equivalence through `VectorLoader.load`.
- **R3-3** is carried forward. A fix would change an existing file, so it is out of scope.
- After S4, the affected gates and the review (R4) are refreshed. Then the final `check` runs.
