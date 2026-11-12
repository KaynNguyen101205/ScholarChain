# Record 674: code-reviewer 5A-CR-CORE-MATCH: REQUEST_CHANGES on tests (order 666), with the hash evidence for finding 2

Stored by the orchestrator.

## Verified correct

The implementation logic matches MS (2fd7c478…) and LA (8cb4affa…) on every point checked:
- groups and named rows, the absent-status rule, tiers 1–4, the six-part reasonCodes order with B1, score and POINTS, the Left precedence, the md2 mapping, the inputDigest framing;
- validator checks 1–10, StrictJson (N4), check-10 cases (a)–(d), the inputHash/cacheKey/adjudicationRef framing, the stub record;
- Scala 2.12/3 shared source only; deterministic.

## Findings

1. **MEDIUM.** Tier-1 corroboration clauses are not individually tested:
   - X-W-DOI-SHARED-UNCORROBORATED's `title == -40` clause, with failure input W = 0 (TITLE −40);
   - the NAME ≤ −25 boundary (−25 versus −30);
   - the disjoint-row W ≥ T_L boundary at 8/9;
   - the test named "CONFLICT at T_L" uses W = 25.
   Fix: add per-clause boundary cases and rename the test (domain-engineer).
2. **LOW.** Hash evidence missing. **Closed by the orchestrator below.**
3. **LOW.** Reading 3 (the LIVE_MODEL rules) goes beyond the LA text. ER's consult (record 673) AGREEs with it; it is listed as a successor clarification.
4. **LOW, advisory.** The public `LlmAdjudicationOutput.read`: restrict its visibility, or add a test that only the validator reads raw model bytes.
5. **LOW, advisory.** Two score tests build the expectation from the function under test; the MENTION lattice does not check W independently.

**Owner readings:** 1 is correct by §7 but not stated literally. ER's consult (record 673) **disagrees**: non-complementary flags must be INVALID_FEATURE_LIST. 2 and 4–7 are correct.

## Hash evidence for finding 2 (orchestrator, observed)

The seven pinned core files (MS line 9, record 619) are **byte-identical to HEAD and to the MS pins**:

```
78f57310d40aae7cf3fc6e040e63d5a5eb1212514784716848a96d9b7a32c849  modules/core/src/main/scala/scholarchain/domain/MatchDecisionV2.scala  (HEAD 78f57310d40aae7c…)
ea71c15deb97607b14ee44ccc1263501336b0809b052cd1bb6477a83446edcf1  modules/core/src/main/scala/scholarchain/domain/MatchCandidates.scala  (HEAD ea71c15deb97607b…)
933b633828c760324da2853ced993affea4aa6a19dddc3a77ea1fce79cc2c5be  modules/core/src/main/scala/scholarchain/domain/SourceRecords.scala  (HEAD 933b633828c76032…)
2f8191cce84585bec5fd2aae16fcd0509dfcd02e434012ed9e639e54b33fd80d  modules/core/src/main/scala/scholarchain/domain/Values.scala  (HEAD 2f8191cce84585be…)
ed6843d7fba3dc8244d94690e682afaddde641b5eb29863b43fd9d5f27ae5b0f  modules/core/src/main/scala/scholarchain/domain/IdHash.scala  (HEAD ed6843d7fba3dc82…)
0a1c6ef2faea78a3b7a5b4ce3666f81a975dc5fc01b2776a601e49657f9bb544  modules/core/src/main/scala/scholarchain/domain/ResolutionIds.scala  (HEAD 0a1c6ef2faea78a3…)
aa425019307f19b8919b5d2b849e62b5b6a250655fa2d845a98c5683540b9c3a  modules/core/src/main/scala/scholarchain/config/ConfigFields.scala  (HEAD aa425019307f19b8…)
```

All new core files (order 620):

```
e131803c45fa95e44803d9b18e4cc41408efbc3966b34629aa17b4953adaedaf  modules/core/src/main/scala/scholarchain/matching/DecisionInputs.scala
f5dcb20eed4b7c79a23892bc01c921d9249e361baacd39edd69acd9ece83f727  modules/core/src/main/scala/scholarchain/matching/FeatureView.scala
fd5bb769f571d1fc623f1f184cf23d9ca714d73d1e244dcbf770762a950074cc  modules/core/src/main/scala/scholarchain/matching/LlmOutputValidator.scala
a18896a7a5fd6cd9261d9619f057e2e3f68f79552e77c795ce928256feed3179  modules/core/src/main/scala/scholarchain/matching/MatchScore.scala
26eeddbf7f96cbcba388bfe9ce8650b666c2a57b0c22d6f94191ec9e8bb40ec3  modules/core/src/main/scala/scholarchain/matching/MatchScoringConfig.scala
0e2c59d6ef36bc4cad006c8c1030a32ca2c0e22bd6829fbc23cd0173b066d300  modules/core/src/main/scala/scholarchain/matching/MatchScoringDigest.scala
300a779ccbf67809c3da5710f5b7d408d2372698c568a46975d5734a690407c9  modules/core/src/main/scala/scholarchain/matching/MatchScoringV1.scala
8717b6d40384d564b25dec6a3821cdeaa5ec593d0a77ec16534a2b08aa57b863  modules/core/src/main/scala/scholarchain/matching/OfflineStubAdjudicator.scala
cb4a344a323cc9db7f7ff07bdd05b5492a0bc082e881ea6b432f756a473cc917  modules/core/src/main/scala/scholarchain/domain/StrictJson.scala
efd84f6435dfb813b1ceca559615007fc0259742bcec75be20fa6dea1658c9ce  modules/core/src/main/scala/scholarchain/domain/LlmAdjudication.scala
8def816197a509dea33e5f6a6f5701b5e052e1705ac50f1281c7139f104569aa  modules/core/src/main/scala/scholarchain/domain/PairReviewQueueItem.scala
73d259cb68ce217fa713f0f1761dbed02e3af018e4ad926861724fce0c3873d3  modules/core/src/test/scala/scholarchain/matching/LlmOutputValidatorSpec.scala
ffa55fe66a7f26904b0763c12bdb66acbfb8178549ac57cf9042a0e830e65be1  modules/core/src/test/scala/scholarchain/matching/MatchScoringV1Spec.scala
1e0d173cb257e36e744dc706869a9987bca00de9e1ddbbe051763b02af6c9297  modules/core/src/test/scala/scholarchain/matching/MatchingContractsSpec.scala
f262a7aafc298a60f165423d9f1b653643cb1e1650d9de08424fe94e3925d94d  modules/core/src/test/scala/scholarchain/matching/MatchingFixtures.scala
cfddad1181a2635ffa8b08d5d40ca5d20e12211f0083aff98468e01311be68e3  modules/core/src/test/scala/scholarchain/domain/StrictJsonSpec.scala
2c6d078ad2f0eac649a1f243947cd6aded68945177248a424425f0008273008d  modules/core/src/test/resources/matching/match-scoring-vectors.synthetic.json
b299d1569c191455b827a954e96ea703d3040249afdf2963cbabb0268721facb  modules/core/tools/gen_match_scoring_vectors.py
```
