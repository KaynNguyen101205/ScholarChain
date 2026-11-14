# Record 881: routing of threat residuals R1–R4 (human order record 876 item 5)

The residuals come from the R-X3 threat tests (record 833), which pin each of them as current behaviour. The tests passed in the final gate (record 854) and were approved in code review 850 Part B.

## R1–R3: documented limitations of the frozen run

These three are carried as limitations of the evaluated configuration: freeze `2ccedbb5`, `match-scoring-v1`, `candidate-features-v1`, `blocking-key-v1`. Nothing in the frozen run or in the published report changes.

| ID | Limitation | Follow-up owner |
|---|---|---|
| R1 | A cross-source poisoned record that copies both the DOI and the bibliography is ACCEPTED as `X-W-DOI-SHARED` (EXACT_ID), because no J04 conflict spans two sources. | entity-resolution-engineer |
| R2 | Mention pairs inside a conflicted or poisoned work pair are ACCEPTED pairwise by `D-M-SAME-WORK-SLOT-NAME`, because mention features do not see work-level conflicts (match-scoring-v1 §10 item 6). | entity-resolution-engineer |
| R3 | Denial of service: one same-snapshot DOI duplicate makes every work pair of the legitimate record CONFLICT. | entity-resolution-engineer |

entity-resolution-engineer gives its proposed follow-up in its order-879 report. That follow-up is for a successor label only; no policy changes under order 876.

## R4: hand-off to Phase 6

`GraphEdge` does not tie its evidence to its endpoints or its window. Shape checks accept three things:

- evidence IDs that are nonexistent or unrelated;
- an all-zero `sev1` digest;
- a window mismatch.

The control is an evidence-existence check. It belongs in the graph export (producer side: hadoop-engineer, `LocalGraphExportRunner`/J-export) or in the Spark consumer (spark-engineer, `GraphExportReader`). The Phase 6 hand-off should carry this as an open requirement:

- A produced or consumed edge's evidence IDs must resolve to evidence records in the same bound run.
- Those records must name the edge's endpoints and window.

Test inputs are the R4 fixtures in `tests/adversarial/hadoop/.../ThreatFabricationAdversarialSpec.scala` (test 15).

The orchestrator does not edit Phase 6 code. The Phase 6 worktree (`~/ScholarChain-phase06`, its own session) picks this up from this record.
