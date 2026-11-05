# 4H planning: review 02 APPROVE, closure of its findings, and the final package (orchestrator)

**Review:** code-reviewer 4H-PLAN-REVIEW-2, verdict **APPROVE**: 0 MEDIUM, 2 LOW, 2 INFO. Review 01 (REQUEST_CHANGES) was resolved by `06`.

**The reviewer verified:**
- **A-1:** no other identifier-path check depends on the DBLP evidence set, and nothing leaks to the candidate run. The candidate opens DBLP through the unchanged `openUpstream`. A raw-derived or Crossref-bound identifier run fails the candidate binding (UPSTREAM_SET_INCONSISTENT) before any write.
- **A-2:** feasible, because in-test raw J01/J07/J08 and Crossref J02 runs already exist.
- **A-3:** complete, with every hash matching a recorded inventory.
- **A-4 and A-5:** the B partition is disjoint and exhaustive.
- **A-6 to A-10:** resolved.

**This record is `07` as named in `06` A-3.** It is an allowed input of the H2 generator and holds no planning-observation count.

## Closure of the review 02 findings (they amend `06`)

**F1 (LOW): labels and RunIds are fixed for the spec, the H6 runs and the expected file.**

Every 4H run, in the spec temporary roots and in H6, uses exactly these labels (H-4):

| Run | Snapshot label |
|---|---|
| S2 J01 | `2026-10-03` |
| S1 J01 | `2026-10-03-raw-s1` |
| Crossref J02 | `crossref-doi-cohort-2026-11-04` |
| IR-S2 | `2026-10-03__crossref-doi-cohort-2026-11-04` |
| IR-S1 | `2026-10-03-raw-s1__crossref-doi-cohort-2026-11-04` |

- The expected file is generated for these labels only. A label difference is a test failure, **never** a reason to regenerate.
- **RunIds:**
  - The expected file holds the placeholders `<DBLP_RUN>`, `<SOURCE_RUN>` and `<ID_RUN>`. The comparison replaces each run's own RunId with its placeholder, as in `expected_identifier_demo.py:15-17`, `:32-33` and OQ-C2-3.
  - IDs that are functions of the RunId are not compared raw. They are compared after placeholder substitution, by the same rule as 4D and 4G.
  - The H6 RunIds are `run-4a…` and valid hex.

**F2 (LOW): `07` is defined.** It is this record, and A-3's allowed-input list is exactly as amended here:
- the `04` record without the §4 planning-observation table;
- `06`;
- `07`;
- the H2 work order once it is written and hashed.

No other next-slice-4h file is admitted.

**F3 (INFO): visibility completes A-10.** These structural figures stay visible to the H2 author through `04`:124-129, `06` A-5 and `phase-4g/38` §3:
- |B| = 29;
- J5 = 0 as an input property;
- 1 work with no Crossref group;
- J1 = 28 of 28.

All four hold by construction from the cohort definition. They are recorded as visible. The per-field class counts are not visible to the H2 author.

**F4 (INFO): Q membership.**
- A B work is in Q when its J03 `doi` `normalizedValue` equals, by exact code-point string equality, a provenance `doi` value. Each provenance value must already equal its own normalized form under the DOI normalization rule of `phase-4d/08`.
- A provenance value that is not normalized **fails closed**. It is never silently normalized.
- This rule goes into the ER policy text at H1.

## The final planning package

| File | Content |
|---|---|
| `00-order.txt` | the human order, verbatim |
| `01-baseline-and-trace.md` | the checkpoint, inputs, the one-work trace and the refusal sites. R4 is corrected by `06` A-1, and the DOI case by C-ER |
| `02-consult-orders.md` | the C-H, C-ER and C-T orders |
| `03-consults-and-reconciliation.md` | the consult results and reconciliation |
| `04-plan.md` | the plan: join change, field rule, J1-J5, expectations, separation, preservation, report, decisions |
| `05-proposed-work-order.md` | stages H0 to H7, with owners and gates |
| `06-addendum-1.md` | the resolution of review 01 (A-1 to A-10) |
| `07` (this record) | review 02 APPROVE and the closure of F1 to F4 |

**Authority order:** where records differ, `07` wins over `06`, which wins over `04` and `05`, which win over `01` to `03`.

## Human decisions requested (from `04` §9, as amended)

- **H-0:** supply the Course HQ clarification text, or confirm that `phase-4g/37` and `38` §3.3 stand for it.
- **H-1:** keep `exact-identifier-v1` and `identifier-run-completion-v1`.
- **H-2:** REAL_RAW_EXTRACT J01 runs are accepted as DBLP upstreams **for identifier runs only**, through the A-1 path. Otherwise IR-S2 alone covers 4 works.
- **H-3:** a raw-derived identifier run keeps the derived class REAL_SAMPLE_DERIVED, with the DBLP upstream class recorded.
- **H-4:** the labels in F1.
- **H-5:** measurement placement C, the test-classpath report inside `sbt check` (A-2).
- **H-6:** ratify the field rule, written by entity-resolution-engineer at H1, with (a) to (f) of `04` §9 and Q membership (F4).
- **H-7:** expected files, reports and gate copies hold IDs, classes, non-text scalars and hashes only. Run trees stay out of Git (A-6).
- **H-8:** authorize implementation stages H0 to H7 (`05` as amended), each offline. Staging, commit and push need a separate decision.
