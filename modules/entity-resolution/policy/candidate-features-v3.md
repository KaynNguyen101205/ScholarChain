# Policy `candidate-features-v3` (DRAFT): citation-neighbourhood and source-reliability features

| Item | Value |
|---|---|
| Label | `candidate-features-v3`, the proposed successor of `candidate-features-v2`. Its internal side codec would be `candidate-side-v3`. |
| Owner | `entity-resolution-engineer` (policy). Code: `domain-engineer` in `modules/core` (`CandidateFeatures`), shared by `core` (Scala 3) and `core212` (Scala 2.12), with no version-specific source root, under an `entity-resolution-engineer` consult review before `code-reviewer`. `hadoop-engineer` would own the upstream jobs and the candidate-run adoption (§11). This file defines no Scala. |
| Status | **DRAFT, not effective, adopted by nothing.** No run writes, reads or binds this label. Nothing here changes `candidate-features-v1`, `candidate-features-v2`, `candidate-side-v1`, `candidate-side-v2`, `blocking-key-v1`, `blocking-key-v2`, `match-scoring-v1`, any J01, J02, J03, J04, J05 or J06 behaviour, any accepted or frozen policy, freeze `er-evaluation-freeze-v1` (SHA-256 `2ccedbb59625e4fc593f74a651ead8c76520a0ba8659a0abcff8a827d24c2fad`) or the published held-out report. Acceptance would be a human edit of this Status row alone, and the acceptance record would cite the SHA-256 of the resulting bytes. Acceptance would make the label available. It would adopt it nowhere: §11 lists what adoption requires. |
| Acceptance versus adoption (D6) | **Acceptance of this DRAFT is distinct from production adoption.** Acceptance (the Status row edit and its acceptance record) makes the label available for later work orders. Production adoption is the separate list of gates in §11, each with its own review and human approval, and nothing in this file or in its acceptance performs any of them. **The evaluated configuration is unchanged:** `candidate-features-v1`, `blocking-key-v1`, `match-scoring-v1`, the identifier rules of `exact-identifier-v1` (with `source-identifier-normalization-v1`), and freeze `er-evaluation-freeze-v1` (`2ccedbb59625e4fc593f74a651ead8c76520a0ba8659a0abcff8a827d24c2fad`), together with the published held-out report, describe the frozen evaluation exactly as before. No result of that evaluation describes this label. |
| Acceptance order (D6) | This file now defines features over the namespaces of `exact-identifier-v2.md` (§2.7 to §2.9, §4). **Dependency order: `exact-identifier-v2.md` is accepted first, then this file.** This file's acceptance record cites the accepted SHA-256 of `exact-identifier-v2.md` and confirms that those accepted bytes differ from the D6 bytes pinned in "Written against" in that file's Status row alone (its acceptance is a Status-row edit). If `exact-identifier-v2.md` changes otherwise, this file needs a DRAFT revision before acceptance. |
| Authority | Work order 5A-ER-RB1RB3 (record `809`) item B, under human order record `805` item 1. Requirement R-B3 (record `558`). Gap record `564` R-B3. `candidate-features-v1.md` §5 lists "citation neighborhood" and "source reliability (a Phase 5 prior)" as not in the catalog. Revision D2: work order 5A-ER-RB1RB3-D2 (record `820`), answering review record `819` Part B findings B1, B2, B3 and B7 (§16). Revision D3: work order 5A-ER-RB1RB3-D3 (record `825`), answering review record `824` findings F3, F4 and I3 (§16). Revision D4: work order 5A-ER-RB1RB3-D4 (record `831`), answering review record `830` findings N1 (its §10 part), N3 and I-C, and the orchestrator's addition to order `831` on record `832` (domain-engineer's open choices 1 to 3) (§16). Revision D5: work order 5A-ER-RB1RB3-D5 (record `837`), answering review record `836` findings L1 and I1 (§16). Revision D6: work order 5A-ER-876 (record `879`), under human order record `876` item 4 (OQ-EI-5: "incorporate the §7.2 annex, §2.7 restatement and DOI-set differences into CF3 before acceptance") and that item's instruction "Keep production adoption and the original evaluated configuration distinct" (work order `879` item A5) (§16). Revision D7: work order 5A-ER-876-B (record `887`), under human order record `876` item 4, answering review record `886` findings F1, F2, F6 and F7 (§16). |
| Revision | **D7** (D6 had SHA-256 `a7a0835fe4a1cbd012aa6eea518d0d2e770dcf7cb87926fdd1975ffccbea2bdd`; D5 had SHA-256 `533b52d9d3bf75c4e6d961a202dba2fd2196bf51f295b55806c41a44c9ee8616`; D4 had SHA-256 `b22f4e7fd66afdce445f4aac705de50be845807dc295f1bf8ed4de930ff6cbfa`; D3 had SHA-256 `0fd47ff5a6c707bd447edf0645de6e002033df6b499a8bd36ce66c1c2ae71a3f`; D2 had SHA-256 `ad665a3ad38507d298cab45979a4bff99112aabe3ce7bf4c08c1f6dfb75a4a53`; D1 was record `816`, SHA-256 `8a8785d35e2ee5f0bc919a023bf56c0fd1d578cfa02d51346796ab8509e84d62`). Still DRAFT. D3 changed no vector, catalog entry, definition, status rule or invariant of D2. D4 changes no existing vector and no catalog entry. It settles three rules that record `832` found open (the DBLP and Crossref reference-element rules, and co-citation across snapshots), which changes the status rule of WORK entries 7 and 8 and one §4.1 invariant, and it adds vectors RE1–RE6, T15, T16 and M7 (§16). D5 changes no vector value, catalog entry, status rule, invariant or element value. It corrects the wording of the DBLP element rule, places the Crossref member selector in the future `crossref-slice-v2` and the element rule over selected strings in core, states the test level of each RE vector, and adds RE7 (§16). D6 adds the five identifier entries over the `exact-identifier-v2` namespaces (WORK catalog 32 → 37; WORK entries 14 to 32 of D5 are renumbered, §16), the bound identifier label (§2.7), the identifier value sets and `DX` differences (§2.8), the restatement of `candidate-features-v1.md` §2.7 (§2.9), and vectors IX1–IX17. **No D5 vector changed** (§9). D7 adds vectors IX18 and IX19 (the WORK pair `x` × `y` under both bindings) and changes no D6 vector, catalog entry, kind, allowed-status set, definition, status rule, invariant or validation rule. It completes the shared `openalex-slice-v3` description (§11 item 2), corrects section references (§2.8, §4), names the successor label of §12 and states the provenance gap of an `arxiv`-based ACCEPT as a requirement on the successor scoring label (§8 item 8, PC-50) (§16). Still DRAFT. |
| Inventory basis | Companion record `813` (read-only inventory; to be stored by the orchestrator). Its findings, as quoted in order `809`: citation neighbourhood and source reliability are missing from `candidate-features-v1`/`-v2`; OpenAlex `referenced_works`, `cited_by_count` and `related_works` are never requested; Crossref `reference` is absent (not requested); Crossref `is-referenced-by-count` is present but not stored; DBLP `<cite>` is absent; there is no CITES edge class. |
| Predecessor | `candidate-features-v2.md`, SHA-256 `38ff0bb993788d711de74dacdb0df11c7bacd529782263c33f6f2fdf10497fd8`, ACCEPTED and frozen. It is **not modified**. "As v2" means the text of that pinned file, and through it `candidate-features-v1.md` `6069a14b01719c09ca5fcf83abf8c6420af2062f6a24033639a33e9f609200ca`. |
| Written against (exact bytes, HEAD `37eb4e5`, clean tree) | `blocking-key-v2.md` `a742dfcbe525f81a7f90dcecd13b2262e987849feb2362618e4bba383260428a`. `blocking-key-v1.md` `3699513d86b59a78b605ae6eec165abfd163099119e92b8c90a3384355b524ad`. `match-scoring-v1.md` (MS, ACCEPTED) `447f264a731075634741b746cd26b10f26cd97710511db639cb043db08905594`. `CandidateFeatures.scala` `36670f82d3f88a1808de9556b8f9779673d58cee1134b8cd8eb433298400b09a`. `SourceRecords.scala` `933b633828c760324da2853ced993affea4aa6a19dddc3a77ea1fce79cc2c5be`. `WireEnums.scala` `0edc84abc9db4f02de4171a2a8e5fe440886a97d6f9b1048433d13b17960f31e`. `modules/hadoop/JOBS.md` `30b124346567f90b689fd1c00613a260986ffc4cba4b113d4b5486518bad1892`. (D6) `exact-identifier-v2.md` (DRAFT D6, working-tree bytes written under order `879`) `3c90056ee43b3821427c827e1237eb5d92a173661554e80b8af9bb47b1a09d80` (dependency order: header row "Acceptance order"). `candidate-features-v1.md` `6069a14b01719c09ca5fcf83abf8c6420af2062f6a24033639a33e9f609200ca` (its §2.6 and §2.7 are restated in §2.8 and §2.9). |
| Records read for D6 | Human order record `876` (verbatim) and work order record `879`. No label file. |
| Records read for D7 | Review record `886` and work order record `887`. No label file. |
| Inputs not read | No gold-set file, return file, card, `pool/` file, private evaluation directory, private input directory or real run output was opened to write this file. No label-derived number appears here. Every example value is synthetic. |
| Build variants | Shared `modules/core` source, compiled as `core` (Scala 3) and `core212` (Scala 2.12). Nothing here needs a version-specific root. Both variants must compile and pass the same tests, including every vector of §9. |

**Candidate generation only; not identity, not a match.** A feature is a measured fact about two records. It is not a score, a similarity judgement, a threshold, a confidence, a match decision or evidence of identity. This label combines no feature into anything. The rules of `blocking-key-v2.md` §13 bind every consumer, and §8 adds the rules for the new features.

## 0. What changes from v2

- **Unchanged.** Every v2 entry keeps its name, kind, definition, allowed statuses and missing rule (`candidate-features-v2.md` §§3-4), with its v1 text where v2 refers to it. The statuses, their precedence, the never-imputed rule and pair-locality (v2 §1) are unchanged, except for the one new kind of §1.
- **Added, WORK (16 entries):** `citation.coCitedByInter`, `citation.coCitedByUnion`, `citation.directCite`, `citation.refCountLeft`, `citation.refCountRight`, `citation.refInter`, `citation.refUnion`, `record.completenessLeft`, `record.completenessRight`, `source.classLeft` and `source.classRight`; and (D6, OQ-EI-5) the five identifier entries `exactId.arxivDisjoint`, `exactId.arxivShared`, `exactId.repositoryShared`, `exactId.s2CorpusShared` and `exactId.s2PaperShared`.
- **Added, MENTION (7 entries):** `record.completenessLeft`, `record.completenessRight`, `source.classLeft`, `source.classRight`, `work.citationDirectCite`, `work.citationRefInter` and `work.citationRefUnion`. The identifier entries add no MENTION entry.
- **Added kind:** `CODE` (§1).
- **Catalog sizes.** A MENTION pair carries exactly 29 entries (22 in v2, plus 7). A WORK pair carries exactly 37 (21 in v2, plus 16). D5's WORK catalog had 32.
- **Added (D6): the identifier binding.** A candidate run under this label binds an `exact-identifier-v1` run or an `exact-identifier-v2` run, fixed by its blocking label (§2.7). Under an `exact-identifier-v1` binding, every v2 entry and every D5 entry has its D5 value and the five identifier entries are `NOT_APPLICABLE`. Under an `exact-identifier-v2` binding, §2.8 states the value sets and the `DX` differences, and §2.9 restates `candidate-features-v1.md` §2.7. `exact-identifier-v2.md` §7 points here, and this file is the only definition of these features.
- **PC-11 is inherited, not decided here.** `title.tokenCountLeft` and `title.tokenCountRight` (WORK entries 28 and 29) keep v1's distinct-token count. The text of PC-11 is `candidate-features-v1.md` §11 ("POLICY CHOICES (step 1)"), the bullet that begins "**PC-11** (kept by the policy owner under repair order 4E-ER-POLICY-2, F4; **for human confirmation**)". Its worked example is the title `on the the road`, which gives 3 under PC-11 and 4 under the list length. `candidate-features-v2.md` §4 entry 12 carries the note "PC-11 still awaits human confirmation", and this file repeats it at WORK entry 28. A human decision on PC-11 would be recorded by the human; this file neither makes nor assumes one.

## 1. Values, kinds and statuses

`candidate-features-v2.md` §1 (that is, `candidate-features-v1.md` §1), unchanged, with one added kind:

| Kind | Values |
|---|---|
| `COUNT` | an integer ≥ 0 (v1) |
| `FLAG` | 0 or 1 (v1) |
| `DISTANCE` | an integer ≥ 0 (v1) |
| **`CODE`** | an integer from the closed code table of the entry. **Equality is the only defined relation.** A code has no order, no magnitude and no arithmetic. A value outside the table is invalid, and validation rejects it |

- The status precedence stays `NOT_APPLICABLE`, then `MISSING_*`, then `PRESENT`.
- **Never imputed** (v2 §1) applies to every new entry. In particular, a citation feature that is `MISSING_*` or `NOT_APPLICABLE` is never read as 0, as "no shared references" or as "does not cite".
- **Pair-local** (v2 §1) applies, with the one clarification of §2.5: the co-citation sets are upstream side values, as the conflict sets `C(x)` of `candidate-features-v1.md` §2.7 are.

## 2. Shared definitions

`candidate-features-v2.md` §2 unchanged. In addition:

### 2.1 Reference namespace of a side

Each side has a **reference namespace** `RNS`, fixed by its source type and never by its data:

| Side source type | `RNS` | Reference element value | Own identifier `OWN(w)` |
|---|---|---|---|
| `DBLP` | `dblp-key` | the text of one `<cite>` element, accepted only under the DBLP element rule below (D4). The `<cite>` placeholder `...` and any other value are dropped | `(dblp-key, recordId)` of the side's (own) work |
| `OPENALEX` | `openalex-work` | `normalize(openalex-work, raw)` under `source-identifier-normalization-v1`, the bare `W<digits>` | `(openalex-work, W…)` of the (own) work |
| `CROSSREF` | `doi` | `normalize(doi, raw)` under `source-identifier-normalization-v1`, with no routing of `exact-identifier-v2.md` §4 | `(doi, recordId)` of the (own) work |

- `dblp-key` is a reference-element namespace of this label only. It is not an `IdentifierNamespace`, J03 does not index it, and it is never an observation.
- **DBLP element rule (D4; record `832` item 1; wording corrected in D5, I1).** This label fixes the rule itself, because no DBLP slice that reads `<cite>` exists. A `<cite>` element's text `t` gives the element `(dblp-key, t)` exactly when both hold: (a) J01 would accept `t` as a record's `key` attribute, that is, `t` is a `Text.isToken` value (`JOBS.md` J01 reject 10, `INVALID_KEY`) and `dblp:` + `t` parses as a work ID (`StableIds.workId(DBLP, t)` is a Right); and (b) `t` is not the `<cite>` placeholder `...`. Condition (b) is this label's **addition** to J01's rule, not part of it: J01's key rule has no `...` exclusion, and `Text.isToken("...")` is true. The value is `t` unchanged. Nothing is trimmed, folded, decoded or prefix-stripped, so the value is comparable byte for byte with `OWN(w)` = `(dblp-key, recordId)`. Any other text, including an empty element and a value with surrounding whitespace, is dropped (RE1 to RE4, §9.6). A later slice that reads `<cite>` binds this rule as written. If its own key rule ever differs from J01's, a DRAFT revision of this label is needed before that slice can be bound.
- **Crossref element rule (D4; record `832` item 3; split by level in D5, L1).** The rule has two parts, at two levels. The core API works on selected strings, so it holds no JSON member handling.
  - **Member selector (slice level, the future `crossref-slice-v2`; §11 item 2).** From the `reference` array, in member order, one string is selected from each member that is a JSON object whose `DOI` member is present and is a JSON string: that string, unchanged. A member that is not an object (for example a string, a number, an array or `null`), a member with no `DOI` member, a `null` `DOI` and a non-string `DOI` (for example a number) select nothing and are dropped. No other member is read: not `unstructured`, `article-title`, `author`, `year`, `key` nor `doi-asserted-by`. This label fixes the selector, and `crossref-slice-v2` binds it as written. If that slice's own selection ever differs, a DRAFT revision of this label is needed before the slice can be bound, as for the DBLP rule.
  - **Element rule (core).** Core takes the selected `reference[*].DOI` strings. Each string `s` gives the element `(doi, normalize(doi, s))` under `source-identifier-normalization-v1`, and a string that does not normalize is dropped. §2.2 then forms `RF`: an empty selection, or one in which no string normalizes, gives an absent `RF`.
  A reference without a DOI is never matched by text, at either level, because that would be inference, not a measured identifier (RE5 to RE7; §9.6 states which part of each vector is a core test).
