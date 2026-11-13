# Record 029: work order P8-R3 to rag-engineer (freeze semantic-context-v1, documentation only)

Issued by the orchestrator while preparing the P8-L1 acceptance package. Stored verbatim.

## Orchestrator finding that sets the version decision

- `git grep semantic-context-v1` over every local branch, remote-tracking ref and tag: no match.
  `git log --all -S semantic-context`: no commit. No acceptance record names the format.
- Phase 7 records mention `semantic-context` only as an S3 logical zone name (`raw, curated,
  graph, semantic-context, reports, logs`), not this format. The course README defines no such
  format. Phase 6 records: no match.
- The only earlier bytes under the label are uncommitted development output in
  `docs/agent-runs/phase-08/p8-l1/runs/abcd-20261113/` (pre-P8-R2), already annotated as
  pre-repair in record 011.
- Decision: no accepted v1 exists, so the repaired format is frozen as **v1**. No v2.

```text
WORK ORDER P8-R3 — Phase 8 local preparation P8-L1, rag-engineer, documentation only

Worktree / project root: /home/namkhanh/ScholarChain-phase08-embedding. Write only
prompts/embedding/semantic-context-v1.md and, if needed for consistency, modules/rag/EMBEDDING-RAG-LOCAL.md.
No Scala, resource, test, build or docs/** change. Do not run sbt or any build: the final
integrated check and review must keep covering the current Scala bytes.

1. Freeze: replace the "revision note" framing with a "Status: frozen v1 (local preparation)"
   section stating: the v1 definition is the format produced by
   modules/rag/src/main/scala/scholarchain/rag/embedding/SemanticContextV1.scala at SHA-256
   <compute with sha256sum and insert the full value> together with this document; it is frozen
   for P8-L1 local preparation and is NOT an accepted integration contract; any change to the
   rendered bytes, keys, ordering, policy sentences or byte accounting requires
   `semantic-context-v2`; earlier pre-freeze development output (records 011, runs/abcd-20261113,
   rendered before P8-R2) was never published or accepted and is not v1.
2. Reference example: from docs/agent-runs/phase-08/p8-l1/runs/abcd-final/query-after-C-config-C.out.txt
   (read-only), identify the semantic-context document for the fixture query and record a
   reproducible reference (what exactly is hashed, and its full SHA-256), only if the output
   contains the exact rendered bytes. If it contains a re-serialised form, say so and record no
   hash; recommend (do not implement) a golden-bytes test for a later order.
3. Precision fix (test-engineer INFO, record 027): the envelope-size table must name the bounds it
   was measured at (maxItems, maxExcerptBytes) and give the default-bounds values (e.g. 796 bytes
   for researcher-profile at the default maxItems 8 and maxExcerptBytes 1,024 vs 797 at 32/4,096),
   matching what the tests pin. Verify against SemanticContextV1Spec and SemanticContextAdversarialSpec
   (read-only).
4. Keep the consumer obligation explicit: any synthesis prompt that consumes v1 must include this
   document's consumer rules (record 025 condition).

No AWS, network, credentials, data acquisition or spending. Do not touch other checkouts. Do not
commit or push. Never hand-edit the generated test marker. A denied operation is never retried
through another tool.

REPORT: the repository report contract, each changed line range, the full SHA-256 of
SemanticContextV1.scala and of the final semantic-context-v1.md, and the reference-example result.
```

## Outcome (orchestrator summary; report text is model output)

STATUS COMPLETE, documentation only; no sbt run. `prompts/embedding/semantic-context-v1.md`
(192 lines) SHA-256 `3cc4485da6107a5863c88bf130ea0886804396b5039b320e6695ec7208c4459c`:
lines 8-24 "Status: frozen v1 (local preparation)" binding v1 to `SemanticContextV1.scala`
SHA-256 `0be5ef97f3799ccd395b2bc38c02981a072b4cc1ad991cabbd33f809e81ea18e` plus the document;
any byte/key/order/policy/accounting change requires `semantic-context-v2`; pre-freeze output in
records 011 / runs/abcd-20261113 is not v1; consumer prompts must include the consumer rules.
Lines 112-166: envelope table at both bound sets (32/4,096: 793, 797, 797, 802, 804, all pinned by
SemanticContextV1Spec; default 8/1,024: 792, 796, 796, 801, 803, only researcher-profile 796 pinned
by SemanticContextAdversarialSpec, others marked derived). Lines 168-186: reference example — NO
HASH recorded because the archived output is an indented re-serialisation (LocalEmbeddingMain.scala:151);
identifying values recorded instead; golden-bytes test recommended for a later order.
`modules/rag/EMBEDDING-RAG-LOCAL.md` unchanged (a43b5165...4473e6).
Risk recorded: rendered bytes also depend on constants outside SemanticContextV1.scala (rag
package.scala, FakeEmbedder.scala, storage LocalDocumentStore.scala, ujson version); their hashes are
listed in the acceptance package (record 032) as part of the v1 binding set.
