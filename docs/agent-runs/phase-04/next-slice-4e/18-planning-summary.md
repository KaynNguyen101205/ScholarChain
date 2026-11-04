# 4E planning summary (orchestrator)

This package is planning only. The order is in `00`. Nothing was implemented, run, staged, committed or pushed, and no test or job was run. The only files written are the untracked files in this directory.

## How to read the package

| Record | Content |
|---|---|
| `01` | The requirements, quoted by line from the assignment at `a139f4a`. The tutorial at `4372cf0` has no blocking requirement. Also the current state of C1, C7, D1 and D4 |
| `02`, `08` | The consultation and re-consultation orders |
| `03`, `04`, `05`; `09`, `10`, `11` | The owners' reports, verbatim: entity-resolution-engineer, domain-engineer, hadoop-engineer |
| `06`, `07` | The first draft, and its review (REQUEST_CHANGES, 19 findings) |
| **`12` with `14`** | **The proposed design.** `12` is revision 1. `14` is addendum 1, in three parts, and wins where the two differ. `12` §8 and `14` give the dispositions |
| `13`, `16`, `17` | The re-review (REQUEST_CHANGES, 8 findings), delta check 1 (REQUEST_CHANGES, 7 findings) and delta check 2 (**APPROVE**). The two LOW findings of `17` are folded into `14` as A-17 and A-18 |
| **`15`** | **The ready-to-issue implementation work order.** It is not authorized |

Every review finding is resolved in `12` or `14`.

The phrase "external review" appears in this directory only in three kinds of place:
- the human's own constraint in `00`;
- the reviewers' compliance statements that no such content exists;
- this paragraph.

## Recommended scope

**In scope:**
- **Core contracts:**
  - `candidate-block-v1`
  - `candidate-coverage-v1`
  - `match-candidate-v1`
  - `candidate-block-link-v1`
  - `candidate-overflow-v1`
  - the internal codec `candidate-side-v1`
  - the IDs `cbk1` and `mc1`
- **Pure functions** `blocking-key-v1` and `candidate-features-v1`. They are integer-valued and complete, and every value carries an explicit status.
- **The ER policy documents.**
- **One new configuration field.**
- **A seven-job candidate run** on committed DBLP, OpenAlex and identifier runs. It is cross-source only, uses level-by-level hot-block re-keying, and has an explicit outcome for every limit.
- **Validation:** independent expected values, adversarial and determinism tests, P1 to P3 preservation, and two bounded demonstration runs on the tracked samples. These runs show logic only, not scale or quality.

**Outside the scope:**
- decisions, scores, thresholds, ranking, clusters, researchers and edges (Phases 5 and 6);
- any change to `match-decision-v1`;
- Phase 5 use of these records;
- J09;
- the venue and affiliation keys, which remain partial requirement gap G-4E-1;
- citation, arXiv/S2 and homonym features;
- Crossref and ORCID;
- EMR, S3, AWS and Terraform;
- Phase 4 completion. G1 and G2 stay open.

## Decisions for the human

| ID | Recommendation | Alternative |
|---|---|---|
| D1 | Option A. The code is in `modules/core` (domain-engineer). ER owns the policy, under `modules/entity-resolution/policy/**`. hadoop-engineer owns the jobs and bounds. Needs one `docs/agents.md` path refinement | A new module, `modules/match-policy` |
| D4 | Option A. `Component.Hadoop` reads exactly three `matching.blocking*` fields, one of them new, all required with no default | The bounds as required run parameters, with Phase 5 checking that they agree |
| P1 | Cross-source pairs only | Also emit within-source pairs |
| P2 | Over the cap: an overflow record, and every pair of that mention is withheld. No top-k, and the run still succeeds | Fail closed, or report only |
| P3 | J04 agreement never excludes a record | Exclude agreement members |
| P4 | Refuse an identifier run with `rejectedRecords` > 0 | Read J03 rejects, and bring back an `INDETERMINATE` status |

The exact decision texts are in `12` §2. `14` A-8 corrects the wording on source breaks.

## Blockers

There is one procedural blocker. D1 needs a constitutional path refinement:
1. factory-engineer prepares it;
2. the human ratifies it;
3. the session restarts.

No implementation step may start before that. There is no technical blocker.
