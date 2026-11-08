# Record 21: entity-resolution-engineer second repair report 5A-ER-P1-R2 (`blocking-key-v2`, `candidate-features-v2`)

Stored by the orchestrator. Order `17`; review being repaired: record `16`.

**Orchestrator verification (`sha256sum`):**

| File | Before | After | Lines |
|---|---|---|---|
| `blocking-key-v2.md` | `c31ee4f6…34ab` | `e4a7a63ef1d6d97bc1fb70eee883bd6c51868589f075aba672f16303b9f1929a` | 430 |
| `candidate-features-v2.md` | `512e52d2…6f10` | `910ecd01d855dc687230358c025d9d2fdc1f204840cbcb51ae6c10f4b9e63606` | 216 |
| `blocking-key-v1.md`, `candidate-features-v1.md` | | unchanged (`3699513d…`, `6069a14b…`) | |

## Owner's dispositions (summary of the verbatim report)

1. **Family iteration and decoding — FIXED.** BK2 §8 :221-224 new bullet "Family iteration, label-scoped": `BlockingFamily.forKind` (BlockingPolicy.scala:47, :52-53; under v1 still R1, RX, RW and W1, W2, W3, WX), J05-Li key evaluation (CandidateBlockJobs.scala:243; failure stated), level-0 invariant (CandidatePipeline.scala:370-371; sizes 3/4 under v1, 4/5 under v2). §8 :225 "Decoding is not iteration": `fromWire = values.find` (WireEnums.scala:29) and the six decode sites; decoding may resolve the union (nine) while validation and iteration use the label's list. D1 :395 names the sites. D6 :401: test that under v1 the list and `forKind` equal the current seven in order; a v2 family name decodes then is rejected under v1; if `values` becomes the union, BlockingPolicySpec.scala:205-239 assertions move to the v1 list with the same expected values.
2. **Mixed label pairs — FIXED.** D1a :396: match-candidate and overflow codecs reject any label pair other than the two in CF2 §10 (MatchCandidates.scala:1374-1375, :1751-1752, :2069-2070), with the reviewer's failure input. D4 :399: side-v1 only the v1 pair, side-v2 only the v2 pair; `fromSides` (:1246-1247, :1269-1270) requires equal labels on both sides. D6 :401: a negative test for each.
3. **Visit order — FIXED.** §10 pt 1 :271-275 per JOBS.md:512-514: v2-only fields after `topics` and before `abstract_inverted_index` and `is_xpac`; step 4 (`SCHEMA_FAILURE`, then `BUNDLE_TOO_LARGE`) after every visit; `BUNDLE_TOO_LARGE` named as a reason that can change to `MALFORMED_FIELD` (>4 MiB `"primary_location":"x"`, `maxBundleBytes` :423) and as a possible v2-only reject.
4. **CF2 :16 — FIXED** ("the shared definitions (§2) except §2.8").

**Edits outside the four findings (owner asks for confirmation):** BK2 §11 :300 exit evidence now names `MALFORMED_FIELD`, and `BUNDLE_TOO_LARGE` or `INVALID_TEXT` where they occur, plus every line whose reason changed between labels (one sentence, for consistency after finding 3). The `UNMAPPED_TOP_LEVEL_FIELD` sentences in §10 pt 1 were moved back before "Visit order", text unchanged.

**Owner's statement:** no key text, feature definition or worked-example value changed. Untouched: BK2 §§5, 6, 7, 9, 14, 15, stoplist, ladders, layouts, 18 tags; CF2 §§2-4 and §9 vectors. Heading offsets: §5 :74, §6 :152, §7 :190 unchanged; §9 :227→:232 (+5); §14 :309→:318 (+9).

**Commands (owner):** sha256sum, wc -l, git status --short on modules/, tests/, project/, build.sbt; sed/grep of every newly cited line (BlockingPolicy, CandidateBlockJobs, CandidatePipeline, WireEnums, MatchCandidates, CandidateJoinJobs, BlockingPolicySpec, JOBS.md:421-424, :505-516). No sbt (would rewrite the shared marker while other agents work); no evaluation (policy text only).

**Assumptions:** the v2 venue record counts toward the rendered bundle (reviewer's reading of JOBS.md:423, not confirmed in J02 code); `INVALID_TEXT` on `display_name` left to hadoop-engineer's H6 list.
**Risks:** if `values` becomes the union, BlockingPolicySpec.scala:205-239 is restated for the v1 list (D6 says so). The concurrent test-engineer derivation is unaffected.

STATUS: COMPLETE. NEXT GATE: code-reviewer confirmation re-review, then human acceptance.
