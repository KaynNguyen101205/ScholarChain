# Policy `candidate-features-v2`

| Item | Value |
|---|---|
| Label | `candidate-features-v2` |
| Owner | `entity-resolution-engineer` (policy). Code: `domain-engineer` in `modules/core` (`CandidateFeatures`), shared by `core` (Scala 3) and `core212` (Scala 2.12). |
| Status | **ACCEPTED by human order `phase-5a/68` (2026-11-08), including PC-23 to PC-35. Frozen.** The accepted behaviour is the behaviour reviewed in records `phase-5a/25` (this text, code-reviewer APPROVE) and `phase-5a/66` (the hadoop implementation, code-reviewer APPROVE). Any behaviour change needs a new label. The text after the reviewed version differs only by the wording-only pre-freeze batch of work order 5A-ER-P3 (`docs/agent-runs/phase-05/phase-5a/69-er-prefreeze-wording-order.txt`). Written under work order 5A-ER-P1 (`docs/agent-runs/phase-05/phase-5a/06-er-blocking-key-v2-order.txt`). A run made before this acceptance, or from an uncommitted tree, is not accepted evidence (consult record `phase-5a/56`, finding 8). |
| Companion | `blocking-key-v2.md` in this directory. Its §0 conventions, its notation `WIDV(w)` and its character rules (§2, with the 4C-ER-C1 reading folded in) apply here. |
| Predecessor | `candidate-features-v1.md`, SHA-256 `6069a14b01719c09ca5fcf83abf8c6420af2062f6a24033639a33e9f609200ca`. It is **not modified** and stays frozen. "By reference" means the text of that pinned file. |
| Build variants | Shared `modules/core` source, compiled as `core` (Scala 3) and `core212` (Scala 2.12). Nothing here needs a version-specific root. Both variants must compile and pass the same tests. |

**Candidate generation only; not identity, not a match.** A feature is a measured fact about two records that a blocking key brought together. It is not a score, a similarity judgement, a threshold, a confidence, a match decision or evidence of identity. This label combines no feature into anything. The rules of `blocking-key-v2.md` §13 bind every consumer: no v2 feature alone suffices for ACCEPT, and venue or affiliation disagreement, or absence, is never negative evidence.

## 0. What changes from v1

- **Unchanged.** Every v1 feature keeps its name, kind, definition, allowed statuses and missing rule (`candidate-features-v1.md` §§3-4), except the two entries named below. The representation, kinds, statuses and their precedence (§1), the shared definitions (§2) except §2.8, the group and conflict citations (§6) and the vocabulary rule (§8) are v1's.
- **Redefined.** MENTION entry 1, `affiliation.institutionInter`. In v1 it is always `NOT_APPLICABLE`. In v2 it is computed from provider institution IDs, with MISSING by side (§3).
- **Kept, rationale reworded.** WORK catalog entry 17 of v1, `venue.equal`. It stays always `NOT_APPLICABLE` (§4).
- **Added.** Three WORK entries: `venue.nameEqual`, `venue.nameTokenInter` and `venue.nameTokenUnion` (§4).
- **Citation correction.** `candidate-features-v1.md` has sections 1 to 11 only. The "`candidate-features-v1` §17" cited at `modules/hadoop/JOBS.md:1163` and in the Phase 4 report means **WORK catalog entry 17, `venue.equal`** (`candidate-features-v1.md`:170, :191). This document always names it that way. The owners of those two citations are hadoop-engineer and documentation-engineer (consult record `phase-5a/02`, U8).
- **Catalog sizes.** A MENTION pair carries exactly 22 entries (as in v1). A WORK pair carries exactly 21 (18 in v1, plus 3).

## 1. Values, kinds and statuses

`candidate-features-v1.md` §1, unchanged:
- every feature is `(name, status, value)`, with an integer value present exactly when the status is `PRESENT`;
- the kinds are `COUNT`, `FLAG` and `DISTANCE`;
- the status precedence is `NOT_APPLICABLE`, then `MISSING_LEFT`, `MISSING_RIGHT` or `MISSING_BOTH`, then `PRESENT`;
- each entry lists its allowed statuses, and any other status is invalid;
- the catalog is closed and in name order (ascending under unsigned UTF-8 byte order);
- features are pair-local.

