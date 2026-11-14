# Record 056: S13 repairs (storage-engineer, R10-1 to R10-4) and orchestrator verification

## 1. S13 report (condensed by the orchestrator, not verbatim)

**Status:** COMPLETE. Every edit was made with the Edit tool, and none was denied.

**Files changed:**
- `IndexBindingTool.scala`
- `IndexBindingToolSpec.scala`
- `STORAGE.md`, in the "Binding render and verify tool" section only

**Files not changed:** `IndexBinding.scala` (still `4312bff4…`) and anything under `tests/**`.

**The repairs:**
- **R10-1, output file mode:**
  - The tool has a new constant, `OutputPermissions = rw-r--r--`.
  - Before writing and linking, it calls `Files.setPosixFilePermissions` on the temporary file, but
    only when the file store supports `PosixFileAttributeView`. This is an exact mode change, so the
    umask does not affect it.
  - A CREATED output is therefore 0644. On a file system without POSIX attributes, the platform
    default applies. This is documented.
  - The test "R10-1 a CREATED output is rw-r--r-- (0644) on a POSIX file system" asserts the mode. It
    uses `assume` to cancel on a non-POSIX file system. Here it ran and passed, with 0 cancelled.
- **R10-2, temporary-file cleanup:**
  - The `finally` block now calls `removeTemp`. That function catches NonFatal errors, prints
    `render: WARNING temporary file … was not removed: …` to stderr, and keeps the exit code.
  - The test seam is a `private[vectors]` `render(..., deleteTemp)` overload. Production passes
    `Files.deleteIfExists`.
  - The test "R10-2 a failed temporary-file removal warns on stderr and keeps the exit code" injects an
    `IOException`. It asserts exit 0, CREATED, the warning, the correct output bytes, and exactly one
    leftover temporary file, which it then removes.
  - The documentation now reads "removed unless the process is killed".
- **R10-3, sbt runMain:** the documentation now reads "`sbt runMain` is unsupported: `main` calls
  `sys.exit` inside sbt's JVM. Use the `java -cp` form."
- **R10-4, indexName:** the documentation now states the storage-local `indexName` grammar.

**Gates:**
- Format and compile: success.
- Focused tests: 15/15 (IndexBindingToolSpec 8, IndexBindingToolAdversarialSpec 2,
  StorageDocGoldenSpec 5).
- `storage/test`: 589/589 in 47 suites.

**Hashes:**
- `IndexBindingTool.scala`: `1c38c879…4be`
- `IndexBindingToolSpec.scala`: `59dcbef3…f66`
- `STORAGE.md`: `484b2078…9a7`

**Residual risk:** the `private[vectors]` seam is reachable from any code that declares a package
under `scholarchain.storage.vectors`.

## 2. Orchestrator verification

- The hashes are recorded in `gates/S13/s13-files.sha256`.
- Every path except the three listed is byte-identical to `gates/T8/t8-files.sha256`.
- The next gate is an R11 refresh review of the three changed files.
