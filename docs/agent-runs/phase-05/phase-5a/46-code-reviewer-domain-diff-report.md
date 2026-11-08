# Record 46: code-reviewer 5A-CR-3 on domain diff 5A-DOM-1 — APPROVE

Stored by the orchestrator. Read-only; no commands (no Bash; working-tree files reviewed in full against records 26, 35, 36 §1, 43 and both policies; gate counts from record 36).

**Verdict: APPROVE.** No blocking defect. 1 LOW and 2 NITs for domain-engineer (into repair batch order `47` with record 43 Findings 1-2); 1 INFO for hadoop-engineer (folded into order `40`); 1 INFO on error text.

## Checked

- **11 worked examples recomputed from code, all correct:** BK2 §14.1 V1 (`WV|bioinformatics|2020`, `WVA|…|smith`, `WVAT|…|smith|fast`), V2' (`WV|management data|2019`), V4 (`WV|x y systems|2021`), V5 (NO_KEY), V8 (`_|_`); §14.2 RA keys and TOO_MANY_KEYS 3; §14.3 every rootKeyText value and all 7 refusals (BlockingPolicy.scala:453-464, :497-509, :527-536, :632); CF2 §9.1 F2 (0,0,3), F4 (0,3,3), F5 (0,1,5), F6 (PRESENT 1,0,0), F7 (MISSING_LEFT); §9.2 A1, A4; catalog splice inserts the three new entries before `year.distance`.
- **v1 byte-identity:** every published `encodeFields` unchanged; decoders change only by resolving family through `AllLabels` (superset) and new label checks that every valid v1 record passes; `CandidateSide.encodeFields` 12 v1 fields; v1 binding, 3-arg `components`/`rootKeyText`, `values`/`forKind(kind)` unchanged.
- **Label/family scoping, no bypass:** CandidateBlock (`familyOfLabel` + label-aware root), CandidateCoverage, CandidateBlockLink (against `provenance.policyVersion`), MatchCandidate and CandidateOverflow (`labelPair`), both `CandidateSide.create` overloads, `forWorkV2`/`forMentionV2`, `fromSides`, `compute`, `CandidateSides` dispatch.
- **Fail-closed:** v1 record naming WV/RA rejected at `family`; v2 side written by the v1 codec rejected on every read path (agrees with record 43 Finding 1).
- **Build variants:** no new version-specific root; no `enum`/`given`/`using`/2.13-only API; digit and ordinal checks iterate code points (`isOrdinal`, `isAllDigits`, `isValue`); `charAt` only against BMP `|` and space; `AllLabels` resolves identically in both variants.
- **No shared mutable state:** new object members are immutable; `AllLabels` uses only the existing `lazy val readWriter` pattern exempted by `tests/adversarial/hadoop/.../SharedStateChecker.scala:59-80`; no new object-level `var` or `Array`.
- **Changed assertions keep intent:** CandidateFeaturesSpec:46, :354; MatchCandidateSpec:638.
- **Tests bite:** removing `familyOfLabel` fails CandidateLabelScopeSpec:97; removing `labelPair` fails :377, :397; removing the equal-labels check in `compute` fails CandidateFeaturesV2Spec:263; making `values` the union fails BlockingPolicyV2Spec:114.

## Findings

1. **LOW (domain-engineer).** BlockingPolicy.scala:97-100 `forKind(label, kind)` fails open: an unsupported label (e.g. `"blocking-key-v2 "`) returns `Vector()`, so a J05-Li loop or the level-0 invariant built from an unvalidated run label evaluates zero families and `Σ sides × |forKind|` reads 0 = 0. Not reachable from a validated side today. Fix: return `Option`/`Either` like `forLabel`, or document that callers must validate first.
2. **NIT (domain-engineer).** MatchCandidateSpec.scala:643-644 comment says the relabelled block is rejected "by its provenance label and its recomputed cbk1"; the `cbk1` recompute (MatchCandidates.scala:770-785) sits behind `if (e.result.isEmpty)` (:679) and never runs after the provenance error (:677-678); :648 checks only provenance. Fix the comment or add the case (golden block with both labels set to v2; only the `blockId` check rejects it).
3. **NIT (domain-engineer).** CandidateLabelScopeSpec.scala:430-446 asserts only `.isLeft`; deleting the `fromSides` guard (MatchCandidates.scala:1268-1279) still passes because `compute`'s `pairProblems` (CandidateFeatures.scala:422-429) refuses. Fix: assert the guard's own error (path `$`, "both sides must carry the same…").
4. **INFO (hadoop-engineer, order 40).** v1-only side codec at read sites CandidateJoinJobs.scala:173, :313, :505; CandidatePublication.scala:961, :1034; CandidatePipeline.scala:1468; CandidateBlockJobs.scala:231, :435; write site CandidateSubjectJobs.scala:1016 (`CandidateSide.write` drops `venueName`, `institutions`). Each must move to `CandidateSides.read`/`decode` and `CandidateSides.write`/`codecFor(label)`.
5. **INFO.** Error texts for invalid v1-labelled input changed (unsupported-label message lists both labels; unknown-family list has nine names; v1 naming WV fails "is not a family of blocking-key-v1"). No published byte changes; matters only if a test or reject output pins message text.

Agrees with record 43 Findings 1 and 2.
