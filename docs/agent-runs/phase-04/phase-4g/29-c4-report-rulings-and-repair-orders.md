# 4G-C4: test-engineer report (summary), orchestrator rulings, and repair orders

## C4 report (order `27`): BLOCKED-ON hadoop-engineer

**New adversarial specs:**

| Spec | Tests | Label |
|---|---|---|
| CrossrefDemoAdversarialSpec | 8 | OBSERVED, the C2 consumer |
| CrossrefObservedAdversarialSpec | 23 | OBSERVED |
| CrossrefFieldAdversarialSpec | 53 | DEFENSIVE |
| CrossrefRunAdversarialSpec | 24 | DEFENSIVE |
| **Total** | **108** | **31 OBSERVED, 77 DEFENSIVE** |

**Re-targets to OPENCITATIONS, with loops over every unsupported source:**
- `SourceLineAdversarialSpec`:227-232;
- `SourcePublicationAdversarialSpec`:294, plus the new case CROSSREF against an OpenAlex run, which gives WRONG_SOURCE after the read.

`HadoopTestWiringSpec` gains 5 entries. The C2 files are unchanged (re-hashed), and no production file was touched.

**C2 comparison: 0 differences** at R=1 and R=2. The expected-file SHA-256 is asserted first.

**Gates** (`modules/hadoop/target/4g/c4`):

| Gate | Result |
|---|---|
| c4-focused | **exit 1**: 583 tests, 582 succeeded, 1 failed |
| c4-check | **exit 1**: hadoop 1,425 tests with exactly one `*** FAILED ***`; contractTests 733, core 1,486, core212 1,486 passed; the marker was not written |

Both brackets are identical (`050462c0…9d00`).

**The one failure** is the DEFENSIVE test "an ORCID or ROR id of 513 characters is SCHEMA_FAILURE, not INVALID_TEXT". Production returns INVALID_TEXT, at `CrossrefWorkAssembly.scala:674-675` and :770-773, through `SourceAssertionRules.rawValueProblem`, which includes the 512-unit length rule.

## Rulings (orchestrator, against the frozen text)

**R-C4-1: over-length ORCID or ROR id → SCHEMA_FAILURE.**
- `17` §10 limits INVALID_TEXT for an ORCID to "control characters or a lone surrogate".
- `16` §2 limits INVALID_TEXT on text fields to U+0000 or an unpaired surrogate.
- A value that source-identifier-assertion-v1 cannot hold is a contract failure (`16` §4 step 4): reject SCHEMA_FAILURE, plus the `SCHEMA_FAILURE` counter.
- The test stands as written. **hadoop-engineer repairs.**

**R-C4-2: invalid text in read-only text fields.**
- `16` §2: "On any text field, U+0000 or an unpaired surrogate is reject `INVALID_TEXT`". The read-only class changes only the **wrong-type** outcome (`NOT_STORED_FIELD_UNREADABLE`).
- C3's interpretation 2, that read-only text is not text-checked, **departs from the frozen text**.
- **hadoop-engineer repairs:** U+0000 or an unpaired surrogate in any string value it visits gives reject INVALID_TEXT at that field's path. That covers `member`, `prefix`, `publisher`, `type`, `sequence`, the `role` entry strings, ISSN and ISBN members, and the `deposited`/`created`/`indexed` `date-time` strings.
- **test-engineer adds** DEFENSIVE tests for these.
- On the 28 OBSERVED records there is no such character (C2 checked NFC and the absence of escapes), so the observed outputs are unaffected.

**R-C4-3: the venue of a DOI collision.**
- This is the designed behaviour, the RR6 analogue from the hadoop consult (`15` C-H2, its §2; `16` §4 "Venue groups" is separate from the W group):
  - the venue line is published;
  - its `works-by-venueId:<id>` pointer resolves only to the `conflicts` lines of the colliding work;
  - no work line is published.
- **test-engineer asserts it.** hadoop-engineer states it in the existing JOBS.md Crossref subsection, an allowed place, if it is not already there.

**Left unasserted,** as the frozen text does not determine them:
- whether a blank ISSN or ISBN member counts `_NOT_STORED`;
- the exact sequence-tally units;
- the `[]` container-title tallies;
- the unit of "every one" in a conflict.

They are recorded as limitations.

## Repair order 4G-C3-R1 (hadoop-engineer)

- Apply R-C4-1, R-C4-2, and R-C4-3's JOBS.md sentence. Only `CrossrefWorkAssembly.scala` and the JOBS.md Crossref subsection may change. Anything else is BLOCKED-ON.
- Add module-local tests for R-C4-1 and R-C4-2.
- **Gates,** in `D=modules/hadoop/target/4g/c3-r1`: c3r1-focused, `hadoop/testOnly scholarchain.hadoop.*`, must exit 0.
- **Report:** the changed hunks, the SHA-256 values, and the test results.

## Repair order 4G-C4-R1 (test-engineer, after C3-R1)

- **Add** DEFENSIVE tests for R-C4-2 (each listed field), and an assertion for R-C4-3 (venue published, pointer to `conflicts` only, no work line).
- **Change nothing else.**
- **Re-run the gates** in a NEW directory `D=modules/hadoop/target/4g/c4-2`: c4-focused-2 and c4-check-2, both of which must exit 0.
