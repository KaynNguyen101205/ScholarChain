# Record 052: human authorization of WO-7C-5 (local binding render/verify tool), and the work order

- Section 1 is the human's authorization, verbatim. The orchestrator authored none of it.
- Sections 2 and 3 are the orchestrator's checkpoint and work order.

## 1. The human's authorization (verbatim, received 2026-11-14)

> WO-7C-5 — Implement the local binding render/verify tool
>
> I authorize implementation, local tests and independent review on:
> ~/ScholarChain-phase07-storage
> branch phase-07-storage-local
> baseline 1581466181be4eac23bd164497bdb3dd8c1800d6
>
> Verify the actual checkpoint and preserve unrelated work. Continue from
> the accepted binding v2 implementation. Preserve the current wire schema.
>
> Implementation
> - Add modules/storage/src/main/scala/scholarchain/storage/vectors/IndexBindingTool.scala.
> - Expose render and verify as locally executable commands suitable for P13.
> - render must use IndexBindingV2.bytes and its existing CanonicalJson.pretty
>   path. Reuse decoding and validation logic. If necessary, extract the
>   smallest shared helper from IndexBinding.scala while preserving the strict
>   reader's behavior.
> - verify must read the supplied file's raw bytes and validate them through
>   IndexBinding.parse. It must not normalize or repair its input.
> - Report byte length and SHA-256 as sha256:<64 lowercase hex>, computed from
>   the actual output/input bytes.
> - Keep diagnostics separate from binding.json. Return a nonzero exit code
>   on invalid input or unsuccessful verification.
> - Define output-file handling explicitly. Preserve an existing file with
>   different contents and report the conflict.
> - Keep resource provisioning and binding publication outside this tool.
>
> Ownership
> - storage-engineer owns main code, module tests and modules/storage docs.
> - test-engineer owns independent tests under tests/adversarial/storage/**.
> - code-reviewer reviews read-only.
> - Record evidence under the Phase 7 agent-runs directory using new records.
> - Use Edit/Write for authored files within each owner's scope. Report a
>   guard denial before attempting another route.
>
> Required local acceptance evidence
>
> 1. Valid rendered file
> Run the actual render command on a synthetic binding input. Include a
> valid value requiring JSON escaping to exercise the shared codec.
> Run verify on the resulting file.
> Independently calculate its byte length and SHA-256 from disk.
>
> Seed a fake ObjectStorePort with the exact rendered bytes at the fixture's
> configured ordinary-S3 bucket/prefix and binding relative key. Invoke
> GuardedRunCoordinator.execute with matching provisioned fake targets.
> Show that the raw bytes read by P7 equal the file bytes, the run succeeds,
> and run-targets-v2.bindings[].bindingSha256 equals the independently
> calculated file digest. Provisioning belongs to fixture setup and must be
> outside the observed loader interval.
>
> 2. One extra LF
> Copy the valid file and append exactly one byte 0x0A. Verify that its length
> is valid_length + 1 and its prefix equals the entire valid file.
> Run the actual verify command and show rejection with a nonzero exit code.
>
> Use a separate fresh run and fake ledger, with otherwise matching inputs,
> and place these exact malformed bytes at the expected binding locator.
> Invoke execute and show refusal before stage dispatch, zero attempted stage
> data writes, zero binding writes/index creation, and zero publication
> pointer writes. Count ledger/TARGETS/lock operations separately.
> Count mutation attempts at method entry.
>
> Use the same observing ports for the positive and negative cases so the
> positive control establishes that the write counters see actual dispatch.
>
> Verification and handoff
> - Run focused tool/module and independent adversarial tests.
> - Obtain code-reviewer approval on the stabilized delta.
> - Run the final Java 17 gate:
>   sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 check
> - Refresh affected verification and review if reviewed files change.
>
> Return the English acceptance package with:
> - exact changed paths and reviewed/tested hashes;
> - actual executable render/verify commands for P13, including the class
>   name and required local classpath or sbt invocation;
> - valid fixture input, file paths and complete object locator;
> - byte lengths and full sha256:<hex> digests for both files;
> - actual exit codes and traces for both coordinator cases;
> - stored bindingSha256 from the successful run;
> - focused/full gate results and reviewer verdict;
> - fake-port limits and any unresolved findings.
>
> Stop at the acceptance package. Owner acceptance, staging, commit, merge,
> push, cloud/provider execution and spending await separate decisions.

## 2. Checkpoint (orchestrator)

- Branch `phase-07-storage-local`.
- HEAD `1581466181be4eac23bd164497bdb3dd8c1800d6`.
- The index is empty and the working tree is clean, so there is no unrelated work.
- `IndexBinding.scala` provides:
  - `IndexBindingV2.bytes`, which is `CanonicalJson.pretty(wire)` (`:73`);
  - `IndexBinding.parse(ByteContent)` (`:216`);
  - `IndexBinding.expected(...)` (`:134`);
  - `IndexBinding.relativeKey(bucket, indexName)` and `ref(zones, bucket, indexName)` (`:103-107`).
- `build.sbt:187` sets `Test / fork := true`. Main `run` is not forked.

## 3. Work order WO-7C-5

**Build variant:** storage only (Scala 3).

### S12: storage-engineer

**Paths:**
- new `modules/storage/src/main/scala/scholarchain/storage/vectors/IndexBindingTool.scala`;
- the smallest necessary change to `vectors/IndexBinding.scala`, a shared decode helper with the
  strict `parse` unchanged in behavior;
- a new module test, `modules/storage/src/test/scala/scholarchain/storage/vectors/IndexBindingToolSpec.scala`;
- `modules/storage/STORAGE.md`, one new section only.

Any other existing file: stop and report. No build change.

**Tool contract.** Exact names and choices are the agent's, but must be documented.

1. **`render <input> <output>`:**
   - The input is a JSON file holding the binding fields. Key order and whitespace are free, and it
     is decoded by the shared decoder.
   - It is validated with the same rules as `parse`, apart from the canonical-bytes rule, which
     applies only to `parse`.
   - The output bytes are exactly `IndexBindingV2.bytes`.
   - **Output-file handling:**
     - if the output does not exist, it is created;
     - if it exists with identical bytes, the result is success and the file is untouched;
     - if it exists with different bytes, it is preserved, the conflict is reported, and the exit
       code is nonzero.
   - A write must never partially overwrite an existing file. For example, write to a temporary file
     in the same directory and move it into place only when no target exists, or use create-new
     semantics.
2. **`verify <file>`:**
   - Read the raw bytes.
   - Run `IndexBinding.parse`, with no normalization or repair.
   - Exit 0 only if `parse` succeeds.
3. **Report:**
   - Both commands report `bytes=<length>` and `sha256:<64 lowercase hex>`, computed from the actual
     output or input bytes.
   - The report goes to stdout or stderr, never into `binding.json`.
   - Invalid input, I/O errors, conflicts and verification failures all give a nonzero exit code, and
     distinct codes are documented.
4. **Entry point:**
   - A `main(args)` that calls `sys.exit(code)`.
   - A pure `run(args, out, err): Int` for in-process tests.
   - Document the exact P13 invocation:
     - the class name;
     - how to obtain the local runtime classpath, for example from
       `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "export storage/Runtime/fullClasspath"`;
     - `java -cp <classpath> scholarchain.storage.vectors.IndexBindingTool …`.
   - Do not rely on non-forked `sbt runMain` for exit codes. Document how it behaves if you mention
     it.
5. **No provisioning or publication.** The tool never writes to any object store and never creates
   an index.
6. **JSON escaping:** determine which binding field's validation grammar admits a value that
   requires JSON escaping (for example `"`, `\` or a control character) and use one in the synthetic
   input. **If no field's existing validation admits such a value, report that with the exact rule
   and stop.** Do not widen validation.
7. **Module tests:**
   - render/verify round trip;
   - the escaping value, if one is admitted;
   - verify rejects one extra LF (0x0A), reformatted input and v1 input, each with a nonzero code;
   - output-file conflict preserved;
   - identical existing output accepted;
   - digest and length match bytes computed independently.

### T8: test-engineer

**Scope:** `tests/adversarial/storage/**`.

Add `IndexBindingToolAdversarialSpec` with the record 052 §1 evidence items 1 and 2, written
independently.
- Render with the tool's entry point into a temporary directory under the build's target or test
  temp area. Do not write into source trees.
- Compute the file length and SHA-256 independently.
- Seed the fake object store with exactly those file bytes at `IndexBinding.ref(...)` for the
  fixture zones and bucket.
- Provision the index as fixture setup, outside observation.
- Run `GuardedRunCoordinator.execute` with spies counting at method entry:
  - ledger, TARGETS and lock writes, separately;
  - stage data writes;
  - binding writes and `createIndex` calls;
  - pointer writes.
- **Positive case:** Published, the binding bytes read equal the file bytes, and the stored
  `run-targets-v2` `bindingSha256` equals the independent digest.
- **Extra-LF case:**
  - the file is the valid bytes plus `0x0A`, with length valid + 1 and the valid file as its prefix;
  - `verify` returns nonzero;
  - a fresh ledger with the same inputs and those bytes at the locator → refused before dispatch,
    with B = P = C = 0.
- Use the same observing ports for both cases.

### Then

1. Orchestrator CLI evidence: the actual `java -cp` render and verify runs, with output files under
   `docs/agent-runs/phase-07/phase-7c/gates/S12/`, and exit codes, lengths and digests recorded.
2. R10 review.
3. The final JDK 17 check.
4. The acceptance package.

### Process rules (carried forward)

- Edit/Write only. No Bash writers. No Scala text in Bash.
- Stop on any denial.
- No writes outside the project, no logs, no git writes.
- One sbt at a time.
