# Record 016: human authorization of WO-7C-2 (pre-write collision checks) and the orchestrator work order

- Section 1 is the human's authorization, verbatim. The orchestrator authored none of it.
- Sections 2-4 are the orchestrator's baseline check, scope determination and work order.

## 1. The human's authorization (verbatim, received 2026-11-13)

> Implement WO-7C-2 — local pre-write collision checks.
>
> I authorize local implementation, tests and review within the scope below.
>
> Work from ~/ScholarChain-phase07-storage on phase-07-storage-local.
> Expected baseline HEAD:
> 47c79145031883a05dde1c192923395282ed194c
>
> First verify the actual checkout, index and working-tree checkpoint.
> Preserve any unexpected work and report a baseline discrepancy before editing.
> Read the ownership rules, Phase 7B record 028 and the R8-1/R8-2 review
> requirements, plus the current STORAGE.md and HANDOFFS.md.
>
> Goal
> Check the entire graph-and-vector plan before releasing it to the first
> write step. Keep loads serialized. Lock-to-loader wiring remains a
> separate work order.
>
> Owners and paths
> - storage-engineer owns implementation, module tests and documentation
>   under modules/storage/**.
> - test-engineer owns independent tests under tests/adversarial/storage/**.
> - code-reviewer is read-only.
> - The orchestrator records evidence under
>   docs/agent-runs/phase-07/phase-7c/, continuing after existing records.
>
> Use existing plan types, read ports and validation logic wherever possible.
> Confirm the smallest exact file scope before delegating edits.
>
> Graph behavior
> - Read every planned node and relationship ID from the target.
> - An absent element clears the ownership check.
> - For run-owned elements, require a readable owner matching the plan's
>   load run. Refuse foreign, missing or malformed ownership.
> - Preserve existing same-run replay/content checks.
> - DatasetSnapshot is the sole run-less exception. An existing node must
>   match the planned label and complete canonical properties.
> - Refuse unknown element classifications and any read failure.
>
> Vector behavior — retain R8-1
> - Call getIndex first for each bound physical index.
> - Right(None) means that index is absent. Skip its getVectors call,
>   then continue checking the remaining plan.
> - Every Left is a read failure, including authentication, timeout and
>   throttling failures. Never convert an error to absence.
> - For an existing index, check definition compatibility using existing
>   binding rules before any mutation. Refuse incompatible definitions
>   without calling ensureIndex.
> - Read all planned keys in batches supported by the existing contract,
>   at most 100 per call.
> - Refuse foreign or indeterminate ownership and any failed batch.
> - Preserve the existing model-change rejection.
>
> Boundary
> Use an existing entry point with the complete plan before staging begins.
> If the baseline has only per-store entry points, implement the standalone
> check and demonstrate ordering through a local test driver with a recording
> write step. Explicitly report that production orchestration remains pending.
> Avoid expanding this order into orchestration redesign.
>
> Required independent tests
> T1 — Late collision
> All graph reads and the first vector batch pass. A key in a later vector
> batch belongs to another run. Include a non-Neptune subject such as topicId.
> Assert refusal and zero attempted writes across every observed mutating port.
>
> T2 — Late read failure
> After the same successful prefix, inject a later getVectors failure.
> Also cover a graph read failure after an earlier graph lookup succeeded.
> Assert the read-failure outcome and zero attempted writes.
>
> T3 — Graph rules
> Cover foreign node and relationship ownership, missing ownership, same-run
> replay, identical shared DatasetSnapshot, changed snapshot properties,
> unknown classification and a collision after an earlier absent ID.
>
> T4 — R8-1
> Cover absent index, compatible index, incompatible definition, model
> mismatch and every supported failure class on getIndex/getVectors.
> An absent first index must not hide a collision in a later index.
> Assert getIndex-before-getVectors ordering.
>
> T5 — Positive control
> Using the same driver and spies as T1/T2, a clean mixed plan reaches the
> recording write step exactly once, after the final required read.
>
> Instrument attempted mutations at method entry, including failed or
> rolled-back writes. Seed fixtures before observation starts.
> Observe staged S3 objects/manifests, Neptune submissions, index creation,
> vector puts and any other mutator reachable from the tested boundary.
> An unchanged final fake state alone is insufficient evidence.
>
> Execution and process
> 1. storage-engineer implements and runs focused module gates.
> 2. test-engineer adds independently derived adversarial tests.
> 3. Repair findings within ownership scope and rerun affected gates.
> 4. Obtain code-reviewer approval on the stabilized snapshot.
> 5. Run the final gate with JDK 17:
>    sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check
> 6. If reviewed files change, refresh the affected review and verification.
>
> Use Edit/Write for authored source, tests and documentation within each
> owner's scope. Keep evidence and temporary artifacts within authorized
> project paths. Existing formatter/build/test commands may run normally.
> On a guard denial, stop and report the operation and reason before
> attempting another route. Preserve all prior process findings and evidence.
>
> Return an English acceptance package containing exact changed paths,
> test names and commands, counts and exit codes, reviewer verdict,
> T1/T2/T5 call traces, reviewed/tested file hashes, fake-only limitations,
> and remaining producer/consumer dependencies.
>
> Authority ends at the local acceptance package. Owner acceptance, staging,
> commit, loader-lock wiring, merge, rebase, push, cleanup, AWS execution,
> external provider calls and spending require separate approval.

## 2. Baseline check (orchestrator, before any edit)

- Branch `phase-07-storage-local`, HEAD `47c79145031883a05dde1c192923395282ed194c`, as expected.
- The index is empty (0 cached paths).
- The working tree is clean: `git status --porcelain --untracked-files=all` shows 0 entries.
- No unexpected work and no discrepancy.

## 3. Entry points and scope determination (orchestrator, read-only)

**No complete-plan entry point exists.**
- `CrossStorePublisher` drives per-store `StageLoader`s, which expose only `store` and
  `loadAndVerify()` (`replay/CrossStore.scala:16-19`).
- Neptune and vectors have per-store entry points only:
  - `NeptuneGraphLoader.load(NeptuneLoadInput)` (`neptune/BulkLoad.scala:453`);
  - `VectorLoader.load(VectorIndexSpec, Vector[VectorDocument])` (`vectors/VectorLoader.scala:314`).
- So under the human's Boundary clause, the guard is a **standalone check**. Ordering is shown by a
  local test driver with a recording write step, and **production orchestration remains pending**.

**Existing pieces the guard reuses:**
- **Graph plan:** `LoadFileBuilder.build(input)` (`LoadFiles.scala:649`), or
  `NeptuneGraphLoader.prepare`, which builds and validates. Plus `LoadFileParser.parse`
  (`LoadFiles.scala:124`), which yields `NodeRow` and `RelationshipRow` with id, label or type,
  endpoints and properties.
- **Graph reads:** `GraphReadPort.node` and `GraphReadPort.relationship` (`BulkLoad.scala:73-76`).
  The same-run content comparison is the existing `verify` rule: label or type, endpoints and
  properties equal (`BulkLoad.scala:427-451`).
- **Run-less node:** DatasetSnapshot is run-less (R028 D-3, `LoadFiles.scala:521-531`).
- **Vector plan:** `VectorLoader.record(spec, doc)` (`VectorLoader.scala:164`) gives each document's
  key and metadata. `VectorIndexSpec.definition` is the definition the binding requires.
- **Vector reads:**
  - `VectorStorePort.getIndex` returns `Either[StoreFailure, Option[IndexDefinition]]`.
  - `getVectors` takes at most `VectorLimits.MaxGetVectors` (100) keys per call.
- **Existing binding rules:**
  - an existing index must equal `spec.definition` (`ensureIndex`, `VectorLoader.scala:201-225`);
  - the binding object pins model and configuration (`bindingRef`/`bindingBytes`, `:135-161`);
  - the record-level model-revision mismatch is in `classify` (`:242-254`).
- **Mutating ports reachable from the per-store loaders:**
  - `ObjectStorePort.putIfAbsent`: staged CSVs, manifests, text, binding;
  - `NeptuneLoaderPort.startLoad`;
  - `VectorStorePort.createIndex` and `VectorStorePort.putVectors`;
  - `ConditionalTablePort.putItem` and `ConditionalTablePort.updateItem`;
  - `BatchWritePort`.

**Smallest exact file scope:**

| Owner | Path | Change |
|---|---|---|
| storage-engineer | `modules/storage/src/main/scala/scholarchain/storage/replay/PreWriteGuard.scala` | new: the standalone whole-plan guard |
| storage-engineer | `modules/storage/src/test/scala/scholarchain/storage/replay/PreWriteGuardSpec.scala` | new: module tests, including the local driver with a recording write step |
| storage-engineer | `modules/storage/STORAGE.md` | modified: one new section only |
| test-engineer | `tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/PreWriteGuardAdversarialSpec.scala` | new: T1-T5 |
| orchestrator | `docs/agent-runs/phase-07/phase-7c/016…` onward, plus `gates/` | evidence |

**Scope rules:**
- No existing source, test, golden or build file changes. `HANDOFFS.md` is unchanged in this order;
  producer and consumer dependencies go in the acceptance package.
- If an existing file must change, for example a visibility change, the agent stops and reports
  BLOCKED-ON with the reason. The orchestrator then decides within the human's `modules/storage/**`
  authorization and records the decision.

## 4. Work order WO-7C-2 (S3 storage-engineer, then T3 test-engineer, R3 review, final check)

Build variant: `storage` only (Scala 3). The 2.12 boundary is not crossed.

**Guard contract (storage-engineer may choose names and shapes and document them):**
- **Input:** one complete plan.
  - The graph part is a `NeptuneLoadInput` (or its prepared files) and its load run.
  - The vector part is zero or more `(VectorIndexSpec, Vector[VectorDocument])` pairs, one per bound
    physical index.
  - A plan that fails existing build or validation is refused before any read.
- **Reads only.** The guard calls only `GraphReadPort`, `VectorStorePort.getIndex` and
  `VectorStorePort.getVectors`, and `ObjectStorePort.get` if it reads the binding object. It never
  calls a mutator.
- **Output:** Passed, or Refused with every reason found. A read failure is a distinct, reported
  outcome, never converted to absence or to pass.
- **Graph:**
  - Every planned node and relationship ID is read.
  - Absent clears the check.
  - Run-owned elements are those whose rows carry `runId`: every node class except DatasetSnapshot,
    and every relationship. If such an element exists, it needs a readable, well-formed stored
    `runId` equal to the plan's load run. Foreign, missing or malformed ownership is refused.
  - Same run: the existing content rule applies. Label or type, endpoints and properties must be
    equal, or the element is refused.
  - DatasetSnapshot is the sole run-less class. If it exists, its label and its complete canonical
    properties must equal the planned row.
  - An explicit classification list is required. An unknown node label or relationship type, in the
    plan or in a stored element, is refused. Any read failure is refused.
- **Vectors (R8-1):** for each bound index:
  1. Call `getIndex` first.
  2. `Right(None)` means absent: skip `getVectors` for that index and continue to the next one.
  3. Any `Left` is a read failure.
  4. `Right(Some(d))`: `d` must equal `spec.definition`, or the index is refused without any
     `createIndex` or `ensureIndex`.
  5. Apply the binding rule. Refuse a stored binding that pins another model or configuration. That
     is a read-only `get` of the binding object; storage-engineer must document whether this is
     needed, given the existing rule.
  6. Read every planned key with `getVectors` in groups of at most 100.
  7. Refuse any stored record whose metadata `runId` is another run, missing or malformed.
  8. Refuse any stored record of another embedding model or configuration revision (the
     model-change rejection).
  9. Refuse any failed batch.
- **Order:** reads may stop early or collect all reasons; document which. No write happens in either
  case.
- **Ordering demonstration:** a local driver in the tests calls the guard and, only on Passed, calls
  one recording write step. Spies record every mutator call at method entry, including calls that
  fail.
- **Locks:** not wired. Loads stay serialized.

**Process rules (record 009 carried forward):**
- All authored edits use Edit or Write, within the agent's own paths.
- No Bash, python or heredoc writer.
- No test-source text in Bash commands.
- Stop on any guard or classifier denial and report it.
- No writes outside the project, no log files, no git writes.
- One sbt process at a time, on JDK 17.
