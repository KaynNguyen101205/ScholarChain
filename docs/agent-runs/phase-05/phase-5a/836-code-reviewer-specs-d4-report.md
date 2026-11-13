# Record 836: code-reviewer 5A-REVIEW-805-E (order 835): REQUEST_CHANGES on D4 (acceptance blocker F1), ready for core implementation

Stored by the orchestrator. The report is condensed here, with its findings kept verbatim in substance. The reviewer had no shell, opened no forbidden path, and copied no identifier. It read the owner's D3 copies in `/tmp/er831/` to compare against D4.

## Review 830: every finding resolved

- **N1** is resolved. The restriction (EI-PC-11) is consistent across §0–§13 and CF3 §10. The `doi` observations are a subset of v1's from the same records, so "DX gains nothing" and "no new S or K conflict on `doi`" hold. Routing location DOIs is sound and needs no human decision.
- **N2, N3 and I-A to I-C** are resolved.
- **New vectors.** The reviewer recomputed by hand and confirmed: EI R19–R25, G38, G39 and FP7, and CF3 RE1–RE6, T15, T16 and M7.
- **Counts.** EI has 123 vectors (A 37, R 25, S 15, G 39, FP 7). CF3 has 42 (T 16, Q 6, C 7, M 7, RE 6).
- **Code checks.** PC-45 matches J01's key rule plus the `...` exclusion. PC-46 uses the snapshot that `mc1` reads.

## Findings

| ID | Severity | Finding | Fix | When |
|---|---|---|---|---|
| F1 | MEDIUM | JOBS.md line 920 and `IdentifierObservations.scala:280–289` enforce J03's R3 cross-check: `work.doi = Some(d)` requires the DOI keys to be exactly `{d}`, else `DBLP_DOI_INCONSISTENT` FAILS the run. EI-v2 keeps J01 unchanged, so a DBLP work whose only DOI link is an arXiv or Zenodo DOI (vectors R1, R3, R8, R12) has `doi = Some(routed d)` but v2 DOI keys `{}`. A v2 J03 that keeps v1's check would fail the whole run. | §8 item 4 states the v2 check: a routed prefix requires keys `{}`, any other DOI requires exactly `{d}`, and two or more keys imply `doi = None`. Add a J03-level vector. | Before acceptance and before any v2 J03 work. Not before the core code. |
| L1 | LOW | The D2 core API takes raw element strings and has no JSON member handling. RE5's `null` and numeric DOI members and the "not an object" rule therefore cannot be core tests as written. | Name where the member-level selector lives: a core selector over parsed members, or the future `crossref-slice-v2`. Optionally add a vector for a member that is not an object. | Next revision |
| I1 | INFO | CF3 line 57 says J01 rejects `...`. It does not: `Text.isToken("...")` is true. The `...` exclusion is an addition to J01's rule. | Wording only | Next revision |
| I2 | INFO | EI §4 line 175, "origin namespace `doi`", also covers routed location values. | Define it when the observation-v2 schema is written. | At adoption |
| I3 | INFO | PC-46 needs no new snapshot input. `SideExtrasV3.source.snapshot` already exists and is bound to the side. | — | — |

## Implementation readiness (shared `modules/core`, both `core` and `core212`, additive and unwired)

- **(a) The PC-46 delta to the CF3 draft code is ready.** No semantic choice is left: the co-citation entries become NOT_APPLICABLE on a cross-snapshot comparable pair, checked before any presence rule. The invariant test is replaced. T15, T16, M7 and RE1–RE4 are added, plus RE5 and RE6 as far as the L1 location allows.
- **(b) The EI-v2 normalizers, the K1 rule and the router are ready.** No semantic choice is left. Vectors A1–A37, R1–R25, S1–S15, G1–G39 and FP1–FP7 serve as the tests.

## Dispositions

- **entity-resolution-engineer:** D5 for F1, L1, I1 and I2 (order 837). L1 is settled as follows: the core takes the selected DOI strings, and the member-level selector belongs to the future `crossref-slice-v2`. RE5's member rows are slice-level vectors. Then a re-review.
- **domain-engineer:** (a) and (b) against D4, in new files only (order 838), followed by an ER consult review and then code-reviewer.
