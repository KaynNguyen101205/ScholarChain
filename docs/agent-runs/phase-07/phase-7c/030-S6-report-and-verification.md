# Record 030: S6 documentation repair (storage-engineer, R5-2 to R5-4) and orchestrator verification

## 1. S6 report (condensed by the orchestrator, not verbatim)

**Status and scope:**
- STATUS: COMPLETE.
- Only `modules/storage/STORAGE.md` changed, and only in its "## Guarded run" section and the cited
  cross-store sentence.
- No code or test change. `PreWriteGuard.scala` is untouched, so R5-1 is carried forward.
- All edits used Edit, and no tool call was denied.

**R5-2 (paragraph "Limits of the boundary (R5-2)"):**
- The boundary closes only the whole-run publish path.
- These single-stage writes stay public and unguarded: `GraphStage.loadAndVerify`,
  `VectorStage.loadAndVerify`, `NeptuneGraphLoader.load` and `VectorLoader.load`.
- `private[storage]` is a package qualifier. Any compilation unit that declares a package under
  `scholarchain.storage` can call it, including one in a dependent module.
- Production loads must use `execute`. This is a usage rule, not enforced by the compiler.
- Narrowing the stage write surface is left to a later work order.
- The cross-store sentence now says production runs "must reach it" through `execute`, and points to
  these limits.

**R5-3 (paragraph "Graph-target identity (R5-3)"):**
- The words "stable, configuration-derived" were removed.
- The graph-target ID is supplied by the caller. Storage neither derives it nor checks it against
  the physical graph.
- Mapping each ID to exactly one physical graph is a configuration obligation of the caller.
- Consequence: two IDs for one graph take disjoint locks, so two runs can load that graph at once.
- The binding that `execute` checks is reference identity within one coordinator, plus an equal
  bucket name.

**R5-4 (operator procedure, not automated, run only with no live invocation):**
1. `transition(Loading, Failed)`.
2. Either `transition(Failed, Abandoned)`, or, once the cause is resolved, retry through `execute`
   with a fresh token. The retry moves FAILED back to LOADING and reruns the whole guard.
3. For an abandoned run, `execute` releases the locks over the recorded target set.

The agent checked this procedure against `RunState.transitions` and the ABANDONED branch.

**Gates:**
- `storage/testOnly scholarchain.storage.docs.StorageDocGoldenSpec`: 5/5, exit 0. The work order had
  named the suite's package incorrectly; this is the correct name.
- `git diff --numstat` for `STORAGE.md`: 114 added and 10 deleted, cumulative against `aae84ab`.

## 2. Orchestrator verification

**Hashes:** recorded in `gates/S6/s6-files.sha256`.
- Every code and test file is byte-identical to the T4 snapshot (`gates/T4/t4-files.sha256`).
- `STORAGE.md` is now `a43648ca68bb869c6e3a8f9aa1e425188bb301a3c11e6d033ef9f4383fe36dc5`. Before S6
  it was `1ef14cab…`.

**Next step:** STORAGE.md changed after R5, so it gets a documentation-only R6 refresh.
