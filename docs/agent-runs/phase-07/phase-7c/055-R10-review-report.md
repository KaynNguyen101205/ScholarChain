# Record 055: R10 code-reviewer verdict on WO-7C-5 (read-only), and the baseline diff of IndexBinding.scala

Received 2026-11-14.
- The reviewer used only Read, Grep and Glob, and ran no commands.
- The findings below are reproduced in full. The answers are condensed by the orchestrator.

**VERDICT: APPROVE.** There are three Low findings and one Nit.

## Answers (condensed)

1. **The strict reader is preserved.**
   - `parse` (`IndexBinding.scala:216-221`) is now `decode` followed by the canonical-bytes check.
   - `decode` (`:228-312`) applies its rules in this order:
     1. strict UTF-8;
     2. `WireJson`;
     3. the top level must be a JSON object;
     4. v1 is refused;
     5. the field set must be exactly the v2 fields;
     6. each field is decoded;
     7. `problems`;
     8. unknown schemas are refused.
   - The wire schema is unchanged.
   - The reviewer asked for the baseline diff, which is supplied in the next section.
2. **`render`** decodes with `decode`, outputs `IndexBindingV2.bytes`, self-checks with `parse`, and
   writes exactly the rendered bytes. It never writes to its input.
3. **`verify`** reads the raw bytes and runs `parse` on them, with no normalization. It returns 0 only
   when `parse` succeeds.
4. **Output handling.**
   - `createLink` uses link(2) and never replaces an existing name.
   - If a file appears after the existence check, the race falls back to the compare path.
   - A symlink at the output path is never written through.
   - If writing the temporary file fails, the output never becomes visible.
   - Identical existing bytes give UNCHANGED with exit 0. Different bytes are preserved, with exit 5.
   - The only other write is the temporary file in the output's own directory.
5. **Reports.** Byte length and `sha256:` plus lowercase hex are computed from the actual bytes.
   Diagnostics go only to stdout and stderr. The exit codes 0, 2, 3, 4 and 5 are distinct, and `main`
   calls `sys.exit(run(...))`.
6. **No provisioning or publication.** The tool imports only `java.nio` and `storage.common`.
7. **Tests.** Both suites meet record 052 §1, items 1 and 2. They write only under build output.
8. **STORAGE.md** is accurate, except where R10-2, R10-3 and R10-4 say otherwise.

## Orchestrator: baseline diff of `IndexBinding.scala`

**How it was produced.** `git diff 1581466 -- modules/storage/src/main/scala/scholarchain/storage/vectors/IndexBinding.scala`,
run read-only.
- Before running it, `sha256sum -c gates/T8/t8-files.sha256` confirmed the reviewed files are
  unchanged.
- Stat: 14 insertions, 5 deletions.

**What changed.**
- Before: `parse` held every rule. At the end it checked `problems`, then the canonical bytes, then
  returned the result.
- After: those same rules form a new `decode`, which ends with `if (ps.nonEmpty) Left(ps) else Right(b)`.
  `parse` is now `decode(content).flatMap(b => if (b.bytes != content) Left(...canonical...) else Right(b))`.

**Effect.**
- The canonical-bytes check still runs last: after `problems`, and after the unknown-schema branch,
  which never reaches it.
- The error message text is unchanged.
- The only other edits are scaladoc.
- `parse` therefore accepts and rejects exactly the same inputs, with the same messages, in the same
  order.

## Findings (verbatim)

**R10-1 | Low | `IndexBindingTool.scala:132,136`; `STORAGE.md:2105-2114`**
- **Defect:** `Files.createTempFile` on a POSIX default file system creates the file with mode 0600
  (the JDK TempFileHelper default). The output is a hard link to that same inode, so every CREATED
  `binding.json` is owner-only (rw-------) instead of the usual umask-derived mode such as 0644. This
  is not documented in the output-file handling.
- **Failure input:** `render in.json out/binding.json` is run as user A, and P13 packaging or upload
  is done by another user or a CI identity. The read fails with permission denied, or packaging
  preserves 0600.
