# Record 050: work order P8-R6 to rag-engineer (golden provenance comment)

Stored verbatim. Routed to rag-engineer, not test-engineer, because the file is under
`modules/rag/src/test/**` (record 047, ownership note).

```text
WORK ORDER P8-R6 — Phase 8 local preparation P8-L1, rag-engineer, test comment only

Worktree / project root: /home/namkhanh/ScholarChain-phase08-embedding. Build variant `rag` (Scala 3).
Write only modules/rag/src/test/scala/scholarchain/rag/embedding/SemanticContextV1GoldenSpec.scala,
and only its provenance comment (around lines 26-27). Do not change any assertion, constant, golden
file, production code, document, build file, tests/adversarial/** or docs/**.

READ: docs/agent-runs/phase-08/p8-l1/042-review-CR5-and-doc-orders.md (finding 3),
043-review-CR6-and-doc-order-S7.md (finding 3), prompts/embedding/semantic-context-v1.md
("Golden fixtures" provenance, lines ~298-306).

TASK: replace the statement that the goldens were "written by hand from
prompts/embedding/semantic-context-v1.md" with an accurate provenance: typed by hand in P8-R4 from
the format document, except that the g1 `dropped[].detail` texts (name them) were taken from the
implementation (SemanticContextV1.scala and storage LocalDocumentStore.scala wording) and were added
to the document only later in P8-R5; the ujson string/number rules were read from the ujson 4.4.1
bytecode and confirmed by tests; no golden byte was produced by the serializer under test and no
golden changed. Verify each statement against the records and files (read-only). Golden bytes and
their pinned SHA-256 constants must remain byte-identical.

GATE (worktree root, JDK 17, one sbt process at a time; run only when no other agent runs sbt —
the orchestrator will tell you it is clear):
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/test
Do NOT run `sbt check`. Outputs under target/p8l1-gates/R6/. Quote any SubagentStop stale-marker
message; do not work around it.

No AWS, network, LLM, provider calls, credentials, data acquisition or spending. Do not touch other
checkouts. Do not commit or push. Never hand-edit the generated test marker. A denied operation is
never retried through another tool.

REPORT: the repository report contract plus the exact old and new comment text, SHA-256 of the spec
file and of all 5 rag golden files (unchanged), and exact per-suite counts.
```

## Outcome (orchestrator verification; report text is model output)

STATUS COMPLETE. Only the scaladoc provenance paragraph of `SemanticContextV1GoldenSpec.scala`
changed (old lines 26-32 -> new 26-38): goldens typed by hand in P8-R4 from the format document,
except the three g1 `dropped[].detail` texts taken from the implementation (SemanticContextV1.scala,
LocalDocumentStore.scala) and stated in the document only in P8-R5; ujson rules "reported in P8-R4 as
read from the ujson 4.4.1 bytecode" and confirmed by the two rule tests; no golden produced by the
serializer and none changed. Comment-only proof: rebuilding the file with the old comment reproduces
the previous SHA-256 `264f58ba...e003`. New spec SHA-256
`c42d1164c37231596672b6f360d8e0fc716bfc05949ea178957c970e7752fd86`; the 5 rag goldens unchanged.
Gate log re-read: fmt exit 0 (no file changed); `rag/test` 25 suites, 241 succeeded, 0 failed.
Deviation noted: the agent ran a read-only `find /` (searching for other copies of the spec), which
traverses paths outside the worktree; it read no file content used in any result and modified
nothing; recorded here, no action needed. Archived under `gates/R6/`.
