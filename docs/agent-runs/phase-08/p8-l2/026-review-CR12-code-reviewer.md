# Record 026: review P8-CR12 (code-reviewer), verdict APPROVE

Received 2026-11-13. Read-only delta review of P8-S12 and P8-T7 (record 025), input `gates/CR12-input/`.

**Verdict: APPROVE.**

1. **F1 resolved.** `compose` uses `sel.provenance` whole (`EmbeddingIngestion.scala:731`); the version
   check (`:740-741`, `:774-781`) precedes the digest (`:783-788`), so a version-only difference (incl. one-sided
   `Option`) always blocks and a composed record exists only with equal versions; the commit path and the pre-check
   share `reconcileCarried` over the same carried set (`:633`, `:1227`); PB1 records and the query read provenance
   whole. Delta confined to `reconcileOne`, comments and BlockCode doc (hunk comparison CR11 vs CR12 inputs).
2. **textHash guard** (`:767-773`) sound and necessary (nothing else checks the copied `textHash`); **digest v2**
   (`MetadataRecords.scala:143-164`) sound but redundant (versions are equal whenever it is computed).
3. CR11 **I1** and **I3** corrections match the code.
4. **No regression**: PB5 precedence, PB3 manifest, pre-check writes nothing before blocking, isolation (CM-5),
   create-only records, no re-embedding, previous selection kept (pre-check and commit blocks).
5. Tests assert CM-6/6b/6c exactly as record 023 s3; changed assertions match record 025's list (confirmed by
   reading, as the earlier module-spec state was not archived).
6. Ownership holds; no core/rag/prompts/build change.

**LOW (non-blocking, documentation):** `EMBEDDING-LOCAL.md:713-714` and the scaladoc
`MetadataRecords.scala:175-176` say a switch never changes the served source-document values; CM-6c shows the
uncompared provenance `runId` (rule 3) can change, and the served `textHash` can differ in the digest-equal case.
Disclosed only in Residuals. Owner: storage-engineer.

**Orchestrator disposition:** the Markdown is corrected by documentation-only order P8-S13 (no sbt; no test reads
the file). The identical scaladoc wording in `MetadataRecords.scala` is **deferred** and recorded as an open
follow-up: editing a `.scala` file after the final check would invalidate that check's coverage of the executable
inputs (record 015).

**INFO:** I-1 the textHash guard also blocks in the digest-equal case (only on corrupted selected state; consistent
with the disclosed I4 residual); I-2 the target's own `textHash` is not re-checked on the digest-equal path
(validated at write); I-3 module CM-6c uses the render policy on both sides (row semantics kept; adversarial uses
ctx-v1); I-4 no test pins the absence of the event on resume; I-5 T7 risks remain (CM-2 adversarial title wording,
CM-3 extension shared runId); I-6 digest v2 comment could state that equal versions are a precondition.
