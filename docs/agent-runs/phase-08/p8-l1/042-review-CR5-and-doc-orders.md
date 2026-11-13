# Record 042: code-reviewer verdict P8-CR5, triage, and documentation-only orders P8-S6 / P8-R5

## Verdict (stored by the orchestrator; model output, condensed)

**APPROVE** (3 LOW, 2 INFO; none blocking). Verified: PB3 invariant implemented
(LocalGenerationStore.scala:416-452, :288-323, :364-403; EmbeddingIngestion.scala:922, :951);
leftovers excluded with events and files kept (:868-894); prior selection preserved on failure;
selected-generation retention unchanged (:869, :873); `Unchanged` requires `manifestHolds` (:910);
crash windows (a) target between live.json and generation.json, (b) between generation.json and
selected.json, (c) selected generation's own commit — none serves a chunk outside the committing
run's computed membership; atomic writes and single-writer lock; GenerationCompletenessSpec (11)
deterministic and not vacuous; Pb3CommitSelectCrashSpec faithful to the order (child JVM halt at the
generation-validated event, fresh restart, exact selected generation/live set/served keys, unrelated
index and generation A snapshots); golden specs pin SHA-256 and sizes and do not compute expected
bytes through the serializer; stated string/number rules match tested behaviour; keeping v1
justified (no accepted v1; no rendered byte changed). Acceptance scope: PB1 and PB2 remain explicit
blockers (EMBEDDING-LOCAL.md:420-441); PB3 "resolved locally" with the S3 Vectors equivalent kept as
a consideration (:443-449); no overclaim of acceptance, completion or real integration. Record 032
section 4 PB3/PB4 rows and section 3 "Known gap" must be marked superseded. Did not cover record
040 (replay and check), not available at review time.

Findings:
1. LOW (storage-engineer): EMBEDDING-LOCAL.md:460-462 says a live.json mismatching its manifest is
   never served; the selected generation's in-place update after a crash between its two writes is
   served (LocalVectorQuery.scala:59-79; GenerationCompletenessSpec.scala:361-378). Documentation
   defect (the served content is the validated candidate).
2. LOW, pre-existing, PB1 family (storage-engineer; domain-engineer consult): `coverageProblems`
   (EmbeddingIngestion.scala:1093) compares only contentRevision for carried chunks, not vectorKey,
   which includes documentType. Scenario: fp-B selects R2@K' (documentType t0); fp-A selects R2@K
   (documentType t1, same revision); fp-B run with input {R1} carries R2@K' and is selected, reverting
   documentType/metadata/provenance.
3. LOW (rag-engineer): goldens are not fully derivable from the document: g1 pins `dropped[].detail`
   texts ("the score is not finite", "the hit has no chunk or metadata", storage's
   `document-missing: local://...`) that the document does not state (SemanticContextV1.scala:179,
   :218; LocalDocumentStore.scala:41, :46).
4. INFO (rag-engineer): semantic-context-v1.md:100 shows a literal U+1F600 where the escape pair
   `😀` was meant.
5. INFO (storage-engineer): EMBEDDING-LOCAL.md:350-353 resume description assumes the selection is
   unchanged since the crash (otherwise LIVE_SET_UPDATED with retention, or blocked
   `incomplete-relative-to-selected`; both safe, neither described or tested).

## Orchestrator triage

- No test or code reads `EMBEDDING-LOCAL.md` or `semantic-context-v1.md` (grep: comments only), so
  documentation-only fixes do not invalidate record 040's check or the reviewed code bytes.
