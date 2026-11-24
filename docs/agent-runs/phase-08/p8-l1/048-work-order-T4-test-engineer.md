# Record 048: work order P8-T4 to test-engineer (independent PB5 reproduction)

Stored verbatim.

```text
WORK ORDER P8-T4 — Phase 8 local preparation P8-L1, test-engineer

Worktree / project root: /home/namkhanh/ScholarChain-phase08-embedding. Build variant: rag (Scala 3)
Test classpath via tests/adversarial/embedding wiring; no Scala 2.12 involvement. Write only
tests/adversarial/embedding/** . No change to build.sbt, modules/**, prompts/** or docs/**.

READ: docs/agent-runs/phase-08/p8-l1/047-human-order-pb5-and-plan.md (order, ownership note, code
analysis), 043 (PB5 as recorded), modules/storage/EMBEDDING-LOCAL.md (identity layers, PB1, PB5).

PART A — PB5 reproduction. Write it to assert the CORRECT behaviour; it is expected to FAIL on the
current code; leave it failing and report the exact assertion.
  1. Build and select a generation under model A (e.g. fingerprint fa) holding chunks R1 and R2,
     where R2 has documentType t0.
  2. Switch to model B (fb) with input in which R2 has the same text (same content revision) but
     documentType t1 (therefore a different vector key), so fb is selected serving R2 under the t1
     key.
  3. Switch back to A with an input that does not contain R2 (e.g. {R1}), so R2 is a carried chunk.
  4. Assert exactly: which generation is selected, the complete served key set, and for R2 the
     served vector key and its documentType (and the vector metadata fields derived from the key,
     e.g. documentType in metadata). Correct behaviour: the switch must not restore the obsolete t0
     identity; either it is blocked with fb still selected and serving R2 under the t1 key, byte-
     identical, or it selects fa serving R2 under the t1 identity. Assert vector keys and
     documentType, not counts or text equality. Unrelated indexes byte-identical; no generation
     directory deleted.
  Keep it distinct from PB1: add one control test where R2 differs only in a non-key field (e.g.
  sourcePointer) with the same documentType and key, and assert the documented PB1 behaviour
  (accepted as already current/carried), labelled as PB1, so the two limitations are not conflated.
PART B — Golden provenance check (read-only for the rag spec): after rag-engineer corrects the
  comment in modules/rag/src/test/scala/scholarchain/rag/embedding/SemanticContextV1GoldenSpec.scala
  (order P8-R6, rag-owned file; you must not edit it), nothing is needed from you now; this part is
  checked later by the orchestrator. Do not edit any golden file.

GATE (worktree root, JDK 17, one sbt process at a time; you are the only agent running sbt):
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt
  sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 "rag/testOnly scholarchain.adversarial.embedding.*"
Do NOT run `sbt check`. Outputs under target/p8l1-gates/T4/. Quote any SubagentStop stale-marker
message; do not work around it.

No AWS, network, credentials, data acquisition or spending. Do not touch other checkouts or /tmp
directories. Do not commit or push. Never hand-edit the generated test marker. A denied operation is
never retried through another tool.

REPORT: the repository report contract plus files created, per-suite counts, the exact failing
assertions (expected PB5 failure) and the PB1 control result.
```

## Outcome (orchestrator verification; report text is model output)

STATUS COMPLETE. New `Pb5CarriedIdentitySpec.scala` (4 tests). Gate: fmt exit 0 (no file changed);
`rag/testOnly scholarchain.adversarial.embedding.*` exit 1: 17 suites, 168 tests, 167 passed,
1 failed — the PB5 correct-behaviour claim (orchestrator re-read the log). **Original PB5 failure
independently reproduced**: run 1 fa {R1, R2 documentType `researcher-profile`}; run 2 fb with R2 same
text, documentType `researcher-profile-pb5-alt` (key `chk1:ee5723ddfaaae590694fe02a2fdf86f9`) selected;
run 3 fa with input {R1} (R2 carried) -> SELECTED fa serving R2 under the obsolete key
`chk1:f9f5e50118b02f59cd6cf72f6fb6d56d` with documentType `researcher-profile`, 0 embedding calls.
Precondition test (passed): t0 and t1 keys differ, sourcePointer does not change the key, same
content revision — the key distinguishes the conflicting records. Invariants test (passed): unrelated
index and fb generation byte-identical, nothing deleted. PB1 control (passed, labelled PB1): non-key
sourcePointer difference keeps the key; carried chunk accepted with fa's stale sourcePointer (the
documented PB1 limitation). Archived `gates/T4/fmt.log`, `gates/T4/testOnly.log.gz`.
