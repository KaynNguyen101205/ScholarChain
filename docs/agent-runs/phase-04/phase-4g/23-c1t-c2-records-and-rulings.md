# 4G-C1-T and C2: independent artifacts recorded before comparison, and the orchestrator's rulings on C2's open questions

## C1-T: independent contract vectors (test-engineer)

**Order:** `21` §C1-T. **Status:** COMPLETE. The spec has not been compiled yet, because the API did not exist.

**Recorded in `gates/c1t-record/` at 2026-11-05T04:31:10Z, before any comparison with the C1 core code:**

```text
4169a35812c09762c9408e3ac0674eb8fff57aa726e08b8b2427775b077b3a4a  tests/contracts/tools/gen_crossref_source_vectors.py
f498b1ec0d1f021d2631c6a974ad706f746e6ca22a35486428634f75a8225426  tests/contracts/src/test/resources/contracts/crossref-source-vectors.independent.json
acbc117f06f413886ea3f107badba4bcb6fe10ce65d554acafaca26f45b84e70  tests/contracts/src/test/scala/scholarchain/contracts/CrossrefSourceContractSpec.scala
```

**The vector groups:**

| Group | Vectors |
|---|---|
| (a) `recordId` | 79: 28 OBSERVED, 51 DEFENSIVE |
| (b) `crossrefWorkId` | 36, plus 4 collision pairs |
| (c) names | 77: 47 OBSERVED (41 GIVEN_FAMILY, 6 FAMILY_ONLY), 30 DEFENSIVE |
| (d) mention IDs | 47 OBSERVED |
| (e) `sia1` | 30 OBSERVED, plus a batch-ID contrast vector |
| (f) snapshot | 27 |

The spec has 24 tests.
- The generator's `--check` passed. Every existing contract generator's `--check` is unchanged.
- The agent read nothing under `modules/core/**` and none of domain-engineer's vectors.
- At recording time, `modules/core` held domain-engineer's in-progress files (`gates/c1t-record/core-status-at-record.txt`). C1-T did not read them.

**Ruling on the C1-T note:** `CrossrefSnapshot.problem` is **shape-only**, as frozen ("checking shape only", `15` C-D2; `16` §1). So a well-shaped but calendar-invalid date returns None, and C1-T's `0000-00-00` vector, which expects None, is consistent with that.

## C2: independent expected values (test-engineer)

**Order:** `21` §C2. **Status:** COMPLETE.

**Recorded in `gates/c2-record/` at 2026-11-05T04:32:17Z, while `git status modules/hadoop` was empty, that is, before any C3 change existed:**

```text
05b319e9a425ec3aca67f212a565b9f8b536ff56698fc1379dc5cb66b8211d4a  tests/adversarial/hadoop/tools/expected_crossref_demo.py
ffab569cd0e2bf9a7571aca29e096aa234889ab511631ba8b90681d622df83c7  tests/adversarial/hadoop/src/test/resources/expected/crossref-demo.expected.json
```

**Gates:**
- `--check` exit 0;
- a second regeneration byte-identical, under Python 3.12.3, which is not embedded;
- a negative test of `--check` (exit 1 on a changed value).

**Allowed inputs:** exactly the `17` §1 / `18` §1 set. Every hash is bound, and the JOBS.md output at `f529c2b` is `301c6324…061f`.

**Predictions:**
- **Accepted:** 28 of 28, with 0 rejects.
- **Outputs:**

  | Output | Lines |
  |---|---|
  | works | 28 |
  | mentions | 47 |
  | assertions | 30 (28 DOI, 2 ORCID) |
  | venues | 14 |
  | stats | 42 |
  | field-tallies | 23 non-zero |

- **Counters:**

  | Counter | Value |
  |---|---|
  | MENTIONS | 47 |
  | YEAR_POPULATED / YEAR_ABSENT | 27 / 1 |
  | VENUE_POPULATED / VENUE_ABSENT | 22 / 6 |
  | AUTHORLESS_WORKS | 12 |
  | PUBLISHED_VENUES | 14 |

- **Tallies:**

  | Tally | Value |
  |---|---|
  | NOT_STORED_FIELD | 228 |
  | ISBN_NOT_STORED / ISSN_NOT_STORED | 38 / 16 |
  | AUTHENTICATED_ORCID_FALSE | 2 |
  | ISSUED_YEAR_NULL | 1 |
  | NO_FIRST_SEQUENCE_AUTHOR | 1 |

- All 30 consult predictions agree.

**These are predictions,** to be confirmed by C5.

## Rulings on C2's open questions (orchestrator, binding for C3, C4 and C5)

**OQ-C2-1: the 19 `REJECT_<reason>` counter names.**
- They are the 19 wire values of the existing `SourceRejectReason`, in declaration order (`SourceRejectRecord.scala:26-…`, observed): RECORD_TOO_LARGE, BLANK_LINE, INVALID_ENCODING, JSON_TOO_DEEP, MALFORMED_JSON, NOT_A_JSON_OBJECT, TOO_MANY_AUTHORS, TOO_MANY_ARRAY_MEMBERS, TOO_MANY_ASSERTIONS, **TOO_MANY_ASSOCIATIONS**, MALFORMED_FIELD, INVALID_TEXT, MISSING_ID, INVALID_ANCHOR, MISSING_TITLE, INVALID_YEAR, BLANK_AUTHOR, SCHEMA_FAILURE, BUNDLE_TOO_LARGE.
- **`REJECT_TOO_MANY_ASSOCIATIONS` is confirmed.** It is unreachable for Crossref, because the run emits no associations, but it stays in the catalog for uniformity, as `16` §4 states.

**OQ-C2-2: `FIELD_MISSING_ORCID` 45 and `FIELD_MISSING_AUTHENTICATED_ORCID` 45.**
- **Confirmed.** The `17` §8 rule (+1 per author where the author sub-key is absent) applies to every author sub-key in the catalog, ORCID and AUTHENTICATED_ORCID included.
- The prediction column in `17` §8 was not exhaustive. hadoop-engineer must tally both.

**OQ-C2-3: the run-ID mask.**
- **Confirmed:** the literal `<RUN_ID>` replaces each occurrence of the run's own RunId string in an output line.
- The C4 spec and the C5 comparison use exactly this substitution and no other mask.

**OQ-C2-4: zero counters.**
- J02 counters are created only for non-zero amounts (`SourceCounters.scala:259`, :273, observed), so a counter with value 0 is **absent** from the report.
- **Rule:**
  - a listed value of 0 is satisfied **only by absence**;
  - every non-zero listed value must be **present and equal**;
  - any counter present but not listed is a failure.
- The same holds for field-tallies lines: 23 lines, with zero tallies absent.
