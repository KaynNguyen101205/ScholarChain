# 4G-B: frozen design for Crossref J02 (`crossref-slice-v1`). Orchestrator consolidation; proposed for code-reviewer APPROVE

**Authority:**
- the human order `13`, with the resumption in `15`;
- `next-slice-4g/08` and `09`;
- the consults in `15`: C-DS2, C-D2, C-H2, C-T2.

**This record is self-contained.** The independent expected values (C2) and the contract vectors are written **from this text only**.

**Evidence base:** the 28 kept records of `datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl` (`0835aa50…28ea`), with its `meta.json` (`1af57d81…`) and `provenance.jsonl` (`0d931f36…`). `Ln` means line n of part-01.

**Labels used throughout:**
- **OBSERVED (count, lines):** seen in those records.
- **DEFENSIVE:** unobserved. A proposed rule, tested on synthetic spec-built lines only, and **never claimed validated on the acquired sample**.

**Not requested:** `subject`, `reference`, `funder`, `license`, `abstract` and `link` are "not requested" everywhere.

## 0. Decisions taken in this freeze (orchestrator, within the 4G-B authority; the human may override in §11)

| ID | Decision | Basis |
|---|---|---|
| F-1 | `WorkRecord.doi = Some(recordId)`, the normalized DOI. The 4C/4F `DoiOutcome` link inspection is **not** used for Crossref, because `DOI` is the record's own key | C-D2. Removes the 5 DOI-outcome counters C-H2 proposed |
| F-2 (D-C3) | **ISSN: counted loss** (`ISSN_NOT_STORED` per value). **ISBN: counted loss** (`ISBN_NOT_STORED` per value) | Which `container-title` member an ISSN belongs to is never stated (C-H2 A3), and a chapter's ISBN belongs to its book (U5). Storing either would assert an unverified association. The raw values stay recoverable from the hash-bound source line |
| F-3 (D-C8) | Venue = the **first non-blank `container-title` member**. Further members are counted (`CONTAINER_TITLE_EXTRA_MEMBER`) and not stored | **Known limitation:** OBSERVED 5 of 5 multi-member records have the series first (L16-L19, L26), so the venue is the series, not the book |
| F-4 | A new **CROSSREF-only `venues` named output** (venue-v1, names only, `externalIds` `[]`), so `WorkRecord.venueId` is never a dangling reference | C-H2 D6. Gated by OpenAlex byte identity (§9) |
| F-5 (D-C7) | `sourceUpdatedAt` equivalent = `deposited.date-time`. It is read, shape-checked and **counted, not persisted**: no core field holds it | C-H2 §5. Persisting it needs a later contract (§11) |
| F-6 | Affiliations go to `affiliationsRaw` only, with no institution-v1 record and no association | C-H2 D3. A name-derived entity would be a matching decision |
| F-7 | A DEFENSIVE ROR rule is shipped, clearly labelled, with synthetic tests only | C-H2 D4. OBSERVED 0 ROR |
| F-8 | The reject excerpt is suppressed when it contains a not-requested key name | C-H2 D7 |
| F-9 | Preservation uses an **orchestrator-owned strict comparator** with **no label normalization**. Negative tests must pass before any use (§9) | `next-slice-4g/09` §2. C-T2's separate pre-gate is not adopted: one mechanism, with an explicit negative-test gate |
| F-10 | The 3H single record is **not** a 4G-C acceptance input | C-H2 §5, C-T2 |

## 1. Core contracts and helpers (domain-engineer; shared source, `core` Scala 3 and `core212` Scala 2.12)

New file `modules/core/src/main/scala/scholarchain/domain/CrossrefContract.scala`, plus one addition to `StableIds.scala`. No schema version changes. No config change.

### D-C1: `CrossrefDoi.recordId(raw: String): Either[Vector[ValidationError], String]`

Each step is tried in order. Every Left is at path `$`, and no message echoes the input.

1. null, or an unpaired surrogate: Left.
2. `Text.isToken(raw)` must hold: no whitespace or control characters anywhere, at most 512 characters. This is stricter than `lexicalDoi`, which trims. DEFENSIVE.
3. `TextNormalization.lexicalDoi(raw)` must report **no wrapper**: no URL or `doi:` prefix. DEFENSIVE.
4. `hasDoiShape` must hold.
5. The result is `lexical.normalized` (NFC, then `toLowerCase(Locale.ROOT)`, then NFC). It must still be a token, so a case-mapping growth past 512 gives a Left.

**OBSERVED:** 28 of 28 returned DOIs are already lowercase, bare ASCII tokens. On every line the result equals the raw value. Case folding, NFC and every Left path are DEFENSIVE.

**`StableIds.crossrefWorkId(raw) = CrossrefDoi.recordId(raw).flatMap(StableIds.workId(SourceType.Crossref, _))`**, giving `crossref:<recordId>`. There is no new hash and no new prefix.

