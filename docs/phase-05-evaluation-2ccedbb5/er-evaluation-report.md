# ER evaluation report (`er-evaluation-v1`)

HELD-OUT EVALUATION under the freeze manifest named below (EV R7 §9 item 1). The held-out result on these 200 pairs is the first report published under any freeze manifest. It is the held-out result only as the first report published on these 200 pairs under any freeze manifest. The held-out result is immutable.

## Provenance

- Mode: `evaluate`
- Freeze manifest SHA-256: `2ccedbb59625e4fc593f74a651ead8c76520a0ba8659a0abcff8a827d24c2fad` (evidence class REAL_SAMPLE_DERIVED)
- Policy `match-scoring-v1`: `447f264a731075634741b746cd26b10f26cd97710511db639cb043db08905594` (ACCEPTED)
- Policy `llm-adjudication-v1`: `a7f31b037c5fe96e4798c7983b257147c08ab363cd08763604d8b57411e93662` (ACCEPTED)
- Policy `er-evaluation-v1`: `514c0e019028ec9aaa01edb2f83ac962ef8059a28cc1e86df989b4759d9038f4` (ACCEPTED)
- Policy `researcher-resolution-v1`: `d537eacdb6ce12a20fde78641c1ed4e344361cffc95a3cbdfa6168d78debfe53` (ACCEPTED)
- Policy `candidate-features-v1`: `6069a14b01719c09ca5fcf83abf8c6420af2062f6a24033639a33e9f609200ca` (FROZEN)
- Policy `blocking-key-v1`: `3699513d86b59a78b605ae6eec165abfd163099119e92b8c90a3384355b524ad` (FROZEN)
- Thresholds `match-thresholds-v1`: T_A = 38, T_L = 9, T_R = -9, G_S = 10; score = `score` = round4(1 / (1 + 2^(−W/10))). The computation is `1.0 / (1.0 + StrictMath.pow(2.0, -W / 10.0))` in binary64, then `Math.floor(x * 10000.0 + 0.5) / 10000.0`.
- Feature and blocking labels: `candidate-features-v1`, `blocking-key-v1`
- Adjudicator: `llm-adjudication-v1`, model `llm-offline-stub-v1`, prompt `llm-offline-stub-noprompt-v1` (offline stub, SYNTHETIC/OFFLINE marking); live prompt pin `llm-adjudication-prompt-v3` `d83c7721b2a16ba3256226b914692fc7be38ef79154a824f9de93093cd781ded` (not used by the stub)
- Code commit: `32b660f38778eeee5d4fcd7b6451cae38a1f0eb9` (as stated by the freeze manifest; see the residual under Limits)
- Attempt 1 (publishing: this report; every attempt is listed under Attempts)
- Number formats: Rule HALF_UP_2DP_EXACT_BINARY (EV §4.1): every metric and Wilson bound is a binary64 value (a quotient of integer counts, or the pinned Wilson steps with z = 1.96 and exact ends at k = 0 and k = N); a printed percentage is that value times 100.0 in binary64, rounded to 2 decimals by RoundingMode.HALF_UP on its exact binary value (java.math.BigDecimal). The JSON report carries every count and every unrounded value as a round-trip decimal, so every value can be recomputed. F1 has no interval.
- Thresholds and weights: The thresholds and the weights were chosen before evaluation and are not empirically calibrated (SD-2). The README's numerical example thresholds are used under this repository's label match-scoring-v1 (threshold set match-thresholds-v1), not under the example's label; the example is a configuration example, not a mandatory accuracy target (SD-6).
- Weights (match-scoring-v1 §3.3 and §4.3): WORK, W = TITLE + YEAR + AUTHORS in [-100, 80]. TITLE: no tokens 0; tokens equal with at least 3 tokens +40; tokens equal (short) +10; Jt >= 9/10 +30; >= 7/10 +15; >= 5/10 0; >= 3/10 -20; otherwise -40. YEAR: absent 0; distance 0 +10; 1 +3; 2 -5; >= 3 -20. AUTHORS: first family equal +10, different -10, absent 0; author keys none 0, Ja >= 8/10 +15, >= 5/10 +5, >= 2/10 -5, otherwise -20; team size unknown 0, equal +5, near (1 to 2) 0, far (>= 3) -10.
- Weights (match-scoring-v1 §3.3 and §4.3): MENTION, W = NAME + WORK_CONTEXT + COAUTHOR in [-35, 55]. NAME: family absent 0; family equal and given different -25; family equal and initials incompatible -25; folded equal +25; family and given equal +25; family equal and initials compatible +12; family equal only +5; family edit distance 1 +5; family different -30. WORK_CONTEXT: same work by DOI +20, by title +15; then same position +10 more, different position -5 more; no shared work 0. COAUTHOR (only with no shared work): absent 0; >= 3 +25; 2 +18; 1 +10; none of >= 4 keys -5; none 0.
- Set `b2`: return file SHA-256 `905f9bbf39caeb6c375043f448fcf405955e3daade29a5608da6c3323e56bf91`; decision run `run-5a72800000000000000000000000b2a0`, Dc SHA-256 `40dffd589a70e3f9d4805bcfa9ef7284e98ee67dac2e5ecedf305f0058a451ce`; decision time 2026-11-12T19:13:39.066494026Z to 2026-11-12T19:13:47.840174948Z
- Set `4e`: return file SHA-256 `50a642632a8d82d8a50a7aadf0ae4166a99355295f5403cd3ebabb0d6920797d`; decision run `run-5a728000000000000000000000004ea0`, Dc SHA-256 `3083354e82387894d3437ca84fa68ab192c22f3f8137bca430408c26d79d2dc9`; decision time 2026-11-12T19:14:42.071023975Z to 2026-11-12T19:14:45.863344968Z
- Private output `attempt-001/errors.jsonl` SHA-256 `9e239c225759059c70e715928e08841697b21c61ca58a6a0cef16edd8ee0b24b`
- Private output `attempt-001/joined-pairs.jsonl` SHA-256 `c18db68fc759bbc9f71382dd60bdb405f5f1f63bb9504cf06b8775474aa3b644`
- Private output `attempt-001/refusals.txt` SHA-256 `e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855`

