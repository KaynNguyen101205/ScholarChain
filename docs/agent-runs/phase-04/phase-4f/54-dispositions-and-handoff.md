# Phase 4F: dispositions and handoff (orchestrator)

## STATE
PHASE 4F REVIEW PACKAGE STATE
Base HEAD: 0bd448ce672f10fbc9d10fda92fd6f8ec089eac8 (branch main). Nothing of 4F is staged, committed or pushed.
HUMAN ACCEPTANCE OF 4F: NONE. Authorization: phase-4f/00 (steps 0-1b), 15 (step 2), 28 (steps 2c-6), and the
evidence-class decision recorded in 39. Implementation authorization is not human acceptance of the completed slice.
Scope: DBLP record-type coverage on raw evidence (G1, N1): seven accepted DBLP types (H2), dblp-slice-v2 with an
observed-label prescan in the identifier and candidate drivers, a journal venue ID (core, both variants), the J01
evidence class REAL_RAW_EXTRACT, F7/F8, the raw-shape evidence pass and tracked raw subset (steps 0-1b), k=2000 runs.
Final review: APPROVE (53). Final integrated check: gates/s6-2 (exit 0). Phase 4 is not complete; G1 is not closed
(rel, multiline_title open; the rest closed only for the 40-record committed-test evidence).
## END STATE

**Authority:** the human orders `00`, `15` and `28`, and the evidence-class decision in `39`. The frozen design is `22`, amended by `24`, then `26`, with `27`. The final reviews are `50` (REQUEST_CHANGES) and `53` (APPROVE).

## What 4F delivered

| Step | Owner | Result | Records |
|---|---|---|---|
| 0, 1a, 1b | orchestrator, dataset-engineer | The raw-shape pass over the held dump, the tracked 40-record raw subset with its declarations, comparator v2 | `00`-`14` |
| 2 | consults, orchestrator | The frozen design, APPROVE after 3 rounds | `15`-`27` |
| 2c, T2 | domain-engineer, test-engineer | `StableIds.venueIdFromJournalName` in both variants, with an independent contract vector. APPROVE | `29`-`34`, `37`, `38` |
| T1 | test-engineer | Independent DBLP expected values, hash-recorded before step 3 | `31`, `35` |
| 3, 3-R1 | hadoop-engineer | The H2 types, the label prescan, F7, F8, REAL_RAW_EXTRACT | `36`, `39`, `40`, `42` |
| 4 | test-engineer | Adversarial validation, DblpTypeCoverage and LabelPrescan specs, the demo expectation regenerated | `41`, `47` |
| 5 | orchestrator, dataset-engineer | Re-cuts, calibration, k=2000 runs, P3 and demo preservation, the G1 assessment | `43`-`47` |
| 6 | code-reviewer, hadoop-engineer | Final review, a repair (R-6a, R-6b, R-6c), final check 2, APPROVE | `48`-`53` |

## Final checks (observed)

**`gates/s6-2`:**
- `sbt check` exit 0: contractTests 709, core 1461, core212 1461, hadoop 1243, sparkAnalytics 5, all Passed.
- Dataset suite: 1069 tests OK.
- `validate_manifest.py` exit 3: **structural PASS, readiness BLOCKED (unchanged), not a readiness pass.** The readiness section is byte-equal to the baseline.
- Bracket identical, snapshot `4ac1b8f3…e666`.

**Preservation on the final tree:**
- P3: `p3-compare-4`, 0 problems. real and identifier are label-only, openalex byte-identical, and fixture passes the fixture rule.
- Demo: `demo-compare-3`, 0 problems.

**k=2000 on the final tree:**
- 51 of 51 PASS.
- Outputs identical to the first runs.
- R=1 equals R=2.
- The count check against `18` is exact.

## Decisions taken in 4F (human, or orchestrator under the human's authority)

