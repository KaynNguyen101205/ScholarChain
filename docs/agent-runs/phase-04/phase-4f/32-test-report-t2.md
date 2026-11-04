# 4F T2: test-engineer report (summary, recorded by the orchestrator)

**Order:** `30`. **Status:** COMPLETE, with the tests not yet run. The spec is first compiled and run by the orchestrator's s2c-check gate.

## New files

Their hashes were recorded in `gates/t2-record/` before anyone compared T2 with the 2c implementation:

| File | SHA-256 |
|---|---|
| `tests/contracts/tools/gen_journal_venue_vectors.py` | `57a89367f654043a11040358e89162aba482ebf004470d72bbc8e11c861dc402` |
| `tests/contracts/src/test/resources/contracts/journal-venue-vectors.independent.json` | `d058f3dff08fd224d94e4a8db6067f0d64d7361c43a1b952c6e449829be2edb1` |
| `tests/contracts/src/test/scala/scholarchain/contracts/JournalVenueIdVectorSpec.scala` | `a6f04360d51b8c35dd9bc2ffe837b244487560613d330d803c1303365d4a463c` |

## Commands the agent ran

| Command | Result |
|---|---|
| `gen_journal_venue_vectors.py --check` | "identical (1 file)", exit 0 |
| `gen_id_vectors.py --check` | "identical (13 files)", exit 0 |
| `gen_exact_identifier_vectors.py --check` | "identical (1 file)", exit 0 |

- Two IDs were cross-checked with `printf | sha256sum`.
- `scalafmt --test` on the spec (local 3.11.5) passed.
- No sbt was run.

## The vectors

- **8 Right vectors:**
  - plain DBLP and plain OPENALEX;
  - a collision probe on the existing `venue-name` inputs (DBLP "contract conference"): the journal ID `scv1:f4deb069…` differs from the booktitle ID `scv1:b0129262…`;
  - a multibyte name;
  - two framing probes;
  - case kept;
  - padding hashed as given.
- **22 Left cases:** 11 inputs (null, blank, whitespace-only and unpaired surrogates), each run for DBLP and OPENALEX. Every one must give path `normalizedName` and must not throw.

## Assumptions the agent flagged

- **The return type is `VenueId`, read with `.value`.**
- **"Hashed as given" also means no trimming.** The padded-name vector expects a Right. The orchestrator's reading: 22 §5 says the input is hashed as given and is a Left only when blank. So this is consistent with the frozen text.

## Independence

The agent did not read `modules/core/**`, `19` or the values in `22` §5. When the hashes were recorded, `modules/core` already had domain-engineer's uncommitted changes (`gates/t2-record/core-status-at-record.txt`). T2 did not read them.
