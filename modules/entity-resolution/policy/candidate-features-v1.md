# Policy `candidate-features-v1`

| Item | Value |
|---|---|
| Label | `candidate-features-v1` |
| Owner | `entity-resolution-engineer` (policy). Code: `domain-engineer` in `modules/core` (`CandidateFeatures`), shared by `core` (Scala 3) and `core212` (Scala 2.12). |
| Status | Frozen for 4E by work order 4E-ER-POLICY-1 (step 1 of `next-slice-4e/15`), as repaired by 4E-ER-POLICY-2 (findings F1-F4 of `phase-4e/04-code-reviewer-policy-report-01.md`). Changing a name, kind, definition, allowed status or missing rule, or this label, needs a new label and an `entity-resolution-engineer` consult review before `code-reviewer`. |
| Companion | `blocking-key-v1.md` in this directory. Its §0 conventions, citation style and character rules apply here. |

**Candidate generation only; not identity, not a match.** A feature is a measured fact about two records that a blocking key brought together. It is not a score, a similarity judgement, a threshold, a confidence, a match decision or evidence of identity. Phase 4 combines no feature into anything.

## 1. Values, kinds and statuses

- **Representation** (`09:64`, X2). Every feature is `(name, status, value)`. `value` is an integer (64-bit) or absent. There are no doubles, booleans or strings. Phase 5 computes any ratio from the inter and union counts (`03:89`).
- **Kinds** (`12:110`):

  | Kind | Values |
  |---|---|
  | `COUNT` | an integer ≥ 0 |
  | `FLAG` | 0 or 1 |
  | `DISTANCE` | an integer ≥ 0 |

- **Statuses**, in order of precedence (`09:47-53`, A6, `12:111-115`). Evaluate them in this order and take the first that applies:
  1. `NOT_APPLICABLE`: the policy defines no value for this pair, whatever data exist.
  2. `MISSING_LEFT`, `MISSING_RIGHT` or `MISSING_BOTH`: an input the feature needs is absent on the left side only, the right side only, or both.
  3. `PRESENT`.
- **A value is present exactly when the status is `PRESENT`.**
- **Allowed statuses.** Each catalog entry lists the statuses it allows. A feature with any other status is invalid, and validation rejects it (`10:96`, `12:116`).
- **Closed catalog.** A MENTION pair carries exactly the 22 MENTION entries of §3, and a WORK pair exactly the 18 WORK entries of §4. Each entry appears once, in name order: ascending under unsigned UTF-8 byte order, which for these ASCII names is code point order. Adding, removing or renaming an entry needs a new label.
- **Pair-local.** A feature reads the two sides (§7) only. No feature reads a block, a block size, block membership, the run's bounds or any corpus statistic. The conflict counts depend on J04 output for the bound snapshots, which is part of the sides.

## 2. Shared definitions

### 2.1 Left and right

The candidate's sides are in `PairOrder` canonical order: `leftId < rightId` under `UnsignedUtf8`, strictly (`03:83`, `12:159`). **Left** is the side whose subject ID is `leftId`, and **Right** is the side whose subject ID is `rightId`. Every name ending in `Left`, `.left`, `Right` or `.right` reads that side (`09:57`, A11). The symmetric features do not depend on the order.

### 2.2 Name, title, year and author values

These come from `blocking-key-v1.md` and are not redefined here:
- §2: the classes, `bt` and `tokens`, defined by Unicode 13.0 data. The Unicode obligations of `blocking-key-v1.md` §2 bind every feature that reads them: a reference on other tables is valid only where the comparing harness has verified each code point it used, with the same scope as `blocking-key-v1.md` §2 (every code point passed to `bt` or `tokens`, in input, NFD and NFC form, and every code point classified under its §10 step 5, with the set derived by the harness on the JDK), and any difference or missing code point fails the gate;
- §3: for a name, `family`, `given`, `g1`, `i1` and the whole token list `nameTokens(bt(n))`;
- §4: `titleTokens`;
- §5: `FF` (first-author family) and the year.

