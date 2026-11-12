# Record 624: entity-resolution-engineer 5A-ER-SCORE-R3: last text revision before acceptance (order 619)

Stored by the orchestrator. All four files are DRAFT; no acceptance edit was made.

## Orchestrator verification (observed)

| File | sha256 |
|---|---|
| LA `llm-adjudication-v1.md` | **8cb4affa117658d4d4e13f49fb59ff3920f2b55e17b010c233933b69e4041c50** |
| MS `match-scoring-v1.md` | **6a280d3fe95f7d99d35577c5619f2668d2e1c337da140f26e81871f437f08110** |
| EV `er-evaluation-v1.md` | **5b599216e0c0f13455535602be47a2b5d5b3e83cf75679954c62636db2dc535b** |
| DS `scoring-decision-sheet.md` | **7098422ce3344fb38519c2a418f56e6ccd4cb390c41e15bc014abdd583e77232** |

- **LA byte check:** `bom 0 bs_u 3`, so there are no raw BOM bytes and the three ASCII escapes are present.
- **MS:** `PENDING-LA-ACCEPTANCE` occurs once, and MS cites the current LA sha256 8cb4affa… exactly once.

## Owner's report (summary)

1. **618 finding 1.** The escapes are restored. Cause: the Edit tool layer decodes backslash-u escapes in its parameters. The owner worked around it with a two-step edit, so any future edit of LA lines 60, 110 and 208 must be re-checked with the byte check.
2. **618 findings 2–4.**
   - Self-statements now stay true in the accepted bytes; only the Status row records acceptance.
   - EV is accepted third, after MS.
   - Ablation (ii) is G_S = 1 with no named-row condition, in both EV §6 and DS; the weights and team-size rule are frozen.
3. **618 finding 5.** EV §4.1 pins the binary64 Wilson steps (operand order, correctly rounded sqrt, fixed ends for k = 0 and k = N). Recomputation compares values for exact equality, and readers compare parsed doubles, never strings. Checked: 7/13 = 29.14–76.79%.
4. **Advisories.**
   - The position features are PRESENT-only (candidate-features-v1 §3 entries 15 and 16); MS §0.1 lists the 8 PRESENT-only features, and any other status is an invalid list (Left).
   - Live J10 takes the registered prompt and model identity from its input contract, copied from the human authorization.
   - `promptSha256` is bare hex, and an unregistered prompt or model version is refused.
5. **B1.** Every record of a side-conflict pair carries `SIDE_ID_CONFLICT` exactly once, as the last code of part (2), in every tier; a pair without a side conflict never carries it.
   - New complete examples E15 (`P-LLM-BAND`, W = 35) and E16 (`P-REJECT`, W = −35, 0.0812).
   - E1–E14 are unchanged; the accept sets are unchanged (WORK 198 of 2,400); `inputDigest` is unaffected.
6. **Domain notes.**
   - N3: the pins bind exact bytes as review evidence. An additive edit keeps the label with an ER consult; a non-additive edit needs a successor label.
   - N4: duplicates are compared after decoding; NaN, ±Infinity, lone surrogates and raw control characters are NOT_JSON.
   - N7: a label mismatch gives Left `CANDIDATE_LABEL_MISMATCH`.
   - N10: the queue item uses decision tokens and the queue RunId.
   - N11: a live record keeps the received reasons order.
   - N13: E4 is complete (W = 80, 0.9961).
   - N14: test-engineer owns the cross-check fixtures under `tests/**`; rag keeps its `prompts/**` examples.
   - N8: clarified in LA §6 item 8 and MS §4.1.

## Owner risks

- Domain and test vectors need `SIDE_ID_CONFLICT` under B1, including the tier-1 disjoint rows.
- How rag tests and `contractTests` read fixtures under `tests/**` may need build-engineer.
- Under N3, an additive `ConfigFields.scala` edit keeps the label, with an ER consult (this bears on ruling N2).

**Next:** narrow code-reviewer re-check (order 625). The orchestrator sends the final MS hash to domain-engineer (order 620) for its reason-code assembly.
