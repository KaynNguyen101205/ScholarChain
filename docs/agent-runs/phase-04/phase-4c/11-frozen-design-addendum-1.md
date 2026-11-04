# Frozen design, addendum 1 (orchestrator)

This addendum responds to `10`, design review 2. That review confirmed that `08` resolves H1, M1, M2, M4, M5 and L1 to L6. It resolves M3 for the Hadoop side, and it raised N1. This addendum and `08` together are the frozen design, and this addendum wins where they differ. The design check is closed: there is no open BLOCKING, HIGH or MEDIUM finding.

## N1 (HIGH, contract-level): ruled option A

The ruling was sent to domain-engineer before it was recorded here, while the contract work order was in progress.

- `DomainContracts` in `RuntimeRecords.scala`, its "20 required records" documentation, and `RecordContractSpec`'s 20-record assertion all stay unchanged. `tests/contracts/.../PublicApiContractSpec.scala` pins that registry, is owned by test-engineer, and stays byte-identical.
- `source-identifier-assertion-v1` and `source-association-v1` are registered and tested in their own specs, or in a separate registry if one is needed.
- `03` §8's "20 becomes 22" is superseded. `RecordContractSpec.scala` stays in the P1 exception list only for cases added outside the 20-record assertion. No change is preferred.

## LOW items pinned

| From `10` | Pin |
|---|---|
| H1 (a) | The bounded render is local to Hadoop. Each record is rendered with the existing codec, and the byte count is tracked while appending. Core `WireJson.render` is unchanged |
| H1 (b) | The declared peak mapper memory also counts one `work-v1` record and up to `maxAuthorsPerWork` mentions |
| H1 (c) | A pre-count treats a container of the wrong type as zero members. The field visit then rejects it as `MALFORMED_FIELD` |
| M2 (a) | `authorships: []` also tallies `ZERO_AUTHOR_WORK` |
| M2 (b) | `IDS_OPENALEX_DIFFERS` compares normalized values. It also counts as differing when either side is unnormalized |
| M2 (c) | `type` is a text field. A core validation failure on it ends as `SCHEMA_FAILURE` |
| M4 (a) | Each map task emits `F|<name>` only for nonzero partial counts. A `field-tallies` line exists exactly when the total is above 0 |
| M4 (b) | `F|` groups produce no `stats` line |
| M4 (c) | Field tallies include fields visited on lines that were later rejected. JOBS.md states this meaning |
| M4 (d) | The counter test asserts that **user** counters, `ScholarChainIngest` plus `ScholarChainOpenAlex`, number at most 64. It also records the total count, framework counters included, as a measured value only |
| M5 note | For ID fields, the blank test comes **before** `INVALID_TEXT`. So `"id":"\t"` is `MISSING_ID`, and a blank non-anchor ID is a tally. Within a field the order is: wrong type, then ID-class blank, then text validity, then the field's own reason |