Additional derived values:
- **Initials** of a name: the list of the first code points of the elements of `given`, in order.
- **Team size** of a work: the number of entries in its `authors`.
- **Name token set** `NT`: the distinct elements of the whole name token list.
- **Title token set** `TT`: the distinct elements of `titleTokens`. Titles are compared as sets of distinct tokens, not as multisets (POLICY CHOICE PC-20).

### 2.3 Sets

- A set holds distinct elements under string equality, which is equality of code point sequences. For a pair of (namespace, value), both parts must be equal.
- `|X|` is the number of elements. `X ∩ Y` and `X ∪ Y` are the usual set intersection and union.
- An empty set built from a present field is a present value: its count is 0 (POLICY CHOICE PC-10). An input is **absent** only where an entry below says so.

### 2.4 Levenshtein distance and the 128-code-point limit

- `lev(a, b)` is the least number of single-code-point insertions, deletions and substitutions, each costing 1, that turn the code point sequence of `a` into that of `b` (`03:97`). There is no transposition. A supplementary code point counts as one, never as two UTF-16 units.
- **Policy constant: 128.** A family longer than 128 code points makes `name.familyEditDistance` `NOT_APPLICABLE` (`09:50`). A family of exactly 128 code points is measured.

### 2.5 Coauthor and author keys

- The **author key** of an author with a family is the string `family + "|" + i1`, with `_` for an absent `i1` (POLICY CHOICE PC-13). An author with no family has no author key. Because `family` and `i1` never contain `|` or `_`, the key is unambiguous. It is internal to the feature computation and never written out.
- **`CK(m)`**, the coauthor keys of a mention: the set of author keys of the other authors of the mention's own work, meaning every entry of `authors` whose `position` differs from the mention's (`03:102`).
- **`AK(w)`**, the author keys of a work: the set of author keys of all its authors.

### 2.6 Identifier value sets

From `blocking-key-v1.md` §6, using only observations of the bound identifier run's J03 `observations`:
- `OX(m)`: the distinct `orcid` values observed on mention `m`;
- `WV(w)`: the distinct (`namespace`, value) pairs observed on work `w` in the work namespaces `doi` and `openalex-work`;
- `DX(w)`: the distinct `doi` values observed on work `w`.

### 2.7 Conflict scopes S, K and M

`C(x)` is the set of distinct `conflictId`s of the J04 `conflicts` whose scope contains subject `x` (`09:75-80`, `12:118`). **Oversize conflicts are included.** Their scope scalars stay when their lists are empty, so the scope is always exact. A conflict's scope contains `x` as follows:

| Scope | Conflict `kind` | Contains `x` when |
|---|---|---|
| S | `MULTIPLE_VALUES_ON_SUBJECT` | the conflict's `subjectId` is `x`'s subject ID, and its (`sourceType`, `snapshot`, `recordId`) is `x`'s source (POLICY CHOICE PC-9, `blocking-key-v1.md` §19) |
| K | `KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT` | `x` is a WORK, and `x` has an observation of the conflict's (`namespace`, `normalizedValue`) whose source has the conflict's `sourceType` and `snapshot` |
| M | `KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD` | `x` is a MENTION, and `x` has an observation of the conflict's (`namespace`, `normalizedValue`) whose source has the conflict's `sourceType`, `snapshot` and `recordId` |

- An S conflict can contain a WORK or a MENTION. A K conflict contains WORKs only, and an M conflict MENTIONs only.
- A mention's set does not include its work's conflicts.
- The observations used are those of every indexed namespace (`doi`, `openalex-work`, `orcid`, `openalex-author`) that J03 published.

### 2.8 When a side was seen

A subject **was seen** when J05s wrote a `candidate-side-v1` for it. J06a forms pairs only from sides, so both sides of every candidate were seen. So `exactId.conflictsLeft` and `exactId.conflictsRight` are always `PRESENT`, and 0 is a real value meaning "no conflict scope contains this subject" (`09:80`).

## 3. Catalog for MENTION pairs (22 entries, in name order)