**Binding invariants:**
- `SourceRef(CROSSREF, snapshot, recordId)`;
- `WorkRecord.sourceRecordId = recordId`;
- `WorkRecord.doi = Some(recordId)` (F-1);
- the DOI SIA: WORK subject, `sourcePath "DOI"`, `rawValue` the DOI **as returned**, and `normalizedValue` from `SourceIdentifierNormalization`, with `normalize(Doi, raw) == Some(recordId(raw))` whenever Right.

### D-C2: `CrossrefAuthorName.derive(given: Option[String], family: Option[String], name: Option[String])`

Version `crossref-author-name-v1`. It returns `(rawName, normalizedName, basis, nameIgnored)` or a Left.

**What counts as present:**
- A part is **present** when it is `Some(s)`, `s` is well formed, and `TextNormalization.canonical(s)` is Right, so not blank.
- `Some(null)` or an unpaired surrogate gives a Left at that part's path.
- A blank part counts as absent.

| Case | `rawName` | `basis` | Evidence |
|---|---|---|---|
| Given and family present | `given + " " + family` (one U+0020) | `GIVEN_FAMILY` | OBSERVED 41 |
| Family only | `family` | `FAMILY_ONLY` | OBSERVED 6: L22 positions 0-4, L26 position 0 |
| Given only | `given` | `GIVEN_ONLY` | DEFENSIVE |
| `name` only, with no person part present | `name` | `ORGANIZATION_NAME` | DEFENSIVE (OBSERVED 0) |
| None present | Left at `$`, which hadoop turns into reject `BLANK_AUTHOR` | — | DEFENSIVE |

- Parts are used **exactly as returned**: no trim, NFC, reordering or splitting. "Vougiouklis Pavlos" (L26) stays as it is.
- `nameIgnored` = `name` is present together with a person part. DEFENSIVE.
- `normalizedName = TextNormalization.folded(rawName)`.
- `basis` is a sealed class with case objects, not a Scala 3 `enum`.
- OBSERVED: the 4 non-ASCII names (L9 position 0; L27 positions 1, 3 and 21) are NFC and kept byte-exact.

### Mention identity, position and `sequence`

- **The formula is unchanged:** `mnt1:H("scholarchain.author-mention","v1", workId, position, rawName)`.
- **`position`** is the 0-based **array index** in `author[]`.
- **`sequence` is never an input,** and never reorders or filters authors. OBSERVED: L26's only author is `additional` at position 0, with no `first`.
- `sourceAuthorIds = []`. The ORCID goes to an SIA only.

### D-C4: ORCID

The existing source-identifier-assertion-v1 is used unchanged. The assertion is on the MENTION, `sourcePath author[i].ORCID`, with the raw value kept.
- `https://orcid.org/<iD>` or a bare checksum-valid iD is normalized to the bare iD. OBSERVED 2, at L27 positions 0 and 2.
- Any other form keeps `normalizedValue` null and is counted. DEFENSIVE.

**`authenticated-orcid` is never mapped** to any field, assertion, identity strength, ExternalId, AnchorKey or ResearcherId. It is counted only. OBSERVED: key present 2, value `true` 0.

### D-C9: snapshot and batch

- `SourceRef.snapshot = "crossref-doi-cohort-2026-11-04"`. The batch ID `crossref-doi-cohort-2026-11-04-b1` appears in **no** J02 output.
- New predicate `CrossrefSnapshot.problem(label)`: None only for `crossref-doi-cohort-` followed by `[0-9]{4}-[0-9]{2}-[0-9]{2}`. A `-b<digits>` suffix gives "is a batch ID, not a snapshot label".
- The snapshot is part of the `sia1` preimage only, not of WorkId or MentionId.

**Removed from the earlier proposal (F-2):** the `CrossrefIssn` helper and `ExternalId.IssnNamespace` are **not** added in 4G.

## 2. Field mapping (hadoop-engineer; `CrossrefWorkAssembler`, policy `crossref-slice-v1`)

**Classes of handling:**
- A **stored** field with the wrong JSON type is reject `MALFORMED_FIELD`.
- A **read-only** field with the wrong type is the tally `NOT_STORED_FIELD_UNREADABLE`, never a reject.
- On any text field, U+0000 or an unpaired surrogate is reject `INVALID_TEXT`.

Fields are visited in the fixed order of §4.

