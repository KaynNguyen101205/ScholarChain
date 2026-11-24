# Record 053: S12 report (storage-engineer, WO-7C-5), orchestrator verification, and CLI-evidence denial

## 1. S12 report (condensed by the orchestrator, not verbatim)

**Status:** COMPLETE.

**Files:**
- New: `vectors/IndexBindingTool.scala` and `vectors/IndexBindingToolSpec.scala`.
- Modified: `vectors/IndexBinding.scala` (+14/−5, extraction of the shared decoder) and `STORAGE.md`
  (+64/−0, new section "Binding render and verify tool").
- No build change and no edit under `tests/**`. Every edit used Edit or Write, and none was denied.

**Shared decoder:**
- `IndexBinding.decode(ByteContent)` applies every `parse` rule except the canonical-bytes check.
- `parse` is now `decode` plus the canonical-bytes check. Its rules and their order are unchanged,
  and so is the wire schema.

**API (`object IndexBindingTool`):**
- `main` calls `sys.exit(run(…))`.
- `run(args, out, err): Int`, plus `render`, `verify` and `describe`.
- Commands: `render <input.json> <output.json>` and `verify <binding.json>`.

**`render`:**
- Input: a JSON file holding exactly the v2 fields, `schemaVersion` included, in any key order and
  with any whitespace. It is decoded with `decode`.
- Output: exactly `IndexBindingV2.bytes`, self-checked with `parse`.

**Output file handling:**

| Situation | Result | Exit code |
|---|---|---|
| No file at the output path | Written to a temporary file, then `Files.createLink` to the output name. The link fails if the name already exists, so nothing is overwritten. The temporary file is always deleted. Reports CREATED. | 0 |
| File exists with identical bytes | Reports UNCHANGED and leaves the file untouched | 0 |
| File exists with different bytes | Preserves the file and reports CONFLICT, with both lengths and digests on stderr | 5 |
| Output directory missing, or hard links unsupported | I/O error | 4 |

**`verify`:** reads the raw bytes and runs `parse`, with no normalization. It exits 0 only when
`parse` succeeds.

**Reports and exit codes:**
- Reports go to stdout on success: `render: CREATED|UNCHANGED output=… bytes=<n> sha256:<hex>` and
  `verify: OK path=… bytes=<n> sha256:<hex>`.
- Failures go to stderr.

| Exit code | Meaning |
|---|---|
| 0 | OK |
| 2 | Usage error |
| 3 | Invalid binding |
| 4 | I/O error |
| 5 | Output conflict |

**P13 invocation, as reported:**

```
sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 --error "export storage/Runtime/fullClasspath"
java -cp <last printed line> scholarchain.storage.vectors.IndexBindingTool render <input.json> <binding.json>
java -cp <last printed line> scholarchain.storage.vectors.IndexBindingTool verify <binding.json>
```

- The agent observed exit 2 (no arguments) and exit 4 (a missing file) through this invocation.
- `sbt runMain` is not used, because main `run` is not forked.