## Attempts

Every attempt in the attempt log up to and including the publishing attempt (EV §5 item 6), counts and codes only.

| attempt | UTC | mode | outcome | step | labels read | refusal codes (count) | error code | return-file SHA-256 (set: observed, match) | publication |
|---|---|---|---|---|---|---|---|---|---|
| 1 | 2026-11-13T01:34:08.396Z | evaluate | COMPLETED | E7 | true | none | none | b2: `905f9bbf39caeb6c375043f448fcf405955e3daade29a5608da6c3323e56bf91`, true; 4e: `50a642632a8d82d8a50a7aadf0ae4166a99355295f5403cd3ebabb0d6920797d`, true | publishing: this report |

Authorization SHA-256 `16d698d232cee3820109d98d882fdd7edb6606fdede4e5df23ab998e0d6b1102`; freeze-manifest SHA-256 `2ccedbb59625e4fc593f74a651ead8c76520a0ba8659a0abcff8a827d24c2fad` (every attempt carries both). Recorded torn lines of the attempt log: none.

## Evaluation findings

### Set `b2`

Return file: 176 rows; BOM removed: true; labels trimmed 0, case-folded 0; id_conflict trimmed 0, case-folded 0, UNSTATED 0; non-blank notes 176.

#### b2 / WORK (work resolution)

| label \ decision | accepted | rejected | unresolved | conflict | total |
|---|---|---|---|---|---|
| SAME | 25 | 0 | 1 | 2 | 28 |
| DIFFERENT | 0 | 15 | 1 | 0 | 16 |
| UNCERTAIN | 0 | 0 | 0 | 0 | 0 |
| total | 25 | 15 | 2 | 2 | 44 |

| metric | value | num/den | Wilson 95% |
|---|---|---|---|
| precision | 100.00% | 25/25 | [86.68%, 100.00%] |
| recall | 89.29% | 25/28 | [72.80%, 96.29%] |
| F1 | 94.34% | 50/53 | |
| coverage | 90.91% | 40/44 | [78.84%, 96.41%] |
| unresolved rate | 4.55% | 2/44 | [1.26%, 15.14%] |
| conflict rate | 4.55% | 2/44 | [1.26%, 15.14%] |

UNCERTAIN rows are excluded from precision and recall (headline). Bounds, not headlines: UNCERTAIN as SAME gives P 100.00%, R 89.29%, F1 94.34%; UNCERTAIN as DIFFERENT gives P 100.00%, R 89.29%, F1 94.34%.

By match path (recall within a path is recall among the SAME pairs that path decided):

| path | n | SAME a/r/u/c | DIFF a/r/u/c | UNC a/r/u/c | precision | recall within path | F1 | coverage | unresolved | conflict |
|---|---|---|---|---|---|---|---|---|---|---|
| EXACT_ID | 20 | 5/0/0/2 | 0/13/0/0 | 0/0/0/0 | 100.00% | 71.43% | 83.33% | 90.00% | 0.00% | 10.00% |
| DETERMINISTIC_BIBLIOGRAPHIC | 20 | 20/0/0/0 | 0/0/0/0 | 0/0/0/0 | 100.00% | 100.00% | 100.00% | 100.00% | 0.00% | 0.00% |
| PROBABILISTIC | 3 | 0/0/0/0 | 0/2/1/0 | 0/0/0/0 | N/A | N/A | N/A | 66.67% | 33.33% | 0.00% |
| LLM_ADJUDICATED (offline stub (SYNTHETIC/OFFLINE): always abstains; zero real adjudication coverage) | 1 | 0/0/1/0 | 0/0/0/0 | 0/0/0/0 | N/A | 0.00% | N/A | 0.00% | 100.00% | 0.00% |
| (unassigned) | 0 | 0/0/0/0 | 0/0/0/0 | 0/0/0/0 | N/A | N/A | N/A | N/A | N/A | N/A |
| **sum = WORK** | 44 | 25/0/1/2 | 0/15/1/0 | 0/0/0/0 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% |

Reconciliation: the path tables add up, cell by cell, to the kind table (this holds by construction: each pair has one path). Independently, the kind table's row totals equal the label counts of the return file, its column totals equal the outcome counts of the decision records, and its n equals the manifest entries of the kind.

| path | outcomes a/r/u/c | rules fired (count) |
|---|---|---|
| EXACT_ID | 5/13/0/2 | `X-W-DOI-DISJOINT` 13, `X-W-DOI-DISJOINT-CONTRADICTED` 1, `X-W-DOI-SHARED` 5, `X-W-DOI-SHARED-SIDE-CONFLICT` 1 |
| DETERMINISTIC_BIBLIOGRAPHIC | 20/0/0/0 | `D-W-TITLE-YEAR-AUTHORS` 20 |
| PROBABILISTIC | 0/2/1/0 | `P-REJECT` 2, `P-UNRESOLVED-BAND` 1 |
| LLM_ADJUDICATED | 0/0/1/0 | `L-ROUTED` 1, `L-STUB-ABSTAIN` 1, `P-LLM-BAND` 1 |
| (unassigned) | 0/0/0/0 | none |

| id_conflict | n | accepted | rejected | unresolved | conflict | DOI_DISJOINT | ID_DIFFERENT_EVIDENCE_SAME | ID_SAME_EVIDENCE_DIFFERENT |
|---|---|---|---|---|---|---|---|---|
| Y | 14 | 0 | 13 | 0 | 1 | 14 | 1 | 0 |
| N | 30 | 25 | 2 | 2 | 1 | 0 | 0 | 0 |
| UNSTATED | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |

R-G1 check: accepted pairs with id_conflict = Y: 0. id_conflict covers DOIs only; MENTION ORCID conflicts are not human-checked.

#### b2 / MENTION (researcher resolution, pair level)

