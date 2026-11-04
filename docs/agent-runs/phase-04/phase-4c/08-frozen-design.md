# Phase 4C frozen design (orchestrator)

This freezes the 4C design. It is built from `03` (domain), `04` (Hadoop), `05` (provisional rulings) and `07` (design review, REQUEST_CHANGES).

**Precedence.** Where this file differs from those records, **this file wins**. All rulings are inside B1 to B3, and none widens scope.

**Correction to `05` R5.** `05` says the sample has only `openalex` and `doi` under `ids`. That is wrong, and the record is kept unchanged. Records 2 to 5 carry `ids.mag` as **strings**, checked by the orchestrator. R5's conclusion still holds: there is no evidence of non-string IDs.

## 1. Contracts (domain-engineer, `core` and `core212`)

`03` sections 0 to 8 apply, with these changes:
- **`IdentifierNamespace` gains `openalex-ids-other`** (subject WORK only; `normalizedValue` always None).
- `SourcePath` keeps the grammar of `03` §4. An `ids` key that does not match it is not represented (see §3).
- `ScoreText` stays in the contract. A producer rejects instead of writing a score the grammar refuses (§3).
- No reserved-prefix change (RR5).

**C2, C3 and C4 mapped to fields.** Each row lists the namespace or kind, the subject or direction, and the source path.

| Gap | Namespace or kind | Subject or direction | Source path |
|---|---|---|---|
| C2 | `openalex-work` | WORK | `id`, `ids.openalex` |
| C2 | `doi` | WORK | `doi`, `ids.doi` |
| C2 | `mag`, `pmid`, `pmcid` | WORK | `ids.<key>` |
| C2 | `openalex-ids-other` | WORK | `ids.<key>` |
| C3 | `MENTION_INSTITUTION` | MentionId → `openalex:I…` | `authorships[i].institutions[j]` |
| C3 | `WORK_TOPIC` | WorkId → `openalex:T…` | `topics[k]` |
| C3 | `WORK_PRIMARY_TOPIC` | WorkId → `openalex:T…` | `primary_topic` |
| C3, provider-entity IDs | `openalex-institution` | INSTITUTION, or MENTION as a fallback | `authorships[i].institutions[j].id` |
| C3, provider-entity IDs | `ror` | INSTITUTION, or MENTION as a fallback | `authorships[i].institutions[j].ror` |
| C3, provider-entity IDs | `openalex-topic` | TOPIC, or WORK as a fallback | `topics[k].id`, `primary_topic.id` |
| C4 | `openalex-author` | MENTION | `authorships[i].author.id` |
| C4 | `orcid` | MENTION | `authorships[i].author.orcid`, `authorships[i].author.observed_orcids[m]`, `authorships[i].raw_orcid` |

**APIs:**
- the `SourceIdentifierAssertion` and `SourceAssociation` codecs, with `create` and `derive`;
- `StableIds.sourceIdentifierAssertionId`, `sourceAssociationId`, `openAlexWorkId`, `openAlexInstitutionId` and `openAlexTopicId`;
- `OpenAlexEntityId`;
- `SourceIdentifierNormalization.normalize`.

**Semantics:**
- Every assertion is provider-asserted only; `normalizedValue` is lexical.
- No ORCID or DOI is ever an identity, an anchor or a match.
- No winner is chosen among candidates.

## 2. Bounds (hadoop-engineer). All are explicit run parameters recorded in the manifest. Values are local and unevaluated.

`04` §2 applies, with these additions (**H1**):

