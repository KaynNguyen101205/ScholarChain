# Policy `blocking-key-v1`

| Item | Value |
|---|---|
| Label | `blocking-key-v1` |
| Owner | `entity-resolution-engineer` (policy). Code: `domain-engineer` in `modules/core` (`scholarchain.blocking`), shared by `core` (Scala 3) and `core212` (Scala 2.12). Jobs: `hadoop-engineer` (J05, J06). |
| Status | Frozen for 4E by work order 4E-ER-POLICY-1 (step 1 of `next-slice-4e/15`), as repaired by 4E-ER-POLICY-2 (findings F1-F4 of `phase-4e/04-code-reviewer-policy-report-01.md`). Changing any rule, or this label, needs a new label and an `entity-resolution-engineer` consult review before `code-reviewer`. |
| Companion | `candidate-features-v1.md` in this directory |

**Candidate generation only; not identity, not a match.** A block, a shared key or a candidate pair says only that two records are worth comparing. Nothing here is an identity, a match decision, a score, a threshold, a confidence, a ranking or a cluster. A shared key is never evidence of identity.

## 0. How to read this document

- **Who reads it.** This is the only specification for two independent implementations: the core functions written by `domain-engineer` (step 2a) and the standard-library Python expected-value script written by `test-engineer` (step 2b). Neither may read the other. Every rule below is written so that both produce identical bytes, under the Unicode condition of §2: the policy is defined by Unicode 13.0 data, and a reference that runs on other Unicode tables is valid only where the comparing harness has verified, code point by code point, that its tables agree with Unicode 13.0. Any disagreement fails the gate. It never shrinks the comparison silently.
- **Authority.** The rules are frozen from the planning records under `docs/agent-runs/phase-04/next-slice-4e/`, highest first: `19` (human decision), `14` (addendum 1), `12` (design r1), `09` (entity-resolution reconsult), `03` (entity-resolution consult). Citations such as `12:98-103` mean that record, those lines. §18 maps every rule to its source.
- **POLICY CHOICE (step 1).** Where the records leave a rule undetermined, the narrowest reading is chosen and marked so. §19 lists every one.
- **No hidden parameters.** The only parameters are the three configuration values `blockingMaxBlockSize`, `blockingMaxContextKeysPerMention` and `blockingMaxCandidatesPerMention` (`19:35`, D4) and the two run parameters `maxKeysPerSubject` and `maxKeyBytes`. Every other number in this document is a policy constant.
- **Not defined here.** The `cbk1` and `mc1` hash framing, record wire formats, J05 and J06 job mechanics, counters and resource bounds belong to `domain-engineer` and `hadoop-engineer`. They appear here only as named inputs.
- **Text conventions.** "Code point" means a Unicode scalar value, never a UTF-16 unit. U+XXXX names a code point. String equality is equality of code point sequences. "Sorted" means ascending under unsigned UTF-8 byte order (`UnsignedUtf8`). `|` is U+007C, `_` is U+005F, and the space is U+0020.

## 1. Inputs: exactly the record fields read

Subjects are the published works of the bound DBLP run (J01 `works`, `work-v1`) and the bound OpenAlex run (J02 `works`, `work-v1`), and the `AuthorMention` values inside their `authors`. Subject kinds are `WORK` and `MENTION`. Every published record is a subject (P3, `19:38`).

| Record | Fields read | Used for |
|---|---|---|
| `WorkRecord` (`work-v1`) | `workId`; the single `SourceRef` in `provenance.sources` (`sourceType`, `snapshot`, `recordId`); `normalizedTitle`; `year`; `authors` | Work subject ID and source; W1, W2, W3 keys; the mention's work context |
| `AuthorMention` (inside `authors`) | `mentionId`; `position`; `normalizedName` | Mention subject ID; R1 and RW keys; coauthor families; first-author family |
| `ExactIdentifierObservation` (J03 `observations`) | `namespace`; `normalizedValue`; `subjectKind`; `subjectId`; `provenance.sources[0]` | RX, RW and WX keys |
| `ExactIdentifierGroup` (J04 `groups`) | `groupId`; `namespace`; `normalizedValue` | The group cited by an RX, RW or WX block (§13) |

- A mention's source is its work's single `SourceRef` (`14:80-82`).
- `normalizedName` and `normalizedTitle` are `text-normalization-v1` `folded` values (NFC, whitespace collapse, `toLowerCase(Locale.ROOT)`, NFC). This policy uses the stored value as it is and never re-folds it.
- **Not read:** `title`, `rawName`, `homonymSuffix`, `sourceAuthorIds`, `affiliationsRaw`, `venueId`, `doi`, `arxivId`, `recordType`, `sourceUrls` and `abstractTextRef`. DOIs and ORCID iDs reach this policy only as J03 observations.
- J04 conflicts are read only by `candidate-features-v1`, never for keys.

## 2. Character classes and the blocking text transform

