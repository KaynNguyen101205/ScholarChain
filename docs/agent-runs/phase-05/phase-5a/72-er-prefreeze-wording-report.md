# Record 72: entity-resolution-engineer pre-freeze wording batch 5A-ER-P3 (human order 68)

Stored by the orchestrator. Order `69`. Diff: `72-policy-prefreeze.diff` (sha256 `31270061b3aa8030460eee7ded60a5b23c50d2c220781a47309571ff1fd18fb4`; old side = the reviewed texts).

| File | Before (reviewed, records 25/66) | After (ACCEPTED, frozen) | Lines |
|---|---|---|---|
| `blocking-key-v2.md` | `e4a7a63ef1d6d97bc1fb70eee883bd6c51868589f075aba672f16303b9f1929a` | `a742dfcbe525f81a7f90dcecd13b2262e987849feb2362618e4bba383260428a` | 430 → 433 |
| `candidate-features-v2.md` | `910ecd01d855dc687230358c025d9d2fdc1f204840cbcb51ae6c10f4b9e63606` | `38ff0bb993788d711de74dacdb0df11c7bacd529782263c33f6f2fdf10497fd8` | 216 → 217 |

Orchestrator verification: the owner's scratchpad old copies hash to the reviewed values; current files hash to the new values; `blocking-key-v1.md` (`3699513d…`), `candidate-features-v1.md` (`6069a14b…`), `researcher-resolution-v1.md` (`b1199d4a…`, DRAFT) and the other policies unchanged.

## Edits (owner's before/after table, line numbers old → new)

**blocking-key-v2.md**
1. Header :7 — DRAFT → "ACCEPTED by human order phase-5a/68 (2026-11-08), including PC-23 to PC-35. Frozen." Behaviour as reviewed in records 25 and 66; any behaviour change needs a new label; text differs from the reviewed version only by 5A-ER-P3; a run made before acceptance or from an uncommitted tree is not accepted evidence (record 56 F8).
2. §0 :19 — adds: each run parameter ≥ 1 (v1 domain, ruling OQ-2, phase-4e/14:30; `BlockingKeyBounds.create` refuses < 1); v2 does not widen it and defines no key or outcome for e.g. `maxKeysPerSubject = 0` (record 43 OQ-V2-2).
3. §0 new bullet :22 — "Code citations": a code or JOBS.md line number refers to commit 234cc8c, before the v2 implementation, unless stated; a symbol-name citation names the reviewed implementation.
4. §3 :56→:57 — "today the published codecs check…" → "before v2 the published codecs checked…".
5. §4 new paragraph :75 — "Scope of these lists": the lists say what keys and features read; run-integrity and binding checks (§§5.1, 6.1, 10) may also read venue/association provenance and record IDs; what they read never enters a key text or feature value (record 56 F4).
6. §6.1 :168→:171 — provenance check applies to every `MENTION_INSTITUTION` association whose `fromId` is m's `mentionId`, whatever its `toId`; wrong `provenance.sources[0]` is a run integrity failure; an association naming no mention of the bound run enters no IA, and whether it fails the run is hadoop-engineer's integrity rule (record 43 OQ-V2-3).
7. §8 :217→:220 — "built from the global family list today" → "Before v2, … were built…".
8. §10 pt 1 :274→:277 — under v2 the work line carries a non-null `venueId` where v1 writes null; the venue record itself is not rendered into the bundle (`SourceBundle.render`) (record 56 F3).
9. §10 pt 1 :275→:278 — "(… holds every record of the v1 bundle, plus the venue record)" → "(… the v2 rendered bundle is never smaller in bytes than the v1 bundle of the same line)" (record 56 F3; supersedes record 25 NIT 2).
10. §16 preamble :392→:395 — items were proposals; implemented locally against the approved text under 5A-DOM-1, 5A-TE-1, 5A-HE-1 and repairs on human order 00 §4; behaviour accepted in order 68; items keep their wording except D6 and past-tense pre-v2 descriptions.
11. D1a :396→:399 — "today" → "before v2 … checked".
12. D4 :399→:402 — "today" → "Before v2, fromSides took…".
13. D6 :401→:404 — states the implemented design (`values` and 1-arg `forKind` stay the seven v1 families; separate union decode table `BlockingFamily.AllLabels`; BlockingPolicySpec.scala:205-239 and :357-385 unchanged) and the alternative (record 25 NIT 1); owner checked BlockingPolicySpec.scala is unmodified against 234cc8c.
14. H6 :409→:412 — adds "and every line whose reason changed between the labels (§11)" (record 25 NIT 3).

**candidate-features-v2.md**
15. Header :7 — DRAFT → ACCEPTED, parallel to row 1.
16. §3 entry 1, new bullet :85 — IA pairs compare as literals and pass through neither `bt` nor `tokens`, so a reference records no code points for this entry (record 50).
17. §9.2 :200→:201 — "computed from the two works' VN" → "which read MISSING_BOTH because neither work there has a venue" (record 43 OQ-V2-1).
18. §11 PC-34 :216→:217 — "(for review) … or an amendment of this draft before it is frozen" → "(accepted with PC-23 to PC-35 by human order phase-5a/68) … it needs a new label".

No section or worked example renumbered.

**RETURNED FOR HUMAN DECISION: none.**

**Left unedited (not behaviour changes):** CF2 §4 entry 12 (:102) "(PC-11 still awaits human confirmation)" — PC-11 is a **v1** choice and no record shows it confirmed (question for the human); BK2 §11 (:290) "unknown until that J05 run" — the pilot measured 0 but under DRAFT policies on an uncommitted tree, so not exit evidence; BK2 §10 :267, :284 "today" still true.

**Owner's statement:** no key text, feature definition, status rule, missing-value rule, bound, counter catalog or wire contract changed; stoplist, ladders, layouts, tags, counter counts (23/29, 46/54), catalogs (22/21), worked-example values, PC texts, field lists and pin rules byte-unchanged, except the PC-34 status annotation and removal of its now-moot "amend this draft" option.

**Re-pins required (routed):** test-engineer (`candidate_v2_expected.py` V2_PINNED :77-78 and its DRAFT header :28-29; `policySha256` in the vectors JSON; `CandidateV2VectorContractSpec.scala` pins :389-391 and the vectors SHA) — order `75`; domain-engineer (comments BlockingPolicy.scala:25, CandidateFeatures.scala:27, BlockingPolicyV2Spec.scala:10, CandidateFeaturesV2Spec.scala:10) — order `73`; hadoop-engineer (JOBS.md:1372, plus the record-65 H1 wording) — order `74`. Record line cites into BK2 shift by +1 to +3.
