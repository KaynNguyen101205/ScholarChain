# Record 673: entity-resolution-engineer 5A-ER-CORE-CONSULT: CONSULT-CHANGES, one LOW code change (order 667)

Stored by the orchestrator. Read-only consult. The hashes observed by the owner match record 664: MatchScoringV1 300a779c…, LlmOutputValidator fd5bb769…, MS 2fd7c478…, LA 8cb4affa…, CF-v1 6069a14b….

**`assembleReasonCodes`: CONFIRMED exact against MS §3.1 and §7, including B1.** `SIDE_ID_CONFLICT` appears exactly once on every side-conflict record and never otherwise. Also confirmed:
- the tier-3 order;
- the Left order;
- the adjudicator is called at most once, for routed pairs only;
- `score` is written only on ACCEPTED and REJECTED;
- the group rows and weights.

## Domain's readings

| Reading | Verdict | Detail |
|---|---|---|
| 1 | **CONSULT-DISAGREE** | Both DOI flags (WORK) or both ORCID flags (MENTION) PRESENT with a sum other than 1 is not a list candidate-features-v1 allows (catalog §3 entry 7, §4 entries 9–10). It must be Left `INVALID_FEATURE_LIST` (MS §9 item 3), not `DOI_ABSENT` / `ORCID_ABSENT`, which would be a false reason code and could let tier 2 accept a corrupted pair. **Change for domain-engineer:** in `MatchScoringV1.admit`, as check 3, return `INVALID_FEATURE_LIST` for non-complementary flag pairs, with tests for 0/0 and 1/1 in both kinds. If the pinned codec already refuses such lists, a test showing that is enough. MS stays unchanged. |
| 2 | AGREE | A decode failure must be INTEGRITY (`DECISION_NOT_PRODUCED`) in J10, never skipped. |
| 3 | AGREE | The LIVE_MODEL record rules are a correct anti-masquerade check. |
| 4 | AGREE | `STUB_REF_MISMATCH` is correct. |
| 5 | AGREE | Advisory: `PairReviewQueueItem.validate` should refuse `IDENTIFIER_NAME_NOT_COMPARABLE` on WORK_WORK items. |
| 6 | AGREE | Not reachable under the stub; settle before any live authorization. |
| 7 | AGREE | The codec must never read model bytes; code-reviewer and test-engineer confirm no production path does. |

**Policy text:** no semantic error; MS and LA stay as they are. Readings 1, 2, 3, 4 and 6 go to a successor revision as clarifications, listed for the human.

**Next:** domain-engineer follow-up (finding 1 plus the reading-5 advisory), combined with the code-reviewer findings of order 666 when they return, then an `sbt check` in both variants.