`L` and `R` are the left and right mentions, `wL` and `wR` their works. "MISSING by side" means: `MISSING_BOTH` when the condition holds on both sides, `MISSING_LEFT` when on the left only, `MISSING_RIGHT` when on the right only.

| # | Name | Kind | Allowed statuses |
|---|---|---|---|
| 1 | `affiliation.institutionInter` | COUNT | `NOT_APPLICABLE` |
| 2 | `coauthor.keyInter` | COUNT | `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` |
| 3 | `coauthor.keyUnion` | COUNT | `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` |
| 4 | `exactId.conflictsLeft` | COUNT | `PRESENT` |
| 5 | `exactId.conflictsRight` | COUNT | `PRESENT` |
| 6 | `exactId.orcidDisjoint` | FLAG | `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` |
| 7 | `exactId.orcidShared` | FLAG | `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` |
| 8 | `name.familyEditDistance` | DISTANCE | `NOT_APPLICABLE`, `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` |
| 9 | `name.familyEqual` | FLAG | `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` |
| 10 | `name.firstGivenEqual` | FLAG | `NOT_APPLICABLE`, `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` |
| 11 | `name.foldedEqual` | FLAG | `PRESENT` |
| 12 | `name.initialsCompatible` | FLAG | `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` |
| 13 | `name.tokenInter` | COUNT | `PRESENT` |
| 14 | `name.tokenUnion` | COUNT | `PRESENT` |
| 15 | `position.left` | COUNT | `PRESENT` |
| 16 | `position.right` | COUNT | `PRESENT` |
| 17 | `teamSize.left` | COUNT | `PRESENT` |
| 18 | `teamSize.right` | COUNT | `PRESENT` |
| 19 | `work.exactIdShared` | FLAG | `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` |
| 20 | `work.titleTokenInter` | COUNT | `PRESENT` |
| 21 | `work.titleTokenUnion` | COUNT | `PRESENT` |
| 22 | `work.yearDistance` | DISTANCE | `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` |

Definitions. Each entry gives its inputs, then the status rule in precedence order.

