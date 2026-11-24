# Record 037: work order P8-T3 to test-engineer (independent PB3 reproduction and PB4 golden bytes)

Stored verbatim.

```text
WORK ORDER P8-T3 — Phase 8 local preparation P8-L1, test-engineer

Worktree / project root: /home/namkhanh/ScholarChain-phase08-embedding. Build variant: rag (Scala 3)
Test classpath via tests/adversarial/embedding wiring; no Scala 2.12 involvement. Write only
tests/adversarial/embedding/** (sources and src/test/resources). No change to build.sbt, modules/**,
prompts/** or docs/**.

READ: docs/agent-runs/phase-08/p8-l1/036-human-order-pb3-pb4-and-plan.md (order and orchestrator
analysis), 032 section 4 (PB3, PB4), modules/storage/EMBEDDING-LOCAL.md ("Generations, selection",
"Promotion blockers", "Limitations"), prompts/embedding/semantic-context-v1.md (frozen v1).

PART A — PB3 independent reproduction (write it to assert the CORRECT behaviour; it is expected to
FAIL on the current code; leave it failing and report the exact assertion — that is the evidence
of the original failure).
  1. Start with a valid selected generation (e.g. fingerprint A selected with {R1, R2}).
  2. Interrupt deterministically at the boundary between the target generation's commit (live.json
     and generation.json written) and its selection (selected.json swap), e.g. a run with
     fingerprint B and input {R1, R2, R3}. Use only the public surface plus a fresh child JVM: one
     sound technique is an injected EventClock that calls Runtime.halt the first time it is invoked
     after the target generation's live.json exists (the generation-validated event is appended
     between commit and select). Any equivalent deterministic technique is acceptable; do not edit
     production code.
  3. Restart through persisted state with a fresh process (or fresh store/queue instances).
  4. Exercise the later selection path, e.g. a fingerprint-B run with input {R1, R2} (R3 no longer
     in the corpus), and a resume of the interrupted run (same run ID, same input).
  5. Assert the exact selected generation per index and the complete served key set (live set and
     query results), including absence of the leftover chunk R3 where it was never served and is
     not in the run's input; prior selection preserved whenever recovery or validation fails;
     unrelated indexes byte-identical.
  Also assert the positive cases: resuming the interrupted run with its own input completes the
  switch with exactly its membership; a later successful rebuild selects with exactly the expected
  membership.

PART B — PB4 independent golden bytes for semantic-context v1.
  Hand-write, from prompts/embedding/semantic-context-v1.md (not by running the serializer), the
  exact expected UTF-8 bytes of the rendered document for small fixed inputs, stored as resource
  files under tests/adversarial/embedding/src/test/resources/. Cover key ordering, JSON escaping
  (quotes, backslash, control characters, and an injection-shaped excerpt), optional/empty fields
  (empty dropped/omitted lists, absent time window), non-ASCII Unicode (e.g. accented Latin, CJK,
  an emoji/astral code point), and the documented size boundary (a document exactly at and one byte
  above maxTotalBytes if constructible; otherwise the documented 5-fit / 6-refused boundary).
  Compare byte-for-byte (and record each file's SHA-256 in the test). Keep the existing overflow
  tests. If the implementation disagrees with the document, leave the test failing and report the
  exact differing bytes and which side you believe is wrong; do not edit production code or docs.

GATE (worktree root, JDK 17, one sbt process at a time; you are the only agent running sbt now):
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "rag/testOnly scholarchain.adversarial.embedding.*"
Do NOT run `sbt check` (production repairs follow; the orchestrator runs one integrated check
later). Outputs under target/p8l1-gates/T3/. Report the exact expected failures (PB3) and any PB4
mismatch. If the SubagentStop hook reports a stale marker, quote it; do not work around it.

No AWS, network, credentials, data acquisition or spending. Do not touch other checkouts; do not
delete /tmp directories. Do not commit or push. Never hand-edit the generated test marker. A denied
operation is never retried through another tool.

REPORT: the repository report contract plus files created, per-suite counts, every failing test
with its assertion and the claim it attacks, and how each golden file was derived by hand.
```

## Outcome (orchestrator verification; report text is model output)

STATUS COMPLETE. New files: `Pb3CommitSelectCrashSpec.scala`, `SemanticContextGoldenSpec.scala`,
5 golden files under `tests/adversarial/embedding/src/test/resources/p8t3-golden/semantic-context-v1/`
(g0 envelope 797 B, g1 ordering/escaping/injection/Unicode 2,915 B, g2 truncation/omitted/non-fake
1,689 B, g3 exactly 1,024 of 1,024 B, g4 exactly 1,025 of 1,025 B), derived by hand from the format
document; where the document is silent, string/number rules follow RFC 8785 section 3.2.2.
Gate: fmt exit 0 (after one own parse fix); `rag/testOnly scholarchain.adversarial.embedding.*`
exit 1: 16 suites, 164 tests, 162 passed, 2 failed — the two PB3 tests written to fail on the
current code (orchestrator re-read the log: `selected fb live set is {R1, R2, R3}, expected exactly
{R1, R2}` and `... R3 was never served and is not in this run's input`; report success true, exit 0).
Reproduction: child JVM halts (Runtime.halt 137) via the injected EventClock at the
generation-validated event between `store.commit` and `store.select`; restart with fresh instances.
**Original PB3 failure independently reproduced.** PB4: SemanticContextGoldenSpec 8/8 — document
and implementation agree byte-for-byte on all 5 goldens. Recommended: the format document should
state the escaping and number rules. Archived: `gates/T3/01-fmt.log`,
`gates/T3/02-testOnly-adversarial-embedding.log.gz`.