| label \ decision | accepted | rejected | unresolved | conflict | total |
|---|---|---|---|---|---|
| SAME | 8 | 0 | 20 | 0 | 28 |
| DIFFERENT | 0 | 62 | 0 | 0 | 62 |
| UNCERTAIN | 11 | 6 | 24 | 1 | 42 |
| total | 19 | 68 | 44 | 1 | 132 |

| metric | value | num/den | Wilson 95% |
|---|---|---|---|
| precision | 100.00% | 8/8 | [67.56%, 100.00%] |
| recall | 28.57% | 8/28 | [15.25%, 47.06%] |
| F1 | 44.44% | 16/36 | |
| coverage | 65.91% | 87/132 | [57.48%, 73.44%] |
| unresolved rate | 33.33% | 44/132 | [25.86%, 41.75%] |
| conflict rate | 0.76% | 1/132 | [0.13%, 4.17%] |

UNCERTAIN rows are excluded from precision and recall (headline). Bounds, not headlines: UNCERTAIN as SAME gives P 100.00%, R 27.14%, F1 42.70%; UNCERTAIN as DIFFERENT gives P 42.11%, R 28.57%, F1 34.04%.

By match path (recall within a path is recall among the SAME pairs that path decided):

| path | n | SAME a/r/u/c | DIFF a/r/u/c | UNC a/r/u/c | precision | recall within path | F1 | coverage | unresolved | conflict |
|---|---|---|---|---|---|---|---|---|---|---|
| EXACT_ID | 25 | 3/0/0/0 | 0/9/0/0 | 11/1/0/1 | 100.00% | 100.00% | 100.00% | 96.00% | 0.00% | 4.00% |
| DETERMINISTIC_BIBLIOGRAPHIC | 3 | 3/0/0/0 | 0/0/0/0 | 0/0/0/0 | 100.00% | 100.00% | 100.00% | 100.00% | 0.00% | 0.00% |
| PROBABILISTIC | 62 | 2/0/0/0 | 0/53/0/0 | 0/5/2/0 | 100.00% | 100.00% | 100.00% | 96.77% | 3.23% | 0.00% |
| LLM_ADJUDICATED (offline stub (SYNTHETIC/OFFLINE): always abstains; zero real adjudication coverage) | 42 | 0/0/20/0 | 0/0/0/0 | 0/0/22/0 | N/A | 0.00% | N/A | 0.00% | 100.00% | 0.00% |
| (unassigned) | 0 | 0/0/0/0 | 0/0/0/0 | 0/0/0/0 | N/A | N/A | N/A | N/A | N/A | N/A |
| **sum = MENTION** | 132 | 8/0/20/0 | 0/62/0/0 | 11/6/24/1 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% |

Reconciliation: the path tables add up, cell by cell, to the kind table (this holds by construction: each pair has one path). Independently, the kind table's row totals equal the label counts of the return file, its column totals equal the outcome counts of the decision records, and its n equals the manifest entries of the kind.

| path | outcomes a/r/u/c | rules fired (count) |
|---|---|---|
| EXACT_ID | 14/10/0/1 | `X-M-ORCID-DISJOINT` 10, `X-M-ORCID-SHARED` 14, `X-M-ORCID-SHARED-SIDE-CONFLICT` 1 |
| DETERMINISTIC_BIBLIOGRAPHIC | 3/0/0/0 | `D-M-SAME-WORK-SLOT-NAME` 3 |
| PROBABILISTIC | 2/58/2/0 | `P-ACCEPT` 2, `P-REJECT` 58, `P-UNRESOLVED-BAND` 2 |
| LLM_ADJUDICATED | 0/0/42/0 | `L-ROUTED` 42, `L-STUB-ABSTAIN` 42, `P-LLM-BAND` 41, `P-SIDE-CONFLICT-GUARD` 1 |
| (unassigned) | 0/0/0/0 | none |

| id_conflict | n | accepted | rejected | unresolved | conflict | DOI_DISJOINT | ID_DIFFERENT_EVIDENCE_SAME | ID_SAME_EVIDENCE_DIFFERENT |
|---|---|---|---|---|---|---|---|---|
| Y | 103 | 14 | 63 | 25 | 1 | 0 | 0 | 0 |
| N | 29 | 5 | 5 | 19 | 0 | 0 | 0 | 0 |
| UNSTATED | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |

R-G1 check: accepted pairs with id_conflict = Y: 14. id_conflict covers DOIs only; MENTION ORCID conflicts are not human-checked.

#### b2 / MENTION cluster level (J11)

| label \ decision | accepted | rejected | unresolved | conflict | total |
|---|---|---|---|---|---|
| SAME | 8 | 0 | 20 | 0 | 28 |
| DIFFERENT | 0 | 61 | 0 | 1 | 62 |
| UNCERTAIN | 9 | 5 | 24 | 4 | 42 |
| total | 17 | 66 | 44 | 5 | 132 |

| metric | value | num/den | Wilson 95% |
|---|---|---|---|
| precision | 100.00% | 8/8 | [67.56%, 100.00%] |
| recall | 28.57% | 8/28 | [15.25%, 47.06%] |
| F1 | 44.44% | 16/36 | |
| coverage | 62.88% | 83/132 | [54.38%, 70.65%] |
| unresolved rate | 33.33% | 44/132 | [25.86%, 41.75%] |
| conflict rate | 3.79% | 5/132 | [1.63%, 8.56%] |

UNCERTAIN rows are excluded from precision and recall (headline). Bounds, not headlines: UNCERTAIN as SAME gives P 100.00%, R 24.29%, F1 39.08%; UNCERTAIN as DIFFERENT gives P 47.06%, R 28.57%, F1 35.56%.

C-8 dormancy (RR §13): on a run bound to current J01 output C-8 fires on no component, so two DBLP homonyms joined in one component are not blocked by it; C-8 = 0 means the check could not fire, not that no DBLP homonym was present.

#### b2 / representative errors (EV §5)

Tracked entries carry ordinal, kind, matchPath, outcome, rulesFired and a rule-level diagnosis only (SD-8). An ordinal entry carries its kind, path, outcome and rule IDs. Anyone who holds the base candidate run can narrow an entry to the candidates that took the same rule path, and when that set is small, can learn the label class of that entry's pair (EV §5).

