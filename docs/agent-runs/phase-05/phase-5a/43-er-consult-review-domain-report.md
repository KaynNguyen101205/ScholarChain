# Record 43: entity-resolution-engineer consult review 5A-ER-C2 (domain diff 5A-DOM-1 and vectors 5A-TE-1) — CONSULT-APPROVE

Stored by the orchestrator. Order `39`. Read-only; the owner wrote no file.

**Verdict: CONSULT-APPROVE** (policy semantics of the domain diff and the independent vectors). No blocking finding: 2 LOW and 1 NIT for domain-engineer, 3 NIT policy-wording items for entity-resolution-engineer. This consult does not replace the gates; the integrated gate is red until order `38` lands (record 36 §1).

**Pins re-hashed by the owner:** BK2 `e4a7a63e…929a`, CF2 `910ecd01…3606` (match; also pinned at `candidate_v2_expected.py:75-76`); vector artifacts `244deea4…ca0d4` and `3cea3dcf…cffce` (= record 33). Owner reran `--check` (identical, exit 0) and `selftest` (55/55 worked, 642/642 total, exit 0). Build variants: shared `modules/core`, `core` (Scala 3) and `core212` (Scala 2.12); no version-specific root added (only the pre-existing `VariantMarker.scala` files from c727033).

## BK2 §16 consult points

| Point | Result | Evidence (owner) |
|---|---|---|
| 1 v1 byte-identity | PASS for domain; candidate-a rerun pending (H5) | `values`/1-arg `forKind` = seven v1 families (BlockingPolicy.scala:67); v1 binding, key functions, `components`/`rootKeyText` unchanged; `CandidateSide.encodeFields` unchanged, decoder adds `onlyPair` v1 pair only (MatchCandidates.scala:2439); CandidateLabelScopeSpec:79 re-encodes 9 + 4 golden files; BlockingPolicyV2Spec:377 |
| 2 label scoping | PASS in core | `familyOfLabel` on block/coverage/link (:169); `labelPair` on match-candidate/overflow/side (:153); decoding via `AllLabels` (BlockingPolicy.scala:106) then label validation; `fromSides`/`compute` refuse mixed labels (:1276); negative tests CandidateLabelScopeSpec:97, :113, :377, :397, :430, :448 |
| 3 venue join name text only | PASS | no `venueId`, `venueType`, `recordType`, `externalIds` in added lines; join is H3 |
| 4 stoplist, numeric rule, ladder | PASS | stoplist (BlockingText.scala:219); pipeline (:255); code-point iteration (:244), U+1D7CE tested (BlockingPolicyV2Spec:164); WV ladder (BlockingPolicy.scala:347); RA (:314); `rootKeyText` WV `WV|S|y` (:632); vn-016/018/019, vn-045/046/047 agree by code reading |
| 5 MISSING by side | PASS | `institutionInter` (CandidateFeatures.scala:379), `venue.name*` (:388) via `missingBySide`; empty VT from present VN is PRESENT 0; all `venueSignificant` tokens used (PC-31, :263); `venue.equal` NOT_APPLICABLE; F6/V5/V6 tested (CandidateFeaturesV2Spec:114, :144) |
| 8 Unicode harness | OPEN (test-engineer, order 38) | core exposes `categoryCode`, `canonicalDecomposition`, `nfd`, `nfc` (BlockingPolicyV2Spec:478); no Scala harness binds the v2 vectors yet |
| 10 no identity/negative reading | PASS for the diff | scaladoc wording; vocabulary test (BlockingPolicyV2Spec:497) |
| 11 both variants | PASS | no `enum`/`given`/`using`/2.13-only API; core212 1782/0 (record 36) |
| 6, 7, 9 | later (hadoop diff) | |

## Rulings on domain-engineer's choices (all ACCEPTED)

