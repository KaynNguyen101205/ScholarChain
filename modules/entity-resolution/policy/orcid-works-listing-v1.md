# Policy `orcid-works-listing-v1`

| Item | Value |
|---|---|
| Label | `orcid-works-listing-v1` |
| Owner | `entity-resolution-engineer` (policy). The evaluator is `datasets/scripts/finalize_orcid_works_pilot.py`, owned by `dataset-engineer` (I1-DS item 5). No `modules/core` code: `core` (Scala 3) and `core212` (Scala 2.12) stay byte-unchanged. |
| Status | **APPROVED by the human under D-9** (`docs/agent-runs/phase-04/phase-4i/10-order-4.txt`, human order 4 of 2026-11-05; recorded in `phase-4i/11-human-decision-record.md`, "D-9" and "The D-9 check of OC-1 to OC-8"). Written at I1 under work order 4I-I1-ER (`phase-4i/08-route-decision-and-i1-orders.md`, section I1-ER), repaired under 4I-I1-ER-R1 and 4I-I1-ER-R2. The human approved the policy on this basis (`10`, verbatim): "evaluate normalized DOI equality using the existing approved DOI rules"; "count only work-summary-level external IDs with relationship "self""; "preserve provider-stated provenance"; "report listing outcomes and abstentions per slot"; "treat an unlisted DOI as unresolved"; "make no authorship, identity or independent-corroboration claim from a listing". The choices OC-1 to OC-8 are decided as recorded in §13, with OC-5 adjusted by `11`. Changing any rule, class, qualifier, wording template or this label needs a new label and an `entity-resolution-engineer` consult review before `code-reviewer`. |
| Use | **Measurement only** (§1). It reads at most two stored ORCID public works bodies. |
| DOI normalization | `source-identifier-normalization-v1`, namespace `doi` (§5) |
| Companions | `blocking-key-v1.md`, `candidate-features-v1.md` and `dblp-crossref-field-comparison-v1.md` in this directory. All are unchanged, and nothing here amends them. |

**Measurement only; not identity, not a match.** This policy states, for each cohort slot, whether the ORCID public works summary stored for that slot lists the slot's anchor DOI, and in what relationship. A class describes the content of one public list at one retrieval date. It is not a score, a threshold, a confidence, a match decision, a merge, an authorship statement or evidence of identity.

## 0. How to read this document

- **Who reads it.** `dataset-engineer` implements the evaluator from this text alone. `code-reviewer` checks the evaluator and its tests against it at I2. Every rule is written so that two independent readers reach the same class from the same stored body.
- **Authority**, later records winning where they differ:
  1. `docs/agent-runs/phase-04/next-slice-4i/03-plan.md` §3 to §7 (selection, fields, limits, coverage reporting C1 to C7, the "never claim" list, separation);
  2. `next-slice-4i/07-addendum-4-consolidated.md` §E-C (outcome model C.1 to C.3, Git rule C.4), as amended by `next-slice-4i/08-addendum-5.md` F-1 to F-3;
  3. `next-slice-4i/09-review-approve-and-final-package.md` (carried-forward items 1 to 5; D-9);
  4. `docs/agent-runs/phase-04/phase-4i/01-scoped-decisions.md` (D-1 to D-4);
  5. `phase-4i/03-documentation-evidence.md` (the proposed D-9 wording) and `phase-4i/06-documentation-evidence-2.md` (Q5 schema fields and interpretations (a) to (e); Q7);
  6. the human order `phase-4i/07-order-3.txt` and the I1-ER section of `phase-4i/08-route-decision-and-i1-orders.md`.

  DOI normalization comes from `docs/agent-runs/phase-04/phase-4d/08-frozen-design.md` and the fixed-point ruling `phase-4d/16-ruling-key-fixed-point.md`. §12 maps each rule to its source.
- **Evidence labels.** Nothing in this policy is OBSERVED: no cohort body has been retrieved. A shape taken from official ORCID documentation is **DOCUMENTED-SHAPE**. A rule for a shape no official source shows is **DEFENSIVE**. The non-cohort diagnostic of 2026-11-05 (`07-order-3.txt`) is not an input, not an observation and not a source for any rule here.
- **Refuse.** "Refuses" means the evaluator produces no listing class for any slot and reports the refusal rule (§3). There is never a partial result.
- **No hidden parameters.** There are no thresholds, weights or tunable values. The constants are the four relationship strings of §4.3, the type string `doi`, and the class and qualifier names.
- **Text conventions.** String equality is equality of Unicode code point sequences, with no case change, trimming or normalization, except where §5 applies the DOI normalization.
- **Not defined here.** Transport, outcomes, the parser's valid-works and error-envelope tests, `FORBIDDEN_KEY`, storage and the batch record belong to `dataset-engineer` (I1-DS items 4 and 5). This policy consumes their results.

## 1. Scope and separation