| Key | Evidence | Rule |
|---|---|---|
| `DOI` | OBSERVED 28 | `workId = crossrefWorkId(raw)`, and the D-C1 invariants. Absent: `MISSING_ID` and the counter `MISSING_KEY`. Helper Left: `INVALID_ANCHOR`. Tally `DOI_RAW_DIFFERS_FROM_NORMALIZED` (OBSERVED 0) |
| `title` | OBSERVED 28: arrays of exactly 1 non-blank string | `title` = the first non-blank member, **raw**, with **no entity or markup decoding**: L22's `&amp;#x2019;` and L9's `2 k -AryExponentiation` stay verbatim. `normalizedTitle = folded`. No non-blank member: reject `MISSING_TITLE`, with no fallback. Further non-blank members: `TITLE_EXTRA_MEMBER`. Null or blank members: `NULL_MEMBER_TITLE` / `BLANK_MEMBER_TITLE`. All DEFENSIVE |
| `container-title` | OBSERVED: 22 present (17 with 1 member, 5 with 2), 6 absent | F-3. Venue: `name` raw, `normalizedName` folded, `venueId = venueIdFromName(CROSSREF, folded)`, `venueType` None, `externalIds` `[]`, provenance `sources=[]` with `sourcesPointer works-by-venueId:<id>`. `WorkRecord.venueId` is set to it. Absent: venueId None and `FIELD_MISSING_CONTAINER_TITLE` (OBSERVED 6). Null: `FIELD_NULL_*`. All blank: `FIELD_BLANK_CONTAINER_TITLE`. Further members: `CONTAINER_TITLE_EXTRA_MEMBER` (OBSERVED 5). Double spaces stay raw and collapse in `folded` (OBSERVED: L24, L25) |
| `author` | OBSERVED: 16 present (47 authors), 12 absent | Mentions in array order (§1). Absent, null or `[]`: `authors=[]`, tally `ZERO_AUTHOR_WORK`, counter `AUTHORLESS_WORKS`, **no invented mention** (OBSERVED 12 absent; null and `[]` DEFENSIVE). Not an array, or a member that is not an object: `MALFORMED_FIELD` |
| `issued` | OBSERVED: 27 integer years, 1 `[[null]]` (L21) | The year rule, §3 |
| `type` | OBSERVED: book-chapter 12, book 6, proceedings-article 6, reference-book 3, journal-article 1 | `recordType` copied raw. An unknown value is kept (DEFENSIVE) |
| `published-print` | OBSERVED: 26 present, absent on L21 and L27 | Not stored. Year compared with `issued`: `YEAR_CONFLICT_PUBLISHED_PRINT` (OBSERVED 0). Missing: `FIELD_MISSING_PUBLISHED_PRINT` |
| `published-online` | OBSERVED: 6 present (L3-L6, L12, L27) | Not stored. `YEAR_CONFLICT_PUBLISHED_ONLINE` (OBSERVED 4: L3-L6). Missing: `FIELD_MISSING_PUBLISHED_ONLINE` |
| `deposited` | OBSERVED 28 | F-5: `date-time` read and counted as `NOT_STORED_FIELD`. Unreadable: `NOT_STORED_FIELD_UNREADABLE` |
| `created`, `indexed`, `member`, `prefix`, `publisher`, `is-referenced-by-count` | OBSERVED 28 each | Not stored, counted as `NOT_STORED_FIELD`. Missing or unreadable tallies |
| `ISSN` | OBSERVED: 9 records, 16 values, hyphenated strings | F-2: `ISSN_NOT_STORED` per value. Missing: `FIELD_MISSING_ISSN`. Null and blank member tallies |
| `ISBN` | OBSERVED: 20 records, 38 values, 13-digit strings | F-2: `ISBN_NOT_STORED` per value. Missing: `FIELD_MISSING_ISBN` |
| `subject`, `reference`, `funder`, `license`, `abstract`, `link` | **not requested** (0 in the sample) | If present: `<KEY>_NOT_PROCESSED`. Never decoded or stored. Excerpt suppressed (F-8). DEFENSIVE |
| any other top-level key | OBSERVED 0 | `UNMAPPED_TOP_LEVEL_FIELD` |

**Author sub-keys:**

| Key | Evidence | Rule |
|---|---|---|
| `given`, `family`, `name` | OBSERVED: given 41, family 47, name 0 | D-C2. Helper Left: reject `BLANK_AUTHOR`; the author is never skipped. Tallies: `NAME_PARTS_NOT_STORED` (OBSERVED 41), `FAMILY_ONLY_NAME` (OBSERVED 6), `GIVEN_ONLY_NAME`, `ORGANIZATION_NAME_AUTHOR` and `NAME_WITH_GIVEN_OR_FAMILY` (the last three DEFENSIVE) |
| `sequence` | OBSERVED: 15 first (all at index 0), 32 additional | `SEQUENCE_NOT_STORED` (OBSERVED 47); `NO_FIRST_SEQUENCE_AUTHOR` (OBSERVED 1, L26). DEFENSIVE: `MULTIPLE_FIRST_SEQUENCE`, `FIRST_SEQUENCE_NOT_AT_POSITION_0`, `SEQUENCE_UNKNOWN_VALUE`, `FIELD_MISSING_SEQUENCE` |
| `affiliation` | OBSERVED: 22 entries of `{name}` (L27), 25 `[]` | F-6: `affiliationsRaw` = the names in order. Null member: `NULL_MEMBER_AFFILIATION`, omitted. Missing, null or blank name: tally, and the entry is omitted |
| `affiliation[k].id` | OBSERVED 0 | F-7, DEFENSIVE: each `id[m]` with `id-type` exactly `ROR` and a string `id` gives an SIA `ror` on the MENTION at `author[i].affiliation[k].id[m].id`, with `normalizedValue` None. Other types: `AFFILIATION_ID_OTHER_TYPE` |
| `ORCID` | OBSERVED 2 | D-C4. Non-normalizable: `ORCID_NOT_NORMALIZED` (DEFENSIVE) |
| `authenticated-orcid` | OBSERVED: present 2, `false` 2 | Tallies only: `AUTHENTICATED_ORCID_FALSE` (OBSERVED 2). DEFENSIVE: `_TRUE`, `_UNREADABLE`, `_WITHOUT_ORCID`. Never rejects, never mapped |
| `role` | OBSERVED 47, each `[{vocabulary:"crossref", role:"author"}]` (U7) | `ROLE_NOT_STORED` (OBSERVED 47). Another entry: `ROLE_NOT_AUTHOR`, and the mention is kept (DEFENSIVE) |
| any other author key | OBSERVED 0 | `UNMAPPED_NESTED_FIELD` |

