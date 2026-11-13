# Record 834: entity-resolution-engineer 5A-ER-RB1RB3-D4 (order 831 plus the record-832 addition): COMPLETE. Both DRAFTs at D4

Stored by the orchestrator. The report is condensed here. No code, sbt run or commit took place.

**What the orchestrator verified:**
- the two D4 hashes and line counts;
- three accepted policy hashes;
- that `git diff --stat -- modules/entity-resolution/policy` is empty;
- that CF3 §9.1–§9.5 (D4 lines 303–414) are byte-identical to D3 (lines 297–408), compared against the owner's D3 copy, whose hash is the D3 hash `0fd47ff5…`.

| File | D4 SHA-256 | Lines |
|---|---|---|
| `modules/entity-resolution/policy/exact-identifier-v2.md` | `2bb67f10fc38917d9582fbb24990e76003a5e8200681b4b7ba1a89cba6e6ce44` | 557 |
| `modules/entity-resolution/policy/candidate-features-v3.md` | `b22f4e7fd66afdce445f4aac705de50be845807dc295f1bf8ed4de930ff6cbfa` | 547 |

## Disposition of review 830 and record 832 items 1–3

| Item | Resolution in D4 |
|---|---|
| N1 | **Restricted** (EI-PC-11). A `doi` observation comes only from DBLP links or the dedicated DOI fields, which are exactly v1's sources. A DOI in an OpenAlex location is counted under `LOCATION_URL_DOI_NOT_OBSERVED` and is never observed. Routed arXiv and Zenodo DOIs in a location are still routed, because locations are already a source of `arxiv` and `repository-url`. Stated in §0, §1, §3.1, §4, §6, §7.1, §8 item 4, §10 (new residual R-EI-6) and §13. New vectors R19–R25. No new human decision. |
| N2 | The `repository-url` normalizer refuses a Zenodo DOI in every DOI form and both contexts, following A33. New vectors G38 and G39. |
| N3 | CF3 §11 item 6 names `CandidateSide.validate`'s pair branch as a dispatch point that needs a v3 branch. |
| I-A / I-B / I-C | R15 is marked unit-test only. New vector FP7, with a dependency note under OQ-EI-2. CF3 §10 wording fixed. |
| 832 item 1 | DBLP `<cite>` elements are accepted under J01's record-key rule. `...`, empty text and text with surrounding whitespace are dropped (PC-45). This matches the D2 code. |
| 832 item 2 | `coCitedByInter` and `coCitedByUnion` are `NOT_APPLICABLE` when the two sides come from different snapshots. The reference and direct-citation entries stay defined (PC-46). **This changes behaviour the D2 code implements.** |
| 832 item 3 | A Crossref `reference` member gives an element only when its `DOI` is a string. Otherwise the member is dropped, and `RF` is absent if nothing remains (PC-47). This matches the D2 code. |

## Vector counts

| File | Count | Breakdown | Added in D4 | Unchanged |
|---|---|---|---|---|
| EI | 123 | A 37, R 25, S 15, G 39, FP 7 | 10 | Every D3 row except R15, which gained a note |
| CF3 | 42 | T 16, Q 6, C 7, M 7, RE 6 | 9, in the new §9.6: RE1–RE6, T15, T16, M7 | §9.1–§9.5 |

Changed CF3 IDs: the status rule of WORK entries 7 and 8, the §4.1 invariant on the seven `citation.*` entries, and the §2.1 DBLP element cell.

## Reversal checks

- EI: D4 reverses to exactly D3 (`741c8e50…`).
- CF3: the eight scripted edits reverse to exactly D3 (`0fd47ff5…`). The record-832 edits were made with the Edit tool and were verified by diff hunks against the D3 copy.

## Risks and notes

The owner raised these:

1. The D2 core code (record 832) no longer matches PC-46 on cross-snapshot pairs. It needs a domain-engineer follow-up covering T15, T16, the §4.1 invariant, and a snapshot input to `compute`.
2. JOBS.md J03's R3 cross-check (a DBLP `doi = Some(d)` implies its DOI keys are exactly {d}) would fail under EI-v2 when that `doi` is a routed arXiv or Zenodo DOI. EI-v2 §8 item 4 does not yet require a v2 J03 to restate the check.
3. R-EI-6: location-only publisher DOIs go unused. This is abstention, never a merge, and it is counted.

**Owner's process note.** The owner made one Bash `cp` of the D3 bytes to `/tmp/er831/` (outside the project) for read-only comparison. After that, the guard blocked a Write outside the project, and the owner wrote nothing more there.

The open human decisions are still OQ-EI-1, -2 and -5. Next gate: code-reviewer re-review of D4 (order 835).