- **Measurement only.** J02, J03, J04, J05 and J06 never run on, consume or are changed by this policy or its output. Phase 5 does not read the output, and no researcher ID is minted from it. Any Phase 5 use needs a new ER policy and an `entity-resolution-engineer` consult (C-ER P1 to P5).
- **No calibration.** With N = 2, nothing here calibrates, tunes or justifies a threshold, a feature or a match rule.
- **No feature names reused.** The class and qualifier names are not features, and none may be added to `candidate-features-v1` under this label.
- **The 4H measurement is unchanged.** `dblp-crossref-field-comparison-v1` and its classes are untouched, and the 4H output is not an input (S5).
- **Provider-asserted only.** A listing is what the provider's public list said at retrieval. Finding a record under an iD that came from DBLP or Crossref is circular as evidence about the DBLP or Crossref author (`next-slice-4i/02` §3).

## 2. Inputs

| Input | Read | Never read or recorded |
|---|---|---|
| This file | its SHA-256, which the I1-DS policy JSON pins | — |
| The cohort recomputation (`select_orcid_works_cohort.py`, I1-DS item 3) | the cohort digest; per slot, the slot label (`A` or `B`), the anchor DOI, and the requested iD **in memory only** | the requested iD and any iD hash are never written by the evaluator |
| The batch record and `requests.jsonl` (ignored cache) | per slot, the §E-C outcome: `OK_RECORDED`, a C.2 stop outcome or a C.3 skipped reason | exact times are carried to the outside-Git record only |
| Each `OK_RECORDED` body (ignored cache) | only the paths of §4.1 | everything else, including every name, title, URL, put-code, date and contributor |

**The cohort** is the ratified one: digest `bf0020a7f9bb776156c81e81b94f19538f2ca465e036fb8afe10eb8f9410ddfe`, N = 2, slot A then the DBLP-only slot B (`next-slice-4i/09` D-3; `phase-4i/01` D-2, D-3). **The anchor DOI** of a slot is the one DOI of the slot's selected DBLP work, as the recomputation derives it under `next-slice-4i/03` §3 (rule 3 admits only works with exactly one DOI).

**Bodies are stored only when `OK_RECORDED`** (§E-C C.1). Such a body has already passed the I1-DS parser: a valid works response (the `path` echo equals `/{iD}/works`; `group` absent or a list), not an error envelope, the iD echo equal to the requested iD, and no forbidden key (so every item is `public`). This policy does not repeat those checks.

## 3. Refusals

| Rule | Refuses when | Source |
|---|---|---|
| R-1 | The SHA-256 of this file differs from the value pinned in the I1-DS policy JSON, or the evaluator names a label other than `orcid-works-listing-v1` | label versioning |
| R-2 | The recomputed cohort digest differs from the ratified digest (§2) | `phase-4i/01` D-2/D-3 condition; `next-slice-4i/03` §3 rule 6 |
| R-3 | A slot's anchor DOI `a` is not a fixed point of the normalization: `normalize(doi, a)` is undefined or differs from `a` (§5). It is never silently normalized | `phase-4d/16` |
| R-4 | A slot has no outcome or more than one outcome, a slot is `OK_RECORDED` without its stored body, or the body's SHA-256 differs from its outside-Git pin (the pin's location is `dataset-engineer`'s batch format) | `next-slice-4i/07` E-1, §E-C C.1 |
| R-5 | In an `OK_RECORDED` body, a listing path of §4.1 has a JSON type other than the one stated there (DEFENSIVE) | fail closed (OC-6) |

A refusal is reported by rule number only, outside Git, with no body content.

## 4. Reading a stored works body

### 4.1 Paths read (DOCUMENTED-SHAPE unless marked)

Key names are from the official JSON read sample `record-full-3.0.json` and the v3.0 XSDs (`phase-4i/06` Q5, fetch log 2 entries 1 to 6 and 10). In the standalone `/works` body the same `works` object is the top level (I1-DS item 5 (i)).

| Path | Required type when present | Use |
|---|---|---|
| `group` | absent or a list | absent or an empty list is a **valid empty works list** (§6, qualifier `EMPTY_WORKS_LIST`). `group: null` is not a valid works response: the I1-DS parser classes it `ERROR_ENVELOPE` (fail-closed, `phase-4i/08` I1-DS item 5 (i)), so such a body is never stored and never reaches this policy |
| `group[g]` | object | — |
| `group[g].external-ids` | absent, `null` or object | **group level: informational only** (§4.4) |
| `group[g].external-ids.external-id` | absent, `null` or a list of objects | as above |
| `group[g].work-summary` | absent, `null` or a list | absent or empty means no item in this group |
| `group[g].work-summary[s]` | object | one **work item** |
| `group[g].work-summary[s].external-ids` | absent, `null` or object | **work-summary level: the only level that decides a class** |
| `group[g].work-summary[s].external-ids.external-id` | absent, `null` or a list of objects | as above |
| `…external-id[e].external-id-type` | string | §4.2 |
| `…external-id[e].external-id-value` | string | §5 |
| `…external-id[e].external-id-relationship` | absent, `null` or string | §4.3 |
| `…external-id[e].external-id-normalized` | absent, `null` or object | **presence only** (§5.3) |
| `group[g].work-summary[s].source` | absent, `null` or object | §7 |
| `source.source-client-id`, `source.source-orcid`, `source.assertion-origin-client-id`, `source.assertion-origin-orcid` | absent, `null` or object | §7; the unused branch of each choice is `null` in the official sample |
| `source.source-orcid.path`, `source.assertion-origin-orcid.path` | string | §7, compared in memory, never recorded. In the official sample these objects hold `uri`, `path` and `host`, and `path` holds the bare iD |
| `source.source-client-id.path`, `source.assertion-origin-client-id.path` | string | §7.3: recorded verbatim in the outside-Git listing record only (OC-5 as adjusted by `11`). In the official sample these objects hold `uri`, `path` and `host` |