**Fixed values:** `arxivId` None; `abstractTextRef` None; `sourceUrls` `[]`; `homonymSuffix` None.

## 3. The year rule (D-C6), with no fallback

- **Source:** `year` comes **only** from `issued.date-parts[0][0]`.
  - An integer of 4 ASCII digits within 1000-9999 gives `Some`.
  - Any other integer, a string or a float is reject `INVALID_YEAR` / `MALFORMED_FIELD` (DEFENSIVE).
- **`[[null]]`:** None, with `ISSUED_YEAR_NULL` (OBSERVED 1, L21). **There is no fallback:** not to `published-*`, not to `created` (2003), and not to the "2002" inside the DOI.
- **`issued` absent or null:** None, with `FIELD_MISSING_ISSUED` / `FIELD_NULL_ISSUED` (DEFENSIVE).
- **Precision:** a month or day present gives `ISSUED_DATE_PRECISION_DROPPED` (OBSERVED 2: L23, L27).
- **More than one inner array:** `ISSUED_EXTRA_DATE_PARTS`. The year is still `[0][0]` (DEFENSIVE).
- **Conflicts are tallied, never resolved:** `YEAR_CONFLICT_PUBLISHED_PRINT` and `YEAR_CONFLICT_PUBLISHED_ONLINE`.
- **The discriminating DEFENSIVE case:** year None while a `published-*` year exists gives `YEAR_ONLY_IN_PUBLISHED_DATES`, and **still no year**.
- **Counters:** `YEAR_POPULATED` + `YEAR_ABSENT` = `ACCEPTED`.

## 4. Collisions, the visit order, and bounded failure

**Collisions** (D-C1, DEFENSIVE; OBSERVED 0 across 28 distinct DOIs). One normalized DOI means one `W|crossref:<recordId>` group:
- **Byte-equal bundles:** one is published, and the others count `DUPLICATE`.
- **Differing bundles,** for example a raw-case variant: every one goes to `conflicts`, nothing of that work is published, the group counts `CONFLICT`, `CONFLICT_BUNDLES` counts the bundles, and no winner is chosen.

**Venue groups:** `V|<venueId>`. Each distinct venue line is published. More than one distinct line in a group is `VENUE_VARIANT`. No `DUPLICATE` is counted.

**Reject reasons:** `source-reject-v1` is unchanged (its 19 existing reasons, `SourceRejectReason`). Reject fields: `source = CROSSREF`; `key` = the raw DOI when it is well formed and at most 512 characters; `excerpt` per F-8.

**Precedence:**
1. **Line-level:** RECORD_TOO_LARGE, BLANK_LINE, INVALID_ENCODING, JSON_TOO_DEEP, MALFORMED_JSON (duplicate keys included), NOT_A_JSON_OBJECT.
2. **Pre-count:**
   - `TOO_MANY_AUTHORS`;
   - `TOO_MANY_ARRAY_MEMBERS`: `title`, `container-title`, `ISSN`, `ISBN`, `issued.date-parts`, and each author's `affiliation`, `role` and `affiliation[k].id`;
   - `TOO_MANY_ASSERTIONS`: the DOI plus ORCIDs plus ROR ids.
3. **Field visit,** in this fixed order:
   - DOI, title, container-title, type, issued;
   - published-print, published-online, created, deposited, indexed, member, prefix, publisher, is-referenced-by-count, ISSN, ISBN;
   - author by index: given, family, name, sequence, ORCID, authenticated-orcid, affiliation by index (name, id), role;
   - the not-requested keys;
   - unmapped keys.

   Within a field: wrong type, then invalid text, then the field's own reason.
4. **Contract and bundle:** SCHEMA_FAILURE, then BUNDLE_TOO_LARGE.

**Outcome classes:**

| Class | When | Effect |
|---|---|---|
| REJECT | one line's content | a reject line and a counter; the run continues |
| Tally | missing, null, blank, unstored or conflicting state | `field-tallies` only |
| REFUSED, before any write | the source is not in {OPENALEX, CROSSREF} (`UNSUPPORTED_SOURCE`), or the existing parameter, label, evidence-class, input-bound or framing refusals | nothing written |
| FAILED, J02 integrity | `PLAN_RECORD_MISMATCH`, `INPUT_CHANGED`, a broken §5 invariant, an assertion namespace outside {doi, orcid, ror} in a Crossref bundle, an unknown tally name, a repeated assertion ID, or a missing or unknown source job key | nothing published |

