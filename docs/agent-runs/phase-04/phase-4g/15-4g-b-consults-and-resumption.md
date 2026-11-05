# 4G-B: consult results (summary) and the resumption after an API interruption (orchestrator)

## Resumption order (human, received after the interruption, verbatim)

> Continue 4G-B from the API interruption. First inspect the existing consult outputs and any partially written design file 15. Reuse the completed work; do not repeat completed consults.
>
> Finish consolidation, design review and in-scope repairs through code-reviewer APPROVE under my existing 4G-B authorization. Report any incomplete work accurately.
>
> Stop before 4G-C. Keep all existing scope restrictions.

**Inspection at resumption (observed):**
- **No file `15` existed.** The interruption came before any design file was written.
- **All four consults (`14`) had completed** and returned their hand-backs before the interruption. They are reused here, and **none is repeated**.
- The sample hashes (part-01 `0835aa50…`, meta `1af57d81…`, provenance `0d931f36…`) and the approved capture hashes (`28b848f1…`, `6feee7b0…`) are unchanged.
- HEAD is `f529c2b`, with 0 staged.

**Disclosed by the consults:**
- C-DS2, C-D2 and C-H2 ran read-only analysis scripts from the session scratchpad, outside the repository.
- C-T2 started a recursive grep that walked the ignored `target/` trees. It read nothing under `datasets/` and was killed.
- No consult read `datasets/cache/**`, wrote to the repository, or used the network.

## C-DS2: dataset-engineer (facts; all OBSERVED on the 28 records)

**Note:** the cohort files are repository files **not yet committed** (`??`). In the plan, "tracked" meant inside the repository, as opposed to the cache. The hashes match.

`Ln` is line n of `datasets/samples/crossref-doi-cohort/crossref-doi-cohort-2026-11-04-b1.part-01.jsonl`.

**Authors without `given` (6):**
- L22 (`10.1109/igarss.2007.4422913`), positions 0-4: "Rongfu Tang", "Dongyun Yi", "Jubo Zhu", "Qiang Luo", "Jing Yao". Sequence first, then additional.
- L26 (`10.3233/ssw200006-mono`), position 0: "Vougiouklis Pavlos", sequence `additional`, the only author.
- `family` holds a whole name, given-first on L22 and family-first on L26.

**Authorless works (12):**
- reference-book: L1, L2, L7;
- book: L10, L11, L13, L14, L20;
- book-chapter: L3, L4, L5, L12.

