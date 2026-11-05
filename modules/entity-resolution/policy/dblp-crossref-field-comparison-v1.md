# Policy `dblp-crossref-field-comparison-v1`

| Item | Value |
|---|---|
| Label | `dblp-crossref-field-comparison-v1` |
| Owner | `entity-resolution-engineer` (policy). Code: `hadoop-engineer`, `LocalEnrichmentReport` on the `modules/hadoop` test classpath (H-5, option C). Independent expected values: `test-engineer`, `tests/adversarial/hadoop/tools/expected_crossref_enrichment.py`. No `modules/core` code: `core` (Scala 3) and `core212` (Scala 2.12) stay byte-unchanged. |
| Status | Written at H1 under work order 4H-H1, transcribing the field rules and exclusions the human ratified as H-6 in `docs/agent-runs/phase-04/phase-4h/00-order.txt`. Readings the records leave open are marked FC-n and listed in §13 for human confirmation. Changing any rule, class, table entry, figure definition or this label needs a new label and an `entity-resolution-engineer` consult review before `code-reviewer`. |
| Use | **Measurement only** (§1) |
| Companions | `blocking-key-v1.md` and `candidate-features-v1.md` in this directory. Both are unchanged, and nothing here amends them. |

**Measurement only; not identity, not a match.** This policy classifies, field by field, what a Crossref work record holds next to the stored DBLP J01 record it shares an exact DOI with. A class is a measured fact about two stored values. It is not a score, a similarity judgement, a threshold, a confidence, a match decision, a merge or evidence of identity. No class confirms, vetoes or ranks a pairing.

## 0. How to read this document

- **Who reads it.** This is the only specification for two independent implementations: the hadoop-owned report `LocalEnrichmentReport` and test-engineer's standard-library expected-value generator. Neither may read the other. Every rule is written so that both produce the same IDs, classes and figures from the same inputs.
- **Authority.** The rules are frozen from these records, later winning over earlier where they differ:
  1. `docs/agent-runs/phase-04/next-slice-4h/04-plan.md` §3 (classes, field rules, missing values, work level against author alignment, the `recordType` table), §4 (J1 to J5 and the profile, **without** its planning-observation table, which this policy neither uses nor repeats), §6 (separation rules S1 to S7);
  2. `docs/agent-runs/phase-04/next-slice-4h/06-addendum-1.md` A-4 (the profile over F_total, J5 (a) to (e), ORCID-namespace conflicts, the disjoint B partition, the mention-to-work mapping) and A-5 (Q, and J1 reported against Q);
  3. `docs/agent-runs/phase-04/next-slice-4h/07-review-approve-and-final-package.md` F1 (snapshot labels, RunId placeholders) and F4 (Q membership);
  4. the human order `docs/agent-runs/phase-04/phase-4h/00-order.txt`, H-6.

  Citations such as `04` §3.2 or `06` A-4 mean those records and sections. §12 maps every rule to its source.
- **FC-n.** Where the records leave a rule undetermined, the narrowest or most fail-closed reading is chosen and marked FC-n. §13 lists each one with its reason.
- **Refuse.** "Refuses" means the whole measurement produces no figures, and the report names the refusal rule (§3). There is never a partial result, and a refusal is never turned into an exclusion.
- **No hidden parameters.** There are no thresholds, weights or tunable values. The only constants are U+002E, the whitespace set of §5.3, the `recordType` table of §5.5, the field list of §5.1 and the set F_total (§7.2).
- **Text conventions.** "Code point" means a Unicode scalar value, never a UTF-16 unit. U+XXXX names a code point. String equality is equality of code point sequences. No rule here uses Unicode property tables, case mapping or normalization: stored values are compared as they are and are never re-folded.
- **Not defined here.** Gate mechanics, hash verification of input files and counters belong to `hadoop-engineer` and `test-engineer`, and appear here only as named inputs. The RunId placeholder rule is fixed here, in §2.1, per `07` F1. Of the report and expected-file formats, only the JSON layout and the hex encoding of hashes are left to `hadoop-engineer` and `test-engineer`.

## 1. Scope and separation