Global v2 order R1, RX, RW, RA, W1, W2, W3, WX, WV (BlockingPolicy.scala:73; hadoop takes order from `forLabel`/`forKind(label, kind)`); binding key `openalex-slice` (:212); candidate-side-v2 field names and placement (PC-33 VN/IA kind rule and strict IA order enforced, MatchCandidates.scala:2423); `venueName` checked as non-blank only (:2368), **condition: J05s copies the `venue-v1` `normalizedName` unchanged**; `CandidateSide.write` on a v2 side is fail-closed (Wire.scala:423 final; `onlyPair` rejects on every read path) with a LOW test addition (Finding 1); a synthetic DBLP mention with institutions is a valid codec value (CF2 §9.2; real-run integrity per BK2 §6.1 is hadoop-engineer's); `internal` vs `internalV2` kept separate (PC-35); the three changed existing assertions (CandidateFeaturesSpec:46, :354; MatchCandidateSpec:638).

## Record 33 open questions

- **OQ-V2-1:** decided — CF1 §9 has no venue, so all three `venue.name*` are MISSING_BOTH; reference and domain agree (CandidateFeaturesV2Spec:240). Wording NIT for CF2 §9.2.
- **OQ-V2-2:** decided — `maxKeysPerSubject = 0` is outside the domain (BK2 §0 = v1 parameters; each > 0, phase-4e record 12 §6; `BlockingKeyBounds.create` refuses < 1; TOO_MANY_KEYS needs `keyCount ≥ 2`, MatchCandidates.scala:995). The harness should expect the bounds refused and claim no key verdict, as the v1 OQ-2 ruling (CandidateVectorContractSpec.scala:289-343). Wording NIT for BK2 §0.
- **OQ-V2-3:** clarification needed (NIT, no value change) — proposed BK2 §6.1 text: the provenance check applies to every `MENTION_INSTITUTION` association whose `fromId` is the mention, whatever its `toId`; an association naming no mention of the bound run enters no IA, and whether it fails the run is hadoop-engineer's integrity rule.
- **OQ-V2-4:** decided — informational; v2 counts nothing new (BK2 §5.6); the harness must not bind it to a counter until hadoop-engineer defines one.

## Findings

1. **LOW (domain-engineer).** MatchCandidates.scala:2439-2456 (`onlyPair`), :2582-2608 (`CandidateSides`): add tests that `CandidateSide.read(CandidateSide.write(v2Side))`, `CandidateSides.read(CandidateSide.write(v2Side))` and `CandidateSideV2.read(CandidateSideV2.write(v1Side))` are Left. hadoop H3 must write sides only through `CandidateSides.write` / `codecFor(label)`.
2. **NIT (domain-engineer).** WireEnums.scala:9-10 header rule ("adding a member needs a new schema version…") conflicts with PC-35 for `BlockingFamily`; add a note naming the PC-35 exception (e.g. in the BlockingPolicy.scala header). No behaviour change.
3. **LOW (hadoop-engineer; prerequisites before any v2 run, not defects in this diff).** StrictJson decoders CandidateBlockJobs.scala:86, :144, CandidateJoinJobs.scala:307 need `AllLabels`; iteration sites CandidateBlockJobs:243, CandidateCounters:287, :299, CandidatePipeline:326, :353, :370-371, :391 need the run label's list; CandidatePublication.scala:451-453 needs `CandidateFeatures.isLabelPair`; BK2 §6.1 DBLP-side IA integrity rule and the verbatim VN copy.
4. **NIT (entity-resolution-engineer).** CF2 §9.2, BK2 §0, BK2 §6.1 wording (OQ-V2-1, -2, -3); no value change; batch before freeze (re-pins follow).

Owner commands: sha256sum; git rev-parse (234cc8c), status, diff, grep; the two python3 runs above. No sbt; sbt results cited from record 36. A background read-only `grep -rn` the owner started may still be running.

NEXT GATE: code-reviewer on the domain diff (order `44`); domain-engineer repair batch (Findings 1, 2 plus code-reviewer findings) after order 38's sbt run; hadoop-engineer order 40 with Finding 3 folded in.