A type other than the one stated is R-5, except under `source`, where it gives `UNKNOWN` (§7.3). Both are DEFENSIVE.

**Never read:** `source-name`, `assertion-origin-name`, `title`, `journal-title`, `url`, `external-id-url`, `put-code`, `path` of a work item, `display-index`, every date, `type`, `publication-date`, the `uri` and `host` members of any source object, and the value inside `external-id-normalized` (`phase-4i/06` Q5 (e); `next-slice-4i/03` §4).

### 4.2 DOI-typed external IDs

An external ID is **DOI-typed** when `external-id-type` equals `doi` exactly (OC-3). The `external-id-type` vocabulary itself is OPEN (`phase-4i/06` Q5). An external ID of any other type is not DOI-typed, even if its value normalizes as a DOI (qualifier `ANCHOR_UNDER_OTHER_TYPE`, §6.2).

### 4.3 Relationship classes

`external-id-relationship` is an unrestricted string in the 3.0 XSD. The documented values are `self`, `part-of`, `version-of` and `funded-by` (`phase-4i/03` Q5; `phase-4i/06` Q5).

| Relationship value | Relationship class | The work's own DOI? |
|---|---|---|
| `self` exactly | `OWN` | **yes**, and only this |
| `part-of`, `version-of` or `funded-by` exactly | `RELATED` | never |
| absent or `null` | `UNSPECIFIED` | never |
| any other string, including a case variant of a documented value (DEFENSIVE) | `UNDOCUMENTED` | never (OC-3) |

### 4.4 Levels

- **Work-summary level** (`group[g].work-summary[s].external-ids`) is the only level that decides the listing class (`phase-4i/06` Q5 (a); `07-order-3.txt`). In the official sample a group-level ID and a work-summary-level ID can differ in relationship, so a group-level ID never stands for a work item.
- **Group level** (`group[g].external-ids`) is informational only. It sets the qualifier `ANCHOR_AT_GROUP_LEVEL` and nothing else.

## 5. DOI equality

### 5.1 The rule

An external ID **carries the anchor** `a` when it is DOI-typed and `normalize(doi, external-id-value) == a`, where `normalize` is `SourceIdentifierNormalization.normalize(IdentifierNamespace.Doi, ·)` of `modules/core`, version `source-identifier-normalization-v1`. That is the DOI rule of the exact-identifier index (`phase-4d/08`, with `phase-4d/16`). `a` is itself a fixed point (R-3). An undefined result never equals anything and is counted as `NOT_NORMALIZED` in the slot's diagnostics (§9).

### 5.2 What the normalization does (summary; the Scala source is the reference)

`TextNormalization.lexicalDoi` and `SourceIdentifierNormalization.normalize`:
1. reject an unpaired surrogate;
2. apply NFC, then trim the whitespace set of `TextNormalization.isWhitespace` at both ends;
3. the value must be a token: non-empty, at most 512 UTF-16 code units, well formed, no whitespace or control character;
4. remove at most one wrapper from `https://doi.org/`, `http://doi.org/`, `https://dx.doi.org/`, `http://dx.doi.org/` and `doi:`, matched without regard to **ASCII** letter case only;
5. apply `toLowerCase(Locale.ROOT)`, then NFC; an empty result is undefined;
6. the result must start with `10.`, have at least one character between that prefix and the next `/`, and at least one character after that `/`;
7. the result must still be a token (at most 512 UTF-16 code units).

There is no percent decoding, no removal of trailing punctuation, query or fragment, and no recursive unwrapping. A non-Scala evaluator must agree with the Scala reference on every vector of §5.4 (OC-8).

### 5.3 `external-id-normalized`

`external-id-normalized` is transient and server-generated ("populated by ORCID, not the source", `phase-4i/06` Q5). For each external ID that carries the anchor, the evaluator records only whether `external-id-normalized` is a non-null object (`NORMALIZED_PRESENT` or `NORMALIZED_ABSENT`). **It is never used for equality, never compared with the project normalization, and its value is never read.**