- **Measurement only.** J05, J06 and Phase 5 never consume this policy or its output. Phase 5 does not read the output without an `entity-resolution-engineer` consult (S2).
- **No feature names reused.** The field names of §5.1 and the class names of §5.2 are not features. None equals a `candidate-features-v1` feature name, and none may be added to that catalog under this label.
- **`blocking-key-v1` and `candidate-features-v1` are unchanged** (S4).
- **"New" means new relative to the stored J01 `work-v1` record**, not to the DBLP source. A value DBLP holds in its XML but J01 does not store counts as absent on the DBLP side.
- **J1 holds by construction.** The cohort DOIs were drawn from these DBLP works. J1 is not a match rate or a linkage yield, and the cohort is not representative (`04` §1, `06` A-5).
- The separation rules S1 to S7 are restated in §8.

## 2. Inputs

### 2.1 Runs and labels

Two committed identifier runs, read only through their gates, with exactly these snapshot labels (`07` F1, H-4):

| Run | Snapshot label |
|---|---|
| S2 J01 (DBLP upstream of IR-S2) | `2026-10-03` |
| S1 J01 (DBLP upstream of IR-S1) | `2026-10-03-raw-s1` |
| Crossref J02 (the source upstream of both) | `crossref-doi-cohort-2026-11-04` |
| IR-S2 | `2026-10-03__crossref-doi-cohort-2026-11-04` |
| IR-S1 | `2026-10-03-raw-s1__crossref-doi-cohort-2026-11-04` |

- A label difference is a test failure, never a reason to regenerate expected values.
- In expected files, each run's RunId is replaced by its placeholder `<DBLP_RUN>`, `<SOURCE_RUN>` or `<ID_RUN>`, and IDs that are functions of a RunId are compared after that substitution (`07` F1).

Plus one tracked file, the Crossref cohort provenance `datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.provenance.jsonl` (`06` A-3, A-5).

### 2.2 Fields read

| Record | Fields read | Used for |
|---|---|---|
| J01 `works` (`work-v1`) of each run's DBLP upstream | `workId`, `normalizedTitle`, `year`, `venueId`, `recordType`, `authors` (its length, and each `authors[].mentionId`) | DBLP field values; DBLP mention mapping; the R-1 check |
| J02 `works` (`work-v1`) of the Crossref upstream | `workId`, `normalizedTitle`, `year`, `venueId`, `recordType`, `authors` (its length, and each `authors[].mentionId`) | Crossref field values; Crossref mention mapping |
| J03 `observations` (`exact-identifier-observation-v1`) of each identifier run | `namespace`, `normalizedValue`, `subjectKind`, `subjectId`, and the `sourceType` of `provenance.sources[0]` | B, DOI keys, Q, `orcidSet` |
| J04 `groups` (`exact-identifier-group-v1`) of each identifier run | `groupId`, `namespace`, `normalizedValue`, `oversize`, `members[].source.sourceType`, `members[].subjectId` | J5 (a), (b), (c), (d); J1; the ORCID group report |
| J04 `conflicts` (`exact-identifier-conflict-v1`) of each identifier run | `conflictId`, `kind`, `namespace`, `sourceType`, `oversize`, `subjectIds`, `normalizedValue`, `normalizedValues` | J5 (e); the ORCID conflict report |
| Cohort provenance, every line | `doi` | Q |

**Not read:** `title` (raw), the work-level `doi`, `arxivId`, `sourceUrls`, `authors[].sourceAuthorIds`, `authors[].normalizedName` and every other name part, `abstractTextRef`, J02 `mentions`, and every provenance field other than `doi`. DOIs and ORCID iDs reach this policy only as J03 observations and J04 records. J02 `assertions` reach it only through J03.

## 3. Refusals

The measurement refuses (§0) when any of these holds. They are checked over the whole input, before any figure is produced.