| Bound | Default | Checked | Outcome |
|---|---|---|---|
| `maxAuthorsPerWork` | 5000 | Pre-count on the parsed tree, before any field is visited | Reject `TOO_MANY_AUTHORS` |
| `maxArrayMembers` | 1024 | Pre-count, before any field is visited. Applies to each `observed_orcids`, `raw_affiliation_strings`, `institutions` and `topics` array, and to the member count of `ids` | Reject `TOO_MANY_ARRAY_MEMBERS` |
| `maxAssertionsPerWork` | 25000 | Pre-count of candidate ID values (string-typed values at the ID paths of §1), before any `derive` | Reject `TOO_MANY_ASSERTIONS` |
| `maxAssociationsPerWork` | 25000 | Pre-count of institution members, topic members and `primary_topic` | Reject `TOO_MANY_ASSOCIATIONS` |
| `maxBundleBytes` | 4 MiB | Rendering goes into a bounded buffer that stops at `maxBundleBytes + 1` bytes; it never renders in full first | Reject `BUNDLE_TOO_LARGE` |

**Declared peak mapper memory for one record.** It is the sum of:
- the parse tree, bounded by `maxRecordBytes` and `maxJsonDepth`;
- at most `maxAssertionsPerWork + maxAssociationsPerWork` derived records;
- one render buffer of at most `maxBundleBytes + 1` bytes.

A module test runs one line at every bound together, under the module's test JVM heap, and shows that it completes with a typed result. This is evidence for the declared bound, not a proof.

## 3. Consolidated field table (M2 and M5; supersedes `04` §3 and its §7 reason list)

**Field classes:**
- **ID fields** produce assertion `rawValue`s. They are checked in this order:
  1. *blank*: core `Text.isBlank` gives no assertion and a tally;
  2. otherwise, any `Character.isISOControl` code point, an unpaired surrogate, or more than 512 UTF-16 units is reject `INVALID_TEXT`.

  So `"\t"` is blank, and `"0000-0002-1825-0097\n"` is rejected. The rejection is intended: it is a malformed provider value, made visible.
- **Text fields** are `title`, `raw_author_name`, `author.display_name`, `raw_affiliation_strings[*]` and the `display_name` of institutions and topics. Only U+0000 or an unpaired surrogate is reject `INVALID_TEXT`. Anything else that a core validator refuses is reject `SCHEMA_FAILURE`, as in J01.
- **Wrong JSON type** at any selected field, at any depth, is reject `MALFORMED_FIELD`. The `fieldPath` is built only from fixed names and indexes.

