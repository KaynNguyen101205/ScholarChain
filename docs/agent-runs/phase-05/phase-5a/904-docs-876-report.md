# Record 904: documentation-engineer 5A-DOC-876 (order 903), COMPLETE: order-876 decisions and publication provenance documented

Stored by the orchestrator, which checked the three hashes, the published report and the attribution sentence. No sbt run and no commit took place.

| File | SHA-256 after | Lines |
|---|---|---|
| `docs/phase-05-entity-resolution-D07.md` | `e1524564ee439146a3daca2d2d23bf48bf213d4cb708316348cb24b2abdd4de7` | 680 |
| `reports/final-report.md` | `24d120392cf1801a5715e4869e12c5c00a1307759e4007f89a468da7987288b9` | 201 |
| `docs/phase-05-threat-model.md` | `a74a209487a9ce92fa6118494ab4073ed4c80ed4113023fe355a8486959f8363` | 238 |

## What changed

**decidedAt.** O-1 to O-4 are adopted. R-B10 stays Partial by decision.

**R-B1 and R-B3 successors.**
- EI D6 and CF3 D7 are approved by code review and ready for human acceptance, in that order. Neither is accepted yet.
- The OQ-EI decisions are applied.
- PC-11 has no recorded human confirmation.
- Disclosure G3 is recorded.
- Unwired code is in place, and the final check is record 900.

**Residuals R1–R4.** R1–R3 are recorded as limitations of the frozen run. R4 is routed to Phase 6 (record 881).

**N-5.** Closed (record 882).

**New provenance section.** D07 §13.1, final-report §8.8 and the threat model §8 were added or updated. They link `sanitization/README.md`, do not claim that anything was pushed, and carry "re-derivable membership" as an open human item, by category only.

The threat model now cites audit rev 8 and its result (records 864, 870, 873 and 874). It states that no audit result exists yet on the sanitized candidate.

## Replays

The owner replayed these, and every result matches its record:

| Replay | Result |
|---|---|
| Sanitization verifier | 31 of 31 commits pass |
| Freeze manifest at the sanitized freeze commit `0f2dfbb` | `2ccedbb5…`; parent `2c7ae277…` |
| Every row of the D07 §13 replay table | All match. The only change is the decidedAt row, now D4. |
| `766-recompute_e1.py` | ALL EQUAL, byte-identical output |
| Independent metrics suite | 897 comparisons, 0 mismatches |
| Hashes of the report and the freeze | Unchanged |

## Checks

- **Links:** 270 relative links, 0 broken. The links to records 876–903 and to the sanitization directory resolve once those files are committed together.
- **Word rule:** no new line pairs a review word with a number outside the allowed set.
- **Attribution and counts:** the attribution sentence and the 176/24 counts are unchanged.
- **Identifiers:** none present, and no held-out work is named.