### 5.4 Normative vectors (synthetic; derived by reading the reference source, not executed)

| Input `external-id-value` | `normalize(doi, ·)` |
|---|---|
| `10.5555/example.1` | `10.5555/example.1` |
| `10.5555/Example.1` | `10.5555/example.1` |
| `https://doi.org/10.5555/example.1` | `10.5555/example.1` |
| `HTTPS://DOI.ORG/10.5555/EXAMPLE.1` | `10.5555/example.1` |
| `http://dx.doi.org/10.5555/example.1` | `10.5555/example.1` |
| `doi:10.5555/example.1` | `10.5555/example.1` |
| `10.5555/example.1` with one leading and one trailing U+0020 | `10.5555/example.1` |
| `10.5555/cafe` followed by U+0301 | `10.5555/caf` followed by U+00E9 |
| `10.5555/example.1.` | `10.5555/example.1.` (not equal to `10.5555/example.1`) |
| `10.5555%2Fexample.1` | undefined (no `/`) |
| `https://doi.org/doi:10.5555/example.1` | undefined (one wrapper only) |
| `https://www.doi.org/10.5555/example.1` | undefined (not a listed wrapper) |
| `10.5555/ex ample.1` | undefined (internal whitespace) |
| `10.5555/` | undefined (nothing after `/`) |
| `work:doi` | undefined (not DOI-shaped; this shape appears with relationship `self` in the official JSON sample) |

## 6. Per-slot listing class

### 6.1 Classes, first match wins

| # | Class | Holds when | Status |
|---|---|---|---|
| 1 | `NOT_RETRIEVED(<outcome>)` | the slot's outcome is not `OK_RECORDED`. `<outcome>` is the exact §E-C C.2 stop outcome (for example `HTTP_STATUS_STOP`, `ERROR_ENVELOPE`, `ID_MISMATCH`) or C.3 skipped reason (for example `AFTER_STOP`, `CUMULATIVE_CAP_PRECHECK`) | abstention |
| 2 | `LISTED_AS_OWN_DOI` | some work item has a work-summary-level external ID that carries the anchor with relationship class `OWN` | provider-asserted listing |
| 3 | `LISTED_ONLY_AS_RELATED_DOI` | not 2, and some work item has a work-summary-level external ID that carries the anchor with relationship class `RELATED` | provider-asserted listing of a related DOI; **not** the work's own DOI |
| 4 | `RETRIEVED_DOI_NOT_LISTED` | the outcome is `OK_RECORDED` and neither 2 nor 3 holds, including a valid empty works list | **UNRESOLVED, never CONFLICT** |

- There is no `CONFLICT` class, and no class is ever read as one. A slot in class 3 or 4 states nothing about authorship, and absence from the list never indicates non-authorship.
- "Not listed" in class 4 means not listed as any work item's own DOI and not listed as a documented related DOI. Anchor appearances that did not count stay visible through the qualifiers of §6.2 (OC-2).
- A 401 or 403 is `NOT_RETRIEVED(HTTP_STATUS_STOP)`, reported as an authentication refusal (`phase-4i/08` I1-DS item 4). This policy draws no conclusion from it.

### 6.2 Qualifiers (informational; never change the class)

Each slot whose class is 2, 3 or 4 carries the set of qualifiers that hold. Each name is a fact about the stored body.

| Qualifier | Holds when |
|---|---|
| `EMPTY_WORKS_LIST` | `group` is absent or an empty list, or no group has a work item |
| `ALSO_LISTED_AS_RELATED` | class 2, and some work-summary-level external ID also carries the anchor with class `RELATED` |
| `ANCHOR_RELATIONSHIP_UNSPECIFIED` | some work-summary-level external ID carries the anchor with class `UNSPECIFIED` |
| `ANCHOR_RELATIONSHIP_UNDOCUMENTED` | some work-summary-level external ID carries the anchor with class `UNDOCUMENTED` (DEFENSIVE) |
| `ANCHOR_AT_GROUP_LEVEL` | some group-level DOI-typed external ID normalizes to the anchor, in any relationship |
| `ANCHOR_UNDER_OTHER_TYPE` | some external ID at either level that is not DOI-typed has a value whose `normalize(doi, ·)` equals the anchor (DEFENSIVE) |

### 6.3 Listing items

The **listing items** of a slot are the work items that decided its class: for class 2, every work item with an `OWN` anchor carrier; for class 3, every work item with a `RELATED` anchor carrier. Classes 1 and 4 have no listing items. Several listing items in one or more groups are all kept and counted. They are never merged, ranked or resolved.

## 7. Source classes of a listing item (no names)

### 7.1 Source class

From the work item's `source` object (§4.1). Only the presence of each member, the `path` of an ORCID member (compared in memory) and the `path` of a client member (recorded, §7.3) are read.