**Multi-member arrays:**
- `title`: none (every record has 1 member).
- `container-title` with 2 members: L16-L19 (series "Studies in Applied Philosophy, Epistemology and Rational Ethics", then the book), and L26 (the series "Studies on the Semantic Web", then a title equal to L26's own title).
- `container-title` absent: 6 (L1, L2, L7, L10, L11, L13).

**Dates:**
- L21 has `issued [[null]]` and no print or online date; `created` is 2003-06-25.
- issued 2014 against published-online 2016-02-05: L3-L6.
- issued equals print on 26 of 26 where print is present.
- `issued` precision: year only on 25 records, `[[2017,7]]` on L23, `[[2018,2,5]]` on L27, null on L21.

**ISSN:** 9 records, 16 values, 8 distinct. All are hyphenated `NNNN-NNNC` strings with valid checksums, never typed objects.

**ISBN:** 20 records, 38 values, 20 distinct. All are 13-digit unhyphenated strings with valid checksums. Chapters repeat the parent book's ISBNs.

**ORCID:** L27 positions 0 and 2, both `https://orcid.org/…`, checksum-valid. `authenticated-orcid` is `false` on both.

**Affiliation:** present on all 47 authors. The 22 L27 authors have exactly one `{name}`; the other 25 have `[]`. No `id` and no ROR.

**`created`, `deposited`, `indexed`:** each is {date-parts, date-time `…Z`, timestamp in ms}, mutually consistent, with created ≤ deposited ≤ indexed on 28 of 28.

**DOIs:** all lowercase, using only `[0-9a-z./_-]`, and each equals the request. The case behaviour for an uppercase request is **unobserved**.

**Not anticipated by the plan:**
- U1: L26 has an `additional` author at position 0 and no `first`.
- U2: family-only names in inconsistent order.
- U3: L22's title holds the literal `&amp;#x2019;`; L9's title has flattened markup; L24 and L25 container-titles have double spaces.
- U4: the first container-title member is the series on all 5 multi-member records.
- U5: ISBNs are shared between a book and its chapters.
- U6: equal titles across editions (L1 and L7).
- U7: every author carries `role` = `[{vocabulary:"crossref", role:"author"}]`.
- U8: the top-level key order varies.
- U9: 4 non-ASCII names, all NFC.
- U10: authorless chapters.

## C-D2: domain-engineer (both variants; shared source)

**D-C1:**
- New `CrossrefDoi.recordId(raw)`:
  - Left if null, or on an unpaired surrogate;
  - must be a `Text.isToken` (no whitespace, at most 512);
  - `TextNormalization.lexicalDoi` must have no wrapper;
  - `hasDoiShape`;
  - the result is `lexical.normalized`, which must remain a token.
- `StableIds.crossrefWorkId(raw) = recordId(raw).flatMap(workId(SourceType.Crossref, _))`.
- Invariants: SourceRef.recordId = sourceRecordId = recordId; `WorkRecord.doi = Some(recordId)`; a DOI SIA with WORK subject, path `DOI` and the raw value as returned.
- Collisions: byte-equal bundles count DUPLICATE; differing bundles count CONFLICT and none is published.

**D-C2: `CrossrefAuthorName.derive(given, family, name)`, `crossref-author-name-v1`:**

| Case | rawName | Basis |
|---|---|---|
| Given and family present | given + U+0020 + family | GIVEN_FAMILY |
| Family only | family | FAMILY_ONLY |
| Given only | given | GIVEN_ONLY |
| `name` only, with no present person part | name | ORGANIZATION_NAME |
| Nothing present | Left, so the record is rejected | — |

- A blank part counts as absent. Parts are used **as returned**: no trim, NFC or reordering.
- `nameIgnored` is set when `name` is present together with a person part.
- `normalizedName = folded(rawName)`.
- `basis` is a sealed class, not a Scala 3 `enum`.

**Mention:** the unchanged `mnt1`, on (workId, array index, rawName). `sequence` is not an input.

**D-C3:**
- the venue is `venueIdFromName(CROSSREF, folded)`;
- a `CrossrefIssn.externalId` shape helper, `^[0-9]{4}-[0-9]{3}[0-9X]$`, and `ExternalId.IssnNamespace`;
- **ISSN is preservable only if J02 gains a venue output**;
- ISBN is a counted loss.

**D-C4:** the existing ORCID SIA. `authenticated-orcid` is never mapped.

**D-C9:** a `CrossrefSnapshot.problem(label)` shape check, with a `-bN` suffix refused.

**No core config change.** New file `CrossrefContract.scala`; `StableIds` gains `crossrefWorkId`; `Values` gains `ExternalId.IssnNamespace`. Plus a spec, synthetic vectors and a generator (hash-recorded).

## C-H2: hadoop-engineer (Scala 3)

The full field mapping, collision rules, year rule, failure rules, catalogs, bounds, dispatch, pin, refusal tests, closed list and preservation plan are adopted, with the decisions noted, into `16`, which is self-contained.

**Its open decisions:**
- D1 (`sourceUpdatedAt` persistence);
- D2 (series selection);
- D3 (affiliations raw only);
- D4 (a defensive ROR rule);
- D5 (ISSN in the venue);
- D6 (a CROSSREF-only `venues` output);
- D7 (reject-excerpt suppression).

## C-T2: test-engineer

- A standalone `expected_crossref_demo.py`, reading only part-01 and the frozen text, with **no interpreter version embedded**.
- `crossref-demo.expected.json`, a per-record table, contract vectors, and an OBSERVED and DEFENSIVE adversarial matrix.
- **The 4F comparator cannot be made label-strict by its arguments** (`compare-regression-runs-v2.py:419-420`). C-T2 proposes a separate label pre-gate with a required negative test, N1.
- Re-targets: 4 specs move to OPENCITATIONS, plus a loop over every unsupported source.

**Blocker it raises:** the counter and tally names must be frozen in the design text, not taken from JOBS.md. They are frozen in `16`.
