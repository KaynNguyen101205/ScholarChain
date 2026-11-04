# 4F T1: test-engineer report (summary) and orchestrator rulings

**Order:** `31`. **Status:** COMPLETE.

## Files

All are new; no existing file changed. Hashes were recorded in `gates/t1-record/` while `git status modules/hadoop` was empty, that is, before any step 3 change existed:

```text
403a6094db688e47b1d5d2d27b23e1289015a2ab887bf3f62686f2ee1fd6a8aa  tests/adversarial/hadoop/tools/expected_dblp_types.py
e16d1eb1d3efb9e29487894db0a1ca34b9927a82d75979817b2b1042181d8914  .../expected/dblp-types-raw.expected.json
f58f4feae2920eb1d1876dc5234433c734d0f3a623706c5afd15d9c13b59c3bf  .../expected/dblp-types-fixture.expected.json
ef5db9b6843fd34f92307379ca52e42060414703acde75bafe2fcbc67bd2f6a2  .../expected/dblp-types-adversarial.expected.json
1fe32555c34cc61c741137f9c004cac522165d482cfffd5a183bff63523ddefd  .../dblp-types/adversarial-types.synthetic.xml
40a9a01caf0d528dbfcd0b1491348b7e7dfbfa98d3f7775901a34b646dc3acde  .../dblp-types/nested-same-tag.refusal.synthetic.xml
```

## Commands the agent ran

| Command | Result |
|---|---|
| `--format-proof` | Exit 0. With `dblp-slice-v1`, the renderer reproduces every baseline fixture-r1/r2 line (20 named outputs) |
| `--check` | "identical (5 files)", exit 0, run twice |
| Second regeneration | Byte-identical, 5 of 5 |
| Sidecar cross-check | 40 of 40 |
| `grep -c "modules/"` on the script | 0 |

## Expected values (summary)

**Raw subset:**
- 32 accepted: article 6, inproceedings 5, proceedings 4, book 4, incollection 7, phdthesis 3, mastersthesis 3.
- 8 rejected as UNSUPPORTED_RECORD_TYPE: www 3, data 5.
- 15 zero-author works, of which 8 are editor-only.
- Mentions 43; J07 teams 32 (max size 22); J08 pairs 239.
- New counters: EDITOR_NAMES 17, EDITOR_ONLY_WORKS 8, SCHOOL 6, PUBLISHER 11, SERIES 5, CROSSREF 8, VENUE_ELEMENT_NOT_SOURCE 1, REL 0.

**Fixture:**
- One entry per run ID.
- Extra lines per named output: works 2, mentions 4, stats 2; teams 2, authorships 4, stats 2; pairs 2, stats 2.
- The J01 `rejects` output disappears.
- Counter deltas agree with `24` A-5 and add AUTHOR_ORCID_ASSERTIONS 3→5, DOI_NOT_SHAPED 4→6 and LINK_VALUES_INSPECTED 4→7.
- Outcome scalars: teams 4→6, pairBudget 5→7.

**Adversarial document:**
- 22 records: 17 accepted, and 5 rejected (MULTIPLE_VENUES 1, SCHEMA_FAILURE 1, UNSUPPORTED_RECORD_TYPE 3).
- OVERSIZE_AUTHOR_TEAM 1.
- J08 gives 5058 pairs.
- The refusal document is expected to give REFUSED, exit 2, FRAMING_FAILED TOP_LEVEL_TEXT.

**G1 table:**
- Mapped: entity_reference, title i/sub/sup/tt, homonym_number_name, author_orcid, several_ee, journal, authored_article_with_journal.
- Counted only: editor, crossref, ee_type, cdate (one record).
- `rel` is not eligible (it appears only in `data` records). `multiline_title` was not found.

## Rulings on the open questions (orchestrator)

- **OQ-T1-1. Hadoop framework counters on the fixture runs.**
  - `24` A-5 rule 4 covers the ScholarChain counter groups, and they are compared exactly.
  - Framework counters change legitimately when two works are added. These are the TaskCounter, FileInputFormatCounter, FileOutputFormatCounter and Shuffle Errors groups.
  - **Ruling:** for the fixture runs only, the comparator compares the record-count framework counters that the expected file gives (MAP_OUTPUT_RECORDS, REDUCE_INPUT_GROUPS and the like) when they are present there, and masks the other framework counters as environment-dependent.
  - The comparator prints the masked list.
  - This does not touch the label-normalization rule or any ScholarChain counter, so condition 4 is kept.
- **OQ-T1-2. UNMAPPED_CHILD_ELEMENT for elements nested in an unmapped direct child.**
  - The frozen text (`22` §3, `21` Q9) fixes direct-child semantics for mapping. It does not fix this counter.
  - The counter's existing behaviour is not changed by 4F.
  - **Ruling:**
    - In step 3, hadoop-engineer reports the existing behaviour, with file:line, without changing it.
    - In step 4, test-engineer sets this one value (candidates 18 or 20) from that report.
    - The source of the value is recorded as **"post-hoc from the documented existing behaviour; not independent"**. No other value depends on it.
- **OQ-T1-3. Refusal offset and detail.** They are left unasserted. The refusal outcome and code are asserted.

## Risks carried

- Q11 (a multibyte excerpt cut) is not exercised.
- JDK 17 Unicode agreement is asserted only in step 4.
- How a repeated identical `ee` is counted is not exercised.
- The adversarial XML is synthetic and is not G1 evidence.
