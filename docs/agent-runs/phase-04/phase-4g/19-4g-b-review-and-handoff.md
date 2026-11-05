# 4G-B: design review record and handoff (orchestrator)

## Review chain (code-reviewer, read-only)

| Order | Verdict | Findings | Answered in |
|---|---|---|---|
| 4G-B-REVIEW-1 (of `16`) | REQUEST_CHANGES | 2 HIGH, 6 MEDIUM, 4 LOW, 1 INFO | `17` |
| 4G-B-REVIEW-2 (of `17`) | REQUEST_CHANGES | 2 MEDIUM, 3 LOW, 2 INFO | `18` |
| 4G-B-REVIEW-3 (of `18`) | **APPROVE** | 2 LOW (citation slips) | Fixed in place in `18` before any C2 hash was recorded |

**The frozen 4G-B design is `16`, amended by `17`, then `18`.** Where they differ, the later document wins.

**Confirmed by the reviewer:**
- every OBSERVED count and line number in `16` matches the 28-record sample;
- every code reference matches the current code;
- the catalog budgets: 42 counters of at most 64, and 106 tallies of at most 128, the longest 36 characters;
- the negative-test re-sealing method;
- the `refuse()` path writes nothing before the run directory exists;
- an empty excerpt passes `source-reject-v1` validation;
- the `17` §8 tally predictions;
- the full sample hashes.

## Resumption accounting (the human's order in `15`)

- The API interruption came after all four consults had completed, and **before any design file was written**.
- No consult was repeated.
- Consolidation, the three review rounds and the planning repairs were all completed under the existing 4G-B authority.
- **No work is incomplete within 4G-B.**

## Decisions frozen by the orchestrator in 4G-B (overridable; `16` §0 as amended)

| ID | Decision |
|---|---|
| F-1 | `doi = Some(recordId)` |
| F-2 | ISSN and ISBN are counted losses: an explicit departure from `next-slice-4g/08` D-C3 (`17` §9) |
| F-3 | The venue is the first non-blank `container-title`; it is the series on the 5 OBSERVED multi-member records |
| F-4 | A CROSSREF-only `venues` output |
| F-5 | `sourceUpdatedAt` = `deposited.date-time`, counted, not persisted |
| F-6 | Affiliations in `affiliationsRaw` only |
| F-7 | A DEFENSIVE ROR rule |
| F-8 (`17` §7) | Every Crossref reject excerpt is `""` |
| F-9 | A strict comparator with negative tests n1-n6 |
| F-10 | The 3H record is not an acceptance input |

## Remaining human decisions (`16` §11)

| ID | Decision |
|---|---|
| **H-G0** | Authorize 4G-C, per `16` §10 as amended. The C0 strict-comparator self-test comes first, and the C2 hashes are recorded before C3 |
| H-G1 | Optional: preserve ISSN in `Venue.externalIds`, overriding F-2. This needs a stated ISSN-to-venue rule, which the data does not give |
| H-G2 | Later: a contract to persist `sourceUpdatedAt` |
| H-G3 | Optional: a different `container-title` selection, overriding F-3 |
| H-G4 | Accept the CROSSREF-only `venues` output (F-4) |
| H-G5 | When to stage and commit the uncommitted 4G-A work (`datasets/**`) and the `next-slice-4g/` and `phase-4g/` records |

## Carried, unchanged

- The post-consumption `--plan` message: a documentation defect, for a later scoped repair.
- The capture version (`28b848f1…`, `6feee7b0…`), its execution evidence and its consumed state, all preserved.
- The A2 INFO notes.
- Application-level byte accounting.
- The 2 ORCID strings not yet in the ORCID inventory.
- The U2 family-name order, which matters to entity-resolution.
- The core212 real-data coverage is property-level only.
- The 3 known 4B1 pin differences.
- Every row of `next-slice-4g/03` and `06` §4.