| Field | Missing or JSON null | Blank (ID class) | Valid but fails the provider grammar | Valid |
|---|---|---|---|---|
| `id` | Reject `MISSING_ID` | Reject `MISSING_ID` | Reject `INVALID_ANCHOR` (includes `fixture-openalex:*`, `http:`, a trailing slash, lower-case `w`) | `openAlexWorkId`; assertion `openalex-work` |
| `ids` | Tally | — | Not an object: `MALFORMED_FIELD`. A key outside the `SourcePath` key grammar: `MALFORMED_FIELD` | — |
| `ids.openalex` | Tally | Tally | Assertion, normalized None; tally | Assertion. If it differs from `id`: tally `IDS_OPENALEX_DIFFERS`; both kept |
| `doi`, `ids.doi` | Tally | Tally | Assertion, normalized None | Assertion `doi`, normalized (`lexicalDoi` plus `hasDoiShape`). The J01 R3 DOI rule then fills `WorkRecord.doi` |
| `ids.mag`, `ids.pmid`, `ids.pmcid` | Tally | Tally | — | Assertion, normalized None |
| other `ids.<key>` | Tally | Tally | — | Assertion `openalex-ids-other`, normalized None |
| `title` | Reject `MISSING_TITLE` | Reject `MISSING_TITLE` (also when `folded` is Left) | — | `title` raw, `normalizedTitle` folded |
| `display_name` | Tally | Tally | — | Not stored. Tally `TITLE_DISPLAY_NAME_DIFFERS` when it differs from the title |
| `type` | `recordType` None; tally | None; tally | — | `recordType` |
| `publication_year` | None; tally | — | A number whose text is not exactly 4 ASCII digits inside `Limits`: `INVALID_YEAR` | `year` |
| `authorships` | `[]`; tally `ZERO_AUTHOR_WORK` | — | A JSON null member: `MALFORMED_FIELD`, because `position` must equal the array index | `position` = index |
| `authorships[i].author` | Tally; no IDs, no display name | — | — | — |
| `author.id` | Tally; no assertion | Tally | Assertion `openalex-author`, normalized None. This covers sentinels, `null`/`deleted` markers, W-shaped and fixture IDs; tally | Assertion, normalized bare `A…` |
| `author.orcid`, `raw_orcid` | Tally | Tally | Assertion, normalized None; tally | Assertion, normalized bare iD |
| `author.observed_orcids` | Tally | — | — | One assertion per member. A null member: tally, skipped. More than one distinct normalized iD across the three ORCID paths: tally `MULTI_ORCID_CANDIDATE`; none chosen |
| `raw_author_name` | Fallback to `author.display_name`; tally `RAW_NAME_FALLBACK` | Fallback | — | `rawName` exact; `normalizedName` folded; `homonymSuffix` None. If neither name is usable: reject `BLANK_AUTHOR` |
| `raw_affiliation_strings` | `[]`; tally | A blank member: tally, omitted | — | `affiliationsRaw`. A null member: tally, omitted |
| `institutions` | `[]`; tally | — | — | A null member: tally, skipped (raw indexes kept) |
| `institutions[j].id` | No entity record and no association; tally | Tally | Assertion (subject MENTION), normalized None; no entity record and no association; tally `INSTITUTION_ID_NOT_NORMALIZED` | Assertion (subject INSTITUTION); association `MENTION_INSTITUTION` at element path `authorships[i].institutions[j]`, `sourceIndex` j, score null |
| `institutions[j].ror` | Tally | Tally | — | Assertion `ror`, subject INSTITUTION if the `id` normalized, otherwise MENTION; normalized None. Never in `externalIds` |
| `institutions[j].display_name` | No institution record; association kept; tally | Same | — | `institution-v1` record |
| `topics` | `[]`; tally | — | — | A null member: tally, skipped |
| `primary_topic` | Tally | — | — | — |
| `topics[k].id`, `primary_topic.id` | No record and no association; tally | Tally | Assertion (subject WORK), normalized None; no record and no association; tally `TOPIC_ID_NOT_NORMALIZED`, and `TOPIC_SCORE_DROPPED` if a score is present (L4) | Assertion (subject TOPIC); association `WORK_TOPIC` at `topics[k]` (`sourceIndex` k) or `WORK_PRIMARY_TOPIC` at `primary_topic` (`sourceIndex` None) |
| topic `display_name` | No topic record; association kept; tally | Same | — | `topic-v1` record |
| topic `score` | `score` null; tally | — | Number text longer than 64 characters, or outside the `ScoreText` grammar: `MALFORMED_FIELD` | Exact `WNumber` text, as a JSON string |
| `abstract_inverted_index` | — | — | — | Tally `ABSTRACT_NOT_PROCESSED`; not stored |
| `is_xpac` | — | — | Not a boolean: tally `XPAC_FLAG_UNREADABLE` | `true`: tally `XPAC_WORK`; the work is kept |
| Any other key, top level or nested | — | — | — | Tally `UNMAPPED_TOP_LEVEL_FIELD` or `UNMAPPED_NESTED_FIELD` |

**Fixed values:**
- `venueId`, `arxivId` and `abstractTextRef` are None.
- `sourceUrls` is `[]`.
- `AuthorMention.sourceAuthorIds` is `[]` (R2).
- `institution-v1` and `topic-v1` carry `externalIds` `[]` (R3).

**Provenance (M1):**
- **Works, mentions, assertions and associations**: `sources = [SourceRef(OPENALEX, snapshot, bare W)]`, producer `SourceNormalizeJob`, policyVersion `openalex-slice-v1`.
- **Institution and topic records**: `sources = []` with `sourcesPointer = associations-by-toId:<id>`, as for J01 venues. So one entity seen under many works gives byte-identical values that collapse.

