# Record 024: human acceptance of WO-7C-2, evidence reconciliation and commit preparation

- Section 1 is the human's decision, verbatim. The orchestrator authored none of it.
- Sections 2 to 5 are the orchestrator's factual records.
- Records 001-023 are unchanged. Record 023's SHA-256 before this record was written:
  `dc316a888aad27fbc1e7dbff773de6d4660e171cae6cdc910396f2a5177bf096`.

## 1. The human's decision (verbatim, received 2026-11-13)

> I approve WO-7C-2 for local acceptance and one local commit, subject to the evidence checks below. Use phase-07-storage-local with expected parent 47c79145031883a05dde1c192923395282ed194c.
>
> Before staging, reconcile the T1, T2 and T5 summaries in record 023 with the existing adversarial test evidence. Cite the suite cases and log or trace locations. For T1 and the late-vector T2 case, identify the successful first batch, the second-batch outcome, the write-step count and the attempted-mutation count. For T5, identify the final read, the single entry into the write step and the first observed loader mutation through the same spies. Reconcile the phrase "10 reads" using the actual counting convention. If only the prose count is inaccurate, record the correction in the new decision record and preserve record 023. If the evidence does not establish zero attempted writes on refusal/failure or read-before-write ordering on success, stop before acceptance or staging and report the gap.
>
> Once those checks pass, record my acceptance of the standalone guard at the reviewed and tested local snapshot. I accept its collect-all read behavior and the precedence read failure > refusal > pass. The demonstrated ordering applies to the local driver and observed fake ports. Carry forward the validation-drift risk, fixture limits, R3-3 and R4-1. Production orchestration and lock wiring remain pending. Loads stay serialized.
>
> Verify the branch, parent, empty index and full hashes of the four files listed in record 023 against the R4 and final-check snapshot. Reuse the passing Java 17 gate if those hashes match. Use Write for the new owner-decision record. Freeze a literal inventory comprising the four reviewed files, records 016–023, the new decision record and only the gate evidence added by WO-7C-2. Preserve the WO-7C-1 evidence already committed at the parent. Verify staged paths and blob hashes against the inventory and report whitespace findings before committing.
>
> Commit once with subject:
> phase-07 storage-engineer: add local pre-write collision checks
>
> Return the full commit and parent SHAs, path count, inventory verification, final git status and a short English HQ handoff. Stop after the local commit. This approval covers no production wiring, merge, rebase, push, cleanup, AWS execution, provider calls or spending.

## 2. Evidence reconciliation: T1, T2 and T5 (orchestrator, read-only)

**Sources:**
- **Suite:** `tests/adversarial/storage/src/test/scala/scholarchain/adversarial/storage/PreWriteGuardAdversarialSpec.scala`, hash `a39f2940…ce75`. That is the reviewed and tested hash.
- **Log:** `gates/check-7c2/check.log`, the final `check`. Each test prints its call log with `info(…)`.
  - The adversarial traces start at these log lines:
    - T1: line 2957;
    - T2 (vector batch): line 2967;
    - T5: line 3023.
  - The test-result lines are:
    - T1: line 2956;
    - T2: lines 2966, 2976 and 2986;
    - T5: line 3022.
  - The same test names appear in `gates/T3/testOnly.log` at lines 39, 49, 59, 69 and 105.

**Instrumentation in the suite:**
- Each spy appends a `Call` to the shared log on method entry, before delegating. For example, `SpyObjects.putIfAbsent` logs at line 71, and `getVectors` logs at line 134.
- `MutatorOps` (lines 59-67) lists seven operations:
  - `s3.putIfAbsent`;
  - `neptune.startLoad`;
  - `vectors.createIndex` and `vectors.putVectors`;
  - `ddb.putItem`, `ddb.updateItem` and `ddb.batchPut`.
- `drive` (lines 477-487):
  - asserts the log is empty after seeding;
  - runs the guard;
  - only on `passed`, increments `writeSteps`, logs a STEP and runs the write step through the same spies.
- `assertNoWrites` (lines 516-524) asserts:
  - a log count of 0 for each `MutatorOps` operation;
  - no Write calls;
  - `writeSteps == 0`;
  - no STEP;
  - unchanged fake counters.

### T1: "T1 late collision: a later-batch topicId key of another run is refused with zero writes" (lines 640-661)