**Never imputed.** A `MISSING_*` or `NOT_APPLICABLE` feature has no value. No consumer may read it as 0, as "different" or as "same" (consult record `phase-5a/02` item 1(c)). Ratios are computed from the inter and union counts, and only when both are `PRESENT`.

**Pair-local, restated for v2.** The new features read the two `candidate-side-v2` values only. They do not read blocks, block sizes, the run's bounds or any corpus statistic. In particular, a mention whose `RA` keys were withheld by `TOO_MANY_KEYS` still carries its full `IA` on its side, and `affiliation.institutionInter` is computed from it.

## 2. Shared definitions

`candidate-features-v1.md` §2, unchanged except §2.8, with the Unicode obligations of `blocking-key-v2.md` §2 and the 4C-ER-C1 reading folded in there. Any reference used for a feature records every code point it passed to `bt` or `tokens` (input, NFD and NFC forms), and the harness derives that set on the JDK.

**§2.8 under v2.** A subject **was seen** when J05s wrote a `candidate-side-v2` for it in the `blocking-key-v2` run. The rest of `candidate-features-v1.md` §2.8 applies unchanged: both sides of every candidate were seen, so `exactId.conflictsLeft` and `exactId.conflictsRight` are always `PRESENT`.

New derived values, from `blocking-key-v2.md`:
- **`VN(w)`**, the venue name of a work: the folded `normalizedName` of its venue, joined inside the bound run (`blocking-key-v2.md` §5.1). It is absent when the work has no `venueId`.
- **`venueSignificant(w)`**: the venue tokens after numeric-token, stopword and venue-stoplist removal (`blocking-key-v2.md` §5.3). It is defined when `VN(w)` is present, and may be empty.
- **`VT(w)`**, the venue token set: the distinct elements of `venueSignificant(w)`. Every element is used, not only the first three (PC-31). An empty `VT` built from a present `VN` is a present value with count 0 (PC-10 applies).
- **The venue features do not read `VS` or the year.** Their only MISSING condition is an absent `VN`. A work with a present `VN` and no `VS` (every venue token dropped), or with no year, gets `NO_KEY` for `WV` (`blocking-key-v2.md` §5.5), and its venue features are still `PRESENT`. This agrees with `blocking-key-v2.md` §14.1 V5 and V6.
- **`IA(m)`**, the institution value set of a mention: the distinct (`openalex-institution`, `I<digits>`) pairs of `blocking-key-v2.md` §6.1. A pair is equal to another only when both parts are equal. DBLP mentions always have an empty `IA`.

## 3. Catalog for MENTION pairs (22 entries, in name order)

| # | Name | Kind | Allowed statuses | v2 rule |
|---|---|---|---|---|
| 1 | `affiliation.institutionInter` | COUNT | `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` | **Redefined**, below |
| 2 | `coauthor.keyInter` | COUNT | as v1 | v1 entry 2 |
| 3 | `coauthor.keyUnion` | COUNT | as v1 | v1 entry 3 |
| 4 | `exactId.conflictsLeft` | COUNT | as v1 | v1 entry 4 |
| 5 | `exactId.conflictsRight` | COUNT | as v1 | v1 entry 5 |
| 6 | `exactId.orcidDisjoint` | FLAG | as v1 | v1 entry 6 |
| 7 | `exactId.orcidShared` | FLAG | as v1 | v1 entry 7 |
| 8 | `name.familyEditDistance` | DISTANCE | as v1 | v1 entry 8 |
| 9 | `name.familyEqual` | FLAG | as v1 | v1 entry 9 |
| 10 | `name.firstGivenEqual` | FLAG | as v1 | v1 entry 10 |
| 11 | `name.foldedEqual` | FLAG | as v1 | v1 entry 11 |
| 12 | `name.initialsCompatible` | FLAG | as v1 | v1 entry 12 |
| 13 | `name.tokenInter` | COUNT | as v1 | v1 entry 13 |
| 14 | `name.tokenUnion` | COUNT | as v1 | v1 entry 14 |
| 15 | `position.left` | COUNT | as v1 | v1 entry 15 |
| 16 | `position.right` | COUNT | as v1 | v1 entry 16 |
| 17 | `teamSize.left` | COUNT | as v1 | v1 entry 17 |
| 18 | `teamSize.right` | COUNT | as v1 | v1 entry 18 |
| 19 | `work.exactIdShared` | FLAG | as v1 | v1 entry 19 (its `WV(w)` is `WIDV(w)` in v2 notation) |
| 20 | `work.titleTokenInter` | COUNT | as v1 | v1 entry 20 |
| 21 | `work.titleTokenUnion` | COUNT | as v1 | v1 entry 21 |
| 22 | `work.yearDistance` | DISTANCE | as v1 | v1 entry 22 |

