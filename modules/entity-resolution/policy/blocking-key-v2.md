# Policy `blocking-key-v2`

| Item | Value |
|---|---|
| Label | `blocking-key-v2` |
| Owner | `entity-resolution-engineer` (policy). Code: `domain-engineer` in `modules/core` (`scholarchain.blocking`), shared by `core` (Scala 3) and `core212` (Scala 2.12). Jobs: `hadoop-engineer` (J05, J06). |
| Status | **ACCEPTED by human order `phase-5a/68` (2026-11-08), including PC-23 to PC-35. Frozen.** The accepted behaviour is the behaviour reviewed in records `phase-5a/25` (this text, code-reviewer APPROVE) and `phase-5a/66` (the hadoop implementation, code-reviewer APPROVE). Any behaviour change needs a new label. The text after the reviewed version differs only by the wording-only pre-freeze batch of work order 5A-ER-P3 (`docs/agent-runs/phase-05/phase-5a/69-er-prefreeze-wording-order.txt`). Written under work order 5A-ER-P1 (`docs/agent-runs/phase-05/phase-5a/06-er-blocking-key-v2-order.txt`). Authority: human order `phase-5a/00` §3 (obligation #3), consult record `phase-5a/02`, scoping record `phase-5a/04` §A. A run made before this acceptance, or from an uncommitted tree, is not accepted evidence (consult record `phase-5a/56`, finding 8). |
| Companion | `candidate-features-v2.md` in this directory |
| Predecessor | `blocking-key-v1.md`, SHA-256 `3699513d86b59a78b605ae6eec165abfd163099119e92b8c90a3384355b524ad`. It is **not modified** and stays frozen. Every rule that this document takes "by reference" means the text of that pinned file. |
| Build variants | The code that this policy specifies is shared `modules/core` source, compiled as `core` (Scala 3) and `core212` (Scala 2.12). Nothing here needs a version-specific root (`scala-3` or `scala-2.12`). The code must follow the existing shared-source rules: no Scala 3 `enum`, no `given`/`using`, no API that exists only in 2.13 or later. Both variants must compile and pass the same tests. |

**Candidate generation only; not identity, not a match.** A block, a shared key or a candidate pair says only that two records are worth comparing. Nothing here is an identity, a match decision, a score, a threshold, a confidence, a ranking or a cluster. A shared key is never evidence of identity. A missing shared key is never evidence of non-identity. The vocabulary rule of `candidate-features-v1.md` §8 carries forward to every new name in this label (checked in `candidate-features-v2.md` §8).

## 0. How to read this document

- **Who reads it.** This is the only specification for two independent implementations: the core functions written by `domain-engineer`, and the standard-library Python expected-value reference written by `test-engineer`. Neither may read the other. Every rule is written so that both produce identical bytes, under the Unicode condition of §2.
- **What is new.** v2 keeps the seven v1 families with identical key texts (§3) and adds two families: `WV`, venue name, for WORK subjects (§5), and `RA`, provider institution ID, for MENTION subjects (§6). Everything else is v1 by reference, with the label changes of §3.
- **Notation clash, resolved here.** `blocking-key-v1.md` §6 names a value set `WV(w)` (the work-namespace identifier values). In this document the family tag `WV` is the venue family. To keep them apart, the v1 value set is written **`WIDV(w)`** here. It is the same set, defined by `blocking-key-v1.md` §6 unchanged.
- **No hidden parameters.** The parameters are exactly those of v1: the configuration values `blockingMaxBlockSize`, `blockingMaxContextKeysPerMention` and `blockingMaxCandidatesPerMention`, and the run parameters `maxKeysPerSubject` and `maxKeyBytes`. v2 adds none. Each run parameter is at least 1, the v1 domain (ruling OQ-2, `docs/agent-runs/phase-04/phase-4e/14-test-contracts-order-b.txt`:30; `BlockingKeyBounds.create` refuses a value below 1). v2 does not widen that domain, so it defines no key and no outcome for a value outside it, such as `maxKeysPerSubject = 0` (consult record `phase-5a/43`, OQ-V2-2). The venue stoplist (§5.3) is a policy constant, part of this label.
- **POLICY CHOICE.** Where the authority leaves a rule open, the narrowest reading is chosen and marked. v2 choices are numbered PC-23 onward, continuing v1 (PC-1 to PC-22). §15 lists them.
- **Text conventions.** As `blocking-key-v1.md` §0. In a table cell `\|` stands for `|`.
- **Code citations.** A cited code or `JOBS.md` line number (for example `BlockingPolicy.scala`:47) refers to the tree of commit `234cc8c`, before the v2 implementation, unless the citation says otherwise. The implementation moved some of those lines. A citation by symbol name only (for example `SourceBundle.render`) names the reviewed implementation.

## 1. Scope

- **Subjects** are as in v1: the published works of the bound DBLP run (J01 `works`) and the bound OpenAlex run (J02 `works`), and the `AuthorMention` values inside their `authors`.
- **Pair scope** is v1 P1 to P4 (`blocking-key-v1.md` §14), verbatim and unchanged. Pairs are cross-source only, one DBLP member and one OpenAlex member. Within-source pairs are counted, never emitted.
- **Sources out of scope.** Crossref and ORCID. The candidate run refuses them (`modules/hadoop/JOBS.md` candidate-run "Refusals" and "Candidate boundary (O-S3)"), and v2 does not change that. A Crossref `container-title` venue (often a series, `JOBS.md:738`) and ORCID affiliations (employment was not acquired) are therefore not v2 inputs.
- **Evidence classes.** Unchanged. The candidate run's refusal of a `REAL_RAW_EXTRACT` DBLP upstream stays.
- **Not in this label.** Name-derived affiliation keys (from `affiliationsRaw`), `ror` keys, provider venue IDs as keys, any venue or institution normalization across sources, name-order handling (R-6), DBLP×DBLP pairs. §12 lists them as deferred.

## 2. Character rules and the Unicode condition

The classes, the blocking text transform `bt`, `tokens`, the name rules, the title stopword list, `significant`, `S`, `s1`, `T`, `Y`, `FF` and `coFamilies` are those of `blocking-key-v1.md` §§2-5, unchanged. v2 adds the venue token rules of §5.3, which use the same `bt` and `tokens`.

**Unicode 13.0.** v2 is defined by the Unicode 13.0 Character Database exactly as v1 (`blocking-key-v1.md` §2), including the JDK 17 pin and the JVM guard (`UNSUPPORTED_JVM`). The core obligation, the reference obligation and the harness obligation of `blocking-key-v1.md` §2 apply to every v2 input. The inputs are the venue name text passed to `bt` and `tokens` (§5), the mention name used by `RA` (§6), and every `rootKeyText` input of the nine families (§9).

**Reading folded in (consult 4C-ER-C1, `docs/agent-runs/phase-04/phase-4-closure/01-er-consult-bk2-reading.md`:26-33).** For v2 this reading is policy text, not a separate record:
1. The harness obligation is the gate. On the JDK, for every vector input, the harness derives the input's code points, the code points of its JDK NFD and NFC forms, and, for a `rootKeyText` input, the code points classified under the shape check (§9). It fails the gate when any of these is missing from the reference's record.
2. The reference obligation is a lower bound on what the reference records. It is not an exhaustive list.
3. A conforming reference therefore also records the NFD and NFC code points of every `rootKeyText` input, as the harness derives them.
4. Recording more than this is conforming.
5. `candidate-features-v2.md` §2, which restates the same scope, is read the same way.

## 3. The v1 families under v2, and what "v1 preserved" means

**Families kept.** `R1`, `RX`, `RW`, `W1`, `W2`, `W3` and `WX`, with their inputs, ladders, key sets, outcomes, routing and dispositions, are exactly `blocking-key-v1.md` §§1, 3-13. For one subject, the key text that v2 produces at each of these (family, level) pairs is **byte-equal** to the key text that v1 produces. The only renaming is the notation `WIDV(w)` of §0, which changes no byte.

**What changes under v2.**
- The label `blocking-key-v2` is an input to `cbk1` (`StableIds.scala:612-645`) and the labels `blocking-key-v2` and `candidate-features-v2` are inputs to `mc1` (`StableIds.scala:653-700`). So **every block ID and every candidate ID differs under v2**, even where the key texts and the pair are the same.
- Coverage lines carry `policyVersion = blocking-key-v2`.
- A v2 run reads more upstream files (§8) and emits two more families.

**v1 stays producible, byte-identical, by label.** Following the `openalex-slice` v1/v2 precedent (`JOBS.md:368`):
- A candidate run with the label `blocking-key-v1` keeps every v1 rule, reads exactly the v1 inputs, binds `candidate-features-v1` and `candidate-side-v1`, and stays pinned to `openalex-slice-v1` (§10). Given the same upstreams, run parameters and configuration, every published record part it writes (`blocks`, `coverage`, `candidates`, `links`, `overflow`) is byte-identical to the v1 output before this label existed. The committed candidate-a run (`run-4e000000000000000000000000000d0a`) is the reference for that check.
- The v1 key functions, constants, counter names, counter catalog (§8) and vectors do not change. The pinned v1 SHA-256 (`tests/contracts/tools/candidate_expected.py` `verify_policy`, `CandidateVectorContractSpec`) still matches.
- **Codecs: v1-labelled records are byte-identical; validation becomes label-scoped** (PC-35). Every record that carries the blocking label `blocking-key-v1` (and the feature label `candidate-features-v1` where it has one) encodes to the same bytes, and decodes to the same value, as before this label existed. That holds for `candidate-side-v1` and for every published record. What changes is validation only: before v2 the published codecs checked a record's label against an allowlist (`MatchCandidates.scala`:125-143). Under v2 they also check the record's family, tag and feature catalog against **that record's own label**: the v1 sets for `blocking-key-v1`, the v2 sets for `blocking-key-v2`.
- **Schema versions stay `-v1`** (PC-35). The published schemas `candidate-block-v1`, `candidate-coverage-v1`, `match-candidate-v1`, `candidate-block-link-v1` and `candidate-overflow-v1` keep their names, fields, field order and types. A v2 record differs from a v1 record only in its label values and in the family, tag and feature values that its label allows. The internal side codec is the one exception: it gets the new schema `candidate-side-v2`, because its fields change (`candidate-features-v2.md` §7).
- Under the label `blocking-key-v1`, a record that names family `WV` or `RA`, a tag `WV`, `WVA`, `WVAT` or `RA`, or a `venue.name*` feature, is invalid. A record that carries one label never holds a family of the other label (§7).

**Gold labels and review packets key on the semantic pair.** Because `mc1` changes with the label, any human label, blind-review card, error-analysis item or cache entry that must survive a label change is keyed by `(subjectKind, leftId, rightId, left.sourceType, left.snapshot, right.sourceType, right.snapshot)`, never by `mc1` or `cbk1`. Two candidates of different labels with the same semantic pair are the same pair for evaluation.

## 4. Inputs: exactly the record fields read

v2 reads everything v1 reads (`blocking-key-v1.md` §1) and, only under the label `blocking-key-v2`, the following.

| Record | Fields read | Used for |
|---|---|---|
| `WorkRecord` (`work-v1`), both sources | `venueId` (as a join key only, §5.1) | The venue name join |
| `Venue` (`venue-v1`), J01 `venues` and J02 `venues` of the same bound run as the work | `venueId`, `normalizedName` | The venue name text `VN(w)` |
| `SourceAssociation` (`source-association-v1`), J02 `associations` of the bound OpenAlex run | `kind`, `fromId`, `toId`, `provenance.sources[0]` | The institution value set `IA(m)` |

**Not read, in v2 as in v1:** `title`, `rawName`, `homonymSuffix`, `sourceAuthorIds`, `affiliationsRaw`, `doi`, `arxivId`, `recordType`, `sourceUrls`, `abstractTextRef`. **Also not read in v2:** `Venue.name` (the raw name), `Venue.venueType`, `Venue.externalIds` (so the OpenAlex `S<digits>` ID is never read), `Venue.provenance`, the J02 `institutions` and `assertions` files, any `ror` value, `SourceAssociation.score`, `sourceIndex` and `sourcePath`, and every J01, J02 or J03 counter. J03 and J04 are read exactly as in v1. Neither indexes `openalex-institution` or `ror` (`ExactIdentifiers.scala:98-108`).

**Scope of these lists.** The table and the two "not read" lists say what the keys and features read. Run-integrity and binding checks (§§5.1, 6.1 and 10, hadoop-engineer's) may also read venue and association provenance and record IDs. What such a check reads never enters a key text or a feature value (consult record `phase-5a/56`, finding 4).

## 5. Family `WV`: venue name (WORK)

### 5.1 Source fields, per source and per policy label

| Source and upstream label | Venue name field (origin) | `VN(w)` |
|---|---|---|
| DBLP, `dblp-slice-v1` (accepts `inproceedings` only) | `booktitle` gives `venueIdFromName(DBLP, folded)` (`JOBS.md:46`, `:53`) | The `normalizedName` of that venue |
| DBLP, `dblp-slice-v2`, `article` | `journal` gives `venueIdFromJournalName(DBLP, folded)` (`JOBS.md:52`) | The `normalizedName` of that venue |
| DBLP, `dblp-slice-v2`, `inproceedings`, `incollection`, `proceedings` | `booktitle` gives `venueIdFromName(DBLP, folded)` (`JOBS.md:53`) | The `normalizedName` of that venue |
| DBLP, `dblp-slice-v2`, `book`, `phdthesis`, `mastersthesis` | None (`JOBS.md:54`) | Absent |
| OpenAlex, `openalex-slice-v2` | `primary_location.source.display_name` gives `venueIdFromName(OPENALEX, folded)` (`JOBS.md:484`) | The `normalizedName` of that venue. Absent when `display_name` was missing, null, blank or unusable (`JOBS.md:490`) |
| OpenAlex, `openalex-slice-v1` | None. v1 does not extract a venue (`JOBS.md:490`) | Not an input: a v2 chain refuses an `openalex-slice-v1` upstream (§10) |
| Crossref, ORCID | Out of scope (§1) | Not an input |

**The join.** `VN(w)` is the `normalizedName` of the `venue-v1` records in the same bound run whose `venueId` equals `w.venueId`. It is absent exactly when `w.venueId` is None.
- For a present `venueId`, the set of distinct `normalizedName` values among those records must have exactly one element. Zero records, or two or more distinct `normalizedName` values, is a run integrity failure (hadoop-engineer's check), not a policy case. Several records that share one `normalizedName` are legal: they are the counted `VENUE_NAME_VARIANT` (J01) or `VENUE_VARIANT` (J02) cases, for example two raw spellings, or one folded name under two OpenAlex `S` IDs (`JOBS.md:37`, `:534`).
- `venueId` is used only for this join, inside one run. It is never compared across sides, never a key component and never an identity (§5.6).
- `VN(w)` is a `text-normalization-v1` `folded` value. The policy uses it as stored and never folds it again, as v1 does for titles and names.
- A journal name and a booktitle name enter one key space. The source and `venueType` do not enter the key. J02 records no venue type (`venueType` None; `JOBS.md:482`, `:484`), so separating the two would make every cross-source WV comparison impossible (PC-24).

### 5.2 Applicability

- `WV` applies to WORK subjects of both sources under `blocking-key-v2`.
- `recordType` is not read. A DBLP book or thesis has no `VN` because J01 gives it no venue, not because of a type rule (PC-29).

### 5.3 Venue tokens and the venue stoplist

For a work with `VN(w) = v`:
1. `venueTokens = tokens(v)` (`blocking-key-v1.md` §2: `bt`, then maximal letter-or-digit runs; duplicates kept; `|`, `_`, U+0020, U+0000 and every other separator end a run).
2. **Drop numeric tokens** (PC-25). Remove every token that is
   - all digits (every code point `Nd`), or
   - an **ordinal**: one or more `Nd` code points followed by exactly one of the two-code-point suffixes `st`, `nd`, `rd`, `th` (U+0073 U+0074, U+006E U+0064, U+0072 U+0064, U+0074 U+0068), and nothing else.

   Both checks iterate **code points**, never UTF-16 code units, and classify each with the `int` overloads, as `blocking-key-v1.md` §2 requires. A supplementary `Nd` code point, for example U+1D7CE MATHEMATICAL BOLD DIGIT ZERO (two UTF-16 units), is one digit. In Scala 2.12, `StringOps.forall(_.isDigit)` and any `Char`-based loop iterate UTF-16 units and are wrong here. Use `codePoints` or `codePointAt` with `Character.charCount`. The ordinal suffix is the last two code points of the token.
3. **Drop stopwords.** Remove every token equal to an entry of the 17-entry title stopword list of `blocking-key-v1.md` §4, or to an entry of the **venue stoplist** below, by exact string equality.
4. `venueSignificant` is the remaining list, in order, duplicates kept.
5. `VS` is the first `min(3, |venueSignificant|)` elements of `venueSignificant` joined by single U+0020. It is defined when `venueSignificant` is non-empty.

**Venue stoplist** (policy constant, part of this label, 14 entries, sorted under `UnsignedUtf8`; PC-26):

`annual`, `conf`, `conference`, `int`, `international`, `intl`, `j`, `journal`, `proc`, `proceedings`, `symp`, `symposium`, `workshop`, `workshops`

- Each entry is a generic word, or its common DBLP abbreviation, for the kind of serial or event. None names a particular venue. The list was chosen for meaning only. **It has not been evaluated**: the J05 v2 run (§11) is the first measurement, and a change to the list needs a new label.
- Publisher words (`acm`, `ieee`, `springer`) and `transactions` are **not** stoplisted. They can distinguish venues, and v2 does not guess at abbreviation equivalence.

### 5.4 Ladder and key sets

| Level | Layout | `K` is empty when | Otherwise |
|---|---|---|---|
| 0 | `WV\|VS\|Y` | `VN` is absent, or `VS` is undefined, or `Y` is absent | `{WV\|VS\|Y}` |
| 1 | `WVA\|VS\|Y\|FF-or-_` | as level 0 (not reachable) | `{WVA\|VS\|Y\|FF}`, with `_` for an absent `FF` |
| 2 | `WVAT\|VS\|Y\|FF-or-_\|s1-or-_` | as level 0 (not reachable) | `{WVAT\|VS\|Y\|FF\|s1}`, with `_` for each absent component |

- `Y`, `FF` and `s1` are the work's year text, first-author family and first significant title token (`blocking-key-v1.md` §§4-5).
- **The year is required at level 0** (PC-27). A venue alone never forms a block. At k=2000 one DBLP venue holds 2,001 works and two hold more than 1,024 (scoping record `phase-5a/04` §A.2, from `phase-4f/gates/krun-2000-final/report.txt`).
- `lastLevel(WV) = 2`. Each level holds at most one key. Every key above level 0 extends the key of the level below.
- `NO_FALLBACK_KEY` cannot occur in `WV`: levels 1 and 2 are defined whenever level 0 is.

### 5.5 Missing, one-sided, conflicting and multi-valued venue values

- **No key.** A work with no `VN`, no `VS` or no year gets `NO_KEY` for `WV`. It still enters every v1 family. `NO_KEY` is a key outcome only. It says nothing about the venue features.
- **Missing, for features.** The features follow `candidate-features-v2.md` §4, not the key outcome. A venue feature is `MISSING_LEFT`, `MISSING_RIGHT` or `MISSING_BOTH` **only when that side's `VN` is absent**, never 0 and never "different".
  - No `VS` with a present `VN` (every venue token dropped, for example `proceedings`, §14.1 V5) is `NO_KEY` for `WV` only. The venue features are `PRESENT`: `venue.nameEqual` compares the names, and the empty token set counts 0 (`candidate-features-v2.md` §9.1 F6).
  - No year is `NO_KEY` for `WV` only. The venue features are unaffected by the year (§14.1 V6). Among WORK features, only the v1 feature `year.distance` reads the year.
- **One-sided evidence.** When only one side of a would-be pair has a `WV` key, no pair forms through `WV`. The pair can still form through any v1 family. Absence never removes, suppresses or ranks a candidate (P3).
- **Conflicting values within one record** cannot occur. `venueId` is an `Option`. J01 rejects a record with several different raw values of its venue element (`MULTIPLE_VENUES`, `JOBS.md:85`). J02 reads one `primary_location`.
- **Different names across sources** are not a conflict outcome. v2 defines no venue conflict and no J04-style venue family. Different names give different keys, and nothing more.
- **Multi-valued.** A work has at most one `VN`, so `WV` has one key per level. `TOO_MANY_KEYS` is unreachable for `maxKeysPerSubject ≥ 1`, as for W1, W2 and W3.

### 5.6 Namespaces and R15 F10

R15 finding F10 (`phase-4-closure/03`:78): under `openalex-slice-v2`, `venueId` is a hash of the folded display name, and the provider `S` ID is kept only in `externalIds` (`JOBS.md:483-484`). The rules for v2 are as follows.
- **A folded-name `venueId` is never an identity.** Two distinct OpenAlex sources with one display name share one `venueId` (a collision), and one renamed source gets two `venueId`s (a split). v2 reads `venueId` only to join to the name inside one run (§5.1).
- **`venueId`s from two sources are never compared.** `scv1` IDs hash the source into their preimage (`StableIds.scala:339-357`), so equality across sources is impossible by construction. A DBLP journal ID and a DBLP booktitle ID with one name also differ, by their tag.
- **The provider `S` ID is not emitted.** It is within-source only, and P1 forbids within-source pairs, so a key on it could never form a pair (narrowest reading, PC-24). It is not read.
- **WV keys say only that two folded venue names share a year and a token prefix.** They never say "same venue". The feature names are `venue.name*` (`candidate-features-v2.md` §4).
- **Counting collisions.** v2 counts nothing new. A collision is visible upstream as J02 `VENUE_VARIANT` (one folded name seen with two external IDs, `JOBS.md:534`). In a WV block, a collision shows up as two OpenAlex members, which is a within-source pair: counted, not emitted.

## 6. Family `RA`: provider institution ID (MENTION)

### 6.1 Source fields, per source and per policy label

| Source and upstream label | Institution field | `IA(m)` |
|---|---|---|
| DBLP, `dblp-slice-v1` and `dblp-slice-v2` | None. J01 writes `affiliationsRaw = []` and no institution ID (`DblpFieldAssembly.scala:252`). DBLP person records are `UNSUPPORTED_RECORD_TYPE` | Always empty |
| OpenAlex, `openalex-slice-v2` | `authorships[i].institutions[j].id`, which J02 writes as a `MENTION_INSTITUTION` association with `toId = openalex:I<digits>` when the ID normalizes (`JOBS.md:473`; `StableIds.scala:418-422`) | See below |
| OpenAlex, `openalex-slice-v1` | The same field exists, but a v2 chain refuses an `openalex-slice-v1` upstream (§10) | Not an input |
| Crossref, ORCID | Out of scope (§1) | Not an input |

**`IA(m)`, the institution value set of a mention.** For mention `m`, `IA(m)` is the set of distinct pairs (`openalex-institution`, `I<digits>`), one for each J02 association with
- `kind = MENTION_INSTITUTION`,
- `fromId` equal to `m`'s `mentionId`, and
- `toId` of the form `openalex:` followed by `I` and one or more ASCII digits. The value is `toId` with the `openalex:` prefix removed.

The provenance check applies to every `MENTION_INSTITUTION` association whose `fromId` is `m`'s `mentionId`, whatever its `toId`: such an association whose `provenance.sources[0]` is not `m`'s source is a run integrity failure, not a policy case. An association that names no mention of the bound run enters no `IA`, and whether it fails the run is hadoop-engineer's integrity rule (consult record `phase-5a/43`, OQ-V2-3). A `toId` of any other form enters no key (none exists today: the association is written only when the ID normalizes).

**Namespaces.**
- `openalex-institution` is the only namespace in v2. It is a fixed literal, not a token (it contains `-`), as the v1 namespace literals are.
- **`ror` is deferred** (PC-28). `source-identifier-normalization-v1` never normalizes `ror` ("No grammar is documented", `SourceAssertions.scala:289-291`), so there is no normalized `ror` value to key on, and the raw text is not a key.
- **Name-derived affiliation keys are deferred** (PC-28). `affiliationsRaw` and institution display names are not read.

### 6.2 Key, applicability and missing values

| Level | Layout | `K` is empty when | Otherwise |
|---|---|---|---|
| 0 | `RA\|ns\|family\|i1-or-_\|value` | `family` is absent, or `IA(m)` is empty | one key per (`ns`, `value`) in `IA(m)` |

- `family` and `i1` are the mention's (`blocking-key-v1.md` §3). The name part means one institution alone never forms a block, as in `RW`.
- The trailing value is all the text after the fourth `|`, as in `RW` (`blocking-key-v1.md` §7). A `I<digits>` value cannot contain `|`, but the rule does not depend on that.
- `lastLevel(RA) = 0`. There is no ladder: an oversize `RA` block ends `OVERSIZE_UNEXPANDED`, as for RX, RW and WX.
- `RA` blocks cite no J04 group. J04 does not index `openalex-institution`.
- **Missing.** A mention with no family, or with empty `IA`, gets `NO_KEY` for `RA`. Every DBLP mention has empty `IA`.
- **One-sided evidence.** When only one side has `IA`, no pair forms through `RA`. Under P1 one side of every pair is DBLP, so **no real `RA` pair can form** (§11).
- **Conflicting and multi-valued.** A mention may have several institutions. Each gives one key. Several institutions are never a conflict. People hold several affiliations and move between institutions.
- **Too many institutions.** When `|K| > maxKeysPerSubject`, the mention gets `TOO_MANY_KEYS` for `RA`, with `keyCount = |K|`, and joins no `RA` block. Its other families are unaffected. No key is chosen, truncated or ranked.

## 7. Families, levels and tags under v2

| Family | Kind | Levels and tags | Last level | Source of rules |
|---|---|---|---|---|
| `R1` | MENTION | `R1`, `R1F`, `R1C` | 2 | `blocking-key-v1.md` §8 |
| `RX` | MENTION | `RX` | 0 | `blocking-key-v1.md` §8 |
| `RW` | MENTION | `RW` | 0 | `blocking-key-v1.md` §8 |
| `RA` | MENTION | `RA` | 0 | §6 |
| `W1` | WORK | `W1`, `W1Y`, `W1YA` | 2 | `blocking-key-v1.md` §8 |
| `W2` | WORK | `W2`, `W2A`, `W2AY` | 2 | `blocking-key-v1.md` §8 |
| `W3` | WORK | `W3`, `W3T` | 1 | `blocking-key-v1.md` §8 |
| `WX` | WORK | `WX` | 0 | `blocking-key-v1.md` §8 |
| `WV` | WORK | `WV`, `WVA`, `WVAT` | 2 | §5 |

- The 18 tags are distinct. No v2 tag equals a v1 tag.
- The family set is **label-scoped**: the label `blocking-key-v1` has exactly the first seven families of v1, and the label `blocking-key-v2` has these nine.

## 8. Outcomes, bounds, oversize and routing

- **Outcomes and order of evaluation.** `blocking-key-v1.md` §11, unchanged, applied to all nine families. `WV` and `RA` are "families other than R1" for step 3 (`TOO_MANY_KEYS`). `KEY_TOO_LONG` applies to every family and level.
- **Where the new outcomes occur.**
  - `NO_KEY`, `WV`: no `VN`, no `VS` (every venue token dropped), or no year.
  - `NO_KEY`, `RA`: no family, or empty `IA`.
  - `TOO_MANY_KEYS`, `RA`: more institutions than `maxKeysPerSubject`. For `WV` it is unreachable when `maxKeysPerSubject ≥ 1`.
  - `KEY_TOO_LONG`: any key of `WV` or `RA` above `maxKeyBytes` UTF-8 bytes.
  - `NO_FALLBACK_KEY` and `CONTEXT_KEY_OVERFLOW` do not occur in `WV` or `RA`.
- **Counter names.** v1 has 23 `(outcome, family)` names. v2 has 29: `NO_KEY` × 9, `KEY_TOO_LONG` × 9, `TOO_MANY_KEYS` × 8 (all but R1), `NO_FALLBACK_KEY` for R1 and W3, and `CONTEXT_KEY_OVERFLOW` for R1. hadoop-engineer derives the final counter list from this table and owns the per-job counter budget.
- **J05 level-job catalog, label-scoped.** The J05-L0/L1/L2 catalog also holds one `KEYS_<F>` counter per family. Before v2, both it and the `NOBLOCK_*` list were built from the global family list (`CandidateCounters.scala`:266-267, :284-289, :298-301; `JOBS.md:1283`).
  - Under `blocking-key-v1` it stays **exactly 46**: 9 ingest + `KEYS_<F>` × 7 + 23 `NOBLOCK_*` + `BLOCKS_<DISPOSITION>` × 4 + 3 (`PARENT_MEMBERSHIPS_IN`, `PARENTS_WITH_KEYS`, `SUBJECTS_IN`). Its names, order and values are unchanged.
  - Under `blocking-key-v2` it is **54**: 9 + `KEYS_<F>` × 9 (adding `KEYS_WV` and `KEYS_RA`) + 29 + 4 + 3. That is within the 64-per-job budget.
  - The family list that a counter catalog, a `touch` of the catalog (`CandidateCounters.scala`:386-389) or a counter sum (`CandidatePipeline.scala`:326, :353, :391) iterates must be the run label's list. If `WV` and `RA` were appended to one global family list, a v1 run would register `KEYS_WV`, `KEYS_RA` and six more `NOBLOCK_*` names at zero, its catalog would grow to 54, and its run-outcome counters would change. That breaks v1 byte-identity (§3).
- **Family iteration, label-scoped.** Three more sites iterate the families of a kind, and each must use the run label's list:
  - `BlockingFamily.forKind` filters the global `values` (`BlockingPolicy.scala`:47, :52-53). Under `blocking-key-v1` it must still return the three MENTION families `R1`, `RX`, `RW` and the four WORK families `W1`, `W2`, `W3`, `WX`, in that order.
  - Key evaluation: the J05-Li mapper loops over `forKind` (`CandidateBlockJobs.scala`:243). If `WV` and `RA` were in that loop under v1, a v1 run would evaluate them and write a `NO_KEY` coverage line for every subject, which changes v1 coverage bytes.
  - The level-0 invariant `PARENTS_WITH_KEYS + Σ NOBLOCK = Σ sides × families of their kind` multiplies by the `forKind` sizes (`CandidatePipeline.scala`:370-371). Under v1 the sizes stay 3 and 4. Under v2 they are 4 and 5.
- **Decoding is not iteration.** A wire family value is resolved by `WireEnumCompanion.fromWire`, which is `values.find` (`WireEnums.scala`:29), at `MatchCandidates.scala`:778, :1039, :1623, `CandidateBlockJobs.scala`:86, :144 and `CandidateJoinJobs.scala`:307. If that lookup knew only the seven v1 families, every v2 block, coverage and link line would be rejected. So decoding may resolve a family name against the **union** of all labels' families (nine). Resolving a name is not acceptance: every validation then checks the decoded family, tag and feature catalog against the record's own label's list (§3, PC-35), and every iteration (key evaluation, `forKind`, counter catalogs, `touch`, counter sums and the level-0 invariant) uses the run label's list. Only wire-name resolution uses the union.
- **Bounds.** No new configuration value or run parameter. `maxKeysPerSubject` and `maxKeyBytes` apply to the new families as in v1, and both can reduce coverage. Both are recorded, as in v1.
- **Blocks, oversize and dispositions.** `blocking-key-v1.md` §12, unchanged. Oversize means `memberCount > blockingMaxBlockSize` and nothing else. An oversize `WV` block at level 0 or 1 is `OVERSIZE_REKEYED`, and its members move to the next level. An oversize `WV` block at level 2, or any oversize `RA` block, is `OVERSIZE_UNEXPANDED`: it forms no pairs and is never truncated or sampled, and its members keep their other blocks.
- **Pairs.** Only `EXPANDED` blocks with at least one DBLP and one OpenAlex member form pairs (P1). One candidate per (kind, left, right) in `PairOrder`, citing every block that produced it.
- **Per-mention cap (P2).** Unchanged. `RA` blocks contribute partners like any other MENTION family, which under P1 means none.
- **Coverage provenance.** Exactly the subject's `SourceRef` and `policyVersion = blocking-key-v2`.

## 9. `rootKeyText` under v2

The v1 table and shape-only domain (`blocking-key-v1.md` §10) are unchanged for the seven v1 families. v2 adds the following.

| Family | Level | Input layout | Root |
|---|---|---|---|
| `WV` | 0 | `WV\|S\|y` | itself |
| `WV` | 1 | `WVA\|S\|y\|a` | `WV\|S\|y` |
| `WV` | 2 | `WVAT\|S\|y\|a\|s` | `WV\|S\|y` |
| `RA` | 0 | `RA\|ns\|f\|i\|value` | itself |

**Shape-only domain, additions.**
1. **Family.** Under `blocking-key-v2`: one of the nine families of §7. Under `blocking-key-v1`: one of its seven, as before.
2. **Level.** `0 ≤ level ≤ lastLevel(family)`, with `WV` 2 and `RA` 0.
3. **Splitting.** `RA` splits as `RW`: at least four `|`; the text before the fourth `|` gives four components, split at its three `|`; the trailing value is everything after the fourth `|`. `WV` splits at every `|`, keeping empty components, as every other non-identifier family does.
4. **Classes.** As `blocking-key-v1.md` §10 step 5, plus the class `INS`: exactly `openalex-institution`.
5. **Layouts:**

   | Family, level | Components, in order |
   |---|---|
   | WV, 0 | `WV`, `S`, `YEAR` |
   | WV, 1 | `WVA`, `S`, `YEAR`, `TOKEN-or-_` |
   | WV, 2 | `WVAT`, `S`, `YEAR`, `TOKEN-or-_`, `TOKEN-or-_` |
   | RA, 0 | `RA`, `INS`, `TOKEN`, `CP-or-_`, `VALUE` |

Not checked, as in v1: stopwords and the venue stoplist, numeric-token removal, letter presence, `bt` invariance, the year range, identifier grammar, and consistency between components. The year is `YEAR` at every WV level, never `_`.

## 10. The OpenAlex pin under v2

**Rule.**
- A candidate run with the label `blocking-key-v2` accepts exactly an `openalex-slice-v2` OpenAlex upstream, and an identifier run that records `openalex-slice-v2` for it.
- A candidate run with the label `blocking-key-v1` stays pinned to `openalex-slice-v1`, unchanged.
- Any other combination is REFUSED `UPSTREAM_SET_INCONSISTENT` before any write, as the v1 pin is today (`JOBS.md:1163`).
- DBLP upstream labels are unchanged: `dblp-slice-v1` or `dblp-slice-v2`, the one the pre-scan observes.

**Why v2 refuses `openalex-slice-v1`** (PC-23). Under `openalex-slice-v1` every OpenAlex `venueId` is None by construction. Venue features would then read `MISSING_*` for every OpenAlex side. That would look like source absence when it is extraction absence, which breaks the rule that MISSING means the value is absent in the bound record. One label per chain keeps MISSING honest and makes the chain's venue coverage interpretable.

**The seven review points of consult record `phase-5a/02` item 5, answered.**
1. **blocking-key-v1 byte-identity.** v1 never reads `venueId` (`blocking-key-v1.md:34`). **For every record that both OpenAlex labels accept**, `openalex-slice-v1` and `-v2` differ only in the venue fields, the `venues` file, the venue counters and the provenance label (`JOBS.md:368`, `:490`). So, for those records, no v1 key text depends on the OpenAlex label, and the v1-family key texts under v2 equal those under v1 (§3).
   - **The two labels do not accept the same lines.** `openalex-slice-v2` adds rejects that v1 does not have: every reject raised while visiting the v2-only fields (`JOBS.md:508`, `:512`). The ones named in `JOBS.md` are all `MALFORMED_FIELD`: `primary_location` present and not an object (`:481`); `primary_location.source` present and not an object (`:482`); and a wrong JSON type in `primary_location.source.id` or `primary_location.source.display_name` (`:487`). If the text check of `:508` also applies to `display_name`, an `INVALID_TEXT` there is v2-only too. hadoop-engineer states the complete list with the H6 report. Under v1 the whole `primary_location` key is only an `UNMAPPED_TOP_LEVEL_FIELD` tally (`:481`). For example, `"primary_location":"x"` or `"primary_location":{"source":5}` is published by v1 and rejected by v2. **Visit order** (`JOBS.md:512-514`). The v2-only fields are visited after `topics` and **before** `abstract_inverted_index` and `is_xpac` (`:512-513`). Step 4, `SCHEMA_FAILURE` then `BUNDLE_TOO_LARGE`, runs after every field visit (`:514`). So:
     - a line that v1 rejects at the line level, at a pre-count bound or at a field up to `topics` is rejected for the same reason under v2;
     - a line that v1 rejects at `abstract_inverted_index` or `is_xpac`, or in step 4, is still rejected under v2, but can be rejected earlier at a v2-only field, so its reason or field path can change. In particular a `BUNDLE_TOO_LARGE` reason can change to `MALFORMED_FIELD`: a line whose bundle exceeds `maxBundleBytes` (4 MiB, `:423`) and that holds `"primary_location":"x"` is `BUNDLE_TOO_LARGE` under v1 and `MALFORMED_FIELD` under v2;
     - **`BUNDLE_TOO_LARGE` is also a possible v2-only reject.** Under v2 the work line in the rendered bundle carries a non-null `venueId` where v1 writes null, so a line whose v1 bundle is just under the limit can exceed it under v2 only. The venue record itself is not rendered into the bundle (`SourceBundle.render`, called from `OpenAlexWorkAssembly.scala`; consult record `phase-5a/56`, finding 3);
     - every v2-only reject is a line that v1 accepts, and every line that v1 rejects is rejected under v2 (in step 4 because the v2 rendered bundle is never smaller in bytes than the v1 bundle of the same line).
   - **Consequence.** The subject sets of a v1 chain and a v2 chain over the same OpenAlex input can differ. A v1-family pair that involves a v2-only reject exists in the v1 chain and is absent from the v2 chain. So the pairs that `WV` and `RA` add are measured **inside the v2 run**, never by diffing against candidate-a (§11, H5, H6). Block IDs and `mc1` differ because the blocking label is in their preimage. The OpenAlex label itself is in neither preimage. Given the same snapshot label, the work and mention IDs do not depend on it either: `openalex:W…` work IDs and `mnt1:H(workId, position, rawName)` mention IDs come from fields that v1 and v2 extract alike. The J05s binding records the OpenAlex label as an upstream field. Required evidence: (a) a `blocking-key-v1` rerun byte-identical to candidate-a; (b) a test showing that, for one OpenAlex input normalized under both labels, every v1-family key text is equal under both blocking labels.
2. **`candidate-features-v1` WORK catalog entry 17, `venue.equal`.** It stays `NOT_APPLICABLE` in v1 and in v2. Its rationale is reworded in `candidate-features-v2.md` §4: cross-source venue identity is undefined. Name agreement gets new features, `venue.nameEqual`, `venue.nameTokenInter` and `venue.nameTokenUnion`. (There is no "§17" in `candidate-features-v1.md`. The cites at `JOBS.md:1163` and the Phase 4 report mean that entry.)
3. **Missing-value semantics.** A side whose bound record has no venue name is `MISSING` by side, never `NOT_APPLICABLE` and never 0. `NOT_APPLICABLE` is used only where the policy defines no value whatever the data: `venue.equal`, and the v1 rules. It never hides a present name, because the name features carry it. The same holds for institutions.
4. **R15 F10.** Neither the `S` ID nor the folded-name `venueId` is a venue identity in v2. Keys and features read the folded name text only. `venueId` is a join key inside one run, and the `S` ID is not read. Collisions are counted upstream as `VENUE_VARIANT`, and inside a block they are within-source pairs, counted and not emitted (§5.6).
5. **Cross-source venue.** v2 defines no venue normalization and no venue equality across sources. It defines only name-token agreement through the v1 text transform. Abbreviated names (common in DBLP) and full names (common in OpenAlex) will often not agree. That is a recall limit, never negative evidence (§13).
6. **`venues` output and `VENUE_*` counters.** J05s reads the J01 and J02 `venues` files, through the existing gates and hash binding, for the name join only. `VENUE_POPULATED`, `VENUE_ABSENT`, `PUBLISHED_VENUES`, `VENUE_VARIANT` and `VENUE_NAME_VARIANT` are diagnostics. They are not inputs to any key or feature. The evidence class is derived as today (`SYNTHETIC` if any upstream is, otherwise `REAL_SAMPLE_DERIVED`).
7. **Pin label and tests.** No separate pin label. The pin is part of the binding of each blocking label: `blocking-key-v1` binds `openalex-slice-v1` and `blocking-key-v2` binds `openalex-slice-v2`. `BlockingPolicy.binding` for v2 records it, and v1's binding is unchanged. Tests: `CandidateOpenAlexPinSpec` keeps its v1 cases unchanged. New cases cover a v2 chain on `openalex-slice-v2` (accepted), a v2 chain on `openalex-slice-v1` (refused `UPSTREAM_SET_INCONSISTENT`, nothing written) and a v1 chain on `openalex-slice-v2` (still refused). Frozen v1 evidence is reproduced with explicit `--openalex-policy openalex-slice-v1`.

## 11. What current inputs can demonstrate

Implementation coverage and real-data coverage are reported separately. Neither is a match rate.

| | Implementation (code and vectors) | Real-data coverage (tracked local inputs) |
|---|---|---|
| `WV` | Every level, outcome, the stoplist, numeric-token removal, `rootKeyText` and the features, on synthetic vectors (§14). A local v2 chain can run the family end to end | DBLP demo run `run-4e…d01` (S2, `dblp-slice-v1`): 10 `inproceedings` works, all 10 with a `venueId`, 2 distinct venues, no null year (counted by entity-resolution-engineer under work order 5A-ER-P1 from the tracked `works` and `venues` parts). The OpenAlex demo run `run-4e…d02` is `openalex-slice-v1`: 0 of 5 works have a venue. **No tracked `openalex-slice-v2` run exists.** The J02 spec observed `VENUE_POPULATED` 5, `PUBLISHED_VENUES` 2 and `VENUE_VARIANT` 0 on the same five-record pilot under v2 (`JOBS.md:1563`). So a v2 chain needs a new local J02 run under `openalex-slice-v2` over the tracked pilot input. It can test WV on at most 10 DBLP and 5 OpenAlex works. Whether any DBLP booktitle and OpenAlex display name share `VS` is **unknown until that J05 run**. Abbreviated DBLP booktitles make 0 a plausible result |
| `RA` | Every outcome, `TOO_MANY_KEYS`, `rootKeyText` and `affiliation.institutionInter` in all four statuses, on synthetic vectors | The OpenAlex demo run has 20 `MENTION_INSTITUTION` associations over 18 of its 19 mentions, 6 distinct `openalex:I…` IDs, and at most 2 per mention (counted by entity-resolution-engineer under work order 5A-ER-P1 from the tracked `associations` part). **Real cross-source `RA` pair yield is structurally 0:** DBLP mentions carry no institution (`DblpFieldAssembly.scala:252`), and P1 requires one DBLP member in every pair. RA blocks can only hold OpenAlex mentions, whose pairs are within-source, counted and not emitted. `affiliation.institutionInter` is `MISSING_*` on every real candidate |
| Not demonstrable | Blocking recall (no gold labels; the 4E pool is DOI-selected, record `phase-5a/02` §4.1). Crossref venue (refused). k=2000 (`REAL_RAW_EXTRACT`, refused as candidate input, and DBLP-only). Name-derived affiliation (deferred) | |

**Exit evidence for obligation #3**, as two separate lines:
- implementation: this policy accepted; independent vectors passing; a J05 run under `blocking-key-v2` that succeeds, plus the v1 byte-identity rerun;
- real-data coverage, all measured inside the one `blocking-key-v2` run:
  - the number of `EXPANDED` `WV` blocks with at least one DBLP and one OpenAlex member;
  - the **added pairs**: the candidates of that run whose citing blocks are all `WV` blocks (WORK) or all `RA` blocks (MENTION), so that no v1-family block of the same run produced them. Pointer-form candidates are counted through their `candidate-block-link-v1` lines. This is not a diff against candidate-a, whose subject set can differ (§10 point 1);
  - `RA` cross-source blocks and added `RA` pairs reported as 0, with the structural reason above;
  - the J02 reject counts, by reason, of the `openalex-slice-v2` run beside those of the `openalex-slice-v1` run over the same input (`run-4e…d02`), with the v2-only rejects of §10 point 1 named (`MALFORMED_FIELD`, and `BUNDLE_TOO_LARGE` or `INVALID_TEXT` where they occur) and every line whose reason changed between the labels. A difference is reported, not explained away.

## 12. Deferred, and gaps carried

- **G-4E-1** is narrowed, not closed. v2 emits a venue key and an affiliation key. A cross-source venue normalization does not exist, and there is no cross-source affiliation evidence on the DBLP side.
- Deferred to later labels: `ror` keys (needs a normalization rule for `ror`); name-derived affiliation keys from `affiliationsRaw`; venue abbreviation equivalence (for example `sigmod` against `management data`); provider venue IDs as keys (useful only if within-source pairs ever enter scope); name order (R-6); DBLP×DBLP pairs (P1; needed by obligation #4, scoping record `phase-5a/04` §E.5).
- RR-4E-1 (block and group IDs not re-resolved at rest) is carried unchanged.

## 13. Blocking opportunity is not identity evidence

These rules bind every consumer of a `blocking-key-v2` or `candidate-features-v2` output, including any Phase 5 scoring or decision policy.
- **No v2 key or feature alone suffices for ACCEPT.** That holds for a shared `WV` key, a shared `RA` key, `venue.nameEqual = 1` and `affiliation.institutionInter > 0`, alone or in any combination with each other. An ACCEPT needs evidence that a versioned scoring policy defines and the gold set evaluates.
- **Venue disagreement is never negative evidence.** Different keys, `venue.nameEqual = 0` and a `venue.nameTokenInter` of 0 do not support REJECT, lower a score, or move a pair toward non-identity. Known causes include DBLP abbreviations against provider full names; a series recorded instead of the book; a preprint server as the provider's primary location against the published venue; and a renamed venue.
- **Affiliation disagreement is never negative evidence.** People move and hold several affiliations. A missing institution never counts against a pair.
- **Absence is not evidence.** MISSING by side is never imputed as 0, as "different" or as "same". A pair with no `WV` or `RA` block is not a non-match. A within-source pair that is counted and not emitted is not a non-match. Neither is a withheld or oversize pair.
- **Name agreement is not venue identity.** A shared `WV` key or `venue.nameEqual = 1` can join two distinct venues that share a folded name (F10).
- A scoring policy that uses `venue.*` or `affiliation.*` must state how it keeps these rules. The consult review of that policy checks it.

## 14. Worked examples (SYNTHETIC)

**All values in this section are synthetic, made up for illustration.** No example is a real record. Institution IDs `I9000001` to `I9000003` and source IDs `S9000001` and `S9000002` are invented. Each example gives `VN` as the stored folded name.

### 14.1 WV keys

| # | Case | `VN`, year, `FF`, `s1` | `venueSignificant` | `WV` keys (L0 / L1 / L2) |
|---|---|---|---|---|
| V1 | Exact name, DBLP `article` journal | `bioinformatics`, 2020, `smith` (from `smith, jane`), `fast` (from title `a fast aligner for short reads`) | `bioinformatics` | `WV\|bioinformatics\|2020` / `WVA\|bioinformatics\|2020\|smith` / `WVAT\|bioinformatics\|2020\|smith\|fast` |
| V1' | The OpenAlex work, display name `Bioinformatics`, same year, same first author and title | as V1 | `bioinformatics` | Equal to V1 at every level. A cross-source pair forms if the L0 block is `EXPANDED` |
| V2 | Abbreviation, DBLP `inproceedings` booktitle | `sigmod conference`, 2019 | `sigmod` (`conference` stoplisted) | `WV\|sigmod\|2019` |
| V2' | Full name, OpenAlex | `proceedings of the 2019 international conference on management of data`, 2019 | `management`, `data` (`proceedings`, `international`, `conference` stoplisted; `of`, `the`, `on` stopwords; `2019` numeric) | `WV\|management data\|2019`. **No shared WV key with V2. Not negative evidence.** The pair can still form through W1, W2, W3 or WX |
| V3 | Book, DBLP `incollection` booktitle | `handbook of graph theory`, 2018 | `handbook`, `graph`, `theory` | `WV\|handbook graph theory\|2018` |
| V3' | Series, OpenAlex primary location | `lecture notes in computer science`, 2018 | `lecture`, `notes`, `computer`, `science` | `WV\|lecture notes computer\|2018` (first three). No shared key with V3 |
| V4 | Ordinal and year in the name | `25th annual symposium on x\|y systems`, 2021 | `x`, `y`, `systems` (`25th` ordinal; `annual`, `symposium` stoplisted; `on` stopword; `\|` is a separator) | `WV\|x y systems\|2021`. No component contains `\|` |
| V5 | Stoplist-only name | `proceedings`, 2020 | empty | `NO_KEY` (no `VS`). The `VN` is present, so the venue features are `PRESENT`, not MISSING (§5.5; `candidate-features-v2.md` §9.1 F6) |
| V6 | No year | `bioinformatics`, year null | `bioinformatics` | `NO_KEY` (year required at L0). The venue features are `PRESENT` and do not read the year (§5.5) |
| V7 | One-sided venue: DBLP `book` under `dblp-slice-v2` | absent | — | `NO_KEY`. The OpenAlex partner may have a WV key, but no pair forms through WV |
| V8 | No first author, no significant title token | `bioinformatics`, 2020, `FF` absent, `s1` absent | `bioinformatics` | `WV\|bioinformatics\|2020` / `WVA\|bioinformatics\|2020\|_` / `WVAT\|bioinformatics\|2020\|_\|_` |

**F10 folded-name collision (V9).** Three works, all year 2021:
- DBLP article `d`, journal `Journal of Systems`;
- OpenAlex work `a`, primary location `S9000001`, display name `Journal of Systems`;
- OpenAlex work `b`, primary location `S9000002`, display name `Journal of Systems`.

All three have `VN = journal of systems` and `venueSignificant = systems` (`journal` stoplisted, `of` a stopword), so all three key `WV|systems|2021`. `a` and `b` share one `venueId`, `scv1:H(OPENALEX, journal of systems)`, and J02 counts `VENUE_VARIANT`, because the name is seen with two external IDs. `d`'s `venueId` is the DBLP journal ID and is never compared with theirs. With `blockingMaxBlockSize ≥ 3` the block is `EXPANDED`:
- it forms the candidates (`d`, `a`) and (`d`, `b`);
- (`a`, `b`) is within-source, counted and not emitted.

Both candidates have `venue.nameEqual = 1`. At most one of `S9000001` and `S9000002` can be `d`'s venue, and the policy cannot tell which, because it never reads the `S` ID. That is why name agreement is not venue identity.

**Oversize routing (V10).** With `blockingMaxBlockSize = 2`, suppose four works key `WV|systems|2021`. That block is `OVERSIZE_REKEYED`. Each member is re-keyed at L1, for example `WVA|systems|2021|smith`. An L1 block of 2 members is `EXPANDED`. An oversize L2 block is `OVERSIZE_UNEXPANDED` and forms no pairs.

### 14.2 RA keys

OpenAlex mention `m`, `normalizedName` `li, wei` (`family` `li`, `g1` `wei`, `i1` `w`), with three `MENTION_INSTITUTION` associations to `openalex:I9000001`, `openalex:I9000002` and `openalex:I9000003`:
- `IA(m)` = {(`openalex-institution`, `I9000001`), (`openalex-institution`, `I9000002`), (`openalex-institution`, `I9000003`)}.
- With `maxKeysPerSubject ≥ 3`, `K` is, sorted: `RA|openalex-institution|li|w|I9000001`, `RA|openalex-institution|li|w|I9000002`, `RA|openalex-institution|li|w|I9000003`.
- **Too many institutions.** With `maxKeysPerSubject = 2`, `m` gets `TOO_MANY_KEYS` for `RA` with `keyCount` 3 and joins no `RA` block. Its R1, RX and RW outcomes are unchanged.
- A DBLP mention `wei li`: `IA` empty, so `NO_KEY` for `RA`.
- An OpenAlex mention with institutions but a name with no letter token, for example `0001`: `family` absent, so `NO_KEY` for `RA`.
- A block `RA|openalex-institution|li|w|I9000001` holding two OpenAlex mentions of different works is within-source: counted and not emitted.

### 14.3 `rootKeyText`

- (`WV`, 2, `WVAT|bioinformatics|2020|smith|fast`) gives `WV|bioinformatics|2020`.
- (`WV`, 1, `WVA|x y systems|2021|_`) gives `WV|x y systems|2021`.
- (`RA`, 0, `RA|openalex-institution|li|w|I9000001`) gives itself.
- (`WV`, 0, `WV|proceedings|2020`) gives itself. The stoplist is not checked.

No value:
- (`WV`, 0, `WV|a b c d|2020`): `S` holds 4 tokens.
- (`WV`, 0, `WV|systems|_`): the year may not be `_`.
- (`WV`, 1, `WVA|systems|2021|_|`): there are 5 components, and the layout has 4.
- (`WV`, 3, `WVAT|systems|2021|_|_`): the level is above `WV`'s last level, 2.
- (`RA`, 0, `RA|ror|li|w|x`): `ror` is not `INS`.
- (`RA`, 0, `RA|openalex-institution|li|w|`): the trailing value is empty.
- (`WV`, 0, `WV|systems|2021`) under the label `blocking-key-v1`: `WV` is not a v1 family.

## 15. POLICY CHOICES (v2)

PC-1 to PC-22 are in `blocking-key-v1.md` §19 and `candidate-features-v1.md` §11, and apply unchanged. PC-30 to PC-34 are in `candidate-features-v2.md` §11. PC-35 is below, after PC-29.

- **PC-23.** A `blocking-key-v2` chain accepts `openalex-slice-v2` only, and `blocking-key-v1` stays on `openalex-slice-v1`. Reason: §10. Under v1 extraction, a venue that is absent only because it was not extracted would read as MISSING. That violates consult point 3.
- **PC-24.** `WV` reads the folded venue name text only. It never reads `venueId` (except to join inside one run), the `S` ID, `venueType`, the source or `recordType`. Journal and booktitle names share one key space. Reason: F10 (a name hash is not an identity), source-scoped IDs can never agree across sources, J02 records no venue type (`venueType` None), and the `S` ID is within-source only under P1.
- **PC-25.** Venue tokens drop all-digit tokens and ordinal tokens (`Nd`+ followed by `st`, `nd`, `rd` or `th`). Reason: provider venue names embed the edition year and ordinal ("2019", "25th"), and DBLP booktitles usually do not. The year is a separate key component. Title rules keep digit tokens (PC-6) and are not changed.
- **PC-26.** The 14-entry venue stoplist of §5.3, applied after the 17 title stopwords. Reason: these words name the kind of serial or event, not the venue, and leaving them in would make `VS` start with `proceedings` or `international` for most provider names. **Not evaluated.** Its effect is measured by the first v2 J05 run, and any change needs a new label.
- **PC-27.** The year is required at `WV` level 0. Level 1 adds `FF-or-_` and level 2 adds `s1-or-_`. Reason: a venue alone gives blocks of thousands (k=2000: 2,001 works in one venue), and the year is the coarsest component that every venue shares with its works. This follows scoping record `phase-5a/04` §A.2.
- **PC-28.** `RA` keys on `openalex-institution` values only, and includes the mention's `family` and `i1`. `ror` and name-derived affiliation keys are deferred. Reason: `ror` has no normalized value under `source-identifier-normalization-v1`, and raw affiliation strings would need a normalization that does not exist. The name part keeps one institution from blocking all its authors together, as `RW` does for a work.
- **PC-29.** A side with no venue name, or no institution, is MISSING whatever the cause. Causes include a DBLP record type that J01 gives no venue, DBLP's lack of affiliations, and a blank OpenAlex display name. `recordType` is not read. Reason: consult point 3 (absent stays MISSING by side, never NOT_APPLICABLE). Record-type compatibility is a Phase 5 scoring matter (`candidate-features-v1.md` §5).
- **PC-35.** v1-labelled records encode and decode byte-identically, and the published candidate schemas keep their `-v1` names (§3). Validation of family, tag and feature catalog becomes scoped to each record's own label. Only the internal side codec gets a new schema, `candidate-side-v2`. Reason: the published records already carry their blocking and feature labels, and v2 changes no field, field order or type of them, only the values that a label allows. This follows the `openalex-slice` v1/v2 precedent: both labels write `work-v1` records (§4) and carry the label in each record's provenance (`JOBS.md:368`). A new published schema version would change no byte of a v2 record's meaning and would add a second codec to keep in step. domain-engineer implements this choice.

## 16. Implementation work items and consult review points

Every item was a proposal for the orchestrator to route. None is authorized by this document. On human order `phase-5a/00` §4 the items were implemented locally against the code-reviewer-approved text (record `phase-5a/25`) under work orders 5A-DOM-1 (domain), 5A-TE-1 (test) and 5A-HE-1 (hadoop) and their repairs, and the human accepted the reviewed behaviour in order `phase-5a/68`. The items keep their original wording as the specification of that work, except that D6 now states the implemented design where it left a choice, and descriptions of the code before v2 are in the past tense.

**domain-engineer** (`modules/core/**`). Shared source for `core` (Scala 3) and `core212` (Scala 2.12). No version-specific root. No Scala 3 `enum`, no `given`/`using`, no 2.13-only API. Both variants compile and pass the same tests.
- D1. `BlockingFamily`: add `WV` (WORK, last level 2) and `RA` (MENTION, last level 0) as **label-scoped** members. The v1 family list stays exactly the seven v1 families, in its current order. Every consumer that iterates or validates families takes the list of the run's or record's label, never one global list that includes `WV` and `RA` (§8). That covers record validation, key evaluation in the J05-Li mapper (`CandidateBlockJobs.scala`:243), `BlockingFamily.forKind` (`BlockingPolicy.scala`:47, :52-53), the level-0 invariant (`CandidatePipeline.scala`:370-371), counter catalogs, `touch` and counter sums. The one exception is decoding: wire-name resolution (`fromWire`, `WireEnums.scala`:29) may resolve against the union of all labels' families, so that a v2 record decodes, and validation against the record's own label follows it (§8).
- D1a. Published codecs (PC-35, §3): a record labelled `blocking-key-v1` encodes and decodes byte-identically, and one that names `WV`, `RA`, their tags or a `venue.name*` feature is rejected. A record labelled `blocking-key-v2` is checked against the v2 sets. **Label pairs:** before v2 the codecs that carry both labels checked each label against its allowlist alone (`MatchCandidates.scala`:1374-1375 for `match-candidate-v1`, :1751-1752 for `candidate-overflow-v1`, :2069-2070 for the side codec, D4). The overflow codec and the match-candidate codec must also reject any (`blockingPolicyVersion`, `featureSetVersion`) pair other than the two of `candidate-features-v2.md` §10: (`blocking-key-v1`, `candidate-features-v1`) and (`blocking-key-v2`, `candidate-features-v2`). For example, a `match-candidate-v1` WORK record with `blocking-key-v2`, `candidate-features-v1` and the 18 v1 WORK features is rejected. The schema versions `candidate-block-v1`, `candidate-coverage-v1`, `match-candidate-v1`, `candidate-block-link-v1` and `candidate-overflow-v1` are unchanged.
- D2. The v2 key functions: the venue token pipeline (§5.3) with the stoplist as a constant, the `WV` ladder, the `RA` key, and `rootKeyText` for both (§9). The v1 functions are unchanged.
- D3. `BlockingPolicy.supported` gains `blocking-key-v2`. The v2 binding records `unicode` 13.0, `candidate-side-v2` and the OpenAlex label `openalex-slice-v2` (§10). The v1 binding is unchanged.
- D4. `candidate-side-v2` as a new internal codec (`candidate-features-v2.md` §7). `candidate-side-v1` stays byte-unchanged. Label pairs (`candidate-features-v2.md` §10): `candidate-side-v1` accepts only (`blocking-key-v1`, `candidate-features-v1`), and `candidate-side-v2` accepts only (`blocking-key-v2`, `candidate-features-v2`). A v1-labelled side's bytes and decoded value are unchanged; only a side with any other label pair is newly rejected. Before v2, `fromSides` took both labels from the left side (`MatchCandidates.scala`:1246-1247, :1269-1270). It must require that the two sides carry equal `blockingPolicyVersion` and equal `featureSetVersion`, and must fail otherwise.
- D5. `CandidateFeatures` for `candidate-features-v2`: MENTION 22 and WORK 21 entries, in name order, with the allowed-status checks. The v1 catalog is unchanged.
- D6. Contract tests: every existing v1 vector and codec test passes unchanged, and the v1 SHA-256 pins still match; a v1-labelled record of each published schema round-trips to the same bytes, and the same record with `WV` or `RA` is rejected; the v2 vectors, including a supplementary `Nd` venue token (§5.3); the vocabulary check over the full v2 catalog; and `cbk1` and `mc1` differ between labels for the same key text and pair. Family scoping (§8): under `blocking-key-v1` the family list and `forKind` still equal the current seven, three MENTION (`R1`, `RX`, `RW`) and four WORK (`W1`, `W2`, `W3`, `WX`), in that order; a v2 family name decodes, and the record is then rejected under the v1 label. The implemented design keeps `values` and the one-argument `forKind` as exactly the seven v1 families and resolves wire names through a separate union decode table (`BlockingFamily.AllLabels`). So the seven-family assertions of `BlockingPolicySpec.scala`:205-239 and the vocabulary test of `BlockingPolicySpec.scala`:357-385 (names from `values` at :372-373, count at :380) stay in place with unchanged expected values. Under the other design, with `values` made the union, both would have moved to the v1 list and v1 `forKind`, with the same expected values. Mixed labels (D1a, D4), one negative test each: a match-candidate record and an overflow record with (`blocking-key-v2`, `candidate-features-v1`), and with (`blocking-key-v1`, `candidate-features-v2`), are rejected; a `candidate-side-v1` with the v2 pair or a mixed pair is rejected; a `candidate-side-v2` with the v1 pair or a mixed pair is rejected; `fromSides` with a v1 side and a v2 side fails. The JDK `Character.getType` and `Normalizer` values are exposed for the harness, as in v1.

**hadoop-engineer** (`modules/hadoop/**`).
- H1. A candidate-run parameter for the blocking label, recorded in the manifest and in `candidate-run-completion-v1`. Committed reproduction commands must not change meaning: `blocking-key-v1` stays the default, or the parameter is required.
- H2. The per-label OpenAlex pin (§10), refused before any write, with `CandidateOpenAlexPinSpec` extended.
- H3. Under `blocking-key-v2` only, J05s also reads J01 `venues`, and J02 `venues` and `associations`, through the existing gates and hash binding, with the venue-join and association integrity checks of §§5.1 and 6.1. Under v1 it reads nothing new.
- H4. Label-scoped J05-Li counter catalogs (§8): under `blocking-key-v2`, `KEYS_<F>` × 9 (with `KEYS_WV` and `KEYS_RA`) and the 29 `(outcome, family)` names, 54 in all; under `blocking-key-v1`, exactly the current 46, unchanged in names, order and values. `CandidateCounterBudgetSpec` measures both. Any other v2-only counter (for example for the H3 joins) is hadoop-engineer's, within the 64-per-job budget, and absent from every v1 catalog.
- H5. A local v2 chain: S2 DBLP; a new J02 run of the tracked OpenAlex pilot under `openalex-slice-v2`; an identifier run over both; and a candidate run under `blocking-key-v2`. Also a `blocking-key-v1` rerun byte-identical to candidate-a. The added `WV` and `RA` pairs are computed inside the v2 candidate run, as candidates whose citing blocks are all `WV` or all `RA` (§11), never by a diff against candidate-a.
- H6. The real-data coverage lines of §11 reported separately from the implementation lines: `EXPANDED` WV blocks with at least one DBLP and one OpenAlex member; the added pairs measured inside the v2 run (§11); RA reported as 0 with its reason; and the J02 reject counts by reason under `openalex-slice-v2` beside those of the `openalex-slice-v1` run over the same input, with the complete list of v2-only reject paths (§10 point 1) and every line whose reason changed between the labels (§11).
- H7. The wording fix at `JOBS.md:1163`: "`candidate-features-v1` §17" becomes "WORK catalog entry 17, `venue.equal`". documentation-engineer owns the same fix in the Phase 4 report.

**test-engineer** (`tests/**`).
- T1. An independent standard-library Python reference for the WV and RA key texts, `rootKeyText`, the venue features and `affiliation.institutionInter`. It is derived from these two documents only, under the Unicode harness rule of §2 with the 4C-ER-C1 reading.
- T2. Adversarial vectors: abbreviation against full name (V2); series against book (V3); an ordinal and a year in a name (V4); an all-digit token and an ordinal built from a supplementary `Nd` code point such as U+1D7CE (dropped, §5.3); a stoplist-only name (V5) with its `PRESENT` venue features (`candidate-features-v2.md` F6); a missing year (V6); a one-sided venue (V7); absent `FF` and `s1` (V8); the F10 collision of two `S` IDs (V9); oversize routing to level 2 and `OVERSIZE_UNEXPANDED` (V10); `|`, `_` and U+0000 in a venue name; a venue name above `maxKeyBytes`; institutions above `maxKeysPerSubject`; a family-less mention with institutions; and every status of every new feature.
- T3. v1 regression: the frozen `candidate-*.expected.json` vectors and the v1 policy pins unchanged.

**code-reviewer**: only after the entity-resolution-engineer consult review below.

**Consult review points that entity-resolution-engineer will check** on the domain, hadoop and test diffs:
1. v1 byte-identity: unchanged v1 vectors and pins, v1-labelled records byte-identical under the `-v1` schemas (PC-35), and the candidate-a rerun, part by part.
2. Label scoping: no `WV` or `RA` record, counter or tag under `blocking-key-v1`, and no mixed label pair (`candidate-features-v2.md` §10).
3. The venue join reads name text only. `venueId` is never compared across sides and is never a key component. The `S` ID, `venueType` and `recordType` are never read.
4. The stoplist, numeric-token rule and ladder exactly as in §5, with no extra normalization, and the all-`Nd` and ordinal checks iterating code points, never UTF-16 units.
5. MISSING by side for every absent venue name and empty `IA`, never imputed. A present `VN` with no `VS` or no year is `NO_KEY` for `WV` and `PRESENT` for the venue features (§5.5). `NOT_APPLICABLE` only for `venue.equal` and the unchanged v1 rules.
6. The pin is enforced per label and refused before any write.
7. The J05-Li catalog under `blocking-key-v2` is 54 names: `KEYS_<F>` × 9 (with `KEYS_WV` and `KEYS_RA`) and the 29 `(outcome, family)` names of §8, plus the unchanged ingest, disposition and three other counters. Under `blocking-key-v1` it stays exactly 46, unchanged.
8. The Unicode harness covers every new input, `rootKeyText` NFD and NFC included.
9. Implementation and real-data coverage are reported separately, and RA's structural 0 is stated with its reason.
10. No output, report or documentation reads a v2 key, block or feature as identity or as negative evidence (§13).
11. Shared source compiles and passes in both `core` and `core212`, with no version-specific root.
