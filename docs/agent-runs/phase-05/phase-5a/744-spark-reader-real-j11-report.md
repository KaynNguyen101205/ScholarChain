# Record 744: spark-engineer 5A-SP-READ-REAL (order 734): reader COMPLETE; graph build not available

Stored by the orchestrator.

## Orchestrator check

`modules/spark/target/wo734/probe-*.out.txt` shows for both cohorts:
- `result=ACCEPTED`;
- evidenceClass REAL_SAMPLE_DERIVED in both the completion and the outcome;
- policyVersion researcher-resolution-v1;
- 4e researchers 12, with 12 distinct.

## Results

The Scala 2.12 reader (`ResolutionReader.open`, on `core212` only) ran in Spark local mode with no network, against the production accepted set {RR d537eacd}.

| | b2 J11 `…b2c0` | 4e J11 `…4ec0` |
|---|---|---|
| Reader result | ACCEPTED | ACCEPTED |
| Researchers (distinct) | 113 (113) | 12 (12) |
| Memberships / authorships | 20,475 / 20,475 | 44 / 44 |
| Derived decisions (MENTION_RESEARCHER, ACCEPTED) | 336 | 24 |
| Review items | 3 | 0 |
| Cluster-size histogram | equal to record 735 | equal to record 735 |
| Mention classes: mapped / uncovered / covered-all-rejected / unresolved / conflict | 336 / 18,389 / 1,043 / 605 / 102 | 24 / 6 / 0 / 14 / 0 |
| Equals hadoop's counts | yes | yes |

Further checks:
- Provenance mismatches: 0. Empty sources: 0.
- The run folders are byte-identical before and after the read.
- The tracked tree is clean.

## Not available

- **Graph build.** `modules/spark/src/main` holds only the readers (GraphExportReader, ResolutionReader, ResolutionAcceptance, ResolutionNio). No graph-build job exists, so there are no node or edge counts. This is Phase 6 scope and needs its own work order.
- **Mention-pair edges.** These come from J10 decisions (record 735: b2 330, 4e 15). J11 does not carry them, so they cannot be checked through the reader.

## Orchestrator rulings

- **Throwaway caller.** The owner's caller (`Wo734ReaderProbe.scala`, under the git-ignored `modules/spark/target/wo734/`) calls only the public reader. It is accepted as within "no source change". It is not kept as source.
- **Record 735 row (c).** It counted pair decisions under a "mentions" label. Record 735 now carries both units: (c) pairs, and (c′) mentions from this record.