"As v1" means the allowed-status list of `candidate-features-v1.md` §3 for that entry, unchanged.

1. **`affiliation.institutionInter`** (redefined). Inputs: `IA(L)`, `IA(R)`.
   - MISSING by side when the side's `IA` is empty: `MISSING_BOTH` when both are empty, `MISSING_LEFT` when only the left is, `MISSING_RIGHT` when only the right is.
   - Otherwise `PRESENT` with `|IA(L) ∩ IA(R)|`.
   - It is never `NOT_APPLICABLE` in v2.
   - A DBLP side always has an empty `IA`, so under P1 every real candidate gets `MISSING_LEFT`, `MISSING_RIGHT` or `MISSING_BOTH`. `PRESENT` is reachable only on synthetic sides (`blocking-key-v2.md` §11).
   - A value of 0 means two mentions with institutions and no shared institution ID. It is not negative evidence (`blocking-key-v2.md` §13).
   - `IA` pairs are compared as literals (§2) and pass through neither `bt` nor `tokens`, so a reference records no code points for this entry (§2; confirmation record `phase-5a/50`, point 2).

## 4. Catalog for WORK pairs (21 entries, in name order)

| # | Name | Kind | Allowed statuses | v2 rule |
|---|---|---|---|---|
| 1 | `authors.countLeft` | COUNT | as v1 | v1 entry 1 |
| 2 | `authors.countRight` | COUNT | as v1 | v1 entry 2 |
| 3 | `authors.firstFamilyEqual` | FLAG | as v1 | v1 entry 3 |
| 4 | `authors.keyInter` | COUNT | as v1 | v1 entry 4 |
| 5 | `authors.keyUnion` | COUNT | as v1 | v1 entry 5 |
| 6 | `authors.positionalFamilyEqualCount` | COUNT | as v1 | v1 entry 6 |
| 7 | `exactId.conflictsLeft` | COUNT | as v1 | v1 entry 7 |
| 8 | `exactId.conflictsRight` | COUNT | as v1 | v1 entry 8 |
| 9 | `exactId.doiDisjoint` | FLAG | as v1 | v1 entry 9 |
| 10 | `exactId.doiShared` | FLAG | as v1 | v1 entry 10 |
| 11 | `title.foldedEqual` | FLAG | as v1 | v1 entry 11 |
| 12 | `title.tokenCountLeft` | COUNT | as v1 | v1 entry 12 (PC-11 still awaits human confirmation) |
| 13 | `title.tokenCountRight` | COUNT | as v1 | v1 entry 13 |
| 14 | `title.tokenInter` | COUNT | as v1 | v1 entry 14 |
| 15 | `title.tokenUnion` | COUNT | as v1 | v1 entry 15 |
| 16 | `title.tokensEqual` | FLAG | as v1 | v1 entry 16 |
| 17 | `venue.equal` | FLAG | `NOT_APPLICABLE` | v1 WORK catalog entry 17, definition unchanged, rationale reworded below |
| 18 | `venue.nameEqual` | FLAG | `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` | **New** |
| 19 | `venue.nameTokenInter` | COUNT | `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` | **New** |
| 20 | `venue.nameTokenUnion` | COUNT | `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` | **New** |
| 21 | `year.distance` | DISTANCE | as v1 | v1 entry 18 |

Name order check: `venue.equal` < `venue.nameEqual` (`e` U+0065 < `n` U+006E); `venue.nameEqual` < `venue.nameTokenInter` (`E` U+0045 < `T` U+0054); `venue.nameTokenInter` < `venue.nameTokenUnion` (`I` U+0049 < `U` U+0055); `venue.nameTokenUnion` < `year.distance`.

