# Record 619: domain-engineer reconciliation (order 615) and orchestrator rulings

Stored by the orchestrator.

## Domain-engineer reconciliation (read-only), summary

- **Feasibility.** Both DRAFT policies (MS 960c9d5c…, LA 55949056…) can be implemented in shared `modules/core` source for `core` (Scala 3) and `core212` (Scala 2.12), with no version-specific root:
  - Long arithmetic is safe, since feature values are at most 2^53;
  - StrictMath; SHA-256 via `IdHash.preimage`; sealed classes; `UnsignedUtf8` sorting.
- **Files.** All additions go in new files; none of the 7 pinned core files is edited. Planned:
  - `matching/{FeatureView, MatchScoringV1, DecisionInputs, MatchScore, MatchScoringDigest, LlmOutputValidator, AdjudicationKeys, OfflineStubAdjudicator, MatchScoringConfig}`;
  - `domain/{PairReviewQueueItem (prq1), LlmAdjudication, StrictJson}`.
- **Pins and arithmetic re-checked.** All pins verified. WORK accept set 198 of 2,400; MENTION set and spot scores reproduced.
- **B1 (BLOCKER, policy text).** MS:72 says a tier-3 side conflict carries `P-SIDE-CONFLICT-GUARD`/`SIDE_ID_CONFLICT`, but the table can decide it through other rows with no side-conflict code. Nothing is wrongly accepted; prose and table disagree.
- **Notes:**
  - N1: role law versus label constants (ruled below).
  - N2: J10 cannot read `matching.*` today (ruled below).
  - N3: pin semantics undefined.
  - N4: LA check 3 needs a hand-written strict JSON parser, not ujson; duplicates must be compared after decoding.
  - N5: JCS is not needed in core now.
  - N6: score text depends on the JDK and ujson (s(38) prints `0.933`). A golden 181-value table is needed in both variants.
  - N7: refuse when the labels differ between Dc and the candidate.
  - N8: the DOI/ORCID wording is unreachable.
  - N9: sources order versus RR (unchecked).
  - N10: the queue item needs the queue RunId and its subjectKind tokens.
  - N11: LA record details.
  - N12: a live REJECT carries a high score (future only).
  - N13: E4 is incomplete.
  - N14: the owner of the shared validator fixtures is unnamed.
- **Thresholds.** The `matching.*` thresholds decide nothing; they are a stated-value check (0.93 / 0.35 / 0.65 / 0.93 against W ≥ 38 / ≤ −9 / ≥ 9 / ≤ 37).
- **Recommended configuration check.** Core `statedConfigurationProblems`, compared with `Double.compare`, called by J10 before any write; failure is INVALID_PARAMETER.
- **Test plan.** About 350–400 synthetic vectors, plus sweeps: the 2,400-cell WORK lattice, the ~90-cell MENTION lattice and the 181-value score table, in both variants.

## Orchestrator rulings (the human may overrule)

- **N1: allowed.** The human fixed the thresholds by label: record 609 SD-2 (the W cut points) and SD-6 ("use the numerical example thresholds under the repository's match-scoring-v1 configuration label"). Constants bound to the versioned policy label in shared core are the human-decided policy, not ad-hoc tuning. They must never be selectable by configuration or flag; configuration may only state them and be checked. Precedent: `CandidateFeatures.FamilyLengthLimit`. This ruling covers `match-scoring-v1`'s and `llm-adjudication-v1`'s label constants only.
- **N2: route.** domain-engineer adds `matching.policyVersion` and the four thresholds to the domain-owned configuration component table for hadoop, as a stated-value check only, with the README pin updated. hadoop-engineer's J10 calls core's `statedConfigurationProblems` before any write. spark-engineer is notified, because spark cites `matching.policyVersion` for edges; any spark-side effect gets its own order. This falls within order 609 §3's "configuration checks".
- **B1, N3, N4, N7, N10, N11, N13, N14:** routed to ER's text revision (order 619) together with review 618's findings. Domain implements the parts not affected by B1 now; `MatchScoringV1`'s reason-code assembly follows the revised text.