No new J02 integrity kind is added.

**Bounds:** `SourceBounds.design` is reused unchanged.

| Measure | OBSERVED maximum | Bound |
|---|---|---|
| Line length | 7,111 B | `maxRecordBytes` 1 MiB |
| Authors per work | 22 | 5,000 |
| Array members | 22 | 1,024 |
| JSON depth | 5 | 64 |
| Assertions per work | 3 | 25,000 |
| Input | 29,311 B | 32 MiB |

## 5. Catalogs, frozen literally (C2 uses these names; it must not take them from JOBS.md)

### Counters: 42, at most 64

**Group `ScholarChainIngest` (7):** INPUT, ACCEPTED, REJECTED, DUPLICATE, CONFLICT, MISSING_KEY, SCHEMA_FAILURE.

**Group `ScholarChainCrossref` (35):**
- `REJECT_<reason>` for each of the 19 existing `source-reject-v1` reasons (19);
- NO_FINAL_NEWLINE, MENTIONS;
- ASSERTIONS_DOI, ASSERTIONS_ORCID, ASSERTIONS_ROR;
- YEAR_POPULATED, YEAR_ABSENT;
- VENUE_POPULATED, VENUE_ABSENT;
- AUTHORLESS_WORKS;
- PUBLISHED_WORKS, PUBLISHED_MENTIONS, PUBLISHED_ASSERTIONS, PUBLISHED_VENUES;
- CONFLICT_BUNDLES, VENUE_VARIANT.

**Driver invariants:**
- INPUT = ACCEPTED + REJECTED, equal to the plan's line count;
- REJECTED = the sum of `REJECT_*`;
- ACCEPTED = YEAR_POPULATED + YEAR_ABSENT = VENUE_POPULATED + VENUE_ABSENT;
- ASSERTIONS_DOI = ACCEPTED.

### Tallies (`CrossrefFieldTally`): 106, at most 128, each at most 64 characters

- **`FIELD_MISSING_<X>` and `FIELD_NULL_<X>` (46)** for X in: CONTAINER_TITLE, AUTHOR, ISSUED, TYPE, PUBLISHED_PRINT, PUBLISHED_ONLINE, CREATED, DEPOSITED, INDEXED, MEMBER, PREFIX, PUBLISHER, ISSN, ISBN, IS_REFERENCED_BY_COUNT, GIVEN, FAMILY, SEQUENCE, AFFILIATION, ROLE, ORCID, AUTHENTICATED_ORCID, AFFILIATION_NAME.
- **FIELD_NULL_NAME (1).**
- **`FIELD_BLANK_<X>` (9)** for X in: CONTAINER_TITLE, TYPE, GIVEN, FAMILY, NAME, SEQUENCE, ORCID, AFFILIATION_NAME, AFFILIATION_ID.
- **Member tallies (9):** NULL_MEMBER_TITLE, BLANK_MEMBER_TITLE, NULL_MEMBER_CONTAINER_TITLE, BLANK_MEMBER_CONTAINER_TITLE, NULL_MEMBER_ISSN, BLANK_MEMBER_ISSN, NULL_MEMBER_ISBN, BLANK_MEMBER_ISBN, NULL_MEMBER_AFFILIATION.
- **Named (41):**
  - DOI_RAW_DIFFERS_FROM_NORMALIZED, TITLE_EXTRA_MEMBER, CONTAINER_TITLE_EXTRA_MEMBER;
  - ISSUED_YEAR_NULL, ISSUED_DATE_PRECISION_DROPPED, ISSUED_EXTRA_DATE_PARTS, YEAR_CONFLICT_PUBLISHED_PRINT, YEAR_CONFLICT_PUBLISHED_ONLINE, YEAR_ONLY_IN_PUBLISHED_DATES;
  - NOT_STORED_FIELD, NOT_STORED_FIELD_UNREADABLE, ISBN_NOT_STORED, ISSN_NOT_STORED;
  - ZERO_AUTHOR_WORK, FAMILY_ONLY_NAME, GIVEN_ONLY_NAME, ORGANIZATION_NAME_AUTHOR, NAME_WITH_GIVEN_OR_FAMILY, NAME_PARTS_NOT_STORED;
  - SEQUENCE_NOT_STORED, SEQUENCE_UNKNOWN_VALUE, NO_FIRST_SEQUENCE_AUTHOR, MULTIPLE_FIRST_SEQUENCE, FIRST_SEQUENCE_NOT_AT_POSITION_0;
  - ORCID_NOT_NORMALIZED, AUTHENTICATED_ORCID_TRUE, AUTHENTICATED_ORCID_FALSE, AUTHENTICATED_ORCID_UNREADABLE, AUTHENTICATED_ORCID_WITHOUT_ORCID;
  - ROLE_NOT_STORED, ROLE_NOT_AUTHOR, AFFILIATION_ID_OTHER_TYPE;
  - UNMAPPED_TOP_LEVEL_FIELD, UNMAPPED_NESTED_FIELD;
  - SUBJECT_NOT_PROCESSED, REFERENCE_NOT_PROCESSED, FUNDER_NOT_PROCESSED, LICENSE_NOT_PROCESSED, ABSTRACT_NOT_PROCESSED, LINK_NOT_PROCESSED;
  - REJECT_EXCERPT_SUPPRESSED.