| `source-client-id` | `source-orcid` | Source class | Kind in `11`'s wording |
|---|---|---|---|
| object | absent or `null` | `CLIENT_SOURCED`, with client identification `UNKNOWN_CLIENT` | client |
| absent or `null` | object whose `path` equals the requested iD | `RECORD_HOLDER_SOURCED` | record holder's own iD |
| absent or `null` | object whose `path` has the bare iD shape (four hyphen-separated groups of four characters, all digits except that the final character may be `X`) and differs from the requested iD | `OTHER_ORCID_SOURCED` | other ORCID iD |
| absent or `null` | absent or `null` | `ABSENT` | absent |
| any other combination, including both present, a `path` that is not a string, or a `path` without the bare iD shape (DEFENSIVE) | — | `UNKNOWN` | none; an anomaly, not a provider statement |

`source` absent or `null` gives `ABSENT`; `source` present but not an object gives `UNKNOWN` (DEFENSIVE). The comparison is code point equality with the requested iD in its normalized form (uppercase `X`, hyphens kept), in memory only.

### 7.2 Assertion-origin class

The same table applied to `assertion-origin-client-id` and `assertion-origin-orcid`. When **both** are absent or `null`, the documentation says "If missing, source is the same as assertion origin" (`phase-4i/06` Q5). The assertion-origin class is then the source class, marked `IMPLIED` (OC-4). An `IMPLIED` assertion origin has no `assertion-origin-client-id` path value of its own, so none is recorded for it.

### 7.3 Rules

- **Provider-stated provenance (OC-5 as adjusted by `11`, verbatim):** "Provider-stated provenance is preserved in the outside-Git listing record: for each listing item, the source kind and assertion-origin kind (client, record holder's own iD, other ORCID iD, or absent), and, where the provider states a client, the `source-client-id` and `assertion-origin-client-id` path values verbatim. Client IDs identify applications, not people. No `source-name`, `assertion-origin-name` or any ORCID-iD-valued provenance field is recorded; an ORCID-iD-valued source is recorded as its kind only. None of these values enters Git."
  - The kinds are the source and assertion-origin classes of §7.1 and §7.2, with the mapping in the §7.1 table.
  - A client path value is recorded only when the client member is an object and its `path` is a string. Otherwise the value is recorded as not available (DEFENSIVE), and the class is unchanged.
  - **An iD-shaped client path value is withheld** (`11`, OC-5: "No … ORCID-iD-valued provenance field is recorded"; orchestrator ruling R-ER-OC5, applying `11` literally). For withholding only, a `source-client-id` or `assertion-origin-client-id` path value is iD-shaped when the **whole** value matches, in ASCII only: four groups of four characters separated by U+002D, every character an ASCII digit, except that the final character may instead be ASCII `X` or `x` (ruling R-ER-OC5a: the rule protects retention, so it fails toward withholding). The §7.1 shape rule used for classification is unchanged. Such a value is not recorded and is never written anywhere. The listing record holds only the marker `CLIENT_ID_WITHHELD_ID_SHAPED` in its place. The kind stays `CLIENT_SOURCED` (or the corresponding assertion-origin client kind), the client identification stays `UNKNOWN_CLIENT`, and nothing else changes.
  - A recorded client path value is never interpreted, never mapped to an organization, never used for any class, and never written into the §8 report sentences.
- **`UNKNOWN_CLIENT` is the only client identification under this label.** No documentation read in I0 maps a client to an organization. Q7 leaves OPEN that ORCID records Crossref as a work's `source-client-id` (`phase-4i/06` Q7). `source-name` is never read, so no client is named or identified.
- **Any "Crossref-derived", "auto-update" or "independent of the Crossref deposit" reading is a later interpretation only**, needing a new label. Q7 documents that Crossref auto-update writes to a record with the holder's permission, so a listing that came that way would not be independent of the Crossref deposit. This policy cannot tell whether that happened.
- `RECORD_HOLDER_SOURCED` means the record holder's own iD is the stated source. It is still a provider-asserted, self-asserted listing, not verification.
- Malformed members under `source` give `UNKNOWN`, never a refusal (DEFENSIVE). `UNKNOWN` is not one of `11`'s provider-stated kinds: it records that the provider's statement could not be read.

## 8. Report wording

### 8.1 The proposed D-9 text (`phase-4i/03`, verbatim)