17. **`venue.equal`.** Inputs: none. Always `NOT_APPLICABLE` (PC-30). **Reworded rationale:** v2 defines no venue identity across sources. Venue IDs are scoped by source, so they can never be equal across sources. The OpenAlex folded-name `venueId` is not an identity (R15 F10, `blocking-key-v2.md` §5.6). The v1 rationale ("OpenAlex `venueId` is None") is false under `openalex-slice-v2` and is not the reason in v2. The present venue names are not hidden by this status. They are measured by entries 18 to 20.
18. **`venue.nameEqual`.** Inputs: `VN(L)`, `VN(R)`. MISSING by side when the side's `VN` is absent. Otherwise `PRESENT` with 1 when the two stored folded names are equal as code point sequences, else 0 (PC-32). A 1 is name agreement, not venue identity.
19. **`venue.nameTokenInter`.** Inputs: `VN(L)`, `VN(R)`, and from them `VT(L)`, `VT(R)`. MISSING by side when the side's `VN` is absent. Otherwise `PRESENT` with `|VT(L) ∩ VT(R)|`. An empty `VT` from a present name counts 0 (PC-10, PC-31).
20. **`venue.nameTokenUnion`.** As entry 19, with `|VT(L) ∪ VT(R)|`. It may be 0, when both names have no significant venue token.

The statuses of entries 18, 19 and 20 always agree for one pair, because all three are MISSING exactly when a `VN` is absent.

## 5. Not in the catalog

Everything listed in `candidate-features-v1.md` §5, minus "cross-source venue" as a name measure, which entries 18 to 20 now give. Also not in v2:
- the venue of a mention's work on MENTION pairs;
- an institution union count (PC-34);
- any `ror`-based or name-derived affiliation feature;
- venue type, record type and the provider `S` ID;
- any venue-abbreviation equivalence.

## 6. Group and conflict citations

`candidate-features-v1.md` §6, unchanged. Institutions and venue names are not carried values `CV(x)`. No J04 group exists for them, and they add nothing to `exactGroupIds` or `exactConflictIds`.

## 7. Binding: `candidate-side-v2`

`candidate-side-v2` is a new internal core codec. It is never published. Its wire format, field names and schema version string are domain-engineer's. `CandidateFeatures.binding` for v2 pins it. `candidate-side-v1` is not changed and stays bound to v1. The published candidate schemas keep their `-v1` versions, and v1-labelled records stay byte-identical (`blocking-key-v2.md` §3, PC-35).

A `candidate-side-v2` carries everything `candidate-features-v1.md` §7 requires of a `candidate-side-v1`, and also:

| Value | MENTION side | WORK side | Read by |
|---|---|---|---|
| `VN`, the venue name text (folded `normalizedName`), or absent | — (always absent) | yes | `WV` keys; `venue.name*` |
| `IA`, the institution values as (namespace, value) pairs, strictly ascending under `UnsignedUtf8` by namespace then value, distinct, possibly empty | yes | — (always empty) | `RA` keys; `affiliation.institutionInter` |

- `blockingPolicyVersion` is `blocking-key-v2`, and `featureSetVersion` is `candidate-features-v2`.
- A feature computed from a decoded side must equal the feature computed from the upstream records by these rules.
- The namespace of every `IA` element is exactly `openalex-institution`, and its value is `I` followed by one or more ASCII digits. Any other element is invalid.

## 8. Vocabulary check

Rule (`candidate-features-v1.md` §8): no family or feature name contains `score`, `confidence`, `probability`, `decision`, `accept`, `reject`, `threshold`, `same`, `identity`, `resolved` or `link`.

I re-checked, as case-insensitive substrings, every name that this label set adds or changes:
- the feature names `affiliation.institutionInter`, `venue.equal`, `venue.nameEqual`, `venue.nameTokenInter`, `venue.nameTokenUnion`;
- the families `WV`, `RA` and the tags `WV`, `WVA`, `WVAT`, `RA`;
- the namespace literal `openalex-institution`;
- the labels `blocking-key-v2`, `candidate-features-v2`, `candidate-side-v2`.

**None contains a banned word.** Every v1 name is unchanged and was checked in v1. The kinds, statuses, outcomes and dispositions are unchanged. An implementation's catalog test repeats this check over the full v2 catalog: 22 MENTION names, 21 WORK names, 9 families and 18 tags.

## 9. Worked examples (SYNTHETIC)