| Rule | Condition | Source |
|---|---|---|
| R-1 | A DBLP `workId` occurs in both identifier runs: it is the `workId` of a J01 `works` line of IR-S2's DBLP upstream and of a J01 `works` line of IR-S1's DBLP upstream (FC-1) | H-6, `04` §4 J5 row |
| R-2 | The two identifier runs do not bind the same Crossref J02 run | `04` §8 |
| R-3 | Any J04 group or conflict in either identifier run has `oversize` true, so its members are not listed (FC-2) | `04` §4 J5 row |
| R-4 | A cohort provenance line is not a JSON object, has no `doi` member, has a `doi` that is not a string, or has a `doi` value that is not already normalized (§4.3) | `07` F4 |
| R-5 | A J03 `orcid` observation in either run has a `subjectKind` other than `MENTION`, or its `subjectId` is found in no work, or in two or more works, of the upstream named in §5.6 (FC-6) | `06` A-4 |
| R-6 | For a J1 work, the DBLP `workId` is not exactly one J01 `works` line of its run's DBLP upstream, or the Crossref partner's `workId` is not exactly one J02 `works` line | fail closed on an undetermined value |
| R-7 | For a J1 work, `normalizedTitle` is missing or null on either side (title is DEFENSIVE, FC-11) | `04` §3.2 |
| R-8 | A J03 observation, J04 group member or J04 conflict in namespace `doi` or `orcid` has a source type other than `DBLP` or `CROSSREF`, or a `doi` group or observation has a `subjectKind` other than `WORK` | fail closed on an undetermined value |

## 4. The base set, J5, Q and the partition

### 4.1 Base set B

- A **DBLP DOI observation** is a J03 observation with `namespace` `doi`, `subjectKind` `WORK` and source type `DBLP`.
- **B** is the set of distinct DBLP `workId`s, across both identifier runs, that are the `subjectId` of at least one DBLP DOI observation.
- By R-1, every work in B belongs to exactly one identifier run, called **its run**.
- **DOI keys of w**, `DK(w)`: the distinct `normalizedValue`s of the DBLP DOI observations of w in its run.

### 4.2 J5: DOI join conflicts (`06` A-4, replacing `04` §4 J5 (e))

For a J04 group g in namespace `doi`, `DS(g)` is the set of distinct `members[].subjectId` whose member source type is `DBLP`, and `CS(g)` the set whose source type is `CROSSREF`. A group is **Crossref-bearing** when `CS(g)` is not empty.

In the `doi` namespace only, a DOI value d is a **J5 DOI** when any of these holds:

| Condition | Holds when | J5 DOIs it names |
|---|---|---|
| (a) | the `doi` group with value d, in either run, has `|DS(g)| ≥ 2` | d |
| (b) | the `doi` group with value d, in either run, has `|CS(g)| ≥ 2` | d |
| (c) | a work w in B has `|DK(w)| ≥ 2`, and at least one value in `DK(w)` is the value of a Crossref-bearing `doi` group in w's run | every value in `DK(w)` (FC-3) |
| (d) | a CROSSREF work subject c is in `CS(g1)` of a `doi` group g1 of IR-S2 with `DS(g1)` not empty, and in `CS(g2)` of a `doi` group g2 of IR-S1 with `DS(g2)` not empty | the values of g1 and g2 |
| (e) | a J04 `conflicts` line, in either run, with `namespace` `doi`, lists among its `subjectIds` a DBLP work in B or a CROSSREF work. Examples: `KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT`; `MULTIPLE_VALUES_ON_SUBJECT` on a DBLP work | the conflict's `normalizedValue`, when present, and every entry of its `normalizedValues` (FC-3). The conflict is a **J5 conflict** |

**Excluded works X:** every work w in B with a value of `DK(w)` that is a J5 DOI, and every work in B listed in the `subjectIds` of a J5 conflict. An excluded work is in no class and no J2, J3 or J4 figure. It is never resolved by field agreement (S1).

- H-6 (d): a multi-DOI DBLP work is excluded as specified by (c) and (e), and never classified.
- **ORCID-namespace J04 conflicts never exclude a work.** They are reported with their `conflictId` and `kind` (§7.4).

### 4.3 Q: queried works (`06` A-5, `07` F4)

- **P** is the set of `doi` values over every line of the cohort provenance file, whatever its other members, including its outcome, hold (FC-5). A repeated value does not change P.
- **Each value in P must already be normalized:** it must equal its own normalized form under the `doi` normalization rule of the exact-identifier index (`docs/agent-runs/phase-04/phase-4d/08-frozen-design.md`, with the fixed-point ruling `docs/agent-runs/phase-04/phase-4d/16-ruling-key-fixed-point.md`: `normalize(doi, v)` defined and equal to v). A value that does not normalize, or normalizes to a different string, refuses (R-4). It is never silently normalized.
- **Q** is the set of works w in B with at least one value of `DK(w)` equal to a value in P, by exact code point string equality (FC-4).

### 4.4 The partition of B