- **H2 (human, `15`):** `data` stays rejected as UNSUPPORTED_RECORD_TYPE, and the seven types are accepted.
- **Behaviour changes accepted (human, `28`):**
  - zero-work DBLP upstreams are refused as UPSTREAM_SET_INVALID;
  - malformed bound mentions lines stop upstream acceptance;
  - the J03 and J05 refusal and output behaviours are asymmetric.
- **REAL_RAW_EXTRACT (human, `39`):**
  - J01-only;
  - the downstream sets are unchanged;
  - raw-extract runs are **not validated as downstream inputs** in 4F.
- **k = 2000 (frozen rule, `45`):** the k=1000 peak, 35.24 MiB, fell outside the 25% band around 56.8 MiB. No bound was raised, and k did not go below 2000.
- **Orchestrator rulings:**
  - OQ-T1-1 and OQ-T1-2 (`35`);
  - R-3a, R-3b, R-3c (`39`);
  - the `LocalPipelineRunner` addition (`44`);
  - R-6a, R-6b (`50`) and R-6c (`52`);
  - comparator corrections 1-3 (`46`).

## The delta

- **86 paths** outside `docs/agent-runs`: `raw-4f-delta-paths.txt` (`86b7dc2f…25e1`).
- **Hashes:** `raw-4f-delta.sha256` (`8f67cf8a34df68df438e40dd35f540bf2b424ab133103e9532d5fcbdf0767d43`).
- **By area:** datasets 25, modules/core 8, tests/contracts 3, modules/hadoop 31, tests/adversarial 19.
- **Tracked changes:** 52 files, plus 34 untracked new files.
- The orchestrator's tools and evidence are in `docs/agent-runs/phase-04/phase-4f/`, which is untracked.

## Remaining limitations and open items

**G1:**
- `rel` and `multiline_title` are **open**.
- The other shapes are closed only for the 40-record committed-test evidence. That evidence is first-in-stream-order and not representative.
- `editor`, `crossref`, `ee type` and `cdate` are counted, not mapped. `cdate` rests on 1 record.

**Phase 4 stays open:**
- the integrated run of at least 100,000 DBLP works;
- the EMR smoke script;
- the final Phase 4 review.

**Readiness:** every source stays BLOCKED. The stale route-prerequisite text ("dump has not been parsed or sampled") is unchanged, as ordered. Correcting it needs a separate human-approved dataset order.

**REAL_RAW_EXTRACT runs** cannot feed J03 or J05 in 4F. Widening that needs a later decision.

**Unmeasured or carried risks:**
- version-related pair duplication in `data` (potential, unmeasured);
- dblpnote placeholder articles become accepted zero-author works;
- a journal on a non-article type is counted, not mapped;
- the booktitle namespace is shared across inproceedings, incollection and proceedings;
- core212 coverage of the journal ID rests on the shared-source spec;
- runtime is measured only locally;
- Q11, the multibyte excerpt cut, is not exercised;
- refusal detail texts are not asserted for the framing and raw-extract refusals;
- A-3's candidate mixed-label refusal is tested only at module level;
- the `evidenceProblem` unknown and absent branches have no test (`53` INFO 2);
- OQ-T1-2's value 18 is post-hoc, not independent;
- G2, G-4E-1, RR-4E-1, R1, R3, L3, the BK wording LOW, the `.gitignore` `__pycache__` LOW, and the whole-run Unicode LOW for the 4E expectation files.

**Process issue for factory-engineer, carried separately:** the consult orders' "scratchpad" instruction conflicts with the guard, which blocks subagent writes outside the project (`18`). In 4F, temporary files were kept under project `target/` directories.

**Untracked derived data (ignored):** the re-cuts at k = 500, 1000, 2000 and 3000 under `datasets/cache/derived/…/recut/`, and the step 1b extract. Nothing was deleted.

## Human gates

The next steps are the human's:
- acceptance of 4F;
- the commit allowlist and inventory;
- staging, commit and push;
- any cleanup.

Nothing was staged, committed, pushed or cleaned up.
