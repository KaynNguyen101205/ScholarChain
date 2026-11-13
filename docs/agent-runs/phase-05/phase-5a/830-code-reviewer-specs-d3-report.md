# Record 830: code-reviewer 5A-REVIEW-805-D (order 829): REQUEST_CHANGES (DRAFT specs D3)

This report was stored by the orchestrator and is condensed here. The findings are given verbatim in substance. The reviewer had no shell, opened no forbidden path and copied no identifier.

## Status of review 824 and the vectors

- F1, F2, F3, I1, I2 and I3 are RESOLVED. F4 is mostly resolved; the one gap left is N3.
- The reviewer recomputed every new vector and all of them match: FP1–FP6, R14–R18, A36, A37 and G34–G37.
- The vector count of 113 is confirmed (A 37, R 18, S 15, G 37, FP 6).
- The maximum normalized lengths also recompute correctly.

**Orchestrator check (requested by the reviewer).** The orchestrator ran the owner's reversal scripts itself (`/tmp/er825/rev_cf3.py` and `rev_ei.py`) on the D3 bytes:
- CF3 D3 reverses to exactly the D2 hash `ad665a3a…4a53`.
- EI-v2 D3 reverses to exactly the D2 hash `381812b4…dfb6`.
- The CF3 reversal touches only the header, §2.3, §10/§11 and the change log, so CF3 §9 is byte-identical to D2.

## Findings

| ID | Severity | Finding | Fix |
|---|---|---|---|
| N1 | MEDIUM | **The widening of `doi` under v2 is never disclosed.** It predates D3. EI-v2 §4 step 1 applies to every link-context value, including OpenAlex `locations[k].landing_page_url`/`pdf_url`, so step 1c creates `(doi, d)` observations from sources that no v1 run reads. Yet §3.1, §4 "Effect on DX", §6, §7.1 and CF3 §10 describe only an exclusion. On synthetic inputs this produces a new S conflict when a location DOI differs from the work's `doi`, a new `DX` value when the work has no `doi`, and a new K conflict when two works share a location DOI. No vector covers a DOI landing page in a location, and no residual risk mentions it. | The owner either keeps step 1c for locations and discloses it everywhere, with vectors, a risk entry and a recorded human decision next to OQ-EI-2, or restricts step 1c to DBLP links and the dedicated DOI fields, so that a location DOI is counted but not observed (stating what happens to routed location DOIs). |
| N2 | LOW | §2.3 does not define what the `repository-url` normalizer returns for a Zenodo DOI given as a `doi.org` URL or bare. The router can never reach this input, but the public normalizer and its tests would rest on the implementer's choice. | State the outcome (a refusal, by analogy with A33) and add a vector. |
| N3 | LOW | CF3 §11 item 6 claims to list "every" dispatch point but omits `CandidateSide.validate`'s pair branch (MatchCandidates.scala lines 2417–2433, `if (isV1Pair) … else v2 rules`). Once wired, a v3 MENTION side with VN would be refused or validated under v2 rules. Order 826 is not affected, because an unwired label fails earlier. | Name the branch as a dispatch point that needs a v3 branch. |
| I-A | INFO | R15 cannot occur in a real record: a Crossref `DOI` that is not a DOI is refused at J02 with `INVALID_ANCHOR`. | Add a unit-test-only note, as for G28. |
| I-B | INFO | FP6 covers only the arXiv prefix. | Add a Zenodo FP vector, and note under OQ-EI-2 that a "keep both" answer removes the Zenodo half of the K1 addition and changes R4 and R5. |
| I-C | INFO | CF3 §10 line 413 still says "This file, D2, …". | Update the stale wording. |

## The owner-flagged new semantics

All four are sound: FP6, case-insensitive reserved segments, case-sensitive path literals, and the shared-slice naming rule. The last three only refuse, which is abstention, so none of the four is a new human decision. The one dependency is the Zenodo half of FP6, which follows OQ-EI-2.

## Implementation readiness

The `arxiv` and `semantic-scholar-*` normalizers, the K1 rule and the A, S and FP vectors are precise enough now. The router and the `repository-url` normalizer should wait for D4, which resolves N1 and N2.

## Dispositions

- **entity-resolution-engineer:** D4 for N1–N3 and I-A–I-C (order 831), then re-review.
- **domain-engineer:** EI-v2 code waits for D4. Order 826 (CF3 D2, unwired) is unaffected.
