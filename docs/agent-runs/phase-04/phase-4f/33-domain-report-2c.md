# 4F step 2c: domain-engineer report (summary, recorded by the orchestrator)

**Order:** `29`. **Status:** COMPLETE. The build variants are `core` (Scala 3) and `core212` (Scala 2.12), from shared source only.

## Files

**Changed: the 5 closed-list files, +55 −5 (re-checked by the orchestrator with `git diff --stat`):**
- `StableIds.scala`: the function and its Scaladoc, plus the header formula line;
- `GraphRecords.scala`: the Venue Scaladoc;
- `ExactIdentifiers.scala:531-532`: the D2 comment;
- `TotalityRepairSpec.scala`: one hostile-list entry, 4 lines after scalafmt;
- `domain/README.md`: an appended section.

**New:**
- `VenueJournalIdSpec.scala` (10 tests);
- `venue-journal-id-vectors.synthetic.json`, written by its generator;
- `modules/core/tools/gen_venue_journal_vectors.py`.

## Gate s2c-core

Run in `modules/hadoop/target/4f/s2c`, copied to `gates/s2c/`. The orchestrator re-read the outputs.

| Check | Result |
|---|---|
| `exit` | **0** |
| core (Scala 3) | 1461 tests, 1461 succeeded, "All tests passed." (output lines 1513-1516) |
| core212 (Scala 2.12) | 1461 tests, 1461 succeeded, "All tests passed." (output lines 3023-3026) |
| Test count | 1461 = the prior 1451 + 10 new |
| Both scalafmtCheck | success |
| Hash bracket | 470 paths, identical=yes, snapshot `d31c447f…a4c4`, empty diff |
| Pin differences | the same 3 known lines |

## The IDs

- **Values:** the generator's journal IDs equal the provisional values in `19`, for example `venue-journal-name` → `scv1:eb99fb34a937fbf8cc7669815d3ccf45`.
- **Existing goldens:** id-vectors and every other golden are unchanged (`git diff --quiet`).
- **Contract break:** none. No schema version changes.

## SHA-256 of the new and changed files

```text
2eb2fdf1094e8954d27bb06c1afbf026ddc8e09042abb418de61d64ba300b3a2  StableIds.scala
9bda33e391fd888712fc09b190263eddd9c3a87cd8eb5af72b02df9466bacedc  GraphRecords.scala
659669115378d7182bbec1f3ba437ea0ec103efce6b347986086074640ece461  ExactIdentifiers.scala
d337523b3491dad71e6306e24161320b7fe2749e21f1ab5dc3acb26d99441ce2  TotalityRepairSpec.scala
1af659b98151baa5f30b57846c431d778d2eaf79db4c57eba87e401143340cd7  domain/README.md
de1c00aaafc3d5b083c79b8484b6c29f69976ac8032852780c4e820237b8ede6  VenueJournalIdSpec.scala
c6d87198f91c9ca8604a3052679a6251ecb9139632ebb246a4f6bd4bf6c89c22  venue-journal-id-vectors.synthetic.json
6024322f6ad933391e07f16c64d3e7a839cb3083b120088088b706cec436de81  gen_venue_journal_vectors.py
```

## Assumptions the agent flagged

- `22` §5 wins over the `19` table, so every entry carries `booktitleId`.
- The vectors are marked `"synthetic": true`.
- The generator has a `--check` mode.

## Carried LOW risks

- The shared `scv1` prefix.
- The booktitle namespace is shared across types.
- A null source throws an NPE, as before.
- core212 coverage rests on the shared-source spec.
