# Record 824: code-reviewer 5A-REVIEW-805-C (order 823): REQUEST_CHANGES (DRAFT specs D2), four LOW findings

Stored by the orchestrator. The report is condensed here, with the findings verbatim in substance. The reviewer had no shell, opened no forbidden path and copied no identifier.

**B1 to B8 of review 819 Part B: all resolved.** The reviewer recomputed every new vector (EI R11–R13, G26–G33, PL1–PL10; CF Q2, Q6, C1, C3, C6, C7, §9.1a, T12–T14, M6) and all match. Spot checks also match: CF §9.1 CB column, T1–T5, T11, M1, M4, M5; EI A7, A9–A12, A23, A24, A30, A33, A35, R2, R3, R5, R6, S12, S15, G1, G2, G8, G11–G13, G16, G21. The vector count is 96 (A 35, R 13, S 15, G 33). Nothing frozen or accepted is restated or changed. The human-decision list is exactly OQ-EI-1, -2 and -5.

| ID | Severity | File | Finding | Fix |
|---|---|---|---|---|
| F1 | LOW | EI-v2 §1 (line 32) | The K1 fixed-point check `normalize(ns, v) == Some(v)` does not say which context it runs in. The bare arXiv, 40-hex paper and corpus forms are accepted in dedicated contexts only, so a link-context reading would refuse every such group or conflict key. | State that K1 uses the dedicated context; one vector per namespace. |
| F2 | LOW | EI-v2 §4 (lines 147–162) vs §1 (line 36) | (a) A non-DOI-shaped value in a dedicated DOI field (e.g. an arXiv URL in OpenAlex `doi`) has two readings and no defined counter. (b) Step 1 assumes the v1 normalized DOI exists whenever `lexicalDoi` is Right with DOI shape, but v1 also requires `Text.isToken` and the 512-unit cap, so `d` can be undefined. | Condition step 1 on v1 `normalize(doi, u) == Some(d)`; define the fall-through for dedicated DOI fields, with its counter and a vector. |
| F3 | LOW | EI-v2 line 246, §8 item 3; CF3 §11 items 1a, 2 | Both DRAFTs propose `openalex-slice-v3`, one reading `locations[k].*_url`, the other `referenced_works`. | One slice reads both, or distinct names. |
| F4 | LOW | CF3 §11 item 6 | The adoption list omits the side-codec label dispatch in `MatchCandidates` (`CandidateSide.schemaVersion`, `codecFor`, `isV1Pair`/`isV2Pair`/`onlyPair`). | Name these dispatch points next to `candidate-side-v3`. |
| I1 | INFO | EI-v2 OQ-EI-3 (line 483) | The repository reserved-segment lists need the hosts' own documentation, not arXiv's. Case sensitivity of reserved segments and path literals is unstated. | — |
| I2 | INFO | EI-v2 G28 | The 516-unit raw value cannot occur in a record (512-unit caps). The real overflow is `http://gitlab.com/…` at 512 units, which becomes 513 after the `https` upgrade; a vector would help. | — |
| I3 | INFO | CF3 §2.3 | Cosmetic: the self-citation block splits the CB bullets; T12–T14 are in §9.2 using the §9.1a snapshot. | — |

**Implementation readiness.**
- CF3 is precise enough now for additive, unwired core code in both build variants, provided the work order forbids any change to `supported`, `labelPairs`, `bindingFor` or `codecFor` (that would wire it; the F4 hazard).
- EI-v2 needs F1 and F2 fixed first so that domain-engineer makes no semantic choice.

## Dispositions

- entity-resolution-engineer: D3 of both DRAFTs for F1–F4 and I1–I3 (order 825), then re-review.
- domain-engineer: CF3 as additive, unwired core code now (order 826), with an ER consult review before code-reviewer. EI-v2 code waits for D3.
