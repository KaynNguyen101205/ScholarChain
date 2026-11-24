# Record 013: P8-S10 documentation fixes and delta review P8-CR10 (APPROVE)

## P8-S10 (storage-engineer, record 011), STATUS: COMPLETE

Only `modules/storage/EMBEDDING-LOCAL.md` changed (verified with `git status`): SHA-256
`6099368a...b237` -> `b7fb4cbe05d43ac056c3859d0e437abdc6076a80a1817f08516235a755a2ba9e` (verified). No sbt
run, by order.

- F1: per-run cost of a permanently failing text is "at most `maxAttempts` attempts per new run (3 with
  the default)", with the transient/permanent/alone example; "at most two" without transient failures;
  one when the unit is alone in its call. PB2 residual corrected likewise.
- F2: the query skips a live entry whose vector file is missing, or whose metadata record reference is
  invalid, missing, altered, unreadable or disagrees with the entry; an existing but unparseable vector
  file throws, as in P8-L1.
- F3: `metadataUpdated` is last among the counts; the `run-finished` event appends `exitCode`. PB1/PB2
  "resolved locally, pending human acceptance", with the four open owner decisions of record 001 section 6
  listed.

## P8-CR10 (code-reviewer), verdict APPROVE

F1, F2, F3 fixed and consistent with the code (`ManifestQueue.scala:68-69`, `EmbeddingIngestion.scala:
853, 943-961, 1238, 77-93, 429`, `LocalVectorQuery.scala:82-90`, `LocalGenerationStore.scala:505-578`,
`LocalFiles.scala:36-44`); no real-provider or AWS overclaim; pre-check text matches
`EmbeddingIngestion.scala:606-681`. INFO (non-blocking):

1. A non-string `metadataRecord` in a tampered `live.json` is read as absent, so the query serves the
   vector's own metadata instead of skipping; `select`/`verify` still catch it (CR9 INFO 3).
2. An interrupted attempt still counts, so the "at most two" case assumes no interruption; the
   `maxAttempts` bound holds.
3. Record 001 section 6 item 2 says "today one attempt per new run ID"; the accurate bound is up to
   `maxAttempts` (one when the other units are reused, row 3'). Record 001 is left unchanged as the frozen
   pre-implementation record; this record and record 014 carry the correction.