**Unicode version: 13.0** (repair order 4E-ER-POLICY-2, F1).
- **Definition.** `blocking-key-v1` is defined by the Unicode 13.0 Character Database: the General Category of each code point, and the normalization data that NFD and NFC use (canonical decompositions, canonical combining classes, composition exclusions). This is the data of the pinned build JDK, JDK 17 (`project/versions.properties` `java=17`), whose `Character` and `java.text.Normalizer` implement Unicode 13.0. Every class, `bt` result, token, key and feature in this label means its Unicode 13.0 value, whatever tables a given implementation runs on.
- **Core obligation (domain-engineer).** The core implementation records, with its test evidence, the JDK version it ran with and the Unicode version that JDK implements. A change of the core JDK's Unicode version needs a new label or a recorded `entity-resolution-engineer` consult. It is never a silent change of `blocking-key-v1` bytes.
- **Reference obligation (test-engineer).** An independent implementation that uses other tables, for example Python 3.12 `unicodedata` 15.0.0, is a valid reference only for inputs where every code point has the same General Category and the same canonical decomposition in both versions. So the reference must record, for **every distinct code point it classified or normalized**, the General Category and the canonical decomposition it used. That means every code point of every string it passed to `bt` or `tokens` (the input itself, the NFD form and the final NFC form), and every code point it classified under §10 step 5 (the components of a `rootKeyText` input). The canonical decomposition of a code point is the NFD of the one-code-point string, written as its code point sequence. The reference also records its Unicode version.
- **Harness obligation (test-engineer's comparing spec, which runs on the JDK; domain-engineer exposes, or the spec reads, the JDK values).** For each recorded code point, the harness asserts that the reference's General Category equals `Character.getType` on the JDK, and that the reference's canonical decomposition equals the JDK's `Normalizer` NFD of the same one-code-point string. **Any difference FAILS the gate.** The comparison never passes on a subset: it may not skip, filter or drop vectors containing a code point whose data differ. The vectors may avoid such code points only if they never contain them, and then no verdict about those code points is claimed. If the recorded set is empty or missing for an input the reference classified, the gate also fails. The harness does not rely on the reference's own account of which code points it touched. For every vector input, the harness derives the code points itself on the JDK: the input, plus its JDK `Normalizer` NFD and NFC forms, plus, for a `rootKeyText` input, its code points as classified under §10 step 5. It asserts that the reference's recorded set contains all of them. A missing code point FAILS the gate.
- Unicode-version differences are carried risk R-7 (`12:420`). Under this rule they cannot change a gate verdict silently.

**Classes.** A code point's class comes from its Unicode 13.0 General Category. Classify one code point at a time.

| Class | General Categories |
|---|---|
| letter | `Lu`, `Ll`, `Lt`, `Lm`, `Lo` |
| digit | `Nd` |
| separator | every other category, including `Mn`, `Mc`, `Me`, `Nl`, `No`, `Pc`, `Pd`, `Ps`, `Pe`, `Pi`, `Pf`, `Po`, `Sm`, `Sc`, `Sk`, `So`, `Zs`, `Zl`, `Zp`, `Cc`, `Cf`, `Co`, `Cn` |

- In Java, use `Character.getType(int codePoint)` on code points, or the `int` overloads of `Character.isLetter` and `Character.isDigit`. Never use the `char` overloads.
- In Java and Scala (2.12 and 3), `String.split("\\|")` and Scala `split('|')` drop trailing empty strings. Python `str.split('|')` keeps them. The splits of §10 keep every empty component, so in Java or Scala use `split("\\|", -1)` or an equivalent that keeps them.
- In Python, use `unicodedata.category`, under the reference obligation above. Never use `str.isdigit`, `str.isalpha` or `str.isalnum`.
- NFD and NFC mean the Unicode 13.0 normalization forms: `java.text.Normalizer` on JDK 17, or `unicodedata.normalize` under the reference obligation above.

**The blocking text transform `bt(s)`** (`03:43-45`, `12:74-77`):
1. Delete every U+0027 APOSTROPHE, U+2019 RIGHT SINGLE QUOTATION MARK and U+02BC MODIFIER LETTER APOSTROPHE. Deletion happens before classification, so U+02BC (category `Lm`) never acts as a letter.
2. Apply NFD. Delete every code point of category `Mn`. Apply NFC.

`bt` changes no letter case and deletes nothing else.

**Tokens.** `tokens(s)` is the list of maximal non-empty runs of letter and digit code points in `bt(s)`, classified after step 2, in order of occurrence. Duplicates are kept. Every separator ends a run and belongs to no token. So no token contains `|`, `_`, U+0020, U+0000 or any other separator.

## 3. Names

For a mention with `normalizedName` `n` (`03:46-48`, `12:78-79`):

1. Let `b = bt(n)`.
2. **Name tokens.** `nameTokens(x)` is `tokens(x)` with every token removed whose code points are all digits (`Nd`). Each remaining token holds at least one letter.
3. **Family and given part.**
   - If `b` contains exactly one U+002C COMMA: the family part is the text of `b` before it and the given part is the text after it. `familyTokens = nameTokens(family part)` and `given = nameTokens(given part)`. `family` is the last element of `familyTokens`. If `familyTokens` is empty, `family` is absent (POLICY CHOICE PC-1).
   - Otherwise (no comma, or two or more): let `all = nameTokens(b)`. If `all` is empty, `family` is absent and `given` is empty. Otherwise `family` is the last element of `all`, and `given` is every earlier element, in order.
4. `g1` is the first element of `given`, absent when `given` is empty.
5. `i1` is the first code point of `g1`, as a one-code-point string, absent when `g1` is absent. Take a whole code point: a supplementary letter is one code point and two UTF-16 units.
6. The name's whole token list is `nameTokens(b)`. With one comma it equals `familyTokens` followed by `given`, because the comma is a separator.

A name has a family exactly when it has a letter token in the place the rule above takes the family from.

## 4. Titles and the stopword list

For a work with `normalizedTitle` `t` (`03:49`, `12:80`):
- `titleTokens = tokens(t)`. All-digit tokens are kept: the digit rule of §3 applies to names only.
- **Stopwords**, a fixed list, part of this label (`03:49`), 17 entries compared by exact string equality:

  `a`, `an`, `the`, `of`, `for`, `and`, `in`, `on`, `to`, `with`, `via`, `by`, `from`, `at`, `toward`, `towards`, `using`

- `significant` is `titleTokens` without the stopwords, in order, duplicates kept, digit tokens kept (POLICY CHOICE PC-6).
- `T` is `titleTokens` joined by single spaces. It is defined when `titleTokens` is non-empty.
- `S` is the first `min(3, |significant|)` elements of `significant` joined by single spaces. It is defined when `significant` is non-empty.
- `s1` is the first element of `significant`, absent when `significant` is empty.

## 5. Year, coauthors and first-author family

- **Year text** `Y`: the work's `year` written as four ASCII decimal digits (`work-v1` limits it to 1000..9999). Absent when `year` is null.
- **First-author family** `FF`: the `family` (§3) of the author at `position` 0. It is absent when the work has no authors, or when that author has no family (POLICY CHOICE PC-3). Later authors are never used in its place.
- **Coauthor families of a mention** `coFamilies`: the set of distinct `family` values of the other authors of the mention's own work, meaning every entry of `authors` whose `position` differs from the mention's. An author with no family contributes nothing. A coauthor family equal to the mention's own family is included (POLICY CHOICE PC-8).

## 6. J03 values that feed RX, RW and WX

An observation belongs to a subject when its `subjectKind` and `subjectId` are the subject's, and its `provenance.sources[0]` is the subject's source. Any other relation is a run integrity failure (hadoop-engineer's checks), not a policy case.

| Family | Namespace(s) | Observation `subjectKind` | Observation `subjectId` | Value set |
|---|---|---|---|---|
| `RX` | `orcid` | `MENTION` | the mention's `mentionId` | `OX(m)`: the distinct `normalizedValue`s |
| `RW` | `doi` and `openalex-work`, the namespaces whose primary subject is `WORK` | `WORK` | the `workId` of the mention's work | `WV(w)`: the distinct (`namespace`, `normalizedValue`) pairs |
| `WX` | `doi` | `WORK` | the work's `workId` | `DX(w)`: the distinct `normalizedValue`s |

- `openalex-author` values enter no key. `openalex-work` values enter RW only, not WX (`12:87-92`, POLICY CHOICE PC-7).
- Observations from both sources, and values held by one source only, enter keys. Pair scope is applied later (P1, §14).
- No J04 agreement or conflict removes a value, a subject or a key (P3, `19:38`).

## 7. Key text grammar

- **Separator.** A key text is its components joined by `|` (`12:96`). The first component is the level tag in §8.
- **Token component.** One token of §2.
- **Token-list component** (`T` and `S` only). One or more tokens joined by single U+0020, with no leading, trailing or doubled space (`03:61-62`). This is an exemption from "every component is a letter-or-digit token or `_`" (`12:96`) (POLICY CHOICE PC-22).
- **Fixed literal.** The tag, and the namespace components `orcid`, `doi` and `openalex-work`. A namespace literal is a constant, not a token: `openalex-work` contains `-` (POLICY CHOICE PC-7).
- **Year component.** `Y`, four ASCII digits.
- **Placeholder `_`.** Fills an absent refinement component, and only when the level's key is otherwise defined (`12:103`, `09:67`). Only the components marked "or `_`" in §8 may be `_`. `_` is never a token, because U+005F is a separator, so a `_` component is never ambiguous.
- **Trailing identifier value.** In `RX`, `RW` and `WX`, the last component is the J03 `normalizedValue`, copied without change. It is all the text after the fixed number of `|` separators: 2 in `RX` and `WX`, 4 in `RW` (`09:68`). The value may itself contain `|`.
- No key text contains U+0000, and no component other than a trailing identifier value contains `|`.

## 8. Families, kinds and strict ladders

Every key above level 0 extends exactly one key of the level below (`09:28`, `09:65-66`, `12:82`).

| Family | Kind | L0 | L1 | L2 | Last level |
|---|---|---|---|---|---|
| `R1` | MENTION | `R1\|family\|i1-or-_` | `R1F\|family\|g1-or-_` | `R1C\|family\|g1-or-_\|coFamily`, one per element of `coFamilies` | 2 |
| `RX` | MENTION | `RX\|orcid\|value`, one per element of `OX(m)` | — | — | 0 |
| `RW` | MENTION | `RW\|ns\|family\|i1-or-_\|value`, one per element (`ns`, `value`) of `WV(w)` | — | — | 0 |
| `W1` | WORK | `W1\|T` | `W1Y\|T\|Y-or-_` | `W1YA\|T\|Y-or-_\|FF-or-_` | 2 |
| `W2` | WORK | `W2\|S` | `W2A\|S\|FF-or-_` | `W2AY\|S\|FF-or-_\|Y-or-_` | 2 |
| `W3` | WORK | `W3\|FF\|Y` | `W3T\|FF\|Y\|s1` | — | 1 |
| `WX` | WORK | `WX\|doi\|value`, one per element of `DX(w)` | — | — | 0 |

**The key set** `K(subject, family, level)` is the set of distinct key texts below. It is empty exactly when the level's key is undefined.

| Family, level | `K` is empty when | Otherwise |
|---|---|---|
| R1, 0 | `family` is absent | `{R1\|family\|i1}`, with `_` for an absent `i1` |
| R1, 1 | `family` is absent (not reachable) | `{R1F\|family\|g1}`, with `_` for an absent `g1` |
| R1, 2 | `family` is absent, or `coFamilies` is empty | one key `R1C\|family\|g1-or-_\|c` per `c` in `coFamilies` |
| RX, 0 | `OX(m)` is empty | one key per value |
| RW, 0 | `family` is absent, or `WV(w)` is empty | one key per (`ns`, `value`) |
| W1, 0 | `titleTokens` is empty (POLICY CHOICE PC-2) | `{W1\|T}` |
| W1, 1 and 2 | `titleTokens` is empty (not reachable) | `{W1Y\|T\|Y-or-_}`, `{W1YA\|T\|Y-or-_\|FF-or-_}` |
| W2, 0 | `significant` is empty | `{W2\|S}` |
| W2, 1 and 2 | `significant` is empty (not reachable) | `{W2A\|S\|FF-or-_}`, `{W2AY\|S\|FF-or-_\|Y-or-_}` |
| W3, 0 | `FF` is absent, or `Y` is absent | `{W3\|FF\|Y}` |
| W3, 1 | `s1` is absent | `{W3T\|FF\|Y\|s1}` |
| WX, 0 | `DX(w)` is empty | one key per value |

- Only R1/L2, RX, RW and WX can hold more than one key. Every other level holds at most one.
- "Not reachable" means that no subject is routed to that level with the condition true, because routing needs a defined key at level 0 (§12). The row keeps the function total.
- Not emitted in v1: venue, affiliation, source, year alone (`03:57-58`, `03:65-66`, G-4E-1 in §15).

## 9. Edge inputs: consequences of §§2-8

None of these is a special case. Each follows from the rules above, so a tester can check it.

| Input | Consequence |
|---|---|
| `o'brien`, `o’brien`, `oʼbrien` (U+0027, U+2019, U+02BC) | All three give the token `obrien` |
| Precomposed `müller` and decomposed `mu` + U+0308 + `ller` | Both give `muller`: U+0308 is `Mn` and is deleted |
| `ł`, `ø`, `ß`, `ı` (no canonical decomposition) | Kept as they are |
| A spacing mark (`Mc`) or enclosing mark (`Me`), for example U+093E in `राम` | Not deleted, and a separator: `राम` gives the tokens `र` and `म` |
| `x²` (U+00B2, `No`) | Separator: the token is `x` |
| `Ⅳ` and `ⅳ` (U+2163, U+2173, `Nl`) | Separators, never a token |
| U+0660 ARABIC-INDIC DIGIT ZERO (`Nd`) | A digit. `٠٠٠١` as a name token is dropped as all digits, `a٠` is kept, and in a title `٠٠٠١` is kept |
| A DBLP homonym suffix, `wei wang 0001` | `0001` is dropped: family `wang`, `g1` `wei`, `i1` `w` |
| CJK without spaces, `王伟` | One token: family `王伟`, no given, so `R1\|王伟\|_` |
| CJK with a space, `李 小龙` | Family `小龙`, `g1` `李`. Name order is not resolved in v1 (R-6, `12:419`) |
| Cyrillic, `иван петров` | Family `петров`, `g1` `иван`, `i1` `и` |
| `\|`, `_`, U+0000 in a name or title | Separators: `a\|b_c` + U+0000 + `d` gives `a`, `b`, `c`, `d` |
| `\|` inside a DOI value | Kept in the trailing identifier value of `RW` and `WX` (§7) |
| `j. smith` | Family `smith`, `g1` `j`, `i1` `j` |
| `smith,` (one comma, empty given part) | Family `smith`, no given: `R1\|smith\|_` |
| `, john` (one comma, empty family part) | Family absent: NO_KEY for R1 and RW (PC-1) |
| A name with no letter token, for example `0001` or `ⅳ` | Family absent: NO_KEY for R1 and RW. RX may still have keys |
| A family above 128 code points | No special key rule. The key is built in full, and KEY_TOO_LONG applies only if the UTF-8 length of the whole key text exceeds `maxKeyBytes` (§11). The 128-code-point limit belongs to `candidate-features-v1` only |
| A supplementary letter at the start of `g1`, for example U+20000 | `i1` is that whole code point (two UTF-16 units) |
| A code point assigned after Unicode 13.0, for example U+31350 (CJK Extension H, `Lo` in 15.0, unassigned `Cn` in 13.0), in `li ` + U+31350 | Under v1 it is `Cn`, a separator: family `li`, no given, `R1\|li\|_`. A reference on Unicode 15.0 records `Lo` for it, and the harness fails the gate (§2) |
| A title of stopwords only, `of the and` | W1 `W1\|of the and`. W2: NO_KEY. W3T: NO_FALLBACK_KEY if reached |
| A title with no token, `???` | W1 and W2: NO_KEY (PC-2) |
| A trailing period, `graph databases.` | `.` is a separator: the tokens are `graph`, `databases` |
| A generic title, `preface` | `W1\|preface`, `W2\|preface`. Skew is handled by oversize (§12) |
| A missing year | `_` in W1Y, W1YA and W2AY. W3: NO_KEY |
| No authors, or a first author with no family | `_` for `FF` in W1YA, W2A and W2AY. W3: NO_KEY (PC-3) |

## 10. `rootKeyText(family, level, keyText)`

A pure function from a key text to the key text of its level-0 root (`12:94`, `10:47-53`). `rootBlockId` is `cbk1` over the root key text at level 0.

| Family | Level | Input layout | Root |
|---|---|---|---|
| any | 0 | the level-0 layout of the family | `keyText` itself |
| R1 | 1 | `R1F\|f\|g` | `R1\|f\|i`, where `i` is `_` when `g` is `_`, otherwise the first code point of `g` |
| R1 | 2 | `R1C\|f\|g\|c` | `R1\|f\|i`, with `i` as for level 1 |
| W1 | 1 | `W1Y\|T\|y` | `W1\|T` |
| W1 | 2 | `W1YA\|T\|y\|a` | `W1\|T` |
| W2 | 1 | `W2A\|S\|a` | `W2\|S` |
| W2 | 2 | `W2AY\|S\|a\|y` | `W2\|S` |
| W3 | 1 | `W3T\|a\|y\|s` | `W3\|a\|y` |

- The root is defined because `i1` is the first code point of `g1`, and both are `_` when `g1` is absent (`12:94`). So `R1F` and `R1C` determine their root, and no R1F layout change is needed.
- It reads no corpus state, clock, locale or environment.

**Domain: shape only** (repair order 4E-ER-POLICY-2, F2). This is the one definition of where `rootKeyText` has a value. It has a value exactly when every check below passes. Otherwise it has no value, and the implementation reports a failure, never a guess.

1. **Family.** `family` is one of `R1`, `RX`, `RW`, `W1`, `W2`, `W3`, `WX`.
2. **Level.** `0 ≤ level ≤ lastLevel(family)`: R1 2, W1 2, W2 2, W3 1, RX 0, RW 0, WX 0.
3. **Splitting.**
   - For RX and WX: `keyText` starts with exactly `RX|orcid|` or `WX|doi|`, and the trailing value is the rest.
   - For RW: `keyText` must contain at least four `|`. The text before the fourth `|` gives the first four components, split at its three `|`. The trailing value is all the text after the fourth `|`.
   - For every other family and level: split `keyText` at every `|`. Empty components are kept, including leading and trailing ones, so the component count is the number of `|` plus 1. The component count must equal the layout's count in the table below.
4. **Tag.** The first component equals the layout's tag.
5. **Component classes.** Each component has the class the table gives it. Letter and digit are the Unicode 13.0 classes of §2.

   | Class | A component is of this class exactly when |
   |---|---|
   | `TOKEN` | it is non-empty and every code point is a letter or a digit |
   | `TLIST` | it is non-empty, has no leading or trailing U+0020 and no two consecutive U+0020, and every other code point is a letter or a digit. So it is one or more `TOKEN`s joined by single spaces |
   | `S` | a `TLIST` of 1, 2 or 3 tokens, that is, with 0, 1 or 2 spaces |
   | `CP` | exactly one code point, a letter or a digit |
   | `YEAR` | exactly four code points, each U+0030 to U+0039 |
   | `NS` | exactly `doi` or `openalex-work` |
   | `VALUE` | the trailing value: non-empty. It may contain `\|`, and nothing else about it is checked |
   | `X-or-_` | either exactly `_`, or of class `X` |

6. **Layouts:**

   | Family, level | Components, in order |
   |---|---|
   | R1, 0 | `R1`, `TOKEN`, `CP-or-_` |
   | R1, 1 | `R1F`, `TOKEN`, `TOKEN-or-_` |
   | R1, 2 | `R1C`, `TOKEN`, `TOKEN-or-_`, `TOKEN` |
   | RX, 0 | `RX`, `orcid`, `VALUE` |
   | RW, 0 | `RW`, `NS`, `TOKEN`, `CP-or-_`, `VALUE` |
   | W1, 0 | `W1`, `TLIST` |
   | W1, 1 | `W1Y`, `TLIST`, `YEAR-or-_` |
   | W1, 2 | `W1YA`, `TLIST`, `YEAR-or-_`, `TOKEN-or-_` |
   | W2, 0 | `W2`, `S` |
   | W2, 1 | `W2A`, `S`, `TOKEN-or-_` |
   | W2, 2 | `W2AY`, `S`, `TOKEN-or-_`, `YEAR-or-_` |
   | W3, 0 | `W3`, `TOKEN`, `YEAR` |
   | W3, 1 | `W3T`, `TOKEN`, `YEAR`, `TOKEN` |
   | WX, 0 | `WX`, `doi`, `VALUE` |

**Explicitly NOT checked.** These checks are out of scope, so an input that fails only them still has a root:
- stopwords: `S` and `s1` may be stopwords, and the `S` tokens need not be the first significant tokens;
- letter presence: a name component may be all digits;
- `bt` invariance: a component may hold code points that `bt` would change or delete, as long as they are letters or digits;
- the year range: any four ASCII digits pass;
- identifier grammar: the trailing value is not checked against ORCID, DOI or `openalex-work` syntax or normalization;
- consistency between components, for example whether a refinement could come from the same subject as the root.

## 11. Outcomes and the order of evaluation

For each (subject, family, level) that the subject reaches (§12), exactly one of these holds: the subject joins one block per key of `K`, or it gets exactly one no-block outcome. Evaluate in this order and stop at the first that applies (POLICY CHOICE PC-4):

| Step | Condition | Outcome | `keyCount` |
|---|---|---|---|
| 1 | `K` is empty at level 0 | `NO_KEY` | 0 |
| 1 | `K` is empty at level 1 or 2 | `NO_FALLBACK_KEY` | 0 |
| 2 | Family R1, level 2, and `\|K\| > blockingMaxContextKeysPerMention` | `CONTEXT_KEY_OVERFLOW` | `\|K\|`, the number of keys produced |
| 3 | Family other than R1, and `\|K\| > maxKeysPerSubject` | `TOO_MANY_KEYS` | `\|K\|`, the number of keys produced |
| 4 | Some key in `K` has a UTF-8 byte length greater than `maxKeyBytes` | `KEY_TOO_LONG` | `\|K\|`, the number of keys dropped (PC-5) |
| 5 | None of the above | Membership: one block per key in `K` | null on membership lines |

- **Where each can occur** (`09:31-42`, `12:98-103`, `14:47-58` as reworded by `14:166-172`):
  - `NO_KEY` only at level 0: a name with no family (no letter token, or PC-1); W1 with no title token; W2 with no significant token; W3 with no year or no first-author family; RX, RW or WX with no qualifying J03 value; RW also when the name has no family.
  - `NO_FALLBACK_KEY` only at level 1 or above: R1C for a mention with no coauthor family; W3T with no significant token. No other level can reach it.
  - `CONTEXT_KEY_OVERFLOW` only at R1/L2. A mention above `blockingMaxContextKeysPerMention` gets no R1C keys, never the first k (`09:55`). A mention exactly at it keeps all of them.
  - `TOO_MANY_KEYS` for every family except R1, whose multi-key level R1C is governed by `CONTEXT_KEY_OVERFLOW`. R1's L0 and L1 levels give one key each (`14:170`). `maxKeysPerSubject` does not apply to R1C, so a run parameter never overrides a policy bound (`09:55`). W1, W2 and W3 levels hold one key, so with `maxKeysPerSubject ≥ 1` they never reach it.
  - `KEY_TOO_LONG` for every family and level. It compares the UTF-8 byte length of the full key text, tag and separators included, with `maxKeyBytes`. A length equal to `maxKeyBytes` is allowed.
- **No partial key set.** `CONTEXT_KEY_OVERFLOW`, `TOO_MANY_KEYS` and `KEY_TOO_LONG` withhold every key of that (subject, family, level) (`09:41`, `12:102`). The subject's other families and levels are unaffected.
- **Counter names.** These rules give 23 `(outcome, family)` names: `NO_KEY` × 7, `KEY_TOO_LONG` × 7, `TOO_MANY_KEYS` × 6 (all but R1), `NO_FALLBACK_KEY` for R1 and W3, `CONTEXT_KEY_OVERFLOW` for R1 (`14:49-54`). hadoop-engineer derives the final counter list from this table (`14:57`).
- **Coverage lines** (`12:139-146`). A membership line has the block's disposition as its outcome and a null `keyCount`. A no-block line has one of the five outcomes above, a null `blockId`, and the `keyCount` above. Coverage provenance holds exactly the subject's `SourceRef` and `policyVersion = blocking-key-v1`.
- **These two run parameters can reduce coverage.** `maxKeysPerSubject` (`TOO_MANY_KEYS`) and `maxKeyBytes` (`KEY_TOO_LONG`) are run parameters, not policy, and either one can remove a subject from a family's blocks instead of stopping the run. Both values are recorded in the candidate manifest and in the candidate run completion (`19:12`, `19:35`).

## 12. Blocks, oversize, level routing and dispositions

- **Levels in order.** Level 0 is evaluated for every subject and every family of its kind. A subject enters level `i+1` of a family only when its level-`i` key of that family is oversize. Every key text above level 0 extends one key text of the level below (R1C is `R1C|<family>|<g1 or _>|<coFamily>`), so each block above level 0 refines exactly one block below it. Each key of a multi-key level is routed independently (`09:65-66`). Only the members of an oversize key are re-keyed (`09:27`).
- **A block** is one (family, level, key text) with every subject whose `K` at that family and level contains the key and has membership (step 5 of §11). Subjects of both sources and of both P1 sides belong to it. `memberCount` is its number of distinct subjects.
- **Oversize** means `memberCount > blockingMaxBlockSize`, and nothing else. Reaching `maxBlockBytes` first is the resource failure BOUND_EXCEEDED `MAX_BLOCK_BYTES`, never an oversize block, so a run parameter never changes policy output (`09:29`, `12:105`).
- **Dispositions** (`12:128-132`), with `lastLevel` from §8 (R1 2, W1 2, W2 2, W3 1, RX 0, RW 0, WX 0):

  | Disposition | Condition |
  |---|---|
  | `SINGLETON` | `memberCount == 1` |
  | `EXPANDED` | `2 ≤ memberCount ≤ blockingMaxBlockSize` |
  | `OVERSIZE_REKEYED` | oversize and `level < lastLevel(family)` |
  | `OVERSIZE_UNEXPANDED` | oversize and `level == lastLevel(family)` |

- **Routing.** Every member of an `OVERSIZE_REKEYED` block is evaluated at the next level of that family (§11). RX, RW and WX have no ladder: an oversize block ends `OVERSIZE_UNEXPANDED` (`09:42`).
- **Terminal oversize.** An `OVERSIZE_UNEXPANDED` block forms no pairs and is never truncated or sampled. Its members keep the blocks of their other families (`03:71`).
- **Pairs come only from `EXPANDED` blocks** with at least one DBLP and one OpenAlex member (§14).

## 13. Exact paths and cited J04 groups

- RX, RW and WX are keyed on J03 values (§6). A block of these families cites the J04 group of its key when one exists: the `ExactIdentifierGroup` whose (`namespace`, `normalizedValue`) is the key's (`orcid`, value) for RX, (`ns`, value) for RW, and (`doi`, value) for WX. Oversize groups are cited too. No other family cites a group. When no such group exists, for example a value held by one subject, or two mentions of one work in an RW block, the block cites none (`09:44`, `10:84-87`).
- The claim, as worded in `09:45`: "For RX and WX, a level-0 block has the same subject set as the J04 group of its key when neither the block nor the group is oversize and no key outcome drops the value for any member. An RW block holds the mentions of that group's works that share a name key. Pairs are cross-source only. Agreement on a key is not identity."
- The candidate's `exactGroupIds` and `exactConflictIds` are defined in `candidate-features-v1.md` §6.

## 14. Pair scope, the per-mention cap, and identifier preconditions

These are the approved texts of `19:36-39`, verbatim. They supersede any conflicting wording in `12` and `14`.

- **P1:** "Candidate pairs are mention-mention and work-work only, and cross-source only: one DBLP and one OpenAlex member. Within-source pairs are counted, never emitted."
- **P2:** "For each mention, the cap counts its distinct cross-source partners after deduplication across blocks and before any withholding. Works have no cap. A mention whose count exceeds `blockingMaxCandidatesPerMention` gets one `candidate-overflow-v1` record. Every candidate with that mention on either side, and that candidate's links, is withheld from the published `candidates` and `links`. Withheld pairs remain only in the run's internal staged outputs, which no consumer gate exposes. There is no ranking and no top-k, and the run succeeds. The withheld pairs, the overflow subjects and the partners left without a candidate are counted. The cap reduces published coverage. It is not a resource bound: output growth is bounded by `blockingMaxBlockSize`, `maxPairsTotal`, the byte projection, `maxPairsPerTask` and the work-directory watchdog."
- **P3:** "J04 agreement never excludes a record. Every published record goes through every family. Exact identifiers enter only as the RX, RW and WX families, as cited group IDs and as features."
- **P4:** "The candidate run is REFUSED with `IDENTIFIER_REJECTS_PRESENT`, before any write, when the bound identifier run's completion has `rejectedRecords > 0`."

What these mean for this policy (`19:47-59`, `phase-4e/00-order.txt:26-28`):
- Within-source and cross-source subjects both enter keys and blocks. P1 is applied when pairs are formed, not when keys are formed. Source is a pair-scope filter, not a key component.
- A pair is formed from two members of one `EXPANDED` block of one kind, one with `sourceType = DBLP` and one with `sourceType = OPENALEX`. A self-pair, two mentions of one work, and two subjects of one record are never pairs; P1 already makes them impossible, and they stay explicit exclusions (`03:79-82`).
- One candidate exists per (kind, left, right), in `PairOrder` canonical order (left < right under `UnsignedUtf8`), whatever the number of blocks that produced it. It cites every such block.
- Under P2, withheld candidates and their links are **not published**. The cap **reduces published coverage**, for the overflowing mention and for its partners. It is **not top-k** and **not a resource bound**. **Withheld pairs are not negative match decisions**: a withheld pair says nothing about whether two records refer to one entity. P2 applies to candidate pairs only and does not alter J08 coauthor-pair generation.
- "Unmatched records" means every published record, because nothing is matched before Phase 5 (P3, `03:136`).

## 15. Requirement gap G-4E-1 and what v1 does not do

**G-4E-1** (`09:60`, `12:411`), verbatim: "Partial requirement gap (README 1141, 2228): venue and affiliation are named blocking inputs, and blocking-key-v1 emits neither. No cross-source value exists today. Venue IDs are scoped by source (StableIds.scala:21-22), and OpenAlex venueId is None (JOBS.md:465). DBLP inproceedings carry no affiliation (assumed, not verified; G1). Source is the pair-scope filter (P1), not a key component. A later label, blocking-key-v2, adds these inputs once a cross-source venue or affiliation normalization exists."

blocking-key-v1 emits no venue key and no affiliation key. It also does not handle name order (`wang wei` against `wei wang`, R-6), homonym suffixes, citation context, or arXiv and Semantic Scholar identifiers. G1 and G2 stay open.

## 16. Consumption of J03 and J04 output

**J04 consumption sentence** (`09:72-73`), verbatim: "Phase 4 consult (entity-resolution-engineer, reply to 4E order 08): J05 and J06 may read J03 observations and J04 groups and conflicts, only through `openIdentifier` and only from an identifier run bound to the same DBLP and OpenAlex runs, for three uses: forming the RX, WX and RW blocks from J03 values; citing J04 group IDs in blocks and in `exactGroupIds`; and computing the `exactId.*` features and `exactConflictIds`. No agreement or conflict excludes a record, suppresses or ranks a candidate, labels a pair, clusters subjects or chooses a value. None of them is an identity or a match decision. Any Phase 5 use needs a separate consult."

**A separate consult is still required before any Phase 5 use** of candidates, blocks, J03 observations or J04 records (`19:34`).

## 17. Worked examples

Computed from the rules above.

A DBLP work `w`: `normalizedTitle` `the art of computer programming`, `year` 1968, authors at positions 0, 1, 2 with `normalizedName` `o'brien, mary-kate`, `wei wang 0001` and `j. smith`. J03 holds a `doi` observation `10.1000/x|y` on `w`, and an `orcid` observation `0000-0002-1825-0097` on the mention at position 0 (`m`).

| Subject | Family, level | `K` |
|---|---|---|
| `m` | R1, 0 | `R1\|obrien\|m` |
| `m` | R1, 1 | `R1F\|obrien\|mary` |
| `m` | R1, 2 | `R1C\|obrien\|mary\|smith`, `R1C\|obrien\|mary\|wang` |
| `m` | RX, 0 | `RX\|orcid\|0000-0002-1825-0097` |
| `m` | RW, 0 | `RW\|doi\|obrien\|m\|10.1000/x\|y` |
| `w` | W1, 0 / 1 / 2 | `W1\|the art of computer programming` / `W1Y\|the art of computer programming\|1968` / `W1YA\|the art of computer programming\|1968\|obrien` |
| `w` | W2, 0 / 1 / 2 | `W2\|art computer programming` / `W2A\|art computer programming\|obrien` / `W2AY\|art computer programming\|obrien\|1968` |
| `w` | W3, 0 / 1 | `W3\|obrien\|1968` / `W3T\|obrien\|1968\|art` |
| `w` | WX, 0 | `WX\|doi\|10.1000/x\|y` |

In a table cell `\|` stands for `|`. `R1|obrien|m` is 11 UTF-8 bytes, and `W1|the art of computer programming` is 34.

`rootKeyText` examples:
- (`R1`, 2, `R1C|obrien|mary|smith`) gives `R1|obrien|m`.
- (`R1`, 1, `R1F|smith|_`) gives `R1|smith|_`.
- (`W2`, 2, `W2AY|art computer programming|obrien|1968`) gives `W2|art computer programming`.
- (`W3`, 1, `W3T|obrien|1968|art`) gives `W3|obrien|1968`.
- (`RW`, 0, `RW|doi|obrien|m|10.1000/x|y`) gives itself. The value `10.1000/x|y` is the text after the fourth `|`.

Shape-only results for the inputs of review finding F2. Only the shape checks of §10 apply:
- (`R1`, 1, `R1F|0001|_`) gives `R1|0001|_`. Letter presence is not checked.
- (`W3`, 1, `W3T|smith|2019|the`) gives `W3|smith|2019`. Stopwords are not checked.
- (`W2`, 1, `W2A|a b c d|smith`) has **no value**: `S` holds 4 tokens.
- (`W1`, 1, `W1Y|müller|2019`), with precomposed `ü` (U+00FC, `Ll`), gives `W1|müller`. `bt` invariance is not checked. With a decomposed `u` + U+0308 (`Mn`, not a letter) it has no value.
- (`W1`, 1, `W1Y|x|0999`) gives `W1|x`. The year range is not checked.
- (`RX`, 0, `RX|orcid|abc`) gives `RX|orcid|abc`. Identifier grammar is not checked.

No-value cases:
- (`R1`, 1, `R1|obrien|m`): the tag is wrong for level 1.
- (`W3`, 2, `W3T|obrien|1968|art`): the level is above W3's last level, 1.
- (`R1`, 0, `R1|obrien|mo`): the `CP` component holds two code points.
- (`R1`, 1, `R1F|obrien|mary|x`): there are 4 components, and the layout has 3.
- (`W1`, 0, `W1|the  art`): two consecutive spaces.
- (`W1`, 1, `W1Y|the art|_|_`): there are 4 components, and the layout has 3.
- (`RX`, 0, `RX|orcid|`): the trailing value is empty.
- (`RW`, 0, `RW|orcid|obrien|m|v`): `orcid` is not an `NS`.
- (`R1`, 1, `R1F|_|mary`): the family component may not be `_`.
- (`R1`, 1, `R1F|a|b||`): there are 5 components (4 `|` plus 1, the last two empty), and the layout has 3. A split that drops trailing empty strings would wrongly see 3 and return `R1|a|b`.
- (`W1`, 0, `W1|x|`): there are 3 components (the last one empty), and the layout has 2.

Outcome examples, with `blockingMaxContextKeysPerMention = 1`: if `m` reaches R1/L2, `|K| = 2 > 1`, so it gets `CONTEXT_KEY_OVERFLOW` with `keyCount` 2 and no R1C key. With `maxKeyBytes = 20`, `w` at W1/L0 (34 bytes) gets `KEY_TOO_LONG` with `keyCount` 1. With `maxKeyBytes = 34` it keeps the key, because an equal length is allowed.

## 18. Source map

| Rule | Section | Planning source |
|---|---|---|
| Labels `blocking-key-v1`, `candidate-features-v1` | header | `09:63` (X1), `12:72` |
| Token rule, apostrophes, NFD/Mn/NFC, split, digit drop, comma rule, `g1`, `i1` | §§2-3 | `03:41-48`, `12:74-80` |
| Classes by General Category, per code point | §2 | work order 01, `12:449` (finding 14), `12:462` |
| Unicode 13.0 definition, core and reference obligations, per-code-point harness check | §2 | `12:420` (R-7); `phase-4e/04-code-reviewer-policy-report-01.md` F1; `phase-4e/05-er-policy-repair-order.txt` F1 |
| Stopword list | §4 | `03:49`, `12:80` |
| Space-joined token lists | §7 | `03:61-62` |
| Families, kinds, ladders | §8 | `12:82-92`, `09:28` (A1), `09:65-66` (X4) |
| R1C with `g1` | §8 | `09:28` (A1) |
| RW layout, trailing value | §§7-8 | `09:68` (X6), `12:96` |
| `_` placeholder | §7 | `09:67` (X5), `12:103` |
| `rootKeyText`, and its shape-only domain | §10 | `12:94`, `10:47-53`; domain from `phase-4e/04-code-reviewer-policy-report-01.md` F2 and `phase-4e/05-er-policy-repair-order.txt` F2 |
| Outcomes and where they occur | §11 | `09:31-42` (A3), `12:98-103` |
| `TOO_MANY_KEYS` scope | §11 | `09:55` (A7), `09:70` (X12), `14:166-172` (A-15) |
| `keyCount` | §11 | `12:141-144`, `10:68-75` |
| Coverage-reducing run parameters | §11 | `19:12`, `19:35` (D4) |
| Oversize by member count alone | §12 | `09:29` (A1), `12:105` |
| Level routing | §12 | `09:65-66` (X4) |
| Dispositions, last levels | §12 | `12:128-132`, `09:42` |
| J03 values for RX, RW, WX | §6 | `09:44-45` (A5), `12:87-92`, `12:107` |
| Cited J04 groups, A5 claim | §13 | `09:44-45` (A5, X9 at `09:69`), `12:107` |
| P1-P4 | §14 | `19:36-39` |
| P2 meaning and correction | §14 | `19:47-59`, `phase-4e/00-order.txt:26-28` |
| G-4E-1 | §15 | `09:59-60` (A13), `12:411` |
| J04 consumption sentence | §16 | `09:72-73`, `19:34` (D1) |
| "candidate generation only; not identity, not a match" | header | `12:181` |

## 19. POLICY CHOICES (step 1)

Each one is the narrowest reading where `19`, `14`, `12`, `09` and `03` leave a rule undetermined.

- **PC-1.** With exactly one comma and no name token before it, `family` is absent (NO_KEY for R1 and RW). The rule does not fall back to the no-comma reading. Reason: `03:47` takes the family from the family part only, and abstaining beats guessing a name order.
- **PC-2.** W1 with no title token is NO_KEY. Reason: the A3 list (`09:32-36`) does not name it, but `12:99` defines NO_KEY as "the family's L0 key is undefined", and `W1|` with an empty component breaks the component grammar (`12:96`).
- **PC-3.** `FF` is the family of the author at position 0 only, and is absent when that author has no family. W3 is then NO_KEY. Reason: `03:63` says "first-author family" and "no authors" only. Using a later author would change what the key means.
- **PC-4.** The evaluation order of §11, which gives exactly one no-block outcome per (subject, family, level): empty key set, then the count bound (`CONTEXT_KEY_OVERFLOW` or `TOO_MANY_KEYS`), then `KEY_TOO_LONG`. Reason: the records give no order. A count outcome withholds every key whatever their lengths, and one outcome per (subject, family, level) matches the level invariant "parents with keys plus the no-block outcomes" (`12:333`).
- **PC-5.** `keyCount` for `KEY_TOO_LONG` is `|K|`, the number of keys withheld. Reason: `12:142` says "the number of keys dropped", and `12:102` says every key of that (subject, family, level) is withheld, so all of them are dropped. `10:72` ("at least 1") still holds.
- **PC-6.** `significant` keeps repeated tokens and digit tokens, in title order. Reason: `03:62` says "first three significant tokens" and defines significance by the stopword list alone.
- **PC-7.** RW takes both work namespaces, `doi` and `openalex-work`, and WX takes `doi` only. Namespace components are fixed literals, exempt from the token grammar. Reason: `12:88` says "one per work-namespace value" for RW, and `12:92` says `WX|doi|value`. The `openalex-work` literal contains `-`, so it cannot be a letter-or-digit token (`09:68`). Today an `openalex-work` value is held by OpenAlex records only, so its RW blocks yield no cross-source pair.
- **PC-8.** `coFamilies` counts every other author position, includes a family equal to the mention's own, and skips authors with no family. Reason: `03:54` says "one key per distinct coauthor family (the coauthors come from the mention's own work)" with no exclusion.
- **PC-9** (used by `candidate-features-v1.md` §2.7). An S conflict's scope also requires the conflict's (`sourceType`, `snapshot`, `recordId`) to be the subject's source. Reason: `09:77` says "subjectId equals the subject", and `14:78-82` (A-7) joins S conflicts by those scalars. For inputs that meet the J03 and J04 contracts the two readings agree.
- **PC-22** (repair order 4E-ER-POLICY-2, F3 c). A token-list component (`T` in W1, `S` in W2) is one or more tokens joined by single U+0020. It is exempt from the wording "every component is a letter-or-digit token or `_`" (`12:96`, `09:68`). Reason: `03:61-62` defines W1 as "all title tokens, space-joined" and W2 as the first three significant tokens, so these components hold several tokens. The space never occurs inside a token (§2), so the component splits back into its tokens unambiguously. `12:96` and `09:68` state the rule for single-value components, to keep `|` out of them, and a space keeps that property. PC-20 and PC-21 are in `candidate-features-v1.md` §11.