B is partitioned, first match wins (`06` A-4):

| # | Part | Condition |
|---|---|---|
| 1 | `J5_EXCLUDED` | w is in X |
| 2 | `NOT_QUERIED` | w is not in Q |
| 3 | `QUERIED_NO_CROSSREF_GROUP` | w is in Q and is not a J1 work (§4.5) |
| 4 | `J1` | w is in Q and is a J1 work |

The four part sizes sum to |B|. Each part is reported as a count and as a list of `workId`s.

### 4.5 J1 works and their partners

A work w in B, not in X, is a **J1 work** when, in its run, w is in `DS(g)` of exactly one `doi` group g, and that group has `|DS(g)| = 1` and `|CS(g)| = 1`. J1 is counted after J5 exclusion (H-6). A work that meets this but is not in Q is in part 2, never J1 (FC-7).

For a J1 work w:
- its **Crossref partner** c is the single element of `CS(g)`;
- its **evidence** is: the label `dblp-crossref-field-comparison-v1`, its run's RunId, the `groupId` of g, the DBLP `workId` w and the Crossref `workId` c. Every classification of w carries this evidence.

## 5. Field classes and rules

### 5.1 Fields

`year`, `title`, `venue`, `recordType`, `authorCount` (the **scalar fields**) and `orcidSet`. Each J1 work is classified on every field. The DBLP value is read from w's J01 `works` line, and the Crossref value from c's J02 `works` line.

### 5.2 Classes per (J1 work, field) (`04` §3.1)

| Class | DBLP value | Crossref value |
|---|---|---|
| `NEW` | absent | present |
| `REPEATED` | present | present, equal under the field rule |
| `CONFLICTING` | present | present, different under the field rule |
| `DBLP_ONLY` | present | absent |
| `BOTH_ABSENT` | absent | absent |
| `NOT_COMPARABLE` | present | present, and the field rule declares the pair not comparable |

- A scalar field gives exactly one class per J1 work, so for each scalar field the class counts sum to |J1|.
- `orcidSet` gives a set of classes per J1 work (§5.6), so its counts do not sum to |J1|.
- `title` splits `REPEATED` into `REPEATED_EXACT` and `REPEATED_AFTER_FOLD` (§5.3). Both are `REPEATED` wherever this policy says `REPEATED`.

### 5.3 Field rules (`04` §3.2)

| Field | DBLP value | Crossref value | Present when | Rule |
|---|---|---|---|---|
| `year` | J01 `year` | J02 `year` (from `issued` only) | not absent and not null | integer equality: equal is `REPEATED`, different is `CONFLICTING` |
| `title` | J01 `normalizedTitle` | J02 `normalizedTitle` | always on both sides; missing refuses (R-7) | the title rule below |
| `venue` | J01 `venueId` | J02 `venueId` | not absent and not null | **presence only**: both present is `NOT_COMPARABLE`, never `REPEATED` or `CONFLICTING`, because the two IDs hash different source strings |
| `recordType` | J01 `recordType` | J02 `recordType` | not absent and not null | the table of §5.5 |
| `authorCount` | the length of J01 `authors` | the length of J02 `authors` | length greater than 0. **A length of 0 is absent author metadata** (H-6) | integer equality: equal is `REPEATED`, different is `CONFLICTING` |
| `orcidSet` | §5.6 | §5.6 | a non-empty set | §5.6 |

Where one side is absent, the class follows §5.2 from presence alone, and no rule is applied.

**The title rule.**
- `titleKey(x)`: if the last code point of x is U+002E FULL STOP, remove that one code point; then remove every trailing code point that is in the whitespace set W, repeating until the last code point is not in W or the string is empty. At most one U+002E is removed, and only at the end. No other code point is removed or changed: no case change, no other punctuation, no markup or entity handling, no internal whitespace change.
- **W** is the whitespace set of `TextNormalization.isWhitespace` (`modules/core`), the same 25 code points as `WHITESPACE` in `tests/contracts/tools/gen_text_normalization_vectors.py`: U+0009 to U+000D, U+0020, U+0085, U+00A0, U+1680, U+2000 to U+200A, U+2028, U+2029, U+202F, U+205F and U+3000.
- `titleKey` is applied to **both** sides.
- Classification, first match wins:
  1. the two `normalizedTitle` values are equal: `REPEATED_EXACT`;
  2. `titleKey` of the two values are equal: `REPEATED_AFTER_FOLD`;
  3. otherwise `CONFLICTING`.
