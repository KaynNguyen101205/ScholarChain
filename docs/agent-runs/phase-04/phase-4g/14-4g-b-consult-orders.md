# 4G-B: owner design consult orders (orchestrator)

**Authority:** the human order `13`. Then:
- `next-slice-4g/08` and `09`;
- `next-slice-4g/04` §5 and `05` §2-§4 as amended by `06`, `07` and `08`;
- the 4G-A records `09`, `11` and `12`.

**Every consult is read-only:**
- no repository write, no sbt, no tests, no jobs, no network;
- **no `datasets/cache/**` read**;
- the evidence is the **tracked** sample only: `datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.{part-01.jsonl,meta.json,provenance.jsonl}`, the 3H record `datasets/samples/api-pilot/crossref/`, and `datasets/schemas/crossref.md`.

**Rules for every consult:**
- Label every rule **OBSERVED**, with the record count and the sample line, or **DEFENSIVE**, meaning unobserved, a proposed rule tested on synthetic lines only.
- Never claim an unobserved case is validated.
- `subject`, `reference`, `funder`, `license`, `abstract` and `link` stay "not requested".
- Crossref downstream integration (J03-J06) stays out of scope.

End with the `docs/agents.md` report contract plus `DESIGN ANSWERS`.

## C-DS2: dataset-engineer (facts only)

From the tracked 28 records, list exactly, with line numbers:
- every author without `given`: the 6, with family, sequence, position and record;
- authorless works: the 12, with their types;
- every multi-member `title` and `container-title`;
- the `[[null]]` `issued` record;
- every record whose `issued`, `published-print` and `published-online` years disagree, or where one is absent;
- every ISSN and ISBN value and its shape (typed objects or strings, hyphenation);
- the 2 ORCID values and `authenticated-orcid` values;
- every affiliation shape;
- `created`, `deposited` and `indexed` shapes: date-time, timestamp, date-parts;
- every DOI's case and characters as returned.

Also report anything in the records that the 4G plan has not anticipated.

## C-D2: domain-engineer (shared core; variants `core` Scala 3 and `core212` Scala 2.12)

Freeze, as additive core contracts or helpers, with formulas, validation, Lefts and vector plans for both variants:
- **D-C1:** DOI normalization (`lexicalDoi`), `crossrefWorkId`, and collision handling (two lines with the same normalized DOI);
- **D-C2:** `crossref-author-name-v1`, the `rawName` rule for given plus family, family only (6 observed) and given only (defensive), the organization `name` (defensive), and the blank rules;
- the mention ID, and position versus `sequence`;
- **D-C3:** ISSN and ISBN in `Venue.externalIds` / `Work`, or counted loss. State the exact externalId shapes;
- **D-C4:** an ORCID SIA, with raw kept, https normalized, and `authenticated-orcid` never mapped to any identity strength;
- **D-C9:** the snapshot label.

Also state any core config change (expected: none) and the gates.

## C-H2: hadoop-engineer (modules/hadoop, Scala 3)

Produce the **frozen field-by-field mapping table** for `crossref-slice-v1`: every one of the 17 select keys plus nested author keys, mapped to a contract field, an assertion, a counted loss or a reject.

**The rules to freeze:**
- **D-C6:** title selection;
- **D-C8:** container-title selection and the disposition of additional values;
- the year rule: which date, `[[null]]`, absent and conflicting dates, **with no silent fallback**;
- **D-C7:** `sourceUpdatedAt`;
- authorless works: no invented mentions;
- `type` to `recordType`.

**Also give:**
- the bounded failure rules: every reject reason, and the INTEGRITY versus REJECT split;
- the `ScholarChainCrossref` counter catalog (at most 64) and the tally catalog (at most 128);
- the bounds;
- the source dispatch;
- the SOURCE_NORMALIZE evidence-class pin;
- the refusal tests for identifier and candidate runs bound to a Crossref run;
- the closed edit list, by file;
- the preservation plan, which must **reject label drift**, with the comparator's negative test (`next-slice-4g/09` §2).

## C-T2: test-engineer

Plan the independent expected values for the 28 kept records, from the frozen text only, with the hashes recorded before C3:
- the tool;
- the files;
- what each record must produce.

**Also plan:**
- the Crossref contract vectors (`tests/contracts/**`);
- the adversarial matrix, split into OBSERVED and DEFENSIVE cases;
- the label-drift-rejecting preservation check and its negative test;
- the re-targets of the CROSSREF-as-unsupported tests (4 specs, `next-slice-4g/06` §8).
