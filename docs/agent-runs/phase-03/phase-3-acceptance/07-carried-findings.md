# Carried findings (from stage reviews and the readiness review)

Source: `06-code-reviewer-readiness-review-approve.md` (b), plus the stage reports it cites. Statuses are the reviewer's or the orchestrator's records, not new audits. None blocks the assignment's Phase 3 gate (provenance, wire tests, manifest validation, no silent large fetch, pair/time-window tests, nothing invented). No agent edited anything to clear these; each stays with its owner.

| Id | Owner | Impact | Blocks assignment gate? |
|---|---|---|---|
| Values.scala:141-142 scaladoc omits numeric special IDs | domain-engineer | cosmetic; behaviour correct | no |
| `.gitignore` comment "Real samples taken from it stay ignored" | build-engineer | stale comment; real samples are now tracked, only `/datasets/cache/` is ignored | no |
| 3G sampler N1-N4 (partial write on failure, non-object measurement JSON, weak import-string test, 64 KiB x 200 could exceed the 2.5 MiB cap) | dataset-engineer | sampler/export robustness; the sample ran once | no |
| 3G L1: validator does not hash the ignored cache; sidecar agreement does not cover run_id/order_id | dataset-engineer | provenance rests on pinned hashes in docs; a consistent forgery could pass | no |
| 3H F1 execution block optional on EXECUTED batch | dataset-engineer | FIXED in 3I | closed |
| 3H F2 redistribution_review resting on a model judgment | dataset-engineer / human | superseded for the six samples by the 3I scoped decision; scope covers names and ORCID strings of living persons | no; human to confirm scope (question 3) |
| 3H F3 sidecar under-reports ORCID strings (13 vs 19 unique) | dataset-engineer | documented in the inventory; sidecars hash-pinned, not regenerated | no |
| 3H F4 weak cache-read guard test | dataset-engineer | test weakness; real protection is the static check | no |
| 3H F5 exporter sequential writes | dataset-engineer | atomicity/cleanup; export ran once | no |
| 3I L1 sample CSV name-cell bounds not enforced | dataset-engineer | low; quoted commas fail closed | no |
| `datasets/schemas/orcid.md:63` "13 with an orcid string" without inventory pointer | dataset-engineer | documentation gap only | no |
| OpenAlex sidecars have no inventory pointer | dataset-engineer | hash-pinned; other docs point to the inventory | no |
| 3F F4 hand-built WireValue accepts duplicate keys and "007"/"-00" | domain-engineer | only public `decode(WireValue)`; text input rejects duplicates | no |
| 3F F5 typed-null arguments throw NPE (StableIds.scala:90,:146) | domain-engineer / test-engineer | accepted risk | no |
| 3F F6 Spark DTOs / serialization | spark-engineer | Phase 6 decision recorded | no |
| 3F F10 AnswerResponse valid with abstained=false and no supported claims | rag-engineer / human | Phase 9 policy | no |
| 3F F11 golden generator provenance / WorkRecord size / GraphNode.properties | domain-engineer | not re-read in detail by the readiness review (unverified) | no, per stage reviewers |
| 3F followup N1 dotted key in bridge.parameters | domain-engineer | claim precision; followup2 says wording was qualified, not re-read | no |
| 3F followup N3 OpenAlex anchor `A<digits>` tightening rests on one example and a ChatGPT-reported reading | domain-engineer / human | needs human confirmation before any producer emits OpenAlex anchors | no; question 4 |
| 3F followup N4-N6 | domain-engineer | information only | no |
| `retainedHeaders` null on the ORCID 200 response | n/a | NOT a finding: wrong key name; `responseHeaders` is populated (`phase-3i-closure/09-batch-record.json:71-75`) | no |
