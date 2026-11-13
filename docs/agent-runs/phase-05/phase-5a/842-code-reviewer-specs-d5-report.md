# Record 842: code-reviewer 5A-REVIEW-805-F (order 841): APPROVE (both DRAFT specs at D5)

The orchestrator stored this report and condensed it here. The reviewer had no shell, opened no forbidden path and copied no identifier. The D5 hashes come from the orchestrator's check in record 840:

| Spec | D5 SHA-256 |
|---|---|
| EI-v2 | `25651139…` |
| CF3 | `533b52d9…` |

## Resolution of review 836

- **F1 resolved.** The checks were made against `IdentifierObservations.scala:274–289` and `ExactIdentifiers` (`workFieldPaths`, `isEligible`, `fromWorkField`).
  - DS(w) is exactly v1's DOI key set.
  - The v2 rule fails exactly the records that v1 fails.
  - The reviewer recomputed all 12 rows XC1–XC12 by hand. All are correct, including the rows where a key-only check would wrongly pass (XC8–XC10).
- **L1 resolved.** The split is the same in all five places. The §9.6 level table is correct for RE5, RE6 and RE7.
- **I1 resolved.** J01 does accept `...`, and the wording now calls the exclusion an addition.
- **I2 resolved.**
- **Counts confirmed.**
  - EI: 123 core vectors plus XC1–XC12, 135 in total.
  - CF3: 43 vectors.
- **No-change claims.**
  - Rows from the D3 era: compared and identical.
  - Rows added in D4: recomputed against D5 and correct.
  - No definition changed.
  - Order 838 is unaffected.

## Findings (none blocking)

| ID | Severity | Finding | Owner |
|---|---|---|---|
| N1 | INFO | v1 runs R3 before the per-record observation bound (`IdentifierObservations.scala:284` comes before `:290`). The claim that v2 fails exactly the same records holds only if v2 J03 keeps that order. | hadoop-engineer, at v2 J03 adoption |
| N2 | INFO | XC12's wording hedge ("whether or not J01 writes such a record"). Wording only. | entity-resolution-engineer, optional |
| N3 | INFO | The routed observation's "origin path" is listed in §4 but not in §8 item 2. | domain-engineer, at observation-v2 |

## Readiness for human acceptance (acceptance is the human's)

- **exact-identifier-v2 D5** is internally consistent and ready to put to the human, with two caveats:
  - The verification tasks OQ-EI-3 (entity-resolution-engineer: the repository hosts' reserved-segment lists) and OQ-EI-4 (dataset-engineer: OpenAlex `primary_location` and `best_oa_location` always appear in `locations`) are not done. If either changes a rule, a DRAFT revision is needed before acceptance.
  - Human decisions still open:
    - OQ-EI-1: is a preprint and its published version one WORK?
    - OQ-EI-2: should Zenodo DOIs be routed, or kept as well? "Keep both" needs a D6.
    - OQ-EI-5: should the annex be merged into CF3?
- **candidate-features-v3 D5** is internally consistent and ready to put to the human, with three caveats:
  - OQ-EI-5 must be decided first.
  - It inherits PC-11 from v2, which still awaits human confirmation.
  - Adoption, though not acceptance, needs `blocking-key-v3`.
- **Suggested order for the human:** OQ-EI-5, then EI, then CF3.

## Orchestrator note on scope

Order 805 closes the local gaps. It does not accept policy. OQ-EI-3 needs the hosts' public documentation. OQ-EI-4 concerns `locations`, a field that the validator forbids in acquired data. Both stay as pre-acceptance verification items for the human's acceptance step, and nothing was fetched or acquired under order 805.
