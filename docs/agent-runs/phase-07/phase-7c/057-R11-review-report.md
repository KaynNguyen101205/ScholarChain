# Record 057: R11 code-reviewer refresh after the S13 repairs (read-only)

Received 2026-11-14. The reviewer used only Read and Grep.

**VERDICT: APPROVE.** R10-1 to R10-4 are all **RESOLVED**. There are no R11 findings.

## R10-1: output file mode

- `IndexBindingTool.scala:48-49` defines `OutputPermissions = rw-r--r--`.
- The order of operations means no other mode is ever visible at the output path:
  1. create the temp file (`:152`);
  2. set the POSIX permissions on it, if supported (`:157-158`);
  3. write the bytes (`:159`);
  4. call `createLink` (`:161`).
- So the output name first appears already at mode 0644.
- If setting the permissions fails, the tool returns IO_ERROR with exit code 4 and creates no output.
- The non-POSIX behavior is documented (`STORAGE.md:2109-2113`).
- The test (`IndexBindingToolSpec.scala:131-148`) asserts the mode. It uses `assume` only to cancel on a
  non-POSIX file system.

## R10-2: temp-file cleanup

- `removeTemp` (`:176-181`) catches NonFatal errors, prints a warning on stderr, and returns Unit. The
  computed exit code is kept, and nothing escapes `run`.
- The public `render` (`:90-91`) passes `Files.deleteIfExists`, so the `private[vectors]` seam does not
  change production behavior.
- The test is at `:150-175`.
- The documentation is qualified (`STORAGE.md:2114-2116` and the scaladoc at `:26-27`).

## R10-3: runMain

`STORAGE.md:2149` makes a structural statement that is true. It makes no claim about observed
behavior.

## R10-4: indexName grammar

The grammar at `STORAGE.md:2159-2160` matches `VectorIndex.scala:83-89`.

## Strict-reader caveat

Settled. The reviewer accepts the orchestrator's observed baseline diff in record 055, which is
consistent with `IndexBinding.scala:216-221` and `:305-308`.

## Output-file safety

No regression. These behaviors are unchanged:
- create-new through a hard link;
- falling back to a byte comparison on `FileAlreadyExistsException`;
- UNCHANGED when the existing bytes are identical;
- the file preserved with exit code 5 when they differ;
- exit code 4 on a read failure;
- the only extra write is the temp file in the output directory.

## Residual risks

- The `private[vectors]` seam is reachable from any code that declares a package under
  `scholarchain.storage.vectors`.
- The 0644 mode is unverified on non-POSIX file systems.
- These are local results only.

## Snapshot

The snapshot is settled at `gates/S13/s13-files.sha256`. The final JDK 17 `check` follows. The PD-7C-5
CLI-evidence decision remains with the owner.