- The whitespace step runs whether or not a full stop was removed. On stored `folded` values, which carry no trailing whitespace, it changes nothing unless a full stop was removed.
- A `CONFLICTING` title includes known rendering differences, such as subtitles, markup and entities. That is a measured difference of stored values, not an error claim (`04` §10).

### 5.4 Year provenance

The Crossref year comes from `issued` only (`docs/agent-runs/phase-04/phase-4g/16-design-freeze.md`). A `CONFLICTING` year is a disagreement between sources, not an error claim.

### 5.5 `recordType` table (`04` §3.4, H-6)

The stored strings are compared to the row and column labels by exact code point equality, with no folding (FC-8). R = `REPEATED`, C = `CONFLICTING`, NC = `NOT_COMPARABLE`. Rows are DBLP, columns Crossref.

| DBLP ↓ / Crossref → | `journal-article` | `proceedings-article` | `book-chapter` | `book` | `reference-book` |
|---|---|---|---|---|---|
| `article` | R | NC | NC | C | C |
| `inproceedings` | NC | R | NC | C | C |
| `incollection` | NC | NC | R | C | C |
| `book` | C | C | NC | R | R |
| `proceedings` | C | C | NC | NC | NC |
| `phdthesis` | C | C | NC | NC | NC |

A pair with both sides present and either value not a label of this table, for example DBLP `mastersthesis` or Crossref `posted-content`, is `NOT_COMPARABLE`.

### 5.6 `orcidSet` (work level only)

**Mention-to-work mapping** (`06` A-4), applied to **every** J03 observation with `namespace` `orcid` in each identifier run (FC-6):
- source type `DBLP`: the observation's `subjectId` (a `mentionId`) maps to the J01 `works` line of that run's DBLP upstream whose `authors[].mentionId` contains it;
- source type `CROSSREF`: the `subjectId` maps to the J02 `works` line of the Crossref upstream whose `authors[].mentionId` contains it;
- J02 `mentions` is not read. A `subjectId` found in no work, or in two or more, refuses (R-5).

**Sets.** For a J1 work w with partner c, in w's run:
- `D(w)`: the distinct `normalizedValue`s of the `DBLP` `orcid` observations that map to w;
- `C(c)`: the distinct `normalizedValue`s of the `CROSSREF` `orcid` observations that map to c.

Values that did not normalize produced no J03 observation and so are absent. Every observed normalized value is taken as it is, whatever ORCID-namespace J04 conflicts exist. J02 `sourceAuthorIds` are always empty; J02 assertions are the Crossref source, through J03.

**Classes**, per value and then per work:
- a value in both sets is `REPEATED`; in `C(c)` only, `NEW`; in `D(w)` only, `DBLP_ONLY`;
- the work's `orcidSet` class set is the set of the classes of its values; it is {`BOTH_ABSENT`} when both sets are empty;
- **there is no `CONFLICTING` and no `NOT_COMPARABLE` at work level.**

## 6. Work level against author alignment (`04` §3.3)

**Measured, at work level:** `year`, `title`, `venue` presence, `recordType`, `authorCount`, and the work-level `orcidSet`, which carries no identity claim.

**Not measured; needs author alignment, deferred** (UNALIGNED would be an abstention, not a conflict):
- per-author ORCID agreement or conflict;
- attributing a `NEW` ORCID to a particular author;
- author-name agreement, including homonym suffixes, initials and inverted order;
- author order.

**Limit of the set comparison:** it cannot detect a per-author conflict. Two different ORCIDs at one author position appear as one `NEW` plus one `DBLP_ONLY`.

## 7. Figures

### 7.1 J1 to J5 (`04` §4, `06` A-4, A-5)