1. **`affiliation.institutionInter`.** Inputs: none. Always `NOT_APPLICABLE` in 4E (`09:49`, `09:82`). DBLP `inproceedings` mentions carry no affiliation, and no cross-source affiliation normalization exists (G-4E-1).
2. **`coauthor.keyInter`.** Inputs: the other authors of each mention's work. MISSING by side when the mention's work has no other author, that is, team size 1 (`03:102`, POLICY CHOICE PC-14). Otherwise `PRESENT` with `|CK(L) ∩ CK(R)|`.
3. **`coauthor.keyUnion`.** As entry 2, with `|CK(L) ∪ CK(R)|`.
4. **`exactId.conflictsLeft`.** Inputs: `C(L)`. Always `PRESENT` with `|C(L)|` (§2.7, §2.8).
5. **`exactId.conflictsRight`.** As entry 4, with `|C(R)|`.
6. **`exactId.orcidDisjoint`.** Inputs: `OX(L)`, `OX(R)`. MISSING by side when the side's `OX` is empty (`03:105`). Otherwise `PRESENT` with 1 when `OX(L) ∩ OX(R)` is empty, else 0.
7. **`exactId.orcidShared`.** As entry 6, with 1 when `OX(L) ∩ OX(R)` is non-empty, else 0. When both are `PRESENT`, `orcidShared + orcidDisjoint = 1`. Neither is a conflict outcome (`03:138`).
8. **`name.familyEditDistance`.** Inputs: each `family`. `NOT_APPLICABLE` when either side has a `family` longer than 128 code points, even if the other side has none (`09:50`). Otherwise MISSING by side when the side has no `family` (POLICY CHOICE PC-21). Otherwise `PRESENT` with `lev(family(L), family(R))`.
9. **`name.familyEqual`.** Inputs: each `family`. MISSING by side when the side has no `family` (POLICY CHOICE PC-16). Otherwise `PRESENT` with 1 when the families are equal, else 0.
10. **`name.firstGivenEqual`.** Inputs: each `g1`. `NOT_APPLICABLE` when either side has a `g1` of exactly one code point, that is, an initial, even if the other side has no `g1` (`09:51`, POLICY CHOICE PC-17). Otherwise MISSING by side when the side has no `g1` (`09:52`). Otherwise `PRESENT` with 1 when the `g1` values are equal, else 0.
11. **`name.foldedEqual`.** Inputs: each `normalizedName`, a required field. Always `PRESENT` with 1 when the two `normalizedName` values are equal as stored, else 0 (`03:95`).
12. **`name.initialsCompatible`.** Inputs: each initials list. MISSING by side when the side has no given token (`03:98`). Otherwise `PRESENT` with 1 when one initials list is a prefix of the other, else 0. Equal lists are prefixes of each other (POLICY CHOICE PC-19).
13. **`name.tokenInter`.** Inputs: `NT(L)`, `NT(R)` (`03:100`). Always `PRESENT` with `|NT(L) ∩ NT(R)|` (PC-10).
14. **`name.tokenUnion`.** As entry 13, with `|NT(L) ∪ NT(R)|`.
15. **`position.left`.** Inputs: the left mention's `position`. Always `PRESENT` with that value, which is 0-based.
16. **`position.right`.** As entry 15, for the right mention.
17. **`teamSize.left`.** Inputs: `wL`'s `authors`. Always `PRESENT` with the team size of `wL`.
18. **`teamSize.right`.** As entry 17, for `wR`.
19. **`work.exactIdShared`.** Inputs: `WV(wL)`, `WV(wR)`. MISSING by side when the side's work has no work-namespace observation, that is, its `WV` is empty (`09:81`). Otherwise `PRESENT` with 1 when `WV(wL) ∩ WV(wR)` is non-empty, else 0. Two distinct subjects that carry one key always form a J04 group, and the pair is cross-source, so 1 means exactly that "the two works are in one cross-source J04 group" (`03:104`, POLICY CHOICE PC-18).
20. **`work.titleTokenInter`.** Inputs: `TT(wL)`, `TT(wR)`. Always `PRESENT` with `|TT(wL) ∩ TT(wR)|` (PC-10, PC-20).
21. **`work.titleTokenUnion`.** As entry 20, with `|TT(wL) ∪ TT(wR)|`.
22. **`work.yearDistance`.** Inputs: each work's `year`. MISSING by side when the side's work has no year. Otherwise `PRESENT` with `|year(wL) − year(wR)|`.

## 4. Catalog for WORK pairs (18 entries, in name order)

`L` and `R` are the left and right works.

| # | Name | Kind | Allowed statuses |
|---|---|---|---|
| 1 | `authors.countLeft` | COUNT | `PRESENT` |
| 2 | `authors.countRight` | COUNT | `PRESENT` |
| 3 | `authors.firstFamilyEqual` | FLAG | `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` |
| 4 | `authors.keyInter` | COUNT | `PRESENT` |
| 5 | `authors.keyUnion` | COUNT | `PRESENT` |
| 6 | `authors.positionalFamilyEqualCount` | COUNT | `PRESENT` |
| 7 | `exactId.conflictsLeft` | COUNT | `PRESENT` |
| 8 | `exactId.conflictsRight` | COUNT | `PRESENT` |
| 9 | `exactId.doiDisjoint` | FLAG | `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` |
| 10 | `exactId.doiShared` | FLAG | `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` |
| 11 | `title.foldedEqual` | FLAG | `PRESENT` |
| 12 | `title.tokenCountLeft` | COUNT | `PRESENT` |
| 13 | `title.tokenCountRight` | COUNT | `PRESENT` |
| 14 | `title.tokenInter` | COUNT | `PRESENT` |
| 15 | `title.tokenUnion` | COUNT | `PRESENT` |
| 16 | `title.tokensEqual` | FLAG | `PRESENT` |
| 17 | `venue.equal` | FLAG | `NOT_APPLICABLE` |
| 18 | `year.distance` | DISTANCE | `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` |

Definitions:

1. **`authors.countLeft`.** Inputs: `L`'s `authors`. Always `PRESENT` with the team size of `L`.
2. **`authors.countRight`.** As entry 1, for `R`.
3. **`authors.firstFamilyEqual`.** Inputs: each `FF`. MISSING by side when the side has no `FF`: it has zero authors (`03:114`), or its author at position 0 has no family (POLICY CHOICE PC-3). Otherwise `PRESENT` with 1 when `FF(L) = FF(R)`, else 0.
4. **`authors.keyInter`.** Inputs: `AK(L)`, `AK(R)`. Always `PRESENT` with `|AK(L) ∩ AK(R)|` (PC-10, PC-13).
5. **`authors.keyUnion`.** As entry 4, with `|AK(L) ∪ AK(R)|`.
6. **`authors.positionalFamilyEqualCount`.** Inputs: both author lists. Always `PRESENT` with the number of positions `p` with `0 ≤ p < min(team size of L, team size of R)` where the authors at position `p` of both works have a family and the families are equal (`09:57`, A11; POLICY CHOICE PC-15).
7. **`exactId.conflictsLeft`.** Inputs: `C(L)`. Always `PRESENT` with `|C(L)|`.
8. **`exactId.conflictsRight`.** As entry 7, with `|C(R)|`.
9. **`exactId.doiDisjoint`.** Inputs: `DX(L)`, `DX(R)`. MISSING by side when the side's `DX` is empty (`03:115`). Otherwise `PRESENT` with 1 when `DX(L) ∩ DX(R)` is empty, else 0.
10. **`exactId.doiShared`.** As entry 9, with 1 when `DX(L) ∩ DX(R)` is non-empty, else 0.
11. **`title.foldedEqual`.** Inputs: each `normalizedTitle`, a required field. Always `PRESENT` with 1 when the two values are equal as stored, else 0.
12. **`title.tokenCountLeft`.** Inputs: `TT(L)`. Always `PRESENT` with `|TT(L)|`, the number of distinct title tokens (POLICY CHOICE PC-11).
13. **`title.tokenCountRight`.** As entry 12, for `R`.
14. **`title.tokenInter`.** Inputs: `TT(L)`, `TT(R)`. Always `PRESENT` with `|TT(L) ∩ TT(R)|` (PC-20).
15. **`title.tokenUnion`.** As entry 14, with `|TT(L) ∪ TT(R)|`.
16. **`title.tokensEqual`.** Inputs: both `titleTokens` lists. Always `PRESENT` with 1 when the two lists are equal element by element, in order and with repeats, else 0 (POLICY CHOICE PC-12). Two empty lists are equal. This is 1 exactly when the two works have equal `W1` key text or both have no title token.
17. **`venue.equal`.** Inputs: none. Always `NOT_APPLICABLE` in 4E (`09:82`). Venue IDs are scoped by source, and OpenAlex `venueId` is None (G-4E-1).
18. **`year.distance`.** Inputs: each `year`. MISSING by side when the side has no year. Otherwise `PRESENT` with `|year(L) − year(R)|`.

There is no title edit distance, because its cost grows with the product of title lengths (`03:111`).

## 5. Not in the catalog

Not available or not Phase 4 features (`03:119-128`): DBLP affiliation, cross-source venue, citation neighborhood, arXiv and Semantic Scholar IDs, OpenAlex author ID on the DBLP side, homonym suffix, source reliability (a Phase 5 prior) and record-type compatibility (Phase 5 policy). DBLP ORCIDs are sparse (G2), so `exactId.orcid*` is mostly `MISSING`.

## 6. Group and conflict citations on a candidate

These record fields are defined by `09:44` (A5) and `12:153-154`. Their record shape is domain-engineer's.

- **Carried values `CV(x)`** of a side:
  - a MENTION side carries its own `orcid` and `openalex-author` values, as (`namespace`, value) pairs, and `WV` of its work;
  - a WORK side carries `WV` of itself.