**All values in this section are synthetic, made up for illustration.** No example is a real record. In each pair, assume `PairOrder` puts the DBLP side on the left unless stated. The rows refer to the key examples of `blocking-key-v2.md` §14.

### 9.1 Venue features

| # | Left `VN` | Right `VN` | `VT(L)`, `VT(R)` | `venue.equal` | `venue.nameEqual` | `venue.nameTokenInter` | `venue.nameTokenUnion` |
|---|---|---|---|---|---|---|---|
| F1 | `bioinformatics` | `bioinformatics` | {bioinformatics}, {bioinformatics} | `NOT_APPLICABLE` | `PRESENT` 1 | `PRESENT` 1 | `PRESENT` 1 |
| F2 | `sigmod conference` | `proceedings of the 2019 international conference on management of data` | {sigmod}, {management, data} | `NOT_APPLICABLE` | `PRESENT` 0 | `PRESENT` 0 | `PRESENT` 3 |
| F3 | `handbook of graph theory` | `lecture notes in computer science` | {handbook, graph, theory}, {lecture, notes, computer, science} | `NOT_APPLICABLE` | `PRESENT` 0 | `PRESENT` 0 | `PRESENT` 7 |
| F4 | `data and knowledge engineering` | `data & knowledge engineering` | {data, knowledge, engineering}, the same | `NOT_APPLICABLE` | `PRESENT` 0 | `PRESENT` 3 | `PRESENT` 3 |
| F5 | `data knowl. eng.` | `data & knowledge engineering` | {data, knowl, eng}, {data, knowledge, engineering} | `NOT_APPLICABLE` | `PRESENT` 0 | `PRESENT` 1 | `PRESENT` 5 |
| F6 | `proceedings` | `proceedings` | {}, {} | `NOT_APPLICABLE` | `PRESENT` 1 | `PRESENT` 0 | `PRESENT` 0 |
| F7 | absent (DBLP `book`) | `bioinformatics` | —, {bioinformatics} | `NOT_APPLICABLE` | `MISSING_LEFT` | `MISSING_LEFT` | `MISSING_LEFT` |
| F8 | `bioinformatics` | absent (OpenAlex, blank display name) | {bioinformatics}, — | `NOT_APPLICABLE` | `MISSING_RIGHT` | `MISSING_RIGHT` | `MISSING_RIGHT` |
| F9 | absent (DBLP `phdthesis`) | absent (OpenAlex, no `primary_location`) | — | `NOT_APPLICABLE` | `MISSING_BOTH` | `MISSING_BOTH` | `MISSING_BOTH` |
| F10 | `journal of systems` (DBLP `d`) | `journal of systems` (OpenAlex `a`, `S9000001`) | {systems}, {systems} | `NOT_APPLICABLE` | `PRESENT` 1 | `PRESENT` 1 | `PRESENT` 1 |

Notes:
- **F2, F3 and F5** are the abbreviation and series-against-book cases. Their 0 or low values are recall limits. They are **never negative evidence** (`blocking-key-v2.md` §13).
- **F4.** The stored names differ, so `nameEqual` is 0. `and` is a stopword and `&` is a separator, so the token sets are equal and the two works share the key `WV|data knowledge engineering|<year>` when the years match.
- **F6.** The names are equal and the token sets are empty. The union of 0 gives no ratio, and the consumer must not invent one. Each side is `blocking-key-v2.md` §14.1 V5: `NO_KEY` for `WV` because there is no `VS`, but the `VN` is present, so every venue feature is `PRESENT`, never MISSING (`blocking-key-v2.md` §5.5). The pair can exist only through a v1 family.
- **F7 to F9.** A feature is MISSING by side and never imputed. The pair may still exist through the v1 families.
- **F10** is the R15 F10 collision of `blocking-key-v2.md` §14 V9. The candidate (`d`, `b`) gets exactly the same values. The features cannot tell which of `S9000001` and `S9000002`, if either, is `d`'s venue.

### 9.2 `affiliation.institutionInter`