| # | Definition | Unit | Numerator | Denominator |
|---|---|---|---|---|
| J5 | The J5 DOIs, with the conditions (a) to (e) that hold for each; the J5 conflicts by `conflictId` and `kind`; the excluded works X | DOI; `conflictId`; DBLP `workId` | lists and counts | none |
| J1 | The J1 works (§4.5) | DBLP `workId` | \|J1\| | \|Q\|, labelled **"by construction; not a match rate or linkage yield"**. Reported as "J1 of Q", never as a rate |
| J2(f) | The J1 works whose class for f is `NEW` (for `orcidSet`: whose class set includes `NEW`) | DBLP `workId` | \|J2(f)\| | \|J1\| |
| J3(f) | As J2(f), for `REPEATED`. `title` also reports `REPEATED_EXACT` and `REPEATED_AFTER_FOLD` separately | DBLP `workId` | \|J3(f)\| | \|J1\| |
| J4(f) | As J2(f), for `CONFLICTING` | DBLP `workId` | \|J4(f)\| | \|J1\| |

|B| and the partition of §4.4 are reported separately from J1. |Q| is reported.

### 7.2 Totals

- **F_total = {`year`, `title`, `recordType`, `authorCount`, `orcidSet`}.** `venue` is reported per field but **excluded from F_total** (H-6).
- The J2, J3 and J4 totals are **set unions over F_total, never sums**: `|⋃_{f ∈ F_total} J2(f)|`, and likewise for J3 and J4.
- A second set of totals over F_total ∪ {`venue`} is reported, labelled **"with venue presence"**. Because `venue` is never `REPEATED` or `CONFLICTING`, only the J2 total can differ.

### 7.3 Profiles (no double count)

Each J1 work goes to exactly one bucket, first match wins, over the classes of its fields in F_total (for `orcidSet`, every class in its set; `REPEATED_EXACT` and `REPEATED_AFTER_FOLD` count as `REPEATED`) (FC-9):
1. `CONFLICTING`: some field is `CONFLICTING`;
2. `NEW`: else, some field is `NEW`;
3. `REPEATED`: else, some field is `REPEATED`;
4. `NONE`: else (only `DBLP_ONLY`, `BOTH_ABSENT` and `NOT_COMPARABLE`).

The four bucket sizes sum to |J1|. A second profile, by the same rule over F_total ∪ {`venue`}, is reported and labelled **"with venue presence"**.

### 7.4 Always reported

- For every field, every class count, including `NOT_COMPARABLE`, `DBLP_ONLY` and `BOTH_ABSENT`, which are never dropped. For `title`, `REPEATED_EXACT` and `REPEATED_AFTER_FOLD` as well as `REPEATED`.
- Per J1 work: its evidence (§4.5) and its class for each field.
- The J04 `orcid` groups, in either run, with at least one `DBLP` member and at least one `CROSSREF` member, by run and `groupId`, as **provider-asserted agreement only**. No class reads them (FC-10).
- The J04 `orcid` conflicts in either run, by run, `conflictId` and `kind`. They exclude nothing.
- The policy label, the SHA-256 of this file, and both identifier RunIds.

### 7.5 Invariants (a failed invariant is a defect, never adjusted)

- the four parts of §4.4 sum to |B|, and J1 ⊆ Q ⊆ B;
- for each scalar field, the six class counts sum to |J1|;
- for `title`, `REPEATED_EXACT` + `REPEATED_AFTER_FOLD` = `REPEATED`;
- `venue` has no `REPEATED` and no `CONFLICTING`; `orcidSet` has no `CONFLICTING` and no `NOT_COMPARABLE`;
- each profile's four buckets sum to |J1|.

## 8. Separation rules (`04` §6)

- **S1.** DOI equality from J04 groups is the only pairing rule. No field class confirms, vetoes or ranks a pair, and J5 is never resolved by field agreement.
- **S2.** The measurement output holds IDs and classes only. It holds no match-candidate records, `md1` IDs, scores, thresholds, confidences or clusters. Phase 5 does not read it without an `entity-resolution-engineer` consult.
- **S3.** J05 and J06 are unchanged and keep refusing Crossref, with tests that the refusal happens before any write, for a Crossref source run, a Crossref-bound identifier run and a REAL_RAW_EXTRACT-derived identifier run.
- **S4.** `blocking-key-v1` and `candidate-features-v1` are unchanged.
- **S5.** ORCID acquisition stays separate. This measurement uses only ORCIDs already present in J01 and J02 outputs, through J03, and its output is not an ORCID selection list.
- **S6.** The wording is "DOI-joined pair", "provider-asserted" and "agreement".
- **S7.** Abstentions stay visible: `NOT_COMPARABLE`, J5 and every part of §4.4 are reported, never dropped.