- **`exactGroupIds`**: the `groupId` of every J04 group whose (`namespace`, `normalizedValue`) is in `CV(left) ∩ CV(right)`, whichever block produced the pair. Oversize groups count. Sorted ascending under `UnsignedUtf8`, distinct, possibly empty. For a mention pair this includes the work-namespace group that the two mentions' works share.
- **`exactConflictIds`**: `C(left) ∪ C(right)`, sorted ascending under `UnsignedUtf8`, distinct, possibly empty.
- Neither list excludes, suppresses, ranks or labels anything (P3, `blocking-key-v1.md` §16).

## 7. Binding: what a `candidate-side-v1` must carry

Features are computed once per pair, from the two `candidate-side-v1` values that J05s wrote, together with their J04 attachments (`12:171`, `10:143-147`, `14:78-82`). `candidate-side-v1` is an internal core codec, never published. Its wire format, field names and schema version string are domain-engineer's. `CandidateFeatures.binding` pins its schema version, so a change to its fields needs a new feature label.

A side must carry the following values, or the upstream fields this policy derives them from. Either way, a feature computed from a decoded side must equal the feature computed from the upstream records by these rules.

| Value | MENTION side | WORK side | Read by |
|---|---|---|---|
| Subject kind, subject ID, source `SourceRef` | yes | yes | side order, conflict scopes |
| `normalizedName` of the subject | yes | — | `name.*`, R1, RW |
| `position` of the subject | yes | — | `position.*`, coauthor selection |
| `normalizedTitle` and `year` of the (own) work | yes | yes | `work.*`, `title.*`, `year.distance`, W keys |
| For each author of the (own) work, in position order: position and `normalizedName` (or its `family` and `i1`) | yes | yes | team size, `CK`, `AK`, `FF`, R1C |
| `OX` and the mention's `openalex-author` values | yes | — | RX, `exactId.orcid*`, `exactGroupIds` |
| `WV` of the (own) work | yes | yes | RW, WX, `work.exactIdShared`, `exactId.doi*`, `exactGroupIds` |
| For each carried (`namespace`, value): the J04 `groupId` when a group exists | yes | yes | block citation, `exactGroupIds` |
| `C(x)`, the conflict IDs whose scope contains the subject | yes | yes | `exactId.conflicts*`, `exactConflictIds` |

The labels `blocking-key-v1` and `candidate-features-v1` are carried by the records, not by individual features.

## 8. Vocabulary check

Rule (`12:178-181`): no family or feature name contains `score`, `confidence`, `probability`, `decision`, `accept`, `reject`, `threshold`, `same`, `identity`, `resolved` or `link`.

I re-checked, as case-insensitive substrings, every name in this label set:
- the 22 MENTION feature names and the 18 WORK feature names;
- the 7 families (`R1`, `RX`, `RW`, `W1`, `W2`, `W3`, `WX`) and the 14 level tags (`R1`, `R1F`, `R1C`, `RX`, `RW`, `W1`, `W1Y`, `W1YA`, `W2`, `W2A`, `W2AY`, `W3`, `W3T`, `WX`);
- the kinds, the statuses, the outcomes and the dispositions;
- the two labels.

**None contains a banned word.** The former `authors.samePositionFamilyEqualCount` is `authors.positionalFamilyEqualCount` (`09:57`). An implementation's catalog test repeats this check.

## 9. Worked example

Computed from the rules above. Suppose the left side is a DBLP mention and the right side an OpenAlex mention:
- **Left:** `normalizedName` `jürgen müller` at position 0 of a work with authors `jürgen müller` and `anna schmidt`. The title is `a survey of graph databases`, the year 2019, and `WV = {(doi, 10.1/abc)}`.
- **Right:** `j. muller` at position 1 of a work with authors `anna schmidt`, `j. muller` and `bo li`. The title is `a survey of graph databases.`, the year 2020, and `WV = {(doi, 10.1/abc)}`.

Neither mention has an ORCID, and no conflict touches either one.

