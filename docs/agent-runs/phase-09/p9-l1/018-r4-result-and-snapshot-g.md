# Record 018: P9-R4 repair of T3-D1, result; snapshot G frozen

Author: orchestrator, 2026-11-13. Not an acceptance. The oracle is unchanged: record 002 rev 7 plus
A1 rev 3.

## 1. P9-R4, rag-engineer

- Core's answer-text rule is `Errors.text`, which uses `Text.isWellFormed` and `Text.isBlank`: no
  unpaired surrogate and not blank. Core forbids no control or format character and sets no length
  limit.
- New `ClaimVerifier.renderableTextProblem(atom)` calls those core predicates on every string an atom
  carries, and checks non-blank for the excerpt, attributeKind and attributeValue. A failure makes
  the atom malformed under rule 3, so the claim is UNSUPPORTED and REMOVED before assembly. This is
  an input-validation rule; no record 002 or A1 value changes.
- Assembly-time checks and their verifier-side twins (rag-engineer's table). Every assembly check
  stays as defence in depth.
  - Core text well-formed and non-blank → `renderableTextProblem` (new; this was the only gap).
  - claimId token and uniqueness → candidate schema.
  - Evidence and uncertainty presence → kept-claim construction.
  - ResearcherAnswer validity → verified ORDER rows.
  - §1.5 checks → A1 1.4, 1.3(ii) (shared `units`) and quarantine.
  - Renderer `.get` and destructure → schema plus rule 3 subject counts.
- ZWJ, BOM, RTL override and NUL are allowed by core, so they are documented under KL-1 and not
  changed.
- Files:
  - `ClaimVerifier.scala` `d75337f2…e5da`
  - `RUNTIME-RAG-LOCAL.md` `efa78a77…ab94`
  - `prompts/runtime/claim-verification-v2.md` `d00d1f3d…8b78` (implementation notes only; no
    normative change; label unchanged)
  - new `RenderableTextSpec.scala` `45f3ca9a…8b22` (4 tests)

## 2. Gate (re-observed by the orchestrator in `target/p9l1-gates/R4/`)

- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 fmt`: exit 0. test-engineer's files were not
  rewritten; `UnicodeDigitAdversarialSpec` `665420d4…`, `A1Oracle` `484a9a86…` and
  `A1NumberAdversarialSpec` `2ce89b98…` match record 017.
- `sbt -java-home /usr/lib/jvm/java-17-openjdk-amd64 rag/test`: exit 0. "Suites: completed 18",
  "Tests: succeeded 498, failed 0, canceled 0, ignored 0, pending 0", "All tests passed."
  - rag-engineer: 112.
  - test-engineer: 386, unedited, including the 6 T3-4 surrogate tests that failed in record 017.
  - This run is also test-engineer's T3 rerun on the repaired code. A separate T3 run was not needed,
    because the suites and their bytes are identical.
- RQ1-F and RQ1-F `--inject INJ-1` replays: both exit 0, and the answer.json files are
  byte-identical. SHA-256 is still `2d3da8028d452dbfc0cb4987ee493f3dec6945b56b66c271f9e3fe3d63bcbf6b`.

## 3. Snapshot G (final candidate)

The orchestrator hashed every changed path outside `docs/agent-runs` (63 paths) into
`target/p9l1-gates/G/snapshot-G.txt`. The SHA-256 of that inventory file is
`9122135e1ba3667657103daf84cb9909dc2473d4697608a5b89c9697ea979e9f`.

Started concurrently:
- the final gate on G: full `sbt check`, then each of the 12 §7 questions twice in fresh processes,
  with jq/cmp reproducibility;
- P9-CR3, the read-only re-review of G by the CR2 reviewer instance.

Note: two sbt JVMs from another session were running in `/home/namkhanh/ScholarChain-phase06` when
the gate started (cwd checked through `/proc`). They were not touched, and they add host load.
