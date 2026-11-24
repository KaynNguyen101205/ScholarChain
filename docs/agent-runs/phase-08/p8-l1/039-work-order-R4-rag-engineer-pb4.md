# Record 039: work order P8-R4 to rag-engineer (PB4 semantic-context v1 golden bytes)

Stored verbatim.

```text
WORK ORDER P8-R4 — Phase 8 local preparation P8-L1, rag-engineer, PB4

Worktree / project root: /home/namkhanh/ScholarChain-phase08-embedding. Build variant: `rag`
(Scala 3) on core and storage only. Write only modules/rag/** and prompts/** . No change to
tests/adversarial/** (test-engineer), modules/storage/**, build.sbt, project/*, modules/core or docs/**.

READ: docs/agent-runs/phase-08/p8-l1/036-human-order-pb3-pb4-and-plan.md, 029 and 033 (v1 freeze,
CR4 LOW finding), 037 and the test-engineer T3 outcome appended to it (independent golden bytes and
any reported mismatch), prompts/embedding/semantic-context-v1.md.

TASK
1. Add a hand-reviewed golden fixture pinning the exact UTF-8 output bytes of semantic-context v1:
   expected files under modules/rag/src/test/resources/embedding/golden/ written by hand from the
   format document (never produced by running the serializer under test), with a test comparing
   rendered bytes byte-for-byte. Cover representative key ordering and JSON escaping (quotes,
   backslash, control characters, injection-shaped excerpt text), optional/empty fields, non-ASCII
   Unicode (including an astral code point), and the documented size boundary. Keep the existing
   overflow-rejection tests.
2. Confirm the format document and implementation agree byte-for-byte on these cases. If they do
   not, report exactly what differs; prefer correcting the document when the implementation is the
   reviewed behaviour, and change the implementation only if it violates the document's stated
   rules. Any change to rendered bytes after the record 029 freeze must be justified explicitly:
   v1 may be kept only because no accepted v1 exists (record 029); state the decision.
3. Update the frozen-v1 status section with the golden fixture paths and their SHA-256 values,
   and with the final SHA-256 of SemanticContextV1.scala if it changed. Report final hashes only
   after rag/test passes.

GATE (worktree root, JDK 17, one sbt process at a time; you are the only agent running sbt now):
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/test
Do NOT run `sbt check` (the orchestrator runs one integrated check next). Outputs under
target/p8l1-gates/R4/. If the SubagentStop hook reports a stale marker, quote it; do not work
around it.

No AWS, network, LLM, provider call, credentials, data acquisition or spending. Do not touch other
checkouts. Do not commit or push. Never hand-edit the generated test marker. A denied operation is
never retried through another tool.

REPORT: the repository report contract plus golden files and how each was derived, any
document/implementation difference and its resolution, exact per-suite counts, and the final
SHA-256 values of the format document, SemanticContextV1.scala and each golden file.
```

## Addendum (orchestrator, after P8-T3; issued with the order)

Test-engineer's independent goldens (record 037 outcome) agree byte-for-byte with the
implementation on 5 cases, but found the format document silent on string escaping and number
formatting; the goldens assumed RFC 8785 section 3.2.2 forms (escape `"` and `\`; short forms for
\b \t \n \f \r; other characters below U+0020 as lowercase `\u00xx`; non-ASCII as literal UTF-8;
shortest number form). Unpinned cases they listed: U+007F, U+2028/U+2029, `\u` hex case,
whole-number or exponent scores, non-empty `dropped` entries, a document with kept items exactly at
the size boundary. In P8-R4: state the actual escaping and number rules in the format document
(verified against the implementation's behaviour, not assumed), and cover in your own hand-written
goldens at least U+007F, U+2028/U+2029, a whole-number score and a non-empty `dropped` entry, plus a
document with kept items at the size boundary if constructible. Do not edit the test-engineer files.

## Outcome (orchestrator verification; report text is model output)

STATUS COMPLETE. No rendered byte changed; `SemanticContextV1.scala` unchanged
(`0be5ef97...ea18e`). New `SemanticContextV1GoldenSpec.scala` (7 tests) and 5 hand-typed goldens
under `modules/rag/src/test/resources/embedding/golden/semantic-context-v1/` (g0 803 B empty
topic-institution, g1 3,531 B escaping/Unicode/U+007F/U+2028/U+2029/non-empty dropped, g2 4,886 B
numbers incl. `1.0E-4`, `1.23456785E7`, `0` from -0.0, truncation, omitted, non-fake, g3 2,015 B
item kept at exactly the limit, g4 835 B item omitted one byte under). Format document: new "JSON
text rules" section (strings per RFC 8785 3.2.2.2; numbers: whole values in signed 64-bit range as
integers, otherwise Java `Double.toString` form — NOT RFC 8785), ujson/upickle 4.4.1 binding (CR4 LOW),
"Golden fixtures" section with hashes; default-bounds topic-institution 803 now pinned.
Gate log re-read: `rag/test` 24 suites, 237 succeeded, 0 failed (first rag/test after P8-S5;
Pb3CommitSelectCrashSpec 5/5). `sbt check` not run (by order). Archived under `gates/R4/`.
