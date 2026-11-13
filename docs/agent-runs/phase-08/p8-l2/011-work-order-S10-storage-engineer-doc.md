# Record 011: work order P8-S10 (storage-engineer), documentation fixes CR9 F1-F3

Issued by the orchestrator, 2026-11-13. Owner: `storage-engineer`. Documentation only.

Fix in `modules/storage/EMBEDDING-LOCAL.md` the three LOW findings of P8-CR9 (record 010):

- **F1** (`:251-253`, `:585`): the per-run cost of a permanently failing text is bounded by
  `maxAttempts` (example: transient shared failure, permanent shared failure, permanent alone failure =
  3 with the default), not "at most two".
- **F2** (`:496-497`): state precisely which entries the query skips (missing vector file, missing or
  invalid metadata record) and that an unparseable vector file raises, as in P8-L1.
- **F3** (`:447-448`, `:505-507`): `metadataUpdated` is last among the counts; the `run-finished` event
  appends `exitCode` after them. PB1/PB2 are "resolved locally, pending human acceptance"; list the open
  owner decisions (partial commit, cross-run quarantine, carried-chunk metadata, real-adapter PB1 versus
  Phase 7 P8-12/D-3) instead of saying no blocker remains.

Verify each statement against the code. Change nothing else, no Scala file, no test. Do **not** run sbt:
a full `sbt check` is running in this worktree and no test reads this document. Write only
`modules/storage/EMBEDDING-LOCAL.md`. Report the before/after text of each change and the file's new
SHA-256, with the report contract of `docs/agents.md`.