**Reject precedence (M5 f).** Exactly one rule: the first failure in this order wins.
1. Line level: `RECORD_TOO_LARGE`, `BLANK_LINE`, `INVALID_ENCODING`, `JSON_TOO_DEEP`, `MALFORMED_JSON`, `NOT_A_JSON_OBJECT`.
2. Pre-count bounds: `TOO_MANY_AUTHORS`, `TOO_MANY_ARRAY_MEMBERS`, `TOO_MANY_ASSERTIONS`, `TOO_MANY_ASSOCIATIONS`.
3. Field visit in this order. Within each field the checks run wrong type (`MALFORMED_FIELD`), then text (`INVALID_TEXT`), then the field's own reason.
   - top level: `id` (`MISSING_ID`, `INVALID_ANCHOR`), `ids` and its members in document order, `title` (`MISSING_TITLE`), `display_name`, `type`, `publication_year` (`INVALID_YEAR`), `doi`;
   - `authorships` by index. In each: `author`, `author.id`, `author.orcid`, `author.observed_orcids`, `raw_orcid`, `raw_author_name` and its fallback (`BLANK_AUTHOR`), `raw_affiliation_strings`, then `institutions` by index (`id`, `ror`, `display_name`);
   - `primary_topic` (`id`, `display_name`, `score`);
   - `topics` by index;
   - `abstract_inverted_index`, `is_xpac`.
4. `SCHEMA_FAILURE` (contract `create`), then `BUNDLE_TOO_LARGE`.

**Reasons in `source-reject-v1`.** There are 19, closed: the four groups above. `INVALID_AUTHOR_ID`, `INVALID_INSTITUTION_ID`, `INVALID_TOPIC_ID` and `SCORE_MALFORMED` do not exist.

**Emission (L5).** A line emits `W|`, `I|` and `T|` values only after the whole bundle has passed every check. A rejected line emits only `R|` and its tallies.

## 4. Counters and tallies (M4)

**Counter budget.** Hadoop counters are limited to the following, about 55 user counters, plus Hadoop's own framework counters.

| Group | Counters |
|---|---|
| `ScholarChainIngest` | `INPUT`, `ACCEPTED`, `REJECTED`, `DUPLICATE`, `CONFLICT`, `MISSING_KEY`, `SCHEMA_FAILURE` |
| `ScholarChainOpenAlex` | `REJECT_<19 reasons>` |
| | `NO_FINAL_NEWLINE`, `MENTIONS` |
| | `ASSERTIONS_<11 namespaces>`, including `OPENALEX_INSTITUTION` and `OPENALEX_TOPIC` (L3) |
| | `ASSOCIATIONS_<3 kinds>` |
| | The 5 DOI outcomes |
| | `PUBLISHED_WORKS`, `PUBLISHED_MENTIONS`, `PUBLISHED_ASSERTIONS`, `PUBLISHED_ASSOCIATIONS`, `PUBLISHED_INSTITUTIONS`, `PUBLISHED_TOPICS` |
| | `CONFLICT_BUNDLES`, `INSTITUTION_VARIANT`, `TOPIC_VARIANT` |

**Rules:**
- Names are at most 64 characters and come only from code constants.
- A module test runs the run with the broadest coverage and asserts that the **total number of counters in the job report, framework counters included, is at most 110**. That keeps a margin under Hadoop's default limit, 120.

**Tallies.** Every other tally from the field table (the `FIELD_*` states per field, and the named tallies above) goes to a new output, **`field-tallies`**:
- Each map task sums its tallies in memory. The vocabulary is a fixed catalog of at most 128 names, each at most 64 characters.
- In cleanup, each task emits `F|<name>` with its partial count.
- The reducer sums each `F|` group as it streams, with constant memory. `F|` groups are exempt from the distinct-value buffer.
- The reducer writes one line per name: `{"tally":"<name>","count":<n>}`.
- Totals do not depend on the split size or the reducer count.

