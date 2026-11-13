# Record 827: dataset-engineer 5A-DS-FIELDS (order 810): work complete; report assembled by the orchestrator

The dataset-engineer ended its turn while its full suite was still running and returned no report contract. The orchestrator assembled this record from the files and the outputs it checked itself. No network request, AWS call, acquisition, or sbt run took place. No gold, label, return, pool, or private-inputs path was opened.

## Files

| File | Status | SHA-256 |
|---|---|---|
| `datasets/schemas/phase5-identifier-and-feature-field-presence.md` (170 lines) | new | `ae61df45b7e89723d52822dcff7ebae0861c5cf9e6a43e5d8b43fda674f10fca` |
| `datasets/scripts/count_field_presence.py` | new | `737d701df5257cbfd2ba48bd30f9b059461d7c417eca3633f979f73736294ab4` |
| `datasets/tests/test_field_presence.py` | new | `a8eb56404bcf48e900701a0f0684702598b90c5198c012b84f2a4e8858a73dbe` |
| `datasets/tests/test_cli_and_offline.py` | modified (+5/−1): the inventory test registers the new script | `41d7499ae9b22e6f2d5a4793f3999519ffb2f9b8bda6b18354157c94d3412e85` |
| `datasets/README.md` | modified (+2): rows for the new script and document | `7065dd2e38cfc8e30fe6eb8fa91b0dba7f7c2b6ea9b63db6452a0ee96e63aa56` |

Ignored outputs are under `datasets/target/5a-ds810/`: `field-presence-counts.json`, `full-suite.out.txt` and `validator.out.txt`.

## Gate, as observed by the orchestrator

- **Full dataset suite:** `python3 -B -m unittest discover -s datasets/tests`, started 2026-11-13T05:34:07Z. Result: `Ran 1743 tests in 3939.099s`, `OK`, `exit=0`.
- **Manifest validator:** exit 3. The baseline `datasets/target/5a-dse11/validator.out.txt` also ended `validator exit=3`, so nothing regressed. The exit code reports the standing human-gated stage records, such as the CONSUMED b2 batch; it is not a failure.

## Content (summary)

**Inputs.** Ten inputs were counted, each with its pinned SHA-256 verified: four DBLP, two OpenAlex, two Crossref and two ORCID. The document also lists acquired data that could not be measured: OpenAlex b1 holds no work records, the ORCID raw bodies were deleted, and the full DBLP dump was not re-scanned. None of it was re-acquired.

**Absent fields (§3).** The document gives three reasons for an absence: not requested, forbidden by the validator, or not present. It covers the following fields:
- arXiv ID;
- Semantic Scholar ID, which comes from no source in the portfolio;
- repository URL;
- ORCID;
- OpenAlex IDs;
- affiliation;
- venue;
- citations: OpenAlex `referenced_works` and `related_works`, and Crossref `reference`, are forbidden, while `cited_by_count` and `references-count` were not requested;
- source-reliability signals: OpenAlex `is_retracted` and Crossref `update-to` were not requested.

**What it does not establish (§4).** The counts are not representative, make no identity claims, and recommend nothing.

**Next gate:** code-reviewer review, together with the other order 805 items.

## Addendum: the owner's report contract

The dataset-engineer's report contract arrived after this record was written. Its status is COMPLETE, it names no BLOCKED-ON owner, and it states that nothing was committed. All five file hashes in it match the table above. Its test results match what the orchestrator observed:

| Suite | Tests | Result |
|---|---|---|
| `test_field_presence` | 8 | OK |
| `test_cli_and_offline` | 39 | OK |
| Full dataset suite | 1743 | OK |

The report adds three things:

- **Validator exit 3.** The manifest schema defines this as structural PASS with the sources BLOCKED, which is the expected state.
- **Input checks.** All 10 input SHA-256 values equal their pinned values.
- **Unchanged license items.** Crossref and ORCID are still recorded as NOASSERTION. The DBLP DTD license statement is still unread. The b2 private outputs are retained until 2026-11-26, and deleting them is a separate human-approved step.