WORK: FP 0, FN 3 (rejected 0, conflict 2, unresolved 1), R-G1 0. Selection: all when at most 10, otherwise the first 10 by salted hash rank.

| ordinal | kind | path | outcome | rulesFired | diagnosis |
|---|---|---|---|---|---|
| b2 FN-W-01 | WORK | EXACT_ID | conflict | `X-W-DOI-DISJOINT-CONTRADICTED` | conflict by `X-W-DOI-DISJOINT-CONTRADICTED` on path EXACT_ID (conflict) |
| b2 FN-W-02 | WORK | EXACT_ID | conflict | `X-W-DOI-SHARED-SIDE-CONFLICT` | conflict by `X-W-DOI-SHARED-SIDE-CONFLICT` on path EXACT_ID (conflict) |
| b2 FN-W-03 | WORK | LLM_ADJUDICATED | unresolved | `P-LLM-BAND`, `L-ROUTED`, `L-STUB-ABSTAIN` | unresolved by `P-LLM-BAND` on path LLM_ADJUDICATED (unresolved) |

MENTION: FP 0, FN 20 (rejected 0, conflict 0, unresolved 20), R-G1 14. Selection: all when at most 10, otherwise the first 10 by salted hash rank.

| ordinal | kind | path | outcome | rulesFired | diagnosis |
|---|---|---|---|---|---|
| b2 FN-M-01 | MENTION | LLM_ADJUDICATED | unresolved | `P-LLM-BAND`, `L-ROUTED`, `L-STUB-ABSTAIN` | unresolved by `P-LLM-BAND` on path LLM_ADJUDICATED (unresolved) |
| b2 FN-M-02 | MENTION | LLM_ADJUDICATED | unresolved | `P-LLM-BAND`, `L-ROUTED`, `L-STUB-ABSTAIN` | unresolved by `P-LLM-BAND` on path LLM_ADJUDICATED (unresolved) |
| b2 FN-M-03 | MENTION | LLM_ADJUDICATED | unresolved | `P-SIDE-CONFLICT-GUARD`, `L-ROUTED`, `L-STUB-ABSTAIN` | unresolved by `P-SIDE-CONFLICT-GUARD` on path LLM_ADJUDICATED (unresolved) |
| b2 FN-M-04 | MENTION | LLM_ADJUDICATED | unresolved | `P-LLM-BAND`, `L-ROUTED`, `L-STUB-ABSTAIN` | unresolved by `P-LLM-BAND` on path LLM_ADJUDICATED (unresolved) |
| b2 FN-M-05 | MENTION | LLM_ADJUDICATED | unresolved | `P-LLM-BAND`, `L-ROUTED`, `L-STUB-ABSTAIN` | unresolved by `P-LLM-BAND` on path LLM_ADJUDICATED (unresolved) |
| b2 FN-M-06 | MENTION | LLM_ADJUDICATED | unresolved | `P-LLM-BAND`, `L-ROUTED`, `L-STUB-ABSTAIN` | unresolved by `P-LLM-BAND` on path LLM_ADJUDICATED (unresolved) |
| b2 FN-M-07 | MENTION | LLM_ADJUDICATED | unresolved | `P-LLM-BAND`, `L-ROUTED`, `L-STUB-ABSTAIN` | unresolved by `P-LLM-BAND` on path LLM_ADJUDICATED (unresolved) |
| b2 FN-M-08 | MENTION | LLM_ADJUDICATED | unresolved | `P-LLM-BAND`, `L-ROUTED`, `L-STUB-ABSTAIN` | unresolved by `P-LLM-BAND` on path LLM_ADJUDICATED (unresolved) |
| b2 FN-M-09 | MENTION | LLM_ADJUDICATED | unresolved | `P-LLM-BAND`, `L-ROUTED`, `L-STUB-ABSTAIN` | unresolved by `P-LLM-BAND` on path LLM_ADJUDICATED (unresolved) |
| b2 FN-M-10 | MENTION | LLM_ADJUDICATED | unresolved | `P-LLM-BAND`, `L-ROUTED`, `L-STUB-ABSTAIN` | unresolved by `P-LLM-BAND` on path LLM_ADJUDICATED (unresolved) |
| b2 RG1-M-01 | MENTION | EXACT_ID | accepted | `X-M-ORCID-SHARED` | accepted by `X-M-ORCID-SHARED` on path EXACT_ID |
| b2 RG1-M-02 | MENTION | EXACT_ID | accepted | `X-M-ORCID-SHARED` | accepted by `X-M-ORCID-SHARED` on path EXACT_ID |
| b2 RG1-M-03 | MENTION | EXACT_ID | accepted | `X-M-ORCID-SHARED` | accepted by `X-M-ORCID-SHARED` on path EXACT_ID |
| b2 RG1-M-04 | MENTION | EXACT_ID | accepted | `X-M-ORCID-SHARED` | accepted by `X-M-ORCID-SHARED` on path EXACT_ID |
| b2 RG1-M-05 | MENTION | EXACT_ID | accepted | `X-M-ORCID-SHARED` | accepted by `X-M-ORCID-SHARED` on path EXACT_ID |
| b2 RG1-M-06 | MENTION | EXACT_ID | accepted | `X-M-ORCID-SHARED` | accepted by `X-M-ORCID-SHARED` on path EXACT_ID |
| b2 RG1-M-07 | MENTION | EXACT_ID | accepted | `X-M-ORCID-SHARED` | accepted by `X-M-ORCID-SHARED` on path EXACT_ID |
| b2 RG1-M-08 | MENTION | EXACT_ID | accepted | `X-M-ORCID-SHARED` | accepted by `X-M-ORCID-SHARED` on path EXACT_ID |
| b2 RG1-M-09 | MENTION | EXACT_ID | accepted | `X-M-ORCID-SHARED` | accepted by `X-M-ORCID-SHARED` on path EXACT_ID |
| b2 RG1-M-10 | MENTION | PROBABILISTIC | accepted | `P-ACCEPT` | accepted by `P-ACCEPT` on path PROBABILISTIC |
| b2 RG1-M-11 | MENTION | EXACT_ID | accepted | `X-M-ORCID-SHARED` | accepted by `X-M-ORCID-SHARED` on path EXACT_ID |
| b2 RG1-M-12 | MENTION | EXACT_ID | accepted | `X-M-ORCID-SHARED` | accepted by `X-M-ORCID-SHARED` on path EXACT_ID |
| b2 RG1-M-13 | MENTION | EXACT_ID | accepted | `X-M-ORCID-SHARED` | accepted by `X-M-ORCID-SHARED` on path EXACT_ID |
| b2 RG1-M-14 | MENTION | EXACT_ID | accepted | `X-M-ORCID-SHARED` | accepted by `X-M-ORCID-SHARED` on path EXACT_ID |