- Any other source type on a side is invalid under v3 (§7).
- **Comparable.** Two sides are comparable when their `RNS` are equal. With one `RNS` per source type, that means the two works have the same source type. Under P1 every candidate is DBLP × OpenAlex, so **no real candidate pair is comparable** (§9.4).

### 2.2 Reference set `RF(w)`

`RF(w)` is the set of distinct `(RNS, value)` pairs obtained by normalizing every element of the work's reference field, which is DBLP `<cite>`, OpenAlex `referenced_works[*]` or Crossref `reference[*].DOI`. An element that does not normalize is dropped. **An element equal to `OWN(w)` is a self-citation and is dropped too** (D2, B7; PC-44).

**`RF(w)` is absent** (an input that is MISSING) when any of these holds (PC-37):
- the side's bound upstream slice does not read the reference field (every slice that exists today; §11);
- the field is missing or null in the source record;
- the field is an empty list;
- no element remains after normalization and self-citation removal. So a list whose only element is the work itself is absent.

Otherwise `RF(w)` is present and non-empty. **An empty reference set is never a present value in v3.** That is a deliberate exception to PC-10: an empty `referenced_works` is how a provider says it has no reference data, not a measurement that the work cites nothing.

### 2.3 Citer set `CB(w)` (co-citation input)

`CB(w)` is the set of distinct `OWN(c)` of every work `c` of the **same source snapshot** as `w`, **other than `w` itself**, whose `RF(c)` is present and contains `OWN(w)`.
- It is computed by an upstream job over the whole bound snapshot (§11 item 4) and carried on the side.
- **`CB(w)` is absent** when the side's bound upstream slice does not read the reference field, because then no citer can be known.
- **`CB(w)` is present, and may be empty, otherwise.** An empty set is a measurement over a defined universe (the bound snapshot), so PC-10 applies to it (PC-38).
- `CB(w)` is **snapshot-bounded**. A larger snapshot can only add citers, so co-citation values describe that snapshot's coverage and are not stable under growth (§8, R-CF3-2).

**Self-citation (D2, B7).** A self-citation is a reference element of a work `c` that equals `OWN(c)`. It is the work citing its own record, not one researcher citing their own other work, and this label defines no name-based self-citation (§5).
- Within one snapshot, `OWN` identifies exactly one record, so `c` = `w` exactly when `OWN(c)` = `OWN(w)`.
- A self-citation is dropped from `RF(c)` (§2.2), so `w` is never in `CB(w)`. The "other than `w`" clause above states the same thing directly.
- Self-citations do not count anywhere: not in `refCount*`, `refInter`, `refUnion`, `directCite` or `coCitedBy*`.
- Two **different** records of one snapshot that cite each other are not self-citations, even when a later run would merge them. That is ordinary `directCite` evidence, bound by §8 item 3.
- The snapshot of §9.1a defines the inputs. The WORK vectors T12 to T14 are in §9.2, and the MENTION vector M6 is in §9.5; all four use that snapshot.

### 2.4 Comparable restrictions

For a comparable pair, `RF`, `CB` and `OWN` are already in the one shared `RNS`, so no further restriction is needed. For a pair that is not comparable, every citation entry is `NOT_APPLICABLE` before any presence check (§3, §4). This is the v1 meaning of `NOT_APPLICABLE`: "the policy defines no value for this pair, whatever data exist". A DBLP key, an OpenAlex work ID and a DOI cannot be compared without a lookup, and a lookup is not pair-local (PC-36).

**Snapshots (D4; record `832` item 2).** The snapshot of a side is the source snapshot of its subject, which is the `snapshot` that `mc1` already reads for each side (§11 item 6). For a comparable pair:
- `citation.coCitedByInter` and `citation.coCitedByUnion` are `NOT_APPLICABLE` when the two sides' snapshots differ, before any presence check (PC-46). `CB(L)` and `CB(R)` would then be measured over two different universes (§2.3), and their intersection or union would mix them.
- `citation.refCountLeft`, `citation.refCountRight`, `citation.refInter`, `citation.refUnion` and `citation.directCite`, and the MENTION entries `work.citation*`, are defined whatever the snapshots are. `RF` and `OWN` are the record's own values in a stable namespace, and comparing them is pair-local. A difference between two snapshots' reference lists is covered by §8 item 2, so it is never negative evidence.

### 2.5 Source class `SC(x)`

`SC(x)` is a code fixed by the side's source type, which is `provenance.sources[0].sourceType` of the side's subject:

| Code | Source type | Class name | Basis (a fact about how the source produces records, not a reliability weight) |
|---|---|---|---|
| 1 | `DBLP` | `CURATED_BIBLIOGRAPHY` | Records maintained by the dblp team, with editorial curation of records and author pages |
| 2 | `CROSSREF` | `PUBLISHER_DEPOSIT` | Metadata deposited by the publishing member, per DOI |
| 3 | `OPENALEX` | `AGGREGATED_INDEX` | Records merged algorithmically from several upstream sources, with algorithmic author disambiguation |

The code is nominal. **1 < 3 says nothing about reliability.** A per-class prior is a scoring-label value, and that label must justify it by evaluation (§8, PC-40).

### 2.6 Completeness checklist `K(w)`

For the side's (own) work `w`, which is the work itself for a WORK side and the mention's work for a MENTION side, each item below is 1 when its condition holds, else 0:

| Item | Condition | Read from |
|---|---|---|
| K1 | `year` is present | v1 side value |
| K2 | team size ≥ 1 | v1 side value |
| K3 | team size ≥ 1 and every author of `w` has a `family` (`blocking-key-v1.md` §3) | v1 side value |
| K4 | `DX(w)` is non-empty: the work has a normalized DOI observation in the bound identifier run | v1 side value |
| K5 | `VN(w)` is present (`candidate-features-v2.md` §2) | v2 WORK side; **new on MENTION sides** (§7) |
| K6 | `recordType` of `w` is present | **new on both sides** (§7) |

**"Has a `family`" is exactly `blocking-key-v1.md` §3 (D2, B1).** A single-token name such as `plato` or `王伟` **has** a family: its one letter token is the family, and it has no given part (`blocking-key-v1.md` §9, the `王伟` row). An author has no family only when its name has no letter token (for example `0001`), or when it has exactly one comma with no letter token before it (PC-1 of `blocking-key-v1.md`, for example `, ana`).

`K(w)` is the sum, an integer from 0 to 6. It reports how many of six named fields the record carries. It is not a quality grade. K2 is always 1 on a MENTION side and is kept so that one checklist serves both kinds.

### 2.7 Bound identifier label (D6)

Every candidate run under this label binds exactly one identifier run, as the v1 and v2 runs do (`candidate-features-v1.md` §2.6, "the bound identifier run"). The **bound identifier label** is that run's `policyVersion`. It is `exact-identifier-v1` or `exact-identifier-v2`, and any other value is refused.

- **It is fixed by the blocking label, never per run or per pair.** Each blocking label paired with this file (§12) states exactly one bound identifier label in its binding. Because the candidate ID `mc1` includes the blocking label (§11 item 6), two candidate runs that bind different identifier labels always have different blocking labels and so different candidate IDs. One candidate ID therefore never carries two sets of feature values (PC-49).
- **What the label fixes:**

| Input or entry | `exact-identifier-v1` binding | `exact-identifier-v2` binding |
|---|---|---|
| `DX`, `WIDV` (`WV` of v1), `OX` | `candidate-features-v1.md` §2.6, unchanged | §2.8 |
| `AX`, `S2P`, `S2C`, `RU` | Not defined | §2.8 |
| `C(x)` | `candidate-features-v1.md` §2.7, exactly as written | §2.9 (the restatement) |
| WORK entries 14, 15, 20, 21 and 22 (§4) | `NOT_APPLICABLE` | By their definitions |
| Every other entry | Its D5 definition and value | Its D5 definition, with the inputs of §2.8 and §2.9 |

- Under an `exact-identifier-v1` binding, every entry other than the five identifier entries has exactly its D5 value, so D5's vectors keep their values (§9).
- The bound identifier label is a property of the run, recorded through the blocking label of every side (§7). A run never mixes the two.

### 2.8 Identifier value sets and the `DX` differences under an `exact-identifier-v2` binding (D6)