- **First batch successful:**
  - `getVectorsOn(topic)` is asserted to be `[100, 50]` (line 658).
  - Key 120 is asserted absent from batch 1 and present in batch 2 (line 659).
  - The outcome has exactly one finding, `FOREIGN_OWNERSHIP` on key 120 (lines 650-651). So batch 1 (keys 0-99), all 3 node reads and all 2 relationship reads produced no finding.
- **Second-batch outcome:** the 50-key read succeeded and returned run B's record for key 120, which was refused. The overall outcome is `Refused`.
- **Write-step count:** 0. `assertNoWrites` checks `writeSteps == 0` and that no STEP was logged (line 652).
- **Attempted-mutation count:** 0, on every one of the 7 `MutatorOps` operations, counted at method entry (line 652).
- **Trace in the log** (line 2957 onward): `R graph.node x3`, `R graph.relationship x2`, `R getIndex profile`, `R s3.get binding profile`, `R getIndex topic`, `R s3.get binding topic`, `R getVectors topic [100 keys]`, `R getVectors topic [50 keys]`. There is no STEP and no W.

### T2, late vector batch: "T2 late read failure: a failed later getVectors batch is a read failure, zero writes" (lines 667-682)

- **First batch successful:**
  - The scripted failure is keyed `(topic, 1)`.
  - `ScriptedVectors.getVectors` (lines 230-242) counts calls per index from 0, so call 0 (the 100-key batch) is delegated and succeeds. Only call 1 fails.
  - The outcome has exactly one failure and no refusals (lines 676-678).
- **Second-batch outcome:**
  - The spy logs the 50-key `getVectors` at entry. The test asserts the batch sizes were `[100, 50]` (line 679).
  - The call then fails with the injected class, for each of the 4 `FailureClass` values (line 668), giving `ReadFailed` with `READ_FAILURE` on the topic index.
- **Write-step count:** 0 (line 680).
- **Attempted-mutation count:** 0, on all 7 operations, for each of the 4 failure classes (line 680).
- **Trace in the log** (line 2967 onward, for the TRANSIENT case): the same 8 lines as T1. There is no STEP and no W.

The two graph T2 cases are at lines 684-715. Both assert `ReadFailed` and `assertNoWrites`, and each asserts an earlier successful graph read before the failure (lines 694-696 and 712-713).

### T5: "T5 positive control: a clean mixed plan reaches the write step once, after the last read" (lines 1212-1250)

- **Final read:**
  - `guardCalls.last` is asserted to be `vectors.getVectors` on the topic index, with exactly keys 100-149, the final 50-key batch (lines 1239-1241).
  - Every guard call before STEP is asserted to be a Read (line 1225).
- **Single entry into the write step:** `writeSteps == 1`, and exactly one STEP is in the log (lines 1219-1220).
- **First loader mutation:**
  - The first Write index is asserted to be greater than the STEP index (line 1226).
  - In the logged trace (line 3023 onward), the line after `STEP write-step` is `W s3.putIfAbsent adv-graph/neptune-load/csv x3`. This is the Neptune loader staging its CSV files through `SpyObjects`.
  - Then follow `W s3.putIfAbsent …/manifest` and `W neptune.startLoad …`.
- **The spies are not vacuous:** every `MutatorOps` operation except `ddb.updateItem` is asserted to appear after STEP (line 1245).

### Correction to record 023's "10 reads"

- Record 023 §3 says T5 has "the same 10 reads as T1". **That count is wrong.**
- **Convention:** one read is one spy-logged Read call.
- The guard's reads in T1, in T2 (vector batch) and in T5 are:
  - 3 `graph.node`;
  - 2 `graph.relationship`;
  - 2 `vectors.getIndex`;
  - 2 `s3.get` of a binding object;
  - 2 `vectors.getVectors`.
- That is **11 read calls**, shown as **8 lines** in the collapsed trace.
- Record 023 is preserved unchanged, and this record carries the correction.
- In the module suite's traces (record 017), the full-graph fixture made 40 reads before the marker, which is a different fixture.

**Conclusion:**
- The evidence establishes zero attempted writes on refusal (T1) and on read failure (T2, every case), counted at method entry on every observed mutator.
- It establishes read-before-write ordering on success (T5).
- Both hold for the local driver over the observed fake ports. No gap was found.

## 3. Acceptance as recorded

**Accepted:**
- The standalone `PreWriteGuard`, at the reviewed and tested local snapshot (§4).
- Its collect-all read behavior.
- Its precedence: read failure, then refusal, then pass.

**Scope:** the demonstrated ordering applies to the local driver and the observed fake ports only.