## 5. Outputs, duplicates and conflicts

`04` §4 applies, with these additions:
- the `field-tallies` output;
- I and T provenance per §3;
- RR6: I and T records seen only in conflicted works are published, and their pointer resolves only into `conflicts`. JOBS.md states this.

**Driver invariants:**
- `INPUT = ACCEPTED + REJECTED = plan.recordCount`.
- `ACCEPTED = Σ DOI outcomes = PUBLISHED_WORKS + CONFLICT_BUNDLES + DUPLICATE`.
- `REJECTED = Σ REJECT_*`.

## 6. Completion and gate

`04` §5 applies as designed: `source-run-completion-v1`, its file names, strict decoding, the finalization order, settle and withdrawal, the G6 foreign-final check, `openSource`, and the `open` guard (`SOURCE_GATE_REQUIRED`).

**Change to `openSource` rule 8 (L6).** The `rejects` line count is the sum over every listed `rejects/part-*` file. It is counted from the same bytes whose size and hash were verified.

**F6 re-proof.** G1 to G10 are re-proved for the source run as module tests, with no sleep and no race. G11 is documented only. test-engineer adds independent adversarial versions.

## 7. DBLP preservation proof (M3)

**P1. Hash equality** against `base.pre.sha256`. It is checked at the end of the hadoop-engineer step and again at the final integrated check, for every **pre-existing** file except these:
- `modules/hadoop`: `PublicationGate.scala` (additive) and `JOBS.md` (an added J02 section);
- `tests/adversarial/hadoop`: `HadoopTestWiringSpec.scala`. It is owned by test-engineer, and its only permitted change is new list entries for new spec files;
- `modules/core`: `Ids.scala` and `StableIds.scala` (additive), and the test files `03` §8 names (`Fixtures.scala`, `RecordContractSpec.scala`, `StableIdsSpec.scala`, `EnumSpec.scala`, `WireStrictSpec.scala`, `README.md`). Existing golden files and `id-vectors.synthetic.json` stay byte-identical.

**P2.** Every existing suite passes, and every `Dblp*AdversarialSpec` file is unmodified.

**P3.** The orchestrator reruns `tools/dblp-regression-runs.sh dblp-after-4c` after the last source change. A retained comparison script then checks it against `raw/dblp-baseline/`:
- equal bytes for every file under each job's `output/` and for `run-completion.json`;
- equal `run-manifest.json` and `run-outcome.json` after masking the fields `04` §6.3 names;
- the same RunIds.

## 8. Residual risks, carried into JOBS.md

From `07`:
- **RR1:** a work is rejected for any non-string ID. Only 5 real API records are evidence.
- **RR2:** a final name placed by any local writer cannot be told from this run's commit. The exists-then-rename race is carried.
- **RR3:** only `rejectedRecords` is cross-checked against output.
- **RR4:** the subject of a MENTION assertion is bound to its work only at rest.
- **RR5:** `sia1` and `sas1` are not reserved prefixes.
- **RR6:** I and T records from conflicted works point only into `conflicts`.
- **RR7:** lines that differ only in unselected fields count as DUPLICATE; the same ID spelled as a URL and as a bare ID gives a CONFLICT.
- **RR8:** DOI folding depends on the JDK's Unicode tables.
- **RR9:** job-configuration transport keys are not D4 keys.

From earlier records:
- **F7** (`05`, DBLP, Low).
- F5, R1 and R3 (4B2).
- G1 and G2.

## 9. Order of work

1. domain-engineer: contracts, then gate `c1-check` (`sbt check`, both variants).
2. test-engineer: contract vectors and a retained generator (`tests/contracts/**`).
3. hadoop-engineer: J02, then the focused gate, then the P1 check.
4. test-engineer: adversarial and G1 to G10 versions (`tests/adversarial/hadoop/**`), with exposing results retained.
5. Repairs.
6. The final integrated check.
7. The OpenAlex demonstration, and P3.
8. code-reviewer final review.