## 9. Output content (H-7)

- Output holds IDs, classes and non-text scalars (`year`, `recordType`, counts) only.
- A title or ORCID value appears only as the SHA-256 of the UTF-8 bytes of its compared key: `titleKey` for a title, the J03 `normalizedValue` for an ORCID. No Crossref text is repeated in Git.
- Run trees stay outside Git (`06` A-6).

## 10. Vocabulary check

This policy and its output never describe a pair or a class as "same author", "same work", "matched", a "match rate" or a "linkage yield", except to deny it. A shared DOI makes a "DOI-joined pair". A shared ORCID in a J04 group is "provider-asserted agreement".

## 11. Worked example (synthetic; not cohort data)

IR-S2 has DBLP work `wA` with one DBLP DOI observation `10.5555/example.1`. Its run's `doi` group with that value has `DS = {wA}` and `CS = {cA}`. P contains `10.5555/example.1`. No `doi` conflict lists `wA` or `cA`, and `wA` is not in the S1 J01 `works`.

- **Partition:** not in X; in Q; in exactly one `doi` group with one DBLP and one CROSSREF subject: `J1`.
- **title:** DBLP `normalizedTitle` = `graphs in practice.`, Crossref = `graphs in practice`. Not equal. `titleKey` removes one final U+002E from the DBLP side, giving `graphs in practice` on both sides: `REPEATED_AFTER_FOLD`. Had Crossref held `graphs in practice!`, the key would differ: `CONFLICTING`.
- **venue:** J01 `venueId` null, J02 `venueId` present: `NEW`. Relative to the stored J01 record, even if the DBLP XML names a series. Had both been present: `NOT_COMPARABLE`, whatever the venue names.
- **recordType:** DBLP `incollection`, Crossref `book-chapter`: `REPEATED`. DBLP `incollection`, Crossref `book`: `CONFLICTING`. DBLP `book`, Crossref `book-chapter`: `NOT_COMPARABLE`. DBLP `mastersthesis`, any Crossref type: `NOT_COMPARABLE`.
- **year:** both 2001: `REPEATED`.
- **authorCount:** DBLP 3, Crossref 0: Crossref absent, `DBLP_ONLY`.
- **orcidSet:** `D(wA)` = {`0000-0002-1825-0097`}, `C(cA)` = {}: class set {`DBLP_ONLY`}.
- **Profile over F_total:** no `CONFLICTING`; no `NEW` (venue is outside F_total); `title`, `recordType` and `year` are `REPEATED`: bucket `REPEATED`. **With venue presence:** `venue` is `NEW`, so bucket `NEW`.

If `wA` also had the DOI `10.5555/example.2`, then `|DK(wA)| = 2` with a Crossref-bearing group: both values are J5 DOIs by (c), and `wA` is `J5_EXCLUDED`, with no class.

## 12. Source map

| Rule | Section | Source |
|---|---|---|
| Measurement only; J05, J06, Phase 5 never consume; no feature name reused | §1 | `04` §3 |
| "New" relative to the stored J01 record; J1 by construction | §1 | `04` §1, `06` A-5 |
| Snapshot labels, RunId placeholders | §2.1 | `07` F1, H-4 |
| Fields read, through gates | §2.2 | `04` §3.2, §4 inputs; `06` A-4 |
| Refusal on a workId in both runs | §3 R-1 | H-6; `04` §4 J5 row |
| Same Crossref run | §3 R-2 | `04` §8 |
| Oversize refuses | §3 R-3 | `04` §4 J5 row; FC-2 |
| Provenance values already normalized, fail closed | §3 R-4, §4.3 | `07` F4; `phase-4d/08`, `phase-4d/16` |
| Mention mapping, fail closed | §3 R-5, §5.6 | `06` A-4 |
| Title DEFENSIVE | §3 R-7 | `04` §3.2 |
| B | §4.1 | `04` §4 |
| J5 (a) to (e), exclusion, ORCID conflicts never exclude | §4.2 | `06` A-4; H-6 (d) |
| Q, J1 against Q | §4.3, §7.1 | `06` A-5, `07` F4 |
| Disjoint partition, first match | §4.4 | `06` A-4 |
| J1 after exclusion | §4.5 | `04` §4 J1 row; H-6 (f) |
| Classes | §5.2 | `04` §3.1 |
| Field rules, missing values, zero authors absent | §5.3 | `04` §3.2; H-6 (b) |
| Title rule, REPEATED split | §5.3 | `04` §3.2 |
| Venue presence only | §5.3, §7.2 | `04` §3.2; H-6 (a) |
| `recordType` table, book and reference-book | §5.5 | `04` §3.4; H-6 (c) |
| `orcidSet`, work level only | §5.6, §6 | `04` §3.2, §3.3; `06` A-4; H-6 |
| J2 to J4, unions over F_total, venue variant | §7.1, §7.2 | `04` §4; `06` A-4; H-6 (a) |
| Profiles | §7.3 | `04` §4; `06` A-4 |
| Always reported | §7.4 | `04` §4; `06` A-4 |
| Separation rules | §8 | `04` §6 |
| Output content | §9 | H-7; `04` §5; `06` A-6 |