- **Fix:** document the mode, or set explicit permissions on the temporary file before linking (for
  example with `Files.setPosixFilePermissions` or a `createTempFile` attribute), with a test.
- **Owner:** storage-engineer.

**R10-2 | Low | `IndexBindingTool.scala:144`; `STORAGE.md:2108`**
- **Defect:** `finally temp.foreach(t => Files.deleteIfExists(t))` sits outside the catch.
  - If the delete throws (an IOException, for example because the directory lost write permission or
    from an NFS error), the exception escapes `run`. `main` then exits with JVM code 1 and a stack
    trace, which is not among the documented codes. This can happen after CREATED was already printed
    and the output already exists.
  - The documentation's statement "The temporary file is always deleted" also overclaims: a killed JVM
    leaves `.binding-render-*.tmp` behind.
- **Failure input:** the output directory's write permission is revoked between `createLink` and the
  `finally` cleanup. Or the process receives SIGKILL during the write.
- **Fix:** wrap the cleanup in a NonFatal catch that prints a warning on stderr and keeps the computed
  exit code. Qualify the documentation ("deleted unless the process is killed").
- **Owner:** storage-engineer.

**R10-3 | Low | `STORAGE.md:2141-2142`**
- **Defect:** an unverified claim is stated as fact: "main run is not forked in this build, so its
  process exit would be sbt's, not the tool's".
  - The build pins `sbt.version=1.13.1` (`project/build.properties:1`), and `storage` sets no
    `run / fork` (`build.sbt:192-204`).
  - To the reviewer's understanding, sbt 1.6 and later no longer trap `System.exit` in a non-forked
    `run`. In that case the tool's `sys.exit` would terminate the sbt JVM itself, with the tool's exit
    code. That contradicts the documentation. The reviewer has not observed either behavior.
  - Record 052 §3 item 4 asks for this behavior to be documented accurately if it is mentioned.
- **Failure input:** a P13 author follows the documentation and runs
  `sbt "storage/runMain scholarchain.storage.vectors.IndexBindingTool verify f"`. The real behavior
  differs from the documented one, and an sbt server or shell would be killed.
- **Fix:** replace the sentence with "`sbt runMain` is unsupported: `main` calls `sys.exit` in sbt's
  JVM. Use the `java -cp` form." Or observe the behavior and record it.
- **Owner:** storage-engineer.

**R10-4 | Nit | `STORAGE.md:2152`**
- **Defect:** "the remaining fields are fixed values, enumerations or `efp1-` hex" leaves out
  `indexName`. That field follows a grammar (lowercase ASCII, digits, `-` and `.`, defined at
  `VectorIndex.scala:83-89`), not a fixed value. The overall claim at `:2149`, that both characters
  are excluded, still holds.
- **Failure input:** none at runtime. This is a documentation precision issue.
- **Fix:** add "`indexName` uses the storage-local index-name grammar".
- **Owner:** storage-engineer.

**Reviewer risks (informational).**
- `Test / fork := true`, cited in record 052 §2, belongs to `sparkAnalytics`, not `storage`. Storage
  tests run in sbt's JVM. This is harmless, because the tests call `run`, never `main`.
- Per-run temporary directories remain under `modules/storage/target`.

## Orchestrator disposition

- **Correction to record 052 §2:** the `Test / fork := true` setting at `build.sbt:187` belongs to
  `sparkAnalytics`, not `storage`. Record 052 is preserved as written.
- **R10-1 to R10-4** are within storage-engineer's paths, and three of them affect P13 usability or
  the accuracy of the documentation. They are routed as **S13**:
  - R10-1: the created file's mode is set explicitly to 0644, with a test, or documented if that cannot
    be done portably.
  - R10-2: a NonFatal cleanup that keeps the computed exit code, and qualified documentation.
  - R10-3: `sbt runMain` documented as unsupported, without the unverified claim.
  - R10-4: the documentation fixed.
- After S13, a refresh review (**R11**), then the final check.
- PD-7C-5, the CLI-evidence decision, remains with the owner.