| Name | Status | Value |
|---|---|---|
| `affiliation.institutionInter` | `NOT_APPLICABLE` | — |
| `coauthor.keyInter` | `PRESENT` | 1 (`schmidt\|a`) |
| `coauthor.keyUnion` | `PRESENT` | 2 |
| `exactId.conflictsLeft` | `PRESENT` | 0 |
| `exactId.conflictsRight` | `PRESENT` | 0 |
| `exactId.orcidDisjoint` | `MISSING_BOTH` | — |
| `exactId.orcidShared` | `MISSING_BOTH` | — |
| `name.familyEditDistance` | `PRESENT` | 0 (`muller`, `muller`) |
| `name.familyEqual` | `PRESENT` | 1 |
| `name.firstGivenEqual` | `NOT_APPLICABLE` | — (right `g1` is `j`) |
| `name.foldedEqual` | `PRESENT` | 0 |
| `name.initialsCompatible` | `PRESENT` | 1 (`[j]`, `[j]`) |
| `name.tokenInter` | `PRESENT` | 1 |
| `name.tokenUnion` | `PRESENT` | 3 |
| `position.left` | `PRESENT` | 0 |
| `position.right` | `PRESENT` | 1 |
| `teamSize.left` | `PRESENT` | 2 |
| `teamSize.right` | `PRESENT` | 3 |
| `work.exactIdShared` | `PRESENT` | 1 |
| `work.titleTokenInter` | `PRESENT` | 5 |
| `work.titleTokenUnion` | `PRESENT` | 5 |
| `work.yearDistance` | `PRESENT` | 1 |

For the WORK pair of the same two works, with the DBLP work on the left:
- `authors.keyInter` 2 and `authors.keyUnion` 3 (`muller|j`, `schmidt|a`, `li|b`);
- `authors.positionalFamilyEqualCount` 0;
- `authors.firstFamilyEqual` 0;
- `title.foldedEqual` 0 and `title.tokensEqual` 1;
- `title.tokenInter` 5 and `title.tokenUnion` 5;
- `year.distance` 1;
- `exactId.doiShared` 1 and `exactId.doiDisjoint` 0.

## 10. Source map

| Rule | Section | Planning source |
|---|---|---|
| Representation, kinds, integer values | §1 | `09:64` (X2), `12:110`, `03:88-89` |
| Statuses and precedence, INDETERMINATE dropped | §1 | `09:47-53` (A6), `12:111-115` |
| Allowed statuses per entry | §§1, 3, 4 | `10:96`, `12:116` |
| Left and Right suffixes | §2.1, §§3-4 | `09:57` (A11) |
| `PairOrder` side order | §2.1 | `03:83`, `12:159` |
| Distinct token sets | §2.3 | Name tokens: `03:100`. Title tokens: no source states set or multiset; PC-20 |
| Levenshtein over code points, 128 limit | §2.4 | `03:97`, `09:50` |
| Coauthor keys `family\|i1` | §2.5 | `03:102` |
| Conflict scopes S, K, M; oversize included; PRESENT when seen | §§2.7-2.8 | `09:75-80`, `12:118`, `14:78-82` (A-7) |
| `work.exactIdShared` through J05s | §3 entry 19 | `09:81`, `12:119` |
| `affiliation.institutionInter`, `venue.equal` NOT_APPLICABLE | §§3-4 | `09:49`, `09:82`, `12:120` |
| `authors.positionalFamilyEqualCount` | §4 entry 6 | `09:57` (A11), `12:117` |
| Catalog entries | §§3-4 | `03:94-117` as amended by `09:75-84` |
| `exactGroupIds`, `exactConflictIds` | §6 | `09:44` (A5), `12:153-154`, `10:88-89` |
| Binding to `candidate-side-v1` | §7 | `12:171`, `10:143-147` |
| Vocabulary | §8 | `12:178-181`, `09:57` |

## 11. POLICY CHOICES (step 1)

PC-1 to PC-9 and PC-22 are in `blocking-key-v1.md` §19. PC-3 and PC-9 also apply here.