**The OpenAlex counter and tally catalogs are byte-unchanged,** pinned by an exact-list test.

## 6. Source dispatch, outputs and the downstream barrier (hadoop)

**Dispatch:**
- `checkParameters` accepts {OPENALEX, CROSSREF}. Anything else is `UNSUPPORTED_SOURCE`.
- A new job key, `scholarchain.source.type`, carries the source.
- The mapper picks `OpenAlexWorkAssembler` or `CrossrefWorkAssembler`. A missing or unknown key is FAILED.
- The reducer and the driver use the per-source catalogs.
- The run manifest's `policyVersion` comes from the source: `openalex-slice-v1` or `crossref-slice-v1`.

**Outputs:** OPENALEX's named outputs are **unchanged**. CROSSREF uses the same set plus `venues` (F-4). It emits no associations; the output stays empty.

**Gates:**
- `openSource` accepts {OPENALEX, CROSSREF}. Any other source is `WRONG_SOURCE` with no read.
- **`openSourceEvidence` stays OpenAlex-only.** That is the downstream barrier.

**The evidence-class pin:** the SOURCE_NORMALIZE accepted set at `IdentifierPublication.scala:95` becomes the explicit `Set(REAL_API_SAMPLE, SYNTHETIC)`. The candidate reader inherits it. No new class is added.

**Refusal tests** (hadoop, C3). **Crossref downstream integration is out of scope.**

| Test | Case | Expected |
|---|---|---|
| T-R1 | J03 bound to a committed, SUCCEEDED Crossref J02 run as SOURCE_NORMALIZE | REFUSED `UPSTREAM_REFUSED`, detail naming `WRONG_SOURCE`. The Crossref run's bytes are unchanged |
| T-R2 | A J05/J06 candidate run with a Crossref source | REFUSED. `reopenUpstreams` refuses a completion that names a Crossref source |
| T-R3 | The same with a SYNTHETIC Crossref run | Same result: the barrier is the source, not the evidence class |
| T-R4 | A forged OPENALEX completion and outcome over Crossref records | J03 FAILED INTEGRITY `UPSTREAM_SOURCE_MISMATCH` |
| T-R5 | The pin | Equal to {REAL_API_SAMPLE, SYNTHETIC} for the identifier and the candidate readers |
| T-R6 | The gate matrix | CROSSREF run opened as CROSSREF: accepted. Opened as OPENALEX: `WRONG_SOURCE`. OPENALEX run opened as CROSSREF: `WRONG_SOURCE` after the read. OPENCITATIONS: `WRONG_SOURCE` with no read |
| T-R7 | Mislabelled real files | CROSSREF over the OpenAlex api-pilot file: 5 rejects `MISSING_ID`. OPENALEX over part-01: 28 rejects `MISSING_ID` |
| Invariance | Flip `authenticated-orcid` between true, false and absent | No record byte changes; only the tallies |
| Sentinel | A not-requested sentinel string | Appears in no output byte, rejects included |

## 7. Independent expected values and contract vectors (test-engineer)

**C1 contract vectors** (`tests/contracts/**`, against `core`):
- generator `tools/gen_crossref_source_vectors.py`, standalone;
- `crossref-source-vectors.independent.json`;
- `CrossrefSourceContractSpec.scala`, which pins the vector file's SHA-256.

**Vector groups:**
- (a) `recordId`: the 28 OBSERVED DOIs, plus the DEFENSIVE forms: case, wrappers, whitespace, blank, 513 characters, `İ`;
- (b) `crossrefWorkId`, including a DEFENSIVE case-only collision pair;
- (c) `crossref-author-name-v1`: 41 + 6 OBSERVED, plus the DEFENSIVE cases;
- (d) the mention IDs of the 47 OBSERVED authors, with position = index, L26 included;
- (e) the SIA preimages with source CROSSREF and snapshot `crossref-doi-cohort-2026-11-04`: 28 DOIs and 2 ORCIDs;
- (f) the snapshot predicate.

The vectors' SHA-256 is recorded before they are compared with the C1 code. `core212` is covered by domain-engineer's shared-source module tests, which assert the same values.

**C2 expected values:**
- **Tool:** `tests/adversarial/hadoop/tools/expected_crossref_demo.py`. Standard library only, `python3 -I -B`, with `--check`.
- **Inputs:** part-01 and **this record** only, whose path and SHA-256 are recorded. Nothing under `modules/`. **No interpreter or unicodedata version is embedded.**
- **Output:** `tests/adversarial/hadoop/src/test/resources/expected/crossref-demo.expected.json`, holding:
  - the per-named-output line multisets, with the run ID masked;
  - every counter and tally of §5, exact;
  - an `interpretations[]` entry for any reading this text leaves open.