> ORCID public works listing (measurement-only, label `orcid-works-listing-v1`): For the selected ORCID iD, the ORCID Registry public works summary retrieved on <date> [did | did not] contain a work whose DOI external identifier equals the selected DOI under the policy's exact DOI normalization. Where listed, the listing item's source is reported only as the provider-stated source class (from ORCID's source and assertion-origin fields), without names. This describes the content of that iD's public works list at retrieval time only; it does not state that the iD holder authored the work, that any DBLP or Crossref author is the iD holder, or that the link was verified or authenticated. Absence from the list does not indicate non-authorship (RETRIEVED_DOI_NOT_LISTED is UNRESOLVED, never CONFLICT). Data source: ORCID Registry public data, used under the ORCID Terms of Use; ORCID does not endorse and is not affiliated with this project.

### 8.2 Per-class sentences (OC-1, decided)

The 8.1 text predates the relationship rule, and its "did" would be true for a `part-of` DOI. The decided wording (OC-1) replaces 8.1's first sentence ("For the selected ORCID iD, … normalization.") by the per-class sentence for each slot and keeps 8.1's sentences 2 to 5. `<slot>` is `A` or `B`. No iD, iD hash or name appears.

**Layout of the filled report (exact; one report per evaluation):**
1. the 8.1 prefix ``ORCID public works listing (measurement-only, label `orcid-works-listing-v1`):``, written **once**, as the report's lead-in;
2. then, for each slot in the order A, B, that slot's per-class first sentence from the table below, followed by its qualifier names, if any;
3. then 8.1's sentences 2 to 5 ("Where listed, …" to the end), written **once**, with 8.1's closing clause "Data source: ORCID Registry public data, used under the ORCID Terms of Use; ORCID does not endorse and is not affiliated with this project." as final (D-5a accepted, `11`).

The prefix is never repeated before a slot's sentence, and 8.1's first sentence never appears. A refused evaluation (§3) has no filled report.

| Class | First sentence |
|---|---|
| `LISTED_AS_OWN_DOI` | For cohort slot <slot>, the ORCID Registry public works summary retrieved on <date> contained a work whose own DOI (a work-summary-level DOI external identifier with relationship `self`) equals the selected DOI under the policy's exact DOI normalization. |
| `LISTED_ONLY_AS_RELATED_DOI` | For cohort slot <slot>, the ORCID Registry public works summary retrieved on <date> did not contain a work whose own DOI equals the selected DOI; the selected DOI appeared only as a related identifier (`part-of`, `version-of` or `funded-by`) of a listed work, which is not that work's own DOI. |
| `RETRIEVED_DOI_NOT_LISTED` | For cohort slot <slot>, the ORCID Registry public works summary retrieved on <date> did not contain a work whose own DOI or documented related DOI equals the selected DOI under the policy's exact DOI normalization. This is UNRESOLVED, never CONFLICT. |
| `NOT_RETRIEVED(<outcome>)` | For cohort slot <slot>, no ORCID public works summary was retrieved (<outcome>), so nothing is stated about its works list. |

Qualifiers are appended as their names, never as prose that adds a claim.

## 9. Output and where it goes

### 9.1 Content (outside Git)

One listing record per evaluation, written by the evaluator into the outside-Git record that §E-C C.4 assigns to per-request and per-record results (the human-held record or the ignored cache's batch area):
- the label, this file's SHA-256, the normalization version `source-identifier-normalization-v1`, the cohort digest and the batch-record hash;
- per slot: the slot label, the outcome, the class, the qualifier set, the number of listing items, and for each listing item its source class, client identification, assertion-origin class (with `IMPLIED` where it applies), the `source-client-id` and `assertion-origin-client-id` path values verbatim where the provider states a client, except that an iD-shaped value is withheld and replaced by the marker `CLIENT_ID_WITHHELD_ID_SHAPED` (§7.3; `11`, OC-5; ruling R-ER-OC5), and `NORMALIZED_PRESENT` or `NORMALIZED_ABSENT` for each anchor carrier;
- per slot diagnostics: counts of DOI-typed external IDs at work-summary level by relationship class, and of those that are `NOT_NORMALIZED`;
- the filled §8 report, laid out as in §8.2;
- or a refusal rule (§3) and nothing else.

**Never in the listing record:** a raw iD or iD hash, any name (including `source-name` and `assertion-origin-name`), any ORCID-iD-valued provenance value (an ORCID-iD-valued source is recorded as its kind only), title, URL, put-code, the value of `external-id-normalized`, any DOI other than the anchor, or body text.

**Never in Git:** the client path values, together with every other listing-record value (§9.2; `11`, OC-5).

### 9.2 Git

- **Default:** the listing record and every per-slot class, qualifier and figure stay **outside Git** (§E-C C.4). In Git, only the C.4 default items 1 to 5 (the cohort digest, the order and policy hashes, dates and the batch-record hash), plus this tracked file's label and SHA-256, which disclose no result.
- **Only if D-8 names it, under D-5b:** a class or figure of §9.1 is a C.4 (c) item, and the G2 closure status is a C.4 (a) item. D-8 is decided: only the G2 closure status, item (a), may enter Git (`11`), so no class, qualifier, client path value or figure of §9.1 enters Git.
- **Retention:** the listing record is a human-held per-iD result, covered by D-5c (`next-slice-4i/08` F-2), and is deleted with the cache under D-5c's trigger.
- This file holds no observed value, count or cohort result.

## 10. Coverage figures this policy defines (outside Git; `next-slice-4i/03` §7)

- **C5:** `LISTED_AS_OWN_DOI`, reported **per slot** as k of r, where r is the number of `OK_RECORDED` slots. Never pooled, never a percentage (n ≤ 2), never a match rate.
- **C6:** the listing items of each slot, counted by source class, client identification and assertion-origin class (§7).
- **C7:** every `NOT_RETRIEVED(<outcome>)` and every `RETRIEVED_DOI_NOT_LISTED`, always listed with their qualifiers.
- **C4** (definition per OC-7, decided): of the r records, the number with at least one work item; the work-item total; the work items with at least one work-summary-level DOI-typed `OWN` external ID whose value normalizes; and separately those with only `RELATED` ones.

C1 to C3 are `dataset-engineer`'s outcome accounting and are not redefined here.

## 11. Never claim; vocabulary

This policy, its output and any report that cites it never state or imply, except to deny it:
- identity, "same author", "same person", "matched", "verified", "authenticated" or "confirmed";
- that the iD holder authored the work, or that any DBLP or Crossref author is the iD holder;
- that absence from the list means non-authorship;
- a match rate, linkage yield or link count;
- ORCID coverage of DBLP, the corpus or any population;
- representativeness;
- any independent-corroboration claim from a listing (D-9 point 6, `10`, `11`): that a listing independently corroborates authorship, identity, a DBLP or Crossref assertion, or anything else; this includes, but is not limited to, a claim that a listing is independent of the Crossref deposit;
- that ORCID, Crossref or DBLP verified anything;
- that the anonymous route is officially supported (it is unconfirmed, `07-order-3.txt`);
- any change to the 4H measurement or its classes.

The wording is "provider-asserted listing", "listed as own DOI", "listed only as related DOI" and "UNRESOLVED".

## 12. Source map

| Rule | Section | Source |
|---|---|---|
| Measurement only; separation P1 to P5; S5 | §1 | `next-slice-4i/03` §7; `next-slice-4i/02` §4 |
| Cohort, digest, slots A then B | §2, R-2 | `next-slice-4i/09` D-2, D-3; `phase-4i/01`; `07-order-3.txt` |
| Anchor DOI, exactly one per work | §2 | `next-slice-4i/03` §3 rules 3 and 5 |
| Outcomes, OK_RECORDED only stored | §2, §6.1 | `next-slice-4i/07` §E-C C.1 to C.3; `08` F-1 |
| Valid works and error envelope (consumed, not defined) | §2 | `phase-4i/08` I1-DS item 5 (i); `phase-4i/06` Q5 (c) |
| Body pins | R-4 | `next-slice-4i/07` E-1 |
| JSON key names | §4.1 | `phase-4i/06` Q5; official sample `record-full-3.0.json` (fetch log 2 entry 10) |
| Work-summary level decides; group level informational | §4.4 | `phase-4i/06` Q5 (a); `07-order-3.txt`; `phase-4i/08` I1-ER |
| `self` only is own; `part-of`, `version-of`, `funded-by` never; absent is UNSPECIFIED | §4.3 | `phase-4i/08` I1-ER; `phase-4i/03` Q5 |
| DOI normalization, fixed point | §5 | `phase-4d/08` §1, §2; `phase-4d/16`; `SourceIdentifierNormalization`, `TextNormalization.lexicalDoi` |
| `external-id-normalized` presence only | §5.3 | `phase-4i/06` Q5 (b); `phase-4i/08` I1-ER |
| The four classes; UNRESOLVED, never CONFLICT | §6.1 | `phase-4i/08` I1-ER; `next-slice-4i/03` §7 C7 |
| 401 or 403 as authentication refusal | §6.1 | `07-order-3.txt`; `phase-4i/08` I1-DS item 4 |
| Name-free source classes; `UNKNOWN_CLIENT` | §7 | `phase-4i/08` I1-ER; `phase-4i/06` Q5 (e), Q7 |
| Approval; D-9 points 1 to 6; OC-1 to OC-8 decided; OC-5 provenance wording; final closing clause; independent-corroboration never claimed | header, §7.3, §8.2, §9.1, §11, §13 | `phase-4i/10-order-4.txt`; `phase-4i/11-human-decision-record.md` |
| Report wording | §8 | `phase-4i/03` proposed D-9 wording |
| Outputs outside Git; D-8; D-5c | §9 | `next-slice-4i/07` §E-C C.4; `08` F-2, F-3; `next-slice-4i/09` |
| C4 to C7 | §10 | `next-slice-4i/03` §7 |
| Never claim | §11 | `next-slice-4i/03` §7 |

## 13. Choices decided under D-9

Each choice was a reading the records left open. The human's D-9 approval (`10`) and the orchestrator's D-9 check (`11`, "The D-9 check of OC-1 to OC-8") decide them as marked **Decided** below. The option texts are kept as written at I1, for the record. Where a decision differs from the I1 recommendation (OC-5), the sections named in the decision implement the decision.

- **OC-1. Report wording (§8).** (a) Keep `phase-4i/03`'s text verbatim; (b) use the per-class first sentences of §8.2 with 8.1's other sentences. Also, the closing clause "used under the ORCID Terms of Use" asserts a terms reading that D-5a has not settled (the ToS §2 grant scope for anonymous direct reads, `phase-4i/03` D-5a). **Recommendation: (b)**, because 8.1's "did" would also be true for a `part-of` DOI. Keep the closing clause only once D-5a accepts that reading; until then use "Data source: ORCID Registry public data; terms reading per D-5a; ORCID does not endorse and is not affiliated with this project." **Decided: (b)** (`11`: compatible). D-5a is accepted, so the closing clause "used under the ORCID Terms of Use" is final (§8.2), and the interim alternative above is not used.
- **OC-2. Where an anchor that appears only with an absent or undocumented relationship goes (§6.1, §6.2).** (a) `RETRIEVED_DOI_NOT_LISTED`, with the qualifier `ANCHOR_RELATIONSHIP_UNSPECIFIED` or `ANCHOR_RELATIONSHIP_UNDOCUMENTED`; (b) `LISTED_ONLY_AS_RELATED_DOI`; (c) a fifth class. **Recommendation: (a).** It keeps the four ordered classes, never claims a relationship ORCID did not state, and keeps the appearance visible. (b) would state a relation that is absent, and (c) widens the ordered class set. **Decided: (a)** (`11`: compatible with D-9 point 2).
- **OC-3. Exact string comparison for `external-id-type` and `external-id-relationship` (§4.2, §4.3).** (a) Exact code points, so `DOI` or `Self` are not counted; (b) ASCII case-insensitive. **Recommendation: (a).** The official sample uses lower case. A variant is not counted toward a listing class but is still visible through `ANCHOR_UNDER_OTHER_TYPE` or `ANCHOR_RELATIONSHIP_UNDOCUMENTED`, which prefers abstaining to over-claiming. **Decided: (a)** (`11`: compatible).
- **OC-4. Assertion origin when both assertion-origin members are absent (§7.2).** (a) Apply the documented "if missing, source is the same as assertion origin", marked `IMPLIED`; (b) report `UNKNOWN`. **Recommendation: (a)**, because it follows the XSD annotation and stays distinguishable through `IMPLIED`. **Decided: (a)** (`11`: compatible with D-9 point 3; the XSD rule is the provider's stated rule).
- **OC-5. Client handling (§7.1, §7.3).** (a) `CLIENT_SOURCED` with the single client identification `UNKNOWN_CLIENT`, and the client ID value never read or recorded; (b) as (a), but the outside-Git listing record also keeps the client ID value, or its SHA-256, for a later interpretation. **Recommendation: (a).** No documentation read maps a client to an organization, client ID values can be iD-shaped, and the cached body already holds the value for any later, newly labelled interpretation within D-5c's retention window. **Decided: adjusted by `11`**, neither (a) nor (b), because (a) conflicted with D-9 point 3 ("preserve provider-stated provenance"). The adjusted rule is `11`'s exact wording, quoted and implemented in §7.3: source and assertion-origin kinds, plus the `source-client-id` and `assertion-origin-client-id` path values verbatim where the provider states a client, in the outside-Git listing record only. No name and no ORCID-iD-valued provenance value is recorded, and none of these values enters Git. `UNKNOWN_CLIENT` stays the only client identification (§7.1, §7.3, §9.1).
- **OC-6. Refusal scope (§3 R-5).** (a) A listing-path type anomaly in either body refuses the whole evaluation; (b) it refuses that slot only, which needs a fifth per-slot outcome. **Recommendation: (a).** A stored body has already passed the parser, so an anomaly here means a parser or policy gap, and N = 2 leaves little to save. The refusal is DEFENSIVE and is reported, never turned into a class. **Decided: (a)** (`11`: compatible).
- **OC-7. C4's "items with at least 1 DOI" (§10).** (a) Count work items with a work-summary-level DOI-typed `OWN` ID whose value normalizes, with `RELATED`-only items counted separately; (b) count any DOI-typed ID in any relationship. **Recommendation: (a)**, so that C4 and C5 use the same notion of a work's own DOI. **Decided: (a)** (`11`: compatible with D-9 point 2).
- **OC-8. Normalization in the Python evaluator (§5).** The reference is Scala in `modules/core`, and the evaluator is Python under `datasets/`. (a) `dataset-engineer` reimplements §5.2 and tests every §5.4 vector, and `code-reviewer` checks the reimplementation against the Scala source at I2, with no Scala change; (b) a Scala evaluator, which needs a separate order that touches the Scala boundary and names its build variant. **Recommendation: (a)**, labelled as a reimplementation. Two known hazards for the reimplementation: the 512 limit counts UTF-16 code units, not code points, and wrapper matching folds ASCII letters only. **Decided: (a)** (`11`: compatible with D-9 point 1; all 15 vectors pass, and the reimplementation was checked against the Scala source at I2).