- **PC-10.** Token and key sets that are empty but built from a present field are `PRESENT`, with counts that may be 0, and a union may be 0. This covers `name.token*`, `work.titleToken*`, `title.token*` and `authors.key*`. Reason: `03` gives explicit null rules for some features (coauthors, initials, `g1`, ORCID, DOI, first family) and none for these. An empty set from a required field is a measured value, not an absent input.
- **PC-11** (kept by the policy owner under repair order 4E-ER-POLICY-2, F4; **for human confirmation**). `title.tokenCountLeft` and `title.tokenCountRight` count distinct tokens, `|TT|`. This is not the plainest reading: "token count" most naturally means the list length `|titleTokens|`. The two readings differ only on titles with a repeated token, for example `on the the road`, which gives 3 under PC-11 and 4 under the list length. Reason for keeping it:
  - `03:111` lists the counts in one group with `title.tokenInter` and `title.tokenUnion`, which PC-20 defines over the same set `TT`.
  - With one set, the four counts of a pair describe one Venn diagram: `tokenInter ≤ tokenCount ≤ tokenUnion` on each side, and `tokenCountLeft + tokenCountRight = tokenInter + tokenUnion`. Phase 5 can then form any set ratio without mixing a multiset count into set arithmetic.
  - The list length adds only repeat information, which no other v1 title feature uses.

  If the human prefers the list length, the change is `|titleTokens|` in entries 12 and 13, with no other rule affected.
- **PC-12.** `title.tokensEqual` compares the ordered token lists, repeats included. Reason: it is listed next to `title.foldedEqual` as an equality, and the ordered list is what the W1 key uses.
- **PC-13.** The author key is `family|i1-or-_`, and an author with no family has no key. Reason: `03:102` names the `family|i1` form. `_` for an absent `i1` follows the key-text convention of `blocking-key-v1` (`09:67`).
- **PC-14.** `coauthor.*` is MISSING only when the mention's work has no other author (team size 1). It is not MISSING when other authors exist but none has a family. Reason: `03:102` says "Null if either side has no coauthors".
- **PC-15.** `authors.positionalFamilyEqualCount` counts the positions below the smaller team size where both authors have a family and the families are equal. Reason: the records give only the name (`09:57`), and the name describes this count.
- **PC-16.** `name.familyEqual` is MISSING by side when a side has no family. Reason: `03:96` gives no null rule, but the general rule says "a feature is null when either side lacks an input it needs" (`03:91`), and a family that does not exist cannot be compared.
- **PC-17.** "`g1` is a single letter" means a `g1` of exactly one code point, and it makes the feature `NOT_APPLICABLE` even when the other side has no `g1`. Reason: every `g1` holds at least one letter (`blocking-key-v1.md` §3), so a one-code-point `g1` is a letter. A6 puts `NOT_APPLICABLE` before MISSING (`09:48-52`).
- **PC-18.** `work.exactIdShared` is computed as a non-empty intersection of the two works' `WV` sets. Reason: under P1 that is exactly "the two works are in one cross-source J04 group" (`03:104`), and it does not depend on whether the group is oversize.
- **PC-19.** For `name.initialsCompatible`, equal initials lists are compatible. Reason: `03:98` says "one initials sequence is a prefix of the other", and a list is a prefix of itself.
- **PC-20** (repair order 4E-ER-POLICY-2, F3 a). Title tokens are compared as sets of distinct tokens (`TT`) in `work.titleTokenInter`, `work.titleTokenUnion`, `title.tokenInter` and `title.tokenUnion`, and counted that way in `title.tokenCount*` (PC-11). Reason: `03:100` says "distinct" for name tokens only, and `03:103` and `03:111` give no rule for titles. Using the name-token convention gives one set semantics for every inter and union in the catalog. An inter and union over multisets would need a multiplicity rule that no record states. `title.tokensEqual` alone keeps order and repeats (PC-12).
- **PC-21** (repair order 4E-ER-POLICY-2, F3 b). `name.familyEditDistance` is MISSING by side when a side has no `family`, after the `NOT_APPLICABLE` check for a family above 128 code points. Reason: `03:97` and `09:50` give only the 128-code-point rule. The general rule says "a feature is null when either side lacks an input it needs" (`03:91`), and a distance to a family that does not exist is undefined. This is the same reasoning as PC-16.