### Set `4e`

Return file: 24 rows; BOM removed: false; labels trimmed 0, case-folded 0; id_conflict trimmed 0, case-folded 0, UNSTATED 0; non-blank notes 24.

#### 4e / WORK (work resolution)

| label \ decision | accepted | rejected | unresolved | conflict | total |
|---|---|---|---|---|---|
| SAME | 4 | 0 | 0 | 1 | 5 |
| DIFFERENT | 0 | 0 | 0 | 0 | 0 |
| UNCERTAIN | 0 | 0 | 0 | 0 | 0 |
| total | 4 | 0 | 0 | 1 | 5 |

| metric | value | num/den | Wilson 95% |
|---|---|---|---|
| precision | 100.00% | 4/4 | [51.01%, 100.00%] |
| recall | 80.00% | 4/5 | [37.55%, 96.38%] |
| F1 | 88.89% | 8/9 | |
| coverage | 80.00% | 4/5 | [37.55%, 96.38%] |
| unresolved rate | 0.00% | 0/5 | [0.00%, 43.45%] |
| conflict rate | 20.00% | 1/5 | [3.62%, 62.45%] |

UNCERTAIN rows are excluded from precision and recall (headline). Bounds, not headlines: UNCERTAIN as SAME gives P 100.00%, R 80.00%, F1 88.89%; UNCERTAIN as DIFFERENT gives P 100.00%, R 80.00%, F1 88.89%.

By match path (recall within a path is recall among the SAME pairs that path decided):

| path | n | SAME a/r/u/c | DIFF a/r/u/c | UNC a/r/u/c | precision | recall within path | F1 | coverage | unresolved | conflict |
|---|---|---|---|---|---|---|---|---|---|---|
| EXACT_ID | 5 | 4/0/0/1 | 0/0/0/0 | 0/0/0/0 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% |
| DETERMINISTIC_BIBLIOGRAPHIC | 0 | 0/0/0/0 | 0/0/0/0 | 0/0/0/0 | N/A | N/A | N/A | N/A | N/A | N/A |
| PROBABILISTIC | 0 | 0/0/0/0 | 0/0/0/0 | 0/0/0/0 | N/A | N/A | N/A | N/A | N/A | N/A |
| LLM_ADJUDICATED (offline stub (SYNTHETIC/OFFLINE): always abstains; zero real adjudication coverage) | 0 | 0/0/0/0 | 0/0/0/0 | 0/0/0/0 | N/A | N/A | N/A | N/A | N/A | N/A |
| (unassigned) | 0 | 0/0/0/0 | 0/0/0/0 | 0/0/0/0 | N/A | N/A | N/A | N/A | N/A | N/A |
| **sum = WORK** | 5 | 4/0/0/1 | 0/0/0/0 | 0/0/0/0 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% |

Reconciliation: the path tables add up, cell by cell, to the kind table (this holds by construction: each pair has one path). Independently, the kind table's row totals equal the label counts of the return file, its column totals equal the outcome counts of the decision records, and its n equals the manifest entries of the kind.

| path | outcomes a/r/u/c | rules fired (count) |
|---|---|---|
| EXACT_ID | 4/0/0/1 | `X-W-DOI-SHARED` 4, `X-W-DOI-SHARED-UNCORROBORATED` 1 |
| DETERMINISTIC_BIBLIOGRAPHIC | 0/0/0/0 | none |
| PROBABILISTIC | 0/0/0/0 | none |
| LLM_ADJUDICATED | 0/0/0/0 | none |
| (unassigned) | 0/0/0/0 | none |

| id_conflict | n | accepted | rejected | unresolved | conflict | DOI_DISJOINT | ID_DIFFERENT_EVIDENCE_SAME | ID_SAME_EVIDENCE_DIFFERENT |
|---|---|---|---|---|---|---|---|---|
| Y | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |
| N | 5 | 4 | 0 | 0 | 1 | 0 | 0 | 1 |
| UNSTATED | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |

R-G1 check: accepted pairs with id_conflict = Y: 0. id_conflict covers DOIs only; MENTION ORCID conflicts are not human-checked.

#### 4e / MENTION (researcher resolution, pair level)

| label \ decision | accepted | rejected | unresolved | conflict | total |
|---|---|---|---|---|---|
| SAME | 15 | 0 | 4 | 0 | 19 |
| DIFFERENT | 0 | 0 | 0 | 0 | 0 |
| UNCERTAIN | 0 | 0 | 0 | 0 | 0 |
| total | 15 | 0 | 4 | 0 | 19 |

| metric | value | num/den | Wilson 95% |
|---|---|---|---|
| precision | 100.00% | 15/15 | [79.61%, 100.00%] |
| recall | 78.95% | 15/19 | [56.67%, 91.49%] |
| F1 | 88.24% | 30/34 | |
| coverage | 78.95% | 15/19 | [56.67%, 91.49%] |
| unresolved rate | 21.05% | 4/19 | [8.51%, 43.33%] |
| conflict rate | 0.00% | 0/19 | [0.00%, 16.82%] |

UNCERTAIN rows are excluded from precision and recall (headline). Bounds, not headlines: UNCERTAIN as SAME gives P 100.00%, R 78.95%, F1 88.24%; UNCERTAIN as DIFFERENT gives P 100.00%, R 78.95%, F1 88.24%.