From the bound run's J03 `exact-identifier-observation-v2` observations, as `candidate-features-v1.md` §2.6 does for v1, using only observations on the subject's own work:
- `AX(w)`: the distinct `arxiv` normalized values observed on work `w`;
- `S2P(w)`: the distinct `semantic-scholar-paper` values, and `S2C(w)`: the distinct `semantic-scholar-corpus` values. (`exact-identifier-v2.md` D5 §7.1 called these `SP` and `SC`. They are renamed here because `SC(x)` is this file's source class, §2.5.)
- `RU(w)`: the distinct `repository-url` values.
- **`DX(w)`**: the distinct `doi` values observed on `w`, as v1 defines it. **Its values differ from those under an `exact-identifier-v1` binding in exactly two ways**, both fixed by `exact-identifier-v2.md` §4:
  1. **Routed-prefix exclusion.** A DOI under `10.48550/arxiv.` or `10.5281/zenodo.` is never a `doi` observation. It becomes an `arxiv` or `repository-url` observation, or is counted (`NOT_NORMALIZED_ARXIV_DOI`, `NOT_NORMALIZED_ZENODO_DOI`). So `DX(w)` never holds such a value.
  2. **Location DOIs counted, not observed.** `doi` is observed from `exact-identifier-v1`'s sources only, DBLP `sourceUrls[j]` and the dedicated DOI fields (OpenAlex `doi`, `ids.doi`, Crossref `DOI`). A DOI in an OpenAlex location value (`locations[k]`, `primary_location` or `best_oa_location` URLs; `exact-identifier-v2.md` §1, EI-PC-10, EI-PC-11) is counted `LOCATION_URL_DOI_NOT_OBSERVED` unless routed, and never enters `DX`.
  So, for the same input records, `DX(w)` under a v2 binding is `DX(w)` under a v1 binding minus the routed-prefix values. **No work gains a DOI**, a `doi` S or K conflict, or K4 = 1.
- **`WIDV(w)`** (`WV(w)` of v1): its definition is unchanged, the `doi` and `openalex-work` pairs observed on `w`. Its `doi` part is `DX(w)`, so it loses the routed-prefix values in the same way. Its `openalex-work` part is unchanged.
- `OX(m)` is unchanged: `orcid` is not affected by `exact-identifier-v2`.
- **Entries whose values can differ between the two bindings, on the same records:** WORK `exactId.doiDisjoint` and `exactId.doiShared` (through `DX`), `exactId.conflictsLeft` and `exactId.conflictsRight` (through §2.9), `record.completeness*` (K4), the five identifier entries; MENTION `work.exactIdShared` (through `WIDV`) and `record.completeness*` (K4). MENTION `exactId.conflicts*` keep their values, because a mention's scopes reach only `orcid` and `openalex-author` conflicts, which `exact-identifier-v2` leaves unchanged, and never its work's conflicts (IX15). `exactGroupIds` changes through `WIDV`, and `exactConflictIds` through `C(x)` (§6); both cite the `-v2` records of the bound run, whose ID scheme is `domain-engineer`'s. The RW and WX keys of the paired blocking label read `WIDV` and `DX`, so their values change for the same works although their rule text need not (§11 item 1a). A pair whose only DOI on each side, under a v1 binding, is one shared routed arXiv DOI has `doiShared` `PRESENT` 1 under a v1 binding, and `doiShared` `MISSING_BOTH` and `arxivShared` `PRESENT` 1 under a v2 binding (IX18, IX19; D7). No MENTION entry reads `AX`, so a mention pair can lose a `work.exactIdShared` value without a replacement (IX16).

### 2.9 Conflict scopes S, K and M: restatement of `candidate-features-v1.md` §2.7 for an `exact-identifier-v2` binding (D6)

Under an `exact-identifier-v1` binding, `C(x)` is `candidate-features-v1.md` §2.7 exactly as written. **Under an `exact-identifier-v2` binding, the following text replaces it in full.** It is a restatement for this binding only and does not reinterpret the frozen text for any other.

`C(x)` is the set of distinct `conflictId`s of the J04 `exact-identifier-conflict-v2` records of the bound identifier run whose scope contains subject `x`. **Oversize conflicts are included.** Their scope scalars stay when their lists are empty, so the scope is always exact. A conflict's scope contains `x` as follows:

| Scope | Conflict `kind` | Contains `x` when |
|---|---|---|
| S | `MULTIPLE_VALUES_ON_SUBJECT` | the conflict's `subjectId` is `x`'s subject ID, and its (`sourceType`, `snapshot`, `recordId`) is `x`'s source (POLICY CHOICE PC-9, `blocking-key-v1.md` §19) |
| K | `KEY_ON_MULTIPLE_RECORDS_OF_ONE_SNAPSHOT` | `x` is a WORK, and `x` has an `exact-identifier-observation-v2` observation of the conflict's (`namespace`, `normalizedValue`) whose source has the conflict's `sourceType` and `snapshot` |
| M | `KEY_ON_MULTIPLE_SUBJECTS_OF_ONE_RECORD` | `x` is a MENTION, and `x` has an `exact-identifier-observation-v2` observation of the conflict's (`namespace`, `normalizedValue`) whose source has the conflict's `sourceType`, `snapshot` and `recordId` |

- An S conflict can contain a WORK or a MENTION. A K conflict contains WORKs only, and an M conflict MENTIONs only.
- A mention's set does not include its work's conflicts.
- **The observations used are those of every namespace that an `exact-identifier-v2` J03 indexes and publishes:** `doi`, `openalex-work`, `orcid`, `openalex-author`, `arxiv`, `semantic-scholar-paper`, `semantic-scholar-corpus` and `repository-url` (`exact-identifier-v2.md` §3.1).
- **Conflict kinds by namespace** (`exact-identifier-v2.md` §3.1): `doi`, `openalex-work`, `arxiv`, `semantic-scholar-paper` and `semantic-scholar-corpus` carry S and K conflicts; `orcid` and `openalex-author` carry S and M conflicts. **The four new namespaces carry no M conflict**, because their subject is WORK. **`repository-url` carries no conflict at all** (`exact-identifier-v2.md` §3.4). Its observations are listed for completeness and contribute no conflict to `C(x)`.
- An `exact-identifier-conflict-v2` record in `repository-url`, or an M conflict in a new namespace, cannot be produced under `exact-identifier-v2`. Such a record is never counted, and a candidate run that meets one refuses its identifier binding (§11 item 5).
- `candidate-features-v1.md` §2.8 ("When a side was seen") applies unchanged, as in v2 (`candidate-features-v2.md` §2), so `exactId.conflictsLeft` and `exactId.conflictsRight` stay always `PRESENT`.
- **Effect.** `arxiv`, `semantic-scholar-paper` and `semantic-scholar-corpus` S and K conflicts now enter `C(x)`. That includes the intended `arxiv` K conflict of two records that list one preprint (`exact-identifier-v2.md` §3.3; IX11). They raise `exactId.conflicts*` and enter `exactConflictIds`. A successor scoring label that reads `exactId.conflicts*` as MS reads side conflicts would treat them as side conflicts (`exact-identifier-v2.md` R-EI-2). This is a visible conflict, not a silent loss.

## 3. Catalog for MENTION pairs (29 entries, in name order)

`L` and `R` are the mentions, `wL` and `wR` their works. "As v2" means the v2 entry, unchanged.

| # | Name | Kind | Allowed statuses | Rule |
|---|---|---|---|---|
| 1 | `affiliation.institutionInter` | COUNT | as v2 | v2 entry 1 |
| 2 | `coauthor.keyInter` | COUNT | as v2 | v2 entry 2 |
| 3 | `coauthor.keyUnion` | COUNT | as v2 | v2 entry 3 |
| 4 | `exactId.conflictsLeft` | COUNT | as v2 | v2 entry 4 |
| 5 | `exactId.conflictsRight` | COUNT | as v2 | v2 entry 5 |
| 6 | `exactId.orcidDisjoint` | FLAG | as v2 | v2 entry 6 |
| 7 | `exactId.orcidShared` | FLAG | as v2 | v2 entry 7 |
| 8 | `name.familyEditDistance` | DISTANCE | as v2 | v2 entry 8 |
| 9 | `name.familyEqual` | FLAG | as v2 | v2 entry 9 |
| 10 | `name.firstGivenEqual` | FLAG | as v2 | v2 entry 10 |
| 11 | `name.foldedEqual` | FLAG | as v2 | v2 entry 11 |
| 12 | `name.initialsCompatible` | FLAG | as v2 | v2 entry 12 |
| 13 | `name.tokenInter` | COUNT | as v2 | v2 entry 13 |
| 14 | `name.tokenUnion` | COUNT | as v2 | v2 entry 14 |
| 15 | `position.left` | COUNT | as v2 | v2 entry 15 |
| 16 | `position.right` | COUNT | as v2 | v2 entry 16 |
| 17 | `record.completenessLeft` | COUNT | `PRESENT` | **New** |
| 18 | `record.completenessRight` | COUNT | `PRESENT` | **New** |
| 19 | `source.classLeft` | CODE | `PRESENT` | **New** |
| 20 | `source.classRight` | CODE | `PRESENT` | **New** |
| 21 | `teamSize.left` | COUNT | as v2 | v2 entry 17 |
| 22 | `teamSize.right` | COUNT | as v2 | v2 entry 18 |
| 23 | `work.citationDirectCite` | FLAG | `NOT_APPLICABLE`, `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` | **New** |
| 24 | `work.citationRefInter` | COUNT | `NOT_APPLICABLE`, `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` | **New** |
| 25 | `work.citationRefUnion` | COUNT | `NOT_APPLICABLE`, `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` | **New** |
| 26 | `work.exactIdShared` | FLAG | as v2 | v2 entry 19 |
| 27 | `work.titleTokenInter` | COUNT | as v2 | v2 entry 20 |
| 28 | `work.titleTokenUnion` | COUNT | as v2 | v2 entry 21 |
| 29 | `work.yearDistance` | DISTANCE | as v2 | v2 entry 22 |

Name order check (unsigned UTF-8 byte order): `position.right` < `record.…` (`p` < `r`); `record.completenessLeft` < `record.completenessRight` (`L` < `R`); `record.…` < `source.…` (`r` < `s`); `source.classLeft` < `source.classRight`; `source.…` < `teamSize.…` (`s` < `t`); `teamSize.right` < `work.…` (`t` < `w`); `work.citationDirectCite` < `work.citationRefInter` (`D` < `R`); `work.citationRefInter` < `work.citationRefUnion` (`I` < `U`); `work.citationRefUnion` < `work.exactIdShared` (`c` < `e`).

Definitions of the new MENTION entries:

17. **`record.completenessLeft`.** Inputs: the left mention's work's checklist. Always `PRESENT` with `K(wL)`, 0 to 6.
18. **`record.completenessRight`.** As entry 17, with `K(wR)`.
19. **`source.classLeft`.** Inputs: the left side's source type. Always `PRESENT` with `SC(L)`, one of {1, 2, 3}.
20. **`source.classRight`.** As entry 19, with `SC(R)`.
23. **`work.citationDirectCite`.** Inputs: `RF(wL)`, `RF(wR)`, `OWN(wL)`, `OWN(wR)`. In order:
    - `NOT_APPLICABLE` when the sides are not comparable (§2.4);
    - otherwise MISSING by side when the side's work's `RF` is absent;
    - otherwise `PRESENT` with 1 when `OWN(wL) ∈ RF(wR)` or `OWN(wR) ∈ RF(wL)`, else 0.
    On a MENTION pair, 1 says that one mention's work cites the other mention's work, which is self-citation context when the two are the same person. **It is never sufficient for ACCEPT** (§8).
24. **`work.citationRefInter`.** Inputs: `RF(wL)`, `RF(wR)`. `NOT_APPLICABLE` when not comparable. Otherwise MISSING by side when the side's work's `RF` is absent. Otherwise `PRESENT` with `|RF(wL) ∩ RF(wR)|`.
25. **`work.citationRefUnion`.** As entry 24, with `|RF(wL) ∪ RF(wR)|`. When `PRESENT` it is at least 1, because both sets are non-empty.

No co-citation entry is defined for MENTION pairs (PC-41).

## 4. Catalog for WORK pairs (37 entries, in name order)

`L` and `R` are the works.

| # | D5 # | Name | Kind | Allowed statuses | Rule |
|---|---|---|---|---|---|
| 1 | 1 | `authors.countLeft` | COUNT | as v2 | v2 entry 1 |
| 2 | 2 | `authors.countRight` | COUNT | as v2 | v2 entry 2 |
| 3 | 3 | `authors.firstFamilyEqual` | FLAG | as v2 | v2 entry 3 |
| 4 | 4 | `authors.keyInter` | COUNT | as v2 | v2 entry 4 |
| 5 | 5 | `authors.keyUnion` | COUNT | as v2 | v2 entry 5 |
| 6 | 6 | `authors.positionalFamilyEqualCount` | COUNT | as v2 | v2 entry 6 |
| 7 | 7 | `citation.coCitedByInter` | COUNT | `NOT_APPLICABLE`, `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` | **New** |
| 8 | 8 | `citation.coCitedByUnion` | COUNT | same as entry 7 | **New** |
| 9 | 9 | `citation.directCite` | FLAG | same as entry 7 | **New** |
| 10 | 10 | `citation.refCountLeft` | COUNT | `NOT_APPLICABLE`, `MISSING_LEFT`, `PRESENT` | **New** |
| 11 | 11 | `citation.refCountRight` | COUNT | `NOT_APPLICABLE`, `MISSING_RIGHT`, `PRESENT` | **New** |
| 12 | 12 | `citation.refInter` | COUNT | same as entry 7 | **New** |
| 13 | 13 | `citation.refUnion` | COUNT | same as entry 7 | **New** |
| 14 | — | `exactId.arxivDisjoint` | FLAG | `NOT_APPLICABLE`, `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT` | **New (D6)** |
| 15 | — | `exactId.arxivShared` | FLAG | same as entry 14 | **New (D6)** |
| 16 | 14 | `exactId.conflictsLeft` | COUNT | as v2 | v2 entry 7, with `C(x)` by binding (§2.7): §2.9 under `exact-identifier-v2` |
| 17 | 15 | `exactId.conflictsRight` | COUNT | as v2 | v2 entry 8, with `C(x)` by binding (§2.7): §2.9 under `exact-identifier-v2` |
| 18 | 16 | `exactId.doiDisjoint` | FLAG | as v2 | v2 entry 9, with `DX` by binding (§2.7): §2.8 under `exact-identifier-v2` |
| 19 | 17 | `exactId.doiShared` | FLAG | as v2 | v2 entry 10, with `DX` by binding (§2.7): §2.8 under `exact-identifier-v2` |
| 20 | — | `exactId.repositoryShared` | FLAG | same as entry 14 | **New (D6)** |
| 21 | — | `exactId.s2CorpusShared` | FLAG | same as entry 14 | **New (D6)** |
| 22 | — | `exactId.s2PaperShared` | FLAG | same as entry 14 | **New (D6)** |
| 23 | 18 | `record.completenessLeft` | COUNT | `PRESENT` | **New** |
| 24 | 19 | `record.completenessRight` | COUNT | `PRESENT` | **New** |
| 25 | 20 | `source.classLeft` | CODE | `PRESENT` | **New** |
| 26 | 21 | `source.classRight` | CODE | `PRESENT` | **New** |
| 27 | 22 | `title.foldedEqual` | FLAG | as v2 | v2 entry 11 |
| 28 | 23 | `title.tokenCountLeft` | COUNT | as v2 | v2 entry 12 (PC-11 still awaits human confirmation; its text is `candidate-features-v1.md` §11, bullet PC-11, §0 here) |
| 29 | 24 | `title.tokenCountRight` | COUNT | as v2 | v2 entry 13 |
| 30 | 25 | `title.tokenInter` | COUNT | as v2 | v2 entry 14 |
| 31 | 26 | `title.tokenUnion` | COUNT | as v2 | v2 entry 15 |
| 32 | 27 | `title.tokensEqual` | FLAG | as v2 | v2 entry 16 |
| 33 | 28 | `venue.equal` | FLAG | as v2 | v2 entry 17 |
| 34 | 29 | `venue.nameEqual` | FLAG | as v2 | v2 entry 18 |
| 35 | 30 | `venue.nameTokenInter` | COUNT | as v2 | v2 entry 19 |
| 36 | 31 | `venue.nameTokenUnion` | COUNT | as v2 | v2 entry 20 |
| 37 | 32 | `year.distance` | DISTANCE | as v2 | v2 entry 21 |

The "D5 #" column gives each entry's number in D5 (D6 renumbering; §16). Entries 16 to 19 keep their v2 definitions: under an `exact-identifier-v1` binding their inputs are v2's exactly, and under an `exact-identifier-v2` binding they read the `DX` of §2.8 and the `C(x)` of §2.9.

Name order check: `authors.positionalFamilyEqualCount` < `citation.…` (`a` < `c`); `citation.coCitedByInter` < `citation.coCitedByUnion` (`I` < `U`); `citation.coCitedBy…` < `citation.directCite` (`c` < `d`); `citation.directCite` < `citation.refCountLeft` (`d` < `r`); `citation.refCountLeft` < `citation.refCountRight` (`L` < `R`); `citation.refCountRight` < `citation.refInter` (`C` U+0043 < `I` U+0049); `citation.refInter` < `citation.refUnion`; `citation.…` < `exactId.…` (`c` < `e`); (D6) `exactId.arxivDisjoint` < `exactId.arxivShared` (`D` < `S`); `exactId.arxiv…` < `exactId.conflicts…` (`a` < `c`); `exactId.doiShared` < `exactId.repositoryShared` (`d` < `r`); `exactId.repositoryShared` < `exactId.s2CorpusShared` (`r` < `s`); `exactId.s2CorpusShared` < `exactId.s2PaperShared` (`C` < `P`); `exactId.s2PaperShared` < `record.…` (`e` < `r`); `record.…` < `source.…` < `title.…` (`r` < `s` < `t`).

Definitions of the new WORK entries:

7. **`citation.coCitedByInter`.** Inputs: `CB(L)`, `CB(R)`. In order:
   - `NOT_APPLICABLE` when the sides are not comparable, or (D4) when their snapshots differ (§2.4, "Snapshots");
   - otherwise MISSING by side when the side's `CB` is absent;
   - otherwise `PRESENT` with `|CB(L) ∩ CB(R)|`, the number of works in the snapshot that cite both.
8. **`citation.coCitedByUnion`.** As entry 7, with `|CB(L) ∪ CB(R)|`. It may be 0, when no work in the snapshot cites either side. A union of 0 gives no ratio, and a consumer must not invent one.
9. **`citation.directCite`.** As MENTION entry 23, on `L` and `R` themselves: `PRESENT` 1 when `OWN(L) ∈ RF(R)` or `OWN(R) ∈ RF(L)`. On a WORK pair, 1 says that one record cites the other. **It may block ACCEPT. It is never sufficient for REJECT** (§8).
10. **`citation.refCountLeft`.** Inputs: `RF(L)`. `NOT_APPLICABLE` when not comparable. Otherwise `MISSING_LEFT` when `RF(L)` is absent. Otherwise `PRESENT` with `|RF(L)|`, at least 1.
11. **`citation.refCountRight`.** As entry 10, for `R`, with `MISSING_RIGHT`.
12. **`citation.refInter`.** Inputs: `RF(L)`, `RF(R)`. `NOT_APPLICABLE` when not comparable. Otherwise MISSING by side when the side's `RF` is absent. Otherwise `PRESENT` with `|RF(L) ∩ RF(R)|`. This is bibliographic coupling.
13. **`citation.refUnion`.** As entry 12, with `|RF(L) ∪ RF(R)|`, at least 1 when `PRESENT`. The reference-set Jaccard is formed by a consumer as `refInter / refUnion`, with the integer test of MS §0.1 ("J(inter, union) ≥ a/b"). No ratio is stored, because v1 representation has integers only.
14. **`exactId.arxivDisjoint`** (D6). Inputs: `AX(L)`, `AX(R)` (§2.8). In order:
    - `NOT_APPLICABLE` under an `exact-identifier-v1` binding (§2.7);
    - otherwise MISSING by side when the side's `AX` is empty;
    - otherwise `PRESENT` with 1 when `AX(L) ∩ AX(R)` is empty, else 0.
    Identifier values are compared across source types: an `arxiv` value means the same submission whichever source asserted it, so the comparability rule of §2.4 does not apply to the identifier entries.
15. **`exactId.arxivShared`** (D6). As entry 14, with 1 when `AX(L) ∩ AX(R)` is non-empty, else 0. When both are `PRESENT`, `arxivShared + arxivDisjoint = 1`.
20. **`exactId.repositoryShared`** (D6). Inputs: `RU(L)`, `RU(R)`. `NOT_APPLICABLE` under an `exact-identifier-v1` binding. Otherwise MISSING by side when the side's `RU` is empty. Otherwise `PRESENT` with 1 when `RU(L) ∩ RU(R)` is non-empty, else 0. **0 is not negative evidence** (§8 item 8).
21. **`exactId.s2CorpusShared`** (D6). As entry 20, on `S2C`.
22. **`exactId.s2PaperShared`** (D6). As entry 20, on `S2P`. A pair with only `S2P` on one side and only `S2C` on the other is MISSING in both entries, never a disagreement (`exact-identifier-v2.md` EI-PC-4; IX8).
23. **`record.completenessLeft`.** Always `PRESENT` with `K(L)`, 0 to 6.
24. **`record.completenessRight`.** Always `PRESENT` with `K(R)`.
25. **`source.classLeft`.** Always `PRESENT` with `SC(L)`.
26. **`source.classRight`.** Always `PRESENT` with `SC(R)`.

No `…Disjoint` entry exists for `repository-url` or Semantic Scholar (`exact-identifier-v2.md` EI-PC-8).

### 4.1 Invariants (for implementation tests)

For every WORK pair:
- `refInter` and `refUnion` always have the same status. `coCitedByInter` and `coCitedByUnion` always have the same status.
- `refCountLeft` is `PRESENT` exactly when `refInter` is `PRESENT` or `MISSING_RIGHT`. `refCountRight` is `PRESENT` exactly when `refInter` is `PRESENT` or `MISSING_LEFT`.
- (D4) When the sides are not comparable, all seven `citation.*` entries are `NOT_APPLICABLE`. When they are comparable, none of `refCountLeft`, `refCountRight`, `refInter`, `refUnion` and `directCite` is `NOT_APPLICABLE`, and `coCitedByInter` and `coCitedByUnion` are `NOT_APPLICABLE` exactly when the two sides' snapshots differ. (D2 and D3 said "all seven together, or none", which held only for pairs within one snapshot.)
- When `refInter` is `PRESENT`: `refInter ≤ min(refCountLeft, refCountRight)`, `refCountLeft + refCountRight = refInter + refUnion`, and `refUnion ≥ 1`.
- When `coCitedByInter` is `PRESENT`: `coCitedByInter ≤ coCitedByUnion`.
- `directCite` is `PRESENT` exactly when `refInter` is `PRESENT`.
- (D2) `OWN(L) ∉ RF(L)`, `OWN(R) ∉ RF(R)`, `OWN(L) ∉ CB(L)` and `OWN(R) ∉ CB(R)`.
- (D6) Under an `exact-identifier-v1` binding, the five identifier entries (14, 15, 20, 21, 22) are `NOT_APPLICABLE`. Under an `exact-identifier-v2` binding, none of them is `NOT_APPLICABLE`.
- (D6) `arxivDisjoint` and `arxivShared` always have the same status, and when `PRESENT`, `arxivDisjoint + arxivShared = 1`.
- (D6) Under an `exact-identifier-v2` binding, no element of `DX(L)` or `DX(R)` starts with `10.48550/arxiv.` or `10.5281/zenodo.`.
- (D6) The status of each identifier entry depends only on the binding and on which sides' sets are empty. It never depends on the citation comparability of §2.4.

For every MENTION pair, the three `work.citation*` entries have the statuses that `citation.directCite`, `citation.refInter` and `citation.refUnion` would have for the pair (`wL`, `wR`). When the two mentions are on one work, `work.citationRefInter = work.citationRefUnion = |RF(w)|`, and `work.citationDirectCite` is `PRESENT` 0 or MISSING, never 1 (D2: self-citations are dropped).

## 5. Not in the catalog

Everything listed in `candidate-features-v2.md` §5, minus citation neighbourhood, source reliability and (D6) arXiv and Semantic Scholar IDs. Also not in v3:
- **OpenAlex `cited_by_count`, `referenced_works_count`, Crossref `is-referenced-by-count`.** These are popularity counts of one record. They are not pair evidence, they drift between snapshots, and comparing them would make citation volume look like identity (PC-42).
- **OpenAlex `related_works`.** This is OpenAlex's own algorithmic similarity list. Using it would import a provider's inference as a measured fact (PC-42).
- **OpenAlex `is_xpac`.** J02 counts it and does not store it. It is a candidate record-level reliability signal for a later label once a slice stores it.
- **The run's evidence class** (`REAL_API_SAMPLE`, `SYNTHETIC`). It is run-level, not a record property.
- **Citation context, citation intent and name-based self-citation detection.**
- (D6) `exactId.repositoryDisjoint`, `exactId.s2CorpusDisjoint` and `exactId.s2PaperDisjoint`: disagreement in these namespaces is not evidence (`exact-identifier-v2.md` §5.2, §5.3, EI-PC-8).
- (D6) Any identifier entry for MENTION pairs over the new namespaces. They are WORK namespaces, and `work.exactIdShared` keeps its v1 meaning over `WIDV` (§2.8).
- **An OpenAlex author ID pair feature.** See `exact-identifier-v2.md` §9.
- **A CITES graph edge class.** Graph contracts belong to `domain-engineer` (`modules/core`) and graph analytics to `spark-engineer`. This label defines a pair feature only, and creates no edge, export or graph record.

## 6. Group and conflict citations

`candidate-features-v2.md` §6, unchanged. References, citers, source classes and checklist items are not carried values `CV(x)`. They add nothing to `exactGroupIds` or `exactConflictIds`.

**Under an `exact-identifier-v2` binding (D6).** `CV(x)` keeps its definition: the `orcid` and `openalex-author` values of a mention, and `WIDV` of the (own) work. `AX`, `S2P`, `S2C` and `RU` are **not** carried values, so no `arxiv`, Semantic Scholar or `repository-url` group is cited in `exactGroupIds` (PC-50). `WIDV` loses the routed-prefix DOIs (§2.8), so their groups are not cited either. `exactConflictIds` is `C(left) ∪ C(right)` with `C(x)` of §2.9, so the new namespaces' S and K conflicts are cited. Neither list excludes, suppresses, ranks or labels anything (`candidate-features-v1.md` §6).

## 7. Binding: `candidate-side-v3`

`candidate-side-v3` is a new internal core codec, never published. Its wire format, field names and schema version string are `domain-engineer`'s. `CandidateFeatures.binding` for v3 pins it. `candidate-side-v1` and `-v2` are unchanged and stay bound to v1 and v2.

A `candidate-side-v3` carries everything `candidate-features-v2.md` §7 requires of a `candidate-side-v2`, and also:

| Value | MENTION side | WORK side | Read by |
|---|---|---|---|
| `RF` of the (own) work: absent, or a non-empty set of `(RNS, value)` pairs, strictly ascending under `UnsignedUtf8` by namespace then value | yes | yes | `citation.ref*`, `citation.directCite`, `work.citation*` |
| `OWN` of the (own) work: exactly one `(RNS, value)` pair | yes | yes | `citation.directCite`, `work.citationDirectCite` |
| `CB` of the work: absent, or a set of `(RNS, value)` pairs, possibly empty, strictly ascending | — (always absent) | yes | `citation.coCitedBy*` |
| `VN` presence of the (own) work | **yes (new)** | yes (v2) | K5 |
| `recordType` presence of the (own) work | **yes (new)** | **yes (new)** | K6 |
| (D6) `AX`, `S2P`, `S2C` and `RU` of the work: under an `exact-identifier-v2` binding, four sets, each possibly empty and strictly ascending under `UnsignedUtf8`; under an `exact-identifier-v1` binding, absent | — (always absent) | yes | WORK entries 14, 15, 20, 21, 22 |

- `blockingPolicyVersion` is that of the pairing in §12, and `featureSetVersion` is `candidate-features-v3`.
- A feature computed from a decoded side must equal the feature computed from the upstream records by these rules.
- **Validation of a side:**
  - every element of `RF`, `OWN` and `CB` has the namespace `RNS` of the side's source type, and its value is a fixed point of that namespace's rule (§2.1);
  - `RF`, when present, is non-empty;
  - (D2) neither `RF` nor `CB` contains the side's own `OWN` (§2.2, §2.3);
  - the source type is `DBLP`, `CROSSREF` or `OPENALEX`;
  - (D6) the bound identifier label is the one that the side's blocking label states (§2.7, §12), and it is `exact-identifier-v1` or `exact-identifier-v2`;
  - (D6) under an `exact-identifier-v1` binding, `AX`, `S2P`, `S2C` and `RU` are absent;
  - (D6) under an `exact-identifier-v2` binding, they are present on a WORK side and absent on a MENTION side; each element is a fixed point of its namespace's `source-identifier-normalization-v2` normalizer in the dedicated context (the K1 test of `exact-identifier-v2.md` §1); and no `DX` or `WIDV` value starts with `10.48550/arxiv.` or `10.5281/zenodo.`.
  Any other side is invalid, and the run fails it as a contract refusal. It is never repaired.
- **No truncation.** `RF` and `CB` are carried whole. When one exceeds a bound that `hadoop-engineer` sets, the run takes an explicit outcome under that job's limits (`JOBS.md`, "Limits: explicit outcomes, never truncation"), never a shortened set.

## 8. Use of the new features (binding on every consumer)

These rules extend `blocking-key-v2.md` §13 to v3. A scoring label that reads any v3 feature must state how it keeps them, and its consult review checks that.

1. **No v3 feature alone suffices for ACCEPT**, and neither does any combination of v3 features with each other or with the v2 rules of §13.
2. **Citation absence is never negative evidence.** `MISSING_*`, `NOT_APPLICABLE`, `refInter = 0`, `coCitedByInter = 0` and `directCite = 0` do not support REJECT, lower a score or move a pair toward non-identity. Reference lists differ for the same work across sources, versions and extraction quality.
3. **`citation.directCite = 1` on a WORK pair may only block ACCEPT** (route to UNRESOLVED or CONFLICT). It never REJECTs on its own, because a published version can cite its own preprint, and a provider merge can create a self-citation.
4. **`work.citationDirectCite = 1` on a MENTION pair is positive context only**, never sufficient for ACCEPT, because researchers cite colleagues as well as themselves.
5. **Co-citation is snapshot-bounded positive context** (§2.3). A consumer must not compare co-citation values across snapshots. On a pair whose two sides come from different snapshots, both co-citation entries are `NOT_APPLICABLE` (§2.4, "Snapshots"; D4).
6. **`source.class*` is nominal.** A consumer may use it only to select or weight other evidence by source (for example a different name-evidence weight when one side is DBLP). It must not ACCEPT or REJECT on class. Any per-class prior is chosen a priori and labelled as such until gold-set evaluation justifies it. With zero labelled calibration pairs today (MS §10), it cannot be calibrated.
7. **`record.completeness*` is never negative evidence.** A consumer may use low completeness only to route a pair toward abstention (UNRESOLVED), never toward REJECT or ACCEPT.
8. **(D6) Identifier entries.** A consumer keeps the tier roles of `exact-identifier-v2.md` §5, which are requirements on a successor scoring label:
   - `exactId.arxivShared` and `exactId.arxivDisjoint` may enter tier 1 only as `exact-identifier-v2.md` §5.1 places them, with DOI-like corroboration. They are never read by `W`. **`exactId.arxivShared` = 1 alone never ACCEPTs a pair whose sides may be a preprint and its publication:** without an explicit source link, which no field read here carries, such a pair is UNRESOLVED (`exact-identifier-v2.md` §5.1.2, the OQ-EI-1 decision).
   - `exactId.repositoryShared`, `exactId.s2CorpusShared` and `exactId.s2PaperShared` are supporting evidence only. Each may add at most a bounded positive contribution, justified by evaluation. None decides tier 1 or ACCEPTs alone, in any combination with each other.
   - **A 0, `MISSING_*` or `NOT_APPLICABLE` value of `repositoryShared`, `s2CorpusShared` or `s2PaperShared` is never negative evidence.**
   - A consumer bound to an `exact-identifier-v1` run sees the five entries as `NOT_APPLICABLE` and must not read them as absence of agreement.
   - **(D7, review `886` F7) Provenance gap of an `arxiv`-based ACCEPT: a requirement on the successor scoring label.** `AX` is not a carried value (§6, PC-50), so under this label no `arxiv` group is ever cited in `exactGroupIds`. A pair that `exact-identifier-v2.md` §5.1 row `X-W-ARXIV-SHARED` would ACCEPT therefore cites no group for the identifier that decided it: its evidence holds the rule and the `exactId.arxivShared` value, but neither the shared `arxiv` value nor its group. That is a provenance gap, not a measured fact. **The successor scoring label must not emit an ACCEPT whose deciding identifier evidence is `arxiv` while its decision cites no `arxiv` group for the shared value.** To ACCEPT on `arxiv` evidence, it must read a feature label that cites that group: a further DRAFT revision of this file while it is a DRAFT, or a successor feature label of `candidate-features-v3` once this file is accepted (§12). The missing citation is never itself a ground for REJECT. The successor states how it routes such a pair, and its consult review checks that the route is not ACCEPT.

## 9. Synthetic test vectors (SYNTHETIC; expected values for the domain implementation)

**Every value in this section is synthetic, made up for testing.** IDs `W9000001` to `W9000006` and `W9100011` to `W9100015` are invented. Unless stated, `PairOrder` puts the side with the smaller subject ID on the left. For works, `openalex:W9000001` < `openalex:W9000002` < …, and `dblp:…` < `openalex:…` (`d` < `o`).

**Exact vector count (D7).** §9 holds **62** vectors: T1–T16 (16), Q1–Q6 (6), C1–C7 (7), M1–M7 (7), RE1–RE7 (7) and IX1–IX19 (19). D7 adds IX18 and IX19 (§9.7) and changes no D6 vector. D6 held 60, added IX1–IX17 (§9.7) and changed no D5 vector. D5 held 43 and added RE7, which is slice-level (§9.6). D4 held 42. The snapshot tables of §9.1, §9.1a and §9.7 are inputs and are not counted.

**Identifier binding of the vectors (D6).** Every vector of §9.1 to §9.6 is under an `exact-identifier-v1` binding (§2.7). On it, the five identifier entries are `NOT_APPLICABLE`, and every value it states is its D5 value. None of their DOIs has a routed prefix, so `DX`, K4 and `C(x)` would be the same under an `exact-identifier-v2` binding too. Each vector of §9.7 names its binding.

### 9.1 A synthetic OpenAlex snapshot with references read

Assume an OpenAlex slice that reads `referenced_works` (none exists today; §11). Elements are `(openalex-work, W…)` pairs, written as their `W` value.

| Work | `referenced_works` as returned | `RF` | `CB` (derived, §2.3) |
|---|---|---|---|
| A `openalex:W9000001` | `W9100011`, `W9100012`, `W9100013`, `W9100014` | {W9100011, W9100012, W9100013, W9100014} | {W9000003, W9000004} |
| B `openalex:W9000002` | `W9100012`, `W9100013`, `W9100015` | {W9100012, W9100013, W9100015} | {W9000004, W9000006} |
| C `openalex:W9000003` | `https://openalex.org/W9000001`, `W9100011` | {W9000001, W9100011} | {W9000006} |
| D `openalex:W9000004` | `W9000001`, `W9000002` | {W9000001, W9000002} | {} (present, empty) |
| E `openalex:W9000005` | `[]` | **absent** (empty list, PC-37) | {} (present, empty) |
| F `openalex:W9000006` | `W9000002`, `W9000003`, `fixture-openalex:W1` | {W9000002, W9000003} (the fixture value does not normalize and is dropped) | {} |

A test can rebuild every `CB` from the `RF` column. For example, `CB(A)` = {C, D}, because only C and D have `W9000001` in their `RF`. No work of this snapshot cites itself, so the D2 self-citation rule changes no value of §9.1.

### 9.1a A second synthetic OpenAlex snapshot with self-citations (D2, B7)

This is a separate bound snapshot. Its works are never paired with those of §9.1, and its `CB` values are computed over these three works only. IDs `W9000007` to `W9000009` and `W9100016` are invented.

| Work | `referenced_works` as returned | `RF` | `CB` (derived, §2.3) |
|---|---|---|---|
| G `openalex:W9000007` | `W9000007`, `W9100016` | {W9100016} (the self-citation `W9000007` is dropped) | {W9000008} (H cites G; G's own self-citation does not count) |
| H `openalex:W9000008` | `W9000007`, `W9100016` | {W9000007, W9100016} | {} (present, empty) |
| J `openalex:W9000009` | `W9000009` | **absent** (the only element is a self-citation, so none remains; §2.2) | {} (present, empty: J is not its own citer) |

Under D1, which had no self-citation rule, `RF(G)` would have been {W9000007, W9100016}, `RF(J)` would have been {W9000009}, `CB(G)` would have been {W9000007, W9000008}, and `CB(J)` would have been {W9000009}. T12 to T14 and M6 pin the D2 values.

### 9.2 WORK pairs: citation entries

| # | Pair (L × R) | `refCountLeft` | `refCountRight` | `refInter` | `refUnion` | `coCitedByInter` | `coCitedByUnion` | `directCite` |
|---|---|---|---|---|---|---|---|---|
| T1 | A × B | `PRESENT` 4 | `PRESENT` 3 | `PRESENT` 2 | `PRESENT` 5 | `PRESENT` 1 (D) | `PRESENT` 3 (C, D, F) | `PRESENT` 0 |
| T2 | A × C | `PRESENT` 4 | `PRESENT` 2 | `PRESENT` 1 (W9100011) | `PRESENT` 5 | `PRESENT` 0 | `PRESENT` 3 (C, D, F) | `PRESENT` 1 (C cites A) |
| T3 | A × E | `PRESENT` 4 | `MISSING_RIGHT` | `MISSING_RIGHT` | `MISSING_RIGHT` | `PRESENT` 0 | `PRESENT` 2 (C, D) | `MISSING_RIGHT` |
| T4 | D × F | `PRESENT` 2 | `PRESENT` 2 | `PRESENT` 1 (W9000002) | `PRESENT` 3 | `PRESENT` 0 | `PRESENT` 0 | `PRESENT` 0 |
| T5 | B × D | `PRESENT` 3 | `PRESENT` 2 | `PRESENT` 0 | `PRESENT` 5 | `PRESENT` 0 | `PRESENT` 2 (D, F) | `PRESENT` 1 (D cites B) |
| T6 | `dblp:conf/syn/Smith20` × A | `NOT_APPLICABLE` | `NOT_APPLICABLE` | `NOT_APPLICABLE` | `NOT_APPLICABLE` | `NOT_APPLICABLE` | `NOT_APPLICABLE` | `NOT_APPLICABLE` |
| T7 | Two OpenAlex works under `openalex-slice-v2` (references not read) | `MISSING_LEFT` | `MISSING_RIGHT` | `MISSING_BOTH` | `MISSING_BOTH` | `MISSING_BOTH` | `MISSING_BOTH` | `MISSING_BOTH` |
| T8 | Two Crossref works under `crossref-slice-v1` (`reference` not requested) | `MISSING_LEFT` | `MISSING_RIGHT` | `MISSING_BOTH` | `MISSING_BOTH` | `MISSING_BOTH` | `MISSING_BOTH` | `MISSING_BOTH` |
| T9 | `crossref:10.9999/syn.0001` × A | `NOT_APPLICABLE` | `NOT_APPLICABLE` | `NOT_APPLICABLE` | `NOT_APPLICABLE` | `NOT_APPLICABLE` | `NOT_APPLICABLE` | `NOT_APPLICABLE` |
| T10 | Two DBLP works under `dblp-slice-v2` (`<cite>` not read) | `MISSING_LEFT` | `MISSING_RIGHT` | `MISSING_BOTH` | `MISSING_BOTH` | `MISSING_BOTH` | `MISSING_BOTH` | `MISSING_BOTH` |
| T11 | Two DBLP works under a slice that reads `<cite>`, in a snapshot holding only these two works: L `dblp:conf/syn/A20` with `<cite>` `conf/syn/X19`, `...`, `journals/syn/Y18`; R `dblp:conf/syn/B21` with `<cite>` `conf/syn/A20`, `journals/syn/Y18`. So `CB(L)` = {`conf/syn/B21`} and `CB(R)` = {} | `PRESENT` 2 (`...` dropped) | `PRESENT` 2 | `PRESENT` 1 (`journals/syn/Y18`) | `PRESENT` 3 | `PRESENT` 0 | `PRESENT` 1 | `PRESENT` 1 (R cites L) |
| T12 (D2) | G × H (§9.1a) | `PRESENT` 1 | `PRESENT` 2 | `PRESENT` 1 (W9100016) | `PRESENT` 2 | `PRESENT` 0 | `PRESENT` 1 (H) | `PRESENT` 1 (H cites G) |
| T13 (D2) | G × J (§9.1a) | `PRESENT` 1 | `MISSING_RIGHT` | `MISSING_RIGHT` | `MISSING_RIGHT` | `PRESENT` 0 | `PRESENT` 1 (H) | `MISSING_RIGHT` |
| T14 (D2) | H × J (§9.1a) | `PRESENT` 2 | `MISSING_RIGHT` | `MISSING_RIGHT` | `MISSING_RIGHT` | `PRESENT` 0 | `PRESENT` 0 | `MISSING_RIGHT` |

Notes:
- **T2.** C is itself in `CB(A)`. A side can be a citer of the other side, and co-citation counts it as a citer, not as a co-citer: `CB(C)` = {F} does not contain C.
- **T3.** E's empty list is absent, so the reference entries are MISSING. E's citer set is present and empty, so the co-citation entries are `PRESENT`. `directCite` is `MISSING_RIGHT` even though A does not cite E: the precedence of `candidate-features-v1.md` §1 puts MISSING before PRESENT (PC-39).
- **T4.** A co-citation union of 0 is `PRESENT` 0. A consumer forms no ratio from it.
- **T5.** No shared reference, but D cites B. Under §8 item 2, the 0 is not negative evidence. Under item 3, the 1 may only block ACCEPT.
- **T6 and T9.** Not comparable (§2.4). This is every real P1 pair (§9.4).
- **T12.** G's self-citation is not a reference, so `refCountLeft` is 1, not 2, and `refInter` is 1, not 2. H's citation of G is not a self-citation, because H and G are different records, so `directCite` is 1.
- **T13 and T14.** J's only reference is itself, so `RF(J)` is absent and the reference entries are `MISSING_RIGHT`. `CB(J)` is present and empty, because J is not its own citer. Under D1, T14's `coCitedByUnion` would have been 1 (J citing J).

### 9.3 Source class and completeness

| Side | Source | K1 year | K2 team ≥ 1 | K3 all families | K4 DOI obs. | K5 `VN` | K6 `recordType` | `K` | `SC` |
|---|---|---|---|---|---|---|---|---|---|
| Q1 | DBLP `inproceedings`, 2020, 3 authors with family, DOI, venue | 1 | 1 | 1 | 1 | 1 | 1 | 6 | 1 |
| Q2 | OpenAlex, 2021, 2 authors: `maria lopez` and `, ana` (one comma, empty family part, so **no family** under `blocking-key-v1.md` §3 and PC-1); no DOI, no venue, type present | 1 | 1 | 0 | 0 | 0 | 1 | 3 | 3 |
| Q3 | OpenAlex, no year, zero authors, DOI, venue, no type | 0 | 0 | 0 | 1 | 1 | 0 | 2 | 3 |
| Q4 | Crossref, 2019, 1 author with family, DOI (the anchor), container title, type | 1 | 1 | 1 | 1 | 1 | 1 | 6 | 2 |
| Q5 | DBLP `phdthesis`, 2018, 1 author with family, no DOI, no venue | 1 | 1 | 1 | 0 | 0 | 1 | 4 | 1 |
| Q6 (D2) | OpenAlex, 2021, 2 authors: `maria lopez` and the single-token name `plato` (which **has** the family `plato` under `blocking-key-v1.md` §3); no DOI, no venue, type present | 1 | 1 | 1 | 0 | 0 | 1 | 4 | 3 |

| # | Pair | `record.completenessLeft` | `record.completenessRight` | `source.classLeft` | `source.classRight` |
|---|---|---|---|---|---|
| C1 | Q1 × Q2 (DBLP left) | `PRESENT` 6 | `PRESENT` 3 | `PRESENT` 1 | `PRESENT` 3 |
| C2 | Q5 × Q3 (DBLP left) | `PRESENT` 4 | `PRESENT` 2 | `PRESENT` 1 | `PRESENT` 3 |
| C3 | Q4 × Q2 (`crossref:` < `openalex:`) | `PRESENT` 6 | `PRESENT` 3 | `PRESENT` 2 | `PRESENT` 3 |
| C4 | A side with source type `ORCID` or `SEMANTIC_SCHOLAR` | invalid side (§7) | — | — | — |
| C5 | A decoded `source.classLeft` with value 0 or 4 | invalid feature (outside the code table) | — | — | — |
| C6 (D2) | Q1 × Q6 (DBLP left) | `PRESENT` 6 | `PRESENT` 4 | `PRESENT` 1 | `PRESENT` 3 |
| C7 (D2) | Q4 × Q6 (`crossref:` < `openalex:`) | `PRESENT` 6 | `PRESENT` 4 | `PRESENT` 2 | `PRESENT` 3 |

**B1 resolution (D2).** D1's Q2 described a single-token name as having no family and gave K3 = 0 and K = 3. That contradicted `blocking-key-v1.md` §3: under §3 that author has a family, so K = 4. D2 does both of the following:
- **Q2 keeps K3 = 0 and K = 3**, so C1 and C3 keep their values (right side 3), because Q2's author is now **genuinely family-less under §3**: `, ana` has one comma and no letter token before it (PC-1).
- **The single-token case moves to Q6**, where it has a family and K = 4. C6 and C7 are the D1 pairs C1 and C3 with the single-token side, and they show the corrected value 4.

### 9.4 Real-data statuses (what the acquired batches can show)

Under P1 every real candidate is DBLP × OpenAlex, and no existing slice reads a reference field (record `813`). Therefore, on **every** real candidate:
- all seven WORK `citation.*` entries and all three MENTION `work.citation*` entries are `NOT_APPLICABLE` (T6);
- `source.classLeft` = 1 and `source.classRight` = 3 (C1, C2);
- `record.completeness*` are `PRESENT`;
- (D6) under an `exact-identifier-v1` binding, the five identifier entries are `NOT_APPLICABLE`. Under an `exact-identifier-v2` binding, they would be `MISSING_BOTH` on every pair of the acquired samples, because no acquired record carries an `arxiv`, Semantic Scholar or `repository-url` value (record `813`; `exact-identifier-v2.md` §6), and `locations` was never requested.

`PRESENT` citation values are reachable only on synthetic sides (§9.1, T11). The acquired data lack these fields:
- OpenAlex `referenced_works`, `cited_by_count` and `related_works` (never requested);
- Crossref `reference` (not requested);
- Crossref `is-referenced-by-count` (present, not stored);
- DBLP `<cite>` (absent from the samples).

### 9.5 MENTION pairs

Each mention is an OpenAlex mention on the named work of §9.1 unless stated, with the left mention as listed.

| # | Pair | `work.citationDirectCite` | `work.citationRefInter` | `work.citationRefUnion` | `source.classLeft`, `source.classRight` |
|---|---|---|---|---|---|
| M1 | mention on A × mention on C | `PRESENT` 1 | `PRESENT` 1 | `PRESENT` 5 | 3, 3 |
| M2 | mention on A × mention on E | `MISSING_RIGHT` | `MISSING_RIGHT` | `MISSING_RIGHT` | 3, 3 |
| M3 | DBLP mention × mention on A | `NOT_APPLICABLE` | `NOT_APPLICABLE` | `NOT_APPLICABLE` | 1, 3 |
| M4 | two mentions on A (positions 0 and 1) | `PRESENT` 0 | `PRESENT` 4 | `PRESENT` 4 | 3, 3 |
| M5 | mention on B × mention on D | `PRESENT` 1 | `PRESENT` 0 | `PRESENT` 5 | 3, 3 |
| M6 (D2) | two mentions on G (§9.1a; positions 0 and 1) | `PRESENT` 0 (the self-citation is dropped, so a work never cites itself) | `PRESENT` 1 | `PRESENT` 1 | 3, 3 |

Under an `exact-identifier-v1` binding, the other 22 MENTION entries and the 21 v2 WORK entries of any v3 pair have exactly the values that `candidate-features-v2.md` gives for the same two sides. (D6) Under an `exact-identifier-v2` binding, those entries that §2.8 lists can differ, as §9.7 shows.

### 9.6 Reference elements and snapshots (D4; record `832` items 1 to 3)

**Scope of the earlier vectors.** Every pair of §9.2 and §9.5 has both sides in one snapshot: the §9.1 snapshot, the §9.1a snapshot, or one snapshot of the named source for T7, T8, T10 and T11. The D4 snapshot rule of §2.4 therefore changes none of their values. T6 and T9 are not comparable, so the rule does not reach them.

Reference elements (§2.1, the DBLP and Crossref element rules):

| # | Source, element | Raw | Element |
|---|---|---|---|
| RE1 | DBLP `<cite>` | `conf/syn/X19` | `(dblp-key, conf/syn/X19)`, unchanged |
| RE2 | DBLP `<cite>` | `...` | dropped (placeholder) |
| RE3 | DBLP `<cite>` | one U+0020, then `conf/syn/X19` | dropped: not a `Text.isToken` value, and never trimmed |
| RE4 | DBLP `<cite>` | the empty text | dropped: not a `Text.isToken` value |
| RE5 | Crossref work `crossref:10.9999/syn.0100`, `reference` members r1 to r6 | r1 `{"key":"r1","DOI":"10.9999/SYN.0101"}`; r2 `{"key":"r2","unstructured":"A. Author. A synthetic title. 2019."}`; r3 `{"key":"r3","DOI":null}`; r4 `{"key":"r4","DOI":"10.9999/syn.0101","doi-asserted-by":"publisher"}`; r5 `{"key":"r5","DOI":101}`; r6 `{"key":"r6","DOI":"not a doi"}` | r1 and r4 give the one element `(doi, 10.9999/syn.0101)`. r2 (no `DOI`), r3 (`null`), r5 (not a string) and r6 (does not normalize) give none. `RF` = {`(doi, 10.9999/syn.0101)`}, so `refCount` = `PRESENT` 1 |
| RE6 | Crossref work `crossref:10.9999/syn.0102`, `reference` = [r2, r3] of RE5 | — | no element remains, so `RF` is **absent** (§2.2). On a comparable pair, its `refCount` is MISSING |
| RE7 (D5, L1) | Crossref work `crossref:10.9999/syn.0103`, `reference` = [`"10.9999/syn.0104"`, `{"key":"r8","DOI":"10.9999/syn.0105"}`] | — | The first member is a JSON string, not an object, so it selects nothing, although its text is a DOI. r8 selects `10.9999/syn.0105`. `RF` = {`(doi, 10.9999/syn.0105)`}. Slice level only |

**Test level of each RE vector (D5, L1).** §2.1 splits the Crossref rule into a slice-level member selector and a core element rule over selected strings. The core tests are RE1 to RE4, the core part of RE5 and the core part of RE6. The slice-level parts of RE5 and RE6, and RE7, are tests of the future `crossref-slice-v2` (§11 item 2), not core tests.

| # | Core test (core input → expected) | Slice-level test (`crossref-slice-v2`: members → selected strings) |
|---|---|---|
| RE1–RE4 | The `<cite>` text as given → the element as given (DBLP element rule, §2.1) | None. No `<cite>`-reading slice exists, and a later one passes the text unchanged |
| RE5 | The selected strings [`10.9999/SYN.0101`, `10.9999/syn.0101`, `not a doi`], from r1, r4 and r6 → `RF` = {`(doi, 10.9999/syn.0101)`}, so `refCount` = `PRESENT` 1. `not a doi` does not normalize and is dropped | Members r1 to r6 → exactly those three strings, in that order. r2 (no `DOI`), r3 (`null` `DOI`) and r5 (numeric `DOI`) select nothing |
| RE6 | The selected strings [] → `RF` absent (§2.2) | Members r2 and r3 → nothing selected |
| RE7 | None | Members [a JSON string, r8] → [`10.9999/syn.0105`] |

Pairs across snapshots. `S1` is the §9.1 snapshot. `S2` is a second synthetic OpenAlex snapshot, with a slice that reads `referenced_works`. In `S2`, `openalex:W9000002` has `RF` = {W9100012, W9100013, W9100015} and `CB` = {W9000004}, and `openalex:W9000005` has `referenced_works` `[]`.

| # | Pair (L × R) | `refCountLeft` | `refCountRight` | `refInter` | `refUnion` | `coCitedByInter` | `coCitedByUnion` | `directCite` |
|---|---|---|---|---|---|---|---|---|
| T15 | A (`S1`) × `openalex:W9000002` (`S2`) | `PRESENT` 4 | `PRESENT` 3 | `PRESENT` 2 | `PRESENT` 5 | `NOT_APPLICABLE` | `NOT_APPLICABLE` | `PRESENT` 0 |
| T16 | A (`S1`) × `openalex:W9000005` (`S2`) | `PRESENT` 4 | `MISSING_RIGHT` | `MISSING_RIGHT` | `MISSING_RIGHT` | `NOT_APPLICABLE` | `NOT_APPLICABLE` | `MISSING_RIGHT` |

| # | Pair | `work.citationDirectCite` | `work.citationRefInter` | `work.citationRefUnion` | `source.classLeft`, `source.classRight` |
|---|---|---|---|---|---|
| M7 | mention on A (`S1`) × mention on `openalex:W9000002` (`S2`) | `PRESENT` 0 | `PRESENT` 2 | `PRESENT` 5 | 3, 3 |

Notes:
- **T15.** The reference entries are defined across snapshots. The co-citation entries are not, although both `CB` sets are present.
- **T16.** `NOT_APPLICABLE` takes precedence over MISSING (§1), so the co-citation entries are `NOT_APPLICABLE` even though `CB` would be present on both sides. The reference entries follow T3.
- **M7.** MENTION pairs have no co-citation entry (PC-41), so the snapshot rule changes nothing on them.

### 9.7 Identifier entries, `DX` differences and restated conflict scopes (D6, OQ-EI-5)

Every value is synthetic. DBLP works are in one DBLP snapshot and OpenAlex works in one OpenAlex snapshot read by `openalex-slice-v3` (location URLs read, including the URL members of `primary_location` and `best_oa_location`; §11 item 2). IDs `W9000021` to `W9000033` are invented. `PairOrder` puts the DBLP side on the left (`dblp:` < `openalex:`). The source values follow `exact-identifier-v2.md` §4 (router) and §11.

Works:

| Work | Source values | `AX` | `S2P` | `S2C` | `RU` | `DX` under v2 | `DX` under v1 |
|---|---|---|---|---|---|---|---|
| a `dblp:conf/syn/Lee21` | `sourceUrls` [`https://arxiv.org/abs/2101.00001`] | {`2101.00001`} | {} | {} | {} | {} | {} |
| b `openalex:W9000021` | `doi` `https://doi.org/10.48550/arXiv.2101.00001` | {`2101.00001`} (routed) | {} | {} | {} | {} | {`10.48550/arxiv.2101.00001`} |
| c `dblp:journals/syn/Lee22` | `sourceUrls` [`https://doi.org/10.9999/syn.0201`, `https://arxiv.org/abs/2101.00005`] | {`2101.00005`} | {} | {} | {} | {`10.9999/syn.0201`} | {`10.9999/syn.0201`} |
| d `openalex:W9000022` | `doi` `10.48550/arxiv.2101.00005` | {`2101.00005`} (routed) | {} | {} | {} | {} | {`10.48550/arxiv.2101.00005`} |
| e `dblp:conf/syn/Kim21` | `sourceUrls` [`https://arxiv.org/abs/2101.00006`] | {`2101.00006`} | {} | {} | {} | {} | {} |
| f `openalex:W9000023` | `doi` `10.9999/syn.0202`; `locations[0].landing_page_url` `https://arxiv.org/abs/2101.00007` | {`2101.00007`} | {} | {} | {} | {`10.9999/syn.0202`} | {`10.9999/syn.0202`} |
| g `dblp:data/syn/Tool20` | `sourceUrls` [`https://github.com/Owner/Tool`] | {} | {} | {} | {`https://github.com/owner/tool`} | {} | {} |
| h `openalex:W9000024` | no `doi`; `locations[0].landing_page_url` `https://zenodo.org/records/9000003`, `locations[1].landing_page_url` `https://github.com/owner/tool.git` | {} | {} | {} | {`https://github.com/owner/tool`, `https://zenodo.org/records/9000003`} | {} | {} |
| i `dblp:data/syn/Tool21` | `sourceUrls` [`https://doi.org/10.5281/zenodo.9000004`] | {} | {} | {} | {`https://zenodo.org/records/9000004`} (routed) | {} | {`10.5281/zenodo.9000004`} |
| j `openalex:W9000025` | no `doi`; `locations[0].landing_page_url` `https://gitlab.com/group/other` | {} | {} | {} | {`https://gitlab.com/group/other`} | {} | {} |
| k `dblp:conf/syn/Ng21` | `sourceUrls` [`https://www.semanticscholar.org/paper/0123456789abcdef0123456789abcdef01234567`] | {} | {`0123456789abcdef0123456789abcdef01234567`} | {} | {} | {} | {} |
| l `openalex:W9000026` | no `doi`; `locations[0].landing_page_url` `https://api.semanticscholar.org/CorpusID:9000001` | {} | {} | {`9000001`} | {} | {} | {} |
| m `dblp:conf/syn/Ito21` | `sourceUrls` [`https://doi.org/10.9999/syn.0203`] | {} | {} | {} | {} | {`10.9999/syn.0203`} | {`10.9999/syn.0203`} |
| n `openalex:W9000027` | no `doi`, no `ids.doi`; `locations[0].landing_page_url` `https://doi.org/10.9999/syn.0203` (counted `LOCATION_URL_DOI_NOT_OBSERVED`) | {} | {} | {} | {} | {} | {} |
| o `dblp:conf/syn/Ota21` | `sourceUrls` [`https://arxiv.org/abs/2101.00008`] | {`2101.00008`} | {} | {} | {} | {} | {} |
| p `openalex:W9000028` | no `doi`; `locations` hold no equal value; `primary_location.pdf_url` `https://arxiv.org/pdf/2101.00008v1` (EI-PC-10, D6) | {`2101.00008`} | {} | {} | {} | {} | {} |
| q `dblp:conf/syn/Pub21` and q′ `dblp:journals/syn/Pre21` | each `sourceUrls` [`https://arxiv.org/abs/2101.00009`]: one `arxiv` K conflict `k1` in the DBLP snapshot under v2 | {`2101.00009`} each | {} | {} | {} | {} | {} |
| r `openalex:W9000029` | `doi` `10.48550/arxiv.2101.00009` | {`2101.00009`} (routed) | {} | {} | {} | {} | {`10.48550/arxiv.2101.00009`} |
| s `dblp:conf/syn/Abe21` | `sourceUrls` [`https://arxiv.org/abs/2101.00010`] | {`2101.00010`} | {} | {} | {} | {} | {} |
| t `openalex:W9000030` | `doi` `10.48550/arXiv.2101.00010`; `locations[0].landing_page_url` `https://arxiv.org/abs/2101.00011`: one `arxiv` S conflict `s1` on `t` under v2 | {`2101.00010`, `2101.00011`} | {} | {} | {} | {} | {`10.48550/arxiv.2101.00010`} |
| u `dblp:conf/syn/Use21` | `sourceUrls` [`https://github.com/owner/tool`, `https://gitlab.com/group/tool2`]; `g` lists the first too | {} | {} | {} | {`https://github.com/owner/tool`, `https://gitlab.com/group/tool2`} | {} | {} |
| v `dblp:conf/syn/Sato21` | `sourceUrls` [`https://doi.org/10.9999/syn.0204`] | {} | {} | {} | {} | {`10.9999/syn.0204`} | {`10.9999/syn.0204`} |
| w `openalex:W9000031` and w′ `openalex:W9000032` | each `locations[0].landing_page_url` `https://www.semanticscholar.org/paper/89abcdef0123456789abcdef0123456789abcdef`, no `doi`: one `semantic-scholar-paper` K conflict `k2` in the OpenAlex snapshot under v2 | {} | {`89abcdef0123456789abcdef0123456789abcdef`} each | {} | {} | {} | {} |
| x `dblp:journals/syn/Ode21` | `sourceUrls` [`https://doi.org/10.48550/arXiv.2101.00012`] | {`2101.00012`} (routed) | {} | {} | {} | {} | {`10.48550/arxiv.2101.00012`} |
| y `openalex:W9000033` | `doi` `10.48550/arxiv.2101.00012` | {`2101.00012`} (routed) | {} | {} | {} | {} | {`10.48550/arxiv.2101.00012`} |

No other conflict exists in either snapshot. Under a v1 binding, `AX`, `S2P`, `S2C` and `RU` are not defined (§2.7), and the `openalex-slice-v3` location values are not read by any `exact-identifier-v1` run.

WORK pairs. Columns: `arxivDisjoint`, `arxivShared`, `repositoryShared`, `s2CorpusShared`, `s2PaperShared`, `doiDisjoint`, `doiShared`, `conflictsLeft`, `conflictsRight`. "MB", "ML" and "MR" are `MISSING_BOTH`, `MISSING_LEFT` and `MISSING_RIGHT`; "NA" is `NOT_APPLICABLE`; a number is `PRESENT` with that value.

| # | Pair | Binding | arxivDisj. | arxivShared | repoShared | s2Corpus | s2Paper | doiDisj. | doiShared | confl. L | confl. R |
|---|---|---|---|---|---|---|---|---|---|---|---|
| IX1 | a × b | v2 | 0 | 1 | MB | MB | MB | MB | MB | 0 | 0 |
| IX2 | a × b | v1 | NA | NA | NA | NA | NA | ML | ML | 0 | 0 |
| IX3 | c × d | v2 | 0 | 1 | MB | MB | MB | MR | MR | 0 | 0 |
| IX4 | c × d | v1 | NA | NA | NA | NA | NA | 1 | 0 | 0 | 0 |
| IX5 | e × f | v2 | 1 | 0 | MB | MB | MB | ML | ML | 0 | 0 |
| IX6 | g × h | v2 | MB | MB | 1 | MB | MB | MB | MB | 0 | 0 |
| IX7 | i × j | v2 | MB | MB | 0 | MB | MB | MB | MB | 0 | 0 |
| IX8 | k × l | v2 | MB | MB | MB | ML | MR | MB | MB | 0 | 0 |
| IX9 | m × n | v2 | MB | MB | MB | MB | MB | MR | MR | 0 | 0 |
| IX10 | o × p | v2 | 0 | 1 | MB | MB | MB | MB | MB | 0 | 0 |
| IX11 | q × r | v2 | 0 | 1 | MB | MB | MB | MB | MB | 1 (`k1`) | 0 |
| IX12 | s × t | v2 | 0 | 1 | MB | MB | MB | MB | MB | 0 | 1 (`s1`) |
| IX13 | u × h | v2 | MB | MB | 1 | MB | MB | MB | MB | 0 | 0 |
| IX14 | v × w | v2 | MB | MB | MB | MB | ML | MR | MR | 0 | 1 (`k2`) |
| IX18 (D7) | x × y | v2 | 0 | 1 | MB | MB | MB | MB | MB | 0 | 0 |
| IX19 (D7) | x × y | v1 | NA | NA | NA | NA | NA | 0 | 1 | 0 | 0 |

MENTION pairs and one side:

| # | Case | Binding | Values |
|---|---|---|---|
| IX15 | mention at position 0 of `q` × mention at position 0 of `r` | v2 | `exactId.conflictsLeft` `PRESENT` 0 and `exactId.conflictsRight` `PRESENT` 0: `k1` is the work's K conflict, and a mention's set does not include its work's conflicts (§2.9). `work.exactIdShared` `MISSING_LEFT` (`WIDV(q)` = {}) |
| IX16 | mention at position 0 of `x` × mention at position 0 of `y` | v1 and v2 | `work.exactIdShared`: under v1, `PRESENT` 1 (`WIDV(x)` = {(`doi`, `10.48550/arxiv.2101.00012`)}, `WIDV(y)` = that pair and (`openalex-work`, `W9000033`)); under v2, `MISSING_LEFT` (`WIDV(x)` = {}). No MENTION entry reads `AX`, so nothing replaces the lost value (§2.8) |
| IX17 | WORK side Q7: DBLP `article`, 2021, 2 authors with family, `sourceUrls` [`https://doi.org/10.48550/arXiv.2101.00013`], venue present, type present | v1 and v2 | `K` = 6 under v1 (K4 = 1); `K` = 5 under v2 (K4 = 0, because `DX` = {}). `SC` = 1 under both |

Notes:
- **IX1 and IX2.** One pair, two bindings. The routed arXiv DOI leaves `DX` and becomes a shared `arxiv` value.
- **IX3 and IX4.** Under v1, the preprint's arXiv DOI and the publisher DOI give `doiDisjoint` = 1, which MS turns into REJECTED or CONFLICT (`exact-identifier-v2.md` EI-PC-3). Under v2 this is the shape of `X-W-ARXIV-SHARED-VERSION-AMBIGUOUS` (PL8), which stays UNRESOLVED (§8 item 8).
- **IX7.** `repositoryShared` = 0 is not negative evidence (§8 item 8). Under a v1 binding, `i` has `DX` = {`10.5281/zenodo.9000004`} and the DOI entries are `MISSING_RIGHT`.
- **IX8** is `exact-identifier-v2.md` S15.
- **IX9.** The DOI in `n`'s location is counted, not observed, under both bindings, so `doiShared` is MISSING, not 1.
- **IX10** reads `primary_location` (EI-PC-10, D6). Under D5's EI-PC-10, `AX(p)` would have been {} and the entries `MISSING_RIGHT`.
- **IX11.** Under a v1 binding, `conflictsLeft` is `PRESENT` 0: v1 has no `arxiv` namespace. **IX12.** Under a v1 binding, `conflictsRight` is `PRESENT` 0: v1 observes the one `doi` value of `t` and reads no location. **IX13.** `g` and `u` share a repository and `u` has two: no `repository-url` conflict exists (§2.9), so both counts are 0. **IX14.** The `semantic-scholar-paper` K conflict `k2` is counted on `w`.
- **IX18 and IX19 (D7, review `886` F2).** One pair, two bindings, whose only DOI on each side is the routed arXiv DOI `10.48550/arxiv.2101.00012`. Under v1 it is a shared DOI: `doiShared` 1 and `doiDisjoint` 0, with the five identifier entries `NOT_APPLICABLE`. Under v2 it leaves `DX` on both sides and becomes a shared `arxiv` value: `DX(x)` = `DX(y)` = {}, so both DOI entries are `MISSING_BOTH`, and `arxivShared` is 1. No `doi` or `arxiv` conflict exists under either binding, so the counts are 0 and 0. This is the routed-DOI effect of §2.8. IX1 and IX2 do not show it, because `a` has no DOI under v1 (`doiShared` `MISSING_LEFT`). IX16 is the MENTION pair on the same two works. The two rows follow IX14 because IX15 to IX17 were numbered in D6.

## 10. Relation to `exact-identifier-v2` (DRAFT)

- **(D6, OQ-EI-5) This file now carries what `exact-identifier-v2.md` §7 held through its D5:** the identifier entries (§4 entries 14, 15, 20, 21, 22), their value sets and the `DX` differences (§2.8), and the restatement of `candidate-features-v1.md` §2.7 (§2.9). `exact-identifier-v2.md` §7 points here and defines no pair feature. Through D5 this section said that v3 bound `exact-identifier-v1` runs only and refused an `exact-identifier-v2` run. That is withdrawn: v3 binds either label, as §2.7 fixes.
- **Changes against `exact-identifier-v2.md` D5 §7.2.** Names, kind (FLAG) and definitions are unchanged. `NOT_APPLICABLE` is added to the allowed statuses for an `exact-identifier-v1` binding. The Semantic Scholar value sets are renamed `S2P` and `S2C` (§2.8).
- **Under an `exact-identifier-v1` binding** `DX`, `WIDV` and `C(x)` are v2's values exactly, and every D5 entry has its D5 value.
- **Under an `exact-identifier-v2` binding**, `DX` excludes the routed arXiv and Zenodo DOIs and never holds a location DOI, so `DX` gains no value (§2.8; `exact-identifier-v2.md` §4 step 1c, EI-PC-11). For the same input records, no work gains a DOI, a `doi` S or K conflict, or K4 = 1. `C(x)` follows §2.9, which brings in the S and K conflicts of `arxiv`, `semantic-scholar-paper` and `semantic-scholar-corpus` and states that `repository-url` carries none.
- **Reference elements are never routed.** A Crossref reference DOI `10.48550/arxiv.…` stays a `doi` element (§2.1), so citation features do not depend on which identifier label is bound.
- **OQ-EI-1 (decided, record `876`).** No field read by this file is an explicit source link between a preprint and its publication (`exact-identifier-v2.md` §5.1.2). That includes the reference fields: `citation.directCite` = 1 is a citation, not a link, and may only block ACCEPT (§8 item 3).

## 11. What adoption would require

Each item is required. None is authorized by this file.

1. **Human acceptance** of this file (Status row edit; acceptance record with the resulting SHA-256), after `code-reviewer` review.
1a. **(D2, B2) Blocking label `blocking-key-v3`: authoring and acceptance.** §12 pairs v3 with `blocking-key-v3`, so that label must exist first:
   - `entity-resolution-engineer` authors it as a DRAFT policy file `modules/entity-resolution/policy/blocking-key-v3.md`. It does not exist today, and order `820` does not authorize writing it.
   - Its key text is byte-equal to `blocking-key-v2` at every (family, level), unless an `AX` key family is adopted with it (`exact-identifier-v2.md` §8 item 6). The identifier entries of this file need no key family: without one, they only describe pairs that other keys form.
   - (D6) It states exactly one bound identifier label, `exact-identifier-v1` or `exact-identifier-v2` (§2.7). Under an `exact-identifier-v2` binding, its RW and WX key values change for works with routed DOIs, although its rule text is byte-equal (§2.8). If both bindings are wanted, each needs its own blocking label, paired with this file in §12, so that candidate IDs never coincide across bindings (PC-49).
   - Its binding is stated in full: the Unicode version, `candidate-side-v3`, the bound identifier label (D6), and the OpenAlex upstream slice label that reads `referenced_works`. That label is the shared proposal `openalex-slice-v3` of item 2, or the later label named under item 2's rule.
   - It restates the v2 consumer rules of `blocking-key-v2.md` §13 together with §8 of this file.
   - It goes through `code-reviewer` review and **human acceptance** (Status row edit; acceptance record with its SHA-256), in the same way as this file. `candidate-features-v3` cannot be adopted before `blocking-key-v3` is accepted.
2. **Upstream slices (hadoop-engineer; dataset-engineer for the requests):**
   - an OpenAlex slice (proposed `openalex-slice-v3`) that requests and stores `referenced_works`. **One shared slice proposal (D3, F3):** `openalex-slice-v3` is the same proposal as `exact-identifier-v2.md` §8 item 3, and it reads **both** field groups: `referenced_works` for this label, and, for `exact-identifier-v2`, `locations[k].landing_page_url` and `.pdf_url` and (D7, review `886` F1) the `landing_page_url` and `pdf_url` members of `primary_location` and `best_oa_location` (`exact-identifier-v2.md` §8 item 3, EI-PC-10; §2.8 and IX10 here). Each label reads only its own fields from a run of that slice, so neither label's semantics depends on the other. If, when `hadoop-engineer` authors the slice, only one of the two DRAFTs has been accepted, the slice may read only that DRAFT's fields under the name `openalex-slice-v3`. The other DRAFT then names its own later slice label (`openalex-slice-v4`) in a further DRAFT revision before its acceptance. Two different slices never share one label;
   - a Crossref slice (proposed `crossref-slice-v2`) that requests `reference` and stores the `reference[*].DOI` strings that the member selector of §2.1 selects (D5, L1), in member order. The selector's vectors (the slice-level parts of RE5 and RE6, and RE7; §9.6) are that slice's tests;
   - optionally, a DBLP slice (proposed `dblp-slice-v3`) that reads `<cite>`.

   Every existing slice label stays byte-identical and producible. Storage needs a record contract that `work-v1` does not have. The proposal is a separate references record per work, with provenance per element, so that `work-v1` stays frozen. The record design is `domain-engineer`'s.
3. **Acquisition:** new requests with these fields selected. This order authorizes none.
4. **A citation index job (hadoop-engineer)** that computes `CB` over one bound source snapshot from the stored references, published with its own completion and gate, and bound by hash into the candidate run. It must have no truncation (§7).
5. **Candidate run (hadoop-engineer):** J05s writes `candidate-side-v3` under `blocking-key-v3` (item 1a); J05/J06 gates accept the label pairing of §12; the run binds the reference and citer outputs. Crossref sides are refused by the candidate run today (`JOBS.md`, J02 CROSSREF "Gates and the downstream barrier"), so `SC` = 2 stays unreachable until that changes. (D6) The run binds an identifier run whose label is the blocking label's bound identifier label. J05i refuses every label other than `exact-identifier-v1` today (`exact-identifier-v2.md` §8 item 5), so an `exact-identifier-v2` binding needs that gate widened under its own order. The run also refuses an identifier run that holds a `repository-url` conflict or an M conflict in a new namespace (§2.9).
6. **Core (domain-engineer, both build variants, ER consult review):**
   - (D2, B2) **`BlockingPolicy`:** a version constant for `blocking-key-v3` (today `BlockingPolicy` has `Version` and `VersionV2` only), added to `BlockingPolicy.supported`, with a `BlockingPolicy.bindingFor("blocking-key-v3")` case stating item 1a's binding, and a family list through `BlockingFamily.forLabel`;
   - (D2, B2) **`CandidateFeatures`:** a version constant for `candidate-features-v3`, added to `CandidateFeatures.supported`. `CandidateFeatures.labelPairs` gains exactly one pair (`blocking-key-v3`, `candidate-features-v3`), so `isLabelPair` and the `MatchCandidates` label-pair check accept it and still refuse every mixed pair. `CandidateFeatures.bindingFor("candidate-features-v3")` pins `candidate-side-v3` and `blocking-key-v3`;
   - (D2, B2) **candidate ID:** `candidateId` stays `mc1:H(subjectKind, leftId, rightId, left.sourceType, left.snapshot, right.sourceType, right.snapshot, blockingPolicyVersion, featureSetVersion)`, computed from **both** labels. A v3 candidate therefore gets a new ID (§12). Tests must show that v1 and v2 candidate IDs, label pairs and bindings are byte-identical to today's;
   - the `CODE` kind and its validation;
   - the 23 new entries: the 18 of D5 and (D6) the 5 identifier entries, with their `NOT_APPLICABLE` rule under an `exact-identifier-v1` binding;
   - (D6) the bound identifier label in `BlockingPolicy.bindingFor` for each blocking label paired with this file, and the `exact-identifier-observation-v2` and `-conflict-v2` readers that §2.8 and §2.9 need (`exact-identifier-v2.md` §8 item 2);
   - `candidate-side-v3`, **together with every side-codec dispatch point in `MatchCandidates.scala` (D3, F4; read at SHA-256 `ea71c15deb97607b14ee44ccc1263501336b0809b052cd1bb6477a83446edcf1`)**. Each of these selects a side codec, or a side's validation rules, by label today and knows only v1 and v2:
     - `CandidateSide.schemaVersion` (instance method): today it returns `candidate-side-v2` for `blocking-key-v2` and **`candidate-side-v1` for every other label**. Without a v3 case, a `blocking-key-v3` side would be written under the `candidate-side-v1` schema version, which is a silent mislabel. It must name `candidate-side-v3` for the v3 label pair;
     - `CandidateSides.codecFor`: gains the `blocking-key-v3` → `candidate-side-v3` case and still returns None for any unsupported label;
     - `CandidateSides.write` and `CandidateSides.decode`: today `write` uses the v2 codec when `isV2Pair` holds and the v1 codec otherwise, and `decode` uses the v2 codec for a `candidate-side-v2` `schemaVersion` and the v1 codec otherwise. Each gains an explicit v3 branch, so a v3 side is never written or read by the v1 codec;
     - `CandidateSide.isV1Pair` and `CandidateSide.isV2Pair`: unchanged, plus an `isV3Pair` for (`blocking-key-v3`, `candidate-features-v3`);
     - `CandidateSide.onlyPair`: its two-way `v2: Boolean` selector must become a three-way choice, so that each codec accepts only its own label pair and refuses the other two;
     - (D4, N3) **`CandidateSide.validate`, its pair branch (lines 2417–2433):** today it is `if (isV1Pair(v))` the v1 rules (`venueName` null, `institutions` empty), `else` the v2 rules of `candidate-features-v2.md` §7 and PC-33 (VN on WORK sides only, IA on MENTION sides only). A v3 side falls into the `else` branch and would be validated under v2 rules: if the v3 codec carries a MENTION side's VN presence (§7) in `venueName`, the v2 rule refuses it, and in any case none of §7's v3 validation rules runs. It needs an explicit v3 branch, on `isV3Pair`, that applies §7's validation, and the v2 branch must test `isV2Pair` rather than fall through from `else`;
     - `CandidateContracts`: the v3 codec is listed apart, as `internalV2` is, so that `internal` and `internalV2` keep their contents.

     Tests must show that v1 and v2 sides are written, read and refused byte-identically to today, and that a v3 side is refused by the v1 and v2 codecs and a v1 or v2 side by the v3 codec. **These changes wire the label in, so they are adoption work under this item 6, never part of an additive, unwired implementation** (review record `824`: an unwired implementation changes none of `supported`, `labelPairs`, `bindingFor`, `codecFor` or the dispatch points above);
   - catalog, name-order and vocabulary tests;
   - every vector of §9 as a test, plus the invariants of §4.1, except the slice-level parts of RE5 and RE6 and the slice-level vector RE7, which belong to `crossref-slice-v2` (§9.6; D5, L1). Core's Crossref element rule takes selected strings only.
7. **Scoring:** a new scoring label that reads `candidate-features-v3`. `match-scoring-v1` refuses any feature set other than `candidate-features-v1` (`UNSUPPORTED_FEATURE_SET`, MS §0), so v3 cannot reach a v1 decision. That label must state how it keeps §8 and `blocking-key-v2.md` §13.
8. **Evaluation:** gold-set evaluation of that scoring label under an evaluation label that is not the frozen `er-evaluation-v1` held-out run. It reports precision, recall, F1, coverage and unresolved rate against `match-scoring-v1` on the same pairs. Because §9.4 makes every citation entry `NOT_APPLICABLE` on real P1 pairs, a citation feature cannot change any real decision until acquisition and pairing both change. (D6) The same holds for the identifier entries: they are `NOT_APPLICABLE` under an `exact-identifier-v1` binding and `MISSING_BOTH` on every acquired pair under an `exact-identifier-v2` binding (§9.4). The evaluation must say so rather than report a gain, and it must name the bound identifier label.

## 12. Label pairing

- `candidate-features-v2.md` §10 binds `blocking-key-v2` to `candidate-features-v2`, and this file does not reinterpret that rule. **v3 therefore pairs with a new blocking label**, proposed `blocking-key-v3`. Unless an `AX` key family is adopted with it, its key text is byte-equal to `blocking-key-v2` at every (family, level). The pairing is (`blocking-key-v3`, `candidate-features-v3`, `candidate-side-v3`) with the upstream slice labels of §11 item 2 and the bound identifier label that `blocking-key-v3` states (§2.7).
- (D6; wording D7, review `886` F7) A second blocking label paired with these feature definitions is allowed only to bind the other identifier label. It needs a policy change before it is used:
  - while this file is a DRAFT: a DRAFT revision of this file, and the pairing is (that blocking label, `candidate-features-v3`, `candidate-side-v3`);
  - once this file is accepted: a **successor feature label** of `candidate-features-v3`, that is, a new label in its own DRAFT file (for example `candidate-features-v4`), because accepted bytes are never edited and this file's pairings are fixed by this section. The pairing is then (that blocking label, the successor feature label, the side codec that the successor names), and that file states its own pairing rules. `candidate-features-v3`'s accepted pairings do not change. "Successor" here never means a successor blocking label, a successor scoring label or a successor of `exact-identifier-v2`.
- A record whose two labels come from different pairings is invalid, as in v2 §10.
- The v1 and v2 features stay producible, byte-identical, under their own labels.
- `mc1` includes both labels, so a v3 candidate has a new ID. Evaluation keys on the semantic pair, as `blocking-key-v2.md` §3 states.
- (D2) Authoring and accepting `blocking-key-v3`, and the core changes that make the pairing valid (the version constants, `supported`, `labelPairs`, `bindingFor` and the two-label candidate ID), are adoption items 1a and 6 of §11.

## 13. Vocabulary check

Rule (`candidate-features-v1.md` §8): no family or feature name contains `score`, `confidence`, `probability`, `decision`, `accept`, `reject`, `threshold`, `same`, `identity`, `resolved` or `link`.

I checked these as case-insensitive substrings:
- the 19 new names: the 14 of D5 (`citation.coCitedByInter`, `citation.coCitedByUnion`, `citation.directCite`, `citation.refCountLeft`, `citation.refCountRight`, `citation.refInter`, `citation.refUnion`, `record.completenessLeft`, `record.completenessRight`, `source.classLeft`, `source.classRight`, `work.citationDirectCite`, `work.citationRefInter`, `work.citationRefUnion`) and (D6) `exactId.arxivDisjoint`, `exactId.arxivShared`, `exactId.repositoryShared`, `exactId.s2CorpusShared` and `exactId.s2PaperShared`;
- (D6) the value-set names `AX`, `S2P`, `S2C` and `RU`;
- the kind `CODE`;
- the namespace literal `dblp-key`;
- the class names `CURATED_BIBLIOGRAPHY`, `PUBLISHER_DEPOSIT`, `AGGREGATED_INDEX`;
- the labels `candidate-features-v3`, `candidate-side-v3` and `blocking-key-v3`.

**None contains a banned word.** An implementation's catalog test repeats this check over the full v3 catalog: 29 MENTION names and 37 WORK names.

## 14. Residual risks

- **R-CF3-1. No real-data effect.** Every citation entry is `NOT_APPLICABLE` on every real P1 pair (§9.4). R-B3 is closed at the level of definitions and synthetic tests only. No recall, precision or coverage change may be claimed from it.
- **R-CF3-2. Co-citation depends on the snapshot.** The same pair can gain co-citers in a larger snapshot. Values are comparable only within one bound snapshot (§8 item 5).
- **R-CF3-3. Source class is a convenience proxy.** It describes the producer, not the record. A misused class prior could hide record-level errors. §8 item 6 limits its use, and the scoring label's consult review checks that.
- **R-CF3-4. Completeness is source-biased.** OpenAlex and DBLP fill different fields: DBLP has no institution, and OpenAlex `type` is optional. K values are therefore not comparable as quality across sources. §8 item 7 forbids using them as negative evidence.
- **R-CF3-5 (D6). The identifier binding changes values.** The same two records can have different `exactId.doi*`, `exactId.conflicts*`, K4 and `work.exactIdShared` values under the two bindings (§2.8, §9.7). §2.7 ties the binding to the blocking label, so the candidate IDs differ too, but a report that compares runs must name each run's binding.
- **R-CF3-6 (D6). The identifier entries have no real-data support.** No acquired record carries an `arxiv`, Semantic Scholar or `repository-url` value (`exact-identifier-v2.md` R-EI-1). Every identifier vector is synthetic, and no gain may be claimed.
- **R-CF3-7 (D6). New conflicts cost coverage.** Under an `exact-identifier-v2` binding, `arxiv` K conflicts enter `C(x)` (§2.9). They are intended abstention (`exact-identifier-v2.md` §3.3, R-EI-2), and their count must be measured before adoption.

## 15. Policy choices (v3)

PC-1 to PC-35 are in the v1 and v2 files and are unchanged.

- **PC-36.** Citation entries are `NOT_APPLICABLE` across source types, decided by source type and never by data. Reason: a DBLP key, an OpenAlex work ID and a DOI name cited works in disjoint namespaces, and any mapping is a lookup, not a pair-local measurement. Mapping OpenAlex references to DOIs upstream would need a new label that widens `RNS`.
- **PC-37.** An empty, missing or unnormalizable reference list is an absent `RF`, not a present empty set. This is an exception to PC-10. Reason: providers return `[]` when they hold no reference data, so a present 0 would be imputed evidence.
- **PC-38.** An empty citer set from a snapshot whose references were read is `PRESENT` with 0 (PC-10 applies). Reason: it is a measurement over a defined universe, and §8 item 2 keeps it from being negative evidence.
- **PC-39.** `directCite` follows the v1 status precedence: MISSING by side when either `RF` is absent, even when the other side's `RF` would show a citation. Reason: one status rule for all entries. The alternative, `PRESENT` 1 whenever a citation is observable, is more informative but makes the status depend on the value.
- **PC-40.** Source reliability is carried as a nominal class code (`CODE` kind), not as a prior. Reason: a feature is a measured fact, and a prior is a scoring value that must be justified by evaluation. Using `COUNT` would suggest an order the policy does not claim.
- **PC-41.** No co-citation entry for MENTION pairs. Reason: two mentions' works being co-cited says little about whether the two people are one person, and it would add two entries that are `NOT_APPLICABLE` on every real pair.
- **PC-42.** Provider counts (`cited_by_count`, `referenced_works_count`, `is-referenced-by-count`) and `related_works` are excluded. Reason: counts are per-record popularity, not pair evidence, and `related_works` is a provider's inference.
- **PC-43.** Completeness is one count over six named items, not six flags. Reason: it is a coarse routing signal (§8 item 7). Per-item flags would add 12 catalog entries without a stated consumer. A later label can split it.
- **PC-44 (D2).** A self-citation, meaning a reference element equal to the work's own `OWN`, is dropped from `RF`, so a work is never its own citer in `CB`. Reason: a record citing itself is a provider or extraction artefact, not pair evidence. Kept, it would inflate `refInter` whenever the other side cites the work, and it would make a work its own co-citer. The alternative, keeping the element and excluding it only from `CB`, leaves the `refInter` inflation in place.
- **PC-45 (D4; wording D5, I1).** The DBLP reference-element rule is fixed by this label: J01's record-key acceptance, applied to `<cite>` text that is unchanged, plus the exclusion of the placeholder `...`, which this label adds because J01's key rule accepts `...`. Reason: no `<cite>`-reading slice exists, and a rule that changes with a future slice would let a slice change feature values without a policy revision. Using J01's rule makes elements comparable byte for byte with `OWN`. Alternative: trim surrounding whitespace. Rejected, because it repairs a value, and repair is never applied.
- **PC-46 (D4).** Co-citation is `NOT_APPLICABLE` on a pair whose two sides come from different snapshots. Reference and direct-citation entries stay defined. Reason: `CB` is a measurement over one snapshot (§2.3), so a cross-snapshot intersection or union mixes two universes, while `RF` is a property of the record. Alternatives: compute co-citation anyway, which is the D2 code's behaviour (record `832` item 2) and makes values depend on two coverages; or make every citation entry `NOT_APPLICABLE` across snapshots, which hides comparable record-level evidence.
- **PC-47 (D4; levels D5, L1).** A Crossref `reference` member with no string `DOI` gives no element and is never matched by its text. The member selection is the future `crossref-slice-v2`'s, under this label's selector (§2.1). Core receives only the selected strings. Reason: matching `unstructured` or title text would be inference, not a measured identifier. If no member gives an element, `RF` is absent (PC-37).
- **PC-48 (D6).** The five identifier entries are `NOT_APPLICABLE` under an `exact-identifier-v1` binding. Reason: that run indexes none of their namespaces, so an empty set is not a measurement, and `MISSING` would suggest that a value could exist. Alternative, not chosen: refuse an `exact-identifier-v1` binding, which would make the citation features unadoptable until `exact-identifier-v2` is adopted.
- **PC-49 (D6).** The bound identifier label is fixed by the blocking label, not chosen per run. Reason: `mc1` includes the blocking and feature labels but no identifier label, so a per-run choice would let one candidate ID carry two sets of feature values. Alternatives, not chosen: add the identifier label to the candidate ID, which needs a new candidate-ID contract (`domain-engineer`); or bind `exact-identifier-v2` only, which couples this label's adoption to that one's.
- **PC-50 (D6).** `AX`, `S2P`, `S2C` and `RU` are not carried values `CV(x)`, so no group in those namespaces is cited in `exactGroupIds`. Reason: OQ-EI-5 asked for the annex, the §2.7 restatement and the `DX` differences, and none of them widens `CV(x)`. Citing the new groups would change the meaning of `candidate-features-v1.md` §6 for this binding. A successor scoring label that needs an `arxiv` group citation for an anchor must ask for it, and that needs a further revision. (D7) §8 item 8 states the resulting provenance gap as a requirement on that label: it must not ACCEPT on `arxiv` evidence while no `arxiv` group is cited. Conflicts are cited, through `C(x)` (§2.9).

## 16. Change log

| Revision | Record | Change |
|---|---|---|
| D1 | `809` / `816` | First DRAFT. SHA-256 `8a8785d35e2ee5f0bc919a023bf56c0fd1d578cfa02d51346796ab8509e84d62`, 441 lines. |
| D2 | `820`, answering review `819` Part B | **B1:** D1's Q2 gave a single-token name no family, which contradicts `blocking-key-v1.md` §3. Q2's author is now genuinely family-less under §3 (`, ana`, PC-1), so Q2, C1 and C3 keep K = 3. The single-token case moves to the new Q6, which has a family and K = 4, with new pairs C6 and C7. §2.6 states the §3 reading. **B2:** §11 adds item 1a, authoring and human acceptance of `blocking-key-v3`. It adds the core items to item 6: the `BlockingPolicy` version constant, `supported` and `bindingFor`; `CandidateFeatures` `supported`, `labelPairs` and `bindingFor`; and the candidate ID from both labels. §12 cross-references them. **B3:** §10 no longer implies that `C(x)` widens with `exact-identifier-v2`. A successor label must restate `candidate-features-v1.md` §2.7 over the widened namespace set. **B7:** §2.2 and §2.3 define self-citation and drop it from `RF`, so a work is never in its own `CB` (PC-44). §4.1 and §7 gain the matching invariants, and the new vectors are §9.1a, T12–T14 and M6. Catalog sizes are unchanged (29 and 32). B4, B5, B6 and B8 concern `exact-identifier-v2.md` only. Nothing frozen or accepted changed. |
| D3 | `825`, answering review `824` | **F3:** `openalex-slice-v3` is one shared proposal with `exact-identifier-v2.md` §8 item 3. It reads both `referenced_works` (this file) and `locations[k].*_url` (that file), with a stated rule if only one DRAFT is accepted when the slice is authored (§11 items 1a and 2). `exact-identifier-v2.md` D3 says the same. **F4:** §11 item 6 names every side-codec dispatch point in `MatchCandidates.scala` next to `candidate-side-v3`: `CandidateSide.schemaVersion`, `CandidateSides.codecFor`, `CandidateSides.write` and `.decode`, `CandidateSide.isV1Pair`/`isV2Pair` (plus `isV3Pair`), `CandidateSide.onlyPair` and `CandidateContracts`. It records that changing any of them is wiring, so it is adoption work and never part of an unwired implementation. **I3:** §2.3 now gives the four `CB` bullets directly after the `CB` definition, followed by the self-citation block. Its last bullet places T12–T14 in §9.2 and M6 in §9.5, both over the §9.1a snapshot. **No vector, catalog entry, definition, status rule, invariant or validation rule changed.** Every vector of §9 (T1–T14, Q1–Q6, C1–C7, M1–M6, and the §9.1 and §9.1a tables) is byte-identical to D2 apart from moved prose, so order `826` is unaffected. Catalog sizes are unchanged (29 and 32). F1, F2, I1 and I2 concern `exact-identifier-v2.md` only. Nothing frozen or accepted changed. |
| D4 | `831`, answering review `830` | **N1 (§10 part):** §10 states that `DX` gains no value under an `exact-identifier-v2` run, because that DRAFT now observes `doi` from v1's sources only and never from an OpenAlex location (`exact-identifier-v2.md` D4, EI-PC-11). For the same input records, `DX` under v2 is `DX` under v1 minus the routed prefixes, so no work gains a DOI, a `doi` conflict or K4 = 1. **N3:** §11 item 6 names `CandidateSide.validate`'s pair branch (`MatchCandidates.scala` lines 2417–2433, `if (isV1Pair(v)) … else` the v2 rules) as a dispatch point that needs an explicit v3 branch. The item's lead sentence now covers validation rules as well as codecs. Like the other dispatch points, changing it is wiring, so it is adoption work and never part of an unwired implementation. **I-C:** §10's stale "This file, D2," now reads "This file (DRAFT, as of D4)". **Record `832` items 1 to 3 (orchestrator's addition to order `831`):** (1) §2.1 fixes the DBLP reference-element rule in this label: J01's record-key acceptance (`Text.isToken`, and `dblp:` + text parses as a work ID) on unchanged `<cite>` text, with `...`, empty and whitespace-bearing text dropped (PC-45). This matches the D2 code's choice. (2) §2.4 "Snapshots": `citation.coCitedByInter` and `citation.coCitedByUnion` are `NOT_APPLICABLE` when the two sides' snapshots differ, while the reference and direct-citation entries stay defined (PC-46; §8 item 5). **This changes the D2 code's behaviour**, which checks no snapshot. (3) §2.1 states the Crossref reference-element rule: only a member with a string `DOI` gives an element, and a member with no `DOI`, a null or non-string `DOI`, or a non-object member is dropped and never matched by text (PC-47). This matches the D2 code's choice. **Changed IDs:** the status rule of WORK entry 7 (`citation.coCitedByInter`) and, through "As entry 7", entry 8 (`citation.coCitedByUnion`); the §4.1 invariant "all seven `citation.*` entries are `NOT_APPLICABLE` together, or none is", now stated per comparability and snapshot; the §2.1 DBLP element-value cell. **Added vectors** (new §9.6): RE1–RE6, T15, T16 and M7. **No existing vector changed.** §9.1 to §9.5 are byte-identical to D3 and D2, and §9.6 states that every earlier pair has both sides in one snapshot. No catalog entry, kind, name or allowed-status set changed, and the catalog sizes stay 29 and 32. N2, I-A and I-B concern `exact-identifier-v2.md` only. Nothing frozen or accepted changed. |
| D5 | `837`, answering review `836` | **L1:** settled as the orchestrator chose in order `837`. §2.1 splits the Crossref rule into two levels. The **member selector** (one string from each member that is a JSON object with a string `DOI`; a non-object member, a missing, `null` or non-string `DOI` selects nothing) belongs to the future `crossref-slice-v2`, which binds it as written. The **element rule** is core's: core takes the selected `reference[*].DOI` strings and normalizes each under `source-identifier-normalization-v1`, dropping a string that does not normalize. §9.6 gains a test-level table: RE1–RE4 and the core parts of RE5 (strings of r1, r4 and r6) and RE6 (no string) are core tests. The member rows of RE5 (r2 no `DOI`, r3 `null`, r5 numeric) and of RE6 are slice-level. New vector RE7 (a non-object member whose text is a DOI selects nothing), slice level only. §11 item 2 (the Crossref slice stores the selected strings) and item 6 (core tests exclude the slice-level parts), and PC-47, say the same. **I1:** §2.1's DBLP element rule now states the `...` exclusion as this label's addition to J01's key rule, which accepts `...` (`Text.isToken("...")` is true). PC-45 says the same. Wording only: the rule's result is unchanged. **Changed IDs:** none. RE1–RE6 keep their rows byte for byte. The element values of every vector are unchanged, and no catalog entry, kind, name, allowed-status set, status rule or invariant changed, so order `838` is unaffected. Vector count: 43 (T 16, Q 6, C 7, M 7, RE 7), up from 42. F1 and I2 concern `exact-identifier-v2.md` only; I3 needed no change. Nothing frozen or accepted changed. |
| D6 | `879`, under human order `876` item 4 | **OQ-EI-5 decided ("incorporate the §7.2 annex, §2.7 restatement and DOI-set differences into CF3 before acceptance").** New §2.7 (bound identifier label: `exact-identifier-v1` or `exact-identifier-v2`, fixed by the blocking label, PC-49), §2.8 (`AX`, `S2P`, `S2C`, `RU`; the two `DX` differences, routed-prefix exclusion and location DOIs counted not observed, including the `primary_location` and `best_oa_location` values of `exact-identifier-v2.md` EI-PC-10 D6; the effect on `WIDV`, K4, `work.exactIdShared` and the RW and WX key values) and §2.9 (the restatement of `candidate-features-v1.md` §2.7 over the eight namespaces and the `-v2` records: S and K on the new namespaces, no M, none on `repository-url`). **New WORK entries** 14 `exactId.arxivDisjoint`, 15 `exactId.arxivShared`, 20 `exactId.repositoryShared`, 21 `exactId.s2CorpusShared` and 22 `exactId.s2PaperShared`: kind FLAG, allowed statuses `NOT_APPLICABLE`, `MISSING_LEFT`, `MISSING_RIGHT`, `MISSING_BOTH`, `PRESENT`, `NOT_APPLICABLE` under an `exact-identifier-v1` binding (PC-48). WORK catalog 32 → 37; MENTION unchanged at 29. **Changed IDs (entry numbers only; no name, kind, status set or definition changed):** WORK entries 14–32 of D5 become 16–19 and 23–37 (`exactId.conflictsLeft` 14 → 16, `conflictsRight` 15 → 17, `doiDisjoint` 16 → 18, `doiShared` 17 → 19, `record.completenessLeft` 18 → 23, `completenessRight` 19 → 24, `source.classLeft` 20 → 25, `classRight` 21 → 26, `title.foldedEqual` 22 → 27, `title.tokenCountLeft` 23 → 28, `tokenCountRight` 24 → 29, `tokenInter` 25 → 30, `tokenUnion` 26 → 31, `tokensEqual` 27 → 32, `venue.equal` 28 → 33, `venue.nameEqual` 29 → 34, `nameTokenInter` 30 → 35, `nameTokenUnion` 31 → 36, `year.distance` 32 → 37); the table carries a "D5 #" column. §4.1 gains four invariants, §6 states that `CV(x)` is unchanged (PC-50), §7 carries the four sets and their validation, §8 gains item 8 (the tier roles of `exact-identifier-v2.md` §5 and the OQ-EI-1 decision), §5, §9.4, §10, §11 items 1a, 5, 6 and 8, §12, §13 and §14 (R-CF3-5 to R-CF3-7) follow. **Acceptance versus adoption** and **acceptance order** (EI first) are stated in new header rows; `exact-identifier-v2.md` D6 is pinned in "Written against". **PC-11** is inherited and not decided; §0 states where its text is. **New vectors** IX1–IX17 (§9.7). **No D5 vector changed:** every row of T1–T16, Q1–Q6, C1–C7, M1–M7 and RE1–RE7, and the snapshot tables of §9.1 and §9.1a, are byte-identical to D5. The prose changes in §9 are the count paragraph, a new paragraph stating that every D5 vector is under an `exact-identifier-v1` binding, one new §9.4 bullet, and the closing sentence of §9.5, which now names that binding. Vector count: 60 (T 16, Q 6, C 7, M 7, RE 7, IX 17), up from 43. Nothing frozen or accepted changed. |
| D7 | `887`, answering review `886` | **F1 (LOW):** §11 item 2's shared `openalex-slice-v3` description now lists, for `exact-identifier-v2`, the `landing_page_url` and `pdf_url` members of `primary_location` and `best_oa_location` as well as `locations[k]`, as `exact-identifier-v2.md` §8 item 3 (D6), §2.8 and IX10 need. The §9.7 opening sentence says the same. **F2 (LOW):** new WORK vectors IX18 (`x` × `y`, v2: `arxivDisjoint` 0, `arxivShared` 1, the other three identifier entries `MISSING_BOTH`, both DOI entries `MISSING_BOTH`, conflicts 0 and 0) and IX19 (`x` × `y`, v1: the five identifier entries `NOT_APPLICABLE`, `doiDisjoint` 0, `doiShared` 1, conflicts 0 and 0), with a note. The values are those computed in review `886`. §2.8's last bullet cites IX18 and IX19 instead of IX1 and IX2, which have no shared DOI under v1, and states the case exactly (the only DOI of each side under v1 is one shared routed arXiv DOI). **F6 (INFO):** §4 rows 16 to 19 cited §2.7 for `C(x)` and `DX`. They now say that the binding (§2.7) selects the input, with §2.9 (`C(x)`) or §2.8 (`DX`) under `exact-identifier-v2`, as the note under the table already stated. **F7 (LOW):** §12's second bullet now names the successor: while this file is a DRAFT, a DRAFT revision of this file; once it is accepted, a successor feature label of `candidate-features-v3` in its own file, with that label in the pairing. It never means a successor blocking or scoring label. §8 item 8 gains a bullet stating the provenance gap of an `arxiv`-based ACCEPT (no `arxiv` group is cited in `exactGroupIds`, PC-50) as a requirement on the successor scoring label: no ACCEPT on `arxiv` evidence while that group is not cited, and the missing citation is never a ground for REJECT. PC-50 points to it. **Not changed:** F3, F4 and F5 concern `exact-identifier-v2.md`, which stays at D6 (`3c90056e…`, pinned in "Written against"); F8 concerns `match-decision-v3-decided-at.md`; F9 (no human PC-11 decision is recorded) needs no text change, because §0 already says that PC-11 is inherited unconfirmed. **No D6 vector changed:** every row of T1–T16, Q1–Q6, C1–C7, M1–M7, RE1–RE7 and IX1–IX17, and the work and snapshot tables of §9.1, §9.1a and §9.7, are byte-identical to D6. No catalog entry, name, kind, allowed-status set, definition, status rule, invariant or validation rule changed; catalog sizes stay 29 and 37. Vector count: 62 (T 16, Q 6, C 7, M 7, RE 7, IX 19), up from 60. Nothing frozen or accepted changed. |
