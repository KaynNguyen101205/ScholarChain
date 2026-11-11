# Record 553: read-only investigation, `withinSourcePairsNotEmitted` 165,374 vs J06a `WITHIN_SOURCE_PAIRS_NOT_EMITTED` 39,217 (human order 551)

Orchestrator, read-only: source and JOBS.md reading, plus aggregation of the run-03 `BlockKeyL0Job/output/stats` lines (numeric fields only). No source, test or run file changed. Tool `551-tools/within_source.py` (sha256 e60f9fee…), outputs `551-tools/within-source-3d0a.out.txt` and `…-3d1a.out.txt` (both 5ed6cc25…, identical).

## Finding

**No defect in the arithmetic.** These are two documented counts that share a name but cover different block sets. The difference, 126,157, is exactly the within-source pairs of the 6,626 EXPANDED blocks that hold only OpenAlex members and so never become J06a input.

## Common unit (per block, written at J05-L)

`CandidateBlockJobs.scala:629-647` (block-key reducer) writes one `stats` line per block with
`withinSourcePairs = C(dblp,2) + C(openAlex,2)` when the disposition is EXPANDED, else 0 (`BlockKeyReducer.choose2`, :656), and `blockInput = (EXPANDED ∧ dblp > 0 ∧ openAlex > 0)` (:601, "mixed"). Only mixed blocks are written to `block-input` and reach J06a.

The unit is the pair occurrence within a block. Neither number counts unique record pairs: one pair counts once in every family and level block that holds both of its records. Neither number is a coverage or yield measure.

## Counter 1: run-outcome `withinSourcePairsNotEmitted` = 165,374

- **Definition (JOBS.md:1321):** "over every EXPANDED block of every level, from `stats`".
- **Derivation:**
  - `CandidatePipeline.scala:1452` sums `withinSourcePairs` over every stats line of each level, giving `LevelStats.withinSourceAll`.
  - The outcome field is `Σ_levels withinSourceAll` (:2159; also carried in the run result, :2209).
- **Scope:** the driver; all families; levels 0–2; EXPANDED blocks, both mixed and single-source.
- **Invariants:** none; this is a reported value.

## Counter 2: J06a Hadoop counter `ScholarChainCandidate/WITHIN_SOURCE_PAIRS_NOT_EMITTED` = 39,217

- **Definition (JOBS.md:1253, :1318):** "Σ within-source pairs of the `block-input` blocks".
- **Derivation:** `CandidateJoinJobs.scala:203-209` (`PairMapper.map`) adds `C(|D|,2) + C(|O|,2)` once per `block-input` line, in the map tasks. The framework sums it over tasks (outcome `jobs[5].counters`).
- **Scope:** the J06a job only, i.e. mixed EXPANDED blocks.
- **Invariant:** `CandidatePipeline.scala:468-472` checks it before publication against `withinSource.mixed`, which is `Σ withinSourcePairs` over stats lines with `blockInput` true (:1450, :1785). A mismatch would stop the run as `INVARIANT_MISMATCH`.

## Measurement (run `…3d0a`; replay `…3d1a` identical)

| Level 0 disposition | Sides | Blocks | withinSourcePairs |
|---|---|---|---|
| EXPANDED, block-input | mixed | 540 | 39,217 |
| EXPANDED, not block-input | OpenAlex only | 6,626 | 126,157 |
| SINGLETON | DBLP only | 379 | 0 |
| SINGLETON | OpenAlex only | 67,625 | 0 |

- Levels 1 and 2 produced no stats (no block was OVERSIZE_REKEYED at level 0).
- No DBLP-only EXPANDED block exists.
- Σ all = 165,374 = the outcome value. Σ block-input = 39,217 = the J06a counter. Difference: 126,157.
- The script also recomputes every line's `withinSourcePairs` from `dblp`/`openAlex`/disposition and every `blockInput` flag from the rule above, with 0 disagreements.

Per family (EXPANDED blocks; block-input / other):

| Family | Block-input blocks | Within-source pairs | Other blocks | Within-source pairs |
|---|---|---|---|---|
| R1 | 203 | 35,699 | 2,856 | 79,271 |
| RX | 21 | 3,266 | 2,408 | 39,614 |
| RW | 105 | 0 | 118 | 118 |
| WX | 22 | 0 | 0 | 0 |
| W1 | 61 | 7 | 206 | 295 |
| W2 | 62 | 86 | 306 | 2,892 |
| W3 | 66 | 159 | 732 | 3,967 |

## Observations (no change proposed or made)

1. Same name, different scope.
   - The outcome field is the larger, all-EXPANDED count. The counter is the block-input count.
   - Both are documented (JOBS.md:1318 vs :1321), but a reader comparing them without that context will see a contradiction.
   - Renaming, or adding a scope qualifier such as `withinSourcePairsNotEmittedAllExpanded`, would change the frozen `candidate-run-outcome-v1` shape. That is hadoop-engineer's call under its own order, with domain review if a contract changes. Not requested.
2. The 126,157 pairs are "not emitted" trivially. Single-source blocks can emit no cross-source pair, and v1 never emits within-source pairs. They are not withheld or lost candidates.
3. Most of the volume is in families R1 and RX (I did not look up their key semantics for this record). The b2 input pairs 5,382 OpenAlex works with 100 DBLP records, which is consistent with the many OpenAlex-only blocks.

The investigation does not block human labeling.