By match path (recall within a path is recall among the SAME pairs that path decided):

| path | n | SAME a/r/u/c | DIFF a/r/u/c | UNC a/r/u/c | precision | recall within path | F1 | coverage | unresolved | conflict |
|---|---|---|---|---|---|---|---|---|---|---|
| EXACT_ID | 1 | 1/0/0/0 | 0/0/0/0 | 0/0/0/0 | 100.00% | 100.00% | 100.00% | 100.00% | 0.00% | 0.00% |
| DETERMINISTIC_BIBLIOGRAPHIC | 14 | 14/0/0/0 | 0/0/0/0 | 0/0/0/0 | 100.00% | 100.00% | 100.00% | 100.00% | 0.00% | 0.00% |
| PROBABILISTIC | 0 | 0/0/0/0 | 0/0/0/0 | 0/0/0/0 | N/A | N/A | N/A | N/A | N/A | N/A |
| LLM_ADJUDICATED (offline stub (SYNTHETIC/OFFLINE): always abstains; zero real adjudication coverage) | 4 | 0/0/4/0 | 0/0/0/0 | 0/0/0/0 | N/A | 0.00% | N/A | 0.00% | 100.00% | 0.00% |
| (unassigned) | 0 | 0/0/0/0 | 0/0/0/0 | 0/0/0/0 | N/A | N/A | N/A | N/A | N/A | N/A |
| **sum = MENTION** | 19 | 15/0/4/0 | 0/0/0/0 | 0/0/0/0 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% |

Reconciliation: the path tables add up, cell by cell, to the kind table (this holds by construction: each pair has one path). Independently, the kind table's row totals equal the label counts of the return file, its column totals equal the outcome counts of the decision records, and its n equals the manifest entries of the kind.

| path | outcomes a/r/u/c | rules fired (count) |
|---|---|---|
| EXACT_ID | 1/0/0/0 | `X-M-ORCID-SHARED` 1 |
| DETERMINISTIC_BIBLIOGRAPHIC | 14/0/0/0 | `D-M-SAME-WORK-SLOT-NAME` 14 |
| PROBABILISTIC | 0/0/0/0 | none |
| LLM_ADJUDICATED | 0/0/4/0 | `L-ROUTED` 4, `L-STUB-ABSTAIN` 4, `P-SIDE-CONFLICT-GUARD` 4 |
| (unassigned) | 0/0/0/0 | none |

| id_conflict | n | accepted | rejected | unresolved | conflict | DOI_DISJOINT | ID_DIFFERENT_EVIDENCE_SAME | ID_SAME_EVIDENCE_DIFFERENT |
|---|---|---|---|---|---|---|---|---|
| Y | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |
| N | 19 | 15 | 0 | 4 | 0 | 0 | 0 | 0 |
| UNSTATED | 0 | 0 | 0 | 0 | 0 | 0 | 0 | 0 |

R-G1 check: accepted pairs with id_conflict = Y: 0. id_conflict covers DOIs only; MENTION ORCID conflicts are not human-checked.

#### 4e / MENTION cluster level (J11)

| label \ decision | accepted | rejected | unresolved | conflict | total |
|---|---|---|---|---|---|
| SAME | 12 | 0 | 7 | 0 | 19 |
| DIFFERENT | 0 | 0 | 0 | 0 | 0 |
| UNCERTAIN | 0 | 0 | 0 | 0 | 0 |
| total | 12 | 0 | 7 | 0 | 19 |

| metric | value | num/den | Wilson 95% |
|---|---|---|---|
| precision | 100.00% | 12/12 | [75.75%, 100.00%] |
| recall | 63.16% | 12/19 | [41.04%, 80.85%] |
| F1 | 77.42% | 24/31 | |
| coverage | 63.16% | 12/19 | [41.04%, 80.85%] |
| unresolved rate | 36.84% | 7/19 | [19.15%, 58.96%] |
| conflict rate | 0.00% | 0/19 | [0.00%, 16.82%] |

UNCERTAIN rows are excluded from precision and recall (headline). Bounds, not headlines: UNCERTAIN as SAME gives P 100.00%, R 63.16%, F1 77.42%; UNCERTAIN as DIFFERENT gives P 100.00%, R 63.16%, F1 77.42%.

C-8 dormancy (RR §13): on a run bound to current J01 output C-8 fires on no component, so two DBLP homonyms joined in one component are not blocked by it; C-8 = 0 means the check could not fire, not that no DBLP homonym was present.

#### 4e / representative errors (EV §5)

Tracked entries carry ordinal, kind, matchPath, outcome, rulesFired and a rule-level diagnosis only (SD-8). An ordinal entry carries its kind, path, outcome and rule IDs. Anyone who holds the base candidate run can narrow an entry to the candidates that took the same rule path, and when that set is small, can learn the label class of that entry's pair (EV §5).

WORK: FP 0, FN 1 (rejected 0, conflict 1, unresolved 0), R-G1 0. Selection: all when at most 10, otherwise the first 10 by salted hash rank.

| ordinal | kind | path | outcome | rulesFired | diagnosis |
|---|---|---|---|---|---|
| 4e FN-W-01 | WORK | EXACT_ID | conflict | `X-W-DOI-SHARED-UNCORROBORATED` | conflict by `X-W-DOI-SHARED-UNCORROBORATED` on path EXACT_ID (conflict) |

MENTION: FP 0, FN 4 (rejected 0, conflict 0, unresolved 4), R-G1 0. Selection: all when at most 10, otherwise the first 10 by salted hash rank.

