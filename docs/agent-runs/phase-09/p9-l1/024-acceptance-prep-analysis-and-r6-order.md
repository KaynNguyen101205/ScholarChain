# Record 024: acceptance-preparation analysis and P9-R6 order

Author: orchestrator, 2026-11-13. Human order (this session's second message): finish P9-L1
acceptance preparation with bounded repairs and verification only. No acceptance, staging, commit,
merge, push, cloud, provider or data acquisition. This record is evidence and decisions, not
acceptance.

## 1. Candidate preserved (observed before any edit)

- Checkout `/home/namkhanh/ScholarChain-phase09-rag`, branch `phase-09-rag-local`, HEAD
  `234cc8ccafaa29a6a35791bcc91c0465b687d8df`, index empty.
- Working tree: 1 modified path (`build.sbt`) and 88 untracked paths (64 implementation paths plus
  records 000-023).
- `sha256sum -c target/p9l1-gates/H/snapshot-H.txt`: all 65 OK.
- Records 022 `35b07294…961d` and 023 `39ca24c1…08b7`; marker `2026-11-13T19:53:48.931627973Z`.
- Snapshot H, its gate evidence (`target/p9l1-gates/H/`) and all earlier gate directories are kept
  unchanged. The new work writes `target/p9l1-gates/R6/` and a new snapshot directory.

## 2. Over-budget HTTP contract: the same condition, so 429

Sources (`~/cs441-reference/course-project/README.md`, revision `a139f4a`):
- Line 2562: "422 | Valid JSON with unsupported constraints or retrieval plan".
- Line 2563: "429 | Rate or budget limit exceeded".
- Line 1556 (Phase 9 required controls): "Apply context and token budgets."
- Line 2668: the configuration example `contextTokenBudget: 12000`. Line 2682: "Thresholds and
  budgets must be justified and evaluated."

Phase 9 semantics:
- Record 002 §5.6: "Bundle bound: at most 64 evidence items per bundle. This is a configuration
  value, and exceeding it is a typed `BUNDLE_OVER_BUDGET` error."
- Record 002 §9 assigns it no HTTP code. Only plan bounds are mapped to 422, and dependency failure
  and timeout to 502 and 504.
- In the implementation it is raised at stage EVIDENCE, after the plan passed validation and
  retrieval ran.

Decision: `BUNDLE_OVER_BUDGET` is the per-query context budget of line 1556 being exceeded. That is a
"budget limit exceeded" (line 2563), not an "unsupported constraint or retrieval plan" (line 2562):
the plan was valid and supported. It is therefore the same condition as 429, and the Phase 10
handoff will say 429. Plan-bound and unsupported-operation rejections stay 422, raised before
retrieval. The earlier 422 hint (`StageRunner.scala:21`) and KL-3 are superseded.

The repetition point is a remedy note, not a reason to keep 422: an identical request exceeds the
same budget again, so Phase 9 proposes `retryable: false`, with narrowing the request as the remedy.
Phase 10 owns the final error body.

Encodings found (grep): `StageRunner.scala:21` (422), `RUNTIME-RAG-LOCAL.md:326` and `:398`. No test
in `modules/rag/src/test` or `tests/adversarial/rag-runtime` asserts 422 for this code.
`BoundsAndFailureAdversarialSpec.scala:124` asserts 422 for a PLAN_REJECTED case, which stays
correct. There is no Phase 10 checkout (no `~/ScholarChain-phase10*`). The change reaches Phase 10's
owner (service-engineer) through the D-P10 ledger row.

## 3. CR4-2 (documentation example), checked against the replay

The gate H AMB replay summary (`target/p9l1-gates/H/AMB-run1/answer.json`) renders "Candidate Hana
Sato, source identifier scr1:…08: Institution X, identity confidence 0.97, direct coauthors in window
2015-2024: Elif Kaya, …". A ": " follows only the source identifier and the window, never a display
name. This confirms record 022's statement. rag-engineer corrects the example (P9-R6 item 1).

## 4. CR4-1 (registry name matching) is an integration prerequisite, not a code change

Core already publishes `text-normalization-v1` (`TextNormalization.folded`: NFC, a 25-code-point
White_Space collapse, Locale.ROOT lower case). Its own documentation says it "decide[s] nothing about
identity". Choosing a real-registry match key belongs to the Phase 5 owners. Phase 9 records the
prerequisite (producer, contract, boundary, semantics, missing inputs) and does not invent a policy
or change the resolver.

## 5. Phase 8 revisions (observed read-only; nothing imported or merged)

| Item | Value |
|---|---|
| Accepted producer commit | `33ca7b01736c2ced48a98b265d21efca7d48d4d9` "feat(embedding): add verified local embedding preparation" (parent `234cc8c`, 392 files). The human accepted P8-L1 LOCAL PREPARATION ONLY and authorized exactly one commit of the 392 paths (Phase 8 record 056, verbatim). Scope covered: the synthetic local pipeline, Runs A-D, PB3/PB4/PB5 repairs, `semantic-context-v1`, and the final tests and review of records 040-053. PB1, PB2, provider calls before a blocked switch, a documentation example and INFO findings stay follow-ups. Full Phase 8 is OPEN; real data, real provider and AWS are NOT RUN |
| Latest observed producer HEAD | `eed8da8ec816e5393cdbf1f3a089a803eecc8c29` "docs(embedding): record P8-L1 acceptance and commit verification". It is a direct child of `33ca7b0` and adds only records 056 and 057 (docs). Record 056 itself said these records were to stay uncommitted, with no second commit without authorization. Phase 9 found no authorization record for `eed8da8` in the files it read. The Phase 8 P8-L2 human order (record 000) refers to "HEAD eed8da8" as its starting point. Phase 9 treats `eed8da8` as observed, not as the accepted commit. The Phase 8 worktree also has uncommitted P8-L2 work (storage edits and records 000-022+) |
| Artifact revision quoted by Phase 9 | `prompts/embedding/semantic-context-v1.md`, lines 41-55, blob `44a2c816b9b8842a65de6390f7be3289df0b1777` (identical in `33ca7b0` and `eed8da8`), SHA-256 `219082533a38ead8ed1b99a9ef302509b615348d253364f0384f0d91ec5acbbc`. After removing the "> " markers, the 15 quoted lines in `prompts/runtime/answer-synthesis-v2.md` equal those lines byte for byte (orchestrator check). Phase 9 consumes no other Phase 8 artifact; its semantic retrieval is a local consumer seam with a fake |
| Producer handoff to Phase 9 | P8-L2 record 005 (uncommitted), manifest `005a-semantic-context-v1.SHA256SUMS`, SHA-256 `17889d4a…d878`. Its offline command, run read-only from the Phase 9 worktree, printed `SEMANTIC-CONTEXT-V1 VERIFIED: 21/21` with exit 0. A negative control at `234cc8c` gave a mismatch, exit 1 |

The attribution text in `answer-synthesis-v2.md` and `RUNTIME-RAG-LOCAL.md` still said "lines
41-56", "UNCOMMITTED and NOT ACCEPTED" and "under repair", which is stale. It is corrected in P9-R6
item 4 as non-normative metadata. The quoted rules are unchanged, so there is no label bump (the
R3/R4 precedent for implementation notes).

## 6. P9-R6 order (rag-engineer), summary

1. Correct the CR4-2 example, quoting the actual AMB rendering from a replay.
2. Set the `BUNDLE_OVER_BUDGET` hint to 429. Document the distinct triggers (PLAN_REJECTED 422 before
   retrieval; BUNDLE_OVER_BUDGET 429 at EVIDENCE) with the source lines. Remove KL-3. Add a module
   test asserting 429 in the failure, trace and audit, plus a 422 PLAN_REJECTED control.
3. Replace KL-5 with an "Integration prerequisite: real-registry name matching" section covering
   producer and owner, contract, enforcement boundary (`ResearcherResolver.resolve`,
   `AnswerRenderer.sharedName`), semantics (ambiguity preserved; no merging on equal keys), missing
   inputs and the verification command. State the synthetic-only scope. No code change.
4. Correct the Phase 8 attribution to `33ca7b0` and lines 41-55, with the acceptance scope and the
   handoff verification.

Gate: `fmt`, `rag/test`, RQ1-F and INJ-1 replays (answer.json unchanged), the AMB replay, and an
over-budget replay if the CLI supports one. Then P9-T5 (test-engineer: an independent 429 assertion),
the full gate on the new snapshot, and a final read-only review.
