# Record 51: domain-engineer report 5A-DOM-2 (repair batch for records 43 and 46)

Stored by the orchestrator. Order `47`. Build variants: shared `modules/core`, `core` (Scala 3) and `core212` (Scala 2.12); no version-specific root.

**Owner's observed results (JDK 17):** `core/scalafmtCheckAll` success; `core/test` 1783/1783; `core212/test` 1783/1783 (+1 each = new side-codec test). Not yet re-observed by the orchestrator; the integrated `sbt check` will.

**Files modified:** `BlockingPolicy.scala` (sha256 `73e74af6…7b27`), `BlockingPolicyV2Spec.scala`, `CandidateLabelScopeSpec.scala`, `MatchCandidateSpec.scala`.

**Changes:**
1. Record 46 F1 (LOW): `forKind(blockingPolicyVersion, kind)` now returns `Option[Vector[BlockingFamily]] = forLabel(label).map(_.filter(_.subjectKind == kind))`; `None` for any unsupported label (`blocking-key-v3`, trailing/leading space, upper case, `""`, `null`, all tested for both kinds). Supported labels unchanged: v1 `Some(R1,RX,RW)` / `Some(W1,W2,W3,WX)`; v2 `Some(R1,RX,RW,RA)` / `Some(W1,W2,W3,WX,WV)`. One-argument v1 `forKind(kind)`, `values`, `v1`, `v2`, `forLabel`, `belongsTo`, `AllLabels` byte-identical. modules/hadoop calls only the one-argument form today (CandidateBlockJobs.scala:243, CandidatePipeline.scala:370-371). **For order 40:** v2 iteration uses `forKind(label, kind)` and treats `None` as a run-level failure.
2. Record 43 F2 (NIT): BlockingPolicy.scala header notes the PC-35 exception to the WireEnums.scala rule.
3. Record 43 F1 (LOW): new test "a side written by the other label's codec is refused on every read path" (v2 sides through `CandidateSide.write` → `CandidateSide.read` and `CandidateSides.read` Left; v1 sides through `CandidateSideV2.write` → `CandidateSideV2.read` and `CandidateSides.read` Left; each error is the `blockingPolicyVersion` label-pair error).
4. Record 46 F2 (NIT): MatchCandidateSpec comment corrected; new case with both labels v2 on the golden block → error paths exactly `Vector("blockId")`, message "does not match cbk1:".
5. Record 46 F3 (NIT): fromSides test asserts exactly `ValidationError("$", "both sides must carry the same blockingPolicyVersion and featureSetVersion")` in all three cases.

**Validation (owner):** v1 golden round trips pass in both variants; no wire format, schema version, ID formula or published `encodeFields` changed.

**Contract break (owner-reported):** `CandidateV2VectorContractSpec.scala` (test-engineer) calls the two-argument `forKind` at :369-371 and :526 and will not compile until updated (:532 uses the one-argument form). Routed to test-engineer, order `52`.