| ordinal | kind | path | outcome | rulesFired | diagnosis |
|---|---|---|---|---|---|
| 4e FN-M-01 | MENTION | LLM_ADJUDICATED | unresolved | `P-SIDE-CONFLICT-GUARD`, `L-ROUTED`, `L-STUB-ABSTAIN` | unresolved by `P-SIDE-CONFLICT-GUARD` on path LLM_ADJUDICATED (unresolved) |
| 4e FN-M-02 | MENTION | LLM_ADJUDICATED | unresolved | `P-SIDE-CONFLICT-GUARD`, `L-ROUTED`, `L-STUB-ABSTAIN` | unresolved by `P-SIDE-CONFLICT-GUARD` on path LLM_ADJUDICATED (unresolved) |
| 4e FN-M-03 | MENTION | LLM_ADJUDICATED | unresolved | `P-SIDE-CONFLICT-GUARD`, `L-ROUTED`, `L-STUB-ABSTAIN` | unresolved by `P-SIDE-CONFLICT-GUARD` on path LLM_ADJUDICATED (unresolved) |
| 4e FN-M-04 | MENTION | LLM_ADJUDICATED | unresolved | `P-SIDE-CONFLICT-GUARD`, `L-ROUTED`, `L-STUB-ABSTAIN` | unresolved by `P-SIDE-CONFLICT-GUARD` on path LLM_ADJUDICATED (unresolved) |

### Pooled (b2 + 4e)

Pooled counts mix sets drawn by different selection rules, so this is not a population estimate. The headline is the primary set.

#### pooled / WORK

| label \ decision | accepted | rejected | unresolved | conflict | total |
|---|---|---|---|---|---|
| SAME | 29 | 0 | 1 | 3 | 33 |
| DIFFERENT | 0 | 15 | 1 | 0 | 16 |
| UNCERTAIN | 0 | 0 | 0 | 0 | 0 |
| total | 29 | 15 | 2 | 3 | 49 |

| metric | value | num/den | Wilson 95% |
|---|---|---|---|
| precision | 100.00% | 29/29 | [88.30%, 100.00%] |
| recall | 87.88% | 29/33 | [72.67%, 95.18%] |
| F1 | 93.55% | 58/62 | |
| coverage | 89.80% | 44/49 | [78.24%, 95.56%] |
| unresolved rate | 4.08% | 2/49 | [1.13%, 13.71%] |
| conflict rate | 6.12% | 3/49 | [2.10%, 16.52%] |

UNCERTAIN rows are excluded from precision and recall (headline). Bounds, not headlines: UNCERTAIN as SAME gives P 100.00%, R 87.88%, F1 93.55%; UNCERTAIN as DIFFERENT gives P 100.00%, R 87.88%, F1 93.55%.

#### pooled / MENTION

| label \ decision | accepted | rejected | unresolved | conflict | total |
|---|---|---|---|---|---|
| SAME | 23 | 0 | 24 | 0 | 47 |
| DIFFERENT | 0 | 62 | 0 | 0 | 62 |
| UNCERTAIN | 11 | 6 | 24 | 1 | 42 |
| total | 34 | 68 | 48 | 1 | 151 |

| metric | value | num/den | Wilson 95% |
|---|---|---|---|
| precision | 100.00% | 23/23 | [85.69%, 100.00%] |
| recall | 48.94% | 23/47 | [35.28%, 62.76%] |
| F1 | 65.71% | 46/70 | |
| coverage | 67.55% | 102/151 | [59.73%, 74.50%] |
| unresolved rate | 31.79% | 48/151 | [24.89%, 39.59%] |
| conflict rate | 0.66% | 1/151 | [0.12%, 3.66%] |

UNCERTAIN rows are excluded from precision and recall (headline). Bounds, not headlines: UNCERTAIN as SAME gives P 100.00%, R 38.20%, F1 55.28%; UNCERTAIN as DIFFERENT gives P 67.65%, R 48.94%, F1 56.79%.

## Threshold sensitivity: POST-HOC sensitivity on evaluation labels; not used to select thresholds

No cell is the policy's performance; the headline is the frozen cell. Cells are recomputed from each decision's deciding rule and POINTS=<W>. INCOMPLETE marks cells where a pair's outcome needs the core scorer's guard status; those pairs are read as unresolved. The guard ablation and the G_S ablation (1, 15) are not computed: they need the core scoring function (record 664), which this tool revision does not call.

#### b2 / WORK: grid (T_L = 9)

| A | R | T_L | precision | recall | F1 | coverage | unresolved | conflict | indeterminate |
|---|---|---|---|---|---|---|---|---|---|
| 26 | -21 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 26 | -13 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 26 | -9 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 26 | -3 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 26 | -1 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 32 | -21 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 32 | -13 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 32 | -9 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 32 | -3 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 32 | -1 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 38 | -21 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 38 | -13 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 38 (frozen) | -9 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 38 | -3 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 38 | -1 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 43 | -21 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 43 | -13 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 43 | -9 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 43 | -3 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 43 | -1 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 51 | -21 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 51 | -13 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 51 | -9 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 51 | -3 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |
| 51 | -1 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 |

#### b2 / MENTION: grid (T_L = 9)

| A | R | T_L | precision | recall | F1 | coverage | unresolved | conflict | indeterminate |
|---|---|---|---|---|---|---|---|---|---|
| 26 | -21 | 9 | 100.00% | 28.57% | 44.44% | 62.88% | 36.36% | 0.76% | 16 (INCOMPLETE) |
| 26 | -13 | 9 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 16 (INCOMPLETE) |
| 26 | -9 | 9 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 16 (INCOMPLETE) |
| 26 | -3 | 9 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 16 (INCOMPLETE) |
| 26 | -1 | 9 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 16 (INCOMPLETE) |
| 32 | -21 | 9 | 100.00% | 28.57% | 44.44% | 62.88% | 36.36% | 0.76% | 12 (INCOMPLETE) |
| 32 | -13 | 9 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 12 (INCOMPLETE) |
| 32 | -9 | 9 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 12 (INCOMPLETE) |
| 32 | -3 | 9 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 12 (INCOMPLETE) |
| 32 | -1 | 9 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 12 (INCOMPLETE) |
| 38 | -21 | 9 | 100.00% | 28.57% | 44.44% | 62.88% | 36.36% | 0.76% | 0 |
| 38 | -13 | 9 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 0 |
| 38 (frozen) | -9 | 9 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 0 |
| 38 | -3 | 9 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 0 |
| 38 | -1 | 9 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 0 |
| 43 | -21 | 9 | 100.00% | 28.57% | 44.44% | 62.88% | 36.36% | 0.76% | 0 |
| 43 | -13 | 9 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 0 |
| 43 | -9 | 9 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 0 |
| 43 | -3 | 9 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 0 |
| 43 | -1 | 9 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 0 |
| 51 | -21 | 9 | 100.00% | 21.43% | 35.29% | 61.36% | 37.88% | 0.76% | 0 |
| 51 | -13 | 9 | 100.00% | 21.43% | 35.29% | 64.39% | 34.85% | 0.76% | 0 |
| 51 | -9 | 9 | 100.00% | 21.43% | 35.29% | 64.39% | 34.85% | 0.76% | 0 |
| 51 | -3 | 9 | 100.00% | 21.43% | 35.29% | 64.39% | 34.85% | 0.76% | 0 |
| 51 | -1 | 9 | 100.00% | 21.43% | 35.29% | 64.39% | 34.85% | 0.76% | 0 |