## 13. Field-comparison choices (H1, for human confirmation)

- **FC-1.** "A DBLP workId occurs in both runs" (H-6) is read as: the `workId` is a J01 `works` line of both identifier runs' DBLP upstreams. Reason: it is the literal reading, and it is the widest. The narrower readings, a work in B in both runs or a DBLP subject of J04 groups in both runs, are subsets of it, so this choice refuses in every case they would. A `workId` depends on the DBLP key and not on the snapshot, so the same record in both samples collides.
- **FC-2.** Every oversize J04 group or conflict refuses, in any namespace. Reason: `04` states the refusal for oversize groups. An oversize conflict lists no `subjectIds`, so J5 (e) cannot be decided, and an oversize `orcid` group lists no member sources, so the §7.4 report cannot be decided. Only `doi` and `orcid` records occur in these runs.
- **FC-3.** The J5 DOIs named by (c) are every value of `DK(w)`, and those named by (e) are the conflict's `normalizedValue` and `normalizedValues`. Reason: `06` A-4 defines when a value is a J5 DOI but not which values of a multi-DOI work or a conflict are named. Naming all of them keeps every excluded value visible. J1 is the same under either reading. Because J5 DOIs are not scoped to a run, the partition may move a work of the other run from part 2 or 3 to part 1 (`J5_EXCLUDED`), which is the stricter outcome.
- **FC-4.** A work with several DOI keys is in Q when at least one key is in P. Reason: `07` F4 speaks of one value. Any such work outside X has no Crossref-bearing group, so the choice never changes J1.
- **FC-5.** Every provenance line counts toward P, whatever its outcome, and a repeated `doi` is allowed. Reason: `06` A-5 defines "queried" as appearing in the provenance, not as a kept record. A queried DOI with no kept record lands in part 3, where it stays visible.
- **FC-6.** The mention mapping is applied to every J03 `orcid` observation of each run, not only those of J1 works, and an `orcid` observation on a subject that is not a `MENTION` refuses. Reason: whether an observation belongs to a J1 work is known only after it is mapped, and `06` A-4 makes the mapping fail closed.
- **FC-7.** A work outside X and outside Q that is in a single Crossref-bearing `doi` group goes to part 2, `NOT_QUERIED`, never J1. Reason: the `06` A-4 partition is first-match, puts "not queried" before J1, and wins over the `04` §4 J1 row. The work is listed, so the case stays visible. It could arise if Crossref returned a DOI other than the one queried.
- **FC-8.** `recordType` values are compared with the table labels as stored, by exact code point equality, with no case change or trimming. Reason: `04` §3.4 is a closed table, and any unlisted value is `NOT_COMPARABLE`.
- **FC-9.** The bucket names are `CONFLICTING`, `NEW`, `REPEATED` and `NONE`. `REPEATED_EXACT` and `REPEATED_AFTER_FOLD` count as `REPEATED`, and `orcidSet` contributes every class in its set. Reason: `04` §4 gives the order but no names, and `orcidSet` is a set comparison (`04` §3.1).
- **FC-10.** The `orcid` group report covers every such group in either run, not only groups of J1 works. Reason: `04` §4 does not restrict it, and the report states provider-asserted agreement only, which no class reads.
- **FC-11.** A missing `normalizedTitle` on either side of a J1 work refuses the whole measurement rather than excluding the work. Reason: `04` §3.2 calls the case DEFENSIVE and fail-closed, and excluding the work would change J1 silently.