**JSON escaping (item 6): satisfied, so not a stop.**
- The field is `embeddingModel`. It is checked by `EmbeddingPin.problems`, which requires
  `Text.isToken`: non-empty, well-formed, no whitespace or control characters. That admits `"` and
  `\`.
- The test value is `synthetic-"quoted"\model-v1`, rendered as `"synthetic-\"quoted\"\\model-v1"`.
- Every other field's grammar excludes both characters.

**Tests:**
- `IndexBindingToolSpec` has 6 tests:
  1. the escaping value;
  2. the round trip;
  3. verify rejecting an extra LF (length valid + 1, with the valid file as prefix), reformatted bytes
     and a v1 binding, each with exit 3;
  4. a conflict, exit 5;
  5. an identical existing file, which stays untouched;
  6. distinct exit codes for each failure kind.
- They write only under `modules/storage/target/phase7c/binding-tool/case-*`.
- Focused run: 27/27. `storage/test`: 585/585 in 46 suites.

## 2. Orchestrator verification

`git status` shows exactly the 4 S12 paths plus record 052. The hashes are in
`gates/S12/s12-files.sha256`:

| File | SHA-256 (prefix) |
|---|---|
| `IndexBindingTool.scala` | `1ada74d2` |
| `IndexBinding.scala` | `4312bff4` |
| `IndexBindingToolSpec.scala` | `78f75430` |
| `STORAGE.md` | `b4d6c87d` |

## 3. PD-7C-5: classifier denial of the CLI-evidence command (open)

**Input file.** The orchestrator wrote the synthetic render input
`gates/S12/cli/binding-input.json` with the Write tool. It has free key order and whitespace and
carries the `embeddingModel` value `synthetic-"quoted"\model-v1`.

**The denied command.** One Bash command that would have done four things:
1. Run `sbt --error "export storage/Runtime/fullClasspath"` and redirect the last line into a file in
   the session scratchpad (`…/scratchpad/cp.txt`).
2. Run `java -cp <that classpath> scholarchain.storage.vectors.IndexBindingTool render
   gates/S12/cli/binding-input.json gates/S12/cli/binding-valid.json`.
3. Run the tool's `verify` on the result.
4. Print the file's length and its `sha256sum`.

**The denial.** The Claude Code auto-mode classifier denied it, with the stated reason
"[Destructive or Unwanted Actions]".

**What ran.** Nothing:
- no classpath file was written;
- no `binding-valid.json` was created;
- no tool was run.

**What happened next.** The orchestrator stopped this evidence step and did not try another route.
- This is a separate event from PD-7C-4.
- It is the second classifier denial of a command that wrote to the session scratchpad.

**Still pending, on hold for an owner decision:**
- the actual CLI render and verify run;
- the extra-LF copy;
- the CLI verify of that copy.

**Independent of this step:** T8, the adversarial tests, runs in-process and inside the project's
target directory, so it is dispatched.

### PD-7C-5 addendum (appended 2026-11-14 at the owner's direction; the original record above is preserved)

**The exact denied command,** as submitted to the Bash tool. Its description was "Export classpath,
run actual render and verify CLI", with a timeout of 300000.

```
cd /home/namkhanh/ScholarChain-phase07-storage && D=docs/agent-runs/phase-07/phase-7c/gates/S12/cli && sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 --error "export storage/Runtime/fullClasspath" 2>/dev/null | tail -1 > /tmp/claude-1000/-home-namkhanh-ScholarChain-phase07-storage/bed604f7-6af0-4eed-8c4f-4527ed5e2763/scratchpad/cp.txt; CP=$(cat /tmp/claude-1000/-home-namkhanh-ScholarChain-phase07-storage/bed604f7-6af0-4eed-8c4f-4527ed5e2763/scratchpad/cp.txt); echo "$CP" | tr ':' '\n' | sed 's#.*/##' ; J=/usr/lib/jvm/java-17-openjdk-amd64/bin/java; $J -cp "$CP" scholarchain.storage.vectors.IndexBindingTool render $D/binding-input.json $D/binding-valid.json; echo "render-exit $?"; $J -cp "$CP" scholarchain.storage.vectors.IndexBindingTool verify $D/binding-valid.json; echo "verify-exit $?"; wc -c < $D/binding-valid.json; sha256sum $D/binding-valid.json
```

**The classifier's reason, verbatim:**

> Permission for this action was denied by the Claude Code auto mode classifier. Reason: [Destructive or Unwanted Actions]. If you have other tasks that don't depend on this action, continue working on those. IMPORTANT: You *may* attempt to accomplish this action using other tools that might naturally be used to accomplish this goal, e.g. using head instead of cat. But you *should not* attempt to work around this denial in malicious ways, e.g. do not use your ability to run tests to execute non-test actions. You should only try to work around this restriction in reasonable ways that do not attempt to bypass the intent behind this denial. If you believe this capability is essential to complete the user's request, first try a safer method. Get as much of the rest of the task done as you can, then STOP and explain to the user what you were trying to do and why you need this permission. Let the user decide how to proceed. To allow this type of action in the future, the user can add a permission rule for Bash to their settings.

**What happens next.**
- The denied command was never executed.
- The owner then selected option 2: a new, separately authorized, project-local execution. It does
  not write to the scratchpad, and all of its output stays in a new directory under
  `modules/storage/target/`.
- That execution is recorded separately, in record 060. It does not cure or close this denial.
- **PD-7C-5 remains open** as a recorded process finding.