| # | Left | Right | Status | Value |
|---|---|---|---|---|
| A1 | DBLP mention, `IA` {} | OpenAlex mention, `IA` {(`openalex-institution`, `I9000001`)} | `MISSING_LEFT` | — |
| A2 | OpenAlex mention, `IA` {(`openalex-institution`, `I9000001`)}, on the left by `PairOrder` | DBLP mention, `IA` {} | `MISSING_RIGHT` | — |
| A3 | DBLP mention, `IA` {} | OpenAlex mention with no institution, `IA` {} | `MISSING_BOTH` | — |
| A4 | **Synthetic side only** (unreachable under P1 with real sources): `IA` {(`openalex-institution`, `I9000001`), (`openalex-institution`, `I9000002`)} | `IA` {(`openalex-institution`, `I9000002`), (`openalex-institution`, `I9000003`)} | `PRESENT` | 1 |
| A5 | **Synthetic side only**: `IA` {(`openalex-institution`, `I9000001`)} | `IA` {(`openalex-institution`, `I9000003`)} | `PRESENT` | 0 (not negative evidence) |
| A6 | OpenAlex mention `li, wei` with three institutions, `RA` withheld by `TOO_MANY_KEYS` (`blocking-key-v2.md` §14.2) | DBLP mention | `MISSING_RIGHT` or `MISSING_LEFT`, by `PairOrder` | — (the side still carries all three values; features are pair-local) |

A1 to A3 and A6 are the only statuses a real candidate can have under P1. A4 and A5 exist so that `domain-engineer` and `test-engineer` can exercise `PRESENT` on synthetic sides. Their `candidate-side-v2` values are valid as codec values; no real J05s run produces them.

The other 21 MENTION features and the 18 v1 WORK features (`venue.equal` included) of any v2 pair have the values that `candidate-features-v1.md` gives for the same two sides. For example, the worked example of `candidate-features-v1.md` §9 is unchanged under v2, except that its `affiliation.institutionInter` row reads `MISSING_BOTH` (neither mention there has an institution), and its WORK pair adds the three `venue.name*` entries, which read `MISSING_BOTH` because neither work there has a venue (consult record `phase-5a/43`, OQ-V2-1).

## 10. Label pairing

- `blocking-key-v2`, `candidate-features-v2`, `candidate-side-v2` and an `openalex-slice-v2` OpenAlex upstream go together. `blocking-key-v1`, `candidate-features-v1`, `candidate-side-v1` and `openalex-slice-v1` go together. No run mixes them. A record whose two labels are from different pairs is invalid.
- The v1 features stay producible, byte-identical, under the v1 labels (`blocking-key-v2.md` §3).
- `mc1` includes both labels, so a v2 candidate has a new ID. Evaluation keys on the semantic pair (`blocking-key-v2.md` §3).

## 11. POLICY CHOICES (v2 features)

PC-1 to PC-22 are in the v1 files. PC-23 to PC-29 and PC-35 are in `blocking-key-v2.md` §15.

- **PC-30.** `venue.equal` stays always `NOT_APPLICABLE` in v2, with a reworded rationale, and name agreement goes to new entries. Reason: the order requires every v1 feature unchanged. "Equal" claims venue identity, which v2 does not define across sources (F10, and source-scoped IDs). The consult allowed either keeping it `NOT_APPLICABLE` with a new rationale or defining new venue features (record `phase-5a/02` item 5, point 2). v2 does both, so no present value is hidden.
- **PC-31.** Venue token features use the set of all distinct `venueSignificant` tokens, after numeric-token, stopword and venue-stoplist removal, not only the first three used by `VS`. An empty set from a present name is `PRESENT` with 0. Reason: features measure agreement over the whole name, while keys need a short prefix. Using the key's token rules keeps one definition of a venue token. Empty-from-present follows PC-10.
- **PC-32.** `venue.nameEqual` compares the stored folded names, as `title.foldedEqual` does for titles. Reason: it is the strict equality next to the token-set measures. F4 shows the two can differ.
- **PC-33.** `candidate-side-v2` carries `VN` on WORK sides only and `IA` on MENTION sides only. Reason: no v2 key or feature reads the venue of a mention's work or the institutions of a work. Carrying them would bind fields that nothing reads.
- **PC-34** (accepted with PC-23 to PC-35 by human order `phase-5a/68`). v2 adds no `affiliation.institutionUnion`. Reason: the work order names `affiliation.institutionInter` only, and under P1 the feature is MISSING on every real pair, so no ratio can be formed on real data yet. Without a union count, Phase 5 cannot form an institution ratio. If one is wanted, it needs a new label.