#### b2 / WORK: T_L sweep (A = 38, R = -9)

| A | R | T_L | precision | recall | F1 | coverage | unresolved | conflict | indeterminate | tier-1 conflicts | tier-1 rejections |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 38 | -9 | 0 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 | 2 | 13 |
| 38 | -9 | 5 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 | 2 | 13 |
| 38 (frozen) | -9 | 9 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 | 2 | 13 |
| 38 | -9 | 15 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 | 2 | 13 |
| 38 | -9 | 20 | 100.00% | 89.29% | 94.34% | 90.91% | 4.55% | 4.55% | 0 | 2 | 13 |

#### b2 / MENTION: T_L sweep (A = 38, R = -9)

| A | R | T_L | precision | recall | F1 | coverage | unresolved | conflict | indeterminate | tier-1 conflicts | tier-1 rejections |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 38 | -9 | 0 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 0 | 1 | 10 |
| 38 | -9 | 5 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 0 | 1 | 10 |
| 38 (frozen) | -9 | 9 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 0 | 1 | 10 |
| 38 | -9 | 15 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 0 | 1 | 10 |
| 38 | -9 | 20 | 100.00% | 28.57% | 44.44% | 65.91% | 33.33% | 0.76% | 0 | 1 | 10 |

#### 4e / WORK: grid (T_L = 9)

| A | R | T_L | precision | recall | F1 | coverage | unresolved | conflict | indeterminate |
|---|---|---|---|---|---|---|---|---|---|
| 26 | -21 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 26 | -13 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 26 | -9 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 26 | -3 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 26 | -1 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 32 | -21 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 32 | -13 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 32 | -9 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 32 | -3 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 32 | -1 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 38 | -21 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 38 | -13 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 38 (frozen) | -9 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 38 | -3 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 38 | -1 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 43 | -21 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 43 | -13 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 43 | -9 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 43 | -3 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 43 | -1 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 51 | -21 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 51 | -13 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 51 | -9 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 51 | -3 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |
| 51 | -1 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 |

#### 4e / MENTION: grid (T_L = 9)

| A | R | T_L | precision | recall | F1 | coverage | unresolved | conflict | indeterminate |
|---|---|---|---|---|---|---|---|---|---|
| 26 | -21 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 26 | -13 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 26 | -9 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 26 | -3 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 26 | -1 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 32 | -21 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 32 | -13 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 32 | -9 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 32 | -3 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 32 | -1 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 38 | -21 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 38 | -13 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 38 (frozen) | -9 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 38 | -3 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 38 | -1 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 43 | -21 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 43 | -13 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 43 | -9 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 43 | -3 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 43 | -1 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 51 | -21 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 51 | -13 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 51 | -9 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 51 | -3 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |
| 51 | -1 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 |

#### 4e / WORK: T_L sweep (A = 38, R = -9)

| A | R | T_L | precision | recall | F1 | coverage | unresolved | conflict | indeterminate | tier-1 conflicts | tier-1 rejections |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 38 | -9 | 0 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 | 1 | 0 |
| 38 | -9 | 5 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 | 1 | 0 |
| 38 (frozen) | -9 | 9 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 | 1 | 0 |
| 38 | -9 | 15 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 | 1 | 0 |
| 38 | -9 | 20 | 100.00% | 80.00% | 88.89% | 80.00% | 0.00% | 20.00% | 0 | 1 | 0 |

#### 4e / MENTION: T_L sweep (A = 38, R = -9)

| A | R | T_L | precision | recall | F1 | coverage | unresolved | conflict | indeterminate | tier-1 conflicts | tier-1 rejections |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 38 | -9 | 0 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 | 0 | 0 |
| 38 | -9 | 5 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 | 0 | 0 |
| 38 (frozen) | -9 | 9 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 | 0 | 0 |
| 38 | -9 | 15 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 | 0 | 0 |
| 38 | -9 | 20 | 100.00% | 78.95% | 88.24% | 78.95% | 21.05% | 0.00% | 0 | 0 | 0 |

## Limits

- Scores are not calibrated probabilities; every weight and threshold is a-priori (match-scoring-v1 §10).
- Recall is measured only among blocked candidates; blocking recall cannot be estimated.
- The LLM path is the offline stub: it always abstains, with zero real adjudication coverage.
- b2 estimates cover the 2,020 eligible pairs of base run B (WORK 136, MENTION 1,884) after the record-level held-out exclusions; they are not estimates over all candidate pairs (EV §4.6).
- Researcher-level precision over all minted researchers and blocking recall are not measured (EV §4.3 item 3).
- Decision time is the decision run's startedAt and endedAt from run-outcome.json (EV §2).
- Residual (review 605 finding 9): this tool runs no Git. It does not verify that the freeze manifest's code.commit is HEAD, that the modules/core, modules/hadoop and modules/entity-resolution trees are clean, or that the freeze manifest is committed; it checks the hashes of the pinned files in the working tree only. The orchestrator verifies those three facts at E2, before running evaluate.

## Tuning proposals

None. This report proposes no change. Any change to a weight, threshold, rule, guard, feature use, prompt or model is a tuning change under a new label, with its own reason and an ER consult review, and a result on these pairs after it is not held-out (EV §9).