- **Recording:** the tool's, the expected file's and this record's SHA-256 go into an orchestrator gate **before C3 starts**.
- **Prediction, not a fact:** reading the 28 records, the consults expect **0 rejects**. C2 must derive this independently.

**C4 adversarial matrix:**
- **OBSERVED anchors** (asserted on the real-sample run): authorless works; family-only names; L26's `additional` at position 0; L21 `[[null]]`; L3-L6 date conflicts; date precision; series-first container-title; the 6 absent venues; ISBN and ISSN counted loss and ISBNs shared between a book and its chapters; the 2 ORCIDs with `false`; affiliation shapes; NFC non-ASCII names; the undecoded entity in L22; double spaces; equal titles (L1, L7); `role`; no year taken from DOI text; the not-stored fields.
- **DEFENSIVE, synthetic lines only:**
  - DOI forms and collisions;
  - title arrays (multi-member, empty, blank, null);
  - organization, given-only and all-blank authors;
  - missing, duplicate-`first` and unknown `sequence`;
  - ORCID forms and `authenticated-orcid: true`;
  - ROR shapes;
  - **`[[null]]` with a `published-print` year present, which must give no year**;
  - other year shapes;
  - `deposited` shapes;
  - not-requested keys with a sentinel;
  - unexpected keys;
  - Unicode (NFD, astral, lone surrogate, duplicate keys);
  - the inherited J02 framing suite under CROSSREF;
  - mislabelled sources;
  - the gate matrix;
  - catalog sizes;
  - provenance on every record: DOI, run ID, `crossref-slice-v1`, and the snapshot, never the batch ID.

**Re-targets to OPENCITATIONS:**
- hadoop: `SourceFinalizationSpec.scala:126` and `SourceGateSpec.scala:88-91`. `SourceGateSpec.scala:111` is kept.
- test-engineer: `SourceLineAdversarialSpec.scala:227-232`, and `SourcePublicationAdversarialSpec.scala:294`, keeping "no read", plus a new case: CROSSREF against an OpenAlex run gives WRONG_SOURCE after the read.
- Plus a loop over `SourceType.values` minus {OPENALEX, CROSSREF}, asserting each is refused.

## 8. Exact edit scope (closed list for 4G-C; every other tracked file stays byte-identical)

| Owner | Existing files | New files |
|---|---|---|
| domain-engineer (C1) | `modules/core/src/main/scala/scholarchain/domain/StableIds.scala`: add `crossrefWorkId` and one scaladoc formula line | `CrossrefContract.scala` (`CrossrefDoi`, `CrossrefAuthorName` with its basis, `CrossrefSnapshot`); `src/test/scala/scholarchain/domain/CrossrefContractSpec.scala`; `src/test/resources/domain/crossref-contract-vectors.synthetic.json`; `modules/core/tools/gen_crossref_vectors.py` |
| test-engineer (C1, C2, C4) | `SourceLineAdversarialSpec.scala`, `SourcePublicationAdversarialSpec.scala` (re-targets), `HadoopTestWiringSpec.scala` (list entries) | the §7 contract trio; `expected_crossref_demo.py`; `crossref-demo.expected.json`; `CrossrefDemoAdversarialSpec.scala`; the Crossref adversarial specs |
| hadoop-engineer (C3) | `SourceNormalizeJob.scala` (job key, dispatch, `venues`, per-source catalogs, V groups); `SourceCounters.scala` (Crossref catalogs; the OpenAlex default unchanged); `SourcePipeline.scala` (:208-221, :386, :400, :406-412, :631); `PublicationGate.scala` (:665-666 only); `IdentifierPublication.scala` (:95 only); `SourceFinalizationSpec.scala` and `SourceGateSpec.scala` (re-targets); `modules/hadoop/JOBS.md` (the J02 sections only: the intro at :362, `openSource` rule 1 at :602, and a new Crossref subsection); optionally the `LocalSourceRunner` usage text | `CrossrefWorkAssembly.scala` (constants, the assembler, a sealed `CrossrefOutcome`, excerpt suppression); specs `CrossrefFieldRulesSpec`, `CrossrefTrackedInputsSpec`, `CrossrefCounterBudgetSpec`, `CrossrefDispatchSpec`, `CrossrefDownstreamRefusalSpec`, `SourceEvidencePinSpec`, `CrossrefDeterminismSpec`, `CrossrefSentinelSpec`, `CrossrefTestSupport` |
| orchestrator (C0, C5) | — | `phase-4g/tools/`: 4G copies of `regression-runs.sh` and `candidate-demo.sh` with the base pinned; `compare-strict.py` (§9); its negative self-test; a Crossref run script |

**Unchanged and hash-checked:**
- `OpenAlexWorkAssembly.scala`, `SourceBundle.scala`, `SourcePublication.scala`;
- every DBLP, Identifier and Candidate file except the one pin line;
- `datasets/**`: the capture tooling at its approved hashes and the samples;
- the build;
- `modules/spark`;
- the ER policy.

## 9. Preservation (supersedes `next-slice-4g/05` §4.5 and §7; follows `09` §2: label drift is rejected, never normalized)