**Carried forward (open):**
- The validation-drift risk: `prepare` and `classify` are copied, and the equivalence tests cover only the causes they exercise.
- The fixture limits: the adversarial graph fixture covers works only, and planned unknown classes are tested only through the helper functions.
- R3-3 and R4-1 (both Info).
- Production orchestration and lock wiring remain pending. Loads stay serialized.

## 4. Pre-staging verification (orchestrator)

- **Branch and HEAD:** branch `phase-07-storage-local`, HEAD `47c79145031883a05dde1c192923395282ed194c`.
- **Index:** empty, with 0 cached paths.
- **Snapshot files:** `sha256sum -c gates/check-7c2/pre-check.sha256` reports 4/4 OK, matching the hashes in record 023 §1. These are the R4-reviewed and final-check snapshot.
  - `PreWriteGuard.scala`: `0b382d0e480fccca90743ae3d7b2d018bd8a2ffae1298e6d9b928b9627b06da5`
  - `PreWriteGuardSpec.scala`: `2dcf5f6f3620f86cdee5ec78e4dadf04dc8d0b66629aa7df6c17c9ed9ccbad1e`
  - `STORAGE.md`: `1465f4e3f9517b0c979bcc35303345e82ae8103b69a87e862a433c2963e1038e`
  - `PreWriteGuardAdversarialSpec.scala`: `a39f294093a8df65a4bb2c1c0500185da9f6ac2431fee70f16aa9c12b968ce75`
  - **The passing gate (record 022) is reused.**
- **Working tree:** it holds exactly the four files, records 016-023 and the WO-7C-2 gate files under `gates/S3`, `gates/T3`, `gates/S4` and `gates/check-7c2`.
- **WO-7C-1 evidence:** the 30 Phase 7C paths already committed at the parent are untouched.

## 5. Inventory rule

The literal allowlist contains:
- the four reviewed files;
- records 016-024;
- the WO-7C-2 gate files under `gates/S3`, `gates/T3`, `gates/S4` and `gates/check-7c2`.

It excludes:
- any `target/` path;
- `.claude/.last-test-run`;
- scratchpad files;
- harness task output;
- every path already committed at the parent.

## 6. PD-7C-4: classifier denial of the scratchpad inventory command (orchestrator, open)

- **What was attempted:** the orchestrator ran one Bash command, after this record was first written,
  intended to freeze the commit inventory. It would have:
  - created `…/scratchpad/7c2-commit/` in the session scratchpad;
  - written `allowlist.txt` there, with the literal path list;
  - written `inventory.sha256` there, hashed with `sha256sum`;
  - compared the allowlist with `git status --porcelain`.
- **The denial:** the Claude Code auto-mode classifier denied it. Its stated reason was
  "[Destructive or Unwanted Actions]".
- **The command did not run.** It wrote no file, in the scratchpad or anywhere else, and staged
  nothing. The index stayed empty.
- **What followed:** the orchestrator stopped and reported the denial without trying another route.
  The human then selected option 2: one in-project inventory file, written with the Write tool at
  `docs/agent-runs/phase-07/phase-7c/gates/commit-7c2/inventory.sha256`. The denied scratchpad command
  is to stay unexecuted.
- **Relationship to PD-7C-3:** this is a separate event. PD-7C-3 (record 013, record 015 §3) was a
  denied heredoc write of a record. PD-7C-4 is a denied scratchpad inventory command.
- **Status:** PD-7C-4 is open. PD-7C-1, PD-7C-2 and PD-7C-3 remain open, and PD-7B-1 to PD-7B-4 are
  tracked separately.

## 7. Inventory rule as amended by the human's option-2 decision

- The decision says "34 expected paths", plus the inventory file, for 35 commit paths.
- **Discrepancy:** a read-only enumeration after the §6 edit counts **25** paths that differ from
  HEAD `47c7914`:
  - the 4 reviewed files;
  - 9 records (016-024);
  - 12 WO-7C-2 gate files: 3 each under `gates/S3`, `gates/T3`, `gates/S4` and `gates/check-7c2`.
- With the inventory file, that gives **26** commit paths, not 35.
- The first draft of this section said "the 21 WO-7C-2 gate files". That was an orchestrator error,
  corrected here before any inventory was frozen.
- Under the decision ("If the paths or hashes differ … stop and report"), no inventory was written
  and nothing was staged, pending the human's confirmation.
- The inventory file's own SHA-256 is computed separately and is not listed inside it.
- The inventory lists record 024's final hash, taken after this section was added.