- Findings 1, 5 → P8-S6 (doc only). Findings 3, 4 → P8-R5 (doc only; documenting the detail texts
  makes the golden spec's "written from this document" comment accurate without a Scala change).
- Finding 2 → **not fixed in this repair** (pre-existing, outside PB3/PB4 scope, would require a
  code change and another full check cycle). Recorded as an explicit promotion blocker **PB5**
  ("a model switch can carry a chunk whose vector key differs from the selected generation's,
  e.g. by documentType, reverting key-bearing fields") in EMBEDDING-LOCAL.md by P8-S6 and in the
  successor package; a one-condition code fix (`c.vectorKey == s.vectorKey` for carried chunks) is
  offered to the human as an option.

## P8-S6 (storage-engineer), verbatim

```text
WORK ORDER P8-S6 — documentation only. Write only modules/storage/EMBEDDING-LOCAL.md. No Scala,
test, build or docs/** change. Do NOT run sbt (an integrated check is running). Verify each
statement against the code read-only.
1. Finding 1: correct Limitations (~460-462): a live.json that does not match its recorded manifest
   is not selectable and is not served, EXCEPT the selected generation's own in-place update after a
   crash between its live.json and generation.json writes, which serves its validated live.json
   until the next run under that fingerprint recommits it.
2. Finding 5: make the resume description (~350-353) exact: resume completes the switch with the
   same membership only if the selection is unchanged since the crash; if another run has since
   selected the target it becomes an in-place update (LIVE_SET_UPDATED, retention); if the selected
   generation gained a chunk the target lacks it is blocked incomplete-relative-to-selected. State
   that these two branches are not test-pinned.
3. Add promotion blocker PB5 to "Promotion blockers": carried chunks are compared by content
   revision only, not vector key (EmbeddingIngestion.scala coverageProblems), so a model switch can
   carry a chunk whose key differs from the selected generation's (e.g. by documentType), reverting
   key-bearing fields and metadata; real integration needs the key compared too (decision with
   domain-engineer). Keep PB1 and PB2 unchanged; do not change behaviour.
No commit or push; never touch the generated test marker; a denied operation is never retried
through another tool. Report changed line ranges with justifying code lines and the final SHA-256.
```

## P8-R5 (rag-engineer), verbatim

```text
WORK ORDER P8-R5 — documentation only. Write only prompts/embedding/semantic-context-v1.md. No
Scala, test, resource, build or docs/** change. Do NOT run sbt (an integrated check is running).
1. Finding 3: state every `dropped[].detail` text the implementation can emit (verified read-only
   against SemanticContextV1.scala and LocalDocumentStore.scala, including the storage
   `DocumentStoreError` wordings), as part of the frozen v1 definition, and add the
   LocalDocumentStore error wording to the v1 binding (with that file's SHA-256, computed with
   sha256sum). Make the "Golden fixtures" provenance statement accurate.
2. Finding 4: line ~100: replace the literal emoji with the intended escape-pair text.
3. Re-verify the golden hashes listed in the document still match the files (sha256sum).
No commit or push; never touch the generated test marker; a denied operation is never retried
through another tool. Report changed line ranges and the final SHA-256 of the document.
```

## Outcomes (orchestrator verification; report text is model output)

- **P8-S6** COMPLETE, doc only. `modules/storage/EMBEDDING-LOCAL.md` (495 lines) SHA-256
  `04004cf75a1778880428ee3ba0f2a1699c99adda0f262cc5947480e7707775a9`: lines 350-362 resume
  description (unchanged selection completes; target since selected -> LIVE_SET_UPDATED or
  UNCHANGED; selection moved -> blocked incomplete-relative-to-selected for a missing chunk or a
  revision mismatch; the latter branches not test-pinned); 481-492 Limitations corrected (finding 1
  exception for the selected generation's own in-place update); 431-433 intro; 460-470 new **PB5**
  (carried chunks compared by revision only, not vector key; decision storage-engineer with
  domain-engineer; not test-pinned). Two wording deviations from the order were made for accuracy.
- **P8-R5** COMPLETE, doc only. `prompts/embedding/semantic-context-v1.md` (328 lines) SHA-256
  `219082533a38ead8ed1b99a9ef302509b615348d253364f0384f0d91ec5acbbc`: 16-25 v1 binding adds
  `LocalDocumentStore.scala` (`8c42a2d7...a64d3`) and the `dropped[].detail` texts; 107 literal emoji
  replaced by escape-pair text (orchestrator: no 4-byte sequence on that line); 150-188 new
  "Detail texts of `dropped`"; 298-306 golden provenance made accurate (g1 detail texts were not in
  the document at P8-R4; no golden changed). Risk: `document-not-utf8` detail includes JDK message
  text (observed on JDK 21 via jshell, not checked on 17), not test-pinned.
- Neither file is read by any test or code; no Scala, test, resource or build byte changed.