- **C0, before any 4G-C source edit:** fresh baselines with the 4G copies of `regression-runs.sh` and `candidate-demo.sh`.
- **The strict comparator** `phase-4g/tools/compare-strict.py` is derived from the 4F tool with:
  - **no label substitution** at any field;
  - no compressed-counter mask;
  - no allowed new counters;
  - the fixture rule off.

  Only per-tree-verified hashes, the environment masks and the run-root path label are masked.
- **Negative self-test, before any use,** with the tool and fixture hashes recorded:

  | Case | Change | Expected |
  |---|---|---|
  | n1 | `dblp-slice-v2` to `dblp-slice-v1` at `DblpExtractJob/works provenance.policyVersion` | strict exit 1. The 4F tool on the same pair exits 0, as a control that demonstrates the hazard |
  | n2 | `run-manifest.json` `policyVersion` changed | exit 1 |
  | n3 | one OpenAlex works line `openalex-slice-v1` to `crossref-slice-v1` | exit 1 |
  | n4 | `originPolicyVersion` changed in identifier observations | exit 1 |
  | n5 | counter group `ScholarChainOpenAlex` renamed | exit 1 |
  | positive | an identical copy | exit 0 |

- **After C3:** baseline against after, with **0 problems**, over real-r1/r2, fixture-r1/r2, identifier-r1/r2 and the candidate demo. **openalex-r1/r2 must be byte-identical,** including outputs, manifest, counters, tallies and completion. **No label difference is allowed anywhere.**
- **Pins:**
  - `expected_openalex_demo.py --check`, `identifier-demo.expected.json`, the candidate expectations and the 4F `dblp-types-*` files: all unchanged;
  - the OpenAlex catalogs as an exact list.
- **Crossref runs:** R=1 and R=2 output multisets equal, with the run ID masked (`phase-4f/56` §2.1 wording); a same-tree rerun equal; **0 differences** against C2.

## 10. Proposed 4G-C work order (executable after human authorization)

Conventions:
- unique, hash-bracketed gates under `modules/hadoop/target/4g/c*`;
- sbt only through the offline wrapper;
- failed gates kept;
- no network, no cache, no `datasets/**` change;
- no staging, commit, push or cleanup.

| Step | Owner | Work | Gate |
|---|---|---|---|
| C0 | orchestrator | Baselines; the strict comparator and its negative self-test (§9); record the tool and fixture hashes | Self-test passes: n1-n5 exit 1, positive exit 0, and the 4F control on n1 exits 0 |
| C1 | domain-engineer and test-engineer | §1 helpers, in both variants. Independent vectors (§7), hash-recorded before comparison | `core/test` and `core212/test` at 1461 plus the new tests, with equal counts; full `sbt check` exit 0; every existing golden byte-identical; code-reviewer APPROVE |
| C2 | test-engineer | Expected values (§7) from this record. Hashes recorded **before C3** | `--check` exit 0 |
| C3 | hadoop-engineer | §2-§6 and §8 | Focused `scholarchain.hadoop.*` exit 0. A full check may fail only in the C4 re-targets |
| C4 | test-engineer | The §7 matrix and re-targets | Focused adversarial exit 0, and full `sbt check` exit 0 |
| C5 | orchestrator | Crossref J02 at R=1 and R=2 over part-01 (REAL_API_SAMPLE, snapshot `crossref-doi-cohort-2026-11-04`). The §9 preservation. A field-presence statement limited to OBSERVED fields | 0 differences against C2; 0 problems in strict preservation |
| C6 | code-reviewer, orchestrator | The final integrated check (`sbt check`, the dataset suite, the validator byte-equal to `g0-start`), the final review, and an archive with a durable copy | APPROVE |

**Acceptance criteria:**
1. Every C-gate passes as stated.
2. Every claim is limited to the 28-record, non-representative cohort.
3. DEFENSIVE rules are reported as synthetic-tested only.
4. Crossref J03-J06 integration, ORCID and every row of `next-slice-4g/03` and `06` §4 stay open.

## 11. Remaining human decisions and carried items

**Decisions:**
- **H-G0:** authorize 4G-C, per §10.
- **H-G1, optional override of F-2:** ISSN in `Venue.externalIds`. This would need the `CrossrefIssn` helper and a stated ISSN-to-venue association rule, which the data does not state.
- **H-G2, later:** a contract to persist `sourceUpdatedAt` (`deposited.date-time`).
- **H-G3, optional override of F-3:** a different `container-title` selection, for example the last member. Not recommended without evidence.
- **H-G4:** accept the CROSSREF-only `venues` output (F-4).
- **H-G5:** when to stage and commit the uncommitted 4G-A work (`datasets/**`) and the planning and 4G records.

**Carried:**
- The post-consumption `--plan` message is a **documentation defect**, for a later scoped repair. The capture version (`28b848f1…`, `6feee7b0…`), its execution evidence and its consumed state are preserved unchanged.
- The A2 INFO notes (`07`).
- Application-level byte accounting.
- The 2 ORCID strings are not in the ORCID inventory.
- The family-name order and ER name-key concerns (U2) go to entity-resolution later.
- The 3 known 4B1 pin differences.
